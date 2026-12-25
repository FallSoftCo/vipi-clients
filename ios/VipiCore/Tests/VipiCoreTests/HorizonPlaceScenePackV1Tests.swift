import Foundation
import Testing

@testable import VipiCore

@Suite("Horizon v6 Place Scenes Pack V1")
struct HorizonPlaceScenePackV1Tests {
    @Test func loadsPinnedPackWithAllSemanticLayers() throws {
        let pack = HorizonPlaceScenePackCodec.placeScenesV1
        #expect(pack.viewBoxW == 960)
        #expect(pack.viewBoxH == 320)
        #expect(pack.groundY == 232)
        #expect(pack.layerOrder.count == 8)

        let wbg = try #require(pack.byId("us/nyc/brooklyn/williamsburg"))
        #expect(wbg.name == "Williamsburg")
        #expect(wbg.totalPrimitives() >= 300)
        for layer in pack.layerOrder {
            #expect(!wbg.layerPrimitives(layer).isEmpty)
        }
        #expect(wbg.layerPrimitives("missing").isEmpty)
        #expect(pack.byId("missing/place") == nil)
    }

    @Test func matchesCanonicalGoldenVectorsFile() throws {
        let pack = HorizonPlaceScenePackCodec.placeScenesV1
        let root = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let vecUrl = root.appendingPathComponent("qa/protocol/horizon/place-scenes-v1-vectors.json")
        let data = try Data(contentsOf: vecUrl)
        let json = try #require(try JSONSerialization.jsonObject(with: data) as? [String: Any])
        let audit = try #require(json["pack_audit"] as? [String: Any])
        #expect((audit["canonical_json_sha256"] as? String) == HorizonPlaceScenePackCodec.packV1Sha256)
        #expect((audit["scene_count"] as? Int) == pack.scenes.count)

        let scenes = try #require(json["scenes"] as? [[String: Any]])
        for s in scenes {
            let id = try #require(s["id"] as? String)
            let expectedTotal = try #require(s["total_primitives"] as? Int)
            let got = try #require(pack.byId(id))
            #expect(got.totalPrimitives() == expectedTotal)
        }
    }

    @Test func failsClosedOnTamperAndInvalidPayloads() {
        #expect(
            HorizonPlaceScenePackCodec.decodePackJson("{}", expectedSha256: String(repeating: "0", count: 64)) == nil)
        let emptyScenes =
            #"{"format":"vipi-horizon-place-scenes-v1","version":1,"viewBoxW":960,"viewBoxH":320,"groundY":232,"layerOrder":["sky_haze"],"scenes":[]}"#
        #expect(HorizonPlaceScenePackCodec.decodePackJson(emptyScenes) == nil)
        let emptyLayers =
            #"{"format":"vipi-horizon-place-scenes-v1","version":1,"viewBoxW":960,"viewBoxH":320,"groundY":232,"layerOrder":["sky_haze"],"scenes":[{"id":"a","name":"A","subtitle":"","layers":{"sky_haze":[]}}]}"#
        #expect(HorizonPlaceScenePackCodec.decodePackJson(emptyLayers) == nil)
    }
}
