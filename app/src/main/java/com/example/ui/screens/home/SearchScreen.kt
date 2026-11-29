package com.example.ui.screens.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.example.ui.theme.ScrollToTopPill
import com.example.ui.theme.ToWatchCompactTopBar
import com.example.ui.theme.ToWatchExpressiveBackButton
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.elasticOverscrollContainer
import com.example.ui.theme.rememberRevealedKeyRegistry
import com.example.ui.theme.scrollRevealItem
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: ToWatchViewModel,
    onBack: () -> Unit,
    onVideoClick: (VideoEntity) -> Unit,
    onNavigateToShare: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val reducedMotion = LocalReducedMotion.current
    val dockBottomPadding = LocalDockBottomPadding.current
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val displayConfig = remember(preferences) { VideoDisplayConfig.fromPreferences(preferences) }
    val rawVideos by viewModel.rawVideos.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var selectedVideoForAction by remember { mutableStateOf<VideoEntity?>(null) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val revealedKeys = rememberRevealedKeyRegistry()
    val isScrolled by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 12 }
    }
    val showScrollToTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex >= 4 }
    }

    LaunchedEffect(Unit) {
        delay(120L)
        runCatching { focusRequester.requestFocus() }
    }

    val searchResults = remember(rawVideos, query) {
        if (query.isBlank()) emptyList()
        else {
            val q = query.trim().lowercase()
            rawVideos.filter {
                it.title.lowercase().contains(q) ||
                it.filename.lowercase().contains(q) ||
                it.folderName.lowercase().contains(q) ||
                it.category.lowercase().contains(q) ||
                it.format.lowercase().contains(q)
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
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = ToWatchGlass.optionalCardBorder(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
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
                                    if (query.isEmpty()) {
                                        Text(
                                            text = "Search title, folder, format...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = query,
                                        onValueChange = { query = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester)
                                            .testTag("search_screen_input"),
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() })
                                    )
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        ToWatchExpressiveBackButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("search_back_btn")
                        )
                    },
                    actions = {
                        AnimatedVisibility(
                            visible = query.isNotEmpty(),
                            enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(140)) + scaleIn(initialScale = 0.8f),
                            exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(110)) + scaleOut(targetScale = 0.8f)
                        ) {
                            IconButton(
                                onClick = { query = "" },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(21.dp))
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
                val searchState = when {
                    query.isBlank() -> 0
                    searchResults.isEmpty() -> 1
                    else -> 2
                }
                AnimatedContent(
                    targetState = searchState,
                    transitionSpec = {
                        if (reducedMotion) {
                            MotionSpecs.reducedEnter togetherWith MotionSpecs.reducedExit
                        } else {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(130))
                        }
                    },
                    label = "search_results_state"
                ) { state ->
                    when (state) {
                        0 -> {
                            MinimalEmptyState(
                                icon = Icons.Default.Search,
                                title = "Search Your Library",
                                subtitle = "Find videos instantly by title, folder, category, or file format."
                            )
                        }
                        1 -> {
                            MinimalEmptyState(
                                icon = Icons.Default.SearchOff,
                                title = "No Results Found",
                                subtitle = "No videos matching \"$query\".",
                                actionLabel = "Clear Search",
                                onActionClick = { query = "" }
                            )
                        }
                        else -> {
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
                                    top = 8.dp,
                                    bottom = dockBottomPadding
                                ),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                item(
                                    key = "search_results_count",
                                    contentType = "results_count",
                                    span = { GridItemSpan(cols) }
                                ) {
                                    Text(
                                        text = "${searchResults.size} results found",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(
                                            horizontal = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                            vertical = 4.dp
                                        )
                                    )
                                }

                                itemsIndexed(
                                    items = searchResults,
                                    key = { _, video -> video.id },
                                    contentType = { _, _ -> "video_row" }
                                ) { index, video ->
                                    VideoListRow(
                                        video = video,
                                        onClick = { onVideoClick(video) },
                                        onMoreClick = { selectedVideoForAction = video },
                                        displayConfig = displayConfig,
                                        horizontalMargin = if (cols > 1) 0.dp else metrics.horizontalPadding,
                                        modifier = Modifier
                                            .scrollRevealItem(
                                                key = "search_${video.id}",
                                                index = index,
                                                registry = revealedKeys
                                            )
                                            .then(if (reducedMotion) Modifier else Modifier.animateItem())
                                    )
                                }
                            }
                        }
                    }
                }

                ScrollToTopPill(
                    visible = showScrollToTop && searchResults.isNotEmpty(),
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
