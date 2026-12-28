package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.MediaRepository
import com.example.share.ShareErrorKind
import com.example.share.ShareNetworkHelper
import com.example.share.ToWatchShareManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OrientationDrawerAndShareRobolectricTest {

    @Test
    fun resolveIsLandscape_prefersContainerBoundsOverStaleOrientation() {
        // Container is physically landscape even if Android Configuration.orientation stayed portrait
        assertTrue(
            ShareNetworkHelper.resolveIsLandscape(
                widthDp = 840f,
                heightDp = 390f,
                fallbackOrientationLandscape = false
            )
        )
        // Container is physically portrait even if fallback says landscape
        assertFalse(
            ShareNetworkHelper.resolveIsLandscape(
                widthDp = 390f,
                heightDp = 840f,
                fallbackOrientationLandscape = true
            )
        )
        // Falls back cleanly when dimensions are zero/unknown
        assertTrue(
            ShareNetworkHelper.resolveIsLandscape(
                widthDp = 0f,
                heightDp = 0f,
                fallbackOrientationLandscape = true
            )
        )
    }

    @Test
    fun shareNetworkHelper_validatesIpsAndClassifiesFriendlyErrors() {
        assertTrue(ShareNetworkHelper.isValidLocalShareIp("192.168.1.42"))
        assertTrue(ShareNetworkHelper.isValidLocalShareIp("10.0.0.15"))
        assertFalse(ShareNetworkHelper.isValidLocalShareIp(""))
        assertFalse(ShareNetworkHelper.isValidLocalShareIp("127.0.0.1"))
        assertFalse(ShareNetworkHelper.isValidLocalShareIp("0.0.0.0"))
        assertFalse(ShareNetworkHelper.isValidLocalShareIp("169.254.1.1"))
        assertFalse(ShareNetworkHelper.isValidLocalShareIp("999.168.1.1"))

        assertEquals(
            ShareErrorKind.NETWORK_UNREACHABLE,
            ShareNetworkHelper.classifyShareError(
                "Connection failed: failed to connect to /192.168.43.1 (port 42385) from /:: (port 0) after 12000ms: connect failed: ENETUNREACH (Network is unreachable)"
            )
        )
        assertEquals(
            ShareErrorKind.TIMEOUT,
            ShareNetworkHelper.classifyShareError("Socket timed out after 12000ms")
        )
        assertEquals(
            ShareErrorKind.CONNECTION_REFUSED,
            ShareNetworkHelper.classifyShareError("failed to connect: ECONNREFUSED (Connection refused)")
        )
        assertEquals(
            ShareErrorKind.NO_LOCAL_NETWORK,
            ShareNetworkHelper.classifyShareError("No local Wi-Fi or hotspot connection detected.")
        )
        assertEquals(
            ShareErrorKind.P2P_FAILED,
            ShareNetworkHelper.classifyShareError("Could not establish Wi-Fi Direct link with Pixel")
        )
        assertEquals(
            ShareErrorKind.SESSION_EXPIRED,
            ShareNetworkHelper.classifyShareError("Sender resume session expired. Please retry.")
        )
        assertEquals(
            ShareErrorKind.PORT_BUSY,
            ShareNetworkHelper.classifyShareError("Failed to start server: EADDRINUSE (Address already in use)")
        )
    }

    @Test
    fun shareManager_doesNotReturnFakeHotspotFallbackIp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = ToWatchShareManager(context, MediaRepository(context))
        try {
            val status = manager.getNetworkStatus()
            if (!status.isReady) {
                assertEquals("", status.ipAddress)
                assertNotEquals("192.168.43.1", status.ipAddress)
            }
        } finally {
            manager.release()
        }
    }
}
