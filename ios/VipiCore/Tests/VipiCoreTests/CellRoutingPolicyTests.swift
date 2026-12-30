import Foundation
import VipiCore
import XCTest

/// Verifies every canonical golden vector in `qa/protocol/cell-routing-vectors-v1.json`
/// (shared identically with Android `:core:test` and `:app:testDebugUnitTest`).
final class CellRoutingPolicyTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
        let fileURL = URL(fileURLWithPath: #filePath)
        let repoRoot =
            fileURL
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
        let fixtureURL =
            repoRoot
            .appendingPathComponent("qa")
            .appendingPathComponent("protocol")
            .appendingPathComponent("cell-routing-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testAllResolveVectorsMatchCanonicalFixture() throws {
        let root = try Self.loadVectors()
        let vectors = try XCTUnwrap(root["vectors"] as? [[String: Any]])
        XCTAssertFalse(vectors.isEmpty)
        for obj in vectors {
            let id = try XCTUnwrap(obj["id"] as? String)
            let bootstrap = try XCTUnwrap(obj["bootstrap_base_url"] as? String)
            let candidate = obj["candidate"] as? String
            let expected = obj["expected"] as? String
            let actual = CellRoutingPolicy.resolvePinnedHomeCellURL(
                candidate: candidate,
                bootstrapBaseURL: bootstrap
            )
            XCTAssertEqual(actual, expected, "vector '\(id)' failed")
        }
    }

    func testAllTrustedHostVectorsMatchCanonicalFixture() throws {
        let root = try Self.loadVectors()
        let vectors = try XCTUnwrap(root["trusted_host_vectors"] as? [[String: Any]])
        XCTAssertFalse(vectors.isEmpty)
        for obj in vectors {
            let bootstrap = try XCTUnwrap(obj["bootstrap_base_url"] as? String)
            let host = try XCTUnwrap(obj["host"] as? String)
            let expected = try XCTUnwrap(obj["expected"] as? Bool)
            let actual = CellRoutingPolicy.isTrustedAPIHost(host, bootstrapBaseURL: bootstrap)
            XCTAssertEqual(actual, expected, "trusted host '\(host)' for '\(bootstrap)'")
        }
    }

    func testAllCellResponseVectorsMatchCanonicalFixture() throws {
        let root = try Self.loadVectors()
        let vectors = try XCTUnwrap(root["cell_response_vectors"] as? [[String: Any]])
        XCTAssertFalse(vectors.isEmpty)
        for obj in vectors {
            let id = try XCTUnwrap(obj["id"] as? String)
            let json = try XCTUnwrap(obj["json"] as? String)
            let expected = obj["expected"] as? String
            let actual = CellRoutingPolicy.parseHomePublicURL(
                fromCellResponseData: Data(json.utf8)
            )
            XCTAssertEqual(actual, expected, "cell_response_vector '\(id)' failed")
        }
    }

    func testEffectiveAPIBaseURLFallsBackWhenInvalid() {
        XCTAssertEqual(
            CellRoutingPolicy.effectiveAPIBaseURL(
                bootstrapBaseURL: "https://api.mambovipi.app",
                pinnedHomeCellURL: "https://evil.com"
            ),
            "https://api.mambovipi.app"
        )
        XCTAssertEqual(
            CellRoutingPolicy.effectiveAPIBaseURL(
                bootstrapBaseURL: "https://api.mambovipi.app",
                pinnedHomeCellURL: "https://EU.api.mambovipi.app/"
            ),
            "https://eu.api.mambovipi.app"
        )
        XCTAssertEqual(
            CellRoutingPolicy.effectiveAPIBaseURL(
                bootstrapBaseURL: "https://api.mambovipi.app",
                pinnedHomeCellURL: nil
            ),
            "https://api.mambovipi.app"
        )
    }

    func testBootstrapBaseURLHelperSwitchesBetweenDefaultAndMesh() {
        XCTAssertEqual(CellRoutingPolicy.defaultBootstrapBaseURL, "https://api.mambovipi.app")
        XCTAssertEqual(CellRoutingPolicy.meshBootstrapBaseURL, "https://mesh.api.mambovipi.app")
        XCTAssertEqual(
            CellRoutingPolicy.bootstrapBaseURL(useMeshBootstrap: false),
            "https://api.mambovipi.app"
        )
        XCTAssertEqual(
            CellRoutingPolicy.bootstrapBaseURL(useMeshBootstrap: true),
            "https://mesh.api.mambovipi.app"
        )
        XCTAssertEqual(
            CellRoutingPolicy.resolvePinnedHomeCellURL(
                candidate: "https://eu.api.mambovipi.app/",
                bootstrapBaseURL: "https://mesh.api.mambovipi.app"
            ),
            "https://eu.api.mambovipi.app"
        )
        XCTAssertTrue(
            CellRoutingPolicy.isTrustedAPIHost(
                "mesh.api.mambovipi.app",
                bootstrapBaseURL: "https://mesh.api.mambovipi.app"
            )
        )
        XCTAssertTrue(
            CellRoutingPolicy.isTrustedAPIHost(
                "ash.api.mambovipi.app",
                bootstrapBaseURL: "https://mesh.api.mambovipi.app"
            )
        )
        XCTAssertFalse(
            CellRoutingPolicy.isTrustedAPIHost(
                "sandbox.api.mambovipi.app",
                bootstrapBaseURL: "https://mesh.api.mambovipi.app"
            )
        )
    }

    func testResolveCellMovedURLValidatesHeaderAndBodyAndFailsClosed() {
        XCTAssertEqual(CellRoutingPolicy.headerHomeCellURL, "X-Vipi-Home-Cell-Url")
        XCTAssertEqual(CellRoutingPolicy.errorCodeCellMoved, "cell_moved")

        // Header preferred and normalized
        XCTAssertEqual(
            CellRoutingPolicy.resolveCellMovedURL(
                headerValue: "  HTTPS://EU.API.MAMBOVIPI.APP:443/  ",
                errorCode: nil,
                bodyHomePublicURL: "https://ap.api.mambovipi.app"
            ),
            "https://eu.api.mambovipi.app"
        )
        // Untrusted header fails closed even when body has a trusted URL
        XCTAssertNil(
            CellRoutingPolicy.resolveCellMovedURL(
                headerValue: "https://evil.example.com",
                errorCode: "cell_moved",
                bodyHomePublicURL: "https://eu.api.mambovipi.app"
            )
        )
        // Empty/blank header falls back to body only when error == cell_moved
        XCTAssertEqual(
            CellRoutingPolicy.resolveCellMovedURL(
                headerValue: "   ",
                errorCode: "cell_moved",
                bodyHomePublicURL: "https://ap.api.mambovipi.app/"
            ),
            "https://ap.api.mambovipi.app"
        )
        XCTAssertNil(
            CellRoutingPolicy.resolveCellMovedURL(
                headerValue: nil,
                errorCode: "other_error",
                bodyHomePublicURL: "https://eu.api.mambovipi.app"
            )
        )
        XCTAssertNil(
            CellRoutingPolicy.resolveCellMovedURL(
                headerValue: nil,
                errorCode: "cell_moved",
                bodyHomePublicURL: "https://evil.example.com"
            )
        )
        XCTAssertNil(
            CellRoutingPolicy.resolveCellMovedURL(
                headerValue: nil,
                errorCode: "cell_moved",
                bodyHomePublicURL: "http://eu.api.mambovipi.app"
            )
        )
        XCTAssertNil(
            CellRoutingPolicy.resolveCellMovedURL(
                headerValue: nil,
                errorCode: "cell_moved",
                bodyHomePublicURL: "https://sandbox.api.mambovipi.app"
            )
        )
    }
}
