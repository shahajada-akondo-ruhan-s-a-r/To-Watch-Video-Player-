package com.example.ui.screens.videos

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.VideoSortOrder
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import com.example.ui.components.*
import com.example.ui.navigation.Screen
import com.example.ui.theme.AdaptiveContainer
import com.example.ui.theme.AppWidthClass
import com.example.ui.theme.CenteredResponsiveWrapper
import com.example.ui.theme.LocalDockBottomPadding
import com.example.ui.theme.LocalIsAmoledTheme
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.LocalScrollToTopFlow
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.MotionStyle
import com.example.ui.theme.ScrollToTopPill
import com.example.ui.theme.ToWatchCompactTopBar
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import com.example.ui.theme.elasticOverscrollContainer
import com.example.ui.theme.rememberRevealedKeyRegistry
import com.example.ui.theme.scrollRevealItem
import com.example.viewmodel.ToWatchViewModel
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import com.example.player.LibraryDisplayEntry
import com.example.player.SeriesGroupingUtils
import com.example.player.VideoSeriesStack
import com.example.ui.theme.tvFocusHighlight
import com.example.R
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosScreen(
    viewModel: ToWatchViewModel,
    onVideoClick: (VideoEntity) -> Unit,
    onNavigateToShare: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val scope = rememberCoroutineScope()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val displayConfig = remember(preferences) { VideoDisplayConfig.fromPreferences(preferences) }
    val videos by viewModel.filteredVideos.collectAsStateWithLifecycle()
    val rawVideos by viewModel.rawVideos.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val isGridView by viewModel.isGridView.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val selectedVideoIds by viewModel.selectedVideoIds.collectAsStateWithLifecycle()
    val folderSummaries by viewModel.folderSummaries.collectAsStateWithLifecycle()

    val gridState = rememberLazyGridState()
    val listState = rememberLazyGridState()
    val revealedKeys = rememberRevealedKeyRegistry()
    val scrollToTopFlow = LocalScrollToTopFlow.current
    LaunchedEffect(scrollToTopFlow, isGridView, reducedMotion) {
        scrollToTopFlow?.collect { route ->
            if (route == Screen.Videos.route) {
                val activeState = if (isGridView) gridState else listState
                if (reducedMotion) activeState.scrollToItem(0) else activeState.animateScrollToItem(0)
            }
        }
    }
    val isScrolled by remember(isGridView) {
        derivedStateOf {
            val activeState = if (isGridView) gridState else listState
            activeState.firstVisibleItemIndex > 0 || activeState.firstVisibleItemScrollOffset > 12
        }
    }
    val showScrollToTop by remember(isGridView) {
        derivedStateOf {
            val activeState = if (isGridView) gridState else listState
            activeState.firstVisibleItemIndex >= 4
        }
    }

    var isSelectionMode by remember { mutableStateOf(false) }
    var showQuickViewSheet by remember { mutableStateOf(false) }
    var showSelectionOverflow by remember { mutableStateOf(false) }
    var selectedVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }
    var isBatchMoving by remember { mutableStateOf(false) }
    var isBatchCopying by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    val expandedSeriesKeys = remember { mutableStateMapOf<String, Boolean>() }
    val displayEntries = remember(videos, preferences.groupEpisodesEnabled) {
        SeriesGroupingUtils.buildDisplayEntries(videos, preferences.groupEpisodesEnabled)
    }

    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        viewModel.clearSelection()
    }

    val selectedVideos = remember(videos, selectedVideoIds) {
        videos.filter { selectedVideoIds.contains(it.id) }
    }
    val selectedTotalSize = remember(selectedVideos) {
        selectedVideos.sumOf { it.fileSize }
    }

    val categoryCounts = remember(rawVideos) {
        val counts = LinkedHashMap<String, Int>()
        rawVideos.forEach { video ->
            val key = video.category.trim().ifBlank { "Other" }
            counts[key] = (counts[key] ?: 0) + 1
        }
        counts
    }
    val categories = remember(rawVideos, categoryCounts) {
        val coreOrder = listOf(
            "Movies", "TV Series", "Anime", "Music Videos",
            "Camera Videos", "Screen Recordings", "Shorts", "Downloads",
            "Received", "Other"
        )
        if (rawVideos.isEmpty()) {
            listOf("All", "Movies", "TV Series", "Anime", "Music Videos", "Camera Videos", "Screen Recordings", "Shorts", "Downloads")
        } else {
            val orderedPopulated = coreOrder.filter { (categoryCounts[it] ?: 0) > 0 }
            val extraCategories = categoryCounts.keys.filter { key ->
                coreOrder.none { it.equals(key, ignoreCase = true) }
            }
            listOf("All") + orderedPopulated + extraCategories
        }
    }
    LaunchedEffect(categories, selectedCategory, rawVideos.size) {
        if (rawVideos.isNotEmpty() && selectedCategory != "All" &&
            categories.none { it.equals(selectedCategory, ignoreCase = true) }
        ) {
            viewModel.setSelectedCategory("All")
        }
    }

    val videoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri: android.net.Uri? ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            viewModel.importExternalUri(it) { importedVideo ->
                onVideoClick(importedVideo)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                AnimatedContent(
                    targetState = isSelectionMode,
                    transitionSpec = {
                        if (reducedMotion) {
                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                        } else {
                            (fadeIn(tween(180)) + slideInVertically { -it / 4 }) togetherWith
                                (fadeOut(tween(140)) + slideOutVertically { -it / 4 })
                        }
                    },
                    label = "videos_topbar_mode"
                ) { selectionActive ->
                if (selectionActive) {
                    ToWatchCompactTopBar(
                        title = {
                            Text(
                                text = "${selectedVideoIds.size} Selected",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    isSelectionMode = false
                                    viewModel.clearSelection()
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Exit Selection", modifier = Modifier.size(21.dp))
                            }
                        },
                    actions = {
                        IconButton(
                            onClick = {
                                if (selectedVideoIds.size == videos.size) {
                                    viewModel.clearSelection()
                                } else {
                                    viewModel.selectAllVideos(videos)
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Select All")
                        }
                        IconButton(
                            onClick = {
                                if (selectedVideos.isNotEmpty()) {
                                    viewModel.startShareHosting(selectedVideos)
                                    onNavigateToShare()
                                }
                            },
                            enabled = selectedVideoIds.isNotEmpty(),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = "Fast Share", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(
                            onClick = { showDeleteConfirmDialog = true },
                            enabled = selectedVideoIds.isNotEmpty(),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Selected", tint = MaterialTheme.colorScheme.error)
                        }
                        Box {
                            IconButton(
                                onClick = { showSelectionOverflow = true },
                                enabled = selectedVideoIds.isNotEmpty(),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More Batch Actions")
                            }
                            DropdownMenu(
                                expanded = showSelectionOverflow,
                                onDismissRequest = { showSelectionOverflow = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = ToWatchGlass.optionalCardBorder()
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.add_to_favorites)) },
                                    leadingIcon = { Icon(Icons.Default.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        showSelectionOverflow = false
                                        viewModel.batchToggleFavoriteSelected(true)
                                        isSelectionMode = false
                                        android.widget.Toast.makeText(context, context.getString(R.string.add_to_favorites), android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.add_to_watch_later)) },
                                    leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                                    onClick = {
                                        showSelectionOverflow = false
                                        viewModel.batchToggleWatchLaterSelected(true)
                                        isSelectionMode = false
                                        android.widget.Toast.makeText(context, context.getString(R.string.add_to_watch_later), android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.move_to_folder)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                                    onClick = {
                                        showSelectionOverflow = false
                                        isBatchMoving = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.copy_to_folder)) },
                                    leadingIcon = { Icon(Icons.Default.FileCopy, contentDescription = null) },
                                    onClick = {
                                        showSelectionOverflow = false
                                        isBatchCopying = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.system_share)) },
                                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                    onClick = {
                                        showSelectionOverflow = false
                                        if (selectedVideos.isNotEmpty()) {
                                            com.example.share.SystemShareHelper.shareMultipleVideos(context, selectedVideos)
                                        }
                                    }
                                )
                            }
                        }
                    }
                    )
                } else {
                    ToWatchCompactTopBar(
                        title = {
                            Text(
                                text = stringResource(R.string.all_videos),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                    actions = {
                        val toggleViewInteraction = remember { MutableInteractionSource() }
                        val quickViewInteraction = remember { MutableInteractionSource() }
                        val batchSelectInteraction = remember { MutableInteractionSource() }
                        val settingsInteraction = remember { MutableInteractionSource() }
                        // Toggle Grid / List
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleViewMode()
                            },
                            interactionSource = toggleViewInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(toggleViewInteraction, pressedScale = 0.88f)
                                .testTag("toggle_view_mode_btn")
                        ) {
                            AnimatedContent(
                                targetState = isGridView,
                                transitionSpec = {
                                    if (reducedMotion || motionStyle == MotionStyle.REDUCED) {
                                        MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                                    } else {
                                        (fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 150)) +
                                            scaleIn(initialScale = 0.70f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))) togetherWith
                                            (fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 110)) + scaleOut(targetScale = 0.76f))
                                    }
                                },
                                label = "view_mode_icon"
                            ) { grid ->
                                Icon(
                                    imageVector = if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                                    contentDescription = "Toggle View Mode"
                                )
                            }
                        }

                        // Quick View Sheet (Layout, Sort, Display Fields)
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showQuickViewSheet = true
                            },
                            interactionSource = quickViewInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(quickViewInteraction, pressedScale = 0.88f)
                                .testTag("videos_quick_view_btn")
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = "Quick View & Sort")
                        }

                        // Batch select trigger
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isSelectionMode = true
                            },
                            interactionSource = batchSelectInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(batchSelectInteraction, pressedScale = 0.88f)
                                .testTag("batch_select_btn")
                        ) {
                            Icon(Icons.Default.Checklist, contentDescription = "Batch Select")
                        }

                        // Settings trigger
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSettingsClick()
                            },
                            interactionSource = settingsInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(settingsInteraction, pressedScale = 0.88f)
                                .testTag("top_settings_button")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings")
                        }
                    }
                )
            }
                }
                ToWatchGlass.ScrollReactiveDivider(isScrolled = isScrolled)
            }
        },
        modifier = modifier
    ) { paddingValues ->
        val dockBottomPadding = LocalDockBottomPadding.current
        AdaptiveContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) { metrics ->
            CenteredResponsiveWrapper(maxWidth = metrics.contentMaxWidth) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Compact Tonal Search Capsule (50dp visual capsule inside 52dp accessible row)
                    val searchContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .padding(horizontal = metrics.horizontalPadding, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = ToWatchGlass.InputShape,
                            color = searchContainerColor,
                            border = ToWatchGlass.optionalCardBorder(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(ToWatchGlass.SearchCapsuleHeight)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = 14.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = "Search by title, folder, format...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { viewModel.setSearchQuery(it) },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("videos_search_field")
                                    )
                                }
                                AnimatedVisibility(
                                    visible = searchQuery.isNotEmpty(),
                                    enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(140)) + scaleIn(initialScale = 0.8f),
                                    exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(110)) + scaleOut(targetScale = 0.8f)
                                ) {
                                    IconButton(
                                        onClick = { viewModel.setSearchQuery("") },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear Search",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Category Filter Chips
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .elasticOverscrollContainer(isVertical = false)
                            .padding(vertical = 4.dp)
                            .testTag("videos_category_chips_row"),
                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = categories,
                            key = { it },
                            contentType = { "category_chip" }
                        ) { category ->
                            val isSelected = selectedCategory.equals(category, ignoreCase = true)
                            val count = if (category == "All") rawVideos.size else categoryCounts[category] ?: 0
                            val chipInteraction = remember { MutableInteractionSource() }
                            val disableChipBounce = reducedMotion || motionStyle == MotionStyle.REDUCED
                            val chipScale by animateFloatAsState(
                                targetValue = when {
                                    isSelected && !disableChipBounce && motionStyle == MotionStyle.FLUID -> 1.045f
                                    isSelected && !disableChipBounce -> 1.02f
                                    else -> 1f
                                },
                                animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion),
                                label = "videos_chip_scale_$category"
                            )
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setSelectedCategory(category)
                                },
                                interactionSource = chipInteraction,
                                shape = androidx.compose.foundation.shape.CircleShape,
                                label = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = category,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                        )
                                        if (count > 0) {
                                            Surface(
                                                shape = androidx.compose.foundation.shape.CircleShape,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                                }
                                            ) {
                                                Text(
                                                    text = count.toString(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                },
                                colors = ToWatchGlass.filterChipColors(),
                                border = ToWatchGlass.filterChipBorder(isSelected),
                                modifier = Modifier
                                    .graphicsLayer {
                                        scaleX = chipScale
                                        scaleY = chipScale
                                    }
                                    .applePressScale(chipInteraction, pressedScale = 0.94f)
                                    .testTag("category_chip_${category.lowercase().replace(' ', '_')}")
                            )
                        }
                    }

                    // Videos Count Subtitle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = MotionSpecs.motionSpring(reducedMotion))
                            .padding(horizontal = metrics.horizontalPadding, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (preferences.groupEpisodesEnabled && displayEntries.size != videos.size) {
                                "${displayEntries.size} items (${videos.size} videos)"
                            } else {
                                "${videos.size} videos found"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = preferences.groupEpisodesEnabled,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setGroupEpisodesEnabled(!preferences.groupEpisodesEnabled)
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.group_series),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (preferences.groupEpisodesEnabled) Icons.Default.Layers else Icons.Outlined.Layers,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            shape = androidx.compose.foundation.shape.CircleShape,
                            colors = ToWatchGlass.filterChipColors(),
                            border = ToWatchGlass.filterChipBorder(preferences.groupEpisodesEnabled),
                            modifier = Modifier
                                .tvFocusHighlight(shape = androidx.compose.foundation.shape.CircleShape)
                                .testTag("videos_group_series_chip")
                        )
                        AnimatedVisibility(
                            visible = selectedCategory != "All" || searchQuery.isNotBlank(),
                            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(160)) + scaleIn(initialScale = 0.88f),
                            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(120)) + scaleOut(targetScale = 0.88f)
                        ) {
                            TextButton(
                                onClick = {
                                    viewModel.setSelectedCategory("All")
                                    viewModel.setSearchQuery("")
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(stringResource(R.string.reset_filter), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    // Video Collection (Responsive Grid or Responsive Multi-Column List)
                    val displayState = Triple(videos.isEmpty(), rawVideos.isEmpty(), isGridView)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        AnimatedContent(
                            targetState = displayState,
                            transitionSpec = {
                                if (reducedMotion || motionStyle == MotionStyle.REDUCED) {
                                    MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                                } else {
                                    val dir = if (targetState.third != initialState.third) {
                                        if (targetState.third) -1 else 1
                                    } else {
                                        0
                                    }
                                    MotionSpecs.directionalTabEnterTransition(dir, motionStyle, reducedMotion) togetherWith
                                        MotionSpecs.directionalTabExitTransition(dir, motionStyle, reducedMotion)
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                            label = "videos_collection_mode"
                        ) { (isEmptyList, isRawEmpty, gridActive) ->
                            if (isEmptyList) {
                                if (!isRawEmpty) {
                                    MinimalEmptyState(
                                        icon = Icons.Default.SearchOff,
                                        title = "No Matching Videos",
                                        subtitle = "No videos match your active search or category filter.",
                                        actionLabel = "Reset Filters",
                                        onActionClick = {
                                            viewModel.setSearchQuery("")
                                            viewModel.setSelectedCategory("All")
                                        }
                                    )
                                } else {
                                    EmptyVideosPlaceholder(
                                        onImportClick = { videoPickerLauncher.launch(arrayOf("video/*")) },
                                        onScanClick = { viewModel.refreshLibrary() }
                                    )
                                }
                            } else if (gridActive) {
                                LazyVerticalGrid(
                                    state = gridState,
                                    columns = GridCells.Fixed(metrics.gridColumns),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .elasticOverscrollContainer(isVertical = true),
                                    contentPadding = PaddingValues(
                                        start = metrics.horizontalPadding,
                                        end = metrics.horizontalPadding,
                                        top = 6.dp,
                                        bottom = dockBottomPadding
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    itemsIndexed(
                                        items = displayEntries,
                                        key = { _, entry -> entry.stableKey },
                                        contentType = { _, entry ->
                                            when (entry) {
                                                is LibraryDisplayEntry.SingleVideo -> "video_grid_card"
                                                is LibraryDisplayEntry.EpisodeStack -> "video_series_stack"
                                            }
                                        }
                                    ) { index, entry ->
                                        when (entry) {
                                            is LibraryDisplayEntry.SingleVideo -> {
                                                val video = entry.video
                                                VideoGridCard(
                                                    video = video,
                                                    onClick = { onVideoClick(video) },
                                                    onMoreClick = { selectedVideoForAction = video },
                                                    onLongClick = {
                                                        if (!isSelectionMode) {
                                                            isSelectionMode = true
                                                            viewModel.clearSelection()
                                                        }
                                                        viewModel.toggleVideoSelection(video.id)
                                                    },
                                                    isSelected = selectedVideoIds.contains(video.id),
                                                    isSelectionMode = isSelectionMode,
                                                    onSelectToggle = { viewModel.toggleVideoSelection(video.id) },
                                                    displayConfig = displayConfig,
                                                    modifier = Modifier
                                                        .scrollRevealItem(
                                                            key = "vgrid_${video.id}",
                                                            index = index,
                                                            registry = revealedKeys
                                                        )
                                                        .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                                )
                                            }
                                            is LibraryDisplayEntry.EpisodeStack -> {
                                                val stack = entry.stack
                                                val isExpanded = expandedSeriesKeys[stack.seriesKey] == true
                                                EpisodeStackCard(
                                                    stack = stack,
                                                    isExpanded = isExpanded,
                                                    onToggleExpand = { expandedSeriesKeys[stack.seriesKey] = !isExpanded },
                                                    onPlayEpisode = { episode ->
                                                        viewModel.playQueue(stack.episodes, stack.episodes.indexOf(episode).coerceAtLeast(0))
                                                        onVideoClick(episode)
                                                    },
                                                    onEpisodeMore = { selectedVideoForAction = it },
                                                    modifier = Modifier
                                                        .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                LazyVerticalGrid(
                                    state = listState,
                                    columns = GridCells.Fixed(metrics.listColumns),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .elasticOverscrollContainer(isVertical = true),
                                    contentPadding = PaddingValues(
                                        start = if (metrics.listColumns > 1) metrics.horizontalPadding else 0.dp,
                                        end = if (metrics.listColumns > 1) metrics.horizontalPadding else 0.dp,
                                        bottom = dockBottomPadding
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    itemsIndexed(
                                        items = displayEntries,
                                        key = { _, entry -> entry.stableKey },
                                        contentType = { _, entry ->
                                            when (entry) {
                                                is LibraryDisplayEntry.SingleVideo -> "video_list_row"
                                                is LibraryDisplayEntry.EpisodeStack -> "video_series_stack"
                                            }
                                        }
                                    ) { index, entry ->
                                        when (entry) {
                                            is LibraryDisplayEntry.SingleVideo -> {
                                                val video = entry.video
                                                VideoListRow(
                                                    video = video,
                                                    onClick = { onVideoClick(video) },
                                                    onMoreClick = { selectedVideoForAction = video },
                                                    onLongClick = {
                                                        if (!isSelectionMode) {
                                                            isSelectionMode = true
                                                            viewModel.clearSelection()
                                                        }
                                                        viewModel.toggleVideoSelection(video.id)
                                                    },
                                                    isSelected = selectedVideoIds.contains(video.id),
                                                    isSelectionMode = isSelectionMode,
                                                    onSelectToggle = { viewModel.toggleVideoSelection(video.id) },
                                                    displayConfig = displayConfig,
                                                    horizontalMargin = if (metrics.listColumns > 1) 0.dp else metrics.horizontalPadding,
                                                    modifier = Modifier
                                                        .scrollRevealItem(
                                                            key = "vlist_${video.id}",
                                                            index = index,
                                                            registry = revealedKeys
                                                        )
                                                        .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                                )
                                            }
                                            is LibraryDisplayEntry.EpisodeStack -> {
                                                val stack = entry.stack
                                                val isExpanded = expandedSeriesKeys[stack.seriesKey] == true
                                                EpisodeStackCard(
                                                    stack = stack,
                                                    isExpanded = isExpanded,
                                                    onToggleExpand = { expandedSeriesKeys[stack.seriesKey] = !isExpanded },
                                                    onPlayEpisode = { episode ->
                                                        viewModel.playQueue(stack.episodes, stack.episodes.indexOf(episode).coerceAtLeast(0))
                                                        onVideoClick(episode)
                                                    },
                                                    onEpisodeMore = { selectedVideoForAction = it },
                                                    horizontalPadding = if (metrics.listColumns > 1) 0.dp else metrics.horizontalPadding,
                                                    modifier = Modifier
                                                        .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        ScrollToTopPill(
                            visible = showScrollToTop && videos.isNotEmpty(),
                            onClick = {
                                scope.launch {
                                    val activeState = if (isGridView) gridState else listState
                                    if (reducedMotion) {
                                        activeState.scrollToItem(0)
                                    } else {
                                        activeState.animateScrollToItem(0)
                                    }
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 16.dp, bottom = dockBottomPadding + 8.dp)
                        )
                    }
                }
            }
        }
    }

    if (showQuickViewSheet) {
        QuickViewBottomSheet(
            isGridView = isGridView,
            sortOrder = sortOrder,
            displayConfig = displayConfig,
            onSetGridView = { viewModel.setGridView(it) },
            onSetSortOrder = { viewModel.setSortOrder(it) },
            onToggleField = { field, enabled ->
                when (field) {
                    QuickViewField.THUMBNAILS -> viewModel.setShowThumbnails(enabled)
                    QuickViewField.DURATION -> viewModel.setShowDurationBadge(enabled)
                    QuickViewField.SIZE -> viewModel.setShowSizeBadge(enabled)
                    QuickViewField.RESOLUTION -> viewModel.setShowResolutionBadge(enabled)
                    QuickViewField.FORMAT -> viewModel.setShowFormatBadge(enabled)
                    QuickViewField.FOLDER -> viewModel.setShowFolderLabel(enabled)
                    QuickViewField.PROGRESS_BAR -> viewModel.setShowProgressBar(enabled)
                }
            },
            onDismiss = { showQuickViewSheet = false }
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

    // Batch Move dialog
    if (isBatchMoving) {
        MoveCopyFolderPickerDialog(
            mode = FolderPickerMode.MOVE,
            folders = folderSummaries,
            currentFolderName = "",
            onDismiss = { isBatchMoving = false },
            onSelectFolder = { targetPath, targetName ->
                isBatchMoving = false
                viewModel.batchMoveSelected(targetPath, targetName) { count ->
                    isSelectionMode = false
                    android.widget.Toast.makeText(context, "Moved $count videos to $targetName", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    // Batch Copy dialog
    if (isBatchCopying) {
        MoveCopyFolderPickerDialog(
            mode = FolderPickerMode.COPY,
            folders = folderSummaries,
            currentFolderName = "",
            onDismiss = { isBatchCopying = false },
            onSelectFolder = { targetPath, targetName ->
                isBatchCopying = false
                viewModel.batchCopySelected(targetPath, targetName) { count ->
                    isSelectionMode = false
                    android.widget.Toast.makeText(context, "Copied $count videos to $targetName", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    // Batch Delete confirmation
    if (showDeleteConfirmDialog) {
        BatchDeleteConfirmationDialog(
            count = selectedVideoIds.size,
            totalSizeBytes = selectedTotalSize,
            onDismiss = { showDeleteConfirmDialog = false },
            onConfirmDelete = {
                val count = selectedVideoIds.size
                viewModel.deleteSelectedVideos()
                isSelectionMode = false
                showDeleteConfirmDialog = false
                android.widget.Toast.makeText(context, "Moved $count videos to Trash", android.widget.Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun EpisodeStackCard(
    stack: VideoSeriesStack,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onPlayEpisode: (VideoEntity) -> Unit,
    onEpisodeMore: (VideoEntity) -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val leadEpisode = stack.episodes.first()
    Card(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(emphasized = isExpanded),
        border = ToWatchGlass.optionalCardBorder(selected = isExpanded),
        elevation = ToWatchGlass.cardElevation(),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 4.dp)
            .testTag("episode_stack_${stack.seriesKey}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 64.dp)
                    .tvFocusHighlight(shape = ToWatchGlass.CardShape)
                    .clickable(onClick = onToggleExpand)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(modifier = Modifier.size(width = 88.dp, height = 54.dp)) {
                    VideoThumbnail(
                        video = leadEpisode,
                        modifier = Modifier.fillMaxSize(),
                        showDuration = false,
                        showBadges = false,
                        showProgressBar = false,
                        isCompact = true
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                    ) {
                        Text(
                            text = "${stack.episodes.size} ep",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stack.displayTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${stack.episodes.size} episodes • Tap to ${if (isExpanded) "collapse" else "expand"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse stack" else "Expand stack",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isExpanded) {
                ToWatchGlass.subtleDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    stack.episodes.forEach { episode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                                .clickable { onPlayEpisode(episode) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = episode.title.ifBlank { episode.filename },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onEpisodeMore(episode) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Episode options",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

