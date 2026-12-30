package co.fallsoft.vipi.mebot

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

/**
 * Local encrypted, zero-network store for the `"My Phone"` on-device AI chat contact.
 *
 * Persists messages encrypted via [MyPhoneAiCipher] under `noBackupFilesDir/my_phone_local_ai_v1`
 * (strictly isolated from `MessageVault`, Signal envelopes, and backup/sync), and wipes completely
 * on `AccountDeletion.eraseLocal`.
 */
internal class MyPhoneAiStore(
    private val noBackupFilesDirProvider: () -> File,
    private val prefs: SharedPreferences? = null,
    private val cipher: MyPhoneAiCipher = AndroidKeyStoreMyPhoneCipher(),
    private val engine: MyPhoneAiEngine = MyPhoneAiEngine(),
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Main.immediate,
    deferInitialDiskRead: Boolean = false,
) : AutoCloseable {
    constructor(
        noBackupFilesDir: File,
        prefs: SharedPreferences? = null,
        cipher: MyPhoneAiCipher = AndroidKeyStoreMyPhoneCipher(),
        engine: MyPhoneAiEngine = MyPhoneAiEngine(),
        clockMs: () -> Long = System::currentTimeMillis,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
        mainDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Main.immediate,
        deferInitialDiskRead: Boolean = false,
    ) : this(
        noBackupFilesDirProvider = { noBackupFilesDir },
        prefs = prefs,
        cipher = cipher,
        engine = engine,
        clockMs = clockMs,
        ioDispatcher = ioDispatcher,
        mainDispatcher = mainDispatcher,
        deferInitialDiskRead = deferInitialDiskRead,
    )

    var availability by mutableStateOf(MyPhoneAiAvailability.UNAVAILABLE)
        private set

    var hasCheckedAvailability by mutableStateOf(false)
        private set

    var messages by mutableStateOf<List<MyPhoneAiMessage>>(emptyList())
        private set

    var isGenerating by mutableStateOf(false)
        private set

    var streamingText by mutableStateOf("")
        private set

    var isDownloading by mutableStateOf(false)
        private set

    var downloadProgressFraction by mutableStateOf<Float?>(null)
        private set

    var statusNotice by mutableStateOf<String?>(null)
        private set

    var practiceLanguageOverride by mutableStateOf<String?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private var generationJob: Job? = null
    private var downloadJob: Job? = null
    private var downloadTotalBytes: Long = 0L

    val latestMessage: MyPhoneAiMessage?
        get() = messages.lastOrNull()

    @Volatile private var resolvedNoBackupFilesDir: File? = null

    private fun resolveStorageDir(): File {
        val base =
            resolvedNoBackupFilesDir
                ?: noBackupFilesDirProvider().also { resolvedNoBackupFilesDir = it }
        return File(base, DIR_NAME)
    }

    private val storageDir: File
        get() = resolveStorageDir()

    private val threadFile: File
        get() = File(storageDir, THREAD_FILE_NAME)

    init {
        registerInstance(this)
        if (deferInitialDiskRead) {
            scope.launch {
                val loaded = withContext(ioDispatcher) { readRecordFromDisk() }
                if (loaded != null && messages.isEmpty()) {
                    messages = loaded.messages
                    practiceLanguageOverride = loaded.practiceLanguageOverride
                }
            }
        } else {
            loadFromDisk()
        }
    }

    fun effectiveTargetLanguage(defaultTargetLanguage: String): String =
        MyPhoneAiPromptPolicy.normalizeLanguageCode(practiceLanguageOverride)
            ?: MyPhoneAiPromptPolicy.normalizeLanguageCode(defaultTargetLanguage)
            ?: defaultTargetLanguage

    fun refreshAvailability() {
        scope.launch {
            val next = withContext(ioDispatcher) { engine.availability() }
            availability = next
            hasCheckedAvailability = true
            if (next != MyPhoneAiAvailability.DOWNLOADING && downloadJob?.isActive != true) {
                isDownloading = false
                downloadProgressFraction = null
            }
        }
    }

    suspend fun refreshAvailabilityNow(): MyPhoneAiAvailability {
        val next = withContext(ioDispatcher) { engine.availability() }
        availability = next
        hasCheckedAvailability = true
        return next
    }

    fun startDownload() {
        if (downloadJob?.isActive == true) return
        statusNotice = null
        downloadTotalBytes = 0L
        downloadProgressFraction = null
        isDownloading = true
        availability = MyPhoneAiAvailability.DOWNLOADING
        downloadJob = scope.launch {
            try {
                engine.downloadModel().collect { event ->
                    when (event) {
                        is MyPhoneAiDownloadEvent.Started -> {
                            downloadTotalBytes = event.totalBytes
                            downloadProgressFraction = if (event.totalBytes > 0L) 0f else null
                        }
                        is MyPhoneAiDownloadEvent.Progress -> {
                            val total = downloadTotalBytes
                            downloadProgressFraction =
                                if (total > 0L) {
                                    (event.downloadedBytes.toFloat() / total.toFloat()).coerceIn(
                                        0f,
                                        1f,
                                    )
                                } else {
                                    null
                                }
                        }
                        is MyPhoneAiDownloadEvent.Completed -> {
                            isDownloading = false
                            downloadProgressFraction = 1f
                            refreshAvailabilityNow()
                        }
                        is MyPhoneAiDownloadEvent.Failed -> {
                            isDownloading = false
                            downloadProgressFraction = null
                            statusNotice = event.kind.userNotice()
                            refreshAvailabilityNow()
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                isDownloading = false
                downloadProgressFraction = null
                throw cancelled
            } finally {
                if (isDownloading) {
                    isDownloading = false
                }
            }
        }
    }

    fun updatePracticeLanguageOverride(code: String?) {
        practiceLanguageOverride = MyPhoneAiPromptPolicy.normalizeLanguageCode(code)
        persistToDisk()
    }

    fun dismissStatusNotice() {
        statusNotice = null
    }

    fun sendMessage(
        rawText: String,
        knownLanguage: String,
        defaultTargetLanguage: String,
        immersionEnabled: Boolean,
    ): Boolean {
        val text = rawText.trim()
        if (text.isEmpty() || isGenerating || !availability.canSendMessage) return false
        statusNotice = null
        val priorTurns = messages
        val userMessage =
            MyPhoneAiMessage(
                id = UUID.randomUUID().toString(),
                role = MyPhoneAiRole.USER,
                text = text,
                timestampMs = clockMs(),
            )
        messages = capMessages(priorTurns + userMessage)
        persistToDisk()
        isGenerating = true
        streamingText = ""
        val targetLang = effectiveTargetLanguage(defaultTargetLanguage)
        val systemInstructions =
            MyPhoneAiPromptPolicy.buildSystemInstructions(
                knownLanguage = knownLanguage,
                targetLanguage = targetLang,
                immersionEnabled = immersionEnabled,
            )
        generationJob = scope.launch {
            try {
                val result =
                    engine.replyStream(
                        systemInstructions = systemInstructions,
                        priorTurns = priorTurns,
                        userText = text,
                    ) { partial ->
                        streamingText = partial
                    }
                handleReplyResult(result)
            } catch (_: CancellationException) {
                isGenerating = false
                streamingText = ""
            } finally {
                isGenerating = false
                streamingText = ""
                generationJob = null
            }
        }
        return true
    }

    private suspend fun handleReplyResult(result: MyPhoneAiReplyResult) {
        when (result) {
            is MyPhoneAiReplyResult.Success -> {
                val assistantMessage =
                    MyPhoneAiMessage(
                        id = UUID.randomUUID().toString(),
                        role = MyPhoneAiRole.ASSISTANT,
                        text = result.text,
                        timestampMs = clockMs(),
                    )
                messages = capMessages(messages + assistantMessage)
                persistToDisk()
            }
            is MyPhoneAiReplyResult.Failure -> {
                statusNotice = result.kind.userNotice()
                if (
                    result.kind == MyPhoneAiFailureKind.NOT_READY ||
                        result.kind == MyPhoneAiFailureKind.UNAVAILABLE
                ) {
                    refreshAvailabilityNow()
                }
            }
        }
    }

    fun cancelGeneration() {
        generationJob?.cancel()
        generationJob = null
        isGenerating = false
        streamingText = ""
    }

    fun clearHistory() {
        cancelGeneration()
        messages = emptyList()
        statusNotice = null
        persistToDisk()
    }

    internal fun resetInMemoryForErasure() {
        cancelGeneration()
        downloadJob?.cancel()
        downloadJob = null
        messages = emptyList()
        practiceLanguageOverride = null
        statusNotice = null
        isDownloading = false
        downloadProgressFraction = null
    }

    private fun capMessages(list: List<MyPhoneAiMessage>): List<MyPhoneAiMessage> =
        if (list.size > MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES) {
            list.takeLast(MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES)
        } else {
            list
        }

    private fun readRecordFromDisk(): MyPhoneAiThreadRecord? {
        val file = threadFile
        if (!file.exists()) return null
        return try {
            val encrypted = file.readBytes()
            val plaintext = cipher.decrypt(encrypted) ?: return null
            MyPhoneAiCodec.decode(plaintext.toString(Charsets.UTF_8))
        } catch (error: Throwable) {
            java.util.logging.Logger.getLogger("MyPhoneAiStore")
                .warning("Failed reading local My Phone thread: ${error.javaClass.simpleName}")
            null
        }
    }

    private fun loadFromDisk() {
        val record = readRecordFromDisk() ?: return
        messages = record.messages
        practiceLanguageOverride = record.practiceLanguageOverride
    }

    private fun persistToDisk() {
        val snapshot =
            MyPhoneAiThreadRecord(
                version = MyPhoneAiPromptPolicy.SCHEMA_VERSION,
                messages = messages,
                practiceLanguageOverride = practiceLanguageOverride,
            )
        scope.launch {
            withContext(ioDispatcher) {
                writeEncryptedAtomically(snapshot)
            }
        }
    }

    internal fun persistNowForTests() {
        val snapshot =
            MyPhoneAiThreadRecord(
                version = MyPhoneAiPromptPolicy.SCHEMA_VERSION,
                messages = messages,
                practiceLanguageOverride = practiceLanguageOverride,
            )
        writeEncryptedAtomically(snapshot)
    }

    private fun writeEncryptedAtomically(record: MyPhoneAiThreadRecord) {
        try {
            val dir = storageDir
            if (!dir.exists()) dir.mkdirs()
            val encoded = MyPhoneAiCodec.encode(record).toByteArray(Charsets.UTF_8)
            val encrypted = cipher.encrypt(encoded)
            val tmpFile = File(dir, "$THREAD_FILE_NAME.tmp")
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

    override fun close() {
        cancelGeneration()
        downloadJob?.cancel()
        scope.cancel()
        engine.close()
    }

    companion object {
        const val DIR_NAME = "my_phone_local_ai_v1"
        const val THREAD_FILE_NAME = "thread.enc"
        const val PREFS_NAME = "my_phone_ai_prefs"

        private val registryLock = Any()
        private val liveStores = ArrayList<WeakReference<MyPhoneAiStore>>()

        fun fromContext(context: Context): MyPhoneAiStore {
            val appCtx = context.applicationContext
            return MyPhoneAiStore(
                noBackupFilesDirProvider = { appCtx.noBackupFilesDir },
                prefs = null,
                deferInitialDiskRead = true,
            )
        }

        private fun registerInstance(store: MyPhoneAiStore) {
            synchronized(registryLock) {
                liveStores.removeAll { it.get() == null }
                liveStores.add(WeakReference(store))
            }
        }

        fun clearForAccountDeletion(context: Context) {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            clearForAccountDeletion(appCtx.noBackupFilesDir, prefs, AndroidKeyStoreMyPhoneCipher())
            val dataDir = appCtx.filesDir?.parentFile
            if (dataDir != null) {
                val sharedPrefsXml = File(dataDir, "shared_prefs/$PREFS_NAME.xml")
                if (sharedPrefsXml.exists()) sharedPrefsXml.delete()
            }
        }

        internal fun clearForAccountDeletion(
            noBackupFilesDir: File,
            prefs: SharedPreferences?,
            cipher: MyPhoneAiCipher,
        ) {
            val active =
                synchronized(registryLock) {
                    val list = liveStores.mapNotNull { it.get() }
                    liveStores.removeAll { it.get() == null }
                    list
                }
            for (store in active) {
                val storeDir = store.resolvedNoBackupFilesDir
                if (storeDir == null || storeDir == noBackupFilesDir) {
                    store.resetInMemoryForErasure()
                }
            }
            prefs?.edit()?.clear()?.commit()
            cipher.deleteKey()
            val dir = File(noBackupFilesDir, DIR_NAME)
            if (dir.exists()) {
                check(dir.deleteRecursively()) { "MyPhoneAiStore local cleanup incomplete" }
            }
        }
    }
}
