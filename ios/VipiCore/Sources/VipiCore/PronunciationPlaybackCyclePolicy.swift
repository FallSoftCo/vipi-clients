import Foundation

/// Founder's 1-tap degrading human-first playback modes.
///
/// Every tap cycles cleanly through available modes in degrading order (skipping unavailable or
/// duplicate modes so every tap advances meaningfully) and wraps back to the first available mode.
public enum PronunciationPlaybackMode: String, Sendable, Equatable, Hashable, CaseIterable {
    case humanPhraseNormal = "human_phrase_normal"
    case humanWordsNormal = "human_words_normal"
    case humanSlow = "human_slow"
    case studioVoiceNormal = "studio_voice_normal"
    case studioVoiceSlow = "studio_voice_slow"
    case neuralTtsNormal = "neural_tts_normal"
    case neuralTtsSlow = "neural_tts_slow"

    public var badgeKey: String {
        switch self {
        case .humanPhraseNormal: return "human_phrase"
        case .humanWordsNormal: return "human_words"
        case .humanSlow: return "human_slow"
        case .studioVoiceNormal: return "studio_normal"
        case .studioVoiceSlow: return "studio_slow"
        case .neuralTtsNormal: return "neural_normal"
        case .neuralTtsSlow: return "neural_slow"
        }
    }

    public var playbackRate: Double {
        switch self {
        case .humanPhraseNormal, .humanWordsNormal, .studioVoiceNormal, .neuralTtsNormal: return 1.0
        case .humanSlow, .studioVoiceSlow, .neuralTtsSlow: return 0.78
        }
    }
}

/// Availability summary of human recordings, disjoint Studio Voice clips, and local neural TTS for
/// one utterance/message.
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
    public let hasStudioPhrase: Bool
    public let studioPhraseAccent: String?
    public let studioPhraseSpeaker: String?
    public let alternateStudioPhraseAccent: String?
    public let alternateStudioPhraseSpeaker: String?
    public let matchedStudioWordCount: Int
    public let matchedMixedWordCount: Int
    public let studioWordAccent: String?
    public let studioWordSpeaker: String?
    public let alternateStudioWordAccent: String?
    public let alternateStudioWordSpeaker: String?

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
        hasNeuralTts: Bool = true,
        hasStudioPhrase: Bool = false,
        studioPhraseAccent: String? = nil,
        studioPhraseSpeaker: String? = nil,
        alternateStudioPhraseAccent: String? = nil,
        alternateStudioPhraseSpeaker: String? = nil,
        matchedStudioWordCount: Int = 0,
        matchedMixedWordCount: Int = 0,
        studioWordAccent: String? = nil,
        studioWordSpeaker: String? = nil,
        alternateStudioWordAccent: String? = nil,
        alternateStudioWordSpeaker: String? = nil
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
        self.hasStudioPhrase = hasStudioPhrase
        self.studioPhraseAccent = studioPhraseAccent
        self.studioPhraseSpeaker = studioPhraseSpeaker
        self.alternateStudioPhraseAccent = alternateStudioPhraseAccent
        self.alternateStudioPhraseSpeaker = alternateStudioPhraseSpeaker
        self.matchedStudioWordCount = matchedStudioWordCount
        self.matchedMixedWordCount = matchedMixedWordCount
        self.studioWordAccent = studioWordAccent
        self.studioWordSpeaker = studioWordSpeaker
        self.alternateStudioWordAccent = alternateStudioWordAccent
        self.alternateStudioWordSpeaker = alternateStudioWordSpeaker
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
        meetsWordCoverageThreshold(
            total: capabilities.totalWordCount,
            matched: capabilities.matchedHumanWordCount,
            hasNeuralTts: capabilities.hasNeuralTts
        )
    }

    public static func meetsMixedWordCoverageThreshold(for capabilities: PronunciationCapabilities) -> Bool {
        let mixed = max(
            capabilities.matchedMixedWordCount,
            max(capabilities.matchedHumanWordCount, capabilities.matchedStudioWordCount)
        )
        return meetsWordCoverageThreshold(
            total: capabilities.totalWordCount,
            matched: mixed,
            hasNeuralTts: capabilities.hasNeuralTts
        )
    }

    private static func meetsWordCoverageThreshold(total: Int, matched: Int, hasNeuralTts: Bool) -> Bool {
        guard total > 0, matched > 0 else { return false }
        let clampedMatched = min(matched, total)
        if !hasNeuralTts {
            return clampedMatched == total
        }
        if total <= 2 {
            return clampedMatched == total
        }
        return Int64(clampedMatched) * 100 >= Int64(total) * Int64(minStitchedHumanCoveragePercent)
    }

    /// Computes the ordered, deduplicated list of available playback steps for `capabilities`.
    public static func availableDecisions(for capabilities: PronunciationCapabilities) -> [PronunciationCycleDecision] {
        var rawSteps: [RawStep] = []
        rawSteps.reserveCapacity(6)
        let hasStitchedHumanWords = meetsHumanWordCoverageThreshold(for: capabilities)
        let prioritizeStudioWholePhrase =
            capabilities.hasStudioPhrase
            && !capabilities.hasHumanPhrase
            && capabilities.totalWordCount >= PronunciationTextNormalizer.minStudioPhraseWords

        if prioritizeStudioWholePhrase {
            appendStudioDecisions(
                into: &rawSteps, capabilities: capabilities, hasStitchedHumanWords: hasStitchedHumanWords)
        }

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

        if !prioritizeStudioWholePhrase {
            appendStudioDecisions(
                into: &rawSteps, capabilities: capabilities, hasStitchedHumanWords: hasStitchedHumanWords)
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

    private struct RawStep {
        let mode: PronunciationPlaybackMode
        let usesWholePhraseClip: Bool
        let preferAlternateAccent: Bool
        let accentLabel: String?
        let speakerLabel: String?
    }

    private static func appendStudioDecisions(
        into rawSteps: inout [RawStep],
        capabilities: PronunciationCapabilities,
        hasStitchedHumanWords: Bool
    ) {
        guard capabilities.hasStudioPhrase || meetsMixedWordCoverageThreshold(for: capabilities) else {
            return
        }
        let hasPureStudioWords = meetsWordCoverageThreshold(
            total: capabilities.totalWordCount,
            matched: capabilities.matchedStudioWordCount,
            hasNeuralTts: capabilities.hasNeuralTts
        )
        let shouldEmitStudio =
            capabilities.hasStudioPhrase
            || hasPureStudioWords
            || (!capabilities.hasHumanPhrase && !hasStitchedHumanWords)
        guard shouldEmitStudio else { return }
        let usePhrase = capabilities.hasStudioPhrase
        let primaryAccent = nonBlank(
            usePhrase
                ? capabilities.studioPhraseAccent
                : (capabilities.studioWordAccent ?? capabilities.anchorWordAccent)
        )
        let primarySpeaker = nonBlank(
            usePhrase
                ? capabilities.studioPhraseSpeaker
                : (capabilities.studioWordSpeaker ?? capabilities.anchorWordSpeaker)
        )
        let altAccent = nonBlank(
            usePhrase
                ? capabilities.alternateStudioPhraseAccent
                : (capabilities.alternateStudioWordAccent ?? capabilities.alternateWordAccent)
        )
        let altSpeaker = nonBlank(
            usePhrase
                ? capabilities.alternateStudioPhraseSpeaker
                : (capabilities.alternateStudioWordSpeaker ?? capabilities.alternateWordSpeaker)
        )
        let hasDistinctAlt =
            distinctAlternate(altAccent, from: primaryAccent) != nil
            || (altSpeaker != nil && altSpeaker != primarySpeaker)
        rawSteps.append(
            RawStep(
                mode: .studioVoiceNormal,
                usesWholePhraseClip: usePhrase,
                preferAlternateAccent: false,
                accentLabel: primaryAccent,
                speakerLabel: primarySpeaker
            )
        )
        rawSteps.append(
            RawStep(
                mode: .studioVoiceSlow,
                usesWholePhraseClip: usePhrase,
                preferAlternateAccent: hasDistinctAlt,
                accentLabel: hasDistinctAlt ? (altAccent ?? primaryAccent) : primaryAccent,
                speakerLabel: hasDistinctAlt ? (altSpeaker ?? primarySpeaker) : primarySpeaker
            )
        )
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
