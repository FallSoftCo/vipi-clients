import CryptoKit
import Foundation
import VipiCore

extension ChatMediaDrawerStore {
    // MARK: - Constant-Time Pagination

    static func loadPage(
        _ vault: MessageVault,
        ref: ConversationRef,
        bucket: DrawerBucket?,
        after cursor: DrawerPageCursor? = nil,
        limit: Int = defaultPageSize
    ) throws -> DrawerPage {
        let clampedLimit = max(1, min(100, limit))
        return try vault.transaction {
            let scopeConv = ref.storageKey
            guard let hmacKey = try loadHMACKeyInTransaction(vault) else {
                return DrawerPage(entries: [], nextCursor: nil, hasMore: false)
            }
            let decoder = JSONDecoder()

            if let bucket {
                let token = bucketToken(for: bucket, scopeConv: scopeConv, hmacKey: hmacKey)
                let prefix = "\(scopeConv)/\(token)/"
                let ids = try vault.pageIDs(
                    indexKind, prefix: prefix, before: cursor?.bucketCursors[bucket], limit: clampedLimit)
                var items: [DrawerIndexEntry] = []
                items.reserveCapacity(ids.count)
                for id in ids {
                    if let bytes = try vault.get(indexKind, id),
                        let entry = try? decoder.decode(DrawerIndexEntry.self, from: bytes)
                    {
                        items.append(entry)
                    }
                }
                let hasMore = ids.count == clampedLimit
                let next = hasMore ? ids.last.map { DrawerPageCursor(bucketCursors: [bucket: $0]) } : nil
                return DrawerPage(entries: items, nextCursor: next, hasMore: hasMore)
            }

            let counts = try loadCountsInTransaction(vault, scopeConv: scopeConv)
            let buckets = counts.populatedBuckets
            guard !buckets.isEmpty else {
                return DrawerPage(entries: [], nextCursor: nil, hasMore: false)
            }

            var fetchedCount: [DrawerBucket: Int] = [:]
            var candidates: [(key: String, entry: DrawerIndexEntry)] = []
            for b in buckets {
                let token = bucketToken(for: b, scopeConv: scopeConv, hmacKey: hmacKey)
                let prefix = "\(scopeConv)/\(token)/"
                let ids = try vault.pageIDs(
                    indexKind, prefix: prefix, before: cursor?.bucketCursors[b], limit: clampedLimit)
                fetchedCount[b] = ids.count
                for id in ids {
                    if let bytes = try vault.get(indexKind, id),
                        let entry = try? decoder.decode(DrawerIndexEntry.self, from: bytes)
                    {
                        candidates.append((id, entry))
                    }
                }
            }

            candidates.sort { lhs, rhs in
                if lhs.entry.timestampMs != rhs.entry.timestampMs {
                    return lhs.entry.timestampMs > rhs.entry.timestampMs
                }
                let lhsMsg = lhs.entry.messageID.uuidString.lowercased()
                let rhsMsg = rhs.entry.messageID.uuidString.lowercased()
                if lhsMsg != rhsMsg { return lhsMsg > rhsMsg }
                return lhs.entry.itemIndex > rhs.entry.itemIndex
            }

            let emitted = Array(candidates.prefix(clampedLimit))
            var nextCursors = cursor?.bucketCursors ?? [:]
            var emittedCount: [DrawerBucket: Int] = [:]
            for pair in emitted {
                let b = pair.entry.bucket
                emittedCount[b, default: 0] += 1
                nextCursors[b] = pair.key
            }

            let hasMore = buckets.contains { b in
                let fetched = fetchedCount[b] ?? 0
                let used = emittedCount[b] ?? 0
                return used < fetched || fetched == clampedLimit
            }

            return DrawerPage(
                entries: emitted.map(\.entry),
                nextCursor: hasMore ? DrawerPageCursor(bucketCursors: nextCursors) : nil,
                hasMore: hasMore)
        }
    }

    // MARK: - Lazy Newest-First Backfill (40-Message Chunks)

    static func backfillChunk(
        _ vault: MessageVault,
        ref: ConversationRef,
        chunkSize: Int = backfillChunkSize
    ) throws -> DrawerBackfillStep {
        let limit = max(1, min(100, chunkSize))
        switch ref {
        case .direct(let peer):
            return try backfillDirectChunk(vault, peer: peer, limit: limit)
        case .group(let groupID):
            return try backfillGroupChunk(vault, groupID: groupID, limit: limit)
        }
    }

    private static func backfillDirectChunk(
        _ vault: MessageVault,
        peer: UUID,
        limit: Int
    ) throws -> DrawerBackfillStep {
        try vault.transaction {
            let scopeConv = ConversationRef.direct(peer).storageKey
            var counts = try loadCountsInTransaction(vault, scopeConv: scopeConv)
            if counts.backfillDone {
                return DrawerBackfillStep(counts: counts, newlyIndexed: 0, done: true)
            }
            let decoder = JSONDecoder()
            let prefix = peer.uuidString.lowercased() + "/"
            let page = try vault.pageIDs("history", prefix: prefix, before: counts.backfillCursor, limit: limit)
            var newlyIndexed = 0

            for cursor in page {
                guard let refBytes = try vault.get("history", cursor),
                    let ref = try? decoder.decode(ConversationHistory.Reference.self, from: refBytes),
                    let raw = try vault.get(ref.kind, ref.id.uuidString.lowercased())
                else { continue }

                switch ref.kind {
                case "draft":
                    if let draft = try? decoder.decode(DraftChat.self, from: raw) {
                        newlyIndexed += try indexDirectMessageInTransaction(
                            vault, peer: peer, messageID: draft.id, text: draft.text, createdAt: draft.createdAt,
                            outgoing: true, attachments: draft.attachments ?? [], features: draft.features)
                    }
                case "outgoing", "incoming":
                    if let stored = try? decoder.decode(StoredChat.self, from: raw) {
                        let outgoing = ref.kind == "outgoing"
                        newlyIndexed += try indexDirectMessageInTransaction(
                            vault, peer: peer, messageID: stored.envelope.id, text: stored.text,
                            createdAt: stored.envelope.createdAt, outgoing: outgoing,
                            attachments: stored.attachments ?? [], features: stored.features)
                    }
                case "imported":
                    if let imported = try? decoder.decode(HistoryBackupMessage.self, from: raw) {
                        newlyIndexed += try indexImportedMessageInTransaction(vault, message: imported)
                    }
                default:
                    continue
                }
            }

            counts = try loadCountsInTransaction(vault, scopeConv: scopeConv)
            counts.backfillCursor = page.last ?? counts.backfillCursor
            counts.backfillDone = page.count < limit
            try vault.put(countsKind, scopeConv, JSONEncoder().encode(counts))
            return DrawerBackfillStep(counts: counts, newlyIndexed: newlyIndexed, done: counts.backfillDone)
        }
    }

    private static func backfillGroupChunk(
        _ vault: MessageVault,
        groupID: UUID,
        limit: Int
    ) throws -> DrawerBackfillStep {
        let historyReady = try vault.transaction {
            try GroupsStore.isHistoryBackfillDoneInTransaction(vault, group: groupID)
        }
        if !historyReady {
            _ = try GroupsStore.backfillHistoryChunk(vault, group: groupID, chunkSize: limit)
            let counts = try loadCounts(vault, ref: .group(groupID))
            return DrawerBackfillStep(counts: counts, newlyIndexed: 0, done: false)
        }

        return try vault.transaction {
            let scopeConv = ConversationRef.group(groupID).storageKey
            var counts = try loadCountsInTransaction(vault, scopeConv: scopeConv)
            if counts.backfillDone {
                return DrawerBackfillStep(counts: counts, newlyIndexed: 0, done: true)
            }
            let decoder = JSONDecoder()
            let groupKey = groupID.uuidString.lowercased()
            let page = try vault.pageIDs(
                GroupsStore.historyKind, prefix: groupKey + "/", before: counts.backfillCursor, limit: limit)
            var newlyIndexed = 0

            for historyKey in page {
                guard let idBytes = try vault.get(GroupsStore.historyKind, historyKey) else { continue }
                let msgKey = String(decoding: idBytes, as: UTF8.self)
                guard let raw = try vault.get("group-message", groupKey + "/" + msgKey),
                    let message = try? decoder.decode(GroupMessage.self, from: raw)
                else { continue }
                newlyIndexed += try indexGroupMessageInTransaction(vault, message: message)
            }

            counts = try loadCountsInTransaction(vault, scopeConv: scopeConv)
            counts.backfillCursor = page.last ?? counts.backfillCursor
            counts.backfillDone = page.count < limit
            try vault.put(countsKind, scopeConv, JSONEncoder().encode(counts))
            return DrawerBackfillStep(counts: counts, newlyIndexed: newlyIndexed, done: counts.backfillDone)
        }
    }

    /// Runs lazy newest-first backfill in 40-message chunks yielding between vault transactions.
    static func backfillConversation(
        _ vault: MessageVault,
        ref: ConversationRef,
        chunkSize: Int = backfillChunkSize,
        onChunk: (@Sendable (DrawerBackfillStep) async -> Void)? = nil
    ) async throws -> DrawerCategoryCounts {
        while true {
            try Task.checkCancellation()
            let step = try backfillChunk(vault, ref: ref, chunkSize: chunkSize)
            if let onChunk {
                await onChunk(step)
            }
            if step.done {
                return step.counts
            }
            await Task.yield()
        }
    }

    /// Searches drawer entries across paginated chunks yielding between vault transactions.
    /// Matches title, host, service label, subtype, snippet, and cached local voice transcripts.
    static func search(
        _ vault: MessageVault,
        ref: ConversationRef,
        bucket: DrawerBucket?,
        query: String,
        blockedSenders: Set<UUID> = [],
        maxResults: Int = 80
    ) async throws -> [DrawerIndexEntry] {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return [] }
        var results: [DrawerIndexEntry] = []
        var cursor: DrawerPageCursor? = nil

        while results.count < maxResults {
            try Task.checkCancellation()
            let page = try loadPage(vault, ref: ref, bucket: bucket, after: cursor, limit: defaultPageSize)
            for entry in page.entries {
                if let sender = entry.senderID, blockedSenders.contains(sender) { continue }
                let transcriptText: String? =
                    if entry.bucket == .voice, let attachmentID = entry.attachmentID {
                        VoiceTranscriptCache.load(attachmentID: attachmentID, vault: vault)?.fullText
                    } else {
                        nil
                    }
                let photoVisionText: String? =
                    if entry.bucket == .photos, let attachmentID = entry.attachmentID,
                        let meta = PhotoVisionCache.load(attachmentID: attachmentID, vault: vault),
                        !meta.tags.isEmpty
                    {
                        meta.tags.map(\.label).joined(separator: " ")
                    } else {
                        nil
                    }
                let combinedSnippet = [entry.snippet, transcriptText, photoVisionText]
                    .compactMap { $0 }
                    .filter { !$0.isEmpty }
                    .joined(separator: " ")
                if SmartLinkClassifier.matches(
                    query: trimmed,
                    title: entry.title,
                    host: entry.host,
                    serviceLabel: entry.serviceLabel,
                    subtype: entry.subtype,
                    snippet: combinedSnippet.isEmpty ? nil : combinedSnippet)
                {
                    results.append(entry)
                    if results.count >= maxResults { break }
                }
            }
            guard page.hasMore, let next = page.nextCursor else { break }
            cursor = next
            await Task.yield()
        }
        return results
    }

    private struct GroupAttachmentProbe: Decodable {
        let attachments: [AttachmentManifest]?
    }

    /// Resolves a 1:1 or Groups v2 message's `AttachmentManifest` in O(1) by primary key `messageID`.
    static func attachmentManifest(
        _ vault: MessageVault,
        ref: ConversationRef? = nil,
        messageID: UUID,
        attachmentID: String
    ) -> AttachmentManifest? {
        let msgKey = messageID.uuidString.lowercased()
        let decoder = JSONDecoder()
        return try? vault.readTransaction {
            if case .group(let groupID) = ref {
                let rowKey = "\(groupID.uuidString.lowercased())/\(msgKey)"
                if let bytes = try vault.get("group-message", rowKey),
                    let stored = try? decoder.decode(GroupAttachmentProbe.self, from: bytes),
                    let found = stored.attachments?.first(where: { $0.id == attachmentID })
                {
                    return found
                }
            }
            for kind in ["incoming", "outgoing"] {
                if let bytes = try vault.get(kind, msgKey),
                    let stored = try? decoder.decode(StoredChat.self, from: bytes),
                    let found = stored.attachments?.first(where: { $0.id == attachmentID })
                {
                    return found
                }
            }
            if let bytes = try vault.get("draft", msgKey),
                let draft = try? decoder.decode(DraftChat.self, from: bytes),
                let found = draft.attachments?.first(where: { $0.id == attachmentID })
            {
                return found
            }
            return nil
        }
    }
}
