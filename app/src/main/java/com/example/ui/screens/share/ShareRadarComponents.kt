package com.example.ui.screens.share

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.repository.MediaRepository
import com.example.share.IncomingTransferRequest
import com.example.share.PeerRole
import com.example.share.PeerTransportType
import com.example.share.RadarPeerSlot
import com.example.share.ShareDevicePeer
import com.example.share.ShareDiscoveryStatus
import com.example.share.ShareRadarLayoutHelper
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.MotionStyle
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.applePressScale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Real SHAREit-style interactive radar that plots actual discovered devices on orbital rings
 * with sweep-synchronized phosphor pings and tappable device avatars (zero decorative fake blips).
 */
@Composable
fun InteractiveRadarDisplay(
    peers: List<ShareDevicePeer>,
    radarSize: Dp,
    centerDeviceLabel: String,
    isSenderMode: Boolean = false,
    onPeerClick: ((ShareDevicePeer) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.tertiary
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current

    val beaconScale: Float
    val beaconGlowAlpha: Float
    val beaconCoreRing: Float
    val wave1: Float
    val wave2: Float
    val wave3: Float
    val sweepAngle: Float

    if (reducedMotion) {
        beaconScale = 1f
        beaconGlowAlpha = 0.26f
        beaconCoreRing = 1.0f
        wave1 = 0.38f
        wave2 = 0.66f
        wave3 = 0.92f
        sweepAngle = 45f
    } else {
        val sharedTransition = rememberInfiniteTransition(label = "RealRadarTransition")
        val animBeaconScale by sharedTransition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "BeaconScale"
        )
        val animBeaconGlowAlpha by sharedTransition.animateFloat(
            initialValue = 0.18f,
            targetValue = 0.42f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "BeaconGlowAlpha"
        )
        val animBeaconCoreRing by sharedTransition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.40f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "BeaconCoreRing"
        )
        val animWave1 by sharedTransition.animateFloat(
            initialValue = 0.16f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "Wave1"
        )
        val animWave2 by sharedTransition.animateFloat(
            initialValue = 0.16f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2600, delayMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "Wave2"
        )
        val animWave3 by sharedTransition.animateFloat(
            initialValue = 0.16f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2600, delayMillis = 1700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "Wave3"
        )
        val animSweepAngle by sharedTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(3000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "SonarSweepAngle"
        )
        beaconScale = animBeaconScale
        beaconGlowAlpha = animBeaconGlowAlpha
        beaconCoreRing = animBeaconCoreRing
        wave1 = animWave1
        wave2 = animWave2
        wave3 = animWave3
        sweepAngle = animSweepAngle
    }

    val peerSlots = remember(peers) {
        ShareRadarLayoutHelper.computePeerSlots(peers)
    }

    BoxWithConstraints(
        modifier = modifier
            .size(radarSize)
            .testTag(if (isSenderMode) "sender_live_radar" else "receiver_live_radar"),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val maxRadiusPx = (minOf(widthPx, heightPx) / 2f) * 0.88f

        // Real sonar canvas with phosphor pings strictly at real discovered peer coordinates
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = (size.minDimension / 2f) * 0.94f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.16f),
                        primaryColor.copy(alpha = 0.05f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius
                ),
                radius = maxRadius,
                center = center
            )

            val guideRings = listOf(0.32f, 0.52f, 0.76f, 1.0f)
            guideRings.forEachIndexed { index, fraction ->
                val ringRadius = maxRadius * fraction
                val strokeWidth = if (index == guideRings.lastIndex) 1.5.dp.toPx() else 1.dp.toPx()
                val alpha = if (index == guideRings.lastIndex) 0.36f else 0.18f
                drawCircle(
                    color = primaryColor.copy(alpha = alpha),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(
                        width = strokeWidth,
                        pathEffect = if (index == 1 || index == 2) PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) else null
                    )
                )
            }

            val tickLength = 9.dp.toPx()
            drawLine(
                color = secondaryColor.copy(alpha = 0.35f),
                start = Offset(center.x, center.y - maxRadius),
                end = Offset(center.x, center.y - maxRadius + tickLength),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = secondaryColor.copy(alpha = 0.35f),
                start = Offset(center.x, center.y + maxRadius - tickLength),
                end = Offset(center.x, center.y + maxRadius),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = secondaryColor.copy(alpha = 0.35f),
                start = Offset(center.x - maxRadius, center.y),
                end = Offset(center.x - maxRadius + tickLength, center.y),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = secondaryColor.copy(alpha = 0.35f),
                start = Offset(center.x + maxRadius - tickLength, center.y),
                end = Offset(center.x + maxRadius, center.y),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )

            listOf(wave1, wave2, wave3).forEach { wave ->
                val waveAlpha = ((1f - wave) * 0.42f).coerceIn(0f, 0.42f)
                val strokeW = (1f + (1f - wave) * 2.2f).dp.toPx()
                drawCircle(
                    color = primaryColor.copy(alpha = waveAlpha),
                    radius = maxRadius * wave,
                    center = center,
                    style = Stroke(width = strokeW)
                )
            }

            rotate(degrees = sweepAngle, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.78f to Color.Transparent,
                        1.0f to primaryColor.copy(alpha = 0.34f),
                        center = center
                    ),
                    startAngle = -75f,
                    sweepAngle = 75f,
                    useCenter = true,
                    topLeft = Offset(center.x - maxRadius, center.y - maxRadius),
                    size = Size(maxRadius * 2, maxRadius * 2)
                )

                val needleEnd = Offset(center.x + maxRadius, center.y)
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.25f),
                            secondaryColor.copy(alpha = 0.90f)
                        ),
                        start = center,
                        end = needleEnd
                    ),
                    start = center,
                    end = needleEnd,
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(color = secondaryColor, radius = 3.5.dp.toPx(), center = needleEnd)
                drawCircle(color = secondaryColor.copy(alpha = 0.28f), radius = 7.dp.toPx(), center = needleEnd)
            }

            // Real discovered peers only — emit phosphor ping halos when sweep passes their coordinates
            peerSlots.forEach { slot ->
                val rad = Math.toRadians(slot.angleDeg.toDouble())
                val pos = Offset(
                    x = (center.x + maxRadius * slot.radiusFraction * cos(rad)).toFloat(),
                    y = (center.y + maxRadius * slot.radiusFraction * sin(rad)).toFloat()
                )
                val pingIntensity = ShareRadarLayoutHelper.computeSweepPingIntensity(sweepAngle, slot.angleDeg)
                if (pingIntensity > 0.02f) {
                    val rippleR = (18f + (1f - pingIntensity) * 16f).dp.toPx()
                    drawCircle(
                        color = secondaryColor.copy(alpha = pingIntensity * 0.55f),
                        radius = rippleR,
                        center = pos,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }
        }

        // Central user beacon ring + avatar
        val centerCoreSize = if (isSenderMode) 44.dp else 54.dp
        Box(
            modifier = Modifier
                .size(centerCoreSize * beaconCoreRing)
                .clip(CircleShape)
                .border(
                    width = 1.5.dp,
                    color = primaryColor.copy(
                        alpha = ((1.40f - beaconCoreRing) * 1.4f).coerceIn(0f, 0.55f)
                    ),
                    shape = CircleShape
                )
        )

        Box(
            modifier = Modifier
                .size(centerCoreSize + 26.dp)
                .scale(beaconScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            primaryColor.copy(alpha = beaconGlowAlpha),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.scale(beaconScale)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f)),
                modifier = Modifier.size(centerCoreSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isSenderMode) Icons.Default.WifiTethering else Icons.Default.PhoneAndroid,
                        contentDescription = centerDeviceLabel,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(if (isSenderMode) 22.dp else 26.dp)
                    )
                }
            }
        }

        // Interactive tappable device avatars placed at real polar coordinates
        peerSlots.forEach { slot ->
            val rad = Math.toRadians(slot.angleDeg.toDouble())
            val offsetX = (maxRadiusPx * slot.radiusFraction * cos(rad)).roundToInt()
            val offsetY = (maxRadiusPx * slot.radiusFraction * sin(rad)).roundToInt()
            val pingIntensity = ShareRadarLayoutHelper.computeSweepPingIntensity(sweepAngle, slot.angleDeg)

            RadarPeerAvatarNode(
                slot = slot,
                pingIntensity = pingIntensity,
                compact = isSenderMode,
                onClick = if (onPeerClick != null) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPeerClick(slot.peer)
                    }
                } else {
                    null
                },
                modifier = Modifier.offset { IntOffset(offsetX, offsetY) }
            )
        }
    }
}

@Composable
private fun RadarPeerAvatarNode(
    slot: RadarPeerSlot,
    pingIntensity: Float,
    compact: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val peer = slot.peer
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val disableAnim = reducedMotion || motionStyle == MotionStyle.REDUCED
    val interactionSource = remember { MutableInteractionSource() }
    val entranceScale = remember(peer.deviceId) {
        Animatable(if (disableAnim) 1f else 0.45f)
    }
    LaunchedEffect(peer.deviceId, disableAnim, motionStyle) {
        if (disableAnim) {
            entranceScale.snapTo(1f)
        } else {
            entranceScale.animateTo(1f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))
        }
    }
    val popScale by animateFloatAsState(
        targetValue = if (disableAnim) 1f else 1f + (pingIntensity * 0.10f),
        animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion),
        label = "PeerPopScale"
    )

    val initials = remember(peer.deviceName) {
        peer.deviceName
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "TV" }
    }

    val avatarColor = when (peer.transportType) {
        PeerTransportType.WIFI_DIRECT -> MaterialTheme.colorScheme.tertiary
        PeerTransportType.NSD_MDNS -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }

    val nodeModifier = modifier
        .graphicsLayer {
            val s = popScale * entranceScale.value
            scaleX = s
            scaleY = s
            alpha = entranceScale.value.coerceIn(0f, 1f)
        }
        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .then(
            if (onClick != null) {
                Modifier
                    .applePressScale(interactionSource, pressedScale = 0.92f)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Connect to ${peer.deviceName}",
                        onClick = onClick
                    )
            } else {
                Modifier
            }
        )
        .testTag("radar_peer_avatar_${peer.deviceId}")

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = nodeModifier
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = (1.5f + pingIntensity * 1.2f).dp,
                    color = avatarColor.copy(alpha = (0.65f + pingIntensity * 0.35f).coerceIn(0f, 1f))
                ),
                shadowElevation = 4.dp,
                modifier = Modifier.size(if (compact) 42.dp else 48.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.background(avatarColor.copy(alpha = 0.16f + pingIntensity * 0.14f))
                ) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (peer.fileCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .offset(x = 4.dp, y = (-3).dp)
                        .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                ) {
                    Text(
                        text = peer.fileCount.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(3.dp))

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
            border = BorderStroke(0.75.dp, avatarColor.copy(alpha = 0.4f))
        ) {
            Text(
                text = peer.deviceName,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = if (compact) 74.dp else 88.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoveryChannelsBar(
    discoveryStatus: ShareDiscoveryStatus,
    onRequestNearbyPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        DiscoveryChannelChip(
            label = if (discoveryStatus.hasNearbyPermission) {
                if (discoveryStatus.wifiDirectActive) "Wi-Fi Direct" else "P2P Standby"
            } else {
                "Enable Wi-Fi Direct"
            },
            active = discoveryStatus.wifiDirectActive,
            onClick = if (!discoveryStatus.hasNearbyPermission) onRequestNearbyPermission else null
        )
        DiscoveryChannelChip(
            label = "mDNS",
            active = discoveryStatus.nsdActive
        )
        DiscoveryChannelChip(
            label = "Local UDP",
            active = discoveryStatus.udpActive
        )
    }
}

@Composable
private fun DiscoveryChannelChip(
    label: String,
    active: Boolean,
    onClick: (() -> Unit)? = null
) {
    val dotColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Surface(
        shape = CircleShape,
        color = if (active) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = ToWatchGlass.optionalCardBorder(),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (onClick != null) {
                    Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun NearbyWifiPermissionCard(
    onGrantClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        shape = ToWatchGlass.CardShape,
        colors = ToWatchGlass.outlinedCardColors(emphasized = true),
        border = ToWatchGlass.cardBorder(),
        modifier = modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isCompactWidth = maxWidth < 360.dp
            if (isCompactWidth) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ToWatchGlass.CardPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                            modifier = Modifier.size(ToWatchGlass.BadgeSize)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.WifiTethering,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(ToWatchGlass.BadgeIconSize)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.radar_nearby_permission_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.radar_nearby_permission_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = onGrantClick,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .testTag("radar_grant_nearby_btn")
                    ) {
                        Text(
                            text = stringResource(R.string.radar_grant_nearby),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ToWatchGlass.CardPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                        modifier = Modifier.size(ToWatchGlass.BadgeSize)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.WifiTethering,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(ToWatchGlass.BadgeIconSize)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.radar_nearby_permission_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.radar_nearby_permission_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    FilledTonalButton(
                        onClick = onGrantClick,
                        shape = CircleShape,
                        modifier = Modifier
                            .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                            .testTag("radar_grant_nearby_btn")
                    ) {
                        Text(
                            text = stringResource(R.string.radar_grant_nearby),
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
fun RealDiscoveredPeersListSection(
    discoveredPeers: List<ShareDevicePeer>,
    isSenderMode: Boolean,
    onPeerActionClick: ((ShareDevicePeer) -> Unit)? = null
) {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    AnimatedVisibility(
        visible = discoveredPeers.isNotEmpty(),
        enter = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedEnter else {
            fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 220)) +
                scaleIn(initialScale = 0.95f, animationSpec = MotionSpecs.adaptiveRevealSpring(motionStyle, reducedMotion))
        },
        exit = if (reducedMotion || motionStyle == MotionStyle.REDUCED) MotionSpecs.reducedExit else {
            fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 150))
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (isSenderMode) {
                    "Nearby Receivers on Radar (${discoveredPeers.size})"
                } else {
                    "Nearby Senders Detected (${discoveredPeers.size})"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )

            discoveredPeers.forEach { peer ->
                OutlinedCard(
                    shape = ToWatchGlass.CardShape,
                    colors = ToWatchGlass.outlinedCardColors(),
                    border = ToWatchGlass.cardBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(ToWatchGlass.CardPadding),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(ToWatchGlass.BadgeSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (peer.transportType == PeerTransportType.WIFI_DIRECT) {
                                            Icons.Default.Devices
                                        } else {
                                            Icons.Default.Wifi
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(ToWatchGlass.BadgeIconSize)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = peer.deviceName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = buildString {
                                    append(peer.transportType.label)
                                    if (peer.role == PeerRole.SENDER && peer.fileCount > 0) {
                                        append(" • ${peer.fileCount} video(s)")
                                        if (peer.totalBytes > 0L) {
                                            append(" (${MediaRepository.formatBytes(peer.totalBytes)})")
                                        }
                                    } else if (peer.ipAddress.isNotBlank()) {
                                        append(" • ${peer.ipAddress}")
                                    }
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        if (!isSenderMode && onPeerActionClick != null) {
                            Button(
                                onClick = { onPeerActionClick(peer) },
                                shape = CircleShape,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                                    .testTag("radar_connect_peer_${peer.deviceId}")
                            ) {
                                Text("Request", maxLines = 1, softWrap = false)
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = peer.transportType.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AwaitingApprovalView(
    peerName: String,
    ip: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        OutlinedCard(
            shape = ToWatchGlass.CardShape,
            colors = ToWatchGlass.outlinedCardColors(emphasized = true),
            border = ToWatchGlass.cardBorder(),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.HourglassTop,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.radar_awaiting_approval_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Sent receive request to $peerName ($ip). Ask the sender to tap Accept.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)

                OutlinedButton(
                    onClick = onCancel,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                        .testTag("radar_cancel_awaiting_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cancel Request")
                }
            }
        }
    }
}

@Composable
fun IncomingTransferRequestDialog(
    request: IncomingTransferRequest,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(request.requestId) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    AlertDialog(
        onDismissRequest = onDecline,
        shape = ToWatchGlass.DialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = stringResource(R.string.radar_incoming_request_title),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${request.requesterName} wants to connect via Radar and receive ${request.fileCount} video(s) (${MediaRepository.formatBytes(request.totalBytes)}).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (request.requesterIp.isNotBlank()) {
                    Text(
                        text = "Device IP: ${request.requesterIp}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAccept()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .testTag("sender_accept_request_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.radar_accept_transfer))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDecline()
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .defaultMinSize(minHeight = ToWatchGlass.ButtonMinHeight)
                    .testTag("sender_decline_request_btn")
            ) {
                Text(stringResource(R.string.radar_decline_transfer))
            }
        }
    )
}
