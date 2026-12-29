package co.fallsoft.vipi.media

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognitionPart
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.ByteArrayOutputStream
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Result of querying `checkRecognitionSupport` against `[conversationPracticeLang, nativeLang]`.
 */
internal data class VoiceTranscriptEngineProbe(
    val capability: VoiceTranscriptCapability,
    val installedMatches: List<VoiceTranscriptLocaleMatch> = emptyList(),
    val supportedMatches: List<VoiceTranscriptLocaleMatch> = emptyList(),
    val pendingMatches: List<VoiceTranscriptLocaleMatch> = emptyList(),
)

internal interface VoiceNoteTranscriptEngine {
    /** Fast synchronous gate (`API >= 33` and on-device speech service present). */
    fun isDeviceSupported(): Boolean

    /** Checks on-device language availability without opening audio or starting recognition. */
    suspend fun probeCandidateLanguages(
        candidateLanguageCodes: List<String>
    ): VoiceTranscriptEngineProbe

    suspend fun capability(languageCode: String): VoiceTranscriptCapability =
        probeCandidateLanguages(listOf(languageCode)).capability

    suspend fun transcribe(
        openAudio: suspend () -> ParcelFileDescriptor,
        languageCode: String,
        audioDurationMs: Long,
    ): VoiceTranscriptMetadata

    /**
     * Transcribes with an already-resolved installed locale identifier, skipping a redundant OS
     * `checkRecognitionSupport` capability probe.
     */
    suspend fun transcribeResolved(
        openAudio: suspend () -> ParcelFileDescriptor,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Long,
    ): VoiceTranscriptMetadata = transcribe(openAudio, languageCode, audioDurationMs)
}

private data class RawRecognitionSupport(
    val installed: List<String>,
    val supported: List<String>,
    val pending: List<String>,
)

/**
 * Strictly on-device Android file transcription engine using API 33+ `EXTRA_AUDIO_SOURCE` +
 * `SpeechRecognizer.createOnDeviceSpeechRecognizer` + `EXTRA_PREFER_OFFLINE = true`.
 *
 * Security & privacy invariants:
 * 1. NEVER calls cloud `SpeechRecognizer.createSpeechRecognizer(...)`.
 * 2. Gracefully unavailable on API 29–32 (`minSdk = 29`) with zero crash.
 * 3. Decodes verified `.m4a` (AAC) from an unlinked [ParcelFileDescriptor] in memory to raw 16 kHz
 *    mono PCM16 and pipes bytes via `ParcelFileDescriptor.createPipe()` directly to the on-device
 *    recognizer without writing plaintext audio to disk.
 * 4. Checks `checkRecognitionSupport` before opening audio so missing language packs fail calmly
 *    without touching the recognizer or audio pipeline.
 */
internal class AndroidOfflineVoiceTranscriber(context: Context) : VoiceNoteTranscriptEngine {
    private val appContext = context.applicationContext

    override fun isDeviceSupported(): Boolean = isDeviceSupported(appContext)

    override suspend fun probeCandidateLanguages(
        candidateLanguageCodes: List<String>
    ): VoiceTranscriptEngineProbe {
        if (Build.VERSION.SDK_INT < VoiceTranscriptMetadata.ANDROID_FILE_INPUT_MIN_API) {
            return VoiceTranscriptEngineProbe(
                capability =
                    VoiceTranscriptCapability.Unavailable(
                        VoiceTranscriptUnavailableReason.OS_UNSUPPORTED
                    )
            )
        }
        if (!isDeviceSupported()) {
            return VoiceTranscriptEngineProbe(
                capability =
                    VoiceTranscriptCapability.Unavailable(
                        VoiceTranscriptUnavailableReason.ENGINE_DISABLED
                    )
            )
        }
        val support = queryOnDeviceRecognitionSupport()
        val capability =
            VoiceTranscriptCatalog.evaluateAndroidCandidateLanguages(
                apiLevel = Build.VERSION.SDK_INT,
                onDeviceServiceAvailable = true,
                candidateLanguageCodes = candidateLanguageCodes,
                installedOnDeviceLocales = support.installed,
            )
        return VoiceTranscriptEngineProbe(
            capability = capability,
            installedMatches =
                VoiceTranscriptCatalog.findMatchingCandidateLocales(
                    candidateLanguageCodes,
                    support.installed,
                ),
            supportedMatches =
                VoiceTranscriptCatalog.findMatchingCandidateLocales(
                    candidateLanguageCodes,
                    support.supported,
                ),
            pendingMatches =
                VoiceTranscriptCatalog.findMatchingCandidateLocales(
                    candidateLanguageCodes,
                    support.pending,
                ),
        )
    }

    override suspend fun transcribe(
        openAudio: suspend () -> ParcelFileDescriptor,
        languageCode: String,
        audioDurationMs: Long,
    ): VoiceTranscriptMetadata {
        if (Build.VERSION.SDK_INT < VoiceTranscriptMetadata.ANDROID_FILE_INPUT_MIN_API) {
            throw IllegalStateException("On-device file transcription requires Android 13 (API 33)")
        }
        val probe = probeCandidateLanguages(listOf(languageCode))
        val offline =
            probe.capability as? VoiceTranscriptCapability.AvailableOffline
                ?: throw IllegalStateException(
                    "Offline voice transcription unavailable: ${probe.capability}"
                )
        return transcribeWithResolvedLocale(
            openAudio = openAudio,
            languageCode = languageCode,
            localeIdentifier = offline.localeIdentifier,
            audioDurationMs = audioDurationMs,
        )
    }

    override suspend fun transcribeResolved(
        openAudio: suspend () -> ParcelFileDescriptor,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Long,
    ): VoiceTranscriptMetadata {
        if (Build.VERSION.SDK_INT < VoiceTranscriptMetadata.ANDROID_FILE_INPUT_MIN_API) {
            throw IllegalStateException("On-device file transcription requires Android 13 (API 33)")
        }
        return transcribeWithResolvedLocale(
            openAudio = openAudio,
            languageCode = languageCode,
            localeIdentifier = localeIdentifier,
            audioDurationMs = audioDurationMs,
        )
    }

    @RequiresApi(VoiceTranscriptMetadata.ANDROID_FILE_INPUT_MIN_API)
    private suspend fun transcribeWithResolvedLocale(
        openAudio: suspend () -> ParcelFileDescriptor,
        languageCode: String,
        localeIdentifier: String,
        audioDurationMs: Long,
    ): VoiceTranscriptMetadata {
        // Decode Vipi's AAC `.m4a` (24 kHz iOS / 44.1 kHz Android) into 16 kHz mono PCM16 bytes
        // inside a strict timeout so a malformed/stalled codec can never hang indefinitely.
        val decoded =
            withTimeout(DECODE_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    openAudio().use { pfd -> decodeToMono16kPcm16(pfd.fileDescriptor) }
                }
            }
        if (decoded.pcmBytes.isEmpty()) {
            throw IllegalStateException("Decoded audio contains no PCM frames")
        }

        val timeoutMs = deriveSttTimeoutMs(decoded.pcmBytes.size)
        val resolved =
            resolveDurationAndTruncation(
                reportedDurationMs = audioDurationMs,
                decodedPcmBytes = decoded.pcmBytes.size,
                truncationReason = decoded.truncationReason,
            )
        return withTimeout(timeoutMs) {
            recognizePcmOnDeviceApi33(
                pcm16k = decoded.pcmBytes,
                localeIdentifier = localeIdentifier,
                languageCode = languageCode,
                audioDurationMs = resolved.audioDurationMs,
                truncatedAtMs = resolved.truncatedAtMs,
            )
        }
    }

    private fun createPcmWriterThread(
        writeSide: ParcelFileDescriptor,
        pcm16k: ByteArray,
    ): Thread =
        Thread(
                {
                    try {
                        // Sole owner of `writeSide` once started: AutoCloseOutputStream closes the
                        // fd exactly once on exit, and closing `readSide` unblocks stuck writes.
                        ParcelFileDescriptor.AutoCloseOutputStream(writeSide).use { out ->
                            var offset = 0
                            while (offset < pcm16k.size && !Thread.currentThread().isInterrupted) {
                                val count = minOf(8192, pcm16k.size - offset)
                                out.write(pcm16k, offset, count)
                                offset += count
                            }
                            // Append brief trailing silence before EOF so SODA's streaming
                            // acoustic window and endpointer flush the final utterance cleanly.
                            val silenceChunk = ByteArray(8192)
                            var remainingSilence = TRAILING_SILENCE_BYTES
                            while (remainingSilence > 0 && !Thread.currentThread().isInterrupted) {
                                val count = minOf(silenceChunk.size, remainingSilence)
                                out.write(silenceChunk, 0, count)
                                remainingSilence -= count
                            }
                            out.flush()
                        }
                    } catch (error: Exception) {
                        // AutoCloseOutputStream already closes writeSide; log only class name.
                        Log.d("VipiStt", "pipe_write_closed:${error.javaClass.simpleName}")
                    }
                },
                "vipi-stt-pcm-pipe",
            )
            .apply { isDaemon = true }

    @RequiresApi(33)
    private fun createRecognitionListener(
        finished: AtomicBoolean,
        mainHandler: Handler,
        pendingEmptyGrace: AtomicReference<Runnable?>,
        cancelEmptyGrace: () -> Unit,
        accumulator: VoiceRecognitionSessionAccumulator,
        audioDurationMs: Long,
        cleanup: () -> Unit,
        onFailure: (Throwable) -> Unit,
        onSuccess: (VoiceTranscriptMetadata) -> Unit,
    ): RecognitionListener {
        fun applyAction(action: VoiceRecognitionAction) {
            when (action) {
                VoiceRecognitionAction.Continue -> Unit
                VoiceRecognitionAction.DeferEmptyResult -> {
                    cancelEmptyGrace()
                    val graceTask = Runnable {
                        pendingEmptyGrace.set(null)
                        if (!finished.get()) {
                            applyAction(accumulator.onEmptyResultGraceElapsed())
                        }
                    }
                    pendingEmptyGrace.set(graceTask)
                    mainHandler.postDelayed(graceTask, EMPTY_RESULT_GRACE_MS)
                }
                is VoiceRecognitionAction.Complete -> {
                    cancelEmptyGrace()
                    if (!finished.compareAndSet(false, true)) return
                    cleanup()
                    onSuccess(action.metadata)
                }
                is VoiceRecognitionAction.Fail -> {
                    cancelEmptyGrace()
                    if (!finished.compareAndSet(false, true)) return
                    cleanup()
                    onFailure(action.error)
                }
            }
        }

        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit

            override fun onBeginningOfSpeech() {
                if (finished.get()) return
                cancelEmptyGrace()
                accumulator.onBeginningOfSpeech()
            }

            override fun onRmsChanged(rmsdB: Float) = Unit

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (finished.get()) return
                accumulator.onEndOfSpeech()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (finished.get()) return
                val chunk =
                    extractRecognitionChunk(
                        results = partialResults,
                        includeUnstable = true,
                        audioDurationMs = audioDurationMs,
                    )
                if (chunk != null) cancelEmptyGrace()
                applyAction(accumulator.onPartialResults(chunk))
            }

            override fun onSegmentResults(segmentResults: Bundle) {
                if (finished.get()) return
                val chunk =
                    extractRecognitionChunk(
                        results = segmentResults,
                        includeUnstable = false,
                        audioDurationMs = audioDurationMs,
                    )
                if (chunk != null) cancelEmptyGrace()
                applyAction(accumulator.onSegmentResults(chunk))
            }

            override fun onEndOfSegmentedSession() {
                if (finished.get()) return
                applyAction(accumulator.onEndOfSegmentedSession())
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onError(error: Int) {
                if (finished.get()) return
                applyAction(accumulator.onError(error))
            }

            override fun onResults(results: Bundle?) {
                if (finished.get()) return
                val chunk =
                    extractRecognitionChunk(
                        results = results,
                        includeUnstable = false,
                        audioDurationMs = audioDurationMs,
                    )
                applyAction(accumulator.onResults(chunk))
            }
        }
    }

    @RequiresApi(33)
    private suspend fun recognizePcmOnDeviceApi33(
        pcm16k: ByteArray,
        localeIdentifier: String,
        languageCode: String,
        audioDurationMs: Long,
        truncatedAtMs: Long?,
    ): VoiceTranscriptMetadata {
        val pipe = ParcelFileDescriptor.createPipe()
        val readSide = pipe[0]
        val writeSide = pipe[1]
        val writerThread = createPcmWriterThread(writeSide, pcm16k)
        val writerStarted = AtomicBoolean(false)
        val readClosed = AtomicBoolean(false)
        val writeClosed = AtomicBoolean(false)

        fun closeReadOnce() {
            if (readClosed.compareAndSet(false, true)) suspendRunCatching { readSide.close() }
        }

        fun closeWriteIfNeverStarted() {
            if (!writerStarted.get() && writeClosed.compareAndSet(false, true)) {
                suspendRunCatching { writeSide.close() }
            }
        }

        val mainHandler = Handler(Looper.getMainLooper())
        return try {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                    val finished = AtomicBoolean(false)
                    val destroyed = AtomicBoolean(false)
                    val pendingEmptyGrace = AtomicReference<Runnable?>(null)
                    val accumulator =
                        VoiceRecognitionSessionAccumulator(
                            localeIdentifier = localeIdentifier,
                            languageCode = languageCode,
                            audioDurationMs = audioDurationMs,
                            truncatedAtMs = truncatedAtMs,
                            segmentedMode = true,
                        )

                    fun cancelEmptyGrace() {
                        pendingEmptyGrace.getAndSet(null)?.let { mainHandler.removeCallbacks(it) }
                    }

                    fun cleanup() {
                        cancelEmptyGrace()
                        writerThread.interrupt()
                        closeReadOnce()
                        closeWriteIfNeverStarted()
                        if (destroyed.compareAndSet(false, true)) {
                            suspendRunCatching { recognizer.destroy() }
                        }
                    }

                    cont.invokeOnCancellation {
                        finished.set(true)
                        cancelEmptyGrace()
                        mainHandler.post {
                            suspendRunCatching { recognizer.cancel() }
                            cleanup()
                        }
                    }

                    recognizer.setRecognitionListener(
                        createRecognitionListener(
                            finished = finished,
                            mainHandler = mainHandler,
                            pendingEmptyGrace = pendingEmptyGrace,
                            cancelEmptyGrace = ::cancelEmptyGrace,
                            accumulator = accumulator,
                            audioDurationMs = audioDurationMs,
                            cleanup = ::cleanup,
                            onFailure = { err -> if (cont.isActive) cont.resumeWithException(err) },
                            onSuccess = { meta -> if (cont.isActive) cont.resume(meta) },
                        )
                    )

                    val intent =
                        buildOnDeviceFileRecognitionIntent(
                            localeIdentifier = localeIdentifier,
                            audioSource = readSide,
                            apiLevel = Build.VERSION.SDK_INT,
                        )
                    if (finished.get() || !cont.isActive) {
                        cleanup()
                        return@suspendCancellableCoroutine
                    }
                    try {
                        recognizer.startListening(intent)
                        if (finished.get() || !cont.isActive) {
                            cleanup()
                            return@suspendCancellableCoroutine
                        }
                        startWriterThreadOnce(writerStarted, writerThread)
                    } catch (error: Exception) {
                        if (finished.compareAndSet(false, true)) {
                            cleanup()
                            if (cont.isActive) cont.resumeWithException(error)
                        }
                    }
                }
            }
        } finally {
            writerThread.interrupt()
            closeReadOnce()
            closeWriteIfNeverStarted()
        }
    }

    private fun startWriterThreadOnce(writerStarted: AtomicBoolean, writerThread: Thread) {
        if (!writerStarted.compareAndSet(false, true)) return
        try {
            writerThread.start()
        } catch (startError: Throwable) {
            writerStarted.set(false)
            throw startError
        }
    }

    @RequiresApi(33)
    private fun startSupportProbe(
        recognizer: SpeechRecognizer,
        destroyed: AtomicBoolean,
        empty: RawRecognitionSupport,
        onComplete: (RawRecognitionSupport) -> Unit,
    ) {
        fun destroyOnce() {
            if (destroyed.compareAndSet(false, true)) suspendRunCatching { recognizer.destroy() }
        }
        try {
            recognizer.checkRecognitionSupport(
                buildSupportProbeIntent(),
                appContext.mainExecutor,
                object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        destroyOnce()
                        onComplete(
                            RawRecognitionSupport(
                                installed = support.installedOnDeviceLanguages.toList(),
                                supported = support.supportedOnDeviceLanguages.toList(),
                                pending = support.pendingOnDeviceLanguages.toList(),
                            )
                        )
                    }

                    override fun onError(error: Int) {
                        destroyOnce()
                        onComplete(empty)
                    }
                },
            )
        } catch (_: Exception) {
            destroyOnce()
            onComplete(empty)
        }
    }

    @RequiresApi(33)
    private fun scheduleDestroyOnce(recognizer: SpeechRecognizer, destroyed: AtomicBoolean) {
        Handler(Looper.getMainLooper()).post {
            if (destroyed.compareAndSet(false, true)) {
                suspendRunCatching { recognizer.destroy() }
            }
        }
    }

    @RequiresApi(33)
    private suspend fun queryOnDeviceRecognitionSupport(): RawRecognitionSupport {
        val empty = RawRecognitionSupport(emptyList(), emptyList(), emptyList())
        return withTimeoutOrNull(SUPPORT_PROBE_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                    val destroyed = AtomicBoolean(false)
                    startSupportProbe(recognizer, destroyed, empty) { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    cont.invokeOnCancellation { scheduleDestroyOnce(recognizer, destroyed) }
                }
            }
        } ?: empty
    }

    private fun extractRecognitionChunk(
        results: Bundle?,
        includeUnstable: Boolean,
        audioDurationMs: Long,
    ): ParsedRecognitionChunk? {
        if (results == null) return null
        val primary =
            results
                .getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { !it.isNullOrBlank() }
                ?.trim()
                .orEmpty()
        val unstable =
            if (includeUnstable) {
                results
                    .getStringArrayList(EXTRA_UNSTABLE_TEXT)
                    ?.firstOrNull { !it.isNullOrBlank() }
                    ?.trim()
                    .orEmpty()
            } else {
                ""
            }
        val combinedText = combinePartialText(primary, unstable)
        val segments =
            if (!includeUnstable && Build.VERSION.SDK_INT >= 34) {
                extractWordPartsApi34(results, audioDurationMs)
            } else {
                emptyList()
            }
        val resolvedText = combinedText.ifEmpty { segments.joinToString(" ") { it.text }.trim() }
        if (resolvedText.isEmpty()) return null
        return ParsedRecognitionChunk(text = resolvedText, segments = segments)
    }

    @RequiresApi(34)
    private fun extractWordPartsApi34(
        results: Bundle,
        audioDurationMs: Long,
    ): List<VoiceTranscriptSegment> {
        val parts = runCatching {
            results.getParcelableArrayList(
                SpeechRecognizer.RECOGNITION_PARTS,
                RecognitionPart::class.java,
            )
        }
            .getOrNull()
        if (parts.isNullOrEmpty()) return emptyList()
        val segments = mutableListOf<VoiceTranscriptSegment>()
        for (i in parts.indices) {
            val part = parts[i]
            val word = (part.formattedText ?: part.rawText).trim()
            if (word.isEmpty()) continue
            val startMs = part.timestampMillis.coerceAtLeast(0L)
            val nextStartMs =
                if (i + 1 < parts.size) parts[i + 1].timestampMillis.coerceAtLeast(startMs)
                else audioDurationMs.coerceAtLeast(startMs + 250L)
            val durMs = (nextStartMs - startMs).coerceIn(80L, 4_000L)
            segments +=
                VoiceTranscriptSegment(
                    index = segments.size,
                    text = word,
                    startMs = startMs,
                    durationMs = durMs,
                    confidence = null,
                )
        }
        return segments
    }

    internal enum class TruncationReason {
        NONE,
        DURATION_CAP,
        EARLY_ABORT,
    }

    internal data class DecodedPcmResult(
        val pcmBytes: ByteArray,
        val truncationReason: TruncationReason = TruncationReason.NONE,
    ) {
        val truncated: Boolean
            get() = truncationReason != TruncationReason.NONE
    }

    /**
     * Decodes AAC/M4A (or WAV/OGG supported by platform MediaCodec) from an unlinked
     * [FileDescriptor] into 16 kHz mono 16-bit signed little-endian PCM suitable for
     * `EXTRA_AUDIO_SOURCE`, bounded by duration (`120s`), wall-clock deadline, and iteration cap.
     */
    internal suspend fun decodeToMono16kPcm16(fd: FileDescriptor): DecodedPcmResult {
        val execution = currentCoroutineContext()
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val pcmOut = ByteArrayOutputStream()
        var truncationReason = TruncationReason.NONE
        try {
            extractor.setDataSource(fd)
            var trackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (trackIndex < 0 || trackFormat == null) {
                return DecodedPcmResult(ByteArray(0), TruncationReason.NONE)
            }
            extractor.selectTrack(trackIndex)
            val mime = requireNotNull(trackFormat.getString(MediaFormat.KEY_MIME))
            val activeCodec = MediaCodec.createDecoderByType(mime)
            codec = activeCodec
            activeCodec.configure(trackFormat, null, null, 0)
            activeCodec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var sampleRate =
                trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE, 24_000).coerceAtLeast(1)
            var channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT, 1).coerceAtLeast(1)
            var pcmEncoding =
                trackFormat.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            val deadlineNs = System.nanoTime() + DECODE_WALL_LIMIT_MS * 1_000_000L
            var iterations = 0

            while (!outputDone) {
                execution.ensureActive()
                if (++iterations > MAX_DECODE_LOOP_ITERATIONS || System.nanoTime() >= deadlineNs) {
                    truncationReason = TruncationReason.EARLY_ABORT
                    break
                }
                if (!inputDone) {
                    val inIdx = activeCodec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val buf = activeCodec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(buf, 0)
                        if (sampleSize < 0) {
                            activeCodec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            activeCodec.queueInputBuffer(
                                inIdx,
                                0,
                                sampleSize,
                                extractor.sampleTime,
                                0,
                            )
                            extractor.advance()
                        }
                    }
                }
                val outIdx = activeCodec.dequeueOutputBuffer(info, 10_000L)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val outFmt = activeCodec.outputFormat
                    sampleRate =
                        outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE, sampleRate).coerceAtLeast(1)
                    channels =
                        outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT, channels).coerceAtLeast(1)
                    pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING, pcmEncoding)
                } else if (outIdx >= 0) {
                    val outBuf = activeCodec.getOutputBuffer(outIdx)
                    var clipped = false
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        clipped =
                            appendDownsampledMono16k(
                                outBuf,
                                info.size,
                                sampleRate,
                                channels,
                                pcmOut,
                                MAX_DECODED_PCM_BYTES,
                                pcmEncoding,
                            )
                    }
                    activeCodec.releaseOutputBuffer(outIdx, false)
                    val reachedCap = pcmOut.size() >= MAX_DECODED_PCM_BYTES
                    val reachedEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    if (clipped || (reachedCap && !reachedEos)) {
                        truncationReason = TruncationReason.DURATION_CAP
                        outputDone = true
                    } else if (reachedCap || reachedEos) {
                        outputDone = true
                    }
                }
            }
            return DecodedPcmResult(pcmOut.toByteArray(), truncationReason)
        } catch (cancel: CancellationException) {
            throw cancel
        } finally {
            suspendRunCatching { codec?.stop() }
            suspendRunCatching { codec?.release() }
            suspendRunCatching { extractor.release() }
        }
    }

    companion object {
        const val PCM_SAMPLE_RATE_HZ = 16_000
        const val PCM_CHANNEL_COUNT = 1
        internal const val MAX_DECODED_DURATION_SEC = 120
        internal const val MAX_DECODED_DURATION_MS = MAX_DECODED_DURATION_SEC * 1_000L
        internal const val MAX_DECODED_PCM_BYTES = MAX_DECODED_DURATION_SEC * PCM_SAMPLE_RATE_HZ * 2
        internal const val DECODE_TIMEOUT_MS = 30_000L
        internal const val DECODE_WALL_LIMIT_MS = 28_000L
        internal const val MAX_DECODE_LOOP_ITERATIONS = 60_000
        internal const val SUPPORT_PROBE_TIMEOUT_MS = 6_000L
        internal const val TRAILING_SILENCE_MS = 500
        internal const val TRAILING_SILENCE_BYTES =
            (PCM_SAMPLE_RATE_HZ * 2 * TRAILING_SILENCE_MS) / 1_000
        internal const val EMPTY_RESULT_GRACE_MS = 1_200L
        internal const val EXTRA_UNSTABLE_TEXT = "android.speech.extra.UNSTABLE_TEXT"

        internal fun combinePartialText(primary: String, unstable: String): String {
            val cleanPrimary = primary.trim()
            val cleanUnstable = unstable.trim()
            if (cleanPrimary.isEmpty()) return cleanUnstable
            if (cleanUnstable.isEmpty()) return cleanPrimary
            if (cleanUnstable.startsWith(cleanPrimary, ignoreCase = true)) return cleanUnstable
            if (cleanPrimary.endsWith(cleanUnstable, ignoreCase = true)) return cleanPrimary
            return "$cleanPrimary $cleanUnstable"
        }

        internal fun buildMetadataFromChunks(
            chunks: List<ParsedRecognitionChunk>,
            localeIdentifier: String,
            languageCode: String,
            audioDurationMs: Long,
            truncatedAtMs: Long? = null,
            generatedAtEpochMs: Long = System.currentTimeMillis(),
        ): VoiceTranscriptMetadata {
            val fullText =
                chunks.map { it.text.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
            val mergedSegments = mutableListOf<VoiceTranscriptSegment>()
            val hasExplicitParts = chunks.any { it.segments.isNotEmpty() }
            if (hasExplicitParts) {
                var cursorMs = 0L
                for (chunk in chunks) {
                    if (chunk.segments.isNotEmpty()) {
                        val baseOffset =
                            if (chunk.segments.first().startMs < cursorMs) cursorMs else 0L
                        for (seg in chunk.segments) {
                            val shiftedStart = (seg.startMs + baseOffset).coerceAtLeast(cursorMs)
                            mergedSegments +=
                                VoiceTranscriptSegment(
                                    index = mergedSegments.size,
                                    text = seg.text,
                                    startMs = shiftedStart,
                                    durationMs = seg.durationMs,
                                    confidence = seg.confidence,
                                )
                            cursorMs = maxOf(cursorMs, shiftedStart + seg.durationMs)
                        }
                    } else {
                        val tokens = chunk.text.split(Regex("\\s+")).filter { it.isNotBlank() }
                        val remainingMs = (audioDurationMs - cursorMs).coerceAtLeast(0L)
                        val stepMs =
                            if (tokens.isNotEmpty() && remainingMs > 0L)
                                (remainingMs / tokens.size).coerceAtLeast(120L)
                            else 350L
                        for (token in tokens) {
                            mergedSegments +=
                                VoiceTranscriptSegment(
                                    index = mergedSegments.size,
                                    text = token,
                                    startMs = cursorMs,
                                    durationMs = stepMs,
                                )
                            cursorMs += stepMs
                        }
                    }
                }
            }
            if (mergedSegments.isEmpty()) {
                val tokens = fullText.split(Regex("\\s+")).filter { it.isNotBlank() }
                val stepMs =
                    if (tokens.isNotEmpty() && audioDurationMs > 0L)
                        (audioDurationMs / tokens.size).coerceAtLeast(120L)
                    else 350L
                tokens.forEachIndexed { idx, token ->
                    mergedSegments +=
                        VoiceTranscriptSegment(
                            index = idx,
                            text = token,
                            startMs = idx * stepMs,
                            durationMs = stepMs,
                        )
                }
            }
            return VoiceTranscriptMetadata(
                engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                languageCode = VoiceTranscriptCatalog.canonicalBaseCode(languageCode),
                localeIdentifier = localeIdentifier,
                audioDurationMs = audioDurationMs.coerceAtLeast(0L),
                truncatedAtMs = truncatedAtMs,
                segments = mergedSegments,
                fullText = fullText,
                generatedAtEpochMs = generatedAtEpochMs,
            )
        }

        /** Derives STT timeout strictly from actual decoded 16 kHz mono PCM16 byte length. */
        internal fun deriveSttTimeoutMs(pcmByteCount: Int): Long {
            val decodedDurationMs =
                (pcmByteCount.toLong().coerceAtLeast(0L) * 1_000L) / (PCM_SAMPLE_RATE_HZ * 2L)
            return (decodedDurationMs.coerceAtLeast(15_000L) + 30_000L).coerceIn(30_000L, 120_000L)
        }

        internal data class ResolvedTruncation(val audioDurationMs: Long, val truncatedAtMs: Long?)

        internal fun resolveDurationAndTruncation(
            reportedDurationMs: Long,
            decodedPcmBytes: Int,
            truncationReason: TruncationReason,
        ): ResolvedTruncation {
            val decodedDurationMs =
                (decodedPcmBytes.toLong().coerceAtLeast(0L) * 1_000L) / (PCM_SAMPLE_RATE_HZ * 2L)
            val base = maxOf(reportedDurationMs.coerceAtLeast(0L), decodedDurationMs)
            return when (truncationReason) {
                TruncationReason.NONE -> ResolvedTruncation(base, null)
                TruncationReason.DURATION_CAP ->
                    ResolvedTruncation(
                        audioDurationMs = maxOf(base, MAX_DECODED_DURATION_MS + 1_000L),
                        truncatedAtMs = MAX_DECODED_DURATION_MS,
                    )
                TruncationReason.EARLY_ABORT ->
                    // Preserve actual short clip duration instead of inflating to 121s while
                    // keeping `truncatedAtMs > 0` (`VoiceTranscriptMetadata.init`) and
                    // `isTruncated` (`duration > cutoff + 500`) valid even for 2..31 PCM bytes.
                    decodedDurationMs.coerceAtLeast(1L).let { cutoffMs ->
                        ResolvedTruncation(
                            audioDurationMs = maxOf(base, cutoffMs + 1_000L),
                            truncatedAtMs = cutoffMs,
                        )
                    }
            }
        }

        internal fun resolveEffectiveAudioDurationMs(
            reportedDurationMs: Long,
            decodedPcmBytes: Int,
            truncated: Boolean,
        ): Long =
            resolveDurationAndTruncation(
                    reportedDurationMs = reportedDurationMs,
                    decodedPcmBytes = decodedPcmBytes,
                    truncationReason =
                        if (truncated) TruncationReason.DURATION_CAP else TruncationReason.NONE,
                )
                .audioDurationMs

        internal fun appendDownsampledMono16k(
            buffer: ByteBuffer,
            byteCount: Int,
            srcSampleRate: Int,
            channels: Int,
            output: ByteArrayOutputStream,
            maxOutputBytes: Int = MAX_DECODED_PCM_BYTES,
            pcmEncoding: Int = AudioFormat.ENCODING_PCM_16BIT,
        ): Boolean {
            val bytesPerSample =
                when (pcmEncoding) {
                    AudioFormat.ENCODING_PCM_16BIT -> 2
                    AudioFormat.ENCODING_PCM_FLOAT -> 4
                    AudioFormat.ENCODING_PCM_8BIT -> 1
                    else -> throw IllegalArgumentException("Unsupported PCM encoding: $pcmEncoding")
                }
            val safeChannels = channels.coerceAtLeast(1)
            val frameSizeBytes = bytesPerSample * safeChannels
            val remainingBytes = maxOutputBytes - output.size()
            if (remainingBytes < 2 || byteCount < frameSizeBytes) {
                return byteCount >= frameSizeBytes && remainingBytes < 2
            }
            val safeRate = srcSampleRate.coerceAtLeast(1)
            val safeBytes = byteCount.coerceAtMost(buffer.remaining())
            val little = buffer.slice().order(ByteOrder.LITTLE_ENDIAN)
            val frameCount = safeBytes / frameSizeBytes
            if (frameCount <= 0) return false

            val mono = ShortArray(frameCount)
            for (i in 0 until frameCount) {
                var sum = 0.0
                for (c in 0 until safeChannels) {
                    sum +=
                        when (pcmEncoding) {
                            AudioFormat.ENCODING_PCM_16BIT -> little.short.toDouble()
                            AudioFormat.ENCODING_PCM_FLOAT -> {
                                val sample = little.float.toDouble()
                                if (sample.isNaN()) 0.0 else sample.coerceIn(-1.0, 1.0) * 32767.0
                            }
                            AudioFormat.ENCODING_PCM_8BIT -> {
                                val unsigned = little.get().toInt() and 0xFF
                                ((unsigned - 128) / 128.0) * 32767.0
                            }
                            else -> 0.0
                        }
                }
                mono[i] =
                    (sum / safeChannels)
                        .roundToInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
            }

            val maxOutFrames = remainingBytes / 2
            if (safeRate == PCM_SAMPLE_RATE_HZ) {
                val emitFrames = frameCount.coerceAtMost(maxOutFrames)
                val bytes = ByteArray(emitFrames * 2)
                ByteBuffer.wrap(bytes)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .asShortBuffer()
                    .put(mono, 0, emitFrames)
                output.write(bytes)
                return frameCount > maxOutFrames
            }

            val expectedOutFrames =
                (frameCount.toLong() * PCM_SAMPLE_RATE_HZ.toLong()) / safeRate.toLong()
            val outFrames = expectedOutFrames.coerceIn(1L, maxOutFrames.toLong()).toInt()
            val resampled = ByteBuffer.allocate(outFrames * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until outFrames) {
                val srcPos = (i.toDouble() * safeRate) / PCM_SAMPLE_RATE_HZ.toDouble()
                val idx0 = srcPos.toInt().coerceIn(0, frameCount - 1)
                val idx1 = (idx0 + 1).coerceIn(0, frameCount - 1)
                val frac = srcPos - idx0
                val sample = (mono[idx0] * (1.0 - frac) + mono[idx1] * frac).toInt()
                resampled.putShort(
                    sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                )
            }
            output.write(resampled.array())
            return expectedOutFrames > maxOutFrames.toLong()
        }

        fun isDeviceSupported(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < VoiceTranscriptMetadata.ANDROID_FILE_INPUT_MIN_API) {
                return false
            }
            return runCatching {
                    SpeechRecognizer.isOnDeviceRecognitionAvailable(context.applicationContext)
                }
                .getOrDefault(false)
        }

        internal fun buildSupportProbeIntent(): Intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }

        internal data class OnDeviceFileRecognitionIntentSpec(
            val action: String,
            val stringExtras: Map<String, String>,
            val booleanExtras: Map<String, Boolean>,
            val intExtras: Map<String, Int>,
        )

        @SuppressLint("InlinedApi")
        internal fun buildOnDeviceFileRecognitionSpec(
            localeIdentifier: String,
            apiLevel: Int = Build.VERSION.SDK_INT,
        ): OnDeviceFileRecognitionIntentSpec {
            require(apiLevel >= VoiceTranscriptMetadata.ANDROID_FILE_INPUT_MIN_API) {
                "EXTRA_AUDIO_SOURCE requires API 33+"
            }
            val boolExtras =
                linkedMapOf(
                    RecognizerIntent.EXTRA_PREFER_OFFLINE to true,
                    RecognizerIntent.EXTRA_PARTIAL_RESULTS to true,
                )
            if (apiLevel >= 34) {
                boolExtras[RecognizerIntent.EXTRA_REQUEST_WORD_TIMING] = true
                boolExtras[RecognizerIntent.EXTRA_REQUEST_WORD_CONFIDENCE] = true
            }
            return OnDeviceFileRecognitionIntentSpec(
                action = RecognizerIntent.ACTION_RECOGNIZE_SPEECH,
                stringExtras =
                    linkedMapOf(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL to
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        RecognizerIntent.EXTRA_LANGUAGE to localeIdentifier,
                        RecognizerIntent.EXTRA_SEGMENTED_SESSION to
                            RecognizerIntent.EXTRA_AUDIO_SOURCE,
                    ),
                booleanExtras = boolExtras,
                intExtras =
                    linkedMapOf(
                        RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING to
                            AudioFormat.ENCODING_PCM_16BIT,
                        RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE to PCM_SAMPLE_RATE_HZ,
                        RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT to PCM_CHANNEL_COUNT,
                    ),
            )
        }

        @SuppressLint("InlinedApi")
        internal fun buildOnDeviceFileRecognitionIntent(
            localeIdentifier: String,
            audioSource: ParcelFileDescriptor?,
            apiLevel: Int = Build.VERSION.SDK_INT,
        ): Intent {
            val spec = buildOnDeviceFileRecognitionSpec(localeIdentifier, apiLevel)
            val source = requireNotNull(audioSource) { "Audio source descriptor is required" }
            return Intent(spec.action).apply {
                spec.stringExtras.forEach { (k, v) -> putExtra(k, v) }
                spec.booleanExtras.forEach { (k, v) -> putExtra(k, v) }
                spec.intExtras.forEach { (k, v) -> putExtra(k, v) }
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, source)
            }
        }
    }
}
