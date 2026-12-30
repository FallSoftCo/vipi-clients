import SwiftUI
import VipiCore

extension FriendConversationView {
    /// Quiet on-demand "Caption" action footer and collapsible offline immersion card tucked
    /// directly below a compact voice note bubble, keeping the 225pt player and active playback
    /// speed pill untouched and cleanly hidden when OS, language, trust, or setting gates fail.
    @ViewBuilder func voiceNoteTranscriptAccessory(for item: ChatItem) -> some View {
        let peerTrustedAndActive =
            !isMessageRequest && !blocked && !chat.changedIdentities.contains(peer) && chat.isTrustedLive(peer)
        if peerTrustedAndActive,
            let voiceAttachment = item.attachments.first(where: { $0.kind == .voice })
        {
            VoiceNoteTranscriptRow(
                manifest: voiceAttachment,
                outgoing: item.outgoing,
                available: chat.canViewPhoto(peer: peer),
                isTrusted: peerTrustedAndActive,
                captionsEnabled: state.voiceNoteCaptionsEnabled,
                vault: chat.vault,
                immersion: ui.immersion,
                knownLanguage: state.knownLanguage,
                targetLanguage: languageSelection.target,
                onPracticedShadow: { shadowedText in
                    ui.immersion.recordProducedOutgoing(
                        text: shadowedText,
                        provenanceID: "s:" + voiceAttachment.id.lowercased()
                    )
                }
            ) {
                ui.speech.stop()
                return try await chat.openMedia(voiceAttachment, peer: peer)
            }
        }
    }
}

/// Action footer trigger + calm collapsible offline transcript card placed below a compact voice
/// note bubble. Supports live segment highlighting synced to `VoiceNotePlaybackMonitor`, on-device
/// Translate toggle, and Hold-to-Reveal without interfering with bubble gestures.
struct VoiceNoteTranscriptRow: View {
    let manifest: AttachmentManifest
    let outgoing: Bool
    let available: Bool
    let isTrusted: Bool
    let captionsEnabled: Bool
    let knownLanguage: String
    let targetLanguage: String
    let onPracticedShadow: ((String) -> Void)?
    let load: @MainActor () async throws -> URL

    @StateObject private var controller: VoiceNoteTranscriptController
    @State private var shadowMetadata: VoiceTranscriptMetadata?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    @GestureState private var isHoldingReveal = false

    init(
        manifest: AttachmentManifest,
        outgoing: Bool,
        available: Bool,
        isTrusted: Bool,
        captionsEnabled: Bool,
        vault: MessageVault?,
        immersion: ConversationImmersion?,
        knownLanguage: String,
        targetLanguage: String,
        onPracticedShadow: ((String) -> Void)? = nil,
        engine: any VoiceNoteTranscriptEngine = AppleOfflineVoiceTranscriber(),
        coordinator: VoiceTranscriptCoordinator = .shared,
        load: @escaping @MainActor () async throws -> URL
    ) {
        self.manifest = manifest
        self.outgoing = outgoing
        self.available = available
        self.isTrusted = isTrusted
        self.captionsEnabled = captionsEnabled
        self.knownLanguage = knownLanguage
        self.targetLanguage = targetLanguage
        self.onPracticedShadow = onPracticedShadow
        self.load = load
        _controller = StateObject(
            wrappedValue: VoiceNoteTranscriptController(
                attachmentID: manifest.id,
                languageCode: targetLanguage,
                knownLanguage: knownLanguage,
                durationMs: Int64(manifest.durationMillis ?? 0),
                isTrusted: isTrusted,
                isEnabled: captionsEnabled,
                vault: vault,
                immersion: immersion,
                engine: engine,
                coordinator: coordinator
            )
        )
    }

    private var configurationKey: String {
        "\(manifest.id)|\(isTrusted)|\(captionsEnabled)|\(knownLanguage)|\(targetLanguage)"
    }

    private var isPlayingThisNote: Bool {
        let monitor = VoiceNotePlaybackMonitor.shared
        return monitor.isPlaying && monitor.activeAttachmentID == manifest.id
    }

    private var instantCaptionPreview: String? {
        guard isTrusted, captionsEnabled else { return nil }
        if controller.expanded {
            switch controller.uiState {
            case .ready, .transcribing:
                return nil
            default:
                break
            }
        }
        return VoiceNoteTranscriptCore.sanitizeTranscriptPreview(manifest.transcript_preview)
    }

    private var viewportSpeechTextAndLang: (text: String, lang: String) {
        if case .ready(let metadata) = controller.uiState {
            return (metadata.fullText, metadata.languageCode)
        }
        if let preview = instantCaptionPreview {
            return (preview, targetLanguage)
        }
        return ("", targetLanguage)
    }

    var body: some View {
        let preview = instantCaptionPreview
        VStack(alignment: outgoing ? .trailing : .leading, spacing: 0) {
            if controller.canOfferCaptions || preview != nil {
                HStack(spacing: 0) {
                    if outgoing { Spacer(minLength: 38) }
                    VStack(alignment: outgoing ? .trailing : .leading, spacing: 6) {
                        if let preview {
                            instantCaptionChip(preview)
                        }
                        if controller.canOfferCaptions {
                            captionTriggerButton
                            if controller.expanded {
                                collapsibleCard
                                    .transition(
                                        reduceMotion
                                            ? .opacity
                                            : .opacity.combined(
                                                with: .scale(
                                                    scale: 0.96,
                                                    anchor: outgoing ? .topTrailing : .topLeading
                                                )
                                            )
                                    )
                            }
                        }
                    }
                    .animation(
                        reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy,
                        value: controller.expanded
                    )
                    if !outgoing { Spacer(minLength: 38) }
                }
                .padding(.top, -4)
            } else {
                // Materialized zero-size anchor so SwiftUI always fires `.task(id:)` on first
                // appearance even when initial capability is `.unavailable` and preview is nil.
                Color.clear
                    .frame(width: 0, height: 0)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
        }
        .task(id: configurationKey) {
            await controller.updateConfiguration(
                isTrusted: isTrusted,
                isEnabled: captionsEnabled,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage
            )
        }
        .onChange(of: available) { _, allowed in
            if !allowed { controller.cancel() }
        }
        .onDisappear {
            controller.cancel()
        }
        .viewportSpeechCandidate(
            id: "voice-note-\(manifest.id)",
            text: viewportSpeechTextAndLang.text,
            language: viewportSpeechTextAndLang.lang,
            sourceKind: .voiceNoteCaption,
            hasReferenceAudio: true,
            loadReferenceAudio: load,
            onPracticed: { practiced in onPracticedShadow?(practiced) }
        )
        .sheet(
            isPresented: Binding(
                get: { shadowMetadata != nil },
                set: { if !$0 { shadowMetadata = nil } }
            )
        ) {
            if let metadata = shadowMetadata {
                ProsodyMirrorPracticeSheet(
                    phraseText: metadata.fullText,
                    targetLanguage: metadata.languageCode,
                    loadReferenceAudio: load,
                    onPracticed: { practiced in
                        onPracticedShadow?(practiced)
                    }
                )
            }
        }
    }

    private func instantCaptionChip(_ text: String) -> some View {
        HStack(alignment: .top, spacing: 6) {
            Image(systemName: "quote.opening")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
                .padding(.top, 2)
                .accessibilityHidden(true)
            Text(verbatim: text)
                .font(.footnote)
                .foregroundStyle(VipiDesign.ink)
                .fixedSize(horizontal: false, vertical: true)
                .multilineTextAlignment(.leading)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .frame(maxWidth: 304, alignment: .leading)
        .background(VipiDesign.surface.opacity(0.88), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityLabel(Text("Caption preview: \(text)"))
        .accessibilityIdentifier("voice-instant-caption-" + manifest.id)
    }

    private var captionTriggerButton: some View {
        Button {
            withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                controller.toggleExpanded(loadAudio: load)
            }
        } label: {
            Label(
                controller.expanded ? "Hide captions" : "Caption",
                systemImage: controller.expanded ? "captions.bubble.fill" : "captions.bubble"
            )
            .font(.caption.weight(.medium))
            .foregroundStyle(controller.expanded ? VipiDesign.accent : VipiDesign.secondary)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(VipiDesign.surface.opacity(0.92), in: Capsule())
            .overlay(
                Capsule().strokeBorder(
                    controller.expanded ? VipiDesign.accent.opacity(0.45) : VipiDesign.bubbleBorder,
                    lineWidth: 0.75
                )
            )
            .contentShape(Rectangle().inset(by: -6))
        }
        .buttonStyle(VipiPressStyle())
        .disabled(!available)
        .accessibilityLabel(Text(controller.expanded ? "Hide captions" : "Caption voice message"))
        .accessibilityIdentifier("voice-captions-toggle-" + manifest.id)
    }

    private var collapsibleCard: some View {
        let revealingOpposite = isHoldingReveal || controller.isAccessibleRevealActive
        let displayingTranslation =
            controller.hasDistinctTranslation && (controller.showingTranslation != revealingOpposite)
        let activeRevealBorder = isHoldingReveal && controller.hasDistinctTranslation
        let shadowOpacity = colorScheme == .dark ? 0.18 : 0.06

        return VStack(alignment: .leading, spacing: 8) {
            switch controller.uiState {
            case .transcribing:
                HStack(spacing: 8) {
                    ProgressView().controlSize(.mini)
                    Text("Creating captions on device…")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityIdentifier("voice-captions-loading-" + manifest.id)

            case .ready(let metadata):
                readyCardContent(metadata: metadata, displayingTranslation: displayingTranslation)

            case .failed:
                HStack(spacing: 8) {
                    Text("Captions unavailable offline.")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                    Spacer(minLength: 4)
                    Button("Try again") {
                        controller.retry(loadAudio: load)
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                    .buttonStyle(.plain)
                }
                .accessibilityIdentifier("voice-captions-failed-" + manifest.id)

            case .idle, .unavailable:
                EmptyView()
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .frame(maxWidth: 304, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(
                activeRevealBorder ? VipiDesign.accent.opacity(0.65) : VipiDesign.bubbleBorder,
                lineWidth: activeRevealBorder ? 1.25 : 0.75
            )
        )
        .shadow(color: VipiLightBubbleDepth.shadowColor.opacity(shadowOpacity), radius: 5, y: 2)
        .simultaneousGesture(
            LongPressGesture(minimumDuration: 0.24)
                .sequenced(before: DragGesture(minimumDistance: 0))
                .updating($isHoldingReveal) { value, state, _ in
                    if case .second(true, _) = value {
                        state = true
                    }
                }
        )
        .onChange(of: isHoldingReveal) { _, holding in
            if holding && controller.hasDistinctTranslation {
                VipiHaptics.immersionRevealHold()
            }
        }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: displayingTranslation)
        .accessibilityAction(named: Text(displayingTranslation ? "Show original caption" : "Show translation")) {
            if controller.hasDistinctTranslation {
                controller.isAccessibleRevealActive.toggle()
            }
        }
        .accessibilityIdentifier("voice-captions-card-" + manifest.id)
    }

    @ViewBuilder
    private func readyCardContent(metadata: VoiceTranscriptMetadata, displayingTranslation: Bool) -> some View {
        HStack(spacing: 6) {
            languageSwitchChip(currentCode: metadata.languageCode)
            Spacer(minLength: 4)
            if available && isTrusted {
                Button {
                    shadowMetadata = metadata
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "waveform")
                            .font(.caption2.weight(.semibold))
                        Text("Shadow")
                            .font(.caption2.weight(.semibold))
                    }
                    .foregroundStyle(VipiDesign.ink)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(VipiDesign.subdued, in: Capsule())
                    .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel(Text("Shadow this voice note"))
                .accessibilityIdentifier("voice-captions-shadow-" + manifest.id)
            }
            if controller.canAttemptTranslation {
                translateButton(displayingTranslation: displayingTranslation)
            }
        }

        if displayingTranslation, let translated = controller.translatedText {
            VStack(alignment: .leading, spacing: 4) {
                Text(
                    verbatim: String(localized: "Translation") + " · "
                        + VipiLanguage.named(controller.translationDestinationLanguage).localizedName
                )
                .font(.caption2.weight(.semibold))
                .foregroundStyle(VipiDesign.accent)

                ScrollView {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(verbatim: translated)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.ink)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .fixedSize(horizontal: false, vertical: true)
                        if let reading = controller.translatedReading, !reading.isEmpty {
                            Text(verbatim: reading)
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
                .scrollBounceBehavior(.basedOnSize)
                .frame(maxHeight: 144)
                .accessibilityIdentifier("voice-captions-translated-body-" + manifest.id)
            }
        } else {
            TimelineView(
                .animation(minimumInterval: reduceMotion ? 0.25 : 1.0 / 30.0, paused: !isPlayingThisNote)
            ) { _ in
                let elapsedSeconds = VoiceNotePlaybackMonitor.shared.elapsedSeconds(for: manifest.id) ?? 0
                let elapsedMs = Int64((max(0, elapsedSeconds) * 1000.0).rounded())
                let activeIndex =
                    isPlayingThisNote
                    ? VoiceTranscriptSync.activeSegmentIndex(segments: metadata.segments, elapsedMs: elapsedMs)
                    : nil
                ScrollView {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(
                            highlightedTranscript(
                                metadata.segments,
                                languageCode: metadata.languageCode,
                                activeIndex: activeIndex
                            )
                        )
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.ink)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .fixedSize(horizontal: false, vertical: true)

                        if let reading = controller.transcriptReading, !reading.isEmpty {
                            Text(verbatim: reading)
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
                .scrollBounceBehavior(.basedOnSize)
                .frame(maxHeight: 144)
                .accessibilityIdentifier("voice-captions-body-" + manifest.id)
            }
        }

        cardFooterStatus(displayingTranslation: displayingTranslation)
    }

    @ViewBuilder
    private func languageSwitchChip(currentCode: String) -> some View {
        let currentLabel = VipiLanguage.named(currentCode).localizedName
        if let alternate = controller.alternateLanguageCode {
            let altLabel = VipiLanguage.named(alternate).localizedName
            Button {
                controller.switchSpokenLanguage(loadAudio: load)
            } label: {
                HStack(spacing: 4) {
                    Text(verbatim: currentLabel)
                    Image(systemName: "arrow.left.arrow.right")
                        .font(.caption2.weight(.semibold))
                }
                .font(.caption2.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
                .padding(.horizontal, 8)
                .padding(.vertical, 3)
                .background(VipiDesign.subdued, in: Capsule())
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityLabel(Text("Switch caption language to \(altLabel)"))
            .accessibilityIdentifier("voice-captions-lang-" + manifest.id)
        } else {
            Text(verbatim: currentLabel)
                .font(.caption2.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
        }
    }

    private func translateButton(displayingTranslation: Bool) -> some View {
        Button {
            controller.toggleTranslation()
        } label: {
            HStack(spacing: 4) {
                if controller.translationState == .translating {
                    ProgressView().controlSize(.mini)
                } else {
                    Image(systemName: "character.book.closed")
                        .font(.caption2.weight(.semibold))
                }
                Text(displayingTranslation ? "Original" : "Translate")
                    .font(.caption2.weight(.semibold))
            }
            .foregroundStyle(displayingTranslation ? VipiDesign.accent : VipiDesign.ink)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(
                displayingTranslation ? VipiDesign.accent.opacity(0.14) : VipiDesign.subdued,
                in: Capsule()
            )
            .overlay(
                Capsule().strokeBorder(
                    displayingTranslation ? VipiDesign.accent.opacity(0.4) : VipiDesign.bubbleBorder,
                    lineWidth: 0.75
                )
            )
        }
        .buttonStyle(VipiPressStyle())
        .disabled(controller.translationState == .translating)
        .accessibilityLabel(Text(displayingTranslation ? "Show original caption" : "Translate caption on device"))
        .accessibilityIdentifier("voice-captions-translate-" + manifest.id)
    }

    @ViewBuilder
    private func cardFooterStatus(displayingTranslation: Bool) -> some View {
        if controller.hasDistinctTranslation {
            Text(displayingTranslation ? "Hold card to reveal original" : "Hold card to reveal meaning")
                .font(.caption2)
                .foregroundStyle(VipiDesign.secondary)
        } else if controller.showingTranslation && controller.translationState == .packNotInstalled {
            Text("Download this language pack in Languages for offline translation.")
                .font(.caption2)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
        } else if controller.showingTranslation && controller.translationState == .unavailable {
            Text("Offline translation isn’t available for this language pair.")
                .font(.caption2)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func highlightedTranscript(
        _ segments: [VoiceTranscriptSegment],
        languageCode: String,
        activeIndex: Int?
    ) -> AttributedString {
        let separator = VoiceTranscriptCatalog.usesSpacesBetweenSegments(languageCode: languageCode) ? " " : ""
        var combined = AttributedString()
        for (idx, segment) in segments.enumerated() {
            if idx > 0 && !separator.isEmpty {
                combined.append(AttributedString(separator))
            }
            var piece = AttributedString(segment.text)
            if idx == activeIndex {
                piece.backgroundColor = VipiDesign.practiceFill
                piece.foregroundColor = VipiDesign.practiceInk
            }
            combined.append(piece)
        }
        return combined
    }
}
