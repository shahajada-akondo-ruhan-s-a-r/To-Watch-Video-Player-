package com.example.ui.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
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
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import com.example.player.PlayerGestureMath
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class MotionStyle(
    val key: String,
    val label: String,
    val subtitle: String
) {
    FLUID(
        key = "fluid",
        label = "Fluid",
        subtitle = "Expressive springs with tactile bounce"
    ),
    SNAPPY(
        key = "snappy",
        label = "Snappy",
        subtitle = "Fast, crisp settles with minimal overshoot"
    ),
    REDUCED(
        key = "reduced",
        label = "Reduced",
        subtitle = "Gentle crossfades with zero bounce"
    )
}

val MotionStyleOptions: List<MotionStyle> = MotionStyle.entries

fun resolveMotionStyle(key: String?): MotionStyle {
    return when (key?.lowercase()) {
        "snappy" -> MotionStyle.SNAPPY
        "reduced" -> MotionStyle.REDUCED
        else -> MotionStyle.FLUID
    }
}

/**
 * Expressive physics-driven motion tokens for 60/120Hz Compose UI.
 * Combines user-selected [MotionStyle] (Fluid / Snappy / Reduced) with
 * system Reduced Motion (Animator Duration Scale = 0) and GPU-only graphicsLayer transforms.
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
        dampingRatio = 0.64f,
        stiffness = 440f
    )

    val CupertinoOffsetSpring = spring<IntOffset>(
        dampingRatio = 0.84f,
        stiffness = 380f
    )

    val CupertinoSheetSpring = spring<IntOffset>(
        dampingRatio = 0.84f,
        stiffness = 430f
    )

    val CupertinoDpSpring = spring<Dp>(
        dampingRatio = 0.82f,
        stiffness = 420f
    )

    fun <T> adaptiveFloatSpring(
        style: MotionStyle,
        reducedMotion: Boolean
    ): FiniteAnimationSpec<T> = when {
        reducedMotion || style == MotionStyle.REDUCED -> snap()
        style == MotionStyle.SNAPPY -> spring(dampingRatio = 0.90f, stiffness = 740f)
        else -> spring(dampingRatio = 0.76f, stiffness = 420f)
    }

    fun <T> adaptiveBounceSpring(
        style: MotionStyle,
        reducedMotion: Boolean
    ): FiniteAnimationSpec<T> = when {
        reducedMotion || style == MotionStyle.REDUCED -> snap()
        style == MotionStyle.SNAPPY -> spring(dampingRatio = 0.82f, stiffness = 760f)
        else -> spring(dampingRatio = 0.58f, stiffness = 440f)
    }

    fun <T> adaptiveGlideSpring(
        style: MotionStyle,
        reducedMotion: Boolean
    ): FiniteAnimationSpec<T> = when {
        reducedMotion || style == MotionStyle.REDUCED -> snap()
        style == MotionStyle.SNAPPY -> spring(dampingRatio = 0.88f, stiffness = 720f)
        else -> spring(dampingRatio = 0.72f, stiffness = 460f)
    }

    fun <T> adaptiveRevealSpring(
        style: MotionStyle,
        reducedMotion: Boolean
    ): FiniteAnimationSpec<T> = when {
        reducedMotion || style == MotionStyle.REDUCED -> snap()
        style == MotionStyle.SNAPPY -> spring(dampingRatio = 0.90f, stiffness = 680f)
        else -> spring(dampingRatio = 0.78f, stiffness = 420f)
    }

    fun adaptiveOffsetSpring(
        style: MotionStyle,
        reducedMotion: Boolean
    ): FiniteAnimationSpec<IntOffset> = when {
        reducedMotion || style == MotionStyle.REDUCED -> snap()
        style == MotionStyle.SNAPPY -> spring(dampingRatio = 0.92f, stiffness = 680f)
        else -> spring(dampingRatio = 0.80f, stiffness = 390f)
    }

    fun adaptiveSheetSpring(
        style: MotionStyle,
        reducedMotion: Boolean
    ): FiniteAnimationSpec<IntOffset> = when {
        reducedMotion || style == MotionStyle.REDUCED -> snap()
        style == MotionStyle.SNAPPY -> spring(dampingRatio = 0.90f, stiffness = 680f)
        else -> spring(dampingRatio = 0.82f, stiffness = 430f)
    }

    fun <T> adaptiveTween(
        style: MotionStyle,
        reducedMotion: Boolean,
        fluidDurationMs: Int = 200,
        easing: Easing = FastOutSlowInEasing
    ): FiniteAnimationSpec<T> = when {
        reducedMotion || style == MotionStyle.REDUCED -> snap()
        style == MotionStyle.SNAPPY -> tween(
            durationMillis = (fluidDurationMs * 0.65f).toInt().coerceAtLeast(80),
            easing = easing
        )
        else -> tween(durationMillis = fluidDurationMs, easing = easing)
    }

    fun <T> colorMorphSpec(
        style: MotionStyle,
        reducedMotion: Boolean
    ): FiniteAnimationSpec<T> = when {
        reducedMotion || style == MotionStyle.REDUCED -> snap()
        style == MotionStyle.SNAPPY -> tween(durationMillis = 190, easing = FastOutSlowInEasing)
        else -> tween(durationMillis = 320, easing = FastOutSlowInEasing)
    }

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

    fun computeDockPillSquashY(
        animatedSlotIndex: Float,
        targetSlotIndex: Int
    ): Float {
        val distance = kotlin.math.abs(animatedSlotIndex - targetSlotIndex.toFloat())
        return (1f - (distance.coerceIn(0f, 1.2f) * 0.06f)).coerceAtLeast(0.90f)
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

    fun pushEnterTransition(
        scope: AnimatedContentTransitionScope<NavBackStackEntry>,
        style: MotionStyle,
        reducedMotion: Boolean
    ): EnterTransition = if (reducedMotion || style == MotionStyle.REDUCED) {
        reducedEnter
    } else {
        with(scope) {
            slideIntoContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.Left,
                animationSpec = adaptiveOffsetSpring(style, reducedMotion)
            ) + fadeIn(animationSpec = adaptiveTween(style, reducedMotion, 220))
        }
    }

    fun pushExitTransition(
        scope: AnimatedContentTransitionScope<NavBackStackEntry>,
        style: MotionStyle,
        reducedMotion: Boolean
    ): ExitTransition = if (reducedMotion || style == MotionStyle.REDUCED) {
        reducedExit
    } else {
        with(scope) {
            slideOutOfContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.Left,
                animationSpec = adaptiveOffsetSpring(style, reducedMotion),
                targetOffset = { fullOffset -> (fullOffset * 0.28f).toInt() }
            ) + fadeOut(animationSpec = adaptiveTween(style, reducedMotion, 200))
        }
    }

    fun popEnterTransition(
        scope: AnimatedContentTransitionScope<NavBackStackEntry>,
        style: MotionStyle,
        reducedMotion: Boolean
    ): EnterTransition = if (reducedMotion || style == MotionStyle.REDUCED) {
        reducedEnter
    } else {
        with(scope) {
            slideIntoContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.Right,
                animationSpec = adaptiveOffsetSpring(style, reducedMotion),
                initialOffset = { fullOffset -> (fullOffset * 0.28f).toInt() }
            ) + fadeIn(animationSpec = adaptiveTween(style, reducedMotion, 220))
        }
    }

    fun popExitTransition(
        scope: AnimatedContentTransitionScope<NavBackStackEntry>,
        style: MotionStyle,
        reducedMotion: Boolean
    ): ExitTransition = if (reducedMotion || style == MotionStyle.REDUCED) {
        reducedExit
    } else {
        with(scope) {
            slideOutOfContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.Right,
                animationSpec = adaptiveOffsetSpring(style, reducedMotion)
            ) + fadeOut(animationSpec = adaptiveTween(style, reducedMotion, 200))
        }
    }

    fun tabEnterTransition(style: MotionStyle, reducedMotion: Boolean): EnterTransition {
        if (reducedMotion || style == MotionStyle.REDUCED) return reducedEnter
        return fadeIn(animationSpec = adaptiveTween(style, reducedMotion, 200)) +
            scaleIn(initialScale = 0.978f, animationSpec = adaptiveFloatSpring(style, reducedMotion)) +
            slideInVertically(
                animationSpec = adaptiveOffsetSpring(style, reducedMotion),
                initialOffsetY = { (it * 0.018f).toInt() }
            )
    }

    fun tabExitTransition(style: MotionStyle, reducedMotion: Boolean): ExitTransition {
        if (reducedMotion || style == MotionStyle.REDUCED) return reducedExit
        return fadeOut(animationSpec = adaptiveTween(style, reducedMotion, 140)) +
            scaleOut(targetScale = 0.99f, animationSpec = adaptiveTween(style, reducedMotion, 140))
    }

    /**
     * Directional top-level tab enter transition: slides in horizontally matching
     * the tab travel direction (+1 = moving right, -1 = moving left) with subtle depth scale.
     */
    fun directionalTabEnterTransition(
        direction: Int,
        style: MotionStyle,
        reducedMotion: Boolean
    ): EnterTransition {
        if (reducedMotion || style == MotionStyle.REDUCED) return reducedEnter
        if (direction == 0) return tabEnterTransition(style, reducedMotion)
        val sign = if (direction > 0) 1 else -1
        return slideInHorizontally(
            animationSpec = adaptiveOffsetSpring(style, reducedMotion),
            initialOffsetX = { fullWidth -> sign * (fullWidth * 0.16f).toInt() }
        ) + fadeIn(animationSpec = adaptiveTween(style, reducedMotion, 210)) +
            scaleIn(initialScale = 0.972f, animationSpec = adaptiveFloatSpring(style, reducedMotion))
    }

    /**
     * Directional top-level tab exit transition: slides opposite to [direction] with subtle depth recede.
     */
    fun directionalTabExitTransition(
        direction: Int,
        style: MotionStyle,
        reducedMotion: Boolean
    ): ExitTransition {
        if (reducedMotion || style == MotionStyle.REDUCED) return reducedExit
        if (direction == 0) return tabExitTransition(style, reducedMotion)
        val sign = if (direction > 0) -1 else 1
        return slideOutHorizontally(
            animationSpec = adaptiveOffsetSpring(style, reducedMotion),
            targetOffsetX = { fullWidth -> sign * (fullWidth * 0.12f).toInt() }
        ) + fadeOut(animationSpec = adaptiveTween(style, reducedMotion, 160)) +
            scaleOut(targetScale = 0.968f, animationSpec = adaptiveTween(style, reducedMotion, 160))
    }

    fun playerEnterTransition(style: MotionStyle, reducedMotion: Boolean): EnterTransition {
        if (reducedMotion || style == MotionStyle.REDUCED) return reducedEnter
        return slideInVertically(
            animationSpec = adaptiveSheetSpring(style, reducedMotion),
            initialOffsetY = { (it * 0.18f).toInt() }
        ) + fadeIn(animationSpec = adaptiveTween(style, reducedMotion, 220)) +
            scaleIn(initialScale = 0.95f, animationSpec = adaptiveFloatSpring(style, reducedMotion))
    }

    fun playerExitTransition(style: MotionStyle, reducedMotion: Boolean): ExitTransition {
        if (reducedMotion || style == MotionStyle.REDUCED) return reducedExit
        return slideOutVertically(
            animationSpec = adaptiveSheetSpring(style, reducedMotion),
            targetOffsetY = { (it * 0.22f).toInt() }
        ) + fadeOut(animationSpec = adaptiveTween(style, reducedMotion, 190)) +
            scaleOut(targetScale = 0.96f, animationSpec = adaptiveFloatSpring(style, reducedMotion))
    }

    // Legacy static navigation transitions retained for compatibility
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
 * Respects [LocalReducedMotion], [LocalMotionStyle], and [registry] to guarantee zero flicker on back-scroll.
 */
fun Modifier.scrollRevealItem(
    key: Any,
    index: Int = 0,
    registry: MutableSet<Any>? = null,
    slideDistanceDp: Dp = 14.dp
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val alreadyRevealed = registry?.contains(key) == true
    if (reducedMotion || motionStyle == MotionStyle.REDUCED || alreadyRevealed) {
        return@composed this
    }
    val progress = androidx.compose.runtime.remember(key) {
        androidx.compose.animation.core.Animatable(0f)
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val effectiveSlideDp = if (motionStyle == MotionStyle.SNAPPY) slideDistanceDp * 0.7f else slideDistanceDp
    val slidePx = with(density) { effectiveSlideDp.toPx() }
    androidx.compose.runtime.LaunchedEffect(key, motionStyle) {
        if (registry?.contains(key) == true) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        val perItemMs = if (motionStyle == MotionStyle.SNAPPY) 10L else 22L
        val staggerMs = (index.coerceIn(0, 6) * perItemMs)
        if (staggerMs > 0L) {
            kotlinx.coroutines.delay(staggerMs)
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = MotionSpecs.adaptiveRevealSpring(motionStyle, reducedMotion = false)
        )
        registry?.add(key)
    }
    graphicsLayer {
        val p = progress.value
        val inv = (1f - p).coerceAtLeast(0f)
        alpha = (0.28f + 0.72f * p).coerceIn(0f, 1f)
        translationY = inv * slidePx
        val s = 0.968f + 0.032f * p
        scaleX = s
        scaleY = s
    }
}

/**
 * Signal emitted when the user taps an already-active tab in the bottom dock or rail
 * so that screen smoothly scrolls back to top.
 */
val LocalScrollToTopFlow = staticCompositionLocalOf<SharedFlow<String>?> { null }

/**
 * Single-pass GPU-only horizontal reveal for carousel items (Left/Right LazyRow cards).
 */
fun Modifier.horizontalRevealItem(
    key: Any,
    index: Int = 0,
    registry: MutableSet<Any>? = null,
    slideDistanceDp: Dp = 18.dp
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val alreadyRevealed = registry?.contains(key) == true
    if (reducedMotion || motionStyle == MotionStyle.REDUCED || alreadyRevealed) {
        return@composed this
    }
    val progress = androidx.compose.runtime.remember(key) {
        androidx.compose.animation.core.Animatable(0f)
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val effectiveSlideDp = if (motionStyle == MotionStyle.SNAPPY) slideDistanceDp * 0.65f else slideDistanceDp
    val slidePx = with(density) { effectiveSlideDp.toPx() }
    androidx.compose.runtime.LaunchedEffect(key, motionStyle) {
        if (registry?.contains(key) == true) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        val perItemMs = if (motionStyle == MotionStyle.SNAPPY) 10L else 20L
        val staggerMs = (index.coerceIn(0, 5) * perItemMs)
        if (staggerMs > 0L) {
            kotlinx.coroutines.delay(staggerMs)
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = MotionSpecs.adaptiveRevealSpring(motionStyle, reducedMotion = false)
        )
        registry?.add(key)
    }
    graphicsLayer {
        val p = progress.value
        val inv = (1f - p).coerceAtLeast(0f)
        alpha = (0.30f + 0.70f * p).coerceIn(0f, 1f)
        translationX = inv * slidePx
        val s = 0.965f + 0.035f * p
        scaleX = s
        scaleY = s
    }
}

/**
 * 4-way GPU-only elastic overscroll rubber-band modifier (Up, Down, Left, Right).
 * Captures unconsumed nested scroll edge deltas and rebounds smoothly with spring physics.
 * Set [allowStartOverscroll] = false when wrapping a vertical [PullToRefreshBox] so top pulls
 * drive the pull-to-refresh indicator cleanly while bottom overscroll still stretches elastically.
 */
fun Modifier.elasticOverscrollContainer(
    isVertical: Boolean = true,
    maxStretchDp: Dp = 26.dp,
    allowStartOverscroll: Boolean = true
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    if (reducedMotion || motionStyle == MotionStyle.REDUCED) {
        return@composed this
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val maxStretchPx = with(density) { maxStretchDp.toPx() }
    val scope = rememberCoroutineScope()
    val stretchAnim = remember { androidx.compose.animation.core.Animatable(0f) }
    var rawAccumulated by remember { mutableFloatStateOf(0f) }

    val connection = remember(isVertical, maxStretchPx, allowStartOverscroll, motionStyle) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val delta = if (isVertical) available.y else available.x
                if (abs(rawAccumulated) > 0.5f && ((rawAccumulated > 0f && delta < 0f) || (rawAccumulated < 0f && delta > 0f))) {
                    val prev = rawAccumulated
                    val next = if (prev > 0f) (prev + delta).coerceAtLeast(0f) else (prev + delta).coerceAtMost(0f)
                    val consumedAxis = next - prev
                    rawAccumulated = next
                    val eased = PlayerGestureMath.computeOverscrollStretch(next, maxStretchPx)
                    scope.launch { stretchAnim.snapTo(eased) }
                    return if (isVertical) Offset(0f, -consumedAxis) else Offset(-consumedAxis, 0f)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val delta = if (isVertical) available.y else available.x
                if (abs(delta) < 0.1f) return Offset.Zero
                if (!allowStartOverscroll && delta > 0f && rawAccumulated <= 0f) {
                    return Offset.Zero
                }
                rawAccumulated = (rawAccumulated + delta * 0.55f).coerceIn(-maxStretchPx * 2.5f, maxStretchPx * 2.5f)
                val eased = PlayerGestureMath.computeOverscrollStretch(rawAccumulated, maxStretchPx)
                scope.launch { stretchAnim.snapTo(eased) }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (abs(stretchAnim.value) > 0.5f) {
                    rawAccumulated = 0f
                    stretchAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion = false)
                    )
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (abs(stretchAnim.value) > 0.5f || abs(rawAccumulated) > 0.5f) {
                    rawAccumulated = 0f
                    stretchAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion = false)
                    )
                }
                return Velocity.Zero
            }
        }
    }

    this
        .nestedScroll(connection)
        .graphicsLayer {
            val offset = stretchAnim.value
            if (abs(offset) > 0.1f) {
                val stretchRatio = (abs(offset) / maxStretchPx).coerceIn(0f, 1f)
                if (isVertical) {
                    translationY = offset
                    scaleY = 1f + stretchRatio * 0.016f
                    scaleX = 1f - stretchRatio * 0.006f
                } else {
                    translationX = offset
                    scaleX = 1f + stretchRatio * 0.016f
                    scaleY = 1f - stretchRatio * 0.006f
                }
            }
        }
}

/**
 * GPU-accelerated expressive press-scale feedback driven by an existing [InteractionSource].
 * Rebounds with playful spring bounce in [MotionStyle.FLUID], settles briskly in [MotionStyle.SNAPPY],
 * and disables bounce scaling when [LocalReducedMotion] or [MotionStyle.REDUCED] is active.
 */
fun Modifier.applePressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.962f
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val motionStyle = LocalMotionStyle.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val effectiveDisabled = reducedMotion || motionStyle == MotionStyle.REDUCED
    val targetScale = if (isPressed && !effectiveDisabled) pressedScale else 1f
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = MotionSpecs.adaptiveBounceSpring(motionStyle, reducedMotion),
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
    val motionStyle = LocalMotionStyle.current
    if (!active || reducedMotion || motionStyle == MotionStyle.REDUCED) return this
    val transition = rememberInfiniteTransition(label = "thumb_shimmer")
    val duration = if (motionStyle == MotionStyle.SNAPPY) 850 else 1150
    val shift by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = duration, easing = LinearEasing),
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
