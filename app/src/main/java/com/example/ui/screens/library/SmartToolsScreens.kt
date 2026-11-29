package com.example.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.ui.components.MinimalEmptyState
import com.example.ui.components.VideoDisplayConfig
import com.example.ui.components.VideoListRow
import com.example.ui.components.VideoOptionsBottomSheet
import com.example.ui.theme.AdaptiveContainer
import com.example.ui.theme.CenteredResponsiveWrapper
import com.example.ui.theme.LocalDockBottomPadding
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ScrollToTopPill
import com.example.ui.theme.ToWatchCompactTopBar
import com.example.ui.theme.ToWatchExpressiveBackButton
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.elasticOverscrollContainer
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(
    viewModel: ToWatchViewModel,
    onBack: () -> Unit,
    onVideoClick: (VideoEntity) -> Unit,
    onNavigateToShare: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val dockBottomPadding = LocalDockBottomPadding.current
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val displayConfig = remember(preferences) { VideoDisplayConfig.fromPreferences(preferences) }
    val duplicateGroups by viewModel.duplicateGroups.collectAsStateWithLifecycle()
    val selectedDuplicateIds by viewModel.selectedDuplicateIds.collectAsStateWithLifecycle()
    val isScanningDuplicates by viewModel.isScanningDuplicates.collectAsStateWithLifecycle()

    var selectedVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val isScrolled by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 12 }
    }
    val showScrollToTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex >= 3 }
    }

    BackHandler {
        if (selectedDuplicateIds.isNotEmpty()) {
            viewModel.clearDuplicateSelection()
        } else {
            onBack()
        }
    }

    val totalRedundantCopies = remember(duplicateGroups) {
        duplicateGroups.sumOf { (it.videos.size - 1).coerceAtLeast(0) }
    }
    val totalReclaimableBytes = remember(duplicateGroups) {
        duplicateGroups.sumOf { it.reclaimableBytes }
    }
    val selectedVideos = remember(duplicateGroups, selectedDuplicateIds) {
        duplicateGroups
            .flatMap { it.videos }
            .distinctBy { it.id }
            .filter { selectedDuplicateIds.contains(it.id) }
    }
    val selectedBytes = remember(selectedVideos) {
        selectedVideos.sumOf { it.fileSize }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                ToWatchCompactTopBar(
                    title = {
                        Column {
                            Text(
                                text = "Duplicate Video Finder",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (duplicateGroups.isNotEmpty()) {
                                Text(
                                    text = "${duplicateGroups.size} sets • ${MediaRepository.formatBytes(totalReclaimableBytes)} savable",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        ToWatchExpressiveBackButton(onClick = onBack)
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                viewModel.rescanDuplicates()
                            },
                            enabled = !isScanningDuplicates,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("duplicates_rescan_btn")
                        ) {
                            if (isScanningDuplicates) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = "Rescan Duplicates",
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                )
                if (isScanningDuplicates) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                ToWatchGlass.ScrollReactiveDivider(isScrolled = isScrolled)
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = selectedVideos.isNotEmpty(),
                enter = if (reducedMotion) MotionSpecs.reducedEnter else slideInVertically(MotionSpecs.CupertinoOffsetSpring) { it } + fadeIn(MotionSpecs.motionTween(false, 180)),
                exit = if (reducedMotion) MotionSpecs.reducedExit else slideOutVertically(MotionSpecs.CupertinoOffsetSpring) { it } + fadeOut(MotionSpecs.motionTween(false, 140))
            ) {
                Surface(
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    shape = ToWatchGlass.SheetShape,
                    border = ToWatchGlass.optionalCardBorder(),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${selectedVideos.size} redundant copies selected",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Reclaim ${MediaRepository.formatBytes(selectedBytes)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Button(
                            onClick = { showDeleteConfirmDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = CircleShape,
                            modifier = Modifier
                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                .testTag("duplicates_delete_selected_btn")
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clean Up", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        },
        modifier = modifier
    ) { paddingValues ->
        AdaptiveContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) { metrics ->
            CenteredResponsiveWrapper(
                maxWidth = metrics.contentMaxWidth,
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = duplicateGroups.isEmpty(),
                    transitionSpec = {
                        if (reducedMotion) {
                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                        } else {
                            MotionSpecs.tabEnter togetherWith MotionSpecs.tabExit
                        }
                    },
                    label = "duplicates_empty_content_switch",
                    modifier = Modifier.fillMaxSize()
                ) { isEmpty ->
                if (isEmpty) {
                    MinimalEmptyState(
                        icon = Icons.Default.CheckCircle,
                        title = "No Duplicates Found",
                        subtitle = "Scanned by file signature, stream duration & copy filenames.",
                        actionLabel = if (isScanningDuplicates) "Scanning..." else "Rescan Library",
                        onActionClick = { viewModel.rescanDuplicates() }
                    )
                } else {
                    val cols = metrics.listColumns
                    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(cols),
                        modifier = Modifier
                            .fillMaxSize()
                            .elasticOverscrollContainer(isVertical = true),
                        contentPadding = PaddingValues(
                            start = metrics.horizontalPadding,
                            end = metrics.horizontalPadding,
                            top = 10.dp,
                            bottom = if (selectedVideos.isNotEmpty()) 96.dp + navBottom else dockBottomPadding
                        ),
                        horizontalArrangement = Arrangement.spacedBy(ToWatchGlass.SectionSpacing),
                        verticalArrangement = Arrangement.spacedBy(ToWatchGlass.SectionSpacing)
                    ) {
                        item(
                            key = "duplicates_summary_card",
                            contentType = "summary_header",
                            span = { GridItemSpan(cols) }
                        ) {
                            Card(
                                shape = ToWatchGlass.CardShape,
                                colors = ToWatchGlass.cardColors(emphasized = true),
                                border = ToWatchGlass.optionalCardBorder(),
                                elevation = ToWatchGlass.cardElevation(emphasized = true),
                                modifier = Modifier.testTag("duplicates_summary_card")
                            ) {
                                Column(modifier = Modifier.padding(ToWatchGlass.HeroCardPadding)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Reclaimable Storage",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = MediaRepository.formatBytes(totalReclaimableBytes),
                                                style = MaterialTheme.typography.headlineSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.errorContainer
                                        ) {
                                            Text(
                                                text = "$totalRedundantCopies extra copies",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Recommended original copies are tagged KEEP. Review folders or auto-select redundant duplicates below.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = {
                                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                viewModel.selectRedundantDuplicates()
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                                .testTag("duplicates_select_redundant_btn")
                                        ) {
                                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Select Redundant", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }

                                        if (selectedDuplicateIds.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = { viewModel.clearDuplicateSelection() },
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                                    .testTag("duplicates_clear_selection_btn")
                                            ) {
                                                Text("Clear", maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        items(
                            items = duplicateGroups,
                            key = { it.key },
                            contentType = { "duplicate_group" }
                        ) { group ->
                            DuplicateGroupCard(
                                group = group,
                                selectedIds = selectedDuplicateIds,
                                displayConfig = displayConfig,
                                onToggleSelection = { videoId ->
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    viewModel.toggleDuplicateSelection(videoId)
                                },
                                onVideoClick = onVideoClick,
                                onMoreClick = { selectedVideoForAction = it },
                                modifier = if (reducedMotion) Modifier else Modifier.animateItem()
                            )
                        }
                    }
                }
                }

                val pillBottom = if (selectedVideos.isNotEmpty()) {
                    96.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                } else {
                    dockBottomPadding
                }
                ScrollToTopPill(
                    visible = showScrollToTop && duplicateGroups.isNotEmpty(),
                    onClick = {
                        scope.launch {
                            if (reducedMotion) {
                                gridState.scrollToItem(0)
                            } else {
                                gridState.animateScrollToItem(0)
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = pillBottom + 8.dp)
                )
                }
            }
        }
    }

    if (showDeleteConfirmDialog && selectedVideos.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            title = { Text("Delete ${selectedVideos.size} Duplicate Videos?") },
            text = {
                Text(
                    text = "This permanently removes ${selectedVideos.size} selected copies and frees ${MediaRepository.formatBytes(selectedBytes)}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmDialog = false
                        viewModel.deleteSelectedDuplicates { immediateCount ->
                            if (immediateCount > 0) {
                                android.widget.Toast.makeText(
                                    context,
                                    "Deleted $immediateCount duplicate files",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .testTag("duplicates_confirm_delete_btn")
                ) {
                    Text("Delete", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirmDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    selectedVideoForAction?.let { video ->
        VideoOptionsBottomSheet(
            video = video,
            viewModel = viewModel,
            onDismiss = { selectedVideoForAction = null },
            onPlay = { onVideoClick(video) },
            onNavigateToShare = onNavigateToShare
        )
    }
}

@Composable
private fun DuplicateGroupCard(
    group: com.example.data.repository.DuplicateGroup,
    selectedIds: Set<String>,
    displayConfig: VideoDisplayConfig,
    onToggleSelection: (String) -> Unit,
    onVideoClick: (VideoEntity) -> Unit,
    onMoreClick: (VideoEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeLabel = when (group.matchType) {
        com.example.data.repository.DuplicateMatchType.EXACT_HASH -> "Exact Copy"
        com.example.data.repository.DuplicateMatchType.STREAM_METADATA -> "Stream Match"
        com.example.data.repository.DuplicateMatchType.COPY_NAME -> "Name Copy"
    }
    val badgeContainerColor = when (group.matchType) {
        com.example.data.repository.DuplicateMatchType.EXACT_HASH -> MaterialTheme.colorScheme.errorContainer
        com.example.data.repository.DuplicateMatchType.STREAM_METADATA -> MaterialTheme.colorScheme.secondaryContainer
        com.example.data.repository.DuplicateMatchType.COPY_NAME -> MaterialTheme.colorScheme.primaryContainer
    }
    val badgeContentColor = when (group.matchType) {
        com.example.data.repository.DuplicateMatchType.EXACT_HASH -> MaterialTheme.colorScheme.onErrorContainer
        com.example.data.repository.DuplicateMatchType.STREAM_METADATA -> MaterialTheme.colorScheme.onSecondaryContainer
        com.example.data.repository.DuplicateMatchType.COPY_NAME -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation(),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(ToWatchGlass.CardPadding)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeContainerColor
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeContentColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = group.reason,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (group.reclaimableBytes > 0L) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Save ${MediaRepository.formatBytes(group.reclaimableBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            group.videos.forEachIndexed { index, video ->
                if (index > 0) {
                    ToWatchGlass.subtleDivider(alpha = 0.45f)
                }
                val isKeep = video.id == group.recommendedKeepId
                val isSelected = selectedIds.contains(video.id)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .testTag("duplicate_checkbox_${video.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onToggleSelection(video.id) }
                        )
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        VideoListRow(
                            video = video,
                            onClick = { onVideoClick(video) },
                            onMoreClick = { onMoreClick(video) },
                            displayConfig = displayConfig,
                            showContainer = false
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 52.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isKeep) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = if (isKeep) "KEEP" else "COPY",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isKeep) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = video.folderPath.ifBlank { video.folderName },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private fun getFormatColor(format: String, isDark: Boolean): Color {
    return when (format.uppercase(java.util.Locale.ROOT)) {
        "MP4" -> if (isDark) Color(0xFF00E5FF) else Color(0xFF0284C7) // Cyan
        "MKV" -> if (isDark) Color(0xFFBB86FC) else Color(0xFF7C3AED) // Purple
        "WEBM" -> if (isDark) Color(0xFF00E676) else Color(0xFF059669) // Emerald Green
        "AVI" -> if (isDark) Color(0xFFFFB300) else Color(0xFFD97706) // Amber
        "MOV" -> if (isDark) Color(0xFFFF5252) else Color(0xFFDC2626) // Ruby Red
        "3GP" -> if (isDark) Color(0xFFFF9100) else Color(0xFFEA580C) // Sunset Orange
        "TS", "M2TS" -> if (isDark) Color(0xFF40C4FF) else Color(0xFF0369A1) // Light Blue
        "FLV" -> if (isDark) Color(0xFFFF4081) else Color(0xFFDB2777) // Pink
        else -> if (isDark) Color(0xFF90A4AE) else Color(0xFF64748B) // Slate Gray
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalyzerScreen(
    viewModel: ToWatchViewModel,
    onBack: () -> Unit,
    onVideoClick: (VideoEntity) -> Unit,
    onNavigateToShare: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val dockBottomPadding = LocalDockBottomPadding.current
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val displayConfig = remember(preferences) { VideoDisplayConfig.fromPreferences(preferences) }
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val selectedStorageIds by viewModel.selectedStorageVideoIds.collectAsStateWithLifecycle()
    var isBatchMode by remember { mutableStateOf(false) }
    var selectedSizeFilter by remember { mutableStateOf("All") }
    var showDeleteConfirmationDialog by remember { mutableStateOf(false) }
    var selectedVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }
    var animateMeters by remember(reducedMotion) { mutableStateOf(reducedMotion) }
    LaunchedEffect(reducedMotion) {
        animateMeters = true
    }

    BackHandler {
        if (isBatchMode) {
            isBatchMode = false
            viewModel.clearStorageVideoSelection()
        } else {
            onBack()
        }
    }

    val filteredVideos = remember(storageStats.largestVideos, selectedSizeFilter) {
        when (selectedSizeFilter) {
            "> 100 MB" -> storageStats.largestVideos.filter { it.fileSize >= 100L * 1024 * 1024 }
            "> 500 MB" -> storageStats.largestVideos.filter { it.fileSize >= 500L * 1024 * 1024 }
            "> 1 GB" -> storageStats.largestVideos.filter { it.fileSize >= 1024L * 1024 * 1024 }
            else -> storageStats.largestVideos
        }
    }

    val selectedVideosList = remember(storageStats.largestVideos, selectedStorageIds) {
        storageStats.largestVideos.filter { selectedStorageIds.contains(it.id) }
    }
    val selectedTotalBytes = remember(selectedVideosList) {
        selectedVideosList.sumOf { it.fileSize }
    }
    val formattedSelectedSize = remember(selectedTotalBytes) {
        MediaRepository.formatBytes(selectedTotalBytes)
    }
    val storageGridState = rememberLazyGridState()
    val storageScope = rememberCoroutineScope()
    val storageIsScrolled by remember {
        derivedStateOf { storageGridState.firstVisibleItemIndex > 0 || storageGridState.firstVisibleItemScrollOffset > 12 }
    }
    val storageShowScrollToTop by remember {
        derivedStateOf { storageGridState.firstVisibleItemIndex >= 4 }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                ToWatchCompactTopBar(
                    title = {
                        if (isBatchMode) {
                            Text(
                                text = "${selectedStorageIds.size} Selected",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "Smart Storage Analyzer",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        if (isBatchMode) {
                            IconButton(
                                onClick = {
                                    isBatchMode = false
                                    viewModel.clearStorageVideoSelection()
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Exit Selection", modifier = Modifier.size(21.dp))
                            }
                        } else {
                            ToWatchExpressiveBackButton(onClick = onBack)
                        }
                    },
                    actions = {
                        if (isBatchMode) {
                            val allSelected = filteredVideos.isNotEmpty() && filteredVideos.all { selectedStorageIds.contains(it.id) }
                            TextButton(
                                onClick = {
                                    if (allSelected) {
                                        viewModel.clearStorageVideoSelection()
                                    } else {
                                        viewModel.selectAllStorageVideos(filteredVideos.map { it.id })
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(if (allSelected) "Deselect All" else "Select All")
                            }
                        } else {
                            IconButton(
                                onClick = { isBatchMode = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Checklist, contentDescription = "Batch Clean Mode", modifier = Modifier.size(21.dp))
                            }
                        }
                    }
                )
                ToWatchGlass.ScrollReactiveDivider(isScrolled = storageIsScrolled)
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = isBatchMode || selectedStorageIds.isNotEmpty(),
                enter = if (reducedMotion) MotionSpecs.reducedEnter else slideInVertically(MotionSpecs.CupertinoOffsetSpring) { it } + fadeIn(MotionSpecs.motionTween(false, 180)),
                exit = if (reducedMotion) MotionSpecs.reducedExit else slideOutVertically(MotionSpecs.CupertinoOffsetSpring) { it } + fadeOut(MotionSpecs.motionTween(false, 140))
            ) {
                Surface(
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    shape = ToWatchGlass.SheetShape,
                    border = ToWatchGlass.optionalCardBorder(),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Space to Reclaim",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "$formattedSelectedSize (${selectedStorageIds.size} videos)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Button(
                            onClick = { showDeleteConfirmationDialog = true },
                            enabled = selectedStorageIds.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clean Up", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        },
        modifier = modifier
    ) { paddingValues ->
        AdaptiveContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) { metrics ->
            CenteredResponsiveWrapper(
                maxWidth = metrics.contentMaxWidth,
                modifier = Modifier.fillMaxSize()
            ) {
                val cols = metrics.listColumns
                val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                Box(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = storageGridState,
                    columns = GridCells.Fixed(cols),
                    modifier = Modifier
                        .fillMaxSize()
                        .elasticOverscrollContainer(isVertical = true),
                    contentPadding = PaddingValues(
                        start = metrics.horizontalPadding,
                        end = metrics.horizontalPadding,
                        top = 10.dp,
                        bottom = if (isBatchMode || selectedStorageIds.isNotEmpty()) 96.dp + navBottom else dockBottomPadding
                    ),
                    horizontalArrangement = Arrangement.spacedBy(ToWatchGlass.SectionSpacing),
                    verticalArrangement = Arrangement.spacedBy(ToWatchGlass.SectionSpacing)
                ) {
                    // 1. Device Free Storage Meter Card
                    item(
                        key = "storage_device_meter",
                        contentType = "storage_meter",
                        span = { GridItemSpan(cols) }
                    ) {
                        Card(
                            shape = ToWatchGlass.CardShape,
                            colors = ToWatchGlass.cardColors(emphasized = true),
                            border = ToWatchGlass.optionalCardBorder(),
                            elevation = ToWatchGlass.cardElevation(emphasized = true)
                        ) {
                    Column(modifier = Modifier.padding(ToWatchGlass.HeroCardPadding)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Storage,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Device Internal Storage",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "${storageStats.formattedDeviceAvailable} Free",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        val usedRatio = if (storageStats.deviceTotalBytes > 0) {
                            (storageStats.deviceUsedBytes.toFloat() / storageStats.deviceTotalBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        val animatedUsedRatio by animateFloatAsState(
                            targetValue = if (animateMeters) usedRatio else 0f,
                            animationSpec = MotionSpecs.motionTween(reducedMotion, 450),
                            label = "device_storage_meter"
                        )

                        LinearProgressIndicator(
                            progress = { animatedUsedRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Used: ${MediaRepository.formatBytes(storageStats.deviceUsedBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Total: ${storageStats.formattedDeviceTotal}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        ToWatchGlass.subtleDivider()
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Video Media Storage",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = storageStats.formattedTotalSize,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "${storageStats.totalVideosCount} videos",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // 2. Multi-Segment Video Format Visualizer
            if (storageStats.formatBytesBreakdown.isNotEmpty() || storageStats.formatBreakdown.isNotEmpty()) {
                item(
                    key = "storage_format_distribution",
                    contentType = "format_distribution",
                    span = { GridItemSpan(cols) }
                ) {
                    val isDark = LocalIsDarkTheme.current
                    Card(
                        shape = ToWatchGlass.CardShape,
                        colors = ToWatchGlass.cardColors(),
                        border = ToWatchGlass.optionalCardBorder(),
                        elevation = ToWatchGlass.cardElevation()
                    ) {
                        Column(modifier = Modifier.padding(ToWatchGlass.CardPadding)) {
                            Text(
                                text = "Format Distribution",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            // Proportional Multi-Segment Bar
                            val totalBytes = storageStats.totalSizeBytes.coerceAtLeast(1L)
                            val formatEntries = storageStats.formatBytesBreakdown.entries
                                .filter { it.value > 0 }
                                .sortedByDescending { it.value }

                            val formatBarReveal by animateFloatAsState(
                                targetValue = if (animateMeters) 1f else 0.04f,
                                animationSpec = MotionSpecs.motionTween(reducedMotion, 460),
                                label = "format_distribution_reveal"
                            )

                            if (formatEntries.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .graphicsLayer {
                                            scaleX = formatBarReveal
                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                        }
                                ) {
                                    formatEntries.forEach { entry ->
                                        val weight = (entry.value.toFloat() / totalBytes.toFloat()).coerceAtLeast(0.01f)
                                        Box(
                                            modifier = Modifier
                                                .weight(weight)
                                                .fillMaxHeight()
                                                .background(getFormatColor(entry.key, isDark))
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Legend Chips
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                (if (formatEntries.isNotEmpty()) formatEntries.map { it.key } else storageStats.formatBreakdown.keys.toList()).forEach { format ->
                                    val count = storageStats.formatBreakdown[format] ?: 0
                                    val size = storageStats.formatBytesBreakdown[format] ?: 0L
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = ToWatchGlass.optionalCardBorder(),
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(getFormatColor(format, isDark))
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "$format • $count (${MediaRepository.formatBytes(size)})",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Storage by Folder Breakdown
            if (storageStats.folderBreakdown.isNotEmpty()) {
                item(
                    key = "storage_by_folder_header",
                    contentType = "section_header",
                    span = { GridItemSpan(cols) }
                ) {
                    Text(
                        text = "Storage by Folder",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(
                    items = storageStats.folderBreakdown.toList().sortedByDescending { it.second },
                    key = { it.first },
                    span = { GridItemSpan(cols) },
                    contentType = { "folder_breakdown_row" }
                ) { (folder, size) ->
                    val percentage = if (storageStats.totalSizeBytes > 0) {
                        (size.toFloat() / storageStats.totalSizeBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val animatedPercentage by animateFloatAsState(
                        targetValue = if (animateMeters) percentage else 0f,
                        animationSpec = MotionSpecs.motionTween(reducedMotion, 420),
                        label = "folder_meter_$folder"
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (reducedMotion) Modifier else Modifier.animateItem())
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = folder,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = MediaRepository.formatBytes(size),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { animatedPercentage },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }

            // 4. Batch Video Cleanup & Space Savers
            item(
                key = "storage_batch_cleanup_header",
                contentType = "section_header",
                span = { GridItemSpan(cols) }
            ) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Batch Cleanup & Space Savers",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Select multiple files to bulk reclaim storage",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!isBatchMode) {
                        FilledTonalButton(
                            onClick = { isBatchMode = true },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        ) {
                            Icon(Icons.Default.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Select", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // Quick Size Filter Chips
            item(
                key = "storage_size_filter_chips",
                contentType = "filter_chips",
                span = { GridItemSpan(cols) }
            ) {
                val sizeFilters = listOf("All", "> 100 MB", "> 500 MB", "> 1 GB")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sizeFilters.forEach { filter ->
                        val isSelected = selectedSizeFilter == filter
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedSizeFilter = filter },
                            label = { Text(filter) },
                            colors = ToWatchGlass.filterChipColors(),
                            border = ToWatchGlass.filterChipBorder(isSelected)
                        )
                    }
                }
            }

            // Video items list
            if (filteredVideos.isNotEmpty()) {
                items(
                    items = filteredVideos,
                    key = { it.id },
                    contentType = { "video_row" }
                ) { video ->
                    val isSelected = selectedStorageIds.contains(video.id)
                    VideoListRow(
                        video = video,
                        isSelected = isSelected,
                        isSelectionMode = isBatchMode,
                        onSelectToggle = { viewModel.toggleStorageVideoSelection(video.id) },
                        onClick = {
                            if (isBatchMode) {
                                viewModel.toggleStorageVideoSelection(video.id)
                            } else {
                                onVideoClick(video)
                            }
                        },
                        onMoreClick = { selectedVideoForAction = video },
                        displayConfig = displayConfig,
                        horizontalMargin = 0.dp,
                        verticalMargin = 0.dp,
                        modifier = if (reducedMotion) Modifier else Modifier.animateItem()
                    )
                }
            } else {
                item(
                    key = "storage_empty_filter_card",
                    contentType = "empty_filter_card",
                    span = { GridItemSpan(cols) }
                ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        shape = ToWatchGlass.CardShape,
                        colors = ToWatchGlass.cardColors(),
                        border = ToWatchGlass.optionalCardBorder()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No videos match the selected size filter",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
                }

                val storagePillBottom = if (isBatchMode || selectedStorageIds.isNotEmpty()) {
                    96.dp + navBottom
                } else {
                    dockBottomPadding
                }
                ScrollToTopPill(
                    visible = storageShowScrollToTop,
                    onClick = {
                        storageScope.launch {
                            if (reducedMotion) {
                                storageGridState.scrollToItem(0)
                            } else {
                                storageGridState.animateScrollToItem(0)
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = storagePillBottom + 8.dp)
                )
                }
            }
        }
    }

    // Confirmation Dialog for Bulk Deletion
    if (showDeleteConfirmationDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmationDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete Selected Videos?") },
            text = {
                Text(
                    "You are about to permanently delete ${selectedStorageIds.size} video file(s) to reclaim $formattedSelectedSize of storage. This action cannot be undone."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmationDialog = false
                        viewModel.deleteSelectedStorageVideos(storageStats.largestVideos)
                        isBatchMode = false
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Delete $formattedSelectedSize", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirmationDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Single video more options bottom sheet
    selectedVideoForAction?.let { video ->
        VideoOptionsBottomSheet(
            video = video,
            viewModel = viewModel,
            onDismiss = { selectedVideoForAction = null },
            onPlay = { onVideoClick(video) },
            onNavigateToShare = onNavigateToShare
        )
    }
}
