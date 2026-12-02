package com.example.utils

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

object ApkUpdateInstaller {

    private const val UPDATES_CACHE_SUBDIR = "updates"

    internal sealed interface DownloadOutcome {
        data class Success(val apkFile: File) : DownloadOutcome
        data class Failure(val message: String) : DownloadOutcome
    }

    internal sealed interface VerificationResult {
        data object Valid : VerificationResult
        data class Invalid(val reason: String) : VerificationResult
    }

    @VisibleForTesting
    internal var archiveVerifierOverride: ((Context, File) -> VerificationResult)? = null

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun getUpdatesCacheDir(context: Context): File {
        return File(context.cacheDir, UPDATES_CACHE_SUBDIR).apply { mkdirs() }
    }

    fun clearPendingPartFiles(context: Context) {
        val dir = File(context.cacheDir, UPDATES_CACHE_SUBDIR)
        if (!dir.exists()) return
        dir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".part")) {
                runCatching { file.delete() }
            }
        }
    }

    private fun sanitizeFileName(rawVersion: String): String {
        val safeVersion = rawVersion.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "ToWatch-v$safeVersion.apk"
    }

    internal fun verifyDownloadedApk(context: Context, apkFile: File): VerificationResult {
        archiveVerifierOverride?.let { override ->
            return override(context, apkFile)
        }

        if (!apkFile.exists() || apkFile.length() < 1024L) {
            return VerificationResult.Invalid("Downloaded update file is incomplete or empty.")
        }

        // Check ZIP/APK local file header magic bytes ('P', 'K', 0x03, 0x04)
        val hasZipSignature = runCatching {
            apkFile.inputStream().use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                read == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        }.getOrDefault(false)

        if (!hasZipSignature) {
            return VerificationResult.Invalid("Downloaded file is not a valid Android APK package.")
        }

        val archiveInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull() ?: return VerificationResult.Invalid("Unable to verify downloaded APK manifest.")

        if (archiveInfo.packageName != context.packageName) {
            return VerificationResult.Invalid(
                "APK package (${archiveInfo.packageName}) does not match this app build."
            )
        }

        return VerificationResult.Valid
    }

    internal suspend fun downloadAndVerifyApk(
        context: Context,
        update: AppUpdateState.UpdateAvailable,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        if (!update.hasDirectApkAsset || !update.apkDownloadUrl.endsWith(".apk", ignoreCase = true)) {
            return@withContext DownloadOutcome.Failure(
                "This release does not provide a direct APK download asset."
            )
        }

        val updatesDir = getUpdatesCacheDir(context)
        val targetFile = File(updatesDir, sanitizeFileName(update.latestVersion))
        val partFile = File(updatesDir, "${targetFile.name}.part")

        // Remove stale APK caches from earlier versions
        updatesDir.listFiles()?.forEach { existing ->
            if (existing.absolutePath != targetFile.absolutePath) {
                runCatching { existing.delete() }
            }
        }

        if (targetFile.exists() && verifyDownloadedApk(context, targetFile) is VerificationResult.Valid) {
            val cachedSize = targetFile.length()
            onProgress(cachedSize, cachedSize)
            return@withContext DownloadOutcome.Success(targetFile)
        }

        runCatching { targetFile.delete() }
        runCatching { partFile.delete() }

        try {
            val request = Request.Builder()
                .url(update.apkDownloadUrl)
                .header("User-Agent", "ToWatch-Android")
                .header("Accept", "application/vnd.android.package-archive,application/octet-stream,*/*")
                .get()
                .build()

            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext DownloadOutcome.Failure(
                        "Failed to download update (HTTP ${response.code})."
                    )
                }

                val body = response.body ?: return@withContext DownloadOutcome.Failure(
                    "Update download returned an empty response."
                )

                val totalBytes = body.contentLength().takeIf { it > 0L }
                    ?: update.apkSizeBytes.takeIf { it > 0L }
                    ?: -1L

                var downloadedBytes = 0L
                var lastReportedBytes = 0L
                val buffer = ByteArray(16 * 1024)

                onProgress(0L, totalBytes)

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            if (downloadedBytes - lastReportedBytes >= 64 * 1024 ||
                                (totalBytes > 0L && downloadedBytes >= totalBytes)
                            ) {
                                lastReportedBytes = downloadedBytes
                                onProgress(downloadedBytes, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                onProgress(downloadedBytes, totalBytes)
            }

            coroutineContext.ensureActive()

            when (val verifyResult = verifyDownloadedApk(context, partFile)) {
                is VerificationResult.Invalid -> {
                    runCatching { partFile.delete() }
                    return@withContext DownloadOutcome.Failure(verifyResult.reason)
                }
                VerificationResult.Valid -> Unit
            }

            if (targetFile.exists()) {
                runCatching { targetFile.delete() }
            }
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                runCatching { partFile.delete() }
            }

            DownloadOutcome.Success(targetFile)
        } catch (ce: CancellationException) {
            runCatching { partFile.delete() }
            throw ce
        } catch (_: Throwable) {
            runCatching { partFile.delete() }
            DownloadOutcome.Failure("Download interrupted. Check your connection and try again.")
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun buildInstallIntent(context: Context, apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Result<Unit> {
        return runCatching {
            val intent = buildInstallIntent(context, apkFile)
            context.startActivity(intent)
        }
    }
}
