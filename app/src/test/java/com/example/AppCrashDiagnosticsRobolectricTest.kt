package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import com.example.player.ToWatchPlayerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class AppCrashDiagnosticsRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @After
    fun tearDown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        runBlocking(Dispatchers.IO) {
            ToWatchDatabase.getInstance(context).clearAllTables()
        }
        ToWatchPlayerManager.getInstance(context).resetTimersForTesting()
    }

    @Test
    fun `test MainActivity launches and switches all tabs and subscreens without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val playerManager = ToWatchPlayerManager.getInstance(context)
        assertNotNull(playerManager.exoPlayer)

        runBlocking {
            val db = ToWatchDatabase.getInstance(context)
            db.videoDao().insertVideos(
                listOf(
                    VideoEntity(
                        id = "test_vid_1",
                        uri = "content://media/external/video/media/999",
                        title = "Sample 1080p Video",
                        filename = "sample.mp4",
                        folderPath = "/storage/emulated/0/Movies",
                        folderName = "Movies",
                        fileSize = 42_000_000L,
                        duration = 120_000L,
                        width = 1920,
                        height = 1080,
                        resolution = "1080p",
                        format = "MP4",
                        mimeType = "video/mp4",
                        dateAdded = 1700000000L,
                        playbackPosition = 30_000L,
                        isFavorite = true,
                        category = "Movies"
                    ),
                    VideoEntity(
                        id = "test_vid_2",
                        uri = "content://media/external/video/media/1000",
                        title = "Vertical Short Clip",
                        filename = "short.mp4",
                        folderPath = "/storage/emulated/0/Movies",
                        folderName = "Movies",
                        fileSize = 8_000_000L,
                        duration = 25_000L,
                        width = 1080,
                        height = 1920,
                        resolution = "1080p",
                        format = "MP4",
                        mimeType = "video/mp4",
                        dateAdded = 1700000100L,
                        playbackPosition = 0L,
                        isWatchLater = true,
                        category = "Short Clips"
                    ),
                    VideoEntity(
                        id = "test_vid_3",
                        uri = "content://media/external/video/media/1001",
                        title = "Unknown Dimensions Clip",
                        filename = "unknown_dim.mkv",
                        folderPath = "/storage/emulated/0/Downloads",
                        folderName = "Downloads",
                        fileSize = 15_000_000L,
                        duration = 60_000L,
                        width = 0,
                        height = 0,
                        resolution = "Auto",
                        format = "MKV",
                        mimeType = "video/x-matroska",
                        dateAdded = 1700000200L,
                        playbackPosition = 0L,
                        category = "Other"
                    )
                )
            )
        }

        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // Videos tab + Grid/List toggle (exercises VideoThumbnail with 16:9, 9:16, and 0x0 videos)
        composeRule.onNodeWithTag("nav_item_videos").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toggle_view_mode_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toggle_view_mode_btn").performClick()
        composeRule.waitForIdle()

        // Folders tab -> FolderDetail -> Back
        composeRule.onNodeWithTag("nav_item_folders").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_card_Movies").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_detail_back_btn").performClick()
        composeRule.waitForIdle()

        // Library & Settings tabs + Theme Mode Selector verification (System (Default), Light, Dark, AMOLED Black)
        composeRule.onNodeWithTag("nav_item_library").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("top_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_cat_appearance"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_cat_appearance").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_appearance_column")
            .performScrollToNode(hasTestTag("settings_theme_mode_item"))
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            Thread.sleep(15L)
            shadowOf(Looper.getMainLooper()).idle()
            runCatching {
                composeRule.onNodeWithTag("settings_theme_mode_item")
                    .assertTextContains("System (Default)", substring = true)
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("settings_theme_mode_item")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("theme_option_system")
            .assertIsDisplayed()
            .assertTextContains("System (Default)", substring = true)
        composeRule.onNodeWithTag("theme_option_light")
            .assertIsDisplayed()
            .assertTextContains("Light", substring = true)
        composeRule.onNodeWithTag("theme_option_dark")
            .assertIsDisplayed()
            .assertTextContains("Dark", substring = true)
        composeRule.onNodeWithTag("theme_option_amoled")
            .assertIsDisplayed()
            .assertTextContains("AMOLED Black", substring = true)

        // Switch to AMOLED Black and verify Home/Library render cleanly
        composeRule.onNodeWithTag("theme_option_amoled").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            Thread.sleep(15L)
            shadowOf(Looper.getMainLooper()).idle()
            runCatching {
                composeRule.onNodeWithTag("settings_theme_mode_item")
                    .assertTextContains("AMOLED Black", substring = true)
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("settings_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_item_home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_item_library").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_cat_appearance"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_cat_appearance").performClick()
        composeRule.waitForIdle()

        // Switch to Light and restore System (Default)
        composeRule.onNodeWithTag("settings_appearance_column")
            .performScrollToNode(hasTestTag("settings_theme_mode_item"))
        composeRule.onNodeWithTag("settings_theme_mode_item").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("theme_option_light").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            Thread.sleep(15L)
            shadowOf(Looper.getMainLooper()).idle()
            runCatching {
                composeRule.onNodeWithTag("settings_theme_mode_item")
                    .assertTextContains("Light", substring = true)
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("settings_theme_mode_item").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("theme_option_system").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_item_home").performClick()
        composeRule.waitForIdle()

        // Search screen (FocusRequester + delayed focus + query filtering)
        composeRule.onNodeWithTag("home_search_button").performClick()
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_screen_input").performTextInput("Sample")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_back_btn").performClick()
        composeRule.waitForIdle()

        // Share Hub (Dashboard -> Send picker -> Back)
        composeRule.onNodeWithTag("home_share_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_send_card").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_back_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_back_btn").performClick()
        composeRule.waitForIdle()
    }
}
