package com.example.ui.screens.player

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.database.entities.VideoChapterEntity
import com.example.data.repository.MediaRepository
import com.example.player.PlayerStatsSnapshot
import com.example.player.SignalQuality
import com.example.player.VideoFilterSpec
import com.example.player.VideoQualityOption
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.rememberResponsiveContainerHeightDp
import com.example.ui.theme.tvFocusHighlight
import java.util.Locale

@Composable
fun SignalHealthBadge(
    signalQuality: SignalQuality,
    bufferAheadSec: Float,
    modifier: Modifier = Modifier
) {
    val dotColor = when (signalQuality) {
        SignalQuality.GOOD -> Color(0xFF22C55E)
        SignalQuality.FAIR -> Color(0xFFF59E0B)
        SignalQuality.POOR -> Color(0xFFEF4444)
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0x990B0E16),
        border = BorderStroke(0.8.dp, dotColor.copy(alpha = 0.55f)),
        modifier = modifier.testTag("player_signal_health_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = "${signalQuality.label} · ${String.format(Locale.US, "%.1fs", bufferAheadSec)}",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun StatsForNerdsOverlay(
    stats: PlayerStatsSnapshot,
    measuredBitrateBps: Int,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveBitrate = if (measuredBitrateBps > 0) measuredBitrateBps else stats.videoBitrateBps
    val bitrateText = if (effectiveBitrate > 0) {
        String.format(Locale.US, "%.2f Mbps", effectiveBitrate / 1_000_000f)
    } else "—"
    val fpsText = if (stats.fps > 0f) String.format(Locale.US, "%.1f fps", stats.fps) else "—"
    val decoderTag = if (stats.activeVideoDecoder != "—") {
        "${if (stats.isSoftwareDecoder) "SW" else "HW"} (${stats.activeVideoDecoder.take(22)})"
    } else "—"

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xD9090D16),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = modifier
            .widthIn(min = 230.dp, max = 320.dp)
            .testTag("player_stats_overlay")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Stats for Nerds",
                    color = Color(0xFF93C5FD),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .tvFocusHighlight(shape = CircleShape)
                        .testTag("player_stats_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close stats",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            StatRow("Resolution", stats.resolution)
            StatRow("Video Codec", stats.videoCodec)
            StatRow("Audio Codec", stats.audioCodec)
            StatRow("Frame Rate", fpsText)
            StatRow("Bitrate", bitrateText)
            StatRow("Dropped Frames", stats.droppedFrames.toString())
            StatRow("Decoder", decoderTag)
            StatRow("Buffer Ahead", String.format(Locale.US, "%.1f s", stats.bufferAheadSec))
            StatRow("Source", if (stats.isLive) "${stats.protocol} (LIVE)" else stats.protocol)
            StatRow("Health", stats.signalQuality.label)
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QualityAndDecoderBottomSheet(
    qualityOptions: List<VideoQualityOption>,
    selectedQualityId: String?,
    decoderMode: String,
    signalQuality: SignalQuality,
    bufferAheadSec: Float,
    isNetworkStream: Boolean,
    onSelectQuality: (VideoQualityOption?) -> Unit,
    onSelectDecoderMode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        val maxBodyHeight = (rememberResponsiveContainerHeightDp() * 0.72f).coerceAtLeast(180f).dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxBodyHeight)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
                .testTag("player_quality_decoder_sheet")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Quality & Decoder",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (isNetworkStream) {
                    SignalHealthBadge(
                        signalQuality = signalQuality,
                        bufferAheadSec = bufferAheadSec
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Video Decoder",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("auto" to "Auto", "hw" to "Hardware", "sw" to "Software").forEach { (mode, label) ->
                    FilterChip(
                        selected = decoderMode.equals(mode, ignoreCase = true),
                        onClick = { onSelectDecoderMode(mode) },
                        label = { Text(label, maxLines = 1) },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                            .testTag("player_decoder_chip_$mode")
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Stream Quality",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))

            QualityOptionRow(
                label = "Auto (Adaptive)",
                selected = selectedQualityId == null,
                onClick = {
                    onSelectQuality(null)
                    onDismiss()
                },
                testTag = "player_quality_auto"
            )
            if (qualityOptions.isEmpty()) {
                Text(
                    text = "No selectable quality variants reported for this video.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                qualityOptions.forEachIndexed { idx, opt ->
                    QualityOptionRow(
                        label = opt.label,
                        selected = selectedQualityId == opt.id,
                        onClick = {
                            onSelectQuality(opt)
                            onDismiss()
                        },
                        testTag = "player_quality_option_$idx"
                    )
                }
            }
        }
    }
}

@Composable
private fun QualityOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(ToWatchGlass.RowShape)
            .tvFocusHighlight(shape = ToWatchGlass.RowShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoFiltersBottomSheet(
    currentFilter: VideoFilterSpec,
    onFilterChanged: (VideoFilterSpec) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        val maxBodyHeight = (rememberResponsiveContainerHeightDp() * 0.72f).coerceAtLeast(180f).dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxBodyHeight)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
                .testTag("player_video_filters_sheet")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Video Filters & Color",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(
                    onClick = onReset,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .tvFocusHighlight(shape = CircleShape)
                        .testTag("player_filters_reset_btn")
                ) {
                    Text("Reset")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VideoFilterSpec.PRESETS.forEach { preset ->
                    val isActive = currentFilter.presetName == preset.presetName
                    FilterChip(
                        selected = isActive,
                        onClick = { onFilterChanged(preset) },
                        label = { Text(preset.presetName, maxLines = 1) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                            .testTag("player_filter_preset_${preset.presetName.lowercase(Locale.ROOT)}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            FilterSliderRow(
                label = "Contrast",
                value = currentFilter.contrast,
                valueRange = 0.5f..1.6f,
                displayText = "${(currentFilter.contrast * 100).toInt()}%",
                onValueChange = { onFilterChanged(currentFilter.copy(contrast = it)) },
                testTag = "player_filter_contrast_slider"
            )
            FilterSliderRow(
                label = "Saturation",
                value = currentFilter.saturation,
                valueRange = 0.0f..1.8f,
                displayText = "${(currentFilter.saturation * 100).toInt()}%",
                onValueChange = { onFilterChanged(currentFilter.copy(saturation = it)) },
                testTag = "player_filter_saturation_slider"
            )
            FilterSliderRow(
                label = "Brightness",
                value = currentFilter.brightness,
                valueRange = -0.35f..0.35f,
                displayText = String.format(Locale.US, "%+d", (currentFilter.brightness * 100).toInt()),
                onValueChange = { onFilterChanged(currentFilter.copy(brightness = it)) },
                testTag = "player_filter_brightness_slider"
            )
            FilterSliderRow(
                label = "Warmth",
                value = currentFilter.warmth,
                valueRange = -0.5f..0.5f,
                displayText = String.format(Locale.US, "%+d", (currentFilter.warmth * 100).toInt()),
                onValueChange = { onFilterChanged(currentFilter.copy(warmth = it)) },
                testTag = "player_filter_warmth_slider"
            )
        }
    }
}

@Composable
private fun FilterSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    displayText: String,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                displayText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth().testTag(testTag)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChaptersBottomSheet(
    chapters: List<VideoChapterEntity>,
    currentPositionMs: Long,
    onSeekTo: (Long) -> Unit,
    onAddChapter: (title: String, timestampMs: Long) -> Unit,
    onDeleteChapter: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var newTitle by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        val maxBodyHeight = (rememberResponsiveContainerHeightDp() * 0.72f).coerceAtLeast(180f).dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxBodyHeight)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
                .testTag("player_chapters_sheet")
        ) {
            Text(
                text = "Chapters & Bookmarks",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Bookmark at ${MediaRepository.formatDuration(currentPositionMs)}") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("player_chapter_title_input")
                )
                FilledTonalButton(
                    onClick = {
                        val safeTitle = newTitle.trim().ifEmpty {
                            "Bookmark ${MediaRepository.formatDuration(currentPositionMs)}"
                        }
                        onAddChapter(safeTitle, currentPositionMs)
                        newTitle = ""
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .tvFocusHighlight(shape = CircleShape)
                        .testTag("player_chapter_add_btn")
                ) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            if (chapters.isEmpty()) {
                Text(
                    text = "No chapters or bookmarks yet. Save the current timestamp to jump back quickly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                chapters.forEach { chapter ->
                    Surface(
                        shape = ToWatchGlass.RowShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .tvFocusHighlight(shape = ToWatchGlass.RowShape)
                            .clickable {
                                onSeekTo(chapter.timestampMs)
                                onDismiss()
                            }
                            .testTag("player_chapter_row_${chapter.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = MediaRepository.formatDuration(chapter.timestampMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onDeleteChapter(chapter.id) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .tvFocusHighlight(shape = CircleShape)
                                    .testTag("player_chapter_delete_${chapter.id}")
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Delete chapter",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SecondarySubtitleControlsSection(
    secondarySubtitleName: String?,
    subtitleBold: Boolean,
    subtitleEdgeStyle: String,
    subtitleBottomMarginDp: Int,
    onImportSecondarySubtitle: (Uri) -> Unit,
    onClearSecondarySubtitle: () -> Unit,
    onBoldChanged: (Boolean) -> Unit,
    onEdgeStyleChanged: (String) -> Unit,
    onBottomMarginChanged: (Int) -> Unit
) {
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onImportSecondarySubtitle) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(modifier = Modifier.height(10.dp))
        ToWatchGlass.subtleDivider()
        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Dual Subtitle & Styling",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .tvFocusHighlight(shape = CircleShape)
                    .testTag("subtitle_import_secondary_btn")
            ) {
                Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = secondarySubtitleName ?: "Load Secondary Sub",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (secondarySubtitleName != null) {
                IconButton(
                    onClick = onClearSecondarySubtitle,
                    modifier = Modifier
                        .size(48.dp)
                        .tvFocusHighlight(shape = CircleShape)
                        .testTag("subtitle_clear_secondary_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Clear secondary subtitle")
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Bold Subtitles", style = MaterialTheme.typography.bodyMedium)
            Switch(
                checked = subtitleBold,
                onCheckedChange = onBoldChanged,
                modifier = Modifier.testTag("subtitle_bold_switch")
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text("Edge Style", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("none" to "None", "shadow" to "Shadow", "outline" to "Outline").forEach { (key, label) ->
                FilterChip(
                    selected = subtitleEdgeStyle.equals(key, ignoreCase = true),
                    onClick = { onEdgeStyleChanged(key) },
                    label = { Text(label, maxLines = 1) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                        .testTag("subtitle_edge_$key")
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Bottom Margin", style = MaterialTheme.typography.bodySmall)
            Text(
                "${subtitleBottomMarginDp} dp",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = subtitleBottomMarginDp.toFloat(),
            onValueChange = { onBottomMarginChanged(it.toInt()) },
            valueRange = 8f..120f,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("subtitle_bottom_margin_slider")
        )
    }
}
