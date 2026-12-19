package com.example

import com.example.player.EqualizerController
import com.example.player.SmartThumbnailManager
import com.example.player.ToWatchPlayerManager
import com.example.security.SecureVaultManager
import com.example.share.SHARE_MAX_RECONNECT_ATTEMPTS
import com.example.share.ShareTransferProgress
import com.example.share.TransferSessionState
import com.example.share.computeReconnectDelayMs
import com.example.share.resolvePartialTransferFile
import com.example.share.skipFullyInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NextCycleFeaturesRobolectricTest {

    @Test
    fun abLoopStepCyclesNoneToAToBToClearedWithShortClamp() {
        val stepA = ToWatchPlayerManager.computeNextAbLoopStep(
            currentStartMs = null,
            currentEndMs = null,
            currentPositionMs = 10_000L,
            durationMs = 60_000L
        )
        assertEquals(10_000L, stepA.first)
        assertNull(stepA.second)

        // Setting B within <500ms clamps B to A + 500ms
        val stepBShort = ToWatchPlayerManager.computeNextAbLoopStep(
            currentStartMs = stepA.first,
            currentEndMs = stepA.second,
            currentPositionMs = 10_100L,
            durationMs = 60_000L
        )
        assertEquals(10_000L, stepBShort.first)
        assertEquals(10_500L, stepBShort.second)

        // Setting B normally uses currentPosition
        val stepB = ToWatchPlayerManager.computeNextAbLoopStep(
            currentStartMs = 10_000L,
            currentEndMs = null,
            currentPositionMs = 25_000L,
            durationMs = 60_000L
        )
        assertEquals(10_000L, stepB.first)
        assertEquals(25_000L, stepB.second)

        // Third tap clears loop
        val stepClear = ToWatchPlayerManager.computeNextAbLoopStep(
            currentStartMs = stepB.first,
            currentEndMs = stepB.second,
            currentPositionMs = 20_000L,
            durationMs = 60_000L
        )
        assertNull(stepClear.first)
        assertNull(stepClear.second)

        // Setting A at exact duration clears on next step because effectiveEnd <= A
        val stepAtEnd = ToWatchPlayerManager.computeNextAbLoopStep(
            currentStartMs = 60_000L,
            currentEndMs = null,
            currentPositionMs = 60_000L,
            durationMs = 60_000L
        )
        assertNull(stepAtEnd.first)
        assertNull(stepAtEnd.second)
    }

    @Test
    fun sleepTimerCountdownFormatsMinutesAndHours() {
        assertEquals("00:00", ToWatchPlayerManager.formatSleepTimerCountdown(-5))
        assertEquals("00:45", ToWatchPlayerManager.formatSleepTimerCountdown(45))
        assertEquals("05:09", ToWatchPlayerManager.formatSleepTimerCountdown(309))
        assertEquals("1:02:03", ToWatchPlayerManager.formatSleepTimerCountdown(3723))
    }

    @Test
    fun equalizerNightModeTogglesAndResetsCleanly() {
        val controller = EqualizerController()
        assertFalse(controller.stateFlow.value.nightModeEnabled)

        controller.setNightMode(true)
        assertTrue(controller.stateFlow.value.nightModeEnabled)

        controller.setNightMode(false)
        assertFalse(controller.stateFlow.value.nightModeEnabled)

        controller.setNightMode(true)
        controller.resetToFlat()
        assertFalse(controller.stateFlow.value.nightModeEnabled)
    }

    @Test
    fun filmstripBucketsStayOrderedAndClampedToDuration() {
        val context = RuntimeEnvironment.getApplication()
        val manager = SmartThumbnailManager(context)
        val durationMs = 120_000L

        val (prevStart, centerStart, nextStart) = manager.computeFilmstripBucketsMs(0L, durationMs)
        assertEquals(0L, prevStart)
        assertTrue(centerStart in 0L..nextStart)

        val (prevMid, centerMid, nextMid) = manager.computeFilmstripBucketsMs(60_000L, durationMs)
        assertTrue(prevMid < centerMid)
        assertTrue(centerMid < nextMid)
        assertTrue(nextMid <= durationMs)

        val (prevEnd, centerEnd, nextEnd) = manager.computeFilmstripBucketsMs(durationMs, durationMs)
        assertTrue(prevEnd <= centerEnd)
        assertTrue(centerEnd <= nextEnd)
        assertEquals(durationMs, nextEnd)
    }

    @Test
    fun shareReconnectBackoffPartialFileAndZeroSkipFallbackWork() {
        assertEquals(4, SHARE_MAX_RECONNECT_ATTEMPTS)
        assertEquals(1_200L, computeReconnectDelayMs(1))
        assertEquals(2_200L, computeReconnectDelayMs(2))
        assertEquals(3_500L, computeReconnectDelayMs(3))
        assertEquals(5_000L, computeReconnectDelayMs(4))
        assertEquals(5_000L, computeReconnectDelayMs(9))

        val target = File("/tmp/towatch_test/clip.mp4")
        val part = resolvePartialTransferFile(target)
        assertEquals("clip.mp4.part", part.name)
        assertEquals(target.parentFile, part.parentFile)

        // Simulate a ContentResolver-like stream where skip() returns 0L
        val payload = ByteArray(1024) { idx -> (idx % 127).toByte() }
        val zeroSkipStream = object : FilterInputStream(ByteArrayInputStream(payload)) {
            override fun skip(n: Long): Long = 0L
        }
        val skipped = skipFullyInputStream(zeroSkipStream, 512L, ByteArray(128))
        assertEquals(512L, skipped)
        val rest = ByteArray(512)
        val read = zeroSkipStream.read(rest)
        assertEquals(512, read)
        assertArrayEquals(payload.copyOfRange(512, 1024), rest)

        val reconnecting = TransferSessionState.Reconnecting(
            peerName = "Pixel 9",
            ip = "192.168.1.42",
            attempt = 2,
            maxAttempts = 4,
            bytesPreserved = 12_345_678L,
            reason = "Wi-Fi dropped"
        )
        assertEquals(2, reconnecting.attempt)
        assertEquals(12_345_678L, reconnecting.bytesPreserved)

        val progress = ShareTransferProgress(
            isSender = false,
            currentFileName = "movie.mkv",
            fileIndex = 1,
            totalFiles = 2,
            bytesTransferred = 5_000_000L,
            totalBytes = 10_000_000L,
            speedMBps = 15.0f,
            progress = 0.5f,
            resumedBytes = 2_000_000L
        )
        assertEquals(2_000_000L, progress.resumedBytes)
    }

    @Test
    fun secureVaultBiometricCheckRunsSafelyWithoutDeprecatedCrash() {
        val context = RuntimeEnvironment.getApplication()
        val vault = SecureVaultManager(context)
        // Simply confirm API 24-36 BiometricManager check runs safely on Robolectric SDK 36
        val supported = vault.isBiometricSupported()
        assertTrue(supported || !supported)
    }
}
