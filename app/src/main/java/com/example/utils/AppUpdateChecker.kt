package com.example.utils

import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(
        val latestVersion: String,
        val repoConfigured: Boolean = true,
        val checkedAtMs: Long = System.currentTimeMillis()
    ) : AppUpdateState

    data class UpdateAvailable(
        val latestVersion: String,
        val releaseName: String,
        val releaseNotes: String,
        val apkDownloadUrl: String,
        val releasePageUrl: String,
        val apkSizeBytes: Long = -1L,
        val publishedAt: String = "",
        val matchedBuildChannel: String = "Release APK"
    ) : AppUpdateState

    data class Error(
        val message: String,
        val checkedAtMs: Long = System.currentTimeMillis()
    ) : AppUpdateState
}

object AppUpdateChecker {

    private const val INTERNAL_UPDATE_REPO_SLUG = "shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-"
    private val repoSlugRegex = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val noRedirectClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    fun normalizeRepoSlug(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""
        val withoutHost = trimmed
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .trim('/')
            .removeSuffix(".git")
        val segments = withoutHost.split('/').filter { it.isNotBlank() }
        if (segments.size < 2) return ""
        val candidate = "${segments[0]}/${segments[1]}"
        return if (repoSlugRegex.matches(candidate)) candidate else ""
    }

    fun parseVersionParts(rawVersion: String): List<Int> {
        val cleaned = rawVersion.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split('.')
            .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    }

    fun isRemoteVersionNewer(installedVersion: String, remoteVersion: String): Boolean {
        val local = parseVersionParts(installedVersion)
        val remote = parseVersionParts(remoteVersion)
        if (remote.isEmpty()) return false
        val maxLen = maxOf(local.size, remote.size)
        for (i in 0 until maxLen) {
            val l = local.getOrElse(i) { 0 }
            val r = remote.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }

    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    fun formatCheckedTime(checkedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val elapsedMs = (nowMs - checkedAtMs).coerceAtLeast(0L)
        return when {
            elapsedMs < 60_000L -> "Just now"
            elapsedMs < 3_600_000L -> "${elapsedMs / 60_000L}m ago"
            else -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(checkedAtMs))
        }
    }

    internal data class ApkAssetInfo(
        val name: String,
        val downloadUrl: String,
        val sizeBytes: Long
    )

    private fun selectMatchingAsset(
        apkAssets: List<ApkAssetInfo>,
        preferDebugAsset: Boolean
    ): ApkAssetInfo? {
        if (apkAssets.isEmpty()) return null
        return if (preferDebugAsset) {
            apkAssets.firstOrNull { it.name.contains("debug") }
                ?: apkAssets.firstOrNull()
        } else {
            apkAssets.firstOrNull { it.name.contains("release") }
                ?: apkAssets.firstOrNull { !it.name.contains("debug") }
                ?: apkAssets.firstOrNull()
        }
    }

    private fun parseHumanSizeToBytes(rawNumber: String, rawUnit: String): Long {
        val value = rawNumber.toDoubleOrNull() ?: return -1L
        return when (rawUnit.uppercase(Locale.US)) {
            "GB" -> (value * 1024.0 * 1024.0 * 1024.0).toLong()
            "MB" -> (value * 1024.0 * 1024.0).toLong()
            "KB" -> (value * 1024.0).toLong()
            "BYTES", "B" -> value.toLong()
            else -> -1L
        }
    }

    internal fun parseExpandedAssetsHtml(
        htmlBody: String,
        baseWebUrl: String
    ): List<ApkAssetInfo> {
        val results = mutableListOf<ApkAssetInfo>()
        val anchorRegex = Regex("""href\s*=\s*["']([^"']*?/releases/download/[^"']+?\.apk)["']""", RegexOption.IGNORE_CASE)
        val sizeRegex = Regex("""(\d+(?:\.\d+)?)\s*(GB|MB|KB|Bytes)\b""", RegexOption.IGNORE_CASE)

        val base = baseWebUrl.trimEnd('/')
        val matches = anchorRegex.findAll(htmlBody).toList()
        matches.forEachIndexed { index, match ->
            val rawHref = match.groupValues[1].trim()
            val fullUrl = when {
                rawHref.startsWith("http://") || rawHref.startsWith("https://") -> rawHref
                rawHref.startsWith("/") -> "$base$rawHref"
                else -> "$base/$rawHref"
            }
            val fileName = rawHref.substringAfterLast('/').substringBefore('?').lowercase(Locale.US)
            // Look ahead in the same <li> asset block (up to next anchor or 600 chars) for the file size
            val endWindow = if (index + 1 < matches.size) {
                minOf(matches[index + 1].range.first, match.range.last + 600)
            } else {
                minOf(htmlBody.length, match.range.last + 600)
            }
            val window = htmlBody.substring(match.range.last, endWindow)
            val sizeMatch = sizeRegex.find(window)
            val sizeBytes = if (sizeMatch != null) {
                parseHumanSizeToBytes(sizeMatch.groupValues[1], sizeMatch.groupValues[2])
            } else {
                -1L
            }
            results += ApkAssetInfo(name = fileName, downloadUrl = fullUrl, sizeBytes = sizeBytes)
        }
        return results.distinctBy { it.downloadUrl }
    }

    internal data class AtomReleaseSummary(
        val title: String,
        val notes: String
    )

    internal fun parseAtomReleaseSummary(atomXml: String): AtomReleaseSummary? {
        val entryMatch = Regex("""<entry>([\s\S]*?)</entry>""", RegexOption.IGNORE_CASE).find(atomXml)
            ?: return null
        val entryBody = entryMatch.groupValues[1]
        val rawTitle = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
            .find(entryBody)?.groupValues?.get(1).orEmpty().trim()
        val rawContent = Regex("""<content[^>]*>([\s\S]*?)</content>""", RegexOption.IGNORE_CASE)
            .find(entryBody)?.groupValues?.get(1).orEmpty().trim()

        val cleanTitle = decodeHtmlEntities(rawTitle).trim()
        val unescapedHtml = decodeHtmlEntities(rawContent)
        val formattedNotes = unescapedHtml
            .replace(Regex("""<li[^>]*>""", RegexOption.IGNORE_CASE), "\n• ")
            .replace(Regex("""<br\s*/?>|</p>|</div>|</h[1-6]>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")

        return AtomReleaseSummary(title = cleanTitle, notes = formattedNotes)
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
    }

    fun parseGitHubReleaseJson(
        jsonBody: String,
        installedVersion: String,
        preferDebugAsset: Boolean = false
    ): AppUpdateState {
        return runCatching {
            val root = JSONObject(jsonBody)
            val tagName = root.optString("tag_name").trim().ifEmpty {
                root.optString("name").trim()
            }
            val normalizedVersion = tagName.removePrefix("v").removePrefix("V").ifEmpty { installedVersion }
            val releaseName = root.optString("name").trim().ifEmpty { "Version $normalizedVersion" }
            val releaseNotes = root.optString("body").trim()
            val htmlUrl = root.optString("html_url").trim()
            val publishedAt = root.optString("published_at").trim()

            val apkAssets = mutableListOf<ApkAssetInfo>()
            val assets = root.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").lowercase(Locale.US)
                    val downloadUrl = asset.optString("browser_download_url").trim()
                    val size = asset.optLong("size", -1L)
                    if (downloadUrl.isNotEmpty() && name.endsWith(".apk")) {
                        apkAssets += ApkAssetInfo(name = name, downloadUrl = downloadUrl, sizeBytes = size)
                    }
                }
            }

            val selectedAsset = selectMatchingAsset(apkAssets, preferDebugAsset)
            val resolvedDownloadUrl = selectedAsset?.downloadUrl ?: htmlUrl
            val resolvedChannel = when {
                selectedAsset != null && selectedAsset.name.contains("debug") -> "Debug APK"
                selectedAsset != null && selectedAsset.name.contains("release") -> "Release APK"
                preferDebugAsset -> "Debug APK"
                else -> "Release APK"
            }

            if (isRemoteVersionNewer(installedVersion, normalizedVersion) && resolvedDownloadUrl.isNotEmpty()) {
                AppUpdateState.UpdateAvailable(
                    latestVersion = normalizedVersion,
                    releaseName = releaseName,
                    releaseNotes = releaseNotes,
                    apkDownloadUrl = resolvedDownloadUrl,
                    releasePageUrl = htmlUrl.ifEmpty { resolvedDownloadUrl },
                    apkSizeBytes = selectedAsset?.sizeBytes ?: -1L,
                    publishedAt = publishedAt,
                    matchedBuildChannel = resolvedChannel
                )
            } else {
                AppUpdateState.UpToDate(
                    latestVersion = normalizedVersion,
                    repoConfigured = true
                )
            }
        }.getOrElse {
            AppUpdateState.Error(
                message = "Unable to read update information right now."
            )
        }
    }

    @VisibleForTesting
    internal var webBaseUrl: String = "https://github.com"

    @VisibleForTesting
    internal var apiBaseUrl: String = "https://api.github.com"

    private fun extractTagFromLocationOrBody(location: String?, body: String): String {
        if (!location.isNullOrBlank() && location.contains("/releases/tag/")) {
            val raw = location.substringAfterLast("/releases/tag/")
                .substringBefore('?')
                .substringBefore('#')
                .trim('/')
            return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        }
        val htmlTag = Regex("""/releases/tag/([^"'/?#<>\s]+)""").find(body)?.groupValues?.get(1).orEmpty()
        return if (htmlTag.isNotEmpty()) {
            runCatching { URLDecoder.decode(htmlTag, "UTF-8") }.getOrDefault(htmlTag)
        } else {
            ""
        }
    }

    private fun checkViaGitHubWeb(
        repoSlug: String,
        installedVersion: String,
        preferDebugAsset: Boolean
    ): AppUpdateState? {
        val base = webBaseUrl.trimEnd('/')
        val latestUrl = "$base/$repoSlug/releases/latest"
        val latestRequest = Request.Builder()
            .url(latestUrl)
            .header("User-Agent", "Mozilla/5.0 (Android; Mobile) ToWatch/$installedVersion")
            .header("Accept", "text/html,application/xhtml+xml")
            .get()
            .build()

        val tag = noRedirectClient.newCall(latestRequest).execute().use { response ->
            when (response.code) {
                in 300..399 -> {
                    val location = response.header("Location")
                    extractTagFromLocationOrBody(location, "")
                }
                200 -> {
                    val body = response.body?.string().orEmpty()
                    extractTagFromLocationOrBody(null, body).ifEmpty {
                        // Public repo has releases page open with no releases published yet
                        return AppUpdateState.UpToDate(
                            latestVersion = installedVersion,
                            repoConfigured = true
                        )
                    }
                }
                404 -> {
                    // Repo has no published release tag yet (or is private): report UpToDate cleanly
                    return AppUpdateState.UpToDate(
                        latestVersion = installedVersion,
                        repoConfigured = true
                    )
                }
                else -> return null
            }
        }

        if (tag.isEmpty()) return null

        val normalizedVersion = tag.removePrefix("v").removePrefix("V").ifEmpty { installedVersion }
        val releasePageUrl = "$base/$repoSlug/releases/tag/$tag"
        if (!isRemoteVersionNewer(installedVersion, normalizedVersion)) {
            return AppUpdateState.UpToDate(
                latestVersion = normalizedVersion,
                repoConfigured = true
            )
        }

        val encodedTag = runCatching { URLEncoder.encode(tag, "UTF-8").replace("+", "%20") }.getOrDefault(tag)
        val expandedAssetsUrl = "$base/$repoSlug/releases/expanded_assets/$encodedTag"
        val assetsRequest = Request.Builder()
            .url(expandedAssetsUrl)
            .header("User-Agent", "Mozilla/5.0 (Android; Mobile) ToWatch/$installedVersion")
            .header("Accept", "text/html")
            .get()
            .build()

        val apkAssets = runCatching {
            httpClient.newCall(assetsRequest).execute().use { resp ->
                if (resp.isSuccessful) {
                    parseExpandedAssetsHtml(resp.body?.string().orEmpty(), base)
                } else {
                    emptyList()
                }
            }
        }.getOrDefault(emptyList())

        val selectedAsset = selectMatchingAsset(apkAssets, preferDebugAsset)
        val resolvedDownloadUrl = selectedAsset?.downloadUrl ?: releasePageUrl
        val resolvedChannel = when {
            selectedAsset != null && selectedAsset.name.contains("debug") -> "Debug APK"
            selectedAsset != null && selectedAsset.name.contains("release") -> "Release APK"
            preferDebugAsset -> "Debug APK"
            else -> "Release APK"
        }

        val atomSummary = runCatching {
            val atomRequest = Request.Builder()
                .url("$base/$repoSlug/releases.atom")
                .header("User-Agent", "Mozilla/5.0 (Android; Mobile) ToWatch/$installedVersion")
                .header("Accept", "application/atom+xml,application/xml,text/xml")
                .get()
                .build()
            httpClient.newCall(atomRequest).execute().use { resp ->
                if (resp.isSuccessful) {
                    parseAtomReleaseSummary(resp.body?.string().orEmpty())
                } else {
                    null
                }
            }
        }.getOrNull()

        return AppUpdateState.UpdateAvailable(
            latestVersion = normalizedVersion,
            releaseName = atomSummary?.title?.takeIf { it.isNotBlank() } ?: "Version $normalizedVersion",
            releaseNotes = atomSummary?.notes.orEmpty(),
            apkDownloadUrl = resolvedDownloadUrl,
            releasePageUrl = releasePageUrl,
            apkSizeBytes = selectedAsset?.sizeBytes ?: -1L,
            matchedBuildChannel = resolvedChannel
        )
    }

    private fun checkViaGitHubApi(
        repoSlug: String,
        installedVersion: String,
        preferDebugAsset: Boolean
    ): AppUpdateState {
        val url = "${apiBaseUrl.trimEnd('/')}/repos/$repoSlug/releases/latest"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "ToWatch-Android/$installedVersion")
            .get()
            .build()

        return httpClient.newCall(request).execute().use { response ->
            when (response.code) {
                in 200..299 -> {
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) {
                        AppUpdateState.Error("Received an empty response from the update server.")
                    } else {
                        parseGitHubReleaseJson(
                            jsonBody = body,
                            installedVersion = installedVersion,
                            preferDebugAsset = preferDebugAsset
                        )
                    }
                }
                404 -> AppUpdateState.UpToDate(
                    latestVersion = installedVersion,
                    repoConfigured = true
                )
                403, 429 -> AppUpdateState.Error(
                    message = "Update server is temporarily busy. Please try again in a few minutes."
                )
                else -> AppUpdateState.Error(
                    message = "Unable to check for updates right now (HTTP ${response.code})."
                )
            }
        }
    }

    suspend fun checkGitHubRelease(
        rawRepoSlug: String = INTERNAL_UPDATE_REPO_SLUG,
        installedVersion: String,
        preferDebugAsset: Boolean = false
    ): AppUpdateState = withContext(Dispatchers.IO) {
        val repoSlug = normalizeRepoSlug(rawRepoSlug).ifEmpty { INTERNAL_UPDATE_REPO_SLUG }

        runCatching {
            // Primary rate-limit-free GitHub Web check eliminates mobile-carrier API 403 rate limits
            checkViaGitHubWeb(
                repoSlug = repoSlug,
                installedVersion = installedVersion,
                preferDebugAsset = preferDebugAsset
            ) ?: checkViaGitHubApi(
                repoSlug = repoSlug,
                installedVersion = installedVersion,
                preferDebugAsset = preferDebugAsset
            )
        }.getOrElse {
            AppUpdateState.Error(
                message = "Unable to reach the update server. Check your internet connection."
            )
        }
    }
}
