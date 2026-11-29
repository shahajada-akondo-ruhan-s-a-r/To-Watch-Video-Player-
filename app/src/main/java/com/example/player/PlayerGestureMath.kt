package com.example.player

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure, deterministic gesture & slider math helpers used by PlayerScreen and unit tests.
 */
object PlayerGestureMath {

    /**
     * Protects system gesture areas (left/right back swipe, top status/notification pull,
     * bottom home/taskbar swipe) from being hijacked by player drags.
     */
    fun isWithinEdgeExclusionZone(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        edgeMarginPx: Float
    ): Boolean {
        if (width <= 0f || height <= 0f || edgeMarginPx <= 0f) return false
        val horizontalMargin = min(edgeMarginPx, width * 0.25f)
        val verticalMargin = min(edgeMarginPx, height * 0.2f)
        return x < horizontalMargin ||
            x > (width - horizontalMargin) ||
            y < verticalMargin ||
            y > (height - verticalMargin)
    }

    /**
     * Clamps pan offsets tightly inside the scaled video viewport bounds so panning
     * never loses the video off-screen.
     */
    fun clampZoomPanOffset(
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): Pair<Float, Float> {
        if (scale <= 1.0f || viewportWidth <= 0f || viewportHeight <= 0f) {
            return 0f to 0f
        }
        val maxPanX = ((scale - 1f) * viewportWidth) / 2f
        val maxPanY = ((scale - 1f) * viewportHeight) / 2f
        return offsetX.coerceIn(-maxPanX, maxPanX) to offsetY.coerceIn(-maxPanY, maxPanY)
    }

    /**
     * Snaps near-1x pinch zooms cleanly back to 1.0f and enforces safe 1.0f..4.0f range.
     */
    fun resolveReleasedZoomScale(scale: Float): Float {
        val clamped = scale.coerceIn(1.0f, 4.0f)
        return if (clamped < 1.08f) 1.0f else clamped
    }

    /**
     * Determines if a vertical downward drag in the center zone should dismiss/exit the player.
     */
    fun shouldDismissOnSwipeDown(
        translationY: Float,
        velocityY: Float,
        viewportHeight: Float
    ): Boolean {
        if (translationY <= 0f) return false
        val distanceThreshold = min(viewportHeight * 0.22f, 220f).coerceAtLeast(80f)
        return translationY >= distanceThreshold || (velocityY > 900f && translationY > 60f)
    }

    /**
     * Maps any slider range to discrete 10% haptic detent buckets (0..10) so dragging across
     * milestones emits crisp iOS/macOS-style tactile ticks.
     */
    fun computeSliderDetentBucket(
        value: Float,
        start: Float,
        end: Float,
        buckets: Int = 10
    ): Int {
        val span = end - start
        if (abs(span) < 0.0001f || buckets <= 0) return 0
        val normalized = ((value - start) / span).coerceIn(0f, 1f)
        return (normalized * buckets).roundToInt()
    }

    /**
     * Maps stored sensitivity key ("low", "balanced", "high") to a gesture delta multiplier.
     */
    fun resolveGestureSensitivityMultiplier(sensitivity: String?): Float = when (sensitivity?.lowercase()) {
        "low" -> 0.72f
        "high" -> 1.40f
        else -> 1.0f
    }

    private val boostSpeedSteps = listOf(1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f)

    /**
     * Adjusts long-press boost speed smoothly as the user drags horizontally while holding.
     */
    fun computeHorizontalSpeedStep(
        baseBoostSpeed: Float,
        dragDeltaX: Float,
        stepThresholdPx: Float = 90f
    ): Float {
        val safeThreshold = stepThresholdPx.coerceAtLeast(24f)
        val nearestBaseIndex = boostSpeedSteps.indices.minByOrNull { idx ->
            abs(boostSpeedSteps[idx] - baseBoostSpeed)
        } ?: 2
        val stepDelta = (dragDeltaX / safeThreshold).roundToInt()
        val targetIndex = (nearestBaseIndex + stepDelta).coerceIn(0, boostSpeedSteps.lastIndex)
        return boostSpeedSteps[targetIndex]
    }

    /**
     * Computes horizontal travel direction between ordered top-level tabs:
     * +1 when moving right (e.g. Home -> Videos), -1 when moving left, 0 otherwise.
     */
    fun resolveTopTabTravelDirection(
        fromRoute: String?,
        toRoute: String?,
        orderedRoutes: List<String>
    ): Int {
        val fromIdx = orderedRoutes.indexOf(fromRoute)
        val toIdx = orderedRoutes.indexOf(toRoute)
        if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return 0
        return if (toIdx > fromIdx) 1 else -1
    }

    /**
     * Smooth rubber-band resistance curve for 4-way overscroll stretch (up/down/left/right).
     */
    fun computeOverscrollStretch(accumulatedPx: Float, maxStretchPx: Float): Float {
        if (abs(accumulatedPx) < 0.01f || maxStretchPx <= 0f) return 0f
        val sign = if (accumulatedPx >= 0f) 1f else -1f
        val ratio = abs(accumulatedPx) / maxStretchPx
        val eased = 1f - kotlin.math.exp(-ratio.toDouble()).toFloat()
        return sign * maxStretchPx * eased
    }
}

