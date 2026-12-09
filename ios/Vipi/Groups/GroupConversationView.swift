import SwiftUI

struct GroupConversationView: View {
    let groups: GroupsSession
    let groupID: UUID
    let people: [ChatProfile]
    let chat: ChatSession
    let reviewIdentity: (UUID) -> Void
    @Environment(AppState.self) private var state
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var text = ""
    @FocusState private var composing: Bool
    @State private var immersion: ConversationImmersion
    @State private var speech = SpeechPlayback()
    @State private var autoplay = ChatAutoplay()
    @State private var showInfo = false
    @State private var arrivalObserver: UUID?
    @State private var visibleMessages = Set<UUID>()
    @State private var actionDraft = MessageActionDraft()
    @State private var selectedActions: UUID?
    @State private var overlayRegistry = MessageOverlayRegistry()
    @State private var downloadCoordinator = LanguageSwitchDownloadCoordinator()
    @State private var autoRequestedPairs: Set<TranslationPair> = []
    @State private var highlightedMessage: UUID?
    @State private var voiceHelp = false
    @State private var showGesturesGuide = false
    @State private var gesturesGuideDismissed = false
    @State private var translationHelp: TranslationPair?
    @State private var followingLatest = true
    @State private var scrolling = false
    @State private var conversationActive = false
    @State private var notificationPrompt: NotificationPromptCoordinator.ConversationPrompt?
    @State private var notificationTask: Task<Void, Never>?
    @State private var restoreNotificationFocus = false
    private var group: GroupSnapshot? { groups.snapshot(groupID) }
    private var messages: [GroupMessage] { groups.messages(groupID) }
    private var isActiveMember: Bool { groups.isActive(groupID) && group?.role(for: groups.account) != nil }
    private var hasReceivedMessages: Bool {
        isActiveMember && messages.contains { $0.delivery == .received && $0.sender != groups.account }
    }
    @State private var headerViewport: CGFloat = 0
    private var conversationRef: ConversationRef { .group(groupID) }
    private var languageSelection: ConversationLanguageSelection {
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
            VStack(spacing: 6) {
                LanguageSwitchDownloadHost(coordinator: downloadCoordinator)
                    .padding(.horizontal, 18)
                if let notice = groups.notice {
                    VStack(alignment: .leading, spacing: 10) {
                        Text(notice).font(.body)
                        Button("Refresh group") { Task { await groups.refresh() } }
                    }.padding().frame(maxWidth: .infinity, alignment: .leading).background(VipiDesign.surface)
                }
            }
            ZStack(alignment: .top) {
                conversationScroll
                VStack(spacing: 6) {
                    ChatRevealCue(reading: state.chatReading, vault: groups.store.vault, composing: composing)
                    ChatGesturesFloatingBanner(
                        reading: state.chatReading, composing: composing, dismissed: gesturesGuideDismissed,
                        onOpenGuide: { showGesturesGuide = true },
                        onDismiss: {
                            gesturesGuideDismissed = true
                            ChatGesturesGuideStore.dismiss(groups.store.vault)
                        })
                }
            }
            VStack(spacing: 0) { conversationFooter }
                .frame(maxWidth: VipiDesign.conversationWidth).frame(maxWidth: .infinity)
                .modifier(
                    MessageComposerDraftObserver(
                        draft: actionDraft, text: text, vault: groups.store.vault,
                        conversation: conversationRef.storageKey))
        }
        .background(VipiDesign.canvas)
        .background { ChatNavigationPopGuard() }
        .background { ConversationTranslationTask(immersion: immersion) }
    }
    var body: some View {
        conversationBody
            .overlay {
                WhatsAppMessageOverlayHost(
                    selected: $selectedActions, registry: overlayRegistry, reading: state.chatReading)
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
            .sheet(isPresented: $showInfo) {
                if let group {
                    NavigationStack {
                        GroupInfoView(groups: groups, groupID: group.id, people: people, reviewIdentity: reviewIdentity)
                    }
                }
            }
            .alert("Speech isn’t available", isPresented: $voiceHelp) {
                Button("OK", role: .cancel) {}
            } message: {
                Text("Check the voice for your practice language in language settings.")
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
                let fresh = missing.filter { !autoRequestedPairs.contains($0) }
                guard !fresh.isEmpty else { return }
                autoRequestedPairs.formUnion(fresh)
                downloadCoordinator.onCompleted = { Task { await immersion.refreshAvailability() } }
                downloadCoordinator.request(pairs: missing)
            }
            .onAppear {
                conversationActive = true
                downloadCoordinator.onCompleted = { Task { await immersion.refreshAvailability() } }
                gesturesGuideDismissed = ChatGesturesGuideStore.isDismissed(groups.store.vault)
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
            .task {
                text = groups.preferences(groupID).draft
                actionDraft.restore(
                    MessageComposerContext.saved(groups.store.vault, conversation: conversationRef.storageKey))
                arrivalObserver = groups.observe { message in
                    guard message.groupID == groupID else { return }
                    let id = message.id
                    autoplay.arrived(
                        .init(id: message.renderID, load: { groups.messageOriginal(id, group: groupID) }),
                        immersion: immersion, speech: speech, foreground: scenePhase == .active)
                }
                await groups.refresh()
            }
            .onChange(of: text) { _, value in groups.saveDraft(groupID, value) }
            .onChange(of: messages) { _, value in immersion.warm(value.map { (id: $0.renderID, text: $0.text) }) }
            .onChange(of: messages) { _, _ in
                if scenePhase == .active { groups.markRead(groupID, visible: visibleMessages) }
            }
            .onChange(of: scenePhase) { _, phase in
                if phase != .active {
                    autoplay.stop(speech: speech)
                    speech.stop()
                } else {
                    if restoreNotificationFocus {
                        composing = true
                        restoreNotificationFocus = false
                    }
                    groups.markRead(groupID, visible: visibleMessages)
                    Task {
                        await PushNotifications.shared.refresh()
                        if PushNotifications.shared.canShowAlerts { notificationPrompt = nil }
                    }
                }
            }
            .onDisappear {
                conversationActive = false
                notificationTask?.cancel()
                notificationTask = nil
                notificationPrompt = nil
                restoreNotificationFocus = false
                if let arrivalObserver { groups.removeObserver(arrivalObserver) }
                arrivalObserver = nil
                autoplay.stop(speech: speech)
                speech.close()
                state.chatReading.cancelInteractions()
            }
    }
    @ViewBuilder private var conversationScroll: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 18) {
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
                    ForEach(groups.heldMessages(groupID), id: \.id) { item in
                        heldMessageRow(item)
                    }
                    ForEach(messages) { message in messageRow(message, proxy: proxy) }
                    Color.clear.frame(height: 1).id("group-bottom")
                }.padding(.horizontal, 18).padding(.top, 52).padding(.bottom, 18)
                    .frame(maxWidth: VipiDesign.conversationWidth).frame(maxWidth: .infinity)
            }.scrollDismissesKeyboard(.interactively).background {
                ChatReadingGestureSurface(reading: state.chatReading)
            }
            .onScrollPhaseChange { _, phase in scrolling = phase.isScrolling }
            .onScrollGeometryChange(for: CGSize.self) { geometry in
                let remaining =
                    geometry.contentSize.height + geometry.contentInsets.bottom - geometry.contentOffset.y
                    - geometry.visibleRect.height
                return CGSize(width: geometry.visibleRect.height, height: remaining)
            } action: { old, new in
                let nearBottom = new.height <= 44
                if scrolling || nearBottom { followingLatest = nearBottom }
                if abs(old.width - new.width) > 0.5, followingLatest, !scrolling, !messages.isEmpty {
                    Task { @MainActor in
                        await Task.yield()
                        guard followingLatest, !scrolling, !messages.isEmpty else { return }
                        proxy.scrollTo("group-bottom", anchor: .bottom)
                    }
                }
            }
            .onChange(of: messages.count) { old, _ in scrollToNewest(proxy, oldCount: old) }
        }
    }
    private func scrollToNewest(_ proxy: ScrollViewProxy, oldCount: Int) {
        guard oldCount == 0, let id = messages.last?.id else { return }
        proxy.scrollTo(id, anchor: .bottom)
    }
    @ViewBuilder private var conversationFooter: some View {
        if groups.isActive(groupID), group?.role(for: groups.account) != nil {
            if let prompt = notificationPrompt, !PushNotifications.shared.canShowAlerts,
                !(typeSize.isAccessibilitySize && composing)
            {
                ReplyNotificationInvitation(
                    previews: chat.previewsOutsideApp, denied: PushNotifications.shared.authorization == .denied,
                    busy: PushNotifications.shared.busy, prompt: prompt,
                    notify: enableGroupNotifications, dismiss: dismissGroupNotifications)
            }
            if actionDraft.hasContext(for: text) {
                MessageComposerContext(
                    draft: actionDraft, text: text, name: authorName, vault: groups.store.vault,
                    conversation: conversationRef.storageKey)
            }
            groupComposer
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
    private var groupComposer: some View {
        HStack(alignment: .bottom, spacing: 12) {
            TextField("Message the group", text: $text, axis: .vertical)
                .focused($composing).font(.body).lineLimit(1...6).padding(12)
                .frame(minHeight: 48)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14))
                .accessibilityIdentifier("group-message-input")
            Button("Send") {
                Task {
                    guard let group else { return }
                    let draft = text
                    if await groups.send(group, text: draft, features: actionDraft.composed(draft)) {
                        if text == draft {
                            text = ""
                            actionDraft.reset()
                        }
                        offerGroupNotifications(trigger: .postSend)
                    }
                }
            }
            .font(.headline).frame(minWidth: 52, minHeight: 48)
            .disabled(groups.busy || text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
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
                    ConversationStreakLabel(
                        count: count, scope: .group, headerName: group?.title ?? String(localized: "Group"))
                } options: {
                    Button {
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
    private func offerGroupNotifications(trigger: NotificationPromptCoordinator.ConversationTrigger) {
        guard isActiveMember, notificationPrompt == nil else { return }
        notificationTask?.cancel()
        notificationTask = Task { @MainActor in
            if trigger == .receivedMessage {
                try? await Task.sleep(for: .milliseconds(550))
                guard !Task.isCancelled, !scrolling else { return }
            }
            await PushNotifications.shared.refresh()
            guard !Task.isCancelled, conversationActive, scenePhase == .active, isActiveMember else { return }
            if trigger == .receivedMessage, scrolling { return }
            let notifications = PushNotifications.shared
            guard NotificationPromptCoordinator.shared.canShowConversationPrompt(notifications: notifications)
            else { return }
            notificationPrompt = .init(targetName: group?.title ?? "", trigger: trigger, isGroup: true)
        }
    }
    private func dismissGroupNotifications() {
        notificationPrompt = nil
        NotificationPromptCoordinator.shared.dismiss(.conversation)
    }
    private func enableGroupNotifications() {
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
                if scenePhase == .active, restoreNotificationFocus {
                    composing = true
                    restoreNotificationFocus = false
                }
            }
        }
    }
    private func toggleMode() {
        autoplay.stop(speech: speech)
        state.chatReading.cancelInteractions()
        state.immersionMode = state.immersionMode.next
    }
    private func toggleAutoplay() {
        state.chatReading.cancelPendingPlayback()
        autoplay.toggle(
            snapshot: messages.map { .init(id: $0.renderID, text: $0.text) },
            immersion: immersion, speech: speech)
    }
    private func authorName(_ id: UUID) -> String {
        id == groups.account
            ? String(localized: "You")
            : (group?.members.first { $0.id == id }?.display_name ?? groups.savedSenderName(groupID, person: id)
                ?? String(localized: "Group member"))
    }
    private func startReply(_ message: GroupMessage) {
        guard message.delivery != .withheld else { return }
        actionDraft.reply = .quoting(id: message.id, sender: message.sender, text: message.text)
        composing = true
    }
    private func actionMetadata(_ message: GroupMessage) -> some View {
        let target = MessageActionTarget(
            id: message.id, sender: message.sender,
            quote: .quoting(id: message.id, sender: message.sender, text: message.text))
        let entries =
            (try? MessageReactions.entries(
                groups.store.vault, scope: .group, conversation: groupID, target: message.id, author: message.sender))
            ?? []
        return MessageActionFooter(
            target: target, account: groups.account, entries: entries,
            allowReaction: groups.isActive(groupID) && [.accepted, .received].contains(message.delivery)
                && group?.members.filter({ $0.id != groups.account }).allSatisfy({ $0.chat_features_version == 1 })
                    == true,
            metadataLabel: status(message), name: authorName,
            outgoing: message.sender == groups.account, copyText: message.text,
            overlayRegistry: overlayRegistry,
            reply: { startReply(message) },
            react: { emoji in
                guard let group else { throw GroupsFailure.notMember }
                _ = try await groups.sendReaction(group, target: message, emoji: emoji)
            }, selected: $selectedActions
        ) { Text(status(message)).font(.caption).foregroundStyle(VipiDesign.secondary) }
    }
    @ViewBuilder private func replyDecoration(
        _ message: GroupMessage, reply: ChatFeatures.Reply, proxy: ScrollViewProxy
    ) -> some View {
        let original = messages.first {
            $0.id == reply.message_id && $0.sender == reply.sender_id && $0.delivery != .withheld
        }
        let cached = original.flatMap { immersion.cached($0.text, messageID: $0.renderID) }
        let text =
            (state.immersionMode == .fullMessages
                ? cached?.translation
                : cached?.speech(source: state.knownLanguage, target: state.targetLanguage).map(\.text).joined())
            ?? original?.text ?? reply.excerpt
        let jump: (() -> Void)? = original.map { orig in
            {
                highlightedMessage = orig.id
                proxy.scrollTo(orig.id, anchor: .center)
                Task {
                    try? await Task.sleep(for: .seconds(1))
                    if highlightedMessage == orig.id { highlightedMessage = nil }
                }
            }
        }
        BubbleQuotedReplyCard(author: authorName(reply.sender_id), excerpt: text)
            .contentShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
            .onGeometryChange(for: CGRect.self) {
                $0.frame(in: .global)
            } action: {
                state.chatReading.setQuoteFrame($0, for: message.renderID, onTap: jump)
            }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(jump != nil ? .isButton : [])
            .accessibilityAction { jump?() }
            .padding(.horizontal, 6).padding(.top, 4)
    }

    @ViewBuilder private func linkDecoration(_ message: GroupMessage) -> some View {
        if let preview = message.features?.link_preview, let url = URL(string: preview.url) {
            Link(destination: url) { EmbeddedLinkCard(preview: preview) }.buttonStyle(.plain)
                .padding(.horizontal, 6)
        }
    }
    private func messageReactions(_ message: GroupMessage) -> [MessageReactions.Entry] {
        (try? MessageReactions.entries(
            groups.store.vault, scope: .group, conversation: groupID, target: message.id, author: message.sender)) ?? []
    }

    private func messageRow(_ message: GroupMessage, proxy: ScrollViewProxy) -> some View {
        let outgoing = message.sender == groups.account
        let reactionEntries = messageReactions(message)
        let hasReactions = reactionEntries.contains(where: { $0.emoji != nil })
        let allowReaction =
            groups.isActive(groupID) && [.accepted, .received].contains(message.delivery)
            && group?.members.filter({ $0.id != groups.account }).allSatisfy({ $0.chat_features_version == 1 }) == true
        return VStack(alignment: .leading, spacing: 4) {
            Text(sender(message)).font(.headline).accessibilityAddTraits(.isHeader)
                .padding(.horizontal, 12).padding(.top, 10)
            if message.delivery == .withheld {
                if message.withheldReason == "changed" {
                    Text(
                        "The people in this group changed before this message arrived. Ask \(sender(message)) to send it again."
                    ).font(.body).padding(.horizontal, 12)
                    Button("Ask sender to resend") {
                        text = "\(sender(message)), could you send your last message again?"
                        groups.saveDraft(groupID, text)
                    }.padding(.horizontal, 12).padding(.bottom, 10)
                } else {
                    Text(
                        "An admin needs to confirm who’s in this group before this message can open. It is saved securely on this device."
                    ).font(.body).padding(.horizontal, 12)
                    Button("Review group approval") { showInfo = true }
                        .padding(.horizontal, 12).padding(.bottom, 10)
                }
            } else {
                BubbleFooterColumnLayout(outgoing: outgoing, spacing: 2) {
                    if let reply = message.features?.reply {
                        replyDecoration(message, reply: reply, proxy: proxy)
                            .layoutValue(key: BubbleStretchesWidthKey.self, value: true)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        linkDecoration(message)
                        ConversationImmersionText(
                            text: message.text, id: message.renderID, immersion: immersion, speech: speech,
                            paused: scenePhase != .active, metadata: nil,
                            onVoiceHelp: { voiceHelp = true },
                            onTranslationSetup: { pair in
                                downloadCoordinator.onCompleted = { Task { await immersion.refreshAvailability() } }
                                downloadCoordinator.request(pairs: [pair])
                            }, playback: autoplay,
                            accessibilityMessageContext: sender(message) + ". " + status(message)
                        )
                        .environment(\.vipiOutgoingMessage, outgoing)
                    }
                    actionMetadata(message)
                        .padding(.leading, 12).padding(.trailing, 10).padding(.bottom, 6)
                }
            }
            if message.sender == groups.account && [.queued, .failed].contains(message.delivery) {
                Button("Retry sending to everyone") { Task { await groups.retry(message) } }.font(.body).disabled(
                    groups.busy
                ).padding(.horizontal, 12).padding(.bottom, 8)
            }
            if [.membershipChanged, .identityChanged].contains(message.delivery) {
                Text("This message wasn’t sent. Review Group info, then copy it into a new message when you’re ready.")
                    .font(.body).padding(.horizontal, 12)
                Button("Copy to draft") {
                    text = message.text
                    groups.saveDraft(groupID, text)
                }.padding(.horizontal, 12).padding(.bottom, 8)
            }
        }
        .frame(maxWidth: 600, alignment: .leading)
        .background(
            outgoing ? VipiDesign.outgoing : VipiDesign.surface,
            in: RoundedRectangle(cornerRadius: 18)
        )
        .overlay {
            let highlighted = highlightedMessage == message.id
            let shape = RoundedRectangle(cornerRadius: 18)
            ZStack {
                shape.fill(VipiDesign.focus.opacity(highlighted ? 0.12 : 0))
                shape.strokeBorder(VipiDesign.focus.opacity(highlighted ? 0.42 : 0), lineWidth: 1.5)
            }
            .allowsHitTesting(false)
            .animation(reduceMotion ? nil : .easeInOut(duration: 0.25), value: highlighted)
        }
        .modifier(
            TopOuterReactionOverlay(
                outgoing: outgoing,
                badge: hasReactions
                    ? AnyView(
                        AppliedReactionsBadge(
                            targetID: message.id, account: groups.account,
                            entries: reactionEntries, allowReaction: allowReaction, name: authorName,
                            onOpenBar: { selectedActions = message.id })) : nil)
        )
        .padding(.top, 4)
        .modifier(
            MessageSwipeActions(
                outgoing: outgoing,
                reply: { startReply(message) },
                actions: { if message.delivery != .withheld { selectedActions = message.id } })
        )
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: { frame in
            state.chatReading.setBubbleFrame(frame, for: message.renderID)
            if message.delivery != .withheld {
                state.chatReading.registerBubbleAction(
                    .init(id: message.id, frame: frame, outgoing: outgoing) {
                        selectedActions = message.id
                    })
            }
        }
        .id(message.id)
        .onScrollVisibilityChange(threshold: 0.5) { visible in
            if visible { visibleMessages.insert(message.id) } else { visibleMessages.remove(message.id) }
            if visible && scenePhase == .active { groups.markRead(groupID, visible: [message.id]) }
        }
        .onDisappear {
            state.chatReading.removeBubbleAction(message.id)
            state.chatReading.removeBubbleFrame(for: message.renderID)
            state.chatReading.removeQuoteFrame(for: message.renderID)
            overlayRegistry.items.removeValue(forKey: message.id)
        }
    }
    private func sender(_ message: GroupMessage) -> String {
        if message.sender == groups.account { return "You" }
        return group?.members.first { $0.id == message.sender }?.display_name ?? people.first {
            $0.id == message.sender
        }?.display_name ?? groups.savedSenderName(groupID, person: message.sender) ?? "Group member"
    }
    private func status(_ message: GroupMessage) -> String {
        switch message.delivery {
        case .queued, .sending: return "Saved on this device · Waiting to send"
        case .accepted: return "Sent to the group"
        case .failed: return "Couldn’t send to everyone"
        case .expired: return "Not sent · Message expired"
        case .membershipChanged: return "Not sent · Group changed"
        case .identityChanged: return "Not sent · Encryption review needed"
        case .withheld: return "Held · Membership confirmation needed"
        case .received:
            return Date(timeIntervalSince1970: Double(message.createdAt) / 1000).formatted(
                date: .omitted, time: .shortened)
        }
    }
}
