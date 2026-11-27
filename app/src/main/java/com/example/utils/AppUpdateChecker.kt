package com.example.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(
        val latestVersion: String,
        val repoConfigured: Boolean,
        val checkedAtMs: Long = System.currentTimeMillis()
    ) : AppUpdateState

    data class UpdateAvailable(
        val latestVersion: String,
        val releaseName: String,
        val releaseNotes: String,
        val apkDownloadUrl: String,
        val releasePageUrl: String
    ) : AppUpdateState

    data class Error(
        val message: String,
        val needsRepoConfig: Boolean = false
    ) : AppUpdateState
}

object AppUpdateChecker {

    private val repoSlugRegex = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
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

    fun parseGitHubReleaseJson(jsonBody: String, installedVersion: String): AppUpdateState {
        return runCatching {
            val root = JSONObject(jsonBody)
            val tagName = root.optString("tag_name").trim().ifEmpty {
                root.optString("name").trim()
            }
            val normalizedVersion = tagName.removePrefix("v").removePrefix("V").ifEmpty { installedVersion }
            val releaseName = root.optString("name").trim().ifEmpty { "Version $normalizedVersion" }
            val releaseNotes = root.optString("body").trim()
            val htmlUrl = root.optString("html_url").trim()

            var apkUrl = ""
            val assets = root.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").lowercase()
                    val downloadUrl = asset.optString("browser_download_url").trim()
                    if (downloadUrl.isNotEmpty() && name.endsWith(".apk")) {
                        // Prefer release APK if multiple APKs are attached
                        if (name.contains("release") || apkUrl.isEmpty()) {
                            apkUrl = downloadUrl
                        }
                    }
                }
            }
            val resolvedDownloadUrl = apkUrl.ifEmpty { htmlUrl }

            if (isRemoteVersionNewer(installedVersion, normalizedVersion) && resolvedDownloadUrl.isNotEmpty()) {
                AppUpdateState.UpdateAvailable(
                    latestVersion = normalizedVersion,
                    releaseName = releaseName,
                    releaseNotes = releaseNotes,
                    apkDownloadUrl = resolvedDownloadUrl,
                    releasePageUrl = htmlUrl.ifEmpty { resolvedDownloadUrl }
                )
            } else {
                AppUpdateState.UpToDate(
                    latestVersion = normalizedVersion,
                    repoConfigured = true
                )
            }
        }.getOrElse { err ->
            AppUpdateState.Error(
                message = err.localizedMessage ?: "Unable to parse release information."
            )
        }
    }

    suspend fun checkGitHubRelease(
        rawRepoSlug: String,
        installedVersion: String
    ): AppUpdateState = withContext(Dispatchers.IO) {
        val repoSlug = normalizeRepoSlug(rawRepoSlug)
        if (repoSlug.isEmpty()) {
            return@withContext AppUpdateState.UpToDate(
                latestVersion = installedVersion,
                repoConfigured = false
            )
        }

        val url = "https://api.github.com/repos/$repoSlug/releases/latest"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "ToWatch-Android/$installedVersion")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> {
                        val body = response.body?.string().orEmpty()
                        if (body.isBlank()) {
                            AppUpdateState.Error("Received an empty response from GitHub Releases.")
                        } else {
                            parseGitHubReleaseJson(body, installedVersion)
                        }
                    }
                    404 -> AppUpdateState.Error(
                        message = "No published GitHub release found for $repoSlug yet.",
                        needsRepoConfig = true
                    )
                    403 -> AppUpdateState.Error(
                        message = "GitHub API rate limit reached. Please try again in a few minutes."
                    )
                    else -> AppUpdateState.Error(
                        message = "Update check failed (HTTP ${response.code})."
                    )
                }
            }
        }.getOrElse { err ->
            AppUpdateState.Error(
                message = err.localizedMessage ?: "Unable to connect to GitHub. Check your internet connection."
            )
        }
    }
}
