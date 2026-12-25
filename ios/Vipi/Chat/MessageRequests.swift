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

    static func acceptBatchInTransaction(
        _ vault: MessageVault, peers: [UUID], shouldAbort: (() -> Bool)? = nil
    ) throws {
        for peer in Set(peers) {
            if shouldAbort?() == true { throw CancellationError() }
            try markAcceptedInTransaction(vault, peer: peer)
        }
    }

    static func acceptBatch(
        _ vault: MessageVault, peers: [UUID], shouldAbort: (() -> Bool)? = nil
    ) throws {
        try vault.transaction(shouldAbort: shouldAbort) {
            try acceptBatchInTransaction(vault, peers: peers, shouldAbort: shouldAbort)
        }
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
        _ vault: MessageVault,
        peer: UUID,
        removeContact: Bool = true
    ) throws -> DeletedConversation {
        let deleted = try vault.transaction {
            try deleteConversationInTransaction(vault, peer: peer, removeContact: removeContact)
        }
        #if !VIPI_NOTIFICATION_EXTENSION
        DeferredAlertScheduler.cancelForDirect(account: vault.account, peer: peer)
        #endif
        return deleted
    }

    @discardableResult
    static func deleteConversationsBatch(
        _ vault: MessageVault,
        peers: Set<UUID>,
        removeContact: (UUID) -> Bool = { _ in true },
        shouldAbort: (() -> Bool)? = nil
    ) throws -> [UUID: DeletedConversation] {
        guard !peers.isEmpty else { return [:] }
        let deleted = try vault.transaction(shouldAbort: shouldAbort) {
            try deleteConversationsBatchInTransaction(
                vault, peers: peers, removeContact: removeContact, shouldAbort: shouldAbort)
        }
        #if !VIPI_NOTIFICATION_EXTENSION
        for peer in peers {
            DeferredAlertScheduler.cancelForDirect(account: vault.account, peer: peer)
        }
        #endif
        return deleted
    }

    struct BatchBlockAndDeleteResult: Sendable {
        let deleted: [UUID: DeletedConversation]
        let cancelledSnoozeIDs: [String]
        let cancelledReminderIDs: [String]
    }

    @discardableResult
    static func blockAndDeleteBatch(
        _ vault: MessageVault,
        blockedPeers: Set<UUID>,
        deletePeers: Set<UUID>,
        removeContact: (UUID) -> Bool = { _ in true },
        shouldAbort: (() -> Bool)? = nil
    ) throws -> BatchBlockAndDeleteResult {
        try vault.transaction(shouldAbort: shouldAbort) {
            try blockAndDeleteBatchInTransaction(
                vault,
                blockedPeers: blockedPeers,
                deletePeers: deletePeers,
                removeContact: removeContact,
                shouldAbort: shouldAbort
            )
        }
    }

    static func blockAndDeleteBatchInTransaction(
        _ vault: MessageVault,
        blockedPeers: Set<UUID>,
        deletePeers: Set<UUID>,
        removeContact: (UUID) -> Bool = { _ in true },
        shouldAbort: (() -> Bool)? = nil
    ) throws -> BatchBlockAndDeleteResult {
        let effectiveBlocked = blockedPeers.subtracting([vault.account])
        for peer in effectiveBlocked.sorted(by: { $0.uuidString < $1.uuidString }) {
            if shouldAbort?() == true { throw CancellationError() }
            try vault.put("blocked", key(peer), Data([1]))
        }
        let deleted =
            deletePeers.isEmpty
            ? [:]
            : try deleteConversationsBatchInTransaction(
                vault, peers: deletePeers, removeContact: removeContact, shouldAbort: shouldAbort)
        let blockOnlyPeers = effectiveBlocked.subtracting(deletePeers)
        var cancelledSnoozes: [String] = []
        var cancelledReminders: [String] = []
        if !blockOnlyPeers.isEmpty {
            try PeerLearningStore.wipeBlockedPeersBatchInTransaction(
                vault, peers: blockOnlyPeers, shouldAbort: shouldAbort)
            for peer in blockOnlyPeers.sorted(by: { $0.uuidString < $1.uuidString }) {
                if shouldAbort?() == true { throw CancellationError() }
                try PeerTimezoneStore.wipeDirectInTransaction(vault, peer: peer)
                try LocalRoutineStore.wipeDirectInTransaction(vault, peer: peer)
                try CustomSoundStore.wipeDirectInTransaction(vault, peer: peer)
                _ = try EtiquetteHoldStore.clearConversationInTransaction(
                    vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
                try VipiCollabStore.purgeDirectInTransaction(vault, peer: peer)
                cancelledSnoozes.append(contentsOf: try CallMeStore.purgeDirectInTransaction(vault, peer: peer))
                cancelledReminders.append(contentsOf: try SavedMessageStore.purgeDirectInTransaction(vault, peer: peer))
                try PeerPaymentProfileStore.wipeDirectInTransaction(vault, peer: peer)
            }
            let decoder = JSONDecoder()
            let encoder = JSONEncoder()
            for id in try vault.ids("draft") {
                if shouldAbort?() == true { throw CancellationError() }
                guard let bytes = try vault.get("draft", id),
                    var draft = try? decoder.decode(DraftChat.self, from: bytes),
                    blockOnlyPeers.contains(draft.recipient),
                    draft.state == "queued"
                else { continue }
                draft.state = "cancelled"
                try vault.put("draft", id, encoder.encode(draft))
            }
            for id in try vault.ids("pending") {
                if shouldAbort?() == true { throw CancellationError() }
                guard let bytes = try vault.get("outgoing", id),
                    var saved = try? decoder.decode(StoredChat.self, from: bytes),
                    blockOnlyPeers.contains(saved.envelope.recipient)
                else { continue }
                if ["queued", "accepted"].contains(saved.state) {
                    saved.state = "cancelled"
                    try vault.put("outgoing", id, encoder.encode(saved))
                }
                try vault.remove("pending", id)
            }
        }
        return BatchBlockAndDeleteResult(
            deleted: deleted,
            cancelledSnoozeIDs: cancelledSnoozes,
            cancelledReminderIDs: cancelledReminders
        )
    }

    private static func sweepPendingReceiptsBatchInTransaction(
        _ vault: MessageVault,
        peers: Set<UUID>,
        peerKeys: [String],
        shouldAbort: (() -> Bool)? = nil
    ) throws {
        for peerKey in peerKeys {
            if shouldAbort?() == true { throw CancellationError() }
            try MessagingCore.removeCachedSealedReceiptsInTransaction(vault, peerKey: peerKey)
        }
        for id in try vault.ids("sealed-delivery-receipt") {
            if shouldAbort?() == true { throw CancellationError() }
            guard let data = try vault.get("sealed-delivery-receipt", id),
                let owner = UUID(uuidString: String(decoding: data, as: UTF8.self)),
                peers.contains(owner)
            else { continue }
            try vault.remove("sealed-delivery-receipt", id)
        }
        for readKey in try collectPrefixedKeys(vault, kind: "read-pending", prefix: "q.", shouldAbort: shouldAbort) {
            if shouldAbort?() == true { throw CancellationError() }
            guard let data = try vault.get("read-pending", readKey),
                let owner = UUID(uuidString: String(decoding: data, as: UTF8.self)),
                peers.contains(owner)
            else { continue }
            try vault.remove("read-pending", readKey)
        }
    }

    @discardableResult
    static func deleteConversationInTransaction(
        _ vault: MessageVault, peer: UUID, removeContact: Bool = true
    ) throws -> DeletedConversation {
        try deleteConversationsBatchInTransaction(
            vault, peers: [peer], removeContact: { _ in removeContact }
        )[peer] ?? DeletedConversation(attachments: [], removedMessages: 0, removedMessageIDs: [])
    }

    /// Single-pass O(M + N) batched deletion over `MessageVault`.
    /// Preserves Signal ratchet/identity state (`session`, `identity`, `peer-device`,
    /// `identity-verification`), opaque server-dequeue `receipt` rows, and `blocked` markers.
    @discardableResult
    static func deleteConversationsBatchInTransaction(
        _ vault: MessageVault,
        peers: Set<UUID>,
        removeContact: (UUID) -> Bool = { _ in true },
        shouldAbort: (() -> Bool)? = nil
    ) throws -> [UUID: DeletedConversation] {
        guard !peers.isEmpty else { return [:] }
        let decoder = JSONDecoder()
        let orderedPeers = peers.sorted { $0.uuidString.lowercased() < $1.uuidString.lowercased() }
        let peerKeys = orderedPeers.map(key)
        var attachmentsByPeer: [UUID: [AttachmentManifest]] = [:]
        var removedIDsByPeer: [UUID: Set<String>] = [:]
        var removedUUIDsByPeer: [UUID: Set<UUID>] = [:]
        var allRemovedIDs = Set<String>()
        var allRemovedUUIDs = Set<UUID>()
        var allAttachments: [AttachmentManifest] = []

        // 1. Delete history index entries per peer using indexed prefix scans.
        for peer in orderedPeers {
            if shouldAbort?() == true { throw CancellationError() }
            let historyKeys = try collectPrefixedKeys(
                vault, kind: "history", prefix: key(peer) + "/", shouldAbort: shouldAbort)
            for cursor in historyKeys {
                if shouldAbort?() == true { throw CancellationError() }
                let raw = try vault.get("history", cursor)
                try vault.remove("history", cursor)
                guard let raw, let ref = try? decoder.decode(ConversationHistory.Reference.self, from: raw) else {
                    continue
                }
                let msgKey = key(ref.id)
                removedIDsByPeer[peer, default: []].insert(msgKey)
                removedUUIDsByPeer[peer, default: []].insert(ref.id)
                allRemovedIDs.insert(msgKey)
                allRemovedUUIDs.insert(ref.id)
                if let payload = try vault.get(ref.kind, msgKey) {
                    var extracted: [AttachmentManifest] = []
                    extractAttachments(kind: ref.kind, data: payload, decoder: decoder, into: &extracted)
                    if !extracted.isEmpty {
                        attachmentsByPeer[peer, default: []].append(contentsOf: extracted)
                        allAttachments.append(contentsOf: extracted)
                    }
                    try vault.remove(ref.kind, msgKey)
                }
            }
        }

        // 2. Single scan each across non-history message buckets for ALL target peers.
        try sweepMessageBucketsBatchInTransaction(
            vault,
            peers: peers,
            decoder: decoder,
            shouldAbort: shouldAbort,
            attachmentsByPeer: &attachmentsByPeer,
            removedIDsByPeer: &removedIDsByPeer,
            removedUUIDsByPeer: &removedUUIDsByPeer,
            allAttachments: &allAttachments,
            allRemovedIDs: &allRemovedIDs,
            allRemovedUUIDs: &allRemovedUUIDs
        )

        // 3. Remove per-message auxiliary ledger records for all removed messages.
        // Intentionally preserve opaque server-dequeue "receipt" rows (UUID -> [1], zero
        // plaintext/peer metadata) so synchronize() can still acknowledge already-ratcheted
        // server envelopes instead of causing a 72-hour decryption retry loop.
        for id in allRemovedIDs {
            if shouldAbort?() == true { throw CancellationError() }
            try vault.remove("pending", id)
            try vault.remove("sealed-delivery-receipt", id)
            try vault.remove("read-pending", "q." + id)
            try vault.remove("incoming-route", id)
            try vault.remove("outgoing-route", id)
            try vault.remove("sealed-receipt-handled", id)
            try vault.remove("notification-sync", id)
        }

        // 4. Single pass sweeping sealed delivery receipts, cached envelopes, and read-pending markers.
        try sweepPendingReceiptsBatchInTransaction(
            vault, peers: peers, peerKeys: peerKeys, shouldAbort: shouldAbort)

        // 5. Purge derivative plaintext translation caches, word plans, and cached photo vision tags once.
        try purgeTranslationCachesInTransaction(vault, removedUUIDs: allRemovedUUIDs, shouldAbort: shouldAbort)
        let deletedAttachmentIDs = Set(
            allAttachments.map(\.id).filter { (1...512).contains($0.utf16.count) && !$0.contains("\0") }
        )
        for attachmentID in deletedAttachmentIDs {
            if shouldAbort?() == true { throw CancellationError() }
            try vault.remove("photo-vision", attachmentID)
            try vault.remove("voice-transcript", attachmentID)
            try vault.remove("voice-resume", attachmentID)
        }
        try SpacedExposureStore.wipeInTransaction(
            vault, attachmentIDs: deletedAttachmentIDs, messageIDs: allRemovedIDs, shouldAbort: shouldAbort)

        // 6 & 7. Remove per-peer metadata while preserving Signal ratchet/identity and block markers.
        var results: [UUID: DeletedConversation] = [:]
        results.reserveCapacity(orderedPeers.count)
        for peer in orderedPeers {
            if shouldAbort?() == true { throw CancellationError() }
            results[peer] = try wipePeerMetadataInTransaction(
                vault,
                peer: peer,
                removeContact: removeContact(peer),
                decoder: decoder,
                attachments: attachmentsByPeer[peer] ?? [],
                removedMessages: removedIDsByPeer[peer]?.count ?? 0,
                removedMessageIDs: removedUUIDsByPeer[peer] ?? [],
                shouldAbort: shouldAbort
            )
        }
        return results
    }

    private static func wipePeerMetadataInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        removeContact: Bool,
        decoder: JSONDecoder,
        attachments initialAttachments: [AttachmentManifest],
        removedMessages: Int,
        removedMessageIDs: Set<UUID>,
        shouldAbort: (() -> Bool)?
    ) throws -> DeletedConversation {
        let peerKey = key(peer)
        let directStorageKey = "direct:" + peerKey
        var attachments = initialAttachments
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
        if shouldAbort?() == true { throw CancellationError() }
        try PeerTimezoneStore.wipeDirectInTransaction(vault, peer: peer)
        if shouldAbort?() == true { throw CancellationError() }
        try LocalRoutineStore.wipeDirectInTransaction(vault, peer: peer)
        try CustomSoundStore.wipeDirectInTransaction(vault, peer: peer)
        _ = try EtiquetteHoldStore.clearConversationInTransaction(
            vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
        if shouldAbort?() == true { throw CancellationError() }
        try VipiCollabStore.purgeDirectInTransaction(vault, peer: peer)
        if shouldAbort?() == true { throw CancellationError() }
        let cancelledCallMe = try CallMeStore.purgeDirectInTransaction(vault, peer: peer)
        if shouldAbort?() == true { throw CancellationError() }
        try PeerPaymentProfileStore.wipeDirectInTransaction(vault, peer: peer)
        if shouldAbort?() == true { throw CancellationError() }
        let cancelledReminders = try SavedMessageStore.purgeDirectInTransaction(vault, peer: peer) + cancelledCallMe
        if shouldAbort?() == true { throw CancellationError() }
        try ChatMediaDrawerStore.purgeDirectInTransaction(vault, peer: peer)
        let streakKey = "direct/" + peerKey
        try vault.remove("streak-cursor", streakKey)
        try vault.remove("streak-reset", streakKey)
        for bucket in try collectPrefixedKeys(
            vault, kind: "streak-days", prefix: streakKey + "/", shouldAbort: shouldAbort)
        {
            try vault.remove("streak-days", bucket)
        }
        let reactionPrefix = "direct/" + peerKey + "/"
        for kind in ["reaction-state", "reaction-unresolved", "reaction-sequence"] {
            for reactionKey in try collectPrefixedKeys(
                vault, kind: kind, prefix: reactionPrefix, shouldAbort: shouldAbort)
            {
                try vault.remove(kind, reactionKey)
            }
        }
        if removeContact {
            try vault.remove("contact", peerKey)
            try vault.remove("imported-peer", peerKey)
            try vault.remove("private-avatar", peerKey)
        }
        return DeletedConversation(
            attachments: attachments,
            removedMessages: removedMessages,
            removedMessageIDs: removedMessageIDs,
            cancelledReminderIDs: cancelledReminders
        )
    }

    private static func sweepMessageBucketsBatchInTransaction(
        _ vault: MessageVault,
        peers: Set<UUID>,
        decoder: JSONDecoder,
        shouldAbort: (() -> Bool)?,
        attachmentsByPeer: inout [UUID: [AttachmentManifest]],
        removedIDsByPeer: inout [UUID: Set<String>],
        removedUUIDsByPeer: inout [UUID: Set<UUID>],
        allAttachments: inout [AttachmentManifest],
        allRemovedIDs: inout Set<String>,
        allRemovedUUIDs: inout Set<UUID>
    ) throws {
        for id in try vault.ids("draft") {
            if shouldAbort?() == true { throw CancellationError() }
            guard let bytes = try vault.get("draft", id),
                let draft = try? decoder.decode(DraftChat.self, from: bytes),
                peers.contains(draft.recipient)
            else { continue }
            if let items = draft.attachments {
                attachmentsByPeer[draft.recipient, default: []].append(contentsOf: items)
                allAttachments.append(contentsOf: items)
            }
            if let callID = draft.callSignal?.callID {
                try vault.remove(
                    MessageJournal.callSignalIndexKind,
                    MessageJournal.callSignalIndexKey(callID: callID, bucket: "draft", recordKey: id))
            }
            removedIDsByPeer[draft.recipient, default: []].insert(id)
            removedUUIDsByPeer[draft.recipient, default: []].insert(draft.id)
            allRemovedIDs.insert(id)
            allRemovedUUIDs.insert(draft.id)
            try vault.remove("draft", id)
        }
        for id in try vault.ids("outgoing") {
            if shouldAbort?() == true { throw CancellationError() }
            guard let bytes = try vault.get("outgoing", id),
                let stored = try? decoder.decode(StoredChat.self, from: bytes),
                peers.contains(stored.envelope.recipient)
            else { continue }
            if let items = stored.attachments {
                attachmentsByPeer[stored.envelope.recipient, default: []].append(contentsOf: items)
                allAttachments.append(contentsOf: items)
            }
            if let callID = stored.callSignal?.callID {
                try vault.remove(
                    MessageJournal.callSignalIndexKind,
                    MessageJournal.callSignalIndexKey(callID: callID, bucket: "outgoing", recordKey: id))
            }
            removedIDsByPeer[stored.envelope.recipient, default: []].insert(id)
            removedUUIDsByPeer[stored.envelope.recipient, default: []].insert(stored.envelope.id)
            allRemovedIDs.insert(id)
            allRemovedUUIDs.insert(stored.envelope.id)
            try vault.remove("outgoing", id)
        }
        for id in try vault.ids("incoming") {
            if shouldAbort?() == true { throw CancellationError() }
            guard let bytes = try vault.get("incoming", id),
                let stored = try? decoder.decode(StoredChat.self, from: bytes),
                peers.contains(stored.envelope.sender)
            else { continue }
            if let items = stored.attachments {
                attachmentsByPeer[stored.envelope.sender, default: []].append(contentsOf: items)
                allAttachments.append(contentsOf: items)
            }
            if let callID = stored.callSignal?.callID {
                try vault.remove(
                    MessageJournal.callSignalIndexKind,
                    MessageJournal.callSignalIndexKey(callID: callID, bucket: "incoming", recordKey: id))
            }
            removedIDsByPeer[stored.envelope.sender, default: []].insert(id)
            removedUUIDsByPeer[stored.envelope.sender, default: []].insert(stored.envelope.id)
            allRemovedIDs.insert(id)
            allRemovedUUIDs.insert(stored.envelope.id)
            try vault.remove("incoming", id)
        }
        for id in try vault.ids("imported") {
            if shouldAbort?() == true { throw CancellationError() }
            guard let bytes = try vault.get("imported", id),
                let imported = try? decoder.decode(HistoryBackupMessage.self, from: bytes),
                peers.contains(imported.peer)
            else { continue }
            removedIDsByPeer[imported.peer, default: []].insert(id)
            removedUUIDsByPeer[imported.peer, default: []].insert(imported.id)
            allRemovedIDs.insert(id)
            allRemovedUUIDs.insert(imported.id)
            try vault.remove("imported", id)
        }
    }

    private static func purgeTranslationCachesInTransaction(
        _ vault: MessageVault, removedUUIDs: Set<UUID>, shouldAbort: (() -> Bool)? = nil
    ) throws {
        for uuid in removedUUIDs {
            if shouldAbort?() == true { throw CancellationError() }
            // ConversationImmersion keys caches using uppercase UUID.uuidString; purge both cases.
            for id in [uuid.uuidString, uuid.uuidString.lowercased()] {
                let planPrefix = vault.opaqueID(scope: "word-plan-message-v1", value: id) + "/"
                for key in try collectPrefixedKeys(
                    vault, kind: "message-word-plan", prefix: planPrefix, shouldAbort: shouldAbort)
                {
                    try vault.remove("message-word-plan", key)
                }
                let hashPrefix =
                    SHA256.hash(data: Data(id.utf8)).map { String(format: "%02x", $0) }.joined() + "/"
                for namespace in [
                    "full-message-translation", "full-message-translation-failure", "message-input-language"
                ] {
                    for key in try collectPrefixedKeys(
                        vault, kind: namespace, prefix: hashPrefix, shouldAbort: shouldAbort)
                    {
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
        _ vault: MessageVault, kind: String, prefix: String, shouldAbort: (() -> Bool)? = nil
    ) throws -> [String] {
        var result: [String] = []
        var before: String? = nil
        while true {
            if shouldAbort?() == true { throw CancellationError() }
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

    /// Accepts multiple message requests off `@MainActor` in one batched vault transaction
    /// with a single snapshot reload, enforcing `KB-IOS-I15/I16` background abort checks.
    func acceptMessageRequestsBatch(_ peers: [UUID]) async throws {
        guard !closed, !isInBackground, !backgroundGate.isInBackground else {
            throw CancellationError()
        }
        guard let vault else { return }
        let uniquePeers = Array(Set(peers.filter { $0 != profile?.id }))
        guard !uniquePeers.isEmpty else { return }
        let gate = backgroundGate
        let runner = vaultWork
        let generation = runner.currentGeneration
        try await runner.run(expectedGeneration: generation) {
            let shouldAbort: () -> Bool = {
                gate.isInBackground || runner.isClosed || runner.currentGeneration != generation
            }
            try MessageRequests.acceptBatch(vault, peers: uniquePeers, shouldAbort: shouldAbort)
        }
        guard !closed, !isInBackground, !gate.isInBackground, self.vault === vault else { return }
        for peer in uniquePeers {
            acceptedPeers.insert(peer)
            pendingRequestPeers.remove(peer)
        }
        try reload()
        scheduleBadgeReconciliation()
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
        try finishBatchConversationDeletion(
            peers: [peer],
            vault: vault,
            keepContacts: keepContact ? [peer] : [],
            deletedByPeer: [peer: deleted]
        )
    }

    /// Runs heavy vault deletion off `@MainActor` so deleting large conversations never stalls the UI.
    func deleteConversationAsync(_ peer: UUID) async throws {
        _ = try await deleteConversationsBatchAsync([peer])
    }

    /// Deletes multiple direct conversations off `@MainActor` in a single O(M + N) batched
    /// vault transaction with one snapshot reload and `KB-IOS-I15/I16` background abort guards.
    @discardableResult
    func deleteConversationsBatchAsync(_ peers: [UUID]) async throws -> Int {
        guard !historyBusy else { throw ServiceFailure(status: 0, code: "history_busy") }
        guard !closed, !isInBackground, !backgroundGate.isInBackground else {
            throw CancellationError()
        }
        guard let vault else { return 0 }
        let targetPeers = Set(peers)
        guard !targetPeers.isEmpty else { return 0 }
        let keepContacts = Set(targetPeers.filter { isActiveGroupMember($0) })
        let gate = backgroundGate
        let runner = vaultWork
        let generation = runner.currentGeneration
        let deletedByPeer = try await runner.run(expectedGeneration: generation) {
            let shouldAbort: () -> Bool = {
                gate.isInBackground || runner.isClosed || runner.currentGeneration != generation
            }
            return try MessageRequests.deleteConversationsBatch(
                vault,
                peers: targetPeers,
                removeContact: { !keepContacts.contains($0) },
                shouldAbort: shouldAbort
            )
        }
        guard !closed, !isInBackground, !gate.isInBackground, self.vault === vault else { return 0 }
        try finishBatchConversationDeletion(
            peers: targetPeers, vault: vault, keepContacts: keepContacts, deletedByPeer: deletedByPeer
        )
        return targetPeers.count
    }

    func finishBatchConversationDeletion(
        peers: Set<UUID>,
        vault: MessageVault,
        keepContacts: Set<UUID>,
        deletedByPeer: [UUID: MessageRequests.DeletedConversation]
    ) throws {
        var allReminderIDs: [String] = []
        var allAttachments: [AttachmentManifest] = []
        var allRemovedUUIDs = Set<UUID>()
        for deleted in deletedByPeer.values {
            allReminderIDs.append(contentsOf: deleted.cancelledReminderIDs)
            allAttachments.append(contentsOf: deleted.attachments)
            allRemovedUUIDs.formUnion(deleted.removedMessageIDs)
        }
        if !allReminderIDs.isEmpty {
            MessageReminderScheduler.cancel(identifiers: allReminderIDs)
        }
        if !allAttachments.isEmpty, let repository = try? AttachmentRepository(account: vault.account) {
            for manifest in allAttachments {
                repository.discardCached(manifest)
            }
        }
        let deletedAttachmentIDs = Set(allAttachments.map(\.id).filter { !$0.isEmpty })
        if !deletedAttachmentIDs.isEmpty {
            let vaultRef = vault
            let gate = backgroundGate
            Task {
                guard !gate.isInBackground else { return }
                await LocalPhotoVision.shared.cancelAndPurge(
                    attachmentIDs: deletedAttachmentIDs, vault: vaultRef)
                guard !gate.isInBackground else { return }
                await VoiceTranscriptCoordinator.shared.cancelAndPurge(
                    attachmentIDs: deletedAttachmentIDs, vault: vaultRef)
                await ChatMediaDrawerThumbnailCache.shared.purge(attachmentIDs: deletedAttachmentIDs)
            }
        }
        let removedKeys = Set(allRemovedUUIDs.flatMap { [$0.uuidString, $0.uuidString.lowercased()] })
        if !removedKeys.isEmpty {
            var owners = Array(translationOwners.values)
            if let activeOwner = translationOwner, !owners.contains(where: { $0 === activeOwner }) {
                owners.append(activeOwner)
            }
            for owner in owners {
                try? owner.forget(messageIDs: removedKeys)
            }
        }
        var didRemoveLanguage = false
        for peer in peers {
            DeferredAlertScheduler.cancelForDirect(account: vault.account, peer: peer)
            let directKey = ConversationRef.direct(peer).storageKey
            if conversationLanguages.removeValue(forKey: directKey) != nil {
                didRemoveLanguage = true
            }
            directListPrefs.removeValue(forKey: peer)
            if incomingPreview?.peer == peer { incomingPreview = nil }
            composerActivity(peer, active: false)
            invalidateAvatar(for: peer)
            if !keepContacts.contains(peer) {
                contacts.removeValue(forKey: peer)
                importedPeers.removeValue(forKey: peer)
            }
            acceptedPeers.remove(peer)
            pendingRequestPeers.remove(peer)
        }
        if didRemoveLanguage {
            translationGeneration += 1
        }
        let peerStrings = Set(peers.map { $0.uuidString.lowercased() })
        UNUserNotificationCenter.current().getDeliveredNotifications { delivered in
            let matching = delivered.compactMap { note -> String? in
                guard let raw = (note.request.content.userInfo["local_peer"] as? String)?.lowercased(),
                    peerStrings.contains(raw)
                else { return nil }
                return note.request.identifier
            }
            if !matching.isEmpty {
                UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: matching)
            }
        }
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
