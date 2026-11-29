package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.datastore.PlayerPreferences
import com.example.data.repository.VideoSortOrder
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale

@Immutable
data class VideoDisplayConfig(
    val showThumbnails: Boolean = true,
    val showDuration: Boolean = true,
    val showResolution: Boolean = true,
    val showSize: Boolean = true,
    val showFormat: Boolean = true,
    val showFolder: Boolean = true,
    val showProgressBar: Boolean = true
) {
    companion object {
        fun fromPreferences(prefs: PlayerPreferences): VideoDisplayConfig {
            return VideoDisplayConfig(
                showThumbnails = prefs.showThumbnails,
                showDuration = prefs.showDurationBadge,
                showResolution = prefs.showResolutionBadge,
                showSize = prefs.showSizeBadge,
                showFormat = prefs.showFormatBadge,
                showFolder = prefs.showFolderLabel,
                showProgressBar = prefs.showProgressBar
            )
        }
    }
}

enum class QuickViewField {
    THUMBNAILS,
    DURATION,
    SIZE,
    RESOLUTION,
    FORMAT,
    FOLDER,
    PROGRESS_BAR
}

private enum class SortDimension(
    val label: String,
    val icon: ImageVector,
    val ascOrder: VideoSortOrder,
    val descOrder: VideoSortOrder
) {
    TITLE("Title", Icons.Default.SortByAlpha, VideoSortOrder.NAME_ASC, VideoSortOrder.NAME_DESC),
    DURATION("Duration", Icons.Default.Timer, VideoSortOrder.DURATION_ASC, VideoSortOrder.DURATION_DESC),
    DATE("Date", Icons.Default.CalendarToday, VideoSortOrder.DATE_ASC, VideoSortOrder.DATE_DESC),
    SIZE("Size", Icons.Default.Storage, VideoSortOrder.SIZE_ASC, VideoSortOrder.SIZE_DESC)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickViewBottomSheet(
    isGridView: Boolean,
    sortOrder: VideoSortOrder,
    displayConfig: VideoDisplayConfig,
    onSetGridView: (Boolean) -> Unit,
    onSetSortOrder: (VideoSortOrder) -> Unit,
    onToggleField: (QuickViewField, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current

    val activeDimension = when (sortOrder) {
        VideoSortOrder.NAME_ASC, VideoSortOrder.NAME_DESC -> SortDimension.TITLE
        VideoSortOrder.DURATION_ASC, VideoSortOrder.DURATION_DESC -> SortDimension.DURATION
        VideoSortOrder.DATE_ASC, VideoSortOrder.DATE_DESC -> SortDimension.DATE
        VideoSortOrder.SIZE_ASC, VideoSortOrder.SIZE_DESC -> SortDimension.SIZE
    }
    val isAscending = when (sortOrder) {
        VideoSortOrder.NAME_ASC,
        VideoSortOrder.DURATION_ASC,
        VideoSortOrder.DATE_ASC,
        VideoSortOrder.SIZE_ASC -> true
        else -> false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
                .testTag("quick_view_sheet"),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quick View",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Layout, sorting & visible video details",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("quick_view_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Quick View",
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // 1. Layout Section (List vs Grid)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Layout",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LayoutOptionPill(
                        label = "List",
                        icon = Icons.AutoMirrored.Filled.ViewList,
                        selected = !isGridView,
                        reducedMotion = reducedMotion,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSetGridView(false)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_view_list_btn")
                    )
                    LayoutOptionPill(
                        label = "Grid",
                        icon = Icons.Default.GridView,
                        selected = isGridView,
                        reducedMotion = reducedMotion,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSetGridView(true)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_view_grid_btn")
                    )
                }
            }

            ToWatchGlass.subtleDivider(alpha = 0.55f)

            // 2. Sort By Circles + Ascending/Descending Toggle
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Sort By",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    val dirInteraction = remember { MutableInteractionSource() }
                    val arrowRotation by animateFloatAsState(
                        targetValue = if (isAscending) 0f else 180f,
                        animationSpec = if (reducedMotion) snap() else MotionSpecs.CupertinoGlideSpring,
                        label = "sort_direction_arrow_rot"
                    )
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSetSortOrder(
                                if (isAscending) activeDimension.descOrder else activeDimension.ascOrder
                            )
                        },
                        interactionSource = dirInteraction,
                        shape = ToWatchGlass.PillShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .applePressScale(dirInteraction, pressedScale = 0.93f)
                            .testTag("quick_view_sort_direction_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowUpward,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer { rotationZ = arrowRotation }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            AnimatedContent(
                                targetState = if (isAscending) "Ascending" else "Descending",
                                transitionSpec = {
                                    if (reducedMotion) {
                                        MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                                    } else {
                                        fadeIn(tween(150)) togetherWith fadeOut(tween(110))
                                    }
                                },
                                label = "sort_direction_label"
                            ) { label ->
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SortDimension.entries.forEach { dim ->
                        val selected = dim == activeDimension
                        val bgColor by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                            animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
                            label = "sort_circle_bg_${dim.name}"
                        )
                        val iconTint by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
                            label = "sort_circle_fg_${dim.name}"
                        )
                        val interaction = remember(dim.name) { MutableInteractionSource() }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .applePressScale(interaction, pressedScale = 0.93f)
                                .clickable(
                                    interactionSource = interaction,
                                    indication = ripple()
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSetSortOrder(if (isAscending) dim.ascOrder else dim.descOrder)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("quick_view_sort_${dim.name.lowercase()}")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = bgColor,
                                border = ToWatchGlass.optionalCardBorder(selected = false),
                                modifier = Modifier.size(54.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = dim.icon,
                                        contentDescription = dim.label,
                                        tint = iconTint,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = dim.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            ToWatchGlass.subtleDivider(alpha = 0.55f)

            // 3. Display Fields
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Display Fields",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DisplayFieldChip(
                        label = "Thumbnails",
                        selected = displayConfig.showThumbnails,
                        icon = Icons.Default.Image,
                        onClick = { onToggleField(QuickViewField.THUMBNAILS, !displayConfig.showThumbnails) },
                        modifier = Modifier.testTag("quick_view_field_thumbnails")
                    )
                    DisplayFieldChip(
                        label = "Duration",
                        selected = displayConfig.showDuration,
                        icon = Icons.Default.Timer,
                        onClick = { onToggleField(QuickViewField.DURATION, !displayConfig.showDuration) },
                        modifier = Modifier.testTag("quick_view_field_duration")
                    )
                    DisplayFieldChip(
                        label = "Size",
                        selected = displayConfig.showSize,
                        icon = Icons.Default.Storage,
                        onClick = { onToggleField(QuickViewField.SIZE, !displayConfig.showSize) },
                        modifier = Modifier.testTag("quick_view_field_size")
                    )
                    DisplayFieldChip(
                        label = "Resolution",
                        selected = displayConfig.showResolution,
                        onClick = { onToggleField(QuickViewField.RESOLUTION, !displayConfig.showResolution) },
                        modifier = Modifier.testTag("quick_view_field_resolution")
                    )
                    DisplayFieldChip(
                        label = "Format",
                        selected = displayConfig.showFormat,
                        onClick = { onToggleField(QuickViewField.FORMAT, !displayConfig.showFormat) },
                        modifier = Modifier.testTag("quick_view_field_format")
                    )
                    DisplayFieldChip(
                        label = "Folder",
                        selected = displayConfig.showFolder,
                        icon = Icons.Default.Folder,
                        onClick = { onToggleField(QuickViewField.FOLDER, !displayConfig.showFolder) },
                        modifier = Modifier.testTag("quick_view_field_folder")
                    )
                    DisplayFieldChip(
                        label = "Progress Bar",
                        selected = displayConfig.showProgressBar,
                        icon = Icons.Default.LinearScale,
                        onClick = { onToggleField(QuickViewField.PROGRESS_BAR, !displayConfig.showProgressBar) },
                        modifier = Modifier.testTag("quick_view_field_progress")
                    )
                }
            }
        }
    }
}

@Composable
private fun LayoutOptionPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember(label) { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
        label = "layout_pill_bg_$label"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = MotionSpecs.motionTween(reducedMotion, 160),
        label = "layout_pill_fg_$label"
    )
    val selectedScale by animateFloatAsState(
        targetValue = if (selected && !reducedMotion) 1.02f else 1f,
        animationSpec = if (reducedMotion) snap() else MotionSpecs.CupertinoGlideSpring,
        label = "layout_pill_scale_$label"
    )
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = ToWatchGlass.RowShape,
        color = bg,
        border = ToWatchGlass.optionalCardBorder(selected = selected),
        modifier = modifier
            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            .applePressScale(interaction, pressedScale = 0.96f)
            .graphicsLayer {
                scaleX = selectedScale
                scaleY = selectedScale
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(21.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = fg,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DisplayFieldChip(
    label: String,
    selected: Boolean,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember(label) { MutableInteractionSource() }
    FilterChip(
        selected = selected,
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        interactionSource = interaction,
        leadingIcon = {
            AnimatedContent(
                targetState = selected,
                transitionSpec = {
                    if (reducedMotion) {
                        MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                    } else {
                        (fadeIn(tween(130)) + scaleIn(initialScale = 0.7f, animationSpec = MotionSpecs.CupertinoDetentSpring)) togetherWith
                            (fadeOut(tween(90)) + scaleOut(targetScale = 0.7f))
                    }
                },
                label = "display_field_icon_$label"
            ) { isSelected ->
                if (isSelected) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                } else if (icon != null) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                } else {
                    Spacer(modifier = Modifier.size(0.dp))
                }
            }
        },
        label = { Text(label, maxLines = 1, softWrap = false) },
        colors = ToWatchGlass.filterChipColors(),
        border = ToWatchGlass.filterChipBorder(selected),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .applePressScale(interaction, pressedScale = 0.94f)
    )
}
