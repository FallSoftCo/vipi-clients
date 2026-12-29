package co.fallsoft.vipi.immersion

import android.Manifest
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.ProsodyMirrorCore
import co.fallsoft.vipi.ui.vipiPalette
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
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
        active.set(true)
        record.startRecording()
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
        } catch (_: Exception) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProsodyMirrorPracticeSheet(
    phraseText: String,
    openReferenceAudio: suspend () -> ParcelFileDescriptor,
    onPracticed: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = vipiPalette()
    var passIndex by remember { mutableIntStateOf(0) }
    val chorusingStep = ProsodyMirrorCore.chorusingStep(passIndex)
    var referenceAnalysis by remember {
        mutableStateOf<ProsodyMirrorCore.PitchPhonationSummary?>(null)
    }
    var comparison by remember { mutableStateOf<ProsodyComparisonResult?>(null) }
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
                notice = null
                isRecording = true
            }
        }

    LaunchedEffect(phraseText) {
        referenceAnalysis =
            withContext(Dispatchers.IO) {
                try {
                    openReferenceAudio().use { pfd ->
                        val pcm = ProsodyReferenceAudioDecoder.decodePfdToNormalized16k(pfd)
                        ProsodyMirrorCore.analyzePitchAndPhonation(pcm)
                    }
                } catch (_: Exception) {
                    null
                }
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            mic.stopAndDiscard()
            releasePlayerSafely(activePlayer)
            activePlayer = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("prosody-mirror-sheet"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.prosody_mirror_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = phraseText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            ProsodyMirrorControlsRow(
                chorusingStepLabel =
                    stringResource(
                        R.string.prosody_mirror_listen_step,
                        "${chorusingStep.playbackRate}x",
                    ),
                isRecording = isRecording,
                actionColor = palette.action,
                onListen = {
                    scope.launch {
                        releasePlayerSafely(activePlayer)
                        activePlayer = null
                        val rate = chorusingStep.playbackRate.toFloat().coerceIn(0.5f, 2.0f)
                        val player =
                            withContext(Dispatchers.IO) {
                                openReferenceAudio().use { pfd ->
                                    MediaPlayer().apply {
                                        setAudioAttributes(
                                            AudioAttributes.Builder()
                                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                                .build()
                                        )
                                        setDataSource(pfd.fileDescriptor)
                                        prepare()
                                        playbackParams = PlaybackParams().setSpeed(rate)
                                    }
                                }
                            }
                        activePlayer = player
                        player.setOnCompletionListener { completed ->
                            passIndex = (passIndex + 1) % 3
                            releasePlayerSafely(completed)
                            if (activePlayer === completed) activePlayer = null
                        }
                        player.start()
                    }
                },
                onToggleRecord = {
                    if (isRecording) {
                        isRecording = false
                        scope.launch {
                            val pcm = withContext(Dispatchers.IO) { mic.stopAndConsumeNormalized() }
                            if (pcm.size >= 1_600) {
                                val learner =
                                    withContext(Dispatchers.Default) {
                                        ProsodyMirrorCore.analyzePitchAndPhonation(pcm)
                                    }
                                pcm.fill(0.0)
                                val ref = referenceAnalysis ?: learner
                                comparison = ProsodyComparisonResult.compare(ref, learner)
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
                        } else if (mic.start()) {
                            notice = null
                            isRecording = true
                        }
                    }
                },
            )

            ProsodyContourCanvas(
                referenceContour =
                    referenceAnalysis?.let(ProsodyComparisonResult::normalizedCurve).orEmpty(),
                learnerContour =
                    comparison?.learner?.let(ProsodyComparisonResult::normalizedCurve).orEmpty(),
                hasGlottalCreak =
                    comparison?.learner?.hasGlottalCreak == true ||
                        comparison?.reference?.hasGlottalCreak == true,
                referenceColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                learnerColor = palette.action,
            )

            comparison?.let { result ->
                ProsodyMirrorFeedbackSummary(result = result, practiceInk = palette.practiceInk)
            }

            notice?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = stringResource(R.string.prosody_mirror_ram_privacy),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp),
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

@Composable
private fun ProsodyMirrorControlsRow(
    chorusingStepLabel: String,
    isRecording: Boolean,
    actionColor: Color,
    onListen: () -> Unit,
    onToggleRecord: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
            onClick = onListen,
            enabled = !isRecording,
            shape = CircleShape,
            modifier = Modifier.testTag("prosody-mirror-listen"),
        ) {
            Icon(Icons.Outlined.PlayArrow, contentDescription = null)
            Text(text = chorusingStepLabel)
        }
        Button(
            onClick = onToggleRecord,
            shape = CircleShape,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor =
                        if (isRecording) MaterialTheme.colorScheme.error else actionColor
                ),
            modifier = Modifier.testTag("prosody-mirror-record"),
        ) {
            Icon(
                if (isRecording) Icons.Outlined.Stop else Icons.Outlined.Mic,
                contentDescription = null,
            )
            Text(
                text =
                    stringResource(
                        if (isRecording) R.string.prosody_mirror_stop
                        else R.string.prosody_mirror_record
                    )
            )
        }
    }
}

@Composable
private fun ProsodyMirrorFeedbackSummary(result: ProsodyComparisonResult, practiceInk: Color) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ProsodyMetricCard(
            label = stringResource(R.string.prosody_mirror_pitch_label),
            value = "${(result.pitchMatch * 100.0).roundToInt()}%",
            modifier = Modifier.weight(1f),
        )
        ProsodyMetricCard(
            label = stringResource(R.string.prosody_mirror_rhythm_label),
            value = "${(result.rhythmMatch * 100.0).roundToInt()}%",
            modifier = Modifier.weight(1f),
        )
    }
    if (result.learner.hasGlottalCreak || result.reference.hasGlottalCreak) {
        Text(
            text = stringResource(R.string.prosody_mirror_creak_hint),
            style = MaterialTheme.typography.labelMedium,
            color = practiceInk,
        )
    }
}

@Composable
private fun ProsodyContourCanvas(
    referenceContour: List<Double>,
    learnerContour: List<Double>,
    hasGlottalCreak: Boolean,
    referenceColor: Color,
    learnerColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().testTag("prosody-mirror-canvas"),
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(124.dp).padding(12.dp)) {
            fun drawCurve(points: List<Double>, color: Color, dashed: Boolean) {
                if (points.size < 2) return
                val path = Path()
                points.forEachIndexed { idx, value ->
                    val x = idx.toFloat() / (points.size - 1).toFloat() * size.width
                    val y = size.height * (1f - value.toFloat().coerceIn(0f, 1f))
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = color,
                    style =
                        Stroke(
                            width = if (dashed) 5f else 7.5f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect =
                                if (dashed) PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                                else null,
                        ),
                )
            }
            drawCurve(referenceContour, referenceColor, dashed = true)
            drawCurve(learnerContour, learnerColor, dashed = false)
            if (hasGlottalCreak) {
                drawCircle(
                    color = Color(0xFFE68A00),
                    radius = 7f,
                    center = Offset(size.width - 10f, size.height - 10f),
                )
            }
        }
    }
}

@Composable
private fun ProsodyMetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
