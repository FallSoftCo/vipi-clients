import AVFoundation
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
    @State private var uiStorage: GroupConversationUIState
    @State private var showGroupWalkie = false
    var ui: GroupConversationUIState { uiStorage }
    var group: GroupSnapshot? { groups.snapshot(groupID) }
    var messages: [GroupMessage] {
        ui.loadedMessages.filter { !chat.blockedPeers.contains($0.sender) }
    }
    var isActiveMember: Bool { groups.isActive(groupID) && group?.role(for: groups.account) != nil }
    var isGroupUnbootstrapped: Bool { isActiveMember && groups.isUnbootstrapped(groupID) }
    private var hasReceivedMessages: Bool {
        isActiveMember && messages.contains { $0.delivery == .received && $0.sender != groups.account }
    }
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
        _uiStorage = State(
            initialValue: GroupConversationUIState(
                immersion: chat.translationFor(.group(groupID)) ?? ConversationImmersion()))
    }
    @ViewBuilder
    private var groupHorizonHeader: some View {
        let inputs = resolveGroupHorizonInputs(
            chat: chat, group: group, selfAccount: groups.account, isActiveMember: isActiveMember)
        let summary = chat.groupLanguageSummary(group: group, mode: state.immersionMode)
        let countMembers = group?.effectiveMemberCount ?? 0
        let groupTitle = group?.title ?? String(localized: "Group")
        ParticipantChatHorizonHeaderView(
            selfUserId: inputs.selfUserId,
            selfDisplayName: inputs.selfDisplayName,
            selfPlaceId: inputs.selfPlaceId,
            selfActiveBuildingId: inputs.selfActiveBuildingId,
            selfMirrorIdentity: inputs.selfMirrorIdentity,
            participants: inputs.participants,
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
            HorizonFloatingIdentityPill(hasSubtitle: true) {
                ui.composing = false
                ui.showInfo = true
            } content: {
                ContactAvatar(peer: groupID, name: groupTitle, size: 28)
                VStack(alignment: .leading, spacing: -1) {
                    Text(groupTitle)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(1)
                        .truncationMode(.tail)
                    if let subtitle = PeerLearningCopy.groupHeaderSubtitle(
                        memberCount: countMembers,
                        languageCount: summary.distinctLanguageCount,
                        compact: true
                    ), !subtitle.isEmpty {
                        Text(subtitle)
                            .font(.system(size: 10.5))
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                    }
                }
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
                        sampleTexts: messages.map(\.text))
                }
            )
            Button {
                ui.composing = false
                ui.showInfo = true
            } label: {
                Image(systemName: "person.3")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 28, height: 32)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Group info")
            .accessibilityIdentifier("conversation-group-info")
        }
    }
    private var conversationBody: some View {
        VStack(spacing: 0) {
            groupHorizonHeader
            if ui.footerMode == .chat {
                groupTopBannerStack
            }
            VoiceNoteMiniPlayerBar(controller: ui.voiceNotePlayback) { id in
                jumpToGroupMessage(id, source: .mediaDrawer)
            }
            groupMainContent
                .clipped()
            VStack(spacing: 0) { conversationFooter }
                .frame(maxWidth: VipiDesign.conversationWidth).frame(maxWidth: .infinity)
                .animation(
                    reduceMotion ? VipiMotion.reducedFade : VipiMotion.smooth,
                    value: ui.actionDraft.hasContext(for: ui.text)
                )
                .modifier(
                    MessageComposerDraftObserver(
                        draft: ui.actionDraft, text: ui.text, vault: groups.store.vault,
                        conversation: conversationRef.storageKey,
                        vaultWork: groups.vaultWork))
        }
        .ignoresSafeArea(edges: .top)
        .environment(ui.voiceNotePlayback)
        .onChange(of: isActiveMember) { _, active in
            if !active { ui.footerMode = .chat }
            refreshGroupBodySnapshots()
        }
        .background(VipiDesign.canvas)
        .background { ChatNavigationPopGuard() }
        .background { ConversationTranslationTask(immersion: ui.immersion) }
        .modifier(
            GroupCollabHostModifier(
                groups: groups, group: group, chat: chat, collab: ui.collab, collabContext: groupCollabContext,
                practiceLanguage: languageSelection.target,
                nativeLanguage: state.knownLanguage,
                onToast: { showGroupQoLToast($0) })
        )
    }
    var body: some View {
        conversationBody
            .immersionBrowserHost(
                immersion: ui.immersion, speech: ui.speech, autoplay: ui.autoplay, knownLanguage: state.knownLanguage,
                targetLanguage: languageSelection.target, initialMode: state.immersionMode
            )
            .modifier(
                GroupQoLHostModifier(
                    groups: groups, groupID: groupID, chat: chat, memberDisplayName: authorName,
                    showSearch: Bindable(ui).showSearch, residentTranslations: residentGroupSearchTranslations,
                    onSelectSearchResult: { jumpToGroupMessage($0.id, source: .search) },
                    onReminderJump: { jumpToGroupMessage($0, source: .reminder, recordAnchor: false) },
                    onRefreshSaved: reloadGroupSavedMessages)
            )
            .overlay {
                WhatsAppMessageOverlayHost(
                    selected: Bindable(ui).selectedActions, registry: ui.overlayRegistry, reading: state.chatReading,
                    onOverlayOpened: {
                        let opens = ReactionCornerHintStore.recordOpen(groups.store.vault)
                        ui.reactionCornerRetired = ReactionCornerHintPolicy.isRetired(openCount: opens)
                    })
            }
            .onGeometryChange(for: CGFloat.self) {
                $0.size.width
            } action: {
                if ui.headerViewport != $0 { ui.headerViewport = $0 }
            }
            .navigationTitle(group?.title ?? "Group").navigationBarTitleDisplayMode(.inline)
            .toolbar(.hidden, for: .navigationBar)
            .sheet(isPresented: Bindable(ui).showGesturesGuide) {
                ChatGesturesGuideSheet {
                    ui.gesturesGuideDismissed = true
                    ChatGesturesGuideStore.dismiss(groups.store.vault)
                    ui.showGesturesGuide = false
                }
            }
            .onChange(of: ui.showInfo) { _, presented in if presented { dismissComposerForGroupInfo() } }
            .sheet(
                isPresented: Bindable(ui).showInfo,
                onDismiss: {
                    if ui.dismissAfterBlock {
                        ui.dismissAfterBlock = false
                        dismiss()
                    } else if ui.openSearchAfterInfoDismiss {
                        ui.openSearchAfterInfoDismiss = false
                        ui.showSearch = true
                    } else if let target = ui.pendingDrawerJumpID {
                        ui.pendingDrawerJumpID = nil
                        jumpToGroupMessage(target, source: .mediaDrawer)
                    }
                }
            ) {
                if let group {
                    NavigationStack {
                        GroupInfoView(
                            groups: groups, groupID: group.id, people: people, chat: chat,
                            reviewIdentity: reviewIdentity, immersion: ui.immersion, speech: ui.speech,
                            knownLanguage: state.knownLanguage, targetLanguage: languageSelection.target,
                            immersionMode: state.immersionMode, collabContext: groupCollabContext,
                            onJumpToMessage: { messageID in
                                ui.pendingDrawerJumpID = messageID
                                ui.showInfo = false
                            },
                            onOpenSearch: {
                                ui.openSearchAfterInfoDismiss = true
                                ui.showInfo = false
                            }
                        ) {
                            ui.dismissAfterBlock = true
                        }
                    }
                }
            }
            .sheet(item: Bindable(ui).reporting) { selection in
                if let targetPeer = selection.peer {
                    HumanReportView(
                        chat: chat, peer: targetPeer, peerName: selection.peerName,
                        evidence: selection.evidence, isGroupContext: true)
                }
            }
            .modifier(
                GroupMemberBlockModifier(
                    chat: chat, groups: groups, isV2: group?.isV2 == true,
                    target: Bindable(ui).blockingMember, busy: Bindable(ui).blockBusy
                ) {
                    dismiss()
                }
            )
            .sheet(isPresented: Bindable(ui).voiceHelp) {
                groupVoiceHelpSheet
            }
            .sheet(isPresented: Bindable(ui).showEtiquetteSheet) {
                EtiquetteSendSheet(
                    isGroup: true,
                    recipientName: group?.title ?? String(localized: "Group"),
                    nowMs: chat.now
                ) { payload in
                    submitGroupSend(etiquette: payload)
                }
            }
            .sheet(isPresented: $showGroupWalkie) {
                if let group {
                    GroupWalkieStageSheet(
                        group: group,
                        groups: groups,
                        chat: chat,
                        onDismiss: { showGroupWalkie = false }
                    )
                    .presentationDetents([.fraction(0.48), .medium])
                    .presentationDragIndicator(.hidden)
                }
            }
            .alert(
                "Language download needed",
                isPresented: Binding(get: { ui.translationHelp != nil }, set: { if !$0 { ui.translationHelp = nil } })
            ) {
                Button("OK", role: .cancel) { ui.translationHelp = nil }
            } message: {
                Text("Open language settings to download the language used in this message.")
            }
            .task(
                id:
                    "\(state.knownLanguage)-\(state.targetLanguage)-\(state.immersionMode.rawValue)-\(chat.translationGeneration)"
            ) {
                await configureGroupImmersion()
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
            .onAppear {
                ui.autoplay.sceneActive = scenePhase == .active
                ui.conversationActive = true
                ui.bindDownloadCompletion()
                ui.gesturesGuideDismissed = ChatGesturesGuideStore.isDismissed(groups.store.vault)
                ui.reactionCornerRetired = ReactionCornerHintStore.isRetired(groups.store.vault)
                state.gestureCoach.reloadFromDefaults()
                bindGroupPlayback()
                refreshGroupMessages()
                captureGroupUnreadDigestIfNeeded()
            }
            .onChange(of: groupID) { _, _ in
                bindGroupPlayback()
            }
            .onChange(of: ui.speech.state) { _, value in
                if value == .ready, ui.speech.error == nil {
                    ui.voiceHelp = false
                    ui.autoplay.voicesReady()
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
                    ui.notificationTask?.cancel()
                    ui.notificationTask = nil
                    ui.notificationPrompt = nil
                }
            }
            .task(id: languageSelection.target) {
                ui.autoplay.stop(speech: ui.speech)
                ui.speech.close()
                let language = languageSelection.target
                ui.speech.prepare(
                    source: language, target: language, warmups: [language: VipiLanguage.named(language).localName])
            }
            .neuralVoiceHotReload(target: languageSelection.target, speech: ui.speech)
            .task { await startConversationTask() }
            .onChange(of: ui.text) { _, value in
                guard ui.draftLoaded else { return }
                ensureDraftDebouncer().schedule(value)
            }
            .onChange(of: groups.closed) { _, isClosed in
                if isClosed { ui.draftDebouncer?.cancel() }
            }
            .onChange(of: messages) { _, value in warmGroupImmersion(value) }
            .onChange(of: messages) { _, _ in
                if scenePhase == .active {
                    groups.markRead(groupID, visible: ui.visibleMessages)
                    chat.scheduleBadgeReconciliation(sceneActive: true)
                }
            }
            .onChange(of: scenePhase) { _, phase in handleGroupScenePhaseChanged(phase) }
            .onDisappear { handleGroupDisappear() }
    }

    private func handleGroupScenePhaseChanged(_ phase: ScenePhase) {
        ui.autoplay.sceneActive = phase == .active
        ui.voiceNotePlayback.handleScenePhaseChanged(active: phase == .active)
        if phase != .active {
            ui.draftDebouncer?.flushDetached()
            ui.voice.interruption()
            ui.immersion.pauseForBackground()
            ui.foregroundResumeTask?.cancel()
            ui.foregroundResumeTask = nil
            ui.autoplay.stop(speech: ui.speech)
            ui.speech.stop()
        } else {
            if ui.restoreNotificationFocus {
                ui.composing = true
                ui.restoreNotificationFocus = false
            }
            groups.markRead(groupID, visible: ui.visibleMessages)
            chat.scheduleBadgeReconciliation(sceneActive: true)
            ui.foregroundResumeTask?.cancel()
            ui.foregroundResumeTask = Task { @MainActor in
                await PushNotifications.shared.refresh()
                guard !Task.isCancelled, ui.conversationActive else { return }
                if PushNotifications.shared.canShowAlerts { ui.notificationPrompt = nil }
                ui.immersion.resumeForegroundTranslations()
                await ui.immersion.refreshAvailability()
                guard !Task.isCancelled, ui.conversationActive else { return }
                ui.immersion.retryTransientTimeouts()
            }
        }
    }

    private func handleGroupDisappear() {
        if groups.closed {
            ui.draftDebouncer?.cancel()
        } else {
            ui.draftDebouncer?.flushDetached()
        }
        ui.draftDebouncer = nil
        ui.downloadCoordinator.onCompleted = nil
        ui.drawerJumpTask?.cancel()
        ui.drawerJumpTask = nil
        ui.qolToastTask?.cancel()
        ui.qolToastTask = nil
        ui.conversationActive = false
        ui.foregroundResumeTask?.cancel()
        ui.foregroundResumeTask = nil
        ui.notificationTask?.cancel()
        ui.notificationTask = nil
        ui.notificationPrompt = nil
        ui.restoreNotificationFocus = false
        if let observer = ui.arrivalObserver { groups.removeObserver(observer) }
        ui.arrivalObserver = nil
        state.chatReading.unbindPlayback(owner: ui.autoplay.ownerID)
        ui.voiceNotePlayback.stop()
        ui.voice.interruption(leaving: true)
        ui.autoplay.stop(speech: ui.speech)
        ui.speech.close()
        ui.composerLens.teardown()
        state.chatReading.cancelInteractions()
    }

    private var groupVoiceHelpSheet: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text("Listen in your practice language").font(.title2).fontWeight(.semibold)
                    Text(ui.speech.error ?? "Prepare the voice for the language you’re learning to listen offline.")
                    Button("Retry voices") { retryGroupVoices() }
                        .buttonStyle(.borderedProminent).foregroundStyle(VipiDesign.onHighlight)
                        .disabled(ui.speech.state == .preparing)
                    if ui.speech.state == .preparing { ProgressView("Preparing voices") }
                }.padding(24).frame(maxWidth: .infinity, alignment: .leading)
            }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { ui.voiceHelp = false } }
            }
            .background(VipiDesign.canvas)
        }.presentationDetents([.medium, .large])
    }

    private func dismissComposerForGroupInfo() {
        ui.composing = false
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }
    private func bindGroupPlayback() {
        state.chatReading.bindPlayback(owner: ui.autoplay.ownerID) { identity, displayed in
            ui.autoplay.manual(
                identity, displayed: displayed, immersion: ui.immersion, speech: ui.speech,
                onModels: { ui.translationHelp = $0 },
                onVoiceHelp: { ui.voiceHelp = true })
        }
    }

    private func prepareGroupVoices() {
        let language = languageSelection.target
        ui.speech.prepare(
            source: language, target: language, warmups: [language: VipiLanguage.named(language).localName])
    }

    private func retryGroupVoices() {
        let language = languageSelection.target
        ui.speech.retryVoices(
            source: language, target: language, warmups: [language: VipiLanguage.named(language).localName])
    }
    func ensureDraftDebouncer() -> DraftPersistenceDebouncer {
        if let existing = ui.draftDebouncer {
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
        ui.draftDebouncer = created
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
        if scenePhase == .active, groups.cachedPreferences(groupID).manual_unread {
            groups.markRead(groupID, visible: ui.visibleMessages)
            chat.scheduleBadgeReconciliation(sceneActive: true)
        }
        if ui.text.isEmpty { ui.text = loadedDraft.text }
        if ui.actionDraft.reply == nil && ui.actionDraft.preview == nil {
            ui.actionDraft.restore(loadedDraft.features)
        }
        ui.draftLoaded = true
        if let observer = ui.arrivalObserver { groups.removeObserver(observer) }
        ui.arrivalObserver = groups.observe { message in
            guard message.groupID == groupID, !chat.blockedPeers.contains(message.sender) else { return }
            guard group?.largeRoomBehavior.continuousTtsAutoplayAllowed != false else { return }
            let id = message.id
            ui.autoplay.arrived(
                .init(id: message.renderID, load: { groups.messageOriginal(id, group: groupID) }),
                immersion: ui.immersion, speech: ui.speech,
                foreground: ui.autoplay.sceneActive && UIApplication.shared.applicationState == .active)
        }
        if group?.isV2 == true || group?.isCompactSummary == true {
            await groups.syncGroupDelta(groupID)
            await groups.requestBootstrapAndQuarantineIfNeeded(groupID)
        } else {
            await groups.refresh()
        }
        await Task.yield()
        ui.animateMessageInsertions = true
    }
    private func resolveCoachTargetMessageID(
        messages: [GroupMessageItem],
        isActiveMember: Bool,
        isGroupUnbootstrapped: Bool
    ) -> UUID? {
        guard isActiveMember, !isGroupUnbootstrapped else { return nil }
        let isCrossLanguage =
            SlangTranslationAugmenter.canonicalLanguage(state.knownLanguage)
            != SlangTranslationAugmenter.canonicalLanguage(languageSelection.target)
        guard isCrossLanguage else { return nil }
        return messages.last(where: {
            $0.sender != groups.account && !$0.hasMediaOnlyPlaceholder && $0.delivery != .withheld
                && $0.callMe == nil && $0.paymentRequest == nil && $0.collabObj == nil
        })?.id
    }

    @ViewBuilder var conversationScroll: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 18) {
                    if ui.historyPagination.hasMore {
                        Button("Earlier messages", action: loadEarlierGroupMessages)
                            .font(.footnote)
                            .padding(.horizontal, 12).padding(.vertical, 8)
                            .background(VipiDesign.surface, in: Capsule())
                            .frame(maxWidth: .infinity)
                            .accessibilityIdentifier("group-earlier-messages")
                    }
                    if messages.isEmpty {
                        VipiEmptyTimelineCard(
                            title: "Your group starts here",
                            subtitle:
                                "Say hello. Invited people can read new messages after they join. Your language practice settings apply only to you."
                        )
                        .padding(.top, 12)
                    }
                    ForEach(
                        ui.heldMessagesSnapshot.filter { !chat.blockedPeers.contains($0.sender_id) }, id: \.id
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
                        ui.reactionCornerRetired
                        ? nil
                        : messages.last { candidate in
                            let allow =
                                groups.isActive(groupID)
                                && [.accepted, .received].contains(candidate.delivery)
                                && supportsGroupReactions
                            let hasReactions = messageReactions(candidate).contains { $0.emoji != nil }
                            return allow && !hasReactions
                        }?.id
                    let coachTargetMessageID = resolveCoachTargetMessageID(
                        messages: messages,
                        isActiveMember: isActiveMember,
                        isGroupUnbootstrapped: isGroupUnbootstrapped
                    )
                    ForEach(Array(messages.enumerated()), id: \.element.id) { idx, message in
                        let isActionTarget = ui.selectedActions == message.id && message.delivery != .withheld
                        let startsDay = dayStarts.contains(message.id)
                        VStack(alignment: .leading, spacing: 14) {
                            if let digest = ui.unreadDigest, digest.firstUnreadMessageID == message.id {
                                UnreadDigestCard(
                                    digest: digest,
                                    onJump: { targetID, _ in
                                        jumpToGroupMessage(targetID, source: .digest)
                                    },
                                    onDismiss: {
                                        withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion) {
                                            ui.unreadDigest = nil
                                        }
                                    }
                                )
                            }
                            if startsDay {
                                TimelineDayDivider(
                                    date: Date(timeIntervalSince1970: Double(message.createdAt) / 1000),
                                    targetLanguage: languageSelection.target,
                                    showingMeaning: state.chatReading.showingMeaning)
                            }
                            messageRow(
                                message, proxy: proxy,
                                showRestingCornerHint: message.id == restingCornerHintID,
                                burst: groupBurst(at: idx, dayStarts: dayStarts))
                            if message.id == coachTargetMessageID {
                                AnchoredGestureTooltip(
                                    coach: state.gestureCoach,
                                    reading: state.chatReading,
                                    mode: state.immersionMode,
                                    nativeLanguageCode: state.knownLanguage,
                                    composing: ui.composing,
                                    voiceActive: ui.voice.active,
                                    onOpenGuide: { ui.showGesturesGuide = true }
                                )
                            }
                        }
                        .zIndex(isActionTarget ? 10 : 0)
                        .vipiMessageInsertionTransition(
                            active: ui.animateMessageInsertions,
                            outgoing: message.sender == groups.account
                        )
                    }
                    Color.clear.frame(height: 52).id("group-bottom")
                }
                .animation(
                    ui.animateMessageInsertions ? (reduceMotion ? VipiMotion.reducedFade : VipiMotion.smooth) : nil,
                    value: messages.map(\.id)
                )
                .padding(.horizontal, 18).padding(.top, 10)
                .frame(maxWidth: VipiDesign.conversationWidth).frame(maxWidth: .infinity)
            }
            .defaultScrollAnchor(messages.isEmpty ? nil : .bottom, for: .initialOffset)
            .defaultScrollAnchor(ui.followingLatest ? .bottom : nil, for: .sizeChanges)
            .modifier(groupScrollBehavior(proxy: proxy))
            .scrollDismissesKeyboard(.interactively).background {
                ChatReadingGestureSurface(reading: state.chatReading)
            }
            .onScrollPhaseChange { _, phase in
                applyGroupScrollPhase(phase)
                if phase == .interacting || phase == .tracking {
                    state.chatReading.setCornerArmingMessage(nil)
                }
            }
            .onScrollGeometryChange(for: GroupScrollGeometry.self) { geometry in
                GroupScrollGeometry(geometry)
            } action: { old, new in
                handleGroupScrollGeometryChange(old: old, new: new, proxy: proxy)
            }
            .onChange(of: messages.map(\.id)) { oldIDs, newIDs in
                guard ui.animateMessageInsertions, !ui.followingLatest else { return }
                let added = Set(newIDs).subtracting(oldIDs)
                guard !added.isEmpty else { return }
                ui.unseenIncoming.formUnion(
                    messages.filter { added.contains($0.id) && $0.sender != groups.account }.map(\.id)
                )
            }
            .onChange(of: messages.last?.id) { oldID, newID in
                scrollToNewest(proxy, oldLastID: oldID, newLastID: newID)
            }
            .onChange(of: ui.scrollToLatestRevision) { _, _ in
                withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                    proxy.scrollTo("group-bottom", anchor: .bottom)
                }
            }
            .onChange(of: ui.activeDrawerJumpID) { _, target in
                guard let target else { return }
                ui.activeDrawerJumpID = nil
                guard messages.contains(where: { $0.id == target }) else { return }
                ui.drawerJumpTask?.cancel()
                ui.highlightedMessage = target
                ui.drawerJumpTask = Task { @MainActor in
                    do { try await Task.sleep(for: .milliseconds(35)) } catch { return }
                    guard !Task.isCancelled else { return }
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                        proxy.scrollTo(target, anchor: .center)
                    }
                    try? await Task.sleep(for: .milliseconds(1200))
                    if !Task.isCancelled && ui.highlightedMessage == target {
                        ui.highlightedMessage = nil
                    }
                    ui.drawerJumpTask = nil
                }
            }
        }
    }
    private func groupBurst(at idx: Int, dayStarts: Set<UUID>) -> GroupBurstFlags {
        let message = messages[idx]
        let prevBreaks =
            dayStarts.contains(message.id)
            || ui.unreadDigest?.firstUnreadMessageID == message.id
        let nextBreaks: Bool
        if idx + 1 < messages.count {
            let nextMsg = messages[idx + 1]
            nextBreaks =
                dayStarts.contains(nextMsg.id)
                || ui.unreadDigest?.firstUnreadMessageID == nextMsg.id
        } else {
            nextBreaks = true
        }
        return computeGroupBurstFlags(
            senderID: message.sender,
            isOutgoing: message.sender == groups.account,
            previousSenderID: prevBreaks || idx == 0 ? nil : messages[idx - 1].sender,
            nextSenderID: nextBreaks ? nil : messages[idx + 1].sender
        )
    }

    private func groupScrollBehavior(proxy: ScrollViewProxy) -> VipiConversationScrollBehavior {
        let isV2OrCompact = group?.isV2 == true || group?.isCompactSummary == true
        return VipiConversationScrollBehavior(
            isComposing: ui.composing,
            followingLatest: ui.followingLatest,
            dynamicTypeSize: typeSize,
            onRefresh: {
                if isV2OrCompact {
                    await groups.syncGroupDelta(groupID)
                } else {
                    await groups.refresh()
                }
                await refreshGroupMessagesAsync()
            },
            onComposerFocusScroll: {
                withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                    proxy.scrollTo("group-bottom", anchor: .bottom)
                }
            },
            onDynamicTypeReanchor: {
                guard ui.followingLatest else { return }
                Task { @MainActor in
                    try? await Task.sleep(for: .milliseconds(80))
                    guard ui.followingLatest, !ui.scrolling else { return }
                    proxy.scrollTo("group-bottom", anchor: .bottom)
                }
            }
        )
    }

    private func handleGroupScrollGeometryChange(
        old: GroupScrollGeometry, new: GroupScrollGeometry, proxy: ScrollViewProxy
    ) {
        updateGroupFollowingLatest(nearBottom: new.remaining <= 44)
        if new.didResize(from: old), ui.followingLatest, !ui.scrolling, !messages.isEmpty {
            Task { @MainActor in
                await Task.yield()
                guard ui.followingLatest, !ui.scrolling, !messages.isEmpty else { return }
                proxy.scrollTo("group-bottom", anchor: .bottom)
            }
        }
    }
    private func applyGroupScrollPhase(_ phase: ScrollPhase) {
        let nextScrolling = phase.isScrolling
        if ui.scrolling != nextScrolling { ui.scrolling = nextScrolling }
        let nextUserScrolling = phase == .interacting || phase == .decelerating
        if ui.userScrolling != nextUserScrolling { ui.userScrolling = nextUserScrolling }
    }
    private func updateGroupFollowingLatest(nearBottom: Bool) {
        if ui.userScrolling || nearBottom {
            if ui.followingLatest != nearBottom { ui.followingLatest = nearBottom }
            if nearBottom && !ui.unseenIncoming.isEmpty { ui.unseenIncoming.removeAll() }
            ui.jumpBack.clearIfReached(visibleMessageIDs: ui.visibleMessages, nearBottom: nearBottom)
        }
    }
    private func scrollToNewest(_ proxy: ScrollViewProxy, oldLastID: UUID?, newLastID: UUID?) {
        guard newLastID != nil, ui.followingLatest else { return }
        if oldLastID != nil && ui.animateMessageInsertions {
            withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                proxy.scrollTo("group-bottom", anchor: .bottom)
            }
        } else {
            proxy.scrollTo("group-bottom", anchor: .bottom)
        }
    }
    @ViewBuilder private var conversationFooter: some View {
        if groups.isActive(groupID), group?.role(for: groups.account) != nil {
            if ui.footerMode == .chat {
                let windowHeight = ComposerLayoutPolicy.currentWindowHeight()
                let showPrompt =
                    ui.notificationPrompt != nil && !PushNotifications.shared.canShowAlerts
                    && !(ui.composing
                        && (typeSize.isAccessibilitySize || ComposerLayoutPolicy.isCompactHeight(windowHeight)))
                let showContext = ui.actionDraft.hasContext(for: ui.text)
                if showPrompt || showContext {
                    ScrollView(.vertical, showsIndicators: true) {
                        VStack(spacing: 8) {
                            if showPrompt, let prompt = ui.notificationPrompt {
                                ReplyNotificationInvitation(
                                    previews: chat.previewsOutsideApp,
                                    denied: PushNotifications.shared.authorization == .denied,
                                    busy: PushNotifications.shared.busy, prompt: prompt,
                                    notify: enableGroupNotifications, dismiss: dismissGroupNotifications)
                            }
                            if showContext {
                                MessageComposerContext(
                                    draft: ui.actionDraft, text: ui.text, name: authorName, vault: groups.store.vault,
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
                GroupWalkiePullUpHandleBar {
                    ui.composing = false
                    showGroupWalkie = true
                }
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
    private func configureGroupImmersion() async {
        chat.activateConversation(conversationRef)
        await chat.configureTranslation(
            pair: .init(source: state.knownLanguage, target: state.targetLanguage),
            mode: state.immersionMode, services: state.translationServices)
        guard let owner = chat.translationFor(conversationRef), !Task.isCancelled else { return }
        ui.immersion = owner
        if owner.availability != .installed {
            await owner.refreshAvailability()
        }
        guard !Task.isCancelled else { return }
        if SlangTranslationAugmenter.canonicalLanguage(state.knownLanguage)
            != SlangTranslationAugmenter.canonicalLanguage(languageSelection.target)
        {
            SlangPackStore.shared.prefetchBestEffort(
                languages: [state.knownLanguage, languageSelection.target, "en"],
                allowCellular: CellularDownloadPreference.isAllowed()
            )
        }
        warmGroupImmersion(messages)
    }

    private func warmGroupImmersion(_ items: [GroupMessage]) {
        ui.immersion.warm(items.filter { !$0.hasMediaOnlyPlaceholder }.map { (id: $0.renderID, text: $0.text) })
    }
}

private struct GroupScrollGeometry: Equatable {
    let visibleHeight: CGFloat
    let contentHeight: CGFloat
    let bottomInset: CGFloat
    let remaining: CGFloat

    init(_ geometry: ScrollGeometry) {
        visibleHeight = geometry.visibleRect.height
        contentHeight = geometry.contentSize.height
        bottomInset = geometry.contentInsets.bottom
        remaining = contentHeight + bottomInset - geometry.contentOffset.y - visibleHeight
    }

    func didResize(from old: GroupScrollGeometry) -> Bool {
        abs(old.visibleHeight - visibleHeight) > 0.5
            || abs(old.contentHeight - contentHeight) > 0.5
            || abs(old.bottomInset - bottomInset) > 0.5
    }
}
