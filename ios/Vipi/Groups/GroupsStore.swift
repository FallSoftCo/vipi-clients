import Foundation

/// All group content, drafts and notification/read preferences live in the same
/// account-bound encrypted vault as direct chats. Never UserDefaults/plain files.
final class GroupsStore {
    static let historyKind = "group-history"
    static let historyMetaKind = "group-history-meta"
    private struct HistoryBackfillCursor: Codable {
        var before: String?
        var done: Bool = false
    }
    static func historyKey(group: UUID, createdAt: Int64, id: UUID) -> String {
        group.uuidString.lowercased() + "/" + String(format: "%019lld", max(0, createdAt)) + "/"
            + id.uuidString.lowercased()
    }
    let vault: MessageVault
    private let inboxLock = NSLock()
    private var inboxVersions: [UUID: Int] = [:]
    func inboxVersion(_ group: UUID) -> Int { inboxLock.withLock { inboxVersions[group, default: 0] } }
    private func invalidateInbox(_ group: UUID) {
        inboxLock.withLock { inboxVersions[group, default: 0] += 1 }
    }
    private let encoder = JSONEncoder(), decoder = JSONDecoder()
    init(vault: MessageVault) { self.vault = vault }
    private func key(_ id: UUID) -> String { id.uuidString.lowercased() }
    struct CreationDraft: Codable {
        let title: String
        let selected: Set<UUID>
        var groupID: UUID?
    }
    func creationDraft() throws -> CreationDraft? {
        try vault.transaction {
            try vault.get("group-composer", "draft").map { try decoder.decode(CreationDraft.self, from: $0) }
        }
    }
    func saveCreationDraft(_ draft: CreationDraft) throws {
        try vault.transaction {
            if let bytes = try vault.get("group-composer", "draft"),
                let pending = try decoder.decode(CreationDraft.self, from: bytes).groupID, pending != draft.groupID
            {
                throw GroupsFailure.retryRequiresReview
            }
            try vault.put("group-composer", "draft", encoder.encode(draft))
        }
    }
    func clearCreationDraft(for groupID: UUID) throws {
        try vault.transaction {
            if let bytes = try vault.get("group-composer", "draft"),
                try decoder.decode(CreationDraft.self, from: bytes).groupID == groupID
            {
                try vault.remove("group-composer", "draft")
            }
        }
    }
    func snapshots() throws -> [GroupSnapshot] {
        try vault.transaction {
            try vault.ids("group-roster").compactMap { id in
                try vault.get("group-roster", id).map { try decoder.decode(GroupSnapshot.self, from: $0) }
            }
        }
    }
    func activeIDs() throws -> Set<UUID>? {
        try vault.transaction {
            try vault.get("group-active", "ids").map { Set(try decoder.decode([UUID].self, from: $0)) }
        }
    }
    func saveActiveIDs(_ ids: Set<UUID>) throws {
        try vault.transaction { try vault.put("group-active", "ids", encoder.encode(Array(ids))) }
    }
    func save(_ value: GroupSnapshot) throws {
        try value.validate()
        try vault.transaction {
            if let bytes = try vault.get("group-roster", key(value.id)) {
                let old = try decoder.decode(GroupSnapshot.self, from: bytes)
                guard value.epoch >= old.epoch else { throw GroupsFailure.membershipChanged }
            }
            try vault.put("group-roster", key(value.id), encoder.encode(value))
            for person in value.members {
                try vault.put("group-member", key(value.id) + "/" + key(person.id), encoder.encode(person))
            }
        }
    }
    func cachedMember(_ group: UUID, person: UUID) throws -> GroupMember? {
        try vault.transaction {
            try vault.get("group-member", key(group) + "/" + key(person)).map {
                try decoder.decode(GroupMember.self, from: $0)
            }
        }
    }
    func preferences(_ id: UUID) throws -> GroupLocalPreferences {
        try vault.transaction {
            try vault.get("group-preferences", key(id)).map { try decoder.decode(GroupLocalPreferences.self, from: $0) }
                ?? .init()
        }
    }
    func updatePreferences(_ id: UUID, _ change: (inout GroupLocalPreferences) -> Void) throws {
        try vault.transaction {
            var value =
                try vault.get("group-preferences", key(id)).map {
                    try decoder.decode(GroupLocalPreferences.self, from: $0)
                } ?? GroupLocalPreferences()
            change(&value)
            try vault.put("group-preferences", key(id), encoder.encode(value))
        }
    }
    func message(_ group: UUID, id: UUID) throws -> GroupMessage? {
        try vault.transaction {
            try vault.get("group-message", key(group) + "/" + key(id)).map {
                try decoder.decode(GroupMessage.self, from: $0)
            }
        }
    }
    func messages(_ group: UUID) throws -> [GroupMessage] {
        try vault.transaction {
            try messagesInTransaction(group)
        }
    }
    func messagesInTransaction(_ group: UUID) throws -> [GroupMessage] {
        let prefix = key(group) + "/"
        var result: [GroupMessage] = []
        var cursor: String?
        while true {
            let page = try vault.pageIDs("group-message", prefix: prefix, before: cursor, limit: 100)
            for id in page {
                if let bytes = try vault.get("group-message", id) {
                    result.append(try decoder.decode(GroupMessage.self, from: bytes))
                }
            }
            if page.count < 100 { break }
            cursor = page.last
        }
        return result.sorted { ($0.createdAt, $0.id.uuidString) < ($1.createdAt, $1.id.uuidString) }
    }
    func saveMessageInTransaction(_ value: GroupMessage) throws {
        let id = key(value.groupID) + "/" + key(value.id)
        if let bytes = try vault.get("group-message", id) {
            let saved = try decoder.decode(GroupMessage.self, from: bytes)
            guard saved.id == value.id, saved.groupID == value.groupID, saved.epoch == value.epoch,
                saved.membershipRevision == value.membershipRevision,
                saved.sender == value.sender, saved.text == value.text, saved.features == value.features,
                saved.collabObj == value.collabObj, saved.createdAt == value.createdAt
            else { throw MessageJournal.Failure.conflict }
        }
        let isSilentPatch = value.features?.reaction != nil || value.collabObj?.op == .patch
        if !isSilentPatch {
            try ConversationStreak.observeGroup(vault, value)
        }
        try vault.put("group-message", id, encoder.encode(value))
        if value.sender == vault.account, let collab = value.collabObj {
            try VipiCollabStore.applyOutgoingInTransaction(
                vault, ref: .group(value.groupID), payload: collab, now: value.createdAt)
        }
        if !isSilentPatch {
            try vault.put(
                Self.historyKind,
                Self.historyKey(group: value.groupID, createdAt: value.createdAt, id: value.id),
                Data(key(value.id).utf8))
            try ChatMediaDrawerStore.indexGroupMessageInTransaction(vault, message: value)
        }
        invalidateInbox(value.groupID)
    }
    func enqueueMessage(_ value: GroupMessage) throws {
        try vault.transaction {
            try saveMessageInTransaction(value)
            guard value.features?.reaction == nil && value.collabObj == nil else { return }
            let id = key(value.groupID)
            if let bytes = try vault.get("group-preferences", id) {
                var preferences = try decoder.decode(GroupLocalPreferences.self, from: bytes)
                if preferences.draft == value.text {
                    preferences.draft = ""
                    try vault.put("group-preferences", id, encoder.encode(preferences))
                }
            }
            try vault.remove("compose-features", "group:" + id)
            try vault.remove("compose-preview-muted", "group:" + id)
        }
    }
    func saveMessage(_ value: GroupMessage) throws { try vault.transaction { try saveMessageInTransaction(value) } }
    func unread(_ group: UUID, account: UUID) throws -> Int {
        let read = try preferences(group).readIDs
        return try messages(group).filter {
            $0.features?.reaction == nil && $0.collabObj?.op != .patch && $0.sender != account
                && $0.delivery == .received && !read.contains($0.id)
        }.count
    }
    func markRead(_ group: UUID, visible: Set<UUID>) throws {
        try updatePreferences(group) { $0.readIDs.formUnion(visible) }
        invalidateInbox(group)
    }
    /// Returns timestamp-ordered newest-first group messages via the `group-history` secondary index.
    func historyPage(group: UUID, before: String? = nil, limit: Int = 50) throws -> [GroupMessage] {
        let clamped = max(1, min(100, limit))
        let groupKey = key(group)
        return try vault.transaction {
            let cursors = try vault.pageIDs(Self.historyKind, prefix: groupKey + "/", before: before, limit: clamped)
            var result: [GroupMessage] = []
            result.reserveCapacity(cursors.count)
            for cursor in cursors {
                guard let idBytes = try vault.get(Self.historyKind, cursor) else { continue }
                let msgKey = String(decoding: idBytes, as: UTF8.self)
                if let raw = try vault.get("group-message", groupKey + "/" + msgKey),
                    let message = try? decoder.decode(GroupMessage.self, from: raw)
                {
                    result.append(message)
                }
            }
            return result
        }
    }
    static func isHistoryBackfillDoneInTransaction(_ vault: MessageVault, group: UUID) throws -> Bool {
        let groupKey = group.uuidString.lowercased()
        guard let bytes = try vault.get(historyMetaKind, groupKey),
            let state = try? JSONDecoder().decode(HistoryBackfillCursor.self, from: bytes)
        else { return false }
        return state.done
    }
    /// Lazily backfills `group-history` from legacy `group-message` records in bounded chunks.
    @discardableResult
    static func backfillHistoryChunk(_ vault: MessageVault, group: UUID, chunkSize: Int = 40) throws -> Bool {
        let limit = max(1, min(100, chunkSize))
        let groupKey = group.uuidString.lowercased()
        return try vault.transaction {
            let decoder = JSONDecoder()
            var state =
                try vault.get(historyMetaKind, groupKey).flatMap {
                    try? decoder.decode(HistoryBackfillCursor.self, from: $0)
                } ?? HistoryBackfillCursor()
            if state.done { return true }
            let page = try vault.pageIDs("group-message", prefix: groupKey + "/", before: state.before, limit: limit)
            for id in page {
                guard let raw = try vault.get("group-message", id),
                    let message = try? decoder.decode(GroupMessage.self, from: raw),
                    message.features?.reaction == nil
                else { continue }
                let hKey = historyKey(group: message.groupID, createdAt: message.createdAt, id: message.id)
                if try vault.get(historyKind, hKey) == nil {
                    try vault.put(historyKind, hKey, Data(message.id.uuidString.lowercased().utf8))
                }
            }
            state.before = page.last ?? state.before
            state.done = page.count < limit
            try vault.put(historyMetaKind, groupKey, JSONEncoder().encode(state))
            return state.done
        }
    }
    /// Atomically purges derived `group-history`, `drawer-*`, and `saved-message` indexes for a group
    /// inside the caller's transaction, returning any cancelled local reminder notification IDs.
    @discardableResult
    static func purgeDerivedIndexesInTransaction(_ vault: MessageVault, group: UUID) throws -> [String] {
        let groupKey = group.uuidString.lowercased()
        try removePrefixedKeysInTransaction(vault, kind: historyKind, prefix: groupKey + "/")
        try vault.remove(historyMetaKind, groupKey)
        try ChatMediaDrawerStore.purgeGroupInTransaction(vault, group: group)
        try VipiCollabStore.purgeGroupInTransaction(vault, group: group)
        return try SavedMessageStore.purgeGroupInTransaction(vault, group: group)
    }
    /// Atomically deletes all locally stored messages, history index, drawer index, and metadata for a group,
    /// returning and cancelling any scheduled local reminder notification identifiers.
    @discardableResult
    static func deleteGroupInTransaction(_ vault: MessageVault, group: UUID) throws -> [String] {
        let groupKey = group.uuidString.lowercased()
        let prefix = groupKey + "/"
        let cancelledReminders = try purgeDerivedIndexesInTransaction(vault, group: group)
        for kind in [
            "group-message", "group-member", "group-fanout", "group-fanout-lc", "group-fanout-pp",
            "group-quarantine-proof"
        ] {
            try removePrefixedKeysInTransaction(vault, kind: kind, prefix: prefix)
        }
        try vault.remove("group-roster", groupKey)
        try vault.remove("group-preferences", groupKey)
        try vault.remove("group-membership-conflict", groupKey)
        try vault.remove("group-last-rejection", groupKey)
        try vault.remove("group-invite-link", groupKey)
        try vault.remove("group-title-key", groupKey)
        try PeerLearningStore.wipeGroupInTransaction(vault, group: group)
        let storageKey = ConversationRef.group(group).storageKey
        try vault.remove("compose-features", storageKey)
        try vault.remove("compose-preview-muted", storageKey)
        try vault.remove("conversation-language", storageKey)
        let streakKey = "group/" + groupKey
        try vault.remove("streak-cursor", streakKey)
        try vault.remove("streak-reset", streakKey)
        try removePrefixedKeysInTransaction(vault, kind: "streak-days", prefix: streakKey + "/")
        let reactionPrefix = "group/" + groupKey + "/"
        for kind in ["reaction-state", "reaction-unresolved", "reaction-sequence"] {
            try removePrefixedKeysInTransaction(vault, kind: kind, prefix: reactionPrefix)
        }
        #if !VIPI_NOTIFICATION_EXTENSION
        if !cancelledReminders.isEmpty {
            MessageReminderScheduler.cancel(identifiers: cancelledReminders)
        }
        #endif
        return cancelledReminders
    }
    private static func removePrefixedKeysInTransaction(
        _ vault: MessageVault, kind: String, prefix: String
    ) throws {
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(kind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for key in page { try vault.remove(kind, key) }
            if page.count < 100 { break }
            before = page.last
        }
    }
}

/// Read canonical encrypted records in short transactions. No cleartext inbox index is persisted.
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
        let read = try vault.transaction {
            try vault.get("group-preferences", key).map {
                try decoder.decode(GroupLocalPreferences.self, from: $0).readIDs
            } ?? []
        }
        var result = Self()
        var cursor: String?
        repeat {
            try Task.checkCancellation()
            cursor = try vault.transaction {
                let page = try vault.pageIDs("group-message", prefix: key + "/", before: cursor, limit: 32)
                for id in page {
                    guard let bytes = try vault.get("group-message", id) else { continue }
                    let message = try decoder.decode(GroupMessage.self, from: bytes)
                    guard message.groupID == group, message.features?.reaction == nil,
                        message.collabObj?.op != .patch, message.withheldReason == nil,
                        message.sender == vault.account ? message.delivery == .accepted : message.delivery == .received
                    else { continue }
                    if message.sender != vault.account, !read.contains(message.id) { result.unread += 1 }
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
