import CoreGraphics
import SwiftUI
import VipiCore

/// Pure SwiftUI `GraphicsContext` painter for the **Horizon v5.0 Seamless Flattened World**.
/// All helpers are `nonisolated static func` for strict Swift 6 `Canvas` concurrency compliance.
enum HorizonFlattenedWorldPainter {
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
    }

    nonisolated static func featheredZoneAlpha(xFrac: Float, zoneCenter: Float, halfSpan: Float) -> Float {
        let dist = abs(xFrac - zoneCenter)
        if dist >= halfSpan { return 0 }
        return min(1, max(0, (1 + cos((dist / max(0.001, halfSpan)) * .pi)) * 0.5))
    }

    nonisolated static func surfaceRgb(_ surface: String) -> (Double, Double, Double) {
        let hex: Int
        switch surface {
        case "granite_avenue": hex = 0x3E3B4E
        case "brick_cobble": hex = 0x9C7868
        case "brownstone_sidewalk": hex = 0xBBA896
        case "timber_boardwalk": hex = 0x9B7652
        case "packed_earth_oasis": hex = 0xD2A074
        case "gravel_trail": hex = 0x968C7E
        case "dirt_lane": hex = 0xC6AE82
        case "bamboo_boardwalk": hex = 0x7D6242
        case "fan_cobble": hex = 0xB8A698
        default: hex = 0xC8BCB0
        }
        return (
            Double((hex >> 16) & 0xFF) / 255.0,
            Double((hex >> 8) & 0xFF) / 255.0,
            Double(hex & 0xFF) / 255.0
        )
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
