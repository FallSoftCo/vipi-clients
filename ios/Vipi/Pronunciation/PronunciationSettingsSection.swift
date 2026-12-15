import SwiftUI
import VipiCore

/// Formats a `PronunciationCycleDecision` into a quiet transient visual badge and a clear VoiceOver
/// announcement without adding buttons or cluttering the conversation layout.
enum PronunciationModeFormatter: Sendable {
    static func badgeText(for decision: PronunciationCycleDecision) -> String {
        switch decision.mode {
        case .humanPhraseNormal:
            if let accent = decision.accentLabel, !accent.isEmpty {
                return "Human · \(accent)"
            }
            return String(localized: "Human")
        case .humanWordsNormal:
            if let accent = decision.accentLabel, !accent.isEmpty {
                return "Human · \(accent)"
            }
            return String(localized: "Human · Words")
        case .humanSlow:
            if decision.preferAlternateAccent, let accent = decision.accentLabel, !accent.isEmpty {
                return "Human · \(accent) · Slow"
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
            if let accent = decision.accentLabel, !accent.isEmpty {
                return String(localized: "Human pronunciation, \(accent)")
            }
            return String(localized: "Human pronunciation")
        case .humanWordsNormal:
            if let accent = decision.accentLabel, !accent.isEmpty {
                return String(localized: "Word-by-word human pronunciation, \(accent)")
            }
            return String(localized: "Word-by-word human pronunciation")
        case .humanSlow:
            if decision.preferAlternateAccent, let accent = decision.accentLabel, !accent.isEmpty {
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

/// Quiet, non-interactive self-fading mode label overlaid on existing playback indicators.
/// Uses `.allowsHitTesting(false)` so it never shifts layout, alters row height, or intercepts taps.
struct PronunciationModeBadge: View {
    let label: String

    var body: some View {
        Text(label)
            .font(.caption2.weight(.medium))
            .foregroundStyle(VipiDesign.secondary)
            .padding(.horizontal, 7)
            .padding(.vertical, 3)
            .background(.ultraThinMaterial, in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder.opacity(0.7), lineWidth: 0.5))
            .allowsHitTesting(false)
            .accessibilityHidden(true)
            .accessibilityIdentifier("pronunciation-mode-badge")
    }
}

/// Offline human pronunciation pack management + `"Offline pronunciations only"` privacy toggle
/// integrated directly inside `LanguageDownloadView` alongside `NeuralVoiceSettingsSection`.
struct HumanPronunciationSettingsSection: View {
    let target: String
    var store: NativePronunciationStore = .shared
    @State private var removing = false

    var body: some View {
        let _ = store.revision
        let code = PronunciationTextNormalizer.canonicalizeLanguage(target)
        let state = store.corePackState(for: code)
        let name = VipiLanguage.named(code).localizedName

        Section("Human pronunciation") {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: statusSymbol(for: state))
                    .foregroundStyle(VipiDesign.highlight)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 6) {
                    Text(summaryText(for: state, name: name))
                        .font(.body)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("human-pronunciation-status")
                    if case .downloading(let progress) = state {
                        ProgressView(value: min(max(progress, 0), 1))
                    }
                }
            }
            .padding(.vertical, 5)

            switch state {
            case .downloading:
                Button("Cancel download") {
                    store.cancelCorePackDownload(language: code)
                }
                .foregroundStyle(VipiDesign.secondary)
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .accessibilityIdentifier("human-pronunciation-cancel")
            case .installed:
                Button(role: .destructive) {
                    removing = true
                    Task {
                        defer { removing = false }
                        await store.removeCorePack(language: code)
                    }
                } label: {
                    Text("Remove human pronunciation pack")
                        .foregroundStyle(VipiDesign.destructive)
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                }
                .disabled(removing)
                .accessibilityIdentifier("human-pronunciation-remove")
            case .idle, .failed:
                Button {
                    store.startCorePackDownload(language: code)
                } label: {
                    Text(
                        state == .failed
                            ? String(localized: "Retry human pronunciation pack download")
                            : String(localized: "Download human pronunciation pack (~15 MB)")
                    )
                    .foregroundStyle(state == .failed ? VipiDesign.destructive : VipiDesign.highlight)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                }
                .accessibilityIdentifier("human-pronunciation-download")
            }

            Toggle(
                "Offline pronunciations only",
                isOn: Binding(
                    get: { store.offlineOnly },
                    set: { store.offlineOnly = $0 }
                )
            )
            .accessibilityIdentifier("pronunciation-offline-only-toggle")

            Text(
                "When enabled, Vipi only uses downloaded offline packs and local neural voices without fetching rare-word bundles."
            )
            .font(.footnote)
            .foregroundStyle(VipiDesign.secondary)
            .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func statusSymbol(for state: PronunciationPackState) -> String {
        switch state {
        case .installed: "checkmark.circle"
        case .downloading: "arrow.down.circle"
        case .failed: "exclamationmark.circle"
        case .idle: "person.wave.2"
        }
    }

    private func summaryText(for state: PronunciationPackState, name: String) -> String {
        switch state {
        case .downloading(let progress):
            let pct = min(max(Int((progress * 100).rounded()), 0), 100)
            return String(localized: "Downloading human pronunciation pack for \(name)… \(pct)%")
        case .installed(let termCount, let bytes):
            let mb = max(1, Int((Double(bytes) / 1_048_576.0).rounded()))
            return String(
                localized: "Human pronunciation pack ready for \(name) (\(termCount) terms, ~\(mb) MB).")
        case .failed:
            return String(
                localized:
                    "The human pronunciation pack for \(name) couldn’t finish downloading. Check your connection and try again."
            )
        case .idle:
            return String(
                localized:
                    "Download offline native speaker recordings for \(name) (~15 MB). Tap any message to cycle through human and neural playback."
            )
        }
    }
}
