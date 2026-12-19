package com.example.ui.screens.share

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.share.ShareNetworkStatus
import com.example.ui.theme.AdaptiveMetrics
import com.example.ui.theme.AppWidthClass
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDeviceProfile
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import com.example.ui.theme.tvFocusHighlight

@Composable
fun ShareHubMainDashboard(
    metrics: AdaptiveMetrics,
    networkStatus: ShareNetworkStatus,
    deviceName: String,
    hasNearbyPermission: Boolean,
    onRefreshNetwork: () -> Unit,
    onSendClick: () -> Unit,
    onReceiveClick: () -> Unit,
    onScanQrClick: () -> Unit,
    onManualIpClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isWideSplit = metrics.widthClass == AppWidthClass.EXPANDED ||
        metrics.widthClass == AppWidthClass.TV_10FT ||
        (metrics.isLandscape && metrics.widthClass != AppWidthClass.COMPACT)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = metrics.horizontalPadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ShareNetworkStatusBanner(
            networkStatus = networkStatus,
            onRefreshNetwork = onRefreshNetwork
        )

        if (isWideSplit) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1.05f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ShareLiveRadarHeroCard(
                        deviceName = deviceName,
                        networkStatus = networkStatus,
                        hasNearbyPermission = hasNearbyPermission,
                        onOpenRadar = onReceiveClick
                    )
                    QuickPairActionStrip(
                        onScanQrClick = onScanQrClick,
                        onLiveRadarClick = onReceiveClick,
                        onManualIpClick = onManualIpClick
                    )
                }

                Column(
                    modifier = Modifier.weight(0.95f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SendReceiveActionRow(
                        onSendClick = onSendClick,
                        onReceiveClick = onReceiveClick
                    )
                }
            }
        } else {
            ShareLiveRadarHeroCard(
                deviceName = deviceName,
                networkStatus = networkStatus,
                hasNearbyPermission = hasNearbyPermission,
                onOpenRadar = onReceiveClick
            )

            SendReceiveActionRow(
                onSendClick = onSendClick,
                onReceiveClick = onReceiveClick
            )

            QuickPairActionStrip(
                onScanQrClick = onScanQrClick,
                onLiveRadarClick = onReceiveClick,
                onManualIpClick = onManualIpClick
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
fun ShareNetworkStatusBanner(
    networkStatus: ShareNetworkStatus,
    onRefreshNetwork: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val statusColor = if (networkStatus.isReady) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.tertiary
    }

    Surface(
        shape = ToWatchGlass.RowShape,
        color = if (networkStatus.isReady) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f)
        },
        border = ToWatchGlass.optionalCardBorder(),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = statusColor.copy(alpha = 0.16f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (networkStatus.isReady) Icons.Default.Wifi else Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = networkStatus.interfaceLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (networkStatus.isReady) {
                        "Local IP: ${networkStatus.ipAddress}"
                    } else {
                        "Turn on Wi-Fi, Hotspot, or Nearby Wi-Fi"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = if (networkStatus.isReady) JetBrainsMonoFontFamily else MaterialTheme.typography.labelSmall.fontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRefreshNetwork()
                },
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("share_refresh_network_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Network Status",
                    tint = statusColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShareLiveRadarHeroCard(
    deviceName: String,
    networkStatus: ShareNetworkStatus,
    hasNearbyPermission: Boolean,
    onOpenRadar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current

    Card(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenRadar()
        },
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .applePressScale(interactionSource, pressedScale = 0.985f)
            .testTag("share_hero_radar_card"),
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.cardColors(emphasized = true),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = ToWatchGlass.cardElevation(emphasized = true)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ToWatchGlass.heroBrush())
                .padding(ToWatchGlass.HeroCardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DashboardMiniRadarPreview(radarSize = 86.dp)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Live Offline Radar",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "50+ MB/s",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Text(
                    text = "This device: $deviceName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HeroTransportDotPill(
                        label = "Wi-Fi Direct",
                        active = hasNearbyPermission
                    )
                    HeroTransportDotPill(
                        label = "mDNS / LAN",
                        active = networkStatus.isReady
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardMiniRadarPreview(
    radarSize: Dp,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val reducedMotion = LocalReducedMotion.current
    val sweepAngle: Float
    val pulse: Float
    if (reducedMotion) {
        sweepAngle = 42f
        pulse = 0.72f
    } else {
        val transition = rememberInfiniteTransition(label = "DashboardMiniRadar")
        val animatedSweep by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "MiniRadarSweep"
        )
        val animatedPulse by transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "MiniRadarPulse"
        )
        sweepAngle = animatedSweep
        pulse = animatedPulse
    }

    Box(
        modifier = modifier.size(radarSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = (size.minDimension / 2f) * 0.94f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.20f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius
                ),
                radius = maxRadius,
                center = center
            )

            listOf(0.42f, 0.72f, 1.0f).forEach { fraction ->
                drawCircle(
                    color = primaryColor.copy(alpha = if (fraction == 1.0f) 0.34f else 0.18f),
                    radius = maxRadius * fraction,
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            drawCircle(
                color = primaryColor.copy(alpha = ((1f - pulse) * 0.45f).coerceIn(0f, 0.45f)),
                radius = maxRadius * pulse,
                center = center,
                style = Stroke(width = 1.6.dp.toPx())
            )

            rotate(degrees = sweepAngle, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.76f to Color.Transparent,
                        1.0f to primaryColor.copy(alpha = 0.36f),
                        center = center
                    ),
                    startAngle = -80f,
                    sweepAngle = 80f,
                    useCenter = true,
                    topLeft = Offset(center.x - maxRadius, center.y - maxRadius),
                    size = Size(maxRadius * 2f, maxRadius * 2f)
                )
                drawLine(
                    color = tertiaryColor.copy(alpha = 0.88f),
                    start = center,
                    end = Offset(center.x + maxRadius, center.y),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(30.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.PhoneAndroid,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun HeroTransportDotPill(
    label: String,
    active: Boolean
) {
    val dotColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = ToWatchGlass.optionalCardBorder()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun SendReceiveActionRow(
    onSendClick: () -> Unit,
    onReceiveClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(ToWatchGlass.SectionSpacing)
    ) {
        ShareActionCard(
            title = "Send",
            subtitle = "Pick 16:9 videos & host QR or Radar",
            badgeLabel = "Host",
            icon = Icons.Default.ArrowUpward,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            badgeContainerColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
            onClick = onSendClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("share_send_card")
        )

        ShareActionCard(
            title = "Receive",
            subtitle = "Find nearby senders on Live Radar",
            badgeLabel = "Radar",
            icon = Icons.Default.ArrowDownward,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            badgeContainerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
            onClick = onReceiveClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("share_receive_card")
        )
    }
}

@Composable
private fun ShareActionCard(
    title: String,
    subtitle: String,
    badgeLabel: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    badgeContainerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Card(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        interactionSource = interactionSource,
        shape = ToWatchGlass.CardShape,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        border = ToWatchGlass.optionalCardBorder(),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 136.dp)
            .applePressScale(interactionSource, pressedScale = 0.965f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(ToWatchGlass.CardPadding),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = badgeContainerColor,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.padding(9.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeContainerColor
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.86f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickPairActionStrip(
    onScanQrClick: () -> Unit,
    onLiveRadarClick: () -> Unit,
    onManualIpClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.outlinedCardColors(),
        border = ToWatchGlass.cardBorder()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(ToWatchGlass.CardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val showCameraQr = LocalDeviceProfile.current.showQrQuickAction
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Quick Pair",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (showCameraQr) "QR • Radar • Manual IP" else "Radar • Manual IP",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isNarrow = maxWidth < 330.dp
                if (isNarrow) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (showCameraQr) {
                            QuickPairActionButton(
                                label = "Scan QR",
                                icon = Icons.Default.QrCodeScanner,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onScanQrClick()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("share_dash_scan_qr_btn")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickPairActionButton(
                                label = "Live Radar",
                                icon = Icons.Default.Sensors,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onLiveRadarClick()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("share_dash_live_radar_btn")
                            )
                            QuickPairActionButton(
                                label = "Manual IP",
                                icon = Icons.Default.Dialpad,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onManualIpClick()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("share_dash_manual_ip_btn")
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (showCameraQr) {
                            QuickPairActionButton(
                                label = "Scan QR",
                                icon = Icons.Default.QrCodeScanner,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onScanQrClick()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("share_dash_scan_qr_btn")
                            )
                        }
                        QuickPairActionButton(
                            label = "Radar",
                            icon = Icons.Default.Sensors,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onLiveRadarClick()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_dash_live_radar_btn")
                        )
                        QuickPairActionButton(
                            label = "Manual IP",
                            icon = Icons.Default.Dialpad,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onManualIpClick()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_dash_manual_ip_btn")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickPairActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    FilledTonalButton(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        modifier = modifier
            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
            .tvFocusHighlight(shape = CircleShape)
            .applePressScale(interactionSource, pressedScale = 0.95f)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
