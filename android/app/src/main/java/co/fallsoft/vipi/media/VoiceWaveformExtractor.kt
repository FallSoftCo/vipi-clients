package co.fallsoft.vipi.media

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.mutableStateMapOf
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.VaultStore
import java.io.File
import java.io.FileDescriptor
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal const val VOICE_NOTE_WAVEFORM_BARS = 36
internal const val VOICE_WAVEFORM_MIN_BAR = 0.14f
internal const val VOICE_WAVEFORM_MAX_BAR = 1.0f

private const val PCM_SUB_BUCKETS = 144
private const val CODEC_TIMEOUT_US = 10_000L
private const val MAX_MEMORY_CACHE_ENTRIES = 256
private const val MAX_TRACKED_PURGES = 512

/**
 * Pure JVM DSP helpers for voice-message waveforms:
 * - Streaming RMS bucket binning into 36 normalized bars (`0.14f..1.0f`).
 * - Deterministic organic multi-harmonic speech-envelope fallback (never a flat line).
 * - Compact JSON encoding/decoding for encrypted [VaultStore] persistence.
 */
internal fun downsamplePcmToBars(
    samples: FloatArray,
    barCount: Int = VOICE_NOTE_WAVEFORM_BARS,
): List<Float> {
    if (barCount <= 0) return emptyList()
    if (samples.isEmpty()) return List(barCount) { VOICE_WAVEFORM_MIN_BAR }
    val acc = PcmWaveformAccumulator(barCount)
    acc.addFloatSamples(samples, 0, samples.size)
    return acc.toNormalizedBars()
}

internal fun normalizeWaveformPeaks(
    raw: List<Float>,
    targetBars: Int = VOICE_NOTE_WAVEFORM_BARS,
): List<Float> {
    if (targetBars <= 0) return emptyList()
    val finite = raw.map { if (it.isFinite()) abs(it).coerceIn(0f, 1f) else 0f }
    if (finite.isEmpty()) return List(targetBars) { VOICE_WAVEFORM_MIN_BAR }

    val bucketed = FloatArray(targetBars)
    for (i in 0 until targetBars) {
        val start = (i.toLong() * finite.size / targetBars).toInt()
        val end =
            max(start + 1, ((i + 1).toLong() * finite.size / targetBars).toInt())
                .coerceAtMost(finite.size)
        var peak = 0f
        var sumSq = 0.0
        val count = end - start
        for (j in start until end) {
            val v = finite[j]
            if (v > peak) peak = v
            sumSq += v * v
        }
        val rms = sqrt(sumSq / max(1, count)).toFloat()
        bucketed[i] = rms * 0.65f + peak * 0.35f
    }
    return normalizeBucketLevels(bucketed)
}

internal fun normalizeBucketLevels(raw: FloatArray): List<Float> {
    if (raw.isEmpty()) return emptyList()
    val maxVal = raw.maxOrNull() ?: 0f
    if (maxVal <= 1e-5f) {
        return List(raw.size) { VOICE_WAVEFORM_MIN_BAR }
    }
    val sorted = raw.sorted()
    val refIdx = ((sorted.size - 1) * 0.96f).toInt().coerceIn(0, sorted.lastIndex)
    val ref = max(sorted[refIdx], maxVal * 0.78f).coerceAtLeast(1e-5f)
    val span = VOICE_WAVEFORM_MAX_BAR - VOICE_WAVEFORM_MIN_BAR
    return raw.map { v ->
        val norm = (v / ref).coerceIn(0f, 1f)
        // Mild gamma lifts quiet syllables so voice notes look naturally expressive.
        val shaped = sqrt(norm)
        (VOICE_WAVEFORM_MIN_BAR + shaped * span).coerceIn(
            VOICE_WAVEFORM_MIN_BAR,
            VOICE_WAVEFORM_MAX_BAR,
        )
    }
}

/**
 * Generates a warm, organic multi-harmonic speech-envelope waveform seeded deterministically from
 * `(attachmentId, durationMs)` using FNV-1a 64-bit hashing. Never produces a flat line and stays
 * strictly within `[0.14f, 1.0f]`.
 */
internal fun deterministicSpeechWaveform(
    attachmentId: String,
    durationMs: Long,
    barCount: Int = VOICE_NOTE_WAVEFORM_BARS,
): List<Float> {
    if (barCount <= 0) return emptyList()
    val seed = fnv1a64("$attachmentId|${durationMs.coerceAtLeast(0L)}")
    val phase1 = ((seed and 0xFFFFL).toDouble() / 65535.0) * 2.0 * PI
    val phase2 = (((seed ushr 16) and 0xFFFFL).toDouble() / 65535.0) * 2.0 * PI
    val phase3 = (((seed ushr 32) and 0xFFFFL).toDouble() / 65535.0) * 2.0 * PI
    val pauseCenter = 0.28 + (((seed ushr 48) and 0xFFL).toDouble() / 255.0) * 0.44
    val pauseWidth = 0.06 + (((seed ushr 56) and 0xFFL).toDouble() / 255.0) * 0.05

    val raw = FloatArray(barCount)
    val denom = max(1, barCount - 1).toDouble()
    for (i in 0 until barCount) {
        val t = i / denom
        val edge = sin(t * PI).coerceIn(0.28, 1.0)
        val syllable =
            0.52 +
                0.28 * sin(t * 2.0 * PI * 3.4 + phase1) +
                0.18 * cos(t * 2.0 * PI * 7.1 + phase2) +
                0.12 * sin(t * 2.0 * PI * 12.3 + phase3)
        val dist = (t - pauseCenter) / pauseWidth
        val breathDip = 1.0 - 0.48 * kotlin.math.exp(-dist * dist)
        val jitter = ((fnv1a64("$seed:$i") and 0x3FFL).toDouble() / 1023.0 - 0.5) * 0.14
        val amplitude = ((syllable * breathDip * edge) + jitter).coerceIn(0.08, 1.0)
        raw[i] = amplitude.toFloat()
    }
    return normalizeBucketLevels(raw)
}

internal fun fnv1a64(input: String): Long {
    var hash = -3750763034362895579L // 0xcbf29ce484222325
    val prime = 1099511628211L // 0x100000001b3
    for (byte in input.toByteArray(Charsets.UTF_8)) {
        hash = hash xor (byte.toLong() and 0xFFL)
        hash *= prime
    }
    return hash
}

internal fun encodeWaveformJson(bars: List<Float>): String {
    val arr = JSONArray()
    bars.forEach { bar ->
        val clamped = if (bar.isFinite()) bar.coerceIn(0f, 1f) else VOICE_WAVEFORM_MIN_BAR
        arr.put((clamped * 1000f).toInt())
    }
    return JSONObject().put("v", 1).put("b", arr).toString()
}

internal fun decodeWaveformJson(raw: String): List<Float>? {
    val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    if (obj.optInt("v", 0) != 1) return null
    val arr = obj.optJSONArray("b") ?: return null
    if (arr.length() <= 0 || arr.length() > 256) return null
    val out = ArrayList<Float>(arr.length())
    for (i in 0 until arr.length()) {
        val v = arr.optInt(i, -1)
        if (v !in 0..1000) return null
        out.add((v / 1000f).coerceIn(VOICE_WAVEFORM_MIN_BAR, VOICE_WAVEFORM_MAX_BAR))
    }
    return out
}

/**
 * Constant-memory streaming RMS accumulator that computes waveform buckets without ever holding
 * full decoded PCM in RAM (safe for 180s+ voice notes).
 */
internal class PcmWaveformAccumulator(
    private val barCount: Int = VOICE_NOTE_WAVEFORM_BARS,
    private val subBuckets: Int = max(barCount, PCM_SUB_BUCKETS),
) {
    private val sumSq = DoubleArray(subBuckets)
    private val counts = LongArray(subBuckets)
    private var totalSamplesSeen = 0L

    private val dynamicSumSq = DoubleArray(subBuckets)
    private val dynamicCounts = LongArray(subBuckets)
    private var nextDynamicThreshold = 0L
    private var dynamicIndex = 0
    private var expectedTotalSamples = 0L

    fun configureExpectedSamples(expected: Long) {
        if (expected > 0L) expectedTotalSamples = expected
    }

    fun addPcm16Le(buffer: java.nio.ByteBuffer, channelCount: Int) {
        val shortBuf = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val ch = max(1, channelCount)
        var frameIdx = 0
        while (shortBuf.hasRemaining()) {
            val sample = shortBuf.get() / 32768f
            if (frameIdx % ch == 0) addSample(sample)
            frameIdx++
        }
    }

    fun addPcmFloatLe(buffer: java.nio.ByteBuffer, channelCount: Int) {
        val floatBuf = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val ch = max(1, channelCount)
        var frameIdx = 0
        while (floatBuf.hasRemaining()) {
            val sample = floatBuf.get()
            if (frameIdx % ch == 0) addSample(if (sample.isFinite()) sample else 0f)
            frameIdx++
        }
    }

    fun addFloatSamples(samples: FloatArray, offset: Int, length: Int) {
        val end = min(samples.size, offset + length)
        if (expectedTotalSamples <= 0L) expectedTotalSamples = length.toLong()
        for (i in offset until end) {
            val s = samples[i]
            addSample(if (s.isFinite()) s else 0f)
        }
    }

    private fun addSample(sample: Float) {
        val sq = (sample * sample).toDouble()
        if (expectedTotalSamples > 0L) {
            val idx =
                ((totalSamplesSeen * subBuckets) / expectedTotalSamples)
                    .toInt()
                    .coerceIn(0, subBuckets - 1)
            sumSq[idx] += sq
            counts[idx]++
        }
        val bucket = if (totalSamplesSeen == 0L) 0 else min(subBuckets - 1, dynamicIndex)
        dynamicSumSq[bucket] += sq
        dynamicCounts[bucket]++
        totalSamplesSeen++
        if (expectedTotalSamples <= 0L && totalSamplesSeen > nextDynamicThreshold) {
            if (dynamicIndex < subBuckets - 1) {
                dynamicIndex++
                nextDynamicThreshold = totalSamplesSeen + max(64L, totalSamplesSeen / subBuckets)
            } else {
                compactDynamicBucketsByHalf()
                nextDynamicThreshold =
                    totalSamplesSeen + max(64L, (totalSamplesSeen * 2L) / subBuckets)
            }
        }
    }

    private fun compactDynamicBucketsByHalf() {
        val half = subBuckets / 2
        for (i in 0 until half) {
            val left = i * 2
            val right = left + 1
            dynamicSumSq[i] = dynamicSumSq[left] + dynamicSumSq[right]
            dynamicCounts[i] = dynamicCounts[left] + dynamicCounts[right]
        }
        for (i in half until subBuckets) {
            dynamicSumSq[i] = 0.0
            dynamicCounts[i] = 0L
        }
        dynamicIndex = half
    }

    fun toNormalizedBars(): List<Float> {
        if (totalSamplesSeen == 0L) return List(barCount) { VOICE_WAVEFORM_MIN_BAR }
        val useExpected = expectedTotalSamples > 0L && counts.any { it > 0L }
        val srcSumSq = if (useExpected) sumSq else dynamicSumSq
        val srcCounts = if (useExpected) counts else dynamicCounts
        val rawSub =
            FloatArray(subBuckets) { i ->
                val c = srcCounts[i]
                if (c > 0L) sqrt(srcSumSq[i] / c).toFloat() else 0f
            }
        val collapsed = FloatArray(barCount)
        for (bar in 0 until barCount) {
            val start = bar * subBuckets / barCount
            val end = max(start + 1, (bar + 1) * subBuckets / barCount).coerceAtMost(subBuckets)
            var sumSqBar = 0.0
            var peakBar = 0f
            var active = 0
            for (i in start until end) {
                val v = rawSub[i]
                if (v > 0f) {
                    sumSqBar += v * v
                    active++
                    if (v > peakBar) peakBar = v
                }
            }
            val rms = if (active > 0) sqrt(sumSqBar / active).toFloat() else 0f
            collapsed[bar] = rms * 0.65f + peakBar * 0.35f
        }
        return normalizeBucketLevels(collapsed)
    }
}

/**
 * Streaming local audio decoder extracting 36 normalized RMS waveform bars via [MediaExtractor] and
 * [MediaCodec]. Safe on `Dispatchers.IO`; always releases native codec resources.
 */
internal object VoiceWaveformExtractor {
    suspend fun extractFromFile(
        file: File,
        barCount: Int = VOICE_NOTE_WAVEFORM_BARS,
    ): List<Float>? =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(file.absolutePath)
                    decodeWithExtractor(extractor, barCount)
                } finally {
                    suspendRunCatching { extractor.release() }
                }
            }
                .getOrNull()
        }

    suspend fun extractFromFd(
        fd: FileDescriptor,
        barCount: Int = VOICE_NOTE_WAVEFORM_BARS,
    ): List<Float>? =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(fd)
                    decodeWithExtractor(extractor, barCount)
                } finally {
                    suspendRunCatching { extractor.release() }
                }
            }
                .getOrNull()
        }

    private class DecoderAudioParams(
        var sampleRate: Int,
        var channels: Int,
        var isFloatPcm: Boolean,
        val durationUs: Long,
    )

    private fun decodeWithExtractor(extractor: MediaExtractor, barCount: Int): List<Float>? {
        val trackIndex = selectAudioTrack(extractor) ?: return null
        extractor.selectTrack(trackIndex)
        val format = extractor.getTrackFormat(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
        val params = readAudioParams(format)
        val accumulator = PcmWaveformAccumulator(barCount)
        if (params.durationUs > 0L) {
            accumulator.configureExpectedSamples(
                (params.durationUs * params.sampleRate) / 1_000_000L
            )
        }
        val codec = MediaCodec.createDecoderByType(mime)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var guardIterations = 0
            while (!outputDone && guardIterations++ < 100_000) {
                if (!inputDone) inputDone = feedDecoderInput(codec, extractor)
                outputDone = drainDecoderOutput(codec, info, params, accumulator)
            }
            return accumulator.toNormalizedBars()
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
    }

    private fun readAudioParams(format: MediaFormat): DecoderAudioParams =
        DecoderAudioParams(
            sampleRate =
                if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else 44_100,
            channels =
                if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else 1,
            isFloatPcm =
                format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                    format.getInteger(MediaFormat.KEY_PCM_ENCODING) ==
                        AudioFormat.ENCODING_PCM_FLOAT,
            durationUs =
                if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    format.getLong(MediaFormat.KEY_DURATION)
                } else 0L,
        )

    private fun feedDecoderInput(codec: MediaCodec, extractor: MediaExtractor): Boolean {
        val inIdx = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
        if (inIdx < 0) return false
        val inBuf = codec.getInputBuffer(inIdx) ?: return false
        val size = extractor.readSampleData(inBuf, 0)
        if (size < 0) {
            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            return true
        }
        codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime.coerceAtLeast(0L), 0)
        extractor.advance()
        return false
    }

    private fun drainDecoderOutput(
        codec: MediaCodec,
        info: MediaCodec.BufferInfo,
        params: DecoderAudioParams,
        accumulator: PcmWaveformAccumulator,
    ): Boolean {
        val outIdx = codec.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)
        if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            val updated = readAudioParams(codec.outputFormat)
            params.sampleRate = updated.sampleRate
            params.channels = updated.channels
            params.isFloatPcm = updated.isFloatPcm
            if (params.durationUs > 0L) {
                accumulator.configureExpectedSamples(
                    (params.durationUs * params.sampleRate) / 1_000_000L
                )
            }
            return false
        }
        if (outIdx < 0) return false
        if (info.size > 0) {
            val outBuf = codec.getOutputBuffer(outIdx)
            if (outBuf != null) {
                outBuf.position(info.offset)
                outBuf.limit(info.offset + info.size)
                if (params.isFloatPcm) {
                    accumulator.addPcmFloatLe(outBuf, params.channels)
                } else {
                    accumulator.addPcm16Le(outBuf, params.channels)
                }
            }
        }
        codec.releaseOutputBuffer(outIdx, false)
        return (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
    }

    private fun selectAudioTrack(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/")) return i
        }
        return null
    }
}

/**
 * Account-scoped waveform peak cache backed by:
 * 1. Bounded Compose-observable memory LRU map (`MAX_MEMORY_CACHE_ENTRIES = 256`) so players
 *    smoothly cross-fade the instant extraction completes.
 * 2. Optional encrypted [VaultStore] persistence under `kind = "voice-waveform"`.
 * 3. Monotonic deletion/global-purge epochs so an in-flight decode cannot resurrect data after
 *    logout, account erasure, or conversation deletion.
 */
internal object VoiceWaveformCache {
    const val VAULT_KIND = "voice-waveform"

    private val lock = Any()
    private val lruOrder =
        object : LinkedHashMap<String, List<Float>>(64, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, List<Float>>?
            ): Boolean {
                val shouldEvict = size > MAX_MEMORY_CACHE_ENTRIES
                if (shouldEvict && eldest != null) {
                    evictedKey = eldest.key
                }
                return shouldEvict
            }
        }
    private var evictedKey: String? = null
    private val observable = mutableStateMapOf<String, List<Float>>()
    private val inFlightExtractions = HashSet<String>()

    private val deletionEpoch = AtomicLong(0L)
    private val globalPurgeEpoch = AtomicLong(0L)
    private val purgedAtEpoch =
        object : LinkedHashMap<String, Long>(64, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Long>?
            ): Boolean = size > MAX_TRACKED_PURGES
        }

    fun currentDeletionToken(): Long = deletionEpoch.get()

    fun get(attachmentId: String?): List<Float>? {
        if (attachmentId.isNullOrBlank()) return null
        // Subscribe Compose readers to snapshot state while returning the authoritative
        // lock-guarded
        // LRU value so a background purge/erasure never serves a stale waveform before Main drains.
        @Suppress("UNUSED_VARIABLE") val snapshotRead = observable[attachmentId]
        return synchronized(lock) { lruOrder[attachmentId] }
    }

    fun size(): Int = synchronized(lock) { lruOrder.size }

    private fun mainLooperOrNull(): Looper? = runCatching { Looper.getMainLooper() }.getOrNull()

    private fun publishObservableOnMain(action: () -> Unit) {
        val mainLooper = mainLooperOrNull()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            action()
        } else {
            Handler(mainLooper).post(action)
        }
    }

    private fun applyPutToLruLocked(
        attachmentId: String,
        clean: List<Float>,
        startedAtToken: Long,
    ): Pair<Boolean, String?> {
        if (isPurgedSinceLocked(attachmentId, startedAtToken)) return false to null
        evictedKey = null
        lruOrder[attachmentId] = clean
        val evicted = evictedKey
        evictedKey = null
        return true to evicted
    }

    private fun syncObservableEntry(attachmentId: String, evicted: String?) {
        val (current, shouldRemoveEvicted) =
            synchronized(lock) {
                lruOrder[attachmentId] to (evicted != null && evicted !in lruOrder)
            }
        if (shouldRemoveEvicted && evicted != null) observable.remove(evicted)
        if (current != null) observable[attachmentId] = current else observable.remove(attachmentId)
    }

    fun put(
        attachmentId: String,
        bars: List<Float>,
        startedAtToken: Long = currentDeletionToken(),
    ): Boolean {
        if (attachmentId.isBlank() || bars.isEmpty()) return false
        val clean = bars.map {
            if (it.isFinite()) it.coerceIn(VOICE_WAVEFORM_MIN_BAR, VOICE_WAVEFORM_MAX_BAR)
            else VOICE_WAVEFORM_MIN_BAR
        }
        val (inserted, evicted) =
            synchronized(lock) { applyPutToLruLocked(attachmentId, clean, startedAtToken) }
        if (!inserted) return false
        publishObservableOnMain { syncObservableEntry(attachmentId, evicted) }
        return true
    }

    fun readFromVault(vault: VaultStore, attachmentId: String): List<Float>? {
        if (attachmentId.isBlank()) return null
        get(attachmentId)?.let {
            return it
        }
        val token = currentDeletionToken()
        val bytes =
            runCatching { vault.transaction { vault.get(VAULT_KIND, attachmentId) } }.getOrNull()
                ?: return null
        val parsed = decodeWaveformJson(bytes.toString(Charsets.UTF_8)) ?: return null
        put(attachmentId, parsed, startedAtToken = token)
        return parsed
    }

    private fun persistBarsToVaultOnly(
        vault: VaultStore,
        attachmentId: String,
        bars: List<Float>,
        startedAtToken: Long,
    ): Boolean {
        if (attachmentId.isBlank() || bars.isEmpty()) return false
        return runCatching {
                vault.transaction {
                    val purged =
                        synchronized(lock) {
                            isPurgedSinceLocked(attachmentId, startedAtToken)
                        }
                    if (purged) return@transaction false
                    vault.put(
                        VAULT_KIND,
                        attachmentId,
                        encodeWaveformJson(bars).toByteArray(Charsets.UTF_8),
                    )
                    true
                }
            }
            .getOrDefault(false)
    }

    fun writeToVault(
        vault: VaultStore,
        attachmentId: String,
        bars: List<Float>,
        startedAtToken: Long = currentDeletionToken(),
    ): Boolean {
        val stored = persistBarsToVaultOnly(vault, attachmentId, bars, startedAtToken)
        if (stored) put(attachmentId, bars, startedAtToken)
        return stored
    }

    suspend fun extractAndCacheFromDupPfd(
        attachmentId: String,
        dupPfd: ParcelFileDescriptor,
        vault: VaultStore? = null,
        startedAtToken: Long = currentDeletionToken(),
    ): List<Float>? {
        var claimed = false
        try {
            synchronized(lock) {
                lruOrder[attachmentId]?.let {
                    return it
                }
                if (!inFlightExtractions.add(attachmentId)) return null
                claimed = true
            }
            val extracted =
                withContext(Dispatchers.IO) {
                    val bars =
                        VoiceWaveformExtractor.extractFromFd(dupPfd.fileDescriptor)
                            ?: return@withContext null
                    val clean = bars.map {
                        if (it.isFinite()) {
                            it.coerceIn(VOICE_WAVEFORM_MIN_BAR, VOICE_WAVEFORM_MAX_BAR)
                        } else {
                            VOICE_WAVEFORM_MIN_BAR
                        }
                    }
                    if (
                        vault != null &&
                            !persistBarsToVaultOnly(vault, attachmentId, clean, startedAtToken)
                    ) {
                        return@withContext null
                    }
                    clean
                } ?: return null
            val (inserted, evicted) =
                synchronized(lock) { applyPutToLruLocked(attachmentId, extracted, startedAtToken) }
            if (!inserted) return null
            publishObservableOnMain { syncObservableEntry(attachmentId, evicted) }
            return extracted
        } finally {
            if (claimed) {
                synchronized(lock) { inFlightExtractions.remove(attachmentId) }
            }
            suspendRunCatching { dupPfd.close() }
        }
    }

    fun remove(attachmentId: String) {
        if (attachmentId.isBlank()) return
        synchronized(lock) {
            lruOrder.remove(attachmentId)
            val token = deletionEpoch.incrementAndGet()
            purgedAtEpoch[attachmentId] = token
        }
        publishObservableOnMain {
            if (synchronized(lock) { attachmentId !in lruOrder }) {
                observable.remove(attachmentId)
            }
        }
    }

    fun purgeAttachmentsInTransaction(vault: VaultStore, attachmentIds: Iterable<String>) {
        var token = 0L
        val removedIds = ArrayList<String>()
        for (id in attachmentIds) {
            if (id.isNotBlank()) {
                vault.remove(VAULT_KIND, id)
                synchronized(lock) {
                    lruOrder.remove(id)
                    if (token == 0L) token = deletionEpoch.incrementAndGet()
                    purgedAtEpoch[id] = token
                }
                removedIds.add(id)
            }
        }
        if (removedIds.isNotEmpty()) {
            publishObservableOnMain {
                for (id in removedIds) {
                    if (synchronized(lock) { id !in lruOrder }) {
                        observable.remove(id)
                    }
                }
            }
        }
    }

    fun purgeAllInTransaction(vault: VaultStore) {
        for (id in vault.ids(VAULT_KIND)) {
            vault.remove(VAULT_KIND, id)
        }
        clearAll()
    }

    /** Clears all in-memory waveforms and advances the purge epoch (call on logout/erasure). */
    fun clearAll() {
        synchronized(lock) {
            lruOrder.clear()
            val token = deletionEpoch.incrementAndGet()
            globalPurgeEpoch.set(token)
            purgedAtEpoch.clear()
        }
        publishObservableOnMain {
            val snapshot =
                synchronized(lock) {
                    if (lruOrder.isEmpty()) null else HashMap(lruOrder)
                }
            observable.clear()
            if (snapshot != null) {
                observable.putAll(snapshot)
            }
        }
    }

    private fun isPurgedSinceLocked(attachmentId: String, startedAtToken: Long): Boolean {
        if (globalPurgeEpoch.get() > startedAtToken) return true
        val purgedToken = purgedAtEpoch[attachmentId] ?: return false
        return purgedToken > startedAtToken
    }
}
