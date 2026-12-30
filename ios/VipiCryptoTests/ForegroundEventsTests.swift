import CryptoKit
import VipiCore
import WorkOS
import XCTest
import os
@testable import Vipi

@MainActor final class ForegroundEventsTests: XCTestCase {
    private final class Socket: ForegroundEventSocket {
        var failureCode = 0
        var hasAcceptedConnection = false
        var failImmediately = false
        var closed = false
        var refreshes = 0
        var refreshBehavior: (@MainActor () async throws -> Void)?
        var waiting: CheckedContinuation<Void, Error>?
        func receiveHint() async throws {
            if failImmediately { throw URLError(.networkConnectionLost) }
            try await withCheckedThrowingContinuation { waiting = $0 }
        }
        func emit() {
            let value = waiting
            waiting = nil
            value?.resume()
        }
        func fail(with error: Error = URLError(.networkConnectionLost)) {
            let value = waiting
            waiting = nil
            value?.resume(throwing: error)
        }
        func refreshAuthorization() async throws {
            refreshes += 1
            if let refreshBehavior {
                try await refreshBehavior()
            }
        }
        func close() {
            closed = true
            let value = waiting
            waiting = nil
            value?.resume(throwing: CancellationError())
        }
    }
    private func until(_ condition: @MainActor () -> Bool) async throws {
        for _ in 0..<100 {
            if condition() { return }
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTFail("Foreground event state did not settle")
    }
    func testOneConnectionAndCancellationSuppressOldAccountHints() async throws {
        let first = Socket(), second = Socket()
        var opens = 0, hints = 0
        let events = ForegroundEvents(
            connect: {
                opens += 1
                return opens == 1 ? first : second
            }, hint: { hints += 1 })
        defer { events.stop() }
        events.start()
        events.start()
        try await until { first.waiting != nil }
        XCTAssertEqual(opens, 1)
        first.emit()
        try await until { hints == 1 && first.waiting != nil }
        events.stop()
        first.emit()
        events.start()
        try await until { second.waiting != nil }
        XCTAssertTrue(first.closed)
        XCTAssertEqual(opens, 2)
        XCTAssertEqual(hints, 1)
        second.emit()
        try await until { hints == 2 }
    }
    func testNetworkReconnectBackoffAndRestrictedDeviceStop() async throws {
        var opens = 0, ended = 0, delays: [Double] = []
        let events = ForegroundEvents(
            connect: {
                opens += 1
                let value = Socket()
                value.failImmediately = true
                value.failureCode = opens == 4 ? 4403 : 0
                return value
            }, hint: { XCTFail("No hint expected") }, authorizationEnded: { ended += 1 }, sleep: { delays.append($0) },
            jitter: { 1 })
        defer { events.stop() }
        events.start()
        try await until { events.blocked }
        XCTAssertEqual(opens, 4)
        XCTAssertEqual(delays, [1, 2, 4])
        XCTAssertEqual(ended, 1)
        events.start()
        await Task.yield()
        XCTAssertEqual(opens, 4)
    }
    func testExpiredBearerRefreshIsBoundedWithoutAcceptedConnection() async throws {
        let first = Socket(), second = Socket()
        first.failImmediately = true
        first.failureCode = 4401
        second.failImmediately = true
        second.failureCode = 401
        var opens = 0
        let events = ForegroundEvents(
            connect: {
                opens += 1
                return opens == 1 ? first : second
            },
            hint: {}, sleep: { _ in }, jitter: { 0 })
        defer { events.stop() }
        events.start()
        try await until { events.blocked }
        XCTAssertEqual(opens, 2)
        XCTAssertEqual(first.refreshes, 1)
        XCTAssertEqual(second.refreshes, 0)
    }
    func testOnlyBoundedContentlessHintIsAccepted() {
        XCTAssertTrue(NativeEventSocket.validHint("{\"event\":\"inbox_changed\"}"))
        for text in [
            "{}", "[]", "{\"event\":\"message\"}",
            "{\"event\":\"inbox_changed\",\"sender\":\"someone\"}",
            "{\"event\":\"inbox_changed\",\"text\":\"private\"}",
            String(repeating: " ", count: 4097) + "{\"event\":\"inbox_changed\"}"
        ] {
            XCTAssertFalse(NativeEventSocket.validHint(text))
        }
    }
}

extension ForegroundEventsTests {
    func testVisibleReadSurvivesOfflineAndAcceptRaceWithoutScrolling() async throws {
        let account = UUID(), peer = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("chat-activity-" + UUID().uuidString)
        let vault = try MessageVault(account: account, directory: root)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        func message(from sender: UUID, to recipient: UUID, state: String) -> StoredChat {
            StoredChat(
                envelope: ChatEnvelope(
                    id: UUID(), sender: sender, recipient: recipient, createdAt: 1,
                    type: 3, ciphertext: Data([3])), text: "fixture", state: state)
        }
        let incoming = message(from: peer, to: account, state: "delivered")
        let hidden = message(from: peer, to: account, state: "delivered")
        let outgoing = message(from: account, to: peer, state: "queued")
        func put(_ bucket: String, _ item: StoredChat) throws {
            try vault.put(bucket, item.envelope.id.uuidString.lowercased(), JSONEncoder().encode(item))
        }
        try vault.transaction {
            try put("incoming", incoming)
            try put("incoming", hidden)
            try put("outgoing", outgoing)
        }
        var attempts = 0
        let offline = ChatActivityEvents(
            vault: vault, eligible: { $0 == peer }, sendTyping: { _, _ in },
            receipts: { _, _, _ in
                attempts += 1
                throw URLError(.notConnectedToInternet)
            }, changed: {})
        offline.visible(peer, incoming: [incoming.envelope.id], outgoing: [outgoing.envelope.id])
        try await until { attempts == 1 }
        offline.close()
        var seen = [UUID](), checked = [UUID](), updates = 0
        let restored = ChatActivityEvents(
            vault: vault, eligible: { $0 == peer }, sendTyping: { _, _ in },
            receipts: { _, ids, queries in
                seen.append(contentsOf: ids)
                checked.append(contentsOf: queries)
                return ChatReadReply(acknowledged: ids, read: queries)
            }, changed: { updates += 1 })
        defer { restored.close() }
        restored.visible(peer, incoming: [incoming.envelope.id], outgoing: [outgoing.envelope.id])
        try await until { seen == [incoming.envelope.id] }
        XCTAssertTrue(checked.isEmpty)
        let journal = MessageJournal(vault: vault)
        try journal.applyStatus(outgoing.envelope.id, state: "accepted")
        restored.outgoingAccepted(outgoing.envelope.id, peer: peer)
        try await until { updates == 1 }
        XCTAssertEqual(checked, [outgoing.envelope.id])
        XCTAssertFalse(seen.contains(hidden.envelope.id))
        try journal.applyStatus(outgoing.envelope.id, state: "delivered")
        XCTAssertEqual(try journal.outgoing(outgoing.envelope.id)?.state, "read")
    }
    func testTypedEventDecoderAcceptsOnlyBoundedMetadata() {
        let peer = UUID(), id = peer.uuidString.lowercased()
        XCTAssertEqual(
            ChatForegroundEvent.decode(#"{"event":"typing","peer":"\#(id)","active":true}"#), .typing(peer, true))
        XCTAssertEqual(ChatForegroundEvent.decode(#"{"event":"receipts_changed","peer":"\#(id)"}"#), .receipts(peer))
        for invalid in [
            #"{"event":"typing","peer":"\#(id)","active":1}"#,
            #"{"event":"typing","peer":"\#(id)","active":"true"}"#,
            #"{"event":"typing","peer":"\#(id)","active":true,"draft":"no"}"#,
            #"{"event":"receipts_changed","peer":"not-a-uuid"}"#,
            String(repeating: " ", count: 131_073) + #"{"event":"inbox_changed"}"#
        ] { XCTAssertNil(ChatForegroundEvent.decode(invalid)) }
    }

    func testTransientRefreshFailureRetriesWithBackoffWithoutBlocking() async throws {
        let first = Socket()
        first.failImmediately = true
        first.failureCode = 4401
        first.refreshBehavior = {
            throw WorkOSError.network(URLError(.notConnectedToInternet))
        }
        let second = Socket()
        second.failImmediately = true
        second.failureCode = 4401
        let third = Socket()
        var opens = 0
        var hints = 0
        var ended = 0
        var delays: [Double] = []
        let events = ForegroundEvents(
            connect: {
                opens += 1
                switch opens {
                case 1: return first
                case 2: return second
                default: return third
                }
            },
            hint: { hints += 1 },
            authorizationEnded: { ended += 1 },
            sleep: { delays.append($0) },
            jitter: { 1 })
        defer { events.stop() }
        events.start()
        try await until { third.waiting != nil }
        XCTAssertFalse(events.blocked)
        XCTAssertEqual(ended, 0)
        XCTAssertEqual(first.refreshes, 1)
        XCTAssertEqual(second.refreshes, 1)
        XCTAssertEqual(delays, [1, 2])
        third.emit()
        try await until { hints == 1 }
    }

    func testPermanentRefreshFailureBlocksAndEndsAuthorization() async throws {
        let first = Socket()
        first.failImmediately = true
        first.failureCode = 4401
        first.refreshBehavior = {
            throw WorkOSError.badRequest(APIError(statusCode: 400, message: "expired", code: "invalid_grant"))
        }
        var ended = 0
        let events = ForegroundEvents(
            connect: { first },
            hint: {},
            authorizationEnded: { ended += 1 },
            sleep: { _ in },
            jitter: { 0 })
        defer { events.stop() }
        events.start()
        try await until { events.blocked }
        XCTAssertEqual(ended, 1)
        XCTAssertEqual(first.refreshes, 1)
    }

    func testAcceptedReconnectResetsRefreshBudgetForSubsequent4401() async throws {
        let first = Socket()
        first.failImmediately = true
        first.failureCode = 4401
        let second = Socket()
        second.hasAcceptedConnection = true
        let third = Socket()
        var opens = 0
        var hints = 0
        var ended = 0
        let events = ForegroundEvents(
            connect: {
                opens += 1
                switch opens {
                case 1: return first
                case 2: return second
                default: return third
                }
            },
            hint: { hints += 1 },
            authorizationEnded: { ended += 1 },
            sleep: { _ in },
            jitter: { 0 })
        defer { events.stop() }
        events.start()
        try await until { second.waiting != nil }
        second.emit()
        try await until { hints == 1 && second.waiting != nil }
        second.failureCode = 4401
        second.fail()
        try await until { third.waiting != nil }
        XCTAssertFalse(events.blocked)
        XCTAssertEqual(ended, 0)
        XCTAssertEqual(first.refreshes, 1)
        XCTAssertEqual(second.refreshes, 1)
    }

    func testWakeForNetworkRecoveryCancelsBackoffSleepAndReconnectsImmediately() async throws {
        let first = Socket()
        first.failImmediately = true
        let second = Socket()
        var opens = 0
        var sleepStarted = false
        var sleepCancelled = false
        let events = ForegroundEvents(
            connect: {
                opens += 1
                return opens == 1 ? first : second
            },
            hint: {},
            sleep: { _ in
                sleepStarted = true
                do {
                    try await Task.sleep(for: .seconds(60))
                } catch is CancellationError {
                    sleepCancelled = true
                    throw CancellationError()
                }
            },
            jitter: { 1 }
        )
        defer { events.stop() }
        events.start()
        try await until { sleepStarted }
        XCTAssertEqual(opens, 1)

        events.wakeForNetworkRecovery()
        try await until { second.waiting != nil }
        XCTAssertTrue(sleepCancelled)
        XCTAssertEqual(opens, 2)
        XCTAssertFalse(events.blocked)
    }

    func testEndpointURLChangeResetsRefreshBudgetForSubsequent4401() async throws {
        let first = Socket()
        first.failImmediately = true
        first.failureCode = 4401
        let second = Socket()
        second.failImmediately = true
        second.failureCode = 4401
        let third = Socket()
        var opens = 0
        var ended = 0
        var activeEndpoint = URL(string: "https://cell-a.example.invalid")!
        let events = ForegroundEvents(
            connect: {
                opens += 1
                switch opens {
                case 1:
                    activeEndpoint = URL(string: "https://cell-b.example.invalid")!
                    return first
                case 2:
                    return second
                default:
                    return third
                }
            },
            hint: {},
            authorizationEnded: { ended += 1 },
            sleep: { _ in },
            jitter: { 0 },
            endpointProvider: { activeEndpoint }
        )
        defer { events.stop() }
        events.start()
        try await until { third.waiting != nil }
        XCTAssertFalse(events.blocked)
        XCTAssertEqual(ended, 0)
        XCTAssertEqual(first.refreshes, 1)
        XCTAssertEqual(second.refreshes, 1)
    }

    func testWrongCell421And4421TriggerCallbackAndReconnectWithoutBlocking() async throws {
        for code in [421, 4421] {
            let first = Socket()
            first.failImmediately = true
            first.failureCode = code
            let second = Socket()
            var opens = 0
            var wrongCellCalls = 0
            var ended = 0
            let events = ForegroundEvents(
                connect: {
                    opens += 1
                    return opens == 1 ? first : second
                },
                hint: {},
                authorizationEnded: { ended += 1 },
                onWrongCell: { wrongCellCalls += 1 },
                sleep: { _ in },
                jitter: { 0 }
            )
            defer { events.stop() }
            events.start()
            try await until { second.waiting != nil }
            XCTAssertFalse(events.blocked, "code \(code) must not block ForegroundEvents")
            XCTAssertEqual(ended, 0, "code \(code) must not end authorization")
            XCTAssertEqual(wrongCellCalls, 1, "code \(code) must invoke onWrongCell once")
            XCTAssertEqual(opens, 2, "code \(code) must reconnect after onWrongCell")
        }
    }

    func testOutboxNetworkMonitorFiresOnlyOnRecoveryAndInterfaceSwitch() {
        let triggers = OSAllocatedUnfairLock(initialState: 0)
        let monitor = OutboxNetworkMonitor {
            triggers.withLock { $0 += 1 }
        }
        defer { monitor.stop() }

        // Initial online snapshot MUST NOT fire a spurious reconnect burst.
        XCTAssertFalse(monitor.handleSnapshot(.init(isSatisfied: true, interfaceKind: .wifi)))
        // Duplicate satisfied Wi-Fi update MUST NOT fire.
        XCTAssertFalse(monitor.handleSnapshot(.init(isSatisfied: true, interfaceKind: .wifi)))
        // Wi-Fi -> Cellular switch MUST fire once.
        XCTAssertTrue(monitor.handleSnapshot(.init(isSatisfied: true, interfaceKind: .cellular)))
        // Going offline MUST NOT fire.
        XCTAssertFalse(monitor.handleSnapshot(.init(isSatisfied: false, interfaceKind: .none)))
        // Airplane mode off (unsatisfied -> satisfied) MUST fire once.
        XCTAssertTrue(monitor.handleSnapshot(.init(isSatisfied: true, interfaceKind: .cellular)))
        // After stop(), no further events fire.
        monitor.stop()
        XCTAssertFalse(monitor.handleSnapshot(.init(isSatisfied: false, interfaceKind: .none)))
        XCTAssertFalse(monitor.handleSnapshot(.init(isSatisfied: true, interfaceKind: .wifi)))
        XCTAssertEqual(triggers.withLock { $0 }, 2)
    }

    func testDirectGrammarAndHomeInboxCachesMemoizeHotPaths() {
        let grammarCache = DirectGrammarResolutionCache()
        let msgID = UUID()
        var calls = 0
        for _ in 0..<100 {
            let res = grammarCache.resolve(
                messageID: msgID,
                rawText: "Hola amigo",
                cachedPracticeText: "Hola amigo",
                cachedPracticeLanguage: "es",
                cachedInputLanguage: "es",
                targetLanguage: "es",
                knownLanguage: "en"
            ) {
                calls += 1
                return ("Hola amigo", .es)
            }
            XCTAssertEqual(res?.text, "Hola amigo")
        }
        XCTAssertEqual(calls, 1)
        XCTAssertEqual(grammarCache.computeCountForTesting, 1)

        // Changing target language invalidates the entry cleanly.
        let updated = grammarCache.resolve(
            messageID: msgID,
            rawText: "Hola amigo",
            cachedPracticeText: "Bonjour ami",
            cachedPracticeLanguage: "fr",
            cachedInputLanguage: "es",
            targetLanguage: "fr",
            knownLanguage: "en"
        ) {
            calls += 1
            return ("Bonjour ami", .fr)
        }
        XCTAssertEqual(updated?.text, "Bonjour ami")
        XCTAssertEqual(calls, 2)

        let homeCache = HomeInboxProjectionCache()
        let groupID = UUID()
        let peerID = UUID()
        let key = HomeInboxProjectionKey(
            chatIdentity: nil, chatRevision: 1, isGuestAccount: false,
            threadStamps: [], blockedPeers: [], acceptedPeers: [], pendingRequestPeers: [],
            directListPrefs: [:], contactStamps: [peerID: .init(displayName: "Alice", isGuestPeer: false)],
            groupIdentity: nil, groupRevision: -1, groupCount: 1,
            groupSummaryStamps: [groupID: .init(latestID: nil, latestTimestamp: 100, latestLine: "hi", unread: 0)],
            filter: .standard(.all), searchQuery: "", searchMatched: nil
        )
        let emptySnap = HomeInboxSnapshot(
            requests: [], allInbox: [], baseInbox: [], archivedCount: 0,
            searching: false, hasNoAccount: false, conversations: [], visibleIDs: []
        )
        for _ in 0..<10 {
            _ = homeCache.resolve(key: key) { emptySnap }
        }
        XCTAssertEqual(homeCache.buildCountForTesting, 1)

        // Updating group summary or contact displayName/guest flag MUST invalidate the cache.
        let updatedGroupKey = HomeInboxProjectionKey(
            chatIdentity: nil, chatRevision: 1, isGuestAccount: false,
            threadStamps: [], blockedPeers: [], acceptedPeers: [], pendingRequestPeers: [],
            directListPrefs: [:], contactStamps: [peerID: .init(displayName: "Alice", isGuestPeer: false)],
            groupIdentity: nil, groupRevision: -1, groupCount: 1,
            groupSummaryStamps: [groupID: .init(latestID: UUID(), latestTimestamp: 200, latestLine: "yo", unread: 1)],
            filter: .standard(.all), searchQuery: "", searchMatched: nil
        )
        _ = homeCache.resolve(key: updatedGroupKey) { emptySnap }
        XCTAssertEqual(homeCache.buildCountForTesting, 2)

        let updatedContactKey = HomeInboxProjectionKey(
            chatIdentity: nil, chatRevision: 1, isGuestAccount: false,
            threadStamps: [], blockedPeers: [], acceptedPeers: [], pendingRequestPeers: [],
            directListPrefs: [:], contactStamps: [peerID: .init(displayName: "Alice Renamed", isGuestPeer: true)],
            groupIdentity: nil, groupRevision: -1, groupCount: 1,
            groupSummaryStamps: [groupID: .init(latestID: nil, latestTimestamp: 100, latestLine: "hi", unread: 0)],
            filter: .standard(.all), searchQuery: "", searchMatched: nil
        )
        _ = homeCache.resolve(key: updatedContactKey) { emptySnap }
        XCTAssertEqual(homeCache.buildCountForTesting, 3)
    }

    private final class DynamicSchemeURLProtocol: URLProtocol {
        nonisolated(unsafe) static var handler: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))?
        private static let lock = NSLock()
        static func setHandler(_ next: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))?) {
            lock.withLock { handler = next }
        }
        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
        override func startLoading() {
            let current = Self.lock.withLock { Self.handler }
            guard let current else {
                client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
                return
            }
            do {
                let (response, data) = try current(request)
                client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: data)
                client?.urlProtocolDidFinishLoading(self)
            } catch {
                client?.urlProtocol(self, didFailWithError: error)
            }
        }
        override func stopLoading() {}
    }

    func testCiphertextTransportChecksDynamicEndpointSchemeForHTTPS() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("cipher-dyn-\(UUID())")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer {
            DynamicSchemeURLProtocol.setHandler(nil)
            try? FileManager.default.removeItem(at: dir)
        }
        let ciphertext = Data((0..<256).map { UInt8($0 & 0xFF) })
        let sha = SHA256.hash(data: ciphertext).map { String(format: "%02x", $0) }.joined()
        let blobID = UUID().uuidString.lowercased()
        let part = MediaPart(
            blobID: blobID, role: "original", plaintextBytes: ciphertext.count - 28,
            ciphertextBytes: ciphertext.count, ciphertextSHA256: sha)
        let device = DeviceCredential(id: UUID(), secret: String(repeating: "s", count: 43))
        let seenPaths = OSAllocatedUnfairLock<[String]>(initialState: [])
        DynamicSchemeURLProtocol.setHandler { req in
            let url = req.url!
            seenPaths.withLock { $0.append(url.path) }
            if url.path == "/v1/media/\(blobID)/download" {
                let body = Data(
                    #"{"id":"\#(blobID)","ciphertext_bytes":\#(ciphertext.count),"ciphertext_sha256":"\#(sha)","url":null}"#
                        .utf8)
                return (HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil)!, body)
            }
            if url.path == "/v1/media/\(blobID)/ciphertext" {
                let headers = [
                    "Content-Length": "\(ciphertext.count)",
                    "X-Ciphertext-SHA256": sha
                ]
                return (
                    HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: headers)!,
                    ciphertext
                )
            }
            return (HTTPURLResponse(url: url, statusCode: 404, httpVersion: nil, headerFields: nil)!, Data())
        }

        // Constructor endpoint is http://127.0.0.1, while dynamic endpointProvider switches to https://.
        let transport = try CiphertextTransport(
            endpoint: URL(string: "http://127.0.0.1:18080")!,
            protocolClasses: [DynamicSchemeURLProtocol.self],
            endpointProvider: { URL(string: "https://media-cell.example.invalid")! },
            authorize: { _ in "tok" }
        )
        let dest = dir.appendingPathComponent("out.enc")
        _ = try await transport.download(part, destination: dest, device: device)
        let paths = seenPaths.withLock { $0 }
        XCTAssertEqual(paths, ["/v1/media/\(blobID)/download", "/v1/media/\(blobID)/ciphertext"])
    }
}
