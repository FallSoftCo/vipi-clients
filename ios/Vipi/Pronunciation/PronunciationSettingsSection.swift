import SwiftUI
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

/// Quiet, non-interactive self-fading mode label overlaid on existing playback indicators.
/// Uses `.allowsHitTesting(false)` so it never shifts layout, alters row height, or intercepts taps.
struct PronunciationModeBadge: View {
    let label: String

    var body: some View {
        Text(label)
            .font(.caption2.weight(.semibold))
            .foregroundStyle(VipiDesign.ink)
            .padding(.horizontal, 8)
            .padding(.vertical, 2.5)
            .background(VipiDesign.surface, in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.outline.opacity(0.45), lineWidth: 0.75))
            .shadow(color: .black.opacity(0.12), radius: 4, y: 1.5)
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
    @State private var confirmRemoval = false

    var body: some View {
        let _ = store.revision
        let code = PronunciationTextNormalizer.canonicalizeLanguage(target)
        let state = store.corePackState(for: code)
        let name = VipiLanguage.named(code).localizedName
        let catalogBytes = store.catalogCorePackBytes(for: code)
        let idleSizeLabel = catalogBytes.map { Self.formattedSize($0) } ?? "~6–20 MB"

        Section {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: statusSymbol(for: state))
                    .foregroundStyle(state == .unavailable ? VipiDesign.secondary : VipiDesign.highlight)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 6) {
                    Text(Self.summaryText(for: state, name: name, catalogBytes: catalogBytes))
                        .font(.body)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("human-pronunciation-status")
                    if case .downloading(let progress) = state {
                        ProgressView(value: min(max(progress, 0), 1))
                    }
                }
            }
            .padding(.vertical, 3)

            switch state {
            case .downloading:
                Button("Cancel download") {
                    store.cancelCorePackDownload(language: code)
                }
                .foregroundStyle(VipiDesign.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityIdentifier("human-pronunciation-cancel")
            case .installed:
                Button(role: .destructive) {
                    confirmRemoval = true
                } label: {
                    HStack(alignment: .firstTextBaseline, spacing: 12) {
                        Image(systemName: "trash").accessibilityHidden(true)
                        Text("Remove human pronunciation pack")
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .foregroundStyle(VipiDesign.destructiveText)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .disabled(removing)
                .accessibilityIdentifier("human-pronunciation-remove")
            case .unavailable:
                EmptyView()
            case .idle, .failed:
                Button {
                    store.startCorePackDownload(language: code)
                } label: {
                    Text(
                        state == .failed
                            ? String(localized: "Retry human pronunciation pack download")
                            : String(localized: "Download human pronunciation pack (\(idleSizeLabel))")
                    )
                    .foregroundStyle(state == .failed ? VipiDesign.destructiveText : VipiDesign.highlight)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .accessibilityIdentifier("human-pronunciation-download")
            }

            if state != .unavailable {
                Toggle(
                    isOn: Binding(
                        get: { store.offlineOnly },
                        set: { store.offlineOnly = $0 }
                    )
                ) {
                    Text("Offline pronunciations only")
                        .fixedSize(horizontal: false, vertical: true)
                }
                .accessibilityIdentifier("pronunciation-offline-only-toggle")

                Text(
                    "When enabled, Vipi only uses downloaded offline packs and local neural voices without fetching rare-word bundles."
                )
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
            }

            NavigationLink {
                PronunciationAudioCreditsView(store: store)
            } label: {
                Text("Audio credits & licenses")
                    .fixedSize(horizontal: false, vertical: true)
            }
            .accessibilityIdentifier("human-pronunciation-audio-credits")
        } header: {
            Text("Human pronunciation")
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .task(id: "\(code)-\(store.offlineOnly)") {
            await store.refreshCatalogAvailability(for: code)
        }
        .alert("Remove human pronunciation pack?", isPresented: $confirmRemoval) {
            Button("Remove", role: .destructive) {
                removing = true
                Task {
                    defer { removing = false }
                    await store.deleteCorePack(for: code)
                }
            }
            Button("Keep pack", role: .cancel) {}
        } message: {
            Text(
                "This removes downloaded \(name) human recordings and cached rare-word audio from this device. You can download it again anytime."
            )
        }
    }

    private func statusSymbol(for state: PronunciationPackState) -> String {
        switch state {
        case .installed: "checkmark.circle"
        case .downloading: "arrow.down.circle"
        case .unavailable: "clock"
        case .failed: "exclamationmark.circle"
        case .idle: "person.wave.2"
        }
    }

    static func formattedSize(_ bytes: Int64) -> String {
        if bytes < 1_048_576 {
            let kb = max(1, Int((Double(bytes) / 1024.0).rounded()))
            return "~\(kb) KB"
        }
        let mb = max(1, Int((Double(bytes) / 1_048_576.0).rounded()))
        return "~\(mb) MB"
    }

    static func summaryText(for state: PronunciationPackState, name: String, catalogBytes: Int64? = nil) -> String {
        switch state {
        case .downloading(let progress):
            let pct = min(max(Int((progress * 100).rounded()), 0), 100)
            return String(localized: "Downloading human pronunciation pack for \(name)… \(pct)%")
        case .installed(let termCount, let bytes):
            let size = formattedSize(bytes)
            return String(
                localized: "Human pronunciation pack ready for \(name) (\(termCount) terms, \(size)).")
        case .unavailable:
            return String(
                localized:
                    "Human pronunciation recordings for \(name) are coming soon. Vipi will use local spoken voices in the meantime."
            )
        case .failed:
            return String(
                localized:
                    "The human pronunciation pack for \(name) couldn’t finish downloading. Check your connection and try again."
            )
        case .idle:
            let size = catalogBytes.map { formattedSize($0) } ?? "~6–20 MB"
            return String(
                localized:
                    "Download offline native speaker recordings for \(name) (\(size)). Tap any message to cycle through human and neural playback."
            )
        }
    }
}
