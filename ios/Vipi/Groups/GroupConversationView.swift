import SwiftUI
import UIKit
import VipiCore

struct GroupConversationView: View {
    let groups: GroupsSession
    let groupID: UUID
    let people: [ChatProfile]
    let chat: ChatSession
    let reviewIdentity: (UUID) -> Void
    @Environment(AppState.self) var state
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) var scenePhase
    @Environment(\.openURL) var openURL
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.accessibilityReduceMotion) var reduceMotion
    @State var text = ""
    @State var composing = false
    @State private var composerLens = LiveComposerLensController()
    @State var immersion: ConversationImmersion
    @State var speech = SpeechPlayback(autoDownloadNeuralVoice: true)
    @State var autoplay = ChatAutoplay()
    @State var showInfo = false
    @State private var arrivalObserver: UUID?
    @State var visibleMessages = Set<UUID>()
    @State var actionDraft = MessageActionDraft()
    @State var selectedActions: UUID?
    @State var overlayRegistry = MessageOverlayRegistry()
    @State var downloadCoordinator = LanguageSwitchDownloadCoordinator()
    @State private var autoRequestedPairs: Set<TranslationPair> = []
    @State var highlightedMessage: UUID?
    @State var voiceHelp = false
    @State var showGesturesGuide = false
    @State var gesturesGuideDismissed = false
    @State private var reactionCornerRetired = false
    @State private var translationHelp: TranslationPair?
    @State var followingLatest = true
    @State var scrolling = false
    @State private var animateMessageInsertions = false
    @State var unseenIncoming = Set<UUID>()
    @State var scrollToLatestRevision = 0
    @State private var sendFeedbackCount = 0
    @State var conversationActive = false
    @State var notificationPrompt: NotificationPromptCoordinator.ConversationPrompt?
    @State var notificationTask: Task<Void, Never>?
    @State private var foregroundResumeTask: Task<Void, Never>?
    @State var restoreNotificationFocus = false
    @State var reporting: HumanReportSelection?
    @State var blockingMember: GroupMemberBlockTarget?
    @State private var blockBusy = false
    @State private var dismissAfterBlock = false
    @State private var pendingDrawerJumpID: UUID?
    @State var activeDrawerJumpID: UUID?
    @State private var drawerJumpTask: Task<Void, Never>?
    @State var jumpBack = JumpBackStack()
    @State var unreadDigest: UnreadDigest?
    @State var didCaptureUnreadDigest = false
    @State var savedMessageIDs: Set<UUID> = []
    @State var showSearch = false
    @State var footerMode: ConversationFooterMode = .chat
    @State var keyboardObserver = KeyboardVisibilityObserver()
    @State var collab = CollabPlansSheetRouter()
    @State private var openSearchAfterInfoDismiss = false
    @State var qolToast: QoLToastState?
    @State var qolToastTask: Task<Void, Never>?
    @State var loadedMessages: [GroupMessage] = []
    @State var historyPagination = GroupHistoryPagination()
    @State var groupReactionsSnapshot: [UUID: [MessageReactions.Entry]] = [:]
    @State var groupActiveDecisionsSnapshot: [DecisionViewModel] = []
    @State var groupActiveTripsSnapshot: [TripViewModel] = []
    @State var heldMessagesSnapshot: [GroupIncoming] = []
    var group: GroupSnapshot? { groups.snapshot(groupID) }
    var messages: [GroupMessage] {
        loadedMessages.filter { !chat.blockedPeers.contains($0.sender) }
    }
    var isActiveMember: Bool { groups.isActive(groupID) && group?.role(for: groups.account) != nil }
    var isGroupUnbootstrapped: Bool { isActiveMember && groups.isUnbootstrapped(groupID) }
    private var hasReceivedMessages: Bool {
        isActiveMember && messages.contains { $0.delivery == .received && $0.sender != groups.account }
    }
    @State private var headerViewport: CGFloat = 0
    @State private var voiceNotePlayback = VoiceNotePlaybackController()
    @State private var draftDebouncer: DraftPersistenceDebouncer?
    @State private var draftLoaded = false
    @State private var isSubmittingSend = false
    @State var groupRefreshBox = GroupRefreshGenerationBox()
    static func isComposerDisabled(isGroupUnbootstrapped: Bool) -> Bool {
        isGroupUnbootstrapped
    }
    private var conversationRef: ConversationRef { .group(groupID) }
    var languageSelection: ConversationLanguageSelection {
        .init(
            source: state.knownLanguage,
            target: chat.targetLanguage(conversationRef),
            defaultTarget: chat.defaultTargetLanguage(),
            usesDefault: chat.usesDefaultLanguage(conversationRef),
            select: { chat.setConversationLanguage(conversationRef, target: $0) },
            useDefault: { chat.useDefaultConversationLanguage(conversationRef) })
    }
    @MainActor init(
        groups: GroupsSession, groupID: UUID, people: [ChatProfile], chat: ChatSession,
        reviewIdentity: @escaping (UUID) -> Void
    ) {
        self.groups = groups
        self.groupID = groupID
        self.people = people
        self.chat = chat
        self.reviewIdentity = reviewIdentity
        _immersion = State(initialValue: chat.translationFor(.group(groupID)) ?? ConversationImmersion())
    }
    private var conversationBody: some View {
        VStack(spacing: 0) {
            if footerMode == .chat {
                groupTopBannerStack
            }
            VoiceNoteMiniPlayerBar(controller: voiceNotePlayback) { id in
                jumpToGroupMessage(id, source: .mediaDrawer)
            }
            groupMainContent
                .clipped()
            VStack(spacing: 0) { conversationFooter }
                .frame(maxWidth: VipiDesign.conversationWidth).frame(maxWidth: .infinity)
                .animation(
                    reduceMotion ? VipiMotion.reducedFade : VipiMotion.smooth,
                    value: actionDraft.hasContext(for: text)
                )
                .modifier(
                    MessageComposerDraftObserver(
                        draft: actionDraft, text: text, vault: groups.store.vault,
                        conversation: conversationRef.storageKey,
                        vaultWork: groups.vaultWork))
        }
        .environment(voiceNotePlayback)
        .onChange(of: isActiveMember) { _, active in
            if !active { footerMode = .chat }
            refreshGroupBodySnapshots()
        }
        .background(VipiDesign.canvas)
        .background { ChatNavigationPopGuard() }
        .background { ConversationTranslationTask(immersion: immersion) }
        .modifier(
            GroupCollabHostModifier(
                groups: groups, group: group, chat: chat, collab: collab, collabContext: groupCollabContext,
                practiceLanguage: languageSelection.target,
                nativeLanguage: state.knownLanguage,
                onToast: { showGroupQoLToast($0) })
        )
    }
    var body: some View {
        conversationBody
            .immersionBrowserHost(
                immersion: immersion, speech: speech, autoplay: autoplay, knownLanguage: state.knownLanguage,
                targetLanguage: languageSelection.target, initialMode: state.immersionMode
            )
            .modifier(
                GroupQoLHostModifier(
                    groups: groups, groupID: groupID, chat: chat, memberDisplayName: authorName,
                    showSearch: $showSearch, residentTranslations: residentGroupSearchTranslations,
                    onSelectSearchResult: { jumpToGroupMessage($0.id, source: .search) },
                    onReminderJump: { jumpToGroupMessage($0, source: .reminder, recordAnchor: false) },
                    onRefreshSaved: reloadGroupSavedMessages)
            )
            .overlay {
                WhatsAppMessageOverlayHost(
                    selected: $selectedActions, registry: overlayRegistry, reading: state.chatReading,
                    onOverlayOpened: {
                        let opens = ReactionCornerHintStore.recordOpen(groups.store.vault)
                        reactionCornerRetired = ReactionCornerHintPolicy.isRetired(openCount: opens)
                    })
            }
            .onGeometryChange(for: CGFloat.self) {
                $0.size.width
            } action: {
                headerViewport = $0
            }
            .navigationTitle(group?.title ?? "Group").navigationBarTitleDisplayMode(.inline)
            .toolbar { groupToolbar }
            .sheet(isPresented: $showGesturesGuide) {
                ChatGesturesGuideSheet {
                    gesturesGuideDismissed = true
                    ChatGesturesGuideStore.dismiss(groups.store.vault)
                    showGesturesGuide = false
                }
            }
            .onChange(of: showInfo) { _, presented in if presented { dismissComposerForGroupInfo() } }
            .sheet(
                isPresented: $showInfo,
                onDismiss: {
                    if dismissAfterBlock {
                        dismissAfterBlock = false
                        dismiss()
                    } else if openSearchAfterInfoDismiss {
                        openSearchAfterInfoDismiss = false
                        showSearch = true
                    } else if let target = pendingDrawerJumpID {
                        pendingDrawerJumpID = nil
                        jumpToGroupMessage(target, source: .mediaDrawer)
                    }
                }
            ) {
                if let group {
                    NavigationStack {
                        GroupInfoView(
                            groups: groups, groupID: group.id, people: people, chat: chat,
                            reviewIdentity: reviewIdentity, immersion: immersion, speech: speech,
                            knownLanguage: state.knownLanguage, targetLanguage: languageSelection.target,
                            immersionMode: state.immersionMode, collabContext: groupCollabContext,
                            onJumpToMessage: { messageID in
                                pendingDrawerJumpID = messageID
                                showInfo = false
                            },
                            onOpenSearch: {
                                openSearchAfterInfoDismiss = true
                                showInfo = false
                            }
                        ) {
                            dismissAfterBlock = true
                        }
                    }
                }
            }
            .sheet(item: $reporting) { selection in
                if let targetPeer = selection.peer {
                    HumanReportView(
                        chat: chat, peer: targetPeer, peerName: selection.peerName,
                        evidence: selection.evidence, isGroupContext: true)
                }
            }
            .modifier(
                GroupMemberBlockModifier(
                    chat: chat, groups: groups, isV2: group?.isV2 == true, target: $blockingMember, busy: $blockBusy
                ) {
                    dismiss()
                }
            )
            .sheet(isPresented: $voiceHelp) {
                groupVoiceHelpSheet
            }
            .alert(
                "Language download needed",
                isPresented: Binding(get: { translationHelp != nil }, set: { if !$0 { translationHelp = nil } })
            ) {
                Button("OK", role: .cancel) { translationHelp = nil }
            } message: {
                Text("Open language settings to download the language used in this message.")
            }
            .task(
                id:
                    "\(state.knownLanguage)-\(state.targetLanguage)-\(state.immersionMode.rawValue)-\(chat.translationGeneration)"
            ) {
                chat.activateConversation(conversationRef)
                await chat.configureTranslation(
                    pair: .init(source: state.knownLanguage, target: state.targetLanguage),
                    mode: state.immersionMode, services: state.translationServices)
                guard let owner = chat.translationFor(conversationRef) else { return }
                guard !Task.isCancelled else { return }
                immersion = owner
                immersion.warm(messages.map { (id: $0.renderID, text: $0.text) })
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
            .onAppear {
                autoplay.sceneActive = scenePhase == .active
                conversationActive = true
                downloadCoordinator.onCompleted = { Task { await immersion.refreshAvailability() } }
                gesturesGuideDismissed = ChatGesturesGuideStore.isDismissed(groups.store.vault)
                reactionCornerRetired = ReactionCornerHintStore.isRetired(groups.store.vault)
                bindGroupPlayback()
                refreshGroupMessages()
                captureGroupUnreadDigestIfNeeded()
            }
            .onChange(of: groupID) { _, _ in
                bindGroupPlayback()
            }
            .onChange(of: speech.state) { _, value in
                if value == .ready {
                    voiceHelp = false
                    autoplay.voicesReady()
                }
            }
            .onChange(of: groups.revision) { _, _ in
                refreshGroupMessages()
            }
            .onChange(of: hasReceivedMessages, initial: true) { _, received in
                if received { offerGroupNotifications(trigger: .receivedMessage) }
            }
            .onChange(of: isActiveMember) { _, active in
                if !active {
                    notificationTask?.cancel()
                    notificationTask = nil
                    notificationPrompt = nil
                }
            }
            .task(id: languageSelection.target) {
                autoplay.stop(speech: speech)
                speech.close()
                let language = languageSelection.target
                speech.prepare(
                    source: language, target: language, warmups: [language: VipiLanguage.named(language).localName])
            }
            .neuralVoiceHotReload(target: languageSelection.target, speech: speech)
            .task { await startConversationTask() }
            .onChange(of: text) { _, value in
                guard draftLoaded else { return }
                ensureDraftDebouncer().schedule(value)
            }
            .onChange(of: groups.closed) { _, isClosed in
                if isClosed { draftDebouncer?.cancel() }
            }
            .onChange(of: messages) { _, value in immersion.warm(value.map { (id: $0.renderID, text: $0.text) }) }
            .onChange(of: messages) { _, _ in
                if scenePhase == .active { groups.markRead(groupID, visible: visibleMessages) }
            }
            .onChange(of: scenePhase) { _, phase in
                autoplay.sceneActive = phase == .active
                voiceNotePlayback.handleScenePhaseChanged(active: phase == .active)
                if phase != .active {
                    draftDebouncer?.flushDetached()
                    immersion.pauseForBackground()
                    foregroundResumeTask?.cancel()
                    foregroundResumeTask = nil
                    autoplay.stop(speech: speech)
                    speech.stop()
                } else {
                    if restoreNotificationFocus {
                        composing = true
                        restoreNotificationFocus = false
                    }
                    groups.markRead(groupID, visible: visibleMessages)
                    foregroundResumeTask?.cancel()
                    foregroundResumeTask = Task { @MainActor in
                        await PushNotifications.shared.refresh()
                        guard !Task.isCancelled, conversationActive else { return }
                        if PushNotifications.shared.canShowAlerts { notificationPrompt = nil }
                        immersion.resumeForegroundTranslations()
                        await immersion.refreshAvailability()
                        guard !Task.isCancelled, conversationActive else { return }
                        immersion.retryTransientTimeouts()
                    }
                }
            }
            .onDisappear { handleGroupDisappear() }
    }

    private func handleGroupDisappear() {
        if groups.closed {
            draftDebouncer?.cancel()
        } else {
            draftDebouncer?.flushDetached()
        }
        drawerJumpTask?.cancel()
        drawerJumpTask = nil
        qolToastTask?.cancel()
        qolToastTask = nil
        conversationActive = false
        foregroundResumeTask?.cancel()
        foregroundResumeTask = nil
        notificationTask?.cancel()
        notificationTask = nil
        notificationPrompt = nil
        restoreNotificationFocus = false
        if let arrivalObserver { groups.removeObserver(arrivalObserver) }
        arrivalObserver = nil
        state.chatReading.unbindPlayback(owner: autoplay.ownerID)
        voiceNotePlayback.stop()
        autoplay.stop(speech: speech)
        speech.close()
        composerLens.teardown()
        state.chatReading.cancelInteractions()
    }

    private var groupVoiceHelpSheet: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text("Listen in your practice language").font(.title2).fontWeight(.semibold)
                    Text(speech.error ?? "Prepare the voice for the language you’re learning to listen offline.")
                    Button("Retry voices") { prepareGroupVoices() }
                        .buttonStyle(.borderedProminent).foregroundStyle(VipiDesign.onHighlight)
                        .disabled(speech.state == .preparing)
                    if speech.state == .preparing { ProgressView("Preparing voices") }
                }.padding(24).frame(maxWidth: .infinity, alignment: .leading)
            }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { voiceHelp = false } }
            }
            .background(VipiDesign.canvas)
        }.presentationDetents([.medium, .large])
    }

    private func dismissComposerForGroupInfo() {
        composing = false
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }
    private func bindGroupPlayback() {
        state.chatReading.bindPlayback(owner: autoplay.ownerID) { identity, displayed in
            autoplay.manual(
                identity, displayed: displayed, immersion: immersion, speech: speech,
                onModels: { translationHelp = $0 },
                onVoiceHelp: { voiceHelp = true })
        }
    }

    private func prepareGroupVoices() {
        let language = languageSelection.target
        speech.prepare(
            source: language, target: language, warmups: [language: VipiLanguage.named(language).localName])
    }
    private func ensureDraftDebouncer() -> DraftPersistenceDebouncer {
        if let existing = draftDebouncer {
            if existing.scopeKey == groupID { return existing }
            if groups.closed { existing.cancel() } else { existing.flushDetached() }
        }
        let targetGroups = groups
        let targetGroupID = groupID
        let created = DraftPersistenceDebouncer(
            scopeKey: targetGroupID,
            writeOffMain: { value, isCurrent in
                try await targetGroups.saveDraftOffMainActor(targetGroupID, value, isCurrent: isCurrent)
            },
            onError: { error in
                targetGroups.notice = GroupsSession.explanation(error)
            }
        )
        draftDebouncer = created
        return created
    }

    private func startConversationTask() async {
        let store = groups.store
        let targetGroupID = groupID
        let storageKey = conversationRef.storageKey
        let latch = groups.closedState
        let runner = groups.vaultWork
        let generation = runner.currentGeneration
        let loadedDraft = try? await runner.run(expectedGeneration: generation) {
            guard !latch.withLock({ $0 }) else { throw CancellationError() }
            return (
                text: (try? store.preferences(targetGroupID).draft) ?? "",
                features: MessageComposerContext.saved(store.vault, conversation: storageKey)
            )
        }
        guard !Task.isCancelled, !groups.closed, let loadedDraft else { return }
        if text.isEmpty { text = loadedDraft.text }
        if actionDraft.reply == nil && actionDraft.preview == nil {
            actionDraft.restore(loadedDraft.features)
        }
        draftLoaded = true
        if let arrivalObserver { groups.removeObserver(arrivalObserver) }
        arrivalObserver = groups.observe { message in
            guard message.groupID == groupID, !chat.blockedPeers.contains(message.sender) else { return }
            guard group?.largeRoomBehavior.continuousTtsAutoplayAllowed != false else { return }
            let id = message.id
            autoplay.arrived(
                .init(id: message.renderID, load: { groups.messageOriginal(id, group: groupID) }),
                immersion: immersion, speech: speech,
                foreground: autoplay.sceneActive && UIApplication.shared.applicationState == .active)
        }
        if group?.isV2 == true || group?.isCompactSummary == true {
            await groups.syncGroupDelta(groupID)
            await groups.requestBootstrapAndQuarantineIfNeeded(groupID)
        } else {
            await groups.refresh()
        }
        await Task.yield()
        animateMessageInsertions = true
    }
    @ViewBuilder var conversationScroll: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 18) {
                    if historyPagination.hasMore {
                        Button("Earlier messages", action: loadEarlierGroupMessages)
                            .font(.footnote)
                            .padding(.horizontal, 12).padding(.vertical, 8)
                            .background(VipiDesign.surface, in: Capsule())
                            .frame(maxWidth: .infinity)
                            .accessibilityIdentifier("group-earlier-messages")
                    }
                    if messages.isEmpty {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Your group starts here").font(.title2.bold())
                            Text(
                                "Say hello. Invited people can read new messages after they join. Your language practice settings apply only to you."
                            ).font(.body)
                            Text(
                                "Tap a message to hear it · Hold to reveal · Double-tap script · Swipe to reply · Hold top corner to react"
                            )
                            .font(.caption).foregroundStyle(VipiDesign.secondary)
                        }.padding(.vertical, 24)
                    }
                    ForEach(
                        heldMessagesSnapshot.filter { !chat.blockedPeers.contains($0.sender_id) }, id: \.id
                    ) { item in
                        heldMessageRow(item)
                    }
                    let dayStarts = TimelineDayGrouping.dividerIDs(for: messages, id: \.id) {
                        Date(timeIntervalSince1970: Double($0.createdAt) / 1000)
                    }
                    let supportsGroupReactions =
                        group?.isV2 == true
                        || group?.members
                            .filter { $0.id != groups.account }
                            .allSatisfy { $0.chat_features_version == 1 } == true
                    let restingCornerHintID: UUID? =
                        reactionCornerRetired
                        ? nil
                        : messages.last { candidate in
                            let allow =
                                groups.isActive(groupID)
                                && [.accepted, .received].contains(candidate.delivery)
                                && supportsGroupReactions
                            let hasReactions = messageReactions(candidate).contains { $0.emoji != nil }
                            return allow && !hasReactions
                        }?.id
                    ForEach(messages) { message in
                        let isActionTarget = selectedActions == message.id && message.delivery != .withheld
                        VStack(alignment: .leading, spacing: 14) {
                            if let digest = unreadDigest, digest.firstUnreadMessageID == message.id {
                                UnreadDigestCard(
                                    digest: digest,
                                    onJump: { targetID, _ in
                                        jumpToGroupMessage(targetID, source: .digest)
                                    },
                                    onDismiss: {
                                        withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion) {
                                            unreadDigest = nil
                                        }
                                    }
                                )
                            }
                            if dayStarts.contains(message.id) {
                                TimelineDayDivider(
                                    date: Date(timeIntervalSince1970: Double(message.createdAt) / 1000),
                                    targetLanguage: languageSelection.target,
                                    showingMeaning: state.chatReading.showingMeaning)
                            }
                            messageRow(
                                message, proxy: proxy,
                                showRestingCornerHint: message.id == restingCornerHintID
                                    && speech.transientModeMessageID != message.renderID)
                        }
                        .zIndex(isActionTarget ? 10 : 0)
                        .vipiMessageInsertionTransition(
                            active: animateMessageInsertions,
                            outgoing: message.sender == groups.account
                        )
                    }
                    Color.clear.frame(height: 8).id("group-bottom")
                }
                .animation(
                    animateMessageInsertions ? (reduceMotion ? VipiMotion.reducedFade : VipiMotion.smooth) : nil,
                    value: messages.map(\.id)
                )
                .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 26)
                .frame(maxWidth: VipiDesign.conversationWidth).frame(maxWidth: .infinity)
            }
            .defaultScrollAnchor(.bottom, for: .initialOffset)
            .defaultScrollAnchor(followingLatest ? .bottom : nil, for: .sizeChanges)
            .scrollDismissesKeyboard(.interactively).background {
                ChatReadingGestureSurface(reading: state.chatReading)
            }
            .onScrollPhaseChange { _, phase in
                scrolling = phase.isScrolling
                if phase == .interacting || phase == .tracking {
                    state.chatReading.setCornerArmingMessage(nil)
                }
            }
            .onScrollGeometryChange(for: CGSize.self) { geometry in
                let remaining =
                    geometry.contentSize.height + geometry.contentInsets.bottom - geometry.contentOffset.y
                    - geometry.visibleRect.height
                return CGSize(width: geometry.visibleRect.height, height: remaining)
            } action: { old, new in
                let nearBottom = new.height <= 44
                if scrolling || nearBottom {
                    followingLatest = nearBottom
                    if nearBottom { unseenIncoming.removeAll() }
                    jumpBack.clearIfReached(visibleMessageIDs: visibleMessages, nearBottom: nearBottom)
                }
                if abs(old.width - new.width) > 0.5, followingLatest, !scrolling, !messages.isEmpty {
                    Task { @MainActor in
                        await Task.yield()
                        guard followingLatest, !scrolling, !messages.isEmpty else { return }
                        proxy.scrollTo("group-bottom", anchor: .bottom)
                    }
                }
            }
            .onChange(of: messages.map(\.id)) { oldIDs, newIDs in
                guard animateMessageInsertions, !followingLatest else { return }
                let added = Set(newIDs).subtracting(oldIDs)
                guard !added.isEmpty else { return }
                unseenIncoming.formUnion(
                    messages.filter { added.contains($0.id) && $0.sender != groups.account }.map(\.id)
                )
            }
            .onChange(of: messages.last?.id) { oldID, newID in
                scrollToNewest(proxy, oldLastID: oldID, newLastID: newID)
            }
            .onChange(of: scrollToLatestRevision) { _, _ in
                withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                    proxy.scrollTo("group-bottom", anchor: .bottom)
                }
            }
            .onChange(of: activeDrawerJumpID) { _, target in
                guard let target else { return }
                activeDrawerJumpID = nil
                guard messages.contains(where: { $0.id == target }) else { return }
                drawerJumpTask?.cancel()
                highlightedMessage = target
                drawerJumpTask = Task { @MainActor in
                    do { try await Task.sleep(for: .milliseconds(35)) } catch { return }
                    guard !Task.isCancelled else { return }
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                        proxy.scrollTo(target, anchor: .center)
                    }
                    try? await Task.sleep(for: .milliseconds(1200))
                    if !Task.isCancelled && highlightedMessage == target {
                        highlightedMessage = nil
                    }
                    drawerJumpTask = nil
                }
            }
        }
    }
    private func scrollToNewest(_ proxy: ScrollViewProxy, oldLastID: UUID?, newLastID: UUID?) {
        guard let newLastID, followingLatest else { return }
        if oldLastID != nil && animateMessageInsertions {
            withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                proxy.scrollTo("group-bottom", anchor: .bottom)
            }
        } else {
            proxy.scrollTo(newLastID, anchor: .bottom)
        }
    }
    @ViewBuilder private var conversationFooter: some View {
        if groups.isActive(groupID), group?.role(for: groups.account) != nil {
            if footerMode == .chat {
                let windowHeight = ComposerLayoutPolicy.currentWindowHeight()
                let showPrompt =
                    notificationPrompt != nil && !PushNotifications.shared.canShowAlerts
                    && !(composing
                        && (typeSize.isAccessibilitySize || ComposerLayoutPolicy.isCompactHeight(windowHeight)))
                let showContext = actionDraft.hasContext(for: text)
                if showPrompt || showContext {
                    ScrollView(.vertical, showsIndicators: true) {
                        VStack(spacing: 8) {
                            if showPrompt, let prompt = notificationPrompt {
                                ReplyNotificationInvitation(
                                    previews: chat.previewsOutsideApp,
                                    denied: PushNotifications.shared.authorization == .denied,
                                    busy: PushNotifications.shared.busy, prompt: prompt,
                                    notify: enableGroupNotifications, dismiss: dismissGroupNotifications)
                            }
                            if showContext {
                                MessageComposerContext(
                                    draft: actionDraft, text: text, name: authorName, vault: groups.store.vault,
                                    conversation: conversationRef.storageKey,
                                    vaultWork: groups.vaultWork
                                )
                                .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
                            }
                        }
                    }
                    .scrollBounceBehavior(.basedOnSize)
                    .frame(maxHeight: ComposerLayoutPolicy.maxNoticeStackHeight(containerHeight: windowHeight))
                    .fixedSize(horizontal: false, vertical: true)
                }
                groupFooterModeBar
                groupComposer
            } else if showGroupFooterModeBar {
                Divider().overlay(VipiDesign.separator)
                groupFooterModeBar
                    .padding(.vertical, 4)
            }
        } else {
            Text("You’re no longer in this group. Saved messages remain on this device.")
                .font(.body).padding()
        }
    }
    @ViewBuilder private func heldMessageRow(_ item: GroupIncoming) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Message waiting for encryption review").font(.headline)
            Text(
                "Confirm this sender’s encryption details to open their saved message. It is kept securely on this device."
            ).font(.body)
            Button("Review sender’s encryption details") { reviewIdentity(item.sender_id) }
            Button("Try opening saved message") { groups.retryHeld(groupID) }
        }.padding(16).background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 18))
    }
    @ViewBuilder private var groupComposer: some View {
        let composerDisabled = Self.isComposerDisabled(isGroupUnbootstrapped: isGroupUnbootstrapped)
        HStack(alignment: .bottom, spacing: 10) {
            GroupComposerAttachMenu(
                disabled: composerDisabled,
                onPlanTrip: {
                    composing = false
                    collab.showNewTripSheet = true
                },
                onSharedList: {
                    composing = false
                    collab.showNewChecklistSheet = true
                },
                onFindTime: {
                    composing = false
                    collab.showNewAvailabilitySheet = true
                },
                onSplitTab: {
                    composing = false
                    collab.showTabSplitSheet = true
                }
            )
            LiveComposerLensInput(
                text: $text,
                placeholder: state.immersionMode == .fullMessages
                    ? AmbientChromeLocale.composerPlaceholder(
                        for: languageSelection.target,
                        fallback: String(localized: "Message the group")
                    )
                    : String(localized: "Message the group"),
                focus: $composing,
                maximumBytes: ConversationHistory.maximumDraftBytes,
                rejected: {},
                controller: composerLens,
                immersion: immersion,
                speech: speech,
                speechScopeID: "group-\(groupID.uuidString.lowercased())",
                enabled: !composerDisabled,
                accessibilityIdentifier: "group-message-input",
                minimumHeight: 48,
                cornerRadius: 23
            )
            Button("Send") {
                guard !isSubmittingSend, let group else { return }
                isSubmittingSend = true
                let draft = text
                let debouncer = ensureDraftDebouncer()
                debouncer.cancelAndClear()
                let prepared = composerLens.consumePreparedPreview(for: draft)
                Task { @MainActor in
                    defer { isSubmittingSend = false }
                    if await groups.send(
                        group, text: draft, features: actionDraft.composed(draft),
                        onEnqueued: { message in
                            if let prepared {
                                immersion.seedOutgoingTranslation(prepared, messageID: message.renderID)
                            }
                        }
                    ) {
                        sendFeedbackCount += 1
                        composerLens.didSend()
                        if text == draft {
                            withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                                text = ""
                                actionDraft.reset()
                            }
                            debouncer.persistCleared()
                        }
                        followingLatest = true
                        unseenIncoming.removeAll()
                        jumpBack.dismiss()
                        offerGroupNotifications(trigger: .postSend)
                    } else if !draft.isEmpty && text == draft {
                        debouncer.schedule(draft)
                    }
                }
            }
            .buttonStyle(VipiPressStyle())
            .sensoryFeedback(VipiHaptics.sendCommit, trigger: sendFeedbackCount)
            .font(.headline).frame(minWidth: 52, minHeight: 48)
            .disabled(
                composerDisabled || isSubmittingSend || text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
        }.padding().background(VipiDesign.canvas)
    }
    @ToolbarContentBuilder private var groupToolbar: some ToolbarContent {
        ToolbarItem(placement: VipiDesign.hasNarrowPadToolbar(headerViewport) ? .topBarTrailing : .principal) {
            ConversationStreakReader(vault: groups.store.vault, scope: .group, id: groupID, revision: groups.revision) {
                count in
                ConversationHeaderActions(
                    viewportWidth: headerViewport, mode: state.immersionMode, autoplay: autoplay.enabled,
                    toggleMode: toggleMode, toggleAutoplay: toggleAutoplay, language: languageSelection,
                    onDownloadRequested: { target in
                        downloadCoordinator.onCompleted = { Task { await immersion.refreshAvailability() } }
                        downloadCoordinator.request(
                            languages: [state.knownLanguage, target],
                            source: state.knownLanguage, target: target,
                            sampleTexts: messages.map(\.text))
                    }
                ) { _ in
                    let summary = chat.groupLanguageSummary(group: group, mode: state.immersionMode)
                    let countMembers = group?.effectiveMemberCount ?? 0
                    ConversationStreakLabel(
                        count: count, scope: .group, headerName: group?.title ?? String(localized: "Group"),
                        headerSubtitle: PeerLearningCopy.groupHeaderSubtitle(
                            memberCount: countMembers, languageCount: summary.distinctLanguageCount, compact: false),
                        compactHeaderSubtitle: PeerLearningCopy.groupHeaderSubtitle(
                            memberCount: countMembers, languageCount: summary.distinctLanguageCount, compact: true),
                        onIdentityTap: {
                            composing = false
                            showInfo = true
                        })
                } options: {
                    Button {
                        composing = false
                        showInfo = true
                    } label: {
                        Image(systemName: "person.3").resizable().scaledToFit()
                            .frame(width: 22, height: 20)
                            .frame(width: 44, height: 44).contentShape(Rectangle())
                    }
                    .accessibilityLabel("Group info")
                    .accessibilityIdentifier("conversation-group-info")
                }
            }
        }
    }
}
