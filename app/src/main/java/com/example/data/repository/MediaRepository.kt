package com.example.data.repository

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.room.withTransaction
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.*
import com.example.data.mediastore.MediaStoreScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class VideoSortOrder {
    DATE_DESC,
    DATE_ASC,
    NAME_ASC,
    NAME_DESC,
    DURATION_DESC,
    DURATION_ASC,
    SIZE_DESC,
    SIZE_ASC
}

@Immutable
data class StorageStats(
    val totalVideosCount: Int,
    val totalSizeBytes: Long,
    val formattedTotalSize: String,
    val folderBreakdown: Map<String, Long>,
    val largestVideos: List<VideoEntity>,
    val formatBreakdown: Map<String, Int>,
    val formatBytesBreakdown: Map<String, Long> = emptyMap(),
    val deviceTotalBytes: Long = 0L,
    val deviceAvailableBytes: Long = 0L,
    val deviceUsedBytes: Long = 0L,
    val formattedDeviceAvailable: String = "0 GB",
    val formattedDeviceTotal: String = "0 GB"
)

enum class DuplicateMatchType {
    EXACT_HASH,
    STREAM_METADATA,
    COPY_NAME
}

@Immutable
data class DuplicateGroup(
    val key: String,
    val reason: String,
    val videos: List<VideoEntity>,
    val matchType: DuplicateMatchType = DuplicateMatchType.STREAM_METADATA,
    val recommendedKeepId: String = videos.firstOrNull()?.id ?: "",
    val reclaimableBytes: Long = 0L
)

@Immutable
data class FolderSummary(
    val folderName: String,
    val folderPath: String,
    val videoCount: Int,
    val totalSizeBytes: Long,
    val latestVideo: VideoEntity?,
    val id: String = (if (folderPath.isNotBlank()) folderPath else folderName).hashCode().toString(),
    val path: String = folderPath,
    val name: String = folderName,
    val totalSize: Long = totalSizeBytes
)

@Immutable
data class CacheBreakdown(
    val thumbnailCacheBytes: Long,
    val exoPlayerCacheBytes: Long,
    val screenshotCacheBytes: Long,
    val tempShareBytes: Long,
    val totalCacheBytes: Long = thumbnailCacheBytes + exoPlayerCacheBytes + screenshotCacheBytes + tempShareBytes
)

@Immutable
data class SmartRecommendation(
    val video: VideoEntity,
    val score: Int,
    val reasonTag: String
)

enum class HistoryDayBucket(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    EARLIER("Earlier")
}

@Immutable
data class WatchHistoryItem(
    val historyId: Long,
    val video: VideoEntity,
    val watchedPositionMs: Long,
    val durationMs: Long,
    val lastPlayedAt: Long
)

@Immutable
data class HistoryDayGroup(
    val bucket: HistoryDayBucket,
    val items: List<WatchHistoryItem>
)

class MediaRepository(private val context: Context) {

    private val database = ToWatchDatabase.getInstance(context)
    private val videoDao = database.videoDao()
    private val historyDao = database.historyDao()
    private val playlistDao = database.playlistDao()
    private val subtitleDao = database.subtitlePreferenceDao()
    private val networkStreamDao = database.networkStreamDao()
    private val streamPlaylistDao = database.streamPlaylistDao()
    private val videoChapterDao = database.videoChapterDao()
    private val epgEntryDao = database.epgEntryDao()
    private val scanner = MediaStoreScanner(context)

    val allVisibleVideos: Flow<List<VideoEntity>> = videoDao.getAllVisibleVideos()
    val continueWatchingVideos: Flow<List<VideoEntity>> = videoDao.getContinueWatchingVideos()
    val favoriteVideos: Flow<List<VideoEntity>> = videoDao.getFavoriteVideos()
    val watchLaterVideos: Flow<List<VideoEntity>> = videoDao.getWatchLaterVideos()
    val hiddenVideos: Flow<List<VideoEntity>> = videoDao.getHiddenVideos()
    val trashedVideos: Flow<List<VideoEntity>> = videoDao.getTrashedVideos()
    val recentHistory: Flow<List<PlaybackHistoryEntity>> = historyDao.getRecentHistory()
    val allPlaylists: Flow<List<PlaylistEntity>> = playlistDao.getAllPlaylists()
    val allNetworkStreams: Flow<List<NetworkStreamEntity>> = networkStreamDao.observeAllStreams()
    val allStreamPlaylists: Flow<List<StreamPlaylistEntity>> = streamPlaylistDao.observeAllPlaylists()
    val allEpgEntries: Flow<List<EpgEntryEntity>> = epgEntryDao.observeAllEntries()

    data class LibraryRefreshResult(
        val totalScannedCount: Int,
        val newlyAddedVideos: List<VideoEntity>
    )

    suspend fun refreshMediaLibrary(): Int = refreshMediaLibraryDetailed().totalScannedCount

    suspend fun refreshMediaLibraryDetailed(): LibraryRefreshResult = withContext(Dispatchers.IO) {
        val scanned = scanner.scanDeviceVideos()
        var newlyAdded = emptyList<VideoEntity>()
        database.withTransaction {
            // Purge any lingering demo/mock entries permanently
            videoDao.purgeDemoVideos()

            if (scanned.isNotEmpty()) {
                // Read all existing records (including hidden vault items) inside the transaction so
                // concurrent playbackPosition, favorites, and isHidden flags are never overwritten.
                val allSnapshot = videoDao.getAllVideosSnapshot()
                val existingByUri = allSnapshot.associateBy { it.uri }
                val existingById = allSnapshot.associateBy { it.id }
                val existingRestoredBySignature = allSnapshot
                    .filter { it.id.startsWith("restored_") && !it.isHidden }
                    .associateBy { "${it.filename.lowercase(Locale.ROOT)}|${it.fileSize}" }
                val toUpsert = ArrayList<VideoEntity>()
                val discoveredList = ArrayList<VideoEntity>()
                for (s in scanned) {
                    val signatureKey = "${s.filename.lowercase(Locale.ROOT)}|${s.fileSize}"
                    val prev = existingByUri[s.uri]
                        ?: existingById[s.id]
                        ?: existingRestoredBySignature[signatureKey]
                    val merged = if (prev != null) {
                        val isRestoredBridge = prev.id.startsWith("restored_")
                        s.copy(
                            title = if (isRestoredBridge && prev.title.isNotBlank()) prev.title else s.title,
                            category = if (isRestoredBridge && prev.category.isNotBlank() && !prev.category.equals("Private", ignoreCase = true)) {
                                prev.category
                            } else {
                                s.category
                            },
                            isFavorite = prev.isFavorite,
                            isWatchLater = prev.isWatchLater,
                            isHidden = prev.isHidden,
                            isTrashed = prev.isTrashed,
                            trashedAt = prev.trashedAt,
                            playbackPosition = prev.playbackPosition,
                            lastPlayed = prev.lastPlayed
                        )
                    } else {
                        discoveredList.add(s)
                        s
                    }
                    if (prev != null && prev.id != merged.id && (prev.id.startsWith("restored_") || prev.uri == merged.uri)) {
                        videoDao.deleteVideoById(prev.id)
                    }
                    if (prev == null || prev != merged) {
                        toUpsert.add(merged)
                    }
                }
                if (allSnapshot.isNotEmpty()) {
                    newlyAdded = discoveredList
                }
                if (toUpsert.isNotEmpty()) {
                    videoDao.insertVideos(toUpsert)
                }

                // Reconcile and purge videos removed from device storage safely in chunks (< 999 SQLite limit)
                val scannedIds = scanned.mapTo(HashSet(scanned.size)) { it.id }
                val staleIds = videoDao.getSyncedMediaStoreIds().filter { !scannedIds.contains(it) }
                staleIds.chunked(500).forEach { chunk ->
                    videoDao.deleteVideosByIds(chunk)
                }
            } else {
                val staleIds = videoDao.getSyncedMediaStoreIds()
                staleIds.chunked(500).forEach { chunk ->
                    videoDao.deleteVideosByIds(chunk)
                }
            }
        }
        LibraryRefreshResult(totalScannedCount = scanned.size, newlyAddedVideos = newlyAdded)
    }

    suspend fun getVideoById(id: String): VideoEntity? = withContext(Dispatchers.IO) {
        videoDao.getVideoById(id)
    }

    suspend fun getVideoByUri(uri: String): VideoEntity? = withContext(Dispatchers.IO) {
        videoDao.getVideoByUri(uri)
    }

    suspend fun updatePlaybackPosition(videoId: String, position: Long) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        videoDao.updatePlaybackPosition(videoId, position, now)
        val video = videoDao.getVideoById(videoId)
        if (video != null && !video.isHidden && !video.isTrashed && !video.id.startsWith("vault_")) {
            historyDao.upsertHistory(
                PlaybackHistoryEntity(
                    videoId = videoId,
                    position = position,
                    duration = video.duration,
                    lastPlayedAt = now
                )
            )
        }
    }

    suspend fun removeFromContinueWatching(videoId: String) = withContext(Dispatchers.IO) {
        videoDao.clearPlaybackPosition(videoId)
    }

    suspend fun clearAllContinueWatching() = withContext(Dispatchers.IO) {
        videoDao.clearAllContinueWatching()
    }

    suspend fun setFavorite(videoId: String, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        videoDao.setFavorite(videoId, isFavorite)
    }

    suspend fun setWatchLater(videoId: String, isWatchLater: Boolean) = withContext(Dispatchers.IO) {
        videoDao.setWatchLater(videoId, isWatchLater)
    }

    suspend fun setHidden(videoId: String, isHidden: Boolean) = withContext(Dispatchers.IO) {
        videoDao.setHidden(videoId, isHidden)
    }

    suspend fun moveVideosToTrash(
        videos: List<VideoEntity>,
        trashedAt: Long = System.currentTimeMillis()
    ): Int = withContext(Dispatchers.IO) {
        val eligibleIds = videos
            .filter { !it.isHidden && !it.id.startsWith("vault_") }
            .map { it.id }
            .distinct()
        if (eligibleIds.isEmpty()) return@withContext 0
        eligibleIds.chunked(500).forEach { chunk ->
            videoDao.moveVideosToTrash(chunk, trashedAt)
        }
        eligibleIds.size
    }

    suspend fun restoreFromTrash(videos: List<VideoEntity>): Int = withContext(Dispatchers.IO) {
        val ids = videos.map { it.id }.distinct()
        if (ids.isEmpty()) return@withContext 0
        ids.chunked(500).forEach { chunk ->
            videoDao.restoreVideosFromTrash(chunk)
        }
        ids.size
    }

    suspend fun purgeExpiredTrash(nowMs: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        val cutoff = nowMs - TRASH_RETENTION_MS
        val expired = videoDao.getExpiredTrashedVideos(cutoff)
        if (expired.isEmpty()) return@withContext 0
        val result = deleteVideosWithConsent(expired)
        var purged = result.deletedImmediatelyIds.size
        // Also prune DB rows for expired MediaStore items whose underlying content no longer exists
        if (result.pendingVideos.isNotEmpty()) {
            for (pending in result.pendingVideos) {
                val stillExists = runCatching {
                    val uri = Uri.parse(pending.uri)
                    if (uri.scheme == "content") {
                        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { c ->
                            c.moveToFirst()
                        } ?: false
                    } else {
                        val path = uri.path
                        !path.isNullOrBlank() && File(path).exists()
                    }
                }.getOrDefault(true)
                if (!stillExists) {
                    finalizeVideoRecordDeletion(pending)
                    purged++
                }
            }
        }
        purged
    }

    data class DeleteMediaResult(
        val deletedImmediatelyIds: List<String>,
        val pendingIntentSender: IntentSender? = null,
        val pendingVideos: List<VideoEntity> = emptyList()
    )

    suspend fun deleteVideosWithConsent(videoList: List<VideoEntity>): DeleteMediaResult = withContext(Dispatchers.IO) {
        val deletedIds = mutableListOf<String>()
        val needConsentUris = mutableListOf<Uri>()
        val needConsentVideos = mutableListOf<VideoEntity>()

        for (video in videoList) {
            var deleted = false
            val uri = Uri.parse(video.uri)

            // 1. Direct file path (private/app files or legacy storage)
            try {
                val rawPath = uri.path
                if (uri.scheme == "file" && !rawPath.isNullOrBlank()) {
                    val f = File(rawPath)
                    if (!f.exists() || f.delete()) {
                        deleted = true
                    }
                } else {
                    val file = File(video.folderPath, video.filename)
                    if (file.exists() && file.delete()) {
                        deleted = true
                    }
                }
            } catch (_: Exception) {}

            // 2. MediaStore ContentResolver delete
            if (!deleted && uri.scheme == "content") {
                try {
                    val rows = context.contentResolver.delete(uri, null, null)
                    if (rows > 0) {
                        deleted = true
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        needConsentUris.add(uri)
                        needConsentVideos.add(video)
                    } else {
                        deleted = true
                    }
                } catch (sec: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        needConsentUris.add(uri)
                        needConsentVideos.add(video)
                    } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                        // On Q, return single recoverable intent immediately if we don't have one yet
                        return@withContext DeleteMediaResult(
                            deletedImmediatelyIds = deletedIds,
                            pendingIntentSender = sec.userAction.actionIntent.intentSender,
                            pendingVideos = listOf(video)
                        )
                    }
                } catch (_: Exception) {}
            } else if (!deleted && uri.scheme != "content") {
                deleted = true
            }

            if (deleted) {
                finalizeVideoRecordDeletion(video)
                deletedIds.add(video.id)
            }
        }

        val sender: IntentSender? = if (needConsentUris.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                MediaStore.createDeleteRequest(context.contentResolver, needConsentUris).intentSender
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        } else null

        DeleteMediaResult(
            deletedImmediatelyIds = deletedIds,
            pendingIntentSender = sender,
            pendingVideos = if (sender != null) needConsentVideos else emptyList()
        )
    }

    suspend fun finalizeVideoRecordDeletion(video: VideoEntity) = withContext(Dispatchers.IO) {
        if (!video.customThumbnailUri.isNullOrBlank()) {
            try {
                val thumbUri = Uri.parse(video.customThumbnailUri)
                thumbUri.path?.let { File(it).delete() }
            } catch (_: Exception) {}
        }
        videoDao.deleteVideoById(video.id)
        historyDao.deleteHistoryForVideo(video.id)
    }

    suspend fun deleteVideo(video: VideoEntity): Boolean = withContext(Dispatchers.IO) {
        var fileDeleted = false
        try {
            val file = File(video.folderPath, video.filename)
            if (file.exists()) {
                fileDeleted = file.delete()
            }
        } catch (ignored: Exception) {}

        try {
            val uri = Uri.parse(video.uri)
            if (uri.scheme == "content") {
                val rows = context.contentResolver.delete(uri, null, null)
                if (rows > 0) fileDeleted = true
            }
        } catch (ignored: Exception) {}

        finalizeVideoRecordDeletion(video)
        fileDeleted
    }

    suspend fun batchDeleteVideos(videoList: List<VideoEntity>) = withContext(Dispatchers.IO) {
        videoList.forEach { video ->
            deleteVideo(video)
        }
    }

    suspend fun renameVideo(video: VideoEntity, newTitle: String): Result<VideoEntity> = withContext(Dispatchers.IO) {
        try {
            val sanitizedTitle = newTitle.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
            if (sanitizedTitle.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Title cannot be blank"))
            }
            val ext = if (video.filename.contains('.')) video.filename.substringAfterLast('.') else video.format.lowercase(Locale.ROOT)
            val newFilename = "$sanitizedTitle.$ext"

            val sourceFile = File(video.folderPath, video.filename)
            var newUri = video.uri
            if (sourceFile.exists()) {
                val targetFile = File(sourceFile.parentFile ?: File(video.folderPath), newFilename)
                if (targetFile.exists() && targetFile.absolutePath != sourceFile.absolutePath) {
                    return@withContext Result.failure(IllegalStateException("A file named '$newFilename' already exists"))
                }
                if (sourceFile.absolutePath != targetFile.absolutePath && !sourceFile.renameTo(targetFile)) {
                    return@withContext Result.failure(IllegalStateException("Could not rename video file on storage"))
                }
                if (video.uri.startsWith("file://")) {
                    newUri = Uri.fromFile(targetFile).toString()
                }
                try {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(sourceFile.absolutePath, targetFile.absolutePath),
                        arrayOf(video.mimeType, video.mimeType),
                        null
                    )
                } catch (_: Exception) {}
            } else {
                // 2. Try MediaStore ContentResolver rename
                val contentUri = Uri.parse(video.uri)
                if (contentUri.scheme == "content") {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.TITLE, sanitizedTitle)
                        put(MediaStore.Video.Media.DISPLAY_NAME, newFilename)
                    }
                    try {
                        val updatedRows = context.contentResolver.update(contentUri, values, null, null)
                        if (updatedRows == 0) {
                            return@withContext Result.failure(IllegalStateException("Storage rejected renaming this item"))
                        }
                    } catch (e: SecurityException) {
                        return@withContext Result.failure(e)
                    }
                }
            }

            val updated = video.copy(
                title = sanitizedTitle,
                filename = newFilename,
                uri = newUri
            )
            videoDao.updateVideo(updated)
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun moveVideo(video: VideoEntity, targetFolderPath: String, targetFolderName: String): Result<VideoEntity> = withContext(Dispatchers.IO) {
        try {
            val targetDir = File(targetFolderPath).apply { mkdirs() }
            var targetFile = File(targetDir, video.filename)
            val sourceFile = File(video.folderPath, video.filename)
            if (targetFile.exists() && targetFile.absolutePath != sourceFile.absolutePath) {
                val baseName = video.filename.substringBeforeLast('.')
                val ext = video.filename.substringAfterLast('.', "")
                val suffix = if (ext.isNotEmpty()) ".$ext" else ""
                targetFile = File(targetDir, "${baseName}_${System.currentTimeMillis() % 10000}$suffix")
            }

            var moved = false
            var resultUri = Uri.fromFile(targetFile).toString()
            var resultPath = targetDir.absolutePath
            var resultFilename = targetFile.name
            var resultSize = video.fileSize

            if (sourceFile.exists() && sourceFile.renameTo(targetFile)) {
                moved = true
                resultSize = targetFile.length().coerceAtLeast(video.fileSize)
                try {
                    MediaScannerConnection.scanFile(context, arrayOf(targetFile.absolutePath), arrayOf(video.mimeType), null)
                } catch (_: Exception) {}
            } else {
                val openInput: () -> java.io.InputStream? = {
                    if (sourceFile.exists() && sourceFile.canRead()) {
                        FileInputStream(sourceFile)
                    } else {
                        context.contentResolver.openInputStream(Uri.parse(video.uri))
                    }
                }

                val copiedViaDirectFile = try {
                    openInput()?.use { input ->
                        FileOutputStream(targetFile).use { output ->
                            input.copyTo(output)
                        }
                    } != null
                } catch (_: Exception) {
                    false
                }

                if (copiedViaDirectFile) {
                    moved = true
                    resultSize = targetFile.length().coerceAtLeast(video.fileSize)
                    try {
                        MediaScannerConnection.scanFile(context, arrayOf(targetFile.absolutePath), arrayOf(video.mimeType), null)
                    } catch (_: Exception) {}
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val inserted = insertViaMediaStore(
                        displayName = resultFilename,
                        mimeType = video.mimeType.ifBlank { "video/mp4" },
                        relativeSubFolder = targetFolderName.ifBlank { "ToWatch" },
                        openInput = openInput
                    )
                    if (inserted != null) {
                        moved = true
                        resultUri = inserted.first.toString()
                        resultPath = inserted.second
                    }
                }

                if (moved) {
                    var sourceRemoved = true
                    if (sourceFile.exists()) {
                        sourceRemoved = try { sourceFile.delete() } catch (_: Exception) { false }
                    }
                    val oldUri = Uri.parse(video.uri)
                    if (oldUri.scheme == "content") {
                        val deletedRows = try {
                            context.contentResolver.delete(oldUri, null, null)
                        } catch (_: SecurityException) {
                            -1
                        } catch (_: Exception) {
                            0
                        }
                        if (deletedRows <= 0 && !sourceRemoved) {
                            try {
                                if (resultUri.startsWith("content://")) {
                                    context.contentResolver.delete(Uri.parse(resultUri), null, null)
                                } else if (targetFile.exists()) {
                                    targetFile.delete()
                                }
                            } catch (_: Exception) {}
                            return@withContext Result.failure(
                                IllegalStateException("Cannot remove original video without system permission; move aborted to avoid duplicates")
                            )
                        }
                    }
                }
            }

            if (!moved) {
                return@withContext Result.failure(Exception("Unable to move video to $targetFolderName"))
            }

            val updated = video.copy(
                folderPath = resultPath,
                folderName = targetFolderName,
                filename = resultFilename,
                uri = resultUri,
                fileSize = resultSize
            )
            videoDao.updateVideo(updated)
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun copyVideo(video: VideoEntity, targetFolderPath: String, targetFolderName: String): Result<VideoEntity> = withContext(Dispatchers.IO) {
        try {
            val targetDir = File(targetFolderPath).apply { mkdirs() }
            val baseName = video.filename.substringBeforeLast('.')
            val ext = video.filename.substringAfterLast('.', "")
            val suffix = if (ext.isNotEmpty()) ".$ext" else ""
            var targetFile = File(targetDir, "${baseName}_copy$suffix")
            var counter = 1
            while (targetFile.exists()) {
                targetFile = File(targetDir, "${baseName}_copy_${counter++}$suffix")
            }

            val sourceFile = File(video.folderPath, video.filename)
            val openInput: () -> java.io.InputStream? = {
                if (sourceFile.exists() && sourceFile.canRead()) {
                    FileInputStream(sourceFile)
                } else {
                    context.contentResolver.openInputStream(Uri.parse(video.uri))
                }
            }

            var resultUri = Uri.fromFile(targetFile).toString()
            var resultPath = targetDir.absolutePath
            var resultSize = video.fileSize

            val copiedViaDirectFile = try {
                openInput()?.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                } != null
            } catch (_: Exception) {
                false
            }

            if (copiedViaDirectFile) {
                resultSize = targetFile.length().coerceAtLeast(video.fileSize)
                try {
                    MediaScannerConnection.scanFile(context, arrayOf(targetFile.absolutePath), arrayOf(video.mimeType), null)
                } catch (_: Exception) {}
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val inserted = insertViaMediaStore(
                    displayName = targetFile.name,
                    mimeType = video.mimeType.ifBlank { "video/mp4" },
                    relativeSubFolder = targetFolderName.ifBlank { "ToWatch" },
                    openInput = openInput
                ) ?: return@withContext Result.failure(Exception("Cannot copy video via Scoped Storage"))
                resultUri = inserted.first.toString()
                resultPath = inserted.second
            } else {
                return@withContext Result.failure(Exception("Cannot open or write video stream for copy"))
            }

            val newId = "copy_${System.currentTimeMillis()}_${(1000..9999).random()}"
            val copiedEntity = video.copy(
                id = newId,
                title = "${video.title} (Copy)",
                filename = targetFile.name,
                folderPath = resultPath,
                folderName = targetFolderName,
                uri = resultUri,
                fileSize = resultSize,
                dateAdded = System.currentTimeMillis()
            )
            videoDao.insertVideo(copiedEntity)
            Result.success(copiedEntity)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun insertViaMediaStore(
        displayName: String,
        mimeType: String,
        relativeSubFolder: String,
        openInput: () -> java.io.InputStream?
    ): Pair<Uri, String>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val safeFolder = relativeSubFolder.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "ToWatch" }
        val relPath = "${Environment.DIRECTORY_MOVIES}/$safeFolder"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, mimeType)
            put(MediaStore.Video.Media.RELATIVE_PATH, relPath)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            val stream = openInput()
            if (stream == null) {
                resolver.delete(uri, null, null)
                return null
            }
            stream.use { input ->
                resolver.openOutputStream(uri)?.use { output ->
                    input.copyTo(output)
                } ?: throw IllegalStateException("Unable to open MediaStore output stream")
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            Pair(uri, relPath)
        } catch (e: Exception) {
            try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            null
        }
    }

    suspend fun batchMoveVideos(videos: List<VideoEntity>, targetFolderPath: String, targetFolderName: String): Int = withContext(Dispatchers.IO) {
        var count = 0
        videos.forEach { video ->
            val res = moveVideo(video, targetFolderPath, targetFolderName)
            if (res.isSuccess) count++
        }
        count
    }

    suspend fun batchCopyVideos(videos: List<VideoEntity>, targetFolderPath: String, targetFolderName: String): Int = withContext(Dispatchers.IO) {
        var count = 0
        videos.forEach { video ->
            val res = copyVideo(video, targetFolderPath, targetFolderName)
            if (res.isSuccess) count++
        }
        count
    }

    suspend fun batchSetFavorite(videos: List<VideoEntity>, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        videos.forEach { video ->
            videoDao.setFavorite(video.id, isFavorite)
        }
    }

    suspend fun batchSetWatchLater(videos: List<VideoEntity>, isWatchLater: Boolean) = withContext(Dispatchers.IO) {
        videos.forEach { video ->
            videoDao.setWatchLater(video.id, isWatchLater)
        }
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return try {
            dir.walkTopDown()
                .filter { it.isFile }
                .sumOf { it.length() }
        } catch (_: Exception) {
            0L
        }
    }

    private fun clearDirectoryRecursively(dir: File): Long {
        if (!dir.exists()) return 0L
        var freed = 0L
        try {
            dir.walkBottomUp().forEach { entry ->
                if (entry == dir) return@forEach
                val len = if (entry.isFile) entry.length() else 0L
                if (entry.delete()) {
                    freed += len
                }
            }
        } catch (_: Exception) {}
        return freed
    }

    fun getCacheBreakdown(): CacheBreakdown {
        val thumbBytes = com.example.player.SmartThumbnailManager.getInstance(context).getDiskCacheSizeBytes()
        val screenshotBytes = directorySizeBytes(File(context.cacheDir, "screenshots"))
        val exoBytes = directorySizeBytes(File(context.cacheDir, "exoplayer")) +
            directorySizeBytes(File(context.cacheDir, "media"))
        val shareBytes = directorySizeBytes(File(context.cacheDir, "share")) +
            directorySizeBytes(File(context.cacheDir, "transfers"))

        return CacheBreakdown(
            thumbnailCacheBytes = thumbBytes,
            exoPlayerCacheBytes = exoBytes,
            screenshotCacheBytes = screenshotBytes,
            tempShareBytes = shareBytes
        )
    }

    suspend fun clearSelectedCaches(
        thumbnails: Boolean,
        exoPlayer: Boolean,
        screenshots: Boolean,
        tempShare: Boolean
    ): Long = withContext(Dispatchers.IO) {
        var freed = 0L
        if (thumbnails) {
            freed += com.example.player.SmartThumbnailManager.getInstance(context).clearAllCaches()
        }
        if (screenshots) {
            freed += clearDirectoryRecursively(File(context.cacheDir, "screenshots"))
        }
        if (exoPlayer) {
            listOf(File(context.cacheDir, "exoplayer"), File(context.cacheDir, "media")).forEach { dir ->
                freed += clearDirectoryRecursively(dir)
            }
        }
        if (tempShare) {
            listOf(File(context.cacheDir, "share"), File(context.cacheDir, "transfers")).forEach { dir ->
                freed += clearDirectoryRecursively(dir)
            }
        }
        freed
    }

    /**
     * Automatically cleans rebuildable caches (thumbnail cache, ExoPlayer buffers, temporary share staging)
     * when total cache exceeds [thresholdMb] MB. User-captured frame screenshots are preserved.
     */
    suspend fun runAutoCleanCacheIfNeeded(thresholdMb: Int): Long = withContext(Dispatchers.IO) {
        val thresholdBytes = thresholdMb.coerceAtLeast(50).toLong() * 1024L * 1024L
        val current = getCacheBreakdown()
        if (current.totalCacheBytes <= thresholdBytes) return@withContext 0L
        clearSelectedCaches(
            thumbnails = true,
            exoPlayer = true,
            screenshots = false,
            tempShare = true
        )
    }

    fun getLibraryLocations(): List<String> {
        val list = mutableListOf<String>()
        try {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)?.let { list.add(it.absolutePath) }
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.let { list.add(it.absolutePath) }
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)?.let { list.add(it.absolutePath) }
            context.getExternalFilesDir(null)?.let { list.add(it.absolutePath) }
        } catch (e: Exception) {
            list.add("/storage/emulated/0/Movies")
            list.add("/storage/emulated/0/Download")
            list.add("/storage/emulated/0/DCIM")
        }
        return list.distinct()
    }

    suspend fun updateVideo(video: VideoEntity) = withContext(Dispatchers.IO) {
        videoDao.updateVideo(video)
    }

    suspend fun ensureRepresentativeThumbnail(video: VideoEntity): String? = withContext(Dispatchers.IO) {
        // Native embedded cover art & MediaStore thumbnails are resolved directly by Coil's VideoNativeThumbnailFetcher
        null
    }

    suspend fun importExternalUri(uri: Uri): VideoEntity = withContext(Dispatchers.IO) {
        videoDao.getVideoByUri(uri.toString())?.let { return@withContext it }

        var filename = "Imported_Video_${System.currentTimeMillis()}.mp4"
        var size = 0L

        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex >= 0) {
                    filename = cursor.getString(nameIndex) ?: filename
                }
                if (sizeIndex >= 0) {
                    size = cursor.getLong(sizeIndex)
                }
            }
        }

        var durationMs = 0L
        var width = 0
        var height = 0
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        } catch (_: Throwable) {
        } finally {
            try { retriever.release() } catch (_: Throwable) {}
        }

        val resolution = when {
            height >= 2160 || width >= 3840 -> "4K"
            height >= 1440 || width >= 2560 -> "1440p"
            height >= 1080 || width >= 1920 -> "1080p"
            height >= 720 || width >= 1280 -> "720p"
            height >= 480 -> "480p"
            height > 0 -> "${height}p"
            else -> "Auto"
        }

        val resolvedTitle = filename.substringBeforeLast('.').replace('_', ' ')
        val resolvedMime = context.contentResolver.getType(uri) ?: "video/mp4"
        val resolvedCategory = scanner.categorizeVideo(
            filename = filename,
            folderName = "Imported",
            duration = durationMs,
            width = width,
            height = height,
            folderPath = "/storage/Imported",
            title = resolvedTitle,
            mimeType = resolvedMime
        )
        val video = VideoEntity(
            id = "ext_${System.currentTimeMillis()}_${(100..999).random()}",
            uri = uri.toString(),
            title = resolvedTitle,
            filename = filename,
            folderPath = "/storage/Imported",
            folderName = "Imported",
            fileSize = size,
            duration = durationMs,
            width = width,
            height = height,
            resolution = resolution,
            format = filename.substringAfterLast('.', "MP4").uppercase(Locale.ROOT),
            mimeType = resolvedMime,
            dateAdded = System.currentTimeMillis(),
            category = resolvedCategory
        )
        videoDao.insertVideo(video)
        video
    }

    suspend fun importReceivedVideo(
        file: java.io.File,
        title: String,
        mimeType: String,
        duration: Long
    ): VideoEntity = withContext(Dispatchers.IO) {
        try {
            android.media.MediaScannerConnection.scanFile(
                context,
                arrayOf(file.absolutePath),
                arrayOf(mimeType.ifBlank { "video/mp4" })
            ) { _, _ -> }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val filename = file.name
        val format = filename.substringAfterLast('.', "MP4").uppercase(Locale.ROOT)
        val video = VideoEntity(
            id = "share_${System.currentTimeMillis()}_${(1000..9999).random()}",
            uri = Uri.fromFile(file).toString(),
            title = title.ifBlank { filename.substringBeforeLast('.').replace('_', ' ') },
            filename = filename,
            folderPath = file.parent ?: "/storage/ToWatchShare",
            folderName = "ToWatchShare",
            fileSize = file.length(),
            duration = duration,
            width = 0,
            height = 0,
            resolution = "Auto",
            format = format,
            mimeType = mimeType.ifBlank { "video/mp4" },
            dateAdded = System.currentTimeMillis(),
            category = "Received"
        )
        videoDao.insertVideo(video)
        video
    }

    // Playlists
    suspend fun createPlaylist(name: String, description: String = ""): Long = withContext(Dispatchers.IO) {
        playlistDao.createPlaylist(PlaylistEntity(name = name, description = description))
    }

    suspend fun addVideoToPlaylist(playlistId: Long, videoId: String) = withContext(Dispatchers.IO) {
        val items = playlistDao.getItemsForPlaylist(playlistId).firstOrNull() ?: emptyList()
        playlistDao.insertPlaylistItem(
            PlaylistItemEntity(
                playlistId = playlistId,
                videoId = videoId,
                orderIndex = items.size
            )
        )
    }

    suspend fun removeVideoFromPlaylist(playlistId: Long, videoId: String) = withContext(Dispatchers.IO) {
        playlistDao.removeItemFromPlaylist(playlistId, videoId)
    }

    suspend fun deletePlaylist(playlist: PlaylistEntity) = withContext(Dispatchers.IO) {
        playlistDao.deletePlaylist(playlist)
    }

    fun getVideosForPlaylist(playlistId: Long): Flow<List<VideoEntity>> {
        return playlistDao.getItemsForPlaylist(playlistId).map { items ->
            val allVideos = videoDao.getAllVisibleVideos().firstOrNull() ?: emptyList()
            val videoMap = allVideos.associateBy { it.id }
            items.mapNotNull { videoMap[it.videoId] }
        }.flowOn(Dispatchers.IO)
    }

    // Subtitle preferences per video
    suspend fun getSubtitlePreference(videoId: String): SubtitlePreferenceEntity? = withContext(Dispatchers.IO) {
        subtitleDao.getPreferencesForVideo(videoId)
    }

    suspend fun saveSubtitlePreference(preference: SubtitlePreferenceEntity) = withContext(Dispatchers.IO) {
        subtitleDao.savePreferences(preference)
    }

    // History (Deduplicated, Grouped by Today / Yesterday / Earlier, Vault-Excluded)
    fun getGroupedWatchHistory(
        nowMsProvider: () -> Long = { System.currentTimeMillis() }
    ): Flow<List<HistoryDayGroup>> {
        return combine(
            recentHistory,
            allVisibleVideos.distinctUntilChangedBy { list ->
                list.map { "${it.id}|${it.title}|${it.playbackPosition}|${it.duration}|${it.isHidden}" }
            }
        ) { historyRows, visibleVideos ->
            val visibleById = visibleVideos
                .filter { !it.isHidden && !it.isTrashed && !it.id.startsWith("vault_") }
                .associateBy { it.id }

            // Safety-belt deduplication by videoId keeping most recent entry
            val latestByVideoId = LinkedHashMap<String, PlaybackHistoryEntity>()
            historyRows.sortedByDescending { it.lastPlayedAt }.forEach { row ->
                if (!latestByVideoId.containsKey(row.videoId)) {
                    latestByVideoId[row.videoId] = row
                }
            }

            val resolvedItems = latestByVideoId.values.mapNotNull { row ->
                val video = visibleById[row.videoId] ?: return@mapNotNull null
                val effectiveDuration = row.duration.takeIf { it > 0L } ?: video.duration
                val effectivePos = if (video.playbackPosition > 0L) video.playbackPosition else row.position
                WatchHistoryItem(
                    historyId = row.id,
                    video = video,
                    watchedPositionMs = effectivePos.coerceAtLeast(0L),
                    durationMs = effectiveDuration.coerceAtLeast(0L),
                    lastPlayedAt = row.lastPlayedAt
                )
            }

            groupHistoryByDay(resolvedItems, nowMsProvider())
        }
            .flowOn(Dispatchers.Default)
            .distinctUntilChanged()
    }

    suspend fun removeHistoryItem(videoId: String) = withContext(Dispatchers.IO) {
        historyDao.deleteHistoryForVideo(videoId)
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        historyDao.clearAllHistory()
    }

    // Folder listing (ignores playbackPosition / lastPlayed ticks)
    fun getFolderSummaries(): Flow<List<FolderSummary>> {
        return allVisibleVideos
            .distinctUntilChangedBy { list ->
                list.map { Triple(it.id, it.folderPath, it.fileSize) }
            }
            .map { videos ->
                videos.groupBy { it.folderName }
                    .map { (name, list) ->
                        FolderSummary(
                            folderName = name,
                            folderPath = list.firstOrNull()?.folderPath ?: "",
                            videoCount = list.size,
                            totalSizeBytes = list.sumOf { it.fileSize },
                            latestVideo = list.maxByOrNull { it.dateAdded }
                        )
                    }
                    .sortedByDescending { it.videoCount }
            }
            .flowOn(Dispatchers.Default)
            .distinctUntilChanged()
    }

    private val partialHashCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun clearDuplicateFingerprintCache() {
        partialHashCache.clear()
    }

    private fun computePartialFileFingerprint(video: VideoEntity): String? {
        val cacheKey = "${video.uri}|${video.fileSize}|${video.dateAdded}"
        partialHashCache[cacheKey]?.let { return it }

        val computed = try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            digest.update(video.fileSize.toString().toByteArray(Charsets.UTF_8))

            val directFile = File(video.folderPath, video.filename).takeIf { it.exists() && it.isFile && it.canRead() }
            val hashed = if (directFile != null) {
                hashRandomAccessFile(directFile, digest)
            } else {
                val parsedUri = Uri.parse(video.uri)
                when (parsedUri.scheme) {
                    "file" -> {
                        val f = parsedUri.path?.let { File(it) }?.takeIf { it.exists() && it.isFile && it.canRead() }
                        if (f != null) hashRandomAccessFile(f, digest) else false
                    }
                    "content" -> {
                        hashContentUri(parsedUri, video.fileSize, digest)
                    }
                    else -> false
                }
            }
            if (!hashed) null else digest.digest().joinToString("") { "%02x".format(it) }.take(24)
        } catch (_: Throwable) {
            null
        }

        if (computed != null) {
            partialHashCache[cacheKey] = computed
        }
        return computed
    }

    private fun hashRandomAccessFile(file: File, digest: java.security.MessageDigest): Boolean {
        val len = file.length()
        if (len <= 0L) return false
        java.io.RandomAccessFile(file, "r").use { raf ->
            val chunkSize = 65_536
            val buf = ByteArray(chunkSize)
            if (len <= chunkSize * 3L) {
                var read: Int
                while (raf.read(buf).also { read = it } > 0) {
                    digest.update(buf, 0, read)
                }
            } else {
                val offsets = longArrayOf(0L, (len / 2L) - (chunkSize / 2L), len - chunkSize)
                for (offset in offsets) {
                    raf.seek(offset.coerceAtLeast(0L))
                    val read = raf.read(buf)
                    if (read > 0) digest.update(buf, 0, read)
                }
            }
        }
        return true
    }

    private fun hashContentUri(uri: Uri, knownSize: Long, digest: java.security.MessageDigest): Boolean {
        val resolver = context.contentResolver
        try {
            resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                val actualLen = if (afd.length > 0L) afd.length else knownSize
                FileInputStream(afd.fileDescriptor).use { fis ->
                    val channel = fis.channel
                    val chunkSize = 65_536
                    val buf = java.nio.ByteBuffer.allocate(chunkSize)
                    if (actualLen > chunkSize * 3L) {
                        val offsets = longArrayOf(0L, (actualLen / 2L) - (chunkSize / 2L), actualLen - chunkSize)
                        for (offset in offsets) {
                            channel.position(offset.coerceAtLeast(0L))
                            buf.clear()
                            val read = channel.read(buf)
                            if (read > 0) {
                                buf.flip()
                                digest.update(buf)
                            }
                        }
                        return true
                    } else {
                        var totalRead = 0
                        while (true) {
                            buf.clear()
                            val read = channel.read(buf)
                            if (read <= 0) break
                            buf.flip()
                            digest.update(buf)
                            totalRead += read
                        }
                        if (totalRead > 0) return true
                    }
                }
            }
        } catch (_: Throwable) {
            // Fall through to sequential InputStream hashing for non-seekable providers
        }

        return try {
            resolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(65_536)
                var remaining = 196_608
                var anyRead = false
                while (remaining > 0) {
                    val read = input.read(buf, 0, minOf(buf.size, remaining))
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                    remaining -= read
                    anyRead = true
                }
                anyRead
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    // Multi-tier duplicate detection (runs partial file hashing on IO; ignores playbackPosition ticks)
    fun findDuplicateVideos(): Flow<List<DuplicateGroup>> {
        return allVisibleVideos
            .distinctUntilChangedBy { list ->
                list.map {
                    "${it.id}|${it.title}|${it.filename}|${it.fileSize}|${it.duration}|${it.folderPath}|${it.width}|${it.height}"
                }
            }
            .map { videos ->
                detectDuplicateGroups(videos) { video ->
                    computePartialFileFingerprint(video)
                }
            }
            .flowOn(Dispatchers.IO)
            .distinctUntilChanged()
    }

    // Storage Analyzer (ignores playbackPosition ticks to prevent StatFs + sort churn)
    fun analyzeStorage(): Flow<StorageStats> {
        return allVisibleVideos
            .distinctUntilChangedBy { list ->
                list.map { Triple(it.id, it.fileSize, it.folderName) }
            }
            .map { videos ->
                val totalSize = videos.sumOf { it.fileSize }
                val folderBreakdown = videos.groupBy { it.folderName }
                    .mapValues { it.value.sumOf { v -> v.fileSize } }
                val formatBreakdown = videos.groupBy { it.format.uppercase(Locale.ROOT) }
                    .mapValues { it.value.size }
                val formatBytesBreakdown = videos.groupBy { it.format.uppercase(Locale.ROOT) }
                    .mapValues { it.value.sumOf { v -> v.fileSize } }
                val largest = videos.sortedByDescending { it.fileSize }

                // Real device storage telemetry using StatFs (Primary External Shared Storage with internal fallback)
                var devTotal = 0L
                var devAvail = 0L
                try {
                    val primaryPath = Environment.getExternalStorageDirectory()?.path
                        ?: Environment.getDataDirectory().path
                    val stat = StatFs(primaryPath)
                    val blockSize = stat.blockSizeLong
                    devTotal = stat.blockCountLong * blockSize
                    devAvail = stat.availableBlocksLong * blockSize
                } catch (e: Exception) {
                    try {
                        val stat = StatFs(Environment.getDataDirectory().path)
                        val blockSize = stat.blockSizeLong
                        devTotal = stat.blockCountLong * blockSize
                        devAvail = stat.availableBlocksLong * blockSize
                    } catch (e2: Exception) {
                        e2.printStackTrace()
                    }
                }
                val devUsed = (devTotal - devAvail).coerceAtLeast(0L)

                StorageStats(
                    totalVideosCount = videos.size,
                    totalSizeBytes = totalSize,
                    formattedTotalSize = formatBytes(totalSize),
                    folderBreakdown = folderBreakdown,
                    largestVideos = largest,
                    formatBreakdown = formatBreakdown,
                    formatBytesBreakdown = formatBytesBreakdown,
                    deviceTotalBytes = devTotal,
                    deviceAvailableBytes = devAvail,
                    deviceUsedBytes = devUsed,
                    formattedDeviceAvailable = formatBytes(devAvail),
                    formattedDeviceTotal = formatBytes(devTotal)
                )
            }
            .flowOn(Dispatchers.IO)
            .distinctUntilChanged()
    }

    // Smart On-Device AI Recommendations
    fun getSmartRecommendations(): Flow<List<SmartRecommendation>> {
        return combine(
            allVisibleVideos.distinctUntilChangedBy { list ->
                list.map {
                    "${it.id}|${it.category}|${it.folderName}|${it.isFavorite}|${it.isWatchLater}|${it.playbackPosition > 0}|${it.dateAdded}"
                }
            },
            recentHistory.distinctUntilChangedBy { rows ->
                rows.map { "${it.videoId}|${it.lastPlayedAt}|${it.position}" }
            }
        ) { videos, history ->
            computeSmartRecommendations(videos = videos, history = history)
        }
            .flowOn(Dispatchers.Default)
            .distinctUntilChanged()
    }

    companion object {
        const val TRASH_RETENTION_DAYS = 30
        const val TRASH_RETENTION_MS = TRASH_RETENTION_DAYS * 24L * 60L * 60L * 1000L

        fun remainingTrashDays(trashedAt: Long, nowMs: Long = System.currentTimeMillis()): Int {
            if (trashedAt <= 0L) return TRASH_RETENTION_DAYS
            val remainingMs = (trashedAt + TRASH_RETENTION_MS - nowMs).coerceAtLeast(0L)
            return ((remainingMs + 86_399_999L) / 86_400_000L).toInt().coerceIn(0, TRASH_RETENTION_DAYS)
        }

        private val EPISODE_SEASON_REGEX = Regex(
            """^(.*?)[\s._-]*\bs(\d{1,2})\s*[._-]?\s*e(\d{1,3})\b.*$""",
            RegexOption.IGNORE_CASE
        )
        private val EPISODE_X_REGEX = Regex(
            """^(.*?)[\s._-]*\b(\d{1,2})x(\d{2,3})\b.*$""",
            RegexOption.IGNORE_CASE
        )
        private val EPISODE_WORD_REGEX = Regex(
            """^(.*?)[\s._-]*\b(?:episode|ep)[\s._-]*(\d{1,3})\b.*$""",
            RegexOption.IGNORE_CASE
        )
        private val EPISODE_TRAILING_NUM_REGEX = Regex(
            """^(.{3,}?)\s*[-–_]\s*(\d{1,3})(?:\s*\(.*|\s*\[.*|$)""",
            RegexOption.IGNORE_CASE
        )

        fun extractSeriesEpisodeKey(title: String, filename: String): Pair<String, Int>? {
            val candidates = listOf(
                filename.substringBeforeLast('.').trim(),
                title.trim()
            ).filter { it.isNotBlank() }

            for (raw in candidates) {
                EPISODE_SEASON_REGEX.matchEntire(raw)?.let { m ->
                    val stem = normalizeSeriesStem(m.groupValues[1])
                    val season = m.groupValues[2].toIntOrNull() ?: 1
                    val ep = m.groupValues[3].toIntOrNull()
                    if (stem.isNotBlank() && ep != null) return "${stem}_s$season" to ep
                }
                EPISODE_X_REGEX.matchEntire(raw)?.let { m ->
                    val stem = normalizeSeriesStem(m.groupValues[1])
                    val season = m.groupValues[2].toIntOrNull() ?: 1
                    val ep = m.groupValues[3].toIntOrNull()
                    if (stem.isNotBlank() && ep != null) return "${stem}_s$season" to ep
                }
                EPISODE_WORD_REGEX.matchEntire(raw)?.let { m ->
                    val stem = normalizeSeriesStem(m.groupValues[1])
                    val ep = m.groupValues[2].toIntOrNull()
                    if (stem.isNotBlank() && ep != null) return stem to ep
                }
                EPISODE_TRAILING_NUM_REGEX.matchEntire(raw)?.let { m ->
                    val stem = normalizeSeriesStem(m.groupValues[1])
                    val ep = m.groupValues[2].toIntOrNull()
                    if (stem.length >= 3 && ep != null && ep in 1..1500) return stem to ep
                }
            }
            return null
        }

        private fun normalizeSeriesStem(raw: String): String {
            return raw.lowercase(Locale.ROOT)
                .replace(Regex("""[._-]+"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        fun groupHistoryByDay(
            items: List<WatchHistoryItem>,
            nowMs: Long = System.currentTimeMillis()
        ): List<HistoryDayGroup> {
            if (items.isEmpty()) return emptyList()
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val todayStart = cal.timeInMillis
            cal.add(Calendar.DAY_OF_YEAR, -1)
            val yesterdayStart = cal.timeInMillis

            val sorted = items.sortedByDescending { it.lastPlayedAt }
            val todayItems = mutableListOf<WatchHistoryItem>()
            val yesterdayItems = mutableListOf<WatchHistoryItem>()
            val earlierItems = mutableListOf<WatchHistoryItem>()

            for (item in sorted) {
                when {
                    item.lastPlayedAt >= todayStart -> todayItems.add(item)
                    item.lastPlayedAt >= yesterdayStart -> yesterdayItems.add(item)
                    else -> earlierItems.add(item)
                }
            }

            return buildList {
                if (todayItems.isNotEmpty()) add(HistoryDayGroup(HistoryDayBucket.TODAY, todayItems))
                if (yesterdayItems.isNotEmpty()) add(HistoryDayGroup(HistoryDayBucket.YESTERDAY, yesterdayItems))
                if (earlierItems.isNotEmpty()) add(HistoryDayGroup(HistoryDayBucket.EARLIER, earlierItems))
            }
        }

        fun computeSmartRecommendations(
            videos: List<VideoEntity>,
            history: List<PlaybackHistoryEntity>,
            nowMs: Long = System.currentTimeMillis(),
            limit: Int = 8
        ): List<SmartRecommendation> {
            val pool = videos.filter { !it.isHidden && !it.isTrashed && !it.id.startsWith("vault_") }
            if (pool.isEmpty()) return emptyList()

            val videoById = pool.associateBy { it.id }
            val latestHistoryByVideo = LinkedHashMap<String, PlaybackHistoryEntity>()
            history.sortedByDescending { it.lastPlayedAt }.forEach { entry ->
                if (!latestHistoryByVideo.containsKey(entry.videoId)) {
                    latestHistoryByVideo[entry.videoId] = entry
                }
            }

            val categoryAffinity = HashMap<String, Double>()
            val folderAffinity = HashMap<String, Double>()
            val nextEpisodeTargets = HashSet<Pair<String, Int>>()

            // 1. Learn from Favorites & Watch Later
            pool.forEach { v ->
                if (v.isFavorite) {
                    categoryAffinity[v.category] = (categoryAffinity[v.category] ?: 0.0) + 22.0
                    folderAffinity[v.folderName] = (folderAffinity[v.folderName] ?: 0.0) + 16.0
                }
                if (v.isWatchLater) {
                    categoryAffinity[v.category] = (categoryAffinity[v.category] ?: 0.0) + 12.0
                    folderAffinity[v.folderName] = (folderAffinity[v.folderName] ?: 0.0) + 8.0
                }
            }

            // 2. Learn from Watch History & Completion Ratio
            latestHistoryByVideo.values.forEach { entry ->
                val v = videoById[entry.videoId] ?: return@forEach
                val dur = entry.duration.takeIf { it > 0L } ?: v.duration
                val isRecentBoost = if (nowMs - entry.lastPlayedAt <= 7L * 86_400_000L) 6.0 else 0.0
                val completion = when {
                    entry.position == 0L && v.playbackPosition == 0L -> 1.0 // Finished video resets playbackPosition to 0
                    dur > 0L -> (entry.position.toDouble() / dur.toDouble()).coerceIn(0.0, 1.0)
                    else -> 0.5
                }
                val delta = when {
                    completion >= 0.65 -> 24.0 + isRecentBoost
                    completion >= 0.20 -> 14.0 + isRecentBoost
                    else -> -5.0
                }
                categoryAffinity[v.category] = (categoryAffinity[v.category] ?: 0.0) + delta
                if (completion >= 0.55) {
                    folderAffinity[v.folderName] = (folderAffinity[v.folderName] ?: 0.0) + 14.0
                    extractSeriesEpisodeKey(v.title, v.filename)?.let { (stem, ep) ->
                        nextEpisodeTargets.add(stem to (ep + 1))
                    }
                }
            }

            // Prefer undiscovered/non-favorite items, falling back to full pool if few candidates
            val nonFavoritePool = pool.filter { !it.isFavorite }
            val candidates = if (nonFavoritePool.size >= minOf(4, pool.size)) nonFavoritePool else pool

            val scored = candidates.map { v ->
                val epKey = extractSeriesEpisodeKey(v.title, v.filename)
                val isNextEpisode = epKey != null && nextEpisodeTargets.contains(epKey)
                val nextEpPoints = if (isNextEpisode) 85 else 0

                val inProgress = v.playbackPosition > 0L && (v.duration == 0L || v.playbackPosition < (v.duration * 0.95).toLong())
                val resumePoints = if (inProgress) 40 else 0
                val watchLaterPoints = if (v.isWatchLater) 36 else 0

                val catPoints = (categoryAffinity[v.category] ?: 0.0).roundToInt().coerceIn(-12, 52)
                val folderPoints = (folderAffinity[v.folderName] ?: 0.0).roundToInt().coerceIn(0, 32)

                val is4k = v.width >= 3840 || v.height >= 2160 || v.resolution.contains("4K", ignoreCase = true)
                val is1080p = !is4k && (v.width >= 1920 || v.height >= 1080 || v.resolution.contains("1080", ignoreCase = true))
                val qualityPoints = when {
                    is4k -> 18
                    is1080p -> 10
                    else -> 0
                }

                val ageMs = (nowMs - v.dateAdded).coerceAtLeast(0L)
                val freshPoints = when {
                    ageMs <= 3L * 86_400_000L -> 14
                    ageMs <= 14L * 86_400_000L -> 7
                    else -> 0
                }

                val histEntry = latestHistoryByVideo[v.id]
                val completedRecentlyPenalty = if (
                    histEntry != null && !inProgress &&
                    (histEntry.position == 0L || (v.duration > 0L && histEntry.position >= (v.duration * 0.92).toLong()))
                ) {
                    -24
                } else {
                    0
                }

                val totalScore = nextEpPoints + resumePoints + watchLaterPoints +
                    catPoints + folderPoints + qualityPoints + freshPoints + completedRecentlyPenalty

                val reasonTag = when {
                    isNextEpisode -> "Next Episode"
                    resumePoints >= watchLaterPoints && resumePoints > 0 && resumePoints >= catPoints -> "Continue Progress"
                    watchLaterPoints > 0 && watchLaterPoints >= catPoints -> "Watch Later Pick"
                    catPoints >= 16 && v.category.isNotBlank() && !v.category.equals("Other", ignoreCase = true) ->
                        "Because You Like ${v.category}"
                    folderPoints >= 14 && v.folderName.isNotBlank() ->
                        "From ${v.folderName.take(18)}"
                    is4k -> "4K Showcase"
                    freshPoints >= 14 -> "Fresh Addition"
                    is1080p -> "Full HD Pick"
                    else -> "Smart Pick"
                }

                SmartRecommendation(video = v, score = totalScore, reasonTag = reasonTag)
            }.sortedWith(
                compareByDescending<SmartRecommendation> { it.score }
                    .thenByDescending { it.video.dateAdded }
                    .thenBy { it.video.id }
            )

            // Diversity selection pass: cap 2 per category and 2 per folder (except Next Episode)
            val chosen = ArrayList<SmartRecommendation>(minOf(limit, scored.size))
            val chosenIds = HashSet<String>()
            val catCount = HashMap<String, Int>()
            val folderCount = HashMap<String, Int>()

            for (rec in scored) {
                if (chosen.size >= limit) break
                val cCount = catCount[rec.video.category] ?: 0
                val fCount = folderCount[rec.video.folderName] ?: 0
                val allow = rec.reasonTag == "Next Episode" || (cCount < 2 && fCount < 2)
                if (allow) {
                    chosen.add(rec)
                    chosenIds.add(rec.video.id)
                    catCount[rec.video.category] = cCount + 1
                    folderCount[rec.video.folderName] = fCount + 1
                }
            }

            if (chosen.size < minOf(limit, scored.size)) {
                for (rec in scored) {
                    if (chosen.size >= limit) break
                    if (chosenIds.add(rec.video.id)) {
                        chosen.add(rec)
                    }
                }
            }

            return chosen
        }
        private val COPY_SUFFIX_PATTERNS = listOf(
            Regex("""\s*\(\s*(?:copy|\d{1,2})\s*\)$""", RegexOption.IGNORE_CASE),
            Regex("""\s*\[\s*(?:copy|\d{1,2})\s*\]$""", RegexOption.IGNORE_CASE),
            Regex("""\s*[-_]\s*copy(?:\s*\d*)?$""", RegexOption.IGNORE_CASE),
            Regex("""\s+\bcopy\b(?:\s+\d+)?$""", RegexOption.IGNORE_CASE)
        )
        private val COPY_PREFIX_PATTERN = Regex("""^copy\s+of\s+""", RegexOption.IGNORE_CASE)

        fun hasCopySuffix(nameOrTitle: String): Boolean {
            val stem = nameOrTitle.substringBeforeLast('.').trim()
            return COPY_PREFIX_PATTERN.containsMatchIn(stem) ||
                COPY_SUFFIX_PATTERNS.any { it.containsMatchIn(stem) }
        }

        fun normalizeCopyTitle(title: String, filename: String): String {
            val fileStem = filename.substringBeforeLast('.').trim()
            val candidate = if (fileStem.length >= title.trim().length) fileStem else title.trim()
            var cleaned = candidate.lowercase(Locale.ROOT)
                .replace('_', ' ')
                .replace('.', ' ')
                .replace(Regex("""\s+"""), " ")
                .trim()
            cleaned = cleaned.replace(COPY_PREFIX_PATTERN, "").trim()
            var changed = true
            while (changed) {
                changed = false
                for (regex in COPY_SUFFIX_PATTERNS) {
                    val next = regex.replace(cleaned, "").trim()
                    if (next != cleaned && next.length >= 2) {
                        cleaned = next
                        changed = true
                    }
                }
            }
            return cleaned
        }

        fun chooseRecommendedKeepVideo(group: List<VideoEntity>): VideoEntity {
            return group.minWith(
                compareByDescending<VideoEntity> { it.width.toLong() * it.height.toLong() }
                    .thenByDescending { it.fileSize }
                    .thenByDescending { (if (it.isFavorite) 2 else 0) + (if (it.isWatchLater || it.playbackPosition > 0L) 1 else 0) }
                    .thenBy { if (hasCopySuffix(it.filename) || hasCopySuffix(it.title)) 1 else 0 }
                    .thenBy { it.dateAdded }
                    .thenBy { it.id }
            )
        }

        private fun buildOrderedGroup(
            key: String,
            reason: String,
            matchType: DuplicateMatchType,
            rawVideos: List<VideoEntity>
        ): DuplicateGroup {
            val keep = chooseRecommendedKeepVideo(rawVideos)
            val rest = rawVideos.filter { it.id != keep.id }
                .sortedWith(compareByDescending<VideoEntity> { it.dateAdded }.thenBy { it.fileSize })
            val ordered = listOf(keep) + rest
            val reclaimable = (ordered.sumOf { it.fileSize } - keep.fileSize).coerceAtLeast(0L)
            return DuplicateGroup(
                key = key,
                reason = reason,
                videos = ordered,
                matchType = matchType,
                recommendedKeepId = keep.id,
                reclaimableBytes = reclaimable
            )
        }

        private fun compatibleDuration(a: VideoEntity, b: VideoEntity, toleranceMs: Long): Boolean {
            if (a.duration <= 0L || b.duration <= 0L) return true
            return abs(a.duration - b.duration) <= toleranceMs
        }

        private fun compatibleResolution(a: VideoEntity, b: VideoEntity): Boolean {
            if (a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0) return true
            return a.width == b.width && a.height == b.height
        }

        fun detectDuplicateGroups(
            videos: List<VideoEntity>,
            fingerprintProvider: ((VideoEntity) -> String?)? = null
        ): List<DuplicateGroup> {
            if (videos.size < 2) return emptyList()

            val groups = mutableListOf<DuplicateGroup>()
            val matchedIds = HashSet<String>()
            val computedHashes = HashMap<String, String?>()

            // Tier 1: Exact fileSize + verified partial SHA-256 byte fingerprint
            val byExactSize = videos.filter { it.fileSize > 0L }
                .groupBy { it.fileSize }
                .filterValues { it.size > 1 }

            if (fingerprintProvider != null) {
                for ((size, candidates) in byExactSize) {
                    val hashBuckets = LinkedHashMap<String, MutableList<VideoEntity>>()
                    for (video in candidates) {
                        val hash = computedHashes.getOrPut(video.id) { fingerprintProvider(video) }
                        if (!hash.isNullOrBlank()) {
                            hashBuckets.getOrPut(hash) { mutableListOf() }.add(video)
                        }
                    }
                    for ((hash, bucket) in hashBuckets) {
                        if (bucket.size > 1) {
                            groups.add(
                                buildOrderedGroup(
                                    key = "exact_${size}_$hash",
                                    reason = "Exact file copy (${formatBytes(size)})",
                                    matchType = DuplicateMatchType.EXACT_HASH,
                                    rawVideos = bucket
                                )
                            )
                            bucket.forEach { matchedIds.add(it.id) }
                        }
                    }
                }
            }

            // Tier 2: Identical or near-identical stream metadata (exact size when hash unavailable, OR matching duration + resolution + <=1% size)
            val tier2Pool = videos.filter { !matchedIds.contains(it.id) && it.fileSize > 0L }

            // 2a. Exact fileSize with compatible duration & resolution (when hashes were unavailable/unreadable or not provided)
            tier2Pool.groupBy { it.fileSize }
                .filterValues { it.size > 1 }
                .forEach { (size, bucket) ->
                    // Cluster only items that don't have two *different* verified hashes and share compatible duration/resolution
                    val usedInBucket = BooleanArray(bucket.size)
                    for (i in bucket.indices) {
                        if (usedInBucket[i]) continue
                        val seed = bucket[i]
                        val cluster = mutableListOf(seed)
                        usedInBucket[i] = true
                        for (j in i + 1 until bucket.size) {
                            if (usedInBucket[j]) continue
                            val other = bucket[j]
                            val hashA = computedHashes[seed.id]
                            val hashB = computedHashes[other.id]
                            val hashesKnownAndDifferent = !hashA.isNullOrBlank() && !hashB.isNullOrBlank() && hashA != hashB
                            if (!hashesKnownAndDifferent &&
                                compatibleDuration(seed, other, 1_000L) &&
                                compatibleResolution(seed, other)
                            ) {
                                cluster.add(other)
                                usedInBucket[j] = true
                            }
                        }
                        if (cluster.size > 1) {
                            val durLabel = cluster.firstOrNull { it.duration > 0L }?.let { " • ${formatDuration(it.duration)}" } ?: ""
                            groups.add(
                                buildOrderedGroup(
                                    key = "size_${size}_${cluster.first().id}",
                                    reason = "Identical file size (${formatBytes(size)}$durLabel)",
                                    matchType = DuplicateMatchType.STREAM_METADATA,
                                    rawVideos = cluster
                                )
                            )
                            cluster.forEach { matchedIds.add(it.id) }
                        }
                    }
                }

            // 2b. Re-muxed / slightly trimmed stream duplicates: duration >= 3s within 1s, identical known resolution, size within 1%
            val tier2bPool = videos.filter {
                !matchedIds.contains(it.id) && it.fileSize > 0L && it.duration >= 3_000L && it.width > 0 && it.height > 0
            }.sortedBy { it.duration }

            val used2b = BooleanArray(tier2bPool.size)
            for (i in tier2bPool.indices) {
                if (used2b[i]) continue
                val seed = tier2bPool[i]
                val cluster = mutableListOf(seed)
                used2b[i] = true
                for (j in i + 1 until tier2bPool.size) {
                    if (used2b[j]) continue
                    val other = tier2bPool[j]
                    if (other.duration - seed.duration > 1_000L) break
                    val sizeDiff = abs(seed.fileSize - other.fileSize)
                    val sizeLimit = maxOf(16_384L, minOf(seed.fileSize, other.fileSize) / 100L)
                    if (seed.width == other.width && seed.height == other.height && sizeDiff <= sizeLimit) {
                        cluster.add(other)
                        used2b[j] = true
                    }
                }
                if (cluster.size > 1) {
                    groups.add(
                        buildOrderedGroup(
                            key = "stream_${seed.width}x${seed.height}_${seed.duration / 1000}_${seed.id}",
                            reason = "Matching duration & resolution (${formatDuration(seed.duration)})",
                            matchType = DuplicateMatchType.STREAM_METADATA,
                            rawVideos = cluster
                        )
                    )
                    cluster.forEach { matchedIds.add(it.id) }
                }
            }

            // Tier 3: Normalized copy title/filename match (e.g. "Movie (1).mp4" & "Movie.mp4") with compatible duration
            val tier3Pool = videos.filter { !matchedIds.contains(it.id) }
            tier3Pool.groupBy { normalizeCopyTitle(it.title, it.filename) }
                .filter { (stem, list) -> stem.length >= 3 && list.size > 1 }
                .forEach { (stem, candidates) ->
                    val used3 = BooleanArray(candidates.size)
                    for (i in candidates.indices) {
                        if (used3[i]) continue
                        val seed = candidates[i]
                        val cluster = mutableListOf(seed)
                        used3[i] = true
                        for (j in i + 1 until candidates.size) {
                            if (used3[j]) continue
                            val other = candidates[j]
                            val minDur = minOf(seed.duration, other.duration)
                            val durTol = maxOf(3_000L, minDur / 10L)
                            if (compatibleDuration(seed, other, durTol)) {
                                cluster.add(other)
                                used3[j] = true
                            }
                        }
                        if (cluster.size > 1) {
                            groups.add(
                                buildOrderedGroup(
                                    key = "name_${stem}_${cluster.first().id}",
                                    reason = "Matching copy name (\"${seed.title.take(28)}\")",
                                    matchType = DuplicateMatchType.COPY_NAME,
                                    rawVideos = cluster
                                )
                            )
                            cluster.forEach { matchedIds.add(it.id) }
                        }
                    }
                }

            return groups.sortedWith(
                compareBy<DuplicateGroup> { it.matchType.ordinal }
                    .thenByDescending { it.reclaimableBytes }
            )
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0) return "0 MB"
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format(Locale.US, "%.2f GB", mb / 1024.0)
            } else {
                String.format(Locale.US, "%.1f MB", mb)
            }
        }

        fun formatDuration(ms: Long): String {
            if (ms <= 0) return "00:00"
            val totalSec = ms / 1000
            val sec = totalSec % 60
            val min = (totalSec / 60) % 60
            val hours = totalSec / 3600
            return if (hours > 0) {
                String.format(Locale.US, "%02d:%02d:%02d", hours, min, sec)
            } else {
                String.format(Locale.US, "%02d:%02d", min, sec)
            }
        }

        fun networkStreamToVideoEntity(stream: NetworkStreamEntity): VideoEntity {
            val proto = com.example.player.StreamProtocol.fromStored(stream.protocol)
            return VideoEntity(
                id = "stream_${stream.id}",
                uri = stream.url,
                title = stream.title,
                filename = stream.title,
                folderPath = stream.groupTitle?.takeIf { it.isNotBlank() } ?: "Network Streams",
                folderName = stream.groupTitle?.takeIf { it.isNotBlank() } ?: "Network Streams",
                fileSize = 0L,
                duration = if (stream.isLive) 0L else stream.durationMs.coerceAtLeast(0L),
                width = 0,
                height = 0,
                resolution = if (stream.isLive) "LIVE" else proto.displayLabel,
                format = proto.displayLabel,
                mimeType = when (proto) {
                    com.example.player.StreamProtocol.HLS -> "application/x-mpegURL"
                    com.example.player.StreamProtocol.DASH -> "application/dash+xml"
                    com.example.player.StreamProtocol.RTSP -> "application/x-rtsp"
                    else -> "video/*"
                },
                dateAdded = stream.createdAt,
                lastPlayed = stream.lastPlayedAt,
                playbackPosition = if (stream.isLive) 0L else stream.lastPositionMs.coerceAtLeast(0L),
                isFavorite = stream.isFavorite,
                isWatchLater = false,
                isHidden = false,
                category = "Stream"
            )
        }
    }

    suspend fun getNetworkStreamById(id: String): NetworkStreamEntity? = withContext(Dispatchers.IO) {
        networkStreamDao.getStreamById(id)
    }

    suspend fun getNetworkStreamByUrl(url: String): NetworkStreamEntity? = withContext(Dispatchers.IO) {
        networkStreamDao.getStreamByUrl(url)
    }

    suspend fun upsertNetworkStream(stream: NetworkStreamEntity): NetworkStreamEntity = withContext(Dispatchers.IO) {
        val existing = networkStreamDao.getStreamById(stream.id)
            ?: networkStreamDao.getStreamByUrl(stream.url)
        val merged = if (existing != null && existing.id != stream.id) {
            stream.copy(
                id = existing.id,
                isFavorite = stream.isFavorite || existing.isFavorite,
                isPinned = stream.isPinned || existing.isPinned,
                lastPlayedAt = maxOf(stream.lastPlayedAt, existing.lastPlayedAt),
                lastPositionMs = if (stream.lastPositionMs > 0L) stream.lastPositionMs else existing.lastPositionMs,
                durationMs = if (stream.durationMs > 0L) stream.durationMs else existing.durationMs,
                createdAt = existing.createdAt
            )
        } else {
            stream
        }
        networkStreamDao.upsertStream(merged)
        merged
    }

    suspend fun upsertNetworkStreams(streams: List<NetworkStreamEntity>) = withContext(Dispatchers.IO) {
        if (streams.isEmpty()) return@withContext
        database.withTransaction {
            val existingByUrl = mutableMapOf<String, NetworkStreamEntity>()
            streams.forEach { entry ->
                val prev = networkStreamDao.getStreamByUrl(entry.url)
                if (prev != null) existingByUrl[entry.url] = prev
            }
            val merged = streams.map { entry ->
                val prev = existingByUrl[entry.url]
                if (prev != null) {
                    entry.copy(
                        id = prev.id,
                        isFavorite = prev.isFavorite,
                        isPinned = prev.isPinned,
                        lastPlayedAt = prev.lastPlayedAt,
                        lastPositionMs = prev.lastPositionMs,
                        durationMs = if (prev.durationMs > 0L) prev.durationMs else entry.durationMs,
                        createdAt = prev.createdAt
                    )
                } else entry
            }
            networkStreamDao.upsertStreams(merged)
        }
    }

    suspend fun setNetworkStreamFavorite(id: String, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        networkStreamDao.setFavorite(id, isFavorite)
    }

    suspend fun setNetworkStreamPinned(id: String, isPinned: Boolean) = withContext(Dispatchers.IO) {
        networkStreamDao.setPinned(id, isPinned)
    }

    suspend fun updateNetworkStreamPlayback(
        id: String,
        positionMs: Long,
        durationMs: Long,
        isLive: Boolean
    ) = withContext(Dispatchers.IO) {
        val safePos = if (isLive) 0L else positionMs.coerceAtLeast(0L)
        networkStreamDao.updatePlaybackState(
            id = id,
            timestamp = System.currentTimeMillis(),
            positionMs = safePos,
            durationMs = if (isLive) 0L else durationMs.coerceAtLeast(0L),
            isLive = isLive
        )
    }

    suspend fun deleteNetworkStream(id: String) = withContext(Dispatchers.IO) {
        networkStreamDao.deleteStreamById(id)
    }

    suspend fun deleteNetworkStreamsByIds(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        ids.toList().chunked(500).forEach { chunk ->
            networkStreamDao.deleteStreamsByIds(chunk)
        }
    }

    suspend fun setNetworkStreamsFavoriteBatch(ids: Collection<String>, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        ids.toList().chunked(500).forEach { chunk ->
            networkStreamDao.setFavoritesBatch(chunk, isFavorite)
        }
    }

    suspend fun setNetworkStreamsPinnedBatch(ids: Collection<String>, isPinned: Boolean) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        ids.toList().chunked(500).forEach { chunk ->
            networkStreamDao.setPinnedBatch(chunk, isPinned)
        }
    }

    // Named M3U Stream Playlists
    suspend fun getStreamPlaylistById(id: String): StreamPlaylistEntity? = withContext(Dispatchers.IO) {
        streamPlaylistDao.getById(id)
    }

    suspend fun upsertStreamPlaylist(playlist: StreamPlaylistEntity) = withContext(Dispatchers.IO) {
        streamPlaylistDao.upsert(playlist)
    }

    suspend fun upsertStreamPlaylists(playlists: List<StreamPlaylistEntity>) = withContext(Dispatchers.IO) {
        if (playlists.isNotEmpty()) streamPlaylistDao.upsertAll(playlists)
    }

    suspend fun deleteStreamPlaylistWithStreams(playlistId: String) = withContext(Dispatchers.IO) {
        database.withTransaction {
            epgEntryDao.deleteForPlaylist(playlistId)
            networkStreamDao.deleteStreamsByPlaylistId(playlistId)
            streamPlaylistDao.deleteById(playlistId)
        }
    }

    suspend fun replaceStreamsForPlaylist(
        playlistId: String,
        newStreams: List<NetworkStreamEntity>
    ) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val prevAll = networkStreamDao.observeAllStreams().firstOrNull().orEmpty()
            val prevByUrl = prevAll.associateBy { it.url }
            networkStreamDao.deleteStreamsByPlaylistId(playlistId)
            val merged = newStreams.map { entry ->
                val prev = prevByUrl[entry.url]
                if (prev != null) {
                    entry.copy(
                        id = prev.id,
                        isFavorite = prev.isFavorite,
                        isPinned = prev.isPinned,
                        lastPlayedAt = prev.lastPlayedAt,
                        lastPositionMs = prev.lastPositionMs,
                        durationMs = if (prev.durationMs > 0L) prev.durationMs else entry.durationMs,
                        createdAt = prev.createdAt,
                        playlistId = playlistId
                    )
                } else {
                    entry.copy(playlistId = playlistId)
                }
            }
            if (merged.isNotEmpty()) {
                networkStreamDao.upsertStreams(merged)
            }
        }
    }

    // Video Chapters / Bookmarks
    fun observeChaptersForVideo(videoId: String): Flow<List<VideoChapterEntity>> =
        videoChapterDao.observeForVideo(videoId)

    suspend fun addVideoChapter(videoId: String, title: String, timestampMs: Long): Long = withContext(Dispatchers.IO) {
        videoChapterDao.insert(
            VideoChapterEntity(
                videoId = videoId,
                title = title.trim().ifEmpty { "Chapter" },
                timestampMs = timestampMs.coerceAtLeast(0L)
            )
        )
    }

    suspend fun deleteVideoChapter(chapterId: Long) = withContext(Dispatchers.IO) {
        videoChapterDao.deleteById(chapterId)
    }

    // EPG Program Guide
    suspend fun replaceEpgEntriesForPlaylist(playlistId: String, entries: List<EpgEntryEntity>) = withContext(Dispatchers.IO) {
        epgEntryDao.replaceForPlaylist(playlistId, entries)
    }

    suspend fun getEpgEntriesForPlaylist(playlistId: String): List<EpgEntryEntity> = withContext(Dispatchers.IO) {
        epgEntryDao.getForPlaylist(playlistId)
    }

    suspend fun getAllPlaylistsSnapshot(): List<PlaylistEntity> = withContext(Dispatchers.IO) {
        playlistDao.getAllPlaylists().firstOrNull().orEmpty()
    }

    suspend fun fetchRemoteText(
        url: String,
        userAgent: String? = null,
        headers: Map<String, String> = emptyMap()
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val client = okhttp3.OkHttpClient.Builder()
                .connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
            val reqBuilder = okhttp3.Request.Builder().url(url)
            val merged = com.example.player.NetworkStreamUtils.mergeUserAgentAndHeaders(userAgent, headers)
            merged.forEach { (k, v) -> reqBuilder.header(k, v) }
            client.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}: ${response.message}")
                }
                val body = response.body ?: throw IllegalStateException("Empty response body")
                val bytes = body.bytes()
                if (bytes.size > 10 * 1024 * 1024) {
                    throw IllegalStateException("Playlist file exceeds 10 MB limit")
                }
                String(bytes, Charsets.UTF_8)
            }
        }
    }
}
