import Darwin
import SwiftUI
import WorkOS
import XCTest

@testable import Vipi

@MainActor final class ChatReauthenticationTests: XCTestCase {
    private final class ExpiredTransport: ChatTransport {
        var error: Error
        var calls = 0
        init(_ error: Error) { self.error = error }
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            calls += 1
            throw error
        }
    }
    func testExpiredRequestsExposeRecoveryWithoutDeviceReplacement() async throws {
        for error: Error in [
            ServiceFailure(status: 401, code: "sign_in_required"),
            ServiceFailure(status: 401, code: "recent_sign_in_required"),
            AuthenticationManager.SessionFailure.signInRequired
        ] {
            let transport = ExpiredTransport(error)
            let chat = ChatSession(qualificationAPI: transport, userID: "same-account-qualification", ready: true)
            await chat.start()
            XCTAssertTrue(chat.needsReauthentication)
            XCTAssertTrue(chat.ready)
            XCTAssertFalse(chat.needsDeviceReplacement)
            XCTAssertFalse(chat.hasPendingDeviceReplacement)
            XCTAssertEqual(chat.userID, "same-account-qualification")
            XCTAssertNotNil(chat.notice)
            await chat.synchronize()
            XCTAssertEqual(transport.calls, 1)
            try chat.close()
        }
    }
    func testRefreshRejectionDoesNotMislabelOfflineOrServerErrors() {
        XCTAssertTrue(
            AuthenticationManager.refreshRequiresSignIn(
                WorkOSError.badRequest(APIError(statusCode: 400, message: "expired", code: "invalid_grant"))))
        XCTAssertTrue(
            AuthenticationManager.refreshRequiresSignIn(
                WorkOSError.badRequest(
                    APIError(statusCode: 400, message: "expired", raw: .object(["error": .string("invalid_grant")])))))
        XCTAssertFalse(
            AuthenticationManager.refreshRequiresSignIn(
                WorkOSError.badRequest(APIError(statusCode: 400, message: "invalid_grant"))))
        XCTAssertTrue(
            AuthenticationManager.refreshRequiresSignIn(
                WorkOSError.authentication(APIError(statusCode: 401, message: "rejected"))))
        XCTAssertFalse(
            AuthenticationManager.refreshRequiresSignIn(WorkOSError.network(URLError(.notConnectedToInternet))))
        XCTAssertFalse(
            AuthenticationManager.refreshRequiresSignIn(
                WorkOSError.server(APIError(statusCode: 503, message: "unavailable"))))
        XCTAssertFalse(AuthenticationManager.refreshRequiresSignIn(CancellationError()))
    }
    func testDeviceRevocationRemainsSeparate() async throws {
        let chat = ChatSession(
            qualificationAPI: ExpiredTransport(ServiceFailure(status: 401, code: "device_revoked")),
            userID: "same-account-qualification")
        await chat.start()
        XCTAssertTrue(chat.needsDeviceReplacement)
        XCTAssertFalse(chat.needsReauthentication)
        try chat.close()
    }
    func testRecoverySurvivesNetworkFailureUntilAuthenticated() {
        var state = ChatAuthenticationRecovery()
        state.failed(ServiceFailure(status: 401, code: "sign_in_required"), deviceRecovery: false)
        state.failed(URLError(.notConnectedToInternet), deviceRecovery: false)
        XCTAssertTrue(state.required)
        state.authenticated()
        XCTAssertFalse(state.required)
        state.failed(ServiceFailure(status: 401, code: "recent_sign_in_required"), deviceRecovery: true)
        XCTAssertFalse(state.required)
        state.failed(AuthenticationManager.SessionFailure.accountChanged, deviceRecovery: false)
        XCTAssertFalse(state.required)
    }
    func testRecoveryComponentDisplaysActionAndSavedHistoryExplanation() throws {
        let renderer = ImageRenderer(
            content: ReauthenticationNotice(busy: false, error: "Sign in to the same account to continue.", signIn: {})
                .frame(width: 358).padding(16))
        let image = try XCTUnwrap(renderer.uiImage)
        let attachment = XCTAttachment(image: image)
        attachment.name = "same-account-reauthentication-component"
        attachment.lifetime = .keepAlways
        add(attachment)
        XCTAssertGreaterThan(image.size.height, 80)
    }
}

extension ChatReauthenticationTests {
    private final class Box<Value>: @unchecked Sendable {
        private let lock = NSLock()
        private var storage: Value
        init(_ value: Value) { storage = value }
        func get() -> Value {
            lock.lock()
            defer { lock.unlock() }
            return storage
        }
        func set(_ value: Value) {
            lock.lock()
            storage = value
            lock.unlock()
        }
        func update<R>(_ body: (inout Value) -> R) -> R {
            lock.lock()
            defer { lock.unlock() }
            return body(&storage)
        }
    }

    private final class MockTokenSource: ChatAccessTokenSource {
        var currentToken: String
        var nextToken: String
        var rejectedTokens: [String] = []

        init(currentToken: String, nextToken: String = "token-2") {
            self.currentToken = currentToken
            self.nextToken = nextToken
        }

        func accessToken(for userID: String, rejected: String?) async throws -> String {
            if let rejected {
                rejectedTokens.append(rejected)
                currentToken = nextToken
            }
            return currentToken
        }
    }

    private final class LoopbackHTTPServer: @unchecked Sendable {
        private let listenFD: Int32
        private let queue = DispatchQueue(label: "vipi.reauth.loopback")
        private let lock = NSLock()
        private var closed = false
        private(set) var requests: [String] = []
        let port: UInt16

        init(handler: @escaping @Sendable (String) -> Data) throws {
            let fd = Darwin.socket(AF_INET, SOCK_STREAM, 0)
            guard fd >= 0 else { throw POSIXError(.EIO) }
            var yes: Int32 = 1
            setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &yes, socklen_t(MemoryLayout<Int32>.size))
            var addr = sockaddr_in()
            addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
            addr.sin_family = sa_family_t(AF_INET)
            addr.sin_port = 0
            addr.sin_addr.s_addr = inet_addr("127.0.0.1")
            let bindResult = withUnsafePointer(to: &addr) {
                $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                    Darwin.bind(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
                }
            }
            guard bindResult == 0, Darwin.listen(fd, 16) == 0 else {
                Darwin.close(fd)
                throw POSIXError(.EADDRINUSE)
            }
            var bound = sockaddr_in()
            var boundLen = socklen_t(MemoryLayout<sockaddr_in>.size)
            withUnsafeMutablePointer(to: &bound) {
                $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                    _ = Darwin.getsockname(fd, $0, &boundLen)
                }
            }
            self.listenFD = fd
            self.port = UInt16(bigEndian: bound.sin_port)
            queue.async { [weak self] in
                self?.acceptLoop(handler: handler)
            }
        }

        var endpoint: URL { URL(string: "http://127.0.0.1:\(port)")! }

        private func acceptLoop(handler: @escaping @Sendable (String) -> Data) {
            while true {
                lock.lock()
                let isClosed = closed
                lock.unlock()
                if isClosed { break }
                var clientAddr = sockaddr_in()
                var len = socklen_t(MemoryLayout<sockaddr_in>.size)
                let clientFD = withUnsafeMutablePointer(to: &clientAddr) {
                    $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                        Darwin.accept(listenFD, $0, &len)
                    }
                }
                if clientFD < 0 { break }
                var buffer = [UInt8](repeating: 0, count: 8192)
                let count = Darwin.recv(clientFD, &buffer, buffer.count, 0)
                let requestText = count > 0 ? String(decoding: buffer.prefix(count), as: UTF8.self) : ""
                lock.lock()
                requests.append(requestText)
                lock.unlock()
                let response = handler(requestText)
                response.withUnsafeBytes { raw in
                    guard let base = raw.baseAddress else { return }
                    var sent = 0
                    while sent < response.count {
                        let written = Darwin.send(clientFD, base.advanced(by: sent), response.count - sent, 0)
                        if written <= 0 { break }
                        sent += written
                    }
                }
                Darwin.shutdown(clientFD, SHUT_RDWR)
                Darwin.close(clientFD)
            }
        }

        func close() {
            lock.lock()
            let alreadyClosed = closed
            closed = true
            lock.unlock()
            if !alreadyClosed {
                Darwin.shutdown(listenFD, SHUT_RDWR)
                Darwin.close(listenFD)
            }
        }

        deinit { close() }
    }

    private func makeJWT(exp: TimeInterval) throws -> String {
        let header = try JSONSerialization.data(withJSONObject: ["alg": "RS256", "typ": "JWT"])
        let payload = try JSONSerialization.data(withJSONObject: ["exp": exp, "sub": "user_jwt_fixture"])
        func b64u(_ data: Data) -> String {
            data.base64EncodedString()
                .replacingOccurrences(of: "+", with: "-")
                .replacingOccurrences(of: "/", with: "_")
                .replacingOccurrences(of: "=", with: "")
        }
        return "\(b64u(header)).\(b64u(payload)).sig"
    }

    private func withRestoredKeychain(_ accounts: [String], body: () async throws -> Void) async throws {
        let saved = try accounts.map { ($0, try KeychainStore.read(account: $0)) }
        defer {
            for (account, data) in saved {
                if let data {
                    try? KeychainStore.save(data, account: account)
                } else {
                    KeychainStore.delete(account: account)
                }
            }
        }
        try await body()
    }

    func testCallerCancellationMidRefreshDoesNotClearInFlightRefreshOrDuplicateWorkOSExchange() async throws {
        try await withRestoredKeychain(["session"]) {
            let userID = "user_cancel_race_fixture"
            let initial = VipiSession(
                userID: userID, accessToken: "token-1", refreshToken: "refresh-1",
                authority: .vipiStaging, lastRefreshAt: Date())
            try KeychainStore.save(JSONEncoder().encode(initial), account: "session")

            let auth = AuthenticationManager()
            let refreshCalls = Box(0)
            let started = Box<CheckedContinuation<Void, Never>?>(nil)
            let gate = Box<CheckedContinuation<AuthenticationManager.RefreshExchangeResult, Error>?>(nil)

            auth.qualificationRefreshExchange = { token, authority in
                XCTAssertEqual(token, "refresh-1")
                XCTAssertEqual(authority, .vipiStaging)
                refreshCalls.update { $0 += 1 }
                started.update { cont in
                    cont?.resume()
                    cont = nil
                }
                return try await withCheckedThrowingContinuation { continuation in
                    gate.set(continuation)
                }
            }

            let firstStarted = Task {
                await withCheckedContinuation { continuation in
                    if refreshCalls.get() > 0 {
                        continuation.resume()
                    } else {
                        started.set(continuation)
                    }
                }
            }

            let firstCaller = Task {
                try await auth.accessToken(for: userID, rejected: "token-1")
            }
            await firstStarted.value
            XCTAssertEqual(refreshCalls.get(), 1)

            // Cancelling the first caller mid-refresh must throw CancellationError promptly
            // WITHOUT clearing refreshTask or launching a duplicate WorkOS refresh.
            firstCaller.cancel()
            let firstResult = await firstCaller.result
            guard case .failure(let firstError) = firstResult, firstError is CancellationError else {
                XCTFail("Expected CancellationError for cancelled first caller, got \(firstResult)")
                return
            }

            let secondCaller = Task {
                try await auth.accessToken(for: userID, rejected: "token-1")
            }
            for _ in 0..<10 { await Task.yield() }
            XCTAssertEqual(refreshCalls.get(), 1, "Second caller must join the in-flight refresh task")

            let cont = try XCTUnwrap(
                gate.update { value -> CheckedContinuation<AuthenticationManager.RefreshExchangeResult, Error>? in
                    let current = value
                    value = nil
                    return current
                })
            cont.resume(
                returning: AuthenticationManager.RefreshExchangeResult(
                    userID: userID, accessToken: "token-2", refreshToken: "refresh-2"))

            let secondToken = try await secondCaller.value
            XCTAssertEqual(secondToken, "token-2")
            XCTAssertEqual(refreshCalls.get(), 1)
            XCTAssertEqual(auth.session?.accessToken, "token-2")
            XCTAssertEqual(auth.session?.refreshToken, "refresh-2")

            let persisted = try JSONDecoder().decode(
                VipiSession.self, from: XCTUnwrap(KeychainStore.read(account: "session")))
            XCTAssertEqual(persisted.accessToken, "token-2")
            XCTAssertEqual(persisted.refreshToken, "refresh-2")

            let subsequent = try await auth.accessToken(for: userID, rejected: nil)
            XCTAssertEqual(subsequent, "token-2")
            XCTAssertEqual(refreshCalls.get(), 1)
        }
    }

    func testProactiveRefreshTriggersWhenStoredJWTIsExpiredEvenWithNilRejected() async throws {
        try await withRestoredKeychain(["session"]) {
            let userID = "user_proactive_jwt_fixture"
            let now = Date(timeIntervalSince1970: 1_800_000_000)
            let expiredJWT = try makeJWT(exp: now.timeIntervalSince1970 - 10)
            let freshJWT = try makeJWT(exp: now.timeIntervalSince1970 + 3600)
            let initial = VipiSession(
                userID: userID, accessToken: expiredJWT, refreshToken: "refresh-1",
                authority: .vipiStaging, lastRefreshAt: now)
            try KeychainStore.save(JSONEncoder().encode(initial), account: "session")

            let auth = AuthenticationManager()
            auth.qualificationClock = { now }
            let calls = Box(0)
            auth.qualificationRefreshExchange = { token, _ in
                XCTAssertEqual(token, "refresh-1")
                calls.update { $0 += 1 }
                return .init(userID: userID, accessToken: freshJWT, refreshToken: "refresh-2")
            }

            let resolved = try await auth.accessToken(for: userID, rejected: nil)
            XCTAssertEqual(resolved, freshJWT)
            XCTAssertEqual(calls.get(), 1)

            let saved = try JSONDecoder().decode(
                VipiSession.self, from: XCTUnwrap(KeychainStore.read(account: "session")))
            XCTAssertEqual(saved.refreshToken, "refresh-2")
            XCTAssertEqual(saved.accessToken, freshJWT)
        }
    }

    func testRefreshSessionIfNeededRespectsMinRefreshIntervalAndRejectsEmptyTokens() async throws {
        try await withRestoredKeychain(["session"]) {
            let userID = "user_keepalive_interval_fixture"
            let base = Date(timeIntervalSince1970: 1_800_000_000)
            let freshJWT = try makeJWT(exp: base.timeIntervalSince1970 + 7200)
            let nextJWT = try makeJWT(exp: base.timeIntervalSince1970 + 14400)
            let clock = Box(base)
            let initial = VipiSession(
                userID: userID, accessToken: freshJWT, refreshToken: "refresh-1",
                authority: .vipiStaging, lastRefreshAt: base.addingTimeInterval(-3600))
            try KeychainStore.save(JSONEncoder().encode(initial), account: "session")

            let auth = AuthenticationManager()
            auth.qualificationClock = { clock.get() }
            let calls = Box(0)
            let nextResult = Box(
                AuthenticationManager.RefreshExchangeResult(
                    userID: userID, accessToken: nextJWT, refreshToken: "refresh-2"))
            auth.qualificationRefreshExchange = { _, _ in
                calls.update { $0 += 1 }
                return nextResult.get()
            }

            // Recent refresh (1h ago < 12h) and fresh JWT: should skip refresh.
            let freshResult = await auth.refreshSessionIfNeeded(minRefreshInterval: 12 * 3600)
            XCTAssertTrue(freshResult)
            XCTAssertEqual(calls.get(), 0)

            // Advance clock by 12 hours -> 13h since lastRefreshAt -> must refresh.
            clock.set(base.addingTimeInterval(12 * 3600))
            let agedResult = await auth.refreshSessionIfNeeded(minRefreshInterval: 12 * 3600)
            XCTAssertTrue(agedResult)
            XCTAssertEqual(calls.get(), 1)
            XCTAssertEqual(auth.session?.refreshToken, "refresh-2")
            XCTAssertEqual(auth.session?.lastRefreshAt, clock.get())

            // Empty refresh token from provider must be rejected without overwriting Keychain.
            clock.set(base.addingTimeInterval(25 * 3600))
            nextResult.set(.init(userID: userID, accessToken: nextJWT, refreshToken: ""))
            let rejectedEmpty = await auth.refreshSessionIfNeeded(minRefreshInterval: 12 * 3600)
            XCTAssertFalse(rejectedEmpty)
            let persisted = try JSONDecoder().decode(
                VipiSession.self, from: XCTUnwrap(KeychainStore.read(account: "session")))
            XCTAssertEqual(persisted.refreshToken, "refresh-2")
        }
    }

    func testBFUKeychainErrorDefersSessionLoadAndPreventsStaleInstallWipe() async throws {
        try await withRestoredKeychain(["session"]) {
            let userID = "user_bfu_fixture"
            let session = VipiSession(
                userID: userID, accessToken: "token-1", refreshToken: "refresh-1", authority: .vipiStaging)
            let encoded = try JSONEncoder().encode(session)
            try KeychainStore.save(encoded, account: "session")

            let locked = Box(true)
            let auth = AuthenticationManager(qualificationKeychainRead: { account in
                if locked.get() { throw KeychainError.interactionNotAllowed }
                return account == "session" ? encoded : nil
            })
            XCTAssertNil(auth.session)
            XCTAssertTrue(auth.pendingProtectedDataReload)

            let suite = "bfu-recovery-" + UUID().uuidString
            let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
            defer { defaults.removePersistentDomain(forName: suite) }

            ConnectedChatRoot.recoverStaleInstallSessionIfNeeded(
                authentication: auth, defaults: defaults, shared: NotificationAccess.root)
            XCTAssertNotNil(try KeychainStore.read(account: "session"))

            locked.set(false)
            XCTAssertTrue(auth.reloadSessionIfNeeded())
            XCTAssertFalse(auth.pendingProtectedDataReload)
            XCTAssertEqual(auth.session?.userID, userID)

            // Even with an active session, a Keychain error reading "profile-" must never wipe "session".
            ConnectedChatRoot.recoverStaleInstallSessionIfNeeded(
                authentication: auth, defaults: defaults, shared: NotificationAccess.root,
                readKeychain: { _ in throw KeychainError.interactionNotAllowed })
            XCTAssertEqual(auth.session?.userID, userID)
            XCTAssertNotNil(try KeychainStore.read(account: "session"))

            ConnectedChatRoot.recoverOpenFailureSignOut(
                authentication: auth, shared: NotificationAccess.root,
                readKeychain: { _ in throw KeychainError.interactionNotAllowed })
            XCTAssertEqual(auth.session?.userID, userID)
            XCTAssertNotNil(try KeychainStore.read(account: "session"))
        }
    }

    func testServiceClientRefreshesOnNonJson401AndSkipsDeviceRevokedOrRecentSignIn() async throws {
        struct Ping: Decodable { let ok: Bool }
        let mode = Box("html401")
        let server = try LoopbackHTTPServer { request in
            let current = mode.get()
            if current == "html401" {
                if request.contains("Authorization: Bearer token-2") {
                    let body = #"{"ok":true}"#
                    return Data(
                        ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: \(body.utf8.count)\r\nConnection: close\r\n\r\n"
                            + body).utf8)
                }
                let body = "<html>Unauthorized</html>"
                return Data(
                    ("HTTP/1.1 401 Unauthorized\r\nContent-Type: text/html\r\nContent-Length: \(body.utf8.count)\r\nConnection: close\r\n\r\n"
                        + body).utf8)
            }
            let body = #"{"error":"\#(current)"}"#
            return Data(
                ("HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: \(body.utf8.count)\r\nConnection: close\r\n\r\n"
                    + body).utf8)
        }
        defer { server.close() }

        let tokens = MockTokenSource(currentToken: "token-1", nextToken: "token-2")
        let client = try ServiceClient(authentication: tokens, userID: "user_1", endpoint: server.endpoint)
        let reply: Ping = try await client.request("GET", "/v1/me")
        XCTAssertTrue(reply.ok)
        XCTAssertEqual(tokens.rejectedTokens, ["token-1"])

        for nonRefreshable in ["device_revoked", "recent_sign_in_required"] {
            tokens.rejectedTokens.removeAll()
            mode.set(nonRefreshable)
            do {
                let _: Ping = try await client.request("GET", "/v1/me")
                XCTFail("Expected ServiceFailure for \(nonRefreshable)")
            } catch let failure as ServiceFailure {
                XCTAssertEqual(failure.status, 401)
                XCTAssertEqual(failure.code, nonRefreshable)
                XCTAssertTrue(tokens.rejectedTokens.isEmpty)
            }
        }
    }

    func testEventSocketCaptures401And403UpgradeRejectionStatusCodes() async throws {
        for status in [401, 403] {
            let server = try LoopbackHTTPServer { _ in
                let body = #"{"error":"rejected"}"#
                return Data(
                    ("HTTP/1.1 \(status) Rejected\r\nContent-Type: application/json\r\nContent-Length: \(body.utf8.count)\r\nConnection: close\r\n\r\n"
                        + body).utf8)
            }
            defer { server.close() }

            let tokens = MockTokenSource(currentToken: "token-1")
            let client = try ServiceClient(authentication: tokens, userID: "user_1", endpoint: server.endpoint)
            let device = DeviceCredential(id: UUID(), secret: String(repeating: "a", count: 43))
            let socket = try await client.openEvents(device: device)
            defer { socket.close() }
            do {
                _ = try await socket.receiveEvent()
                XCTFail("Expected WebSocket upgrade rejection for HTTP \(status)")
            } catch {
                XCTAssertEqual(socket.failureCode, status)
                XCTAssertFalse(socket.hasAcceptedConnection)
            }
        }
    }

    func testOpenEventsAlwaysSendsGroupProtocolHeaderBeforeGroupsOpen() async throws {
        final class HeaderBox: @unchecked Sendable {
            private let lock = NSLock()
            var value = ""
            func set(_ next: String) {
                lock.lock()
                value = next
                lock.unlock()
            }
            func get() -> String {
                lock.lock()
                defer { lock.unlock() }
                return value
            }
        }
        let captured = HeaderBox()
        let server = try LoopbackHTTPServer { raw in
            captured.set(raw.lowercased())
            let body = #"{"error":"rejected"}"#
            let headers =
                "HTTP/1.1 403 Rejected\r\nContent-Type: application/json\r\n"
                + "Content-Length: \(body.utf8.count)\r\nConnection: close\r\n\r\n"
            return Data((headers + body).utf8)
        }
        defer { server.close() }

        let tokens = MockTokenSource(currentToken: "token-gp2")
        let client = try ServiceClient(authentication: tokens, userID: "user_1", endpoint: server.endpoint)
        XCTAssertFalse(client.acceptsGroupEnvelopes)
        let device = DeviceCredential(id: UUID(), secret: String(repeating: "a", count: 43))
        let socket = try await client.openEvents(device: device)
        defer { socket.close() }
        _ = try? await socket.receiveEvent()
        let rawHeaders = captured.get()
        XCTAssertTrue(
            rawHeaders.contains("x-vipi-group-protocol: 2"),
            "Expected /v1/events upgrade to send X-Vipi-Group-Protocol: 2 when acceptsGroupEnvelopes == false"
        )
        XCTAssertTrue(
            rawHeaders.contains("x-vipi-chat-features: 1"),
            "Expected /v1/events upgrade to send X-Vipi-Chat-Features: 1 so chat_features_v1_until is not cleared"
        )
    }

    func testOpenEventsAlwaysSendsChatFeaturesHeader() async throws {
        final class HeaderBox: @unchecked Sendable {
            private let lock = NSLock()
            var value = ""
            func set(_ next: String) {
                lock.lock()
                value = next
                lock.unlock()
            }
            func get() -> String {
                lock.lock()
                defer { lock.unlock() }
                return value
            }
        }
        let captured = HeaderBox()
        let server = try LoopbackHTTPServer { raw in
            captured.set(raw.lowercased())
            let body = #"{"error":"rejected"}"#
            let headers =
                "HTTP/1.1 403 Rejected\r\nContent-Type: application/json\r\n"
                + "Content-Length: \(body.utf8.count)\r\nConnection: close\r\n\r\n"
            return Data((headers + body).utf8)
        }
        defer { server.close() }

        let tokens = MockTokenSource(currentToken: "token-cf1")
        let client = try ServiceClient(authentication: tokens, userID: "user_1", endpoint: server.endpoint)
        let device = DeviceCredential(id: UUID(), secret: String(repeating: "a", count: 43))
        let socket = try await client.openEvents(device: device)
        defer { socket.close() }
        _ = try? await socket.receiveEvent()
        let rawHeaders = captured.get()
        XCTAssertTrue(
            rawHeaders.contains("x-vipi-chat-features: 1"),
            "Expected /v1/events upgrade to always send X-Vipi-Chat-Features: 1"
        )
    }

    func testGroupComposeSessionStaysNonNilWithoutTranslationOwner() async throws {
        let account = UUID()
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-gcs-\(UUID().uuidString)")
        let vault = try MessageVault(account: account, directory: dir)
        defer {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: dir)
        }
        let core = try MessagingCore(vault: vault)
        let session = ChatSession(
            qualificationAPI: ExpiredTransport(ServiceFailure(status: 503, code: "offline")),
            userID: "user_gcs",
            ready: true)
        session.isGuestAccount = false
        session.translationOwner = nil
        try session.openGroups(vault, core: core)
        defer { try? session.close() }
        XCTAssertNotNil(session.groupComposeSession)
        session.isGuestAccount = true
        XCTAssertNil(session.groupComposeSession)
        session.isGuestAccount = false
        session.ready = false
        XCTAssertNil(session.groupComposeSession)
    }

    func testIdentityLinkRetriesMeRequestAfterTokenRefreshOn401() async throws {
        try await withRestoredKeychain([
            "session", "pending-sign-in", "pending-identity-link",
            "profile-user_old_link_fixture", "profile-user_new_link_fixture"
        ]) {
            let accountID = UUID()
            let intent = IdentityLinkIntent(
                accountID: accountID, requestID: UUID(), oldUserID: "user_old_link_fixture",
                deviceID: UUID(), deviceSecret: String(repeating: "b", count: 43))
            let oldSession = VipiSession(
                userID: intent.oldUserID, accessToken: "old-access", refreshToken: "old-refresh",
                authority: .vipiProduction)
            let candidate = VipiSession(
                userID: "user_new_link_fixture", accessToken: "new-access-1", refreshToken: "new-refresh-1",
                authority: .fallsoftVipiProduction)
            let journal = try IdentityLinkJournal(intent: intent, candidate: candidate)
            try KeychainStore.save(JSONEncoder().encode(oldSession), account: "session")
            try KeychainStore.save(JSONEncoder().encode(journal), account: "pending-identity-link")

            let auth = AuthenticationManager()
            let refreshCount = Box(0)
            auth.qualificationRefreshExchange = { token, authority in
                XCTAssertEqual(token, "new-refresh-1")
                XCTAssertEqual(authority, .fallsoftVipiProduction)
                refreshCount.update { $0 += 1 }
                return .init(userID: candidate.userID, accessToken: "new-access-2", refreshToken: "new-refresh-2")
            }

            let meTokens = Box<[String]>([])
            auth.qualificationLinkRequest = { method, _, _, token, _ in
                if method == "POST" {
                    return try JSONSerialization.data(withJSONObject: [
                        "request_id": intent.requestID.uuidString,
                        "account_id": intent.accountID.uuidString,
                        "authority_id": IdentityAuthority.fallsoftVipiProduction.rawValue,
                        "authentication_subject": candidate.userID,
                        "binding_revision": 1
                    ])
                }
                meTokens.update { $0.append(token) }
                if token == "new-access-1" {
                    throw ServiceFailure(status: 401, code: "service_unavailable")
                }
                XCTAssertEqual(token, "new-access-2")
                return try JSONEncoder().encode(
                    IdentityLinkProfile(id: accountID, username: "linked_user", display_name: "Linked"))
            }

            await auth.resumeFallsoftLink()
            XCTAssertNil(auth.errorMessage)
            XCTAssertEqual(refreshCount.get(), 1)
            XCTAssertEqual(meTokens.get(), ["new-access-1", "new-access-2"])
            XCTAssertEqual(auth.session?.userID, candidate.userID)
            XCTAssertEqual(auth.session?.accessToken, "new-access-2")
            XCTAssertEqual(auth.session?.refreshToken, "new-refresh-2")
            XCTAssertNil(try KeychainStore.read(account: "pending-identity-link"))
        }
    }
}
