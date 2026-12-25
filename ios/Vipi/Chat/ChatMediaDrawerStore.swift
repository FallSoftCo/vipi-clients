import CryptoKit
import Foundation
import VipiCore

/// Encrypted category counts and lazy-backfill watermark stored as a single
/// `MessageVault` record (`kind = "drawer-counts"`) so opening the Drawer paints
/// category chips and counts in 1 vault read.
struct DrawerCategoryCounts: Codable, Equatable, Sendable {
    var version: Int = 1
    var music: Int = 0
    var video: Int = 0
    var social: Int = 0
    var places: Int = 0
    var articles: Int = 0
    var photos: Int = 0
    var voice: Int = 0
    var files: Int = 0
    var backfillCursor: String? = nil
    var backfillDone: Bool = false

    private enum CodingKeys: String, CodingKey {
        case version
        case music
        case video
        case social
        case places
        case articles
        case photos
        case voice
        case files
        case backfillCursor
        case backfillDone
    }

    init(
        version: Int = 1,
        music: Int = 0,
        video: Int = 0,
        social: Int = 0,
        places: Int = 0,
        articles: Int = 0,
        photos: Int = 0,
        voice: Int = 0,
        files: Int = 0,
        backfillCursor: String? = nil,
        backfillDone: Bool = false
    ) {
        self.version = version
        self.music = music
        self.video = video
        self.social = social
        self.places = places
        self.articles = articles
        self.photos = photos
        self.voice = voice
        self.files = files
        self.backfillCursor = backfillCursor
        self.backfillDone = backfillDone
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = try c.decodeIfPresent(Int.self, forKey: .version) ?? 1
        music = try c.decodeIfPresent(Int.self, forKey: .music) ?? 0
        video = try c.decodeIfPresent(Int.self, forKey: .video) ?? 0
        social = try c.decodeIfPresent(Int.self, forKey: .social) ?? 0
        places = try c.decodeIfPresent(Int.self, forKey: .places) ?? 0
        articles = try c.decodeIfPresent(Int.self, forKey: .articles) ?? 0
        photos = try c.decodeIfPresent(Int.self, forKey: .photos) ?? 0
        voice = try c.decodeIfPresent(Int.self, forKey: .voice) ?? 0
        files = try c.decodeIfPresent(Int.self, forKey: .files) ?? 0
        backfillCursor = try c.decodeIfPresent(String.self, forKey: .backfillCursor)
        backfillDone = try c.decodeIfPresent(Bool.self, forKey: .backfillDone) ?? false
    }

    subscript(_ bucket: DrawerBucket) -> Int {
        get {
            switch bucket {
            case .music: music
            case .video: video
            case .social: social
            case .places: places
            case .articles: articles
            case .photos: photos
            case .voice: voice
            case .files: files
            }
        }
        set {
            let clamped = max(0, newValue)
            switch bucket {
            case .music: music = clamped
            case .video: video = clamped
            case .social: social = clamped
            case .places: places = clamped
            case .articles: articles = clamped
            case .photos: photos = clamped
            case .voice: voice = clamped
            case .files: files = clamped
            }
        }
    }

    var totalCount: Int {
        music + video + social + places + articles + photos + voice + files
    }

    var populatedBuckets: [DrawerBucket] {
        DrawerBucket.allCases.filter { self[$0] > 0 }
    }
}

/// Compact pointer-only record (~220–450 B) stored in `MessageVault` under
/// `kind = "drawer-index"`. Never stores raw thumbnails, audio bytes, or full
/// message bodies.
struct DrawerIndexEntry: Codable, Equatable, Hashable, Identifiable, Sendable {
    var id: String { "\(messageID.uuidString.lowercased())/\(itemIndex)" }
    let messageID: UUID
    let itemIndex: Int
    let timestampMs: Int64
    let outgoing: Bool
    let senderID: UUID?
    let bucket: DrawerBucket
    let url: String?
    let host: String?
    let serviceLabel: String
    let subtype: String?
    let title: String
    let snippet: String?
    let attachmentID: String?
    let attachmentKind: String?
    let durationMs: Int?
    let width: Int?
    let height: Int?

    var isLink: Bool { url != nil }
    var isAttachment: Bool { attachmentID != nil }
}

struct DrawerPageCursor: Equatable, Sendable {
    var bucketCursors: [DrawerBucket: String] = [:]
}

struct DrawerPage: Sendable {
    let entries: [DrawerIndexEntry]
    let nextCursor: DrawerPageCursor?
    let hasMore: Bool
}

struct DrawerBackfillStep: Sendable {
    let counts: DrawerCategoryCounts
    let newlyIndexed: Int
    let done: Bool
}

/// Ownership: Encrypted constant-time secondary index for the Per-Chat Smart Media & Link Drawer.
/// Threading: Vault operations execute inside `MessageVault` transactions; async backfill and
/// search helpers yield between 40-message transactions so UI opens never stall.
/// Security: Bucket tokens in SQLite keys are blinded via HMAC-SHA256 using a vault-resident
/// 32-byte random key (`kind = "drawer-hmac-key"`) so SQLite keys never leak link categories.
enum ChatMediaDrawerStore {
    static let indexKind = "drawer-index"
    static let countsKind = "drawer-counts"
    static let hmacKeyKind = "drawer-hmac-key"
    static let hmacKeyID = "v1"
    static let backfillChunkSize = 40
    static let defaultPageSize = 40
    private static let maxSnippetChars = 120

    private static let voicePlaceholderTitles: Set<String> = [
        "Voice message", "Mensaje de voz", "Message vocal", "Sprachnachricht", "Messaggio vocale",
        "Mensagem de voz", "音声メッセージ", "ボイスメッセージ", "음성 메시지", "语音消息", "語音訊息",
        "رسالة صوتية", "Ujumbe wa sauti"
    ]

    // MARK: - HMAC Bucket Blinding & Keys

    static func loadOrCreateHMACKeyInTransaction(_ vault: MessageVault) throws -> SymmetricKey {
        if let existing = try vault.get(hmacKeyKind, hmacKeyID), existing.count == 32 {
            return SymmetricKey(data: existing)
        }
        let created = SymmetricKey(size: .bits256)
        let bytes = created.withUnsafeBytes { Data($0) }
        try vault.put(hmacKeyKind, hmacKeyID, bytes)
        return created
    }

    static func loadHMACKeyInTransaction(_ vault: MessageVault) throws -> SymmetricKey? {
        guard let existing = try vault.get(hmacKeyKind, hmacKeyID), existing.count == 32 else {
            return nil
        }
        return SymmetricKey(data: existing)
    }

    /// Derives an 8-hex-character HMAC-SHA256 bucket token scoped to the conversation so
    /// SQLite index keys never reveal link categories or cross-chat category correlation.
    static func bucketToken(for bucket: DrawerBucket, scopeConv: String, hmacKey: SymmetricKey) -> String {
        let mac = HMAC<SHA256>.authenticationCode(
            for: Data("\(scopeConv)\0\(bucket.rawValue)".utf8),
            using: hmacKey)
        return mac.prefix(4).map { String(format: "%02x", $0) }.joined()
    }

    static func indexKey(
        scopeConv: String,
        bucketToken: String,
        timestampMs: Int64,
        messageID: UUID,
        itemIndex: Int
    ) -> String {
        let ts19 = String(format: "%019lld", max(0, timestampMs))
        let msg = messageID.uuidString.lowercased()
        let idx = String(format: "%02d", max(0, min(99, itemIndex)))
        return "\(scopeConv)/\(bucketToken)/\(ts19)/\(msg)/\(idx)"
    }

    // MARK: - 1-Read Counts

    static func loadCounts(_ vault: MessageVault, ref: ConversationRef) throws -> DrawerCategoryCounts {
        try vault.readTransaction {
            try loadCountsInTransaction(vault, scopeConv: ref.storageKey)
        }
    }

    #if !VIPI_NOTIFICATION_EXTENSION
    static func loadCountsAsync(
        vault: MessageVault,
        ref: ConversationRef,
        vaultWork: VaultWorkRunner
    ) async -> DrawerCategoryCounts {
        let generation = vaultWork.currentGeneration
        let loaded = try? await vaultWork.run(expectedGeneration: generation) { () -> DrawerCategoryCounts in
            guard !vaultWork.isClosed, vaultWork.currentGeneration == generation else { throw CancellationError() }
            return try loadCounts(vault, ref: ref)
        }
        return loaded ?? DrawerCategoryCounts()
    }
    #endif

    static func loadCountsInTransaction(_ vault: MessageVault, scopeConv: String) throws -> DrawerCategoryCounts {
        guard let bytes = try vault.get(countsKind, scopeConv) else {
            return DrawerCategoryCounts()
        }
        guard let decoded = try? JSONDecoder().decode(DrawerCategoryCounts.self, from: bytes),
            decoded.version == 1
        else {
            return DrawerCategoryCounts()
        }
        return decoded
    }

    // MARK: - Live Incremental Indexing (Inside Caller Transaction)

    @discardableResult
    static func indexDirectMessageInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        messageID: UUID,
        text: String,
        createdAt: Int64,
        outgoing: Bool,
        attachments: [AttachmentManifest],
        features: ChatFeatures?
    ) throws -> Int {
        guard features?.reaction == nil else { return 0 }
        let entries = extractEntries(
            messageID: messageID,
            timestampMs: createdAt,
            outgoing: outgoing,
            senderID: outgoing ? vault.account : peer,
            text: text,
            attachments: attachments,
            features: features)
        guard !entries.isEmpty else { return 0 }
        return try writeEntriesInTransaction(
            vault,
            scopeConv: ConversationRef.direct(peer).storageKey,
            entries: entries)
    }

    @discardableResult
    static func indexImportedMessageInTransaction(
        _ vault: MessageVault,
        message: HistoryBackupMessage
    ) throws -> Int {
        guard message.text.range(of: "https://", options: [.caseInsensitive]) != nil else { return 0 }
        let entries = extractEntries(
            messageID: message.id,
            timestampMs: message.createdAt,
            outgoing: message.outgoing,
            senderID: message.outgoing ? vault.account : message.peer,
            text: message.text,
            attachments: [],
            features: nil)
        guard !entries.isEmpty else { return 0 }
        return try writeEntriesInTransaction(
            vault,
            scopeConv: ConversationRef.direct(message.peer).storageKey,
            entries: entries)
    }

    @discardableResult
    static func indexGroupFieldsInTransaction(
        _ vault: MessageVault,
        groupID: UUID,
        messageID: UUID,
        timestampMs: Int64,
        senderID: UUID,
        text: String,
        attachments: [AttachmentManifest] = [],
        features: ChatFeatures?
    ) throws -> Int {
        guard features?.reaction == nil else { return 0 }
        let entries = extractEntries(
            messageID: messageID,
            timestampMs: timestampMs,
            outgoing: senderID == vault.account,
            senderID: senderID,
            text: text,
            attachments: attachments,
            features: features)
        guard !entries.isEmpty else { return 0 }
        return try writeEntriesInTransaction(
            vault,
            scopeConv: ConversationRef.group(groupID).storageKey,
            entries: entries)
    }

    #if !VIPI_NOTIFICATION_EXTENSION
    @discardableResult
    static func indexGroupMessageInTransaction(
        _ vault: MessageVault,
        message: GroupMessage
    ) throws -> Int {
        guard message.features?.reaction == nil,
            message.withheldReason == nil,
            message.delivery != .withheld
        else { return 0 }
        return try indexGroupFieldsInTransaction(
            vault,
            groupID: message.groupID,
            messageID: message.id,
            timestampMs: message.createdAt,
            senderID: message.sender,
            text: message.text,
            attachments: message.attachments ?? [],
            features: message.features)
    }
    #endif

    // MARK: - Pointer Extraction

    private static func makeAttachmentEntry(
        attachment: AttachmentManifest,
        messageID: UUID,
        itemIndex: Int,
        timestampMs: Int64,
        outgoing: Bool,
        senderID: UUID?,
        captionSnippet: String?
    ) -> DrawerIndexEntry {
        switch attachment.kind {
        case .photo:
            return DrawerIndexEntry(
                messageID: messageID, itemIndex: itemIndex, timestampMs: timestampMs, outgoing: outgoing,
                senderID: senderID, bucket: .photos, url: nil, host: nil, serviceLabel: "Photo",
                subtype: nil, title: captionSnippet ?? "Photo", snippet: nil, attachmentID: attachment.id,
                attachmentKind: AttachmentKind.photo.rawValue, durationMs: nil,
                width: attachment.width, height: attachment.height)
        case .video:
            let durationText = formatDuration(ms: attachment.durationMillis)
            return DrawerIndexEntry(
                messageID: messageID, itemIndex: itemIndex, timestampMs: timestampMs, outgoing: outgoing,
                senderID: senderID, bucket: .video, url: nil, host: nil,
                serviceLabel: String(localized: "Video"), subtype: durationText,
                title: captionSnippet ?? Self.videoFallbackTitle(durationText), snippet: nil,
                attachmentID: attachment.id, attachmentKind: AttachmentKind.video.rawValue,
                durationMs: attachment.durationMillis, width: attachment.width, height: attachment.height)
        case .voice:
            let durationText = formatDuration(ms: attachment.durationMillis)
            return DrawerIndexEntry(
                messageID: messageID, itemIndex: itemIndex, timestampMs: timestampMs, outgoing: outgoing,
                senderID: senderID, bucket: .voice, url: nil, host: nil, serviceLabel: "Voice",
                subtype: durationText, title: Self.voiceFallbackTitle(durationText), snippet: nil,
                attachmentID: attachment.id, attachmentKind: AttachmentKind.voice.rawValue,
                durationMs: attachment.durationMillis, width: nil, height: nil)
        case .file:
            let cleanName = ShareTargetCore.sanitizeFilename(attachment.filename, fallback: "attachment.bin")
            let cleanMime = Self.sanitizeDrawerMime(attachment.contentType)
            let sizeText = ByteCountFormatter.string(
                fromByteCount: Int64(max(0, attachment.original.plaintextBytes)),
                countStyle: .file
            )
            let fileSnippet =
                (captionSnippet == cleanName || captionSnippet == attachment.filename) ? nil : captionSnippet
            return DrawerIndexEntry(
                messageID: messageID, itemIndex: itemIndex, timestampMs: timestampMs, outgoing: outgoing,
                senderID: senderID, bucket: .files, url: nil, host: nil, serviceLabel: cleanMime,
                subtype: sizeText, title: cleanName, snippet: fileSnippet, attachmentID: attachment.id,
                attachmentKind: AttachmentKind.file.rawValue, durationMs: nil,
                width: attachment.width, height: attachment.height)
        }
    }

    static func extractEntries(
        messageID: UUID,
        timestampMs: Int64,
        outgoing: Bool,
        senderID: UUID?,
        text: String,
        attachments: [AttachmentManifest],
        features: ChatFeatures?
    ) -> [DrawerIndexEntry] {
        guard features?.reaction == nil else { return [] }
        var entries: [DrawerIndexEntry] = []
        var nextIndex = 0
        let captionSnippet = boundedSnippet(from: text, excludingURL: nil, attachments: attachments)

        for attachment in attachments {
            entries.append(
                makeAttachmentEntry(
                    attachment: attachment,
                    messageID: messageID,
                    itemIndex: nextIndex,
                    timestampMs: timestampMs,
                    outgoing: outgoing,
                    senderID: senderID,
                    captionSnippet: captionSnippet
                )
            )
            nextIndex += 1
        }

        var seenURLs = Set<String>()
        if let preview = features?.link_preview,
            let classified = SmartLinkClassifier.classify(url: preview.url, snapshotTitle: preview.title)
        {
            let dedupe = SmartLinkClassifier.canonicalDedupeKey(classified.url)
            if seenURLs.insert(dedupe).inserted {
                let snippet = boundedSnippet(
                    from: text, excludingURL: classified.url, attachments: [], excludingTitle: classified.title)
                entries.append(
                    DrawerIndexEntry(
                        messageID: messageID,
                        itemIndex: nextIndex,
                        timestampMs: timestampMs,
                        outgoing: outgoing,
                        senderID: senderID,
                        bucket: classified.bucket,
                        url: classified.url,
                        host: classified.host,
                        serviceLabel: classified.serviceLabel,
                        subtype: classified.subtype,
                        title: classified.title,
                        snippet: snippet,
                        attachmentID: nil,
                        attachmentKind: nil,
                        durationMs: nil,
                        width: nil,
                        height: nil))
                nextIndex += 1
            }
        }

        for rawURL in SmartLinkClassifier.extractPublicURLs(from: text) {
            let dedupe = SmartLinkClassifier.canonicalDedupeKey(rawURL)
            guard !seenURLs.contains(dedupe),
                let classified = SmartLinkClassifier.classify(url: rawURL)
            else { continue }
            seenURLs.insert(dedupe)
            let snippet = boundedSnippet(
                from: text, excludingURL: classified.url, attachments: [], excludingTitle: classified.title)
            entries.append(
                DrawerIndexEntry(
                    messageID: messageID,
                    itemIndex: nextIndex,
                    timestampMs: timestampMs,
                    outgoing: outgoing,
                    senderID: senderID,
                    bucket: classified.bucket,
                    url: classified.url,
                    host: classified.host,
                    serviceLabel: classified.serviceLabel,
                    subtype: classified.subtype,
                    title: classified.title,
                    snippet: snippet,
                    attachmentID: nil,
                    attachmentKind: nil,
                    durationMs: nil,
                    width: nil,
                    height: nil))
            nextIndex += 1
        }

        return entries
    }

    private static func writeEntriesInTransaction(
        _ vault: MessageVault,
        scopeConv: String,
        entries: [DrawerIndexEntry]
    ) throws -> Int {
        guard !entries.isEmpty else { return 0 }
        let encoder = JSONEncoder()
        let hmacKey = try loadOrCreateHMACKeyInTransaction(vault)
        var counts = try loadCountsInTransaction(vault, scopeConv: scopeConv)
        var added = 0
        var tokenCache: [DrawerBucket: String] = [:]

        for entry in entries {
            let token: String
            if let cached = tokenCache[entry.bucket] {
                token = cached
            } else {
                let computed = bucketToken(for: entry.bucket, scopeConv: scopeConv, hmacKey: hmacKey)
                tokenCache[entry.bucket] = computed
                token = computed
            }
            let key = indexKey(
                scopeConv: scopeConv,
                bucketToken: token,
                timestampMs: entry.timestampMs,
                messageID: entry.messageID,
                itemIndex: entry.itemIndex)
            let existed = try vault.get(indexKind, key) != nil
            try vault.put(indexKind, key, encoder.encode(entry))
            if !existed {
                counts[entry.bucket] += 1
                added += 1
            }
        }
        if try added > 0 || vault.get(countsKind, scopeConv) == nil {
            try vault.put(countsKind, scopeConv, encoder.encode(counts))
        }
        return added
    }

    // MARK: - Atomic Cleanup

    static func purgeConversationInTransaction(_ vault: MessageVault, ref: ConversationRef) throws {
        let scopeConv = ref.storageKey
        let prefix = scopeConv + "/"
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(indexKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for key in page {
                try vault.remove(indexKind, key)
            }
            if page.count < 100 { break }
            before = page.last
        }
        try vault.remove(countsKind, scopeConv)
    }

    static func purgeDirectInTransaction(_ vault: MessageVault, peer: UUID) throws {
        try purgeConversationInTransaction(vault, ref: .direct(peer))
    }

    static func purgeGroupInTransaction(_ vault: MessageVault, group: UUID) throws {
        try purgeConversationInTransaction(vault, ref: .group(group))
    }

    static func purgeAllInTransaction(_ vault: MessageVault) throws {
        for kind in [indexKind, countsKind, hmacKeyKind] {
            for id in try vault.ids(kind) {
                try vault.remove(kind, id)
            }
        }
    }

    // MARK: - Formatting Helpers

    static func formatDuration(ms: Int?) -> String? {
        guard let ms, ms > 0 else { return nil }
        let totalSeconds = max(1, (ms + 500) / 1000)
        let minutes = totalSeconds / 60
        let seconds = totalSeconds % 60
        return String(format: "%d:%02d", minutes, seconds)
    }

    private static func boundedSnippet(
        from text: String,
        excludingURL: String?,
        attachments: [AttachmentManifest],
        excludingTitle: String? = nil
    ) -> String? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if attachments.count == 1, attachments[0].kind == .voice, voicePlaceholderTitles.contains(trimmed) {
            return nil
        }
        var candidate = trimmed
        if let excludingURL {
            candidate = candidate.replacingOccurrences(of: excludingURL, with: " ")
        }
        candidate = candidate
            .unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) }
            .reduce(into: "") { $0.unicodeScalars.append($1) }
            .split(whereSeparator: { $0.isWhitespace })
            .joined(separator: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !candidate.isEmpty else { return nil }
        if let excludingTitle, candidate.caseInsensitiveCompare(excludingTitle) == .orderedSame {
            return nil
        }
        if candidate.count <= maxSnippetChars { return candidate }
        return String(candidate.prefix(maxSnippetChars - 1)).trimmingCharacters(in: .whitespaces) + "…"
    }

    private static func videoFallbackTitle(_ duration: String?) -> String {
        duration.map { String(localized: "Video · \($0)") } ?? String(localized: "Video")
    }

    private static func voiceFallbackTitle(_ duration: String?) -> String {
        duration.map { String(localized: "Voice · \($0)") } ?? String(localized: "Voice note")
    }

    private static func sanitizeDrawerMime(_ rawContentType: String) -> String {
        let head = rawContentType.split(separator: ";", maxSplits: 1).first.map(String.init) ?? ""
        let cleaned = String(
            head.trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
                .unicodeScalars
                .filter { $0.value >= 0x21 && $0.value <= 0x7E }
        )
        return cleaned.isEmpty ? "application/octet-stream" : cleaned
    }
}
