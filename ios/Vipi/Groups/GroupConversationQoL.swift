import SwiftUI
import VipiCore

/// Hosts Group in-chat search, local reminder jumps, and saved-bookmark sync
/// while keeping `GroupConversationView.swift` modular and well under 700 LOC.
struct GroupQoLHostModifier: ViewModifier {
    let groups: GroupsSession
    let groupID: UUID
    let chat: ChatSession
    let memberDisplayName: (UUID) -> String
    @Binding var showSearch: Bool
    let residentTranslations: () -> [String: [String]]
    let onSelectSearchResult: (ConversationSearchResult) -> Void
    let onReminderJump: (UUID) -> Void
    let onRefreshSaved: () -> Void

    @State private var pendingSearchJump: ConversationSearchResult?

    func body(content: Content) -> some View {
        let notifications = PushNotifications.shared
        content
            .sheet(
                isPresented: $showSearch,
                onDismiss: {
                    if let target = pendingSearchJump {
                        pendingSearchJump = nil
                        onSelectSearchResult(target)
                    }
                }
            ) {
                ConversationSearchSheet(
                    title: String(localized: "Search group"),
                    senderName: { result in
                        if result.outgoing { return String(localized: "You") }
                        guard let sender = result.senderID else { return String(localized: "Group member") }
                        return memberDisplayName(sender)
                    },
                    runSearch: { query in
                        await ConversationSearch.searchGroup(
                            query: query,
                            groupID: groupID,
                            vault: groups.store.vault,
                            blockedSenders: chat.blockedPeers,
                            residentTranslations: residentTranslations()
                        )
                    },
                    onSelect: { result in
                        pendingSearchJump = result
                        showSearch = false
                    }
                )
            }
            .onAppear {
                onRefreshSaved()
                consumeReminderJumpIfNeeded()
            }
            .onChange(of: notifications.pendingMessageJump?.token) { _, _ in
                consumeReminderJumpIfNeeded()
            }
            .onChange(of: groups.revision) { _, _ in
                onRefreshSaved()
            }
    }

    private func consumeReminderJumpIfNeeded() {
        guard let jump = PushNotifications.shared.consumePendingMessageJump(for: .group(groupID)) else {
            return
        }
        onReminderJump(jump.messageID)
    }
}

final class GroupRefreshGenerationBox {
    var messagesGeneration: Int = 0
    var snapshotsGeneration: Int = 0
}

struct GroupHistoryPagination: Equatable {
    var cursor: String?
    var hasMore = false
    var exhausted = false
}

extension GroupConversationView {
    func refreshGroupMessages() {
        Task { @MainActor in
            await refreshGroupMessagesAsync()
        }
    }

    @MainActor
    func refreshGroupMessagesAsync() async {
        ui.groupRefreshBox.messagesGeneration &+= 1
        let gen = ui.groupRefreshBox.messagesGeneration
        let page = await groups.historyPageAsync(groupID, before: nil, limit: 50)
        guard !groups.closed, ui.groupRefreshBox.messagesGeneration == gen else { return }
        if ui.loadedMessages.isEmpty {
            ui.loadedMessages = page.messages.reversed()
            ui.historyPagination = GroupHistoryPagination(
                cursor: page.nextCursor,
                hasMore: page.hasMore,
                exhausted: !page.hasMore
            )
        } else {
            var byID: [UUID: GroupMessage] = [:]
            byID.reserveCapacity(ui.loadedMessages.count + page.messages.count)
            for existing in ui.loadedMessages { byID[existing.id] = existing }
            for fresh in page.messages { byID[fresh.id] = fresh }
            ui.loadedMessages = GroupMessage.sorted(Array(byID.values))
            if ui.historyPagination.cursor == nil && !ui.historyPagination.exhausted {
                ui.historyPagination = GroupHistoryPagination(
                    cursor: page.nextCursor,
                    hasMore: page.hasMore,
                    exhausted: !page.hasMore
                )
            }
        }
        await refreshGroupBodySnapshotsAsync()
    }

    func loadEarlierGroupMessages() {
        guard ui.historyPagination.hasMore else { return }
        Task { @MainActor in
            await loadEarlierGroupMessagesAsync()
        }
    }

    @MainActor
    func loadEarlierGroupMessagesAsync() async {
        guard ui.historyPagination.hasMore else { return }
        ui.groupRefreshBox.messagesGeneration &+= 1
        let gen = ui.groupRefreshBox.messagesGeneration
        let page = await groups.historyPageAsync(groupID, before: ui.historyPagination.cursor, limit: 50)
        guard !groups.closed, ui.groupRefreshBox.messagesGeneration == gen else { return }
        let existingIDs = Set(ui.loadedMessages.map(\.id))
        let older = page.messages.reversed().filter { !existingIDs.contains($0.id) }
        if !older.isEmpty {
            ui.loadedMessages = GroupMessage.sorted(older + ui.loadedMessages)
        }
        ui.historyPagination.cursor = page.nextCursor
        ui.historyPagination.hasMore = page.hasMore
        if !page.hasMore {
            ui.historyPagination.exhausted = true
        }
        await refreshGroupBodySnapshotsAsync()
    }

    func refreshGroupBodySnapshots() {
        Task { @MainActor in
            await refreshGroupBodySnapshotsAsync()
        }
    }

    @MainActor
    func refreshGroupBodySnapshotsAsync() async {
        ui.groupRefreshBox.snapshotsGeneration &+= 1
        let snapGen = ui.groupRefreshBox.snapshotsGeneration
        let store = groups.store
        let cryptoBox = VaultWorkBox(groups.crypto)
        let targetGroupID = groupID
        let targets: [(id: UUID, author: UUID)] = ui.loadedMessages.map { ($0.id, $0.sender) }
        let ref = ConversationRef.group(targetGroupID)
        let nowMs = chat.now
        let latch = groups.closedState
        let generation = groups.vaultWork.currentGeneration
        let loaded = try? await groups.vaultWork.run(expectedGeneration: generation) {
            guard !latch.withLock({ $0 }) else { throw CancellationError() }
            let reactions =
                (try? MessageReactions.entriesBatch(
                    store.vault, scope: .group, conversation: targetGroupID, targets: targets)) ?? [:]
            let decisions = DecisionCollabCodec.activeDecisions(
                from: VipiCollabStore.list(store.vault, ref: ref, kind: .decision), nowMs: nowMs)
            let trips = TripCollabCodec.activeTrips(
                from: VipiCollabStore.list(store.vault, ref: ref, kind: .trip), nowMs: nowMs)
            let held = ((try? cryptoBox.value.heldEnvelopes()) ?? []).filter { $0.group_id == targetGroupID }
            return (reactions, decisions, trips, held)
        }
        guard !groups.closed, ui.groupRefreshBox.snapshotsGeneration == snapGen, let loaded else { return }
        ui.groupReactionsSnapshot = loaded.0
        ui.groupActiveDecisionsSnapshot = loaded.1
        ui.groupActiveTripsSnapshot = loaded.2
        ui.heldMessagesSnapshot = loaded.3
    }

    func currentGroupReadingAnchorID() -> UUID? {
        if ui.followingLatest {
            return messages.last?.id
        }
        return messages.last { ui.visibleMessages.contains($0.id) }?.id ?? messages.last?.id
    }

    func jumpToGroupMessage(_ targetID: UUID, source: JumpBackSource, recordAnchor: Bool = true) {
        Task { @MainActor in
            if !messages.contains(where: { $0.id == targetID }) {
                for _ in 0..<40 {
                    guard !groups.closed, ui.historyPagination.hasMore else { break }
                    await loadEarlierGroupMessagesAsync()
                    if messages.contains(where: { $0.id == targetID }) { break }
                }
            }
            guard !groups.closed, messages.contains(where: { $0.id == targetID }) else { return }
            if recordAnchor {
                ui.jumpBack.recordJump(
                    from: currentGroupReadingAnchorID(),
                    to: targetID,
                    wasFollowingLatest: ui.followingLatest,
                    source: source
                )
            }
            ui.followingLatest = false
            ui.activeDrawerJumpID = targetID
        }
    }

    func returnFromGroupJumpBack() {
        guard let anchor = ui.jumpBack.consume() else { return }
        if anchor.wasFollowingLatest {
            ui.followingLatest = true
            ui.unseenIncoming.removeAll()
            groups.markRead(groupID, visible: ui.visibleMessages.union(ui.unseenIncoming))
            ui.scrollToLatestRevision += 1
            return
        }
        jumpToGroupMessage(anchor.returnMessageID, source: anchor.source, recordAnchor: false)
    }

    func captureGroupUnreadDigestIfNeeded() {
        guard !ui.didCaptureUnreadDigest else { return }
        ui.didCaptureUnreadDigest = true
        let prefs = groups.preferences(groupID)
        let unreadIncoming = messages.filter {
            $0.sender != groups.account && $0.delivery == .received
                && !prefs.isRead(id: $0.id, createdAt: $0.createdAt)
        }
        let projections = unreadIncoming.map { msg in
            let atts = msg.attachments ?? []
            return UnreadDigestMessage(
                id: msg.id,
                timestampMs: msg.createdAt,
                text: msg.text,
                isFromSelf: msg.sender == groups.account,
                replyToSenderIsSelf: msg.features?.reply?.sender_id == groups.account,
                linkPreviewURL: msg.features?.link_preview?.url,
                linkPreviewTitle: msg.features?.link_preview?.title,
                photoCount: atts.filter { $0.kind == .photo }.count,
                voiceCount: atts.filter { $0.kind == .voice }.count
            )
        }
        ui.unreadDigest = UnreadDigestBuilder.build(from: projections)
    }

    func reloadGroupSavedMessages() {
        ui.savedMessageIDs = SavedMessageStore.savedIDs(groups.store.vault, ref: .group(groupID))
    }

    func toggleSaveGroupMessage(_ message: GroupMessage) {
        guard message.delivery != .withheld else { return }
        let record = SavedMessageRecord(
            conversationKey: ConversationRef.group(groupID).storageKey,
            messageID: message.id,
            messageTimestampMs: message.createdAt,
            savedAtMs: Int64(Date().timeIntervalSince1970 * 1000),
            outgoing: message.sender == groups.account,
            senderID: message.sender,
            excerpt: message.text,
            attachmentKind: nil
        )
        do {
            let saved = try SavedMessageStore.toggleSave(groups.store.vault, record: record)
            reloadGroupSavedMessages()
            showGroupQoLToast(
                saved
                    ? String(localized: "Saved to Shared links & media")
                    : String(localized: "Removed from saved")
            )
        } catch {
            showGroupQoLToast(String(localized: "Couldn’t update saved message."))
        }
    }

    func scheduleGroupReminder(_ message: GroupMessage, preset: MessageReminderPreset) {
        guard message.delivery != .withheld else { return }
        Task { @MainActor in
            do {
                let outcome = try await MessageReminderScheduler.schedule(
                    vault: groups.store.vault,
                    ref: .group(groupID),
                    messageID: message.id,
                    messageTimestampMs: message.createdAt,
                    preset: preset
                )
                switch outcome {
                case .scheduled:
                    showGroupQoLToast(String(localized: "Reminder set · \(preset.defaultTitle)"))
                case .permissionDenied:
                    showGroupQoLToast(
                        String(localized: "Turn on notifications to receive message reminders."),
                        openSettings: true
                    )
                }
            } catch {
                showGroupQoLToast(String(localized: "Couldn’t schedule reminder. Try again."))
            }
        }
    }

    func showGroupQoLToast(_ message: String, openSettings: Bool = false) {
        ui.qolToastTask?.cancel()
        let next = QoLToastState(message: message, showOpenSettings: openSettings)
        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
            ui.qolToast = next
        }
        ui.qolToastTask = Task { @MainActor in
            try? await Task.sleep(for: .seconds(openSettings ? 5 : 3))
            guard !Task.isCancelled, ui.qolToast?.id == next.id else { return }
            withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion) {
                ui.qolToast = nil
            }
        }
    }

    func residentGroupSearchTranslations() -> [String: [String]] {
        var map: [String: [String]] = [:]
        for (identity, value) in ui.immersion.translations {
            map[identity.messageID.lowercased(), default: []] += [
                value.original, value.practiceText, value.meaningText, value.practiceReading ?? ""
            ]
        }
        for (identity, value) in ui.immersion.linkTitles {
            map[identity.messageID.lowercased(), default: []] += [
                value.original, value.practiceText, value.meaningText, value.practiceReading ?? ""
            ]
        }
        return map
    }

    func offerGroupNotifications(trigger: NotificationPromptCoordinator.ConversationTrigger) {
        guard isActiveMember, ui.notificationPrompt == nil else { return }
        ui.notificationTask?.cancel()
        ui.notificationTask = Task { @MainActor in
            if trigger == .receivedMessage {
                try? await Task.sleep(for: .milliseconds(550))
                guard !Task.isCancelled, !ui.scrolling else { return }
            }
            await PushNotifications.shared.refresh()
            guard !Task.isCancelled, ui.conversationActive,
                ui.autoplay.sceneActive && UIApplication.shared.applicationState == .active, isActiveMember
            else { return }
            if trigger == .receivedMessage, ui.scrolling { return }
            let notifications = PushNotifications.shared
            guard NotificationPromptCoordinator.shared.canShowConversationPrompt(notifications: notifications)
            else { return }
            ui.notificationPrompt = .init(targetName: group?.title ?? "", trigger: trigger, isGroup: true)
        }
    }

    func dismissGroupNotifications() {
        ui.notificationPrompt = nil
        NotificationPromptCoordinator.shared.dismiss(.conversation)
    }

    func enableGroupNotifications() {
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

    func toggleMode() {
        ui.deepStuckTracker.recordDismissed()
        ui.autoplay.stop(speech: ui.speech)
        state.chatReading.cancelInteractions()
        state.immersionMode = state.immersionMode.next
    }

    func toggleAutoplay() {
        state.chatReading.cancelPendingPlayback()
        if group?.largeRoomBehavior.continuousTtsAutoplayAllowed == false {
            ui.autoplay.stop(speech: ui.speech)
            showGroupQoLToast(String(localized: "Tap any message to hear it in large groups."))
            return
        }
        if !ui.autoplay.enabled, ui.speech.state == .unavailable {
            ui.userRequestedVoiceAction = true
        }
        ui.autoplay.toggle(
            snapshot: messages.map { .init(id: $0.renderID, text: $0.text) },
            immersion: ui.immersion, speech: ui.speech)
    }
}
