package com.example

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PreferencesManager
import com.example.player.PlayerGestureMath
import com.example.player.ToWatchPlayerManager
import com.example.ui.screens.home.RecommendationCard
import com.example.ui.screens.player.Mode360StatusPill
import com.example.ui.screens.player.UpNextCountdownOverlay
import com.example.ui.screens.player.extractAmbientGlowPalette
import com.example.ui.theme.ToWatchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class PlayerResponsiveAndModesRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking(Dispatchers.IO) {
            ToWatchDatabase.getInstance(app).clearAllTables()
        }
    }

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            withContext(Dispatchers.IO) {
                ToWatchDatabase.getInstance(app).clearAllTables()
            }
            val prefs = PreferencesManager(app)
            prefs.setDefaultSpeed(1.0f)
            prefs.setAutoPlayNextEnabled(true)
            prefs.setAmbientModeEnabled(false)
            prefs.setVolumeBoostLevelPercent(135)
            prefs.setVolumeBoostEnabled(false)
        }
        val manager = ToWatchPlayerManager.getInstance(app)
        manager.set360ModeEnabled(false)
        manager.set360GyroEnabled(true)
        manager.setAutoPlayNextEnabled(true)
        manager.cancelUpNextCountdown()
        manager.syncVolumeBoostPreference(enabled = false, levelPercent = 135)
        manager.resetTimersForTesting()
    }

    private fun sampleVideo(id: String, title: String) = VideoEntity(
        id = id,
        uri = "content://media/external/video/media/$id",
        title = title,
        filename = "$id.mp4",
        folderPath = "/storage/emulated/0/Movies",
        folderName = "Movies",
        fileSize = 48_000_000L,
        duration = 65_000L,
        width = 1920,
        height = 1080,
        resolution = "1080p",
        format = "MP4",
        mimeType = "video/mp4",
        dateAdded = 1700002000L,
        playbackPosition = 0L,
        category = "Movies"
    )

    @Test
    fun `PlayerGestureMath lock auto-hide, dialog clamp, 360 delta, fluid speed glide, volume boost, and ambient rgb work deterministically`() {
        // Locked screen: hidden during playback, revealed briefly on tap
        assertFalse(
            PlayerGestureMath.resolveLockButtonVisibility(
                isLocked = true,
                areControlsVisible = false,
                lockedRevealActive = false
            )
        )
        assertTrue(
            PlayerGestureMath.resolveLockButtonVisibility(
                isLocked = true,
                areControlsVisible = false,
                lockedRevealActive = true
            )
        )
        // Unlocked screen follows standard controls
        assertTrue(
            PlayerGestureMath.resolveLockButtonVisibility(
                isLocked = false,
                areControlsVisible = true,
                lockedRevealActive = false
            )
        )
        assertFalse(
            PlayerGestureMath.resolveLockButtonVisibility(
                isLocked = false,
                areControlsVisible = false,
                lockedRevealActive = true
            )
        )
        // Always hidden in PiP
        assertFalse(
            PlayerGestureMath.resolveLockButtonVisibility(
                isLocked = true,
                areControlsVisible = true,
                lockedRevealActive = true,
                isInPipMode = true
            )
        )

        // Responsive scrollable dialog height clamping
        assertEquals(240f, PlayerGestureMath.clampDialogScrollMaxHeightDp(0f), 0.01f)
        val landscapeMax = PlayerGestureMath.clampDialogScrollMaxHeightDp(360f)
        assertTrue(landscapeMax in 136f..180f)
        assertEquals(360f, PlayerGestureMath.clampDialogScrollMaxHeightDp(1000f), 0.01f)

        // 360 touch drag angle delta
        assertEquals(0f, PlayerGestureMath.compute360TouchDeltaDegrees(10f, 0f), 0.001f)
        val yaw = PlayerGestureMath.compute360TouchDeltaDegrees(100f, 1000f, 175f)
        assertEquals(17.5f, yaw, 0.01f)
        assertEquals(-45f, PlayerGestureMath.compute360TouchDeltaDegrees(-900f, 500f, 175f), 0.01f)

        // Fluid long-press speed glide (1.25x..3.5x) & gauge progress
        assertEquals(2.0f, PlayerGestureMath.computeFluidBoostSpeed(2.0f, 0f, 280f), 0.001f)
        assertTrue(PlayerGestureMath.computeFluidBoostSpeed(2.0f, 95f, 280f) > 2.5f)
        assertEquals(3.5f, PlayerGestureMath.computeFluidBoostSpeed(2.0f, 500f, 280f), 0.001f)
        assertEquals(1.25f, PlayerGestureMath.computeFluidBoostSpeed(2.0f, -500f, 280f), 0.001f)
        assertEquals(0f, PlayerGestureMath.computeBoostSpeedProgress(1.25f), 0.001f)
        assertEquals(1f, PlayerGestureMath.computeBoostSpeedProgress(3.5f), 0.001f)

        // Unified 200% volume boost mapping & drag math
        assertEquals(0, PlayerGestureMath.computeVolumeBoostGainMilliBel(100))
        assertEquals(900, PlayerGestureMath.computeVolumeBoostGainMilliBel(150))
        assertEquals(1800, PlayerGestureMath.computeVolumeBoostGainMilliBel(200))
        assertEquals(
            100,
            PlayerGestureMath.computeUnifiedVolumeDragPercent(
                baseCombinedPercent = 80f,
                dragDeltaY = 120f,
                fullRangePx = 300f,
                volumeBoostEnabled = false
            )
        )
        val boostedPercent = PlayerGestureMath.computeUnifiedVolumeDragPercent(
            baseCombinedPercent = 90f,
            dragDeltaY = 150f,
            fullRangePx = 300f,
            volumeBoostEnabled = true
        )
        assertEquals(190, boostedPercent)

        // Ambient glow RGB normalization: dark black falls back; vivid preserves hue inside 18..235
        val fallback = Triple(40, 80, 200)
        assertEquals(fallback, PlayerGestureMath.normalizeAmbientGlowRgb(2, 3, 4, fallback))
        val boosted = PlayerGestureMath.normalizeAmbientGlowRgb(220, 40, 30, fallback)
        assertTrue(boosted.first in 18..235 && boosted.second in 18..235 && boosted.third in 18..235)
        assertTrue(boosted.first > boosted.third)
    }

    @Test
    fun `extractAmbientGlowPalette samples 4-edge bitmap regions cleanly`() {
        val bmp = Bitmap.createBitmap(24, 14, Bitmap.Config.ARGB_8888)
        for (y in 0 until 14) {
            for (x in 0 until 24) {
                val color = when {
                    y < 4 -> android.graphics.Color.rgb(220, 40, 40)
                    y >= 10 -> android.graphics.Color.rgb(30, 60, 220)
                    x < 8 -> android.graphics.Color.rgb(30, 200, 70)
                    else -> android.graphics.Color.rgb(210, 170, 30)
                }
                bmp.setPixel(x, y, color)
            }
        }
        val palette = extractAmbientGlowPalette(
            bitmap = bmp,
            fallbackPrimary = Color.Magenta,
            fallbackSecondary = Color.Cyan
        )
        assertTrue(palette.topColor.red > palette.topColor.blue)
        assertTrue(palette.bottomColor.blue > palette.bottomColor.red)
        bmp.recycle()
    }

    @Test
    fun `PreferencesManager persists autoPlayNextEnabled, ambientModeEnabled, and volumeBoostLevelPercent`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PreferencesManager(app)
        runBlocking {
            val initial = prefs.preferencesFlow.first()
            assertTrue(initial.autoPlayNextEnabled)
            assertFalse(initial.ambientModeEnabled)

            prefs.setAutoPlayNextEnabled(false)
            prefs.setAmbientModeEnabled(true)
            prefs.setVolumeBoostEnabled(true)
            prefs.setVolumeBoostLevelPercent(175)

            val updated = prefs.preferencesFlow.first()
            assertFalse(updated.autoPlayNextEnabled)
            assertTrue(updated.ambientModeEnabled)
            assertTrue(updated.volumeBoostEnabled)
            assertEquals(175, updated.volumeBoostLevelPercent)
        }
    }

    @Test
    fun `ToWatchPlayerManager manages 360 state, volume boost sync, and Auto-play Next queue state`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val manager = ToWatchPlayerManager.getInstance(app)
        val v1 = sampleVideo("q1", "First Episode")
        val v2 = sampleVideo("q2", "Second Episode")

        manager.setQueue(listOf(v1, v2), startIndex = 0)
        assertEquals("q2", manager.peekNextInQueue()?.id)

        manager.set360ModeEnabled(true)
        assertTrue(manager.uiState.value.is360ModeEnabled)
        assertTrue(manager.uiState.value.is360GyroEnabled)

        manager.set360GyroEnabled(false)
        assertFalse(manager.uiState.value.is360GyroEnabled)

        manager.set360ModeEnabled(false)
        assertFalse(manager.uiState.value.is360ModeEnabled)

        manager.syncVolumeBoostPreference(enabled = true, levelPercent = 180)
        assertEquals(180, manager.equalizerController.state.volumeBoostPercent)
        manager.syncVolumeBoostPreference(enabled = false, levelPercent = 180)
        assertEquals(100, manager.equalizerController.state.volumeBoostPercent)

        manager.setAutoPlayNextEnabled(false)
        assertFalse(manager.uiState.value.autoPlayNextEnabled)
        assertNull(manager.uiState.value.upNextVideo)
    }

    @Test
    fun `UpNextCountdownOverlay and Mode360StatusPill render and trigger callbacks`() {
        val nextVid = sampleVideo("upnext_1", "Next Adventure Clip")
        var playNowClicks = 0
        var cancelClicks = 0
        val gyroState = mutableStateOf(true)
        var recenterClicks = 0
        var exit360Clicks = 0

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    ToWatchTheme {
                        UpNextCountdownOverlay(
                            visible = true,
                            nextVideo = nextVid,
                            secondsRemaining = 4,
                            isShortHeight = true,
                            onPlayNow = { playNowClicks++ },
                            onCancel = { cancelClicks++ }
                        )
                        Mode360StatusPill(
                            visible = true,
                            isGyroEnabled = gyroState.value,
                            hasGyroSensor = true,
                            onToggleGyro = { gyroState.value = !gyroState.value },
                            onRecenter = { recenterClicks++ },
                            onExit360 = { exit360Clicks++ }
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("player_up_next_overlay").assertIsDisplayed()
            composeRule.onNodeWithText("UP NEXT IN 4S").assertIsDisplayed()
            composeRule.onNodeWithText("Next Adventure Clip").assertIsDisplayed()
            composeRule.onNodeWithTag("player_up_next_play_now_btn").performClick()
            composeRule.onNodeWithTag("player_up_next_cancel_btn").performClick()
            assertEquals(1, playNowClicks)
            assertEquals(1, cancelClicks)

            composeRule.onNodeWithTag("player_360_status_pill").assertIsDisplayed()
            composeRule.onNodeWithText("Gyro + Touch").assertIsDisplayed()
            composeRule.onNodeWithTag("player_360_recenter_btn").performClick()
            assertEquals(1, recenterClicks)
            composeRule.onNodeWithTag("player_360_gyro_toggle_btn").performClick()
            composeRule.waitForIdle()
            assertFalse(gyroState.value)
            composeRule.onNodeWithText("Touch").assertIsDisplayed()
            composeRule.onNodeWithTag("player_360_exit_btn").performClick()
            assertEquals(1, exit360Clicks)
        }
    }

    @Test
    fun `RecommendationCard renders clean thumbnail without three-dot menu`() {
        val recVideo = sampleVideo("rec_clean_1", "Clean Recommended Clip")
        var cardClicks = 0
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    ToWatchTheme {
                        RecommendationCard(
                            video = recVideo,
                            reasonTag = "Fresh Addition",
                            onClick = { cardClicks++ }
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("recommended_rec_clean_1").assertIsDisplayed()
            composeRule.onNodeWithTag("recommended_more_rec_clean_1").assertDoesNotExist()
            composeRule.onNodeWithTag("recommended_rec_clean_1").performClick()
            assertEquals(1, cardClicks)
        }
    }

    @Test
    fun `Library tabs render sliding indicator and switch cleanly across Favorites Watch Later History and Trash`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_item_library").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("library_lazy_grid")
                .performScrollToNode(hasTestTag("library_tab_favorites"))
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("library_tab_sliding_indicator").assertIsDisplayed()
            composeRule.onNodeWithTag("library_tab_watch_later").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("library_lazy_grid")
                .performScrollToNode(hasTestTag("library_tab_content_watch_later_empty"))
            composeRule.onNodeWithTag("library_tab_content_watch_later_empty").assertIsDisplayed()

            composeRule.onNodeWithTag("library_tab_history").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("library_lazy_grid")
                .performScrollToNode(hasTestTag("library_tab_content_history_empty"))
            composeRule.onNodeWithTag("library_tab_content_history_empty").assertIsDisplayed()

            composeRule.onNodeWithTag("library_tab_trash").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("library_lazy_grid")
                .performScrollToNode(hasTestTag("library_tab_content_trash_empty"))
            composeRule.onNodeWithTag("library_tab_content_trash_empty").assertIsDisplayed()

            composeRule.onNodeWithTag("library_tab_favorites").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("library_lazy_grid")
                .performScrollToNode(hasTestTag("library_tab_content_favorites_empty"))
            composeRule.onNodeWithTag("library_tab_content_favorites_empty").assertIsDisplayed()
        }
    }

    @Test
    fun `Settings Audio reveals Volume Boost level slider and presets when toggled on`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PreferencesManager(app)
        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("top_settings_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_lazy_column")
                .performScrollToNode(hasTestTag("settings_cat_audio"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_cat_audio").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_volume_boost_switch").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                runBlocking { prefs.preferencesFlow.first().volumeBoostEnabled }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_volume_boost_slider").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("settings_volume_boost_preset_175").performScrollTo().assertIsDisplayed().performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                runBlocking {
                    val p = prefs.preferencesFlow.first()
                    p.volumeBoostEnabled && p.volumeBoostLevelPercent == 175
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `Compact landscape Settings scrolls Playback Speed 3_0x and toggles Auto-play Next & Ambient Glow plus scrollable NavigationRail`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PreferencesManager(app)

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            // Landscape compact-height should render scrollable NavigationRail cleanly
            composeRule.onNodeWithTag("main_nav_rail").assertIsDisplayed()
            composeRule.onNodeWithTag("rail_item_library").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("rail_item_settings").performScrollTo().assertIsDisplayed()

            composeRule.onNodeWithTag("top_settings_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_lazy_column")
                .performScrollToNode(hasTestTag("settings_cat_player"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_cat_player").performClick()
            composeRule.waitForIdle()

            // Toggle Auto-play Next OFF and Ambient Glow ON
            composeRule.onNodeWithTag("settings_autoplay_next_switch").performScrollTo().performClick()
            composeRule.onNodeWithTag("settings_ambient_mode_switch").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                runBlocking {
                    val p = prefs.preferencesFlow.first()
                    !p.autoPlayNextEnabled && p.ambientModeEnabled
                }
            }

            // Open Default Playback Speed dialog on short 360dp landscape height and scroll to 3.0x
            composeRule.onNodeWithText("Default Playback Speed").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_speed_dialog_list").assertIsDisplayed()
            composeRule.onNodeWithText("3.0x").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                runBlocking { prefs.preferencesFlow.first().defaultSpeed == 3.0f }
            }
            assertNotNull(prefs)
        }
    }
}
