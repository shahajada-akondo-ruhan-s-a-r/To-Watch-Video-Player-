package com.example.ui.screens.home

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.ui.navigation.Screen
import com.example.utils.AppUpdateState
import com.example.ui.components.*
import com.example.ui.theme.AdaptiveContainer
import com.example.ui.theme.CenteredResponsiveWrapper
import com.example.ui.theme.LocalDockBottomPadding
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.LocalScrollToTopFlow
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.PastelBlueBgDark
import com.example.ui.theme.PastelBlueBgLight
import com.example.ui.theme.PastelBlueFgDark
import com.example.ui.theme.PastelBlueFgLight
import com.example.ui.theme.PastelMintBgDark
import com.example.ui.theme.PastelMintBgLight
import com.example.ui.theme.PastelMintFgDark
import com.example.ui.theme.PastelMintFgLight
import com.example.ui.theme.PastelRoseBgDark
import com.example.ui.theme.PastelRoseBgLight
import com.example.ui.theme.PastelRoseFgDark
import com.example.ui.theme.PastelRoseFgLight
import com.example.ui.theme.PastelVioletBgDark
import com.example.ui.theme.PastelVioletBgLight
import com.example.ui.theme.PastelVioletFgDark
import com.example.ui.theme.PastelVioletFgLight
import com.example.ui.theme.ScrollToTopPill
import com.example.ui.theme.ToWatchCompactTopBar
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.ToWatchPastelQuickTile
import com.example.ui.theme.applePressScale
import com.example.ui.theme.elasticOverscrollContainer
import com.example.ui.theme.horizontalRevealItem
import com.example.ui.theme.rememberRevealedKeyRegistry
import com.example.ui.theme.scrollRevealItem
import com.example.ui.theme.tvFocusHighlight
import com.example.ui.screens.streams.AddOrEditStreamDialog
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.launch

import android.widget.Toast
import com.example.utils.MediaAccessLevel
import com.example.utils.PermissionCoordinator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: ToWatchViewModel,
    onVideoClick: (VideoEntity) -> Unit,
    onSearchClick: () -> Unit,
    onShareClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onNavigateToWatchLater: () -> Unit = {},
    onNavigateToFavorites: () -> Unit = {},
    onNavigateToPlaylists: () -> Unit = {},
    onNavigateToVault: () -> Unit = {},
    onNavigateToStreams: () -> Unit = {},
    mediaAccessLevel: MediaAccessLevel = MediaAccessLevel.FULL,
    hasDeclinedMediaPermission: Boolean = false,
    onRequestMediaPermission: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val isDark = LocalIsDarkTheme.current
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val displayConfig = remember(preferences) { VideoDisplayConfig.fromPreferences(preferences) }
    val videos by viewModel.rawVideos.collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val recommendations by viewModel.recommendations.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val watchLater by viewModel.watchLater.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val hiddenVideos by viewModel.hiddenVideos.collectAsStateWithLifecycle()
    val favoriteOrPinnedStreams by viewModel.favoriteOrPinnedStreams.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    var selectedVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }
    var showClearContinueWatchingDialog by remember { mutableStateOf(false) }
    var showVideoRationaleDialog by remember { mutableStateOf(false) }
    var showQuickStreamDialog by remember { mutableStateOf(false) }
    var isPermissionBannerDismissed by remember(mediaAccessLevel) { mutableStateOf(false) }

    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val revealedKeys = rememberRevealedKeyRegistry()
    val scrollToTopFlow = LocalScrollToTopFlow.current
    LaunchedEffect(scrollToTopFlow, reducedMotion) {
        scrollToTopFlow?.collect { route ->
            if (route == Screen.Home.route) {
                if (reducedMotion) gridState.scrollToItem(0) else gridState.animateScrollToItem(0)
            }
        }
    }
    val isScrolled by remember {
        derivedStateOf {
            gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 12
        }
    }
    val showScrollToTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex >= 2 }
    }

    // SAF File picker to import any external video with persistable physical device URI permission
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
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
                ToWatchCompactTopBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = ToWatchGlass.optionalCardBorder(),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.to_watch_launcher),
                                    contentDescription = "To Watch",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "To Watch",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Video Player",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        val streamInteraction = remember { MutableInteractionSource() }
                        val searchInteraction = remember { MutableInteractionSource() }
                        val shareInteraction = remember { MutableInteractionSource() }
                        val settingsInteraction = remember { MutableInteractionSource() }
                        val actionCircleBg = if (isDark) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showQuickStreamDialog = true
                            },
                            interactionSource = streamInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(streamInteraction, pressedScale = 0.88f)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("home_stream_button")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = actionCircleBg,
                                border = ToWatchGlass.optionalCardBorder(),
                                modifier = Modifier.size(ToWatchGlass.ActionCircleSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.WifiTethering,
                                        contentDescription = "Open Network Stream",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSearchClick()
                            },
                            interactionSource = searchInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(searchInteraction, pressedScale = 0.88f)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("home_search_button")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = actionCircleBg,
                                border = ToWatchGlass.optionalCardBorder(),
                                modifier = Modifier.size(ToWatchGlass.ActionCircleSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = "Search Videos",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onShareClick()
                            },
                            interactionSource = shareInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .applePressScale(shareInteraction, pressedScale = 0.88f)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("home_share_button")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = actionCircleBg,
                                border = ToWatchGlass.optionalCardBorder(),
                                modifier = Modifier.size(ToWatchGlass.ActionCircleSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Share,
                                        contentDescription = "To Watch Share",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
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
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("top_settings_button")
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Surface(
                                    shape = CircleShape,
                                    color = actionCircleBg,
                                    border = ToWatchGlass.optionalCardBorder(),
                                    modifier = Modifier.size(ToWatchGlass.ActionCircleSize)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.Settings,
                                            contentDescription = "Settings",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                                if (updateState is AppUpdateState.UpdateAvailable) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 2.dp, end = 2.dp)
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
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
            CenteredResponsiveWrapper(maxWidth = metrics.contentMaxWidth) {
                Box(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(metrics.listColumns),
                    modifier = Modifier
                        .fillMaxSize()
                        .elasticOverscrollContainer(isVertical = true)
                        .testTag("home_lazy_grid"),
                    contentPadding = PaddingValues(bottom = dockBottomPadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 0. Clean On-Demand Permission Banner (Home screen contextual access)
                    if (mediaAccessLevel != MediaAccessLevel.FULL) {
                        item(
                            key = "home_permission_banner_item",
                            contentType = "permission_banner",
                            span = { GridItemSpan(metrics.listColumns) }
                        ) {
                            AnimatedVisibility(
                                visible = !isPermissionBannerDismissed,
                                enter = if (reducedMotion) MotionSpecs.reducedEnter else expandVertically(expandFrom = Alignment.Top) + fadeIn(tween(200)),
                                exit = if (reducedMotion) MotionSpecs.reducedExit else shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(tween(160))
                            ) {
                                HomePermissionBanner(
                                    mediaAccessLevel = mediaAccessLevel,
                                    hasDeclinedPreviously = hasDeclinedMediaPermission,
                                    onAllowClick = {
                                        if (mediaAccessLevel == MediaAccessLevel.LIMITED) {
                                            onRequestMediaPermission()
                                        } else {
                                            showVideoRationaleDialog = true
                                        }
                                    },
                                    onOpenFileClick = { videoPickerLauncher.launch(arrayOf("video/*")) },
                                    onOpenAppSettings = onOpenAppSettings,
                                    onDismissClick = { isPermissionBannerDismissed = true },
                                    modifier = Modifier.padding(
                                        start = metrics.horizontalPadding,
                                        end = metrics.horizontalPadding,
                                        top = 8.dp,
                                        bottom = 2.dp
                                    )
                                )
                            }
                        }
                    }

                    // 1. Storage & Media Overview Card
                    item(
                        key = "home_storage_overview_item",
                        contentType = "storage_overview",
                        span = { GridItemSpan(metrics.listColumns) }
                    ) {
                        StorageOverviewBanner(
                            videoCount = storageStats.totalVideosCount,
                            totalSize = storageStats.formattedTotalSize,
                            unfinishedCount = continueWatching.size,
                            isRefreshing = isRefreshing,
                            onRefreshClick = { viewModel.refreshLibrary() },
                            onImportClick = { videoPickerLauncher.launch(arrayOf("video/*")) },
                            modifier = Modifier.padding(horizontal = metrics.horizontalPadding, vertical = 10.dp)
                        )
                    }

                    // 1b. Pastel Quick Access Tiles (Watch Later, Favorites, Playlists, Vault)
                    item(
                        key = "home_quick_access_tiles",
                        contentType = "quick_access_tiles",
                        span = { GridItemSpan(metrics.listColumns) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = metrics.horizontalPadding, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ToWatchPastelQuickTile(
                                label = stringResource(R.string.watch_later),
                                icon = Icons.Filled.Bookmark,
                                lightBg = PastelBlueBgLight,
                                lightFg = PastelBlueFgLight,
                                darkBg = PastelBlueBgDark,
                                darkFg = PastelBlueFgDark,
                                badgeCount = watchLater.size,
                                onClick = onNavigateToWatchLater,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_quick_watch_later")
                            )
                            ToWatchPastelQuickTile(
                                label = stringResource(R.string.favorites),
                                icon = Icons.Filled.Favorite,
                                lightBg = PastelRoseBgLight,
                                lightFg = PastelRoseFgLight,
                                darkBg = PastelRoseBgDark,
                                darkFg = PastelRoseFgDark,
                                badgeCount = favorites.size,
                                onClick = onNavigateToFavorites,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_quick_favorites")
                            )
                            ToWatchPastelQuickTile(
                                label = "Playlists",
                                icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                                lightBg = PastelVioletBgLight,
                                lightFg = PastelVioletFgLight,
                                darkBg = PastelVioletBgDark,
                                darkFg = PastelVioletFgDark,
                                badgeCount = playlists.size,
                                onClick = onNavigateToPlaylists,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_quick_playlists")
                            )
                            ToWatchPastelQuickTile(
                                label = "Vault",
                                icon = Icons.Filled.Security,
                                lightBg = PastelMintBgLight,
                                lightFg = PastelMintFgLight,
                                darkBg = PastelMintBgDark,
                                darkFg = PastelMintFgDark,
                                badgeCount = hiddenVideos.size,
                                onClick = onNavigateToVault,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_quick_vault")
                            )
                        }
                    }

                    // 2. Continue Watching Section
                    if (continueWatching.isNotEmpty()) {
                        item(
                            key = "home_continue_watching_section",
                            contentType = "continue_watching_section",
                            span = { GridItemSpan(metrics.listColumns) }
                        ) {
                            Column {
                                SectionHeader(
                                    title = stringResource(R.string.continue_watching),
                                    subtitle = "${continueWatching.size} in progress",
                                    horizontalPadding = metrics.horizontalPadding,
                                    trailingContent = {
                                        val clearAllInteraction = remember { MutableInteractionSource() }
                                        FilledTonalButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                showClearContinueWatchingDialog = true
                                            },
                                            interactionSource = clearAllInteraction,
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .applePressScale(clearAllInteraction, pressedScale = 0.95f)
                                                .testTag("clear_all_continue_watching_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ClearAll,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(R.string.clear_all),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                )
                                val cwRowState = rememberLazyListState()
                                LazyRow(
                                    state = cwRowState,
                                    flingBehavior = rememberSnapFlingBehavior(lazyListState = cwRowState),
                                    contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.elasticOverscrollContainer(isVertical = false)
                                ) {
                                    itemsIndexed(
                                        items = continueWatching,
                                        key = { _, video -> video.id },
                                        contentType = { _, _ -> "continue_watching" }
                                    ) { index, video ->
                                        ContinueWatchingCard(
                                            video = video,
                                            onClick = { onVideoClick(video) },
                                            onRemoveClick = {
                                                viewModel.removeFromContinueWatching(video.id)
                                                Toast.makeText(
                                                    context,
                                                    "Removed from Continue Watching",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            },
                                            onMoreClick = { selectedVideoForAction = video },
                                            modifier = Modifier
                                                .width(metrics.carouselCardWidth)
                                                .horizontalRevealItem(
                                                    key = "cw_${video.id}",
                                                    index = index,
                                                    registry = revealedKeys
                                                )
                                                .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }
                    }

                    // 2b. Favorite / Pinned Network Streams Carousel (only shown when non-empty)
                    if (favoriteOrPinnedStreams.isNotEmpty()) {
                        item(
                            key = "home_fav_streams_section",
                            contentType = "fav_streams_section",
                            span = { GridItemSpan(metrics.listColumns) }
                        ) {
                            Column {
                                SectionHeader(
                                    title = stringResource(R.string.favorite_streams),
                                    subtitle = "${favoriteOrPinnedStreams.size} saved channels",
                                    horizontalPadding = metrics.horizontalPadding
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.testTag("home_favorite_streams_row")
                                ) {
                                    itemsIndexed(
                                        items = favoriteOrPinnedStreams,
                                        key = { _, s -> "fav_stream_${s.id}" },
                                        contentType = { _, _ -> "fav_stream_chip" }
                                    ) { idx, stream ->
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            border = ToWatchGlass.optionalCardBorder(),
                                            modifier = Modifier
                                                .widthIn(min = 148.dp, max = 210.dp)
                                                .defaultMinSize(minHeight = 56.dp)
                                                .tvFocusHighlight(shape = RoundedCornerShape(14.dp))
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    viewModel.playStreamQueue(favoriteOrPinnedStreams, idx) { video ->
                                                        onVideoClick(video)
                                                    }
                                                }
                                                .testTag("home_fav_stream_${stream.id}")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (stream.isLive) Icons.Default.LiveTv else Icons.Default.WifiTethering,
                                                    contentDescription = null,
                                                    tint = if (stream.isLive) Color(0xFFEF4444) else MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = stream.title,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = if (stream.isLive) "LIVE" else (stream.groupTitle ?: "Stream"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (stream.isLive) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }
                    }

                    // 3. AI Recommended For You
                    if (recommendations.isNotEmpty()) {
                        item(
                            key = "home_ai_recommended_section",
                            contentType = "ai_recommended_section",
                            span = { GridItemSpan(metrics.listColumns) }
                        ) {
                            Column {
                                SectionHeader(
                                    title = stringResource(R.string.ai_recommended),
                                    subtitle = "Smart on-device picks from your history & library",
                                    horizontalPadding = metrics.horizontalPadding
                                )
                                val recRowState = rememberLazyListState()
                                LazyRow(
                                    state = recRowState,
                                    flingBehavior = rememberSnapFlingBehavior(lazyListState = recRowState),
                                    contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.elasticOverscrollContainer(isVertical = false)
                                ) {
                                    itemsIndexed(
                                        items = recommendations,
                                        key = { _, rec -> rec.video.id },
                                        contentType = { _, _ -> "recommended_card" }
                                    ) { index, rec ->
                                        RecommendationCard(
                                            video = rec.video,
                                            reasonTag = rec.reasonTag,
                                            onClick = { onVideoClick(rec.video) },
                                            modifier = Modifier
                                                .width(metrics.carouselCardWidth)
                                                .horizontalRevealItem(
                                                    key = "rec_${rec.video.id}",
                                                    index = index,
                                                    registry = revealedKeys
                                                )
                                                .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }
                    }

                    // 5. Recently Added Videos
                    item(
                        key = "home_recently_added_header",
                        contentType = "section_header",
                        span = { GridItemSpan(metrics.listColumns) }
                    ) {
                        SectionHeader(
                            title = stringResource(R.string.recently_added),
                            subtitle = "${videos.size} videos available",
                            horizontalPadding = metrics.horizontalPadding
                        )
                    }

                    if (videos.isEmpty()) {
                        item(
                            key = "home_empty_videos_placeholder",
                            contentType = "empty_videos_placeholder",
                            span = { GridItemSpan(metrics.listColumns) }
                        ) {
                            EmptyVideosPlaceholder(
                                onImportClick = { videoPickerLauncher.launch(arrayOf("video/*")) },
                                onScanClick = { viewModel.refreshLibrary() }
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = videos.take(12),
                            key = { _, video -> video.id },
                            contentType = { _, _ -> "video_row" }
                        ) { index, video ->
                            VideoListRow(
                                video = video,
                                onClick = { onVideoClick(video) },
                                onMoreClick = { selectedVideoForAction = video },
                                displayConfig = displayConfig,
                                horizontalMargin = if (metrics.listColumns == 1) metrics.horizontalPadding else 10.dp,
                                modifier = Modifier
                                    .scrollRevealItem(
                                        key = "home_${video.id}",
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
            onNavigateToShare = onShareClick
        )
    }

    if (showClearContinueWatchingDialog) {
        AlertDialog(
            onDismissRequest = { showClearContinueWatchingDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(
                    imageVector = Icons.Default.ClearAll,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.clear_continue_watching_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.clear_continue_watching_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllContinueWatching()
                        showClearContinueWatchingDialog = false
                        Toast.makeText(context, "Continue Watching cleared", Toast.LENGTH_SHORT).show()
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_clear_all_continue_watching_btn")
                ) {
                    Text(stringResource(R.string.clear_all), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearContinueWatchingDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (showVideoRationaleDialog) {
        val videoSpec = remember(context, mediaAccessLevel) {
            PermissionCoordinator.inspect(context).items.first()
        }
        PermissionRationaleDialog(
            permissionTitle = videoSpec.title,
            rationaleDetail = videoSpec.rationaleDetail,
            showSettingsFallback = hasDeclinedMediaPermission,
            onDismiss = { showVideoRationaleDialog = false },
            onContinueRequest = {
                showVideoRationaleDialog = false
                onRequestMediaPermission()
            },
            onOpenSettings = {
                showVideoRationaleDialog = false
                onOpenAppSettings()
            }
        )
    }

    if (showQuickStreamDialog) {
        AddOrEditStreamDialog(
            initialStream = null,
            onDismiss = { showQuickStreamDialog = false },
            onPlayOrSave = { existingId, url, title, groupTitle, userAgent, headersText, isLive, saveToLibrary, playNow ->
                showQuickStreamDialog = false
                viewModel.saveAndPlayNetworkStream(
                    existingId = existingId,
                    url = url,
                    title = title,
                    groupTitle = groupTitle,
                    userAgent = userAgent,
                    headersText = headersText,
                    isLiveHint = isLive,
                    saveToLibrary = saveToLibrary,
                    playImmediately = playNow
                ) { result ->
                    result.fold(
                        onSuccess = { video ->
                            if (playNow) onVideoClick(video)
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: "Unable to open stream", Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onImportPlaylistUrl = { url, userAgent, headersText ->
                showQuickStreamDialog = false
                viewModel.importM3uPlaylistFromUrl(url, userAgent, headersText) { result ->
                    result.fold(
                        onSuccess = { count ->
                            Toast.makeText(context, "Imported $count streams", Toast.LENGTH_SHORT).show()
                            onNavigateToStreams()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: "Playlist import failed", Toast.LENGTH_LONG).show()
                        }
                    )
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 14.dp,
                bottom = 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailingContent != null) {
            Spacer(modifier = Modifier.width(10.dp))
            trailingContent()
        }
    }
}

@Composable
fun StorageOverviewBanner(
    videoCount: Int,
    totalSize: String,
    unfinishedCount: Int,
    isRefreshing: Boolean = false,
    onRefreshClick: () -> Unit = {},
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = LocalReducedMotion.current
    val importInteraction = remember { MutableInteractionSource() }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(emphasized = true),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation(emphasized = true)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(ToWatchGlass.heroBrush())
                .padding(ToWatchGlass.HeroCardPadding)
        ) {
            Column(
                modifier = Modifier.animateContentSize(
                    animationSpec = MotionSpecs.motionSpring(reducedMotion)
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Media Library",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "$videoCount videos indexed • $totalSize total",
                            style = MaterialTheme.typography.bodySmall.merge(
                                TextStyle(fontFeatureSettings = "tnum")
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    val refreshInteraction = remember { MutableInteractionSource() }
                    val refreshHaptic = LocalHapticFeedback.current
                    IconButton(
                        onClick = {
                            refreshHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRefreshClick()
                        },
                        interactionSource = refreshInteraction,
                        modifier = Modifier
                            .size(48.dp)
                            .applePressScale(refreshInteraction, pressedScale = 0.88f)
                            .testTag("home_refresh_button")
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
                            border = ToWatchGlass.optionalCardBorder(),
                            modifier = Modifier.size(ToWatchGlass.ActionCircleSize)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isRefreshing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Refresh Library",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    FilledTonalButton(
                        onClick = onImportClick,
                        interactionSource = importInteraction,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .applePressScale(importInteraction, pressedScale = 0.96f)
                            .testTag("banner_import_btn")
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.open_file), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }

                AnimatedVisibility(
                    visible = unfinishedCount > 0,
                    enter = if (reducedMotion) MotionSpecs.reducedEnter else expandVertically() + fadeIn(tween(180)),
                    exit = if (reducedMotion) MotionSpecs.reducedExit else shrinkVertically() + fadeOut(tween(140))
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = if (isDark) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.surface,
                            shape = CircleShape,
                            border = ToWatchGlass.optionalCardBorder()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.PlayCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (unfinishedCount == 1) "1 video ready to resume" else "$unfinishedCount videos ready to resume",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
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
fun ContinueWatchingCard(
    video: VideoEntity,
    onClick: () -> Unit,
    onRemoveClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val leftText = remember(video.id, video.duration, video.playbackPosition, video.format) {
        val remaining = (video.duration - video.playbackPosition).coerceAtLeast(0L)
        val fmt = com.example.ui.components.formatVideoFormatBadge(video.format)
        "${MediaRepository.formatDuration(remaining)} left" + (fmt?.let { " • $it" } ?: "")
    }

    Card(
        modifier = modifier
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
            .testTag("continue_watching_${video.id}"),
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ToWatchGlass.CarouselThumbnailHeight)
            ) {
                VideoThumbnail(
                    video = video,
                    showDuration = false,
                    showBadges = true,
                    cornerShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    modifier = Modifier.fillMaxSize()
                )

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.58f),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(38.dp)
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "Resume",
                        tint = Color.White,
                        modifier = Modifier
                            .padding(7.dp)
                            .fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(48.dp)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRemoveClick()
                        }
                        .testTag("remove_continue_watching_${video.id}"),
                    contentAlignment = Alignment.TopEnd
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.62f),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.30f)),
                        modifier = Modifier
                            .padding(top = 6.dp, end = 6.dp)
                            .size(26.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.remove_from_continue_watching),
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = leftText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun RecommendationCard(
    video: VideoEntity,
    reasonTag: String = "",
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val metaSubtitle = remember(video.id, video.duration, video.format, video.fileSize) {
        val durText = if (video.duration > 0) MediaRepository.formatDuration(video.duration) else null
        val fmtText = com.example.ui.components.formatVideoFormatBadge(video.format)
        val sizeText = MediaRepository.formatBytes(video.fileSize)
        listOfNotNull(durText, fmtText, sizeText).joinToString(" • ")
    }

    Card(
        modifier = modifier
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
            .testTag("recommended_${video.id}"),
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ToWatchGlass.CarouselThumbnailHeight)
            ) {
                VideoThumbnail(
                    video = video,
                    showDuration = false,
                    showBadges = true,
                    cornerShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = metaSubtitle,
                    style = MaterialTheme.typography.labelSmall.merge(
                        TextStyle(fontFeatureSettings = "tnum")
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (reasonTag.isNotBlank()) {
                    Spacer(modifier = Modifier.height(7.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                        modifier = Modifier.testTag("recommended_reason_${video.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = reasonTag,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

