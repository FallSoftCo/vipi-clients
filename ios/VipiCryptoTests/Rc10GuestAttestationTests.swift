import CryptoKit
import DeviceCheck
import Foundation
import VipiCore
import XCTest

@testable import Vipi

final class Rc10GuestAttestationTests: XCTestCase {
    private final class LockedBox<Value>: @unchecked Sendable {
        private let lock = NSLock()
        private var storage: Value

        init(_ initial: Value) {
            storage = initial
        }

        func read() -> Value {
            lock.withLock { storage }
        }

        func update(_ body: (inout Value) -> Void) {
            lock.withLock { body(&storage) }
        }
    }

    private final class StubURLProtocol: URLProtocol {
        nonisolated(unsafe) static var handler: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))?
        private static let lock = NSLock()

        static func setHandler(_ next: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))?) {
            lock.withLock { handler = next }
        }

        private static func currentHandler() -> (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))? {
            lock.withLock { handler }
        }

        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

        override func startLoading() {
            guard let handler = Self.currentHandler() else {
                client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
                return
            }
            do {
                let (response, data) = try handler(request)
                client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: data)
                client?.urlProtocolDidFinishLoading(self)
            } catch {
                client?.urlProtocol(self, didFailWithError: error)
            }
        }

        override func stopLoading() {}
    }

    private final class HangingURLProtocol: URLProtocol {
        private static let startedCount = LockedBox(0)
        private static let stoppedCount = LockedBox(0)

        static func reset() {
            startedCount.update { $0 = 0 }
            stoppedCount.update { $0 = 0 }
        }

        static func counts() -> (started: Int, stopped: Int) {
            (startedCount.read(), stoppedCount.read())
        }

        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

        override func startLoading() {
            Self.startedCount.update { $0 += 1 }
        }

        override func stopLoading() {
            Self.stoppedCount.update { $0 += 1 }
        }
    }

    private final class FakeAppAttestDriver: AppAttestDriving, @unchecked Sendable {
        private let lock = NSLock()
        private let supported: Bool
        private let keyResult: Result<String, any Error>
        private let attestResult: Result<Data, any Error>
        private var generateCalls = 0
        private var attestCalls = 0
        private var capturedKeyID: String?
        private var capturedClientDataHash: Data?

        init(
            isSupported: Bool,
            keyResult: Result<String, any Error> = .success("dGVzdC1rZXktaWQ="),
            attestResult: Result<Data, any Error> = .success(Data([0xA3, 0x01, 0x02, 0x03]))
        ) {
            self.supported = isSupported
            self.keyResult = keyResult
            self.attestResult = attestResult
        }

        var isSupported: Bool { supported }

        func snapshot() -> (generateCalls: Int, attestCalls: Int, keyID: String?, clientDataHash: Data?) {
            lock.withLock { (generateCalls, attestCalls, capturedKeyID, capturedClientDataHash) }
        }

        func generateKey() async throws -> String {
            lock.withLock { generateCalls += 1 }
            return try keyResult.get()
        }

        func attestKey(_ keyID: String, clientDataHash: Data) async throws -> Data {
            lock.withLock {
                attestCalls += 1
                capturedKeyID = keyID
                capturedClientDataHash = clientDataHash
            }
            return try attestResult.get()
        }
    }

    private final class HangingAppAttestDriver: AppAttestDriving, @unchecked Sendable {
        private let lock = NSLock()
        private let hangOnGenerate: Bool
        private let hangOnAttest: Bool
        private let onGenerateStarted: (@Sendable () -> Void)?
        private var generateCalls = 0
        private var attestCalls = 0

        init(
            hangOnGenerate: Bool,
            hangOnAttest: Bool,
            onGenerateStarted: (@Sendable () -> Void)? = nil
        ) {
            self.hangOnGenerate = hangOnGenerate
            self.hangOnAttest = hangOnAttest
            self.onGenerateStarted = onGenerateStarted
        }

        var isSupported: Bool { true }

        func snapshot() -> (generateCalls: Int, attestCalls: Int) {
            lock.withLock { (generateCalls, attestCalls) }
        }

        func generateKey() async throws -> String {
            lock.withLock { generateCalls += 1 }
            onGenerateStarted?()
            if hangOnGenerate {
                return await withCheckedContinuation { (_: CheckedContinuation<String, Never>) in }
            }
            return "dGVzdC1rZXktaWQ="
        }

        func attestKey(_ keyID: String, clientDataHash: Data) async throws -> Data {
            lock.withLock { attestCalls += 1 }
            if hangOnAttest {
                return await withCheckedContinuation { (_: CheckedContinuation<Data, Never>) in }
            }
            return Data([0xA3, 0x01, 0x02, 0x03])
        }
    }

    private final class InMemoryKeychain: @unchecked Sendable {
        private let lock = NSLock()
        private var store: [String: Data] = [:]

        func read(_ account: String) -> Data? { lock.withLock { store[account] } }
        func save(_ data: Data, _ account: String) { lock.withLock { store[account] = data } }
        func delete(_ account: String) { _ = lock.withLock { store.removeValue(forKey: account) } }
    }

    private static func makeHTTPResponse(url: URL, status: Int) -> HTTPURLResponse {
        HTTPURLResponse(
            url: url,
            statusCode: status,
            httpVersion: "HTTP/1.1",
            headerFields: ["Content-Type": "application/json"]
        )!
    }

    private static func makeBodyData(from request: URLRequest) -> Data {
        if let body = request.httpBody { return body }
        guard let stream = request.httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let count = stream.read(&buffer, maxLength: buffer.count)
            if count > 0 { data.append(buffer, count: count) } else { break }
        }
        return data
    }

    private func makeTempDir() -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("rc10-attest-" + UUID().uuidString)
        addTeardownBlock {
            try? FileManager.default.removeItem(at: dir)
        }
        return dir
    }

    override func tearDown() {
        StubURLProtocol.setHandler(nil)
        HangingURLProtocol.reset()
        super.tearDown()
    }

    func testAttestationProtocolMatchesCanonicalContract() throws {
        let bundle = Bundle(for: Self.self)
        let url = try XCTUnwrap(
            bundle.url(forResource: "attestation-v1", withExtension: "json"),
            "attestation-v1.json must be bundled in VipiCryptoTests resources"
        )
        let root = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        XCTAssertEqual(root["version"] as? Int, GuestAttestationProtocol.version)

        let challenge = try XCTUnwrap(root["challenge_endpoint"] as? [String: Any])
        XCTAssertEqual(challenge["method"] as? String, GuestAttestationProtocol.challengeMethod)
        XCTAssertEqual(challenge["path"] as? String, GuestAttestationProtocol.challengePath)
        XCTAssertEqual(challenge["status"] as? Int, GuestAttestationProtocol.challengeStatus)
        XCTAssertEqual(
            Set(challenge["request_fields"] as? [String] ?? []),
            GuestAttestationProtocol.challengeRequestFields
        )
        XCTAssertEqual(
            Set(challenge["response_fields"] as? [String] ?? []),
            GuestAttestationProtocol.challengeResponseFields
        )

        XCTAssertEqual(
            Set(root["session_attestation_fields"] as? [String] ?? []),
            GuestAttestationProtocol.sessionFields
        )
        XCTAssertTrue((root["providers"] as? [String] ?? []).contains(GuestAttestationProtocol.provider))
        XCTAssertTrue((root["platforms"] as? [String] ?? []).contains(GuestAttestationProtocol.platform))

        let ios = try XCTUnwrap(root["ios_app_attest"] as? [String: Any])
        XCTAssertEqual(ios["team_id"] as? String, GuestAttestationProtocol.teamID)
        XCTAssertEqual(ios["bundle_id"] as? String, GuestAttestationProtocol.bundleID)

        let errorCodes = Set(root["error_codes"] as? [String] ?? [])
        XCTAssertTrue(errorCodes.isSubset(of: GuestProtocol.errorCodes))
        for code in errorCodes {
            XCTAssertNotNil(VipiErrorCopy.descriptor(code: code), "Missing VipiErrorCopy for \(code)")
        }
    }

    func testCreateSessionPayloadEncodingWithAndWithoutAttestationFields() throws {
        let device = try DeviceCredential.generate()

        let without = try XCTUnwrap(
            GuestSessionAPI.makeCreateSessionPayload(requestKind: .organic, device: device)
        )
        XCTAssertEqual(without["device_id"] as? String, device.id.uuidString.lowercased())
        XCTAssertEqual(without["device_secret"] as? String, device.secret)
        for field in GuestAttestationProtocol.sessionFields {
            XCTAssertNil(without[field], "Expected \(field) to be omitted when nil")
        }

        let withBlank = try XCTUnwrap(
            GuestSessionAPI.makeCreateSessionPayload(
                requestKind: .organic,
                device: device,
                attestationToken: "  ",
                attestationProvider: "",
                attestationChallengeID: "\n",
                attestationKeyID: "   "
            )
        )
        for field in GuestAttestationProtocol.sessionFields {
            XCTAssertNil(withBlank[field], "Expected blank \(field) to be omitted")
        }

        let orphanedNil = try XCTUnwrap(
            GuestSessionAPI.makeCreateSessionPayload(
                requestKind: .organic,
                device: device,
                attestationToken: nil,
                attestationProvider: GuestAttestationProtocol.provider,
                attestationChallengeID: UUID().uuidString.lowercased(),
                attestationKeyID: "a2V5LWlk"
            )
        )
        for field in GuestAttestationProtocol.sessionFields {
            XCTAssertNil(orphanedNil[field], "Expected orphaned \(field) omitted when token is nil")
        }

        let orphanedBlank = try XCTUnwrap(
            GuestSessionAPI.makeCreateSessionPayload(
                requestKind: .organic,
                device: device,
                attestationToken: "   ",
                attestationProvider: GuestAttestationProtocol.provider,
                attestationChallengeID: UUID().uuidString.lowercased(),
                attestationKeyID: "a2V5LWlk"
            )
        )
        for field in GuestAttestationProtocol.sessionFields {
            XCTAssertNil(orphanedBlank[field], "Expected orphaned \(field) omitted when token is blank")
        }

        let legacyOnly = try XCTUnwrap(
            GuestSessionAPI.makeCreateSessionPayload(
                requestKind: .inviteToken("tok_123"),
                device: device,
                attestationToken: "legacy-token"
            )
        )
        XCTAssertEqual(legacyOnly["invite_token"] as? String, "tok_123")
        XCTAssertEqual(legacyOnly["attestation_token"] as? String, "legacy-token")
        XCTAssertNil(legacyOnly["attestation_provider"])
        XCTAssertNil(legacyOnly["attestation_challenge_id"])
        XCTAssertNil(legacyOnly["attestation_key_id"])

        let challengeID = UUID().uuidString.lowercased()
        let full = try XCTUnwrap(
            GuestSessionAPI.makeCreateSessionPayload(
                requestKind: .inviteUsername("maya"),
                device: device,
                attestationToken: "Y2Jvci1vYmo=",
                attestationProvider: GuestAttestationProtocol.provider,
                attestationChallengeID: challengeID,
                attestationKeyID: "a2V5LWlk"
            )
        )
        let roundTripped = try XCTUnwrap(
            JSONSerialization.jsonObject(with: JSONSerialization.data(withJSONObject: full)) as? [String: Any]
        )
        XCTAssertEqual(roundTripped["invite_username"] as? String, "maya")
        XCTAssertEqual(roundTripped["attestation_token"] as? String, "Y2Jvci1vYmo=")
        XCTAssertEqual(roundTripped["attestation_provider"] as? String, "app_attest")
        XCTAssertEqual(roundTripped["attestation_challenge_id"] as? String, challengeID)
        XCTAssertEqual(roundTripped["attestation_key_id"] as? String, "a2V5LWlk")

        XCTAssertNil(
            GuestSessionAPI.makeCreateSessionPayload(requestKind: .groupInviteRequiresSignIn, device: device)
        )
    }

    func testAttestReturnsNilGracefullyWhenUnsupportedChallengeFailsOrDeviceCheckErrors() async {
        let deviceID = UUID()
        let httpCalls = LockedBox(0)

        StubURLProtocol.setHandler { request in
            httpCalls.update { $0 += 1 }
            let data = try JSONSerialization.data(withJSONObject: ["error": "attestation_not_configured"])
            return (Self.makeHTTPResponse(url: request.url!, status: 503), data)
        }

        // Unsupported OS / Simulator skips challenge request and key generation entirely.
        let unsupportedDriver = FakeAppAttestDriver(isSupported: false)
        let unsupportedAPI = GuestSessionAPI(
            protocolClasses: [StubURLProtocol.self],
            appAttestDriver: unsupportedDriver
        )
        let unsupportedResult = await unsupportedAPI.attestGuestSession(deviceID: deviceID)
        XCTAssertNil(unsupportedResult)
        XCTAssertEqual(httpCalls.read(), 0)
        XCTAssertEqual(unsupportedDriver.snapshot().generateCalls, 0)
        XCTAssertEqual(unsupportedDriver.snapshot().attestCalls, 0)

        // Challenge HTTP 503 returns nil without generating a hardware key.
        let supportedDriver = FakeAppAttestDriver(isSupported: true)
        let failingAPI = GuestSessionAPI(
            protocolClasses: [StubURLProtocol.self],
            appAttestDriver: supportedDriver
        )
        let challengeFailed = await failingAPI.attestGuestSession(deviceID: deviceID)
        XCTAssertNil(challengeFailed)
        XCTAssertEqual(httpCalls.read(), 1)
        XCTAssertEqual(supportedDriver.snapshot().generateCalls, 0)

        // Malformed / blank challenge response returns nil gracefully.
        let badPayloads: [String] = [
            "not-json",
            #"{"challenge_id":"","nonce":"abc","expires_at":"2099-01-01T00:00:00Z"}"#,
            #"{"challenge_id":"123","nonce":"   ","expires_at":"2099-01-01T00:00:00Z"}"#,
            #"{"challenge_id":"123","nonce":"abc","expires_at":""}"#
        ]
        for bad in badPayloads {
            StubURLProtocol.setHandler { request in
                (Self.makeHTTPResponse(url: request.url!, status: 200), Data(bad.utf8))
            }
            let parsed = await failingAPI.fetchAttestationChallenge(deviceID: deviceID)
            XCTAssertNil(parsed, "Expected nil for malformed challenge payload: \(bad)")
        }

        // Hanging challenge request is cancelled cleanly by bounded timeout.
        HangingURLProtocol.reset()
        let timeoutAPI = GuestSessionAPI(
            protocolClasses: [HangingURLProtocol.self],
            appAttestDriver: FakeAppAttestDriver(isSupported: true),
            challengeTimeout: 0.15
        )
        let start = ContinuousClock.now
        let timedOut = await timeoutAPI.attestGuestSession(deviceID: deviceID)
        let elapsed = start.duration(to: .now)
        XCTAssertNil(timedOut)
        XCTAssertLessThan(elapsed, .seconds(2))
        XCTAssertEqual(HangingURLProtocol.counts().started, 1)

        // Valid challenge + DCError.serverUnavailable on generateKey / attestKey returns nil.
        let challengeID = UUID().uuidString.lowercased()
        StubURLProtocol.setHandler { request in
            let body = try JSONSerialization.data(withJSONObject: [
                "challenge_id": challengeID,
                "nonce": "nonce-b64url-fixture",
                "expires_at": "2099-01-01T00:02:00Z"
            ])
            return (Self.makeHTTPResponse(url: request.url!, status: 200), body)
        }

        let failingKeyDriver = FakeAppAttestDriver(
            isSupported: true,
            keyResult: .failure(DCError(.serverUnavailable))
        )
        let failingKeyAPI = GuestSessionAPI(
            protocolClasses: [StubURLProtocol.self],
            appAttestDriver: failingKeyDriver
        )
        let keyFailed = await failingKeyAPI.attestGuestSession(deviceID: deviceID)
        XCTAssertNil(keyFailed)
        XCTAssertEqual(failingKeyDriver.snapshot().generateCalls, 1)
        XCTAssertEqual(failingKeyDriver.snapshot().attestCalls, 0)

        let failingAttestDriver = FakeAppAttestDriver(
            isSupported: true,
            attestResult: .failure(DCError(.serverUnavailable))
        )
        let failingAttestAPI = GuestSessionAPI(
            protocolClasses: [StubURLProtocol.self],
            appAttestDriver: failingAttestDriver
        )
        let attestFailed = await failingAttestAPI.attestGuestSession(deviceID: deviceID)
        XCTAssertNil(attestFailed)
        XCTAssertEqual(failingAttestDriver.snapshot().generateCalls, 1)
        XCTAssertEqual(failingAttestDriver.snapshot().attestCalls, 1)
    }

    @MainActor func testStartGuestSessionSendsAttestationFieldsAndSurfacesEnforce403() async throws {
        let challengeID = UUID().uuidString.lowercased()
        let nonce = "dGVzdC1ub25jZS1mb3Itc2hhMjU2"
        let keyID = "aGFyZHdhcmUta2V5LWlk"
        let cborObject = Data([0xA3, 0x63, 0x66, 0x6D, 0x74, 0x01, 0x02, 0x03])
        let expectedGuestID = UUID()
        let peerID = UUID()

        let requests = LockedBox<[(path: String, method: String?, body: [String: Any])]>([])
        StubURLProtocol.setHandler { request in
            let path = request.url?.path ?? ""
            let body =
                (try? JSONSerialization.jsonObject(with: Self.makeBodyData(from: request)) as? [String: Any]) ?? [:]
            requests.update { $0.append((path, request.httpMethod, body)) }

            if path == GuestAttestationProtocol.challengePath {
                let data = try JSONSerialization.data(withJSONObject: [
                    "challenge_id": challengeID,
                    "nonce": nonce,
                    "expires_at": "2099-01-01T00:02:00Z"
                ])
                return (Self.makeHTTPResponse(url: request.url!, status: 200), data)
            }
            if path == GuestProtocol.createSessionPath {
                let data = try JSONSerialization.data(withJSONObject: [
                    "access_token": "guest-jwt-rc10",
                    "expires_at": "2099-01-01T01:00:00+00:00",
                    "id": expectedGuestID.uuidString.lowercased(),
                    "device_id": body["device_id"] as? String ?? "",
                    "username": "g_rc10test012345",
                    "display_name": "Guest",
                    "is_guest": true,
                    "guest_origin": "organic",
                    "guest_allowed_peer_id": peerID.uuidString.lowercased(),
                    "guest_outbound_count": 0,
                    "guest_outbound_cap": 4,
                    "guest_expires_at": "2099-01-08T00:00:00+00:00",
                    "peer": [
                        "id": peerID.uuidString.lowercased(),
                        "username": "rjuniyer",
                        "display_name": "Arjun"
                    ]
                ])
                return (Self.makeHTTPResponse(url: request.url!, status: 201), data)
            }
            throw URLError(.badURL)
        }

        let driver = FakeAppAttestDriver(
            isSupported: true,
            keyResult: .success(keyID),
            attestResult: .success(cborObject)
        )
        let keychain = InMemoryKeychain()
        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) },
            guestAPI: GuestSessionAPI(protocolClasses: [StubURLProtocol.self], appAttestDriver: driver),
            qualificationGuestVaultDirectory: makeTempDir()
        )
        addTeardownBlock { KeychainStore.delete(account: "messages-" + expectedGuestID.uuidString.lowercased()) }

        let started = await auth.startGuestSession(pendingInvitation: nil, invitationUsername: nil)
        guard case .started(let record, _) = started else {
            return XCTFail("Expected started outcome, got \(started)")
        }

        let seen = requests.read()
        XCTAssertEqual(seen.map(\.path), [GuestAttestationProtocol.challengePath, GuestProtocol.createSessionPath])
        XCTAssertEqual(seen[0].method, "POST")
        XCTAssertEqual(seen[0].body["device_id"] as? String, record.deviceID.uuidString.lowercased())
        XCTAssertEqual(seen[0].body["platform"] as? String, "ios")

        let expectedHash = Data(SHA256.hash(data: Data(nonce.utf8)))
        let driverSnapshot = driver.snapshot()
        XCTAssertEqual(driverSnapshot.generateCalls, 1)
        XCTAssertEqual(driverSnapshot.attestCalls, 1)
        XCTAssertEqual(driverSnapshot.keyID, keyID)
        XCTAssertEqual(driverSnapshot.clientDataHash, expectedHash)

        XCTAssertEqual(seen[1].body["attestation_token"] as? String, cborObject.base64EncodedString())
        XCTAssertEqual(seen[1].body["attestation_provider"] as? String, "app_attest")
        XCTAssertEqual(seen[1].body["attestation_challenge_id"] as? String, challengeID)
        XCTAssertEqual(seen[1].body["attestation_key_id"] as? String, keyID)

        // Enforce-mode 403 attestation_failed surfaces existing VipiErrorCopy message.
        let enforcedRequests = LockedBox<[(path: String, body: [String: Any])]>([])
        StubURLProtocol.setHandler { request in
            let path = request.url?.path ?? ""
            let body =
                (try? JSONSerialization.jsonObject(with: Self.makeBodyData(from: request)) as? [String: Any]) ?? [:]
            enforcedRequests.update { $0.append((path, body)) }
            if path == GuestAttestationProtocol.challengePath {
                let data = try JSONSerialization.data(withJSONObject: ["error": "attestation_not_configured"])
                return (Self.makeHTTPResponse(url: request.url!, status: 503), data)
            }
            let data = try JSONSerialization.data(withJSONObject: ["error": "attestation_failed"])
            return (Self.makeHTTPResponse(url: request.url!, status: 403), data)
        }
        let enforced = await auth.startGuestSession(pendingInvitation: nil, invitationUsername: nil)
        guard case .failed(code: "attestation_failed", status: 403) = enforced else {
            return XCTFail("Expected 403 attestation_failed, got \(enforced)")
        }
        let enforcedSeen = enforcedRequests.read()
        XCTAssertEqual(
            enforcedSeen.map(\.path),
            [GuestAttestationProtocol.challengePath, GuestProtocol.createSessionPath]
        )
        for field in GuestAttestationProtocol.sessionFields {
            XCTAssertNil(enforcedSeen[1].body[field], "Expected \(field) omitted after challenge failure")
        }
        XCTAssertEqual(auth.guestFlowState, .failed(code: "attestation_failed", status: 403))
        XCTAssertEqual(
            auth.errorMessage,
            VipiErrorCopy.message(for: ServiceFailure(status: 403, code: "attestation_failed"), context: .auth)
        )

        // Explicit attestationToken bypasses challenge fetch and preserves legacy caller behavior.
        let explicitRequests = LockedBox<[(path: String, body: [String: Any])]>([])
        StubURLProtocol.setHandler { request in
            let path = request.url?.path ?? ""
            let body =
                (try? JSONSerialization.jsonObject(with: Self.makeBodyData(from: request)) as? [String: Any]) ?? [:]
            explicitRequests.update { $0.append((path, body)) }
            let data = try JSONSerialization.data(withJSONObject: ["error": "attestation_failed"])
            return (Self.makeHTTPResponse(url: request.url!, status: 403), data)
        }
        _ = await auth.startGuestSession(
            pendingInvitation: nil,
            invitationUsername: nil,
            attestationToken: "explicit-token"
        )
        let explicitSeen = explicitRequests.read()
        XCTAssertEqual(explicitSeen.map(\.path), [GuestProtocol.createSessionPath])
        XCTAssertEqual(explicitSeen[0].body["attestation_token"] as? String, "explicit-token")
    }

    func testHangingDriverReturnsNilWithoutStalling() async {
        let deviceID = UUID()
        let challengeID = UUID().uuidString.lowercased()
        StubURLProtocol.setHandler { request in
            let body = try JSONSerialization.data(withJSONObject: [
                "challenge_id": challengeID,
                "nonce": "hanging-driver-nonce",
                "expires_at": "2099-01-01T00:02:00Z"
            ])
            return (Self.makeHTTPResponse(url: request.url!, status: 200), body)
        }

        let hangingGenerate = HangingAppAttestDriver(hangOnGenerate: true, hangOnAttest: false)
        let generateAPI = GuestSessionAPI(
            protocolClasses: [StubURLProtocol.self],
            appAttestDriver: hangingGenerate,
            challengeTimeout: 2,
            attestTimeout: 0.15
        )
        let genStart = ContinuousClock.now
        let genResult = await generateAPI.attestGuestSession(deviceID: deviceID)
        let genElapsed = genStart.duration(to: .now)
        XCTAssertNil(genResult)
        XCTAssertLessThan(genElapsed, .seconds(2))
        XCTAssertEqual(hangingGenerate.snapshot().generateCalls, 1)
        XCTAssertEqual(hangingGenerate.snapshot().attestCalls, 0)

        let hangingAttest = HangingAppAttestDriver(hangOnGenerate: false, hangOnAttest: true)
        let attestAPI = GuestSessionAPI(
            protocolClasses: [StubURLProtocol.self],
            appAttestDriver: hangingAttest,
            challengeTimeout: 2,
            attestTimeout: 0.15
        )
        let attestStart = ContinuousClock.now
        let attestResult = await attestAPI.attestGuestSession(deviceID: deviceID)
        let attestElapsed = attestStart.duration(to: .now)
        XCTAssertNil(attestResult)
        XCTAssertLessThan(attestElapsed, .seconds(2))
        XCTAssertEqual(hangingAttest.snapshot().generateCalls, 1)
        XCTAssertEqual(hangingAttest.snapshot().attestCalls, 1)
    }

    @MainActor func testCancelledStartGuestSessionDoesNotPostCreateSession() async throws {
        let challengeID = UUID().uuidString.lowercased()
        let requests = LockedBox<[String]>([])
        StubURLProtocol.setHandler { request in
            let path = request.url?.path ?? ""
            requests.update { $0.append(path) }
            let body = try JSONSerialization.data(withJSONObject: [
                "challenge_id": challengeID,
                "nonce": "cancel-nonce",
                "expires_at": "2099-01-01T00:02:00Z"
            ])
            return (Self.makeHTTPResponse(url: request.url!, status: 200), body)
        }

        let (startedStream, startedContinuation) = AsyncStream.makeStream(of: Void.self)
        let hangingDriver = HangingAppAttestDriver(
            hangOnGenerate: true,
            hangOnAttest: false,
            onGenerateStarted: {
                startedContinuation.yield(())
                startedContinuation.finish()
            }
        )
        let keychain = InMemoryKeychain()
        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) },
            guestAPI: GuestSessionAPI(
                protocolClasses: [StubURLProtocol.self],
                appAttestDriver: hangingDriver,
                challengeTimeout: 5,
                attestTimeout: 5
            ),
            qualificationGuestVaultDirectory: makeTempDir()
        )

        let start = ContinuousClock.now
        let task = Task { @MainActor in
            defer { startedContinuation.finish() }
            return await auth.startGuestSession(pendingInvitation: nil, invitationUsername: nil)
        }
        let guardTimer = Task {
            try? await Task.sleep(for: .seconds(2))
            startedContinuation.finish()
        }
        var didStart = false
        for await _ in startedStream {
            didStart = true
            break
        }
        guardTimer.cancel()
        XCTAssertTrue(didStart, "Expected generateKey to start before cancellation")
        task.cancel()
        let outcome = await task.value
        let elapsed = start.duration(to: .now)

        guard case .failed(code: "cancelled", status: 0) = outcome else {
            return XCTFail("Expected cancelled outcome, got \(outcome)")
        }
        XCTAssertLessThan(elapsed, .seconds(2))
        XCTAssertEqual(auth.guestFlowState, .idle)
        XCTAssertNil(auth.errorMessage)
        XCTAssertEqual(requests.read(), [GuestAttestationProtocol.challengePath])
    }
}
