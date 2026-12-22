import Foundation

/// Read canonical encrypted records in short read transactions. Uses the `group-history`
/// index newest-first only once backfill is complete and stops at the monotonic read watermark
/// (O(1 + unread)), accounting for bounded `explicitUnreadIDs` below the watermark.
struct GroupInboxSummary: Sendable {
    struct Latest: Sendable {
        let id: UUID
        let timestamp: Int64
        let line: String
    }
    var latest: Latest?
    var unread = 0

    private static func isEligible(_ message: GroupMessage, group: UUID, account: UUID) -> Bool {
        message.groupID == group && !message.isNonTimelineEvent && message.withheldReason == nil
            && (message.sender == account ? message.delivery == .accepted : message.delivery == .received)
    }

    private static func loadTrackedLatest(
        _ vault: MessageVault, group: UUID, key: String, decoder: JSONDecoder,
        shouldAbort: (@Sendable () -> Bool)? = nil
    ) throws -> GroupMessage? {
        try vault.readTransaction(shouldAbort: shouldAbort) {
            guard let idBytes = try vault.get("metadata", GroupsStore.latestSeqPrefix + key),
                let msgKey = String(data: idBytes, encoding: .utf8),
                let bytes = try vault.get("group-message", key + "/" + msgKey),
                let message = try? decoder.decode(GroupMessage.self, from: bytes),
                message.broadcastSeq != nil,
                isEligible(message, group: group, account: vault.account)
            else { return nil }
            return message
        }
    }

    private static func updateLatest(
        _ message: GroupMessage, current: inout GroupMessage?, summary: inout Self
    ) {
        guard current == nil || GroupMessage.isOrderedAfterForInbox(message, current!) else { return }
        current = message
        summary.latest = Latest(
            id: message.id, timestamp: message.createdAt, line: NotificationAccess.line(message.text))
    }

    private static func scanHistoryIndex(
        _ vault: MessageVault, group: UUID, key: String, prefs: GroupLocalPreferences,
        trackedLatest: GroupMessage?, decoder: JSONDecoder,
        latestMessage: inout GroupMessage?, summary: inout Self,
        shouldAbort: (@Sendable () -> Bool)? = nil
    ) async throws {
        var cursor: String?
        var reachedWatermark = false
        var countedExplicit: Set<UUID> = []
        repeat {
            try Task.checkCancellation()
            if shouldAbort?() == true { throw CancellationError() }
            let step: (next: String?, hitWatermark: Bool) = try vault.readTransaction(shouldAbort: shouldAbort) {
                let page = try vault.pageIDs(GroupsStore.historyKind, prefix: key + "/", before: cursor, limit: 32)
                guard !page.isEmpty else { return (nil, false) }
                for hKey in page {
                    guard let idBytes = try vault.get(GroupsStore.historyKind, hKey),
                        let bytes = try vault.get("group-message", key + "/" + String(decoding: idBytes, as: UTF8.self))
                    else { continue }
                    let message = try decoder.decode(GroupMessage.self, from: bytes)
                    guard isEligible(message, group: group, account: vault.account) else { continue }
                    updateLatest(message, current: &latestMessage, summary: &summary)
                    if prefs.isAtOrBeforeWatermark(id: message.id, createdAt: message.createdAt) {
                        if trackedLatest != nil { return (nil, true) }
                        reachedWatermark = true
                        continue
                    }
                    if !reachedWatermark, message.sender != vault.account,
                        !prefs.isRead(id: message.id, createdAt: message.createdAt)
                    {
                        summary.unread += 1
                        countedExplicit.insert(message.id)
                    }
                }
                return (page.count == 32 ? page.last : nil, false)
            }
            reachedWatermark = reachedWatermark || step.hitWatermark
            cursor = step.next
            if cursor != nil { await Task.yield() }
        } while cursor != nil && !(reachedWatermark && trackedLatest != nil)
        guard !prefs.explicitUnreadIDs.isEmpty else { return }
        summary.unread += try vault.readTransaction(shouldAbort: shouldAbort) {
            var extra = 0
            for explicitID in prefs.explicitUnreadIDs where !countedExplicit.contains(explicitID) {
                guard let bytes = try vault.get("group-message", key + "/" + explicitID.uuidString.lowercased()),
                    let message = try? decoder.decode(GroupMessage.self, from: bytes),
                    isEligible(message, group: group, account: vault.account),
                    message.sender != vault.account,
                    !prefs.isRead(id: message.id, createdAt: message.createdAt)
                else { continue }
                extra += 1
            }
            return extra
        }
    }

    @concurrent static func load(
        _ vault: MessageVault, group: UUID, shouldAbort: (@Sendable () -> Bool)? = nil
    ) async throws -> Self {
        let decoder = JSONDecoder()
        let key = group.uuidString.lowercased()
        if shouldAbort?() == true { throw CancellationError() }
        let prefs = try vault.readTransaction(shouldAbort: shouldAbort) {
            try vault.get("group-preferences", key).map {
                try decoder.decode(GroupLocalPreferences.self, from: $0)
            } ?? GroupLocalPreferences()
        }
        let trackedLatest = try loadTrackedLatest(
            vault, group: group, key: key, decoder: decoder, shouldAbort: shouldAbort)
        var latestMessage = trackedLatest
        var result = Self()
        if let latestMessage {
            result.latest = Latest(
                id: latestMessage.id, timestamp: latestMessage.createdAt,
                line: NotificationAccess.line(latestMessage.text))
        }
        if try vault.readTransaction(
            shouldAbort: shouldAbort,
            {
                try GroupsStore.isHistoryBackfillDoneInTransaction(vault, group: group)
            }
        ) {
            try await scanHistoryIndex(
                vault, group: group, key: key, prefs: prefs, trackedLatest: trackedLatest,
                decoder: decoder, latestMessage: &latestMessage, summary: &result, shouldAbort: shouldAbort)
            return result
        }
        // Legacy fallback for vaults with `group-message` rows predating `group-history`.
        var cursor: String?
        repeat {
            try Task.checkCancellation()
            if shouldAbort?() == true { throw CancellationError() }
            cursor = try vault.readTransaction(shouldAbort: shouldAbort) {
                let page = try vault.pageIDs("group-message", prefix: key + "/", before: cursor, limit: 32)
                for id in page {
                    guard let bytes = try vault.get("group-message", id) else { continue }
                    let message = try decoder.decode(GroupMessage.self, from: bytes)
                    guard isEligible(message, group: group, account: vault.account) else { continue }
                    if message.sender != vault.account, !prefs.isRead(id: message.id, createdAt: message.createdAt) {
                        result.unread += 1
                    }
                    updateLatest(message, current: &latestMessage, summary: &result)
                }
                return page.count == 32 ? page.last : nil
            }
            await Task.yield()
        } while cursor != nil
        return result
    }
}
