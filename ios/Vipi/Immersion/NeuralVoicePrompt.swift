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

/// Pure visibility policy ensuring the floating voice action FAB never cramps
/// the bottom composer toolbar or collides with keyboard, voice recorder, or active call dock.
enum NeuralVoiceFloatingPillPolicy: Sendable {
    static func shouldShow(
        hasSpec: Bool,
        state: NeuralVoiceState,
        needsBetterVoice: Bool,
        isDismissed: Bool,
        keyboardVisible: Bool,
        composerFocused: Bool,
        voiceRecorderActive: Bool,
        activeCallDockOpen: Bool,
        isSuppressedConversation: Bool,
        manualActionRequired: Bool = true
    ) -> Bool {
        guard hasSpec, !isDismissed, !isSuppressedConversation, manualActionRequired else { return false }
        guard !keyboardVisible, !composerFocused, !voiceRecorderActive, !activeCallDockOpen else { return false }
        switch state {
        case .downloading:
            return true
        case .failed, .idle:
            return needsBetterVoice
        case .installed:
            return false
        }
    }
}

/// Compact, dismissible icon-first floating pill rendered at the trailing edge above the composer
/// (auto-hidden whenever the keyboard, voice recorder, or active call dock is open).
struct ConversationNeuralVoiceFloatingPill: View {
    let target: String
    let speech: SpeechPlayback
    let isDismissed: Bool
    let keyboardVisible: Bool
    let composerFocused: Bool
    let voiceRecorderActive: Bool
    let activeCallDockOpen: Bool
    var isSuppressedConversation: Bool = false
    var manualActionRequired: Bool = true
    var store: NeuralVoiceStore = .shared
    let onDismiss: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let _ = store.revision
        let spec = NeuralVoiceCatalog.forLanguage(target)
        let state = store.state(for: target)
        let visible = NeuralVoiceFloatingPillPolicy.shouldShow(
            hasSpec: spec != nil,
            state: state,
            needsBetterVoice: speech.needsBetterVoice,
            isDismissed: isDismissed,
            keyboardVisible: keyboardVisible,
            composerFocused: composerFocused,
            voiceRecorderActive: voiceRecorderActive,
            activeCallDockOpen: activeCallDockOpen,
            isSuppressedConversation: isSuppressedConversation,
            manualActionRequired: manualActionRequired
        )
        if visible, spec != nil {
            let name = VipiLanguage.named(LocalLanguageCatalog.canonicalCode(target)).localizedName
            HStack(spacing: 4) {
                switch state {
                case .downloading(let progress):
                    let pct = min(max(Int((progress * 100).rounded()), 0), 100)
                    HStack(spacing: 6) {
                        ProgressView().controlSize(.small)
                        Text(verbatim: "\(pct)%")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .monospacedDigit()
                            .lineLimit(1)
                    }
                    .padding(.leading, 12)
                    .padding(.trailing, 4)
                    .frame(minHeight: 44)
                    .accessibilityLabel("Downloading \(name) voice, \(pct) percent")
                    .accessibilityIdentifier("voice-upgrade-downloading")
                case .failed:
                    Button {
                        store.startDownload(language: target, allowCellular: true)
                    } label: {
                        Label("Retry", systemImage: "arrow.clockwise")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.highlight)
                            .lineLimit(1)
                            .padding(.leading, 12)
                            .padding(.trailing, 4)
                            .frame(minHeight: 44)
                    }
                    .buttonStyle(VipiPressStyle(scale: 0.97))
                    .accessibilityLabel("Retry natural \(name) voice")
                    .accessibilityIdentifier("voice-upgrade-retry")
                case .idle:
                    Button {
                        store.startDownload(language: target, allowCellular: true)
                    } label: {
                        Label("Voice", systemImage: "waveform.badge.plus")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.highlight)
                            .lineLimit(1)
                            .padding(.leading, 12)
                            .padding(.trailing, 4)
                            .frame(minHeight: 44)
                    }
                    .buttonStyle(VipiPressStyle(scale: 0.97))
                    .accessibilityLabel("Install natural \(name) voice")
                    .accessibilityIdentifier("voice-upgrade-download")
                case .installed:
                    EmptyView()
                }

                Button {
                    VipiHaptics.selectionChanged()
                    onDismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(width: 24, height: 24)
                        .background(VipiDesign.subdued, in: Circle())
                        .frame(width: 32, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .padding(.trailing, 4)
                .accessibilityLabel("Dismiss")
                .accessibilityIdentifier("neural-voice-floating-dismiss")
            }
            .background(.ultraThinMaterial, in: Capsule())
            .background(VipiDesign.surface.opacity(0.92), in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.outline.opacity(0.65), lineWidth: 0.75))
            .shadow(color: Color.black.opacity(0.10), radius: 8, y: 3)
            .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("neural-voice-floating-pill")
        }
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

/// Lightweight Settings row surfaced only while an offline neural voice pack is actively
/// downloading. Never tied to a global target language; per-language downloads live inside
/// Settings → Languages and individual conversation banners.
struct NeuralVoiceSettingsRow: View {
    var store: NeuralVoiceStore = .shared

    private var activeDownloads: [(code: String, progress: Double)] {
        store.states.compactMap { code, state in
            if case .downloading(let progress) = state, NeuralVoiceCatalog.forLanguage(code) != nil {
                return (code, progress)
            }
            return nil
        }
        .sorted { $0.code < $1.code }
    }

    var body: some View {
        let _ = store.revision
        ForEach(activeDownloads, id: \.code) { item in
            let name = VipiLanguage.named(item.code).localizedName
            let pct = min(max(Int((item.progress * 100).rounded()), 0), 100)
            HStack(spacing: 12) {
                ProgressView().controlSize(.small)
                Text("Downloading natural \(name) voice… \(pct)%")
                    .font(.callout)
                    .foregroundStyle(VipiDesign.secondary)
                    .monospacedDigit()
            }
            .accessibilityIdentifier("settings-neural-voice-downloading")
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
