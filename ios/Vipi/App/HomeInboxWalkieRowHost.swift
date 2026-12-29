import SwiftUI
import VipiCore

/// Holds per-row `WalkieSwipeRowController` instances for Floor `0` `HomeView` so a settled
/// `"Call me"` tray or active Walkie/Video Circle capture stays stable across list redraws.
@MainActor
@Observable
final class HomeInboxWalkieControllerStore {
    let coordinator = WalkieFlowSessionCoordinator()
    let audioPipeline = WalkieAudioPipeline()
    let videoCirclePipeline = WalkieVideoCirclePipeline()
    private var controllers: [String: WalkieSwipeRowController] = [:]

    func controller(for threadId: String) -> WalkieSwipeRowController {
        if let existing = controllers[threadId] {
            return existing
        }
        let created = WalkieSwipeRowController(coordinator: coordinator)
        controllers[threadId] = created
        return created
    }
}

/// Wrapper struct giving `HomeView.sheet(item:)` a clean identifiable peer target for `"Call me"`.
struct HomeCallMeTarget: Identifiable, Equatable {
    let id: UUID
}

/// Cohesive Floor `0` inbox row wrapper binding `WalkieSwipeChatRowView` (`"Call me"` first with
/// tap-confirm -> pull-past Walkie PTT -> Video Circle, trailing Triage) and context menu cleanly.
struct HomeInboxWalkieRowView<RowContent: View>: View {
    let conversation: InboxConversation
    let chat: ChatSession
    let selectionMode: Bool
    let isSelected: Bool
    let walkieStore: HomeInboxWalkieControllerStore
    @Binding var openWalkieRowID: String?
    let onToggleSelect: () -> Void
    let onOpen: () -> Void
    let onCallMe: (UUID) -> Void
    let onPinLimit: () -> Void
    let onRequestDestructive: () -> Void
    @ViewBuilder let content: () -> RowContent

    var body: some View {
        let prefs = conversation.listPrefs(chat: chat)
        let showsUnread = ChatListRules.showsUnread(
            realUnread: conversation.realUnreadCount, manualUnread: prefs.manual_unread)
        let rowKey = conversation.accessibilityID
        let directPeer: UUID? = {
            if case .friend(let thread) = conversation { return thread.peer }
            return nil
        }()
        let isTrusted: Bool = {
            if let directPeer {
                return !chat.isMessageRequest(directPeer) && !chat.blockedPeers.contains(directPeer)
            }
            return true
        }()
        let isGuestRow =
            chat.isGuestAccount || (directPeer.map { chat.isGuestPeer($0) } ?? false)
        let displayName: String = {
            switch conversation {
            case .friend(let thread): return chat.name(thread.peer)
            case .group(let group, _): return group.title
            }
        }()
        let dispatchTarget: WalkieDispatchTarget? = {
            switch conversation {
            case .friend(let thread): return .direct(thread.peer)
            case .group(let group, _): return .group(group.id)
            }
        }()
        let liveLevel =
            walkieStore.audioPipeline.isActive(for: rowKey)
            ? CGFloat(max(0.12, walkieStore.audioPipeline.liveLevel))
            : 0.14
        let rowState = WalkieSwipeRowUiState(
            threadId: rowKey,
            displayName: displayName,
            threadKind: conversation.isGroup ? .group : .direct,
            isTrusted: isTrusted,
            isGuest: isGuestRow,
            isPinned: prefs.isPinned,
            isMuted: prefs.muted,
            isArchived: prefs.archived,
            isUnread: showsUnread,
            liveAudioLevel: liveLevel,
            selectionMode: selectionMode,
            supportsCallMe: !conversation.isGroup && isTrusted && !isGuestRow
        )
        let rowActions = WalkieSwipeRowActions(
            onOpenThread: { if selectionMode { onToggleSelect() } else { onOpen() } },
            onCallMeTap: { if let directPeer { onCallMe(directPeer) } },
            onExpressStarted: { mode in
                guard let dispatchTarget, !isGuestRow, isTrusted else { return }
                switch mode {
                case .walkiePtt:
                    walkieStore.videoCirclePipeline.cancel()
                    walkieStore.audioPipeline.begin(target: dispatchTarget, threadKey: rowKey)
                case .videoCircle:
                    walkieStore.audioPipeline.cancel()
                    walkieStore.videoCirclePipeline.begin(target: dispatchTarget, threadKey: rowKey)
                }
            },
            onExpressCommitted: { committed in
                switch committed.mode {
                case .videoCircle:
                    walkieStore.audioPipeline.cancel()
                    walkieStore.videoCirclePipeline.commitAndSend(
                        chat: chat,
                        groups: chat.groups,
                        fallbackTarget: dispatchTarget
                    )
                case .walkiePtt:
                    walkieStore.videoCirclePipeline.cancel()
                    walkieStore.audioPipeline.commitAndSend(
                        chat: chat,
                        groups: chat.groups,
                        fallbackTarget: dispatchTarget
                    )
                }
            },
            onExpressCancelled: {
                walkieStore.audioPipeline.cancel()
                walkieStore.videoCirclePipeline.cancel()
            },
            onTriageAction: { kind in
                switch kind {
                case .pin:
                    if InboxListLayout.togglePin(conversation, chat: chat) == .pinLimitReached {
                        onPinLimit()
                    }
                case .unread:
                    InboxListLayout.toggleRead(conversation, markUnread: !showsUnread, chat: chat)
                case .mute:
                    InboxListLayout.toggleMute(conversation, muted: !prefs.muted, chat: chat)
                case .archive:
                    InboxListLayout.toggleArchive(
                        conversation, archived: !prefs.archived, chat: chat)
                }
            }
        )
        WalkieSwipeChatRowView(
            state: rowState,
            actions: rowActions,
            controller: walkieStore.controller(for: rowKey),
            openRowId: $openWalkieRowID,
            cameraPreviewContent: AnyView(
                WalkieVideoCircleLivePreviewView(pipeline: walkieStore.videoCirclePipeline)
            )
        ) {
            HStack(spacing: 12) {
                if selectionMode {
                    Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                        .font(.title3)
                        .foregroundStyle(isSelected ? VipiDesign.highlight : VipiDesign.secondary)
                        .frame(width: 28, height: 44)
                        .accessibilityHidden(true)
                }
                content()
            }
            .padding(.horizontal, selectionMode ? 12 : 0)
        }
        .accessibilityIdentifier(conversation.accessibilityID)
        .contextMenu {
            if !selectionMode {
                rowContextMenu(
                    directPeer: directPeer,
                    isTrusted: isTrusted,
                    isGuestRow: isGuestRow,
                    prefs: prefs,
                    showsUnread: showsUnread
                )
            }
        }
    }

    @ViewBuilder
    private func rowContextMenu(
        directPeer: UUID?,
        isTrusted: Bool,
        isGuestRow: Bool,
        prefs: ChatListPrefs,
        showsUnread: Bool
    ) -> some View {
        if let directPeer, !isGuestRow, isTrusted {
            Button {
                onCallMe(directPeer)
            } label: {
                Label("Call me", systemImage: "phone.arrow.down.left")
            }
        }
        if !chat.isGuestAccount {
            Button {
                if InboxListLayout.togglePin(conversation, chat: chat) == .pinLimitReached {
                    onPinLimit()
                }
            } label: {
                Label(
                    prefs.isPinned ? "Unpin" : "Pin",
                    systemImage: prefs.isPinned ? "pin.slash" : "pin")
            }
        }
        Button {
            InboxListLayout.toggleRead(conversation, markUnread: !showsUnread, chat: chat)
        } label: {
            Label(
                showsUnread ? "Mark read" : "Mark unread",
                systemImage: showsUnread ? "envelope.open" : "envelope.badge")
        }
        Button {
            InboxListLayout.toggleMute(conversation, muted: !prefs.muted, chat: chat)
        } label: {
            Label(
                prefs.muted ? "Unmute" : "Mute",
                systemImage: prefs.muted ? "bell" : "bell.slash")
        }
        if !chat.isGuestAccount {
            Button {
                InboxListLayout.toggleArchive(conversation, archived: !prefs.archived, chat: chat)
            } label: {
                Label(
                    prefs.archived ? "Unarchive" : "Archive",
                    systemImage: prefs.archived ? "tray.and.arrow.up" : "archivebox")
            }
        }
        Divider()
        Button(role: .destructive) {
            onRequestDestructive()
        } label: {
            Label(
                conversation.isGroup ? "Leave group" : "Delete chat",
                systemImage: conversation.isGroup
                    ? "rectangle.portrait.and.arrow.right" : "trash")
        }
    }
}

/// Extracted `"Call me"` composer sheet host keeping `HomeView` concise.
struct HomeCallMeSheetHostView: View {
    let chat: ChatSession?
    let peer: UUID
    let onError: (String) -> Void

    var body: some View {
        if let chat, let vault = chat.vault {
            CallMeComposerSheet(
                peerName: chat.name(peer),
                urgentAllowed: CallMeStore.canSendUrgent(in: vault, peer: peer, now: chat.now)
            ) { urgency, preset, topic in
                let payload = CallMePayload.makeRequest(
                    urgency: urgency,
                    preset: preset,
                    topic: topic,
                    nowMs: chat.now
                )
                do {
                    _ = try chat.sendCallMe(peer: peer, payload: payload)
                    Task { await chat.synchronize() }
                } catch {
                    onError(ChatSession.explanation(error))
                }
            }
        }
    }
}
