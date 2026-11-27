package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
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
import com.example.data.datastore.PreferencesManager
import com.example.ui.screens.settings.NAGAD_DONATE_NUMBER
import com.example.utils.AppUpdateChecker
import com.example.utils.AppUpdateState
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class AppUpdateAndAboutDonateRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            PreferencesManager(app).setUpdateRepoSlug("")
        }
    }

    @Test
    fun `AppUpdateChecker normalizes GitHub slugs and compares SemVer accurately`() {
        assertEquals("user/to-watch", AppUpdateChecker.normalizeRepoSlug("user/to-watch"))
        assertEquals("user/to-watch", AppUpdateChecker.normalizeRepoSlug("https://github.com/user/to-watch"))
        assertEquals("user/to-watch", AppUpdateChecker.normalizeRepoSlug("https://github.com/user/to-watch/releases/latest"))
        assertEquals("user/to-watch", AppUpdateChecker.normalizeRepoSlug("https://github.com/user/to-watch.git"))
        assertEquals("", AppUpdateChecker.normalizeRepoSlug("not-a-repo"))

        assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.4", "1.5"))
        assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.4", "v1.4.1"))
        assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.4", "1.4.0"))
        assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.4", "v1.3.9"))

        val newerJson = """
            {
              "tag_name": "v1.5.0",
              "name": "To Watch 1.5.0",
              "body": "Improved performance and release notes.",
              "html_url": "https://github.com/user/to-watch/releases/tag/v1.5.0",
              "assets": [
                {
                  "name": "app-debug.apk",
                  "browser_download_url": "https://github.com/user/to-watch/releases/download/v1.5.0/app-debug.apk"
                },
                {
                  "name": "app-release.apk",
                  "browser_download_url": "https://github.com/user/to-watch/releases/download/v1.5.0/app-release.apk"
                }
              ]
            }
        """.trimIndent()
        val parsedNewer = AppUpdateChecker.parseGitHubReleaseJson(newerJson, "1.4")
        assertTrue(parsedNewer is AppUpdateState.UpdateAvailable)
        val available = parsedNewer as AppUpdateState.UpdateAvailable
        assertEquals("1.5.0", available.latestVersion)
        assertTrue(available.apkDownloadUrl.endsWith("app-release.apk"))

        val sameJson = """
            {
              "tag_name": "v1.4",
              "name": "To Watch 1.4",
              "html_url": "https://github.com/user/to-watch/releases/tag/v1.4"
            }
        """.trimIndent()
        val parsedSame = AppUpdateChecker.parseGitHubReleaseJson(sameJson, "1.4")
        assertTrue(parsedSame is AppUpdateState.UpToDate)
    }

    @Test
    fun `Language and About displays Updates card, Donate with active Nagad copy, Future Coming gateways, and Up to date dialog`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("top_settings_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_lazy_column")
                .performScrollToNode(hasTestTag("settings_cat_language_about"))
            composeRule.onNodeWithTag("settings_cat_language_about").performClick()
            composeRule.waitForIdle()

            // Verify Updates card & Check for updates -> You're up to date dialog
            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("updates_distribution_card"))
            composeRule.onNodeWithTag("updates_distribution_card").assertIsDisplayed()
            composeRule.onNodeWithText("Direct APK distribution").assertIsDisplayed()
            composeRule.onNodeWithTag("check_updates_btn").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("update_result_dialog_title").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("You're up to date").assertIsDisplayed()
            composeRule.onNodeWithText("This build is the newest published version.").assertIsDisplayed()
            composeRule.onNodeWithTag("update_dialog_close_btn").performClick()
            composeRule.waitForIdle()

            // Verify Donate Nagad active card & copy to clipboard
            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("donate_nagad_card"))
            composeRule.onNodeWithTag("nagad_active_badge").assertIsDisplayed()
            composeRule.onNodeWithText(NAGAD_DONATE_NUMBER).assertIsDisplayed()
            composeRule.onNodeWithTag("copy_nagad_btn").performClick()
            composeRule.waitForIdle()

            val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
            assertEquals(NAGAD_DONATE_NUMBER, clipText)

            // Verify Bangladesh & International Future Coming cards
            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("donate_bangladesh_card"))
            composeRule.onNodeWithText("bKash").assertIsDisplayed()
            composeRule.onNodeWithText("Rocket").assertIsDisplayed()

            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("donate_international_card"))
            composeRule.onNodeWithText("PayPal").assertIsDisplayed()
            composeRule.onNodeWithText("Stripe").assertIsDisplayed()
            composeRule.onNodeWithText("Binance Pay").assertIsDisplayed()
            composeRule.onNodeWithText("UPI & More").assertIsDisplayed()

            // Verify About & Privacy sections
            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("about_app_card"))
            composeRule.onNodeWithTag("about_app_card").assertIsDisplayed()

            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("privacy_summary_card"))
            composeRule.onNodeWithTag("privacy_summary_card").assertIsDisplayed()
        }
    }
}
