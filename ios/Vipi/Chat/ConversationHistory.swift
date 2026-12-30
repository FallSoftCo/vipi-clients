import Foundation
import VipiCore

struct ChatItem: Identifiable, Sendable {
    let id: UUID
    let peer: UUID
    let text: String
    let createdAt: Int64
    let outgoing: Bool
    let state: String
    let cursor: String
    var attachments: [AttachmentManifest] = []
    var features: ChatFeatures? = nil
    var silent: Bool = false
    var etiquette: EtiquettePayload? = nil
    var heldUntilMs: Int64? = nil
    var collabObj: VipiCollabPayload? = nil
    var callMe: CallMePayload? = nil
    var paymentRequest: PaymentRequestPayload? = nil
    var serverAcceptedAtMs: Int64? = nil

    static func isOrderedBefore(_ lhs: ChatItem, _ rhs: ChatItem) -> Bool {
        let lKey = lhs.serverAcceptedAtMs ?? lhs.createdAt
        let rKey = rhs.serverAcceptedAtMs ?? rhs.createdAt
        if lKey != rKey { return lKey < rKey }
        if lhs.createdAt != rhs.createdAt { return lhs.createdAt < rhs.createdAt }
        return lhs.id.uuidString.lowercased() < rhs.id.uuidString.lowercased()
    }
    // Older clients serialized localized titles as the body of uncaptioned media messages.
    static let voiceTitles: Set<String> = [
        "Voice message", "Voice walkie", "Mensaje de voz", "Message vocal", "Sprachnachricht", "Messaggio vocale",
        "Mensagem de voz", "音声メッセージ", "ボイスメッセージ", "음성 메시지", "语音消息", "語音訊息", "رسالة صوتية", "Ujumbe wa sauti"
    ]
    static let photoTitles: Set<String> = [
        "Photo", "Foto", "Fotografia", "Bild", "写真", "사진", "照片", "相片", "صورة", "Picha"
    ]
    static let videoTitles: Set<String> = [
        "Video", "Video circle", "Vídeo", "Vidéo", "ビデオ", "동영상", "视频", "影片", "فيديو"
    ]
    static func isVoiceOnlyPlaceholder(text: String, attachments: [AttachmentManifest]?) -> Bool {
        guard let items = attachments, items.count == 1 else { return false }
        return items[0].kind == .voice
            && (voiceTitles.contains(text)
                || text == String(localized: "Voice walkie")
                || text == String(localized: "Voice message"))
    }
    static func isPhotoOnlyPlaceholder(text: String, attachments: [AttachmentManifest]?) -> Bool {
        guard let items = attachments, !items.isEmpty else { return false }
        return items.allSatisfy { $0.kind == .photo } && photoTitles.contains(text)
    }
    static func isVideoOnlyPlaceholder(text: String, attachments: [AttachmentManifest]?) -> Bool {
        guard let items = attachments, !items.isEmpty else { return false }
        return items.allSatisfy { $0.kind == .video }
            && (videoTitles.contains(text) || text == String(localized: "Video circle"))
    }
    static func isFileOnlyPlaceholder(text: String, attachments: [AttachmentManifest]?) -> Bool {
        guard let items = attachments, !items.isEmpty, items.allSatisfy({ $0.kind == .file }) else {
            return false
        }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return false }
        let rawName = items[0].filename.trimmingCharacters(in: .whitespacesAndNewlines)
        let sanitizedName = ShareTargetCore.sanitizeFilename(rawName)
        return trimmed == rawName || trimmed == sanitizedName
    }
    static func isMediaOnlyPlaceholder(text: String, attachments: [AttachmentManifest]?) -> Bool {
        isVoiceOnlyPlaceholder(text: text, attachments: attachments)
            || isPhotoOnlyPlaceholder(text: text, attachments: attachments)
            || isVideoOnlyPlaceholder(text: text, attachments: attachments)
            || isFileOnlyPlaceholder(text: text, attachments: attachments)
    }
    var hasVoiceOnlyPlaceholder: Bool {
        Self.isVoiceOnlyPlaceholder(text: text, attachments: attachments)
    }
    var hasPhotoOnlyPlaceholder: Bool {
        Self.isPhotoOnlyPlaceholder(text: text, attachments: attachments)
    }
    var hasVideoOnlyPlaceholder: Bool {
        Self.isVideoOnlyPlaceholder(text: text, attachments: attachments)
    }
    var hasFileOnlyPlaceholder: Bool {
        Self.isFileOnlyPlaceholder(text: text, attachments: attachments)
    }
    var hasMediaOnlyPlaceholder: Bool {
        Self.isMediaOnlyPlaceholder(text: text, attachments: attachments)
    }
}
struct ChatThread: Identifiable, Sendable {
    var id: UUID { peer }
    let peer: UUID
    let latest: ChatItem?
    let unread: Int
}

/// Only opaque IDs/timestamps are indexed. Text, draft input, contacts and unread
/// counts remain authenticated encrypted values in the native message vault.
final class ConversationHistory: @unchecked Sendable {
    // Editing allowance, separate from the unchanged 32 KiB send limit.
    // 128 KiB stays well within the vault’s 2 MiB authenticated-record bound.
    static let maximumDraftBytes = 128 * 1024
    struct Reference: Codable {
        let kind: String
        let id: UUID
    }
    struct Summary: Codable {
        let peer: UUID
        /// Strictly cursor-monotonic (`createdAt`-ordered) for `HistoryBackupStore` `upToCursor` safety.
        var latest: String?
        /// Display-ordered latest pointer using `(serverAcceptedAtMs ?? createdAt, createdAt, id)`.
        var latestDisplay: String? = nil
        var unread: Int
    }
    private let vault: MessageVault
    init(vault: MessageVault) throws {
        self.vault = vault
        try vault.transaction {
            if try vault.get("metadata", "history-index") == nil {
                // Upgrade existing local journals once; old history is already read.
                for kind in ["draft", "outgoing", "incoming"] {
                    for id in try vault.ids(kind) {
                        guard let bytes = try vault.get(kind, id) else { throw MessageJournal.Failure.missingMessage }
                        if kind == "draft" {
                            let item = try JSONDecoder().decode(DraftChat.self, from: bytes)
                            guard
                                !MessageJournal.isSilentControlMessage(
                                    features: item.features, collabObj: item.collabObj, callMe: item.callMe,
                                    callSignal: item.callSignal)
                            else { continue }
                            try Self.record(
                                vault, kind: kind, id: item.id, peer: item.recipient, createdAt: item.createdAt)
                        } else {
                            let item = try JSONDecoder().decode(StoredChat.self, from: bytes), envelope = item.envelope
                            guard
                                !MessageJournal.isSilentControlMessage(
                                    features: item.features, collabObj: item.collabObj, callMe: item.callMe,
                                    callSignal: item.callSignal,
                                    ignoredReactionEvent: item.ignoredReactionEvent == true)
                            else { continue }
                            try Self.record(
                                vault, kind: kind, id: envelope.id,
                                peer: kind == "incoming" ? envelope.sender : envelope.recipient,
                                createdAt: envelope.createdAt,
                                serverAcceptedAtMs: item.serverAcceptedAtMs)
                        }
                    }
                }
                try vault.put("metadata", "history-index", Data([1]))
            } else if try vault.get("metadata", "history-index") != Data([1]) {
                throw MessageVault.Failure.incompatible
            }
        }
    }
    private static func index(peer: UUID, createdAt: Int64, id: UUID) -> String {
        peer.uuidString.lowercased() + "/" + String(format: "%019lld", createdAt) + "/" + id.uuidString.lowercased()
    }
    private static func sortTuple(
        _ vault: MessageVault, cursor: String
    ) -> (Int64, Int64, String)? {
        guard let data = try? vault.get("history", cursor),
            let ref = try? JSONDecoder().decode(Reference.self, from: data),
            let bytes = try? vault.get(ref.kind, ref.id.uuidString.lowercased())
        else { return nil }
        if ref.kind == "imported",
            let value = try? JSONDecoder().decode(HistoryBackupMessage.self, from: bytes)
        {
            return (value.createdAt, value.createdAt, value.id.uuidString.lowercased())
        }
        if ref.kind == "draft",
            let value = try? JSONDecoder().decode(DraftChat.self, from: bytes)
        {
            return (value.createdAt, value.createdAt, value.id.uuidString.lowercased())
        }
        if let value = try? JSONDecoder().decode(StoredChat.self, from: bytes) {
            return (
                value.serverAcceptedAtMs ?? value.envelope.createdAt,
                value.envelope.createdAt,
                value.envelope.id.uuidString.lowercased()
            )
        }
        return nil
    }
    /// Called inside the SAME transaction as draft/ratchet/decryption changes.
    static func record(
        _ vault: MessageVault, kind: String, id: UUID, peer: UUID, createdAt: Int64,
        unread: Bool = false, serverAcceptedAtMs: Int64? = nil, silent: Bool = false,
        heldReleaseAtMs: Int64? = nil, nowMs: Int64? = nil, isBurstHold: Bool = false
    ) throws {
        let key = index(peer: peer, createdAt: createdAt, id: id), peerKey = peer.uuidString.lowercased()
        if kind == "incoming" {
            try ConversationStreak.observe(vault, scope: .direct, id: peer, sender: peer, at: createdAt)
        } else if kind == "outgoing" || kind == "draft" {
            try vault.remove(MessageRequests.unacceptedRecord, peerKey)
        }
        let existing = try vault.get("history", key)
        try vault.put("history", key, JSONEncoder().encode(Reference(kind: kind, id: id)))
        var summary =
            try vault.get("thread", peerKey).map { try JSONDecoder().decode(Summary.self, from: $0) }
            ?? Summary(peer: peer, latest: key, latestDisplay: key, unread: 0)
        if key > (summary.latest ?? "") { summary.latest = key }
        let incomingTuple = (serverAcceptedAtMs ?? createdAt, createdAt, id.uuidString.lowercased())
        let displayPointer = summary.latestDisplay ?? summary.latest
        if let displayPointer, let currentTuple = sortTuple(vault, cursor: displayPointer) {
            if incomingTuple > currentTuple { summary.latestDisplay = key }
        } else {
            summary.latestDisplay = summary.latestDisplay ?? key
        }
        if existing == nil && unread && kind == "incoming" && !silent {
            let effectiveNow = nowMs ?? Int64(Date().timeIntervalSince1970 * 1000)
            if let releaseAt = heldReleaseAtMs, releaseAt > effectiveNow {
                _ = try EtiquetteHoldStore.recordHeldInTransaction(
                    vault, scope: .direct, targetID: peer, messageID: id,
                    releaseAtMs: releaseAt, nowMs: effectiveNow, isBurstHold: isBurstHold)
            } else {
                summary.unread += 1
                var prefs = try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer)
                if ChatListRules.shouldAutoUnarchive(
                    archived: prefs.archived,
                    isIncoming: true,
                    isNewMessage: true,
                    isSilent: silent,
                    isMuted: prefs.muted
                ) {
                    prefs.archived = false
                    try ChatListPreferencesStore.saveDirectInTransaction(vault, peer: peer, prefs)
                }
            }
        }
        try vault.put("thread", peerKey, JSONEncoder().encode(summary))
    }

    /// Re-evaluates `thread.latestDisplay` inside the caller's vault transaction once an outgoing
    /// message receives its authoritative `serverAcceptedAtMs`, keeping `latest` cursor-monotonic.
    static func refreshDisplayLatest(
        _ vault: MessageVault, peer: UUID, id: UUID, createdAt: Int64, serverAcceptedAtMs: Int64
    ) throws {
        guard serverAcceptedAtMs > 0 else { return }
        let key = index(peer: peer, createdAt: createdAt, id: id)
        guard try vault.get("history", key) != nil else { return }
        let peerKey = peer.uuidString.lowercased()
        guard let data = try vault.get("thread", peerKey) else { return }
        var summary = try JSONDecoder().decode(Summary.self, from: data)
        let incomingTuple = (serverAcceptedAtMs, createdAt, id.uuidString.lowercased())
        let displayPointer = summary.latestDisplay ?? summary.latest
        if let displayPointer, let currentTuple = sortTuple(vault, cursor: displayPointer) {
            if incomingTuple > currentTuple {
                summary.latestDisplay = key
                try vault.put("thread", peerKey, JSONEncoder().encode(summary))
            }
        } else {
            summary.latestDisplay = key
            try vault.put("thread", peerKey, JSONEncoder().encode(summary))
        }
    }
    private func item(_ cursor: String) throws -> ChatItem {
        guard let data = try vault.get("history", cursor) else { throw MessageJournal.Failure.missingMessage }
        let ref = try JSONDecoder().decode(Reference.self, from: data)
        guard let bytes = try vault.get(ref.kind, ref.id.uuidString.lowercased()) else {
            throw MessageJournal.Failure.missingMessage
        }
        if ref.kind == "imported" {
            let value = try JSONDecoder().decode(HistoryBackupMessage.self, from: bytes)
            return ChatItem(
                id: value.id, peer: value.peer, text: value.text, createdAt: value.createdAt, outgoing: value.outgoing,
                state: "imported", cursor: cursor)
        }
        if ref.kind == "draft" {
            let value = try JSONDecoder().decode(DraftChat.self, from: bytes)
            return ChatItem(
                id: value.id, peer: value.recipient, text: value.text, createdAt: value.createdAt, outgoing: true,
                state: value.state, cursor: cursor, attachments: value.attachments ?? [], features: value.features,
                silent: value.silent == true, etiquette: value.etiquette, collabObj: value.collabObj,
                callMe: value.callMe, paymentRequest: value.paymentRequest)
        }
        let value = try JSONDecoder().decode(StoredChat.self, from: bytes), outgoing = ref.kind == "outgoing"
        return ChatItem(
            id: value.envelope.id, peer: outgoing ? value.envelope.recipient : value.envelope.sender,
            text: value.text, createdAt: value.envelope.createdAt, outgoing: outgoing, state: value.state,
            cursor: cursor, attachments: value.attachments ?? [], features: value.features,
            silent: value.silent == true, etiquette: value.etiquette, heldUntilMs: value.heldUntilMs,
            collabObj: value.collabObj, callMe: value.callMe,
            paymentRequest: value.paymentRequest, serverAcceptedAtMs: value.serverAcceptedAtMs)
    }
    func original(_ target: UUID, peer: UUID, author: UUID) throws -> ChatItem? {
        guard author == vault.account || author == peer else { return nil }
        return try vault.readTransaction {
            let id = target.uuidString.lowercased(), kind = author == vault.account ? "outgoing" : "incoming"
            if let data = try vault.get(kind, id) {
                let row = try JSONDecoder().decode(StoredChat.self, from: data)
                guard row.features?.reaction == nil, row.envelope.sender == author,
                    row.envelope.recipient == (author == vault.account ? peer : vault.account)
                else { return nil }
                return try item(Self.index(peer: peer, createdAt: row.envelope.createdAt, id: target))
            }
            if let data = try vault.get("imported", id) {
                let row = try JSONDecoder().decode(HistoryBackupMessage.self, from: data)
                guard row.peer == peer, row.outgoing == (author == vault.account) else { return nil }
                return try item(Self.index(peer: peer, createdAt: row.createdAt, id: target))
            }
            return nil
        }
    }
    func messages(
        peer: UUID, before: String? = nil, limit: Int = 50, shouldAbort: (() -> Bool)? = nil
    ) throws -> [ChatItem] {
        try vault.readTransaction(shouldAbort: shouldAbort) {
            try vault.pageIDs("history", prefix: peer.uuidString.lowercased() + "/", before: before, limit: limit)
                .map(item)
                .sorted { ChatItem.isOrderedBefore($1, $0) }
        }
    }
    /// Pages bound plaintext memory and release the database lock between pages.
    /// Unsent drafts and messages still in delivery are never export candidates.
    func backupPeerIDs() throws -> [UUID] {
        var peers: [UUID] = []
        // UUID keys are partitioned by their first hexadecimal character; each
        // query returns at most 100 opaque IDs, never a latest-message value.
        for prefix in "0123456789abcdef" {
            var cursor: String?
            repeat {
                try Task.checkCancellation()
                let page = try vault.readTransaction {
                    try vault.pageIDs("thread", prefix: String(prefix), before: cursor, limit: 100)
                }
                for key in page {
                    guard peers.count + 2 < HistoryBackupCodec.maxRecords,
                        let id = UUID(uuidString: key), id.uuidString.lowercased() == key
                    else { throw HistoryBackupCodec.Failure.damaged }
                    peers.append(id)
                }
                cursor = page.count == 100 ? page.last : nil
            } while cursor != nil
        }
        return peers
    }
    /// Captures a single consistent snapshot of peers and each peer's latest history cursor
    /// inside one read transaction so concurrent messages during export cannot break counts or ordering.
    func backupSnapshot() throws -> (peers: [UUID], latestCursorByPeer: [UUID: String]) {
        try vault.readTransaction {
            var peers: [UUID] = []
            var latestByPeer: [UUID: String] = [:]
            for key in try vault.ids("thread").sorted() {
                try Task.checkCancellation()
                guard peers.count + 2 < HistoryBackupCodec.maxRecords,
                    let id = UUID(uuidString: key), id.uuidString.lowercased() == key
                else { throw HistoryBackupCodec.Failure.damaged }
                peers.append(id)
                if let data = try vault.get("thread", key),
                    let summary = try? JSONDecoder().decode(Summary.self, from: data),
                    let latest = summary.latest
                {
                    latestByPeer[id] = latest
                }
            }
            return (peers, latestByPeer)
        }
    }

    func backupPage(peer: UUID, before: String?, upToCursor: String? = nil) throws -> (
        messages: [HistoryBackupMessage], next: String?
    ) {
        try vault.readTransaction {
            let ids = try vault.pageIDs(
                "history", prefix: peer.uuidString.lowercased() + "/", before: before, limit: 100)
            var result: [HistoryBackupMessage] = []
            for id in ids {
                if let upToCursor, id > upToCursor { continue }
                guard let data = try vault.get("history", id) else { throw MessageJournal.Failure.missingMessage }
                let ref = try JSONDecoder().decode(Reference.self, from: data), value = try item(id)
                guard
                    ref.kind == "imported" || (ref.kind == "incoming" && value.state == "delivered")
                        || (ref.kind == "outgoing"
                            && ["accepted", "delivered", "read", "failed", "expired", "cancelled"].contains(value.state))
                else { continue }
                result.append(
                    HistoryBackupMessage(
                        id: value.id, peer: value.peer, outgoing: value.outgoing, createdAt: value.createdAt,
                        text: value.text))
            }
            return (result, ids.count == 100 ? ids.last : nil)
        }
    }
    /// Called in the same vault transaction that saves the inviter's contact.
    static func ensureThread(_ vault: MessageVault, peer: UUID) throws {
        let key = peer.uuidString.lowercased()
        if try vault.get("thread", key) == nil {
            try vault.put("thread", key, JSONEncoder().encode(Summary(peer: peer, latest: nil, unread: 0)))
        }
    }

    func threads(shouldAbort: (() -> Bool)? = nil) throws -> [ChatThread] {
        try vault.readTransaction(shouldAbort: shouldAbort) {
            try vault.ids("thread").map { key in
                guard let data = try vault.get("thread", key) else { throw MessageJournal.Failure.missingMessage }
                let value = try JSONDecoder().decode(Summary.self, from: data)
                return try ChatThread(
                    peer: value.peer, latest: (value.latestDisplay ?? value.latest).map(item), unread: value.unread)
            }.sorted { a, b in
                let aKey = a.latest.map { $0.serverAcceptedAtMs ?? $0.createdAt } ?? .min
                let bKey = b.latest.map { $0.serverAcceptedAtMs ?? $0.createdAt } ?? .min
                return (
                    aKey, a.latest?.createdAt ?? .min,
                    a.latest?.id.uuidString.lowercased() ?? a.peer.uuidString.lowercased()
                )
                    > (
                        bKey, b.latest?.createdAt ?? .min,
                        b.latest?.id.uuidString.lowercased() ?? b.peer.uuidString.lowercased()
                    )
            }
        }
    }
    static func isLatestUnread(_ vault: MessageVault, peer: UUID, message: UUID) throws -> Bool {
        guard let data = try vault.get("thread", peer.uuidString.lowercased()) else { return false }
        let summary = try JSONDecoder().decode(Summary.self, from: data)
        guard summary.unread > 0, let latest = summary.latestDisplay ?? summary.latest,
            let bytes = try vault.get("history", latest)
        else {
            return false
        }
        let ref = try JSONDecoder().decode(Reference.self, from: bytes)
        return ref.kind == "incoming" && ref.id == message
    }
    /// Returns `(peer, messageID)` for every thread whose latest record is an unread incoming DM.
    static func latestUnreadIncomingInTransaction(_ vault: MessageVault) throws -> [(peer: UUID, messageID: UUID)] {
        let decoder = JSONDecoder()
        var results: [(peer: UUID, messageID: UUID)] = []
        for peerKey in try vault.ids("thread") {
            guard let data = try vault.get("thread", peerKey),
                let summary = try? decoder.decode(Summary.self, from: data),
                summary.unread > 0,
                let latest = summary.latestDisplay ?? summary.latest,
                let refBytes = try vault.get("history", latest),
                let ref = try? decoder.decode(Reference.self, from: refBytes),
                ref.kind == "incoming"
            else { continue }
            results.append((peer: summary.peer, messageID: ref.id))
        }
        return results
    }
    /// Returns the total unread badge contribution across all non-blocked direct threads.
    static func totalUnreadCountInTransaction(_ vault: MessageVault) throws -> Int {
        let decoder = JSONDecoder()
        var total = 0
        for peerKey in try vault.ids("thread") {
            guard try vault.get("blocked", peerKey) == nil,
                let data = try vault.get("thread", peerKey),
                let summary = try? decoder.decode(Summary.self, from: data)
            else { continue }
            let prefs = try ChatListPreferencesStore.loadDirectInTransaction(vault, peerKey: peerKey)
            total += ChatListRules.badgeContribution(
                realUnread: max(0, summary.unread),
                manualUnread: prefs.manual_unread,
                muted: prefs.muted,
                archived: prefs.archived
            )
        }
        return total
    }
    func markRead(_ peer: UUID, isCurrent: (() -> Bool)? = nil) throws {
        try vault.transaction {
            if let isCurrent, !isCurrent() { throw CancellationError() }
            let key = peer.uuidString.lowercased()
            if let data = try vault.get("thread", key) {
                var value = try JSONDecoder().decode(Summary.self, from: data)
                if value.unread != 0 {
                    value.unread = 0
                    try vault.put("thread", key, JSONEncoder().encode(value))
                }
            }
            var prefs = try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer)
            if prefs.manual_unread {
                prefs.manual_unread = false
                try ChatListPreferencesStore.saveDirectInTransaction(vault, peer: peer, prefs)
            }
            _ = try EtiquetteHoldStore.clearConversationInTransaction(
                vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
        }
    }
    func composeDraft(_ peer: UUID) throws -> String {
        try vault.readTransaction {
            String(decoding: try vault.get("compose", peer.uuidString.lowercased()) ?? Data(), as: UTF8.self)
        }
    }
    func saveComposeDraft(_ text: String, peer: UUID, isCurrent: (() -> Bool)? = nil) throws {
        guard text.utf8.count <= Self.maximumDraftBytes else { throw MessageJournal.Failure.invalidMessage }
        if let isCurrent, !isCurrent() { throw CancellationError() }
        try vault.transaction {
            if let isCurrent, !isCurrent() { throw CancellationError() }
            try vault.put("compose", peer.uuidString.lowercased(), Data(text.utf8))
        }
    }

    @discardableResult
    func deleteConversation(peer: UUID, removeContact: Bool = true) throws -> MessageRequests.DeletedConversation {
        try MessageRequests.deleteConversation(vault, peer: peer, removeContact: removeContact)
    }
}
