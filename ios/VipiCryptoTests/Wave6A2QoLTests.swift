import Foundation
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class Wave6A2QoLTests: XCTestCase {
    private final class MockReminderCenter: LocalReminderNotificationCenter, @unchecked Sendable {
        private let lock = NSLock()
        var status: UNAuthorizationStatus = .authorized
        var grantOnRequest = true
        var addedRequests: [UNNotificationRequest] = []
        var removedPendingIDs: [String] = []
        var removedDeliveredIDs: [String] = []

        func authorizationStatus() async -> UNAuthorizationStatus {
            lock.withLock { status }
        }

        func requestAlertAndSoundAuthorization() async throws -> Bool {
            lock.withLock {
                if grantOnRequest { status = .authorized }
                return grantOnRequest
            }
        }

        func add(_ request: UNNotificationRequest) async throws {
            lock.withLock { addedRequests.append(request) }
        }

        func removePendingRequests(withIdentifiers identifiers: [String]) {
            lock.withLock {
                removedPendingIDs.append(contentsOf: identifiers)
                addedRequests.removeAll { identifiers.contains($0.identifier) }
            }
        }

        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {
            lock.withLock { removedDeliveredIDs.append(contentsOf: identifiers) }
        }

        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] {
            lock.withLock {
                addedRequests.map(\.identifier).filter { $0.hasPrefix(prefix) }
            }
        }
    }

    private func makeVault(account: UUID = UUID()) throws -> (vault: MessageVault, root: URL) {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("qol-\(UUID())")
        let vault = try MessageVault(account: account, directory: root)
        return (vault, root)
    }

    private func cleanup(accounts: [UUID], root: URL, vaults: [MessageVault]) {
        for vault in vaults { try? vault.close() }
        try? FileManager.default.removeItem(at: root)
        for id in accounts {
            KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
        }
    }

    private func makePair() throws -> (
        alice: UUID, bob: UUID, root: URL,
        aliceVault: MessageVault, bobVault: MessageVault,
        aliceCore: MessagingCore, bobCore: MessagingCore
    ) {
        let alice = UUID(), bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("tz-\(UUID())")
        let aliceVault = try MessageVault(account: alice, directory: root.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: root.appendingPathComponent("b"))
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let bobKeys = try bobCore.keys.publication(now: now, count: 1)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobKeys.registration_id, identity_key: bobKeys.identity_key,
                signed: bobKeys.signed, one_time: try XCTUnwrap(bobKeys.one_time.first)))
        return (alice, bob, root, aliceVault, bobVault, aliceCore, bobCore)
    }

    // MARK: - PeerTimezoneStore & E2EE Piggyback

    func testPeerTimezoneStoreRoundTripTrustGateOptOutTombstoneAndCleanup() throws {
        let env = try makePair()
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // Default sharing is ON.
        XCTAssertTrue(PeerTimezoneStore.isSharingEnabled(in: env.aliceVault))

        // Hard Trust Gate: untrusted stranger never gets an outbound timezone_hint or inbound storage.
        let stranger = UUID()
        try env.aliceVault.transaction {
            let envelope = ChatEnvelope(
                id: UUID(), sender: stranger, recipient: env.alice, createdAt: now, type: 3,
                ciphertext: Data(repeating: 4, count: 48))
            let stored = StoredChat(envelope: envelope, text: "Stranger", state: "delivered")
            try env.aliceVault.put("incoming", envelope.id.uuidString.lowercased(), JSONEncoder().encode(stored))
            try ConversationHistory.record(
                env.aliceVault, kind: "incoming", id: envelope.id, peer: stranger, createdAt: now, unread: true)
            try env.aliceVault.put(
                "peer-device", stranger.uuidString.lowercased(), Data(UUID().uuidString.lowercased().utf8))
            XCTAssertFalse(try MessageRequests.isTrustedInTransaction(env.aliceVault, peer: stranger))
            let blockedHint = try PeerTimezoneStore.outboundHintIfNeededInTransaction(
                env.aliceVault, peer: stranger, currentTimeZoneID: "Asia/Tokyo", now: now)
            XCTAssertNil(blockedHint)
            let inboundStrangerHint = try PeerTimezoneHint(revision: now, tz: "Asia/Tokyo")
            try PeerTimezoneStore.receiveInTransaction(env.aliceVault, peer: stranger, hint: inboundStrangerHint)
            XCTAssertNil(try PeerTimezoneStore.storedPeerHintInTransaction(env.aliceVault, peer: stranger))
        }

        // Accept Alice on Bob's device so trusted 1:1 round-trip stores Alice's timezone_hint.
        try MessageRequests.accept(env.bobVault, peer: env.alice)

        // First message to trusted Bob attaches timezone_hint and Bob persists it.
        let m1ID = UUID()
        let m1 = try env.aliceCore.queue(id: m1ID, peer: env.bob, text: "Oyasumi", createdAt: now, now: now)
        let m1Stored = try XCTUnwrap(env.aliceCore.journal.outgoing(m1ID))
        XCTAssertNotNil(m1Stored.includedTimezoneHintRevision)
        _ = try env.bobCore.receive(m1, now: now)

        let bobReceived1 = try XCTUnwrap(PeerTimezoneStore.storedPeerHint(in: env.bobVault, peer: env.alice))
        XCTAssertTrue(bobReceived1.isShared)
        XCTAssertEqual(bobReceived1.tz, TimeZone.current.identifier)

        // Confirm m1 accepted -> receipt saved, m2 omits redundant timezone_hint.
        try env.aliceCore.journal.applyStatus(m1ID, state: "accepted")
        let m2ID = UUID()
        let m2 = try env.aliceCore.queue(
            id: m2ID, peer: env.bob, text: "Second", createdAt: now + 1000, now: now + 1000)
        let m2Stored = try XCTUnwrap(env.aliceCore.journal.outgoing(m2ID))
        XCTAssertNil(m2Stored.includedTimezoneHintRevision)
        _ = try env.bobCore.receive(m2, now: now + 1000)

        // Stale lower revision cannot overwrite newer stored timezone.
        try env.bobVault.transaction {
            let stale = try PeerTimezoneHint(revision: bobReceived1.revision, tz: "Pacific/Auckland")
            try PeerTimezoneStore.receiveInTransaction(env.bobVault, peer: env.alice, hint: stale)
        }
        XCTAssertEqual(
            try PeerTimezoneStore.storedPeerHint(in: env.bobVault, peer: env.alice)?.tz,
            TimeZone.current.identifier
        )

        // Opt-out queues revision-bumped `tz: null` tombstone and clears Bob's active hint.
        try PeerTimezoneStore.setSharing(in: env.aliceVault, enabled: false, now: now + 2000)
        XCTAssertFalse(PeerTimezoneStore.isSharingEnabled(in: env.aliceVault))
        let m3ID = UUID()
        let m3 = try env.aliceCore.queue(
            id: m3ID, peer: env.bob, text: "Private now", createdAt: now + 2000, now: now + 2000)
        _ = try env.bobCore.receive(m3, now: now + 2000)

        let tombstone = try XCTUnwrap(PeerTimezoneStore.storedPeerHint(in: env.bobVault, peer: env.alice))
        XCTAssertNil(tombstone.tz)
        XCTAssertGreaterThan(tombstone.revision, bobReceived1.revision)
        XCTAssertNil(PeerTimezoneStore.activePeerHint(in: env.bobVault, peer: env.alice))

        // Delete conversation atomically wipes peer-timezone-hint and sent-timezone-hint.
        _ = try MessageRequests.deleteConversation(env.aliceVault, peer: env.bob)
        _ = try MessageRequests.deleteConversation(env.bobVault, peer: env.alice)
        XCTAssertNil(try PeerTimezoneStore.storedPeerHint(in: env.bobVault, peer: env.alice))
        let remainingSent = try env.aliceVault.transaction {
            try env.aliceVault.ids(PeerTimezoneStore.sentReceiptKind)
        }
        XCTAssertTrue(remainingSent.isEmpty)
    }

    // MARK: - 1:1 Send Quietly (`silent: true`)

    func testSendQuietlySetsSilentWireFlagAndPersistsOnHistoryItem() throws {
        let env = try makePair()
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let history = try ConversationHistory(vault: env.aliceVault)

        let quietID = UUID()
        let quietRouted = try env.aliceCore.queue(
            id: quietID, peer: env.bob, text: "Late night note", createdAt: now, now: now, silent: true)
        XCTAssertTrue(quietRouted.silent)
        let quietJSON = try XCTUnwrap(
            JSONSerialization.jsonObject(with: try quietRouted.sendData()) as? [String: Any]
        )
        XCTAssertEqual(quietJSON["silent"] as? Bool, true)

        let loudID = UUID()
        let loudRouted = try env.aliceCore.queue(
            id: loudID, peer: env.bob, text: "Daytime note", createdAt: now + 1000, now: now + 1000, silent: false)
        XCTAssertFalse(loudRouted.silent)
        let loudJSON = try XCTUnwrap(
            JSONSerialization.jsonObject(with: try loudRouted.sendData()) as? [String: Any]
        )
        XCTAssertNil(loudJSON["silent"])

        let items = try history.messages(peer: env.bob)
        let quietItem = try XCTUnwrap(items.first { $0.id == quietID })
        let loudItem = try XCTUnwrap(items.first { $0.id == loudID })
        XCTAssertTrue(quietItem.silent)
        XCTAssertFalse(loudItem.silent)
    }

    // MARK: - SavedMessageStore & Local MessageReminderScheduler

    func testSavedMessagesAndLocalRemindersSchedulePrivacySafelyAndPurgeOnDelete() async throws {
        let account = UUID(), peer = UUID(), groupID = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(accounts: [account], root: root, vaults: [vault]) }
        let center = MockReminderCenter()

        let msg1 = UUID(), msg2 = UUID(), groupMsg = UUID()
        let directRef = ConversationRef.direct(peer)
        let groupRef = ConversationRef.group(groupID)

        let rec1 = SavedMessageRecord(
            conversationKey: directRef.storageKey,
            messageID: msg1,
            messageTimestampMs: 1_700_000_001_000,
            savedAtMs: 1_700_000_010_000,
            outgoing: false,
            senderID: peer,
            excerpt: "Secret restaurant address 123 Main St"
        )
        let rec2 = SavedMessageRecord(
            conversationKey: directRef.storageKey,
            messageID: msg2,
            messageTimestampMs: 1_700_000_002_000,
            savedAtMs: 1_700_000_020_000,
            outgoing: true,
            senderID: account,
            excerpt: "Flight confirmation ABC123"
        )
        XCTAssertTrue(try SavedMessageStore.toggleSave(vault, record: rec1))
        XCTAssertTrue(try SavedMessageStore.toggleSave(vault, record: rec2))
        XCTAssertTrue(SavedMessageStore.isSaved(vault, ref: directRef, messageID: msg1))

        let loaded = try SavedMessageStore.loadSaved(vault, ref: directRef)
        XCTAssertEqual(loaded.map(\.messageID), [msg2, msg1])

        // Schedule local reminder and verify zero plaintext leaks on lock screen.
        let outcome = try await MessageReminderScheduler.schedule(
            vault: vault,
            ref: directRef,
            messageID: msg1,
            messageTimestampMs: rec1.messageTimestampMs,
            preset: .inOneHour,
            center: center
        )
        guard case .scheduled(let reminderRecord) = outcome else {
            return XCTFail("Expected scheduled reminder")
        }
        let added = try XCTUnwrap(center.addedRequests.first)
        XCTAssertEqual(added.identifier, reminderRecord.notificationIdentifier)
        XCTAssertEqual(added.content.body, MessageReminderScheduler.genericBody)
        XCTAssertFalse(added.content.body.contains("restaurant"))
        XCTAssertFalse(added.content.title.contains("restaurant"))

        // Navigation target parses cleanly back to exact conversation & message.
        let parsed = try XCTUnwrap(MessageReminderScheduler.parseNavigationTarget(from: added.content.userInfo))
        XCTAssertEqual(parsed.account, account)
        XCTAssertEqual(parsed.ref, directRef)
        XCTAssertEqual(parsed.messageID, msg1)
        XCTAssertEqual(parsed.timestampMs, rec1.messageTimestampMs)

        // Delete direct conversation purges saved-message and returns cancelled reminder IDs.
        let deleted = try MessageRequests.deleteConversation(vault, peer: peer)
        XCTAssertTrue(try SavedMessageStore.loadSaved(vault, ref: directRef).isEmpty)
        XCTAssertEqual(deleted.cancelledReminderIDs, [reminderRecord.notificationIdentifier])

        // Group save + reminder purge on group leave.
        let groupRec = SavedMessageRecord(
            conversationKey: groupRef.storageKey,
            messageID: groupMsg,
            messageTimestampMs: 1_700_000_003_000,
            savedAtMs: 1_700_000_030_000,
            outgoing: false,
            senderID: peer,
            excerpt: "Group meetup note"
        )
        try SavedMessageStore.save(vault, record: groupRec)
        let groupOutcome = try await MessageReminderScheduler.schedule(
            vault: vault,
            ref: groupRef,
            messageID: groupMsg,
            messageTimestampMs: groupRec.messageTimestampMs,
            preset: .tomorrow9AM,
            center: center
        )
        guard case .scheduled(let groupReminder) = groupOutcome else {
            return XCTFail("Expected scheduled group reminder")
        }
        let purgedGroupReminders = try vault.transaction {
            try GroupsStore.purgeDerivedIndexesInTransaction(vault, group: groupID)
        }
        XCTAssertEqual(purgedGroupReminders, [groupReminder.notificationIdentifier])
        XCTAssertTrue(try SavedMessageStore.loadSaved(vault, ref: groupRef).isEmpty)
    }

    // MARK: - Offline Visual / OCR / Link / Service ConversationSearch

    func testConversationSearchMatchesPhotoLabelsOCRLinkSnapshotsAndServiceNames() async throws {
        let account = UUID(), peer = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(accounts: [account], root: root, vaults: [vault]) }

        let photoMsgID = UUID()
        let photoAttachID = UUID().uuidString.lowercased()
        let photoManifest = AttachmentManifest(
            version: 1,
            id: photoAttachID,
            kind: .photo,
            key: Data(repeating: 2, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(),
                role: "original",
                plaintextBytes: 12_345,
                ciphertextBytes: 12_373,
                ciphertextSHA256: String(repeating: "a", count: 64)
            ),
            thumbnail: nil,
            filename: "ramen.jpg",
            contentType: "image/jpeg",
            width: 800,
            height: 600,
            durationMillis: nil
        )

        let spotifyMsgID = UUID()
        let mapsMsgID = UUID()

        try vault.transaction {
            func seed(
                id: UUID, text: String, ts: Int64, attachments: [AttachmentManifest] = [], features: ChatFeatures? = nil
            ) throws {
                let env = ChatEnvelope(
                    id: id, sender: peer, recipient: account, createdAt: ts, type: 3,
                    ciphertext: Data(repeating: 5, count: 48))
                let stored = StoredChat(
                    envelope: env, text: text, state: "delivered", attachments: attachments.isEmpty ? nil : attachments,
                    features: features)
                try vault.put("incoming", id.uuidString.lowercased(), JSONEncoder().encode(stored))
                try ConversationHistory.record(vault, kind: "incoming", id: id, peer: peer, createdAt: ts)
            }

            try seed(id: photoMsgID, text: "Dinner pic", ts: 1_700_000_010_000, attachments: [photoManifest])
            try seed(
                id: spotifyMsgID,
                text: "Check this out https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
                ts: 1_700_000_020_000,
                features: ChatFeatures(
                    link_preview: .init(
                        url: "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
                        title: "Midnight City Vibes"
                    )
                )
            )
            try seed(
                id: mapsMsgID,
                text: "Meet at https://maps.google.com/?q=Shinjuku+Station",
                ts: 1_700_000_030_000
            )
        }

        // Seed cached PhotoVisionCache with both object label and OCR text.
        PhotoVisionCache.save(
            PhotoVisionMetadata(
                engine: PhotoVisionMetadata.appleVisionEngine,
                tags: [
                    PhotoVisionTag(
                        id: "obj-1", kind: .object, label: "ramen", score: 92,
                        bbox: PhotoVisionBox(x1: 100, y1: 100, x2: 500, y2: 500)),
                    PhotoVisionTag(
                        id: "ocr-1", kind: .text, label: "ICHIRAN NOODLES", score: 95,
                        bbox: PhotoVisionBox(x1: 50, y1: 50, x2: 400, y2: 140))
                ],
                generatedAtEpochMs: 1_700_000_011_000
            ),
            attachmentID: photoAttachID,
            vault: vault
        )

        // 1. Photo object label search.
        let ramenHits = await ConversationSearch.searchDirect(
            query: "ramen", peer: peer, vault: vault)
        XCTAssertEqual(ramenHits.map(\.id), [photoMsgID])
        XCTAssertEqual(ramenHits.first?.matchSource, .photoLabel)

        // 2. Photo OCR text search (case-insensitive).
        let ocrHits = await ConversationSearch.searchDirect(
            query: "ichiran", peer: peer, vault: vault)
        XCTAssertEqual(ocrHits.map(\.id), [photoMsgID])
        XCTAssertEqual(ocrHits.first?.matchSource, .photoOCR)

        // 3. LinkSnapshot title search.
        let titleHits = await ConversationSearch.searchDirect(
            query: "Midnight City", peer: peer, vault: vault)
        XCTAssertEqual(titleHits.map(\.id), [spotifyMsgID])
        XCTAssertEqual(titleHits.first?.matchSource, .linkTitle)

        // 4. SmartLinkClassifier service name search ("spotify" & "maps").
        let spotifyHits = await ConversationSearch.searchDirect(
            query: "spotify", peer: peer, vault: vault)
        XCTAssertEqual(spotifyHits.map(\.id), [spotifyMsgID])

        let mapsHits = await ConversationSearch.searchDirect(
            query: "maps", peer: peer, vault: vault)
        XCTAssertEqual(mapsHits.map(\.id), [mapsMsgID])
    }

    // MARK: - VoicePlaybackResumeStore & Consecutive Auto-Advance

    func testVoicePlaybackResumeStoreThresholdPersistenceClearAndConsecutiveAutoAdvance() throws {
        let account = UUID(), peer = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(accounts: [account], root: root, vaults: [vault]) }

        // Short voice note (< 15s) is never persisted.
        VoicePlaybackResumeStore.save(
            attachmentID: "voice-short", positionSeconds: 6.0, durationSeconds: 12.0, vault: vault)
        XCTAssertNil(VoicePlaybackResumeStore.load(attachmentID: "voice-short", vault: vault))

        // Long voice note (>= 15s) persists and resumes cleanly.
        VoicePlaybackResumeStore.save(
            attachmentID: "voice-long", positionSeconds: 18.5, durationSeconds: 45.0, vault: vault)
        XCTAssertEqual(
            VoicePlaybackResumeStore.load(attachmentID: "voice-long", vault: vault) ?? 0,
            18.5,
            accuracy: 0.01
        )

        // Saving near completion clears resume state automatically.
        VoicePlaybackResumeStore.save(
            attachmentID: "voice-long", positionSeconds: 44.0, durationSeconds: 45.0, vault: vault)
        XCTAssertNil(VoicePlaybackResumeStore.load(attachmentID: "voice-long", vault: vault))

        // Delete conversation removes persisted voice-resume record for that thread's voice attachments.
        let voiceID = UUID().uuidString.lowercased()
        let voiceMsgID = UUID()
        let voiceManifest = AttachmentManifest(
            version: 1,
            id: voiceID,
            kind: .voice,
            key: Data(repeating: 4, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(),
                role: "original",
                plaintextBytes: 8192,
                ciphertextBytes: 8220,
                ciphertextSHA256: String(repeating: "b", count: 64)
            ),
            thumbnail: nil,
            filename: "voice.m4a",
            contentType: "audio/mp4",
            width: nil,
            height: nil,
            durationMillis: 30_000
        )
        try vault.transaction {
            let env = ChatEnvelope(
                id: voiceMsgID, sender: peer, recipient: account, createdAt: 1_700_000_050_000, type: 3,
                ciphertext: Data(repeating: 6, count: 48))
            let stored = StoredChat(
                envelope: env, text: "Voice message", state: "delivered", attachments: [voiceManifest])
            try vault.put("incoming", voiceMsgID.uuidString.lowercased(), JSONEncoder().encode(stored))
            try ConversationHistory.record(
                vault, kind: "incoming", id: voiceMsgID, peer: peer, createdAt: env.createdAt)
        }
        VoicePlaybackResumeStore.save(
            attachmentID: voiceID, positionSeconds: 12.0, durationSeconds: 30.0, vault: vault)
        XCTAssertNotNil(VoicePlaybackResumeStore.load(attachmentID: voiceID, vault: vault))
        _ = try MessageRequests.deleteConversation(vault, peer: peer)
        XCTAssertNil(VoicePlaybackResumeStore.load(attachmentID: voiceID, vault: vault))

        // Consecutive auto-advance advances only across adjacent voice notes.
        let m1 = UUID(), m2 = UUID(), m3 = UUID(), m4 = UUID()
        let timeline: [VoiceTimelineEntry] = [
            VoiceTimelineEntry(messageID: m1, voiceAttachmentID: "v1"),
            VoiceTimelineEntry(messageID: m2, voiceAttachmentID: "v2"),
            VoiceTimelineEntry(messageID: m3, voiceAttachmentID: nil),
            VoiceTimelineEntry(messageID: m4, voiceAttachmentID: "v4")
        ]
        let nextAfterV1 = VoicePlaybackResumeStore.nextConsecutiveVoiceNote(after: "v1", in: timeline)
        XCTAssertEqual(nextAfterV1?.messageID, m2)
        XCTAssertEqual(nextAfterV1?.attachmentID, "v2")
        XCTAssertNil(VoicePlaybackResumeStore.nextConsecutiveVoiceNote(after: "v2", in: timeline))
        XCTAssertNil(VoicePlaybackResumeStore.nextConsecutiveVoiceNote(after: "v4", in: timeline))
    }
}
