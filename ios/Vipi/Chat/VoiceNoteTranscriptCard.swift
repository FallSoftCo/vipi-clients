import SwiftUI
import VipiCore

extension FriendConversationView {
    /// Unified voice note caption rendered seamlessly inside the same message bubble directly
    /// beneath the voice waveform using the exact same native immersion UX as text messages.
    @ViewBuilder func directVoiceCaptionSection(
        _ item: ChatItem,
        resolvedGrammar: (text: String, language: GrammarLanguage)?
    ) -> some View {
        let peerTrustedAndActive =
            !isMessageRequest && !blocked && !chat.changedIdentities.contains(peer) && chat.isTrustedLive(peer)
        if peerTrustedAndActive,
            let voiceAttachment = item.attachments.first(where: { $0.kind == .voice })
        {
            if item.hasVoiceOnlyPlaceholder,
                ui.overlayRegistry.inlineGrammarMessageID == item.id,
                let resolved = resolvedGrammar
            {
                let gText = resolved.text
                let gLang = resolved.language.rawValue
                GrammarZoomInlineView(
                    text: gText,
                    language: gLang,
                    messageID: item.id.uuidString,
                    speech: ui.speech,
                    allowCellularDownloads: state.allowCellularDownloads,
                    inBubble: true,
                    onExpandFull: {
                        withVipiAnimation(
                            VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            ui.overlayRegistry.grammarSheet = GrammarSheetTarget(
                                id: item.id,
                                text: gText,
                                language: gLang,
                                speech: ui.speech,
                                allowCellularDownloads: state.allowCellularDownloads
                            )
                        }
                    },
                    onCollapse: {
                        withVipiAnimation(
                            VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            ui.overlayRegistry.inlineGrammarMessageID = nil
                        }
                    }
                )
                .environment(\.vipiOutgoingMessage, item.outgoing)
                .padding(.horizontal, 6).padding(.top, 2)
                .transition(
                    reduceMotion
                        ? .opacity
                        : .opacity.combined(
                            with: .scale(
                                scale: 0.96,
                                anchor: item.outgoing ? .bottomTrailing : .bottomLeading
                            )
                        )
                )
            } else {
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
                    speech: ui.speech,
                    paused: ui.scrolling || (ui.composing && !ui.text.isEmpty),
                    onVoiceHelp: { ui.showVoiceHelp = true },
                    onTranslationSetup: { pair in
                        ui.bindDownloadCompletion()
                        ui.downloadCoordinator.request(pairs: [pair])
                    },
                    onReport: !item.outgoing && item.state != "imported"
                        ? { ui.reporting = HumanReportSelection(message: item) } : nil,
                    playback: ui.autoplay,
                    accessibilityMessageContext: messageAccessibilityContext(item),
                    onCaptionResolved: { text, _ in
                        if ui.voiceCaptionTexts[voiceAttachment.id] != text {
                            ui.voiceCaptionTexts[voiceAttachment.id] = text
                        }
                    }
                ) {
                    ui.speech.stop()
                    return try await chat.openMedia(voiceAttachment, peer: peer)
                }
            }
        }
    }
}

/// Inline voice note caption placed inside the SAME message bubble right beneath the waveform.
/// Zero nested floating card, zero "Hide captions" button, zero "Translate"/"Original" button,
/// zero language chip switcher, and zero "Hold card to reveal meaning" micro-label.
/// Uses the exact same `ConversationImmersionText` / `ImmersionBubble` immersion UX as every
/// standard message bubble (matching Deep/Shallow mode, hold to peek meaning, tap to hear,
/// pinch for grammar).
struct VoiceNoteTranscriptRow: View {
    let manifest: AttachmentManifest
    let outgoing: Bool
    let available: Bool
    let isTrusted: Bool
    let captionsEnabled: Bool
    let knownLanguage: String
    let targetLanguage: String
    let immersion: ConversationImmersion?
    let speech: SpeechPlayback?
    let paused: Bool
    let onVoiceHelp: (() -> Void)?
    let onTranslationSetup: ((TranslationPair) -> Void)?
    let onReport: (() -> Void)?
    let playback: ChatAutoplay?
    let accessibilityMessageContext: String?
    let onCaptionResolved: ((String, String) -> Void)?
    let load: @MainActor () async throws -> URL

    @StateObject private var controller: VoiceNoteTranscriptController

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
        speech: SpeechPlayback? = nil,
        paused: Bool = false,
        onVoiceHelp: (() -> Void)? = nil,
        onTranslationSetup: ((TranslationPair) -> Void)? = nil,
        onReport: (() -> Void)? = nil,
        playback: ChatAutoplay? = nil,
        accessibilityMessageContext: String? = nil,
        onCaptionResolved: ((String, String) -> Void)? = nil,
        engine: any VoiceNoteTranscriptEngine = AppleOfflineVoiceTranscriber(),
        coordinator: VoiceTranscriptCoordinator = .shared,
        load: @escaping @MainActor () async throws -> URL
    ) {
        self.manifest = manifest
        self.outgoing = outgoing
        self.available = available
        self.isTrusted = isTrusted
        self.captionsEnabled = captionsEnabled
        self.immersion = immersion
        self.knownLanguage = knownLanguage
        self.targetLanguage = targetLanguage
        self.speech = speech
        self.paused = paused
        self.onVoiceHelp = onVoiceHelp
        self.onTranslationSetup = onTranslationSetup
        self.onReport = onReport
        self.playback = playback
        self.accessibilityMessageContext = accessibilityMessageContext
        self.onCaptionResolved = onCaptionResolved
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

    private var resolvedCaption: (text: String, language: String)? {
        guard isTrusted, captionsEnabled else { return nil }
        if case .ready(let metadata) = controller.uiState {
            let trimmed = metadata.fullText.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty {
                return (trimmed, metadata.languageCode)
            }
        }
        if let preview = VoiceNoteTranscriptCore.sanitizeTranscriptPreview(manifest.transcript_preview) {
            let lang =
                VoiceNoteTranscriptCore.sanitizeTranscriptLanguage(manifest.transcript_lang)
                ?? targetLanguage
            return (preview, lang)
        }
        return nil
    }

    var body: some View {
        let caption = resolvedCaption
        Group {
            if let caption {
                unifiedImmersionCaption(text: caption.text, language: caption.language)
            } else if controller.canOfferCaptions {
                pendingCaptionControl
            } else {
                // Materialized zero-size anchor so SwiftUI always fires `.task(id:)` on first
                // appearance even when initial capability is `.unavailable` and preview is nil.
                Color.clear
                    .frame(width: 0, height: 0)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
        }
        .environment(\.vipiOutgoingMessage, outgoing)
        .task(id: configurationKey) {
            await controller.updateConfiguration(
                isTrusted: isTrusted,
                isEnabled: captionsEnabled,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage
            )
            if let caption = resolvedCaption {
                onCaptionResolved?(caption.text, caption.language)
            }
        }
        .onChange(of: controller.uiState) { _, next in
            if case .ready(let metadata) = next {
                let trimmed = metadata.fullText.trimmingCharacters(in: .whitespacesAndNewlines)
                if !trimmed.isEmpty {
                    onCaptionResolved?(trimmed, metadata.languageCode)
                }
            }
        }
        .onChange(of: available) { _, allowed in
            if !allowed { controller.cancel() }
        }
        .onDisappear {
            controller.cancel()
        }
        .viewportSpeechCandidate(
            id: "voice-note-\(manifest.id)",
            text: caption?.text ?? "",
            language: caption?.language ?? targetLanguage,
            sourceKind: .voiceNoteCaption,
            hasReferenceAudio: true,
            loadReferenceAudio: load,
            onPracticed: { @MainActor practiced in
                immersion?.recordProducedOutgoing(
                    text: practiced,
                    provenanceID: "s:" + manifest.id.lowercased()
                )
            }
        )
    }

    @ViewBuilder
    private func unifiedImmersionCaption(text: String, language: String) -> some View {
        if let immersion, let speech {
            ConversationImmersionText(
                text: text,
                id: "voice-\(manifest.id)",
                immersion: immersion,
                speech: speech,
                paused: paused,
                metadata: nil,
                onVoiceHelp: { onVoiceHelp?() },
                onTranslationSetup: onTranslationSetup,
                onReport: onReport,
                playback: playback,
                accessibilityMessageContext: accessibilityMessageContext
            )
            .accessibilityIdentifier("voice-caption-immersion-" + manifest.id)
        } else {
            ImmersionBubble(
                result: .sourceOnly(original: text, target: language),
                speech: speech,
                sourceLanguage: knownLanguage,
                targetLanguage: language,
                messageID: "voice-\(manifest.id)",
                interactionPaused: paused,
                embedded: true,
                metadata: nil,
                accessibilityMessageContext: accessibilityMessageContext,
                onVoiceHelp: onVoiceHelp,
                originalMessage: text,
                inputLanguage: language,
                onReport: onReport
            )
            .accessibilityIdentifier("voice-caption-immersion-" + manifest.id)
        }
    }

    @ViewBuilder
    private var pendingCaptionControl: some View {
        switch controller.uiState {
        case .transcribing:
            HStack(spacing: 6) {
                ProgressView().controlSize(.mini)
                Text("Creating caption…")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.messageSecondary(outgoing))
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityIdentifier("voice-caption-loading-" + manifest.id)

        case .failed:
            HStack(spacing: 8) {
                Text("Caption unavailable offline.")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.messageSecondary(outgoing))
                Button("Try again") {
                    controller.retry(loadAudio: load)
                }
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.accent)
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityIdentifier("voice-caption-failed-" + manifest.id)

        case .idle:
            Button {
                controller.toggleExpanded(loadAudio: load)
            } label: {
                Text("Caption")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.messageSecondary(outgoing))
                    .padding(.horizontal, 12)
                    .frame(minHeight: 32, alignment: .leading)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(!available)
            .accessibilityLabel(Text("Caption voice message"))
            .accessibilityIdentifier("voice-caption-request-" + manifest.id)

        case .ready, .unavailable:
            EmptyView()
        }
    }
}
