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

    @concurrent static func load(_ vault: MessageVault, group: UUID) async throws -> Self {
        let decoder = JSONDecoder()
        let key = group.uuidString.lowercased()
        let prefs = try vault.readTransaction {
            try vault.get("group-preferences", key).map {
                try decoder.decode(GroupLocalPreferences.self, from: $0)
            } ?? GroupLocalPreferences()
        }
        var result = Self()
        let backfillDone = try vault.readTransaction {
            try GroupsStore.isHistoryBackfillDoneInTransaction(vault, group: group)
        }
        var cursor: String?
        var usedHistoryIndex = false
        var reachedWatermark = false

        if backfillDone {
            usedHistoryIndex = true
            var countedExplicit: Set<UUID> = []
            repeat {
                try Task.checkCancellation()
                let step: (next: String?, hitWatermark: Bool) = try vault.readTransaction {
                    let page = try vault.pageIDs(GroupsStore.historyKind, prefix: key + "/", before: cursor, limit: 32)
                    guard !page.isEmpty else { return (nil, false) }
                    for hKey in page {
                        guard let idBytes = try vault.get(GroupsStore.historyKind, hKey) else { continue }
                        let msgKey = String(decoding: idBytes, as: UTF8.self)
                        guard let bytes = try vault.get("group-message", key + "/" + msgKey) else { continue }
                        let message = try decoder.decode(GroupMessage.self, from: bytes)
                        guard message.groupID == group, message.features?.reaction == nil,
                            message.collabObj?.op != .patch, message.withheldReason == nil,
                            message.sender == vault.account
                                ? message.delivery == .accepted : message.delivery == .received
                        else { continue }
                        if result.latest == nil {
                            result.latest = Latest(
                                id: message.id, timestamp: message.createdAt,
                                line: NotificationAccess.line(message.text))
                        }
                        if prefs.isAtOrBeforeWatermark(id: message.id, createdAt: message.createdAt) {
                            return (nil, true)
                        }
                        if message.sender != vault.account,
                            !prefs.isRead(id: message.id, createdAt: message.createdAt)
                        {
                            result.unread += 1
                            countedExplicit.insert(message.id)
                        }
                    }
                    return (page.count == 32 ? page.last : nil, false)
                }
                reachedWatermark = step.hitWatermark
                cursor = step.next
                if cursor != nil { await Task.yield() }
            } while cursor != nil && !reachedWatermark
            if !prefs.explicitUnreadIDs.isEmpty {
                let extraUnread: Int = try vault.readTransaction {
                    var extra = 0
                    for explicitID in prefs.explicitUnreadIDs where !countedExplicit.contains(explicitID) {
                        guard
                            let bytes = try vault.get("group-message", key + "/" + explicitID.uuidString.lowercased()),
                            let message = try? decoder.decode(GroupMessage.self, from: bytes),
                            message.groupID == group, message.features?.reaction == nil,
                            message.collabObj?.op != .patch, message.withheldReason == nil,
                            message.sender != vault.account, message.delivery == .received,
                            !prefs.isRead(id: message.id, createdAt: message.createdAt)
                        else { continue }
                        extra += 1
                    }
                    return extra
                }
                result.unread += extraUnread
            }
        }

        if usedHistoryIndex {
            return result
        }

        // Legacy fallback for vaults with `group-message` rows predating `group-history`.
        cursor = nil
        repeat {
            try Task.checkCancellation()
            cursor = try vault.readTransaction {
                let page = try vault.pageIDs("group-message", prefix: key + "/", before: cursor, limit: 32)
                for id in page {
                    guard let bytes = try vault.get("group-message", id) else { continue }
                    let message = try decoder.decode(GroupMessage.self, from: bytes)
                    guard message.groupID == group, message.features?.reaction == nil,
                        message.collabObj?.op != .patch, message.withheldReason == nil,
                        message.sender == vault.account ? message.delivery == .accepted : message.delivery == .received
                    else { continue }
                    if message.sender != vault.account,
                        !prefs.isRead(id: message.id, createdAt: message.createdAt)
                    {
                        result.unread += 1
                    }
                    if let latest = result.latest,
                        (latest.timestamp, latest.id.uuidString) >= (message.createdAt, message.id.uuidString)
                    {
                        continue
                    }
                    result.latest = Latest(
                        id: message.id, timestamp: message.createdAt, line: NotificationAccess.line(message.text))
                }
                return page.count == 32 ? page.last : nil
            }
            await Task.yield()
        } while cursor != nil
        return result
    }
}
