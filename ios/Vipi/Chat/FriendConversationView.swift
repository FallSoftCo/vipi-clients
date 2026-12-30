import SwiftUI
import UIKit
import VipiCore

struct FriendConversationView: View {
    @Environment(AppState.self) var state
    @Environment(\.dismiss) var dismiss
    @Environment(\.scenePhase) var scenePhase
    @Environment(\.dynamicTypeSize) var typeSize
    @Environment(\.accessibilityReduceMotion) var reduceMotion
    @Environment(\.vipiThemeId) var themeId
    @State private var uiStorage: FriendConversationUIState
    var ui: FriendConversationUIState { uiStorage }
    let chat: ChatSession
    let peer: UUID
    let usesAppTranslationServices: Bool
    @Environment(\.openURL) var openURL
    static let bottomScrollID = UUID(uuidString: "00000000-0000-0000-0000-000000000001")!
    struct ModeReadingAnchor {
        let message: UUID
        let top: CGFloat
        let mode: ImmersionMode
        let visibleIDs: Set<UUID>
    }
    struct ReadingPositionAnchor: Equatable {
        let message: UUID
        let top: CGFloat
    }
    struct ActiveDirectPhoto: Identifiable {
        let id: String
        let photo: AttachmentManifest
        let senderName: String
        let timestamp: Date
        let caption: String?
    }
    @Namespace var photoZoomNamespace
    init(chat: ChatSession, peer: UUID, immersion: ConversationImmersion? = nil) {
        self.chat = chat
        self.peer = peer
        usesAppTranslationServices = immersion == nil
        _uiStorage = State(
            initialValue: FriendConversationUIState(immersion: immersion ?? ConversationImmersion()))
    }
    var blocked: Bool { chat.blockedPeers.contains(peer) }
    var isMessageRequest: Bool { chat.isMessageRequest(peer) }
    var canReportVisible: Bool {
        ui.conversationActive && scenePhase == .active && !isMessageRequest && !ui.copyOriginal.presented
            && !ui.showSecurityNumber && !ui.showVoiceHelp && !ui.showTranslationHelp && !ui.showMessageStatus
            && !ui.showMediaDrawer && ui.activePhoto == nil && !ui.choosingReport && ui.reporting == nil
            && !ui.confirmBlock && !ui.confirmDeleteChat && !ui.confirmDeleteRequest && !ui.confirmBlockRequest
    }
    func acceptMessageRequest() {
        do {
            try chat.acceptMessageRequest(peer)
            ui.error = nil
            refresh()
            reportVisibleMessages()
        } catch {
            ui.error = ChatSession.explanation(error)
        }
    }
    func deleteConversationAndDismiss() {
        Task { @MainActor in
            do {
                try await chat.deleteConversationAsync(peer)
                dismiss()
            } catch {
                ui.error = String(localized: "Couldn’t delete this conversation. Please try again.")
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
        !blocked && !isMessageRequest && ui.messages.contains { !$0.outgoing && $0.state != "imported" }
    }
    func offerReplyNotificationsAfterSend() {
        offerConversationNotifications(trigger: .postSend)
    }
    func offerReplyNotificationsForReceivedMessage() {
        guard hasReceivedMessages else { return }
        offerConversationNotifications(trigger: .receivedMessage)
    }
    static func shouldShowComposerNotificationPrompt(
        blocked: Bool,
        isMessageRequest: Bool,
        isGuestAccount: Bool,
        hasPrompt: Bool,
        canShowAlerts: Bool,
        suppressForCompactKeyboard: Bool
    ) -> Bool {
        !blocked && !isMessageRequest && !isGuestAccount && hasPrompt && !canShowAlerts && !suppressForCompactKeyboard
    }
    private func offerConversationNotifications(trigger: NotificationPromptCoordinator.ConversationTrigger) {
        guard !blocked, !isMessageRequest, !chat.isGuestAccount, ui.notificationPrompt == nil else { return }
        ui.notificationTask?.cancel()
        ui.notificationTask = Task { @MainActor in
            if trigger == .receivedMessage {
                try? await Task.sleep(for: .milliseconds(550))
                guard !Task.isCancelled, !ui.scrolling, !ui.userScrolling else { return }
            }
            await PushNotifications.shared.refresh()
            guard !Task.isCancelled, ui.conversationActive,
                ui.autoplay.sceneActive && UIApplication.shared.applicationState == .active,
                !blocked, !isMessageRequest, !chat.isGuestAccount
            else {
                return
            }
            if trigger == .receivedMessage, ui.scrolling || ui.userScrolling { return }
            let notifications = PushNotifications.shared
            guard NotificationPromptCoordinator.shared.canShowConversationPrompt(notifications: notifications)
            else { return }
            if trigger == .postSend {
                _ = chat.claimReplyNotificationInvitation()
            }
            ui.notificationPrompt = .init(targetName: chat.name(peer), trigger: trigger, isGroup: false)
        }
    }
    func dismissReplyNotifications() {
        ui.notificationPrompt = nil
        NotificationPromptCoordinator.shared.dismiss(.conversation)
    }
    func enableReplyNotifications() {
        let notifications = PushNotifications.shared
        ui.notificationPrompt = nil
        NotificationPromptCoordinator.shared.recordConversationHandled()
        if notifications.authorization == .denied {
            openNotificationSettings(using: openURL)
        } else {
            ui.restoreNotificationFocus = ui.composing
            ui.notificationTask = Task { @MainActor in
                await notifications.enable()
                guard !Task.isCancelled, ui.conversationActive else { return }
                if ui.autoplay.sceneActive && UIApplication.shared.applicationState == .active,
                    ui.restoreNotificationFocus
                {
                    ui.composing = true
                    ui.restoreNotificationFocus = false
                }
            }
        }
    }
    var messageNotice: String? {
        let notices = [chat.notice(for: peer), ui.error].compactMap { $0 }.filter { !$0.isEmpty }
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
        ui.blockBusy = true
        Task {
            defer { ui.blockBusy = false }
            do {
                try await chat.setBlocked(desired, peer: peer)
                ui.error = nil
                if desired {
                    dismiss()
                    if let groups = chat.groups {
                        Task { await groups.refresh() }
                    }
                } else {
                    refresh()
                }
            } catch is CancellationError {} catch {
                ui.error = String(localized: "Couldn’t confirm the change. Check your connection and try again.")
            }
        }
    }
    @ViewBuilder
    private var directChatTopChrome: some View {
        let inputs = resolveDirectHorizonInputs(
            chat: chat, peer: peer, isMessageRequest: isMessageRequest, blocked: blocked)
        let quietCue = resolveDirectPeerQuietCue(
            chat: chat, peer: peer, isMessageRequest: isMessageRequest, blocked: blocked)
        let activeCallController = chat.voiceCalls
        let activeCallInChat: ActiveVoiceCall? = {
            guard let controller = activeCallController,
                InChatCallPolicy.isCallActiveInChat(controller: controller, peer: peer)
            else { return nil }
            return controller.activeCall
        }()
        ParticipantChatHorizonHeaderView(
            selfUserId: inputs.selfUserId,
            selfDisplayName: inputs.selfDisplayName,
            selfPlaceId: inputs.selfPlaceId,
            selfActiveBuildingId: inputs.selfActiveBuildingId,
            selfMirrorIdentity: inputs.selfMirrorIdentity,
            participants: inputs.participants,
            inCall: activeCallInChat != nil,
            peerQuietCue: quietCue,
            onTapPeerQuietBadge: (!isMessageRequest && !blocked && !chat.isGuestAccount)
                ? {
                    ui.composing = false
                    ui.showEtiquetteSheet = true
                } : nil,
            collapseSignal: ui.horizonCollapseSignal,
            topSafeAreaInset: ui.topSafeAreaInset,
            callOverlay: (activeCallController != nil && activeCallInChat != nil)
                ? AnyView(
                    InChatCallHorizonOverlay(
                        controller: activeCallController!,
                        call: activeCallInChat!,
                        reduceMotion: reduceMotion,
                        onVerifySAS: { ui.showSecurityNumber = true }
                    )
                ) : nil,
            onPublishBroadcast: { content, store in
                await CircleBroadcastPublisher.publish(
                    content: content, chat: chat, store: store,
                    selfId: inputs.selfUserId, selfName: inputs.selfDisplayName)
            },
            onSyncBroadcasts: { store in
                await CircleBroadcastPublisher.sync(chat: chat, store: store, force: true)
            },
            onDownloadVoiceCiphertext: {
                CircleBroadcastPublisher.makeVoiceCiphertextDownloader(for: chat)
            },
            onPublishRealVoicePostcard: { sourceURL, durationMs, waveform, store in
                await CircleBroadcastPublisher.publishVoicePostcardMedia(
                    sourceURL: sourceURL, durationMs: durationMs, waveform: waveform,
                    chat: chat, store: store, selfId: inputs.selfUserId, selfName: inputs.selfDisplayName)
            },
            onRoutePrivateDmReply: { peerId, stub, store in
                CircleBroadcastPublisher.dispatchPrivateDmReply(
                    peerId: peerId, stub: stub, chat: chat, store: store)
            }
        ) {
            HorizonFloatingBackButton { dismiss() }
        } identityControl: {
            HorizonFloatingIdentityPill {
                ui.showContactProfile = true
            } content: {
                ContactAvatar(
                    peer: peer, name: chat.name(peer), size: 28, jpeg: chat.cachedAvatar(peer))
                Text(chat.name(peer))
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
        } trailingControls: {
            HorizonCompactThreadControlsView(
                mode: state.immersionMode,
                autoplay: ui.autoplay.enabled,
                toggleMode: toggleMode,
                toggleAutoplay: toggleAutoplay,
                language: languageSelection,
                onDownloadRequested: { target in
                    ui.bindDownloadCompletion()
                    ui.downloadCoordinator.request(
                        languages: [state.knownLanguage, target],
                        source: state.knownLanguage, target: target,
                        sampleTexts: ui.messages.map(\.text))
                }
            )
            directHeaderCallButton
                .frame(width: 28, height: 32)
            conversationOptions
                .frame(width: 28, height: 32)
        }
        if ui.footerMode == .chat {
            topStatusBanner
        }
    }
    private var presentedConversation: some View {
        ZStack {
            Color.clear
                .onGeometryChange(for: CGFloat.self) {
                    $0.safeAreaInsets.top
                } action: { inset in
                    if ui.topSafeAreaInset == nil || abs((ui.topSafeAreaInset ?? 0) - inset) > 0.5 {
                        ui.topSafeAreaInset = inset
                    }
                }
                .accessibilityHidden(true)
            VStack(spacing: 0) {
                directChatTopChrome
                    .zIndex(2)
                VoiceNoteMiniPlayerBar(controller: ui.voiceNotePlayback) { id in
                    if let match = ui.messages.first(where: { $0.id == id }) {
                        jumpToMessage(id: match.id, timestampMs: match.createdAt, source: .mediaDrawer)
                    }
                }
                .zIndex(2)
                directMainContent
                    .clipped()
                    .zIndex(0)
            }
            .ignoresSafeArea(edges: .top)
        }
        .environment(ui.voiceNotePlayback)
        .background {
            ConversationWallpaperBackdropView(
                mode: state.immersionMode,
                motionEnabled: state.animateConversationBackground
            )
        }
        .background { if !usesAppTranslationServices { ConversationTranslationTask(immersion: ui.immersion) } }
        .background { ChatReadingGestureSurface(reading: state.chatReading) }
        .background { ChatNavigationPopGuard() }
        .background { CopyOriginalAnchor(context: ui.copyOriginal) }
        .copyOriginalProof(context: ui.copyOriginal, autoplay: ui.autoplay, speech: ui.speech)
        .qualificationPendingPairBinding(autoplay: ui.autoplay, speech: ui.speech)
        .sheet(isPresented: Bindable(ui).copyOriginal.presented, onDismiss: { ui.copyOriginal.restore() }) {
            CopyOriginalPicker(choices: ui.copyOriginal.choices)
                .copyOriginalProof(context: ui.copyOriginal, autoplay: ui.autoplay, speech: ui.speech)
        }
        .overlay {
            WhatsAppMessageOverlayHost(
                selected: Bindable(ui).selectedActions, registry: ui.overlayRegistry, reading: state.chatReading,
                onOverlayOpened: recordReactionOverlayOpen)
        }
        .onPreferenceChange(ImmersionToggleFramePreferenceKey.self) { frame in
            if ui.immersionToggleFrame != frame { ui.immersionToggleFrame = frame }
        }
        .overlay {
            DeepImmersionHeaderTooltipHost(
                tracker: ui.deepStuckTracker,
                mode: state.immersionMode,
                blocked: blocked,
                isMessageRequest: isMessageRequest,
                hasVisibleForeignMessage: coachTargetMessageID != nil,
                isRevealing: state.chatReading.revealing,
                anchorFrame: ui.immersionToggleFrame,
                defaults: .standard,
                onSwitchToShallow: {
                    captureModeAnchor(for: .incremental)
                    state.immersionMode = .incremental
                },
                onDismissed: {
                    state.gestureCoach.markDeepImmersionTooltipDismissed()
                }
            )
        }
        .sheet(isPresented: Bindable(ui).showTranslationHelp) {
            NavigationStack {
                LanguageDownloadView(requestedPair: ui.translationHelpPair).toolbar {
                    ToolbarItem(placement: .confirmationAction) { Button("Done") { ui.showTranslationHelp = false } }
                }
            }
        }
        .fullScreenCover(item: Bindable(ui).activePhoto) { selected in
            ImmersionFullScreenPhotoViewer(
                photo: selected.photo,
                senderName: selected.senderName,
                timestamp: selected.timestamp,
                caption: selected.caption,
                vault: chat.vault,
                immersion: ui.immersion,
                speech: ui.speech,
                knownLanguage: state.knownLanguage,
                targetLanguage: languageSelection.target,
                onSplitReceipt: { receipt in
                    ui.collab.receiptSplitSeed = receipt
                    ui.collab.showTabSplitSheet = true
                }
            ) {
                try await chat.viewPhoto(selected.photo, peer: peer)
            }
        }
        .onGeometryChange(for: CGFloat.self) {
            $0.size.width
        } action: {
            if ui.headerViewport != $0 { ui.headerViewport = $0 }
        }
        .navigationTitle(chat.name(peer)).navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .navigationBar)
        .alert(
            blocked ? "Unblock \(chat.name(peer))?" : "Block \(chat.name(peer))?",
            isPresented: Bindable(ui).confirmBlock
        ) {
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
        .alert("Delete chat?", isPresented: Bindable(ui).confirmDeleteChat) {
            Button("Cancel", role: .cancel) {}
            Button("Delete", role: .destructive, action: deleteConversationAndDismiss)
        } message: {
            Text(
                "Messages in this conversation will be deleted from this device. This doesn’t delete them on the other person’s device."
            )
        }
        .alert("Delete message request?", isPresented: Bindable(ui).confirmDeleteRequest) {
            Button("Cancel", role: .cancel) {}
            Button("Delete", role: .destructive, action: deleteConversationAndDismiss)
        } message: {
            Text("This removes the messages from this device without blocking or notifying the sender.")
        }
        .sheet(
            isPresented: Bindable(ui).confirmBlockRequest,
            onDismiss: {
                if ui.dismissAfterBlockRequest {
                    ui.dismissAfterBlockRequest = false
                    dismiss()
                }
            }
        ) {
            BlockMessageRequestSheet(
                chat: chat, peer: peer,
                reportableMessage: ui.messages.last {
                    !$0.outgoing && $0.state != "imported"
                        && !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                }
            ) {
                ui.dismissAfterBlockRequest = true
            }
        }
        .sheet(isPresented: Bindable(ui).showSecurityNumber) { SecurityNumberView(chat: chat, peer: peer) }
        .sheet(isPresented: Bindable(ui).showEtiquetteSheet) { etiquetteSendSheet }
        .fullScreenCover(isPresented: Bindable(ui).showCustomSoundSheet) {
            CustomSoundPickerSheet(chat: chat, mode: .peerControl(peer: peer, peerName: chat.name(peer)))
        }
        .sheet(
            isPresented: Bindable(ui).choosingReport,
            onDismiss: {
                if let selected = ui.chosenReportMessage {
                    ui.chosenReportMessage = nil
                    ui.reporting = HumanReportSelection(message: selected)
                }
            }
        ) {
            ReportMessagePicker(
                choices: ui.messages.filter { !$0.outgoing && $0.state != "imported" }.map {
                    .init(id: $0.id.uuidString, original: $0.text)
                }
            ) { id in
                ui.chosenReportMessage = ui.messages.first {
                    $0.id.uuidString == id && !$0.outgoing && $0.state != "imported"
                }
            }
        }
        .sheet(item: Bindable(ui).reporting) { selection in
            HumanReportView(chat: chat, peer: peer, evidence: selection.evidence)
        }
        .sheet(isPresented: Bindable(ui).showMessageStatus) {
            messageStatusSheet
        }
        .sheet(isPresented: Bindable(ui).showVoiceHelp) {
            voiceHelpSheet
        }
        .sheet(isPresented: Bindable(ui).showGuestClaimSheet) {
            OnboardingAccountSheet(claimingGuest: true, clearLoginHint: ui.guestClaimClearLoginHint)
        }
        .sheet(isPresented: Bindable(ui).showContactProfile) {
            contactProfileSheetContent()
        }
        .safeAreaInset(edge: .bottom) { directBottomInset }
        .onChange(of: canOpenMediaDrawer) { _, allowed in
            if !allowed { ui.footerMode = .chat }
            refreshBodySnapshots()
        }
    }
    private var messageStatusSheet: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text(messageNotice ?? "Your messages are up to date.")
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .accessibilityIdentifier("conversation-notice-detail")
                    if chat.changedIdentities.contains(peer) {
                        Button {
                            ui.showMessageStatus = false
                            ui.showSecurityNumber = true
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
                    ToolbarItem(placement: .confirmationAction) { Button("Done") { ui.showMessageStatus = false } }
                }
        }.presentationDetents([.medium, .large])
    }

    private var voiceHelpSheet: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text("Listen in your practice language").font(.title2).fontWeight(.semibold)
                    Text(ui.speech.error ?? "Prepare the voice for the language you’re learning to listen offline.")
                    Button("Retry voices") { retryVoices() }
                        .buttonStyle(.borderedProminent).foregroundStyle(VipiDesign.onHighlight)
                        .disabled(ui.speech.state == .preparing)
                    if ui.speech.state == .preparing { ProgressView("Preparing voices") }
                }.padding(24).frame(maxWidth: .infinity, alignment: .leading)
            }
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { ui.showVoiceHelp = false } } }
            .background(VipiDesign.canvas)
        }.presentationDetents([.medium, .large])
    }
    var body: some View {
        presentedConversation
            .modifier(
                DirectMediaDrawerHostModifier(
                    chat: chat, peer: peer, isTrusted: canOpenMediaDrawer, immersion: ui.immersion, speech: ui.speech,
                    autoplay: ui.autoplay, knownLanguage: state.knownLanguage, targetLanguage: languageSelection.target,
                    immersionMode: state.immersionMode, showLanguageBridge: Bindable(ui).showLanguageBridge,
                    showMediaDrawer: Bindable(ui).showMediaDrawer, collabContext: directCollabContext,
                    languageBridgeBuilder: { openDrawer, summary in
                        languageBridgeSheetContent(sharedMediaSummary: summary, onOpenMediaDrawer: openDrawer)
                    },
                    onJumpToMessage: jumpToDrawerMessage)
            )
            .modifier(
                DirectQoLHostModifier(
                    chat: chat, peer: peer, loaded: ui.loaded, isTrusted: canOpenMediaDrawer,
                    showSearch: Bindable(ui).showSearch, residentTranslations: residentSearchTranslations,
                    onSelectSearchResult: { jumpToMessage(id: $0.id, timestampMs: $0.timestampMs, source: .search) },
                    onReminderJump: { jumpToMessage(id: $0, timestampMs: $1, source: .reminder, recordAnchor: false) },
                    onRefreshSaved: reloadSavedMessages)
            )
            .modifier(
                DirectCollabHostModifier(
                    chat: chat, peer: peer, isTrusted: canOpenMediaDrawer, collab: ui.collab,
                    collabContext: directCollabContext,
                    practiceLanguage: languageSelection.target,
                    nativeLanguage: state.knownLanguage,
                    onToast: { showQoLToast($0, openSettings: $1) },
                    onRefresh: refresh)
            )
            .immersionBrowserHost(
                immersion: ui.immersion, speech: ui.speech, autoplay: ui.autoplay, knownLanguage: state.knownLanguage,
                targetLanguage: languageSelection.target, initialMode: state.immersionMode
            )
            .task(id: "\(peer)-\(isMessageRequest)") { ui.supportsReactions = await chat.reactionSupport(peer) }
            .task(id: peer) {
                if chat.isGuestPeer(peer) {
                    _ = await chat.refreshGuestPeerProfileIfDue(peer)
                }
            }
            .onChange(of: ui.selectedActions) { _, selection in
                if selection != nil { Task { ui.supportsReactions = await chat.reactionSupport(peer) } }
            }
            .task(
                id:
                    "\(state.knownLanguage)-\(state.targetLanguage)-\(languageSelection.target)-\(chat.translationGeneration)-\(state.immersionMode.rawValue)-\(chat.translationOwner.map{String(describing:ObjectIdentifier($0))} ?? "local")"
            ) {
                ui.copyOriginal.abandon()
                ui.speech.close()
                ui.autoplay.stop(speech: ui.speech)
                if usesAppTranslationServices {
                    chat.activateConversation(conversationRef)
                    await chat.configureTranslation(
                        pair: .init(source: state.knownLanguage, target: state.targetLanguage),
                        mode: state.immersionMode, services: state.translationServices)
                    guard !Task.isCancelled, let owner = chat.translationFor(conversationRef) else { return }
                    ui.immersion = owner
                    if owner.availability != .installed {
                        await owner.refreshAvailability()
                    }
                } else {
                    await ui.immersion.configure(
                        pair: .init(source: state.knownLanguage, target: languageSelection.target),
                        mode: state.immersionMode)
                    await ui.immersion.refreshAvailability()
                }
                guard !Task.isCancelled else { return }
                let resolvedTarget = languageSelection.target
                if SlangTranslationAugmenter.canonicalLanguage(state.knownLanguage)
                    != SlangTranslationAugmenter.canonicalLanguage(resolvedTarget)
                {
                    SlangPackStore.shared.prefetchBestEffort(
                        languages: [state.knownLanguage, resolvedTarget, "en"],
                        allowCellular: CellularDownloadPreference.isAllowed()
                    )
                }
                prepareVoices()
                ui.immersion.warm(
                    ui.messages.filter { !$0.hasMediaOnlyPlaceholder }.map { (id: $0.id.uuidString, text: $0.text) })
            }
            .onAppear {
                ui.autoplay.sceneActive = scenePhase == .active
                ui.bindDownloadCompletion()
                ui.reactionCornerRetired = ReactionCornerHintStore.isRetired(chat.feedbackVault)
                state.gestureCoach.reloadFromDefaults()
                state.chatReading.onForeignTap = { [weak ui] in ui?.deepStuckTracker.recordForeignTap() }
                ui.conversationActive = true
                chat.visibleMessages(peer, incoming: [], outgoing: [])
                reportVisibleMessages()
                state.chatReading.bindPlayback(owner: ui.autoplay.ownerID) { identity, displayed in
                    ui.autoplay.manual(
                        identity, displayed: displayed, immersion: ui.immersion, speech: ui.speech,
                        onModels: {
                            ui.translationHelpPair = $0
                            ui.showTranslationHelp = true
                        }, onVoiceHelp: handleManualVoiceHelp)
                }
                if ui.messageObserver == nil {
                    ui.messageObserver = chat.observeNewMessages { event in
                        guard event.peer == peer else { return }
                        ui.autoplay.arrived(
                            .init(id: event.id, load: event.load), immersion: ui.immersion, speech: ui.speech,
                            foreground: ui.autoplay.sceneActive && UIApplication.shared.applicationState == .active)
                    }
                }
            }
            .onChange(of: ui.messages.map(\.id), initial: true) { _, _ in
                ui.immersion.warm(
                    ui.messages.filter { !$0.hasMediaOnlyPlaceholder }.map { (id: $0.id.uuidString, text: $0.text) })
                evaluateDirectWalkieAutoplay(ui.messages, isLoaded: ui.loaded)
            }
            .onChange(of: ui.loaded) { _, loaded in
                if loaded { evaluateDirectWalkieAutoplay(ui.messages, isLoaded: true) }
            }
            .onChange(of: ui.loaded && hasReceivedMessages, initial: true) { _, readyWithReceived in
                if readyWithReceived { offerReplyNotificationsForReceivedMessage() }
            }
            .onChange(of: blocked || isMessageRequest) { _, suppressed in
                if suppressed {
                    ui.notificationTask?.cancel()
                    ui.notificationTask = nil
                    ui.notificationPrompt = nil
                }
            }
            .onChange(of: ui.immersion.missingPairs) { _, missing in
                let configured = LanguageSwitchDownloadCoordinator.filterConfiguredPairs(
                    missing, source: state.knownLanguage, target: languageSelection.target)
                let fresh = configured.filter { !ui.autoRequestedPairs.contains($0) }
                guard !fresh.isEmpty else { return }
                ui.autoRequestedPairs.formUnion(fresh)
                ui.bindDownloadCompletion()
                ui.downloadCoordinator.request(pairs: configured)
            }
            .onChange(of: ui.immersion.revision) { _, _ in
                ui.immersion.warm(
                    ui.messages.filter { !$0.hasMediaOnlyPlaceholder }.map { (id: $0.id.uuidString, text: $0.text) })
                ui.autoplay.resume(
                    immersion: ui.immersion, speech: ui.speech,
                    foreground: ui.autoplay.sceneActive && UIApplication.shared.applicationState == .active)
            }
            .onDisappear {
                if chat.closed {
                    ui.draftDebouncer?.cancel()
                } else {
                    ui.draftDebouncer?.flushDetached()
                }
                ui.draftDebouncer = nil
                ui.downloadCoordinator.onCompleted = nil
                ui.timelineGeometry.busyRetryTask?.cancel()
                ui.timelineGeometry.busyRetryTask = nil
                ui.quoteJump?.cancel()
                ui.quoteJump = nil
                ui.qolToastTask?.cancel()
                ui.qolToastTask = nil
                ui.voiceAutoAdvance.cancel()
                ui.voiceNotePlayback.stop()
                ui.foregroundResumeTask?.cancel()
                ui.foregroundResumeTask = nil
                ui.conversationActive = false
                clearConversationActivity()
                ui.notificationTask?.cancel()
                ui.notificationTask = nil
                ui.notificationPrompt = nil
                ui.restoreNotificationFocus = false
                if let observer = ui.messageObserver { chat.removeMessageObserver(observer) }
                ui.messageObserver = nil
                state.chatReading.unbindPlayback(owner: ui.autoplay.ownerID)
                state.chatReading.onForeignTap = nil
                ui.autoplay.stop(speech: ui.speech)
                state.chatReading.cancelInteractions()
                ui.copyOriginal.abandon()
                cancelPageRestoration()
                ui.viewportRestore?.cancel()
                ui.viewportRestore = nil
                ui.textSizeRestore?.cancel()
                ui.textSizeRestore = nil
                ui.textSizeAnchorID = nil
                if !usesAppTranslationServices { ui.immersion.close() }
                ui.speech.close()
            }
            .onChange(of: scenePhase) { _, phase in handleScenePhaseChange(phase) }
            .onChange(of: canReportVisible) { _, _ in reportVisibleMessages() }
            .onChange(of: ui.composing) { _, focused in if !focused { chat.composerActivity(peer, active: false) } }
            .onChange(of: state.chatReading.showingMeaning) { _, meaning in
                if meaning {
                    state.chatReading.cancelPendingPlayback()
                    ui.autoplay.stop(speech: ui.speech)
                }
            }
            .onChange(of: ui.speech.state) { _, value in
                if value == .ready, ui.speech.error == nil {
                    ui.showVoiceHelp = false
                    ui.userRequestedVoiceAction = false
                    ui.autoplay.voicesReady()
                }
            }
            .neuralVoiceHotReload(target: languageSelection.target, speech: ui.speech)
            .task { await loadConversationState() }
            .task(id: ui.loaded) {
                if ui.loaded && !ui.animateMessageInsertions {
                    await Task.yield()
                    ui.animateMessageInsertions = true
                }
            }
            .onChange(of: chat.revision) { _, _ in refresh() }
            .onChange(of: chat.changedIdentities.contains(peer)) { _, changed in
                if !changed { ui.error = nil }
                ui.voiceNotePlayback.handleAvailabilityChanged(chat.canViewPhoto(peer: peer))
            }
            .onChange(of: blocked) { _, _ in
                ui.voiceNotePlayback.handleAvailabilityChanged(chat.canViewPhoto(peer: peer))
            }
            .onChange(of: ui.text) { _, value in
                guard ui.loaded else { return }
                ensureDraftDebouncer().schedule(value)
            }
            .onChange(of: chat.closed) { _, isClosed in
                if isClosed { ui.draftDebouncer?.cancel() }
            }
    }

    private func handleManualVoiceHelp() {
        ui.userRequestedVoiceAction = true
        ui.showVoiceHelp = true
    }

    func ensureDraftDebouncer() -> DraftPersistenceDebouncer {
        if let existing = ui.draftDebouncer {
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
            onError: { [weak ui = uiStorage] _ in
                ui?.error = String(
                    localized: "This draft couldn’t be saved. Keep this conversation open and try again.")
            }
        )
        ui.draftDebouncer = created
        return created
    }

    private func handleScenePhaseChange(_ phase: ScenePhase) {
        ui.autoplay.sceneActive = phase == .active
        ui.voiceNotePlayback.handleScenePhaseChanged(active: phase == .active)
        if phase != .active {
            ui.draftDebouncer?.flushDetached()
            ui.activePhoto = nil
            ui.immersion.pauseForBackground()
            ui.foregroundResumeTask?.cancel()
            ui.foregroundResumeTask = nil
            clearConversationActivity()
            ui.copyOriginal.abandon()
            ui.autoplay.stop(speech: ui.speech)
            state.chatReading.cancelInteractions()
            cancelPageRestoration()
            ui.speech.stop()
        } else {
            if ui.restoreNotificationFocus {
                ui.composing = true
                ui.restoreNotificationFocus = false
            }
            reportVisibleMessages()
            ui.foregroundResumeTask?.cancel()
            ui.foregroundResumeTask = Task { @MainActor in
                await PushNotifications.shared.refresh()
                guard !Task.isCancelled, ui.conversationActive else { return }
                if PushNotifications.shared.canShowAlerts { ui.notificationPrompt = nil }
                ui.immersion.resumeForegroundTranslations()
                await ui.immersion.refreshAvailability()
                guard !Task.isCancelled, ui.conversationActive else { return }
                ui.immersion.retryTransientTimeouts()
                prepareVoices()
            }
        }
    }

    private func loadConversationState() async {
        await refreshAsync()
        if chat.isGuestAccount {
            await chat.refreshGuestOutboundCountAsync(peer: peer)
        }
        ui.blockBusy = true
        do { try await chat.refreshBlock(peer) } catch is CancellationError {
            ui.blockBusy = false
            return
        } catch {
            // Silent on background block-status probe; explicit user Block/Unblock still reports errors.
            _ = error
        }
        ui.blockBusy = false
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
        ui.deepStuckTracker.recordDismissed()
        ui.copyOriginal.abandon()
        ui.autoplay.stop(speech: ui.speech)
        state.chatReading.cancelInteractions()
        captureModeAnchor(for: state.immersionMode.next)
        state.immersionMode = state.immersionMode.next
    }
    func toggleAutoplay() {
        state.chatReading.cancelPendingPlayback()
        if !ui.autoplay.enabled, ui.speech.state == .unavailable {
            ui.userRequestedVoiceAction = true
        }
        ui.autoplay.toggle(
            snapshot: ui.messages.map { .init(id: $0.id.uuidString, text: $0.text) },
            immersion: ui.immersion, speech: ui.speech)
    }
    func openDirectPhoto(
        id: String, photo: AttachmentManifest, senderName: String, timestamp: Date, caption: String?
    ) {
        guard chat.canViewPhoto(peer: peer) else { return }
        ui.activePhoto = ActiveDirectPhoto(
            id: id, photo: photo, senderName: senderName, timestamp: timestamp, caption: caption)
    }

    func prepareVoices() {
        let language = languageSelection.target
        ui.speech.prepare(
            source: language, target: language, warmups: [language: VipiLanguage.named(language).localName])
    }

    func retryVoices() {
        let language = languageSelection.target
        ui.speech.retryVoices(
            source: language, target: language, warmups: [language: VipiLanguage.named(language).localName])
    }
}
