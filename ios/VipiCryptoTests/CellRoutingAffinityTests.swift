import Foundation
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
}
