import CryptoKit
import Foundation

public struct HorizonGeoBiomeNode: Equatable, Sendable {
    public let id: String
    public let name: String
    public let tier: Int
    public let lat: Double
    public let lon: Double
    public let radiusKm: Double
    public let parentId: String?
    public let utcOffsetMin: Int?
    public let baseBiome: HorizonWorldBiome?
    public let densityOverride: Float?
    public let paletteTintHex: String?
    public let signatureBuildings: [String]
    public let backdropMotif: String?
    public let foregroundSurface: String?
}

public struct HorizonResolvedPlaceBiome: Equatable, Sendable {
    public let id: String
    public let name: String
    public let tier: Int
    public let breadcrumb: [String]
    public let lat: Double
    public let lon: Double
    public let utcOffsetMinutes: Int
    public let baseBiome: HorizonWorldBiome
    public let effectiveDensity: Float
    public let paletteTintHex: String
    public let signatureBuildings: [String]
    public let backdropMotif: String
    public let foregroundSurface: String
}

public struct HorizonBiomeBlendZone: Equatable, Sendable {
    public let xFrac: Float
    public let place: HorizonResolvedPlaceBiome
    public let utcOffsetMinutes: Int

    public init(xFrac: Float, place: HorizonResolvedPlaceBiome, utcOffsetMinutes: Int? = nil) {
        self.xFrac = xFrac
        self.place = place
        self.utcOffsetMinutes = utcOffsetMinutes ?? place.utcOffsetMinutes
    }
}

public struct HorizonBiomeBlendSample: Equatable, Sendable {
    public let weights: [Float]
    public let effectiveDensity: Float
    public let dominantIndex: Int
}

public final class HorizonGeoBiomeAtlas: Sendable {
    public static let maxAtlasGzipBytes: Int = 32_768
    public static let atlasV1Sha256: String =
        "441360826ceb9795d99cbb3f36fc097ff026bb116a6d7f0cd3ee209480ea7923"

    public let nodes: [HorizonGeoBiomeNode]
    private let byIdMap: [String: HorizonGeoBiomeNode]

    public init(nodes: [HorizonGeoBiomeNode]) {
        self.nodes = nodes
        var map: [String: HorizonGeoBiomeNode] = [:]
        for n in nodes { map[n.id] = n }
        self.byIdMap = map
    }

    public static let worldAtlasV1: HorizonGeoBiomeAtlas = {
        guard
            let url = Bundle.module.url(forResource: "world-geo-biomes-v1.json", withExtension: "gz")
                ?? Bundle.module.url(forResource: "world-geo-biomes-v1", withExtension: "json.gz")
                ?? Bundle.module.url(forResource: "world-geo-biomes-v1", withExtension: "gz"),
            let gz = try? Data(contentsOf: url),
            gz.count <= maxAtlasGzipBytes,
            let raw = MirrorV3CatalogCodec.gunzip(gz),
            let json = String(data: raw, encoding: .utf8),
            let atlas = decodeAtlasJson(json, expectedSha256: atlasV1Sha256)
        else {
            preconditionFailure("Missing or tampered world-geo-biomes-v1.json.gz resource")
        }
        return atlas
    }()

    public func nodeById(_ id: String) -> HorizonGeoBiomeNode? { byIdMap[id] }

    public func resolveById(_ id: String) -> HorizonResolvedPlaceBiome? {
        guard let leaf = byIdMap[id] else { return nil }
        var chain: [HorizonGeoBiomeNode] = []
        var cursor: HorizonGeoBiomeNode? = leaf
        var guardCount = 0
        while let cur = cursor, guardCount < 8 {
            chain.append(cur)
            cursor = cur.parentId.flatMap { byIdMap[$0] }
            guardCount += 1
        }
        chain.reverse()
        var utc = 0
        var biome: HorizonWorldBiome = .suburbanNeighborhood
        var density: Float = 0.58
        var tint = "#E4D8C8"
        var buildings: [String] = []
        var backdrop = "farmland_hills"
        var surface = "neighborhood_sidewalk"
        for n in chain {
            if let u = n.utcOffsetMin { utc = u }
            if let b = n.baseBiome { biome = b }
            if let d = n.densityOverride { density = min(1.0, max(0.10, d)) }
            if let t = n.paletteTintHex { tint = t }
            if !n.signatureBuildings.isEmpty { buildings = n.signatureBuildings }
            if let bk = n.backdropMotif { backdrop = bk }
            if let sf = n.foregroundSurface { surface = sf }
        }
        return HorizonResolvedPlaceBiome(
            id: leaf.id,
            name: leaf.name,
            tier: leaf.tier,
            breadcrumb: chain.map(\.name),
            lat: leaf.lat,
            lon: leaf.lon,
            utcOffsetMinutes: utc,
            baseBiome: biome,
            effectiveDensity: density,
            paletteTintHex: tint,
            signatureBuildings: buildings,
            backdropMotif: backdrop,
            foregroundSurface: surface
        )
    }

    public func resolve(lat: Double, lon: Double) -> HorizonResolvedPlaceBiome {
        var bestInside: (HorizonGeoBiomeNode, Double)?
        var nearestAny: (HorizonGeoBiomeNode, Double)?
        for n in nodes {
            let d = Self.haversineKm(lat1: lat, lon1: lon, lat2: n.lat, lon2: n.lon)
            if nearestAny == nil || d < nearestAny!.1 { nearestAny = (n, d) }
            if d <= n.radiusKm {
                if let cur = bestInside {
                    if n.tier > cur.0.tier || (n.tier == cur.0.tier && d < cur.1) {
                        bestInside = (n, d)
                    }
                } else {
                    bestInside = (n, d)
                }
            }
        }
        guard let winner = (bestInside ?? nearestAny)?.0,
            let resolved = resolveById(winner.id)
        else {
            preconditionFailure("Geo-biome atlas is empty")
        }
        return resolved
    }

    public static func decodeAtlasJson(_ rawJson: String, expectedSha256: String? = nil) -> HorizonGeoBiomeAtlas? {
        let data = Data(rawJson.utf8)
        if let expectedSha256 {
            let digest = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
            if digest != expectedSha256 { return nil }
        }
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
            (root["format"] as? String) == "vipi-horizon-world-geo-biomes-v1",
            let arr = root["nodes"] as? [[String: Any]]
        else { return nil }
        var parsed: [HorizonGeoBiomeNode] = []
        parsed.reserveCapacity(arr.count)
        for m in arr {
            guard let id = m["id"] as? String,
                let name = m["name"] as? String,
                let tier = m["tier"] as? Int,
                let lat = jDouble(m["lat"]),
                let lon = jDouble(m["lon"]),
                let rad = jDouble(m["radiusKm"])
            else { return nil }
            let biome = (m["baseBiome"] as? String).flatMap(HorizonWorldBiome.init(rawValue:))
            parsed.append(
                HorizonGeoBiomeNode(
                    id: id,
                    name: name,
                    tier: tier,
                    lat: lat,
                    lon: lon,
                    radiusKm: rad,
                    parentId: m["parentId"] as? String,
                    utcOffsetMin: m["utcOffsetMin"] as? Int,
                    baseBiome: biome,
                    densityOverride: jDouble(m["densityOverride"]).map(Float.init),
                    paletteTintHex: m["paletteTintHex"] as? String,
                    signatureBuildings: (m["signatureBuildings"] as? [String]) ?? [],
                    backdropMotif: m["backdropMotif"] as? String,
                    foregroundSurface: m["foregroundSurface"] as? String
                ))
        }
        return HorizonGeoBiomeAtlas(nodes: parsed)
    }

    public static func haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double) -> Double {
        let dLat = (lat2 - lat1) * .pi / 180.0
        let dLon = (lon2 - lon1) * .pi / 180.0
        let a =
            sin(dLat * 0.5) * sin(dLat * 0.5)
            + cos(lat1 * .pi / 180.0) * cos(lat2 * .pi / 180.0) * sin(dLon * 0.5) * sin(dLon * 0.5)
        return 2.0 * 6371.0 * asin(sqrt(min(1.0, max(0.0, a))))
    }

    private static func jDouble(_ any: Any?) -> Double? {
        if let n = any as? NSNumber { return n.doubleValue }
        if let d = any as? Double { return d }
        if let i = any as? Int { return Double(i) }
        return nil
    }
}

public enum HorizonBiomeBlender: Sendable {
    public static func sample(xFrac: Float, zones: [HorizonBiomeBlendZone]) -> HorizonBiomeBlendSample {
        precondition(!zones.isEmpty, "Zones must not be empty")
        if zones.count == 1 {
            return HorizonBiomeBlendSample(
                weights: [1.0], effectiveDensity: zones[0].place.effectiveDensity, dominantIndex: 0)
        }
        let x = min(1.0, max(0.0, xFrac))
        let sorted = zones.enumerated().sorted { $0.element.xFrac < $1.element.xFrac }
        var raw = [Float](repeating: 0.0, count: zones.count)
        let first = sorted[0]
        let last = sorted[sorted.count - 1]
        if x <= first.element.xFrac {
            raw[first.offset] = 1.0
        } else if x >= last.element.xFrac {
            raw[last.offset] = 1.0
        } else {
            var pos = 0
            for i in 0..<(sorted.count - 1) where sorted[i].element.xFrac <= x { pos = i }
            let a = sorted[pos]
            let b = sorted[pos + 1]
            let span = max(0.0001, b.element.xFrac - a.element.xFrac)
            let u = min(1.0, max(0.0, (x - a.element.xFrac) / span))
            let ease = (1.0 - cos(u * .pi)) * 0.5
            raw[a.offset] = 1.0 - ease
            raw[b.offset] = ease
        }
        let sum = raw.reduce(0, +)
        let norm = raw.map { sum > 0 ? $0 / sum : 0 }
        var domIdx = 0
        var density: Float = 0
        for i in 0..<zones.count {
            if norm[i] > norm[domIdx] { domIdx = i }
            density += norm[i] * zones[i].place.effectiveDensity
        }
        return HorizonBiomeBlendSample(weights: norm, effectiveDensity: density, dominantIndex: domIdx)
    }
}
