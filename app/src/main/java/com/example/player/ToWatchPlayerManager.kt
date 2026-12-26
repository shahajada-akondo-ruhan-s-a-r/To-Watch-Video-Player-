package com.example.player

import android.app.PendingIntent
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.runtime.Immutable
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.MainActivity
import com.example.R
import com.example.data.database.entities.NetworkStreamEntity
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.widget.ToWatchMiniPlayerWidgetProvider
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

@Immutable
data class AudioTrackInfo(
    val groupIndex: Int,
    val trackIndex: Int,
    val id: String,
    val label: String,
    val language: String,
    val channelCount: Int,
    val isSelected: Boolean
)

@Immutable
data class SubtitleTrackInfo(
    val groupIndex: Int,
    val trackIndex: Int,
    val id: String,
    val label: String,
    val language: String,
    val isSelected: Boolean
)

enum class ResizeMode(val value: Int, val label: String) {
    FIT(AspectRatioFrameLayout.RESIZE_MODE_FIT, "Fit"),
    FILL(AspectRatioFrameLayout.RESIZE_MODE_FILL, "Fill"),
    ZOOM(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, "Crop / Zoom"),
    FIXED_WIDTH(AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH, "Fixed Width"),
    FIXED_HEIGHT(AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT, "Fixed Height")
}

@Immutable
data class VideoQualityOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val id: String,
    val width: Int,
    val height: Int,
    val bitrateBps: Int,
    val label: String,
    val isSelected: Boolean
)

enum class SignalQuality(val label: String) {
    GOOD("Good"),
    FAIR("Fair"),
    POOR("Poor")
}

@Immutable
data class PlayerStatsSnapshot(
    val videoCodec: String = "—",
    val audioCodec: String = "—",
    val resolution: String = "—",
    val fps: Float = 0f,
    val renderedFps: Float = 0f,
    val videoBitrateBps: Int = 0,
    val audioBitrateBps: Int = 0,
    val audioSampleRateHz: Int = 0,
    val audioChannelCount: Int = 0,
    val demuxBitrateBps: Int = 0,
    val inputBitrateBps: Int = 0,
    val containerBitrateBps: Int = 0,
    val networkBandwidthBps: Int = 0,
    val videoColorSpace: String = "—",
    val droppedFrames: Int = 0,
    val activeVideoDecoder: String = "—",
    val isSoftwareDecoder: Boolean = false,
    val bufferAheadSec: Float = 0f,
    val protocol: String = "LOCAL",
    val isLive: Boolean = false,
    val signalQuality: SignalQuality = SignalQuality.GOOD
)

object StatsTelemetryFormatter {
    fun formatBitrate(bps: Int): String = when {
        bps >= 1_000_000 -> String.format(Locale.US, "%.2f Mbps", bps / 1_000_000f)
        bps >= 1_000 -> String.format(Locale.US, "%d kbps", bps / 1_000)
        bps > 0 -> "$bps bps"
        else -> "—"
    }

    fun computeContainerBitrateBps(fileSizeBytes: Long, durationMs: Long): Int {
        if (fileSizeBytes <= 0L || durationMs <= 0L) return 0
        val bits = fileSizeBytes.toDouble() * 8.0
        val seconds = durationMs.toDouble() / 1000.0
        return (bits / seconds).toLong().coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    }

    fun resolveInputBitrateBps(
        videoBitrateBps: Int,
        audioBitrateBps: Int,
        demuxBitrateBps: Int,
        containerBitrateBps: Int
    ): Int {
        val combinedTracks = videoBitrateBps.coerceAtLeast(0) + audioBitrateBps.coerceAtLeast(0)
        return when {
            demuxBitrateBps > 0 -> demuxBitrateBps
            combinedTracks > 0 -> combinedTracks
            containerBitrateBps > 0 -> containerBitrateBps
            else -> 0
        }
    }
}

@Immutable
data class PlayerUiState(
    val currentVideo: VideoEntity? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isEnded: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val volume: Float = 1.0f,
    val resizeMode: ResizeMode = ResizeMode.FIT,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val isLocked: Boolean = false,
    val isAudioOnly: Boolean = false,
    val sleepTimerMinutesRemaining: Int = 0,
    val sleepTimerSecondsRemaining: Int = 0,
    val sleepTimerModeEndOfVideo: Boolean = false,
    val abLoopStartMs: Long? = null,
    val abLoopEndMs: Long? = null,
    val availableAudioTracks: List<AudioTrackInfo> = emptyList(),
    val availableSubtitleTracks: List<SubtitleTrackInfo> = emptyList(),
    val isSubtitlesEnabled: Boolean = true,
    val subtitleDelayMs: Long = 0L,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val queueItems: List<VideoEntity> = emptyList(),
    val currentQueueIndex: Int = 0,
    val isPreparingVaultVideo: Boolean = false,
    val autoPlayNextEnabled: Boolean = true,
    val isUpNextCountdownActive: Boolean = false,
    val upNextSecondsRemaining: Int = 0,
    val upNextVideo: VideoEntity? = null,
    val is360ModeEnabled: Boolean = false,
    val is360GyroEnabled: Boolean = true,
    val lastSelectedSubtitleTrackId: String? = null,
    val hasExternalSubtitleLoaded: Boolean = false,
    val externalSubtitleName: String? = null,
    val notifyPlaybackControlsEnabled: Boolean = true,
    val errorMessage: String? = null,
    val isNetworkStream: Boolean = false,
    val isLiveStream: Boolean = false,
    val isBehindLiveEdge: Boolean = false,
    val streamProtocol: StreamProtocol = StreamProtocol.UNKNOWN,
    val retryAttempt: Int = 0,
    val isRetryingStream: Boolean = false,
    val streamErrorDetail: String? = null,
    val videoQualityOptions: List<VideoQualityOption> = emptyList(),
    val selectedQualityId: String? = null,
    val decoderMode: String = "auto", // auto, hw, sw
    val signalQuality: SignalQuality = SignalQuality.GOOD,
    val bufferAheadSec: Float = 0f,
    val measuredBitrateBps: Int = 0,
    val showStatsOverlay: Boolean = false,
    val statsSnapshot: PlayerStatsSnapshot = PlayerStatsSnapshot(),
    val videoFilter: VideoFilterSpec = VideoFilterSpec.DEFAULT,
    val secondarySubtitleName: String? = null,
    val secondarySubtitleCues: List<SubtitleUtils.SubtitleCue> = emptyList(),
    val secondarySubtitleDelayMs: Long = 0L,
    val decoderStatusMessage: String? = null
)

@Immutable
data class PlaybackProgressState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L
)

@OptIn(UnstableApi::class)
class ToWatchPlayerManager private constructor(context: Context) {

    private val appContext: Context = context.applicationContext

    companion object {
        @Volatile
        private var INSTANCE: ToWatchPlayerManager? = null

        fun getInstance(context: Context): ToWatchPlayerManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ToWatchPlayerManager(context.applicationContext).also { INSTANCE = it }
            }
        }

        var activeMediaSession: MediaSession? = null
            private set

        const val MIN_RESUME_SAVE_THRESHOLD_MS = 1_000L
        const val COMPLETION_FRACTION = 0.95

        /**
         * Returns the millisecond offset to resume from when opening a video,
         * or 0L if auto-resume is disabled or the video was already completed (>= 95%).
         */
        fun computeSanitizedResumePosition(
            savedPositionMs: Long,
            durationMs: Long,
            autoResume: Boolean
        ): Long {
            if (!autoResume || savedPositionMs < MIN_RESUME_SAVE_THRESHOLD_MS) return 0L
            if (durationMs > 0L && savedPositionMs >= (durationMs * COMPLETION_FRACTION).toLong()) {
                return 0L
            }
            return savedPositionMs
        }

        /**
         * Normalizes playback position before writing to Room DB:
         * - Completed (>= 95% or STATE_ENDED) -> returns 0L to clear from Continue Watching
         * - Partially watched (>= 1s) -> returns exact positionMs
         * - Sub-1s accidental tap -> returns null (skip DB write)
         */
        fun normalizeProgressForPersistence(
            positionMs: Long,
            durationMs: Long,
            isEnded: Boolean
        ): Long? {
            if (isEnded) return 0L
            val safePos = positionMs.coerceAtLeast(0L)
            if (durationMs > 0L && safePos >= (durationMs * COMPLETION_FRACTION).toLong()) {
                return 0L
            }
            if (safePos < MIN_RESUME_SAVE_THRESHOLD_MS) return null
            return safePos
        }

        const val CMD_SESSION_REWIND = "com.towatch.videoplayer.SESSION_REWIND_10"
        const val CMD_SESSION_FORWARD = "com.towatch.videoplayer.SESSION_FORWARD_10"
        const val CMD_SESSION_STOP = "com.towatch.videoplayer.SESSION_STOP"

        /**
         * In Video Mode (!isAudioOnly), playback pauses when exiting PlayerScreen or leaving the
         * app to background unless actively inside PiP or the user opted into Background Playback.
         * Private Vault videos always pause & lock when leaving the foreground outside PiP.
         */
        fun shouldPausePlayback(
            isAudioOnly: Boolean,
            isInPipMode: Boolean,
            backgroundPlaybackEnabled: Boolean = false,
            isPrivateVideo: Boolean = false
        ): Boolean {
            if (isPrivateVideo && !isInPipMode) return true
            return !isAudioOnly && !isInPipMode && !backgroundPlaybackEnabled
        }

        /**
         * Formats remaining sleep timer seconds as `mm:ss` (or `h:mm:ss` if >= 1 hour).
         */
        fun formatSleepTimerCountdown(secondsRemaining: Int): String {
            val safe = secondsRemaining.coerceAtLeast(0)
            val hrs = safe / 3600
            val mins = (safe % 3600) / 60
            val secs = safe % 60
            return if (hrs > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
            } else {
                String.format(Locale.US, "%02d:%02d", mins, secs)
            }
        }

        /**
         * Computes the next A-B loop state pair (startMs, endMs) when cycling:
         * none -> set A at currentPos -> set B at currentPos (if >= A + 500ms) -> clear.
         */
        fun computeNextAbLoopStep(
            currentStartMs: Long?,
            currentEndMs: Long?,
            currentPositionMs: Long,
            durationMs: Long
        ): Pair<Long?, Long?> {
            val safePos = currentPositionMs.coerceAtLeast(0L)
            val clampedPos = if (durationMs > 0L) safePos.coerceAtMost(durationMs) else safePos
            return when {
                currentStartMs == null -> clampedPos to null
                currentEndMs == null -> {
                    val minEnd = currentStartMs + 500L
                    val effectiveEnd = clampedPos.coerceAtLeast(minEnd)
                        .let { if (durationMs > 0L) it.coerceAtMost(durationMs) else it }
                    if (effectiveEnd <= currentStartMs) {
                        null to null
                    } else {
                        currentStartMs to effectiveEnd
                    }
                }
                else -> null to null
            }
        }
    }

    private val scope = CoroutineScope(
        Dispatchers.Main +
            SupervisorJob() +
            CoroutineExceptionHandler { _, _ -> }
    )
    private var progressJob: Job? = null
    private var statsLoopJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var upNextCountdownJob: Job? = null

    val equalizerController = EqualizerController()
    @Volatile
    private var preferredVolumeBoostEnabled: Boolean = false
    @Volatile
    private var preferredVolumeBoostPercent: Int = 135
    val smartThumbnailManager = SmartThumbnailManager.getInstance(appContext)
    private val fallbackRepository by lazy { MediaRepository(appContext) }

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _progressState = MutableStateFlow(PlaybackProgressState())
    val progressState: StateFlow<PlaybackProgressState> = _progressState.asStateFlow()

    var onSavePositionRequest: ((videoId: String, positionMs: Long, durationMs: Long, isEnded: Boolean) -> Unit)? = null
    var onVideoPlaybackStarted: ((videoId: String) -> Unit)? = null
    var onPrepareVaultVideo: (suspend (VideoEntity) -> VideoEntity?)? = null

    private var queueSwitchJob: Job? = null
    private var vaultPrepareToken = 0L
    private var serviceControllerStarted = false
    private var activeMediaController: MediaController? = null

    private val suppressionLock = Any()
    private val suppressedSaveVideoIds = mutableSetOf<String>()

    // Playlist queue
    private val queue = mutableListOf<VideoEntity>()
    private var queueIndex = 0
    var rememberedBrightnessLevel: Float? = null

    private var externalSubtitleVideoId: String? = null
    private var externalSubtitleSourceUri: Uri? = null
    private var externalSubtitleRawText: String? = null
    private var externalSubtitleMimeType: String = MimeTypes.APPLICATION_SUBRIP
    private var externalSubtitleDisplayName: String? = null
    private var subtitleShiftJob: Job? = null

    private var streamRetryJob: Job? = null
    private var activeStreamUserAgent: String? = null
    private var activeStreamHeaders: Map<String, String> = emptyMap()
    private var activeStreamForceLive: Boolean = false
    private val streamMetadataByVideoId = java.util.concurrent.ConcurrentHashMap<String, StreamQueueMeta>()

    private data class StreamQueueMeta(
        val userAgent: String?,
        val headers: Map<String, String>,
        val isLive: Boolean
    )

    @Volatile
    private var activeDecoderMode: String = "auto"
    @Volatile
    private var decoderFallbackTriedForVideoId: String? = null
    @Volatile
    private var activeVideoDecoderName: String = "—"

    var playbackMemoryLookup: ((String) -> VideoMemoryEntry?)? = null
    var onPlaybackMemoryChanged: ((String, VideoMemoryEntry) -> Unit)? = null
    private var pendingAudioRestoreEntry: VideoMemoryEntry? = null
    private var audioRestoreAppliedForVideoId: String? = null
    @Volatile
    private var droppedVideoFramesCount: Int = 0
    @Volatile
    private var measuredVideoBitrateBps: Int = 0
    @Volatile
    private var measuredNetworkBandwidthBps: Int = 0
    @Volatile
    private var probedContainerBitrateBps: Int = 0
    @Volatile
    private var lastLoadedVideoBitrateBps: Int = 0
    @Volatile
    private var lastLoadedAudioBitrateBps: Int = 0
    @Volatile
    private var demuxSampleLock = Any()
    private val demuxSamples = ArrayDeque<Pair<Long, Long>>()
    private var activeVideoCounters: DecoderCounters? = null
    private var lastRenderedFramesSample: Int = 0
    private var lastRenderedSampleTimeMs: Long = 0L
    @Volatile
    private var smoothedRenderedFps: Float = 0f
    private var containerProbeJob: Job? = null

    private val streamHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val dynamicDecoderSelector = MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
        val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecure, requiresTunneling)
        if (!mimeType.startsWith("video/") || all.isEmpty()) return@MediaCodecSelector all
        when (activeDecoderMode) {
            "sw" -> {
                val swOnly = all.filter { isSoftwareCodecName(it.name) }
                if (swOnly.isNotEmpty()) swOnly else all
            }
            "hw" -> {
                val hwOnly = all.filterNot { isSoftwareCodecName(it.name) }
                if (hwOnly.isNotEmpty()) hwOnly else all
            }
            else -> all
        }
    }

    private fun isSoftwareCodecName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.startsWith("omx.google.") ||
            lower.startsWith("c2.android.") ||
            lower.contains(".sw.") ||
            lower.contains("ffmpeg")
    }

    private val statsAnalyticsListener = object : AnalyticsListener {
        override fun onVideoEnabled(
            eventTime: AnalyticsListener.EventTime,
            decoderCounters: DecoderCounters
        ) {
            activeVideoCounters = decoderCounters
            lastRenderedFramesSample = decoderCounters.renderedOutputBufferCount
            lastRenderedSampleTimeMs = android.os.SystemClock.elapsedRealtime()
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            activeVideoDecoderName = decoderName
        }

        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
        ) {
            val br = listOf(format.bitrate, format.peakBitrate, format.averageBitrate).firstOrNull { it > 0 } ?: 0
            if (br > 0) lastLoadedVideoBitrateBps = br
        }

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
        ) {
            val br = listOf(format.bitrate, format.peakBitrate, format.averageBitrate).firstOrNull { it > 0 } ?: 0
            if (br > 0) lastLoadedAudioBitrateBps = br
        }

        override fun onDroppedVideoFrames(
            eventTime: AnalyticsListener.EventTime,
            droppedFrames: Int,
            elapsedMs: Long
        ) {
            droppedVideoFramesCount += droppedFrames.coerceAtLeast(0)
        }

        override fun onLoadCompleted(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData
        ) {
            if (loadEventInfo.bytesLoaded > 0L) {
                val now = android.os.SystemClock.elapsedRealtime()
                synchronized(demuxSampleLock) {
                    demuxSamples.addLast(now to loadEventInfo.bytesLoaded)
                    val cutoff = now - 3_500L
                    while (demuxSamples.isNotEmpty() && demuxSamples.first().first < cutoff) {
                        demuxSamples.removeFirst()
                    }
                }
            }
            val fmt = mediaLoadData.trackFormat
            if (fmt != null) {
                val br = listOf(fmt.bitrate, fmt.peakBitrate, fmt.averageBitrate).firstOrNull { it > 0 } ?: 0
                if (br > 0) {
                    if (mediaLoadData.trackType == C.TRACK_TYPE_VIDEO) {
                        lastLoadedVideoBitrateBps = br
                    } else if (mediaLoadData.trackType == C.TRACK_TYPE_AUDIO) {
                        lastLoadedAudioBitrateBps = br
                    }
                }
            }
        }

        override fun onBandwidthEstimate(
            eventTime: AnalyticsListener.EventTime,
            totalLoadTimeMs: Int,
            totalBytesLoaded: Long,
            bitrateEstimate: Long
        ) {
            if (bitrateEstimate > 0L) {
                val clamped = bitrateEstimate.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                measuredNetworkBandwidthBps = clamped
                measuredVideoBitrateBps = clamped
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
            if (isPlaying) {
                startProgressTracker()
            } else {
                stopProgressTracker()
                val vid = _uiState.value.currentVideo?.id
                if (vid != null) {
                    dispatchPositionSave(
                        vid,
                        exoPlayer.currentPosition.coerceAtLeast(0L),
                        exoPlayer.duration.coerceAtLeast(0L),
                        exoPlayer.playbackState == Player.STATE_ENDED
                    )
                }
            }
            ToWatchMiniPlayerWidgetProvider.notifyStateChanged(appContext)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val isBuffering = playbackState == Player.STATE_BUFFERING
            val isEnded = playbackState == Player.STATE_ENDED
            val isReady = playbackState == Player.STATE_READY
            val duration = exoPlayer.duration.coerceAtLeast(0L)
            val currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val detectedLive = exoPlayer.isCurrentMediaItemLive || activeStreamForceLive
            val behindEdge = NetworkStreamUtils.isBehindLiveEdge(
                isLive = detectedLive,
                durationMs = duration,
                positionMs = currentPos
            )

            if (isReady && (_uiState.value.isRetryingStream || _uiState.value.retryAttempt > 0 || _uiState.value.streamErrorDetail != null)) {
                streamRetryJob?.cancel()
                streamRetryJob = null
                _uiState.value = _uiState.value.copy(
                    isRetryingStream = false,
                    retryAttempt = 0,
                    streamErrorDetail = null,
                    errorMessage = null
                )
            }

            _uiState.value = _uiState.value.copy(
                isBuffering = isBuffering,
                isEnded = isEnded,
                durationMs = if (detectedLive && duration <= 0L) 0L else duration,
                isLiveStream = detectedLive,
                isBehindLiveEdge = behindEdge
            )
            _progressState.value = _progressState.value.copy(
                positionMs = currentPos,
                durationMs = duration.takeIf { it > 0L } ?: _uiState.value.currentVideo?.duration ?: 0L,
                bufferedPositionMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            )

            if (isEnded) {
                val state = _uiState.value
                if (state.isLiveStream) {
                    scheduleStreamRetryIfEligible("Live stream interrupted")
                    return
                }
                state.currentVideo?.id?.let { vid ->
                    dispatchPositionSave(vid, duration, duration, true)
                }
                if (state.sleepTimerModeEndOfVideo) {
                    exoPlayer.pause()
                    _uiState.value = state.copy(
                        sleepTimerModeEndOfVideo = false,
                        sleepTimerMinutesRemaining = 0,
                        sleepTimerSecondsRemaining = 0
                    )
                    return
                }
                val nextVideo = peekNextInQueue()
                if (state.autoPlayNextEnabled && nextVideo != null) {
                    if (state.isAudioOnly) {
                        playNextInQueue()
                    } else {
                        startUpNextCountdown(nextVideo)
                    }
                } else if (exoPlayer.repeatMode == Player.REPEAT_MODE_ALL && queue.isNotEmpty()) {
                    if (state.autoPlayNextEnabled) {
                        playQueueIndexInternal(0)
                    }
                }
            } else {
                if (upNextCountdownJob?.isActive == true) {
                    cancelUpNextCountdownInternal()
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            extractTracks(tracks)
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (audioSessionId > 0) {
                try {
                    equalizerController.attachAudioSession(audioSessionId)
                    equalizerController.syncVolumeBoostPreference(
                        enabled = preferredVolumeBoostEnabled,
                        preferredPercent = preferredVolumeBoostPercent
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val currentVideo = _uiState.value.currentVideo
            if (currentVideo != null &&
                activeDecoderMode != "auto" &&
                decoderFallbackTriedForVideoId != currentVideo.id &&
                SubtitleSyncHelper.isDecoderPlaybackError(error.errorCode)
            ) {
                decoderFallbackTriedForVideoId = currentVideo.id
                activeDecoderMode = "auto"
                val pos = if (_uiState.value.isLiveStream) C.TIME_UNSET else exoPlayer.currentPosition.coerceAtLeast(0L)
                _uiState.value = _uiState.value.copy(
                    decoderMode = "auto",
                    decoderStatusMessage = "Switched to Auto decoder for compatibility"
                )
                runCatching {
                    exoPlayer.stop()
                    if (_uiState.value.isNetworkStream) {
                        prepareAndPlayNetworkSource(
                            video = currentVideo,
                            startPositionMs = pos,
                            userAgent = activeStreamUserAgent,
                            headers = activeStreamHeaders
                        )
                    } else {
                        exoPlayer.currentMediaItem?.let { item ->
                            exoPlayer.setMediaItem(item, pos.coerceAtLeast(0L))
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                        }
                    }
                }
                return
            }
            val detail = error.cause?.localizedMessage?.takeIf { it.isNotBlank() }
                ?: error.localizedMessage
                ?: error.errorCodeName
            if (_uiState.value.isNetworkStream && scheduleStreamRetryIfEligible(detail)) {
                return
            }
            _uiState.value = _uiState.value.copy(
                isRetryingStream = false,
                isBuffering = false,
                errorMessage = "Playback Error: $detail",
                streamErrorDetail = detail
            )
        }
    }

    private fun scheduleStreamRetryIfEligible(detail: String): Boolean {
        val state = _uiState.value
        val video = state.currentVideo ?: return false
        if (!NetworkStreamUtils.shouldAutoRetryStreamError(state.isNetworkStream, state.retryAttempt)) {
            return false
        }
        val nextAttempt = state.retryAttempt + 1
        val delayMs = NetworkStreamUtils.computeStreamRetryDelayMs(nextAttempt)
        streamRetryJob?.cancel()
        _uiState.value = state.copy(
            retryAttempt = nextAttempt,
            isRetryingStream = true,
            isBuffering = true,
            errorMessage = null,
            streamErrorDetail = detail
        )
        streamRetryJob = scope.launch {
            delay(delayMs)
            if (_uiState.value.currentVideo?.id == video.id) {
                val resumePos = if (_uiState.value.isLiveStream) C.TIME_UNSET else exoPlayer.currentPosition.coerceAtLeast(0L)
                prepareAndPlayNetworkSource(
                    video = video,
                    startPositionMs = resumePos,
                    userAgent = activeStreamUserAgent,
                    headers = activeStreamHeaders
                )
            }
        }
        return true
    }

    fun retryCurrentPlayback() {
        val video = _uiState.value.currentVideo ?: return
        streamRetryJob?.cancel()
        streamRetryJob = null
        if (_uiState.value.isNetworkStream) {
            _uiState.value = _uiState.value.copy(
                retryAttempt = 0,
                isRetryingStream = false,
                errorMessage = null,
                streamErrorDetail = null,
                isBuffering = true
            )
            val startPos = if (_uiState.value.isLiveStream) C.TIME_UNSET else exoPlayer.currentPosition.coerceAtLeast(0L)
            prepareAndPlayNetworkSource(
                video = video,
                startPositionMs = startPos,
                userAgent = activeStreamUserAgent,
                headers = activeStreamHeaders
            )
        } else {
            val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
            _uiState.value = _uiState.value.copy(errorMessage = null, streamErrorDetail = null)
            exoPlayer.prepare()
            if (resumePos > 0L) exoPlayer.seekTo(resumePos)
            exoPlayer.play()
        }
    }

    fun jumpToLive() {
        if (!_uiState.value.isLiveStream) return
        try {
            exoPlayer.seekToDefaultPosition()
            exoPlayer.play()
            _uiState.value = _uiState.value.copy(isBehindLiveEdge = false)
        } catch (_: Exception) {}
    }

    val exoPlayer: ExoPlayer by lazy {
        val renderersFactory = DefaultRenderersFactory(appContext)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setMediaCodecSelector(dynamicDecoderSelector)
            .setEnableDecoderFallback(true)

        // Balanced buffers for fast stream startup and resilient rebuffer recovery on flaky Wi-Fi
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 12_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_500
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        ExoPlayer.Builder(appContext, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
            .apply {
                playWhenReady = true
                addListener(playerListener)
                addAnalyticsListener(statsAnalyticsListener)
            }
    }

    init {
        getOrCreateMediaSession()
    }

    fun getOrCreateMediaSession(): MediaSession? {
        if (activeMediaSession == null) {
            try {
                val rewindCmd = SessionCommand(CMD_SESSION_REWIND, Bundle.EMPTY)
                val forwardCmd = SessionCommand(CMD_SESSION_FORWARD, Bundle.EMPTY)
                val stopCmd = SessionCommand(CMD_SESSION_STOP, Bundle.EMPTY)

                val rewindButton = CommandButton.Builder()
                    .setDisplayName("Rewind 10s")
                    .setIconResId(R.drawable.ic_pip_replay_10)
                    .setSessionCommand(rewindCmd)
                    .build()
                val forwardButton = CommandButton.Builder()
                    .setDisplayName("Forward 10s")
                    .setIconResId(R.drawable.ic_pip_forward_10)
                    .setSessionCommand(forwardCmd)
                    .build()
                val stopButton = CommandButton.Builder()
                    .setDisplayName("Close")
                    .setIconResId(R.drawable.ic_pip_close)
                    .setSessionCommand(stopCmd)
                    .build()

                val resumeIntent = Intent(appContext, MainActivity::class.java).apply {
                    action = ToWatchMiniPlayerWidgetProvider.ACTION_RESUME_PLAYBACK
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val sessionActivity = PendingIntent.getActivity(
                    appContext,
                    300,
                    resumeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val callback = object : MediaSession.Callback {
                    override fun onConnect(
                        session: MediaSession,
                        controller: MediaSession.ControllerInfo
                    ): MediaSession.ConnectionResult {
                        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                            .buildUpon()
                            .add(rewindCmd)
                            .add(forwardCmd)
                            .add(stopCmd)
                            .build()
                        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                            .setAvailableSessionCommands(sessionCommands)
                            .build()
                    }

                    override fun onCustomCommand(
                        session: MediaSession,
                        controller: MediaSession.ControllerInfo,
                        customCommand: SessionCommand,
                        args: Bundle
                    ): ListenableFuture<SessionResult> {
                        when (customCommand.customAction) {
                            CMD_SESSION_REWIND -> seekDelta(-10_000L)
                            CMD_SESSION_FORWARD -> seekDelta(10_000L)
                            CMD_SESSION_STOP -> stopAndExitAudioOnly()
                        }
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                }

                activeMediaSession = MediaSession.Builder(appContext, exoPlayer)
                    .setSessionActivity(sessionActivity)
                    .setCallback(callback)
                    .setCustomLayout(listOf(rewindButton, forwardButton, stopButton))
                    .build()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return activeMediaSession
    }

    fun ensureMediaServiceConnected() {
        if (serviceControllerStarted) return
        serviceControllerStarted = true
        try {
            val token = SessionToken(appContext, ComponentName(appContext, ToWatchMediaPlaybackService::class.java))
            val controllerFuture = MediaController.Builder(appContext, token).buildAsync()
            controllerFuture.addListener(
                {
                    try {
                        activeMediaController = controllerFuture.get()
                    } catch (_: Exception) {
                        serviceControllerStarted = false
                    }
                },
                ContextCompat.getMainExecutor(appContext)
            )
        } catch (_: Exception) {
            serviceControllerStarted = false
        }
    }

    fun isVideoSuppressed(videoId: String): Boolean = synchronized(suppressionLock) {
        suppressedSaveVideoIds.contains(videoId)
    }

    fun unsuppressVideo(videoId: String) {
        synchronized(suppressionLock) {
            suppressedSaveVideoIds.remove(videoId)
        }
    }

    fun suppressAndClearIfInactive(videoId: String) {
        synchronized(suppressionLock) {
            suppressedSaveVideoIds.add(videoId)
        }
        val state = _uiState.value
        val matchesCurrent = state.currentVideo?.id == videoId
        if (matchesCurrent && (!state.isAudioOnly || !state.isPlaying)) {
            clearLoadedMediaInternal()
        }
    }

    fun suppressAllAndClearIfInactive(videoIds: Collection<String>) {
        synchronized(suppressionLock) {
            suppressedSaveVideoIds.addAll(videoIds)
            _uiState.value.currentVideo?.id?.let { suppressedSaveVideoIds.add(it) }
            queue.forEach { suppressedSaveVideoIds.add(it.id) }
        }
        val state = _uiState.value
        if (state.currentVideo != null && (!state.isAudioOnly || !state.isPlaying)) {
            clearLoadedMediaInternal()
        }
    }

    private fun cleanupVaultTempFile(video: VideoEntity?) {
        val uri = video?.uri ?: return
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return
        if (parsed.scheme == "file") {
            val path = parsed.path ?: return
            if (path.contains("${File.separator}vault_playback${File.separator}")) {
                runCatching { File(path).delete() }
            }
        }
    }

    private fun cleanupAllVaultPlaybackCache() {
        runCatching {
            File(appContext.cacheDir, "vault_playback").listFiles()?.forEach { it.delete() }
        }
    }

    private fun clearLoadedMediaInternal() {
        vaultPrepareToken++
        queueSwitchJob?.cancel()
        cancelUpNextCountdownInternal()
        stopProgressTracker()
        stopStatsLoop()
        containerProbeJob?.cancel()
        containerProbeJob = null
        sleepTimerJob?.cancel()
        cleanupVaultTempFile(_uiState.value.currentVideo)
        queue.forEach { cleanupVaultTempFile(it) }
        queue.clear()
        queueIndex = 0
        _uiState.value = _uiState.value.copy(
            currentVideo = null,
            isPlaying = false,
            isBuffering = false,
            isPreparingVaultVideo = false,
            isEnded = false,
            currentPositionMs = 0L,
            durationMs = 0L,
            bufferedPositionMs = 0L,
            isAudioOnly = false,
            sleepTimerMinutesRemaining = 0,
            sleepTimerSecondsRemaining = 0,
            sleepTimerModeEndOfVideo = false,
            abLoopStartMs = null,
            abLoopEndMs = null,
            hasNext = false,
            hasPrevious = false,
            queueItems = emptyList(),
            currentQueueIndex = 0,
            isUpNextCountdownActive = false,
            upNextSecondsRemaining = 0,
            upNextVideo = null,
            is360ModeEnabled = false,
            is360GyroEnabled = true,
            lastSelectedSubtitleTrackId = null,
            hasExternalSubtitleLoaded = false,
            externalSubtitleName = null,
            errorMessage = null
        )
        externalSubtitleVideoId = null
        externalSubtitleSourceUri = null
        externalSubtitleRawText = null
        externalSubtitleDisplayName = null
        _progressState.value = PlaybackProgressState()
        try {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        } catch (_: Exception) {}
        cleanupAllVaultPlaybackCache()
        ToWatchMiniPlayerWidgetProvider.notifyStateChanged(appContext)
    }

    fun stopAndClearHiddenPlayback() {
        val current = _uiState.value.currentVideo
        val isPlayingPrivate = current != null && (current.isHidden || current.id.startsWith("vault_"))
        val hasHiddenQueued = queue.any { it.isHidden || it.id.startsWith("vault_") }
        if (isPlayingPrivate || hasHiddenQueued) {
            clearLoadedMediaInternal()
        }
        ToWatchMiniPlayerWidgetProvider.clearHiddenArtwork(appContext)
    }

    private fun dispatchPositionSave(vid: String, posMs: Long, durMs: Long, isEnded: Boolean) {
        if (isVideoSuppressed(vid)) return
        if (_uiState.value.isLiveStream) return
        val customHandler = onSavePositionRequest
        if (customHandler != null) {
            customHandler.invoke(vid, posMs, durMs, isEnded)
        } else {
            val normalized = normalizeProgressForPersistence(posMs, durMs, isEnded) ?: return
            scope.launch(Dispatchers.IO) {
                try {
                    if (!isVideoSuppressed(vid)) {
                        fallbackRepository.updatePlaybackPosition(vid, normalized)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun registerStreamQueueMetadata(streams: List<NetworkStreamEntity>) {
        streamMetadataByVideoId.clear()
        streams.forEach { s ->
            streamMetadataByVideoId["stream_${s.id}"] = StreamQueueMeta(
                userAgent = s.userAgent,
                headers = NetworkStreamUtils.jsonToHeaders(s.headersJson),
                isLive = s.isLive
            )
        }
    }

    fun setQueue(videos: List<VideoEntity>, startIndex: Int = 0) {
        queue.clear()
        queue.addAll(videos)
        queueIndex = startIndex.coerceIn(0, (videos.size - 1).coerceAtLeast(0))
        updateQueueState()
    }

    fun hasNextInQueue(): Boolean = queue.isNotEmpty() && (
        queueIndex < queue.size - 1 || (exoPlayer.repeatMode == Player.REPEAT_MODE_ALL && queue.size > 1)
    )

    fun hasPreviousInQueue(): Boolean = queue.isNotEmpty() && (
        queueIndex > 0 || (exoPlayer.repeatMode == Player.REPEAT_MODE_ALL && queue.size > 1)
    )

    fun peekNextInQueue(): VideoEntity? {
        if (queue.isEmpty()) return null
        val nextIdx = when {
            queueIndex < queue.size - 1 -> queueIndex + 1
            exoPlayer.repeatMode == Player.REPEAT_MODE_ALL && queue.size > 1 -> 0
            else -> return null
        }
        return queue.getOrNull(nextIdx)
    }

    private fun startUpNextCountdown(nextVideo: VideoEntity) {
        upNextCountdownJob?.cancel()
        _uiState.value = _uiState.value.copy(
            isUpNextCountdownActive = true,
            upNextSecondsRemaining = 5,
            upNextVideo = nextVideo
        )
        upNextCountdownJob = scope.launch {
            var remaining = 5
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                _uiState.value = _uiState.value.copy(upNextSecondsRemaining = remaining)
            }
            if (isActive && _uiState.value.isUpNextCountdownActive) {
                _uiState.value = _uiState.value.copy(
                    isUpNextCountdownActive = false,
                    upNextSecondsRemaining = 0,
                    upNextVideo = null
                )
                playNextInQueue()
            }
        }
    }

    private fun cancelUpNextCountdownInternal() {
        upNextCountdownJob?.cancel()
        upNextCountdownJob = null
        if (_uiState.value.isUpNextCountdownActive || _uiState.value.upNextVideo != null) {
            _uiState.value = _uiState.value.copy(
                isUpNextCountdownActive = false,
                upNextSecondsRemaining = 0,
                upNextVideo = null
            )
        }
    }

    fun playUpNextNow() {
        cancelUpNextCountdownInternal()
        playNextInQueue()
    }

    fun cancelUpNextCountdown() {
        cancelUpNextCountdownInternal()
    }

    fun setAutoPlayNextEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(autoPlayNextEnabled = enabled)
        if (!enabled) {
            cancelUpNextCountdownInternal()
        }
    }

    fun set360ModeEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(
            is360ModeEnabled = enabled,
            is360GyroEnabled = if (enabled) _uiState.value.is360GyroEnabled else true
        )
    }

    fun set360GyroEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(is360GyroEnabled = enabled)
    }

    fun syncVolumeBoostPreference(enabled: Boolean, levelPercent: Int) {
        preferredVolumeBoostEnabled = enabled
        preferredVolumeBoostPercent = levelPercent.coerceIn(100, 200)
        equalizerController.syncVolumeBoostPreference(
            enabled = enabled,
            preferredPercent = preferredVolumeBoostPercent
        )
    }

    fun reportPlaybackError(message: String) {
        vaultPrepareToken++
        queueSwitchJob?.cancel()
        cancelUpNextCountdownInternal()
        stopProgressTracker()
        try {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        } catch (_: Exception) {}
        _uiState.value = _uiState.value.copy(
            isPlaying = false,
            isBuffering = false,
            isPreparingVaultVideo = false,
            errorMessage = message
        )
    }

    private fun playQueueIndexInternal(targetIdx: Int) {
        if (targetIdx !in queue.indices) return
        cancelUpNextCountdownInternal()
        val previousVideo = _uiState.value.currentVideo
        queueIndex = targetIdx
        val item = queue[targetIdx]
        val isVaultItem = item.isHidden || item.id.startsWith("vault_") || item.uri.endsWith(".enc", ignoreCase = true)
        val preparer = onPrepareVaultVideo
        queueSwitchJob?.cancel()
        if (previousVideo != null && previousVideo.id != item.id) {
            cleanupVaultTempFile(previousVideo)
        }
        if (isVaultItem && preparer != null) {
            val token = ++vaultPrepareToken
            stopProgressTracker()
            try {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            } catch (_: Exception) {}
            _uiState.value = _uiState.value.copy(
                currentVideo = item,
                isPlaying = false,
                isBuffering = false,
                isPreparingVaultVideo = true,
                isEnded = false,
                currentPositionMs = 0L,
                errorMessage = null
            )
            updateQueueState()
            queueSwitchJob = scope.launch {
                try {
                    val prepared = preparer.invoke(item)
                    if (token != vaultPrepareToken) return@launch
                    if (prepared != null && !prepared.uri.endsWith(".enc", ignoreCase = true)) {
                        val resumePos = if (prepared.playbackPosition > 0L) {
                            computeSanitizedResumePosition(prepared.playbackPosition, prepared.duration, true)
                        } else {
                            0L
                        }
                        playVideo(prepared, resumePos)
                    } else {
                        reportPlaybackError("Unable to decrypt vault video")
                    }
                    updateQueueState()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    if (token == vaultPrepareToken) {
                        reportPlaybackError(e.localizedMessage ?: "Unable to decrypt vault video")
                        updateQueueState()
                    }
                } finally {
                    if (token == vaultPrepareToken && _uiState.value.isPreparingVaultVideo) {
                        _uiState.value = _uiState.value.copy(isPreparingVaultVideo = false)
                    }
                }
            }
        } else if (item.uri.endsWith(".enc", ignoreCase = true)) {
            reportPlaybackError("Unable to play encrypted vault file directly")
            updateQueueState()
        } else if (NetworkStreamUtils.isStreamVideoId(item.id) || streamMetadataByVideoId.containsKey(item.id)) {
            val meta = streamMetadataByVideoId[item.id]
            playNetworkStream(
                video = item,
                userAgent = meta?.userAgent,
                headers = meta?.headers.orEmpty(),
                isLiveHint = meta?.isLive ?: (NetworkStreamUtils.detectStreamProtocol(item.uri) == StreamProtocol.RTSP),
                startPositionMs = if (meta?.isLive == true) 0L else item.playbackPosition
            )
            updateQueueState()
        } else {
            playVideo(item, 0L)
            updateQueueState()
        }
    }

    fun playNextInQueue(): Boolean {
        if (queue.isEmpty()) return false
        val nextIdx = when {
            queueIndex < queue.size - 1 -> queueIndex + 1
            exoPlayer.repeatMode == Player.REPEAT_MODE_ALL && queue.size > 1 -> 0
            else -> return false
        }
        reportCurrentProgressSnapshot()
        playQueueIndexInternal(nextIdx)
        return true
    }

    fun playPreviousInQueue(): Boolean {
        if (queue.isEmpty()) return false
        val prevIdx = when {
            queueIndex > 0 -> queueIndex - 1
            exoPlayer.repeatMode == Player.REPEAT_MODE_ALL && queue.size > 1 -> queue.size - 1
            else -> return false
        }
        reportCurrentProgressSnapshot()
        playQueueIndexInternal(prevIdx)
        return true
    }

    fun playQueueItemAt(index: Int) {
        if (index !in queue.indices) return
        if (index == queueIndex && _uiState.value.currentVideo?.id == queue[index].id) return
        reportCurrentProgressSnapshot()
        playQueueIndexInternal(index)
    }

    fun removeQueueItemAt(index: Int) {
        if (index !in queue.indices || queue.size <= 1) return
        if (index == queueIndex) {
            reportCurrentProgressSnapshot()
            queue.removeAt(index)
            if (queueIndex >= queue.size) {
                queueIndex = queue.size - 1
            }
            playQueueIndexInternal(queueIndex)
        } else {
            queue.removeAt(index)
            if (index < queueIndex) {
                queueIndex = (queueIndex - 1).coerceAtLeast(0)
            }
            updateQueueState()
        }
    }

    private fun reportCurrentProgressSnapshot() {
        val vid = _uiState.value.currentVideo?.id ?: return
        try {
            dispatchPositionSave(
                vid,
                exoPlayer.currentPosition.coerceAtLeast(0L),
                exoPlayer.duration.coerceAtLeast(0L),
                exoPlayer.playbackState == Player.STATE_ENDED
            )
        } catch (_: Exception) {}
    }

    private fun updateQueueState() {
        _uiState.value = _uiState.value.copy(
            hasNext = hasNextInQueue(),
            hasPrevious = hasPreviousInQueue(),
            queueItems = queue.toList(),
            currentQueueIndex = queueIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        )
    }

    fun playVideo(video: VideoEntity, startPositionMs: Long = 0L) {
        cancelUpNextCountdownInternal()
        if (video.uri.endsWith(".enc", ignoreCase = true)) {
            _uiState.value = _uiState.value.copy(currentVideo = video)
            reportPlaybackError("Encrypted vault video must be decrypted before playback")
            return
        }
        val previousVideo = _uiState.value.currentVideo
        if (previousVideo != null && previousVideo.uri != video.uri) {
            cleanupVaultTempFile(previousVideo)
        }
        unsuppressVideo(video.id)
        onVideoPlaybackStarted?.invoke(video.id)
        val safeStart = startPositionMs.coerceAtLeast(0L)
        val isPrivateVideo = video.isHidden || video.id.startsWith("vault_")
        val effectiveAudioOnly = if (isPrivateVideo) false else _uiState.value.isAudioOnly
        val isDifferentVideo = previousVideo?.id != video.id
        if (isDifferentVideo) {
            externalSubtitleVideoId = video.id
            externalSubtitleSourceUri = null
            externalSubtitleRawText = null
            externalSubtitleDisplayName = null
        }
        val isNetworkUrl = NetworkStreamUtils.isStreamVideoId(video.id) ||
            video.uri.startsWith("http://", ignoreCase = true) ||
            video.uri.startsWith("https://", ignoreCase = true) ||
            video.uri.startsWith("rtsp://", ignoreCase = true) ||
            video.uri.startsWith("rtsps://", ignoreCase = true)
        if (!isNetworkUrl) {
            streamRetryJob?.cancel()
            streamRetryJob = null
            activeStreamUserAgent = null
            activeStreamHeaders = emptyMap()
            activeStreamForceLive = false
        }
        val detectedProto = if (isNetworkUrl) NetworkStreamUtils.detectStreamProtocol(video.uri) else StreamProtocol.UNKNOWN

        if (isDifferentVideo) {
            decoderFallbackTriedForVideoId = null
            audioRestoreAppliedForVideoId = null
            val savedMemory = playbackMemoryLookup?.invoke(video.id)
            pendingAudioRestoreEntry = savedMemory?.takeIf {
                !it.audioTrackId.isNullOrBlank() || !it.audioLanguage.isNullOrBlank()
            }
            val restoredSpeed = savedMemory?.speed?.coerceIn(0.25f, 4.0f) ?: _uiState.value.playbackSpeed
            exoPlayer.setPlaybackSpeed(restoredSpeed)
            if (_uiState.value.playbackSpeed != restoredSpeed) {
                _uiState.value = _uiState.value.copy(playbackSpeed = restoredSpeed)
            }
            droppedVideoFramesCount = 0
            activeVideoDecoderName = "—"
            measuredVideoBitrateBps = 0
            measuredNetworkBandwidthBps = 0
            probedContainerBitrateBps = 0
            lastLoadedVideoBitrateBps = 0
            lastLoadedAudioBitrateBps = 0
            smoothedRenderedFps = 0f
            lastRenderedFramesSample = 0
            lastRenderedSampleTimeMs = 0L
            activeVideoCounters = null
            synchronized(demuxSampleLock) { demuxSamples.clear() }
            containerProbeJob?.cancel()
            if (!isNetworkUrl && !isPrivateVideo) {
                containerProbeJob = scope.launch(Dispatchers.IO) {
                    val probed = runCatching {
                        val mmr = MediaMetadataRetriever()
                        try {
                            mmr.setDataSource(appContext, Uri.parse(video.uri))
                            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
                        } finally {
                            mmr.release()
                        }
                    }.getOrDefault(0)
                    val fallback = if (probed > 0) probed else StatsTelemetryFormatter.computeContainerBitrateBps(video.fileSize, video.duration)
                    probedContainerBitrateBps = fallback
                }
            } else if (!isNetworkUrl) {
                probedContainerBitrateBps = StatsTelemetryFormatter.computeContainerBitrateBps(video.fileSize, video.duration)
            }
        }
        _uiState.value = _uiState.value.copy(
            currentVideo = video,
            currentPositionMs = safeStart,
            isAudioOnly = effectiveAudioOnly,
            isPreparingVaultVideo = false,
            errorMessage = null,
            streamErrorDetail = null,
            isRetryingStream = false,
            retryAttempt = 0,
            isEnded = false,
            isNetworkStream = isNetworkUrl,
            isLiveStream = if (isNetworkUrl) activeStreamForceLive || detectedProto == StreamProtocol.RTSP else false,
            isBehindLiveEdge = false,
            streamProtocol = detectedProto,
            hasExternalSubtitleLoaded = if (isDifferentVideo) false else _uiState.value.hasExternalSubtitleLoaded,
            externalSubtitleName = if (isDifferentVideo) null else _uiState.value.externalSubtitleName,
            lastSelectedSubtitleTrackId = if (isDifferentVideo) null else _uiState.value.lastSelectedSubtitleTrackId,
            subtitleDelayMs = if (isDifferentVideo) 0L else _uiState.value.subtitleDelayMs,
            abLoopStartMs = if (isDifferentVideo) null else _uiState.value.abLoopStartMs,
            abLoopEndMs = if (isDifferentVideo) null else _uiState.value.abLoopEndMs,
            videoQualityOptions = if (isDifferentVideo) emptyList() else _uiState.value.videoQualityOptions,
            selectedQualityId = if (isDifferentVideo) null else _uiState.value.selectedQualityId,
            secondarySubtitleName = if (isDifferentVideo) null else _uiState.value.secondarySubtitleName,
            secondarySubtitleCues = if (isDifferentVideo) emptyList() else _uiState.value.secondarySubtitleCues,
            isUpNextCountdownActive = false,
            upNextSecondsRemaining = 0,
            upNextVideo = null
        )
        _progressState.value = PlaybackProgressState(
            positionMs = safeStart,
            durationMs = video.duration.coerceAtLeast(0L),
            bufferedPositionMs = 0L
        )

        val metadata = if (isPrivateVideo) {
            MediaMetadata.Builder()
                .setTitle("Private Video")
                .setArtist("Private Vault")
                .setDisplayTitle("Private Video")
                .build()
        } else {
            val builder = MediaMetadata.Builder()
                .setTitle(video.title)
                .setArtist(video.folderName.ifBlank { if (isNetworkUrl) "Network Stream" else "To Watch" })
                .setDisplayTitle(video.title)
            if (!isNetworkUrl) {
                builder.setArtworkUri(Uri.parse(video.uri))
            }
            builder.build()
        }

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(video.uri))
            .setMediaMetadata(metadata)
            .build()

        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, effectiveAudioOnly)
            .build()

        if (isNetworkUrl) {
            prepareAndPlayNetworkSource(
                video = video,
                startPositionMs = if (activeStreamForceLive) C.TIME_UNSET else safeStart,
                userAgent = activeStreamUserAgent,
                headers = activeStreamHeaders
            )
        } else {
            exoPlayer.setMediaItem(mediaItem, safeStart)
            exoPlayer.prepare()
            exoPlayer.play()
        }

        if (effectiveAudioOnly) {
            ensureMediaServiceConnected()
        }

        try {
            equalizerController.attachAudioSession(exoPlayer.audioSessionId)
            equalizerController.syncVolumeBoostPreference(
                enabled = preferredVolumeBoostEnabled,
                preferredPercent = preferredVolumeBoostPercent
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }

        startProgressTracker()
        updateQueueState()
        ToWatchMiniPlayerWidgetProvider.notifyStateChanged(appContext)
    }

    fun playNetworkStream(
        video: VideoEntity,
        userAgent: String? = null,
        headers: Map<String, String> = emptyMap(),
        isLiveHint: Boolean = false,
        startPositionMs: Long = 0L
    ) {
        streamRetryJob?.cancel()
        streamRetryJob = null
        activeStreamUserAgent = userAgent?.trim()?.takeIf { it.isNotEmpty() }
        activeStreamHeaders = headers.filterKeys { it.isNotBlank() }.filterValues { it.isNotBlank() }
        activeStreamForceLive = isLiveHint
        playVideo(video, startPositionMs = if (isLiveHint) 0L else startPositionMs)
    }

    private fun prepareAndPlayNetworkSource(
        video: VideoEntity,
        startPositionMs: Long,
        userAgent: String?,
        headers: Map<String, String>
    ) {
        val uri = Uri.parse(video.uri)
        val protocol = NetworkStreamUtils.detectStreamProtocol(video.uri)
        val mergedHeaders = NetworkStreamUtils.mergeUserAgentAndHeaders(userAgent, headers)
        val effectiveUserAgent = mergedHeaders.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value ?: "ToWatch/0.0.9 (Android)"

        val metadata = MediaMetadata.Builder()
            .setTitle(video.title)
            .setArtist(video.folderName.ifBlank { "Network Stream" })
            .setDisplayTitle(video.title)
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()

        val httpFactory = OkHttpDataSource.Factory(streamHttpClient)
            .setUserAgent(effectiveUserAgent)
            .apply {
                val extraHeaders = mergedHeaders.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
                if (extraHeaders.isNotEmpty()) {
                    setDefaultRequestProperties(extraHeaders)
                }
            }

        val mediaSource: MediaSource = when (protocol) {
            StreamProtocol.HLS -> HlsMediaSource.Factory(httpFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mediaItem)
            StreamProtocol.DASH -> DashMediaSource.Factory(httpFactory)
                .createMediaSource(mediaItem)
            StreamProtocol.RTSP -> RtspMediaSource.Factory()
                .setForceUseRtpTcp(false)
                .setTimeoutMs(10_000L)
                .createMediaSource(mediaItem)
            else -> ProgressiveMediaSource.Factory(httpFactory)
                .createMediaSource(mediaItem)
        }

        if (startPositionMs != C.TIME_UNSET && startPositionMs > 0L) {
            exoPlayer.setMediaSource(mediaSource, startPositionMs)
        } else {
            exoPlayer.setMediaSource(mediaSource)
        }
        exoPlayer.prepare()
        exoPlayer.play()
    }

    fun setNotifyPlaybackControlsEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(notifyPlaybackControlsEnabled = enabled)
    }

    private fun resolveSubtitleDisplayName(uri: Uri): String {
        val queried = runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return queried?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "External Subtitle"
    }

    private fun detectSubtitleMimeType(uri: Uri, displayName: String, explicitMime: String?): String {
        val lower = displayName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            lower.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            explicitMime != null && explicitMime.isNotBlank() -> explicitMime
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    fun playWithExternalSubtitle(
        video: VideoEntity,
        subtitleUri: Uri,
        mimeType: String = MimeTypes.APPLICATION_SUBRIP
    ) {
        subtitleShiftJob?.cancel()
        subtitleShiftJob = scope.launch {
            val displayName = withContext(Dispatchers.IO) { resolveSubtitleDisplayName(subtitleUri) }
            val resolvedMime = detectSubtitleMimeType(subtitleUri, displayName, mimeType)
            val isTextShiftable = resolvedMime == MimeTypes.APPLICATION_SUBRIP || resolvedMime == MimeTypes.TEXT_VTT
            val rawText = if (isTextShiftable) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        appContext.contentResolver.openInputStream(subtitleUri)?.use { input ->
                            val bytes = input.readBytes()
                            if (bytes.size <= 4 * 1024 * 1024) String(bytes, Charsets.UTF_8) else null
                        }
                    }.getOrNull()
                }
            } else null

            externalSubtitleVideoId = video.id
            externalSubtitleSourceUri = subtitleUri
            externalSubtitleRawText = rawText
            externalSubtitleMimeType = resolvedMime
            externalSubtitleDisplayName = displayName

            applyExternalSubtitleInternal(
                video = video,
                sourceUri = subtitleUri,
                rawText = rawText,
                mimeType = resolvedMime,
                displayName = displayName,
                delayMs = _uiState.value.subtitleDelayMs
            )
        }
    }

    private suspend fun applyExternalSubtitleInternal(
        video: VideoEntity,
        sourceUri: Uri,
        rawText: String?,
        mimeType: String,
        displayName: String,
        delayMs: Long
    ) {
        val effectiveUri: Uri = if (delayMs != 0L && !rawText.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val shifted = SubtitleUtils.shiftSubtitleTimestamps(rawText, delayMs)
                    val ext = if (mimeType == MimeTypes.TEXT_VTT) "vtt" else "srt"
                    val dir = File(appContext.cacheDir, "subtitles").apply { mkdirs() }
                    dir.listFiles()?.forEach { old -> old.delete() }
                    val shiftedFile = File(dir, "shifted_${System.currentTimeMillis()}.$ext")
                    shiftedFile.writeText(shifted, Charsets.UTF_8)
                    Uri.fromFile(shiftedFile)
                }.getOrDefault(sourceUri)
            }
        } else {
            sourceUri
        }

        val subtitle = MediaItem.SubtitleConfiguration.Builder(effectiveUri)
            .setMimeType(mimeType)
            .setLanguage("Custom")
            .setLabel(displayName)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()

        val isPrivateVideo = video.isHidden || video.id.startsWith("vault_")
        val effectiveAudioOnly = if (isPrivateVideo) false else _uiState.value.isAudioOnly
        val metadata = if (isPrivateVideo) {
            MediaMetadata.Builder()
                .setTitle("Private Video")
                .setArtist("Private Vault")
                .build()
        } else {
            MediaMetadata.Builder()
                .setTitle(video.title)
                .setArtist(video.folderName.ifBlank { "To Watch" })
                .build()
        }

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(video.uri))
            .setSubtitleConfigurations(listOf(subtitle))
            .setMediaMetadata(metadata)
            .build()

        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, effectiveAudioOnly)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()

        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val wasPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady
        _uiState.value = _uiState.value.copy(
            currentVideo = video,
            isAudioOnly = effectiveAudioOnly,
            isSubtitlesEnabled = true,
            hasExternalSubtitleLoaded = true,
            externalSubtitleName = displayName,
            errorMessage = null
        )
        exoPlayer.setMediaItem(mediaItem, resumePos)
        exoPlayer.prepare()
        if (wasPlaying) exoPlayer.play() else exoPlayer.pause()

        runCatching {
            equalizerController.attachAudioSession(exoPlayer.audioSessionId)
            equalizerController.syncVolumeBoostPreference(
                enabled = preferredVolumeBoostEnabled,
                preferredPercent = preferredVolumeBoostPercent
            )
        }
    }

    fun togglePlayPause() {
        cancelUpNextCountdownInternal()
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (_uiState.value.isEnded) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.play()
        }
    }

    fun pausePlayback(resetAudioOnly: Boolean = false, saveProgress: Boolean = true) {
        if (saveProgress) {
            reportCurrentProgressSnapshot()
        }
        try {
            if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
                exoPlayer.pause()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        if (resetAudioOnly && _uiState.value.isAudioOnly) {
            setAudioOnly(false)
        }
        ToWatchMiniPlayerWidgetProvider.notifyStateChanged(appContext)
    }

    fun seekTo(positionMs: Long) {
        val dur = exoPlayer.duration
        val effectiveDur = dur.takeIf { it > 0L } ?: _uiState.value.currentVideo?.duration ?: 0L
        val target = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        exoPlayer.seekTo(target)
        _progressState.value = _progressState.value.copy(
            positionMs = target,
            durationMs = effectiveDur
        )
        _uiState.value = _uiState.value.copy(currentPositionMs = target)
        _uiState.value.currentVideo?.id?.let { vid ->
            dispatchPositionSave(vid, target, dur.coerceAtLeast(0L), false)
        }
        ToWatchMiniPlayerWidgetProvider.notifyProgressTick(
            context = appContext,
            positionMs = target,
            durationMs = effectiveDur,
            isPlaying = exoPlayer.isPlaying
        )
    }

    fun seekDelta(deltaMs: Long) {
        val dur = exoPlayer.duration
        val effectiveDur = dur.takeIf { it > 0L } ?: _uiState.value.currentVideo?.duration ?: 0L
        val rawTarget = exoPlayer.currentPosition + deltaMs
        val target = if (dur > 0L) rawTarget.coerceIn(0L, dur) else rawTarget.coerceAtLeast(0L)
        exoPlayer.seekTo(target)
        _progressState.value = _progressState.value.copy(
            positionMs = target,
            durationMs = effectiveDur
        )
        _uiState.value = _uiState.value.copy(currentPositionMs = target)
        _uiState.value.currentVideo?.id?.let { vid ->
            dispatchPositionSave(vid, target, dur.coerceAtLeast(0L), false)
        }
        ToWatchMiniPlayerWidgetProvider.notifyProgressTick(
            context = appContext,
            positionMs = target,
            durationMs = effectiveDur,
            isPlaying = exoPlayer.isPlaying
        )
    }

    fun setPlaybackSpeed(speed: Float) {
        val safeSpeed = speed.coerceIn(0.25f, 4.0f)
        exoPlayer.setPlaybackSpeed(safeSpeed)
        _uiState.value = _uiState.value.copy(playbackSpeed = safeSpeed)
        val vid = _uiState.value.currentVideo?.id
        if (!vid.isNullOrBlank()) {
            val current = playbackMemoryLookup?.invoke(vid) ?: VideoMemoryEntry()
            onPlaybackMemoryChanged?.invoke(
                vid,
                current.copy(speed = safeSpeed, updatedAtMs = System.currentTimeMillis())
            )
        }
    }

    fun setVolume(volume: Float) {
        val safeVol = volume.coerceIn(0.0f, 2.0f)
        exoPlayer.volume = safeVol
        _uiState.value = _uiState.value.copy(volume = safeVol)
    }

    fun setResizeMode(mode: ResizeMode) {
        _uiState.value = _uiState.value.copy(resizeMode = mode)
    }

    fun toggleRepeatMode() {
        val next = when (exoPlayer.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
        exoPlayer.repeatMode = next
        _uiState.value = _uiState.value.copy(
            repeatMode = next,
            hasNext = hasNextInQueue(),
            hasPrevious = hasPreviousInQueue()
        )
    }

    fun setScreenLocked(locked: Boolean) {
        _uiState.value = _uiState.value.copy(isLocked = locked)
    }

    fun setAudioOnly(enabled: Boolean) {
        val current = _uiState.value.currentVideo
        val isPrivateVideo = current != null && (current.isHidden || current.id.startsWith("vault_"))
        if (enabled && isPrivateVideo) {
            _uiState.value = _uiState.value.copy(isAudioOnly = false)
            return
        }
        _uiState.value = _uiState.value.copy(isAudioOnly = enabled)
        try {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, enabled)
                .build()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        if (enabled) {
            ensureMediaServiceConnected()
        }
        ToWatchMiniPlayerWidgetProvider.notifyStateChanged(appContext)
    }

    fun toggleAudioOnly() {
        setAudioOnly(!_uiState.value.isAudioOnly)
    }

    fun stopAndExitAudioOnly() {
        pausePlayback(resetAudioOnly = true)
    }

    fun setSubtitleDelay(delayMs: Long) {
        val clamped = SubtitleSyncHelper.clampDelayMs(delayMs)
        _uiState.value = _uiState.value.copy(subtitleDelayMs = clamped)
        val video = _uiState.value.currentVideo
        val extUri = externalSubtitleSourceUri
        val extName = externalSubtitleDisplayName
        if (video != null && extUri != null && extName != null && _uiState.value.isSubtitlesEnabled) {
            subtitleShiftJob?.cancel()
            subtitleShiftJob = scope.launch {
                applyExternalSubtitleInternal(
                    video = video,
                    sourceUri = extUri,
                    rawText = externalSubtitleRawText,
                    mimeType = externalSubtitleMimeType,
                    displayName = extName,
                    delayMs = delayMs
                )
            }
        }
    }

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _uiState.value = _uiState.value.copy(
                sleepTimerMinutesRemaining = 0,
                sleepTimerSecondsRemaining = 0,
                sleepTimerModeEndOfVideo = false
            )
            return
        }

        val totalSeconds = minutes * 60
        _uiState.value = _uiState.value.copy(
            sleepTimerMinutesRemaining = minutes,
            sleepTimerSecondsRemaining = totalSeconds,
            sleepTimerModeEndOfVideo = false
        )
        sleepTimerJob = scope.launch {
            var remainingSec = totalSeconds
            while (remainingSec > 0) {
                delay(1_000L)
                remainingSec--
                val remainingMins = (remainingSec + 59) / 60
                _uiState.value = _uiState.value.copy(
                    sleepTimerSecondsRemaining = remainingSec,
                    sleepTimerMinutesRemaining = remainingMins
                )
            }
            exoPlayer.pause()
            _uiState.value = _uiState.value.copy(
                sleepTimerMinutesRemaining = 0,
                sleepTimerSecondsRemaining = 0,
                sleepTimerModeEndOfVideo = false
            )
        }
    }

    fun setSleepTimerEndOfVideo() {
        sleepTimerJob?.cancel()
        _uiState.value = _uiState.value.copy(
            sleepTimerModeEndOfVideo = true,
            sleepTimerMinutesRemaining = 0,
            sleepTimerSecondsRemaining = 0
        )
    }

    fun extendSleepTimer(extraMinutes: Int) {
        if (extraMinutes <= 0) return
        val currentSec = _uiState.value.sleepTimerSecondsRemaining
        val nextMinutes = ((currentSec / 60) + extraMinutes).coerceAtLeast(extraMinutes)
        setSleepTimer(nextMinutes)
    }

    fun stepAbLoop(): String {
        val state = _uiState.value
        val currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: state.currentVideo?.duration ?: 0L
        val (nextA, nextB) = computeNextAbLoopStep(state.abLoopStartMs, state.abLoopEndMs, currentPos, duration)
        _uiState.value = state.copy(abLoopStartMs = nextA, abLoopEndMs = nextB)
        return when {
            nextA != null && nextB == null -> "A-B Loop: A set (${MediaRepository.formatDuration(nextA)})"
            nextA != null && nextB != null -> {
                exoPlayer.seekTo(nextA)
                "A-B Loop: ${MediaRepository.formatDuration(nextA)} – ${MediaRepository.formatDuration(nextB)}"
            }
            else -> "A-B Loop: Off"
        }
    }

    fun clearAbLoop() {
        _uiState.value = _uiState.value.copy(abLoopStartMs = null, abLoopEndMs = null)
    }

    /**
     * Video Screenshot Capture
     * Extracts exact high-resolution frame at current position and saves to cache
     */
    suspend fun captureCurrentFrame(context: Context): Uri? {
        val video = _uiState.value.currentVideo ?: return null
        val isNetwork = _uiState.value.isNetworkStream
        val headersSnapshot = if (isNetwork) {
            NetworkStreamUtils.mergeUserAgentAndHeaders(activeStreamUserAgent, activeStreamHeaders)
        } else {
            emptyMap()
        }
        val currentPositionMs = withContext(Dispatchers.Main.immediate) {
            exoPlayer.currentPosition.coerceAtLeast(0L)
        }
        val currentPositionUs = currentPositionMs * 1000L

        return withContext(Dispatchers.IO) {
            var bitmap: Bitmap? = null
            val retriever = MediaMetadataRetriever()
            try {
                if (video.uri.startsWith("content://") || video.uri.startsWith("file://")) {
                    retriever.setDataSource(context, Uri.parse(video.uri))
                } else {
                    retriever.setDataSource(video.uri, HashMap(headersSnapshot))
                }
                bitmap = retriever.getFrameAtTime(currentPositionUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: retriever.getFrameAtTime(currentPositionUs, MediaMetadataRetriever.OPTION_PREVIOUS_SYNC)
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                runCatching { retriever.release() }
            }

            val frame = bitmap ?: return@withContext null
            val fileName = "ToWatch_${System.currentTimeMillis()}.jpg"
            try {
                // Save to Pictures/ToWatch via MediaStore (zero broad storage permissions on Android 10+)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ToWatch")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val mediaUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    if (mediaUri != null) {
                        val saved = runCatching {
                            resolver.openOutputStream(mediaUri)?.use { out ->
                                frame.compress(Bitmap.CompressFormat.JPEG, 92, out)
                            } ?: false
                        }.getOrDefault(false)
                        if (saved) {
                            values.clear()
                            values.put(MediaStore.Images.Media.IS_PENDING, 0)
                            runCatching { resolver.update(mediaUri, values, null, null) }
                            return@withContext mediaUri
                        } else {
                            runCatching { resolver.delete(mediaUri, null, null) }
                        }
                    }
                }
                // Fallback to app cache + FileProvider for pre-Android 10 or rejected MediaStore write
                val dir = File(context.cacheDir, "screenshots").apply { mkdirs() }
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    frame.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            } catch (e: Exception) {
                e.printStackTrace()
                null
            } finally {
                runCatching { if (!frame.isRecycled) frame.recycle() }
            }
        }
    }

    private fun extractTracks(tracks: Tracks) {
        val audioList = mutableListOf<AudioTrackInfo>()
        val subtitleList = mutableListOf<SubtitleTrackInfo>()
        val qualityList = mutableListOf<VideoQualityOption>()

        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            val trackType = group.type

            for (trackIndex in 0 until group.length) {
                val format = group.getTrackFormat(trackIndex)
                val isSelected = group.isTrackSelected(trackIndex)
                val lang = format.language ?: "Undetermined"
                val label = format.label ?: if (lang != "Undetermined") lang else "Track ${trackIndex + 1}"

                when (trackType) {
                    C.TRACK_TYPE_AUDIO -> {
                        audioList.add(
                            AudioTrackInfo(
                                groupIndex = groupIndex,
                                trackIndex = trackIndex,
                                id = format.id ?: "$groupIndex-$trackIndex",
                                label = label,
                                language = lang,
                                channelCount = format.channelCount,
                                isSelected = isSelected
                            )
                        )
                    }
                    C.TRACK_TYPE_TEXT -> {
                        subtitleList.add(
                            SubtitleTrackInfo(
                                groupIndex = groupIndex,
                                trackIndex = trackIndex,
                                id = format.id ?: "$groupIndex-$trackIndex",
                                label = label,
                                language = lang,
                                isSelected = isSelected
                            )
                        )
                    }
                    C.TRACK_TYPE_VIDEO -> {
                        if (format.height > 0 || format.bitrate > 0) {
                            val bitrateLabel = if (format.bitrate > 0) {
                                String.format(Locale.US, " · %.1f Mbps", format.bitrate / 1_000_000f)
                            } else ""
                            val resLabel = if (format.height > 0) "${format.height}p" else "Stream ${trackIndex + 1}"
                            qualityList.add(
                                VideoQualityOption(
                                    groupIndex = groupIndex,
                                    trackIndex = trackIndex,
                                    id = format.id ?: "v-$groupIndex-$trackIndex",
                                    width = format.width.coerceAtLeast(0),
                                    height = format.height.coerceAtLeast(0),
                                    bitrateBps = format.bitrate.coerceAtLeast(0),
                                    label = "$resLabel$bitrateLabel",
                                    isSelected = isSelected
                                )
                            )
                        }
                    }
                }
            }
        }

        val sortedQualities = qualityList.sortedWith(
            compareByDescending<VideoQualityOption> { it.height }
                .thenByDescending { it.bitrateBps }
        )

        _uiState.value = _uiState.value.copy(
            availableAudioTracks = audioList,
            availableSubtitleTracks = subtitleList,
            videoQualityOptions = sortedQualities
        )

        val currentVidId = _uiState.value.currentVideo?.id
        val pendingAudio = pendingAudioRestoreEntry
        if (currentVidId != null &&
            pendingAudio != null &&
            audioRestoreAppliedForVideoId != currentVidId &&
            audioList.isNotEmpty()
        ) {
            val match = audioList.firstOrNull { !pendingAudio.audioTrackId.isNullOrBlank() && it.id == pendingAudio.audioTrackId }
                ?: audioList.firstOrNull { !pendingAudio.audioLanguage.isNullOrBlank() && it.language.equals(pendingAudio.audioLanguage, ignoreCase = true) }
            audioRestoreAppliedForVideoId = currentVidId
            pendingAudioRestoreEntry = null
            if (match != null && !match.isSelected) {
                applyAudioTrackSelection(match)
            }
        }
    }

    fun selectVideoQuality(option: VideoQualityOption?) {
        try {
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            if (option == null) {
                builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                _uiState.value = _uiState.value.copy(selectedQualityId = null)
            } else {
                val tracks = exoPlayer.currentTracks
                if (option.groupIndex < tracks.groups.size) {
                    val group = tracks.groups[option.groupIndex]
                    val override = TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex)
                    builder.setOverrideForType(override)
                    _uiState.value = _uiState.value.copy(selectedQualityId = option.id)
                }
            }
            exoPlayer.trackSelectionParameters = builder.build()
        } catch (_: Exception) {}
    }

    fun syncPreferredDecoderMode(mode: String) {
        val safe = when (mode.lowercase(Locale.ROOT)) {
            "hw" -> "hw"
            "sw" -> "sw"
            else -> "auto"
        }
        activeDecoderMode = safe
        if (_uiState.value.decoderMode != safe) {
            _uiState.value = _uiState.value.copy(decoderMode = safe)
        }
    }

    fun setDecoderMode(mode: String) {
        val safe = when (mode.lowercase(Locale.ROOT)) {
            "hw" -> "hw"
            "sw" -> "sw"
            else -> "auto"
        }
        val changed = activeDecoderMode != safe
        activeDecoderMode = safe
        val statusMsg = when (safe) {
            "hw" -> "Hardware decoder selected"
            "sw" -> "Software decoder selected"
            else -> "Auto decoder selected"
        }
        _uiState.value = _uiState.value.copy(
            decoderMode = safe,
            decoderStatusMessage = statusMsg
        )
        val current = _uiState.value.currentVideo
        if (changed && current != null) {
            decoderFallbackTriedForVideoId = null
            val wasPlaying = exoPlayer.playWhenReady
            val pos = if (_uiState.value.isLiveStream) C.TIME_UNSET else exoPlayer.currentPosition.coerceAtLeast(0L)
            // Stop first so ExoPlayer tears down cached MediaCodec renderers and re-queries dynamicDecoderSelector
            runCatching { exoPlayer.stop() }
            if (_uiState.value.isNetworkStream) {
                prepareAndPlayNetworkSource(
                    video = current,
                    startPositionMs = pos,
                    userAgent = activeStreamUserAgent,
                    headers = activeStreamHeaders
                )
                exoPlayer.playWhenReady = wasPlaying
            } else {
                val mediaItem = exoPlayer.currentMediaItem
                if (mediaItem != null) {
                    exoPlayer.setMediaItem(mediaItem, pos.coerceAtLeast(0L))
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = wasPlaying
                }
            }
        }
    }

    fun consumeDecoderStatusMessage() {
        if (_uiState.value.decoderStatusMessage != null) {
            _uiState.value = _uiState.value.copy(decoderStatusMessage = null)
        }
    }

    fun setVideoFilter(spec: VideoFilterSpec) {
        _uiState.value = _uiState.value.copy(videoFilter = spec)
    }

    fun resetVideoFilter() {
        _uiState.value = _uiState.value.copy(videoFilter = VideoFilterSpec.DEFAULT)
    }

    fun toggleStatsOverlay() {
        val next = !_uiState.value.showStatsOverlay
        _uiState.value = _uiState.value.copy(showStatsOverlay = next)
        if (next) {
            updateStatsAndHealthSnapshot()
            startStatsLoop()
        } else {
            stopStatsLoop()
        }
    }

    private fun startStatsLoop() {
        if (statsLoopJob?.isActive == true) return
        statsLoopJob = scope.launch {
            while (isActive && _uiState.value.showStatsOverlay) {
                updateStatsAndHealthSnapshot()
                delay(1000L)
            }
        }
    }

    private fun stopStatsLoop() {
        statsLoopJob?.cancel()
        statsLoopJob = null
    }

    fun loadSecondarySubtitle(uri: Uri) {
        scope.launch {
            val displayName = withContext(Dispatchers.IO) { resolveSubtitleDisplayName(uri) }
            val rawText = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        if (bytes.size <= 4 * 1024 * 1024) String(bytes, Charsets.UTF_8) else null
                    }
                }.getOrNull()
            }
            val cues = if (!rawText.isNullOrBlank()) {
                withContext(Dispatchers.Default) { SubtitleUtils.parseSubtitleCues(rawText) }
            } else emptyList()
            if (cues.isNotEmpty()) {
                _uiState.value = _uiState.value.copy(
                    secondarySubtitleName = displayName,
                    secondarySubtitleCues = cues,
                    secondarySubtitleDelayMs = 0L
                )
            }
        }
    }

    fun clearSecondarySubtitle() {
        _uiState.value = _uiState.value.copy(
            secondarySubtitleName = null,
            secondarySubtitleCues = emptyList(),
            secondarySubtitleDelayMs = 0L
        )
    }

    fun setSecondarySubtitleDelay(delayMs: Long) {
        _uiState.value = _uiState.value.copy(secondarySubtitleDelayMs = SubtitleSyncHelper.clampDelayMs(delayMs))
    }

    private fun updateStatsAndHealthSnapshot() {
        try {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            val bufAheadSec = ((buf - pos).coerceAtLeast(0L)) / 1000f
            val videoFmt = exoPlayer.videoFormat
            val audioFmt = exoPlayer.audioFormat
            val state = _uiState.value

            val signal = when {
                state.isRetryingStream || state.errorMessage != null -> SignalQuality.POOR
                state.isBuffering && bufAheadSec < 1.0f -> SignalQuality.POOR
                bufAheadSec >= 4.0f -> SignalQuality.GOOD
                bufAheadSec >= 1.5f -> SignalQuality.FAIR
                state.isNetworkStream -> SignalQuality.POOR
                else -> SignalQuality.GOOD
            }

            val codecV = videoFmt?.codecs?.takeIf { it.isNotBlank() } ?: videoFmt?.sampleMimeType?.substringAfter('/')?.uppercase(Locale.ROOT) ?: "—"
            val codecA = audioFmt?.codecs?.takeIf { it.isNotBlank() } ?: audioFmt?.sampleMimeType?.substringAfter('/')?.uppercase(Locale.ROOT) ?: "—"
            val resStr = if (videoFmt != null && videoFmt.width > 0 && videoFmt.height > 0) {
                "${videoFmt.width}×${videoFmt.height}"
            } else "—"
            val decoderName = activeVideoDecoderName.ifBlank { "—" }
            val isSw = decoderName != "—" && isSoftwareCodecName(decoderName)

            val videoBitrate = listOfNotNull(
                videoFmt?.bitrate?.takeIf { it > 0 },
                videoFmt?.peakBitrate?.takeIf { it > 0 },
                videoFmt?.averageBitrate?.takeIf { it > 0 },
                lastLoadedVideoBitrateBps.takeIf { it > 0 }
            ).firstOrNull() ?: 0

            val audioBitrate = listOfNotNull(
                audioFmt?.bitrate?.takeIf { it > 0 },
                audioFmt?.peakBitrate?.takeIf { it > 0 },
                audioFmt?.averageBitrate?.takeIf { it > 0 },
                lastLoadedAudioBitrateBps.takeIf { it > 0 }
            ).firstOrNull() ?: 0

            val nowElapsed = android.os.SystemClock.elapsedRealtime()
            val demuxRollingBps = synchronized(demuxSampleLock) {
                val cutoff = nowElapsed - 3_500L
                while (demuxSamples.isNotEmpty() && demuxSamples.first().first < cutoff) {
                    demuxSamples.removeFirst()
                }
                if (demuxSamples.isEmpty()) 0
                else {
                    val totalBytes = demuxSamples.sumOf { it.second }
                    val spanMs = (nowElapsed - demuxSamples.first().first).coerceAtLeast(1_000L)
                    ((totalBytes.toDouble() * 8.0 * 1000.0) / spanMs.toDouble())
                        .toLong().coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                }
            }

            val localContainerBps = if (probedContainerBitrateBps > 0) {
                probedContainerBitrateBps
            } else {
                val cv = state.currentVideo
                if (cv != null && !state.isNetworkStream) {
                    StatsTelemetryFormatter.computeContainerBitrateBps(cv.fileSize, cv.duration)
                } else 0
            }
            val effectiveDemuxBps = if (demuxRollingBps > 0) demuxRollingBps else localContainerBps
            val effectiveInputBps = StatsTelemetryFormatter.resolveInputBitrateBps(
                videoBitrateBps = videoBitrate,
                audioBitrateBps = audioBitrate,
                demuxBitrateBps = effectiveDemuxBps,
                containerBitrateBps = localContainerBps
            )

            val counters = activeVideoCounters
            if (counters != null) {
                counters.ensureUpdated()
                val curRendered = counters.renderedOutputBufferCount
                if (lastRenderedSampleTimeMs > 0L && nowElapsed > lastRenderedSampleTimeMs) {
                    val dtSec = (nowElapsed - lastRenderedSampleTimeMs) / 1000f
                    val df = (curRendered - lastRenderedFramesSample).coerceAtLeast(0)
                    if (dtSec >= 0.4f && exoPlayer.isPlaying) {
                        val instantFps = df / dtSec
                        smoothedRenderedFps = if (smoothedRenderedFps > 0f) {
                            smoothedRenderedFps * 0.45f + instantFps * 0.55f
                        } else instantFps
                    }
                }
                lastRenderedFramesSample = curRendered
                lastRenderedSampleTimeMs = nowElapsed
            }

            val colorLabel = videoFmt?.colorInfo?.let { ci ->
                val space = when (ci.colorSpace) {
                    C.COLOR_SPACE_BT2020 -> "BT.2020"
                    C.COLOR_SPACE_BT709 -> "BT.709"
                    C.COLOR_SPACE_BT601 -> "BT.601"
                    else -> "SDR"
                }
                val transfer = when (ci.colorTransfer) {
                    C.COLOR_TRANSFER_ST2084 -> "HDR10"
                    C.COLOR_TRANSFER_HLG -> "HLG"
                    else -> ""
                }
                if (transfer.isNotEmpty()) "$space $transfer" else space
            } ?: "—"

            val bitrateForDisplay = when {
                videoBitrate > 0 -> videoBitrate
                effectiveInputBps > 0 -> effectiveInputBps
                measuredNetworkBandwidthBps > 0 -> measuredNetworkBandwidthBps
                else -> 0
            }

            val snapshot = PlayerStatsSnapshot(
                videoCodec = codecV,
                audioCodec = codecA,
                resolution = resStr,
                fps = videoFmt?.frameRate?.takeIf { it > 0f } ?: 0f,
                renderedFps = smoothedRenderedFps,
                videoBitrateBps = videoBitrate,
                audioBitrateBps = audioBitrate,
                audioSampleRateHz = audioFmt?.sampleRate?.takeIf { it > 0 } ?: 0,
                audioChannelCount = audioFmt?.channelCount?.takeIf { it > 0 } ?: 0,
                demuxBitrateBps = effectiveDemuxBps,
                inputBitrateBps = effectiveInputBps,
                containerBitrateBps = localContainerBps,
                networkBandwidthBps = measuredNetworkBandwidthBps,
                videoColorSpace = colorLabel,
                droppedFrames = droppedVideoFramesCount,
                activeVideoDecoder = decoderName,
                isSoftwareDecoder = isSw,
                bufferAheadSec = bufAheadSec,
                protocol = if (state.isNetworkStream) state.streamProtocol.displayLabel else "LOCAL",
                isLive = state.isLiveStream,
                signalQuality = signal
            )
            _uiState.value = state.copy(
                signalQuality = signal,
                bufferAheadSec = bufAheadSec,
                measuredBitrateBps = bitrateForDisplay,
                statsSnapshot = snapshot
            )
        } catch (_: Exception) {}
    }

    private fun applyAudioTrackSelection(audioTrack: AudioTrackInfo) {
        val tracks = exoPlayer.currentTracks
        if (audioTrack.groupIndex < tracks.groups.size) {
            val group = tracks.groups[audioTrack.groupIndex]
            val override = TrackSelectionOverride(group.mediaTrackGroup, audioTrack.trackIndex)
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .setOverrideForType(override)
                .build()
        }
    }

    fun selectAudioTrack(audioTrack: AudioTrackInfo) {
        applyAudioTrackSelection(audioTrack)
        val vid = _uiState.value.currentVideo?.id
        if (!vid.isNullOrBlank()) {
            val current = playbackMemoryLookup?.invoke(vid) ?: VideoMemoryEntry()
            onPlaybackMemoryChanged?.invoke(
                vid,
                current.copy(
                    audioTrackId = audioTrack.id,
                    audioLanguage = audioTrack.language.takeIf { it != "Undetermined" },
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun toggleSubtitlesEnabled(enabled: Boolean) {
        if (!enabled) {
            val activeTrackId = _uiState.value.availableSubtitleTracks.firstOrNull { it.isSelected }?.id
                ?: _uiState.value.lastSelectedSubtitleTrackId
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            _uiState.value = _uiState.value.copy(
                isSubtitlesEnabled = false,
                lastSelectedSubtitleTrackId = activeTrackId
            )
            return
        }

        val currentVideo = _uiState.value.currentVideo
        val extUri = externalSubtitleSourceUri
        val extName = externalSubtitleDisplayName
        if (_uiState.value.hasExternalSubtitleLoaded && currentVideo != null && extUri != null && extName != null) {
            subtitleShiftJob?.cancel()
            subtitleShiftJob = scope.launch {
                applyExternalSubtitleInternal(
                    video = currentVideo,
                    sourceUri = extUri,
                    rawText = externalSubtitleRawText,
                    mimeType = externalSubtitleMimeType,
                    displayName = extName,
                    delayMs = _uiState.value.subtitleDelayMs
                )
            }
            return
        }

        val tracks = _uiState.value.availableSubtitleTracks
        val preferredTrack = tracks.firstOrNull { it.id == _uiState.value.lastSelectedSubtitleTrackId }
            ?: tracks.firstOrNull()
        if (preferredTrack != null) {
            selectSubtitleTrack(preferredTrack)
        } else {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
            _uiState.value = _uiState.value.copy(isSubtitlesEnabled = true)
        }
    }

    fun selectSubtitleTrack(subtitleTrack: SubtitleTrackInfo?) {
        if (subtitleTrack == null) {
            toggleSubtitlesEnabled(false)
        } else {
            val tracks = exoPlayer.currentTracks
            if (subtitleTrack.groupIndex < tracks.groups.size) {
                val group = tracks.groups[subtitleTrack.groupIndex]
                val override = TrackSelectionOverride(group.mediaTrackGroup, subtitleTrack.trackIndex)
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(override)
                    .build()
                _uiState.value = _uiState.value.copy(
                    isSubtitlesEnabled = true,
                    lastSelectedSubtitleTrackId = subtitleTrack.id
                )
            }
        }
    }

    private fun startProgressTracker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            var lastWidgetSecond = -1L
            while (isActive) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.takeIf { it > 0L } ?: _uiState.value.currentVideo?.duration ?: 0L
                val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                val loopA = _uiState.value.abLoopStartMs
                val loopB = _uiState.value.abLoopEndMs
                if (loopA != null && loopB != null && loopB > loopA && pos >= loopB) {
                    exoPlayer.seekTo(loopA)
                }
                _progressState.value = PlaybackProgressState(
                    positionMs = pos,
                    durationMs = dur,
                    bufferedPositionMs = buf
                )
                if (_uiState.value.isLiveStream) {
                    val behind = NetworkStreamUtils.isBehindLiveEdge(true, dur, pos)
                    if (behind != _uiState.value.isBehindLiveEdge) {
                        _uiState.value = _uiState.value.copy(isBehindLiveEdge = behind)
                    }
                }
                val currentSecond = pos / 1000L
                if (currentSecond != lastWidgetSecond) {
                    lastWidgetSecond = currentSecond
                    if (_uiState.value.showStatsOverlay || _uiState.value.isNetworkStream) {
                        updateStatsAndHealthSnapshot()
                    }
                    ToWatchMiniPlayerWidgetProvider.notifyProgressTick(
                        context = appContext,
                        positionMs = pos,
                        durationMs = dur,
                        isPlaying = exoPlayer.isPlaying
                    )
                }
                val hasActiveLoop = loopA != null && loopB != null && loopB > loopA
                delay(if (hasActiveLoop) 100L else 250L)
            }
        }
    }

    private fun stopProgressTracker() {
        progressJob?.cancel()
        progressJob = null
    }

    @VisibleForTesting
    fun resetTimersForTesting() {
        upNextCountdownJob?.cancel()
        upNextCountdownJob = null
        streamRetryJob?.cancel()
        streamRetryJob = null
        stopProgressTracker()
        stopStatsLoop()
        containerProbeJob?.cancel()
        containerProbeJob = null
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        subtitleShiftJob?.cancel()
        subtitleShiftJob = null
        queueSwitchJob?.cancel()
        queueSwitchJob = null
    }

    fun release() {
        resetTimersForTesting()
        equalizerController.release()
        try {
            activeMediaSession?.release()
            activeMediaSession = null
            exoPlayer.removeListener(playerListener)
            exoPlayer.release()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
