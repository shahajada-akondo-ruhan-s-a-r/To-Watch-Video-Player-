package com.example.ui.screens.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Rational
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.annotation.OptIn
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.hypot
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toAndroidRectF
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toRect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.data.database.entities.VideoChapterEntity
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.player.*
import com.example.ui.components.VideoDetailsDialog
import com.example.ui.components.VideoThumbnail
import com.example.ui.components.formatCompactResolutionTag
import com.example.ui.theme.LocalDeviceProfile
import com.example.ui.theme.LocalIsAmoledTheme
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.MotionStyle
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import com.example.ui.theme.computeAdaptiveMetrics
import com.example.ui.theme.tvFocusHighlight
import com.example.utils.LocaleHelper
import com.example.utils.findActivity
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    videoId: String,
    viewModel: ToWatchViewModel,
    onBack: () -> Unit,
    isInPipMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playerScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val ownerActivity = LocalActivityResultRegistryOwner.current as? Activity
    val activity = remember(context, ownerActivity) { ownerActivity ?: context.findActivity() }
    fun resolveActivity(): Activity? = activity ?: ownerActivity ?: context.findActivity()
    val playerManager = viewModel.playerManager
    val playerState by playerManager.uiState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()

    // Find current video (including encrypted vault videos and network streams)
    val rawVideos by viewModel.rawVideos.collectAsStateWithLifecycle()
    val hiddenVideos by viewModel.hiddenVideos.collectAsStateWithLifecycle()
    val networkStreams by viewModel.networkStreams.collectAsStateWithLifecycle()
    val epgEntries by viewModel.epgEntries.collectAsStateWithLifecycle()
    val allVideos = remember(rawVideos, hiddenVideos) { rawVideos + hiddenVideos }
    var hasInitializedQueue by remember(videoId) { mutableStateOf(false) }
    val currentVideo = remember(allVideos, networkStreams, videoId, playerState.currentVideo, hasInitializedQueue) {
        val active = playerState.currentVideo
        if (active != null && (active.id == videoId || hasInitializedQueue)) {
            active
        } else if (NetworkStreamUtils.isStreamVideoId(videoId)) {
            val streamId = NetworkStreamUtils.streamIdFromVideoId(videoId)
            networkStreams.find { it.id == streamId }?.let { MediaRepository.networkStreamToVideoEntity(it) }
        } else {
            allVideos.find { it.id == videoId }
        }
    }
    val isPrivateVideo = (currentVideo?.isHidden == true || currentVideo?.id?.startsWith("vault_") == true || videoId.startsWith("vault_"))

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val viewConfiguration = LocalViewConfiguration.current
    val reducedMotion = LocalReducedMotion.current
    val isAmoledTheme = LocalIsAmoledTheme.current
    val deviceProfile = LocalDeviceProfile.current
    val playerFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { playerFocusRequester.requestFocus() }
    }
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    // Pinch-to-zoom & pan transformations (Animatable for spring snap-back)
    val zoomScale = remember { Animatable(1f) }
    val zoomOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val dismissTranslationY = remember { Animatable(0f) }

    // Screenshot capture state + brief visual shutter flash auto-clear
    var capturedScreenshotUri by remember { mutableStateOf<Uri?>(null) }
    var showScreenshotFlash by remember { mutableStateOf(false) }
    LaunchedEffect(showScreenshotFlash) {
        if (showScreenshotFlash) {
            delay(170L)
            showScreenshotFlash = false
        }
    }

    // Auto-rotate state (active = following device gyroscope, deactive = locked in current mode)
    var isAutoRotateMode by remember { mutableStateOf(false) }
    var videoSurfaceRect by remember { mutableStateOf<android.graphics.Rect?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var activePlayerView by remember { mutableStateOf<PlayerView?>(null) }
    var sphericalRecenterNonce by remember { mutableIntStateOf(0) }
    val hasGyroSensor = remember(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null ||
            sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null ||
            sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null
    }

    // Keep Volume Boost preference synced with ToWatchPlayerManager & EqualizerController
    LaunchedEffect(preferences.volumeBoostEnabled, preferences.volumeBoostLevelPercent) {
        playerManager.syncVolumeBoostPreference(
            enabled = preferences.volumeBoostEnabled,
            levelPercent = preferences.volumeBoostLevelPercent
        )
    }

    // Keep screen awake ONLY while actively playing, and restore orientation + system bars on exit
    DisposableEffect(playerState.isPlaying, activity) {
        val targetAct = resolveActivity()
        if (playerState.isPlaying) {
            targetAct?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            targetAct?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            targetAct?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(isPrivateVideo, playerState.isAudioOnly) {
        if (isPrivateVideo && playerState.isAudioOnly) {
            playerManager.setAudioOnly(false)
        }
        if (playerState.isAudioOnly && playerState.is360ModeEnabled) {
            playerManager.set360ModeEnabled(false)
        }
    }

    LaunchedEffect(activePlayerView, playerState.is360ModeEnabled, playerState.is360GyroEnabled, hasGyroSensor) {
        val useGyro = playerState.is360ModeEnabled && playerState.is360GyroEnabled && hasGyroSensor
        syncSphericalViewSensorState(
            playerView = activePlayerView,
            useGyro = useGyro
        )
        if (playerState.is360ModeEnabled) {
            resumeSphericalPlayerView(activePlayerView)
        }
    }

    DisposableEffect(lifecycleOwner, activePlayerView, playerState.is360ModeEnabled, playerState.is360GyroEnabled, hasGyroSensor) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (playerState.is360ModeEnabled) {
                        syncSphericalViewSensorState(
                            playerView = activePlayerView,
                            useGyro = playerState.is360GyroEnabled && hasGyroSensor
                        )
                        resumeSphericalPlayerView(activePlayerView)
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    if (playerState.is360ModeEnabled) {
                        pauseSphericalPlayerView(activePlayerView)
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (playerState.is360ModeEnabled) {
                pauseSphericalPlayerView(activePlayerView)
            }
        }
    }

    // Immersive Landscape Fullscreen: draw across camera cutouts & hide system bars in landscape
    DisposableEffect(isLandscape, isInPipMode, activity) {
        val win = resolveActivity()?.window
        if (win != null) {
            WindowCompat.setDecorFitsSystemWindows(win, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                win.attributes = win.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                win.attributes = win.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            val insetsController = WindowCompat.getInsetsController(win, win.decorView)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isLandscape && !isInPipMode) {
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            val disposeWin = resolveActivity()?.window
            if (disposeWin != null) {
                WindowCompat.getInsetsController(disposeWin, disposeWin.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    DisposableEffect(activity) {
        val targetAct = resolveActivity()
        onDispose {
            targetAct?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && targetAct != null &&
                targetAct.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
            ) {
                try {
                    targetAct.setPictureInPictureParams(
                        PictureInPictureParams.Builder()
                            .setAutoEnterEnabled(false)
                            .build()
                    )
                } catch (_: Exception) {}
            }
            viewModel.clearVaultPlaybackCache()
        }
    }

    // Keep PiP aspect ratio, RemoteActions & source rect synced (disabled for Private Vault videos)
    LaunchedEffect(
        currentVideo?.width,
        currentVideo?.height,
        playerState.isPlaying,
        playerState.hasNext,
        playerState.isAudioOnly,
        preferences.autoEnterPipEnabled,
        videoSurfaceRect,
        isPrivateVideo,
        activity
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val targetAct = resolveActivity()
            if (targetAct != null && targetAct.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                try {
                    if (isPrivateVideo) {
                        val safeBuilder = PictureInPictureParams.Builder()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            safeBuilder.setAutoEnterEnabled(false)
                        }
                        targetAct.setPictureInPictureParams(safeBuilder.build())
                    } else {
                        val params = PipParamsHelper.buildPipParams(
                            context = targetAct,
                            videoWidth = currentVideo?.width ?: 0,
                            videoHeight = currentVideo?.height ?: 0,
                            isPlaying = playerState.isPlaying,
                            hasNext = playerState.hasNext,
                            sourceRect = videoSurfaceRect,
                            autoEnterPipEnabled = preferences.autoEnterPipEnabled && !playerState.isAudioOnly
                        )
                        targetAct.setPictureInPictureParams(params)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    val targetCandidate = remember(allVideos, videoId) { allVideos.find { it.id == videoId } }
    var isPreparingVaultVideo by remember(videoId) { mutableStateOf(false) }

    // Queue initialization: populated once per videoId unless already actively loaded (e.g. returning from Audio-Only mini bar/widget)
    LaunchedEffect(videoId, targetCandidate != null) {
        if (!hasInitializedQueue) {
            val activeState = playerManager.uiState.value
            if (activeState.currentVideo?.id == videoId && playerManager.exoPlayer.mediaItemCount > 0) {
                hasInitializedQueue = true
                return@LaunchedEffect
            }
            if (NetworkStreamUtils.isStreamVideoId(videoId)) {
                val streamEntity = viewModel.resolveStreamVideoById(videoId) ?: return@LaunchedEffect
                val videoEntity = MediaRepository.networkStreamToVideoEntity(streamEntity)
                val headers = NetworkStreamUtils.jsonToHeaders(streamEntity.headersJson)
                val startPos = if (streamEntity.isLive) 0L else ToWatchPlayerManager.computeSanitizedResumePosition(
                    savedPositionMs = streamEntity.lastPositionMs,
                    durationMs = streamEntity.durationMs,
                    autoResume = preferences.autoResume
                )
                playerManager.setQueue(listOf(videoEntity), 0)
                playerManager.playNetworkStream(
                    video = videoEntity,
                    userAgent = streamEntity.userAgent,
                    headers = headers,
                    isLiveHint = streamEntity.isLive,
                    startPositionMs = startPos
                )
                hasInitializedQueue = true
                return@LaunchedEffect
            }
            val target = targetCandidate ?: return@LaunchedEffect
            val needsVaultPrep = target.isHidden || target.id.startsWith("vault_") || target.uri.endsWith(".enc", ignoreCase = true)
            val playableTarget = if (needsVaultPrep) {
                isPreparingVaultVideo = true
                try {
                    viewModel.prepareVaultVideoForPlayback(target)
                } finally {
                    isPreparingVaultVideo = false
                }
            } else {
                target
            }
            if (playableTarget == null || playableTarget.uri.endsWith(".enc", ignoreCase = true)) {
                playerManager.reportPlaybackError(
                    "Unable to decrypt this private video. Its encrypted file or hardware key may be unavailable."
                )
                hasInitializedQueue = true
                return@LaunchedEffect
            }
            val startPos = ToWatchPlayerManager.computeSanitizedResumePosition(
                savedPositionMs = playableTarget.playbackPosition,
                durationMs = playableTarget.duration,
                autoResume = preferences.autoResume
            )
            val folderVideos = if (playableTarget.isHidden || playableTarget.id.startsWith("vault_")) {
                val vaultQueue = hiddenVideos.map { item ->
                    if (item.id == playableTarget.id) playableTarget else item
                }
                if (vaultQueue.any { it.id == playableTarget.id }) vaultQueue else listOf(playableTarget)
            } else {
                allVideos.filter {
                    !it.isHidden && !it.id.startsWith("vault_") && it.folderName.equals(playableTarget.folderName, ignoreCase = true)
                }
            }
            val queue = if (folderVideos.size > 1) folderVideos else listOf(playableTarget)
            val targetIndex = queue.indexOfFirst { it.id == playableTarget.id }.coerceAtLeast(0)
            viewModel.playQueue(queue, targetIndex, startPos)
            val targetResizeMode = when (preferences.defaultResizeMode.lowercase()) {
                "fill" -> ResizeMode.FILL
                "zoom" -> ResizeMode.ZOOM
                "stretch" -> ResizeMode.FIXED_WIDTH
                else -> ResizeMode.FIT
            }
            playerManager.setResizeMode(targetResizeMode)
            playerManager.setPlaybackSpeed(preferences.defaultSpeed.coerceIn(0.25f, 3.0f))
            hasInitializedQueue = true
        }
    }

    LaunchedEffect(videoId) {
        delay(2200L)
        val curState = playerManager.uiState.value
        if (!hasInitializedQueue &&
            !isPreparingVaultVideo &&
            !curState.isPreparingVaultVideo &&
            curState.currentVideo == null &&
            curState.errorMessage == null
        ) {
            playerManager.reportPlaybackError("Video could not be found or is no longer available.")
            hasInitializedQueue = true
        }
    }

    // Auto-save playback progress every 5 seconds while actively playing
    LaunchedEffect(playerState.isPlaying, playerState.currentVideo?.id) {
        val activeId = playerState.currentVideo?.id ?: return@LaunchedEffect
        while (playerState.isPlaying) {
            delay(5_000L)
            val pos = playerManager.exoPlayer.currentPosition
            val dur = playerManager.exoPlayer.duration
            viewModel.savePlaybackPosition(activeId, pos, dur, isEnded = false)
        }
    }

    // Save progress and stop Video Mode audio whenever PlayerScreen leaves the composition
    DisposableEffect(Unit) {
        onDispose {
            if (resolveActivity()?.isChangingConfigurations != true) {
                resolveActivity()?.window?.let { win ->
                    val lp = win.attributes
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    win.attributes = lp
                }
                playerManager.set360ModeEnabled(false)
                viewModel.handlePlayerScreenExited()
            }
        }
    }

    // Controls visibility timeout & Screen Lock auto-hide + tap-to-reveal timer
    var areControlsVisible by remember { mutableStateOf(true) }
    var isLockedOverlayVisible by remember { mutableStateOf(false) }
    var lockedRevealNonce by remember { mutableIntStateOf(0) }
    LaunchedEffect(areControlsVisible, playerState.isPlaying) {
        if (areControlsVisible && playerState.isPlaying && !playerState.isLocked) {
            delay(4500L)
            areControlsVisible = false
        }
    }
    LaunchedEffect(playerState.isLocked, lockedRevealNonce) {
        if (playerState.isLocked) {
            isLockedOverlayVisible = true
            delay(2600L)
            isLockedOverlayVisible = false
        } else {
            isLockedOverlayVisible = false
        }
    }

    // Gesture feedback HUD state
    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var gestureHudIcon by remember { mutableStateOf<androidx.compose.ui.graphics.vector.ImageVector?>(null) }

    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(1500L)
            gestureHudText = null
            gestureHudIcon = null
        }
    }

    BackHandler {
        if (playerState.isLocked) {
            lockedRevealNonce++
            gestureHudText = "Screen Locked • Tap to unlock"
            gestureHudIcon = Icons.Default.Lock
        } else {
            playerManager.set360ModeEnabled(false)
            viewModel.handlePlayerScreenExited()
            onBack()
        }
    }

    // Direction-locked gestures, side HUDs & speed boost state
    var dragGestureMode by remember { mutableStateOf(DragGestureMode.NONE) }
    var dragStartOffset by remember { mutableStateOf(Offset.Zero) }
    var accumulatedDragX by remember { mutableFloatStateOf(0f) }
    var accumulatedDragY by remember { mutableFloatStateOf(0f) }
    var seekStartPositionMs by remember { mutableLongStateOf(0L) }
    var seekPreviewPositionMs by remember { mutableLongStateOf(0L) }
    var currentBrightnessLevel by remember { mutableFloatStateOf(0.5f) }
    var currentVolumePercent by remember { mutableIntStateOf(50) }
    var showBrightnessHud by remember { mutableStateOf(false) }
    var showVolumeHud by remember { mutableStateOf(false) }
    var showSeekHud by remember { mutableStateOf(false) }
    var is2xBoosting by remember { mutableStateOf(false) }
    var preBoostSpeed by remember { mutableFloatStateOf(1.0f) }
    var activeBoostSpeed by remember(preferences.longPressSpeed) {
        mutableFloatStateOf(preferences.longPressSpeed.coerceIn(1.25f, 3.5f))
    }
    var boostDragStartX by remember { mutableFloatStateOf(0f) }
    var queuePeekDragY by remember { mutableFloatStateOf(0f) }
    var doubleTapSide by remember { mutableStateOf<DoubleTapSide?>(null) }
    var doubleTapAccumulatedSec by remember { mutableIntStateOf(10) }
    var centerDoubleTapPlaying by remember { mutableStateOf(true) }

    LaunchedEffect(preferences.rememberBrightness, preferences.lastPlayerBrightness, activity) {
        if (preferences.rememberBrightness) {
            val saved = if (preferences.lastPlayerBrightness >= 0.01f) preferences.lastPlayerBrightness else playerManager.rememberedBrightnessLevel
            saved?.let { lvl ->
                val clamped = lvl.coerceIn(0.01f, 1.0f)
                currentBrightnessLevel = clamped
                resolveActivity()?.window?.let { win ->
                    val lp = win.attributes
                    lp.screenBrightness = clamped
                    win.attributes = lp
                }
            }
        }
    }

    // Auto-hide HUD timers & debounced remembered brightness persistence
    LaunchedEffect(showBrightnessHud, dragGestureMode) {
        if (showBrightnessHud && dragGestureMode != DragGestureMode.BRIGHTNESS) {
            if (preferences.rememberBrightness) {
                viewModel.setLastPlayerBrightness(currentBrightnessLevel)
            }
            delay(1200L)
            showBrightnessHud = false
        }
    }
    LaunchedEffect(showVolumeHud, dragGestureMode) {
        if (showVolumeHud && dragGestureMode != DragGestureMode.VOLUME) {
            delay(1200L)
            showVolumeHud = false
        }
    }
    LaunchedEffect(showSeekHud, dragGestureMode) {
        if (showSeekHud && dragGestureMode != DragGestureMode.SEEK) {
            delay(600L)
            showSeekHud = false
        }
    }
    LaunchedEffect(doubleTapSide) {
        if (doubleTapSide != null) {
            delay(850L)
            doubleTapSide = null
        }
    }

    // Unified Smart Scrubbing Preview state (Seekbar drag + Horizontal screen swipe)
    var isSliderDragging by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableFloatStateOf(0f) }
    var activeScrubBitmap by remember(currentVideo?.uri) { mutableStateOf<Bitmap?>(null) }
    var prevScrubBitmap by remember(currentVideo?.uri) { mutableStateOf<Bitmap?>(null) }
    var nextScrubBitmap by remember(currentVideo?.uri) { mutableStateOf<Bitmap?>(null) }
    val activeVideoUri = playerState.currentVideo?.uri ?: currentVideo?.uri ?: ""

    DisposableEffect(activeVideoUri) {
        if (activeVideoUri.isNotBlank()) {
            playerManager.smartThumbnailManager.prepareScrubbingSession(activeVideoUri)
        }
        onDispose {
            if (activeVideoUri.isNotBlank()) {
                playerManager.smartThumbnailManager.releaseScrubbingSession(activeVideoUri)
            }
        }
    }

    val targetSeekBucketMs by remember(activeVideoUri, playerState.durationMs) {
        derivedStateOf {
            val rawPos = when {
                showSeekHud -> seekPreviewPositionMs
                isSliderDragging -> dragPosition.toLong()
                else -> null
            }
            if (rawPos != null && activeVideoUri.isNotBlank()) {
                SmartThumbnailManager.quantizeSeekTimestampMs(rawPos, playerState.durationMs)
            } else {
                null
            }
        }
    }

    LaunchedEffect(activeVideoUri, targetSeekBucketMs) {
        val bucket = targetSeekBucketMs
        if (bucket == null || activeVideoUri.isBlank()) {
            activeScrubBitmap = null
            prevScrubBitmap = null
            nextScrubBitmap = null
            return@LaunchedEffect
        }
        val (cachedPrev, cachedCenter, cachedNext) = playerManager.smartThumbnailManager.getCachedScrubbingFilmstrip(
            uriString = activeVideoUri,
            positionMs = bucket,
            durationMs = playerState.durationMs,
            widthPx = 280,
            heightPx = 158
        )
        if (cachedPrev != null) prevScrubBitmap = cachedPrev
        if (cachedNext != null) nextScrubBitmap = cachedNext
        if (cachedCenter != null) {
            activeScrubBitmap = cachedCenter
            return@LaunchedEffect
        }
        // Debounce uncached frame decodes during rapid finger scrubbing
        delay(42L)
        val decoded = playerManager.smartThumbnailManager.getScrubbingThumbnail(
            uriString = activeVideoUri,
            positionMs = bucket,
            durationMs = playerState.durationMs,
            widthPx = 280,
            heightPx = 158
        )
        if (decoded != null) {
            activeScrubBitmap = decoded
        }
        val (updatedPrev, _, updatedNext) = playerManager.smartThumbnailManager.getCachedScrubbingFilmstrip(
            uriString = activeVideoUri,
            positionMs = bucket,
            durationMs = playerState.durationMs,
            widthPx = 280,
            heightPx = 158
        )
        prevScrubBitmap = updatedPrev
        nextScrubBitmap = updatedNext
    }

    // Dialog & Bottom Sheet states
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showDetailsDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showQualityDecoderSheet by remember { mutableStateOf(false) }
    var showVideoFiltersSheet by remember { mutableStateOf(false) }
    var showChaptersSheet by remember { mutableStateOf(false) }

    val activeVideoIdForChapters = playerState.currentVideo?.id ?: currentVideo?.id ?: videoId
    val videoChapters by remember(activeVideoIdForChapters) {
        viewModel.observeChapters(activeVideoIdForChapters)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val activeStreamEntity = remember(networkStreams, playerState.currentVideo?.id, videoId) {
        val id = playerState.currentVideo?.id ?: videoId
        if (NetworkStreamUtils.isStreamVideoId(id)) {
            val streamId = NetworkStreamUtils.streamIdFromVideoId(id)
            networkStreams.find { it.id == streamId }
        } else null
    }

    val activeEpgPair = remember(activeStreamEntity, epgEntries) {
        val channelId = activeStreamEntity?.epgChannelId?.takeIf { it.isNotBlank() } ?: return@remember null
        val now = System.currentTimeMillis()
        val progs = epgEntries
            .filter { it.channelId.equals(channelId, ignoreCase = true) }
            .map {
                ParsedEpgProgramme(
                    channelId = it.channelId,
                    title = it.title,
                    description = it.description,
                    startMs = it.startMs,
                    stopMs = it.stopMs
                )
            }
        if (progs.isEmpty()) null else EpgXmltvParser.findNowAndNext(progs, now)
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    val hasOpenPlayerModal = showAudioSheet || showSubtitleSheet || showEqualizerSheet ||
        showSleepTimerDialog || showDetailsDialog || showSpeedDialog || showQueueSheet || showMoreMenu ||
        showQualityDecoderSheet || showVideoFiltersSheet || showChaptersSheet

    // Root Full-Screen Canvas with Responsive Container Metrics & TV Remote / Keyboard Support
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(playerFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // TV remote Up/Down channel zapping for IPTV stream queues when controls are hidden
                if (playerState.isNetworkStream && playerState.queueItems.size > 1 && !areControlsVisible && !hasOpenPlayerModal) {
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        android.view.KeyEvent.KEYCODE_DPAD_UP,
                        android.view.KeyEvent.KEYCODE_CHANNEL_UP -> {
                            playerManager.playPreviousInQueue()
                            gestureHudText = playerManager.uiState.value.currentVideo?.title
                            gestureHudIcon = Icons.Default.LiveTv
                            return@onPreviewKeyEvent true
                        }
                        android.view.KeyEvent.KEYCODE_DPAD_DOWN,
                        android.view.KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            playerManager.playNextInQueue()
                            gestureHudText = playerManager.uiState.value.currentVideo?.title
                            gestureHudIcon = Icons.Default.LiveTv
                            return@onPreviewKeyEvent true
                        }
                    }
                }
                val action = resolvePlayerRemoteKeyAction(
                    keyCode = keyEvent.nativeKeyEvent.keyCode,
                    controlsVisible = areControlsVisible,
                    hasOpenModal = hasOpenPlayerModal,
                    isPlaying = playerState.isPlaying,
                    focusOnInteractiveControl = false
                )
                when (action) {
                    PlayerRemoteKeyAction.NONE -> false
                    PlayerRemoteKeyAction.TOGGLE_PLAY_PAUSE -> {
                        playerManager.togglePlayPause()
                        areControlsVisible = true
                        true
                    }
                    PlayerRemoteKeyAction.PLAY -> {
                        if (!playerState.isPlaying) playerManager.togglePlayPause()
                        areControlsVisible = true
                        true
                    }
                    PlayerRemoteKeyAction.PAUSE -> {
                        if (playerState.isPlaying) playerManager.togglePlayPause()
                        areControlsVisible = true
                        true
                    }
                    PlayerRemoteKeyAction.SEEK_BACKWARD_10S -> {
                        val stepMs = preferences.doubleTapSeekSeconds.coerceAtLeast(5) * 1000L
                        playerManager.seekDelta(-stepMs)
                        areControlsVisible = true
                        true
                    }
                    PlayerRemoteKeyAction.SEEK_FORWARD_10S -> {
                        val stepMs = preferences.doubleTapSeekSeconds.coerceAtLeast(5) * 1000L
                        playerManager.seekDelta(stepMs)
                        areControlsVisible = true
                        true
                    }
                    PlayerRemoteKeyAction.NEXT_VIDEO -> {
                        viewModel.playNext()
                        areControlsVisible = true
                        true
                    }
                    PlayerRemoteKeyAction.PREVIOUS_VIDEO -> {
                        viewModel.playPrevious()
                        areControlsVisible = true
                        true
                    }
                    PlayerRemoteKeyAction.VOLUME_UP -> {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                        true
                    }
                    PlayerRemoteKeyAction.VOLUME_DOWN -> {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                        true
                    }
                    PlayerRemoteKeyAction.TOGGLE_MUTE -> {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                        true
                    }
                    PlayerRemoteKeyAction.SHOW_CONTROLS -> {
                        areControlsVisible = true
                        true
                    }
                    PlayerRemoteKeyAction.TOGGLE_CONTROLS -> {
                        areControlsVisible = !areControlsVisible
                        true
                    }
                    PlayerRemoteKeyAction.CLOSE_MODAL_OR_EXIT -> {
                        when {
                            showMoreMenu -> showMoreMenu = false
                            showQueueSheet -> showQueueSheet = false
                            showChaptersSheet -> showChaptersSheet = false
                            showVideoFiltersSheet -> showVideoFiltersSheet = false
                            showQualityDecoderSheet -> showQualityDecoderSheet = false
                            showEqualizerSheet -> showEqualizerSheet = false
                            showSubtitleSheet -> showSubtitleSheet = false
                            showAudioSheet -> showAudioSheet = false
                            showSpeedDialog -> showSpeedDialog = false
                            showSleepTimerDialog -> showSleepTimerDialog = false
                            showDetailsDialog -> showDetailsDialog = false
                            else -> onBack()
                        }
                        true
                    }
                    PlayerRemoteKeyAction.STOP_AND_EXIT -> {
                        if (playerState.isPlaying) playerManager.togglePlayPause()
                        onBack()
                        true
                    }
                }
            }
            .graphicsLayer {
                val dy = dismissTranslationY.value
                translationY = dy
                if (dy > 0f) {
                    val frac = (dy / 560f).coerceIn(0f, 1f)
                    val dismissScale = 1f - (frac * 0.08f)
                    scaleX = dismissScale
                    scaleY = dismissScale
                    alpha = 1f - (frac * 0.30f)
                }
            }
            .background(Color.Black)
            .testTag("player_screen_root")
    ) {
        val metrics = remember(maxWidth, maxHeight, deviceProfile.isTvDevice) {
            computeAdaptiveMetrics(maxWidth, maxHeight, isTvDevice = deviceProfile.isTvDevice)
        }

        // 1. ExoPlayer Full-Screen Video Surface (+ optional Ambient Glow & 360 Spherical Surface)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    if (!isInPipMode) {
                        videoSurfaceRect = coords.boundsInWindow().toAndroidRectF().toRect()
                    }
                }
                .graphicsLayer {
                    scaleX = zoomScale.value
                    scaleY = zoomScale.value
                    translationX = zoomOffset.value.x
                    translationY = zoomOffset.value.y
                }
        ) {
            if (!playerState.isAudioOnly) {
                AmbientGlowLayer(
                    enabled = preferences.ambientModeEnabled && !isInPipMode,
                    isPlaying = playerState.isPlaying,
                    playerView = activePlayerView,
                    videoId = currentVideo?.id ?: videoId,
                    modifier = Modifier.fillMaxSize()
                )
                val useTextureForFilters = !playerState.is360ModeEnabled && !playerState.videoFilter.isNeutral
                key(playerState.is360ModeEnabled, useTextureForFilters, sphericalRecenterNonce) {
                    AndroidView(
                        factory = { ctx ->
                            val view = when {
                                playerState.is360ModeEnabled -> {
                                    LayoutInflater.from(ctx).inflate(R.layout.player_view_spherical, null, false) as PlayerView
                                }
                                useTextureForFilters -> {
                                    LayoutInflater.from(ctx).inflate(R.layout.player_view_texture, null, false) as PlayerView
                                }
                                else -> PlayerView(ctx)
                            }
                            view.apply {
                                player = playerManager.exoPlayer
                                useController = false
                                resizeMode = playerState.resizeMode.value
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                val surfaceBg = if (preferences.ambientModeEnabled) {
                                    android.graphics.Color.TRANSPARENT
                                } else {
                                    android.graphics.Color.BLACK
                                }
                                setShutterBackgroundColor(surfaceBg)
                                setBackgroundColor(surfaceBg)
                                if (Build.VERSION.SDK_INT >= 34 && !useTextureForFilters) {
                                    runCatching { setEnableComposeSurfaceSyncWorkaround(true) }
                                }
                                applyVideoFilterToPlayerView(this, playerState.videoFilter)
                                activePlayerView = this
                                syncSphericalViewSensorState(
                                    playerView = this,
                                    useGyro = playerState.is360ModeEnabled && playerState.is360GyroEnabled && hasGyroSensor
                                )
                                if (playerState.is360ModeEnabled) {
                                    resumeSphericalPlayerView(this)
                                }
                                applySubtitleAppearanceToPlayerView(
                                    playerView = this,
                                    fontSizeSp = preferences.subtitleFontSizeSp,
                                    fontColorHex = preferences.subtitleFontColor,
                                    bgOpacity = preferences.subtitleBgOpacity,
                                    isBold = preferences.subtitleBold,
                                    edgeStyle = preferences.subtitleEdgeStyle,
                                    bottomMarginDp = preferences.subtitleBottomMarginDp
                                )
                            }
                        },
                        update = { view ->
                            if (activePlayerView !== view) activePlayerView = view
                            if (view.player !== playerManager.exoPlayer) {
                                view.player = playerManager.exoPlayer
                            }
                            view.resizeMode = playerState.resizeMode.value
                            val surfaceBg = if (preferences.ambientModeEnabled) {
                                android.graphics.Color.TRANSPARENT
                            } else {
                                android.graphics.Color.BLACK
                            }
                            view.setShutterBackgroundColor(surfaceBg)
                            view.setBackgroundColor(surfaceBg)
                            applyVideoFilterToPlayerView(view, playerState.videoFilter)
                            syncSphericalViewSensorState(
                                playerView = view,
                                useGyro = playerState.is360ModeEnabled && playerState.is360GyroEnabled && hasGyroSensor
                            )
                            if (playerState.is360ModeEnabled) {
                                resumeSphericalPlayerView(view)
                            }
                            applySubtitleAppearanceToPlayerView(
                                playerView = view,
                                fontSizeSp = preferences.subtitleFontSizeSp,
                                fontColorHex = preferences.subtitleFontColor,
                                bgOpacity = preferences.subtitleBgOpacity,
                                isBold = preferences.subtitleBold,
                                edgeStyle = preferences.subtitleEdgeStyle,
                                bottomMarginDp = preferences.subtitleBottomMarginDp
                            )
                        },
                        onRelease = { view ->
                            if (playerState.is360ModeEnabled) {
                                pauseSphericalPlayerView(view)
                            }
                            runCatching {
                                view.videoSurfaceView?.setLayerType(android.view.View.LAYER_TYPE_NONE, null)
                            }
                            view.player = null
                            if (activePlayerView === view) activePlayerView = null
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("player_video_surface")
                    )
                }
                if (playerState.is360ModeEnabled && !playerState.videoFilter.isNeutral) {
                    val warmthAlpha = (abs(playerState.videoFilter.warmth) * 0.28f).coerceIn(0f, 0.25f)
                    val tintColor = if (playerState.videoFilter.warmth >= 0f) Color(0xFFFFA726) else Color(0xFF42A5F5)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(tintColor.copy(alpha = warmthAlpha))
                    )
                }
                SphericalRawGyroFallbackEffect(
                    enabled = !isInPipMode && playerState.is360ModeEnabled && playerState.is360GyroEnabled && !playerState.isAudioOnly,
                    playerView = activePlayerView
                )
                AmbientPerimeterWash(
                    enabled = preferences.ambientModeEnabled && !isInPipMode,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Audio-Only Mode Ambient Artwork UI (zero-lag static vignette instead of real-time RenderEffect blur)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0B0D13))
                ) {
                    currentVideo?.let { artVideo ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(0.24f)
                        ) {
                            VideoThumbnail(
                                video = artVideo,
                                showDuration = false,
                                showBadges = false,
                                showProgressBar = false,
                                cornerShape = RoundedCornerShape(0.dp),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xC20B0D13),
                                        Color(0xD411141F),
                                        Color(0xF00B0D13)
                                    )
                                )
                            )
                    )

                    if (isLandscape) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                                .padding(top = 56.dp, start = 28.dp, end = 28.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF171A29),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                shadowElevation = 12.dp,
                                modifier = Modifier.size(88.dp)
                            ) {
                                if (currentVideo != null) {
                                    VideoThumbnail(
                                        video = currentVideo,
                                        showDuration = false,
                                        showBadges = false,
                                        showProgressBar = false,
                                        cornerShape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.MusicNote,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(38.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.widthIn(max = 360.dp)) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Headphones,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "AUDIO-ONLY MODE",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            letterSpacing = 0.6.sp
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = currentVideo?.title ?: "Audio Playback",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = currentVideo?.folderName?.ifBlank { "To Watch" } ?: "To Watch",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        val artworkScale by animateFloatAsState(
                            targetValue = if (areControlsVisible) 0.80f else 1.0f,
                            animationSpec = if (reducedMotion) snap() else MotionSpecs.CupertinoGlideSpring,
                            label = "audio_artwork_scale"
                        )
                        val artworkShiftPx by animateFloatAsState(
                            targetValue = if (areControlsVisible) -with(density) { 10.dp.toPx() } else with(density) { 18.dp.toPx() },
                            animationSpec = if (reducedMotion) snap() else MotionSpecs.CupertinoGlideSpring,
                            label = "audio_artwork_shift"
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                                .padding(
                                    top = 92.dp,
                                    start = 28.dp,
                                    end = 28.dp
                                )
                                .graphicsLayer {
                                    translationY = artworkShiftPx
                                },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = Color(0xFF171A29),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                shadowElevation = 16.dp,
                                modifier = Modifier
                                    .size(176.dp)
                                    .graphicsLayer {
                                        scaleX = artworkScale
                                        scaleY = artworkScale
                                    }
                            ) {
                                if (currentVideo != null) {
                                    VideoThumbnail(
                                        video = currentVideo,
                                        showDuration = false,
                                        showBadges = false,
                                        showProgressBar = false,
                                        cornerShape = RoundedCornerShape(22.dp),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.MusicNote,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(64.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Headphones,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "AUDIO-ONLY MODE",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        letterSpacing = 0.7.sp
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = currentVideo?.title ?: "Audio Playback",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = currentVideo?.folderName?.ifBlank { "To Watch" } ?: "To Watch",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 2. Unified Gesture Detector Layer (Edge-safe Seek, Brightness, Volume, Center Swipe-Down Dismiss, Bounded Pinch Zoom + 1-Finger Pan, Long-Press 2X, Fast Tap)
        var pendingTapJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        val gestureScope = rememberCoroutineScope()
        val edgeMarginPx = remember(density) { with(density) { 20.dp.toPx() } }
        val touchSlop = viewConfiguration.touchSlop

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(
                    playerState.isLocked,
                    playerState.gestureLockMode,
                    playerState.is360ModeEnabled,
                    playerState.isAudioOnly,
                    preferences.gesturesEnabled,
                    preferences.brightnessGestureEnabled,
                    preferences.volumeGestureEnabled,
                    preferences.seekGestureEnabled,
                    preferences.pinchZoomEnabled,
                    preferences.swipeDismissEnabled,
                    preferences.gestureSensitivity,
                    preferences.longPressSpeed,
                    preferences.rememberBrightness,
                    preferences.volumeBoostEnabled,
                    isInPipMode
                ) {
                    if (isInPipMode) return@pointerInput

                    if (playerState.isLocked) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downPos = down.position
                            var movedTooFar = false
                            while (true) {
                                val ev = awaitPointerEvent()
                                val active = ev.changes.filter { it.pressed }
                                if (active.isEmpty()) break
                                for (change in active) {
                                    if (hypot(change.position.x - downPos.x, change.position.y - downPos.y) > touchSlop) {
                                        movedTooFar = true
                                    }
                                }
                            }
                            if (!movedTooFar) {
                                lockedRevealNonce++
                                if (playerState.gestureLockMode == GestureLockMode.GESTURES_ONLY) {
                                    areControlsVisible = !areControlsVisible
                                }
                            }
                        }
                        return@pointerInput
                    }

                    val sensitivityMult = PlayerGestureMath.resolveGestureSensitivityMultiplier(preferences.gestureSensitivity)
                    val boostGlideSpanPx = with(density) { 260.dp.toPx() }
                    val preBoostSlopPx = touchSlop * 1.45f
                    val queuePeekTriggerPx = with(density) { 72.dp.toPx() }

                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val startPos = firstDown.position
                        var lastKnownPosX = startPos.x
                        val startsInEdgeZone = PlayerGestureMath.isWithinEdgeExclusionZone(
                            x = startPos.x,
                            y = startPos.y,
                            width = size.width.toFloat(),
                            height = size.height.toFloat(),
                            edgeMarginPx = edgeMarginPx
                        )
                        var isMultiTouch = false
                        var isDragging = false
                        var isZoomPanning = false
                        var is360Panning = false
                        var sphericalDownTimeMs = 0L
                        var lastSphericalPos = startPos
                        var isLongPressActive = false
                        var lastBoostHapticQuarter = -1
                        var previousPinchDistance = 0f
                        var previousCentroid = startPos
                        var brightnessDragBase = currentBrightnessLevel
                        var brightnessDragDeltaY = 0f
                        var lastBrightnessDetent = -1
                        var volumeDragBase = 0f
                        var volumeCombinedBasePercent = 50f
                        var volumeBoostDragDeltaY = 0f
                        var volumeDragMax = 15
                        var volumeLastApplied = -1
                        var lastVolumeMilestone = -1
                        var dismissDragY = 0f
                        val velocityTracker = VelocityTracker()

                        val longPressJob = if (!startsInEdgeZone && preferences.gesturesEnabled) {
                            gestureScope.launch {
                                delay(260L)
                                if (!isDragging && !isMultiTouch && !isZoomPanning && !is360Panning && !playerState.isLocked && zoomScale.value <= 1.05f) {
                                    isLongPressActive = true
                                    preBoostSpeed = playerState.playbackSpeed
                                    val baseBoost = preferences.longPressSpeed.coerceIn(1.25f, 3.5f)
                                    activeBoostSpeed = baseBoost
                                    lastBoostHapticQuarter = (baseBoost * 4f).toInt()
                                    boostDragStartX = lastKnownPosX
                                    playerManager.setPlaybackSpeed(baseBoost)
                                    is2xBoosting = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            }
                        } else null

                        try {
                            do {
                                val event = awaitPointerEvent()
                                val pressedPointers = event.changes.filter { it.pressed }

                                if (pressedPointers.size >= 2) {
                                    longPressJob?.cancel()
                                    if (is360Panning) {
                                        dispatchTouchToSphericalSurface(
                                            playerView = activePlayerView,
                                            downTimeMs = sphericalDownTimeMs,
                                            eventTimeMs = SystemClock.uptimeMillis(),
                                            action = MotionEvent.ACTION_CANCEL,
                                            x = lastSphericalPos.x,
                                            y = lastSphericalPos.y
                                        )
                                        is360Panning = false
                                    }
                                    if (isLongPressActive) {
                                        playerManager.setPlaybackSpeed(preBoostSpeed)
                                        is2xBoosting = false
                                        isLongPressActive = false
                                    }
                                    if (isDragging) {
                                        isDragging = false
                                        dragGestureMode = DragGestureMode.NONE
                                    }
                                    isZoomPanning = false
                                    isMultiTouch = true

                                    if (preferences.gesturesEnabled && preferences.pinchZoomEnabled) {
                                        val p1 = pressedPointers[0].position
                                        val p2 = pressedPointers[1].position
                                        val currentDist = hypot(p1.x - p2.x, p1.y - p2.y)
                                        val currentCentroid = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)

                                        if (previousPinchDistance > 0f && currentDist > 0f) {
                                            val factor = currentDist / previousPinchDistance
                                            val pan = currentCentroid - previousCentroid
                                            val newScale = (zoomScale.value * factor).coerceIn(1.0f, 4.0f)
                                            val nextOffset = if (newScale > 1.0f) {
                                                val (cx, cy) = PlayerGestureMath.clampZoomPanOffset(
                                                    offsetX = zoomOffset.value.x + pan.x,
                                                    offsetY = zoomOffset.value.y + pan.y,
                                                    scale = newScale,
                                                    viewportWidth = size.width.toFloat(),
                                                    viewportHeight = size.height.toFloat()
                                                )
                                                Offset(cx, cy)
                                            } else {
                                                Offset.Zero
                                            }
                                            gestureScope.launch {
                                                zoomScale.snapTo(newScale)
                                                zoomOffset.snapTo(nextOffset)
                                            }
                                        }
                                        previousPinchDistance = currentDist
                                        previousCentroid = currentCentroid
                                    }
                                    event.changes.forEach { it.consume() }
                                } else if (pressedPointers.size == 1 && !isMultiTouch && !startsInEdgeZone) {
                                    val currentChange = pressedPointers[0]
                                    lastKnownPosX = currentChange.position.x
                                    val deltaFromStart = currentChange.position - startPos
                                    val distance = hypot(deltaFromStart.x, deltaFromStart.y)

                                    if (isLongPressActive) {
                                        val nextBoost = PlayerGestureMath.computeFluidBoostSpeed(
                                            baseBoostSpeed = preferences.longPressSpeed.coerceIn(1.25f, 3.5f),
                                            dragDeltaX = currentChange.position.x - boostDragStartX,
                                            fullSpanPx = boostGlideSpanPx
                                        )
                                        if (abs(nextBoost - activeBoostSpeed) >= 0.01f) {
                                            activeBoostSpeed = nextBoost
                                            playerManager.setPlaybackSpeed(nextBoost)
                                            val quarter = (nextBoost * 4f).toInt()
                                            if (quarter != lastBoostHapticQuarter) {
                                                lastBoostHapticQuarter = quarter
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                        currentChange.consume()
                                    } else {
                                        val activeSlop = if (longPressJob?.isActive == true) preBoostSlopPx else touchSlop
                                        if (!isDragging && !isZoomPanning && !is360Panning && distance > activeSlop) {
                                            longPressJob?.cancel()

                                            if (zoomScale.value > 1.05f && preferences.gesturesEnabled && preferences.pinchZoomEnabled) {
                                                // Single-finger pan when already zoomed in
                                                isZoomPanning = true
                                            } else if (playerState.is360ModeEnabled && !playerState.isAudioOnly) {
                                                is360Panning = true
                                                sphericalDownTimeMs = SystemClock.uptimeMillis()
                                                lastSphericalPos = startPos
                                                dispatchTouchToSphericalSurface(
                                                    playerView = activePlayerView,
                                                    downTimeMs = sphericalDownTimeMs,
                                                    eventTimeMs = sphericalDownTimeMs,
                                                    action = MotionEvent.ACTION_DOWN,
                                                    x = startPos.x,
                                                    y = startPos.y
                                                )
                                            } else if (preferences.gesturesEnabled) {
                                                isDragging = true
                                                dragStartOffset = startPos
                                                accumulatedDragX = 0f
                                                accumulatedDragY = 0f
                                                seekStartPositionMs = playerManager.exoPlayer.currentPosition
                                                seekPreviewPositionMs = seekStartPositionMs

                                                val totalDx = abs(deltaFromStart.x)
                                                val totalDy = abs(deltaFromStart.y)
                                                if (totalDx > totalDy) {
                                                    if (preferences.seekGestureEnabled) {
                                                        dragGestureMode = DragGestureMode.SEEK
                                                        showSeekHud = true
                                                    } else {
                                                        dragGestureMode = DragGestureMode.NONE
                                                    }
                                                } else {
                                                    when {
                                                        startPos.x < size.width * 0.35f -> {
                                                            if (preferences.brightnessGestureEnabled) {
                                                                dragGestureMode = DragGestureMode.BRIGHTNESS
                                                                showBrightnessHud = true
                                                                val lpBrightness = resolveActivity()?.window?.attributes?.screenBrightness ?: -1f
                                                                brightnessDragBase = if (lpBrightness >= 0f) {
                                                                    lpBrightness.coerceIn(0.01f, 1.0f)
                                                                } else {
                                                                    try {
                                                                        (android.provider.Settings.System.getInt(
                                                                            context.contentResolver,
                                                                            android.provider.Settings.System.SCREEN_BRIGHTNESS
                                                                        ) / 255f).coerceIn(0.01f, 1.0f)
                                                                    } catch (_: Exception) {
                                                                        0.5f
                                                                    }
                                                                }
                                                                brightnessDragDeltaY = 0f
                                                                currentBrightnessLevel = brightnessDragBase
                                                                lastBrightnessDetent = (brightnessDragBase * 100f).toInt() / 50
                                                            } else {
                                                                dragGestureMode = DragGestureMode.NONE
                                                            }
                                                        }
                                                        startPos.x > size.width * 0.65f -> {
                                                            if (preferences.volumeGestureEnabled) {
                                                                dragGestureMode = DragGestureMode.VOLUME
                                                                showVolumeHud = true
                                                                try {
                                                                    volumeDragMax = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                                                    val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                                                    volumeDragBase = curVol.toFloat()
                                                                    volumeLastApplied = curVol
                                                                    val hwPercent = ((curVol.toFloat() / volumeDragMax) * 100f)
                                                                    val activeBoost = playerManager.equalizerController.state.volumeBoostPercent.coerceIn(100, 200)
                                                                    volumeCombinedBasePercent = if (preferences.volumeBoostEnabled && curVol >= volumeDragMax && activeBoost > 100) {
                                                                        activeBoost.toFloat()
                                                                    } else {
                                                                        hwPercent
                                                                    }
                                                                    volumeBoostDragDeltaY = 0f
                                                                    lastVolumeMilestone = when {
                                                                        volumeCombinedBasePercent >= 198f -> 2
                                                                        volumeCombinedBasePercent in 98f..102f -> 1
                                                                        volumeCombinedBasePercent <= 1f -> 0
                                                                        else -> -1
                                                                    }
                                                                    currentVolumePercent = volumeCombinedBasePercent.toInt()
                                                                } catch (_: Exception) {
                                                                    volumeDragBase = 7f
                                                                    volumeCombinedBasePercent = 50f
                                                                    volumeBoostDragDeltaY = 0f
                                                                }
                                                            } else {
                                                                dragGestureMode = DragGestureMode.NONE
                                                            }
                                                        }
                                                        deltaFromStart.y > 0f -> {
                                                            if (preferences.swipeDismissEnabled) {
                                                                dragGestureMode = DragGestureMode.DISMISS
                                                                dismissDragY = 0f
                                                                velocityTracker.resetTracking()
                                                            } else {
                                                                dragGestureMode = DragGestureMode.NONE
                                                            }
                                                        }
                                                        deltaFromStart.y < 0f -> {
                                                            if (preferences.swipeDismissEnabled) {
                                                                dragGestureMode = DragGestureMode.QUEUE_PEEK
                                                                queuePeekDragY = 0f
                                                            } else {
                                                                dragGestureMode = DragGestureMode.NONE
                                                            }
                                                        }
                                                        else -> {
                                                            dragGestureMode = DragGestureMode.NONE
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        if (is360Panning) {
                                            lastSphericalPos = currentChange.position
                                            dispatchTouchToSphericalSurface(
                                                playerView = activePlayerView,
                                                downTimeMs = sphericalDownTimeMs,
                                                eventTimeMs = SystemClock.uptimeMillis(),
                                                action = MotionEvent.ACTION_MOVE,
                                                x = lastSphericalPos.x,
                                                y = lastSphericalPos.y
                                            )
                                            currentChange.consume()
                                        } else if (isZoomPanning) {
                                            val changeDelta = currentChange.positionChange()
                                            val (cx, cy) = PlayerGestureMath.clampZoomPanOffset(
                                                offsetX = zoomOffset.value.x + changeDelta.x,
                                                offsetY = zoomOffset.value.y + changeDelta.y,
                                                scale = zoomScale.value,
                                                viewportWidth = size.width.toFloat(),
                                                viewportHeight = size.height.toFloat()
                                            )
                                            gestureScope.launch {
                                                zoomOffset.snapTo(Offset(cx, cy))
                                            }
                                            currentChange.consume()
                                        } else if (isDragging && dragGestureMode != DragGestureMode.NONE) {
                                            val changeDelta = currentChange.positionChange()
                                            val screenWidth = size.width.coerceAtLeast(1)
                                            val screenHeight = size.height.coerceAtLeast(1)

                                            when (dragGestureMode) {
                                                DragGestureMode.SEEK -> {
                                                    showSeekHud = true
                                                    accumulatedDragX += changeDelta.x * sensitivityMult
                                                    val duration = playerManager.exoPlayer.duration.coerceAtLeast(1L)
                                                    val scrubRangeMs = (duration * 0.25f).toLong().coerceIn(60_000L, 600_000L)
                                                    val msPerPixel = scrubRangeMs.toFloat() / screenWidth
                                                    val deltaMs = (accumulatedDragX * msPerPixel).toLong()
                                                    seekPreviewPositionMs = (seekStartPositionMs + deltaMs).coerceIn(0L, duration)
                                                }
                                                DragGestureMode.BRIGHTNESS -> {
                                                    showBrightnessHud = true
                                                    brightnessDragDeltaY -= changeDelta.y * sensitivityMult
                                                    val nextBrightness = (brightnessDragBase + (brightnessDragDeltaY / (screenHeight * 0.65f))).coerceIn(0.01f, 1.0f)
                                                    currentBrightnessLevel = nextBrightness
                                                    resolveActivity()?.window?.let { win ->
                                                        val lp = win.attributes
                                                        lp.screenBrightness = nextBrightness
                                                        win.attributes = lp
                                                    }
                                                    if (preferences.rememberBrightness) {
                                                        playerManager.rememberedBrightnessLevel = nextBrightness
                                                    }
                                                    val pct = (nextBrightness * 100f).toInt()
                                                    val detent = when {
                                                        pct <= 1 -> 0
                                                        pct >= 99 -> 2
                                                        pct in 48..52 -> 1
                                                        else -> -1
                                                    }
                                                    if (detent != -1 && detent != lastBrightnessDetent) {
                                                        lastBrightnessDetent = detent
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    } else if (detent == -1 && lastBrightnessDetent != -1) {
                                                        lastBrightnessDetent = -1
                                                    }
                                                }
                                                DragGestureMode.VOLUME -> {
                                                    showVolumeHud = true
                                                    volumeBoostDragDeltaY -= changeDelta.y * sensitivityMult
                                                    val targetCombined = PlayerGestureMath.computeUnifiedVolumeDragPercent(
                                                        baseCombinedPercent = volumeCombinedBasePercent,
                                                        dragDeltaY = volumeBoostDragDeltaY,
                                                        fullRangePx = screenHeight * 0.65f,
                                                        volumeBoostEnabled = preferences.volumeBoostEnabled
                                                    )
                                                    currentVolumePercent = targetCombined
                                                    val targetHwInt = if (targetCombined >= 100) {
                                                        volumeDragMax
                                                    } else {
                                                        ((targetCombined / 100f) * volumeDragMax).toInt().coerceIn(0, volumeDragMax)
                                                    }
                                                    if (targetHwInt != volumeLastApplied) {
                                                        try {
                                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetHwInt, 0)
                                                            volumeLastApplied = targetHwInt
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        } catch (_: Exception) {}
                                                    }
                                                    if (preferences.volumeBoostEnabled) {
                                                        val targetBoost = targetCombined.coerceIn(100, 200)
                                                        playerManager.equalizerController.setVolumeBoost(targetBoost)
                                                    } else {
                                                        playerManager.equalizerController.setVolumeBoost(100)
                                                    }
                                                    val milestone = when {
                                                        targetCombined >= 200 -> 2
                                                        targetCombined in 98..102 -> 1
                                                        targetCombined <= 0 -> 0
                                                        else -> -1
                                                    }
                                                    if (milestone != -1 && milestone != lastVolumeMilestone) {
                                                        lastVolumeMilestone = milestone
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    } else if (milestone == -1 && lastVolumeMilestone != -1) {
                                                        lastVolumeMilestone = -1
                                                    }
                                                }
                                                DragGestureMode.DISMISS -> {
                                                    dismissDragY = (dismissDragY + changeDelta.y).coerceAtLeast(0f)
                                                    velocityTracker.addPosition(currentChange.uptimeMillis, currentChange.position)
                                                    gestureScope.launch {
                                                        dismissTranslationY.snapTo(dismissDragY)
                                                    }
                                                }
                                                DragGestureMode.QUEUE_PEEK -> {
                                                    queuePeekDragY = (queuePeekDragY + changeDelta.y).coerceAtMost(0f)
                                                }
                                                DragGestureMode.NONE -> {}
                                            }
                                            currentChange.consume()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            longPressJob?.cancel()
                        }

                        // Finger(s) lifted
                        if (is360Panning) {
                            dispatchTouchToSphericalSurface(
                                playerView = activePlayerView,
                                downTimeMs = sphericalDownTimeMs,
                                eventTimeMs = SystemClock.uptimeMillis(),
                                action = MotionEvent.ACTION_UP,
                                x = lastSphericalPos.x,
                                y = lastSphericalPos.y
                            )
                        } else if (isMultiTouch || isZoomPanning) {
                            val snappedScale = PlayerGestureMath.resolveReleasedZoomScale(zoomScale.value)
                            val (clampedX, clampedY) = PlayerGestureMath.clampZoomPanOffset(
                                offsetX = zoomOffset.value.x,
                                offsetY = zoomOffset.value.y,
                                scale = snappedScale,
                                viewportWidth = size.width.toFloat(),
                                viewportHeight = size.height.toFloat()
                            )
                            gestureScope.launch {
                                launch {
                                    zoomScale.animateTo(snappedScale, MotionSpecs.CupertinoFloatSpring)
                                }
                                launch {
                                    zoomOffset.animateTo(
                                        if (snappedScale == 1.0f) Offset.Zero else Offset(clampedX, clampedY),
                                        spring(dampingRatio = 0.86f, stiffness = 420f)
                                    )
                                }
                            }
                        } else if (isLongPressActive) {
                            playerManager.setPlaybackSpeed(preBoostSpeed)
                            activeBoostSpeed = preferences.longPressSpeed.coerceIn(1.25f, 3.5f)
                            is2xBoosting = false
                        } else if (isDragging) {
                            when (dragGestureMode) {
                                DragGestureMode.SEEK -> {
                                    playerManager.seekTo(seekPreviewPositionMs)
                                }
                                DragGestureMode.VOLUME -> {
                                    if (preferences.volumeBoostEnabled) {
                                        val finalBoost = currentVolumePercent.coerceIn(100, 200)
                                        viewModel.setVolumeBoostLevelPercent(finalBoost)
                                    }
                                }
                                DragGestureMode.DISMISS -> {
                                    val velocityY = velocityTracker.calculateVelocity().y
                                    if (PlayerGestureMath.shouldDismissOnSwipeDown(
                                            translationY = dismissTranslationY.value,
                                            velocityY = velocityY,
                                            viewportHeight = size.height.toFloat()
                                        )
                                    ) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        gestureScope.launch {
                                            dismissTranslationY.animateTo(
                                                size.height.toFloat(),
                                                animationSpec = tween(170)
                                            )
                                            viewModel.handlePlayerScreenExited()
                                            onBack()
                                        }
                                    } else {
                                        gestureScope.launch {
                                            dismissTranslationY.animateTo(0f, MotionSpecs.CupertinoBounceSpring)
                                        }
                                    }
                                }
                                DragGestureMode.QUEUE_PEEK -> {
                                    if (queuePeekDragY < -queuePeekTriggerPx) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showQueueSheet = true
                                    }
                                    queuePeekDragY = 0f
                                }
                                else -> {}
                            }
                            dragGestureMode = DragGestureMode.NONE
                        } else {
                            // Single-touch Tap or Double Tap (still allowed cleanly even near edges)
                            if (pendingTapJob?.isActive == true) {
                                pendingTapJob?.cancel()
                                pendingTapJob = null

                                val screenWidth = size.width
                                val stepSec = preferences.doubleTapSeekSeconds
                                if (startPos.x < screenWidth * 0.35f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playerManager.seekDelta(-stepSec * 1000L)
                                    doubleTapAccumulatedSec = if (doubleTapSide == DoubleTapSide.LEFT) {
                                        doubleTapAccumulatedSec + stepSec
                                    } else {
                                        stepSec
                                    }
                                    doubleTapSide = DoubleTapSide.LEFT
                                } else if (startPos.x > screenWidth * 0.65f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playerManager.seekDelta(stepSec * 1000L)
                                    doubleTapAccumulatedSec = if (doubleTapSide == DoubleTapSide.RIGHT) {
                                        doubleTapAccumulatedSec + stepSec
                                    } else {
                                        stepSec
                                    }
                                    doubleTapSide = DoubleTapSide.RIGHT
                                } else {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val willPlay = !playerState.isPlaying
                                    centerDoubleTapPlaying = willPlay
                                    playerManager.togglePlayPause()
                                    doubleTapSide = DoubleTapSide.CENTER
                                }
                            } else {
                                // Fast 210ms single-tap window for crisp iOS-like HUD response
                                pendingTapJob = gestureScope.launch {
                                    delay(210L)
                                    areControlsVisible = !areControlsVisible
                                }
                            }
                        }
                    }
                }
        )

        // 3. Floating Screen Lock / Unlock Button (Appearance-synced, auto-hides while locked & reveals briefly on tap)
        val lockInteraction = remember { MutableInteractionSource() }
        val lockButtonVisible = PlayerGestureMath.resolveLockButtonVisibility(
            isLocked = playerState.isLocked,
            areControlsVisible = areControlsVisible,
            lockedRevealActive = isLockedOverlayVisible,
            isInPipMode = isInPipMode
        )
        val lockBgColor by animateColorAsState(
            targetValue = when {
                playerState.isLocked -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
                isAmoledTheme -> Color.Black.copy(alpha = 0.78f)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
            },
            animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
            label = "player_lock_bg"
        )
        val lockBorderColor by animateColorAsState(
            targetValue = if (playerState.isLocked) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            },
            animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
            label = "player_lock_border"
        )
        val lockIconTint by animateColorAsState(
            targetValue = if (playerState.isLocked) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
            label = "player_lock_tint"
        )
        AnimatedVisibility(
            visible = lockButtonVisible,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(180)) + scaleIn(initialScale = 0.90f, animationSpec = MotionSpecs.CupertinoFloatSpring),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(150)) + scaleOut(targetScale = 0.90f, animationSpec = MotionSpecs.CupertinoFloatSpring),
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                .padding(
                    top = if (metrics.isShortHeight) 50.dp else 64.dp,
                    start = if (metrics.isNarrowPhone) 10.dp else 14.dp
                )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .applePressScale(lockInteraction, pressedScale = 0.88f)
                        .clickable(
                            interactionSource = lockInteraction,
                            indication = ripple(bounded = false, radius = 24.dp)
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val nextLocked = !playerState.isLocked
                            playerManager.setScreenLocked(nextLocked)
                            if (!nextLocked) {
                                areControlsVisible = true
                            }
                        }
                        .testTag("player_screen_lock_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = lockBgColor,
                        border = BorderStroke(1.dp, lockBorderColor),
                        shadowElevation = 6.dp,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (playerState.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = if (playerState.isLocked) "Unlock Screen" else "Lock Screen",
                                tint = lockIconTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                if (playerState.isLocked) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                playerManager.setScreenLocked(false)
                                areControlsVisible = true
                            }
                            .testTag("player_screen_unlock_hint")
                    ) {
                        Text(
                            text = stringResource(R.string.screen_locked_hint),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val nextMode = playerState.gestureLockMode.toggled()
                                viewModel.setGestureLockMode(nextMode)
                                lockedRevealNonce++
                                if (nextMode == GestureLockMode.GESTURES_ONLY) {
                                    areControlsVisible = true
                                }
                            }
                            .testTag("player_lock_mode_toggle_btn")
                    ) {
                        Text(
                            text = if (playerState.gestureLockMode == GestureLockMode.FULL) {
                                stringResource(R.string.lock_mode_full)
                            } else {
                                stringResource(R.string.lock_mode_gestures_only)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }

        // 4. Double-Tap Animated Wave Overlay (Left Rewind, Right Forward, Center Play/Pause Ripple)
        AnimatedVisibility(
            visible = !isInPipMode && doubleTapSide != null,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(140)),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(200)),
            modifier = Modifier.align(
                when (doubleTapSide) {
                    DoubleTapSide.LEFT -> Alignment.CenterStart
                    DoubleTapSide.RIGHT -> Alignment.CenterEnd
                    else -> Alignment.Center
                }
            )
        ) {
            doubleTapSide?.let { side ->
                DoubleTapWaveOverlay(
                    side = side,
                    seconds = doubleTapAccumulatedSec,
                    isPlayingAfterTap = centerDoubleTapPlaying
                )
            }
        }

        // 5. Stacked Top-Center Dynamic HUD Pills (Speed Boost, 360° Mode, Zoom Reset — zero overlap)
        val zoomResetInteraction = remember { MutableInteractionSource() }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .padding(top = if (metrics.isShortHeight) 14.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = !isInPipMode && is2xBoosting,
                enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(150)) + scaleIn(initialScale = 0.88f, animationSpec = MotionSpecs.CupertinoBounceSpring),
                exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(150)) + scaleOut(targetScale = 0.88f, animationSpec = MotionSpecs.CupertinoFloatSpring)
            ) {
                SpeedBoostBadge(boostSpeed = activeBoostSpeed)
            }

            Mode360StatusPill(
                visible = !isInPipMode && playerState.is360ModeEnabled && !playerState.isAudioOnly && !playerState.isLocked && (areControlsVisible || !playerState.isPlaying),
                isGyroEnabled = playerState.is360GyroEnabled,
                hasGyroSensor = hasGyroSensor,
                onToggleGyro = {
                    val nextGyro = !playerState.is360GyroEnabled
                    playerManager.set360GyroEnabled(nextGyro)
                    gestureHudText = if (nextGyro && hasGyroSensor) "360° Gyro + Touch On" else "360° Touch Drag Mode"
                    gestureHudIcon = Icons.Default.Explore
                },
                onRecenter = {
                    sphericalRecenterNonce++
                    gestureHudText = "360° View Centered"
                    gestureHudIcon = Icons.Default.CenterFocusStrong
                },
                onExit360 = {
                    playerManager.set360ModeEnabled(false)
                    gestureHudText = "360° View Off"
                    gestureHudIcon = Icons.Default.Explore
                }
            )

            // Compact A-B Loop Status Pill (visible only while A or B is set)
            val loopStart = playerState.abLoopStartMs
            val loopEnd = playerState.abLoopEndMs
            AnimatedVisibility(
                visible = !isInPipMode && loopStart != null && !playerState.isLocked && (areControlsVisible || loopEnd != null),
                enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(150)) + scaleIn(initialScale = 0.88f, animationSpec = MotionSpecs.CupertinoFloatSpring),
                exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(140)) + scaleOut(targetScale = 0.88f)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0B0D13).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.72f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val msg = playerManager.stepAbLoop()
                            gestureHudText = msg
                            gestureHudIcon = Icons.Default.Repeat
                        }
                        .testTag("player_ab_loop_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Repeat,
                            contentDescription = "A-B Loop",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        val label = when {
                            loopStart != null && loopEnd != null ->
                                "A–B  ${MediaRepository.formatDuration(loopStart)} – ${MediaRepository.formatDuration(loopEnd)}"
                            loopStart != null ->
                                "A: ${MediaRepository.formatDuration(loopStart)} • Tap to set B"
                            else -> "A-B Loop"
                        }
                        Text(
                            text = label,
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                playerManager.clearAbLoop()
                                gestureHudText = "A-B Loop: Off"
                                gestureHudIcon = Icons.Default.Repeat
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("player_ab_loop_clear_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.ab_loop_clear),
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Compact Sleep Timer Live Countdown Pill (visible only while active & controls shown)
            val sleepActive = playerState.sleepTimerModeEndOfVideo || playerState.sleepTimerSecondsRemaining > 0
            AnimatedVisibility(
                visible = !isInPipMode && sleepActive && !playerState.isLocked && areControlsVisible,
                enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(150)) + scaleIn(initialScale = 0.88f, animationSpec = MotionSpecs.CupertinoFloatSpring),
                exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(140)) + scaleOut(targetScale = 0.88f)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0B0D13).copy(alpha = 0.86f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showSleepTimerDialog = true
                        }
                        .testTag("player_sleep_timer_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = "Sleep Timer",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (playerState.sleepTimerModeEndOfVideo) {
                                "Sleep: End of video"
                            } else {
                                "Sleep: ${ToWatchPlayerManager.formatSleepTimerCountdown(playerState.sleepTimerSecondsRemaining)}"
                            },
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = !isInPipMode && zoomScale.value > 1.04f && !playerState.isLocked,
                enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(150)) + scaleIn(initialScale = 0.88f, animationSpec = MotionSpecs.CupertinoFloatSpring),
                exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(140)) + scaleOut(targetScale = 0.88f)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0B0D13).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .applePressScale(zoomResetInteraction, pressedScale = 0.94f)
                        .clip(CircleShape)
                        .clickable(interactionSource = zoomResetInteraction, indication = ripple()) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            gestureScope.launch {
                                launch { zoomScale.animateTo(1f, MotionSpecs.CupertinoFloatSpring) }
                                launch { zoomOffset.animateTo(Offset.Zero, spring(dampingRatio = 0.86f, stiffness = 420f)) }
                            }
                        }
                        .testTag("player_zoom_reset_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ZoomOutMap,
                            contentDescription = "Reset zoom",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${String.format(java.util.Locale.US, "%.1f", zoomScale.value)}x",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "Reset",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // 5c. Queue Peek Hint Pill (Center Swipe Up)
        val queuePeekReady = queuePeekDragY < -with(density) { 72.dp.toPx() }
        AnimatedVisibility(
            visible = !isInPipMode && dragGestureMode == DragGestureMode.QUEUE_PEEK,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(120)) + slideInVertically { it / 2 },
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(120)) + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(bottom = if (metrics.isShortHeight) 20.dp else 32.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (queuePeekReady) MaterialTheme.colorScheme.primary else Color(0xFF0B0D13).copy(alpha = 0.90f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = null,
                        tint = if (queuePeekReady) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (queuePeekReady) "Release for Queue ▲" else "Swipe Up for Queue ▲",
                        color = if (queuePeekReady) MaterialTheme.colorScheme.onPrimary else Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // 6. Opposite-Side Vertical Pill HUDs (Right volume drag -> Left HUD; Left brightness drag -> Right HUD)
        val sideHudHeight = if (metrics.isShortHeight) 142.dp else 180.dp
        AnimatedVisibility(
            visible = !isInPipMode && showVolumeHud,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(140)) + slideInHorizontally(animationSpec = MotionSpecs.CupertinoOffsetSpring) { -it },
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(140)) + slideOutHorizontally(animationSpec = MotionSpecs.CupertinoOffsetSpring) { -it },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                .padding(start = if (metrics.isNarrowPhone) 14.dp else 24.dp)
                .testTag("player_volume_hud")
        ) {
            VerticalSidePillHud(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                percentage = currentVolumePercent,
                isVolumeHud = true,
                pillHeight = sideHudHeight
            )
        }

        AnimatedVisibility(
            visible = !isInPipMode && showBrightnessHud,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(140)) + slideInHorizontally(animationSpec = MotionSpecs.CupertinoOffsetSpring) { it },
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(140)) + slideOutHorizontally(animationSpec = MotionSpecs.CupertinoOffsetSpring) { it },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                .padding(end = if (metrics.isNarrowPhone) 14.dp else 24.dp)
                .testTag("player_brightness_hud")
        ) {
            VerticalSidePillHud(
                icon = Icons.Default.BrightnessMedium,
                percentage = (currentBrightnessLevel * 100).toInt(),
                isVolumeHud = false,
                pillHeight = sideHudHeight
            )
        }

        // 8. Center Seek Preview HUD (Time scrub + live frame preview on horizontal swipe)
        AnimatedVisibility(
            visible = !isInPipMode && showSeekHud,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(140)) + scaleIn(initialScale = 0.92f, animationSpec = MotionSpecs.CupertinoFloatSpring),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(140)) + scaleOut(targetScale = 0.92f, animationSpec = MotionSpecs.CupertinoFloatSpring),
            modifier = Modifier.align(Alignment.Center)
        ) {
            CenterSeekPreviewHud(
                previewPositionMs = seekPreviewPositionMs,
                startPositionMs = seekStartPositionMs,
                durationMs = playerManager.exoPlayer.duration,
                thumbnailBitmap = activeScrubBitmap
            )
        }

        // 9. Generic Notification HUD Pill (Non-drag system triggers like auto-rotate, aspect ratio)
        AnimatedVisibility(
            visible = !isInPipMode && gestureHudText != null && !showSeekHud && !showBrightnessHud && !showVolumeHud,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(150)) + scaleIn(initialScale = 0.92f, animationSpec = MotionSpecs.CupertinoFloatSpring),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    gestureHudIcon?.let { icon ->
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = gestureHudText ?: "",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }

        // 9b. Auto-play Next Video 5s Up-Next Countdown Overlay
        val upNextBottomClearance by animateDpAsState(
            targetValue = if (areControlsVisible && !playerState.isLocked) {
                if (metrics.isShortHeight) 92.dp else 114.dp
            } else {
                18.dp
            },
            animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.84f, stiffness = 480f),
            label = "up_next_bottom_clearance"
        )
        UpNextCountdownOverlay(
            visible = !isInPipMode && playerState.isUpNextCountdownActive && !playerState.isAudioOnly,
            nextVideo = playerState.upNextVideo,
            secondsRemaining = playerState.upNextSecondsRemaining,
            isShortHeight = metrics.isShortHeight,
            onPlayNow = { playerManager.playUpNextNow() },
            onCancel = { playerManager.cancelUpNextCountdown() },
            modifier = Modifier
                .align(if (isLandscape) Alignment.BottomEnd else Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(start = 16.dp, end = 16.dp, bottom = upNextBottomClearance)
        )

        // 9c. Quick +85s Intro Skip Pill Button
        AnimatedVisibility(
            visible = !isInPipMode && areControlsVisible && !playerState.isLiveStream &&
                !playerState.isAudioOnly && !playerState.isUpNextCountdownActive &&
                (!playerState.isLocked || playerState.gestureLockMode == GestureLockMode.GESTURES_ONLY),
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(160)) + scaleIn(initialScale = 0.9f),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(140)) + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(end = 16.dp, bottom = if (metrics.isShortHeight) 98.dp else 124.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xCC0B0D13),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(CircleShape)
                    .tvFocusHighlight(shape = CircleShape)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        playerManager.skipIntroForward()
                        gestureHudText = "+85s"
                        gestureHudIcon = Icons.Default.FastForward
                    }
                    .testTag("player_intro_skip_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FastForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.intro_skip_85s),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Interactive Switch-to-Video Pill above Gesture Layer when Audio-Only Mode is active (GPU translationY, zero relayout)
        val switchPillShiftPx by animateFloatAsState(
            targetValue = if (areControlsVisible) {
                -with(density) { (if (isLandscape) 84.dp else 92.dp).toPx() }
            } else {
                0f
            },
            animationSpec = if (reducedMotion) snap() else MotionSpecs.CupertinoGlideSpring,
            label = "switch_to_video_shift"
        )
        val switchPillInteraction = remember { MutableInteractionSource() }
        AnimatedVisibility(
            visible = !isInPipMode && playerState.isAudioOnly && !playerState.isLocked,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(180)) + scaleIn(initialScale = 0.90f, animationSpec = MotionSpecs.CupertinoFloatSpring),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(140)) + scaleOut(targetScale = 0.90f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(bottom = if (isLandscape) 24.dp else 44.dp)
                .graphicsLayer {
                    translationY = switchPillShiftPx
                }
        ) {
            FilledTonalButton(
                onClick = {
                    playerManager.setAudioOnly(false)
                    gestureHudText = "Video Mode"
                    gestureHudIcon = Icons.Default.Videocam
                },
                interactionSource = switchPillInteraction,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White
                ),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.30f)),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .applePressScale(switchPillInteraction, pressedScale = 0.94f)
                    .testTag("switch_to_video_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Videocam,
                    contentDescription = "Switch to Video",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Switch to Video",
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }

        // 5. Full Player Controls Overlay (Spacious, full-screen, zero overlapping)
        val allowControlsOverlay = areControlsVisible &&
            (!playerState.isLocked || playerState.gestureLockMode == GestureLockMode.GESTURES_ONLY)
        AnimatedVisibility(
            visible = !isInPipMode && allowControlsOverlay,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(180)),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Bar (Anchored to top with safe status bar insets)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (reducedMotion) Modifier else Modifier.animateEnterExit(
                                enter = slideInVertically(animationSpec = MotionSpecs.CupertinoOffsetSpring) { -it / 2 },
                                exit = slideOutVertically(animationSpec = MotionSpecs.CupertinoOffsetSpring) { -it / 2 }
                            )
                        )
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.40f), Color.Transparent)
                            )
                        )
                        .padding(
                            horizontal = if (metrics.isNarrowPhone) 6.dp else 12.dp,
                            vertical = if (metrics.isShortHeight || isLandscape) 4.dp else 8.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val backInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            playerManager.set360ModeEnabled(false)
                            viewModel.handlePlayerScreenExited()
                            onBack()
                        },
                        interactionSource = backInteraction,
                        modifier = Modifier
                            .size(48.dp)
                            .applePressScale(backInteraction, pressedScale = 0.88f)
                            .testTag("player_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(24.dp))
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = if (metrics.isNarrowPhone) 4.dp else 8.dp)
                    ) {
                        Text(
                            text = currentVideo?.title ?: "Video Player",
                            color = Color.White,
                            style = if (isLandscape || metrics.isShortHeight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        val resTag = currentVideo?.let { formatCompactResolutionTag(it) }
                            ?: currentVideo?.resolution?.takeIf { it.isNotBlank() && it != "0x0" && it != "0 x 0" }
                        val formatTag = currentVideo?.format?.trim()?.uppercase()?.takeIf { it.isNotBlank() && it != "UNKNOWN" } ?: "MP4"
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (playerState.isLiveStream) {
                                val pulseTransition = rememberInfiniteTransition(label = "live_pulse")
                                val dotAlpha by pulseTransition.animateFloat(
                                    initialValue = 1f,
                                    targetValue = 0.35f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(750, easing = LinearEasing),
                                        repeatMode = RepeatMode.Reverse
                                    ),
                                    label = "live_dot_alpha"
                                )
                                Surface(
                                    color = if (playerState.isBehindLiveEdge) Color(0xFF475569).copy(alpha = 0.85f) else Color(0xFFEF4444),
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier
                                        .tvFocusHighlight(shape = RoundedCornerShape(4.dp))
                                        .clickable(enabled = playerState.isBehindLiveEdge) {
                                            playerManager.jumpToLive()
                                        }
                                        .testTag("player_live_badge")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .alpha(if (playerState.isBehindLiveEdge) 1f else dotAlpha)
                                                .clip(CircleShape)
                                                .background(if (playerState.isBehindLiveEdge) Color(0xFFEF4444) else Color.White)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (playerState.isBehindLiveEdge) "GO LIVE" else "LIVE",
                                            style = TextStyle(
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                lineHeight = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.4.sp,
                                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                                            ),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            } else if (!resTag.isNullOrBlank()) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = resTag,
                                        style = TextStyle(
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            lineHeight = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.2.sp,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = if (playerState.isNetworkStream && playerState.streamProtocol != StreamProtocol.UNKNOWN) {
                                    playerState.streamProtocol.displayLabel
                                } else {
                                    formatTag
                                },
                                style = TextStyle(
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                            if (playerState.isNetworkStream) {
                                Spacer(modifier = Modifier.width(6.dp))
                                SignalHealthBadge(
                                    signalQuality = playerState.signalQuality,
                                    bufferAheadSec = playerState.bufferAheadSec
                                )
                            }
                            if (playerState.isRetryingStream) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier.testTag("player_retrying_chip")
                                ) {
                                    Text(
                                        text = "Retrying ${playerState.retryAttempt}/${NetworkStreamUtils.MAX_AUTO_RETRIES}...",
                                        style = TextStyle(
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            lineHeight = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Quick Audio-Only / Video Mode Toggle (hidden for Private Vault)
                    if (!isPrivateVideo) {
                        val audioOnlyInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val nextAudioOnly = !playerState.isAudioOnly
                                playerManager.setAudioOnly(nextAudioOnly)
                                gestureHudText = if (nextAudioOnly) "Audio-Only Mode" else "Video Mode"
                                gestureHudIcon = if (nextAudioOnly) Icons.Default.Headphones else Icons.Default.Videocam
                            },
                            interactionSource = audioOnlyInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(audioOnlyInteraction, pressedScale = 0.88f)
                                .testTag("player_audio_only_btn")
                        ) {
                            Icon(
                                imageVector = if (playerState.isAudioOnly) Icons.Default.Videocam else Icons.Default.Headphones,
                                contentDescription = if (playerState.isAudioOnly) "Switch to Video Mode" else "Switch to Audio-Only Mode",
                                tint = if (playerState.isAudioOnly) MaterialTheme.colorScheme.primary else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Subtitle Track Selector
                    val subtitleInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showSubtitleSheet = true
                        },
                        interactionSource = subtitleInteraction,
                        modifier = Modifier
                            .size(48.dp)
                            .applePressScale(subtitleInteraction, pressedScale = 0.88f)
                            .testTag("player_subtitles_btn")
                    ) {
                        Icon(
                            imageVector = if (playerState.isSubtitlesEnabled) Icons.Default.Subtitles else Icons.Default.SubtitlesOff,
                            contentDescription = "Subtitles",
                            tint = if (playerState.isSubtitlesEnabled) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    if (isLandscape) {
                        // Video Frame Screenshot Capture Button (landscape / wide top bar)
                        val cameraInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                showScreenshotFlash = true
                                viewModel.captureScreenshot(context) { uri ->
                                    showScreenshotFlash = false
                                    capturedScreenshotUri = uri
                                }
                            },
                            interactionSource = cameraInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(cameraInteraction, pressedScale = 0.88f)
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "Capture Frame", tint = Color.White, modifier = Modifier.size(22.dp))
                        }

                        // Playback Queue Sheet Trigger (landscape / wide top bar)
                        val queueInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showQueueSheet = true
                            },
                            interactionSource = queueInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(queueInteraction, pressedScale = 0.88f)
                                .testTag("player_queue_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = "Playback Queue",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // 3-Dot Overflow Menu
                    val moreInteraction = remember { MutableInteractionSource() }
                    Box {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showMoreMenu = true
                            },
                            interactionSource = moreInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(moreInteraction, pressedScale = 0.88f)
                                .testTag("player_more_menu_btn")
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More Options", tint = Color.White, modifier = Modifier.size(22.dp))
                        }

                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false }
                        ) {
                            if (!isLandscape) {
                                DropdownMenuItem(
                                    text = { Text("Playback Queue") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        showQueueSheet = true
                                    },
                                    modifier = Modifier.testTag("player_menu_queue")
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.capture_frame)) },
                                    leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        showScreenshotFlash = true
                                        viewModel.captureScreenshot(context) { uri ->
                                            showScreenshotFlash = false
                                            capturedScreenshotUri = uri
                                            if (uri != null) {
                                                android.widget.Toast.makeText(
                                                    context,
                                                    context.getString(R.string.screenshot_saved_toast),
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("player_menu_capture_frame")
                                )
                                if (!isPrivateVideo && !playerState.isAudioOnly) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.mini_popup_player)) },
                                        leadingIcon = { Icon(Icons.Default.BrandingWatermark, contentDescription = null) },
                                        onClick = {
                                            showMoreMenu = false
                                            playerManager.setMiniPopupActive(true)
                                            onBack()
                                        },
                                        modifier = Modifier.testTag("player_menu_mini_popup")
                                    )
                                }
                                HorizontalDivider()
                            }
                            // Auto-play Next Video
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.auto_play_next)) },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.PlaylistPlay,
                                        contentDescription = null,
                                        tint = if (preferences.autoPlayNextEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                trailingIcon = {
                                    Text(
                                        text = if (preferences.autoPlayNextEnabled) "ON" else "OFF",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (preferences.autoPlayNextEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    val next = !preferences.autoPlayNextEnabled
                                    viewModel.setAutoPlayNextEnabled(next)
                                    showMoreMenu = false
                                    gestureHudText = if (next) "Auto-play Next: On" else "Auto-play Next: Off"
                                    gestureHudIcon = Icons.AutoMirrored.Filled.PlaylistPlay
                                },
                                modifier = Modifier.testTag("player_menu_autoplay_next")
                            )

                            // 360° View + Ambient Glow (when video surface is active)
                            if (!playerState.isAudioOnly) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.view_360)) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Explore,
                                            contentDescription = null,
                                            tint = if (playerState.is360ModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    trailingIcon = {
                                        Text(
                                            text = if (playerState.is360ModeEnabled) "ON" else "OFF",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (playerState.is360ModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = {
                                        val next360 = !playerState.is360ModeEnabled
                                        playerManager.set360ModeEnabled(next360)
                                        showMoreMenu = false
                                        gestureHudText = if (next360) "360° View Active" else "360° View Off"
                                        gestureHudIcon = Icons.Default.Explore
                                    },
                                    modifier = Modifier.testTag("player_menu_360_view")
                                )

                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ambient_mode)) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = if (preferences.ambientModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    trailingIcon = {
                                        Text(
                                            text = if (preferences.ambientModeEnabled) "ON" else "OFF",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (preferences.ambientModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = {
                                        val nextAmbient = !preferences.ambientModeEnabled
                                        viewModel.setAmbientModeEnabled(nextAmbient)
                                        showMoreMenu = false
                                        gestureHudText = if (nextAmbient) "Ambient Glow: On" else "Ambient Glow: Off"
                                        gestureHudIcon = Icons.Default.AutoAwesome
                                    },
                                    modifier = Modifier.testTag("player_menu_ambient_mode")
                                )
                            }

                            HorizontalDivider()

                            // Auto-Rotate Sensor Toggle
                            DropdownMenuItem(
                                text = { Text(if (isAutoRotateMode) "Auto-Rotate: Active (Sensor)" else "Enable Auto-Rotate (Sensor)") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.ScreenRotation,
                                        contentDescription = null,
                                        tint = if (isAutoRotateMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    val targetAct = resolveActivity()
                                    if (targetAct != null) {
                                        if (isAutoRotateMode) {
                                            val currentOrient = if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                            targetAct.requestedOrientation = currentOrient
                                            isAutoRotateMode = false
                                            gestureHudText = "Auto-Rotate: Locked"
                                        } else {
                                            targetAct.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
                                            isAutoRotateMode = true
                                            gestureHudText = "Auto-Rotate: Sensor Active"
                                        }
                                        gestureHudIcon = Icons.Default.ScreenRotation
                                    }
                                }
                            )

                            // Repeat Mode
                            DropdownMenuItem(
                                text = {
                                    val label = when (playerState.repeatMode) {
                                        Player.REPEAT_MODE_ONE -> "Repeat: One"
                                        Player.REPEAT_MODE_ALL -> "Repeat: All"
                                        else -> "Repeat: Off"
                                    }
                                    Text(label)
                                },
                                leadingIcon = { Icon(Icons.Default.Repeat, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    playerManager.toggleRepeatMode()
                                }
                            )

                            // A-B Loop
                            DropdownMenuItem(
                                text = {
                                    val label = when {
                                        playerState.abLoopStartMs != null && playerState.abLoopEndMs != null ->
                                            "Clear A–B Loop"
                                        playerState.abLoopStartMs != null ->
                                            "A–B Loop: Set B Point"
                                        else -> "A–B Loop: Set A Point"
                                    }
                                    Text(label)
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Loop,
                                        contentDescription = null,
                                        tint = if (playerState.abLoopStartMs != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    val msg = playerManager.stepAbLoop()
                                    gestureHudText = msg
                                    gestureHudIcon = Icons.Default.Loop
                                },
                                modifier = Modifier.testTag("player_menu_ab_loop")
                            )

                            // Audio Tracks
                            DropdownMenuItem(
                                text = { Text("Audio Tracks") },
                                leadingIcon = { Icon(Icons.Default.Audiotrack, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showAudioSheet = true
                                }
                            )

                            // Equalizer & Sound
                            DropdownMenuItem(
                                text = { Text("Equalizer & Sound") },
                                leadingIcon = { Icon(Icons.Default.GraphicEq, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showEqualizerSheet = true
                                }
                            )

                            // Audio-Only / Video Mode (disabled for Private Vault)
                            if (!isPrivateVideo) {
                                DropdownMenuItem(
                                    text = { Text(if (playerState.isAudioOnly) "Video Mode" else "Audio-Only Mode") },
                                    leadingIcon = { Icon(Icons.Default.Headphones, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        playerManager.toggleAudioOnly()
                                    }
                                )
                            }

                            // Sleep Timer
                            DropdownMenuItem(
                                text = { Text("Sleep Timer") },
                                leadingIcon = { Icon(Icons.Default.Bedtime, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showSleepTimerDialog = true
                                }
                            )

                            // Pro Tools: Quality/Decoder, Video Filters, Chapters, Stats for Nerds
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.quality_and_decoder)) },
                                leadingIcon = { Icon(Icons.Default.HighQuality, contentDescription = null) },
                                trailingIcon = {
                                    Text(
                                        text = playerState.decoderMode.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    showQualityDecoderSheet = true
                                },
                                modifier = Modifier.testTag("player_menu_quality_decoder")
                            )
                            if (!playerState.isAudioOnly) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.video_filters_color)) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Tune,
                                            contentDescription = null,
                                            tint = if (!playerState.videoFilter.isNeutral) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        showVideoFiltersSheet = true
                                    },
                                    modifier = Modifier.testTag("player_menu_video_filters")
                                )
                            }
                            if (!playerState.isLiveStream) {
                                DropdownMenuItem(
                                    text = { Text("${stringResource(R.string.chapters_bookmarks)} (${videoChapters.size})") },
                                    leadingIcon = { Icon(Icons.Default.Bookmarks, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        showChaptersSheet = true
                                    },
                                    modifier = Modifier.testTag("player_menu_chapters")
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (playerState.showStatsOverlay) stringResource(R.string.hide_stats_for_nerds) else stringResource(R.string.stats_for_nerds)) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Assessment,
                                        contentDescription = null,
                                        tint = if (playerState.showStatsOverlay) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    playerManager.toggleStatsOverlay()
                                },
                                modifier = Modifier.testTag("player_menu_stats")
                            )

                            HorizontalDivider()

                            // Video Details
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.video_details)) },
                                leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showDetailsDialog = true
                                }
                            )
                        }
                    }
                }

                // Center Transport Controls (Centered with responsive compact sizing for landscape/small screens)
                val centerPlaySize = if (metrics.isShortHeight) 50.dp else 58.dp
                val centerPlayIconSize = if (metrics.isShortHeight) 28.dp else 32.dp
                val centerGap = if (metrics.isShortHeight) 6.dp else 10.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (reducedMotion) Modifier else Modifier.animateEnterExit(
                                enter = scaleIn(initialScale = 0.90f, animationSpec = MotionSpecs.CupertinoFloatSpring),
                                exit = scaleOut(targetScale = 0.90f, animationSpec = MotionSpecs.CupertinoFloatSpring)
                            )
                        ),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.50f),
                        shape = CircleShape,
                        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.20f))
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (metrics.isShortHeight) 8.dp else 10.dp,
                                vertical = if (metrics.isShortHeight) 4.dp else 6.dp
                            ),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Previous Video in Queue
                            val prevInteraction = remember { MutableInteractionSource() }
                            val rewindInteraction = remember { MutableInteractionSource() }
                            val playInteraction = remember { MutableInteractionSource() }
                            val forwardInteraction = remember { MutableInteractionSource() }
                            val nextInteraction = remember { MutableInteractionSource() }

                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (playerState.hasPrevious) {
                                        viewModel.playPrevious()
                                    } else {
                                        playerManager.seekTo(0L)
                                    }
                                },
                                interactionSource = prevInteraction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(prevInteraction, pressedScale = 0.88f)
                                    .testTag("player_skip_prev_btn")
                            ) {
                                val canPrev = playerState.hasPrevious || playerState.durationMs > 2000L
                                Icon(
                                    Icons.Default.SkipPrevious,
                                    contentDescription = "Previous Video",
                                    tint = if (canPrev) Color.White else Color.White.copy(alpha = 0.35f),
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(if (metrics.isShortHeight) 2.dp else 6.dp))

                            // Seek -10s
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playerManager.seekDelta(-preferences.doubleTapSeekSeconds * 1000L)
                                },
                                interactionSource = rewindInteraction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(rewindInteraction, pressedScale = 0.88f)
                            ) {
                                Icon(Icons.Default.Replay10, contentDescription = "Rewind 10s", tint = Color.White, modifier = Modifier.size(26.dp))
                            }

                            Spacer(modifier = Modifier.width(centerGap))

                            // Big Play / Pause Button
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playerManager.togglePlayPause()
                                },
                                interactionSource = playInteraction,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(centerPlaySize)
                                    .applePressScale(playInteraction, pressedScale = 0.88f)
                                    .testTag("player_play_pause_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    AnimatedContent(
                                        targetState = Pair(playerState.isBuffering, playerState.isPlaying),
                                        transitionSpec = {
                                            if (reducedMotion) {
                                                MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                                            } else {
                                                (fadeIn(tween(140)) + scaleIn(initialScale = 0.75f, animationSpec = MotionSpecs.CupertinoBounceSpring)) togetherWith
                                                    (fadeOut(tween(110)) + scaleOut(targetScale = 0.75f))
                                            }
                                        },
                                        label = "player_play_pause_morph"
                                    ) { (buffering, playing) ->
                                        if (buffering) {
                                            CircularProgressIndicator(
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(centerPlayIconSize - 4.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (playing) "Pause" else "Play",
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(centerPlayIconSize)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(centerGap))

                            // Seek +10s
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playerManager.seekDelta(preferences.doubleTapSeekSeconds * 1000L)
                                },
                                interactionSource = forwardInteraction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(forwardInteraction, pressedScale = 0.88f)
                            ) {
                                Icon(Icons.Default.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(26.dp))
                            }

                            Spacer(modifier = Modifier.width(if (metrics.isShortHeight) 2.dp else 6.dp))

                            // Next Video in Queue
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (playerState.hasNext) {
                                        viewModel.playNext()
                                    }
                                },
                                interactionSource = nextInteraction,
                                enabled = playerState.hasNext,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(nextInteraction, pressedScale = 0.88f)
                                    .testTag("player_skip_next_btn")
                            ) {
                                Icon(
                                    Icons.Default.SkipNext,
                                    contentDescription = "Next Video",
                                    tint = if (playerState.hasNext) Color.White else Color.White.copy(alpha = 0.35f),
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }
                }

                // Bottom Bar (Anchored to bottom of screen with safe navigation bar insets)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (reducedMotion) Modifier else Modifier.animateEnterExit(
                                enter = slideInVertically(animationSpec = MotionSpecs.CupertinoOffsetSpring) { it / 2 },
                                exit = slideOutVertically(animationSpec = MotionSpecs.CupertinoOffsetSpring) { it / 2 }
                            )
                        )
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.90f))
                            )
                        )
                        .padding(
                            horizontal = if (metrics.isNarrowPhone) 10.dp else 16.dp,
                            vertical = if (metrics.isShortHeight || isLandscape) 4.dp else 8.dp
                        )
                ) {
                    // Isolated 4Hz progress + seekbar section with 3-frame filmstrip & A-B loop markers
                    PlayerSeekBarWithPreview(
                        progressFlow = playerManager.progressState,
                        fallbackDurationMs = playerState.durationMs.coerceAtLeast(currentVideo?.duration ?: 0L),
                        isSliderDragging = isSliderDragging,
                        dragPosition = dragPosition,
                        activeScrubBitmap = activeScrubBitmap,
                        prevScrubBitmap = prevScrubBitmap,
                        nextScrubBitmap = nextScrubBitmap,
                        abLoopStartMs = playerState.abLoopStartMs,
                        abLoopEndMs = playerState.abLoopEndMs,
                        chapterTimestampsMs = videoChapters.map { it.timestampMs },
                        onScrubChange = {
                            isSliderDragging = true
                            dragPosition = it
                        },
                        onScrubFinished = {
                            playerManager.seekTo(dragPosition.toLong())
                            isSliderDragging = false
                        }
                    )

                    // Bottom Action Row (Speed, Aspect Ratio, PiP, Auto-Rotate, Fullscreen)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. Playback Speed Chip
                        val isCustomSpeed = playerState.playbackSpeed != 1.0f
                        val speedChipBg by animateColorAsState(
                            targetValue = if (isCustomSpeed) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.15f),
                            animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
                            label = "speed_chip_bg"
                        )
                        val speedChipContent by animateColorAsState(
                            targetValue = if (isCustomSpeed) MaterialTheme.colorScheme.primary else Color.White,
                            animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
                            label = "speed_chip_text"
                        )
                        val speedChipInteraction = remember { MutableInteractionSource() }
                        AssistChip(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showSpeedDialog = true
                            },
                            interactionSource = speedChipInteraction,
                            label = {
                                Text(
                                    "${playerState.playbackSpeed}x",
                                    color = speedChipContent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = speedChipBg
                            ),
                            border = if (isCustomSpeed) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .applePressScale(speedChipInteraction, pressedScale = 0.92f)
                                .testTag("player_speed_chip")
                        )

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 2. Aspect Ratio Mode Toggle (Fit -> Zoom/Fill -> Stretch)
                            val aspectInteraction = remember { MutableInteractionSource() }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val nextMode = when (playerState.resizeMode) {
                                        ResizeMode.FIT -> ResizeMode.ZOOM
                                        ResizeMode.ZOOM -> ResizeMode.FILL
                                        ResizeMode.FILL -> ResizeMode.FIXED_WIDTH
                                        else -> ResizeMode.FIT
                                    }
                                    playerManager.setResizeMode(nextMode)
                                    gestureHudText = "Aspect: ${nextMode.label}"
                                    gestureHudIcon = Icons.Default.AspectRatio
                                },
                                interactionSource = aspectInteraction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(aspectInteraction, pressedScale = 0.88f)
                                    .testTag("player_aspect_ratio_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AspectRatio,
                                    contentDescription = "Aspect Ratio",
                                    tint = if (playerState.resizeMode == ResizeMode.ZOOM) MaterialTheme.colorScheme.primary else Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            // 3. Picture-in-Picture Button (disabled for Private Vault)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isPrivateVideo) {
                                val pipInteraction = remember { MutableInteractionSource() }
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        try {
                                            val act = resolveActivity()
                                            val currentVid = currentVideo
                                            if (act != null && act.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                                                val params = PipParamsHelper.buildPipParams(
                                                    context = act,
                                                    videoWidth = currentVid?.width ?: 0,
                                                    videoHeight = currentVid?.height ?: 0,
                                                    isPlaying = playerState.isPlaying,
                                                    hasNext = playerState.hasNext,
                                                    sourceRect = videoSurfaceRect
                                                )
                                                val entered = act.enterPictureInPictureMode(params)
                                                if (!entered) {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        "Enable Picture-in-Picture in System App Settings",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            } else {
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "Picture-in-Picture is not supported on this device",
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        } catch (e: Exception) {
                                            e.printStackTrace()
                                            android.widget.Toast.makeText(
                                                context,
                                                "Unable to enter Picture-in-Picture mode",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    interactionSource = pipInteraction,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .applePressScale(pipInteraction, pressedScale = 0.88f)
                                        .testTag("player_pip_btn")
                                ) {
                                    Icon(
                                        Icons.Default.PictureInPictureAlt,
                                        contentDescription = "Picture-in-Picture",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            // 3b. In-App Floating Mini Popup Player Button (works without system PiP permission)
                            if (!isPrivateVideo && !playerState.isAudioOnly) {
                                val miniPopupInteraction = remember { MutableInteractionSource() }
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        playerManager.setMiniPopupActive(true)
                                        onBack()
                                    },
                                    interactionSource = miniPopupInteraction,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .applePressScale(miniPopupInteraction, pressedScale = 0.88f)
                                        .testTag("player_mini_popup_btn")
                                ) {
                                    Icon(
                                        Icons.Default.BrandingWatermark,
                                        contentDescription = stringResource(R.string.mini_popup_player),
                                        tint = Color.White,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }

                            // 4. Dedicated Auto-Rotate Active / Deactive Toggle Button (Overrides OS lock with gyroscope)
                            val autoRotateInteraction = remember { MutableInteractionSource() }
                            val autoRotateBg by animateColorAsState(
                                targetValue = if (isAutoRotateMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
                                animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
                                label = "auto_rotate_bg"
                            )
                            val autoRotateTint by animateColorAsState(
                                targetValue = if (isAutoRotateMode) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                                animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
                                label = "auto_rotate_tint"
                            )
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val targetAct = resolveActivity()
                                    if (targetAct != null) {
                                        if (isAutoRotateMode) {
                                            val currentOrient = if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                            targetAct.requestedOrientation = currentOrient
                                            isAutoRotateMode = false
                                            gestureHudText = "Auto-Rotate: Locked"
                                            gestureHudIcon = Icons.Default.ScreenRotation
                                        } else {
                                            targetAct.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
                                            isAutoRotateMode = true
                                            gestureHudText = "Auto-Rotate: Sensor Active"
                                            gestureHudIcon = Icons.Default.ScreenRotation
                                        }
                                    }
                                },
                                interactionSource = autoRotateInteraction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(autoRotateInteraction, pressedScale = 0.88f)
                                    .clip(CircleShape)
                                    .background(autoRotateBg)
                                    .testTag("player_auto_rotate_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ScreenRotation,
                                    contentDescription = if (isAutoRotateMode) "Deactivate Auto-Rotate" else "Activate Auto-Rotate",
                                    tint = autoRotateTint,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            // 5. Fullscreen / Exit Fullscreen Button
                            val fullscreenInteraction = remember { MutableInteractionSource() }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val targetAct = resolveActivity()
                                    if (targetAct != null) {
                                        isAutoRotateMode = false
                                        if (isLandscape) {
                                            targetAct.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                            gestureHudText = "Portrait Mode"
                                        } else {
                                            targetAct.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                            gestureHudText = "Landscape Fullscreen"
                                        }
                                        gestureHudIcon = Icons.Default.ScreenRotation
                                    }
                                },
                                interactionSource = fullscreenInteraction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(fullscreenInteraction, pressedScale = 0.88f)
                                    .testTag("player_orientation_toggle_btn")
                            ) {
                                AnimatedContent(
                                    targetState = isLandscape,
                                    transitionSpec = {
                                        if (reducedMotion) {
                                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                                        } else {
                                            (fadeIn(tween(150)) + scaleIn(initialScale = 0.8f)) togetherWith
                                                (fadeOut(tween(110)) + scaleOut(targetScale = 0.8f))
                                        }
                                    },
                                    label = "fullscreen_icon_morph"
                                ) { landscape ->
                                    Icon(
                                        imageVector = if (landscape) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                        contentDescription = if (landscape) "Exit Fullscreen" else "Fullscreen",
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Private Vault Decryption Progress Overlay
        AnimatedVisibility(
            visible = !isInPipMode && (isPreparingVaultVideo || playerState.isPreparingVaultVideo),
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(150)),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(150)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .testTag("player_vault_decrypting_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF141722),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Decrypting Private Video...",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        // Player Error Recovery Overlay (prevents silent black screen on failed playback/decryption)
        playerState.errorMessage?.let { errMsg ->
            if (!isInPipMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xD9080A0F))
                        .padding(24.dp)
                        .testTag("player_error_overlay"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = Color(0xFF161925),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                        modifier = Modifier.widthIn(max = 380.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Unable to Play Video",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = errMsg,
                                color = Color.White.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.handlePlayerScreenExited()
                                        onBack()
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .tvFocusHighlight(shape = CircleShape)
                                        .testTag("player_error_back_btn")
                                ) {
                                    Text("Go Back", color = Color.White)
                                }
                                Button(
                                    onClick = {
                                        playerManager.retryCurrentPlayback()
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .tvFocusHighlight(shape = CircleShape)
                                        .testTag("player_error_retry_btn")
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Retry")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Camera Shutter Flash Overlay for Screenshot Capture
        AnimatedVisibility(
            visible = showScreenshotFlash,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(55)),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.72f))
                    .testTag("player_screenshot_flash")
            )
        }
    }

    // Screenshot Captured Dialog (scrollable on short landscape screens)
    capturedScreenshotUri?.let { uri ->
        val screenshotDialogMaxH = PlayerGestureMath.clampDialogScrollMaxHeightDp(
            configuration.screenHeightDp.toFloat()
        )
        AlertDialog(
            onDismissRequest = { capturedScreenshotUri = null },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Frame Captured") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = screenshotDialogMaxH.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (configuration.screenHeightDp < 520) 124.dp else 180.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black)
                    ) {
                        AsyncImage(
                            model = uri,
                            contentDescription = "Captured Screenshot",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        "Frame saved to app storage. You can share it directly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/jpeg"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val chooser = Intent.createChooser(shareIntent, "Share Video Frame").apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(chooser)
                        capturedScreenshotUri = null
                    }
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share")
                }
            },
            dismissButton = {
                TextButton(onClick = { capturedScreenshotUri = null }) {
                    Text("Close")
                }
            }
        )
    }

    // Audio Tracks Bottom Sheet
    if (showAudioSheet) {
        AudioTrackBottomSheet(
            audioTracks = playerState.availableAudioTracks,
            onSelectTrack = { playerManager.selectAudioTrack(it) },
            onDismiss = { showAudioSheet = false }
        )
    }

    // Subtitle Bottom Sheet
    if (showSubtitleSheet) {
        SubtitleBottomSheet(
            subtitleTracks = playerState.availableSubtitleTracks,
            isSubtitlesEnabled = playerState.isSubtitlesEnabled,
            syncDelayMs = playerState.subtitleDelayMs,
            hasExternalSubtitle = playerState.hasExternalSubtitleLoaded,
            externalSubtitleName = playerState.externalSubtitleName,
            onToggleSubtitles = { enabled ->
                playerManager.toggleSubtitlesEnabled(enabled)
            },
            onSelectTrack = { playerManager.selectSubtitleTrack(it) },
            onImportExternalSubtitle = { uri ->
                if (currentVideo != null) {
                    playerManager.playWithExternalSubtitle(currentVideo, uri)
                }
            },
            onAdjustDelay = { playerManager.setSubtitleDelay(it) },
            onDismiss = { showSubtitleSheet = false },
            extraContent = {
                SecondarySubtitleControlsSection(
                    secondarySubtitleName = playerState.secondarySubtitleName,
                    secondarySubtitleDelayMs = playerState.secondarySubtitleDelayMs,
                    subtitleBold = preferences.subtitleBold,
                    subtitleEdgeStyle = preferences.subtitleEdgeStyle,
                    subtitleBottomMarginDp = preferences.subtitleBottomMarginDp,
                    onImportSecondarySubtitle = { uri -> playerManager.loadSecondarySubtitle(uri) },
                    onClearSecondarySubtitle = { playerManager.clearSecondarySubtitle() },
                    onSecondaryDelayChanged = { playerManager.setSecondarySubtitleDelay(it) },
                    onBoldChanged = { viewModel.setSubtitleBold(it) },
                    onEdgeStyleChanged = { viewModel.setSubtitleEdgeStyle(it) },
                    onBottomMarginChanged = { viewModel.setSubtitleBottomMarginDp(it) }
                )
            }
        )
    }

    LaunchedEffect(playerState.decoderStatusMessage) {
        val msg = playerState.decoderStatusMessage
        if (!msg.isNullOrBlank()) {
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            playerManager.consumeDecoderStatusMessage()
        }
    }

    if (showQualityDecoderSheet) {
        QualityAndDecoderBottomSheet(
            qualityOptions = playerState.videoQualityOptions,
            selectedQualityId = playerState.selectedQualityId,
            decoderMode = playerState.decoderMode,
            signalQuality = playerState.signalQuality,
            bufferAheadSec = playerState.bufferAheadSec,
            isNetworkStream = playerState.isNetworkStream,
            onSelectQuality = { playerManager.selectVideoQuality(it) },
            onSelectDecoderMode = { viewModel.setPreferredDecoderMode(it) },
            onDismiss = { showQualityDecoderSheet = false }
        )
    }

    if (showVideoFiltersSheet) {
        VideoFiltersBottomSheet(
            currentFilter = playerState.videoFilter,
            is360ModeActive = playerState.is360ModeEnabled,
            onFilterChanged = { playerManager.setVideoFilter(it) },
            onReset = { playerManager.resetVideoFilter() },
            onDismiss = { showVideoFiltersSheet = false }
        )
    }

    if (showChaptersSheet) {
        val livePosForChapter by playerManager.progressState.collectAsStateWithLifecycle()
        ChaptersBottomSheet(
            chapters = videoChapters,
            currentPositionMs = livePosForChapter.positionMs,
            onSeekTo = { playerManager.seekTo(it) },
            onAddChapter = { title, ts ->
                viewModel.addVideoChapter(activeVideoIdForChapters, title, ts)
            },
            onDeleteChapter = { chapterId -> viewModel.deleteVideoChapter(chapterId) },
            onDismiss = { showChaptersSheet = false }
        )
    }

    // Secondary dual-subtitle floating cue overlay (independent of primary track toggle)
    if (!isInPipMode && playerState.secondarySubtitleCues.isNotEmpty()) {
        val progressStateForSub by playerManager.progressState.collectAsStateWithLifecycle()
        val secondaryText = remember(
            progressStateForSub.positionMs,
            playerState.secondarySubtitleCues,
            playerState.secondarySubtitleDelayMs
        ) {
            SubtitleUtils.findActiveCueText(
                playerState.secondarySubtitleCues,
                progressStateForSub.positionMs - playerState.secondarySubtitleDelayMs
            )
        }
        if (!secondaryText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = (preferences.subtitleBottomMarginDp + 64).dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = (preferences.subtitleBgOpacity * 0.85f).coerceIn(0.25f, 0.85f))
                ) {
                    Text(
                        text = secondaryText,
                        color = Color(0xFFFFF59D),
                        fontSize = (preferences.subtitleFontSizeSp * 0.9f).coerceAtLeast(12f).sp,
                        fontWeight = if (preferences.subtitleBold) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("player_secondary_subtitle_text")
                    )
                }
            }
        }
    }

    // EPG Now/Next chip when streaming a channel with matching program guide
    val activeNow = activeEpgPair?.first
    if (!isInPipMode && areControlsVisible && playerState.isNetworkStream && activeNow != null) {
        val nextProg = activeEpgPair.second
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(top = 66.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.TopStart
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xBF0A0F1A),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier.testTag("player_epg_now_chip")
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(
                        text = "NOW: ${activeNow.title}",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (nextProg != null) {
                        Text(
                            text = "NEXT: ${nextProg.title}",
                            color = Color.White.copy(alpha = 0.68f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    // Stats for Nerds Overlay HUD
    if (!isInPipMode && playerState.showStatsOverlay) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(top = 64.dp, end = 16.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            StatsForNerdsOverlay(
                stats = playerState.statsSnapshot,
                measuredBitrateBps = playerState.measuredBitrateBps,
                onClose = { playerManager.toggleStatsOverlay() }
            )
        }
    }

    // Equalizer Bottom Sheet
    if (showEqualizerSheet) {
        EqualizerBottomSheet(
            equalizerController = playerManager.equalizerController,
            onVolumeBoostChanged = { boost ->
                viewModel.setVolumeBoostLevelPercent(boost)
            },
            onDismiss = { showEqualizerSheet = false }
        )
    }

    // Sleep Timer Dialog
    if (showSleepTimerDialog) {
        SleepTimerDialog(
            currentRemainingMinutes = playerState.sleepTimerMinutesRemaining,
            currentRemainingSeconds = playerState.sleepTimerSecondsRemaining,
            isEndOfVideoActive = playerState.sleepTimerModeEndOfVideo,
            onSetTimer = { playerManager.setSleepTimer(it) },
            onSetEndOfVideo = { playerManager.setSleepTimerEndOfVideo() },
            onExtendTimer = { playerManager.extendSleepTimer(it) },
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    // Video Details Dialog
    if (showDetailsDialog && currentVideo != null) {
        VideoDetailsDialog(
            video = currentVideo,
            onDismiss = { showDetailsDialog = false }
        )
    }

    // Playback Speed Selector Dialog (Height-bounded scrollable list for portrait & landscape)
    if (showSpeedDialog) {
        val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
        val maxListHeightDp = PlayerGestureMath.clampDialogScrollMaxHeightDp(
            configuration.screenHeightDp.toFloat()
        )
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Playback Speed") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxListHeightDp.dp)
                        .verticalScroll(rememberScrollState())
                        .testTag("player_speed_dialog_list"),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    speeds.forEach { sp ->
                        val isSelected = abs(playerState.playbackSpeed - sp) < 0.01f
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(ToWatchGlass.RowShape)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    playerManager.setPlaybackSpeed(sp)
                                    showSpeedDialog = false
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .testTag("player_speed_option_$sp"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "${sp}x",
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showSpeedDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) { Text("Close") }
            }
        )
    }

    if (showQueueSheet) {
        NowPlayingQueueBottomSheet(
            queueItems = playerState.queueItems,
            currentIndex = playerState.currentQueueIndex,
            onSelectIndex = { playerManager.playQueueItemAt(it) },
            onRemoveIndex = { playerManager.removeQueueItemAt(it) },
            onDismiss = { showQueueSheet = false }
        )
    }
}

@Composable
private fun PlayerSeekBarWithPreview(
    progressFlow: StateFlow<PlaybackProgressState>,
    fallbackDurationMs: Long,
    isSliderDragging: Boolean,
    dragPosition: Float,
    activeScrubBitmap: Bitmap?,
    prevScrubBitmap: Bitmap? = null,
    nextScrubBitmap: Bitmap? = null,
    abLoopStartMs: Long? = null,
    abLoopEndMs: Long? = null,
    chapterTimestampsMs: List<Long> = emptyList(),
    onScrubChange: (Float) -> Unit,
    onScrubFinished: () -> Unit
) {
    val progressState by progressFlow.collectAsStateWithLifecycle()
    val effectiveDuration = progressState.durationMs.coerceAtLeast(fallbackDurationMs).coerceAtLeast(0L)
    val effectivePosition = progressState.positionMs.coerceAtLeast(0L)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = Color(0x66000000),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(0.5.dp, Color(0x33FFFFFF))
        ) {
            Text(
                text = MediaRepository.formatDuration(if (isSliderDragging) dragPosition.toLong() else effectivePosition),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Surface(
            color = Color(0x66000000),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(0.5.dp, Color(0x33FFFFFF))
        ) {
            Text(
                text = MediaRepository.formatDuration(effectiveDuration),
                color = Color.LightGray,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }

    val sliderValue = if (isSliderDragging) dragPosition else effectivePosition.toFloat()
    val maxDuration = effectiveDuration.coerceAtLeast(1L).toFloat()

    val reducedMotion = LocalReducedMotion.current
    val density = LocalDensity.current
    var cachedScrubBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(activeScrubBitmap) {
        if (activeScrubBitmap != null && !activeScrubBitmap.isRecycled) {
            cachedScrubBitmap = activeScrubBitmap
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val availableWidth = maxWidth
        val scrubFraction = (sliderValue / maxDuration).coerceIn(0f, 1f)
        val displayBitmap = activeScrubBitmap?.takeIf { !it.isRecycled } ?: cachedScrubBitmap?.takeIf { !it.isRecycled }
        val prevBmp = prevScrubBitmap?.takeIf { !it.isRecycled }
        val nextBmp = nextScrubBitmap?.takeIf { !it.isRecycled }
        val showFilmstrip = displayBitmap != null && (prevBmp != null || nextBmp != null) && availableWidth >= 320.dp
        val sideW = 84.dp
        val sideH = 54.dp
        val centerW = 140.dp
        val centerH = 80.dp
        val previewWidth = if (showFilmstrip) (sideW * 2 + centerW + 8.dp) else centerW
        val previewHeight = centerH
        val maxOffset = (availableWidth - previewWidth).coerceAtLeast(0.dp)
        val rawOffset = (availableWidth * scrubFraction) - (previewWidth / 2)
        val clampedOffsetPx = with(density) { rawOffset.coerceIn(0.dp, maxOffset).toPx() }
        val previewShiftYPx = with(density) { (-90).dp.toPx() }
        val deltaMs = sliderValue.toLong() - effectivePosition
        val deltaLabel = when {
            deltaMs > 999L -> "+${MediaRepository.formatDuration(deltaMs)}"
            deltaMs < -999L -> "-${MediaRepository.formatDuration(-deltaMs)}"
            else -> null
        }

        AnimatedVisibility(
            visible = isSliderDragging,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else {
                fadeIn(tween(110)) + scaleIn(initialScale = 0.90f, animationSpec = MotionSpecs.CupertinoGlideSpring)
            },
            exit = if (reducedMotion) MotionSpecs.reducedExit else {
                fadeOut(tween(120)) + scaleOut(targetScale = 0.92f)
            },
            modifier = Modifier.graphicsLayer {
                translationX = clampedOffsetPx
                translationY = previewShiftYPx
            }
        ) {
            if (displayBitmap != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (showFilmstrip) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.72f),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.22f)),
                            modifier = Modifier.size(sideW, sideH)
                        ) {
                            if (prevBmp != null) {
                                Image(
                                    bitmap = prevBmp.asImageBitmap(),
                                    contentDescription = "Previous frame",
                                    contentScale = ContentScale.Crop,
                                    alpha = 0.68f,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    Card(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                        colors = CardDefaults.cardColors(containerColor = Color.Black),
                        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                        modifier = Modifier.size(centerW, previewHeight)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Image(
                                bitmap = displayBitmap.asImageBitmap(),
                                contentDescription = "Scrubbing Preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                color = Color.Black.copy(alpha = 0.80f),
                                shape = RoundedCornerShape(topStart = 6.dp),
                                modifier = Modifier.align(Alignment.BottomEnd)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = MediaRepository.formatDuration(sliderValue.toLong()),
                                        style = TextStyle(
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            lineHeight = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                                        ),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    if (deltaLabel != null) {
                                        Text(
                                            text = deltaLabel,
                                            style = TextStyle(
                                                color = MaterialTheme.colorScheme.primary,
                                                fontSize = 9.sp,
                                                lineHeight = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                                            ),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (showFilmstrip) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.72f),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.22f)),
                            modifier = Modifier.size(sideW, sideH)
                        ) {
                            if (nextBmp != null) {
                                Image(
                                    bitmap = nextBmp.asImageBitmap(),
                                    contentDescription = "Next frame",
                                    contentScale = ContentScale.Crop,
                                    alpha = 0.68f,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            } else {
                // Instant timestamp pill while first frame decodes
                Surface(
                    shape = CircleShape,
                    color = Color(0xD90D1018),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                    modifier = Modifier.padding(top = 48.dp)
                ) {
                    Text(
                        text = MediaRepository.formatDuration(sliderValue.toLong()) +
                            (deltaLabel?.let { "  $it" } ?: ""),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        val seekHaptic = LocalHapticFeedback.current
        var lastSeekDetentBucket by remember { mutableIntStateOf(-1) }
        val latestOnScrubChange by rememberUpdatedState(onScrubChange)
        val latestOnScrubFinished by rememberUpdatedState(onScrubFinished)
        val motionStyle = LocalMotionStyle.current
        val trackHeight by animateDpAsState(
            targetValue = if (isSliderDragging) 8.dp else 5.dp,
            animationSpec = MotionSpecs.adaptiveFloatSpring(motionStyle, reducedMotion),
            label = "seekbar_track_height"
        )
        val thumbSize by animateDpAsState(
            targetValue = if (isSliderDragging) 18.dp else 13.dp,
            animationSpec = MotionSpecs.adaptiveFloatSpring(motionStyle, reducedMotion),
            label = "seekbar_thumb_size"
        )
        val bufferedFraction = (progressState.bufferedPositionMs.coerceAtLeast(0L).toFloat() / maxDuration)
            .coerceIn(0f, 1f)
        val progressFraction = (sliderValue / maxDuration).coerceIn(0f, 1f)
        val loopStartFrac = abLoopStartMs?.let { (it.toFloat() / maxDuration).coerceIn(0f, 1f) }
        val loopEndFrac = abLoopEndMs?.let { (it.toFloat() / maxDuration).coerceIn(0f, 1f) }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .pointerInput(maxDuration) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        fun dispatchFromX(posX: Float, triggerDetent: Boolean) {
                            val frac = (posX / widthPx).coerceIn(0f, 1f)
                            val nextPos = frac * maxDuration
                            val bucket = PlayerGestureMath.computeSliderDetentBucket(nextPos, 0f, maxDuration, 10)
                            if (triggerDetent && bucket != lastSeekDetentBucket) {
                                lastSeekDetentBucket = bucket
                                seekHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (!triggerDetent) {
                                lastSeekDetentBucket = bucket
                            }
                            latestOnScrubChange(nextPos)
                        }
                        dispatchFromX(down.position.x, triggerDetent = false)
                        do {
                            val event = awaitPointerEvent()
                            val active = event.changes.firstOrNull { it.pressed } ?: break
                            active.consume()
                            dispatchFromX(active.position.x, triggerDetent = true)
                        } while (event.changes.any { it.pressed })
                        latestOnScrubFinished()
                    }
                }
                .testTag("player_progress_slider"),
            contentAlignment = Alignment.CenterStart
        ) {
            val trackMaxPx = with(density) { availableWidth.toPx() }

            // Balanced 5dp -> 8dp background, buffer, A-B loop span, and active fill track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f))
            ) {
                if (bufferedFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(bufferedFraction)
                            .background(Color.White.copy(alpha = 0.40f))
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressFraction)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary
                                )
                            )
                        )
                )
                if (loopStartFrac != null && loopEndFrac != null && loopEndFrac > loopStartFrac) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .graphicsLayer { translationX = trackMaxPx * loopStartFrac }
                            .fillMaxWidth((loopEndFrac - loopStartFrac).coerceIn(0.01f, 1f))
                            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f))
                    )
                }
            }

            // A / B loop tick markers
            if (loopStartFrac != null) {
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 16.dp)
                        .graphicsLayer { translationX = (trackMaxPx * loopStartFrac).coerceIn(0f, (trackMaxPx - 6f).coerceAtLeast(0f)) }
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary)
                )
            }
            if (loopEndFrac != null) {
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 16.dp)
                        .graphicsLayer { translationX = (trackMaxPx * loopEndFrac).coerceIn(0f, (trackMaxPx - 6f).coerceAtLeast(0f)) }
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary)
                )
            }

            // Chapter bookmark tick markers
            if (maxDuration > 0f && chapterTimestampsMs.isNotEmpty()) {
                chapterTimestampsMs.forEach { ts ->
                    val frac = (ts.toFloat() / maxDuration).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .size(width = 2.dp, height = 11.dp)
                            .graphicsLayer { translationX = (trackMaxPx * frac).coerceIn(0f, (trackMaxPx - 4f).coerceAtLeast(0f)) }
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.85f))
                    )
                }
            }

            // Compact circular scrub thumb positioned cleanly along track
            val thumbSizePx = with(density) { thumbSize.toPx() }
            val thumbX = ((trackMaxPx * progressFraction) - (thumbSizePx / 2f))
                .coerceIn(0f, (trackMaxPx - thumbSizePx).coerceAtLeast(0f))
            Box(
                modifier = Modifier
                    .size(thumbSize)
                    .graphicsLayer { translationX = thumbX }
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

enum class DragGestureMode {
    NONE,
    SEEK,
    BRIGHTNESS,
    VOLUME,
    DISMISS,
    QUEUE_PEEK
}

enum class DoubleTapSide {
    LEFT,
    RIGHT,
    CENTER
}

private fun applySubtitleAppearanceToPlayerView(
    playerView: PlayerView,
    fontSizeSp: Float,
    fontColorHex: String,
    bgOpacity: Float,
    isBold: Boolean = false,
    edgeStyle: String = "shadow",
    bottomMarginDp: Int = 24
) {
    val subView = playerView.subtitleView ?: return
    val spec = SubtitleUtils.buildStyleSpec(
        fontColorHex = fontColorHex,
        bgOpacity = bgOpacity,
        fontSizeSp = fontSizeSp
    )
    val edgeType = when (edgeStyle.lowercase(java.util.Locale.ROOT)) {
        "none" -> CaptionStyleCompat.EDGE_TYPE_NONE
        "outline" -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
        else -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
    }
    val typeface = if (isBold) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
    subView.setApplyEmbeddedStyles(false)
    subView.setApplyEmbeddedFontSizes(false)
    subView.setStyle(
        CaptionStyleCompat(
            spec.foregroundColorArgb,
            spec.backgroundColorArgb,
            android.graphics.Color.TRANSPARENT,
            edgeType,
            android.graphics.Color.BLACK,
            typeface
        )
    )
    subView.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, spec.fontSizeSp)
    val bottomPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        bottomMarginDp.toFloat(),
        playerView.resources.displayMetrics
    ).toInt()
    subView.setPadding(subView.paddingLeft, subView.paddingTop, subView.paddingRight, bottomPx)
}

/**
 * Applies real-time ColorMatrix video filters directly to a TextureView hardware layer.
 * Works across Android API 24-36 (unlike Compose renderEffect over SurfaceView, which is a no-op).
 */
private fun applyVideoFilterToPlayerView(
    playerView: PlayerView,
    filter: com.example.player.VideoFilterSpec
) {
    val surface = playerView.videoSurfaceView ?: return
    if (surface !is android.view.TextureView) return
    if (filter.isNeutral) {
        surface.setLayerType(android.view.View.LAYER_TYPE_NONE, null)
        surface.invalidate()
    } else {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(filter.toAndroidColorMatrix())
        }
        surface.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, paint)
        surface.invalidate()
    }
}

@Composable
private fun VerticalSidePillHud(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    percentage: Int,
    isVolumeHud: Boolean,
    pillHeight: Dp = 180.dp,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val clampedPercent = percentage.coerceIn(0, 200)
    val isBoosted = isVolumeHud && clampedPercent > 100
    val animatedFill by animateFloatAsState(
        targetValue = (clampedPercent.coerceIn(0, 100) / 100f),
        animationSpec = MotionSpecs.adaptiveFloatSpring(motionStyle, reducedMotion),
        label = "hud_vertical_fill"
    )
    val animatedBoostFill by animateFloatAsState(
        targetValue = ((clampedPercent - 100).coerceIn(0, 100) / 100f),
        animationSpec = MotionSpecs.adaptiveFloatSpring(motionStyle, reducedMotion),
        label = "hud_vertical_boost_fill"
    )
    val trackHeight = (pillHeight - if (isBoosted) 98.dp else 85.dp).coerceAtLeast(58.dp)
    val borderTint = if (isBoosted) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.46f)
    }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF0B0D13).copy(alpha = 0.92f),
        border = BorderStroke(if (isBoosted) 1.4.dp else 1.dp, borderTint),
        shadowElevation = 8.dp,
        modifier = modifier
            .width(50.dp)
            .height(pillHeight)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 11.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isBoosted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$clampedPercent%",
                    color = if (isBoosted) MaterialTheme.colorScheme.tertiary else Color.White,
                    style = MaterialTheme.typography.labelSmall.merge(TextStyle(fontFeatureSettings = "tnum")),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                if (isBoosted) {
                    Text(
                        text = "BOOST",
                        color = MaterialTheme.colorScheme.tertiary,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(9.dp)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(animatedFill)
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.tertiary,
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.secondary
                                )
                            )
                        )
                )
                if (isBoosted) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(animatedBoostFill)
                            .clip(RoundedCornerShape(5.dp))
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                }
            }
        }
    }
}

@Composable
private fun CenterSeekPreviewHud(
    previewPositionMs: Long,
    startPositionMs: Long,
    durationMs: Long,
    thumbnailBitmap: Bitmap? = null,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val deltaMs = previewPositionMs - startPositionMs
    val deltaSec = (deltaMs / 1000).toInt()
    val isForward = deltaMs >= 0
    val deltaSign = if (isForward) "+" else "-"
    val absSec = abs(deltaSec)
    val deltaStr = "$deltaSign${absSec / 60}:%02d".format(absSec % 60)
    val targetProgress = if (durationMs > 0) (previewPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = MotionSpecs.adaptiveFloatSpring(motionStyle, reducedMotion),
        label = "seek_hud_progress"
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF0B0D13).copy(alpha = 0.94f),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)),
        shadowElevation = 14.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .animateContentSize(animationSpec = MotionSpecs.adaptiveRevealSpring(motionStyle, reducedMotion))
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (thumbnailBitmap != null && !thumbnailBitmap.isRecycled) {
                Box(
                    modifier = Modifier
                        .width(176.dp)
                        .height(99.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black)
                ) {
                    Image(
                        bitmap = thumbnailBitmap.asImageBitmap(),
                        contentDescription = "Seek Frame Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isForward) Icons.Default.FastForward else Icons.Default.Replay,
                    contentDescription = null,
                    tint = if (isForward) MaterialTheme.colorScheme.primary else Color(0xFFFF758F),
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = deltaStr,
                    color = if (isForward) MaterialTheme.colorScheme.primary else Color(0xFFFF758F),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "${MediaRepository.formatDuration(previewPositionMs)} / ${MediaRepository.formatDuration(durationMs.coerceAtLeast(0L))}",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .width(176.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.25f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(animatedProgress)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

@Composable
private fun SpeedBoostBadge(
    boostSpeed: Float = 2.0f,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val isAmoled = LocalIsAmoledTheme.current
    val disableAnim = reducedMotion || motionStyle == MotionStyle.REDUCED
    val pulseShift: Float
    val badgeScale: Float
    if (disableAnim) {
        pulseShift = 0f
        badgeScale = 1f
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "speed_boost_pulse")
        val animatedShift by infiniteTransition.animateFloat(
            initialValue = -2f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 440, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "speed_boost_arrow_shift"
        )
        val animatedScale by infiniteTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = if (motionStyle == MotionStyle.FLUID) 1.035f else 1.015f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 560),
                repeatMode = RepeatMode.Reverse
            ),
            label = "speed_boost_badge_scale"
        )
        pulseShift = animatedShift
        badgeScale = animatedScale
    }
    val formattedSpeed = remember(boostSpeed) {
        val rounded = kotlin.math.round(boostSpeed * 100f) / 100f
        when {
            abs(rounded - rounded.toInt()) < 0.01f -> "${rounded.toInt()}X"
            abs((rounded * 10f) - (rounded * 10f).toInt()) < 0.05f ->
                "${String.format(java.util.Locale.US, "%.1f", rounded)}X"
            else -> "${String.format(java.util.Locale.US, "%.2f", rounded)}X"
        }
    }
    val speedLabel = "$formattedSpeed SPEED • GLIDE ◄ ►"
    val animatedGlideProgress by animateFloatAsState(
        targetValue = PlayerGestureMath.computeBoostSpeedProgress(boostSpeed),
        animationSpec = MotionSpecs.adaptiveFloatSpring(motionStyle, reducedMotion),
        label = "boost_glide_progress"
    )

    val containerColor = if (isAmoled) {
        Color.Black.copy(alpha = 0.92f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
    }
    val contentTint = if (isAmoled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        shadowElevation = 8.dp,
        modifier = modifier
            .graphicsLayer {
                scaleX = badgeScale
                scaleY = badgeScale
            }
            .testTag("player_speed_boost_badge")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.FastForward,
                    contentDescription = null,
                    tint = contentTint,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { translationX = pulseShift }
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = speedLabel,
                    color = contentTint,
                    style = MaterialTheme.typography.labelLarge.merge(
                        TextStyle(fontFeatureSettings = "tnum")
                    ),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .width(128.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(contentTint.copy(alpha = 0.22f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(animatedGlideProgress.coerceAtLeast(0.06f))
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

@Composable
private fun DoubleTapWaveOverlay(
    side: DoubleTapSide,
    seconds: Int,
    isPlayingAfterTap: Boolean = true,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val disableAnim = reducedMotion || motionStyle == MotionStyle.REDUCED
    val popScale = remember { Animatable(1f) }
    val rippleExpand = remember { Animatable(0.35f) }
    LaunchedEffect(seconds, side, isPlayingAfterTap, disableAnim, motionStyle) {
        if (!disableAnim) {
            launch {
                popScale.snapTo(1.22f)
                popScale.animateTo(1f, MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))
            }
            launch {
                rippleExpand.snapTo(0.35f)
                rippleExpand.animateTo(1.15f, MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 360))
            }
        } else {
            popScale.snapTo(1f)
            rippleExpand.snapTo(1f)
        }
    }

    if (side == DoubleTapSide.CENTER) {
        Box(
            modifier = modifier.size(140.dp),
            contentAlignment = Alignment.Center
        ) {
            if (!disableAnim) {
                val rippleAlpha = (1.15f - rippleExpand.value).coerceIn(0f, 0.48f)
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .graphicsLayer {
                            val s = rippleExpand.value
                            scaleX = s
                            scaleY = s
                            alpha = rippleAlpha
                        }
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                )
            }
            Surface(
                shape = CircleShape,
                color = Color(0xFF0B0D13).copy(alpha = 0.88f),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .size(86.dp)
                    .graphicsLayer {
                        scaleX = popScale.value
                        scaleY = popScale.value
                    }
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (isPlayingAfterTap) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = if (isPlayingAfterTap) "Playing" else "Paused",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }
        }
        return
    }

    val isLeft = side == DoubleTapSide.LEFT
    val waveShape = remember(isLeft) {
        if (isLeft) {
            RoundedCornerShape(topEnd = 180.dp, bottomEnd = 180.dp)
        } else {
            RoundedCornerShape(topStart = 180.dp, bottomStart = 180.dp)
        }
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth(0.38f)
            .clip(waveShape)
            .background(
                Brush.horizontalGradient(
                    colors = if (isLeft) {
                        listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.36f), Color.Transparent)
                    } else {
                        listOf(Color.Transparent, MaterialTheme.colorScheme.primary.copy(alpha = 0.36f))
                    }
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!disableAnim) {
            val rippleAlpha = (1.15f - rippleExpand.value).coerceIn(0f, 0.45f)
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .graphicsLayer {
                        val s = rippleExpand.value
                        scaleX = s
                        scaleY = s
                        alpha = rippleAlpha
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.42f))
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                scaleX = popScale.value
                scaleY = popScale.value
            }
        ) {
            Icon(
                imageVector = if (isLeft) Icons.Default.Replay10 else Icons.Default.Forward10,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isLeft) "-${seconds}s" else "+${seconds}s",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        }
    }
}
