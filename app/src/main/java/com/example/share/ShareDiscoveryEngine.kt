package com.example.share

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Multi-transport real peer discovery engine combining:
 * 1. Wi-Fi Direct DNS-SD (`WifiP2pManager`) for routerless peer-to-peer discovery & group setup
 * 2. Android NSD / mDNS (`NsdManager`) for reliable zero-conf discovery over LAN/Hotspot
 * 3. Subnet UDP beacons (Sender & Receiver presence) + `WifiManager.MulticastLock` + TTL liveness pruning
 */
class ShareDiscoveryEngine(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    private val deviceNameProvider: () -> String
) {
    companion object {
        const val NSD_SERVICE_TYPE = "_towatch._tcp."
        const val P2P_SERVICE_TYPE = "_towatch._tcp"
        const val P2P_INSTANCE_PREFIX = "ToWatch"
    }

    val localDeviceId: String = UUID.randomUUID().toString().replace("-", "").take(10)

    private val _discoveredPeers = MutableStateFlow<List<ShareDevicePeer>>(emptyList())
    val discoveredPeers: StateFlow<List<ShareDevicePeer>> = _discoveredPeers.asStateFlow()

    private val _discoveryStatus = MutableStateFlow(ShareDiscoveryStatus())
    val discoveryStatus: StateFlow<ShareDiscoveryStatus> = _discoveryStatus.asStateFlow()

    private val peerMutex = Mutex()
    private val nsdResolveMutex = Mutex()

    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile
    private var udpListenSocket: DatagramSocket? = null
    private var udpBroadcastJob: Job? = null
    private var udpListenJob: Job? = null
    private var ttlPruneJob: Job? = null
    private var p2pRefreshJob: Job? = null

    private var nsdManager: NsdManager? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    @Volatile
    private var isNsdRegistered = false
    @Volatile
    private var isNsdDiscovering = false

    private var wifiP2pManager: WifiP2pManager? = null
    private var wifiP2pChannel: WifiP2pManager.Channel? = null
    private var p2pReceiver: BroadcastReceiver? = null
    private var pendingP2pConnectionDeferred: CompletableDeferred<WifiP2pInfo?>? = null
    private val p2pTxtCache = ConcurrentHashMap<String, Map<String, String>>()

    private var currentActiveRole: PeerRole? = null
    private var currentHostingPort: Int = ToWatchShareManager.DEFAULT_TRANSFER_PORT
    private var currentFileCount: Int = 0
    private var currentTotalBytes: Long = 0L

    fun hasNearbyWifiPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun startHostingDiscovery(port: Int, fileCount: Int, totalBytes: Long) {
        stopDiscovery()
        currentActiveRole = PeerRole.SENDER
        currentHostingPort = port
        currentFileCount = fileCount
        currentTotalBytes = totalBytes
        _discoveredPeers.value = emptyList()

        acquireMulticastLock()
        startUdpBroadcasterForSender(port, fileCount, totalBytes)
        startUdpListener(targetRole = PeerRole.RECEIVER)
        startNsd(role = PeerRole.SENDER, port = port, fileCount = fileCount, totalBytes = totalBytes)
        startWifiDirect(role = PeerRole.SENDER, port = port, fileCount = fileCount, totalBytes = totalBytes)
        startTtlPruner()
        updateStatus()
    }

    fun startScanningDiscovery() {
        stopDiscovery()
        currentActiveRole = PeerRole.RECEIVER
        _discoveredPeers.value = emptyList()

        acquireMulticastLock()
        startUdpBroadcasterForReceiver()
        startUdpListener(targetRole = PeerRole.SENDER)
        startNsd(role = PeerRole.RECEIVER, port = ToWatchShareManager.UDP_BEACON_PORT + 1, fileCount = 0, totalBytes = 0L)
        startWifiDirect(role = PeerRole.RECEIVER, port = ToWatchShareManager.UDP_BEACON_PORT + 1, fileCount = 0, totalBytes = 0L)
        startTtlPruner()
        updateStatus()
    }

    /**
     * Called immediately after the user grants NEARBY_WIFI_DEVICES / ACCESS_FINE_LOCATION runtime permission
     * so Wi-Fi Direct spins up smoothly without interrupting active LAN scans.
     */
    fun refreshPermissionsAndStartWifiDirectIfActive() {
        val role = currentActiveRole ?: return
        updateStatus()
        if (hasNearbyWifiPermission() && !_discoveryStatus.value.wifiDirectActive) {
            startWifiDirect(
                role = role,
                port = currentHostingPort,
                fileCount = currentFileCount,
                totalBytes = currentTotalBytes
            )
            updateStatus()
        }
    }

    /**
     * Connects to a Wi-Fi Direct peer (when direct LAN IP is missing) and returns the Group Owner IP.
     */
    @SuppressLint("MissingPermission")
    suspend fun connectWifiDirectAndResolveHostIp(peer: ShareDevicePeer): String? {
        if (peer.ipAddress.isNotBlank()) return peer.ipAddress
        val p2pAddr = peer.p2pDeviceAddress ?: return null
        val manager = wifiP2pManager ?: return null
        val channel = wifiP2pChannel ?: return null
        if (!hasNearbyWifiPermission()) return null

        val deferred = CompletableDeferred<WifiP2pInfo?>()
        pendingP2pConnectionDeferred?.cancel()
        pendingP2pConnectionDeferred = deferred

        val config = WifiP2pConfig().apply {
            deviceAddress = p2pAddr
            wps.setup = WpsInfo.PBC
            // Bias receiver NOT to become Group Owner so the Sender stays Group Owner (192.168.49.1)
            groupOwnerIntent = 0
        }

        val initiated = CompletableDeferred<Boolean>()
        try {
            manager.connect(channel, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    initiated.complete(true)
                }

                override fun onFailure(reason: Int) {
                    initiated.complete(false)
                }
            })
        } catch (_: SecurityException) {
            initiated.complete(false)
        } catch (_: Exception) {
            initiated.complete(false)
        }

        val didInitiate = withTimeoutOrNull(5_000L) { initiated.await() } ?: false
        if (!didInitiate) {
            pendingP2pConnectionDeferred = null
            return null
        }

        val info = withTimeoutOrNull(25_000L) { deferred.await() }
        pendingP2pConnectionDeferred = null
        if (info == null || !info.groupFormed) return null

        return if (!info.isGroupOwner) {
            info.groupOwnerAddress?.hostAddress
        } else {
            // Rare fallback: if this Receiver won Group Owner negotiation, listen briefly for the peer's UDP beacon
            // on the newly formed p2p subnet so we still resolve the Sender's IP automatically.
            awaitPeerIpOnP2pSubnet(peer.deviceId)
        }
    }

    private suspend fun awaitPeerIpOnP2pSubnet(targetDeviceId: String): String? {
        return withTimeoutOrNull(8_000L) {
            while (isActive) {
                val matched = _discoveredPeers.value.firstOrNull {
                    it.deviceId == targetDeviceId && it.ipAddress.isNotBlank()
                }
                if (matched != null) return@withTimeoutOrNull matched.ipAddress
                delay(250)
            }
            null
        }
    }

    fun stopDiscovery(keepP2pGroup: Boolean = false) {
        currentActiveRole = null

        udpBroadcastJob?.cancel()
        udpBroadcastJob = null
        val activeUdpSocket = udpListenSocket
        udpListenSocket = null
        if (activeUdpSocket != null) {
            coroutineScope.launch {
                runCatching { activeUdpSocket.close() }
            }
        }
        udpListenJob?.cancel()
        udpListenJob = null
        ttlPruneJob?.cancel()
        ttlPruneJob = null
        p2pRefreshJob?.cancel()
        p2pRefreshJob = null

        pendingP2pConnectionDeferred?.cancel()
        pendingP2pConnectionDeferred = null

        stopNsd()
        stopWifiDirect(removeGroup = !keepP2pGroup)
        releaseMulticastLock()
        p2pTxtCache.clear()
        _discoveredPeers.value = emptyList()
        _discoveryStatus.value = ShareDiscoveryStatus(hasNearbyPermission = hasNearbyWifiPermission())
    }

    private fun acquireMulticastLock() {
        try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wifiManager != null && multicastLock == null) {
                multicastLock = wifiManager.createMulticastLock("ToWatchShareMulticast").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        } catch (_: Exception) {
        }
        multicastLock = null
    }

    private fun startUdpBroadcasterForSender(port: Int, fileCount: Int, totalBytes: Long) {
        udpBroadcastJob = coroutineScope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                val safeName = sanitizeBeaconName(deviceNameProvider())
                val message = "TOWATCH_BEACON_V2:$safeName:$port:$fileCount:$totalBytes:$localDeviceId"
                val data = message.toByteArray(Charsets.UTF_8)

                while (isActive) {
                    sendUdpToAllBroadcastTargets(socket, data)
                    delay(1000)
                }
            } catch (_: Exception) {
            } finally {
                socket?.close()
            }
        }
    }

    private fun startUdpBroadcasterForReceiver() {
        udpBroadcastJob = coroutineScope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                val safeName = sanitizeBeaconName(deviceNameProvider())
                val message = "TOWATCH_RX:$safeName:$localDeviceId"
                val data = message.toByteArray(Charsets.UTF_8)

                while (isActive) {
                    sendUdpToAllBroadcastTargets(socket, data)
                    delay(1350)
                }
            } catch (_: Exception) {
            } finally {
                socket?.close()
            }
        }
    }

    private fun sendUdpToAllBroadcastTargets(socket: DatagramSocket, data: ByteArray) {
        val targets = linkedSetOf<InetAddress>()
        try {
            targets.add(InetAddress.getByName("255.255.255.255"))
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .forEach { intf ->
                    intf.interfaceAddresses.forEach { ifaceAddr ->
                        ifaceAddr.broadcast?.let { bcast ->
                            if (bcast is Inet4Address) targets.add(bcast)
                        }
                    }
                }
        } catch (_: Exception) {
        }

        targets.forEach { target ->
            try {
                socket.send(DatagramPacket(data, data.size, target, ToWatchShareManager.UDP_BEACON_PORT))
            } catch (_: Exception) {
            }
        }
    }

    private fun startUdpListener(targetRole: PeerRole) {
        udpListenJob = coroutineScope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(ToWatchShareManager.UDP_BEACON_PORT))
                    broadcast = true
                }
                udpListenSocket = socket
                updateStatus(udpActive = true)
                val buffer = ByteArray(1024)

                while (isActive) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val sourceIp = packet.address?.hostAddress ?: continue
                    val message = String(packet.data, 0, packet.length, Charsets.UTF_8)

                    val peer = when (targetRole) {
                        PeerRole.SENDER -> ShareRadarLayoutHelper.parseSenderBeacon(
                            message = message,
                            sourceIp = sourceIp,
                            localDeviceId = localDeviceId
                        )
                        PeerRole.RECEIVER -> ShareRadarLayoutHelper.parseReceiverBeacon(
                            message = message,
                            sourceIp = sourceIp,
                            localDeviceId = localDeviceId
                        )
                    }
                    if (peer != null) {
                        upsertPeer(peer)
                    }
                }
            } catch (_: Exception) {
                // Socket closed cleanly or port busy
            } finally {
                if (udpListenSocket === socket) {
                    udpListenSocket = null
                }
                runCatching { socket?.close() }
                if (currentActiveRole == null) {
                    updateStatus(udpActive = false)
                }
            }
        }
    }

    private fun startNsd(role: PeerRole, port: Int, fileCount: Int, totalBytes: Long) {
        try {
            val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = manager

            val serviceInfo = NsdServiceInfo().apply {
                serviceName = "ToWatch-$localDeviceId"
                serviceType = NSD_SERVICE_TYPE
                setPort(port)
                setAttribute("id", localDeviceId)
                setAttribute("name", sanitizeBeaconName(deviceNameProvider()))
                setAttribute("role", if (role == PeerRole.SENDER) "sender" else "receiver")
                setAttribute("count", fileCount.toString())
                setAttribute("size", totalBytes.toString())
            }

            val regListener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) {
                    isNsdRegistered = true
                }

                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                    isNsdRegistered = false
                }

                override fun onServiceUnregistered(info: NsdServiceInfo) {
                    isNsdRegistered = false
                }

                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                    isNsdRegistered = false
                }
            }
            nsdRegistrationListener = regListener
            isNsdRegistered = true
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, regListener)

            val targetRoleStr = if (role == PeerRole.SENDER) "receiver" else "sender"
            val discListener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {
                    isNsdDiscovering = true
                    updateStatus(nsdActive = true)
                }

                override fun onServiceFound(service: NsdServiceInfo) {
                    if (!service.serviceType.contains("_towatch")) return
                    if (service.serviceName.endsWith(localDeviceId)) return
                    resolveNsdServiceSequentially(manager, service, targetRoleStr)
                }

                override fun onServiceLost(service: NsdServiceInfo) {
                    val lostId = service.serviceName.substringAfter("ToWatch-", "")
                    if (lostId.isNotBlank()) {
                        coroutineScope.launch { removePeerById(lostId) }
                    }
                }

                override fun onDiscoveryStopped(serviceType: String) {
                    isNsdDiscovering = false
                    updateStatus(nsdActive = false)
                }

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    isNsdDiscovering = false
                    updateStatus(nsdActive = false)
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    isNsdDiscovering = false
                }
            }
            nsdDiscoveryListener = discListener
            isNsdDiscovering = true
            manager.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discListener)
        } catch (_: Exception) {
            isNsdRegistered = false
            isNsdDiscovering = false
            updateStatus(nsdActive = false)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNsdServiceSequentially(
        manager: NsdManager,
        service: NsdServiceInfo,
        targetRoleStr: String
    ) {
        coroutineScope.launch {
            nsdResolveMutex.withLock {
                val resolvedDeferred = CompletableDeferred<NsdServiceInfo?>()
                try {
                    manager.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                            resolvedDeferred.complete(null)
                        }

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            resolvedDeferred.complete(serviceInfo)
                        }
                    })
                } catch (_: Exception) {
                    resolvedDeferred.complete(null)
                }

                val resolved = withTimeoutOrNull(3_000L) { resolvedDeferred.await() } ?: return@withLock
                val attrs = resolved.attributes
                val remoteId = attrs["id"]?.let { String(it, Charsets.UTF_8) } ?: resolved.serviceName
                if (remoteId == localDeviceId) return@withLock

                val remoteRole = attrs["role"]?.let { String(it, Charsets.UTF_8) } ?: "sender"
                if (remoteRole != targetRoleStr) return@withLock

                val hostIp = resolved.host?.hostAddress ?: return@withLock
                val remoteName = attrs["name"]?.let { String(it, Charsets.UTF_8) } ?: resolved.serviceName
                val count = attrs["count"]?.let { String(it, Charsets.UTF_8).toIntOrNull() } ?: 0
                val size = attrs["size"]?.let { String(it, Charsets.UTF_8).toLongOrNull() } ?: 0L

                val peer = ShareDevicePeer(
                    deviceId = remoteId,
                    deviceName = remoteName,
                    ipAddress = hostIp,
                    port = if (resolved.port > 0) resolved.port else ToWatchShareManager.DEFAULT_TRANSFER_PORT,
                    transportType = PeerTransportType.NSD_MDNS,
                    fileCount = count,
                    totalBytes = size,
                    role = if (remoteRole == "sender") PeerRole.SENDER else PeerRole.RECEIVER,
                    lastSeenAtMs = System.currentTimeMillis()
                )
                upsertPeer(peer)
            }
        }
    }

    private fun stopNsd() {
        val manager = nsdManager ?: return
        if (isNsdRegistered) {
            runCatching { nsdRegistrationListener?.let { manager.unregisterService(it) } }
        }
        if (isNsdDiscovering) {
            runCatching { nsdDiscoveryListener?.let { manager.stopServiceDiscovery(it) } }
        }
        isNsdRegistered = false
        isNsdDiscovering = false
        nsdRegistrationListener = null
        nsdDiscoveryListener = null
        nsdManager = null
    }

    @SuppressLint("MissingPermission")
    private fun startWifiDirect(role: PeerRole, port: Int, fileCount: Int, totalBytes: Long) {
        if (!hasNearbyWifiPermission()) {
            updateStatus(wifiDirectActive = false, statusNote = "Nearby Wi-Fi permission required for Wi-Fi Direct")
            return
        }

        try {
            val manager = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager ?: return
            val channel = manager.initialize(context, Looper.getMainLooper()) {
                wifiP2pChannel = null
                updateStatus(wifiDirectActive = false, statusNote = "Wi-Fi Direct channel disconnected")
            } ?: return
            wifiP2pManager = manager
            wifiP2pChannel = channel

            registerP2pBroadcastReceiver(manager, channel)

            val txtRecord = mapOf(
                "id" to localDeviceId,
                "name" to sanitizeBeaconName(deviceNameProvider()),
                "role" to if (role == PeerRole.SENDER) "sender" else "receiver",
                "port" to port.toString(),
                "count" to fileCount.toString(),
                "size" to totalBytes.toString()
            )
            val serviceInfo = WifiP2pDnsSdServiceInfo.newInstance(
                "${P2P_INSTANCE_PREFIX}_$localDeviceId",
                P2P_SERVICE_TYPE,
                txtRecord
            )

            manager.clearLocalServices(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    manager.addLocalService(channel, serviceInfo, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() {
                            updateStatus(wifiDirectActive = true, statusNote = "Wi-Fi Direct Active")
                        }

                        override fun onFailure(reason: Int) {}
                    })
                }

                override fun onFailure(reason: Int) {
                    manager.addLocalService(channel, serviceInfo, null)
                }
            })

            val targetRoleStr = if (role == PeerRole.SENDER) "receiver" else "sender"
            val txtListener = WifiP2pManager.DnsSdTxtRecordListener { _, record, device ->
                val remoteId = record["id"] ?: return@DnsSdTxtRecordListener
                if (remoteId == localDeviceId) return@DnsSdTxtRecordListener
                p2pTxtCache[device.deviceAddress] = record

                val remoteRole = record["role"] ?: return@DnsSdTxtRecordListener
                if (remoteRole != targetRoleStr) return@DnsSdTxtRecordListener

                val peer = ShareDevicePeer(
                    deviceId = remoteId,
                    deviceName = record["name"]?.takeIf { it.isNotBlank() } ?: device.deviceName.ifBlank { "Nearby Phone" },
                    ipAddress = "",
                    port = record["port"]?.toIntOrNull() ?: ToWatchShareManager.DEFAULT_TRANSFER_PORT,
                    transportType = PeerTransportType.WIFI_DIRECT,
                    p2pDeviceAddress = device.deviceAddress,
                    fileCount = record["count"]?.toIntOrNull() ?: 0,
                    totalBytes = record["size"]?.toLongOrNull() ?: 0L,
                    role = if (remoteRole == "sender") PeerRole.SENDER else PeerRole.RECEIVER,
                    lastSeenAtMs = System.currentTimeMillis()
                )
                coroutineScope.launch { upsertPeer(peer) }
            }

            val servListener = WifiP2pManager.DnsSdServiceResponseListener { _, _, device ->
                val record = p2pTxtCache[device.deviceAddress] ?: return@DnsSdServiceResponseListener
                val remoteId = record["id"] ?: return@DnsSdServiceResponseListener
                if (remoteId == localDeviceId) return@DnsSdServiceResponseListener
                val remoteRole = record["role"] ?: return@DnsSdServiceResponseListener
                if (remoteRole != targetRoleStr) return@DnsSdServiceResponseListener

                val peer = ShareDevicePeer(
                    deviceId = remoteId,
                    deviceName = record["name"]?.takeIf { it.isNotBlank() } ?: device.deviceName.ifBlank { "Nearby Phone" },
                    ipAddress = "",
                    port = record["port"]?.toIntOrNull() ?: ToWatchShareManager.DEFAULT_TRANSFER_PORT,
                    transportType = PeerTransportType.WIFI_DIRECT,
                    p2pDeviceAddress = device.deviceAddress,
                    fileCount = record["count"]?.toIntOrNull() ?: 0,
                    totalBytes = record["size"]?.toLongOrNull() ?: 0L,
                    role = if (remoteRole == "sender") PeerRole.SENDER else PeerRole.RECEIVER,
                    lastSeenAtMs = System.currentTimeMillis()
                )
                coroutineScope.launch { upsertPeer(peer) }
            }

            manager.setDnsSdResponseListeners(channel, servListener, txtListener)

            val serviceRequest = WifiP2pDnsSdServiceRequest.newInstance()
            manager.clearServiceRequests(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    manager.addServiceRequest(channel, serviceRequest, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() {
                            triggerWifiDirectSweep(manager, channel)
                        }

                        override fun onFailure(reason: Int) {}
                    })
                }

                override fun onFailure(reason: Int) {
                    manager.addServiceRequest(channel, serviceRequest, null)
                    triggerWifiDirectSweep(manager, channel)
                }
            })

            p2pRefreshJob?.cancel()
            p2pRefreshJob = coroutineScope.launch {
                while (isActive) {
                    delay(7_500L)
                    if (hasNearbyWifiPermission()) {
                        triggerWifiDirectSweep(manager, channel)
                    }
                }
            }
        } catch (_: SecurityException) {
            updateStatus(wifiDirectActive = false, statusNote = "Nearby Wi-Fi permission denied")
        } catch (_: Exception) {
            updateStatus(wifiDirectActive = false, statusNote = "Wi-Fi Direct unavailable")
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerWifiDirectSweep(manager: WifiP2pManager, channel: WifiP2pManager.Channel) {
        try {
            manager.discoverServices(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    updateStatus(wifiDirectActive = true, statusNote = "Wi-Fi Direct Active")
                }

                override fun onFailure(reason: Int) {
                    if (reason == WifiP2pManager.P2P_UNSUPPORTED) {
                        updateStatus(wifiDirectActive = false, statusNote = "Wi-Fi Direct unsupported")
                    }
                }
            })
            manager.discoverPeers(channel, null)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerP2pBroadcastReceiver(manager: WifiP2pManager, channel: WifiP2pManager.Channel) {
        if (p2pReceiver != null) return

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                when (intent.action) {
                    WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                        val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                        val enabled = state == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                        updateStatus(
                            wifiDirectActive = enabled,
                            statusNote = if (enabled) "Wi-Fi Direct Active" else "Turn on Wi-Fi for Wi-Fi Direct"
                        )
                    }

                    WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                        if (hasNearbyWifiPermission()) {
                            try {
                                manager.requestPeers(channel) { peerList ->
                                    val role = currentActiveRole ?: return@requestPeers
                                    val targetRoleStr = if (role == PeerRole.SENDER) "receiver" else "sender"
                                    val matchingCached = peerList.deviceList.mapNotNull { dev: WifiP2pDevice ->
                                        val txt = p2pTxtCache[dev.deviceAddress] ?: return@mapNotNull null
                                        val remoteId = txt["id"] ?: return@mapNotNull null
                                        if (txt["role"] != targetRoleStr) return@mapNotNull null
                                        ShareDevicePeer(
                                            deviceId = remoteId,
                                            deviceName = txt["name"]?.takeIf { it.isNotBlank() } ?: dev.deviceName,
                                            ipAddress = "",
                                            port = txt["port"]?.toIntOrNull() ?: ToWatchShareManager.DEFAULT_TRANSFER_PORT,
                                            transportType = PeerTransportType.WIFI_DIRECT,
                                            p2pDeviceAddress = dev.deviceAddress,
                                            fileCount = txt["count"]?.toIntOrNull() ?: 0,
                                            totalBytes = txt["size"]?.toLongOrNull() ?: 0L,
                                            role = if (targetRoleStr == "sender") PeerRole.SENDER else PeerRole.RECEIVER,
                                            lastSeenAtMs = System.currentTimeMillis()
                                        )
                                    }
                                    if (matchingCached.isNotEmpty()) {
                                        coroutineScope.launch {
                                            matchingCached.forEach { upsertPeer(it) }
                                        }
                                    }
                                }
                            } catch (_: Exception) {
                            }
                        }
                    }

                    WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                        try {
                            manager.requestConnectionInfo(channel) { info ->
                                if (info != null && info.groupFormed) {
                                    pendingP2pConnectionDeferred?.complete(info)
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }

        try {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            p2pReceiver = receiver
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopWifiDirect(removeGroup: Boolean) {
        p2pReceiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (_: Exception) {
            }
        }
        p2pReceiver = null

        val manager = wifiP2pManager
        val channel = wifiP2pChannel
        if (manager != null && channel != null) {
            try {
                manager.clearLocalServices(channel, null)
                manager.clearServiceRequests(channel, null)
                manager.stopPeerDiscovery(channel, null)
                if (removeGroup) {
                    manager.removeGroup(channel, null)
                }
            } catch (_: Exception) {
            }
        }
        wifiP2pManager = null
        wifiP2pChannel = null
    }

    private fun startTtlPruner() {
        ttlPruneJob = coroutineScope.launch {
            while (isActive) {
                delay(1_500L)
                peerMutex.withLock {
                    val pruned = ShareRadarLayoutHelper.pruneStalePeers(_discoveredPeers.value)
                    if (pruned.size != _discoveredPeers.value.size) {
                        _discoveredPeers.value = pruned
                    }
                }
            }
        }
    }

    private suspend fun upsertPeer(peer: ShareDevicePeer) {
        peerMutex.withLock {
            _discoveredPeers.value = ShareRadarLayoutHelper.mergeDiscoveredPeer(_discoveredPeers.value, peer)
        }
    }

    private suspend fun removePeerById(deviceId: String) {
        peerMutex.withLock {
            _discoveredPeers.value = _discoveredPeers.value.filterNot { it.deviceId == deviceId }
        }
    }

    private fun updateStatus(
        wifiDirectActive: Boolean = _discoveryStatus.value.wifiDirectActive,
        nsdActive: Boolean = _discoveryStatus.value.nsdActive,
        udpActive: Boolean = _discoveryStatus.value.udpActive,
        statusNote: String = _discoveryStatus.value.statusNote
    ) {
        _discoveryStatus.value = ShareDiscoveryStatus(
            wifiDirectActive = wifiDirectActive,
            nsdActive = nsdActive,
            udpActive = udpActive,
            hasNearbyPermission = hasNearbyWifiPermission(),
            statusNote = statusNote
        )
    }

    private fun sanitizeBeaconName(raw: String): String {
        return raw.replace(':', ' ').trim().ifBlank { "To Watch Device" }.take(28)
    }
}
