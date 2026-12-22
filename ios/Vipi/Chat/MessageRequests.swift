import CryptoKit
import Foundation
#if !VIPI_NOTIFICATION_EXTENSION
import UserNotifications
#endif

/// Ownership: Client-side message-request trust state machine, privacy guards, and
/// atomic local thread deletion over `MessageVault`.
/// Threading: Core vault operations execute synchronously inside `MessageVault`
/// transactions; `ChatSession` helpers run on `@MainActor`.
/// Security: Untrusted peers fail closed for read receipts, typing indicators,
/// sealed delivery receipts, media loading, avatars, and lock-screen previews; local
/// deletion preserves Signal ratchet sessions, server-dequeue receipts, and blocks.
enum MessageRequests {
    static let acceptedRecord = "accepted-peer"
    static let unacceptedRecord = "request-peer"

    struct DeletedConversation: Sendable {
        let attachments: [AttachmentManifest]
        let removedMessages: Int
        let removedMessageIDs: Set<UUID>
        var cancelledReminderIDs: [String] = []
    }

    private struct ThreadSummaryProbe: Decodable {
        let latest: String?
    }

    private static func key(_ id: UUID) -> String { id.uuidString.lowercased() }

    static func markAcceptedInTransaction(_ vault: MessageVault, peer: UUID) throws {
        guard peer != vault.account else { return }
        let peerKey = key(peer)
        try vault.put(acceptedRecord, peerKey, Data([1]))
        try vault.remove(unacceptedRecord, peerKey)
    }

    static func accept(_ vault: MessageVault, peer: UUID) throws {
        try vault.transaction { try markAcceptedInTransaction(vault, peer: peer) }
    }

    static func isBlockedInTransaction(_ vault: MessageVault, peer: UUID) throws -> Bool {
        try vault.get("blocked", key(peer)) != nil
    }

    private static func unindexedDraftRecipientsInTransaction(_ vault: MessageVault) throws -> Set<UUID> {
        let decoder = JSONDecoder()
        var recipients = Set<UUID>()
        for id in try vault.ids("draft") {
            guard let bytes = try vault.get("draft", id),
                let draft = try? decoder.decode(DraftChat.self, from: bytes),
                draft.features?.reaction == nil
            else { continue }
            recipients.insert(draft.recipient)
        }
        return recipients
    }

    static func hasOutgoingHistoryInTransaction(
        _ vault: MessageVault, peer: UUID, draftRecipients: (() throws -> Set<UUID>)? = nil
    ) throws -> Bool {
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
        if let draftRecipients {
            return try draftRecipients().contains(peer)
        }
        for id in try vault.ids("draft") {
            guard let bytes = try vault.get("draft", id),
                let draft = try? decoder.decode(DraftChat.self, from: bytes)
            else { continue }
            if draft.recipient == peer && draft.features?.reaction == nil { return true }
        }
        return false
    }

    static func isTrustedInTransaction(
        _ vault: MessageVault, peer: UUID, memoize: Bool = false,
        draftRecipients: (() throws -> Set<UUID>)? = nil
    ) throws -> Bool {
        guard peer != vault.account else { return true }
        let peerKey = key(peer)
        if try vault.get(acceptedRecord, peerKey) != nil { return true }
        if try vault.get("invited-thread", peerKey) != nil { return true }
        if try vault.get(unacceptedRecord, peerKey) != nil { return false }
        if let bytes = try vault.get("thread", peerKey),
            let summary = try? JSONDecoder().decode(ThreadSummaryProbe.self, from: bytes),
            summary.latest == nil
        {
            return true
        }
        if try hasOutgoingHistoryInTransaction(vault, peer: peer, draftRecipients: draftRecipients) {
            if memoize { try markAcceptedInTransaction(vault, peer: peer) }
            return true
        }
        if memoize, try hasHistoryInTransaction(vault, peer: peer) {
            try vault.put(unacceptedRecord, peerKey, Data([1]))
        }
        return false
    }

    static func isTrusted(_ vault: MessageVault, peer: UUID, memoize: Bool = false) throws -> Bool {
        if memoize {
            return try vault.transaction { try isTrustedInTransaction(vault, peer: peer, memoize: true) }
        }
        return try vault.readTransaction { try isTrustedInTransaction(vault, peer: peer, memoize: false) }
    }

    static func hasHistoryInTransaction(_ vault: MessageVault, peer: UUID) throws -> Bool {
        try !vault.pageIDs("history", prefix: key(peer) + "/", before: nil, limit: 1).isEmpty
    }

    static func isMessageRequestInTransaction(
        _ vault: MessageVault, peer: UUID, memoize: Bool = false
    ) throws -> Bool {
        guard peer != vault.account else { return false }
        if try isBlockedInTransaction(vault, peer: peer) { return false }
        if try isTrustedInTransaction(vault, peer: peer, memoize: memoize) { return false }
        return try hasHistoryInTransaction(vault, peer: peer)
    }

    static func isMessageRequest(_ vault: MessageVault, peer: UUID) throws -> Bool {
        try vault.readTransaction { try isMessageRequestInTransaction(vault, peer: peer) }
    }

    static func classifyPeersInTransaction(
        _ vault: MessageVault, threads: [ChatThread], blocked: Set<UUID>, memoize: Bool = true
    ) throws -> (accepted: Set<UUID>, pending: Set<UUID>) {
        var accepted = Set<UUID>()
        for id in try vault.ids(acceptedRecord) {
            if let uuid = UUID(uuidString: id) { accepted.insert(uuid) }
        }
        for id in try vault.ids("invited-thread") {
            if let uuid = UUID(uuidString: id) { accepted.insert(uuid) }
        }
        let knownUnaccepted = Set(try vault.ids(unacceptedRecord).compactMap(UUID.init(uuidString:)))
        var cachedDraftRecipients: Set<UUID>?
        let loadDraftRecipients: () throws -> Set<UUID> = {
            if let cached = cachedDraftRecipients { return cached }
            let loaded = try unindexedDraftRecipientsInTransaction(vault)
            cachedDraftRecipients = loaded
            return loaded
        }
        var pending = Set<UUID>()
        for thread in threads {
            let peer = thread.peer
            if peer == vault.account || accepted.contains(peer) { continue }
            if knownUnaccepted.contains(peer) {
                if !blocked.contains(peer) {
                    if try thread.latest != nil || hasHistoryInTransaction(vault, peer: peer) {
                        pending.insert(peer)
                    }
                }
                continue
            }
            if try isTrustedInTransaction(
                vault, peer: peer, memoize: memoize, draftRecipients: loadDraftRecipients)
            {
                accepted.insert(peer)
            } else if !blocked.contains(peer) {
                if thread.latest != nil {
                    pending.insert(peer)
                } else if try hasHistoryInTransaction(vault, peer: peer) {
                    pending.insert(peer)
                }
            }
        }
        return (accepted, pending)
    }

    static func partitionThreads(
        _ threads: [ChatThread], blockedPeers: Set<UUID>, acceptedPeers: Set<UUID>,
        pendingRequestPeers: Set<UUID>
    ) -> (accepted: [ChatThread], requests: [ChatThread], blocked: [ChatThread]) {
        var accepted: [ChatThread] = []
        var requests: [ChatThread] = []
        var blocked: [ChatThread] = []
        for thread in threads {
            let peer = thread.peer
            if blockedPeers.contains(peer) {
                blocked.append(thread)
            } else if pendingRequestPeers.contains(peer) {
                requests.append(thread)
            } else {
                accepted.append(thread)
            }
        }
        return (accepted, requests, blocked)
    }

    @discardableResult
    static func deleteConversation(
        _ vault: MessageVault, peer: UUID, removeContact: Bool = true
    ) throws -> DeletedConversation {
        try vault.transaction {
            try deleteConversationInTransaction(vault, peer: peer, removeContact: removeContact)
        }
    }

    private static func sweepPendingReceiptsInTransaction(
        _ vault: MessageVault, peer: UUID, peerKey: String
    ) throws {
        try MessagingCore.removeCachedSealedReceiptsInTransaction(vault, peerKey: peerKey)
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
        var removedUUIDs = Set<UUID>()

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
            removedUUIDs.insert(ref.id)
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
            if let callID = draft.callSignal?.callID {
                try vault.remove(
                    MessageJournal.callSignalIndexKind,
                    MessageJournal.callSignalIndexKey(callID: callID, bucket: "draft", recordKey: id))
            }
            removedIDs.insert(id)
            removedUUIDs.insert(draft.id)
            try vault.remove("draft", id)
        }
        for id in try vault.ids("outgoing") {
            guard let bytes = try vault.get("outgoing", id),
                let stored = try? decoder.decode(StoredChat.self, from: bytes),
                stored.envelope.recipient == peer
            else { continue }
            if let items = stored.attachments { attachments.append(contentsOf: items) }
            if let callID = stored.callSignal?.callID {
                try vault.remove(
                    MessageJournal.callSignalIndexKind,
                    MessageJournal.callSignalIndexKey(callID: callID, bucket: "outgoing", recordKey: id))
            }
            removedIDs.insert(id)
            removedUUIDs.insert(stored.envelope.id)
            try vault.remove("outgoing", id)
        }
        for id in try vault.ids("incoming") {
            guard let bytes = try vault.get("incoming", id),
                let stored = try? decoder.decode(StoredChat.self, from: bytes),
                stored.envelope.sender == peer
            else { continue }
            if let items = stored.attachments { attachments.append(contentsOf: items) }
            if let callID = stored.callSignal?.callID {
                try vault.remove(
                    MessageJournal.callSignalIndexKind,
                    MessageJournal.callSignalIndexKey(callID: callID, bucket: "incoming", recordKey: id))
            }
            removedIDs.insert(id)
            removedUUIDs.insert(stored.envelope.id)
            try vault.remove("incoming", id)
        }
        for id in try vault.ids("imported") {
            guard let bytes = try vault.get("imported", id),
                let imported = try? decoder.decode(HistoryBackupMessage.self, from: bytes),
                imported.peer == peer
            else { continue }
            removedIDs.insert(id)
            removedUUIDs.insert(imported.id)
            try vault.remove("imported", id)
        }

        // 3. Remove per-message auxiliary ledger records for all removed messages.
        // Intentionally preserve opaque server-dequeue "receipt" rows (UUID -> [1], zero
        // plaintext/peer metadata) so synchronize() can still acknowledge already-ratcheted
        // server envelopes instead of causing a 72-hour decryption retry loop.
        for id in removedIDs {
            try vault.remove("pending", id)
            try vault.remove("sealed-delivery-receipt", id)
            try vault.remove("read-pending", "q." + id)
            try vault.remove("incoming-route", id)
            try vault.remove("outgoing-route", id)
            try vault.remove("sealed-receipt-handled", id)
            try vault.remove("notification-sync", id)
        }

        // 4. Sweep any remaining sealed delivery receipts, cached envelopes, or read-pending markers keyed to peer.
        try sweepPendingReceiptsInTransaction(vault, peer: peer, peerKey: peerKey)

        // 5. Purge derivative plaintext translation caches, word plans, and cached photo vision tags.
        try purgeTranslationCachesInTransaction(vault, removedUUIDs: removedUUIDs)
        let deletedAttachmentIDs = Set(
            attachments.map(\.id).filter { (1...512).contains($0.utf16.count) && !$0.contains("\0") }
        )
        for attachmentID in deletedAttachmentIDs {
            try vault.remove("photo-vision", attachmentID)
            try vault.remove("voice-transcript", attachmentID)
            try vault.remove("voice-resume", attachmentID)
        }
        try SpacedExposureStore.wipeInTransaction(
            vault, attachmentIDs: deletedAttachmentIDs, messageIDs: removedIDs)

        // 6. Remove voice draft for this peer and capture its manifest for file cleanup.
        if let bytes = try vault.get("voice-compose", peerKey) {
            if let manifest = try? decoder.decode(AttachmentManifest.self, from: bytes) {
                attachments.append(manifest)
                if (1...512).contains(manifest.id.utf16.count) && !manifest.id.contains("\0") {
                    try vault.remove("voice-transcript", manifest.id)
                    try vault.remove("voice-resume", manifest.id)
                }
            }
            try vault.remove("voice-compose", peerKey)
        }

        // 7. Remove per-peer thread, compose, trust, language, notification, streak, and reaction
        // metadata. Intentionally preserve Signal ratchet/identity state (session, identity,
        // peer-device, identity-verification) and block state so future messages decrypt cleanly.
        try vault.remove("thread", peerKey)
        try vault.remove("invited-thread", peerKey)
        try vault.remove(acceptedRecord, peerKey)
        try vault.remove(unacceptedRecord, peerKey)
        try vault.remove("compose", peerKey)
        try vault.remove("compose-features", directStorageKey)
        try vault.remove("compose-preview-muted", directStorageKey)
        try vault.remove("notification-shown", peerKey)
        try vault.remove("sealed-sender-name", peerKey)
        try vault.remove("conversation-language", directStorageKey)
        try vault.remove(ChatListRules.dmVaultKind, directStorageKey)
        try PeerLearningStore.wipeDirectInTransaction(vault, peer: peer)
        try PeerTimezoneStore.wipeDirectInTransaction(vault, peer: peer)
        try VipiCollabStore.purgeDirectInTransaction(vault, peer: peer)
        let cancelledCallMe = try CallMeStore.purgeDirectInTransaction(vault, peer: peer)
        try PeerPaymentProfileStore.wipeDirectInTransaction(vault, peer: peer)
        let cancelledReminders = try SavedMessageStore.purgeDirectInTransaction(vault, peer: peer) + cancelledCallMe
        try ChatMediaDrawerStore.purgeDirectInTransaction(vault, peer: peer)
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
            try vault.remove("private-avatar", peerKey)
        }

        return DeletedConversation(
            attachments: attachments, removedMessages: removedIDs.count, removedMessageIDs: removedUUIDs,
            cancelledReminderIDs: cancelledReminders)
    }

    private static func purgeTranslationCachesInTransaction(
        _ vault: MessageVault, removedUUIDs: Set<UUID>
    ) throws {
        for uuid in removedUUIDs {
            // ConversationImmersion keys caches using uppercase UUID.uuidString; purge both cases.
            for id in [uuid.uuidString, uuid.uuidString.lowercased()] {
                let planPrefix = vault.opaqueID(scope: "word-plan-message-v1", value: id) + "/"
                for key in try collectPrefixedKeys(vault, kind: "message-word-plan", prefix: planPrefix) {
                    try vault.remove("message-word-plan", key)
                }
                let hashPrefix =
                    SHA256.hash(data: Data(id.utf8)).map { String(format: "%02x", $0) }.joined() + "/"
                for namespace in [
                    "full-message-translation", "full-message-translation-failure", "message-input-language"
                ] {
                    for key in try collectPrefixedKeys(vault, kind: namespace, prefix: hashPrefix) {
                        try vault.remove(namespace, key)
                    }
                }
            }
        }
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

    func isTrustedLive(_ peer: UUID) -> Bool {
        if peer == profile?.id { return true }
        if acceptedPeers.contains(peer) { return true }
        if pendingRequestPeers.contains(peer) { return false }
        guard let vault else { return false }
        return (try? MessageRequests.isTrusted(vault, peer: peer, memoize: true)) == true
    }

    var acceptedThreads: [ChatThread] {
        MessageRequests.partitionThreads(
            threads, blockedPeers: blockedPeers, acceptedPeers: acceptedPeers,
            pendingRequestPeers: pendingRequestPeers
        ).accepted
    }

    var messageRequestThreads: [ChatThread] {
        MessageRequests.partitionThreads(
            threads, blockedPeers: blockedPeers, acceptedPeers: acceptedPeers,
            pendingRequestPeers: pendingRequestPeers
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

    func sharedGroupTitles(_ peer: UUID) -> [String] {
        guard let groups else { return [] }
        return groups.groups
            .filter { group in
                group.role(for: groups.account) != nil && group.members.contains { $0.id == peer }
            }
            .map { $0.title.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
    }

    func deleteConversation(_ peer: UUID) throws {
        guard !historyBusy else { throw ServiceFailure(status: 0, code: "history_busy") }
        guard let vault else { return }
        let keepContact = isActiveGroupMember(peer)
        let deleted =
            try core?.journal.deleteConversation(peer: peer, removeContact: !keepContact)
            ?? MessageRequests.deleteConversation(vault, peer: peer, removeContact: !keepContact)
        try finishConversationDeletion(peer: peer, vault: vault, keepContact: keepContact, deleted: deleted)
    }

    /// Runs heavy vault deletion off `@MainActor` so deleting large conversations never stalls the UI.
    func deleteConversationAsync(_ peer: UUID) async throws {
        guard !historyBusy else { throw ServiceFailure(status: 0, code: "history_busy") }
        guard let vault else { return }
        let keepContact = isActiveGroupMember(peer)
        let deleted = try await Task.detached(priority: .userInitiated) {
            try MessageRequests.deleteConversation(vault, peer: peer, removeContact: !keepContact)
        }.value
        guard !closed, self.vault === vault else { return }
        try finishConversationDeletion(peer: peer, vault: vault, keepContact: keepContact, deleted: deleted)
    }

    private func finishConversationDeletion(
        peer: UUID, vault: MessageVault, keepContact: Bool, deleted: MessageRequests.DeletedConversation
    ) throws {
        if !deleted.cancelledReminderIDs.isEmpty {
            MessageReminderScheduler.cancel(identifiers: deleted.cancelledReminderIDs)
        }
        if let repository = try? AttachmentRepository(account: vault.account) {
            for manifest in deleted.attachments {
                repository.discardCached(manifest)
            }
        }
        let deletedAttachmentIDs = Set(deleted.attachments.map(\.id).filter { !$0.isEmpty })
        if !deletedAttachmentIDs.isEmpty {
            let vaultRef = vault
            Task {
                await LocalPhotoVision.shared.cancelAndPurge(
                    attachmentIDs: deletedAttachmentIDs, vault: vaultRef)
                await VoiceTranscriptCoordinator.shared.cancelAndPurge(
                    attachmentIDs: deletedAttachmentIDs, vault: vaultRef)
                await ChatMediaDrawerThumbnailCache.shared.purge(attachmentIDs: deletedAttachmentIDs)
            }
        }
        let removedKeys = Set(deleted.removedMessageIDs.flatMap { [$0.uuidString, $0.uuidString.lowercased()] })
        if !removedKeys.isEmpty {
            var owners = Array(translationOwners.values)
            if let activeOwner = translationOwner, !owners.contains(where: { $0 === activeOwner }) {
                owners.append(activeOwner)
            }
            for owner in owners {
                try? owner.forget(messageIDs: removedKeys)
            }
        }
        let directKey = ConversationRef.direct(peer).storageKey
        if conversationLanguages.removeValue(forKey: directKey) != nil {
            translationGeneration += 1
        }
        directListPrefs.removeValue(forKey: peer)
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
        invalidateAvatar(for: peer)
        if !keepContact {
            contacts.removeValue(forKey: peer)
            importedPeers.removeValue(forKey: peer)
        }
        acceptedPeers.remove(peer)
        pendingRequestPeers.remove(peer)
        try reload()
        scheduleBadgeReconciliation()
    }

    func blockAndDeleteMessageRequest(
        _ peer: UUID, reportMessage: ChatItem? = nil, reportReason: HumanReportReason? = nil
    ) async throws {
        // Always block first so a captionless photo or 429 report failure can never abort blocking.
        try await setBlocked(true, peer: peer)
        if let reportReason {
            let eligibleMessage = reportMessage.flatMap {
                !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? $0 : nil
            }
            _ = try? await report(peer: peer, message: eligibleMessage, reason: reportReason)
        }
        try await deleteConversationAsync(peer)
    }
}
#endif
