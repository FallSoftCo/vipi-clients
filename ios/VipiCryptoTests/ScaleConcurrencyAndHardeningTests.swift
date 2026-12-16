import CryptoKit
import Foundation
import LibSignalClient
import UIKit
import UserNotifications
import VipiCore
import WebKit
import XCTest
@testable import Vipi

private final class ScaleMockURLProtocol: URLProtocol, @unchecked Sendable {
    struct Reply: Sendable {
        let statusCode: Int
        let headers: [String: String]
        let chunks: [Data]
        let delayMs: UInt64
        let redirectLocation: String?

        init(
            statusCode: Int = 200,
            headers: [String: String] = ["Content-Type": "application/json"],
            body: Data = Data(),
            chunks: [Data]? = nil,
            delayMs: UInt64 = 0,
            redirectLocation: String? = nil
        ) {
            self.statusCode = statusCode
            self.headers = headers
            self.chunks = chunks ?? (body.isEmpty ? [] : [body])
            self.delayMs = delayMs
            self.redirectLocation = redirectLocation
        }
    }

    final class Box: @unchecked Sendable {
        private let lock = NSLock()
        var handler: (@Sendable (URLRequest, Data) -> Reply)?
        func set(_ handler: (@Sendable (URLRequest, Data) -> Reply)?) {
            lock.withLock { self.handler = handler }
        }
        func invoke(_ request: URLRequest, body: Data) -> Reply {
            let h = lock.withLock { handler }
            return h?(request, body) ?? Reply(statusCode: 500)
        }
    }

    static let box = Box()
    private var cancelled = false

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    private static func readBody(_ request: URLRequest) -> Data {
        if let direct = request.httpBody { return direct }
        guard let stream = request.httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var out = Data()
        var buf = [UInt8](repeating: 0, count: 8192)
        while stream.hasBytesAvailable {
            let n = stream.read(&buf, maxLength: buf.count)
            if n <= 0 { break }
            out.append(buf, count: n)
        }
        return out
    }

    override func startLoading() {
        let req = request
        let body = Self.readBody(req)
        let reply = Self.box.invoke(req, body: body)
        let url = req.url ?? URL(string: "https://api.mambovipi.app")!
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            guard let self else { return }
            if reply.delayMs > 0 {
                Thread.sleep(forTimeInterval: Double(reply.delayMs) / 1_000.0)
            }
            if self.cancelled { return }
            if let loc = reply.redirectLocation, let next = URL(string: loc) {
                var headers = reply.headers
                headers["Location"] = loc
                let resp = HTTPURLResponse(
                    url: url, statusCode: reply.statusCode, httpVersion: "HTTP/1.1", headerFields: headers)!
                self.client?.urlProtocol(self, wasRedirectedTo: URLRequest(url: next), redirectResponse: resp)
                if !self.cancelled {
                    self.client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
                    self.client?.urlProtocolDidFinishLoading(self)
                }
                return
            }
            let resp = HTTPURLResponse(
                url: url, statusCode: reply.statusCode, httpVersion: "HTTP/1.1", headerFields: reply.headers)!
            self.client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
            for chunk in reply.chunks {
                if self.cancelled { return }
                self.client?.urlProtocol(self, didLoad: chunk)
            }
            if !self.cancelled {
                self.client?.urlProtocolDidFinishLoading(self)
            }
        }
    }

    override func stopLoading() {
        cancelled = true
    }
}

final class ScaleConcurrencyAndHardeningTests: XCTestCase {
    private func makeTempVault(account: UUID = UUID()) throws -> (MessageVault, URL) {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("vipi-scale-\(UUID())")
        let vault = try MessageVault(account: account, directory: dir)
        return (vault, dir)
    }

    private func cleanupVault(_ vault: MessageVault, dir: URL) {
        try? vault.close()
        try? FileManager.default.removeItem(at: dir)
        KeychainStore.delete(account: "messages-" + vault.account.uuidString.lowercased())
    }

    // MARK: - 1. MessageVault Read/Write Separation, Validation & 2,000-Message Scale Benchmark

    func testMessageVaultReadOnlyEnforcementAndIncrementalVacuum() throws {
        let (vault, dir) = try makeTempVault()
        defer { cleanupVault(vault, dir: dir) }

        try vault.writeTransaction {
            try vault.put("local", "hello", Data("world".utf8))
        }
        let readBack = try vault.readTransaction {
            try vault.get("local", "hello")
        }
        XCTAssertEqual(readBack, Data("world".utf8))

        // Writes inside readTransaction MUST fail with readOnlyTransaction.
        XCTAssertThrowsError(
            try vault.readTransaction {
                try vault.put("local", "illegal", Data([1]))
            }
        ) { error in
            guard case MessageVault.Failure.readOnlyTransaction = error else {
                return XCTFail("Expected readOnlyTransaction, got \(error)")
            }
        }
        XCTAssertThrowsError(
            try vault.readTransaction {
                try vault.remove("local", "hello")
            }
        ) { error in
            guard case MessageVault.Failure.readOnlyTransaction = error else {
                return XCTFail("Expected readOnlyTransaction, got \(error)")
            }
        }

        // Fast ASCII kind validation rejects empty, uppercase, symbols, and >48 bytes.
        for badKind in ["", "Upper", "has_underscore", "has.dot", "a/b", String(repeating: "a", count: 49)] {
            XCTAssertThrowsError(
                try vault.readTransaction {
                    _ = try vault.get(badKind, "k")
                }
            ) { error in
                guard case MessageVault.Failure.invalidRecord = error else {
                    return XCTFail("Expected invalidRecord for bad kind '\(badKind)', got \(error)")
                }
            }
        }

        try vault.incrementalVacuum(pages: 4)
    }

    func testGroupsStore2000MessageScaleMonotonicWatermarkAndFullDeleteCleanup() async throws {
        let account = UUID()
        let peer = UUID()
        let groupID = UUID()
        let (vault, dir) = try makeTempVault(account: account)
        defer { cleanupVault(vault, dir: dir) }

        let store = GroupsStore(vault: vault)
        let baseTs: Int64 = 1_700_000_000_000
        let totalMessages = 2_000
        var ids: [UUID] = []
        ids.reserveCapacity(totalMessages)

        try vault.writeTransaction {
            for i in 0..<totalMessages {
                let id = UUID()
                ids.append(id)
                let msg = GroupMessage(
                    id: id,
                    groupID: groupID,
                    epoch: 1,
                    membershipRevision: 1,
                    sender: i % 3 == 0 ? account : peer,
                    text: "Scale message #\(i)",
                    createdAt: baseTs + Int64(i) * 1000,
                    delivery: i % 3 == 0 ? .accepted : .received
                )
                try store.saveMessageInTransaction(msg)
            }
        }

        // Paginated read fetches only 50 newest messages and provides a cursor for older pages.
        let page1 = try store.historyPageWithCursor(group: groupID, before: nil, limit: 50)
        XCTAssertEqual(page1.messages.count, 50)
        XCTAssertTrue(page1.hasMore)
        XCTAssertNotNil(page1.nextCursor)
        XCTAssertEqual(page1.messages.first?.id, ids.last)

        let page2 = try store.historyPageWithCursor(group: groupID, before: page1.nextCursor, limit: 50)
        XCTAssertEqual(page2.messages.count, 50)
        XCTAssertTrue(Set(page1.messages.map(\.id)).isDisjoint(with: Set(page2.messages.map(\.id))))

        // Mark all 2,000 messages read — preferences record MUST stay tiny (< 2 KB, not 74 KB / 2 MiB!).
        let markStart = CFAbsoluteTimeGetCurrent()
        try store.markRead(groupID, visible: Set(ids))
        let markElapsedMs = (CFAbsoluteTimeGetCurrent() - markStart) * 1000.0
        XCTAssertLessThan(markElapsedMs, 5000.0)

        let rawPrefs = try XCTUnwrap(
            try vault.readTransaction {
                try vault.get("group-preferences", groupID.uuidString.lowercased())
            })
        XCTAssertLessThan(
            rawPrefs.count, 2_048,
            "Monotonic read watermark must stay bounded (< 2 KB) after 2,000 read messages; got \(rawPrefs.count) bytes"
        )
        XCTAssertEqual(try store.unread(groupID, account: account), 0)

        // Append 3 new unread messages and verify O(1 + unread) unread count and GroupInboxSummary latency.
        try vault.writeTransaction {
            for j in 0..<3 {
                let msg = GroupMessage(
                    id: UUID(),
                    groupID: groupID,
                    epoch: 1,
                    membershipRevision: 1,
                    sender: peer,
                    text: "Fresh unread \(j)",
                    createdAt: baseTs + Int64(totalMessages + j) * 1000,
                    delivery: .received
                )
                try store.saveMessageInTransaction(msg)
            }
        }

        let summaryStart = CFAbsoluteTimeGetCurrent()
        let unreadCount = try store.unread(groupID, account: account)
        let summary = try await GroupInboxSummary.load(vault, group: groupID)
        let summaryElapsedMs = (CFAbsoluteTimeGetCurrent() - summaryStart) * 1000.0

        XCTAssertEqual(unreadCount, 3)
        XCTAssertEqual(summary.latest?.line, "Fresh unread 2")
        XCTAssertLessThan(
            summaryElapsedMs, 250.0,
            "GroupInboxSummary + unread on 2,003-message group must be O(1 + unread), took \(summaryElapsedMs)ms")

        // Backwards-compatible decode of legacy `readIDs` JSON.
        let legacyID = ids[10]
        let legacyJSON = Data("{\"draft\":\"hi\",\"readIDs\":[\"\(legacyID.uuidString)\"]}".utf8)
        let decodedLegacy = try JSONDecoder().decode(GroupLocalPreferences.self, from: legacyJSON)
        XCTAssertTrue(decodedLegacy.isRead(id: legacyID, createdAt: baseTs + 10_000))
        XCTAssertEqual(decodedLegacy.draft, "hi")
        let reencoded = try JSONEncoder().encode(decodedLegacy)
        XCTAssertFalse(String(decoding: reencoded, as: UTF8.self).contains("readIDs"))

        // Verify deleteGroup purges all group-owned records including translations & control tables.
        let groupKey = groupID.uuidString.lowercased()
        let sampleRenderID = GroupMessage(
            id: ids[0], groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer, text: "x",
            createdAt: baseTs, delivery: .received
        ).renderID
        let translationPrefix = SHA256.hash(data: Data(sampleRenderID.utf8)).map { String(format: "%02x", $0) }.joined()
        let heldControlID = UUID().uuidString.lowercased()
        let heldControlJSON = try JSONSerialization.data(withJSONObject: ["item": ["group_id": groupKey]])
        try vault.writeTransaction {
            try vault.put("full-message-translation", "\(translationPrefix)/k1", Data("t".utf8))
            try vault.put("group-approved", groupKey, Data([1]))
            try vault.put("group-control-pending", "\(groupKey)/c1", Data([1]))
            try vault.put("group-logical", "\(groupKey)/l1", Data([1]))
            try vault.put("group-quarantine", "\(groupKey)/q1", Data([1]))
            try vault.put("group-held-control", heldControlID, heldControlJSON)
            try vault.put("group-active", "ids", JSONEncoder().encode([groupID]))
        }
        try GroupsStore.deleteGroup(vault, group: groupID)
        try vault.readTransaction {
            XCTAssertNil(try vault.get("full-message-translation", "\(translationPrefix)/k1"))
            XCTAssertNil(try vault.get("group-approved", groupKey))
            XCTAssertNil(try vault.get("group-control-pending", "\(groupKey)/c1"))
            XCTAssertNil(try vault.get("group-logical", "\(groupKey)/l1"))
            XCTAssertNil(try vault.get("group-quarantine", "\(groupKey)/q1"))
            XCTAssertNil(try vault.get("group-held-control", heldControlID))
            XCTAssertTrue(try vault.pageIDs("group-message", prefix: groupKey + "/", before: nil, limit: 10).isEmpty)
            XCTAssertTrue(try vault.pageIDs("group-queued", prefix: groupKey + "/", before: nil, limit: 10).isEmpty)
        }
    }

    func testPruneCallSignalsIsIndexedAndFastWith2000DirectMessages() throws {
        let account = UUID()
        let peer = UUID()
        let (vault, dir) = try makeTempVault(account: account)
        defer { cleanupVault(vault, dir: dir) }

        let journal = MessageJournal(vault: vault)
        let now: Int64 = 1_700_000_000_000
        let callA = UUID()
        let callB = UUID()

        try vault.writeTransaction {
            for i in 0..<2_000 {
                let id = UUID()
                let draft = DraftChat(
                    id: id, recipient: peer, text: "Direct message \(i)", createdAt: now + Int64(i),
                    state: "queued")
                try vault.put("draft", id.uuidString.lowercased(), JSONEncoder().encode(draft))
            }
        }
        for i in 0..<4 {
            try journal.saveDraft(
                id: UUID(), recipient: peer, text: "Call A \(i)", createdAt: now + 10_000 + Int64(i), now: now,
                callSignal: .makeRinging(callID: callA, sentAtMs: now))
            try journal.saveDraft(
                id: UUID(), recipient: peer, text: "Call B \(i)", createdAt: now + 20_000 + Int64(i), now: now,
                callSignal: .makeRinging(callID: callB, sentAtMs: now))
        }

        let start = CFAbsoluteTimeGetCurrent()
        try journal.pruneCallSignals(forCallID: callA)
        let elapsedMs = (CFAbsoluteTimeGetCurrent() - start) * 1000.0
        XCTAssertLessThan(
            elapsedMs, 150.0,
            "Indexed call signal pruning with 2,000 unrelated messages must stay fast O(k), took \(elapsedMs)ms")

        let remainingIndexA = try vault.readTransaction {
            try vault.pageIDs("call-signal-index", prefix: callA.uuidString.lowercased() + "/", before: nil, limit: 20)
        }
        let remainingIndexB = try vault.readTransaction {
            try vault.pageIDs("call-signal-index", prefix: callB.uuidString.lowercased() + "/", before: nil, limit: 20)
        }
        let totalDrafts = try vault.readTransaction { try vault.ids("draft").count }
        XCTAssertTrue(remainingIndexA.isEmpty)
        XCTAssertEqual(remainingIndexB.count, 4)
        XCTAssertEqual(totalDrafts, 2_004)
    }

    // MARK: - 2. BoundedHTTPClient Chunked Streaming, Redirect Refusal & Byte Cap

    private final class StreamChunkBox: @unchecked Sendable {
        private let lock = NSLock()
        private var data = Data()
        func append(_ chunk: Data) { lock.withLock { data.append(chunk) } }
        func snapshot() -> Data { lock.withLock { data } }
    }

    func testBoundedHTTPClientChunkedStreamingCapsAndRedirectRefusal() async throws {
        defer { ScaleMockURLProtocol.box.set(nil) }
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [ScaleMockURLProtocol.self]
        let session = URLSession(configuration: config)
        defer { session.invalidateAndCancel() }

        // Multi-chunk streaming reassembly.
        ScaleMockURLProtocol.box.set { _, _ in
            ScaleMockURLProtocol.Reply(
                statusCode: 200,
                headers: ["Content-Type": "application/json"],
                chunks: [Data("{\"ok\":".utf8), Data("true}".utf8)])
        }
        let req = URLRequest(url: URL(string: "https://api.mambovipi.app/v1/health")!)
        let (okData, okResp) = try await BoundedHTTPClient.data(for: req, using: session, maxBytes: 1024)
        XCTAssertEqual(okResp.statusCode, 200)
        XCTAssertEqual(okData, Data("{\"ok\":true}".utf8))

        // Redirect refusal returns the 302 response directly without following Location.
        ScaleMockURLProtocol.box.set { _, _ in
            ScaleMockURLProtocol.Reply(
                statusCode: 302,
                redirectLocation: "https://evil.example/steal")
        }
        let (_, redirectedResp) = try await BoundedHTTPClient.data(for: req, using: session, maxBytes: 1024)
        XCTAssertEqual(redirectedResp.statusCode, 302)

        // Cumulative streamed chunks exceeding maxBytes fail with responseTooLarge.
        ScaleMockURLProtocol.box.set { _, _ in
            ScaleMockURLProtocol.Reply(
                statusCode: 200,
                chunks: [Data(repeating: 0x41, count: 600), Data(repeating: 0x42, count: 600)])
        }
        do {
            _ = try await BoundedHTTPClient.data(for: req, using: session, maxBytes: 1000)
            XCTFail("Expected responseTooLarge error")
        } catch let err as BoundedHTTPClient.Failure {
            XCTAssertEqual(err, .responseTooLarge)
        }

        // Pre-body Content-Length exceeding maxBytes fails fast.
        ScaleMockURLProtocol.box.set { _, _ in
            ScaleMockURLProtocol.Reply(
                statusCode: 200,
                headers: ["Content-Length": "50000"],
                body: Data("small".utf8))
        }
        do {
            _ = try await BoundedHTTPClient.data(for: req, using: session, maxBytes: 1000)
            XCTFail("Expected responseTooLarge error on oversized Content-Length")
        } catch let err as BoundedHTTPClient.Failure {
            XCTAssertEqual(err, .responseTooLarge)
        }

        // Chunked streaming computes SHA-256 directly on streamed chunks without buffering whole file.
        let payload = Data("chunk-1-".utf8) + Data("chunk-2-".utf8)
        let expectedSHA = SHA256.hash(data: payload).map { String(format: "%02x", $0) }.joined()
        ScaleMockURLProtocol.box.set { _, _ in
            ScaleMockURLProtocol.Reply(
                statusCode: 200,
                chunks: [Data("chunk-1-".utf8), Data("chunk-2-".utf8)])
        }
        let box = StreamChunkBox()
        let streamed = try await BoundedHTTPClient.stream(
            for: req,
            using: session,
            maxBytes: 1024,
            validateResponse: { $0.statusCode == 200 },
            onChunk: { chunk in box.append(chunk) }
        )
        XCTAssertTrue(streamed.streamed)
        XCTAssertEqual(streamed.response.statusCode, 200)
        let received = box.snapshot()
        XCTAssertEqual(received, payload)
        XCTAssertEqual(SHA256.hash(data: received).map { String(format: "%02x", $0) }.joined(), expectedSHA)
    }

    // MARK: - 3. ForegroundEvents Full Jitter, Healthy Spread & Retry-After

    @MainActor
    func testForegroundEventsAntiThunderingHerdAndRetryAfterParsing() {
        let now = Date(timeIntervalSince1970: 1_797_249_600)  // 2026-12-14T12:00:00Z
        func makeHTTP(status: Int, retryAfter: String?) -> HTTPURLResponse {
            HTTPURLResponse(
                url: URL(string: "https://api.mambovipi.app/v1/events")!,
                statusCode: status,
                httpVersion: "HTTP/1.1",
                headerFields: retryAfter.map { ["Retry-After": $0] })!
        }
        XCTAssertEqual(ServiceFailure.parseRetryAfter(makeHTTP(status: 429, retryAfter: "15"), now: now), 15)
        XCTAssertEqual(ServiceFailure.parseRetryAfter(makeHTTP(status: 503, retryAfter: "999"), now: now), 300)
        XCTAssertEqual(ServiceFailure.parseRetryAfter(makeHTTP(status: 429, retryAfter: "-5"), now: now), 0)
        XCTAssertNil(ServiceFailure.parseRetryAfter(makeHTTP(status: 200, retryAfter: "15"), now: now))
        XCTAssertNil(ServiceFailure.parseRetryAfter(makeHTTP(status: 429, retryAfter: "not-a-date"), now: now))
        let httpDate = ServiceFailure.parseRetryAfter(
            makeHTTP(status: 429, retryAfter: "Mon, 14 Dec 2026 12:00:45 GMT"), now: now)
        XCTAssertNotNil(httpDate)
        XCTAssertEqual(httpDate ?? -1, 45, accuracy: 1.0)

        // Full jitter: [0, min(60, 2^k)]
        XCTAssertEqual(
            ForegroundEvents.reconnectDelay(failures: 1, healthyDuration: .zero, retryAfter: nil, unitRandom: 0.0), 0.0)
        XCTAssertEqual(
            ForegroundEvents.reconnectDelay(failures: 1, healthyDuration: .zero, retryAfter: nil, unitRandom: 1.0), 2.0)
        XCTAssertEqual(
            ForegroundEvents.reconnectDelay(failures: 4, healthyDuration: .zero, retryAfter: nil, unitRandom: 0.5), 8.0)
        XCTAssertEqual(
            ForegroundEvents.reconnectDelay(failures: 10, healthyDuration: .zero, retryAfter: nil, unitRandom: 1.0),
            60.0)

        // Healthy disconnect (>= 30s) MUST spread across [2s, 15s] instead of reconnecting at 0s simultaneously.
        let healthyMin = ForegroundEvents.reconnectDelay(
            failures: 0, healthyDuration: .seconds(45), retryAfter: nil, unitRandom: 0.0)
        let healthyMax = ForegroundEvents.reconnectDelay(
            failures: 0, healthyDuration: .seconds(45), retryAfter: nil, unitRandom: 1.0)
        XCTAssertEqual(healthyMin, 2.0, accuracy: 0.01)
        XCTAssertEqual(healthyMax, 15.0, accuracy: 0.01)

        // 429/503 Retry-After honored with [0, 3s] spread.
        let rateLimited = ForegroundEvents.reconnectDelay(
            failures: 1, healthyDuration: .zero, retryAfter: 12.0, unitRandom: 0.5)
        XCTAssertEqual(rateLimited, 13.5, accuracy: 0.01)
    }

    // MARK: - 4. NotificationServiceProcessor Concurrent Push Race & Jetsam Guard

    func testNotificationServiceProcessorConcurrentPushesDeliverExactIndependentContent() async throws {
        defer { ScaleMockURLProtocol.box.set(nil) }
        let alice = UUID(), bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("nse-concurrent-\(UUID())")
        let aliceDir = root.appendingPathComponent("alice")
        let bobDir = root.appendingPathComponent("bob")
        let aliceVault = try MessageVault(account: alice, directory: aliceDir)
        let bobVault = try MessageVault(account: bob, directory: bobDir)
        defer {
            try? aliceVault.close()
            try? bobVault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let bobPub = try bobCore.keys.publication(now: now, count: 1)
        let req1 = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: req1,
            response: ClaimedKeys(
                request_id: req1, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: try XCTUnwrap(bobPub.one_time.first)))

        let alicePub = try aliceCore.keys.publication(now: now, count: 1)
        let req2 = UUID()
        _ = try bobCore.keys.establish(
            peer: alice, requestID: req2,
            response: ClaimedKeys(
                request_id: req2, user_id: alice, device_id: aliceCore.device.id, signal_device_id: 1,
                registration_id: alicePub.registration_id, identity_key: alicePub.identity_key,
                signed: alicePub.signed, one_time: try XCTUnwrap(alicePub.one_time.first)))

        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -5))
        try aliceVault.transaction { try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bob) }
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
        }
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased()))
        let grant = NotificationGrant(account: bob, epoch: consent.epoch, key: bobKey)

        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]

        // Complete an initial 1-roundtrip Signal handshake so Alice -> Bob messages use an established
        // Whisper session (type 2), letting concurrent pushes arrive & decrypt in any order!
        let initOut = try aliceCore.queue(
            id: UUID(), peer: bob, text: "Handshake init", createdAt: now - 5_000, now: now)
        let initRec = RoutedMessage.Received(
            id: initOut.envelope.id,
            sender_id: alice,
            sender_device_id: initOut.senderDevice,
            recipient_device_id: initOut.recipientDevice,
            created_at: iso.string(from: Date(timeIntervalSince1970: Double(initOut.envelope.createdAt) / 1000.0)),
            cipher_type: initOut.envelope.type,
            ciphertext: initOut.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        _ = try bobCore.receiveIncoming(initRec, account: bob, now: now)
        let replyOut = try bobCore.queue(
            id: UUID(), peer: alice, text: "Handshake ack", createdAt: now - 4_000, now: now)
        let replyRec = RoutedMessage.Received(
            id: replyOut.envelope.id,
            sender_id: bob,
            sender_device_id: replyOut.senderDevice,
            recipient_device_id: replyOut.recipientDevice,
            created_at: iso.string(from: Date(timeIntervalSince1970: Double(replyOut.envelope.createdAt) / 1000.0)),
            cipher_type: replyOut.envelope.type,
            ciphertext: replyOut.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        _ = try aliceCore.receiveIncoming(replyRec, account: alice, now: now)

        // Encrypt 3 distinct messages from Alice -> Bob with staggered latencies where all 3 pushes
        // arrive concurrently and are serialized cleanly (`maxConcurrency = 1`) in arrival order;
        // chronological timestamps satisfy `isLatestUnread` and verify zero state clobbering across
        // concurrent invocations.
        var ticketPayloads: [String: (Data, UInt64)] = [:]
        var tickets: [(ticket: String, expectedBody: String)] = []
        let latencies: [UInt64] = [160, 20, 80]
        let createdAtOffsets: [Int64] = [1_000, 2_000, 3_000]

        for idx in 0..<3 {
            let text = "Concurrent push payload #\(idx)"
            let msgID = UUID()
            let routed = try aliceCore.queue(
                id: msgID, peer: bob, text: text, createdAt: now + createdAtOffsets[idx], now: now)
            let ticket = "t\(idx)-" + String(repeating: "x", count: 84)
            let bodyJSON = try JSONSerialization.data(
                withJSONObject: [
                    "id": routed.envelope.id.uuidString.lowercased(),
                    "peer": alice.uuidString.lowercased(),
                    "display_name": "Alice",
                    "accepted_at": Date().timeIntervalSince1970,
                    "messages": [
                        [
                            "id": routed.envelope.id.uuidString.lowercased(),
                            "sender_id": alice.uuidString.lowercased(),
                            "sender_device_id": routed.senderDevice.uuidString.lowercased(),
                            "recipient_device_id": routed.recipientDevice.uuidString.lowercased(),
                            "created_at": iso.string(
                                from: Date(timeIntervalSince1970: Double(routed.envelope.createdAt) / 1000.0)),
                            "cipher_type": routed.envelope.type,
                            "ciphertext": routed.envelope.ciphertext.base64EncodedString()
                        ]
                    ]
                ])
            ticketPayloads[ticket] = (bodyJSON, latencies[idx])
            tickets.append((ticket, text))
        }

        let payloadMap = ticketPayloads
        ScaleMockURLProtocol.box.set { _, body in
            if let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any],
                let ticket = obj["ticket"] as? String,
                let (data, delay) = payloadMap[ticket]
            {
                return ScaleMockURLProtocol.Reply(statusCode: 200, body: data, delayMs: delay)
            }
            return ScaleMockURLProtocol.Reply(statusCode: 404)
        }

        // NotificationAccess expects <root>/<account>/messages.sqlite, which bobVault already created at bobDir/<bob>/.
        try bobVault.close()

        let nseProcessor = NotificationServiceProcessor(
            sessionFactory: {
                let config = URLSessionConfiguration.ephemeral
                config.protocolClasses = [ScaleMockURLProtocol.self]
                return URLSession(configuration: config)
            },
            grantProvider: { grant },
            rootProvider: { bobDir }
        )

        let lock = NSLock()
        var delivered: [Int: (title: String, body: String, calls: Int)] = [:]
        let allDone = expectation(description: "All 3 concurrent pushes delivered independently")
        allDone.expectedFulfillmentCount = 3

        for (idx, item) in tickets.enumerated() {
            let content = UNMutableNotificationContent()
            content.title = "Vipi"
            content.body = "Fallback \(idx)"
            content.userInfo = ["kind": "inbox_changed", "preview": item.ticket]
            let request = UNNotificationRequest(identifier: "req-\(idx)", content: content, trigger: nil)
            nseProcessor.didReceive(request) { result in
                lock.withLock {
                    let prev = delivered[idx]?.calls ?? 0
                    delivered[idx] = (result.title, result.body, prev + 1)
                }
                allDone.fulfill()
            }
        }

        await fulfillment(of: [allDone], timeout: 5.0)
        for (idx, item) in tickets.enumerated() {
            let entry = try XCTUnwrap(lock.withLock { delivered[idx] })
            XCTAssertEqual(entry.calls, 1, "Push \(idx) must deliver exactly once")
            XCTAssertEqual(entry.title, "Alice")
            XCTAssertEqual(entry.body, item.expectedBody)
        }

        // Verify expiration drains ALL concurrent active requests with their own originals.
        ScaleMockURLProtocol.box.set { _, _ in
            ScaleMockURLProtocol.Reply(statusCode: 200, body: Data(), delayMs: 2_000)
        }
        var expiredBodies: [Int: String] = [:]
        let expiredDone = expectation(description: "Both concurrent pushes expire with own fallback")
        expiredDone.expectedFulfillmentCount = 2
        for idx in 0..<2 {
            let content = UNMutableNotificationContent()
            content.body = "Own original \(idx)"
            content.userInfo = ["kind": "inbox_changed", "preview": "exp\(idx)-" + String(repeating: "z", count: 84)]
            let request = UNNotificationRequest(identifier: "exp-\(idx)", content: content, trigger: nil)
            nseProcessor.didReceive(request) { result in
                lock.withLock { expiredBodies[idx] = result.body }
                expiredDone.fulfill()
            }
        }
        nseProcessor.serviceExtensionTimeWillExpire()
        await fulfillment(of: [expiredDone], timeout: 3.0)
        // Give cancelled background tasks a beat to close SQLite handles cleanly before temp dir removal.
        try? await Task.sleep(for: .milliseconds(120))
        XCTAssertEqual(lock.withLock { expiredBodies[0] }, "Own original 0")
        XCTAssertEqual(lock.withLock { expiredBodies[1] }, "Own original 1")
    }

    func testNotificationImmersionJetsamMemoryHeadroomGuard() throws {
        XCTAssertFalse(
            NotificationImmersion.hasSufficientHeadroom(
                requiredBytes: NotificationImmersion.minimumRecognizerHeadroomBytes,
                availableMemoryBytes: { 4 * 1024 * 1024 }))
        XCTAssertTrue(
            NotificationImmersion.hasSufficientHeadroom(
                requiredBytes: NotificationImmersion.minimumRecognizerHeadroomBytes,
                availableMemoryBytes: { 16 * 1024 * 1024 }))
        // Simulator returns 0 (no Jetsam limit); must not falsely block simulator testing.
        XCTAssertTrue(
            NotificationImmersion.hasSufficientHeadroom(
                requiredBytes: NotificationImmersion.minimumTranslationHeadroomBytes,
                availableMemoryBytes: { 0 }))
    }

    // MARK: - 5. Security Hardening: GroupTitleCrypto, SenderLinkPreview & WKContentRuleList

    func testGroupTitleCryptoKeyLengthAndEpochHardening() throws {
        let (vault, dir) = try makeTempVault()
        defer { cleanupVault(vault, dir: dir) }

        let groupID = UUID()
        let shortKey = Data(repeating: 0x11, count: 16)
        XCTAssertThrowsError(try GroupTitleCrypto.encrypt("Hi", keyData: shortKey)) { err in
            XCTAssertEqual(err as? GroupsFailure, .invalidMessage)
        }
        let validKey = GroupTitleCrypto.newKey()
        let encrypted = try GroupTitleCrypto.encrypt("Secret Trip", keyData: validKey)
        XCTAssertEqual(GroupTitleCrypto.decrypt(encrypted, keyData: validKey), "Secret Trip")
        // Truncated ciphertext (< 29 bytes) rejected.
        XCTAssertNil(GroupTitleCrypto.decrypt(Data(repeating: 0x00, count: 12), keyData: validKey))
        // Invalid epoch (< 1) rejected; monotonic epoch guard prevents downgrade.
        XCTAssertThrowsError(
            try GroupTitleCrypto.saveKey(validKey, epoch: 0, for: groupID, in: vault)
        ) { err in
            XCTAssertEqual(err as? GroupsFailure, .invalidMessage)
        }
        try GroupTitleCrypto.saveKey(validKey, epoch: 3, for: groupID, in: vault)
        let otherKey = GroupTitleCrypto.newKey()
        try GroupTitleCrypto.saveKey(otherKey, epoch: 2, for: groupID, in: vault)
        XCTAssertEqual(try GroupTitleCrypto.loadRecord(for: groupID, in: vault)?.key, validKey)
        try GroupTitleCrypto.saveKey(otherKey, epoch: 4, for: groupID, in: vault)
        XCTAssertEqual(try GroupTitleCrypto.loadRecord(for: groupID, in: vault)?.key, otherKey)
    }

    func testSenderLinkPreviewUTF8BoundaryHTMLParsingAndIPv4Policy() async throws {
        // Truncated multi-byte UTF-8 sequence at 128 KB boundary still decodes valid prefix.
        let fullBytes = Data("<html><title>Café ☕️</title></html>".utf8)
        let truncatedBytes = fullBytes.prefix(fullBytes.count - 1)
        XCTAssertNotNil(SenderLinkPreview.decodeUTF8TrimmingIncompleteTail(Data("Hello ".utf8) + Data([0xE2, 0x98])))
        XCTAssertNotNil(SenderLinkPreview.decodeUTF8TrimmingIncompleteTail(truncatedBytes))
        XCTAssertNil(SenderLinkPreview.decodeUTF8TrimmingIncompleteTail(Data([0xFF, 0xFE, 0x00, 0x01, 0x80, 0x90])))

        // IPv4 private/reserved filtering.
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0x0A00_0001))  // 10.0.0.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0x7F00_0001))  // 127.0.0.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0xC0A8_0101))  // 192.168.1.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0xA9FE_A9FE))  // 169.254.169.254
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0xAC10_0001))  // 172.16.0.1
        XCTAssertFalse(SenderLinkPreview.allowedIPv4(0x6440_0001))  // 100.64.0.1
        XCTAssertTrue(SenderLinkPreview.allowedIPv4(0x0101_0101))  // 1.1.1.1

        // End-to-end SenderLinkPreview.load with redirect + og:title + same-host og:image thumbnail.
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: 64, height: 64))
        let imgData = renderer.jpegData(withCompressionQuality: 0.8) { ctx in
            UIColor.systemTeal.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 64, height: 64))
        }
        let htmlBody =
            "<html><head><meta property=\"og:title\" content=\"Tom &amp; Jerry&#39;s &quot;Café&quot;\"><meta property=\"og:image\" content=\"/thumb.jpg\"></head></html>"
        let preview = try await SenderLinkPreview.load(
            URL(string: "https://example.com/start")!,
            resolveAddress: { _ in "93.184.216.34" },
            rawFetch: { url, _, _, _ in
                if url.path == "/start" {
                    return Data("HTTP/1.1 301 Moved\r\nLocation: /article\r\n\r\n".utf8)
                }
                if url.path == "/article" {
                    return Data("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n\r\n".utf8)
                        + Data(htmlBody.utf8)
                }
                if url.path == "/thumb.jpg" {
                    return Data("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\n\r\n".utf8) + imgData
                }
                return Data("HTTP/1.1 404 Not Found\r\n\r\n".utf8)
            }
        )
        XCTAssertEqual(preview.title, "Tom & Jerry's \"Café\"")
        XCTAssertNotNil(preview.thumbnail_jpeg)

        // Non-HTML content type rejected.
        do {
            _ = try await SenderLinkPreview.load(
                URL(string: "https://example.com/file.bin")!,
                resolveAddress: { _ in "93.184.216.34" },
                rawFetch: { _, _, _, _ in
                    Data("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\n\r\nABC".utf8)
                })
            XCTFail("Expected unavailable for non-HTML content type")
        } catch is SenderLinkPreview.Failure {}
    }

    @MainActor
    func testImmersionBrowserPrivateNetworkContentRuleListCompiles() async {
        let compiled = await ImmersionBrowserContentRules.loadRuleList()
        XCTAssertNotNil(compiled, "Private-network WKContentRuleList JSON must compile cleanly in WebKit")
    }

    // MARK: - 6. Lazy WebRTC, Avatar NSCache & Memory Warning Eviction

    @MainActor
    func testLazyVoiceCallsAvatarNSCacheAndMemoryWarningEviction() throws {
        let account = UUID()
        let peer = UUID()
        let (vault, dir) = try makeTempVault(account: account)
        defer { cleanupVault(vault, dir: dir) }

        let session = ChatSession(
            qualificationAPI: StubScaleTransport(),
            userID: "scale-user",
            ready: true,
            profile: ChatProfile(id: account, username: "scale_user", display_name: "Scale User"),
            vault: vault
        )
        session.core = try MessagingCore(vault: vault)
        session.acceptedPeers.insert(peer)

        // Cold session must NOT eagerly allocate VoiceCallController / WebRtcVoiceEngine.
        XCTAssertNil(session.voiceCalls)
        let calls = session.ensureVoiceCalls()
        XCTAssertTrue(session.voiceCalls === calls)
        XCTAssertTrue(session.ensureVoiceCalls() === calls)

        // Idle WebRtcVoiceEngine init & close works cleanly without forcing factory allocation.
        let engine = WebRtcVoiceEngine()
        engine.close()

        // Avatar NSCache caches hits and misses and clears on invalidation/memory warning.
        XCTAssertNil(session.avatar(peer))
        XCTAssertTrue(session.avatarMissCache.contains(peer))
        let fmt = UIGraphicsImageRendererFormat()
        fmt.scale = 1
        let avatarImg = UIGraphicsImageRenderer(size: CGSize(width: 96, height: 96), format: fmt).image { ctx in
            UIColor.systemTeal.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 96, height: 96))
        }
        let jpeg = try XCTUnwrap(avatarImg.jpegData(compressionQuality: 0.85))
        try session.core?.journal.setOwnAvatar(jpeg, now: session.now)
        session.invalidateAvatar(for: account)
        session.acceptedPeers.insert(account)
        XCTAssertEqual(session.avatar(account), jpeg)
        session.clearAvatarCache()
        XCTAssertTrue(session.avatarMissCache.isEmpty)

        // ConversationImmersion weak registry evicts caches on memory warning.
        let immersion = ConversationImmersion(modelStatus: { _ in .installed }, nativeTranslation: { t, _ in t })
        ConversationImmersion.evictActiveMemoryCaches()
        immersion.close()
    }
}

private struct StubScaleTransport: ChatTransport {
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        throw ServiceFailure(status: 503, code: "stub")
    }
}
