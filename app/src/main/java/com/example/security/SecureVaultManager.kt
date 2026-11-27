package com.example.security

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.RequiresApi
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import java.io.*
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureVaultManager(private val context: Context) {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "ToWatchVaultMasterKey"
        private const val AES_GCM_NOPADDING = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val BUFFER_SIZE = 64 * 1024 // 64 KB streaming buffer

        @Volatile
        private var instance: SecureVaultManager? = null

        fun getInstance(context: Context): SecureVaultManager {
            return instance ?: synchronized(this) {
                instance ?: SecureVaultManager(context.applicationContext).also { instance = it }
            }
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

    // 1. Android Keystore Key Management
    private fun getOrCreateMasterKey(): SecretKey {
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

        if (storedHash.isEmpty()) {
            // No PIN configured yet, allow setting
            savePin(pin)
            return true
        }

        // Support backward compatibility if salt is empty (legacy plaintext)
        if (storedSalt.isEmpty()) {
            if (storedHash == pin) {
                // Seamlessly migrate legacy plaintext to salted hash
                savePin(pin)
                return true
            }
            return false
        }

        val computedHash = hashPin(pin, storedSalt)
        return computedHash == storedHash
    }

    // 3. Biometric Support
    fun isBiometricSupported(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bm = context.getSystemService(BiometricManager::class.java)
            bm?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            @Suppress("DEPRECATION")
            val fm = context.getSystemService(Context.FINGERPRINT_SERVICE) as? android.hardware.fingerprint.FingerprintManager
            fm?.isHardwareDetected == true && fm.hasEnrolledFingerprints()
        } else {
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    fun showBiometricPrompt(
        activity: Activity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle("Unlock Private Vault")
                .setSubtitle("Verify identity to access hidden videos")
                .setDescription("Use fingerprint or facial recognition")
                .setNegativeButton("Use PIN", activity.mainExecutor) { _, _ ->
                    onError("Cancelled by user")
                }
                .build()

            prompt.authenticate(CancellationSignal(), activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    super.onAuthenticationError(errorCode, errString)
                    onError(errString?.toString() ?: "Authentication failed")
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    onError("Recognition failed. Please try again.")
                }
            })
        } catch (e: Exception) {
            onError("Biometric authentication unavailable: ${e.localizedMessage}")
        }
    }

    // 4. File Encryption (Streaming AES-256-GCM)
    suspend fun encryptFile(
        sourceUri: Uri,
        destFile: File,
        totalBytes: Long,
        onProgress: (Float) -> Unit = {}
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
            // 1. Write the 12-byte IV at the beginning of the file
            outputStream.write(iv)

            // 2. Stream through CipherOutputStream
            val cipherOut = CipherOutputStream(outputStream, cipher)
            val buffer = ByteArray(BUFFER_SIZE)
            var bytesRead: Int
            var totalRead = 0L

            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                cipherOut.write(buffer, 0, bytesRead)
                totalRead += bytesRead
                if (totalBytes > 0) {
                    onProgress((totalRead.toFloat() / totalBytes).coerceIn(0f, 1f))
                }
            }
            cipherOut.flush()
            cipherOut.close()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            destFile.delete()
            false
        } finally {
            try { inputStream?.close() } catch (_: Exception) {}
            try { outputStream?.close() } catch (_: Exception) {}
        }
    }

    // 5. Decryption for Playback
    suspend fun prepareVideoForPlayback(vaultVideo: VideoEntity): File? = withContext(Dispatchers.IO) {
        val encryptedFile = File(Uri.parse(vaultVideo.uri).path ?: return@withContext null)
        if (!encryptedFile.exists()) return@withContext null

        val tempDecrypted = File(playbackCacheDirectory, "play_${vaultVideo.id}_${System.currentTimeMillis()}.${vaultVideo.format.lowercase().ifBlank { "mp4" }}")
        tempDecrypted.deleteOnExit()

        var inputStream: FileInputStream? = null
        var outputStream: FileOutputStream? = null
        try {
            inputStream = FileInputStream(encryptedFile)

            // Read the 12-byte IV
            val iv = ByteArray(GCM_IV_LENGTH_BYTES)
            val ivRead = inputStream.read(iv)
            if (ivRead != GCM_IV_LENGTH_BYTES) return@withContext null

            val secretKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)

            val cipherIn = CipherInputStream(inputStream, cipher)
            outputStream = FileOutputStream(tempDecrypted)

            val buffer = ByteArray(BUFFER_SIZE)
            var bytesRead: Int
            while (cipherIn.read(buffer).also { bytesRead = it } != -1) {
                outputStream.write(buffer, 0, bytesRead)
            }
            outputStream.flush()
            tempDecrypted
        } catch (e: Exception) {
            e.printStackTrace()
            tempDecrypted.delete()
            null
        } finally {
            try { inputStream?.close() } catch (_: Exception) {}
            try { outputStream?.close() } catch (_: Exception) {}
        }
    }

    // Clean up temporary decrypted playback caches immediately upon locking
    fun clearPlaybackCache() {
        try {
            playbackCacheDirectory.listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    data class VaultMoveResult(
        val success: Boolean,
        val pendingDeleteIntentSender: IntentSender? = null
    )

    // 6. Move Video into Vault (Encrypt, save to database, delete original from public storage)
    suspend fun moveVideoToVault(
        video: VideoEntity,
        onProgress: (Float) -> Unit = {}
    ): VaultMoveResult = withContext(Dispatchers.IO) {
        val encFileName = "vault_${video.id}.enc"
        val destFile = File(vaultDirectory, encFileName)

        val success = encryptFile(
            sourceUri = Uri.parse(video.uri),
            destFile = destFile,
            totalBytes = video.fileSize,
            onProgress = onProgress
        )

        if (!success) return@withContext VaultMoveResult(success = false)

        // Update database: remove public video and insert hidden vault video
        val vaultVideo = video.copy(
            id = "vault_${video.id}",
            uri = Uri.fromFile(destFile).toString(),
            folderName = "Private Vault",
            folderPath = vaultDirectory.absolutePath,
            isHidden = true
        )
        videoDao.deleteVideoById(video.id)
        videoDao.insertVideo(vaultVideo)

        // Attempt to remove original file from public storage / MediaStore
        var pendingIntentSender: IntentSender? = null
        val sourceUri = Uri.parse(video.uri)
        try {
            val rawSourcePath = sourceUri.path
            if (sourceUri.scheme == "file" && !rawSourcePath.isNullOrBlank()) {
                File(rawSourcePath).delete()
            } else if (sourceUri.scheme == "content") {
                val deleted = context.contentResolver.delete(sourceUri, null, null)
                if (deleted == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    pendingIntentSender = MediaStore.createDeleteRequest(
                        context.contentResolver,
                        listOf(sourceUri)
                    ).intentSender
                }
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

        VaultMoveResult(success = true, pendingDeleteIntentSender = pendingIntentSender)
    }

    // 7. Restore Video from Vault back to Public Gallery (Scoped Storage safe on Android 10-16+)
    suspend fun restoreVideoToGallery(
        vaultVideo: VideoEntity,
        onProgress: (Float) -> Unit = {}
    ): Boolean = withContext(Dispatchers.IO) {
        val encryptedFile = File(Uri.parse(vaultVideo.uri).path ?: return@withContext false)
        if (!encryptedFile.exists()) return@withContext false

        val ext = vaultVideo.format.lowercase().ifBlank { "mp4" }
        val cleanName = vaultVideo.filename.ifBlank { "${vaultVideo.title}.$ext" }
        val mime = vaultVideo.mimeType.ifBlank { "video/mp4" }

        var inputStream: FileInputStream? = null
        var outputStream: OutputStream? = null
        var insertedMediaUri: Uri? = null
        var legacyRestoredFile: File? = null

        try {
            inputStream = FileInputStream(encryptedFile)
            val iv = ByteArray(GCM_IV_LENGTH_BYTES)
            val ivRead = inputStream.read(iv)
            if (ivRead != GCM_IV_LENGTH_BYTES) return@withContext false

            val secretKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)

            val cipherIn = CipherInputStream(inputStream, cipher)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, cleanName)
                    put(MediaStore.Video.Media.MIME_TYPE, mime)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Restored_Videos")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                insertedMediaUri = context.contentResolver.insert(collection, values)
                    ?: return@withContext false
                outputStream = context.contentResolver.openOutputStream(insertedMediaUri)
                    ?: return@withContext false
            } else {
                val publicMoviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                val targetFolder = File(publicMoviesDir, "Restored_Videos").apply { if (!exists()) mkdirs() }
                legacyRestoredFile = File(targetFolder, cleanName)
                outputStream = FileOutputStream(legacyRestoredFile)
            }

            val buffer = ByteArray(BUFFER_SIZE)
            var bytesRead: Int
            var totalRead = 0L
            val totalBytes = vaultVideo.fileSize

            while (cipherIn.read(buffer).also { bytesRead = it } != -1) {
                outputStream.write(buffer, 0, bytesRead)
                totalRead += bytesRead
                if (totalBytes > 0) {
                    onProgress((totalRead.toFloat() / totalBytes).coerceIn(0f, 1f))
                }
            }
            outputStream.flush()
            outputStream.close()
            outputStream = null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && insertedMediaUri != null) {
                val publishValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                context.contentResolver.update(insertedMediaUri, publishValues, null, null)
            } else if (legacyRestoredFile != null) {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(legacyRestoredFile.absolutePath),
                    arrayOf(mime),
                    null
                )
            }

            // Delete encrypted vault file and remove vault record
            encryptedFile.delete()
            videoDao.deleteVideoById(vaultVideo.id)

            true
        } catch (e: Exception) {
            e.printStackTrace()
            insertedMediaUri?.let {
                try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {}
            }
            legacyRestoredFile?.delete()
            false
        } finally {
            try { inputStream?.close() } catch (_: Exception) {}
            try { outputStream?.close() } catch (_: Exception) {}
        }
    }

    // 8. Permanently Delete Vault Video
    suspend fun deleteVaultVideo(vaultVideo: VideoEntity): Boolean = withContext(Dispatchers.IO) {
        try {
            val encFile = File(Uri.parse(vaultVideo.uri).path ?: "")
            if (encFile.exists()) {
                encFile.delete()
            }
            videoDao.deleteVideoById(vaultVideo.id)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    // 9. Total Vault Size Calculation
    fun getVaultSizeBytes(): Long {
        return vaultDirectory.listFiles()?.sumOf { it.length() } ?: 0L
    }
}
