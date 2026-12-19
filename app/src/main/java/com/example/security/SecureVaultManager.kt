package com.example.security

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Size
import androidx.room.withTransaction
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PreferencesManager
import com.example.data.mediastore.MediaStoreScanner
import com.example.utils.PermissionCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.*
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.abs
import kotlin.math.roundToInt

data class VaultOriginalMetadata(
    val originalId: String = "",
    val originalUri: String = "",
    val originalFolderPath: String = "",
    val originalFolderName: String = "",
    val originalCategory: String = "",
    val originalTitle: String = "",
    val originalFilename: String = "",
    val originalDateAdded: Long = 0L,
    val originalPlaybackPosition: Long = 0L,
    val originalLastPlayed: Long = 0L
)

enum class RestoreStatus {
    SUCCESS,
    INSUFFICIENT_STORAGE,
    CANCELLED,
    SOURCE_MISSING,
    FAILED
}

data class VaultRestoreOutcome(
    val status: RestoreStatus,
    val restoredVideo: VideoEntity? = null,
    val destinationLabel: String = "Movies",
    val errorDetail: String? = null
) {
    val success: Boolean get() = status == RestoreStatus.SUCCESS
}

class SecureVaultManager(private val context: Context) {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "ToWatchVaultMasterKey"
        private const val AES_GCM_NOPADDING = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val BUFFER_SIZE = 4 * 1024 * 1024 // 4 MB direct block cipher buffer
        private const val RESTORE_SAFETY_MARGIN_BYTES = 1L * 1024L * 1024L // 1 MB margin
        private val KNOWN_VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "avi", "mov", "webm", "flv", "wmv", "m4v", "3gp", "ts", "mts", "m2ts"
        )

        @Volatile
        private var instance: SecureVaultManager? = null

        fun getInstance(context: Context): SecureVaultManager {
            return instance ?: synchronized(this) {
                instance ?: SecureVaultManager(context.applicationContext).also { instance = it }
            }
        }

        fun sanitizeVaultId(rawId: String): String {
            return rawId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "item" }
        }

        /**
         * Resolves a Scoped-Storage-safe public relative path for MediaStore Video restoration.
         * Restores to the video's original public collection/subfolder when valid, and always
         * falls back directly to Movies (never creating a separate Restored_Videos folder).
         */
        fun resolveRestoreRelativePath(originalFolderPath: String?): String {
            val raw = originalFolderPath?.replace('\\', '/')?.trim().orEmpty()
            if (raw.isBlank()) return Environment.DIRECTORY_MOVIES

            var clean = raw
                .removePrefix("/storage/emulated/0/")
                .removePrefix("/sdcard/")
                .trim('/')

            val lastSeg = clean.substringAfterLast('/', "")
            if (lastSeg.contains('.') &&
                lastSeg.substringAfterLast('.', "").lowercase(Locale.ROOT) in KNOWN_VIDEO_EXTENSIONS
            ) {
                clean = clean.substringBeforeLast('/', "").trim('/')
            }

            if (clean.isBlank()) return Environment.DIRECTORY_MOVIES
            val lower = clean.lowercase(Locale.ROOT)

            if (lower == "internal storage" ||
                lower == "private vault" ||
                lower == "restored_videos" ||
                lower.endsWith("/restored_videos") ||
                lower.contains("secure_vault") ||
                lower.startsWith("data/") ||
                lower.contains("/data/user/") ||
                lower.startsWith("android/") ||
                lower.contains("/android/")
            ) {
                return Environment.DIRECTORY_MOVIES
            }

            val segments = clean.split('/').filter { it.isNotBlank() }.toMutableList()
            if (segments.isEmpty()) return Environment.DIRECTORY_MOVIES

            val normalizedRoot = when (segments[0].lowercase(Locale.ROOT)) {
                "movies" -> Environment.DIRECTORY_MOVIES
                "dcim" -> Environment.DIRECTORY_DCIM
                "pictures" -> Environment.DIRECTORY_PICTURES
                "download", "downloads" -> Environment.DIRECTORY_DOWNLOADS
                else -> null
            } ?: return Environment.DIRECTORY_MOVIES

            segments[0] = normalizedRoot
            if (segments.size > 1 && segments.last().equals("Restored_Videos", ignoreCase = true)) {
                segments.removeAt(segments.lastIndex)
            }
            return segments.joinToString("/")
        }

        fun resolveFolderDisplayName(relativePath: String, fallbackName: String? = null): String {
            val fromPath = relativePath.replace('\\', '/').trim('/').substringAfterLast('/', "")
            if (fromPath.isNotBlank() &&
                !fromPath.equals("Restored_Videos", ignoreCase = true) &&
                !fromPath.equals("Private Vault", ignoreCase = true)
            ) {
                return fromPath
            }
            val cleanFallback = fallbackName?.trim().orEmpty()
            if (cleanFallback.isNotBlank() &&
                !cleanFallback.equals("Restored_Videos", ignoreCase = true) &&
                !cleanFallback.equals("Private Vault", ignoreCase = true)
            ) {
                return cleanFallback
            }
            return Environment.DIRECTORY_MOVIES
        }
    }

    class CipherIoBuffers(val blockSize: Int = BUFFER_SIZE) {
        val inBuf = ByteArray(blockSize)
        var outBuf = ByteArray(blockSize + 64)
            private set

        fun ensureOutCapacity(required: Int): ByteArray {
            if (outBuf.size < required) {
                outBuf = ByteArray(required)
            }
            return outBuf
        }
    }

    private fun readExactBytes(input: InputStream, target: ByteArray): Boolean {
        var offset = 0
        while (offset < target.size) {
            val read = input.read(target, offset, target.size - offset)
            if (read <= 0) return false
            offset += read
        }
        return true
    }

    private suspend fun streamCipherEncrypt(
        inputStream: InputStream,
        outputStream: OutputStream,
        cipher: Cipher,
        totalBytes: Long,
        buffers: CipherIoBuffers,
        onProgress: (Float) -> Unit,
        onBytesProgress: (bytesProcessed: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ) {
        val bufferedIn = BufferedInputStream(inputStream, buffers.blockSize)
        val bufferedOut = BufferedOutputStream(outputStream, buffers.blockSize)
        var bytesRead: Int
        var totalRead = 0L
        var lastReported = -1f
        var lastReportedTimeMs = 0L

        while (bufferedIn.read(buffers.inBuf).also { bytesRead = it } != -1) {
            currentCoroutineContext().ensureActive()
            val outBuf = buffers.ensureOutCapacity(cipher.getOutputSize(bytesRead))
            val produced = cipher.update(buffers.inBuf, 0, bytesRead, outBuf, 0)
            if (produced > 0) {
                bufferedOut.write(outBuf, 0, produced)
            }
            totalRead += bytesRead
            val now = System.currentTimeMillis()
            if (totalBytes > 0) {
                val progress = (totalRead.toFloat() / totalBytes).coerceIn(0f, 1f)
                if (progress - lastReported >= 0.01f || progress >= 1f || now - lastReportedTimeMs >= 120L) {
                    lastReported = progress
                    lastReportedTimeMs = now
                    onProgress(progress)
                    onBytesProgress(totalRead, totalBytes)
                }
            } else if (now - lastReportedTimeMs >= 120L) {
                lastReportedTimeMs = now
                onBytesProgress(totalRead, totalBytes)
            }
        }
        currentCoroutineContext().ensureActive()
        val finalBytes = cipher.doFinal()
        if (finalBytes.isNotEmpty()) {
            bufferedOut.write(finalBytes)
        }
        bufferedOut.flush()
    }

    private suspend fun streamCipherDecrypt(
        inputStream: InputStream,
        outputStream: OutputStream,
        cipher: Cipher,
        totalBytes: Long,
        buffers: CipherIoBuffers,
        maxProgress: Float = 0.99f,
        onProgress: (Float) -> Unit = {},
        onBytesProgress: (bytesProcessed: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Long {
        val bufferedIn = BufferedInputStream(inputStream, buffers.blockSize)
        val bufferedOut = BufferedOutputStream(outputStream, buffers.blockSize)
        var bytesRead: Int
        var totalRead = 0L
        var totalWritten = 0L
        var lastReported = -1f
        var lastReportedTimeMs = 0L

        while (bufferedIn.read(buffers.inBuf).also { bytesRead = it } != -1) {
            currentCoroutineContext().ensureActive()
            val outBuf = buffers.ensureOutCapacity(cipher.getOutputSize(bytesRead))
            val produced = cipher.update(buffers.inBuf, 0, bytesRead, outBuf, 0)
            if (produced > 0) {
                bufferedOut.write(outBuf, 0, produced)
                totalWritten += produced
            }
            totalRead += bytesRead
            val now = System.currentTimeMillis()
            if (totalBytes > 0) {
                val progress = (totalRead.toFloat() / totalBytes).coerceIn(0f, maxProgress)
                if (progress - lastReported >= 0.01f || now - lastReportedTimeMs >= 120L) {
                    lastReported = progress
                    lastReportedTimeMs = now
                    onProgress(progress)
                    onBytesProgress(totalRead, totalBytes)
                }
            } else if (now - lastReportedTimeMs >= 120L) {
                lastReportedTimeMs = now
                onBytesProgress(totalRead, totalBytes)
            }
        }
        currentCoroutineContext().ensureActive()
        val finalBytes = cipher.doFinal()
        if (finalBytes.isNotEmpty()) {
            bufferedOut.write(finalBytes)
            totalWritten += finalBytes.size
        }
        bufferedOut.flush()
        if (totalBytes > 0L) {
            onBytesProgress(totalBytes, totalBytes)
        }
        return totalWritten
    }

    @Volatile
    var isSessionUnlocked: Boolean = false
        private set

    @Volatile
    var unlockedSessionNonce: Int = 0
        private set

    fun setSessionUnlocked(unlocked: Boolean) {
        isSessionUnlocked = unlocked
        if (unlocked) {
            unlockedSessionNonce += 1
        }
    }

    private val vaultDirectory: File by lazy {
        File(context.filesDir, "secure_vault").apply {
            if (!exists()) mkdirs()
        }
    }

    val playbackCacheDirectory: File by lazy {
        File(context.cacheDir, "vault_playback").apply {
            if (!exists()) mkdirs()
        }
    }

    private val preferencesManager = PreferencesManager(context)
    private val database = ToWatchDatabase.getInstance(context)
    private val videoDao = database.videoDao()
    private val historyDao = database.historyDao()
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val playbackBufferMutex = Mutex()
    private val reusablePlaybackBuffers by lazy { CipherIoBuffers() }

    @androidx.annotation.VisibleForTesting
    internal var testMasterKeyOverride: SecretKey? = null

    // 1. Android Keystore Key Management
    private fun getOrCreateMasterKey(): SecretKey {
        testMasterKeyOverride?.let { return it }
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(MASTER_KEY_ALIAS)) {
            val entry = keyStore.getEntry(MASTER_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
            if (entry != null) return entry.secretKey
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    // 2. Salted PIN Hashing & Verification
    fun generateSalt(): String {
        val random = SecureRandom()
        val salt = ByteArray(16)
        random.nextBytes(salt)
        return Base64.encodeToString(salt, Base64.NO_WRAP)
    }

    fun hashPin(pin: String, saltBase64: String): String {
        val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        val hash = digest.digest(pin.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    suspend fun savePin(pin: String) {
        val salt = generateSalt()
        val hash = hashPin(pin, salt)
        preferencesManager.setPrivateVaultPin(hash, salt)
    }

    suspend fun verifyPin(pin: String): Boolean {
        val prefs = preferencesManager.preferencesFlow.firstOrNull() ?: return false
        val storedHash = prefs.privateVaultPin
        val storedSalt = prefs.privateVaultSalt

        // Never implicitly overwrite or bypass an empty/unconfigured PIN during verification
        if (storedHash.isEmpty()) {
            return false
        }

        // Support backward compatibility if salt is empty (legacy plaintext)
        if (storedSalt.isEmpty()) {
            if (storedHash == pin) {
                savePin(pin)
                return true
            }
            return false
        }

        val computedHash = hashPin(pin, storedSalt)
        return computedHash == storedHash
    }

    suspend fun changePin(currentPin: String, newPin: String): Boolean {
        val prefs = preferencesManager.preferencesFlow.firstOrNull() ?: return false
        if (newPin.length != 4 || !newPin.all { it.isDigit() }) return false
        if (prefs.privateVaultPin.isNotEmpty() && !verifyPin(currentPin)) {
            return false
        }
        savePin(newPin)
        return true
    }

    // 3. Modern AndroidX Biometric Support (API 24–36, no deprecated FingerprintManager)
    fun isBiometricSupported(): Boolean {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        return BiometricManager.from(context).canAuthenticate(authenticators) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun showBiometricPrompt(
        activity: Activity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val fragmentActivity = activity as? FragmentActivity
        if (fragmentActivity == null) {
            onError("Biometric authentication unavailable on this screen.")
            return
        }
        try {
            val executor = ContextCompat.getMainExecutor(fragmentActivity)
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    val isCancelled = errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    if (!isCancelled) {
                        onError(errString.toString().ifBlank { "Authentication failed" })
                    }
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    onError("Recognition failed. Please try again.")
                }
            }

            val prompt = BiometricPrompt(fragmentActivity, executor, callback)
            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Private Vault")
                .setSubtitle("Verify identity to access hidden videos")
                .setDescription("Use fingerprint or face recognition")
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                .setNegativeButtonText("Use PIN")
                .build()

            prompt.authenticate(promptInfo)
        } catch (e: Exception) {
            onError("Biometric authentication unavailable: ${e.localizedMessage ?: "Unsupported"}")
        }
    }

    // 4. File & Thumbnail Encryption (AES-256-GCM)
    fun getEncryptedThumbnailFile(vaultVideo: VideoEntity): File {
        val customPath = vaultVideo.customThumbnailUri?.let { Uri.parse(it).path }
        if (!customPath.isNullOrBlank()) {
            val candidate = File(customPath)
            if (candidate.parentFile?.absolutePath == vaultDirectory.absolutePath && candidate.exists()) {
                return candidate
            }
        }
        val cleanId = sanitizeVaultId(vaultVideo.id.removePrefix("vault_"))
        return File(vaultDirectory, "vault_thumb_${cleanId}.enc")
    }

    fun getEncryptedMetadataFile(vaultVideo: VideoEntity): File {
        val cleanId = sanitizeVaultId(vaultVideo.id.removePrefix("vault_"))
        return File(vaultDirectory, "vault_meta_${cleanId}.enc")
    }

    private fun getEncryptedMetadataFileBySafeId(safeId: String): File {
        return File(vaultDirectory, "vault_meta_${sanitizeVaultId(safeId)}.enc")
    }

    suspend fun saveOriginalMetadata(safeId: String, metadata: VaultOriginalMetadata): Boolean {
        val metaFile = getEncryptedMetadataFileBySafeId(safeId)
        val json = JSONObject().apply {
            put("originalId", metadata.originalId)
            put("originalUri", metadata.originalUri)
            put("originalFolderPath", metadata.originalFolderPath)
            put("originalFolderName", metadata.originalFolderName)
            put("originalCategory", metadata.originalCategory)
            put("originalTitle", metadata.originalTitle)
            put("originalFilename", metadata.originalFilename)
            put("originalDateAdded", metadata.originalDateAdded)
            put("originalPlaybackPosition", metadata.originalPlaybackPosition)
            put("originalLastPlayed", metadata.originalLastPlayed)
        }.toString()
        return encryptBytesToFile(json.toByteArray(Charsets.UTF_8), metaFile)
    }

    suspend fun readOriginalMetadata(vaultVideo: VideoEntity): VaultOriginalMetadata? = withContext(Dispatchers.IO) {
        val metaFile = getEncryptedMetadataFile(vaultVideo)
        if (!metaFile.exists()) return@withContext null
        val bytes = decryptFileToBytes(metaFile) ?: return@withContext null
        runCatching {
            val obj = JSONObject(String(bytes, Charsets.UTF_8))
            VaultOriginalMetadata(
                originalId = obj.optString("originalId", ""),
                originalUri = obj.optString("originalUri", ""),
                originalFolderPath = obj.optString("originalFolderPath", ""),
                originalFolderName = obj.optString("originalFolderName", ""),
                originalCategory = obj.optString("originalCategory", ""),
                originalTitle = obj.optString("originalTitle", ""),
                originalFilename = obj.optString("originalFilename", ""),
                originalDateAdded = obj.optLong("originalDateAdded", 0L),
                originalPlaybackPosition = obj.optLong("originalPlaybackPosition", 0L),
                originalLastPlayed = obj.optLong("originalLastPlayed", 0L)
            )
        }.getOrNull()
    }

    suspend fun encryptBytesToFile(bytes: ByteArray, destFile: File): Boolean = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) return@withContext false
        try {
            val secretKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(bytes)
            BufferedOutputStream(FileOutputStream(destFile), 64 * 1024).use { out ->
                out.write(iv)
                out.write(encrypted)
                out.flush()
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            destFile.delete()
            false
        }
    }

    fun decryptFileToBytes(encFile: File): ByteArray? {
        if (!encFile.exists() || !encFile.isFile || encFile.length() <= GCM_IV_LENGTH_BYTES) {
            return null
        }
        return try {
            FileInputStream(encFile).use { inputStream ->
                val iv = ByteArray(GCM_IV_LENGTH_BYTES)
                if (!readExactBytes(inputStream, iv)) return null

                val secretKey = getOrCreateMasterKey()
                val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))

                val cipherBytes = inputStream.readBytes()
                cipher.doFinal(cipherBytes)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractThumbnailJpegBytes(
        sourceUri: Uri,
        rawFallbackPath: String? = null,
        durationMs: Long = 0L
    ): ByteArray? {
        var bitmap: Bitmap? = null
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sourceUri.scheme == "content") {
                try {
                    bitmap = context.contentResolver.loadThumbnail(sourceUri, Size(480, 270), null)
                } catch (_: Throwable) {}
            }

            if (bitmap == null) {
                val retriever = MediaMetadataRetriever()
                try {
                    when {
                        sourceUri.scheme == "content" || sourceUri.scheme == "file" ->
                            retriever.setDataSource(context, sourceUri)
                        !rawFallbackPath.isNullOrBlank() && File(rawFallbackPath).exists() ->
                            retriever.setDataSource(rawFallbackPath)
                        else -> retriever.setDataSource(sourceUri.toString(), HashMap())
                    }

                    val embedded = retriever.embeddedPicture
                    if (embedded != null && embedded.isNotEmpty()) {
                        bitmap = BitmapFactory.decodeByteArray(embedded, 0, embedded.size)
                    }
                    if (bitmap == null) {
                        val dur = durationMs.takeIf { it > 0L }
                            ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                            ?: 0L
                        val targetUs = if (dur > 2_000L) dur * 250L else -1L
                        bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            runCatching {
                                retriever.getScaledFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
                            }.getOrNull()
                        } else null
                        if (bitmap == null) {
                            bitmap = runCatching {
                                retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            }.getOrNull() ?: runCatching {
                                retriever.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            }.getOrNull()
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    try { retriever.release() } catch (_: Throwable) {}
                }
            }

            val bmp = bitmap ?: return null
            val maxW = 480f
            val maxH = 270f
            val scaled = if (bmp.width > maxW || bmp.height > maxH) {
                val scale = minOf(maxW / bmp.width.coerceAtLeast(1), maxH / bmp.height.coerceAtLeast(1))
                val outW = (bmp.width * scale).roundToInt().coerceAtLeast(32)
                val outH = (bmp.height * scale).roundToInt().coerceAtLeast(32)
                Bitmap.createScaledBitmap(bmp, outW, outH, true).also {
                    if (it !== bmp && !bmp.isRecycled) bmp.recycle()
                }
            } else {
                bmp
            }
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 84, baos)
            if (!scaled.isRecycled) scaled.recycle()
            return baos.toByteArray()
        } catch (_: Throwable) {
            bitmap?.let { if (!it.isRecycled) it.recycle() }
            return null
        }
    }

    suspend fun encryptFile(
        sourceUri: Uri,
        destFile: File,
        totalBytes: Long,
        ioBuffers: CipherIoBuffers = CipherIoBuffers(),
        onProgress: (Float) -> Unit = {},
        onBytesProgress: (bytesProcessed: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Boolean = withContext(Dispatchers.IO) {
        var inputStream: InputStream? = null
        var outputStream: OutputStream? = null
        try {
            inputStream = context.contentResolver.openInputStream(sourceUri)
                ?: return@withContext false

            outputStream = FileOutputStream(destFile)

            val secretKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)

            val iv = cipher.iv
            outputStream.write(iv)

            streamCipherEncrypt(
                inputStream = inputStream,
                outputStream = outputStream,
                cipher = cipher,
                totalBytes = totalBytes,
                buffers = ioBuffers,
                onProgress = onProgress,
                onBytesProgress = onBytesProgress
            )
            true
        } catch (ce: CancellationException) {
            destFile.delete()
            throw ce
        } catch (e: Exception) {
            e.printStackTrace()
            destFile.delete()
            false
        } finally {
            try { inputStream?.close() } catch (_: Exception) {}
            try { outputStream?.close() } catch (_: Exception) {}
        }
    }

    fun resolveEncryptedVideoFile(vaultVideo: VideoEntity): File? {
        val parsed = runCatching { Uri.parse(vaultVideo.uri) }.getOrNull()
        val uriPath = parsed?.takeIf { it.scheme.isNullOrBlank() || it.scheme == "file" }?.path
        if (!uriPath.isNullOrBlank()) {
            val direct = File(uriPath)
            if (direct.exists() && direct.isFile) {
                return direct
            }
        }
        val cleanId = sanitizeVaultId(vaultVideo.id.removePrefix("vault_"))
        val fallback = File(vaultDirectory, "vault_${cleanId}.enc")
        if (fallback.exists() && fallback.isFile) {
            return fallback
        }
        return null
    }

    fun hasEncryptedVaultFile(vaultVideo: VideoEntity): Boolean {
        val resolved = resolveEncryptedVideoFile(vaultVideo)
        return resolved != null && resolved.name.endsWith(".enc", ignoreCase = true)
    }

    // 5. Decryption for Playback (with direct block cipher + stale cache cleanup + lazy thumbnail backfill)
    suspend fun prepareVideoForPlayback(vaultVideo: VideoEntity): File? = withContext(Dispatchers.IO) {
        val encryptedFile = resolveEncryptedVideoFile(vaultVideo) ?: return@withContext null

        val safeFileId = sanitizeVaultId(vaultVideo.id)
        val ext = vaultVideo.format.lowercase(Locale.ROOT)
            .takeIf { it.isNotBlank() && it != "unknown" && !it.equals("enc", ignoreCase = true) }
            ?: "mp4"

        // Clean stale temp decrypted files for this item before creating a fresh cache file
        playbackCacheDirectory.listFiles()?.forEach { existing ->
            if (existing.name.startsWith("play_${safeFileId}_")) {
                existing.delete()
            }
        }

        val tempDecrypted = File(
            playbackCacheDirectory,
            "play_${safeFileId}_${System.currentTimeMillis()}.$ext"
        )
        tempDecrypted.deleteOnExit()

        var inputStream: FileInputStream? = null
        var outputStream: FileOutputStream? = null
        try {
            inputStream = FileInputStream(encryptedFile)
            val iv = ByteArray(GCM_IV_LENGTH_BYTES)
            if (!readExactBytes(inputStream, iv)) return@withContext null

            val secretKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)

            outputStream = FileOutputStream(tempDecrypted)
            playbackBufferMutex.withLock {
                streamCipherDecrypt(
                    inputStream = inputStream,
                    outputStream = outputStream,
                    cipher = cipher,
                    totalBytes = (encryptedFile.length() - GCM_IV_LENGTH_BYTES).coerceAtLeast(0L),
                    buffers = reusablePlaybackBuffers
                )
            }
            outputStream.close()
            outputStream = null

            // Backfill encrypted thumbnail asynchronously so Vault playback starts without MediaMetadataRetriever stall
            val thumbFile = getEncryptedThumbnailFile(vaultVideo)
            if (!thumbFile.exists()) {
                backgroundScope.launch {
                    if (tempDecrypted.exists() && !thumbFile.exists()) {
                        val thumbBytes = extractThumbnailJpegBytes(
                            sourceUri = Uri.fromFile(tempDecrypted),
                            rawFallbackPath = tempDecrypted.absolutePath,
                            durationMs = vaultVideo.duration
                        )
                        if (thumbBytes != null && encryptBytesToFile(thumbBytes, thumbFile)) {
                            runCatching {
                                videoDao.updateVideo(vaultVideo.copy(customThumbnailUri = Uri.fromFile(thumbFile).toString()))
                            }
                        }
                    }
                }
            }

            tempDecrypted
        } catch (ce: CancellationException) {
            tempDecrypted.delete()
            throw ce
        } catch (e: Exception) {
            e.printStackTrace()
            tempDecrypted.delete()
            null
        } finally {
            try { inputStream?.close() } catch (_: Exception) {}
            try { outputStream?.close() } catch (_: Exception) {}
        }
    }

    fun clearPlaybackCache() {
        try {
            playbackCacheDirectory.listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    data class VaultMoveResult(
        val success: Boolean,
        val pendingDeleteIntentSender: IntentSender? = null,
        val vaultVideo: VideoEntity? = null
    )

    // 6. Move Video into Vault (Encrypt video + thumbnail, atomically handle OS deletion consent)
    suspend fun moveVideoToVault(
        video: VideoEntity,
        ioBuffers: CipherIoBuffers = CipherIoBuffers(),
        onProgress: (Float) -> Unit = {},
        onBytesProgress: (bytesProcessed: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): VaultMoveResult = withContext(Dispatchers.IO) {
        val safeId = sanitizeVaultId(video.id.removePrefix("vault_"))
        val destFile = File(vaultDirectory, "vault_${safeId}.enc")
        val thumbFile = File(vaultDirectory, "vault_thumb_${safeId}.enc")
        val sourceUri = Uri.parse(video.uri)
        val rawFallbackPath = File(video.folderPath, video.filename).takeIf { it.exists() }?.absolutePath

        // Extract and encrypt thumbnail BEFORE source video removal
        val thumbBytes = extractThumbnailJpegBytes(sourceUri, rawFallbackPath, video.duration)
        val hasThumb = thumbBytes != null && encryptBytesToFile(thumbBytes, thumbFile)

        // Capture original folder, category, and watch progress before sequestering inside vault
        saveOriginalMetadata(
            safeId = safeId,
            metadata = VaultOriginalMetadata(
                originalId = video.id,
                originalUri = video.uri,
                originalFolderPath = video.folderPath,
                originalFolderName = video.folderName,
                originalCategory = video.category,
                originalTitle = video.title,
                originalFilename = video.filename,
                originalDateAdded = video.dateAdded,
                originalPlaybackPosition = video.playbackPosition,
                originalLastPlayed = video.lastPlayed
            )
        )

        val success = try {
            encryptFile(
                sourceUri = sourceUri,
                destFile = destFile,
                totalBytes = video.fileSize,
                ioBuffers = ioBuffers,
                onProgress = onProgress,
                onBytesProgress = onBytesProgress
            )
        } catch (ce: CancellationException) {
            thumbFile.delete()
            getEncryptedMetadataFileBySafeId(safeId).delete()
            throw ce
        }

        if (!success) {
            thumbFile.delete()
            getEncryptedMetadataFileBySafeId(safeId).delete()
            return@withContext VaultMoveResult(success = false)
        }

        val vaultVideo = video.copy(
            id = "vault_$safeId",
            uri = Uri.fromFile(destFile).toString(),
            folderName = "Private Vault",
            folderPath = vaultDirectory.absolutePath,
            customThumbnailUri = if (hasThumb) Uri.fromFile(thumbFile).toString() else null,
            playbackPosition = 0L,
            isHidden = true
        )
        videoDao.insertVideo(vaultVideo)

        var pendingIntentSender: IntentSender? = null
        var originalRemoved = false
        try {
            val rawSourcePath = sourceUri.path
            if (sourceUri.scheme == "file" && !rawSourcePath.isNullOrBlank()) {
                val f = File(rawSourcePath)
                originalRemoved = !f.exists() || f.delete()
            } else if (sourceUri.scheme == "content") {
                val deleted = context.contentResolver.delete(sourceUri, null, null)
                if (deleted > 0) {
                    originalRemoved = true
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    pendingIntentSender = MediaStore.createDeleteRequest(
                        context.contentResolver,
                        listOf(sourceUri)
                    ).intentSender
                }
            } else {
                originalRemoved = true
            }
        } catch (sec: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    pendingIntentSender = MediaStore.createDeleteRequest(
                        context.contentResolver,
                        listOf(sourceUri)
                    ).intentSender
                } catch (_: Exception) {}
            } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                pendingIntentSender = sec.userAction.actionIntent.intentSender
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        if (pendingIntentSender == null) {
            if (originalRemoved) {
                videoDao.deleteVideoById(video.id)
                historyDao.deleteHistoryForVideo(video.id)
            } else {
                // Source could not be removed automatically and OS didn't provide consent prompt; roll back cleanly
                deleteVaultVideo(vaultVideo)
                return@withContext VaultMoveResult(success = false)
            }
        }

        VaultMoveResult(
            success = true,
            pendingDeleteIntentSender = pendingIntentSender,
            vaultVideo = vaultVideo
        )
    }

    suspend fun importExternalUriToVault(
        sourceUri: Uri,
        onProgress: (Float) -> Unit = {}
    ): VideoEntity? = withContext(Dispatchers.IO) {
        var displayName = "Private_Video_${System.currentTimeMillis()}.mp4"
        var sizeBytes = 0L
        runCatching {
            context.contentResolver.query(sourceUri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIdx >= 0) {
                        displayName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: displayName
                    }
                    if (sizeIdx >= 0) {
                        sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        }

        var durationMs = 0L
        var width = 0
        var height = 0
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, sourceUri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        } catch (_: Throwable) {
        } finally {
            try { retriever.release() } catch (_: Throwable) {}
        }

        val mime = context.contentResolver.getType(sourceUri)?.takeIf { it.startsWith("video/") } ?: "video/mp4"
        val ext = displayName.substringAfterLast('.', "mp4").lowercase(Locale.ROOT).ifBlank { "mp4" }
        val format = ext.uppercase(Locale.ROOT)
        val resolution = when {
            width >= 3840 || height >= 2160 -> "4K"
            width >= 1920 || height >= 1080 -> "1080p"
            width >= 1280 || height >= 720 -> "720p"
            height > 0 -> "${height}p"
            else -> "Auto"
        }

        val safeId = sanitizeVaultId("imp_${System.currentTimeMillis()}_${(1000..9999).random()}")
        val destFile = File(vaultDirectory, "vault_${safeId}.enc")
        val thumbFile = File(vaultDirectory, "vault_thumb_${safeId}.enc")

        val thumbBytes = extractThumbnailJpegBytes(sourceUri, durationMs = durationMs)
        val hasThumb = thumbBytes != null && encryptBytesToFile(thumbBytes, thumbFile)

        val ok = try {
            encryptFile(
                sourceUri = sourceUri,
                destFile = destFile,
                totalBytes = sizeBytes,
                onProgress = onProgress
            )
        } catch (ce: CancellationException) {
            thumbFile.delete()
            throw ce
        }
        if (!ok) {
            thumbFile.delete()
            return@withContext null
        }

        val effectiveSize = sizeBytes.takeIf { it > 0L } ?: destFile.length()
        val resolvedTitle = displayName.substringBeforeLast('.').replace('_', ' ').ifBlank { "Private Video" }
        val resolvedFilename = if (displayName.contains('.')) displayName else "$displayName.$ext"
        val now = System.currentTimeMillis()

        saveOriginalMetadata(
            safeId = safeId,
            metadata = VaultOriginalMetadata(
                originalId = "",
                originalUri = "",
                originalFolderPath = Environment.DIRECTORY_MOVIES,
                originalFolderName = "Movies",
                originalCategory = "Movies",
                originalTitle = resolvedTitle,
                originalFilename = resolvedFilename,
                originalDateAdded = now,
                originalPlaybackPosition = 0L,
                originalLastPlayed = 0L
            )
        )

        val vaultVideo = VideoEntity(
            id = "vault_$safeId",
            uri = Uri.fromFile(destFile).toString(),
            title = resolvedTitle,
            filename = resolvedFilename,
            folderPath = vaultDirectory.absolutePath,
            folderName = "Private Vault",
            fileSize = effectiveSize,
            duration = durationMs,
            width = width,
            height = height,
            resolution = resolution,
            format = format,
            mimeType = mime,
            dateAdded = now,
            customThumbnailUri = if (hasThumb) Uri.fromFile(thumbFile).toString() else null,
            category = "Private",
            isHidden = true
        )
        videoDao.insertVideo(vaultVideo)
        vaultVideo
    }

    private fun findUniqueMediaStoreDisplayName(baseFilename: String, relativePath: String): String {
        val baseStem = baseFilename.substringBeforeLast('.').ifBlank { "Video" }
        val ext = baseFilename.substringAfterLast('.', "mp4").ifBlank { "mp4" }
        val existingNames = HashSet<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val cleanRel = relativePath.trimEnd('/')
                val withTrailingSlash = "$cleanRel/"
                val projection = arrayOf(MediaStore.Video.Media.DISPLAY_NAME)
                val selection = "${MediaStore.Video.Media.RELATIVE_PATH} = ? OR ${MediaStore.Video.Media.RELATIVE_PATH} = ?"
                val selectionArgs = arrayOf(withTrailingSlash, cleanRel)
                context.contentResolver.query(
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    projection,
                    selection,
                    selectionArgs,
                    null
                )?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                    while (cursor.moveToNext()) {
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.let { existingNames.add(it.lowercase(Locale.ROOT)) }
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        var candidate = "$baseStem.$ext"
        var index = 1
        while (existingNames.contains(candidate.lowercase(Locale.ROOT))) {
            candidate = "${baseStem}_${index++}.$ext"
        }
        return candidate
    }

    fun findUniqueFileInDir(dir: File, baseFilename: String): File {
        val baseStem = baseFilename.substringBeforeLast('.').ifBlank { "Video" }
        val ext = baseFilename.substringAfterLast('.', "mp4").ifBlank { "mp4" }
        var candidate = File(dir, "$baseStem.$ext")
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "${baseStem}_${index++}.$ext")
        }
        return candidate
    }

    private fun resolvePreQRestoreDirectory(originalFolderPath: String?): File {
        val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val raw = originalFolderPath?.trim().orEmpty()
        if (raw.isNotBlank()) {
            val lower = raw.lowercase(Locale.ROOT)
            val isRestricted = lower == "internal storage" ||
                lower == "private vault" ||
                lower == "restored_videos" ||
                lower.endsWith("/restored_videos") ||
                lower.contains("secure_vault") ||
                lower.contains("/android/") ||
                lower.startsWith("android/") ||
                lower.contains(context.filesDir.absolutePath.lowercase(Locale.ROOT)) ||
                lower.contains(context.cacheDir.absolutePath.lowercase(Locale.ROOT))
            if (!isRestricted) {
                val candidate = if (raw.startsWith("/")) {
                    val f = File(raw)
                    val ext = f.extension.lowercase(Locale.ROOT)
                    if (ext in KNOWN_VIDEO_EXTENSIONS) f.parentFile else f
                } else {
                    File(Environment.getExternalStorageDirectory(), raw)
                }
                if (candidate != null && (candidate.exists() || candidate.mkdirs()) && candidate.canWrite()) {
                    return candidate
                }
            }
        }
        if (!moviesDir.exists()) moviesDir.mkdirs()
        return moviesDir
    }

    private fun getAvailableDestinationBytes(): Long {
        val probeDirs = listOfNotNull(
            runCatching { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES) }.getOrNull(),
            runCatching { Environment.getExternalStorageDirectory() }.getOrNull(),
            context.filesDir
        )
        for (dir in probeDirs) {
            val existing = generateSequence(dir) { it.parentFile }.firstOrNull { it.exists() } ?: continue
            val available = runCatching { StatFs(existing.absolutePath).availableBytes }.getOrNull()
            if (available != null && available > 0L) {
                return available
            }
        }
        return Long.MAX_VALUE
    }

    private fun insertPendingMediaStoreVideo(
        displayName: String,
        mimeType: String,
        relativePath: String
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, mimeType)
            put(MediaStore.Video.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        return runCatching {
            context.contentResolver.insert(collection, values)
        }.getOrNull()
    }

    // 7. Restore Video from Vault back to Original Folder or Movies (Direct 4 MB block cipher, Zero Restored_Videos, Duplicate-safe, Cancellable)
    suspend fun restoreVideoToGallery(
        vaultVideo: VideoEntity,
        onProgress: (Float) -> Unit = {}
    ): Boolean = restoreVideoToGalleryDetailed(vaultVideo, onProgress = onProgress).success

    suspend fun restoreVideoToGalleryDetailed(
        vaultVideo: VideoEntity,
        ioBuffers: CipherIoBuffers = CipherIoBuffers(),
        onProgress: (Float) -> Unit = {},
        onBytesProgress: (bytesProcessed: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): VaultRestoreOutcome = withContext(Dispatchers.IO) {
        val originalMeta = readOriginalMetadata(vaultVideo)
        val restoredTitle = originalMeta?.originalTitle?.takeIf { it.isNotBlank() } ?: vaultVideo.title
        val restoredDateAdded = originalMeta?.originalDateAdded?.takeIf { it > 0L }
            ?: vaultVideo.dateAdded.takeIf { it > 0L }
            ?: System.currentTimeMillis()
        val restoredPlaybackPos = vaultVideo.playbackPosition.takeIf { it > 0L }
            ?: originalMeta?.originalPlaybackPosition
            ?: 0L
        val restoredLastPlayed = vaultVideo.lastPlayed.takeIf { it > 0L }
            ?: originalMeta?.originalLastPlayed
            ?: 0L

        val encryptedFile = resolveEncryptedVideoFile(vaultVideo)
        if (encryptedFile == null || !encryptedFile.name.endsWith(".enc", ignoreCase = true)) {
            if (!vaultVideo.uri.endsWith(".enc", ignoreCase = true)) {
                val targetFolderName = resolveFolderDisplayName(
                    relativePath = resolveRestoreRelativePath(originalMeta?.originalFolderPath ?: vaultVideo.folderPath),
                    fallbackName = originalMeta?.originalFolderName ?: vaultVideo.folderName
                )
                val preferredCat = originalMeta?.originalCategory?.takeIf {
                    it.isNotBlank() && !it.equals("Private", ignoreCase = true)
                } ?: vaultVideo.category.takeIf {
                    it.isNotBlank() && !it.equals("Private", ignoreCase = true)
                } ?: Environment.DIRECTORY_MOVIES
                val restoredEntity = vaultVideo.copy(
                    title = restoredTitle,
                    folderName = targetFolderName,
                    isHidden = false,
                    category = preferredCat,
                    playbackPosition = restoredPlaybackPos,
                    lastPlayed = restoredLastPlayed,
                    dateAdded = restoredDateAdded,
                    customThumbnailUri = vaultVideo.customThumbnailUri?.takeIf { !it.endsWith(".enc", ignoreCase = true) }
                )
                videoDao.updateVideo(restoredEntity)
                getEncryptedMetadataFile(vaultVideo).let { if (it.exists()) it.delete() }
                onProgress(1f)
                return@withContext VaultRestoreOutcome(
                    status = RestoreStatus.SUCCESS,
                    restoredVideo = restoredEntity,
                    destinationLabel = targetFolderName
                )
            }
            return@withContext VaultRestoreOutcome(
                status = RestoreStatus.SOURCE_MISSING,
                errorDetail = "Encrypted vault file not found"
            )
        }

        val requiredBytes = maxOf(encryptedFile.length(), vaultVideo.fileSize) + RESTORE_SAFETY_MARGIN_BYTES
        val availableBytes = getAvailableDestinationBytes()
        if (availableBytes < requiredBytes) {
            return@withContext VaultRestoreOutcome(
                status = RestoreStatus.INSUFFICIENT_STORAGE,
                errorDetail = "Not enough free storage space to unhide this video"
            )
        }

        val ext = vaultVideo.format.lowercase(Locale.ROOT)
            .takeIf { it.isNotBlank() && it != "unknown" && !it.equals("enc", ignoreCase = true) }
            ?: "mp4"
        val rawName = originalMeta?.originalFilename?.takeIf { it.isNotBlank() }
            ?: vaultVideo.filename.ifBlank { "$restoredTitle.$ext" }
        val cleanName = if (rawName.contains('.') && !rawName.endsWith(".enc", ignoreCase = true)) {
            rawName
        } else {
            "${rawName.substringBeforeLast('.')}.$ext"
        }
        val normalizedMime = vaultVideo.mimeType
            .takeIf { it.startsWith("video/") && !it.contains('*') }
            ?: "video/mp4"

        var targetRelPath = resolveRestoreRelativePath(originalMeta?.originalFolderPath ?: vaultVideo.folderPath)
        var inputStream: FileInputStream? = null
        var rawOutputStream: OutputStream? = null
        var insertedMediaUri: Uri? = null
        var actualRestoredName: String = cleanName
        var actualRestoredMime: String = normalizedMime
        var legacyRestoredFile: File? = null

        try {
            inputStream = FileInputStream(encryptedFile)
            val iv = ByteArray(GCM_IV_LENGTH_BYTES)
            if (!readExactBytes(inputStream, iv)) {
                return@withContext VaultRestoreOutcome(
                    status = RestoreStatus.FAILED,
                    errorDetail = "Vault header is corrupted"
                )
            }

            val secretKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var uniqueName = findUniqueMediaStoreDisplayName(cleanName, targetRelPath)
                actualRestoredName = uniqueName
                insertedMediaUri = insertPendingMediaStoreVideo(uniqueName, normalizedMime, targetRelPath)

                // If OEM Scoped Storage rejected the original relative path, fall back directly to Movies
                if (insertedMediaUri == null && targetRelPath != Environment.DIRECTORY_MOVIES) {
                    targetRelPath = Environment.DIRECTORY_MOVIES
                    uniqueName = findUniqueMediaStoreDisplayName(cleanName, targetRelPath)
                    actualRestoredName = uniqueName
                    insertedMediaUri = insertPendingMediaStoreVideo(uniqueName, normalizedMime, targetRelPath)
                }

                // If device MediaStore rejected a non-standard video MIME type, fall back to video/mp4
                if (insertedMediaUri == null && normalizedMime != "video/mp4") {
                    val fallbackName = "${uniqueName.substringBeforeLast('.')}.mp4"
                    actualRestoredName = findUniqueMediaStoreDisplayName(fallbackName, targetRelPath)
                    actualRestoredMime = "video/mp4"
                    insertedMediaUri = insertPendingMediaStoreVideo(actualRestoredName, "video/mp4", targetRelPath)
                }

                val targetUri = insertedMediaUri ?: return@withContext VaultRestoreOutcome(
                    status = RestoreStatus.FAILED,
                    errorDetail = "Unable to create destination entry in gallery"
                )
                rawOutputStream = context.contentResolver.openOutputStream(targetUri)
                    ?: return@withContext VaultRestoreOutcome(
                        status = RestoreStatus.FAILED,
                        errorDetail = "Unable to open destination output stream"
                    )
            } else {
                val targetFolder = resolvePreQRestoreDirectory(originalMeta?.originalFolderPath ?: vaultVideo.folderPath)
                val targetFile = findUniqueFileInDir(targetFolder, cleanName)
                legacyRestoredFile = targetFile
                actualRestoredName = targetFile.name
                rawOutputStream = FileOutputStream(targetFile)
            }

            val totalBytes = maxOf(vaultVideo.fileSize, encryptedFile.length() - GCM_IV_LENGTH_BYTES)
            val decryptedBytesCount = streamCipherDecrypt(
                inputStream = inputStream,
                outputStream = rawOutputStream,
                cipher = cipher,
                totalBytes = totalBytes,
                buffers = ioBuffers,
                maxProgress = 0.99f,
                onProgress = onProgress,
                onBytesProgress = onBytesProgress
            )
            rawOutputStream.close()
            rawOutputStream = null

            currentCoroutineContext().ensureActive()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && insertedMediaUri != null) {
                val publishValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                context.contentResolver.update(insertedMediaUri, publishValues, null, null)
            } else if (legacyRestoredFile != null) {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(legacyRestoredFile.absolutePath),
                    arrayOf(actualRestoredMime),
                    null
                )
            }

            // Delete encrypted vault file + encrypted thumbnail + encrypted metadata only after publish succeeds
            encryptedFile.delete()
            getEncryptedThumbnailFile(vaultVideo).let { if (it.exists()) it.delete() }
            getEncryptedMetadataFile(vaultVideo).let { if (it.exists()) it.delete() }
            vaultVideo.customThumbnailUri?.let { thumbUriStr ->
                Uri.parse(thumbUriStr).path?.let { File(it).delete() }
            }

            val mediaId = insertedMediaUri?.let { uri ->
                runCatching { ContentUris.parseId(uri) }.getOrDefault(-1L)
            } ?: -1L
            val hasScanPerm = PermissionCoordinator.inspect(context).canScanMedia
            val cleanStemId = sanitizeVaultId(vaultVideo.id.removePrefix("vault_"))
            val restoredId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasScanPerm && mediaId > 0L) {
                "ms_$mediaId"
            } else {
                "restored_$cleanStemId"
            }
            val restoredUriStr = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaId > 0L ->
                    ContentUris.withAppendedId(
                        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
                        mediaId
                    ).toString()
                insertedMediaUri != null -> insertedMediaUri.toString()
                legacyRestoredFile != null -> Uri.fromFile(legacyRestoredFile).toString()
                else -> vaultVideo.uri
            }
            val restoredFolderPath = legacyRestoredFile?.parentFile?.absolutePath ?: targetRelPath
            val restoredFolderName = legacyRestoredFile?.parentFile?.name?.takeIf {
                it.isNotBlank() && !it.equals("Restored_Videos", ignoreCase = true)
            } ?: resolveFolderDisplayName(targetRelPath, originalMeta?.originalFolderName)

            val restoredCategory = originalMeta?.originalCategory?.takeIf {
                it.isNotBlank() && !it.equals("Private", ignoreCase = true)
            } ?: vaultVideo.category.takeIf {
                it.isNotBlank() && !it.equals("Private", ignoreCase = true)
            } ?: MediaStoreScanner(context).categorizeVideo(
                filename = actualRestoredName,
                folderName = restoredFolderName,
                duration = vaultVideo.duration,
                width = vaultVideo.width,
                height = vaultVideo.height,
                folderPath = restoredFolderPath,
                title = restoredTitle,
                mimeType = actualRestoredMime
            )

            val restoredEntity = vaultVideo.copy(
                id = restoredId,
                uri = restoredUriStr,
                title = restoredTitle,
                filename = actualRestoredName,
                folderPath = restoredFolderPath,
                folderName = restoredFolderName,
                fileSize = decryptedBytesCount.takeIf { it > 0L } ?: vaultVideo.fileSize,
                format = actualRestoredName.substringAfterLast('.', ext).uppercase(Locale.ROOT),
                mimeType = actualRestoredMime,
                dateAdded = restoredDateAdded,
                customThumbnailUri = null,
                category = restoredCategory,
                playbackPosition = restoredPlaybackPos,
                lastPlayed = restoredLastPlayed,
                isHidden = false,
                isTrashed = false,
                trashedAt = 0L
            )
            database.withTransaction {
                videoDao.deleteVideoById(vaultVideo.id)
                historyDao.deleteHistoryForVideo(vaultVideo.id)
                videoDao.insertVideo(restoredEntity)
            }
            onProgress(1f)
            VaultRestoreOutcome(
                status = RestoreStatus.SUCCESS,
                restoredVideo = restoredEntity,
                destinationLabel = restoredFolderName
            )
        } catch (ce: CancellationException) {
            try { rawOutputStream?.close() } catch (_: Exception) {}
            insertedMediaUri?.let {
                try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {}
            }
            legacyRestoredFile?.delete()
            throw ce
        } catch (e: Exception) {
            e.printStackTrace()
            try { rawOutputStream?.close() } catch (_: Exception) {}
            insertedMediaUri?.let {
                try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {}
            }
            legacyRestoredFile?.delete()
            VaultRestoreOutcome(
                status = RestoreStatus.FAILED,
                errorDetail = e.message ?: "Decryption failed"
            )
        } finally {
            try { inputStream?.close() } catch (_: Exception) {}
            try { rawOutputStream?.close() } catch (_: Exception) {}
        }
    }

    // 8. Permanently Delete Vault Video + Encrypted Thumbnail + Metadata
    suspend fun deleteVaultVideo(vaultVideo: VideoEntity): Boolean = withContext(Dispatchers.IO) {
        try {
            val encFile = File(Uri.parse(vaultVideo.uri).path ?: "")
            if (encFile.exists()) {
                encFile.delete()
            }
            getEncryptedThumbnailFile(vaultVideo).let {
                if (it.exists()) it.delete()
            }
            getEncryptedMetadataFile(vaultVideo).let {
                if (it.exists()) it.delete()
            }
            vaultVideo.customThumbnailUri?.let { thumbUriStr ->
                Uri.parse(thumbUriStr).path?.let { path ->
                    val f = File(path)
                    if (f.exists()) f.delete()
                }
            }
            videoDao.deleteVideoById(vaultVideo.id)
            historyDao.deleteHistoryForVideo(vaultVideo.id)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    // 9. Total Vault Size Calculation (IO-safe)
    suspend fun getVaultSizeBytes(): Long = withContext(Dispatchers.IO) {
        vaultDirectory.listFiles()?.sumOf { it.length() } ?: 0L
    }
}

