package com.example.data.repository

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs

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

class MediaRepository(private val context: Context) {

    private val database = ToWatchDatabase.getInstance(context)
    private val videoDao = database.videoDao()
    private val historyDao = database.historyDao()
    private val playlistDao = database.playlistDao()
    private val subtitleDao = database.subtitlePreferenceDao()
    private val scanner = MediaStoreScanner(context)

    val allVisibleVideos: Flow<List<VideoEntity>> = videoDao.getAllVisibleVideos()
    val continueWatchingVideos: Flow<List<VideoEntity>> = videoDao.getContinueWatchingVideos()
    val favoriteVideos: Flow<List<VideoEntity>> = videoDao.getFavoriteVideos()
    val watchLaterVideos: Flow<List<VideoEntity>> = videoDao.getWatchLaterVideos()
    val hiddenVideos: Flow<List<VideoEntity>> = videoDao.getHiddenVideos()
    val recentHistory: Flow<List<PlaybackHistoryEntity>> = historyDao.getRecentHistory()
    val allPlaylists: Flow<List<PlaylistEntity>> = playlistDao.getAllPlaylists()

    suspend fun refreshMediaLibrary(): Int = withContext(Dispatchers.IO) {
        val scanned = scanner.scanDeviceVideos()
        database.withTransaction {
            // Purge any lingering demo/mock entries permanently
            videoDao.purgeDemoVideos()

            if (scanned.isNotEmpty()) {
                // Read all existing records (including hidden vault items) inside the transaction so
                // concurrent playbackPosition, favorites, and isHidden flags are never overwritten.
                val existing = videoDao.getAllVideosSnapshot().associateBy { it.uri }
                val toUpsert = ArrayList<VideoEntity>()
                for (s in scanned) {
                    val prev = existing[s.uri]
                    val merged = if (prev != null) {
                        s.copy(
                            isFavorite = prev.isFavorite,
                            isWatchLater = prev.isWatchLater,
                            isHidden = prev.isHidden,
                            playbackPosition = prev.playbackPosition,
                            lastPlayed = prev.lastPlayed
                        )
                    } else {
                        s
                    }
                    if (prev == null || prev != merged) {
                        toUpsert.add(merged)
                    }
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
        scanned.size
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
        if (video != null) {
            historyDao.insertHistory(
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

            // 1. Attempt physical file rename if direct file
            val sourceFile = File(video.folderPath, video.filename)
            var newUri = video.uri
            if (sourceFile.exists()) {
                val targetFile = File(sourceFile.parentFile ?: File(video.folderPath), newFilename)
                if (sourceFile.renameTo(targetFile)) {
                    if (video.uri.startsWith("file://")) {
                        newUri = Uri.fromFile(targetFile).toString()
                    }
                    try {
                        MediaScannerConnection.scanFile(context, arrayOf(targetFile.absolutePath), arrayOf(video.mimeType), null)
                    } catch (ignored: Exception) {}
                }
            } else {
                // 2. Try MediaStore ContentResolver rename
                try {
                    val contentUri = Uri.parse(video.uri)
                    if (contentUri.scheme == "content") {
                        val values = ContentValues().apply {
                            put(MediaStore.Video.Media.TITLE, sanitizedTitle)
                            put(MediaStore.Video.Media.DISPLAY_NAME, newFilename)
                        }
                        context.contentResolver.update(contentUri, values, null, null)
                    }
                } catch (ignored: Exception) {}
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
                    if (sourceFile.exists()) {
                        try { sourceFile.delete() } catch (_: Exception) {}
                    }
                    try {
                        val oldUri = Uri.parse(video.uri)
                        if (oldUri.scheme == "content") {
                            context.contentResolver.delete(oldUri, null, null)
                        }
                    } catch (_: Exception) {}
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

    fun getCacheBreakdown(): CacheBreakdown {
        val thumbBytes = com.example.player.SmartThumbnailManager.getInstance(context).getDiskCacheSizeBytes()
        
        val screenshotDir = File(context.cacheDir, "screenshots")
        val screenshotBytes = try { screenshotDir.listFiles()?.sumOf { it.length() } ?: 0L } catch (e: Exception) { 0L }
        
        val exoDir = File(context.cacheDir, "exoplayer")
        val mediaDir = File(context.cacheDir, "media")
        val exoBytes = (try { exoDir.listFiles()?.sumOf { it.length() } ?: 0L } catch (e: Exception) { 0L }) +
                       (try { mediaDir.listFiles()?.sumOf { it.length() } ?: 0L } catch (e: Exception) { 0L })

        val shareDir = File(context.cacheDir, "share")
        val transferDir = File(context.cacheDir, "transfers")
        val shareBytes = (try { shareDir.listFiles()?.sumOf { it.length() } ?: 0L } catch (e: Exception) { 0L }) +
                         (try { transferDir.listFiles()?.sumOf { it.length() } ?: 0L } catch (e: Exception) { 0L })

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
            val screenshotDir = File(context.cacheDir, "screenshots")
            try {
                screenshotDir.listFiles()?.forEach {
                    val len = it.length()
                    if (it.delete()) freed += len
                }
            } catch (ignored: Exception) {}
        }
        if (exoPlayer) {
            listOf(File(context.cacheDir, "exoplayer"), File(context.cacheDir, "media")).forEach { dir ->
                try {
                    dir.listFiles()?.forEach {
                        val len = it.length()
                        if (it.delete()) freed += len
                    }
                } catch (ignored: Exception) {}
            }
        }
        if (tempShare) {
            listOf(File(context.cacheDir, "share"), File(context.cacheDir, "transfers")).forEach { dir ->
                try {
                    dir.listFiles()?.forEach {
                        val len = it.length()
                        if (it.delete()) freed += len
                    }
                } catch (ignored: Exception) {}
            }
        }
        freed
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

        val video = VideoEntity(
            id = "ext_${System.currentTimeMillis()}_${(100..999).random()}",
            uri = uri.toString(),
            title = filename.substringBeforeLast('.').replace('_', ' '),
            filename = filename,
            folderPath = "/storage/Imported",
            folderName = "Imported",
            fileSize = size,
            duration = 0L,
            width = 0,
            height = 0,
            resolution = "Auto",
            format = filename.substringAfterLast('.', "MP4").uppercase(Locale.ROOT),
            mimeType = context.contentResolver.getType(uri) ?: "video/mp4",
            dateAdded = System.currentTimeMillis(),
            category = "Downloads"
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

    // History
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

    // AI recommendations
    fun getSmartRecommendations(): Flow<List<VideoEntity>> {
        return allVisibleVideos
            .distinctUntilChangedBy { list ->
                list.map { Triple(it.id, it.isFavorite, it.playbackPosition > 0) }
            }
            .map { videos ->
                if (videos.isEmpty()) return@map emptyList()
                val favs = videos.filter { it.isFavorite }
                val favCategories = favs.groupBy { it.category }.mapValues { it.value.size }

                videos.filter { !it.isFavorite }
                    .map { v ->
                        var score = 0
                        score += (favCategories[v.category] ?: 0) * 15
                        if (v.playbackPosition > 0) score += 20
                        if (v.resolution.contains("4K") || v.resolution.contains("1080p")) score += 10
                        Pair(v, score)
                    }
                    .sortedByDescending { it.second }
                    .map { it.first }
                    .take(6)
            }
            .flowOn(Dispatchers.Default)
            .distinctUntilChanged()
    }

    companion object {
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
    }
}
