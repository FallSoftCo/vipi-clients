import Foundation
import LibSignalClient
import UserNotifications
import XCTest

@testable import Vipi

final class FixInvitesAndSignalReceiptsTests: XCTestCase {
    private final class StubURLProtocol: URLProtocol {
        nonisolated(unsafe) static var handler: ((URLRequest) throws -> (Int, Data))?
        nonisolated(unsafe) static var recordedRequests: [URLRequest] = []
        private static let lock = NSLock()

        static func reset() {
            lock.lock()
            recordedRequests = []
            handler = nil
            lock.unlock()
        }

        static func snapshot() -> [URLRequest] {
            lock.lock()
            defer { lock.unlock() }
            return recordedRequests
        }

        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

        override func startLoading() {
            Self.lock.lock()
            Self.recordedRequests.append(request)
            let activeHandler = Self.handler
            Self.lock.unlock()
            guard let activeHandler else {
                client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
                return
            }
            do {
                let (status, data) = try activeHandler(request)
                let response = HTTPURLResponse(
                    url: request.url!, statusCode: status, httpVersion: "HTTP/1.1", headerFields: nil)!
                client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: data)
                client?.urlProtocolDidFinishLoading(self)
            } catch {
                client?.urlProtocol(self, didFailWithError: error)
            }
        }

        override func stopLoading() {}
    }

    private static func makeStubSession() -> URLSession {
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [StubURLProtocol.self]
        return URLSession(configuration: config)
    }

    private func makeStubSession() -> URLSession {
        Self.makeStubSession()
    }

    private func requestBodyData(_ request: URLRequest) -> Data {
        if let body = request.httpBody { return body }
        guard let stream = request.httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var out = Data()
        let buf = UnsafeMutablePointer<UInt8>.allocate(capacity: 4096)
        defer { buf.deallocate() }
        while stream.hasBytesAvailable {
            let count = stream.read(buf, maxLength: 4096)
            if count <= 0 { break }
            out.append(buf, count: count)
        }
        return out
    }

    func testSealedReceiptPayloadSupportsMultiIDAndLegacyTargetID() throws {
        let sender = UUID(uuidString: "11111111-1111-4111-8111-111111111111")!
        let recipient = UUID(uuidString: "22222222-2222-4222-8222-222222222222")!
        let id1 = UUID(uuidString: "aaaaaaaa-1111-4111-8111-111111111111")!
        let id2 = UUID(uuidString: "bbbbbbbb-2222-4222-8222-222222222222")!

        let outbound = SealedReceiptPayload(
            version: 1,
            kind: "receipt",
            sender: sender.uuidString.lowercased(),
            recipient: recipient.uuidString.lowercased(),
            sender_device_id: nil,
            receipt_type: "delivery",
            message_ids: [id1.uuidString.lowercased(), id2.uuidString.lowercased()],
            createdAt: 1_765_670_400_000
        )
        XCTAssertEqual(outbound.target_id, id1.uuidString.lowercased())
        let multiDecoded = try JSONDecoder().decode(
            SealedReceiptPayload.self, from: JSONEncoder().encode(outbound))
        XCTAssertEqual(
            try MessagingCore.validateSealedReceipt(
                multiDecoded, authenticatedSender: sender, recipientAccount: recipient),
            [id1, id2])

        // Legacy peer sending only target_id without message_ids.
        let legacyJSON = """
            {"version":1,"kind":"receipt","sender":"\(sender.uuidString.lowercased())","recipient":"\(recipient.uuidString.lowercased())","receipt_type":"delivery","target_id":"\(id1.uuidString.lowercased())","createdAt":1765670400000}
            """
        let legacyDecoded = try JSONDecoder().decode(
            SealedReceiptPayload.self, from: Data(legacyJSON.utf8))
        XCTAssertEqual(
            try MessagingCore.validateSealedReceipt(
                legacyDecoded, authenticatedSender: sender, recipientAccount: recipient),
            [id1])

        // Uppercase legacy target_id rejected.
        let badLegacyJSON = """
            {"version":1,"kind":"receipt","sender":"\(sender.uuidString.lowercased())","recipient":"\(recipient.uuidString.lowercased())","receipt_type":"delivery","target_id":"\(id1.uuidString.uppercased())","createdAt":1765670400000}
            """
        let badDecoded = try JSONDecoder().decode(
            SealedReceiptPayload.self, from: Data(badLegacyJSON.utf8))
        XCTAssertThrowsError(
            try MessagingCore.validateSealedReceipt(
                badDecoded, authenticatedSender: sender, recipientAccount: recipient))
    }

    func testNotificationTaxonomyRegistersAllNineCategoriesWithoutGenericCopy() {
        let categories = NotificationTaxonomy.makeCategories(replyActionIdentifier: "reply")
        let ids = Set(categories.map(\.identifier))
        XCTAssertEqual(ids, NotificationTaxonomy.allCategoryIdentifiers)
        XCTAssertEqual(ids.count, 9)
        for kind in VipiPushKind.allCases {
            XCTAssertNotEqual(
                NotificationTaxonomy.fallbackBody(for: kind),
                "You have a new message.",
                "Kind \(kind.rawValue) must never emit generic fallback copy"
            )
            let cat = categories.first { $0.identifier == kind.rawValue }
            XCTAssertNotNil(cat)
            if kind == .dmMessage || kind == .groupMessage {
                XCTAssertEqual(cat?.actions.count, 1)
            } else {
                XCTAssertEqual(cat?.actions.count, 0)
            }
        }
        XCTAssertEqual(
            NotificationTaxonomy.formatGroupInviteBody(inviterLabel: "Arjun", groupTitle: "Weekend Trip"),
            "Arjun invited you to Weekend Trip")
        XCTAssertEqual(
            NotificationTaxonomy.formatGroupInviteBody(inviterLabel: nil, groupTitle: "Weekend Trip"),
            "You’re invited to join Weekend Trip.")
        XCTAssertEqual(
            NotificationTaxonomy.formatGroupInviteBody(inviterLabel: "Arjun", groupTitle: "Group invitation"),
            "You have a new group invitation.")
    }

    func testTwoFieldPushWireResolutionAndNSERouting() async {
        for kind in VipiPushKind.allCases {
            XCTAssertEqual(
                VipiPushKind.parse(userInfo: ["kind": "inbox_changed", "push_kind": kind.rawValue]),
                kind,
                "Expected two-field payload with push_kind=\(kind.rawValue) to resolve"
            )
            XCTAssertEqual(
                VipiPushKind.parse(userInfo: ["kind": kind.rawValue]),
                kind,
                "Expected direct kind=\(kind.rawValue) to resolve"
            )
        }
        XCTAssertEqual(
            VipiPushKind.parse(userInfo: ["kind": "group_invite", "push_kind": "   "]),
            .groupInvite
        )
        XCTAssertNil(VipiPushKind.parse(userInfo: ["kind": "inbox_changed"]))
        XCTAssertNil(VipiPushKind.parse(userInfo: ["kind": "inbox_changed", "push_kind": "unknown_kind"]))
        XCTAssertNil(VipiPushKind.parse(userInfo: [:]))

        let processor = NotificationServiceProcessor(grantProvider: { nil }, rootProvider: { nil })
        func deliver(_ userInfo: [AnyHashable: Any]) async -> (
            title: String, body: String, categoryIdentifier: String
        ) {
            let content = UNMutableNotificationContent()
            content.title = "Vipi"
            content.body = "You have a new message."
            content.userInfo = userInfo
            let req = UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil)
            return await withCheckedContinuation { cont in
                processor.didReceive(req) { delivered in
                    cont.resume(
                        returning: (
                            title: delivered.title,
                            body: delivered.body,
                            categoryIdentifier: delivered.categoryIdentifier
                        )
                    )
                }
            }
        }
        let invite = await deliver(["kind": "inbox_changed", "push_kind": "group_invite"])
        XCTAssertEqual(invite.categoryIdentifier, VipiPushKind.groupInvite.rawValue)
        XCTAssertEqual(invite.title, "Invitations")
        XCTAssertEqual(invite.body, NotificationTaxonomy.fallbackBody(for: .groupInvite))

        let dm = await deliver(["kind": "inbox_changed", "push_kind": "dm_message"])
        XCTAssertEqual(dm.categoryIdentifier, VipiPushKind.dmMessage.rawValue)
        XCTAssertEqual(dm.body, NotificationTaxonomy.fallbackBody(for: .dmMessage))

        let call = await deliver(["kind": "inbox_changed", "push_kind": "incoming_call"])
        XCTAssertEqual(call.categoryIdentifier, VipiPushKind.incomingCall.rawValue)
        XCTAssertEqual(call.body, NotificationTaxonomy.fallbackBody(for: .incomingCall))
    }

    func testChatForegroundEventDecodesHelloGroupInvitesAndDeliveryStatus() {
        XCTAssertEqual(
            ChatForegroundEvent.decode(#"{"event":"hello","invitations_revision":7,"other":"ignored"}"#),
            .hello(invitationsRevision: 7))
        XCTAssertEqual(
            ChatForegroundEvent.decode(#"{"event":"delivery_ready","version":1,"invitations_revision":9}"#),
            .hello(invitationsRevision: 9))
        XCTAssertEqual(
            ChatForegroundEvent.decode(#"{"event":"group_invitations_changed","invitations_revision":8}"#),
            .groupInvitationsChanged(invitationsRevision: 8))
        let msgID = UUID()
        XCTAssertEqual(
            ChatForegroundEvent.decode(
                #"{"event":"delivery_status","message_id":"\#(msgID.uuidString.lowercased())","state":"delivered","accepted_at_ms":1234}"#
            ),
            .deliveryStatus(messageID: msgID, state: "delivered", acceptedAtMs: 1234))
        XCTAssertNil(
            ChatForegroundEvent.decode(#"{"event":"group_invitations_changed","invitations_revision":-1}"#))
        XCTAssertNil(
            ChatForegroundEvent.decode(#"{"event":"delivery_status","message_id":"BAD","state":"delivered"}"#))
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

    private func makeClaim(
        peer: UUID, deviceID: UUID, pub: KeyPublication, requestID: UUID = UUID()
    ) -> ClaimedKeys {
        ClaimedKeys(
            request_id: requestID, user_id: peer, device_id: deviceID, signal_device_id: 1,
            registration_id: pub.registration_id, identity_key: pub.identity_key,
            signed: pub.signed, one_time: pub.one_time.first, last_resort_kem: pub.last_resort_kem)
    }

    func testNSEInlineFlushCoalescesTrustedReceiptsClosesSQLiteFirstAndRespectsUntrustedGate() async throws {
        StubURLProtocol.reset()
        defer { StubURLProtocol.reset() }
        let alice = UUID()
        let bob = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let expiresMs = UInt64(nowMs) + 86_400_000
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("fix-nse-flush-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }

        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]

        let aliceVault = try MessageVault(account: alice, directory: root)
        let bobVault = try MessageVault(account: bob, directory: root)
        defer {
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased()))
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)

        let bobPub = try bobCore.keys.publication(now: nowMs)
        let alicePub = try aliceCore.keys.publication(now: nowMs)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: reqID,
            response: makeClaim(peer: bob, deviceID: bobCore.device.id, pub: bobPub, requestID: reqID))

        let aliceCert = try makeCertificate(
            senderUUID: alice, identityPub: try PublicKey(alicePub.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        let bobCert = try makeCertificate(
            senderUUID: bob, identityPub: try PublicKey(bobPub.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        try aliceCore.keys.saveSenderCertificate(aliceCert, expiresMs: expiresMs, serverNowMs: nowMs)
        try bobCore.keys.saveSenderCertificate(bobCert, expiresMs: expiresMs, serverNowMs: nowMs)

        try aliceVault.transaction {
            try aliceVault.put("local", "registered-device", Data(aliceCore.device.id.uuidString.lowercased().utf8))
            try aliceVault.put("local", "initialized", Data([1]))
            try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bob)
        }
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "initialized", Data([1]))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
        }

        // Send 1 Alice -> Bob message so Bob has a live Double Ratchet session + pinned peer-device.
        let helloID = UUID()
        let routed = try aliceCore.queue(
            id: helloID, peer: bob, text: "Hello", createdAt: nowMs, now: nowMs, senderName: "Alice")
        let wire = RoutedMessage.Received(
            id: helloID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs),
            cipher_type: 4, ciphertext: routed.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: nowMs)
        _ = try bobCore.receiveIncoming(wire, account: bob, now: nowMs)

        let untrustedPeer = UUID()
        let trustedMsg2 = UUID()
        let untrustedMsg = UUID()
        let directAck1 = UUID()
        let directAck2 = UUID()
        try bobVault.transaction {
            try bobCore.journal.queueSealedDeliveryReceiptInTransaction(id: trustedMsg2, peer: alice)
            try bobCore.journal.queueSealedDeliveryReceiptInTransaction(id: untrustedMsg, peer: untrustedPeer)
            try bobVault.put("receipt", directAck1.uuidString.lowercased(), Data([1]))
            try bobVault.put("receipt", directAck2.uuidString.lowercased(), Data([1]))
        }
        // Close fixture SQLite handles so NSE opens and closes its own handle before HTTPS.
        try? aliceVault.close()
        try? bobVault.close()

        let grant = NotificationGrant(account: bob, epoch: UUID(), key: bobKey)
        final class BoolBox: @unchecked Sendable {
            private let lock = NSLock()
            private var storage = false
            var value: Bool {
                get { lock.withLock { storage } }
                set { lock.withLock { storage = newValue } }
            }
        }
        let sqliteCheckPassed = BoolBox()
        StubURLProtocol.handler = { req in
            let path = req.url?.path ?? ""
            if path == "/v1/notifications/sealed-receipt" {
                return (200, Data(#"{"state":"accepted"}"#.utf8))
            }
            if path == "/v1/notifications/receipts" {
                let body = self.requestBodyData(req)
                let obj = (try? JSONSerialization.jsonObject(with: body) as? [String: Any]) ?? [:]
                let ids = obj["message_ids"] as? [String] ?? []
                let resp = try JSONSerialization.data(withJSONObject: ["acknowledged_ids": ids])
                return (200, resp)
            }
            return (404, Data())
        }

        // 1. Low budget (<4s) skips network completely and leaves rows queued.
        let skipped = await NotificationServiceReceiptFlush.flushInlineDeliveryReceipts(
            grant: grant,
            root: root,
            baseEndpoint: URL(string: "https://api.test.vipi")!,
            remainingBudgetSeconds: 2.5,
            trustRoots: trustRoots,
            nowMs: nowMs,
            sessionFactory: { Self.makeStubSession() }
        )
        XCTAssertTrue(skipped.skippedForBudget)
        XCTAssertTrue(StubURLProtocol.snapshot().isEmpty)

        // 2. Sufficient budget flushes ONE coalesced sealed POST for Alice + ONE batch receipt ACK
        //    with ZERO SQLite handles open during Phase B HTTP.
        let flushed = await NotificationServiceReceiptFlush.flushInlineDeliveryReceipts(
            grant: grant,
            root: root,
            baseEndpoint: URL(string: "https://api.test.vipi")!,
            remainingBudgetSeconds: 10.0,
            trustRoots: trustRoots,
            nowMs: nowMs,
            sessionFactory: { Self.makeStubSession() },
            onBeforeNetworkRequest: {
                // Verify we can acquire an immediate write transaction without SQLITE_BUSY!
                let checkVault = try? MessageVault(account: bob, directory: root, previewKey: bobKey)
                defer { try? checkVault?.close() }
                sqliteCheckPassed.value = (try? checkVault?.transaction { true }) == true
            }
        )
        XCTAssertTrue(sqliteCheckPassed.value)
        XCTAssertFalse(flushed.skippedForBudget)
        XCTAssertEqual(flushed.sealedSent, 1)
        // helloID (queued by receiveIncoming) + directAck1 + directAck2 = 3 server ACKs in 1 batch!
        XCTAssertEqual(flushed.serverAcked, 3)
        let paths = StubURLProtocol.snapshot().compactMap { $0.url?.path }
        XCTAssertEqual(paths, ["/v1/notifications/sealed-receipt", "/v1/notifications/receipts"])

        // Trusted Alice receipts drained; untrusted peer receipt MUST remain untouched!
        let verifyVault = try MessageVault(account: bob, directory: root, previewKey: bobKey)
        defer { try? verifyVault.close() }
        let verifyCore = try MessagingCore(vault: verifyVault, trustRoots: trustRoots)
        let remaining = try verifyCore.journal.pendingSealedDeliveryReceipts()
        XCTAssertNil(remaining[alice])
        XCTAssertEqual(remaining[untrustedPeer], [untrustedMsg])
        XCTAssertTrue(try verifyCore.journal.pendingReceipts().isEmpty)
    }

    func testBatchReceiptFlushFallsBackOn404AndRetainsRowsOn503() async throws {
        StubURLProtocol.reset()
        defer { StubURLProtocol.reset() }
        let id1 = UUID()
        let id2 = UUID()
        let device = DeviceCredential(id: UUID(), secret: "secret")

        StubURLProtocol.handler = { req in
            let path = req.url?.path ?? ""
            if path == "/v1/notifications/receipts" { return (404, Data()) }
            return (200, Data(#"{"state":"delivered"}"#.utf8))
        }
        let fallbackAcked = await NotificationServiceReceiptFlush.postBatchServerReceipts(
            ids: [id1, id2],
            device: device,
            baseEndpoint: URL(string: "https://api.test.vipi")!,
            session: makeStubSession()
        )
        XCTAssertEqual(Set(fallbackAcked), Set([id1, id2]))
        let fallbackPaths = StubURLProtocol.snapshot().compactMap { $0.url?.path }
        XCTAssertEqual(
            fallbackPaths,
            [
                "/v1/notifications/receipts",
                "/v1/messages/\(id1.uuidString.lowercased())/receipt",
                "/v1/messages/\(id2.uuidString.lowercased())/receipt"
            ])

        StubURLProtocol.reset()
        StubURLProtocol.handler = { _ in (503, Data()) }
        let failedAcked = await NotificationServiceReceiptFlush.postBatchServerReceipts(
            ids: [id1, id2],
            device: device,
            baseEndpoint: URL(string: "https://api.test.vipi")!,
            session: makeStubSession()
        )
        XCTAssertTrue(failedAcked.isEmpty)
    }

    @MainActor func testInviterLabelFormatting() {
        let full = ChatProfile(id: UUID(), username: "arjun", display_name: "Arjun Mehta")
        let handleOnly = ChatProfile(id: UUID(), username: "arjun", display_name: "  ")
        let nameOnly = ChatProfile(id: UUID(), username: "", display_name: "Maya")
        XCTAssertEqual(HomeGroupInvitationsSection.inviterLabel(for: full), "Arjun Mehta (@arjun)")
        XCTAssertEqual(HomeGroupInvitationsSection.inviterLabel(for: handleOnly), "@arjun")
        XCTAssertEqual(HomeGroupInvitationsSection.inviterLabel(for: nameOnly), "Maya")
        XCTAssertNil(HomeGroupInvitationsSection.inviterLabel(for: nil))
    }

    func testNSEGroupInviteEnrichmentUsesDeviceSecretEndpointWithoutBearerAuth() async throws {
        StubURLProtocol.reset()
        defer { StubURLProtocol.reset() }
        let alice = UUID()
        let bob = UUID()
        let groupID = UUID()
        let inviteID = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("fix-nse-invite-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }

        let bobVault = try MessageVault(account: bob, directory: root)
        defer { KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased()) }
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased()))
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: [])
        let bobDevice = bobCore.device
        let aliceContact = try JSONSerialization.data(
            withJSONObject: ["display_name": "Alice", "username": "alice"])
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobDevice.id.uuidString.lowercased().utf8))
            try bobVault.put("contact", alice.uuidString.lowercased(), aliceContact)
        }
        try? bobVault.close()
        let grant = NotificationGrant(account: bob, epoch: UUID(), key: bobKey)

        // 1. Nil entityID returns fallback with zero network requests.
        let nilResult = await NotificationServiceReceiptFlush.enrichGroupInviteNotification(
            entityID: nil,
            grant: grant,
            root: root,
            baseEndpoint: URL(string: "https://api.test.vipi")!,
            trustRoots: [],
            nowMs: nowMs,
            sessionFactory: { Self.makeStubSession() }
        )
        XCTAssertEqual(nilResult.body, NotificationTaxonomy.fallbackBody(for: .groupInvite))
        XCTAssertNil(nilResult.invitationID)
        XCTAssertTrue(StubURLProtocol.snapshot().isEmpty)

        // 2. Valid entityID calls GET /v1/notifications/group-invite/{id} with device-secret auth only.
        final class BoolBox: @unchecked Sendable {
            private let lock = NSLock()
            private var storage = false
            var value: Bool {
                get { lock.withLock { storage } }
                set { lock.withLock { storage = newValue } }
            }
        }
        let sqliteClosed = BoolBox()
        let inviteJSON = try JSONSerialization.data(withJSONObject: [
            "id": inviteID.uuidString.lowercased(),
            "group_id": groupID.uuidString.lowercased(),
            "title": "Weekend Trip",
            "invited_by": alice.uuidString.lowercased(),
            "created_at_ms": nowMs,
            "expires_at": "2027-01-01T00:00:00+00:00",
            "epoch": 1
        ])
        StubURLProtocol.handler = { req in
            if req.url?.path == "/v1/notifications/group-invite/\(inviteID.uuidString.lowercased())" {
                return (200, inviteJSON)
            }
            return (404, Data())
        }
        let enriched = await NotificationServiceReceiptFlush.enrichGroupInviteNotification(
            entityID: inviteID,
            grant: grant,
            root: root,
            baseEndpoint: URL(string: "https://api.test.vipi")!,
            trustRoots: [],
            nowMs: nowMs,
            sessionFactory: { Self.makeStubSession() },
            onBeforeNetworkRequest: {
                let checkVault = try? MessageVault(account: bob, directory: root, previewKey: bobKey)
                defer { try? checkVault?.close() }
                sqliteClosed.value = (try? checkVault?.transaction { true }) == true
            }
        )
        XCTAssertTrue(sqliteClosed.value)
        XCTAssertEqual(enriched.invitationID, inviteID)
        XCTAssertEqual(enriched.body, "Alice invited you to Weekend Trip")
        let reqs = StubURLProtocol.snapshot()
        XCTAssertEqual(reqs.count, 1)
        XCTAssertEqual(reqs[0].httpMethod, "GET")
        XCTAssertEqual(
            reqs[0].url?.path, "/v1/notifications/group-invite/\(inviteID.uuidString.lowercased())")
        XCTAssertNil(reqs[0].value(forHTTPHeaderField: "Authorization"))
        XCTAssertEqual(
            reqs[0].value(forHTTPHeaderField: "X-Vipi-Device-ID"),
            bobDevice.id.uuidString.lowercased())
        XCTAssertEqual(reqs[0].value(forHTTPHeaderField: "X-Vipi-Device-Secret"), bobDevice.secret)

        // 3. 404 returns safe fallback copy.
        StubURLProtocol.reset()
        StubURLProtocol.handler = { _ in (404, Data(#"{"error":"invitation_not_found"}"#.utf8)) }
        let missing = await NotificationServiceReceiptFlush.enrichGroupInviteNotification(
            entityID: inviteID,
            grant: grant,
            root: root,
            baseEndpoint: URL(string: "https://api.test.vipi")!,
            trustRoots: [],
            nowMs: nowMs,
            sessionFactory: { Self.makeStubSession() }
        )
        XCTAssertEqual(missing.body, NotificationTaxonomy.fallbackBody(for: .groupInvite))
        XCTAssertFalse(missing.decryptedTitle)
    }
}
