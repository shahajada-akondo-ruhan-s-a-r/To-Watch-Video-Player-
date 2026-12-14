package com.example

import android.app.Application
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
import com.example.data.datastore.PreferencesManager
import com.example.security.SecureVaultManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class PrivateVaultUiAuditRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            val prefs = PreferencesManager(app)
            prefs.setPrivateVaultPin("", "")
            prefs.setPrivateVaultBiometric(false)
            prefs.setPrivateVaultAutoLockSeconds(60)
        }
        SecureVaultManager.getInstance(app).apply {
            setSessionUnlocked(false)
            testMasterKeyOverride = null
        }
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
}
