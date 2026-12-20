import SwiftUI
import UIKit
import VipiCore

struct FriendConversationView: View {
    @Environment(AppState.self) var state
    @Environment(\.dismiss) var dismiss
    @Environment(\.scenePhase) var scenePhase
    @Environment(\.dynamicTypeSize) var typeSize
    @Environment(\.accessibilityReduceMotion) var reduceMotion
    @State var immersion: ConversationImmersion
    @State var speech = SpeechPlayback(autoDownloadNeuralVoice: true)
    @State var voice = InlineVoiceComposer()
    @State var autoplay = ChatAutoplay()
    @State var messageObserver: UUID?
    let chat: ChatSession
    let peer: UUID
    let usesAppTranslationServices: Bool
    @State var messages: [ChatItem] = []
    @State var reactionsSnapshot: [UUID: [MessageReactions.Entry]] = [:]
    @State var quotedOriginalsSnapshot: [UUID: ChatItem] = [:]
    @State var activeDecisionsSnapshot: [DecisionViewModel] = []
    @State var activeCallMeSnapshot: CallMeActiveRecord? = nil
    @State var actionDraft = MessageActionDraft()
    @State var selectedActions: UUID?
    @State var overlayRegistry = MessageOverlayRegistry()
    @State var downloadCoordinator = LanguageSwitchDownloadCoordinator()
    @State var autoRequestedPairs: Set<TranslationPair> = []
    @State var highlightedMessage: UUID?
    @State var quoteJump: Task<Void, Never>?
    @State var supportsReactions = false
    @State var text = ""
    @State var error: String?
    @State var cameraNotice: (message: String, showSettings: Bool)?
    @State var earlierAvailable = false
    @State var loaded = false
    @State var animateMessageInsertions = false
    @State var confirmBlock = false
    @State var confirmDeleteChat = false
    @State var confirmDeleteRequest = false
    @State var confirmBlockRequest = false
    @State var dismissAfterBlockRequest = false
    @State var blockBusy = false
    @State var showSecurityNumber = false
    @State var showVoiceHelp = false
    @State var showTranslationHelp = false
    @State var showGesturesGuide = false
    @State var gesturesGuideDismissed = false
    @State var showLanguageBridge = false
    @State var showMediaDrawer = false
    @State var showSearch = false
    @State var footerMode: ConversationFooterMode = .chat
    @State var keyboardObserver = KeyboardVisibilityObserver()
    @State var collab = CollabPlansSheetRouter()
    @State var jumpBack = JumpBackStack()
    @State var unreadDigest: UnreadDigest?
    @State var savedMessageIDs: Set<UUID> = []
    @State var sendQuietlyArmed = false
    @State var qolToast: QoLToastState?
    @State var qolToastTask: Task<Void, Never>?
    @State var voiceAutoAdvance = VoiceNoteAutoAdvanceCoordinator()
    @State var reactionCornerRetired = false
    @State var translationHelpPair: TranslationPair?
    @State var showMessageStatus = false
    @State var reporting: HumanReportSelection?
    @State var choosingReport = false
    @State var copyOriginal = CopyOriginalContext(editorID: "message-input")
    @State var chosenReportMessage: ChatItem?
    @State var followingLatest = true
    @State var conversationActive = false
    @State var unseenIncoming = Set<UUID>()
    @State var timelineGeometry = DirectTimelineGeometryBox()
    @State var canAnchorBottomResize = false
    @State var notificationPrompt: NotificationPromptCoordinator.ConversationPrompt?
    @State var notificationTask: Task<Void, Never>?
    @State var foregroundResumeTask: Task<Void, Never>?
    @State var restoreNotificationFocus = false
    @Environment(\.openURL) var openURL
    @State var scrolling = false
    @State var userScrolling = false
    static let bottomScrollID = UUID(uuidString: "00000000-0000-0000-0000-000000000001")!
    @State var position = ScrollPosition(idType: UUID.self, edge: .bottom)
    @State var jumpRevision = 0
    struct ModeReadingAnchor {
        let message: UUID
        let top: CGFloat
        let mode: ImmersionMode
        let visibleIDs: Set<UUID>
    }
    @State var modeAnchor: ModeReadingAnchor?
    @State var modeAnchorTask: Task<Void, Never>?
    @State var pageAnchorID: UUID?
    @State var pageRestore: Task<Void, Never>?
    @State var viewportRestore: Task<Void, Never>?
    struct ReadingPositionAnchor: Equatable {
        let message: UUID
        let top: CGFloat
    }
    @State var readingRestore: Task<Void, Never>?
    @State var textSizeRestore: Task<Void, Never>?
    @State var textSizeAnchorID: UUID?
    @State var rejectedDraftEdit = false
    @State var headerViewport: CGFloat = 0
    @State var composing = false
    struct ActiveDirectPhoto: Identifiable {
        let id: String
        let photo: AttachmentManifest
        let senderName: String
        let timestamp: Date
        let caption: String?
    }
    @State private var activePhoto: ActiveDirectPhoto?
    @State private var voiceNotePlayback = VoiceNotePlaybackController()
    @State private var draftDebouncer: DraftPersistenceDebouncer?
    @State var composerLens = LiveComposerLensController()
    @Namespace var photoZoomNamespace
    init(chat: ChatSession, peer: UUID, immersion: ConversationImmersion? = nil) {
        self.chat = chat
        self.peer = peer
        usesAppTranslationServices = immersion == nil
        _immersion = State(initialValue: immersion ?? ConversationImmersion())
    }
    var blocked: Bool { chat.blockedPeers.contains(peer) }
    var isMessageRequest: Bool { chat.isMessageRequest(peer) }
    var canReportVisible: Bool {
        conversationActive && scenePhase == .active && !isMessageRequest && !copyOriginal.presented
            && !showSecurityNumber && !showVoiceHelp && !showTranslationHelp && !showMessageStatus
            && !showMediaDrawer && activePhoto == nil && !choosingReport && reporting == nil && !confirmBlock
            && !confirmDeleteChat && !confirmDeleteRequest && !confirmBlockRequest
    }
    func acceptMessageRequest() {
        do {
            try chat.acceptMessageRequest(peer)
            error = nil
            refresh()
            reportVisibleMessages()
        } catch {
            self.error = ChatSession.explanation(error)
        }
    }
    func deleteConversationAndDismiss() {
        Task { @MainActor in
            do {
                try await chat.deleteConversationAsync(peer)
                dismiss()
            } catch {
                self.error = String(localized: "Couldn’t delete this conversation. Please try again.")
            }
        }
    }
    func clearConversationActivity() {
        chat.composerActivity(peer, active: false)
        reportedIncoming.removeAll()
        reportedOutgoing.removeAll()
        chat.visibleMessages(peer, incoming: [], outgoing: [])
    }
    var hasReceivedMessages: Bool {
        !blocked && !isMessageRequest && messages.contains { !$0.outgoing && $0.state != "imported" }
    }
    func offerReplyNotificationsAfterSend() {
        offerConversationNotifications(trigger: .postSend)
    }
    func offerReplyNotificationsForReceivedMessage() {
        guard hasReceivedMessages else { return }
        offerConversationNotifications(trigger: .receivedMessage)
    }
    private func offerConversationNotifications(trigger: NotificationPromptCoordinator.ConversationTrigger) {
        guard !blocked, !isMessageRequest, notificationPrompt == nil else { return }
        notificationTask?.cancel()
        notificationTask = Task { @MainActor in
            if trigger == .receivedMessage {
                try? await Task.sleep(for: .milliseconds(550))
                guard !Task.isCancelled, !scrolling, !userScrolling else { return }
            }
            await PushNotifications.shared.refresh()
            guard !Task.isCancelled, conversationActive,
                autoplay.sceneActive && UIApplication.shared.applicationState == .active,
                !blocked, !isMessageRequest
            else {
                return
            }
            if trigger == .receivedMessage, scrolling || userScrolling { return }
            let notifications = PushNotifications.shared
            guard NotificationPromptCoordinator.shared.canShowConversationPrompt(notifications: notifications)
            else { return }
            if trigger == .postSend {
                _ = chat.claimReplyNotificationInvitation()
            }
            notificationPrompt = .init(targetName: chat.name(peer), trigger: trigger, isGroup: false)
        }
    }
    func dismissReplyNotifications() {
        notificationPrompt = nil
        NotificationPromptCoordinator.shared.dismiss(.conversation)
    }
    func enableReplyNotifications() {
        let notifications = PushNotifications.shared
        notificationPrompt = nil
        NotificationPromptCoordinator.shared.recordConversationHandled()
        if notifications.authorization == .denied {
            openNotificationSettings(using: openURL)
        } else {
            restoreNotificationFocus = composing
            notificationTask = Task { @MainActor in
                await notifications.enable()
                guard !Task.isCancelled, conversationActive else { return }
                if autoplay.sceneActive && UIApplication.shared.applicationState == .active, restoreNotificationFocus {
                    composing = true
                    restoreNotificationFocus = false
                }
            }
        }
    }
    var messageNotice: String? {
        // When unblocked, local composer `error` already renders once above the composer;
        // only include it in the top pill when the composer footer is hidden (`blocked`).
        let notices = [chat.notice(for: peer), blocked ? error : nil].compactMap { $0 }.filter { !$0.isEmpty }
        var distinct: [String] = []
        for notice in notices where !distinct.contains(notice) { distinct.append(notice) }
        return distinct.isEmpty ? nil : distinct.joined(separator: "\n\n")
    }
    var conversationRef: ConversationRef { .direct(peer) }
    var languageSelection: ConversationLanguageSelection {
        return .init(
            source: state.knownLanguage,
            target: chat.usesDefaultLanguage(conversationRef)
                ? state.targetLanguage : chat.targetLanguage(conversationRef),
            defaultTarget: state.targetLanguage,
            usesDefault: chat.usesDefaultLanguage(conversationRef),
            select: { chat.setConversationLanguage(conversationRef, target: $0) },
            useDefault: { chat.useDefaultConversationLanguage(conversationRef) })
    }
    func changeBlock() {
        let desired = !blocked
        blockBusy = true
        Task {
            defer { blockBusy = false }
            do {
                try await chat.setBlocked(desired, peer: peer)
                error = nil
                if desired {
                    dismiss()
                    if let groups = chat.groups {
                        Task { await groups.refresh() }
                    }
                } else {
                    refresh()
                }
            } catch is CancellationError {} catch {
                self.error = String(localized: "Couldn’t confirm the change. Check your connection and try again.")
            }
        }
    }
    private var presentedConversation: some View {
        VStack(spacing: 0) {
            if footerMode == .chat { topStatusBanner }
            VoiceNoteMiniPlayerBar(controller: voiceNotePlayback) { id in
                if let match = messages.first(where: { $0.id == id }) {
                    jumpToMessage(id: match.id, timestampMs: match.createdAt, source: .mediaDrawer)
                }
            }
            directMainContent
                .clipped()
        }
        .environment(voiceNotePlayback)
        .background {
            ConversationWaterScene(mode: state.immersionMode, motionEnabled: state.animateConversationBackground)
        }
        .background { if !usesAppTranslationServices { ConversationTranslationTask(immersion: immersion) } }
        .background { ChatReadingGestureSurface(reading: state.chatReading) }
        .background { ChatNavigationPopGuard() }
        .background { CopyOriginalAnchor(context: copyOriginal) }
        .copyOriginalProof(context: copyOriginal, autoplay: autoplay, speech: speech)
        .qualificationPendingPairBinding(autoplay: autoplay, speech: speech)
        .sheet(isPresented: $copyOriginal.presented, onDismiss: { copyOriginal.restore() }) {
            CopyOriginalPicker(choices: copyOriginal.choices)
                .copyOriginalProof(context: copyOriginal, autoplay: autoplay, speech: speech)
        }
        .overlay {
            WhatsAppMessageOverlayHost(
                selected: $selectedActions, registry: overlayRegistry, reading: state.chatReading,
                onOverlayOpened: recordReactionOverlayOpen)
        }
        .sheet(isPresented: $showTranslationHelp) {
            NavigationStack {
                LanguageDownloadView(requestedPair: translationHelpPair).toolbar {
                    ToolbarItem(placement: .confirmationAction) { Button("Done") { showTranslationHelp = false } }
                }
            }
        }
        .sheet(isPresented: $showGesturesGuide) {
            ChatGesturesGuideSheet {
                gesturesGuideDismissed = true
                ChatGesturesGuideStore.dismiss(chat.feedbackVault)
                showGesturesGuide = false
            }
        }
        .fullScreenCover(item: $activePhoto) { selected in
            ImmersionFullScreenPhotoViewer(
                photo: selected.photo,
                senderName: selected.senderName,
                timestamp: selected.timestamp,
                caption: selected.caption,
                vault: chat.vault,
                immersion: immersion,
                speech: speech,
                knownLanguage: state.knownLanguage,
                targetLanguage: languageSelection.target,
                onSplitReceipt: { receipt in
                    collab.receiptSplitSeed = receipt
                    collab.showTabSplitSheet = true
                }
            ) {
                try await chat.viewPhoto(selected.photo, peer: peer)
            }
        }
        .onGeometryChange(for: CGFloat.self) {
            $0.size.width
        } action: {
            headerViewport = $0
        }
        .navigationTitle(chat.name(peer)).navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: VipiDesign.hasNarrowPadToolbar(headerViewport) ? .topBarTrailing : .principal) {
                ConversationStreakReader(vault: chat.feedbackVault, scope: .direct, id: peer, revision: chat.revision) {
                    count in
                    ConversationHeaderActions(
                        viewportWidth: headerViewport, mode: state.immersionMode, autoplay: autoplay.enabled,
                        toggleMode: toggleMode, toggleAutoplay: toggleAutoplay, language: languageSelection,
                        onDownloadRequested: { target in
                            downloadCoordinator.request(
                                languages: [state.knownLanguage, target],
                                source: state.knownLanguage, target: target,
                                sampleTexts: messages.map(\.text))
                        }
                    ) { showsAvatar in
                        ConversationStreakLabel(
                            count: count, scope: .direct, headerName: chat.name(peer),
                            headerSubtitle: directHeaderSubtitle, compactHeaderSubtitle: directCompactHeaderSubtitle,
                            avatar: showsAvatar
                                ? ContactAvatar(
                                    peer: peer, name: chat.name(peer), size: 28, jpeg: chat.cachedAvatar(peer))
                                : nil,
                            onIdentityTap: isMessageRequest ? nil : { showLanguageBridge = true })
                    } callAction: {
                        directHeaderCallButton
                    } options: {
                        conversationOptions
                    }
                }
            }
        }
        .alert(blocked ? "Unblock \(chat.name(peer))?" : "Block \(chat.name(peer))?", isPresented: $confirmBlock) {
            Button("Cancel", role: .cancel) {}
            Button(
                LocalizedStringKey(blocked ? "Unblock" : "Block"), role: blocked ? nil : .destructive,
                action: changeBlock)
        } message: {
            Text(
                LocalizedStringKey(
                    blocked
                        ? "You can exchange new messages again. Stopped messages won’t be resent."
                        : "Messages between you will stop and this conversation will be hidden from Chats. You can manage blocked people in Settings."
                ))
        }
        .alert("Delete chat?", isPresented: $confirmDeleteChat) {
            Button("Cancel", role: .cancel) {}
            Button("Delete", role: .destructive, action: deleteConversationAndDismiss)
        } message: {
            Text(
                "Messages in this conversation will be deleted from this device. This doesn’t delete them on the other person’s device."
            )
        }
        .alert("Delete message request?", isPresented: $confirmDeleteRequest) {
            Button("Cancel", role: .cancel) {}
            Button("Delete", role: .destructive, action: deleteConversationAndDismiss)
        } message: {
            Text("This removes the messages from this device without blocking or notifying the sender.")
        }
        .sheet(
            isPresented: $confirmBlockRequest,
            onDismiss: {
                if dismissAfterBlockRequest {
                    dismissAfterBlockRequest = false
                    dismiss()
                }
            }
        ) {
            BlockMessageRequestSheet(
                chat: chat, peer: peer,
                reportableMessage: messages.last {
                    !$0.outgoing && $0.state != "imported"
                        && !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                }
            ) {
                dismissAfterBlockRequest = true
            }
        }
        .sheet(isPresented: $showSecurityNumber) { SecurityNumberView(chat: chat, peer: peer) }
        .sheet(
            isPresented: $choosingReport,
            onDismiss: {
                if let selected = chosenReportMessage {
                    chosenReportMessage = nil
                    reporting = HumanReportSelection(message: selected)
                }
            }
        ) {
            ReportMessagePicker(
                choices: messages.filter { !$0.outgoing && $0.state != "imported" }.map {
                    .init(id: $0.id.uuidString, original: $0.text)
                }
            ) { id in
                chosenReportMessage = messages.first {
                    $0.id.uuidString == id && !$0.outgoing && $0.state != "imported"
                }
            }
        }
        .sheet(item: $reporting) { selection in
            HumanReportView(chat: chat, peer: peer, evidence: selection.evidence)
        }
        .sheet(isPresented: $showMessageStatus) {
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        Text(messageNotice ?? "Your messages are up to date.")
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .accessibilityIdentifier("conversation-notice-detail")
                        if chat.changedIdentities.contains(peer) {
                            Button {
                                showMessageStatus = false
                                showSecurityNumber = true
                            } label: {
                                Label("Review changed keys", systemImage: "lock.trianglebadge.exclamationmark")
                                    .frame(minHeight: 44)
                            }
                            .buttonStyle(.borderedProminent)
                            .foregroundStyle(VipiDesign.onHighlight)
                            .accessibilityIdentifier("status-peer-identity-review")
                        }
                    }
                    .padding(24)
                }.background(VipiDesign.canvas).navigationTitle("Message status")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .confirmationAction) { Button("Done") { showMessageStatus = false } }
                    }
            }.presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $showVoiceHelp) {
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: 20) {
                        Text("Listen in your practice language").font(.title2).fontWeight(.semibold)
                        Text(speech.error ?? "Prepare the voice for the language you’re learning to listen offline.")
                        Button("Retry voices") { prepareVoices() }
                            .buttonStyle(.borderedProminent).foregroundStyle(VipiDesign.onHighlight)
                            .disabled(speech.state == .preparing)
                        if speech.state == .preparing { ProgressView("Preparing voices") }
                    }.padding(24).frame(maxWidth: .infinity, alignment: .leading)
                }
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { showVoiceHelp = false } } }
                .background(VipiDesign.canvas)
            }.presentationDetents([.medium, .large])
        }
        .safeAreaInset(edge: .bottom) { directBottomInset }
        .onChange(of: canOpenMediaDrawer) { _, allowed in
            if !allowed { footerMode = .chat }
            refreshBodySnapshots()
        }
    }
    var body: some View {
        presentedConversation
            .modifier(
                DirectMediaDrawerHostModifier(
                    chat: chat, peer: peer, isTrusted: canOpenMediaDrawer, immersion: immersion, speech: speech,
                    autoplay: autoplay, knownLanguage: state.knownLanguage, targetLanguage: languageSelection.target,
                    immersionMode: state.immersionMode, showLanguageBridge: $showLanguageBridge,
                    showMediaDrawer: $showMediaDrawer, collabContext: directCollabContext,
                    languageBridgeBuilder: { openDrawer, summary in
                        languageBridgeSheetContent(sharedMediaSummary: summary, onOpenMediaDrawer: openDrawer)
                    },
                    onJumpToMessage: jumpToDrawerMessage)
            )
            .modifier(
                DirectQoLHostModifier(
                    chat: chat, peer: peer, loaded: loaded, isTrusted: canOpenMediaDrawer,
                    showSearch: $showSearch, residentTranslations: residentSearchTranslations,
                    onSelectSearchResult: { jumpToMessage(id: $0.id, timestampMs: $0.timestampMs, source: .search) },
                    onReminderJump: { jumpToMessage(id: $0, timestampMs: $1, source: .reminder, recordAnchor: false) },
                    onRefreshSaved: reloadSavedMessages)
            )
            .modifier(
                DirectCollabHostModifier(
                    chat: chat, peer: peer, isTrusted: canOpenMediaDrawer, collab: collab,
                    collabContext: directCollabContext,
                    practiceLanguage: languageSelection.target,
                    nativeLanguage: state.knownLanguage,
                    onToast: { showQoLToast($0, openSettings: $1) },
                    onRefresh: refresh)
            )
            .immersionBrowserHost(
                immersion: immersion, speech: speech, autoplay: autoplay, knownLanguage: state.knownLanguage,
                targetLanguage: languageSelection.target, initialMode: state.immersionMode
            )
            .task(id: "\(peer)-\(isMessageRequest)") { supportsReactions = await chat.reactionSupport(peer) }
            .onChange(of: selectedActions) { _, selection in
                if selection != nil { Task { supportsReactions = await chat.reactionSupport(peer) } }
            }
            .task(
                id:
                    "\(state.knownLanguage)-\(state.targetLanguage)-\(languageSelection.target)-\(chat.translationGeneration)-\(state.immersionMode.rawValue)-\(chat.translationOwner.map{String(describing:ObjectIdentifier($0))} ?? "local")"
            ) {
                copyOriginal.abandon()
                speech.close()
                autoplay.stop(speech: speech)
                if usesAppTranslationServices {
                    chat.activateConversation(conversationRef)
                    await chat.configureTranslation(
                        pair: .init(source: state.knownLanguage, target: state.targetLanguage),
                        mode: state.immersionMode, services: state.translationServices)
                    guard let owner = chat.translationFor(conversationRef) else { return }
                    immersion = owner
                } else {
                    await immersion.configure(
                        pair: .init(source: state.knownLanguage, target: languageSelection.target),
                        mode: state.immersionMode)
                }
                prepareVoices()
                immersion.warm(messages.map { (id: $0.id.uuidString, text: $0.text) })
            }
            .onAppear {
                autoplay.sceneActive = scenePhase == .active
                downloadCoordinator.onCompleted = { Task { await immersion.refreshAvailability() } }
                gesturesGuideDismissed = ChatGesturesGuideStore.isDismissed(chat.feedbackVault)
                reactionCornerRetired = ReactionCornerHintStore.isRetired(chat.feedbackVault)
                conversationActive = true
                chat.visibleMessages(peer, incoming: [], outgoing: [])
                reportVisibleMessages()
                state.chatReading.bindPlayback(owner: autoplay.ownerID) { identity, displayed in
                    autoplay.manual(
                        identity, displayed: displayed, immersion: immersion, speech: speech,
                        onModels: {
                            translationHelpPair = $0
                            showTranslationHelp = true
                        }, onVoiceHelp: { showVoiceHelp = true })
                }
                if messageObserver == nil {
                    messageObserver = chat.observeNewMessages { event in
                        guard event.peer == peer else { return }
                        autoplay.arrived(
                            .init(id: event.id, load: event.load), immersion: immersion, speech: speech,
                            foreground: autoplay.sceneActive && UIApplication.shared.applicationState == .active)
                    }
                }
            }
            .onChange(of: messages.map(\.id), initial: true) { _, _ in
                immersion.warm(messages.map { (id: $0.id.uuidString, text: $0.text) })
            }
            .onChange(of: loaded && hasReceivedMessages, initial: true) { _, readyWithReceived in
                if readyWithReceived { offerReplyNotificationsForReceivedMessage() }
            }
            .onChange(of: blocked || isMessageRequest) { _, suppressed in
                if suppressed {
                    notificationTask?.cancel()
                    notificationTask = nil
                    notificationPrompt = nil
                }
            }
            .onChange(of: immersion.missingPairs) { _, missing in
                let configured = LanguageSwitchDownloadCoordinator.filterConfiguredPairs(
                    missing, source: state.knownLanguage, target: languageSelection.target)
                let fresh = configured.filter { !autoRequestedPairs.contains($0) }
                guard !fresh.isEmpty else { return }
                autoRequestedPairs.formUnion(fresh)
                downloadCoordinator.onCompleted = { Task { await immersion.refreshAvailability() } }
                downloadCoordinator.request(pairs: configured)
            }
            .onChange(of: immersion.revision) { _, _ in
                immersion.warm(messages.map { (id: $0.id.uuidString, text: $0.text) })
                autoplay.resume(
                    immersion: immersion, speech: speech,
                    foreground: autoplay.sceneActive && UIApplication.shared.applicationState == .active)
            }
            .onDisappear {
                if chat.closed {
                    draftDebouncer?.cancel()
                } else {
                    draftDebouncer?.flushDetached()
                }
                timelineGeometry.busyRetryTask?.cancel()
                timelineGeometry.busyRetryTask = nil
                quoteJump?.cancel()
                quoteJump = nil
                qolToastTask?.cancel()
                qolToastTask = nil
                voiceAutoAdvance.cancel()
                voiceNotePlayback.stop()
                foregroundResumeTask?.cancel()
                foregroundResumeTask = nil
                conversationActive = false
                clearConversationActivity()
                notificationTask?.cancel()
                notificationTask = nil
                notificationPrompt = nil
                restoreNotificationFocus = false
                if let messageObserver { chat.removeMessageObserver(messageObserver) }
                messageObserver = nil
                state.chatReading.unbindPlayback(owner: autoplay.ownerID)
                autoplay.stop(speech: speech)
                state.chatReading.cancelInteractions()
                copyOriginal.abandon()
                cancelPageRestoration()
                viewportRestore?.cancel()
                viewportRestore = nil
                textSizeRestore?.cancel()
                textSizeRestore = nil
                textSizeAnchorID = nil
                if !usesAppTranslationServices { immersion.close() }
                speech.close()
            }
            .onChange(of: scenePhase) { _, phase in handleScenePhaseChange(phase) }
            .onChange(of: canReportVisible) { _, _ in reportVisibleMessages() }
            .onChange(of: composing) { _, focused in if !focused { chat.composerActivity(peer, active: false) } }
            .onChange(of: state.chatReading.showingMeaning) { _, meaning in
                if meaning {
                    state.chatReading.cancelPendingPlayback()
                    autoplay.stop(speech: speech)
                }
            }
            .onChange(of: speech.state) { _, value in
                if value == .ready {
                    showVoiceHelp = false
                    autoplay.voicesReady()
                }
            }
            .neuralVoiceHotReload(target: languageSelection.target, speech: speech)
            .task { await loadConversationState() }
            .task(id: loaded) {
                if loaded && !animateMessageInsertions {
                    await Task.yield()
                    animateMessageInsertions = true
                }
            }
            .onChange(of: chat.revision) { _, _ in refresh() }
            .onChange(of: chat.changedIdentities.contains(peer)) { _, changed in
                if !changed { error = nil }
                voiceNotePlayback.handleAvailabilityChanged(chat.canViewPhoto(peer: peer))
            }
            .onChange(of: blocked) { _, _ in
                voiceNotePlayback.handleAvailabilityChanged(chat.canViewPhoto(peer: peer))
            }
            .onChange(of: text) { _, value in
                guard loaded else { return }
                ensureDraftDebouncer().schedule(value)
            }
            .onChange(of: chat.closed) { _, isClosed in
                if isClosed { draftDebouncer?.cancel() }
            }
    }

    func ensureDraftDebouncer() -> DraftPersistenceDebouncer {
        if let existing = draftDebouncer {
            if existing.scopeKey == peer { return existing }
            if chat.closed { existing.cancel() } else { existing.flushDetached() }
        }
        let targetChat = chat
        let targetPeer = peer
        let created = DraftPersistenceDebouncer(
            scopeKey: targetPeer,
            writeOffMain: { value, isCurrent in
                try await targetChat.saveComposeOffMainActor(value, peer: targetPeer, isCurrent: isCurrent)
            },
            onError: { _ in
                self.error = String(
                    localized: "This draft couldn’t be saved. Keep this conversation open and try again.")
            }
        )
        draftDebouncer = created
        return created
    }

    private func handleScenePhaseChange(_ phase: ScenePhase) {
        autoplay.sceneActive = phase == .active
        voiceNotePlayback.handleScenePhaseChanged(active: phase == .active)
        if phase != .active {
            draftDebouncer?.flushDetached()
            activePhoto = nil
            immersion.pauseForBackground()
            foregroundResumeTask?.cancel()
            foregroundResumeTask = nil
            clearConversationActivity()
            copyOriginal.abandon()
            autoplay.stop(speech: speech)
            state.chatReading.cancelInteractions()
            cancelPageRestoration()
            speech.stop()
        } else {
            if restoreNotificationFocus {
                composing = true
                restoreNotificationFocus = false
            }
            reportVisibleMessages()
            foregroundResumeTask?.cancel()
            foregroundResumeTask = Task { @MainActor in
                await PushNotifications.shared.refresh()
                guard !Task.isCancelled, conversationActive else { return }
                if PushNotifications.shared.canShowAlerts { notificationPrompt = nil }
                immersion.resumeForegroundTranslations()
                await immersion.refreshAvailability()
                guard !Task.isCancelled, conversationActive else { return }
                immersion.retryTransientTimeouts()
                prepareVoices()
            }
        }
    }

    private func loadConversationState() async {
        await refreshAsync()
        blockBusy = true
        do { try await chat.refreshBlock(peer) } catch is CancellationError {
            blockBusy = false
            return
        } catch {
            // Silent on background block-status probe; explicit user Block/Unblock still reports errors.
            _ = error
        }
        blockBusy = false
        await chat.synchronize()
    }
    @ViewBuilder func statusLabel(_ title: LocalizedStringKey, symbol: String) -> some View {
        if typeSize.isAccessibilitySize {
            Label(title, systemImage: symbol).labelStyle(.iconOnly).frame(minWidth: 44, minHeight: 44)
        } else {
            Label(title, systemImage: symbol).fixedSize(horizontal: false, vertical: true).frame(minHeight: 44)
        }
    }
    func toggleMode() {
        copyOriginal.abandon()
        autoplay.stop(speech: speech)
        state.chatReading.cancelInteractions()
        captureModeAnchor(for: state.immersionMode.next)
        state.immersionMode = state.immersionMode.next
    }
    func toggleAutoplay() {
        state.chatReading.cancelPendingPlayback()
        autoplay.toggle(
            snapshot: messages.map { .init(id: $0.id.uuidString, text: $0.text) },
            immersion: immersion, speech: speech)
    }
    func openDirectPhoto(
        id: String, photo: AttachmentManifest, senderName: String, timestamp: Date, caption: String?
    ) {
        guard chat.canViewPhoto(peer: peer) else { return }
        activePhoto = ActiveDirectPhoto(
            id: id, photo: photo, senderName: senderName, timestamp: timestamp, caption: caption)
    }

    func prepareVoices() {
        let language = languageSelection.target
        speech.prepare(source: language, target: language, warmups: [language: VipiLanguage.named(language).localName])
    }
}
