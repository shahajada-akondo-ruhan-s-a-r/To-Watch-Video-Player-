package com.example.player

import org.json.JSONObject
import java.net.URI
import java.util.Locale
import kotlin.math.pow

enum class StreamProtocol(val displayLabel: String) {
    HTTP("HTTP"),
    HLS("HLS"),
    DASH("DASH"),
    RTSP("RTSP"),
    M3U("M3U"),
    UNKNOWN("URL");

    companion object {
        fun fromStored(value: String?): StreamProtocol {
            if (value.isNullOrBlank()) return UNKNOWN
            return entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) } ?: UNKNOWN
        }
    }
}

data class StreamUrlValidation(
    val isValid: Boolean,
    val normalizedUrl: String,
    val protocol: StreamProtocol,
    val isCleartextHttp: Boolean,
    val isPlaylist: Boolean,
    val errorMessage: String? = null
)

data class ParsedM3uEntry(
    val url: String,
    val title: String,
    val groupTitle: String? = null,
    val isLive: Boolean = false,
    val userAgent: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val protocol: StreamProtocol = NetworkStreamUtils.detectStreamProtocol(url),
    val epgChannelId: String? = null,
    val logoUrl: String? = null
)

object NetworkStreamUtils {
    private val ALLOWED_SCHEMES = setOf("http", "https", "rtsp", "rtsps")
    const val MAX_AUTO_RETRIES = 3
    private const val BASE_RETRY_DELAY_MS = 1_500L
    private const val MAX_RETRY_DELAY_MS = 12_000L
    const val LIVE_EDGE_THRESHOLD_MS = 15_000L

    private val EXTINF_ATTR_REGEX = Regex("""([a-zA-Z0-9_-]+)\s*=\s*"([^"]*)"""")

    fun validateStreamUrl(rawUrl: String): StreamUrlValidation {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return StreamUrlValidation(
                isValid = false,
                normalizedUrl = "",
                protocol = StreamProtocol.UNKNOWN,
                isCleartextHttp = false,
                isPlaylist = false,
                errorMessage = "Enter a stream URL."
            )
        }
        val parsed = try {
            URI(trimmed)
        } catch (_: Exception) {
            return StreamUrlValidation(
                isValid = false,
                normalizedUrl = trimmed,
                protocol = StreamProtocol.UNKNOWN,
                isCleartextHttp = false,
                isPlaylist = false,
                errorMessage = "URL format is invalid."
            )
        }
        val scheme = parsed.scheme?.lowercase(Locale.ROOT)
        if (scheme.isNullOrBlank()) {
            return StreamUrlValidation(
                isValid = false,
                normalizedUrl = trimmed,
                protocol = StreamProtocol.UNKNOWN,
                isCleartextHttp = false,
                isPlaylist = false,
                errorMessage = "Include http://, https://, or rtsp://."
            )
        }
        if (scheme !in ALLOWED_SCHEMES) {
            return StreamUrlValidation(
                isValid = false,
                normalizedUrl = trimmed,
                protocol = StreamProtocol.UNKNOWN,
                isCleartextHttp = false,
                isPlaylist = false,
                errorMessage = "Unsupported scheme '$scheme://'. Use http, https, rtsp, or rtsps."
            )
        }
        val host = parsed.host
        val authority = parsed.authority
        if (host.isNullOrBlank() && authority.isNullOrBlank()) {
            return StreamUrlValidation(
                isValid = false,
                normalizedUrl = trimmed,
                protocol = StreamProtocol.UNKNOWN,
                isCleartextHttp = scheme == "http" || scheme == "rtsp",
                isPlaylist = false,
                errorMessage = "URL is missing a host or IP address."
            )
        }

        val protocol = detectStreamProtocol(trimmed)
        val isCleartext = scheme == "http" || scheme == "rtsp"
        val isPlaylist = protocol == StreamProtocol.M3U
        return StreamUrlValidation(
            isValid = true,
            normalizedUrl = trimmed,
            protocol = protocol,
            isCleartextHttp = isCleartext,
            isPlaylist = isPlaylist,
            errorMessage = null
        )
    }

    fun detectStreamProtocol(url: String): StreamProtocol {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return StreamProtocol.UNKNOWN
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.startsWith("rtsp://") || lower.startsWith("rtsps://")) {
            return StreamProtocol.RTSP
        }
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        return when {
            pathOnly.endsWith(".m3u8") -> StreamProtocol.HLS
            pathOnly.endsWith(".m3u") -> StreamProtocol.M3U
            pathOnly.endsWith(".mpd") -> StreamProtocol.DASH
            lower.contains("format=m3u8") || lower.contains("type=m3u8") -> StreamProtocol.HLS
            lower.contains("format=mpd") || lower.contains("type=mpd") -> StreamProtocol.DASH
            lower.contains("output=m3u") || lower.contains("type=m3u") -> StreamProtocol.M3U
            lower.startsWith("http://") || lower.startsWith("https://") -> StreamProtocol.HTTP
            else -> StreamProtocol.UNKNOWN
        }
    }

    fun isLikelyM3uContent(content: String): Boolean {
        val head = content.trimStart('\uFEFF', ' ', '\t', '\r', '\n').take(256)
        return head.startsWith("#EXTM3U", ignoreCase = true) ||
            head.startsWith("#EXTINF", ignoreCase = true)
    }

    fun deriveTitleFromUrl(url: String): String {
        val trimmed = url.trim()
        return try {
            val uri = URI(trimmed)
            val path = uri.path.orEmpty().trimEnd('/')
            val lastSegment = path.substringAfterLast('/').takeIf { it.isNotBlank() }
            val decoded = lastSegment?.let {
                try {
                    java.net.URLDecoder.decode(it, Charsets.UTF_8.name())
                } catch (_: Exception) {
                    it
                }
            }
            val cleaned = decoded
                ?.substringBeforeLast('.')
                ?.replace('_', ' ')
                ?.replace('-', ' ')
                ?.trim()
            if (!cleaned.isNullOrBlank()) cleaned
            else uri.host?.takeIf { it.isNotBlank() } ?: "Network Stream"
        } catch (_: Exception) {
            "Network Stream"
        }
    }

    fun parseCustomHeaders(rawText: String): Map<String, String> {
        if (rawText.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        rawText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) return@forEach
            val key = line.substring(0, colonIdx).trim()
            val value = line.substring(colonIdx + 1).trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    fun formatHeadersForEditor(headers: Map<String, String>): String {
        return headers.entries.joinToString("\n") { (k, v) -> "$k: $v" }
    }

    fun headersToJson(headers: Map<String, String>): String {
        if (headers.isEmpty()) return ""
        val json = JSONObject()
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                json.put(k.trim(), v.trim())
            }
        }
        return json.toString()
    }

    fun jsonToHeaders(jsonText: String?): Map<String, String> {
        if (jsonText.isNullOrBlank()) return emptyMap()
        return try {
            val json = JSONObject(jsonText)
            val result = LinkedHashMap<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = json.optString(key, "").trim()
                if (key.isNotBlank() && value.isNotBlank()) {
                    result[key.trim()] = value
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun mergeUserAgentAndHeaders(
        userAgent: String?,
        headers: Map<String, String>
    ): Map<String, String> {
        val merged = LinkedHashMap<String, String>()
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                merged[k.trim()] = v.trim()
            }
        }
        val ua = userAgent?.trim().orEmpty()
        if (ua.isNotEmpty() && merged.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            merged["User-Agent"] = ua
        }
        return merged
    }

    fun parseM3uPlaylist(content: String, baseUrl: String? = null): List<ParsedM3uEntry> {
        val entries = ArrayList<ParsedM3uEntry>()
        val baseUri = baseUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
            try {
                URI(it)
            } catch (_: Exception) {
                null
            }
        }

        var pendingTitle: String? = null
        var pendingGroup: String? = null
        var pendingIsLive = false
        var pendingUserAgent: String? = null
        var pendingEpgChannelId: String? = null
        var pendingLogoUrl: String? = null
        val pendingHeaders = LinkedHashMap<String, String>()

        val lines = content.removePrefix("\uFEFF").lineSequence()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    continue
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val body = line.substringAfter(':', "")
                    val commaIdx = findUnquotedComma(body)
                    val metaPart = if (commaIdx >= 0) body.substring(0, commaIdx) else body
                    val titlePart = if (commaIdx >= 0) body.substring(commaIdx + 1).trim() else ""

                    val durationToken = metaPart.trim().substringBefore(' ').substringBefore('\t')
                    val durationSec = durationToken.toDoubleOrNull()
                    pendingIsLive = durationSec != null && durationSec < 0.0

                    val attrs = mutableMapOf<String, String>()
                    EXTINF_ATTR_REGEX.findAll(metaPart).forEach { match ->
                        attrs[match.groupValues[1].lowercase(Locale.ROOT)] = match.groupValues[2].trim()
                    }
                    pendingTitle = titlePart.takeIf { it.isNotBlank() }
                        ?: attrs["tvg-name"]?.takeIf { it.isNotBlank() }
                    pendingGroup = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: pendingGroup
                    pendingEpgChannelId = attrs["tvg-id"]?.takeIf { it.isNotBlank() }
                    pendingLogoUrl = attrs["tvg-logo"]?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                    attrs["http-user-agent"]?.takeIf { it.isNotBlank() }?.let { pendingUserAgent = it }
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    val group = line.substringAfter(':', "").trim()
                    if (group.isNotEmpty()) pendingGroup = group
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':', "").trim()
                    val eqIdx = opt.indexOf('=')
                    if (eqIdx > 0) {
                        val key = opt.substring(0, eqIdx).trim().lowercase(Locale.ROOT)
                        val value = opt.substring(eqIdx + 1).trim()
                        if (value.isNotEmpty()) {
                            when (key) {
                                "http-user-agent" -> pendingUserAgent = value
                                "http-referrer", "http-referer" -> pendingHeaders["Referer"] = value
                                "http-origin" -> pendingHeaders["Origin"] = value
                                "http-cookie" -> pendingHeaders["Cookie"] = value
                            }
                        }
                    }
                }
                line.startsWith("#") -> {
                    continue
                }
                else -> {
                    val resolvedUrl = resolveAgainstBase(line, baseUri)
                    val validation = validateStreamUrl(resolvedUrl)
                    if (validation.isValid && validation.protocol != StreamProtocol.M3U) {
                        val title = pendingTitle?.takeIf { it.isNotBlank() }
                            ?: deriveTitleFromUrl(validation.normalizedUrl)
                        entries.add(
                            ParsedM3uEntry(
                                url = validation.normalizedUrl,
                                title = title,
                                groupTitle = pendingGroup,
                                isLive = pendingIsLive || validation.protocol == StreamProtocol.RTSP,
                                userAgent = pendingUserAgent,
                                headers = pendingHeaders.toMap(),
                                protocol = validation.protocol,
                                epgChannelId = pendingEpgChannelId,
                                logoUrl = pendingLogoUrl
                            )
                        )
                    }
                    pendingTitle = null
                    pendingGroup = null
                    pendingIsLive = false
                    pendingUserAgent = null
                    pendingEpgChannelId = null
                    pendingLogoUrl = null
                    pendingHeaders.clear()
                }
            }
        }
        return entries
    }

    private fun resolveAgainstBase(candidate: String, baseUri: URI?): String {
        val trimmed = candidate.trim()
        if (trimmed.contains("://") || baseUri == null) return trimmed
        return try {
            baseUri.resolve(trimmed).toString()
        } catch (_: Exception) {
            trimmed
        }
    }

    private fun findUnquotedComma(text: String): Int {
        var inQuotes = false
        for (i in text.indices) {
            val ch = text[i]
            if (ch == '"') inQuotes = !inQuotes
            else if (ch == ',' && !inQuotes) return i
        }
        return -1
    }

    fun computeStreamRetryDelayMs(attempt: Int): Long {
        if (attempt <= 0) return BASE_RETRY_DELAY_MS
        val multiplier = 2.0.pow((attempt - 1).coerceAtMost(4))
        return (BASE_RETRY_DELAY_MS * multiplier).toLong().coerceAtMost(MAX_RETRY_DELAY_MS)
    }

    fun isBehindLiveEdge(
        isLive: Boolean,
        durationMs: Long,
        positionMs: Long,
        thresholdMs: Long = LIVE_EDGE_THRESHOLD_MS
    ): Boolean {
        if (!isLive || durationMs <= 0L) return false
        return (durationMs - positionMs) > thresholdMs
    }

    fun shouldAutoRetryStreamError(isNetworkStream: Boolean, attempt: Int): Boolean {
        return isNetworkStream && attempt < MAX_AUTO_RETRIES
    }

    fun isStreamVideoId(videoId: String): Boolean = videoId.startsWith("stream_")

    fun streamIdFromVideoId(videoId: String): String = videoId.removePrefix("stream_")
}
