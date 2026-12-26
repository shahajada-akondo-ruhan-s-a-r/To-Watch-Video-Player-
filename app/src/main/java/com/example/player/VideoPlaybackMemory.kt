package com.example.player

import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

data class VideoMemoryEntry(
    val speed: Float = 1.0f,
    val audioTrackId: String? = null,
    val audioLanguage: String? = null,
    val updatedAtMs: Long = 0L
) {
    fun isDefault(): Boolean =
        abs(speed - 1.0f) < 0.01f &&
            audioTrackId.isNullOrBlank() &&
            audioLanguage.isNullOrBlank()
}

object VideoMemoryStore {
    private const val MAX_ENTRIES = 200

    fun parseAll(jsonText: String?): Map<String, VideoMemoryEntry> {
        if (jsonText.isNullOrBlank()) return emptyMap()
        return try {
            val root = JSONObject(jsonText)
            val result = LinkedHashMap<String, VideoMemoryEntry>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val obj = root.optJSONObject(id) ?: continue
                val speed = obj.optDouble("speed", 1.0).toFloat().coerceIn(0.25f, 4.0f)
                val audioId = obj.optString("audioTrackId", "").trim().takeIf { it.isNotEmpty() }
                val audioLang = obj.optString("audioLanguage", "").trim().takeIf { it.isNotEmpty() }
                val updated = obj.optLong("updatedAt", 0L)
                result[id] = VideoMemoryEntry(
                    speed = speed,
                    audioTrackId = audioId,
                    audioLanguage = audioLang,
                    updatedAtMs = updated
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun serializeAll(entries: Map<String, VideoMemoryEntry>): String {
        if (entries.isEmpty()) return "{}"
        val trimmed = if (entries.size > MAX_ENTRIES) {
            entries.entries
                .sortedByDescending { it.value.updatedAtMs }
                .take(MAX_ENTRIES)
                .associate { it.key to it.value }
        } else {
            entries
        }
        val root = JSONObject()
        trimmed.forEach { (id, entry) ->
            val obj = JSONObject()
            obj.put("speed", entry.speed.toDouble())
            if (!entry.audioTrackId.isNullOrBlank()) obj.put("audioTrackId", entry.audioTrackId)
            if (!entry.audioLanguage.isNullOrBlank()) obj.put("audioLanguage", entry.audioLanguage)
            obj.put("updatedAt", entry.updatedAtMs)
            root.put(id, obj)
        }
        return root.toString()
    }

    fun upsert(
        currentJson: String?,
        videoId: String,
        entry: VideoMemoryEntry
    ): String {
        if (videoId.isBlank()) return currentJson ?: "{}"
        val map = parseAll(currentJson).toMutableMap()
        if (entry.isDefault()) {
            map.remove(videoId)
        } else {
            map[videoId] = entry.copy(
                updatedAtMs = if (entry.updatedAtMs > 0L) entry.updatedAtMs else System.currentTimeMillis()
            )
        }
        return serializeAll(map)
    }
}

object SubtitleSyncHelper {
    const val MIN_DELAY_MS = -30_000L
    const val MAX_DELAY_MS = 30_000L

    fun clampDelayMs(delayMs: Long): Long = delayMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)

    fun formatDelaySeconds(delayMs: Long): String {
        val clamped = clampDelayMs(delayMs)
        return String.format(Locale.US, "%+.1fs", clamped / 1000f)
    }

    fun isDecoderPlaybackError(errorCode: Int): Boolean {
        return errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
            errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
            errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED ||
            errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
    }
}
