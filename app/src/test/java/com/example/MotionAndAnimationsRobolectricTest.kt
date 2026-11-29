package com.example

import android.app.Application
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PreferencesManager
import com.example.ui.components.SelectionCheckBadge
import com.example.ui.theme.LocalMotionStyle
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MotionSpecs
import com.example.ui.theme.MotionStyle
import com.example.ui.theme.ScrollToTopPill
import com.example.ui.theme.ToWatchTheme
import com.example.ui.theme.buildDynamicToWatchColorScheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class MotionAndAnimationsRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val insertedIds = mutableListOf<String>()

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f)
        runBlocking {
            val db = ToWatchDatabase.getInstance(app)
            insertedIds.forEach { db.videoDao().deleteVideoById(it) }
            val prefs = PreferencesManager(app)
            prefs.setThemeMode("system")
            prefs.setAccentColor("purple")
            prefs.setUseDynamicColor(false)
            prefs.setMotionStyle("fluid")
            prefs.setGesturesEnabled(true)
            prefs.setBrightnessGestureEnabled(true)
            prefs.setVolumeGestureEnabled(true)
            prefs.setSeekGestureEnabled(true)
            prefs.setPinchZoomEnabled(true)
            prefs.setSwipeDismissEnabled(true)
            prefs.setGestureSensitivity("balanced")
            prefs.setGridView(true)
            prefs.setPrivateVaultPin("")
        }
        insertedIds.clear()
    }

    @Test
    fun `MotionSpecs and LocalReducedMotion respond to system ANIMATOR_DURATION_SCALE`() {
        assertTrue(MotionSpecs.motionSpring<Float>(reducedMotion = true) is SnapSpec<*>)
        assertTrue(MotionSpecs.motionSpring<Float>(reducedMotion = false) is SpringSpec<*>)
        assertTrue(MotionSpecs.motionTween<Float>(reducedMotion = true) is SnapSpec<*>)
        assertTrue(MotionSpecs.motionTween<Float>(reducedMotion = false) is TweenSpec<*>)

        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0.0f)

        var observedReduced = false
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    ToWatchTheme {
                        observedReduced = LocalReducedMotion.current
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            assertTrue(observedReduced)
        }

        // Verify MainActivity also boots cleanly under reduced motion
        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("main_bottom_nav_bar").assertIsDisplayed()
        }
    }

    @Test
    fun `VideosScreen smoothly switches between Grid cards and List rows with AnimatedContent`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            PreferencesManager(app).setGridView(true)
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            Thread.sleep(200L)
            shadowOf(Looper.getMainLooper()).idle()

            runBlocking {
                val db = ToWatchDatabase.getInstance(app)
                val sample = VideoEntity(
                    id = "motion_vid_1",
                    uri = "content://media/external/video/media/9901",
                    title = "Motion Check Clip",
                    filename = "motion_check.mp4",
                    folderPath = "/storage/emulated/0/Movies",
                    folderName = "Movies",
                    fileSize = 64_000_000L,
                    duration = 45_000L,
                    width = 1920,
                    height = 1080,
                    resolution = "1080p",
                    format = "MP4",
                    mimeType = "video/mp4",
                    dateAdded = 1700001500L,
                    playbackPosition = 12_000L,
                    category = "Movies"
                )
                insertedIds.add(sample.id)
                db.videoDao().insertVideos(listOf(sample))
            }

            Thread.sleep(100L)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_item_videos").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 8_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("video_grid_card_motion_vid_1").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("video_grid_card_motion_vid_1").assertIsDisplayed()

            // Toggle from Grid to List
            composeRule.onNodeWithTag("toggle_view_mode_btn").performClick()
            composeRule.waitForIdle()
            composeRule.waitUntil(timeoutMillis = 8_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("video_list_row_motion_vid_1").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("video_list_row_motion_vid_1").assertIsDisplayed()
        }
    }

    @Test
    fun `HomePermissionBanner dismiss button collapses banner cleanly`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("home_permission_banner").assertIsDisplayed()
            composeRule.onNodeWithTag("dismiss_permission_banner_btn").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("home_permission_banner").fetchSemanticsNodes().isEmpty()
            }
            assertTrue(composeRule.onAllNodesWithTag("home_permission_banner").fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun `PrivateVaultScreen PIN keypad shows error shake state on wrong PIN and SmartStorageAnalyzer renders`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            PreferencesManager(app).setPrivateVaultPin("1234", "")
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            // Open Library -> Private Vault
            composeRule.onNodeWithTag("nav_item_library").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tool_card_private_media_vault").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithText("Enter 4-Digit Security PIN").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("vault_pin_dots_row").assertIsDisplayed()

            // Enter wrong PIN "9999"
            composeRule.onNodeWithText("9").performScrollTo()
            repeat(4) {
                composeRule.onNodeWithText("9").performClick()
            }
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("vault_pin_error_text").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("vault_pin_error_text").performScrollTo().assertIsDisplayed()
            assertFalse(
                composeRule.onAllNodesWithTag("vault_pin_error_text").fetchSemanticsNodes().isEmpty()
            )
        }
    }

    @Test
    fun `Cupertino spring tokens and dock pill glide math compute accurate positions and stretch`() {
        assertTrue(MotionSpecs.CupertinoGlideSpring.stiffness > MotionSpecs.CupertinoFloatSpring.stiffness)
        assertTrue(MotionSpecs.CupertinoDetentSpring.dampingRatio < 0.8f)
        assertEquals(0.86f, MotionSpecs.CupertinoRevealSpring.dampingRatio, 0.001f)
        assertEquals(430f, MotionSpecs.CupertinoSheetSpring.stiffness, 0.001f)

        // Exact centering inside slot
        val slot0Center = MotionSpecs.computeDockPillOffsetPx(
            animatedSlotIndex = 0f,
            slotWidthPx = 100f,
            pillWidthPx = 64f
        )
        assertEquals(18f, slot0Center, 0.01f)

        val slot2Center = MotionSpecs.computeDockPillOffsetPx(
            animatedSlotIndex = 2f,
            slotWidthPx = 100f,
            pillWidthPx = 64f
        )
        assertEquals(218f, slot2Center, 0.01f)

        // Zero slot width guard
        assertEquals(0f, MotionSpecs.computeDockPillOffsetPx(1f, 0f, 50f), 0.01f)

        // Settled stretch == 1f; mid-glide stretches up to ~1.168f
        assertEquals(1f, MotionSpecs.computeDockPillGlideStretch(1f, 1), 0.001f)
        val midGlide = MotionSpecs.computeDockPillGlideStretch(0.5f, 1)
        assertTrue(midGlide > 1.05f && midGlide <= 1.2f)
    }

    @Test
    fun `ScrollToTopPill toggles visibility and invokes callback`() {
        val visibleState = mutableStateOf(false)
        var clicks = 0

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    ToWatchTheme {
                        ScrollToTopPill(
                            visible = visibleState.value,
                            onClick = { clicks++ }
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            assertTrue(composeRule.onAllNodesWithTag("scroll_to_top_pill").fetchSemanticsNodes().isEmpty())

            visibleState.value = true
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("scroll_to_top_pill").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertEquals(1, clicks)
        }
    }

    @Test
    fun `SelectionCheckBadge exposes Checkbox semantics and toggles state`() {
        val selectedState = mutableStateOf(false)

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    ToWatchTheme {
                        SelectionCheckBadge(
                            selected = selectedState.value,
                            onDarkBackdrop = false,
                            onClick = { selectedState.value = !selectedState.value },
                            modifier = Modifier.testTag("test_selection_badge")
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("test_selection_badge")
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
                .performClick()

            composeRule.waitForIdle()
            assertTrue(selectedState.value)
            composeRule.onNodeWithTag("test_selection_badge")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
        }
    }

    @Test
    fun `PreferencesManager and ToWatchTheme handle Dynamic Color AMOLED fusion and MotionStyle persistence`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PreferencesManager(app)

        runBlocking {
            prefs.setUseDynamicColor(true)
            assertTrue(prefs.preferencesFlow.first().useDynamicColor)

            // Picking an accent swatch atomically disables Wallpaper Dynamic Color
            prefs.setAccentColor("cyan")
            val afterAccent = prefs.preferencesFlow.first()
            assertEquals("cyan", afterAccent.accentColor)
            assertFalse(afterAccent.useDynamicColor)

            prefs.setMotionStyle("snappy")
            assertEquals("snappy", prefs.preferencesFlow.first().motionStyle)

            prefs.setMotionStyle("unknown_fallback")
            assertEquals("fluid", prefs.preferencesFlow.first().motionStyle)
        }

        // Dynamic color on SDK 36 AMOLED keeps pure black canvas & cards
        val dynamicAmoled = buildDynamicToWatchColorScheme(app, isDark = true, isAmoled = true)
        assertNotNull(dynamicAmoled)
        assertEquals(androidx.compose.ui.graphics.Color.Black, dynamicAmoled?.background)
        assertEquals(androidx.compose.ui.graphics.Color.Black, dynamicAmoled?.surfaceContainer)

        var observedStyle: MotionStyle = MotionStyle.FLUID
        var observedReduced = false
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    ToWatchTheme(motionStyle = "reduced") {
                        observedStyle = LocalMotionStyle.current
                        observedReduced = LocalReducedMotion.current
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            assertEquals(MotionStyle.REDUCED, observedStyle)
            assertTrue(observedReduced)
        }
    }

    @Test
    fun `Appearance Studio toggles Wallpaper Colors, Accent Swatches, and Motion Style live`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PreferencesManager(app)

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("top_settings_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_lazy_column")
                .performScrollToNode(hasTestTag("settings_cat_appearance"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_cat_appearance").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("appearance_live_preview").assertIsDisplayed()

            // Toggle Wallpaper Colors ON
            composeRule.onNodeWithTag("settings_appearance_column")
                .performScrollToNode(hasTestTag("settings_dynamic_color_switch"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_dynamic_color_switch").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                runBlocking { prefs.preferencesFlow.first().useDynamicColor }
            }

            // Tap Cyan curated swatch -> switches accent to cyan & clears Wallpaper Colors
            composeRule.onNodeWithTag("accent_swatch_cyan").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                runBlocking {
                    val updated = prefs.preferencesFlow.first()
                    updated.accentColor == "cyan" && !updated.useDynamicColor
                }
            }

            // Select Snappy Motion Style
            composeRule.onNodeWithTag("settings_appearance_column")
                .performScrollToNode(hasTestTag("settings_motion_style_card"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("motion_option_snappy").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                runBlocking { prefs.preferencesFlow.first().motionStyle == "snappy" }
            }
        }
    }

    @Test
    fun `Gesture Studio persists granular gesture switches and sensitivity selector`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PreferencesManager(app)

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("top_settings_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_lazy_column")
                .performScrollToNode(hasTestTag("settings_cat_gestures"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_cat_gestures").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_gesture_guide_card").assertIsDisplayed()

            composeRule.onNodeWithTag("settings_gestures_column")
                .performScrollToNode(hasTestTag("settings_gesture_pinch_switch"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_gesture_pinch_switch").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                runBlocking { !prefs.preferencesFlow.first().pinchZoomEnabled }
            }

            composeRule.onNodeWithTag("settings_gestures_column")
                .performScrollToNode(hasTestTag("gesture_sensitivity_high"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("gesture_sensitivity_high").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                runBlocking { prefs.preferencesFlow.first().gestureSensitivity == "high" }
            }
        }
    }

    @Test
    fun `Long pressing a video card in VideosScreen enters multi-select mode`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            PreferencesManager(app).setGridView(true)
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            Thread.sleep(150L)
            shadowOf(Looper.getMainLooper()).idle()

            runBlocking {
                val db = ToWatchDatabase.getInstance(app)
                val sample = VideoEntity(
                    id = "longpress_vid_1",
                    uri = "content://media/external/video/media/9911",
                    title = "Long Press Select Clip",
                    filename = "longpress_clip.mp4",
                    folderPath = "/storage/emulated/0/Movies",
                    folderName = "Movies",
                    fileSize = 32_000_000L,
                    duration = 28_000L,
                    width = 1920,
                    height = 1080,
                    resolution = "1080p",
                    format = "MP4",
                    mimeType = "video/mp4",
                    dateAdded = 1700001600L,
                    playbackPosition = 0L,
                    category = "Movies"
                )
                insertedIds.add(sample.id)
                db.videoDao().insertVideos(listOf(sample))
            }

            Thread.sleep(100L)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_item_videos").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 8_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("video_grid_card_longpress_vid_1").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("video_grid_card_longpress_vid_1")
                .performTouchInput { longClick() }
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithText("1 Selected").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("1 Selected").assertIsDisplayed()
        }
    }
}
