package com.example.utils

import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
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

    data class NoReleases(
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
        val matchedBuildChannel: String = "Release APK",
        val isPreRelease: Boolean = false,
        val hasDirectApkAsset: Boolean = true
    ) : AppUpdateState

    data class Downloading(
        val update: UpdateAvailable,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : AppUpdateState

    data class ReadyToInstall(
        val update: UpdateAvailable,
        val apkFilePath: String,
        val fileSizeBytes: Long
    ) : AppUpdateState

    data class Error(
        val message: String,
        val failedUpdate: UpdateAvailable? = null,
        val checkedAtMs: Long = System.currentTimeMillis()
    ) : AppUpdateState
}

object AppUpdateChecker {

    private const val INTERNAL_UPDATE_REPO_SLUG = "shahajada-akondo-ruhan-s-a-r/To-Watch-Video-Player-"
    private val repoSlugRegex = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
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

    private data class ParsedVersion(
        val numericParts: List<Int>,
        val preRelease: String
    )

    fun parseVersionParts(rawVersion: String): List<Int> {
        return parseVersionInternal(rawVersion).numericParts
    }

    private fun parseVersionInternal(rawVersion: String): ParsedVersion {
        val stripped = rawVersion.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('+')
            .trim()
        if (stripped.isEmpty()) return ParsedVersion(emptyList(), "")
        val core = stripped.substringBefore('-').trim()
        val preRelease = if ('-' in stripped) stripped.substringAfter('-').trim() else ""
        val parts = if (core.isEmpty()) {
            emptyList()
        } else {
            core.split('.').map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        }
        return ParsedVersion(numericParts = parts, preRelease = preRelease)
    }

    fun compareVersions(versionA: String, versionB: String): Int {
        val a = parseVersionInternal(versionA)
        val b = parseVersionInternal(versionB)
        if (a.numericParts.isEmpty() && b.numericParts.isEmpty()) return 0
        if (a.numericParts.isEmpty()) return -1
        if (b.numericParts.isEmpty()) return 1

        val maxLen = maxOf(a.numericParts.size, b.numericParts.size)
        for (i in 0 until maxLen) {
            val av = a.numericParts.getOrElse(i) { 0 }
            val bv = b.numericParts.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }

        // Stable release beats pre-release when numeric segments match
        if (a.preRelease.isEmpty() && b.preRelease.isEmpty()) return 0
        if (a.preRelease.isEmpty()) return 1
        if (b.preRelease.isEmpty()) return -1
        return a.preRelease.compareTo(b.preRelease, ignoreCase = true)
    }

    fun isRemoteVersionNewer(installedVersion: String, remoteVersion: String): Boolean {
        val remoteParsed = parseVersionInternal(remoteVersion)
        if (remoteParsed.numericParts.isEmpty()) return false
        return compareVersions(remoteVersion, installedVersion) > 0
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
        val tag: String,
        val title: String,
        val notes: String,
        val updatedAt: String
    )

    internal fun parseAtomReleaseEntries(atomXml: String): List<AtomReleaseSummary> {
        val entryRegex = Regex("""<entry>([\s\S]*?)</entry>""", RegexOption.IGNORE_CASE)
        return entryRegex.findAll(atomXml).mapNotNull { match ->
            val entryBody = match.groupValues[1]
            val rawTitle = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
                .find(entryBody)?.groupValues?.get(1).orEmpty().trim()
            val rawContent = Regex("""<content[^>]*>([\s\S]*?)</content>""", RegexOption.IGNORE_CASE)
                .find(entryBody)?.groupValues?.get(1).orEmpty().trim()
            val updatedAt = Regex("""<updated[^>]*>([\s\S]*?)</updated>""", RegexOption.IGNORE_CASE)
                .find(entryBody)?.groupValues?.get(1).orEmpty().trim()
            val hrefTag = Regex("""/releases/tag/([^"'/?#<>\s]+)""")
                .find(entryBody)?.groupValues?.get(1).orEmpty()
            val idTag = Regex("""<id[^>]*>[^<]*/([^/<]+)</id>""", RegexOption.IGNORE_CASE)
                .find(entryBody)?.groupValues?.get(1).orEmpty()

            val resolvedTag = decodeTagSegment(hrefTag.ifEmpty { idTag })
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

            if (resolvedTag.isEmpty() && cleanTitle.isEmpty()) {
                null
            } else {
                AtomReleaseSummary(
                    tag = resolvedTag,
                    title = cleanTitle,
                    notes = formattedNotes,
                    updatedAt = updatedAt
                )
            }
        }.toList()
    }

    internal fun parseAtomReleaseSummary(atomXml: String): AtomReleaseSummary? {
        return parseAtomReleaseEntries(atomXml).firstOrNull()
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

    private fun decodeTagSegment(raw: String): String {
        val cleaned = raw.trim().trim('/')
        if (cleaned.isEmpty()) return ""
        return runCatching { URLDecoder.decode(cleaned, "UTF-8") }.getOrDefault(cleaned)
    }

    private fun extractAllTagsFromHtml(body: String): List<String> {
        return Regex("""/releases/tag/([^"'/?#<>\s]+)""")
            .findAll(body)
            .mapNotNull { match ->
                val tag = decodeTagSegment(match.groupValues[1])
                tag.takeIf { it.isNotEmpty() && parseVersionParts(it).isNotEmpty() }
            }
            .distinct()
            .toList()
    }

    private fun extractTagFromLocationOrBody(location: String?, body: String): String {
        if (!location.isNullOrBlank() && location.contains("/releases/tag/")) {
            val raw = location.substringAfterLast("/releases/tag/")
                .substringBefore('?')
                .substringBefore('#')
            return decodeTagSegment(raw)
        }
        return extractAllTagsFromHtml(body).firstOrNull().orEmpty()
    }

    private fun normalizeDisplayVersion(tagOrName: String, fallback: String): String {
        val cleaned = tagOrName.trim().removePrefix("v").removePrefix("V")
        return if (cleaned.isNotEmpty() && parseVersionParts(cleaned).isNotEmpty()) cleaned else fallback
    }

    private fun parseGitHubReleaseObject(
        root: JSONObject,
        installedVersion: String,
        preferDebugAsset: Boolean
    ): AppUpdateState {
        val tagName = root.optString("tag_name").trim().ifEmpty {
            root.optString("name").trim()
        }
        val normalizedVersion = normalizeDisplayVersion(tagName, installedVersion)
        val releaseName = root.optString("name").trim().ifEmpty { "Version $normalizedVersion" }
        val releaseNotes = root.optString("body").trim()
        val htmlUrl = root.optString("html_url").trim()
        val publishedAt = root.optString("published_at").trim()
        val isPreRelease = root.optBoolean("prerelease", false) || tagName.contains('-')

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
        val hasDirectApk = selectedAsset != null
        val resolvedDownloadUrl = selectedAsset?.downloadUrl ?: htmlUrl
        val resolvedChannel = when {
            selectedAsset != null && selectedAsset.name.contains("debug") -> "Debug APK"
            selectedAsset != null && selectedAsset.name.contains("release") -> "Release APK"
            preferDebugAsset -> "Debug APK"
            else -> "Release APK"
        }

        return if (isRemoteVersionNewer(installedVersion, normalizedVersion) && resolvedDownloadUrl.isNotEmpty()) {
            AppUpdateState.UpdateAvailable(
                latestVersion = normalizedVersion,
                releaseName = releaseName,
                releaseNotes = releaseNotes,
                apkDownloadUrl = resolvedDownloadUrl,
                releasePageUrl = htmlUrl.ifEmpty { resolvedDownloadUrl },
                apkSizeBytes = selectedAsset?.sizeBytes ?: -1L,
                publishedAt = publishedAt,
                matchedBuildChannel = resolvedChannel,
                isPreRelease = isPreRelease,
                hasDirectApkAsset = hasDirectApk
            )
        } else {
            AppUpdateState.UpToDate(
                latestVersion = normalizedVersion,
                repoConfigured = true
            )
        }
    }

    fun parseGitHubReleaseJson(
        jsonBody: String,
        installedVersion: String,
        preferDebugAsset: Boolean = false
    ): AppUpdateState {
        return runCatching {
            val trimmed = jsonBody.trim()
            if (trimmed.startsWith("[")) {
                parseGitHubReleasesJsonArray(
                    jsonArray = JSONArray(trimmed),
                    installedVersion = installedVersion,
                    preferDebugAsset = preferDebugAsset
                )
            } else {
                parseGitHubReleaseObject(
                    root = JSONObject(trimmed),
                    installedVersion = installedVersion,
                    preferDebugAsset = preferDebugAsset
                )
            }
        }.getOrElse {
            AppUpdateState.Error(
                message = "Unable to read update information right now."
            )
        }
    }

    internal fun parseGitHubReleasesJsonArray(
        jsonArray: JSONArray,
        installedVersion: String,
        preferDebugAsset: Boolean = false
    ): AppUpdateState {
        val candidates = mutableListOf<Pair<String, JSONObject>>()
        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            val tagOrName = obj.optString("tag_name").trim().ifEmpty {
                obj.optString("name").trim()
            }
            if (parseVersionParts(tagOrName).isNotEmpty()) {
                candidates += tagOrName to obj
            }
        }
        if (candidates.isEmpty()) {
            return AppUpdateState.NoReleases()
        }
        val highest = candidates.maxWithOrNull { a, b -> compareVersions(a.first, b.first) }
            ?: return AppUpdateState.NoReleases()
        return parseGitHubReleaseObject(
            root = highest.second,
            installedVersion = installedVersion,
            preferDebugAsset = preferDebugAsset
        )
    }

    @VisibleForTesting
    internal var webBaseUrl: String = "https://github.com"

    @VisibleForTesting
    internal var apiBaseUrl: String = "https://api.github.com"

    private fun checkViaGitHubWeb(
        repoSlug: String,
        installedVersion: String,
        preferDebugAsset: Boolean
    ): AppUpdateState? {
        val base = webBaseUrl.trimEnd('/')
        val discoveredTags = linkedSetOf<String>()
        var atomEntries = emptyList<AtomReleaseSummary>()
        var releasesPageEmpty200 = false
        var sawWebNotFound = false

        // 1. Check Atom releases feed (fast, lightweight, includes all releases & pre-releases)
        runCatching {
            val atomRequest = Request.Builder()
                .url("$base/$repoSlug/releases.atom")
                .header("User-Agent", "Mozilla/5.0 (Android; Mobile) ToWatch/$installedVersion")
                .header("Accept", "application/atom+xml,application/xml,text/xml")
                .get()
                .build()
            httpClient.newCall(atomRequest).execute().use { resp ->
                when (resp.code) {
                    in 200..299 -> {
                        atomEntries = parseAtomReleaseEntries(resp.body?.string().orEmpty())
                        atomEntries.forEach { entry ->
                            if (entry.tag.isNotEmpty() && parseVersionParts(entry.tag).isNotEmpty()) {
                                discoveredTags += entry.tag
                            }
                        }
                        if (atomEntries.isEmpty()) {
                            releasesPageEmpty200 = true
                        }
                    }
                    404 -> sawWebNotFound = true
                }
            }
        }

        // 2. Check all releases HTML page (/releases) so pre-releases or entries missing in Atom are found
        if (discoveredTags.isEmpty()) {
            runCatching {
                val allReleasesRequest = Request.Builder()
                    .url("$base/$repoSlug/releases")
                    .header("User-Agent", "Mozilla/5.0 (Android; Mobile) ToWatch/$installedVersion")
                    .header("Accept", "text/html,application/xhtml+xml")
                    .get()
                    .build()
                httpClient.newCall(allReleasesRequest).execute().use { resp ->
                    when (resp.code) {
                        in 200..299 -> {
                            val html = resp.body?.string().orEmpty()
                            val tags = extractAllTagsFromHtml(html)
                            if (tags.isNotEmpty()) {
                                discoveredTags += tags
                            } else {
                                releasesPageEmpty200 = true
                            }
                        }
                        404 -> sawWebNotFound = true
                    }
                }
            }
        }

        // 3. Fallback to /releases/latest redirect (supports mirrors or custom release endpoints)
        if (discoveredTags.isEmpty()) {
            val latestRequest = Request.Builder()
                .url("$base/$repoSlug/releases/latest")
                .header("User-Agent", "Mozilla/5.0 (Android; Mobile) ToWatch/$installedVersion")
                .header("Accept", "text/html,application/xhtml+xml")
                .get()
                .build()

            noRedirectClient.newCall(latestRequest).execute().use { response ->
                when (response.code) {
                    in 300..399 -> {
                        val tag = extractTagFromLocationOrBody(response.header("Location"), "")
                        if (tag.isNotEmpty() && parseVersionParts(tag).isNotEmpty()) {
                            discoveredTags += tag
                        }
                    }
                    200 -> {
                        val body = response.body?.string().orEmpty()
                        val tag = extractTagFromLocationOrBody(null, body)
                        if (tag.isNotEmpty() && parseVersionParts(tag).isNotEmpty()) {
                            discoveredTags += tag
                        } else {
                            releasesPageEmpty200 = true
                        }
                    }
                    404 -> sawWebNotFound = true
                    else -> if (!releasesPageEmpty200) return null
                }
            }
        }

        if (discoveredTags.isEmpty()) {
            if (releasesPageEmpty200) {
                return AppUpdateState.NoReleases()
            }
            if (sawWebNotFound) {
                // Defer to REST API check to confirm if repo is unreachable vs genuinely empty
                return null
            }
            return null
        }

        val highestTag = discoveredTags.maxWithOrNull { a, b -> compareVersions(a, b) }
            ?: return AppUpdateState.NoReleases()
        val normalizedVersion = normalizeDisplayVersion(highestTag, installedVersion)
        val releasePageUrl = "$base/$repoSlug/releases/tag/$highestTag"

        if (!isRemoteVersionNewer(installedVersion, normalizedVersion)) {
            return AppUpdateState.UpToDate(
                latestVersion = normalizedVersion,
                repoConfigured = true
            )
        }

        val encodedTag = runCatching {
            URLEncoder.encode(highestTag, "UTF-8").replace("+", "%20")
        }.getOrDefault(highestTag)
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
        val hasDirectApk = selectedAsset != null
        val resolvedDownloadUrl = selectedAsset?.downloadUrl ?: releasePageUrl
        val resolvedChannel = when {
            selectedAsset != null && selectedAsset.name.contains("debug") -> "Debug APK"
            selectedAsset != null && selectedAsset.name.contains("release") -> "Release APK"
            preferDebugAsset -> "Debug APK"
            else -> "Release APK"
        }

        val matchedAtom = atomEntries.firstOrNull {
            it.tag.equals(highestTag, ignoreCase = true) ||
                normalizeDisplayVersion(it.tag, "") == normalizedVersion
        } ?: atomEntries.firstOrNull()

        return AppUpdateState.UpdateAvailable(
            latestVersion = normalizedVersion,
            releaseName = matchedAtom?.title?.takeIf { it.isNotBlank() } ?: "Version $normalizedVersion",
            releaseNotes = matchedAtom?.notes.orEmpty(),
            apkDownloadUrl = resolvedDownloadUrl,
            releasePageUrl = releasePageUrl,
            apkSizeBytes = selectedAsset?.sizeBytes ?: -1L,
            publishedAt = matchedAtom?.updatedAt.orEmpty(),
            matchedBuildChannel = resolvedChannel,
            isPreRelease = highestTag.contains('-'),
            hasDirectApkAsset = hasDirectApk
        )
    }

    private fun checkViaGitHubApi(
        repoSlug: String,
        installedVersion: String,
        preferDebugAsset: Boolean
    ): AppUpdateState {
        val url = "${apiBaseUrl.trimEnd('/')}/repos/$repoSlug/releases?per_page=20"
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
                404 -> AppUpdateState.Error(
                    message = "Update source could not be reached or has no public releases yet."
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
