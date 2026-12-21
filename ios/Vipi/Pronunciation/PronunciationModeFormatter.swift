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
        case .neuralTtsNormal:
            return String(localized: "Neural")
        case .neuralTtsSlow:
            return String(localized: "Neural · Slow")
        }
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
        case .neuralTtsNormal:
            return String(localized: "Neural voice")
        case .neuralTtsSlow:
            return String(localized: "Slow neural voice")
        }
    }
}
