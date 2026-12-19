package com.example

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.player.PlayerRemoteKeyAction
import com.example.player.resolvePlayerRemoteKeyAction
import com.example.ui.theme.AppWidthClass
import com.example.ui.theme.computeAdaptiveMetrics
import com.example.ui.theme.resolveDeviceFormFactorProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class ResponsiveAndAndroidTvRobolectricTest {

    @Test
    fun deviceFormFactorProfile_adaptsTvAndHandheldCapabilities() {
        val tv = resolveDeviceFormFactorProfile(
            isTelevisionUiMode = true,
            hasTouchFeature = false,
            hasCameraFeature = false,
            supportsPipFeature = true
        )
        assertTrue(tv.isTvDevice)
        assertFalse(tv.showTouchOnlyHints)
        assertFalse(tv.showCameraQrScanner)
        assertTrue(tv.overscanHorizontal > 0.dp)
        assertTrue(tv.overscanVertical > 0.dp)

        val phone = resolveDeviceFormFactorProfile(
            isTelevisionUiMode = false,
            hasTouchFeature = true,
            hasCameraFeature = true,
            supportsPipFeature = true
        )
        assertFalse(phone.isTvDevice)
        assertTrue(phone.showTouchOnlyHints)
        assertTrue(phone.showCameraQrScanner)
        assertEquals(0.dp, phone.overscanHorizontal)
        assertEquals(0.dp, phone.overscanVertical)

        val cameraLessTablet = resolveDeviceFormFactorProfile(
            isTelevisionUiMode = false,
            hasTouchFeature = true,
            hasCameraFeature = false,
            supportsPipFeature = true
        )
        assertTrue(cameraLessTablet.showTouchOnlyHints)
        assertFalse(cameraLessTablet.showCameraQrScanner)
    }

    @Test
    fun adaptiveMetrics_computeResponsiveAndTv10FtTiers() {
        val phone = computeAdaptiveMetrics(maxWidth = 390.dp, maxHeight = 844.dp, isTvDevice = false)
        assertEquals(AppWidthClass.COMPACT, phone.widthClass)
        assertFalse(phone.useNavigationRail)
        assertFalse(phone.supportsSplitPane)

        val foldable = computeAdaptiveMetrics(maxWidth = 700.dp, maxHeight = 840.dp, isTvDevice = false)
        assertEquals(AppWidthClass.MEDIUM, foldable.widthClass)
        assertTrue(foldable.useNavigationRail)

        val tablet = computeAdaptiveMetrics(maxWidth = 1024.dp, maxHeight = 768.dp, isTvDevice = false)
        assertEquals(AppWidthClass.EXPANDED, tablet.widthClass)
        assertTrue(tablet.useNavigationRail)
        assertTrue(tablet.supportsSplitPane)
        assertEquals(4, tablet.gridColumns)

        val tv = computeAdaptiveMetrics(maxWidth = 1280.dp, maxHeight = 720.dp, isTvDevice = true)
        assertEquals(AppWidthClass.TV_10FT, tv.widthClass)
        assertTrue(tv.isTv)
        assertTrue(tv.useNavigationRail)
        assertTrue(tv.supportsSplitPane)
        assertEquals(5, tv.gridColumns)
        assertEquals(4, tv.folderColumns)
        assertEquals(28.dp, tv.overscanHorizontal)
        assertEquals(18.dp, tv.overscanVertical)
    }

    @Test
    fun playerRemoteKeyAction_mapsDpadMediaAndKeyboardKeys() {
        assertEquals(
            PlayerRemoteKeyAction.SHOW_CONTROLS,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_DPAD_CENTER, controlsVisible = false, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.TOGGLE_PLAY_PAUSE,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_DPAD_CENTER, controlsVisible = true, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.NONE,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_DPAD_CENTER, controlsVisible = true, hasOpenModal = true, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.SEEK_BACKWARD_10S,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_DPAD_LEFT, controlsVisible = false, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.SEEK_FORWARD_10S,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_DPAD_RIGHT, controlsVisible = true, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.SHOW_CONTROLS,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_DPAD_UP, controlsVisible = false, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.VOLUME_UP,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_DPAD_UP, controlsVisible = true, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.VOLUME_DOWN,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_DPAD_DOWN, controlsVisible = true, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.TOGGLE_PLAY_PAUSE,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_SPACE, controlsVisible = false, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.TOGGLE_MUTE,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_M, controlsVisible = false, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.TOGGLE_CONTROLS,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_MENU, controlsVisible = false, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.CLOSE_MODAL_OR_EXIT,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_BACK, controlsVisible = true, hasOpenModal = true, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.STOP_AND_EXIT,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_MEDIA_STOP, controlsVisible = false, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.NEXT_VIDEO,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_MEDIA_NEXT, controlsVisible = false, hasOpenModal = false, isPlaying = true)
        )
        assertEquals(
            PlayerRemoteKeyAction.PREVIOUS_VIDEO,
            resolvePlayerRemoteKeyAction(KeyEvent.KEYCODE_MEDIA_PREVIOUS, controlsVisible = false, hasOpenModal = false, isPlaying = true)
        )
    }

    @Test
    fun manifestAndResources_registerLeanbackLauncherAndTvBanner() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bannerDrawable = context.resources.getDrawable(R.mipmap.tv_banner, context.theme)
        assertNotNull(bannerDrawable)

        val leanbackIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            setPackage(context.packageName)
        }
        val matches = context.packageManager.queryIntentActivities(leanbackIntent, 0)
        assertTrue(
            "Expected MainActivity to declare LEANBACK_LAUNCHER intent filter",
            matches.any { it.activityInfo?.name == "com.example.MainActivity" }
        )
    }
}
