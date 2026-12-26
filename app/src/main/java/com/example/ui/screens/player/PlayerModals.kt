package com.example.ui.screens.player

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.player.*
import com.example.ui.components.VideoThumbnail
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.rememberResponsiveContainerHeightDp
import com.example.ui.theme.applePressScale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioTrackBottomSheet(
    audioTracks: List<AudioTrackInfo>,
    onSelectTrack: (AudioTrackInfo) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 28.dp, start = 24.dp, end = 24.dp)
        ) {
            Text(
                text = "Audio Tracks (${audioTracks.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            if (audioTracks.isEmpty()) {
                Text(
                    text = "No alternative audio tracks detected in this video stream.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(
                            max = PlayerGestureMath.clampDialogScrollMaxHeightDp(
                                rememberResponsiveContainerHeightDp()
                            ).dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(audioTracks) { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .clickable {
                                    onSelectTrack(track)
                                    onDismiss()
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = track.isSelected,
                                onClick = null
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = track.label,
                                    fontWeight = if (track.isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(
                                    text = "Language: ${track.language} • Channels: ${track.channelCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitleBottomSheet(
    subtitleTracks: List<SubtitleTrackInfo>,
    isSubtitlesEnabled: Boolean,
    syncDelayMs: Long,
    hasExternalSubtitle: Boolean = false,
    externalSubtitleName: String? = null,
    onToggleSubtitles: (Boolean) -> Unit = {},
    onSelectTrack: (SubtitleTrackInfo?) -> Unit,
    onImportExternalSubtitle: (Uri) -> Unit,
    onAdjustDelay: (Long) -> Unit,
    onDismiss: () -> Unit,
    extraContent: (@Composable () -> Unit)? = null
) {
    val subtitleFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            onImportExternalSubtitle(it)
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        val maxSheetBodyHeight = (rememberResponsiveContainerHeightDp() * 0.72f).coerceAtLeast(180f).dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetBodyHeight)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 28.dp, start = 24.dp, end = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.subtitles),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            // Master Show Subtitles Switch (always re-enables smoothly after disabling)
            Surface(
                shape = ToWatchGlass.RowShape,
                color = if (isSubtitlesEnabled) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSubtitlesEnabled) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleSubtitles(!isSubtitlesEnabled) }
                    .testTag("subtitle_master_toggle_row")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isSubtitlesEnabled) Icons.Default.Subtitles else Icons.Default.SubtitlesOff,
                            contentDescription = null,
                            tint = if (isSubtitlesEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.show_subtitles),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when {
                                    isSubtitlesEnabled && hasExternalSubtitle && !externalSubtitleName.isNullOrBlank() ->
                                        "Active: $externalSubtitleName"
                                    isSubtitlesEnabled && subtitleTracks.any { it.isSelected } ->
                                        "Active: ${subtitleTracks.first { it.isSelected }.label}"
                                    isSubtitlesEnabled -> "Subtitles enabled"
                                    else -> "Off — tap to turn subtitles back on"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = isSubtitlesEnabled,
                        onCheckedChange = { onToggleSubtitles(it) },
                        modifier = Modifier.testTag("subtitle_master_switch")
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Import External Subtitle File button
            OutlinedButton(
                onClick = {
                    subtitleFilePicker.launch(arrayOf("*/*"))
                },
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .padding(vertical = 4.dp)
                    .testTag("subtitle_import_external_btn")
            ) {
                Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.import_external_subtitle))
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Subtitle Delay Synchronization controls (fine ±0.1s + coarse ±0.5s + reset)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        R.string.subtitle_sync_delay,
                        SubtitleSyncHelper.formatDelaySeconds(syncDelayMs)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (syncDelayMs != 0L) {
                    TextButton(
                        onClick = { onAdjustDelay(0L) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("subtitle_delay_reset_btn")
                    ) {
                        Text(stringResource(R.string.reset_action), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .testTag("subtitle_delay_stepper_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(-500L to "-0.5s", -100L to "-0.1s", 100L to "+0.1s", 500L to "+0.5s").forEach { (delta, label) ->
                    FilledTonalButton(
                        onClick = { onAdjustDelay(SubtitleSyncHelper.clampDelayMs(syncDelayMs + delta)) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("subtitle_delay_step_${if (delta > 0) "plus_$delta" else "minus_${-delta}"}")
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp)
                    .testTag("subtitle_delay_chips_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val delayOffsets = listOf(-1000L, -500L, -250L, -100L, 0L, 100L, 250L, 500L, 1000L)
                for (offset in delayOffsets) {
                    val isSelected = syncDelayMs == offset
                    SuggestionChip(
                        onClick = { onAdjustDelay(offset) },
                        label = {
                            Text(
                                text = if (offset == 0L) "0" else if (offset > 0) "+$offset" else "$offset",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            ToWatchGlass.subtleDivider()
            Spacer(modifier = Modifier.height(10.dp))

            // External subtitle item (if loaded for current video)
            if (hasExternalSubtitle && !externalSubtitleName.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            onToggleSubtitles(true)
                            onDismiss()
                        }
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isSubtitlesEnabled,
                        onClick = null
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "External: $externalSubtitleName",
                            fontWeight = if (isSubtitlesEnabled) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Imported subtitle file",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Disable option
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        onToggleSubtitles(false)
                        onDismiss()
                    }
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = !isSubtitlesEnabled,
                    onClick = null
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text("Disable Subtitles", fontWeight = if (!isSubtitlesEnabled) FontWeight.Bold else FontWeight.Normal)
            }

            if (subtitleTracks.isEmpty() && !hasExternalSubtitle) {
                Surface(
                    shape = ToWatchGlass.RowShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Text(
                        text = "No embedded subtitle tracks in this video. Tap Import External Subtitle above to load .srt, .vtt, or .ass files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                // Embedded Subtitle Tracks
                subtitleTracks.forEach { track ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .clip(ToWatchGlass.RowShape)
                            .clickable {
                                onSelectTrack(track)
                                onDismiss()
                            }
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSubtitlesEnabled && track.isSelected,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "${track.label} (${track.language})",
                            fontWeight = if (track.isSelected && isSubtitlesEnabled) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            extraContent?.invoke()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerBottomSheet(
    equalizerController: EqualizerController,
    onVolumeBoostChanged: ((Int) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val state by equalizerController.stateFlow.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val scrollState = rememberScrollState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(bottom = 28.dp, start = 20.dp, end = 20.dp)
        ) {
            // Header with Master Switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Equalizer & Sound",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.isEnabled) "DSP audio effects active" else "Effects bypassed",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val reducedMotion = LocalReducedMotion.current
                    AnimatedContent(
                        targetState = state.isEnabled,
                        transitionSpec = {
                            if (reducedMotion) {
                                MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                            } else {
                                fadeIn(tween(150)) togetherWith fadeOut(tween(110))
                            }
                        },
                        label = "eq_enabled_label"
                    ) { enabled ->
                        Text(
                            text = if (enabled) "ON" else "OFF",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = state.isEnabled,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            equalizerController.setEnabled(it)
                        }
                    )
                }
            }

            ToWatchGlass.subtleDivider()
            Spacer(modifier = Modifier.height(8.dp))

            // Volume Boost & Loudness Enhancer (100% to 200%)
            Card(
                colors = ToWatchGlass.cardColors(),
                border = ToWatchGlass.optionalCardBorder(),
                shape = ToWatchGlass.RowShape,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Volume Boost (Loudness Enhancer)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${state.volumeBoostPercent}% (${if (state.volumeBoostPercent > 100) "+${PlayerGestureMath.computeVolumeBoostGainMilliBel(state.volumeBoostPercent) / 100} dB" else "Normal"})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    var lastBoostBucket by remember {
                        mutableIntStateOf(PlayerGestureMath.computeSliderDetentBucket(state.volumeBoostPercent.toFloat(), 100f, 200f, 10))
                    }
                    Slider(
                        value = state.volumeBoostPercent.toFloat(),
                        onValueChange = {
                            val bucket = PlayerGestureMath.computeSliderDetentBucket(it, 100f, 200f, 10)
                            if (bucket != lastBoostBucket) {
                                lastBoostBucket = bucket
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            equalizerController.setVolumeBoost(it.toInt())
                        },
                        onValueChangeFinished = {
                            onVolumeBoostChanged?.invoke(state.volumeBoostPercent)
                        },
                        valueRange = 100f..200f,
                        enabled = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(100, 125, 150, 175, 200).forEach { pct ->
                            val selected = state.volumeBoostPercent == pct
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    equalizerController.setVolumeBoost(pct)
                                    onVolumeBoostChanged?.invoke(pct)
                                },
                                label = {
                                    Text(
                                        text = "$pct%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                modifier = Modifier.testTag("eq_boost_chip_$pct")
                            )
                        }
                    }
                }
            }

            // Night Mode (Dialogue Clarity & Soft Bass)
            Surface(
                shape = ToWatchGlass.RowShape,
                color = if (state.nightModeEnabled) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                border = ToWatchGlass.optionalCardBorder(selected = state.nightModeEnabled),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        equalizerController.setNightMode(!state.nightModeEnabled)
                    }
                    .testTag("eq_night_mode_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NightlightRound,
                            contentDescription = null,
                            tint = if (state.nightModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Night Mode (Dialogue Clarity)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Boosts whispers & speech while softening loud bass",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = state.nightModeEnabled,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            equalizerController.setNightMode(it)
                        },
                        modifier = Modifier.testTag("eq_night_mode_switch")
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Presets Selector
            Text("Equalizer Presets", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(6.dp))
            val presetScroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(presetScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.presets.forEachIndexed { idx, name ->
                    val isSelected = state.currentPreset.toInt() == idx
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            if (state.isEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                equalizerController.applyPreset(idx.toShort())
                            }
                        },
                        label = { Text(name, style = MaterialTheme.typography.labelMedium, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                        enabled = state.isEnabled
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Graphic Multi-Band Equalizer Sliders
            Text("Graphic Equalizer Bands", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))

            Card(
                colors = ToWatchGlass.cardColors(),
                border = ToWatchGlass.optionalCardBorder(),
                shape = ToWatchGlass.RowShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    state.bands.forEach { band ->
                        val freqLabel = when {
                            band.centerFreqHz >= 1000 -> "${band.centerFreqHz / 1000} kHz"
                            else -> "${band.centerFreqHz} Hz"
                        }
                        val gainDb = band.currentLevelMilliBel / 100
                        val gainLabel = if (gainDb > 0) "+$gainDb dB" else "$gainDb dB"

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = freqLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.width(64.dp)
                            )
                            var lastBandDb by remember(band.index) {
                                mutableIntStateOf(band.currentLevelMilliBel / 100)
                            }
                            Slider(
                                value = band.currentLevelMilliBel.toFloat(),
                                onValueChange = {
                                    val dbStep = (it.toInt() / 100)
                                    if (dbStep != lastBandDb) {
                                        lastBandDb = dbStep
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    equalizerController.setBandLevel(band.index, it.toInt().toShort())
                                },
                                valueRange = band.minLevelMilliBel.toFloat()..band.maxLevelMilliBel.toFloat(),
                                enabled = state.isEnabled,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = gainLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (gainDb != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(52.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Bass Boost & Virtualizer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Bass Boost
                Card(
                    modifier = Modifier.weight(1f),
                    shape = ToWatchGlass.RowShape,
                    colors = ToWatchGlass.cardColors(),
                    border = ToWatchGlass.optionalCardBorder()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Bass Boost", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text("${(state.bassBoostStrength / 10).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        var lastBassBucket by remember {
                            mutableIntStateOf(PlayerGestureMath.computeSliderDetentBucket(state.bassBoostStrength.toFloat(), 0f, 1000f, 10))
                        }
                        Slider(
                            value = state.bassBoostStrength.toFloat(),
                            onValueChange = {
                                val bucket = PlayerGestureMath.computeSliderDetentBucket(it, 0f, 1000f, 10)
                                if (bucket != lastBassBucket) {
                                    lastBassBucket = bucket
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                equalizerController.setBassBoost(it.toInt().toShort())
                            },
                            valueRange = 0f..1000f,
                            enabled = state.isEnabled
                        )
                    }
                }

                // 3D Virtualizer
                Card(
                    modifier = Modifier.weight(1f),
                    shape = ToWatchGlass.RowShape,
                    colors = ToWatchGlass.cardColors(),
                    border = ToWatchGlass.optionalCardBorder()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("3D Surround", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text("${(state.virtualizerStrength / 10).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        var lastVirtBucket by remember {
                            mutableIntStateOf(PlayerGestureMath.computeSliderDetentBucket(state.virtualizerStrength.toFloat(), 0f, 1000f, 10))
                        }
                        Slider(
                            value = state.virtualizerStrength.toFloat(),
                            onValueChange = {
                                val bucket = PlayerGestureMath.computeSliderDetentBucket(it, 0f, 1000f, 10)
                                if (bucket != lastVirtBucket) {
                                    lastVirtBucket = bucket
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                equalizerController.setVirtualizer(it.toInt().toShort())
                            },
                            valueRange = 0f..1000f,
                            enabled = state.isEnabled
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Reset Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        equalizerController.resetToFlat()
                    },
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset to Flat", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun SleepTimerDialog(
    currentRemainingMinutes: Int,
    currentRemainingSeconds: Int = 0,
    isEndOfVideoActive: Boolean = false,
    onSetTimer: (Int) -> Unit,
    onSetEndOfVideo: () -> Unit = {},
    onExtendTimer: (Int) -> Unit = {},
    onDismiss: () -> Unit
) {
    val options = listOf(
        Pair(0, "Off"),
        Pair(5, "5 minutes"),
        Pair(10, "10 minutes"),
        Pair(15, "15 minutes"),
        Pair(30, "30 minutes"),
        Pair(45, "45 minutes"),
        Pair(60, "60 minutes"),
        Pair(90, "90 minutes")
    )

    val effectiveSec = if (currentRemainingSeconds > 0) currentRemainingSeconds else currentRemainingMinutes * 60

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Playback Sleep Timer") },
        text = {
            val maxDialogH = PlayerGestureMath.clampDialogScrollMaxHeightDp(
                rememberResponsiveContainerHeightDp()
            ).dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogH)
                    .verticalScroll(rememberScrollState())
            ) {
                if (effectiveSec > 0 || isEndOfVideoActive) {
                    Surface(
                        shape = ToWatchGlass.RowShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .testTag("sleep_timer_active_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isEndOfVideoActive) {
                                    "Stops at end of video"
                                } else {
                                    "Remaining: ${ToWatchPlayerManager.formatSleepTimerCountdown(effectiveSec)}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                            if (!isEndOfVideoActive) {
                                TextButton(
                                    onClick = { onExtendTimer(5) },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("sleep_timer_extend_5m_btn")
                                ) {
                                    Text("+5 min", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // End of current video option
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            onSetEndOfVideo()
                            onDismiss()
                        }
                        .padding(horizontal = 4.dp, vertical = 10.dp)
                        .testTag("sleep_timer_end_of_video_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isEndOfVideoActive,
                        onClick = null
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("End of this video", fontWeight = if (isEndOfVideoActive) FontWeight.Bold else FontWeight.Normal)
                }

                options.forEach { (mins, label) ->
                    val isSelected = !isEndOfVideoActive &&
                        ((mins == 0 && currentRemainingMinutes == 0 && effectiveSec == 0) ||
                            (mins > 0 && mins == currentRemainingMinutes))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .clip(ToWatchGlass.RowShape)
                            .clickable {
                                onSetTimer(mins)
                                onDismiss()
                            }
                            .padding(horizontal = 4.dp, vertical = 10.dp)
                            .testTag("sleep_timer_option_$mins"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(label, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            ) { Text("Close") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingQueueBottomSheet(
    queueItems: List<VideoEntity>,
    currentIndex: Int,
    onSelectIndex: (Int) -> Unit,
    onRemoveIndex: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("player_queue_sheet")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Now Playing Queue",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${queueItems.size} video${if (queueItems.size == 1) "" else "s"} in queue",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (queueItems.isEmpty()) {
                Text(
                    text = "No videos in the active playback queue.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                val maxQueueHeight = minOf(
                    380f,
                    rememberResponsiveContainerHeightDp() * 0.56f
                ).coerceAtLeast(160f).dp
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxQueueHeight),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(
                        items = queueItems,
                        key = { idx, video -> "${video.id}_$idx" }
                    ) { index, video ->
                        val isPlaying = index == currentIndex
                        val shape = ToWatchGlass.expressiveGroupShape(index, queueItems.size)
                        val rowInteraction = remember(video.id, index) { MutableInteractionSource() }
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectIndex(index)
                                onDismiss()
                            },
                            interactionSource = rowInteraction,
                            shape = shape,
                            color = if (isPlaying) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            border = ToWatchGlass.optionalCardBorder(selected = isPlaying),
                            modifier = Modifier
                                .fillMaxWidth()
                                .applePressScale(rowInteraction, pressedScale = 0.985f)
                                .testTag("queue_item_$index")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 74.dp)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VideoThumbnail(
                                    video = video,
                                    showDuration = false,
                                    showBadges = false,
                                    showProgressBar = false,
                                    cornerShape = ToWatchGlass.ThumbShape,
                                    modifier = Modifier.size(
                                        width = ToWatchGlass.FolderThumbnailWidth,
                                        height = ToWatchGlass.FolderThumbnailHeight
                                    )
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = video.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (isPlaying) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (isPlaying) {
                                            Surface(
                                                shape = ToWatchGlass.PillShape,
                                                color = MaterialTheme.colorScheme.primary
                                            ) {
                                                Text(
                                                    text = "Playing",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = MediaRepository.formatDuration(video.duration),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (queueItems.size > 1) {
                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onRemoveIndex(index)
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("queue_remove_btn_$index")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove from queue",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

