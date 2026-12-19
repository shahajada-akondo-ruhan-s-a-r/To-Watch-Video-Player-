package com.example.ui.screens.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import com.example.ui.theme.tvFocusHighlight
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.text.TextStyle
import com.example.data.repository.HistoryDayBucket
import com.example.data.repository.WatchHistoryItem
import com.example.ui.components.VideoThumbnail
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
    onNavigateToStreams: () -> Unit = {},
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
    val groupedHistory by viewModel.groupedWatchHistory.collectAsStateWithLifecycle()
    val historyCount by viewModel.watchHistoryCount.collectAsStateWithLifecycle()
    val trashedVideos by viewModel.trashedVideos.collectAsStateWithLifecycle()
    val hiddenVideos by viewModel.hiddenVideos.collectAsStateWithLifecycle()
    val duplicates by viewModel.duplicateGroups.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val networkStreams by viewModel.networkStreams.collectAsStateWithLifecycle()

    val selectedTab by viewModel.librarySelectedTab.collectAsStateWithLifecycle()
    var selectedVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showEmptyTrashDialog by remember { mutableStateOf(false) }
    var pendingPermanentDeleteVideo by remember { mutableStateOf<VideoEntity?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current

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
                        val streamsInteraction = remember { MutableInteractionSource() }
                        val openFileInteraction = remember { MutableInteractionSource() }
                        val settingsInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavigateToStreams()
                            },
                            interactionSource = streamsInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(streamsInteraction, pressedScale = 0.88f)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("library_streams_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.WifiTethering,
                                contentDescription = "Network Streams",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenFileClick()
                            },
                            interactionSource = openFileInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(openFileInteraction, pressedScale = 0.88f)
                                .tvFocusHighlight(shape = CircleShape)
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
                var previousTab by remember { mutableIntStateOf(selectedTab) }
                val tabTransitionOffsetX = remember { Animatable(0f) }
                val tabTransitionAlpha = remember { Animatable(1f) }
                val tabTransitionScale = remember { Animatable(1f) }
                val tabSlideDistancePx = with(density) { 46.dp.toPx() }
                LaunchedEffect(selectedTab, motionStyle, reducedMotion) {
                    if (previousTab != selectedTab) {
                        val direction = if (selectedTab > previousTab) 1 else -1
                        previousTab = selectedTab
                        if (reducedMotion || motionStyle == MotionStyle.REDUCED) {
                            tabTransitionOffsetX.snapTo(0f)
                            tabTransitionScale.snapTo(1f)
                            tabTransitionAlpha.snapTo(0.84f)
                            tabTransitionAlpha.animateTo(1f, tween(90))
                        } else {
                            tabTransitionOffsetX.snapTo(direction * tabSlideDistancePx)
                            tabTransitionAlpha.snapTo(0.05f)
                            tabTransitionScale.snapTo(0.976f)
                            launch {
                                tabTransitionOffsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = MotionSpecs.adaptiveGlideSpring(
                                        style = motionStyle,
                                        reducedMotion = false
                                    )
                                )
                            }
                            launch {
                                tabTransitionAlpha.animateTo(
                                    targetValue = 1f,
                                    animationSpec = MotionSpecs.adaptiveTween(
                                        style = motionStyle,
                                        reducedMotion = false,
                                        fluidDurationMs = 190
                                    )
                                )
                            }
                            launch {
                                tabTransitionScale.animateTo(
                                    targetValue = 1f,
                                    animationSpec = MotionSpecs.adaptiveFloatSpring(
                                        style = motionStyle,
                                        reducedMotion = false
                                    )
                                )
                            }
                        }
                    }
                }
                val tabBodyTransitionModifier = Modifier.graphicsLayer {
                    translationX = tabTransitionOffsetX.value
                    alpha = tabTransitionAlpha.value
                    scaleX = tabTransitionScale.value
                    scaleY = tabTransitionScale.value
                }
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
                                    if (totalDx < -swipeThresholdPx && selectedTab < 3) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setLibrarySelectedTab(selectedTab + 1)
                                    } else if (totalDx > swipeThresholdPx && selectedTab > 0) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setLibrarySelectedTab(selectedTab - 1)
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
                                    .tvFocusHighlight(shape = ToWatchGlass.CardShape)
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

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                ToWatchEditorialHeader(
                                    title = "Smart Tools",
                                    subtitle = "Organize, clean & protect your library",
                                    modifier = Modifier.weight(1f)
                                )
                                if (metrics.toolColumns < 4) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .tvFocusHighlight(shape = CircleShape)
                                            .clip(CircleShape)
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onNavigateToStreams()
                                            }
                                            .testTag("tool_card_network_streams")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.WifiTethering,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = if (networkStreams.isNotEmpty()) "Streams (${networkStreams.size})" else "Streams",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }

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
                                    LibraryToolCard(
                                        title = "Streams",
                                        subtitle = if (networkStreams.isNotEmpty()) "${networkStreams.size} saved" else "HLS, DASH, RTSP",
                                        icon = Icons.Default.WifiTethering,
                                        badgeColor = MaterialTheme.colorScheme.primary,
                                        onClick = onNavigateToStreams,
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

                    // Tab Selector: Favorites vs Watch Later vs History vs Trash (4-Segment Pill Switcher)
                    item(
                        key = "library_favorites_tabs",
                        contentType = "tab_selector",
                        span = { GridItemSpan(cols) }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            ToWatchEditorialHeader(
                                title = stringResource(R.string.saved_media_and_history),
                                subtitle = stringResource(R.string.saved_media_and_history_subtitle),
                                modifier = Modifier.padding(
                                    start = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                    end = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                    top = 8.dp,
                                    bottom = 2.dp
                                )
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = ToWatchGlass.optionalCardBorder(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = if (cols > 1) 0.dp else metrics.horizontalPadding)
                            ) {
                                val segmentGap = 4.dp
                                val animatedSegmentIndex by animateFloatAsState(
                                    targetValue = selectedTab.coerceIn(0, 3).toFloat(),
                                    animationSpec = MotionSpecs.adaptiveGlideSpring(motionStyle, reducedMotion),
                                    label = "lib_tab_sliding_index"
                                )
                                val indicatorStretchX = if (reducedMotion || motionStyle == MotionStyle.REDUCED) {
                                    1f
                                } else {
                                    MotionSpecs.computeDockPillGlideStretch(animatedSegmentIndex, selectedTab).coerceAtMost(1.08f)
                                }
                                val indicatorSquashY = if (reducedMotion || motionStyle == MotionStyle.REDUCED) {
                                    1f
                                } else {
                                    MotionSpecs.computeDockPillSquashY(animatedSegmentIndex, selectedTab)
                                }
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(4.dp)
                                ) {
                                    val segmentWidth = ((maxWidth - segmentGap * 3) / 4f).coerceAtLeast(0.dp)
                                    val indicatorOffsetX = (segmentWidth + segmentGap) * animatedSegmentIndex
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .offset(x = indicatorOffsetX)
                                                .width(segmentWidth)
                                                .fillMaxHeight()
                                                .graphicsLayer {
                                                    scaleX = indicatorStretchX
                                                    scaleY = indicatorSquashY
                                                }
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(MaterialTheme.colorScheme.primaryContainer)
                                                .testTag("library_tab_sliding_indicator")
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(segmentGap)
                                        ) {
                                            LibrarySegmentPill(
                                                label = stringResource(R.string.favorites),
                                                count = favorites.size,
                                                icon = if (selectedTab == 0) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                                selected = selectedTab == 0,
                                                reducedMotion = reducedMotion,
                                                onClick = { viewModel.setLibrarySelectedTab(0) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("library_tab_favorites")
                                            )
                                            LibrarySegmentPill(
                                                label = stringResource(R.string.watch_later),
                                                count = watchLater.size,
                                                icon = if (selectedTab == 1) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                                selected = selectedTab == 1,
                                                reducedMotion = reducedMotion,
                                                onClick = { viewModel.setLibrarySelectedTab(1) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("library_tab_watch_later")
                                            )
                                            LibrarySegmentPill(
                                                label = stringResource(R.string.watch_history),
                                                count = historyCount,
                                                icon = if (selectedTab == 2) Icons.Filled.History else Icons.Outlined.History,
                                                selected = selectedTab == 2,
                                                reducedMotion = reducedMotion,
                                                onClick = { viewModel.setLibrarySelectedTab(2) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("library_tab_history")
                                            )
                                            LibrarySegmentPill(
                                                label = stringResource(R.string.trash_tab),
                                                count = trashedVideos.size,
                                                icon = if (selectedTab == 3) Icons.Filled.Delete else Icons.Outlined.DeleteOutline,
                                                selected = selectedTab == 3,
                                                reducedMotion = reducedMotion,
                                                onClick = { viewModel.setLibrarySelectedTab(3) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("library_tab_trash")
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    if (selectedTab == 3) {
                        if (trashedVideos.isEmpty()) {
                            item(
                                key = "library_trash_empty_state",
                                contentType = "empty_state",
                                span = { GridItemSpan(cols) }
                            ) {
                                MinimalEmptyState(
                                    icon = Icons.Outlined.DeleteOutline,
                                    title = "Trash Is Empty",
                                    subtitle = "Deleted videos stay here for 30 days so you can restore them anytime.",
                                    modifier = tabBodyTransitionModifier
                                        .padding(vertical = 14.dp)
                                        .testTag("library_tab_content_trash_empty")
                                )
                            }
                        } else {
                            item(
                                key = "library_trash_actions_bar",
                                contentType = "trash_actions_bar",
                                span = { GridItemSpan(cols) }
                            ) {
                                Column(
                                    modifier = tabBodyTransitionModifier
                                        .fillMaxWidth()
                                        .padding(
                                            horizontal = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                            vertical = 4.dp
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = ToWatchGlass.CardShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = ToWatchGlass.optionalCardBorder(),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.AutoDelete,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = if (trashedVideos.size == 1) {
                                                    "1 item • Auto-deletes after 30 days"
                                                } else {
                                                    "${trashedVideos.size} items • Auto-deletes after 30 days"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val restoreAllInteraction = remember { MutableInteractionSource() }
                                        FilledTonalButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.restoreAllFromTrash { restoredCount ->
                                                    if (restoredCount > 0) {
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            "Restored $restoredCount video(s)",
                                                            android.widget.Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                            },
                                            interactionSource = restoreAllInteraction,
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .applePressScale(restoreAllInteraction, pressedScale = 0.95f)
                                                .testTag("restore_all_trash_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Restore,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.restore_all),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        val emptyTrashInteraction = remember { MutableInteractionSource() }
                                        FilledTonalButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                showEmptyTrashDialog = true
                                            },
                                            interactionSource = emptyTrashInteraction,
                                            shape = CircleShape,
                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .applePressScale(emptyTrashInteraction, pressedScale = 0.95f)
                                                .testTag("empty_trash_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteForever,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.empty_trash),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }

                            itemsIndexed(
                                items = trashedVideos,
                                key = { _, video -> "trash_${video.id}" },
                                contentType = { _, _ -> "trash_row" }
                            ) { index, trashedVideo ->
                                TrashVideoRow(
                                    video = trashedVideo,
                                    displayConfig = displayConfig,
                                    onRestoreClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.restoreFromTrash(trashedVideo) { restored ->
                                            if (restored) {
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "Restored \"${trashedVideo.title}\"",
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    onDeleteForeverClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        pendingPermanentDeleteVideo = trashedVideo
                                    },
                                    horizontalMargin = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                    verticalMargin = if (cols > 1) 0.dp else 4.dp,
                                    modifier = tabBodyTransitionModifier
                                        .scrollRevealItem(
                                            key = "lib_trash_${trashedVideo.id}",
                                            index = index,
                                            registry = revealedKeys
                                        )
                                        .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                )
                            }
                        }
                    } else if (selectedTab == 2) {
                        if (groupedHistory.isEmpty()) {
                            item(
                                key = "library_history_empty_state",
                                contentType = "empty_state",
                                span = { GridItemSpan(cols) }
                            ) {
                                MinimalEmptyState(
                                    icon = Icons.Outlined.History,
                                    title = "No Watch History Yet",
                                    subtitle = "Videos you play will appear here grouped by Today, Yesterday, and Earlier.",
                                    modifier = tabBodyTransitionModifier
                                        .padding(vertical = 14.dp)
                                        .testTag("library_tab_content_history_empty")
                                )
                            }
                        } else {
                            item(
                                key = "library_history_actions_bar",
                                contentType = "history_actions_bar",
                                span = { GridItemSpan(cols) }
                            ) {
                                Row(
                                    modifier = tabBodyTransitionModifier
                                        .fillMaxWidth()
                                        .padding(
                                            horizontal = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                            vertical = 4.dp
                                        ),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (historyCount == 1) "1 video watched" else "$historyCount videos watched",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val clearHistoryInteraction = remember { MutableInteractionSource() }
                                    FilledTonalButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            showClearHistoryDialog = true
                                        },
                                        interactionSource = clearHistoryInteraction,
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .applePressScale(clearHistoryInteraction, pressedScale = 0.95f)
                                            .testTag("clear_history_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteSweep,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.clear_all),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            groupedHistory.forEach { group ->
                                item(
                                    key = "history_group_header_${group.bucket.name}",
                                    contentType = "history_group_header",
                                    span = { GridItemSpan(cols) }
                                ) {
                                    HistoryDaySectionHeader(
                                        bucket = group.bucket,
                                        count = group.items.size,
                                        horizontalPadding = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                        modifier = tabBodyTransitionModifier
                                            .testTag("history_group_${group.bucket.name.lowercase()}")
                                    )
                                }
                                itemsIndexed(
                                    items = group.items,
                                    key = { _, item -> "hist_${item.video.id}" },
                                    contentType = { _, _ -> "history_row" }
                                ) { index, historyItem ->
                                    WatchHistoryRow(
                                        item = historyItem,
                                        displayConfig = displayConfig,
                                        onClick = { onVideoClick(historyItem.video) },
                                        onDeleteClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.removeHistoryItem(historyItem.video.id)
                                        },
                                        onLongClick = { selectedVideoForAction = historyItem.video },
                                        horizontalMargin = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                        verticalMargin = if (cols > 1) 0.dp else 4.dp,
                                        modifier = tabBodyTransitionModifier
                                            .scrollRevealItem(
                                                key = "lib_hist_${historyItem.video.id}",
                                                index = index,
                                                registry = revealedKeys
                                            )
                                            .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                    )
                                }
                            }
                        }
                    } else if (currentList.isEmpty()) {
                        item(
                            key = "library_empty_state_$selectedTab",
                            contentType = "empty_state",
                            span = { GridItemSpan(cols) }
                        ) {
                            MinimalEmptyState(
                                icon = if (selectedTab == 0) Icons.Outlined.FavoriteBorder else Icons.Outlined.BookmarkBorder,
                                title = if (selectedTab == 0) "No Favorites Yet" else "Watch Later Is Empty",
                                subtitle = if (selectedTab == 0) {
                                    "Tap the heart icon on any video to keep your favorites handy."
                                } else {
                                    "Save videos from the options menu to watch them later."
                                },
                                modifier = tabBodyTransitionModifier
                                    .padding(vertical = 14.dp)
                                    .testTag(
                                        if (selectedTab == 0) "library_tab_content_favorites_empty"
                                        else "library_tab_content_watch_later_empty"
                                    )
                            )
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
                                modifier = tabBodyTransitionModifier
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

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.clear_history_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.clear_history_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllHistory()
                        showClearHistoryDialog = false
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_clear_history_btn")
                ) {
                    Text(stringResource(R.string.clear_all), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearHistoryDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.empty_trash_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.empty_trash_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyTrashDialog = false
                        viewModel.emptyTrash { count ->
                            if (count > 0) {
                                android.widget.Toast.makeText(
                                    context,
                                    "Permanently deleted $count video(s)",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_empty_trash_btn")
                ) {
                    Text(stringResource(R.string.empty_trash), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEmptyTrashDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    pendingPermanentDeleteVideo?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingPermanentDeleteVideo = null },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.delete_forever_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "${target.title}\n\n${stringResource(R.string.delete_forever_desc)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingPermanentDeleteVideo = null
                        viewModel.permanentlyDeleteFromTrash(target) { deleted ->
                            if (deleted) {
                                android.widget.Toast.makeText(
                                    context,
                                    "Permanently deleted",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_delete_forever_btn")
                ) {
                    Text(stringResource(R.string.delete_forever), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingPermanentDeleteVideo = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false)
                }
            }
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
            .tvFocusHighlight(shape = ToWatchGlass.CardShape)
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
private fun HistoryDaySectionHeader(
    bucket: HistoryDayBucket,
    count: Int,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = horizontalPadding, end = horizontalPadding, top = 12.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = bucket.label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (bucket == HistoryDayBucket.TODAY) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WatchHistoryRow(
    item: WatchHistoryItem,
    displayConfig: VideoDisplayConfig,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onLongClick: () -> Unit,
    horizontalMargin: androidx.compose.ui.unit.Dp,
    verticalMargin: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val timeLabel = remember(item.lastPlayedAt) {
        SimpleDateFormat("MMM d • h:mm a", Locale.getDefault()).format(Date(item.lastPlayedAt))
    }
    val progressRatio = remember(item.watchedPositionMs, item.durationMs) {
        if (item.durationMs > 0L && item.watchedPositionMs > 0L) {
            (item.watchedPositionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0.02f, 1f)
        } else 0f
    }
    val statusLine = remember(item.watchedPositionMs, item.durationMs, timeLabel) {
        val progressTxt = if (item.watchedPositionMs > 0L && item.durationMs > 0L) {
            "At ${MediaRepository.formatDuration(item.watchedPositionMs)} / ${MediaRepository.formatDuration(item.durationMs)}"
        } else {
            "Watched"
        }
        "$timeLabel • $progressTxt"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalMargin, vertical = verticalMargin)
            .applePressScale(interactionSource, pressedScale = 0.985f)
            .clip(ToWatchGlass.CardShape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
            .testTag("history_row_${item.video.id}"),
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(120.dp)
                    .height(68.dp)
                    .clip(RoundedCornerShape(14.dp))
            ) {
                VideoThumbnail(
                    video = item.video,
                    showDuration = displayConfig.showDuration,
                    showBadges = false,
                    cornerShape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxSize()
                )
                if (progressRatio > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progressRatio)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.video.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = statusLine,
                    style = MaterialTheme.typography.labelSmall.merge(
                        TextStyle(fontFeatureSettings = "tnum")
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("delete_history_${item.video.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.remove_history_item),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun TrashVideoRow(
    video: VideoEntity,
    displayConfig: VideoDisplayConfig,
    onRestoreClick: () -> Unit,
    onDeleteForeverClick: () -> Unit,
    horizontalMargin: androidx.compose.ui.unit.Dp,
    verticalMargin: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val daysLeft = remember(video.trashedAt) {
        MediaRepository.remainingTrashDays(video.trashedAt)
    }
    val metaLine = remember(video.fileSize, video.format, daysLeft) {
        val sizeStr = MediaRepository.formatBytes(video.fileSize)
        val expiryStr = if (daysLeft <= 1) "1 day left" else "$daysLeft days left"
        "$sizeStr • ${video.format} • $expiryStr"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalMargin, vertical = verticalMargin)
            .testTag("trash_row_${video.id}"),
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(104.dp)
                    .height(60.dp)
                    .clip(RoundedCornerShape(14.dp))
            ) {
                VideoThumbnail(
                    video = video,
                    showDuration = displayConfig.showDuration,
                    showBadges = false,
                    cornerShape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall.merge(
                        TextStyle(fontFeatureSettings = "tnum")
                    ),
                    color = if (daysLeft <= 3) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onRestoreClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("restore_trash_${video.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Restore,
                    contentDescription = stringResource(R.string.restore_video),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }

            IconButton(
                onClick = onDeleteForeverClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("delete_trash_forever_${video.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteForever,
                    contentDescription = stringResource(R.string.delete_forever),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun LibrarySegmentPill(
    label: String,
    count: Int,
    icon: ImageVector,
    selected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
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
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .applePressScale(interactionSource, pressedScale = 0.96f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                )
                if (count > 0) {
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.merge(
                            TextStyle(fontFeatureSettings = "tnum")
                        ),
                        color = contentColor.copy(alpha = 0.9f),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
