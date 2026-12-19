package com.example.player

import android.graphics.ColorMatrix
import androidx.compose.runtime.Immutable

@Immutable
data class VideoFilterSpec(
    val presetName: String = "Default",
    val brightness: Float = 0f,     // -0.35f .. 0.35f
    val contrast: Float = 1f,       // 0.6f .. 1.6f
    val saturation: Float = 1f,     // 0.0f .. 1.8f
    val warmth: Float = 0f          // -0.3f (cool) .. 0.3f (warm)
) {
    val isNeutral: Boolean
        get() = kotlin.math.abs(brightness) < 0.01f &&
            kotlin.math.abs(contrast - 1f) < 0.01f &&
            kotlin.math.abs(saturation - 1f) < 0.01f &&
            kotlin.math.abs(warmth) < 0.01f

    /**
     * Builds a 4x5 row-major float array suitable for Android [ColorMatrix] or Compose ColorMatrix.
     */
    fun toColorMatrixArray(): FloatArray {
        val c = contrast.coerceIn(0.6f, 1.6f)
        val bOffset = brightness.coerceIn(-0.35f, 0.35f) * 255f
        val t = (1f - c) * 128f + bOffset

        val sat = saturation.coerceIn(0f, 1.8f)
        val invSat = 1f - sat
        val rLum = 0.2126f * invSat
        val gLum = 0.7152f * invSat
        val bLum = 0.0722f * invSat

        val w = warmth.coerceIn(-0.3f, 0.3f)
        val rWarm = 1f + w * 0.35f
        val gWarm = 1f + w * 0.05f
        val bWarm = 1f - w * 0.35f

        val contrastMatrix = floatArrayOf(
            c, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
        val satMatrix = floatArrayOf(
            rLum + sat, gLum, bLum, 0f, 0f,
            rLum, gLum + sat, bLum, 0f, 0f,
            rLum, gLum, bLum + sat, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
        val warmMatrix = floatArrayOf(
            rWarm, 0f, 0f, 0f, 0f,
            0f, gWarm, 0f, 0f, 0f,
            0f, 0f, bWarm, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )

        return multiplyMatrices(warmMatrix, multiplyMatrices(satMatrix, contrastMatrix))
    }

    fun toAndroidColorMatrix(): ColorMatrix = ColorMatrix(toColorMatrixArray())

    companion object {
        val DEFAULT = VideoFilterSpec("Default", brightness = 0f, contrast = 1f, saturation = 1f, warmth = 0f)
        val CINEMA = VideoFilterSpec("Cinema", brightness = -0.04f, contrast = 1.15f, saturation = 0.92f, warmth = 0.08f)
        val VIVID = VideoFilterSpec("Vivid", brightness = 0.03f, contrast = 1.18f, saturation = 1.32f, warmth = 0f)
        val WARM = VideoFilterSpec("Warm", brightness = 0.02f, contrast = 1.05f, saturation = 1.08f, warmth = 0.24f)
        val COOL = VideoFilterSpec("Cool", brightness = 0f, contrast = 1.06f, saturation = 1.02f, warmth = -0.22f)

        val PRESETS = listOf(DEFAULT, CINEMA, VIVID, WARM, COOL)

        private fun multiplyMatrices(a: FloatArray, b: FloatArray): FloatArray {
            val out = FloatArray(20)
            for (row in 0 until 4) {
                for (col in 0 until 5) {
                    var sum = 0f
                    for (k in 0 until 4) {
                        sum += a[row * 5 + k] * b[k * 5 + col]
                    }
                    if (col == 4) {
                        sum += a[row * 5 + 4]
                    }
                    out[row * 5 + col] = sum
                }
            }
            return out
        }
    }
}
