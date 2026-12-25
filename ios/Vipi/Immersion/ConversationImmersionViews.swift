import SwiftUI
@preconcurrency import Translation
import VipiCore

struct ConversationTranslationTask: View {
    let immersion: ConversationImmersion
    var body: some View {
        if let pair = immersion.activeSessionPair {
            TranslationDirectionTask(pair: pair, immersion: immersion)
                .id("\(pair.source)->\(pair.target)")
        }
    }
}

private struct TranslationDirectionTask: View {
    let pair: TranslationPair
    let immersion: ConversationImmersion
    @State private var provider: LocalTranslationProvider?
    @State private var sessionGeneration = 0
    var body: some View {
        Group {
            if provider == .bergamot {
                Color.clear.frame(width: 0, height: 0).accessibilityHidden(true)
                    .task(id: "\(pair.source)->\(pair.target)->\(sessionGeneration)") {
                        while !Task.isCancelled, let active = await immersion.waitForNextRequest(for: pair) {
                            immersion.armDeadline(for: active)
                            await immersion.translateSwahili(active)
                        }
                    }
            } else if provider == .apple {
                Color.clear.frame(width: 0, height: 0).accessibilityHidden(true)
                    .translationTask(source: pair.appleSource, target: pair.appleTarget) { session in
                        let readiness = await LocalTranslationCapability.resolve(pair)
                        guard readiness.provider == .apple, readiness.availability == .installed else {
                            if let active = immersion.activeRequest(for: pair) {
                                await immersion.finish(
                                    active, translation: nil,
                                    failure: readiness.availability == .unsupported ? .unsupported : .modelNotReady)
                            }
                            return
                        }
                        var prepared = false
                        do {
                            try await session.prepareTranslation()
                            prepared = true
                            while !Task.isCancelled, let active = await immersion.waitForNextRequest(for: pair) {
                                immersion.armDeadline(for: active)
                                let translated = try await BergamotTextGuard.translatePreservingLiterals(
                                    active.text
                                ) {
                                    try await session.translate($0).targetText
                                }
                                await immersion.finish(active, translation: translated)
                            }
                        } catch is CancellationError {
                            if let active = immersion.activeRequest(for: pair) {
                                await immersion.finish(active, translation: nil, failure: .cancelled)
                            }
                        } catch {
                            if let active = immersion.activeRequest(for: pair) {
                                await immersion.finish(
                                    active, translation: nil, failure: prepared ? .unavailable : .preparation)
                            }
                            sessionGeneration += 1
                        }
                    }
                    .id(sessionGeneration)
            } else {
                Color.clear.frame(width: 0, height: 0).accessibilityHidden(true)
            }
        }.task(id: "\(pair.source)->\(pair.target)") {
            let resolved = await LocalTranslationCapability.resolve(pair)
            guard !Task.isCancelled else { return }
            provider = resolved.provider
            if resolved.provider == .unsupported, let active = immersion.activeRequest(for: pair) {
                await immersion.finish(active, translation: nil, failure: .unsupported)
            }
        }
    }
}

/// Sent, received and Bot rows share the same full local translation path.
struct ConversationImmersionText: View {
    let text: String
    let id: String
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    let paused: Bool
    var metadata: AnyView? = nil
    let onVoiceHelp: () -> Void
    var onTranslationSetup: ((TranslationPair) -> Void)? = nil
    var onReport: (() -> Void)? = nil
    var playback: ChatAutoplay? = nil
    var accessibilityMessageContext: String? = nil
    @Environment(AppState.self) private var state
    @Environment(\.vipiOutgoingMessage) private var outgoingMessage
    @Environment(\.scenePhase) private var scenePhase
    @State private var frameBox = ImmersionTextViewAnchor()
    private func retainMountedTranslation() {
        guard frameBox.retainedIdentity != identity else { return }
        if let old = frameBox.retainedIdentity { immersion.releaseVisible(old) }
        frameBox.retainedIdentity = identity
        immersion.retainVisible(identity)
    }
    private var identity: ImmersionRequestIdentity { immersion.identity(messageID: id, text: text) }
    private struct RunKey: Equatable {
        let identity: ImmersionRequestIdentity
        let revision: Int
        let foreground: Bool
    }
    private func pendingActivation(_ start: Bool) -> Bool {
        switch immersion.phase(for: identity) {
        case .needsDownload, .unsupported:
            onTranslationSetup?(immersion.requiredPair(for: identity))
            return true
        case .quotaPaused:
            immersion.handleExplicitPausedTap(identity)
            return true
        case .failed, .timedOut:
            immersion.retry(identity)
            return false
        default: return false
        }
    }
    private func registerPending() {
        guard immersion.translation(for: identity) == nil,
            immersion.phase(for: identity) != .translating || immersion.previousModeTranslation(for: identity) == nil
        else { return }
        state.chatReading.register(.init(identity: identity, frame: frameBox.frame, activate: pendingActivation))
    }
    private var failureText: String {
        switch immersion.phase(for: identity) {
        case .needsDownload: String(localized: "Translation needs a language download.")
        case .unsupported: String(localized: "Translation isn’t supported for this language pair on this device.")
        case .timedOut: String(localized: "Translation took too long. Try again.")
        default:
            immersion.mode == .fullMessages
                ? String(localized: "Translation failed. Tap to retry.")
                : String(localized: "Couldn’t add a practice word. Tap to retry.")
        }
    }
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            let ready = immersion.translation(for: identity)
            let previous =
                immersion.phase(for: identity) == .translating ? immersion.previousModeTranslation(for: identity) : nil
            if let value = ready ?? previous {
                ImmersionBubble(
                    result: value.presentation, speech: speech, sourceLanguage: value.meaningLanguage,
                    targetLanguage: value.practiceLanguage, messageID: id, interactionPaused: paused,
                    fullReading: immersion.reading(for: value),
                    readingUnavailable: value.readingState?.status == .unavailable,
                    readingCanRetry: ready != nil && value.readingState?.canRetry == true,
                    readingRetryPending: immersion.readingRetryPending(for: identity),
                    onReadingRetry: { _ = immersion.retryReading(identity) }, embedded: true, metadata: metadata,
                    accessibilityMessageContext: accessibilityMessageContext,
                    onVoiceHelp: onVoiceHelp, originalMessage: value.original, inputLanguage: value.inputLanguage,
                    meaningText: value.meaningText,
                    onToggleLanguage: immersion.pair.source != immersion.pair.target
                        ? { immersion.toggleInputLanguage(for: identity) } : nil,
                    onReport: onReport, reading: state.chatReading, identity: identity, incremental: value.words != nil,
                    familiarWordIDs: immersion.familiarWordIDs(for: value),
                    readingsGraduated: immersion.readingsGraduated(for: value),
                    transitionFace: .init(
                        scope: immersion.displayGeneration, message: id,
                        mode: ready == nil ? immersion.mode.next : immersion.mode))
                if let failure = playback?.failure(for: id) {
                    Button {
                        state.chatReading.activate(identity)
                    } label: {
                        Text(failure).font(.subheadline).foregroundStyle(VipiDesign.messageSecondary(outgoingMessage))
                            .fixedSize(horizontal: false, vertical: true).frame(minHeight: 44, alignment: .leading)
                            .contentShape(Rectangle())
                    }.buttonStyle(.plain).padding(.horizontal, 15).accessibilityIdentifier("message-playback-retry")
                }
            } else {
                BubbleFooterColumnLayout(outgoing: outgoingMessage, spacing: 6) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(text).font(.body).fixedSize(horizontal: false, vertical: true)
                            .frame(minWidth: 44, minHeight: 24, alignment: .leading)
                            .accessibilityHint(accessibilityMessageContext ?? "")
                        if immersion.phase(for: identity) == .quotaPaused {
                            if immersion.quotaCoordinator?.showsSubtlePausedGlyph == true {
                                Button {
                                    immersion.handleExplicitPausedTap(identity, bypassSuppression: true)
                                } label: {
                                    HStack(spacing: 5) {
                                        Image(systemName: "sparkles")
                                            .font(.caption2.weight(.semibold))
                                        Text("Immersion paused")
                                            .font(.caption)
                                    }
                                    .foregroundStyle(VipiDesign.messageSecondary(outgoingMessage))
                                    .frame(minHeight: 44, alignment: .leading)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .accessibilityIdentifier("message-immersion-paused-glyph")
                            }
                        } else if immersion.phase(for: identity) != .translating {
                            Button {
                                state.chatReading.activate(identity)
                            } label: {
                                Text(failureText).font(.subheadline).fixedSize(horizontal: false, vertical: true)
                                    .frame(minHeight: 44, alignment: .leading).contentShape(Rectangle())
                            }.buttonStyle(.plain).foregroundStyle(VipiDesign.messageSecondary(outgoingMessage))
                                .accessibilityIdentifier("message-translation-retry")
                        }
                    }
                    if let metadata { metadata }
                }.padding(.horizontal, 12).padding(.top, 9).padding(.bottom, metadata == nil ? 2 : 10)
            }
        }
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: {
            frameBox.frame = $0
            registerPending()
        }
        .onAppear {
            retainMountedTranslation()
            registerPending()
        }
        .task(id: RunKey(identity: identity, revision: immersion.revision, foreground: scenePhase == .active)) {
            guard scenePhase == .active else { return }
            retainMountedTranslation()
            _ = await immersion.translatedMessage(for: identity)
        }
        .onChange(of: identity) { old, _ in
            retainMountedTranslation()
            state.chatReading.remove(old)
        }
        .onDisappear {
            if let retained = frameBox.retainedIdentity { immersion.releaseVisible(retained) }
            frameBox.retainedIdentity = nil
            state.chatReading.remove(identity)
        }
        .onChange(of: scenePhase) { _, phase in if phase != .active { state.chatReading.cancelInteractions() } }
    }
}
