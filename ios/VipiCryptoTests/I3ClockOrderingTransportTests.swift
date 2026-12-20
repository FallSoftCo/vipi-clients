import Foundation
import LibSignalClient
import VipiCore
import XCTest
@testable import Vipi

final class I3ClockOrderingTransportTests: XCTestCase {
    private static let trustedCertURL = URL(string: "https://api.mambovipi.app/v1/sender-certificate")!
    private static let trustedBaseURL = URL(string: "https://api.mambovipi.app")!

    private func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("\(label)-\(UUID().uuidString)")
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
        let fmt = ISO8601DateFormatter()
        fmt.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return fmt.string(from: Date(timeIntervalSince1970: Double(ms) / 1_000.0))
    }

    private func httpDate(_ ms: Int64) -> String {
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = TimeZone(secondsFromGMT: 0)
        fmt.dateFormat = "EEE, dd MMM yyyy HH:mm:ss zzz"
        return fmt.string(from: Date(timeIntervalSince1970: Double(ms) / 1_000.0))
    }

    // MARK: - 1. ServerClock Monotonic Anchoring & Strict Acceptance Rules

    func testServerClockRejectsUntrustedSkewedCachedRedirectedAndInvalidatesOnWallJump() {
        let clock = ServerClock()
        let baseWall: Int64 = 1_760_000_000_000
        let baseMono: Int64 = 50_000

        // Reject RTT > 10s
        clock.recordAuthenticatedSample(
            serverNowMs: baseWall + 900_000, rttMs: 10_001, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            localWallMs: baseWall, monoMs: baseMono)
        XCTAssertEqual(clock.offsetMs(localWallMs: baseWall, monoMs: baseMono), 0)

        // Reject negative RTT
        clock.recordAuthenticatedSample(
            serverNowMs: baseWall + 900_000, rttMs: -1, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            localWallMs: baseWall, monoMs: baseMono)
        XCTAssertEqual(clock.offsetMs(localWallMs: baseWall, monoMs: baseMono), 0)

        // Reject non-2xx statuses
        for status in [301, 302, 400, 401, 429, 500, 503] {
            clock.recordAuthenticatedSample(
                serverNowMs: baseWall + 900_000, rttMs: 100, fromExplicitEndpoint: true,
                responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL, statusCode: status,
                localWallMs: baseWall, monoMs: baseMono)
        }
        XCTAssertEqual(clock.offsetMs(localWallMs: baseWall, monoMs: baseMono), 0)

        // Reject non-TLS http scheme, wrong host, and cross-host mismatch
        clock.recordAuthenticatedSample(
            serverNowMs: baseWall + 900_000, rttMs: 100, fromExplicitEndpoint: true,
            responseURL: URL(string: "http://api.mambovipi.app/v1/sender-certificate")!,
            expectedBaseURL: URL(string: "http://api.mambovipi.app")!,
            localWallMs: baseWall, monoMs: baseMono)
        clock.recordAuthenticatedSample(
            serverNowMs: baseWall + 900_000, rttMs: 100, fromExplicitEndpoint: true,
            responseURL: URL(string: "https://cdn.example/v1/sender-certificate")!,
            expectedBaseURL: URL(string: "https://cdn.example")!,
            localWallMs: baseWall, monoMs: baseMono)
        clock.recordAuthenticatedSample(
            serverNowMs: baseWall + 900_000, rttMs: 100, fromExplicitEndpoint: true,
            responseURL: URL(string: "https://evil.example/v1/sender-certificate")!,
            expectedBaseURL: Self.trustedBaseURL,
            localWallMs: baseWall, monoMs: baseMono)
        XCTAssertEqual(clock.offsetMs(localWallMs: baseWall, monoMs: baseMono), 0)

        // Reject redirected or cached responses
        clock.recordAuthenticatedSample(
            serverNowMs: baseWall + 900_000, rttMs: 100, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            wasRedirected: true, localWallMs: baseWall, monoMs: baseMono)
        clock.recordAuthenticatedSample(
            serverNowMs: baseWall + 900_000, rttMs: 100, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            servedFromCache: true, localWallMs: baseWall, monoMs: baseMono)
        XCTAssertEqual(clock.offsetMs(localWallMs: baseWall, monoMs: baseMono), 0)

        // Reject malformed, comma-joined, decimal, signed, or positive Age headers (fail closed)
        for badAge in ["120", "120, 0", "120.5", "", "-0", "+0", "abc"] {
            let agedResp = HTTPURLResponse(
                url: Self.trustedCertURL, statusCode: 200, httpVersion: "HTTP/1.1",
                headerFields: ["Date": httpDate(baseWall + 900_000), "Age": badAge])!
            clock.recordHTTPResponse(
                agedResp, expectedBaseURL: Self.trustedBaseURL, rttMs: 100,
                localWallMs: baseWall, monoMs: baseMono)
            XCTAssertEqual(clock.offsetMs(localWallMs: baseWall, monoMs: baseMono), 0, "Age '\(badAge)' must fail")
        }

        // Reject port mismatch (:8443 vs implicit :443) and implausible serverNowMs bounds
        clock.recordAuthenticatedSample(
            serverNowMs: baseWall + 900_000, rttMs: 100, fromExplicitEndpoint: true,
            responseURL: URL(string: "https://api.mambovipi.app:8443/v1/sender-certificate")!,
            expectedBaseURL: Self.trustedBaseURL,
            localWallMs: baseWall, monoMs: baseMono)
        for implausible: Int64 in [1, 1_699_999_999_999, 4_102_444_800_001] {
            clock.recordAuthenticatedSample(
                serverNowMs: implausible, rttMs: 100, fromExplicitEndpoint: true,
                responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
                localWallMs: baseWall, monoMs: baseMono)
        }
        XCTAssertEqual(clock.offsetMs(localWallMs: baseWall, monoMs: baseMono), 0)

        // Strict Age: "0" is accepted when other checks pass
        let zeroAgeResp = HTTPURLResponse(
            url: Self.trustedCertURL, statusCode: 200, httpVersion: "HTTP/1.1",
            headerFields: ["Date": httpDate(baseWall + 900_000), "Age": "0"])!
        clock.recordHTTPResponse(
            zeroAgeResp, expectedBaseURL: Self.trustedBaseURL, rttMs: 100,
            localWallMs: baseWall, monoMs: baseMono)
        XCTAssertNotEqual(clock.offsetMs(localWallMs: baseWall, monoMs: baseMono), 0)
        clock.reset()

        // Accept valid explicit sample (+15m skewed device clock) with RTT midpoint
        clock.recordAuthenticatedSample(
            serverNowMs: baseWall + 900_000, rttMs: 400, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            localWallMs: baseWall, monoMs: baseMono)
        XCTAssertEqual(
            clock.effectiveServerNowMs(localWallMs: baseWall + 5_000, monoMs: baseMono + 5_000),
            baseWall + 905_200)
        XCTAssertEqual(clock.offsetMs(localWallMs: baseWall + 5_000, monoMs: baseMono + 5_000), 900_200)

        // HTTP Date fallback ignored within 10-min explicit preference window
        let dateResp = HTTPURLResponse(
            url: Self.trustedCertURL, statusCode: 200, httpVersion: "HTTP/1.1",
            headerFields: ["Date": httpDate(baseWall + 100_000)])!
        clock.recordHTTPResponse(
            dateResp, expectedBaseURL: Self.trustedBaseURL, rttMs: 100,
            localWallMs: baseWall + 60_000, monoMs: baseMono + 60_000)
        XCTAssertEqual(
            clock.effectiveServerNowMs(localWallMs: baseWall + 60_000, monoMs: baseMono + 60_000),
            baseWall + 960_200)

        // Wall-clock jump (> 30s relative to monotonic uptime) immediately invalidates anchor
        let jumpedWall = baseWall + 120_000
        XCTAssertEqual(clock.effectiveServerNowMs(localWallMs: jumpedWall, monoMs: baseMono + 60_000), jumpedWall)
        XCTAssertEqual(clock.offsetMs(localWallMs: jumpedWall, monoMs: baseMono + 60_000), 0)

        // After invalidation, HTTP Date fallback is accepted
        clock.recordHTTPResponse(
            dateResp, expectedBaseURL: Self.trustedBaseURL, rttMs: 200,
            localWallMs: jumpedWall, monoMs: baseMono + 60_000)
        XCTAssertEqual(
            clock.effectiveServerNowMs(localWallMs: jumpedWall, monoMs: baseMono + 60_000),
            Int64((Double(baseWall + 100_000) / 1_000.0).rounded() * 1_000.0) + 100)

        // Monotonic regression invalidates anchor
        XCTAssertEqual(clock.effectiveServerNowMs(localWallMs: jumpedWall, monoMs: baseMono), jumpedWall)
        XCTAssertEqual(clock.offsetMs(localWallMs: jumpedWall, monoMs: baseMono), 0)

        // Reset clears anchor completely
        clock.recordAuthenticatedSample(
            serverNowMs: baseWall + 900_000, rttMs: 0, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            localWallMs: baseWall, monoMs: baseMono)
        clock.reset()
        XCTAssertEqual(clock.offsetMs(localWallMs: baseWall, monoMs: baseMono), 0)
    }

    // MARK: - 2. Negative Offset Never Extends Expired Sealed-Sender Cert Validity

    func testNegativeOffsetNeverExtendsExpiredSealedSenderCertOrCachedCert() throws {
        let alice = UUID(), bob = UUID()
        let dir = try makeTempDir("i3-cert-expiry")
        addTeardownBlock {
            for id in [alice, bob] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let trustRootPriv = PrivateKey.generate()
        let aliceVault = try MessageVault(account: alice, directory: dir.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: dir.appendingPathComponent("b"))
        defer {
            try? aliceVault.close()
            try? bobVault.close()
        }
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: [trustRootPriv.publicKey])
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: [trustRootPriv.publicKey])
        let realServerNow: Int64 = 1_760_000_000_000
        let fastDeviceWall: Int64 = realServerNow + 25 * 3_600_000  // device clock is +25h ahead
        // Expired 1h ago per wall clock, still 24h remaining per server.
        let certExpiresMs = UInt64(realServerNow + 24 * 3_600_000)

        try establishPair(alice: alice, bob: bob, aliceCore: aliceCore, bobCore: bobCore, now: realServerNow)
        let alicePub = try aliceCore.keys.publication(now: realServerNow)
        let aliceCert = try makeCertificate(
            senderUUID: alice, identityPub: PublicKey(alicePub.identity_key), trustRootPriv: trustRootPriv,
            expiresMs: certExpiresMs)
        // Save with serverNowMs == nil so cache relies on wallRemaining check
        try aliceCore.keys.saveSenderCertificate(
            aliceCert, expiresMs: certExpiresMs, serverNowMs: nil, fetchedAtWallMs: realServerNow)

        let clock = ServerClock()
        clock.recordAuthenticatedSample(
            serverNowMs: realServerNow, rttMs: 0, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            localWallMs: fastDeviceWall, monoMs: 100_000)
        let effectiveNow = clock.effectiveServerNowMs(localWallMs: fastDeviceWall, monoMs: 100_000)
        let certCheckNow = clock.sealedCertCheckNowMs(localWallMs: fastDeviceWall, monoMs: 100_000)
        XCTAssertEqual(effectiveNow, realServerNow)
        XCTAssertEqual(certCheckNow, fastDeviceWall, "Negative offset must never shrink certCheckNow below wallNow")

        // Cached cert must be considered expired when checked with certCheckNow (both nil and non-nil server_now_ms)
        XCTAssertNil(try aliceCore.keys.cachedSenderCertificate(now: certCheckNow))

        // Re-save cert with stale server_now_ms != nil (24h > 12h refresh threshold):
        // wallRemaining is STILL negative (-1h) at certCheckNow, so cache MUST return nil!
        try aliceCore.keys.saveSenderCertificate(
            aliceCert, expiresMs: certExpiresMs, serverNowMs: realServerNow, fetchedAtWallMs: realServerNow)
        XCTAssertNil(
            try aliceCore.keys.cachedSenderCertificate(now: certCheckNow),
            "Stale server_now_ms must never mask wall-clock expiry")
        // Valid at realServerNow (> 12h remaining) to seal the envelope
        let msgID = UUID()
        let sent = try aliceCore.queue(
            id: msgID, peer: bob, text: "Cert expiry guard", createdAt: realServerNow, now: realServerNow)
        XCTAssertEqual(sent.envelope.type, 4)

        let received = RoutedMessage.Received(
            id: msgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: iso(realServerNow), cipher_type: 4, ciphertext: sent.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: nil)
        // Must reject when certNow uses conservative max(wallNow, effectiveServerNowMs)
        XCTAssertThrowsError(
            try bobCore.receiveIncoming(received, account: bob, now: effectiveNow, certNow: certCheckNow))
    }

    // MARK: - 3. Skewed -15m Clock DM & GV2 Freshness

    func testMinus15MinuteSkewedClockDMAndGV2FreshnessWithServerClock() throws {
        let alice = UUID(), bob = UUID(), groupID = UUID()
        let dir = try makeTempDir("i3-skew-15m")
        addTeardownBlock {
            for id in [alice, bob] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let trustRootPriv = PrivateKey.generate()
        let aliceVault = try MessageVault(account: alice, directory: dir.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: dir.appendingPathComponent("b"))
        defer {
            try? aliceVault.close()
            try? bobVault.close()
        }
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: [trustRootPriv.publicKey])
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: [trustRootPriv.publicKey])
        let realServerNow: Int64 = 1_760_000_000_000
        let skewedWallNow: Int64 = realServerNow - 15 * 60_000

        try establishPair(alice: alice, bob: bob, aliceCore: aliceCore, bobCore: bobCore, now: realServerNow)
        let alicePub = try aliceCore.keys.publication(now: realServerNow)
        let cert = try makeCertificate(
            senderUUID: alice, identityPub: PublicKey(alicePub.identity_key), trustRootPriv: trustRootPriv,
            expiresMs: UInt64(realServerNow + 48 * 3_600_000))
        try aliceCore.keys.saveSenderCertificate(
            cert, expiresMs: UInt64(realServerNow + 48 * 3_600_000),
            serverNowMs: realServerNow, fetchedAtWallMs: skewedWallNow)

        let msgID = UUID()
        let sent = try aliceCore.queue(
            id: msgID, peer: bob, text: "From real server time", createdAt: realServerNow, now: realServerNow)
        let item = RoutedMessage.Received(
            id: msgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: iso(realServerNow), cipher_type: 4, ciphertext: sent.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: realServerNow)

        // Raw -15m wall clock rejects the fresh message as too far in the future
        XCTAssertThrowsError(try bobCore.receiveIncoming(item, account: bob, now: skewedWallNow))

        // Calibrated ServerClock allows receiveIncoming cleanly
        let clock = ServerClock()
        clock.recordAuthenticatedSample(
            serverNowMs: realServerNow, rttMs: 0, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            localWallMs: skewedWallNow, monoMs: 20_000)
        let effectiveNow = clock.effectiveServerNowMs(localWallMs: skewedWallNow, monoMs: 20_000)
        let certNow = clock.sealedCertCheckNowMs(localWallMs: skewedWallNow, monoMs: 20_000)
        let outcome = try bobCore.receiveIncoming(item, account: bob, now: effectiveNow, certNow: certNow)
        XCTAssertEqual(outcome.chat?.text, "From real server time")

        // GV2 broadcast codec accepts message at effectiveNow and honors 7d + 5m TTL buffer
        XCTAssertEqual(GroupsV2BroadcastCodec.maxBroadcastTTLMs, 7 * 86_400_000 + 300_000)
        let senderDev = UUID()
        let gStore = GroupsStore(vault: bobVault)
        let snap = GroupSnapshot(
            id: groupID, title: "Skew", epoch: 1, state: "active",
            members: [
                .init(
                    user_id: alice, display_name: "Alice", username: "alice1", role: .owner, joined_epoch: 1,
                    device_id: senderDev),
                .init(
                    user_id: bob, display_name: "Bob", username: "bob1", role: .member, joined_epoch: 1,
                    device_id: bobCore.device.id)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let payload = GroupV2BroadcastPayload(
            messageID: UUID().uuidString.lowercased(),
            groupID: groupID.uuidString.lowercased(),
            senderID: alice.uuidString.lowercased(),
            senderDeviceID: senderDev.uuidString.lowercased(),
            epoch: 1,
            membershipRevision: 1,
            createdAtMs: realServerNow,
            text: "GV2 fresh message")
        let clear = try payload.encode()
        let bItem = GroupBroadcastItem(
            seq: 1, message_id: UUID(uuidString: payload.messageID)!,
            sender_id: alice, sender_device_id: senderDev, epoch: 1, kind: "message",
            cipher_type: 7, ciphertext: Data(repeating: 1, count: 40),
            attachment_ids: [], silent: false,
            created_at: iso(realServerNow), expires_at: iso(realServerNow + 86_400_000))
        // Raw -15m wall clock fails
        XCTAssertThrowsError(
            try bobVault.transaction {
                try GroupsV2BroadcastCodec.applyMessagePlaintextInTransaction(
                    clear, item: bItem, group: snap, store: gStore, nowMs: skewedWallNow)
            })
        // Effective server time succeeds
        let gMsg = try bobVault.transaction {
            try GroupsV2BroadcastCodec.applyMessagePlaintextInTransaction(
                clear, item: bItem, group: snap, store: gStore, nowMs: effectiveNow
            ).0
        }
        XCTAssertEqual(gMsg.text, "GV2 fresh message")
        // TTL buffer: exact 7d+5m accepted, +1ms rejected
        let bItemExact = GroupBroadcastItem(
            seq: 2, message_id: UUID(),
            sender_id: alice, sender_device_id: senderDev, epoch: 1, kind: "message",
            cipher_type: 7, ciphertext: Data(repeating: 1, count: 40),
            attachment_ids: [], silent: false,
            created_at: iso(realServerNow), expires_at: iso(realServerNow + 86_400_000))
        let pExact = GroupV2BroadcastPayload(
            messageID: bItemExact.message_id.uuidString.lowercased(),
            groupID: groupID.uuidString.lowercased(),
            senderID: alice.uuidString.lowercased(),
            senderDeviceID: senderDev.uuidString.lowercased(),
            epoch: 1, membershipRevision: 1, createdAtMs: realServerNow, text: "At TTL edge")
        let exactClear = try pExact.encode()
        XCTAssertNoThrow(
            try bobVault.transaction {
                try GroupsV2BroadcastCodec.applyMessagePlaintextInTransaction(
                    exactClear, item: bItemExact, group: snap, store: gStore,
                    nowMs: realServerNow + GroupsV2BroadcastCodec.maxBroadcastTTLMs)
            })
        XCTAssertThrowsError(
            try bobVault.transaction {
                try GroupsV2BroadcastCodec.applyMessagePlaintextInTransaction(
                    exactClear, item: bItemExact, group: snap, store: gStore,
                    nowMs: realServerNow + GroupsV2BroadcastCodec.maxBroadcastTTLMs + 1)
            })
    }

    // MARK: - 4. GV2 broadcastSeq & DM serverAcceptedAtMs Ordering Persisted in Vault

    func testGV2AndDMServerOrderingPersistAndRemainStrictTotalOrder() throws {
        let alice = UUID(), bob = UUID(), groupID = UUID()
        let dir = try makeTempDir("i3-ordering")
        addTeardownBlock {
            for id in [alice, bob] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let trustRootPriv = PrivateKey.generate()
        let aliceVault = try MessageVault(account: alice, directory: dir.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: dir.appendingPathComponent("b"))
        var aliceClosed = false
        var bobClosed = false
        defer {
            if !aliceClosed { try? aliceVault.close() }
            if !bobClosed { try? bobVault.close() }
        }
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: [trustRootPriv.publicKey])
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: [trustRootPriv.publicKey])
        let t0: Int64 = 1_760_000_000_000
        try establishPair(alice: alice, bob: bob, aliceCore: aliceCore, bobCore: bobCore, now: t0)

        // GV2 strict weak ordering check across mixed seq + nil + equal seq
        let v1Old = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: alice,
            text: "v1-old", createdAt: t0 - 500_000, delivery: .received, broadcastSeq: nil)
        let seq1Late = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2, sender: alice,
            text: "seq1", createdAt: t0 + 50_000, delivery: .received, broadcastSeq: 1)
        let seq2Early = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2, sender: bob,
            text: "seq2-early", createdAt: t0 + 1_000, delivery: .received, broadcastSeq: 2)
        let seq2Later = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2, sender: bob,
            text: "seq2-later", createdAt: t0 + 2_000, delivery: .received, broadcastSeq: 2)
        let failedMid = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2, sender: bob,
            text: "failed-mid", createdAt: t0 + 51_000, delivery: .failed, broadcastSeq: nil)
        let expiredMid = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2, sender: bob,
            text: "expired-mid", createdAt: t0 + 52_000, delivery: .expired, broadcastSeq: nil)
        let pendingSkewed = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2, sender: bob,
            text: "pending-skewed", createdAt: t0 - 900_000, delivery: .queued, broadcastSeq: nil)
        let seq3After = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2, sender: alice,
            text: "seq3-after", createdAt: t0 + 60_000, delivery: .received, broadcastSeq: 3)
        let pendingNewer = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2, sender: bob,
            text: "pending-newer", createdAt: t0 + 90_000, delivery: .sending, broadcastSeq: nil)
        let sample = [
            v1Old, seq1Late, seq2Early, seq2Later, failedMid, expiredMid, seq3After, pendingSkewed, pendingNewer
        ]
        for a in sample {
            XCTAssertFalse(GroupMessage.isOrderedBefore(a, a))
            for b in sample where GroupMessage.isOrderedBefore(a, b) {
                XCTAssertFalse(GroupMessage.isOrderedBefore(b, a))
                for c in sample where GroupMessage.isOrderedBefore(b, c) {
                    XCTAssertTrue(GroupMessage.isOrderedBefore(a, c), "Ordering must be transitive")
                }
            }
        }
        // Pure v1 group keeps chronological order even when a message failed mid-thread
        let pureV1 = [
            GroupMessage(
                id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: alice,
                text: "v1-a", createdAt: t0 + 100, delivery: .received),
            GroupMessage(
                id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: bob,
                text: "v1-fail", createdAt: t0 + 200, delivery: .failed),
            GroupMessage(
                id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: alice,
                text: "v1-c", createdAt: t0 + 300, delivery: .received)
        ]
        XCTAssertEqual(GroupMessage.sorted(pureV1.reversed()).map(\.text), ["v1-a", "v1-fail", "v1-c"])

        let gStore = GroupsStore(vault: bobVault)
        for msg in [
            pendingNewer, failedMid, seq3After, seq2Later, v1Old, expiredMid, pendingSkewed, seq1Late, seq2Early
        ] {
            try gStore.saveMessage(msg)
        }
        XCTAssertEqual(
            try gStore.messages(groupID).map(\.text),
            [
                "v1-old", "seq1", "seq2-early", "seq2-later", "failed-mid", "expired-mid", "seq3-after",
                "pending-skewed", "pending-newer"
            ])
        XCTAssertEqual(
            try gStore.historyPageWithCursor(group: groupID, before: nil, limit: 50).messages.map(\.text),
            [
                "pending-newer", "pending-skewed", "seq3-after", "expired-mid", "failed-mid", "seq2-later",
                "seq2-early", "seq1", "v1-old"
            ])

        // DM ordering by (serverAcceptedAtMs ?? createdAt, createdAt, id) + legacy JSON row compatibility
        let alicePub = try aliceCore.keys.publication(now: t0)
        let cert = try makeCertificate(
            senderUUID: alice, identityPub: PublicKey(alicePub.identity_key), trustRootPriv: trustRootPriv,
            expiresMs: UInt64(t0 + 48 * 3_600_000))
        try aliceCore.keys.saveSenderCertificate(
            cert, expiresMs: UInt64(t0 + 48 * 3_600_000), serverNowMs: t0, fetchedAtWallMs: t0)

        let id1 = UUID(), id2 = UUID(), legacyID = UUID()
        let m1 = try aliceCore.queue(
            id: id1, peer: bob, text: "accepted-first", createdAt: t0 + 10_000, now: t0 + 10_000)
        let m2 = try aliceCore.queue(
            id: id2, peer: bob, text: "accepted-second", createdAt: t0 + 1_000, now: t0 + 10_000)
        _ = try bobCore.receiveIncoming(
            RoutedMessage.Received(
                id: id1, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
                created_at: iso(t0 + 10_000), cipher_type: 4, ciphertext: m1.envelope.ciphertext,
                group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: t0 + 100),
            account: bob, now: t0 + 10_000)
        _ = try bobCore.receiveIncoming(
            RoutedMessage.Received(
                id: id2, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
                created_at: iso(t0 + 1_000), cipher_type: 4, ciphertext: m2.envelope.ciphertext,
                group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: t0 + 200),
            account: bob, now: t0 + 10_000)
        // Legacy StoredChat row without `serverAcceptedAtMs` key in JSON
        let legacyJSON = Data(
            """
            {"envelope":{"id":"\(legacyID.uuidString.lowercased())","sender":"\(alice.uuidString.lowercased())","recipient":"\(bob.uuidString.lowercased())","createdAt":\(t0 + 50),"type":2,"ciphertext":"\(Data(repeating: 7, count: 32).base64EncodedString())"},"text":"legacy-row","state":"delivered"}
            """.utf8)
        try bobVault.transaction {
            try bobVault.put("incoming", legacyID.uuidString.lowercased(), legacyJSON)
            try ConversationHistory.record(
                bobVault, kind: "incoming", id: legacyID, peer: alice, createdAt: t0 + 50, unread: true)
        }
        try bobVault.close()
        bobClosed = true
        try aliceVault.close()
        aliceClosed = true

        // Reopen real encrypted vault from disk and verify persisted ordering + backup completeness
        let reopened = try MessageVault(account: bob, directory: dir.appendingPathComponent("b"))
        defer { try? reopened.close() }
        let history = try ConversationHistory(vault: reopened)
        let loaded = try history.messages(peer: alice)
        XCTAssertEqual(loaded.map(\.text), ["accepted-second", "accepted-first", "legacy-row"])
        XCTAssertEqual(loaded.first?.serverAcceptedAtMs, t0 + 200)
        XCTAssertNil(loaded.last?.serverAcceptedAtMs)
        XCTAssertEqual(try history.threads().first?.latest?.text, "accepted-second")

        // Regression #1: HistoryBackupStore.export MUST NOT drop accepted-first (higher createdAt!)
        let backupURL = dir.appendingPathComponent("i3-backup.vipihistory")
        try HistoryBackupStore.export(vault: reopened, password: "correct horse battery staple", to: backupURL)
        var exportedTexts: [String] = []
        _ = try HistoryBackupCodec.inspect(url: backupURL, password: "correct horse battery staple", account: bob) {
            record in
            if case .message(let msg) = record { exportedTexts.append(msg.text) }
        }
        XCTAssertEqual(Set(exportedTexts), Set(["accepted-first", "accepted-second", "legacy-row"]))

        // Regression #5: Outgoing DM sent using ServerClock.effectiveServerNowMs() on a -15m skewed clock
        // sorts AFTER accepted-second and advances threads().first?.latest.
        let replyClock = ServerClock()
        let skewedWall = t0 + 250 - 15 * 60_000
        replyClock.recordAuthenticatedSample(
            serverNowMs: t0 + 250, rttMs: 0, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            localWallMs: skewedWall, monoMs: 10_000)
        let replyCreatedAt = replyClock.effectiveServerNowMs(localWallMs: skewedWall, monoMs: 10_000)
        let replyID = UUID()
        try reopened.transaction {
            try ConversationHistory.record(
                reopened, kind: "outgoing", id: replyID, peer: alice, createdAt: replyCreatedAt)
            let replyEnv = ChatEnvelope(
                id: replyID, sender: bob, recipient: alice, createdAt: replyCreatedAt, type: 2,
                ciphertext: Data(repeating: 9, count: 32))
            try reopened.put(
                "outgoing", replyID.uuidString.lowercased(),
                JSONEncoder().encode(StoredChat(envelope: replyEnv, text: "skewed-reply", state: "accepted")))
        }
        XCTAssertEqual(try history.messages(peer: alice).first?.text, "skewed-reply")
        XCTAssertEqual(try history.threads().first?.latest?.text, "skewed-reply")
    }

    // MARK: - 5. ServiceClient Per-Scope Retry-After, Clock Calibration & Fresh-GET Retry

    @MainActor
    func testServiceClientPerScopeRetryAfterClockSyncAndFreshGetRetry() async throws {
        let clock = ServerClock()
        let fakeUptime = I3FakeUptime(1_000.0)
        I3StubURLProtocol.reset()
        let auth = I3StubTokenSource()
        let client = try ServiceClient(
            authentication: auth, userID: "u1", endpoint: Self.trustedBaseURL,
            protocolClasses: [I3StubURLProtocol.self],
            serverClock: clock,
            retryJitter: { 0.25 },
            uptimeProvider: { fakeUptime.now })
        let serverNowMs: Int64 = 1_760_000_000_000
        let certPayload = Data(
            """
            {"certificate":"AAAA","expires_ms":\(serverNowMs + 3_600_000),"server_now_ms":\(serverNowMs)}
            """.utf8)
        let skewedDate = httpDate(serverNowMs - 600_000)

        // 5a. /v1/sender-certificate prefers server_now_ms over Date header
        I3StubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1",
                headerFields: ["Date": skewedDate])!
            return .success((resp, certPayload))
        }
        let _: ChatSession.CertificateResult = try await client.request("GET", "/v1/sender-certificate")
        let calibrated = clock.effectiveServerNowMs()
        XCTAssertLessThanOrEqual(abs(calibrated - serverNowMs), 5_000)

        // 5b. Wrong-host response & real 302 redirect never pollute ServerClock
        let beforeRedirectOffset = clock.effectiveServerNowMs()
        I3StubURLProtocol.handler = { req in
            let badURL = URL(string: "https://cdn.evil.example/v1/profile")!
            let resp = HTTPURLResponse(
                url: badURL, statusCode: 200, httpVersion: "HTTP/1.1",
                headerFields: ["Date": self.httpDate(serverNowMs + 86_400_000)])!
            return .success((resp, Data("{}".utf8)))
        }
        let _: EmptyJSON = try await client.request("GET", "/v1/profile")
        XCTAssertLessThanOrEqual(abs(clock.effectiveServerNowMs() - beforeRedirectOffset), 2_000)

        I3StubURLProtocol.reset()
        I3StubURLProtocol.redirectTarget = URL(string: "https://cdn.evil.example/v1/redirected")!
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/redirect-me")
            XCTFail("Expected non-2xx refused redirect")
        } catch let f as ServiceFailure {
            XCTAssertEqual(f.status, 302)
        }
        XCTAssertLessThanOrEqual(abs(clock.effectiveServerNowMs() - beforeRedirectOffset), 2_000)

        // 5c. Per-scope Retry-After (delta-seconds capped at 30s + jitter) doesn't block unrelated scopes
        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { req in
            if req.url!.path.hasSuffix("/broadcasts") {
                let resp = HTTPURLResponse(
                    url: req.url!, statusCode: 429, httpVersion: "HTTP/1.1",
                    headerFields: ["Retry-After": "999"])!
                return .success((resp, Data(#"{"error":"rate_limited"}"#.utf8)))
            }
            let resp = HTTPURLResponse(url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil)!
            return .success((resp, Data("{}".utf8)))
        }
        let gidA = UUID().uuidString.lowercased()
        let gidB = UUID().uuidString.lowercased()
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/groups/\(gidA)/broadcasts")
            XCTFail("Expected 429")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 429)
        }
        // Second call within cooldown fails locally without hitting network
        let hitsAfterFirst429 = I3StubURLProtocol.requestCount
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/groups/\(gidB)/broadcasts")
            XCTFail("Expected local cooldown 429")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 429)
            XCTAssertEqual(failure.code, "rate_limited")
            XCTAssertLessThanOrEqual(failure.retryAfterSeconds ?? 99, 31.0)
        }
        XCTAssertEqual(I3StubURLProtocol.requestCount, hitsAfterFirst429, "Cooldown must not spin network requests")
        // Unrelated endpoint succeeds immediately
        let _: EmptyJSON = try await client.request("GET", "/v1/messages/pending")
        XCTAssertEqual(I3StubURLProtocol.requestCount, hitsAfterFirst429 + 1)

        // Advance uptime past capped 30.25s cooldown -> scope unblocks
        fakeUptime.advance(by: 31.0)
        I3StubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil)!
            return .success((resp, Data("{}".utf8)))
        }
        let _: EmptyJSON = try await client.request("GET", "/v1/groups/\(gidA)/broadcasts")

        // 5c-bis. HTTP-date Retry-After uses ServerClock offset, and bare 429 sets short cooldown
        I3StubURLProtocol.reset()
        let httpDateTarget = self.httpDate(clock.effectiveServerNowMs() + 8_000)
        I3StubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 429, httpVersion: "HTTP/1.1",
                headerFields: ["Retry-After": httpDateTarget])!
            return .success((resp, Data(#"{"error":"rate_limited"}"#.utf8)))
        }
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/http-date-rl")
            XCTFail("Expected 429")
        } catch let f as ServiceFailure {
            XCTAssertEqual(f.status, 429)
            XCTAssertLessThanOrEqual(f.retryAfterSeconds ?? 99, 12.0)
        }
        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(url: req.url!, statusCode: 429, httpVersion: "HTTP/1.1", headerFields: nil)!
            return .success((resp, Data(#"{"error":"rate_limited"}"#.utf8)))
        }
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/bare-429")
            XCTFail("Expected bare 429")
        } catch let f as ServiceFailure { XCTAssertEqual(f.status, 429) }
        let bareHits = I3StubURLProtocol.requestCount
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/bare-429")
            XCTFail("Expected local cooldown after bare 429")
        } catch let f as ServiceFailure { XCTAssertEqual(f.status, 429) }
        XCTAssertEqual(I3StubURLProtocol.requestCount, bareHits)

        // 5d. Quota-cap 429 does NOT block subsequent calls with synthetic cooldown
        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 429, httpVersion: "HTTP/1.1",
                headerFields: ["Retry-After": "30"])!
            return .success((resp, Data(#"{"error":"daily_quota_exceeded"}"#.utf8)))
        }
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/quota-check")
            XCTFail("Expected quota 429")
        } catch let f as ServiceFailure { XCTAssertEqual(f.code, "daily_quota_exceeded") }
        let quotaHits = I3StubURLProtocol.requestCount
        I3StubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil)!
            return .success((resp, Data("{}".utf8)))
        }
        let _: EmptyJSON = try await client.request("GET", "/v1/quota-check")
        XCTAssertEqual(I3StubURLProtocol.requestCount, quotaHits + 1)

        // 5e. Cancelled task fails immediately without network call
        let cancelledTask = Task {
            withUnsafeCurrentTask { $0?.cancel() }
            let _: EmptyJSON = try await client.request("GET", "/v1/cancelled")
        }
        do {
            try await cancelledTask.value
            XCTFail("Expected CancellationError")
        } catch is CancellationError {}

        // 5f. Idempotent GET retries ONCE on transient disconnects (NO Connection: close); stops after 2 hits
        for errCode in [URLError.Code.networkConnectionLost, .cannotParseResponse] {
            I3StubURLProtocol.reset()
            var seenConnectionHeaders: [String?] = []
            I3StubURLProtocol.handler = { req in
                seenConnectionHeaders.append(req.value(forHTTPHeaderField: "Connection"))
                if I3StubURLProtocol.requestCount == 1 {
                    return .failure(URLError(errCode))
                }
                let resp = HTTPURLResponse(url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil)!
                return .success((resp, Data("{}".utf8)))
            }
            let _: EmptyJSON = try await client.request("GET", "/v1/flaky-get-\(errCode.rawValue)")
            XCTAssertEqual(I3StubURLProtocol.requestCount, 2)
            XCTAssertNil(seenConnectionHeaders.last ?? nil, "HTTP/2 forbids Connection: close header")
        }

        // Regression #3: GET .timedOut must NOT retry, and ephemeral session preserves responseTimeout bounds
        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { _ in .failure(URLError(.timedOut)) }
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/timeout-get")
            XCTFail("Expected URLError.timedOut")
        } catch let err as URLError {
            XCTAssertEqual(err.code, .timedOut)
        }
        XCTAssertEqual(I3StubURLProtocol.requestCount, 1, "GET .timedOut must never retry")
        let lowSess = ServiceClient.makeEphemeralSession(requestTimeout: 10, resourceTimeout: 10)
        defer { lowSess.invalidateAndCancel() }
        XCTAssertEqual(lowSess.configuration.timeoutIntervalForRequest, 25)
        XCTAssertEqual(lowSess.configuration.timeoutIntervalForResource, 30)
        let midSess = ServiceClient.makeEphemeralSession(requestTimeout: 45, resourceTimeout: 45)
        defer { midSess.invalidateAndCancel() }
        XCTAssertEqual(midSess.configuration.timeoutIntervalForRequest, 45)
        XCTAssertEqual(midSess.configuration.timeoutIntervalForResource, 45)
        let hiSess = ServiceClient.makeEphemeralSession(requestTimeout: 120, resourceTimeout: 120)
        defer { hiSess.invalidateAndCancel() }
        XCTAssertEqual(hiSess.configuration.timeoutIntervalForRequest, 90)
        XCTAssertEqual(hiSess.configuration.timeoutIntervalForResource, 90)

        // Regression #4: >128 distinct /v1/people/<username> 429s coalesce and never evict POST /v1/messages
        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 429, httpVersion: "HTTP/1.1",
                headerFields: ["Retry-After": "15"])!
            return .success((resp, Data(#"{"error":"rate_limited"}"#.utf8)))
        }
        do {
            let _: EmptyJSON = try await client.request("POST", "/v1/messages", body: Data("{}".utf8))
            XCTFail("Expected 429 on POST /v1/messages")
        } catch let f as ServiceFailure { XCTAssertEqual(f.status, 429) }
        for i in 0..<140 {
            do {
                let _: EmptyJSON = try await client.request("GET", "/v1/people/user_\(i)")
                XCTFail("Expected 429 on /v1/people/user_\(i)")
            } catch let f as ServiceFailure { XCTAssertEqual(f.status, 429) }
        }
        XCTAssertEqual(
            I3StubURLProtocol.requestCount, 2,
            "All 140 /v1/people/<username> calls must coalesce to one normalized scope")
        let preMsgHits = I3StubURLProtocol.requestCount
        do {
            let _: EmptyJSON = try await client.request("POST", "/v1/messages", body: Data("{}".utf8))
            XCTFail("Expected POST /v1/messages cooldown to survive")
        } catch let f as ServiceFailure { XCTAssertEqual(f.status, 429) }
        XCTAssertEqual(I3StubURLProtocol.requestCount, preMsgHits)

        // Regression #8: 503 with Retry-After cools down; 503 without Retry-After does not; edge Retry-After values
        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 503, httpVersion: "HTTP/1.1",
                headerFields: ["Retry-After": "10"])!
            return .success((resp, Data(#"{"error":"service_unavailable"}"#.utf8)))
        }
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/five-zero-three-ra")
            XCTFail("Expected 503")
        } catch let f as ServiceFailure {
            XCTAssertEqual(f.status, 503)
            XCTAssertLessThanOrEqual(f.retryAfterSeconds ?? 99, 11.0)
        }
        let hits503RA = I3StubURLProtocol.requestCount
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/five-zero-three-ra")
            XCTFail("Expected cooldown from 503 Retry-After")
        } catch let f as ServiceFailure { XCTAssertEqual(f.status, 429) }
        XCTAssertEqual(I3StubURLProtocol.requestCount, hits503RA)

        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(url: req.url!, statusCode: 503, httpVersion: "HTTP/1.1", headerFields: nil)!
            return .success((resp, Data(#"{"error":"service_unavailable"}"#.utf8)))
        }
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/five-zero-three-plain")
            XCTFail("Expected 503")
        } catch let f as ServiceFailure { XCTAssertEqual(f.status, 503) }
        let hits503Plain = I3StubURLProtocol.requestCount
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/five-zero-three-plain")
            XCTFail("Expected 503 without cooldown")
        } catch let f as ServiceFailure { XCTAssertEqual(f.status, 503) }
        XCTAssertEqual(I3StubURLProtocol.requestCount, hits503Plain + 1)

        let refNow = Date(timeIntervalSince1970: 1_760_000_000)
        func parseRA(_ raw: String) -> TimeInterval? {
            let r = HTTPURLResponse(
                url: Self.trustedCertURL, statusCode: 429, httpVersion: "HTTP/1.1",
                headerFields: ["Retry-After": raw])!
            return ServiceFailure.parseRetryAfter(r, now: refNow)
        }
        XCTAssertEqual(parseRA("-5"), 0)
        XCTAssertEqual(parseRA("0"), 0)
        XCTAssertEqual(parseRA("99999999999999999999"), 300)
        XCTAssertEqual(parseRA(httpDate(1_759_999_000_000)), 0)
        XCTAssertNil(parseRA("not-a-valid-header"))

        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { _ in .failure(URLError(.networkConnectionLost)) }
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/always-dropped")
            XCTFail("Expected URLError after 1 retry")
        } catch let err as URLError {
            XCTAssertEqual(err.code, .networkConnectionLost)
        }
        XCTAssertEqual(I3StubURLProtocol.requestCount, 2, "GET must retry at most once")

        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { _ in .failure(URLError(.cancelled)) }
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/url-cancelled")
            XCTFail("Expected URLError.cancelled")
        } catch let err as URLError {
            XCTAssertEqual(err.code, .cancelled)
        }
        XCTAssertEqual(I3StubURLProtocol.requestCount, 1, "URLError.cancelled must never retry")

        // Expire the POST /v1/messages cooldown set in Regression #4 before verifying POST non-retry
        fakeUptime.advance(by: 16.0)
        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { _ in .failure(URLError(.networkConnectionLost)) }
        do {
            let _: EmptyJSON = try await client.request("POST", "/v1/messages", body: Data("{}".utf8))
            XCTFail("Expected URLError")
        } catch let err as URLError {
            XCTAssertEqual(err.code, .networkConnectionLost)
        }
        XCTAssertEqual(I3StubURLProtocol.requestCount, 1, "POST must never retry on transport disconnect")

        I3StubURLProtocol.reset()
        I3StubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(url: req.url!, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil)!
            return .success((resp, Data(#"{"error":"not_found"}"#.utf8)))
        }
        do {
            let _: EmptyJSON = try await client.request("GET", "/v1/missing")
            XCTFail("Expected 404")
        } catch let f as ServiceFailure { XCTAssertEqual(f.status, 404) }
        XCTAssertEqual(I3StubURLProtocol.requestCount, 1, "GET 4xx must never retry")
    }

    // MARK: - 6. BoundedHTTPClient .localCache Metric, Concurrency Stress & Reset

    func testBoundedHTTPClientReportsLocalCacheAndServerClockConcurrentStressAndReset() async throws {
        // Real URLCache hit through BoundedHTTPClient.dataWithMeta reports servedFromCache == true
        let cache = URLCache(memoryCapacity: 1_048_576, diskCapacity: 0)
        let cachedURL = URL(string: "https://api.mambovipi.app/v1/cache-probe")!
        let req = URLRequest(url: cachedURL, cachePolicy: .returnCacheDataElseLoad)
        let cachedResp = HTTPURLResponse(
            url: cachedURL, statusCode: 200, httpVersion: "HTTP/1.1",
            headerFields: ["Cache-Control": "max-age=3600"])!
        cache.storeCachedResponse(CachedURLResponse(response: cachedResp, data: Data("{}".utf8)), for: req)
        let cfg = URLSessionConfiguration.ephemeral
        cfg.urlCache = cache
        cfg.requestCachePolicy = .returnCacheDataElseLoad
        let cachedSession = URLSession(configuration: cfg)
        defer { cachedSession.invalidateAndCancel() }
        let (_, _, meta) = try await BoundedHTTPClient.dataWithMeta(for: req, using: cachedSession, maxBytes: 4_096)
        XCTAssertTrue(meta.servedFromCache)

        // Concurrent multi-task read/write/reset stress on ServerClock
        let stressClock = ServerClock()
        await withTaskGroup(of: Void.self) { group in
            for i in 0..<24 {
                group.addTask {
                    let now = Int64(1_760_000_000_000 + i * 1_000)
                    for step in 0..<50 {
                        if (i + step) % 7 == 0 {
                            stressClock.reset()
                        } else if (i + step) % 3 == 0 {
                            stressClock.recordAuthenticatedSample(
                                serverNowMs: now + Int64(step), rttMs: 100, fromExplicitEndpoint: true,
                                responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL)
                        } else {
                            _ = stressClock.effectiveServerNowMs()
                            _ = stressClock.sealedCertCheckNowMs()
                            _ = stressClock.serverClockOffsetMs
                        }
                    }
                }
            }
        }

        // AuthenticationManager.signOutLocally() and ChatSession.close() reset ServerClock.shared
        let realWall = ServerClock.wallNowMs()
        let realMono = ServerClock.monotonicNowMs()
        ServerClock.shared.recordAuthenticatedSample(
            serverNowMs: realWall + 600_000, rttMs: 0, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            localWallMs: realWall, monoMs: realMono)
        XCTAssertEqual(ServerClock.shared.offsetMs(localWallMs: realWall, monoMs: realMono), 600_000)
        await MainActor.run {
            let auth = AuthenticationManager()
            auth.signOutLocally()
        }
        XCTAssertEqual(ServerClock.shared.offsetMs(localWallMs: realWall, monoMs: realMono), 0)

        ServerClock.shared.recordAuthenticatedSample(
            serverNowMs: realWall + 600_000, rttMs: 0, fromExplicitEndpoint: true,
            responseURL: Self.trustedCertURL, expectedBaseURL: Self.trustedBaseURL,
            localWallMs: realWall, monoMs: realMono)
        XCTAssertEqual(ServerClock.shared.offsetMs(localWallMs: realWall, monoMs: realMono), 600_000)
        try await MainActor.run {
            let session = ChatSession(qualificationAPI: I3NoopTransport(), userID: "u-close")
            try session.close()
        }
        XCTAssertEqual(ServerClock.shared.offsetMs(localWallMs: realWall, monoMs: realMono), 0)
    }
}

private struct EmptyJSON: Decodable {}

@MainActor
private final class I3NoopTransport: ChatTransport {
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        throw ServiceFailure(status: 503, code: "noop")
    }
}

@MainActor
private final class I3StubTokenSource: ChatAccessTokenSource {
    func accessToken(for userID: String, rejected: String?) async throws -> String { "stub-token" }
}

private final class I3FakeUptime: @unchecked Sendable {
    private let lock = NSLock()
    private var value: TimeInterval

    init(_ initial: TimeInterval) { self.value = initial }

    var now: TimeInterval { lock.withLock { value } }

    func advance(by delta: TimeInterval) {
        lock.withLock { value += delta }
    }
}

private final class I3StubState: @unchecked Sendable {
    private let lock = NSLock()
    private var handler: ((URLRequest) -> Result<(HTTPURLResponse, Data), Error>)?
    private var redirectTarget: URL?
    private var count = 0

    var requestCount: Int { lock.withLock { count } }

    func setHandler(_ value: ((URLRequest) -> Result<(HTTPURLResponse, Data), Error>)?) {
        lock.withLock { handler = value }
    }

    func setRedirectTarget(_ value: URL?) {
        lock.withLock { redirectTarget = value }
    }

    func reset() {
        lock.withLock {
            count = 0
            handler = nil
            redirectTarget = nil
        }
    }

    func peekHandler() -> ((URLRequest) -> Result<(HTTPURLResponse, Data), Error>)? {
        lock.withLock { handler }
    }

    func next() -> (((URLRequest) -> Result<(HTTPURLResponse, Data), Error>)?, URL?) {
        lock.withLock {
            count += 1
            return (handler, redirectTarget)
        }
    }
}

private final class I3StubURLProtocol: URLProtocol {
    static let state = I3StubState()

    static var handler: ((URLRequest) -> Result<(HTTPURLResponse, Data), Error>)? {
        get { state.peekHandler() }
        set { state.setHandler(newValue) }
    }
    static var redirectTarget: URL? {
        get { nil }
        set { state.setRedirectTarget(newValue) }
    }
    static var requestCount: Int { state.requestCount }
    static func reset() { state.reset() }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let (h, redir) = Self.state.next()
        if let redir {
            let redirectResp = HTTPURLResponse(
                url: request.url!, statusCode: 302, httpVersion: "HTTP/1.1",
                headerFields: ["Location": redir.absoluteString])!
            client?.urlProtocol(self, wasRedirectedTo: URLRequest(url: redir), redirectResponse: redirectResp)
            client?.urlProtocol(self, didReceive: redirectResp, cacheStoragePolicy: .notAllowed)
            client?.urlProtocolDidFinishLoading(self)
            return
        }
        guard let h else {
            client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
            return
        }
        switch h(request) {
        case .success(let (response, data)):
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: data)
            client?.urlProtocolDidFinishLoading(self)
        case .failure(let error):
            client?.urlProtocol(self, didFailWithError: error)
        }
    }

    override func stopLoading() {}
}
