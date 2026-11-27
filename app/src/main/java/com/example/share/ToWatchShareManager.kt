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
        private const val PROTOCOL_ACCEPTED = "ACCEPTED"
        private const val PROTOCOL_DECLINED = "DECLINED"
        private const val PROTOCOL_READY = "READY"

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
            ipAddress = "192.168.43.1",
            interfaceLabel = "Wi-Fi Direct / Hotspot Ready",
            isReady = discoveryEngine.hasNearbyWifiPermission()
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

        val localIp = getLocalIpAddress()
        val port = DEFAULT_TRANSFER_PORT
        val encodedName = URLEncoder.encode(deviceName, "UTF-8")
        val totalBytes = selectedVideos.sumOf { it.fileSize }
        val qrPayload = "towatch://share?ip=$localIp&port=$port&name=$encodedName&count=${selectedVideos.size}&size=$totalBytes"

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

        transferJob = coroutineScope.launch {
            try {
                serverSocket = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }

                while (isActive) {
                    val socket = try {
                        serverSocket?.accept() ?: break
                    } catch (_: Exception) {
                        break
                    }

                    activeTransferSocket = socket
                    val handledTransfer = handleSenderConnection(socket, selectedVideos)
                    activeTransferSocket = null
                    if (handledTransfer) {
                        break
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

    private suspend fun handleSenderConnection(
        socket: Socket,
        videos: List<VideoEntity>
    ): Boolean = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        var totalBytesSent = 0L
        var effectiveTotalBytes = videos.sumOf { it.fileSize }.coerceAtLeast(1L)
        val queueItems = videos.map { v ->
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

        try {
            socket.soTimeout = 50_000
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.sendBufferSize = BUFFER_SIZE * 2
            val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), BUFFER_SIZE))
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))

            // 1. Read REQ_V2 connection handshake from Receiver
            val protocolTag = input.readUTF()
            if (protocolTag != PROTOCOL_REQ_V2) {
                return@withContext false
            }
            val reqJson = JSONObject(input.readUTF())
            val requesterName = reqJson.optString("name", "Nearby Receiver").ifBlank { "Nearby Receiver" }
            val source = reqJson.optString("source", "radar")
            val requesterIp = socket.inetAddress?.hostAddress ?: ""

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

            // 3. Emit initial Transferring state immediately
            emitTransferProgress(
                isSender = true,
                currentFileName = videos.first().title,
                fileIndex = 1,
                totalFiles = videos.size,
                bytesTransferred = 0L,
                totalBytes = effectiveTotalBytes,
                speedMBps = 0f,
                currentFileBytes = 0L,
                currentFileTotal = videos.first().fileSize,
                queueItems = queueItems.also {
                    if (it.isNotEmpty()) it[0] = it[0].copy(status = ShareQueueFileStatus.ACTIVE)
                }
            )

            // 4. Stream Each Video
            val buffer = ByteArray(BUFFER_SIZE)
            var lastSpeedCalcTime = System.currentTimeMillis()
            var bytesSinceLastCalc = 0L
            var smoothedSpeedMBps = 0f

            videos.forEachIndexed { index, video ->
                val inputStream: InputStream? = try {
                    if (video.uri.startsWith("content://")) {
                        context.contentResolver.openInputStream(Uri.parse(video.uri))
                    } else {
                        val file = File(video.folderPath, video.filename)
                        if (file.exists()) FileInputStream(file) else null
                    }
                } catch (_: Exception) {
                    null
                }

                if (inputStream == null) {
                    out.writeLong(0L)
                    out.flush()
                    effectiveTotalBytes = (effectiveTotalBytes - video.fileSize).coerceAtLeast(1L)
                    queueItems[index] = queueItems[index].copy(
                        status = ShareQueueFileStatus.SKIPPED,
                        fileProgress = 0f
                    )
                    emitTransferProgress(
                        isSender = true,
                        currentFileName = video.title,
                        fileIndex = index + 1,
                        totalFiles = videos.size,
                        bytesTransferred = totalBytesSent,
                        totalBytes = effectiveTotalBytes,
                        speedMBps = smoothedSpeedMBps,
                        currentFileBytes = 0L,
                        currentFileTotal = video.fileSize,
                        queueItems = queueItems
                    )
                    return@forEachIndexed
                }

                queueItems[index] = queueItems[index].copy(
                    status = ShareQueueFileStatus.ACTIVE,
                    fileProgress = 0f
                )
                val fileTotal = video.fileSize.coerceAtLeast(1L)
                var currentFileSent = 0L

                emitTransferProgress(
                    isSender = true,
                    currentFileName = video.title,
                    fileIndex = index + 1,
                    totalFiles = videos.size,
                    bytesTransferred = totalBytesSent,
                    totalBytes = effectiveTotalBytes,
                    speedMBps = smoothedSpeedMBps,
                    currentFileBytes = 0L,
                    currentFileTotal = fileTotal,
                    queueItems = queueItems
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
                            queueItems[index] = queueItems[index].copy(
                                status = ShareQueueFileStatus.ACTIVE,
                                fileProgress = fileProg
                            )
                            emitTransferProgress(
                                isSender = true,
                                currentFileName = video.title,
                                fileIndex = index + 1,
                                totalFiles = videos.size,
                                bytesTransferred = totalBytesSent,
                                totalBytes = effectiveTotalBytes,
                                speedMBps = smoothedSpeedMBps,
                                currentFileBytes = currentFileSent,
                                currentFileTotal = fileTotal,
                                queueItems = queueItems
                            )
                        }
                    }
                }
                out.flush()

                if (!isActive) {
                    throw CancellationException("Sender stopped transfer")
                }

                sentVideos.add(video)
                queueItems[index] = queueItems[index].copy(
                    status = ShareQueueFileStatus.COMPLETED,
                    fileProgress = 1f
                )
                emitTransferProgress(
                    isSender = true,
                    currentFileName = video.title,
                    fileIndex = index + 1,
                    totalFiles = videos.size,
                    bytesTransferred = totalBytesSent,
                    totalBytes = effectiveTotalBytes,
                    speedMBps = smoothedSpeedMBps,
                    currentFileBytes = currentFileSent,
                    currentFileTotal = fileTotal,
                    queueItems = queueItems
                )
            }

            val durationSeconds = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
            _sessionState.value = TransferSessionState.Completed(
                isSender = true,
                transferredVideos = sentVideos.ifEmpty { videos },
                totalBytes = totalBytesSent,
                durationSeconds = durationSeconds
            )
            true
        } catch (_: CancellationException) {
            _incomingRequest.value = null
            pendingApprovalDeferred = null
            true
        } catch (e: Exception) {
            _incomingRequest.value = null
            pendingApprovalDeferred = null
            if (isActive && _sessionState.value !is TransferSessionState.Idle) {
                _sessionState.value = TransferSessionState.Error("Transfer interrupted: ${e.message ?: "Connection lost"}")
            }
            true
        } finally {
            releaseWifiLock()
            runCatching { socket.close() }
        }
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
            var grandTotalReceived = 0L

            try {
                val resolvedIp = if (peer.ipAddress.isNotBlank()) {
                    peer.ipAddress
                } else {
                    discoveryEngine.connectWifiDirectAndResolveHostIp(peer)
                        ?: throw IOException("Could not establish Wi-Fi Direct link with ${peer.deviceName}")
                }

                discoveryEngine.stopDiscovery(keepP2pGroup = true)
                acquireWifiLock()

                socket = Socket().apply {
                    soTimeout = 50_000
                    tcpNoDelay = true
                    keepAlive = true
                    receiveBufferSize = BUFFER_SIZE * 2
                }
                socket.connect(InetSocketAddress(resolvedIp, peer.port), 12_000)
                clientSocket = socket
                activeTransferSocket = socket

                val input = DataInputStream(BufferedInputStream(socket.getInputStream(), BUFFER_SIZE))
                val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

                // 1. Send REQ_V2 handshake request
                out.writeUTF(PROTOCOL_REQ_V2)
                val reqObj = JSONObject().apply {
                    put("name", deviceName)
                    put("id", discoveryEngine.localDeviceId)
                    put("source", if (requireApproval) "radar" else "qr")
                }
                out.writeUTF(reqObj.toString())
                out.flush()

                if (requireApproval) {
                    _sessionState.value = TransferSessionState.AwaitingApproval(peer.deviceName, resolvedIp)
                }

                val decision = input.readUTF()
                if (decision != PROTOCOL_ACCEPTED) {
                    runCatching { socket.close() }
                    _shareNotice.value = "${peer.deviceName} declined the transfer request."
                    startScanning()
                    return@launch
                }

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
                    queueItems = queueItems
                )

                // 4. Receive Stream for Each File
                val buffer = ByteArray(BUFFER_SIZE)
                var lastSpeedCalcTime = System.currentTimeMillis()
                var bytesSinceLastCalc = 0L
                var smoothedSpeedMBps = 0f

                fileMetas.forEachIndexed { index, meta ->
                    val fileLength = input.readLong()
                    if (fileLength <= 0L) {
                        expectedGrandTotalBytes = (expectedGrandTotalBytes - meta.fileSize).coerceAtLeast(1L)
                        queueItems[index] = queueItems[index].copy(
                            status = ShareQueueFileStatus.SKIPPED,
                            fileProgress = 0f
                        )
                        emitTransferProgress(
                            isSender = false,
                            currentFileName = meta.title,
                            fileIndex = index + 1,
                            totalFiles = fileMetas.size,
                            bytesTransferred = grandTotalReceived,
                            totalBytes = expectedGrandTotalBytes,
                            speedMBps = smoothedSpeedMBps,
                            currentFileBytes = 0L,
                            currentFileTotal = meta.fileSize,
                            queueItems = queueItems
                        )
                        return@forEachIndexed
                    }

                    queueItems[index] = queueItems[index].copy(
                        status = ShareQueueFileStatus.ACTIVE,
                        fileProgress = 0f
                    )
                    emitTransferProgress(
                        isSender = false,
                        currentFileName = meta.title,
                        fileIndex = index + 1,
                        totalFiles = fileMetas.size,
                        bytesTransferred = grandTotalReceived,
                        totalBytes = expectedGrandTotalBytes,
                        speedMBps = smoothedSpeedMBps,
                        currentFileBytes = 0L,
                        currentFileTotal = fileLength,
                        queueItems = queueItems
                    )

                    val targetFile = resolveSafeUniqueTargetFile(destDir, meta.filename, meta.format)
                    var currentFileReceived = 0L
                    var transferCompleted = false
                    try {
                        FileOutputStream(targetFile).use { fileOut ->
                            var remaining = fileLength
                            while (remaining > 0 && isActive) {
                                val toRead = remaining.coerceAtMost(BUFFER_SIZE.toLong()).toInt()
                                val read = input.read(buffer, 0, toRead)
                                if (read == -1) break
                                fileOut.write(buffer, 0, read)
                                remaining -= read
                                currentFileReceived += read
                                grandTotalReceived += read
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
                                    queueItems[index] = queueItems[index].copy(
                                        status = ShareQueueFileStatus.ACTIVE,
                                        fileProgress = fileProg
                                    )
                                    emitTransferProgress(
                                        isSender = false,
                                        currentFileName = meta.title,
                                        fileIndex = index + 1,
                                        totalFiles = fileMetas.size,
                                        bytesTransferred = grandTotalReceived,
                                        totalBytes = expectedGrandTotalBytes,
                                        speedMBps = smoothedSpeedMBps,
                                        currentFileBytes = currentFileReceived,
                                        currentFileTotal = fileLength,
                                        queueItems = queueItems
                                    )
                                }
                            }
                            fileOut.flush()
                            if (remaining != 0L) {
                                throw IOException("Incomplete transfer for ${meta.title}: $remaining bytes remaining")
                            }
                            transferCompleted = true
                        }
                    } finally {
                        if (!transferCompleted && targetFile.exists()) {
                            targetFile.delete()
                        }
                    }

                    val importedVideo = mediaRepository.importReceivedVideo(
                        file = targetFile,
                        title = meta.title,
                        mimeType = meta.mimeType,
                        duration = meta.duration
                    )
                    receivedVideosList.add(importedVideo)
                    queueItems[index] = queueItems[index].copy(
                        status = ShareQueueFileStatus.COMPLETED,
                        fileProgress = 1f
                    )
                    emitTransferProgress(
                        isSender = false,
                        currentFileName = meta.title,
                        fileIndex = index + 1,
                        totalFiles = fileMetas.size,
                        bytesTransferred = grandTotalReceived,
                        totalBytes = expectedGrandTotalBytes,
                        speedMBps = smoothedSpeedMBps,
                        currentFileBytes = currentFileReceived,
                        currentFileTotal = fileLength,
                        queueItems = queueItems
                    )
                }

                val durationSeconds = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
                _sessionState.value = TransferSessionState.Completed(
                    isSender = false,
                    transferredVideos = receivedVideosList,
                    totalBytes = grandTotalReceived,
                    durationSeconds = durationSeconds
                )
            } catch (_: CancellationException) {
                // Cancelled cleanly by user
            } catch (e: Exception) {
                if (isActive && _sessionState.value !is TransferSessionState.Idle) {
                    _sessionState.value = TransferSessionState.Error("Connection failed: ${e.message ?: "Peer unreachable"}")
                }
            } finally {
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
        queueItems: List<ShareQueueItem>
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
                queueItems = queueItems.toList()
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
