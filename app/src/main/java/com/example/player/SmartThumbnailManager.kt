package com.example.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * High-performance Smart Thumbnail Manager.
 * Features:
 * - Persistent single-session MediaMetadataRetriever for instant scrubbing without container re-parsing.
 * - Adaptive duration-aware seek bucket quantization with nearest-cached neighbor fallback (zero flicker).
 * - Non-blocking background WebP/JPEG disk caching & automatic look-ahead neighbor pre-warming.
 * - Bulk-pixel edge/contrast & luminance balance frame scoring with early exit and aspect-ratio preservation.
 */
class SmartThumbnailManager(private val context: Context) {

    companion object {
        @Volatile
        private var instance: SmartThumbnailManager? = null

        private const val EARLY_EXIT_QUALITY_SCORE = 42f
        private const val PRUNE_CHECK_INTERVAL = 30

        fun getInstance(context: Context): SmartThumbnailManager {
            val appCtx = context.applicationContext
            val existing = instance
            if (existing != null && existing.context === appCtx) {
                return existing
            }
            return synchronized(this) {
                val cur = instance
                if (cur != null && cur.context === appCtx) {
                    cur
                } else {
                    SmartThumbnailManager(appCtx).also { instance = it }
                }
            }
        }

        /**
         * Adaptive seek bucket granularity based on total video duration.
         * Keeps short clips ultra-responsive (0.5s) while optimizing memory/cache density on long movies (2s–5s).
         */
        fun computeBucketIntervalMs(durationMs: Long): Long {
            return when {
                durationMs <= 0L -> 1000L
                durationMs <= 30_000L -> 500L
                durationMs <= 600_000L -> 1000L
                durationMs <= 2_700_000L -> 2000L
                else -> 5000L
            }
        }

        /**
         * Quantizes a raw seek timestamp into its duration-adaptive bucket.
         */
        fun quantizeSeekTimestampMs(positionMs: Long, durationMs: Long): Long {
            val interval = computeBucketIntervalMs(durationMs)
            return (positionMs.coerceAtLeast(0L) / interval) * interval
        }

        /**
         * Computes aspect-ratio-preserving target dimensions inside maxWidth x maxHeight.
         * Prevents vertical shorts (9:16) or ultrawide films (21:9) from looking stretched.
         */
        fun computeAspectPreservingSize(
            srcWidth: Int,
            srcHeight: Int,
            maxWidth: Int,
            maxHeight: Int
        ): Pair<Int, Int> {
            val safeMaxW = maxWidth.coerceAtLeast(16)
            val safeMaxH = maxHeight.coerceAtLeast(16)
            if (srcWidth <= 0 || srcHeight <= 0) {
                return safeMaxW to safeMaxH
            }
            val scale = min(safeMaxW.toFloat() / srcWidth.toFloat(), safeMaxH.toFloat() / srcHeight.toFloat())
            val outW = (srcWidth * scale).roundToInt().coerceIn(16, safeMaxW)
            val outH = (srcHeight * scale).roundToInt().coerceIn(16, safeMaxH)
            return outW to outH
        }

        /**
         * Evaluates frame visual richness from a cols x rows luminance grid:
         * - Rejects dark intro fades (< 14) and blown-out white frames (> 246).
         * - Rejects solid/flat frames (stdDev < 5).
         * - Combines RMS luminance contrast (stdDev) with spatial edge gradient (sharpness) and brightness balance.
         */
        fun evaluateFrameQuality(
            luminances: FloatArray,
            count: Int,
            cols: Int,
            rows: Int
        ): Float {
            if (count <= 0 || cols <= 0 || rows <= 0) return 0f

            var sumLum = 0.0
            for (i in 0 until count) {
                sumLum += luminances[i]
            }
            val meanLum = (sumLum / count).toFloat()

            // Reject pitch black or blown-out blank screens
            if (meanLum < 14f || meanLum > 246f) {
                return 0f
            }

            var sumSquares = 0.0
            for (i in 0 until count) {
                val diff = luminances[i] - meanLum
                sumSquares += diff * diff
            }
            val stdDev = sqrt(sumSquares / count).toFloat()
            if (stdDev < 5f) {
                return 0f
            }

            // Spatial sharpness / edge gradient across adjacent grid cells
            var edgeSum = 0.0
            var edgeCount = 0
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val idx = r * cols + c
                    if (idx >= count) break
                    val cur = luminances[idx]
                    if (c + 1 < cols && idx + 1 < count) {
                        edgeSum += abs(cur - luminances[idx + 1])
                        edgeCount++
                    }
                    if (r + 1 < rows && idx + cols < count) {
                        edgeSum += abs(cur - luminances[idx + cols])
                        edgeCount++
                    }
                }
            }
            val avgEdgeDiff = if (edgeCount > 0) (edgeSum / edgeCount).toFloat() else 0f

            val balanceFactor = 1.0f - (abs(meanLum - 128f) / 128f) * 0.45f
            return (stdDev * 0.70f + avgEdgeDiff * 0.45f) * balanceFactor
        }
    }

    private val cacheDir: File by lazy {
        File(context.cacheDir, "smart_thumbnails").apply { mkdirs() }
    }

    private val backgroundScope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.IO +
            CoroutineExceptionHandler { _, _ -> }
    )
    private val scrubMutex = Mutex()
    private val writeInFlight = ConcurrentHashMap.newKeySet<String>()
    private val diskWriteCounter = AtomicInteger(0)

    @Volatile
    private var activeScrubUri: String? = null
    private var activeScrubRetriever: MediaMetadataRetriever? = null

    @Volatile
    private var activePrefetchJob: Job? = null

    // Memory cache: Max 32MB or 1/6th of available runtime memory for ultra-fast seek hits
    private val memoryCache: LruCache<String, Bitmap> = run {
        val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
        val cacheSizeKb = (maxMemoryKb / 6).coerceIn(6144, 32768)
        object : LruCache<String, Bitmap>(cacheSizeKb) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int {
                return (bitmap.byteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    private fun buildScrubKey(uriString: String, bucketMs: Long, widthPx: Int, heightPx: Int): String {
        return "scrub_${uriString.hashCode()}_${bucketMs}_${widthPx}x${heightPx}"
    }

    /**
     * Synchronous non-blocking cache lookup for zero-flicker UI updates while dragging.
     * Checks the exact quantized bucket first, then nearest neighboring buckets (+/- 1..2 intervals).
     */
    fun getCachedScrubbingThumbnail(
        uriString: String,
        positionMs: Long,
        durationMs: Long = 0L,
        widthPx: Int = 280,
        heightPx: Int = 158
    ): Bitmap? {
        if (uriString.isBlank()) return null
        val stepMs = computeBucketIntervalMs(durationMs)
        val exactBucket = quantizeSeekTimestampMs(positionMs, durationMs)

        memoryCache.get(buildScrubKey(uriString, exactBucket, widthPx, heightPx))?.let { return it }

        // Nearest cached neighbor fallback to prevent preview flicker between frames
        val offsets = longArrayOf(-stepMs, stepMs, -stepMs * 2L, stepMs * 2L)
        for (offset in offsets) {
            val neighbor = (exactBucket + offset).coerceAtLeast(0L)
            memoryCache.get(buildScrubKey(uriString, neighbor, widthPx, heightPx))?.let { return it }
        }
        return null
    }

    /**
     * Returns the quantized previous, active, and next frame timestamps for a 3-frame filmstrip preview.
     */
    fun computeFilmstripBucketsMs(positionMs: Long, durationMs: Long): Triple<Long, Long, Long> {
        val stepMs = computeBucketIntervalMs(durationMs)
        val center = quantizeSeekTimestampMs(positionMs, durationMs)
        val maxBound = if (durationMs > 0L) durationMs else center + stepMs
        val prev = (center - stepMs).coerceAtLeast(0L)
        val next = (center + stepMs).coerceAtMost(maxBound)
        return Triple(prev, center, next)
    }

    /**
     * Synchronous RAM lookup for previous, active, and next scrub preview frames.
     */
    fun getCachedScrubbingFilmstrip(
        uriString: String,
        positionMs: Long,
        durationMs: Long = 0L,
        widthPx: Int = 280,
        heightPx: Int = 158
    ): Triple<Bitmap?, Bitmap?, Bitmap?> {
        if (uriString.isBlank()) return Triple(null, null, null)
        val (prevMs, centerMs, nextMs) = computeFilmstripBucketsMs(positionMs, durationMs)
        val prev = if (prevMs < centerMs) {
            memoryCache.get(buildScrubKey(uriString, prevMs, widthPx, heightPx))
        } else null
        val center = getCachedScrubbingThumbnail(uriString, centerMs, durationMs, widthPx, heightPx)
        val next = if (nextMs > centerMs) {
            memoryCache.get(buildScrubKey(uriString, nextMs, widthPx, heightPx))
        } else null
        return Triple(prev, center, next)
    }

    /**
     * Pre-warms a dedicated MediaMetadataRetriever session for the currently playing video
     * so subsequent seek previews skip container initialization overhead.
     */
    fun prepareScrubbingSession(uriString: String) {
        if (uriString.isBlank()) return
        backgroundScope.launch {
            scrubMutex.withLock {
                ensureRetrieverLocked(uriString)
            }
        }
    }

    /**
     * Releases the active scrubbing retriever session when leaving the player or switching videos.
     */
    fun releaseScrubbingSession(uriString: String? = null) {
        activePrefetchJob?.cancel()
        backgroundScope.launch {
            scrubMutex.withLock {
                if (uriString == null || uriString == activeScrubUri) {
                    closeRetrieverLocked()
                }
            }
        }
    }

    private fun ensureRetrieverLocked(uriString: String): MediaMetadataRetriever? {
        if (activeScrubUri == uriString && activeScrubRetriever != null) {
            return activeScrubRetriever
        }
        closeRetrieverLocked()
        return try {
            val retriever = MediaMetadataRetriever()
            configureDataSource(retriever, uriString)
            activeScrubUri = uriString
            activeScrubRetriever = retriever
            retriever
        } catch (_: Exception) {
            null
        }
    }

    private fun closeRetrieverLocked() {
        try {
            activeScrubRetriever?.release()
        } catch (_: Exception) {
        } finally {
            activeScrubRetriever = null
            activeScrubUri = null
        }
    }

    private fun configureDataSource(retriever: MediaMetadataRetriever, uriString: String) {
        if (uriString.startsWith("content://") || uriString.startsWith("file://")) {
            retriever.setDataSource(context, Uri.parse(uriString))
        } else {
            retriever.setDataSource(uriString, HashMap())
        }
    }

    /**
     * Extracts or retrieves a thumbnail for video scrubbing preview.
     * Uses persistent MediaMetadataRetriever session, aspect-preserving scaling,
     * non-blocking disk caching, and look-ahead neighbor pre-warming.
     */
    suspend fun getScrubbingThumbnail(
        uriString: String,
        positionMs: Long,
        durationMs: Long = 0L,
        widthPx: Int = 280,
        heightPx: Int = 158
    ): Bitmap? {
        if (uriString.isBlank()) return null

        val stepMs = computeBucketIntervalMs(durationMs)
        val bucketMs = quantizeSeekTimestampMs(positionMs, durationMs)
        val cacheKey = buildScrubKey(uriString, bucketMs, widthPx, heightPx)

        // 1. Instant RAM hit
        memoryCache.get(cacheKey)?.let { cached ->
            scheduleNeighborPrefetch(uriString, bucketMs, stepMs, durationMs, widthPx, heightPx)
            return cached
        }

        // Cancel low-priority prefetch so current scrub target decodes first
        activePrefetchJob?.cancel()

        return withContext(Dispatchers.IO) {
            // 2. Persistent WebP/JPEG disk cache hit
            val diskFile = File(cacheDir, "$cacheKey.webp")
            if (diskFile.exists() && diskFile.length() > 0L) {
                try {
                    val decoded = BitmapFactory.decodeFile(diskFile.absolutePath)
                    if (decoded != null) {
                        memoryCache.put(cacheKey, decoded)
                        scheduleNeighborPrefetch(uriString, bucketMs, stepMs, durationMs, widthPx, heightPx)
                        return@withContext decoded
                    }
                } catch (_: Exception) {
                    diskFile.delete()
                }
            }

            // 3. Extract via persistent warm MediaMetadataRetriever
            val extracted = scrubMutex.withLock {
                // Re-check RAM in case a concurrent job just decoded this bucket
                memoryCache.get(cacheKey)?.let { return@withLock it }
                extractScaledFrameLocked(uriString, bucketMs, widthPx, heightPx)?.also { bmp ->
                    memoryCache.put(cacheKey, bmp)
                }
            }

            if (extracted != null) {
                persistScrubBitmapAsync(cacheKey, diskFile, extracted)
                scheduleNeighborPrefetch(uriString, bucketMs, stepMs, durationMs, widthPx, heightPx)
            }

            extracted
        }
    }

    private fun extractScaledFrameLocked(
        uriString: String,
        bucketMs: Long,
        maxWidth: Int,
        maxHeight: Int
    ): Bitmap? {
        val timeUs = bucketMs * 1000L
        for (attempt in 0..1) {
            val retriever = ensureRetrieverLocked(uriString) ?: return null
            try {
                var frame: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    try {
                        retriever.getScaledFrameAtTime(
                            timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            maxWidth,
                            maxHeight
                        )
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    null
                }

                if (frame == null) {
                    frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                if (frame == null) {
                    frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                }

                if (frame != null) {
                    val (targetW, targetH) = computeAspectPreservingSize(
                        frame.width,
                        frame.height,
                        maxWidth,
                        maxHeight
                    )
                    return if (frame.width != targetW || frame.height != targetH) {
                        val scaled = Bitmap.createScaledBitmap(frame, targetW, targetH, true)
                        if (scaled != frame) frame.recycle()
                        scaled
                    } else {
                        frame
                    }
                }
                return null
            } catch (_: Exception) {
                // Reset potentially corrupted retriever once and retry
                closeRetrieverLocked()
                if (attempt == 1) return null
            }
        }
        return null
    }

    private fun persistScrubBitmapAsync(cacheKey: String, diskFile: File, bitmap: Bitmap) {
        if (diskFile.exists() && diskFile.length() > 0L) return
        if (!writeInFlight.add(cacheKey)) return

        backgroundScope.launch {
            try {
                if (bitmap.isRecycled) return@launch
                val tempFile = File(cacheDir, "$cacheKey.tmp")
                FileOutputStream(tempFile).use { out ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, out)
                    } else {
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    }
                }
                if (!tempFile.renameTo(diskFile)) {
                    tempFile.delete()
                }
                if (diskWriteCounter.incrementAndGet() % PRUNE_CHECK_INTERVAL == 0) {
                    pruneDiskCacheIfNeeded()
                }
            } catch (_: Exception) {
            } finally {
                writeInFlight.remove(cacheKey)
            }
        }
    }

    private fun scheduleNeighborPrefetch(
        uriString: String,
        bucketMs: Long,
        stepMs: Long,
        durationMs: Long,
        widthPx: Int,
        heightPx: Int
    ) {
        activePrefetchJob?.cancel()
        activePrefetchJob = backgroundScope.launch {
            // Brief settle window so rapid scrubbing cancels prefetch before decoder work starts
            delay(90L)
            val maxBound = if (durationMs > 0L) durationMs else Long.MAX_VALUE
            val neighborBuckets = longArrayOf(bucketMs + stepMs, bucketMs - stepMs)
            for (targetBucket in neighborBuckets) {
                if (targetBucket < 0L || targetBucket > maxBound) continue
                val key = buildScrubKey(uriString, targetBucket, widthPx, heightPx)
                if (memoryCache.get(key) != null) continue
                val diskFile = File(cacheDir, "$key.webp")
                if (diskFile.exists() && diskFile.length() > 0L) continue

                val prefetched = scrubMutex.withLock {
                    if (activeScrubUri != uriString) return@withLock null
                    memoryCache.get(key)?.let { return@withLock it }
                    extractScaledFrameLocked(uriString, targetBucket, widthPx, heightPx)?.also { bmp ->
                        memoryCache.put(key, bmp)
                    }
                }
                if (prefetched != null) {
                    persistScrubBitmapAsync(key, diskFile, prefetched)
                }
            }
        }
    }

    /**
     * Generates a representative video thumbnail by probing keyframes first,
     * scoring luminance contrast + spatial edge sharpness via bulk pixel sampling,
     * and exiting early once a crisp frame is found.
     */
    suspend fun generateRepresentativeThumbnail(
        uriString: String,
        durationMs: Long,
        widthPx: Int = 480,
        heightPx: Int = 270
    ): String? = withContext(Dispatchers.IO) {
        if (uriString.isBlank()) return@withContext null

        val diskKey = "rep_${uriString.hashCode()}"
        val diskFile = File(cacheDir, "$diskKey.jpg")
        if (diskFile.exists() && diskFile.length() > 0L) {
            return@withContext Uri.fromFile(diskFile).toString()
        }

        val retriever = MediaMetadataRetriever()
        try {
            configureDataSource(retriever, uriString)

            val candidatesUs = if (durationMs > 10_000L) {
                listOf(
                    (durationMs * 0.12).toLong().coerceAtLeast(2000L) * 1000L,
                    (durationMs * 0.28).toLong() * 1000L,
                    (durationMs * 0.48).toLong() * 1000L,
                    (durationMs * 0.68).toLong() * 1000L
                )
            } else {
                listOf(
                    (durationMs * 0.20).toLong().coerceAtLeast(400L) * 1000L,
                    (durationMs * 0.50).toLong() * 1000L,
                    (durationMs * 0.80).toLong() * 1000L
                )
            }

            var bestBitmap: Bitmap? = null
            var bestScore = -1f

            for (timeUs in candidatesUs) {
                var frame: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    try {
                        retriever.getScaledFrameAtTime(
                            timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            widthPx,
                            heightPx
                        )
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    null
                }

                if (frame == null) {
                    frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                if (frame == null) {
                    frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                }

                if (frame != null) {
                    val score = scoreFrame(frame)
                    if (score > bestScore) {
                        bestBitmap?.recycle()
                        val (targetW, targetH) = computeAspectPreservingSize(
                            frame.width,
                            frame.height,
                            widthPx,
                            heightPx
                        )
                        bestBitmap = if (frame.width != targetW || frame.height != targetH) {
                            val scaled = Bitmap.createScaledBitmap(frame, targetW, targetH, true)
                            if (scaled != frame) frame.recycle()
                            scaled
                        } else {
                            frame
                        }
                        bestScore = score
                        // Early exit once we already found a vibrant, sharp frame
                        if (bestScore >= EARLY_EXIT_QUALITY_SCORE) {
                            break
                        }
                    } else {
                        frame.recycle()
                    }
                }
            }

            if (bestBitmap != null) {
                val tempFile = File(cacheDir, "$diskKey.tmp")
                FileOutputStream(tempFile).use { out ->
                    bestBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                if (!tempFile.renameTo(diskFile)) {
                    tempFile.delete()
                }
                bestBitmap.recycle()
                if (diskWriteCounter.incrementAndGet() % PRUNE_CHECK_INTERVAL == 0) {
                    pruneDiskCacheIfNeeded()
                }
                return@withContext Uri.fromFile(diskFile).toString()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        null
    }

    /**
     * Fast bulk-pixel scoring using a 16x16 downsampled grid (1 JNI getPixels call)
     * evaluating luminance balance, contrast variance, and spatial edge sharpness.
     */
    fun scoreFrame(bitmap: Bitmap): Float {
        if (bitmap.width <= 0 || bitmap.height <= 0 || bitmap.isRecycled) return 0f

        val cols = 16
        val rows = 16
        val sampleGrid = if (bitmap.width == cols && bitmap.height == rows) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, cols, rows, true)
        }

        val count = cols * rows
        val pixels = IntArray(count)
        sampleGrid.getPixels(pixels, 0, cols, 0, 0, cols, rows)
        if (sampleGrid !== bitmap) {
            sampleGrid.recycle()
        }

        val luminances = FloatArray(count)
        for (i in 0 until count) {
            val px = pixels[i]
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            luminances[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        return evaluateFrameQuality(luminances, count, cols, rows)
    }

    private val nativeThumbDir: File by lazy {
        File(context.cacheDir, "video_native_thumbs").apply { mkdirs() }
    }

    private val coilCacheDir: File by lazy {
        File(context.cacheDir, "coil_image_cache")
    }

    /**
     * Removes legacy custom-generated representative middle-frame files (`rep_*.jpg`)
     * so library cards display native embedded artwork / MediaStore thumbnails like VLC & MX Player.
     */
    fun purgeLegacyRepresentativeThumbnails() {
        try {
            cacheDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("rep_")) {
                    file.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun computeDirectorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { node ->
            if (node.isFile) {
                total += node.length()
            }
        }
        return total
    }

    private fun clearDirectoryContents(dir: File): Long {
        if (!dir.exists()) return 0L
        var freed = 0L
        dir.walkBottomUp().forEach { node ->
            if (node != dir) {
                val len = if (node.isFile) node.length() else 0L
                if (node.delete() && len > 0L) {
                    freed += len
                }
            }
        }
        return freed
    }

    /**
     * Returns total disk cache size across scrub previews, native thumbnails, and Coil cache in bytes.
     */
    fun getDiskCacheSizeBytes(): Long {
        var total = 0L
        listOf(cacheDir, nativeThumbDir, coilCacheDir).forEach { dir ->
            total += try {
                computeDirectorySize(dir)
            } catch (_: Exception) {
                0L
            }
        }
        return total
    }

    /**
     * Clears all memory and disk thumbnail caches.
     */
    fun clearAllCaches(): Long {
        memoryCache.evictAll()
        var freedBytes = 0L
        listOf(cacheDir, nativeThumbDir, coilCacheDir).forEach { dir ->
            try {
                freedBytes += clearDirectoryContents(dir)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return freedBytes
    }

    /**
     * Purges disk cache if it exceeds sizeLimitBytes (default 100MB).
     */
    fun pruneDiskCacheIfNeeded(sizeLimitBytes: Long = 100L * 1024L * 1024L) {
        try {
            val files = (cacheDir.listFiles()?.toList().orEmpty() + nativeThumbDir.listFiles()?.toList().orEmpty())
                .filter { it.isFile }
            var totalSize = files.sumOf { it.length() }
            if (totalSize > sizeLimitBytes) {
                val sorted = files.sortedBy { it.lastModified() }
                for (file in sorted) {
                    val len = file.length()
                    if (file.delete()) {
                        totalSize -= len
                        if (totalSize <= sizeLimitBytes * 0.7) break
                    }
                }
            }
        } catch (_: Exception) {
        }
    }
}

