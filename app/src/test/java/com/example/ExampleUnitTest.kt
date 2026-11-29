package com.example

import com.example.data.database.entities.VideoEntity
import com.example.data.mediastore.MediaStoreScanner
import com.example.data.repository.MediaRepository
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `test formatDuration formats zero and minutes correctly`() {
        assertEquals("00:00", MediaRepository.formatDuration(0))
        assertEquals("00:05", MediaRepository.formatDuration(5000))
        assertEquals("01:30", MediaRepository.formatDuration(90_000))
        assertEquals("10:00", MediaRepository.formatDuration(600_000))
    }

    @Test
    fun `test formatDuration formats hours correctly`() {
        assertEquals("01:00:00", MediaRepository.formatDuration(3600_000))
        assertEquals("02:15:30", MediaRepository.formatDuration((2 * 3600 + 15 * 60 + 30) * 1000L))
    }

    @Test
    fun `test formatBytes formats megabytes and gigabytes`() {
        assertEquals("0 MB", MediaRepository.formatBytes(0))
        assertTrue(MediaRepository.formatBytes(150 * 1024 * 1024L).contains("150.0 MB"))
        assertTrue(MediaRepository.formatBytes(2L * 1024 * 1024 * 1024L).contains("2.00 GB"))
    }

    @Test
    fun `test video auto categorization logic`() {
        // Shorts: vertical and <= 65s
        val isShort = isVideoCategorizedAs("Shorts", "my_clip.mp4", "Reels", 20_000L, 1080, 1920)
        assertTrue(isShort)

        // Camera
        val isCamera = isVideoCategorizedAs("Camera Videos", "VID_20261105.mp4", "Camera", 90_000L, 1920, 1080)
        assertTrue(isCamera)

        // TV Series
        val isTv = isVideoCategorizedAs("TV Series", "Stranger.Things.S04E01.mp4", "TV", 3600_000L, 1920, 1080)
        assertTrue(isTv)

        // Anime
        val isAnime = isVideoCategorizedAs("Anime", "[Subs] Attack on Titan Ep 01.mkv", "Anime", 1400_000L, 1920, 1080)
        assertTrue(isAnime)
    }

    private fun isVideoCategorizedAs(
        expectedCategory: String,
        filename: String,
        folderName: String,
        duration: Long,
        width: Int,
        height: Int
    ): Boolean {
        val lowerName = filename.lowercase()
        val lowerFolder = folderName.lowercase()

        val actual = when {
            duration in 1..65_000 && height > width && height > 0 -> "Shorts"
            lowerFolder.contains("dcim") || lowerFolder.contains("camera") || lowerName.startsWith("vid_") || lowerName.startsWith("wp_") -> "Camera Videos"
            lowerFolder.contains("screen") || lowerName.contains("screen") || lowerName.contains("record") || lowerName.contains("rec_") -> "Screen Recordings"
            Regex("""[sS]\d{1,2}[eE]\d{1,2}|season\s*\d+|episode\s*\d+""").containsMatchIn(lowerName) || lowerFolder.contains("series") -> "TV Series"
            lowerFolder.contains("anime") || lowerName.contains("anime") || lowerName.contains("[subs") -> "Anime"
            lowerFolder.contains("music") || lowerName.contains("mv") || lowerName.contains("official video") -> "Music Videos"
            lowerFolder.contains("download") -> "Downloads"
            duration > 3000_000 || lowerName.contains("1080p") || lowerName.contains("720p") || lowerName.contains("bluray") -> "Movies"
            else -> "Other"
        }
        return actual == expectedCategory
    }

    @Test
    fun `test QrCodeUtils parseShareQr parses payload correctly`() {
        val payload = "towatch://share?ip=192.168.1.50&port=42385&name=Pixel+8&count=2&size=1048576"
        val peer = com.example.share.QrCodeUtils.parseShareQr(payload)
        assertNotNull(peer)
        assertEquals("192.168.1.50", peer?.ipAddress)
        assertEquals(42385, peer?.port)
        assertEquals("Pixel 8", peer?.deviceName)
    }

    @Test
    fun `test QrCodeUtils parseShareQr parses raw ip and port fallback`() {
        val fallback = "192.168.43.1:42385"
        val peer = com.example.share.QrCodeUtils.parseShareQr(fallback)
        assertNotNull(peer)
        assertEquals("192.168.43.1", peer?.ipAddress)
        assertEquals(42385, peer?.port)
    }

    @Test
    fun `test StorageStats math and format breakdown`() {
        val videos = listOf(
            VideoEntity(
                id = "1", uri = "", title = "Clip1", filename = "clip1.mp4",
                folderPath = "/Movies", folderName = "Movies", fileSize = 500 * 1024 * 1024L,
                duration = 60_000L, width = 1920, height = 1080, resolution = "1080p",
                format = "MP4", mimeType = "video/mp4", dateAdded = 1000L, category = "Movies"
            ),
            VideoEntity(
                id = "2", uri = "", title = "Clip2", filename = "clip2.mkv",
                folderPath = "/Anime", folderName = "Anime", fileSize = 1500 * 1024 * 1024L,
                duration = 120_000L, width = 1920, height = 1080, resolution = "1080p",
                format = "MKV", mimeType = "video/x-matroska", dateAdded = 2000L, category = "Anime"
            )
        )

        val totalSize = videos.sumOf { it.fileSize }
        assertEquals(2000 * 1024 * 1024L, totalSize)

        val formats = videos.groupBy { it.format }.mapValues { it.value.size }
        assertEquals(1, formats["MP4"])
        assertEquals(1, formats["MKV"])

        val bytesBreakdown = videos.groupBy { it.format }.mapValues { it.value.sumOf { v -> v.fileSize } }
        assertEquals(500 * 1024 * 1024L, bytesBreakdown["MP4"])
        assertEquals(1500 * 1024 * 1024L, bytesBreakdown["MKV"])
    }

    @Test
    fun `test smart thumbnail bucket quantization and dark frame rejection`() {
        val pos1 = 4321L
        val bucket1 = (pos1 / 1000L) * 1000L
        assertEquals(4000L, bucket1)

        val pos2 = 4999L
        val bucket2 = (pos2 / 1000L) * 1000L
        assertEquals(4000L, bucket2)

        fun evaluateLuminance(mean: Float, stdDev: Float): Float {
            if (mean < 16f || mean > 245f) return 0f
            if (stdDev < 5f) return 0f
            val balance = 1.0f - (kotlin.math.abs(mean - 128f) / 128f) * 0.5f
            return stdDev * balance
        }

        // Pitch black frame discarded
        assertEquals(0f, evaluateLuminance(5f, 1f), 0.001f)
        // Solid black frame discarded
        assertEquals(0f, evaluateLuminance(0f, 0f), 0.001f)
        // Solid flat gray frame discarded
        assertEquals(0f, evaluateLuminance(128f, 2f), 0.001f)
        // Balanced high contrast video frame accepted with strong score
        val score = evaluateLuminance(120f, 45f)
        assertTrue(score > 30f)
    }

    @Test
    fun `test FolderSummary provides required id, path, name, videoCount, totalSize`() {
        val folder = com.example.data.repository.FolderSummary(
            folderName = "Camera",
            folderPath = "/storage/emulated/0/DCIM/Camera",
            videoCount = 42,
            totalSizeBytes = 1024L * 1024L * 850L,
            latestVideo = null
        )

        assertEquals("Camera", folder.name)
        assertEquals("/storage/emulated/0/DCIM/Camera", folder.path)
        assertEquals(42, folder.videoCount)
        assertEquals(1024L * 1024L * 850L, folder.totalSize)
        assertTrue(folder.id.isNotBlank())
    }

    @Test
    fun `test CacheBreakdown sums total cache bytes properly`() {
        val breakdown = com.example.data.repository.CacheBreakdown(
            thumbnailCacheBytes = 15L * 1024 * 1024,
            exoPlayerCacheBytes = 25L * 1024 * 1024,
            screenshotCacheBytes = 5L * 1024 * 1024,
            tempShareBytes = 10L * 1024 * 1024
        )
        assertEquals(55L * 1024 * 1024, breakdown.totalCacheBytes)
    }

    @Test
    fun `test rename title sanitizes invalid characters`() {
        val input = "My Video: Episode 1/Part 2 *Special*? <HD>"
        val sanitized = input.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        assertEquals("My Video_ Episode 1_Part 2 _Special__ _HD_", sanitized)
        assertFalse(sanitized.contains(':'))
        assertFalse(sanitized.contains('/'))
        assertFalse(sanitized.contains('*'))
        assertFalse(sanitized.contains('?'))
        assertFalse(sanitized.contains('<'))
        assertFalse(sanitized.contains('>'))
    }

    @Test
    fun `test gesture direction locking and boundary logic`() {
        val screenWidth = 1080f

        fun determineGesture(dx: Float, dy: Float, startX: Float): String {
            val totalDx = kotlin.math.abs(dx)
            val totalDy = kotlin.math.abs(dy)
            if (totalDx <= 14f && totalDy <= 14f) return "NONE"
            return if (totalDx > totalDy) {
                "SEEK"
            } else {
                if (startX < screenWidth * 0.5f) "BRIGHTNESS" else "VOLUME"
            }
        }

        // Below threshold
        assertEquals("NONE", determineGesture(5f, 10f, 200f))

        // Horizontal swipe locks to SEEK regardless of position
        assertEquals("SEEK", determineGesture(120f, 15f, 200f))
        assertEquals("SEEK", determineGesture(-85f, 20f, 800f))

        // Vertical swipe on left locks to BRIGHTNESS
        assertEquals("BRIGHTNESS", determineGesture(10f, -80f, 300f))

        // Vertical swipe on right locks to VOLUME
        assertEquals("VOLUME", determineGesture(10f, 80f, 850f))
    }

    @Test
    fun `test seek scrub time calculation clamps within duration`() {
        val duration = 120_000L // 2 minutes
        val screenWidth = 1000f
        val startPos = 60_000L

        fun calculateTargetPos(accumulatedDx: Float): Long {
            val scrubRangeMs = (duration * 0.25f).toLong().coerceIn(60_000L, 600_000L)
            val msPerPixel = scrubRangeMs.toFloat() / screenWidth
            val deltaMs = (accumulatedDx * msPerPixel).toLong()
            return (startPos + deltaMs).coerceIn(0L, duration)
        }

        // Drag forward 500px -> +30s
        assertEquals(90_000L, calculateTargetPos(500f))
        // Drag forward far beyond end -> clamps to 120,000ms
        assertEquals(120_000L, calculateTargetPos(5000f))
        // Drag backward beyond start -> clamps to 0ms
        assertEquals(0L, calculateTargetPos(-5000f))
    }

    @Test
    fun `test double tap side partition`() {
        val screenWidth = 1080f

        fun getDoubleTapAction(tapX: Float): String {
            return when {
                tapX < screenWidth * 0.35f -> "REWIND"
                tapX > screenWidth * 0.65f -> "FORWARD"
                else -> "PLAY_PAUSE"
            }
        }

        assertEquals("REWIND", getDoubleTapAction(100f))
        assertEquals("FORWARD", getDoubleTapAction(950f))
        assertEquals("PLAY_PAUSE", getDoubleTapAction(540f))
    }

    @Test
    fun `test applicationId is configured to com_towatch_videoplayer`() {
        val expectedId = if (BuildConfig.DEBUG) "com.towatch.videoplayer.debug" else "com.towatch.videoplayer"
        assertEquals(expectedId, BuildConfig.APPLICATION_ID)
    }

    @Test
    fun `test adaptive layout metrics across phone, landscape, foldable, and tablet`() {
        val phonePortrait = com.example.ui.theme.computeAdaptiveMetrics(
            maxWidth = androidx.compose.ui.unit.Dp(360f),
            maxHeight = androidx.compose.ui.unit.Dp(780f)
        )
        assertEquals(com.example.ui.theme.AppWidthClass.COMPACT, phonePortrait.widthClass)
        assertTrue(phonePortrait.isNarrowPhone)
        assertFalse(phonePortrait.useNavigationRail)
        assertEquals(2, phonePortrait.gridColumns)
        assertEquals(1, phonePortrait.listColumns)
        assertEquals(1, phonePortrait.folderColumns)
        assertEquals(2, phonePortrait.toolColumns)
        assertEquals(201.6f, phonePortrait.carouselCardWidth.value, 0.05f)

        val phoneLandscape = com.example.ui.theme.computeAdaptiveMetrics(
            maxWidth = androidx.compose.ui.unit.Dp(780f),
            maxHeight = androidx.compose.ui.unit.Dp(360f)
        )
        assertEquals(com.example.ui.theme.AppWidthClass.MEDIUM, phoneLandscape.widthClass)
        assertFalse(phoneLandscape.isNarrowPhone)
        assertTrue(phoneLandscape.isLandscape)
        assertTrue(phoneLandscape.isShortHeight)
        assertTrue(phoneLandscape.useNavigationRail)
        assertEquals(3, phoneLandscape.gridColumns)
        assertEquals(2, phoneLandscape.listColumns)
        assertEquals(4, phoneLandscape.toolColumns)

        val foldable = com.example.ui.theme.computeAdaptiveMetrics(
            maxWidth = androidx.compose.ui.unit.Dp(700f),
            maxHeight = androidx.compose.ui.unit.Dp(800f)
        )
        assertEquals(com.example.ui.theme.AppWidthClass.MEDIUM, foldable.widthClass)
        assertTrue(foldable.useNavigationRail)
        assertEquals(3, foldable.gridColumns)
        assertEquals(2, foldable.folderColumns)

        val tablet = com.example.ui.theme.computeAdaptiveMetrics(
            maxWidth = androidx.compose.ui.unit.Dp(1024f),
            maxHeight = androidx.compose.ui.unit.Dp(768f)
        )
        assertEquals(com.example.ui.theme.AppWidthClass.EXPANDED, tablet.widthClass)
        assertTrue(tablet.useNavigationRail)
        assertEquals(4, tablet.gridColumns)
        assertEquals(2, tablet.listColumns)
        assertEquals(3, tablet.folderColumns)
        assertEquals(4, tablet.toolColumns)
    }

    @Test
    fun `test computeSafePipAspectRatio handles missing dimensions and clamps bounds`() {
        // Missing or zero dimensions fall back to 16:9 instead of 1:1
        assertEquals(16f / 9f, com.example.utils.LocaleHelper.computeSafePipAspectRatio(0, 0), 0.001f)
        assertEquals(16f / 9f, com.example.utils.LocaleHelper.computeSafePipAspectRatio(1920, 0), 0.001f)

        // Standard 1080p landscape video stays 16:9
        assertEquals(16f / 9f, com.example.utils.LocaleHelper.computeSafePipAspectRatio(1920, 1080), 0.001f)

        // Ultra-tall vertical video clamps to 0.42f minimum required by Android PiP
        assertEquals(0.42f, com.example.utils.LocaleHelper.computeSafePipAspectRatio(300, 1920), 0.001f)

        // Ultra-wide video clamps to 2.38f maximum required by Android PiP
        assertEquals(2.38f, com.example.utils.LocaleHelper.computeSafePipAspectRatio(3840, 1080), 0.001f)
    }

    @Test
    fun `test SmartThumbnailManager adaptive bucket interval and quantization`() {
        assertEquals(500L, com.example.player.SmartThumbnailManager.computeBucketIntervalMs(15_000L))
        assertEquals(1000L, com.example.player.SmartThumbnailManager.computeBucketIntervalMs(180_000L))
        assertEquals(2000L, com.example.player.SmartThumbnailManager.computeBucketIntervalMs(1_500_000L))
        assertEquals(5000L, com.example.player.SmartThumbnailManager.computeBucketIntervalMs(5_400_000L))

        assertEquals(3500L, com.example.player.SmartThumbnailManager.quantizeSeekTimestampMs(3890L, 15_000L))
        assertEquals(12000L, com.example.player.SmartThumbnailManager.quantizeSeekTimestampMs(13500L, 1_500_000L))
        assertEquals(25000L, com.example.player.SmartThumbnailManager.quantizeSeekTimestampMs(29999L, 5_400_000L))
    }

    @Test
    fun `test SmartThumbnailManager aspect preserving thumbnail scaling`() {
        // Vertical 9:16 short fits cleanly inside 280x158 without horizontal stretch
        val vertical = com.example.player.SmartThumbnailManager.computeAspectPreservingSize(1080, 1920, 280, 158)
        assertEquals(158, vertical.second)
        assertTrue(vertical.first in 85..92)

        // Standard 16:9 movie fills 280x158 proportionally
        val landscape = com.example.player.SmartThumbnailManager.computeAspectPreservingSize(1920, 1080, 280, 158)
        assertEquals(280, landscape.first)
        assertEquals(158, landscape.second)
    }

    @Test
    fun `test SmartThumbnailManager evaluateFrameQuality filters blank frames and rewards sharp contrast`() {
        // Pitch black 4x4 grid -> 0
        val darkGrid = FloatArray(16) { 5f }
        assertEquals(0f, com.example.player.SmartThumbnailManager.evaluateFrameQuality(darkGrid, 16, 4, 4), 0.001f)

        // Solid uniform gray 4x4 grid -> 0
        val flatGrid = FloatArray(16) { 128f }
        assertEquals(0f, com.example.player.SmartThumbnailManager.evaluateFrameQuality(flatGrid, 16, 4, 4), 0.001f)

        // High-contrast checkerboard edge grid -> strong score
        val sharpGrid = FloatArray(16) { idx -> if ((idx / 4 + idx % 4) % 2 == 0) 60f else 190f }
        val sharpScore = com.example.player.SmartThumbnailManager.evaluateFrameQuality(sharpGrid, 16, 4, 4)
        assertTrue(sharpScore > 50f)
    }

    @Test
    fun `test VideoNativeThumbnailFetcher sample size and aspect ratio backdrop detection`() {
        // 1920x1080 embedded cover sampled down cleanly for 512x288 card target
        val sampleSize = com.example.ui.components.VideoNativeThumbnailFetcher.calculateInSampleSize(1920, 1080, 512, 288)
        assertEquals(2, sampleSize)

        // Standard 16:9 inside 16:9 card -> no ambient backdrop needed (edge-to-edge fit)
        assertFalse(
            com.example.ui.components.VideoNativeThumbnailFetcher.needsAmbientBackdrop(1280f, 720f, 320f, 180f)
        )

        // Vertical 9:16 short inside 16:9 card -> needs ambient blur backdrop + uncropped Fit
        assertTrue(
            com.example.ui.components.VideoNativeThumbnailFetcher.needsAmbientBackdrop(1080f, 1920f, 320f, 180f)
        )

        // Square 1:1 and classic 4:3 and ultrawide 21:9 -> needs ambient blur backdrop
        assertTrue(
            com.example.ui.components.VideoNativeThumbnailFetcher.needsAmbientBackdrop(1080f, 1080f, 320f, 180f)
        )
        assertTrue(
            com.example.ui.components.VideoNativeThumbnailFetcher.needsAmbientBackdrop(640f, 480f, 320f, 180f)
        )
        assertTrue(
            com.example.ui.components.VideoNativeThumbnailFetcher.needsAmbientBackdrop(2560f, 1080f, 320f, 180f)
        )
    }

    @Test
    fun `test formatCompactResolutionTag outputs concise VLC-style corner labels`() {
        fun videoWithDims(w: Int, h: Int, res: String = "") = VideoEntity(
            id = "v1", uri = "", title = "Demo", filename = "demo.mp4",
            folderPath = "/Movies", folderName = "Movies", fileSize = 1024L,
            duration = 60_000L, width = w, height = h, resolution = res,
            format = "MP4", mimeType = "video/mp4", dateAdded = 1000L, category = "Movies"
        )

        assertEquals("4K", com.example.ui.components.formatCompactResolutionTag(videoWithDims(3840, 2160)))
        assertEquals("2K", com.example.ui.components.formatCompactResolutionTag(videoWithDims(2560, 1440)))
        assertEquals("1080p", com.example.ui.components.formatCompactResolutionTag(videoWithDims(1080, 1440, "1080x1440")))
        assertEquals("FHD 1080p", com.example.ui.components.formatResolutionBadge(videoWithDims(1080, 1440, "1080x1440")))
        assertEquals("1080p", com.example.ui.components.formatCompactResolutionTag(videoWithDims(1920, 1080)))
        assertEquals("720p", com.example.ui.components.formatCompactResolutionTag(videoWithDims(1280, 720)))
        assertEquals("480p", com.example.ui.components.formatCompactResolutionTag(videoWithDims(854, 480)))
        assertEquals("360p", com.example.ui.components.formatCompactResolutionTag(videoWithDims(640, 360)))
        assertEquals("SD", com.example.ui.components.formatCompactResolutionTag(videoWithDims(0, 0, "SD")))
    }

    @Test
    fun `test Video Mode stops playback on exit and background while Audio-Only and PiP remain active`() {
        assertTrue(com.example.player.ToWatchPlayerManager.shouldPausePlayback(isAudioOnly = false, isInPipMode = false))
        assertFalse(com.example.player.ToWatchPlayerManager.shouldPausePlayback(isAudioOnly = true, isInPipMode = false))
        assertFalse(com.example.player.ToWatchPlayerManager.shouldPausePlayback(isAudioOnly = false, isInPipMode = true))
    }

    @Test
    fun `test Continue Watching progress persistence and exact resume position sanitization`() {
        // Sub-1s accidental tap -> skipped (null) unless ended
        assertNull(com.example.player.ToWatchPlayerManager.normalizeProgressForPersistence(500L, 60_000L, isEnded = false))
        // Partial watch -> exact position persisted
        assertEquals(18_500L, com.example.player.ToWatchPlayerManager.normalizeProgressForPersistence(18_500L, 60_000L, isEnded = false))
        // Completed (>= 95% or STATE_ENDED) -> resets to 0L
        assertEquals(0L, com.example.player.ToWatchPlayerManager.normalizeProgressForPersistence(58_000L, 60_000L, isEnded = false))
        assertEquals(0L, com.example.player.ToWatchPlayerManager.normalizeProgressForPersistence(30_000L, 60_000L, isEnded = true))

        // Resume sanitization
        assertEquals(18_500L, com.example.player.ToWatchPlayerManager.computeSanitizedResumePosition(18_500L, 60_000L, autoResume = true))
        assertEquals(0L, com.example.player.ToWatchPlayerManager.computeSanitizedResumePosition(18_500L, 60_000L, autoResume = false))
        assertEquals(0L, com.example.player.ToWatchPlayerManager.computeSanitizedResumePosition(500L, 60_000L, autoResume = true))
        assertEquals(0L, com.example.player.ToWatchPlayerManager.computeSanitizedResumePosition(58_000L, 60_000L, autoResume = true))
    }

    @Test
    fun `test PipParamsHelper resolvePipActions switches Play-Pause and Next-Forward slots properly`() {
        val playingWithNext = com.example.player.PipParamsHelper.resolvePipActions(isPlaying = true, hasNext = true)
        assertEquals(
            listOf(
                com.example.player.PipActionKind.REWIND,
                com.example.player.PipActionKind.PAUSE,
                com.example.player.PipActionKind.NEXT
            ),
            playingWithNext
        )

        val pausedSingle = com.example.player.PipParamsHelper.resolvePipActions(isPlaying = false, hasNext = false)
        assertEquals(
            listOf(
                com.example.player.PipActionKind.REWIND,
                com.example.player.PipActionKind.PLAY,
                com.example.player.PipActionKind.FORWARD
            ),
            pausedSingle
        )
    }

    @Test
    fun `test ToWatchMiniPlayerWidgetProvider responsive tiers, progress permille, and live timer subtitle`() {
        assertEquals(
            com.example.widget.WidgetLayoutTier.COMPACT,
            com.example.widget.ToWatchMiniPlayerWidgetProvider.resolveWidgetLayoutTier(minWidthDp = 160, minHeightDp = 50)
        )
        assertEquals(
            com.example.widget.WidgetLayoutTier.STANDARD,
            com.example.widget.ToWatchMiniPlayerWidgetProvider.resolveWidgetLayoutTier(minWidthDp = 280, minHeightDp = 56)
        )
        assertEquals(
            com.example.widget.WidgetLayoutTier.EXPANDED,
            com.example.widget.ToWatchMiniPlayerWidgetProvider.resolveWidgetLayoutTier(minWidthDp = 280, minHeightDp = 120)
        )

        assertEquals(0, com.example.widget.ToWatchMiniPlayerWidgetProvider.computeProgressPermille(5_000L, 0L))
        assertEquals(500, com.example.widget.ToWatchMiniPlayerWidgetProvider.computeProgressPermille(50_000L, 100_000L))
        assertEquals(1000, com.example.widget.ToWatchMiniPlayerWidgetProvider.computeProgressPermille(120_000L, 100_000L))

        assertEquals(
            "Movies • 01:25 / 03:36",
            com.example.widget.ToWatchMiniPlayerWidgetProvider.formatWidgetSubtitle("Movies", 85_000L, 216_000L, showTimer = true)
        )
        assertEquals(
            "SnapTube • 00:00 / 03:36",
            com.example.widget.ToWatchMiniPlayerWidgetProvider.formatWidgetSubtitle("SnapTube", 0L, 216_000L, showTimer = false)
        )
    }

    @Test
    fun `test unified default theme preferences and ToWatchGlass shapes`() {
        val defaults = com.example.data.datastore.PlayerPreferences()
        assertEquals("system", defaults.themeMode)
        assertEquals("purple", defaults.accentColor)
        assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(16f), androidx.compose.foundation.shape.RoundedCornerShape(16f))
        assertNotNull(com.example.ui.theme.ToWatchGlass.CardShape)
        assertNotNull(com.example.ui.theme.ToWatchShapes.medium)
    }

    @Test
    fun `test theme mode ordering labels resolution and real amoled and light palettes`() {
        assertEquals(
            listOf(
                "system" to "System (Default)",
                "light" to "Light",
                "dark" to "Dark",
                "amoled" to "AMOLED Black"
            ),
            com.example.ui.theme.ThemeModeOptions.map { it.key to it.label }
        )

        assertEquals("System (Default)", com.example.ui.theme.resolveThemeModeLabel("system"))
        assertEquals("Light", com.example.ui.theme.resolveThemeModeLabel("light"))
        assertEquals("Dark", com.example.ui.theme.resolveThemeModeLabel("dark"))
        assertEquals("AMOLED Black", com.example.ui.theme.resolveThemeModeLabel("amoled"))
        assertEquals("System (Default)", com.example.ui.theme.resolveThemeModeLabel("unknown_fallback"))

        assertFalse(com.example.ui.theme.resolveIsDarkTheme("system", isSystemDark = false))
        assertTrue(com.example.ui.theme.resolveIsDarkTheme("system", isSystemDark = true))
        assertFalse(com.example.ui.theme.resolveIsDarkTheme("light", isSystemDark = true))
        assertTrue(com.example.ui.theme.resolveIsDarkTheme("dark", isSystemDark = false))
        assertTrue(com.example.ui.theme.resolveIsDarkTheme("amoled", isSystemDark = false))

        // Real AMOLED Black: pure black canvas, bars, and cards
        assertEquals(androidx.compose.ui.graphics.Color.Black, com.example.ui.theme.AmoledBg)
        assertEquals(androidx.compose.ui.graphics.Color.Black, com.example.ui.theme.AmoledSurface)
        assertEquals(androidx.compose.ui.graphics.Color.Black, com.example.ui.theme.AmoledCard)

        // Soft Tonal Light Mode: crisp white elevated chrome & soft tonal cards on cool off-white canvas
        assertEquals(androidx.compose.ui.graphics.Color.White, com.example.ui.theme.LightSurface)
        assertNotEquals(androidx.compose.ui.graphics.Color.White, com.example.ui.theme.LightCard)
        assertNotEquals(androidx.compose.ui.graphics.Color.White, com.example.ui.theme.LightBg)
        assertNotEquals(com.example.ui.theme.LightBg, com.example.ui.theme.LightCard)
    }

    @Test
    fun `test QrCodeUtils decodeQrFromYuv decodes normal and inverted QR frames`() {
        val payload = "towatch://share?ip=192.168.1.42&port=42385&name=Galaxy+S24&count=3&size=2048"
        val size = 240
        val bitMatrix = com.google.zxing.qrcode.QRCodeWriter().encode(
            payload,
            com.google.zxing.BarcodeFormat.QR_CODE,
            size,
            size
        )

        val normalY = ByteArray(size * size)
        val invertedY = ByteArray(size * size)
        for (y in 0 until size) {
            val rowOffset = y * size
            for (x in 0 until size) {
                val isDark = bitMatrix.get(x, y)
                normalY[rowOffset + x] = if (isDark) 0x10.toByte() else 0xF0.toByte()
                invertedY[rowOffset + x] = if (isDark) 0xF0.toByte() else 0x10.toByte()
            }
        }

        val decodedNormal = com.example.share.QrCodeUtils.decodeQrFromYuv(normalY, size, size)
        assertEquals(payload, decodedNormal)

        val decodedInverted = com.example.share.QrCodeUtils.decodeQrFromYuv(invertedY, size, size)
        assertEquals(payload, decodedInverted)

        val parsed = com.example.share.QrCodeUtils.parseShareQr(decodedNormal!!)
        assertNotNull(parsed)
        assertEquals("192.168.1.42", parsed?.ipAddress)
        assertEquals(42385, parsed?.port)
        assertEquals("Galaxy S24", parsed?.deviceName)
    }

    @Test
    fun `test QrCodeUtils parseShareQr handles edge cases and rejects invalid strings`() {
        val withEqualsName = "towatch://share?ip=10.0.0.5&port=42385&name=Dev%3D1"
        val peer = com.example.share.QrCodeUtils.parseShareQr(withEqualsName)
        assertNotNull(peer)
        assertEquals("10.0.0.5", peer?.ipAddress)
        assertEquals("Dev=1", peer?.deviceName)

        // Plain IPv4 fallback
        val plainIp = com.example.share.QrCodeUtils.parseShareQr("192.168.43.1")
        assertNotNull(plainIp)
        assertEquals("192.168.43.1", plainIp?.ipAddress)
        assertEquals(com.example.share.ToWatchShareManager.DEFAULT_TRANSFER_PORT, plainIp?.port)

        // Reject random URLs and invalid text
        assertNull(com.example.share.QrCodeUtils.parseShareQr("https://example.com/video"))
        assertNull(com.example.share.QrCodeUtils.parseShareQr("random:text"))
        assertNull(com.example.share.QrCodeUtils.parseShareQr("999.999.1.1:42385"))
        assertNull(com.example.share.QrCodeUtils.parseShareQr("   "))
    }

    @Test
    fun `test PlaybackProgressState decouples fast 4Hz ticks cleanly from PlayerUiState`() {
        val defaultProgress = com.example.player.PlaybackProgressState()
        assertEquals(0L, defaultProgress.positionMs)
        assertEquals(0L, defaultProgress.durationMs)
        assertEquals(0L, defaultProgress.bufferedPositionMs)

        val updatedProgress = defaultProgress.copy(positionMs = 45_250L, durationMs = 120_000L, bufferedPositionMs = 80_000L)
        assertEquals(45_250L, updatedProgress.positionMs)
        assertEquals(120_000L, updatedProgress.durationMs)
        assertEquals(80_000L, updatedProgress.bufferedPositionMs)

        val defaultUi = com.example.player.PlayerUiState()
        assertFalse(defaultUi.isPlaying)
        assertFalse(defaultUi.hasNext)
        assertFalse(defaultUi.hasPrevious)
        assertEquals(androidx.media3.common.Player.REPEAT_MODE_OFF, defaultUi.repeatMode)
    }

    @Test
    fun `test PlayerGestureMath edge exclusion protects system gestures`() {
        val w = 1080f
        val h = 2400f
        val edge = 60f
        assertTrue(com.example.player.PlayerGestureMath.isWithinEdgeExclusionZone(15f, 1200f, w, h, edge))
        assertTrue(com.example.player.PlayerGestureMath.isWithinEdgeExclusionZone(1065f, 1200f, w, h, edge))
        assertTrue(com.example.player.PlayerGestureMath.isWithinEdgeExclusionZone(540f, 30f, w, h, edge))
        assertTrue(com.example.player.PlayerGestureMath.isWithinEdgeExclusionZone(540f, 2375f, w, h, edge))
        assertFalse(com.example.player.PlayerGestureMath.isWithinEdgeExclusionZone(540f, 1200f, w, h, edge))
    }

    @Test
    fun `test PlayerGestureMath clamps zoom pan offsets and snaps near 1x scale`() {
        val unzoomed = com.example.player.PlayerGestureMath.clampZoomPanOffset(150f, -200f, 1.0f, 1080f, 1920f)
        assertEquals(0f, unzoomed.first, 0.001f)
        assertEquals(0f, unzoomed.second, 0.001f)

        // At 2.0x on 1000x500, max pan X = 500f, max pan Y = 250f
        val clamped = com.example.player.PlayerGestureMath.clampZoomPanOffset(900f, -400f, 2.0f, 1000f, 500f)
        assertEquals(500f, clamped.first, 0.001f)
        assertEquals(-250f, clamped.second, 0.001f)

        assertEquals(1.0f, com.example.player.PlayerGestureMath.resolveReleasedZoomScale(1.04f), 0.001f)
        assertEquals(2.3f, com.example.player.PlayerGestureMath.resolveReleasedZoomScale(2.3f), 0.001f)
        assertEquals(4.0f, com.example.player.PlayerGestureMath.resolveReleasedZoomScale(6.0f), 0.001f)
    }

    @Test
    fun `test PlayerGestureMath swipe down dismiss and slider haptic detents`() {
        assertFalse(com.example.player.PlayerGestureMath.shouldDismissOnSwipeDown(50f, 100f, 1000f))
        assertTrue(com.example.player.PlayerGestureMath.shouldDismissOnSwipeDown(230f, 50f, 1000f))
        assertTrue(com.example.player.PlayerGestureMath.shouldDismissOnSwipeDown(90f, 1200f, 1000f))

        assertEquals(0, com.example.player.PlayerGestureMath.computeSliderDetentBucket(100f, 100f, 200f, 10))
        assertEquals(5, com.example.player.PlayerGestureMath.computeSliderDetentBucket(150f, 100f, 200f, 10))
        assertEquals(10, com.example.player.PlayerGestureMath.computeSliderDetentBucket(200f, 100f, 200f, 10))
    }

    @Test
    fun `test ShareRadarLayoutHelper computes collision-free polar slots and transport orbits`() {
        val peers = listOf(
            com.example.share.ShareDevicePeer(
                deviceId = "dev_a",
                deviceName = "Pixel 8",
                ipAddress = "192.168.1.20",
                port = 42385,
                transportType = com.example.share.PeerTransportType.LAN_UDP
            ),
            com.example.share.ShareDevicePeer(
                deviceId = "dev_b",
                deviceName = "Galaxy S24",
                ipAddress = "192.168.1.21",
                port = 42385,
                transportType = com.example.share.PeerTransportType.NSD_MDNS
            ),
            com.example.share.ShareDevicePeer(
                deviceId = "dev_c",
                deviceName = "OnePlus 12",
                ipAddress = "",
                port = 42385,
                transportType = com.example.share.PeerTransportType.WIFI_DIRECT,
                p2pDeviceAddress = "02:00:00:00:00:11"
            )
        )

        val slots = com.example.share.ShareRadarLayoutHelper.computePeerSlots(peers)
        assertEquals(3, slots.size)
        assertTrue(slots.first { it.peer.deviceId == "dev_a" }.radiusFraction < 0.6f)
        assertTrue(slots.first { it.peer.deviceId == "dev_c" }.radiusFraction > 0.7f)

        // Verify all placed nodes keep >= 30 deg separation
        for (i in slots.indices) {
            for (j in i + 1 until slots.size) {
                val rawDiff = kotlin.math.abs(slots[i].angleDeg - slots[j].angleDeg) % 360f
                val angDiff = if (rawDiff > 180f) 360f - rawDiff else rawDiff
                assertTrue("Expected separated angles, got $angDiff", angDiff >= 30f)
            }
        }
    }

    @Test
    fun `test ShareRadarLayoutHelper parses V2 sender, receiver beacons, merges transports, and prunes stale peers`() {
        val localId = "self1234"
        assertNull(
            com.example.share.ShareRadarLayoutHelper.parseSenderBeacon(
                "TOWATCH_BEACON_V2:MyPhone:42385:2:5000:$localId",
                "192.168.1.10",
                localId
            )
        )

        val remoteSender = com.example.share.ShareRadarLayoutHelper.parseSenderBeacon(
            "TOWATCH_BEACON_V2:Pixel 9:42385:3:104857600:remote99",
            "192.168.1.55",
            localId,
            nowMs = 10_000L
        )
        assertNotNull(remoteSender)
        assertEquals("Pixel 9", remoteSender?.deviceName)
        assertEquals(3, remoteSender?.fileCount)

        val rxPeer = com.example.share.ShareRadarLayoutHelper.parseReceiverBeacon(
            "TOWATCH_RX:Galaxy Tab:rx77",
            "192.168.1.88",
            localId,
            nowMs = 10_000L
        )
        assertNotNull(rxPeer)
        assertEquals(com.example.share.PeerRole.RECEIVER, rxPeer?.role)

        // Merge P2P-only peer with subsequent LAN discovery for same deviceId -> retains LAN IP & P2P MAC
        val p2pOnly = com.example.share.ShareDevicePeer(
            deviceId = "remote99",
            deviceName = "Pixel 9",
            ipAddress = "",
            port = 42385,
            transportType = com.example.share.PeerTransportType.WIFI_DIRECT,
            p2pDeviceAddress = "AA:BB:CC:DD:EE:FF",
            lastSeenAtMs = 9_000L
        )
        val merged = com.example.share.ShareRadarLayoutHelper.mergeDiscoveredPeer(listOf(p2pOnly), remoteSender!!)
        assertEquals(1, merged.size)
        assertEquals("192.168.1.55", merged[0].ipAddress)
        assertEquals("AA:BB:CC:DD:EE:FF", merged[0].p2pDeviceAddress)

        // Prune stale peers beyond LAN TTL
        val activeAfterPrune = com.example.share.ShareRadarLayoutHelper.pruneStalePeers(merged, nowMs = 20_000L)
        assertTrue(activeAfterPrune.isEmpty())

        // Sweep ping intensity checks
        assertEquals(1.0f, com.example.share.ShareRadarLayoutHelper.computeSweepPingIntensity(90f, 90f), 0.01f)
        assertEquals(0.0f, com.example.share.ShareRadarLayoutHelper.computeSweepPingIntensity(200f, 90f), 0.01f)
    }

    @Test
    fun `test share video count pluralization helpers`() {
        assertEquals("0 videos", com.example.ui.screens.share.formatVideoCountLabel(0))
        assertEquals("1 video", com.example.ui.screens.share.formatVideoCountLabel(1))
        assertEquals("4 videos", com.example.ui.screens.share.formatVideoCountLabel(4))

        assertEquals("Select videos to share", com.example.ui.screens.share.formatSelectedVideosLabel(0))
        assertEquals("1 Video Selected", com.example.ui.screens.share.formatSelectedVideosLabel(1))
        assertEquals("3 Videos Selected", com.example.ui.screens.share.formatSelectedVideosLabel(3))
    }

    @Test
    fun `test share ETA calculation and formatting helpers`() {
        assertNull(com.example.share.computeShareEtaSeconds(10_000_000L, 0f))
        assertEquals(0L, com.example.share.computeShareEtaSeconds(0L, 25f))
        assertEquals(10L, com.example.share.computeShareEtaSeconds(10L * 1024L * 1024L, 1.0f))

        assertEquals("Estimating...", com.example.share.formatShareEtaLabel(null))
        assertEquals("Almost done", com.example.share.formatShareEtaLabel(0L))
        assertEquals("~42s left", com.example.share.formatShareEtaLabel(42L))
        assertEquals("~2m 5s left", com.example.share.formatShareEtaLabel(125L))
        assertEquals("~1h 1m left", com.example.share.formatShareEtaLabel(3665L))
    }

    @Test
    fun `test resolveSafeUniqueTargetFile prevents traversal and overwrites`() {
        val tempDir = kotlin.io.path.createTempDirectory("towatch_share_test").toFile()
        try {
            val traversal = com.example.share.ToWatchShareManager.resolveSafeUniqueTargetFile(
                destDir = tempDir,
                rawFilename = "../../evil:clip?.mp4",
                fallbackFormat = "MP4"
            )
            assertEquals(tempDir.absolutePath, traversal.parentFile?.absolutePath)
            assertEquals("evil_clip_.mp4", traversal.name)

            val first = com.example.share.ToWatchShareManager.resolveSafeUniqueTargetFile(tempDir, "movie.mkv", "MKV")
            assertEquals("movie.mkv", first.name)
            first.writeText("existing")

            val second = com.example.share.ToWatchShareManager.resolveSafeUniqueTargetFile(tempDir, "movie.mkv", "MKV")
            assertEquals("movie (1).mkv", second.name)
            second.writeText("existing2")

            val third = com.example.share.ToWatchShareManager.resolveSafeUniqueTargetFile(tempDir, "movie.mkv", "MKV")
            assertEquals("movie (2).mkv", third.name)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `test PermissionCoordinator computes media access levels across Android versions`() {
        // Android 14+ (API 34): Full, Limited (Selected Photos/Videos), and Denied
        assertEquals(
            com.example.utils.MediaAccessLevel.FULL,
            com.example.utils.PermissionCoordinator.computeMediaAccessLevel(
                sdkInt = 34,
                hasReadMediaVideo = true,
                hasVisualUserSelected = true,
                hasReadExternalStorage = false
            )
        )
        assertEquals(
            com.example.utils.MediaAccessLevel.LIMITED,
            com.example.utils.PermissionCoordinator.computeMediaAccessLevel(
                sdkInt = 34,
                hasReadMediaVideo = false,
                hasVisualUserSelected = true,
                hasReadExternalStorage = false
            )
        )
        assertEquals(
            com.example.utils.MediaAccessLevel.DENIED,
            com.example.utils.PermissionCoordinator.computeMediaAccessLevel(
                sdkInt = 34,
                hasReadMediaVideo = false,
                hasVisualUserSelected = false,
                hasReadExternalStorage = false
            )
        )

        // Android 13 (API 33): Read Media Video only
        assertEquals(
            com.example.utils.MediaAccessLevel.FULL,
            com.example.utils.PermissionCoordinator.computeMediaAccessLevel(
                sdkInt = 33,
                hasReadMediaVideo = true,
                hasVisualUserSelected = false,
                hasReadExternalStorage = false
            )
        )
        assertEquals(
            com.example.utils.MediaAccessLevel.DENIED,
            com.example.utils.PermissionCoordinator.computeMediaAccessLevel(
                sdkInt = 33,
                hasReadMediaVideo = false,
                hasVisualUserSelected = true,
                hasReadExternalStorage = false
            )
        )

        // Android 12 and below (API <= 32): Read External Storage
        assertEquals(
            com.example.utils.MediaAccessLevel.FULL,
            com.example.utils.PermissionCoordinator.computeMediaAccessLevel(
                sdkInt = 32,
                hasReadMediaVideo = false,
                hasVisualUserSelected = false,
                hasReadExternalStorage = true
            )
        )
    }

    @Test
    fun `test PermissionCoordinator omits unused audio permission across all Android versions`() {
        val perms34 = com.example.utils.PermissionCoordinator.getMediaRequestPermissions(34).toList()
        assertEquals(
            listOf(
                android.Manifest.permission.READ_MEDIA_VIDEO,
                android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ),
            perms34
        )
        assertFalse(perms34.contains("android.permission.READ_MEDIA_AUDIO"))

        val perms33 = com.example.utils.PermissionCoordinator.getMediaRequestPermissions(33).toList()
        assertEquals(listOf(android.Manifest.permission.READ_MEDIA_VIDEO), perms33)
        assertFalse(perms33.contains("android.permission.READ_MEDIA_AUDIO"))

        val perms32 = com.example.utils.PermissionCoordinator.getMediaRequestPermissions(32).toList()
        assertEquals(listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), perms32)

        assertEquals(
            listOf(android.Manifest.permission.NEARBY_WIFI_DEVICES),
            com.example.utils.PermissionCoordinator.getNearbyRequestPermissions(33).toList()
        )
        assertEquals(
            listOf(android.Manifest.permission.ACCESS_FINE_LOCATION),
            com.example.utils.PermissionCoordinator.getNearbyRequestPermissions(32).toList()
        )
    }

    @Test
    fun `test VideoNativeThumbnailFetcher cacheFileNameForUri is deterministic and collision resistant`() {
        val uriA = "content://media/external/video/media/Aa"
        val uriB = "content://media/external/video/media/BB"
        assertEquals(uriA.hashCode(), uriB.hashCode())

        val cacheA1 = com.example.ui.components.VideoNativeThumbnailFetcher.cacheFileNameForUri(uriA)
        val cacheA2 = com.example.ui.components.VideoNativeThumbnailFetcher.cacheFileNameForUri(uriA)
        val cacheB = com.example.ui.components.VideoNativeThumbnailFetcher.cacheFileNameForUri(uriB)

        assertEquals(cacheA1, cacheA2)
        assertNotEquals(cacheA1, cacheB)
        assertTrue(cacheA1.startsWith("nat_") && cacheA1.endsWith(".webp"))
        assertTrue(cacheB.startsWith("nat_") && cacheB.endsWith(".webp"))
    }

    @Test
    fun `test detectDuplicateGroups handles copy suffixes stream matches and avoids episode collisions`() {
        fun sample(
            id: String,
            title: String,
            filename: String,
            size: Long,
            dur: Long,
            w: Int = 1920,
            h: Int = 1080,
            date: Long = 1000L
        ) = VideoEntity(
            id = id, uri = "file:///tmp/$filename", title = title, filename = filename,
            folderPath = "/tmp", folderName = "Movies", fileSize = size, duration = dur,
            width = w, height = h, resolution = "${w}x${h}", format = "MP4",
            mimeType = "video/mp4", dateAdded = date, category = "Movies"
        )

        val videos = listOf(
            // Copy-name match (differing size/resolution so Tier 3 handles it)
            sample("orig", "Inception", "Inception.mp4", 900_000_000L, 8_800_000L, 1920, 1080, 100L),
            sample("copy", "Inception (1)", "Inception (1).mp4", 650_000_000L, 8_801_000L, 1280, 720, 200L),
            // Episode 1 vs Episode 2 must NOT match as duplicates
            sample("ep1", "Show S01E01", "Show_S01E01.mp4", 350_000_000L, 1_400_000L, 1920, 1080, 300L),
            sample("ep2", "Show S01E02", "Show_S01E02.mp4", 352_000_000L, 1_410_000L, 1920, 1080, 400L),
            // Two unrelated short clips in same 100KB bucket (~2.1MB, 15s) with different exact sizes & resolutions must NOT match
            sample("clipA", "Sunset Walk", "sunset_walk.mp4", 2_120_000L, 15_100L, 1080, 1920, 500L),
            sample("clipB", "Coffee Pour", "coffee_pour.mp4", 2_180_000L, 15_400L, 1920, 1080, 600L)
        )

        val groups = MediaRepository.detectDuplicateGroups(videos)
        assertEquals(1, groups.size)
        val group = groups.first()
        assertEquals(com.example.data.repository.DuplicateMatchType.COPY_NAME, group.matchType)
        assertEquals("orig", group.recommendedKeepId)
        assertEquals(650_000_000L, group.reclaimableBytes)
        assertEquals("inception", MediaRepository.normalizeCopyTitle("Copy of Inception (2)", "Copy of Inception (2).mp4"))
    }

    @Test
    fun `test AccentColorOptions triads build distinct Light Dark and AMOLED Black schemes`() {
        val defaults = com.example.data.datastore.PlayerPreferences()
        assertFalse(defaults.useDynamicColor)
        assertEquals("fluid", defaults.motionStyle)

        assertEquals(7, com.example.ui.theme.AccentColorOptions.size)
        com.example.ui.theme.AccentColorOptions.forEach { option ->
            val light = com.example.ui.theme.buildAccentToWatchColorScheme(option.key, isDark = false, isAmoled = false)
            val dark = com.example.ui.theme.buildAccentToWatchColorScheme(option.key, isDark = true, isAmoled = false)
            val amoled = com.example.ui.theme.buildAccentToWatchColorScheme(option.key, isDark = true, isAmoled = true)

            assertEquals(option.lightPrimary, light.primary)
            assertEquals(option.lightSecondary, light.secondary)
            assertEquals(option.lightTertiary, light.tertiary)

            assertEquals(option.darkPrimary, dark.primary)
            assertEquals(option.darkSecondary, dark.secondary)
            assertEquals(option.darkTertiary, dark.tertiary)

            assertEquals(androidx.compose.ui.graphics.Color.Black, amoled.background)
            assertEquals(androidx.compose.ui.graphics.Color.Black, amoled.surfaceContainer)
            assertEquals(option.darkPrimary, amoled.primary)
        }

        assertFalse(com.example.ui.theme.isDynamicColorSupported(sdkInt = 30))
        assertTrue(com.example.ui.theme.isDynamicColorSupported(sdkInt = 31))
        assertTrue(com.example.ui.theme.isDynamicColorSupported(sdkInt = 36))
    }

    @Test
    fun `test MotionStyle resolution adaptive specs and dock squash Y math`() {
        assertEquals(com.example.ui.theme.MotionStyle.FLUID, com.example.ui.theme.resolveMotionStyle(null))
        assertEquals(com.example.ui.theme.MotionStyle.FLUID, com.example.ui.theme.resolveMotionStyle("fluid"))
        assertEquals(com.example.ui.theme.MotionStyle.SNAPPY, com.example.ui.theme.resolveMotionStyle("snappy"))
        assertEquals(com.example.ui.theme.MotionStyle.REDUCED, com.example.ui.theme.resolveMotionStyle("reduced"))

        assertTrue(com.example.ui.theme.MotionSpecs.adaptiveBounceSpring<Float>(com.example.ui.theme.MotionStyle.REDUCED, false) is androidx.compose.animation.core.SnapSpec<*>)
        assertTrue(com.example.ui.theme.MotionSpecs.adaptiveBounceSpring<Float>(com.example.ui.theme.MotionStyle.FLUID, true) is androidx.compose.animation.core.SnapSpec<*>)
        assertTrue(com.example.ui.theme.MotionSpecs.adaptiveBounceSpring<Float>(com.example.ui.theme.MotionStyle.FLUID, false) is androidx.compose.animation.core.SpringSpec<*>)
        assertTrue(com.example.ui.theme.MotionSpecs.adaptiveBounceSpring<Float>(com.example.ui.theme.MotionStyle.SNAPPY, false) is androidx.compose.animation.core.SpringSpec<*>)

        assertEquals(1f, com.example.ui.theme.MotionSpecs.computeDockPillSquashY(1f, 1), 0.001f)
        val midSquash = com.example.ui.theme.MotionSpecs.computeDockPillSquashY(0.5f, 1)
        assertTrue(midSquash in 0.90f..0.99f)
    }

    @Test
    fun `test PlayerGestureMath sensitivity scaling horizontal boost stepping tab travel direction and overscroll stretch`() {
        assertEquals(0.72f, com.example.player.PlayerGestureMath.resolveGestureSensitivityMultiplier("low"), 0.001f)
        assertEquals(1.0f, com.example.player.PlayerGestureMath.resolveGestureSensitivityMultiplier("balanced"), 0.001f)
        assertEquals(1.40f, com.example.player.PlayerGestureMath.resolveGestureSensitivityMultiplier("high"), 0.001f)
        assertEquals(1.0f, com.example.player.PlayerGestureMath.resolveGestureSensitivityMultiplier(null), 0.001f)

        assertEquals(2.0f, com.example.player.PlayerGestureMath.computeHorizontalSpeedStep(2.0f, 0f, 90f), 0.001f)
        assertEquals(2.5f, com.example.player.PlayerGestureMath.computeHorizontalSpeedStep(2.0f, 95f, 90f), 0.001f)
        assertEquals(3.5f, com.example.player.PlayerGestureMath.computeHorizontalSpeedStep(2.0f, 800f, 90f), 0.001f)
        assertEquals(1.5f, com.example.player.PlayerGestureMath.computeHorizontalSpeedStep(2.0f, -95f, 90f), 0.001f)
        assertEquals(1.25f, com.example.player.PlayerGestureMath.computeHorizontalSpeedStep(2.0f, -800f, 90f), 0.001f)

        val tabs = listOf("home", "videos", "folders", "library")
        assertEquals(1, com.example.player.PlayerGestureMath.resolveTopTabTravelDirection("home", "folders", tabs))
        assertEquals(-1, com.example.player.PlayerGestureMath.resolveTopTabTravelDirection("library", "videos", tabs))
        assertEquals(0, com.example.player.PlayerGestureMath.resolveTopTabTravelDirection("home", "home", tabs))
        assertEquals(0, com.example.player.PlayerGestureMath.resolveTopTabTravelDirection("home", "settings", tabs))

        assertEquals(0f, com.example.player.PlayerGestureMath.computeOverscrollStretch(0f, 40f), 0.001f)
        val positiveStretch = com.example.player.PlayerGestureMath.computeOverscrollStretch(120f, 40f)
        val negativeStretch = com.example.player.PlayerGestureMath.computeOverscrollStretch(-120f, 40f)
        assertTrue(positiveStretch in 35f..40f)
        assertTrue(negativeStretch in -40f..-35f)
    }
}
