package com.example.ui.screens.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.ui.components.MinimalEmptyState
import com.example.ui.components.VideoDisplayConfig
import com.example.ui.components.VideoListRow
import com.example.ui.components.VideoOptionsBottomSheet
import com.example.ui.navigation.Screen
import com.example.ui.theme.AdaptiveContainer
import com.example.ui.theme.CenteredResponsiveWrapper
import com.example.ui.theme.LocalDockBottomPadding
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.LocalScrollToTopFlow
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.MotionStyle
import com.example.ui.theme.ScrollToTopPill
import com.example.ui.theme.ToWatchCompactTopBar
import com.example.ui.theme.ToWatchEditorialHeader
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.ToWatchTonalIconBadge
import com.example.ui.theme.applePressScale
import com.example.ui.theme.elasticOverscrollContainer
import com.example.ui.theme.rememberRevealedKeyRegistry
import com.example.ui.theme.scrollRevealItem
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: ToWatchViewModel,
    onVideoClick: (VideoEntity) -> Unit,
    onNavigateToDuplicates: () -> Unit,
    onNavigateToStorageAnalyzer: () -> Unit,
    onNavigateToPrivateVault: () -> Unit,
    onNavigateToPlaylists: () -> Unit,
    onNavigateToShare: () -> Unit,
    onOpenFileClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val displayConfig = remember(preferences) { VideoDisplayConfig.fromPreferences(preferences) }
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val watchLater by viewModel.watchLater.collectAsStateWithLifecycle()
    val hiddenVideos by viewModel.hiddenVideos.collectAsStateWithLifecycle()
    val duplicates by viewModel.duplicateGroups.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()

    val selectedTab by viewModel.librarySelectedTab.collectAsStateWithLifecycle()
    var selectedVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }

    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val revealedKeys = rememberRevealedKeyRegistry()
    val scrollToTopFlow = LocalScrollToTopFlow.current
    LaunchedEffect(scrollToTopFlow, reducedMotion) {
        scrollToTopFlow?.collect { route ->
            if (route == Screen.Library.route) {
                if (reducedMotion) gridState.scrollToItem(0) else gridState.animateScrollToItem(0)
            }
        }
    }
    val isScrolled by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 12 }
    }
    val showScrollToTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex >= 3 }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                ToWatchCompactTopBar(
                    title = {
                        Text(
                            text = stringResource(R.string.library_and_tools),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        val openFileInteraction = remember { MutableInteractionSource() }
                        val settingsInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenFileClick()
                            },
                            interactionSource = openFileInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(openFileInteraction, pressedScale = 0.88f)
                                .testTag("library_open_file_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.FileOpen,
                                contentDescription = "Open File",
                                modifier = Modifier.size(22.dp)
                            )
                        }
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
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Settings",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                )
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
            CenteredResponsiveWrapper(
                maxWidth = metrics.contentMaxWidth,
                modifier = Modifier.fillMaxSize()
            ) {
                val cols = metrics.listColumns
                val currentList = if (selectedTab == 0) favorites else watchLater
                val tabSwipeNudge = remember { Animatable(0f) }
                val swipeThresholdPx = with(density) { 52.dp.toPx() }
                val maxNudgePx = with(density) { 18.dp.toPx() }
                val touchSlop = viewConfig.touchSlop

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(selectedTab, reducedMotion, motionStyle) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startPos = down.position
                                var totalDx = 0f
                                var isHorizontalSwipe = false
                                do {
                                    val event = awaitPointerEvent()
                                    val active = event.changes.firstOrNull { it.pressed } ?: break
                                    val delta = active.positionChange()
                                    val fromStart = active.position - startPos
                                    if (!isHorizontalSwipe && abs(fromStart.x) > touchSlop && abs(fromStart.x) > abs(fromStart.y) * 1.35f) {
                                        isHorizontalSwipe = true
                                    }
                                    if (isHorizontalSwipe) {
                                        totalDx += delta.x
                                        if (!reducedMotion && motionStyle != MotionStyle.REDUCED) {
                                            val damped = (totalDx * 0.20f).coerceIn(-maxNudgePx, maxNudgePx)
                                            scope.launch { tabSwipeNudge.snapTo(damped) }
                                        }
                                        active.consume()
                                    }
                                } while (event.changes.any { it.pressed })

                                if (isHorizontalSwipe) {
                                    if (totalDx < -swipeThresholdPx && selectedTab == 0) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setLibrarySelectedTab(1)
                                    } else if (totalDx > swipeThresholdPx && selectedTab == 1) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setLibrarySelectedTab(0)
                                    }
                                    scope.launch {
                                        tabSwipeNudge.animateTo(
                                            0f,
                                            MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion)
                                        )
                                    }
                                }
                            }
                        }
                ) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(cols),
                    modifier = Modifier
                        .fillMaxSize()
                        .elasticOverscrollContainer(isVertical = true)
                        .graphicsLayer { translationX = tabSwipeNudge.value }
                        .testTag("library_lazy_grid"),
                    contentPadding = PaddingValues(
                        start = if (cols > 1) metrics.horizontalPadding else 0.dp,
                        end = if (cols > 1) metrics.horizontalPadding else 0.dp,
                        bottom = dockBottomPadding
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(if (cols > 1) 12.dp else 0.dp)
                ) {
                    // Smart Utility Cards Grid
                    item(
                        key = "library_tools_grid",
                        contentType = "tools_grid",
                        span = { GridItemSpan(cols) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                    vertical = 10.dp
                                ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // To Watch Share Hero Banner
                            val shareInteraction = remember { MutableInteractionSource() }
                            Card(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onNavigateToShare()
                                },
                                interactionSource = shareInteraction,
                                shape = ToWatchGlass.CardShape,
                                colors = ToWatchGlass.cardColors(emphasized = true),
                                border = ToWatchGlass.optionalCardBorder(),
                                elevation = ToWatchGlass.cardElevation(emphasized = true),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .applePressScale(shareInteraction, pressedScale = 0.98f)
                                    .testTag("library_share_card")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(ToWatchGlass.heroBrush())
                                        .padding(ToWatchGlass.HeroCardPadding),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(ToWatchGlass.BadgeSize)
                                    ) {
                                        Icon(
                                            Icons.Default.Share,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(11.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "To Watch Share",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primary
                                            ) {
                                                Text(
                                                    text = "50+ MB/s",
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = "Offline peer-to-peer video sharing",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            ToWatchEditorialHeader(
                                title = "Smart Tools",
                                subtitle = "Organize, clean & protect your library",
                                modifier = Modifier.padding(top = 4.dp)
                            )

                            if (metrics.toolColumns >= 4) {
                                // Wide screens / Tablets / Landscape: 4-column single row
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    LibraryToolCard(
                                        title = "Playlists",
                                        subtitle = "${playlists.size} playlists",
                                        icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                                        badgeColor = MaterialTheme.colorScheme.primary,
                                        onClick = onNavigateToPlaylists,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                    val dupReclaimable = remember(duplicates) {
                                        MediaRepository.formatBytes(duplicates.sumOf { it.reclaimableBytes })
                                    }
                                    LibraryToolCard(
                                        title = stringResource(R.string.duplicates_finder),
                                        subtitle = if (duplicates.isNotEmpty()) "${duplicates.size} sets • $dupReclaimable" else "Clean • Tap to scan",
                                        icon = Icons.Default.CopyAll,
                                        badgeColor = if (duplicates.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                        onClick = onNavigateToDuplicates,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                    LibraryToolCard(
                                        title = stringResource(R.string.storage_analyzer),
                                        subtitle = storageStats.formattedTotalSize,
                                        icon = Icons.Default.PieChart,
                                        badgeColor = MaterialTheme.colorScheme.secondary,
                                        onClick = onNavigateToStorageAnalyzer,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                    LibraryToolCard(
                                        title = stringResource(R.string.private_vault),
                                        subtitle = "${hiddenVideos.size} private",
                                        icon = Icons.Default.Security,
                                        badgeColor = MaterialTheme.colorScheme.tertiary,
                                        onClick = onNavigateToPrivateVault,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                            } else {
                                // Portrait Phones: 2x2 Grid with Equal-Height Stacked Tiles
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    LibraryToolCard(
                                        title = "Playlists",
                                        subtitle = "${playlists.size} playlists",
                                        icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                                        badgeColor = MaterialTheme.colorScheme.primary,
                                        onClick = onNavigateToPlaylists,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                    val dupReclaimable = remember(duplicates) {
                                        MediaRepository.formatBytes(duplicates.sumOf { it.reclaimableBytes })
                                    }
                                    LibraryToolCard(
                                        title = stringResource(R.string.duplicates_finder),
                                        subtitle = if (duplicates.isNotEmpty()) "${duplicates.size} sets • $dupReclaimable" else "Clean • Tap to scan",
                                        icon = Icons.Default.CopyAll,
                                        badgeColor = if (duplicates.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                        onClick = onNavigateToDuplicates,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    LibraryToolCard(
                                        title = stringResource(R.string.storage_analyzer),
                                        subtitle = storageStats.formattedTotalSize,
                                        icon = Icons.Default.PieChart,
                                        badgeColor = MaterialTheme.colorScheme.secondary,
                                        onClick = onNavigateToStorageAnalyzer,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                    LibraryToolCard(
                                        title = stringResource(R.string.private_vault),
                                        subtitle = "${hiddenVideos.size} private",
                                        icon = Icons.Default.Security,
                                        badgeColor = MaterialTheme.colorScheme.tertiary,
                                        onClick = onNavigateToPrivateVault,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                            }
                        }
                    }

                    // Tab Selector: Favorites vs Watch Later (Segmented Pill Switcher)
                    item(
                        key = "library_favorites_tabs",
                        contentType = "tab_selector",
                        span = { GridItemSpan(cols) }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            ToWatchEditorialHeader(
                                title = "Saved Media",
                                subtitle = "Favorites & watch later queue",
                                modifier = Modifier.padding(
                                    horizontal = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                    vertical = 4.dp
                                )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                shape = ToWatchGlass.PillShape,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = ToWatchGlass.optionalCardBorder(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = if (cols > 1) 0.dp else metrics.horizontalPadding)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    LibrarySegmentPill(
                                        label = "${stringResource(R.string.favorites)} (${favorites.size})",
                                        icon = if (selectedTab == 0) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        selected = selectedTab == 0,
                                        reducedMotion = reducedMotion,
                                        onClick = { viewModel.setLibrarySelectedTab(0) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    LibrarySegmentPill(
                                        label = "${stringResource(R.string.watch_later)} (${watchLater.size})",
                                        icon = if (selectedTab == 1) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                        selected = selectedTab == 1,
                                        reducedMotion = reducedMotion,
                                        onClick = { viewModel.setLibrarySelectedTab(1) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    if (currentList.isEmpty()) {
                        item(
                            key = "library_empty_state",
                            contentType = "empty_state",
                            span = { GridItemSpan(cols) }
                        ) {
                            AnimatedContent(
                                targetState = selectedTab,
                                transitionSpec = {
                                    val dir = if (targetState > initialState) 1 else -1
                                    MotionSpecs.directionalTabEnterTransition(dir, motionStyle, reducedMotion) togetherWith
                                        MotionSpecs.directionalTabExitTransition(dir, motionStyle, reducedMotion)
                                },
                                label = "library_empty_tab_slide"
                            ) { tab ->
                                MinimalEmptyState(
                                    icon = if (tab == 0) Icons.Outlined.FavoriteBorder else Icons.Outlined.BookmarkBorder,
                                    title = if (tab == 0) "No Favorites Yet" else "Watch Later Is Empty",
                                    subtitle = if (tab == 0) {
                                        "Tap the heart icon on any video to keep your favorites handy."
                                    } else {
                                        "Save videos from the options menu to watch them later."
                                    },
                                    modifier = Modifier.padding(vertical = 14.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = currentList,
                            key = { _, video -> "${selectedTab}_${video.id}" },
                            contentType = { _, _ -> "video_row" }
                        ) { index, video ->
                            VideoListRow(
                                video = video,
                                onClick = { onVideoClick(video) },
                                onMoreClick = { selectedVideoForAction = video },
                                displayConfig = displayConfig,
                                horizontalMargin = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                verticalMargin = if (cols > 1) 0.dp else 5.dp,
                                modifier = Modifier
                                    .scrollRevealItem(
                                        key = "lib_${selectedTab}_${video.id}",
                                        index = index,
                                        registry = revealedKeys
                                    )
                                    .then(if (reducedMotion) Modifier else Modifier.animateItem())
                            )
                        }
                    }
                }

                ScrollToTopPill(
                    visible = showScrollToTop,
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
                        .padding(end = 16.dp, bottom = dockBottomPadding + 8.dp)
                )
                }
            }
        }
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
fun LibraryToolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    Card(
        modifier = modifier
            .defaultMinSize(minHeight = 96.dp)
            .applePressScale(interactionSource)
            .clip(ToWatchGlass.CardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple()
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .testTag("tool_card_${title.lowercase().replace(' ', '_')}"),
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(ToWatchGlass.CardPadding),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToWatchTonalIconBadge(
                    icon = icon,
                    size = ToWatchGlass.BadgeSize,
                    iconSize = ToWatchGlass.BadgeIconSize,
                    shape = CircleShape,
                    containerColor = badgeColor.copy(alpha = 0.14f),
                    iconTint = badgeColor
                )

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    lineHeight = 20.sp,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LibrarySegmentPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = MotionSpecs.motionTween(reducedMotion, 180),
        label = "lib_seg_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = MotionSpecs.motionTween(reducedMotion, 180),
        label = "lib_seg_fg"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 0.96f,
        animationSpec = if (reducedMotion) snap() else MotionSpecs.CupertinoDetentSpring,
        label = "lib_seg_icon_scale"
    )
    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        interactionSource = interactionSource,
        shape = ToWatchGlass.PillShape,
        color = bgColor,
        modifier = modifier
            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            .applePressScale(interactionSource, pressedScale = 0.96f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .size(19.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
