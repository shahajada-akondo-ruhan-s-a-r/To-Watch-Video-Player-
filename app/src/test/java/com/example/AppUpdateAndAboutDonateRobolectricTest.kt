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
import com.example.utils.ApkUpdateInstaller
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
import java.io.File
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ToWatchApplication::class)
class AppUpdateAndAboutDonateRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var server: HttpServer
    private var requestedPaths = mutableListOf<String>()
    private var webMode: String = "empty_releases"
    private var apiResponseCode: Int = 403
    private var apiResponseBody: String = "[]"

    @Before
    fun setUp() {
        requestedPaths.clear()
        webMode = "empty_releases"
        apiResponseCode = 403
        apiResponseBody = "[]"
        ApkUpdateInstaller.archiveVerifierOverride = null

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
                    path.endsWith("/releases.atom") -> {
                        val xml = when (webMode) {
                            "update_v2" -> """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <feed xmlns="http://www.w3.org/2005/Atom">
                                  <entry>
                                    <id>tag:github.com,2008:Repository/1/v2.0</id>
                                    <link rel="alternate" type="text/html" href="/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/tag/v2.0"/>
                                    <title>To Watch 2.0</title>
                                    <updated>2026-11-29T00:00:00Z</updated>
                                    <content type="html">&lt;ul&gt;&lt;li&gt;Rate-limit-free updater&lt;/li&gt;&lt;li&gt;In-app APK installer&lt;/li&gt;&lt;/ul&gt;</content>
                                  </entry>
                                </feed>
                            """.trimIndent()
                            "pre_release_0_0_2" -> """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <feed xmlns="http://www.w3.org/2005/Atom">
                                  <entry>
                                    <id>tag:github.com,2008:Repository/1/v0.0.2-beta</id>
                                    <link rel="alternate" type="text/html" href="/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/tag/v0.0.2-beta"/>
                                    <title>To Watch 0.0.2 Beta</title>
                                    <updated>2026-11-29T00:00:00Z</updated>
                                    <content type="html">&lt;p&gt;Pre-release channel test&lt;/p&gt;</content>
                                  </entry>
                                  <entry>
                                    <id>tag:github.com,2008:Repository/1/v0.0.1</id>
                                    <link rel="alternate" type="text/html" href="/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/tag/v0.0.1"/>
                                    <title>To Watch 0.0.1</title>
                                    <updated>2026-11-28T00:00:00Z</updated>
                                    <content type="html">&lt;p&gt;Initial release&lt;/p&gt;</content>
                                  </entry>
                                </feed>
                            """.trimIndent()
                            "up_to_date_installed" -> """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <feed xmlns="http://www.w3.org/2005/Atom">
                                  <entry>
                                    <id>tag:github.com,2008:Repository/1/v${BuildConfig.VERSION_NAME}</id>
                                    <link rel="alternate" type="text/html" href="/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/tag/v${BuildConfig.VERSION_NAME}"/>
                                    <title>To Watch ${BuildConfig.VERSION_NAME}</title>
                                    <updated>2026-11-29T00:00:00Z</updated>
                                    <content type="html">&lt;p&gt;Current release&lt;/p&gt;</content>
                                  </entry>
                                </feed>
                            """.trimIndent()
                            "error_500" -> {
                                exchange.sendResponseHeaders(500, -1L)
                                exchange.responseBody.close()
                                return@createContext
                            }
                            "404" -> {
                                exchange.sendResponseHeaders(404, -1L)
                                exchange.responseBody.close()
                                return@createContext
                            }
                            else -> """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <feed xmlns="http://www.w3.org/2005/Atom"></feed>
                            """.trimIndent()
                        }
                        val bytes = xml.toByteArray(Charsets.UTF_8)
                        exchange.responseHeaders.add("Content-Type", "application/atom+xml")
                        exchange.sendResponseHeaders(200, bytes.size.toLong())
                        exchange.responseBody.use { it.write(bytes) }
                    }

                    path.endsWith("/releases") -> {
                        when (webMode) {
                            "error_500" -> {
                                exchange.sendResponseHeaders(500, -1L)
                                exchange.responseBody.close()
                            }
                            "404" -> {
                                exchange.sendResponseHeaders(404, -1L)
                                exchange.responseBody.close()
                            }
                            else -> {
                                val html = "<html><body>There aren't any releases here</body></html>".toByteArray(Charsets.UTF_8)
                                exchange.responseHeaders.add("Content-Type", "text/html")
                                exchange.sendResponseHeaders(200, html.size.toLong())
                                exchange.responseBody.use { it.write(html) }
                            }
                        }
                    }

                    path.endsWith("/releases/latest") -> {
                        when (webMode) {
                            "error_500" -> {
                                exchange.sendResponseHeaders(500, -1L)
                                exchange.responseBody.close()
                            }
                            "404" -> {
                                exchange.sendResponseHeaders(404, -1L)
                                exchange.responseBody.close()
                            }
                            else -> {
                                val html = "<html><body>No latest release</body></html>".toByteArray(Charsets.UTF_8)
                                exchange.responseHeaders.add("Content-Type", "text/html")
                                exchange.sendResponseHeaders(200, html.size.toLong())
                                exchange.responseBody.use { it.write(html) }
                            }
                        }
                    }

                    path.contains("/releases/expanded_assets/") -> {
                        val tag = path.substringAfterLast("/releases/expanded_assets/")
                        val html = """
                            <ul>
                              <li>
                                <a href="/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/download/$tag/app-debug.apk">app-debug.apk</a>
                                <span>28.0 MB</span>
                              </li>
                              <li>
                                <a href="/shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-/releases/download/$tag/app-release.apk">app-release.apk</a>
                                <span>7.0 MB</span>
                              </li>
                            </ul>
                        """.trimIndent().toByteArray(Charsets.UTF_8)
                        exchange.responseHeaders.add("Content-Type", "text/html")
                        exchange.sendResponseHeaders(200, html.size.toLong())
                        exchange.responseBody.use { it.write(html) }
                    }

                    path.contains("/releases/download/") && path.endsWith(".apk") -> {
                        // Valid ZIP local file header magic bytes + padded payload
                        val payload = ByteArray(2048) { 0x11 }
                        payload[0] = 0x50 // 'P'
                        payload[1] = 0x4B // 'K'
                        payload[2] = 0x03
                        payload[3] = 0x04
                        exchange.responseHeaders.add("Content-Type", "application/vnd.android.package-archive")
                        exchange.sendResponseHeaders(200, payload.size.toLong())
                        exchange.responseBody.use { it.write(payload) }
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
        ApkUpdateInstaller.archiveVerifierOverride = null
        server.stop(0)
    }

    @Test
    fun `AppUpdateChecker checks all releases including pre-releases, reports NoReleases cleanly, and compares versions accurately`() = runBlocking {
        assertTrue(BuildConfig.VERSION_NAME.matches(Regex("\\d+\\.\\d+\\.\\d+")))
        assertTrue(BuildConfig.VERSION_CODE >= 2)

        assertEquals("Just now", AppUpdateChecker.formatCheckedTime(1_000_000L, nowMs = 1_010_000L))
        assertEquals("5m ago", AppUpdateChecker.formatCheckedTime(1_000_000L, nowMs = 1_300_000L))

        assertTrue(AppUpdateChecker.isRemoteVersionNewer("0.0.1", "0.0.2-beta"))
        assertTrue(AppUpdateChecker.isRemoteVersionNewer("0.0.2-beta", "0.0.2"))
        assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.7", "1.8"))
        assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.7", "1.7.0"))

        // 1. Empty releases feed reports NoReleases cleanly instead of fake UpToDate
        webMode = "empty_releases"
        apiResponseCode = 403
        val emptyState = AppUpdateChecker.checkGitHubRelease(installedVersion = BuildConfig.VERSION_NAME)
        assertTrue(emptyState is AppUpdateState.NoReleases)
        assertFalse(requestedPaths.any { it.startsWith("/repos/") })

        // 2. Same published release version reports UpToDate genuinely
        webMode = "up_to_date_installed"
        val upToDateState = AppUpdateChecker.checkGitHubRelease(installedVersion = BuildConfig.VERSION_NAME)
        assertTrue(upToDateState is AppUpdateState.UpToDate)

        // 3. Pre-release v0.0.2-beta is detected via all-releases Atom feed even when /releases/latest is absent
        webMode = "pre_release_0_0_2"
        val preRelease = AppUpdateChecker.checkGitHubRelease(
            installedVersion = "0.0.1",
            preferDebugAsset = true
        ) as AppUpdateState.UpdateAvailable
        assertEquals("0.0.2-beta", preRelease.latestVersion)
        assertTrue(preRelease.isPreRelease)
        assertTrue(preRelease.hasDirectApkAsset)
        assertTrue(preRelease.apkDownloadUrl.endsWith("app-debug.apk"))

        // 4. Web 404 falls back to API /repos/.../releases; API 404 reports Error honestly
        webMode = "404"
        apiResponseCode = 404
        val notFoundError = AppUpdateChecker.checkGitHubRelease(installedVersion = "0.0.1")
        assertTrue(notFoundError is AppUpdateState.Error)

        // 5. v2.0 matches Debug vs Release APKs cleanly
        webMode = "update_v2"
        val debugUpdate = AppUpdateChecker.checkGitHubRelease(
            installedVersion = "0.0.1",
            preferDebugAsset = true
        ) as AppUpdateState.UpdateAvailable
        assertEquals("2.0", debugUpdate.latestVersion)
        assertEquals("To Watch 2.0", debugUpdate.releaseName)
        assertEquals("Debug APK", debugUpdate.matchedBuildChannel)
        assertTrue(debugUpdate.apkDownloadUrl.endsWith("app-debug.apk"))
        assertTrue(debugUpdate.releaseNotes.contains("In-app APK installer"))
        assertEquals("28.0 MB", AppUpdateChecker.formatByteSize(debugUpdate.apkSizeBytes))

        val releaseUpdate = AppUpdateChecker.checkGitHubRelease(
            installedVersion = "0.0.1",
            preferDebugAsset = false
        ) as AppUpdateState.UpdateAvailable
        assertEquals("Release APK", releaseUpdate.matchedBuildChannel)
        assertTrue(releaseUpdate.apkDownloadUrl.endsWith("app-release.apk"))
        assertEquals("7.0 MB", AppUpdateChecker.formatByteSize(releaseUpdate.apkSizeBytes))
    }

    @Test
    fun `Language and About shows current version and build, NoReleases status, Retry recovery, and Nagad card`() {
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

            // Verify current VERSION_NAME (Build VERSION_CODE) and hidden repo details
            composeRule.onNodeWithTag("language_about_lazy_column")
                .performScrollToNode(hasTestTag("updates_distribution_card"))
            composeRule.onNodeWithTag("updates_distribution_card").assertIsDisplayed()
            composeRule.onNodeWithText("${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
                .assertIsDisplayed()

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

            // Wait for silent auto-check to report No releases published honestly
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithText("No releases published").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("updates_last_checked_text").assertIsDisplayed()

            // Simulate transient 500 error -> verify Retry recovers into UpToDate when release exists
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

            webMode = "up_to_date_installed"
            composeRule.onNodeWithTag("update_dialog_retry_btn").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithText("You're up to date").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("update_dialog_close_btn").performClick()
            composeRule.waitForIdle()

            // Verify Nagad active card & USSD dial shortcut remain intact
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
                .performScrollToNode(hasTestTag("language_about_version_footer"))
            composeRule.onNodeWithTag("language_about_version_footer").assertIsDisplayed()
        }
    }

    @Test
    fun `In-app APK update downloads, verifies package, and prepares or launches Android installer`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        webMode = "update_v2"
        apiResponseCode = 403
        ApkUpdateInstaller.archiveVerifierOverride = { _, file ->
            if (file.length() >= 1024L) {
                ApkUpdateInstaller.VerificationResult.Valid
            } else {
                ApkUpdateInstaller.VerificationResult.Invalid("Too small")
            }
        }
        File(app.cacheDir, "updates").deleteRecursively()

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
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
            composeRule.onNodeWithText("• In-app APK installer", substring = true).assertIsDisplayed()

            // Start in-app APK download -> transitions cleanly to ReadyToInstall
            composeRule.onNodeWithTag("update_dialog_download_btn").performClick()
            composeRule.waitForIdle()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                Thread.sleep(25L)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("update_dialog_install_btn").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("update_result_dialog_title").assertIsDisplayed()
            composeRule.onNodeWithText("Verified APK v2.0").assertIsDisplayed()
            var vmStateDesc = "unknown"
            var vmCacheDir = "unknown"
            scenario.onActivity { act ->
                val vm = androidx.lifecycle.ViewModelProvider(act)[com.example.viewmodel.ToWatchViewModel::class.java]
                vmStateDesc = vm.updateState.value.toString()
                vmCacheDir = vm.getApplication<Application>().cacheDir.absolutePath
            }
            val cachedApk = File(app.cacheDir, "updates/ToWatch-v2.0.apk")
            val updatesListing = File(app.cacheDir, "updates").listFiles()?.map { "${it.name}:${it.length()}" }
            assertTrue(
                "Expected ${cachedApk.absolutePath} to exist; appCache=${app.cacheDir.absolutePath}, vmCache=$vmCacheDir, listing=$updatesListing, vmState=$vmStateDesc",
                cachedApk.exists()
            )
        }
    }
}
