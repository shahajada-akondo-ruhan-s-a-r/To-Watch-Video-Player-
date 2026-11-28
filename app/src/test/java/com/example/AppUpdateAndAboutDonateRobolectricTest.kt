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
    private var webMode: String = "404"
    private var apiResponseCode: Int = 403
    private var apiResponseBody: String = "{}"

    @Before
    fun setUp() {
        requestedPaths.clear()
        webMode = "404"
        apiResponseCode = 403
        apiResponseBody = "{}"

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                val path = exchange.requestURI.path
                requestedPaths.add(path)

                if (path.startsWith("/repos/")) {
                    val bytes = apiResponseBody.toByteArray(Charsets.UTF_8)
                    exchange.responseHeaders.add("Content-Type", "application/json")
                    exchange.sendResponseHeaders(apiResponseCode, if (apiResponseCode == 404) -1L else bytes.size.toLong())
                    if (apiResponseCode != 404) {
                        exchange.responseBody.use { it.write(bytes) }
                    } else {
                        exchange.responseBody.close()
                    }
                    return@createContext
                }

                when {
                    path.endsWith("/releases/latest") -> {
                        when (webMode) {
                            "update_v2" -> {
                                exchange.responseHeaders.add(
                                    "Location",
                                    "http://127.0.0.1:${address.port}/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/tag/v2.0"
                                )
                                exchange.sendResponseHeaders(302, -1L)
                                exchange.responseBody.close()
                            }
                            "error_500" -> {
                                exchange.sendResponseHeaders(500, -1L)
                                exchange.responseBody.close()
                            }
                            else -> {
                                exchange.sendResponseHeaders(404, -1L)
                                exchange.responseBody.close()
                            }
                        }
                    }

                    path.contains("/releases/expanded_assets/") -> {
                        val html = """
                            <ul>
                              <li>
                                <a href="/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/download/v2.0/app-debug.apk">app-debug.apk</a>
                                <span>28.0 MB</span>
                              </li>
                              <li>
                                <a href="/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/download/v2.0/app-release.apk">app-release.apk</a>
                                <span>7.0 MB</span>
                              </li>
                            </ul>
                        """.trimIndent().toByteArray(Charsets.UTF_8)
                        exchange.responseHeaders.add("Content-Type", "text/html")
                        exchange.sendResponseHeaders(200, html.size.toLong())
                        exchange.responseBody.use { it.write(html) }
                    }

                    path.endsWith("/releases.atom") -> {
                        val xml = """
                            <?xml version="1.0" encoding="UTF-8"?>
                            <feed xmlns="http://www.w3.org/2005/Atom">
                              <entry>
                                <title>To Watch 2.0</title>
                                <content type="html">&lt;ul&gt;&lt;li&gt;Rate-limit-free updater&lt;/li&gt;&lt;li&gt;Zero-conflict builds&lt;/li&gt;&lt;/ul&gt;</content>
                              </entry>
                            </feed>
                        """.trimIndent().toByteArray(Charsets.UTF_8)
                        exchange.responseHeaders.add("Content-Type", "application/atom+xml")
                        exchange.sendResponseHeaders(200, xml.size.toLong())
                        exchange.responseBody.use { it.write(xml) }
                    }

                    else -> {
                        exchange.sendResponseHeaders(404, -1L)
                        exchange.responseBody.close()
                    }
                }
            }
            start()
        }
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        AppUpdateChecker.webBaseUrl = baseUrl
        AppUpdateChecker.apiBaseUrl = baseUrl
    }

    @After
    fun tearDown() {
        AppUpdateChecker.webBaseUrl = "https://github.com"
        AppUpdateChecker.apiBaseUrl = "https://api.github.com"
        server.stop(0)
    }

    @Test
    fun `AppUpdateChecker uses rate-limit-free web release flow, matches Debug vs Release APKs, and bypasses API 403`() = runBlocking {
        assertEquals("Just now", AppUpdateChecker.formatCheckedTime(1_000_000L, nowMs = 1_010_000L))
        assertEquals("5m ago", AppUpdateChecker.formatCheckedTime(1_000_000L, nowMs = 1_300_000L))

        assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.7", "1.8"))
        assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.7", "1.7.0"))

        // Even when API endpoint returns 403 rate limit, Web pipeline handles 404 cleanly without hitting API
        webMode = "404"
        apiResponseCode = 403
        val upToDateState = AppUpdateChecker.checkGitHubRelease(installedVersion = "1.7")
        assertTrue(upToDateState is AppUpdateState.UpToDate)
        assertTrue(
            requestedPaths.contains("/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/latest")
        )
        assertFalse(requestedPaths.any { it.startsWith("/repos/") })

        // Web redirect + expanded_assets + Atom notes detects v2.0 even with API 403
        webMode = "update_v2"
        val debugUpdate = AppUpdateChecker.checkGitHubRelease(
            installedVersion = "1.7",
            preferDebugAsset = true
        ) as AppUpdateState.UpdateAvailable
        assertEquals("2.0", debugUpdate.latestVersion)
        assertEquals("To Watch 2.0", debugUpdate.releaseName)
        assertEquals("Debug APK", debugUpdate.matchedBuildChannel)
        assertTrue(debugUpdate.apkDownloadUrl.endsWith("app-debug.apk"))
        assertTrue(debugUpdate.releaseNotes.contains("Rate-limit-free updater"))
        assertEquals("28.0 MB", AppUpdateChecker.formatByteSize(debugUpdate.apkSizeBytes))

        val releaseUpdate = AppUpdateChecker.checkGitHubRelease(
            installedVersion = "1.7",
            preferDebugAsset = false
        ) as AppUpdateState.UpdateAvailable
        assertEquals("Release APK", releaseUpdate.matchedBuildChannel)
        assertTrue(releaseUpdate.apkDownloadUrl.endsWith("app-release.apk"))
        assertEquals("7.0 MB", AppUpdateChecker.formatByteSize(releaseUpdate.apkSizeBytes))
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

            // Simulate transient error on both web and API -> verify Retry button recovers cleanly
            webMode = "error_500"
            apiResponseCode = 500
            composeRule.onNodeWithTag("check_updates_btn").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("update_dialog_retry_btn").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Unable to check updates").assertIsDisplayed()

            // Switch web back to 404 (clean UpToDate) and tap Retry inside the dialog
            webMode = "404"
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
    fun `Settings hub shows automatic Update badge via web check and opens matched APK release notes dialog`() {
        webMode = "update_v2"
        apiResponseCode = 403 // Even if API returns 403 rate limit, web check succeeds cleanly!

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("top_settings_button").performClick()
            composeRule.waitForIdle()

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
            composeRule.onNodeWithText("• Rate-limit-free updater", substring = true).assertIsDisplayed()
        }
    }
}
