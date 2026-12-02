package com.example

import android.app.Application
import android.net.Uri
import android.os.Looper
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import coil.request.Options
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PreferencesManager
import com.example.data.repository.MediaRepository
import com.example.player.ToWatchPlayerManager
import com.example.security.SecureVaultManager
import com.example.ui.components.VaultThumbnailFetcher
import com.example.ui.components.VaultThumbnailKey
import com.example.viewmodel.ToWatchViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class PrivateVaultAndAuditRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val insertedVideoIds = mutableListOf<String>()
    private val tempFilesAndDirs = mutableListOf<File>()

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val playerManager = ToWatchPlayerManager.getInstance(app)
        playerManager.stopAndClearHiddenPlayback()
        playerManager.suppressAllAndClearIfInactive(insertedVideoIds)

        runBlocking {
            val db = ToWatchDatabase.getInstance(app)
            insertedVideoIds.forEach { id ->
                db.videoDao().deleteVideoById(id)
                db.historyDao().deleteHistoryForVideo(id)
            }
            val prefs = PreferencesManager(app)
            prefs.setPrivateVaultPin("", "")
            prefs.setPrivateVaultBiometric(false)
            prefs.setPrivateVaultAutoLockSeconds(60)
        }
        SecureVaultManager.getInstance(app).apply {
            setSessionUnlocked(false)
            testMasterKeyOverride = null
        }
        insertedVideoIds.clear()
        tempFilesAndDirs.forEach { runCatching { it.deleteRecursively() } }
        tempFilesAndDirs.clear()
    }

    private suspend fun flushCoroutinesAndIo() {
        repeat(10) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(35L)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `cold start PIN guard blocks unconfigured unlock and never implicitly overwrites empty PIN`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PreferencesManager(app)
        prefs.setPrivateVaultPin("", "")

        val viewModel = ToWatchViewModel(app)
        flushCoroutinesAndIo()

        assertTrue(viewModel.isPreferencesLoaded.value)
        assertFalse(viewModel.unlockPrivateVault("1234"))
        assertFalse(viewModel.isPrivateVaultUnlocked.value)
        assertFalse(SecureVaultManager.getInstance(app).isSessionUnlocked)
        assertEquals("", prefs.preferencesFlow.first().privateVaultPin)
    }

    @Test
    fun `setupPrivateVaultPin, 5-attempt 30s lockout, and changePrivateVaultPin enforce strict PIN security`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PreferencesManager(app)
        prefs.setPrivateVaultPin("", "")

        val viewModel = ToWatchViewModel(app)
        flushCoroutinesAndIo()

        var setupDone = false
        viewModel.setupPrivateVaultPin("2580", unlockAfterSave = true) {
            setupDone = true
        }
        flushCoroutinesAndIo()

        assertTrue(setupDone)
        assertTrue(viewModel.isPrivateVaultUnlocked.value)
        assertTrue(SecureVaultManager.getInstance(app).isSessionUnlocked)
        val savedAfterSetup = prefs.preferencesFlow.first()
        assertTrue(savedAfterSetup.privateVaultPin.isNotEmpty())
        assertTrue(savedAfterSetup.privateVaultSalt.isNotEmpty())

        // Changing PIN must reject wrong current PIN and accept valid current PIN
        var wrongChangeResult = true
        viewModel.changePrivateVaultPin(currentPin = "9999", newPin = "4321") { result ->
            wrongChangeResult = result
        }
        flushCoroutinesAndIo()
        assertFalse(wrongChangeResult)

        var validChangeResult = false
        viewModel.changePrivateVaultPin(currentPin = "2580", newPin = "4321") { result ->
            validChangeResult = result
        }
        flushCoroutinesAndIo()
        assertTrue(validChangeResult)

        // Lock vault and trigger 5 wrong PIN attempts -> 30s lockout blocks even the real PIN
        viewModel.lockPrivateVault()
        flushCoroutinesAndIo()
        assertFalse(viewModel.isPrivateVaultUnlocked.value)
        assertFalse(SecureVaultManager.getInstance(app).isSessionUnlocked)

        repeat(5) {
            assertFalse(viewModel.unlockPrivateVault("0000"))
        }
        assertTrue(viewModel.pinLockoutRemainingSeconds.value in 25..30)
        assertFalse(viewModel.unlockPrivateVault("4321"))
        assertFalse(viewModel.isPrivateVaultUnlocked.value)
    }

    @Test
    fun `biometric unlock honors privateVaultBiometric flag and requires configured PIN`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PreferencesManager(app)
        prefs.setPrivateVaultPin("", "")
        prefs.setPrivateVaultBiometric(true)

        val viewModel = ToWatchViewModel(app)
        flushCoroutinesAndIo()

        // No PIN configured yet -> biometric unlock must refuse
        viewModel.unlockPrivateVaultWithBiometrics()
        flushCoroutinesAndIo()
        assertFalse(viewModel.isPrivateVaultUnlocked.value)

        // Configure PIN, disable biometric preference -> biometric unlock must refuse
        viewModel.setupPrivateVaultPin("1357", unlockAfterSave = false)
        prefs.setPrivateVaultBiometric(false)
        flushCoroutinesAndIo()

        viewModel.unlockPrivateVaultWithBiometrics()
        flushCoroutinesAndIo()
        assertFalse(viewModel.isPrivateVaultUnlocked.value)

        // Enable biometric preference with configured PIN -> biometric unlock succeeds
        prefs.setPrivateVaultBiometric(true)
        flushCoroutinesAndIo()

        viewModel.unlockPrivateVaultWithBiometrics()
        flushCoroutinesAndIo()
        assertTrue(viewModel.isPrivateVaultUnlocked.value)
        assertTrue(SecureVaultManager.getInstance(app).isSessionUnlocked)
    }

    @Test
    fun `configurable auto-lock timeout persists and updates inactivity countdown`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PreferencesManager(app)
        val viewModel = ToWatchViewModel(app)
        flushCoroutinesAndIo()

        viewModel.setupPrivateVaultPin("2468", unlockAfterSave = true)
        flushCoroutinesAndIo()

        viewModel.setPrivateVaultAutoLockSeconds(120)
        flushCoroutinesAndIo()

        assertEquals(120, prefs.preferencesFlow.first().privateVaultAutoLockSeconds)
        assertEquals(120, viewModel.inactivityRemainingSeconds.value)
    }

    @Test
    fun `VaultThumbnailFetcher returns null when vault is locked or session nonce mismatches`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vault = SecureVaultManager.getInstance(app)
        val fakeThumb = File(app.filesDir, "vault_thumb_test_locked.enc").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
            tempFilesAndDirs.add(this)
        }

        // Locked session must refuse decryption immediately
        vault.setSessionUnlocked(false)
        val lockedFetcher = VaultThumbnailFetcher(
            context = app,
            data = VaultThumbnailKey(
                vaultVideoId = "vault_test_locked",
                thumbUri = Uri.fromFile(fakeThumb).toString(),
                sessionNonce = vault.unlockedSessionNonce
            ),
            options = Options(app)
        )
        assertNull(lockedFetcher.fetch())

        // Unlocked session with stale nonce must also refuse decryption
        vault.setSessionUnlocked(true)
        val staleNonceFetcher = VaultThumbnailFetcher(
            context = app,
            data = VaultThumbnailKey(
                vaultVideoId = "vault_test_locked",
                thumbUri = Uri.fromFile(fakeThumb).toString(),
                sessionNonce = vault.unlockedSessionNonce - 1
            ),
            options = Options(app)
        )
        assertNull(staleNonceFetcher.fetch())
    }

    @Test
    fun `hidden and vault videos never write PlaybackHistoryEntity and block Audio-Only mode`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val repo = MediaRepository(app)

        val hiddenVideo = VideoEntity(
            id = "vault_privacy_check_1",
            uri = "file://${app.filesDir}/fake_private.mp4",
            title = "Secret Clip",
            filename = "Secret_Clip.mp4",
            folderPath = "/vault",
            folderName = "Private Vault",
            fileSize = 10_000_000L,
            duration = 90_000L,
            width = 1920,
            height = 1080,
            resolution = "1080p",
            format = "MP4",
            mimeType = "video/mp4",
            dateAdded = 1700003000L,
            isHidden = true,
            category = "Private"
        )
        insertedVideoIds.add(hiddenVideo.id)
        db.videoDao().insertVideo(hiddenVideo)

        repo.updatePlaybackPosition(hiddenVideo.id, 15_000L)
        flushCoroutinesAndIo()

        val historyIds = db.historyDao().getRecentHistory().first().map { it.videoId }
        assertFalse(historyIds.contains(hiddenVideo.id))

        val playerManager = ToWatchPlayerManager.getInstance(app)
        playerManager.setQueue(listOf(hiddenVideo), startIndex = 0)
        playerManager.playVideo(hiddenVideo, 0L)
        playerManager.setAudioOnly(true)
        flushCoroutinesAndIo()

        assertFalse(playerManager.uiState.value.isAudioOnly)
        playerManager.stopAndClearHiddenPlayback()
        assertNull(playerManager.uiState.value.currentVideo)
    }

    @Test
    fun `recursive cache breakdown and cleanup include nested subdirectories`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = MediaRepository(app)

        val nestedShareDir = File(app.cacheDir, "share/nested/session_1").apply {
            mkdirs()
            tempFilesAndDirs.add(File(app.cacheDir, "share"))
        }
        val nestedFile = File(nestedShareDir, "chunk.bin").apply {
            writeBytes(ByteArray(4096) { 7 })
        }

        val nestedThumbDir = File(app.cacheDir, "smart_thumbnails/sub").apply {
            mkdirs()
            tempFilesAndDirs.add(File(app.cacheDir, "smart_thumbnails"))
        }
        val nestedThumbFile = File(nestedThumbDir, "frame.jpg").apply {
            writeBytes(ByteArray(2048) { 3 })
        }

        val breakdownBefore = repo.getCacheBreakdown()
        assertTrue(breakdownBefore.tempShareBytes >= 4096L)
        assertTrue(breakdownBefore.thumbnailCacheBytes >= 2048L)

        val freed = repo.clearSelectedCaches(
            thumbnails = true,
            exoPlayer = false,
            screenshots = false,
            tempShare = true
        )
        assertTrue(freed >= 6144L)
        assertFalse(nestedFile.exists())
        assertFalse(nestedThumbFile.exists())
        assertEquals(0L, repo.getCacheBreakdown().tempShareBytes)
        assertEquals(0L, repo.getCacheBreakdown().thumbnailCacheBytes)
    }

    @Test
    fun `importExternalUri deduplicates repeated URIs without creating duplicate Room rows`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val repo = MediaRepository(app)

        val externalFile = File(app.filesDir, "dedup_external_sample.mp4").apply {
            writeBytes(byteArrayOf(0, 0, 0, 24, 102, 116, 121, 112))
            tempFilesAndDirs.add(this)
        }
        val externalUri = Uri.fromFile(externalFile)

        val firstImport = repo.importExternalUri(externalUri)
        insertedVideoIds.add(firstImport.id)
        val secondImport = repo.importExternalUri(externalUri)

        assertEquals(firstImport.id, secondImport.id)
        val matchingRows = db.videoDao().getAllVideosSnapshot().filter { it.uri == externalUri.toString() }
        assertEquals(1, matchingRows.size)
    }

    @Test
    fun `Home, Videos, and Folders screens work without PullToRefresh and support top elastic drag`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            // HomeScreen grid renders and handles downward top drag smoothly without PullToRefresh
            composeRule.onNodeWithTag("home_lazy_grid").assertIsDisplayed()
            composeRule.onNodeWithTag("home_lazy_grid").performTouchInput { swipeDown() }
            composeRule.waitForIdle()
            assertTrue(composeRule.onAllNodesWithText("Refreshing...").fetchSemanticsNodes().isEmpty())

            // Videos tab renders with category chips and handles downward top drag
            composeRule.onNodeWithTag("nav_item_videos").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("videos_category_chips_row").assertIsDisplayed()
            composeRule.onNodeWithTag("toggle_view_mode_btn").assertIsDisplayed()

            // Folders tab renders with manual refresh button
            composeRule.onNodeWithTag("nav_item_folders").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("folders_refresh_btn").assertIsDisplayed()
            assertTrue(
                composeRule.onAllNodesWithText("Directories").fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithText("No Video Folders Found").fetchSemanticsNodes().isNotEmpty()
            )
        }
    }

    @Test
    fun `unlocked PrivateVaultScreen never sets FLAG_SECURE on window`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            SecureVaultManager.getInstance(app).savePin("1234")
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            // Navigate to Library -> Private Media Vault
            composeRule.onNodeWithTag("nav_item_library").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Private Media Vault").performClick()
            composeRule.waitForIdle()

            // Enter PIN 1-2-3-4
            listOf("1", "2", "3", "4").forEach { digit ->
                composeRule.onNodeWithText(digit).performClick()
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Private Media Vault").assertIsDisplayed()

            scenario.onActivity { activity ->
                val flags = activity.window.attributes.flags
                assertEquals(0, flags and WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    @Test
    fun `external picker lock suppression preserves unlocked vault across stop and resets on resume`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = ToWatchViewModel(app)
        flushCoroutinesAndIo()

        viewModel.setupPrivateVaultPin("1122", unlockAfterSave = true)
        flushCoroutinesAndIo()
        assertTrue(viewModel.isPrivateVaultUnlocked.value)

        // Normal backgrounding locks vault
        assertTrue(viewModel.shouldLockVaultOnStop(isInPipMode = false, isCurrentVideoPrivate = false))

        // Launching external picker suppresses lock on stop
        viewModel.suppressVaultAutoLockForExternalFlow()
        assertFalse(viewModel.shouldLockVaultOnStop(isInPipMode = false, isCurrentVideoPrivate = false))

        // Clearing suppression on resume restores immediate background lock
        viewModel.clearVaultAutoLockSuppression()
        assertTrue(viewModel.shouldLockVaultOnStop(isInPipMode = false, isCurrentVideoPrivate = false))
    }

    @Test
    fun `restoreVideoToGallery unhides legacy item and restored IDs survive MediaStore refresh`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val vault = SecureVaultManager.getInstance(app)
        val repo = MediaRepository(app)

        val plainHidden = VideoEntity(
            id = "restored_unhide_keep_1",
            uri = "file://${app.filesDir}/plain_hidden.mp4",
            title = "Unhidden Clip",
            filename = "Unhidden_Clip.mp4",
            folderPath = "${app.filesDir}",
            folderName = "Private Vault",
            fileSize = 2_048_000L,
            duration = 35_000L,
            width = 1280,
            height = 720,
            resolution = "720p",
            format = "MP4",
            mimeType = "video/mp4",
            dateAdded = 1700004000L,
            isHidden = true,
            category = "Private"
        )
        insertedVideoIds.add(plainHidden.id)
        db.videoDao().insertVideo(plainHidden)

        val restored = vault.restoreVideoToGallery(plainHidden)
        assertTrue(restored)

        val afterUnhide = db.videoDao().getVideoById(plainHidden.id)
        assertNotNull(afterUnhide)
        assertFalse(afterUnhide!!.isHidden)
        assertEquals("Movies", afterUnhide.category)

        // Refreshing library without broad storage scan must NOT purge restored_ or ext_ rows
        repo.refreshMediaLibrary()
        assertNotNull(db.videoDao().getVideoById(plainHidden.id))
    }

    @Test
    fun `playerManager refuses direct raw enc playback and surfaces errorMessage`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val playerManager = ToWatchPlayerManager.getInstance(app)
        val rawEncItem = VideoEntity(
            id = "vault_raw_enc_guard",
            uri = "file://${app.filesDir}/missing_vault_clip.enc",
            title = "Secret Enc",
            filename = "missing_vault_clip.enc",
            folderPath = "${app.filesDir}",
            folderName = "Private Vault",
            fileSize = 1024L,
            duration = 10_000L,
            width = 1280,
            height = 720,
            resolution = "720p",
            format = "MP4",
            mimeType = "video/mp4",
            dateAdded = 1700005000L,
            isHidden = true,
            category = "Private"
        )

        playerManager.playVideo(rawEncItem, 0L)
        flushCoroutinesAndIo()

        assertNotNull(playerManager.uiState.value.errorMessage)
        assertFalse(playerManager.uiState.value.isPlaying)
        playerManager.stopAndClearHiddenPlayback()
    }

    @Test
    fun `resolveRestoreRelativePath returns original public folder and falls back to Movies without Restored_Videos`() {
        assertEquals("DCIM/Camera", SecureVaultManager.resolveRestoreRelativePath("DCIM/Camera"))
        assertEquals("Movies/Action", SecureVaultManager.resolveRestoreRelativePath("Movies/Action"))
        assertEquals("Download/Telegram", SecureVaultManager.resolveRestoreRelativePath("Download/Telegram"))
        assertEquals("Download/Clips", SecureVaultManager.resolveRestoreRelativePath("Downloads/Clips"))
        assertEquals(
            "DCIM/Camera",
            SecureVaultManager.resolveRestoreRelativePath("/storage/emulated/0/DCIM/Camera/VID_2026.mp4")
        )

        // Restricted, picker, vault, or legacy Restored_Videos paths must resolve cleanly to Movies
        assertEquals("Movies", SecureVaultManager.resolveRestoreRelativePath(""))
        assertEquals("Movies", SecureVaultManager.resolveRestoreRelativePath("Internal Storage"))
        assertEquals("Movies", SecureVaultManager.resolveRestoreRelativePath("Private Vault"))
        assertEquals("Movies", SecureVaultManager.resolveRestoreRelativePath("Android/media/com.whatsapp/Media"))
        assertEquals("Movies", SecureVaultManager.resolveRestoreRelativePath("/data/user/0/com.example/files/secure_vault"))
        assertEquals("Movies", SecureVaultManager.resolveRestoreRelativePath("Movies/Restored_Videos"))

        assertEquals("Camera", SecureVaultManager.resolveFolderDisplayName("DCIM/Camera"))
        assertEquals("Movies", SecureVaultManager.resolveFolderDisplayName("Movies", "Restored_Videos"))
    }

    @Test
    fun `findUniqueFileInDir auto-renames duplicate filenames with numeric suffix`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vault = SecureVaultManager.getInstance(app)
        val tempDir = File(app.cacheDir, "unhide_collision_test_${System.currentTimeMillis()}").apply {
            mkdirs()
            tempFilesAndDirs.add(this)
        }
        File(tempDir, "holiday.mp4").writeBytes(byteArrayOf(1, 2, 3))
        File(tempDir, "holiday_1.mp4").writeBytes(byteArrayOf(4, 5, 6))

        val nextFile = vault.findUniqueFileInDir(tempDir, "holiday.mp4")
        assertEquals("holiday_2.mp4", nextFile.name)
    }

    @Test
    fun `restoreVideoToGalleryDetailed preserves original metadata, category, folder, and playbackPosition`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ToWatchDatabase.getInstance(app)
        val vault = SecureVaultManager.getInstance(app)
        vault.testMasterKeyOverride = javax.crypto.KeyGenerator.getInstance("AES").apply {
            init(256)
        }.generateKey()

        val safeId = "meta_preserve_1"
        val savedMeta = vault.saveOriginalMetadata(
            safeId = safeId,
            metadata = com.example.security.VaultOriginalMetadata(
                originalId = "ms_901",
                originalUri = "content://media/external/video/media/901",
                originalFolderPath = "DCIM/Camera",
                originalFolderName = "Camera",
                originalCategory = "Camera Videos",
                originalTitle = "Family Trip",
                originalFilename = "VID_Trip.mp4",
                originalDateAdded = 1700001111000L,
                originalPlaybackPosition = 42_500L,
                originalLastPlayed = 1700002222000L
            )
        )
        assertTrue(savedMeta)

        val hiddenItem = VideoEntity(
            id = "vault_$safeId",
            uri = "file://${app.filesDir}/non_enc_placeholder.mp4",
            title = "Family Trip",
            filename = "VID_Trip.mp4",
            folderPath = "${app.filesDir}/secure_vault",
            folderName = "Private Vault",
            fileSize = 4_096_000L,
            duration = 120_000L,
            width = 1920,
            height = 1080,
            resolution = "1080p",
            format = "MP4",
            mimeType = "video/mp4",
            dateAdded = 1700009999000L,
            playbackPosition = 0L,
            isHidden = true,
            category = "Private"
        )
        insertedVideoIds.add(hiddenItem.id)
        db.videoDao().insertVideo(hiddenItem)

        val outcome = vault.restoreVideoToGalleryDetailed(hiddenItem)
        assertTrue(outcome.success)
        assertEquals("Camera", outcome.destinationLabel)
        val restored = db.videoDao().getVideoById(hiddenItem.id)
        assertNotNull(restored)
        assertFalse(restored!!.isHidden)
        assertEquals("Camera", restored.folderName)
        assertEquals("Camera Videos", restored.category)
        assertEquals(42_500L, restored.playbackPosition)
        assertEquals(1700002222000L, restored.lastPlayed)
        assertEquals(1700001111000L, restored.dateAdded)
    }

    @Test
    fun `cancelVaultOperation clears active progress banner state`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = ToWatchViewModel(app)
        flushCoroutinesAndIo()

        viewModel.cancelVaultOperation()
        assertNull(viewModel.vaultOperationState.value)
        assertNull(viewModel.vaultOperationProgress.value)
        assertNull(viewModel.vaultOperationLabel.value)
    }
}
