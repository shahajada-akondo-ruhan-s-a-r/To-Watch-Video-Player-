package com.example.utils

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.share.ShareTransferProgress
import com.example.share.formatShareEtaLabel

/**
 * Unified 4-channel notification dispatcher for To Watch:
 *  1. Playback controls & Background Audio
 *  2. App update available alerts
 *  3. File sharing transfer progress & completion
 *  4. New videos scanned in library alerts
 */
object ToWatchNotificationManager {

    const val CHANNEL_PLAYBACK_CONTROLS = "towatch_playback_controls"
    const val CHANNEL_APP_UPDATES = "towatch_app_updates"
    const val CHANNEL_SHARE_TRANSFERS = "towatch_share_transfers"
    const val CHANNEL_LIBRARY_SCANS = "towatch_library_scans"

    const val NOTIFICATION_ID_PLAYBACK_HINT = 4001
    const val NOTIFICATION_ID_APP_UPDATE = 4002
    const val NOTIFICATION_ID_SHARE_TRANSFER = 4003
    const val NOTIFICATION_ID_NEW_VIDEOS = 4004

    const val ACTION_OPEN_DESTINATION = "com.example.towatch.action.OPEN_NOTIFICATION_DESTINATION"
    const val EXTRA_NAVIGATE_ROUTE = "extra_navigate_route"

    const val ROUTE_SETTINGS_UPDATES = "settings_updates"
    const val ROUTE_SHARE = "share_hub"
    const val ROUTE_VIDEOS = "videos"

    @Volatile
    private var lastShareProgressNotifyMs: Long = 0L

    @Volatile
    private var lastShareProgressPercent: Int = -1

    fun registerChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val channels = listOf(
            NotificationChannel(
                CHANNEL_PLAYBACK_CONTROLS,
                "Playback Controls & Audio",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Lock-screen and shade media controls during Background Audio playback"
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_APP_UPDATES,
                "App Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when a new To Watch version is available to download"
            },
            NotificationChannel(
                CHANNEL_SHARE_TRANSFERS,
                "To Watch Share Transfers",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Live transfer progress and completion alerts during peer-to-peer sharing"
                setShowBadge(true)
            },
            NotificationChannel(
                CHANNEL_LIBRARY_SCANS,
                "New Library Videos",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifies when new video files are scanned into your device library"
            }
        )
        manager.createNotificationChannels(channels)
    }

    fun hasNotificationPermission(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): Boolean {
        if (sdkInt < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun canDispatchNotification(
        hasPermission: Boolean,
        channelToggleEnabled: Boolean
    ): Boolean = hasPermission && channelToggleEnabled

    fun shouldNotifyForUpdate(
        latestVersion: String,
        lastNotifiedVersion: String,
        notifyUpdatesEnabled: Boolean
    ): Boolean {
        val cleanLatest = latestVersion.trim()
        if (!notifyUpdatesEnabled || cleanLatest.isBlank()) return false
        return !cleanLatest.equals(lastNotifiedVersion.trim(), ignoreCase = true)
    }

    fun computeNewlyDiscoveredVideos(
        previousIds: Set<String>,
        currentVideos: List<VideoEntity>
    ): List<VideoEntity> {
        if (previousIds.isEmpty()) return emptyList()
        return currentVideos.filter { video ->
            !video.isHidden && !video.isTrashed && !previousIds.contains(video.id)
        }
    }

    fun buildNewVideosSummary(newVideos: List<VideoEntity>): Pair<String, String> {
        val count = newVideos.size
        val title = if (count == 1) {
            "1 new video found"
        } else {
            "$count new videos scanned"
        }
        val body = when {
            count <= 0 -> "Your video library is up to date."
            count == 1 -> "${newVideos.first().title} added to your library"
            else -> {
                val preview = newVideos.take(2).joinToString(", ") { it.title }
                val extra = count - 2
                if (extra > 0) "$preview and $extra more" else preview
            }
        }
        return title to body
    }

    fun buildShareProgressText(progress: ShareTransferProgress): Pair<String, String> {
        val percent = (progress.progress * 100f).toInt().coerceIn(0, 100)
        val title = if (progress.isSender) {
            "Sending via To Watch Share ($percent%)"
        } else {
            "Receiving via To Watch Share ($percent%)"
        }
        val eta = formatShareEtaLabel(progress.etaSeconds)
        val detail = "${progress.currentFileName} • File ${progress.fileIndex}/${progress.totalFiles} • $eta"
        return title to detail
    }

    private fun buildDestinationPendingIntent(
        context: Context,
        route: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_DESTINATION
            putExtra(EXTRA_NAVIGATE_ROUTE, route)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun notifyAppUpdateAvailable(
        context: Context,
        update: AppUpdateState.UpdateAvailable,
        channelEnabled: Boolean
    ): Boolean {
        if (!canDispatchNotification(hasNotificationPermission(context), channelEnabled)) {
            return false
        }
        registerChannels(context)
        val title = "To Watch v${update.latestVersion} available"
        val sizeSuffix = if (update.apkSizeBytes > 0L) {
            " (${MediaRepository.formatBytes(update.apkSizeBytes)})"
        } else ""
        val body = "${update.releaseName.ifBlank { "New release ready to install" }}$sizeSuffix"

        val notification = NotificationCompat.Builder(context, CHANNEL_APP_UPDATES)
            .setSmallIcon(R.drawable.ic_pip_play)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(buildDestinationPendingIntent(context, ROUTE_SETTINGS_UPDATES, 102))
            .build()

        return tryPost(context, NOTIFICATION_ID_APP_UPDATE, notification)
    }

    fun notifyShareTransferProgress(
        context: Context,
        progress: ShareTransferProgress,
        channelEnabled: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (!canDispatchNotification(hasNotificationPermission(context), channelEnabled)) return
        val pct = (progress.progress * 100f).toInt().coerceIn(0, 100)
        val shouldEmit = (nowMs - lastShareProgressNotifyMs >= 650L) || pct != lastShareProgressPercent && (pct == 0 || pct == 100)
        if (!shouldEmit) return
        lastShareProgressNotifyMs = nowMs
        lastShareProgressPercent = pct

        registerChannels(context)
        val (title, detail) = buildShareProgressText(progress)
        val notification = NotificationCompat.Builder(context, CHANNEL_SHARE_TRANSFERS)
            .setSmallIcon(R.drawable.ic_pip_play)
            .setContentTitle(title)
            .setContentText(detail)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(true)
            .setProgress(100, pct, false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(buildDestinationPendingIntent(context, ROUTE_SHARE, 103))
            .build()

        tryPost(context, NOTIFICATION_ID_SHARE_TRANSFER, notification)
    }

    fun notifyShareTransferCompleted(
        context: Context,
        isSender: Boolean,
        fileCount: Int,
        totalBytes: Long,
        channelEnabled: Boolean
    ) {
        lastShareProgressPercent = -1
        if (!canDispatchNotification(hasNotificationPermission(context), channelEnabled)) return
        registerChannels(context)
        val noun = if (fileCount == 1) "video" else "videos"
        val title = if (isSender) {
            "Sent $fileCount $noun"
        } else {
            "Received $fileCount $noun"
        }
        val body = "${MediaRepository.formatBytes(totalBytes)} transferred via To Watch Share"

        val notification = NotificationCompat.Builder(context, CHANNEL_SHARE_TRANSFERS)
            .setSmallIcon(R.drawable.ic_pip_play)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(false)
            .setAutoCancel(true)
            .setProgress(0, 0, false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(buildDestinationPendingIntent(context, ROUTE_SHARE, 103))
            .build()

        tryPost(context, NOTIFICATION_ID_SHARE_TRANSFER, notification)
    }

    fun notifyShareTransferError(
        context: Context,
        errorMessage: String,
        channelEnabled: Boolean
    ) {
        lastShareProgressPercent = -1
        if (!canDispatchNotification(hasNotificationPermission(context), channelEnabled)) return
        registerChannels(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_SHARE_TRANSFERS)
            .setSmallIcon(R.drawable.ic_pip_play)
            .setContentTitle("To Watch Share interrupted")
            .setContentText(errorMessage.ifBlank { "Transfer could not be completed" })
            .setOngoing(false)
            .setAutoCancel(true)
            .setProgress(0, 0, false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(buildDestinationPendingIntent(context, ROUTE_SHARE, 103))
            .build()

        tryPost(context, NOTIFICATION_ID_SHARE_TRANSFER, notification)
    }

    fun cancelShareTransferNotification(context: Context) {
        lastShareProgressPercent = -1
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_SHARE_TRANSFER)
        }
    }

    fun notifyNewVideosScanned(
        context: Context,
        newVideos: List<VideoEntity>,
        channelEnabled: Boolean
    ): Boolean {
        if (newVideos.isEmpty()) return false
        if (!canDispatchNotification(hasNotificationPermission(context), channelEnabled)) {
            return false
        }
        registerChannels(context)
        val (title, body) = buildNewVideosSummary(newVideos)
        val notification = NotificationCompat.Builder(context, CHANNEL_LIBRARY_SCANS)
            .setSmallIcon(R.drawable.ic_pip_play)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(buildDestinationPendingIntent(context, ROUTE_VIDEOS, 104))
            .build()

        return tryPost(context, NOTIFICATION_ID_NEW_VIDEOS, notification)
    }

    private fun tryPost(
        context: Context,
        notificationId: Int,
        notification: android.app.Notification
    ): Boolean {
        return try {
            if (!hasNotificationPermission(context)) return false
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}
