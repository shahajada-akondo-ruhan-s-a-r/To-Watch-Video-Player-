package com.example.ui.screens.settings

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoDelete
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.datastore.PlayerPreferences
import com.example.data.repository.CacheBreakdown
import com.example.data.repository.MediaRepository
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.ToWatchTonalIconBadge
import com.example.ui.theme.applePressScale
import kotlinx.coroutines.delay

@Composable
internal fun LiveAppearanceStudioCard(
    themeModeLabel: String,
    accentLabel: String,
    motionLabel: String
) {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val haptic = LocalHapticFeedback.current
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var previewProgress by remember { mutableFloatStateOf(0.64f) }
    var surfaceElevationMode by remember { mutableIntStateOf(0) }

    LaunchedEffect(isPreviewPlaying) {
        while (isPreviewPlaying) {
            delay(80L)
            previewProgress = if (previewProgress >= 0.98f) 0.12f else (previewProgress + 0.015f)
        }
    }

    val animatedProgress by animateFloatAsState(
        targetValue = previewProgress,
        animationSpec = if (reducedMotion) tween(0) else tween(120, easing = LinearEasing),
        label = "appearance_studio_progress"
    )
    val previewSurfaceColor by animateColorAsState(
        targetValue = when (surfaceElevationMode) {
            1 -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            2 -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
        },
        animationSpec = MotionSpecs.colorMorphSpec(motionStyle, reducedMotion),
        label = "appearance_studio_surface"
    )

    Card(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(emphasized = true),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation(emphasized = true),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("appearance_live_preview")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ToWatchGlass.heroBrush())
                .padding(ToWatchGlass.HeroCardPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    ToWatchTonalIconBadge(
                        icon = Icons.Default.Palette,
                        size = 44.dp,
                        iconSize = 22.dp,
                        shape = CircleShape,
                        onTonalCard = true
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Live Appearance Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$themeModeLabel • $accentLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = ToWatchGlass.PillShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = motionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Surface(
                shape = ToWatchGlass.RowShape,
                color = previewSurfaceColor,
                border = ToWatchGlass.optionalCardBorder(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cinema Cut • 4K HDR",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isPreviewPlaying) "Playing interactive preview • ${(animatedProgress * 100).toInt()}%" else "01:14:20 • Tap swatches or Resume",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        val playInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .applePressScale(playInteraction, pressedScale = 0.92f)
                                .clip(CircleShape)
                                .clickable(interactionSource = playInteraction, indication = null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isPreviewPlaying = !isPreviewPlaying
                                }
                                .testTag("appearance_studio_toggle_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isPreviewPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPreviewPlaying) "Pause preview" else "Play preview",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isPreviewPlaying) "Pause" else "Resume",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    surfaceElevationMode = (surfaceElevationMode + 1) % 3
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .testTag("appearance_studio_swatch_cycle")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondary)
                            )
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiary)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                .clickable {
                                    previewProgress = ((previewProgress + 0.18f) % 0.95f).coerceAtLeast(0.15f)
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedProgress)
                                    .fillMaxHeight()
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
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerGestureStudioCard(
    preferences: PlayerPreferences
) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    var activeZoneIndex by remember { mutableIntStateOf(0) } // 0=Left, 1=Center, 2=Right

    val simulationHint = when (activeZoneIndex) {
        0 -> "Simulated: Left 35% swipe -> Brightness bar appears on the opposite Right edge • Double-tap -${preferences.doubleTapSeekSeconds}s"
        1 -> "Simulated: Center hold -> ${preferences.longPressSpeed}x boost + horizontal speed glide (1.25x..3.5x)"
        else -> "Simulated: Right 35% swipe -> Volume bar appears on the opposite Left edge (boost up to 200%)"
    }

    Card(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(emphasized = true),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation(emphasized = true),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_gesture_guide_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ToWatchGlass.heroBrush())
                .animateContentSize(animationSpec = MotionSpecs.motionSpring(reducedMotion))
                .padding(ToWatchGlass.HeroCardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.TouchApp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Player Gesture Studio",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = ToWatchGlass.PillShape,
                    color = if (preferences.gesturesEnabled) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                ) {
                    Text(
                        text = if (preferences.gesturesEnabled) "Active" else "Paused",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (preferences.gesturesEnabled) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InteractiveGestureZoneTile(
                    title = "Left 35%",
                    action = "Brightness ↑↓\nTap -${preferences.doubleTapSeekSeconds}s",
                    enabled = preferences.gesturesEnabled && preferences.brightnessGestureEnabled,
                    selected = activeZoneIndex == 0,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeZoneIndex = 0
                    },
                    modifier = Modifier.weight(1f).testTag("gesture_studio_zone_left")
                )
                InteractiveGestureZoneTile(
                    title = "Center",
                    action = "Hold ${preferences.longPressSpeed}x ◄►\n↑ Queue • ↓ Close",
                    enabled = preferences.gesturesEnabled,
                    selected = activeZoneIndex == 1,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeZoneIndex = 1
                    },
                    modifier = Modifier.weight(1.25f).testTag("gesture_studio_zone_center")
                )
                InteractiveGestureZoneTile(
                    title = "Right 35%",
                    action = "Volume ↑↓\nTap +${preferences.doubleTapSeekSeconds}s",
                    enabled = preferences.gesturesEnabled && preferences.volumeGestureEnabled,
                    selected = activeZoneIndex == 2,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeZoneIndex = 2
                    },
                    modifier = Modifier.weight(1f).testTag("gesture_studio_zone_right")
                )
            }

            // Interactive zone simulation feedback readout
            Surface(
                shape = ToWatchGlass.RowShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                border = ToWatchGlass.optionalCardBorder(),
                modifier = Modifier.fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = simulationHint,
                    transitionSpec = {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                    },
                    label = "gesture_studio_simulation"
                ) { hint ->
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioCapabilityChip(
                    label = "Seek Scrubbing ←→",
                    active = preferences.gesturesEnabled && preferences.seekGestureEnabled
                )
                StudioCapabilityChip(
                    label = "Pinch Zoom & Pan",
                    active = preferences.gesturesEnabled && preferences.pinchZoomEnabled
                )
                StudioCapabilityChip(
                    label = "Mini Player & Dock Swipes",
                    active = true
                )
            }
        }
    }
}

@Composable
private fun InteractiveGestureZoneTile(
    title: String,
    action: String,
    enabled: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = ToWatchGlass.RowShape,
        color = when {
            !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.38f)
            selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
        },
        border = BorderStroke(
            width = if (selected && enabled) 1.5.dp else 1.dp,
            color = when {
                !enabled -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                selected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
            }
        ),
        modifier = modifier
            .heightIn(min = 78.dp)
            .clip(ToWatchGlass.RowShape)
            .clickable(onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = action,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun StudioCapabilityChip(
    label: String,
    active: Boolean
) {
    Surface(
        shape = CircleShape,
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
        },
        border = ToWatchGlass.optionalCardBorder()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (active) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
internal fun SubtitleLivePreviewCard(
    fontSizeSp: Float,
    bgOpacity: Float,
    fontColor: Color
) {
    Card(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subtitle_live_preview_card")
    ) {
        // Midtone scenic twilight gradient so background opacity 0%..100% contrast is unmistakably visible
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF4B6CB7),
                            Color(0xFF7B8FA1),
                            Color(0xFF8C7A6B)
                        )
                    )
                )
        ) {
            // Subtle sunlit horizon highlight
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .align(Alignment.Center)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.14f),
                                Color(0xFFFFD59E).copy(alpha = 0.24f),
                                Color.White.copy(alpha = 0.12f)
                            )
                        )
                    )
            )
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.36f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = "${fontSizeSp.toInt()}sp • ${(bgOpacity * 100).toInt()}% Box",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = bgOpacity.coerceIn(0f, 1f)))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Sample subtitle preview text",
                    color = fontColor,
                    fontSize = fontSizeSp.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
internal fun CacheBreakdownVisualization(
    breakdown: CacheBreakdown,
    autoCleanEnabled: Boolean,
    autoCleanThresholdMb: Int,
    onAutoCleanToggle: (Boolean) -> Unit,
    onSelectThresholdMb: (Int) -> Unit
) {
    val total = breakdown.totalCacheBytes.coerceAtLeast(1L).toFloat()
    val thumbFrac = (breakdown.thumbnailCacheBytes / total).coerceAtLeast(0f)
    val exoFrac = (breakdown.exoPlayerCacheBytes / total).coerceAtLeast(0f)
    val screenFrac = (breakdown.screenshotCacheBytes / total).coerceAtLeast(0f)
    val shareFrac = (breakdown.tempShareBytes / total).coerceAtLeast(0f)

    val thumbColor = MaterialTheme.colorScheme.primary
    val exoColor = MaterialTheme.colorScheme.tertiary
    val screenColor = MaterialTheme.colorScheme.secondary
    val shareColor = MaterialTheme.colorScheme.error.copy(alpha = 0.85f)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Multi-segment cache bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            if (breakdown.totalCacheBytes > 0L) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (thumbFrac > 0.01f) {
                        Box(modifier = Modifier.weight(thumbFrac).fillMaxHeight().background(thumbColor))
                    }
                    if (exoFrac > 0.01f) {
                        Box(modifier = Modifier.weight(exoFrac).fillMaxHeight().background(exoColor))
                    }
                    if (screenFrac > 0.01f) {
                        Box(modifier = Modifier.weight(screenFrac).fillMaxHeight().background(screenColor))
                    }
                    if (shareFrac > 0.01f) {
                        Box(modifier = Modifier.weight(shareFrac).fillMaxHeight().background(shareColor))
                    }
                }
            }
        }

        // Compact legend row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CacheLegendDot("Thumbnails", thumbColor, breakdown.thumbnailCacheBytes)
            CacheLegendDot("Media", exoColor, breakdown.exoPlayerCacheBytes)
            CacheLegendDot("Shots", screenColor, breakdown.screenshotCacheBytes)
            CacheLegendDot("Share", shareColor, breakdown.tempShareBytes)
        }

        ToWatchGlass.subtleDivider()

        // Auto-Clean Cache configuration
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("cache_autoclean_section"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.AutoDelete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Auto-Clean Cache",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Prune rebuildable caches over threshold (keeps screenshots)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = autoCleanEnabled,
                    onCheckedChange = onAutoCleanToggle,
                    modifier = Modifier.testTag("settings_autoclean_cache_switch")
                )
            }

            if (autoCleanEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(100, 250, 500, 1024).forEach { thresholdMb ->
                        val selected = autoCleanThresholdMb == thresholdMb
                        val label = if (thresholdMb >= 1024) "1 GB" else "$thresholdMb MB"
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectThresholdMb(thresholdMb) },
                            label = { Text(label) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("autoclean_chip_$thresholdMb")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CacheLegendDot(label: String, color: Color, sizeBytes: Long) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = "$label (${MediaRepository.formatBytes(sizeBytes)})",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

internal fun LazyListScope.notificationsSettingsItems(
    preferences: PlayerPreferences,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onTogglePlaybackControls: (Boolean) -> Unit,
    onToggleAppUpdates: (Boolean) -> Unit,
    onToggleShareTransfers: (Boolean) -> Unit,
    onToggleNewVideos: (Boolean) -> Unit
) {
    item(key = "notifications_permission_status") {
        Card(
            shape = ToWatchGlass.CardShape,
            colors = ToWatchGlass.cardColors(emphasized = true),
            border = ToWatchGlass.optionalCardBorder(),
            elevation = ToWatchGlass.cardElevation(emphasized = true),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_notifications_permission_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ToWatchGlass.heroBrush())
                    .padding(ToWatchGlass.HeroCardPadding),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToWatchTonalIconBadge(
                    icon = if (hasNotificationPermission) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                    size = 44.dp,
                    iconSize = 22.dp,
                    shape = CircleShape,
                    onTonalCard = true
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasNotificationPermission) "Notifications Allowed" else "Notifications Paused",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (hasNotificationPermission) {
                            "Choose which alerts To Watch sends to your shade."
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            "Grant notification access to show playback, Share, library & update alerts."
                        } else {
                            "Notifications are managed in system settings."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!hasNotificationPermission) {
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = onRequestNotificationPermission,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .testTag("settings_notifications_enable_btn")
                    ) {
                        Text("Enable")
                    }
                }
            }
        }
    }

    item(key = "notifications_channels") {
        SettingsSectionHeader("Notification Channels")
        Card(
            shape = ToWatchGlass.CardShape,
            colors = ToWatchGlass.cardColors(),
            border = ToWatchGlass.optionalCardBorder(),
            elevation = ToWatchGlass.cardElevation()
        ) {
            Column {
                SettingsSwitchItem(
                    title = "Playback Controls & Background Audio",
                    subtitle = "Lock-screen and shade transport controls during Audio-Only playback",
                    icon = Icons.Default.Headphones,
                    checked = preferences.notifyPlaybackControls,
                    onCheckedChange = onTogglePlaybackControls,
                    modifier = Modifier.testTag("notify_switch_playback")
                )
                ToWatchGlass.subtleDivider()
                SettingsSwitchItem(
                    title = "App Update Alerts",
                    subtitle = "Notify once when a new To Watch release is ready to install",
                    icon = Icons.Default.SystemUpdate,
                    checked = preferences.notifyAppUpdates,
                    onCheckedChange = onToggleAppUpdates,
                    modifier = Modifier.testTag("notify_switch_updates")
                )
                ToWatchGlass.subtleDivider()
                SettingsSwitchItem(
                    title = "File Sharing Progress & Completion",
                    subtitle = "Live transfer progress bar and completion alerts for To Watch Share",
                    icon = Icons.Default.Share,
                    checked = preferences.notifyShareTransfers,
                    onCheckedChange = onToggleShareTransfers,
                    modifier = Modifier.testTag("notify_switch_share")
                )
                ToWatchGlass.subtleDivider()
                SettingsSwitchItem(
                    title = "New Videos Scanned in Library",
                    subtitle = "Alert when library scans detect newly added videos on device",
                    icon = Icons.Default.VideoLibrary,
                    checked = preferences.notifyNewVideos,
                    onCheckedChange = onToggleNewVideos,
                    modifier = Modifier.testTag("notify_switch_new_videos")
                )
            }
        }
    }
}
