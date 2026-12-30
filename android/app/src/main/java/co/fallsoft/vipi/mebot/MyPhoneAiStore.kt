package co.fallsoft.vipi.mebot

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.lang.ref.WeakReference
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private val cacheDirProvider: (() -> File)? = null,
    @Volatile private var mediaPreprocessor: MyPhoneAiMediaPreprocessor? = null,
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
        mediaPreprocessor: MyPhoneAiMediaPreprocessor? = null,
    ) : this(
        noBackupFilesDirProvider = { noBackupFilesDir },
        prefs = prefs,
        cipher = cipher,
        engine = engine,
        clockMs = clockMs,
        ioDispatcher = ioDispatcher,
        mainDispatcher = mainDispatcher,
        deferInitialDiskRead = deferInitialDiskRead,
        cacheDirProvider = null,
        mediaPreprocessor = mediaPreprocessor,
    )

    var availability by mutableStateOf(MyPhoneAiAvailability.UNAVAILABLE)
        private set

    var hasCheckedAvailability by mutableStateOf(false)
        private set

    var messages by mutableStateOf<List<MyPhoneAiMessage>>(emptyList())
        private set

    var isGenerating by mutableStateOf(false)
        private set

    var isPreparingMedia by mutableStateOf(false)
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
    private val sessionEpoch = AtomicLong(0L)
    private val mediaBlobs =
        MyPhoneAiMediaBlobStore(
            mediaDirProvider = { mediaDir },
            cipher = cipher,
            cacheDirProvider = cacheDirProvider,
        )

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

    private val mediaDir: File
        get() = File(storageDir, MEDIA_DIR_NAME)

    private val threadFile: File
        get() = File(storageDir, THREAD_FILE_NAME)

    fun setMediaPreprocessor(preprocessor: MyPhoneAiMediaPreprocessor?) {
        mediaPreprocessor = preprocessor
    }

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
        if (text.isEmpty() || isGenerating || isPreparingMedia || !availability.canSendMessage) {
            return false
        }
        statusNotice = null
        val priorTurns = messages
        val epoch = sessionEpoch.get()
        val userMessage =
            MyPhoneAiMessage(
                id = UUID.randomUUID().toString(),
                role = MyPhoneAiRole.USER,
                text = text,
                timestampMs = clockMs(),
            )
        appendUserMessage(priorTurns, userMessage)
        launchReplyGeneration(
            epoch = epoch,
            priorTurns = priorTurns,
            userText = text,
            attachment = null,
            image = null,
            lang = MyPhoneAiTurnLanguage(knownLanguage, defaultTargetLanguage, immersionEnabled),
        )
        return true
    }

    fun sendPhotoMessage(
        rawBytes: ByteArray,
        mimeType: String = "image/jpeg",
        caption: String = "",
        knownLanguage: String,
        defaultTargetLanguage: String,
        immersionEnabled: Boolean,
    ): Boolean {
        if (
            rawBytes.isEmpty() || isGenerating || isPreparingMedia || !availability.canSendMessage
        ) {
            return false
        }
        val cleanedCaption = caption.trim()
        val ext = extensionForMime(mimeType, "jpg")
        val relativePath = newSafeMediaFilename("photo", ext)
        val lang = MyPhoneAiTurnLanguage(knownLanguage, defaultTargetLanguage, immersionEnabled)
        val targetLang = effectiveTargetLanguage(defaultTargetLanguage)
        return dispatchMediaSend(
            relativePath = relativePath,
            rawBytes = rawBytes,
            caption = cleanedCaption,
            lang = lang,
            prepare = { bytes ->
                MyPhoneAiMediaTurnPreparer.preparePhoto(
                    bytes = bytes,
                    relativePath = relativePath,
                    mimeType = mimeType,
                    targetLang = targetLang,
                    knownLanguage = knownLanguage,
                    preprocessor = mediaPreprocessor,
                )
            },
        )
    }

    fun sendVoiceNoteMessage(
        audioFile: File,
        durationMs: Long,
        mimeType: String = "audio/mp4",
        knownLanguage: String,
        defaultTargetLanguage: String,
        immersionEnabled: Boolean,
        deleteSourceFile: Boolean = true,
    ): Boolean {
        if (isGenerating || isPreparingMedia || !availability.canSendMessage) {
            if (deleteSourceFile) audioFile.delete()
            return false
        }
        val relativePath = newSafeMediaFilename("voice", extensionForMime(mimeType, "m4a"))
        val lang = MyPhoneAiTurnLanguage(knownLanguage, defaultTargetLanguage, immersionEnabled)
        val targetLang = effectiveTargetLanguage(defaultTargetLanguage)
        return dispatchFileMediaSend(
            sourceFile = audioFile,
            deleteSourceFile = deleteSourceFile,
            relativePath = relativePath,
            caption = "",
            lang = lang,
            prepare = { bytes ->
                MyPhoneAiMediaTurnPreparer.prepareVoice(
                    bytes = bytes,
                    relativePath = relativePath,
                    mimeType = mimeType,
                    durationMs = durationMs,
                    targetLang = targetLang,
                    knownLanguage = knownLanguage,
                    preprocessor = mediaPreprocessor,
                )
            },
        )
    }

    fun sendVideoMessage(
        videoFile: File,
        isVideoCircle: Boolean,
        durationMsHint: Long? = null,
        caption: String = "",
        mimeType: String = "video/mp4",
        knownLanguage: String,
        defaultTargetLanguage: String,
        immersionEnabled: Boolean,
        deleteSourceFile: Boolean = true,
    ): Boolean {
        if (isGenerating || isPreparingMedia || !availability.canSendMessage) {
            if (deleteSourceFile) videoFile.delete()
            return false
        }
        val prefix = if (isVideoCircle) "circle" else "video"
        val kind =
            if (isVideoCircle) MyPhoneAiAttachmentKind.VIDEO_CIRCLE
            else MyPhoneAiAttachmentKind.VIDEO
        val relativePath = newSafeMediaFilename(prefix, extensionForMime(mimeType, "mp4"))
        val lang = MyPhoneAiTurnLanguage(knownLanguage, defaultTargetLanguage, immersionEnabled)
        val targetLang = effectiveTargetLanguage(defaultTargetLanguage)
        return dispatchFileMediaSend(
            sourceFile = videoFile,
            deleteSourceFile = deleteSourceFile,
            relativePath = relativePath,
            caption = caption.trim(),
            lang = lang,
            prepare = { bytes ->
                MyPhoneAiMediaTurnPreparer.prepareVideo(
                    bytes = bytes,
                    relativePath = relativePath,
                    mimeType = mimeType,
                    kind = kind,
                    durationMsHint = durationMsHint,
                    targetLang = targetLang,
                    knownLanguage = knownLanguage,
                    preprocessor = mediaPreprocessor,
                )
            },
        )
    }

    private fun dispatchFileMediaSend(
        sourceFile: File,
        deleteSourceFile: Boolean,
        relativePath: String,
        caption: String,
        lang: MyPhoneAiTurnLanguage,
        prepare: suspend (ByteArray) -> PreparedMediaTurn,
    ): Boolean {
        statusNotice = null
        val epoch = sessionEpoch.get()
        val priorTurns = messages
        isPreparingMedia = true
        generationJob = scope.launch {
            val bytes =
                withContext(ioDispatcher) {
                    try {
                        if (sourceFile.isFile && sourceFile.length() > 0L) sourceFile.readBytes()
                        else ByteArray(0)
                    } finally {
                        if (deleteSourceFile) sourceFile.delete()
                    }
                }
            if (bytes.isEmpty() || sessionEpoch.get() != epoch) {
                if (bytes.isEmpty() && sessionEpoch.get() == epoch) {
                    statusNotice = "That media couldn't be read on this phone."
                }
                isPreparingMedia = false
                generationJob = null
                return@launch
            }
            executePreparedMediaTurn(epoch, priorTurns, relativePath, bytes, caption, lang, prepare)
        }
        return true
    }

    private fun dispatchMediaSend(
        relativePath: String,
        rawBytes: ByteArray,
        caption: String,
        lang: MyPhoneAiTurnLanguage,
        prepare: suspend (ByteArray) -> PreparedMediaTurn,
    ): Boolean {
        statusNotice = null
        val epoch = sessionEpoch.get()
        val priorTurns = messages
        isPreparingMedia = true
        generationJob = scope.launch {
            executePreparedMediaTurn(
                epoch = epoch,
                priorTurns = priorTurns,
                relativePath = relativePath,
                rawBytes = rawBytes,
                caption = caption,
                lang = lang,
                prepare = prepare,
            )
        }
        return true
    }

    private suspend fun executePreparedMediaTurn(
        epoch: Long,
        priorTurns: List<MyPhoneAiMessage>,
        relativePath: String,
        rawBytes: ByteArray,
        caption: String,
        lang: MyPhoneAiTurnLanguage,
        prepare: suspend (ByteArray) -> PreparedMediaTurn,
    ) {
        try {
            val prepared =
                withContext(ioDispatcher) {
                    if (!writeEncryptedMedia(relativePath, rawBytes)) return@withContext null
                    prepare(rawBytes)
                }
            if (sessionEpoch.get() != epoch) {
                withContext(ioDispatcher) { deleteEncryptedMedia(relativePath) }
                return
            }
            if (prepared == null) {
                statusNotice = "That media couldn't be saved privately on this phone."
                return
            }
            val userMessage =
                MyPhoneAiMessage(
                    id = UUID.randomUUID().toString(),
                    role = MyPhoneAiRole.USER,
                    text = caption,
                    timestampMs = clockMs(),
                    attachment = prepared.attachment,
                )
            appendUserMessage(priorTurns, userMessage)
            isPreparingMedia = false
            runReplyGeneration(
                epoch = epoch,
                priorTurns = priorTurns,
                userText = caption,
                attachment = prepared.attachment,
                image = prepared.imagePayload,
                lang = lang,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            isPreparingMedia = false
            isGenerating = false
            streamingText = ""
            generationJob = null
        }
    }

    private fun appendUserMessage(
        priorTurns: List<MyPhoneAiMessage>,
        userMessage: MyPhoneAiMessage,
    ) {
        val next = capMessages(priorTurns + userMessage)
        messages = next
        persistToDisk()
    }

    private fun launchReplyGeneration(
        epoch: Long,
        priorTurns: List<MyPhoneAiMessage>,
        userText: String,
        attachment: MyPhoneAiAttachment?,
        image: MyPhoneAiImagePayload?,
        lang: MyPhoneAiTurnLanguage,
    ) {
        generationJob = scope.launch {
            try {
                runReplyGeneration(epoch, priorTurns, userText, attachment, image, lang)
            } catch (_: CancellationException) {
                isGenerating = false
                streamingText = ""
            } finally {
                isGenerating = false
                streamingText = ""
                generationJob = null
            }
        }
    }

    private suspend fun runReplyGeneration(
        epoch: Long,
        priorTurns: List<MyPhoneAiMessage>,
        userText: String,
        attachment: MyPhoneAiAttachment?,
        image: MyPhoneAiImagePayload?,
        lang: MyPhoneAiTurnLanguage,
    ) {
        if (sessionEpoch.get() != epoch) return
        isGenerating = true
        streamingText = ""
        val targetLang = effectiveTargetLanguage(lang.defaultTargetLanguage)
        val systemInstructions =
            MyPhoneAiPromptPolicy.buildSystemInstructions(
                knownLanguage = lang.knownLanguage,
                targetLanguage = targetLang,
                immersionEnabled = lang.immersionEnabled,
            )
        val result =
            engine.replyStream(
                systemInstructions = systemInstructions,
                priorTurns = priorTurns,
                userText = userText,
                attachment = attachment,
                image = image,
            ) { partial ->
                if (sessionEpoch.get() == epoch) streamingText = partial
            }
        if (sessionEpoch.get() == epoch) handleReplyResult(result)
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
        isPreparingMedia = false
        isGenerating = false
        streamingText = ""
    }

    fun clearChat() = clearHistory()

    fun clearHistory() {
        sessionEpoch.incrementAndGet()
        cancelGeneration()
        messages = emptyList()
        statusNotice = null
        mediaBlobs.wipeAll()
        persistToDisk()
    }

    internal fun resetInMemoryForErasure() {
        sessionEpoch.incrementAndGet()
        cancelGeneration()
        downloadJob?.cancel()
        downloadJob = null
        messages = emptyList()
        practiceLanguageOverride = null
        statusNotice = null
        isDownloading = false
        downloadProgressFraction = null
        mediaBlobs.wipeTempPlaybackFiles()
    }

    internal fun writeEncryptedMedia(relativePath: String, plaintext: ByteArray): Boolean =
        mediaBlobs.write(relativePath, plaintext)

    internal fun readEncryptedMedia(relativePath: String): ByteArray? =
        mediaBlobs.read(relativePath)

    fun deleteEncryptedMedia(relativePath: String): Boolean = mediaBlobs.delete(relativePath)

    suspend fun decodePhotoBitmap(
        attachment: MyPhoneAiAttachment,
        maxDimension: Int = 1024,
    ): Bitmap? =
        withContext(ioDispatcher) {
            val bytes = mediaBlobs.read(attachment.relativePath) ?: return@withContext null
            mediaPreprocessor?.decodeAndScalePhoto(bytes, maxDimension)
                ?: BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }

    suspend fun extractVideoThumbnail(attachment: MyPhoneAiAttachment): Bitmap? =
        withContext(ioDispatcher) {
            val bytes = mediaBlobs.read(attachment.relativePath) ?: return@withContext null
            mediaPreprocessor?.extractVideoMetadata(bytes, attachment.mimeType)?.keyframe
        }

    suspend fun writeScopedTempPlaybackFile(
        attachment: MyPhoneAiAttachment,
        cacheDir: File,
    ): File? =
        withContext(ioDispatcher) {
            mediaBlobs.stageTempPlaybackFile(attachment, cacheDir)
        }

    private fun capMessages(list: List<MyPhoneAiMessage>): List<MyPhoneAiMessage> {
        if (list.size <= MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES) return list
        val dropped = list.dropLast(MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES)
        val kept = list.takeLast(MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES)
        val keptPaths = kept.mapNotNull { it.attachment?.relativePath }.toSet()
        for (old in dropped) {
            val path = old.attachment?.relativePath ?: continue
            if (path !in keptPaths) {
                scope.launch { withContext(ioDispatcher) { deleteEncryptedMedia(path) } }
            }
        }
        return kept
    }

    private fun readRecordFromDisk(): MyPhoneAiThreadRecord? =
        MyPhoneAiThreadFileStore.read(threadFile, cipher)

    private fun loadFromDisk() {
        val record = readRecordFromDisk() ?: return
        messages = record.messages
        practiceLanguageOverride = record.practiceLanguageOverride
    }

    private fun snapshotRecord(): MyPhoneAiThreadRecord =
        MyPhoneAiThreadRecord(
            version = MyPhoneAiPromptPolicy.SCHEMA_VERSION,
            messages = messages,
            practiceLanguageOverride = practiceLanguageOverride,
        )

    private fun persistToDisk() {
        val snapshot = snapshotRecord()
        scope.launch {
            withContext(ioDispatcher) {
                MyPhoneAiThreadFileStore.writeAtomically(storageDir, threadFile, cipher, snapshot)
            }
        }
    }

    internal fun persistNowForTests() {
        MyPhoneAiThreadFileStore.writeAtomically(storageDir, threadFile, cipher, snapshotRecord())
    }

    override fun close() {
        cancelGeneration()
        downloadJob?.cancel()
        mediaBlobs.wipeTempPlaybackFiles()
        scope.cancel()
        engine.close()
    }

    companion object {
        const val DIR_NAME = "my_phone_local_ai_v1"
        const val MEDIA_DIR_NAME = "my_phone_media"
        const val PLAYBACK_TEMP_DIR_NAME = "my_phone_playback"
        const val THREAD_FILE_NAME = "thread.enc"
        const val PREFS_NAME = "my_phone_ai_prefs"

        private val registryLock = Any()
        private val liveStores = ArrayList<WeakReference<MyPhoneAiStore>>()

        internal fun newSafeMediaFilename(prefix: String, ext: String): String {
            val token = UUID.randomUUID().toString().replace("-", "").take(16)
            return "${prefix}_${token}.$ext"
        }

        internal fun extensionForMime(mimeType: String, fallback: String): String =
            when (mimeType.lowercase()) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                "image/jpeg",
                "image/jpg" -> "jpg"
                "audio/mp4",
                "audio/m4a",
                "audio/aac" -> "m4a"
                "video/mp4" -> "mp4"
                "video/quicktime" -> "mov"
                else -> fallback
            }

        internal fun combineVideoContext(audioText: String?, visualText: String?): String? {
            val audio = audioText?.trim().orEmpty()
            val visual = visualText?.trim().orEmpty()
            return when {
                audio.isNotEmpty() && visual.isNotEmpty() -> "Audio: $audio. Visual: $visual"
                audio.isNotEmpty() -> "Audio: $audio"
                visual.isNotEmpty() -> "Visual: $visual"
                else -> null
            }
        }

        fun fromContext(context: Context): MyPhoneAiStore {
            val appCtx = context.applicationContext
            return MyPhoneAiStore(
                noBackupFilesDirProvider = { appCtx.noBackupFilesDir },
                prefs = null,
                deferInitialDiskRead = true,
                cacheDirProvider = { appCtx.cacheDir },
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
            val playbackTempDir = File(appCtx.cacheDir, PLAYBACK_TEMP_DIR_NAME)
            if (playbackTempDir.exists()) playbackTempDir.deleteRecursively()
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
            val mediaDir = File(dir, MEDIA_DIR_NAME)
            if (mediaDir.exists()) {
                mediaDir.listFiles()?.forEach { it.delete() }
                check(mediaDir.deleteRecursively()) { "MyPhoneAiStore media cleanup incomplete" }
            }
            if (dir.exists()) {
                check(dir.deleteRecursively()) { "MyPhoneAiStore local cleanup incomplete" }
            }
        }
    }
}
