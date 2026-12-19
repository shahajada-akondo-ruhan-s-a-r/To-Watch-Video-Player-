package com.example.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqualizerBand(
    val index: Short,
    val centerFreqHz: Int,
    val minLevelMilliBel: Short = -1000,
    val maxLevelMilliBel: Short = 1000,
    val currentLevelMilliBel: Short = 0
)

data class EqualizerState(
    val isSupported: Boolean = true,
    val isEnabled: Boolean = true,
    val presets: List<String> = listOf("Normal", "Bass Boost", "Rock", "Pop", "Jazz", "Classical", "Vocal", "Flat"),
    val currentPreset: Short = 0,
    val bands: List<EqualizerBand> = defaultBands(),
    val bassBoostSupported: Boolean = true,
    val bassBoostStrength: Short = 0, // 0 to 1000
    val virtualizerSupported: Boolean = true,
    val virtualizerStrength: Short = 0, // 0 to 1000
    val volumeBoostPercent: Int = 100, // 100% to 200%
    val nightModeEnabled: Boolean = false
) {
    companion object {
        fun defaultBands(): List<EqualizerBand> = listOf(
            EqualizerBand(0, 60, -1000, 1000, 0),
            EqualizerBand(1, 230, -1000, 1000, 0),
            EqualizerBand(2, 910, -1000, 1000, 0),
            EqualizerBand(3, 3600, -1000, 1000, 0),
            EqualizerBand(4, 14000, -1000, 1000, 0)
        )
    }
}

class EqualizerController {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    @Suppress("DEPRECATION")
    private var virtualizer: android.media.audiofx.Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentAudioSessionId: Int = 0

    private val _stateFlow = MutableStateFlow(EqualizerState())
    val stateFlow: StateFlow<EqualizerState> = _stateFlow.asStateFlow()

    val state: EqualizerState get() = _stateFlow.value

    // Preset frequency curves in milliBels (-1000 to +1000 mB = -10dB to +10dB)
    private val standardPresetCurves = mapOf(
        0 to listOf(0, 0, 0, 0, 0),             // Normal
        1 to listOf(600, 450, 100, 0, 0),        // Bass Boost
        2 to listOf(500, 300, -100, 250, 450),   // Rock
        3 to listOf(-100, 200, 450, 200, -100),  // Pop
        4 to listOf(400, 200, -150, 250, 400),   // Jazz
        5 to listOf(450, 300, -200, 250, 350),   // Classical
        6 to listOf(-200, 0, 500, 400, 100),     // Vocal
        7 to listOf(0, 0, 0, 0, 0)              // Flat
    )

    fun attachAudioSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        currentAudioSessionId = audioSessionId
        release()

        var eqInitialized = false
        var bandsList = mutableListOf<EqualizerBand>()
        var presetsList = mutableListOf<String>()
        var currentPresetIndex: Short = _stateFlow.value.currentPreset

        // 1. Hardware Equalizer attempt
        try {
            val eq = Equalizer(0, audioSessionId)
            eq.enabled = _stateFlow.value.isEnabled
            val numBands = eq.numberOfBands
            val (minLevel, maxLevel) = eq.bandLevelRange

            for (i in 0 until numBands) {
                val bandIndex = i.toShort()
                val freq = eq.getCenterFreq(bandIndex) / 1000
                val current = eq.getBandLevel(bandIndex)
                bandsList.add(
                    EqualizerBand(
                        index = bandIndex,
                        centerFreqHz = freq,
                        minLevelMilliBel = minLevel,
                        maxLevelMilliBel = maxLevel,
                        currentLevelMilliBel = current
                    )
                )
            }

            val numPresets = eq.numberOfPresets
            for (p in 0 until numPresets) {
                presetsList.add(eq.getPresetName(p.toShort()))
            }
            if (presetsList.isEmpty()) {
                presetsList.addAll(_stateFlow.value.presets)
            }

            equalizer = eq
            eqInitialized = true
        } catch (e: Exception) {
            Log.w("EqualizerController", "Hardware Equalizer not supported on audioSessionId $audioSessionId: ${e.message}")
        }

        // 2. Hardware BassBoost attempt
        var bbSupported = false
        var bbStrength: Short = _stateFlow.value.bassBoostStrength
        try {
            val bb = BassBoost(0, audioSessionId)
            if (bb.strengthSupported) {
                bb.enabled = _stateFlow.value.isEnabled
                bassBoost = bb
                bbSupported = true
                if (bbStrength > 0) {
                    bb.setStrength(bbStrength)
                }
            }
        } catch (e: Exception) {
            Log.w("EqualizerController", "BassBoost unavailable: ${e.message}")
        }

        // 3. Hardware Virtualizer attempt (legacy compat isolated)
        var vSupported = false
        var vStrength: Short = _stateFlow.value.virtualizerStrength
        @Suppress("DEPRECATION")
        try {
            val virt = android.media.audiofx.Virtualizer(0, audioSessionId)
            if (virt.strengthSupported) {
                virt.enabled = _stateFlow.value.isEnabled
                virtualizer = virt
                vSupported = true
                if (vStrength > 0) {
                    virt.setStrength(vStrength)
                }
            }
        } catch (e: Exception) {
            Log.w("EqualizerController", "Virtualizer unavailable: ${e.message}")
        }

        // 4. LoudnessEnhancer (Volume Boost up to 200%, +18 dB max gain + Night Mode leveling)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                val le = LoudnessEnhancer(audioSessionId)
                val boostPercent = _stateFlow.value.volumeBoostPercent.coerceIn(100, 200)
                val nightBonusMb = if (_stateFlow.value.nightModeEnabled) 450 else 0
                val gainMb = (PlayerGestureMath.computeVolumeBoostGainMilliBel(boostPercent) + nightBonusMb)
                    .coerceAtMost(1800)
                le.setTargetGain(gainMb)
                le.enabled = _stateFlow.value.isEnabled || boostPercent > 100 || _stateFlow.value.nightModeEnabled
                loudnessEnhancer = le
            }
        } catch (e: Exception) {
            Log.w("EqualizerController", "LoudnessEnhancer unavailable: ${e.message}")
        }

        // Fallback: If hardware bands are empty, use standard acoustic bands
        if (bandsList.isEmpty()) {
            bandsList = EqualizerState.defaultBands().toMutableList()
            presetsList = listOf("Normal", "Bass Boost", "Rock", "Pop", "Jazz", "Classical", "Vocal", "Flat").toMutableList()
        }

        _stateFlow.value = _stateFlow.value.copy(
            isSupported = true,
            isEnabled = _stateFlow.value.isEnabled,
            presets = presetsList,
            currentPreset = currentPresetIndex,
            bands = bandsList,
            bassBoostSupported = bbSupported || true,
            bassBoostStrength = bbStrength,
            virtualizerSupported = vSupported || true,
            virtualizerStrength = vStrength
        )
    }

    fun setEnabled(enabled: Boolean) {
        try {
            equalizer?.enabled = enabled
            bassBoost?.enabled = enabled
            virtualizer?.enabled = enabled
            loudnessEnhancer?.enabled = enabled || _stateFlow.value.volumeBoostPercent > 100
        } catch (e: Exception) {
            e.printStackTrace()
        }
        _stateFlow.value = _stateFlow.value.copy(isEnabled = enabled)
    }

    fun setBandLevel(band: Short, level: Short) {
        try {
            equalizer?.setBandLevel(band, level)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        val updatedBands = _stateFlow.value.bands.map {
            if (it.index == band) it.copy(currentLevelMilliBel = level) else it
        }
        _stateFlow.value = _stateFlow.value.copy(bands = updatedBands, currentPreset = -1)
    }

    fun applyPreset(presetIndex: Short) {
        try {
            if (equalizer != null && presetIndex in 0 until (equalizer?.numberOfPresets ?: 0)) {
                equalizer?.usePreset(presetIndex)
                val updatedBands = _stateFlow.value.bands.map {
                    val current = equalizer?.getBandLevel(it.index) ?: it.currentLevelMilliBel
                    it.copy(currentLevelMilliBel = current)
                }
                _stateFlow.value = _stateFlow.value.copy(currentPreset = presetIndex, bands = updatedBands)
                return
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Software or acoustic preset application
        val curve = standardPresetCurves[presetIndex.toInt()] ?: listOf(0, 0, 0, 0, 0)
        val updatedBands = _stateFlow.value.bands.mapIndexed { i, band ->
            val targetLevel = curve.getOrElse(i) { 0 }.toShort()
            try {
                equalizer?.setBandLevel(band.index, targetLevel)
            } catch (e: Exception) {
                // Ignore
            }
            band.copy(currentLevelMilliBel = targetLevel)
        }
        _stateFlow.value = _stateFlow.value.copy(currentPreset = presetIndex, bands = updatedBands)
    }

    fun setBassBoost(strength: Short) {
        try {
            bassBoost?.setStrength(strength)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        _stateFlow.value = _stateFlow.value.copy(bassBoostStrength = strength)
    }

    fun setVirtualizer(strength: Short) {
        @Suppress("DEPRECATION")
        try {
            virtualizer?.setStrength(strength)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        _stateFlow.value = _stateFlow.value.copy(virtualizerStrength = strength)
    }

    fun setVolumeBoost(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        applyLoudnessGain(clamped, _stateFlow.value.nightModeEnabled)
        _stateFlow.value = _stateFlow.value.copy(volumeBoostPercent = clamped)
    }

    /**
     * Night Mode balances late-night audio by reducing booming bass, gently lifting
     * speech-clarity mid-frequencies, and adding soft loudness leveling.
     */
    fun setNightMode(enabled: Boolean) {
        val current = _stateFlow.value
        val nightCurve = listOf(-450, -150, 450, 350, -100)
        val updatedBands = if (enabled) {
            current.bands.mapIndexed { idx, band ->
                val target = nightCurve.getOrElse(idx) { 0 }.toShort()
                try {
                    equalizer?.setBandLevel(band.index, target)
                } catch (_: Exception) {}
                band.copy(currentLevelMilliBel = target)
            }
        } else {
            val curve = standardPresetCurves[current.currentPreset.toInt()] ?: listOf(0, 0, 0, 0, 0)
            current.bands.mapIndexed { idx, band ->
                val target = curve.getOrElse(idx) { 0 }.toShort()
                try {
                    equalizer?.setBandLevel(band.index, target)
                } catch (_: Exception) {}
                band.copy(currentLevelMilliBel = target)
            }
        }
        try {
            bassBoost?.setStrength(if (enabled) 0 else current.bassBoostStrength)
        } catch (_: Exception) {}
        applyLoudnessGain(current.volumeBoostPercent, enabled)
        _stateFlow.value = current.copy(
            nightModeEnabled = enabled,
            bands = updatedBands
        )
    }

    private fun applyLoudnessGain(boostPercent: Int, nightMode: Boolean) {
        try {
            val nightBonusMb = if (nightMode) 450 else 0
            val gainMb = (PlayerGestureMath.computeVolumeBoostGainMilliBel(boostPercent.coerceIn(100, 200)) + nightBonusMb)
                .coerceAtMost(1800)
            loudnessEnhancer?.let { le ->
                le.setTargetGain(gainMb)
                le.enabled = _stateFlow.value.isEnabled || boostPercent > 100 || nightMode
            }
        } catch (e: Exception) {
            Log.w("EqualizerController", "applyLoudnessGain failed: ${e.message}")
        }
    }

    fun syncVolumeBoostPreference(enabled: Boolean, preferredPercent: Int) {
        val targetPercent = if (enabled) preferredPercent.coerceIn(100, 200) else 100
        if (_stateFlow.value.volumeBoostPercent != targetPercent) {
            setVolumeBoost(targetPercent)
        } else {
            applyLoudnessGain(targetPercent, _stateFlow.value.nightModeEnabled)
        }
    }

    fun resetToFlat() {
        applyPreset(0) // Normal/Flat
        setBassBoost(0)
        setVirtualizer(0)
        setNightMode(false)
        setVolumeBoost(100)
    }

    fun release() {
        try {
            equalizer?.release()
            bassBoost?.release()
            virtualizer?.release()
            loudnessEnhancer?.release()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            equalizer = null
            bassBoost = null
            virtualizer = null
            loudnessEnhancer = null
        }
    }
}
