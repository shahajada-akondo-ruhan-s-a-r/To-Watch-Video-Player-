package com.example.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import java.util.Locale

const val INTRO_SKIP_FORWARD_MS = 85_000L

enum class GestureLockMode(val storedValue: String) {
    FULL("FULL"),
    GESTURES_ONLY("GESTURES_ONLY");

    fun toggled(): GestureLockMode = if (this == FULL) GESTURES_ONLY else FULL

    companion object {
        fun fromStored(value: String?): GestureLockMode =
            entries.firstOrNull { it.storedValue.equals(value?.trim(), ignoreCase = true) } ?: FULL
    }
}

data class AbLoopState(
    val startMs: Long? = null,
    val endMs: Long? = null
) {
    val isActive: Boolean get() = startMs != null && endMs != null && endMs > startMs
    val isAwaitingB: Boolean get() = startMs != null && endMs == null

    fun resolveLoopSeekTarget(positionMs: Long): Long? {
        val a = startMs ?: return null
        val b = endMs ?: return null
        if (b <= a) return null
        return if (positionMs >= b) a else null
    }

    fun step(currentPositionMs: Long, durationMs: Long): AbLoopState {
        val (nextA, nextB) = ToWatchPlayerManager.computeNextAbLoopStep(
            currentStartMs = startMs,
            currentEndMs = endMs,
            currentPositionMs = currentPositionMs,
            durationMs = durationMs
        )
        return AbLoopState(nextA, nextB)
    }

    fun normalizedProgressRange(durationMs: Long): Pair<Float, Float>? {
        if (durationMs <= 0L) return null
        val a = startMs ?: return null
        val b = endMs ?: return null
        if (b <= a) return null
        return (a.toFloat() / durationMs).coerceIn(0f, 1f) to
            (b.toFloat() / durationMs).coerceIn(0f, 1f)
    }
}

data class VideoPlaybackProfile(
    val speed: Float = 1.0f,
    val audioTrackId: String? = null,
    val audioLanguage: String? = null,
    val resizeModeName: String = "FIT",
    val updatedAtMs: Long = 0L
) {
    fun isDefault(): Boolean =
        kotlin.math.abs(speed - 1.0f) < 0.01f &&
            audioTrackId.isNullOrBlank() &&
            audioLanguage.isNullOrBlank() &&
            resizeModeName.equals("FIT", ignoreCase = true)
}

object VideoPlaybackProfileStore {
    private const val MAX_STORED_PROFILES = 200

    fun parseAll(jsonText: String?): Map<String, VideoPlaybackProfile> {
        if (jsonText.isNullOrBlank()) return emptyMap()
        return try {
            val root = JSONObject(jsonText)
            val result = LinkedHashMap<String, VideoPlaybackProfile>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val obj = root.optJSONObject(id) ?: continue
                val speed = obj.optDouble("speed", 1.0).toFloat().coerceIn(0.25f, 4.0f)
                val audioId = obj.optString("audioTrackId", "").trim().takeIf { it.isNotEmpty() }
                val audioLang = obj.optString("audioLanguage", "").trim().takeIf { it.isNotEmpty() }
                val resize = obj.optString("resizeMode", "FIT").trim().ifEmpty { "FIT" }
                val updated = obj.optLong("updatedAt", 0L)
                result[id] = VideoPlaybackProfile(
                    speed = speed,
                    audioTrackId = audioId,
                    audioLanguage = audioLang,
                    resizeModeName = resize,
                    updatedAtMs = updated
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun serializeAll(profiles: Map<String, VideoPlaybackProfile>): String {
        if (profiles.isEmpty()) return "{}"
        val trimmed = if (profiles.size > MAX_STORED_PROFILES) {
            profiles.entries
                .sortedByDescending { it.value.updatedAtMs }
                .take(MAX_STORED_PROFILES)
                .associate { it.key to it.value }
        } else profiles
        val root = JSONObject()
        trimmed.forEach { (id, p) ->
            val obj = JSONObject()
            obj.put("speed", p.speed.toDouble())
            if (!p.audioTrackId.isNullOrBlank()) obj.put("audioTrackId", p.audioTrackId)
            if (!p.audioLanguage.isNullOrBlank()) obj.put("audioLanguage", p.audioLanguage)
            obj.put("resizeMode", p.resizeModeName)
            obj.put("updatedAt", p.updatedAtMs)
            root.put(id, obj)
        }
        return root.toString()
    }

    fun upsert(
        currentJson: String?,
        videoId: String,
        profile: VideoPlaybackProfile
    ): String {
        if (videoId.isBlank()) return currentJson ?: "{}"
        val map = parseAll(currentJson).toMutableMap()
        if (profile.isDefault()) {
            map.remove(videoId)
        } else {
            map[videoId] = profile.copy(updatedAtMs = if (profile.updatedAtMs > 0L) profile.updatedAtMs else System.currentTimeMillis())
        }
        return serializeAll(map)
    }
}

enum class StreamHealthStatus {
    UNKNOWN,
    CHECKING,
    HEALTHY,
    UNREACHABLE
}

data class StreamHealthResult(
    val status: StreamHealthStatus = StreamHealthStatus.UNKNOWN,
    val latencyMs: Long = 0L,
    val httpCode: Int = 0,
    val checkedAtMs: Long = 0L
)

object StreamHealthChecker {
    private const val CONNECT_TIMEOUT_MS = 4_500
    private const val READ_TIMEOUT_MS = 4_500

    fun classifyHttpCode(code: Int): StreamHealthStatus = when (code) {
        in 200..399, 405, 401, 403 -> StreamHealthStatus.HEALTHY
        else -> StreamHealthStatus.UNREACHABLE
    }

    suspend fun pingStream(
        rawUrl: String,
        headers: Map<String, String> = emptyMap(),
        userAgent: String? = null
    ): StreamHealthResult = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val startMs = System.currentTimeMillis()
        if (trimmed.isEmpty()) {
            return@withContext StreamHealthResult(StreamHealthStatus.UNREACHABLE, 0L, 0, startMs)
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return@withContext StreamHealthResult(StreamHealthStatus.UNREACHABLE, 0L, 0, startMs)
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (scheme == "rtsp" || scheme == "rtsps") {
            val host = uri.host ?: return@withContext StreamHealthResult(StreamHealthStatus.UNREACHABLE, 0L, 0, startMs)
            val port = if (uri.port > 0) uri.port else if (scheme == "rtsps") 322 else 554
            return@withContext try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                }
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                StreamHealthResult(StreamHealthStatus.HEALTHY, latency, 200, System.currentTimeMillis())
            } catch (_: Exception) {
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                StreamHealthResult(StreamHealthStatus.UNREACHABLE, latency, 0, System.currentTimeMillis())
            }
        }
        if (scheme != "http" && scheme != "https") {
            return@withContext StreamHealthResult(StreamHealthStatus.UNREACHABLE, 0L, 0, startMs)
        }

        val merged = NetworkStreamUtils.mergeUserAgentAndHeaders(userAgent, headers)
        fun attempt(method: String, withRange: Boolean): Int {
            var conn: HttpURLConnection? = null
            return try {
                conn = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                    if (withRange) setRequestProperty("Range", "bytes=0-1")
                    merged.forEach { (k, v) -> setRequestProperty(k, v) }
                    if (merged.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                        setRequestProperty("User-Agent", "ToWatch/0.0.11 (Android)")
                    }
                }
                conn.responseCode
            } catch (_: Exception) {
                -1
            } finally {
                runCatching { conn?.disconnect() }
            }
        }

        val headCode = attempt("HEAD", withRange = false)
        val finalCode = if (headCode == -1 || headCode == 405 || headCode == 400 || headCode == 501) {
            attempt("GET", withRange = true)
        } else headCode

        val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val status = if (finalCode > 0) classifyHttpCode(finalCode) else StreamHealthStatus.UNREACHABLE
        StreamHealthResult(
            status = status,
            latencyMs = latency,
            httpCode = finalCode.coerceAtLeast(0),
            checkedAtMs = System.currentTimeMillis()
        )
    }
}

data class EpgNowNextSummary(
    val now: ParsedEpgProgramme?,
    val next: ParsedEpgProgramme?,
    val upcoming: List<ParsedEpgProgramme>,
    val progressFraction: Float
)

object EpgNowNextResolver {
    fun resolve(
        programmes: List<ParsedEpgProgramme>,
        nowMs: Long,
        maxUpcoming: Int = 8
    ): EpgNowNextSummary {
        if (programmes.isEmpty()) {
            return EpgNowNextSummary(null, null, emptyList(), 0f)
        }
        val sorted = programmes.sortedBy { it.startMs }
        val nowProg = sorted.firstOrNull { nowMs in it.startMs until it.stopMs }
        val nextBoundary = nowProg?.stopMs ?: nowMs
        val upcoming = sorted
            .filter { it.startMs >= nextBoundary && it != nowProg }
            .take(maxUpcoming)
        val progress = if (nowProg != null && nowProg.stopMs > nowProg.startMs) {
            ((nowMs - nowProg.startMs).toFloat() / (nowProg.stopMs - nowProg.startMs).toFloat()).coerceIn(0f, 1f)
        } else 0f
        return EpgNowNextSummary(
            now = nowProg,
            next = upcoming.firstOrNull(),
            upcoming = upcoming,
            progressFraction = progress
        )
    }
}
