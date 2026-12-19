package com.example.ui.screens.streams

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.database.entities.NetworkStreamEntity
import com.example.player.NetworkStreamUtils
import com.example.player.StreamProtocol
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.rememberResponsiveContainerHeightDp
import com.example.ui.theme.tvFocusHighlight

@Composable
fun AddOrEditStreamDialog(
    initialStream: NetworkStreamEntity? = null,
    onDismiss: () -> Unit,
    onPlayOrSave: (
        existingId: String?,
        url: String,
        title: String,
        groupTitle: String,
        userAgent: String,
        headersText: String,
        isLive: Boolean,
        saveToLibrary: Boolean,
        playNow: Boolean
    ) -> Unit,
    onImportPlaylistUrl: (url: String, userAgent: String, headersText: String) -> Unit
) {
    val isEditing = initialStream != null
    var url by remember(initialStream?.id) { mutableStateOf(initialStream?.url.orEmpty()) }
    var title by remember(initialStream?.id) { mutableStateOf(initialStream?.title.orEmpty()) }
    var groupTitle by remember(initialStream?.id) { mutableStateOf(initialStream?.groupTitle.orEmpty()) }
    var userAgent by remember(initialStream?.id) { mutableStateOf(initialStream?.userAgent.orEmpty()) }
    var headersText by remember(initialStream?.id) {
        mutableStateOf(
            initialStream?.headersJson
                ?.let { NetworkStreamUtils.formatHeadersForEditor(NetworkStreamUtils.jsonToHeaders(it)) }
                .orEmpty()
        )
    }
    var isLive by remember(initialStream?.id) { mutableStateOf(initialStream?.isLive ?: false) }
    var saveToLibrary by remember { mutableStateOf(true) }
    var showAdvanced by remember {
        mutableStateOf(
            !initialStream?.userAgent.isNullOrBlank() || !initialStream?.headersJson.isNullOrBlank()
        )
    }

    val validation = remember(url) { NetworkStreamUtils.validateStreamUrl(url) }
    val showValidationError = url.isNotBlank() && !validation.isValid
    val containerHeight = rememberResponsiveContainerHeightDp()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = ToWatchGlass.optionalCardBorder(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(max = 520.dp)
                .heightIn(max = (containerHeight * 0.88f).dp.coerceAtLeast(280.dp))
                .testTag("stream_add_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.WifiTethering,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isEditing) "Edit Stream" else "Open Network Stream",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .tvFocusHighlight(shape = CircleShape)
                            .testTag("stream_dialog_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Stream or M3U URL") },
                    placeholder = { Text("https://... or rtsp://... (.m3u8, .mpd, .mp4, .m3u)") },
                    singleLine = true,
                    isError = showValidationError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    trailingIcon = {
                        if (url.isNotBlank()) {
                            IconButton(
                                onClick = { url = "" },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear URL")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusHighlight(shape = RoundedCornerShape(12.dp))
                        .testTag("stream_url_input")
                )

                // Detected protocol badge + validation / cleartext notice
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (validation.isValid) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (validation.isPlaylist) "M3U PLAYLIST" else validation.protocol.displayLabel,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (validation.isCleartextHttp) {
                            Surface(
                                color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Info,
                                        contentDescription = null,
                                        tint = Color(0xFFF59E0B),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Unencrypted LAN/HTTP",
                                        color = Color(0xFFF59E0B),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    } else if (showValidationError) {
                        Text(
                            text = validation.errorMessage ?: "Invalid URL",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall
                        )
                    } else {
                        Text(
                            text = "Supports HTTP/HTTPS, HLS (.m3u8), DASH (.mpd), RTSP & M3U",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                if (!validation.isPlaylist) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title (optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusHighlight(shape = RoundedCornerShape(12.dp))
                            .testTag("stream_title_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FilterChip(
                            selected = isLive || validation.protocol == StreamProtocol.RTSP,
                            onClick = { isLive = !isLive },
                            label = { Text("Live stream") },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isLive || validation.protocol == StreamProtocol.RTSP) Color(0xFFEF4444)
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        )
                                )
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                        )

                        if (!isEditing) {
                            FilterChip(
                                selected = saveToLibrary,
                                onClick = { saveToLibrary = !saveToLibrary },
                                label = { Text("Save") },
                                leadingIcon = {
                                    Icon(
                                        if (saveToLibrary) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .tvFocusHighlight(shape = RoundedCornerShape(10.dp))
                            )
                        }
                    }
                }

                // Advanced User-Agent & HTTP Headers expander
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusHighlight(shape = RoundedCornerShape(12.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .testTag("stream_advanced_toggle")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Custom User-Agent & HTTP Headers",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Icon(
                            if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null
                        )
                    }
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!validation.isPlaylist) {
                            OutlinedTextField(
                                value = groupTitle,
                                onValueChange = { groupTitle = it },
                                label = { Text("Group / Category (optional)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusHighlight(shape = RoundedCornerShape(12.dp))
                            )
                        }
                        OutlinedTextField(
                            value = userAgent,
                            onValueChange = { userAgent = it },
                            label = { Text("User-Agent (optional)") },
                            placeholder = { Text("e.g. VLC/3.0.18 LibVLC/3.0.18") },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusHighlight(shape = RoundedCornerShape(12.dp))
                                .testTag("stream_user_agent_input")
                        )
                        OutlinedTextField(
                            value = headersText,
                            onValueChange = { headersText = it },
                            label = { Text("Extra Headers (Key: Value per line)") },
                            placeholder = { Text("Referer: https://example.com\nAuthorization: Bearer ...") },
                            minLines = 2,
                            maxLines = 4,
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusHighlight(shape = RoundedCornerShape(12.dp))
                                .testTag("stream_headers_input")
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .tvFocusHighlight(shape = CircleShape)
                    ) {
                        Text("Cancel")
                    }

                    if (validation.isPlaylist) {
                        Button(
                            onClick = { onImportPlaylistUrl(validation.normalizedUrl, userAgent, headersText) },
                            enabled = validation.isValid,
                            shape = CircleShape,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("stream_import_playlist_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import Playlist")
                        }
                    } else if (isEditing) {
                        Button(
                            onClick = {
                                onPlayOrSave(
                                    initialStream?.id,
                                    validation.normalizedUrl,
                                    title,
                                    groupTitle,
                                    userAgent,
                                    headersText,
                                    isLive || validation.protocol == StreamProtocol.RTSP,
                                    true,
                                    false
                                )
                            },
                            enabled = validation.isValid,
                            shape = CircleShape,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("stream_save_changes_btn")
                        ) {
                            Text("Save")
                        }
                    } else {
                        Button(
                            onClick = {
                                onPlayOrSave(
                                    null,
                                    validation.normalizedUrl,
                                    title,
                                    groupTitle,
                                    userAgent,
                                    headersText,
                                    isLive || validation.protocol == StreamProtocol.RTSP,
                                    saveToLibrary,
                                    true
                                )
                            },
                            enabled = validation.isValid,
                            shape = CircleShape,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("stream_play_now_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (saveToLibrary) "Save & Play" else "Play Now")
                        }
                    }
                }
            }
        }
    }
}
