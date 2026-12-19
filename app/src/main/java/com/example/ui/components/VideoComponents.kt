package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.security.SecureVaultManager
import com.example.ui.theme.LocalIsAmoledTheme
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.MotionStyle
import com.example.ui.theme.ToWatchGlass
import com.example.ui.theme.tvFocusHighlight
import com.example.ui.theme.applePressScale
import com.example.ui.theme.subtleShimmerPlaceholder

fun formatResolutionBadge(video: VideoEntity): String? {
    var w = video.width
    var h = video.height
    val res = video.resolution.trim()

    // If w or h is 0, parse from resolution string (e.g. "768x432", "1920x1080")
    if ((w <= 0 || h <= 0) && res.contains("x", ignoreCase = true)) {
        val parts = res.split(Regex("[xX]"))
        if (parts.size == 2) {
            w = parts[0].trim().toIntOrNull() ?: 0
            h = parts[1].trim().toIntOrNull() ?: 0
        }
    }

    val hasDims = w > 0 && h > 0
    val minDim = if (hasDims) minOf(w, h) else maxOf(w, h)
    val maxDim = maxOf(w, h)

    return if (hasDims) {
        when {
            maxDim >= 3800 || minDim >= 2000 -> "4K UHD"
            maxDim >= 2400 || minDim >= 1350 -> "2K QHD"
            maxDim >= 1800 || minDim >= 950 -> "FHD 1080p"
            maxDim >= 1200 || minDim >= 650 -> "HD 720p"
            maxDim >= 700 || minDim >= 400 -> "480p SD"
            maxDim >= 450 || minDim >= 300 -> "360p SD"
            else -> "${minDim}p"
        }
    } else {
        when {
            res.contains("4K", ignoreCase = true) || res.contains("2160", ignoreCase = true) -> "4K UHD"
            res.contains("2K", ignoreCase = true) || res.contains("1440", ignoreCase = true) -> "2K QHD"
            res.contains("1080", ignoreCase = true) -> "FHD 1080p"
            res.contains("720", ignoreCase = true) -> "HD 720p"
            res.contains("480", ignoreCase = true) -> "480p SD"
            res.contains("360", ignoreCase = true) -> "360p SD"
            res.isNotBlank() && !res.equals("Auto", ignoreCase = true) && !res.equals("0 x 0", ignoreCase = true) && !res.equals("0x0", ignoreCase = true) -> res
            else -> null
        }
    }
}

/**
 * Concise VLC / MX-Player-style resolution tag for thumbnail corner pills
 * (e.g. "4K", "2K", "1080p", "720p", "480p", "360p", "SD").
 */
fun formatCompactResolutionTag(video: VideoEntity): String? {
    var w = video.width
    var h = video.height
    val res = video.resolution.trim()

    if ((w <= 0 || h <= 0) && res.contains("x", ignoreCase = true)) {
        val parts = res.split(Regex("[xX]"))
        if (parts.size == 2) {
            w = parts[0].trim().toIntOrNull() ?: 0
            h = parts[1].trim().toIntOrNull() ?: 0
        }
    }

    val hasDims = w > 0 && h > 0
    val minDim = if (hasDims) minOf(w, h) else maxOf(w, h)
    val maxDim = maxOf(w, h)

    return if (hasDims) {
        when {
            maxDim >= 3800 || minDim >= 2000 -> "4K"
            maxDim >= 2400 || minDim >= 1350 -> "2K"
            maxDim >= 1800 || minDim >= 950 -> "1080p"
            maxDim >= 1200 || minDim >= 650 -> "720p"
            maxDim >= 700 || minDim >= 400 -> "480p"
            maxDim >= 450 || minDim >= 300 -> "360p"
            else -> "${minDim}p"
        }
    } else {
        when {
            res.contains("4K", ignoreCase = true) || res.contains("2160", ignoreCase = true) -> "4K"
            res.contains("2K", ignoreCase = true) || res.contains("1440", ignoreCase = true) -> "2K"
            res.contains("1080", ignoreCase = true) -> "1080p"
            res.contains("720", ignoreCase = true) -> "720p"
            res.contains("480", ignoreCase = true) -> "480p"
            res.contains("360", ignoreCase = true) -> "360p"
            res.equals("SD", ignoreCase = true) || res.equals("HD", ignoreCase = true) -> res.uppercase()
            else -> null
        }
    }
}

fun formatVideoFormatBadge(format: String): String? {
    val clean = format.trim().uppercase()
    return if (clean.isNotBlank() && clean != "UNKNOWN") clean else null
}

fun detectHdrBadge(video: VideoEntity): String? {
    val combined = "${video.title} ${video.filename} ${video.resolution}".uppercase()
    return when {
        combined.contains("HDR10+") || combined.contains("HDR 10+") -> "HDR10+"
        combined.contains("HDR10") || combined.contains("HDR 10") -> "HDR10"
        combined.contains("DOLBY VISION") || combined.contains("DV ") || combined.contains(".DV.") -> "DV"
        Regex("\\bHDR\\b").containsMatchIn(combined) -> "HDR"
        Regex("\\b10BIT\\b|\\b10-BIT\\b").containsMatchIn(combined) -> "10-BIT"
        else -> null
    }
}

fun detectFrameRateBadge(video: VideoEntity): String? {
    val combined = "${video.title} ${video.filename} ${video.resolution}".lowercase()
    return when {
        combined.contains("120fps") || combined.contains("120 fps") || combined.contains("120hz") -> "120 FPS"
        combined.contains("60fps") || combined.contains("60 fps") || combined.contains("p60") || combined.contains("60hz") -> "60 FPS"
        else -> null
    }
}

@Composable
fun FrostedGlassBadge(
    text: String,
    textColor: Color,
    backgroundColor: Color,
    borderColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight = FontWeight.Bold,
    paddingHorizontal: androidx.compose.ui.unit.Dp = 5.dp,
    paddingVertical: androidx.compose.ui.unit.Dp = 2.dp,
    borderWidth: androidx.compose.ui.unit.Dp = 0.65.dp,
    cornerShape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(4.dp),
    modifier: Modifier = Modifier
) {
    Surface(
        color = backgroundColor,
        shape = cornerShape,
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = fontSize,
            fontWeight = fontWeight,
            letterSpacing = 0.2.sp,
            modifier = Modifier.padding(horizontal = paddingHorizontal, vertical = paddingVertical)
        )
    }
}

@Composable
fun VideoThumbnail(
    video: VideoEntity,
    modifier: Modifier = Modifier,
    showDuration: Boolean = false,
    showBadges: Boolean = true,
    showProgressBar: Boolean = true,
    enableAmbientBlur: Boolean = false,
    isCompact: Boolean = false,
    cornerShape: androidx.compose.ui.graphics.Shape = ToWatchGlass.ThumbShape
) {
    val context = LocalContext.current
    val reducedMotion = LocalReducedMotion.current
    val customOverride = video.customThumbnailUri?.takeIf {
        it.isNotBlank() && !it.contains("/smart_thumbnails/rep_")
    }
    val isVaultVideo = video.isHidden ||
        video.id.startsWith("vault_") ||
        video.uri.endsWith(".enc", ignoreCase = true)
    val vault = remember(context) { SecureVaultManager.getInstance(context) }
    val sessionUnlocked = isVaultVideo && vault.isSessionUnlocked
    val sessionNonce = if (sessionUnlocked) vault.unlockedSessionNonce else 0

    val imageRequest = remember(
        video.id,
        video.uri,
        customOverride,
        video.width,
        video.height,
        reducedMotion,
        isVaultVideo,
        sessionUnlocked,
        sessionNonce
    ) {
        if (isVaultVideo) {
            val encThumbUri = customOverride?.takeIf { it.endsWith(".enc", ignoreCase = true) }
            val vaultModel: Any? = if (sessionUnlocked && encThumbUri != null) {
                VaultThumbnailKey(
                    vaultVideoId = video.id,
                    thumbUri = encThumbUri,
                    sessionNonce = sessionNonce
                )
            } else {
                null
            }
            ImageRequest.Builder(context)
                .data(vaultModel)
                .size(448, 252)
                .diskCachePolicy(CachePolicy.DISABLED)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .crossfade(if (reducedMotion) 0 else 150)
                .build()
        } else {
            val model: Any = customOverride ?: VideoThumbnailKey(
                uri = video.uri,
                width = video.width,
                height = video.height
            )
            ImageRequest.Builder(context)
                .data(model)
                .size(448, 252)
                .crossfade(if (reducedMotion) 0 else 180)
                .build()
        }
    }
    val painter = rememberAsyncImagePainter(model = imageRequest)

    // Pre-computed static sizes — zero post-layout onSizeChanged double recomposition on 60/120Hz scroll
    val badgeFontSize = if (isCompact) 8.5.sp else 9.5.sp
    val badgePadH = if (isCompact) 4.dp else 5.5.dp
    val badgePadV = if (isCompact) 1.5.dp else 2.dp
    val badgeCorner = remember(isCompact) { RoundedCornerShape(if (isCompact) 3.dp else 4.dp) }
    val outerPadH = if (isCompact) 4.dp else 6.dp
    val outerPadV = if (isCompact) 3.5.dp else 5.dp

    val durationFontSize = if (isCompact) 9.sp else 10.sp
    val durationPadH = if (isCompact) 4.dp else 5.5.dp
    val durationPadV = if (isCompact) 1.5.dp else 2.dp

    // Known metadata aspect ratio check avoids waiting on intrinsicSize re-layout pass when width/height exist
    val knownNonStandardAspect = remember(video.id, video.width, video.height) {
        if (video.width > 0 && video.height > 0) {
            VideoNativeThumbnailFetcher.needsAmbientBackdrop(
                imageWidth = video.width.toFloat(),
                imageHeight = video.height.toFloat(),
                containerWidth = 16f,
                containerHeight = 9f
            )
        } else {
            false
        }
    }

    Box(
        modifier = modifier
            .clip(cornerShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        val painterState = painter.state
        val intrinsic = painter.intrinsicSize
        val showAmbientBackdrop = knownNonStandardAspect || (
            intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f &&
                VideoNativeThumbnailFetcher.needsAmbientBackdrop(
                    imageWidth = intrinsic.width,
                    imageHeight = intrinsic.height,
                    containerWidth = 16f,
                    containerHeight = 9f
                )
            )

        if (painterState is AsyncImagePainter.State.Loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .subtleShimmerPlaceholder(active = true)
            )
        } else if (painterState is AsyncImagePainter.State.Error) {
            Icon(
                imageVector = Icons.Default.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(if (isCompact) 20.dp else 30.dp)
            )
        }

        // Layer 1: Tonal backdrop for non-16:9 thumbnails without heavy per-item scroll GPU blur
        if (showAmbientBackdrop) {
            Image(
                painter = painter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = if (enableAmbientBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.50f else 0.24f,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (enableAmbientBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(20.dp)
                        else Modifier
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
            )
        }

        // Layer 2: Crisp uncropped Fit foreground when aspect ratio differs, or full-bleed Crop when ~16:9 matches
        Image(
            painter = painter,
            contentDescription = video.title,
            contentScale = if (showAmbientBackdrop) ContentScale.Fit else ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle bottom scrim cached cleanly with zero reallocation on scroll
        if (showDuration && video.duration > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val safeEndY = size.height.coerceAtLeast(1f)
                        val scrim = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f)),
                            startY = safeEndY * 0.65f,
                            endY = safeEndY
                        )
                        onDrawBehind {
                            if (size.width > 0f && size.height > 0f) {
                                drawRect(brush = scrim)
                            }
                        }
                    }
            )
        }

        // Single clean top-left resolution pill
        if (showBadges && !isCompact) {
            val compactResolution = remember(video.id, video.width, video.height, video.resolution) {
                formatCompactResolutionTag(video)
            }
            if (!compactResolution.isNullOrBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.64f),
                    shape = badgeCorner,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(horizontal = outerPadH, vertical = outerPadV)
                ) {
                    Text(
                        text = compactResolution,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = badgeFontSize,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.2.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                        ),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = badgePadH, vertical = badgePadV)
                    )
                }
            }
        }

        // Compact borderless duration tag
        if (showDuration && video.duration > 0) {
            val durationLabel = remember(video.id, video.duration) {
                MediaRepository.formatDuration(video.duration)
            }
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = badgeCorner,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = outerPadH, vertical = outerPadV)
            ) {
                Text(
                    text = durationLabel,
                    style = TextStyle(
                        color = Color.White,
                        fontSize = durationFontSize,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.2.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    ),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = durationPadH, vertical = durationPadV)
                )
            }
        }

        // Slim Playback Progress Bar (Bottom)
        if (showProgressBar && video.duration > 0 && video.playbackPosition > 0) {
            val rawProgress = (video.playbackPosition.toFloat() / video.duration.toFloat()).coerceIn(0f, 1f)
            val animatedProgress by animateFloatAsState(
                targetValue = rawProgress,
                animationSpec = MotionSpecs.motionSpring(reducedMotion),
                label = "thumb_progress"
            )
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .align(Alignment.BottomCenter),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.25f)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoGridCard(
    video: VideoEntity,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onSelectToggle: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    displayConfig: VideoDisplayConfig = VideoDisplayConfig(),
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val disableMotion = reducedMotion || motionStyle == MotionStyle.REDUCED
    val interactionSource = remember { MutableInteractionSource() }
    val sizeText = remember(video.id, video.fileSize) { MediaRepository.formatBytes(video.fileSize) }
    val formatText = remember(video.id, video.format) { formatVideoFormatBadge(video.format) }
    val durationText = remember(video.id, video.duration) {
        if (video.duration > 0) MediaRepository.formatDuration(video.duration) else null
    }
    val resText = remember(video.id, video.width, video.height, video.resolution) {
        formatCompactResolutionTag(video)
    }

    val baseCardColors = ToWatchGlass.cardColors(emphasized = isSelected)
    val animatedContainerColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f) else baseCardColors.containerColor,
        animationSpec = MotionSpecs.colorMorphSpec(motionStyle, reducedMotion),
        label = "grid_card_container"
    )
    val thumbSelectScale by animateFloatAsState(
        targetValue = if (isSelected && !disableMotion) 0.955f else 1f,
        animationSpec = MotionSpecs.adaptiveGlideSpring(motionStyle, reducedMotion),
        label = "grid_thumb_select_scale"
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusHighlight(shape = ToWatchGlass.CardShape)
            .applePressScale(interactionSource)
            .clip(ToWatchGlass.CardShape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (isSelectionMode) onSelectToggle() else onClick()
                },
                onLongClick = onLongClick?.let { longAction ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        longAction()
                    }
                }
            )
            .testTag("video_grid_card_${video.id}"),
        shape = ToWatchGlass.CardShape,
        colors = CardDefaults.cardColors(
            containerColor = animatedContainerColor,
            contentColor = baseCardColors.contentColor
        ),
        border = ToWatchGlass.optionalCardBorder(selected = isSelected),
        elevation = ToWatchGlass.cardElevation(emphasized = isSelected)
    ) {
        Column {
            if (displayConfig.showThumbnails) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                ) {
                    VideoThumbnail(
                        video = video,
                        showDuration = displayConfig.showDuration,
                        showBadges = displayConfig.showResolution,
                        showProgressBar = displayConfig.showProgressBar,
                        cornerShape = if (isSelected) RoundedCornerShape(16.dp) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = thumbSelectScale
                                scaleY = thumbSelectScale
                            }
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isSelectionMode,
                        enter = if (disableMotion) MotionSpecs.reducedEnter else {
                            fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 150)) +
                                scaleIn(initialScale = 0.68f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))
                        },
                        exit = if (disableMotion) MotionSpecs.reducedExit else {
                            fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 120)) + scaleOut(targetScale = 0.70f)
                        },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                    ) {
                        SelectionCheckBadge(
                            selected = isSelected,
                            onDarkBackdrop = true,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectToggle()
                            }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (isSelectionMode && !displayConfig.showThumbnails) {
                        SelectionCheckBadge(
                            selected = isSelected,
                            onDarkBackdrop = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectToggle()
                            }
                        )
                    }

                    AnimatedVisibility(
                        visible = !isSelectionMode,
                        enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(150)) + scaleIn(initialScale = 0.85f),
                        exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(110)) + scaleOut(targetScale = 0.85f)
                    ) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onMoreClick()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("video_more_btn_${video.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "More Options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                val metaParts = buildList {
                    if (!displayConfig.showThumbnails && displayConfig.showDuration && durationText != null) add(durationText)
                    if (!displayConfig.showThumbnails && displayConfig.showResolution && resText != null) add(resText)
                    if (displayConfig.showFormat && formatText != null) add(formatText)
                    if (displayConfig.showSize) add(sizeText)
                    if (displayConfig.showFolder && video.folderName.isNotBlank()) add(video.folderName)
                }
                if (metaParts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 6.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoListRow(
    video: VideoEntity,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onSelectToggle: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    showContainer: Boolean = true,
    displayConfig: VideoDisplayConfig = VideoDisplayConfig(),
    horizontalMargin: androidx.compose.ui.unit.Dp = 16.dp,
    verticalMargin: androidx.compose.ui.unit.Dp = 5.dp,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val disableMotion = reducedMotion || motionStyle == MotionStyle.REDUCED
    val interactionSource = remember { MutableInteractionSource() }
    val sizeLabel = remember(video.id, video.fileSize) { MediaRepository.formatBytes(video.fileSize) }
    val formatLabel = remember(video.id, video.format) { formatVideoFormatBadge(video.format) }
    val resLabel = remember(video.id, video.width, video.height, video.resolution) {
        formatCompactResolutionTag(video)
    }
    val durationLabel = remember(video.id, video.duration) {
        if (video.duration > 0) MediaRepository.formatDuration(video.duration) else null
    }

    val rowContent: @Composable () -> Unit = {
        Row(
            modifier = (if (showContainer) Modifier else modifier.tvFocusHighlight(shape = ToWatchGlass.RowShape).applePressScale(interactionSource, pressedScale = 0.982f))
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (isSelectionMode) onSelectToggle() else onClick()
                    },
                    onLongClick = onLongClick?.let { longAction ->
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            longAction()
                        }
                    }
                )
                .padding(horizontal = if (showContainer) 14.dp else 12.dp, vertical = 12.dp)
                .then(if (!showContainer) Modifier.testTag("video_list_row_${video.id}") else Modifier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedVisibility(
                visible = isSelectionMode,
                enter = if (disableMotion) MotionSpecs.reducedEnter else {
                    expandHorizontally(expandFrom = Alignment.Start) +
                        fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 150)) +
                        scaleIn(initialScale = 0.74f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))
                },
                exit = if (disableMotion) MotionSpecs.reducedExit else {
                    shrinkHorizontally(shrinkTowards = Alignment.Start) +
                        fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 120)) +
                        scaleOut(targetScale = 0.78f)
                }
            ) {
                SelectionCheckBadge(
                    selected = isSelected,
                    onDarkBackdrop = false,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectToggle()
                    },
                    modifier = Modifier.padding(end = 2.dp)
                )
            }

            val rowThumbScale by animateFloatAsState(
                targetValue = if (isSelected && !disableMotion) 0.94f else 1f,
                animationSpec = MotionSpecs.adaptiveGlideSpring(motionStyle, reducedMotion),
                label = "row_thumb_select_scale"
            )
            if (displayConfig.showThumbnails) {
                Box(
                    modifier = Modifier
                        .width(ToWatchGlass.ListThumbnailWidth)
                        .height(ToWatchGlass.ListThumbnailHeight)
                        .graphicsLayer {
                            scaleX = rowThumbScale
                            scaleY = rowThumbScale
                        }
                ) {
                    VideoThumbnail(
                        video = video,
                        showDuration = displayConfig.showDuration,
                        showBadges = false,
                        showProgressBar = displayConfig.showProgressBar,
                        isCompact = false,
                        cornerShape = ToWatchGlass.ThumbShape,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                Surface(
                    shape = ToWatchGlass.ThumbShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val pills = buildList {
                    if (!displayConfig.showThumbnails && displayConfig.showDuration && durationLabel != null) {
                        add(durationLabel)
                    }
                    if (displayConfig.showSize) add(sizeLabel)
                    if (displayConfig.showResolution && resLabel != null) add(resLabel)
                    if (displayConfig.showFormat && formatLabel != null) add(formatLabel)
                }

                if (pills.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        pills.take(3).forEach { pillText ->
                            MetadataPillTag(text = pillText)
                        }
                    }
                }

                if (displayConfig.showFolder && video.folderName.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = video.folderName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (video.category != "Other") {
                            Text(
                                text = " • ${video.category}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = !isSelectionMode,
                enter = if (reducedMotion) MotionSpecs.reducedEnter else fadeIn(tween(150)) + scaleIn(initialScale = 0.85f),
                exit = if (reducedMotion) MotionSpecs.reducedExit else fadeOut(tween(110)) + scaleOut(targetScale = 0.85f)
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onMoreClick()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("video_more_btn_${video.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showContainer) {
        val animatedRowColor by animateColorAsState(
            targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f) else MaterialTheme.colorScheme.surfaceContainer,
            animationSpec = MotionSpecs.colorMorphSpec(motionStyle, reducedMotion),
            label = "row_container_color"
        )
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalMargin, vertical = verticalMargin)
                .tvFocusHighlight(shape = ToWatchGlass.RowShape)
                .applePressScale(interactionSource, pressedScale = 0.982f)
                .clip(ToWatchGlass.RowShape)
                .testTag("video_list_row_${video.id}"),
            shape = ToWatchGlass.RowShape,
            color = animatedRowColor,
            shadowElevation = 0.dp,
            border = ToWatchGlass.optionalCardBorder(selected = isSelected)
        ) {
            rowContent()
        }
    } else {
        rowContent()
    }
}

@Composable
fun SelectionCheckBadge(
    selected: Boolean,
    onDarkBackdrop: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val disableMotion = reducedMotion || motionStyle == MotionStyle.REDUCED
    val interactionSource = remember { MutableInteractionSource() }
    val popScale by animateFloatAsState(
        targetValue = if (selected && !disableMotion) 1.10f else 1f,
        animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion),
        label = "selection_badge_pop"
    )
    val circleColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.primary
            onDarkBackdrop -> Color.Black.copy(alpha = 0.48f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = MotionSpecs.colorMorphSpec(motionStyle, reducedMotion),
        label = "selection_badge_bg"
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .applePressScale(interactionSource, pressedScale = 0.88f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = 22.dp),
                role = Role.Checkbox,
                onClick = onClick
            )
            .semantics {
                toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = circleColor,
            border = BorderStroke(
                width = if (selected) 0.dp else 1.5.dp,
                color = when {
                    selected -> Color.Transparent
                    onDarkBackdrop -> Color.White.copy(alpha = 0.88f)
                    else -> MaterialTheme.colorScheme.outline
                }
            ),
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = popScale
                    scaleY = popScale
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedVisibility(
                    visible = selected,
                    enter = if (disableMotion) MotionSpecs.reducedEnter else {
                        fadeIn(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 120)) +
                            scaleIn(initialScale = 0.45f, animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion))
                    },
                    exit = if (disableMotion) MotionSpecs.reducedExit else {
                        fadeOut(MotionSpecs.adaptiveTween(motionStyle, reducedMotion, 90)) + scaleOut(targetScale = 0.5f)
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun MetadataPillTag(
    text: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun EmptyVideosPlaceholder(
    onImportClick: () -> Unit,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val importInteraction = remember { MutableInteractionSource() }
    var isVisible by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(reducedMotion) {
        isVisible = true
    }

    val haloScale = if (reducedMotion) {
        1f
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "empty_videos_halo")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900),
                repeatMode = RepeatMode.Reverse
            ),
            label = "empty_videos_halo_scale"
        )
        animated
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = if (reducedMotion) MotionSpecs.reducedEnter else {
            fadeIn(tween(240)) +
                slideInVertically(animationSpec = MotionSpecs.CupertinoOffsetSpring) { (it * 0.06f).toInt() } +
                scaleIn(initialScale = 0.97f, animationSpec = MotionSpecs.CupertinoFloatSpring)
        }
    ) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            shape = ToWatchGlass.CardShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            shadowElevation = 0.dp,
            border = ToWatchGlass.optionalCardBorder()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(66.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .graphicsLayer {
                                scaleX = haloScale
                                scaleY = haloScale
                            }
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                    )
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(30.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "No Local Videos Found",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Videos saved on your device will automatically appear here. You can also pick and play any video file directly from device storage or downloads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onImportClick()
                    },
                    interactionSource = importInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ToWatchGlass.ButtonMinHeight)
                        .applePressScale(importInteraction, pressedScale = 0.975f)
                        .testTag("empty_open_file_btn"),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Video File", fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onScanClick()
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("empty_rescan_btn")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Rescan Storage", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun MinimalEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    val reducedMotion = LocalReducedMotion.current
    val actionInteraction = remember { MutableInteractionSource() }
    var isVisible by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(reducedMotion) {
        isVisible = true
    }
    val haloScale = if (reducedMotion) {
        1f
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "minimal_empty_halo")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2000),
                repeatMode = RepeatMode.Reverse
            ),
            label = "minimal_empty_halo_scale"
        )
        animated
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = isVisible,
            enter = if (reducedMotion) MotionSpecs.reducedEnter else {
                fadeIn(tween(220)) +
                    slideInVertically(animationSpec = MotionSpecs.CupertinoOffsetSpring) { (it * 0.06f).toInt() } +
                    scaleIn(initialScale = 0.96f, animationSpec = MotionSpecs.CupertinoFloatSpring)
            }
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.widthIn(max = 340.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = ToWatchGlass.optionalCardBorder(),
                    modifier = Modifier
                        .size(58.dp)
                        .graphicsLayer {
                            scaleX = haloScale
                            scaleY = haloScale
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (!actionLabel.isNullOrBlank() && onActionClick != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    FilledTonalButton(
                        onClick = onActionClick,
                        interactionSource = actionInteraction,
                        shape = CircleShape,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .applePressScale(actionInteraction, pressedScale = 0.965f)
                    ) {
                        Text(actionLabel, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
