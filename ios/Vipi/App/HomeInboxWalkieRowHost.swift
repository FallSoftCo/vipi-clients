import SwiftUI
import VipiCore

/// Active full-screen centered swipe-to-record Video Circle overlay snapshot.
struct ActiveVideoCircleOverlay: Equatable {
    let threadId: String
    let visualState: WalkieMorphingCircleVisualState
    let countdown: ExpressCaptureCountdown
    let swipePhase: ChatRowSwipePhase
    let startedAtMs: Int64?
    let mode: ExpressCaptureMode?
}

/// Holds per-row `WalkieSwipeRowController` instances for Floor `0` `HomeView` so a settled
/// `"Call me"` tray or active Walkie/Video Circle capture stays stable across list redraws.
@MainActor
@Observable
final class HomeInboxWalkieControllerStore {
    let coordinator = WalkieFlowSessionCoordinator()
    let audioPipeline = WalkieAudioPipeline()
    let videoCirclePipeline = WalkieVideoCirclePipeline()
    var activeVideoCircleOverlay: ActiveVideoCircleOverlay?
    private var controllers: [String: WalkieSwipeRowController] = [:]

    func controller(for threadId: String) -> WalkieSwipeRowController {
        if let existing = controllers[threadId] {
            return existing
        }
        let created = WalkieSwipeRowController(coordinator: coordinator)
        controllers[threadId] = created
        return created
    }

    func updateVideoCircleOverlay(
        threadId: String,
        visualState: WalkieMorphingCircleVisualState?,
        countdown: ExpressCaptureCountdown?,
        swipePhase: ChatRowSwipePhase
    ) {
        if let visualState, let countdown {
            let active = coordinator.state.activeCapture
            activeVideoCircleOverlay = ActiveVideoCircleOverlay(
                threadId: threadId,
                visualState: visualState,
                countdown: countdown,
                swipePhase: swipePhase,
                startedAtMs: active?.boundThreadId == threadId ? active?.startedAtMs : nil,
                mode: active?.boundThreadId == threadId ? active?.mode : nil
            )
        } else if activeVideoCircleOverlay?.threadId == threadId {
            activeVideoCircleOverlay = nil
        }
    }

    func clearVideoCircleOverlay(for threadId: String? = nil) {
        if let threadId {
            if activeVideoCircleOverlay?.threadId == threadId {
                activeVideoCircleOverlay = nil
            }
        } else {
            activeVideoCircleOverlay = nil
        }
    }
}

/// Full-screen dead-center overlay hosting the live circular camera preview above the inbox list,
/// strictly decoupled from any swiped row's drag translation, padding, or asymmetric safe-area insets.
struct HomeCenteredVideoCircleOverlayHost: View {
    let walkieStore: HomeInboxWalkieControllerStore
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        if let overlay = walkieStore.activeVideoCircleOverlay {
            GeometryReader { proxy in
                let frame = WalkieSwipeRowMath.computeCenteredPreviewFrame(
                    containerSize: proxy.size,
                    diameterPt: overlay.visualState.circleDiameterPt
                )
                ZStack {
                    Color.black.opacity(0.32 * Double(min(1, max(0, overlay.visualState.morphFraction))))
                        .allowsHitTesting(false)

                    TimelineView(.periodic(from: .now, by: 0.05)) { timeline in
                        let liveCountdown: ExpressCaptureCountdown = {
                            if let started = overlay.startedAtMs, let mode = overlay.mode {
                                let nowMs = Int64((timeline.date.timeIntervalSince1970 * 1_000.0).rounded())
                                return WalkieSwipeRowMath.computeCountdown(
                                    mode: mode,
                                    startedAtMs: started,
                                    nowMs: max(nowMs, started)
                                )
                            }
                            return overlay.countdown
                        }()
                        WalkieMorphingVideoCircleOverlayView(
                            visualState: overlay.visualState,
                            countdown: liveCountdown,
                            swipePhase: overlay.swipePhase,
                            cameraPreviewContent: AnyView(
                                WalkieVideoCircleLivePreviewView(pipeline: walkieStore.videoCirclePipeline)
                            )
                        )
                    }
                    .position(x: frame.midX, y: frame.midY)
                }
                .frame(width: proxy.size.width, height: proxy.size.height)
            }
            .ignoresSafeArea()
            .allowsHitTesting(false)
            .zIndex(900)
            .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.94)))
            .animation(
                reduceMotion ? nil : .easeOut(duration: 0.14),
                value: walkieStore.activeVideoCircleOverlay != nil
            )
        }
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

    private var directPeer: UUID? {
        if case .friend(let thread) = conversation { return thread.peer }
        return nil
    }

    private var isTrusted: Bool {
        guard let directPeer else { return true }
        return !chat.isMessageRequest(directPeer) && !chat.blockedPeers.contains(directPeer)
    }

    private var isGuestRow: Bool {
        chat.isGuestAccount || (directPeer.map { chat.isGuestPeer($0) } ?? false)
    }

    private var displayName: String {
        switch conversation {
        case .friend(let thread): return chat.name(thread.peer)
        case .group(let group, _): return group.title
        }
    }

    private var dispatchTarget: WalkieDispatchTarget? {
        switch conversation {
        case .friend(let thread): return .direct(thread.peer)
        case .group(let group, _): return .group(group.id)
        }
    }

    private func makeRowState(rowKey: String, prefs: ChatListPrefs, showsUnread: Bool) -> WalkieSwipeRowUiState {
        let liveLevel =
            walkieStore.audioPipeline.isActive(for: rowKey)
            ? CGFloat(max(0.12, walkieStore.audioPipeline.liveLevel))
            : 0.14
        return WalkieSwipeRowUiState(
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
    }

    private func makeRowActions(rowKey: String, prefs: ChatListPrefs, showsUnread: Bool) -> WalkieSwipeRowActions {
        let peer = directPeer
        let target = dispatchTarget
        let guestRow = isGuestRow
        let trusted = isTrusted
        return WalkieSwipeRowActions(
            onOpenThread: { if selectionMode { onToggleSelect() } else { onOpen() } },
            onCallMeTap: { if let peer { onCallMe(peer) } },
            onExpressStarted: { mode in
                handleExpressStarted(
                    mode, rowKey: rowKey, target: target, allowed: !guestRow && trusted)
            },
            onExpressCommitted: { committed in handleExpressCommitted(committed.mode, rowKey: rowKey, target: target) },
            onExpressCancelled: { handleExpressCancelled(rowKey: rowKey) },
            onTriageAction: { kind in handleTriageAction(kind, prefs: prefs, showsUnread: showsUnread) }
        )
    }

    private func handleExpressStarted(
        _ mode: ExpressCaptureMode,
        rowKey: String,
        target: WalkieDispatchTarget?,
        allowed: Bool
    ) {
        guard let target, allowed else { return }
        switch mode {
        case .walkiePtt:
            walkieStore.videoCirclePipeline.cancel()
            walkieStore.audioPipeline.begin(target: target, threadKey: rowKey)
        case .videoCircle:
            walkieStore.audioPipeline.cancel()
            walkieStore.videoCirclePipeline.begin(target: target, threadKey: rowKey)
        }
    }

    private func handleExpressCommitted(
        _ mode: ExpressCaptureMode,
        rowKey: String,
        target: WalkieDispatchTarget?
    ) {
        walkieStore.clearVideoCircleOverlay(for: rowKey)
        switch mode {
        case .videoCircle:
            walkieStore.audioPipeline.cancel()
            walkieStore.videoCirclePipeline.commitAndSend(chat: chat, groups: chat.groups, fallbackTarget: target)
        case .walkiePtt:
            walkieStore.videoCirclePipeline.cancel()
            walkieStore.audioPipeline.commitAndSend(chat: chat, groups: chat.groups, fallbackTarget: target)
        }
    }

    private func handleExpressCancelled(rowKey: String) {
        walkieStore.clearVideoCircleOverlay(for: rowKey)
        walkieStore.audioPipeline.cancel()
        walkieStore.videoCirclePipeline.cancel()
    }

    private func handleTriageAction(_ kind: TriageActionKind, prefs: ChatListPrefs, showsUnread: Bool) {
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
            InboxListLayout.toggleArchive(conversation, archived: !prefs.archived, chat: chat)
        }
    }

    var body: some View {
        let prefs = conversation.listPrefs(chat: chat)
        let showsUnread = ChatListRules.showsUnread(
            realUnread: conversation.realUnreadCount, manualUnread: prefs.manual_unread)
        let rowKey = conversation.accessibilityID
        WalkieSwipeChatRowView(
            state: makeRowState(rowKey: rowKey, prefs: prefs, showsUnread: showsUnread),
            actions: makeRowActions(rowKey: rowKey, prefs: prefs, showsUnread: showsUnread),
            controller: walkieStore.controller(for: rowKey),
            openRowId: $openWalkieRowID,
            cameraPreviewContent: AnyView(
                WalkieVideoCircleLivePreviewView(pipeline: walkieStore.videoCirclePipeline)
            ),
            hostsOverlayExternally: true,
            onVideoCircleOverlayChanged: { visualState, countdown, swipePhase in
                walkieStore.updateVideoCircleOverlay(
                    threadId: rowKey,
                    visualState: visualState,
                    countdown: countdown,
                    swipePhase: swipePhase
                )
            }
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
