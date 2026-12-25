import Foundation
import Testing

@testable import VipiCore

@Suite("Horizon v5.2 Connector Pack V1")
struct HorizonConnectorPackV1Tests {
    @Test func loadsPinnedPackAndCoversAll72DirectedTransitions() throws {
        let pack = HorizonConnectorPackCodec.connectorsPackV1
        #expect(pack.terrains.count == 9)
        #expect(pack.connectors.count == 36)
        #expect(pack.viewBoxW == 140)
        #expect(pack.viewBoxH == 120)
        #expect(pack.groundY == 72)

        var directed = 0
        for left in pack.terrains {
            #expect(pack.resolveConnector(leftTerrain: left, rightTerrain: left) == nil)
            for right in pack.terrains where left != right {
                let got = try #require(pack.resolveConnector(leftTerrain: left, rightTerrain: right))
                let rev = try #require(pack.resolveConnector(leftTerrain: right, rightTerrain: left))
                #expect(got.connector.id == rev.connector.id)
                #expect(got.mirrored != rev.mirrored)
                #expect(!got.connector.primitives.isEmpty)
                #expect(!got.connector.litPrimitives.isEmpty)
                directed += 1
            }
        }
        #expect(directed == 72)
    }

    @Test func matchesCanonicalGoldenVectorsFile() throws {
        let pack = HorizonConnectorPackCodec.connectorsPackV1
        let root = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let vecUrl = root.appendingPathComponent("qa/protocol/horizon/connectors-pack-v1-vectors.json")
        let data = try Data(contentsOf: vecUrl)
        let json = try #require(try JSONSerialization.jsonObject(with: data) as? [String: Any])
        let audit = try #require(json["pack_audit"] as? [String: Any])
        #expect((audit["canonical_json_sha256"] as? String) == HorizonConnectorPackCodec.packV1Sha256)
        #expect((audit["connector_count"] as? Int) == pack.connectors.count)
        #expect((audit["terrain_count"] as? Int) == pack.terrains.count)

        let heroes = try #require(json["hero_lookup_vectors"] as? [[String: Any]])
        for h in heroes {
            let left = try #require(h["left"] as? String)
            let right = try #require(h["right"] as? String)
            let expectedId = try #require(h["expectedId"] as? String)
            let expectedMirrored = try #require(h["expectedMirrored"] as? Bool)
            let got = try #require(pack.resolveConnector(leftTerrain: left, rightTerrain: right))
            #expect(got.connector.id == expectedId)
            #expect(got.mirrored == expectedMirrored)
            #expect(pack.byId(expectedId) != nil)
        }
    }

    @Test func failsClosedOnTamperAndInvalidPayloads() {
        let badFormat =
            #"{"format":"bad","version":1,"viewBoxW":140,"viewBoxH":120,"groundY":72,"terrains":["a","b"],"connectors":[]}"#
        #expect(HorizonConnectorPackCodec.decodePackJson(badFormat) == nil)
        let emptyPrims =
            #"{"format":"vipi-horizon-connectors-pack-v1","version":1,"viewBoxW":140,"viewBoxH":120,"groundY":72,"terrains":["a","b"],"connectors":[{"id":"a__b","name":"Bad","leftTerrain":"a","rightTerrain":"b","kind":"bridge","primitives":[],"litPrimitives":[]}]}"#
        #expect(HorizonConnectorPackCodec.decodePackJson(emptyPrims) == nil)
        #expect(
            HorizonConnectorPackCodec.decodePackJson("{}", expectedSha256: String(repeating: "0", count: 64)) == nil)
    }
}
