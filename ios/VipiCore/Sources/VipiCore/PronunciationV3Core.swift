import Foundation

/// Clean-room v3 pronunciation core:
/// 1. Exact 87-dim `Head-C` forced-alignment feature builder matching `train_head_c_scorer_v3.py`.
/// 2. `Head-D` monotonic DTW trajectory comparator for direct learner-vs-native voice comparison.
/// 3. Calm, non-judgmental Vipi Coach feedback composer (zero percentages, zero numeric grades,
///    zero red X's; highlights at most one highest-impact syllable/tone to polish).
///
/// Strictly offline (`$0` server cost) and never consumes `100/24h` immersion quota.
public enum PronunciationV3Core {
    public static let headCFeatureDim: Int = 87
    public static let headDEmbedDim: Int = 64
    public static let consumesImmersionQuota: Bool = false
    public static let dualHeadV3ModelSha256: String =
        "7959c75a9e983c9f83b8c39586bcd6b0cca17c709e76a03fe2eff11039784462"
    public static let headCV3ModelSha256: String =
        "7fa0feb1519db9232d9c48ed94444ddda3a5cdb891cc8e57101ef47d69272877"
    public static let headCV3Bytes: Int64 = 2_013_196
    public static let dualHeadV3Bytes: Int64 = 43_702_819
    public static let rawGopThreshold5PctFrr: Double = -5.1345

    public struct AlignedHeadCPhone: Equatable, Sendable {
        public let primaryTokenID: Int
        public let heardTokenID: Int
        public let startFrame: Int
        public let endFrame: Int
        public let durationFrames: Double
        public let rawGopPeakLp: Double
        public let meanPitchSemitones: Double
        public let peakCreakProb: Double
        public let peakBreathyProb: Double
    }

    public struct HeadCFeatureBatch: Equatable, Sendable {
        public let features: [[Float]]
        public let phoneIDs: [Int64]
        public let phones: [AlignedHeadCPhone]
    }

    public struct HeadCScores: Equatable, Sendable {
        public let phoneAccuracy: [Double]
        public let phoneMispLogit: [Double]
        public let sentenceAccuracy: Double
        public let sentenceCompleteness: Double
        public let sentenceFluency: Double
        public let sentenceProsodic: Double
        public let sentenceTotal: Double

        public init(
            phoneAccuracy: [Double],
            phoneMispLogit: [Double],
            sentenceAccuracy: Double,
            sentenceCompleteness: Double,
            sentenceFluency: Double,
            sentenceProsodic: Double,
            sentenceTotal: Double
        ) {
            self.phoneAccuracy = phoneAccuracy
            self.phoneMispLogit = phoneMispLogit
            self.sentenceAccuracy = sentenceAccuracy
            self.sentenceCompleteness = sentenceCompleteness
            self.sentenceFluency = sentenceFluency
            self.sentenceProsodic = sentenceProsodic
            self.sentenceTotal = sentenceTotal
        }
    }

    public struct HeadDTrajectoryComparison: Equatable, Sendable {
        public let similarity: Double
        public let perReferenceSimilarity: [Double]
        public let weakestReferenceIndex: Int
    }

    public enum CoachTone: String, Equatable, Sendable {
        case clear
        case polishOne
        case retryQuiet
    }

    public enum WordVisualStatus: String, Equatable, Sendable {
        case clear
        case polish
        case neutral
    }

    public enum ArticulatoryTipKind: String, Equatable, Sendable {
        case clearNativeEar
        case naturalRhythm
        case soundContrast
        case glottalCreakAdd
        case glottalCreakSoften
        case toneContour
        case lengthHold
        case speakCloser
    }

    public struct WordFeedback: Equatable, Sendable {
        public let wordIndex: Int
        public let text: String
        public let status: WordVisualStatus

        public init(wordIndex: Int, text: String, status: WordVisualStatus) {
            self.wordIndex = wordIndex
            self.text = text
            self.status = status
        }
    }

    public struct CoachFeedback: Equatable, Sendable {
        public let tone: CoachTone
        public let tipKind: ArticulatoryTipKind
        public let focusWordIndex: Int?
        public let focusWordText: String?
        public let expectedIpa: String?
        public let heardIpa: String?
        public let wordStatuses: [WordFeedback]
        public let consumesImmersionQuota: Bool

        public init(
            tone: CoachTone,
            tipKind: ArticulatoryTipKind,
            focusWordIndex: Int?,
            focusWordText: String?,
            expectedIpa: String?,
            heardIpa: String?,
            wordStatuses: [WordFeedback],
            consumesImmersionQuota: Bool = PronunciationV3Core.consumesImmersionQuota
        ) {
            self.tone = tone
            self.tipKind = tipKind
            self.focusWordIndex = focusWordIndex
            self.focusWordText = focusWordText
            self.expectedIpa = expectedIpa
            self.heardIpa = heardIpa
            self.wordStatuses = wordStatuses
            self.consumesImmersionQuota = consumesImmersionQuota
        }
    }

    private struct FrameStats {
        let entropy: [Double]
        let nonBlkMaxLp: [Double]
        let fullArgmax: [Int]
    }

    private struct ProsodyChannels {
        let pitchSt: [Double]
        let slopeSt: [Double]
        let creakP: [Double]
        let breathyP: [Double]
        let voiceP: [Double]
        let activeVoicedFrames: Int
    }

    private struct PhoneSpans {
        let starts: [Int]
        let ends: [Int]
        let durs: [Double]
        let medianDur: Double
    }

    private struct FeatureContext {
        let logProbs: [[Double]]
        let phoneEmit: [[Double]]
        let frameStats: FrameStats
        let prosody: ProsodyChannels
        let clipEmbed: [[Double]]
        let xRms: [Double]
        let spans: PhoneSpans
        let speechRate: Double
        let vocabSize: Int
    }

    private struct SpanAcousticMetrics {
        let gopPeakLp: Double
        let gopMeanLp: Double
        let gopPeakMargin: Double
        let gopMeanMargin: Double
        let gopFullMargin: Double
        let entMean: Double
        let blkRatio: Double
        let heardId: Int
        let isMatch: Double
    }

    /// Exact port of `ctc_align_rich` from `train_head_c_scorer_v3.py`, building `[L, 87]` float32
    /// features for `vipi-pron-scorer-headc-v3.int8.onnx`.
    public static func buildHeadCFeatures(
        logProbs: [[Double]],
        prosody: [[Double]],
        clipEmbed: [[Double]],
        xRms: [Double],
        targetGroups: [[Int]],
        wordInitialFlags: [Bool]
    ) -> HeadCFeatureBatch {
        let tCount = logProbs.count
        let lCount = targetGroups.count
        guard tCount > 0, lCount > 0, logProbs[0].count >= 2 else {
            return HeadCFeatureBatch(features: [], phoneIDs: [], phones: [])
        }
        let vocabSize = logProbs[0].count
        let phoneEmit = computePhoneEmissions(logProbs: logProbs, targetGroups: targetGroups, vocabSize: vocabSize)
        let path = runCtcViterbiPath(logProbs: logProbs, phoneEmit: phoneEmit, targetGroups: targetGroups)
        let frameStats = computeFrameStats(logProbs: logProbs, vocabSize: vocabSize)
        let prosChannels = decodeProsodyChannels(prosody)
        let spans = collectPhoneSpans(path: path, tCount: tCount, lCount: lCount)
        let activeSec = max(0.2, Double(prosChannels.activeVoicedFrames) * 0.02)
        let ctx = FeatureContext(
            logProbs: logProbs, phoneEmit: phoneEmit, frameStats: frameStats, prosody: prosChannels,
            clipEmbed: clipEmbed, xRms: xRms, spans: spans,
            speechRate: Double(lCount) / activeSec, vocabSize: vocabSize
        )

        var feats = Array(repeating: Array(repeating: Float(0), count: headCFeatureDim), count: lCount)
        var phoneIDs = Array(repeating: Int64(0), count: lCount)
        var aligned: [AlignedHeadCPhone] = []
        aligned.reserveCapacity(lCount)
        for i in 0..<lCount {
            let wordInit = i < wordInitialFlags.count && wordInitialFlags[i]
            phoneIDs[i] = Int64(targetGroups[i][0])
            aligned.append(
                populatePhoneRow(
                    ctx: ctx, index: i, grp: targetGroups[i], lCount: lCount, wordInitial: wordInit, out: &feats[i]))
        }
        return HeadCFeatureBatch(features: feats, phoneIDs: phoneIDs, phones: aligned)
    }

    private static func computePhoneEmissions(logProbs: [[Double]], targetGroups: [[Int]], vocabSize: Int) -> [[Double]]
    {
        let tCount = logProbs.count
        let lCount = targetGroups.count
        var emit = Array(repeating: Array(repeating: 0.0, count: lCount), count: tCount)
        for i in 0..<lCount {
            let grp = targetGroups[i]
            if grp.count == 1 {
                let tid = max(0, min(vocabSize - 1, grp[0]))
                for t in 0..<tCount { emit[t][i] = logProbs[t][tid] }
            } else {
                for t in 0..<tCount { emit[t][i] = logSumExpGroup(row: logProbs[t], grp: grp, vocabSize: vocabSize) }
            }
        }
        return emit
    }

    private static func logSumExpGroup(row: [Double], grp: [Int], vocabSize: Int) -> Double {
        var mx = -Double.infinity
        for rawId in grp { mx = max(mx, row[max(0, min(vocabSize - 1, rawId))]) }
        var sumExp = 0.0
        for rawId in grp { sumExp += exp(row[max(0, min(vocabSize - 1, rawId))] - mx) }
        return mx + log(sumExp)
    }

    private static func runCtcViterbiPath(logProbs: [[Double]], phoneEmit: [[Double]], targetGroups: [[Int]]) -> [Int] {
        let tCount = logProbs.count
        let lCount = targetGroups.count
        let stateCount = 2 * lCount + 1
        let negInf = -1e18
        var dp = Array(repeating: Array(repeating: negInf, count: stateCount), count: tCount)
        var bp = Array(repeating: Array(repeating: 0, count: stateCount), count: tCount)
        dp[0][0] = logProbs[0][0]
        if stateCount > 1 { dp[0][1] = phoneEmit[0][0] }
        var canSkip = Array(repeating: false, count: lCount)
        for i in 1..<lCount {
            let prevSet = Set(targetGroups[i - 1])
            canSkip[i] = targetGroups[i].allSatisfy { !prevSet.contains($0) }
        }
        for t in 1..<tCount {
            stepViterbiFrame(
                prev: dp[t - 1], cur: &dp[t], bp: &bp[t], blkEmit: logProbs[t][0], emitRow: phoneEmit[t],
                canSkip: canSkip)
        }
        var cur = dp[tCount - 1][stateCount - 1] >= dp[tCount - 1][stateCount - 2] ? stateCount - 1 : stateCount - 2
        var path = Array(repeating: 0, count: tCount)
        for t in stride(from: tCount - 1, through: 0, by: -1) {
            path[t] = cur
            cur = bp[t][cur]
        }
        return path
    }

    private static func stepViterbiFrame(
        prev: [Double], cur: inout [Double], bp: inout [Int], blkEmit: Double, emitRow: [Double], canSkip: [Bool]
    ) {
        let negInf = -1e18
        var s = 0
        while s < cur.count {
            let cand0 = prev[s]
            let cand1 = s > 0 ? prev[s - 1] : negInf
            let fromPrev = cand1 > cand0
            cur[s] = (fromPrev ? cand1 : cand0) + blkEmit
            bp[s] = fromPrev ? s - 1 : s
            s += 2
        }
        for i in 0..<emitRow.count {
            let st = 2 * i + 1
            var bestVal = prev[st]
            var bestSrc = st
            if prev[st - 1] > bestVal {
                bestVal = prev[st - 1]
                bestSrc = st - 1
            }
            if i > 0, canSkip[i], prev[st - 2] > bestVal {
                bestVal = prev[st - 2]
                bestSrc = st - 2
            }
            cur[st] = bestVal + emitRow[i]
            bp[st] = bestSrc
        }
    }

    private static func computeFrameStats(logProbs: [[Double]], vocabSize: Int) -> FrameStats {
        let tCount = logProbs.count
        var entropy = Array(repeating: 0.0, count: tCount)
        var nonBlkMaxLp = Array(repeating: 0.0, count: tCount)
        var fullArgmax = Array(repeating: 0, count: tCount)
        for t in 0..<tCount {
            var ent = 0.0
            var nbMax = -Double.infinity
            var bestV = 0
            var bestLp = logProbs[t][0]
            for v in 0..<vocabSize {
                let raw = logProbs[t][v]
                if raw > bestLp {
                    bestLp = raw
                    bestV = v
                }
                if v >= 1 { nbMax = max(nbMax, raw) }
                let clamped = max(-30.0, min(0.0, raw))
                ent -= exp(clamped) * clamped
            }
            entropy[t] = ent
            nonBlkMaxLp[t] = nbMax
            fullArgmax[t] = bestV
        }
        return FrameStats(entropy: entropy, nonBlkMaxLp: nonBlkMaxLp, fullArgmax: fullArgmax)
    }

    private static func decodeProsodyChannels(_ prosody: [[Double]]) -> ProsodyChannels {
        let tCount = prosody.count
        var pitchSt = Array(repeating: 0.0, count: tCount)
        var slopeSt = Array(repeating: 0.0, count: tCount)
        var creakP = Array(repeating: 0.0, count: tCount)
        var breathyP = Array(repeating: 0.0, count: tCount)
        var voiceP = Array(repeating: 0.0, count: tCount)
        var activeVoiced = 0
        for t in 0..<tCount {
            let pr = prosody[t]
            pitchSt[t] = pr[0] * 12.0
            slopeSt[t] = pr[1] * 6.0
            let pMax = max(pr[2], max(pr[3], pr[4]))
            let e0 = exp(pr[2] - pMax)
            let e1 = exp(pr[3] - pMax)
            let e2 = exp(pr[4] - pMax)
            let denom = e0 + e1 + e2
            creakP[t] = e1 / denom
            breathyP[t] = e2 / denom
            let vp = 1.0 / (1.0 + exp(-max(-20.0, min(20.0, pr[5]))))
            voiceP[t] = vp
            if vp > 0.3 { activeVoiced += 1 }
        }
        return ProsodyChannels(
            pitchSt: pitchSt, slopeSt: slopeSt, creakP: creakP, breathyP: breathyP,
            voiceP: voiceP, activeVoicedFrames: activeVoiced
        )
    }

    private static func collectPhoneSpans(path: [Int], tCount: Int, lCount: Int) -> PhoneSpans {
        var starts = Array(repeating: 0, count: lCount)
        var ends = Array(repeating: 0, count: lCount)
        var durs = Array(repeating: 0.0, count: lCount)
        var posDurs: [Double] = []
        posDurs.reserveCapacity(lCount)
        for i in 0..<lCount {
            let st = 2 * i + 1
            var first = -1
            var last = -1
            var count = 0
            for t in 0..<tCount where path[t] == st {
                if first < 0 { first = t }
                last = t
                count += 1
            }
            if count == 0 {
                let approx = max(
                    0, min(tCount - 1, Int(((Double(i) + 0.5) * Double(tCount) / Double(max(lCount, 1))).rounded())))
                starts[i] = approx
                ends[i] = approx
            } else {
                starts[i] = first
                ends[i] = last
                durs[i] = Double(count)
                posDurs.append(Double(count))
            }
        }
        return PhoneSpans(starts: starts, ends: ends, durs: durs, medianDur: medianOrOne(posDurs))
    }

    private static func computeSpanAcoustics(
        ctx: FeatureContext, index i: Int, grpSet: Set<Int>, s: Int, e: Int, hasDur: Bool
    ) -> SpanAcousticMetrics {
        let spanLen = Double(e - s + 1)
        var gopPeak = -Double.infinity
        var gopSum = 0.0
        var marginPeak = -Double.infinity
        var marginSum = 0.0
        var fullMarginPeak = -Double.infinity
        var entSum = 0.0
        var blkCount = 0
        var nbSums = Array(repeating: 0.0, count: ctx.vocabSize - 1)
        for t in s...e {
            let lp = ctx.phoneEmit[t][i]
            gopPeak = max(gopPeak, lp)
            gopSum += lp
            let mNb = lp - ctx.frameStats.nonBlkMaxLp[t]
            marginPeak = max(marginPeak, mNb)
            marginSum += mNb
            var bestOther = -Double.infinity
            for v in 0..<ctx.vocabSize where !grpSet.contains(v) { bestOther = max(bestOther, ctx.logProbs[t][v]) }
            fullMarginPeak = max(fullMarginPeak, lp - bestOther)
            entSum += ctx.frameStats.entropy[t]
            if ctx.frameStats.fullArgmax[t] == 0 { blkCount += 1 }
            for v in 1..<ctx.vocabSize { nbSums[v - 1] += ctx.logProbs[t][v] }
        }
        var bestNbIdx = 0
        for k in 1..<nbSums.count where nbSums[k] > nbSums[bestNbIdx] { bestNbIdx = k }
        let heardId = bestNbIdx + 1
        return SpanAcousticMetrics(
            gopPeakLp: hasDur ? gopPeak : -12.0,
            gopMeanLp: hasDur ? gopSum / spanLen : -12.0,
            gopPeakMargin: hasDur ? marginPeak : -12.0,
            gopMeanMargin: hasDur ? marginSum / spanLen : -12.0,
            gopFullMargin: hasDur ? fullMarginPeak : -12.0,
            entMean: entSum / spanLen,
            blkRatio: Double(blkCount) / spanLen,
            heardId: heardId,
            isMatch: grpSet.contains(heardId) ? 1.0 : 0.0
        )
    }

    private static func populatePhoneRow(
        ctx: FeatureContext, index i: Int, grp: [Int], lCount: Int, wordInitial: Bool, out: inout [Float]
    ) -> AlignedHeadCPhone {
        let tCount = ctx.logProbs.count
        let s = ctx.spans.starts[i]
        let e = ctx.spans.ends[i]
        let sCtx = max(0, s - 1)
        let eCtx = min(tCount - 1, e + 1)
        let ac = computeSpanAcoustics(ctx: ctx, index: i, grpSet: Set(grp), s: s, e: e, hasDur: ctx.spans.durs[i] > 0.0)
        let gapBefore = i > 0 ? Double(max(0, s - ctx.spans.ends[i - 1] - 1)) : Double(s)
        let gapAfter = i < lCount - 1 ? Double(max(0, ctx.spans.starts[i + 1] - e - 1)) : Double(tCount - 1 - e)

        let ctxLen = Double(eCtx - sCtx + 1)
        var pitchSum = 0.0
        var slopeSum = 0.0
        var voiceSum = 0.0
        var maxCreak = 0.0
        var maxBreathy = 0.0
        for t in sCtx...eCtx {
            pitchSum += ctx.prosody.pitchSt[t]
            slopeSum += ctx.prosody.slopeSt[t]
            voiceSum += ctx.prosody.voiceP[t]
            maxCreak = max(maxCreak, ctx.prosody.creakP[t])
            maxBreathy = max(maxBreathy, ctx.prosody.breathyP[t])
        }
        let pitchMean = pitchSum / ctxLen
        var pitchVar = 0.0
        for t in sCtx...eCtx {
            let d = ctx.prosody.pitchSt[t] - pitchMean
            pitchVar += d * d
        }

        out[0] = Float(max(ac.gopPeakLp, -15.0))
        out[1] = Float(max(ac.gopMeanLp, -15.0))
        out[2] = Float(max(ac.gopPeakMargin, -15.0))
        out[3] = Float(max(ac.gopMeanMargin, -15.0))
        out[4] = Float(max(-15.0, min(15.0, ac.gopFullMargin)))
        out[5] = Float(exp(max(ac.gopPeakLp, -20.0)))
        out[6] = Float(ac.entMean)
        out[7] = Float(ac.blkRatio)
        out[8] = Float(ac.isMatch)
        out[9] = Float(log1p(ctx.spans.durs[i]))
        out[10] = Float(max(0.0, min(5.0, ctx.spans.durs[i] / max(ctx.spans.medianDur, 1.0))))
        out[11] = Float(log1p(gapBefore))
        out[12] = Float(log1p(gapAfter))
        out[13] = Float(max(0.0, min(3.0, ctx.speechRate / 15.0)))
        out[14] = Float(Double(i) / Double(max(lCount - 1, 1)))
        out[15] = wordInitial ? 1.0 : 0.0
        out[16] = Float(pitchMean / 12.0)
        out[17] = Float((slopeSum / ctxLen) / 6.0)
        out[18] = Float(sqrt(pitchVar / ctxLen) / 12.0)
        out[19] = Float(voiceSum / ctxLen)
        out[20] = Float(maxCreak)
        out[21] = Float(maxBreathy)
        out[22] = Float(max(-3.0, min(3.0, spanRmsMean(ctx.xRms, sCtx: sCtx, eCtx: eCtx))))
        writeSpanEmbeddingMean(ctx.clipEmbed, sCtx: sCtx, eCtx: eCtx, out: &out)

        return AlignedHeadCPhone(
            primaryTokenID: grp[0], heardTokenID: ac.heardId, startFrame: s, endFrame: e,
            durationFrames: ctx.spans.durs[i], rawGopPeakLp: ac.gopPeakLp,
            meanPitchSemitones: pitchMean, peakCreakProb: maxCreak, peakBreathyProb: maxBreathy
        )
    }

    private static func spanRmsMean(_ xRms: [Double], sCtx: Int, eCtx: Int) -> Double {
        guard !xRms.isEmpty else { return 0.0 }
        let rmsS = min(xRms.count - 1, sCtx * 2)
        let rmsE = max(rmsS + 1, min(xRms.count, (eCtx + 1) * 2))
        var sum = 0.0
        for r in rmsS..<rmsE { sum += xRms[r] }
        return sum / Double(rmsE - rmsS)
    }

    private static func writeSpanEmbeddingMean(_ clipEmbed: [[Double]], sCtx: Int, eCtx: Int, out: inout [Float]) {
        guard !clipEmbed.isEmpty else { return }
        let embDim = min(headDEmbedDim, clipEmbed[0].count)
        let ctxLen = Double(eCtx - sCtx + 1)
        var mean = Array(repeating: 0.0, count: embDim)
        for t in sCtx...eCtx {
            let row = clipEmbed[t]
            for d in 0..<embDim { mean[d] += row[d] }
        }
        var normSq = 0.0
        for d in 0..<embDim {
            mean[d] /= ctxLen
            normSq += mean[d] * mean[d]
        }
        let norm = sqrt(normSq) + 1e-8
        for d in 0..<embDim { out[23 + d] = Float(mean[d] / norm) }
    }

    /// Compares learner and native-clip `Head-D` L2-normalized embedding sequences via monotonic DTW.
    public static func compareTrajectoryEmbeddings(
        learner: [[Double]],
        reference: [[Double]]
    ) -> HeadDTrajectoryComparison {
        let n = learner.count
        let m = reference.count
        guard n > 0, m > 0 else {
            return HeadDTrajectoryComparison(similarity: 0.0, perReferenceSimilarity: [], weakestReferenceIndex: -1)
        }
        let simMat = (0..<n).map { i in (0..<m).map { j in cosineSimilarity(learner[i], reference[j]) } }
        let bp = buildTrajectoryBackpointers(simMat: simMat, n: n, m: m)
        return backtrackTrajectory(simMat: simMat, bp: bp, n: n, m: m)
    }

    private static func buildTrajectoryBackpointers(simMat: [[Double]], n: Int, m: Int) -> [[Int]] {
        let inf = 1e18
        var dp = Array(repeating: Array(repeating: inf, count: m), count: n)
        var bp = Array(repeating: Array(repeating: 0, count: m), count: n)
        dp[0][0] = 1.0 - simMat[0][0]
        for i in 0..<n {
            for j in 0..<m where !(i == 0 && j == 0) {
                let (bestPrev, dir) = bestTrajectoryPrev(dp: dp, i: i, j: j, inf: inf)
                dp[i][j] = bestPrev + (1.0 - simMat[i][j])
                bp[i][j] = dir
            }
        }
        return bp
    }

    private static func bestTrajectoryPrev(dp: [[Double]], i: Int, j: Int, inf: Double) -> (Double, Int) {
        var best = inf
        var dir = 0
        if i > 0, j > 0, dp[i - 1][j - 1] < best {
            best = dp[i - 1][j - 1]
            dir = 0
        }
        if i > 0, dp[i - 1][j] < best {
            best = dp[i - 1][j]
            dir = 1
        }
        if j > 0, dp[i][j - 1] < best {
            best = dp[i][j - 1]
            dir = 2
        }
        return (best, dir)
    }

    private static func backtrackTrajectory(simMat: [[Double]], bp: [[Int]], n: Int, m: Int)
        -> HeadDTrajectoryComparison
    {
        var refSum = Array(repeating: 0.0, count: m)
        var refCnt = Array(repeating: 0, count: m)
        var i = n - 1
        var j = m - 1
        var pathLen = 0
        var pathSimSum = 0.0
        while true {
            let s = simMat[i][j]
            refSum[j] += s
            refCnt[j] += 1
            pathSimSum += s
            pathLen += 1
            if i == 0 && j == 0 { break }
            switch bp[i][j] {
            case 0:
                i -= 1
                j -= 1
            case 1: i -= 1
            default: j -= 1
            }
        }
        let perRef = (0..<m).map { idx in refCnt[idx] > 0 ? ((refSum[idx] / Double(refCnt[idx])) + 1.0) * 0.5 : 0.0 }
        var weakIdx = 0
        for idx in 1..<m where perRef[idx] < perRef[weakIdx] { weakIdx = idx }
        let avgCos = pathLen > 0 ? pathSimSum / Double(pathLen) : 0.0
        return HeadDTrajectoryComparison(
            similarity: max(0.0, min(1.0, (avgCos + 1.0) * 0.5)),
            perReferenceSimilarity: perRef,
            weakestReferenceIndex: weakIdx
        )
    }

    public static func composeFeedback(
        words: [String],
        phoneToWordIndex: [Int],
        expectedIpaByPhone: [String],
        heardIpaByPhone: [String],
        headCScores: HeadCScores?,
        rawGops: [Double],
        meanVoicedProb: Double,
        expectedGlottalCreak: Bool = false,
        learnerPeakCreakProb: Double = 0.0,
        pitchContourMismatch: Bool = false,
        durationRatioMismatch: Bool = false
    ) -> CoachFeedback {
        guard !words.isEmpty, meanVoicedProb >= 0.12 else {
            return CoachFeedback(
                tone: .retryQuiet, tipKind: .speakCloser, focusWordIndex: nil, focusWordText: nil,
                expectedIpa: nil, heardIpa: nil,
                wordStatuses: words.enumerated().map {
                    WordFeedback(wordIndex: $0.offset, text: $0.element, status: .neutral)
                },
                consumesImmersionQuota: consumesImmersionQuota
            )
        }
        let (worstPhoneIdx, worstRisk) = findWorstPhoneRisk(
            mappedCount: phoneToWordIndex.count, rawGops: rawGops, headCScores: headCScores)
        let phoneNeedsPolish = worstPhoneIdx >= 0 && worstRisk >= 0.34
        let creakMissing = expectedGlottalCreak && learnerPeakCreakProb < 0.22
        if !phoneNeedsPolish && !creakMissing && !pitchContourMismatch && !durationRatioMismatch {
            let tip: ArticulatoryTipKind = (headCScores?.sentenceFluency ?? 0) >= 8.2 ? .clearNativeEar : .naturalRhythm
            return CoachFeedback(
                tone: .clear, tipKind: tip, focusWordIndex: nil, focusWordText: nil,
                expectedIpa: nil, heardIpa: nil,
                wordStatuses: words.enumerated().map {
                    WordFeedback(wordIndex: $0.offset, text: $0.element, status: .clear)
                },
                consumesImmersionQuota: consumesImmersionQuota
            )
        }
        let focusWord =
            (worstPhoneIdx >= 0 && worstPhoneIdx < phoneToWordIndex.count)
            ? max(0, min(words.count - 1, phoneToWordIndex[worstPhoneIdx])) : 0
        let tipKind = pickPolishTipKind(
            creakMissing: creakMissing, phoneNeedsPolish: phoneNeedsPolish,
            pitchMismatch: pitchContourMismatch, durationMismatch: durationRatioMismatch
        )
        let expIpa =
            (worstPhoneIdx >= 0 && worstPhoneIdx < expectedIpaByPhone.count) ? expectedIpaByPhone[worstPhoneIdx] : nil
        let hrdIpa =
            (worstPhoneIdx >= 0 && worstPhoneIdx < heardIpaByPhone.count) ? heardIpaByPhone[worstPhoneIdx] : nil
        return CoachFeedback(
            tone: .polishOne, tipKind: tipKind, focusWordIndex: focusWord, focusWordText: words[focusWord],
            expectedIpa: expIpa, heardIpa: hrdIpa,
            wordStatuses: words.enumerated().map {
                WordFeedback(wordIndex: $0.offset, text: $0.element, status: $0.offset == focusWord ? .polish : .clear)
            },
            consumesImmersionQuota: consumesImmersionQuota
        )
    }

    private static func findWorstPhoneRisk(mappedCount: Int, rawGops: [Double], headCScores: HeadCScores?) -> (
        Int, Double
    ) {
        let count = min(mappedCount, rawGops.count)
        var worstIdx = -1
        var worstRisk = 0.0
        for p in 0..<count {
            let risk = phoneRiskAt(p: p, rawGop: rawGops[p], headCScores: headCScores)
            if risk > worstRisk {
                worstRisk = risk
                worstIdx = p
            }
        }
        return (worstIdx, worstRisk)
    }

    private static func phoneRiskAt(p: Int, rawGop: Double, headCScores: HeadCScores?) -> Double {
        if let hc = headCScores, p < hc.phoneMispLogit.count, p < hc.phoneAccuracy.count {
            let mispProb = 1.0 / (1.0 + exp(-max(-20.0, min(20.0, hc.phoneMispLogit[p]))))
            let accDeficit = max(0.0, min(1.0, (2.0 - hc.phoneAccuracy[p]) / 2.0))
            return max(mispProb, accDeficit * 0.9)
        }
        if rawGop < rawGopThreshold5PctFrr {
            return max(0.35, min(1.0, (rawGopThreshold5PctFrr - rawGop) / 6.0))
        }
        return 0.0
    }

    private static func pickPolishTipKind(
        creakMissing: Bool, phoneNeedsPolish: Bool, pitchMismatch: Bool, durationMismatch: Bool
    ) -> ArticulatoryTipKind {
        if creakMissing { return .glottalCreakAdd }
        if pitchMismatch && !phoneNeedsPolish { return .toneContour }
        if durationMismatch && !phoneNeedsPolish { return .lengthHold }
        return .soundContrast
    }

    private static func cosineSimilarity(_ a: [Double], _ b: [Double]) -> Double {
        let len = min(a.count, b.count)
        guard len > 0 else { return 0.0 }
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for k in 0..<len {
            dot += a[k] * b[k]
            na += a[k] * a[k]
            nb += b[k] * b[k]
        }
        let denom = sqrt(na) * sqrt(nb)
        return denom <= 1e-12 ? 0.0 : max(-1.0, min(1.0, dot / denom))
    }

    private static func medianOrOne(_ values: [Double]) -> Double {
        guard !values.isEmpty else { return 1.0 }
        let sorted = values.sorted()
        let mid = sorted.count / 2
        return sorted.count % 2 == 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) * 0.5
    }
}
