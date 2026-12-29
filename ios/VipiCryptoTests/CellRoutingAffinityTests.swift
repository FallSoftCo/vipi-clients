import Foundation
import os
import VipiCore
import XCTest
@testable import Vipi

private final class CellStubURLProtocol: URLProtocol {
    nonisolated(unsafe) static var handler: ((URLRequest) throws -> (HTTPURLResponse, Data))?

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        guard let handler = Self.handler else {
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

@MainActor
private final class StaticTokenSource: ChatAccessTokenSource {
    func accessToken(for userID: String, rejected: String?) async throws -> String {
        "test-token"
    }
}

final class CellRoutingAffinityTests: XCTestCase {
    private func makeDefaultsSuite() -> (UserDefaults, String) {
        let suiteName = "co.fallsoft.vipi.cell-test.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        addTeardownBlock {
            UserDefaults(suiteName: suiteName)?.removePersistentDomain(forName: suiteName)
        }
        return (defaults, suiteName)
    }

    func testNotificationAccessPersistsRevalidatesAndClears() {
        let (defaults, _) = makeDefaultsSuite()
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL(defaults: defaults))
        XCTAssertEqual(
            CellRoutingStore.effectiveAPIBaseURL(defaults: defaults).absoluteString,
            CellRoutingStore.activeBootstrapBaseURL
        )

        let saved = CellRoutingStore.savePinnedHomeCellURL(
            "HTTPS://ASH.API.MAMBOVIPI.APP:443/",
            defaults: defaults
        )
        XCTAssertEqual(saved, "https://ash.api.mambovipi.app")
        XCTAssertEqual(
            CellRoutingStore.pinnedHomeCellURL(defaults: defaults),
            "https://ash.api.mambovipi.app"
        )
        XCTAssertEqual(
            CellRoutingStore.effectiveAPIBaseURL(defaults: defaults).absoluteString,
            "https://ash.api.mambovipi.app"
        )

        // Rejected save does not overwrite valid value
        XCTAssertNil(
            CellRoutingStore.savePinnedHomeCellURL("https://evil.com", defaults: defaults)
        )
        XCTAssertEqual(
            CellRoutingStore.pinnedHomeCellURL(defaults: defaults),
            "https://ash.api.mambovipi.app"
        )

        // Tampered App Group value fails closed on NSE/app read
        defaults.set("http://ash.api.mambovipi.app", forKey: CellRoutingPolicy.appGroupDefaultsKey)
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL(defaults: defaults))
        XCTAssertEqual(
            CellRoutingStore.effectiveAPIBaseURL(defaults: defaults).absoluteString,
            CellRoutingStore.activeBootstrapBaseURL
        )

        defaults.set(
            "https://evil.ash.api.mambovipi.app",
            forKey: CellRoutingPolicy.appGroupDefaultsKey
        )
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL(defaults: defaults))

        // Valid write then clear removes key completely
        XCTAssertNotNil(
            CellRoutingStore.savePinnedHomeCellURL(
                "https://eu.api.mambovipi.app",
                defaults: defaults
            )
        )
        CellRoutingStore.clearPinnedHomeCellURL(defaults: defaults)
        XCTAssertNil(defaults.string(forKey: CellRoutingPolicy.appGroupDefaultsKey))
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL(defaults: defaults))
    }

    func testServerClockAcceptsRegionalHomeCellsAndRejectsSpoofHosts() {
        let clock = ServerClock()
        let now: Int64 = 1_760_000_000_000
        clock.recordAuthenticatedSample(
            serverNowMs: now,
            rttMs: 10,
            fromExplicitEndpoint: true,
            responseURL: URL(string: "https://ash.api.mambovipi.app/v1/sender-certificate"),
            expectedBaseURL: URL(string: "https://ash.api.mambovipi.app"),
            localWallMs: now,
            monoMs: 5_000
        )
        XCTAssertNotNil(clock.anchoredServerNowMs(localWallMs: now, monoMs: 5_000))

        let spoofClock = ServerClock()
        spoofClock.recordAuthenticatedSample(
            serverNowMs: now,
            rttMs: 10,
            fromExplicitEndpoint: true,
            responseURL: URL(string: "https://evil.ash.api.mambovipi.app/v1/sender-certificate"),
            expectedBaseURL: URL(string: "https://evil.ash.api.mambovipi.app"),
            localWallMs: now,
            monoMs: 5_000
        )
        XCTAssertNil(spoofClock.anchoredServerNowMs(localWallMs: now, monoMs: 5_000))
    }

    @MainActor
    func testServiceClientRefreshHomeCellAffinityCoversAllOutcomes() async throws {
        let (defaults, suiteName) = makeDefaultsSuite()
        let auth = StaticTokenSource()
        let client = try ServiceClient(
            authentication: auth,
            userID: "user_cell_ios",
            protocolClasses: [CellStubURLProtocol.self],
            endpointProvider: {
                CellRoutingStore.effectiveAPIBaseURL(defaults: UserDefaults(suiteName: suiteName))
            }
        )
        var status = 200
        var body = Data(
            """
            {"cell_id":"us-ash-1","public_url":"https://ash.api.mambovipi.app","home_cell_id":"eu-fsn-1","home_public_url":"https://eu.api.mambovipi.app"}
            """.utf8
        )
        var seenHosts: [String] = []
        CellStubURLProtocol.handler = { req in
            if let host = req.url?.host { seenHosts.append(host) }
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: status, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            return (resp, body)
        }
        defer { CellStubURLProtocol.handler = nil }

        let pinned = await client.refreshHomeCellAffinity(defaults: defaults)
        XCTAssertEqual(pinned, .pinned(URL(string: "https://eu.api.mambovipi.app")!))
        XCTAssertEqual(seenHosts.last, URL(string: CellRoutingStore.activeBootstrapBaseURL)!.host)

        // Second call now targets pinned host directly and returns unchanged
        let unchanged = await client.refreshHomeCellAffinity(defaults: defaults)
        XCTAssertEqual(unchanged, .unchanged(URL(string: "https://eu.api.mambovipi.app")!))
        XCTAssertEqual(seenHosts.last, "eu.api.mambovipi.app")

        // Legacy single-cell 404 gracefully falls back without clearing existing pin
        status = 404
        body = Data("{\"detail\":\"Not Found\"}".utf8)
        let missing = await client.refreshHomeCellAffinity(defaults: defaults)
        XCTAssertEqual(missing, .unavailable)
        XCTAssertEqual(
            CellRoutingStore.pinnedHomeCellURL(defaults: defaults),
            "https://eu.api.mambovipi.app"
        )

        // Single-cell null home_public_url gracefully returns unavailable
        status = 200
        body = Data("{\"cell_id\":\"single\",\"home_public_url\":null}".utf8)
        let nullCell = await client.refreshHomeCellAffinity(defaults: defaults)
        XCTAssertEqual(nullCell, .unavailable)

        // Malicious host is rejected and does not overwrite valid pin
        body = Data("{\"cell_id\":\"us-ash-1\",\"home_public_url\":\"https://evil.com\"}".utf8)
        let rejected = await client.refreshHomeCellAffinity(defaults: defaults)
        XCTAssertEqual(rejected, .rejected)
        XCTAssertEqual(
            CellRoutingStore.pinnedHomeCellURL(defaults: defaults),
            "https://eu.api.mambovipi.app"
        )
    }

    func testEnvelopeEndpointRevalidatesPinnedCell() {
        let (defaults, _) = makeDefaultsSuite()
        _ = CellRoutingStore.savePinnedHomeCellURL(
            "https://ap.api.mambovipi.app",
            defaults: defaults
        )
        let effective = CellRoutingStore.effectiveAPIBaseURL(defaults: defaults)
        XCTAssertEqual(
            NotificationServiceProcessor.envelopeEndpoint(for: effective).absoluteString,
            "https://ap.api.mambovipi.app/v1/notifications/envelope"
        )
        XCTAssertEqual(
            NotificationServiceReceiptFlush.apiURL(
                for: NotificationServiceProcessor.envelopeEndpoint(for: effective),
                path: "/v1/notifications/sealed-receipt"
            ).absoluteString,
            "https://ap.api.mambovipi.app/v1/notifications/sealed-receipt"
        )
    }

    func testServerClockRejectsSandboxAndCrossEnvironmentTimestamps() {
        let now: Int64 = 1_760_000_000_000
        let prodClock = ServerClock()
        prodClock.recordAuthenticatedSample(
            serverNowMs: now,
            rttMs: 10,
            fromExplicitEndpoint: true,
            responseURL: URL(string: "https://sandbox.api.mambovipi.app/v1/sender-certificate"),
            expectedBaseURL: URL(string: "https://sandbox.api.mambovipi.app"),
            localWallMs: now,
            monoMs: 5_000
        )
        XCTAssertNil(prodClock.anchoredServerNowMs(localWallMs: now, monoMs: 5_000))

        let sandboxClock = ServerClock(trustedHost: "sandbox.api.mambovipi.app")
        sandboxClock.recordAuthenticatedSample(
            serverNowMs: now,
            rttMs: 10,
            fromExplicitEndpoint: true,
            responseURL: URL(string: "https://ash.api.mambovipi.app/v1/sender-certificate"),
            expectedBaseURL: URL(string: "https://ash.api.mambovipi.app"),
            localWallMs: now,
            monoMs: 5_000
        )
        XCTAssertNil(sandboxClock.anchoredServerNowMs(localWallMs: now, monoMs: 5_000))

        sandboxClock.recordAuthenticatedSample(
            serverNowMs: now,
            rttMs: 10,
            fromExplicitEndpoint: true,
            responseURL: URL(string: "https://sandbox.api.mambovipi.app/v1/sender-certificate"),
            expectedBaseURL: URL(string: "https://sandbox.api.mambovipi.app"),
            localWallMs: now,
            monoMs: 5_000
        )
        XCTAssertNotNil(sandboxClock.anchoredServerNowMs(localWallMs: now, monoMs: 5_000))
    }

    @MainActor
    func testRefreshHomeCellAffinityRefusesStaleSessionCommit() async throws {
        let (defaults, suiteName) = makeDefaultsSuite()
        let auth = StaticTokenSource()
        let client = try ServiceClient(
            authentication: auth,
            userID: "user_stale",
            protocolClasses: [CellStubURLProtocol.self],
            endpointProvider: {
                CellRoutingStore.effectiveAPIBaseURL(defaults: UserDefaults(suiteName: suiteName))
            }
        )
        _ = CellRoutingStore.savePinnedHomeCellURL(
            "https://eu.api.mambovipi.app",
            defaults: defaults
        )
        CellStubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            let body = Data(
                """
                {"cell_id":"us-ash-1","home_public_url":"https://ash.api.mambovipi.app"}
                """.utf8
            )
            return (resp, body)
        }
        defer { CellStubURLProtocol.handler = nil }

        let outcome = await client.refreshHomeCellAffinity(
            defaults: defaults,
            shouldCommit: { false }
        )
        XCTAssertEqual(outcome, .unavailable)
        XCTAssertEqual(
            CellRoutingStore.pinnedHomeCellURL(defaults: defaults),
            "https://eu.api.mambovipi.app"
        )
    }

    @MainActor
    func testCustomBootstrapClientDoesNotPolluteAppGroupDefaults() async throws {
        let auth = StaticTokenSource()
        let customClient = try ServiceClient(
            authentication: auth,
            userID: "user_custom",
            endpoint: URL(string: "https://staging.example.com")!,
            protocolClasses: [CellStubURLProtocol.self]
        )
        CellStubURLProtocol.handler = { _ in
            XCTFail("Custom non-prod client must not query /v1/cell for App Group pinning")
            throw URLError(.badURL)
        }
        defer { CellStubURLProtocol.handler = nil }

        let outcome = await customClient.refreshHomeCellAffinity()
        XCTAssertEqual(outcome, .unavailable)
    }

    @MainActor
    func testCell503RetryAfterDoesNotStallSubsequentMeRequest() async throws {
        let (defaults, suiteName) = makeDefaultsSuite()
        let auth = StaticTokenSource()
        let client = try ServiceClient(
            authentication: auth,
            userID: "user_cell_503",
            protocolClasses: [CellStubURLProtocol.self],
            uptimeProvider: { 1_000.0 },
            endpointProvider: {
                CellRoutingStore.effectiveAPIBaseURL(defaults: UserDefaults(suiteName: suiteName))
            }
        )
        CellStubURLProtocol.handler = { req in
            if req.url?.path == "/v1/cell" {
                let resp = HTTPURLResponse(
                    url: req.url!, statusCode: 503, httpVersion: "HTTP/1.1",
                    headerFields: ["Retry-After": "30"]
                )!
                return (resp, Data(#"{"error":"service_unavailable"}"#.utf8))
            }
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            return (resp, Data(#"{"id":"user_test"}"#.utf8))
        }
        defer { CellStubURLProtocol.handler = nil }

        let outcome = await client.refreshHomeCellAffinity(defaults: defaults)
        XCTAssertEqual(outcome, .unavailable)

        struct MinimalMe: Decodable { let id: String }
        let me: MinimalMe = try await client.request("GET", "/v1/me")
        XCTAssertEqual(me.id, "user_test")
    }

    @MainActor
    func testPushKitBridgeResetsServiceBaseEndpointOnDetach() {
        let bridge = PushKitBridge(
            serviceBaseEndpoint: URL(string: "https://ash.api.mambovipi.app")!
        )
        XCTAssertEqual(bridge.serviceBaseEndpoint.host, "ash.api.mambovipi.app")
        bridge.detach()
        XCTAssertEqual(bridge.serviceBaseEndpoint, ServiceClient.defaultBaseURL)
    }

    @MainActor
    func testSecondaryClientDefaultsAndMeshServerClockFollowBootstrapPolicy() {
        #if DEBUG && VIPI_MESH_BOOTSTRAP
        let expectedBootstrap = CellRoutingPolicy.meshBootstrapBaseURL
        #else
        let expectedBootstrap = CellRoutingPolicy.defaultBootstrapBaseURL
        #endif
        XCTAssertEqual(CellRoutingStore.activeBootstrapBaseURL, expectedBootstrap)
        let bootstrapURL = URL(string: expectedBootstrap)!
        XCTAssertEqual(ServiceClient.defaultBaseURL, bootstrapURL)
        XCTAssertEqual(BroadcastsApiClient.defaultBaseURL, bootstrapURL)
        XCTAssertEqual(GuestSessionAPI.defaultEndpoint, bootstrapURL)
        XCTAssertEqual(
            NotificationServiceProcessor.defaultEndpoint,
            NotificationServiceProcessor.envelopeEndpoint(for: bootstrapURL)
        )
        XCTAssertEqual(ServerClock.trustedHost, bootstrapURL.host)

        let meshClock = ServerClock(trustedHost: "mesh.api.mambovipi.app")
        let baseWall: Int64 = 1_750_000_000_000
        let sampleMs: Int64 = 1_750_000_005_000
        meshClock.recordAuthenticatedSample(
            serverNowMs: sampleMs,
            rttMs: 20,
            fromExplicitEndpoint: true,
            responseURL: URL(string: "https://mesh.api.mambovipi.app/v1/cell"),
            expectedBaseURL: URL(string: "https://mesh.api.mambovipi.app"),
            localWallMs: baseWall,
            monoMs: 1_000
        )
        XCTAssertEqual(meshClock.effectiveServerNowMs(localWallMs: baseWall, monoMs: 1_000), sampleMs + 10)
        meshClock.recordAuthenticatedSample(
            serverNowMs: sampleMs + 99_000,
            rttMs: 20,
            fromExplicitEndpoint: true,
            responseURL: URL(string: "https://sandbox.api.mambovipi.app/v1/me"),
            expectedBaseURL: URL(string: "https://sandbox.api.mambovipi.app"),
            localWallMs: baseWall,
            monoMs: 2_000
        )
        XCTAssertEqual(meshClock.effectiveServerNowMs(localWallMs: baseWall, monoMs: 2_000), sampleMs + 1_010)
    }

    @MainActor
    func testC1ServiceFailureValidatesHomePublicURLAndRejectsEvilOrigins() async throws {
        let auth = StaticTokenSource()
        let client = try ServiceClient(
            authentication: auth,
            userID: "user_c1_ios",
            protocolClasses: [CellStubURLProtocol.self]
        )
        var payload = Data()
        CellStubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 409, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            return (resp, payload)
        }
        defer { CellStubURLProtocol.handler = nil }

        payload = Data(
            #"{"error":"account_exists_on_other_cell","home_public_url":"HTTPS://EU.API.MAMBOVIPI.APP:443/"}"#.utf8
        )
        do {
            let _: NoContentResponse = try await client.request("PUT", "/v1/me")
            XCTFail("Expected ServiceFailure")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 409)
            XCTAssertEqual(failure.code, "account_exists_on_other_cell")
            XCTAssertEqual(failure.homePublicURL, "https://eu.api.mambovipi.app")
        }

        payload = Data(
            #"{"error":"account_exists_on_other_cell","home_public_url":"https://evil.example"}"#.utf8
        )
        do {
            let _: NoContentResponse = try await client.request("PUT", "/v1/me")
            XCTFail("Expected ServiceFailure")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 409)
            XCTAssertNil(failure.homePublicURL)
        }

        payload = Data(
            #"{"error":"account_exists_on_other_cell","home_public_url":"http://ash.api.mambovipi.app"}"#.utf8
        )
        do {
            let _: NoContentResponse = try await client.request("PUT", "/v1/me")
            XCTFail("Expected ServiceFailure")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 409)
            XCTAssertNil(failure.homePublicURL)
        }
    }

    @MainActor
    func testC1GuestClaimAndCollisionSignInPersistValidatedHomeCell() async throws {
        defer { CellRoutingStore.clearPinnedHomeCellURL() }
        CellRoutingStore.clearPinnedHomeCellURL()

        var payload = Data()
        CellStubURLProtocol.handler = { req in
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 409, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            return (resp, payload)
        }
        defer { CellStubURLProtocol.handler = nil }

        let api = GuestSessionAPI(protocolClasses: [CellStubURLProtocol.self])
        let guestID = UUID()
        let guest = try GuestSessionRecord(
            userID: guestID,
            username: "g_c1",
            deviceID: UUID(),
            deviceSecret: String(repeating: "A", count: 43),
            origin: .organic,
            allowedPeerID: UUID(),
            allowedPeerUsername: "alice",
            allowedPeerDisplayName: "Alice",
            outboundCount: 0,
            outboundCap: 4,
            expiresAtISO: "2099-01-01T00:00:00Z",
            accessToken: "guest-tok",
            accessExpiresAtISO: "2099-01-01T00:00:00Z"
        )
        let candidate = VipiSession(
            userID: "user_existing_cell",
            accessToken: "workos-tok",
            refreshToken: "workos-rt",
            authority: .vipiProduction
        )

        payload = Data(
            #"{"error":"account_exists_on_other_cell","home_public_url":"https://ap.api.mambovipi.app"}"#.utf8
        )
        let outcome = await api.claimAccount(guest, workOSCandidate: candidate)
        guard case .alreadyExists(let collision) = outcome else {
            return XCTFail("Expected .alreadyExists")
        }
        XCTAssertEqual(collision.homePublicURL, "https://ap.api.mambovipi.app")

        // Evil URL must yield nil.
        payload = Data(
            #"{"error":"account_exists_on_other_cell","home_public_url":"https://evil.example"}"#.utf8
        )
        let evilOutcome = await api.claimAccount(guest, workOSCandidate: candidate)
        guard case .alreadyExists(let evilCollision) = evilOutcome else {
            return XCTFail("Expected .alreadyExists")
        }
        XCTAssertNil(evilCollision.homePublicURL)

        // Legacy account_already_exists remains compatible.
        payload = Data(#"{"error":"account_already_exists"}"#.utf8)
        let legacyOutcome = await api.claimAccount(guest, workOSCandidate: candidate)
        guard case .alreadyExists(let legacyCollision) = legacyOutcome else {
            return XCTFail("Expected .alreadyExists")
        }
        XCTAssertNil(legacyCollision.homePublicURL)

        // resolveCollisionSignInToExisting persists validated collision.homePublicURL after switching.
        let auth = AuthenticationManager(
            qualificationKeychainRead: { _ in nil },
            qualificationKeychainSave: { _, _ in },
            qualificationKeychainDelete: { _ in },
            guestAPI: api
        )
        CellRoutingStore.savePinnedHomeCellURL("https://ash.api.mambovipi.app")
        let switched = await auth.resolveCollisionSignInToExisting(
            collision: collision,
            closeChat: {},
            eraseLocalVault: { _ in }
        )
        XCTAssertTrue(switched)
        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(), "https://ap.api.mambovipi.app")
    }

    @MainActor
    func testC1CreateProfileRelocatesOnOtherCellAndGuardsAgainstLoops() async throws {
        defer { CellRoutingStore.clearPinnedHomeCellURL() }
        CellRoutingStore.clearPinnedHomeCellURL()

        let auth = StaticTokenSource()
        let client = try ServiceClient(
            authentication: auth,
            userID: "user_profile_reloc",
            protocolClasses: [CellStubURLProtocol.self]
        )
        let accountID = UUID()
        var requests: [(String, String, String)] = []
        CellStubURLProtocol.handler = { req in
            let host = req.url?.host ?? ""
            let path = req.url?.path ?? ""
            requests.append((req.httpMethod ?? "", host, path))
            if req.httpMethod == "PUT", path == "/v1/me" {
                let resp = HTTPURLResponse(
                    url: req.url!, statusCode: 409, httpVersion: "HTTP/1.1", headerFields: nil
                )!
                let body = Data(
                    #"{"error":"account_exists_on_other_cell","home_public_url":"https://eu.api.mambovipi.app"}"#.utf8
                )
                return (resp, body)
            }
            // Return 503 on GET /v1/me so we verify relocation + single retry without touching Keychain/SQLite vault.
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 503, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            return (resp, Data(#"{"error":"service_unavailable","id":"\#(accountID.uuidString.lowercased())"}"#.utf8))
        }
        defer { CellStubURLProtocol.handler = nil }

        let chat = try ChatSession(api: client, userID: "user_profile_reloc")
        defer { try? chat.close() }
        await chat.createProfile(username: "reloc_user", name: "Reloc User")

        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(), "https://eu.api.mambovipi.app")
        XCTAssertEqual(requests.count, 2)
        XCTAssertEqual(requests[0].0, "PUT")
        XCTAssertEqual(requests[0].1, URL(string: CellRoutingStore.activeBootstrapBaseURL)!.host)
        XCTAssertEqual(requests[1].0, "GET")
        XCTAssertEqual(requests[1].1, "eu.api.mambovipi.app")
    }

    @MainActor
    func testC2SameAccountReauthPreservesCellPinAndServerClock() throws {
        defer {
            CellRoutingStore.clearPinnedHomeCellURL()
            ServerClock.shared.reset()
        }
        let existing = VipiSession(
            userID: "user_c2_reauth",
            accessToken: "old-tok",
            refreshToken: "old-rt",
            authority: .vipiProduction
        )
        let savedData = try JSONEncoder().encode(existing)
        let store = OSAllocatedUnfairLock(initialState: ["session": savedData])
        let auth = AuthenticationManager(
            qualificationKeychainRead: { key in store.withLock { $0[key] } },
            qualificationKeychainSave: { data, key in store.withLock { $0[key] = data } },
            qualificationKeychainDelete: { key in store.withLock { _ = $0.removeValue(forKey: key) } }
        )
        let now: Int64 = 1_760_000_000_000
        CellRoutingStore.savePinnedHomeCellURL("https://eu.api.mambovipi.app")
        ServerClock.shared.recordAuthenticatedSample(
            serverNowMs: now,
            rttMs: 10,
            fromExplicitEndpoint: true,
            responseURL: URL(string: "https://eu.api.mambovipi.app/v1/sender-certificate"),
            expectedBaseURL: URL(string: "https://eu.api.mambovipi.app"),
            localWallMs: now,
            monoMs: 10_000
        )

        let committed = try auth.commitVerifiedSession(
            userID: "user_c2_reauth",
            accessToken: "new-tok",
            refreshToken: "new-rt",
            clientID: IdentityAuthority.vipiProduction.clientID,
            expectedUser: "user_c2_reauth",
            startedGeneration: auth.currentSessionGeneration()
        )
        XCTAssertTrue(committed)
        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(), "https://eu.api.mambovipi.app")
        XCTAssertNotNil(ServerClock.shared.anchoredServerNowMs(localWallMs: now, monoMs: 10_000))

        // Fresh sign-in (no existing session) must clear stale pin and clock anchor.
        let freshStore = OSAllocatedUnfairLock(initialState: [String: Data]())
        let freshAuth = AuthenticationManager(
            qualificationKeychainRead: { key in freshStore.withLock { $0[key] } },
            qualificationKeychainSave: { data, key in freshStore.withLock { $0[key] = data } },
            qualificationKeychainDelete: { key in freshStore.withLock { _ = $0.removeValue(forKey: key) } }
        )
        let freshCommitted = try freshAuth.commitVerifiedSession(
            userID: "user_c2_fresh",
            accessToken: "fresh-tok",
            refreshToken: "fresh-rt",
            clientID: IdentityAuthority.vipiProduction.clientID,
            expectedUser: nil,
            startedGeneration: freshAuth.currentSessionGeneration()
        )
        XCTAssertTrue(freshCommitted)
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL())
        XCTAssertNil(ServerClock.shared.anchoredServerNowMs(localWallMs: now, monoMs: 10_000))
    }

    @MainActor
    func testH1AccountDeletionPreservesCellOriginAcrossEraseLocal() async throws {
        defer { CellRoutingStore.clearPinnedHomeCellURL() }
        let accountID = UUID()

        // Backward-compatible decode when cellOrigin is absent.
        let legacyJSON = Data(
            """
            {"account":"\(accountID.uuidString)","userID":"user_del_ios","secret":"sec","createdAt":0,"phase":"prepared","localErased":false}
            """.utf8
        )
        let legacyDecoded = try JSONDecoder().decode(DeletionRecord.self, from: legacyJSON)
        XCTAssertNil(legacyDecoded.cellOrigin)

        var storedRecord: DeletionRecord?
        let memStore = InMemoryDeletionStore(
            load: { storedRecord },
            save: { storedRecord = $0 },
            remove: { storedRecord = nil }
        )
        let auth = AuthenticationManager(
            qualificationKeychainRead: { _ in
                try? JSONEncoder().encode(
                    VipiSession(
                        userID: "user_del_ios",
                        accessToken: "tok",
                        refreshToken: "rt",
                        authority: .vipiProduction
                    )
                )
            },
            qualificationKeychainSave: { _, _ in },
            qualificationKeychainDelete: { _ in }
        )
        var seenHosts: [String] = []
        CellStubURLProtocol.handler = { req in
            if let host = req.url?.host { seenHosts.append(host) }
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            let body: Data
            if req.url?.path.hasPrefix("/v1/account-deletions/") == true {
                body = Data(#"{"account_id":"\#(accountID.uuidString.lowercased())","status":"deleted"}"#.utf8)
            } else if req.httpMethod == "DELETE" {
                let id = accountID.uuidString.lowercased()
                body = Data(
                    #"{"account_id":"\#(id)","status":"deletion_requested"}"#.utf8
                )
            } else {
                body = Data(#"{"id":"\#(accountID.uuidString.lowercased())"}"#.utf8)
            }
            return (resp, body)
        }
        defer { CellStubURLProtocol.handler = nil }

        let service = AccountDeletionService(
            authentication: auth,
            protocolClasses: [CellStubURLProtocol.self]
        )
        let deletion = AccountDeletion(
            store: memStore,
            service: service,
            erase: { _ in },
            signOut: { _ in }
        )
        CellRoutingStore.savePinnedHomeCellURL("https://eu.api.mambovipi.app")
        try deletion.begin(account: accountID, userID: "user_del_ios", closeChat: {})
        XCTAssertEqual(storedRecord?.cellOrigin, "https://eu.api.mambovipi.app")

        // Simulate eraseLocal() clearing CellRoutingStore.
        CellRoutingStore.clearPinnedHomeCellURL()
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL())

        let record = try XCTUnwrap(storedRecord)
        let statusReply = try await service.status(record)
        XCTAssertEqual(statusReply.status, "deleted")
        let submitReply = try await service.submit(record)
        XCTAssertEqual(submitReply.status, "deletion_requested")
        let exists = try await service.probeAccountExists(record)
        XCTAssertTrue(exists)
        XCTAssertEqual(
            seenHosts,
            ["eu.api.mambovipi.app", "eu.api.mambovipi.app", "eu.api.mambovipi.app"]
        )

        // Malicious cellOrigin falls back safely to bootstrap.
        seenHosts.removeAll()
        var evilRecord = record
        evilRecord.cellOrigin = "https://evil.example"
        _ = try await service.status(evilRecord)
        XCTAssertEqual(seenHosts, [URL(string: CellRoutingStore.activeBootstrapBaseURL)!.host!])
    }

    @MainActor
    func testH2RestartEventsStreamIfPinnedReplacesOpenSocket() throws {
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-h2-test-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let auth = StaticTokenSource()
        let client = try ServiceClient(
            authentication: auth,
            userID: "user_h2_ios",
            protocolClasses: [CellStubURLProtocol.self]
        )
        let chat = try ChatSession(api: client, userID: "user_h2_ios")
        defer { try? chat.close() }
        let vault = try MessageVault(account: UUID(), directory: tempDir)
        let core = try MessagingCore(vault: vault)
        chat.vault = vault
        chat.core = core
        chat.ready = true

        let originalEvents = ForegroundEvents(
            connect: { throw URLError(.cancelled) },
            hint: {}
        )
        chat.events = originalEvents

        // Non-pinned outcomes must NOT replace the open events stream.
        chat.restartEventsStreamIfPinned(.unchanged(URL(string: "https://eu.api.mambovipi.app")!), client: client)
        chat.restartEventsStreamIfPinned(.unavailable, client: client)
        chat.restartEventsStreamIfPinned(.rejected, client: client)
        XCTAssertTrue(chat.events === originalEvents)

        // Pinned outcome must stop and replace the open events stream with a fresh instance.
        chat.restartEventsStreamIfPinned(.pinned(URL(string: "https://eu.api.mambovipi.app")!), client: client)
        XCTAssertNotNil(chat.events)
        XCTAssertFalse(chat.events === originalEvents)
    }

    @MainActor
    func testL1CommitClaimedGuestTransitionPreservesPinnedCell() throws {
        defer { CellRoutingStore.clearPinnedHomeCellURL() }
        let auth = AuthenticationManager(
            qualificationKeychainRead: { _ in nil },
            qualificationKeychainSave: { _, _ in },
            qualificationKeychainDelete: { _ in }
        )
        CellRoutingStore.savePinnedHomeCellURL("https://ap.api.mambovipi.app")
        let claimed = VipiSession(
            userID: "user_claimed_l1",
            accessToken: "claimed-tok",
            refreshToken: "claimed-rt",
            authority: .vipiProduction
        )
        auth.commitClaimedGuestTransition(
            claimedSession: claimed,
            keepOpenPeerID: UUID(),
            promptAddDeveloper: false
        )
        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(), "https://ap.api.mambovipi.app")

        // Collision switch to another existing account must still clear.
        auth.commitExistingAccountAfterCollision(claimed)
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL())

        // New guest session must also clear.
        CellRoutingStore.savePinnedHomeCellURL("https://eu.api.mambovipi.app")
        let guest = try GuestSessionRecord(
            userID: UUID(),
            username: "g_l1",
            deviceID: UUID(),
            deviceSecret: String(repeating: "G", count: 43),
            origin: .organic,
            allowedPeerID: UUID(),
            allowedPeerUsername: "alice",
            allowedPeerDisplayName: "Alice",
            outboundCount: 0,
            outboundCap: 4,
            expiresAtISO: "2099-01-01T00:00:00Z",
            accessToken: "guest-tok",
            accessExpiresAtISO: "2099-01-01T00:00:00Z"
        )
        auth.commitNewGuestSession(record: guest, session: guest.toVipiSession(refreshedAt: Date()))
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL())
    }

    @MainActor
    func testC1FinishFallsoftLinkRelocatesAndHandles401Interaction() async throws {
        let keys = [
            "session", "pending-identity-link", "profile-user_old_link_c1", "profile-user_new_link_c1"
        ]
        let saved = try keys.map { ($0, try KeychainStore.read(account: $0)) }
        defer {
            CellRoutingStore.clearPinnedHomeCellURL()
            for (key, data) in saved {
                if let data { try? KeychainStore.save(data, account: key) } else { KeychainStore.delete(account: key) }
            }
        }

        func makeUnsignedJWT(sub: String, expOffset: TimeInterval = 3600) -> String {
            func b64url(_ s: String) -> String {
                Data(s.utf8).base64EncodedString()
                    .replacingOccurrences(of: "+", with: "-")
                    .replacingOccurrences(of: "/", with: "_")
                    .replacingOccurrences(of: "=", with: "")
            }
            let exp = Int(Date().timeIntervalSince1970 + expOffset)
            return "\(b64url(#"{"alg":"none","typ":"JWT"}"#)).\(b64url(#"{"sub":"\#(sub)","exp":\#(exp)}"#)).sig"
        }

        func seedJournal() throws -> (IdentityLinkJournal, VipiSession) {
            let intent = IdentityLinkIntent(
                accountID: UUID(),
                requestID: UUID(),
                oldUserID: "user_old_link_c1",
                deviceID: UUID(),
                deviceSecret: String(repeating: "a", count: 43)
            )
            let old = VipiSession(
                userID: "user_old_link_c1",
                accessToken: makeUnsignedJWT(sub: "user_old_link_c1"),
                refreshToken: "rt-old",
                authority: .vipiProduction
            )
            let candidate = VipiSession(
                userID: "user_new_link_c1",
                accessToken: makeUnsignedJWT(sub: "user_new_link_c1"),
                refreshToken: "rt-new",
                authority: .fallsoftVipiProduction
            )
            let journal = try IdentityLinkJournal(intent: intent, candidate: candidate)
            try KeychainStore.save(JSONEncoder().encode(old), account: "session")
            try KeychainStore.save(JSONEncoder().encode(journal), account: "pending-identity-link")
            return (journal, old)
        }

        func makeReceipt(_ journal: IdentityLinkJournal) throws -> Data {
            try JSONSerialization.data(withJSONObject: [
                "request_id": journal.intent.requestID.uuidString,
                "account_id": journal.intent.accountID.uuidString,
                "authority_id": IdentityAuthority.fallsoftVipiProduction.rawValue,
                "authentication_subject": journal.candidate.userID,
                "binding_revision": 1
            ])
        }

        func makeProfile(_ journal: IdentityLinkJournal) throws -> Data {
            try JSONEncoder().encode(
                IdentityLinkProfile(
                    id: journal.intent.accountID,
                    username: "linked_c1",
                    display_name: "Linked C1"
                )
            )
        }

        // Case 1: 409 account_exists_on_other_cell pins valid URL, retries once, and succeeds.
        CellRoutingStore.clearPinnedHomeCellURL()
        var (journal, _) = try seedJournal()
        var auth = AuthenticationManager()
        var postCount = 0
        var pinOnSecondPost: String?
        auth.qualificationLinkRequest = { method, path, _, _, _ in
            if method == "POST", path == "/v1/identity-links/fallsoft" {
                postCount += 1
                if postCount == 1 {
                    throw ServiceFailure(
                        status: 409,
                        code: "account_exists_on_other_cell",
                        homePublicURL: "https://eu.api.mambovipi.app"
                    )
                }
                pinOnSecondPost = CellRoutingStore.pinnedHomeCellURL()
                return try makeReceipt(journal)
            }
            return try makeProfile(journal)
        }
        await auth.resumeFallsoftLink()
        XCTAssertNil(auth.errorMessage)
        XCTAssertEqual(postCount, 2)
        XCTAssertEqual(pinOnSecondPost, "https://eu.api.mambovipi.app")
        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(), "https://eu.api.mambovipi.app")
        XCTAssertEqual(auth.session?.userID, "user_new_link_c1")

        // Case 2: Repeated 409 account_exists_on_other_cell is strictly bounded to 2 POSTs.
        CellRoutingStore.clearPinnedHomeCellURL()
        (journal, _) = try seedJournal()
        auth = AuthenticationManager()
        postCount = 0
        auth.qualificationLinkRequest = { _, _, _, _, _ in
            postCount += 1
            throw ServiceFailure(
                status: 409,
                code: "account_exists_on_other_cell",
                homePublicURL: "https://ap.api.mambovipi.app"
            )
        }
        await auth.resumeFallsoftLink()
        XCTAssertNotNil(auth.errorMessage)
        XCTAssertEqual(postCount, 2)

        // Case 3: 409 with nil (rejected) homePublicURL fails immediately without looping.
        CellRoutingStore.clearPinnedHomeCellURL()
        (journal, _) = try seedJournal()
        auth = AuthenticationManager()
        postCount = 0
        auth.qualificationLinkRequest = { _, _, _, _, _ in
            postCount += 1
            throw ServiceFailure(status: 409, code: "account_exists_on_other_cell", homePublicURL: nil)
        }
        await auth.resumeFallsoftLink()
        XCTAssertNotNil(auth.errorMessage)
        XCTAssertEqual(postCount, 1)
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL())

        // Case 4: 401 -> refresh -> 409 -> pin -> succeeds in exactly 3 POSTs.
        CellRoutingStore.clearPinnedHomeCellURL()
        (journal, _) = try seedJournal()
        auth = AuthenticationManager()
        let refreshedOldJWT = makeUnsignedJWT(sub: "user_old_link_c1")
        auth.qualificationRefreshExchange = { _, _ in
            AuthenticationManager.RefreshExchangeResult(
                userID: "user_old_link_c1",
                accessToken: refreshedOldJWT,
                refreshToken: "rt-old-refreshed"
            )
        }
        postCount = 0
        var pinOnThirdPost: String?
        auth.qualificationLinkRequest = { method, path, _, _, _ in
            if method == "POST", path == "/v1/identity-links/fallsoft" {
                postCount += 1
                if postCount == 1 {
                    throw ServiceFailure(status: 401, code: "token_expired")
                }
                if postCount == 2 {
                    throw ServiceFailure(
                        status: 409,
                        code: "account_exists_on_other_cell",
                        homePublicURL: "https://ash.api.mambovipi.app"
                    )
                }
                pinOnThirdPost = CellRoutingStore.pinnedHomeCellURL()
                return try makeReceipt(journal)
            }
            return try makeProfile(journal)
        }
        await auth.resumeFallsoftLink()
        XCTAssertNil(auth.errorMessage)
        XCTAssertEqual(postCount, 3)
        XCTAssertEqual(pinOnThirdPost, "https://ash.api.mambovipi.app")
        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(), "https://ash.api.mambovipi.app")

        // Case 5: 409 -> pin -> 401 -> refresh -> succeeds in exactly 3 POSTs.
        CellRoutingStore.clearPinnedHomeCellURL()
        (journal, _) = try seedJournal()
        auth = AuthenticationManager()
        let refreshedOldJWT2 = makeUnsignedJWT(sub: "user_old_link_c1")
        auth.qualificationRefreshExchange = { _, _ in
            AuthenticationManager.RefreshExchangeResult(
                userID: "user_old_link_c1",
                accessToken: refreshedOldJWT2,
                refreshToken: "rt-old-refreshed-2"
            )
        }
        postCount = 0
        auth.qualificationLinkRequest = { method, path, _, _, _ in
            if method == "POST", path == "/v1/identity-links/fallsoft" {
                postCount += 1
                if postCount == 1 {
                    throw ServiceFailure(
                        status: 409,
                        code: "account_exists_on_other_cell",
                        homePublicURL: "https://eu.api.mambovipi.app"
                    )
                }
                if postCount == 2 {
                    throw ServiceFailure(status: 401, code: "token_expired")
                }
                return try makeReceipt(journal)
            }
            return try makeProfile(journal)
        }
        await auth.resumeFallsoftLink()
        XCTAssertNil(auth.errorMessage)
        XCTAssertEqual(postCount, 3)
        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(), "https://eu.api.mambovipi.app")
        XCTAssertEqual(auth.session?.userID, "user_new_link_c1")
    }

    @MainActor
    func testH3RefreshHomeCellAffinityBestEffortCoalescesAndAppliesCooldown() async throws {
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-h3-test-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let cellCalls = OSAllocatedUnfairLock(initialState: 0)
        CellStubURLProtocol.handler = { req in
            cellCalls.withLock { $0 += 1 }
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            return (resp, Data(#"{"detail":"Not Found"}"#.utf8))
        }
        defer { CellStubURLProtocol.handler = nil }

        let auth = StaticTokenSource()
        let client = try ServiceClient(
            authentication: auth,
            userID: "user_h3_ios",
            protocolClasses: [CellStubURLProtocol.self]
        )
        let chat = try ChatSession(api: client, userID: "user_h3_ios")
        defer { try? chat.close() }
        let vault = try MessageVault(account: UUID(), directory: tempDir)
        let core = try MessagingCore(vault: vault)
        chat.vault = vault
        chat.core = core

        for _ in 0..<5 {
            chat.refreshHomeCellAffinityBestEffort(nowUptime: 100.0)
        }
        // Within 30s cooldown window.
        chat.refreshHomeCellAffinityBestEffort(nowUptime: 115.0)
        try await Task.sleep(for: .milliseconds(150))
        XCTAssertEqual(cellCalls.withLock { $0 }, 1)

        // After 30s cooldown expires, one fresh attempt runs.
        chat.refreshHomeCellAffinityBestEffort(nowUptime: 130.0)
        try await Task.sleep(for: .milliseconds(150))
        XCTAssertEqual(cellCalls.withLock { $0 }, 2)
    }

    @MainActor
    func testMNew1EventsOnConnectedRetriesCellAffinityUntilPinnedForFullAndGuest() async throws {
        defer { CellRoutingStore.clearPinnedHomeCellURL() }
        CellRoutingStore.clearPinnedHomeCellURL()

        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-mnew1-test-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let cellCalls = OSAllocatedUnfairLock(initialState: 0)
        CellStubURLProtocol.handler = { req in
            guard req.url?.path == "/v1/cell" else {
                let resp = HTTPURLResponse(
                    url: req.url!, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil
                )!
                return (resp, Data(#"{"detail":"Not Found"}"#.utf8))
            }
            let attempt = cellCalls.withLock { state -> Int in
                state += 1
                return state
            }
            if attempt == 1 {
                let resp = HTTPURLResponse(
                    url: req.url!, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil
                )!
                return (resp, Data(#"{"detail":"Not Found"}"#.utf8))
            }
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            let body = Data(
                """
                {"cell_id":"us-ash-1","home_public_url":"https://eu.api.mambovipi.app"}
                """.utf8
            )
            return (resp, body)
        }
        defer { CellStubURLProtocol.handler = nil }

        let auth = StaticTokenSource()
        let client = try ServiceClient(
            authentication: auth,
            userID: "user_mnew1_ios",
            protocolClasses: [CellStubURLProtocol.self]
        )
        let chat = try ChatSession(api: client, userID: "user_mnew1_ios")
        defer { try? chat.close() }
        let vault = try MessageVault(account: UUID(), directory: tempDir)
        let core = try MessagingCore(vault: vault)
        chat.vault = vault
        chat.core = core

        // Unpinned full account triggers one GET /v1/cell and resets outbox retry backoff.
        chat.isGuestAccount = false
        chat.outboxRetryAttempt = 4
        await chat.handleEventsConnected(nowUptime: 100.0)
        XCTAssertEqual(chat.outboxRetryAttempt, 0)
        // Burst reconnects within the 30s cooldown (full and guest) coalesce to the single request.
        await chat.handleEventsConnected(nowUptime: 105.0)
        chat.isGuestAccount = true
        await chat.handleEventsConnected(nowUptime: 115.0)
        for _ in 0..<25 where chat.cellRefreshInFlight {
            try await Task.sleep(for: .milliseconds(20))
        }
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(cellCalls.withLock { $0 }, 1)
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL())

        // After cooldown expires, guest account reconnect retries once and pins home cell.
        await chat.handleEventsConnected(nowUptime: 130.0)
        for _ in 0..<50 where CellRoutingStore.pinnedHomeCellURL() == nil {
            try await Task.sleep(for: .milliseconds(20))
        }
        XCTAssertEqual(cellCalls.withLock { $0 }, 2)
        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(), "https://eu.api.mambovipi.app")

        // Once pinned, future reconnects skip GET /v1/cell immediately for both guest and full accounts.
        await chat.handleEventsConnected(nowUptime: 200.0)
        chat.isGuestAccount = false
        await chat.handleEventsConnected(nowUptime: 250.0)
        try await Task.sleep(for: .milliseconds(100))
        XCTAssertEqual(cellCalls.withLock { $0 }, 2)
    }

    @MainActor
    func testHttp421CellMovedBodyRepinsPersistsNotifiesAndRetriesOnce() async throws {
        struct Probe: Decodable, Equatable { let ok: Bool }
        let (defaults, suiteName) = makeDefaultsSuite()
        let requests = OSAllocatedUnfairLock(initialState: [(String, String, String)]())
        CellStubURLProtocol.handler = { req in
            let host = req.url?.host ?? ""
            let path = req.url?.path ?? ""
            let method = req.httpMethod ?? ""
            let count = requests.withLock { list -> Int in
                list.append((method, host, path))
                return list.count
            }
            if count == 1 {
                let resp = HTTPURLResponse(
                    url: req.url!, statusCode: 421, httpVersion: "HTTP/1.1", headerFields: nil
                )!
                let body = Data(
                    #"{"error":"cell_moved","home_public_url":"HTTPS://EU.API.MAMBOVIPI.APP:443/"}"#.utf8
                )
                return (resp, body)
            }
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            return (resp, Data(#"{"ok":true}"#.utf8))
        }
        defer { CellStubURLProtocol.handler = nil }

        let client = try ServiceClient(
            authentication: StaticTokenSource(),
            userID: "user_421_body",
            protocolClasses: [CellStubURLProtocol.self],
            homeCellDefaultsSuite: suiteName
        )
        var relocated: [URL] = []
        client.onHomeCellRelocated = { relocated.append($0) }

        let result: Probe = try await client.request("GET", "/v1/me")
        XCTAssertEqual(result, Probe(ok: true))
        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(defaults: defaults), "https://eu.api.mambovipi.app")
        XCTAssertEqual(relocated, [URL(string: "https://eu.api.mambovipi.app")!])
        XCTAssertEqual(client.currentEffectiveEndpoint.absoluteString, "https://eu.api.mambovipi.app")
        let seen = requests.withLock { $0 }
        XCTAssertEqual(seen.count, 2)
        XCTAssertEqual(seen[0].1, URL(string: CellRoutingStore.activeBootstrapBaseURL)!.host)
        XCTAssertEqual(seen[1].1, "eu.api.mambovipi.app")
        XCTAssertEqual(seen[1].2, "/v1/me")
    }

    @MainActor
    func testHttp421CellMovedHeaderRepinsAndRetriesOnce() async throws {
        struct Probe: Decodable, Equatable { let ok: Bool }
        let (defaults, suiteName) = makeDefaultsSuite()
        let hosts = OSAllocatedUnfairLock(initialState: [String]())
        CellStubURLProtocol.handler = { req in
            let count = hosts.withLock { list -> Int in
                list.append(req.url?.host ?? "")
                return list.count
            }
            if count == 1 {
                let resp = HTTPURLResponse(
                    url: req.url!,
                    statusCode: 421,
                    httpVersion: "HTTP/1.1",
                    headerFields: [CellRoutingPolicy.headerHomeCellURL: "https://ap.api.mambovipi.app"]
                )!
                return (resp, Data())
            }
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            return (resp, Data(#"{"ok":true}"#.utf8))
        }
        defer { CellStubURLProtocol.handler = nil }

        let client = try ServiceClient(
            authentication: StaticTokenSource(),
            userID: "user_421_header",
            protocolClasses: [CellStubURLProtocol.self],
            homeCellDefaultsSuite: suiteName
        )
        var relocated: [URL] = []
        client.onHomeCellRelocated = { relocated.append($0) }

        let result: Probe = try await client.request("POST", "/v1/messages", body: Data("{}".utf8))
        XCTAssertEqual(result, Probe(ok: true))
        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(defaults: defaults), "https://ap.api.mambovipi.app")
        XCTAssertEqual(relocated, [URL(string: "https://ap.api.mambovipi.app")!])
        XCTAssertEqual(
            hosts.withLock { $0 },
            [URL(string: CellRoutingStore.activeBootstrapBaseURL)!.host!, "ap.api.mambovipi.app"]
        )
    }

    @MainActor
    func testHttp421UntrustedUrlRejectedWithoutPinOrRetry() async throws {
        let (defaults, suiteName) = makeDefaultsSuite()
        let callCount = OSAllocatedUnfairLock(initialState: 0)
        var mode = 0
        CellStubURLProtocol.handler = { req in
            callCount.withLock { $0 += 1 }
            let headers =
                mode == 1 ? [CellRoutingPolicy.headerHomeCellURL: "https://evil.example.com"] : nil
            let body =
                mode == 0
                ? Data(#"{"error":"cell_moved","home_public_url":"https://evil.example.com"}"#.utf8)
                : Data(#"{"error":"cell_moved","home_public_url":"https://eu.api.mambovipi.app"}"#.utf8)
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 421, httpVersion: "HTTP/1.1", headerFields: headers
            )!
            return (resp, body)
        }
        defer { CellStubURLProtocol.handler = nil }

        let client = try ServiceClient(
            authentication: StaticTokenSource(),
            userID: "user_421_evil",
            protocolClasses: [CellStubURLProtocol.self],
            homeCellDefaultsSuite: suiteName
        )
        var relocatedCount = 0
        client.onHomeCellRelocated = { _ in relocatedCount += 1 }

        // Case 1: untrusted body URL
        do {
            let _: NoContentResponse = try await client.request("GET", "/v1/me")
            XCTFail("Expected ServiceFailure 421")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 421)
            XCTAssertEqual(failure.code, "cell_moved")
            XCTAssertNil(failure.homePublicURL)
        }
        XCTAssertEqual(callCount.withLock { $0 }, 1)
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL(defaults: defaults))
        XCTAssertEqual(relocatedCount, 0)

        // Case 2: untrusted header fails closed even if body contains a trusted URL
        mode = 1
        do {
            let _: NoContentResponse = try await client.request("GET", "/v1/me")
            XCTFail("Expected ServiceFailure 421")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 421)
        }
        XCTAssertEqual(callCount.withLock { $0 }, 2)
        XCTAssertNil(CellRoutingStore.pinnedHomeCellURL(defaults: defaults))
        XCTAssertEqual(relocatedCount, 0)
    }

    @MainActor
    func testHttp421RepeatedStopsAfterOneRetry() async throws {
        let (defaults, suiteName) = makeDefaultsSuite()
        let hosts = OSAllocatedUnfairLock(initialState: [String]())
        CellStubURLProtocol.handler = { req in
            let count = hosts.withLock { list -> Int in
                list.append(req.url?.host ?? "")
                return list.count
            }
            let target = count == 1 ? "https://eu.api.mambovipi.app" : "https://ap.api.mambovipi.app"
            let resp = HTTPURLResponse(
                url: req.url!, statusCode: 421, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            let body = Data(#"{"error":"cell_moved","home_public_url":"\#(target)"}"#.utf8)
            return (resp, body)
        }
        defer { CellStubURLProtocol.handler = nil }

        let client = try ServiceClient(
            authentication: StaticTokenSource(),
            userID: "user_421_loop",
            protocolClasses: [CellStubURLProtocol.self],
            homeCellDefaultsSuite: suiteName
        )
        var relocated: [URL] = []
        client.onHomeCellRelocated = { relocated.append($0) }

        do {
            let _: NoContentResponse = try await client.request("GET", "/v1/me")
            XCTFail("Expected ServiceFailure 421 after single retry")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 421)
            XCTAssertEqual(failure.code, "cell_moved")
            XCTAssertEqual(failure.homePublicURL, "https://ap.api.mambovipi.app")
        }
        XCTAssertEqual(
            hosts.withLock { $0 },
            [URL(string: CellRoutingStore.activeBootstrapBaseURL)!.host!, "eu.api.mambovipi.app"]
        )
        XCTAssertEqual(CellRoutingStore.pinnedHomeCellURL(defaults: defaults), "https://eu.api.mambovipi.app")
        XCTAssertEqual(relocated, [URL(string: "https://eu.api.mambovipi.app")!])
    }
}

@MainActor
private struct InMemoryDeletionStore: DeletionStore {
    let loadClosure: () throws -> DeletionRecord?
    let saveClosure: (DeletionRecord) throws -> Void
    let removeClosure: () throws -> Void

    init(
        load: @escaping () throws -> DeletionRecord?,
        save: @escaping (DeletionRecord) throws -> Void,
        remove: @escaping () throws -> Void
    ) {
        self.loadClosure = load
        self.saveClosure = save
        self.removeClosure = remove
    }

    func load() throws -> DeletionRecord? { try loadClosure() }
    func save(_ record: DeletionRecord) throws { try saveClosure(record) }
    func remove() throws { try removeClosure() }
}
