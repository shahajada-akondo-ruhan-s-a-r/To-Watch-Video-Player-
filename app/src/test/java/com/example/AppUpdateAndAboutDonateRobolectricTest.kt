package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.settings.NAGAD_DONATE_NUMBER
import com.example.utils.AppUpdateChecker
import com.example.utils.AppUpdateState
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class AppUpdateAndAboutDonateRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var server: HttpServer
    private var requestedPaths = mutableListOf<String>()
    private var responseCode = 404
    private var responseBody = "{}"

    @Before
    fun setUp() {
        requestedPaths.clear()
        responseCode = 404
        responseBody = "{}"
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                requestedPaths.add(exchange.requestURI.path)
                val bytes = responseBody.toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(responseCode, if (responseCode == 404) -1L else bytes.size.toLong())
                if (responseCode != 404) {
                    exchange.responseBody.use { it.write(bytes) }
                } else {
                    exchange.responseBody.close()
                }
            }
            start()
        }
        AppUpdateChecker.apiBaseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        AppUpdateChecker.apiBaseUrl = "https://api.github.com"
        server.stop(0)
    }

    @Test
    fun `AppUpdateChecker matches Debug vs Release APK assets, formats timestamps, and maps 404 cleanly`() = runBlocking {
        assertEquals("Just now", AppUpdateChecker.formatCheckedTime(1_000_000L, nowMs = 1_010_000L))
        assertEquals("5m ago", AppUpdateChecker.formatCheckedTime(1_000_000L, nowMs = 1_300_000L))

        assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.6", "1.7"))
        assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.6", "1.6.0"))

        responseCode = 404
        val notPublishedState = AppUpdateChecker.checkGitHubRelease(installedVersion = "1.6")
        assertTrue(notPublishedState is AppUpdateState.UpToDate)
        assertTrue(
            requestedPaths.contains("/repos/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/latest")
        )

        val multiAssetJson = """
            {
              "tag_name": "v1.7.0",
              "name": "To Watch 1.7.0",
              "body": "Build-matched updater improvements.",
              "html_url": "https://github.com/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/tag/v1.7.0",
              "assets": [
                {
                  "name": "app-debug.apk",
                  "size": 29360128,
                  "browser_download_url": "https://github.com/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/download/v1.7.0/app-debug.apk"
                },
                {
                  "name": "app-release.apk",
                  "size": 7340032,
                  "browser_download_url": "https://github.com/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/download/v1.7.0/app-release.apk"
                }
              ]
            }
        """.trimIndent()

        val releaseState = AppUpdateChecker.parseGitHubReleaseJson(
            jsonBody = multiAssetJson,
            installedVersion = "1.6",
            preferDebugAsset = false
        ) as AppUpdateState.UpdateAvailable
        assertTrue(releaseState.apkDownloadUrl.endsWith("app-release.apk"))
        assertEquals("Release APK", releaseState.matchedBuildChannel)
        assertEquals("7.0 MB", AppUpdateChecker.formatByteSize(releaseState.apkSizeBytes))

        val debugState = AppUpdateChecker.parseGitHubReleaseJson(
            jsonBody = multiAssetJson,
            installedVersion = "1.6",
            preferDebugAsset = true
        ) as AppUpdateState.UpdateAvailable
        assertTrue(debugState.apkDownloadUrl.endsWith("app-debug.apk"))
        assertEquals("Debug APK", debugState.matchedBuildChannel)
        assertEquals("28.0 MB", AppUpdateChecker.formatByteSize(debugState.apkSizeBytes))
    }

    @Test
    fun `Language and About hides GitHub repo, App, and Privacy while showing Last checked, Nagad dial, and Retry recovery`() {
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

            // Verify Updates card & hidden repo / App / Privacy removal
            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("updates_distribution_card"))
            composeRule.onNodeWithTag("updates_distribution_card").assertIsDisplayed()

            assertEquals(0, composeRule.onAllNodesWithTag("configure_update_repo_row").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithTag("about_app_card").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithTag("privacy_summary_card").fetchSemanticsNodes().size)
            assertEquals(
                0,
                composeRule.onAllNodesWithText("shahajada-akondo-ruhan-s-a-r", substring = true, ignoreCase = true)
                    .fetchSemanticsNodes().size
            )
            assertEquals(
                0,
                composeRule.onAllNodesWithText("GitHub", substring = true, ignoreCase = true)
                    .fetchSemanticsNodes().size
            )

            // Wait for silent auto-check timestamp to appear
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("updates_last_checked_text").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("updates_last_checked_text").assertIsDisplayed()

            // Simulate server error on manual check -> verify Retry button recovers cleanly
            responseCode = 500
            composeRule.onNodeWithTag("check_updates_btn").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("update_dialog_retry_btn").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Unable to check updates").assertIsDisplayed()

            // Switch server back to 404 and tap Retry inside the dialog
            responseCode = 404
            composeRule.onNodeWithTag("update_dialog_retry_btn").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithText("You're up to date").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("update_dialog_close_btn").performClick()
            composeRule.waitForIdle()

            // Verify Nagad active card, clipboard copy, and *167# dial shortcut
            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("donate_nagad_card"))
            composeRule.onNodeWithTag("nagad_active_badge").assertIsDisplayed()
            composeRule.onNodeWithText(NAGAD_DONATE_NUMBER).assertIsDisplayed()
            composeRule.onNodeWithTag("copy_nagad_btn").performClick()
            composeRule.waitForIdle()

            val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            assertEquals(NAGAD_DONATE_NUMBER, clipboard.primaryClip?.getItemAt(0)?.text?.toString())

            composeRule.onNodeWithTag("dial_nagad_ussd_btn").performClick()
            composeRule.waitForIdle()
            val startedIntent = shadowOf(app).nextStartedActivity
            assertNotNull(startedIntent)
            assertEquals(Intent.ACTION_DIAL, startedIntent.action)
            assertEquals(Uri.parse("tel:*167%23"), startedIntent.data)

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

            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("language_about_version_footer"))
            composeRule.onNodeWithTag("language_about_version_footer").assertIsDisplayed()
        }
    }

    @Test
    fun `Settings hub shows automatic Update badge and opens matched APK release notes dialog`() {
        responseCode = 200
        responseBody = """
            {
              "tag_name": "v2.0",
              "name": "To Watch 2.0",
              "body": "Silky 120Hz gestures and zero-conflict builds.",
              "html_url": "https://github.com/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/tag/v2.0",
              "assets": [
                {
                  "name": "app-debug.apk",
                  "size": 29360128,
                  "browser_download_url": "https://github.com/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/download/v2.0/app-debug.apk"
                },
                {
                  "name": "app-release.apk",
                  "size": 10485760,
                  "browser_download_url": "https://github.com/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/download/v2.0/app-release.apk"
                }
              ]
            }
        """.trimIndent()

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("top_settings_button").performClick()
            composeRule.waitForIdle()

            // Settings hub automatically detects v2.0 and displays the Update badge
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("settings_hub_update_badge").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("settings_hub_update_badge").assertIsDisplayed()

            composeRule.onNodeWithTag("settings_lazy_column")
                .performScrollToNode(hasTestTag("settings_cat_language_about"))
            composeRule.onNodeWithTag("settings_cat_language_about_badge", useUnmergedTree = true)
                .assertIsDisplayed()
            composeRule.onNodeWithTag("settings_cat_language_about").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("updates_distribution_card"))

            composeRule.onNodeWithTag("check_updates_btn").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("update_dialog_download_btn").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithText("Update available").assertIsDisplayed()
            composeRule.onNodeWithTag("update_channel_badge").assertIsDisplayed()
            composeRule.onNodeWithText("Debug APK").assertIsDisplayed()
            composeRule.onNodeWithTag("update_release_notes_card").assertIsDisplayed()
        }
    }
}
