package co.fallsoft.vipi.pronunciation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure cross-platform 85-dim acoustic frontend for Vipi's Clean-Room Dual-Head ONNX pronunciation
 * encoder (`$0` server cost, zero external C++ dependencies, deterministic across Android & iOS).
 *
 * Output layout per 10ms frame (`[T, 85]` row-major `FloatArray`):
 * - `[0..79]`: 80-bin Kaldi log-Mel Fbank (`16 kHz`, `25ms`/`10ms`, Povey window, `preemph=0.97`,
 *   DC removal, `snip_edges=false`, HTK Mel `20..8000 Hz`, `ln(max(e, FLT_EPSILON))`).
 * - `[80]`: utterance-normalized log-F0 in semitones / `12.0` (`0` when unvoiced).
 * - `[81]`: 5-frame local pitch slope in semitones / `6.0` clipped to `[-2, 2]`.
 * - `[82]`: YIN voicing confidence (`1 - cmnd_min` in `[0, 1]`).
 * - `[83]`: normalized Cepstral Peak Prominence (CPP, creaky/breathy phonation cue, clipped `[-3,
 *   4]`).
 * - `[84]`: utterance-normalized frame log-RMS energy (clipped `[-3, 3]`).
 *
 * Mirrored 1:1 in Swift (`VipiCore.PronunciationAcousticFeatureCore`) and pinned against
 * `qa/protocol/pronunciation-features-v1.json`.
 */
object PronunciationAcousticFeatureCore {
    const val SAMPLE_RATE = 16_000
    const val FEATURE_DIM = 85
    const val FBANK_BINS = 80
    const val WINDOW_SAMPLES = 400
    const val HOP_SAMPLES = 160
    private const val FBANK_NFFT = 512
    private const val PROSODY_NFFT = 1024
    private const val YIN_HALF = 200
    private const val YIN_TAU_MIN = 35
    private const val YIN_TAU_MAX = 200
    private const val PREEMPH = 0.97
    private const val FLT_EPSILON = 1.1920929e-7

    data class FeatureMatrix(val frames: Int, val featureDim: Int, val data: FloatArray) {
        fun valueAt(frame: Int, dim: Int): Float = data[frame * featureDim + dim]

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is FeatureMatrix) return false
            return frames == other.frames &&
                featureDim == other.featureDim &&
                data.contentEquals(other.data)
        }

        override fun hashCode(): Int {
            var h = frames * 31 + featureDim
            h = 31 * h + data.contentHashCode()
            return h
        }
    }

    private val poveyWindow: DoubleArray by lazy {
        DoubleArray(WINDOW_SAMPLES) { i ->
            val v = 0.5 - 0.5 * cos(2.0 * PI * i / (WINDOW_SAMPLES - 1))
            v.pow(0.85)
        }
    }

    private val hannWindow: DoubleArray by lazy {
        DoubleArray(WINDOW_SAMPLES) { i -> 0.5 - 0.5 * cos(2.0 * PI * i / (WINDOW_SAMPLES - 1)) }
    }

    private val melFilterbank: Array<DoubleArray> by lazy { buildMelFilterbank() }

    /** Extracts `[T, 85]` row-major float32 features from mono 16 kHz PCM samples in `[-1, 1]`. */
    fun extract85Dim(samples16k: FloatArray): FeatureMatrix {
        val wav =
            if (samples16k.size < WINDOW_SAMPLES) {
                FloatArray(WINDOW_SAMPLES).also { samples16k.copyInto(it) }
            } else {
                samples16k
            }
        val numFrames = (wav.size + HOP_SAMPLES / 2) / HOP_SAMPLES
        if (numFrames <= 0) {
            return FeatureMatrix(0, FEATURE_DIM, FloatArray(0))
        }
        val out = FloatArray(numFrames * FEATURE_DIM)
        fillKaldiFbank(wav, numFrames, out)
        fillProsodyChannels(wav, numFrames, out)
        return FeatureMatrix(numFrames, FEATURE_DIM, out)
    }

    /** Linearly resamples mono PCM from [sourceSampleRate] to 16 kHz. */
    fun resampleTo16k(samples: FloatArray, sourceSampleRate: Int): FloatArray {
        if (samples.isEmpty() || sourceSampleRate <= 0 || sourceSampleRate == SAMPLE_RATE) {
            return samples
        }
        val outLen = max(1, ((samples.size.toLong() * SAMPLE_RATE) / sourceSampleRate).toInt())
        val out = FloatArray(outLen)
        val ratio = sourceSampleRate.toDouble() / SAMPLE_RATE.toDouble()
        for (i in 0 until outLen) {
            val pos = i * ratio
            val lo = pos.toInt().coerceIn(0, samples.size - 1)
            val hi = (lo + 1).coerceAtMost(samples.size - 1)
            val frac = (pos - lo).toFloat()
            out[i] = samples[lo] * (1f - frac) + samples[hi] * frac
        }
        return out
    }

    private fun hzToMel(freqHz: Double): Double = 1127.0 * ln(1.0 + freqHz / 700.0)

    private fun buildMelFilterbank(): Array<DoubleArray> {
        val nSpec = FBANK_NFFT / 2 + 1
        val lowMel = hzToMel(20.0)
        val highMel = hzToMel(SAMPLE_RATE / 2.0)
        val deltaMel = (highMel - lowMel) / (FBANK_BINS + 1)
        val fftBinWidth = SAMPLE_RATE.toDouble() / FBANK_NFFT.toDouble()
        return Array(FBANK_BINS) { b ->
            val left = lowMel + b * deltaMel
            val center = lowMel + (b + 1) * deltaMel
            val right = lowMel + (b + 2) * deltaMel
            DoubleArray(nSpec) { k ->
                if (k == nSpec - 1) {
                    0.0
                } else {
                    val m = hzToMel(fftBinWidth * k)
                    val up = (m - left) / (center - left)
                    val down = (right - m) / (right - center)
                    max(0.0, min(up, down))
                }
            }
        }
    }

    private fun reflectIndex(pos: Int, n: Int): Int {
        var p = pos
        while (p < 0 || p >= n) {
            if (p < 0) p = -p - 1
            if (p >= n) p = 2 * n - 1 - p
        }
        return p
    }

    private fun fillKaldiFbank(wav: FloatArray, numFrames: Int, out: FloatArray) {
        val n = wav.size
        val re = DoubleArray(FBANK_NFFT)
        val im = DoubleArray(FBANK_NFFT)
        val power = DoubleArray(FBANK_NFFT / 2 + 1)
        val frame = DoubleArray(WINDOW_SAMPLES)
        val filters = melFilterbank
        val win = poveyWindow

        for (f in 0 until numFrames) {
            val start = f * HOP_SAMPLES + HOP_SAMPLES / 2 - WINDOW_SAMPLES / 2
            var sum = 0.0
            for (i in 0 until WINDOW_SAMPLES) {
                val s = wav[reflectIndex(start + i, n)].toDouble()
                frame[i] = s
                sum += s
            }
            val mean = sum / WINDOW_SAMPLES
            for (i in 0 until WINDOW_SAMPLES) frame[i] -= mean
            for (i in WINDOW_SAMPLES - 1 downTo 1) {
                frame[i] -= PREEMPH * frame[i - 1]
            }
            frame[0] *= (1.0 - PREEMPH)
            for (i in 0 until WINDOW_SAMPLES) {
                re[i] = frame[i] * win[i]
                im[i] = 0.0
            }
            for (i in WINDOW_SAMPLES until FBANK_NFFT) {
                re[i] = 0.0
                im[i] = 0.0
            }
            fftInPlace(re, im, inverse = false)
            for (k in 0..FBANK_NFFT / 2) {
                power[k] = re[k] * re[k] + im[k] * im[k]
            }
            val base = f * FEATURE_DIM
            for (b in 0 until FBANK_BINS) {
                val w = filters[b]
                var energy = 0.0
                for (k in 0..FBANK_NFFT / 2) {
                    val wk = w[k]
                    if (wk > 0.0) energy += wk * power[k]
                }
                out[base + b] = ln(max(energy, FLT_EPSILON)).toFloat()
            }
        }
    }

    private fun fillProsodyChannels(wav: FloatArray, numFrames: Int, out: FloatArray) {
        val rms = DoubleArray(numFrames)
        val logRms = DoubleArray(numFrames)
        val voicingConf = DoubleArray(numFrames)
        val bestTau = IntArray(numFrames)
        val bestVal = DoubleArray(numFrames)
        val cppDb = DoubleArray(numFrames)

        val frame = DoubleArray(WINDOW_SAMPLES)
        val reA = DoubleArray(PROSODY_NFFT)
        val imA = DoubleArray(PROSODY_NFFT)
        val reB = DoubleArray(PROSODY_NFFT)
        val imB = DoubleArray(PROSODY_NFFT)
        val csq = DoubleArray(WINDOW_SAMPLES + 1)
        val d = DoubleArray(YIN_HALF + 1)
        val hann = hannWindow

        val qLen = YIN_TAU_MAX - YIN_TAU_MIN + 1
        val qMean = (qLen - 1) / 2.0
        var qDenom = 0.0
        for (j in 0 until qLen) {
            val dj = j - qMean
            qDenom += dj * dj
        }

        for (f in 0 until numFrames) {
            val start = f * HOP_SAMPLES
            var sum = 0.0
            for (i in 0 until WINDOW_SAMPLES) {
                val idx = start + i
                val s = if (idx < wav.size) wav[idx].toDouble() else 0.0
                frame[i] = s
                sum += s
            }
            val mean = sum / WINDOW_SAMPLES
            var sqSum = 0.0
            csq[0] = 0.0
            for (i in 0 until WINDOW_SAMPLES) {
                val v = frame[i] - mean
                frame[i] = v
                sqSum += v * v
                csq[i + 1] = sqSum
            }
            val frameRms = sqrt(sqSum / WINDOW_SAMPLES + 1e-12)
            rms[f] = frameRms
            logRms[f] = ln(frameRms + 1e-6)

            computeYinFrame(frame, csq, reA, imA, reB, imB, d, f, bestTau, bestVal, voicingConf)
            cppDb[f] = computeCppFrame(frame, hann, reA, imA, qLen, qMean, qDenom)
        }

        val rmsMedian = median(logRms)
        val rmsStd = stdDev(logRms)
        val activeThr = max(0.008, 0.08 * percentile(rms, 95.0))
        val voiced = BooleanArray(numFrames)
        val active = BooleanArray(numFrames)
        val f0List = ArrayList<Double>(numFrames)
        val f0Hz = DoubleArray(numFrames)

        for (f in 0 until numFrames) {
            active[f] = rms[f] >= activeThr
            voiced[f] = active[f] && bestVal[f] < 0.28
            if (voiced[f]) {
                val hz = SAMPLE_RATE.toDouble() / max(1, bestTau[f])
                f0Hz[f] = hz
                f0List.add(hz)
            }
        }

        val semi = DoubleArray(numFrames)
        if (f0List.size >= 3) {
            val medF0 = median(f0List.toDoubleArray())
            for (f in 0 until numFrames) {
                if (voiced[f]) {
                    val s = 12.0 * (ln(max(f0Hz[f], 40.0) / medF0) / ln(2.0))
                    semi[f] = s.coerceIn(-12.0, 12.0)
                }
            }
        }

        val slope = DoubleArray(numFrames)
        if (numFrames >= 5) {
            for (i in 2 until numFrames - 2) {
                if (voiced[i - 2] && voiced[i + 2]) {
                    slope[i] = semi[i + 2] - semi[i - 2]
                } else if (voiced[i - 1] && voiced[i + 1]) {
                    slope[i] = (semi[i + 1] - semi[i - 1]) * 2.0
                }
            }
        }

        for (f in 0 until numFrames) {
            val base = f * FEATURE_DIM
            val rmsNorm = ((logRms[f] - rmsMedian) / (rmsStd + 1e-4)).coerceIn(-3.0, 3.0)
            val cppNorm = if (active[f]) ((cppDb[f] - 1.5) / 1.5).coerceIn(-3.0, 4.0) else 0.0
            out[base + 80] = (semi[f] / 12.0).toFloat()
            out[base + 81] = (slope[f] / 6.0).coerceIn(-2.0, 2.0).toFloat()
            out[base + 82] = voicingConf[f].toFloat()
            out[base + 83] = cppNorm.toFloat()
            out[base + 84] = rmsNorm.toFloat()
        }
    }

    private fun computeYinFrame(
        frame: DoubleArray,
        csq: DoubleArray,
        reA: DoubleArray,
        imA: DoubleArray,
        reB: DoubleArray,
        imB: DoubleArray,
        d: DoubleArray,
        f: Int,
        bestTau: IntArray,
        bestVal: DoubleArray,
        voicingConf: DoubleArray,
    ) {
        for (i in 0 until PROSODY_NFFT) {
            reA[i] = if (i < WINDOW_SAMPLES) frame[i] else 0.0
            imA[i] = 0.0
            reB[i] = if (i < YIN_HALF) frame[i] else 0.0
            imB[i] = 0.0
        }
        fftInPlace(reA, imA, inverse = false)
        fftInPlace(reB, imB, inverse = false)
        for (i in 0 until PROSODY_NFFT) {
            val xr = reA[i]
            val xi = imA[i]
            val fr = reB[i]
            val fi = imB[i]
            // X * conj(Fa)
            reA[i] = xr * fr + xi * fi
            imA[i] = xi * fr - xr * fi
        }
        fftInPlace(reA, imA, inverse = true)
        val e0 = csq[YIN_HALF]
        d[0] = 1.0
        for (tau in 1..YIN_HALF) {
            val eTau = csq[YIN_HALF + tau] - csq[tau]
            d[tau] = max(0.0, e0 + eTau - 2.0 * reA[tau])
        }
        var csum = 0.0
        var minVal = Double.POSITIVE_INFINITY
        var minTau = YIN_TAU_MIN
        for (tau in 1..YIN_HALF) {
            csum += d[tau]
            val cmndVal = if (csum > 1e-12) d[tau] * tau / csum else 1.0
            if (tau in YIN_TAU_MIN..YIN_TAU_MAX && cmndVal < minVal) {
                minVal = cmndVal
                minTau = tau
            }
        }
        bestTau[f] = minTau
        bestVal[f] = minVal
        voicingConf[f] = (1.0 - minVal).coerceIn(0.0, 1.0)
    }

    private fun computeCppFrame(
        frame: DoubleArray,
        hann: DoubleArray,
        re: DoubleArray,
        im: DoubleArray,
        qLen: Int,
        qMean: Double,
        qDenom: Double,
    ): Double {
        for (i in 0 until PROSODY_NFFT) {
            re[i] = if (i < WINDOW_SAMPLES) frame[i] * hann[i] else 0.0
            im[i] = 0.0
        }
        fftInPlace(re, im, inverse = false)
        val halfSpec = PROSODY_NFFT / 2
        for (k in 0..halfSpec) {
            val mag = sqrt(re[k] * re[k] + im[k] * im[k]) + 1e-12
            val logPow = 20.0 * log10(mag)
            re[k] = logPow
            im[k] = 0.0
            if (k in 1 until halfSpec) {
                re[PROSODY_NFFT - k] = logPow
                im[PROSODY_NFFT - k] = 0.0
            }
        }
        fftInPlace(re, im, inverse = true)
        var meanQ = 0.0
        for (j in 0 until qLen) meanQ += re[YIN_TAU_MIN + j]
        meanQ /= qLen
        var dot = 0.0
        for (j in 0 until qLen) dot += re[YIN_TAU_MIN + j] * (j - qMean)
        val slopeQ = dot / qDenom
        val interceptQ = meanQ - slopeQ * qMean
        var maxPeak = Double.NEGATIVE_INFINITY
        for (j in 0 until qLen) {
            val prom = re[YIN_TAU_MIN + j] - (slopeQ * j + interceptQ)
            if (prom > maxPeak) maxPeak = prom
        }
        return maxPeak
    }

    private fun fftInPlace(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }
        val sign = if (inverse) 1.0 else -1.0
        var len = 2
        while (len <= n) {
            val ang = sign * 2.0 * PI / len
            val wLenRe = cos(ang)
            val wLenIm = sin(ang)
            val half = len shr 1
            var i = 0
            while (i < n) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until half) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + half] * wRe - im[i + k + half] * wIm
                    val vIm = re[i + k + half] * wIm + im[i + k + half] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    val nextRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextRe
                }
                i += len
            }
            len = len shl 1
        }
        if (inverse) {
            val invN = 1.0 / n
            for (i in 0 until n) {
                re[i] *= invN
                im[i] *= invN
            }
        }
    }

    private fun median(values: DoubleArray): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.copyOf().apply { sort() }
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else 0.5 * (sorted[mid - 1] + sorted[mid])
    }

    private fun stdDev(values: DoubleArray): Double {
        if (values.isEmpty()) return 0.0
        var mean = 0.0
        for (v in values) mean += v
        mean /= values.size
        var acc = 0.0
        for (v in values) {
            val d = v - mean
            acc += d * d
        }
        return sqrt(acc / values.size)
    }

    private fun percentile(values: DoubleArray, pct: Double): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.copyOf().apply { sort() }
        val idx = (pct / 100.0) * (sorted.size - 1)
        val lo = idx.toInt().coerceIn(0, sorted.size - 1)
        val hi = (lo + 1).coerceAtMost(sorted.size - 1)
        val frac = idx - lo
        return sorted[lo] * (1.0 - frac) + sorted[hi] * frac
    }

    /** Deterministic helper for testing & benchmarking parity against canonical golden vectors. */
    internal fun maxAbsDiff(a: FloatArray, b: FloatArray): Double {
        var worst = 0.0
        val count = min(a.size, b.size)
        for (i in 0 until count) {
            val d = abs(a[i].toDouble() - b[i].toDouble())
            if (d > worst) worst = d
        }
        return worst
    }
}
