import AVFoundation
import SwiftUI

/// Watches `NeuralVoiceStore.shared.revision` and hot-reloads conversation speech when the target
/// language's neural voice pack is installed or removed.
private struct NeuralVoiceHotReloadModifier: ViewModifier {
    let target: String
    let speech: SpeechPlayback
    @State private var lastChecked: (code: String, installed: Bool)?

    func body(content: Content) -> some View {
        let store = NeuralVoiceStore.shared
        let pronunciationStore = NativePronunciationStore.shared
        let studioStore = StudioVoiceStore.shared.store
        let phrasesStore = StudioPhrasesStore.shared.store
        let _ = store.revision
        let _ = pronunciationStore.revision
        let _ = studioStore.revision
        let _ = phrasesStore.revision
        content
            .task(
                id:
                    "\(target)-\(store.revision)-\(pronunciationStore.revision)-\(studioStore.revision)-\(phrasesStore.revision)"
            ) {
                let code = LocalLanguageCatalog.canonicalCode(target)
                let storage = store.storage
                let installed = await Task.detached(priority: .utility) {
                    storage.isInstalled(code)
                }.value
                guard !Task.isCancelled else { return }
                let previous = lastChecked
                lastChecked = (code, installed)
                let neuralChanged = previous != nil && previous?.code == code && previous?.installed != installed
                let installedMissingFromSpeech =
                    installed
                    && (speech.state == .unavailable
                        || (speech.state == .ready && !speech.supportsTTSVoice(for: [(text: "a", language: code)])))
                let humanUnlockedUnavailable =
                    speech.state == .unavailable && pronunciationStore.hasAnyCorePackInstalled(for: code)
                guard neuralChanged || installedMissingFromSpeech || humanUnlockedUnavailable else { return }
                speech.reloadVoice(
                    source: target, target: target,
                    warmups: [target: VipiLanguage.named(target).localName])
            }
    }
}

extension View {
    func neuralVoiceHotReload(target: String, speech: SpeechPlayback) -> some View {
        modifier(NeuralVoiceHotReloadModifier(target: target, speech: speech))
    }
}

/// Lightweight conversation banner shown only when a neural voice is actively downloading or when
/// the active language lacks a system voice and has a verified neural voice available.
struct ConversationNeuralVoiceBanner: View {
    let target: String
    let speech: SpeechPlayback
    var store: NeuralVoiceStore = .shared

    private enum BannerPhase: Equatable { case hidden, downloading, failed, available }

    private func phase(for state: NeuralVoiceState) -> BannerPhase {
        switch state {
        case .downloading: .downloading
        case .failed where speech.needsBetterVoice: .failed
        case .idle where speech.needsBetterVoice: .available
        default: .hidden
        }
    }

    var body: some View {
        let _ = store.revision
        if let spec = NeuralVoiceCatalog.forLanguage(target) {
            let state = store.state(for: target)
            let name = VipiLanguage.named(LocalLanguageCatalog.canonicalCode(target)).localizedName
            let activePhase = phase(for: state)
            ZStack {
                switch state {
                case .downloading(let progress):
                    let pct = min(max(Int((progress * 100).rounded()), 0), 100)
                    HStack(spacing: 8) {
                        ProgressView().controlSize(.small)
                        Text("Downloading natural \(name) voice… \(pct)%")
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                            .monospacedDigit()
                            .contentTransition(.numericText(value: Double(pct)))
                    }
                    .padding(.vertical, 4)
                    .accessibilityIdentifier("voice-upgrade-downloading")
                    .vipiBannerTransition()
                case .failed where speech.needsBetterVoice:
                    Button {
                        store.startDownload(language: target, allowCellular: true)
                    } label: {
                        Text("Retry natural \(name) voice download")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(VipiDesign.destructiveText)
                            .padding(.vertical, 4)
                    }
                    .buttonStyle(VipiPressStyle(scale: 0.97))
                    .accessibilityIdentifier("voice-upgrade-retry")
                    .vipiBannerTransition()
                case .idle where speech.needsBetterVoice:
                    Button {
                        store.startDownload(language: target, allowCellular: true)
                    } label: {
                        Label(
                            "Download natural \(name) voice (~\(spec.approximateMegabytes) MB)",
                            systemImage: "waveform.badge.plus"
                        )
                        .font(.caption.weight(.medium))
                        .foregroundStyle(VipiDesign.highlight)
                        .padding(.vertical, 4)
                    }
                    .buttonStyle(VipiPressStyle(scale: 0.97))
                    .accessibilityIdentifier("voice-upgrade-download")
                    .vipiBannerTransition()
                default:
                    EmptyView()
                }
            }
            .vipiBannerAnimation(isPresented: activePhase != .hidden, value: activePhase)
        }
    }
}

/// Lightweight Settings row surfaced when the active practice language is downloading a neural
/// voice or lacks a native Apple voice and can install a verified offline neural voice.
struct NeuralVoiceSettingsRow: View {
    let target: String
    var store: NeuralVoiceStore = .shared
    @State private var hasAppleVoice: Bool?

    var body: some View {
        let _ = store.revision
        let code = LocalLanguageCatalog.canonicalCode(target)
        let spec = NeuralVoiceCatalog.forLanguage(code)
        let state = store.state(for: code)
        let name = VipiLanguage.named(code).localizedName
        let needsUpgrade = hasAppleVoice == false && state != .installed

        Group {
            if spec != nil, case .downloading(let progress) = state {
                let pct = min(max(Int((progress * 100).rounded()), 0), 100)
                HStack(spacing: 12) {
                    ProgressView().controlSize(.small)
                    Text("Downloading natural \(name) voice… \(pct)%")
                        .font(.callout)
                        .foregroundStyle(VipiDesign.secondary)
                        .monospacedDigit()
                }
                .accessibilityIdentifier("settings-neural-voice-downloading")
            } else if let spec, needsUpgrade {
                Button {
                    store.startDownload(language: code, allowCellular: true)
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "waveform.badge.plus")
                            .foregroundStyle(VipiDesign.highlight)
                            .accessibilityHidden(true)
                        Text(
                            state == .failed
                                ? String(localized: "Retry natural \(name) voice download")
                                : String(
                                    localized:
                                        "Download natural \(name) voice (~\(spec.approximateMegabytes) MB)")
                        )
                        .foregroundStyle(state == .failed ? VipiDesign.destructiveText : VipiDesign.highlight)
                        .fixedSize(horizontal: false, vertical: true)
                    }
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("settings-neural-voice-download")
            }
        }
        .task(id: code) {
            hasAppleVoice = await Self.hasInstalledAppleVoice(for: code)
        }
    }

    fileprivate static func hasInstalledAppleVoice(for code: String) async -> Bool {
        if code == "sw" { return false }
        let voices = await LocalVoice.installedVoices()
        return voices.contains { LocalLanguageCatalog.practiceVoiceCode($0.language) == code }
    }
}

/// Full offline neural voice management section inside `LanguageDownloadView` (Settings → Languages).
struct NeuralVoiceSettingsSection: View {
    let target: String
    var store: NeuralVoiceStore = .shared
    @State private var hasAppleVoice: Bool?
    @State private var removing = false

    var body: some View {
        let _ = store.revision
        let code = LocalLanguageCatalog.canonicalCode(target)
        if let spec = NeuralVoiceCatalog.forLanguage(code) {
            let state = store.state(for: code)
            let name = VipiLanguage.named(code).localizedName
            Section {
                HStack(alignment: .top, spacing: 12) {
                    Image(systemName: statusSymbol(for: state))
                        .foregroundStyle(VipiDesign.highlight)
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 6) {
                        Text(summaryText(for: state, name: name, spec: spec))
                            .font(.body)
                            .fixedSize(horizontal: false, vertical: true)
                            .accessibilityIdentifier("neural-voice-status")
                        if case .downloading(let progress) = state {
                            ProgressView(value: min(max(progress, 0), 1))
                        }
                    }
                }
                .padding(.vertical, 3)

                switch state {
                case .downloading:
                    Button("Cancel download") {
                        store.cancelDownload(language: code)
                    }
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .accessibilityIdentifier("neural-voice-cancel")
                case .installed:
                    Button(role: .destructive) {
                        removing = true
                        Task {
                            defer { removing = false }
                            await store.remove(language: code)
                        }
                    } label: {
                        HStack(alignment: .firstTextBaseline, spacing: 12) {
                            Image(systemName: "trash").accessibilityHidden(true)
                            Text("Remove downloaded voice")
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .foregroundStyle(VipiDesign.destructiveText)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .disabled(removing)
                    .accessibilityIdentifier("neural-voice-remove")
                case .idle, .failed:
                    Button {
                        store.startDownload(language: code, allowCellular: true)
                    } label: {
                        Text(
                            state == .failed
                                ? String(localized: "Retry natural \(name) voice download")
                                : String(
                                    localized:
                                        "Download natural \(name) voice (~\(spec.approximateMegabytes) MB)")
                        )
                        .foregroundStyle(state == .failed ? VipiDesign.destructiveText : VipiDesign.highlight)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .accessibilityIdentifier("neural-voice-download")
                }
            } header: {
                Text("Spoken voice")
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .task(id: code) {
                hasAppleVoice = await NeuralVoiceSettingsRow.hasInstalledAppleVoice(for: code)
            }
        }
    }

    private func statusSymbol(for state: NeuralVoiceState) -> String {
        switch state {
        case .installed: "checkmark.circle"
        case .downloading: "arrow.down.circle"
        case .failed: "exclamationmark.circle"
        case .idle: hasAppleVoice == true ? "checkmark.circle" : "waveform.circle"
        }
    }

    private func summaryText(for state: NeuralVoiceState, name: String, spec: NeuralVoiceSpec) -> String {
        switch state {
        case .downloading(let progress):
            let pct = min(max(Int((progress * 100).rounded()), 0), 100)
            return String(localized: "Downloading natural \(name) voice… \(pct)%")
        case .installed:
            return String(localized: "Natural offline voice ready for \(name).")
        case .failed:
            return String(
                localized:
                    "The natural \(name) voice download couldn’t finish. Check your connection and try again.")
        case .idle:
            if hasAppleVoice == true {
                return String(
                    localized:
                        "Built-in \(name) voice is ready. You can also download Vipi’s offline neural voice (~\(spec.approximateMegabytes) MB)."
                )
            }
            return String(
                localized:
                    "Download a natural offline \(name) voice (~\(spec.approximateMegabytes) MB) so messages sound clear instead of robotic fallback speech."
            )
        }
    }
}
