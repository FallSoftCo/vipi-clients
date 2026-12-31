package co.fallsoft.vipi.immersion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.pronunciation.PronunciationV3Core
import co.fallsoft.vipi.pronunciation.ProsodyMirrorCore
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.speech.DualHeadRawPass
import co.fallsoft.vipi.speech.PronunciationDualHeadOnnx
import co.fallsoft.vipi.speech.PronunciationHeadCOnnx
import co.fallsoft.vipi.speech.VoicePracticeHalfDuplexGate
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class RegisteredViewportItem(
    val candidate: ViewportSpeechMatcherCore.VisibleSpeechCandidate,
    val onReplay: (() -> Unit)? = null,
    val loadReferencePfd: (suspend () -> ParcelFileDescriptor?)? = null,
    val onPracticed: ((String) -> Unit)? = null,
)

internal data class ViewportActiveHighlight(
    val candidateId: String,
    val match: ViewportSpeechMatcherCore.ViewportMatchResult,
    val feedback: PronunciationV3Core.CoachFeedback,
    val learnerProsody: ProsodyMirrorCore.PitchPhonationSummary?,
    val headDTrajectorySimilarity: Double?,
    val onReplay: (() -> Unit)?,
    val loadReferencePfd: (suspend () -> ParcelFileDescriptor?)?,
    val onPracticed: ((String) -> Unit)?,
)

internal enum class ViewportMirrorPhase {
    IDLE,
    LISTENING,
    ANALYZING,
}

/**
 * Global Viewport Voice Mirror state & RAM-only continuous VAD capture engine.
 *
 * Triggered by a global triple-tap anywhere on screen: streams `16 kHz` mono audio strictly in RAM
 * (zeroed on stop, never saved to disk), detects utterance boundaries via
 * [ViewportSpeechMatcherCore.stepVadFrame], runs `Dual-Head v3` once (`11–64 ms`), matches against
 * every visible candidate in [VisibleSpeechRegistry] (`< 2 ms`), scores with `Head-C` (`~1.5 ms`),
 * and illuminates the exact matched bubble/word in place.
 */
@Stable
internal object ViewportVoiceMirrorController {
    private const val TAG = "ViewportVoiceMirror"
    private const val SAMPLE_RATE = 16_000
    private const val FRAME_SAMPLES = 320 // 20 ms
    private const val MAX_BUFFER_SAMPLES = SAMPLE_RATE * 6
    private const val TRIPLE_TAP_DEBOUNCE_MS = 350L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val registry = mutableStateMapOf<String, RegisteredViewportItem>()
    private val micActive = AtomicBoolean(false)
    private val halfDuplexOwner = Any()
    private var captureThread: Thread? = null
    private var micStartJob: Job? = null
    private var analyzeJob: Job? = null
    private var highlightExpiryJob: Job? = null
    private var lastTripleTapMs: Long = 0L
    private var currentAnchorY: Double? = null

    init {
        VoicePracticeHalfDuplexGate.registerMicOwner(halfDuplexOwner) {
            scope.launch { stopListening(clearHighlight = false) }
        }
    }

    var phase by mutableStateOf(ViewportMirrorPhase.IDLE)
        private set

    var liveRms by mutableFloatStateOf(0f)
        private set

    private val bottomDockOwners = mutableStateMapOf<Any, Boolean>()

    fun registerBottomDockHost(owner: Any) {
        bottomDockOwners[owner] = true
    }

    fun unregisterBottomDockHost(owner: Any) {
        bottomDockOwners.remove(owner)
    }

    val hasBottomDockHost: Boolean
        get() = bottomDockOwners.isNotEmpty()

    var activeHighlight by mutableStateOf<ViewportActiveHighlight?>(null)
        private set

    var statusNotice by mutableStateOf<String?>(null)
        private set

    var expandedMirrorTarget by mutableStateOf<ViewportActiveHighlight?>(null)
        private set

    var uiTestDeepDiveRecordingRms by mutableStateOf<Float?>(null)
        private set

    val showBottomPracticeBar: Boolean
        get() =
            expandedMirrorTarget == null &&
                (phase != ViewportMirrorPhase.IDLE ||
                    activeHighlight != null ||
                    statusNotice != null)

    var pendingPermissionRequest by mutableStateOf(false)
        private set

    fun registerCandidate(item: RegisteredViewportItem) {
        if (item.candidate.text.isBlank()) {
            registry.remove(item.candidate.id)
        } else {
            registry[item.candidate.id] = item
        }
    }

    fun unregisterCandidate(id: String) {
        registry.remove(id)
    }

    fun visibleCandidatesSnapshot(): List<RegisteredViewportItem> = registry.values.toList()

    fun isActive(): Boolean = phase != ViewportMirrorPhase.IDLE

    fun openExpandedMirror(highlight: ViewportActiveHighlight) {
        stopListening(clearHighlight = false)
        expandedMirrorTarget = highlight
    }

    fun closeExpandedMirror() {
        expandedMirrorTarget = null
        uiTestDeepDiveRecordingRms = null
    }

    fun dismissAll() {
        stopListening(clearHighlight = true)
        expandedMirrorTarget = null
        uiTestDeepDiveRecordingRms = null
        statusNotice = null
    }

    @androidx.annotation.VisibleForTesting
    internal fun applyDeepDiveRecordingRmsForUiTest(rms: Float?) {
        uiTestDeepDiveRecordingRms = rms
    }

    @androidx.annotation.VisibleForTesting
    internal fun applyStateForUiTest(
        phase: ViewportMirrorPhase = ViewportMirrorPhase.IDLE,
        liveRms: Float = 0f,
        activeHighlight: ViewportActiveHighlight? = null,
        statusNotice: String? = null,
    ) {
        stopListening(clearHighlight = false)
        this.phase = phase
        this.liveRms = liveRms
        this.activeHighlight = activeHighlight
        this.statusNotice = statusNotice
    }

    fun toggleFromTripleTap(context: Context, anchorYNormalized: Double) {
        val now = System.currentTimeMillis()
        if (now - lastTripleTapMs < TRIPLE_TAP_DEBOUNCE_MS) return
        lastTripleTapMs = now
        if (phase != ViewportMirrorPhase.IDLE) {
            stopListening(clearHighlight = false)
            return
        }
        currentAnchorY = anchorYNormalized.coerceIn(0.0, 1.0)
        startListening(context.applicationContext)
    }

    fun onMicPermissionResult(context: Context, granted: Boolean) {
        pendingPermissionRequest = false
        if (granted) {
            startListening(context.applicationContext)
        } else {
            statusNotice = context.getString(co.fallsoft.vipi.R.string.prosody_mirror_mic_denied)
        }
    }

    fun startListening(context: Context) {
        val app = context.applicationContext
        val hasPerm =
            ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            pendingPermissionRequest = true
            return
        }
        stopCaptureThread()
        statusNotice = null
        phase = ViewportMirrorPhase.LISTENING
        liveRms = 0f
        val ticket = VoicePracticeHalfDuplexGate.prepareMicCapture(halfDuplexOwner)
        micStartJob?.cancel()
        micStartJob = scope.launch {
            if (ticket.tailGuardMs > 0L) delay(ticket.tailGuardMs)
            if (
                !VoicePracticeHalfDuplexGate.isEpochCurrent(ticket.epoch) ||
                    phase != ViewportMirrorPhase.LISTENING
            ) {
                return@launch
            }
            launchRamVadCapture(app, ticket.epoch)
        }
    }

    fun stopListening(clearHighlight: Boolean) {
        micStartJob?.cancel()
        micStartJob = null
        stopCaptureThread()
        VoicePracticeHalfDuplexGate.endMicCapture(halfDuplexOwner)
        analyzeJob?.cancel()
        analyzeJob = null
        phase = ViewportMirrorPhase.IDLE
        liveRms = 0f
        if (clearHighlight) {
            highlightExpiryJob?.cancel()
            activeHighlight = null
        }
    }

    private fun stopCaptureThread() {
        micActive.set(false)
        captureThread?.join(350)
        captureThread = null
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun launchRamVadCapture(app: Context, epoch: Long) {
        if (!VoicePracticeHalfDuplexGate.isEpochCurrent(epoch)) return
        val minBuf =
            AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        if (minBuf <= 0) {
            phase = ViewportMirrorPhase.IDLE
            return
        }
        val record =
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf * 2, FRAME_SAMPLES * 8),
            )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            phase = ViewportMirrorPhase.IDLE
            return
        }
        micActive.set(true)
        record.startRecording()
        captureThread =
            Thread({ runCaptureLoop(app, record) }, "vipi-viewport-mirror-mic").apply { start() }
    }

    private fun runCaptureLoop(app: Context, record: AudioRecord) {
        val frameShort = ShortArray(FRAME_SAMPLES)
        val frameFloat = FloatArray(FRAME_SAMPLES)
        val utterBuf = FloatArray(MAX_BUFFER_SAMPLES)
        var utterLen = 0
        var vadState = ViewportSpeechMatcherCore.VadFrameState()
        try {
            while (micActive.get()) {
                val read = record.read(frameShort, 0, FRAME_SAMPLES)
                if (read <= 0) continue
                for (i in 0 until read) frameFloat[i] = frameShort[i] / 32_768f
                val rms = ViewportSpeechMatcherCore.frameRms(frameFloat, 0, read)
                val level = (rms * 5.5).toFloat().coerceIn(0f, 1f)
                scope.launch { if (phase != ViewportMirrorPhase.IDLE) liveRms = level }

                val (nextVad, event) = ViewportSpeechMatcherCore.stepVadFrame(vadState, rms)
                vadState = nextVad
                if (
                    nextVad.speechActive ||
                        event == ViewportSpeechMatcherCore.VadEvent.UTTERANCE_READY
                ) {
                    val copy = minOf(read, MAX_BUFFER_SAMPLES - utterLen)
                    if (copy > 0) {
                        System.arraycopy(frameFloat, 0, utterBuf, utterLen, copy)
                        utterLen += copy
                    }
                } else {
                    utterLen = 0
                }

                when (event) {
                    ViewportSpeechMatcherCore.VadEvent.UTTERANCE_READY -> {
                        if (utterLen >= SAMPLE_RATE / 5) {
                            val clip = utterBuf.copyOf(utterLen)
                            utterBuf.fill(0f)
                            utterLen = 0
                            dispatchUtteranceAnalysis(app, clip)
                        } else {
                            utterBuf.fill(0f)
                            utterLen = 0
                        }
                    }
                    ViewportSpeechMatcherCore.VadEvent.AUTO_SLEEP -> {
                        micActive.set(false)
                        scope.launch { stopListening(clearHighlight = false) }
                    }
                    else -> Unit
                }
            }
        } catch (err: Exception) {
            Log.d(TAG, "Viewport mic capture stopped: ${err.message}")
        } finally {
            runCatching { record.stop() }
            runCatching { record.release() }
            frameShort.fill(0)
            frameFloat.fill(0f)
            utterBuf.fill(0f)
        }
    }

    private fun dispatchUtteranceAnalysis(app: Context, pcm16k: FloatArray) {
        val candidatesSnapshot = visibleCandidatesSnapshot()
        if (candidatesSnapshot.isEmpty()) {
            pcm16k.fill(0f)
            return
        }
        val anchorY = currentAnchorY
        analyzeJob?.cancel()
        analyzeJob = scope.launch {
            if (phase == ViewportMirrorPhase.LISTENING) phase = ViewportMirrorPhase.ANALYZING
            try {
                val highlight =
                    withContext(Dispatchers.Default) {
                        analyzeUtteranceAgainstViewport(app, pcm16k, candidatesSnapshot, anchorY)
                    }
                if (highlight != null) {
                    activeHighlight = highlight
                    highlight.onPracticed?.invoke(highlight.match.matchedText)
                    scheduleHighlightAutoClear()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                Log.d(TAG, "Viewport utterance analysis deferred: ${err.message}")
            } finally {
                pcm16k.fill(0f)
                if (micActive.get()) phase = ViewportMirrorPhase.LISTENING
            }
        }
    }

    private suspend fun analyzeUtteranceAgainstViewport(
        app: Context,
        pcm16k: FloatArray,
        items: List<RegisteredViewportItem>,
        anchorY: Double?,
    ): ViewportActiveHighlight? {
        val rawPass = tryEncodeV3(app, pcm16k)
        val pcmDouble = DoubleArray(pcm16k.size) { pcm16k[it].toDouble() }
        val learnerDsp =
            try {
                ProsodyMirrorCore.analyzePitchAndPhonation(pcmDouble)
            } finally {
                pcmDouble.fill(0.0)
            }
        if (rawPass == null) {
            return buildDspFallbackHighlight(items, anchorY, learnerDsp)
        }
        val match =
            ViewportSpeechMatcherCore.matchVisibleCandidate(
                spokenIpaTokens = rawPass.greedyIpaTokens,
                candidates = items.map { it.candidate },
                anchorYNormalized = anchorY,
            ) ?: return null
        val owner = items.firstOrNull { it.candidate.id == match.candidateId } ?: return null
        val feedback = scoreMatchedSpan(app, rawPass, match)
        return ViewportActiveHighlight(
            candidateId = match.candidateId,
            match = match,
            feedback = feedback,
            learnerProsody = learnerDsp,
            headDTrajectorySimilarity = null,
            onReplay = owner.onReplay,
            loadReferencePfd = owner.loadReferencePfd,
            onPracticed = owner.onPracticed,
        )
    }

    private suspend fun tryEncodeV3(app: Context, pcm16k: FloatArray): DualHeadRawPass? =
        try {
            PronunciationDualHeadOnnx.encodeRaw(context = app, samples = pcm16k)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Exception) {
            Log.d(TAG, "v3 ONNX encoder unavailable yet (${err.message}); using DSP fallback")
            null
        }

    private suspend fun scoreMatchedSpan(
        app: Context,
        raw: DualHeadRawPass,
        match: ViewportSpeechMatcherCore.ViewportMatchResult,
    ): PronunciationV3Core.CoachFeedback {
        val words = match.matchedWordTokens.map { it.surface }
        val targetGroups = ArrayList<IntArray>()
        val wordFlags = ArrayList<Boolean>()
        val phoneToWord = ArrayList<Int>()
        val expectedIpas = ArrayList<String>()
        match.matchedWordTokens.forEachIndexed { wIdx, span ->
            var firstInWord = true
            for (tok in span.ipaTokens) {
                val id = raw.tokenToId[tok] ?: continue
                targetGroups.add(intArrayOf(id))
                wordFlags.add(firstInWord)
                phoneToWord.add(wIdx)
                expectedIpas.add(tok)
                firstInWord = false
            }
        }
        val batch =
            PronunciationV3Core.buildHeadCFeatures(
                logProbs = raw.logProbs.toTypedArray(),
                prosody = raw.rawProsody.toTypedArray(),
                clipEmbed = raw.clipEmbed.toTypedArray(),
                xRms = raw.xRms,
                targetGroups = targetGroups,
                wordInitialFlags = wordFlags.toBooleanArray(),
            )
        val headCScores =
            try {
                PronunciationHeadCOnnx.score(context = app, batch = batch)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                Log.d(TAG, "Head-C scoring skipped: ${err.message}")
                null
            }
        val heardIpas = batch.phones.map { raw.tokens.getOrElse(it.heardTokenId) { "" } }
        val rawGops = DoubleArray(batch.phones.size) { batch.phones[it].rawGopPeakLp }
        val meanVoiced =
            if (raw.prosodyFrames.isEmpty()) 0.0
            else raw.prosodyFrames.sumOf { it.voicedProb } / raw.prosodyFrames.size.toDouble()
        val peakCreak = raw.prosodyFrames.maxOfOrNull { it.creakyProb } ?: 0.0
        val expectsCreak =
            match.language.startsWith("vi", ignoreCase = true) &&
                match.matchedText.any { it in VIETNAMESE_GLOTTAL_TONE_CHARS }
        return PronunciationV3Core.composeFeedback(
            words = words,
            phoneToWordIndex = phoneToWord.toIntArray(),
            expectedIpaByPhone = expectedIpas,
            heardIpaByPhone = heardIpas,
            headCScores = headCScores,
            rawGops = rawGops,
            meanVoicedProb = meanVoiced,
            expectedGlottalCreak = expectsCreak,
            learnerPeakCreakProb = peakCreak,
        )
    }

    private fun buildDspFallbackHighlight(
        items: List<RegisteredViewportItem>,
        anchorY: Double?,
        dsp: ProsodyMirrorCore.PitchPhonationSummary,
    ): ViewportActiveHighlight? {
        if (dsp.voicedFrames < 6) return null
        val target =
            items.minByOrNull { kotlin.math.abs(it.candidate.centerYNormalized - (anchorY ?: 0.5)) }
                ?: return null
        val spans =
            ViewportSpeechMatcherCore.tokenizeWithIpa(
                target.candidate.text,
                target.candidate.language,
                target.candidate.readingHint,
                target.candidate.ipaHint,
            )
        if (spans.isEmpty()) return null
        val match =
            ViewportSpeechMatcherCore.ViewportMatchResult(
                candidateId = target.candidate.id,
                matchedText = target.candidate.text,
                wordStart = 0,
                wordEndInclusive = spans.lastIndex,
                charStart = 0,
                charEndExclusive = target.candidate.text.length,
                language = target.candidate.language,
                confidence = 0.72,
                acousticSimilarity = 0.72,
                matchedWordTokens = spans,
                hasReferenceAudio = target.candidate.hasReferenceAudio,
                sourceKind = target.candidate.sourceKind,
            )
        val feedback =
            PronunciationV3Core.CoachFeedback(
                tone = PronunciationV3Core.CoachTone.RETRY_QUIET,
                tipKind = PronunciationV3Core.ArticulatoryTipKind.NATURAL_RHYTHM,
                focusWordIndex = null,
                focusWordText = null,
                expectedIpa = null,
                heardIpa = null,
                wordStatuses =
                    spans.map {
                        PronunciationV3Core.WordFeedback(
                            it.wordIndex,
                            it.surface,
                            PronunciationV3Core.WordVisualStatus.NEUTRAL,
                        )
                    },
            )
        return ViewportActiveHighlight(
            candidateId = target.candidate.id,
            match = match,
            feedback = feedback,
            learnerProsody = dsp,
            headDTrajectorySimilarity = null,
            onReplay = target.onReplay,
            loadReferencePfd = target.loadReferencePfd,
            onPracticed = target.onPracticed,
        )
    }

    private fun scheduleHighlightAutoClear() {
        highlightExpiryJob?.cancel()
        highlightExpiryJob = scope.launch {
            delay(9_000L)
            if (phase == ViewportMirrorPhase.IDLE) activeHighlight = null
        }
    }

    private val VIETNAMESE_GLOTTAL_TONE_CHARS =
        setOf(
            'ã',
            'ẫ',
            'ẵ',
            'ẽ',
            'ễ',
            'ĩ',
            'õ',
            'ỗ',
            'ỡ',
            'ũ',
            'ữ',
            'ỹ',
            'ạ',
            'ậ',
            'ặ',
            'ẹ',
            'ệ',
            'ị',
            'ọ',
            'ộ',
            'ợ',
            'ụ',
            'ự',
            'ỵ',
        )
}
