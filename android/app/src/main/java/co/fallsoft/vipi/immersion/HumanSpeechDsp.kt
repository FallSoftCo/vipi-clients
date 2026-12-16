package co.fallsoft.vipi.immersion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure 24 kHz mono PCM16 DSP kernels backing [HumanSpeechStitcher]:
 * - Calibrated `-62 dBFS` low-pass filtered room-tone synthesis (zero intermediate heap arrays)
 * - Broadcast DSP v3 VAD window trimming with asymmetric onset/release padding
 * - Asymmetric raised-cosine Hann crossfade blending bounded to available pre/post VAD pad
 * - Neural TTS bridge-word silence trimming and `-16 dBFS` loudness matching
 */
internal object HumanSpeechDsp {
    const val SAMPLE_RATE = OggOpusDecoder.TARGET_SAMPLE_RATE
    const val CROSSFADE_MS = 18
    const val CROSSFADE_SAMPLES = SAMPLE_RATE * CROSSFADE_MS / 1000 // 432 samples
    const val ROOM_TONE_DBFS = -62.0
    const val VAD_PRE_PAD_MS = 25
    const val VAD_POST_PAD_MS = 45
    const val WHOLE_PHRASE_PRE_PAD_MS = 25
    const val WHOLE_PHRASE_POST_PAD_MS = 65
    const val MIN_FADE_MS = 5
    const val MIN_FADE_SAMPLES = SAMPLE_RATE * MIN_FADE_MS / 1000 // 120 samples
    const val NEURAL_BRIDGE_PAD_MS = 12

    private const val MIN_TRIMMED_SAMPLES = SAMPLE_RATE * 20 / 1000 // 20 ms
    private const val ROOM_TONE_LPF_ALPHA = 0.18
    private const val NEURAL_SILENCE_THRESHOLD = 96
    // Aligned with iOS active-sample RMS target (-18.5 dBFS) so bridged TTS matches human clips
    // across platforms (F-P2-4).
    const val NEURAL_TARGET_DBFS = -18.5

    internal data class VadTrimResult(
        val pcm: ShortArray,
        val startSample: Int,
        val prePadSamples: Int,
        val postPadSamples: Int,
    ) {
        val fadeInSamples: Int
            get() = boundedFadeSamples(prePadSamples)

        val fadeOutSamples: Int
            get() = boundedFadeSamples(postPadSamples)
    }

    fun msToSamples(ms: Int): Int = (ms.toLong() * SAMPLE_RATE / 1000L).toInt().coerceAtLeast(0)

    fun boundedFadeSamples(availablePadSamples: Int): Int =
        availablePadSamples.coerceIn(MIN_FADE_SAMPLES, CROSSFADE_SAMPLES)

    /**
     * Generates a deterministic, low-pass filtered room-tone bed calibrated to exactly
     * [ROOM_TONE_DBFS] (`-62 dBFS`) RMS using zero intermediate heap arrays.
     */
    fun generateFilteredRoomTone(
        sampleCount: Int,
        seed: Long = 0x56495049524F4F4DL,
    ): ShortArray {
        if (sampleCount <= 0) return ShortArray(0)
        val initState = if (seed != 0L) seed else 0x9E3779B97F4A7C15UL.toLong()
        var state = initState
        var filtered = 0.0
        var sum = 0.0
        for (i in 0 until sampleCount) {
            state = xorshift64(state)
            val u1 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
            state = xorshift64(state)
            val u2 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
            filtered += ROOM_TONE_LPF_ALPHA * ((u1 + u2) - filtered)
            sum += filtered
        }
        val mean = sum / sampleCount.toDouble()
        state = initState
        filtered = 0.0
        var sumSq = 0.0
        for (i in 0 until sampleCount) {
            state = xorshift64(state)
            val u1 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
            state = xorshift64(state)
            val u2 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
            filtered += ROOM_TONE_LPF_ALPHA * ((u1 + u2) - filtered)
            val centered = filtered - mean
            sumSq += centered * centered
        }
        val currentRms = sqrt(sumSq / sampleCount.toDouble())
        if (currentRms <= 1e-12) return ShortArray(sampleCount)
        val targetRms = 10.0.pow(ROOM_TONE_DBFS / 20.0) * 32768.0
        val gain = targetRms / currentRms
        state = initState
        filtered = 0.0
        return ShortArray(sampleCount) {
            state = xorshift64(state)
            val u1 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
            state = xorshift64(state)
            val u2 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
            filtered += ROOM_TONE_LPF_ALPHA * ((u1 + u2) - filtered)
            ((filtered - mean) * gain).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    /**
     * Blends [clip] into [destination] starting at [offset] using asymmetric raised-cosine Hann
     * crossfades bounded to the available pre/post VAD pad so transitions into and out of the `-62
     * dBFS` room-tone floor are click-free without ever attenuating active speech onset.
     */
    fun blendClipWithHannCrossfade(
        destination: ShortArray,
        offset: Int,
        clip: ShortArray,
        fadeInSamples: Int = CROSSFADE_SAMPLES,
        fadeOutSamples: Int = CROSSFADE_SAMPLES,
    ) {
        if (clip.isEmpty()) return
        val maxPerSide = clip.size / 4
        val fadeIn = fadeInSamples.coerceIn(0, maxPerSide)
        val fadeOut = fadeOutSamples.coerceIn(0, maxPerSide)
        for (i in clip.indices) {
            val dstIdx = offset + i
            if (dstIdx !in destination.indices) break
            val weight =
                when {
                    fadeIn > 0 && i < fadeIn -> {
                        0.5 * (1.0 - cos(PI * i.toDouble() / fadeIn.toDouble()))
                    }
                    fadeOut > 0 && i >= clip.size - fadeOut -> {
                        val distFromEnd = (clip.size - 1 - i).toDouble()
                        0.5 * (1.0 - cos(PI * distFromEnd / fadeOut.toDouble()))
                    }
                    else -> 1.0
                }
            val blended =
                destination[dstIdx].toDouble() * (1.0 - weight) + clip[i].toDouble() * weight
            destination[dstIdx] = blended.roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    fun trimClipByVadWithPadding(
        pcm: ShortArray,
        vadStartMs: Int,
        vadEndMs: Int,
        prePadMs: Int,
        postPadMs: Int,
    ): VadTrimResult {
        if (pcm.size <= MIN_TRIMMED_SAMPLES || vadEndMs <= vadStartMs) {
            return VadTrimResult(pcm, 0, CROSSFADE_SAMPLES, CROSSFADE_SAMPLES)
        }
        val rawVadStart = msToSamples(vadStartMs).coerceIn(0, pcm.size)
        val rawVadEnd = msToSamples(vadEndMs).coerceIn(rawVadStart, pcm.size)
        val start = (rawVadStart - msToSamples(prePadMs)).coerceIn(0, pcm.size)
        val end = (rawVadEnd + msToSamples(postPadMs)).coerceIn(start, pcm.size)
        if (end - start < MIN_TRIMMED_SAMPLES) {
            return VadTrimResult(
                pcm = pcm,
                startSample = 0,
                prePadSamples = rawVadStart,
                postPadSamples = (pcm.size - rawVadEnd).coerceAtLeast(0),
            )
        }
        return VadTrimResult(
            pcm = pcm.copyOfRange(start, end),
            startSample = start,
            prePadSamples = (rawVadStart - start).coerceAtLeast(0),
            postPadSamples = (end - rawVadEnd).coerceAtLeast(0),
        )
    }

    fun conditionNeuralBridgeWord(pcm: ShortArray): ShortArray {
        if (pcm.isEmpty()) return pcm
        var first = 0
        while (first < pcm.size && abs(pcm[first].toInt()) < NEURAL_SILENCE_THRESHOLD) first++
        var last = pcm.lastIndex
        while (last > first && abs(pcm[last].toInt()) < NEURAL_SILENCE_THRESHOLD) last--
        val pad = msToSamples(NEURAL_BRIDGE_PAD_MS)
        val start = (first - pad).coerceAtLeast(0)
        val end = (last + 1 + pad).coerceAtMost(pcm.size)
        val trimmed = if (end - start >= MIN_TRIMMED_SAMPLES) pcm.copyOfRange(start, end) else pcm

        var activeSumSq = 0.0
        var activeCount = 0
        var allSumSq = 0.0
        var peak = 0
        for (s in trimmed) {
            val v = s.toInt()
            val sq = v.toDouble() * v.toDouble()
            allSumSq += sq
            val a = abs(v)
            if (a >= NEURAL_SILENCE_THRESHOLD) {
                activeSumSq += sq
                activeCount++
            }
            if (a > peak) peak = a
        }
        val rms =
            if (activeCount > 0) sqrt(activeSumSq / activeCount.toDouble())
            else sqrt(allSumSq / trimmed.size.toDouble())
        if (rms < 64.0 || peak == 0) return trimmed
        val targetRms = 10.0.pow(NEURAL_TARGET_DBFS / 20.0) * 32768.0
        val maxPeakGain = (0.92 * 32767.0) / peak.toDouble()
        val gain = (targetRms / rms).coerceIn(0.5, minOf(2.5, maxPeakGain))
        return ShortArray(trimmed.size) { i ->
            (trimmed[i].toDouble() * gain).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun xorshift64(x: Long): Long {
        var v = x
        v = v xor (v shl 13)
        v = v xor (v ushr 7)
        v = v xor (v shl 17)
        return v
    }
}
