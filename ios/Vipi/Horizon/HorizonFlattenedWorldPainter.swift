import CoreGraphics
import SwiftUI
import VipiCore

/// Ground/terrain material archetype replacing uniform brick grids with organic biome grounds.
enum HorizonTerrainStyle: String, Sendable, CaseIterable {
    case rainBoulevard
    case irregularCobbles
    case flagstoneTreeWalk
    case alpineMeadowStream
    case desertSandOasis
    case tobiIshiGarden
    case timberPierWater
    case countryDirtMedian
    case bambooLotusTerrace
}

/// Pure SwiftUI `GraphicsContext` painter for the **Horizon v5.1 Seamless Flattened World**.
/// All helpers are `nonisolated static func` for strict Swift 6 `Canvas` concurrency compliance.
enum HorizonFlattenedWorldPainter {
    nonisolated static func terrainStyle(for surface: String) -> HorizonTerrainStyle {
        switch surface {
        case "granite_avenue": return .rainBoulevard
        case "brick_cobble", "cast_iron_cobble": return .irregularCobbles
        case "brownstone_sidewalk", "neighborhood_sidewalk": return .flagstoneTreeWalk
        case "gravel_trail": return .alpineMeadowStream
        case "packed_earth_oasis": return .desertSandOasis
        case "fan_cobble": return .tobiIshiGarden
        case "timber_boardwalk": return .timberPierWater
        case "dirt_lane": return .countryDirtMedian
        case "bamboo_boardwalk": return .bambooLotusTerrace
        default: return .flagstoneTreeWalk
        }
    }

    nonisolated static func drawBlendedSkyColumns(
        zones: [HorizonBiomeBlendZone],
        utcMinutes: Int,
        columnWidth: CGFloat = 8,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        guard !zones.isEmpty else { return }
        let stops = zones.map {
            HorizonTimezoneStop(xFrac: $0.xFrac, utcOffsetMinutes: $0.utcOffsetMinutes, cityLabel: $0.place.name)
        }
        var x: CGFloat = 0
        while x < size.width {
            let frac = Float(min(1, max(0, (x + columnWidth * 0.5) / max(1, size.width))))
            let s = HorizonTimezonePanorama.sampleSkyColumn(xFrac: frac, utcMinutes: utcMinutes, stops: stops)
            context.fill(
                Path(CGRect(x: x, y: 0, width: columnWidth + 1, height: size.height)),
                with: .linearGradient(
                    Gradient(stops: [
                        .init(color: argb(s.zenithArgb), location: 0.0),
                        .init(color: argb(s.midArgb), location: 0.5),
                        .init(color: argb(s.horizonArgb), location: 1.0)
                    ]),
                    startPoint: CGPoint(x: x, y: 0),
                    endPoint: CGPoint(x: x, y: size.height)
                )
            )
            x += columnWidth
        }
    }

    nonisolated static func drawBlendedGroundPlane(
        zones: [HorizonBiomeBlendZone],
        groundY: CGFloat,
        columnWidth: CGFloat = 10,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        guard !zones.isEmpty else { return }
        var x: CGFloat = 0
        let h = max(1, size.height - groundY)
        while x < size.width {
            let frac = Float(min(1, max(0, (x + columnWidth * 0.5) / max(1, size.width))))
            let sample = HorizonBiomeBlender.sample(xFrac: frac, zones: zones)
            var r: Double = 0
            var g: Double = 0
            var b: Double = 0
            for i in 0..<zones.count {
                let w = Double(sample.weights[i])
                let rgb = surfaceRgb(zones[i].place.foregroundSurface)
                r += rgb.0 * w
                g += rgb.1 * w
                b += rgb.2 * w
            }
            context.fill(
                Path(CGRect(x: x, y: groundY, width: columnWidth + 1, height: h)),
                with: .color(Color(.sRGB, red: r, green: g, blue: b, opacity: 1.0))
            )
            x += columnWidth
        }
        var lip = Path()
        lip.move(to: CGPoint(x: 0, y: groundY))
        lip.addCurve(
            to: CGPoint(x: size.width, y: groundY),
            control1: CGPoint(x: size.width * 0.30, y: groundY - 2),
            control2: CGPoint(x: size.width * 0.70, y: groundY + 2)
        )
        lip.addLine(to: CGPoint(x: size.width, y: groundY + 4))
        lip.addLine(to: CGPoint(x: 0, y: groundY + 4))
        lip.closeSubpath()
        context.fill(lip, with: .color(Color(.sRGB, red: 1.0, green: 0.96, blue: 0.89, opacity: 0.22)))
    }

    nonisolated static func featheredZoneAlpha(xFrac: Float, zoneCenter: Float, halfSpan: Float) -> Float {
        let dist = abs(xFrac - zoneCenter)
        if dist >= halfSpan { return 0 }
        return min(1, max(0, (1 + cos((dist / max(0.001, halfSpan)) * .pi)) * 0.5))
    }

    nonisolated static func surfaceRgb(_ surface: String) -> (Double, Double, Double) {
        let hex: Int
        switch surface {
        case "granite_avenue": hex = 0x2B283B
        case "brick_cobble", "cast_iron_cobble": hex = 0x8C6B5E
        case "brownstone_sidewalk": hex = 0xBDA995
        case "timber_boardwalk": hex = 0x3E7892
        case "packed_earth_oasis": hex = 0xD6A070
        case "gravel_trail": hex = 0x6B845E
        case "dirt_lane": hex = 0x7D925A
        case "bamboo_boardwalk": hex = 0x24463A
        case "fan_cobble": hex = 0x9C988E
        default: hex = 0xC2B6A8
        }
        return (
            Double((hex >> 16) & 0xFF) / 255.0,
            Double((hex >> 8) & 0xFF) / 255.0,
            Double(hex & 0xFF) / 255.0
        )
    }

    nonisolated static func terrainWireName(for style: HorizonTerrainStyle) -> String {
        switch style {
        case .rainBoulevard: return "rain_boulevard"
        case .irregularCobbles: return "irregular_cobbles"
        case .flagstoneTreeWalk: return "flagstone_tree_walk"
        case .alpineMeadowStream: return "alpine_meadow_stream"
        case .desertSandOasis: return "desert_sand_oasis"
        case .tobiIshiGarden: return "tobi_ishi_garden"
        case .timberPierWater: return "timber_pier_water"
        case .countryDirtMedian: return "country_dirt_median"
        case .bambooLotusTerrace: return "bamboo_lotus_terrace"
        }
    }

    nonisolated static func drawConnector(
        _ resolved: HorizonResolvedConnector,
        seamX: CGFloat,
        groundY: CGFloat,
        targetWidth: CGFloat,
        nightGlow: CGFloat = 0,
        opacity: CGFloat = 1,
        in context: inout GraphicsContext
    ) {
        let conn = resolved.connector
        let vbW = max(1, CGFloat(conn.viewBoxW))
        let scale = targetWidth / vbW
        let alphaScale = min(max(opacity, 0), 1)
        guard alphaScale > 0.005 else { return }

        var ctx = context
        ctx.translateBy(x: seamX, y: groundY - CGFloat(conn.groundY) * scale)
        ctx.scaleBy(x: resolved.mirrored ? -scale : scale, y: scale)
        ctx.translateBy(x: -vbW * 0.5, y: 0)

        for prim in conn.primitives {
            HorizonBuildingPackPainter.drawPrimitive(prim, alphaScale: alphaScale, in: &ctx)
        }
        let glow = min(max(nightGlow, 0), 1)
        if glow > 0.01 && !conn.litPrimitives.isEmpty {
            let litAlpha = alphaScale * glow
            for prim in conn.litPrimitives {
                HorizonBuildingPackPainter.drawPrimitive(prim, alphaScale: litAlpha, in: &ctx)
            }
        }
    }

    nonisolated static func drawPlaceScene(
        _ scene: HorizonPlaceScene,
        layerOrder: [String] = HorizonPlaceScenePackCodec.placeScenesV1.layerOrder,
        nightGlow: CGFloat = 0,
        opacity: CGFloat = 1,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let alphaScale = min(max(opacity, 0), 1)
        guard alphaScale > 0.005 else { return }
        var ctx = context
        ctx.scaleBy(x: size.width / max(1, CGFloat(scene.viewBoxW)), y: size.height / max(1, CGFloat(scene.viewBoxH)))
        let glow = min(max(nightGlow, 0), 1)
        for layer in layerOrder {
            let la = layer == "lit_night" ? alphaScale * glow : alphaScale
            guard la > 0.005 else { continue }
            for prim in scene.layerPrimitives(layer) {
                HorizonBuildingPackPainter.drawPrimitive(prim, alphaScale: la, in: &ctx)
            }
        }
    }

    nonisolated private static func argb(_ v: UInt32) -> Color {
        Color(
            .sRGB,
            red: Double((v >> 16) & 0xFF) / 255.0,
            green: Double((v >> 8) & 0xFF) / 255.0,
            blue: Double(v & 0xFF) / 255.0,
            opacity: Double((v >> 24) & 0xFF) / 255.0
        )
    }
}
