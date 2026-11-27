package com.example.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.camera.core.ImageProxy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.net.URLDecoder
import java.util.EnumMap

object QrCodeUtils {

    private val decodeHints: Map<DecodeHintType, Any> = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
        put(DecodeHintType.TRY_HARDER, java.lang.Boolean.TRUE)
        put(DecodeHintType.CHARACTER_SET, "UTF-8")
        put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
    }

    private val ipv4Regex = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

    fun generateQrBitmap(content: String, sizePx: Int = 512): ImageBitmap? {
        return try {
            val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
                put(EncodeHintType.CHARACTER_SET, "UTF-8")
                put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M)
                put(EncodeHintType.MARGIN, 2)
            }

            val writer = QRCodeWriter()
            val bitMatrix = writer.encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = bitMatrix.width
            val height = bitMatrix.height
            val pixels = IntArray(width * height)

            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (bitMatrix.get(x, y)) {
                        android.graphics.Color.BLACK
                    } else {
                        android.graphics.Color.WHITE
                    }
                }
            }

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            bitmap.asImageBitmap()
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Extracts the Y (luminance) plane from a CameraX [ImageProxy] in YUV_420_888 format
     * and attempts to decode a QR code.
     */
    fun decodeQrFromImageProxy(imageProxy: ImageProxy): String? {
        val plane = imageProxy.planes.firstOrNull() ?: return null
        val width = imageProxy.width
        val height = imageProxy.height
        if (width <= 0 || height <= 0) return null

        val yBytes = extractTightLuminanceBytes(
            buffer = plane.buffer,
            width = width,
            height = height,
            rowStride = plane.rowStride,
            pixelStride = plane.pixelStride
        )
        return decodeQrFromYuv(yBytes, width, height)
    }

    private fun extractTightLuminanceBytes(
        buffer: java.nio.ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int
    ): ByteArray {
        val duplicate = buffer.duplicate()
        duplicate.rewind()

        val output = ByteArray(width * height)
        if (rowStride == width && pixelStride == 1 && duplicate.remaining() >= output.size) {
            duplicate.get(output, 0, output.size)
            return output
        }

        val rowBuffer = ByteArray(rowStride)
        for (row in 0 until height) {
            val bytesToRead = minOf(duplicate.remaining(), rowStride)
            if (bytesToRead <= 0) break
            duplicate.get(rowBuffer, 0, bytesToRead)
            val dstOffset = row * width
            if (pixelStride == 1) {
                val copyLen = minOf(width, bytesToRead)
                System.arraycopy(rowBuffer, 0, output, dstOffset, copyLen)
            } else {
                var col = 0
                var srcIdx = 0
                while (col < width && srcIdx < bytesToRead) {
                    output[dstOffset + col] = rowBuffer[srcIdx]
                    col++
                    srcIdx += pixelStride
                }
            }
        }
        return output
    }

    /**
     * Decodes a QR code from a tightly packed 8-bit grayscale YUV/Y buffer.
     * Tries full frame, central crop, histogram binarizer, and inverted luminance
     * for reliable detection off phone screens and dim lighting.
     */
    fun decodeQrFromYuv(yData: ByteArray, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || yData.size < width * height) return null

        val fullSource = PlanarYUVLuminanceSource(
            yData,
            width,
            height,
            0,
            0,
            width,
            height,
            false
        )
        decodeWithFallbacks(fullSource)?.let { return it }

        // Central square crop (65% of shorter side) boosts contrast when QR is inside the viewfinder
        val cropSize = (minOf(width, height) * 0.68f).toInt().coerceAtLeast(64)
        if (cropSize < width || cropSize < height) {
            val left = ((width - cropSize) / 2).coerceAtLeast(0)
            val top = ((height - cropSize) / 2).coerceAtLeast(0)
            val cropW = minOf(cropSize, width - left)
            val cropH = minOf(cropSize, height - top)
            if (cropW >= 64 && cropH >= 64) {
                val croppedSource = PlanarYUVLuminanceSource(
                    yData,
                    width,
                    height,
                    left,
                    top,
                    cropW,
                    cropH,
                    false
                )
                decodeWithFallbacks(croppedSource)?.let { return it }
            }
        }

        return null
    }

    /**
     * Decodes a QR code from a user-selected image [Uri] safely downsampling large photos.
     */
    fun decodeQrFromUri(context: Context, uri: Uri): String? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }

        val maxDim = 1440
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        return try {
            decodeQrFromBitmap(bitmap)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    /**
     * Decodes a QR code from an Android [Bitmap].
     */
    fun decodeQrFromBitmap(bitmap: Bitmap): String? {
        val scaledBitmap = if (bitmap.width > 1280 || bitmap.height > 1280) {
            val scale = 1280f / maxOf(bitmap.width, bitmap.height).toFloat()
            val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        } else {
            bitmap
        }

        return try {
            val w = scaledBitmap.width
            val h = scaledBitmap.height
            val pixels = IntArray(w * h)
            scaledBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            decodeWithFallbacks(source)
        } catch (e: Exception) {
            null
        } finally {
            if (scaledBitmap !== bitmap && !scaledBitmap.isRecycled) {
                scaledBitmap.recycle()
            }
        }
    }

    private fun decodeWithFallbacks(source: LuminanceSource): String? {
        val reader = QRCodeReader()
        val candidates = arrayOf(
            BinaryBitmap(HybridBinarizer(source)),
            BinaryBitmap(GlobalHistogramBinarizer(source)),
            BinaryBitmap(HybridBinarizer(source.invert()))
        )

        for (candidate in candidates) {
            try {
                val result = reader.decode(candidate, decodeHints)
                val text = result.text?.trim()
                if (!text.isNullOrEmpty()) {
                    return text
                }
            } catch (_: ReaderException) {
                // Try next binarizer / orientation candidate
            } catch (_: Exception) {
                // Ignore malformed frame exceptions
            } finally {
                reader.reset()
            }
        }
        return null
    }

    /**
     * Parses a ToWatch share QR code payload or raw IP:Port address.
     * Format: towatch://share?ip=192.168.1.10&port=42385&name=DeviceName&count=3&size=1048576
     */
    fun parseShareQr(payload: String): ShareDevicePeer? {
        try {
            val trimmed = payload.trim()
            if (trimmed.isEmpty()) return null

            if (trimmed.startsWith("towatch://share", ignoreCase = true)) {
                val queryString = trimmed.substringAfter('?', "")
                if (queryString.isBlank()) return null

                val params = queryString.split('&').mapNotNull { entry ->
                    val parts = entry.split('=', limit = 2)
                    if (parts.size == 2 && parts[0].isNotBlank()) {
                        parts[0].lowercase() to parts[1]
                    } else {
                        null
                    }
                }.toMap()

                val rawIp = params["ip"]?.let { URLDecoder.decode(it, "UTF-8") }?.trim() ?: return null
                if (!isValidHost(rawIp)) return null

                val port = params["port"]?.toIntOrNull()?.takeIf { it in 1..65535 }
                    ?: ToWatchShareManager.DEFAULT_TRANSFER_PORT
                val decodedName = params["name"]?.let { URLDecoder.decode(it, "UTF-8") }?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: "To Watch Device"

                return ShareDevicePeer(
                    deviceId = "peer_${rawIp}_$port",
                    deviceName = decodedName,
                    ipAddress = rawIp,
                    port = port
                )
            } else if (!trimmed.contains("://") && !trimmed.contains('/') && trimmed.contains(':')) {
                // Raw IP:Port fallback
                val parts = trimmed.split(':', limit = 2)
                val ip = parts[0].trim()
                val port = parts.getOrNull(1)?.trim()?.toIntOrNull()
                if (isValidHost(ip) && port != null && port in 1..65535) {
                    return ShareDevicePeer(
                        deviceId = "peer_${ip}_$port",
                        deviceName = "Sender ($ip)",
                        ipAddress = ip,
                        port = port
                    )
                }
            } else if (isValidIpv4(trimmed)) {
                // Plain IPv4 fallback
                val port = ToWatchShareManager.DEFAULT_TRANSFER_PORT
                return ShareDevicePeer(
                    deviceId = "peer_${trimmed}_$port",
                    deviceName = "Sender ($trimmed)",
                    ipAddress = trimmed,
                    port = port
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    private fun isValidHost(host: String): Boolean {
        if (host.isBlank() || host.any { it.isWhitespace() } || host.contains('/')) return false
        return isValidIpv4(host) || host.equals("localhost", ignoreCase = true)
    }

    private fun isValidIpv4(value: String): Boolean {
        val match = ipv4Regex.matchEntire(value) ?: return false
        return match.groupValues.drop(1).all { octet ->
            val n = octet.toIntOrNull()
            n != null && n in 0..255
        }
    }
}
