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
}
