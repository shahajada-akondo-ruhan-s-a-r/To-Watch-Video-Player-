package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PreferencesManager
import com.example.data.mediastore.MediaStoreScanner
import com.example.ui.components.VideoNativeThumbnailFetcher
import com.example.utils.MediaAccessLevel
import com.example.utils.PermissionCoordinator
import com.example.widget.ToWatchMiniPlayerWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class PermissionGrantCrashRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `granting media permission from denied state updates HomeScreen in light mode without crashing`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            val prefs = PreferencesManager(app)
            prefs.setThemeMode("light")
            prefs.setGridView(true)
        }

        // Verify initially denied
        val initialAudit = PermissionCoordinator.inspect(app)
        assertEquals(MediaAccessLevel.DENIED, initialAudit.mediaAccessLevel)
        assertFalse(initialAudit.canScanMedia)

        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.waitForIdle()

                // HomeScreen renders banner cleanly with 0 videos
                composeRule.onNodeWithTag("home_permission_banner").assertIsDisplayed()
                composeRule.onNodeWithTag("home_permission_allow_btn").performClick()
                composeRule.waitForIdle()

                // Rationale dialog opens cleanly and launches permission flow on Continue
                composeRule.onNodeWithTag("permission_rationale_confirm_btn").assertIsDisplayed()
                composeRule.onNodeWithTag("permission_rationale_confirm_btn").performClick()
                composeRule.waitForIdle()

                // Simulate user tapping "Allow all" in Android 14+ dialog & Activity resuming
                shadowOf(app).grantPermissions(
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                )
                scenario.moveToState(Lifecycle.State.STARTED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.waitForIdle()

                // Let the async empty MediaStore scan triggered by RESUMED finish before seeding fixture videos
                Thread.sleep(200L)
                shadowOf(Looper.getMainLooper()).idle()

                // Insert typical device videos (including 9:16 portrait, 16:9, 0x0, continue watching, favorite)
                runBlocking {
                    val db = ToWatchDatabase.getInstance(app)
                    db.videoDao().insertVideos(
                        listOf(
                            VideoEntity(
                                id = "ms_101",
                                uri = "content://media/external/video/media/101",
                                title = "VID 20260404 105517 201",
                                filename = "VID_20260404_105517_201.mp4",
                                folderPath = "DCIM/Camera",
                                folderName = "Camera",
                                fileSize = 28_000_000L,
                                duration = 28_000L,
                                width = 1440,
                                height = 2560,
                                resolution = "1440x2560",
                                format = "MP4",
                                mimeType = "video/mp4",
                                dateAdded = 1700001000L,
                                playbackPosition = 20_000L,
                                lastPlayed = 1700002000L,
                                category = "Camera Videos"
                            ),
                            VideoEntity(
                                id = "ms_102",
                                uri = "content://media/external/video/media/102",
                                title = "Cinema Clip 1080p",
                                filename = "cinema_clip.mkv",
                                folderPath = "Movies",
                                folderName = "Movies",
                                fileSize = 420_000_000L,
                                duration = 320_000L,
                                width = 1920,
                                height = 1080,
                                resolution = "1920x1080",
                                format = "MKV",
                                mimeType = "video/x-matroska",
                                dateAdded = 1700000900L,
                                isFavorite = true,
                                category = "Movies"
                            ),
                            VideoEntity(
                                id = "ms_103",
                                uri = "content://media/external/video/media/103",
                                title = "Zero Dim Edge Video",
                                filename = "edge_video.mp4",
                                folderPath = "Download",
                                folderName = "Download",
                                fileSize = 5_400_000L,
                                duration = 0L,
                                width = 0,
                                height = 0,
                                resolution = "SD",
                                format = "MP4",
                                mimeType = "video/mp4",
                                dateAdded = 1700000800L,
                                category = "Downloads"
                            )
                        )
                    )
                }

                Thread.sleep(100L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.waitForIdle()

                // Banner should disappear when FULL access is granted and all sections render without crashing
                assertTrue(
                    composeRule.onAllNodesWithTag("home_permission_banner").fetchSemanticsNodes().isEmpty()
                )
                composeRule.onNodeWithTag("home_lazy_grid")
                    .performScrollToNode(hasTestTag("continue_watching_ms_101"))
                composeRule.onNodeWithTag("continue_watching_ms_101").assertIsDisplayed()

                // Navigate to Videos tab so grid cards render immediately with the newly scanned videos
                composeRule.onNodeWithTag("nav_item_videos").performClick()
                composeRule.waitForIdle()
                composeRule.waitUntil(timeoutMillis = 8_000L) {
                    Thread.sleep(25L)
                    shadowOf(Looper.getMainLooper()).idle()
                    composeRule.onAllNodesWithTag("video_grid_card_ms_101").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("video_grid_card_ms_101").assertIsDisplayed()
            }
        } finally {
            runBlocking {
                val prefs = PreferencesManager(app)
                prefs.setThemeMode("system")
                prefs.setGridView(false)
                withContext(Dispatchers.IO) {
                    ToWatchDatabase.getInstance(app).clearAllTables()
                }
            }
        }
    }

    @Test
    fun `bitmap normalization, permission coordinator levels, scanner, and widget updates are crash-safe`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Coil ImageLoader configured without throwing
        val imageLoader = Coil.imageLoader(context)
        assertNotNull(imageLoader)

        // 2. Software bitmap normalization handles null, recycled, software, and HDR bitmaps safely
        assertNull(VideoNativeThumbnailFetcher.ensureSoftwareBitmap(null))
        val softwareBmp = Bitmap.createBitmap(32, 32, Bitmap.Config.RGB_565)
        assertEquals(softwareBmp, VideoNativeThumbnailFetcher.ensureSoftwareBitmap(softwareBmp))
        softwareBmp.recycle()
        assertNull(VideoNativeThumbnailFetcher.ensureSoftwareBitmap(softwareBmp))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val hdrBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.RGBA_F16)
            val normalizedHdr = VideoNativeThumbnailFetcher.ensureSoftwareBitmap(hdrBmp)
            assertNotNull(normalizedHdr)
            assertTrue(
                normalizedHdr!!.config == Bitmap.Config.RGB_565 ||
                    normalizedHdr.config == Bitmap.Config.ARGB_8888
            )
            normalizedHdr.recycle()
        }

        // 2b. LocaleHelper.applyLanguage safely wraps context without throwing or restarting
        val localized = com.example.utils.LocaleHelper.applyLanguage(context, "bn")
        assertNotNull(localized.resources)

        // 3. Permission level matrix (Android 14+, Android 13, Legacy)
        assertEquals(
            MediaAccessLevel.FULL,
            PermissionCoordinator.computeMediaAccessLevel(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, true, false, false)
        )
        assertEquals(
            MediaAccessLevel.LIMITED,
            PermissionCoordinator.computeMediaAccessLevel(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, false, true, false)
        )
        assertEquals(
            MediaAccessLevel.DENIED,
            PermissionCoordinator.computeMediaAccessLevel(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, false, false, false)
        )
        assertTrue(PermissionCoordinator.getMediaRequestPermissions(Build.VERSION_CODES.UPSIDE_DOWN_CAKE).size == 2)

        // 4. MediaStoreScanner handles empty/unresolvable content providers safely
        val scanned = MediaStoreScanner(context).scanDeviceVideos()
        assertNotNull(scanned)

        // 5. Widget update does not crash even without widget instances or active video
        ToWatchMiniPlayerWidgetProvider.notifyStateChanged(context)
    }
}
