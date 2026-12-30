package co.fallsoft.vipi.mebot

import android.graphics.Bitmap
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Optional visual payload forwarded natively via ML Kit GenAI Prompt `ImagePart`. */
internal class MyPhoneAiImagePayload(
    val bitmap: Bitmap? = null,
    val jpegBytes: ByteArray? = null,
)

/** Extracted duration and keyframe metadata from a local video or video circle. */
internal data class MyPhoneAiVideoMetadata(
    val keyframe: Bitmap? = null,
    val durationMs: Long? = null,
)

/**
 * On-device preprocessing boundary implemented outside `:mebot` (in `:chat`) so the 14-subsystem
 * DAG stays strictly acyclic while reusing Vipi's real OCR and offline STT pipelines.
 */
internal interface MyPhoneAiMediaPreprocessor {
    suspend fun decodeAndScalePhoto(bytes: ByteArray, maxDimension: Int = 1024): Bitmap?

    suspend fun extractPhotoContext(
        bitmap: Bitmap,
        knownLanguage: String,
        targetLanguage: String,
    ): String?

    suspend fun transcribeMedia(
        bytes: ByteArray,
        mimeType: String,
        durationMs: Long,
        knownLanguage: String,
        targetLanguage: String,
    ): String?

    suspend fun extractVideoMetadata(bytes: ByteArray, mimeType: String): MyPhoneAiVideoMetadata
}

/** Progress and terminal states emitted during an explicit user-triggered model download. */
sealed interface MyPhoneAiDownloadEvent {
    data class Started(val totalBytes: Long) : MyPhoneAiDownloadEvent

    data class Progress(val downloadedBytes: Long) : MyPhoneAiDownloadEvent

    data object Completed : MyPhoneAiDownloadEvent

    data class Failed(val kind: MyPhoneAiFailureKind) : MyPhoneAiDownloadEvent
}

/** Result of a single local `"My Phone"` reply attempt (after bounded context trimming). */
sealed interface MyPhoneAiReplyResult {
    data class Success(val text: String, val trimmedContext: Boolean) : MyPhoneAiReplyResult

    data class Failure(val kind: MyPhoneAiFailureKind) : MyPhoneAiReplyResult
}

internal class MyPhoneAiBackendException(
    val kind: MyPhoneAiFailureKind,
    val imageAttemptFailed: Boolean = false,
) : RuntimeException()

/** Swappable backend boundary around ML Kit GenAI Prompt (`Generation.getClient()`). */
internal interface MyPhoneAiBackend : AutoCloseable {
    suspend fun checkStatus(): Int

    fun download(): Flow<MyPhoneAiDownloadEvent>

    suspend fun isSystemPromptAvailable(): Boolean

    fun generateStream(
        systemInstructions: String,
        prompt: String,
        maxOutputTokens: Int,
        image: MyPhoneAiImagePayload? = null,
    ): Flow<String>
}

private class MlKitMyPhoneAiBackend : MyPhoneAiBackend {
    private val lock = Any()
    private var model: GenerativeModel? = null
    private var initFailed = false
    private var closed = false

    private fun clientOrNull(): GenerativeModel? =
        synchronized(lock) {
            if (closed || initFailed) return null
            model
                ?: try {
                    Generation.getClient().also { model = it }
                } catch (_: Throwable) {
                    initFailed = true
                    null
                }
        }

    override suspend fun checkStatus(): Int {
        val client = clientOrNull() ?: return FeatureStatus.UNAVAILABLE
        return try {
            client.checkStatus()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            FeatureStatus.UNAVAILABLE
        }
    }

    override fun download(): Flow<MyPhoneAiDownloadEvent> {
        val client =
            clientOrNull()
                ?: return flowOf(MyPhoneAiDownloadEvent.Failed(MyPhoneAiFailureKind.UNAVAILABLE))
        return flow {
            try {
                client.download().collect { status ->
                    when (status) {
                        is DownloadStatus.DownloadStarted ->
                            emit(MyPhoneAiDownloadEvent.Started(status.bytesToDownload))
                        is DownloadStatus.DownloadProgress ->
                            emit(MyPhoneAiDownloadEvent.Progress(status.totalBytesDownloaded))
                        is DownloadStatus.DownloadCompleted ->
                            emit(MyPhoneAiDownloadEvent.Completed)
                        is DownloadStatus.DownloadFailed ->
                            emit(MyPhoneAiDownloadEvent.Failed(classifyGenAiError(status.e)))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                emit(MyPhoneAiDownloadEvent.Failed(classifyThrowable(error)))
            }
        }
    }

    override suspend fun isSystemPromptAvailable(): Boolean {
        val client = clientOrNull() ?: return false
        return try {
            client.isSystemPromptAvailable()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }
    }

    override fun generateStream(
        systemInstructions: String,
        prompt: String,
        maxOutputTokens: Int,
        image: MyPhoneAiImagePayload?,
    ): Flow<String> = flow {
        val client =
            clientOrNull() ?: throw MyPhoneAiBackendException(MyPhoneAiFailureKind.UNAVAILABLE)
        // Defense-in-depth: Generation.getClient() enables autoDownloadEnabled internally.
        // Re-verify FeatureStatus.AVAILABLE live immediately before calling generateContentStream
        // so an implicit download can never be triggered outside an explicit user tap.
        val liveStatus =
            try {
                client.checkStatus()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                throw MyPhoneAiBackendException(classifyThrowable(error))
            }
        if (liveStatus != FeatureStatus.AVAILABLE) {
            throw MyPhoneAiBackendException(
                if (
                    liveStatus == FeatureStatus.DOWNLOADING ||
                        liveStatus == FeatureStatus.DOWNLOADABLE
                ) {
                    MyPhoneAiFailureKind.NOT_READY
                } else {
                    MyPhoneAiFailureKind.UNAVAILABLE
                }
            )
        }
        val useSystemInstruction =
            try {
                client.isSystemPromptAvailable()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                false
            }
        val imagePart = resolveImagePart(image)
        val request =
            buildGenerateRequest(
                systemInstructions = systemInstructions,
                prompt = prompt,
                maxOutputTokens = maxOutputTokens,
                useSystemInstruction = useSystemInstruction,
                imagePart = imagePart,
            )
        try {
            client.generateContentStream(request).collect { response ->
                val delta = response.candidates.firstOrNull()?.text.orEmpty()
                if (delta.isNotEmpty()) emit(delta)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: GenAiException) {
            val kind = classifyGenAiError(error)
            throw MyPhoneAiBackendException(
                kind = kind,
                imageAttemptFailed = imagePart != null && kind != MyPhoneAiFailureKind.CANCELLED,
            )
        } catch (error: Throwable) {
            throw MyPhoneAiBackendException(
                kind = classifyThrowable(error),
                imageAttemptFailed = imagePart != null,
            )
        }
    }

    private fun resolveImagePart(image: MyPhoneAiImagePayload?): ImagePart? {
        if (image == null) return null
        val bmp = image.bitmap
        if (bmp != null && !bmp.isRecycled) {
            return ImagePart(bmp)
        }
        val bytes = image.jpegBytes
        if (bytes != null && bytes.isNotEmpty()) {
            return try {
                ImagePart(bytes)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        return null
    }

    private fun buildGenerateRequest(
        systemInstructions: String,
        prompt: String,
        maxOutputTokens: Int,
        useSystemInstruction: Boolean,
        imagePart: ImagePart?,
    ): GenerateContentRequest {
        val hasSys = useSystemInstruction && systemInstructions.isNotBlank()
        val folded = if (systemInstructions.isBlank()) prompt else "$systemInstructions\n\n$prompt"
        val builder =
            when {
                hasSys && imagePart != null ->
                    GenerateContentRequest.Builder(
                        SystemInstruction(systemInstructions),
                        imagePart,
                        TextPart(prompt),
                    )
                imagePart != null -> GenerateContentRequest.Builder(imagePart, TextPart(folded))
                hasSys ->
                    GenerateContentRequest.Builder(
                        SystemInstruction(systemInstructions),
                        TextPart(prompt),
                    )
                else -> GenerateContentRequest.Builder(TextPart(folded))
            }
        builder.temperature = 0.7f
        builder.candidateCount = 1
        builder.maxOutputTokens = maxOutputTokens
        builder.enableThinking = false
        return builder.build()
    }

    override fun close() {
        val toClose =
            synchronized(lock) {
                closed = true
                val current = model
                model = null
                current
            }
        try {
            toClose?.close()
        } catch (error: Throwable) {
            java.util.logging.Logger.getLogger("MyPhoneAiEngine")
                .fine("Ignoring AICore close error: ${error.javaClass.simpleName}")
        }
    }
}

internal fun mapFeatureStatusToAvailability(status: Int): MyPhoneAiAvailability =
    when (status) {
        FeatureStatus.AVAILABLE -> MyPhoneAiAvailability.AVAILABLE
        FeatureStatus.DOWNLOADABLE -> MyPhoneAiAvailability.DOWNLOADABLE
        FeatureStatus.DOWNLOADING -> MyPhoneAiAvailability.DOWNLOADING
        else -> MyPhoneAiAvailability.UNAVAILABLE
    }

internal fun classifyGenAiError(error: GenAiException): MyPhoneAiFailureKind =
    when (error.errorCode) {
        GenAiException.ErrorCode.REQUEST_TOO_LARGE,
        GenAiException.ErrorCode.MAX_TURNS_EXCEEDED -> MyPhoneAiFailureKind.CONTEXT_WINDOW_EXCEEDED
        GenAiException.ErrorCode.BUSY -> MyPhoneAiFailureKind.BUSY_OR_RATE_LIMITED
        GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED ->
            MyPhoneAiFailureKind.BATTERY_QUOTA
        GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> MyPhoneAiFailureKind.BACKGROUND_BLOCKED
        GenAiException.ErrorCode.CANCELLED -> MyPhoneAiFailureKind.CANCELLED
        GenAiException.ErrorCode.NOT_AVAILABLE,
        GenAiException.ErrorCode.FEATURE_NOT_FOUND,
        GenAiException.ErrorCode.AICORE_INCOMPATIBLE,
        GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE,
        GenAiException.ErrorCode.NOT_SUPPORTED,
        GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE -> MyPhoneAiFailureKind.UNAVAILABLE
        else -> MyPhoneAiFailureKind.OTHER
    }

private fun classifyThrowable(error: Throwable): MyPhoneAiFailureKind =
    when (error) {
        is MyPhoneAiBackendException -> error.kind
        is GenAiException -> classifyGenAiError(error)
        is CancellationException -> MyPhoneAiFailureKind.CANCELLED
        else -> MyPhoneAiFailureKind.OTHER
    }

/**
 * On-device `"My Phone"` conversation engine backed by Android AICore (ML Kit GenAI Prompt API).
 *
 * Guarantees:
 * - Zero network traffic and zero server envelopes.
 * - Never triggers implicit downloads outside explicit [downloadModel] calls.
 * - Bounded multi-turn history with quiet oldest-turn trimming on context-window exceeded.
 * - Serialized inference via [inferenceMutex] with clean cancellation propagation.
 */
internal class MyPhoneAiEngine(
    private val backendFactory: () -> MyPhoneAiBackend = { MlKitMyPhoneAiBackend() }
) : AutoCloseable {
    private val lock = Any()
    private val inferenceMutex = Mutex()
    @Volatile private var closed = false
    private var backend: MyPhoneAiBackend? = null

    private fun activeBackend(): MyPhoneAiBackend? =
        synchronized(lock) {
            if (closed) return null
            backend
                ?: try {
                    backendFactory().also { backend = it }
                } catch (_: Throwable) {
                    null
                }
        }

    suspend fun availability(): MyPhoneAiAvailability {
        val client = activeBackend() ?: return MyPhoneAiAvailability.UNAVAILABLE
        return try {
            mapFeatureStatusToAvailability(client.checkStatus())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            MyPhoneAiAvailability.UNAVAILABLE
        }
    }

    fun downloadModel(): Flow<MyPhoneAiDownloadEvent> {
        val client =
            activeBackend()
                ?: return flowOf(MyPhoneAiDownloadEvent.Failed(MyPhoneAiFailureKind.UNAVAILABLE))
        return client.download()
    }

    suspend fun replyStream(
        systemInstructions: String,
        priorTurns: List<MyPhoneAiMessage>,
        userText: String,
        attachment: MyPhoneAiAttachment? = null,
        image: MyPhoneAiImagePayload? = null,
        onPartial: suspend (String) -> Unit,
    ): MyPhoneAiReplyResult = inferenceMutex.withLock {
        val client =
            activeBackend()
                ?: return@withLock MyPhoneAiReplyResult.Failure(MyPhoneAiFailureKind.UNAVAILABLE)
        val cleanedUser = userText.trim()
        if (cleanedUser.isEmpty() && attachment == null) {
            return@withLock MyPhoneAiReplyResult.Failure(MyPhoneAiFailureKind.OTHER)
        }
        var turns = MyPhoneAiPromptPolicy.selectContextTurns(priorTurns)
        var trimmedContext = turns.size < priorTurns.size
        var activeImage = image
        while (true) {
            val prompt =
                MyPhoneAiPromptPolicy.formatConversationTranscript(
                    priorTurns = turns,
                    latestUserText = cleanedUser,
                    latestAttachment = attachment,
                )
            val accumulated = StringBuilder()
            try {
                client
                    .generateStream(
                        systemInstructions = systemInstructions,
                        prompt = prompt,
                        maxOutputTokens = MyPhoneAiPromptPolicy.MAX_OUTPUT_TOKENS,
                        image = activeImage,
                    )
                    .collect { delta ->
                        accumulated.append(delta)
                        onPartial(accumulated.toString())
                    }
                val finalText = accumulated.toString().trim()
                return@withLock if (finalText.isEmpty()) {
                    MyPhoneAiReplyResult.Failure(MyPhoneAiFailureKind.OTHER)
                } else {
                    MyPhoneAiReplyResult.Success(finalText, trimmedContext)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                val kind = classifyThrowable(error)
                if (kind == MyPhoneAiFailureKind.CONTEXT_WINDOW_EXCEEDED && turns.isNotEmpty()) {
                    val nextTurns = MyPhoneAiPromptPolicy.trimOldestTurns(turns, dropCount = 2)
                    if (nextTurns.size < turns.size) {
                        turns = nextTurns
                        trimmedContext = true
                        onPartial("")
                        continue
                    }
                }
                if (shouldFallbackFromImageToText(error, kind, activeImage)) {
                    activeImage = null
                    if (accumulated.isNotEmpty()) onPartial("")
                    continue
                }
                return@withLock MyPhoneAiReplyResult.Failure(kind)
            }
        }
        @Suppress("UNREACHABLE_CODE") MyPhoneAiReplyResult.Failure(MyPhoneAiFailureKind.OTHER)
    }

    private fun shouldFallbackFromImageToText(
        error: Throwable,
        kind: MyPhoneAiFailureKind,
        activeImage: MyPhoneAiImagePayload?,
    ): Boolean {
        if (activeImage == null || kind == MyPhoneAiFailureKind.CANCELLED) return false
        val flagged = (error as? MyPhoneAiBackendException)?.imageAttemptFailed == true
        return flagged ||
            kind == MyPhoneAiFailureKind.UNAVAILABLE ||
            kind == MyPhoneAiFailureKind.CONTEXT_WINDOW_EXCEEDED ||
            kind == MyPhoneAiFailureKind.OTHER ||
            kind == MyPhoneAiFailureKind.UNSUPPORTED_LANGUAGE
    }

    override fun close() {
        val toClose =
            synchronized(lock) {
                closed = true
                val current = backend
                backend = null
                current
            }
        toClose?.close()
    }
}
