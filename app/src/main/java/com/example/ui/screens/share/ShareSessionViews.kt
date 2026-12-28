package com.example.ui.screens.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.share.QrCodeUtils
import com.example.share.ShareDevicePeer
import com.example.share.ShareDiscoveryStatus
import com.example.share.ShareNetworkStatus
import com.example.share.TransferSessionState
import com.example.ui.components.VideoDisplayConfig
import com.example.ui.components.VideoListRow
import com.example.ui.components.VideoThumbnail
import com.example.ui.theme.AdaptiveMetrics
import com.example.ui.theme.AppWidthClass
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDeviceProfile
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ScrollToTopPill
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import com.example.ui.theme.rememberRevealedKeyRegistry
import com.example.ui.theme.scrollRevealItem
import com.example.ui.theme.tvFocusHighlight
import kotlinx.coroutines.launch

internal fun formatVideoCountLabel(count: Int): String =
    if (count == 1) "1 video" else "$count videos"

internal fun formatSelectedVideosLabel(count: Int): String = when (count) {
    0 -> "Select videos to share"
    1 -> "1 Video Selected"
    else -> "$count Videos Selected"
}

private enum class SenderPreviewTab {
    QR_CODE,
    LIVE_RADAR,
    QUEUE
}

@Composable
fun SendVideoPickerView(
    videos: List<VideoEntity>,
    selectedIds: Set<String>,
    searchQuery: String,
    metrics: AdaptiveMetrics,
    onSearchQueryChange: (String) -> Unit,
    onToggleSelection: (String) -> Unit,
    onSelectAll: (Collection<String>) -> Unit,
    onClearSelection: (Collection<String>) -> Unit,
    onStartSending: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val revealedKeys = rememberRevealedKeyRegistry()
    val showScrollToTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex >= 4 }
    }
    var selectedFolder by remember { mutableStateOf("All") }

    val folders = remember(videos) {
        val counts = videos
            .map { it.folderName.trim() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
        listOf("All") + counts
    }

    val filtered = remember(videos, searchQuery, selectedFolder) {
        videos.filter { video ->
            val folderMatch = selectedFolder == "All" || video.folderName == selectedFolder
            val queryMatch = if (searchQuery.isBlank()) {
                true
            } else {
                val q = searchQuery.trim().lowercase()
                video.title.lowercase().contains(q) ||
                    video.filename.lowercase().contains(q) ||
                    video.folderName.lowercase().contains(q)
            }
            folderMatch && queryMatch
        }
    }

    val selectedVideos = remember(videos, selectedIds) {
        videos.filter { selectedIds.contains(it.id) }
    }
    val totalSize = remember(selectedVideos) {
        selectedVideos.sumOf { it.fileSize }
    }

    val pickerDisplayConfig = remember {
        VideoDisplayConfig(
            showThumbnails = true,
            showDuration = true,
            showProgressBar = false,
            showSize = true,
            showResolution = true,
            showFormat = true,
            showFolder = true
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Search & Select All Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = metrics.horizontalPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Search videos or folders...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("share_picker_search_clear_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear Search"
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("share_picker_search_input"),
                shape = ToWatchGlass.InputShape,
                colors = ToWatchGlass.textFieldColors()
            )
            Spacer(modifier = Modifier.width(8.dp))
            val allSelected = filtered.isNotEmpty() && filtered.all { selectedIds.contains(it.id) }
            val selectAllInteraction = remember { MutableInteractionSource() }
            FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (allSelected) {
                        onClearSelection(filtered.map { it.id })
                    } else {
                        onSelectAll(filtered.map { it.id })
                    }
                },
                interactionSource = selectAllInteraction,
                shape = CircleShape,
                modifier = Modifier
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .applePressScale(selectAllInteraction, pressedScale = 0.94f)
                    .testTag("share_picker_select_all_btn")
            ) {
                Text(if (allSelected) "Deselect" else "All", maxLines = 1, softWrap = false)
            }
        }

        // Folder Filter Chips Row
        if (folders.size > 1) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("share_picker_folder_row"),
                contentPadding = PaddingValues(horizontal = metrics.horizontalPadding, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(folders, key = { it }) { folder ->
                    val selected = selectedFolder == folder
                    FilterChip(
                        selected = selected,
                        onClick = { selectedFolder = folder },
                        label = {
                            Text(
                                text = folder,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = ToWatchGlass.filterChipColors(),
                        border = ToWatchGlass.filterChipBorder(selected),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (searchQuery.isBlank()) "No videos available to share" else "No matching videos found",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val cols = metrics.listColumns
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(cols),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = if (cols > 1) metrics.horizontalPadding else 0.dp,
                        end = if (cols > 1) metrics.horizontalPadding else 0.dp,
                        top = 4.dp,
                        bottom = 8.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(ToWatchGlass.SectionSpacing),
                    verticalArrangement = Arrangement.spacedBy(if (cols > 1) ToWatchGlass.SectionSpacing else 0.dp)
                ) {
                    itemsIndexed(
                        items = filtered,
                        key = { _, it -> it.id },
                        contentType = { _, _ -> "share_picker_video" }
                    ) { index, video ->
                        val isSelected = selectedIds.contains(video.id)
                        VideoListRow(
                            video = video,
                            isSelected = isSelected,
                            isSelectionMode = true,
                            onSelectToggle = { onToggleSelection(video.id) },
                            onClick = { onToggleSelection(video.id) },
                            onMoreClick = {},
                            showContainer = true,
                            displayConfig = pickerDisplayConfig,
                            horizontalMargin = if (cols > 1) 0.dp else metrics.horizontalPadding,
                            verticalMargin = if (cols > 1) 0.dp else 3.dp,
                            modifier = Modifier.scrollRevealItem(
                                key = "sp_${video.id}",
                                index = index,
                                registry = revealedKeys
                            )
                        )
                    }
                }
                ScrollToTopPill(
                    visible = showScrollToTop,
                    onClick = { coroutineScope.launch { gridState.animateScrollToItem(0) } },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = metrics.horizontalPadding, bottom = 12.dp)
                )
            }
        }

        // Two-tier Bottom Material 3 Selection Bar
        Surface(
            shape = ToWatchGlass.SheetShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = ToWatchGlass.optionalCardBorder(),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = metrics.horizontalPadding, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatSelectedVideosLabel(selectedIds.size),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = MediaRepository.formatBytes(totalSize),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val cancelInteraction = remember { MutableInteractionSource() }
                    val sendInteraction = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCancel()
                        },
                        interactionSource = cancelInteraction,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(0.40f)
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .applePressScale(cancelInteraction, pressedScale = 0.96f)
                    ) {
                        Text(
                            text = "Cancel",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStartSending()
                        },
                        interactionSource = sendInteraction,
                        enabled = selectedIds.isNotEmpty(),
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(0.60f)
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .applePressScale(sendInteraction, pressedScale = 0.96f)
                            .testTag("share_start_sending_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Start Sending",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HostingSenderView(
    state: TransferSessionState.Hosting,
    discoveredReceivers: List<ShareDevicePeer>,
    discoveryStatus: ShareDiscoveryStatus,
    deviceName: String,
    metrics: AdaptiveMetrics,
    onRequestNearbyPermission: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val qrBitmap = remember(state.qrPayload) {
        if (state.qrPayload.isNotBlank()) QrCodeUtils.generateQrBitmap(state.qrPayload, 480) else null
    }
    val totalQueuedBytes = remember(state.files) {
        state.files.sumOf { it.fileSize }
    }
    var selectedTab by remember { mutableStateOf(SenderPreviewTab.QR_CODE) }

    val useTwoPane = metrics.widthClass == AppWidthClass.EXPANDED ||
        metrics.widthClass == AppWidthClass.TV_10FT ||
        (metrics.isLandscape && metrics.widthClass != AppWidthClass.COMPACT)
    val qrSize = if (metrics.isShortHeight) 160.dp else 196.dp
    val senderRadarSize = if (metrics.isShortHeight) 168.dp else 204.dp

    if (useTwoPane) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = metrics.horizontalPadding, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.qrPayload.isNotBlank()) {
                    QrBroadcastCard(qrBitmap = qrBitmap, qrSize = qrSize)
                    HostConnectionPill(ip = state.ip, port = state.port)
                } else {
                    NoLocalNetworkQrCard()
                }
                QueuedFilesListCard(files = state.files, previewLimit = 4)
            }

            Column(
                modifier = Modifier
                    .weight(1.05f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HostStatusCard(
                    receiverCount = discoveredReceivers.size,
                    fileCount = state.files.size,
                    totalBytes = totalQueuedBytes
                )
                DiscoveryChannelsBar(
                    discoveryStatus = discoveryStatus,
                    onRequestNearbyPermission = onRequestNearbyPermission
                )
                if (!discoveryStatus.hasNearbyPermission) {
                    NearbyWifiPermissionCard(onGrantClick = onRequestNearbyPermission)
                }
                SenderLiveRadarCard(
                    discoveredReceivers = discoveredReceivers,
                    radarSize = senderRadarSize,
                    deviceName = deviceName
                )
                RealDiscoveredPeersListSection(
                    discoveredPeers = discoveredReceivers,
                    isSenderMode = true
                )
                StopHostingButton(onCancel = onCancel)
            }
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = metrics.horizontalPadding, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HostStatusCard(
                    receiverCount = discoveredReceivers.size,
                    fileCount = state.files.size,
                    totalBytes = totalQueuedBytes
                )
                SenderSegmentedToggle(
                    selectedTab = selectedTab,
                    receiverCount = discoveredReceivers.size,
                    queueCount = state.files.size,
                    onSelectTab = { selectedTab = it }
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = metrics.horizontalPadding)
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        if (reducedMotion) {
                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                        } else {
                            fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
                        }
                    },
                    label = "SenderPreviewSwitcher",
                    modifier = Modifier.fillMaxSize()
                ) { tab ->
                    when (tab) {
                        SenderPreviewTab.QR_CODE -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (state.qrPayload.isNotBlank()) {
                                    QrBroadcastCard(qrBitmap = qrBitmap, qrSize = qrSize)
                                    HostConnectionPill(ip = state.ip, port = state.port)
                                } else {
                                    NoLocalNetworkQrCard()
                                }
                            }
                        }

                        SenderPreviewTab.LIVE_RADAR -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DiscoveryChannelsBar(
                                    discoveryStatus = discoveryStatus,
                                    onRequestNearbyPermission = onRequestNearbyPermission
                                )
                                if (!discoveryStatus.hasNearbyPermission) {
                                    NearbyWifiPermissionCard(onGrantClick = onRequestNearbyPermission)
                                }
                                SenderLiveRadarCard(
                                    discoveredReceivers = discoveredReceivers,
                                    radarSize = senderRadarSize,
                                    deviceName = deviceName
                                )
                                RealDiscoveredPeersListSection(
                                    discoveredPeers = discoveredReceivers,
                                    isSenderMode = true
                                )
                            }
                        }

                        SenderPreviewTab.QUEUE -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                QueuedFilesListCard(files = state.files, previewLimit = state.files.size)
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
                        .padding(horizontal = metrics.horizontalPadding, vertical = 12.dp)
                ) {
                    StopHostingButton(onCancel = onCancel)
                }
            }
        }
    }
}

@Composable
private fun NoLocalNetworkQrCard() {
    OutlinedCard(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.outlinedCardColors(emphasized = true),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .testTag("share_no_wifi_qr_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.WifiOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = androidx.compose.ui.res.stringResource(com.example.R.string.share_qr_waiting_network_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = androidx.compose.ui.res.stringResource(com.example.R.string.share_qr_waiting_network_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SenderSegmentedToggle(
    selectedTab: SenderPreviewTab,
    receiverCount: Int,
    queueCount: Int,
    onSelectTab: (SenderPreviewTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val density = LocalDensity.current
    val tabs = listOf(
        Triple(SenderPreviewTab.QR_CODE, "QR Code", "sender_tab_qr"),
        Triple(SenderPreviewTab.LIVE_RADAR, "Radar", "sender_tab_radar"),
        Triple(SenderPreviewTab.QUEUE, "Queue ($queueCount)", "sender_tab_queue")
    )
    val selectedIndex = tabs.indexOfFirst { it.first == selectedTab }.coerceAtLeast(0)
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (reducedMotion) snap() else MotionSpecs.CupertinoGlideSpring,
        label = "sender_segment_pill_idx"
    )
    val stretchX = if (reducedMotion) {
        1f
    } else {
        MotionSpecs.computeDockPillGlideStretch(animatedIndex, selectedIndex)
    }

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = ToWatchGlass.optionalCardBorder(),
        modifier = modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            val slotWidth = maxWidth / tabs.size.toFloat()
            val slotWidthPx = with(density) { slotWidth.toPx() }
            val pillOffsetPx = MotionSpecs.computeDockPillOffsetPx(
                animatedSlotIndex = animatedIndex,
                slotWidthPx = slotWidthPx,
                pillWidthPx = slotWidthPx
            )

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .width(slotWidth)
                    .height(ToWatchGlass.ButtonMinHeight)
                    .graphicsLayer {
                        translationX = pillOffsetPx
                        scaleX = stretchX
                        transformOrigin = TransformOrigin.Center
                    }
            ) {}

            Row(modifier = Modifier.fillMaxWidth()) {
                tabs.forEach { (tab, label, tag) ->
                    val isSelected = selectedTab == tab
                    val itemInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .applePressScale(itemInteraction, pressedScale = 0.94f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = itemInteraction,
                                indication = ripple(bounded = true)
                            ) {
                                if (!isSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectTab(tab)
                                }
                            }
                            .testTag(tag),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = when (tab) {
                                    SenderPreviewTab.QR_CODE -> Icons.Default.QrCode2
                                    SenderPreviewTab.LIVE_RADAR -> Icons.Default.Sensors
                                    SenderPreviewTab.QUEUE -> Icons.AutoMirrored.Filled.QueueMusic
                                },
                                contentDescription = null,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (tab == SenderPreviewTab.LIVE_RADAR && receiverCount > 0) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f)
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                    }
                                ) {
                                    Text(
                                        text = receiverCount.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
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

@Composable
private fun HostStatusCard(
    receiverCount: Int,
    fileCount: Int,
    totalBytes: Long
) {
    OutlinedCard(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.outlinedCardColors(emphasized = true),
        border = ToWatchGlass.cardBorder(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (receiverCount == 0) {
                        "Broadcasting on Nearby Radar"
                    } else {
                        "$receiverCount Receiver(s) Nearby"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (receiverCount == 0) {
                        "Show QR or stay visible on Receiver's radar"
                    } else {
                        "Ready for QR scan or Radar request"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            ) {
                Text(
                    text = "${formatVideoCountLabel(fileCount)} • ${MediaRepository.formatBytes(totalBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun SenderLiveRadarCard(
    discoveredReceivers: List<ShareDevicePeer>,
    radarSize: androidx.compose.ui.unit.Dp,
    deviceName: String
) {
    OutlinedCard(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.outlinedCardColors(),
        border = ToWatchGlass.cardBorder(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Nearby Radar",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (discoveredReceivers.isEmpty()) "Listening..." else "${discoveredReceivers.size} Active",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            InteractiveRadarDisplay(
                peers = discoveredReceivers,
                radarSize = radarSize,
                centerDeviceLabel = deviceName,
                isSenderMode = true,
                onPeerClick = null
            )

            Text(
                text = if (discoveredReceivers.isEmpty()) {
                    "Nearby phones in Receive mode will appear on this radar."
                } else {
                    "You will receive an Accept prompt when a receiver taps this device."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun QrBroadcastCard(
    qrBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    qrSize: androidx.compose.ui.unit.Dp
) {
    OutlinedCard(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.outlinedCardColors(emphasized = true),
        border = ToWatchGlass.cardBorder()
    ) {
        Column(
            modifier = Modifier.padding(ToWatchGlass.HeroCardPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.White,
                shadowElevation = 2.dp
            ) {
                Box(modifier = Modifier.padding(14.dp)) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = "Share QR Code",
                            modifier = Modifier.size(qrSize)
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(qrSize),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Scan with To Watch: Video Player",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun HostConnectionPill(ip: String, port: Int) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("ToWatch Host", "$ip:$port"))
            Toast.makeText(context, "Copied $ip:$port", Toast.LENGTH_SHORT).show()
        },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = ToWatchGlass.optionalCardBorder(),
        modifier = Modifier
            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            .testTag("share_host_copy_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Wifi,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "HOST • $ip:$port",
                style = MaterialTheme.typography.labelMedium,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = "Copy Host IP",
                modifier = Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun QueuedFilesListCard(
    files: List<VideoEntity>,
    previewLimit: Int
) {
    OutlinedCard(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.outlinedCardColors(),
        border = ToWatchGlass.cardBorder(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(ToWatchGlass.CardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Queued for Transfer (${formatVideoCountLabel(files.size)})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            files.take(previewLimit).forEach { video ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(96.dp)
                            .height(54.dp)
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${video.format} • ${MediaRepository.formatBytes(video.fileSize)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (files.size > previewLimit) {
                Text(
                    text = "+ ${files.size - previewLimit} more videos",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StopHostingButton(onCancel: () -> Unit) {
    OutlinedButton(
        onClick = onCancel,
        shape = CircleShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.error
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
    ) {
        Icon(Icons.Default.Close, contentDescription = null)
        Spacer(modifier = Modifier.width(6.dp))
        Text("Stop Sending", maxLines = 1, softWrap = false)
    }
}

@Composable
fun RadarScanningReceiverView(
    discoveredPeers: List<ShareDevicePeer>,
    discoveryStatus: ShareDiscoveryStatus,
    networkStatus: ShareNetworkStatus,
    deviceName: String,
    shareNotice: String?,
    onDismissNotice: () -> Unit,
    onRefreshNetwork: () -> Unit,
    onRequestNearbyPermission: () -> Unit,
    metrics: AdaptiveMetrics,
    onConnectPeer: (ShareDevicePeer) -> Unit,
    onScanQrClick: () -> Unit,
    onManualIpClick: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val useTwoPane = metrics.widthClass == AppWidthClass.EXPANDED ||
        metrics.widthClass == AppWidthClass.TV_10FT ||
        (metrics.isLandscape && metrics.widthClass != AppWidthClass.COMPACT)
    val radarSize = if (metrics.isShortHeight) 204.dp else 264.dp

    if (useTwoPane) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = metrics.horizontalPadding, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InteractiveRadarDisplay(
                    peers = discoveredPeers,
                    radarSize = radarSize,
                    centerDeviceLabel = deviceName,
                    isSenderMode = false,
                    onPeerClick = onConnectPeer
                )
                Text(
                    text = if (discoveredPeers.isEmpty()) "Searching for Senders..." else "Tap a device on Radar to request",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                DiscoveryChannelsBar(
                    discoveryStatus = discoveryStatus,
                    onRequestNearbyPermission = onRequestNearbyPermission
                )
            }

            Column(
                modifier = Modifier
                    .weight(1.05f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ShareNetworkStatusBanner(
                    networkStatus = networkStatus,
                    onRefreshNetwork = onRefreshNetwork
                )
                if (!discoveryStatus.hasNearbyPermission) {
                    NearbyWifiPermissionCard(onGrantClick = onRequestNearbyPermission)
                }
                if (!shareNotice.isNullOrBlank()) {
                    ShareNoticeBanner(message = shareNotice, onDismiss = onDismissNotice)
                }
                RealDiscoveredPeersListSection(
                    discoveredPeers = discoveredPeers,
                    isSenderMode = false,
                    onPeerActionClick = onConnectPeer
                )
                ReceiverActionControls(
                    onScanQrClick = onScanQrClick,
                    onManualIpClick = onManualIpClick,
                    onCancel = onCancel
                )
            }
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = metrics.horizontalPadding, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShareNetworkStatusBanner(
                    networkStatus = networkStatus,
                    onRefreshNetwork = onRefreshNetwork
                )

                DiscoveryChannelsBar(
                    discoveryStatus = discoveryStatus,
                    onRequestNearbyPermission = onRequestNearbyPermission
                )

                if (!discoveryStatus.hasNearbyPermission) {
                    NearbyWifiPermissionCard(onGrantClick = onRequestNearbyPermission)
                }

                if (!shareNotice.isNullOrBlank()) {
                    ShareNoticeBanner(message = shareNotice, onDismiss = onDismissNotice)
                }

                InteractiveRadarDisplay(
                    peers = discoveredPeers,
                    radarSize = radarSize,
                    centerDeviceLabel = deviceName,
                    isSenderMode = false,
                    onPeerClick = onConnectPeer
                )

                Text(
                    text = if (discoveredPeers.isEmpty()) {
                        "Searching for Nearby Senders..."
                    } else {
                        "${discoveredPeers.size} Sender(s) Found — Tap Avatar to Connect"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Uses Wi-Fi Direct, mDNS, and Local Wi-Fi / Hotspot automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                RealDiscoveredPeersListSection(
                    discoveredPeers = discoveredPeers,
                    isSenderMode = false,
                    onPeerActionClick = onConnectPeer
                )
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
                        .padding(horizontal = metrics.horizontalPadding, vertical = 12.dp)
                ) {
                    ReceiverActionControls(
                        onScanQrClick = onScanQrClick,
                        onManualIpClick = onManualIpClick,
                        onCancel = onCancel
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareNoticeBanner(
    message: String,
    onDismiss: () -> Unit
) {
    Surface(
        shape = ToWatchGlass.RowShape,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            ) {
                Text("OK")
            }
        }
    }
}

@Composable
private fun ReceiverActionControls(
    onScanQrClick: () -> Unit,
    onManualIpClick: () -> Unit,
    onCancel: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scanInteraction = remember { MutableInteractionSource() }
    val manualInteraction = remember { MutableInteractionSource() }
    val stopInteraction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val showCameraQr = LocalDeviceProfile.current.showQrQuickAction
            if (showCameraQr) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onScanQrClick()
                    },
                    interactionSource = scanInteraction,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .tvFocusHighlight(shape = CircleShape)
                        .applePressScale(scanInteraction, pressedScale = 0.96f)
                        .testTag("share_scan_qr_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Scan QR", maxLines = 1, softWrap = false)
                }
            }

            FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onManualIpClick()
                },
                interactionSource = manualInteraction,
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .tvFocusHighlight(shape = CircleShape)
                    .applePressScale(manualInteraction, pressedScale = 0.96f)
                    .testTag("share_manual_ip_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Dialpad,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Manual IP", maxLines = 1, softWrap = false)
            }
        }

        OutlinedButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCancel()
            },
            interactionSource = stopInteraction,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                .applePressScale(stopInteraction, pressedScale = 0.97f)
                .testTag("share_stop_receiving_btn")
        ) {
            Text("Stop Receiving", maxLines = 1, softWrap = false)
        }
    }
}
