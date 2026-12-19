package com.example

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.PlaybackHistoryEntity
import com.example.data.database.entities.VideoEntity
import com.example.data.mediastore.MediaStoreScanner
import com.example.data.repository.HistoryDayBucket
import com.example.data.repository.MediaRepository
import com.example.data.repository.WatchHistoryItem
import com.example.player.ToWatchPlayerManager
import com.example.security.SecureVaultManager
import com.example.security.VaultOriginalMetadata
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
import java.io.File
import java.util.Calendar
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class VaultSmartCategoriesHistoryRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val insertedVideoIds = mutableListOf<String>()
    private val tempFilesAndDirs = mutableListOf<File>()

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val playerManager = ToWatchPlayerManager.getInstance(app)
        playerManager.onPrepareVaultVideo = null
        playerManager.stopAndClearHiddenPlayback()
        playerManager.suppressAllAndClearIfInactive(insertedVideoIds)

        runBlocking<Unit> {
            val db = ToWatchDatabase.getInstance(app)
            insertedVideoIds.forEach { id ->
                db.videoDao().deleteVideoById(id)
                db.historyDao().deleteHistoryForVideo(id)
            }
            db.historyDao().clearAllHistory()
        }
        SecureVaultManager.getInstance(app).apply {
            clearPlaybackCache()
            setSessionUnlocked(false)
            testMasterKeyOverride = null
        }
        insertedVideoIds.clear()
        tempFilesAndDirs.forEach { runCatching { it.deleteRecursively() } }
        tempFilesAndDirs.clear()
    }

    private suspend fun flushCoroutines() {
        repeat(8) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(35L)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun testVideo(
        id: String,
        title: String,
        filename: String = "$title.mp4",
        folderPath: String = "/storage/emulated/0/Movies",
        folderName: String = "Movies",
        category: String = "Movies",
        duration: Long = 120_000L,
        width: Int = 1920,
        height: Int = 1080,
        resolution: String = "1080p",
        dateAdded: Long = 1_700_000_000_000L,
        playbackPosition: Long = 0L,
        isFavorite: Boolean = false,
        isWatchLater: Boolean = false,
        isHidden: Boolean = false
    ): VideoEntity {
        return VideoEntity(
            id = id,
            uri = "file:///storage/emulated/0/Movies/$filename",
            title = title,
            filename = filename,
            folderPath = folderPath,
            folderName = folderName,
            fileSize = 25_000_000L,
            duration = duration,
            width = width,
            height = height,
            resolution = resolution,
            format = "MP4",
            mimeType = "video/mp4",
            dateAdded = dateAdded,
            playbackPosition = playbackPosition,
            isFavorite = isFavorite,
            isWatchLater = isWatchLater,
            isHidden = isHidden,
            category = category
        )
    }

    @Test
    fun `direct cipher block encrypt, playback decrypt, stale cache cleanup, tamper rejection, and fast unhide round-trip`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val vault = SecureVaultManager.getInstance(app)
        vault.testMasterKeyOverride = KeyGenerator.getInstance("AES").apply {
            init(256)
        }.generateKey()

        val safeId = "block_cipher_rt_1"
        val payload = ByteArray(1_600_000) { idx -> ((idx * 19 + 5) and 0xFF).toByte() }
        val plainSource = File(app.cacheDir, "vault_plain_src_$safeId.mp4").apply {
            writeBytes(payload)
            tempFilesAndDirs.add(this)
        }
        val encFile = File(app.filesDir, "secure_vault/vault_${safeId}.enc").apply {
            parentFile?.mkdirs()
            tempFilesAndDirs.add(this)
        }

        val encProgress = mutableListOf<Float>()
        assertTrue(
            vault.encryptFile(
                sourceUri = Uri.fromFile(plainSource),
                destFile = encFile,
                totalBytes = payload.size.toLong(),
                onProgress = { encProgress.add(it) }
            )
        )
        assertTrue(encFile.exists() && encFile.length() > payload.size)
        assertTrue(encProgress.isNotEmpty())

        val vaultEntity = VideoEntity(
            id = "vault_$safeId",
            uri = Uri.fromFile(encFile).toString(),
            title = "Direct Block Clip",
            filename = "Direct_Block_Clip.mp4",
            folderPath = encFile.parent ?: app.filesDir.absolutePath,
            folderName = "Private Vault",
            fileSize = payload.size.toLong(),
            duration = 60_000L,
            width = 1920,
            height = 1080,
            resolution = "1080p",
            format = "MP4",
            mimeType = "video/mp4",
            dateAdded = 1_700_001_000_000L,
            isHidden = true,
            category = "Private"
        )
        insertedVideoIds.add(vaultEntity.id)
        db.videoDao().insertVideo(vaultEntity)

        // Create a stale playback cache file for the same safeFileId and ensure prepareVideoForPlayback cleans it
        val playbackCacheDir = vault.playbackCacheDirectory.apply { mkdirs() }
        val stalePlaybackFile = File(playbackCacheDir, "play_vault_${safeId}_stale.mp4").apply {
            writeBytes(byteArrayOf(1, 2, 3))
        }
        val preparedFile = vault.prepareVideoForPlayback(vaultEntity)
        assertNotNull(preparedFile)
        tempFilesAndDirs.add(preparedFile!!)
        assertFalse(stalePlaybackFile.exists())
        assertArrayEquals(payload, preparedFile.readBytes())

        // Tampered ciphertext must fail GCM authentication and return null without leaving partial cache files
        val corruptedCopy = File(app.filesDir, "secure_vault/vault_tampered_1.enc").apply {
            writeBytes(encFile.readBytes().also { bytes ->
                bytes[bytes.lastIndex - 4] = (bytes[bytes.lastIndex - 4].toInt() xor 0x55).toByte()
            })
            tempFilesAndDirs.add(this)
        }
        val tamperedEntity = vaultEntity.copy(
            id = "vault_tampered_1",
            uri = Uri.fromFile(corruptedCopy).toString()
        )
        assertNull(vault.prepareVideoForPlayback(tamperedEntity))

        // Restore with preserved metadata & watch progress via direct block decrypt
        vault.saveOriginalMetadata(
            safeId = safeId,
            metadata = VaultOriginalMetadata(
                originalId = "orig_block_1",
                originalUri = "content://media/external/video/media/777",
                originalFolderPath = "Movies/Action",
                originalFolderName = "Action",
                originalCategory = "Movies",
                originalTitle = "Direct Block Clip",
                originalFilename = "Direct_Block_Clip.mp4",
                originalDateAdded = 1_700_001_000_000L,
                originalPlaybackPosition = 21_500L,
                originalLastPlayed = 1_700_002_000_000L
            )
        )
        val decProgress = mutableListOf<Float>()
        val outcome = vault.restoreVideoToGalleryDetailed(vaultEntity, onProgress = { decProgress.add(it) })
        assertTrue(outcome.success)
        assertTrue(decProgress.isNotEmpty())
        assertEquals("Action", outcome.destinationLabel)
        assertEquals(21_500L, outcome.restoredVideo?.playbackPosition)
        assertFalse(encFile.exists())
    }

    @Test
    fun `categorizeVideo accurately classifies Screen Recordings, Camera, Anime, TV Series, Music Videos, Shorts, Downloads, Movies, and Other`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scanner = MediaStoreScanner(context)

        // Vertical screen recording stays Screen Recordings rather than Shorts
        assertEquals(
            "Screen Recordings",
            scanner.categorizeVideo(
                filename = "Screen_Recording_20260401.mp4",
                folderName = "ScreenRecorder",
                duration = 25_000L,
                width = 1080,
                height = 2400,
                folderPath = "/storage/emulated/0/Movies/ScreenRecorder"
            )
        )

        // Short vertical DCIM camera clip stays Camera Videos rather than Shorts
        assertEquals(
            "Camera Videos",
            scanner.categorizeVideo(
                filename = "PXL_20260401_101500.mp4",
                folderName = "Camera",
                duration = 18_000L,
                width = 1080,
                height = 1920,
                folderPath = "/storage/emulated/0/DCIM/Camera"
            )
        )

        // Anime release group & folder detection
        assertEquals(
            "Anime",
            scanner.categorizeVideo(
                filename = "[SubsPlease] Solo Leveling - 12 (1080p).mkv",
                folderName = "Downloads",
                duration = 1_440_000L,
                width = 1920,
                height = 1080
            )
        )

        // TV Series patterns (SxxExx, 2x05, Ep 08)
        assertEquals(
            "TV Series",
            scanner.categorizeVideo("Severance.S02E05.1080p.mkv", "Series", 2_900_000L, 1920, 1080)
        )
        assertEquals(
            "TV Series",
            scanner.categorizeVideo("Dark 2x05.mp4", "Watch", 3_100_000L, 1920, 1080)
        )

        // Music Videos without mv substring false positive
        assertEquals(
            "Music Videos",
            scanner.categorizeVideo("Daft Punk (Official Music Video).mp4", "Videos", 240_000L, 1920, 1080)
        )
        assertEquals(
            "Other",
            scanner.categorizeVideo("MVI_0042.mp4", "Misc", 15_000L, 1280, 720)
        )

        // Vertical social Short <= 65s outside DCIM/ScreenRecorder
        assertEquals(
            "Shorts",
            scanner.categorizeVideo("funny_dance_reel.mp4", "Instagram", 22_000L, 1080, 1920)
        )

        // Downloads (Seal / Telegram / Download)
        assertEquals(
            "Downloads",
            scanner.categorizeVideo("tutorial_clip.mp4", "Telegram Video", 320_000L, 1280, 720)
        )

        // Movies (>= 40m feature runtime or Movies folder/feature tags) vs plain 1080p clip
        assertEquals(
            "Movies",
            scanner.categorizeVideo("Inception.2010.1080p.BluRay.mkv", "Films", 8_880_000L, 1920, 1080)
        )
        assertEquals(
            "Other",
            scanner.categorizeVideo("random_clip_01.mp4", "Misc", 45_000L, 1920, 1080)
        )
    }

    @Test
    fun `computeSmartRecommendations detects Next Episode, scores affinity with reason tags, enforces diversity, and excludes vault`() {
        val now = 1_760_000_000_000L
        val ep1 = testVideo(
            id = "ep1",
            title = "Arcane S01E01",
            filename = "Arcane.S01E01.mkv",
            folderName = "Series",
            category = "TV Series",
            duration = 2_400_000L,
            dateAdded = now - 20L * 86_400_000L
        )
        val ep2 = testVideo(
            id = "ep2",
            title = "Arcane S01E02",
            filename = "Arcane.S01E02.mkv",
            folderName = "Series",
            category = "TV Series",
            duration = 2_400_000L,
            dateAdded = now - 20L * 86_400_000L
        )
        val sciFi1 = testVideo(
            id = "sf1",
            title = "Dune Part Two",
            filename = "Dune.Part.Two.2160p.mkv",
            folderName = "SciFi",
            category = "Movies",
            width = 3840,
            height = 2160,
            resolution = "4K",
            isFavorite = true,
            dateAdded = now - 10L * 86_400_000L
        )
        val sciFi2 = testVideo(
            id = "sf2",
            title = "Blade Runner 2049",
            filename = "Blade.Runner.2049.mp4",
            folderName = "SciFi",
            category = "Movies",
            isWatchLater = true,
            dateAdded = now - 1L * 86_400_000L
        )
        val resumeItem = testVideo(
            id = "res1",
            title = "Tech Keynote",
            filename = "Tech_Keynote.mp4",
            folderName = "Conferences",
            category = "Other",
            duration = 1_800_000L,
            playbackPosition = 600_000L,
            dateAdded = now - 5L * 86_400_000L
        )
        val vaultHidden = testVideo(
            id = "vault_secret_1",
            title = "Hidden Clip",
            filename = "Hidden_Clip.mp4",
            folderName = "Private Vault",
            category = "Private",
            isHidden = true,
            playbackPosition = 30_000L
        )

        val history = listOf(
            PlaybackHistoryEntity(
                videoId = "ep1",
                position = 0L, // Completed episode -> triggers S01E02 Next Episode boost
                duration = 2_400_000L,
                lastPlayedAt = now - 3_600_000L
            )
        )

        val recs = MediaRepository.computeSmartRecommendations(
            videos = listOf(ep1, ep2, sciFi1, sciFi2, resumeItem, vaultHidden),
            history = history,
            nowMs = now,
            limit = 8
        )

        assertTrue(recs.isNotEmpty())
        assertFalse(recs.any { it.video.id == vaultHidden.id })
        assertEquals(ep2.id, recs.first().video.id)
        assertEquals("Next Episode", recs.first().reasonTag)
        assertTrue(recs.all { it.reasonTag.isNotBlank() })
        assertTrue(recs.any { it.video.id == resumeItem.id && it.reasonTag == "Continue Progress" })
        assertTrue(recs.any { it.video.id == sciFi2.id && it.reasonTag == "Watch Later Pick" })
    }

    @Test
    fun `watch history deduplicates repeated updates, groups Today Yesterday Earlier, deletes items, and excludes vault`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val repo = MediaRepository(app)

        val v1 = testVideo(id = "hist_v1", title = "Morning Vlog")
        val v2 = testVideo(id = "hist_v2", title = "Evening Documentary")
        val vVault = testVideo(id = "vault_hist_secret", title = "Secret Clip", isHidden = true, category = "Private")
        insertedVideoIds.addAll(listOf(v1.id, v2.id, vVault.id))
        db.videoDao().insertVideos(listOf(v1, v2, vVault))

        // Repeated progress saves for same video must keep a single deduplicated row
        repo.updatePlaybackPosition(v1.id, 12_000L)
        repo.updatePlaybackPosition(v1.id, 34_000L)
        repo.updatePlaybackPosition(v2.id, 48_000L)
        repo.updatePlaybackPosition(vVault.id, 15_000L) // Never recorded in history
        flushCoroutines()

        val allHistoryRows = db.historyDao().getRecentHistory().first()
        assertEquals(1, allHistoryRows.count { it.videoId == v1.id })
        assertEquals(34_000L, allHistoryRows.first { it.videoId == v1.id }.position)
        assertFalse(allHistoryRows.any { it.videoId == vVault.id })

        // Verify Today / Yesterday / Earlier grouping
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayTs = cal.timeInMillis
        val yesterdayTs = todayTs - 86_400_000L
        val earlierTs = todayTs - 4L * 86_400_000L
        val grouped = MediaRepository.groupHistoryByDay(
            items = listOf(
                WatchHistoryItem(1L, v1, 10_000L, v1.duration, earlierTs),
                WatchHistoryItem(2L, v2, 20_000L, v2.duration, todayTs),
                WatchHistoryItem(3L, v1, 30_000L, v1.duration, yesterdayTs)
            ),
            nowMs = todayTs
        )
        assertEquals(
            listOf(HistoryDayBucket.TODAY, HistoryDayBucket.YESTERDAY, HistoryDayBucket.EARLIER),
            grouped.map { it.bucket }
        )

        // Single-item remove and Clear All
        repo.removeHistoryItem(v1.id)
        flushCoroutines()
        val afterRemove = db.historyDao().getRecentHistory().first()
        assertFalse(afterRemove.any { it.videoId == v1.id })
        assertTrue(afterRemove.any { it.videoId == v2.id })

        repo.clearHistory()
        flushCoroutines()
        assertTrue(db.historyDao().getRecentHistory().first().isEmpty())
    }

    @Test
    fun `LibraryScreen displays Favorites, Watch Later, and grouped History tab with single-item delete and Clear All`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val vHist = testVideo(id = "ui_hist_1", title = "History Demo Clip", duration = 90_000L)
        insertedVideoIds.add(vHist.id)

        runBlocking {
            db.videoDao().insertVideo(vHist)
            MediaRepository(app).updatePlaybackPosition(vHist.id, 25_000L)
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_item_library").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("library_lazy_grid")
                .performScrollToNode(hasTestTag("library_tab_favorites"))
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("library_tab_favorites").assertIsDisplayed()
            composeRule.onNodeWithTag("library_tab_watch_later").assertIsDisplayed()
            composeRule.onNodeWithTag("library_tab_history").assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("library_lazy_grid")
                .performScrollToNode(hasTestTag("history_row_${vHist.id}"))
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("history_group_today").assertIsDisplayed()
            composeRule.onNodeWithTag("history_row_${vHist.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("clear_history_btn").assertIsDisplayed()

            composeRule.onNodeWithTag("delete_history_${vHist.id}").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("history_row_${vHist.id}").fetchSemanticsNodes().isEmpty()
            }
        }
    }

    @Test
    fun `ToWatchPlayerManager exposes isPreparingVaultVideo during vault queue switch and deletes stale temp file`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val playerManager = ToWatchPlayerManager.getInstance(app)
        val vaultCacheDir = File(app.cacheDir, "vault_playback").apply {
            mkdirs()
            tempFilesAndDirs.add(this)
        }
        val temp1 = File(vaultCacheDir, "play_vault_q1_1.mp4").apply {
            writeBytes(byteArrayOf(0, 0, 0, 24, 102, 116, 121, 112))
        }
        val temp2 = File(vaultCacheDir, "play_vault_q2_2.mp4").apply {
            writeBytes(byteArrayOf(0, 0, 0, 24, 102, 116, 121, 112))
        }

        val q1 = testVideo(
            id = "vault_q1",
            title = "Vault Q1",
            isHidden = true,
            category = "Private"
        ).copy(uri = Uri.fromFile(temp1).toString())
        val q2Enc = testVideo(
            id = "vault_q2",
            title = "Vault Q2",
            isHidden = true,
            category = "Private"
        ).copy(uri = "file://${app.filesDir}/secure_vault/vault_q2.enc")

        val gate = CompletableDeferred<Unit>()
        playerManager.onPrepareVaultVideo = { item ->
            gate.await()
            item.copy(uri = Uri.fromFile(temp2).toString())
        }

        playerManager.setQueue(listOf(q1, q2Enc), startIndex = 0)
        playerManager.playVideo(q1, 0L)
        flushCoroutines()

        assertTrue(playerManager.playNextInQueue())
        shadowOf(Looper.getMainLooper()).idle()

        // While decrypting next vault item: old temp file deleted and loading flag exposed
        assertTrue(playerManager.uiState.value.isPreparingVaultVideo)
        assertFalse(temp1.exists())

        gate.complete(Unit)
        flushCoroutines()

        assertFalse(playerManager.uiState.value.isPreparingVaultVideo)
        assertEquals(Uri.fromFile(temp2).toString(), playerManager.uiState.value.currentVideo?.uri)

        playerManager.stopAndClearHiddenPlayback()
        assertFalse(temp2.exists())
    }

    @Test
    fun `vault uses 4MB cipher buffers and reports restore byte progress`() = runBlocking {
        val buffers = SecureVaultManager.CipherIoBuffers()
        assertEquals(4 * 1024 * 1024, buffers.blockSize)
        assertEquals(4 * 1024 * 1024, buffers.inBuf.size)
        assertTrue(buffers.outBuf.size >= 4 * 1024 * 1024 + 64)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val vault = SecureVaultManager.getInstance(app)
        vault.testMasterKeyOverride = KeyGenerator.getInstance("AES").apply {
            init(256)
        }.generateKey()

        val safeId = "vault_4mb_progress_test"
        val payload = ByteArray(512_000) { idx -> (idx and 0xFF).toByte() }
        val plainSource = File(app.cacheDir, "src_${safeId}.mp4").apply {
            writeBytes(payload)
            tempFilesAndDirs.add(this)
        }
        val encFile = File(app.filesDir, "secure_vault/vault_${safeId}.enc").apply {
            parentFile?.mkdirs()
            tempFilesAndDirs.add(this)
        }
        val byteCallbacks = mutableListOf<Pair<Long, Long>>()
        assertTrue(
            vault.encryptFile(
                sourceUri = Uri.fromFile(plainSource),
                destFile = encFile,
                totalBytes = payload.size.toLong(),
                onProgress = {},
                onBytesProgress = { done, total -> byteCallbacks.add(done to total) }
            )
        )
        assertTrue(byteCallbacks.isNotEmpty())
        assertEquals(payload.size.toLong(), byteCallbacks.last().second)
    }

    @Test
    fun `room MIGRATION_1_2 preserves existing v1 videos with isTrashed 0 and trashedAt 0`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbFile = File(app.cacheDir, "migration_v1_to_v2_test.db").apply {
            if (exists()) delete()
            tempFilesAndDirs.add(this)
        }

        val sqlite = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `videos` (
                `id` TEXT NOT NULL,
                `uri` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `filename` TEXT NOT NULL,
                `folderPath` TEXT NOT NULL,
                `folderName` TEXT NOT NULL,
                `fileSize` INTEGER NOT NULL,
                `duration` INTEGER NOT NULL,
                `width` INTEGER NOT NULL,
                `height` INTEGER NOT NULL,
                `resolution` TEXT NOT NULL,
                `format` TEXT NOT NULL,
                `mimeType` TEXT NOT NULL,
                `dateAdded` INTEGER NOT NULL,
                `lastPlayed` INTEGER NOT NULL,
                `playbackPosition` INTEGER NOT NULL,
                `isFavorite` INTEGER NOT NULL,
                `isWatchLater` INTEGER NOT NULL,
                `isHidden` INTEGER NOT NULL,
                `category` TEXT NOT NULL,
                `customThumbnailUri` TEXT,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `playback_history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `videoId` TEXT NOT NULL,
                `position` INTEGER NOT NULL,
                `duration` INTEGER NOT NULL,
                `lastPlayedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `playlists` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `playlist_items` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `playlistId` INTEGER NOT NULL,
                `videoId` TEXT NOT NULL,
                `orderIndex` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `subtitle_preferences` (
                `videoId` TEXT NOT NULL,
                `language` TEXT NOT NULL,
                `fontSizeSp` REAL NOT NULL,
                `fontColorHex` TEXT NOT NULL,
                `backgroundColorHex` TEXT NOT NULL,
                `syncDelayMs` INTEGER NOT NULL,
                PRIMARY KEY(`videoId`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            INSERT INTO `videos` VALUES (
                'v1_legacy_id', 'file:///Movies/Legacy.mp4', 'Legacy Movie', 'Legacy.mp4',
                '/storage/emulated/0/Movies', 'Movies', 1048576, 120000, 1920, 1080,
                '1080p', 'MP4', 'video/mp4', 1700000000000, 1700000001000, 42000,
                1, 1, 0, 'Movies', NULL
            )
            """.trimIndent()
        )
        sqlite.version = 1
        sqlite.close()

        val migratedDb = androidx.room.Room.databaseBuilder(
            app,
            ToWatchDatabase::class.java,
            dbFile.absolutePath
        ).addMigrations(
            ToWatchDatabase.MIGRATION_1_2,
            ToWatchDatabase.MIGRATION_2_3,
            ToWatchDatabase.MIGRATION_3_4
        )
            .allowMainThreadQueries()
            .build()

        try {
            val loaded = runBlocking { migratedDb.videoDao().getVideoById("v1_legacy_id") }
            assertNotNull(loaded)
            assertEquals("Legacy Movie", loaded!!.title)
            assertTrue(loaded.isFavorite)
            assertTrue(loaded.isWatchLater)
            assertFalse(loaded.isTrashed)
            assertEquals(0L, loaded.trashedAt)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun `trash soft-delete hides from library history recommendations and supports restore and 30-day auto-purge`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val repo = MediaRepository(app)

        val now = 1_760_000_000_000L
        val trashDir = File(app.cacheDir, "trash_lifecycle_test").apply {
            mkdirs()
            tempFilesAndDirs.add(this)
        }
        val activeFile = File(trashDir, "active_clip.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val recentFile = File(trashDir, "recent_trash.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val expiredFile = File(trashDir, "expired_trash.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

        val activeVideo = testVideo(
            id = "trash_active_1",
            title = "Active Trash Candidate",
            isFavorite = true,
            playbackPosition = 35_000L
        ).copy(uri = Uri.fromFile(activeFile).toString(), folderPath = trashDir.absolutePath)
        val recentTrashedVideo = testVideo(
            id = "trash_recent_29d",
            title = "29-Day Trash Clip"
        ).copy(uri = Uri.fromFile(recentFile).toString(), folderPath = trashDir.absolutePath)
        val expiredTrashedVideo = testVideo(
            id = "trash_expired_31d",
            title = "31-Day Expired Clip"
        ).copy(uri = Uri.fromFile(expiredFile).toString(), folderPath = trashDir.absolutePath)

        insertedVideoIds.addAll(listOf(activeVideo.id, recentTrashedVideo.id, expiredTrashedVideo.id))
        db.videoDao().insertVideos(listOf(activeVideo, recentTrashedVideo, expiredTrashedVideo))
        repo.updatePlaybackPosition(activeVideo.id, 35_000L)
        flushCoroutines()

        // Soft-delete activeVideo
        assertEquals(1, repo.moveVideosToTrash(listOf(activeVideo), trashedAt = now))
        flushCoroutines()

        assertFalse(repo.allVisibleVideos.first().any { it.id == activeVideo.id })
        assertFalse(repo.favoriteVideos.first().any { it.id == activeVideo.id })
        assertTrue(repo.trashedVideos.first().any { it.id == activeVideo.id })
        assertFalse(repo.getGroupedWatchHistory().first().flatMap { it.items }.any { it.video.id == activeVideo.id })
        assertFalse(
            MediaRepository.computeSmartRecommendations(
                videos = db.videoDao().getAllVideosSnapshot(),
                history = emptyList(),
                nowMs = now
            ).any { it.video.id == activeVideo.id }
        )

        // Restore brings it back with intact Favorite & History
        assertEquals(1, repo.restoreFromTrash(listOf(activeVideo)))
        flushCoroutines()
        assertTrue(repo.allVisibleVideos.first().any { it.id == activeVideo.id })
        assertTrue(repo.favoriteVideos.first().any { it.id == activeVideo.id })
        assertFalse(repo.trashedVideos.first().any { it.id == activeVideo.id })

        // Verify 30-day retention boundary: 29 days stays, 31 days is purged
        val twentyNineDaysAgo = now - 29L * 86_400_000L
        val thirtyOneDaysAgo = now - 31L * 86_400_000L
        repo.moveVideosToTrash(listOf(recentTrashedVideo), trashedAt = twentyNineDaysAgo)
        repo.moveVideosToTrash(listOf(expiredTrashedVideo), trashedAt = thirtyOneDaysAgo)
        flushCoroutines()

        val purgedCount = repo.purgeExpiredTrash(nowMs = now)
        assertEquals(1, purgedCount)
        flushCoroutines()

        assertNotNull(db.videoDao().getVideoById(recentTrashedVideo.id))
        assertNull(db.videoDao().getVideoById(expiredTrashedVideo.id))
        assertFalse(expiredFile.exists())
        assertTrue(recentFile.exists())
        assertEquals(1, MediaRepository.remainingTrashDays(twentyNineDaysAgo, now))
    }

    @Test
    fun `LibraryScreen displays 4 tabs including Trash with Restore and Empty Trash flow`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val trashDir = File(app.cacheDir, "ui_trash_test").apply {
            mkdirs()
            tempFilesAndDirs.add(this)
        }
        val f1 = File(trashDir, "trash_ui_1.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val f2 = File(trashDir, "trash_ui_2.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val vTrash1 = testVideo(id = "ui_trash_1", title = "Trash Restore Clip")
            .copy(
                uri = Uri.fromFile(f1).toString(),
                folderPath = trashDir.absolutePath,
                isTrashed = true,
                trashedAt = System.currentTimeMillis()
            )
        val vTrash2 = testVideo(id = "ui_trash_2", title = "Trash Purge Clip")
            .copy(
                uri = Uri.fromFile(f2).toString(),
                folderPath = trashDir.absolutePath,
                isTrashed = true,
                trashedAt = System.currentTimeMillis()
            )
        insertedVideoIds.addAll(listOf(vTrash1.id, vTrash2.id))

        runBlocking {
            db.videoDao().insertVideos(listOf(vTrash1, vTrash2))
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_item_library").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("library_lazy_grid")
                .performScrollToNode(hasTestTag("library_tab_trash"))
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("library_tab_favorites").assertIsDisplayed()
            composeRule.onNodeWithTag("library_tab_watch_later").assertIsDisplayed()
            composeRule.onNodeWithTag("library_tab_history").assertIsDisplayed()
            composeRule.onNodeWithTag("library_tab_trash").assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("library_lazy_grid")
                .performScrollToNode(hasTestTag("trash_row_${vTrash1.id}"))
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("restore_all_trash_btn").assertIsDisplayed()
            composeRule.onNodeWithTag("empty_trash_btn").assertIsDisplayed()
            composeRule.onNodeWithTag("trash_row_${vTrash1.id}").assertIsDisplayed()

            // Restore first trashed item
            composeRule.onNodeWithTag("restore_trash_${vTrash1.id}").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("trash_row_${vTrash1.id}").fetchSemanticsNodes().isEmpty()
            }

            // Empty remaining trash via confirmation dialog
            composeRule.onNodeWithTag("empty_trash_btn").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("confirm_empty_trash_btn").assertIsDisplayed().performClick()
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("trash_row_${vTrash2.id}").fetchSemanticsNodes().isEmpty()
            }
        }
    }
}
