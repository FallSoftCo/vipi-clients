import CryptoKit
import Foundation
import Testing
import zlib

@testable import VipiCore

@Suite("Horizon v6 Sharded Place Scene Store")
struct HorizonPlaceSceneStoreTests {
    private func sampleShardJson(id: String, name: String) -> String {
        ##"{"format":"vipi-horizon-place-scenes-v1","version":1,"viewBoxW":960,"viewBoxH":320,"groundY":232,"layerOrder":["sky_haze"],"scenes":[{"id":"\##(id)","name":"\##(name)","subtitle":"","layers":{"sky_haze":[{"t":"r","x":0,"y":0,"w":10,"h":10,"f":"#FFFFFF"}]}}]}"##
    }

    private func gzipUtf8(_ text: String) -> Data {
        let src = Data(text.utf8)
        var stream = z_stream()
        deflateInit2_(
            &stream,
            Z_DEFAULT_COMPRESSION,
            Z_DEFLATED,
            MAX_WBITS + 16,
            8,
            Z_DEFAULT_STRATEGY,
            ZLIB_VERSION,
            Int32(MemoryLayout<z_stream>.size)
        )
        defer { deflateEnd(&stream) }
        var out = Data(count: src.count + 64)
        let outCount = out.withUnsafeMutableBytes { outBuf in
            src.withUnsafeBytes { inBuf in
                stream.next_in = UnsafeMutablePointer(mutating: inBuf.bindMemory(to: Bytef.self).baseAddress)
                stream.avail_in = uInt(src.count)
                stream.next_out = outBuf.bindMemory(to: Bytef.self).baseAddress
                stream.avail_out = uInt(outBuf.count)
                deflate(&stream, Z_FINISH)
                return Int(stream.total_out)
            }
        }
        return out.prefix(outCount)
    }

    private func sha256Hex(_ text: String) -> String {
        SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    @Test func sharedStoreMatchesManifestVectorsAndRoutesCoreScenes() throws {
        let store = HorizonPlaceSceneStore.shared
        let root = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let vecUrl = root.appendingPathComponent("qa/protocol/horizon/place-scenes-manifest-v1-vectors.json")
        let data = try Data(contentsOf: vecUrl)
        let json = try #require(try JSONSerialization.jsonObject(with: data) as? [String: Any])
        #expect((json["manifest_sha256"] as? String) == HorizonPlaceSceneStore.manifestV1Sha256)
        #expect((json["total_scenes"] as? Int) == store.allPlaceIds().count)

        let bronx = try #require(store.byId("us/nyc/bronx"))
        #expect(bronx.name == "The Bronx")
        #expect(bronx.totalPrimitives() == 1793)
        #expect(store.cachedShardIds().isEmpty)
        #expect(store.byId("unknown/place") == nil)
    }

    @Test func bundledFourShardsLoadAndEvictLruAtCap() throws {
        let store = HorizonPlaceSceneStore(
            manifest: HorizonPlaceSceneStore.shared.manifest,
            maxShards: 2
        )
        #expect(store.byId("us/nyc/bronx")?.name == "The Bronx")
        #expect(store.byId("us/nyc/bronx/riverdale")?.name == "Riverdale")
        #expect(store.byId("it/tuscany/val_dorcia")?.name == "Val d'Orcia")
        #expect(store.cachedShardIds() == ["shard-02", "shard-03"])
        // Touch shard-02 so shard-03 becomes LRU and is evicted when shard-04 loads.
        #expect(store.byId("us/nyc/bronx/riverdale")?.name == "Riverdale")
        #expect(store.byId("nl/amsterdam")?.name == "Amsterdam")
        #expect(store.cachedShardIds() == ["shard-02", "shard-04"])
        // Touch shard-04 so shard-02 becomes LRU and is evicted when shard-05 loads.
        #expect(store.byId("nl/amsterdam")?.name == "Amsterdam")
        #expect(store.byId("jp/tokyo/setagaya")?.name == "Setagaya")
        #expect(store.cachedShardIds() == ["shard-04", "shard-05"])
    }

    @Test func enforcesShardShaVerificationAndBoundedLruEviction() {
        var payloads: [String: Data] = [:]
        var metas: [String: HorizonPlaceSceneShardEntry] = [:]
        var places: [String: String] = [:]
        for idx in 1...4 {
            let sid = "s\(idx)"
            let pid = "test/p\(idx)"
            let json = sampleShardJson(id: pid, name: "Place \(idx)")
            let gz = gzipUtf8(json)
            let res = "\(sid).json.gz"
            payloads[res] = gz
            metas[sid] = HorizonPlaceSceneShardEntry(
                shardId: sid,
                resource: res,
                sha256: sha256Hex(json),
                gzipBytes: gz.count,
                maxGzipBytes: 819_200,
                sceneCount: 1
            )
            places[pid] = sid
        }
        let snapshot = payloads
        let tampered = gzipUtf8(sampleShardJson(id: "test/p4", name: "Tampered"))
        let manifest = HorizonPlaceSceneManifest(
            version: 1,
            maxShardGzipBytes: 819_200,
            shards: metas,
            places: places
        )
        let store = HorizonPlaceSceneStore(
            manifest: manifest,
            maxShards: 2,
            resourceLoader: { key in key == "s4.json.gz" ? tampered : snapshot[key] }
        )

        #expect(store.byId("test/p1")?.name == "Place 1")
        #expect(store.byId("test/p2")?.name == "Place 2")
        #expect(store.cachedShardIds() == ["s1", "s2"])
        #expect(store.byId("test/p1")?.name == "Place 1")
        #expect(store.byId("test/p3")?.name == "Place 3")
        #expect(store.cachedShardIds() == ["s1", "s3"])
        #expect(store.byId("test/p4") == nil)
        #expect(store.cachedShardIds() == ["s1", "s3"])
    }

    @Test func rejectsPathTraversalAndInvalidManifests() {
        #expect(HorizonPlaceSceneStore.loadBundledResource("../secret.json") == nil)
        let validManifest =
            #"{"format":"vipi-horizon-place-scenes-manifest-v1","version":1,"maxShardGzipBytes":819200,"shards":{"s":{"resource":"ok.gz","sha256":"\#(String(repeating: "a", count: 64))","gzipBytes":10,"maxGzipBytes":100,"sceneCount":1}},"places":{"a":"s"}}"#
        #expect(HorizonPlaceSceneStore.decodeManifestJson(validManifest) != nil)
        #expect(
            HorizonPlaceSceneStore.decodeManifestJson(
                validManifest,
                expectedSha256: String(repeating: "0", count: 64)
            ) == nil
        )
        let traversal =
            #"{"format":"vipi-horizon-place-scenes-manifest-v1","version":1,"maxShardGzipBytes":819200,"shards":{"s":{"resource":"../x.gz","sha256":"\#(String(repeating: "a", count: 64))","gzipBytes":10,"maxGzipBytes":100,"sceneCount":1}},"places":{"a":"s"}}"#
        #expect(HorizonPlaceSceneStore.decodeManifestJson(traversal) == nil)
        let missingShard =
            #"{"format":"vipi-horizon-place-scenes-manifest-v1","version":1,"maxShardGzipBytes":819200,"shards":{"s":{"resource":"ok.gz","sha256":"\#(String(repeating: "a", count: 64))","gzipBytes":10,"maxGzipBytes":100,"sceneCount":1}},"places":{"a":"missing"}}"#
        #expect(HorizonPlaceSceneStore.decodeManifestJson(missingShard) == nil)
    }
}
