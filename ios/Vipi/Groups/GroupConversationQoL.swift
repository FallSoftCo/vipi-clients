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

extension GroupConversationView {
    func currentGroupReadingAnchorID() -> UUID? {
        if followingLatest {
            return messages.last?.id
        }
        return messages.last { visibleMessages.contains($0.id) }?.id ?? messages.last?.id
    }

    func jumpToGroupMessage(_ targetID: UUID, source: JumpBackSource, recordAnchor: Bool = true) {
        guard messages.contains(where: { $0.id == targetID }) else { return }
        if recordAnchor {
            jumpBack.recordJump(
                from: currentGroupReadingAnchorID(),
                to: targetID,
                wasFollowingLatest: followingLatest,
                source: source
            )
        }
        followingLatest = false
        activeDrawerJumpID = targetID
    }

    func returnFromGroupJumpBack() {
        guard let anchor = jumpBack.consume() else { return }
        if anchor.wasFollowingLatest {
            followingLatest = true
            unseenIncoming.removeAll()
            groups.markRead(groupID, visible: visibleMessages.union(unseenIncoming))
            scrollToLatestRevision += 1
            return
        }
        jumpToGroupMessage(anchor.returnMessageID, source: anchor.source, recordAnchor: false)
    }

    func captureGroupUnreadDigestIfNeeded() {
        guard !didCaptureUnreadDigest else { return }
        didCaptureUnreadDigest = true
        let readIDs = groups.preferences(groupID).readIDs
        let unreadIncoming = messages.filter {
            $0.sender != groups.account && $0.delivery == .received && !readIDs.contains($0.id)
        }
        let projections = unreadIncoming.map { msg in
            UnreadDigestMessage(
                id: msg.id,
                timestampMs: msg.createdAt,
                text: msg.text,
                isFromSelf: msg.sender == groups.account,
                replyToSenderIsSelf: msg.features?.reply?.sender_id == groups.account,
                linkPreviewURL: msg.features?.link_preview?.url,
                linkPreviewTitle: msg.features?.link_preview?.title,
                photoCount: 0,
                voiceCount: 0
            )
        }
        unreadDigest = UnreadDigestBuilder.build(from: projections)
    }

    func reloadGroupSavedMessages() {
        savedMessageIDs = SavedMessageStore.savedIDs(groups.store.vault, ref: .group(groupID))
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
        qolToastTask?.cancel()
        let next = QoLToastState(message: message, showOpenSettings: openSettings)
        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
            qolToast = next
        }
        qolToastTask = Task { @MainActor in
            try? await Task.sleep(for: .seconds(openSettings ? 5 : 3))
            guard !Task.isCancelled, qolToast?.id == next.id else { return }
            withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion) {
                qolToast = nil
            }
        }
    }

    func residentGroupSearchTranslations() -> [String: [String]] {
        var map: [String: [String]] = [:]
        for (identity, value) in immersion.translations {
            map[identity.messageID.lowercased(), default: []] += [
                value.original, value.practiceText, value.meaningText, value.practiceReading ?? ""
            ]
        }
        for (identity, value) in immersion.linkTitles {
            map[identity.messageID.lowercased(), default: []] += [
                value.original, value.practiceText, value.meaningText, value.practiceReading ?? ""
            ]
        }
        return map
    }

    func offerGroupNotifications(trigger: NotificationPromptCoordinator.ConversationTrigger) {
        guard isActiveMember, notificationPrompt == nil else { return }
        notificationTask?.cancel()
        notificationTask = Task { @MainActor in
            if trigger == .receivedMessage {
                try? await Task.sleep(for: .milliseconds(550))
                guard !Task.isCancelled, !scrolling else { return }
            }
            await PushNotifications.shared.refresh()
            guard !Task.isCancelled, conversationActive,
                autoplay.sceneActive && UIApplication.shared.applicationState == .active, isActiveMember
            else { return }
            if trigger == .receivedMessage, scrolling { return }
            let notifications = PushNotifications.shared
            guard NotificationPromptCoordinator.shared.canShowConversationPrompt(notifications: notifications)
            else { return }
            notificationPrompt = .init(targetName: group?.title ?? "", trigger: trigger, isGroup: true)
        }
    }

    func dismissGroupNotifications() {
        notificationPrompt = nil
        NotificationPromptCoordinator.shared.dismiss(.conversation)
    }

    func enableGroupNotifications() {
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

    func toggleMode() {
        autoplay.stop(speech: speech)
        state.chatReading.cancelInteractions()
        state.immersionMode = state.immersionMode.next
    }

    func toggleAutoplay() {
        state.chatReading.cancelPendingPlayback()
        autoplay.toggle(
            snapshot: messages.map { .init(id: $0.renderID, text: $0.text) },
            immersion: immersion, speech: speech)
    }
}
