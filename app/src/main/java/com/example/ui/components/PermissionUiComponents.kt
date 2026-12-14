package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import com.example.utils.AppPermissionBadge
import com.example.utils.ManagedPermissionItem
import com.example.utils.ManagedPermissionKind
import com.example.utils.MediaAccessLevel
import com.example.utils.PermissionAuditSnapshot

@Composable
fun HomePermissionBanner(
    mediaAccessLevel: MediaAccessLevel,
    hasDeclinedPreviously: Boolean,
    onAllowClick: () -> Unit,
    onOpenFileClick: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onDismissClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (mediaAccessLevel == MediaAccessLevel.FULL) return

    val reducedMotion = LocalReducedMotion.current
    val isLimited = mediaAccessLevel == MediaAccessLevel.LIMITED
    val accentColor = if (isLimited) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_permission_banner"),
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(emphasized = true),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation(emphasized = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = MotionSpecs.motionSpring(reducedMotion))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = accentColor.copy(alpha = 0.16f),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isLimited) Icons.Default.VideoLibrary else Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (isLimited) R.string.permission_home_limited_title
                            else R.string.permission_home_banner_title
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            if (isLimited) R.string.permission_home_limited_desc
                            else R.string.permission_home_banner_desc
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (onDismissClick != null) {
                    IconButton(
                        onClick = onDismissClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("dismiss_permission_banner_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val allowInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onAllowClick,
                    interactionSource = allowInteraction,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .applePressScale(allowInteraction)
                        .testTag("home_permission_allow_btn")
                ) {
                    Text(
                        text = stringResource(
                            if (isLimited) R.string.permission_manage_selection
                            else R.string.permission_allow
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                if (hasDeclinedPreviously || isLimited) {
                    FilledTonalButton(
                        onClick = onOpenAppSettings,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .testTag("home_permission_settings_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.permission_open_settings),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenFileClick,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .testTag("home_permission_open_file_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Open File",
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PermissionRationaleDialog(
    permissionTitle: String,
    rationaleDetail: String,
    showSettingsFallback: Boolean,
    onDismiss: () -> Unit,
    onContinueRequest: () -> Unit,
    onOpenSettings: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ToWatchGlass.DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = permissionTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = rationaleDetail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (showSettingsFallback) {
                        onOpenSettings()
                    } else {
                        onContinueRequest()
                    }
                },
                shape = CircleShape,
                modifier = Modifier
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .testTag("permission_rationale_confirm_btn")
            ) {
                Text(
                    text = if (showSettingsFallback) {
                        stringResource(R.string.permission_open_settings)
                    } else {
                        "Continue"
                    },
                    maxLines = 1,
                    softWrap = false
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!showSettingsFallback) {
                    TextButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    ) {
                        Text(stringResource(R.string.permission_open_settings), maxLines = 1)
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                ) {
                    Text(stringResource(R.string.cancel), maxLines = 1)
                }
            }
        }
    )
}

@Composable
fun PermissionsManagerCard(
    audit: PermissionAuditSnapshot,
    onPermissionActionClick: (ManagedPermissionItem) -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_permissions_manager_card"),
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = MotionSpecs.motionSpring(reducedMotion))
        ) {
            audit.items.forEachIndexed { index, item ->
                PermissionManagerRow(
                    item = item,
                    onActionClick = { onPermissionActionClick(item) }
                )
                if (index < audit.items.lastIndex) {
                    ToWatchGlass.subtleDivider()
                }
            }

            ToWatchGlass.subtleDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Only essential permissions are kept",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = onOpenAppSettings,
                    modifier = Modifier
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .testTag("settings_system_permissions_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("System Settings", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionManagerRow(
    item: ManagedPermissionItem,
    onActionClick: () -> Unit
) {
    val icon: ImageVector = when (item.kind) {
        ManagedPermissionKind.VIDEO_LIBRARY -> Icons.Default.VideoLibrary
        ManagedPermissionKind.NOTIFICATIONS -> Icons.Default.NotificationsActive
        ManagedPermissionKind.CAMERA_QR -> Icons.Default.QrCodeScanner
        ManagedPermissionKind.NEARBY_RADAR -> Icons.Default.WifiTethering
    }

    val reducedMotion = LocalReducedMotion.current
    val targetBadgeColor: Color = when (item.badge) {
        AppPermissionBadge.GRANTED -> MaterialTheme.colorScheme.primary
        AppPermissionBadge.LIMITED -> MaterialTheme.colorScheme.tertiary
        AppPermissionBadge.NOT_SET -> MaterialTheme.colorScheme.error
        AppPermissionBadge.OPTIONAL -> MaterialTheme.colorScheme.secondary
    }
    val badgeColor by animateColorAsState(
        targetValue = targetBadgeColor,
        animationSpec = MotionSpecs.motionTween(reducedMotion, 220),
        label = "permission_badge_color_${item.kind.name}"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = badgeColor.copy(alpha = 0.14f),
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                Surface(
                    shape = CircleShape,
                    color = badgeColor.copy(alpha = 0.14f),
                    modifier = Modifier.align(Alignment.CenterVertically)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(badgeColor)
                        )
                        Text(
                            text = item.statusText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        FilledTonalButton(
            onClick = onActionClick,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier
                .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                .testTag("permission_action_${item.kind.name.lowercase()}")
        ) {
            Text(
                text = item.actionLabel,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
