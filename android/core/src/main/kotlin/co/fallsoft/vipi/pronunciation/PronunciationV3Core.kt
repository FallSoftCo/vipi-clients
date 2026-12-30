package co.fallsoft.vipi.pronunciation

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Clean-room v3 pronunciation core:
 * 1. Exact 87-dim `Head-C` forced-alignment feature builder matching `train_head_c_scorer_v3.py`.
 * 2. `Head-D` monotonic DTW trajectory comparator for direct learner-vs-native voice comparison.
 * 3. Calm, non-judgmental Vipi Coach feedback composer (zero percentages, zero numeric grades, zero
 *    red X's; highlights at most one highest-impact syllable/tone to polish).
 *
 * Strictly offline (`$0` server cost) and never consumes `100/24h` immersion quota.
 */
object PronunciationV3Core {
    const val HEAD_C_FEATURE_DIM: Int = 87
    const val HEAD_D_EMBED_DIM: Int = 64
    const val CONSUMES_IMMERSION_QUOTA: Boolean = false
    const val DUAL_HEAD_V3_MODEL_SHA256: String =
        "7959c75a9e983c9f83b8c39586bcd6b0cca17c709e76a03fe2eff11039784462"
    const val HEAD_C_V3_MODEL_SHA256: String =
        "7fa0feb1519db9232d9c48ed94444ddda3a5cdb891cc8e57101ef47d69272877"
    const val HEAD_C_V3_BYTES: Long = 2_013_196L
    const val DUAL_HEAD_V3_BYTES: Long = 43_702_819L
    const val RAW_GOP_THRESHOLD_5PCT_FRR: Double = -5.1345

    data class AlignedHeadCPhone(
        val primaryTokenId: Int,
        val heardTokenId: Int,
        val startFrame: Int,
        val endFrame: Int,
        val durationFrames: Double,
        val rawGopPeakLp: Double,
        val meanPitchSemitones: Double,
        val peakCreakProb: Double,
        val peakBreathyProb: Double,
    )

    data class HeadCFeatureBatch(
        val features: Array<FloatArray>,
        val phoneIds: LongArray,
        val phones: List<AlignedHeadCPhone>,
    )

    data class HeadCScores(
        val phoneAccuracy: DoubleArray,
        val phoneMispLogit: DoubleArray,
        val sentenceAccuracy: Double,
        val sentenceCompleteness: Double,
        val sentenceFluency: Double,
        val sentenceProsodic: Double,
        val sentenceTotal: Double,
    )

    data class HeadDTrajectoryComparison(
        val similarity: Double,
        val perReferenceSimilarity: DoubleArray,
        val weakestReferenceIndex: Int,
    )

    enum class CoachTone {
        CLEAR,
        POLISH_ONE,
        RETRY_QUIET,
    }

    enum class WordVisualStatus {
        CLEAR,
        POLISH,
        NEUTRAL,
    }

    enum class ArticulatoryTipKind {
        CLEAR_NATIVE_EAR,
        NATURAL_RHYTHM,
        SOUND_CONTRAST,
        GLOTTAL_CREAK_ADD,
        GLOTTAL_CREAK_SOFTEN,
        TONE_CONTOUR,
        LENGTH_HOLD,
        SPEAK_CLOSER,
    }

    data class WordFeedback(
        val wordIndex: Int,
        val text: String,
        val status: WordVisualStatus,
    )

    data class CoachFeedback(
        val tone: CoachTone,
        val tipKind: ArticulatoryTipKind,
        val focusWordIndex: Int?,
        val focusWordText: String?,
        val expectedIpa: String?,
        val heardIpa: String?,
        val wordStatuses: List<WordFeedback>,
        val consumesImmersionQuota: Boolean = CONSUMES_IMMERSION_QUOTA,
    )

    private class FrameStats(
        val entropy: DoubleArray,
        val nonBlkMaxLp: DoubleArray,
        val fullArgmax: IntArray,
    )

    private class ProsodyChannels(
        val pitchSt: DoubleArray,
        val slopeSt: DoubleArray,
        val creakP: DoubleArray,
        val breathyP: DoubleArray,
        val voiceP: DoubleArray,
        val activeVoicedFrames: Int,
    )

    private class PhoneSpans(
        val starts: IntArray,
        val ends: IntArray,
        val durs: DoubleArray,
        val medianDur: Double,
    )

    private class FeatureContext(
        val logProbs: Array<DoubleArray>,
        val phoneEmit: Array<DoubleArray>,
        val frameStats: FrameStats,
        val prosody: ProsodyChannels,
        val clipEmbed: Array<DoubleArray>,
        val xRms: DoubleArray,
        val spans: PhoneSpans,
        val speechRate: Double,
        val vocabSize: Int,
    )

    /**
     * Exact port of `ctc_align_rich` from `train_head_c_scorer_v3.py`, building `[L, 87]` float32
     * features for `vipi-pron-scorer-headc-v3.int8.onnx`.
     */
    fun buildHeadCFeatures(
        logProbs: Array<DoubleArray>,
        prosody: Array<DoubleArray>,
        clipEmbed: Array<DoubleArray>,
        xRms: DoubleArray,
        targetGroups: List<IntArray>,
        wordInitialFlags: BooleanArray,
    ): HeadCFeatureBatch {
        val tCount = logProbs.size
        val lCount = targetGroups.size
        if (tCount == 0 || lCount == 0) {
            return HeadCFeatureBatch(emptyArray(), LongArray(0), emptyList())
        }
        val vocabSize = logProbs[0].size
        require(vocabSize >= 2) { "logProbs vocab must be >= 2" }

        val phoneEmit = computePhoneEmissions(logProbs, targetGroups, vocabSize)
        val path = runCtcViterbiPath(logProbs, phoneEmit, targetGroups)
        val frameStats = computeFrameStats(logProbs, vocabSize)
        val prosChannels = decodeProsodyChannels(prosody)
        val spans = collectPhoneSpans(path, tCount, lCount)
        val activeSec = max(0.2, prosChannels.activeVoicedFrames.toDouble() * 0.02)
        val ctx =
            FeatureContext(
                logProbs = logProbs,
                phoneEmit = phoneEmit,
                frameStats = frameStats,
                prosody = prosChannels,
                clipEmbed = clipEmbed,
                xRms = xRms,
                spans = spans,
                speechRate = lCount.toDouble() / activeSec,
                vocabSize = vocabSize,
            )

        val feats = Array(lCount) { FloatArray(HEAD_C_FEATURE_DIM) }
        val phoneIds = LongArray(lCount)
        val aligned = ArrayList<AlignedHeadCPhone>(lCount)
        for (i in 0 until lCount) {
            val wordInit = i < wordInitialFlags.size && wordInitialFlags[i]
            phoneIds[i] = targetGroups[i][0].toLong()
            aligned.add(populatePhoneRow(ctx, i, targetGroups[i], lCount, wordInit, feats[i]))
        }
        return HeadCFeatureBatch(feats, phoneIds, aligned)
    }

    private fun computePhoneEmissions(
        logProbs: Array<DoubleArray>,
        targetGroups: List<IntArray>,
        vocabSize: Int,
    ): Array<DoubleArray> {
        val tCount = logProbs.size
        val lCount = targetGroups.size
        val emit = Array(tCount) { DoubleArray(lCount) }
        for (i in 0 until lCount) {
            val grp = targetGroups[i]
            if (grp.size == 1) {
                val tid = grp[0].coerceIn(0, vocabSize - 1)
                for (t in 0 until tCount) emit[t][i] = logProbs[t][tid]
            } else {
                for (t in 0 until tCount) emit[t][i] = logSumExpGroup(logProbs[t], grp, vocabSize)
            }
        }
        return emit
    }

    private fun logSumExpGroup(row: DoubleArray, grp: IntArray, vocabSize: Int): Double {
        var mx = Double.NEGATIVE_INFINITY
        for (rawId in grp) {
            val v = row[rawId.coerceIn(0, vocabSize - 1)]
            if (v > mx) mx = v
        }
        var sumExp = 0.0
        for (rawId in grp) sumExp += exp(row[rawId.coerceIn(0, vocabSize - 1)] - mx)
        return mx + ln(sumExp)
    }

    private fun runCtcViterbiPath(
        logProbs: Array<DoubleArray>,
        phoneEmit: Array<DoubleArray>,
        targetGroups: List<IntArray>,
    ): IntArray {
        val tCount = logProbs.size
        val lCount = targetGroups.size
        val stateCount = 2 * lCount + 1
        val negInf = -1e18
        val dp = Array(tCount) { DoubleArray(stateCount) { negInf } }
        val bp = Array(tCount) { IntArray(stateCount) }
        dp[0][0] = logProbs[0][0]
        if (stateCount > 1) dp[0][1] = phoneEmit[0][0]

        val canSkip = BooleanArray(lCount)
        for (i in 1 until lCount) {
            val prevSet = targetGroups[i - 1].toSet()
            canSkip[i] = targetGroups[i].none { it in prevSet }
        }
        for (t in 1 until tCount) {
            stepViterbiFrame(dp[t - 1], dp[t], bp[t], logProbs[t][0], phoneEmit[t], canSkip)
        }
        var cur =
            if (dp[tCount - 1][stateCount - 1] >= dp[tCount - 1][stateCount - 2]) stateCount - 1
            else stateCount - 2
        val path = IntArray(tCount)
        for (t in tCount - 1 downTo 0) {
            path[t] = cur
            cur = bp[t][cur]
        }
        return path
    }

    private fun stepViterbiFrame(
        prev: DoubleArray,
        cur: DoubleArray,
        bp: IntArray,
        blkEmit: Double,
        emitRow: DoubleArray,
        canSkip: BooleanArray,
    ) {
        val stateCount = cur.size
        val negInf = -1e18
        var s = 0
        while (s < stateCount) {
            val cand0 = prev[s]
            val cand1 = if (s > 0) prev[s - 1] else negInf
            val fromPrev = cand1 > cand0
            cur[s] = (if (fromPrev) cand1 else cand0) + blkEmit
            bp[s] = if (fromPrev) s - 1 else s
            s += 2
        }
        for (i in emitRow.indices) {
            val st = 2 * i + 1
            var bestVal = prev[st]
            var bestSrc = st
            if (prev[st - 1] > bestVal) {
                bestVal = prev[st - 1]
                bestSrc = st - 1
            }
            if (i > 0 && canSkip[i] && prev[st - 2] > bestVal) {
                bestVal = prev[st - 2]
                bestSrc = st - 2
            }
            cur[st] = bestVal + emitRow[i]
            bp[st] = bestSrc
        }
    }

    private fun computeFrameStats(logProbs: Array<DoubleArray>, vocabSize: Int): FrameStats {
        val tCount = logProbs.size
        val entropy = DoubleArray(tCount)
        val nonBlkMaxLp = DoubleArray(tCount)
        val fullArgmax = IntArray(tCount)
        for (t in 0 until tCount) {
            var ent = 0.0
            var nbMax = Double.NEGATIVE_INFINITY
            var bestV = 0
            var bestLp = logProbs[t][0]
            for (v in 0 until vocabSize) {
                val raw = logProbs[t][v]
                if (raw > bestLp) {
                    bestLp = raw
                    bestV = v
                }
                if (v >= 1 && raw > nbMax) nbMax = raw
                val clamped = raw.coerceIn(-30.0, 0.0)
                ent -= exp(clamped) * clamped
            }
            entropy[t] = ent
            nonBlkMaxLp[t] = nbMax
            fullArgmax[t] = bestV
        }
        return FrameStats(entropy, nonBlkMaxLp, fullArgmax)
    }

    private fun decodeProsodyChannels(prosody: Array<DoubleArray>): ProsodyChannels {
        val tCount = prosody.size
        val pitchSt = DoubleArray(tCount)
        val slopeSt = DoubleArray(tCount)
        val creakP = DoubleArray(tCount)
        val breathyP = DoubleArray(tCount)
        val voiceP = DoubleArray(tCount)
        var activeVoiced = 0
        for (t in 0 until tCount) {
            val pr = prosody[t]
            pitchSt[t] = pr[0] * 12.0
            slopeSt[t] = pr[1] * 6.0
            val pMax = max(pr[2], max(pr[3], pr[4]))
            val e0 = exp(pr[2] - pMax)
            val e1 = exp(pr[3] - pMax)
            val e2 = exp(pr[4] - pMax)
            val denom = e0 + e1 + e2
            creakP[t] = e1 / denom
            breathyP[t] = e2 / denom
            val vp = 1.0 / (1.0 + exp(-pr[5].coerceIn(-20.0, 20.0)))
            voiceP[t] = vp
            if (vp > 0.3) activeVoiced += 1
        }
        return ProsodyChannels(pitchSt, slopeSt, creakP, breathyP, voiceP, activeVoiced)
    }

    private fun collectPhoneSpans(path: IntArray, tCount: Int, lCount: Int): PhoneSpans {
        val starts = IntArray(lCount)
        val ends = IntArray(lCount)
        val durs = DoubleArray(lCount)
        val posDurs = ArrayList<Double>(lCount)
        for (i in 0 until lCount) {
            val st = 2 * i + 1
            var first = -1
            var last = -1
            var count = 0
            for (t in 0 until tCount) {
                if (path[t] == st) {
                    if (first < 0) first = t
                    last = t
                    count += 1
                }
            }
            if (count == 0) {
                val approx =
                    (((i + 0.5) * tCount.toDouble()) / max(lCount, 1).toDouble())
                        .roundToInt()
                        .coerceIn(0, tCount - 1)
                starts[i] = approx
                ends[i] = approx
            } else {
                starts[i] = first
                ends[i] = last
                durs[i] = count.toDouble()
                posDurs.add(count.toDouble())
            }
        }
        return PhoneSpans(starts, ends, durs, medianOrOne(posDurs))
    }

    private class SpanAcousticMetrics(
        val gopPeakLp: Double,
        val gopMeanLp: Double,
        val gopPeakMargin: Double,
        val gopMeanMargin: Double,
        val gopFullMargin: Double,
        val entMean: Double,
        val blkRatio: Double,
        val heardId: Int,
        val isMatch: Double,
    )

    private fun computeSpanAcoustics(
        ctx: FeatureContext,
        i: Int,
        grpSet: Set<Int>,
        s: Int,
        e: Int,
        hasDur: Boolean,
    ): SpanAcousticMetrics {
        val spanLen = (e - s + 1).toDouble()
        var gopPeak = Double.NEGATIVE_INFINITY
        var gopSum = 0.0
        var marginPeak = Double.NEGATIVE_INFINITY
        var marginSum = 0.0
        var fullMarginPeak = Double.NEGATIVE_INFINITY
        var entSum = 0.0
        var blkCount = 0
        val nbSums = DoubleArray(ctx.vocabSize - 1)
        for (t in s..e) {
            val lp = ctx.phoneEmit[t][i]
            gopPeak = max(gopPeak, lp)
            gopSum += lp
            val mNb = lp - ctx.frameStats.nonBlkMaxLp[t]
            marginPeak = max(marginPeak, mNb)
            marginSum += mNb
            var bestOther = Double.NEGATIVE_INFINITY
            for (v in 0 until ctx.vocabSize) {
                if (v !in grpSet) bestOther = max(bestOther, ctx.logProbs[t][v])
            }
            fullMarginPeak = max(fullMarginPeak, lp - bestOther)
            entSum += ctx.frameStats.entropy[t]
            if (ctx.frameStats.fullArgmax[t] == 0) blkCount += 1
            for (v in 1 until ctx.vocabSize) nbSums[v - 1] += ctx.logProbs[t][v]
        }
        var bestNbIdx = 0
        for (k in 1 until nbSums.size) {
            if (nbSums[k] > nbSums[bestNbIdx]) bestNbIdx = k
        }
        val heardId = bestNbIdx + 1
        return SpanAcousticMetrics(
            gopPeakLp = if (hasDur) gopPeak else -12.0,
            gopMeanLp = if (hasDur) gopSum / spanLen else -12.0,
            gopPeakMargin = if (hasDur) marginPeak else -12.0,
            gopMeanMargin = if (hasDur) marginSum / spanLen else -12.0,
            gopFullMargin = if (hasDur) fullMarginPeak else -12.0,
            entMean = entSum / spanLen,
            blkRatio = blkCount.toDouble() / spanLen,
            heardId = heardId,
            isMatch = if (heardId in grpSet) 1.0 else 0.0,
        )
    }

    private fun populatePhoneRow(
        ctx: FeatureContext,
        i: Int,
        grp: IntArray,
        lCount: Int,
        wordInitial: Boolean,
        out: FloatArray,
    ): AlignedHeadCPhone {
        val tCount = ctx.logProbs.size
        val s = ctx.spans.starts[i]
        val e = ctx.spans.ends[i]
        val sCtx = max(0, s - 1)
        val eCtx = min(tCount - 1, e + 1)
        val ac = computeSpanAcoustics(ctx, i, grp.toSet(), s, e, ctx.spans.durs[i] > 0.0)
        val gapBefore =
            if (i > 0) max(0, s - ctx.spans.ends[i - 1] - 1).toDouble() else s.toDouble()
        val gapAfter =
            if (i < lCount - 1) max(0, ctx.spans.starts[i + 1] - e - 1).toDouble()
            else (tCount - 1 - e).toDouble()

        val ctxLen = (eCtx - sCtx + 1).toDouble()
        var pitchSum = 0.0
        var slopeSum = 0.0
        var voiceSum = 0.0
        var maxCreak = 0.0
        var maxBreathy = 0.0
        for (t in sCtx..eCtx) {
            pitchSum += ctx.prosody.pitchSt[t]
            slopeSum += ctx.prosody.slopeSt[t]
            voiceSum += ctx.prosody.voiceP[t]
            maxCreak = max(maxCreak, ctx.prosody.creakP[t])
            maxBreathy = max(maxBreathy, ctx.prosody.breathyP[t])
        }
        val pitchMean = pitchSum / ctxLen
        var pitchVar = 0.0
        for (t in sCtx..eCtx) {
            val d = ctx.prosody.pitchSt[t] - pitchMean
            pitchVar += d * d
        }
        val rmsMean = spanRmsMean(ctx.xRms, sCtx, eCtx)

        out[0] = max(ac.gopPeakLp, -15.0).toFloat()
        out[1] = max(ac.gopMeanLp, -15.0).toFloat()
        out[2] = max(ac.gopPeakMargin, -15.0).toFloat()
        out[3] = max(ac.gopMeanMargin, -15.0).toFloat()
        out[4] = ac.gopFullMargin.coerceIn(-15.0, 15.0).toFloat()
        out[5] = exp(max(ac.gopPeakLp, -20.0)).toFloat()
        out[6] = ac.entMean.toFloat()
        out[7] = ac.blkRatio.toFloat()
        out[8] = ac.isMatch.toFloat()
        out[9] = ln1p(ctx.spans.durs[i]).toFloat()
        out[10] = (ctx.spans.durs[i] / max(ctx.spans.medianDur, 1.0)).coerceIn(0.0, 5.0).toFloat()
        out[11] = ln1p(gapBefore).toFloat()
        out[12] = ln1p(gapAfter).toFloat()
        out[13] = (ctx.speechRate / 15.0).coerceIn(0.0, 3.0).toFloat()
        out[14] = (i.toDouble() / max(lCount - 1, 1).toDouble()).toFloat()
        out[15] = if (wordInitial) 1.0f else 0.0f
        out[16] = (pitchMean / 12.0).toFloat()
        out[17] = ((slopeSum / ctxLen) / 6.0).toFloat()
        out[18] = (sqrt(pitchVar / ctxLen) / 12.0).toFloat()
        out[19] = (voiceSum / ctxLen).toFloat()
        out[20] = maxCreak.toFloat()
        out[21] = maxBreathy.toFloat()
        out[22] = rmsMean.coerceIn(-3.0, 3.0).toFloat()
        writeSpanEmbeddingMean(ctx.clipEmbed, sCtx, eCtx, out)

        return AlignedHeadCPhone(
            primaryTokenId = grp[0],
            heardTokenId = ac.heardId,
            startFrame = s,
            endFrame = e,
            durationFrames = ctx.spans.durs[i],
            rawGopPeakLp = ac.gopPeakLp,
            meanPitchSemitones = pitchMean,
            peakCreakProb = maxCreak,
            peakBreathyProb = maxBreathy,
        )
    }

    private fun spanRmsMean(xRms: DoubleArray, sCtx: Int, eCtx: Int): Double {
        if (xRms.isEmpty()) return 0.0
        val rmsS = min(xRms.size - 1, sCtx * 2)
        val rmsE = max(rmsS + 1, min(xRms.size, (eCtx + 1) * 2))
        var rSum = 0.0
        for (r in rmsS until rmsE) rSum += xRms[r]
        return rSum / (rmsE - rmsS).toDouble()
    }

    private fun writeSpanEmbeddingMean(
        clipEmbed: Array<DoubleArray>,
        sCtx: Int,
        eCtx: Int,
        out: FloatArray,
    ) {
        if (clipEmbed.isEmpty()) return
        val embDim = min(HEAD_D_EMBED_DIM, clipEmbed[0].size)
        val ctxLen = (eCtx - sCtx + 1).toDouble()
        val mean = DoubleArray(embDim)
        for (t in sCtx..eCtx) {
            val row = clipEmbed[t]
            for (d in 0 until embDim) mean[d] += row[d]
        }
        var normSq = 0.0
        for (d in 0 until embDim) {
            mean[d] /= ctxLen
            normSq += mean[d] * mean[d]
        }
        val norm = sqrt(normSq) + 1e-8
        for (d in 0 until embDim) out[23 + d] = (mean[d] / norm).toFloat()
    }

    /**
     * Compares learner and native-clip `Head-D` L2-normalized embedding sequences via monotonic
     * cosine-distance DTW, returning overall `[0, 1]` similarity and the weakest reference index.
     */
    fun compareTrajectoryEmbeddings(
        learner: Array<DoubleArray>,
        reference: Array<DoubleArray>,
    ): HeadDTrajectoryComparison {
        val n = learner.size
        val m = reference.size
        if (n == 0 || m == 0) return HeadDTrajectoryComparison(0.0, DoubleArray(0), -1)
        val simMat =
            Array(n) { i -> DoubleArray(m) { j -> cosineSimilarity(learner[i], reference[j]) } }
        val bp = buildTrajectoryBackpointers(simMat, n, m)
        return backtrackTrajectory(simMat, bp, n, m)
    }

    private fun buildTrajectoryBackpointers(
        simMat: Array<DoubleArray>,
        n: Int,
        m: Int,
    ): Array<IntArray> {
        val inf = 1e18
        val dp = Array(n) { DoubleArray(m) { inf } }
        val bp = Array(n) { IntArray(m) }
        dp[0][0] = 1.0 - simMat[0][0]
        for (i in 0 until n) {
            for (j in 0 until m) {
                if (i == 0 && j == 0) continue
                val (prevCost, dir) = bestTrajectoryPrev(dp, i, j, inf)
                dp[i][j] = prevCost + (1.0 - simMat[i][j])
                bp[i][j] = dir
            }
        }
        return bp
    }

    private fun bestTrajectoryPrev(
        dp: Array<DoubleArray>,
        i: Int,
        j: Int,
        inf: Double,
    ): Pair<Double, Int> {
        var best = inf
        var dir = 0
        if (i > 0 && j > 0 && dp[i - 1][j - 1] < best) {
            best = dp[i - 1][j - 1]
            dir = 0
        }
        if (i > 0 && dp[i - 1][j] < best) {
            best = dp[i - 1][j]
            dir = 1
        }
        if (j > 0 && dp[i][j - 1] < best) {
            best = dp[i][j - 1]
            dir = 2
        }
        return best to dir
    }

    private fun backtrackTrajectory(
        simMat: Array<DoubleArray>,
        bp: Array<IntArray>,
        n: Int,
        m: Int,
    ): HeadDTrajectoryComparison {
        val refSum = DoubleArray(m)
        val refCnt = IntArray(m)
        var i = n - 1
        var j = m - 1
        var pathLen = 0
        var pathSimSum = 0.0
        while (true) {
            val s = simMat[i][j]
            refSum[j] += s
            refCnt[j] += 1
            pathSimSum += s
            pathLen += 1
            if (i == 0 && j == 0) break
            when (bp[i][j]) {
                0 -> {
                    i -= 1
                    j -= 1
                }
                1 -> i -= 1
                else -> j -= 1
            }
        }
        val perRef =
            DoubleArray(m) { idx ->
                if (refCnt[idx] > 0) ((refSum[idx] / refCnt[idx]) + 1.0) * 0.5 else 0.0
            }
        var weakIdx = 0
        for (idx in 1 until m) {
            if (perRef[idx] < perRef[weakIdx]) weakIdx = idx
        }
        val avgCos = if (pathLen > 0) pathSimSum / pathLen.toDouble() else 0.0
        return HeadDTrajectoryComparison(((avgCos + 1.0) * 0.5).coerceIn(0.0, 1.0), perRef, weakIdx)
    }

    /**
     * Composes calm, Vipi-voice guidance from Head-C + Head-B + optional Head-D signals: never
     * emits percentages or numeric scores; highlights at most ONE word to polish.
     */
    fun composeFeedback(
        words: List<String>,
        phoneToWordIndex: IntArray,
        expectedIpaByPhone: List<String>,
        heardIpaByPhone: List<String>,
        headCScores: HeadCScores?,
        rawGops: DoubleArray,
        meanVoicedProb: Double,
        expectedGlottalCreak: Boolean = false,
        learnerPeakCreakProb: Double = 0.0,
        pitchContourMismatch: Boolean = false,
        durationRatioMismatch: Boolean = false,
    ): CoachFeedback {
        if (words.isEmpty() || meanVoicedProb < 0.12) {
            return CoachFeedback(
                tone = CoachTone.RETRY_QUIET,
                tipKind = ArticulatoryTipKind.SPEAK_CLOSER,
                focusWordIndex = null,
                focusWordText = null,
                expectedIpa = null,
                heardIpa = null,
                wordStatuses =
                    words.mapIndexed { idx, w -> WordFeedback(idx, w, WordVisualStatus.NEUTRAL) },
            )
        }

        val (worstPhoneIdx, worstRisk) =
            findWorstPhoneRisk(phoneToWordIndex.size, rawGops, headCScores)
        val phoneNeedsPolish = worstPhoneIdx >= 0 && worstRisk >= 0.34
        val creakMissing = expectedGlottalCreak && learnerPeakCreakProb < 0.22
        if (!phoneNeedsPolish && !creakMissing && !pitchContourMismatch && !durationRatioMismatch) {
            val tip =
                if (headCScores != null && headCScores.sentenceFluency >= 8.2) {
                    ArticulatoryTipKind.CLEAR_NATIVE_EAR
                } else ArticulatoryTipKind.NATURAL_RHYTHM
            return CoachFeedback(
                tone = CoachTone.CLEAR,
                tipKind = tip,
                focusWordIndex = null,
                focusWordText = null,
                expectedIpa = null,
                heardIpa = null,
                wordStatuses =
                    words.mapIndexed { idx, w -> WordFeedback(idx, w, WordVisualStatus.CLEAR) },
            )
        }

        val focusWord =
            if (worstPhoneIdx in phoneToWordIndex.indices) {
                phoneToWordIndex[worstPhoneIdx].coerceIn(0, words.lastIndex)
            } else 0
        val tipKind =
            pickPolishTipKind(
                creakMissing,
                phoneNeedsPolish,
                pitchContourMismatch,
                durationRatioMismatch,
            )
        return CoachFeedback(
            tone = CoachTone.POLISH_ONE,
            tipKind = tipKind,
            focusWordIndex = focusWord,
            focusWordText = words[focusWord],
            expectedIpa = expectedIpaByPhone.getOrNull(worstPhoneIdx),
            heardIpa = heardIpaByPhone.getOrNull(worstPhoneIdx),
            wordStatuses =
                words.mapIndexed { idx, w ->
                    WordFeedback(
                        idx,
                        w,
                        if (idx == focusWord) WordVisualStatus.POLISH else WordVisualStatus.CLEAR,
                    )
                },
        )
    }

    private fun findWorstPhoneRisk(
        mappedCount: Int,
        rawGops: DoubleArray,
        headCScores: HeadCScores?,
    ): Pair<Int, Double> {
        val phoneCount = min(mappedCount, rawGops.size)
        var worstIdx = -1
        var worstRisk = 0.0
        for (p in 0 until phoneCount) {
            val risk = phoneRiskAt(p, rawGops[p], headCScores)
            if (risk > worstRisk) {
                worstRisk = risk
                worstIdx = p
            }
        }
        return worstIdx to worstRisk
    }

    private fun phoneRiskAt(p: Int, rawGop: Double, headCScores: HeadCScores?): Double {
        if (
            headCScores != null &&
                p < headCScores.phoneMispLogit.size &&
                p < headCScores.phoneAccuracy.size
        ) {
            val mispProb = 1.0 / (1.0 + exp(-headCScores.phoneMispLogit[p].coerceIn(-20.0, 20.0)))
            val accDeficit = ((2.0 - headCScores.phoneAccuracy[p]) / 2.0).coerceIn(0.0, 1.0)
            return max(mispProb, accDeficit * 0.9)
        }
        if (rawGop < RAW_GOP_THRESHOLD_5PCT_FRR) {
            return ((RAW_GOP_THRESHOLD_5PCT_FRR - rawGop) / 6.0).coerceIn(0.35, 1.0)
        }
        return 0.0
    }

    private fun pickPolishTipKind(
        creakMissing: Boolean,
        phoneNeedsPolish: Boolean,
        pitchMismatch: Boolean,
        durationMismatch: Boolean,
    ): ArticulatoryTipKind =
        when {
            creakMissing -> ArticulatoryTipKind.GLOTTAL_CREAK_ADD
            pitchMismatch && !phoneNeedsPolish -> ArticulatoryTipKind.TONE_CONTOUR
            durationMismatch && !phoneNeedsPolish -> ArticulatoryTipKind.LENGTH_HOLD
            else -> ArticulatoryTipKind.SOUND_CONTRAST
        }

    private fun cosineSimilarity(a: DoubleArray, b: DoubleArray): Double {
        val len = min(a.size, b.size)
        if (len == 0) return 0.0
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (k in 0 until len) {
            dot += a[k] * b[k]
            na += a[k] * a[k]
            nb += b[k] * b[k]
        }
        val denom = sqrt(na) * sqrt(nb)
        return if (denom <= 1e-12) 0.0 else (dot / denom).coerceIn(-1.0, 1.0)
    }

    private fun medianOrOne(values: List<Double>): Double {
        if (values.isEmpty()) return 1.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) * 0.5
    }
}
