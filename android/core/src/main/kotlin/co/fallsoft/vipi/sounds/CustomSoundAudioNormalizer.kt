package co.fallsoft.vipi.sounds

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.tan

data class CustomSoundNormalizedAudio(
    val accepted: Boolean,
    val rejectedReason: String?,
    val outputSamples: FloatArray,
    val sampleRateHz: Int,
    val durationMs: Long,
    val inputLoudnessLufs: Double,
    val outputLoudnessLufs: Double,
    val appliedGainDb: Double,
    val outputSamplePeakLinear: Double,
    val outputTruePeakLinear: Double,
    val outputTruePeakDbtp: Double,
    val peakLimited: Boolean,
    val fadeInSamples: Int,
    val fadeOutSamples: Int,
)

/**
 * Deterministic pure-Kotlin IEEE-754 PCM Float32 mastering & safety normalizer for Phase 3 Custom
 * Notification Sounds (mirrored identically in Swift `VipiCore.CustomSoundAudioNormalizer`).
 *
 * Pipeline:
 * 1. Validates sample format (`8..96 kHz`, `1..2` channels, finite samples, `1..5,000 ms` hard cap)
 *    and downmixes stereo to mono.
 * 2. Measures ITU-R BS.1770-4 K-weighted loudness (`-0.691 + 10 * log10(meanSquareK)`), rejecting
 *    clips at or below the `-60.0 LUFS` silence floor.
 * 3. Applies mandatory `50 ms` raised-cosine fade-in (eliminating jump-scare transients at `t = 0`)
 *    and `20 ms` raised-cosine de-click fade-out.
 * 4. Stages linear gain to target `-16.0 LUFS`, enforces envelope-bounded `-1.0 dBTP` (`0.89125`)
 *    sample peak ceiling, and attenuates any `4x` Catmull-Rom inter-sample true-peak overshoot.
 */
object CustomSoundAudioNormalizer {
    const val MIN_SAMPLE_RATE_HZ: Int = 8_000
    const val MAX_SAMPLE_RATE_HZ: Int = 96_000
    const val MIN_GAIN_DB: Double = -48.0
    const val MAX_GAIN_DB: Double = 44.0

    private const val K_SHELF_DB: Double = 3.999843853973347
    private const val K_SHELF_F0_HZ: Double = 1681.974450955533
    private const val K_SHELF_Q: Double = 0.7071752369554196
    private const val K_SHELF_VB_EXP: Double = 0.4996667741545416
    private const val K_RLB_F0_HZ: Double = 38.13547087602444
    private const val K_RLB_Q: Double = 0.5003270373238773

    private class BiquadCoeffs(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double,
    )

    fun normalize(
        samples: FloatArray,
        sampleRateHz: Int,
        channels: Int = 1,
    ): CustomSoundNormalizedAudio {
        if (sampleRateHz !in MIN_SAMPLE_RATE_HZ..MAX_SAMPLE_RATE_HZ || channels !in 1..2) {
            return rejectedResult("unsupported_sample_format", sampleRateHz)
        }
        if (samples.isEmpty() || samples.size % channels != 0) {
            return rejectedResult("invalid_duration", sampleRateHz)
        }
        for (s in samples) {
            if (!s.isFinite()) return rejectedResult("non_finite_samples", sampleRateHz)
        }
        val frameCount = samples.size / channels
        val maxFrames = (sampleRateHz.toLong() * CustomSoundsPolicy.MAX_DURATION_MS) / 1000L
        if (frameCount.toLong() > maxFrames) {
            return rejectedResult("duration_too_long", sampleRateHz)
        }
        val durationMs = ((frameCount.toDouble() * 1000.0) / sampleRateHz.toDouble()).roundToLong()
        if (durationMs < CustomSoundsPolicy.MIN_DURATION_MS) {
            return rejectedResult("invalid_duration", sampleRateHz)
        }

        val mono = downmixToMono(samples, channels, frameCount)
        val rawInputLufs = measureKWeightedLoudnessLufs(mono, sampleRateHz)
        if (!rawInputLufs.isFinite() || rawInputLufs <= CustomSoundsPolicy.SILENCE_FLOOR_LUFS) {
            return rejectedResult("silence_only", sampleRateHz, durationMs, rawInputLufs)
        }

        val nominalFadeIn = (sampleRateHz * CustomSoundsPolicy.FADE_IN_MS) / 1000
        val nominalFadeOut = (sampleRateHz * CustomSoundsPolicy.FADE_OUT_MS) / 1000
        val fadeInSamples = minOf(nominalFadeIn, frameCount)
        val fadeOutSamples = minOf(nominalFadeOut, frameCount)
        val envelope = buildFadeEnvelope(frameCount, fadeInSamples, fadeOutSamples)

        val faded = DoubleArray(frameCount) { idx -> mono[idx] * envelope[idx] }
        val fadedLufs = measureKWeightedLoudnessLufs(faded, sampleRateHz)
        if (!fadedLufs.isFinite() || fadedLufs <= CustomSoundsPolicy.SILENCE_FLOOR_LUFS) {
            return rejectedResult("silence_only", sampleRateHz, durationMs, fadedLufs)
        }

        val targetGainDb =
            (CustomSoundsPolicy.TARGET_LOUDNESS_LUFS - fadedLufs).coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        val linearGain = 10.0.pow(targetGainDb / 20.0)
        val working = DoubleArray(frameCount)
        var peakLimited = false
        for (i in 0 until frameCount) {
            val scaled = faded[i] * linearGain
            val envCeiling = CustomSoundsPolicy.MAX_LINEAR_PEAK * envelope[i]
            if (abs(scaled) > envCeiling + 1e-12) {
                peakLimited = true
                working[i] = scaled.coerceIn(-envCeiling, envCeiling)
            } else {
                working[i] = scaled
            }
        }

        var truePeak = measureTruePeakLinear(working)
        var effectiveGainDb = targetGainDb
        if (truePeak > CustomSoundsPolicy.MAX_LINEAR_PEAK) {
            val trim = CustomSoundsPolicy.MAX_LINEAR_PEAK / truePeak
            for (i in 0 until frameCount) {
                working[i] *= trim
            }
            effectiveGainDb += 20.0 * log10(trim)
            peakLimited = true
            truePeak = measureTruePeakLinear(working)
        }

        val outFloat = FloatArray(frameCount) { i -> working[i].toFloat() }
        val verifyDouble = DoubleArray(frameCount) { i -> outFloat[i].toDouble() }
        val outLufs = measureKWeightedLoudnessLufs(verifyDouble, sampleRateHz)
        val samplePeak = measureSamplePeakLinear(verifyDouble)
        val finalTruePeak = maxOf(samplePeak, measureTruePeakLinear(verifyDouble))
        val finalTruePeakDbtp =
            if (finalTruePeak <= 1e-12) Double.NEGATIVE_INFINITY else 20.0 * log10(finalTruePeak)

        return CustomSoundNormalizedAudio(
            accepted = true,
            rejectedReason = null,
            outputSamples = outFloat,
            sampleRateHz = sampleRateHz,
            durationMs = durationMs,
            inputLoudnessLufs = rawInputLufs,
            outputLoudnessLufs = outLufs,
            appliedGainDb = effectiveGainDb,
            outputSamplePeakLinear = samplePeak,
            outputTruePeakLinear = finalTruePeak,
            outputTruePeakDbtp = finalTruePeakDbtp,
            peakLimited = peakLimited,
            fadeInSamples = fadeInSamples,
            fadeOutSamples = fadeOutSamples,
        )
    }

    /** Measures ITU-R BS.1770-4 K-weighted integrated loudness in LUFS on mono float32 samples. */
    fun measureLoudnessLufs(samples: FloatArray, sampleRateHz: Int): Double {
        if (samples.isEmpty() || sampleRateHz !in MIN_SAMPLE_RATE_HZ..MAX_SAMPLE_RATE_HZ) {
            return Double.NEGATIVE_INFINITY
        }
        val mono = DoubleArray(samples.size) { i -> samples[i].toDouble() }
        return measureKWeightedLoudnessLufs(mono, sampleRateHz)
    }

    /** Measures `4x` Catmull-Rom cubic oversampled true-peak amplitude (`0.0..+inf`). */
    fun measureTruePeak(samples: FloatArray): Double {
        if (samples.isEmpty()) return 0.0
        val mono = DoubleArray(samples.size) { i -> samples[i].toDouble() }
        return maxOf(measureSamplePeakLinear(mono), measureTruePeakLinear(mono))
    }

    private fun downmixToMono(samples: FloatArray, channels: Int, frameCount: Int): DoubleArray =
        if (channels == 1) {
            DoubleArray(frameCount) { i -> samples[i].toDouble() }
        } else {
            DoubleArray(frameCount) { i ->
                0.5 * (samples[i * 2].toDouble() + samples[i * 2 + 1].toDouble())
            }
        }

    private fun buildFadeEnvelope(
        frameCount: Int,
        fadeInSamples: Int,
        fadeOutSamples: Int,
    ): DoubleArray {
        val env = DoubleArray(frameCount) { 1.0 }
        if (fadeInSamples > 0) {
            val denom = fadeInSamples.toDouble()
            for (i in 0 until fadeInSamples) {
                env[i] *= 0.5 * (1.0 - cos(PI * i.toDouble() / denom))
            }
        }
        if (fadeOutSamples > 0) {
            val denom = fadeOutSamples.toDouble()
            val start = frameCount - fadeOutSamples
            for (i in start until frameCount) {
                val rem = (frameCount - 1 - i).coerceAtLeast(0)
                env[i] *= 0.5 * (1.0 - cos(PI * rem.toDouble() / denom))
            }
        }
        return env
    }

    private fun measureKWeightedLoudnessLufs(mono: DoubleArray, sampleRateHz: Int): Double {
        if (mono.isEmpty()) return Double.NEGATIVE_INFINITY
        val shelf = computeHighShelfCoeffs(sampleRateHz.toDouble())
        val rlb = computeRlbHighPassCoeffs(sampleRateHz.toDouble())
        var sZ1 = 0.0
        var sZ2 = 0.0
        var rZ1 = 0.0
        var rZ2 = 0.0
        var sumSq = 0.0
        for (x in mono) {
            val y1 = shelf.b0 * x + sZ1
            sZ1 = shelf.b1 * x - shelf.a1 * y1 + sZ2
            sZ2 = shelf.b2 * x - shelf.a2 * y1

            val y2 = rlb.b0 * y1 + rZ1
            rZ1 = rlb.b1 * y1 - rlb.a1 * y2 + rZ2
            rZ2 = rlb.b2 * y1 - rlb.a2 * y2

            sumSq += y2 * y2
        }
        val meanSq = sumSq / mono.size.toDouble()
        if (meanSq <= 1e-18 || !meanSq.isFinite()) return Double.NEGATIVE_INFINITY
        return -0.691 + 10.0 * log10(meanSq)
    }

    private fun computeHighShelfCoeffs(fs: Double): BiquadCoeffs {
        val k = tan(PI * K_SHELF_F0_HZ / fs)
        val vh = 10.0.pow(K_SHELF_DB / 20.0)
        val vb = vh.pow(K_SHELF_VB_EXP)
        val kSq = k * k
        val a0 = 1.0 + k / K_SHELF_Q + kSq
        return BiquadCoeffs(
            b0 = (vh + vb * k / K_SHELF_Q + kSq) / a0,
            b1 = 2.0 * (kSq - vh) / a0,
            b2 = (vh - vb * k / K_SHELF_Q + kSq) / a0,
            a1 = 2.0 * (kSq - 1.0) / a0,
            a2 = (1.0 - k / K_SHELF_Q + kSq) / a0,
        )
    }

    private fun computeRlbHighPassCoeffs(fs: Double): BiquadCoeffs {
        val k = tan(PI * K_RLB_F0_HZ / fs)
        val kSq = k * k
        val a0 = 1.0 + k / K_RLB_Q + kSq
        return BiquadCoeffs(
            b0 = 1.0 / a0,
            b1 = -2.0 / a0,
            b2 = 1.0 / a0,
            a1 = 2.0 * (kSq - 1.0) / a0,
            a2 = (1.0 - k / K_RLB_Q + kSq) / a0,
        )
    }

    private fun measureSamplePeakLinear(samples: DoubleArray): Double {
        var peak = 0.0
        for (v in samples) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        return peak
    }

    private fun measureTruePeakLinear(samples: DoubleArray): Double {
        val n = samples.size
        if (n == 0) return 0.0
        var peak = 0.0
        for (i in 0 until n) {
            val p1 = samples[i]
            val a1 = abs(p1)
            if (a1 > peak) peak = a1
            if (i + 1 < n) {
                val p0 = if (i > 0) samples[i - 1] else 0.0
                val p2 = samples[i + 1]
                val p3 = if (i + 2 < n) samples[i + 2] else 0.0
                val c3 = -0.5 * p0 + 1.5 * p1 - 1.5 * p2 + 0.5 * p3
                val c2 = p0 - 2.5 * p1 + 2.0 * p2 - 0.5 * p3
                val c1 = -0.5 * p0 + 0.5 * p2
                for (sub in 1..3) {
                    val t = sub * 0.25
                    val interp = abs(((c3 * t + c2) * t + c1) * t + p1)
                    if (interp > peak) peak = interp
                }
            }
        }
        return peak
    }

    private fun rejectedResult(
        reason: String,
        sampleRateHz: Int,
        durationMs: Long = 0L,
        inputLufs: Double = Double.NEGATIVE_INFINITY,
    ): CustomSoundNormalizedAudio =
        CustomSoundNormalizedAudio(
            accepted = false,
            rejectedReason = reason,
            outputSamples = FloatArray(0),
            sampleRateHz = sampleRateHz,
            durationMs = durationMs,
            inputLoudnessLufs = inputLufs,
            outputLoudnessLufs = Double.NEGATIVE_INFINITY,
            appliedGainDb = 0.0,
            outputSamplePeakLinear = 0.0,
            outputTruePeakLinear = 0.0,
            outputTruePeakDbtp = Double.NEGATIVE_INFINITY,
            peakLimited = false,
            fadeInSamples = 0,
            fadeOutSamples = 0,
        )
}
