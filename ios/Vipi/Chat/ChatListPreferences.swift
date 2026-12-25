import Foundation
#if !VIPI_NOTIFICATION_EXTENSION
import UserNotifications
import VipiCore
#endif

/// Filter modes for the inbox chat-list strip, matching `qa/protocol/chat-list-prefs-v1.json`.
enum ChatListFilterMode: String, CaseIterable, Identifiable, Sendable {
    case all
    case unread
    case groups

    var id: String { rawValue }
}

/// Extended inbox filter state keeping `ChatListFilterMode` 1:1 with `qa/protocol/chat-list-prefs-v1.json`
/// while adding the conditional `No account` chip when at least one `is_guest == true` peer is present.
enum HomeInboxFilter: Equatable, Hashable, Sendable {
    case standard(ChatListFilterMode)
    case noAccount

    var rawValue: String {
        switch self {
        case .standard(let mode): mode.rawValue
        case .noAccount: "no_account"
        }
    }
}

/// Pure `Select all` / `Deselect all` helper scoped strictly to the currently visible/filtered IDs.
enum BulkSelectionHelper {
    static func allSelected<ID: Hashable>(visible: [ID], selected: Set<ID>) -> Bool {
        !visible.isEmpty && visible.allSatisfy { selected.contains($0) }
    }

    static func toggledSelection<ID: Hashable>(visible: [ID], selected: Set<ID>) -> Set<ID> {
        if allSelected(visible: visible, selected: selected) {
            return selected.subtracting(visible)
        }
        return selected.union(visible)
    }
}

/// Batched bulk preference actions executed off `@MainActor` in a single `MessageVault` transaction.
enum BulkChatListAction: Equatable, Sendable {
    case archive(Bool)
    case mute(Bool)
    case unpin
    case markReadOrUnread(markUnread: Bool)
}

/// Outcome of attempting to pin or unpin a conversation under `ChatListRules.maxPinned`.
enum ChatListPinDecision: String, Equatable, Sendable {
    case ok
    case unarchiveAndPin = "unarchive_and_pin"
    case pinLimitReached = "pin_limit_reached"
}

/// Account-bound local chat-list preferences stored inside `MessageVault` (never `UserDefaults`).
/// Field names match `GroupLocalPreferences` JSON and `qa/protocol/chat-list-prefs-v1.json`.
struct ChatListPrefs: Codable, Equatable, Sendable {
    var muted: Bool = false
    var pinned_at_ms: Int64? = nil
    var archived: Bool = false
    var manual_unread: Bool = false

    private enum CodingKeys: String, CodingKey {
        case muted
        case pinned_at_ms
        case archived
        case manual_unread
    }

    init(
        muted: Bool = false,
        pinned_at_ms: Int64? = nil,
        archived: Bool = false,
        manual_unread: Bool = false
    ) {
        self.muted = muted
        self.pinned_at_ms = pinned_at_ms
        self.archived = archived
        self.manual_unread = manual_unread
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        muted = try c.decodeIfPresent(Bool.self, forKey: .muted) ?? false
        pinned_at_ms = try c.decodeIfPresent(Int64.self, forKey: .pinned_at_ms)
        archived = try c.decodeIfPresent(Bool.self, forKey: .archived) ?? false
        manual_unread = try c.decodeIfPresent(Bool.self, forKey: .manual_unread) ?? false
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(muted, forKey: .muted)
        try c.encodeIfPresent(pinned_at_ms, forKey: .pinned_at_ms)
        try c.encode(archived, forKey: .archived)
        try c.encode(manual_unread, forKey: .manual_unread)
    }

    var isPinned: Bool { pinned_at_ms != nil }

    var isDefault: Bool {
        !muted && pinned_at_ms == nil && !archived && !manual_unread
    }
}

/// Pure, canonical chat-list rules verified directly against `qa/protocol/chat-list-prefs-v1.json`.
/// Shared between `Vipi` and `VipiNotificationService` (zero UIKit/SwiftUI dependencies).
enum ChatListRules {
    static let maxPinned = 5
    static let unpinOnArchive = true
    static let dmVaultKind = "conversation-list-prefs"

    struct SortableItem: Equatable, Sendable {
        let key: String
        let timestampMs: Int64
        let pinnedAtMs: Int64?
        let archived: Bool
    }

    struct FilterableItem: Equatable, Sendable {
        let key: String
        let isGroup: Bool
        let realUnread: Int
        let manualUnread: Bool
        let archived: Bool
    }

    static func pinDecision(existingPinned: Int, alreadyPinned: Bool, archived: Bool) -> ChatListPinDecision {
        if alreadyPinned { return .ok }
        if existingPinned >= maxPinned { return .pinLimitReached }
        return archived ? .unarchiveAndPin : .ok
    }

    @discardableResult
    static func applyPinToggle(
        to prefs: inout ChatListPrefs,
        existingPinned: Int,
        nowMs: Int64
    ) -> ChatListPinDecision {
        let decision = pinDecision(
            existingPinned: existingPinned,
            alreadyPinned: prefs.isPinned,
            archived: prefs.archived
        )
        switch decision {
        case .pinLimitReached:
            return .pinLimitReached
        case .ok:
            if prefs.isPinned {
                prefs.pinned_at_ms = nil
            } else {
                prefs.pinned_at_ms = nowMs
            }
            return .ok
        case .unarchiveAndPin:
            prefs.archived = false
            prefs.pinned_at_ms = nowMs
            return .unarchiveAndPin
        }
    }

    static func applyArchive(to prefs: inout ChatListPrefs, archived: Bool) {
        prefs.archived = archived
        if archived && unpinOnArchive {
            prefs.pinned_at_ms = nil
        }
    }

    static func shouldAutoUnarchive(
        archived: Bool,
        isIncoming: Bool,
        isNewMessage: Bool,
        isSilent: Bool,
        isMuted: Bool
    ) -> Bool {
        archived && isIncoming && isNewMessage && !isSilent && !isMuted
    }

    static func showsUnread(realUnread: Int, manualUnread: Bool) -> Bool {
        realUnread > 0 || manualUnread
    }

    static func badgeContribution(
        realUnread: Int,
        manualUnread: Bool,
        muted: Bool,
        archived: Bool
    ) -> Int {
        if muted || archived { return 0 }
        if realUnread > 0 { return realUnread }
        return manualUnread ? 1 : 0
    }

    static func isMainOrderedBefore(
        lhsPinnedAtMs: Int64?,
        lhsTimestampMs: Int64,
        lhsKey: String,
        rhsPinnedAtMs: Int64?,
        rhsTimestampMs: Int64,
        rhsKey: String
    ) -> Bool {
        switch (lhsPinnedAtMs, rhsPinnedAtMs) {
        case let (lPin?, rPin?):
            if lPin != rPin { return lPin > rPin }
            return lhsKey < rhsKey
        case (.some, .none):
            return true
        case (.none, .some):
            return false
        case (.none, .none):
            if lhsTimestampMs != rhsTimestampMs { return lhsTimestampMs > rhsTimestampMs }
            return lhsKey < rhsKey
        }
    }

    static func partitionAndSort(_ items: [SortableItem]) -> (main: [SortableItem], archived: [SortableItem]) {
        let main = items.filter { !$0.archived }.sorted { lhs, rhs in
            isMainOrderedBefore(
                lhsPinnedAtMs: lhs.pinnedAtMs,
                lhsTimestampMs: lhs.timestampMs,
                lhsKey: lhs.key,
                rhsPinnedAtMs: rhs.pinnedAtMs,
                rhsTimestampMs: rhs.timestampMs,
                rhsKey: rhs.key
            )
        }
        let archived = items.filter(\.archived).sorted { lhs, rhs in
            if lhs.timestampMs != rhs.timestampMs { return lhs.timestampMs > rhs.timestampMs }
            return lhs.key < rhs.key
        }
        return (main, archived)
    }

    static func matchesFilter(
        _ mode: ChatListFilterMode,
        isGroup: Bool,
        realUnread: Int,
        manualUnread: Bool,
        archived: Bool
    ) -> Bool {
        if archived { return false }
        switch mode {
        case .all:
            return true
        case .unread:
            return showsUnread(realUnread: realUnread, manualUnread: manualUnread)
        case .groups:
            return isGroup
        }
    }

    static func filter(_ items: [FilterableItem], mode: ChatListFilterMode) -> [FilterableItem] {
        items.filter {
            matchesFilter(
                mode,
                isGroup: $0.isGroup,
                realUnread: $0.realUnread,
                manualUnread: $0.manualUnread,
                archived: $0.archived
            )
        }
    }
}

/// Encrypted `MessageVault` persistence for direct-chat list preferences (`conversation-list-prefs`).
enum ChatListPreferencesStore {
    static let directPrefix = "direct:"

    static func directStorageKey(_ peer: UUID) -> String {
        ConversationRef.direct(peer).storageKey
    }

    static func directStorageKey(peerKey: String) -> String {
        directPrefix + peerKey.lowercased()
    }

    static func loadDirectInTransaction(_ vault: MessageVault, peer: UUID) throws -> ChatListPrefs {
        try loadDirectInTransaction(vault, storageKey: directStorageKey(peer))
    }

    static func loadDirectInTransaction(_ vault: MessageVault, peerKey: String) throws -> ChatListPrefs {
        try loadDirectInTransaction(vault, storageKey: directStorageKey(peerKey: peerKey))
    }

    private static func loadDirectInTransaction(_ vault: MessageVault, storageKey: String) throws -> ChatListPrefs {
        guard let bytes = try vault.get(ChatListRules.dmVaultKind, storageKey) else {
            return ChatListPrefs()
        }
        return (try? JSONDecoder().decode(ChatListPrefs.self, from: bytes)) ?? ChatListPrefs()
    }

    static func loadAllDirectInTransaction(_ vault: MessageVault) throws -> [UUID: ChatListPrefs] {
        let decoder = JSONDecoder()
        var result: [UUID: ChatListPrefs] = [:]
        var cursor: String? = nil
        while true {
            let page = try vault.pageIDs(ChatListRules.dmVaultKind, prefix: directPrefix, before: cursor, limit: 100)
            if page.isEmpty { break }
            for key in page {
                let rawUUID = String(key.dropFirst(directPrefix.count))
                guard let peer = UUID(uuidString: rawUUID),
                    let bytes = try vault.get(ChatListRules.dmVaultKind, key),
                    let prefs = try? decoder.decode(ChatListPrefs.self, from: bytes),
                    !prefs.isDefault
                else { continue }
                result[peer] = prefs
            }
            if page.count < 100 { break }
            cursor = page.last
        }
        return result
    }

    static func saveDirectInTransaction(_ vault: MessageVault, peer: UUID, _ prefs: ChatListPrefs) throws {
        let storageKey = directStorageKey(peer)
        if prefs.isDefault {
            try vault.remove(ChatListRules.dmVaultKind, storageKey)
        } else {
            try vault.put(ChatListRules.dmVaultKind, storageKey, JSONEncoder().encode(prefs))
        }
    }

    static func removeDirectInTransaction(_ vault: MessageVault, peer: UUID) throws {
        try vault.remove(ChatListRules.dmVaultKind, directStorageKey(peer))
    }

    @discardableResult
    static func updateDirect(
        _ vault: MessageVault,
        peer: UUID,
        _ change: (inout ChatListPrefs) -> Void
    ) throws -> ChatListPrefs {
        try vault.transaction {
            let original = try loadDirectInTransaction(vault, peer: peer)
            var prefs = original
            change(&prefs)
            if prefs != original {
                try saveDirectInTransaction(vault, peer: peer, prefs)
            }
            return prefs
        }
    }
}

#if !VIPI_NOTIFICATION_EXTENSION
extension ChatSession {
    func chatListPrefs(for peer: UUID) -> ChatListPrefs {
        directListPrefs[peer] ?? ChatListPrefs()
    }

    func groupListPrefs(for groupID: UUID) -> ChatListPrefs {
        var prefs = groups?.cachedPreferences(groupID).chatListPrefs ?? ChatListPrefs()
        if groups?.snapshot(groupID)?.resolvedPushLevel == .muted {
            prefs.muted = true
        }
        return prefs
    }

    func isDirectMuted(_ peer: UUID) -> Bool {
        directListPrefs[peer]?.muted == true
    }

    func hasUnreadOrManualUnread(_ peer: UUID) -> Bool {
        threads.contains(where: { $0.peer == peer && $0.unread > 0 })
            || chatListPrefs(for: peer).manual_unread
    }

    var totalPinnedChatCount: Int {
        var count = 0
        for (peer, prefs) in directListPrefs where !prefs.archived && prefs.isPinned && !blockedPeers.contains(peer) {
            count += 1
        }
        if let groups {
            for group in groups.groups where group.role(for: groups.account) != nil {
                let prefs = groups.cachedPreferences(group.id)
                if !prefs.archived && prefs.pinned_at_ms != nil {
                    count += 1
                }
            }
        }
        return count
    }

    func applyLocalDirectPrefs(peer: UUID, _ prefs: ChatListPrefs) {
        if prefs.isDefault {
            directListPrefs.removeValue(forKey: peer)
        } else {
            directListPrefs[peer] = prefs
        }
    }

    @discardableResult
    func togglePin(direct peer: UUID, nowMs: Int64? = nil) -> ChatListPinDecision {
        guard let vault, !closed, !isGuestAccount, !isInBackground, !backgroundGate.isInBackground else { return .ok }
        let effectiveNow = nowMs ?? Int64(Date().timeIntervalSince1970 * 1000)
        var decision: ChatListPinDecision = .ok
        let existingPinned = totalPinnedChatCount
        do {
            let updated = try ChatListPreferencesStore.updateDirect(vault, peer: peer) { prefs in
                decision = ChatListRules.applyPinToggle(
                    to: &prefs,
                    existingPinned: existingPinned,
                    nowMs: effectiveNow
                )
            }
            if decision != .pinLimitReached {
                applyLocalDirectPrefs(peer: peer, updated)
                revision += 1
            }
        } catch {
            notice = Self.explanation(error)
        }
        return decision
    }

    @discardableResult
    func togglePin(group groupID: UUID, nowMs: Int64? = nil) -> ChatListPinDecision {
        guard let groups, !closed, !isGuestAccount, !isInBackground, !backgroundGate.isInBackground else { return .ok }
        let effectiveNow = nowMs ?? Int64(Date().timeIntervalSince1970 * 1000)
        let decision = groups.togglePin(
            groupID,
            existingPinnedCount: totalPinnedChatCount,
            nowMs: effectiveNow
        )
        if decision != .pinLimitReached {
            revision += 1
        }
        return decision
    }

    func setMuted(_ muted: Bool, direct peer: UUID) {
        guard let vault, !closed, !isInBackground, !backgroundGate.isInBackground else { return }
        do {
            let updated = try ChatListPreferencesStore.updateDirect(vault, peer: peer) { prefs in
                prefs.muted = muted
            }
            applyLocalDirectPrefs(peer: peer, updated)
            revision += 1
            if muted {
                clearDeliveredNotifications(threadIdentifier: "vipi-direct-\(peer.uuidString.lowercased())")
                DeferredAlertScheduler.cancelForDirect(account: vault.account, peer: peer)
            } else {
                rearmDeferredAlertIfHeld(scope: .direct, targetID: peer, vault: vault)
            }
            scheduleBadgeReconciliation()
        } catch {
            notice = Self.explanation(error)
        }
    }

    func setMuted(_ muted: Bool, group groupID: UUID) {
        guard let groups, !closed, !isInBackground, !backgroundGate.isInBackground else { return }
        groups.setMuted(groupID, muted)
        let defaultUnmuted = groups.snapshot(groupID)?.largeRoomBehavior.defaultPushLevel
        let targetLevel: GroupPushLevel =
            muted
            ? .muted
            : ((defaultUnmuted == nil || defaultUnmuted == .muted) ? .all : defaultUnmuted!)
        groups.applyLocalPushLevel(groupID, targetLevel)
        revision += 1
        if muted {
            clearDeliveredNotifications(threadIdentifier: "vipi-group-\(groupID.uuidString.lowercased())")
            DeferredAlertScheduler.cancelForGroup(account: groups.account, groupID: groupID)
        } else {
            rearmDeferredAlertIfHeld(scope: .group, targetID: groupID, vault: groups.store.vault)
        }
        scheduleBadgeReconciliation()
        if groups.snapshot(groupID)?.isV2 == true {
            Task { @MainActor [weak groups] in
                _ = await groups?.setPushLevel(groupID, level: targetLevel)
            }
        }
    }

    func setArchived(_ archived: Bool, direct peer: UUID) {
        guard let vault, !closed, !isGuestAccount, !isInBackground, !backgroundGate.isInBackground else { return }
        do {
            let updated = try ChatListPreferencesStore.updateDirect(vault, peer: peer) { prefs in
                ChatListRules.applyArchive(to: &prefs, archived: archived)
            }
            applyLocalDirectPrefs(peer: peer, updated)
            revision += 1
            if archived {
                clearDeliveredNotifications(threadIdentifier: "vipi-direct-\(peer.uuidString.lowercased())")
            }
            scheduleBadgeReconciliation()
        } catch {
            notice = Self.explanation(error)
        }
    }

    func setArchived(_ archived: Bool, group groupID: UUID) {
        guard let groups, !closed, !isGuestAccount, !isInBackground, !backgroundGate.isInBackground else { return }
        groups.setArchived(groupID, archived)
        revision += 1
        if archived {
            clearDeliveredNotifications(threadIdentifier: "vipi-group-\(groupID.uuidString.lowercased())")
        }
        scheduleBadgeReconciliation()
    }

    private func rearmDeferredAlertIfHeld(
        scope: EtiquetteHoldStore.Scope,
        targetID: UUID,
        vault: MessageVault
    ) {
        let gate = backgroundGate
        Task {
            guard !gate.isInBackground else { return }
            _ = await EtiquetteHoldStore.rearmIfUnmutedWithHeldMessages(
                vault, scope: scope, targetID: targetID)
        }
    }

    private func clearDeliveredNotifications(threadIdentifier: String) {
        guard !closed, !isInBackground, !backgroundGate.isInBackground else { return }
        UNUserNotificationCenter.current().getDeliveredNotifications { delivered in
            let matching = delivered.compactMap { note -> String? in
                note.request.content.threadIdentifier == threadIdentifier ? note.request.identifier : nil
            }
            if !matching.isEmpty {
                UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: matching)
            }
        }
    }

    func setManualUnread(_ unread: Bool, direct peer: UUID) {
        guard let vault, !closed, !isInBackground, !backgroundGate.isInBackground else { return }
        do {
            let updated = try ChatListPreferencesStore.updateDirect(vault, peer: peer) { prefs in
                prefs.manual_unread = unread
            }
            applyLocalDirectPrefs(peer: peer, updated)
            revision += 1
            scheduleBadgeReconciliation()
        } catch {
            notice = Self.explanation(error)
        }
    }

    func markDirectReadOrUnread(peer: UUID, markUnread: Bool) {
        guard !closed, !isInBackground, !backgroundGate.isInBackground else { return }
        if markUnread {
            setManualUnread(true, direct: peer)
        } else {
            do {
                try markRead(peer)
            } catch {
                notice = Self.explanation(error)
            }
        }
    }

    func markGroupReadOrUnread(groupID: UUID, markUnread: Bool) {
        guard let groups, !closed, !isInBackground, !backgroundGate.isInBackground else { return }
        if markUnread {
            groups.setManualUnread(groupID, true)
        } else {
            groups.markAllRead(groupID)
        }
        revision += 1
        scheduleBadgeReconciliation()
    }

    /// Executes bulk Archive, Mute, Unpin, or Read/Unread across direct chats and groups off
    /// `@MainActor` inside a single O(M) `MessageVault` write transaction with `KB-IOS-I15/I16`
    /// background abort checks and a single snapshot refresh.
    func bulkUpdateConversationsAsync(
        directPeers: [UUID],
        groupIDs: [UUID],
        action: BulkChatListAction
    ) async throws {
        guard !closed, !isInBackground, !backgroundGate.isInBackground, let vault else {
            throw CancellationError()
        }
        if case .archive = action, isGuestAccount { return }
        if case .unpin = action, isGuestAccount { return }
        let uniqueDirect = Array(Set(directPeers))
        let uniqueGroups = groups != nil ? Array(Set(groupIDs)) : []
        guard !uniqueDirect.isEmpty || !uniqueGroups.isEmpty else { return }
        var expectedDirectState: [UUID: ExpectedDirectReadState] = [:]
        if case .markReadOrUnread(false) = action {
            for thread in threads where uniqueDirect.contains(thread.peer) {
                expectedDirectState[thread.peer] = ExpectedDirectReadState(
                    unread: thread.unread,
                    latestMessageID: thread.latest?.id
                )
            }
        }
        let expectedSnapshot = expectedDirectState
        let gate = backgroundGate
        let runner = vaultWork
        let generation = runner.currentGeneration
        let batchResult = try await runner.run(expectedGeneration: generation) {
            let shouldAbort: () -> Bool = {
                gate.isInBackground || runner.isClosed || runner.currentGeneration != generation
            }
            return try Self.persistBulkChatListAction(
                vault: vault,
                directPeers: uniqueDirect,
                groupIDs: uniqueGroups,
                action: action,
                expectedDirectReadState: expectedSnapshot,
                shouldAbort: shouldAbort
            )
        }
        guard !closed, !isInBackground, !gate.isInBackground, self.vault === vault else { return }
        try finishBulkChatListUpdate(batchResult, action: action)
    }

    private struct ExpectedDirectReadState: Sendable {
        let unread: Int
        let latestMessageID: UUID?
    }

    private struct BulkChatListBatchResult: Sendable {
        let direct: [UUID: ChatListPrefs]
        let clearedDirectUnreadPeers: Set<UUID>
        let groups: [UUID: GroupLocalPreferences]
        let invalidatedGroups: Set<UUID>
        let touchedDirectThreadUnread: Bool
    }

    nonisolated private static func persistBulkChatListAction(
        vault: MessageVault,
        directPeers: [UUID],
        groupIDs: [UUID],
        action: BulkChatListAction,
        expectedDirectReadState: [UUID: ExpectedDirectReadState],
        shouldAbort: @escaping () -> Bool
    ) throws -> BulkChatListBatchResult {
        try vault.transaction(shouldAbort: shouldAbort) {
            let decoder = JSONDecoder()
            let encoder = JSONEncoder()
            var directUpdated: [UUID: ChatListPrefs] = [:]
            var clearedDirectUnreadPeers = Set<UUID>()
            var groupUpdated: [UUID: GroupLocalPreferences] = [:]
            var invalidatedGroups = Set<UUID>()
            var touchedUnread = false
            for peer in directPeers {
                if shouldAbort() { throw CancellationError() }
                let outcome = try applyBulkDirectInTransaction(
                    vault: vault,
                    peer: peer,
                    action: action,
                    expectedReadState: expectedDirectReadState[peer],
                    decoder: decoder,
                    encoder: encoder
                )
                directUpdated[peer] = outcome.prefs
                if outcome.touchedUnread {
                    touchedUnread = true
                    clearedDirectUnreadPeers.insert(peer)
                } else if outcome.clearNotification {
                    clearedDirectUnreadPeers.insert(peer)
                }
            }
            for groupID in groupIDs {
                if shouldAbort() { throw CancellationError() }
                let outcome = try applyBulkGroupInTransaction(
                    vault: vault,
                    groupID: groupID,
                    action: action,
                    decoder: decoder,
                    encoder: encoder,
                    shouldAbort: shouldAbort
                )
                groupUpdated[groupID] = outcome.prefs
                if outcome.invalidated { invalidatedGroups.insert(groupID) }
            }
            return BulkChatListBatchResult(
                direct: directUpdated,
                clearedDirectUnreadPeers: clearedDirectUnreadPeers,
                groups: groupUpdated,
                invalidatedGroups: invalidatedGroups,
                touchedDirectThreadUnread: touchedUnread
            )
        }
    }

    nonisolated private static func latestIDFromCursor(_ cursor: String?) -> UUID? {
        guard let cursor, let slash = cursor.lastIndex(of: "/") else { return nil }
        return UUID(uuidString: String(cursor[cursor.index(after: slash)...]))
    }

    nonisolated private static func applyBulkDirectInTransaction(
        vault: MessageVault,
        peer: UUID,
        action: BulkChatListAction,
        expectedReadState: ExpectedDirectReadState?,
        decoder: JSONDecoder,
        encoder: JSONEncoder
    ) throws -> (prefs: ChatListPrefs, touchedUnread: Bool, clearNotification: Bool) {
        let original = try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer)
        var prefs = original
        var touchedUnread = false
        var clearNotification = false
        switch action {
        case .archive(let archived):
            ChatListRules.applyArchive(to: &prefs, archived: archived)
        case .mute(let muted):
            prefs.muted = muted
        case .unpin:
            prefs.pinned_at_ms = nil
        case .markReadOrUnread(let markUnread):
            if markUnread {
                prefs.manual_unread = true
            } else {
                let peerKey = peer.uuidString.lowercased()
                if let data = try vault.get("thread", peerKey) {
                    var summary = try decoder.decode(ConversationHistory.Summary.self, from: data)
                    let persistedLatest = latestIDFromCursor(summary.latestDisplay ?? summary.latest)
                    let arrivalRaced =
                        expectedReadState.map { expected in
                            summary.unread > expected.unread || persistedLatest != expected.latestMessageID
                        } ?? false
                    if !arrivalRaced {
                        prefs.manual_unread = false
                        clearNotification = true
                        try EtiquetteHoldStore.clearConversationInTransaction(
                            vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
                        if summary.unread != 0 {
                            summary.unread = 0
                            try vault.put("thread", peerKey, encoder.encode(summary))
                            touchedUnread = true
                        }
                    }
                } else {
                    prefs.manual_unread = false
                    clearNotification = true
                    try EtiquetteHoldStore.clearConversationInTransaction(
                        vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
                }
            }
        }
        if prefs != original {
            try ChatListPreferencesStore.saveDirectInTransaction(vault, peer: peer, prefs)
        }
        return (prefs, touchedUnread, clearNotification)
    }

    nonisolated private static func applyBulkGroupInTransaction(
        vault: MessageVault,
        groupID: UUID,
        action: BulkChatListAction,
        decoder: JSONDecoder,
        encoder: JSONEncoder,
        shouldAbort: (() -> Bool)? = nil
    ) throws -> (prefs: GroupLocalPreferences, invalidated: Bool) {
        let groupKey = groupID.uuidString.lowercased()
        if case .markReadOrUnread(false) = action {
            let changed = try GroupsStore.markAllReadInTransaction(
                vault: vault, group: groupID, decoder: decoder, encoder: encoder, shouldAbort: shouldAbort)
            let reloaded =
                try vault.get("group-preferences", groupKey).map {
                    try decoder.decode(GroupLocalPreferences.self, from: $0)
                } ?? GroupLocalPreferences()
            return (reloaded, changed)
        }
        let original =
            try vault.get("group-preferences", groupKey).map {
                try decoder.decode(GroupLocalPreferences.self, from: $0)
            } ?? GroupLocalPreferences()
        var prefs = original
        switch action {
        case .archive(let archived):
            var listPrefs = prefs.chatListPrefs
            ChatListRules.applyArchive(to: &listPrefs, archived: archived)
            prefs.archived = listPrefs.archived
            prefs.pinned_at_ms = listPrefs.pinned_at_ms
        case .mute(let muted):
            prefs.muted = muted
        case .unpin:
            prefs.pinned_at_ms = nil
        case .markReadOrUnread(let markUnread):
            prefs.manual_unread = markUnread
        }
        if prefs != original {
            try vault.put("group-preferences", groupKey, encoder.encode(prefs))
        }
        return (prefs, false)
    }

    private func finishBulkChatListUpdate(
        _ batchResult: BulkChatListBatchResult,
        action: BulkChatListAction
    ) throws {
        let shouldClearDirect = action == .archive(true) || action == .mute(true)
        let isMarkRead = action == .markReadOrUnread(markUnread: false)
        for (peer, prefs) in batchResult.direct {
            applyLocalDirectPrefs(peer: peer, prefs)
            if shouldClearDirect || (isMarkRead && batchResult.clearedDirectUnreadPeers.contains(peer)) {
                clearDeliveredNotifications(threadIdentifier: "vipi-direct-\(peer.uuidString.lowercased())")
                if action == .mute(true) || isMarkRead, let vault {
                    DeferredAlertScheduler.cancelForDirect(account: vault.account, peer: peer)
                }
            } else if action == .mute(false), let vault {
                rearmDeferredAlertIfHeld(scope: .direct, targetID: peer, vault: vault)
            }
        }
        applyBulkGroupUpdates(batchResult, action: action)
        if batchResult.touchedDirectThreadUnread {
            try reload()
        } else {
            revision += 1
        }
        scheduleBadgeReconciliation()
    }

    private func applyBulkGroupUpdates(
        _ batchResult: BulkChatListBatchResult,
        action: BulkChatListAction
    ) {
        guard let groups, !batchResult.groups.isEmpty else { return }
        let isMarkRead = action == .markReadOrUnread(markUnread: false)
        for (groupID, prefs) in batchResult.groups {
            groups.recordPreferencesWrite(groupID, prefs)
            if batchResult.invalidatedGroups.contains(groupID) {
                groups.store.invalidateInbox(groupID)
            }
            if action == .archive(true) || isMarkRead {
                clearDeliveredNotifications(threadIdentifier: "vipi-group-\(groupID.uuidString.lowercased())")
                if isMarkRead {
                    DeferredAlertScheduler.cancelForGroup(account: groups.account, groupID: groupID)
                }
            } else if case .mute(let muted) = action {
                applyBulkGroupMute(groupID: groupID, muted: muted, groups: groups)
            }
        }
        groups.revision += 1
    }

    private func applyBulkGroupMute(groupID: UUID, muted: Bool, groups: GroupsSession) {
        let defaultUnmuted = groups.snapshot(groupID)?.largeRoomBehavior.defaultPushLevel
        let targetLevel: GroupPushLevel =
            muted
            ? .muted
            : ((defaultUnmuted == nil || defaultUnmuted == .muted) ? .all : defaultUnmuted!)
        groups.applyLocalPushLevel(groupID, targetLevel)
        if muted {
            clearDeliveredNotifications(threadIdentifier: "vipi-group-\(groupID.uuidString.lowercased())")
            DeferredAlertScheduler.cancelForGroup(account: groups.account, groupID: groupID)
        } else {
            rearmDeferredAlertIfHeld(scope: .group, targetID: groupID, vault: groups.store.vault)
        }
        if groups.snapshot(groupID)?.isV2 == true {
            Task { @MainActor [weak groups] in
                _ = await groups?.setPushLevel(groupID, level: targetLevel)
            }
        }
    }

    /// Reconciles the iOS Home Screen app badge off `@MainActor` after foreground mutations.
    func scheduleBadgeReconciliation(sceneActive: Bool = true) {
        guard sceneActive, !closed, !isInBackground, !backgroundGate.isInBackground,
            !isGuestAccount, let vault, let account = profile?.id
        else { return }
        badgeReconcileTask?.cancel()
        let gate = backgroundGate
        let runner = vaultWork
        let generation = runner.currentGeneration
        badgeReconcileTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .milliseconds(80))
            guard !Task.isCancelled, let self, !self.closed, !self.isInBackground,
                !gate.isInBackground, !self.isGuestAccount, self.vault === vault
            else { return }
            let count: Int? = try? await runner.run(expectedGeneration: generation) {
                guard !Task.isCancelled, !gate.isInBackground else { return nil }
                return try vault.readTransaction(shouldAbort: { gate.isInBackground }) {
                    try NotificationGroupV2Envelope.totalUnreadCountInTransaction(vault, account: account)
                }
            }
            guard !Task.isCancelled, !self.closed, !self.isInBackground,
                !gate.isInBackground, let count
            else { return }
            UNUserNotificationCenter.current().setBadgeCount(max(0, count)) { _ in }
        }
    }
}
#endif
