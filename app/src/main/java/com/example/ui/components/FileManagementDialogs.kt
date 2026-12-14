package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.FolderSummary
import com.example.data.repository.MediaRepository
import com.example.player.PlayerGestureMath
import com.example.ui.theme.ToWatchGlass

@Composable
fun RenameVideoDialog(
    currentTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var newTitle by remember { mutableStateOf(currentTitle) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Rename Video")
            }
        },
        text = {
            val maxDialogH = PlayerGestureMath.clampDialogScrollMaxHeightDp(
                LocalConfiguration.current.screenHeightDp.toFloat()
            ).dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogH)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Enter a new title for this video:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = {
                        newTitle = it
                        errorMessage = when {
                            it.trim().isBlank() -> "Title cannot be empty"
                            it.contains(Regex("[\\\\/:*?\"<>|]")) -> "Cannot contain characters \\ / : * ? \" < > |"
                            else -> null
                        }
                    },
                    label = { Text("Video Title") },
                    singleLine = true,
                    isError = errorMessage != null,
                    supportingText = {
                        errorMessage?.let { msg ->
                            Text(msg, color = MaterialTheme.colorScheme.error)
                        }
                    },
                    shape = ToWatchGlass.InputShape,
                    colors = ToWatchGlass.textFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_input_field")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (newTitle.isNotBlank() && errorMessage == null) {
                        onConfirm(newTitle.trim())
                    }
                },
                enabled = newTitle.isNotBlank() && errorMessage == null,
                shape = CircleShape,
                modifier = Modifier
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .testTag("rename_confirm_btn")
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            ) {
                Text("Cancel")
            }
        }
    )
}

enum class FolderPickerMode {
    MOVE,
    COPY
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveCopyFolderPickerDialog(
    mode: FolderPickerMode,
    folders: List<FolderSummary>,
    currentFolderName: String,
    onDismiss: () -> Unit,
    onSelectFolder: (targetFolderPath: String, targetFolderName: String) -> Unit
) {
    var isCreatingNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    val title = if (mode == FolderPickerMode.MOVE) "Move to Folder" else "Copy to Folder"
    val actionVerb = if (mode == FolderPickerMode.MOVE) "Move Here" else "Copy Here"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (mode == FolderPickerMode.MOVE) Icons.AutoMirrored.Filled.DriveFileMove else Icons.Default.FileCopy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(
                    onClick = { isCreatingNewFolder = !isCreatingNewFolder },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (isCreatingNewFolder) Icons.Default.Close else Icons.Default.CreateNewFolder,
                        contentDescription = "New Folder",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (isCreatingNewFolder) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        label = { Text("New Folder Name") },
                        singleLine = true,
                        shape = ToWatchGlass.InputShape,
                        colors = ToWatchGlass.textFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val trimmed = newFolderName.trim()
                            if (trimmed.isNotBlank()) {
                                val rootPath = folders.firstOrNull()?.path?.substringBeforeLast('/') ?: "/storage/emulated/0/Movies"
                                val targetPath = "$rootPath/$trimmed"
                                onSelectFolder(targetPath, trimmed)
                            }
                        },
                        enabled = newFolderName.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    ) {
                        Text(actionVerb, maxLines = 1, softWrap = false)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Select destination directory:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (folders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No folders found. Create one above.")
                }
            } else {
                val maxSheetListH = (LocalConfiguration.current.screenHeightDp * 0.56f).coerceAtLeast(160f).dp
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxSheetListH)
                ) {
                    items(folders, key = { it.id }) { folder ->
                        val isCurrent = folder.name.equals(currentFolderName, ignoreCase = true)
                        Card(
                            shape = ToWatchGlass.RowShape,
                            colors = ToWatchGlass.cardColors(emphasized = isCurrent),
                            border = ToWatchGlass.optionalCardBorder(selected = isCurrent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp)
                                .clip(ToWatchGlass.RowShape)
                                .clickable {
                                    val targetPath = folder.path.ifBlank { "/storage/emulated/0/${folder.name}" }
                                    onSelectFolder(targetPath, folder.name)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(ToWatchGlass.CardPadding),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${folder.videoCount} videos • ${MediaRepository.formatBytes(folder.totalSize)}" +
                                                if (isCurrent) " (Current)" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteConfirmationDialog(
    video: VideoEntity,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                Icons.Default.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = "Move Video to Trash?",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            val maxDialogH = PlayerGestureMath.clampDialogScrollMaxHeightDp(
                LocalConfiguration.current.screenHeightDp.toFloat()
            ).dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogH)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Moved videos stay in Library -> Trash for 30 days so you can restore them anytime before permanent deletion.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Card(
                    colors = ToWatchGlass.cardColors(),
                    border = ToWatchGlass.optionalCardBorder(),
                    shape = ToWatchGlass.RowShape
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = video.title,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2
                        )
                        Text(
                            text = "${video.folderName} • ${MediaRepository.formatBytes(video.fileSize)} • ${video.format}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .testTag("delete_confirm_btn")
            ) {
                Text("Move to Trash")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun BatchDeleteConfirmationDialog(
    count: Int,
    totalSizeBytes: Long,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                Icons.Default.DeleteSweep,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(36.dp)
            )
        },
        title = {
            Text(
                text = "Move $count Videos to Trash?",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            val maxDialogH = PlayerGestureMath.clampDialogScrollMaxHeightDp(
                LocalConfiguration.current.screenHeightDp.toFloat()
            ).dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogH)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "These $count selected videos (${MediaRepository.formatBytes(totalSizeBytes)}) will move to Library -> Trash for 30 days before permanent deletion.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .testTag("batch_delete_confirm_btn")
            ) {
                Text("Move $count to Trash")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            ) {
                Text("Cancel")
            }
        }
    )
}
