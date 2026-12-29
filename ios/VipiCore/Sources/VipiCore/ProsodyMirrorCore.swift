import Foundation

/// Pure on-device DSP prosody mirror, glottal/creak phonation detector, rate-normalized
/// duration comparator, and 3x progressive chorusing cadence engine (`$0` server cost,
/// zero ML dependency, zero `100/24h` immersion quota consumption).
///
/// Mirrored 1:1 in Kotlin (`co.fallsoft.vipi.pronunciation.ProsodyMirrorCore`) and verified
/// against canonical golden vectors in `qa/protocol/prosody-mirror-v1.json`.
public enum ProsodyMirrorCore: Sendable {
    public static let sampleRateHz = 16_000
    public static let frameWindowSamples = 400
    public static let frameHopSamples = 160
    public static let tauMinSamples = 35
    public static let tauMaxSamples = 200
    public static let consumesImmersionQuota = false

    public enum ContourKind: String, Codable, Equatable, Sendable {
        case flat
        case rising
        case dipping
        case falling
        case unvoiced
    }

    public enum DurationVerdict: String, Codable, Equatable, Sendable {
        case clear
        case tooShort = "too_short"
        case tooLong = "too_long"
    }

    public struct PitchPhonationSummary: Equatable, Sendable {
        public let voicedFrames: Int
        public let activeFrames: Int
        public let medianF0Hz: Double
        public let slopeSemitones: Double
        public let rangeSemitones: Double
        public let voicedRatio: Double
        public let meanVoicing: Double
        public let creakyFrameRatio: Double
        public let hasGlottalCreak: Bool
        public let contourKind: ContourKind
        public let semitoneCurve: [Double?]

        public init(
            voicedFrames: Int,
            activeFrames: Int,
            medianF0Hz: Double,
            slopeSemitones: Double,
            rangeSemitones: Double,
            voicedRatio: Double,
            meanVoicing: Double,
            creakyFrameRatio: Double,
            hasGlottalCreak: Bool,
            contourKind: ContourKind,
            semitoneCurve: [Double?]
        ) {
            self.voicedFrames = voicedFrames
            self.activeFrames = activeFrames
            self.medianF0Hz = medianF0Hz
            self.slopeSemitones = slopeSemitones
            self.rangeSemitones = rangeSemitones
            self.voicedRatio = voicedRatio
            self.meanVoicing = meanVoicing
            self.creakyFrameRatio = creakyFrameRatio
            self.hasGlottalCreak = hasGlottalCreak
            self.contourKind = contourKind
            self.semitoneCurve = semitoneCurve
        }
    }

    public struct DurationComparison: Equatable, Sendable {
        public let ratio: Double
        public let verdict: DurationVerdict

        public init(ratio: Double, verdict: DurationVerdict) {
            self.ratio = ratio
            self.verdict = verdict
        }
    }

    public struct ChorusingStep: Equatable, Sendable {
        public let passIndex: Int
        public let playbackRate: Double
        public let preservePitch: Bool
        public let consumesImmersionQuota: Bool

        public init(
            passIndex: Int,
            playbackRate: Double,
            preservePitch: Bool,
            consumesImmersionQuota: Bool
        ) {
            self.passIndex = passIndex
            self.playbackRate = playbackRate
            self.preservePitch = preservePitch
            self.consumesImmersionQuota = consumesImmersionQuota
        }
    }

    private struct YinFrameEstimate {
        let f0Hz: Double?
        let voicing: Double
    }

    private struct ContourMetrics {
        let slopeSemitones: Double
        let rangeSemitones: Double
        let kind: ContourKind
    }

    /// Analyzes 16 kHz mono normalized PCM (`[-1.0, 1.0]`) using YIN CMND pitch tracking
    /// and active-speech periodicity drop (glottal/creak detection for Vietnamese `ngã`/`nặng`
    /// and Danish stød).
    public static func analyzePitchAndPhonation(
        pcm16k: [Double],
        sampleRate: Int = sampleRateHz
    ) -> PitchPhonationSummary {
        let n = pcm16k.count
        let nFrames = n >= frameWindowSamples ? (n - frameWindowSamples) / frameHopSamples + 1 : 0
        guard nFrames > 0 else {
            return emptyUnvoicedSummary(nFrames: 0, activeFrames: 0, meanVoicing: 0)
        }

        let rmsAll = computeFrameRms(pcm16k: pcm16k, nFrames: nFrames)
        let rmsThr = max(0.01, 0.12 * (rmsAll.max() ?? 0.0))
        var f0s = [Double?](repeating: nil, count: nFrames)
        var voicings = [Double](repeating: 0, count: nFrames)
        var scratchSeg = [Double](repeating: 0, count: frameWindowSamples)
        var scratchDiff = [Double](repeating: 0, count: tauMaxSamples + 1)
        var scratchCmnd = [Double](repeating: 1.0, count: tauMaxSamples + 1)

        for i in 0..<nFrames where rmsAll[i] >= rmsThr {
            let est = estimateYinFrame(
                pcm16k: pcm16k,
                offset: i * frameHopSamples,
                sampleRate: sampleRate,
                seg: &scratchSeg,
                diffArr: &scratchDiff,
                cmnd: &scratchCmnd
            )
            f0s[i] = est.f0Hz
            voicings[i] = est.voicing
        }

        let activeFrames = rmsAll.reduce(0) { $0 + ($1 >= rmsThr ? 1 : 0) }
        let voicedVals = f0s.compactMap { $0 }.sorted()
        guard !voicedVals.isEmpty else {
            let meanV = voicings.reduce(0, +) / Double(max(voicings.count, 1))
            return emptyUnvoicedSummary(
                nFrames: nFrames,
                activeFrames: activeFrames,
                meanVoicing: meanV
            )
        }

        let medianF0 = medianOfSorted(voicedVals)
        let (semiCurve, semis) = buildSemitoneCurve(f0s: f0s, medianF0: medianF0)
        let contour = classifyContour(semis: semis)
        let denomActive = Double(max(activeFrames, 1))
        var activeVoicingSum = 0.0
        var creakyCount = 0
        for i in 0..<nFrames where rmsAll[i] >= rmsThr {
            activeVoicingSum += voicings[i]
            if voicings[i] < 0.78 { creakyCount += 1 }
        }
        let creakyRatio = Double(creakyCount) / denomActive

        return PitchPhonationSummary(
            voicedFrames: voicedVals.count,
            activeFrames: activeFrames,
            medianF0Hz: medianF0,
            slopeSemitones: contour.slopeSemitones,
            rangeSemitones: contour.rangeSemitones,
            voicedRatio: Double(voicedVals.count) / denomActive,
            meanVoicing: activeVoicingSum / denomActive,
            creakyFrameRatio: creakyRatio,
            hasGlottalCreak: creakyRatio >= 0.25,
            contourKind: contour.kind,
            semitoneCurve: semiCurve
        )
    }

    /// Speaking-rate-normalized relative segment duration comparison for length-contrastive
    /// languages (`ja`, `fi`, `et`, `ar`, `th`, `es ɾ/r`).
    public static func compareRelativeDuration(
        learnerSegmentMs: Double,
        learnerWordMs: Double,
        nativeSegmentMs: Double,
        nativeWordMs: Double
    ) -> DurationComparison {
        guard learnerWordMs > 0, nativeWordMs > 0, nativeSegmentMs > 0 else {
            return DurationComparison(ratio: 1.0, verdict: .clear)
        }
        let ratio = (learnerSegmentMs / learnerWordMs) / (nativeSegmentMs / nativeWordMs)
        let verdict: DurationVerdict
        if ratio < 0.65 {
            verdict = .tooShort
        } else if ratio > 1.55 {
            verdict = .tooLong
        } else {
            verdict = .clear
        }
        return DurationComparison(ratio: ratio, verdict: verdict)
    }

    /// Progressive 3-pass chorusing cadence (`0.80x -> 0.90x -> 1.00x`, pitch preserved,
    /// never consumes daily immersion quota).
    public static func chorusingStep(passIndex: Int) -> ChorusingStep {
        let clamped = max(0, passIndex)
        let rate: Double
        switch clamped {
        case 0: rate = 0.80
        case 1: rate = 0.90
        default: rate = 1.00
        }
        return ChorusingStep(
            passIndex: clamped,
            playbackRate: rate,
            preservePitch: true,
            consumesImmersionQuota: consumesImmersionQuota
        )
    }

    private static func emptyUnvoicedSummary(
        nFrames: Int,
        activeFrames: Int,
        meanVoicing: Double
    ) -> PitchPhonationSummary {
        PitchPhonationSummary(
            voicedFrames: 0,
            activeFrames: activeFrames,
            medianF0Hz: 0,
            slopeSemitones: 0,
            rangeSemitones: 0,
            voicedRatio: 0,
            meanVoicing: meanVoicing,
            creakyFrameRatio: 0,
            hasGlottalCreak: false,
            contourKind: .unvoiced,
            semitoneCurve: [Double?](repeating: nil, count: nFrames)
        )
    }

    private static func computeFrameRms(pcm16k: [Double], nFrames: Int) -> [Double] {
        var rmsAll = [Double](repeating: 0, count: nFrames)
        for i in 0..<nFrames {
            let st = i * frameHopSamples
            var sumSq = 0.0
            for k in 0..<frameWindowSamples {
                let s = pcm16k[st + k]
                sumSq += s * s
            }
            rmsAll[i] = sqrt(sumSq / Double(frameWindowSamples) + 1e-12)
        }
        return rmsAll
    }

    private static func estimateYinFrame(
        pcm16k: [Double],
        offset: Int,
        sampleRate: Int,
        seg: inout [Double],
        diffArr: inout [Double],
        cmnd: inout [Double]
    ) -> YinFrameEstimate {
        var mean = 0.0
        for k in 0..<frameWindowSamples { mean += pcm16k[offset + k] }
        mean /= Double(frameWindowSamples)
        for k in 0..<frameWindowSamples { seg[k] = pcm16k[offset + k] - mean }

        let half = frameWindowSamples - tauMaxSamples
        diffArr[0] = 0
        for tau in 1...tauMaxSamples {
            var acc = 0.0
            for k in 0..<half {
                let df = seg[k] - seg[k + tau]
                acc += df * df
            }
            diffArr[tau] = acc
        }

        cmnd[0] = 1.0
        var csum = 0.0
        for tau in 1...tauMaxSamples {
            csum += diffArr[tau]
            cmnd[tau] = csum > 1e-12 ? (diffArr[tau] * Double(tau) / csum) : 1.0
        }

        let (tauBest, bestVal) = pickYinTau(cmnd: cmnd)
        let voicing = max(0.0, min(1.0, 1.0 - bestVal))
        let f0 = tauBest > 0 ? Double(sampleRate) / Double(tauBest) : nil
        return YinFrameEstimate(f0Hz: f0, voicing: voicing)
    }

    private static func pickYinTau(cmnd: [Double]) -> (Int, Double) {
        for tau in tauMinSamples...tauMaxSamples where cmnd[tau] < 0.20 {
            var t = tau
            while t + 1 <= tauMaxSamples && cmnd[t + 1] < cmnd[t] {
                t += 1
            }
            return (t, cmnd[t])
        }
        var minTau = tauMinSamples
        var minVal = cmnd[tauMinSamples]
        for tau in (tauMinSamples + 1)...tauMaxSamples where cmnd[tau] < minVal {
            minVal = cmnd[tau]
            minTau = tau
        }
        return (minVal < 0.25 ? minTau : -1, minVal)
    }

    private static func medianOfSorted(_ sorted: [Double]) -> Double {
        let mid = sorted.count / 2
        return sorted.count % 2 == 1 ? sorted[mid] : 0.5 * (sorted[mid - 1] + sorted[mid])
    }

    private static func buildSemitoneCurve(
        f0s: [Double?],
        medianF0: Double
    ) -> ([Double?], [Double]) {
        var curve = [Double?](repeating: nil, count: f0s.count)
        var semis: [Double] = []
        semis.reserveCapacity(f0s.count)
        for i in 0..<f0s.count {
            if let f0 = f0s[i] {
                let st = 12.0 * log2(f0 / medianF0)
                curve[i] = st
                semis.append(st)
            }
        }
        return (curve, semis)
    }

    private static func classifyContour(semis: [Double]) -> ContourMetrics {
        let m = semis.count
        var slope = 0.0
        if m >= 3 {
            let denomX = Double(m - 1)
            let ym = semis.reduce(0, +) / Double(m)
            var num = 0.0
            var den = 0.0
            for k in 0..<m {
                let dx = Double(k) / denomX - 0.5
                num += dx * (semis[k] - ym)
                den += dx * dx
            }
            if den > 1e-12 { slope = num / den }
        }
        let minSemi = semis.min() ?? 0
        let range = (semis.max() ?? 0) - minSemi
        let q = max(1, m / 4)
        let startV = semis.prefix(q).reduce(0, +) / Double(q)
        let endV = semis.suffix(q).reduce(0, +) / Double(q)
        let midStart = m / 5
        let midEnd = max(midStart + 1, (4 * m) / 5)
        let minMid = semis[midStart..<midEnd].min() ?? minSemi
        let minIdxPos = Double(semis.firstIndex(of: minSemi) ?? 0) / Double(max(m - 1, 1))

        let kind: ContourKind
        if range < 2.2 && abs(slope) < 2.0 {
            kind = .flat
        } else if (startV - minMid) > 1.2 && (endV - minMid) > 1.2 && minIdxPos >= 0.2
            && minIdxPos <= 0.85
        {
            kind = .dipping
        } else if slope > 1.8 {
            kind = .rising
        } else if slope < -2.0 {
            kind = .falling
        } else {
            kind = .flat
        }
        return ContourMetrics(slopeSemitones: slope, rangeSemitones: range, kind: kind)
    }
}
