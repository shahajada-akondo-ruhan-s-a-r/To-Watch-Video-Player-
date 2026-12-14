package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import com.example.data.mediastore.MediaStoreScanner
import com.example.data.repository.DuplicateMatchType
import com.example.ui.components.VideoNativeThumbnailFetcher
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class HomeAndDuplicatesRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val createdTempFiles = mutableListOf<File>()
    private val insertedIds = mutableListOf<String>()
    private val createdViewModels = mutableListOf<ToWatchViewModel>()

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        createdViewModels.forEach { runCatching { it.clearForTesting() } }
        createdViewModels.clear()
        runBlocking {
            val db = ToWatchDatabase.getInstance(app)
            insertedIds.forEach { db.videoDao().deleteVideoById(it) }
        }
        insertedIds.clear()
        createdTempFiles.forEach { runCatching { it.delete() } }
        createdTempFiles.clear()
    }

    private suspend fun flushCoroutines() {
        repeat(8) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(35L)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `HomeScreen hides Smart Categories while VideosScreen keeps category filter chips`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            // Verify Smart Categories header and description do NOT exist on HomeScreen
            assertTrue(composeRule.onAllNodesWithText("Smart Categories").fetchSemanticsNodes().isEmpty())
            assertTrue(
                composeRule.onAllNodesWithText("AI auto-categorized collections").fetchSemanticsNodes().isEmpty()
            )

            // Navigate to Videos tab and confirm category filter chips remain available there
            composeRule.onNodeWithTag("nav_item_videos").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("videos_category_chips_row")
                .performScrollToNode(hasText("Movies"))
            composeRule.waitForIdle()
            composeRule.onNode(
                hasText("Movies") and hasAnyAncestor(hasTestTag("videos_category_chips_row"))
            ).assertIsDisplayed()
            composeRule.onNodeWithTag("videos_category_chips_row")
                .performScrollToNode(hasText("TV Series"))
            composeRule.waitForIdle()
            composeRule.onNode(
                hasText("TV Series") and hasAnyAncestor(hasTestTag("videos_category_chips_row"))
            ).assertIsDisplayed()
            composeRule.onNodeWithTag("videos_category_chips_row")
                .performScrollToNode(hasText("Downloads"))
            composeRule.waitForIdle()
            composeRule.onNode(
                hasText("Downloads") and hasAnyAncestor(hasTestTag("videos_category_chips_row"))
            ).assertIsDisplayed()
        }
        val expectedPackage = if (BuildConfig.DEBUG) "com.towatch.videoplayer.debug" else "com.towatch.videoplayer"
        assertEquals(expectedPackage, app.packageName)
    }

    @Test
    fun `real partial file hash detects renamed exact duplicates and bulk cleanup keeps best copy`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val viewModel = ToWatchViewModel(app).also { createdViewModels.add(it) }
        flushCoroutines()

        val tempDir = File(app.filesDir, "dup_test").apply { mkdirs() }
        val payloadA = ByteArray(256 * 1024) { index -> ((index * 31 + 7) and 0xFF).toByte() }
        val payloadDifferent = ByteArray(256 * 1024) { index -> ((index * 17 + 99) and 0xFF).toByte() }

        val fileOrig = File(tempDir, "trip_memory.mp4").apply {
            writeBytes(payloadA)
            createdTempFiles.add(this)
        }
        val fileRenamedDup = File(tempDir, "shared_export_xyz.mp4").apply {
            writeBytes(payloadA)
            createdTempFiles.add(this)
        }
        val fileDifferentSameSize = File(tempDir, "unrelated_clip.mp4").apply {
            writeBytes(payloadDifferent)
            createdTempFiles.add(this)
        }

        val vOrig = VideoEntity(
            id = "custom_dup_orig",
            uri = Uri.fromFile(fileOrig).toString(),
            title = "Trip Memory",
            filename = fileOrig.name,
            folderPath = tempDir.absolutePath,
            folderName = "Movies",
            fileSize = fileOrig.length(),
            duration = 28_000L,
            width = 1920,
            height = 1080,
            resolution = "1920x1080",
            format = "MP4",
            mimeType = "video/mp4",
            dateAdded = 1700000100L,
            isFavorite = true,
            category = "Movies"
        )
        val vDup = VideoEntity(
            id = "custom_dup_copy",
            uri = Uri.fromFile(fileRenamedDup).toString(),
            title = "Shared Export XYZ",
            filename = fileRenamedDup.name,
            folderPath = tempDir.absolutePath,
            folderName = "Download",
            fileSize = fileRenamedDup.length(),
            duration = 28_000L,
            width = 1920,
            height = 1080,
            resolution = "1920x1080",
            format = "MP4",
            mimeType = "video/mp4",
            dateAdded = 1700000900L,
            category = "Downloads"
        )
        val vOther = VideoEntity(
            id = "custom_dup_other",
            uri = Uri.fromFile(fileDifferentSameSize).toString(),
            title = "Unrelated Clip",
            filename = fileDifferentSameSize.name,
            folderPath = tempDir.absolutePath,
            folderName = "Downloads",
            fileSize = fileDifferentSameSize.length(),
            duration = 28_000L,
            width = 1920,
            height = 1080,
            resolution = "1920x1080",
            format = "MP4",
            mimeType = "video/mp4",
            dateAdded = 1700001200L,
            category = "Downloads"
        )

        insertedIds.addAll(listOf(vOrig.id, vDup.id, vOther.id))
        db.videoDao().insertVideos(listOf(vOrig, vDup, vOther))

        val detected = kotlinx.coroutines.CompletableDeferred<List<com.example.data.repository.DuplicateGroup>>()
        val collectorJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
            .launch {
                viewModel.duplicateGroups.collect { list ->
                    if (list.any { it.videos.any { v -> v.id == vOrig.id } }) {
                        detected.complete(list)
                    }
                }
            }
        val deadline = System.currentTimeMillis() + 10_000L
        while (!detected.isCompleted && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(30L)
        }
        collectorJob.cancel()
        assertTrue("Expected duplicateGroups to emit exact hash group within timeout", detected.isCompleted)
        val groups = detected.await()

        assertEquals(1, groups.size)
        val group = groups.first()
        assertEquals(DuplicateMatchType.EXACT_HASH, group.matchType)
        assertEquals(vOrig.id, group.recommendedKeepId)
        assertEquals(setOf(vOrig.id, vDup.id), group.videos.map { it.id }.toSet())
        assertEquals(fileOrig.length(), group.reclaimableBytes)

        // Auto-select redundant copy only, then delete selected
        viewModel.selectRedundantDuplicates()
        assertEquals(setOf(vDup.id), viewModel.selectedDuplicateIds.value)

        viewModel.deleteSelectedDuplicates()
        flushCoroutines()

        val remaining = db.videoDao().getAllVideosSnapshot().map { it.id }.toSet()
        assertTrue(remaining.contains(vOrig.id))
        assertTrue(remaining.contains(vOther.id))
        assertFalse(remaining.contains(vDup.id))
    }

    @Test
    fun `isLikelyBlankOrBlackFrame rejects pitch-black frames and preserves vivid frames`() {
        val blackBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.RGB_565)
        blackBmp.eraseColor(Color.BLACK)
        assertTrue(VideoNativeThumbnailFetcher.isLikelyBlankOrBlackFrame(blackBmp))

        val darkHighlightBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.RGB_565)
        darkHighlightBmp.eraseColor(Color.BLACK)
        for (y in 20..44) {
            for (x in 20..44) {
                darkHighlightBmp.setPixel(x, y, Color.rgb(220, 180, 90))
            }
        }
        assertFalse(VideoNativeThumbnailFetcher.isLikelyBlankOrBlackFrame(darkHighlightBmp))

        val brightBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.RGB_565)
        brightBmp.eraseColor(Color.rgb(120, 160, 200))
        assertFalse(VideoNativeThumbnailFetcher.isLikelyBlankOrBlackFrame(brightBmp))
    }

    @Test
    fun `categorizeVideo classifies Seal downloads accurately and avoids mv substring false positives`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scanner = MediaStoreScanner(context)

        assertEquals("Downloads", scanner.categorizeVideo("original sound.mp4", "Seal", 28_000L, 1280, 720))
        assertEquals("Other", scanner.categorizeVideo("MVI_0042.mp4", "Misc", 15_000L, 1280, 720))
        assertEquals("Music Videos", scanner.categorizeVideo("Artist Song (Official MV).mp4", "Media", 210_000L, 1920, 1080))
    }
}
