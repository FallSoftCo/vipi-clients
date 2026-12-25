import Foundation
import XCTest

@testable import VipiCore

/// Verifies Horizon v5.0 hierarchical offline geo-biome atlas (`221` global places), SHA-256
/// pinning, 4-tier cascading inheritance (`NYC -> Brooklyn -> Williamsburg`), valid building IDs,
/// tamper rejection, and `HorizonBiomeBlender` weights summing to `1.0`.
final class HorizonGeoBiomeAtlasTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let thisFile = URL(fileURLWithPath: #filePath)
        let repoRoot =
            thisFile
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let url = repoRoot.appendingPathComponent("qa/protocol/horizon/world-geo-biomes-v1-vectors.json")
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testAtlasIntegrityHierarchyAndTamperRejection() throws {
        let vectors = try loadVectors()
        let audit = try XCTUnwrap(vectors["atlas_audit"] as? [String: Any])
        let atlas = HorizonGeoBiomeAtlas.worldAtlasV1
        let bpack = HorizonBuildingPackCodec.buildingsPackV1

        XCTAssertGreaterThanOrEqual(atlas.nodes.count, 200)
        XCTAssertEqual(atlas.nodes.count, audit["node_count"] as? Int)
        XCTAssertEqual(HorizonGeoBiomeAtlas.atlasV1Sha256, audit["canonical_json_sha256"] as? String)
        let gzBytes = try XCTUnwrap(audit["gzip_bytes"] as? Int)
        let maxGz = try XCTUnwrap(audit["max_gzip_bytes"] as? Int)
        XCTAssertLessThanOrEqual(gzBytes, maxGz)

        for node in atlas.nodes {
            XCTAssertNotNil(atlas.resolveById(node.id), "Resolve failed for \(node.id)")
            for bid in node.signatureBuildings {
                XCTAssertNotNil(bpack.byId(bid), "Missing building \(bid) in \(node.id)")
            }
            if let pid = node.parentId {
                XCTAssertNotNil(atlas.nodeById(pid), "Orphan parentId in \(node.id)")
            }
        }
        XCTAssertNil(atlas.resolveById("mars/olympus_mons"))

        let resVecs = try XCTUnwrap(vectors["resolve_vectors"] as? [[String: Any]])
        for m in resVecs {
            let lat = try XCTUnwrap(m["lat"] as? NSNumber).doubleValue
            let lon = try XCTUnwrap(m["lon"] as? NSNumber).doubleValue
            let resolved = atlas.resolve(lat: lat, lon: lon)
            XCTAssertEqual(resolved.id, m["expectedId"] as? String)
            XCTAssertEqual(resolved.breadcrumb, m["expectedBreadcrumb"] as? [String])
        }

        let wburg = try XCTUnwrap(atlas.resolveById("us/nyc/brooklyn/williamsburg"))
        let midtown = try XCTUnwrap(atlas.resolveById("us/nyc/manhattan/midtown"))
        XCTAssertEqual(wburg.utcOffsetMinutes, -240)
        XCTAssertEqual(wburg.breadcrumb, ["New York City", "Brooklyn", "Williamsburg"])
        XCTAssertGreaterThan(midtown.effectiveDensity, wburg.effectiveDensity)

        let url = try XCTUnwrap(
            Bundle.module.url(forResource: "world-geo-biomes-v1.json", withExtension: "gz")
                ?? Bundle.module.url(forResource: "world-geo-biomes-v1", withExtension: "json.gz")
                ?? Bundle.module.url(forResource: "world-geo-biomes-v1", withExtension: "gz")
        )
        let gzData = try Data(contentsOf: url)
        XCTAssertEqual(gzData.count, gzBytes)
        let raw = try XCTUnwrap(MirrorV3CatalogCodec.gunzip(gzData))
        let json = try XCTUnwrap(String(data: raw, encoding: .utf8))
        XCTAssertNotNil(HorizonGeoBiomeAtlas.decodeAtlasJson(json, expectedSha256: HorizonGeoBiomeAtlas.atlasV1Sha256))
        XCTAssertNil(HorizonGeoBiomeAtlas.decodeAtlasJson(json, expectedSha256: String(repeating: "0", count: 64)))
        XCTAssertNil(
            HorizonGeoBiomeAtlas.decodeAtlasJson(
                json.replacingOccurrences(of: "Williamsburg", with: "Tamperedburg"),
                expectedSha256: HorizonGeoBiomeAtlas.atlasV1Sha256))
        XCTAssertNil(
            HorizonGeoBiomeAtlas.decodeAtlasJson(
                json.replacingOccurrences(of: "vipi-horizon-world-geo-biomes-v1", with: "wrong-format"),
                expectedSha256: nil))
    }

    func testBiomeBlenderWeightsNormalizeAndSmooth() throws {
        let atlas = HorizonGeoBiomeAtlas.worldAtlasV1
        let zones = [
            HorizonBiomeBlendZone(xFrac: 0.05, place: try XCTUnwrap(atlas.resolveById("us/nyc/brooklyn/williamsburg"))),
            HorizonBiomeBlendZone(
                xFrac: 0.50, place: try XCTUnwrap(atlas.resolveById("ch/bernese_oberland/lauterbrunnen"))),
            HorizonBiomeBlendZone(xFrac: 0.95, place: try XCTUnwrap(atlas.resolveById("au/sydney/manly/beachfront")))
        ]
        for step in 0...20 {
            let x = Float(step) / 20.0
            let s = HorizonBiomeBlender.sample(xFrac: x, zones: zones)
            XCTAssertEqual(s.weights.reduce(0, +), 1.0, accuracy: 0.001)
            XCTAssertGreaterThanOrEqual(s.effectiveDensity, 0.1)
            XCTAssertLessThanOrEqual(s.effectiveDensity, 1.0)
        }
        let mid = HorizonBiomeBlender.sample(xFrac: 0.275, zones: zones)
        XCTAssertEqual(mid.weights[0], 0.5, accuracy: 0.01)
        XCTAssertEqual(mid.weights[1], 0.5, accuracy: 0.01)
    }
}
