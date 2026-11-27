package com.example.data.mediastore

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.data.database.entities.VideoEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class MediaStoreScanner(private val context: Context) {

    suspend fun scanDeviceVideos(): List<VideoEntity> = withContext(Dispatchers.IO) {
        val videoList = mutableListOf<VideoEntity>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.MIME_TYPE,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.RELATIVE_PATH
            } else {
                MediaStore.Video.Media.DATA
            }
        )

        try {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndex(MediaStore.Video.Media._ID)
                if (idColumn < 0) return@use
                val nameColumn = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val titleColumn = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
                val durationColumn = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeColumn = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val widthColumn = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightColumn = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val dateAddedColumn = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
                val mimeTypeColumn = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else {
                    cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                }

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val contentUri = ContentUris.withAppendedId(collection, id).toString()
                    val filename = (if (nameColumn >= 0) cursor.getString(nameColumn) else null)
                        ?.takeIf { it.isNotBlank() } ?: "video_$id.mp4"
                    val title = if (titleColumn >= 0) cursor.getString(titleColumn) ?: filename else filename
                    val duration = (if (durationColumn >= 0) cursor.getLong(durationColumn) else 0L).coerceAtLeast(0L)
                    val size = (if (sizeColumn >= 0) cursor.getLong(sizeColumn) else 0L).coerceAtLeast(0L)
                    val width = (if (widthColumn >= 0) cursor.getInt(widthColumn) else 0).coerceAtLeast(0)
                    val height = (if (heightColumn >= 0) cursor.getInt(heightColumn) else 0).coerceAtLeast(0)
                    val dateAddedSec = if (dateAddedColumn >= 0) cursor.getLong(dateAddedColumn).coerceAtLeast(0L) else 0L
                    val dateAdded = if (dateAddedSec > 0L) dateAddedSec * 1000L else System.currentTimeMillis()
                    val mimeType = if (mimeTypeColumn >= 0) cursor.getString(mimeTypeColumn) ?: "video/mp4" else "video/mp4"

                    val rawPath = if (pathColumn >= 0) cursor.getString(pathColumn) ?: "" else ""
                    val (folderPath, folderName) = parseFolderInfo(rawPath, filename)

                    val resolution = if (width > 0 && height > 0) "${width}x${height}" else calculateResolutionLabel(height)
                    val format = extractFormat(filename, mimeType)
                    val category = categorizeVideo(filename, folderName, duration, width, height)

                    videoList.add(
                        VideoEntity(
                            id = "ms_$id",
                            uri = contentUri,
                            title = cleanTitle(title, filename),
                            filename = filename,
                            folderPath = folderPath,
                            folderName = folderName,
                            fileSize = size,
                            duration = duration,
                            width = width,
                            height = height,
                            resolution = resolution,
                            format = format,
                            mimeType = mimeType,
                            dateAdded = dateAdded,
                            category = category
                        )
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            t.printStackTrace()
        }

        videoList
    }

    private fun parseFolderInfo(rawPath: String, filename: String): Pair<String, String> {
        val clean = rawPath.replace('\\', '/').trimEnd('/')
        if (clean.isBlank()) return Pair("Internal Storage", "Videos")

        val parts = clean.split('/').filter { it.isNotBlank() }
        val folderName = parts.lastOrNull() ?: "Videos"
        return Pair(clean, folderName)
    }

    private fun cleanTitle(title: String, filename: String): String {
        val base = if (title.isNotBlank()) title else filename
        val cleaned = base.substringBeforeLast('.')
            .replace('_', ' ')
            .replace('.', ' ')
            .trim()
        return cleaned.ifBlank { filename.ifBlank { "Untitled Video" } }
    }

    private fun extractFormat(filename: String, mimeType: String): String {
        val ext = filename.substringAfterLast('.', "").uppercase(Locale.ROOT)
        if (ext.isNotBlank() && ext.length <= 5) return ext
        return mimeType.substringAfter('/', "MP4").uppercase(Locale.ROOT)
    }

    private fun calculateResolutionLabel(height: Int): String {
        return when {
            height >= 2160 -> "4K UHD"
            height >= 1440 -> "2K QHD"
            height >= 1080 -> "1080p FHD"
            height >= 720 -> "720p HD"
            height >= 480 -> "480p SD"
            else -> "SD"
        }
    }

    /**
     * AI & Rule-based auto-categorizer
     */
    fun categorizeVideo(filename: String, folderName: String, duration: Long, width: Int, height: Int): String {
        val lowerName = filename.lowercase(Locale.ROOT)
        val lowerFolder = folderName.lowercase(Locale.ROOT)

        // Shorts: Vertical video and under 65 seconds
        if (duration in 1..65_000 && height > width && height > 0) {
            return "Shorts"
        }

        // Camera / DCIM
        if (lowerFolder.contains("dcim") || lowerFolder.contains("camera") || lowerName.startsWith("vid_") || lowerName.startsWith("wp_")) {
            return "Camera Videos"
        }

        // Screen Recordings
        if (lowerFolder.contains("screen") || lowerName.contains("screen") || lowerName.contains("record") || lowerName.startsWith("rec_")) {
            return "Screen Recordings"
        }

        // TV Series
        val tvRegex = Regex("""\bs\d{1,2}e\d{1,2}\b|\bseason\s*\d+\b|\bepisode\s*\d+\b""", RegexOption.IGNORE_CASE)
        if (tvRegex.containsMatchIn(lowerName) || lowerFolder.contains("series") || lowerFolder.contains("tv shows")) {
            return "TV Series"
        }

        // Anime
        val animeWordRegex = Regex("""\banime\b""", RegexOption.IGNORE_CASE)
        if (lowerFolder.contains("anime") || animeWordRegex.containsMatchIn(lowerName) || lowerName.contains("[sub") || lowerName.contains("[judas]") || lowerName.contains("[erai-raws]")) {
            return "Anime"
        }

        // Music Videos (use word boundary for mv to prevent matching MVI_ or filenames containing 'mv')
        val mvRegex = Regex("""\bmv\b|\bm/v\b""", RegexOption.IGNORE_CASE)
        if (lowerFolder.contains("music") || lowerName.contains("official video") || lowerName.contains("music video") || mvRegex.containsMatchIn(lowerName) || lowerName.contains("lyrics") || lowerName.contains("remix")) {
            return "Music Videos"
        }

        // Downloads (including popular video downloader folders like Seal, Snaptube, VidMate, NewPipe, 1DM)
        if (lowerFolder.contains("download") || lowerFolder.contains("telegram") || lowerFolder.contains("whatsapp") ||
            lowerFolder == "seal" || lowerFolder.contains("snaptube") || lowerFolder.contains("vidmate") ||
            lowerFolder.contains("yt-dlp") || lowerFolder.contains("ytdlp") || lowerFolder == "1dm" ||
            lowerFolder == "adm" || lowerFolder.contains("newpipe")
        ) {
            return "Downloads"
        }

        // Movies: Long duration or high fidelity markers
        if (duration > 3000_000 || lowerName.contains("1080p") || lowerName.contains("720p") || lowerName.contains("bluray") || lowerName.contains("x264") || lowerName.contains("web-dl") || lowerName.contains("hevc")) {
            return "Movies"
        }

        return "Other"
    }
}
