package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PreferencesManager
import com.example.ui.theme.AppDisplayFontFamily
import com.example.ui.theme.Typography
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class UiPolishAndNavBarRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val insertedIds = mutableListOf<String>()

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            val db = ToWatchDatabase.getInstance(app)
            insertedIds.forEach { db.videoDao().deleteVideoById(it) }
            PreferencesManager(app).setThemeMode("system")
        }
        insertedIds.clear()
    }

    @Test
    fun `typography uses multi-weight sans serif instead of single-weight font`() {
        assertEquals(FontFamily.SansSerif, AppDisplayFontFamily)
        assertEquals(FontWeight.Bold, Typography.titleLarge.fontWeight)
        assertEquals(FontWeight.SemiBold, Typography.titleMedium.fontWeight)
        assertEquals(FontWeight.SemiBold, Typography.titleSmall.fontWeight)
        assertEquals(FontWeight.Normal, Typography.bodyMedium.fontWeight)
        assertEquals(FontWeight.Medium, Typography.labelMedium.fontWeight)
    }

    @Test
    fun `floating dock and top app bar render cleanly with accessible 48dp+ touch targets`() {
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("compact_top_app_bar")
            .assertIsDisplayed()
            .assertHeightIsEqualTo(60.dp)

        composeRule.onNodeWithTag("main_bottom_nav_bar")
            .assertIsDisplayed()
            .assertHeightIsEqualTo(62.dp)

        listOf(
            "nav_item_home",
            "nav_item_videos",
            "nav_item_folders",
            "nav_item_library"
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
        }

        composeRule.onNodeWithTag("dock_action_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `light mode storage analyzer quick view sheet and all tabs render cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            val db = ToWatchDatabase.getInstance(app)
            val sample = VideoEntity(
                id = "ui_polish_sample_1",
                uri = "content://media/external/video/media/8881",
                title = "Light Mode Sample Video",
                filename = "light_mode_sample.mkv",
                folderPath = "/storage/emulated/0/Movies",
                folderName = "Movies",
                fileSize = 180_000_000L,
                duration = 95_000L,
                width = 1920,
                height = 1080,
                resolution = "1080p",
                format = "MKV",
                mimeType = "video/x-matroska",
                dateAdded = 1700001000L,
                playbackPosition = 20_000L,
                category = "Movies"
            )
            insertedIds.add(sample.id)
            db.videoDao().insertVideos(listOf(sample))
        }

        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // Verify Settings version badge matches bumped BuildConfig.VERSION_NAME (v1.1)
        composeRule.onNodeWithTag("top_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_version_badge").assertIsDisplayed()
        composeRule.onNodeWithText("v${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_cat_appearance"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_cat_appearance").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_appearance_column")
            .performScrollToNode(hasTestTag("settings_theme_mode_item"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_theme_mode_item").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("theme_option_light").performClick()
        composeRule.waitForIdle()

        // Exit Appearance -> Settings Hub -> Home (Settings hides floating dock)
        composeRule.onNodeWithTag("settings_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_back_btn").performClick()
        composeRule.waitForIdle()

        // Verify Home, Quick View sheet on Videos, and Library & Tools clean layout in Light Mode
        composeRule.onNodeWithText("To Watch").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_item_videos").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("videos_quick_view_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_view_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_view_close_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_item_library").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_open_file_btn")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("library_quick_playlists").assertDoesNotExist()
        composeRule.onNodeWithTag("library_quick_open_file").assertDoesNotExist()
        composeRule.onNodeWithTag("library_quick_vault").assertDoesNotExist()
        composeRule.onNodeWithTag("library_share_card").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_card_playlists").assertIsDisplayed()

        composeRule.onNodeWithTag("tool_card_smart_storage_analyzer")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Smart Storage Analyzer").assertIsDisplayed()
        composeRule.onNodeWithText("Device Internal Storage").assertIsDisplayed()
    }
}
