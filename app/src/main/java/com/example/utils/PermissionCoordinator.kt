package com.example.utils

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

enum class MediaAccessLevel {
    FULL,
    LIMITED,
    DENIED
}

enum class AppPermissionBadge {
    GRANTED,
    LIMITED,
    NOT_SET,
    OPTIONAL
}

enum class ManagedPermissionKind {
    VIDEO_LIBRARY,
    NOTIFICATIONS,
    CAMERA_QR,
    NEARBY_RADAR
}

data class ManagedPermissionItem(
    val kind: ManagedPermissionKind,
    val title: String,
    val description: String,
    val rationaleDetail: String,
    val badge: AppPermissionBadge,
    val statusText: String,
    val actionLabel: String,
    val runtimePermissions: List<String>,
    val isRequiredAtLaunch: Boolean = false
)

data class PermissionAuditSnapshot(
    val mediaAccessLevel: MediaAccessLevel,
    val hasNotificationsPermission: Boolean,
    val hasCameraPermission: Boolean,
    val hasNearbyPermission: Boolean,
    val items: List<ManagedPermissionItem>
) {
    val canScanMedia: Boolean
        get() = mediaAccessLevel != MediaAccessLevel.DENIED
}

object PermissionCoordinator {

    fun computeMediaAccessLevel(
        sdkInt: Int,
        hasReadMediaVideo: Boolean,
        hasVisualUserSelected: Boolean,
        hasReadExternalStorage: Boolean
    ): MediaAccessLevel {
        return when {
            sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> when {
                hasReadMediaVideo -> MediaAccessLevel.FULL
                hasVisualUserSelected -> MediaAccessLevel.LIMITED
                else -> MediaAccessLevel.DENIED
            }
            sdkInt >= Build.VERSION_CODES.TIRAMISU -> {
                if (hasReadMediaVideo) MediaAccessLevel.FULL else MediaAccessLevel.DENIED
            }
            else -> {
                if (hasReadExternalStorage) MediaAccessLevel.FULL else MediaAccessLevel.DENIED
            }
        }
    }

    fun getMediaRequestPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> {
        return when {
            sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            sdkInt >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
        }
    }

    fun getNearbyRequestPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun inspect(context: Context): PermissionAuditSnapshot {
        val sdkInt = Build.VERSION.SDK_INT

        val hasReadMediaVideo = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            false
        }

        val hasSelectedVisual = if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            false
        }

        val hasLegacyStorage = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED

        val mediaLevel = computeMediaAccessLevel(
            sdkInt = sdkInt,
            hasReadMediaVideo = hasReadMediaVideo,
            hasVisualUserSelected = hasSelectedVisual,
            hasReadExternalStorage = hasLegacyStorage
        )

        val hasNotifications = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val hasCamera = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        val nearbyPerms = getNearbyRequestPermissions(sdkInt)
        val hasNearby = nearbyPerms.all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }

        val items = listOf(
            ManagedPermissionItem(
                kind = ManagedPermissionKind.VIDEO_LIBRARY,
                title = "Video Library Access",
                description = "Scans folders for local videos. Audio-only permissions are removed.",
                rationaleDetail = "To Watch needs access to your device videos to organize folders, resume positions, and AI categories automatically. You can also play single videos anytime via Open File without granting folder access.",
                badge = when (mediaLevel) {
                    MediaAccessLevel.FULL -> AppPermissionBadge.GRANTED
                    MediaAccessLevel.LIMITED -> AppPermissionBadge.LIMITED
                    MediaAccessLevel.DENIED -> AppPermissionBadge.NOT_SET
                },
                statusText = when (mediaLevel) {
                    MediaAccessLevel.FULL -> "Allowed"
                    MediaAccessLevel.LIMITED -> "Limited"
                    MediaAccessLevel.DENIED -> "Required for scan"
                },
                actionLabel = when (mediaLevel) {
                    MediaAccessLevel.FULL -> "Manage"
                    MediaAccessLevel.LIMITED -> "Add More"
                    MediaAccessLevel.DENIED -> "Allow"
                },
                runtimePermissions = getMediaRequestPermissions(sdkInt).toList(),
                isRequiredAtLaunch = true
            ),
            ManagedPermissionItem(
                kind = ManagedPermissionKind.NOTIFICATIONS,
                title = "App & Playback Notifications",
                description = "Background audio controls, Share transfers, new video scans & app updates.",
                rationaleDetail = "Notification access lets To Watch display Background Audio playback controls, live file-sharing progress, new video scan alerts, and release update notifications.",
                badge = if (hasNotifications) AppPermissionBadge.GRANTED else AppPermissionBadge.OPTIONAL,
                statusText = if (hasNotifications) "Allowed" else "Optional",
                actionLabel = if (hasNotifications) "Manage" else "Enable",
                runtimePermissions = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                    listOf(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    emptyList()
                }
            ),
            ManagedPermissionItem(
                kind = ManagedPermissionKind.CAMERA_QR,
                title = "Camera (QR Pairing)",
                description = "Used only when scanning a friend's Share QR code.",
                rationaleDetail = "Camera permission is used strictly to scan To Watch Share QR codes during offline file transfers. You can still pick a QR photo from Gallery or enter an IP manually without Camera access.",
                badge = if (hasCamera) AppPermissionBadge.GRANTED else AppPermissionBadge.OPTIONAL,
                statusText = if (hasCamera) "Allowed" else "On-demand",
                actionLabel = if (hasCamera) "Manage" else "Allow",
                runtimePermissions = listOf(Manifest.permission.CAMERA)
            ),
            ManagedPermissionItem(
                kind = ManagedPermissionKind.NEARBY_RADAR,
                title = "Nearby Wi-Fi Radar",
                description = "Finds nearby To Watch phones over routerless Wi-Fi Direct.",
                rationaleDetail = "Nearby Wi-Fi permission lets To Watch Share discover nearby phones directly without internet or router setup. Location tracking is never performed.",
                badge = if (hasNearby) AppPermissionBadge.GRANTED else AppPermissionBadge.OPTIONAL,
                statusText = if (hasNearby) "Allowed" else "On-demand",
                actionLabel = if (hasNearby) "Manage" else "Allow",
                runtimePermissions = nearbyPerms.toList()
            )
        )

        return PermissionAuditSnapshot(
            mediaAccessLevel = mediaLevel,
            hasNotificationsPermission = hasNotifications,
            hasCameraPermission = hasCamera,
            hasNearbyPermission = hasNearby,
            items = items
        )
    }

    fun openAppSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
