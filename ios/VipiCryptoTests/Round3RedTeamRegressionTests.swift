import CoreGraphics
import CryptoKit
import Foundation
import ImageIO
import LibSignalClient
import UniformTypeIdentifiers
import VipiCore
import WebKit
import XCTest
@testable import Vipi

final class Round3RedTeamRegressionTests: XCTestCase {
    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("\(prefix)-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    private func makeCertificate(
        senderUUID: UUID, identityPub: PublicKey, trustRootPriv: PrivateKey, expiresMs: UInt64
    ) throws -> Data {
        let serverPriv = PrivateKey.generate()
        let serverCert = try ServerCertificate(keyId: 1, publicKey: serverPriv.publicKey, trustRoot: trustRootPriv)
        let senderAddr = try SealedSenderAddress(
            e164: nil, uuidString: senderUUID.uuidString.lowercased(), deviceId: 1)
        let senderCert = try SenderCertificate(
            sender: senderAddr, publicKey: identityPub, expiration: expiresMs,
            signerCertificate: serverCert, signerKey: serverPriv)
        return senderCert.serialize()
    }

    private func establishPair(
        alice: UUID, bob: UUID, aliceCore: MessagingCore, bobCore: MessagingCore, now: Int64
    ) throws {
        let bobPub = try bobCore.keys.publication(now: now)
        let req = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: req,
            response: ClaimedKeys(
                request_id: req, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))
    }

    private func iso(_ ms: Int64) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return formatter.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
    }

    // MARK: - P0 #1: Backup Export Includes "accepted" & "read" Outgoing + Streak Observe

    func testBackupExportIncludesAcceptedAndReadOutgoingAndRestoresOutgoingStreak() throws {
        let account = UUID(), peer = UUID()
        let dir = try makeTempDir("r3-backup")
        addTeardownBlock {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let vault = try MessageVault(account: account, directory: dir.appendingPathComponent("src"))
        defer { try? vault.close() }
        let core = try MessagingCore(vault: vault)
        let journal = core.journal
        let history = try ConversationHistory(vault: vault)
        let now: Int64 = 1_760_100_000_000

        try vault.transaction {
            try vault.put(
                "contact", peer.uuidString.lowercased(),
                JSONEncoder().encode(ChatProfile(id: peer, username: "bob_r3", display_name: "Bob")))
            try vault.put("peer-device", peer.uuidString.lowercased(), Data(UUID().uuidString.lowercased().utf8))
        }
        let acceptedID = UUID(), readID = UUID(), incomingID = UUID()
        _ = try journal.queue(
            id: acceptedID, recipient: peer, text: "Sent accepted msg", createdAt: now, now: now,
            senderDevice: core.device.id
        ) { _ in (4, Data(repeating: 0x11, count: 64)) }
        try journal.applyStatus(acceptedID, state: "accepted")

        _ = try journal.queue(
            id: readID, recipient: peer, text: "Sent read msg", createdAt: now + 1000, now: now + 1000,
            senderDevice: core.device.id
        ) { _ in (4, Data(repeating: 0x22, count: 64)) }
        try vault.transaction {
            try journal.applyStatusInTransaction(readID, state: "accepted")
            _ = try journal.markOutgoingReadInTransaction([readID], from: peer)
        }

        let incomingPayload = try JSONSerialization.data(withJSONObject: [
            "version": 1, "id": incomingID.uuidString.lowercased(),
            "sender": peer.uuidString.lowercased(), "recipient": account.uuidString.lowercased(),
            "sender_device_id": UUID().uuidString.lowercased(), "createdAt": now + 2000, "text": "Reply from Bob"
        ])
        _ = try journal.receive(
            ChatEnvelope(
                id: incomingID, sender: peer, recipient: account, createdAt: now + 2000, type: 2,
                ciphertext: Data(repeating: 0x33, count: 64)),
            now: now + 2000, senderDevice: UUID(),
            decrypt: { _, _ in incomingPayload })

        let page = try history.backupPage(peer: peer, before: nil)
        let exportedIDs = Set(page.messages.map(\.id))
        XCTAssertTrue(exportedIDs.contains(acceptedID), "accepted outgoing message must not be silently dropped")
        XCTAssertTrue(exportedIDs.contains(readID), "read outgoing message must not be silently dropped")
        XCTAssertTrue(exportedIDs.contains(incomingID))

        let backupFile = dir.appendingPathComponent("export.vipihistory")
        try HistoryBackupStore.export(vault: vault, password: "correct horse r3 2026", to: backupFile)
        let verified = try HistoryBackupCodec.inspect(
            url: backupFile, password: "correct horse r3 2026", account: account)
        XCTAssertEqual(verified.messages, 3)

        let restoredVault = try MessageVault(account: account, directory: dir.appendingPathComponent("dst"))
        defer { try? restoredVault.close() }
        let imported = try HistoryBackupStore.merge(
            vault: restoredVault, staged: backupFile, password: "correct horse r3 2026", verified: verified)
        XCTAssertEqual(imported.added, 3)

        let day = now / ConversationStreak.millisecondsPerDay
        let streakCount = try ConversationStreak.count(restoredVault, scope: .direct, id: peer, through: day)
        XCTAssertGreaterThanOrEqual(
            streakCount, 1, "Restoring outgoing + incoming messages must observe outgoing streak")
    }

    // MARK: - P0 #3 + P1 #14 + P2 #17: Sealed Sender Cert Expiry, Monotonic Cache, Blocked Drop, Missing Device, Receipt Binding

    func testSealedSenderAcceptedAtMsClampingAndMonotonicCacheRefresh() throws {
        let alice = UUID(), bob = UUID()
        let dir = try makeTempDir("r3-sealed-cert")
        addTeardownBlock {
            for id in [alice, bob] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]
        var fakeMonoMs: Int64 = 10_000

        let aliceVault = try MessageVault(account: alice, directory: dir.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: dir.appendingPathComponent("b"))
        defer {
            try? aliceVault.close()
            try? bobVault.close()
        }
        let aliceCore = try MessagingCore(
            vault: aliceVault, trustRoots: trustRoots, monoClockMs: { fakeMonoMs })
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)

        let t0: Int64 = 1_760_000_000_000
        let certExpiresMs = UInt64(t0 + 48 * 3_600_000)
        try establishPair(alice: alice, bob: bob, aliceCore: aliceCore, bobCore: bobCore, now: t0)

        let alicePub = try aliceCore.keys.publication(now: t0)
        let aliceCert = try makeCertificate(
            senderUUID: alice, identityPub: PublicKey(alicePub.identity_key), trustRootPriv: trustRootPriv,
            expiresMs: certExpiresMs)
        try aliceCore.keys.saveSenderCertificate(
            aliceCert, expiresMs: certExpiresMs, serverNowMs: t0, fetchedAtWallMs: t0 - 24 * 3_600_000)

        // Still > 12h remaining at t0 + 35h mono
        fakeMonoMs = 10_000 + 35 * 3_600_000
        XCTAssertNotNil(try aliceCore.keys.cachedSenderCertificate(now: t0 - 24 * 3_600_000))

        // At 36h+1ms mono (< 12h remaining), monotonic cache invalidates even if wall clock jumped backward!
        fakeMonoMs = 10_000 + 36 * 3_600_000 + 1
        XCTAssertNil(try aliceCore.keys.cachedSenderCertificate(now: t0 - 24 * 3_600_000))

        // Reset mono to send message while cert valid
        fakeMonoMs = 10_000
        let msgID = UUID()
        let sent = try aliceCore.queue(id: msgID, peer: bob, text: "Offline 60h message", createdAt: t0, now: t0)
        XCTAssertEqual(sent.envelope.type, 4)

        // Deliver 60h later (cert expired vs now, valid vs server accepted_at_ms = t0 + 1000 within 73h)
        let deliveryNow = t0 + 60 * 3_600_000
        let expiredWithoutStamp = RoutedMessage.Received(
            id: msgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: iso(t0), cipher_type: 4, ciphertext: sent.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: nil)
        XCTAssertThrowsError(try bobCore.receiveIncoming(expiredWithoutStamp, account: bob, now: deliveryNow))

        // Out-of-window stamp (> 73h old) clamps back to now and rejects
        let tooOldStamp = RoutedMessage.Received(
            id: msgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: iso(t0), cipher_type: 4, ciphertext: sent.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil,
            accepted_at_ms: deliveryNow - 74 * 3_600_000)
        XCTAssertThrowsError(try bobCore.receiveIncoming(tooOldStamp, account: bob, now: deliveryNow))

        // Valid accepted_at_ms within 73h succeeds!
        let validStamped = RoutedMessage.Received(
            id: msgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: iso(t0), cipher_type: 4, ciphertext: sent.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: t0 + 1000)
        let received = try bobCore.receiveIncoming(validStamped, account: bob, now: deliveryNow)
        XCTAssertEqual(received.chat?.text, "Offline 60h message")

        // Opaque group invite sealed title valid at created_at_ms 5 days earlier (within 8d clamp)
        let opaque = try XCTUnwrap(aliceCore.encryptOpaqueSealed(Data("Group Title Key".utf8), for: bob, now: t0))
        let decrypted = try bobCore.decryptOpaqueSealed(
            opaque, expectedSender: alice, cacheKey: "inv-\(UUID().uuidString)",
            now: t0 + 5 * 86_400_000, stampedAtMs: t0, maxAgeMs: MessagingCore.groupInviteCertMaxAgeMs)
        XCTAssertEqual(String(decoding: decrypted, as: UTF8.self), "Group Title Key")
    }

    func testBlockedSealedSenderDropsWithoutPoisoningIdentityChangeAndDeduplicates() throws {
        let alice = UUID(), bob = UUID()
        let dir = try makeTempDir("r3-blocked-sealed")
        addTeardownBlock {
            for id in [alice, bob] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]
        let now: Int64 = 1_760_000_000_000
        let expiresMs = UInt64(now + 48 * 3_600_000)

        let aliceVault = try MessageVault(account: alice, directory: dir.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: dir.appendingPathComponent("b"))
        defer {
            try? aliceVault.close()
            try? bobVault.close()
        }
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)
        try establishPair(alice: alice, bob: bob, aliceCore: aliceCore, bobCore: bobCore, now: now)
        let alicePub = try aliceCore.keys.publication(now: now)
        let aliceCert = try makeCertificate(
            senderUUID: alice, identityPub: PublicKey(alicePub.identity_key), trustRootPriv: trustRootPriv,
            expiresMs: expiresMs)
        try aliceCore.keys.saveSenderCertificate(aliceCert, expiresMs: expiresMs, serverNowMs: now)

        try bobVault.transaction {
            try bobVault.put("blocked", alice.uuidString.lowercased(), Data([1]))
        }
        let msgID = UUID()
        let sent = try aliceCore.queue(id: msgID, peer: bob, text: "Blocked msg", createdAt: now, now: now)
        let wire = RoutedMessage.Received(
            id: msgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: iso(now), cipher_type: 4, ciphertext: sent.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: now)

        let first = try bobCore.receiveIncoming(wire, account: bob, now: now)
        XCTAssertTrue(first.droppedBlocked)
        XCTAssertNil(first.chat)
        XCTAssertTrue(try bobCore.journal.pendingReceipts().contains(msgID))
        let idChange = try bobVault.readTransaction {
            try bobVault.get("identity-change", alice.uuidString.lowercased())
        }
        XCTAssertNil(idChange)
        XCTAssertNil(try bobVault.readTransaction { try bobVault.get("incoming", msgID.uuidString.lowercased()) })

        // Re-delivery after interrupted ACK deduplicates cleanly via sealed-blocked-handled
        let second = try bobCore.receiveIncoming(wire, account: bob, now: now + 5000)
        XCTAssertTrue(second.droppedBlocked)
    }

    func testSealedSenderRejectsMissingDeviceIDAndCrossPeerDeliveryReceipt() throws {
        let alice = UUID(), bob = UUID(), carol = UUID()
        let dir = try makeTempDir("r3-sealed-binding")
        addTeardownBlock {
            for id in [alice, bob, carol] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]
        let now: Int64 = 1_760_000_000_000
        let expiresMs = UInt64(now + 48 * 3_600_000)

        let aliceVault = try MessageVault(account: alice, directory: dir.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: dir.appendingPathComponent("b"))
        let carolVault = try MessageVault(account: carol, directory: dir.appendingPathComponent("c"))
        defer {
            try? aliceVault.close()
            try? bobVault.close()
            try? carolVault.close()
        }
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)
        let carolCore = try MessagingCore(vault: carolVault, trustRoots: trustRoots)

        try establishPair(alice: alice, bob: bob, aliceCore: aliceCore, bobCore: bobCore, now: now)
        try establishPair(alice: carol, bob: alice, aliceCore: carolCore, bobCore: aliceCore, now: now)
        let alicePub = try aliceCore.keys.publication(now: now)
        let carolPub = try carolCore.keys.publication(now: now)
        try aliceCore.keys.saveSenderCertificate(
            try makeCertificate(
                senderUUID: alice, identityPub: PublicKey(alicePub.identity_key), trustRootPriv: trustRootPriv,
                expiresMs: expiresMs),
            expiresMs: expiresMs, serverNowMs: now)
        try carolCore.keys.saveSenderCertificate(
            try makeCertificate(
                senderUUID: carol, identityPub: PublicKey(carolPub.identity_key), trustRootPriv: trustRootPriv,
                expiresMs: expiresMs),
            expiresMs: expiresMs, serverNowMs: now)

        // 1. Sealed envelope missing sender_device_id must fail closed
        let forgedPayload = try JSONSerialization.data(withJSONObject: [
            "version": 1, "id": UUID().uuidString.lowercased(),
            "sender": carol.uuidString.lowercased(), "recipient": alice.uuidString.lowercased(),
            "createdAt": now, "text": "No device id"
        ])
        let forgedSealed = try XCTUnwrap(carolCore.encryptOpaqueSealed(forgedPayload, for: alice, now: now))
        let forgedWire = RoutedMessage.Received(
            id: UUID(), sender_id: nil, sender_device_id: nil, recipient_device_id: aliceCore.device.id,
            created_at: iso(now), cipher_type: 4, ciphertext: forgedSealed,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: now)
        XCTAssertThrowsError(try aliceCore.receiveIncoming(forgedWire, account: alice, now: now))

        // 2. Carol cannot forge a delivery receipt for Alice's message to Bob
        let msgToBobID = UUID()
        _ = try aliceCore.queue(id: msgToBobID, peer: bob, text: "Private to Bob", createdAt: now, now: now)
        try aliceCore.journal.applyStatus(msgToBobID, state: "accepted")
        let forgedReceipt = try XCTUnwrap(
            carolCore.queueSealedReceipt(ids: [msgToBobID], kind: "delivery", peer: alice, now: now + 1000))
        let receiptWire = RoutedMessage.Received(
            id: forgedReceipt.envelope.id, sender_id: nil, sender_device_id: nil,
            recipient_device_id: aliceCore.device.id, created_at: iso(now + 1000), cipher_type: 4,
            ciphertext: forgedReceipt.envelope.ciphertext, group_id: nil, group_epoch: nil, group_message_id: nil,
            group_kind: nil, accepted_at_ms: now + 1000)
        let outcome = try aliceCore.receiveIncoming(receiptWire, account: alice, now: now + 1000)
        XCTAssertTrue(outcome.isReceipt)
        XCTAssertEqual(try aliceCore.journal.outgoing(msgToBobID)?.state, "accepted")
    }

    // MARK: - P1 #7: AccountDeletion Pre-First-Unlock Recovery

    @MainActor func testAccountDeletionBeforeFirstUnlockDefersWithoutLockout() throws {
        final class BFUStore: DeletionStore {
            var locked = true
            var record: DeletionRecord?
            func load() throws -> DeletionRecord? {
                if locked { throw KeychainError.interactionNotAllowed }
                return record
            }
            func save(_ record: DeletionRecord) throws {
                if locked { throw KeychainError.interactionNotAllowed }
                self.record = record
            }
            func remove() throws { record = nil }
        }
        final class DummyTransport: DeletionTransport {
            func submit(_ record: DeletionRecord) async throws -> DeletionReply {
                DeletionReply(account_id: record.account, status: "deleted")
            }
            func status(_ record: DeletionRecord) async throws -> DeletionReply {
                DeletionReply(account_id: record.account, status: "deleted")
            }
        }
        let store = BFUStore()
        let deletion = AccountDeletion(store: store, service: DummyTransport(), erase: { _ in }, signOut: { _ in })
        XCTAssertTrue(deletion.pendingProtectedDataReload)
        XCTAssertFalse(deletion.loadFailed)
        XCTAssertFalse(deletion.active, "BFU reboot must NOT lock user on Delete your Vipi account screen")
        XCTAssertThrowsError(try deletion.begin(account: UUID(), userID: "user_bfu") {})

        // Unlock device; pending deletion record is discovered cleanly on reloadIfNeeded
        let pendingAccount = UUID()
        store.record = DeletionRecord(
            account: pendingAccount, userID: "user_bfu", secret: "secret123", createdAt: Date())
        store.locked = false
        XCTAssertTrue(deletion.reloadIfNeeded())
        XCTAssertFalse(deletion.pendingProtectedDataReload)
        XCTAssertTrue(deletion.active)
        XCTAssertEqual(deletion.pending?.account, pendingAccount)
    }

    // MARK: - P1 #10: WKContentRuleList Live WebKit Compilation & Fail-Closed

    @MainActor func testWKContentRuleListCompilesLiveAndBlocksHexIPv6AndWebSockets() async throws {
        let patterns = ImmersionBrowserContentRules.urlFilterPatterns
        XCTAssertTrue(patterns.contains("^wss?://localhost[:/?#]"))
        XCTAssertTrue(patterns.contains("^https?://\\[::ffff:"))
        XCTAssertTrue(patterns.contains("^wss?://\\[::ffff:"))
        XCTAssertTrue(patterns.contains("^https?://\\[fe[89ab][0-9a-f]:"))
        XCTAssertTrue(patterns.contains("^wss?://\\[fe[89ab][0-9a-f]:"))

        let store = try XCTUnwrap(WKContentRuleListStore.default())
        let compiled = try await store.compileContentRuleList(
            forIdentifier: "co.fallsoft.vipi.r3-test-\(UUID().uuidString)",
            encodedContentRuleList: ImmersionBrowserContentRules.rulesJSON)
        XCTAssertNotNil(compiled, "Real WebKit DFA compiler must accept every content rule")

        // Verify fail-closed behavior when rule compilation returns nil
        let targetURL = URL(string: "https://example.com")!
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in text }
        )
        defer { immersion.close() }
        let speech = SpeechPlayback()
        defer { speech.close() }
        let model = ImmersionBrowserModel(
            initialURL: targetURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .incremental
        )
        let proxy = ImmersionWebViewProxy()
        let coordinator = ImmersionWKWebView.Coordinator(model: model, proxy: proxy, openExternal: { _ in })
        let webView = WKWebView(frame: .zero, configuration: WKWebViewConfiguration())
        coordinator.attachContentRulesAndLoad(
            webView: webView, initialURL: targetURL, ruleListLoader: { () -> WKContentRuleList? in nil })
        for _ in 0..<20 where !model.loadFailed {
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertTrue(model.loadFailed)
        XCTAssertNil(webView.url)
    }

    // MARK: - P1 #11: Decompression Bomb Rejection

    func testDecompressionBombRejectedInDecodeSafeThumbnailAndCachedThumbnail() async throws {
        // Minimal valid PNG with IHDR declaring 20000 x 20000 pixels (400 MP > 64 MP cap)
        func makeSyntheticPNG(width: UInt32, height: UInt32) -> Data {
            func crc32(_ data: Data) -> UInt32 {
                var crc: UInt32 = 0xFFFF_FFFF
                for byte in data {
                    crc ^= UInt32(byte)
                    for _ in 0..<8 {
                        crc = (crc & 1) != 0 ? (crc >> 1) ^ 0xEDB8_8320 : (crc >> 1)
                    }
                }
                return ~crc
            }
            func chunk(_ type: String, _ payload: Data) -> Data {
                var out = Data()
                var len = UInt32(payload.count).bigEndian
                out.append(Data(bytes: &len, count: 4))
                let typeData = Data(type.utf8)
                out.append(typeData)
                out.append(payload)
                var body = typeData
                body.append(payload)
                var crc = crc32(body).bigEndian
                out.append(Data(bytes: &crc, count: 4))
                return out
            }
            var ihdr = Data()
            var w = width.bigEndian, h = height.bigEndian
            ihdr.append(Data(bytes: &w, count: 4))
            ihdr.append(Data(bytes: &h, count: 4))
            ihdr.append(contentsOf: [8, 2, 0, 0, 0])  // 8-bit RGB
            var png = Data([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A])
            png.append(chunk("IHDR", ihdr))
            png.append(chunk("IEND", Data()))
            return png
        }

        let bombData = makeSyntheticPNG(width: 20_000, height: 20_000)
        let bombSource = try XCTUnwrap(
            CGImageSourceCreateWithData(bombData as CFData, [kCGImageSourceShouldCache: false] as CFDictionary))
        XCTAssertNil(AttachmentRepository.decodeSafeThumbnail(source: bombSource, maxPixelSize: 320))

        // Seal bomb ciphertext into AttachmentRepository and verify cachedThumbnailImage rejects it safely
        let account = UUID()
        let dir = try makeTempDir("r3-bomb")
        let repo = try AttachmentRepository(account: account, directory: dir)
        let bombURL = dir.appendingPathComponent("bomb.png")
        try bombData.write(to: bombURL)
        let key = MediaCryptography.freshKey()
        let attID = UUID().uuidString.lowercased()
        let (part, _) = try await MediaCryptography.shared.seal(
            source: bombURL,
            directory: dir.appendingPathComponent("Attachments/\(account.uuidString.lowercased())"),
            key: key, attachment: attID, role: "original")
        let manifest = AttachmentManifest(
            version: 1, id: attID, kind: .photo, key: key, original: part, thumbnail: nil,
            filename: "bomb.png", contentType: "image/png", width: 100, height: 100, durationMillis: nil)
        let thumb = await repo.cachedThumbnailImage(manifest)
        XCTAssertNil(thumb, "cachedThumbnailImage must reject 400MP decompression bomb before decoding")

        // Real 32x32 image succeeds
        let cs = CGColorSpaceCreateDeviceRGB()
        let ctx = try XCTUnwrap(
            CGContext(
                data: nil, width: 32, height: 32, bitsPerComponent: 8, bytesPerRow: 32 * 4, space: cs,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        ctx.setFillColor(red: 0.2, green: 0.6, blue: 0.8, alpha: 1.0)
        ctx.fill(CGRect(x: 0, y: 0, width: 32, height: 32))
        let cg = try XCTUnwrap(ctx.makeImage())
        let okData = NSMutableData()
        let dest = try XCTUnwrap(CGImageDestinationCreateWithData(okData, UTType.png.identifier as CFString, 1, nil))
        CGImageDestinationAddImage(dest, cg, nil)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        let okSource = try XCTUnwrap(
            CGImageSourceCreateWithData(okData as CFData, [kCGImageSourceShouldCache: false] as CFDictionary))
        XCTAssertNotNil(AttachmentRepository.decodeSafeThumbnail(source: okSource, maxPixelSize: 320))
    }

    // MARK: - P1 #12: 7-Day SPK Rotation Supporting Empty one_time

    func testSevenDaySPKRotationSupportsEmptyOneTimePrekeys() throws {
        let account = UUID()
        let dir = try makeTempDir("r3-spk")
        addTeardownBlock { KeychainStore.delete(account: "messages-" + account.uuidString.lowercased()) }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let core = try MessagingCore(vault: vault)
        let t0: Int64 = 1_760_000_000_000

        XCTAssertFalse(try core.keys.needsSignedPreKeyRotation(now: t0))
        let pub1 = try core.keys.publication(now: t0, count: 20)
        XCTAssertEqual(pub1.one_time.count, 20)
        XCTAssertEqual(pub1.signed.id, 1)
        try core.keys.published(revision: pub1.revision)
        XCTAssertFalse(try core.keys.needsSignedPreKeyRotation(now: t0 + 6 * 86_400_000))

        // At 7 days, SPK is stale and supports count == 0 (one_time: [])
        let t7 = t0 + 7 * 86_400_000 + 1
        XCTAssertTrue(try core.keys.needsSignedPreKeyRotation(now: t7))
        let pub2 = try core.keys.publication(now: t7, count: 0)
        XCTAssertEqual(pub2.signed.id, 2)
        XCTAssertTrue(pub2.one_time.isEmpty)
        try core.keys.published(revision: pub2.revision)
        XCTAssertFalse(try core.keys.needsSignedPreKeyRotation(now: t7 + 1000))
    }

    // MARK: - P2 #15: Complete Local Erasure & Launch Sweep

    @MainActor func testCompleteLocalErasureSweepsInvitationsDefaultsTempAndStoredSession() async throws {
        let account = UUID()
        let userID = "user_r3_erase_\(UUID().uuidString.prefix(8))"
        let dir = try makeTempDir("r3-erase")

        // Preserve any existing live session, NSE grant, invitation ledger, and UserDefaults on device.
        let savedKeychain = ["session", "pending-sign-in", "pending-identity-link"].map {
            ($0, try? KeychainStore.read(account: $0))
        }
        let savedGrant = try? NotificationAccess.grant()
        let savedDefaultsKeys = [
            "onboardingStep", "knownLanguage", "targetLanguage", "immersionMode", "guestMode",
            "full-message-gestures-v1-seen", "voiceNoteCaptionsEnabled", "invitationUsername",
            "pendingNotificationPreviews", NativePronunciationStore.offlineOnlyDefaultsKey,
            AuthenticationManager.ephemeralNextSignInKey
        ]
        let savedDefaults: [(String, Any?)] = savedDefaultsKeys.map { ($0, UserDefaults.standard.object(forKey: $0)) }
        let invFolder = URL.applicationSupportDirectory.appendingPathComponent("Invitation", isDirectory: true)
        let outgoingFile = invFolder.appendingPathComponent("outgoing.json")
        let savedOutgoing = try? Data(contentsOf: outgoingFile)
        defer {
            for (key, data) in savedKeychain {
                if let data { try? KeychainStore.save(data, account: key) } else { KeychainStore.delete(account: key) }
            }
            if let savedGrant {
                try? NotificationAccess.authorize(savedGrant)
            } else {
                try? NotificationAccess.revoke()
            }
            for (key, value) in savedDefaults {
                if let value {
                    UserDefaults.standard.set(value, forKey: key)
                } else {
                    UserDefaults.standard.removeObject(forKey: key)
                }
            }
            if let savedOutgoing {
                try? FileManager.default.createDirectory(at: invFolder, withIntermediateDirectories: true)
                try? savedOutgoing.write(to: outgoingFile)
            }
        }

        // Create Application Support/Invitation/outgoing.json, UserDefaults flag, temp files, Keychain session
        try FileManager.default.createDirectory(at: invFolder, withIntermediateDirectories: true)
        try Data("[]".utf8).write(to: outgoingFile)
        let notifKey = "notifications-enabled-" + account.uuidString.lowercased()
        UserDefaults.standard.set(true, forKey: notifKey)
        let clipTemp = FileManager.default.temporaryDirectory.appendingPathComponent("vipi-clip-\(UUID()).m4a")
        try Data("audio".utf8).write(to: clipTemp)
        try KeychainStore.save(Data("link".utf8), account: "pending-identity-link")

        let record = DeletionRecord(account: account, userID: userID, secret: "s", createdAt: Date())
        try await AccountDeletion.eraseLocal(record)

        XCTAssertFalse(FileManager.default.fileExists(atPath: outgoingFile.path))
        XCTAssertNil(UserDefaults.standard.object(forKey: notifKey))
        XCTAssertFalse(FileManager.default.fileExists(atPath: clipTemp.path))
        XCTAssertNil(try KeychainStore.read(account: "pending-identity-link"))

        // Launch sweep removes Caches/Attachments/<account> and temp files
        let fakeCaches = dir.appendingPathComponent("Caches", isDirectory: true)
        let fakeAcctCache = fakeCaches.appendingPathComponent("Attachments/\(account.uuidString.lowercased())")
        try FileManager.default.createDirectory(at: fakeAcctCache, withIntermediateDirectories: true)
        let verifiedFile = fakeAcctCache.appendingPathComponent("msg.verified.jpg")
        try Data("jpeg".utf8).write(to: verifiedFile)
        let fakeTmp = dir.appendingPathComponent("Tmp", isDirectory: true)
        try FileManager.default.createDirectory(at: fakeTmp, withIntermediateDirectories: true)
        let voiceTmp = fakeTmp.appendingPathComponent("\(UUID().uuidString).m4a")
        try Data("m4a".utf8).write(to: voiceTmp)
        AttachmentRepository.sweepCachesOnLaunch(cachesDirectory: fakeCaches, tempDirectory: fakeTmp)
        XCTAssertFalse(FileManager.default.fileExists(atPath: verifiedFile.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: voiceTmp.path))

        // MediaCryptography.open writes with FileProtectionType.complete
        let clearSrc = dir.appendingPathComponent("clear.bin")
        try Data("secret-attachment".utf8).write(to: clearSrc)
        let key = MediaCryptography.freshKey()
        let attID = UUID().uuidString.lowercased()
        let (part, sealedURL) = try await MediaCryptography.shared.seal(
            source: clearSrc, directory: dir, key: key, attachment: attID, role: "original")
        let openedURL = try await MediaCryptography.shared.open(
            source: sealedURL, destination: dir.appendingPathComponent("opened.bin"), key: key, attachment: attID,
            part: part)
        let attrs = try FileManager.default.attributesOfItem(atPath: openedURL.path)
        XCTAssertEqual(attrs[.protectionKey] as? FileProtectionType, .complete)

        // AuthenticationManager.eraseLocalSession clears stored Keychain session even when in-memory session == nil
        let stored = VipiSession(
            userID: userID, accessToken: "a", refreshToken: "r", authority: .vipiProduction)
        try KeychainStore.save(JSONEncoder().encode(stored), account: "session")
        try KeychainStore.save(Data("p".utf8), account: "pending-identity-link")
        let auth = AuthenticationManager(qualificationKeychainRead: { account in
            account == "session" ? try JSONEncoder().encode(stored) : nil
        })
        // Simulate nil in-memory session by signing out in-memory only via a fresh locked manager
        let lockedAuth = AuthenticationManager(qualificationKeychainRead: { _ in
            throw KeychainError.interactionNotAllowed
        })
        XCTAssertNil(lockedAuth.session)
        lockedAuth.qualificationKeychainRead = { account in
            account == "session" ? try JSONEncoder().encode(stored) : nil
        }
        try lockedAuth.eraseLocalSession(for: userID)
        XCTAssertNil(try KeychainStore.read(account: "session"))
        XCTAssertNil(try KeychainStore.read(account: "pending-identity-link"))
        _ = auth
    }

    // MARK: - P2 #16: BoundedHTTPClient Early Cancel & Streaming Cancel Safety

    private final class SlowStreamURLProtocol: URLProtocol, @unchecked Sendable {
        nonisolated(unsafe) static var stoppedCount = 0
        private var stopFlag = false

        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

        override func startLoading() {
            let response = HTTPURLResponse(
                url: request.url!, statusCode: 200, httpVersion: "HTTP/1.1",
                headerFields: ["Content-Length": "65536"])!
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            let chunk = Data(repeating: 0x41, count: 1024)
            DispatchQueue.global().async { [weak self] in
                for _ in 0..<64 {
                    guard let self, !self.stopFlag else { return }
                    self.client?.urlProtocol(self, didLoad: chunk)
                    Thread.sleep(forTimeInterval: 0.005)
                }
                guard let self, !self.stopFlag else { return }
                self.client?.urlProtocolDidFinishLoading(self)
            }
        }

        override func stopLoading() {
            stopFlag = true
            Self.stoppedCount += 1
        }
    }

    func testBoundedHTTPClientStreamCancellationIsSafeAndCancelsUnderlyingTask() async throws {
        SlowStreamURLProtocol.stoppedCount = 0
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [SlowStreamURLProtocol.self]
        let session = URLSession(configuration: config)
        defer { session.invalidateAndCancel() }

        let dir = try makeTempDir("r3-http-cancel")
        let fileURL = dir.appendingPathComponent("stream.partial")
        XCTAssertTrue(FileManager.default.createFile(atPath: fileURL.path, contents: nil))
        final class LockedFileSink: @unchecked Sendable {
            private let lock = NSLock()
            private let handle: FileHandle
            private var closed = false
            init(handle: FileHandle) { self.handle = handle }
            func write(_ data: Data) throws {
                try lock.withLock {
                    guard !closed else { throw CancellationError() }
                    try handle.write(contentsOf: data)
                }
            }
            func close() {
                lock.withLock {
                    guard !closed else { return }
                    closed = true
                    try? handle.close()
                }
            }
        }
        let sink = LockedFileSink(handle: try FileHandle(forWritingTo: fileURL))

        let request = URLRequest(url: URL(string: "https://example.invalid/blob")!)
        let task = Task {
            defer { sink.close() }
            _ = try await BoundedHTTPClient.stream(
                for: request, using: session, maxBytes: 65_536,
                validateResponse: { _ in true },
                onChunk: { chunk in try sink.write(chunk) })
        }
        try await Task.sleep(for: .milliseconds(25))
        task.cancel()
        do {
            try await task.value
            XCTFail("Expected CancellationError")
        } catch is CancellationError {
            // Expected
        }
        try await Task.sleep(for: .milliseconds(40))
        XCTAssertGreaterThan(SlowStreamURLProtocol.stoppedCount, 0)
    }
}
