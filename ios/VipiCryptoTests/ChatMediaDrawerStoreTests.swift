import CryptoKit
import Foundation
import VipiCore
import XCTest
@testable import Vipi

final class ChatMediaDrawerStoreTests: XCTestCase {
    private func makeVault(account: UUID = UUID()) throws -> (vault: MessageVault, root: URL) {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let vault = try MessageVault(account: account, directory: root)
        return (vault, root)
    }

    private func cleanup(vault: MessageVault, account: UUID, root: URL) {
        try? vault.close()
        try? FileManager.default.removeItem(at: root)
        KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
    }

    private func makeManifest(kind: AttachmentKind, durationMs: Int? = nil) -> AttachmentManifest {
        let id = UUID().uuidString.lowercased()
        let blobID = UUID().uuidString.lowercased()
        let sha = String(repeating: "a", count: 64)
        let part = MediaPart(
            blobID: blobID, role: "original", plaintextBytes: 1024, ciphertextBytes: 1052, ciphertextSHA256: sha)
        let contentType =
            switch kind {
            case .photo: "image/jpeg"
            case .video: "video/mp4"
            case .voice: "audio/mp4"
            case .file: "application/octet-stream"
            }
        return AttachmentManifest(
            version: 1,
            id: id,
            kind: kind,
            key: Data(repeating: 3, count: 32),
            original: part,
            thumbnail: nil,
            filename: "sample.\(kind.rawValue)",
            contentType: contentType,
            width: kind == .photo || kind == .video ? 1200 : nil,
            height: kind == .photo || kind == .video ? 900 : nil,
            durationMillis: durationMs)
    }

    func testHMACBlindedKeysNeverLeakCategoriesOrCrossChatCorrelation() throws {
        let account = UUID(), peerA = UUID(), peerB = UUID(), groupID = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(vault: vault, account: account, root: root) }

        let now: Int64 = 1_750_000_000_000
        try vault.transaction {
            _ = try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault, peer: peerA, messageID: UUID(),
                text: "Listen https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
                createdAt: now, outgoing: false, attachments: [], features: nil)
            _ = try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault, peer: peerA, messageID: UUID(),
                text: "Watch https://youtu.be/dQw4w9WgXcQ and https://www.reddit.com/r/swift",
                createdAt: now + 1000, outgoing: false, attachments: [], features: nil)
            _ = try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault, peer: peerA, messageID: UUID(),
                text: "Dinner https://maps.apple.com/?q=Tartine and read https://www.nytimes.com/story",
                createdAt: now + 2000, outgoing: true, attachments: [], features: nil)
            _ = try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault, peer: peerA, messageID: UUID(),
                text: "Sunset photo",
                createdAt: now + 3000, outgoing: true,
                attachments: [makeManifest(kind: .photo), makeManifest(kind: .voice, durationMs: 42_000)],
                features: nil)
            _ = try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault, peer: peerB, messageID: UUID(),
                text: "Same music bucket https://open.spotify.com/track/xyz",
                createdAt: now + 4000, outgoing: false, attachments: [], features: nil)
            _ = try ChatMediaDrawerStore.indexGroupMessageInTransaction(
                vault,
                message: GroupMessage(
                    id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peerA,
                    text: "Group track https://open.spotify.com/track/group1", createdAt: now + 5000,
                    delivery: .received))
        }

        let (hmacKeyBytes, rawKeys, payloads) = try vault.transaction { () -> (Data?, [String], [Data]) in
            let keyData = try vault.get(ChatMediaDrawerStore.hmacKeyKind, ChatMediaDrawerStore.hmacKeyID)
            let ids = try vault.ids(ChatMediaDrawerStore.indexKind)
            var values: [Data] = []
            for id in ids {
                if let bytes = try vault.get(ChatMediaDrawerStore.indexKind, id) {
                    values.append(bytes)
                }
            }
            return (keyData, ids, values)
        }

        XCTAssertEqual(hmacKeyBytes?.count, 32)
        XCTAssertEqual(rawKeys.count, 9)

        let forbiddenSubstrings = [
            "music", "video", "social", "places", "articles", "photos", "voice",
            "spotify", "youtu", "reddit", "maps", "nytimes"
        ]
        var peerAMusicToken: String?
        var peerBMusicToken: String?
        var groupMusicToken: String?

        for key in rawKeys {
            let lowered = key.lowercased()
            for forbidden in forbiddenSubstrings {
                XCTAssertFalse(lowered.contains(forbidden), "SQLite key leaked category/domain: \(key)")
            }
            let parts = key.split(separator: "/")
            XCTAssertEqual(parts.count, 5, "Unexpected drawer-index key shape: \(key)")
            XCTAssertEqual(parts[1].count, 8, "Expected 8-hex HMAC bucket token in \(key)")
            XCTAssertEqual(parts[2].count, 19, "Expected 19-digit timestamp in \(key)")
            XCTAssertNotNil(UUID(uuidString: String(parts[3])))
            XCTAssertEqual(parts[4].count, 2, "Expected 2-digit item index in \(key)")

            if parts[0] == ConversationRef.direct(peerB).storageKey {
                peerBMusicToken = String(parts[1])
            } else if parts[0] == ConversationRef.group(groupID).storageKey {
                groupMusicToken = String(parts[1])
            }
        }

        let hmacKey = SymmetricKey(data: try XCTUnwrap(hmacKeyBytes))
        peerAMusicToken = ChatMediaDrawerStore.bucketToken(
            for: .music, scopeConv: ConversationRef.direct(peerA).storageKey, hmacKey: hmacKey)
        XCTAssertNotEqual(peerAMusicToken, peerBMusicToken)
        XCTAssertNotEqual(peerAMusicToken, groupMusicToken)
        XCTAssertNotEqual(peerBMusicToken, groupMusicToken)

        for payload in payloads {
            XCTAssertLessThan(payload.count, 600, "Drawer index record should remain compact pointer-only JSON")
        }
    }

    func testLiveIndexingDirectMessagesIsIdempotentAndOneReadCounts() throws {
        let account = UUID(), peer = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(vault: vault, account: account, root: root) }
        _ = try ConversationHistory(vault: vault)
        let journal = MessageJournal(vault: vault)

        let now: Int64 = 1_750_000_000_000
        let msgID = UUID()
        let spotifyURL = "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT"
        let preview = ChatFeatures.Preview(url: spotifyURL, title: "Never Gonna Give You Up", thumbnail_jpeg: nil)
        let features = ChatFeatures(link_preview: preview)

        // 1. Save outgoing draft -> live-indexed immediately.
        try journal.saveDraft(
            id: msgID, recipient: peer, text: "Check this song \(spotifyURL)",
            createdAt: now, now: now, features: features)
        let countsAfterDraft = try ChatMediaDrawerStore.loadCounts(vault, ref: .direct(peer))
        XCTAssertEqual(countsAfterDraft.music, 1)
        XCTAssertEqual(countsAfterDraft.totalCount, 1)

        // 2. Upgrade draft to outgoing via queue() -> idempotent, must NOT double-count.
        _ = try journal.queue(
            id: msgID, recipient: peer, text: "Check this song \(spotifyURL)",
            createdAt: now, now: now, features: features
        ) { _ in (3, Data(repeating: 1, count: 48)) }
        let countsAfterQueue = try ChatMediaDrawerStore.loadCounts(vault, ref: .direct(peer))
        XCTAssertEqual(countsAfterQueue.music, 1)
        XCTAssertEqual(countsAfterQueue.totalCount, 1)

        // 3. Receive incoming photo + voice + video + reaction via MessageJournal.receiveInTransaction.
        let photo = makeManifest(kind: .photo)
        let voice = makeManifest(kind: .voice, durationMs: 31_000)
        let video = makeManifest(kind: .video, durationMs: 14_000)
        let mediaMsgID = UUID()
        let mediaPayload: [String: Any] = [
            "version": 1,
            "id": mediaMsgID.uuidString.lowercased(),
            "sender": peer.uuidString.lowercased(),
            "recipient": account.uuidString.lowercased(),
            "createdAt": now + 1000,
            "text": "Beach clips https://www.instagram.com/reel/Cx123/",
            "attachments": try JSONSerialization.jsonObject(with: JSONEncoder().encode([photo, voice, video]))
        ]
        let mediaBytes = try JSONSerialization.data(withJSONObject: mediaPayload)
        _ = try journal.receive(
            ChatEnvelope(
                id: mediaMsgID, sender: peer, recipient: account, createdAt: now + 1000,
                type: 3, ciphertext: Data(repeating: 2, count: 48)),
            now: now + 1000
        ) { _, _ in mediaBytes }

        // Reaction message must never be indexed.
        let reactionMsgID = UUID()
        let reactionPayload: [String: Any] = [
            "version": 1,
            "id": reactionMsgID.uuidString.lowercased(),
            "sender": peer.uuidString.lowercased(),
            "recipient": account.uuidString.lowercased(),
            "createdAt": now + 2000,
            "text": "Reaction",
            "chat_features": [
                "version": 1,
                "reaction": [
                    "message_id": msgID.uuidString.lowercased(),
                    "target_sender_id": account.uuidString.lowercased(),
                    "sequence": 1,
                    "emoji": "❤️"
                ]
            ]
        ]
        let reactionBytes = try JSONSerialization.data(withJSONObject: reactionPayload)
        _ = try journal.receive(
            ChatEnvelope(
                id: reactionMsgID, sender: peer, recipient: account, createdAt: now + 2000,
                type: 3, ciphertext: Data(repeating: 4, count: 48)),
            now: now + 2000
        ) { _, _ in reactionBytes }

        // 4. Verify 1-read counts and O(1) attachment manifest lookup.
        let counts = try ChatMediaDrawerStore.loadCounts(vault, ref: .direct(peer))
        XCTAssertEqual(counts.music, 1)
        XCTAssertEqual(counts.photos, 1)
        XCTAssertEqual(counts.voice, 1)
        XCTAssertEqual(counts.video, 2)  // 1 video attachment + 1 Instagram Reel link
        XCTAssertEqual(counts.totalCount, 5)

        let resolvedPhoto = ChatMediaDrawerStore.attachmentManifest(
            vault, messageID: mediaMsgID, attachmentID: photo.id)
        XCTAssertEqual(resolvedPhoto, photo)
        let resolvedVoice = ChatMediaDrawerStore.attachmentManifest(
            vault, messageID: mediaMsgID, attachmentID: voice.id)
        XCTAssertEqual(resolvedVoice, voice)
    }

    func testLazyNewestFirstBackfillIn40MessageChunksAndAllPagination() async throws {
        let account = UUID(), peer = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(vault: vault, account: account, root: root) }
        _ = try ConversationHistory(vault: vault)

        // Seed 95 legacy unindexed messages directly into vault (pre-6A-1 schema).
        let templates = [
            "https://open.spotify.com/track/song",
            "https://youtu.be/vid",
            "https://x.com/swiftlang/status/",
            "https://maps.apple.com/?q=Cafe",
            "https://www.nytimes.com/article/"
        ]
        let baseTs: Int64 = 1_750_000_000_000
        try vault.transaction {
            for i in 0..<95 {
                let id = UUID()
                let ts = baseTs + Int64(i) * 1000
                let url = "\(templates[i % templates.count])\(i)"
                let envelope = ChatEnvelope(
                    id: id, sender: peer, recipient: account, createdAt: ts,
                    type: 3, ciphertext: Data(repeating: 7, count: 48))
                let stored = StoredChat(envelope: envelope, text: "Legacy #\(i) \(url)", state: "delivered")
                let key = id.uuidString.lowercased()
                try vault.put("incoming", key, JSONEncoder().encode(stored))
                try ConversationHistory.record(vault, kind: "incoming", id: id, peer: peer, createdAt: ts)
            }
        }

        let initial = try ChatMediaDrawerStore.loadCounts(vault, ref: .direct(peer))
        XCTAssertEqual(initial.totalCount, 0)
        XCTAssertFalse(initial.backfillDone)

        // Backfill in 40-message chunks: 95 -> 40 + 40 + 15 = 3 chunks.
        let chunk1 = try ChatMediaDrawerStore.backfillChunk(vault, ref: .direct(peer), chunkSize: 40)
        XCTAssertFalse(chunk1.done)
        XCTAssertEqual(chunk1.newlyIndexed, 40)
        XCTAssertEqual(chunk1.counts.totalCount, 40)

        // Verify chunk 1 indexed the NEWEST 40 messages first (indices 94 down to 55).
        let newestAfterChunk1 = try ChatMediaDrawerStore.loadPage(
            vault, ref: .direct(peer), bucket: nil, after: nil, limit: 5)
        XCTAssertEqual(newestAfterChunk1.entries.first?.timestampMs, baseTs + 94 * 1000)

        let chunk2 = try ChatMediaDrawerStore.backfillChunk(vault, ref: .direct(peer), chunkSize: 40)
        XCTAssertFalse(chunk2.done)
        XCTAssertEqual(chunk2.newlyIndexed, 40)
        XCTAssertEqual(chunk2.counts.totalCount, 80)

        let chunk3 = try ChatMediaDrawerStore.backfillChunk(vault, ref: .direct(peer), chunkSize: 40)
        XCTAssertTrue(chunk3.done)
        XCTAssertEqual(chunk3.newlyIndexed, 15)
        XCTAssertEqual(chunk3.counts.totalCount, 95)
        XCTAssertEqual(chunk3.counts.music, 19)
        XCTAssertEqual(chunk3.counts.video, 19)
        XCTAssertEqual(chunk3.counts.social, 19)
        XCTAssertEqual(chunk3.counts.places, 19)
        XCTAssertEqual(chunk3.counts.articles, 19)

        // Subsequent backfill is a zero-work no-op.
        let chunk4 = try ChatMediaDrawerStore.backfillChunk(vault, ref: .direct(peer), chunkSize: 40)
        XCTAssertTrue(chunk4.done)
        XCTAssertEqual(chunk4.newlyIndexed, 0)
        XCTAssertEqual(chunk4.counts.totalCount, 95)

        // Verify k-way "All" pagination returns all 95 items strictly newest-first with zero duplicates.
        var allEntries: [DrawerIndexEntry] = []
        var cursor: DrawerPageCursor? = nil
        var pages = 0
        repeat {
            let page = try ChatMediaDrawerStore.loadPage(
                vault, ref: .direct(peer), bucket: nil, after: cursor, limit: 25)
            allEntries.append(contentsOf: page.entries)
            cursor = page.nextCursor
            pages += 1
            if !page.hasMore { break }
        } while cursor != nil

        XCTAssertEqual(pages, 4)
        XCTAssertEqual(allEntries.count, 95)
        XCTAssertEqual(Set(allEntries.map(\.id)).count, 95)
        let timestamps = allEntries.map(\.timestampMs)
        XCTAssertEqual(timestamps, timestamps.sorted(by: >))
        XCTAssertEqual(timestamps.first, baseTs + 94 * 1000)
        XCTAssertEqual(timestamps.last, baseTs)

        // Verify single-bucket pagination returns all 19 music items newest-first.
        let musicPage1 = try ChatMediaDrawerStore.loadPage(
            vault, ref: .direct(peer), bucket: .music, after: nil, limit: 10)
        XCTAssertEqual(musicPage1.entries.count, 10)
        XCTAssertTrue(musicPage1.hasMore)
        let musicPage2 = try ChatMediaDrawerStore.loadPage(
            vault, ref: .direct(peer), bucket: .music, after: musicPage1.nextCursor, limit: 10)
        XCTAssertEqual(musicPage2.entries.count, 9)
        XCTAssertFalse(musicPage2.hasMore)
        let combinedMusic = musicPage1.entries + musicPage2.entries
        XCTAssertEqual(combinedMusic.map(\.timestampMs), combinedMusic.map(\.timestampMs).sorted(by: >))
    }

    func testGroupHistoryIndexLazyBackfillAndWithheldGating() async throws {
        let account = UUID(), peer = UUID(), groupID = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(vault: vault, account: account, root: root) }
        let store = GroupsStore(vault: vault)

        let baseTs: Int64 = 1_750_000_000_000
        let withheldID = UUID()
        let withheldMessage = GroupMessage(
            id: withheldID, groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Secret link https://open.spotify.com/track/withheld", createdAt: baseTs + 50_000,
            delivery: .withheld, withheldReason: "approval")

        // Seed 48 legacy group messages + 1 withheld + 1 reaction directly into `group-message` (no `group-history`).
        try vault.transaction {
            let groupKey = groupID.uuidString.lowercased()
            for i in 0..<48 {
                let id = UUID()
                let msg = GroupMessage(
                    id: id, groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
                    text: "Group item \(i) https://www.reddit.com/r/swift/comments/\(i)",
                    createdAt: baseTs + Int64(i) * 1000, delivery: .received)
                try vault.put("group-message", groupKey + "/" + id.uuidString.lowercased(), JSONEncoder().encode(msg))
            }
            try vault.put(
                "group-message", groupKey + "/" + withheldID.uuidString.lowercased(),
                JSONEncoder().encode(withheldMessage))
            let reactionID = UUID()
            let reaction = GroupMessage(
                id: reactionID, groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
                text: "Reaction", createdAt: baseTs + 51_000, delivery: .received,
                features: ChatFeatures(
                    reaction: .init(message_id: withheldID, target_sender_id: peer, sequence: 1, emoji: "🔥")))
            try vault.put(
                "group-message", groupKey + "/" + reactionID.uuidString.lowercased(), JSONEncoder().encode(reaction))
        }

        // Backfill group conversation (auto-backfills `group-history` then drawer index in 40-message chunks).
        let finalCounts = try await ChatMediaDrawerStore.backfillConversation(
            vault, ref: .group(groupID), chunkSize: 40)
        XCTAssertTrue(finalCounts.backfillDone)
        XCTAssertEqual(finalCounts.social, 48)
        XCTAssertEqual(finalCounts.music, 0, "Withheld group messages must not be indexed")
        XCTAssertEqual(finalCounts.totalCount, 48)

        // Verify `group-history` pagination is strictly timestamp-ordered newest-first.
        let historyPage = try store.historyPage(group: groupID, before: nil, limit: 10)
        XCTAssertEqual(historyPage.count, 10)
        XCTAssertEqual(historyPage.map(\.createdAt), historyPage.map(\.createdAt).sorted(by: >))
        XCTAssertEqual(historyPage.first?.id, withheldID)

        // Releasing the withheld message live-indexes it once; re-saving does not double-count.
        var released = withheldMessage
        released.delivery = .received
        released.withheldReason = nil
        try store.saveMessage(released)
        try store.saveMessage(released)

        let updatedCounts = try ChatMediaDrawerStore.loadCounts(vault, ref: .group(groupID))
        XCTAssertEqual(updatedCounts.music, 1)
        XCTAssertEqual(updatedCounts.totalCount, 49)
    }

    func testSearchMatchesLinksCachedVoiceTranscriptsAndFiltersBlockedSenders() async throws {
        let account = UUID(), alice = UUID(), blockedPeer = UUID(), groupID = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(vault: vault, account: account, root: root) }

        let voice = makeManifest(kind: .voice, durationMs: 18_000)
        let now: Int64 = 1_750_000_000_000
        try vault.transaction {
            _ = try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault, peer: alice, messageID: UUID(), text: "Voice message",
                createdAt: now, outgoing: false, attachments: [voice], features: nil)
            _ = try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault, peer: alice, messageID: UUID(),
                text: "Check https://www.reddit.com/r/swift/comments/abc",
                createdAt: now + 1000, outgoing: false, attachments: [], features: nil)
            _ = try ChatMediaDrawerStore.indexGroupMessageInTransaction(
                vault,
                message: GroupMessage(
                    id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: alice,
                    text: "Good spot https://maps.apple.com/?q=Tartine", createdAt: now + 2000, delivery: .received))
            _ = try ChatMediaDrawerStore.indexGroupMessageInTransaction(
                vault,
                message: GroupMessage(
                    id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: blockedPeer,
                    text: "Blocked spot https://maps.apple.com/?q=Tartine", createdAt: now + 3000, delivery: .received))
        }

        VoiceTranscriptCache.save(
            VoiceTranscriptMetadata(
                engine: "test", languageCode: "en", localeIdentifier: "en_US",
                audioDurationMs: 18_000, segments: [],
                fullText: "Meet at the botanical garden at noon", generatedAtEpochMs: now),
            attachmentID: voice.id,
            vault: vault)

        let voiceHits = try await ChatMediaDrawerStore.search(
            vault, ref: .direct(alice), bucket: .voice, query: "botanical noon")
        XCTAssertEqual(voiceHits.count, 1)
        XCTAssertEqual(voiceHits.first?.attachmentID, voice.id)

        let socialHits = try await ChatMediaDrawerStore.search(
            vault, ref: .direct(alice), bucket: nil, query: "reddit swift")
        XCTAssertEqual(socialHits.count, 1)
        XCTAssertEqual(socialHits.first?.bucket, .social)

        let groupHits = try await ChatMediaDrawerStore.search(
            vault, ref: .group(groupID), bucket: nil, query: "tartine", blockedSenders: [blockedPeer])
        XCTAssertEqual(groupHits.count, 1)
        XCTAssertEqual(groupHits.first?.senderID, alice)
    }

    func testAtomicCleanupOnDirectDeleteGroupLeaveDeleteAndFullPurge() throws {
        let account = UUID(), peerA = UUID(), peerB = UUID(), groupA = UUID(), groupB = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(vault: vault, account: account, root: root) }
        _ = try ConversationHistory(vault: vault)
        let journal = MessageJournal(vault: vault)
        let groupsStore = GroupsStore(vault: vault)
        let now: Int64 = 1_750_000_000_000

        try journal.saveDraft(
            id: UUID(), recipient: peerA, text: "Song https://open.spotify.com/track/a1",
            createdAt: now, now: now)
        try journal.saveDraft(
            id: UUID(), recipient: peerB, text: "Song https://open.spotify.com/track/b1",
            createdAt: now + 1000, now: now + 1000)

        let groupAMsg = GroupMessage(
            id: UUID(), groupID: groupA, epoch: 1, membershipRevision: 1, sender: peerA,
            text: "Link https://youtu.be/groupA", createdAt: now + 2000, delivery: .received)
        let groupBMsg = GroupMessage(
            id: UUID(), groupID: groupB, epoch: 1, membershipRevision: 1, sender: peerB,
            text: "Link https://youtu.be/groupB", createdAt: now + 3000, delivery: .received)
        try groupsStore.saveMessage(groupAMsg)
        try groupsStore.saveMessage(groupBMsg)

        // 1. Atomic 1:1 deletion removes peerA drawer index + counts while keeping peerB intact.
        _ = try MessageRequests.deleteConversation(vault, peer: peerA)
        XCTAssertEqual(try ChatMediaDrawerStore.loadCounts(vault, ref: .direct(peerA)).totalCount, 0)
        XCTAssertEqual(try ChatMediaDrawerStore.loadPage(vault, ref: .direct(peerA), bucket: nil).entries.count, 0)
        XCTAssertEqual(try ChatMediaDrawerStore.loadCounts(vault, ref: .direct(peerB)).music, 1)

        // 2. Group leave cleanup purges group-history + drawer index/counts while preserving departed messages.
        try vault.transaction {
            try GroupsStore.purgeDerivedIndexesInTransaction(vault, group: groupA)
        }
        XCTAssertEqual(try ChatMediaDrawerStore.loadCounts(vault, ref: .group(groupA)).totalCount, 0)
        XCTAssertEqual(try groupsStore.historyPage(group: groupA).count, 0)
        XCTAssertEqual(try groupsStore.messages(groupA).count, 1)
        XCTAssertEqual(try ChatMediaDrawerStore.loadCounts(vault, ref: .group(groupB)).video, 1)

        // 3. Full group delete purges messages, group-history, and drawer records atomically.
        try vault.transaction {
            try GroupsStore.deleteGroupInTransaction(vault, group: groupB)
        }
        XCTAssertEqual(try groupsStore.messages(groupB).count, 0)
        XCTAssertEqual(try groupsStore.historyPage(group: groupB).count, 0)
        XCTAssertEqual(try ChatMediaDrawerStore.loadCounts(vault, ref: .group(groupB)).totalCount, 0)

        // 4. Full account drawer purge wipes remaining drawer-index, drawer-counts, and drawer-hmac-key.
        try vault.transaction {
            try ChatMediaDrawerStore.purgeAllInTransaction(vault)
        }
        let remaining = try vault.transaction {
            (
                try vault.ids(ChatMediaDrawerStore.indexKind).count,
                try vault.ids(ChatMediaDrawerStore.countsKind).count,
                try vault.ids(ChatMediaDrawerStore.hmacKeyKind).count
            )
        }
        XCTAssertEqual(remaining.0, 0)
        XCTAssertEqual(remaining.1, 0)
        XCTAssertEqual(remaining.2, 0)
    }
}
