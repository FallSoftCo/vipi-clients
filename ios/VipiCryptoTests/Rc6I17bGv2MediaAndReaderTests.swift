import Foundation
import LibSignalClient
import VipiCore
import XCTest
import os
@testable import Vipi

@MainActor
final class Rc6I17bGv2MediaAndReaderTests: XCTestCase {
    private func makeTempRoot(_ name: String) -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("rc6-i17b-\(name)-\(UUID().uuidString)")
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func makeISO8601(_ ms: Int64) -> String {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f.string(from: Date(timeIntervalSince1970: Double(ms) / 1000.0))
    }

    private func makeAttachment(_ kind: AttachmentKind) -> AttachmentManifest {
        let part = MediaPart(
            blobID: UUID().uuidString.lowercased(), role: "original",
            plaintextBytes: 128, ciphertextBytes: 156,
            ciphertextSHA256: String(repeating: "a", count: 64))
        let (filename, contentType, duration): (String, String, Int?) = {
            switch kind {
            case .photo: return ("photo.jpg", "image/jpeg", nil)
            case .voice: return ("voice.m4a", "audio/mp4", 1_500)
            case .video: return ("video.mp4", "video/mp4", 2_500)
            case .file: return ("doc.pdf", "application/pdf", nil)
            }
        }()
        return AttachmentManifest(
            version: 1, id: UUID().uuidString.lowercased(), kind: kind,
            key: Data(repeating: 9, count: 32), original: part, thumbnail: nil,
            filename: filename, contentType: contentType,
            width: kind == .photo ? 640 : nil, height: kind == .photo ? 480 : nil,
            durationMillis: duration)
    }

    // MARK: - 1. GV2 misleading .identityChanged throw on missing/nil-device resync target

    func testResyncMemberMissingOrNilDeviceReportsMembershipChangedNotIdentityChanged() async throws {
        let root = makeTempRoot("resync-error")
        defer { try? FileManager.default.removeItem(at: root) }

        let alice = UUID()
        let bob = UUID()
        let charlie = UUID()
        let groupID = UUID()
        let vault = try MessageVault(account: alice, directory: root.appendingPathComponent("a"))
        defer { try? vault.close() }
        let core = try MessagingCore(vault: vault)
        let store = GroupsStore(vault: vault)

        let aliceMember = GroupMember(
            user_id: alice, display_name: "Alice", username: "alice", role: .owner,
            joined_epoch: 1, device_id: core.device.id)
        let bobNoDevice = GroupMember(
            user_id: bob, display_name: "Bob", username: "bob", role: .member,
            joined_epoch: 1, device_id: nil)

        let activeSnapshot = GroupSnapshot(
            id: groupID, title: "Parity Room", epoch: 2, state: "active",
            members: [aliceMember, bobNoDevice], invitations: [],
            protocol_version: 2, member_count: 2, max_members: 250)
        try store.save(activeSnapshot)

        let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, _ in
            if method == "GET", path == "/v1/groups/\(groupID.uuidString.lowercased())" {
                return try JSONEncoder().encode(activeSnapshot)
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }

        let session = try GroupsSession(
            account: alice,
            api: GroupsAPI(transport: transport, device: core.device),
            store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { session.close() }

        let expectedNotice = GroupsSession.explanation(GroupsFailure.membershipChanged)
        let misleadingNotice = GroupsSession.explanation(GroupsFailure.identityChanged)
        XCTAssertNotEqual(expectedNotice, misleadingNotice)

        // GV2: target present with nil device_id
        let v2NilDevice = await session.resyncMemberV2(group: groupID, target: bob)
        XCTAssertFalse(v2NilDevice)
        XCTAssertEqual(session.notice, expectedNotice)
        XCTAssertNotEqual(session.notice, misleadingNotice)

        // GV2: target absent from roster
        session.notice = nil
        let v2Missing = await session.resyncMemberV2(group: groupID, target: charlie)
        XCTAssertFalse(v2Missing)
        XCTAssertEqual(session.notice, expectedNotice)
        XCTAssertNotEqual(session.notice, misleadingNotice)

        // Legacy v1: target present with nil device_id (separate group ID to avoid invalid v2->v1 downgrade).
        let v1GroupID = UUID()
        let v1Snapshot = GroupSnapshot(
            id: v1GroupID, title: "Legacy Room", epoch: 2, state: "active",
            members: [aliceMember, bobNoDevice], invitations: [],
            protocol_version: 1, member_count: 2, max_members: 25)
        transport.handler = { method, path, _, _ in
            if method == "GET", path == "/v1/groups/\(v1GroupID.uuidString.lowercased())" {
                return try JSONEncoder().encode(v1Snapshot)
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        try store.save(v1Snapshot)
        try session.reloadSavedGroups()
        try vault.transaction {
            let approved = GroupApprovedRoster(
                group_id: v1GroupID, revision: 2,
                members: [.init(user_id: alice, role: .owner), .init(user_id: bob, role: .member)])
            let bytes = try JSONEncoder().encode(approved)
            try vault.put("group-approved", v1GroupID.uuidString.lowercased(), bytes)
        }
        session.notice = nil
        let v1NilDevice = await session.sendResyncToMember(group: v1GroupID, target: bob)
        XCTAssertFalse(v1NilDevice)
        XCTAssertEqual(session.notice, expectedNotice)
        XCTAssertNotEqual(session.notice, misleadingNotice)
    }

    // MARK: - 2. Bounded quarantined-message safeSeq holdback, TTL/blocked pruning & lag unpin

    func testMinUnresolvedBroadcastSeqHoldbackPruningAndLagUnpin() throws {
        let root = makeTempRoot("min-unresolved")
        defer { try? FileManager.default.removeItem(at: root) }

        let account = UUID()
        let groupID = UUID()
        let activeSender = UUID()
        let blockedSender = UUID()
        let skippedSender = UUID()
        let vault = try MessageVault(account: account, directory: root)
        defer { try? vault.close() }
        let core = try MessagingCore(vault: vault)
        let sk = GroupsV2SenderKeys(vault: vault, core: core)

        XCTAssertEqual(GroupsV2SenderKeys.maxQuarantinedPerGroup, 128)
        XCTAssertEqual(GroupsV2SenderKeys.maxMessageCursorHoldbackLag, 500)

        let now: Int64 = 1_765_670_400_000
        let stale = now - GroupsV2SenderKeys.quarantineTTLMs - 5_000
        func seed(_ seq: Int, sender: UUID, kind: String = "message", at: Int64) throws -> UUID {
            let msgID = UUID()
            try sk.quarantineBroadcast(
                GroupV2QuarantinedBroadcast(
                    group_id: groupID, seq: seq, message_id: msgID, sender_id: sender,
                    sender_device_id: UUID(), epoch: 1, kind: kind, cipher_type: 7,
                    ciphertext: Data([1, 2, 3, 4]), attachment_ids: [], silent: kind == "control",
                    created_at: makeISO8601(at), expires_at: makeISO8601(now + 86_400_000),
                    quarantined_at_ms: at))
            return msgID
        }

        _ = try seed(2, sender: activeSender, at: stale)
        _ = try seed(3, sender: blockedSender, at: now)
        _ = try seed(4, sender: skippedSender, at: now)
        let activeMsgID = try seed(10, sender: activeSender, at: now)

        try vault.transaction {
            let skip = GroupSKDMSkipState(
                device_id: UUID(), reason: .skippedBlocked, attempts: 1, next_retry_at_ms: now + 60_000)
            try vault.put(
                GroupsV2SenderKeys.skipBackoffKind,
                "\(groupID.uuidString.lowercased())/\(skippedSender.uuidString.lowercased())",
                JSONEncoder().encode(skip))
        }

        // At lag 500 (510 - 10 == 500), seq 10 still holds back cursor; expired/blocked/skipped are ignored.
        XCTAssertEqual(
            try sk.minUnresolvedBroadcastSeq(
                groupID: groupID, nowMs: now, blockedPeers: [blockedSender], highestObservedSeq: 510),
            10)

        // At lag 501 (511 - 10 > 500), seq 10 stops holding back cursor while remaining for SKDM replay.
        XCTAssertNil(
            try sk.minUnresolvedBroadcastSeq(
                groupID: groupID, nowMs: now, blockedPeers: [blockedSender], highestObservedSeq: 511))
        XCTAssertTrue(
            try sk.quarantinedBroadcasts(groupID: groupID).contains(where: { $0.message_id == activeMsgID }))

        // Pruning removes expired (2), blocked (3), and skippedBlocked (4), keeping active (10).
        let pruned = try sk.pruneExpiredOrBlockedMessageQuarantine(
            groupID: groupID, blockedPeers: [blockedSender], nowMs: now)
        XCTAssertEqual(pruned, 3)
        XCTAssertEqual(try sk.quarantinedBroadcasts(groupID: groupID).map(\.message_id), [activeMsgID])

        // Control rows always hold back cursor regardless of >500 lag and beat higher message seq.
        _ = try seed(15, sender: activeSender, kind: "control", at: now)
        XCTAssertEqual(
            try sk.minUnresolvedBroadcastSeq(
                groupID: groupID, nowMs: now, blockedPeers: [], highestObservedSeq: 1_000),
            15)
    }

    // MARK: - 3. Terminal poison eviction + NSE over-cap control preservation

    func testProcessBroadcastPageEvictsTerminalPoisonRowsAndRetainsMissingKey() throws {
        let root = makeTempRoot("poison-evict")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        let charlie = try GroupsV2HardwareTests.HardwarePeer(label: "charlie", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            charlie.cleanup()
            try? FileManager.default.removeItem(at: root)
        }

        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let bobPub = try bob.core.keys.publication(now: now, count: 2)
        let reqID = UUID()
        _ = try alice.core.keys.establish(
            peer: bob.account, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bob.account, device_id: bob.deviceID, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))

        let groupID = UUID()
        let wrongGroupID = UUID()
        let snap = GroupSnapshot(
            id: groupID, title: "Poison Room", epoch: 1, state: "active",
            members: [
                alice.member(role: .owner),
                bob.member(role: .member),
                charlie.member(role: .member)
            ],
            invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
        let v2Roster = GroupsV2Roster(
            groupID: groupID.uuidString.lowercased(), epoch: 1, revision: 1,
            members: [
                GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member),
                GroupsV2Member(userID: charlie.account.uuidString.lowercased(), role: .member)
            ])
        let seedPacket = BootstrapRosterPacket(
            groupID: v2Roster.canonicalGroupID, epoch: 1, revision: 1, keyGeneration: 1,
            maxMembers: 250, rosterHash: GroupsV2RosterHash.compute(roster: v2Roster),
            members: v2Roster.members)
        try bob.vault.transaction {
            _ = try bob.membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: alice.account, serverGroup: snap)
        }
        try bob.store.save(snap)

        // Distribute Alice's Sender Key to Bob so Alice's broadcasts actually decrypt.
        let ensured = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        let sealed = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 1, skdm: ensured.skdm, keyGeneration: ensured.meta.key_generation,
            recipients: [bob.member()])
        let skdmIncoming = GroupIncoming(
            id: sealed.envelopes[0].id, sender_id: alice.account, sender_device_id: alice.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now),
            cipher_type: sealed.envelopes[0].cipher_type, ciphertext: sealed.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 1, group_message_id: sealed.envelopes[0].id,
            group_kind: "skdm")
        let bobWorker = GroupsV2CryptoWorker(
            account: bob.account, deviceID: bob.deviceID, store: bob.store,
            membership: bob.membership, senderKeys: bob.senderKeys)
        _ = try bobWorker.receiveIncomingSKDM(skdmIncoming, group: snap, blockedSnapshot: [], nowMs: now)

        // 1. Corrupt short ciphertext (invalidCiphertext)
        let corruptID = UUID()
        let corruptItem = GroupBroadcastItem(
            seq: 1, message_id: corruptID, sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 1, kind: "message", cipher_type: 7, ciphertext: Data([0xFF, 0x00, 0x01]),
            attachment_ids: [], silent: false, created_at: makeISO8601(now),
            expires_at: makeISO8601(now + 86_400_000))

        // 2. Wrong distribution ID (distributionMismatch)
        _ = try alice.senderKeys.ensureLocalDistributionMessage(groupID: wrongGroupID, nowMs: now)
        let wrongGroupEnc = try alice.senderKeys.encryptBroadcast(
            Data("wrong-group".utf8), groupID: wrongGroupID, nowMs: now)
        let mismatchID = UUID()
        let mismatchItem = GroupBroadcastItem(
            seq: 2, message_id: mismatchID, sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 1, kind: "message", cipher_type: 7, ciphertext: wrongGroupEnc.ciphertext,
            attachment_ids: [], silent: false, created_at: makeISO8601(now),
            expires_at: makeISO8601(now + 86_400_000))

        // 3. Valid ciphertext carrying malformed control JSON (terminal invalidMessage in final catch)
        let badControlEnc = try alice.senderKeys.encryptBroadcast(
            Data("not-json-control".utf8), groupID: groupID, nowMs: now)
        let badControlID = UUID()
        let badControlItem = GroupBroadcastItem(
            seq: 3, message_id: badControlID, sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 1, kind: "control", cipher_type: 7, ciphertext: badControlEnc.ciphertext,
            attachment_ids: [], silent: true, created_at: makeISO8601(now),
            expires_at: makeISO8601(now + 86_400_000))

        // 4. Valid ciphertext from Charlie whose Sender Key Bob lacks (missingSenderKey -> MUST stay)
        _ = try charlie.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        let missingKeyEnc = try charlie.senderKeys.encryptBroadcast(
            Data("need-skdm".utf8), groupID: groupID, nowMs: now)
        let missingKeyID = UUID()
        let missingKeyItem = GroupBroadcastItem(
            seq: 4, message_id: missingKeyID, sender_id: charlie.account, sender_device_id: charlie.deviceID,
            epoch: 1, kind: "message", cipher_type: 7, ciphertext: missingKeyEnc.ciphertext,
            attachment_ids: [], silent: false, created_at: makeISO8601(now),
            expires_at: makeISO8601(now + 86_400_000))

        // Pre-seed all 4 in quarantine so processBroadcastPage must evict 1..3 and retain 4.
        for item in [corruptItem, mismatchItem, badControlItem, missingKeyItem] {
            try bob.senderKeys.quarantineBroadcast(
                GroupV2QuarantinedBroadcast(
                    group_id: groupID, seq: item.seq, message_id: item.message_id, sender_id: item.sender_id,
                    sender_device_id: item.sender_device_id, epoch: item.epoch, kind: item.kind,
                    cipher_type: item.cipher_type, ciphertext: item.ciphertext,
                    attachment_ids: item.attachment_ids, silent: item.silent,
                    created_at: item.created_at, expires_at: item.expires_at, quarantined_at_ms: now))
        }

        _ = try bobWorker.processBroadcastPage(
            items: [corruptItem, mismatchItem, badControlItem, missingKeyItem],
            group: snap, blockedSnapshot: [], nowMs: now)

        let remainingIDs = Set(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).map(\.message_id))
        XCTAssertFalse(remainingIDs.contains(corruptID), "invalidCiphertext poison row must be evicted")
        XCTAssertFalse(remainingIDs.contains(mismatchID), "distributionMismatch poison row must be evicted")
        XCTAssertFalse(remainingIDs.contains(badControlID), "terminal invalid control JSON must be evicted")
        XCTAssertTrue(remainingIDs.contains(missingKeyID), "missingSenderKey row must remain for SKDM replay")
    }

    func testNotificationEnvelopeOverCapEvictionPreservesControlRows() throws {
        let root = makeTempRoot("nse-cap")
        defer { try? FileManager.default.removeItem(at: root) }

        let account = UUID()
        let groupID = UUID()
        let sender = UUID()
        let device = UUID()
        let vault = try MessageVault(account: account, directory: root)
        defer { try? vault.close() }

        XCTAssertEqual(NotificationGroupV2Envelope.maxQuarantinedPerGroup, 128)
        let now: Int64 = 1_765_670_400_000

        func makeItem(seq: Int, kind: String) -> NotificationGroupV2Envelope.Item {
            NotificationGroupV2Envelope.Item(
                id: UUID(), message_id: UUID(), seq: seq, epoch: 1, kind: kind,
                sender_id: sender, sender_device_id: device, sender_display_name: "Alice",
                cipher_type: 7, ciphertext: Data([1, 2, 3]), attachment_ids: [],
                created_at: makeISO8601(now), created_at_ms: now,
                expires_at: makeISO8601(now + 86_400_000), silent: kind == "control")
        }

        let controlItem = makeItem(seq: 2, kind: "control")
        let oldestMessage = makeItem(seq: 3, kind: "message")
        var messageItems: [NotificationGroupV2Envelope.Item] = [oldestMessage]
        for seq in 4...129 {
            messageItems.append(makeItem(seq: seq, kind: "message"))
        }
        let overflowMessage = makeItem(seq: 130, kind: "message")

        try vault.transaction {
            try NotificationGroupV2Envelope.quarantineInTransaction(
                vault, groupID: groupID, item: controlItem, nowMs: now)
            for item in messageItems {
                try NotificationGroupV2Envelope.quarantineInTransaction(
                    vault, groupID: groupID, item: item, nowMs: now)
            }
            try NotificationGroupV2Envelope.quarantineInTransaction(
                vault, groupID: groupID, item: overflowMessage, nowMs: now)
        }

        let groupPrefix = groupID.uuidString.lowercased() + "/"
        let keys = try vault.readTransaction {
            var all: [String] = []
            var cursor: String? = nil
            while true {
                let page = try vault.pageIDs("group-sk-quarantine", prefix: groupPrefix, before: cursor, limit: 100)
                if page.isEmpty { break }
                all.append(contentsOf: page)
                if page.count < 100 { break }
                cursor = page.last
            }
            return all
        }
        XCTAssertEqual(keys.count, NotificationGroupV2Envelope.maxQuarantinedPerGroup)
        XCTAssertTrue(keys.contains(where: { $0.hasSuffix(controlItem.message_id.uuidString.lowercased()) }))
        XCTAssertFalse(keys.contains(where: { $0.hasSuffix(oldestMessage.message_id.uuidString.lowercased()) }))
        XCTAssertTrue(keys.contains(where: { $0.hasSuffix(overflowMessage.message_id.uuidString.lowercased()) }))
    }

    // MARK: - 4. Media-only synthetic placeholder skip (preserving plain text & real captions)

    func testMediaOnlyPlaceholderSkipsLocalizedPlaceholdersAndPreservesPlainText() {
        let peer = UUID()
        let groupID = UUID()
        let voice = makeAttachment(.voice)
        let photo = makeAttachment(.photo)
        let video = makeAttachment(.video)

        func chatItem(_ text: String, attachments: [AttachmentManifest]) -> ChatItem {
            ChatItem(
                id: UUID(), peer: peer, text: text, createdAt: 1, outgoing: false,
                state: "received", cursor: "1", attachments: attachments)
        }

        func groupMessage(_ text: String, attachments: [AttachmentManifest]?) -> GroupMessage {
            GroupMessage(
                id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
                text: text, createdAt: 1, delivery: .received, attachments: attachments)
        }

        for title in ["Voice message", "Mensaje de voz", "音声メッセージ"] {
            XCTAssertTrue(chatItem(title, attachments: [voice]).hasMediaOnlyPlaceholder)
            XCTAssertTrue(groupMessage(title, attachments: [voice]).hasMediaOnlyPlaceholder)
        }
        for title in ["Photo", "Foto", "Fotografia", "Bild", "写真", "صورة", "Picha"] {
            XCTAssertTrue(chatItem(title, attachments: [photo]).hasPhotoOnlyPlaceholder)
            XCTAssertTrue(chatItem(title, attachments: [photo]).hasMediaOnlyPlaceholder)
            XCTAssertTrue(groupMessage(title, attachments: [photo]).hasMediaOnlyPlaceholder)
        }
        for title in ["Video", "Vídeo", "Vidéo", "ビデオ", "동영상", "视频", "影片", "فيديو"] {
            XCTAssertTrue(chatItem(title, attachments: [video]).hasVideoOnlyPlaceholder)
            XCTAssertTrue(chatItem(title, attachments: [video]).hasMediaOnlyPlaceholder)
            XCTAssertTrue(groupMessage(title, attachments: [video]).hasMediaOnlyPlaceholder)
        }

        // Plain text literally saying "Photo"/"Video"/"Voice message" with NO attachment MUST NOT be skipped.
        for literal in ["Photo", "Video", "Voice message", "Foto"] {
            XCTAssertFalse(chatItem(literal, attachments: []).hasMediaOnlyPlaceholder)
            XCTAssertFalse(groupMessage(literal, attachments: nil).hasMediaOnlyPlaceholder)
            XCTAssertFalse(groupMessage(literal, attachments: []).hasMediaOnlyPlaceholder)
        }

        // Real captions and mismatched attachment kinds MUST NOT be skipped.
        XCTAssertFalse(chatItem("Photo from Kyoto", attachments: [photo]).hasMediaOnlyPlaceholder)
        XCTAssertFalse(groupMessage("Photo from Kyoto", attachments: [photo]).hasMediaOnlyPlaceholder)
        XCTAssertFalse(chatItem("Photo", attachments: [voice]).hasMediaOnlyPlaceholder)
    }

    // MARK: - 5. Reader Mode per-paragraph language detection & routing

    func testReaderModeLanguageRoutingSkipsForeignAndTargetParagraphs() async throws {
        XCTAssertEqual(
            ImmersionBrowserModel.resolveReaderLanguageRoute(
                detectedLanguage: "es", knownLanguage: "en", targetLanguage: "es"),
            .preserveOriginal)
        XCTAssertEqual(
            ImmersionBrowserModel.resolveReaderLanguageRoute(
                detectedLanguage: "ru", knownLanguage: "en", targetLanguage: "es"),
            .translate(TranslationPair(source: "ru", target: "es")))
        XCTAssertEqual(
            ImmersionBrowserModel.resolveReaderLanguageRoute(
                detectedLanguage: nil, knownLanguage: "en", targetLanguage: "es"),
            .translate(TranslationPair(source: "en", target: "es")))

        let recordedCalls = OSAllocatedUnfairLock<[(pair: TranslationPair, text: String)]>(initialState: [])
        let immersion = ConversationImmersion(
            modelStatus: { pair in
                pair == TranslationPair(source: "en", target: "es") ? .installed : .downloadable
            },
            fullTranslationTimeout: .seconds(5),
            nativeTranslation: { text, pair in
                recordedCalls.withLock { $0.append((pair, text)) }
                return "ES(\(text))"
            })
        let speech = SpeechPlayback()
        defer { speech.close() }
        let sampleURL = URL(string: "https://example.org/mixed")!
        let model = ImmersionBrowserModel(
            initialURL: sampleURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .fullMessages)
        defer { model.teardown() }

        var outbound: [String] = []
        model.handlePageFinished(url: sampleURL, title: "Mixed", canGoBack: false) { outbound.append($0) }
        let requestID = try XCTUnwrap(
            (JSONSerialization.jsonObject(with: Data(outbound[1].utf8)) as? [String: Any])?["requestId"] as? String)

        let englishText = "Morning walks along the river bring quiet moments before the city wakes up."
        let russianText = "Привет, это тестовый абзац на русском языке для проверки определения языка."
        let arabicText = "مرحبا، هذه فقرة تجريبية باللغة العربية للتحقق من اكتشاف اللغة في وضع القراءة."
        let spanishText = "Este párrafo ya está escrito completamente en español y no debe traducirse."
        let shortEnglish = "Learn more"

        let article = BrowserReaderArticle(
            requestId: requestID,
            title: "Morning Walks in Kyoto",
            byline: "",
            siteName: "Example",
            url: sampleURL.absoluteString,
            isReaderable: true,
            paragraphs: [
                BrowserReaderParagraph(id: "en_1", kind: .paragraph, text: englishText),
                BrowserReaderParagraph(id: "ru_1", kind: .paragraph, text: russianText),
                BrowserReaderParagraph(id: "ar_1", kind: .paragraph, text: arabicText),
                BrowserReaderParagraph(id: "es_1", kind: .paragraph, text: spanishText),
                BrowserReaderParagraph(id: "short_1", kind: .paragraph, text: shortEnglish)
            ])
        model.handleInbound(.readerArticle(article)) { outbound.append($0) }

        let deadline = Date().addingTimeInterval(5)
        while (model.readerTask != nil || model.readerParagraphTranslations["short_1"] == nil) && Date() < deadline {
            try await Task.sleep(for: .milliseconds(25))
        }

        XCTAssertEqual(model.readerTranslatedTitle, "ES(Morning Walks in Kyoto)")
        XCTAssertEqual(model.readerParagraphTranslations["en_1"], "ES(\(englishText))")
        XCTAssertEqual(model.readerParagraphTranslations["short_1"], "ES(\(shortEnglish))")
        XCTAssertNil(model.readerParagraphTranslations["ru_1"], "Russian paragraph must stay untouched")
        XCTAssertNil(model.readerParagraphTranslations["ar_1"], "Arabic paragraph must stay untouched")
        XCTAssertNil(model.readerParagraphTranslations["es_1"], "Spanish target paragraph must stay untouched")

        let calls = recordedCalls.withLock { $0 }
        XCTAssertTrue(calls.allSatisfy { $0.pair == TranslationPair(source: "en", target: "es") })
        XCTAssertFalse(calls.contains(where: { $0.text == russianText }))
        XCTAssertFalse(calls.contains(where: { $0.text == arabicText }))
        XCTAssertFalse(calls.contains(where: { $0.text == spanishText }))
        XCTAssertTrue(model.readerTextCache.keys.allSatisfy { $0.hasPrefix("en|es|") })
    }

    // MARK: - 6. Round 2: Immersion loaders & history exclude media-only placeholders

    func testImmersionLoadersAndHistoryFilterMediaOnlyPlaceholders() throws {
        let root = makeTempRoot("r2-immersion-filter")
        defer { try? FileManager.default.removeItem(at: root) }

        let account = UUID()
        let peer = UUID()
        let groupID = UUID()
        let vault = try MessageVault(account: account, directory: root)
        defer {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let core = try MessagingCore(vault: vault)
        let transport = GroupsV2HardwareTests.LocalV2RelayTransport { _, _, _, _ in
            throw ServiceFailure(status: 404, code: "not_found")
        }
        let chat = try ChatSession(api: transport, userID: account.uuidString.lowercased())
        chat.vault = vault
        chat.core = core
        chat.history = try ConversationHistory(vault: vault)
        chat.profile = ChatProfile(id: account, username: "r2user", display_name: "R2 User")
        chat.ready = true
        defer { try? chat.close() }

        let photo = makeAttachment(.photo)
        let video = makeAttachment(.video)
        let voice = makeAttachment(.voice)

        let photoPlaceholderID = UUID()
        let videoPlaceholderID = UUID()
        let voicePlaceholderID = UUID()
        let draftPhotoID = UUID()
        let literalPhotoID = UUID()
        let captionedPhotoID = UUID()

        try vault.transaction {
            func putIncoming(_ id: UUID, text: String, attachments: [AttachmentManifest]?, createdAt: Int64) throws {
                let stored = StoredChat(
                    envelope: ChatEnvelope(
                        id: id, sender: peer, recipient: account, createdAt: createdAt, type: 3, ciphertext: Data([1])),
                    text: text, state: "delivered", attachments: attachments)
                try vault.put("incoming", id.uuidString.lowercased(), JSONEncoder().encode(stored))
            }
            try putIncoming(photoPlaceholderID, text: "Photo", attachments: [photo], createdAt: 1)
            try putIncoming(videoPlaceholderID, text: "Video", attachments: [video], createdAt: 2)
            try putIncoming(voicePlaceholderID, text: "Voice message", attachments: [voice], createdAt: 3)
            try putIncoming(literalPhotoID, text: "Photo", attachments: nil, createdAt: 4)
            try putIncoming(captionedPhotoID, text: "Photo from Kyoto", attachments: [photo], createdAt: 5)
            let draft = DraftChat(
                id: draftPhotoID, recipient: peer, text: "Foto", createdAt: 6, attachments: [photo])
            try vault.put("draft", draftPhotoID.uuidString.lowercased(), JSONEncoder().encode(draft))
        }

        var arrivals: [UUID: ChatMessageArrival] = [:]
        let observerID = chat.observeNewMessages { event in
            if let uid = UUID(uuidString: event.id) { arrivals[uid] = event }
        }
        defer { chat.removeMessageObserver(observerID) }

        for (id, text) in [
            (photoPlaceholderID, "Photo"),
            (videoPlaceholderID, "Video"),
            (voicePlaceholderID, "Voice message"),
            (draftPhotoID, "Foto"),
            (literalPhotoID, "Photo"),
            (captionedPhotoID, "Photo from Kyoto")
        ] {
            chat.messageCommitted(ChatMessageArrival(id: id.uuidString, text: text, peer: peer))
        }

        XCTAssertNil(arrivals[photoPlaceholderID]?.load())
        XCTAssertNil(arrivals[videoPlaceholderID]?.load())
        XCTAssertNil(arrivals[voicePlaceholderID]?.load())
        XCTAssertNil(arrivals[draftPhotoID]?.load())
        XCTAssertEqual(arrivals[literalPhotoID]?.load(), "Photo")
        XCTAssertEqual(arrivals[captionedPhotoID]?.load(), "Photo from Kyoto")

        // Group loaders: messageOriginal and historyForImmersion
        let store = GroupsStore(vault: vault)
        let aliceMember = GroupMember(
            user_id: account, display_name: "Alice", username: "alice", role: .owner,
            joined_epoch: 1, device_id: core.device.id)
        let snap = GroupSnapshot(
            id: groupID, title: "Media Group", epoch: 1, state: "active",
            members: [aliceMember], invitations: [], protocol_version: 2, member_count: 1, max_members: 250)
        try store.save(snap)

        let gPhoto = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Photo", createdAt: 10, delivery: .received, attachments: [photo])
        let gVideo = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Video", createdAt: 20, delivery: .received, attachments: [video])
        let gVoice = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Voice message", createdAt: 30, delivery: .received, attachments: [voice])
        let gLiteral = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Photo", createdAt: 40, delivery: .received, attachments: nil)
        let gCaptioned = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Photo from Kyoto", createdAt: 50, delivery: .received, attachments: [photo])
        for msg in [gPhoto, gVideo, gVoice, gLiteral, gCaptioned] {
            try store.saveMessage(msg)
        }

        let groups = try GroupsSession(
            account: account,
            api: GroupsAPI(transport: transport, device: core.device),
            store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { groups.close() }

        XCTAssertNil(groups.messageOriginal(gPhoto.id, group: groupID))
        XCTAssertNil(groups.messageOriginal(gVideo.id, group: groupID))
        XCTAssertNil(groups.messageOriginal(gVoice.id, group: groupID))
        XCTAssertEqual(groups.messageOriginal(gLiteral.id, group: groupID), "Photo")
        XCTAssertEqual(groups.messageOriginal(gCaptioned.id, group: groupID), "Photo from Kyoto")

        let historyIDs = Set(groups.historyForImmersion().map(\.id))
        XCTAssertFalse(historyIDs.contains(gPhoto.id))
        XCTAssertFalse(historyIDs.contains(gVideo.id))
        XCTAssertFalse(historyIDs.contains(gVoice.id))
        XCTAssertTrue(historyIDs.contains(gLiteral.id))
        XCTAssertTrue(historyIDs.contains(gCaptioned.id))
    }
}
