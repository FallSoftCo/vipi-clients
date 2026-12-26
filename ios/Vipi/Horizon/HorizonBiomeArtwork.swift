import CoreGraphics
import SwiftUI
import VipiCore

/// Pure SwiftUI `GraphicsContext` terrain & multi-plane parallax background painters for all 8
/// `HorizonWorldBiome` classes. All helpers are `nonisolated static func` for strict Swift 6
/// `Canvas` concurrency compliance.
enum HorizonBiomeArtwork {
    nonisolated static func drawBackdrop(
        _ biome: HorizonWorldBiome,
        groundY: CGFloat,
        isNight: Bool,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        switch biome {
        case .alpineMountain: drawAlpineBackdrop(groundY: groundY, isNight: isNight, in: &context, size: size)
        case .coastalHarbor: drawCoastalBackdrop(groundY: groundY, isNight: isNight, in: &context, size: size)
        case .desertOasis: drawDesertBackdrop(groundY: groundY, isNight: isNight, in: &context, size: size)
        case .ruralCountryside: drawFarmlandBackdrop(groundY: groundY, isNight: isNight, in: &context, size: size)
        case .suburbanNeighborhood: drawSuburbanBackdrop(groundY: groundY, isNight: isNight, in: &context, size: size)
        case .historicOldTown: drawOldTownBackdrop(groundY: groundY, isNight: isNight, in: &context, size: size)
        case .denseMetropolis: drawMetropolisBackdrop(groundY: groundY, isNight: isNight, in: &context, size: size)
        case .tropicalRainforestVillage:
            drawRainforestBackdrop(groundY: groundY, isNight: isNight, in: &context, size: size)
        }
    }

    nonisolated static func drawGroundPlane(
        _ biome: HorizonWorldBiome,
        groundY: CGFloat,
        curbY: CGFloat,
        isNight: Bool,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let h = max(curbY - groundY, 10)
        switch biome {
        case .alpineMountain:
            context.fill(
                Path(CGRect(x: 0, y: groundY, width: size.width, height: h)),
                with: .color(col(isNight ? 0x2E3842 : 0x9E9282)))
            context.fill(
                Path(CGRect(x: size.width * 0.44, y: groundY + 2, width: size.width * 0.14, height: h)),
                with: .color(col(isNight ? 0x285872 : 0x5FA2B8)))
        case .coastalHarbor:
            context.fill(
                Path(CGRect(x: 0, y: groundY + h * 0.56, width: size.width, height: size.height - groundY)),
                with: .color(col(isNight ? 0x1F384C : 0x3E7E96)))
            context.fill(
                Path(CGRect(x: 0, y: groundY, width: size.width, height: h * 0.58)),
                with: .color(col(isNight ? 0x3E302C : 0xAD845C)))
        case .desertOasis:
            context.fill(
                Path(CGRect(x: 0, y: groundY, width: size.width, height: h)),
                with: .color(col(isNight ? 0x4C3434 : 0xD6A478)))
            context.fill(
                Path(
                    ellipseIn: CGRect(
                        x: size.width * 0.34, y: groundY + h * 0.25, width: size.width * 0.32, height: h * 0.64)),
                with: .color(col(isNight ? 0x285A64 : 0x4CA4A6)))
        case .ruralCountryside:
            context.fill(
                Path(CGRect(x: 0, y: groundY, width: size.width, height: h)),
                with: .color(col(isNight ? 0x3A3432 : 0xCBB288)))
        case .suburbanNeighborhood:
            context.fill(
                Path(CGRect(x: 0, y: groundY, width: size.width, height: h)),
                with: .color(col(isNight ? 0x3B3646 : 0xD8D0C2)))
        case .historicOldTown:
            context.fill(
                Path(CGRect(x: 0, y: groundY, width: size.width, height: h)),
                with: .color(col(isNight ? 0x352F42 : 0xC2B2A2)))
        case .denseMetropolis:
            context.fill(
                Path(CGRect(x: 0, y: groundY, width: size.width, height: h)),
                with: .color(col(isNight ? 0x222030 : 0x7D8392)))
            context.fill(
                Path(CGRect(x: 0, y: groundY + h * 0.60, width: size.width, height: 2)),
                with: .color(col(0xD6DEEA, alpha: isNight ? 0.35 : 0.50)))
        case .tropicalRainforestVillage:
            context.fill(
                Path(CGRect(x: 0, y: groundY, width: size.width, height: h)),
                with: .color(col(isNight ? 0x1A3028 : 0x3E684A)))
            context.fill(
                Path(CGRect(x: 0, y: groundY, width: size.width, height: h * 0.48)),
                with: .color(col(isNight ? 0x423228 : 0x8C6644)))
        }
    }

    nonisolated private static func drawAlpineBackdrop(
        groundY: CGFloat, isNight: Bool, in context: inout GraphicsContext, size: CGSize
    ) {
        var far = Path()
        far.move(to: CGPoint(x: 0, y: groundY))
        far.addLine(to: CGPoint(x: size.width * 0.16, y: groundY - 125))
        far.addLine(to: CGPoint(x: size.width * 0.34, y: groundY - 40))
        far.addLine(to: CGPoint(x: size.width * 0.52, y: groundY - 150))
        far.addLine(to: CGPoint(x: size.width * 0.72, y: groundY - 46))
        far.addLine(to: CGPoint(x: size.width * 0.88, y: groundY - 134))
        far.addLine(to: CGPoint(x: size.width, y: groundY - 60))
        far.addLine(to: CGPoint(x: size.width, y: groundY))
        far.closeSubpath()
        context.fill(far, with: .color(col(isNight ? 0x2F3452 : 0x7B94B2)))
    }

    nonisolated private static func drawCoastalBackdrop(
        groundY: CGFloat, isNight: Bool, in context: inout GraphicsContext, size: CGSize
    ) {
        let seaTop = groundY - 46
        context.fill(
            Path(CGRect(x: 0, y: seaTop, width: size.width, height: 48)),
            with: .linearGradient(
                Gradient(colors: [
                    col(isNight ? 0x1D344E : 0x5694B2),
                    col(isNight ? 0x152438 : 0x3E7896)
                ]),
                startPoint: CGPoint(x: 0, y: seaTop),
                endPoint: CGPoint(x: 0, y: groundY)
            )
        )
    }

    nonisolated private static func drawDesertBackdrop(
        groundY: CGFloat, isNight: Bool, in context: inout GraphicsContext, size: CGSize
    ) {
        var mesa = Path()
        mesa.move(to: CGPoint(x: size.width * 0.08, y: groundY))
        mesa.addLine(to: CGPoint(x: size.width * 0.14, y: groundY - 68))
        mesa.addLine(to: CGPoint(x: size.width * 0.34, y: groundY - 68))
        mesa.addLine(to: CGPoint(x: size.width * 0.40, y: groundY))
        mesa.closeSubpath()
        context.fill(mesa, with: .color(col(isNight ? 0x4A2E3C : 0xC87D58)))
    }

    nonisolated private static func drawFarmlandBackdrop(
        groundY: CGFloat, isNight: Bool, in context: inout GraphicsContext, size: CGSize
    ) {
        var f1 = Path()
        f1.move(to: CGPoint(x: 0, y: groundY - 26))
        f1.addCurve(
            to: CGPoint(x: size.width, y: groundY - 44),
            control1: CGPoint(x: size.width * 0.28, y: groundY - 82),
            control2: CGPoint(x: size.width * 0.62, y: groundY - 12))
        f1.addLine(to: CGPoint(x: size.width, y: groundY))
        f1.addLine(to: CGPoint(x: 0, y: groundY))
        f1.closeSubpath()
        context.fill(f1, with: .color(col(isNight ? 0x2A3A36 : 0x94B072)))
    }

    nonisolated private static func drawSuburbanBackdrop(
        groundY: CGFloat, isNight: Bool, in context: inout GraphicsContext, size: CGSize
    ) {
        var hill = Path()
        hill.move(to: CGPoint(x: 0, y: groundY - 18))
        hill.addCurve(
            to: CGPoint(x: size.width, y: groundY - 36),
            control1: CGPoint(x: size.width * 0.32, y: groundY - 56),
            control2: CGPoint(x: size.width * 0.68, y: groundY - 8))
        hill.addLine(to: CGPoint(x: size.width, y: groundY))
        hill.addLine(to: CGPoint(x: 0, y: groundY))
        hill.closeSubpath()
        context.fill(hill, with: .color(col(isNight ? 0x2B3242 : 0x8AA882)))
    }

    nonisolated private static func drawOldTownBackdrop(
        groundY: CGFloat, isNight: Bool, in context: inout GraphicsContext, size: CGSize
    ) {
        let roof = col(isNight ? 0x342638 : 0xA86452, alpha: 0.58)
        var x: CGFloat = 0
        var i = 0
        while x < size.width {
            let w = CGFloat(44 + (i % 3) * 14)
            let h = CGFloat(48 + (i % 4) * 18)
            var gable = Path()
            gable.move(to: CGPoint(x: x, y: groundY))
            gable.addLine(to: CGPoint(x: x, y: groundY - h))
            gable.addLine(to: CGPoint(x: x + w * 0.5, y: groundY - h - 22))
            gable.addLine(to: CGPoint(x: x + w, y: groundY - h))
            gable.addLine(to: CGPoint(x: x + w, y: groundY))
            gable.closeSubpath()
            context.fill(gable, with: .color(roof))
            x += w * 0.85
            i += 1
        }
    }

    nonisolated private static func drawMetropolisBackdrop(
        groundY: CGFloat, isNight: Bool, in context: inout GraphicsContext, size: CGSize
    ) {
        let tower = col(isNight ? 0x1F1B34 : 0x6B7F98, alpha: 0.72)
        let count = 18
        let bw = size.width / CGFloat(count)
        for i in 0..<count {
            let bh = CGFloat(78 + ((i * 61) % 108))
            context.fill(
                Path(
                    roundedRect: CGRect(x: CGFloat(i) * bw, y: groundY - bh, width: bw + 2, height: bh), cornerRadius: 2
                ),
                with: .color(tower))
        }
    }

    nonisolated private static func drawRainforestBackdrop(
        groundY: CGFloat, isNight: Bool, in context: inout GraphicsContext, size: CGSize
    ) {
        var peak = Path()
        peak.move(to: CGPoint(x: 0, y: groundY))
        peak.addQuadCurve(
            to: CGPoint(x: size.width * 0.48, y: groundY - 30), control: CGPoint(x: size.width * 0.24, y: groundY - 128)
        )
        peak.addQuadCurve(
            to: CGPoint(x: size.width, y: groundY - 24), control: CGPoint(x: size.width * 0.72, y: groundY - 142))
        peak.addLine(to: CGPoint(x: size.width, y: groundY))
        peak.closeSubpath()
        context.fill(peak, with: .color(col(isNight ? 0x1D3A34 : 0x3F765C)))
    }

    nonisolated private static func col(_ rgb: Int, alpha: Double = 1.0) -> Color {
        Color(
            .sRGB,
            red: Double((rgb >> 16) & 0xFF) / 255.0,
            green: Double((rgb >> 8) & 0xFF) / 255.0,
            blue: Double(rgb & 0xFF) / 255.0,
            opacity: alpha
        )
    }
}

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

/// Curated 36×38 zero-stroke Mirror v3 character look for strolling Horizon promenade friends.
public struct PromenadeMirrorEnsemble: Equatable, Sendable {
    public let speciesId: String
    public let parts: [String: String]
}

/// Aspect-preserving camera framing & promenade ground band (`y ~ 0.78..0.88`) for a studio place scene.
public struct HorizonPlaceSceneViewport: Equatable, Sendable {
    public let scalePtPerUnit: CGFloat
    public let originXPt: CGFloat
    public let originYPt: CGFloat
    public let promenadeFootYPt: CGFloat
    public let promenadeFootFraction: CGFloat
    public let characterHeightPt: CGFloat
    public let sceneBottomYPt: CGFloat
}

extension HorizonFlattenedWorldPainter {
    nonisolated static let promenadeMirrorEnsembles: [PromenadeMirrorEnsemble] = [
        .init(
            speciesId: "red_fox",
            parts: [
                "glasses": "glasses_round", "outfit_outer": "trench_editorial",
                "scarf": "scarf_knit", "shoes": "sneakers_canvas"
            ]),
        .init(
            speciesId: "triceratops",
            parts: ["headwear": "bucket_hat", "outfit_outer": "quilted_vest", "prop_hand": "film_camera"]),
        .init(
            speciesId: "tuxedo_cat",
            parts: [
                "headwear": "beret_guava", "glasses": "cat_eye_glasses",
                "outfit_base": "breton_tee", "bottoms": "wide_trousers"
            ]),
        .init(
            speciesId: "barn_owl",
            parts: ["glasses": "glasses_round", "outfit_outer": "turtleneck_blazer", "prop_hand": "open_book"]),
        .init(
            speciesId: "shiba_inu",
            parts: [
                "outfit_base": "cozy_cardigan", "scarf": "scarf_knit",
                "bottoms": "jeans_cuffed", "prop_hand": "coffee_cup"
            ]),
        .init(
            speciesId: "corgi",
            parts: ["headwear": "beanie_knit", "outfit_base": "hoodie_cozy", "shoes": "chunky_sneakers"]),
        .init(speciesId: "red_panda", parts: ["outfit_outer": "kimono_haori", "prop_hand": "boba_tea"]),
        .init(
            speciesId: "alpaca",
            parts: ["headwear": "straw_sunhat", "outfit_outer": "serape_poncho", "prop_hand": "canvas_tote"]),
        .init(
            speciesId: "capybara",
            parts: ["glasses": "glasses_round", "outfit_base": "fisherman_cable_knit", "bottoms": "wide_trousers"]),
        .init(
            speciesId: "fennec_fox",
            parts: ["outfit_base": "linen_tunic", "outfit_outer": "crossbody_messenger", "shoes": "hiking_boots"]),
        .init(speciesId: "axolotl", parts: ["outfit_outer": "waxed_rain_slicker", "shoes": "rubber_wellies"]),
        .init(
            speciesId: "octopus",
            parts: ["headwear": "beret_guava", "glasses": "cat_eye_glasses", "scarf": "scarf_knit"])
    ]

    nonisolated static func promenadeEnsemble(forSlot slot: Int) -> PromenadeMirrorEnsemble {
        let count = promenadeMirrorEnsembles.count
        return promenadeMirrorEnsembles[((slot % count) + count) % count]
    }
}
