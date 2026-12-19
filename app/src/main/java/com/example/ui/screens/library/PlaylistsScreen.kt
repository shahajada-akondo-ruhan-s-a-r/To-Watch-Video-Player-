package com.example.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.database.entities.PlaylistEntity
import com.example.data.database.entities.VideoEntity
import com.example.ui.components.MinimalEmptyState
import com.example.ui.components.VideoDisplayConfig
import com.example.ui.components.VideoListRow
import com.example.ui.components.VideoOptionsBottomSheet
import com.example.ui.theme.AdaptiveContainer
import com.example.ui.theme.CenteredResponsiveWrapper
import com.example.ui.theme.LocalDockBottomPadding
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.ScrollToTopPill
import com.example.ui.theme.ToWatchCompactTopBar
import com.example.ui.theme.ToWatchExpressiveBackButton
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.ToWatchTonalIconBadge
import com.example.ui.theme.applePressScale
import com.example.ui.theme.elasticOverscrollContainer
import com.example.ui.theme.rememberRevealedKeyRegistry
import com.example.ui.theme.scrollRevealItem
import com.example.ui.theme.tvFocusHighlight
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(
    viewModel: ToWatchViewModel,
    onBack: () -> Unit,
    onPlaylistClick: (Long, String) -> Unit,
    onVideoClick: (VideoEntity) -> Unit = {},
    onNavigateToShare: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val displayConfig = remember(preferences) { VideoDisplayConfig.fromPreferences(preferences) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var playlistNameToCreate by remember { mutableStateOf("") }
    var playlistDescToCreate by remember { mutableStateOf("") }
    var playlistToDelete by remember { mutableStateOf<PlaylistEntity?>(null) }
    var selectedSplitPlaylistId by remember { mutableStateOf<Long?>(null) }
    var splitVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }

    LaunchedEffect(playlists) {
        if (playlists.isNotEmpty() && playlists.none { it.id == selectedSplitPlaylistId }) {
            selectedSplitPlaylistId = playlists.first().id
        } else if (playlists.isEmpty()) {
            selectedSplitPlaylistId = null
        }
    }

    val gridState = rememberLazyGridState()
    val revealedKeys = rememberRevealedKeyRegistry()
    val isScrolled by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 12 }
    }
    val showScrollToTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex >= 4 }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                ToWatchCompactTopBar(
                    title = {
                        Text(
                            text = "Playlists (${playlists.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        ToWatchExpressiveBackButton(onClick = onBack)
                    }
                )
                ToWatchGlass.ScrollReactiveDivider(isScrolled = isScrolled)
            }
        },
        floatingActionButton = {
            val fabInteraction = remember { MutableInteractionSource() }
            FloatingActionButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showCreateDialog = true
                },
                interactionSource = fabInteraction,
                shape = ToWatchGlass.SquircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .size(ToWatchGlass.FloatingActionButtonSize)
                    .navigationBarsPadding()
                    .applePressScale(fabInteraction, pressedScale = 0.92f)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create Playlist")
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
                val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = playlists.isEmpty(),
                    transitionSpec = {
                        if (reducedMotion) {
                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                        } else {
                            (fadeIn(tween(200)) + scaleIn(initialScale = 0.985f, animationSpec = MotionSpecs.CupertinoFloatSpring)) togetherWith
                                fadeOut(tween(140))
                        }
                    },
                    label = "playlists_empty_switch"
                ) { isEmpty ->
                    if (isEmpty) {
                        MinimalEmptyState(
                            icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                            title = "No Playlists Created",
                            subtitle = "Create custom video collections for movies, tutorials, or music.",
                            actionLabel = "Create Playlist",
                            onActionClick = { showCreateDialog = true }
                        )
                    } else if (metrics.supportsSplitPane) {
                        val activePlaylist = playlists.firstOrNull { it.id == selectedSplitPlaylistId } ?: playlists.first()
                        val splitVideos by viewModel.getVideosForPlaylist(activePlaylist.id)
                            .collectAsStateWithLifecycle(initialValue = emptyList())
                        Row(modifier = Modifier.fillMaxSize()) {
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Fixed(1),
                                modifier = Modifier
                                    .width(if (metrics.isTv) 350.dp else 320.dp)
                                    .fillMaxHeight()
                                    .elasticOverscrollContainer(isVertical = true),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = 14.dp,
                                    top = 12.dp,
                                    bottom = 92.dp + navBottom
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                itemsIndexed(
                                    items = playlists,
                                    key = { _, playlist -> playlist.id },
                                    contentType = { _, _ -> "playlist_card" }
                                ) { index, playlist ->
                                    val isSelected = playlist.id == activePlaylist.id
                                    val cardInteraction = remember { MutableInteractionSource() }
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .tvFocusHighlight(shape = ToWatchGlass.CardShape)
                                            .applePressScale(cardInteraction, pressedScale = 0.978f)
                                            .clip(ToWatchGlass.CardShape)
                                            .clickable(
                                                interactionSource = cardInteraction,
                                                indication = androidx.compose.material3.ripple()
                                            ) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                selectedSplitPlaylistId = playlist.id
                                            },
                                        shape = ToWatchGlass.CardShape,
                                        colors = ToWatchGlass.cardColors(emphasized = isSelected),
                                        border = ToWatchGlass.optionalCardBorder(selected = isSelected),
                                        elevation = ToWatchGlass.cardElevation()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ToWatchTonalIconBadge(
                                                icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                                                size = 44.dp,
                                                iconSize = 22.dp
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = playlist.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (playlist.description.isNotBlank()) {
                                                    Text(
                                                        text = playlist.description,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { playlistToDelete = playlist },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.DeleteOutline,
                                                    contentDescription = "Delete playlist",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            VerticalDivider(
                                thickness = 0.8.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = metrics.horizontalPadding, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activePlaylist.name,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${splitVideos.size} videos",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (splitVideos.isNotEmpty()) {
                                        FilledTonalButton(
                                            onClick = {
                                                viewModel.playQueue(splitVideos, 0)
                                                onVideoClick(splitVideos.first())
                                            },
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .tvFocusHighlight(shape = RoundedCornerShape(24.dp))
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Play All")
                                        }
                                    }
                                }
                                if (splitVideos.isEmpty()) {
                                    MinimalEmptyState(
                                        icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                                        title = "Playlist is Empty",
                                        subtitle = "Add videos from any list menu to build this playlist."
                                    )
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(if (metrics.isTv) 2 else 1),
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .elasticOverscrollContainer(isVertical = true),
                                        contentPadding = PaddingValues(
                                            start = metrics.horizontalPadding,
                                            end = metrics.horizontalPadding,
                                            top = 4.dp,
                                            bottom = 92.dp + navBottom
                                        ),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        itemsIndexed(
                                            items = splitVideos,
                                            key = { _, video -> video.id },
                                            contentType = { _, _ -> "split_pl_video" }
                                        ) { _, video ->
                                            VideoListRow(
                                                video = video,
                                                onClick = { onVideoClick(video) },
                                                onMoreClick = { splitVideoForAction = video },
                                                displayConfig = displayConfig,
                                                horizontalMargin = 0.dp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(metrics.folderColumns),
                            modifier = Modifier
                                .fillMaxSize()
                                .elasticOverscrollContainer(isVertical = true),
                            contentPadding = PaddingValues(
                                start = metrics.horizontalPadding,
                                end = metrics.horizontalPadding,
                                top = 12.dp,
                                bottom = 92.dp + navBottom
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(
                                items = playlists,
                                key = { _, playlist -> playlist.id },
                                contentType = { _, _ -> "playlist_card" }
                            ) { index, playlist ->
                                val cardInteraction = remember { MutableInteractionSource() }
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusHighlight(shape = ToWatchGlass.CardShape)
                                        .scrollRevealItem(
                                            key = "pl_${playlist.id}",
                                            index = index,
                                            registry = revealedKeys
                                        )
                                        .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                        .applePressScale(cardInteraction, pressedScale = 0.978f)
                                        .clip(ToWatchGlass.CardShape)
                                        .clickable(
                                            interactionSource = cardInteraction,
                                            indication = androidx.compose.material3.ripple()
                                        ) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onPlaylistClick(playlist.id, playlist.name)
                                        },
                                shape = ToWatchGlass.CardShape,
                                colors = ToWatchGlass.cardColors(),
                                border = ToWatchGlass.optionalCardBorder(),
                                elevation = ToWatchGlass.cardElevation()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(ToWatchGlass.CardPadding),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ToWatchTonalIconBadge(
                                        icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                                        size = ToWatchGlass.BadgeSize,
                                        iconSize = ToWatchGlass.BadgeIconSize,
                                        shape = CircleShape,
                                        onTonalCard = true
                                    )

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = playlist.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (playlist.description.isNotBlank()) {
                                            Text(
                                                text = playlist.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = { playlistToDelete = playlist },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Delete Playlist",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }

                ScrollToTopPill(
                    visible = showScrollToTop && playlists.isNotEmpty(),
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
                        .padding(end = 16.dp, bottom = 92.dp + navBottom)
                )
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("New Playlist") },
            text = {
                Column {
                    OutlinedTextField(
                        value = playlistNameToCreate,
                        onValueChange = { playlistNameToCreate = it },
                        label = { Text("Playlist Name") },
                        singleLine = true,
                        shape = ToWatchGlass.InputShape,
                        colors = ToWatchGlass.textFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = playlistDescToCreate,
                        onValueChange = { playlistDescToCreate = it },
                        label = { Text("Description (Optional)") },
                        singleLine = true,
                        shape = ToWatchGlass.InputShape,
                        colors = ToWatchGlass.textFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (playlistNameToCreate.isNotBlank()) {
                            viewModel.createPlaylist(playlistNameToCreate.trim(), playlistDescToCreate.trim())
                            showCreateDialog = false
                            playlistNameToCreate = ""
                            playlistDescToCreate = ""
                        }
                    },
                    enabled = playlistNameToCreate.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCreateDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    playlistToDelete?.let { pl ->
        AlertDialog(
            onDismissRequest = { playlistToDelete = null },
            shape = ToWatchGlass.DialogShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Delete Playlist") },
            text = { Text("Are you sure you want to delete playlist '${pl.name}'?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deletePlaylist(pl)
                        playlistToDelete = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { playlistToDelete = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    splitVideoForAction?.let { video ->
        VideoOptionsBottomSheet(
            video = video,
            viewModel = viewModel,
            onDismiss = { splitVideoForAction = null },
            onPlay = { onVideoClick(video) },
            onNavigateToShare = onNavigateToShare
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    playlistName: String,
    viewModel: ToWatchViewModel,
    onBack: () -> Unit,
    onVideoClick: (VideoEntity) -> Unit,
    onNavigateToShare: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }
    val reducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val displayConfig = remember(preferences) { VideoDisplayConfig.fromPreferences(preferences) }
    val dockBottomPadding = LocalDockBottomPadding.current
    val playlistVideos by viewModel.getVideosForPlaylist(playlistId).collectAsStateWithLifecycle(initialValue = emptyList())
    var selectedVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }

    val gridState = rememberLazyGridState()
    val revealedKeys = rememberRevealedKeyRegistry()
    val isScrolled by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 12 }
    }
    val showScrollToTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex >= 4 }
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
                                text = playlistName,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${playlistVideos.size} videos",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        ToWatchExpressiveBackButton(onClick = onBack)
                    },
                    actions = {
                        if (playlistVideos.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = {
                                    viewModel.playQueue(playlistVideos, 0)
                                    onVideoClick(playlistVideos[0])
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Play All", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                )
                ToWatchGlass.ScrollReactiveDivider(isScrolled = isScrolled)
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
                    targetState = playlistVideos.isEmpty(),
                    transitionSpec = {
                        if (reducedMotion) {
                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                        } else {
                            (fadeIn(tween(200)) + scaleIn(initialScale = 0.985f, animationSpec = MotionSpecs.CupertinoFloatSpring)) togetherWith
                                fadeOut(tween(140))
                        }
                    },
                    label = "playlist_detail_empty_switch"
                ) { isEmpty ->
                    if (isEmpty) {
                        MinimalEmptyState(
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            title = "Playlist Is Empty",
                            subtitle = "Add videos using the 'Add to Playlist' option on any video."
                        )
                    } else {
                        val cols = metrics.listColumns
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(cols),
                            modifier = Modifier
                                .fillMaxSize()
                                .elasticOverscrollContainer(isVertical = true),
                            contentPadding = PaddingValues(
                                start = if (cols > 1) metrics.horizontalPadding else 0.dp,
                                end = if (cols > 1) metrics.horizontalPadding else 0.dp,
                                top = 6.dp,
                                bottom = dockBottomPadding
                            ),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(if (cols > 1) 8.dp else 0.dp)
                        ) {
                            itemsIndexed(
                                items = playlistVideos,
                                key = { _, video -> video.id },
                                contentType = { _, _ -> "video_row" }
                            ) { index, video ->
                                VideoListRow(
                                    video = video,
                                    onClick = {
                                        viewModel.playQueue(playlistVideos, playlistVideos.indexOf(video))
                                        onVideoClick(video)
                                    },
                                    onMoreClick = { selectedVideoForAction = video },
                                    displayConfig = displayConfig,
                                    horizontalMargin = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                    verticalMargin = if (cols > 1) 0.dp else 3.dp,
                                    modifier = Modifier
                                        .scrollRevealItem(
                                            key = "pldet_${playlistId}_${video.id}",
                                            index = index,
                                            registry = revealedKeys
                                        )
                                        .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                )
                            }
                        }
                    }
                }

                ScrollToTopPill(
                    visible = showScrollToTop && playlistVideos.isNotEmpty(),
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
            onPlay = {
                viewModel.playQueue(playlistVideos, playlistVideos.indexOf(video))
                onVideoClick(video)
            },
            onNavigateToShare = onNavigateToShare,
            onRemoveFromPlaylist = { viewModel.removeVideoFromPlaylist(playlistId, video.id) }
        )
    }
}
