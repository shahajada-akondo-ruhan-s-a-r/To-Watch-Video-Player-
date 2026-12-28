package com.example.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.example.R
import com.example.ui.theme.MotionSpecs

data class PlayerOverflowMenuState(
    val isLandscape: Boolean,
    val isPrivateVideo: Boolean,
    val isAudioOnly: Boolean,
    val isLiveStream: Boolean,
    val autoPlayNextEnabled: Boolean,
    val is360ModeEnabled: Boolean,
    val ambientModeEnabled: Boolean,
    val isAutoRotateMode: Boolean,
    val repeatMode: Int,
    val abLoopStartMs: Long?,
    val abLoopEndMs: Long?,
    val decoderMode: String,
    val isVideoFilterActive: Boolean,
    val chapterCount: Int,
    val showStatsOverlay: Boolean
)

data class PlayerOverflowMenuActions(
    val onDismiss: () -> Unit,
    val onOpenQueue: () -> Unit,
    val onCaptureFrame: () -> Unit,
    val onToggleAutoPlayNext: () -> Unit,
    val onToggle360: () -> Unit,
    val onToggleAmbientMode: () -> Unit,
    val onToggleAutoRotate: () -> Unit,
    val onToggleRepeat: () -> Unit,
    val onStepAbLoop: () -> Unit,
    val onOpenAudioTracks: () -> Unit,
    val onOpenEqualizer: () -> Unit,
    val onToggleAudioOnly: () -> Unit,
    val onOpenSleepTimer: () -> Unit,
    val onOpenQualityDecoder: () -> Unit,
    val onOpenVideoFilters: () -> Unit,
    val onOpenChapters: () -> Unit,
    val onToggleStats: () -> Unit,
    val onOpenDetails: () -> Unit
)

@Composable
fun PlayerPortraitOverflowDropdown(
    expanded: Boolean,
    maxHeightDp: Int,
    state: PlayerOverflowMenuState,
    actions: PlayerOverflowMenuActions
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = actions.onDismiss,
        modifier = Modifier
            .widthIn(min = 248.dp, max = 310.dp)
            .heightIn(max = maxHeightDp.coerceIn(220, 480).dp)
            .testTag("player_portrait_menu_dropdown")
    ) {
        val onLabel = stringResource(R.string.status_on)
        val offLabel = stringResource(R.string.status_off)

        DropdownMenuItem(
            text = { Text(stringResource(R.string.playback_queue), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
            onClick = { actions.onDismiss(); actions.onOpenQueue() },
            modifier = Modifier.testTag("player_menu_queue")
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.capture_frame), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
            onClick = { actions.onDismiss(); actions.onCaptureFrame() },
            modifier = Modifier.testTag("player_menu_capture_frame")
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.auto_play_next), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = {
                Icon(
                    Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = null,
                    tint = if (state.autoPlayNextEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            },
            trailingIcon = {
                Text(
                    text = if (state.autoPlayNextEnabled) onLabel else offLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (state.autoPlayNextEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            onClick = { actions.onDismiss(); actions.onToggleAutoPlayNext() },
            modifier = Modifier.testTag("player_menu_autoplay_next")
        )
        if (!state.isAudioOnly) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.view_360), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = {
                    Icon(
                        Icons.Default.Explore,
                        contentDescription = null,
                        tint = if (state.is360ModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                },
                trailingIcon = {
                    Text(
                        text = if (state.is360ModeEnabled) onLabel else offLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (state.is360ModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = { actions.onDismiss(); actions.onToggle360() },
                modifier = Modifier.testTag("player_menu_360_view")
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ambient_mode), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = if (state.ambientModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                },
                trailingIcon = {
                    Text(
                        text = if (state.ambientModeEnabled) onLabel else offLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (state.ambientModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = { actions.onDismiss(); actions.onToggleAmbientMode() },
                modifier = Modifier.testTag("player_menu_ambient_mode")
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = {
                Text(
                    if (state.isAutoRotateMode) stringResource(R.string.auto_rotate_sensor_on)
                    else stringResource(R.string.auto_rotate_sensor_enable),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Default.ScreenRotation,
                    contentDescription = null,
                    tint = if (state.isAutoRotateMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            },
            onClick = { actions.onDismiss(); actions.onToggleAutoRotate() },
            modifier = Modifier.testTag("player_menu_auto_rotate")
        )
        DropdownMenuItem(
            text = {
                val label = when (state.repeatMode) {
                    Player.REPEAT_MODE_ONE -> stringResource(R.string.repeat_one)
                    Player.REPEAT_MODE_ALL -> stringResource(R.string.repeat_all)
                    else -> stringResource(R.string.repeat_off)
                }
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            leadingIcon = { Icon(Icons.Default.Repeat, contentDescription = null) },
            onClick = { actions.onDismiss(); actions.onToggleRepeat() },
            modifier = Modifier.testTag("player_menu_repeat")
        )
        DropdownMenuItem(
            text = {
                val label = when {
                    state.abLoopStartMs != null && state.abLoopEndMs != null -> stringResource(R.string.ab_loop_clear)
                    state.abLoopStartMs != null -> stringResource(R.string.ab_loop_set_b)
                    else -> stringResource(R.string.ab_loop_set_a)
                }
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            leadingIcon = {
                Icon(
                    Icons.Default.Loop,
                    contentDescription = null,
                    tint = if (state.abLoopStartMs != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                )
            },
            onClick = { actions.onDismiss(); actions.onStepAbLoop() },
            modifier = Modifier.testTag("player_menu_ab_loop")
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.audio_tracks), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Audiotrack, contentDescription = null) },
            onClick = { actions.onDismiss(); actions.onOpenAudioTracks() }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.equalizer_and_sound), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.GraphicEq, contentDescription = null) },
            onClick = { actions.onDismiss(); actions.onOpenEqualizer() }
        )
        if (!state.isPrivateVideo) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (state.isAudioOnly) stringResource(R.string.video_mode)
                        else stringResource(R.string.audio_only_mode),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = { Icon(Icons.Default.Headphones, contentDescription = null) },
                onClick = { actions.onDismiss(); actions.onToggleAudioOnly() }
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.sleep_timer), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Bedtime, contentDescription = null) },
            onClick = { actions.onDismiss(); actions.onOpenSleepTimer() }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.quality_and_decoder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.HighQuality, contentDescription = null) },
            trailingIcon = {
                Text(
                    text = state.decoderMode.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            },
            onClick = { actions.onDismiss(); actions.onOpenQualityDecoder() },
            modifier = Modifier.testTag("player_menu_quality_decoder")
        )
        if (!state.isAudioOnly) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.video_filters_color), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = {
                    Icon(
                        Icons.Default.Tune,
                        contentDescription = null,
                        tint = if (state.isVideoFilterActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                },
                onClick = { actions.onDismiss(); actions.onOpenVideoFilters() },
                modifier = Modifier.testTag("player_menu_video_filters")
            )
        }
        if (!state.isLiveStream) {
            DropdownMenuItem(
                text = { Text("${stringResource(R.string.chapters_bookmarks)} (${state.chapterCount})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Bookmarks, contentDescription = null) },
                onClick = { actions.onDismiss(); actions.onOpenChapters() },
                modifier = Modifier.testTag("player_menu_chapters")
            )
        }
        DropdownMenuItem(
            text = {
                Text(
                    if (state.showStatsOverlay) stringResource(R.string.hide_stats_for_nerds)
                    else stringResource(R.string.stats_for_nerds),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Default.Assessment,
                    contentDescription = null,
                    tint = if (state.showStatsOverlay) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            },
            onClick = { actions.onDismiss(); actions.onToggleStats() },
            modifier = Modifier.testTag("player_menu_stats")
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.video_details), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
            onClick = { actions.onDismiss(); actions.onOpenDetails() }
        )
    }
}

@Composable
fun PlayerLandscapeSideDrawer(
    visible: Boolean,
    reducedMotion: Boolean,
    state: PlayerOverflowMenuState,
    actions: PlayerOverflowMenuActions,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(160)),
            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = actions.onDismiss
                    )
                    .testTag("player_landscape_menu_scrim")
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else {
                slideInHorizontally(animationSpec = tween(220)) { it } + fadeIn(tween(160))
            },
            exit = if (reducedMotion) MotionSpecs.reducedExit else {
                slideOutHorizontally(animationSpec = tween(180)) { it } + fadeOut(tween(130))
            },
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            val onLabel = stringResource(R.string.status_on)
            val offLabel = stringResource(R.string.status_off)

            Surface(
                color = Color(0xF012141E),
                contentColor = Color.White,
                shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                tonalElevation = 0.dp,
                shadowElevation = 16.dp,
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(min = 272.dp, max = 320.dp)
                    .width(304.dp)
                    .testTag("player_landscape_menu_drawer")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End
                            )
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.more_options),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = actions.onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("player_landscape_menu_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp)
                            .testTag("player_landscape_menu_scroll")
                    ) {
                        DrawerMenuRow(
                            icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                            label = stringResource(R.string.auto_play_next),
                            badge = if (state.autoPlayNextEnabled) onLabel else offLabel,
                            highlighted = state.autoPlayNextEnabled,
                            onClick = { actions.onDismiss(); actions.onToggleAutoPlayNext() },
                            testTag = "player_menu_autoplay_next"
                        )
                        if (!state.isAudioOnly) {
                            DrawerMenuRow(
                                icon = Icons.Default.Explore,
                                label = stringResource(R.string.view_360),
                                badge = if (state.is360ModeEnabled) onLabel else offLabel,
                                highlighted = state.is360ModeEnabled,
                                onClick = { actions.onDismiss(); actions.onToggle360() },
                                testTag = "player_menu_360_view"
                            )
                            DrawerMenuRow(
                                icon = Icons.Default.AutoAwesome,
                                label = stringResource(R.string.ambient_mode),
                                badge = if (state.ambientModeEnabled) onLabel else offLabel,
                                highlighted = state.ambientModeEnabled,
                                onClick = { actions.onDismiss(); actions.onToggleAmbientMode() },
                                testTag = "player_menu_ambient_mode"
                            )
                        }

                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        DrawerMenuRow(
                            icon = Icons.Default.ScreenRotation,
                            label = if (state.isAutoRotateMode) stringResource(R.string.auto_rotate_sensor_on)
                            else stringResource(R.string.auto_rotate_sensor_enable),
                            badge = if (state.isAutoRotateMode) onLabel else null,
                            highlighted = state.isAutoRotateMode,
                            onClick = { actions.onDismiss(); actions.onToggleAutoRotate() },
                            testTag = "player_menu_auto_rotate"
                        )
                        DrawerMenuRow(
                            icon = Icons.Default.Repeat,
                            label = when (state.repeatMode) {
                                Player.REPEAT_MODE_ONE -> stringResource(R.string.repeat_one)
                                Player.REPEAT_MODE_ALL -> stringResource(R.string.repeat_all)
                                else -> stringResource(R.string.repeat_off)
                            },
                            highlighted = state.repeatMode != Player.REPEAT_MODE_OFF,
                            onClick = { actions.onDismiss(); actions.onToggleRepeat() },
                            testTag = "player_menu_repeat"
                        )
                        DrawerMenuRow(
                            icon = Icons.Default.Loop,
                            label = when {
                                state.abLoopStartMs != null && state.abLoopEndMs != null -> stringResource(R.string.ab_loop_clear)
                                state.abLoopStartMs != null -> stringResource(R.string.ab_loop_set_b)
                                else -> stringResource(R.string.ab_loop_set_a)
                            },
                            highlighted = state.abLoopStartMs != null,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            onClick = { actions.onDismiss(); actions.onStepAbLoop() },
                            testTag = "player_menu_ab_loop"
                        )

                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        DrawerMenuRow(
                            icon = Icons.Default.Audiotrack,
                            label = stringResource(R.string.audio_tracks),
                            onClick = { actions.onDismiss(); actions.onOpenAudioTracks() }
                        )
                        DrawerMenuRow(
                            icon = Icons.Default.GraphicEq,
                            label = stringResource(R.string.equalizer_and_sound),
                            onClick = { actions.onDismiss(); actions.onOpenEqualizer() }
                        )
                        if (!state.isPrivateVideo) {
                            DrawerMenuRow(
                                icon = Icons.Default.Headphones,
                                label = if (state.isAudioOnly) stringResource(R.string.video_mode)
                                else stringResource(R.string.audio_only_mode),
                                highlighted = state.isAudioOnly,
                                onClick = { actions.onDismiss(); actions.onToggleAudioOnly() }
                            )
                        }
                        DrawerMenuRow(
                            icon = Icons.Default.Bedtime,
                            label = stringResource(R.string.sleep_timer),
                            onClick = { actions.onDismiss(); actions.onOpenSleepTimer() }
                        )

                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        DrawerMenuRow(
                            icon = Icons.Default.HighQuality,
                            label = stringResource(R.string.quality_and_decoder),
                            badge = state.decoderMode.uppercase(),
                            highlighted = state.decoderMode.lowercase() != "auto",
                            onClick = { actions.onDismiss(); actions.onOpenQualityDecoder() },
                            testTag = "player_menu_quality_decoder"
                        )
                        if (!state.isAudioOnly) {
                            DrawerMenuRow(
                                icon = Icons.Default.Tune,
                                label = stringResource(R.string.video_filters_color),
                                highlighted = state.isVideoFilterActive,
                                onClick = { actions.onDismiss(); actions.onOpenVideoFilters() },
                                testTag = "player_menu_video_filters"
                            )
                        }
                        if (!state.isLiveStream) {
                            DrawerMenuRow(
                                icon = Icons.Default.Bookmarks,
                                label = "${stringResource(R.string.chapters_bookmarks)} (${state.chapterCount})",
                                onClick = { actions.onDismiss(); actions.onOpenChapters() },
                                testTag = "player_menu_chapters"
                            )
                        }
                        DrawerMenuRow(
                            icon = Icons.Default.Assessment,
                            label = if (state.showStatsOverlay) stringResource(R.string.hide_stats_for_nerds)
                            else stringResource(R.string.stats_for_nerds),
                            badge = if (state.showStatsOverlay) onLabel else offLabel,
                            highlighted = state.showStatsOverlay,
                            onClick = { actions.onDismiss(); actions.onToggleStats() },
                            testTag = "player_menu_stats"
                        )

                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        DrawerMenuRow(
                            icon = Icons.Default.Info,
                            label = stringResource(R.string.video_details),
                            onClick = { actions.onDismiss(); actions.onOpenDetails() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerMenuRow(
    icon: ImageVector,
    label: String,
    badge: String? = null,
    highlighted: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
    testTag: String? = null
) {
    val activeTint = if (highlighted) accentColor else Color.White.copy(alpha = 0.88f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = activeTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.94f),
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!badge.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (highlighted) accentColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f),
                border = BorderStroke(
                    0.5.dp,
                    if (highlighted) accentColor.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.18f)
                )
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (highlighted) accentColor else Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}
