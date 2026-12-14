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

    /**
     * Resolves Screen Lock button visibility:
     * - When unlocked: visible only with standard player HUD controls.
     * - When locked: hidden by default during playback and revealed briefly on screen tap.
     */
    fun resolveLockButtonVisibility(
        isLocked: Boolean,
        areControlsVisible: Boolean,
        lockedRevealActive: Boolean,
        isInPipMode: Boolean = false
    ): Boolean {
        if (isInPipMode) return false
        return if (isLocked) lockedRevealActive else areControlsVisible
    }

    /**
     * Computes a responsive maximum list height inside AlertDialogs so tall preset lists
     * (like Playback Speed 0.25x..3.0x) always stay scrollable on short landscape phones.
     */
    fun clampDialogScrollMaxHeightDp(availableHeightDp: Float): Float {
        if (availableHeightDp <= 0f) return 240f
        return (availableHeightDp * 0.48f).coerceIn(136f, 360f)
    }

    /**
     * Converts pixel drag distance into smooth spherical yaw/pitch rotation degrees for 360° view.
     */
    fun compute360TouchDeltaDegrees(
        deltaPx: Float,
        viewportSpanPx: Float,
        degreesPerViewport: Float = 175f
    ): Float {
        if (viewportSpanPx <= 1f || abs(deltaPx) < 0.01f) return 0f
        return ((deltaPx / viewportSpanPx) * degreesPerViewport).coerceIn(-45f, 45f)
    }

    /**
     * Smoothly glides long-press boost speed across 1.25x..3.5x in crisp 0.05x increments
     * as the user slides horizontally while holding.
     */
    fun computeFluidBoostSpeed(
        baseBoostSpeed: Float,
        dragDeltaX: Float,
        fullSpanPx: Float = 280f
    ): Float {
        val clampedBase = baseBoostSpeed.coerceIn(1.25f, 3.5f)
        val safeSpan = fullSpanPx.coerceAtLeast(80f)
        val raw = (clampedBase + (dragDeltaX / safeSpan) * 2.25f).coerceIn(1.25f, 3.5f)
        val stepped = ((raw * 20f).roundToInt() / 20f).coerceIn(1.25f, 3.5f)
        // Subtle magnetic snap around iconic checkpoints (1.5x, 2.0x, 2.5x, 3.0x)
        val checkpoints = floatArrayOf(1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f)
        for (cp in checkpoints) {
            if (abs(stepped - cp) <= 0.051f) return cp
        }
        return stepped
    }

    /**
     * Normalized 0..1 fraction for displaying active boost speed on a live gauge track.
     */
    fun computeBoostSpeedProgress(speed: Float): Float {
        return ((speed.coerceIn(1.25f, 3.5f) - 1.25f) / 2.25f).coerceIn(0f, 1f)
    }

    /**
     * Maps 100%..200% Volume Boost into LoudnessEnhancer milliBel target gain (0..+1800 mB / +18 dB).
     */
    fun computeVolumeBoostGainMilliBel(percent: Int): Int {
        val clamped = percent.coerceIn(100, 200)
        return ((clamped - 100) * 18).coerceIn(0, 1800)
    }

    /**
     * Computes unified player volume percentage:
     * - 0..100% controls hardware STREAM_MUSIC volume
     * - 101..200% engages software LoudnessEnhancer boost when volumeBoostEnabled is true
     */
    fun computeUnifiedVolumeDragPercent(
        baseCombinedPercent: Float,
        dragDeltaY: Float,
        fullRangePx: Float,
        volumeBoostEnabled: Boolean
    ): Int {
        val maxPercent = if (volumeBoostEnabled) 200f else 100f
        val safeSpan = fullRangePx.coerceAtLeast(60f)
        val deltaPercent = (dragDeltaY / safeSpan) * maxPercent
        return (baseCombinedPercent + deltaPercent).roundToInt().coerceIn(0, maxPercent.toInt())
    }

    /**
     * Enhances and clamps sampled frame RGB components for soft Ambient Glow without
     * clipping to harsh white or flat gray.
     */
    fun normalizeAmbientGlowRgb(r: Int, g: Int, b: Int, fallbackRgb: Triple<Int, Int, Int>): Triple<Int, Int, Int> {
        val sr = r.coerceIn(0, 255)
        val sg = g.coerceIn(0, 255)
        val sb = b.coerceIn(0, 255)
        val maxChannel = maxOf(sr, maxOf(sg, sb))
        val minChannel = minOf(sr, minOf(sg, sb))
        val luma = (0.2126f * sr + 0.7152f * sg + 0.0722f * sb)
        if (luma < 14f) {
            return fallbackRgb
        }
        val avg = (sr + sg + sb) / 3f
        val satBoost = if ((maxChannel - minChannel) > 12) 1.28f else 1.0f
        val scaleToGlow = if (maxChannel > 0 && maxChannel < 110) 110f / maxChannel else 1f
        val outR = (((sr - avg) * satBoost + avg) * scaleToGlow).roundToInt().coerceIn(18, 235)
        val outG = (((sg - avg) * satBoost + avg) * scaleToGlow).roundToInt().coerceIn(18, 235)
        val outB = (((sb - avg) * satBoost + avg) * scaleToGlow).roundToInt().coerceIn(18, 235)
        return Triple(outR, outG, outB)
    }
}

