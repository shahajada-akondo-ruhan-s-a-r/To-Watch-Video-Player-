package com.example.ui.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry

/**
 * Apple / Cupertino-inspired fluid motion tokens for 60/120Hz Compose UI.
 * Uses critically-damped springs, GPU-only graphicsLayer transforms, and
 * automatic scaling down when system Reduced Motion (Animator Duration Scale = 0) is active.
 */
object MotionSpecs {

    val CupertinoFloatSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 420f
    )

    val CupertinoGlideSpring = spring<Float>(
        dampingRatio = 0.84f,
        stiffness = 480f
    )

    val CupertinoDetentSpring = spring<Float>(
        dampingRatio = 0.70f,
        stiffness = 540f
    )

    val CupertinoRevealSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 460f
    )

    val CupertinoBounceSpring = spring<Float>(
        dampingRatio = 0.72f,
        stiffness = 460f
    )

    val CupertinoOffsetSpring = spring<IntOffset>(
        dampingRatio = 0.88f,
        stiffness = 380f
    )

    val CupertinoSheetSpring = spring<IntOffset>(
        dampingRatio = 0.88f,
        stiffness = 430f
    )

    val CupertinoDpSpring = spring<Dp>(
        dampingRatio = 0.86f,
        stiffness = 420f
    )

    fun computeDockPillOffsetPx(
        animatedSlotIndex: Float,
        slotWidthPx: Float,
        pillWidthPx: Float
    ): Float {
        if (slotWidthPx <= 0f) return 0f
        return animatedSlotIndex * slotWidthPx + (slotWidthPx - pillWidthPx) / 2f
    }

    fun computeDockPillGlideStretch(
        animatedSlotIndex: Float,
        targetSlotIndex: Int
    ): Float {
        val distance = kotlin.math.abs(animatedSlotIndex - targetSlotIndex.toFloat())
        return 1f + (distance.coerceIn(0f, 1.2f) * 0.14f)
    }

    fun <T> motionSpring(
        reducedMotion: Boolean,
        dampingRatio: Float = 0.86f,
        stiffness: Float = 420f
    ): FiniteAnimationSpec<T> = if (reducedMotion) snap() else spring(dampingRatio, stiffness)

    fun <T> motionTween(
        reducedMotion: Boolean,
        durationMillis: Int = 200,
        easing: Easing = FastOutSlowInEasing
    ): FiniteAnimationSpec<T> = if (reducedMotion) snap() else tween(durationMillis, easing = easing)

    // iOS-style horizontal push/pop transitions with subtle parallax & depth fade
    val pushEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideIntoContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.Left,
            animationSpec = CupertinoOffsetSpring
        ) + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing))
    }

    val pushExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutOfContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.Left,
            animationSpec = CupertinoOffsetSpring,
            targetOffset = { fullOffset -> (fullOffset * 0.28f).toInt() }
        ) + fadeOut(animationSpec = tween(200))
    }

    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideIntoContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.Right,
            animationSpec = CupertinoOffsetSpring,
            initialOffset = { fullOffset -> (fullOffset * 0.28f).toInt() }
        ) + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing))
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutOfContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.Right,
            animationSpec = CupertinoOffsetSpring
        ) + fadeOut(animationSpec = tween(200))
    }

    // Top-level bottom bar / rail tab switching: crisp subtle lift + scale + crossfade
    val tabEnter: EnterTransition = fadeIn(
        animationSpec = tween(190, easing = FastOutSlowInEasing)
    ) + scaleIn(
        initialScale = 0.984f,
        animationSpec = CupertinoFloatSpring
    ) + slideInVertically(
        animationSpec = CupertinoOffsetSpring,
        initialOffsetY = { (it * 0.014f).toInt() }
    )

    val tabExit: ExitTransition = fadeOut(
        animationSpec = tween(140, easing = FastOutSlowInEasing)
    )

    // Modal sheet / fullscreen player presentation: slides smoothly from bottom
    val playerEnter: EnterTransition = slideInVertically(
        animationSpec = CupertinoSheetSpring,
        initialOffsetY = { (it * 0.18f).toInt() }
    ) + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) + scaleIn(
        initialScale = 0.96f,
        animationSpec = CupertinoFloatSpring
    )

    val playerExit: ExitTransition = slideOutVertically(
        animationSpec = CupertinoSheetSpring,
        targetOffsetY = { (it * 0.22f).toInt() }
    ) + fadeOut(animationSpec = tween(190, easing = FastOutSlowInEasing)) + scaleOut(
        targetScale = 0.96f,
        animationSpec = CupertinoFloatSpring
    )

    // Reduced-motion fallbacks (instant / ultra-short opacity crossfades)
    val reducedEnter: EnterTransition = fadeIn(animationSpec = tween(80))
    val reducedExit: ExitTransition = fadeOut(animationSpec = tween(80))
}

/**
 * Tracks keys of items that have already completed their initial scroll entrance reveal so
 * reverse scrolling or state updates never re-trigger or blink cards.
 */
@Composable
fun rememberRevealedKeyRegistry(): MutableSet<Any> = androidx.compose.runtime.remember {
    mutableSetOf()
}

/**
 * Single-pass GPU-only entrance reveal for list/grid items.
 * Respects [LocalReducedMotion] and [registry] to guarantee zero flicker on re-composition or back-scroll.
 */
fun Modifier.scrollRevealItem(
    key: Any,
    index: Int = 0,
    registry: MutableSet<Any>? = null,
    slideDistanceDp: Dp = 12.dp
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val alreadyRevealed = registry?.contains(key) == true
    if (reducedMotion || alreadyRevealed) {
        return@composed this
    }
    val progress = androidx.compose.runtime.remember(key) {
        androidx.compose.animation.core.Animatable(0f)
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val slidePx = with(density) { slideDistanceDp.toPx() }
    androidx.compose.runtime.LaunchedEffect(key) {
        if (registry?.contains(key) == true) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        val staggerMs = (index.coerceIn(0, 5) * 16L)
        if (staggerMs > 0L) {
            kotlinx.coroutines.delay(staggerMs)
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = MotionSpecs.CupertinoRevealSpring
        )
        registry?.add(key)
    }
    graphicsLayer {
        val p = progress.value.coerceIn(0f, 1f)
        val inv = 1f - p
        alpha = 0.35f + 0.65f * p
        translationY = inv * slidePx
        val s = 0.978f + 0.022f * p
        scaleX = s
        scaleY = s
    }
}

/**
 * GPU-accelerated Cupertino press-scale feedback driven by an existing [InteractionSource].
 * Performs zero relayout and smoothly springs back when released.
 * Automatically disables bounce scaling when Reduced Motion is active.
 */
fun Modifier.applePressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.968f
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val targetScale = if (isPressed && !reducedMotion) pressedScale else 1f
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (reducedMotion) snap() else MotionSpecs.CupertinoBounceSpring,
        label = "apple_press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Lightweight GPU-friendly diagonal shimmer surface for active thumbnail decode placeholders.
 * Stops immediately and shows a flat tinted surface when [active] is false or Reduced Motion is on.
 */
@Composable
fun Modifier.subtleShimmerPlaceholder(active: Boolean): Modifier {
    val reducedMotion = LocalReducedMotion.current
    if (!active || reducedMotion) return this
    val transition = rememberInfiniteTransition(label = "thumb_shimmer")
    val shift by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "thumb_shimmer_shift"
    )
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val highlightColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    return this.background(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to baseColor,
                0.5f to highlightColor,
                1.0f to baseColor
            ),
            start = Offset(shift * 260f - 140f, 0f),
            end = Offset(shift * 260f + 140f, 160f)
        )
    )
}

