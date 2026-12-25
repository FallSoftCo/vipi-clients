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

/// Pure architectural craft catalog & low sight-line promenade geometry matching Android 1:1.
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
        let cloudScale: CGFloat = aloneTimeActive ? 0.45 : (phase == .twilight ? 0.18 : (darkTheme ? 0.32 : 0.62))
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
