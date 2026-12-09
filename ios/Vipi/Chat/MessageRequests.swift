import Foundation
#if !VIPI_NOTIFICATION_EXTENSION
import UserNotifications
#endif

/// Ownership: Client-side message-request trust state machine, privacy guards, and
/// atomic local thread deletion over `MessageVault`.
/// Threading: Core vault operations execute synchronously inside `MessageVault`
/// transactions; `ChatSession` helpers run on `@MainActor`.
/// Security: Unaccepted peers fail closed for read receipts, typing indicators,
/// media loading, and lock-screen previews; local deletion preserves Signal ratchet
/// sessions and block records.
enum MessageRequests {
    static let acceptedRecord = "accepted-peer"

    struct DeletedConversation: Sendable {
        let attachments: [AttachmentManifest]
        let removedMessages: Int
    }

    private struct ThreadSummaryProbe: Decodable {
        let latest: String?
    }

    private static func key(_ id: UUID) -> String { id.uuidString.lowercased() }

    static func markAcceptedInTransaction(_ vault: MessageVault, peer: UUID) throws {
        guard peer != vault.account else { return }
        try vault.put(acceptedRecord, key(peer), Data([1]))
    }

    static func accept(_ vault: MessageVault, peer: UUID) throws {
        try vault.transaction { try markAcceptedInTransaction(vault, peer: peer) }
    }

    static func isBlockedInTransaction(_ vault: MessageVault, peer: UUID) throws -> Bool {
        try vault.get("blocked", key(peer)) != nil
    }

    static func hasOutgoingHistoryInTransaction(_ vault: MessageVault, peer: UUID) throws -> Bool {
        let decoder = JSONDecoder()
        let prefix = key(peer) + "/"
        var before: String? = nil
        while true {
            let page = try vault.pageIDs("history", prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for cursor in page {
                guard let bytes = try vault.get("history", cursor),
                    let ref = try? decoder.decode(ConversationHistory.Reference.self, from: bytes)
                else { continue }
                if ref.kind == "outgoing" || ref.kind == "draft" { return true }
                if ref.kind == "imported",
                    let data = try vault.get("imported", key(ref.id)),
                    let imported = try? decoder.decode(HistoryBackupMessage.self, from: data),
                    imported.outgoing
                {
                    return true
                }
            }
            if page.count < 100 { break }
            before = page.last
        }
        // Fallback for any queued outgoing draft not yet indexed in history.
        for id in try vault.ids("draft") {
            guard let bytes = try vault.get("draft", id),
                let draft = try? decoder.decode(DraftChat.self, from: bytes)
            else { continue }
            if draft.recipient == peer && draft.features?.reaction == nil { return true }
        }
        return false
    }

    static func isTrustedInTransaction(_ vault: MessageVault, peer: UUID) throws -> Bool {
        guard peer != vault.account else { return true }
        let peerKey = key(peer)
        if try vault.get(acceptedRecord, peerKey) != nil { return true }
        if try vault.get("invited-thread", peerKey) != nil { return true }
        if let bytes = try vault.get("thread", peerKey),
            let summary = try? JSONDecoder().decode(ThreadSummaryProbe.self, from: bytes),
            summary.latest == nil
        {
            return true
        }
        return try hasOutgoingHistoryInTransaction(vault, peer: peer)
    }

    static func hasHistoryInTransaction(_ vault: MessageVault, peer: UUID) throws -> Bool {
        try !vault.pageIDs("history", prefix: key(peer) + "/", before: nil, limit: 1).isEmpty
    }

    static func isMessageRequestInTransaction(_ vault: MessageVault, peer: UUID) throws -> Bool {
        guard peer != vault.account else { return false }
        if try isBlockedInTransaction(vault, peer: peer) { return false }
        if try isTrustedInTransaction(vault, peer: peer) { return false }
        return try hasHistoryInTransaction(vault, peer: peer)
    }

    static func isMessageRequest(_ vault: MessageVault, peer: UUID) throws -> Bool {
        try vault.transaction { try isMessageRequestInTransaction(vault, peer: peer) }
    }

    static func classifyPeersInTransaction(
        _ vault: MessageVault, threads: [ChatThread], blocked: Set<UUID>
    ) throws -> (accepted: Set<UUID>, pending: Set<UUID>) {
        var accepted = Set<UUID>()
        for id in try vault.ids(acceptedRecord) {
            if let uuid = UUID(uuidString: id) { accepted.insert(uuid) }
        }
        for id in try vault.ids("invited-thread") {
            if let uuid = UUID(uuidString: id) { accepted.insert(uuid) }
        }
        var pending = Set<UUID>()
        for thread in threads {
            let peer = thread.peer
            if peer == vault.account || blocked.contains(peer) || accepted.contains(peer) { continue }
            if try isTrustedInTransaction(vault, peer: peer) {
                accepted.insert(peer)
            } else if thread.latest != nil || (try hasHistoryInTransaction(vault, peer: peer)) {
                pending.insert(peer)
            }
        }
        return (accepted, pending)
    }

    static func partitionThreads(
        _ threads: [ChatThread], blockedPeers: Set<UUID>, pendingRequestPeers: Set<UUID>
    ) -> (accepted: [ChatThread], requests: [ChatThread]) {
        var accepted: [ChatThread] = []
        var requests: [ChatThread] = []
        for thread in threads where !blockedPeers.contains(thread.peer) {
            if pendingRequestPeers.contains(thread.peer) {
                requests.append(thread)
            } else {
                accepted.append(thread)
            }
        }
        return (accepted, requests)
    }

    @discardableResult
    static func deleteConversation(
        _ vault: MessageVault, peer: UUID, removeContact: Bool = true
    ) throws -> DeletedConversation {
        try vault.transaction {
            try deleteConversationInTransaction(vault, peer: peer, removeContact: removeContact)
        }
    }

    @discardableResult
    static func deleteConversationInTransaction(
        _ vault: MessageVault, peer: UUID, removeContact: Bool = true
    ) throws -> DeletedConversation {
        let decoder = JSONDecoder()
        let peerKey = key(peer)
        let directStorageKey = "direct:" + peerKey
        var attachments: [AttachmentManifest] = []
        var removedIDs = Set<String>()

        // 1. Delete all history index entries for this peer and their referenced messages.
        let historyKeys = try collectPrefixedKeys(vault, kind: "history", prefix: peerKey + "/")
        for cursor in historyKeys {
            let raw = try vault.get("history", cursor)
            try vault.remove("history", cursor)
            guard let raw, let ref = try? decoder.decode(ConversationHistory.Reference.self, from: raw) else {
                continue
            }
            let msgKey = key(ref.id)
            removedIDs.insert(msgKey)
            if let payload = try vault.get(ref.kind, msgKey) {
                extractAttachments(kind: ref.kind, data: payload, decoder: decoder, into: &attachments)
                try vault.remove(ref.kind, msgKey)
            }
        }

        // 2. Clean up non-history records (such as reactions or unindexed drafts) for this peer.
        for id in try vault.ids("draft") {
            guard let bytes = try vault.get("draft", id),
                let draft = try? decoder.decode(DraftChat.self, from: bytes),
                draft.recipient == peer
            else { continue }
            if let items = draft.attachments { attachments.append(contentsOf: items) }
            removedIDs.insert(id)
            try vault.remove("draft", id)
        }
        for id in try vault.ids("outgoing") {
            guard let bytes = try vault.get("outgoing", id),
                let stored = try? decoder.decode(StoredChat.self, from: bytes),
                stored.envelope.recipient == peer
            else { continue }
            if let items = stored.attachments { attachments.append(contentsOf: items) }
            removedIDs.insert(id)
            try vault.remove("outgoing", id)
        }
        for id in try vault.ids("incoming") {
            guard let bytes = try vault.get("incoming", id),
                let stored = try? decoder.decode(StoredChat.self, from: bytes),
                stored.envelope.sender == peer
            else { continue }
            if let items = stored.attachments { attachments.append(contentsOf: items) }
            removedIDs.insert(id)
            try vault.remove("incoming", id)
        }
        for id in try vault.ids("imported") {
            guard let bytes = try vault.get("imported", id),
                let imported = try? decoder.decode(HistoryBackupMessage.self, from: bytes),
                imported.peer == peer
            else { continue }
            removedIDs.insert(id)
            try vault.remove("imported", id)
        }

        // 3. Remove per-message auxiliary ledger records for all removed messages.
        for id in removedIDs {
            try vault.remove("pending", id)
            try vault.remove("receipt", id)
            try vault.remove("sealed-delivery-receipt", id)
            try vault.remove("read-pending", "q." + id)
            try vault.remove("incoming-route", id)
            try vault.remove("outgoing-route", id)
            try vault.remove("sealed-receipt-handled", id)
            try vault.remove("notification-sync", id)
        }

        // 4. Sweep any remaining sealed delivery receipts or read-pending markers keyed to peer.
        for id in try vault.ids("sealed-delivery-receipt") {
            guard let data = try vault.get("sealed-delivery-receipt", id),
                UUID(uuidString: String(decoding: data, as: UTF8.self)) == peer
            else { continue }
            try vault.remove("sealed-delivery-receipt", id)
        }
        for readKey in try collectPrefixedKeys(vault, kind: "read-pending", prefix: "q.") {
            guard let data = try vault.get("read-pending", readKey),
                UUID(uuidString: String(decoding: data, as: UTF8.self)) == peer
            else { continue }
            try vault.remove("read-pending", readKey)
        }

        // 5. Remove voice draft for this peer and capture its manifest for file cleanup.
        if let bytes = try vault.get("voice-compose", peerKey) {
            if let manifest = try? decoder.decode(AttachmentManifest.self, from: bytes) {
                attachments.append(manifest)
            }
            try vault.remove("voice-compose", peerKey)
        }

        // 6. Remove per-peer thread, compose, trust, notification, streak, and reaction metadata.
        // Intentionally preserve Signal ratchet/identity state (session, identity, peer-device,
        // identity-verification) and block state so future messages (if unblocked) decrypt cleanly.
        try vault.remove("thread", peerKey)
        try vault.remove("invited-thread", peerKey)
        try vault.remove(acceptedRecord, peerKey)
        try vault.remove("compose", peerKey)
        try vault.remove("compose-features", directStorageKey)
        try vault.remove("compose-preview-muted", directStorageKey)
        try vault.remove("notification-shown", peerKey)
        try vault.remove("sealed-sender-name", peerKey)
        let streakKey = "direct/" + peerKey
        try vault.remove("streak-cursor", streakKey)
        try vault.remove("streak-reset", streakKey)
        for bucket in try collectPrefixedKeys(vault, kind: "streak-days", prefix: streakKey + "/") {
            try vault.remove("streak-days", bucket)
        }
        let reactionPrefix = "direct/" + peerKey + "/"
        for kind in ["reaction-state", "reaction-unresolved", "reaction-sequence"] {
            for reactionKey in try collectPrefixedKeys(vault, kind: kind, prefix: reactionPrefix) {
                try vault.remove(kind, reactionKey)
            }
        }
        if removeContact {
            try vault.remove("contact", peerKey)
            try vault.remove("imported-peer", peerKey)
        }

        return DeletedConversation(attachments: attachments, removedMessages: removedIDs.count)
    }

    private static func extractAttachments(
        kind: String, data: Data, decoder: JSONDecoder, into target: inout [AttachmentManifest]
    ) {
        switch kind {
        case "incoming", "outgoing":
            if let stored = try? decoder.decode(StoredChat.self, from: data), let items = stored.attachments {
                target.append(contentsOf: items)
            }
        case "draft":
            if let draft = try? decoder.decode(DraftChat.self, from: data), let items = draft.attachments {
                target.append(contentsOf: items)
            }
        default:
            break
        }
    }

    private static func collectPrefixedKeys(
        _ vault: MessageVault, kind: String, prefix: String
    ) throws -> [String] {
        var result: [String] = []
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(kind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            result.append(contentsOf: page)
            if page.count < 100 { break }
            before = page.last
        }
        return result
    }
}

#if !VIPI_NOTIFICATION_EXTENSION
extension ChatSession {
    func isMessageRequest(_ peer: UUID) -> Bool {
        !blockedPeers.contains(peer) && pendingRequestPeers.contains(peer)
    }

    func isMessageRequestLive(_ peer: UUID) -> Bool {
        if blockedPeers.contains(peer) { return false }
        if acceptedPeers.contains(peer) { return false }
        if pendingRequestPeers.contains(peer) { return true }
        guard let vault else { return false }
        return (try? MessageRequests.isMessageRequest(vault, peer: peer)) == true
    }

    var acceptedThreads: [ChatThread] {
        MessageRequests.partitionThreads(
            threads, blockedPeers: blockedPeers, pendingRequestPeers: pendingRequestPeers
        ).accepted
    }

    var messageRequestThreads: [ChatThread] {
        MessageRequests.partitionThreads(
            threads, blockedPeers: blockedPeers, pendingRequestPeers: pendingRequestPeers
        ).requests
    }

    func acceptMessageRequest(_ peer: UUID) throws {
        guard let vault else { return }
        try MessageRequests.accept(vault, peer: peer)
        acceptedPeers.insert(peer)
        pendingRequestPeers.remove(peer)
        try reload()
    }

    func isActiveGroupMember(_ peer: UUID) -> Bool {
        guard let groups else { return false }
        return groups.groups.contains { group in
            group.role(for: groups.account) != nil && group.members.contains { $0.id == peer }
        }
    }

    func deleteConversation(_ peer: UUID) throws {
        guard let vault else { return }
        let keepContact = isActiveGroupMember(peer)
        let deleted =
            try core?.journal.deleteConversation(peer: peer, removeContact: !keepContact)
            ?? MessageRequests.deleteConversation(vault, peer: peer, removeContact: !keepContact)
        if let repository = try? AttachmentRepository(account: vault.account) {
            for manifest in deleted.attachments {
                repository.discardCached(manifest)
            }
        }
        if incomingPreview?.peer == peer { incomingPreview = nil }
        let peerString = peer.uuidString.lowercased()
        UNUserNotificationCenter.current().getDeliveredNotifications { delivered in
            let matching = delivered.compactMap { note -> String? in
                let raw = (note.request.content.userInfo["local_peer"] as? String)?.lowercased()
                return raw == peerString ? note.request.identifier : nil
            }
            if !matching.isEmpty {
                UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: matching)
            }
        }
        composerActivity(peer, active: false)
        if !keepContact {
            contacts.removeValue(forKey: peer)
            importedPeers.removeValue(forKey: peer)
        }
        acceptedPeers.remove(peer)
        pendingRequestPeers.remove(peer)
        try reload()
    }

    func blockAndDeleteMessageRequest(
        _ peer: UUID, reportMessage: ChatItem? = nil, reportReason: HumanReportReason? = nil
    ) async throws {
        if let reportMessage, let reportReason {
            try await report(peer: peer, message: reportMessage, reason: reportReason)
        }
        try await setBlocked(true, peer: peer)
        try deleteConversation(peer)
    }
}
#endif
