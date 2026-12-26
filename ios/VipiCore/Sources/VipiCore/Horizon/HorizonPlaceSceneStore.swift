import CryptoKit
import Foundation

public struct HorizonPlaceSceneShardEntry: Equatable, Sendable {
    public let shardId: String
    public let resource: String
    public let sha256: String
    public let gzipBytes: Int
    public let maxGzipBytes: Int
    public let sceneCount: Int
}

public struct HorizonPlaceSceneManifest: Equatable, Sendable {
    public let version: Int
    public let maxShardGzipBytes: Int
    public let shards: [String: HorizonPlaceSceneShardEntry]
    public let places: [String: String]
}

/// Backward-compatible sharded Horizon place-scene loader with SHA-256 verification and a bounded
/// LRU shard cache (`maxShards = 3`). Keeps `place-scenes-v1.json.gz` (#001..#044) as the frozen
/// `core` shard while loading regional shards lazily on demand and failing closed on corruption,
/// unknown shard IDs, oversized payloads, or SHA-256 mismatches.
public final class HorizonPlaceSceneStore: @unchecked Sendable {
    public static let manifestResourceName: String = "place-scenes-manifest-v1.json"
    public static let manifestV1Sha256: String =
        "e6c187d1e7eb867f4cbfaef13ed8ff0aa8c5e4f73e0985cb2691f0904ca2d3ee"
    public static let coreShardId: String = "core"
    public static let defaultMaxShards: Int = 3
    public static let maxManifestBytes: Int = 262_144

    public let manifest: HorizonPlaceSceneManifest
    private let maxShards: Int
    private let resourceLoader: @Sendable (String) -> Data?
    private let corePackProvider: @Sendable () -> HorizonPlaceScenePack
    private let lock = NSLock()
    private var cache: [String: HorizonPlaceScenePack] = [:]
    private var lruOrder: [String] = []

    public init(
        manifest: HorizonPlaceSceneManifest,
        maxShards: Int = HorizonPlaceSceneStore.defaultMaxShards,
        resourceLoader: @escaping @Sendable (String) -> Data? = HorizonPlaceSceneStore.loadBundledResource,
        corePackProvider: @escaping @Sendable () -> HorizonPlaceScenePack = {
            HorizonPlaceScenePackCodec.placeScenesV1
        }
    ) {
        self.manifest = manifest
        self.maxShards = maxShards
        self.resourceLoader = resourceLoader
        self.corePackProvider = corePackProvider
    }

    public static let shared: HorizonPlaceSceneStore = {
        guard
            let data = loadBundledResource(manifestResourceName),
            data.count <= maxManifestBytes,
            let raw = String(data: data, encoding: .utf8),
            let manifest = decodeManifestJson(raw, expectedSha256: manifestV1Sha256)
        else {
            preconditionFailure("Missing or tampered place-scenes-manifest-v1.json resource")
        }
        return HorizonPlaceSceneStore(manifest: manifest)
    }()

    public var layerOrder: [String] { corePackProvider().layerOrder }

    public func allPlaceIds() -> Set<String> { Set(manifest.places.keys) }

    public func cachedShardIds() -> [String] {
        lock.lock()
        defer { lock.unlock() }
        return lruOrder
    }

    public func clearCache() {
        lock.lock()
        defer { lock.unlock() }
        cache.removeAll()
        lruOrder.removeAll()
    }

    public func byId(_ id: String) -> HorizonPlaceScene? {
        guard let shardId = manifest.places[id] else { return nil }
        if shardId == Self.coreShardId {
            return corePackProvider().byId(id)
        }
        return loadShard(shardId)?.byId(id)
    }

    public func loadShard(_ shardId: String) -> HorizonPlaceScenePack? {
        lock.lock()
        if let hit = cache[shardId] {
            lruOrder.removeAll { $0 == shardId }
            lruOrder.append(shardId)
            lock.unlock()
            return hit
        }
        lock.unlock()

        guard let meta = manifest.shards[shardId],
            let gz = resourceLoader(meta.resource)
        else { return nil }
        let cap = min(meta.maxGzipBytes, HorizonPlaceScenePackCodec.maxPackGzipBytes)
        guard gz.count <= cap,
            let raw = MirrorV3CatalogCodec.gunzip(gz),
            let json = String(data: raw, encoding: .utf8),
            let decoded = HorizonPlaceScenePackCodec.decodePackJson(json, expectedSha256: meta.sha256),
            decoded.scenes.count == meta.sceneCount
        else { return nil }

        lock.lock()
        if maxShards > 0 {
            cache[shardId] = decoded
            lruOrder.removeAll { $0 == shardId }
            lruOrder.append(shardId)
            while lruOrder.count > maxShards {
                let eldest = lruOrder.removeFirst()
                cache.removeValue(forKey: eldest)
            }
        }
        lock.unlock()
        return decoded
    }

    public static func loadBundledResource(_ resourceName: String) -> Data? {
        guard !resourceName.isEmpty,
            !resourceName.contains("/"),
            !resourceName.contains("\\"),
            !resourceName.contains("..")
        else { return nil }
        let ns = resourceName as NSString
        let ext = ns.pathExtension
        let stem = ns.deletingPathExtension
        let url =
            Bundle.module.url(forResource: stem, withExtension: ext)
            ?? Bundle.module.url(forResource: resourceName, withExtension: nil)
        guard let url else { return nil }
        return try? Data(contentsOf: url)
    }

    public static func decodeManifestJson(
        _ rawJson: String,
        expectedSha256: String? = nil
    ) -> HorizonPlaceSceneManifest? {
        let data = Data(rawJson.utf8)
        guard data.count <= maxManifestBytes else { return nil }
        if let expectedSha256 {
            let digest = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
            if digest != expectedSha256 { return nil }
        }
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
            (root["format"] as? String) == "vipi-horizon-place-scenes-manifest-v1",
            let version = root["version"] as? Int,
            let maxShardGz = root["maxShardGzipBytes"] as? Int,
            maxShardGz > 0,
            maxShardGz <= HorizonPlaceScenePackCodec.maxPackGzipBytes,
            let shardsObj = root["shards"] as? [String: [String: Any]],
            !shardsObj.isEmpty,
            let placesObj = root["places"] as? [String: String],
            !placesObj.isEmpty
        else { return nil }
        var shards: [String: HorizonPlaceSceneShardEntry] = [:]
        for (sid, m) in shardsObj {
            guard let resource = m["resource"] as? String,
                !resource.isEmpty,
                !resource.contains("/"),
                !resource.contains(".."),
                let sha = m["sha256"] as? String,
                sha.count == 64,
                let gzBytes = m["gzipBytes"] as? Int,
                let cap = m["maxGzipBytes"] as? Int,
                let count = m["sceneCount"] as? Int,
                gzBytes > 0,
                gzBytes <= cap,
                count > 0
            else { return nil }
            shards[sid] = HorizonPlaceSceneShardEntry(
                shardId: sid,
                resource: resource,
                sha256: sha,
                gzipBytes: gzBytes,
                maxGzipBytes: cap,
                sceneCount: count
            )
        }
        for (_, sid) in placesObj {
            if shards[sid] == nil { return nil }
        }
        return HorizonPlaceSceneManifest(
            version: version,
            maxShardGzipBytes: maxShardGz,
            shards: shards,
            places: placesObj
        )
    }
}
