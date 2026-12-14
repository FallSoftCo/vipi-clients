package co.fallsoft.vipi.media

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure math PCM16 48 kHz mono waveform synthesizer for non-verbal eyes-free call recovery earcons.
 *
 * Zero binary audio assets are bundled in the app: every waveform is generated deterministically on
 * demand and RMS-normalized to `-18 dBFS` so cues feel gentle and natural in-ear without startling
 * the caller or clipping.
 */
enum class CallEarconKind(val durationMs: Int) {
    /** ~120ms `-18 dBFS` warm muted descending two-note woodblock (C5 -> G4). */
    LINK_PAUSED(120),

    /** ~140ms `-18 dBFS` warm ascending major-third chime (C5 -> E5). */
    BACK_ONLINE(140),

    /** ~130ms `-18 dBFS` gentle muted double-tap for BT/hardware mic fault. */
    MIC_FAULT(130),
}

object CallEarconSynthesizer {
    const val SAMPLE_RATE_HZ = 48_000
    const val TARGET_DBFS = -18.0
    private const val FULL_SCALE = 32_767.0
    private const val MAX_PEAK_RATIO = 0.55

    /** Synthesizes a 48 kHz mono PCM16 waveform for [kind], normalized to `-18 dBFS` RMS. */
    fun synthesize(kind: CallEarconKind): ShortArray {
        val raw =
            when (kind) {
                CallEarconKind.LINK_PAUSED -> renderLinkPaused()
                CallEarconKind.BACK_ONLINE -> renderBackOnline()
                CallEarconKind.MIC_FAULT -> renderMicFault()
            }
        return normalizeToTargetDbfs(raw, TARGET_DBFS)
    }

    /** Encodes [synthesize] output as little-endian PCM16 bytes. */
    fun synthesizeBytesLe(kind: CallEarconKind): ByteArray {
        val pcm = synthesize(kind)
        val out = ByteArray(pcm.size * 2)
        for (i in pcm.indices) {
            val s = pcm[i].toInt()
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
        }
        return out
    }

    /** Computes RMS level in dBFS relative to PCM16 full scale (`32767`). */
    fun rmsDbfs(samples: ShortArray): Double {
        if (samples.isEmpty()) return Double.NEGATIVE_INFINITY
        var sumSq = 0.0
        for (sample in samples) {
            val norm = sample.toDouble() / FULL_SCALE
            sumSq += norm * norm
        }
        val rms = sqrt(sumSq / samples.size)
        return if (rms <= 1e-12) Double.NEGATIVE_INFINITY else 20.0 * log10(rms)
    }

    fun peakAbs(samples: ShortArray): Int {
        var peak = 0
        for (sample in samples) {
            val v = abs(sample.toInt())
            if (v > peak) peak = v
        }
        return peak
    }

    /** Warm muted descending two-note woodblock (~120ms): 523.25 Hz -> 392.00 Hz. */
    private fun renderLinkPaused(): DoubleArray {
        val total = samplesForMs(CallEarconKind.LINK_PAUSED.durationMs)
        val buf = DoubleArray(total)
        addWoodblockTap(buf, startMs = 0, durationMs = 54, freqHz = 523.25, gain = 1.0)
        addWoodblockTap(buf, startMs = 64, durationMs = 56, freqHz = 392.00, gain = 0.92)
        return buf
    }

    /** Warm ascending major-third chime (~140ms): 523.25 Hz -> 659.25 Hz. */
    private fun renderBackOnline(): DoubleArray {
        val total = samplesForMs(CallEarconKind.BACK_ONLINE.durationMs)
        val buf = DoubleArray(total)
        addWarmChimeNote(buf, startMs = 0, durationMs = 76, freqHz = 523.25, gain = 0.90)
        addWarmChimeNote(buf, startMs = 52, durationMs = 88, freqHz = 659.25, gain = 1.0)
        return buf
    }

    /** Gentle muted double-tap (~130ms) alerting the caller to a Bluetooth/mic fault. */
    private fun renderMicFault(): DoubleArray {
        val total = samplesForMs(CallEarconKind.MIC_FAULT.durationMs)
        val buf = DoubleArray(total)
        addWoodblockTap(buf, startMs = 0, durationMs = 46, freqHz = 329.63, gain = 0.95)
        addWoodblockTap(buf, startMs = 76, durationMs = 54, freqHz = 329.63, gain = 1.0)
        return buf
    }

    private fun addWoodblockTap(
        buf: DoubleArray,
        startMs: Int,
        durationMs: Int,
        freqHz: Double,
        gain: Double,
    ) {
        val start = samplesForMs(startMs)
        val length = samplesForMs(durationMs)
        val attackSamples = samplesForMs(4).coerceAtLeast(1)
        val fadeOutSamples = samplesForMs(8).coerceAtLeast(1)
        for (i in 0 until length) {
            val idx = start + i
            if (idx >= buf.size) break
            val t = i.toDouble() / SAMPLE_RATE_HZ
            val attack = if (i < attackSamples) 0.5 * (1.0 - cos(PI * i / attackSamples)) else 1.0
            val decay = exp(-t * 42.0)
            val tail =
                if (i >= length - fadeOutSamples) {
                    val rem = (length - 1 - i).coerceAtLeast(0)
                    0.5 * (1.0 - cos(PI * rem / fadeOutSamples))
                } else 1.0
            val fundamental = sin(2.0 * PI * freqHz * t)
            val warmHarmonic = 0.18 * sin(2.0 * PI * (freqHz * 2.0) * t) * exp(-t * 75.0)
            buf[idx] += gain * attack * decay * tail * (fundamental + warmHarmonic)
        }
    }

    private fun addWarmChimeNote(
        buf: DoubleArray,
        startMs: Int,
        durationMs: Int,
        freqHz: Double,
        gain: Double,
    ) {
        val start = samplesForMs(startMs)
        val length = samplesForMs(durationMs)
        val attackSamples = samplesForMs(6).coerceAtLeast(1)
        val fadeOutSamples = samplesForMs(14).coerceAtLeast(1)
        for (i in 0 until length) {
            val idx = start + i
            if (idx >= buf.size) break
            val t = i.toDouble() / SAMPLE_RATE_HZ
            val attack = if (i < attackSamples) 0.5 * (1.0 - cos(PI * i / attackSamples)) else 1.0
            val decay = exp(-t * 18.0)
            val tail =
                if (i >= length - fadeOutSamples) {
                    val rem = (length - 1 - i).coerceAtLeast(0)
                    0.5 * (1.0 - cos(PI * rem / fadeOutSamples))
                } else 1.0
            val fundamental = sin(2.0 * PI * freqHz * t)
            val harmonic2 = 0.14 * sin(2.0 * PI * (freqHz * 2.0) * t) * exp(-t * 32.0)
            buf[idx] += gain * attack * decay * tail * (fundamental + harmonic2)
        }
    }

    private fun normalizeToTargetDbfs(raw: DoubleArray, targetDbfs: Double): ShortArray {
        if (raw.isEmpty()) return ShortArray(0)
        var sumSq = 0.0
        var maxAbs = 0.0
        for (v in raw) {
            sumSq += v * v
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        val rms = sqrt(sumSq / raw.size)
        if (rms <= 1e-12 || maxAbs <= 1e-12) return ShortArray(raw.size)

        val targetRms = 10.0.pow(targetDbfs / 20.0)
        var scale = targetRms / rms
        if (maxAbs * scale > MAX_PEAK_RATIO) {
            scale = MAX_PEAK_RATIO / maxAbs
        }
        val out = ShortArray(raw.size)
        for (i in raw.indices) {
            val scaled = (raw[i] * scale * FULL_SCALE).roundToInt()
            out[i] = scaled.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun samplesForMs(ms: Int): Int = (SAMPLE_RATE_HZ * ms) / 1000
}
