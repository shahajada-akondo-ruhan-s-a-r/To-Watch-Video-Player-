package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import com.example.player.ToWatchPlayerManager
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class ContinueWatchingRemovalRobolectricTest {

    private fun sampleVideo(id: String, playbackPosition: Long): VideoEntity = VideoEntity(
        id = id,
        uri = "content://media/external/video/media/$id",
        title = "Continue Watching Test $id",
        filename = "$id.mp4",
        folderPath = "/storage/emulated/0/Movies",
        folderName = "Movies",
        fileSize = 25_000_000L,
        duration = 120_000L,
        width = 1920,
        height = 1080,
        resolution = "1080p",
        format = "MP4",
        mimeType = "video/mp4",
        dateAdded = 1700000500L,
        playbackPosition = playbackPosition,
        lastPlayed = 1700000500L,
        category = "Movies"
    )

    private val createdViewModels = mutableListOf<ToWatchViewModel>()

    private fun createViewModel(app: Application): ToWatchViewModel {
        return ToWatchViewModel(app).also { createdViewModels.add(it) }
    }

    @After
    fun cleanupDatabaseAndPlayer() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        createdViewModels.forEach { runCatching { it.clearForTesting() } }
        createdViewModels.clear()
        val playerManager = ToWatchPlayerManager.getInstance(app)
        playerManager.suppressAllAndClearIfInactive(listOf("cw_vid_1", "cw_vid_2"))
        playerManager.resetTimersForTesting()
        runBlocking {
            val db = ToWatchDatabase.getInstance(app)
            db.videoDao().deleteVideoById("cw_vid_1")
            db.videoDao().deleteVideoById("cw_vid_2")
        }
    }

    private suspend fun flushCoroutinesAndIo() {
        repeat(8) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(35L)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `removeFromContinueWatching stays removed after app backgrounding and exit`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val viewModel = createViewModel(app)
        flushCoroutinesAndIo()

        val video = sampleVideo("cw_vid_1", playbackPosition = 45_000L)
        db.videoDao().insertVideos(listOf(video))
        val playerManager = viewModel.playerManager

        // Simulate user opening PlayerScreen, then navigating back to HomeScreen
        viewModel.playQueue(listOf(video), startIndex = 0, startPositionMs = 45_000L)
        viewModel.savePlaybackPosition(video.id, 45_000L, 120_000L, isEnded = false)
        viewModel.handlePlayerScreenExited()
        flushCoroutinesAndIo()

        // User taps Remove (X) on Continue Watching card
        viewModel.removeFromContinueWatching(video.id)

        // Immediately background / close app while MainActivity.onStop() triggers handleAppBackgrounded()
        // and even if a late stale pause/position save attempts to run
        viewModel.handleAppBackgrounded(isInPipMode = false, isPlayerScreenActive = false)
        viewModel.savePlaybackPosition(video.id, 45_000L, 120_000L, isEnded = false)
        playerManager.pausePlayback(resetAudioOnly = false, saveProgress = true)
        flushCoroutinesAndIo()

        assertNull(playerManager.uiState.value.currentVideo)
        assertEquals(0L, db.videoDao().getVideoById(video.id)?.playbackPosition)
        assertTrue(db.videoDao().getContinueWatchingVideos().first().none { it.id == video.id })
    }

    @Test
    fun `clearAllContinueWatching stays cleared after app backgrounding`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val viewModel = createViewModel(app)
        flushCoroutinesAndIo()

        val vid1 = sampleVideo("cw_vid_1", playbackPosition = 45_000L)
        val vid2 = sampleVideo("cw_vid_2", playbackPosition = 25_000L)
        db.videoDao().insertVideos(listOf(vid1, vid2))

        viewModel.playQueue(listOf(vid1, vid2), startIndex = 0, startPositionMs = 45_000L)
        viewModel.handlePlayerScreenExited()
        flushCoroutinesAndIo()

        viewModel.clearAllContinueWatching()
        viewModel.handleAppBackgrounded(isInPipMode = false, isPlayerScreenActive = false)
        viewModel.handlePlayerScreenExited()
        flushCoroutinesAndIo()

        assertEquals(0L, db.videoDao().getVideoById(vid1.id)?.playbackPosition)
        assertEquals(0L, db.videoDao().getVideoById(vid2.id)?.playbackPosition)
        val remainingIds = db.videoDao().getContinueWatchingVideos().first().map { it.id }
        assertTrue(!remainingIds.contains(vid1.id) && !remainingIds.contains(vid2.id))
    }

    @Test
    fun `replaying removed video clears suppression and persists new progress`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val viewModel = createViewModel(app)
        flushCoroutinesAndIo()

        val video = sampleVideo("cw_vid_1", playbackPosition = 45_000L)
        db.videoDao().insertVideos(listOf(video))

        viewModel.playQueue(listOf(video), startIndex = 0, startPositionMs = 45_000L)
        viewModel.handlePlayerScreenExited()
        flushCoroutinesAndIo()

        viewModel.removeFromContinueWatching(video.id)
        flushCoroutinesAndIo()
        assertEquals(0L, db.videoDao().getVideoById(video.id)?.playbackPosition)

        // User explicitly plays the video again from library/home
        viewModel.playQueue(listOf(video.copy(playbackPosition = 0L)), startIndex = 0, startPositionMs = 0L)
        viewModel.savePlaybackPosition(video.id, 18_000L, 120_000L, isEnded = false)
        flushCoroutinesAndIo()

        assertEquals(18_000L, db.videoDao().getVideoById(video.id)?.playbackPosition)
        assertTrue(db.videoDao().getContinueWatchingVideos().first().any { it.id == video.id })
    }
}
