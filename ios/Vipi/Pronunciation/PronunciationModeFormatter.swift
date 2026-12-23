import Foundation
import VipiCore

/// Formats a `PronunciationCycleDecision` into a quiet transient visual badge and a clear VoiceOver
/// announcement without adding buttons or cluttering the conversation layout.
enum PronunciationModeFormatter: Sendable {
    private static func regionalAccent(_ accentLabel: String?) -> String? {
        guard let raw = accentLabel?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        return (raw.contains("-") || raw.contains("_")) ? raw : nil
    }

    static func badgeText(for decision: PronunciationCycleDecision) -> String {
        switch decision.mode {
        case .humanPhraseNormal:
            if let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Human · \(accent)")
            }
            return String(localized: "Human")
        case .humanWordsNormal:
            if let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Human · \(accent)")
            }
            if let raw = decision.accentLabel?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty {
                return String(localized: "Human")
            }
            return String(localized: "Human · Words")
        case .humanSlow:
            if decision.preferAlternateAccent, let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Human · \(accent) · Slow")
            }
            return String(localized: "Human · Slow")
        case .studioVoiceNormal:
            if let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Studio Voice · \(accent)")
            }
            return String(localized: "Studio Voice")
        case .studioVoiceSlow:
            if decision.preferAlternateAccent, let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Studio Voice · \(accent) · Slow")
            }
            return String(localized: "Studio Voice · Slow")
        case .neuralTtsNormal:
            return String(localized: "Neural")
        case .neuralTtsSlow:
            return String(localized: "Neural · Slow")
        }
    }

    static func badgeText(
        for decision: PronunciationCycleDecision,
        humanWordCount: Int,
        studioWordCount: Int
    ) -> String {
        let slow = decision.mode == .humanSlow || decision.mode == .studioVoiceSlow
        if humanWordCount > 0 && studioWordCount > 0 {
            return slow ? String(localized: "Human + Studio · Slow") : String(localized: "Human + Studio")
        }
        if studioWordCount > 0 {
            if slow && decision.preferAlternateAccent, let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Studio Voice · \(accent) · Slow")
            }
            if slow { return String(localized: "Studio Voice · Slow") }
            if let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Studio Voice · \(accent)")
            }
            return String(localized: "Studio Voice")
        }
        return badgeText(for: decision)
    }

    static func voiceOverAnnouncement(for decision: PronunciationCycleDecision) -> String {
        switch decision.mode {
        case .humanPhraseNormal:
            if let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Human pronunciation, \(accent)")
            }
            return String(localized: "Human pronunciation")
        case .humanWordsNormal:
            if let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Word-by-word human pronunciation, \(accent)")
            }
            return String(localized: "Word-by-word human pronunciation")
        case .humanSlow:
            if decision.preferAlternateAccent, let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Slow human pronunciation, \(accent)")
            }
            return String(localized: "Slow human pronunciation")
        case .studioVoiceNormal:
            if let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Studio voice pronunciation, \(accent)")
            }
            return String(localized: "Studio voice pronunciation")
        case .studioVoiceSlow:
            if decision.preferAlternateAccent, let accent = regionalAccent(decision.accentLabel) {
                return String(localized: "Slow studio voice pronunciation, \(accent)")
            }
            return String(localized: "Slow studio voice pronunciation")
        case .neuralTtsNormal:
            return String(localized: "Neural voice")
        case .neuralTtsSlow:
            return String(localized: "Slow neural voice")
        }
    }

    static func voiceOverAnnouncement(
        for decision: PronunciationCycleDecision,
        humanWordCount: Int,
        studioWordCount: Int
    ) -> String {
        let slow = decision.mode == .humanSlow || decision.mode == .studioVoiceSlow
        if humanWordCount > 0 && studioWordCount > 0 {
            return slow
                ? String(localized: "Slow mixed human and studio voice pronunciation")
                : String(localized: "Mixed human and studio voice pronunciation")
        }
        if studioWordCount > 0 {
            return slow
                ? String(localized: "Slow studio voice pronunciation")
                : String(localized: "Studio voice pronunciation")
        }
        return voiceOverAnnouncement(for: decision)
    }
}
