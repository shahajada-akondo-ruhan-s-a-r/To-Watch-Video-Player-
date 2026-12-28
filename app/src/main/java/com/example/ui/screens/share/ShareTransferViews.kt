package com.example.ui.screens.share

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.share.ShareErrorKind
import com.example.share.ShareNetworkHelper
import com.example.share.ShareQueueFileStatus
import com.example.share.ShareQueueItem
import com.example.share.ShareTransferProgress
import com.example.share.TransferSessionState
import com.example.share.formatShareEtaLabel
import com.example.ui.components.VideoThumbnail
import com.example.ui.theme.AdaptiveMetrics
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import java.util.Locale

@Composable
fun ConnectingView(
    peerName: String,
    ip: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        OutlinedCard(
            shape = ToWatchGlass.CardShape,
            colors = ToWatchGlass.outlinedCardColors(emphasized = true),
            border = ToWatchGlass.cardBorder(),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(52.dp))
                Text(
                    text = "Connecting to $peerName...",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Establishing local transfer channel at $ip",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                OutlinedButton(
                    onClick = onCancel,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun ReconnectingView(
    state: TransferSessionState.Reconnecting,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val preservedText = remember(state.bytesPreserved) {
        MediaRepository.formatBytes(state.bytesPreserved)
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag("share_reconnecting_view"),
        contentAlignment = Alignment.Center
    ) {
        OutlinedCard(
            shape = ToWatchGlass.CardShape,
            colors = ToWatchGlass.outlinedCardColors(emphasized = true),
            border = ToWatchGlass.cardBorder(),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(50.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = if (state.maxAttempts > 0) {
                            "ATTEMPT ${state.attempt.coerceAtLeast(1)} OF ${state.maxAttempts}"
                        } else {
                            "WAITING FOR PEER"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                Text(
                    text = "Reconnecting to ${state.peerName}...",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = state.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (state.bytesPreserved > 0L) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = "Progress saved: $preservedText (resuming automatically)",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
                OutlinedButton(
                    onClick = onCancel,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .testTag("share_reconnecting_cancel_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cancel Transfer", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun TransferringView(
    progress: ShareTransferProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val etaLabel = remember(progress.etaSeconds) {
        formatShareEtaLabel(progress.etaSeconds)
    }
    val filePct = remember(progress.currentFileBytesTransferred, progress.currentFileTotalBytes) {
        if (progress.currentFileTotalBytes > 0L) {
            (progress.currentFileBytesTransferred.toFloat() / progress.currentFileTotalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    }
    val animatedOverallProgress by animateFloatAsState(
        targetValue = progress.progress.coerceIn(0f, 1f),
        animationSpec = MotionSpecs.motionSpring(reducedMotion, dampingRatio = 0.92f, stiffness = 360f),
        label = "share_overall_progress"
    )

    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = if (progress.isSender) "Sending Videos" else "Receiving Videos",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "FILE ${progress.fileIndex} OF ${progress.totalFiles}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                    if (progress.resumedBytes > 0L) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.testTag("transfer_resumed_pill")
                        ) {
                            Text(
                                text = "Resumed (+${MediaRepository.formatBytes(progress.resumedBytes)})",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Speed + ETA Telemetry Strip
                OutlinedCard(
                    shape = ToWatchGlass.CardShape,
                    colors = ToWatchGlass.outlinedCardColors(emphasized = true),
                    border = ToWatchGlass.cardBorder(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transfer_telemetry_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TelemetryMetricBlock(
                            icon = Icons.Default.Speed,
                            label = "Speed",
                            value = "${String.format(Locale.US, "%.1f", progress.speedMBps)} MB/s",
                            highlight = true,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryMetricBlock(
                            icon = Icons.Default.Schedule,
                            label = "Remaining",
                            value = etaLabel,
                            highlight = false,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("transfer_eta_metric")
                        )
                    }
                }

                // Active File + Overall Progress Card
                OutlinedCard(
                    shape = ToWatchGlass.CardShape,
                    colors = ToWatchGlass.outlinedCardColors(),
                    border = ToWatchGlass.cardBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = progress.currentFileName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${(progress.progress * 100).toInt()}%",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        LinearProgressIndicator(
                            progress = { animatedOverallProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${MediaRepository.formatBytes(progress.bytesTransferred)} / ${MediaRepository.formatBytes(progress.totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (progress.totalFiles > 1) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "File ${(filePct * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                // Live Queue Card
                if (progress.queueItems.isNotEmpty()) {
                    OutlinedCard(
                        shape = ToWatchGlass.CardShape,
                        colors = ToWatchGlass.outlinedCardColors(),
                        border = ToWatchGlass.cardBorder(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("transfer_queue_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Transfer Queue",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                val doneCount = progress.queueItems.count { it.status == ShareQueueFileStatus.COMPLETED }
                                Text(
                                    text = "$doneCount / ${progress.queueItems.size} done",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            progress.queueItems.forEach { item ->
                                TransferQueueRow(item = item)
                            }
                        }
                    }
                }
            }
        }

        Surface(
            shape = ToWatchGlass.SheetShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = ToWatchGlass.optionalCardBorder(),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .testTag("transfer_cancel_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cancel Transfer", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun TelemetryMetricBlock(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (highlight) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = ToWatchGlass.optionalCardBorder(),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TransferQueueRow(item: ShareQueueItem) {
    val reducedMotion = LocalReducedMotion.current
    val animatedFileProgress by animateFloatAsState(
        targetValue = item.fileProgress.coerceIn(0f, 1f),
        animationSpec = MotionSpecs.motionSpring(reducedMotion, dampingRatio = 0.92f, stiffness = 380f),
        label = "queue_item_progress_${item.id}"
    )
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (item.status == ShareQueueFileStatus.ACTIVE) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transfer_queue_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnimatedContent(
                targetState = item.status,
                transitionSpec = {
                    if (reducedMotion) {
                        MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                    } else {
                        (fadeIn(tween(180)) + scaleIn(
                            initialScale = 0.78f,
                            animationSpec = MotionSpecs.CupertinoDetentSpring
                        )) togetherWith fadeOut(tween(120))
                    }
                },
                label = "queue_item_status_${item.id}"
            ) { status ->
                when (status) {
                    ShareQueueFileStatus.COMPLETED -> Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Completed",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    ShareQueueFileStatus.ACTIVE -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    ShareQueueFileStatus.SKIPPED -> Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = "Skipped",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    ShareQueueFileStatus.PENDING -> Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = "Pending",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (item.status == ShareQueueFileStatus.ACTIVE) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.status == ShareQueueFileStatus.ACTIVE) {
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { animatedFileProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }

            val badgeText = when (item.status) {
                ShareQueueFileStatus.COMPLETED -> "Done"
                ShareQueueFileStatus.ACTIVE -> "${(item.fileProgress * 100).toInt()}%"
                ShareQueueFileStatus.SKIPPED -> "Skipped"
                ShareQueueFileStatus.PENDING -> MediaRepository.formatBytes(item.fileSize)
            }
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                color = when (item.status) {
                    ShareQueueFileStatus.COMPLETED, ShareQueueFileStatus.ACTIVE -> MaterialTheme.colorScheme.primary
                    ShareQueueFileStatus.SKIPPED -> MaterialTheme.colorScheme.error
                    ShareQueueFileStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun TransferCompletedView(
    state: TransferSessionState.Completed,
    metrics: AdaptiveMetrics,
    onPlayVideo: (VideoEntity) -> Unit,
    onShareMore: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val badgePopScale = remember(reducedMotion) {
        Animatable(if (reducedMotion) 1f else 0.55f)
    }
    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            badgePopScale.animateTo(1f, animationSpec = MotionSpecs.CupertinoDetentSpring)
        } else {
            badgePopScale.snapTo(1f)
        }
    }
    val avgSpeedMBps = remember(state.totalBytes, state.durationSeconds) {
        val secs = state.durationSeconds.coerceAtLeast(1L).toFloat()
        (state.totalBytes.toFloat() / (1024f * 1024f)) / secs
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = metrics.horizontalPadding, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .size(72.dp)
                    .graphicsLayer {
                        val s = badgePopScale.value
                        scaleX = s
                        scaleY = s
                    }
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(16.dp)
                )
            }

            Text(
                text = "Transfer Complete!",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            // 3-Column Summary Metrics Strip
            OutlinedCard(
                shape = ToWatchGlass.CardShape,
                colors = ToWatchGlass.outlinedCardColors(emphasized = true),
                border = ToWatchGlass.cardBorder(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompletedStatItem(
                        label = "Videos",
                        value = state.transferredVideos.size.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    CompletedStatItem(
                        label = "Total Size",
                        value = MediaRepository.formatBytes(state.totalBytes),
                        modifier = Modifier.weight(1f)
                    )
                    CompletedStatItem(
                        label = "${state.durationSeconds}s Avg",
                        value = "${String.format(Locale.US, "%.1f", avgSpeedMBps)} MB/s",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            ToWatchGlass.subtleDivider()

            Text(
                text = if (state.isSender) "Sent Videos" else "Received Videos",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Start)
            )

            state.transferredVideos.forEach { video ->
                OutlinedCard(
                    shape = ToWatchGlass.CardShape,
                    colors = ToWatchGlass.outlinedCardColors(),
                    border = ToWatchGlass.cardBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(104.dp)
                                .height(58.dp)
                        ) {
                            VideoThumbnail(
                                video = video,
                                showDuration = true,
                                showBadges = false,
                                showProgressBar = false,
                                cornerShape = ToWatchGlass.ThumbShape,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = video.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${video.format} • ${MediaRepository.formatBytes(video.fileSize)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val playInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPlayVideo(video)
                            },
                            interactionSource = playInteraction,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .applePressScale(playInteraction, pressedScale = 0.94f)
                                .testTag("share_completed_play_${video.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Play", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        Surface(
            shape = ToWatchGlass.SheetShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = ToWatchGlass.optionalCardBorder(),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            val moreInteraction = remember { MutableInteractionSource() }
            val doneInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = metrics.horizontalPadding, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onShareMore()
                    },
                    interactionSource = moreInteraction,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 220.dp)
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .applePressScale(moreInteraction, pressedScale = 0.96f)
                        .testTag("share_completed_more_btn")
                ) {
                    Text("Share More", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDone()
                    },
                    interactionSource = doneInteraction,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 220.dp)
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .applePressScale(doneInteraction, pressedScale = 0.96f)
                        .testTag("share_completed_done_btn")
                ) {
                    Text("Done", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun CompletedStatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun TransferErrorView(
    errorMessage: String,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        OutlinedCard(
            shape = ToWatchGlass.CardShape,
            colors = ToWatchGlass.outlinedCardColors(emphasized = true),
            border = ToWatchGlass.cardBorder(error = true),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                }

                val errorKind = remember(errorMessage) {
                    ShareNetworkHelper.classifyShareError(errorMessage)
                }
                val friendlyTitle = when (errorKind) {
                    ShareErrorKind.NETWORK_UNREACHABLE -> stringResource(R.string.share_err_unreachable_title)
                    ShareErrorKind.TIMEOUT -> stringResource(R.string.share_err_timeout_title)
                    ShareErrorKind.CONNECTION_REFUSED -> stringResource(R.string.share_err_refused_title)
                    ShareErrorKind.NO_LOCAL_NETWORK -> stringResource(R.string.share_err_no_wifi_title)
                    ShareErrorKind.P2P_FAILED -> stringResource(R.string.share_err_p2p_title)
                    ShareErrorKind.SESSION_EXPIRED -> stringResource(R.string.share_err_expired_title)
                    ShareErrorKind.PORT_BUSY -> stringResource(R.string.share_err_port_busy_title)
                    ShareErrorKind.GENERIC -> "Transfer Interrupted"
                }
                val friendlyDesc = when (errorKind) {
                    ShareErrorKind.NETWORK_UNREACHABLE -> stringResource(R.string.share_err_unreachable_desc)
                    ShareErrorKind.TIMEOUT -> stringResource(R.string.share_err_timeout_desc)
                    ShareErrorKind.CONNECTION_REFUSED -> stringResource(R.string.share_err_refused_desc)
                    ShareErrorKind.NO_LOCAL_NETWORK -> stringResource(R.string.share_err_no_wifi_desc)
                    ShareErrorKind.P2P_FAILED -> stringResource(R.string.share_err_p2p_desc)
                    ShareErrorKind.SESSION_EXPIRED -> stringResource(R.string.share_err_expired_desc)
                    ShareErrorKind.PORT_BUSY -> stringResource(R.string.share_err_port_busy_desc)
                    ShareErrorKind.GENERIC -> errorMessage
                }
                val showTips = errorKind in setOf(
                    ShareErrorKind.NETWORK_UNREACHABLE,
                    ShareErrorKind.TIMEOUT,
                    ShareErrorKind.CONNECTION_REFUSED,
                    ShareErrorKind.NO_LOCAL_NETWORK,
                    ShareErrorKind.P2P_FAILED
                )

                Text(
                    text = friendlyTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = friendlyDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (showTips) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "• ${stringResource(R.string.share_err_tip_same_wifi)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "• ${stringResource(R.string.share_err_tip_disable_data_vpn)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "• ${stringResource(R.string.share_err_tip_fresh_qr)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .testTag("share_error_close_btn")
                    ) {
                        Text("Close", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = onRetry,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .testTag("share_error_retry_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
fun ManualIpConnectDialog(
    defaultPort: Int,
    onDismiss: () -> Unit,
    onConnect: (String, Int) -> Unit
) {
    var ipInput by remember { mutableStateOf("192.168.") }
    var portInput by remember { mutableStateOf(defaultPort.toString()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val parsedPort = portInput.trim().toIntOrNull()
    val isIpValid = ipInput.trim().count { it == '.' } == 3 &&
        ipInput.trim().split('.').all { seg -> seg.toIntOrNull()?.let { it in 0..255 } == true }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = "Manual IP Connection",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Enter the IP address and port shown on the sender's screen:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = ipInput,
                    onValueChange = {
                        ipInput = it
                        validationError = null
                    },
                    label = { Text("Sender IP Address") },
                    placeholder = { Text("192.168.43.1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = ToWatchGlass.InputShape,
                    colors = ToWatchGlass.textFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_ip_input")
                )
                OutlinedTextField(
                    value = portInput,
                    onValueChange = { filtered ->
                        portInput = filtered.filter { it.isDigit() }.take(5)
                        validationError = null
                    },
                    label = { Text("Port") },
                    placeholder = { Text(defaultPort.toString()) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = ToWatchGlass.InputShape,
                    colors = ToWatchGlass.textFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_port_input")
                )
                validationError?.takeIf { it.isNotBlank() }?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedIp = ipInput.trim()
                    val validPort = parsedPort
                    when {
                        !isIpValid -> validationError = "Enter a valid IPv4 address (e.g. 192.168.1.42)"
                        validPort == null || validPort !in 1024..65535 -> validationError = "Enter a port between 1024 and 65535"
                        else -> onConnect(trimmedIp, validPort)
                    }
                },
                shape = CircleShape,
                modifier = Modifier
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .testTag("manual_ip_connect_btn")
            ) {
                Text("Connect", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun HotspotGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = Icons.Default.WifiTethering,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("How To Watch Share Works") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "1. Wi-Fi Direct Routerless Radar",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Allow Nearby Wi-Fi Devices so phones discover each other directly on the live radar even without a router or hotspot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "2. Same Wi-Fi or Portable Hotspot",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "When both phones share a router or hotspot, mDNS and UDP discover devices instantly for 30–60 MB/s transfers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "3. Tap Radar, Scan QR, or Manual IP",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Tap any discovered phone on the radar to request a transfer, scan the sender's QR code for instant pairing, or connect by Manual IP.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            ) {
                Text("Got It")
            }
        }
    )
}
