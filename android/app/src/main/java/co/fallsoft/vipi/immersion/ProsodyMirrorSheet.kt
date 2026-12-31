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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ProsodyMirrorPracticeSheet(
    phraseText: String,
    openReferenceAudio: suspend () -> ParcelFileDescriptor?,
    onPracticed: (String) -> Unit,
    onDismiss: () -> Unit,
    targetLanguage: String = "",
    initialCoachFeedback: PronunciationV3Core.CoachFeedback? = null,
    initialLearnerProsody: ProsodyMirrorCore.PitchPhonationSummary? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    var passIndex by remember { mutableIntStateOf(0) }
    val chorusingStep = ProsodyMirrorCore.chorusingStep(passIndex)
    var referenceAnalysis by remember {
        mutableStateOf<ProsodyMirrorCore.PitchPhonationSummary?>(null)
    }
    var referenceClipEmbed by remember { mutableStateOf<List<DoubleArray>>(emptyList()) }
    var hasReferenceAudio by remember { mutableStateOf(false) }
    var comparison by remember { mutableStateOf<ProsodyComparisonResult?>(null) }
    var coachFeedback by remember(initialCoachFeedback) { mutableStateOf(initialCoachFeedback) }
    var headDSimilarity by remember { mutableStateOf<Double?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val mic = remember { RamPcm16MicCapture() }
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val micDeniedMsg = stringResource(R.string.prosody_mirror_mic_denied)
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                notice = micDeniedMsg
            } else if (mic.start()) {
                VipiHaptics.voiceRecordStart(view)
                notice = null
                isRecording = true
            }
        }

    LaunchedEffect(phraseText) {
        val loaded = loadReferenceProsodyAndEmbed(context, openReferenceAudio)
        referenceAnalysis = loaded.first
        referenceClipEmbed = loaded.second
        hasReferenceAudio = loaded.first != null
    }

    DisposableEffect(Unit) {
        onDispose {
            mic.stopAndDiscard()
            releasePlayerSafely(activePlayer)
            activePlayer = null
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.canvas,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("prosody-mirror-sheet"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SoundMirrorStageHeader(onDismiss = onDismiss)
            Spacer(Modifier.height(10.dp))
            EditorialPhraseHero(
                phraseText = phraseText,
                targetLanguage = targetLanguage,
                feedback = coachFeedback,
            )
            Spacer(Modifier.height(22.dp))
            val activeLearner = comparison?.learner ?: initialLearnerProsody
            val refCurve =
                referenceAnalysis?.let(ProsodyComparisonResult::normalizedCurve).orEmpty()
            val userCurve = activeLearner?.let(ProsodyComparisonResult::normalizedCurve).orEmpty()
            val hasCreak =
                activeLearner?.hasGlottalCreak == true ||
                    referenceAnalysis?.hasGlottalCreak == true ||
                    coachFeedback?.tipKind ==
                        PronunciationV3Core.ArticulatoryTipKind.GLOTTAL_CREAK_ADD ||
                    coachFeedback?.tipKind ==
                        PronunciationV3Core.ArticulatoryTipKind.GLOTTAL_CREAK_SOFTEN
            val diverged =
                comparison?.let { it.pitchMatch < 0.62 }
                    ?: (coachFeedback?.tone == PronunciationV3Core.CoachTone.POLISH_ONE)
            CalligraphicContourRibbon(
                referenceCurve = refCurve,
                learnerCurve = userCurve,
                hasGlottalCreak = hasCreak,
                learnerColor = if (diverged) MIRROR_AMBER else palette.action,
                referenceColor = palette.secondary,
            )
            Spacer(Modifier.height(16.dp))
            SoundMirrorWhisperLine(
                notice = notice,
                feedback = coachFeedback,
                headDSimilarity = headDSimilarity,
            )
            Spacer(Modifier.height(16.dp))
            SoundMirrorThumbDock(
                canListen = hasReferenceAudio,
                passIndex = passIndex,
                isRecording = isRecording,
                motionEnabled = motionEnabled,
                onListen = {
                    scope.launch {
                        activePlayer =
                            playChorusingReference(
                                previous = activePlayer,
                                rate = chorusingStep.playbackRate.toFloat().coerceIn(0.5f, 2.0f),
                                openReferenceAudio = openReferenceAudio,
                                onComplete = { completed ->
                                    passIndex = (passIndex + 1) % 3
                                    releasePlayerSafely(completed)
                                    if (activePlayer === completed) activePlayer = null
                                },
                            )
                    }
                },
                onToggleRecord = {
                    if (isRecording) {
                        isRecording = false
                        scope.launch {
                            val pcm = withContext(Dispatchers.IO) { mic.stopAndConsumeNormalized() }
                            try {
                                if (pcm.size >= 1_600) {
                                    val learner =
                                        withContext(Dispatchers.Default) {
                                            ProsodyMirrorCore.analyzePitchAndPhonation(pcm)
                                        }
                                    val comp =
                                        ProsodyComparisonResult.compare(
                                            reference = referenceAnalysis ?: learner,
                                            learner = learner,
                                        )
                                    comparison = comp
                                    val (v3Fb, trajSim) =
                                        evaluateMirrorV3Take(
                                            context = context,
                                            pcmDouble = pcm,
                                            phrase = phraseText,
                                            language = targetLanguage,
                                            refEmbed = referenceClipEmbed,
                                            pitchMismatch =
                                                referenceAnalysis != null && comp.pitchMatch < 0.58,
                                        )
                                    coachFeedback =
                                        v3Fb ?: dspFallbackCoachFeedback(phraseText, comp)
                                    headDSimilarity = trajSim
                                    passIndex = (passIndex + 1) % 3
                                    onPracticed(phraseText)
                                }
                            } finally {
                                pcm.fill(0.0)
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
                        } else if (mic.start()) {
                            VipiHaptics.voiceRecordStart(view)
                            notice = null
                            isRecording = true
                        }
                    }
                },
            )
            Text(
                text = stringResource(R.string.prosody_mirror_ram_privacy),
                color = palette.secondary.copy(alpha = 0.78f),
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
            )
        }
    }
}

private val MIRROR_SAGE = Color(0xFF4D9A6A)
private val MIRROR_AMBER = Color(0xFFD98A2B)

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
    player.setOnCompletionListener { onComplete(it) }
    player.start()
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
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Box(
            modifier =
                Modifier.align(Alignment.Center)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.separator)
        )
        Box(
            modifier =
                Modifier.align(Alignment.CenterEnd)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(palette.surface)
                    .border(BorderStroke(0.6.dp, palette.separator), CircleShape)
                    .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = stringResource(R.string.grammar_close),
                tint = palette.secondary,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorialPhraseHero(
    phraseText: String,
    targetLanguage: String,
    feedback: PronunciationV3Core.CoachFeedback?,
) {
    val palette = vipiPalette()
    val statuses = feedback?.wordStatuses.orEmpty()
    if (statuses.isNotEmpty()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            statuses.forEach { word ->
                val st = word.status
                val isPolish = st == PronunciationV3Core.WordVisualStatus.POLISH
                val isClear = st == PronunciationV3Core.WordVisualStatus.CLEAR
                val bg =
                    when {
                        isClear -> MIRROR_SAGE.copy(alpha = 0.11f)
                        isPolish -> MIRROR_AMBER.copy(alpha = 0.12f)
                        else -> Color.Transparent
                    }
                Text(
                    text = word.text,
                    color = palette.ink,
                    fontFamily = FontFamily.Serif,
                    fontSize = 23.sp,
                    fontWeight = if (isPolish) FontWeight.SemiBold else FontWeight.Medium,
                    modifier =
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(bg)
                            .drawBehind {
                                if (isPolish) {
                                    drawLine(
                                        color = MIRROR_AMBER,
                                        start = Offset(6f, size.height - 3f),
                                        end = Offset(size.width - 6f, size.height - 3f),
                                        strokeWidth = 6f,
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    } else {
        Text(
            text = phraseText,
            color = palette.ink,
            fontFamily = FontFamily.Serif,
            fontSize = 23.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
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
) {
    val palette = vipiPalette()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Canvas(modifier = Modifier.fillMaxWidth().height(128.dp).testTag("prosody-mirror-canvas")) {
            drawStaffLines(referenceColor.copy(alpha = 0.14f))
            if (referenceCurve.size >= 2) {
                drawNativeWash(referenceCurve, referenceColor)
            }
            if (learnerCurve.size >= 2) {
                drawLearnerBrushCurve(learnerCurve, learnerColor)
            }
            if (referenceCurve.size >= 2) {
                drawNativeDashedGuide(
                    curve = referenceCurve,
                    color = referenceColor,
                    canvasBackground = palette.canvas,
                    hasLearnerOverlay = learnerCurve.size >= 2,
                )
            }
            if (learnerCurve.size >= 2 && hasGlottalCreak) {
                drawGlottalRipple(learnerCurve, referenceCurve)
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
            if (hasGlottalCreak) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(MIRROR_AMBER))
                    Text(
                        text = stringResource(R.string.prosody_mirror_glottal_short),
                        color = palette.secondary,
                        fontSize = 11.sp,
                    )
                }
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
    headDSimilarity: Double?,
) {
    val palette = vipiPalette()
    when {
        notice != null ->
            Text(
                text = notice,
                color = palette.secondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        feedback != null -> {
            val dotColor =
                if (feedback.tone == PronunciationV3Core.CoachTone.POLISH_ONE) MIRROR_AMBER
                else MIRROR_SAGE
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                    Text(
                        text = coachTipLine(feedback),
                        color = palette.ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (headDSimilarity != null && headDSimilarity >= 0.72) {
                    Text(
                        text = stringResource(R.string.prosody_mirror_voice_flow_match),
                        color = palette.secondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        else ->
            Text(
                text = stringResource(R.string.prosody_mirror_tap_orb_hint),
                color = palette.secondary,
                fontSize = 14.sp,
            )
    }
}

@Composable
private fun SoundMirrorThumbDock(
    canListen: Boolean,
    passIndex: Int,
    isRecording: Boolean,
    motionEnabled: Boolean,
    onListen: () -> Unit,
    onToggleRecord: () -> Unit,
) {
    val palette = vipiPalette()
    val haloScale =
        if (isRecording && motionEnabled) {
            val inf = rememberInfiniteTransition(label = "orb-pulse")
            val v by
                inf.animateFloat(
                    initialValue = 1.08f,
                    targetValue = 1.34f,
                    animationSpec =
                        infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Reverse),
                    label = "orb-halo",
                )
            v
        } else 1f

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        modifier = Modifier.padding(vertical = 8.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(48.dp)
                        .clip(CircleShape)
                        .background(palette.surface)
                        .border(BorderStroke(0.75.dp, palette.separator), CircleShape)
                        .clickable(
                            enabled = canListen && !isRecording,
                            role = Role.Button,
                            onClick = onListen,
                        )
                        .testTag("prosody-mirror-listen"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription = stringResource(R.string.prosody_mirror_listen_only),
                    tint = if (canListen) palette.ink else palette.secondary.copy(alpha = 0.4f),
                    modifier = Modifier.size(21.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(3) { idx ->
                    Box(
                        Modifier.size(5.dp)
                            .clip(CircleShape)
                            .background(if (idx == passIndex) palette.action else palette.separator)
                    )
                }
            }
        }

        Box(modifier = Modifier.size(88.dp), contentAlignment = Alignment.Center) {
            if (isRecording) {
                Box(
                    Modifier.size((64 * haloScale).dp)
                        .border(
                            BorderStroke(2.dp, palette.failed.copy(alpha = 0.36f)),
                            CircleShape,
                        )
                )
            }
            Box(
                modifier =
                    Modifier.size(64.dp)
                        .clip(CircleShape)
                        .background(if (isRecording) palette.failed else palette.action)
                        .clickable(role = Role.Button, onClick = onToggleRecord)
                        .testTag("prosody-mirror-record"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isRecording) Icons.Outlined.Stop else Icons.Outlined.Mic,
                    contentDescription =
                        stringResource(
                            if (isRecording) R.string.prosody_mirror_stop
                            else R.string.prosody_mirror_record
                        ),
                    tint = palette.onAction,
                    modifier = Modifier.size(26.dp),
                )
            }
        }

        Spacer(Modifier.size(48.dp))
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
