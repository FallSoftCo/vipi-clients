import Foundation

/// Pure cross-platform Wave 3 Clean-Room Dual-Head Pronunciation GOP alignment,
/// native-clip calibration, and boss-language suprasegmental fusion engine
/// (`$0` server cost, strictly offline/RAM-only, zero `100/24h` immersion quota cost).
///
/// Mirrored 1:1 in Kotlin (`co.fallsoft.vipi.pronunciation.PronunciationGopCore`) and verified
/// against canonical golden vectors in `qa/protocol/pronunciation-gop-vectors-v1.json`.
public enum PronunciationGopCore: Sendable {
    public static let defaultFrameMs = 20.0
    public static let missingPhoneLogProb = -12.0
    public static let segmentMismatchDeltaThreshold = -3.2
    public static let pitchMismatchSemiThreshold = 2.4
    public static let creakyExpectedMinProb = 0.30
    public static let breathyExpectedMinProb = 0.30
    public static let minRelativeDurationRatio = 0.65
    public static let maxRelativeDurationRatio = 1.55
    public static let consumesImmersionQuota = false

    public enum PhoneVerdict: String, Codable, Equatable, Sendable {
        case clear
        case checkSegment = "check_segment"
        case checkTone = "check_tone"
        case checkPhonation = "check_phonation"
        case checkLength = "check_length"
    }

    public struct AlignedPhoneScore: Equatable, Sendable {
        public let targetID: Int
        public let startFrame: Int
        public let endFrame: Int
        public let durationMs: Double
        public let gopLogProb: Double
        public let heardID: Int

        public init(
            targetID: Int,
            startFrame: Int,
            endFrame: Int,
            durationMs: Double,
            gopLogProb: Double,
            heardID: Int
        ) {
            self.targetID = targetID
            self.startFrame = startFrame
            self.endFrame = endFrame
            self.durationMs = durationMs
            self.gopLogProb = gopLogProb
            self.heardID = heardID
        }
    }

    public struct DualHeadFusionInput: Equatable, Sendable {
        public let rawGop: Double
        public let nativeRefGop: Double
        public let pitchMaeSemi: Double
        public let expectedCreaky: Bool
        public let learnerCreakyProb: Double
        public let expectedBreathy: Bool
        public let learnerBreathyProb: Double
        public let relativeDurationRatio: Double
        public let toneSensitive: Bool
        public let lengthSensitive: Bool

        public init(
            rawGop: Double,
            nativeRefGop: Double,
            pitchMaeSemi: Double,
            expectedCreaky: Bool,
            learnerCreakyProb: Double,
            expectedBreathy: Bool,
            learnerBreathyProb: Double,
            relativeDurationRatio: Double,
            toneSensitive: Bool,
            lengthSensitive: Bool
        ) {
            self.rawGop = rawGop
            self.nativeRefGop = nativeRefGop
            self.pitchMaeSemi = pitchMaeSemi
            self.expectedCreaky = expectedCreaky
            self.learnerCreakyProb = learnerCreakyProb
            self.expectedBreathy = expectedBreathy
            self.learnerBreathyProb = learnerBreathyProb
            self.relativeDurationRatio = relativeDurationRatio
            self.toneSensitive = toneSensitive
            self.lengthSensitive = lengthSensitive
        }
    }

    /// Exact CTC Viterbi forced alignment returning peak `log P(target|x_t)` (including `<blk>`
    /// competition) over `±1`-padded phone spans and strict-span non-blank substitution `heardID`.
    public static func alignAndScoreGop(
        logProbs: [[Double]],
        targetIDs: [Int],
        blankID: Int = 0,
        frameMs: Double = defaultFrameMs
    ) -> [AlignedPhoneScore] {
        let tCount = logProbs.count
        let lCount = targetIDs.count
        guard tCount > 0, lCount > 0 else { return [] }
        let vocab = logProbs[0].count
        guard vocab > blankID else { return [] }

        let sCount = 2 * lCount + 1
        let negInf = -1e18
        var dp = Array(repeating: Array(repeating: negInf, count: sCount), count: tCount)
        var bp = Array(repeating: Array(repeating: 0, count: sCount), count: tCount)

        dp[0][0] = logProbs[0][blankID]
        dp[0][1] = logProbs[0][targetIDs[0]]

        for t in 1..<tCount {
            stepViterbiFrame(
                t: t,
                logProbs: logProbs[t],
                targetIDs: targetIDs,
                blankID: blankID,
                negInf: negInf,
                dp: &dp,
                bp: &bp
            )
        }

        let path = backtrackPath(dp: dp, bp: bp, tCount: tCount, sCount: sCount)
        return scoreAlignedSpans(
            path: path,
            logProbs: logProbs,
            targetIDs: targetIDs,
            blankID: blankID,
            frameMs: frameMs,
            negInf: negInf
        )
    }

    /// Cross-speaker native-clip calibrated GOP delta (`rawGop - nativeRefGop`).
    public static func calibratedGopDelta(rawGop: Double, nativeRefGop: Double) -> Double {
        rawGop - nativeRefGop
    }

    /// Fuses Head-A segmental GOP with Head-B pitch/creak/breathy and rate-normalized length.
    public static func fuseDualHeadPhoneFeedback(_ input: DualHeadFusionInput) -> PhoneVerdict {
        let delta = calibratedGopDelta(rawGop: input.rawGop, nativeRefGop: input.nativeRefGop)
        if delta < segmentMismatchDeltaThreshold {
            return .checkSegment
        }
        if input.expectedCreaky && input.learnerCreakyProb < creakyExpectedMinProb {
            return .checkPhonation
        }
        if input.expectedBreathy && input.learnerBreathyProb < breathyExpectedMinProb {
            return .checkPhonation
        }
        if input.toneSensitive && input.pitchMaeSemi > pitchMismatchSemiThreshold {
            return .checkTone
        }
        if input.lengthSensitive
            && (input.relativeDurationRatio < minRelativeDurationRatio
                || input.relativeDurationRatio > maxRelativeDurationRatio)
        {
            return .checkLength
        }
        return .clear
    }

    private static func stepViterbiFrame(
        t: Int,
        logProbs: [Double],
        targetIDs: [Int],
        blankID: Int,
        negInf: Double,
        dp: inout [[Double]],
        bp: inout [[Int]]
    ) {
        let prev = dp[t - 1]
        let sCount = prev.count
        let lCount = targetIDs.count

        var s = 0
        while s < sCount {
            let c0 = prev[s]
            let c1 = s > 0 ? prev[s - 1] : negInf
            if c1 > c0 {
                dp[t][s] = c1 + logProbs[blankID]
                bp[t][s] = s - 1
            } else {
                dp[t][s] = c0 + logProbs[blankID]
                bp[t][s] = s
            }
            s += 2
        }

        for i in 0..<lCount {
            let odd = 2 * i + 1
            var best = prev[odd]
            var src = odd
            if prev[odd - 1] > best {
                best = prev[odd - 1]
                src = odd - 1
            }
            if i > 0 && targetIDs[i] != targetIDs[i - 1] && prev[odd - 2] > best {
                best = prev[odd - 2]
                src = odd - 2
            }
            dp[t][odd] = best + logProbs[targetIDs[i]]
            bp[t][odd] = src
        }
    }

    private static func backtrackPath(
        dp: [[Double]],
        bp: [[Int]],
        tCount: Int,
        sCount: Int
    ) -> [Int] {
        var cur = dp[tCount - 1][sCount - 1] >= dp[tCount - 1][sCount - 2] ? sCount - 1 : sCount - 2
        var path = Array(repeating: 0, count: tCount)
        for t in stride(from: tCount - 1, through: 0, by: -1) {
            path[t] = cur
            cur = bp[t][cur]
        }
        return path
    }

    private static func scoreAlignedSpans(
        path: [Int],
        logProbs: [[Double]],
        targetIDs: [Int],
        blankID: Int,
        frameMs: Double,
        negInf: Double
    ) -> [AlignedPhoneScore] {
        let tCount = logProbs.count
        let vocab = logProbs[0].count
        var out: [AlignedPhoneScore] = []
        out.reserveCapacity(targetIDs.count)

        for (i, targetID) in targetIDs.enumerated() {
            let stateID = 2 * i + 1
            var first = -1
            var last = -1
            for t in 0..<tCount where path[t] == stateID {
                if first < 0 { first = t }
                last = t
            }
            if first >= 0 {
                let stPad = max(0, first - 1)
                let enPad = min(tCount - 1, last + 1)
                var peak = negInf
                for t in stPad...enPad {
                    if logProbs[t][targetID] > peak { peak = logProbs[t][targetID] }
                }
                var bestTok = targetID
                var bestLP = negInf
                for t in first...last {
                    for v in 0..<vocab where v != blankID {
                        if logProbs[t][v] > bestLP {
                            bestLP = logProbs[t][v]
                            bestTok = v
                        }
                    }
                }
                let durMs = Double(last - first + 1) * frameMs
                out.append(
                    AlignedPhoneScore(
                        targetID: targetID,
                        startFrame: first,
                        endFrame: last,
                        durationMs: durMs,
                        gopLogProb: peak,
                        heardID: bestTok
                    )
                )
            } else {
                out.append(
                    AlignedPhoneScore(
                        targetID: targetID,
                        startFrame: -1,
                        endFrame: -1,
                        durationMs: 0.0,
                        gopLogProb: missingPhoneLogProb,
                        heardID: blankID
                    )
                )
            }
        }
        return out
    }
}
