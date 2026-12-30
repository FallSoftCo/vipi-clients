import CryptoKit
import Foundation

public enum HorizonBuildingCategory: String, Sendable, CaseIterable {
    case common
    case regional
    case landmark
    case civic
    case sacred
    case workplace
    case home
}

public enum HorizonStreetscapeDensity: String, Sendable, CaseIterable {
    case rural
    case suburban
    case urban
}

public struct HorizonBiomeProfile: Equatable, Sendable {
    public let defaultDensity: HorizonStreetscapeDensity
    public let minStructures: Int
    public let maxStructures: Int
    public let depthLayers: Int
    public let elevationJitterPt: Float
    public let hasWaterfront: Bool
    public let spacingScale: Float
}

public enum HorizonWorldBiome: String, Sendable, CaseIterable {
    case alpineMountain = "alpine_mountain"
    case coastalHarbor = "coastal_harbor"
    case desertOasis = "desert_oasis"
    case ruralCountryside = "rural_countryside"
    case suburbanNeighborhood = "suburban_neighborhood"
    case historicOldTown = "historic_old_town"
    case denseMetropolis = "dense_metropolis"
    case tropicalRainforestVillage = "tropical_rainforest_village"

    public var profile: HorizonBiomeProfile {
        switch self {
        case .alpineMountain:
            return HorizonBiomeProfile(
                defaultDensity: .rural, minStructures: 2, maxStructures: 3, depthLayers: 2,
                elevationJitterPt: 16, hasWaterfront: true, spacingScale: 1.35
            )
        case .coastalHarbor:
            return HorizonBiomeProfile(
                defaultDensity: .suburban, minStructures: 3, maxStructures: 4, depthLayers: 1,
                elevationJitterPt: 0, hasWaterfront: true, spacingScale: 1.05
            )
        case .desertOasis:
            return HorizonBiomeProfile(
                defaultDensity: .rural, minStructures: 3, maxStructures: 4, depthLayers: 1,
                elevationJitterPt: 4, hasWaterfront: true, spacingScale: 1.18
            )
        case .ruralCountryside:
            return HorizonBiomeProfile(
                defaultDensity: .rural, minStructures: 2, maxStructures: 2, depthLayers: 1,
                elevationJitterPt: 6, hasWaterfront: false, spacingScale: 1.55
            )
        case .suburbanNeighborhood:
            return HorizonBiomeProfile(
                defaultDensity: .suburban, minStructures: 4, maxStructures: 4, depthLayers: 1,
                elevationJitterPt: 2, hasWaterfront: false, spacingScale: 1.05
            )
        case .historicOldTown:
            return HorizonBiomeProfile(
                defaultDensity: .urban, minStructures: 5, maxStructures: 6, depthLayers: 1,
                elevationJitterPt: 3, hasWaterfront: false, spacingScale: 0.72
            )
        case .denseMetropolis:
            return HorizonBiomeProfile(
                defaultDensity: .urban, minStructures: 6, maxStructures: 8, depthLayers: 2,
                elevationJitterPt: 0, hasWaterfront: false, spacingScale: 0.62
            )
        case .tropicalRainforestVillage:
            return HorizonBiomeProfile(
                defaultDensity: .rural, minStructures: 3, maxStructures: 4, depthLayers: 2,
                elevationJitterPt: 8, hasWaterfront: true, spacingScale: 1.15
            )
        }
    }
}

public struct HorizonPackGradStop: Equatable, Sendable {
    public let offset: Float
    public let hex: String
    public let alpha: Float
}

public struct HorizonPackGradient: Equatable, Sendable {
    public let isRadial: Bool
    public let x0: Float
    public let y0: Float
    public let x1: Float
    public let y1: Float
    public let radius: Float
    public let stops: [HorizonPackGradStop]
}

public enum HorizonPackPrimitive: Equatable, Sendable {
    case rect(
        x: Float, y: Float, w: Float, h: Float, rx: Float, fillHex: String?, gradient: HorizonPackGradient?,
        alpha: Float)
    case ellipse(
        cx: Float, cy: Float, rx: Float, ry: Float, fillHex: String?, gradient: HorizonPackGradient?, alpha: Float)
    case path(d: String, fillHex: String?, gradient: HorizonPackGradient?, alpha: Float)
}

public struct HorizonPackBuilding: Equatable, Sendable {
    public let id: String
    public let name: String
    public let category: HorizonBuildingCategory
    public let biomes: Set<HorizonStreetscapeDensity>
    public let region: String
    public let placeType: String
    public let viewBoxW: Float
    public let viewBoxH: Float
    public let primitives: [HorizonPackPrimitive]
    public let litPrimitives: [HorizonPackPrimitive]
}

public struct HorizonBuildingPack: Equatable, Sendable {
    public let version: Int
    public let viewBoxW: Float
    public let viewBoxH: Float
    public let groundY: Float
    public let buildings: [HorizonPackBuilding]
    private let byIdMap: [String: HorizonPackBuilding]

    public init(version: Int, viewBoxW: Float, viewBoxH: Float, groundY: Float, buildings: [HorizonPackBuilding]) {
        self.version = version
        self.viewBoxW = viewBoxW
        self.viewBoxH = viewBoxH
        self.groundY = groundY
        self.buildings = buildings
        var map: [String: HorizonPackBuilding] = [:]
        for b in buildings { map[b.id] = b }
        self.byIdMap = map
    }

    public func byId(_ id: String) -> HorizonPackBuilding? { byIdMap[id] }
    public func byCategory(_ category: HorizonBuildingCategory) -> [HorizonPackBuilding] {
        buildings.filter { $0.category == category }
    }
    public func forBiome(_ biome: HorizonStreetscapeDensity) -> [HorizonPackBuilding] {
        buildings.filter { $0.biomes.contains(biome) }
    }
    public func forRegion(_ isoCode: String) -> [HorizonPackBuilding] {
        let up = isoCode.uppercased()
        return buildings.filter { $0.region.uppercased() == up || $0.region == "global" }
    }
}

public enum HorizonBuildingPackCodec: Sendable {
    public static let maxPackGzipBytes: Int = 262_144
    public static let packV1Sha256: String = "fe69fe6bb0cf00ae670237d70ddc1a1c9c3b18085a681348aaca2e82328743ef"

    public static let buildingsPackV1: HorizonBuildingPack = {
        guard
            let url = Bundle.module.url(forResource: "buildings-pack-v1.json", withExtension: "gz")
                ?? Bundle.module.url(forResource: "buildings-pack-v1", withExtension: "json.gz")
                ?? Bundle.module.url(forResource: "buildings-pack-v1", withExtension: "gz", subdirectory: nil),
            let gz = try? Data(contentsOf: url),
            gz.count <= maxPackGzipBytes,
            let raw = MirrorV3CatalogCodec.gunzip(gz),
            let json = String(data: raw, encoding: .utf8),
            let pack = decodePackJson(json, expectedSha256: packV1Sha256)
        else {
            preconditionFailure("Missing or tampered buildings-pack-v1.json.gz resource")
        }
        return pack
    }()

    public static func decodePackJson(_ rawJson: String, expectedSha256: String? = nil) -> HorizonBuildingPack? {
        let data = Data(rawJson.utf8)
        if let expectedSha256 {
            let digest = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
            if digest != expectedSha256 { return nil }
        }
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
            (root["format"] as? String) == "vipi-horizon-buildings-pack-v1",
            let version = root["version"] as? Int,
            let vbW = jFloat(root["viewBoxW"]),
            let vbH = jFloat(root["viewBoxH"]),
            let groundY = jFloat(root["groundY"]),
            let arr = root["buildings"] as? [[String: Any]]
        else { return nil }
        var parsed: [HorizonPackBuilding] = []
        parsed.reserveCapacity(arr.count)
        for item in arr {
            guard let b = decodeBuilding(item) else { return nil }
            parsed.append(b)
        }
        return HorizonBuildingPack(version: version, viewBoxW: vbW, viewBoxH: vbH, groundY: groundY, buildings: parsed)
    }

    private static func decodeBuilding(_ m: [String: Any]) -> HorizonPackBuilding? {
        guard let id = m["id"] as? String,
            let name = m["name"] as? String,
            let catRaw = m["category"] as? String,
            let cat = HorizonBuildingCategory(rawValue: catRaw),
            let biomeArr = m["biomes"] as? [String],
            let primsArr = m["primitives"] as? [[String: Any]]
        else { return nil }
        let biomes = Set(biomeArr.compactMap(HorizonStreetscapeDensity.init(rawValue:)))
        guard !biomes.isEmpty, let prims = decodePrimitives(primsArr) else { return nil }
        let litArr = (m["litPrimitives"] as? [[String: Any]]) ?? []
        let litPrims = decodePrimitives(litArr) ?? []
        return HorizonPackBuilding(
            id: id,
            name: name,
            category: cat,
            biomes: biomes,
            region: (m["region"] as? String) ?? "global",
            placeType: (m["placeType"] as? String) ?? "home",
            viewBoxW: jFloat(m["viewBoxW"]) ?? 200,
            viewBoxH: jFloat(m["viewBoxH"]) ?? 180,
            primitives: prims,
            litPrimitives: litPrims
        )
    }

    static func decodePrimitives(_ arr: [[String: Any]]) -> [HorizonPackPrimitive]? {
        var out: [HorizonPackPrimitive] = []
        out.reserveCapacity(arr.count)
        for m in arr {
            guard let t = m["t"] as? String else { return nil }
            let fill = m["f"] as? String
            let grad = (m["g"] as? [String: Any]).flatMap(decodeGradient)
            let alpha = jFloat(m["a"]) ?? 1.0
            switch t {
            case "r":
                guard let x = jFloat(m["x"]), let y = jFloat(m["y"]), let w = jFloat(m["w"]), let h = jFloat(m["h"])
                else {
                    return nil
                }
                out.append(
                    .rect(x: x, y: y, w: w, h: h, rx: jFloat(m["rx"]) ?? 0, fillHex: fill, gradient: grad, alpha: alpha)
                )
            case "e":
                guard let cx = jFloat(m["cx"]), let cy = jFloat(m["cy"]), let rx = jFloat(m["rx"]),
                    let ry = jFloat(m["ry"])
                else { return nil }
                out.append(.ellipse(cx: cx, cy: cy, rx: rx, ry: ry, fillHex: fill, gradient: grad, alpha: alpha))
            case "p":
                guard let d = m["d"] as? String else { return nil }
                out.append(.path(d: d, fillHex: fill, gradient: grad, alpha: alpha))
            default:
                return nil
            }
        }
        return out
    }

    private static func decodeGradient(_ m: [String: Any]) -> HorizonPackGradient? {
        guard let k = m["k"] as? String, let sArr = m["s"] as? [[Any]] else { return nil }
        var stops: [HorizonPackGradStop] = []
        for st in sArr where st.count >= 3 {
            guard let off = jFloat(st[0]), let hex = st[1] as? String, let al = jFloat(st[2]) else { continue }
            stops.append(HorizonPackGradStop(offset: off, hex: hex, alpha: al))
        }
        guard stops.count >= 2 else { return nil }
        return HorizonPackGradient(
            isRadial: k == "rad",
            x0: jFloat(m["x0"]) ?? 0,
            y0: jFloat(m["y0"]) ?? 0,
            x1: jFloat(m["x1"]) ?? 0,
            y1: jFloat(m["y1"]) ?? 0,
            radius: jFloat(m["r"]) ?? 1,
            stops: stops
        )
    }

    static func jFloat(_ any: Any?) -> Float? {
        if let n = any as? NSNumber { return n.floatValue }
        if let d = any as? Double { return Float(d) }
        if let i = any as? Int { return Float(i) }
        return nil
    }
}

public struct HorizonTimezoneStop: Equatable, Sendable {
    public let xFrac: Float
    public let utcOffsetMinutes: Int
    public let cityLabel: String

    public init(xFrac: Float, utcOffsetMinutes: Int, cityLabel: String) {
        self.xFrac = xFrac
        self.utcOffsetMinutes = utcOffsetMinutes
        self.cityLabel = cityLabel
    }
}

public struct HorizonSkyColumnSample: Equatable, Sendable {
    public let zenithArgb: UInt32
    public let midArgb: UInt32
    public let horizonArgb: UInt32
    public let nightGlow: Float
    public let sunElevation: Float
    public let localMinuteOfDay: Int
}

public enum HorizonTimezonePanorama: Sendable {
    public static func localMinuteOfDay(utcMinutes: Int, utcOffsetMinutes: Int) -> Int {
        let mod = (utcMinutes + utcOffsetMinutes) % 1440
        return mod < 0 ? mod + 1440 : mod
    }

    public static func localNightGlowFactor(localMinuteOfDay: Int) -> Float {
        let h = Float(Self.localMinuteOfDay(utcMinutes: localMinuteOfDay, utcOffsetMinutes: 0)) / 60.0
        if h >= 8.0 && h <= 16.5 { return 0.0 }
        if h > 16.5 && h < 20.5 { return (h - 16.5) / 4.0 }
        if h > 4.5 && h < 8.0 { return 1.0 - (h - 4.5) / 3.5 }
        return 1.0
    }

    public static func sunElevation(localMinuteOfDay: Int) -> Float {
        let h = Float(Self.localMinuteOfDay(utcMinutes: localMinuteOfDay, utcOffsetMinutes: 0)) / 60.0
        return min(1.0, max(-1.0, -cos((h / 24.0) * 2.0 * .pi)))
    }

    public static func sampleSkyColumn(
        xFrac: Float,
        utcMinutes: Int,
        stops: [HorizonTimezoneStop]
    ) -> HorizonSkyColumnSample {
        precondition(!stops.isEmpty, "Timezone stops must not be empty")
        let sorted = stops.sorted { $0.xFrac < $1.xFrac }
        let x = min(1.0, max(0.0, xFrac))
        let (s0, s1, t): (HorizonTimezoneStop, HorizonTimezoneStop, Float)
        if sorted.count == 1 || x <= sorted[0].xFrac {
            (s0, s1, t) = (sorted[0], sorted[0], 0.0)
        } else if x >= sorted[sorted.count - 1].xFrac {
            let last = sorted[sorted.count - 1]
            (s0, s1, t) = (last, last, 0.0)
        } else {
            var idx = 0
            for i in 0..<(sorted.count - 1) where sorted[i].xFrac <= x { idx = i }
            let a = sorted[idx]
            let b = sorted[idx + 1]
            let raw = min(1.0, max(0.0, (x - a.xFrac) / max(0.0001, b.xFrac - a.xFrac)))
            let eased = (1.0 - cos(raw * .pi)) * 0.5
            (s0, s1, t) = (a, b, eased)
        }
        let m0 = localMinuteOfDay(utcMinutes: utcMinutes, utcOffsetMinutes: s0.utcOffsetMinutes)
        let m1 = localMinuteOfDay(utcMinutes: utcMinutes, utcOffsetMinutes: s1.utcOffsetMinutes)
        let c0 = paletteForLocalMinute(m0)
        let c1 = paletteForLocalMinute(m1)
        let g0 = localNightGlowFactor(localMinuteOfDay: m0)
        let g1 = localNightGlowFactor(localMinuteOfDay: m1)
        let e0 = sunElevation(localMinuteOfDay: m0)
        let e1 = sunElevation(localMinuteOfDay: m1)
        return HorizonSkyColumnSample(
            zenithArgb: lerpArgb(c0.0, c1.0, t),
            midArgb: lerpArgb(c0.1, c1.1, t),
            horizonArgb: lerpArgb(c0.2, c1.2, t),
            nightGlow: g0 + (g1 - g0) * t,
            sunElevation: e0 + (e1 - e0) * t,
            localMinuteOfDay: t < 0.5 ? m0 : m1
        )
    }

    /// Periodic 360° circular sky column sampler for wrapped multi-city panoramas: wraps `xFrac`
    /// modulo `1.0` and cosine-blends across the `last -> first` wrap boundary so `t = 0.0` and
    /// `t = 1.0` match identically with zero vertical seam.
    public static func sampleCyclicSkyColumn(
        xFrac: Float,
        utcMinutes: Int,
        stops: [HorizonTimezoneStop]
    ) -> HorizonSkyColumnSample {
        precondition(!stops.isEmpty, "Timezone stops must not be empty")
        let rawSorted = stops.sorted { $0.xFrac < $1.xFrac }
        let ring: [HorizonTimezoneStop]
        if rawSorted.count >= 2,
            let first = rawSorted.first,
            let last = rawSorted.last,
            first.xFrac <= 0.001,
            last.xFrac >= 0.999,
            last.utcOffsetMinutes == first.utcOffsetMinutes
        {
            ring = Array(rawSorted.dropLast())
        } else if rawSorted.count >= 2,
            let first = rawSorted.first,
            let last = rawSorted.last,
            first.xFrac <= 0.001,
            last.xFrac >= 0.999
        {
            ring = rawSorted.enumerated().map { idx, s in
                HorizonTimezoneStop(
                    xFrac: Float(idx) / Float(rawSorted.count),
                    utcOffsetMinutes: s.utcOffsetMinutes,
                    cityLabel: s.cityLabel
                )
            }
        } else {
            ring =
                rawSorted.map { s in
                    let wx =
                        s.xFrac.isFinite
                        ? (s.xFrac.truncatingRemainder(dividingBy: 1.0) + 1.0)
                            .truncatingRemainder(dividingBy: 1.0)
                        : 0.0
                    return HorizonTimezoneStop(
                        xFrac: wx,
                        utcOffsetMinutes: s.utcOffsetMinutes,
                        cityLabel: s.cityLabel
                    )
                }.sorted { $0.xFrac < $1.xFrac }
        }
        let x =
            xFrac.isFinite
            ? (xFrac.truncatingRemainder(dividingBy: 1.0) + 1.0)
                .truncatingRemainder(dividingBy: 1.0)
            : 0.0
        let (s0, s1, t): (HorizonTimezoneStop, HorizonTimezoneStop, Float)
        if ring.count == 1 {
            (s0, s1, t) = (ring[0], ring[0], 0.0)
        } else if x < ring[0].xFrac {
            let a = ring[ring.count - 1]
            let b = ring[0]
            let span = max(0.0001, b.xFrac + 1.0 - a.xFrac)
            let raw = min(1.0, max(0.0, (x + 1.0 - a.xFrac) / span))
            (s0, s1, t) = (a, b, (1.0 - cos(raw * .pi)) * 0.5)
        } else if x >= ring[ring.count - 1].xFrac {
            let a = ring[ring.count - 1]
            let b = ring[0]
            let span = max(0.0001, b.xFrac + 1.0 - a.xFrac)
            let raw = min(1.0, max(0.0, (x - a.xFrac) / span))
            (s0, s1, t) = (a, b, (1.0 - cos(raw * .pi)) * 0.5)
        } else {
            var idx = 0
            for i in 0..<(ring.count - 1) where ring[i].xFrac <= x { idx = i }
            let a = ring[idx]
            let b = ring[idx + 1]
            let span = max(0.0001, b.xFrac - a.xFrac)
            let raw = min(1.0, max(0.0, (x - a.xFrac) / span))
            (s0, s1, t) = (a, b, (1.0 - cos(raw * .pi)) * 0.5)
        }
        let m0 = localMinuteOfDay(utcMinutes: utcMinutes, utcOffsetMinutes: s0.utcOffsetMinutes)
        let m1 = localMinuteOfDay(utcMinutes: utcMinutes, utcOffsetMinutes: s1.utcOffsetMinutes)
        let c0 = paletteForLocalMinute(m0)
        let c1 = paletteForLocalMinute(m1)
        let g0 = localNightGlowFactor(localMinuteOfDay: m0)
        let g1 = localNightGlowFactor(localMinuteOfDay: m1)
        let e0 = sunElevation(localMinuteOfDay: m0)
        let e1 = sunElevation(localMinuteOfDay: m1)
        return HorizonSkyColumnSample(
            zenithArgb: lerpArgb(c0.0, c1.0, t),
            midArgb: lerpArgb(c0.1, c1.1, t),
            horizonArgb: lerpArgb(c0.2, c1.2, t),
            nightGlow: g0 + (g1 - g0) * t,
            sunElevation: e0 + (e1 - e0) * t,
            localMinuteOfDay: t < 0.5 ? m0 : m1
        )
    }

    private static func paletteForLocalMinute(_ minOfDay: Int) -> (UInt32, UInt32, UInt32) {
        let h = Float(localMinuteOfDay(utcMinutes: minOfDay, utcOffsetMinutes: 0)) / 60.0
        if h < 4.5 || h >= 21.0 { return (0xFF1A_1730, 0xFF2E_2646, 0xFF56_4462) }
        if h < 7.5 {
            let u = (h - 4.5) / 3.0
            return (
                lerpArgb(0xFF1A_1730, 0xFF6B_6A94, u), lerpArgb(0xFF2E_2646, 0xFFD9_98A0, u),
                lerpArgb(0xFF56_4462, 0xFFF8_D0B4, u)
            )
        }
        if h < 16.0 {
            let u = min(1.0, ((h - 7.5) / 8.5) * 2.0)
            return (
                lerpArgb(0xFF6B_6A94, 0xFF6C_A4C8, u), lerpArgb(0xFFD9_98A0, 0xFFAA_D2E2, u),
                lerpArgb(0xFFF8_D0B4, 0xFFEF_ECE0, u)
            )
        }
        if h < 19.5 {
            let u = (h - 16.0) / 3.5
            return (
                lerpArgb(0xFF6C_A4C8, 0xFF8C_6B82, u), lerpArgb(0xFFAA_D2E2, 0xFFE4_9272, u),
                lerpArgb(0xFFEF_ECE0, 0xFFFA_D8A4, u)
            )
        }
        let u = (h - 19.5) / 1.5
        return (
            lerpArgb(0xFF8C_6B82, 0xFF1A_1730, u), lerpArgb(0xFFE4_9272, 0xFF2E_2646, u),
            lerpArgb(0xFFFA_D8A4, 0xFF56_4462, u)
        )
    }

    public static func lerpArgb(_ c0: UInt32, _ c1: UInt32, _ t: Float) -> UInt32 {
        let u = min(1.0, max(0.0, t))
        func ch(_ shift: UInt32) -> UInt32 {
            let a = Float((c0 >> shift) & 0xFF)
            let b = Float((c1 >> shift) & 0xFF)
            return UInt32(min(255, max(0, Int((a + (b - a) * u).rounded()))))
        }
        return (ch(24) << 24) | (ch(16) << 16) | (ch(8) << 8) | ch(0)
    }
}
