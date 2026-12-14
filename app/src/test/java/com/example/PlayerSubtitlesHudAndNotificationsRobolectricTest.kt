package com.example

import android.app.Application
import android.graphics.Color as AndroidColor
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PlayerPreferences
import com.example.data.datastore.PreferencesManager
import com.example.data.repository.CacheBreakdown
import com.example.player.SubtitleTrackInfo
import com.example.player.SubtitleUtils
import com.example.player.ToWatchPlayerManager
import com.example.share.ShareTransferProgress
import com.example.ui.screens.player.SubtitleBottomSheet
import com.example.ui.screens.settings.CacheBreakdownVisualization
import com.example.ui.screens.settings.PlayerGestureStudioCard
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.theme.ToWatchTheme
import com.example.utils.ToWatchNotificationManager
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class PlayerSubtitlesHudAndNotificationsRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            val prefs = PreferencesManager(app)
            prefs.setNotifyPlaybackControls(true)
            prefs.setNotifyAppUpdates(true)
            prefs.setNotifyShareTransfers(true)
            prefs.setNotifyNewVideos(true)
            prefs.setAutoCleanCacheEnabled(false)
            prefs.setAutoCleanThresholdMb(250)
        }
        ToWatchPlayerManager.getInstance(app).toggleSubtitlesEnabled(true)
    }

    private fun sampleVideo(
        id: String,
        title: String,
        isHidden: Boolean = false,
        isTrashed: Boolean = false
    ) = VideoEntity(
        id = id,
        uri = "content://media/external/video/media/$id",
        title = title,
        filename = "$id.mp4",
        folderPath = "/storage/emulated/0/Movies",
        folderName = "Movies",
        fileSize = 24_000_000L,
        duration = 60_000L,
        width = 1920,
        height = 1080,
        resolution = "1080p",
        format = "MP4",
        mimeType = "video/mp4",
        dateAdded = 1700003000L,
        playbackPosition = 0L,
        isHidden = isHidden,
        isTrashed = isTrashed,
        category = "Movies"
    )

    @Test
    fun `SubtitleUtils cue shifting and opacity styling compute exact outputs`() {
        val srt = """
            1
            00:00:00,200 --> 00:00:01,500
            Hello world
        """.trimIndent()

        val shiftedForward = SubtitleUtils.shiftSubtitleTimestamps(srt, 500L)
        assertTrue(shiftedForward.contains("00:00:00,700 --> 00:00:02,000"))

        val shiftedBackwardClamped = SubtitleUtils.shiftSubtitleTimestamps(srt, -500L)
        assertTrue(shiftedBackwardClamped.contains("00:00:00,000 --> 00:00:01,000"))

        val vtt = """
            WEBVTT

            00:01.000 --> 00:03.250
            WebVTT line
        """.trimIndent()
        val shiftedVtt = SubtitleUtils.shiftSubtitleTimestamps(vtt, 250L)
        assertTrue(shiftedVtt.contains("00:00:01.250 --> 00:00:03.500"))

        val transparentBg = SubtitleUtils.buildStyleSpec("#FFEB3B", 0f, 20f)
        assertEquals(AndroidColor.TRANSPARENT, transparentBg.backgroundColorArgb)
        assertEquals(0xFFFFEB3B.toInt(), transparentBg.foregroundColorArgb)
        assertEquals(20f, transparentBg.fontSizeSp, 0.01f)

        val halfBg = SubtitleUtils.buildStyleSpec("#FFFFFF", 0.5f, 18f)
        assertEquals(127, AndroidColor.alpha(halfBg.backgroundColorArgb))

        val solidBg = SubtitleUtils.buildStyleSpec("#FFFFFF", 1f, 24f)
        assertEquals(255, AndroidColor.alpha(solidBg.backgroundColorArgb))
    }

    @Test
    fun `ToWatchNotificationManager guards baseline scans, deduplicates updates, and formats progress`() {
        val v1 = sampleVideo("1", "Alpha")
        val v2 = sampleVideo("2", "Beta")
        val hidden = sampleVideo("3", "Secret", isHidden = true)
        val trashed = sampleVideo("4", "Old", isTrashed = true)

        // Baseline guard: empty previous set suppresses cold-start library flood
        assertTrue(
            ToWatchNotificationManager.computeNewlyDiscoveredVideos(
                previousIds = emptySet(),
                currentVideos = listOf(v1, v2)
            ).isEmpty()
        )

        val discovered = ToWatchNotificationManager.computeNewlyDiscoveredVideos(
            previousIds = setOf("1"),
            currentVideos = listOf(v1, v2, hidden, trashed)
        )
        assertEquals(listOf(v2), discovered)

        val (singleTitle, singleBody) = ToWatchNotificationManager.buildNewVideosSummary(listOf(v2))
        assertEquals("1 new video found", singleTitle)
        assertTrue(singleBody.contains("Beta"))

        assertTrue(
            ToWatchNotificationManager.shouldNotifyForUpdate(
                latestVersion = "2.1.0",
                lastNotifiedVersion = "2.0.0",
                notifyUpdatesEnabled = true
            )
        )
        assertFalse(
            ToWatchNotificationManager.shouldNotifyForUpdate(
                latestVersion = "2.1.0",
                lastNotifiedVersion = "2.1.0",
                notifyUpdatesEnabled = true
            )
        )
        assertFalse(
            ToWatchNotificationManager.shouldNotifyForUpdate(
                latestVersion = "2.1.0",
                lastNotifiedVersion = "",
                notifyUpdatesEnabled = false
            )
        )

        val (shareTitle, shareDetail) = ToWatchNotificationManager.buildShareProgressText(
            ShareTransferProgress(
                isSender = true,
                currentFileName = "TripClip.mp4",
                fileIndex = 2,
                totalFiles = 4,
                bytesTransferred = 5_000_000L,
                totalBytes = 10_000_000L,
                speedMBps = 12.5f,
                progress = 0.5f,
                etaSeconds = 8L
            )
        )
        assertEquals("Sending via To Watch Share (50%)", shareTitle)
        assertTrue(shareDetail.contains("TripClip.mp4"))
        assertTrue(shareDetail.contains("File 2/4"))
    }

    @Test
    fun `ToWatchPlayerManager toggles subtitles off and back on cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val manager = ToWatchPlayerManager.getInstance(app)

        manager.toggleSubtitlesEnabled(false)
        assertFalse(manager.uiState.value.isSubtitlesEnabled)

        manager.toggleSubtitlesEnabled(true)
        assertTrue(manager.uiState.value.isSubtitlesEnabled)

        manager.setNotifyPlaybackControlsEnabled(false)
        assertFalse(manager.uiState.value.notifyPlaybackControlsEnabled)
        manager.setNotifyPlaybackControlsEnabled(true)
        assertTrue(manager.uiState.value.notifyPlaybackControlsEnabled)
    }

    @Test
    fun `SubtitleBottomSheet master switch re-enables subtitles after disabling`() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    ToWatchTheme {
                        var enabled by remember { mutableStateOf(false) }
                        SubtitleBottomSheet(
                            subtitleTracks = listOf(
                                SubtitleTrackInfo(
                                    groupIndex = 0,
                                    trackIndex = 0,
                                    id = "track_en",
                                    label = "English",
                                    language = "en",
                                    isSelected = enabled
                                )
                            ),
                            isSubtitlesEnabled = enabled,
                            syncDelayMs = 0L,
                            onToggleSubtitles = { enabled = it },
                            onSelectTrack = {},
                            onImportExternalSubtitle = {},
                            onAdjustDelay = {},
                            onDismiss = {}
                        )
                    }
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Off — tap to turn subtitles back on").assertIsDisplayed()
            composeRule.onNodeWithTag("subtitle_master_toggle_row").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Active: English").assertIsDisplayed()
        }
    }

    @Test
    fun `PlayerGestureStudioCard wraps capability chips and updates interactive zone hint`() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    ToWatchTheme {
                        Column(modifier = Modifier.padding(16.dp)) {
                            PlayerGestureStudioCard(preferences = PlayerPreferences())
                        }
                    }
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Mini Player & Dock Swipes").assertIsDisplayed()
            composeRule.onNodeWithTag("gesture_studio_zone_center").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(
                "Simulated: Center hold -> 2.0x boost + horizontal speed glide (1.25x..3.5x)"
            ).assertIsDisplayed()

            composeRule.onNodeWithTag("gesture_studio_zone_right").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(
                "Simulated: Right 35% swipe -> Volume bar appears on the opposite Left edge (boost up to 200%)"
            ).assertIsDisplayed()
        }
    }

    @Test
    fun `CacheBreakdownVisualization toggles Auto-Clean threshold chips`() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    ToWatchTheme {
                        var autoClean by remember { mutableStateOf(false) }
                        var thresholdMb by remember { mutableIntStateOf(250) }
                        Column(modifier = Modifier.padding(16.dp)) {
                            CacheBreakdownVisualization(
                                breakdown = CacheBreakdown(
                                    thumbnailCacheBytes = 15_000_000L,
                                    exoPlayerCacheBytes = 85_000_000L,
                                    screenshotCacheBytes = 4_000_000L,
                                    tempShareBytes = 12_000_000L
                                ),
                                autoCleanEnabled = autoClean,
                                autoCleanThresholdMb = thresholdMb,
                                onAutoCleanToggle = { autoClean = it },
                                onSelectThresholdMb = { thresholdMb = it }
                            )
                        }
                    }
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Auto-Clean Cache").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_autoclean_cache_switch").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("autoclean_chip_250").assertIsDisplayed()
            composeRule.onNodeWithTag("autoclean_chip_500").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("500 MB").assertIsDisplayed()
        }
    }

    @Test
    fun `SettingsScreen Notifications category exposes all four channel switches`() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = ViewModelProvider(activity)[ToWatchViewModel::class.java]
                activity.setContent {
                    ToWatchTheme {
                        SettingsScreen(viewModel = vm)
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_lazy_column")
                .performScrollToNode(hasTestTag("settings_cat_notifications"))
            composeRule.onNodeWithTag("settings_cat_notifications").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_notifications_column")
                .performScrollToNode(hasTestTag("notify_switch_playback"))
            composeRule.onNodeWithTag("notify_switch_playback").assertIsDisplayed()

            composeRule.onNodeWithTag("settings_notifications_column")
                .performScrollToNode(hasTestTag("notify_switch_updates"))
            composeRule.onNodeWithTag("notify_switch_updates").assertIsDisplayed()

            composeRule.onNodeWithTag("settings_notifications_column")
                .performScrollToNode(hasTestTag("notify_switch_share"))
            composeRule.onNodeWithTag("notify_switch_share").assertIsDisplayed()

            composeRule.onNodeWithTag("settings_notifications_column")
                .performScrollToNode(hasTestTag("notify_switch_new_videos"))
            composeRule.onNodeWithTag("notify_switch_new_videos").assertIsDisplayed()
        }
    }
}
