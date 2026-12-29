import CoreGraphics
import ImageIO
import SwiftUI
import UIKit
import VipiCore

/// Root overlay modifier mounted in `VipiApp` to present the Smart Destination Sheet
/// and every non-session-bound share surface (`IMMERSION_BROWSER`, `TRANSLATE_GRAMMAR`,
/// `OCR_PHOTO`, `"Me"` Quick Capture, `WAYFIND`, `IMPORT_AVATAR_PACK`, `CUSTOM_SOUND_CANDIDATE`).
struct ShareHostOverlayModifier: ViewModifier {
    let state: AppState
    let authentication: AuthenticationManager

    private var effectiveSignedIn: Bool { state.isAuthenticated || state.guestMode }
    private var effectiveGuest: Bool { (state.guestMode && !state.isAuthenticated) || authentication.isGuest }
    private var coordinator: ShareHostCoordinator { state.shareCoordinator }

    func body(content: Content) -> some View {
        content
            .sheet(
                item: Binding(get: { state.pendingShare }, set: { state.pendingShare = $0 }),
                onDismiss: {
                    coordinator.handleDestinationSheetDismissed(
                        isSignedIn: effectiveSignedIn, isGuest: effectiveGuest)
                }
            ) { manifest in
                ShareDestinationSheet(
                    manifest: manifest, isSignedIn: effectiveSignedIn, isGuest: effectiveGuest,
                    targets: ShareInboxStore.loadTrustedTargets(),
                    onDismiss: {
                        coordinator.cancelPresentedShare(id: manifest.id)
                        state.pendingShare = nil
                    },
                    onSelect: { target, destination, etiquette in
                        coordinator.queueSelection(
                            manifest: manifest, target: target, destination: destination, etiquette: etiquette)
                        state.pendingShare = nil
                    }
                )
                .onAppear { coordinator.markSheetPresented(shareID: manifest.id) }
            }
            .fullScreenCover(
                item: Binding(
                    get: { coordinator.activeBrowser },
                    set: { if $0 == nil { coordinator.dismissBrowser() } }
                )
            ) { route in
                ShareBrowserHostView(
                    url: route.url, knownLanguage: state.knownLanguage, targetLanguage: state.targetLanguage,
                    immersionMode: state.immersionMode, translationServices: state.translationServices
                ) { coordinator.dismissBrowser() }
            }
            .sheet(
                item: Binding(
                    get: { coordinator.activeTranslateGrammar },
                    set: { if $0 == nil { coordinator.dismissTranslateGrammar() } }
                )
            ) { route in
                ShareTranslateGrammarSheet(
                    route: route, knownLanguage: state.knownLanguage, targetLanguage: state.targetLanguage,
                    immersionMode: state.immersionMode, translationServices: state.translationServices,
                    onSendToTarget: { target, text, etiquette in
                        coordinator.dismissTranslateGrammar(preserveShare: true)
                        coordinator.handoffTextToConversation(
                            shareID: route.shareID, text: text, target: target, etiquette: etiquette)
                    },
                    onDismiss: { coordinator.dismissTranslateGrammar() }
                )
            }
            .fullScreenCover(
                item: Binding(
                    get: { coordinator.activeOcrPhoto },
                    set: { if $0 == nil { coordinator.dismissOcrPhoto() } }
                )
            ) { route in
                ShareOcrPhotoViewer(
                    route: route, knownLanguage: state.knownLanguage, targetLanguage: state.targetLanguage,
                    immersionMode: state.immersionMode, translationServices: state.translationServices)
            }
            .sheet(
                item: Binding(
                    get: { coordinator.activeMeCapture },
                    set: { if $0 == nil { coordinator.activeMeCapture = nil } }
                ),
                onDismiss: { coordinator.handleMeCaptureDismissed() }
            ) { route in
                ShareMeCaptureSheet(
                    route: route,
                    onPromote: { coordinator.queueMePromotion($0) },
                    onDismiss: { coordinator.dismissMeCapture() }
                )
            }
            .sheet(
                item: Binding(
                    get: { coordinator.activeSpecialTool },
                    set: { if $0 == nil { coordinator.dismissSpecialTool() } }
                )
            ) { route in
                ShareSpecialToolSheet(
                    route: route,
                    onSendText: { target, text in
                        coordinator.dismissSpecialTool(preserveShare: true)
                        coordinator.handoffTextToConversation(
                            shareID: route.shareID, text: text, target: target, etiquette: .sendNow)
                    },
                    onDismiss: { coordinator.dismissSpecialTool() }
                )
            }
            .alert(
                "Share to Vipi",
                isPresented: Binding(
                    get: { coordinator.activeNotice != nil },
                    set: { if !$0 { coordinator.activeNotice = nil } }
                )
            ) {
                Button("OK", role: .cancel) { coordinator.activeNotice = nil }
            } message: {
                Text(coordinator.activeNotice ?? "")
            }
    }
}

/// Session-bound modifier mounted in `HomeView` to keep `share-targets.json` & Direct Share
/// donations live, route 1:1 / Groups v2 handoffs directly into conversations, and present
/// `.vipihistory` imports inside `HistoryBackupView`.
struct ShareHostHomeModifier: ViewModifier {
    let chat: ChatSession?
    let groupSession: GroupsSession?
    @Binding var path: [HomeDestination]
    @Environment(AppState.self) private var state
    @Environment(AuthenticationManager.self) private var authentication

    private var rosterSyncKey: String {
        let user = chat?.userID ?? ""
        let chatRev = chat?.revision ?? 0
        let avatarRev = chat?.avatarRevision ?? 0
        let counts =
            "\(chat?.contacts.count ?? 0)-\(chat?.blockedPeers.count ?? 0)-\(chat?.changedIdentities.count ?? 0)"
        let reqCounts = "\(chat?.pendingRequestPeers.count ?? 0)-\(chat?.acceptedPeers.count ?? 0)"
        let grp = "\(groupSession?.revision ?? 0)-\(groupSession?.groups.count ?? 0)"
        let isGuest =
            (state.guestMode && !state.isAuthenticated)
            || authentication.isGuest || chat?.isGuestAccount == true
        return "\(state.isAuthenticated)-\(isGuest)-\(user)-\(chatRev)-\(avatarRev)-\(counts)-\(reqCounts)-\(grp)"
    }

    private var handoffTaskKey: String {
        let handoffID = state.shareCoordinator.pendingConversationHandoff?.id.uuidString ?? ""
        let chatReady = chat != nil && chat?.closed == false && chat?.profile != nil && chat?.ready == true
        return "\(handoffID)-\(chatReady)"
    }

    func body(content: Content) -> some View {
        content
            .task(id: rosterSyncKey) {
                let isGuest =
                    (state.guestMode && !state.isAuthenticated)
                    || authentication.isGuest || chat?.isGuestAccount == true
                ShareRosterExporter.syncFromSession(
                    chat: chat, groups: groupSession, isAuthenticated: state.isAuthenticated, isGuest: isGuest)
            }
            .onChange(of: handoffTaskKey, initial: true) { _, _ in
                guard let handoff = state.shareCoordinator.pendingConversationHandoff,
                    let chat, !chat.closed, chat.ready, let account = chat.profile?.id
                else { return }
                switch handoff.target {
                case .friend(let peer):
                    if ShareHostCoordinator.canSendToFriend(peer: peer, account: account, chat: chat),
                        path != [.friend(peer)]
                    {
                        path = [.friend(peer)]
                    }
                case .group(let groupID):
                    if ShareHostCoordinator.canSendToGroup(groupID: groupID, groups: groupSession),
                        path != [.group(groupID)]
                    {
                        path = [.group(groupID)]
                    }
                }
                // Run decoupled from `.task(id: handoffTaskKey)` because `completeConversationHandoff`
                // clears `pendingConversationHandoff = nil` before awaiting `AttachmentRepository.prepare`;
                // running inside `.task(id:)` immediately cancelled file preparation with `CancellationError`.
                let coordinator = state.shareCoordinator
                let groups = groupSession
                Task { @MainActor in
                    await coordinator.completeConversationHandoff(handoff, chat: chat, groups: groups)
                }
            }
            .sheet(
                item: Binding(
                    get: { chat != nil ? state.shareCoordinator.activeHistoryImport : nil },
                    set: { if $0 == nil { state.shareCoordinator.dismissHistoryImport() } }
                )
            ) { route in
                if let chat {
                    NavigationStack {
                        HistoryBackupView(chat: chat, initialRestoreURL: route.fileURL)
                            .toolbar {
                                ToolbarItem(placement: .cancellationAction) {
                                    Button("Done") { state.shareCoordinator.dismissHistoryImport() }
                                }
                            }
                    }
                }
            }
    }
}

private struct ShareBrowserHostView: View {
    let url: URL
    let knownLanguage: String
    let targetLanguage: String
    let immersionMode: ImmersionMode
    let onClose: () -> Void

    @State private var immersion: ConversationImmersion
    @State private var speech = SpeechPlayback()

    init(
        url: URL, knownLanguage: String, targetLanguage: String,
        immersionMode: ImmersionMode, translationServices: MessageTranslationServices,
        onClose: @escaping () -> Void
    ) {
        self.url = url
        self.knownLanguage = knownLanguage
        self.targetLanguage = targetLanguage
        self.immersionMode = immersionMode
        self.onClose = onClose
        _immersion = State(initialValue: translationServices.makeOwner())
    }

    var body: some View {
        ImmersionBrowserView(
            initialURL: url, immersion: immersion, speech: speech,
            knownLanguage: knownLanguage, targetLanguage: targetLanguage,
            initialMode: immersionMode, onClose: onClose
        )
        .task {
            await immersion.configure(pair: .init(source: knownLanguage, target: targetLanguage), mode: immersionMode)
            speech.prepare(
                source: knownLanguage, target: targetLanguage,
                warmups: [targetLanguage: VipiLanguage.named(targetLanguage).localName])
        }
        .onDisappear {
            speech.close()
            immersion.close()
        }
    }
}

private struct ShareTranslateGrammarSheet: View {
    let route: ShareHostCoordinator.TranslateGrammarRoute
    let knownLanguage: String
    let targetLanguage: String
    let immersionMode: ImmersionMode
    let onSendToTarget: (ShareTargetEntry, String, ShareEtiquetteMode) -> Void
    let onDismiss: () -> Void

    @Environment(AppState.self) private var state
    @State private var immersion: ConversationImmersion
    @State private var speech = SpeechPlayback()
    @State private var showInlineGrammar = true
    @State private var showFullGrammar = false
    @State private var showVoiceHelp = false
    @State private var copied = false

    init(
        route: ShareHostCoordinator.TranslateGrammarRoute, knownLanguage: String, targetLanguage: String,
        immersionMode: ImmersionMode, translationServices: MessageTranslationServices,
        onSendToTarget: @escaping (ShareTargetEntry, String, ShareEtiquetteMode) -> Void,
        onDismiss: @escaping () -> Void
    ) {
        self.route = route
        self.knownLanguage = knownLanguage
        self.targetLanguage = targetLanguage
        self.immersionMode = immersionMode
        self.onSendToTarget = onSendToTarget
        self.onDismiss = onDismiss
        let owner = translationServices.makeOwner()
        owner.checkoutHostTarget = .shareSheet
        owner.attachQuotaCoordinator(ImmersionQuotaCoordinator.active)
        _immersion = State(initialValue: owner)
    }

    private var resolvedGrammar: (text: String, language: GrammarLanguage)? {
        let cached = immersion.cachedTranslation(route.text, messageID: "share-\(route.shareID)")
        return GrammarLanguageDetector.resolveTarget(
            rawText: route.text,
            cachedPracticeText: cached?.practiceText,
            cachedPracticeLanguage: cached?.practiceLanguage,
            cachedInputLanguage: cached?.inputLanguage,
            targetLanguage: targetLanguage,
            knownLanguage: knownLanguage
        )
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VStack(alignment: .leading, spacing: 10) {
                        ConversationImmersionText(
                            text: route.text, id: "share-\(route.shareID)",
                            immersion: immersion, speech: speech, paused: false,
                            onVoiceHelp: { showVoiceHelp = true })
                        HStack(spacing: 12) {
                            Button {
                                UIPasteboard.general.string = route.text
                                copied = true
                            } label: {
                                Label(copied ? "Copied" : "Copy", systemImage: copied ? "checkmark" : "doc.on.doc")
                            }
                            .buttonStyle(.bordered)
                            if let sendTarget = route.sendTarget, !sendTarget.isMe {
                                Button {
                                    onSendToTarget(sendTarget, route.text, route.etiquette)
                                } label: {
                                    Label("Send", systemImage: "paperplane.fill")
                                }
                                .buttonStyle(.borderedProminent)
                                .foregroundStyle(VipiDesign.onHighlight)
                            }
                            Spacer(minLength: 0)
                        }
                    }
                    .padding(14)
                    .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(VipiDesign.outline.opacity(0.45), lineWidth: 1))

                    if let resolved = resolvedGrammar {
                        if showInlineGrammar {
                            GrammarZoomInlineView(
                                text: resolved.text,
                                language: resolved.language.rawValue,
                                messageID: "share-\(route.shareID)",
                                speech: speech,
                                allowCellularDownloads: state.allowCellularDownloads,
                                onExpandFull: { showFullGrammar = true },
                                onCollapse: { showInlineGrammar = false }
                            )
                        } else {
                            Button {
                                showInlineGrammar = true
                            } label: {
                                Label("Explore grammar & concepts", systemImage: "text.magnifyingglass")
                                    .frame(maxWidth: .infinity, minHeight: 44)
                            }
                            .buttonStyle(.bordered)
                        }
                    }
                }
                .padding(16)
            }
            .background(VipiDesign.canvas)
            .background { ConversationTranslationTask(immersion: immersion) }
            .background { ChatReadingGestureSurface(reading: state.chatReading) }
            .navigationTitle("Translate / Grammar")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done", action: onDismiss) }
            }
        }
        .sheet(isPresented: $showVoiceHelp) {
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: 20) {
                        Text("Listen in your practice language").font(.title2).fontWeight(.semibold)
                        Text(
                            speech.error
                                ?? String(
                                    localized: "Prepare the voice for the language you’re learning to listen offline.")
                        )
                        Button("Retry voices") {
                            speech.prepare(
                                source: knownLanguage, target: targetLanguage,
                                warmups: [targetLanguage: VipiLanguage.named(targetLanguage).localName])
                        }
                        .buttonStyle(.borderedProminent).foregroundStyle(VipiDesign.onHighlight)
                        .disabled(speech.state == .preparing)
                        if speech.state == .preparing { ProgressView("Preparing voices") }
                    }
                    .padding(24)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) { Button("Done") { showVoiceHelp = false } }
                }
                .background(VipiDesign.canvas)
            }
            .presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $showFullGrammar) {
            if let resolved = resolvedGrammar {
                GrammarSheetView(
                    text: resolved.text,
                    language: resolved.language.rawValue,
                    messageID: "share-\(route.shareID)",
                    speech: speech,
                    allowCellularDownloads: state.allowCellularDownloads
                ) { showFullGrammar = false }
            }
        }
        .modifier(
            ImmersionQuotaSheetModifier(
                coordinator: immersion.quotaCoordinator ?? ImmersionQuotaCoordinator.active,
                hostTarget: .shareSheet,
                visiblePausedItemIds: { ["share-\(route.shareID)"] }
            )
        )
        .task {
            immersion.checkoutHostTarget = .shareSheet
            if immersion.quotaCoordinator == nil {
                immersion.attachQuotaCoordinator(ImmersionQuotaCoordinator.active)
            }
            await immersion.configure(pair: .init(source: knownLanguage, target: targetLanguage), mode: immersionMode)
            speech.prepare(
                source: knownLanguage, target: targetLanguage,
                warmups: [targetLanguage: VipiLanguage.named(targetLanguage).localName])
        }
        .onDisappear {
            speech.close()
            immersion.close()
        }
    }
}

private struct ShareOcrPhotoViewer: View {
    let route: ShareHostCoordinator.OcrPhotoRoute
    let knownLanguage: String
    let targetLanguage: String
    let immersionMode: ImmersionMode

    @State private var immersion: ConversationImmersion
    @State private var speech = SpeechPlayback()
    @State private var labelsVisible = false
    @State private var textReadingActive = true
    @State private var model: PhotoVisionOverlayModel?
    @State private var textController: PhotoTextOverlayController?

    init(
        route: ShareHostCoordinator.OcrPhotoRoute, knownLanguage: String, targetLanguage: String,
        immersionMode: ImmersionMode, translationServices: MessageTranslationServices
    ) {
        self.route = route
        self.knownLanguage = knownLanguage
        self.targetLanguage = targetLanguage
        self.immersionMode = immersionMode
        _immersion = State(initialValue: translationServices.makeOwner())
    }

    private var displayedLabelCount: Int {
        guard labelsVisible, let tags = model?.tags, !tags.isEmpty else { return 0 }
        return tags.count
    }

    private var scriptCanRunOcr: Bool {
        if let textController { return textController.scriptSupport.canRunOcr }
        return PhotoTextOverlayLayout.assessScriptSupport(
            practiceLanguage: targetLanguage, nativeLanguage: knownLanguage
        ).canRunOcr
    }

    var body: some View {
        FullScreenPhotoViewer(
            load: { try await Self.decodePhoto(at: route.imageURL) },
            senderName: route.filename, caption: route.caption
        ) {
            HStack(spacing: 6) {
                PhotoTextReadToggleButton(
                    isActive: textReadingActive, isLoading: textController?.isLoading ?? false,
                    blockCount: textController?.resolvedBlocks.count ?? 0, canRunOcr: scriptCanRunOcr
                ) { textReadingActive.toggle() }
                PhotoVisionLabelsToggleButton(
                    labelsVisible: $labelsVisible, isAnalyzing: model?.isAnalyzing ?? false,
                    tagCount: displayedLabelCount)
            }
        } viewportOverlay: { image, viewport in
            PhotoVisionOverlayHost(
                image: image, viewport: viewport, attachmentID: "share-\(route.shareID)", vault: nil,
                immersion: immersion, speech: speech, knownLanguage: knownLanguage, targetLanguage: targetLanguage,
                labelsVisible: labelsVisible, textReadingActive: textReadingActive,
                model: $model, textController: $textController)
        }
        .background { ConversationTranslationTask(immersion: immersion) }
        .task {
            await immersion.configure(pair: .init(source: knownLanguage, target: targetLanguage), mode: immersionMode)
            speech.prepare(
                source: knownLanguage, target: targetLanguage,
                warmups: [targetLanguage: VipiLanguage.named(targetLanguage).localName])
        }
        .onDisappear {
            model?.teardown()
            model = nil
            textController?.teardown()
            textController = nil
            speech.close()
            immersion.close()
        }
    }

    private nonisolated static func decodePhoto(at url: URL) async throws -> CGImage {
        try await Task.detached(priority: .userInitiated) {
            guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
                let image = AttachmentRepository.decodeSafeThumbnail(source: source, maxPixelSize: 2048)
            else { throw MediaCryptography.Failure.invalidFile }
            return image
        }.value
    }
}
