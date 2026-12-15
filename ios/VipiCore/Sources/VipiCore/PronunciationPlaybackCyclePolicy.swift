import Foundation

/// Founder's 1-tap degrading human-first playback modes.
///
/// Every tap cycles cleanly through available modes in degrading order (skipping unavailable or
/// duplicate modes so every tap advances meaningfully) and wraps back to the first available mode.
public enum PronunciationPlaybackMode: String, Sendable, Equatable, Hashable, CaseIterable {
    case humanPhraseNormal = "human_phrase_normal"
    case humanWordsNormal = "human_words_normal"
    case humanSlow = "human_slow"
    case neuralTtsNormal = "neural_tts_normal"
    case neuralTtsSlow = "neural_tts_slow"

    public var badgeKey: String {
        switch self {
        case .humanPhraseNormal: return "human_phrase"
        case .humanWordsNormal: return "human_words"
        case .humanSlow: return "human_slow"
        case .neuralTtsNormal: return "neural_normal"
        case .neuralTtsSlow: return "neural_slow"
        }
    }

    public var playbackRate: Double {
        switch self {
        case .humanPhraseNormal, .humanWordsNormal, .neuralTtsNormal: return 1.0
        case .humanSlow, .neuralTtsSlow: return 0.78
        }
    }
}

/// Availability summary of human recordings and local neural TTS for one utterance/message.
public struct PronunciationCapabilities: Sendable, Equatable, Hashable {
    public let hasHumanPhrase: Bool
    public let humanPhraseAccent: String?
    public let humanPhraseSpeaker: String?
    public let alternatePhraseAccent: String?
    public let alternatePhraseSpeaker: String?
    public let totalWordCount: Int
    public let matchedHumanWordCount: Int
    public let anchorWordAccent: String?
    public let anchorWordSpeaker: String?
    public let alternateWordAccent: String?
    public let alternateWordSpeaker: String?
    public let hasNeuralTts: Bool

    public init(
        hasHumanPhrase: Bool = false,
        humanPhraseAccent: String? = nil,
        humanPhraseSpeaker: String? = nil,
        alternatePhraseAccent: String? = nil,
        alternatePhraseSpeaker: String? = nil,
        totalWordCount: Int = 0,
        matchedHumanWordCount: Int = 0,
        anchorWordAccent: String? = nil,
        anchorWordSpeaker: String? = nil,
        alternateWordAccent: String? = nil,
        alternateWordSpeaker: String? = nil,
        hasNeuralTts: Bool = true
    ) {
        self.hasHumanPhrase = hasHumanPhrase
        self.humanPhraseAccent = humanPhraseAccent
        self.humanPhraseSpeaker = humanPhraseSpeaker
        self.alternatePhraseAccent = alternatePhraseAccent
        self.alternatePhraseSpeaker = alternatePhraseSpeaker
        self.totalWordCount = totalWordCount
        self.matchedHumanWordCount = matchedHumanWordCount
        self.anchorWordAccent = anchorWordAccent
        self.anchorWordSpeaker = anchorWordSpeaker
        self.alternateWordAccent = alternateWordAccent
        self.alternateWordSpeaker = alternateWordSpeaker
        self.hasNeuralTts = hasNeuralTts
    }
}

/// Resolved playback decision returned on every 1-tap audio button press.
public struct PronunciationCycleDecision: Sendable, Equatable, Hashable {
    public let mode: PronunciationPlaybackMode
    public let stepIndex: Int
    public let totalSteps: Int
    public let playbackRate: Double
    public let usesWholePhraseClip: Bool
    public let preferAlternateAccent: Bool
    public let badgeKey: String
    public let accentLabel: String?
    public let speakerLabel: String?

    public init(
        mode: PronunciationPlaybackMode,
        stepIndex: Int,
        totalSteps: Int,
        playbackRate: Double,
        usesWholePhraseClip: Bool,
        preferAlternateAccent: Bool,
        badgeKey: String,
        accentLabel: String?,
        speakerLabel: String?
    ) {
        self.mode = mode
        self.stepIndex = stepIndex
        self.totalSteps = totalSteps
        self.playbackRate = playbackRate
        self.usesWholePhraseClip = usesWholePhraseClip
        self.preferAlternateAccent = preferAlternateAccent
        self.badgeKey = badgeKey
        self.accentLabel = accentLabel
        self.speakerLabel = speakerLabel
    }
}

/// Pure deterministic 1-tap playback cycle state machine shared across received message bubbles and
/// `LiveComposerLens` `🔊`.
public struct PronunciationPlaybackCyclePolicy: Sendable, Equatable {
    public static let defaultIdleResetWindowMs: Int64 = 12_000
    public static let normalRate: Double = 1.0
    public static let slowRate: Double = 0.78
    public static let minStitchedHumanCoveragePercent: Int = 65

    public let idleResetWindowMs: Int64
    private var activeTargetID: String?
    private var currentIndex: Int = -1
    private var isPlaying: Bool = false
    private var lastEndedAtMs: Int64?

    public init(idleResetWindowMs: Int64 = PronunciationPlaybackCyclePolicy.defaultIdleResetWindowMs) {
        self.idleResetWindowMs = idleResetWindowMs
    }

    public mutating func nextDecision(
        targetID: String,
        capabilities: PronunciationCapabilities,
        nowMs: Int64
    ) -> PronunciationCycleDecision? {
        let steps = Self.availableDecisions(for: capabilities)
        guard !steps.isEmpty else {
            reset()
            return nil
        }

        let sameTarget = activeTargetID == targetID && currentIndex >= 0
        let withinIdleWindow: Bool
        if let endedAt = lastEndedAtMs, nowMs >= endedAt, (nowMs - endedAt) <= idleResetWindowMs {
            withinIdleWindow = true
        } else {
            withinIdleWindow = false
        }

        let nextIndex = (sameTarget && (isPlaying || withinIdleWindow)) ? ((currentIndex + 1) % steps.count) : 0
        activeTargetID = targetID
        currentIndex = nextIndex
        isPlaying = true
        lastEndedAtMs = nil
        return steps[nextIndex]
    }

    public mutating func onPlaybackEnded(targetID: String, nowMs: Int64) {
        if activeTargetID == targetID {
            isPlaying = false
            lastEndedAtMs = nowMs
        }
    }

    public mutating func reset() {
        activeTargetID = nil
        currentIndex = -1
        isPlaying = false
        lastEndedAtMs = nil
    }

    /// Returns true when `capabilities` has enough real human word recordings to justify
    /// word-stitched human playback (`humanWordsNormal` / `humanSlow`) instead of smooth
    /// full-sentence Neural TTS:
    /// - 1–2 word utterances (`totalWordCount <= 2`) require 100% real human word match.
    /// - 3+ word sentences (`totalWordCount >= 3`) require at least 65% real human word match
    ///   (`matchedHumanWordCount * 100 >= totalWordCount * 65`).
    public static func meetsHumanWordCoverageThreshold(for capabilities: PronunciationCapabilities) -> Bool {
        let total = capabilities.totalWordCount
        let matched = capabilities.matchedHumanWordCount
        guard total > 0, matched > 0 else { return false }
        let clampedMatched = min(matched, total)
        if total <= 2 {
            return clampedMatched == total
        }
        return Int64(clampedMatched) * 100 >= Int64(total) * Int64(minStitchedHumanCoveragePercent)
    }

    /// Computes the ordered, deduplicated list of available playback steps for `capabilities`.
    public static func availableDecisions(for capabilities: PronunciationCapabilities) -> [PronunciationCycleDecision] {
        struct RawStep {
            let mode: PronunciationPlaybackMode
            let usesWholePhraseClip: Bool
            let preferAlternateAccent: Bool
            let accentLabel: String?
            let speakerLabel: String?
        }

        var rawSteps: [RawStep] = []
        rawSteps.reserveCapacity(5)
        let hasStitchedHumanWords = meetsHumanWordCoverageThreshold(for: capabilities)

        if capabilities.hasHumanPhrase {
            rawSteps.append(
                RawStep(
                    mode: .humanPhraseNormal,
                    usesWholePhraseClip: true,
                    preferAlternateAccent: false,
                    accentLabel: nonBlank(capabilities.humanPhraseAccent),
                    speakerLabel: nonBlank(capabilities.humanPhraseSpeaker)
                )
            )
        }

        let skipDuplicateSingleWord = capabilities.hasHumanPhrase && capabilities.totalWordCount <= 1
        if hasStitchedHumanWords && !skipDuplicateSingleWord {
            rawSteps.append(
                RawStep(
                    mode: .humanWordsNormal,
                    usesWholePhraseClip: false,
                    preferAlternateAccent: false,
                    accentLabel: nonBlank(capabilities.anchorWordAccent),
                    speakerLabel: nonBlank(capabilities.anchorWordSpeaker)
                )
            )
        }

        if capabilities.hasHumanPhrase {
            let primaryAccent = nonBlank(capabilities.humanPhraseAccent)
            let altAccent = distinctAlternate(capabilities.alternatePhraseAccent, from: primaryAccent)
            let useAlt = altAccent != nil
            rawSteps.append(
                RawStep(
                    mode: .humanSlow,
                    usesWholePhraseClip: true,
                    preferAlternateAccent: useAlt,
                    accentLabel: useAlt ? altAccent : primaryAccent,
                    speakerLabel: useAlt
                        ? (nonBlank(capabilities.alternatePhraseSpeaker) ?? nonBlank(capabilities.humanPhraseSpeaker))
                        : nonBlank(capabilities.humanPhraseSpeaker)
                )
            )
        } else if hasStitchedHumanWords {
            let primaryAccent = nonBlank(capabilities.anchorWordAccent)
            let altAccent = distinctAlternate(capabilities.alternateWordAccent, from: primaryAccent)
            let useAlt = altAccent != nil
            rawSteps.append(
                RawStep(
                    mode: .humanSlow,
                    usesWholePhraseClip: false,
                    preferAlternateAccent: useAlt,
                    accentLabel: useAlt ? altAccent : primaryAccent,
                    speakerLabel: useAlt
                        ? (nonBlank(capabilities.alternateWordSpeaker) ?? nonBlank(capabilities.anchorWordSpeaker))
                        : nonBlank(capabilities.anchorWordSpeaker)
                )
            )
        }

        if capabilities.hasNeuralTts {
            rawSteps.append(
                RawStep(
                    mode: .neuralTtsNormal,
                    usesWholePhraseClip: false,
                    preferAlternateAccent: false,
                    accentLabel: nil,
                    speakerLabel: nil
                )
            )
            rawSteps.append(
                RawStep(
                    mode: .neuralTtsSlow,
                    usesWholePhraseClip: false,
                    preferAlternateAccent: false,
                    accentLabel: nil,
                    speakerLabel: nil
                )
            )
        }

        let total = rawSteps.count
        return rawSteps.enumerated().map { idx, step in
            PronunciationCycleDecision(
                mode: step.mode,
                stepIndex: idx,
                totalSteps: total,
                playbackRate: step.mode.playbackRate,
                usesWholePhraseClip: step.usesWholePhraseClip,
                preferAlternateAccent: step.preferAlternateAccent,
                badgeKey: step.mode.badgeKey,
                accentLabel: step.accentLabel,
                speakerLabel: step.speakerLabel
            )
        }
    }

    private static func nonBlank(_ value: String?) -> String? {
        guard let v = value, !v.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return nil
        }
        return v
    }

    private static func distinctAlternate(_ candidate: String?, from primary: String?) -> String? {
        guard let alt = nonBlank(candidate) else { return nil }
        if let p = primary, alt.caseInsensitiveCompare(p) == .orderedSame {
            return nil
        }
        return alt
    }
}
