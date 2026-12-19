package com.example

import android.content.Context
import android.content.res.XmlResourceParser
import androidx.test.core.app.ApplicationProvider
import com.example.player.PipParamsHelper
import com.example.player.ToWatchPlayerManager
import com.example.ui.components.computeMiniPlayerScrubMs
import com.example.ui.components.resolveMiniPlayerControlPlan
import com.example.widget.ToWatchMiniPlayerWidgetProvider
import com.example.widget.WidgetLayoutTier
import com.example.widget.WidgetThemePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class WidgetsMiniPlayerPipRobolectricTest {

    @Test
    fun shouldPausePlayback_respectsBackgroundPlaybackAndPrivateVault() {
        assertTrue(
            ToWatchPlayerManager.shouldPausePlayback(
                isAudioOnly = false,
                isInPipMode = false,
                backgroundPlaybackEnabled = false,
                isPrivateVideo = false
            )
        )
        assertFalse(
            ToWatchPlayerManager.shouldPausePlayback(
                isAudioOnly = false,
                isInPipMode = false,
                backgroundPlaybackEnabled = true,
                isPrivateVideo = false
            )
        )
        assertFalse(
            ToWatchPlayerManager.shouldPausePlayback(
                isAudioOnly = true,
                isInPipMode = false,
                backgroundPlaybackEnabled = false,
                isPrivateVideo = false
            )
        )
        assertFalse(
            ToWatchPlayerManager.shouldPausePlayback(
                isAudioOnly = false,
                isInPipMode = true,
                backgroundPlaybackEnabled = false,
                isPrivateVideo = false
            )
        )
        assertTrue(
            ToWatchPlayerManager.shouldPausePlayback(
                isAudioOnly = true,
                isInPipMode = false,
                backgroundPlaybackEnabled = true,
                isPrivateVideo = true
            )
        )
        assertTrue(
            ToWatchPlayerManager.shouldPausePlayback(
                isAudioOnly = false,
                isInPipMode = false,
                backgroundPlaybackEnabled = true,
                isPrivateVideo = true
            )
        )
    }

    @Test
    fun widgetThemePaletteAndLayoutTierResolution_matchExpectedMappings() {
        assertEquals(
            WidgetThemePalette.LIGHT,
            ToWatchMiniPlayerWidgetProvider.resolveWidgetThemePalette("light", isSystemNight = true)
        )
        assertEquals(
            WidgetThemePalette.DARK,
            ToWatchMiniPlayerWidgetProvider.resolveWidgetThemePalette("dark", isSystemNight = false)
        )
        assertEquals(
            WidgetThemePalette.AMOLED,
            ToWatchMiniPlayerWidgetProvider.resolveWidgetThemePalette("amoled", isSystemNight = false)
        )
        assertEquals(
            WidgetThemePalette.DARK,
            ToWatchMiniPlayerWidgetProvider.resolveWidgetThemePalette("system", isSystemNight = true)
        )
        assertEquals(
            WidgetThemePalette.LIGHT,
            ToWatchMiniPlayerWidgetProvider.resolveWidgetThemePalette("system", isSystemNight = false)
        )

        assertEquals(
            R.layout.widget_mini_player_compact,
            ToWatchMiniPlayerWidgetProvider.resolveLayoutResId(WidgetLayoutTier.COMPACT)
        )
        assertEquals(
            R.layout.widget_mini_player,
            ToWatchMiniPlayerWidgetProvider.resolveLayoutResId(WidgetLayoutTier.STANDARD)
        )
        assertEquals(
            R.layout.widget_mini_player_expanded,
            ToWatchMiniPlayerWidgetProvider.resolveLayoutResId(WidgetLayoutTier.EXPANDED)
        )
    }

    @Test
    fun miniPlayerControlPlan_adaptsAcrossWidthBreakpoints() {
        val narrow = resolveMiniPlayerControlPlan(360f, hasPrevious = true, hasNext = true, supportsPip = true)
        assertFalse(narrow.showSkipTrackButtons)
        assertFalse(narrow.showSeek10Buttons)
        assertFalse(narrow.showPipButton)
        assertTrue(narrow.showVideoButton)

        val phone = resolveMiniPlayerControlPlan(412f, hasPrevious = true, hasNext = true, supportsPip = true)
        assertFalse(phone.showSkipTrackButtons)
        assertFalse(phone.showSeek10Buttons)
        assertTrue(phone.showPipButton)
        assertTrue(phone.showVideoButton)

        val medium = resolveMiniPlayerControlPlan(560f, hasPrevious = true, hasNext = true, supportsPip = false)
        assertTrue(medium.showSkipTrackButtons)
        assertFalse(medium.showSeek10Buttons)
        assertFalse(medium.showPipButton)
        assertTrue(medium.showVideoButton)

        val wide = resolveMiniPlayerControlPlan(720f, hasPrevious = false, hasNext = false, supportsPip = true)
        assertFalse(wide.showSkipTrackButtons)
        assertTrue(wide.showSeek10Buttons)
        assertTrue(wide.showPipButton)
        assertTrue(wide.showVideoButton)
    }

    @Test
    fun computeMiniPlayerScrubMs_clampsFractionAndHandlesZeroDuration() {
        assertEquals(0L, computeMiniPlayerScrubMs(0.5f, 0L))
        assertEquals(0L, computeMiniPlayerScrubMs(0.5f, -500L))
        assertEquals(0L, computeMiniPlayerScrubMs(-0.25f, 60_000L))
        assertEquals(30_000L, computeMiniPlayerScrubMs(0.5f, 60_000L))
        assertEquals(60_000L, computeMiniPlayerScrubMs(1.4f, 60_000L))
    }

    @Test
    fun pipParamsHelper_buildsParamsWithAutoEnterAndSeamlessResize() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val paramsEnabled = PipParamsHelper.buildPipParams(
            context = context,
            videoWidth = 1920,
            videoHeight = 1080,
            isPlaying = true,
            hasNext = true,
            autoEnterPipEnabled = true
        )
        assertNotNull(paramsEnabled)

        val paramsPaused = PipParamsHelper.buildPipParams(
            context = context,
            videoWidth = 1920,
            videoHeight = 1080,
            isPlaying = false,
            hasNext = false,
            autoEnterPipEnabled = true
        )
        assertNotNull(paramsPaused)

        val paramsDisabled = PipParamsHelper.buildPipParams(
            context = context,
            videoWidth = 1080,
            videoHeight = 1920,
            isPlaying = true,
            hasNext = false,
            autoEnterPipEnabled = false
        )
        assertNotNull(paramsDisabled)
    }

    @Test
    fun shortcutXml_containsAllExpectedActionConstants() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parser: XmlResourceParser = context.resources.getXml(R.xml.shortcuts)
        val actions = mutableSetOf<String>()
        var event = parser.eventType
        while (event != XmlResourceParser.END_DOCUMENT) {
            if (event == XmlResourceParser.START_TAG && parser.name == "intent") {
                for (i in 0 until parser.attributeCount) {
                    if (parser.getAttributeName(i) == "action") {
                        val action = parser.getAttributeValue(i)
                        if (!action.isNullOrBlank()) {
                            actions.add(action)
                        }
                    }
                }
            }
            event = parser.next()
        }
        parser.close()

        val expected = setOf(
            ToWatchMiniPlayerWidgetProvider.ACTION_RESUME_PLAYBACK,
            ToWatchMiniPlayerWidgetProvider.ACTION_OPEN_DIRECTORIES,
            ToWatchMiniPlayerWidgetProvider.ACTION_OPEN_SHARE,
            ToWatchMiniPlayerWidgetProvider.ACTION_OPEN_SAVED
        )
        assertTrue("Expected shortcuts $expected but found $actions", actions.containsAll(expected))
    }
}
