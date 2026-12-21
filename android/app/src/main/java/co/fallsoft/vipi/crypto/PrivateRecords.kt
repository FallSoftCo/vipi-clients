package co.fallsoft.vipi.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

internal interface PrivateRecordKeyProvider {
    fun getKey(alias: String): SecretKey?

    fun generateKey(alias: String): SecretKey

    fun deleteKey(alias: String) {}
}

internal interface PrivateRecordStorage {
    fun readAtomic(baseFile: File): ByteArray

    fun writeAtomic(baseFile: File, bytes: ByteArray, syncDirectory: () -> Unit)

    fun syncDirectory(directory: File)
}

private object AndroidPrivateRecordKeyProvider : PrivateRecordKeyProvider {
    override fun getKey(alias: String): SecretKey? {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias, null) as? SecretKey
    }

    override fun generateKey(alias: String): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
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

    override fun deleteKey(alias: String) {
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry(alias)
            }
        }
    }
}

private object AndroidPrivateRecordStorage : PrivateRecordStorage {
    override fun readAtomic(baseFile: File): ByteArray = AtomicFile(baseFile).readFully()

    override fun writeAtomic(baseFile: File, bytes: ByteArray, syncDirectory: () -> Unit) {
        val target = AtomicFile(baseFile)
        var stream: FileOutputStream? = null
        var finishStarted = false
        try {
            stream = target.startWrite()
            stream.write(bytes)
            // AtomicFile.finishWrite logs sync/rename failures rather than throwing.
            // Our explicit sync must succeed before it may attempt activation.
            stream.fd.sync()
            finishStarted = true
            target.finishWrite(stream)
            syncDirectory()
        } catch (failure: Exception) {
            if (!finishStarted && stream != null) runCatching { target.failWrite(stream) }
            throw failure
        }
    }

    override fun syncDirectory(directory: File) {
        val descriptor = Os.open(directory.path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(descriptor)
        } catch (failure: Exception) {
            runCatching { Os.close(descriptor) }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
        Os.close(descriptor)
    }
}

internal enum class PrivateRecordCommitState {
    NOT_COMMITTED,
    COMMITTED_DURABILITY_UNCERTAIN,
    UNKNOWN,
}

internal class PrivateRecordKeyLostException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

internal class PrivateRecordWriteFailure(
    val commitState: PrivateRecordCommitState,
    cause: Exception,
) : IOException("Private record write could not be confirmed: $commitState", cause)

/**
 * Authenticated local records. Success requires explicit sync and exact ciphertext readback. The
 * wrapping key never leaves Android Keystore.
 */
internal class PrivateRecords
internal constructor(
    private val directoryProvider: () -> File,
    private val keyProvider: PrivateRecordKeyProvider = AndroidPrivateRecordKeyProvider,
    private val storage: PrivateRecordStorage = AndroidPrivateRecordStorage,
) {
    internal constructor(
        directory: File,
        keyProvider: PrivateRecordKeyProvider = AndroidPrivateRecordKeyProvider,
        storage: PrivateRecordStorage = AndroidPrivateRecordStorage,
    ) : this(directoryProvider = { directory }, keyProvider = keyProvider, storage = storage)

    constructor(
        context: Context
    ) : this(directoryProvider = { File(context.noBackupFilesDir, "private-records") })

    private val alias = "co.fallsoft.vipi.private.v1"
    private val resolvedDirectory: File by
        lazy(LazyThreadSafetyMode.PUBLICATION) { directoryProvider() }
    internal val storeKey: String by
        lazy(LazyThreadSafetyMode.PUBLICATION) { resolvedDirectory.canonicalPath }

    private inline fun <T> withRecordLock(block: (File) -> T): T {
        val dir = resolvedDirectory
        val lock = locks.getOrPut(storeKey) { Any() }
        return synchronized(lock) { block(dir) }
    }

    companion object {
        private val locks = ConcurrentHashMap<String, Any>()

        internal fun isUnrecoverableKeyStoreFailure(error: Throwable): Boolean =
            generateSequence<Throwable>(error) { it.cause }
                .any { cause ->
                    cause is PrivateRecordKeyLostException ||
                        cause is AEADBadTagException ||
                        cause is KeyPermanentlyInvalidatedException ||
                        cause is UnrecoverableKeyException
                }
    }

    private fun currentBytes(baseFile: File): ByteArray? {
        if (!baseFile.exists()) return null
        require(baseFile.length() <= 65_536)
        return baseFile.readBytes()
    }

    private fun hasEncryptedRecords(directory: File): Boolean =
        directory.listFiles()?.any { it.isFile && !it.name.endsWith(".new") } == true

    private fun key(directory: File): SecretKey {
        keyProvider.getKey(alias)?.let {
            return it
        }
        if (hasEncryptedRecords(directory)) {
            throw PrivateRecordKeyLostException(
                "Keystore key '$alias' is unavailable while encrypted private records exist"
            )
        }
        return keyProvider.generateKey(alias)
    }

    /**
     * Purges undecryptable orphaned `private-records` files and regenerates the KeyStore key after
     * an unrecoverable Android KeyStore loss (`AEADBadTagException`, invalidated alias, or missing
     * alias), ONLY when no readable `account-deletion` receipt blocks reset.
     */
    fun recoverLostKeyStore(): Boolean = withRecordLock { directory ->
        val deletionBase = recordFile(directory, "account-deletion")
        val deletionBackup = File("${deletionBase.path}.bak")
        if (deletionBase.exists() || deletionBackup.exists()) {
            val readableDeletion = runCatching { read("account-deletion") }.getOrNull()
            if (readableDeletion != null) return@withRecordLock false
        }
        for (file in directory.listFiles().orEmpty()) {
            if (file.isFile) {
                Files.deleteIfExists(file.toPath())
            }
        }
        runCatching { storage.syncDirectory(directory) }
        val existingKey = runCatching { keyProvider.getKey(alias) }.getOrNull()
        val usable =
            existingKey != null &&
                runCatching {
                        Cipher.getInstance("AES/GCM/NoPadding")
                            .init(Cipher.ENCRYPT_MODE, existingKey)
                        true
                    }
                    .getOrDefault(false)
        if (!usable) {
            keyProvider.deleteKey(alias)
            keyProvider.generateKey(alias)
        }
        true
    }

    private fun recordFile(directory: File, name: String): File {
        require(name.matches(Regex("[a-z0-9-]{1,80}")))
        return File(directory, name)
    }

    fun write(name: String, value: JSONObject): Unit = withRecordLock { directory ->
        if (!directory.isDirectory) directory.mkdirs()
        val cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, key(directory))
                updateAAD(name.toByteArray())
            }
        val bytes =
            byteArrayOf(1) +
                cipher.iv +
                cipher.doFinal(value.toString().toByteArray(Charsets.UTF_8))
        require(bytes.size in 30..65_536)
        val baseFile = recordFile(directory, name)
        val previous = currentBytes(baseFile)
        try {
            storage.writeAtomic(baseFile, bytes) { storage.syncDirectory(directory) }
            check(currentBytes(baseFile)?.contentEquals(bytes) == true) {
                "Private record activation readback failed"
            }
        } catch (failure: Exception) {
            val observation = runCatching { currentBytes(baseFile) }
            val current = observation.getOrNull()
            val state =
                when {
                    observation.isFailure -> PrivateRecordCommitState.UNKNOWN
                    current?.contentEquals(bytes) == true ->
                        PrivateRecordCommitState.COMMITTED_DURABILITY_UNCERTAIN
                    (current == null && previous == null) ||
                        (current != null && previous != null && current.contentEquals(previous)) ->
                        PrivateRecordCommitState.NOT_COMMITTED
                    else -> PrivateRecordCommitState.UNKNOWN
                }
            throw PrivateRecordWriteFailure(state, failure)
        }
    }

    fun read(name: String): JSONObject? = withRecordLock { directory ->
        val baseFile = recordFile(directory, name)
        val backupFile = File("${baseFile.path}.bak")
        if (!baseFile.exists() && !backupFile.exists()) return@withRecordLock null
        val bytes = storage.readAtomic(baseFile)
        require(bytes.size in 30..65_536 && bytes[0] == 1.toByte())
        val cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(
                    Cipher.DECRYPT_MODE,
                    key(directory),
                    GCMParameterSpec(128, bytes.copyOfRange(1, 13)),
                )
                updateAAD(name.toByteArray())
            }
        JSONObject(cipher.doFinal(bytes.copyOfRange(13, bytes.size)).toString(Charsets.UTF_8))
    }

    fun remove(name: String): Unit = withRecordLock { directory ->
        val base = recordFile(directory, name)
        if (!directory.exists()) return@withRecordLock
        // A failed sidecar deletion must leave the authoritative record available
        // to a newly opened account-deletion coordinator so it can retry.
        val paths =
            listOf(File(base.path + ".new"), File(base.path + ".bak"), base).map { it.toPath() }
        for (path in paths) {
            Files.deleteIfExists(path)
            check(!Files.exists(path, NOFOLLOW_LINKS)) { "Private record could not be removed" }
        }
        storage.syncDirectory(directory)
        check(paths.none { Files.exists(it, NOFOLLOW_LINKS) }) {
            "Private record removal could not be confirmed"
        }
    }
}
