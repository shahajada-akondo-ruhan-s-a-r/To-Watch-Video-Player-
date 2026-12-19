package com.example.ui.screens.streams

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.database.entities.StreamPlaylistEntity
import com.example.ui.theme.rememberResponsiveContainerHeightDp
import com.example.ui.theme.tvFocusHighlight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StreamPlaylistManagerDialog(
    playlists: List<StreamPlaylistEntity>,
    streamCountsByPlaylist: Map<String, Int>,
    isBusy: Boolean,
    onAddPlaylistUrl: (name: String, m3uUrl: String, epgUrl: String?) -> Unit,
    onRefreshPlaylist: (StreamPlaylistEntity) -> Unit,
    onRefreshEpg: (StreamPlaylistEntity) -> Unit,
    onDeletePlaylist: (StreamPlaylistEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }
    var epgUrl by remember { mutableStateOf("") }
    var showAddForm by remember { mutableStateOf(playlists.isEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val maxBodyHeight = (rememberResponsiveContainerHeightDp() * 0.78f).coerceAtLeast(240f).dp
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 560.dp)
                .heightIn(max = maxBodyHeight)
                .testTag("stream_playlist_manager_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "IPTV Playlists & EPG",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .tvFocusHighlight(shape = CircleShape)
                            .testTag("playlist_manager_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                if (isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (playlists.isNotEmpty()) {
                    playlists.forEach { pl ->
                        val count = streamCountsByPlaylist[pl.id] ?: 0
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("stream_playlist_row_${pl.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pl.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val refreshedText = if (pl.lastRefreshedAt > 0L) {
                                            "Updated ${dateFmt.format(Date(pl.lastRefreshedAt))}"
                                        } else "Not refreshed"
                                        Text(
                                            text = "$count channels · $refreshedText",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row {
                                        if (!pl.sourceUrl.isNullOrBlank()) {
                                            IconButton(
                                                onClick = { onRefreshPlaylist(pl) },
                                                enabled = !isBusy,
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .tvFocusHighlight(shape = CircleShape)
                                                    .testTag("playlist_refresh_${pl.id}")
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = "Refresh playlist")
                                            }
                                        }
                                        if (!pl.epgUrl.isNullOrBlank()) {
                                            IconButton(
                                                onClick = { onRefreshEpg(pl) },
                                                enabled = !isBusy,
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .tvFocusHighlight(shape = CircleShape)
                                                    .testTag("playlist_epg_refresh_${pl.id}")
                                            ) {
                                                Icon(Icons.Default.CalendarMonth, contentDescription = "Refresh EPG guide")
                                            }
                                        }
                                        IconButton(
                                            onClick = { onDeletePlaylist(pl) },
                                            enabled = !isBusy,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .tvFocusHighlight(shape = CircleShape)
                                                .testTag("playlist_delete_${pl.id}")
                                        ) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = "Delete playlist",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                                pl.epgUrl?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        text = "EPG: $it",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Save named M3U playlists with optional XMLTV EPG guide links so you can refresh channels anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!showAddForm) {
                    OutlinedButton(
                        onClick = { showAddForm = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .tvFocusHighlight(shape = CircleShape)
                            .testTag("playlist_manager_show_add_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add M3U Playlist URL")
                    }
                } else {
                    HorizontalDivider()
                    Text(
                        text = "New Named Playlist",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            errorText = null
                        },
                        label = { Text("Playlist Name") },
                        placeholder = { Text("e.g. Sports IPTV") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("playlist_name_input")
                    )
                    OutlinedTextField(
                        value = m3uUrl,
                        onValueChange = {
                            m3uUrl = it
                            errorText = null
                        },
                        label = { Text("M3U / M3U8 Playlist URL") },
                        placeholder = { Text("https://example.com/playlist.m3u") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("playlist_url_input")
                    )
                    OutlinedTextField(
                        value = epgUrl,
                        onValueChange = { epgUrl = it },
                        label = { Text("XMLTV EPG Guide URL (Optional)") },
                        placeholder = { Text("https://example.com/epg.xml") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("playlist_epg_url_input")
                    )
                    errorText?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = {
                                val trimmedUrl = m3uUrl.trim()
                                if (trimmedUrl.isEmpty()) {
                                    errorText = "Enter an M3U playlist URL."
                                    return@Button
                                }
                                val safeName = name.trim().ifEmpty { "IPTV Playlist" }
                                onAddPlaylistUrl(
                                    safeName,
                                    trimmedUrl,
                                    epgUrl.trim().takeIf { it.isNotEmpty() }
                                )
                                name = ""
                                m3uUrl = ""
                                epgUrl = ""
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("playlist_manager_save_btn")
                        ) {
                            Text("Import & Save")
                        }
                    }
                }
            }
        }
    }
}
