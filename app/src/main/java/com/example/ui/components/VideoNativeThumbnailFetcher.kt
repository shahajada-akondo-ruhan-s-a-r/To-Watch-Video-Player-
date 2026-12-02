package com.example.ui.components

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.size.pxOrElse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Immutable Coil request key for native video thumbnails.
 * Deliberately keyed on the video's URI so native artwork/MediaStore thumbnails
 * are cached once in Coil's RAM & disk caches across Home, Videos, Folders, and Search.
 */
data class VideoThumbnailKey(
    val uri: String,
    val width: Int = 0,
    val height: Int = 0
)

class VideoThumbnailKeyer : Keyer<VideoThumbnailKey> {
    override fun key(data: VideoThumbnailKey, options: Options): String {
        return "vid_native_thumb:${data.uri}"
    }
}

/**
 * Fast native video thumbnail fetcher:
 * 1. Disk cache of already-resolved native cover/frame (`video_native_thumbs/`) decoded in RGB_565
 * 2. Android system `MediaStore` thumbnail cache (`ContentResolver.loadThumbnail`) for content:// URIs (~1-3ms)
 * 3. Embedded cover artwork (`MediaMetadataRetriever.embeddedPicture`) for standalone files or uncached URIs
 * 4. Native codec default keyframe (`getScaledFrameAtTime` / `getFrameAtTime(-1)`) as last fallback
 *
 * Disk persistence runs asynchronously on IO so list scrolling never stalls waiting on WebP encoding.
 */
class VideoNativeThumbnailFetcher(
    private val context: Context,
    private val data: VideoThumbnailKey,
    private val options: Options
) : Fetcher {

    companion object {
        private val verifiedBlankUris = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        private val fetchSemaphore = Semaphore(4)
        private val decodeDispatcher = Dispatchers.IO.limitedParallelism(4)
        private val diskPersistScope = CoroutineScope(
            SupervisorJob() +
                Dispatchers.IO.limitedParallelism(2) +
                CoroutineExceptionHandler { _, _ -> }
        )

        fun getNativeDiskCacheDir(context: Context): File {
            return File(context.cacheDir, "video_native_thumbs").apply { mkdirs() }
        }

        fun cacheFileNameForUri(rawUri: String): String {
            return try {
                val digest = MessageDigest.getInstance("SHA-256")
                    .digest(rawUri.toByteArray(Charsets.UTF_8))
                val hex = buildString(24) {
                    for (i in 0 until 12) {
                        val b = digest[i].toInt() and 0xFF
                        append(Character.forDigit(b ushr 4, 16))
                        append(Character.forDigit(b and 0x0F, 16))
                    }
                }
                "nat_$hex.webp"
            } catch (_: Exception) {
                "nat_${rawUri.hashCode().toUInt()}.webp"
            }
        }

        fun calculateInSampleSize(
            srcWidth: Int,
            srcHeight: Int,
            reqWidth: Int,
            reqHeight: Int
        ): Int {
            var inSampleSize = 1
            if (srcHeight > reqHeight || srcWidth > reqWidth) {
                val halfHeight = srcHeight / 2
                val halfWidth = srcWidth / 2
                while (
                    (halfHeight / inSampleSize) >= reqHeight &&
                    (halfWidth / inSampleSize) >= reqWidth
                ) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize.coerceAtLeast(1)
        }

        /**
         * Determines whether the resolved thumbnail needs an ambient blur backdrop behind
         * an uncropped `ContentScale.Fit` foreground (true for 9:16 Shorts, 1:1 square, 4:3, 21:9, etc.).
         * Exact ~16:9 images inside 16:9 containers render edge-to-edge without extra overdraw.
         */
        fun needsAmbientBackdrop(
            imageWidth: Float,
            imageHeight: Float,
            containerWidth: Float,
            containerHeight: Float
        ): Boolean {
            if (imageWidth <= 0f || imageHeight <= 0f || containerWidth <= 0f || containerHeight <= 0f) {
                return false
            }
            val imageRatio = imageWidth / imageHeight
            val containerRatio = containerWidth / containerHeight
            return abs(imageRatio - containerRatio) / containerRatio > 0.06f
        }

        private fun computeSampledDimension(srcW: Int, srcH: Int, maxW: Int, maxH: Int): Pair<Int, Int> {
            if (srcW <= 0 || srcH <= 0) return maxW to maxH
            val scale = minOf(maxW.toFloat() / srcW.toFloat(), maxH.toFloat() / srcH.toFloat())
            val outW = (srcW * scale).roundToInt().coerceIn(32, maxW)
            val outH = (srcH * scale).roundToInt().coerceIn(32, maxH)
            return outW to outH
        }

        fun ensureSoftwareBitmap(bmp: Bitmap?): Bitmap? {
            if (bmp == null || bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return null
            val cfg = bmp.config
            if (cfg == Bitmap.Config.RGB_565 || cfg == Bitmap.Config.ARGB_8888) {
                return bmp
            }
            val copied = try {
                bmp.copy(Bitmap.Config.RGB_565, false)
                    ?: bmp.copy(Bitmap.Config.ARGB_8888, false)
            } catch (_: Throwable) {
                null
            }
            if (copied != null && copied !== bmp) {
                bmp.recycle()
            }
            return copied
        }

        /**
         * Samples an 8x6 grid across the frame to detect pitch-black or uniform blank fade-in frames
         * without allocating memory. Preserves intentional dark cinematic frames that contain highlights.
         */
        fun isLikelyBlankOrBlackFrame(bitmap: Bitmap): Boolean {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
                return false
            }
            val cols = 8
            val rows = 6
            val total = cols * rows
            var sum = 0.0
            var sumSq = 0.0
            var maxLuma = 0.0
            val w = bitmap.width
            val h = bitmap.height
            for (r in 0 until rows) {
                val y = ((r + 0.5) / rows * h).toInt().coerceIn(0, h - 1)
                for (c in 0 until cols) {
                    val x = ((c + 0.5) / cols * w).toInt().coerceIn(0, w - 1)
                    val pixel = bitmap.getPixel(x, y)
                    val red = (pixel ushr 16) and 0xFF
                    val green = (pixel ushr 8) and 0xFF
                    val blue = pixel and 0xFF
                    val luma = 0.299 * red + 0.587 * green + 0.114 * blue
                    sum += luma
                    sumSq += luma * luma
                    if (luma > maxLuma) maxLuma = luma
                }
            }
            val mean = sum / total
            val variance = (sumSq / total) - (mean * mean)
            return (mean < 12.0 && maxLuma < 28.0) || (variance < 8.0 && mean < 26.0)
        }
    }

    override suspend fun fetch(): FetchResult? = withContext(decodeDispatcher) {
        val rawUri = data.uri
        if (rawUri.isBlank() || rawUri.endsWith(".enc", ignoreCase = true)) {
            return@withContext null
        }

        val reqW = options.size.width.pxOrElse { 448 }.coerceIn(96, 640)
        val reqH = options.size.height.pxOrElse { 252 }.coerceIn(96, 640)

        // 1. Check fast native thumbnail disk cache first (self-healing if cached image is pitch-black)
        val diskDir = getNativeDiskCacheDir(context)
        val cacheFile = File(diskDir, cacheFileNameForUri(rawUri))
        var fallbackCachedBlankBmp: Bitmap? = null
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            try {
                val cachedBmp = decodeSampledFile(cacheFile, reqW, reqH)
                if (cachedBmp != null) {
                    if (verifiedBlankUris.contains(rawUri) || !isLikelyBlankOrBlackFrame(cachedBmp)) {
                        return@withContext DrawableResult(
                            drawable = BitmapDrawable(context.resources, cachedBmp),
                            isSampled = true,
                            dataSource = DataSource.DISK
                        )
                    }
                    fallbackCachedBlankBmp = cachedBmp
                }
            } catch (_: Exception) {
                cacheFile.delete()
            }
        }

        fetchSemaphore.withPermit {
            // Re-check disk cache in case another request resolved this URI while waiting
            if (fallbackCachedBlankBmp == null && cacheFile.exists() && cacheFile.length() > 0L) {
                decodeSampledFile(cacheFile, reqW, reqH)?.let { cachedBmp ->
                    if (verifiedBlankUris.contains(rawUri) || !isLikelyBlankOrBlackFrame(cachedBmp)) {
                        return@withContext DrawableResult(
                            drawable = BitmapDrawable(context.resources, cachedBmp),
                            isSampled = true,
                            dataSource = DataSource.DISK
                        )
                    }
                    fallbackCachedBlankBmp = cachedBmp
                }
            }

            // 2. Fast path for content:// MediaStore URIs (1-3ms OS cache hit without opening heavy extractor)
            var resolvedBitmap: Bitmap? = ensureSoftwareBitmap(loadSystemMediaStoreThumbnail(rawUri, reqW, reqH))
            var fromEmbeddedCover = false
            var blankFallbackBitmap: Bitmap? = null

            if (resolvedBitmap != null && isLikelyBlankOrBlackFrame(resolvedBitmap)) {
                blankFallbackBitmap = resolvedBitmap
                resolvedBitmap = null
            }

            // 3. Fallback to MediaMetadataRetriever for file:// URIs, uncached URIs, or blank OS thumbnails
            if (resolvedBitmap == null) {
                val retriever = MediaMetadataRetriever()
                try {
                    try {
                        if (rawUri.startsWith("content://") || rawUri.startsWith("file://")) {
                            retriever.setDataSource(context, Uri.parse(rawUri))
                        } else {
                            retriever.setDataSource(rawUri, HashMap())
                        }

                        val embedded = retriever.embeddedPicture
                        if (embedded != null && embedded.isNotEmpty()) {
                            resolvedBitmap = ensureSoftwareBitmap(decodeSampledByteArray(embedded, reqW, reqH))
                            if (resolvedBitmap != null) {
                                fromEmbeddedCover = true
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }

                    if (resolvedBitmap == null) {
                        resolvedBitmap = try {
                            fun extractScaledFrame(timeUs: Long): Bitmap? {
                                var frame: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                    try {
                                        retriever.getScaledFrameAtTime(
                                            timeUs,
                                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                            reqW,
                                            reqH
                                        )
                                    } catch (_: Throwable) {
                                        null
                                    }
                                } else {
                                    null
                                }
                                if (frame == null) {
                                    frame = try {
                                        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                    } catch (_: Throwable) {
                                        null
                                    }
                                }
                                return ensureSoftwareBitmap(frame)?.let { bmp ->
                                    val (tw, th) = computeSampledDimension(bmp.width, bmp.height, reqW, reqH)
                                    if (bmp.width > tw || bmp.height > th) {
                                        val scaled = Bitmap.createScaledBitmap(bmp, tw, th, true)
                                        if (scaled !== bmp) bmp.recycle()
                                        scaled
                                    } else {
                                        bmp
                                    }
                                }
                            }

                            var chosen: Bitmap? = extractScaledFrame(-1L)
                            if (chosen == null || isLikelyBlankOrBlackFrame(chosen)) {
                                if (chosen != null && blankFallbackBitmap == null) {
                                    blankFallbackBitmap = chosen
                                } else if (chosen != null && chosen !== blankFallbackBitmap) {
                                    chosen.recycle()
                                }
                                chosen = null

                                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                    ?.toLongOrNull()
                                    ?.coerceAtLeast(0L) ?: 0L
                                val seekTargetsUs = if (durationMs > 1_500L) {
                                    longArrayOf(
                                        (durationMs * 250L),   // 25% of duration in us
                                        (durationMs * 500L),   // 50%
                                        (durationMs * 150L),   // 15%
                                        (durationMs * 750L)    // 75%
                                    )
                                } else {
                                    longArrayOf(500_000L, 1_000_000L)
                                }

                                for (tsUs in seekTargetsUs) {
                                    val candidate = extractScaledFrame(tsUs) ?: continue
                                    if (!isLikelyBlankOrBlackFrame(candidate)) {
                                        chosen = candidate
                                        break
                                    } else if (blankFallbackBitmap == null) {
                                        blankFallbackBitmap = candidate
                                    } else {
                                        candidate.recycle()
                                    }
                                }
                            }
                            chosen
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            null
                        }
                    }
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Throwable) {
                    }
                }
            }

            if (resolvedBitmap != null) {
                blankFallbackBitmap?.let { if (!it.isRecycled && it !== resolvedBitmap) it.recycle() }
                fallbackCachedBlankBmp?.let { if (!it.isRecycled && it !== resolvedBitmap) it.recycle() }
                verifiedBlankUris.remove(rawUri)
            } else if (blankFallbackBitmap != null) {
                fallbackCachedBlankBmp?.let { if (!it.isRecycled) it.recycle() }
                verifiedBlankUris.add(rawUri)
                resolvedBitmap = blankFallbackBitmap
            } else if (fallbackCachedBlankBmp != null) {
                verifiedBlankUris.add(rawUri)
                return@withContext DrawableResult(
                    drawable = BitmapDrawable(context.resources, fallbackCachedBlankBmp),
                    isSampled = true,
                    dataSource = DataSource.DISK
                )
            }

            if (resolvedBitmap != null && !resolvedBitmap.isRecycled) {
                val copyForDisk = try {
                    val copyCfg = if (resolvedBitmap.config == Bitmap.Config.ARGB_8888) {
                        Bitmap.Config.ARGB_8888
                    } else {
                        Bitmap.Config.RGB_565
                    }
                    resolvedBitmap.copy(copyCfg, false)
                } catch (_: Throwable) {
                    null
                }
                if (copyForDisk != null) {
                    diskPersistScope.launch {
                        try {
                            persistNativeThumbnail(cacheFile, copyForDisk)
                        } finally {
                            if (!copyForDisk.isRecycled) {
                                copyForDisk.recycle()
                            }
                        }
                    }
                }
                return@withContext DrawableResult(
                    drawable = BitmapDrawable(context.resources, resolvedBitmap),
                    isSampled = !fromEmbeddedCover,
                    dataSource = DataSource.DISK
                )
            }

            null
        }
    }

    @Suppress("DEPRECATION")
    private fun loadSystemMediaStoreThumbnail(rawUri: String, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val uri = Uri.parse(rawUri)
            if (uri.scheme != "content") return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(uri, Size(reqW, reqH), null)
            } else {
                val id = try {
                    ContentUris.parseId(uri)
                } catch (_: Exception) {
                    -1L
                }
                if (id >= 0L) {
                    MediaStore.Video.Thumbnails.getThumbnail(
                        context.contentResolver,
                        id,
                        MediaStore.Video.Thumbnails.MINI_KIND,
                        null
                    )
                } else {
                    null
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeSampledByteArray(bytes: ByteArray, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeSampledFile(file: File, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun persistNativeThumbnail(cacheFile: File, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        var copyForSave: Bitmap? = null
        try {
            val targetBmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                bitmap.config == Bitmap.Config.HARDWARE
            ) {
                bitmap.copy(Bitmap.Config.RGB_565, false)?.also { copyForSave = it } ?: return
            } else {
                bitmap
            }
            if (targetBmp.isRecycled) return
            val tmpFile = File(cacheFile.parentFile, "${cacheFile.name}.${Thread.currentThread().id}.tmp")
            FileOutputStream(tmpFile).use { out ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    targetBmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, 82, out)
                } else {
                    targetBmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
            }
            if (!tmpFile.renameTo(cacheFile)) {
                tmpFile.delete()
            }
        } catch (_: Throwable) {
        } finally {
            copyForSave?.recycle()
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<VideoThumbnailKey> {
        override fun create(
            data: VideoThumbnailKey,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher {
            return VideoNativeThumbnailFetcher(context.applicationContext, data, options)
        }
    }
}

/**
 * Encrypted Private Vault thumbnail request key.
 * [sessionNonce] ensures each lock/unlock cycle uses a fresh key without retaining stale RAM entries.
 */
data class VaultThumbnailKey(
    val vaultVideoId: String,
    val thumbUri: String,
    val sessionNonce: Int
)

class VaultThumbnailKeyer : Keyer<VaultThumbnailKey> {
    override fun key(data: VaultThumbnailKey, options: Options): String {
        return "vault_thumb:${data.vaultVideoId}:${data.sessionNonce}:${data.thumbUri}"
    }
}

/**
 * Decrypts AES-256-GCM vault thumbnails strictly in memory only while the Private Vault session
 * is unlocked. Never persists plaintext decrypted thumbnails to Coil's disk cache.
 */
class VaultThumbnailFetcher(
    private val context: Context,
    private val data: VaultThumbnailKey,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val vault = com.example.security.SecureVaultManager.getInstance(context)
        if (!vault.isSessionUnlocked || vault.unlockedSessionNonce != data.sessionNonce) {
            return@withContext null
        }
        val path = Uri.parse(data.thumbUri).path ?: return@withContext null
        val encFile = File(path)
        if (!encFile.exists() || encFile.length() <= 0L) {
            return@withContext null
        }

        val decryptedBytes = vault.decryptFileToBytes(encFile) ?: return@withContext null
        if (!vault.isSessionUnlocked) {
            decryptedBytes.fill(0)
            return@withContext null
        }

        val reqW = options.size.width.pxOrElse { 448 }.coerceIn(96, 640)
        val reqH = options.size.height.pxOrElse { 252 }.coerceIn(96, 640)

        val bitmap = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(decryptedBytes, 0, decryptedBytes.size, bounds)
            val sampleSize = VideoNativeThumbnailFetcher.calculateInSampleSize(
                bounds.outWidth, bounds.outHeight, reqW, reqH
            )
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(decryptedBytes, 0, decryptedBytes.size, opts)
        } catch (_: Throwable) {
            null
        } finally {
            decryptedBytes.fill(0)
        } ?: return@withContext null

        DrawableResult(
            drawable = BitmapDrawable(context.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.MEMORY
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<VaultThumbnailKey> {
        override fun create(
            data: VaultThumbnailKey,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher {
            return VaultThumbnailFetcher(context.applicationContext, data, options)
        }
    }
}
