package com.example.utils

import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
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

    private data class ApkAssetInfo(
        val name: String,
        val downloadUrl: String,
        val sizeBytes: Long
    )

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

            val selectedAsset = if (preferDebugAsset) {
                apkAssets.firstOrNull { it.name.contains("debug") }
                    ?: apkAssets.firstOrNull()
            } else {
                apkAssets.firstOrNull { it.name.contains("release") }
                    ?: apkAssets.firstOrNull { !it.name.contains("debug") }
                    ?: apkAssets.firstOrNull()
            }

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
    internal var apiBaseUrl: String = "https://api.github.com"

    suspend fun checkGitHubRelease(
        rawRepoSlug: String = INTERNAL_UPDATE_REPO_SLUG,
        installedVersion: String,
        preferDebugAsset: Boolean = false
    ): AppUpdateState = withContext(Dispatchers.IO) {
        val repoSlug = normalizeRepoSlug(rawRepoSlug).ifEmpty { INTERNAL_UPDATE_REPO_SLUG }

        val url = "${apiBaseUrl.trimEnd('/')}/repos/$repoSlug/releases/latest"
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
                            AppUpdateState.Error("Received an empty response from the update server.")
                        } else {
                            parseGitHubReleaseJson(
                                jsonBody = body,
                                installedVersion = installedVersion,
                                preferDebugAsset = preferDebugAsset
                            )
                        }
                    }
                    // When the repository has no published release tag yet, report UpToDate cleanly
                    404 -> AppUpdateState.UpToDate(
                        latestVersion = installedVersion,
                        repoConfigured = true
                    )
                    403 -> AppUpdateState.Error(
                        message = "Update server is temporarily busy. Please try again in a few minutes."
                    )
                    else -> AppUpdateState.Error(
                        message = "Unable to check for updates right now (HTTP ${response.code})."
                    )
                }
            }
        }.getOrElse {
            AppUpdateState.Error(
                message = "Unable to reach the update server. Check your internet connection."
            )
        }
    }
}
