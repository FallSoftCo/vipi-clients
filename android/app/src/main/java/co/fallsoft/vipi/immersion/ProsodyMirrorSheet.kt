package co.fallsoft.vipi.immersion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.PronunciationV3Core
import co.fallsoft.vipi.pronunciation.ProsodyMirrorCore
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.speech.PronunciationDualHeadOnnx
import co.fallsoft.vipi.speech.PronunciationHeadCOnnx
import co.fallsoft.vipi.speech.VoicePracticeHalfDuplexGate
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ProsodyComparisonResult(
    val reference: ProsodyMirrorCore.PitchPhonationSummary,
    val learner: ProsodyMirrorCore.PitchPhonationSummary,
    val pitchMatch: Double,
    val rhythmMatch: Double,
) {
    companion object {
        fun normalizedCurve(summary: ProsodyMirrorCore.PitchPhonationSummary): List<Double> {
            val voiced = summary.semitoneCurve.filterNotNull()
            if (voiced.size < 2) return emptyList()
            val lo = voiced.min()
            val hi = voiced.max()
            val span = max(2.0, hi - lo)
            return voiced.map { ((it - lo) / span).coerceIn(0.0, 1.0) }
        }

        fun compare(
            reference: ProsodyMirrorCore.PitchPhonationSummary,
            learner: ProsodyMirrorCore.PitchPhonationSummary,
        ): ProsodyComparisonResult {
            val pitchMatch =
                contourSimilarity(
                    normalizedCurve(reference),
                    normalizedCurve(learner),
                    reference.slopeSemitones,
                    learner.slopeSemitones,
                )
            val refDuration = max(10.0, reference.voicedFrames * 10.0)
            val refWord = max(refDuration, reference.activeFrames * 10.0)
            val userDuration = max(10.0, learner.voicedFrames * 10.0)
            val userWord = max(userDuration, learner.activeFrames * 10.0)
            val rel =
                ProsodyMirrorCore.compareRelativeDuration(
                    learnerSegmentMs = userDuration,
                    learnerWordMs = userWord,
                    nativeSegmentMs = refDuration,
                    nativeWordMs = refWord,
                )
            val rhythmMatch = (1.0 - abs(1.0 - rel.ratio)).coerceIn(0.0, 1.0)
            return ProsodyComparisonResult(reference, learner, pitchMatch, rhythmMatch)
        }

        private fun contourSimilarity(
            a: List<Double>,
            b: List<Double>,
            refSlope: Double,
            userSlope: Double,
        ): Double {
            val sa = resample(a, 24)
            val sb = resample(b, 24)
            if (sa.isEmpty() || sa.size != sb.size) return 0.0
            val mae = sa.indices.sumOf { abs(sa[it] - sb[it]) } / sa.size.toDouble()
            val shape = (1.0 - mae * 1.4).coerceIn(0.0, 1.0)
            val slopePenalty =
                if (abs(refSlope) > 2.0 && (refSlope * userSlope) < 0.0) 0.25 else 0.0
            return (shape - slopePenalty).coerceAtLeast(0.0)
        }

        private fun resample(values: List<Double>, count: Int): List<Double> {
            if (values.size < 2 || count < 2) return values
            return List(count) { idx ->
                val pos = idx.toDouble() * (values.size - 1).toDouble() / (count - 1).toDouble()
                val lo = floor(pos).toInt()
                val hi = (lo + 1).coerceAtMost(values.size - 1)
                val frac = pos - lo.toDouble()
                values[lo] * (1.0 - frac) + values[hi] * frac
            }
        }
    }
}

/** Strictly RAM-only 16 kHz mono PCM16 recorder (`<= 12s`, zero disk writes, zeroed on stop). */
private class RamPcm16MicCapture {
    private val active = AtomicBoolean(false)
    private var worker: Thread? = null
    private val lock = Any()
    private val buffer = ShortArray(16_000 * 12)
    private var count = 0

    @Volatile
    var liveRms: Float = 0f
        private set

    @android.annotation.SuppressLint("MissingPermission")
    fun start(): Boolean {
        stopAndDiscard()
        val minBuf =
            AudioRecord.getMinBufferSize(
                16_000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        if (minBuf <= 0) return false
        val record =
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                16_000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf * 2, 4096),
            )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            try {
                record.release()
            } catch (error: IllegalStateException) {
                Log.d("ProsodyMirror", "AudioRecord release after init failure: ${error.message}")
            }
            return false
        }
        synchronized(lock) { count = 0 }
        try {
            record.startRecording()
        } catch (error: IllegalStateException) {
            Log.d("ProsodyMirror", "AudioRecord startRecording failed: ${error.message}")
            runCatching { record.release() }
            return false
        }
        active.set(true)
        worker =
            Thread(
                    {
                        val chunk = ShortArray(1024)
                        try {
                            while (active.get()) {
                                val read = record.read(chunk, 0, chunk.size)
                                if (read > 0) {
                                    var energy = 0.0
                                    for (i in 0 until read) {
                                        val s = chunk[i].toDouble() / 32_768.0
                                        energy += s * s
                                    }
                                    val rms = sqrt(energy / read.toDouble())
                                    liveRms = (rms * 5.2).toFloat().coerceIn(0f, 1f)
                                    synchronized(lock) {
                                        val copy = minOf(read, buffer.size - count)
                                        if (copy > 0) {
                                            System.arraycopy(chunk, 0, buffer, count, copy)
                                            count += copy
                                        }
                                        if (count >= buffer.size) active.set(false)
                                    }
                                }
                            }
                        } finally {
                            liveRms = 0f
                            runCatching { record.stop() }
                            runCatching { record.release() }
                            chunk.fill(0)
                        }
                    },
                    "vipi-prosody-ram-mic",
                )
                .apply { start() }
        return true
    }

    fun stopAndConsumeNormalized(): DoubleArray {
        active.set(false)
        liveRms = 0f
        worker?.join(600)
        worker = null
        return synchronized(lock) {
            val out = DoubleArray(count) { i -> buffer[i].toDouble() / 32_768.0 }
            buffer.fill(0)
            count = 0
            out
        }
    }

    fun stopAndDiscard() {
        active.set(false)
        liveRms = 0f
        worker?.join(600)
        worker = null
        synchronized(lock) {
            buffer.fill(0)
            count = 0
        }
    }
}

/** Decodes an audio [ParcelFileDescriptor] strictly in RAM to mono `16 kHz` normalized PCM. */
internal object ProsodyReferenceAudioDecoder {
    fun decodePfdToNormalized16k(
        pfd: ParcelFileDescriptor,
        maxSeconds: Double = 12.0,
    ): DoubleArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(pfd.fileDescriptor)
            val audioTrack = findFirstAudioTrack(extractor) ?: return DoubleArray(0)
            extractor.selectTrack(audioTrack.first)
            val format = audioTrack.second
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return DoubleArray(0)
            val sampleRate =
                if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else 16_000
            val channels =
                if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                } else 1
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val maxRawFrames = (maxSeconds * sampleRate).toInt().coerceAtLeast(16_000)
            val monoRaw = drainDecodedMono(extractor, codec, channels, maxRawFrames)
            return resampleNormalized16k(monoRaw, sampleRate)
        } catch (error: Exception) {
            Log.d("ProsodyMirror", "Reference audio decode failed: ${error.message}")
            return DoubleArray(0)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun findFirstAudioTrack(extractor: MediaExtractor): Pair<Int, MediaFormat>? {
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) return i to fmt
        }
        return null
    }

    private fun drainDecodedMono(
        extractor: MediaExtractor,
        codec: MediaCodec,
        channels: Int,
        maxRawFrames: Int,
    ): List<Short> {
        val monoRaw = ArrayList<Short>(minOf(maxRawFrames, 192_000))
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        while (!outputDone && monoRaw.size < maxRawFrames) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)!!
                    val sampleSize = extractor.readSampleData(inBuf, 0)
                    if (sampleSize < 0) {
                        codec.queueInputBuffer(
                            inIdx,
                            0,
                            0,
                            0L,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                        )
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val outIdx = codec.dequeueOutputBuffer(info, 10_000)
            if (outIdx >= 0) {
                val outBuf = codec.getOutputBuffer(outIdx)
                if (outBuf != null && info.size > 0) {
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    val shorts = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val total = shorts.remaining()
                    var i = 0
                    while (i + channels <= total && monoRaw.size < maxRawFrames) {
                        var sum = 0
                        for (c in 0 until channels) sum += shorts.get(i + c).toInt()
                        monoRaw += (sum / channels).toShort()
                        i += channels
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
            }
        }
        return monoRaw
    }

    private fun resampleNormalized16k(src: List<Short>, sampleRate: Int): DoubleArray {
        if (src.isEmpty()) return DoubleArray(0)
        if (sampleRate == 16_000) return DoubleArray(src.size) { src[it].toDouble() / 32_768.0 }
        val ratio = sampleRate.toDouble() / 16_000.0
        val outLen = (src.size / ratio).toInt().coerceAtLeast(1)
        return DoubleArray(outLen) { idx ->
            val pos = idx * ratio
            val lo = floor(pos).toInt().coerceIn(0, src.size - 1)
            val hi = (lo + 1).coerceAtMost(src.size - 1)
            val frac = pos - lo
            (src[lo] * (1.0 - frac) + src[hi] * frac) / 32_768.0
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProsodyMirrorPracticeSheet(
    phraseText: String,
    openReferenceAudio: suspend () -> ParcelFileDescriptor?,
    onPracticed: (String) -> Unit,
    onDismiss: () -> Unit,
    targetLanguage: String = "",
    initialCoachFeedback: PronunciationV3Core.CoachFeedback? = null,
    initialLearnerProsody: ProsodyMirrorCore.PitchPhonationSummary? = null,
    handleBack: Boolean = true,
) {
    BackHandler(enabled = handleBack, onBack = onDismiss)
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val palette = vipiPalette()
    val isDark = palette.canvas.luminance() < 0.5f
    co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect(isDarkHeader = isDark)
    val motionEnabled = rememberVipiMotionEnabled()
    var passIndex by remember { mutableIntStateOf(0) }
    val listenRate =
        when (passIndex % 3) {
            0 -> 1.00f
            1 -> 0.78f
            else -> 0.88f
        }
    var referenceAnalysis by remember {
        mutableStateOf<ProsodyMirrorCore.PitchPhonationSummary?>(null)
    }
    var referenceClipEmbed by remember { mutableStateOf<List<DoubleArray>>(emptyList()) }
    var hasReferenceAudio by remember { mutableStateOf(false) }
    var comparison by remember { mutableStateOf<ProsodyComparisonResult?>(null) }
    var coachFeedback by remember(initialCoachFeedback) { mutableStateOf(initialCoachFeedback) }
    var notice by remember { mutableStateOf<String?>(null) }
    val audio =
        rememberMirrorHalfDuplexAudio(
            view = view,
            scope = scope,
            openReferenceAudio = openReferenceAudio,
            listenRate = listenRate,
            onPassComplete = { passIndex = (passIndex + 1) % 3 },
        )
    val previewRms = ViewportVoiceMirrorController.uiTestDeepDiveRecordingRms
    val visuallyRecording = audio.isRecording || previewRms != null
    val effectiveRms = previewRms ?: audio.micLevel

    val micDeniedMsg = stringResource(R.string.prosody_mirror_mic_denied)
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                notice = micDeniedMsg
            } else {
                notice = null
                audio.startMic()
            }
        }

    LaunchedEffect(phraseText) {
        val loaded = loadReferenceProsodyAndEmbed(context, openReferenceAudio)
        referenceAnalysis = loaded.first
        referenceClipEmbed = loaded.second
        hasReferenceAudio = loaded.first != null
    }

    val activeLearner = comparison?.learner ?: initialLearnerProsody
    val refCurve = referenceAnalysis?.let(ProsodyComparisonResult::normalizedCurve).orEmpty()
    val userCurve = activeLearner?.let(ProsodyComparisonResult::normalizedCurve).orEmpty()
    val hasCreak =
        activeLearner?.hasGlottalCreak == true ||
            referenceAnalysis?.hasGlottalCreak == true ||
            coachFeedback?.tipKind == PronunciationV3Core.ArticulatoryTipKind.GLOTTAL_CREAK_ADD ||
            coachFeedback?.tipKind == PronunciationV3Core.ArticulatoryTipKind.GLOTTAL_CREAK_SOFTEN
    val diverged =
        comparison?.let { it.pitchMatch < 0.62 }
            ?: (coachFeedback?.tone == PronunciationV3Core.CoachTone.POLISH_ONE)
    val atmosphereTint =
        when {
            visuallyRecording -> palette.action
            diverged -> MIRROR_AMBER
            coachFeedback?.tone == PronunciationV3Core.CoachTone.CLEAR -> MIRROR_SAGE
            else -> palette.action
        }
    val playNativeModel: () -> Unit = { audio.playReference() }

    // Full-bleed living Guava & Ink background canvas (no drawer, no scrim, no handle, no box).
    // Non-semantic pointerInput absorbs background touches without trapping TalkBack traversal.
    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(palette.canvas)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                }
                .testTag("prosody-mirror-sheet")
    ) {
        LivingMirrorBackgroundWash(
            accent = palette.action,
            blush = palette.outgoing,
            toneTint = atmosphereTint,
            isDark = isDark,
            isRecording = visuallyRecording,
            motionEnabled = motionEnabled,
        )
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SoundMirrorStageHeader(onDismiss = onDismiss)
            Spacer(Modifier.weight(0.55f))
            EditorialPhraseHero(
                phraseText = phraseText,
                feedback = coachFeedback,
                isDark = isDark,
                motionEnabled = motionEnabled,
                onTapHear = if (hasReferenceAudio) playNativeModel else null,
            )
            Spacer(Modifier.height(30.dp))
            CalligraphicContourRibbon(
                referenceCurve = refCurve,
                learnerCurve = userCurve,
                hasGlottalCreak = hasCreak,
                learnerColor = if (diverged) MIRROR_AMBER else palette.action,
                referenceColor = palette.secondary,
                motionEnabled = motionEnabled,
                playheadActiveDurationMs = audio.activePlaybackDurationMs,
                playheadToken = audio.activePlaybackToken,
                onTapListen = if (hasReferenceAudio) playNativeModel else null,
            )
            Spacer(Modifier.height(26.dp))
            SoundMirrorWhisperLine(
                notice = notice,
                feedback = coachFeedback,
                isDark = isDark,
                motionEnabled = motionEnabled,
            )
            Spacer(Modifier.weight(1.0f))
            FullWidthWaveformSpeakZone(
                isRecording = visuallyRecording,
                liveRms = effectiveRms,
                isDark = isDark,
                motionEnabled = motionEnabled,
                onToggleRecord = {
                    if (audio.isRecording) {
                        audio.beginFinalizeMic()
                        scope.launch {
                            val outcome =
                                finalizeMirrorTake(
                                    context = context,
                                    mic = audio.mic,
                                    phraseText = phraseText,
                                    targetLanguage = targetLanguage,
                                    referenceAnalysis = referenceAnalysis,
                                    referenceClipEmbed = referenceClipEmbed,
                                )
                            if (outcome != null) {
                                comparison = outcome.comparison
                                coachFeedback = outcome.feedback
                                passIndex = (passIndex + 1) % 3
                                onPracticed(phraseText)
                            }
                        }
                    } else {
                        val granted =
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            notice = null
                            audio.startMic()
                        }
                    }
                },
            )
        }
    }
}

private class MirrorHalfDuplexAudio(
    private val view: android.view.View,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val openReferenceAudio: suspend () -> ParcelFileDescriptor?,
    private val listenRateProvider: () -> Float,
    private val onPassComplete: () -> Unit,
) {
    val mic = RamPcm16MicCapture()
    private val micOwner = Any()
    private val playbackOwner = Any()
    private var micStartJob: kotlinx.coroutines.Job? = null
    private var activePlayer: MediaPlayer? = null

    var isRecording by mutableStateOf(false)
        private set

    var micLevel by mutableFloatStateOf(0f)
        private set

    var activePlaybackDurationMs by mutableStateOf<Long?>(null)
        private set

    var activePlaybackToken by mutableIntStateOf(0)
        private set

    fun attach(): () -> Unit {
        VoicePracticeHalfDuplexGate.registerMicOwner(micOwner) {
            micStartJob?.cancel()
            micStartJob = null
            mic.stopAndDiscard()
            scope.launch { isRecording = false }
        }
        VoicePracticeHalfDuplexGate.registerPlaybackOwner(playbackOwner) {
            scope.launch { stopPlayer() }
        }
        return {
            micStartJob?.cancel()
            micStartJob = null
            VoicePracticeHalfDuplexGate.unregisterMicOwner(micOwner)
            VoicePracticeHalfDuplexGate.unregisterPlaybackOwner(playbackOwner)
            mic.stopAndDiscard()
            stopPlayer()
        }
    }

    fun updateMicLevel(level: Float) {
        micLevel = level
    }

    fun stopPlayer() {
        releasePlayerSafely(activePlayer)
        activePlayer = null
        activePlaybackDurationMs = null
        VoicePracticeHalfDuplexGate.endPlayback(playbackOwner)
    }

    fun startMic() {
        stopPlayer()
        val ticket = VoicePracticeHalfDuplexGate.prepareMicCapture(micOwner)
        micStartJob?.cancel()
        isRecording = true
        micStartJob = scope.launch {
            if (ticket.tailGuardMs > 0L) delay(ticket.tailGuardMs)
            if (!VoicePracticeHalfDuplexGate.isEpochCurrent(ticket.epoch)) {
                isRecording = false
                return@launch
            }
            if (mic.start()) {
                VipiHaptics.voiceRecordStart(view)
            } else {
                VoicePracticeHalfDuplexGate.endMicCapture(micOwner)
                isRecording = false
            }
        }
    }

    fun beginFinalizeMic() {
        micStartJob?.cancel()
        micStartJob = null
        isRecording = false
        VoicePracticeHalfDuplexGate.endMicCapture(micOwner)
    }

    fun playReference() {
        micStartJob?.cancel()
        micStartJob = null
        if (isRecording) {
            mic.stopAndDiscard()
            VoicePracticeHalfDuplexGate.endMicCapture(micOwner)
            isRecording = false
        }
        val playEpoch = VoicePracticeHalfDuplexGate.beginPlayback(playbackOwner)
        scope.launch {
            if (!VoicePracticeHalfDuplexGate.isEpochCurrent(playEpoch)) return@launch
            val nextPlayer =
                playChorusingReference(
                    previous = activePlayer,
                    rate = listenRateProvider(),
                    openReferenceAudio = openReferenceAudio,
                    onStarted = { durationMs ->
                        activePlaybackDurationMs = durationMs
                        activePlaybackToken++
                    },
                    onComplete = { completed ->
                        onPassComplete()
                        releasePlayerSafely(completed)
                        if (activePlayer === completed) {
                            activePlayer = null
                            activePlaybackDurationMs = null
                            VoicePracticeHalfDuplexGate.endPlayback(playbackOwner)
                        }
                    },
                )
            if (!VoicePracticeHalfDuplexGate.isEpochCurrent(playEpoch)) {
                releasePlayerSafely(nextPlayer)
                activePlaybackDurationMs = null
                VoicePracticeHalfDuplexGate.endPlayback(playbackOwner)
            } else {
                activePlayer = nextPlayer
                if (nextPlayer == null) {
                    activePlaybackDurationMs = null
                    VoicePracticeHalfDuplexGate.endPlayback(playbackOwner)
                }
            }
        }
    }
}

@Composable
private fun rememberMirrorHalfDuplexAudio(
    view: android.view.View,
    scope: kotlinx.coroutines.CoroutineScope,
    openReferenceAudio: suspend () -> ParcelFileDescriptor?,
    listenRate: Float,
    onPassComplete: () -> Unit,
): MirrorHalfDuplexAudio {
    val latestRate by androidx.compose.runtime.rememberUpdatedState(listenRate)
    val latestComplete by androidx.compose.runtime.rememberUpdatedState(onPassComplete)
    val audio =
        remember(view, scope, openReferenceAudio) {
            MirrorHalfDuplexAudio(
                view = view,
                scope = scope,
                openReferenceAudio = openReferenceAudio,
                listenRateProvider = { latestRate },
                onPassComplete = { latestComplete() },
            )
        }
    DisposableEffect(audio) {
        val dispose = audio.attach()
        onDispose(dispose)
    }
    LaunchedEffect(audio.isRecording) {
        if (!audio.isRecording) {
            audio.updateMicLevel(0f)
            return@LaunchedEffect
        }
        while (audio.isRecording) {
            audio.updateMicLevel(audio.mic.liveRms)
            delay(33L)
        }
    }
    return audio
}

private data class MirrorTakeOutcome(
    val comparison: ProsodyComparisonResult,
    val feedback: PronunciationV3Core.CoachFeedback,
    val headDSimilarity: Double?,
)

private suspend fun finalizeMirrorTake(
    context: Context,
    mic: RamPcm16MicCapture,
    phraseText: String,
    targetLanguage: String,
    referenceAnalysis: ProsodyMirrorCore.PitchPhonationSummary?,
    referenceClipEmbed: List<DoubleArray>,
): MirrorTakeOutcome? {
    val pcm = withContext(Dispatchers.IO) { mic.stopAndConsumeNormalized() }
    try {
        if (pcm.size < 1_600) return null
        val learner =
            withContext(Dispatchers.Default) { ProsodyMirrorCore.analyzePitchAndPhonation(pcm) }
        val comp =
            ProsodyComparisonResult.compare(
                reference = referenceAnalysis ?: learner,
                learner = learner,
            )
        val (v3Fb, trajSim) =
            evaluateMirrorV3Take(
                context = context,
                pcmDouble = pcm,
                phrase = phraseText,
                language = targetLanguage,
                refEmbed = referenceClipEmbed,
                pitchMismatch = referenceAnalysis != null && comp.pitchMatch < 0.58,
            )
        val resolved = v3Fb ?: dspFallbackCoachFeedback(phraseText, comp)
        return MirrorTakeOutcome(comp, resolved, trajSim)
    } finally {
        pcm.fill(0.0)
    }
}

@Composable
private fun LivingMirrorBackgroundWash(
    accent: Color,
    blush: Color,
    toneTint: Color,
    isDark: Boolean,
    isRecording: Boolean,
    motionEnabled: Boolean,
) {
    val breath =
        if (motionEnabled) {
            val inf = rememberInfiniteTransition(label = "mirror-canvas-breath")
            val v by
                inf.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec =
                        infiniteRepeatable(
                            tween(if (isRecording) 1100 else 3200, easing = FastOutSlowInEasing),
                            RepeatMode.Reverse,
                        ),
                    label = "canvas-breath",
                )
            v
        } else 0.45f
    val upperAlpha = if (isDark) 0.24f + breath * 0.06f else 0.16f + breath * 0.05f
    val centerAlpha = if (isDark) 0.13f + breath * 0.05f else 0.085f + breath * 0.035f
    val dockAlpha = if (isDark) 0.18f + breath * 0.08f else 0.13f + breath * 0.06f
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(blush.copy(alpha = upperAlpha), Color.Transparent),
                    center = Offset(size.width * 0.84f, size.height * 0.12f),
                    radius = size.width * 0.92f,
                )
        )
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(toneTint.copy(alpha = centerAlpha), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.48f),
                    radius = size.width * (0.85f + breath * 0.10f),
                )
        )
        drawRect(
            brush =
                Brush.radialGradient(
                    colors =
                        listOf(
                            accent.copy(alpha = dockAlpha),
                            blush.copy(alpha = dockAlpha * 0.35f),
                            Color.Transparent,
                        ),
                    center = Offset(size.width * 0.5f, size.height * 0.90f),
                    radius = size.width * (0.78f + breath * 0.08f),
                )
        )
    }
}

private val MIRROR_SAGE = Color(0xFF4D9A6A)
private val MIRROR_AMBER = Color(0xFFE5921A)

private suspend fun loadReferenceProsodyAndEmbed(
    context: Context,
    openReferenceAudio: suspend () -> ParcelFileDescriptor?,
): Pair<ProsodyMirrorCore.PitchPhonationSummary?, List<DoubleArray>> =
    withContext(Dispatchers.IO) {
        try {
            val pfd = openReferenceAudio() ?: return@withContext (null to emptyList())
            val pcm = pfd.use { ProsodyReferenceAudioDecoder.decodePfdToNormalized16k(it) }
            if (pcm.isEmpty()) return@withContext (null to emptyList())
            val prosody = ProsodyMirrorCore.analyzePitchAndPhonation(pcm)
            val floats = FloatArray(pcm.size) { pcm[it].toFloat() }
            val refEmbed =
                try {
                    PronunciationDualHeadOnnx.encodeRaw(context, floats).clipEmbed
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (err: Exception) {
                    Log.d("ProsodyMirror", "Reference Head-D embed skipped: ${err.message}")
                    emptyList()
                }
            floats.fill(0f)
            pcm.fill(0.0)
            prosody to refEmbed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Exception) {
            Log.d("ProsodyMirror", "Optional reference audio unavailable: ${err.message}")
            null to emptyList()
        }
    }

private suspend fun playChorusingReference(
    previous: MediaPlayer?,
    rate: Float,
    openReferenceAudio: suspend () -> ParcelFileDescriptor?,
    onStarted: (Long) -> Unit = {},
    onComplete: (MediaPlayer) -> Unit,
): MediaPlayer? {
    releasePlayerSafely(previous)
    val player =
        withContext(Dispatchers.IO) {
            try {
                val pfd = openReferenceAudio() ?: return@withContext null
                pfd.use { descriptor ->
                    MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        setDataSource(descriptor.fileDescriptor)
                        prepare()
                        playbackParams = PlaybackParams().setSpeed(rate)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                Log.d("ProsodyMirror", "Reference playback unavailable: ${err.message}")
                null
            }
        } ?: return null
    val scaledMs = (player.duration.coerceAtLeast(350) / rate.coerceAtLeast(0.5f)).toLong()
    player.setOnCompletionListener { onComplete(it) }
    player.start()
    onStarted(scaledMs)
    return player
}

private suspend fun evaluateMirrorV3Take(
    context: Context,
    pcmDouble: DoubleArray,
    phrase: String,
    language: String,
    refEmbed: List<DoubleArray>,
    pitchMismatch: Boolean,
): Pair<PronunciationV3Core.CoachFeedback?, Double?> {
    val pcmFloat = FloatArray(pcmDouble.size) { pcmDouble[it].toFloat() }
    return try {
        val raw = PronunciationDualHeadOnnx.encodeRaw(context, pcmFloat)
        val spans = ViewportSpeechMatcherCore.tokenizeWithIpa(phrase, language)
        val groups = ArrayList<IntArray>()
        val flags = ArrayList<Boolean>()
        val p2w = ArrayList<Int>()
        val expIpa = ArrayList<String>()
        spans.forEachIndexed { wIdx, sp ->
            var first = true
            for (tok in sp.ipaTokens) {
                val id = raw.tokenToId[tok] ?: continue
                groups.add(intArrayOf(id))
                flags.add(first)
                p2w.add(wIdx)
                expIpa.add(tok)
                first = false
            }
        }
        val batch =
            PronunciationV3Core.buildHeadCFeatures(
                logProbs = raw.logProbs.toTypedArray(),
                prosody = raw.rawProsody.toTypedArray(),
                clipEmbed = raw.clipEmbed.toTypedArray(),
                xRms = raw.xRms,
                targetGroups = groups,
                wordInitialFlags = flags.toBooleanArray(),
            )
        val hc = PronunciationHeadCOnnx.score(context, batch)
        val heard = batch.phones.map { raw.tokens.getOrElse(it.heardTokenId) { "" } }
        val meanVoiced =
            if (raw.prosodyFrames.isEmpty()) 0.0
            else raw.prosodyFrames.sumOf { it.voicedProb } / raw.prosodyFrames.size.toDouble()
        val peakCreak = raw.prosodyFrames.maxOfOrNull { it.creakyProb } ?: 0.0
        val fb =
            PronunciationV3Core.composeFeedback(
                words = spans.map { it.surface },
                phoneToWordIndex = p2w.toIntArray(),
                expectedIpaByPhone = expIpa,
                heardIpaByPhone = heard,
                headCScores = hc,
                rawGops = DoubleArray(batch.phones.size) { batch.phones[it].rawGopPeakLp },
                meanVoicedProb = meanVoiced,
                learnerPeakCreakProb = peakCreak,
                pitchContourMismatch = pitchMismatch,
            )
        val trajSim =
            if (refEmbed.isNotEmpty() && raw.clipEmbed.isNotEmpty()) {
                PronunciationV3Core.compareTrajectoryEmbeddings(
                        raw.clipEmbed.toTypedArray(),
                        refEmbed.toTypedArray(),
                    )
                    .similarity
            } else null
        fb to trajSim
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (err: Exception) {
        Log.d("ProsodyMirror", "Falling back to DSP mirror feedback: ${err.message}")
        null to null
    } finally {
        pcmFloat.fill(0f)
    }
}

private fun dspFallbackCoachFeedback(
    phrase: String,
    comparison: ProsodyComparisonResult,
): PronunciationV3Core.CoachFeedback {
    val words = phrase.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val clear = comparison.pitchMatch >= 0.62
    return PronunciationV3Core.CoachFeedback(
        tone =
            if (clear) PronunciationV3Core.CoachTone.CLEAR
            else PronunciationV3Core.CoachTone.POLISH_ONE,
        tipKind =
            if (clear) PronunciationV3Core.ArticulatoryTipKind.NATURAL_RHYTHM
            else PronunciationV3Core.ArticulatoryTipKind.TONE_CONTOUR,
        focusWordIndex = if (clear) null else 0,
        focusWordText = if (clear) null else words.firstOrNull(),
        expectedIpa = null,
        heardIpa = null,
        wordStatuses =
            words.mapIndexed { idx, w ->
                PronunciationV3Core.WordFeedback(
                    idx,
                    w,
                    if (clear || idx != 0) PronunciationV3Core.WordVisualStatus.CLEAR
                    else PronunciationV3Core.WordVisualStatus.POLISH,
                )
            },
    )
}

@Composable
private fun SoundMirrorStageHeader(onDismiss: () -> Unit) {
    val palette = vipiPalette()
    // Standard Vipi top navigation bar height & leading corner alignment matching chat back button.
    Box(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 4.dp)) {
        Box(
            modifier =
                Modifier.align(Alignment.CenterStart)
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .testTag("prosody-mirror-close"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = stringResource(R.string.grammar_close),
                tint = palette.ink.copy(alpha = 0.78f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorialPhraseHero(
    phraseText: String,
    feedback: PronunciationV3Core.CoachFeedback?,
    isDark: Boolean,
    motionEnabled: Boolean,
    onTapHear: (() -> Unit)? = null,
) {
    val palette = vipiPalette()
    val hearLabel = stringResource(R.string.prosody_mirror_listen_only)
    val tapModifier =
        if (onTapHear != null) {
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = hearLabel,
                onClick = onTapHear,
            )
        } else {
            Modifier
        }
    val statuses = feedback?.wordStatuses.orEmpty()
    if (statuses.isNotEmpty()) {
        FlowRow(
            modifier =
                Modifier.fillMaxWidth()
                    .then(tapModifier)
                    .padding(horizontal = 28.dp)
                    .testTag("prosody-mirror-phrase-hero"),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            statuses.forEachIndexed { idx, word ->
                val st = word.status
                val isPolish = st == PronunciationV3Core.WordVisualStatus.POLISH
                val isClear = st == PronunciationV3Core.WordVisualStatus.CLEAR
                val kind =
                    when {
                        isPolish -> HighlighterKind.POLISH
                        isClear -> HighlighterKind.CLEAR
                        else -> null
                    }
                val inkColor =
                    if (isPolish) {
                        if (isDark) HandmadeHighlighterColors.PolishInkDark
                        else HandmadeHighlighterColors.PolishInkLight
                    } else palette.ink
                val seed = remember(word.text, idx) { highlighterSeed(word.text, idx) }
                val wordReveal =
                    remember(feedback, idx) { Animatable(if (motionEnabled) 0f else 1f) }
                LaunchedEffect(feedback, idx, motionEnabled) {
                    if (!motionEnabled || kind == null) {
                        wordReveal.snapTo(1f)
                    } else {
                        wordReveal.snapTo(0f)
                        delay(idx * 35L)
                        wordReveal.animateTo(
                            targetValue = 1f,
                            animationSpec =
                                tween(durationMillis = 280, easing = FastOutSlowInEasing),
                        )
                    }
                }
                Text(
                    text = word.text,
                    color = inkColor,
                    fontFamily = FontFamily.Serif,
                    fontSize = 34.sp,
                    lineHeight = 46.sp,
                    fontWeight = if (isPolish) FontWeight.Bold else FontWeight.Medium,
                    modifier =
                        Modifier.drawBehind {
                                if (kind != null) {
                                    drawHandmadeHighlighterStroke(
                                        rect =
                                            Rect(
                                                0f,
                                                3.dp.toPx(),
                                                size.width,
                                                size.height - 2.dp.toPx(),
                                            ),
                                        seed = seed,
                                        kind = kind,
                                        isDark = isDark,
                                        emphasis = if (isPolish) 1.08f else 0.96f,
                                        revealProgress = wordReveal.value,
                                    )
                                }
                            }
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
    } else {
        Text(
            text = phraseText,
            color = palette.ink,
            fontFamily = FontFamily.Serif,
            fontSize = 34.sp,
            lineHeight = 46.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier =
                Modifier.fillMaxWidth()
                    .then(tapModifier)
                    .padding(horizontal = 28.dp)
                    .testTag("prosody-mirror-phrase-hero"),
        )
    }
}

@Composable
private fun CalligraphicContourRibbon(
    referenceCurve: List<Double>,
    learnerCurve: List<Double>,
    hasGlottalCreak: Boolean,
    learnerColor: Color,
    referenceColor: Color,
    motionEnabled: Boolean,
    playheadActiveDurationMs: Long?,
    playheadToken: Int,
    onTapListen: (() -> Unit)?,
) {
    val palette = vipiPalette()
    val listenLabel = stringResource(R.string.prosody_mirror_listen_only)
    val listenClickModifier =
        if (onTapListen != null) {
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = listenLabel,
                onClick = onTapListen,
            )
        } else {
            Modifier
        }
    val learnerDrawProgress = remember(learnerCurve) { Animatable(if (motionEnabled) 0f else 1f) }
    LaunchedEffect(learnerCurve, motionEnabled) {
        if (learnerCurve.size < 2 || !motionEnabled) {
            learnerDrawProgress.snapTo(1f)
        } else {
            learnerDrawProgress.snapTo(0f)
            learnerDrawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            )
        }
    }
    val playheadProgress = remember { Animatable(0f) }
    LaunchedEffect(playheadActiveDurationMs, playheadToken, motionEnabled) {
        val dur = playheadActiveDurationMs
        if (dur == null || !motionEnabled || referenceCurve.size < 2) {
            playheadProgress.snapTo(0f)
        } else {
            playheadProgress.snapTo(0f)
            playheadProgress.animateTo(
                targetValue = 1f,
                animationSpec =
                    tween(durationMillis = dur.toInt().coerceAtLeast(300), easing = LinearEasing),
            )
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier =
                Modifier.fillMaxWidth()
                    .then(listenClickModifier)
                    .padding(horizontal = 12.dp)
                    .height(176.dp)
                    .testTag("prosody-mirror-canvas")
        ) {
            drawStaffLines(referenceColor.copy(alpha = 0.14f))
            if (referenceCurve.size >= 2) {
                drawNativeWash(referenceCurve, referenceColor)
            }
            if (learnerCurve.size >= 2) {
                val p = learnerDrawProgress.value.coerceIn(0f, 1f)
                if (p < 0.999f) {
                    clipRect(right = size.width * p) {
                        drawLearnerBrushCurve(learnerCurve, learnerColor)
                    }
                } else {
                    drawLearnerBrushCurve(learnerCurve, learnerColor)
                }
            }
            if (referenceCurve.size >= 2) {
                drawNativeDashedGuide(
                    curve = referenceCurve,
                    color = referenceColor,
                    canvasBackground = palette.canvas,
                    hasLearnerOverlay = learnerCurve.size >= 2,
                )
            }
            if (learnerCurve.size >= 2 && hasGlottalCreak && learnerDrawProgress.value >= 0.65f) {
                drawGlottalRipple(learnerCurve, referenceCurve)
            }
            if (playheadActiveDurationMs != null && referenceCurve.size >= 2) {
                drawNativePlayheadDot(
                    curve = referenceCurve,
                    progress = playheadProgress.value.coerceIn(0f, 1f),
                    color = palette.action,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (referenceCurve.size >= 2) {
                RibbonLegendTick(
                    color = referenceColor.copy(alpha = 0.70f),
                    label = stringResource(R.string.prosody_mirror_legend_native),
                    dashed = true,
                )
            }
            if (learnerCurve.size >= 2) {
                RibbonLegendTick(
                    color = learnerColor,
                    label = stringResource(R.string.prosody_mirror_legend_you),
                )
            }
        }
    }
}

@Composable
private fun RibbonLegendTick(color: Color, label: String, dashed: Boolean = false) {
    val palette = vipiPalette()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (dashed) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(Modifier.width(5.dp).height(2.5.dp).clip(CircleShape).background(color))
                Box(Modifier.width(5.dp).height(2.5.dp).clip(CircleShape).background(color))
            }
        } else {
            Box(Modifier.width(12.dp).height(2.5.dp).clip(CircleShape).background(color))
        }
        Text(text = label, color = palette.secondary, fontSize = 11.sp)
    }
}

private fun DrawScope.drawStaffLines(color: Color) {
    val insetY = 18.dp.toPx()
    val drawH = max(1f, size.height - insetY * 2f)
    for (frac in floatArrayOf(0.2f, 0.5f, 0.8f)) {
        val y = insetY + drawH * frac
        drawLine(color, Offset(18.dp.toPx(), y), Offset(size.width - 18.dp.toPx(), y), 1.5f)
    }
}

private fun DrawScope.mapCurvePoints(curve: List<Double>): List<Offset> {
    val padX = 20.dp.toPx()
    val insetY = 18.dp.toPx()
    val spanW = max(1f, size.width - padX * 2f)
    val drawH = max(1f, size.height - insetY * 2f)
    val denom = max(1, curve.size - 1).toFloat()
    return curve.mapIndexed { idx, value ->
        val x = padX + (idx.toFloat() / denom) * spanW
        val y = insetY + drawH * (1f - value.toFloat().coerceIn(0f, 1f))
        Offset(x, y)
    }
}

private fun buildSmoothPath(pts: List<Offset>): Path {
    val path = Path()
    if (pts.isEmpty()) return path
    path.moveTo(pts[0].x, pts[0].y)
    if (pts.size == 2) {
        path.lineTo(pts[1].x, pts[1].y)
        return path
    }
    for (i in 1 until pts.size) {
        val prev = pts[i - 1]
        val curr = pts[i]
        path.quadraticTo(prev.x, prev.y, (prev.x + curr.x) * 0.5f, (prev.y + curr.y) * 0.5f)
    }
    path.lineTo(pts.last().x, pts.last().y)
    return path
}

private fun DrawScope.drawNativeWash(curve: List<Double>, color: Color) {
    val pts = mapCurvePoints(curve)
    val strokePath = buildSmoothPath(pts)
    val wash =
        Path().apply {
            addPath(strokePath)
            lineTo(pts.last().x, size.height - 6f)
            lineTo(pts.first().x, size.height - 6f)
            close()
        }
    drawPath(
        path = wash,
        brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.16f), Color.Transparent)),
    )
}

private fun DrawScope.drawNativeDashedGuide(
    curve: List<Double>,
    color: Color,
    canvasBackground: Color,
    hasLearnerOverlay: Boolean,
) {
    val strokePath = buildSmoothPath(mapCurvePoints(curve))
    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
    // Keep the native dashed target subtly visible even on exact overlap with learner curve.
    if (hasLearnerOverlay) {
        drawPath(
            path = strokePath,
            color = canvasBackground.copy(alpha = 0.50f),
            style =
                Stroke(
                    width = 8.5f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = dash,
                ),
        )
    }
    drawPath(
        path = strokePath,
        color = color.copy(alpha = 0.70f),
        style =
            Stroke(
                width = 5f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = dash,
            ),
    )
}

private fun DrawScope.drawLearnerBrushCurve(curve: List<Double>, color: Color) {
    val strokePath = buildSmoothPath(mapCurvePoints(curve))
    drawPath(
        path = strokePath,
        color = color.copy(alpha = 0.16f),
        style = Stroke(width = 22f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    drawPath(
        path = strokePath,
        color = color.copy(alpha = 0.90f),
        style = Stroke(width = 8.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawNativePlayheadDot(curve: List<Double>, progress: Float, color: Color) {
    val pts = mapCurvePoints(curve)
    if (pts.size < 2) return
    val pos = progress.coerceIn(0f, 1f) * (pts.size - 1).toFloat()
    val lo = floor(pos).toInt().coerceIn(0, pts.lastIndex)
    val hi = (lo + 1).coerceAtMost(pts.lastIndex)
    val frac = pos - lo.toFloat()
    val dot =
        Offset(
            x = pts[lo].x + (pts[hi].x - pts[lo].x) * frac,
            y = pts[lo].y + (pts[hi].y - pts[lo].y) * frac,
        )
    drawCircle(color = color.copy(alpha = 0.28f), radius = 14.dp.toPx(), center = dot)
    drawCircle(color = color, radius = 5.5.dp.toPx(), center = dot)
}

private fun DrawScope.drawGlottalRipple(curve: List<Double>, referenceCurve: List<Double>) {
    val pts = mapCurvePoints(curve)
    val refPts = if (referenceCurve.size >= 5) mapCurvePoints(referenceCurve) else pts
    val anchor = glottalBezierApexAnchor(refPts, pts)
    drawCircle(
        MIRROR_AMBER.copy(alpha = 0.78f),
        radius = 15f,
        center = anchor,
        style = Stroke(3.5f),
    )
    drawCircle(
        MIRROR_AMBER.copy(alpha = 0.45f),
        radius = 30f,
        center = anchor,
        style = Stroke(3f),
    )
}

private fun glottalBezierApexAnchor(refPts: List<Offset>, fallbackPts: List<Offset>): Offset {
    if (refPts.size < 5) return fallbackPts[fallbackPts.size / 2]
    val lo = refPts.size / 5
    val hi = (refPts.size - lo).coerceAtLeast(lo + 1)
    var bestIdx = lo
    for (i in (lo + 1) until hi) {
        if (refPts[i].y > refPts[bestIdx].y) bestIdx = i
    }
    if (bestIdx <= 0 || bestIdx >= refPts.lastIndex) return refPts[bestIdx]
    val prev = refPts[bestIdx - 1]
    val dip = refPts[bestIdx]
    val next = refPts[bestIdx + 1]
    // Exact quadratic Bezier apex B(0.5) on smoothPath's midpoint-to-midpoint segment controlled by
    // dip.
    return Offset(
        x = 0.125f * prev.x + 0.75f * dip.x + 0.125f * next.x,
        y = 0.125f * prev.y + 0.75f * dip.y + 0.125f * next.y,
    )
}

@Composable
private fun SoundMirrorWhisperLine(
    notice: String?,
    feedback: PronunciationV3Core.CoachFeedback?,
    isDark: Boolean,
    motionEnabled: Boolean,
) {
    val palette = vipiPalette()
    val reveal = remember(feedback) { Animatable(if (motionEnabled) 0f else 1f) }
    LaunchedEffect(feedback, motionEnabled) {
        if (feedback == null || !motionEnabled) {
            reveal.snapTo(1f)
        } else {
            reveal.snapTo(0f)
            delay(220L)
            reveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            )
        }
    }
    when {
        notice != null ->
            Text(
                text = notice,
                color = palette.secondary,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        feedback != null -> {
            val isPolish = feedback.tone == PronunciationV3Core.CoachTone.POLISH_ONE
            val dotColor = if (isPolish) MIRROR_AMBER else MIRROR_SAGE
            val verdictColor =
                if (isPolish) {
                    if (isDark) HandmadeHighlighterColors.PolishInkDark
                    else HandmadeHighlighterColors.PolishInkLight
                } else {
                    palette.ink
                }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier =
                    Modifier.padding(horizontal = 24.dp, vertical = 4.dp).graphicsLayer {
                        val p = reveal.value
                        alpha = p
                        translationY = (1f - p) * 10.dp.toPx()
                    },
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(dotColor))
                Text(
                    text = coachTipLine(feedback),
                    color = verdictColor,
                    fontSize = 25.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
        }
        else ->
            Text(
                text = stringResource(R.string.prosody_mirror_tap_orb_hint),
                color = palette.secondary,
                fontSize = 16.sp,
            )
    }
}

@Composable
private fun FullWidthWaveformSpeakZone(
    isRecording: Boolean,
    liveRms: Float,
    isDark: Boolean,
    motionEnabled: Boolean,
    onToggleRecord: () -> Unit,
) {
    val palette = vipiPalette()
    val a11yLabel =
        stringResource(
            if (isRecording) R.string.prosody_mirror_stop else R.string.prosody_mirror_record
        )
    val bandLabel =
        stringResource(
            if (isRecording) R.string.viewport_mirror_listening_short
            else R.string.prosody_mirror_tap_orb_hint
        )
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(190.dp)
                .semantics { contentDescription = a11yLabel }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onToggleRecord,
                )
                .testTag("prosody-mirror-record")
    ) {
        HorizontalDivider(
            color =
                if (isRecording) palette.action.copy(alpha = 0.24f)
                else palette.separator.copy(alpha = 0.55f),
            thickness = 0.75.dp,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        LivingAcousticWaveform(
            liveRms = if (isRecording) liveRms else 0.08f,
            isDark = isDark,
            motionEnabled = motionEnabled,
            settled = false,
            centerYFraction = if (isRecording) 0.58f else 0.62f,
            restingAmplitudeFraction = if (isRecording) 0.20f else 0.14f,
            surgeBoost = 1.15f,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Text(
                text = bandLabel,
                color = if (isRecording) palette.action else palette.ink,
                fontSize = 14.sp,
                fontWeight = if (isRecording) FontWeight.SemiBold else FontWeight.Medium,
                modifier = Modifier.padding(top = 14.dp).testTag("prosody-mirror-speak-label"),
            )
        }
    }
}

private fun releasePlayerSafely(player: MediaPlayer?) {
    if (player == null) return
    try {
        if (player.isPlaying) player.stop()
    } catch (error: IllegalStateException) {
        Log.d("ProsodyMirror", "MediaPlayer stop ignored: ${error.message}")
    } finally {
        try {
            player.release()
        } catch (error: IllegalStateException) {
            Log.d("ProsodyMirror", "MediaPlayer release ignored: ${error.message}")
        }
    }
}
