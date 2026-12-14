package com.example.ui.screens.player

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.video.spherical.SphericalGLSurfaceView
import androidx.media3.ui.PlayerView
import com.example.data.database.entities.VideoEntity
import com.example.player.PlayerGestureMath
import com.example.ui.components.VideoThumbnail
import com.example.ui.theme.LocalIsAmoledTheme
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

@Immutable
data class AmbientGlowPalette(
    val topColor: Color,
    val bottomColor: Color,
    val leftColor: Color,
    val rightColor: Color
) {
    companion object {
        fun fromAccent(primary: Color, secondary: Color, tertiary: Color): AmbientGlowPalette =
            AmbientGlowPalette(
                topColor = primary,
                bottomColor = secondary,
                leftColor = tertiary,
                rightColor = primary
            )
    }
}

/**
 * Samples edge colors from a tiny downscaled video frame bitmap (e.g., 24x14) into a soft 4-edge glow palette.
 */
fun extractAmbientGlowPalette(
    bitmap: Bitmap,
    fallbackPrimary: Color,
    fallbackSecondary: Color
): AmbientGlowPalette {
    val w = bitmap.width
    val h = bitmap.height
    if (w < 4 || h < 4) {
        return AmbientGlowPalette.fromAccent(fallbackPrimary, fallbackSecondary, fallbackPrimary)
    }
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

    fun avgRegion(xStart: Int, xEnd: Int, yStart: Int, yEnd: Int, fallback: Color): Color {
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0
        for (y in yStart until yEnd) {
            val rowOffset = y * w
            for (x in xStart until xEnd) {
                val argb = pixels[rowOffset + x]
                sumR += (argb shr 16) and 0xFF
                sumG += (argb shr 8) and 0xFF
                sumB += argb and 0xFF
                count++
            }
        }
        if (count == 0) return fallback
        val fbInt = fallback.toArgb()
        val fbTriple = Triple((fbInt shr 16) and 0xFF, (fbInt shr 8) and 0xFF, fbInt and 0xFF)
        val (nr, ng, nb) = PlayerGestureMath.normalizeAmbientGlowRgb(
            r = (sumR / count).toInt(),
            g = (sumG / count).toInt(),
            b = (sumB / count).toInt(),
            fallbackRgb = fbTriple
        )
        return Color(red = nr / 255f, green = ng / 255f, blue = nb / 255f, alpha = 1f)
    }

    val topEnd = (h / 3).coerceAtLeast(1)
    val botStart = (h * 2 / 3).coerceAtMost(h - 1)
    val leftEnd = (w / 3).coerceAtLeast(1)
    val rightStart = (w * 2 / 3).coerceAtMost(w - 1)

    return AmbientGlowPalette(
        topColor = avgRegion(0, w, 0, topEnd, fallbackPrimary),
        bottomColor = avgRegion(0, w, botStart, h, fallbackSecondary),
        leftColor = avgRegion(0, leftEnd, 0, h, fallbackPrimary),
        rightColor = avgRegion(rightStart, w, 0, h, fallbackSecondary)
    )
}

@OptIn(UnstableApi::class)
private suspend fun captureTinySurfaceFrame(playerView: PlayerView): Bitmap? {
    val videoView: View = playerView.videoSurfaceView ?: return null
    if (!videoView.isAttachedToWindow || videoView.width <= 0 || videoView.height <= 0) return null

    if (videoView is TextureView && videoView.isAvailable) {
        return runCatching { videoView.getBitmap(24, 14) }.getOrNull()
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && videoView is SurfaceView) {
        val holder = videoView.holder
        val surface = holder?.surface ?: return null
        if (!surface.isValid) return null

        val destBitmap = Bitmap.createBitmap(24, 14, Bitmap.Config.ARGB_8888)
        return suspendCancellableCoroutine { cont ->
            try {
                val handler = Handler(Looper.getMainLooper())
                PixelCopy.request(
                    videoView,
                    destBitmap,
                    { copyResult ->
                        if (cont.isActive) {
                            if (copyResult == PixelCopy.SUCCESS) {
                                cont.resume(destBitmap)
                            } else {
                                destBitmap.recycle()
                                cont.resume(null)
                            }
                        } else {
                            destBitmap.recycle()
                        }
                    },
                    handler
                )
            } catch (_: Exception) {
                destBitmap.recycle()
                if (cont.isActive) cont.resume(null)
            }
        }
    }
    return null
}

/**
 * Periodically samples tiny frames from the active PlayerView while playing and draws a
 * smooth multi-point cinema ambient glow behind the video surface.
 */
@OptIn(UnstableApi::class)
@Composable
fun AmbientGlowLayer(
    enabled: Boolean,
    isPlaying: Boolean,
    playerView: PlayerView?,
    videoId: String?,
    modifier: Modifier = Modifier
) {
    val isAmoled = LocalIsAmoledTheme.current
    val reducedMotion = LocalReducedMotion.current
    val fallbackPrimary = MaterialTheme.colorScheme.primary
    val fallbackSecondary = MaterialTheme.colorScheme.tertiary

    var targetPalette by remember(videoId, fallbackPrimary, fallbackSecondary) {
        mutableStateOf(AmbientGlowPalette.fromAccent(fallbackPrimary, fallbackSecondary, fallbackPrimary))
    }

    LaunchedEffect(enabled, isPlaying, playerView, videoId) {
        if (!enabled || !isPlaying || playerView == null) return@LaunchedEffect
        val mainHandler = Handler(Looper.getMainLooper())
        while (isActive) {
            val tinyBitmap = withContext(Dispatchers.Main.immediate) {
                captureTinySurfaceFrame(playerView)
            }
            if (tinyBitmap != null) {
                val extracted = withContext(Dispatchers.Default) {
                    runCatching {
                        extractAmbientGlowPalette(tinyBitmap, fallbackPrimary, fallbackSecondary)
                    }.getOrNull()
                }
                if (!tinyBitmap.isRecycled) {
                    tinyBitmap.recycle()
                }
                if (extracted != null) {
                    targetPalette = extracted
                }
            }
            delay(950L)
            @Suppress("UNUSED_EXPRESSION")
            mainHandler
        }
    }

    val animDuration = if (reducedMotion) 1 else 880
    val topGlow by animateColorAsState(targetPalette.topColor, tween(animDuration), label = "ambient_top")
    val bottomGlow by animateColorAsState(targetPalette.bottomColor, tween(animDuration), label = "ambient_bottom")
    val leftGlow by animateColorAsState(targetPalette.leftColor, tween(animDuration), label = "ambient_left")
    val rightGlow by animateColorAsState(targetPalette.rightColor, tween(animDuration), label = "ambient_right")

    if (!enabled) return

    val glowAlphaBase = if (isAmoled) 0.28f else 0.42f

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@drawBehind
                val maxDim = maxOf(w, h)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(topGlow.copy(alpha = glowAlphaBase), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.04f),
                        radius = maxDim * 0.65f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(bottomGlow.copy(alpha = glowAlphaBase * 0.92f), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.96f),
                        radius = maxDim * 0.65f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(leftGlow.copy(alpha = glowAlphaBase), Color.Transparent),
                        center = Offset(w * 0.04f, h * 0.5f),
                        radius = maxDim * 0.62f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(rightGlow.copy(alpha = glowAlphaBase), Color.Transparent),
                        center = Offset(w * 0.96f, h * 0.5f),
                        radius = maxDim * 0.62f
                    )
                )
            }
            .testTag("player_ambient_glow_layer")
    )
}

/**
 * Soft perimeter wash that blends video edges gently into the ambient aura without obscuring the center frame.
 */
@Composable
fun AmbientPerimeterWash(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return
    val tint = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@drawBehind
                val radius = maxOf(w, h) * 0.72f
                drawRect(
                    brush = Brush.radialGradient(
                        0.68f to Color.Transparent,
                        1.0f to tint.copy(alpha = 0.14f),
                        center = Offset(w * 0.5f, h * 0.5f),
                        radius = radius
                    )
                )
            }
    )
}

/**
 * Configures Media3 SphericalGLSurfaceView stereo mode & sensor rotation when 360° View is active,
 * and resumes/pauses the GLSurfaceView so Media3's OrientationListener actually registers.
 */
@OptIn(UnstableApi::class)
fun syncSphericalViewSensorState(playerView: PlayerView?, useGyro: Boolean) {
    val spherical = playerView?.videoSurfaceView as? SphericalGLSurfaceView ?: return
    runCatching {
        spherical.setDefaultStereoMode(C.STEREO_MODE_MONO)
        spherical.setUseSensorRotation(useGyro)
    }
}

@OptIn(UnstableApi::class)
fun resumeSphericalPlayerView(playerView: PlayerView?) {
    playerView ?: return
    runCatching {
        playerView.onResume()
        (playerView.videoSurfaceView as? SphericalGLSurfaceView)?.onResume()
    }
}

@OptIn(UnstableApi::class)
fun pauseSphericalPlayerView(playerView: PlayerView?) {
    playerView ?: return
    runCatching {
        (playerView.videoSurfaceView as? SphericalGLSurfaceView)?.onPause()
        playerView.onPause()
    }
}

/**
 * Fallback gyroscope driver for devices that expose raw Sensor.TYPE_GYROSCOPE without
 * fusion sensors (TYPE_GAME_ROTATION_VECTOR / TYPE_ROTATION_VECTOR). Converts angular velocity
 * into smooth synthetic touch drag events on SphericalGLSurfaceView.
 */
@OptIn(UnstableApi::class)
@Composable
fun SphericalRawGyroFallbackEffect(
    enabled: Boolean,
    playerView: PlayerView?
) {
    val context = LocalContext.current
    DisposableEffect(enabled, playerView) {
        if (!enabled || playerView == null) {
            return@DisposableEffect onDispose {}
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return@DisposableEffect onDispose {}
        val hasFusionSensor =
            sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null ||
                sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null
        val rawGyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (hasFusionSensor || rawGyro == null) {
            return@DisposableEffect onDispose {}
        }

        val spherical = playerView.videoSurfaceView as? SphericalGLSurfaceView
            ?: return@DisposableEffect onDispose {}

        var lastTimestampNs = 0L
        var downTimeMs = 0L
        var virtualX = (spherical.width / 2f).coerceAtLeast(320f)
        var virtualY = (spherical.height / 2f).coerceAtLeast(240f)
        var streamStarted = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (lastTimestampNs == 0L) {
                    lastTimestampNs = event.timestamp
                    return
                }
                val dt = ((event.timestamp - lastTimestampNs) / 1_000_000_000f).coerceIn(0f, 0.08f)
                lastTimestampNs = event.timestamp
                if (dt <= 0f) return

                // Angular velocity in rad/s -> degrees -> SphericalGLSurfaceView TouchTracker px (~25 px/deg)
                val gx = event.values.getOrNull(0) ?: 0f
                val gy = event.values.getOrNull(1) ?: 0f
                if (kotlin.math.abs(gx) < 0.015f && kotlin.math.abs(gy) < 0.015f) return

                val degPerRad = 57.29578f
                val dx = (gy * dt * degPerRad) * 24f
                val dy = (gx * dt * degPerRad) * 24f

                if (!streamStarted) {
                    downTimeMs = SystemClock.uptimeMillis()
                    virtualX = (spherical.width / 2f).coerceAtLeast(320f)
                    virtualY = (spherical.height / 2f).coerceAtLeast(240f)
                    val down = MotionEvent.obtain(downTimeMs, downTimeMs, MotionEvent.ACTION_DOWN, virtualX, virtualY, 0)
                    spherical.dispatchTouchEvent(down)
                    down.recycle()
                    streamStarted = true
                }
                virtualX += dx
                virtualY += dy
                val move = MotionEvent.obtain(downTimeMs, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, virtualX, virtualY, 0)
                spherical.dispatchTouchEvent(move)
                move.recycle()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        sensorManager.registerListener(listener, rawGyro, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            sensorManager.unregisterListener(listener)
            if (streamStarted) {
                val up = MotionEvent.obtain(downTimeMs, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, virtualX, virtualY, 0)
                spherical.dispatchTouchEvent(up)
                up.recycle()
            }
        }
    }
}

/**
 * Forwards pointer MotionEvent actions directly into Media3 SphericalGLSurfaceView so users
 * can pan/tilt smoothly with touch drag inside 360° View alongside gyroscope motion.
 */
@OptIn(UnstableApi::class)
fun dispatchTouchToSphericalSurface(
    playerView: PlayerView?,
    downTimeMs: Long,
    eventTimeMs: Long,
    action: Int,
    x: Float,
    y: Float
) {
    val spherical = playerView?.videoSurfaceView as? SphericalGLSurfaceView ?: return
    val event = MotionEvent.obtain(downTimeMs, eventTimeMs, action, x, y, 0)
    try {
        spherical.dispatchTouchEvent(event)
    } finally {
        event.recycle()
    }
}

@Composable
fun Mode360StatusPill(
    visible: Boolean,
    isGyroEnabled: Boolean,
    hasGyroSensor: Boolean,
    onToggleGyro: () -> Unit,
    onRecenter: () -> Unit,
    onExit360: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val haptic = LocalHapticFeedback.current
    val gyroInteraction = remember { MutableInteractionSource() }
    val recenterInteraction = remember { MutableInteractionSource() }
    val exitInteraction = remember { MutableInteractionSource() }

    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion) MotionSpecs.reducedEnter else {
            fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 160)) +
                scaleIn(initialScale = 0.90f, animationSpec = MotionSpecs.adaptiveFloatSpring(motionStyle, reducedMotion))
        },
        exit = if (reducedMotion) MotionSpecs.reducedExit else {
            fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 140)) +
                scaleOut(targetScale = 0.90f)
        },
        modifier = modifier
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
            shadowElevation = 6.dp,
            modifier = Modifier.testTag("player_360_status_pill")
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Explore,
                    contentDescription = "360° View",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "360°",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Surface(
                    shape = CircleShape,
                    color = if (hasGyroSensor && isGyroEnabled) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(CircleShape)
                        .applePressScale(gyroInteraction, pressedScale = 0.94f)
                        .clickable(interactionSource = gyroInteraction, indication = null) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleGyro()
                        }
                        .testTag("player_360_gyro_toggle_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (hasGyroSensor && isGyroEnabled) Icons.Default.Sensors else Icons.Default.TouchApp,
                            contentDescription = null,
                            tint = if (hasGyroSensor && isGyroEnabled) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (!hasGyroSensor) "Touch Drag" else if (isGyroEnabled) "Gyro + Touch" else "Touch",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (hasGyroSensor && isGyroEnabled) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRecenter()
                    },
                    interactionSource = recenterInteraction,
                    modifier = Modifier
                        .size(38.dp)
                        .applePressScale(recenterInteraction, pressedScale = 0.90f)
                        .testTag("player_360_recenter_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusStrong,
                        contentDescription = "Recenter 360° View",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExit360()
                    },
                    interactionSource = exitInteraction,
                    modifier = Modifier
                        .size(38.dp)
                        .applePressScale(exitInteraction, pressedScale = 0.90f)
                        .testTag("player_360_exit_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Exit 360° View",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun UpNextCountdownOverlay(
    visible: Boolean,
    nextVideo: VideoEntity?,
    secondsRemaining: Int,
    isShortHeight: Boolean,
    onPlayNow: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val haptic = LocalHapticFeedback.current
    val progress = (secondsRemaining.coerceIn(0, 5) / 5f)

    AnimatedVisibility(
        visible = visible && nextVideo != null,
        enter = if (reducedMotion) MotionSpecs.reducedEnter else {
            fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 200)) +
                slideInVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it / 2 }
        },
        exit = if (reducedMotion) MotionSpecs.reducedExit else {
            fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 150)) +
                slideOutVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it / 2 }
        },
        modifier = modifier
    ) {
        nextVideo?.let { video ->
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .widthIn(min = 260.dp, max = if (isShortHeight) 356.dp else 390.dp)
                    .testTag("player_up_next_overlay")
            ) {
                Column(
                    modifier = Modifier.padding(if (isShortHeight) 12.dp else 14.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isShortHeight) 8.dp else 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = if (isShortHeight) 74.dp else 88.dp, height = if (isShortHeight) 44.dp else 52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                        ) {
                            VideoThumbnail(
                                video = video,
                                showDuration = false,
                                showBadges = false,
                                showProgressBar = false,
                                cornerShape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "UP NEXT IN ${secondsRemaining.coerceAtLeast(1)}S",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                letterSpacing = 0.6.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = video.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(36.dp)
                        ) {
                            CircularProgressIndicator(
                                progress = { progress },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                strokeWidth = 3.dp,
                                modifier = Modifier.fillMaxSize()
                            )
                            Text(
                                text = "${secondsRemaining.coerceAtLeast(1)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCancel()
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("player_up_next_cancel_btn")
                        ) {
                            Text("Cancel")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPlayNow()
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("player_up_next_play_now_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Play Now", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
