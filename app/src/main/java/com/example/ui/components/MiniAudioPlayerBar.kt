package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.player.PlaybackProgressState
import com.example.player.PlayerUiState
import com.example.ui.theme.LocalIsAmoledTheme
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.MotionStyle
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import kotlinx.coroutines.flow.StateFlow

@Composable
fun MiniAudioPlayerBar(
    video: VideoEntity,
    playerState: PlayerUiState,
    progressFlow: StateFlow<PlaybackProgressState>,
    onOpenPlayer: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val isDark = LocalIsDarkTheme.current
    val isAmoled = LocalIsAmoledTheme.current
    val barInteraction = remember { MutableInteractionSource() }
    val prevInteraction = remember { MutableInteractionSource() }
    val playInteraction = remember { MutableInteractionSource() }
    val nextInteraction = remember { MutableInteractionSource() }
    val closeInteraction = remember { MutableInteractionSource() }
    val folderLabel = remember(video.id, video.folderName) { video.folderName.ifBlank { "To Watch" } }
    val barContainerColor = when {
        isAmoled -> MaterialTheme.colorScheme.surfaceContainer
        isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surface
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .applePressScale(barInteraction, pressedScale = 0.985f)
            .clip(ToWatchGlass.CardShape)
            .clickable(
                interactionSource = barInteraction,
                indication = androidx.compose.material3.ripple()
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpenPlayer()
            }
            .testTag("mini_audio_player_bar"),
        shape = ToWatchGlass.CardShape,
        color = barContainerColor,
        tonalElevation = 0.dp,
        shadowElevation = if (isAmoled) 0.dp else 10.dp,
        border = ToWatchGlass.optionalCardBorder()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Isolated high-frequency progress strip — only this bar recomposes on 250ms ticks
            MiniPlayerLiveProgressBar(
                videoDurationMs = video.duration,
                fallbackDurationMs = playerState.durationMs,
                progressFlow = progressFlow
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val thumbGlowAlpha = if (playerState.isPlaying && !reducedMotion && motionStyle != MotionStyle.REDUCED) {
                    val glowTransition = rememberInfiniteTransition(label = "mini_thumb_glow")
                    val alpha by glowTransition.animateFloat(
                        initialValue = 0.35f,
                        targetValue = 0.85f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "mini_thumb_glow_alpha"
                    )
                    alpha
                } else if (playerState.isPlaying) {
                    0.75f
                } else {
                    0f
                }

                Box(
                    modifier = Modifier
                        .size(width = 72.dp, height = 42.dp)
                        .clip(ToWatchGlass.ThumbShape)
                        .then(
                            if (thumbGlowAlpha > 0f) {
                                Modifier.border(
                                    width = 1.4.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = thumbGlowAlpha),
                                    shape = ToWatchGlass.ThumbShape
                                )
                            } else {
                                Modifier
                            }
                        )
                ) {
                    VideoThumbnail(
                        video = video,
                        showDuration = false,
                        showBadges = false,
                        showProgressBar = false,
                        isCompact = true,
                        cornerShape = ToWatchGlass.ThumbShape,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (playerState.isPlaying) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(3.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            MiniEqualizerPulse(reducedMotion = reducedMotion || motionStyle == MotionStyle.REDUCED)
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = video.title,
                        transitionSpec = {
                            if (reducedMotion || motionStyle == MotionStyle.REDUCED) {
                                MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                            } else {
                                (fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 180)) +
                                    slideInVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { it / 3 }) togetherWith
                                    (fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 120)) +
                                        slideOutVertically(animationSpec = MotionSpecs.adaptiveOffsetSpring(motionStyle, reducedMotion)) { -it / 3 })
                            }
                        },
                        label = "mini_player_title_switch"
                    ) { activeTitle ->
                        Text(
                            text = activeTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    MiniPlayerLiveSubtitle(
                        folderLabel = folderLabel,
                        videoDurationMs = video.duration,
                        fallbackDurationMs = playerState.durationMs,
                        progressFlow = progressFlow
                    )
                }

                if (playerState.hasPrevious) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPreviousClick()
                        },
                        interactionSource = prevInteraction,
                        modifier = Modifier
                            .size(48.dp)
                            .applePressScale(prevInteraction, pressedScale = 0.90f)
                            .testTag("mini_player_prev_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Previous track",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPlayPauseClick()
                    },
                    interactionSource = playInteraction,
                    modifier = Modifier
                        .size(48.dp)
                        .applePressScale(playInteraction, pressedScale = 0.88f)
                        .testTag("mini_player_play_pause_btn")
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AnimatedContent(
                                targetState = playerState.isPlaying,
                                transitionSpec = {
                                    if (reducedMotion || motionStyle == MotionStyle.REDUCED) {
                                        MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                                    } else {
                                        (fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 130)) +
                                            scaleIn(initialScale = 0.66f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))) togetherWith
                                            (fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 100)) + scaleOut(targetScale = 0.70f))
                                    }
                                },
                                label = "mini_play_pause_morph"
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (playing) "Pause audio" else "Play audio",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                if (playerState.hasNext) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNextClick()
                        },
                        interactionSource = nextInteraction,
                        modifier = Modifier
                            .size(48.dp)
                            .applePressScale(nextInteraction, pressedScale = 0.90f)
                            .testTag("mini_player_next_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Next track",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCloseClick()
                    },
                    interactionSource = closeInteraction,
                    modifier = Modifier
                        .size(48.dp)
                        .applePressScale(closeInteraction, pressedScale = 0.90f)
                        .testTag("mini_player_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Audio-Only mini player",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniEqualizerPulse(reducedMotion: Boolean) {
    val barColor = MaterialTheme.colorScheme.primary
    if (reducedMotion) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.height(10.dp)
        ) {
            Box(Modifier.width(2.dp).height(6.dp).clip(CircleShape).background(barColor))
            Box(Modifier.width(2.dp).height(10.dp).clip(CircleShape).background(barColor))
            Box(Modifier.width(2.dp).height(7.dp).clip(CircleShape).background(barColor))
            Box(Modifier.width(2.dp).height(5.dp).clip(CircleShape).background(barColor))
        }
        return
    }
    val transition = rememberInfiniteTransition(label = "mini_eq_pulse")
    val b1 by transition.animateFloat(
        initialValue = 0.30f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(430, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq_b1"
    )
    val b2 by transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(tween(340, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq_b2"
    )
    val b3 by transition.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.96f,
        animationSpec = infiniteRepeatable(tween(510, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq_b3"
    )
    val b4 by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(390, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq_b4"
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(10.dp)
    ) {
        Box(Modifier.width(2.dp).height((10f * b1).dp).clip(CircleShape).background(barColor))
        Box(Modifier.width(2.dp).height((10f * b2).dp).clip(CircleShape).background(barColor))
        Box(Modifier.width(2.dp).height((10f * b3).dp).clip(CircleShape).background(barColor))
        Box(Modifier.width(2.dp).height((10f * b4).dp).clip(CircleShape).background(barColor))
    }
}

@Composable
private fun MiniPlayerLiveProgressBar(
    videoDurationMs: Long,
    fallbackDurationMs: Long,
    progressFlow: StateFlow<PlaybackProgressState>
) {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val progressState by progressFlow.collectAsStateWithLifecycle()
    val totalMs = videoDurationMs.coerceAtLeast(progressState.durationMs).coerceAtLeast(fallbackDurationMs).coerceAtLeast(1L)
    val rawProgress = (progressState.positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 220),
        label = "mini_player_progress"
    )
    LinearProgressIndicator(
        progress = { animatedProgress },
        modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    )
}

@Composable
private fun MiniPlayerLiveSubtitle(
    folderLabel: String,
    videoDurationMs: Long,
    fallbackDurationMs: Long,
    progressFlow: StateFlow<PlaybackProgressState>
) {
    val progressState by progressFlow.collectAsStateWithLifecycle()
    val totalMs = videoDurationMs.coerceAtLeast(progressState.durationMs).coerceAtLeast(fallbackDurationMs).coerceAtLeast(1L)
    val timeLabel = "${MediaRepository.formatDuration(progressState.positionMs)} / ${MediaRepository.formatDuration(totalMs)}"
    Text(
        text = "Audio Mode • $folderLabel • $timeLabel",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}
