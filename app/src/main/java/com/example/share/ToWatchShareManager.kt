package com.example.share

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

class ToWatchShareManager(
    private val context: Context,
    private val mediaRepository: MediaRepository
) {
    private val coroutineScope = CoroutineScope(
        Dispatchers.IO +
            SupervisorJob() +
            CoroutineExceptionHandler { _, _ -> }
    )

    val deviceName: String by lazy {
        "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
    }

    private val discoveryEngine = ShareDiscoveryEngine(
        context = context,
        coroutineScope = coroutineScope,
        deviceNameProvider = { deviceName }
    )

    private val _sessionState = MutableStateFlow<TransferSessionState>(TransferSessionState.Idle)
    val sessionState: StateFlow<TransferSessionState> = _sessionState.asStateFlow()

    val discoveredPeers: StateFlow<List<ShareDevicePeer>> = discoveryEngine.discoveredPeers
    val discoveryStatus: StateFlow<ShareDiscoveryStatus> = discoveryEngine.discoveryStatus

    private val _incomingRequest = MutableStateFlow<IncomingTransferRequest?>(null)
    val incomingRequest: StateFlow<IncomingTransferRequest?> = _incomingRequest.asStateFlow()

    private val _shareNotice = MutableStateFlow<String?>(null)
    val shareNotice: StateFlow<String?> = _shareNotice.asStateFlow()

    private var pendingApprovalDeferred: CompletableDeferred<Boolean>? = null
    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var clientSocket: Socket? = null
    @Volatile
    private var activeTransferSocket: Socket? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var transferJob: Job? = null
    @Volatile
    private var lastRetryAction: ShareRetryAction? = null

    companion object {
        const val DEFAULT_TRANSFER_PORT = 42385
        const val UDP_BEACON_PORT = 42386
        const val BUFFER_SIZE = 128 * 1024 // 128 KB high-throughput TCP stream buffer
        private const val PROGRESS_EMIT_INTERVAL_MS = 280L
        private const val MAX_HEADER_BYTES = 5 * 1024 * 1024
        private const val PROTOCOL_REQ_V2 = "REQ_V2"
        private const val PROTOCOL_REQ_V3 = "REQ_V3"
        private const val PROTOCOL_RESUME_V3 = "RESUME_V3"
        private const val PROTOCOL_ACCEPTED = "ACCEPTED"
        private const val PROTOCOL_DECLINED = "DECLINED"
        private const val PROTOCOL_READY = "READY"
        private const val PROTOCOL_RESUME_OK = "RESUME_OK"
        private const val PROTOCOL_RESUME_EXPIRED = "RESUME_EXPIRED"
        private const val STREAM_SOCKET_TIMEOUT_MS = 20_000
        private const val RESUME_WINDOW_MS = 35_000
        private const val MAX_RECONNECT_ATTEMPTS = SHARE_MAX_RECONNECT_ATTEMPTS

        private val unsafeFilenameCharsRegex = Regex("""[:*?"<>|\\/\u0000-\u001F]""")

        /**
         * Sanitizes an incoming filename against path traversal and creates a non-colliding
         * target [File] inside [destDir] (e.g. `clip (1).mp4`) so existing downloads are never overwritten.
         */
        fun resolveSafeUniqueTargetFile(
            destDir: File,
            rawFilename: String,
            fallbackFormat: String = "MP4"
        ): File {
            val baseOnly = rawFilename
                .replace('\\', '/')
                .substringAfterLast('/')
                .replace(unsafeFilenameCharsRegex, "_")
                .trim()
                .trimStart('.')
            val fallbackExt = fallbackFormat
                .lowercase(Locale.ROOT)
                .replace(Regex("""[^a-z0-9]"""), "")
                .ifBlank { "mp4" }
            val safeName = baseOnly.ifBlank { "video_${System.currentTimeMillis()}.$fallbackExt" }

            val candidate = File(destDir, safeName)
            if (!candidate.exists()) return candidate

            val dotIdx = safeName.lastIndexOf('.')
            val stem = if (dotIdx > 0) safeName.substring(0, dotIdx) else safeName
            val ext = if (dotIdx > 0) safeName.substring(dotIdx) else ".$fallbackExt"

            var counter = 1
            while (counter < 10_000) {
                val numbered = File(destDir, "$stem ($counter)$ext")
                if (!numbered.exists()) return numbered
                counter++
            }
            return File(destDir, "${stem}_${System.currentTimeMillis()}$ext")
        }
    }

    fun hasNearbyWifiPermission(): Boolean = discoveryEngine.hasNearbyWifiPermission()

    fun refreshDiscoveryPermissions() {
        discoveryEngine.refreshPermissionsAndStartWifiDirectIfActive()
    }

    fun clearShareNotice() {
        _shareNotice.value = null
    }

    fun respondToIncomingRequest(accept: Boolean) {
        pendingApprovalDeferred?.complete(accept)
        pendingApprovalDeferred = null
        _incomingRequest.value = null
    }

    fun retryLastAction(): Boolean {
        val action = lastRetryAction ?: return false
        when (action) {
            is ShareRetryAction.Send -> startSending(action.videos)
            is ShareRetryAction.Scan -> startScanning()
            is ShareRetryAction.Connect -> connectAndReceive(action.peer, requireApproval = action.requireApproval)
        }
        return true
    }

    /**
     * Resolves verified local network status (Wi-Fi / Hotspot / Ethernet) vs fallback.
     */
    fun getNetworkStatus(): ShareNetworkStatus {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val primaryInterfaces = interfaces.filter {
                it.isUp && !it.isLoopback && (
                    it.name.startsWith("wlan") ||
                        it.name.startsWith("ap") ||
                        it.name.startsWith("softap") ||
                        it.name.startsWith("p2p") ||
                        it.name.startsWith("eth") ||
                        it.name.startsWith("rndis")
                    )
            }
            for (intf in primaryInterfaces) {
                for (addr in intf.inetAddresses) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val host = addr.hostAddress ?: continue
                        val label = when {
                            intf.name.startsWith("p2p") -> "Wi-Fi Direct Ready"
                            intf.name.startsWith("ap") || intf.name.startsWith("softap") -> "Hotspot Ready"
                            intf.name.startsWith("wlan") -> "Wi-Fi Ready"
                            else -> "LAN Ready"
                        }
                        return ShareNetworkStatus(
                            ipAddress = host,
                            interfaceLabel = label,
                            isReady = true
                        )
                    }
                }
            }
            for (intf in interfaces.filter { it.isUp && !it.isLoopback }) {
                for (addr in intf.inetAddresses) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val host = addr.hostAddress ?: continue
                        if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                            return ShareNetworkStatus(
                                ipAddress = host,
                                interfaceLabel = "Local Subnet Ready",
                                isReady = true
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return ShareNetworkStatus(
            ipAddress = "",
            interfaceLabel = "Connect Wi-Fi or Hotspot",
            isReady = false
        )
    }

    fun getLocalIpAddress(): String = getNetworkStatus().ipAddress

    /**
     * Starts hosting a video transfer session as the Sender.
     * Advertises on Wi-Fi Direct, NSD (mDNS), and UDP while listening for nearby Receivers.
     */
    fun startSending(selectedVideos: List<VideoEntity>) {
        if (selectedVideos.isEmpty()) return
        stopSession()
        lastRetryAction = ShareRetryAction.Send(selectedVideos)
        _shareNotice.value = null

        val networkStatus = getNetworkStatus()
        val localIp = networkStatus.ipAddress.takeIf { ShareNetworkHelper.isValidLocalShareIp(it) }.orEmpty()
        val port = DEFAULT_TRANSFER_PORT
        val encodedName = URLEncoder.encode(deviceName, "UTF-8")
        val totalBytes = selectedVideos.sumOf { it.fileSize }
        val qrPayload = if (localIp.isNotEmpty()) {
            "towatch://share?ip=$localIp&port=$port&name=$encodedName&count=${selectedVideos.size}&size=$totalBytes"
        } else {
            ""
        }

        _sessionState.value = TransferSessionState.Hosting(
            qrPayload = qrPayload,
            ip = localIp,
            port = port,
            files = selectedVideos
        )

        discoveryEngine.startHostingDiscovery(
            port = port,
            fileCount = selectedVideos.size,
            totalBytes = totalBytes
        )

        val sessionId = UUID.randomUUID().toString()
        val sessionStateHolder = SenderResumeSessionState(
            sessionId = sessionId,
            videos = selectedVideos,
            startTimeMs = System.currentTimeMillis()
        )

        transferJob = coroutineScope.launch {
            try {
                serverSocket = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }

                while (isActive) {
                    val srv = serverSocket ?: break
                    val socket = try {
                        srv.accept()
                    } catch (_: java.net.SocketTimeoutException) {
                        if (sessionStateHolder.transferStarted && isActive && _sessionState.value !is TransferSessionState.Idle) {
                            _sessionState.value = TransferSessionState.Error("Receiver did not reconnect in time.")
                        }
                        break
                    } catch (_: Exception) {
                        break
                    }

                    activeTransferSocket = socket
                    val handledTransfer = handleSenderConnection(socket, sessionStateHolder)
                    activeTransferSocket = null
                    if (handledTransfer) {
                        break
                    }
                    if (sessionStateHolder.transferStarted && isActive) {
                        runCatching { srv.soTimeout = RESUME_WINDOW_MS }
                    }
                }
            } catch (e: Exception) {
                if (isActive && _sessionState.value !is TransferSessionState.Idle) {
                    _sessionState.value = TransferSessionState.Error("Failed to start server: ${e.message ?: "Port busy"}")
                }
            } finally {
                val srv = serverSocket
                serverSocket = null
                runCatching { srv?.close() }
                releaseWifiLock()
            }
        }
    }

    private class SenderResumeSessionState(
        val sessionId: String,
        val videos: List<VideoEntity>,
        val startTimeMs: Long
    ) {
        var transferStarted: Boolean = false
        var supportsResume: Boolean = false
        var peerName: String = "Nearby Receiver"
        var peerIp: String = ""
        var effectiveTotalBytes: Long = videos.sumOf { it.fileSize }.coerceAtLeast(1L)
        var resumedBytes: Long = 0L
        var reconnectWaitCount: Int = 0
        val completedBytesByIndex = LongArray(videos.size)
        val queueItems: MutableList<ShareQueueItem> = videos.map { v ->
            ShareQueueItem(
                id = v.id,
                title = v.title,
                fileSize = v.fileSize,
                format = v.format,
                status = ShareQueueFileStatus.PENDING,
                fileProgress = 0f
            )
        }.toMutableList()
        val sentVideos = mutableListOf<VideoEntity>()

        fun totalCompletedBytesBefore(index: Int): Long {
            var sum = 0L
            for (i in 0 until index.coerceIn(0, completedBytesByIndex.size)) {
                sum += completedBytesByIndex[i]
            }
            return sum
        }
    }

    private suspend fun handleSenderConnection(
        socket: Socket,
        session: SenderResumeSessionState
    ): Boolean = withContext(Dispatchers.IO) {
        val videos = session.videos
        var startFileIndex = 0
        var startByteOffset = 0L
        var isResumeConnection = false
        var totalBytesSent = 0L

        try {
            socket.soTimeout = 50_000
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.sendBufferSize = BUFFER_SIZE * 2
            val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), BUFFER_SIZE))
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))

            // 1. Read REQ_V3, legacy REQ_V2, or RESUME_V3 handshake from Receiver
            val protocolTag = input.readUTF()
            val requesterIp = socket.inetAddress?.hostAddress ?: ""
            val buffer = ByteArray(BUFFER_SIZE)
            var preOpenedResumeStream: InputStream? = null

            when (protocolTag) {
                PROTOCOL_RESUME_V3 -> {
                    val resumeJson = JSONObject(input.readUTF())
                    val reqSessionId = resumeJson.optString("sessionId")
                    val reqFileIndex = resumeJson.optInt("fileIndex", -1)
                    val reqByteOffset = resumeJson.optLong("byteOffset", -1L)

                    if (!session.transferStarted ||
                        reqSessionId != session.sessionId ||
                        reqFileIndex !in videos.indices ||
                        reqByteOffset < 0L
                    ) {
                        runCatching {
                            out.writeUTF(PROTOCOL_RESUME_EXPIRED)
                            out.flush()
                        }
                        return@withContext false
                    }

                    val targetVideo = videos[reqFileIndex]
                    if (reqByteOffset > 0L) {
                        val candidateStream = openVideoInputStream(targetVideo)
                        val skipped = if (candidateStream != null) {
                            skipFullyInputStream(candidateStream, reqByteOffset, buffer)
                        } else {
                            -1L
                        }
                        if (candidateStream == null || skipped < reqByteOffset) {
                            runCatching { candidateStream?.close() }
                            runCatching {
                                out.writeUTF(PROTOCOL_RESUME_EXPIRED)
                                out.flush()
                            }
                            return@withContext false
                        }
                        preOpenedResumeStream = candidateStream
                    }

                    isResumeConnection = true
                    startFileIndex = reqFileIndex
                    startByteOffset = reqByteOffset
                    totalBytesSent = session.totalCompletedBytesBefore(reqFileIndex) + reqByteOffset
                    session.resumedBytes = totalBytesSent
                    session.peerIp = requesterIp.ifBlank { session.peerIp }
                    session.reconnectWaitCount = 0

                    out.writeUTF(PROTOCOL_RESUME_OK)
                    out.flush()
                    acquireWifiLock()
                }

                PROTOCOL_REQ_V2, PROTOCOL_REQ_V3 -> {
                    if (session.transferStarted) {
                        runCatching {
                            out.writeUTF(PROTOCOL_DECLINED)
                            out.flush()
                        }
                        return@withContext false
                    }
                    val reqJson = JSONObject(input.readUTF())
                    val requesterName = reqJson.optString("name", "Nearby Receiver").ifBlank { "Nearby Receiver" }
                    val source = reqJson.optString("source", "radar")
                    session.peerName = requesterName
                    session.peerIp = requesterIp
                    session.supportsResume = (protocolTag == PROTOCOL_REQ_V3)

                    val isAccepted = if (source == "qr") {
                        true
                    } else {
                        val decisionDeferred = CompletableDeferred<Boolean>()
                        pendingApprovalDeferred?.cancel()
                        pendingApprovalDeferred = decisionDeferred
                        _incomingRequest.value = IncomingTransferRequest(
                            requestId = UUID.randomUUID().toString(),
                            requesterName = requesterName,
                            requesterIp = requesterIp,
                            fileCount = videos.size,
                            totalBytes = videos.sumOf { it.fileSize }
                        )
                        withTimeoutOrNull(45_000L) { decisionDeferred.await() } ?: false
                    }

                    _incomingRequest.value = null
                    pendingApprovalDeferred = null

                    if (!isAccepted) {
                        runCatching {
                            out.writeUTF(PROTOCOL_DECLINED)
                            out.flush()
                        }
                        return@withContext false
                    }

                    out.writeUTF(PROTOCOL_ACCEPTED)
                    if (session.supportsResume) {
                        out.writeUTF(session.sessionId)
                    }
                    out.flush()

                    // Stop discovery once transfer is accepted so Wi-Fi radio bandwidth goes 100% to streaming
                    discoveryEngine.stopDiscovery(keepP2pGroup = true)
                    acquireWifiLock()

                    // 2. Send Handshake Header JSON
                    val headerArray = JSONArray()
                    videos.forEach { v ->
                        val obj = JSONObject().apply {
                            put("id", v.id)
                            put("title", v.title)
                            put("filename", v.filename)
                            put("fileSize", v.fileSize)
                            put("format", v.format)
                            put("mimeType", v.mimeType)
                            put("duration", v.duration)
                        }
                        headerArray.put(obj)
                    }

                    val headerBytes = headerArray.toString().toByteArray(Charsets.UTF_8)
                    out.writeInt(headerBytes.size)
                    out.write(headerBytes)
                    out.flush()

                    // Wait for receiver acknowledgment
                    val ack = input.readUTF()
                    if (ack != PROTOCOL_READY) {
                        _sessionState.value = TransferSessionState.Error("Receiver declined transfer: $ack")
                        return@withContext true
                    }

                    session.transferStarted = true
                    session.resumedBytes = 0L
                    session.sentVideos.clear()
                    if (session.queueItems.isNotEmpty()) {
                        session.queueItems[0] = session.queueItems[0].copy(status = ShareQueueFileStatus.ACTIVE)
                    }
                    emitTransferProgress(
                        isSender = true,
                        currentFileName = videos.first().title,
                        fileIndex = 1,
                        totalFiles = videos.size,
                        bytesTransferred = 0L,
                        totalBytes = session.effectiveTotalBytes,
                        speedMBps = 0f,
                        currentFileBytes = 0L,
                        currentFileTotal = videos.first().fileSize,
                        queueItems = session.queueItems,
                        resumedBytes = 0L
                    )
                }

                else -> return@withContext false
            }

            // Use tighter timeout once actively streaming so dropped Wi-Fi triggers resume quickly
            socket.soTimeout = STREAM_SOCKET_TIMEOUT_MS

            // 4. Stream Each Video from startFileIndex (and startByteOffset for resumed file)
            var lastSpeedCalcTime = System.currentTimeMillis()
            var bytesSinceLastCalc = 0L
            var smoothedSpeedMBps = 0f

            for (index in startFileIndex until videos.size) {
                val video = videos[index]
                val fileStartOffset = if (isResumeConnection && index == startFileIndex) startByteOffset else 0L
                val inputStream: InputStream? = if (isResumeConnection && index == startFileIndex && preOpenedResumeStream != null) {
                    val s = preOpenedResumeStream
                    preOpenedResumeStream = null
                    s
                } else {
                    openVideoInputStream(video)
                }

                if (inputStream == null) {
                    out.writeLong(0L)
                    out.flush()
                    session.effectiveTotalBytes = (session.effectiveTotalBytes - video.fileSize).coerceAtLeast(1L)
                    session.completedBytesByIndex[index] = 0L
                    session.queueItems[index] = session.queueItems[index].copy(
                        status = ShareQueueFileStatus.SKIPPED,
                        fileProgress = 0f
                    )
                    emitTransferProgress(
                        isSender = true,
                        currentFileName = video.title,
                        fileIndex = index + 1,
                        totalFiles = videos.size,
                        bytesTransferred = totalBytesSent,
                        totalBytes = session.effectiveTotalBytes,
                        speedMBps = smoothedSpeedMBps,
                        currentFileBytes = 0L,
                        currentFileTotal = video.fileSize,
                        queueItems = session.queueItems,
                        resumedBytes = session.resumedBytes
                    )
                    continue
                }

                val fileTotal = video.fileSize.coerceAtLeast(1L)
                var currentFileSent = fileStartOffset
                val initialFileProg = (currentFileSent.toFloat() / fileTotal.toFloat()).coerceIn(0f, 1f)
                session.queueItems[index] = session.queueItems[index].copy(
                    status = ShareQueueFileStatus.ACTIVE,
                    fileProgress = initialFileProg
                )

                emitTransferProgress(
                    isSender = true,
                    currentFileName = video.title,
                    fileIndex = index + 1,
                    totalFiles = videos.size,
                    bytesTransferred = totalBytesSent,
                    totalBytes = session.effectiveTotalBytes,
                    speedMBps = smoothedSpeedMBps,
                    currentFileBytes = currentFileSent,
                    currentFileTotal = fileTotal,
                    queueItems = session.queueItems,
                    resumedBytes = session.resumedBytes
                )

                out.writeLong(video.fileSize)
                out.flush()

                inputStream.use { stream ->
                    var bytesRead: Int
                    while (stream.read(buffer).also { bytesRead = it } != -1 && isActive) {
                        out.write(buffer, 0, bytesRead)
                        totalBytesSent += bytesRead
                        currentFileSent += bytesRead
                        bytesSinceLastCalc += bytesRead

                        val now = System.currentTimeMillis()
                        val elapsed = now - lastSpeedCalcTime
                        if (elapsed >= PROGRESS_EMIT_INTERVAL_MS) {
                            val instantSpeed = ((bytesSinceLastCalc / (1024f * 1024f)) / (elapsed / 1000f)).coerceAtLeast(0.1f)
                            smoothedSpeedMBps = if (smoothedSpeedMBps <= 0.01f) {
                                instantSpeed
                            } else {
                                smoothedSpeedMBps * 0.65f + instantSpeed * 0.35f
                            }
                            lastSpeedCalcTime = now
                            bytesSinceLastCalc = 0L

                            val fileProg = (currentFileSent.toFloat() / fileTotal.toFloat()).coerceIn(0f, 1f)
                            session.queueItems[index] = session.queueItems[index].copy(
                                status = ShareQueueFileStatus.ACTIVE,
                                fileProgress = fileProg
                            )
                            emitTransferProgress(
                                isSender = true,
                                currentFileName = video.title,
                                fileIndex = index + 1,
                                totalFiles = videos.size,
                                bytesTransferred = totalBytesSent,
                                totalBytes = session.effectiveTotalBytes,
                                speedMBps = smoothedSpeedMBps,
                                currentFileBytes = currentFileSent,
                                currentFileTotal = fileTotal,
                                queueItems = session.queueItems,
                                resumedBytes = session.resumedBytes
                            )
                        }
                    }
                }
                out.flush()

                if (!isActive) {
                    throw CancellationException("Sender stopped transfer")
                }

                session.completedBytesByIndex[index] = currentFileSent
                if (session.sentVideos.none { it.id == video.id }) {
                    session.sentVideos.add(video)
                }
                session.queueItems[index] = session.queueItems[index].copy(
                    status = ShareQueueFileStatus.COMPLETED,
                    fileProgress = 1f
                )
                emitTransferProgress(
                    isSender = true,
                    currentFileName = video.title,
                    fileIndex = index + 1,
                    totalFiles = videos.size,
                    bytesTransferred = totalBytesSent,
                    totalBytes = session.effectiveTotalBytes,
                    speedMBps = smoothedSpeedMBps,
                    currentFileBytes = currentFileSent,
                    currentFileTotal = fileTotal,
                    queueItems = session.queueItems,
                    resumedBytes = session.resumedBytes
                )
            }

            val durationSeconds = ((System.currentTimeMillis() - session.startTimeMs) / 1000L).coerceAtLeast(1L)
            _sessionState.value = TransferSessionState.Completed(
                isSender = true,
                transferredVideos = session.sentVideos.ifEmpty { videos },
                totalBytes = totalBytesSent,
                durationSeconds = durationSeconds
            )
            true
        } catch (_: CancellationException) {
            _incomingRequest.value = null
            pendingApprovalDeferred = null
            true
        } catch (e: IOException) {
            _incomingRequest.value = null
            pendingApprovalDeferred = null
            if (session.transferStarted && session.supportsResume && isActive && _sessionState.value !is TransferSessionState.Idle) {
                session.reconnectWaitCount++
                _sessionState.value = TransferSessionState.Reconnecting(
                    peerName = session.peerName,
                    ip = session.peerIp,
                    attempt = session.reconnectWaitCount,
                    maxAttempts = MAX_RECONNECT_ATTEMPTS,
                    bytesPreserved = totalBytesSent,
                    reason = "Wi-Fi dropped briefly. Keeping session open to resume automatically."
                )
                return@withContext false
            }
            if (isActive && _sessionState.value !is TransferSessionState.Idle) {
                _sessionState.value = TransferSessionState.Error("Transfer interrupted: ${e.message ?: "Connection lost"}")
            }
            true
        } catch (e: Exception) {
            _incomingRequest.value = null
            pendingApprovalDeferred = null
            if (isActive && _sessionState.value !is TransferSessionState.Idle) {
                _sessionState.value = TransferSessionState.Error("Transfer interrupted: ${e.message ?: "Connection lost"}")
            }
            true
        } finally {
            if (!session.transferStarted || !session.supportsResume || _sessionState.value !is TransferSessionState.Reconnecting) {
                releaseWifiLock()
            }
            runCatching { socket.close() }
        }
    }

    private fun openVideoInputStream(video: VideoEntity): InputStream? = try {
        if (video.uri.startsWith("content://")) {
            context.contentResolver.openInputStream(Uri.parse(video.uri))
        } else {
            val file = File(video.folderPath, video.filename)
            if (file.exists()) FileInputStream(file) else null
        }
    } catch (_: Exception) {
        null
    }

    /**
     * Starts scanning for active Senders via Wi-Fi Direct, NSD (mDNS), and UDP beacons.
     */
    fun startScanning() {
        stopSession()
        lastRetryAction = ShareRetryAction.Scan
        _sessionState.value = TransferSessionState.Scanning
        discoveryEngine.startScanningDiscovery()
    }

    /**
     * Connects to a sender peer (resolving Wi-Fi Direct P2P group if needed) and receives videos.
     */
    fun connectAndReceive(peer: ShareDevicePeer, requireApproval: Boolean = true) {
        stopSession(keepConnectingState = true, keepP2pSession = peer.ipAddress.isBlank())
        lastRetryAction = ShareRetryAction.Connect(peer, requireApproval)
        _shareNotice.value = null
        val displayIp = peer.ipAddress.ifBlank { "Wi-Fi Direct" }
        _sessionState.value = TransferSessionState.Connecting(peer.deviceName, displayIp)

        transferJob = coroutineScope.launch {
            var socket: Socket? = null
            val receivedVideosList = mutableListOf<VideoEntity>()
            val startTime = System.currentTimeMillis()
            var completedFilesBytes = 0L
            var grandTotalReceived = 0L
            var resumedBytesTotal = 0L
            var activePartFile: File? = null
            var shouldDeleteActivePart = false

            try {
                val hasValidDirectIp = ShareNetworkHelper.isValidLocalShareIp(peer.ipAddress)
                val resolvedIp = if (hasValidDirectIp) {
                    peer.ipAddress.trim()
                } else {
                    discoveryEngine.connectWifiDirectAndResolveHostIp(peer)
                        ?: throw IOException(
                            if (peer.p2pDeviceAddress.isNullOrBlank()) {
                                "No local Wi-Fi or hotspot route available for ${peer.deviceName}."
                            } else {
                                "Could not establish Wi-Fi Direct link with ${peer.deviceName}"
                            }
                        )
                }

                discoveryEngine.stopDiscovery(keepP2pGroup = true)
                acquireWifiLock()

                var activeIp = resolvedIp
                suspend fun openBoundSocket(targetIp: String, timeoutMs: Int): Socket {
                    val s = Socket().apply {
                        soTimeout = 50_000
                        tcpNoDelay = true
                        keepAlive = true
                        receiveBufferSize = BUFFER_SIZE * 2
                    }
                    ShareNetworkHelper.bindSocketToLocalNetwork(context, s, targetIp)
                    try {
                        s.connect(InetSocketAddress(targetIp, peer.port), timeoutMs)
                        return s
                    } catch (err: IOException) {
                        runCatching { s.close() }
                        throw err
                    }
                }

                socket = try {
                    openBoundSocket(activeIp, 12_000)
                } catch (firstErr: IOException) {
                    // If the advertised direct IP was stale or unreachable, negotiate Wi-Fi Direct if available
                    if (hasValidDirectIp && !peer.p2pDeviceAddress.isNullOrBlank()) {
                        val p2pIp = discoveryEngine.connectWifiDirectAndResolveHostIp(
                            peer.copy(ipAddress = "")
                        ) ?: throw firstErr
                        activeIp = p2pIp
                        openBoundSocket(activeIp, 12_000)
                    } else {
                        throw firstErr
                    }
                }
                clientSocket = socket
                activeTransferSocket = socket

                var input = DataInputStream(BufferedInputStream(socket.getInputStream(), BUFFER_SIZE))
                var out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

                // 1. Send REQ_V3 handshake request (supports resume session ID)
                out.writeUTF(PROTOCOL_REQ_V3)
                val reqObj = JSONObject().apply {
                    put("name", deviceName)
                    put("id", discoveryEngine.localDeviceId)
                    put("source", if (requireApproval) "radar" else "qr")
                }
                out.writeUTF(reqObj.toString())
                out.flush()

                if (requireApproval) {
                    _sessionState.value = TransferSessionState.AwaitingApproval(peer.deviceName, activeIp)
                }

                val decision = input.readUTF()
                if (decision != PROTOCOL_ACCEPTED) {
                    runCatching { socket.close() }
                    _shareNotice.value = "${peer.deviceName} declined the transfer request."
                    startScanning()
                    return@launch
                }

                val sessionId = input.readUTF()

                // 2. Read Handshake Header JSON safely
                val headerLength = input.readInt()
                if (headerLength !in 1..MAX_HEADER_BYTES) {
                    throw IOException("Invalid transfer manifest size")
                }
                val headerBytes = ByteArray(headerLength)
                input.readFully(headerBytes)
                val jsonStr = String(headerBytes, Charsets.UTF_8)
                val jsonArray = JSONArray(jsonStr)

                val fileMetas = mutableListOf<ShareFileMeta>()
                var expectedGrandTotalBytes = 0L
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val meta = ShareFileMeta(
                        id = obj.optString("id"),
                        title = obj.optString("title").ifBlank { "Shared Video ${i + 1}" },
                        filename = obj.optString("filename"),
                        fileSize = obj.optLong("fileSize"),
                        format = obj.optString("format", "MP4"),
                        mimeType = obj.optString("mimeType", "video/mp4"),
                        duration = obj.optLong("duration", 0L)
                    )
                    fileMetas.add(meta)
                    expectedGrandTotalBytes += meta.fileSize
                }
                if (fileMetas.isEmpty()) {
                    throw IOException("Sender queued 0 valid videos")
                }
                expectedGrandTotalBytes = expectedGrandTotalBytes.coerceAtLeast(1L)

                out.writeUTF(PROTOCOL_READY)
                out.flush()
                socket.soTimeout = STREAM_SOCKET_TIMEOUT_MS

                // 3. Prepare Destination Folder
                val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                val toWatchDir = File(moviesDir, "ToWatchShare").apply {
                    if (!exists()) mkdirs()
                }
                val destDir = if (toWatchDir.canWrite()) {
                    toWatchDir
                } else {
                    (context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir).apply {
                        if (!exists()) mkdirs()
                    }
                }

                val targetFiles = fileMetas.map { meta ->
                    resolveSafeUniqueTargetFile(destDir, meta.filename, meta.format)
                }

                val queueItems = fileMetas.map { m ->
                    ShareQueueItem(
                        id = m.id.ifBlank { UUID.randomUUID().toString() },
                        title = m.title,
                        fileSize = m.fileSize,
                        format = m.format,
                        status = ShareQueueFileStatus.PENDING,
                        fileProgress = 0f
                    )
                }.toMutableList()
                queueItems[0] = queueItems[0].copy(status = ShareQueueFileStatus.ACTIVE)

                emitTransferProgress(
                    isSender = false,
                    currentFileName = fileMetas.first().title,
                    fileIndex = 1,
                    totalFiles = fileMetas.size,
                    bytesTransferred = 0L,
                    totalBytes = expectedGrandTotalBytes,
                    speedMBps = 0f,
                    currentFileBytes = 0L,
                    currentFileTotal = fileMetas.first().fileSize,
                    queueItems = queueItems,
                    resumedBytes = 0L
                )

                // 4. Receive Stream for Each File with .part staging & auto-reconnect resume
                val buffer = ByteArray(BUFFER_SIZE)
                var lastSpeedCalcTime = System.currentTimeMillis()
                var bytesSinceLastCalc = 0L
                var smoothedSpeedMBps = 0f
                var reconnectAttemptsUsed = 0
                var fileIndex = 0

                while (fileIndex < fileMetas.size && isActive) {
                    val meta = fileMetas[fileIndex]
                    val targetFile = targetFiles[fileIndex]
                    val partFile = resolvePartialTransferFile(targetFile)
                    activePartFile = partFile

                    var currentFileReceived = if (partFile.exists()) partFile.length().coerceAtLeast(0L) else 0L
                    var fileCompleted = false

                    while (!fileCompleted && isActive) {
                        try {
                            val fileLength = input.readLong()
                            if (fileLength <= 0L) {
                                expectedGrandTotalBytes = (expectedGrandTotalBytes - meta.fileSize).coerceAtLeast(1L)
                                if (partFile.exists()) runCatching { partFile.delete() }
                                activePartFile = null
                                queueItems[fileIndex] = queueItems[fileIndex].copy(
                                    status = ShareQueueFileStatus.SKIPPED,
                                    fileProgress = 0f
                                )
                                emitTransferProgress(
                                    isSender = false,
                                    currentFileName = meta.title,
                                    fileIndex = fileIndex + 1,
                                    totalFiles = fileMetas.size,
                                    bytesTransferred = completedFilesBytes,
                                    totalBytes = expectedGrandTotalBytes,
                                    speedMBps = smoothedSpeedMBps,
                                    currentFileBytes = 0L,
                                    currentFileTotal = meta.fileSize,
                                    queueItems = queueItems,
                                    resumedBytes = resumedBytesTotal
                                )
                                fileCompleted = true
                                continue
                            }

                            if (currentFileReceived > fileLength) {
                                currentFileReceived = 0L
                                if (partFile.exists()) runCatching { partFile.delete() }
                            }
                            grandTotalReceived = completedFilesBytes + currentFileReceived

                            val fileProgStart = (currentFileReceived.toFloat() / fileLength.toFloat()).coerceIn(0f, 1f)
                            queueItems[fileIndex] = queueItems[fileIndex].copy(
                                status = ShareQueueFileStatus.ACTIVE,
                                fileProgress = fileProgStart
                            )
                            emitTransferProgress(
                                isSender = false,
                                currentFileName = meta.title,
                                fileIndex = fileIndex + 1,
                                totalFiles = fileMetas.size,
                                bytesTransferred = grandTotalReceived,
                                totalBytes = expectedGrandTotalBytes,
                                speedMBps = smoothedSpeedMBps,
                                currentFileBytes = currentFileReceived,
                                currentFileTotal = fileLength,
                                queueItems = queueItems,
                                resumedBytes = resumedBytesTotal
                            )

                            val appendMode = currentFileReceived > 0L
                            FileOutputStream(partFile, appendMode).use { fileOut ->
                                var remaining = (fileLength - currentFileReceived).coerceAtLeast(0L)
                                while (remaining > 0L && isActive) {
                                    val toRead = remaining.coerceAtMost(BUFFER_SIZE.toLong()).toInt()
                                    val read = input.read(buffer, 0, toRead)
                                    if (read == -1) {
                                        throw IOException("Connection closed with $remaining bytes left")
                                    }
                                    fileOut.write(buffer, 0, read)
                                    remaining -= read
                                    currentFileReceived += read
                                    grandTotalReceived = completedFilesBytes + currentFileReceived
                                    bytesSinceLastCalc += read

                                    val now = System.currentTimeMillis()
                                    val elapsed = now - lastSpeedCalcTime
                                    if (elapsed >= PROGRESS_EMIT_INTERVAL_MS) {
                                        val instantSpeed = ((bytesSinceLastCalc / (1024f * 1024f)) / (elapsed / 1000f)).coerceAtLeast(0.1f)
                                        smoothedSpeedMBps = if (smoothedSpeedMBps <= 0.01f) {
                                            instantSpeed
                                        } else {
                                            smoothedSpeedMBps * 0.65f + instantSpeed * 0.35f
                                        }
                                        lastSpeedCalcTime = now
                                        bytesSinceLastCalc = 0L

                                        val fileProg = (currentFileReceived.toFloat() / fileLength.toFloat()).coerceIn(0f, 1f)
                                        queueItems[fileIndex] = queueItems[fileIndex].copy(
                                            status = ShareQueueFileStatus.ACTIVE,
                                            fileProgress = fileProg
                                        )
                                        emitTransferProgress(
                                            isSender = false,
                                            currentFileName = meta.title,
                                            fileIndex = fileIndex + 1,
                                            totalFiles = fileMetas.size,
                                            bytesTransferred = grandTotalReceived,
                                            totalBytes = expectedGrandTotalBytes,
                                            speedMBps = smoothedSpeedMBps,
                                            currentFileBytes = currentFileReceived,
                                            currentFileTotal = fileLength,
                                            queueItems = queueItems,
                                            resumedBytes = resumedBytesTotal
                                        )
                                    }
                                }
                                fileOut.flush()
                                if (remaining != 0L) {
                                    throw IOException("Incomplete transfer for ${meta.title}: $remaining bytes remaining")
                                }
                            }

                            if (!partFile.renameTo(targetFile)) {
                                partFile.copyTo(targetFile, overwrite = true)
                                partFile.delete()
                            }
                            activePartFile = null
                            completedFilesBytes += currentFileReceived
                            grandTotalReceived = completedFilesBytes
                            reconnectAttemptsUsed = 0

                            val importedVideo = mediaRepository.importReceivedVideo(
                                file = targetFile,
                                title = meta.title,
                                mimeType = meta.mimeType,
                                duration = meta.duration
                            )
                            receivedVideosList.add(importedVideo)
                            queueItems[fileIndex] = queueItems[fileIndex].copy(
                                status = ShareQueueFileStatus.COMPLETED,
                                fileProgress = 1f
                            )
                            emitTransferProgress(
                                isSender = false,
                                currentFileName = meta.title,
                                fileIndex = fileIndex + 1,
                                totalFiles = fileMetas.size,
                                bytesTransferred = grandTotalReceived,
                                totalBytes = expectedGrandTotalBytes,
                                speedMBps = smoothedSpeedMBps,
                                currentFileBytes = currentFileReceived,
                                currentFileTotal = fileLength,
                                queueItems = queueItems,
                                resumedBytes = resumedBytesTotal
                            )
                            fileCompleted = true
                        } catch (ioEx: IOException) {
                            if (!isActive || _sessionState.value is TransferSessionState.Idle) {
                                shouldDeleteActivePart = true
                                throw CancellationException("Receiver cancelled")
                            }
                            runCatching { socket?.close() }
                            clientSocket = null
                            activeTransferSocket = null

                            currentFileReceived = if (partFile.exists()) partFile.length().coerceAtLeast(0L) else 0L
                            grandTotalReceived = completedFilesBytes + currentFileReceived

                            var reconnected = false
                            while (reconnectAttemptsUsed < MAX_RECONNECT_ATTEMPTS && isActive && !reconnected) {
                                reconnectAttemptsUsed++
                                _sessionState.value = TransferSessionState.Reconnecting(
                                    peerName = peer.deviceName,
                                    ip = activeIp,
                                    attempt = reconnectAttemptsUsed,
                                    maxAttempts = MAX_RECONNECT_ATTEMPTS,
                                    bytesPreserved = grandTotalReceived,
                                    reason = "Wi-Fi connection dropped. Retrying automatically..."
                                )
                                delay(computeReconnectDelayMs(reconnectAttemptsUsed))
                                if (!isActive || _sessionState.value is TransferSessionState.Idle) {
                                    shouldDeleteActivePart = true
                                    throw CancellationException("Receiver cancelled during reconnect")
                                }

                                val retrySocket = Socket().apply {
                                    soTimeout = 15_000
                                    tcpNoDelay = true
                                    keepAlive = true
                                    receiveBufferSize = BUFFER_SIZE * 2
                                }
                                ShareNetworkHelper.bindSocketToLocalNetwork(context, retrySocket, activeIp)
                                try {
                                    retrySocket.connect(InetSocketAddress(activeIp, peer.port), 8_000)
                                    val retryIn = DataInputStream(BufferedInputStream(retrySocket.getInputStream(), BUFFER_SIZE))
                                    val retryOut = DataOutputStream(BufferedOutputStream(retrySocket.getOutputStream()))

                                    retryOut.writeUTF(PROTOCOL_RESUME_V3)
                                    val resumeObj = JSONObject().apply {
                                        put("sessionId", sessionId)
                                        put("fileIndex", fileIndex)
                                        put("byteOffset", currentFileReceived)
                                    }
                                    retryOut.writeUTF(resumeObj.toString())
                                    retryOut.flush()

                                    val resumeResp = retryIn.readUTF()
                                    if (resumeResp == PROTOCOL_RESUME_OK) {
                                        retrySocket.soTimeout = STREAM_SOCKET_TIMEOUT_MS
                                        socket = retrySocket
                                        clientSocket = retrySocket
                                        activeTransferSocket = retrySocket
                                        input = retryIn
                                        out = retryOut
                                        resumedBytesTotal = grandTotalReceived
                                        lastSpeedCalcTime = System.currentTimeMillis()
                                        bytesSinceLastCalc = 0L
                                        reconnected = true
                                    } else {
                                        runCatching { retrySocket.close() }
                                        if (resumeResp == PROTOCOL_RESUME_EXPIRED) {
                                            shouldDeleteActivePart = true
                                            throw IOException("Sender resume session expired. Please retry.")
                                        }
                                    }
                                } catch (connectErr: IOException) {
                                    runCatching { retrySocket.close() }
                                    if (connectErr.message?.contains("expired", ignoreCase = true) == true) {
                                        throw connectErr
                                    }
                                }
                            }

                            if (!reconnected) {
                                shouldDeleteActivePart = true
                                throw IOException("Lost Wi-Fi connection after $MAX_RECONNECT_ATTEMPTS retries: ${ioEx.message ?: "Peer unreachable"}")
                            }
                        }
                    }
                    fileIndex++
                }

                if (isActive) {
                    val durationSeconds = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
                    _sessionState.value = TransferSessionState.Completed(
                        isSender = false,
                        transferredVideos = receivedVideosList,
                        totalBytes = grandTotalReceived,
                        durationSeconds = durationSeconds
                    )
                }
            } catch (_: CancellationException) {
                shouldDeleteActivePart = true
            } catch (e: Exception) {
                shouldDeleteActivePart = true
                if (isActive && _sessionState.value !is TransferSessionState.Idle) {
                    _sessionState.value = TransferSessionState.Error("Connection failed: ${e.message ?: "Peer unreachable"}")
                }
            } finally {
                if (shouldDeleteActivePart) {
                    activePartFile?.takeIf { it.exists() }?.let { runCatching { it.delete() } }
                }
                releaseWifiLock()
                activeTransferSocket = null
                clientSocket = null
                runCatching { socket?.close() }
            }
        }
    }

    private fun emitTransferProgress(
        isSender: Boolean,
        currentFileName: String,
        fileIndex: Int,
        totalFiles: Int,
        bytesTransferred: Long,
        totalBytes: Long,
        speedMBps: Float,
        currentFileBytes: Long,
        currentFileTotal: Long,
        queueItems: List<ShareQueueItem>,
        resumedBytes: Long = 0L
    ) {
        val safeTotal = totalBytes.coerceAtLeast(1L)
        val overallProgress = (bytesTransferred.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
        val remainingBytes = (safeTotal - bytesTransferred).coerceAtLeast(0L)
        val etaSeconds = computeShareEtaSeconds(remainingBytes, speedMBps)

        _sessionState.value = TransferSessionState.Transferring(
            ShareTransferProgress(
                isSender = isSender,
                currentFileName = currentFileName,
                fileIndex = fileIndex,
                totalFiles = totalFiles,
                bytesTransferred = bytesTransferred,
                totalBytes = safeTotal,
                speedMBps = speedMBps,
                progress = overallProgress,
                currentFileBytesTransferred = currentFileBytes,
                currentFileTotalBytes = currentFileTotal.coerceAtLeast(1L),
                etaSeconds = etaSeconds,
                queueItems = queueItems.toList(),
                resumedBytes = resumedBytes
            )
        )
    }

    @Suppress("DEPRECATION")
    private fun acquireWifiLock() {
        try {
            if (wifiLock?.isHeld == true) return
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wifiManager.createWifiLock(mode, "ToWatchShareTransferLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWifiLock() {
        try {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        } catch (_: Exception) {
        }
        wifiLock = null
    }

    /**
     * Stops any active hosting, scanning, discovery, or transfer cleanly off the Main thread.
     */
    fun stopSession(keepConnectingState: Boolean = false, keepP2pSession: Boolean = false) {
        pendingApprovalDeferred?.cancel()
        pendingApprovalDeferred = null
        _incomingRequest.value = null

        if (!keepP2pSession) {
            discoveryEngine.stopDiscovery(keepP2pGroup = false)
        }

        transferJob?.cancel()
        transferJob = null
        releaseWifiLock()

        val srv = serverSocket
        val cli = clientSocket
        val active = activeTransferSocket
        serverSocket = null
        clientSocket = null
        activeTransferSocket = null

        if (srv != null || cli != null || active != null) {
            coroutineScope.launch {
                runCatching { srv?.close() }
                runCatching { cli?.close() }
                if (active != null && active !== cli) {
                    runCatching { active.close() }
                }
            }
        }

        if (!keepConnectingState) {
            _sessionState.value = TransferSessionState.Idle
        }
    }

    fun release() {
        stopSession()
        coroutineScope.cancel()
    }
}
