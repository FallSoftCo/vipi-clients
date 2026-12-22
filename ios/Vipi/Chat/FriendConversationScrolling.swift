import SwiftUI
import VipiCore

struct ConversationViewport: Equatable {
    // Point scroll commands use native contentOffset; visibleRect has a
    // different origin after content/safe-area/keyboard insets are applied.
    let offset: CGFloat
    let visibleOffset: CGFloat
    let height: CGFloat
    let containerHeight: CGFloat
    let content: CGFloat
    let bottomInset: CGFloat
    let topInset: CGFloat
    let leadingInset: CGFloat
    // ScrollGeometry's visible height includes safe-area/keyboard insets on
    // this native path; containerHeight is the already clipped field.
    // Substituting that clipped height counts those insets twice.
    var latestScrollY: CGFloat { max(-topInset, content + bottomInset - height) }
    var nearBottom: Bool { content + bottomInset - offset - height <= 44 }
}

/// Imperative scroll/row geometry storage that must not invalidate SwiftUI's `FriendConversationView.body`
/// on every scroll frame or lazy row measurement.
@MainActor final class DirectTimelineGeometryBox {
    var messageFrames: [UUID: CGRect] = [:]
    var timelineFrame = CGRect.zero
    var composerFrame = CGRect.zero
    var peerTypingFrame = CGRect.zero
    var viewportTopInset: CGFloat = 0
    var viewportContainerHeight: CGFloat = 0
    var viewportHeight: CGFloat = 0
    var viewportBottomInset: CGFloat = 0
    var viewportLeadingInset: CGFloat = 0
    var latestScrollY: CGFloat = 0
    var scrollOffset: CGFloat = 0
    var firstMessageFrame = CGRect.zero
    var pageAnchorFrame = CGRect.zero
    var textSizeAnchorFrame = CGRect.zero
    var reportedIncoming = Set<UUID>()
    var reportedOutgoing = Set<UUID>()
    var readingStableAnchors: [FriendConversationView.ReadingPositionAnchor] = []
    var busyRetryCount = 0
    var busyRetryTask: Task<Void, Never>?
    var refreshGeneration = 0
    static let maxBusyRetries = 5
    static let busyRetryDelaysMs = [60, 120, 240, 480, 960]

    static func nextBusyRetryDelayMs(attempt: Int) -> Int? {
        guard attempt >= 0, attempt < maxBusyRetries else { return nil }
        return busyRetryDelaysMs[attempt]
    }

    func resetForManualRetry() {
        busyRetryCount = 0
        busyRetryTask?.cancel()
        busyRetryTask = nil
    }

    /// Schedules a bounded exponential backoff retry for `SQLITE_BUSY`, returning a
    /// recoverable user-facing error message once all retries are exhausted.
    @discardableResult
    func handleRefreshError(
        _ error: Error,
        generation: Int,
        isActive: @escaping @MainActor () -> Bool,
        retry: @escaping @MainActor () async -> Void
    ) -> String? {
        guard refreshGeneration == generation else { return nil }
        if ChatSession.isSQLiteBusyError(error) {
            let attempt = busyRetryCount
            if let delayMs = Self.nextBusyRetryDelayMs(attempt: attempt) {
                busyRetryCount = attempt + 1
                busyRetryTask?.cancel()
                busyRetryTask = Task { @MainActor in
                    do { try await Task.sleep(for: .milliseconds(delayMs)) } catch { return }
                    guard !Task.isCancelled, isActive() else { return }
                    await retry()
                }
                return nil
            }
            return String(localized: "Your messages are temporarily busy. Please try again.")
        }
        return String(localized: "Your saved messages couldn’t be opened. Please try again.")
    }
}

extension FriendConversationView {
    var messageFrames: [UUID: CGRect] {
        get { ui.timelineGeometry.messageFrames }
        nonmutating set { ui.timelineGeometry.messageFrames = newValue }
    }
    var timelineFrame: CGRect {
        get { ui.timelineGeometry.timelineFrame }
        nonmutating set {
            ui.timelineGeometry.timelineFrame = newValue
            syncBottomResizeAnchor()
        }
    }
    var composerFrame: CGRect {
        get { ui.timelineGeometry.composerFrame }
        nonmutating set { ui.timelineGeometry.composerFrame = newValue }
    }
    var peerTypingFrame: CGRect {
        get { ui.timelineGeometry.peerTypingFrame }
        nonmutating set { ui.timelineGeometry.peerTypingFrame = newValue }
    }
    var viewportTopInset: CGFloat {
        get { ui.timelineGeometry.viewportTopInset }
        nonmutating set { ui.timelineGeometry.viewportTopInset = newValue }
    }
    var viewportContainerHeight: CGFloat {
        get { ui.timelineGeometry.viewportContainerHeight }
        nonmutating set { ui.timelineGeometry.viewportContainerHeight = newValue }
    }
    var viewportHeight: CGFloat {
        get { ui.timelineGeometry.viewportHeight }
        nonmutating set { ui.timelineGeometry.viewportHeight = newValue }
    }
    var viewportBottomInset: CGFloat {
        get { ui.timelineGeometry.viewportBottomInset }
        nonmutating set { ui.timelineGeometry.viewportBottomInset = newValue }
    }
    var viewportLeadingInset: CGFloat {
        get { ui.timelineGeometry.viewportLeadingInset }
        nonmutating set { ui.timelineGeometry.viewportLeadingInset = newValue }
    }
    var latestScrollY: CGFloat {
        get { ui.timelineGeometry.latestScrollY }
        nonmutating set {
            ui.timelineGeometry.latestScrollY = newValue
            syncBottomResizeAnchor()
        }
    }
    var scrollOffset: CGFloat {
        get { ui.timelineGeometry.scrollOffset }
        nonmutating set { ui.timelineGeometry.scrollOffset = newValue }
    }
    var firstMessageFrame: CGRect {
        get { ui.timelineGeometry.firstMessageFrame }
        nonmutating set { ui.timelineGeometry.firstMessageFrame = newValue }
    }
    var pageAnchorFrame: CGRect {
        get { ui.timelineGeometry.pageAnchorFrame }
        nonmutating set { ui.timelineGeometry.pageAnchorFrame = newValue }
    }
    var textSizeAnchorFrame: CGRect {
        get { ui.timelineGeometry.textSizeAnchorFrame }
        nonmutating set { ui.timelineGeometry.textSizeAnchorFrame = newValue }
    }
    var reportedIncoming: Set<UUID> {
        get { ui.timelineGeometry.reportedIncoming }
        nonmutating set { ui.timelineGeometry.reportedIncoming = newValue }
    }
    var reportedOutgoing: Set<UUID> {
        get { ui.timelineGeometry.reportedOutgoing }
        nonmutating set { ui.timelineGeometry.reportedOutgoing = newValue }
    }
    var readingStableAnchors: [ReadingPositionAnchor] {
        get { ui.timelineGeometry.readingStableAnchors }
        nonmutating set { ui.timelineGeometry.readingStableAnchors = newValue }
    }
    func syncBottomResizeAnchor() {
        let next = visibleTimeline.height > 120 && latestScrollY > -viewportTopInset + 1
        if ui.canAnchorBottomResize != next { ui.canAnchorBottomResize = next }
    }
    var visibleTimeline: CGRect {
        ChatMessageVisibility.viewport(
            frame: timelineFrame, containerHeight: viewportContainerHeight,
            topInset: viewportTopInset, bottomInset: viewportBottomInset, composer: composerFrame)
    }
    func reportVisibleMessages() {
        QualificationHooks.recordTimelineViewportAndRows(viewport: visibleTimeline, rows: messageFrames)
        var incoming = Set<UUID>(), outgoing = Set<UUID>()
        if canReportVisible {
            let viewport = visibleTimeline
            for item in ui.messages where item.state != "imported" {
                guard let frame = messageFrames[item.id], frame.height > 0 else { continue }
                guard ChatMessageVisibility.containsReadableMessage(frame, in: viewport) else { continue }
                if item.outgoing { outgoing.insert(item.id) } else { incoming.insert(item.id) }
            }
        }
        guard incoming != reportedIncoming || outgoing != reportedOutgoing else { return }
        reportedIncoming = incoming
        reportedOutgoing = outgoing
        chat.visibleMessages(
            peer, incoming: incoming.sorted { $0.uuidString < $1.uuidString },
            outgoing: outgoing.sorted { $0.uuidString < $1.uuidString })
        QualificationHooks.recordVisibleGeometry(
            viewport: visibleTimeline, incoming: incoming, outgoing: outgoing, foreground: canReportVisible)
    }
    func captureModeAnchor(for mode: ImmersionMode) {
        ui.modeAnchorTask?.cancel()
        ui.modeAnchorTask = nil
        ui.modeAnchor = nil
        QualificationHooks.recordModeSwitch(
            next: mode.rawValue, followingLatest: ui.followingLatest, composing: ui.composing, count: ui.messages.count,
            offset: scrollOffset, bottomInset: viewportBottomInset)
        if ui.followingLatest {
            ui.viewportRestore?.cancel()
            ui.viewportRestore = nil
            // Keep the existing visual position while the new face measures.
            // The size-change anchor and an explicit scroll cannot both own
            // this resize without applying the keyboard inset twice.
            return
        }
        guard !ui.scrolling, ui.pageRestore == nil, ui.textSizeRestore == nil else { return }
        let viewport = visibleTimeline
        let visible = messageFrames.filter { $0.value.intersects(viewport) }
        guard let first = visible.min(by: { $0.value.minY < $1.value.minY }) else { return }
        ui.modeAnchor = .init(
            message: first.key, top: first.value.minY - viewport.minY,
            mode: mode, visibleIDs: Set(visible.keys))
    }
    func settleModeAnchor() {
        guard ui.modeAnchor != nil, ui.modeAnchorTask == nil else { return }
        ui.modeAnchorTask = Task { @MainActor in
            // Read all updated lazy-row frames from the same layout pass.
            do { try await Task.sleep(for: .milliseconds(16)) } catch { return }
            ui.modeAnchorTask = nil
            guard let anchor = ui.modeAnchor, !ui.followingLatest, !ui.userScrolling, !ui.copyOriginal.holdingLayout,
                ui.immersion.mode == anchor.mode, let row = messageFrames[anchor.message]
            else { return }
            let delta = row.minY - visibleTimeline.minY - anchor.top
            if abs(delta) > 0.5 {
                scrollVertically(to: scrollOffset + delta)
            } else if ui.messages.lazy.filter({ anchor.visibleIDs.contains($0.id) }).allSatisfy({
                ui.immersion.phase(for: ui.immersion.identity(messageID: $0.id.uuidString, text: $0.text))
                    != .translating
            }) {
                ui.modeAnchor = nil
            }
        }
    }
    func visibleReadingAnchors() -> [ReadingPositionAnchor] {
        let viewport = visibleTimeline
        guard viewport.height > 0 else { return [] }
        let intersecting = messageFrames.filter { $0.value.intersects(viewport) }.sorted {
            $0.value.minY < $1.value.minY
        }
        let inView = intersecting.filter { $0.value.minY >= viewport.minY + 4 }
        let aboveTop = intersecting.filter { $0.value.minY < viewport.minY + 4 }.reversed()
        return (inView + aboveTop).map { ReadingPositionAnchor(message: $0.key, top: $0.value.minY - viewport.minY) }
    }
    func recordReadingAnchorsIfAvailable() {
        let anchors = visibleReadingAnchors()
        if !anchors.isEmpty { readingStableAnchors = anchors }
    }
    @MainActor
    func restoreReadingPosition(anchors: [ReadingPositionAnchor], fallbackID: UUID) async {
        // Keep reading across multi-frame keyboard and LazyVStack estimate shifts
        // using any surviving visible row before falling back to a single ID scroll.
        var settled = 0
        var didIDFallback = false
        var pendingCommand: (message: UUID, rowMinY: CGFloat)?
        for step in 0..<14 {
            await Task.yield()
            guard !Task.isCancelled else { return }
            guard !ui.followingLatest, !ui.userScrolling, !ui.copyOriginal.holdingLayout,
                ui.messages.contains(where: { $0.id == fallbackID })
            else {
                ui.readingRestore = nil
                return
            }
            if let match = anchors.first(where: { messageFrames[$0.message] != nil }),
                let row = messageFrames[match.message]
            {
                didIDFallback = false
                if let pending = pendingCommand,
                    pending.message == match.message,
                    abs(pending.rowMinY - row.minY) < 0.5
                {
                    // Wait for onGeometryChange to report the post-scroll row frame so we never
                    // compound the same delta across multiple ticks of a keyboard resize animation.
                    settled = 0
                } else {
                    pendingCommand = nil
                    let delta = row.minY - visibleTimeline.minY - match.top
                    if abs(delta) > max(viewportHeight, 900) {
                        settled = 0
                    } else if abs(delta) > 0.5 {
                        let target = min(latestScrollY, max(-viewportTopInset, scrollOffset + delta))
                        if abs(target - scrollOffset) > 0.5 {
                            settled = 0
                            pendingCommand = (match.message, row.minY)
                            scrollVertically(to: target)
                        } else {
                            settled += 1
                            if settled >= 2 { break }
                        }
                    } else {
                        settled += 1
                        if settled >= 2 { break }
                    }
                }
            } else {
                pendingCommand = nil
                settled = 0
                if step >= 2 && !didIDFallback {
                    didIDFallback = true
                    ui.scrollController.scrollTo(id: fallbackID, anchor: .top)
                }
            }
            do { try await Task.sleep(for: .milliseconds(35)) } catch { return }
        }
        guard !Task.isCancelled else { return }
        ui.readingRestore = nil
        if !ui.followingLatest && !ui.userScrolling { recordReadingAnchorsIfAvailable() }
    }
    func cancelPageRestoration() {
        ui.modeAnchorTask?.cancel()
        ui.modeAnchorTask = nil
        ui.modeAnchor = nil
        ui.pageRestore?.cancel()
        ui.pageRestore = nil
        ui.pageAnchorID = nil
        ui.readingRestore?.cancel()
        ui.readingRestore = nil
        readingStableAnchors = []
    }
    func scrollVertically(to y: CGFloat) {
        // Keyboard resizing can make the y-only overload choose x = 0 even
        // while the measured scroll content still has a horizontal inset.
        // Preserve that inset explicitly when restoring a vertical position.
        // ScrollPosition points start at content origin, while UIKit geometry
        // reports contentOffset with the top inset subtracted. Convert once.
        ui.scrollController.scrollTo(x: -viewportLeadingInset, y: y + viewportTopInset)
    }
    func settleMeasuredLatest() {
        guard ui.followingLatest, !ui.scrolling, !ui.copyOriginal.holdingLayout, ui.textSizeRestore == nil else {
            return
        }
        ui.viewportRestore?.cancel()
        ui.viewportRestore = Task { @MainActor in
            do { try await Task.sleep(for: .milliseconds(80)) } catch { return }
            guard ui.followingLatest, !ui.scrolling, !ui.copyOriginal.holdingLayout else { return }
            scrollToLatest("measured_latest_row")
            ui.viewportRestore = nil
        }
    }
    var measuredLatestScrollY: CGFloat {
        guard let last = ui.messages.last, let frame = messageFrames[last.id], frame.height > 0,
            visibleTimeline.height > 0
        else { return latestScrollY }
        let bottom =
            chat.isPeerTyping(peer) && peerTypingFrame.height > 0 ? max(frame.maxY, peerTypingFrame.maxY) : frame.maxY
        // Match real clipped global coordinates, after lazy row measurement.
        // A short conversation stays at its natural top rather than overscrolling.
        // Lazy rows can briefly report a global frame outside the current
        // content extent. Never command an impossible offset from that estimate.
        let desired = scrollOffset + bottom - (visibleTimeline.maxY - 18)
        return min(latestScrollY, max(-viewportTopInset, desired))
    }
    func scrollToLatest(_ reason: String) {
        guard !ui.copyOriginal.holdingLayout else { return }
        let target = measuredLatestScrollY
        guard abs(scrollOffset - target) > 0.5 else { return }
        QualificationHooks.recordLatestScrollCommand(
            reason: reason, target: target, topInset: viewportTopInset, fallback: latestScrollY,
            leadingInset: viewportLeadingInset, offset: scrollOffset, viewportHeight: viewportHeight,
            bottomInset: viewportBottomInset, followingLatest: ui.followingLatest, scrolling: ui.scrolling)
        if let last = ui.messages.last, messageFrames[last.id] != nil {
            scrollVertically(to: target)
        } else {
            ui.scrollController.scrollTo(id: Self.bottomScrollID, anchor: .bottom)
        }
    }
    struct DirectRefreshPayload: Sendable {
        let current: [ChatItem]
        let compose: String?
        let savedFeatures: ChatFeatures?
        let didMarkRead: Bool
        let reactions: [UUID: [MessageReactions.Entry]]
        let quotes: [UUID: ChatItem]
        let decisions: [DecisionViewModel]
        let callMe: CallMeActiveRecord?
    }

    nonisolated static func loadDirectRefreshPayload(
        history: ConversationHistory?,
        vault: MessageVault?,
        account: UUID?,
        targetPeer: UUID,
        existingMessages: [ChatItem],
        wasLoaded: Bool,
        shouldMarkRead: Bool,
        hasUnread: Bool,
        allowCallMe: Bool,
        nowMs: Int64,
        storageKey: String,
        ref: ConversationRef,
        isCurrent: @escaping @Sendable () -> Bool = { true }
    ) throws -> DirectRefreshPayload {
        guard isCurrent() else { throw CancellationError() }
        let current = try history?.messages(peer: targetPeer, before: nil) ?? []
        let compose = wasLoaded ? nil : (try history?.composeDraft(targetPeer) ?? "")
        let savedFeatures = wasLoaded ? nil : MessageComposerContext.saved(vault, conversation: storageKey)
        var didMarkRead = false
        if shouldMarkRead && hasUnread {
            try history?.markRead(targetPeer, isCurrent: isCurrent)
            didMarkRead = true
        }
        let ids = Set(current.map(\.id))
        let combined = (current + existingMessages.filter { !ids.contains($0.id) })
            .sorted(by: ChatItem.isOrderedBefore)
        let reactions: [UUID: [MessageReactions.Entry]]
        if let account, let vault {
            let targets = combined.map { (id: $0.id, author: $0.outgoing ? account : targetPeer) }
            reactions =
                (try? MessageReactions.entriesBatch(
                    vault, scope: .direct, conversation: targetPeer, targets: targets)) ?? [:]
        } else {
            reactions = [:]
        }
        var byID: [UUID: ChatItem] = [:]
        byID.reserveCapacity(combined.count)
        for item in combined { byID[item.id] = item }
        var quotes: [UUID: ChatItem] = [:]
        for item in combined {
            guard let reply = item.features?.reply else { continue }
            if let existing = byID[reply.message_id] {
                quotes[reply.message_id] = existing
            } else if quotes[reply.message_id] == nil,
                let original = try? history?.original(reply.message_id, peer: targetPeer, author: reply.sender_id)
            {
                quotes[reply.message_id] = original
            }
        }
        let decisions =
            vault.map {
                DecisionCollabCodec.activeDecisions(
                    from: VipiCollabStore.list($0, ref: ref, kind: .decision), nowMs: nowMs)
            } ?? []
        let callMe =
            allowCallMe
            ? vault.flatMap { CallMeStore.readActivePing(in: $0, peer: targetPeer, now: nowMs) } : nil
        return DirectRefreshPayload(
            current: current, compose: compose, savedFeatures: savedFeatures, didMarkRead: didMarkRead,
            reactions: reactions, quotes: quotes, decisions: decisions, callMe: callMe)
    }

    func refresh() {
        Task { @MainActor in
            await refreshAsync()
        }
    }

    @MainActor
    func retryDirectRefreshAfterError() async {
        ui.timelineGeometry.resetForManualRetry()
        ui.error = nil
        await refreshAsync()
    }

    @MainActor
    func refreshAsync() async {
        ui.timelineGeometry.refreshGeneration &+= 1
        let gen = ui.timelineGeometry.refreshGeneration
        let wasLoaded = ui.loaded
        let previousIDs = Set(ui.messages.map(\.id))
        let existingMessages = ui.messages
        let shouldMarkRead = ui.followingLatest && scenePhase == .active
        let hasUnread = chat.hasUnreadOrManualUnread(peer)
        let initialUnreadCount = chat.threads.first(where: { $0.peer == peer })?.unread ?? 0
        let account = chat.profile?.id
        let vault = chat.feedbackVault
        let history = chat.history
        let targetPeer = peer
        let allowCallMe =
            !blocked && !isMessageRequest && (account == targetPeer || chat.acceptedPeers.contains(targetPeer))
        let nowMs = chat.now
        let storageKey = ConversationRef.direct(targetPeer).storageKey
        let ref = ConversationRef.direct(targetPeer)
        let vaultWork = chat.vaultWork
        let generation = vaultWork.currentGeneration

        do {
            let payload: DirectRefreshPayload = try await vaultWork.run(expectedGeneration: generation) {
                let isCurrent: @Sendable () -> Bool = {
                    !Task.isCancelled && !vaultWork.isClosed && vaultWork.currentGeneration == generation
                }
                return try Self.loadDirectRefreshPayload(
                    history: history, vault: vault, account: account, targetPeer: targetPeer,
                    existingMessages: existingMessages, wasLoaded: wasLoaded, shouldMarkRead: shouldMarkRead,
                    hasUnread: hasUnread, allowCallMe: allowCallMe, nowMs: nowMs, storageKey: storageKey, ref: ref,
                    isCurrent: isCurrent)
            }
            guard !Task.isCancelled, ui.timelineGeometry.refreshGeneration == gen else { return }
            ui.timelineGeometry.busyRetryCount = 0
            ui.timelineGeometry.busyRetryTask?.cancel()
            ui.timelineGeometry.busyRetryTask = nil
            let ids = Set(payload.current.map(\.id))
            if wasLoaded && !ui.followingLatest {
                ui.unseenIncoming.formUnion(
                    payload.current.filter { !$0.outgoing && $0.state != "imported" && !previousIDs.contains($0.id) }
                        .map(\.id))
            }
            let updated = (payload.current + ui.messages.filter { !ids.contains($0.id) })
                .sorted(by: ChatItem.isOrderedBefore)
            let hasNewRows = updated.count > ui.messages.count || updated.contains { !previousIDs.contains($0.id) }
            if wasLoaded && hasNewRows {
                ui.animateMessageInsertions = true
                withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    ui.messages = updated
                }
            } else {
                ui.messages = updated
            }
            if !ui.loaded {
                if ui.text.isEmpty { ui.text = payload.compose ?? "" }
                if ui.actionDraft.reply == nil && ui.actionDraft.preview == nil {
                    ui.actionDraft.restore(payload.savedFeatures)
                }
                ui.earlierAvailable = payload.current.count == 50
                ui.loaded = true
                captureInitialUnreadDigestIfNeeded(initialUnreadCount: initialUnreadCount)
            }
            ui.reactionsSnapshot = payload.reactions
            ui.quotedOriginalsSnapshot = payload.quotes
            ui.activeDecisionsSnapshot = payload.decisions
            ui.activeCallMeSnapshot = payload.callMe
            reportVisibleMessages()
            ui.error = nil
            if payload.didMarkRead {
                try? await chat.reloadAsync()
                chat.scheduleBadgeReconciliation(sceneActive: scenePhase == .active)
            }
        } catch is CancellationError {
            return
        } catch {
            handleDirectRefreshError(error, generation: gen)
        }
    }

    @MainActor
    private func handleDirectRefreshError(_ error: Error, generation: Int) {
        if let message = ui.timelineGeometry.handleRefreshError(
            error, generation: generation,
            isActive: { ui.conversationActive },
            retry: { await refreshAsync() })
        {
            ui.error = message
        }
    }
    func refreshBodySnapshots() {
        if let account = chat.profile?.id, let vault = chat.feedbackVault {
            let targets: [(id: UUID, author: UUID)] = ui.messages.map { item in
                (id: item.id, author: item.outgoing ? account : peer)
            }
            ui.reactionsSnapshot =
                (try? MessageReactions.entriesBatch(
                    vault, scope: .direct, conversation: peer, targets: targets)) ?? [:]
        } else {
            ui.reactionsSnapshot = [:]
        }
        var byID: [UUID: ChatItem] = [:]
        byID.reserveCapacity(ui.messages.count)
        for item in ui.messages { byID[item.id] = item }
        var quotes: [UUID: ChatItem] = [:]
        for item in ui.messages {
            guard let reply = item.features?.reply else { continue }
            if let existing = byID[reply.message_id] {
                quotes[reply.message_id] = existing
            } else if quotes[reply.message_id] == nil,
                let original = chat.quotedOriginal(reply.message_id, peer: peer, author: reply.sender_id)
            {
                quotes[reply.message_id] = original
            }
        }
        ui.quotedOriginalsSnapshot = quotes
        ui.activeDecisionsSnapshot = directCollabContext?.activeDecisions() ?? []
        ui.activeCallMeSnapshot = (!blocked && !isMessageRequest) ? chat.activeCallMePing(for: peer) : nil
    }
    func earlier() {
        do {
            let anchorID = ui.messages.first?.id
            let frame = firstMessageFrame
            let relativeY = frame.minY / max(1, viewportHeight - frame.height)
            ui.pageRestore?.cancel()
            ui.readingRestore?.cancel()
            ui.readingRestore = nil
            ui.pageAnchorID = anchorID
            pageAnchorFrame = frame
            let page = try chat.messages(peer, before: ui.messages.map(\.cursor).min())
            let ids = Set(ui.messages.map(\.id))
            ui.messages = (page.filter { !ids.contains($0.id) } + ui.messages).sorted(by: ChatItem.isOrderedBefore)
            ui.earlierAvailable = page.count == 50
            refreshBodySnapshots()
            if let anchorID {
                ui.followingLatest = false
                ui.pageRestore = Task { @MainActor in
                    do { try await Task.sleep(for: .milliseconds(25)) } catch { return }
                    guard !Task.isCancelled else { return }
                    ui.scrollController.scrollTo(id: anchorID, anchor: UnitPoint(x: 0.5, y: relativeY))
                    // Lazy row estimates can make ID restoration inaccurate on
                    // iPadOS 18. Preserve the measured row position as the new
                    // page lays out. A fresh touch cancels this bounded settling.
                    var settled = 0
                    for _ in 0..<16 {
                        do { try await Task.sleep(for: .milliseconds(40)) } catch { return }
                        guard ui.pageAnchorID == anchorID else { return }
                        let delta = pageAnchorFrame.minY - frame.minY
                        if abs(delta) > 0.5 {
                            settled = 0
                            scrollVertically(to: scrollOffset + delta)
                        } else {
                            settled += 1
                            if settled >= 2 { break }
                        }
                    }
                    ui.pageAnchorID = nil
                    ui.pageRestore = nil
                    recordReadingAnchorsIfAvailable()
                }
            }
        } catch { ui.error = String(localized: "Earlier messages couldn’t be opened. Please try again.") }
    }
}
