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
                    val cleanedTitle = cleanTitle(title, filename)
                    val category = categorizeVideo(
                        filename = filename,
                        folderName = folderName,
                        duration = duration,
                        width = width,
                        height = height,
                        folderPath = folderPath,
                        title = cleanedTitle,
                        mimeType = mimeType
                    )

                    videoList.add(
                        VideoEntity(
                            id = "ms_$id",
                            uri = contentUri,
                            title = cleanedTitle,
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
     * Multi-signal, specificity-ordered media classifier across folder hierarchy,
     * word-boundary tokens, episode/anime/release signatures, aspect ratio, and runtime.
     */
    fun categorizeVideo(
        filename: String,
        folderName: String,
        duration: Long,
        width: Int,
        height: Int,
        folderPath: String = "",
        title: String = "",
        mimeType: String = ""
    ): String {
        val lowerName = filename.lowercase(Locale.ROOT)
        val lowerStem = lowerName.substringBeforeLast('.')
        val lowerTitle = title.lowercase(Locale.ROOT)
        val combinedText = "$lowerStem $lowerTitle".trim()
        val lowerFolder = folderName.lowercase(Locale.ROOT).trim()
        val lowerPath = folderPath.replace('\\', '/').lowercase(Locale.ROOT).trim()

        val pathSegments = buildSet {
            if (lowerFolder.isNotBlank()) add(lowerFolder)
            lowerPath.split('/').forEach { seg ->
                val clean = seg.trim()
                if (clean.isNotBlank()) add(clean)
            }
        }

        // 1. Screen Recordings (checked BEFORE Shorts so vertical screen recordings stay here)
        val isScreenFolder = pathSegments.any { seg ->
            seg in SCREEN_REC_FOLDERS ||
                (seg.contains("screen") && (seg.contains("record") || seg.contains("cast") || seg.contains("capture")))
        }
        if (isScreenFolder || SCREEN_REC_FILENAME_REGEX.containsMatchIn(combinedText)) {
            return "Screen Recordings"
        }

        // 2. Camera Videos (checked BEFORE Shorts so short vertical DCIM clips stay Camera Videos)
        val isDownloadOrSocialPath = pathSegments.any { seg ->
            seg in DOWNLOAD_FOLDERS || seg in SHORTS_FOLDERS ||
                seg.contains("download") || seg.contains("telegram") || seg.contains("whatsapp")
        }
        val isCameraFolder = pathSegments.any { seg ->
            seg == "dcim" || seg == "camera" || seg == "opencamera" || seg == "procam" || seg == "gcam"
        } || lowerPath.contains("/dcim/") || lowerPath.startsWith("dcim/")
        val hasUnambiguousCameraFilename = CAMERA_PREFIX_REGEX.containsMatchIn(lowerStem)
        val hasGenericVidFilename = lowerStem.startsWith("vid_") && !isDownloadOrSocialPath
        if (isCameraFolder || (!isDownloadOrSocialPath && (hasUnambiguousCameraFilename || hasGenericVidFilename))) {
            return "Camera Videos"
        }

        // 3. Anime (dedicated folders, release groups, or explicit anime tags)
        val isAnimeFolder = pathSegments.any { seg ->
            seg == "anime" || seg == "animes" || seg == "anime movies" || seg == "anime series" || seg.contains("anime")
        }
        if (isAnimeFolder || ANIME_REGEX.containsMatchIn(combinedText) || ANIME_RELEASE_REGEX.containsMatchIn(lowerName)) {
            return "Anime"
        }

        // 4. TV Series (SxxExx, 1x02, Season/Episode markers, or TV folders)
        val isSeriesFolder = pathSegments.any { seg ->
            seg in SERIES_FOLDERS || SEASON_FOLDER_REGEX.containsMatchIn(seg)
        }
        if (isSeriesFolder || TV_SERIES_REGEX.containsMatchIn(combinedText)) {
            return "TV Series"
        }

        // 5. Music Videos (word-boundary MV/M/V, Official/Lyric Video, Concert/Live, Music folders)
        val isMusicFolder = pathSegments.any { seg ->
            seg == "music" || seg == "music video" || seg == "music videos" || seg == "mtv" || seg == "concerts"
        }
        if (isMusicFolder || MUSIC_VIDEO_REGEX.containsMatchIn(combinedText)) {
            return "Music Videos"
        }

        // 6. Shorts (social short-form folders/tags or vertical clips <= 65s not captured above)
        val isShortsFolder = pathSegments.any { seg -> seg in SHORTS_FOLDERS }
        val isExplicitShortTag = SHORTS_TAG_REGEX.containsMatchIn(combinedText)
        val isVerticalShortClip = duration in 1L..65_000L && height > width && height > 0
        if (isShortsFolder || isExplicitShortTag || isVerticalShortClip) {
            return "Shorts"
        }

        // 7. Downloads (browsers, downloaders, and messaging apps)
        val isDownloadsFolder = pathSegments.any { seg ->
            seg in DOWNLOAD_FOLDERS ||
                seg.contains("download") ||
                seg.contains("telegram") ||
                seg.contains("whatsapp") ||
                seg.contains("snaptube") ||
                seg.contains("vidmate") ||
                seg.contains("yt-dlp") ||
                seg.contains("ytdlp") ||
                seg.contains("newpipe")
        }
        if (isDownloadsFolder) {
            return "Downloads"
        }

        // 8. Movies (explicit movie folders, >= 40 min feature runtime, or strong theatrical release markers)
        val isMoviesFolder = pathSegments.any { seg -> seg in MOVIES_FOLDERS }
        val isFeatureRuntime = duration >= 40L * 60_000L
        val hasTheatricalMarkers = MOVIES_RELEASE_REGEX.containsMatchIn(lowerName) &&
            (duration == 0L || duration >= 15L * 60_000L)
        if (isMoviesFolder || isFeatureRuntime || hasTheatricalMarkers) {
            return "Movies"
        }

        return "Other"
    }

    companion object {
        private val SCREEN_REC_FOLDERS = setOf(
            "screenrecordings", "screen_recordings", "screen recordings",
            "screenrecorder", "screen_recorder", "screencast",
            "azscreen", "xrecorder", "mobizen", "glrecorder", "screen capture"
        )
        private val SCREEN_REC_FILENAME_REGEX = Regex(
            """(?:^srec_|^rec_\d{8}|^screen[\s._-]?recording|\b(?:screen[\s._-]*(?:rec(?:ord(?:ing)?)?|cap(?:ture)?)|screencast|xrecorder|az[\s._-]*rec|mobizen)\b)""",
            RegexOption.IGNORE_CASE
        )
        private val CAMERA_PREFIX_REGEX = Regex(
            """^(?:pxl_\d{8}|mvimg_\d{8}|wp_\d{6,}|dji_\d{4,}|gopr\d{4}|(?:gh|gx|gp)\d{6}|\d{8}_\d{6})""",
            RegexOption.IGNORE_CASE
        )
        private val SERIES_FOLDERS = setOf(
            "series", "tv", "tv shows", "tv series", "web series", "kdrama", "k-drama", "shows", "episodes"
        )
        private val SEASON_FOLDER_REGEX = Regex("""^season[\s._-]*\d{1,2}$""", RegexOption.IGNORE_CASE)
        private val TV_SERIES_REGEX = Regex(
            """\b(?:s\d{1,2}\s*[._-]?\s*e\d{1,3}|\d{1,2}x\d{2}|season[\s._-]*\d{1,2}|episode[\s._-]*\d{1,3}|ep[\s._-]*\d{1,3}|complete[\s._-]?series)\b""",
            RegexOption.IGNORE_CASE
        )
        private val ANIME_REGEX = Regex("""\banime\b""", RegexOption.IGNORE_CASE)
        private val ANIME_RELEASE_REGEX = Regex(
            """\[(?:subsplease|erai-raws|judas|horriblesubs|nyaa|ember|asw|dkb|toonshub|commie|fff|coalgirls|doki|sub)[^\]]*\]""",
            RegexOption.IGNORE_CASE
        )
        private val MUSIC_VIDEO_REGEX = Regex(
            """\b(?:official[\s._-]*(?:music[\s._-]*)?video|music[\s._-]*video|lyric(?:s)?[\s._-]*video|m/v|mv|official[\s._-]*audio|live[\s._-]*performance|acoustic[\s._-]*session|remix)\b""",
            RegexOption.IGNORE_CASE
        )
        private val SHORTS_FOLDERS = setOf(
            "shorts", "reels", "tiktok", "statuses", "stories", "moj", "josh", "kwai", "snapchat"
        )
        private val SHORTS_TAG_REGEX = Regex(
            """#shorts\b|\b(?:yt[\s._-]*shorts|instagram[\s._-]*reels|tiktok)\b""",
            RegexOption.IGNORE_CASE
        )
        private val DOWNLOAD_FOLDERS = setOf(
            "download", "downloads", "seal", "1dm", "adm", "cobalt", "shareit", "xender",
            "facebook", "instagram", "reddit", "pinterest", "messenger", "viber", "signal", "imported"
        )
        private val MOVIES_FOLDERS = setOf(
            "movies", "movie", "cinema", "film", "films", "hollywood", "bollywood", "feature films", "bluray"
        )
        private val MOVIES_RELEASE_REGEX = Regex(
            """\b(?:bluray|blu-ray|bdrip|brrip|web-dl|webdl|webrip|dvdrip|hdrip|hdcam|camrip|telesync|remux|imax|yts|yify|rarbg|2160p\.uhd)\b""",
            RegexOption.IGNORE_CASE
        )
    }
}
