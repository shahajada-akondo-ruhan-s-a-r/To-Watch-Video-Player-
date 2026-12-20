package com.example.ui.components

import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.player.ToWatchPlayerManager
import com.example.ui.theme.tvFocusHighlight
import kotlin.math.roundToInt

/**
 * In-app draggable floating mini video player overlay that works without requiring
 * system PiP permission or leaving the app.
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniFloatingVideoPlayer(
    playerManager: ToWatchPlayerManager,
    title: String,
    isPlaying: Boolean,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var showOverlayControls by remember { mutableStateOf(true) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val cardWidth = 240.dp
        val cardHeight = 148.dp
        val margin = 12.dp
        val maxOffsetX = with(density) { (maxWidth - cardWidth - margin * 2).coerceAtLeast(0.dp).toPx() }
        val maxOffsetY = with(density) { (maxHeight - cardHeight - margin * 2 - 84.dp).coerceAtLeast(0.dp).toPx() }

        var offsetX by remember(maxOffsetX) { mutableFloatStateOf(maxOffsetX) }
        var offsetY by remember(maxOffsetY) { mutableFloatStateOf(maxOffsetY) }

        LaunchedEffect(maxOffsetX, maxOffsetY) {
            offsetX = offsetX.coerceIn(0f, maxOffsetX)
            offsetY = offsetY.coerceIn(0f, maxOffsetY)
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color.Black,
            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
            shadowElevation = 12.dp,
            modifier = Modifier
                .offset { IntOffset((offsetX + with(density) { margin.toPx() }).roundToInt(), (offsetY + with(density) { margin.toPx() }).roundToInt()) }
                .size(width = cardWidth, height = cardHeight)
                .clip(RoundedCornerShape(18.dp))
                .pointerInput(maxOffsetX, maxOffsetY) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX = (offsetX + dragAmount.x).coerceIn(0f, maxOffsetX)
                        offsetY = (offsetY + dragAmount.y).coerceIn(0f, maxOffsetY)
                    }
                }
                .clickable { showOverlayControls = !showOverlayControls }
                .testTag("mini_floating_video_player")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(R.layout.player_view_texture, null) as PlayerView).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            player = playerManager.exoPlayer
                        }
                    },
                    update = { pv ->
                        if (pv.player !== playerManager.exoPlayer) {
                            pv.player = playerManager.exoPlayer
                        }
                    },
                    onRelease = { pv ->
                        if (pv.player === playerManager.exoPlayer) {
                            pv.player = null
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Top title scrim
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent))
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 4.dp)
                    )
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .tvFocusHighlight(shape = CircleShape)
                            .testTag("mini_popup_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Bottom quick controls
                if (showOverlayControls) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { playerManager.togglePlayPause() },
                            modifier = Modifier
                                .size(48.dp)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("mini_popup_play_pause_btn")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = onExpand,
                            modifier = Modifier
                                .size(48.dp)
                                .tvFocusHighlight(shape = CircleShape)
                                .testTag("mini_popup_expand_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInFull,
                                contentDescription = stringResource(R.string.expand_player),
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
