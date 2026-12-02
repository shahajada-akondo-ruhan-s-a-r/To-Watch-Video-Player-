package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import com.example.viewmodel.ToWatchViewModel
import java.text.SimpleDateFormat
import java.util.*

/**
 * Unified ViewModel-powered Video Options Bottom Sheet.
 * Guarantees all 12 video actions and their respective dialogs work reliably across all screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoOptionsBottomSheet(
    video: VideoEntity,
    viewModel: ToWatchViewModel,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onNavigateToShare: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val folderSummaries by viewModel.folderSummaries.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()

    var showInfoDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showCopyDialog by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 28.dp, start = 16.dp, end = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .padding(bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(width = 96.dp, height = 54.dp)) {
                    VideoThumbnail(
                        video = video,
                        modifier = Modifier.fillMaxSize(),
                        showDuration = false,
                        showBadges = false,
                        showProgressBar = false,
                        cornerShape = ToWatchGlass.ThumbShape
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val resBadge = formatResolutionBadge(video) ?: video.resolution
                    Text(
                        text = "$resBadge • ${video.format} • ${MediaRepository.formatBytes(video.fileSize)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            ToWatchGlass.subtleDivider()

            // 1. Play Video
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Play Video") },
                leadingContent = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        onPlay()
                        onDismiss()
                    }
            )

            // 2. Add / Remove Favorites
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(if (video.isFavorite) "Remove from Favorites" else "Add to Favorites") },
                leadingContent = {
                    Icon(
                        if (video.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = if (video.isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        viewModel.toggleFavorite(video)
                        val msg = if (video.isFavorite) "Removed from Favorites" else "Added to Favorites"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
            )

            // 3. Add / Remove Watch Later
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(if (video.isWatchLater) "Remove from Watch Later" else "Add to Watch Later") },
                leadingContent = {
                    Icon(
                        if (video.isWatchLater) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = null
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        viewModel.toggleWatchLater(video)
                        val msg = if (video.isWatchLater) "Removed from Watch Later" else "Added to Watch Later"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
            )

            if (video.playbackPosition > 0L) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Remove from Continue Watching") },
                    supportingContent = { Text("Resets resume progress without deleting file") },
                    leadingContent = {
                        Icon(
                            Icons.Default.HistoryToggleOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            viewModel.removeFromContinueWatching(video.id)
                            Toast.makeText(context, "Removed from Continue Watching", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                        .testTag("sheet_remove_continue_watching_${video.id}")
                )
            }

            // 4. Rename Video
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Rename Video") },
                leadingContent = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        showRenameDialog = true
                    }
            )

            // 5. Move to Folder
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Move to Folder") },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        showMoveDialog = true
                    }
            )

            // 6. Copy to Folder
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Copy to Folder") },
                leadingContent = { Icon(Icons.Default.FileCopy, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        showCopyDialog = true
                    }
            )

            // 7. Add to Playlist
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Add to Playlist") },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        showPlaylistDialog = true
                    }
            )

            if (onRemoveFromPlaylist != null) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Remove from Playlist") },
                    leadingContent = {
                        Icon(
                            Icons.Default.PlaylistRemove,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            onRemoveFromPlaylist()
                            Toast.makeText(context, "Removed from playlist", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                )
            }

            // 8. To Watch Fast Share
            if (onNavigateToShare != null) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("To Watch Fast Share") },
                    supportingContent = { Text("Offline high-speed transfer (30-60 MB/s)") },
                    leadingContent = { Icon(Icons.Default.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            viewModel.startShareHosting(listOf(video))
                            onDismiss()
                            onNavigateToShare()
                        }
                )
            }

            // 9. System Share
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("System Share") },
                supportingContent = { Text("Share to WhatsApp, Telegram, Quick Share, etc.") },
                leadingContent = { Icon(Icons.Default.Share, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        com.example.share.SystemShareHelper.shareSingleVideo(context, video)
                        onDismiss()
                    }
            )

            // 10. Hide in Private Vault
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(if (video.isHidden) "Unhide Video" else "Hide in Private Vault") },
                leadingContent = {
                    Icon(
                        if (video.isHidden) Icons.Default.LockOpen else Icons.Default.Lock,
                        contentDescription = null
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        val wasHidden = video.isHidden
                        viewModel.toggleHideVideo(video) { success ->
                            val msg = when {
                                success && wasHidden -> "Restored to Gallery"
                                success && !wasHidden -> "Moved to Private Vault"
                                else -> "Action cancelled or failed"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                        onDismiss()
                    }
            )

            // 11. Video Details & Info
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Video Details & Info") },
                leadingContent = { Icon(Icons.Default.Info, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        showInfoDialog = true
                    }
            )

            // 12. Delete Video
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Delete Video", color = MaterialTheme.colorScheme.error) },
                leadingContent = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        showDeleteConfirmDialog = true
                    }
            )
        }
    }

    // Rename Dialog
    if (showRenameDialog) {
        RenameVideoDialog(
            currentTitle = video.title,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newTitle ->
                showRenameDialog = false
                viewModel.renameVideo(video, newTitle) { success, err ->
                    if (success) {
                        Toast.makeText(context, "Renamed to $newTitle", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Failed: ${err ?: "Error"}", Toast.LENGTH_SHORT).show()
                    }
                }
                onDismiss()
            }
        )
    }

    // Move to Folder Dialog
    if (showMoveDialog) {
        MoveCopyFolderPickerDialog(
            mode = FolderPickerMode.MOVE,
            folders = folderSummaries,
            currentFolderName = video.folderName,
            onDismiss = { showMoveDialog = false },
            onSelectFolder = { targetPath, targetName ->
                showMoveDialog = false
                viewModel.moveVideo(video, targetPath, targetName) { success, err ->
                    if (success) {
                        Toast.makeText(context, "Moved to $targetName", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Failed: ${err ?: "Error"}", Toast.LENGTH_SHORT).show()
                    }
                }
                onDismiss()
            }
        )
    }

    // Copy to Folder Dialog
    if (showCopyDialog) {
        MoveCopyFolderPickerDialog(
            mode = FolderPickerMode.COPY,
            folders = folderSummaries,
            currentFolderName = video.folderName,
            onDismiss = { showCopyDialog = false },
            onSelectFolder = { targetPath, targetName ->
                showCopyDialog = false
                viewModel.copyVideo(video, targetPath, targetName) { success, err ->
                    if (success) {
                        Toast.makeText(context, "Copied to $targetName", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Failed: ${err ?: "Error"}", Toast.LENGTH_SHORT).show()
                    }
                }
                onDismiss()
            }
        )
    }

    // Add to Playlist Dialog
    if (showPlaylistDialog) {
        AddToPlaylistDialog(
            video = video,
            playlists = playlists,
            onAddToPlaylist = { playlistId ->
                viewModel.addVideoToPlaylist(playlistId, video.id)
                Toast.makeText(context, "Added to playlist", Toast.LENGTH_SHORT).show()
                showPlaylistDialog = false
                onDismiss()
            },
            onCreateNewPlaylist = { name ->
                viewModel.createPlaylist(name)
                Toast.makeText(context, "Playlist created", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showPlaylistDialog = false }
        )
    }

    // Delete Confirmation Dialog
    if (showDeleteConfirmDialog) {
        DeleteConfirmationDialog(
            video = video,
            onDismiss = { showDeleteConfirmDialog = false },
            onConfirmDelete = {
                showDeleteConfirmDialog = false
                viewModel.deleteVideo(video) { deleted ->
                    val msg = if (deleted) "Video deleted" else "Delete cancelled or failed"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                onDismiss()
            }
        )
    }

    // Details Dialog with quick actions
    if (showInfoDialog) {
        VideoDetailsDialog(
            video = video,
            onDismiss = {
                showInfoDialog = false
                onDismiss()
            },
            onRename = {
                showInfoDialog = false
                showRenameDialog = true
            },
            onMove = {
                showInfoDialog = false
                showMoveDialog = true
            },
            onCopy = {
                showInfoDialog = false
                showCopyDialog = true
            },
            onShare = {
                com.example.share.SystemShareHelper.shareSingleVideo(context, video)
            },
            onDelete = {
                showInfoDialog = false
                showDeleteConfirmDialog = true
            }
        )
    }
}

/**
 * Legacy/Manual-callback overload of VideoOptionsBottomSheet for custom callers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoOptionsBottomSheet(
    video: VideoEntity,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onToggleHide: () -> Unit,
    onDelete: () -> Unit,
    onAddToPlaylist: () -> Unit = {},
    onFastShare: (() -> Unit)? = null,
    onRename: ((String) -> Unit)? = null,
    onMove: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onRemoveFromContinueWatching: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var showInfoDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 28.dp, start = 16.dp, end = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .padding(bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(width = 96.dp, height = 54.dp)) {
                    VideoThumbnail(
                        video = video,
                        modifier = Modifier.fillMaxSize(),
                        showDuration = false,
                        showBadges = false,
                        showProgressBar = false,
                        cornerShape = ToWatchGlass.ThumbShape
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val resBadge = formatResolutionBadge(video) ?: video.resolution
                    Text(
                        text = "$resBadge • ${video.format} • ${MediaRepository.formatBytes(video.fileSize)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            ToWatchGlass.subtleDivider()

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Play Video") },
                leadingContent = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        onPlay()
                        onDismiss()
                    }
            )

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(if (video.isFavorite) "Remove from Favorites" else "Add to Favorites") },
                leadingContent = {
                    Icon(
                        if (video.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = if (video.isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        onToggleFavorite()
                        onDismiss()
                    }
            )

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(if (video.isWatchLater) "Remove from Watch Later" else "Add to Watch Later") },
                leadingContent = {
                    Icon(
                        if (video.isWatchLater) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = null
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        onToggleWatchLater()
                        onDismiss()
                    }
            )

            if (video.playbackPosition > 0L && onRemoveFromContinueWatching != null) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Remove from Continue Watching") },
                    supportingContent = { Text("Clears resume position only, keeps video file") },
                    leadingContent = {
                        Icon(Icons.Default.HistoryToggleOff, contentDescription = null)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            onRemoveFromContinueWatching()
                            onDismiss()
                        }
                )
            }

            if (onRename != null) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Rename Video") },
                    leadingContent = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            showRenameDialog = true
                        }
                )
            }

            if (onMove != null) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Move to Folder") },
                    leadingContent = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            onDismiss()
                            onMove()
                        }
                )
            }

            if (onCopy != null) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Copy to Folder") },
                    leadingContent = { Icon(Icons.Default.FileCopy, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            onDismiss()
                            onCopy()
                        }
                )
            }

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Add to Playlist") },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        onAddToPlaylist()
                        onDismiss()
                    }
            )

            if (onFastShare != null) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("To Watch Fast Share") },
                    supportingContent = { Text("Offline high-speed transfer (30-60 MB/s)") },
                    leadingContent = { Icon(Icons.Default.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .clip(ToWatchGlass.RowShape)
                        .clickable {
                            onFastShare()
                            onDismiss()
                        }
                )
            }

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("System Share") },
                supportingContent = { Text("Share to WhatsApp, Telegram, Quick Share, etc.") },
                leadingContent = { Icon(Icons.Default.Share, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        com.example.share.SystemShareHelper.shareSingleVideo(context, video)
                        onDismiss()
                    }
            )

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(if (video.isHidden) "Unhide Video" else "Hide in Private Vault") },
                leadingContent = {
                    Icon(
                        if (video.isHidden) Icons.Default.LockOpen else Icons.Default.Lock,
                        contentDescription = null
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        onToggleHide()
                        onDismiss()
                    }
            )

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Video Details & Info") },
                leadingContent = { Icon(Icons.Default.Info, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        showInfoDialog = true
                    }
            )

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Delete Video", color = MaterialTheme.colorScheme.error) },
                leadingContent = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .clip(ToWatchGlass.RowShape)
                    .clickable {
                        showDeleteConfirmDialog = true
                    }
            )
        }
    }

    if (showRenameDialog && onRename != null) {
        RenameVideoDialog(
            currentTitle = video.title,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newTitle ->
                showRenameDialog = false
                onRename(newTitle)
                onDismiss()
            }
        )
    }

    if (showInfoDialog) {
        VideoDetailsDialog(
            video = video,
            onDismiss = {
                showInfoDialog = false
                onDismiss()
            },
            onRename = if (onRename != null) {
                {
                    showInfoDialog = false
                    showRenameDialog = true
                }
            } else null,
            onMove = if (onMove != null) {
                {
                    showInfoDialog = false
                    onDismiss()
                    onMove()
                }
            } else null,
            onCopy = if (onCopy != null) {
                {
                    showInfoDialog = false
                    onDismiss()
                    onCopy()
                }
            } else null,
            onShare = {
                com.example.share.SystemShareHelper.shareSingleVideo(context, video)
            },
            onDelete = {
                showInfoDialog = false
                showDeleteConfirmDialog = true
            }
        )
    }

    if (showDeleteConfirmDialog) {
        DeleteConfirmationDialog(
            video = video,
            onDismiss = { showDeleteConfirmDialog = false },
            onConfirmDelete = {
                showDeleteConfirmDialog = false
                onDelete()
                onDismiss()
            }
        )
    }
}

@Composable
fun VideoDetailsDialog(
    video: VideoEntity,
    onDismiss: () -> Unit,
    onRename: (() -> Unit)? = null,
    onMove: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Media Information")
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailRow("Title", video.title)
                DetailRow("Filename", video.filename)
                DetailRow("Folder", video.folderName)
                val resBadge = formatResolutionBadge(video) ?: video.resolution
                DetailRow("Resolution", "${video.width} x ${video.height} ($resBadge)")
                DetailRow("Format", video.format)
                DetailRow("Duration", MediaRepository.formatDuration(video.duration))
                DetailRow("File Size", MediaRepository.formatBytes(video.fileSize))
                DetailRow("Category", video.category)
                DetailRow("Date Added", dateFormat.format(Date(video.dateAdded)))
                DetailRow("Location", video.folderPath)

                if (onRename != null || onMove != null || onCopy != null || onShare != null || onDelete != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    ToWatchGlass.subtleDivider()
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Quick File Actions",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    val haptic = LocalHapticFeedback.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        if (onRename != null) {
                            val interaction = remember { MutableInteractionSource() }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRename()
                                },
                                interactionSource = interaction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(interaction, pressedScale = 0.88f)
                                    .testTag("detail_rename_btn")
                            ) {
                                Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Rename")
                            }
                        }
                        if (onMove != null) {
                            val interaction = remember { MutableInteractionSource() }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onMove()
                                },
                                interactionSource = interaction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(interaction, pressedScale = 0.88f)
                                    .testTag("detail_move_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Move")
                            }
                        }
                        if (onCopy != null) {
                            val interaction = remember { MutableInteractionSource() }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCopy()
                                },
                                interactionSource = interaction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(interaction, pressedScale = 0.88f)
                                    .testTag("detail_copy_btn")
                            ) {
                                Icon(Icons.Default.FileCopy, contentDescription = "Copy")
                            }
                        }
                        if (onShare != null) {
                            val interaction = remember { MutableInteractionSource() }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onShare()
                                },
                                interactionSource = interaction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(interaction, pressedScale = 0.88f)
                                    .testTag("detail_share_btn")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Share")
                            }
                        }
                        if (onDelete != null) {
                            val interaction = remember { MutableInteractionSource() }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDelete()
                                },
                                interactionSource = interaction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .applePressScale(interaction, pressedScale = 0.88f)
                                    .testTag("detail_delete_btn")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.6f)
        )
    }
}
