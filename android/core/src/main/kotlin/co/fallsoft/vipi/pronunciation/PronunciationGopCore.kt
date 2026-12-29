package co.fallsoft.vipi.pronunciation

import kotlin.math.max
import kotlin.math.min

/**
 * Pure cross-platform Wave 3 Clean-Room Dual-Head Pronunciation GOP alignment, native-clip
 * calibration, and boss-language suprasegmental fusion engine (`$0` server cost, strictly
 * offline/RAM-only, zero `100/24h` immersion quota cost).
 *
 * Mirrored 1:1 with Swift `VipiCore.PronunciationGopCore` and verified against canonical golden
 * vectors in `qa/protocol/pronunciation-gop-vectors-v1.json`.
 */
object PronunciationGopCore {
    const val DEFAULT_FRAME_MS: Double = 20.0
    const val MISSING_PHONE_LOG_PROB: Double = -12.0
    const val SEGMENT_MISMATCH_DELTA_THRESHOLD: Double = -3.2
    const val PITCH_MISMATCH_SEMI_THRESHOLD: Double = 2.4
    const val CREAKY_EXPECTED_MIN_PROB: Double = 0.30
    const val BREATHY_EXPECTED_MIN_PROB: Double = 0.30
    const val MIN_RELATIVE_DURATION_RATIO: Double = 0.65
    const val MAX_RELATIVE_DURATION_RATIO: Double = 1.55
    const val CONSUMES_IMMERSION_QUOTA: Boolean = false

    enum class PhoneVerdict(val wire: String) {
        CLEAR("clear"),
        CHECK_SEGMENT("check_segment"),
        CHECK_TONE("check_tone"),
        CHECK_PHONATION("check_phonation"),
        CHECK_LENGTH("check_length"),
    }

    data class AlignedPhoneScore(
        val targetId: Int,
        val startFrame: Int,
        val endFrame: Int,
        val durationMs: Double,
        val gopLogProb: Double,
        val heardId: Int,
    )

    data class DualHeadFusionInput(
        val rawGop: Double,
        val nativeRefGop: Double,
        val pitchMaeSemi: Double,
        val expectedCreaky: Boolean,
        val learnerCreakyProb: Double,
        val expectedBreathy: Boolean,
        val learnerBreathyProb: Double,
        val relativeDurationRatio: Double,
        val toneSensitive: Boolean,
        val lengthSensitive: Boolean,
    )

    /**
     * Exact CTC Viterbi forced alignment returning peak `log P(target|x_t)` (including `<blk>`
     * competition) over `±1`-padded phone spans and strict-span non-blank substitution [heardId].
     */
    fun alignAndScoreGop(
        logProbs: Array<DoubleArray>,
        targetIds: IntArray,
        blankId: Int = 0,
        frameMs: Double = DEFAULT_FRAME_MS,
    ): List<AlignedPhoneScore> {
        val tCount = logProbs.size
        val lCount = targetIds.size
        if (tCount == 0 || lCount == 0) return emptyList()
        val vocab = logProbs[0].size
        if (vocab <= blankId) return emptyList()

        val sCount = 2 * lCount + 1
        val negInf = -1e18
        val dp = Array(tCount) { DoubleArray(sCount) { negInf } }
        val bp = Array(tCount) { IntArray(sCount) }

        dp[0][0] = logProbs[0][blankId]
        dp[0][1] = logProbs[0][targetIds[0]]

        for (t in 1 until tCount) {
            stepViterbiFrame(t, logProbs[t], targetIds, blankId, negInf, dp, bp)
        }
        val path = backtrackPath(dp, bp, tCount, sCount)
        return scoreAlignedSpans(path, logProbs, targetIds, blankId, frameMs, negInf)
    }

    /** Cross-speaker native-clip calibrated GOP delta (`rawGop - nativeRefGop`). */
    fun calibratedGopDelta(rawGop: Double, nativeRefGop: Double): Double = rawGop - nativeRefGop

    /** Fuses Head-A segmental GOP with Head-B pitch/creak/breathy and rate-normalized length. */
    fun fuseDualHeadPhoneFeedback(input: DualHeadFusionInput): PhoneVerdict {
        val delta = calibratedGopDelta(input.rawGop, input.nativeRefGop)
        if (delta < SEGMENT_MISMATCH_DELTA_THRESHOLD) return PhoneVerdict.CHECK_SEGMENT
        if (input.expectedCreaky && input.learnerCreakyProb < CREAKY_EXPECTED_MIN_PROB) {
            return PhoneVerdict.CHECK_PHONATION
        }
        if (input.expectedBreathy && input.learnerBreathyProb < BREATHY_EXPECTED_MIN_PROB) {
            return PhoneVerdict.CHECK_PHONATION
        }
        if (input.toneSensitive && input.pitchMaeSemi > PITCH_MISMATCH_SEMI_THRESHOLD) {
            return PhoneVerdict.CHECK_TONE
        }
        if (
            input.lengthSensitive &&
                (input.relativeDurationRatio < MIN_RELATIVE_DURATION_RATIO ||
                    input.relativeDurationRatio > MAX_RELATIVE_DURATION_RATIO)
        ) {
            return PhoneVerdict.CHECK_LENGTH
        }
        return PhoneVerdict.CLEAR
    }

    private fun stepViterbiFrame(
        t: Int,
        frameLogProbs: DoubleArray,
        targetIds: IntArray,
        blankId: Int,
        negInf: Double,
        dp: Array<DoubleArray>,
        bp: Array<IntArray>,
    ) {
        val prev = dp[t - 1]
        val sCount = prev.size
        var s = 0
        while (s < sCount) {
            val c0 = prev[s]
            val c1 = if (s > 0) prev[s - 1] else negInf
            if (c1 > c0) {
                dp[t][s] = c1 + frameLogProbs[blankId]
                bp[t][s] = s - 1
            } else {
                dp[t][s] = c0 + frameLogProbs[blankId]
                bp[t][s] = s
            }
            s += 2
        }
        for (i in targetIds.indices) {
            val odd = 2 * i + 1
            var best = prev[odd]
            var src = odd
            if (prev[odd - 1] > best) {
                best = prev[odd - 1]
                src = odd - 1
            }
            if (i > 0 && targetIds[i] != targetIds[i - 1] && prev[odd - 2] > best) {
                best = prev[odd - 2]
                src = odd - 2
            }
            dp[t][odd] = best + frameLogProbs[targetIds[i]]
            bp[t][odd] = src
        }
    }

    private fun backtrackPath(
        dp: Array<DoubleArray>,
        bp: Array<IntArray>,
        tCount: Int,
        sCount: Int,
    ): IntArray {
        var cur =
            if (dp[tCount - 1][sCount - 1] >= dp[tCount - 1][sCount - 2]) sCount - 1 else sCount - 2
        val path = IntArray(tCount)
        for (t in tCount - 1 downTo 0) {
            path[t] = cur
            cur = bp[t][cur]
        }
        return path
    }

    private fun scoreAlignedSpans(
        path: IntArray,
        logProbs: Array<DoubleArray>,
        targetIds: IntArray,
        blankId: Int,
        frameMs: Double,
        negInf: Double,
    ): List<AlignedPhoneScore> {
        val tCount = logProbs.size
        val vocab = logProbs[0].size
        val out = ArrayList<AlignedPhoneScore>(targetIds.size)
        for (i in targetIds.indices) {
            val targetId = targetIds[i]
            val stateId = 2 * i + 1
            var first = -1
            var last = -1
            for (t in 0 until tCount) {
                if (path[t] == stateId) {
                    if (first < 0) first = t
                    last = t
                }
            }
            if (first >= 0) {
                val stPad = max(0, first - 1)
                val enPad = min(tCount - 1, last + 1)
                var peak = negInf
                for (t in stPad..enPad) {
                    if (logProbs[t][targetId] > peak) peak = logProbs[t][targetId]
                }
                var bestTok = targetId
                var bestLp = negInf
                for (t in first..last) {
                    for (v in 0 until vocab) {
                        if (v == blankId) continue
                        if (logProbs[t][v] > bestLp) {
                            bestLp = logProbs[t][v]
                            bestTok = v
                        }
                    }
                }
                out +=
                    AlignedPhoneScore(
                        targetId = targetId,
                        startFrame = first,
                        endFrame = last,
                        durationMs = (last - first + 1).toDouble() * frameMs,
                        gopLogProb = peak,
                        heardId = bestTok,
                    )
            } else {
                out +=
                    AlignedPhoneScore(
                        targetId = targetId,
                        startFrame = -1,
                        endFrame = -1,
                        durationMs = 0.0,
                        gopLogProb = MISSING_PHONE_LOG_PROB,
                        heardId = blankId,
                    )
            }
        }
        return out
    }
}
