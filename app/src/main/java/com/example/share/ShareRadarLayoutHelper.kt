package com.example.share

import kotlin.math.abs
import kotlin.math.absoluteValue

data class RadarPeerSlot(
    val peer: ShareDevicePeer,
    val angleDeg: Float,
    val radiusFraction: Float
)

object ShareRadarLayoutHelper {

    private const val MIN_ANGULAR_SEPARATION_DEG = 40f

    /**
     * Maps real discovered peers to deterministic, collision-free polar radar coordinates.
     * Inner orbit (0.48f) represents fast direct Wi-Fi/Hotspot LAN peers;
     * Outer orbit (0.76f) represents routerless Wi-Fi Direct peers.
     */
    fun computePeerSlots(peers: List<ShareDevicePeer>): List<RadarPeerSlot> {
        if (peers.isEmpty()) return emptyList()

        val sorted = peers.sortedBy { it.deviceId }
        val placedAngles = mutableListOf<Float>()

        return sorted.map { peer ->
            val baseAngle = ((peer.deviceId.hashCode().absoluteValue % 360) + 25) % 360
            var candidateAngle = baseAngle.toFloat()

            var attempts = 0
            while (attempts < 12 && placedAngles.any { angularDistance(it, candidateAngle) < MIN_ANGULAR_SEPARATION_DEG }) {
                candidateAngle = (candidateAngle + 34f) % 360f
                attempts++
            }
            placedAngles.add(candidateAngle)

            val radiusFraction = when (peer.transportType) {
                PeerTransportType.LAN_UDP,
                PeerTransportType.NSD_MDNS,
                PeerTransportType.QR_DIRECT -> 0.48f
                PeerTransportType.WIFI_DIRECT -> 0.76f
            }

            RadarPeerSlot(
                peer = peer,
                angleDeg = candidateAngle,
                radiusFraction = radiusFraction
            )
        }
    }

    /**
     * Computes 0f..1f phosphor glow intensity when the sonar sweep needle passes [nodeAngleDeg].
     */
    fun computeSweepPingIntensity(sweepAngleDeg: Float, nodeAngleDeg: Float): Float {
        val diff = ((sweepAngleDeg - nodeAngleDeg) % 360f + 360f) % 360f
        return if (diff in 0f..80f) {
            (1f - (diff / 80f)).coerceIn(0f, 1f)
        } else {
            0f
        }
    }

    private fun angularDistance(a: Float, b: Float): Float {
        val diff = abs(a - b) % 360f
        return if (diff > 180f) 360f - diff else diff
    }

    /**
     * Parses Sender UDP beacon packets (both V2 with deviceId and legacy V1 format).
     * V2: TOWATCH_BEACON_V2:<name>:<port>:<fileCount>:<totalBytes>:<deviceId>
     * V1: TOWATCH_BEACON:<name>:<port>:<fileCount>:<totalBytes>
     */
    fun parseSenderBeacon(
        message: String,
        sourceIp: String,
        localDeviceId: String,
        nowMs: Long = System.currentTimeMillis()
    ): ShareDevicePeer? {
        if (sourceIp.isBlank()) return null

        if (message.startsWith("TOWATCH_BEACON_V2:")) {
            val parts = message.split(':')
            if (parts.size >= 6) {
                val peerName = parts[1].trim().ifBlank { "To Watch Sender" }
                val port = parts[2].toIntOrNull()?.takeIf { it in 1..65535 }
                    ?: ToWatchShareManager.DEFAULT_TRANSFER_PORT
                val fileCount = parts[3].toIntOrNull() ?: 0
                val totalBytes = parts[4].toLongOrNull() ?: 0L
                val deviceId = parts[5].trim().ifBlank { "peer_${sourceIp}_$port" }
                if (deviceId == localDeviceId) return null

                return ShareDevicePeer(
                    deviceId = deviceId,
                    deviceName = peerName,
                    ipAddress = sourceIp,
                    port = port,
                    transportType = PeerTransportType.LAN_UDP,
                    fileCount = fileCount,
                    totalBytes = totalBytes,
                    role = PeerRole.SENDER,
                    lastSeenAtMs = nowMs
                )
            }
        } else if (message.startsWith("TOWATCH_BEACON:")) {
            val parts = message.split(':')
            if (parts.size >= 4) {
                val peerName = parts[1].trim().ifBlank { "To Watch Sender" }
                val port = parts[2].toIntOrNull()?.takeIf { it in 1..65535 }
                    ?: ToWatchShareManager.DEFAULT_TRANSFER_PORT
                val fileCount = parts[3].toIntOrNull() ?: 0
                val totalBytes = parts.getOrNull(4)?.toLongOrNull() ?: 0L
                val deviceId = "peer_${sourceIp}_$port"

                return ShareDevicePeer(
                    deviceId = deviceId,
                    deviceName = peerName,
                    ipAddress = sourceIp,
                    port = port,
                    transportType = PeerTransportType.LAN_UDP,
                    fileCount = fileCount,
                    totalBytes = totalBytes,
                    role = PeerRole.SENDER,
                    lastSeenAtMs = nowMs
                )
            }
        }
        return null
    }

    /**
     * Parses Receiver UDP presence packets so Sender's live radar displays nearby Receivers.
     * Format: TOWATCH_RX:<name>:<deviceId>
     */
    fun parseReceiverBeacon(
        message: String,
        sourceIp: String,
        localDeviceId: String,
        nowMs: Long = System.currentTimeMillis()
    ): ShareDevicePeer? {
        if (sourceIp.isBlank() || !message.startsWith("TOWATCH_RX:")) return null
        val parts = message.split(':')
        if (parts.size < 3) return null
        val peerName = parts[1].trim().ifBlank { "To Watch Receiver" }
        val deviceId = parts[2].trim().ifBlank { "rx_$sourceIp" }
        if (deviceId == localDeviceId) return null

        return ShareDevicePeer(
            deviceId = deviceId,
            deviceName = peerName,
            ipAddress = sourceIp,
            port = ToWatchShareManager.DEFAULT_TRANSFER_PORT,
            transportType = PeerTransportType.LAN_UDP,
            role = PeerRole.RECEIVER,
            lastSeenAtMs = nowMs
        )
    }

    /**
     * Merges a newly observed peer into the existing list, deduplicating by [ShareDevicePeer.deviceId]
     * or matching IP/P2P address while preferring direct LAN IP connectivity over P2P-only.
     */
    fun mergeDiscoveredPeer(
        existing: List<ShareDevicePeer>,
        incoming: ShareDevicePeer
    ): List<ShareDevicePeer> {
        val current = existing.toMutableList()
        val matchIndex = current.indexOfFirst { peer ->
            peer.deviceId == incoming.deviceId ||
                (incoming.ipAddress.isNotBlank() && peer.ipAddress == incoming.ipAddress && peer.role == incoming.role) ||
                (!incoming.p2pDeviceAddress.isNullOrBlank() && peer.p2pDeviceAddress == incoming.p2pDeviceAddress)
        }

        if (matchIndex >= 0) {
            val prev = current[matchIndex]
            val preferIncomingIp = incoming.ipAddress.isNotBlank() &&
                (prev.ipAddress.isBlank() || incoming.transportType != PeerTransportType.WIFI_DIRECT)
            val resolvedIp = if (preferIncomingIp) incoming.ipAddress else prev.ipAddress.ifBlank { incoming.ipAddress }
            val resolvedTransport = when {
                resolvedIp.isNotBlank() && prev.transportType == PeerTransportType.LAN_UDP -> PeerTransportType.LAN_UDP
                resolvedIp.isNotBlank() && incoming.transportType == PeerTransportType.NSD_MDNS -> PeerTransportType.NSD_MDNS
                resolvedIp.isNotBlank() -> incoming.transportType
                else -> PeerTransportType.WIFI_DIRECT
            }

            current[matchIndex] = prev.copy(
                deviceName = incoming.deviceName.ifBlank { prev.deviceName },
                ipAddress = resolvedIp,
                port = if (incoming.port > 0) incoming.port else prev.port,
                transportType = resolvedTransport,
                p2pDeviceAddress = incoming.p2pDeviceAddress ?: prev.p2pDeviceAddress,
                fileCount = if (incoming.fileCount > 0) incoming.fileCount else prev.fileCount,
                totalBytes = if (incoming.totalBytes > 0L) incoming.totalBytes else prev.totalBytes,
                lastSeenAtMs = maxOf(prev.lastSeenAtMs, incoming.lastSeenAtMs)
            )
        } else {
            current.add(incoming)
        }

        return current.sortedWith(
            compareBy<ShareDevicePeer> { it.transportType == PeerTransportType.WIFI_DIRECT }
                .thenBy { it.deviceName.lowercase() }
        )
    }

    /**
     * Filters out peers that have not refreshed within their transport TTL window.
     */
    fun pruneStalePeers(
        peers: List<ShareDevicePeer>,
        nowMs: Long = System.currentTimeMillis(),
        lanTtlMs: Long = 5_500L,
        wifiDirectTtlMs: Long = 16_000L
    ): List<ShareDevicePeer> {
        return peers.filter { peer ->
            val ttl = if (peer.transportType == PeerTransportType.WIFI_DIRECT && peer.ipAddress.isBlank()) {
                wifiDirectTtlMs
            } else {
                lanTtlMs
            }
            (nowMs - peer.lastSeenAtMs) <= ttl
        }
    }
}
