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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.database.entities.EpgEntryEntity
import com.example.data.database.entities.NetworkStreamEntity
import com.example.data.database.entities.StreamPlaylistEntity
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.player.EpgXmltvParser
import com.example.player.ParsedEpgProgramme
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
    val streams by viewModel.networkStreams.collectAsStateWithLifecycle()
    val streamPlaylists by viewModel.streamPlaylists.collectAsStateWithLifecycle()
    val epgEntries by viewModel.epgEntries.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showPlaylistManager by remember { mutableStateOf(false) }
    var editingStream by remember { mutableStateOf<NetworkStreamEntity?>(null) }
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
                                Toast.makeText(context, "Imported $count streams", Toast.LENGTH_SHORT).show()
                            },
                            onFailure = { err ->
                                Toast.makeText(context, err.message ?: "Import failed", Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                },
                onFailure = { err ->
                    isImporting = false
                    Toast.makeText(context, err.message ?: "Failed to read file", Toast.LENGTH_LONG).show()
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
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (streams.isNotEmpty()) {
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
                                contentDescription = if (isSelectionMode) "Exit selection" else "Select streams",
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
                        Icon(Icons.Default.LiveTv, contentDescription = "Manage M3U Playlists")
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
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Import M3U Playlist")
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
                        Icon(Icons.Default.AddLink, contentDescription = "Open Stream URL")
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
                            Text(if (selectedIds.size == filteredStreams.size) "None" else "All (${selectedIds.size})")
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    val targets = selectedIds.toList()
                                    if (targets.isNotEmpty()) {
                                        viewModel.setStreamsFavoriteBatch(targets, true) {
                                            Toast.makeText(context, "Favorited ${targets.size}", Toast.LENGTH_SHORT).show()
                                            isSelectionMode = false
                                            selectedIds = emptySet()
                                        }
                                    }
                                },
                                enabled = selectedIds.isNotEmpty(),
                                modifier = Modifier.size(48.dp).testTag("streams_batch_fav")
                            ) {
                                Icon(Icons.Default.Favorite, contentDescription = "Favorite selected")
                            }
                            IconButton(
                                onClick = {
                                    val targets = selectedIds.toList()
                                    if (targets.isNotEmpty()) {
                                        viewModel.setStreamsPinnedBatch(targets, true) {
                                            Toast.makeText(context, "Pinned ${targets.size}", Toast.LENGTH_SHORT).show()
                                            isSelectionMode = false
                                            selectedIds = emptySet()
                                        }
                                    }
                                },
                                enabled = selectedIds.isNotEmpty(),
                                modifier = Modifier.size(48.dp).testTag("streams_batch_pin")
                            ) {
                                Icon(Icons.Default.PushPin, contentDescription = "Pin selected")
                            }
                            IconButton(
                                onClick = {
                                    val targets = selectedIds.toList()
                                    if (targets.isNotEmpty()) {
                                        viewModel.deleteStreamsBatch(targets) {
                                            Toast.makeText(context, "Deleted ${targets.size}", Toast.LENGTH_SHORT).show()
                                            isSelectionMode = false
                                            selectedIds = emptySet()
                                        }
                                    }
                                },
                                enabled = selectedIds.isNotEmpty(),
                                modifier = Modifier.size(48.dp).testTag("streams_batch_delete")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete selected", tint = MaterialTheme.colorScheme.error)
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
                    if (isImporting) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    // Search bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search streams, groups, or URLs...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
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
                        filters.forEach { label ->
                            FilterChip(
                                selected = selectedFilter == label,
                                onClick = { selectedFilter = label },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                                    .testTag("streams_filter_${label.lowercase().replace(' ', '_')}")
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
                                title = if (streams.isEmpty()) "No saved streams yet" else "No matching streams",
                                subtitle = if (streams.isEmpty()) {
                                    "Open any HTTP, HLS (.m3u8), DASH (.mpd), or RTSP link—or import an M3U playlist."
                                } else {
                                    "Try a different filter or search term."
                                },
                                actionLabel = if (streams.isEmpty()) "Add Stream URL" else null,
                                onActionClick = if (streams.isEmpty()) {
                                    {
                                        editingStream = null
                                        showAddDialog = true
                                    }
                                } else null
                            )
                        }
                    } else {
                        val columns = when {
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
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("streams_grid")
                        ) {
                            itemsIndexed(
                                items = filteredStreams,
                                key = { _, item -> item.id },
                                contentType = { _, _ -> "network_stream_card" }
                            ) { idx, stream ->
                                val epgNowNext = remember(stream.epgChannelId, epgByChannel) {
                                    val chId = stream.epgChannelId?.lowercase()?.takeIf { it.isNotBlank() }
                                        ?: return@remember null
                                    val rows = epgByChannel[chId] ?: return@remember null
                                    val parsed = rows.map {
                                        ParsedEpgProgramme(it.channelId, it.title, it.description, it.startMs, it.stopMs)
                                    }
                                    EpgXmltvParser.findNowAndNext(parsed, System.currentTimeMillis())
                                }
                                NetworkStreamCard(
                                    stream = stream,
                                    isSelectionMode = isSelectionMode,
                                    isSelected = selectedIds.contains(stream.id),
                                    epgNow = epgNowNext?.first,
                                    epgNext = epgNowNext?.second,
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
                                    onToggleFavorite = { viewModel.toggleNetworkStreamFavorite(stream) },
                                    onTogglePin = { viewModel.toggleNetworkStreamPinned(stream) },
                                    onEdit = {
                                        editingStream = stream
                                        showAddDialog = true
                                    },
                                    onCopyUrl = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("Stream URL", stream.url))
                                        Toast.makeText(context, "Stream URL copied", Toast.LENGTH_SHORT).show()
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
                            Toast.makeText(context, err.message ?: "Unable to open stream", Toast.LENGTH_LONG).show()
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
                            Toast.makeText(context, "Imported $count streams", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: "Playlist import failed", Toast.LENGTH_LONG).show()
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
                            Toast.makeText(context, "Saved '$name' ($count channels)", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: "Import failed", Toast.LENGTH_LONG).show()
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
                            Toast.makeText(context, "Refreshed ${pl.name} ($count channels)", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: "Refresh failed", Toast.LENGTH_LONG).show()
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
                            Toast.makeText(context, "Updated EPG ($count programs)", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: "EPG update failed", Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onDeletePlaylist = { pl ->
                if (selectedPlaylistId == pl.id) selectedPlaylistId = null
                viewModel.deleteStreamPlaylist(pl.id) {
                    Toast.makeText(context, "Deleted ${pl.name}", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showPlaylistManager = false }
        )
    }
}

@Composable
private fun NetworkStreamCard(
    stream: NetworkStreamEntity,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    epgNow: ParsedEpgProgramme? = null,
    epgNext: ParsedEpgProgramme? = null,
    onPlay: () -> Unit,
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (stream.isLive) {
                        Surface(
                            color = Color(0xFFEF4444),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "LIVE",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = proto.displayLabel,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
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
                                contentDescription = if (stream.isFavorite) "Remove favorite" else "Add favorite",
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
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = "Stream options",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (stream.isPinned) "Unpin" else "Pin to top") },
                                leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onTogglePin()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Edit details & headers") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onEdit()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Copy URL") },
                                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onCopyUrl()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (stream.isPinned) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = "Pinned",
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier
                            .size(14.dp)
                            .padding(end = 4.dp)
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

            Text(
                text = stream.url,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (epgNow != null) {
                val nowMs = System.currentTimeMillis()
                val progress = ((nowMs - epgNow.startMs).toFloat() / (epgNow.stopMs - epgNow.startMs).coerceAtLeast(1L))
                    .coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Now: ${epgNow.title}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape)
                    )
                    if (epgNext != null) {
                        Text(
                            text = "Next: ${epgNext.title}",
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
                    text = "Resume at $resumeLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
