import Foundation
import VipiCore

/// Ownership: Vault-backed encrypted store for private on-device "Save for Later"
/// bookmarks (`kind = "saved-message"`) and local reminder ledger (`kind = "message-reminder"`).
/// Threading: Synchronous helpers backed by `MessageVault` transactions.
/// Security: Strictly local & account-scoped inside encrypted SQLite; never synced to Vipi's
/// servers; purged atomically on conversation delete, group leave, and account erasure.
enum SavedMessageStore {
    static let savedKind = "saved-message"
    static let reminderKind = "message-reminder"

    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    private static func storageKey(ref: ConversationRef, messageID: UUID) -> String {
        SavedMessageRecord.storageKey(conversationKey: ref.storageKey, messageID: messageID)
    }

    // MARK: - Saved Messages

    static func isSaved(_ vault: MessageVault, ref: ConversationRef, messageID: UUID) -> Bool {
        let key = storageKey(ref: ref, messageID: messageID)
        return (try? vault.transaction { try vault.get(savedKind, key) != nil }) == true
    }

    static func savedIDs(_ vault: MessageVault, ref: ConversationRef) -> Set<UUID> {
        let prefix = ref.storageKey + "/"
        return
            (try? vault.transaction {
                var result = Set<UUID>()
                var before: String? = nil
                while true {
                    let page = try vault.pageIDs(savedKind, prefix: prefix, before: before, limit: 100)
                    if page.isEmpty { break }
                    for id in page {
                        if let tail = id.split(separator: "/").last, let uuid = UUID(uuidString: String(tail)) {
                            result.insert(uuid)
                        }
                    }
                    if page.count < 100 { break }
                    before = page.last
                }
                return result
            }) ?? []
    }

    static func save(_ vault: MessageVault, record: SavedMessageRecord) throws {
        let key = SavedMessageRecord.storageKey(
            conversationKey: record.conversationKey, messageID: record.messageID)
        let bytes = try encoder.encode(record)
        try vault.transaction {
            try vault.put(savedKind, key, bytes)
        }
    }

    static func unsave(_ vault: MessageVault, ref: ConversationRef, messageID: UUID) throws {
        let key = storageKey(ref: ref, messageID: messageID)
        try vault.transaction {
            try vault.remove(savedKind, key)
        }
    }

    @discardableResult
    static func toggleSave(_ vault: MessageVault, record: SavedMessageRecord) throws -> Bool {
        let key = SavedMessageRecord.storageKey(
            conversationKey: record.conversationKey, messageID: record.messageID)
        let bytes = try encoder.encode(record)
        return try vault.transaction {
            if try vault.get(savedKind, key) != nil {
                try vault.remove(savedKind, key)
                return false
            }
            try vault.put(savedKind, key, bytes)
            return true
        }
    }

    static func loadSaved(
        _ vault: MessageVault,
        ref: ConversationRef,
        blockedSenders: Set<UUID> = []
    ) throws -> [SavedMessageRecord] {
        let prefix = ref.storageKey + "/"
        return try vault.transaction {
            var records: [SavedMessageRecord] = []
            var before: String? = nil
            while true {
                let page = try vault.pageIDs(savedKind, prefix: prefix, before: before, limit: 100)
                if page.isEmpty { break }
                for id in page {
                    guard let bytes = try vault.get(savedKind, id),
                        let record = try? decoder.decode(SavedMessageRecord.self, from: bytes)
                    else { continue }
                    if let sender = record.senderID, blockedSenders.contains(sender) {
                        continue
                    }
                    records.append(record)
                }
                if page.count < 100 { break }
                before = page.last
            }
            return records.sorted { lhs, rhs in
                if lhs.savedAtMs != rhs.savedAtMs { return lhs.savedAtMs > rhs.savedAtMs }
                if lhs.messageTimestampMs != rhs.messageTimestampMs {
                    return lhs.messageTimestampMs > rhs.messageTimestampMs
                }
                return lhs.messageID.uuidString > rhs.messageID.uuidString
            }
        }
    }

    static func count(_ vault: MessageVault, ref: ConversationRef) -> Int {
        savedIDs(vault, ref: ref).count
    }

    // MARK: - Local Reminder Ledger

    static func saveReminder(_ vault: MessageVault, record: MessageReminderRecord) throws {
        let key = SavedMessageRecord.storageKey(
            conversationKey: record.conversationKey, messageID: record.messageID)
        let bytes = try encoder.encode(record)
        try vault.transaction {
            try vault.put(reminderKind, key, bytes)
        }
    }

    static func removeReminder(_ vault: MessageVault, ref: ConversationRef, messageID: UUID) throws {
        let key = storageKey(ref: ref, messageID: messageID)
        try vault.transaction {
            try vault.remove(reminderKind, key)
        }
    }

    static func loadReminders(_ vault: MessageVault, ref: ConversationRef) throws -> [MessageReminderRecord] {
        let prefix = ref.storageKey + "/"
        return try vault.transaction {
            try loadRemindersInTransaction(vault, prefix: prefix)
        }
    }

    private static func loadRemindersInTransaction(
        _ vault: MessageVault, prefix: String
    ) throws -> [MessageReminderRecord] {
        var result: [MessageReminderRecord] = []
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(reminderKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for id in page {
                if let bytes = try vault.get(reminderKind, id),
                    let record = try? decoder.decode(MessageReminderRecord.self, from: bytes)
                {
                    result.append(record)
                }
            }
            if page.count < 100 { break }
            before = page.last
        }
        return result
    }

    // MARK: - Atomic Cleanup

    /// Purges all saved messages and reminder ledger entries for a conversation inside the caller's
    /// transaction and returns the cancelled local notification identifiers.
    @discardableResult
    static func purgeConversationInTransaction(_ vault: MessageVault, ref: ConversationRef) throws -> [String] {
        let prefix = ref.storageKey + "/"
        let reminderIDs = try loadRemindersInTransaction(vault, prefix: prefix).map(\.notificationIdentifier)
        for kind in [savedKind, reminderKind] {
            var before: String? = nil
            while true {
                let page = try vault.pageIDs(kind, prefix: prefix, before: before, limit: 100)
                if page.isEmpty { break }
                for id in page { try vault.remove(kind, id) }
                if page.count < 100 { break }
                before = page.last
            }
        }
        return reminderIDs
    }

    @discardableResult
    static func purgeDirectInTransaction(_ vault: MessageVault, peer: UUID) throws -> [String] {
        try purgeConversationInTransaction(vault, ref: .direct(peer))
    }

    @discardableResult
    static func purgeGroupInTransaction(_ vault: MessageVault, group: UUID) throws -> [String] {
        try purgeConversationInTransaction(vault, ref: .group(group))
    }

    static func purgeAllInTransaction(_ vault: MessageVault) throws {
        for kind in [savedKind, reminderKind] {
            for id in try vault.ids(kind) {
                try vault.remove(kind, id)
            }
        }
    }
}
