import Foundation
import XCTest

@testable import VipiCore

/// Verifies Horizon v4.0/v6.2 data-driven building pack integrity, SHA-256 pinning, gzip size
/// budget (`<= 256 KiB`), 70-building category/biome distribution (including 16 `"home"` styles),
/// tamper rejection, and cross-timezone "Flatten the World" solar interpolation against shared
/// canonical fixture `qa/protocol/horizon/buildings-pack-v1-vectors.json`.
final class HorizonBuildingPackV1Tests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let thisFile = URL(fileURLWithPath: #filePath)
        let repoRoot =
            thisFile
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
        let url = repoRoot.appendingPathComponent("qa/protocol/horizon/buildings-pack-v1-vectors.json")
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testPackAuditIntegrityCountsAndTamperRejection() throws {
        let vectors = try loadVectors()
        let audit = try XCTUnwrap(vectors["pack_audit"] as? [String: Any])
        let pack = HorizonBuildingPackCodec.buildingsPackV1

        XCTAssertEqual(pack.buildings.count, audit["building_count"] as? Int)
        XCTAssertEqual(pack.buildings.map(\.id).sorted(), audit["building_ids"] as? [String])

        let cats = try XCTUnwrap(audit["category_counts"] as? [String: Int])
        XCTAssertEqual(pack.byCategory(.common).count, cats["common"])
        XCTAssertEqual(pack.byCategory(.regional).count, cats["regional"])
        XCTAssertEqual(pack.byCategory(.landmark).count, cats["landmark"])
        XCTAssertEqual(pack.byCategory(.civic).count, cats["civic"])
        XCTAssertEqual(pack.byCategory(.sacred).count, cats["sacred"])
        XCTAssertEqual(pack.byCategory(.workplace).count, cats["workplace"])
        XCTAssertEqual(pack.byCategory(.home).count, cats["home"])
        XCTAssertEqual(pack.byCategory(.home).count, 16)

        let biomes = try XCTUnwrap(audit["biome_counts"] as? [String: Int])
        XCTAssertEqual(pack.forBiome(.rural).count, biomes["rural"])
        XCTAssertEqual(pack.forBiome(.suburban).count, biomes["suburban"])
        XCTAssertEqual(pack.forBiome(.urban).count, biomes["urban"])

        XCTAssertEqual(HorizonBuildingPackCodec.packV1Sha256, audit["canonical_json_sha256"] as? String)
        let gzBytes = try XCTUnwrap(audit["gzip_bytes"] as? Int)
        let maxGz = try XCTUnwrap(audit["max_gzip_bytes"] as? Int)
        XCTAssertLessThanOrEqual(gzBytes, maxGz)

        for b in pack.buildings {
            XCTAssertFalse(b.primitives.isEmpty, "Empty primitives for \(b.id)")
            XCTAssertFalse(b.biomes.isEmpty, "Empty biomes for \(b.id)")
            XCTAssertEqual(pack.byId(b.id), b)
        }
        XCTAssertNil(pack.byId("nonexistent_structure"))
        XCTAssertTrue(pack.forRegion("JP").contains { $0.id == "kyoto_machiya_teahouse" })
        XCTAssertTrue(pack.forRegion("US").contains { $0.id == "neighborhood_bakery" })

        // Tamper / wrong SHA-256 must fail closed
        let url = try XCTUnwrap(
            Bundle.module.url(forResource: "buildings-pack-v1.json", withExtension: "gz")
                ?? Bundle.module.url(forResource: "buildings-pack-v1", withExtension: "json.gz")
                ?? Bundle.module.url(forResource: "buildings-pack-v1", withExtension: "gz")
        )
        let gzData = try Data(contentsOf: url)
        XCTAssertLessThanOrEqual(gzData.count, HorizonBuildingPackCodec.maxPackGzipBytes)
        XCTAssertEqual(gzData.count, gzBytes)
        let rawData = try XCTUnwrap(MirrorV3CatalogCodec.gunzip(gzData))
        let json = try XCTUnwrap(String(data: rawData, encoding: .utf8))
        XCTAssertNotNil(
            HorizonBuildingPackCodec.decodePackJson(json, expectedSha256: HorizonBuildingPackCodec.packV1Sha256)
        )
        XCTAssertNil(
            HorizonBuildingPackCodec.decodePackJson(json, expectedSha256: String(repeating: "0", count: 64))
        )
        XCTAssertNil(
            HorizonBuildingPackCodec.decodePackJson(
                json.replacingOccurrences(of: "neighborhood_bakery", with: "tampered_bakery"),
                expectedSha256: HorizonBuildingPackCodec.packV1Sha256
            )
        )
        XCTAssertNil(
            HorizonBuildingPackCodec.decodePackJson(
                json.replacingOccurrences(of: "vipi-horizon-buildings-pack-v1", with: "wrong-format"),
                expectedSha256: nil
            )
        )
        XCTAssertNil(
            HorizonBuildingPackCodec.decodePackJson(
                json.replacingOccurrences(of: "\"biomes\":[\"suburban\",\"urban\"]", with: "\"biomes\":[]"),
                expectedSha256: nil
            )
        )
    }

    func testTimezonePanoramaVectorsAndContinuousBlend() throws {
        let vectors = try loadVectors()
        let tzVecs = try XCTUnwrap(vectors["timezone_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(tzVecs.count, 5)
        for m in tzVecs {
            let city = try XCTUnwrap(m["city"] as? String)
            let utc = try XCTUnwrap(m["utcMinutes"] as? Int)
            let off = try XCTUnwrap(m["offsetMinutes"] as? Int)
            let expectedMin = try XCTUnwrap(m["expectedLocalMinute"] as? Int)
            let expectedGlow = try XCTUnwrap(m["expectedNightGlow"] as? NSNumber).floatValue
            let local = HorizonTimezonePanorama.localMinuteOfDay(utcMinutes: utc, utcOffsetMinutes: off)
            XCTAssertEqual(local, expectedMin, city)
            XCTAssertEqual(
                HorizonTimezonePanorama.localNightGlowFactor(localMinuteOfDay: local),
                expectedGlow,
                accuracy: 0.002,
                city
            )
        }

        XCTAssertEqual(HorizonTimezonePanorama.sunElevation(localMinuteOfDay: 0), -1.0, accuracy: 0.001)
        XCTAssertEqual(HorizonTimezonePanorama.sunElevation(localMinuteOfDay: 720), 1.0, accuracy: 0.001)
        XCTAssertEqual(HorizonTimezonePanorama.sunElevation(localMinuteOfDay: 360), 0.0, accuracy: 0.001)
        XCTAssertEqual(HorizonTimezonePanorama.sunElevation(localMinuteOfDay: 1080), 0.0, accuracy: 0.001)

        let stops = [
            HorizonTimezoneStop(xFrac: 0.0, utcOffsetMinutes: -420, cityLabel: "SF"),
            HorizonTimezoneStop(xFrac: 0.5, utcOffsetMinutes: 0, cityLabel: "London"),
            HorizonTimezoneStop(xFrac: 1.0, utcOffsetMinutes: 540, cityLabel: "Tokyo")
        ]
        let sf = HorizonTimezonePanorama.sampleSkyColumn(xFrac: 0.0, utcMinutes: 100, stops: stops)
        let mid = HorizonTimezonePanorama.sampleSkyColumn(xFrac: 0.25, utcMinutes: 100, stops: stops)
        let lon = HorizonTimezonePanorama.sampleSkyColumn(xFrac: 0.5, utcMinutes: 100, stops: stops)
        let tok = HorizonTimezonePanorama.sampleSkyColumn(xFrac: 1.0, utcMinutes: 100, stops: stops)

        XCTAssertLessThan(sf.nightGlow, lon.nightGlow)
        XCTAssertLessThan(tok.nightGlow, 0.01)
        XCTAssertGreaterThan(mid.nightGlow, sf.nightGlow)
        XCTAssertLessThan(mid.nightGlow, lon.nightGlow)
        XCTAssertEqual(mid.nightGlow, (sf.nightGlow + lon.nightGlow) * 0.5, accuracy: 0.002)

        XCTAssertEqual(HorizonTimezonePanorama.localMinuteOfDay(utcMinutes: 30, utcOffsetMinutes: -60), 1410)
        XCTAssertEqual(HorizonTimezonePanorama.localMinuteOfDay(utcMinutes: 1439, utcOffsetMinutes: 1), 0)

        XCTAssertEqual(HorizonWorldBiome.allCases.count, 8)
        for biome in HorizonWorldBiome.allCases {
            XCTAssertEqual(HorizonWorldBiome(rawValue: biome.rawValue), biome)
            XCTAssertGreaterThanOrEqual(biome.profile.maxStructures, biome.profile.minStructures)
            XCTAssertGreaterThanOrEqual(biome.profile.depthLayers, 1)
            XCTAssertGreaterThan(biome.profile.spacingScale, 0.3)
        }
        XCTAssertNil(HorizonWorldBiome(rawValue: "moon_base"))
        XCTAssertLessThan(
            HorizonWorldBiome.ruralCountryside.profile.maxStructures,
            HorizonWorldBiome.historicOldTown.profile.minStructures)
        XCTAssertGreaterThanOrEqual(
            HorizonWorldBiome.denseMetropolis.profile.maxStructures,
            HorizonWorldBiome.suburbanNeighborhood.profile.maxStructures * 2)
        XCTAssertLessThan(
            HorizonWorldBiome.denseMetropolis.profile.spacingScale,
            HorizonWorldBiome.ruralCountryside.profile.spacingScale)
        XCTAssertTrue(HorizonWorldBiome.coastalHarbor.profile.hasWaterfront)
        XCTAssertTrue(HorizonWorldBiome.desertOasis.profile.hasWaterfront)
        XCTAssertTrue(HorizonWorldBiome.tropicalRainforestVillage.profile.hasWaterfront)
        XCTAssertGreaterThan(HorizonWorldBiome.alpineMountain.profile.elevationJitterPt, 10)
        XCTAssertEqual(HorizonWorldBiome.denseMetropolis.profile.depthLayers, 2)
    }

    func testCyclicSkyColumnWrapsSeamlesslyAcrossZeroAndOneForThreeTimezones() {
        let centeredStops = [
            HorizonTimezoneStop(xFrac: 1.0 / 6.0, utcOffsetMinutes: -240, cityLabel: "NYC"),
            HorizonTimezoneStop(xFrac: 3.0 / 6.0, utcOffsetMinutes: 60, cityLabel: "Berlin"),
            HorizonTimezoneStop(xFrac: 5.0 / 6.0, utcOffsetMinutes: 480, cityLabel: "Singapore")
        ]
        func maxChannelDiff(_ a: UInt32, _ b: UInt32) -> Int {
            [UInt32(16), UInt32(8), UInt32(0)].map { shift in
                abs(Int((a >> shift) & 0xFF) - Int((b >> shift) & 0xFF))
            }.max() ?? 0
        }

        for utc in [0, 360, 720, 1080, 1380] {
            let s0 = HorizonTimezonePanorama.sampleCyclicSkyColumn(
                xFrac: 0.0, utcMinutes: utc, stops: centeredStops)
            let s1 = HorizonTimezonePanorama.sampleCyclicSkyColumn(
                xFrac: 1.0, utcMinutes: utc, stops: centeredStops)
            XCTAssertEqual(s0.zenithArgb, s1.zenithArgb, "utc=\(utc)")
            XCTAssertEqual(s0.midArgb, s1.midArgb, "utc=\(utc)")
            XCTAssertEqual(s0.horizonArgb, s1.horizonArgb, "utc=\(utc)")

            let beforeWrap = HorizonTimezonePanorama.sampleCyclicSkyColumn(
                xFrac: 0.999, utcMinutes: utc, stops: centeredStops)
            let afterWrap = HorizonTimezonePanorama.sampleCyclicSkyColumn(
                xFrac: 0.001, utcMinutes: utc, stops: centeredStops)
            XCTAssertLessThanOrEqual(maxChannelDiff(beforeWrap.zenithArgb, afterWrap.zenithArgb), 3)
            XCTAssertLessThanOrEqual(maxChannelDiff(beforeWrap.midArgb, afterWrap.midArgb), 3)
            XCTAssertLessThanOrEqual(maxChannelDiff(beforeWrap.horizonArgb, afterWrap.horizonArgb), 3)
        }

        // Legacy explicit stops with distinct city at x=1.0 still wrap without a hard seam.
        let unclosed = [
            HorizonTimezoneStop(xFrac: 0.0, utcOffsetMinutes: -240, cityLabel: "NYC"),
            HorizonTimezoneStop(xFrac: 0.5, utcOffsetMinutes: 60, cityLabel: "Berlin"),
            HorizonTimezoneStop(xFrac: 1.0, utcOffsetMinutes: 480, cityLabel: "Singapore")
        ]
        let uBefore = HorizonTimezonePanorama.sampleCyclicSkyColumn(
            xFrac: 0.999, utcMinutes: 1380, stops: unclosed)
        let uAfter = HorizonTimezonePanorama.sampleCyclicSkyColumn(
            xFrac: 0.001, utcMinutes: 1380, stops: unclosed)
        XCTAssertLessThanOrEqual(maxChannelDiff(uBefore.zenithArgb, uAfter.zenithArgb), 3)
        XCTAssertLessThanOrEqual(maxChannelDiff(uBefore.midArgb, uAfter.midArgb), 3)
        XCTAssertLessThanOrEqual(maxChannelDiff(uBefore.horizonArgb, uAfter.horizonArgb), 3)
    }
}
