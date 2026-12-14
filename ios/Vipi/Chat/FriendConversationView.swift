import SwiftUI
import UIKit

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
    @State var messageFrames: [UUID: CGRect] = [:]
    @State var timelineFrame = CGRect.zero
    @State var composerFrame = CGRect.zero
    @State var peerTypingFrame = CGRect.zero
    @State var viewportTopInset: CGFloat = 0
    @State var viewportContainerHeight: CGFloat = 0
    @State var reportedIncoming = Set<UUID>()
    @State var reportedOutgoing = Set<UUID>()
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
    @State var firstMessageFrame = CGRect.zero
    @State var viewportHeight: CGFloat = 0
    @State var viewportBottomInset: CGFloat = 0
    @State var viewportLeadingInset: CGFloat = 0
    @State var latestScrollY: CGFloat = 0
    @State var scrollOffset: CGFloat = 0
    struct ModeReadingAnchor {
        let message: UUID
        let top: CGFloat
        let mode: ImmersionMode
        let visibleIDs: Set<UUID>
    }
    @State var modeAnchor: ModeReadingAnchor?
    @State var modeAnchorTask: Task<Void, Never>?
    @State var pageAnchorID: UUID?
    @State var pageAnchorFrame = CGRect.zero
    @State var pageRestore: Task<Void, Never>?
    @State var viewportRestore: Task<Void, Never>?
    struct ReadingPositionAnchor: Equatable {
        let message: UUID
        let top: CGFloat
    }
    @State var readingRestore: Task<Void, Never>?
    @State var readingStableAnchors: [ReadingPositionAnchor] = []
    @State var textSizeRestore: Task<Void, Never>?
    @State var textSizeAnchorID: UUID?
    @State var textSizeAnchorFrame = CGRect.zero
    @State var rejectedDraftEdit = false
    @State var headerViewport: CGFloat = 0
    @State var composing = false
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
            && !choosingReport && reporting == nil && !confirmBlock && !confirmDeleteChat
            && !confirmDeleteRequest && !confirmBlockRequest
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
        do {
            try chat.deleteConversation(peer)
            dismiss()
        } catch {
            self.error = String(localized: "Couldn’t delete this conversation. Please try again.")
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
        let notices = [chat.notice, error].compactMap { $0 }.filter { !$0.isEmpty }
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
            topStatusBanner
            ZStack(alignment: .top) {
                timeline
                floatingGestureBanner
            }
        }
        .overlay {
            ScrollToLatestOverlay(
                visible: !followingLatest && !messages.isEmpty,
                unreadCount: unseenIncoming.count,
                onTap: jumpToLatestFromOverlay
            )
        }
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
        .sheet(isPresented: $showLanguageBridge) { languageBridgeSheetContent }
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
                                ? ContactAvatar(peer: peer, name: chat.name(peer), size: 28, jpeg: chat.avatar(peer))
                                : nil,
                            onIdentityTap: isMessageRequest ? nil : { showLanguageBridge = true })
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
                reportableMessage: messages.last { !$0.outgoing && $0.state != "imported" }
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
        .safeAreaInset(edge: .bottom) { composer }
    }
    var body: some View {
        presentedConversation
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
                    "\(state.knownLanguage)-\(state.targetLanguage)-\(chat.translationGeneration)-\(state.immersionMode.rawValue)-\(chat.translationOwner.map{String(describing:ObjectIdentifier($0))} ?? "local")"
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
                let fresh = missing.filter { !autoRequestedPairs.contains($0) }
                guard !fresh.isEmpty else { return }
                autoRequestedPairs.formUnion(fresh)
                downloadCoordinator.onCompleted = { Task { await immersion.refreshAvailability() } }
                downloadCoordinator.request(pairs: missing)
            }
            .onChange(of: immersion.revision) { _, _ in
                immersion.warm(messages.map { (id: $0.id.uuidString, text: $0.text) })
                autoplay.resume(
                    immersion: immersion, speech: speech,
                    foreground: autoplay.sceneActive && UIApplication.shared.applicationState == .active)
            }
            .onDisappear {
                quoteJump?.cancel()
                quoteJump = nil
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
            }
            .onChange(of: text) { _, value in
                guard loaded else { return }
                do { try chat.saveCompose(value, peer: peer) } catch {
                    self.error = String(
                        localized: "This draft couldn’t be saved. Keep this conversation open and try again.")
                }
            }
    }

    private func handleScenePhaseChange(_ phase: ScenePhase) {
        autoplay.sceneActive = phase == .active
        if phase != .active {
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
                await immersion.refreshAvailability()
                guard !Task.isCancelled, conversationActive else { return }
                immersion.retryTransientTimeouts()
                prepareVoices()
            }
        }
    }

    private func loadConversationState() async {
        refresh()
        blockBusy = true
        do { try await chat.refreshBlock(peer) } catch is CancellationError {
            blockBusy = false
            return
        } catch {
            self.error = String(localized: "Block status couldn’t be checked. Your last confirmed choice is saved.")
        }
        blockBusy = false
        await chat.synchronize()
    }
    var conversationOptions: some View {
        Menu {
            NavigationLink {
                LanguageDownloadView()
            } label: {
                Label("Languages", systemImage: "globe")
            }
            .accessibilityIdentifier("conversation-languages")
            Button("Copy original message", systemImage: "doc.on.doc") {
                // Firm stop even when autoplay is already OFF with manual work pending.
                cancelPageRestoration()
                viewportRestore?.cancel()
                viewportRestore = nil
                textSizeRestore?.cancel()
                textSizeRestore = nil
                copyOriginal.open(
                    messages.map { .init(id: $0.id.uuidString, original: $0.text) }, autoplay: autoplay, speech: speech,
                    reading: state.chatReading, fromMenu: true)
            }.disabled(messages.isEmpty).accessibilityIdentifier("copy-original-picker")
            Button("Message gestures", systemImage: "hand.tap") { showGesturesGuide = true }
                .accessibilityIdentifier("conversation-gestures-guide")
            Button("Verify encryption", systemImage: "lock.shield") { showSecurityNumber = true }
            if messages.contains(where: { !$0.outgoing && $0.state != "imported" }) {
                Button("Report a message", systemImage: "flag") { choosingReport = true }
                    .accessibilityIdentifier("report-message-picker")
            }
            Button("Report person", systemImage: "flag") { reporting = HumanReportSelection(message: nil) }
            Button(LocalizedStringKey(blocked ? "Unblock" : "Block"), role: blocked ? nil : .destructive) {
                if isMessageRequest {
                    confirmBlockRequest = true
                } else {
                    confirmBlock = true
                }
            }
            Button("Delete chat", systemImage: "trash", role: .destructive) {
                if isMessageRequest {
                    confirmDeleteRequest = true
                } else {
                    confirmDeleteChat = true
                }
            }
            .disabled(messages.isEmpty && !chat.threads.contains(where: { $0.peer == peer }))
            .accessibilityIdentifier("conversation-delete-chat")
        } label: {
            if blockBusy {
                ProgressView()
            } else {
                Image(systemName: "ellipsis").frame(width: 44, height: 44)
                    .background { CopyOriginalMenuCapture(context: copyOriginal) }
            }
        }.controlSize(.large).disabled(blockBusy).accessibilityLabel("Conversation options").accessibilityIdentifier(
            "conversation-options")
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
    func prepareVoices() {
        let language = languageSelection.target
        speech.prepare(source: language, target: language, warmups: [language: VipiLanguage.named(language).localName])
    }
}
