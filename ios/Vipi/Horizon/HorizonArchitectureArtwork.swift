import SwiftUI
import VipiCore

/// Pure material & craft metadata for each illustrated VipiTown structure archetype on iOS.
public struct HorizonStructureRecipe: Equatable, Sendable {
    public let structureId: HorizonStructureId
    public let windowPaneCount: Int
    public let hasAwningScallops: Bool
    public let hasChimneySmoke: Bool
    public let foliageClusterCount: Int
    public let hasGroundContactShadow: Bool
    public let hasLightSpill: Bool
    public let hasRoofTilesOrRidge: Bool
    public let dimmedSanctuaryGlowFactor: CGFloat
    public let wallTintArgb: UInt32
    public let roofTintArgb: UInt32
    public let trimAccentArgb: UInt32
    public let awningPrimaryArgb: UInt32
    public let foliageDeepArgb: UInt32
    public let foliageMidArgb: UInt32
    public let foliageLightArgb: UInt32
}

/// Deterministic watercolor pigment bloom anchoring wet-on-wet sky depth.
public struct HorizonWatercolorBloomSpec: Equatable, Sendable {
    public let centerXFrac: CGFloat
    public let centerYFrac: CGFloat
    public let radiusFrac: CGFloat
    public let colorArgb: UInt32
    public let alpha: CGFloat
}

/// Soft atmospheric cloud puff rendered in daylight, dawn, and golden hour skies.
public struct HorizonCloudSpec: Equatable, Sendable {
    public let centerXFrac: CGFloat
    public let centerYFrac: CGFloat
    public let widthFrac: CGFloat
    public let heightPt: CGFloat
    public let driftSpeed: CGFloat
    public let alpha: CGFloat
}

/// Delicate star/sparkle point rendered strictly in twilight and low-light dawn skies.
public struct HorizonStarSpec: Equatable, Sendable {
    public let xFrac: CGFloat
    public let yFrac: CGFloat
    public let radiusPt: CGFloat
    public let isFourPointSparkle: Bool
    public let phaseOffset: CGFloat
}

/// Single organic foliage puff inside a multi-tier dappled watercolor canopy.
public struct HorizonFoliagePuff: Equatable, Sendable {
    public let dxFrac: CGFloat
    public let dyFrac: CGFloat
    public let radiusFrac: CGFloat
    public let tier: Int
}

/// Small grass tuft or wildflower accent grounded on the foreground watercolor meadow.
public struct HorizonGrassTuftSpec: Equatable, Sendable {
    public let xFrac: CGFloat
    public let yOffsetFromRidgePt: CGFloat
    public let scale: CGFloat
    public let hasBlossom: Bool
    public let blossomArgb: UInt32
}

/// Complete pure atmospheric specification derived from sky phase & Sanctuary state.
public struct HorizonAtmosphereSpec: Equatable, Sendable {
    public let phase: HorizonSkyPhase
    public let blooms: [HorizonWatercolorBloomSpec]
    public let clouds: [HorizonCloudSpec]
    public let stars: [HorizonStarSpec]
    public let grassTufts: [HorizonGrassTuftSpec]
    public let rayCount: Int
    public let showSunRays: Bool
    public let showMoonSparkles: Bool
}

/// Pure low sight-line ground-level promenade framing metrics.
public struct PromenadeHorizonMetrics: Equatable, Sendable {
    public let groundYPt: CGFloat
    public let sidewalkTopYPt: CGFloat
    public let curbBottomYPt: CGFloat
    public let skyHeightFraction: CGFloat
    public let buildingScaleMultiplier: CGFloat
    public let characterHeightPt: CGFloat
    public let streetLampFracs: [CGFloat]
}

/// Stylized friend animal archetype strolling along the ground-level horizon promenade.
public enum PromenadeFriendArchetype: Int, CaseIterable, Equatable, Sendable {
    case fox = 0
    case bear = 1
    case cat = 2
    case owl = 3

    public static func fromSlot(_ slot: Int) -> PromenadeFriendArchetype {
        let count = allCases.count
        let idx = ((slot % count) + count) % count
        return allCases[idx]
    }
}

/// Deterministic strolling offset & stride posture for a friend walking on the town horizon.
public struct PromenadeWalkPose: Equatable, Sendable {
    public let xOffsetPt: CGFloat
    public let bobYPt: CGFloat
    public let stridePhase: CGFloat
    public let facingRight: Bool
}

/// Pure architectural craft catalog & painterly multi-pass SwiftUI `Canvas` renderer matching
/// Android `HorizonArchitectureArtwork.kt` across all 10 occupied-only VipiTown archetypes.
public enum HorizonArchitectureCatalog {
    public static let minParkCanopyPuffs = 6
    public static let awningScallopCount = 5
    public static let grassTuftCount = 14
    public static let restingPromenadeGroundFrac: CGFloat = 0.80
    public static let expandedPromenadeGroundFrac: CGFloat = 0.69

    public static func promenadeMetrics(
        canvasHeightPt: CGFloat,
        expandFraction: CGFloat
    ) -> PromenadeHorizonMetrics {
        let e = min(max(expandFraction, 0), 1)
        let groundFrac = HorizonSceneGeometry.lerpCGFloat(restingPromenadeGroundFrac, expandedPromenadeGroundFrac, e)
        let groundY = canvasHeightPt * groundFrac
        let sidewalkDepth = HorizonSceneGeometry.lerpCGFloat(10, 34, e)
        let charHeight = HorizonSceneGeometry.lerpCGFloat(22, 58, e)
        let lamps: [CGFloat] = e < 0.25 ? [0.28, 0.72] : [0.14, 0.50, 0.86]
        return PromenadeHorizonMetrics(
            groundYPt: groundY,
            sidewalkTopYPt: groundY - sidewalkDepth * 0.35,
            curbBottomYPt: groundY + sidewalkDepth * 0.75,
            skyHeightFraction: groundFrac,
            buildingScaleMultiplier: HorizonSceneGeometry.lerpCGFloat(1.18, 1.38, e),
            characterHeightPt: charHeight,
            streetLampFracs: lamps
        )
    }

    public static func computeWalkPose(
        peerId: String,
        expandFraction: CGFloat,
        ambientPhase: CGFloat,
        reduceMotion: Bool
    ) -> PromenadeWalkPose {
        let raw = peerId.unicodeScalars.reduce(0) { ($0 * 31 + Int($1.value)) & 0x7FFF }
        let hash = CGFloat(raw % 1000) / 1000.0
        if reduceMotion {
            return PromenadeWalkPose(xOffsetPt: 0, bobYPt: 0, stridePhase: 0, facingRight: hash >= 0.5)
        }
        let e = min(max(expandFraction, 0), 1)
        let angle = (ambientPhase + hash) * 2.0 * .pi
        let span = HorizonSceneGeometry.lerpCGFloat(8, 22, e)
        let stride = sin(angle * 4.0)
        return PromenadeWalkPose(
            xOffsetPt: sin(angle) * span,
            bobYPt: -abs(stride) * HorizonSceneGeometry.lerpCGFloat(1.2, 3.0, e),
            stridePhase: stride,
            facingRight: cos(angle) >= 0
        )
    }

    public static func recipe(for id: HorizonStructureId) -> HorizonStructureRecipe {
        switch id {
        case .cafeBakery:
            return HorizonStructureRecipe(
                structureId: id, windowPaneCount: 4, hasAwningScallops: true,
                hasChimneySmoke: true, foliageClusterCount: 2, hasGroundContactShadow: true,
                hasLightSpill: true, hasRoofTilesOrRidge: true, dimmedSanctuaryGlowFactor: 0.42,
                wallTintArgb: 0xFFFC_F2E4, roofTintArgb: 0xFFBA_6C5B, trimAccentArgb: 0xFF6B_483E,
                awningPrimaryArgb: 0xFFC9_605C, foliageDeepArgb: 0xFF5D_765B,
                foliageMidArgb: 0xFF7E_9870, foliageLightArgb: 0xFFAE_C08C
            )
        case .park:
            return HorizonStructureRecipe(
                structureId: id, windowPaneCount: 0, hasAwningScallops: false,
                hasChimneySmoke: false, foliageClusterCount: 9, hasGroundContactShadow: true,
                hasLightSpill: true, hasRoofTilesOrRidge: false, dimmedSanctuaryGlowFactor: 0.45,
                wallTintArgb: 0xFFD9_C3A8, roofTintArgb: 0xFF6A_4E3C, trimAccentArgb: 0xFF53_3E36,
                awningPrimaryArgb: 0xFF8F_A072, foliageDeepArgb: 0xFF4F_6B52,
                foliageMidArgb: 0xFF73_9268, foliageLightArgb: 0xFFB4_C58B
            )
        case .home:
            return HorizonStructureRecipe(
                structureId: id, windowPaneCount: 4, hasAwningScallops: false,
                hasChimneySmoke: true, foliageClusterCount: 4, hasGroundContactShadow: true,
                hasLightSpill: true, hasRoofTilesOrRidge: true, dimmedSanctuaryGlowFactor: 0.48,
                wallTintArgb: 0xFFFB_F1E3, roofTintArgb: 0xFF8D_6466, trimAccentArgb: 0xFF5F_4442,
                awningPrimaryArgb: 0xFFC9_876B, foliageDeepArgb: 0xFF5A_725B,
                foliageMidArgb: 0xFF7E_9672, foliageLightArgb: 0xFFB2_C391
            )
        case .sleeping:
            return HorizonStructureRecipe(
                structureId: id, windowPaneCount: 2, hasAwningScallops: false,
                hasChimneySmoke: false, foliageClusterCount: 3, hasGroundContactShadow: true,
                hasLightSpill: true, hasRoofTilesOrRidge: true, dimmedSanctuaryGlowFactor: 0.34,
                wallTintArgb: 0xFFED_E2DC, roofTintArgb: 0xFF5D_536B, trimAccentArgb: 0xFF42_3A4D,
                awningPrimaryArgb: 0xFF81_7492, foliageDeepArgb: 0xFF4A_585B,
                foliageMidArgb: 0xFF66_7473, foliageLightArgb: 0xFF8C_9A93
            )
        case .library:
            return HorizonStructureRecipe(
                structureId: id, windowPaneCount: 6, hasAwningScallops: false,
                hasChimneySmoke: false, foliageClusterCount: 2, hasGroundContactShadow: true,
                hasLightSpill: true, hasRoofTilesOrRidge: true, dimmedSanctuaryGlowFactor: 0.44,
                wallTintArgb: 0xFFF5_E6D6, roofTintArgb: 0xFF6E_8279, trimAccentArgb: 0xFF51_4343,
                awningPrimaryArgb: 0xFF8A_9E94, foliageDeepArgb: 0xFF54_6D58,
                foliageMidArgb: 0xFF76_9170, foliageLightArgb: 0xFFA5_B98C
            )
        case .office:
            return HorizonStructureRecipe(
                structureId: id, windowPaneCount: 6, hasAwningScallops: false,
                hasChimneySmoke: false, foliageClusterCount: 1, hasGroundContactShadow: true,
                hasLightSpill: true, hasRoofTilesOrRidge: true, dimmedSanctuaryGlowFactor: 0.40,
                wallTintArgb: 0xFFEF_E3E8, roofTintArgb: 0xFF75_6577, trimAccentArgb: 0xFF4E_404F,
                awningPrimaryArgb: 0xFFB5_A4C2, foliageDeepArgb: 0xFF5A_7260,
                foliageMidArgb: 0xFF7E_9676, foliageLightArgb: 0xFFAD_C094
            )
        case .trainSubway:
            return HorizonStructureRecipe(
                structureId: id, windowPaneCount: 2, hasAwningScallops: true,
                hasChimneySmoke: false, foliageClusterCount: 1, hasGroundContactShadow: true,
                hasLightSpill: true, hasRoofTilesOrRidge: true, dimmedSanctuaryGlowFactor: 0.42,
                wallTintArgb: 0xFFF1_E3CD, roofTintArgb: 0xFF87_9A6B, trimAccentArgb: 0xFF5A_483F,
                awningPrimaryArgb: 0xFFB5_C496, foliageDeepArgb: 0xFF59_6F56,
                foliageMidArgb: 0xFF7D_936F, foliageLightArgb: 0xFFAB_B98B
            )
        case .marketBazaar:
            return HorizonStructureRecipe(
                structureId: id, windowPaneCount: 2, hasAwningScallops: true,
                hasChimneySmoke: false, foliageClusterCount: 1, hasGroundContactShadow: true,
                hasLightSpill: true, hasRoofTilesOrRidge: true, dimmedSanctuaryGlowFactor: 0.44,
                wallTintArgb: 0xFFFA_F0E1, roofTintArgb: 0xFFD4_7B5E, trimAccentArgb: 0xFF66_4438,
                awningPrimaryArgb: 0xFFDF_9E52, foliageDeepArgb: 0xFF5B_7358,
                foliageMidArgb: 0xFF80_966E, foliageLightArgb: 0xFFB5_C48B
            )
        case .gymPool:
            return HorizonStructureRecipe(
                structureId: id, windowPaneCount: 4, hasAwningScallops: false,
                hasChimneySmoke: false, foliageClusterCount: 2, hasGroundContactShadow: true,
                hasLightSpill: true, hasRoofTilesOrRidge: true, dimmedSanctuaryGlowFactor: 0.42,
                wallTintArgb: 0xFFF3_ECE6, roofTintArgb: 0xFF7C_A0A6, trimAccentArgb: 0xFF47_575C,
                awningPrimaryArgb: 0xFFA2_C4C9, foliageDeepArgb: 0xFF56_7060,
                foliageMidArgb: 0xFF78_947D, foliageLightArgb: 0xFFA8_BFA5
            )
        case .airport:
            return HorizonStructureRecipe(
                structureId: id, windowPaneCount: 5, hasAwningScallops: false,
                hasChimneySmoke: false, foliageClusterCount: 1, hasGroundContactShadow: true,
                hasLightSpill: true, hasRoofTilesOrRidge: true, dimmedSanctuaryGlowFactor: 0.40,
                wallTintArgb: 0xFFF6_EFE7, roofTintArgb: 0xFF6E_7D8E, trimAccentArgb: 0xFF46_4E59,
                awningPrimaryArgb: 0xFFA9_B9C8, foliageDeepArgb: 0xFF5B_7062,
                foliageMidArgb: 0xFF7D_937F, foliageLightArgb: 0xFFAB_BBA5
            )
        }
    }

    public static func parkCanopyPuffs() -> [HorizonFoliagePuff] {
        [
            HorizonFoliagePuff(dxFrac: -0.24, dyFrac: -0.58, radiusFrac: 0.23, tier: 0),
            HorizonFoliagePuff(dxFrac: -0.10, dyFrac: -0.53, radiusFrac: 0.19, tier: 0),
            HorizonFoliagePuff(dxFrac: -0.28, dyFrac: -0.66, radiusFrac: 0.18, tier: 1),
            HorizonFoliagePuff(dxFrac: -0.16, dyFrac: -0.68, radiusFrac: 0.21, tier: 1),
            HorizonFoliagePuff(dxFrac: -0.21, dyFrac: -0.76, radiusFrac: 0.14, tier: 2),
            HorizonFoliagePuff(dxFrac: 0.18, dyFrac: -0.49, radiusFrac: 0.20, tier: 0),
            HorizonFoliagePuff(dxFrac: 0.28, dyFrac: -0.46, radiusFrac: 0.15, tier: 0),
            HorizonFoliagePuff(dxFrac: 0.21, dyFrac: -0.59, radiusFrac: 0.18, tier: 1),
            HorizonFoliagePuff(dxFrac: 0.24, dyFrac: -0.67, radiusFrac: 0.12, tier: 2)
        ]
    }

    public static func atmosphere(
        for phase: HorizonSkyPhase,
        darkTheme: Bool,
        aloneTimeActive: Bool
    ) -> HorizonAtmosphereSpec {
        let baseBlooms: [HorizonWatercolorBloomSpec]
        switch phase {
        case .dawn:
            baseBlooms = [
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.14, centerYFrac: 0.16, radiusFrac: 0.48, colorArgb: 0xFF83_6F9E, alpha: 0.34),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.62, centerYFrac: 0.20, radiusFrac: 0.52, colorArgb: 0xFFFF_DFB0, alpha: 0.38),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.84, centerYFrac: 0.44, radiusFrac: 0.44, colorArgb: 0xFFF3_B3B8, alpha: 0.30),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.32, centerYFrac: 0.56, radiusFrac: 0.46, colorArgb: 0xFFFF_EAE0, alpha: 0.28)
            ]
        case .daylight:
            baseBlooms = [
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.18, centerYFrac: 0.18, radiusFrac: 0.48, colorArgb: 0xFFB8_D4D8, alpha: 0.34),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.56, centerYFrac: 0.14, radiusFrac: 0.46, colorArgb: 0xFFFF_EFCA, alpha: 0.36),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.86, centerYFrac: 0.32, radiusFrac: 0.44, colorArgb: 0xFFD9_C5D2, alpha: 0.26),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.38, centerYFrac: 0.52, radiusFrac: 0.48, colorArgb: 0xFFFD_F0DF, alpha: 0.30)
            ]
        case .goldenHour:
            baseBlooms = [
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.12, centerYFrac: 0.14, radiusFrac: 0.50, colorArgb: 0xFF7B_6C98, alpha: 0.38),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.54, centerYFrac: 0.18, radiusFrac: 0.54, colorArgb: 0xFFFF_D88C, alpha: 0.44),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.86, centerYFrac: 0.38, radiusFrac: 0.48, colorArgb: 0xFFF3_9C8E, alpha: 0.34),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.28, centerYFrac: 0.58, radiusFrac: 0.46, colorArgb: 0xFFFB_E2C6, alpha: 0.26)
            ]
        case .twilight:
            baseBlooms = [
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.18, centerYFrac: 0.16, radiusFrac: 0.48, colorArgb: 0xFF3F_3860, alpha: 0.40),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.76, centerYFrac: 0.26, radiusFrac: 0.46, colorArgb: 0xFF76_526B, alpha: 0.30),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.46, centerYFrac: 0.56, radiusFrac: 0.52, colorArgb: 0xFF8C_5D68, alpha: 0.26),
                HorizonWatercolorBloomSpec(
                    centerXFrac: 0.22, centerYFrac: 0.48, radiusFrac: 0.38, colorArgb: 0xFF2B_243E, alpha: 0.28)
            ]
        }

        let bloomScale: CGFloat = aloneTimeActive ? 0.56 : (darkTheme ? 0.72 : 1.0)
        let blooms = baseBlooms.map {
            HorizonWatercolorBloomSpec(
                centerXFrac: $0.centerXFrac, centerYFrac: $0.centerYFrac,
                radiusFrac: $0.radiusFrac, colorArgb: $0.colorArgb, alpha: $0.alpha * bloomScale
            )
        }
        let cloudScale: CGFloat =
            aloneTimeActive ? 0.45 : (phase == .twilight ? 0.18 : (darkTheme ? 0.32 : 0.62))
        let clouds = [
            HorizonCloudSpec(
                centerXFrac: 0.20, centerYFrac: 0.17, widthFrac: 0.26, heightPt: 18, driftSpeed: 0.015,
                alpha: 0.68 * cloudScale),
            HorizonCloudSpec(
                centerXFrac: 0.74, centerYFrac: 0.14, widthFrac: 0.22, heightPt: 15, driftSpeed: 0.011,
                alpha: 0.58 * cloudScale),
            HorizonCloudSpec(
                centerXFrac: 0.48, centerYFrac: 0.27, widthFrac: 0.20, heightPt: 12, driftSpeed: 0.009,
                alpha: 0.46 * cloudScale)
        ]

        let stars: [HorizonStarSpec]
        switch phase {
        case .twilight:
            stars = [
                HorizonStarSpec(xFrac: 0.12, yFrac: 0.10, radiusPt: 1.8, isFourPointSparkle: true, phaseOffset: 0.0),
                HorizonStarSpec(xFrac: 0.25, yFrac: 0.20, radiusPt: 1.1, isFourPointSparkle: false, phaseOffset: 0.22),
                HorizonStarSpec(xFrac: 0.36, yFrac: 0.08, radiusPt: 1.6, isFourPointSparkle: true, phaseOffset: 0.41),
                HorizonStarSpec(xFrac: 0.49, yFrac: 0.16, radiusPt: 0.9, isFourPointSparkle: false, phaseOffset: 0.58),
                HorizonStarSpec(xFrac: 0.61, yFrac: 0.11, radiusPt: 1.5, isFourPointSparkle: true, phaseOffset: 0.14),
                HorizonStarSpec(xFrac: 0.73, yFrac: 0.22, radiusPt: 1.0, isFourPointSparkle: false, phaseOffset: 0.76),
                HorizonStarSpec(xFrac: 0.84, yFrac: 0.13, radiusPt: 1.9, isFourPointSparkle: true, phaseOffset: 0.33),
                HorizonStarSpec(xFrac: 0.91, yFrac: 0.28, radiusPt: 0.9, isFourPointSparkle: false, phaseOffset: 0.88)
            ]
        case .dawn:
            stars = [
                HorizonStarSpec(xFrac: 0.14, yFrac: 0.11, radiusPt: 1.4, isFourPointSparkle: true, phaseOffset: 0.12),
                HorizonStarSpec(xFrac: 0.32, yFrac: 0.09, radiusPt: 1.0, isFourPointSparkle: false, phaseOffset: 0.45),
                HorizonStarSpec(xFrac: 0.78, yFrac: 0.12, radiusPt: 1.3, isFourPointSparkle: true, phaseOffset: 0.72)
            ]
        case .daylight, .goldenHour:
            stars = []
        }

        let tufts = (0..<grassTuftCount).map { idx -> HorizonGrassTuftSpec in
            let frac = 0.06 + (CGFloat(idx) / CGFloat(grassTuftCount - 1)) * 0.88
            let hash = ((idx * 37 + 11) % 13 + 13) % 13
            let colors: [UInt32] = [0xFFF3_C6C1, 0xFFFF_EAB5, 0xFFD9_C8E4]
            return HorizonGrassTuftSpec(
                xFrac: frac,
                yOffsetFromRidgePt: 6 + CGFloat(hash) * 4.2,
                scale: 0.78 + CGFloat(hash % 4) * 0.14,
                hasBlossom: hash % 3 == 0,
                blossomArgb: colors[idx % 3]
            )
        }

        return HorizonAtmosphereSpec(
            phase: phase, blooms: blooms, clouds: clouds, stars: stars,
            grassTufts: tufts, rayCount: 12,
            showSunRays: phase != .twilight, showMoonSparkles: phase == .twilight
        )
    }
}

/// Multi-pass SwiftUI `Canvas` painter for Floor `+0.5` watercolor sky, hills, & 10 structures.
enum HorizonArtworkPainter {
    static func drawSkyAndHills(
        layout: HorizonSceneLayout,
        phase: CGFloat,
        reduceMotion: Bool,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let wash = layout.skyWash
        let darkTheme = Double((wash.zenithArgb >> 16) & 0xFF) < 70
        let atmo = HorizonArchitectureCatalog.atmosphere(
            for: wash.phase, darkTheme: darkTheme, aloneTimeActive: wash.isSanctuaryDesaturated
        )

        drawSkyBloomsStarsAndClouds(
            layout: layout, atmo: atmo, phase: phase, reduceMotion: reduceMotion,
            in: &context, size: size
        )
        drawHillsAndPromenade(layout: layout, atmo: atmo, in: &context, size: size)
    }

    private static func drawSkyBloomsStarsAndClouds(
        layout: HorizonSceneLayout,
        atmo: HorizonAtmosphereSpec,
        phase: CGFloat,
        reduceMotion: Bool,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let wash = layout.skyWash
        let rect = CGRect(origin: .zero, size: size)
        let skyGradient = Gradient(stops: [
            .init(color: color(wash.zenithArgb), location: 0.00),
            .init(color: color(wash.upperMidArgb), location: 0.34),
            .init(color: color(wash.lowerMidArgb), location: 0.68),
            .init(color: color(wash.horizonGlowArgb), location: 1.00)
        ])
        context.fill(
            Path(rect), with: .linearGradient(skyGradient, startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))

        for bloom in atmo.blooms {
            let center = CGPoint(x: size.width * bloom.centerXFrac, y: size.height * bloom.centerYFrac)
            let radius = size.width * bloom.radiusFrac
            let grad = Gradient(colors: [
                color(bloom.colorArgb, opacity: Double(bloom.alpha)),
                color(bloom.colorArgb, opacity: Double(bloom.alpha * 0.25)),
                .clear
            ])
            context.fill(
                Path(
                    ellipseIn: CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)
                ),
                with: .radialGradient(grad, center: center, startRadius: 2, endRadius: radius))
        }

        if wash.ritualVignetteAlpha > 0 {
            let center = CGPoint(x: size.width * 0.5, y: layout.horizonRidgeYPt)
            let grad = Gradient(colors: [color(wash.lampHaloArgb, opacity: Double(wash.ritualVignetteAlpha)), .clear])
            context.fill(
                Path(rect), with: .radialGradient(grad, center: center, startRadius: 4, endRadius: size.width * 0.78))
        }

        for star in atmo.stars {
            let wave = (sin((phase + star.phaseOffset) * 2 * .pi) + 1) * 0.5
            let twinkle = reduceMotion ? 0.78 : Double(0.48 + 0.52 * wave)
            let sx = size.width * star.xFrac
            let sy = size.height * star.yFrac
            let r = star.radiusPt
            let starCol = color(wash.lampCoreArgb, opacity: twinkle * (wash.isSanctuaryDesaturated ? 0.55 : 0.88))
            if star.isFourPointSparkle {
                var cross = Path()
                cross.move(to: CGPoint(x: sx - r * 2.1, y: sy))
                cross.addLine(to: CGPoint(x: sx + r * 2.1, y: sy))
                cross.move(to: CGPoint(x: sx, y: sy - r * 2.1))
                cross.addLine(to: CGPoint(x: sx, y: sy + r * 2.1))
                context.stroke(cross, with: .color(starCol), style: StrokeStyle(lineWidth: 0.8, lineCap: .round))
            } else {
                context.fill(
                    Path(ellipseIn: CGRect(x: sx - r, y: sy - r, width: r * 2, height: r * 2)), with: .color(starCol))
            }
        }

        if layout.expandFraction > 0.12 {
            for cloud in atmo.clouds {
                let drift = reduceMotion ? 0 : (phase - 0.5) * size.width * cloud.driftSpeed
                let cx = size.width * cloud.centerXFrac + drift
                let cy = size.height * cloud.centerYFrac
                let cw = size.width * cloud.widthFrac
                let ch = cloud.heightPt * (0.55 + 0.45 * layout.expandFraction)
                let a = Double(cloud.alpha * layout.expandFraction)
                context.fill(
                    Path(ellipseIn: CGRect(x: cx - cw * 0.5, y: cy - ch * 0.42, width: cw, height: ch)),
                    with: .color(color(wash.horizonGlowArgb, opacity: a * 0.82)))
                context.fill(
                    Path(ellipseIn: CGRect(x: cx - cw * 0.30, y: cy - ch * 0.72, width: cw * 0.52, height: ch * 0.88)),
                    with: .color(color(wash.horizonGlowArgb, opacity: a * 0.90)))
            }
        }
    }

    private static func drawHillsAndPromenade(
        layout: HorizonSceneLayout,
        atmo: HorizonAtmosphereSpec,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let wash = layout.skyWash

        // 3-layer misty atmospheric perspective hills + cobblestone ground promenade
        let metrics = HorizonArchitectureCatalog.promenadeMetrics(
            canvasHeightPt: layout.canvasHeightPt, expandFraction: layout.expandFraction
        )
        let groundY = metrics.groundYPt
        let sidewalkTop = metrics.sidewalkTopYPt
        let curbBottom = metrics.curbBottomYPt

        var farHill = Path()
        farHill.move(to: CGPoint(x: 0, y: groundY - 14))
        farHill.addCurve(
            to: CGPoint(x: size.width * 0.78, y: groundY - 36),
            control1: CGPoint(x: size.width * 0.22, y: groundY - 48),
            control2: CGPoint(x: size.width * 0.54, y: groundY - 10))
        farHill.addLine(to: CGPoint(x: size.width, y: groundY - 24))
        farHill.addLine(to: CGPoint(x: size.width, y: size.height))
        farHill.addLine(to: CGPoint(x: 0, y: size.height))
        farHill.closeSubpath()
        context.fill(farHill, with: .color(color(wash.distantHillArgb, opacity: 0.44)))

        var midHill = Path()
        midHill.move(to: CGPoint(x: 0, y: groundY - 6))
        midHill.addCurve(
            to: CGPoint(x: size.width, y: groundY - 18), control1: CGPoint(x: size.width * 0.30, y: groundY - 26),
            control2: CGPoint(x: size.width * 0.66, y: groundY - 2))
        midHill.addLine(to: CGPoint(x: size.width, y: size.height))
        midHill.addLine(to: CGPoint(x: 0, y: size.height))
        midHill.closeSubpath()
        context.fill(midHill, with: .color(color(wash.distantHillArgb, opacity: 0.74)))

        let meadowRect = CGRect(x: 0, y: sidewalkTop, width: size.width, height: max(size.height - sidewalkTop, 1))
        context.fill(Path(meadowRect), with: .color(color(wash.foregroundMeadowArgb)))

        if !layout.isCalmEmptyDaySky {
            let streetColor = color(
                HorizonSceneGeometry.lerpArgb(wash.structureFillArgb, wash.distantHillArgb, 0.32), opacity: 0.86)
            context.fill(
                Path(CGRect(x: 0, y: sidewalkTop, width: size.width, height: max(curbBottom - sidewalkTop, 8))),
                with: .color(streetColor))
            var topRim = Path()
            topRim.move(to: CGPoint(x: 0, y: sidewalkTop))
            topRim.addLine(to: CGPoint(x: size.width, y: sidewalkTop))
            context.stroke(topRim, with: .color(color(wash.horizonGlowArgb, opacity: 0.72)), lineWidth: 1.4)
            var curb = Path()
            curb.move(to: CGPoint(x: 0, y: curbBottom))
            curb.addLine(to: CGPoint(x: size.width, y: curbBottom))
            context.stroke(curb, with: .color(color(wash.structureInkArgb, opacity: 0.22)), lineWidth: 1.2)

            let flagCount = 14
            let stepW = size.width / CGFloat(flagCount)
            var seams = Path()
            for idx in 0...flagCount {
                let fx = CGFloat(idx) * stepW
                seams.move(to: CGPoint(x: fx, y: sidewalkTop))
                seams.addLine(to: CGPoint(x: fx + (fx - size.width * 0.5) * 0.08, y: curbBottom))
            }
            context.stroke(seams, with: .color(color(wash.structureInkArgb, opacity: 0.14)), lineWidth: 0.9)

            let lampH = HorizonSceneGeometry.lerpCGFloat(16, 44, layout.expandFraction)
            for frac in metrics.streetLampFracs {
                let lx = size.width * frac
                let ly = groundY - lampH
                var post = Path()
                post.move(to: CGPoint(x: lx, y: groundY))
                post.addLine(to: CGPoint(x: lx, y: ly))
                context.stroke(
                    post, with: .color(color(wash.structureInkArgb, opacity: 0.56)),
                    style: StrokeStyle(lineWidth: 1.5, lineCap: .round))
                let haloR = HorizonSceneGeometry.lerpCGFloat(10, 24, layout.expandFraction)
                let grad = Gradient(colors: [color(wash.windowWarmGlowArgb, opacity: 0.55), .clear])
                context.fill(
                    Path(ellipseIn: CGRect(x: lx - haloR, y: ly - haloR, width: haloR * 2, height: haloR * 2)),
                    with: .radialGradient(grad, center: CGPoint(x: lx, y: ly), startRadius: 1, endRadius: haloR))
                context.fill(
                    Path(ellipseIn: CGRect(x: lx - 3, y: ly - 3, width: 6, height: 6)),
                    with: .color(color(wash.windowWarmGlowArgb)))
            }
        }

        if layout.expandFraction > 0.20 {
            let alpha = Double(min(max((layout.expandFraction - 0.20) / 0.80, 0), 1))
            let tuftColor = color(wash.structureInkArgb, opacity: 0.24 * alpha)
            for tuft in atmo.grassTufts {
                let tx = size.width * tuft.xFrac
                let ty = min(curbBottom + tuft.yOffsetFromRidgePt, size.height - 6)
                let s = tuft.scale * 4.2
                var blades = Path()
                blades.move(to: CGPoint(x: tx, y: ty))
                blades.addLine(to: CGPoint(x: tx - s * 0.6, y: ty - s))
                blades.move(to: CGPoint(x: tx, y: ty))
                blades.addLine(to: CGPoint(x: tx + s * 0.1, y: ty - s * 1.15))
                blades.move(to: CGPoint(x: tx, y: ty))
                blades.addLine(to: CGPoint(x: tx + s * 0.7, y: ty - s * 0.85))
                context.stroke(blades, with: .color(tuftColor), style: StrokeStyle(lineWidth: 0.9, lineCap: .round))
                if tuft.hasBlossom {
                    context.fill(
                        Path(ellipseIn: CGRect(x: tx + s * 0.12 - 1.8, y: ty - s * 1.2 - 1.8, width: 3.6, height: 3.6)),
                        with: .color(color(tuft.blossomArgb, opacity: 0.80 * alpha)))
                }
            }
        }
    }

    static func drawPromenadeFriendCharacter(
        _ orb: HorizonPeerOrbLayout,
        layout: HorizonSceneLayout,
        phase: CGFloat,
        reduceMotion: Bool,
        in context: inout GraphicsContext
    ) {
        let metrics = HorizonArchitectureCatalog.promenadeMetrics(
            canvasHeightPt: layout.canvasHeightPt, expandFraction: layout.expandFraction
        )
        let pose = HorizonArchitectureCatalog.computeWalkPose(
            peerId: orb.peerId, expandFraction: layout.expandFraction,
            ambientPhase: phase, reduceMotion: reduceMotion
        )
        let wash = layout.skyWash
        let cx = orb.centerXPt + pose.xOffsetPt
        let footY = metrics.groundYPt + pose.bobYPt
        let h = metrics.characterHeightPt
        let w = h * 0.56
        let ink = color(wash.structureInkArgb, opacity: 0.74)
        let stroke = StrokeStyle(lineWidth: min(max(h * 0.032, 0.8), 1.7), lineCap: .round, lineJoin: .round)
        let archetype = PromenadeFriendArchetype.fromSlot(orb.avatarSlot)

        drawFriendWalkieRipples(
            orb: orb, wash: wash, cx: cx, footY: footY, w: w, phase: phase, in: &context
        )

        context.fill(
            Path(ellipseIn: CGRect(x: cx - w * 0.48, y: footY - h * 0.06, width: w * 0.96, height: h * 0.14)),
            with: .color(color(wash.structureInkArgb, opacity: 0.20)))

        let furArgb: UInt32
        let sweaterArgb: UInt32
        switch archetype {
        case .fox: (furArgb, sweaterArgb) = (0xFFD9_8756, 0xFFE7_D3B8)
        case .bear: (furArgb, sweaterArgb) = (0xFF9F_7A61, 0xFFD9_8C82)
        case .cat: (furArgb, sweaterArgb) = (0xFFEA_E3E1, 0xFFE3_C677)
        case .owl: (furArgb, sweaterArgb) = (0xFFB3_9986, 0xFF8A_A08D)
        }
        let fur = color(furArgb)
        let sweater = color(sweaterArgb)
        let cream = color(0xFFFF_F6EB)
        let stride = pose.stridePhase * w * 0.16 * (pose.facingRight ? 1 : -1)

        var legs = Path()
        legs.move(to: CGPoint(x: cx - w * 0.10, y: footY - h * 0.20))
        legs.addLine(to: CGPoint(x: cx - w * 0.10 + stride, y: footY - h * 0.02))
        legs.move(to: CGPoint(x: cx + w * 0.10, y: footY - h * 0.20))
        legs.addLine(to: CGPoint(x: cx + w * 0.10 - stride, y: footY - h * 0.02))
        context.stroke(legs, with: .color(ink), style: StrokeStyle(lineWidth: max(w * 0.14, 1.8), lineCap: .round))

        let torso = Path(
            roundedRect: CGRect(x: cx - w * 0.28, y: footY - h * 0.56, width: w * 0.56, height: h * 0.38),
            cornerRadius: w * 0.24)
        context.fill(torso, with: .color(sweater))
        context.stroke(torso, with: .color(ink), style: stroke)

        let headY = footY - h * 0.72
        let headR = w * 0.34
        let headRect = CGRect(x: cx - headR, y: headY - headR * 0.88, width: headR * 2, height: headR * 1.76)
        if archetype == .fox || archetype == .cat {
            var ears = Path()
            ears.move(to: CGPoint(x: cx - headR * 0.78, y: headY - headR * 0.28))
            ears.addLine(to: CGPoint(x: cx - headR * 0.62, y: headY - headR * 1.24))
            ears.addLine(to: CGPoint(x: cx - headR * 0.12, y: headY - headR * 0.72))
            ears.closeSubpath()
            ears.move(to: CGPoint(x: cx + headR * 0.12, y: headY - headR * 0.72))
            ears.addLine(to: CGPoint(x: cx + headR * 0.62, y: headY - headR * 1.24))
            ears.addLine(to: CGPoint(x: cx + headR * 0.78, y: headY - headR * 0.28))
            ears.closeSubpath()
            context.fill(ears, with: .color(fur))
            context.stroke(ears, with: .color(ink), style: stroke)
        } else if archetype == .bear {
            let er = headR * 0.38
            context.fill(
                Path(
                    ellipseIn: CGRect(
                        x: cx - headR * 0.68 - er, y: headY - headR * 0.72 - er, width: er * 2, height: er * 2)),
                with: .color(fur))
            context.fill(
                Path(
                    ellipseIn: CGRect(
                        x: cx + headR * 0.68 - er, y: headY - headR * 0.72 - er, width: er * 2, height: er * 2)),
                with: .color(fur))
        }
        context.fill(Path(ellipseIn: headRect), with: .color(fur))
        context.stroke(Path(ellipseIn: headRect), with: .color(ink), style: stroke)
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: cx - headR * 0.42, y: headY - headR * 0.04, width: headR * 1.05, height: headR * 0.66)),
            with: .color(cream))
        let eyeR = max(h * 0.025, 1.1)
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: cx - headR * 0.10 - eyeR, y: headY - headR * 0.12 - eyeR, width: eyeR * 2, height: eyeR * 2)),
            with: .color(ink))
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: cx + headR * 0.28 - eyeR, y: headY - headR * 0.12 - eyeR, width: eyeR * 2, height: eyeR * 2)),
            with: .color(ink))

        if orb.showsChatterBubble {
            let br = min(max(h * 0.10, 3.5), 7.0)
            let bRect = CGRect(x: cx + w * 0.44 - br, y: footY - h * 0.98 - br, width: br * 2, height: br * 2)
            context.fill(Path(ellipseIn: bRect), with: .color(color(0xFFFF_FCF6, opacity: 0.95)))
            context.stroke(
                Path(ellipseIn: bRect), with: .color(color(wash.structureInkArgb, opacity: 0.42)), lineWidth: 0.9)
        }
    }

    private static func drawFriendWalkieRipples(
        orb: HorizonPeerOrbLayout, wash: HorizonSkyWash, cx: CGFloat, footY: CGFloat,
        w: CGFloat, phase: CGFloat, in context: inout GraphicsContext
    ) {
        guard orb.audioRippleRings > 0 else { return }
        for ring in 0..<orb.audioRippleRings {
            let lp = (phase + CGFloat(ring) * 0.45).truncatingRemainder(dividingBy: 1.0)
            let rx = w * (0.65 + 0.90 * lp)
            let ry = rx * 0.30
            let a = Double(1 - lp) * (wash.isSanctuaryDesaturated ? 0.20 : 0.42)
            let rect = CGRect(x: cx - rx, y: footY - ry, width: rx * 2, height: ry * 2)
            context.fill(Path(ellipseIn: rect), with: .color(color(wash.lampHaloArgb, opacity: a * 0.4)))
            context.stroke(
                Path(ellipseIn: rect), with: .color(color(wash.structureInkArgb, opacity: a * 0.55)), lineWidth: 1.1)
        }
    }

    static func drawIllustratedStructure(
        _ structure: HorizonStructureLayout,
        wash: HorizonSkyWash,
        phase: CGFloat,
        reduceMotion: Bool,
        in context: inout GraphicsContext
    ) {
        let recipe = HorizonArchitectureCatalog.recipe(for: structure.structureId)
        let cx = structure.centerXPt
        let baseY = structure.baselineYPt
        let w = structure.widthPt
        let h = structure.heightPt
        let op = Double(min(max(structure.opacity, 0), 1))
        let ink = color(wash.structureInkArgb, opacity: 0.66 * op)
        let glowScale = wash.isSanctuaryDesaturated ? Double(recipe.dimmedSanctuaryGlowFactor) : 1.0
        let glow = color(wash.windowWarmGlowArgb, opacity: 0.90 * op * glowScale)
        let wall = color(
            HorizonSceneGeometry.lerpArgb(
                recipe.wallTintArgb, wash.structureFillArgb, wash.isSanctuaryDesaturated ? 0.55 : 0.16), opacity: op)
        let roof = color(
            HorizonSceneGeometry.lerpArgb(
                recipe.roofTintArgb, wash.distantHillArgb, wash.isSanctuaryDesaturated ? 0.50 : 0.10), opacity: op)
        let stroke = StrokeStyle(lineWidth: min(max(w * 0.014, 0.85), 1.6), lineCap: .round, lineJoin: .round)

        if recipe.hasGroundContactShadow {
            context.fill(
                Path(ellipseIn: CGRect(x: cx - w * 0.48, y: baseY - h * 0.045, width: w * 0.96, height: h * 0.11)),
                with: .color(color(wash.structureInkArgb, opacity: 0.16 * op)))
        }

        if structure.structureId.archetype == .parkCanopy {
            drawPark(
                cx: cx, baseY: baseY, w: w, h: h, ink: ink, glow: glow, recipe: recipe, op: op, phase: phase,
                reduceMotion: reduceMotion, in: &context)
            return
        }

        let outline = Path(HorizonSilhouettePaths.structureOutlinePath(for: structure))
        context.fill(outline, with: .color(wall))
        context.stroke(outline, with: .color(ink), style: stroke)

        switch structure.structureId.archetype {
        case .cafeAwning:
            drawAwning(
                left: cx - w * 0.42, right: cx + w * 0.42, topY: baseY - h * 0.62, bottomY: baseY - h * 0.44,
                primary: color(recipe.awningPrimaryArgb, opacity: op), cream: wall, ink: ink, stroke: stroke,
                in: &context)
            let winRect = CGRect(x: cx - w * 0.28, y: baseY - h * 0.34, width: w * 0.34, height: h * 0.24)
            context.fill(Path(roundedRect: winRect, cornerRadius: 5), with: .color(glow))
            context.stroke(Path(roundedRect: winRect, cornerRadius: 5), with: .color(ink), style: stroke)
            drawBush(cx: cx - w * 0.44, baseY: baseY, scale: w * 0.085, recipe: recipe, op: op, in: &context)
        case .marketStalls:
            drawAwning(
                left: cx - w * 0.44, right: cx - w * 0.01, topY: baseY - h * 0.72, bottomY: baseY - h * 0.50,
                primary: roof, cream: wall, ink: ink, stroke: stroke, in: &context)
            drawAwning(
                left: cx + w * 0.01, right: cx + w * 0.44, topY: baseY - h * 0.72, bottomY: baseY - h * 0.50,
                primary: color(recipe.awningPrimaryArgb, opacity: op), cream: wall, ink: ink, stroke: stroke,
                in: &context)
        case .archedLibrary:
            for idx in -1...1 {
                let wx = cx + CGFloat(idx) * w * 0.21 - w * 0.065
                let r = CGRect(x: wx, y: baseY - h * 0.40, width: w * 0.13, height: h * 0.28)
                context.fill(Path(roundedRect: r, cornerRadius: w * 0.065), with: .color(glow))
                context.stroke(Path(roundedRect: r, cornerRadius: w * 0.065), with: .color(ink), style: stroke)
            }
        case .studioOffice:
            for row in 0...1 {
                for col in 0...2 {
                    let r = CGRect(
                        x: cx - w * 0.27 + CGFloat(col) * w * 0.19, y: baseY - h * 0.44 + CGFloat(row) * h * 0.18,
                        width: w * 0.13, height: h * 0.13)
                    context.fill(Path(roundedRect: r, cornerRadius: 2), with: .color(glow))
                    context.stroke(Path(roundedRect: r, cornerRadius: 2), with: .color(ink), style: stroke)
                }
            }
        default:
            let winRect = CGRect(x: cx - w * 0.16, y: baseY - h * 0.38, width: w * 0.28, height: h * 0.22)
            context.fill(Path(roundedRect: winRect, cornerRadius: 3), with: .color(glow))
            context.stroke(Path(roundedRect: winRect, cornerRadius: 3), with: .color(ink), style: stroke)
            drawBush(cx: cx - w * 0.38, baseY: baseY, scale: w * 0.08, recipe: recipe, op: op, in: &context)
            drawBush(cx: cx + w * 0.38, baseY: baseY, scale: w * 0.075, recipe: recipe, op: op, in: &context)
        }
    }

    private static func drawPark(
        cx: CGFloat, baseY: CGFloat, w: CGFloat, h: CGFloat,
        ink: Color, glow: Color, recipe: HorizonStructureRecipe, op: Double,
        phase: CGFloat, reduceMotion: Bool, in context: inout GraphicsContext
    ) {
        var trunk = Path()
        trunk.move(to: CGPoint(x: cx - w * 0.24, y: baseY))
        trunk.addQuadCurve(
            to: CGPoint(x: cx - w * 0.19, y: baseY - h * 0.52), control: CGPoint(x: cx - w * 0.20, y: baseY - h * 0.25))
        trunk.move(to: CGPoint(x: cx + w * 0.22, y: baseY))
        trunk.addQuadCurve(
            to: CGPoint(x: cx + w * 0.21, y: baseY - h * 0.46), control: CGPoint(x: cx + w * 0.20, y: baseY - h * 0.22))
        context.stroke(
            trunk, with: .color(color(recipe.roofTintArgb, opacity: op)),
            style: StrokeStyle(lineWidth: max(w * 0.044, 2.2), lineCap: .round))

        for puff in HorizonArchitectureCatalog.parkCanopyPuffs() {
            let r = h * puff.radiusFrac
            let c = CGPoint(x: cx + w * puff.dxFrac, y: baseY + h * puff.dyFrac)
            let argb =
                puff.tier == 0
                ? recipe.foliageDeepArgb : (puff.tier == 1 ? recipe.foliageMidArgb : recipe.foliageLightArgb)
            context.fill(
                Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: r * 2, height: r * 2)),
                with: .color(color(argb, opacity: (puff.tier == 2 ? 0.90 : 0.96) * op)))
        }
        let lx = cx + w * 0.01
        let ly = baseY - h * 0.40
        var post = Path()
        post.move(to: CGPoint(x: lx, y: baseY))
        post.addLine(to: CGPoint(x: lx, y: ly))
        context.stroke(post, with: .color(ink), style: StrokeStyle(lineWidth: 1.5, lineCap: .round))
        context.fill(Path(ellipseIn: CGRect(x: lx - 3, y: ly - 3, width: 6, height: 6)), with: .color(glow))
        _ = phase
        _ = reduceMotion
    }

    private static func drawAwning(
        left: CGFloat, right: CGFloat, topY: CGFloat, bottomY: CGFloat,
        primary: Color, cream: Color, ink: Color, stroke: StrokeStyle,
        in context: inout GraphicsContext
    ) {
        let count = HorizonArchitectureCatalog.awningScallopCount
        let seg = (right - left) / CGFloat(count)
        for idx in 0..<count {
            let x0 = left + CGFloat(idx) * seg
            let x1 = x0 + seg
            var band = Path()
            band.move(to: CGPoint(x: x0, y: topY))
            band.addLine(to: CGPoint(x: x1, y: topY))
            band.addLine(to: CGPoint(x: x1, y: bottomY))
            band.addQuadCurve(
                to: CGPoint(x: x0, y: bottomY),
                control: CGPoint(x: (x0 + x1) * 0.5, y: bottomY + (bottomY - topY) * 0.42))
            band.closeSubpath()
            context.fill(band, with: .color(idx % 2 == 0 ? primary : cream))
            context.stroke(band, with: .color(ink), style: stroke)
        }
    }

    private static func drawBush(
        cx: CGFloat, baseY: CGFloat, scale: CGFloat,
        recipe: HorizonStructureRecipe, op: Double, in context: inout GraphicsContext
    ) {
        let r0 = scale * 0.72
        let r1 = scale * 0.68
        let r2 = scale * 0.56
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: cx - scale * 0.36 - r0, y: baseY - scale * 0.56 - r0, width: r0 * 2, height: r0 * 2)),
            with: .color(color(recipe.foliageDeepArgb, opacity: op)))
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: cx + scale * 0.30 - r1, y: baseY - scale * 0.52 - r1, width: r1 * 2, height: r1 * 2)),
            with: .color(color(recipe.foliageMidArgb, opacity: op)))
        context.fill(
            Path(ellipseIn: CGRect(x: cx - r2, y: baseY - scale * 0.90 - r2, width: r2 * 2, height: r2 * 2)),
            with: .color(color(recipe.foliageLightArgb, opacity: 0.92 * op)))
    }

    static func color(_ argb: UInt32, opacity: Double = 1.0) -> Color {
        let r = Double((argb >> 16) & 0xFF) / 255.0
        let g = Double((argb >> 8) & 0xFF) / 255.0
        let b = Double(argb & 0xFF) / 255.0
        return Color(.sRGB, red: r, green: g, blue: b, opacity: opacity)
    }
}
