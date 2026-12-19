package com.example.player

import android.graphics.Color
import java.util.Locale

/**
 * Pure subtitle styling, MIME-type detection, and SRT/VTT cue timestamp shifting helpers.
 */
object SubtitleUtils {

    data class SubtitleStyleSpec(
        val foregroundColorArgb: Int,
        val backgroundColorArgb: Int,
        val fontSizeSp: Float
    )

    fun buildStyleSpec(
        fontColorHex: String,
        bgOpacity: Float,
        fontSizeSp: Float
    ): SubtitleStyleSpec {
        val fg = parseColorOrDefault(fontColorHex, Color.WHITE)
        val clampedOpacity = bgOpacity.coerceIn(0f, 1f)
        val alpha = (clampedOpacity * 255f).toInt().coerceIn(0, 255)
        val bg = if (alpha == 0) Color.TRANSPARENT else Color.argb(alpha, 0, 0, 0)
        return SubtitleStyleSpec(
            foregroundColorArgb = fg,
            backgroundColorArgb = bg,
            fontSizeSp = fontSizeSp.coerceIn(12f, 36f)
        )
    }

    fun parseColorOrDefault(hex: String, defaultColor: Int = Color.WHITE): Int {
        val trimmed = hex.trim()
        if (!trimmed.startsWith("#")) return defaultColor
        return try {
            val clean = trimmed.removePrefix("#")
            when (clean.length) {
                6 -> (0xFF000000L or clean.toLong(16)).toInt()
                8 -> clean.toLong(16).toInt()
                else -> defaultColor
            }
        } catch (_: Exception) {
            defaultColor
        }
    }

    /**
     * Shifts SRT (`HH:MM:SS,mmm --> HH:MM:SS,mmm`) and WebVTT (`[HH:]MM:SS.mmm --> [HH:]MM:SS.mmm`)
     * cue timestamps by [delayMs]. Negative resulting timestamps clamp cleanly at `00:00:00,000`.
     */
    fun shiftSubtitleTimestamps(content: String, delayMs: Long): String {
        if (delayMs == 0L || content.isBlank()) return content
        val isVtt = content.trimStart().startsWith("WEBVTT", ignoreCase = true)
        val separator = if (isVtt) '.' else ','
        val lineRegex = Regex(
            """((?:\d{1,2}:)?\d{2}:\d{2}[.,]\d{3})\s*-->\s*((?:\d{1,2}:)?\d{2}:\d{2}[.,]\d{3})(.*)"""
        )
        return content.lineSequence().joinToString("\n") { line ->
            val match = lineRegex.matchEntire(line.trimEnd('\r'))
            if (match == null) {
                line
            } else {
                val startRaw = match.groupValues[1]
                val endRaw = match.groupValues[2]
                val tail = match.groupValues[3]
                val startMs = (parseTimestampMs(startRaw) + delayMs).coerceAtLeast(0L)
                val endMs = (parseTimestampMs(endRaw) + delayMs).coerceAtLeast(startMs + 1L)
                "${formatTimestampMs(startMs, separator)} --> ${formatTimestampMs(endMs, separator)}$tail"
            }
        }
    }

    fun parseTimestampMs(raw: String): Long {
        val normalized = raw.trim().replace(',', '.')
        val dotIdx = normalized.lastIndexOf('.')
        val hmsPart = if (dotIdx >= 0) normalized.substring(0, dotIdx) else normalized
        val msPart = if (dotIdx >= 0) {
            normalized.substring(dotIdx + 1).padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        } else 0L
        val segments = hmsPart.split(':').map { it.toLongOrNull() ?: 0L }
        val (hours, minutes, seconds) = when (segments.size) {
            3 -> Triple(segments[0], segments[1], segments[2])
            2 -> Triple(0L, segments[0], segments[1])
            else -> Triple(0L, 0L, segments.firstOrNull() ?: 0L)
        }
        return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L + msPart
    }

    fun formatTimestampMs(totalMs: Long, decimalSeparator: Char = ','): String {
        val safe = totalMs.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L
        return String.format(
            Locale.US,
            "%02d:%02d:%02d%c%03d",
            hours,
            minutes,
            seconds,
            decimalSeparator,
            millis
        )
    }

    data class SubtitleCue(
        val startMs: Long,
        val endMs: Long,
        val text: String
    )

    private val CUE_TIMING_REGEX = Regex(
        """((?:\d{1,2}:)?\d{2}:\d{2}[.,]\d{3})\s*-->\s*((?:\d{1,2}:)?\d{2}:\d{2}[.,]\d{3})"""
    )

    private val TAG_STRIP_REGEX = Regex("""<[^>]+>""")

    fun parseSubtitleCues(content: String, delayMs: Long = 0L): List<SubtitleCue> {
        if (content.isBlank()) return emptyList()
        val cues = ArrayList<SubtitleCue>()
        val lines = content.removePrefix("\uFEFF").lineSequence().map { it.trimEnd('\r') }.toList()
        var idx = 0
        while (idx < lines.size) {
            val match = CUE_TIMING_REGEX.find(lines[idx])
            if (match == null) {
                idx++
                continue
            }
            val startMs = (parseTimestampMs(match.groupValues[1]) + delayMs).coerceAtLeast(0L)
            val endMs = (parseTimestampMs(match.groupValues[2]) + delayMs).coerceAtLeast(startMs + 50L)
            idx++
            val textLines = ArrayList<String>()
            while (idx < lines.size && lines[idx].isNotBlank()) {
                val cleaned = lines[idx].replace(TAG_STRIP_REGEX, "").trim()
                if (cleaned.isNotEmpty()) textLines.add(cleaned)
                idx++
            }
            if (textLines.isNotEmpty()) {
                cues.add(SubtitleCue(startMs = startMs, endMs = endMs, text = textLines.joinToString("\n")))
            }
        }
        return cues.sortedBy { it.startMs }
    }

    fun findActiveCueText(cues: List<SubtitleCue>, positionMs: Long): String? {
        if (cues.isEmpty()) return null
        val match = cues.firstOrNull { positionMs in it.startMs..it.endMs }
        return match?.text
    }
}
