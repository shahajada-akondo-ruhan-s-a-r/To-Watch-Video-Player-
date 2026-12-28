package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class ShareHubRedesignRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val insertedIds = mutableListOf<String>()

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            val db = ToWatchDatabase.getInstance(app)
            insertedIds.forEach { db.videoDao().deleteVideoById(it) }
        }
        insertedIds.clear()
    }

    @Test
    fun `share dashboard shows live radar quick pair buttons and manual ip dialog`() {
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home_share_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("share_hub_root").assertIsDisplayed()
        composeRule.onNodeWithTag("share_hero_radar_card").assertIsDisplayed()
        composeRule.onNodeWithTag("share_send_card").assertIsDisplayed()
        composeRule.onNodeWithTag("share_receive_card").assertIsDisplayed()

        listOf(
            "share_dash_scan_qr_btn",
            "share_dash_live_radar_btn",
            "share_dash_manual_ip_btn",
            "share_refresh_network_btn"
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag)
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
        }

        // Open Manual IP directly from Dashboard Quick Pair
        composeRule.onNodeWithTag("share_dash_manual_ip_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manual_ip_input").assertIsDisplayed()
        composeRule.onNodeWithTag("manual_port_input").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // Open Live Radar via Receive/Radar button and verify unified bottom dock
        composeRule.onNodeWithTag("share_dash_live_radar_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("receiver_live_radar").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("share_scan_qr_btn").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("share_manual_ip_btn").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("share_stop_receiving_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_hero_radar_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `share video picker folder filters and 3-tab sender hosting render cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            val db = ToWatchDatabase.getInstance(app)
            val v1 = VideoEntity(
                id = "share_redesign_v1",
                uri = "content://media/external/video/media/9901",
                title = "Nature Documentary 4K",
                filename = "nature_4k.mp4",
                folderPath = "/storage/emulated/0/Movies",
                folderName = "Movies",
                fileSize = 420_000_000L,
                duration = 180_000L,
                width = 3840,
                height = 2160,
                resolution = "4K",
                format = "MP4",
                mimeType = "video/mp4",
                dateAdded = 1700002000L,
                category = "Movies"
            )
            val v2 = VideoEntity(
                id = "share_redesign_v2",
                uri = "content://media/external/video/media/9902",
                title = "Weekend Vlog",
                filename = "weekend_vlog.mkv",
                folderPath = "/storage/emulated/0/Camera",
                folderName = "Camera",
                fileSize = 95_000_000L,
                duration = 45_000L,
                width = 1920,
                height = 1080,
                resolution = "1080p",
                format = "MKV",
                mimeType = "video/x-matroska",
                dateAdded = 1700002100L,
                category = "Other"
            )
            insertedIds.addAll(listOf(v1.id, v2.id))
            db.videoDao().insertVideos(listOf(v1, v2))
        }

        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home_share_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_send_card").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Verify folder filter row and search clear workflow
        composeRule.onNodeWithTag("share_picker_folder_row").assertIsDisplayed()
        composeRule.onNodeWithTag("share_picker_search_input").performTextInput("Nature")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Nature Documentary 4K").assertIsDisplayed()
        composeRule.onNodeWithTag("share_picker_search_clear_btn").performClick()
        composeRule.waitForIdle()

        // Select video and launch Sender Hosting
        composeRule.onNodeWithTag("video_list_row_share_redesign_v1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_start_sending_btn").performClick()
        composeRule.waitForIdle()

        // Verify 3-tab Hosting view: QR Code -> Radar -> Queue
        composeRule.onNodeWithTag("sender_tab_qr").assertIsDisplayed()
        val hasCopyPill = runCatching {
            composeRule.onNodeWithTag("share_host_copy_pill").performScrollTo().assertIsDisplayed()
        }.isSuccess
        if (!hasCopyPill) {
            composeRule.onNodeWithTag("share_no_wifi_qr_card").performScrollTo().assertIsDisplayed()
        }

        composeRule.onNodeWithTag("sender_tab_radar").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sender_live_radar").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("sender_tab_queue").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Nature Documentary 4K").assertIsDisplayed()

        composeRule.onNodeWithTag("share_back_btn").performClick()
        composeRule.waitForIdle()
    }
}
