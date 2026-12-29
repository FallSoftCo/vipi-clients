package co.fallsoft.vipi.pronunciation

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure on-device DSP prosody mirror, glottal/creak phonation detector, speaking-rate-normalized
 * duration comparator, and 3x progressive chorusing cadence engine (`$0` server cost, zero ML
 * dependency, zero `100/24h` immersion quota consumption).
 *
 * Mirrored 1:1 with Swift `VipiCore.ProsodyMirrorCore` and verified against canonical golden
 * vectors in `qa/protocol/prosody-mirror-v1.json`.
 */
object ProsodyMirrorCore {
    const val SAMPLE_RATE_HZ: Int = 16_000
    const val FRAME_WINDOW_SAMPLES: Int = 400 // 25 ms at 16 kHz
    const val FRAME_HOP_SAMPLES: Int = 160 // 10 ms at 16 kHz
    const val TAU_MIN_SAMPLES: Int = 35 // ~457 Hz upper F0 bound
    const val TAU_MAX_SAMPLES: Int = 200 // 80 Hz lower F0 bound
    const val CONSUMES_IMMERSION_QUOTA: Boolean = false

    enum class ContourKind(val wire: String) {
        FLAT("flat"),
        RISING("rising"),
        DIPPING("dipping"),
        FALLING("falling"),
        UNVOICED("unvoiced"),
    }

    enum class DurationVerdict(val wire: String) {
        CLEAR("clear"),
        TOO_SHORT("too_short"),
        TOO_LONG("too_long"),
    }

    data class PitchPhonationSummary(
        val voicedFrames: Int,
        val activeFrames: Int,
        val medianF0Hz: Double,
        val slopeSemitones: Double,
        val rangeSemitones: Double,
        val voicedRatio: Double,
        val meanVoicing: Double,
        val creakyFrameRatio: Double,
        val hasGlottalCreak: Boolean,
        val contourKind: ContourKind,
        val semitoneCurve: List<Double?>,
    )

    data class DurationComparison(val ratio: Double, val verdict: DurationVerdict)

    data class ChorusingStep(
        val passIndex: Int,
        val playbackRate: Double,
        val preservePitch: Boolean,
        val consumesImmersionQuota: Boolean,
    )

    private data class YinFrameEstimate(val f0Hz: Double?, val voicing: Double)

    private data class ContourMetrics(
        val slopeSemitones: Double,
        val rangeSemitones: Double,
        val kind: ContourKind,
    )

    /**
     * Analyzes 16 kHz mono normalized PCM (`[-1.0, 1.0]`) using YIN CMND pitch tracking and
     * active-speech periodicity drop (glottal/creak cue for Vietnamese `ngã`/`nặng` and Danish
     * stød).
     */
    fun analyzePitchAndPhonation(
        pcm16k: DoubleArray,
        sampleRate: Int = SAMPLE_RATE_HZ,
    ): PitchPhonationSummary {
        val nFrames =
            if (pcm16k.size >= FRAME_WINDOW_SAMPLES) {
                (pcm16k.size - FRAME_WINDOW_SAMPLES) / FRAME_HOP_SAMPLES + 1
            } else {
                0
            }
        if (nFrames <= 0) return emptyUnvoicedSummary(0, 0, 0.0)

        val rmsAll = computeFrameRms(pcm16k, nFrames)
        val rmsThr = max(0.01, 0.12 * (rmsAll.maxOrNull() ?: 0.0))
        val f0s = arrayOfNulls<Double>(nFrames)
        val voicings = DoubleArray(nFrames)
        val scratchSeg = DoubleArray(FRAME_WINDOW_SAMPLES)
        val scratchDiff = DoubleArray(TAU_MAX_SAMPLES + 1)
        val scratchCmnd = DoubleArray(TAU_MAX_SAMPLES + 1) { 1.0 }

        for (i in 0 until nFrames) {
            if (rmsAll[i] < rmsThr) continue
            val est =
                estimateYinFrame(
                    pcm16k = pcm16k,
                    offset = i * FRAME_HOP_SAMPLES,
                    sampleRate = sampleRate,
                    seg = scratchSeg,
                    diffArr = scratchDiff,
                    cmnd = scratchCmnd,
                )
            f0s[i] = est.f0Hz
            voicings[i] = est.voicing
        }

        val activeFrames = rmsAll.count { it >= rmsThr }
        val voicedVals = f0s.filterNotNull().sorted()
        if (voicedVals.isEmpty()) {
            val meanV = voicings.sum() / max(voicings.size, 1).toDouble()
            return emptyUnvoicedSummary(nFrames, activeFrames, meanV)
        }

        val medianF0 = medianOfSorted(voicedVals)
        val (semiCurve, semis) = buildSemitoneCurve(f0s, medianF0)
        val contour = classifyContour(semis)
        val denomActive = max(activeFrames, 1).toDouble()
        val activeVoicingSum =
            (0 until nFrames).sumOf { i -> if (rmsAll[i] >= rmsThr) voicings[i] else 0.0 }
        val creakyCount = (0 until nFrames).count { i -> rmsAll[i] >= rmsThr && voicings[i] < 0.78 }
        val creakyRatio = creakyCount.toDouble() / denomActive

        return PitchPhonationSummary(
            voicedFrames = voicedVals.size,
            activeFrames = activeFrames,
            medianF0Hz = medianF0,
            slopeSemitones = contour.slopeSemitones,
            rangeSemitones = contour.rangeSemitones,
            voicedRatio = voicedVals.size.toDouble() / denomActive,
            meanVoicing = activeVoicingSum / denomActive,
            creakyFrameRatio = creakyRatio,
            hasGlottalCreak = creakyRatio >= 0.25,
            contourKind = contour.kind,
            semitoneCurve = semiCurve,
        )
    }

    fun compareRelativeDuration(
        learnerSegmentMs: Double,
        learnerWordMs: Double,
        nativeSegmentMs: Double,
        nativeWordMs: Double,
    ): DurationComparison {
        if (learnerWordMs <= 0.0 || nativeWordMs <= 0.0 || nativeSegmentMs <= 0.0) {
            return DurationComparison(ratio = 1.0, verdict = DurationVerdict.CLEAR)
        }
        val ratio = (learnerSegmentMs / learnerWordMs) / (nativeSegmentMs / nativeWordMs)
        val verdict =
            when {
                ratio < 0.65 -> DurationVerdict.TOO_SHORT
                ratio > 1.55 -> DurationVerdict.TOO_LONG
                else -> DurationVerdict.CLEAR
            }
        return DurationComparison(ratio = ratio, verdict = verdict)
    }

    fun chorusingStep(passIndex: Int): ChorusingStep {
        val clamped = max(0, passIndex)
        val rate =
            when (clamped) {
                0 -> 0.80
                1 -> 0.90
                else -> 1.00
            }
        return ChorusingStep(
            passIndex = clamped,
            playbackRate = rate,
            preservePitch = true,
            consumesImmersionQuota = CONSUMES_IMMERSION_QUOTA,
        )
    }

    private fun emptyUnvoicedSummary(
        nFrames: Int,
        activeFrames: Int,
        meanVoicing: Double,
    ): PitchPhonationSummary =
        PitchPhonationSummary(
            voicedFrames = 0,
            activeFrames = activeFrames,
            medianF0Hz = 0.0,
            slopeSemitones = 0.0,
            rangeSemitones = 0.0,
            voicedRatio = 0.0,
            meanVoicing = meanVoicing,
            creakyFrameRatio = 0.0,
            hasGlottalCreak = false,
            contourKind = ContourKind.UNVOICED,
            semitoneCurve = List(nFrames) { null },
        )

    private fun computeFrameRms(pcm: DoubleArray, nFrames: Int): DoubleArray {
        val out = DoubleArray(nFrames)
        for (i in 0 until nFrames) {
            val st = i * FRAME_HOP_SAMPLES
            var sumSq = 0.0
            for (k in 0 until FRAME_WINDOW_SAMPLES) {
                val s = pcm[st + k]
                sumSq += s * s
            }
            out[i] = sqrt(sumSq / FRAME_WINDOW_SAMPLES.toDouble() + 1e-12)
        }
        return out
    }

    private fun estimateYinFrame(
        pcm16k: DoubleArray,
        offset: Int,
        sampleRate: Int,
        seg: DoubleArray,
        diffArr: DoubleArray,
        cmnd: DoubleArray,
    ): YinFrameEstimate {
        var mean = 0.0
        for (k in 0 until FRAME_WINDOW_SAMPLES) mean += pcm16k[offset + k]
        mean /= FRAME_WINDOW_SAMPLES.toDouble()
        for (k in 0 until FRAME_WINDOW_SAMPLES) seg[k] = pcm16k[offset + k] - mean

        val half = FRAME_WINDOW_SAMPLES - TAU_MAX_SAMPLES
        diffArr[0] = 0.0
        for (tau in 1..TAU_MAX_SAMPLES) {
            var acc = 0.0
            for (k in 0 until half) {
                val df = seg[k] - seg[k + tau]
                acc += df * df
            }
            diffArr[tau] = acc
        }

        cmnd[0] = 1.0
        var csum = 0.0
        for (tau in 1..TAU_MAX_SAMPLES) {
            csum += diffArr[tau]
            cmnd[tau] = if (csum > 1e-12) diffArr[tau] * tau.toDouble() / csum else 1.0
        }

        val (tauBest, bestVal) = pickYinTau(cmnd)
        val voicing = max(0.0, min(1.0, 1.0 - bestVal))
        val f0 = if (tauBest > 0) sampleRate.toDouble() / tauBest.toDouble() else null
        return YinFrameEstimate(f0Hz = f0, voicing = voicing)
    }

    private fun pickYinTau(cmnd: DoubleArray): Pair<Int, Double> {
        for (tau in TAU_MIN_SAMPLES..TAU_MAX_SAMPLES) {
            if (cmnd[tau] < 0.20) {
                var t = tau
                while (t + 1 <= TAU_MAX_SAMPLES && cmnd[t + 1] < cmnd[t]) t++
                return t to cmnd[t]
            }
        }
        var minTau = TAU_MIN_SAMPLES
        var minVal = cmnd[TAU_MIN_SAMPLES]
        for (tau in (TAU_MIN_SAMPLES + 1)..TAU_MAX_SAMPLES) {
            if (cmnd[tau] < minVal) {
                minVal = cmnd[tau]
                minTau = tau
            }
        }
        return (if (minVal < 0.25) minTau else -1) to minVal
    }

    private fun medianOfSorted(sorted: List<Double>): Double {
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else 0.5 * (sorted[mid - 1] + sorted[mid])
    }

    private fun buildSemitoneCurve(
        f0s: Array<Double?>,
        medianF0: Double,
    ): Pair<List<Double?>, List<Double>> {
        val invLn2 = 1.0 / ln(2.0)
        val curve = ArrayList<Double?>(f0s.size)
        val semis = ArrayList<Double>(f0s.size)
        for (f0 in f0s) {
            if (f0 != null) {
                val st = 12.0 * ln(f0 / medianF0) * invLn2
                curve.add(st)
                semis.add(st)
            } else {
                curve.add(null)
            }
        }
        return curve to semis
    }

    private fun classifyContour(semis: List<Double>): ContourMetrics {
        val m = semis.size
        var slope = 0.0
        if (m >= 3) {
            val denomX = (m - 1).toDouble()
            val ym = semis.sum() / m.toDouble()
            var num = 0.0
            var den = 0.0
            for (k in 0 until m) {
                val dx = k.toDouble() / denomX - 0.5
                num += dx * (semis[k] - ym)
                den += dx * dx
            }
            if (den > 1e-12) slope = num / den
        }
        val minSemi = semis.min()
        val range = semis.max() - minSemi
        val q = max(1, m / 4)
        val startV = semis.take(q).sum() / q.toDouble()
        val endV = semis.takeLast(q).sum() / q.toDouble()
        val midStart = m / 5
        val midEnd = max(midStart + 1, (4 * m) / 5)
        val minMid = semis.subList(midStart, midEnd).min()
        val minIdxPos = semis.indexOf(minSemi).toDouble() / max(m - 1, 1).toDouble()

        val kind =
            when {
                range < 2.2 && abs(slope) < 2.0 -> ContourKind.FLAT
                (startV - minMid) > 1.2 && (endV - minMid) > 1.2 && minIdxPos in 0.2..0.85 ->
                    ContourKind.DIPPING
                slope > 1.8 -> ContourKind.RISING
                slope < -2.0 -> ContourKind.FALLING
                else -> ContourKind.FLAT
            }
        return ContourMetrics(slopeSemitones = slope, rangeSemitones = range, kind = kind)
    }
}
