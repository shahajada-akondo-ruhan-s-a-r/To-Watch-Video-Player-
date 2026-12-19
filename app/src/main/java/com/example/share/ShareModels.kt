package com.example.share

import com.example.data.database.entities.VideoEntity
import java.io.File
import java.io.InputStream
import kotlin.math.roundToLong

const val SHARE_MAX_RECONNECT_ATTEMPTS = 4

enum class PeerTransportType(val label: String, val badge: String) {
    LAN_UDP("Wi-Fi / Hotspot", "Wi-Fi"),
    NSD_MDNS("mDNS LAN", "mDNS"),
    WIFI_DIRECT("Wi-Fi Direct", "P2P"),
    QR_DIRECT("QR Pairing", "QR")
}

enum class PeerRole {
    SENDER,
    RECEIVER
}

data class ShareDevicePeer(
    val deviceId: String,
    val deviceName: String,
    val ipAddress: String,
    val port: Int,
    val isHotspot: Boolean = false,
    val transportType: PeerTransportType = PeerTransportType.LAN_UDP,
    val p2pDeviceAddress: String? = null,
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
    val role: PeerRole = PeerRole.SENDER,
    val lastSeenAtMs: Long = System.currentTimeMillis()
)

data class ShareNetworkStatus(
    val ipAddress: String,
    val interfaceLabel: String,
    val isReady: Boolean
)

data class ShareDiscoveryStatus(
    val wifiDirectActive: Boolean = false,
    val nsdActive: Boolean = false,
    val udpActive: Boolean = false,
    val hasNearbyPermission: Boolean = false,
    val statusNote: String = ""
)

data class IncomingTransferRequest(
    val requestId: String,
    val requesterName: String,
    val requesterIp: String,
    val fileCount: Int,
    val totalBytes: Long
)

data class ShareFileMeta(
    val id: String,
    val title: String,
    val filename: String,
    val fileSize: Long,
    val format: String,
    val mimeType: String,
    val duration: Long
)

enum class ShareQueueFileStatus {
    PENDING,
    ACTIVE,
    COMPLETED,
    SKIPPED
}

data class ShareQueueItem(
    val id: String,
    val title: String,
    val fileSize: Long,
    val format: String = "MP4",
    val status: ShareQueueFileStatus = ShareQueueFileStatus.PENDING,
    val fileProgress: Float = 0f
)

data class ShareTransferProgress(
    val isSender: Boolean,
    val currentFileName: String,
    val fileIndex: Int,
    val totalFiles: Int,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val speedMBps: Float,
    val progress: Float,
    val currentFileBytesTransferred: Long = 0L,
    val currentFileTotalBytes: Long = 0L,
    val etaSeconds: Long? = null,
    val queueItems: List<ShareQueueItem> = emptyList(),
    val resumedBytes: Long = 0L
)

sealed class ShareRetryAction {
    data class Send(val videos: List<VideoEntity>) : ShareRetryAction()
    object Scan : ShareRetryAction()
    data class Connect(val peer: ShareDevicePeer, val requireApproval: Boolean) : ShareRetryAction()
}

fun computeShareEtaSeconds(remainingBytes: Long, speedMBps: Float): Long? {
    if (remainingBytes <= 0L) return 0L
    if (speedMBps <= 0.05f) return null
    val bytesPerSec = speedMBps * 1024f * 1024f
    return (remainingBytes.toDouble() / bytesPerSec.toDouble()).roundToLong().coerceAtLeast(1L)
}

fun formatShareEtaLabel(etaSeconds: Long?): String = when {
    etaSeconds == null -> "Estimating..."
    etaSeconds <= 0L -> "Almost done"
    etaSeconds < 60L -> "~${etaSeconds}s left"
    etaSeconds < 3600L -> {
        val m = etaSeconds / 60L
        val s = etaSeconds % 60L
        "~${m}m ${s}s left"
    }
    else -> {
        val h = etaSeconds / 3600L
        val m = (etaSeconds % 3600L) / 60L
        "~${h}h ${m}m left"
    }
}

fun computeReconnectDelayMs(attempt: Int): Long = when (attempt.coerceAtLeast(1)) {
    1 -> 1_200L
    2 -> 2_200L
    3 -> 3_500L
    else -> 5_000L
}

fun resolvePartialTransferFile(targetFile: File): File =
    File(targetFile.parentFile, "${targetFile.name}.part")

fun skipFullyInputStream(stream: InputStream, bytesToSkip: Long, buffer: ByteArray): Long {
    var remaining = bytesToSkip.coerceAtLeast(0L)
    var skippedTotal = 0L
    while (remaining > 0L) {
        val skipped = runCatching { stream.skip(remaining) }.getOrDefault(0L)
        if (skipped > 0L) {
            remaining -= skipped
            skippedTotal += skipped
        } else {
            val toRead = remaining.coerceAtMost(buffer.size.toLong()).toInt()
            val read = stream.read(buffer, 0, toRead)
            if (read == -1) break
            remaining -= read
            skippedTotal += read
        }
    }
    return skippedTotal
}

sealed class TransferSessionState {
    object Idle : TransferSessionState()
    data class Hosting(
        val qrPayload: String,
        val ip: String,
        val port: Int,
        val files: List<VideoEntity>
    ) : TransferSessionState()
    object Scanning : TransferSessionState()
    data class Connecting(val peerName: String, val ip: String) : TransferSessionState()
    data class AwaitingApproval(val peerName: String, val ip: String) : TransferSessionState()
    data class Reconnecting(
        val peerName: String,
        val ip: String,
        val attempt: Int,
        val maxAttempts: Int,
        val bytesPreserved: Long,
        val reason: String
    ) : TransferSessionState()
    data class Transferring(val progress: ShareTransferProgress) : TransferSessionState()
    data class Completed(
        val isSender: Boolean,
        val transferredVideos: List<VideoEntity>,
        val totalBytes: Long,
        val durationSeconds: Long
    ) : TransferSessionState()
    data class Error(val message: String) : TransferSessionState()
}
