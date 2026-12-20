package com.example.ui.screens.streams

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.database.entities.NetworkStreamEntity
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.player.EpgNowNextResolver
import com.example.player.EpgNowNextSummary
import com.example.player.ParsedEpgProgramme
import com.example.player.StreamHealthResult
import com.example.player.StreamHealthStatus
import com.example.player.StreamProtocol
import com.example.ui.components.MinimalEmptyState
import com.example.ui.theme.AdaptiveContainer
import com.example.ui.theme.AppWidthClass
import com.example.ui.theme.CenteredResponsiveWrapper
import com.example.ui.theme.LocalDeviceProfile
import com.example.ui.theme.ToWatchCompactTopBar
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.tvFocusHighlight
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkStreamsScreen(
    viewModel: ToWatchViewModel,
    onBack: () -> Unit,
    onVideoClick: (VideoEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val deviceProfile = LocalDeviceProfile.current
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val streams by viewModel.networkStreams.collectAsStateWithLifecycle()
    val streamPlaylists by viewModel.streamPlaylists.collectAsStateWithLifecycle()
    val epgEntries by viewModel.epgEntries.collectAsStateWithLifecycle()
    val streamLogoUrls by viewModel.streamLogoUrls.collectAsStateWithLifecycle()
    val healthMap by viewModel.streamHealthMap.collectAsStateWithLifecycle()
    val isTestingHealth by viewModel.isTestingStreamHealth.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showPlaylistManager by remember { mutableStateOf(false) }
    var editingStream by remember { mutableStateOf<NetworkStreamEntity?>(null) }
    var epgSheetStream by remember { mutableStateOf<NetworkStreamEntity?>(null) }
    var showCleanDeadDialog by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    BackHandler {
        if (isSelectionMode) {
            isSelectionMode = false
            selectedIds = emptySet()
        } else {
            onBack()
        }
    }

    val m3uFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        isImporting = true
        scope.launch {
            val contentResult = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("Could not read selected file.")
                }
            }
            contentResult.fold(
                onSuccess = { text ->
                    viewModel.importM3uPlaylistFromContent(text) { result ->
                        isImporting = false
                        result.fold(
                            onSuccess = { count ->
                                Toast.makeText(context, context.getString(R.string.imported_streams_toast, count), Toast.LENGTH_SHORT).show()
                            },
                            onFailure = { err ->
                                Toast.makeText(context, err.message ?: context.getString(R.string.import_failed), Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                },
                onFailure = { err ->
                    isImporting = false
                    Toast.makeText(context, err.message ?: context.getString(R.string.import_failed), Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    val dynamicGroups = remember(streams) {
        streams.mapNotNull { it.groupTitle?.trim()?.takeIf { g -> g.isNotEmpty() } }
            .distinct()
            .sorted()
    }

    val filters = remember(dynamicGroups) {
        listOf("All", "Favorites", "Pinned", "Live") + dynamicGroups
    }

    val streamCountsByPlaylist = remember(streams) {
        streams.filter { !it.playlistId.isNullOrBlank() }
            .groupingBy { it.playlistId!! }
            .eachCount()
    }

    val epgByChannel = remember(epgEntries) {
        epgEntries.groupBy { it.channelId.lowercase() }
    }

    val lastStream = remember(preferences.lastStreamId, streams) {
        if (preferences.lastStreamId.isBlank()) null
        else streams.firstOrNull { it.id == preferences.lastStreamId }
    }

    val deadStreamIds = remember(healthMap, streams) {
        val validIds = streams.map { it.id }.toSet()
        healthMap.entries
            .filter { it.key in validIds && it.value.status == StreamHealthStatus.UNREACHABLE }
            .map { it.key }
    }

    val filteredStreams = remember(streams, selectedFilter, selectedPlaylistId, searchQuery) {
        val q = searchQuery.trim().lowercase()
        streams.filter { stream ->
            val matchesPlaylist = selectedPlaylistId == null || stream.playlistId == selectedPlaylistId
            val matchesFilter = when (selectedFilter) {
                "All" -> true
                "Favorites" -> stream.isFavorite
                "Pinned" -> stream.isPinned
                "Live" -> stream.isLive
                else -> stream.groupTitle?.equals(selectedFilter, ignoreCase = true) == true
            }
            val matchesSearch = q.isEmpty() ||
                stream.title.lowercase().contains(q) ||
                stream.url.lowercase().contains(q) ||
                stream.groupTitle?.lowercase()?.contains(q) == true
            matchesPlaylist && matchesFilter && matchesSearch
        }
    }

    val labelAll = stringResource(R.string.all_label)
    val labelFavorites = stringResource(R.string.nav_favorites)
    val labelPinned = stringResource(R.string.pinned_label)
    val labelLive = stringResource(R.string.live_label)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ToWatchCompactTopBar(
                title = {
                    Text(
                        text = stringResource(R.string.network_streams),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .tvFocusHighlight(shape = CircleShape)
                            .testTag("streams_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (streams.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                if (isTestingHealth) {
                                    viewModel.cancelStreamHealthCheck()
                                } else {
                                    viewModel.testStreamsHealth(filteredStreams.ifEmpty { streams })
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("streams_health_check_btn")
                        ) {
                            if (isTestingHealth) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.NetworkCheck,
                                    contentDescription = stringResource(R.string.test_stream_health)
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.setCompactTvGridStreams(!preferences.compactTvGridStreams) },
                            modifier = Modifier
                                .size(48.dp)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("streams_grid_mode_btn")
                        ) {
                            Icon(
                                imageVector = if (preferences.compactTvGridStreams) {
                                    Icons.AutoMirrored.Filled.ViewList
                                } else {
                                    Icons.Default.GridView
                                },
                                contentDescription = stringResource(R.string.compact_tv_grid)
                            )
                        }
                        IconButton(
                            onClick = {
                                isSelectionMode = !isSelectionMode
                                if (!isSelectionMode) selectedIds = emptySet()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("streams_select_mode_btn")
                        ) {
                            Icon(
                                imageVector = if (isSelectionMode) Icons.Default.Close else Icons.Default.Checklist,
                                contentDescription = if (isSelectionMode) stringResource(R.string.close) else stringResource(R.string.select_label),
                                tint = if (isSelectionMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    IconButton(
                        onClick = { showPlaylistManager = true },
                        modifier = Modifier
                            .size(48.dp)
                            .tvFocusHighlight(shape = CircleShape)
                            .testTag("streams_manage_playlists_btn")
                    ) {
                        Icon(Icons.Default.LiveTv, contentDescription = stringResource(R.string.manage_playlists))
                    }
                    IconButton(
                        onClick = {
                            m3uFilePicker.launch(
                                arrayOf(
                                    "audio/x-mpegurl",
                                    "application/vnd.apple.mpegurl",
                                    "application/x-mpegURL",
                                    "text/plain",
                                    "*/*"
                                )
                            )
                        },
                        enabled = !isImporting,
                        modifier = Modifier
                            .size(48.dp)
                            .tvFocusHighlight(shape = CircleShape)
                            .testTag("streams_import_m3u_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = stringResource(R.string.import_m3u))
                    }
                    IconButton(
                        onClick = {
                            editingStream = null
                            showAddDialog = true
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .tvFocusHighlight(shape = CircleShape)
                            .testTag("streams_add_url_btn")
                    ) {
                        Icon(Icons.Default.AddLink, contentDescription = stringResource(R.string.add_stream))
                    }
                }
            )
        },
        bottomBar = {
            if (isSelectionMode) {
                Surface(
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().testTag("streams_batch_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                selectedIds = if (selectedIds.size == filteredStreams.size) {
                                    emptySet()
                                } else {
                                    filteredStreams.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("streams_batch_select_all")
                        ) {
                            Text(if (selectedIds.size == filteredStreams.size) stringResource(R.string.none_label) else "$labelAll (${selectedIds.size})")
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    val targets = selectedIds.toList()
                                    if (targets.isNotEmpty()) {
                                        viewModel.setStreamsFavoriteBatch(targets, true) {
                                            isSelectionMode = false
                                            selectedIds = emptySet()
                                        }
                                    }
                                },
                                enabled = selectedIds.isNotEmpty(),
                                modifier = Modifier.size(48.dp).testTag("streams_batch_fav")
                            ) {
                                Icon(Icons.Default.Favorite, contentDescription = labelFavorites)
                            }
                            IconButton(
                                onClick = {
                                    val targets = selectedIds.toList()
                                    if (targets.isNotEmpty()) {
                                        viewModel.setStreamsPinnedBatch(targets, true) {
                                            isSelectionMode = false
                                            selectedIds = emptySet()
                                        }
                                    }
                                },
                                enabled = selectedIds.isNotEmpty(),
                                modifier = Modifier.size(48.dp).testTag("streams_batch_pin")
                            ) {
                                Icon(Icons.Default.PushPin, contentDescription = labelPinned)
                            }
                            IconButton(
                                onClick = {
                                    val targets = selectedIds.toList()
                                    if (targets.isNotEmpty()) {
                                        viewModel.deleteStreamsBatch(targets) {
                                            isSelectionMode = false
                                            selectedIds = emptySet()
                                        }
                                    }
                                },
                                enabled = selectedIds.isNotEmpty(),
                                modifier = Modifier.size(48.dp).testTag("streams_batch_delete")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete_label), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (!isSelectionMode) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingStream = null
                        showAddDialog = true
                    },
                    icon = { Icon(Icons.Default.AddLink, contentDescription = null) },
                    text = { Text(stringResource(R.string.add_stream)) },
                    modifier = Modifier
                        .tvFocusHighlight(shape = RoundedCornerShape(16.dp))
                        .testTag("streams_add_fab")
                )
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
                Column(modifier = Modifier.fillMaxSize()) {
                    if (isImporting || isTestingHealth) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    // Search bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.search_streams_hint)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .tvFocusHighlight(shape = RoundedCornerShape(16.dp))
                            .testTag("streams_search_input")
                    )

                    // Resume Last Channel banner + Dead-Link Cleanup + Auto-Reconnect quick row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        lastStream?.let { ch ->
                            AssistChip(
                                onClick = {
                                    val idx = streams.indexOfFirst { it.id == ch.id }.coerceAtLeast(0)
                                    viewModel.playStreamQueue(streams, idx) { video -> onVideoClick(video) }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(R.string.resume_last_channel, ch.title),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                                    .testTag("streams_resume_last_btn")
                            )
                        }
                        FilterChip(
                            selected = preferences.autoReconnectStream,
                            onClick = { viewModel.setAutoReconnectStream(!preferences.autoReconnectStream) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(stringResource(R.string.auto_reconnect_label), maxLines = 1) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                                .testTag("streams_auto_reconnect_chip")
                        )
                        if (deadStreamIds.isNotEmpty()) {
                            AssistChip(
                                onClick = { showCleanDeadDialog = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.DeleteSweep,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(R.string.clean_dead_links, deadStreamIds.size),
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                                    .testTag("streams_clean_dead_btn")
                            )
                        }
                    }

                    // Named IPTV playlist filter chips (when playlists exist)
                    if (streamPlaylists.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedPlaylistId == null,
                                onClick = { selectedPlaylistId = null },
                                label = { Text(stringResource(R.string.all_playlists), maxLines = 1) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                                    .testTag("streams_playlist_chip_all")
                            )
                            streamPlaylists.forEach { pl ->
                                FilterChip(
                                    selected = selectedPlaylistId == pl.id,
                                    onClick = { selectedPlaylistId = pl.id },
                                    label = { Text(pl.name, maxLines = 1) },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                                        .testTag("streams_playlist_chip_${pl.id}")
                                )
                            }
                        }
                    }

                    // Filter chips row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        filters.forEach { key ->
                            val chipLabel = when (key) {
                                "All" -> labelAll
                                "Favorites" -> labelFavorites
                                "Pinned" -> labelPinned
                                "Live" -> labelLive
                                else -> key
                            }
                            FilterChip(
                                selected = selectedFilter == key,
                                onClick = { selectedFilter = key },
                                label = { Text(chipLabel, maxLines = 1) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                                    .testTag("streams_filter_${key.lowercase().replace(' ', '_')}")
                            )
                        }
                    }

                    if (filteredStreams.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MinimalEmptyState(
                                icon = Icons.Default.WifiTethering,
                                title = if (streams.isEmpty()) stringResource(R.string.no_streams_yet) else stringResource(R.string.no_matching_streams),
                                subtitle = if (streams.isEmpty()) {
                                    stringResource(R.string.no_streams_subtitle)
                                } else {
                                    stringResource(R.string.try_different_filter)
                                },
                                actionLabel = if (streams.isEmpty()) stringResource(R.string.add_stream) else null,
                                onActionClick = if (streams.isEmpty()) {
                                    {
                                        editingStream = null
                                        showAddDialog = true
                                    }
                                } else null
                            )
                        }
                    } else {
                        val isCompactGrid = preferences.compactTvGridStreams
                        val columns = when {
                            isCompactGrid && (deviceProfile.isTvDevice || metrics.supportsSplitPane || metrics.widthClass != AppWidthClass.COMPACT) -> 4
                            isCompactGrid -> 2
                            deviceProfile.isTvDevice -> 3
                            metrics.supportsSplitPane || metrics.widthClass != AppWidthClass.COMPACT -> 2
                            else -> 1
                        }
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 96.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(if (isCompactGrid) 10.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(if (isCompactGrid) 10.dp else 10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("streams_grid")
                        ) {
                            itemsIndexed(
                                items = filteredStreams,
                                key = { _, item -> item.id },
                                contentType = { _, _ -> if (isCompactGrid) "stream_compact" else "network_stream_card" }
                            ) { idx, stream ->
                                val epgSummary = remember(stream.epgChannelId, epgByChannel) {
                                    val chId = stream.epgChannelId?.lowercase()?.takeIf { it.isNotBlank() }
                                        ?: return@remember EpgNowNextSummary(null, null, emptyList(), 0f)
                                    val rows = epgByChannel[chId] ?: return@remember EpgNowNextSummary(null, null, emptyList(), 0f)
                                    val parsed = rows.map {
                                        ParsedEpgProgramme(it.channelId, it.title, it.description, it.startMs, it.stopMs)
                                    }
                                    EpgNowNextResolver.resolve(parsed, System.currentTimeMillis())
                                }
                                NetworkStreamCard(
                                    stream = stream,
                                    logoUrl = streamLogoUrls[stream.url],
                                    healthResult = healthMap[stream.id],
                                    isCompactGrid = isCompactGrid,
                                    isSelectionMode = isSelectionMode,
                                    isSelected = selectedIds.contains(stream.id),
                                    epgSummary = epgSummary,
                                    onPlay = {
                                        if (isSelectionMode) {
                                            selectedIds = if (selectedIds.contains(stream.id)) {
                                                selectedIds - stream.id
                                            } else {
                                                selectedIds + stream.id
                                            }
                                        } else {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.playStreamQueue(filteredStreams, idx) { video ->
                                                onVideoClick(video)
                                            }
                                        }
                                    },
                                    onOpenEpg = { epgSheetStream = stream },
                                    onToggleFavorite = { viewModel.toggleNetworkStreamFavorite(stream) },
                                    onTogglePin = { viewModel.toggleNetworkStreamPinned(stream) },
                                    onEdit = {
                                        editingStream = stream
                                        showAddDialog = true
                                    },
                                    onCopyUrl = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("Stream URL", stream.url))
                                        Toast.makeText(context, context.getString(R.string.stream_url_copied), Toast.LENGTH_SHORT).show()
                                    },
                                    onDelete = { viewModel.deleteNetworkStream(stream) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    epgSheetStream?.let { stream ->
        val summary = remember(stream.epgChannelId, epgByChannel) {
            val chId = stream.epgChannelId?.lowercase()?.takeIf { it.isNotBlank() }
                ?: return@remember EpgNowNextSummary(null, null, emptyList(), 0f)
            val rows = epgByChannel[chId] ?: return@remember EpgNowNextSummary(null, null, emptyList(), 0f)
            val parsed = rows.map {
                ParsedEpgProgramme(it.channelId, it.title, it.description, it.startMs, it.stopMs)
            }
            EpgNowNextResolver.resolve(parsed, System.currentTimeMillis())
        }
        EpgProgramGuideSheet(
            stream = stream,
            summary = summary,
            onWatchNow = {
                val idx = streams.indexOfFirst { it.id == stream.id }.coerceAtLeast(0)
                viewModel.playStreamQueue(streams, idx) { video -> onVideoClick(video) }
            },
            onDismiss = { epgSheetStream = null }
        )
    }

    if (showCleanDeadDialog) {
        AlertDialog(
            onDismissRequest = { showCleanDeadDialog = false },
            title = { Text(stringResource(R.string.clean_dead_links_title)) },
            text = { Text(stringResource(R.string.clean_dead_links_message, deadStreamIds.size)) },
            confirmButton = {
                Button(
                    onClick = {
                        showCleanDeadDialog = false
                        val targets = deadStreamIds.toList()
                        viewModel.deleteStreamsBatch(targets) {
                            viewModel.clearStreamHealthResults()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("streams_confirm_clean_dead_btn")
                ) {
                    Text(stringResource(R.string.delete_label))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCleanDeadDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showAddDialog) {
        AddOrEditStreamDialog(
            initialStream = editingStream,
            onDismiss = {
                showAddDialog = false
                editingStream = null
            },
            onPlayOrSave = { existingId, url, title, groupTitle, userAgent, headersText, isLive, saveToLibrary, playNow ->
                showAddDialog = false
                editingStream = null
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
                            Toast.makeText(context, err.message ?: context.getString(R.string.import_failed), Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onImportPlaylistUrl = { url, userAgent, headersText ->
                showAddDialog = false
                editingStream = null
                isImporting = true
                viewModel.importM3uPlaylistFromUrl(
                    playlistUrl = url,
                    userAgent = userAgent,
                    headersText = headersText
                ) { result ->
                    isImporting = false
                    result.fold(
                        onSuccess = { count ->
                            Toast.makeText(context, context.getString(R.string.imported_streams_toast, count), Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: context.getString(R.string.import_failed), Toast.LENGTH_LONG).show()
                        }
                    )
                }
            }
        )
    }

    if (showPlaylistManager) {
        StreamPlaylistManagerDialog(
            playlists = streamPlaylists,
            streamCountsByPlaylist = streamCountsByPlaylist,
            isBusy = isImporting,
            onAddPlaylistUrl = { name, m3uUrl, epgUrl ->
                isImporting = true
                viewModel.importM3uPlaylistFromUrl(
                    playlistUrl = m3uUrl,
                    playlistName = name,
                    epgUrl = epgUrl
                ) { res ->
                    isImporting = false
                    res.fold(
                        onSuccess = { count ->
                            Toast.makeText(context, context.getString(R.string.imported_streams_toast, count), Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: context.getString(R.string.import_failed), Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onRefreshPlaylist = { pl ->
                isImporting = true
                viewModel.refreshStreamPlaylist(pl) { res ->
                    isImporting = false
                    res.fold(
                        onSuccess = { count ->
                            Toast.makeText(context, context.getString(R.string.imported_streams_toast, count), Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: context.getString(R.string.import_failed), Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onRefreshEpg = { pl ->
                isImporting = true
                viewModel.refreshEpgForPlaylist(pl) { res ->
                    isImporting = false
                    res.fold(
                        onSuccess = { count ->
                            Toast.makeText(context, "EPG: $count", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: context.getString(R.string.import_failed), Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onDeletePlaylist = { pl ->
                if (selectedPlaylistId == pl.id) selectedPlaylistId = null
                viewModel.deleteStreamPlaylist(pl.id) {}
            },
            onDismiss = { showPlaylistManager = false }
        )
    }
}

@Composable
private fun ChannelLogoBadge(
    logoUrl: String?,
    protocolLabel: String,
    sizeDp: Int = 40
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        modifier = Modifier.size(sizeDp.dp)
    ) {
        if (!logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(logoUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = protocolLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun StreamHealthDot(result: StreamHealthResult?) {
    result ?: return
    when (result.status) {
        StreamHealthStatus.CHECKING -> {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(12.dp))
        }
        StreamHealthStatus.HEALTHY -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF22C55E))
                )
                if (result.latencyMs > 0L) {
                    Text(
                        text = "${result.latencyMs}ms",
                        fontSize = 9.sp,
                        color = Color(0xFF22C55E),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        StreamHealthStatus.UNREACHABLE -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFEF4444))
                )
                Text(
                    text = stringResource(R.string.stream_offline),
                    fontSize = 9.sp,
                    color = Color(0xFFEF4444),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        StreamHealthStatus.UNKNOWN -> Unit
    }
}

@Composable
private fun NetworkStreamCard(
    stream: NetworkStreamEntity,
    logoUrl: String?,
    healthResult: StreamHealthResult?,
    isCompactGrid: Boolean,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    epgSummary: EpgNowNextSummary,
    onPlay: () -> Unit,
    onOpenEpg: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onCopyUrl: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val proto = remember(stream.protocol) { StreamProtocol.fromStored(stream.protocol) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surfaceContainer,
        border = when {
            isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            healthResult?.status == StreamHealthStatus.UNREACHABLE -> BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.55f))
            stream.isPinned -> BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f))
            else -> ToWatchGlass.optionalCardBorder()
        },
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusHighlight(shape = RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onPlay)
            .testTag("stream_card_${stream.id}")
    ) {
        if (isCompactGrid) {
            Column(
                modifier = Modifier.padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.align(Alignment.Center)) {
                        ChannelLogoBadge(logoUrl = logoUrl, protocolLabel = proto.displayLabel, sizeDp = 52)
                    }
                    if (stream.isLive) {
                        Surface(
                            color = Color(0xFFEF4444),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.align(Alignment.TopStart)
                        ) {
                            Text(
                                text = stringResource(R.string.live_label),
                                color = Color.White,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (healthResult != null) {
                        Box(modifier = Modifier.align(Alignment.TopEnd)) {
                            StreamHealthDot(healthResult)
                        }
                    }
                }
                Text(
                    text = stream.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                epgSummary.now?.let { nowProg ->
                    LinearProgressIndicator(
                        progress = { epgSummary.progressFraction },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape)
                    )
                    Text(
                        text = nowProg.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ChannelLogoBadge(logoUrl = logoUrl, protocolLabel = proto.displayLabel, sizeDp = 38)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (stream.isLive) {
                                    Surface(color = Color(0xFFEF4444), shape = RoundedCornerShape(4.dp)) {
                                        Text(
                                            text = stringResource(R.string.live_label),
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                StreamHealthDot(healthResult)
                                stream.groupTitle?.takeIf { it.isNotBlank() }?.let { group ->
                                    Text(
                                        text = group,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (stream.isPinned) {
                                    Icon(
                                        imageVector = Icons.Default.PushPin,
                                        contentDescription = stringResource(R.string.pinned_label),
                                        tint = Color(0xFFF59E0B),
                                        modifier = Modifier.size(13.dp).padding(end = 4.dp)
                                    )
                                }
                                Text(
                                    text = stream.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (epgSummary.now != null || epgSummary.upcoming.isNotEmpty() || !stream.epgChannelId.isNullOrBlank()) {
                            IconButton(
                                onClick = onOpenEpg,
                                modifier = Modifier
                                    .size(48.dp)
                                    .tvFocusHighlight(shape = CircleShape)
                                    .testTag("stream_epg_btn_${stream.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CalendarMonth,
                                    contentDescription = stringResource(R.string.epg_program_guide),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        if (isSelectionMode) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { onPlay() },
                                modifier = Modifier.testTag("stream_checkbox_${stream.id}")
                            )
                        } else {
                            IconButton(
                                onClick = onToggleFavorite,
                                modifier = Modifier
                                    .size(48.dp)
                                    .tvFocusHighlight(shape = CircleShape)
                                    .testTag("stream_fav_btn_${stream.id}")
                            ) {
                                Icon(
                                    imageVector = if (stream.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = stringResource(R.string.nav_favorites),
                                    tint = if (stream.isFavorite) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .tvFocusHighlight(shape = CircleShape)
                                    .testTag("stream_menu_btn_${stream.id}")
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_options), modifier = Modifier.size(20.dp))
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.epg_program_guide)) },
                                    leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                                    onClick = { menuExpanded = false; onOpenEpg() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (stream.isPinned) stringResource(R.string.unpin_label) else stringResource(R.string.pin_to_top)) },
                                    leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
                                    onClick = { menuExpanded = false; onTogglePin() }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.edit_stream)) },
                                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                    onClick = { menuExpanded = false; onEdit() }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.copy_url)) },
                                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                    onClick = { menuExpanded = false; onCopyUrl() }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.delete_label), color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = { menuExpanded = false; onDelete() }
                                )
                            }
                        }
                    }
                }

                Text(
                    text = stream.url,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                epgSummary.now?.let { nowProg ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenEpg)
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            text = "${stringResource(R.string.epg_now_label)}: ${nowProg.title}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { epgSummary.progressFraction },
                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape)
                        )
                        epgSummary.next?.let { nextProg ->
                            Text(
                                text = "${stringResource(R.string.epg_next_label)}: ${nextProg.title}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (!stream.isLive && stream.lastPositionMs > 1_000L && stream.durationMs > 0L) {
                    val resumeLabel = "${MediaRepository.formatDuration(stream.lastPositionMs)} / ${MediaRepository.formatDuration(stream.durationMs)}"
                    Text(
                        text = stringResource(R.string.resume_at, resumeLabel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
