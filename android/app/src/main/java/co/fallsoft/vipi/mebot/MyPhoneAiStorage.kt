package co.fallsoft.vipi.mebot

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Collections
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Injectable AES-GCM cipher boundary so JVM unit tests exercise real encryption round-trips. */
internal interface MyPhoneAiCipher {
    fun encrypt(plaintext: ByteArray): ByteArray

    fun decrypt(ciphertext: ByteArray): ByteArray?

    fun deleteKey()
}

internal class AndroidKeyStoreMyPhoneCipher(private val alias: String = KEYSTORE_ALIAS) :
    MyPhoneAiCipher {
    private val lock = Any()

    private fun existingKey(): SecretKey? {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey =
        synchronized(lock) {
            existingKey()
                ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                    .apply {
                        init(
                            KeyGenParameterSpec.Builder(
                                    alias,
                                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                                )
                                .setKeySize(256)
                                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                                .build()
                        )
                    }
                    .generateKey()
        }

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + encrypted.size).also { out ->
            out[0] = iv.size.toByte()
            System.arraycopy(iv, 0, out, 1, iv.size)
            System.arraycopy(encrypted, 0, out, 1 + iv.size, encrypted.size)
        }
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray? {
        if (ciphertext.size < 2) return null
        val ivLength = ciphertext[0].toInt() and 0xFF
        if (ivLength !in 12..16 || ciphertext.size <= 1 + ivLength) return null
        val key = synchronized(lock) { existingKey() } ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(GCM_TAG_BITS, ciphertext, 1, ivLength),
            )
            cipher.doFinal(ciphertext, 1 + ivLength, ciphertext.size - 1 - ivLength)
        } catch (_: Throwable) {
            null
        }
    }

    override fun deleteKey() {
        synchronized(lock) {
            try {
                KeyStore.getInstance("AndroidKeyStore").apply {
                    load(null)
                    if (containsAlias(alias)) deleteEntry(alias)
                }
            } catch (error: Throwable) {
                java.util.logging.Logger.getLogger("MyPhoneAiStore")
                    .warning("Failed deleting KeyStore entry: ${error.javaClass.simpleName}")
            }
        }
    }

    companion object {
        const val KEYSTORE_ALIAS = "co.fallsoft.vipi.my_phone_ai"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}

/** In-memory AES-GCM cipher for real JVM unit tests without mocking encryption. */
internal class JvmAesGcmMyPhoneCipher(private var key: SecretKey? = generateKey()) :
    MyPhoneAiCipher {
    private val random = SecureRandom()

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val activeKey = key ?: generateKey().also { key = it }
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, activeKey, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + encrypted.size).also { out ->
            out[0] = iv.size.toByte()
            System.arraycopy(iv, 0, out, 1, iv.size)
            System.arraycopy(encrypted, 0, out, 1 + iv.size, encrypted.size)
        }
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray? {
        val activeKey = key ?: return null
        if (ciphertext.size < 2) return null
        val ivLength = ciphertext[0].toInt() and 0xFF
        if (ivLength !in 12..16 || ciphertext.size <= 1 + ivLength) return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                activeKey,
                GCMParameterSpec(128, ciphertext, 1, ivLength),
            )
            cipher.doFinal(ciphertext, 1 + ivLength, ciphertext.size - 1 - ivLength)
        } catch (_: Throwable) {
            null
        }
    }

    override fun deleteKey() {
        key = null
    }

    companion object {
        private fun generateKey(): SecretKey =
            KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    }
}

/** Encrypted local media blob manager enforcing safe basename validation and temp-file cleanup. */
internal class MyPhoneAiMediaBlobStore(
    private val mediaDirProvider: () -> File,
    private val cipher: MyPhoneAiCipher,
    private val cacheDirProvider: (() -> File)? = null,
) {
    private val tempPlaybackFiles: MutableSet<File> = Collections.synchronizedSet(HashSet())

    private fun resolveSafeMediaFile(relativePath: String): File? {
        if (!MyPhoneAiPromptPolicy.isSafeAttachmentRelativePath(relativePath)) return null
        val dir = mediaDirProvider()
        val candidate = File(dir, relativePath)
        val dirPrefix = dir.canonicalPath + File.separator
        return if (candidate.canonicalPath.startsWith(dirPrefix)) candidate else null
    }

    fun write(relativePath: String, plaintext: ByteArray): Boolean {
        val target = resolveSafeMediaFile(relativePath) ?: return false
        return try {
            val dir = mediaDirProvider()
            if (!dir.exists()) dir.mkdirs()
            val encrypted = cipher.encrypt(plaintext)
            val tmpFile = File(dir, "$relativePath.tmp")
            FileOutputStream(tmpFile).use { stream ->
                stream.write(encrypted)
                stream.fd.sync()
            }
            if (!tmpFile.renameTo(target)) {
                target.delete()
                check(tmpFile.renameTo(target)) { "Failed committing encrypted media blob" }
            }
            true
        } catch (error: Throwable) {
            java.util.logging.Logger.getLogger("MyPhoneAiStore")
                .warning("Failed writing local My Phone media: ${error.javaClass.simpleName}")
            false
        }
    }

    fun read(relativePath: String): ByteArray? {
        val target = resolveSafeMediaFile(relativePath) ?: return null
        if (!target.isFile) return null
        return try {
            cipher.decrypt(target.readBytes())
        } catch (error: Throwable) {
            java.util.logging.Logger.getLogger("MyPhoneAiStore")
                .warning("Failed reading local My Phone media: ${error.javaClass.simpleName}")
            null
        }
    }

    fun delete(relativePath: String): Boolean {
        val target = resolveSafeMediaFile(relativePath) ?: return false
        return if (target.exists()) target.delete() else false
    }

    fun stageTempPlaybackFile(attachment: MyPhoneAiAttachment, cacheDir: File): File? {
        val bytes = read(attachment.relativePath) ?: return null
        val playbackDir = File(cacheDir, MyPhoneAiStore.PLAYBACK_TEMP_DIR_NAME)
        if (!playbackDir.exists()) playbackDir.mkdirs()
        val ext = MyPhoneAiStore.extensionForMime(attachment.mimeType, "bin")
        val tmp = File(playbackDir, "play_${UUID.randomUUID()}.$ext")
        return try {
            FileOutputStream(tmp).use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            tempPlaybackFiles.add(tmp)
            tmp
        } catch (error: Throwable) {
            tmp.delete()
            java.util.logging.Logger.getLogger("MyPhoneAiStore")
                .warning("Failed staging temp playback file: ${error.javaClass.simpleName}")
            null
        }
    }

    fun wipeAll() {
        wipeTempPlaybackFiles()
        cacheDirProvider?.invoke()?.let {
            File(it, MyPhoneAiStore.PLAYBACK_TEMP_DIR_NAME).deleteRecursively()
        }
        val dir = mediaDirProvider()
        if (dir.exists()) {
            dir.listFiles()?.forEach { it.delete() }
            dir.deleteRecursively()
        }
    }

    fun wipeTempPlaybackFiles() {
        val snapshot =
            synchronized(tempPlaybackFiles) {
                val copy = tempPlaybackFiles.toList()
                tempPlaybackFiles.clear()
                copy
            }
        snapshot.forEach { it.delete() }
    }
}

internal data class MyPhoneAiTurnLanguage(
    val knownLanguage: String,
    val defaultTargetLanguage: String,
    val immersionEnabled: Boolean,
)

internal data class PreparedMediaTurn(
    val attachment: MyPhoneAiAttachment,
    val imagePayload: MyPhoneAiImagePayload?,
)

/** Prepares encrypted photo, voice-note, and video/video-circle payloads off the main thread. */
internal object MyPhoneAiMediaTurnPreparer {
    suspend fun preparePhoto(
        bytes: ByteArray,
        relativePath: String,
        mimeType: String,
        targetLang: String,
        knownLanguage: String,
        preprocessor: MyPhoneAiMediaPreprocessor?,
    ): PreparedMediaTurn {
        val scaledBitmap = preprocessor?.decodeAndScalePhoto(bytes, maxDimension = 1024)
        val ocrContext =
            if (scaledBitmap != null) {
                preprocessor.extractPhotoContext(scaledBitmap, knownLanguage, targetLang)
            } else {
                null
            }
        val payload =
            if (scaledBitmap != null) MyPhoneAiImagePayload(bitmap = scaledBitmap)
            else MyPhoneAiImagePayload(jpegBytes = bytes)
        return PreparedMediaTurn(
            attachment =
                MyPhoneAiAttachment(
                    kind = MyPhoneAiAttachmentKind.PHOTO,
                    relativePath = relativePath,
                    mimeType = mimeType,
                    durationMs = null,
                    extractedContext = ocrContext?.takeIf { it.isNotBlank() },
                ),
            imagePayload = payload,
        )
    }

    suspend fun prepareVoice(
        bytes: ByteArray,
        relativePath: String,
        mimeType: String,
        durationMs: Long,
        targetLang: String,
        knownLanguage: String,
        preprocessor: MyPhoneAiMediaPreprocessor?,
    ): PreparedMediaTurn {
        val safeDuration = durationMs.coerceAtLeast(0L)
        val transcript =
            preprocessor?.transcribeMedia(
                bytes = bytes,
                mimeType = mimeType,
                durationMs = safeDuration,
                knownLanguage = knownLanguage,
                targetLanguage = targetLang,
            )
        return PreparedMediaTurn(
            attachment =
                MyPhoneAiAttachment(
                    kind = MyPhoneAiAttachmentKind.VOICE_NOTE,
                    relativePath = relativePath,
                    mimeType = mimeType,
                    durationMs = safeDuration,
                    extractedContext = transcript?.takeIf { it.isNotBlank() },
                ),
            imagePayload = null,
        )
    }

    suspend fun prepareVideo(
        bytes: ByteArray,
        relativePath: String,
        mimeType: String,
        kind: MyPhoneAiAttachmentKind,
        durationMsHint: Long?,
        targetLang: String,
        knownLanguage: String,
        preprocessor: MyPhoneAiMediaPreprocessor?,
    ): PreparedMediaTurn {
        val meta = preprocessor?.extractVideoMetadata(bytes, mimeType) ?: MyPhoneAiVideoMetadata()
        val resolvedDuration = (meta.durationMs ?: durationMsHint)?.coerceAtLeast(0L)
        val visualText =
            if (meta.keyframe != null && preprocessor != null) {
                preprocessor.extractPhotoContext(meta.keyframe, knownLanguage, targetLang)
            } else {
                null
            }
        val audioText =
            preprocessor?.transcribeMedia(
                bytes = bytes,
                mimeType = mimeType,
                durationMs = resolvedDuration ?: 0L,
                knownLanguage = knownLanguage,
                targetLanguage = targetLang,
            )
        val combinedContext = MyPhoneAiStore.combineVideoContext(audioText, visualText)
        val payload = meta.keyframe?.let { MyPhoneAiImagePayload(bitmap = it) }
        return PreparedMediaTurn(
            attachment =
                MyPhoneAiAttachment(
                    kind = kind,
                    relativePath = relativePath,
                    mimeType = mimeType,
                    durationMs = resolvedDuration,
                    extractedContext = combinedContext,
                ),
            imagePayload = payload,
        )
    }
}

/** Atomic encrypted thread JSON persistence helper isolated from [MyPhoneAiStore] state. */
internal object MyPhoneAiThreadFileStore {
    fun read(threadFile: File, cipher: MyPhoneAiCipher): MyPhoneAiThreadRecord? {
        if (!threadFile.exists()) return null
        return try {
            val plaintext = cipher.decrypt(threadFile.readBytes()) ?: return null
            MyPhoneAiCodec.decode(plaintext.toString(Charsets.UTF_8))
        } catch (error: Throwable) {
            java.util.logging.Logger.getLogger("MyPhoneAiStore")
                .warning("Failed reading local My Phone thread: ${error.javaClass.simpleName}")
            null
        }
    }

    fun writeAtomically(
        storageDir: File,
        threadFile: File,
        cipher: MyPhoneAiCipher,
        record: MyPhoneAiThreadRecord,
    ) {
        try {
            if (!storageDir.exists()) storageDir.mkdirs()
            val encoded = MyPhoneAiCodec.encode(record).toByteArray(Charsets.UTF_8)
            val encrypted = cipher.encrypt(encoded)
            val tmpFile = File(storageDir, "${MyPhoneAiStore.THREAD_FILE_NAME}.tmp")
            FileOutputStream(tmpFile).use { stream ->
                stream.write(encrypted)
                stream.fd.sync()
            }
            if (!tmpFile.renameTo(threadFile)) {
                threadFile.delete()
                tmpFile.renameTo(threadFile)
            }
        } catch (error: Throwable) {
            java.util.logging.Logger.getLogger("MyPhoneAiStore")
                .warning("Failed writing local My Phone thread: ${error.javaClass.simpleName}")
        }
    }
}
