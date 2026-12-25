import SwiftUI
import VipiCore

/// Grouped immutable drawing spec for all 10 v3.1 lineless tactile VipiTown vignettes on iOS.
private struct StructureDrawSpec {
    let cx: CGFloat
    let baseY: CGFloat
    let w: CGFloat
    let h: CGFloat
    let wallLit: Color
    let wallShade: Color
    let roofLit: Color
    let roofShade: Color
    let shadow: Color
    let glow: Color
    let recipe: HorizonStructureRecipe
    let op: Double
    let phase: CGFloat
    let reduceMotion: Bool
    let isNight: Bool

    var smokeDrift: CGFloat {
        reduceMotion ? 0 : sin(phase * 2 * .pi) * w * 0.04
    }
}

/// v3.1 lineless Monument Valley × Studio Ghibli tactile cut-paper SwiftUI `Canvas` renderers
/// for all 10 VipiTown structures, matching Android `HorizonArchitectureArtwork.kt` +
/// `HorizonArchitectureDetails.kt` 1:1 (distinct material palettes, mottled plaster / masonry
/// clusters / timber planks without wireframe strokes, sculpted chochin lanterns & brass sconces).
enum HorizonStructuresPainter {
    private static func col(_ argb: UInt32, opacity: Double = 1.0) -> Color {
        HorizonArtworkPainter.color(argb, opacity: opacity)
    }

    private static func distinctMaterialPalette(_ arch: HorizonSilhouetteArchetype) -> (UInt32, UInt32) {
        switch arch {
        case .cafeAwning: return (0xFFEFE4D2, 0xFF4B5B72)
        case .parkCanopy: return (0xFFCBBBA4, 0xFF5D9688)
        case .gableHome: return (0xFFEEDBA8, 0xFFAE563F)
        case .quietCottage: return (0xFFE6C4B6, 0xFFC4985A)
        case .archedLibrary: return (0xFFE6E2D8, 0xFF4F8C84)
        case .studioOffice: return (0xFFC6725B, 0xFF4D515E)
        case .transitStation: return (0xFFDFC498, 0xFF3F6B66)
        case .marketStalls: return (0xFF58433A, 0xFF424B5A)
        case .pavilionGym: return (0xFFD6A878, 0xFF8EC2C8)
        case .travelTower: return (0xFFD3DADF, 0xFFC67460)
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
        let isNight = HorizonArtworkPainter.isNightWash(wash)
        let (wallArgb, roofArgb) = distinctMaterialPalette(structure.structureId.archetype)
        let mix: CGFloat = wash.isSanctuaryDesaturated ? 0.50 : 0.10
        let roofMix: CGFloat = wash.isSanctuaryDesaturated ? 0.46 : 0.08
        let wallBase = HorizonSceneGeometry.lerpArgb(wallArgb, wash.structureFillArgb, mix)
        let roofBase = HorizonSceneGeometry.lerpArgb(roofArgb, wash.distantHillArgb, roofMix)
        let shadeAnchor: UInt32 = isNight ? 0xFF18_1328 : 0xFF4F_4358
        let shadowCol = col(isNight ? 0xFF0E_0A1A : 0xFF36_2436, opacity: (isNight ? 0.48 : 0.22) * op)
        let glowScale = wash.isSanctuaryDesaturated ? Double(recipe.dimmedSanctuaryGlowFactor) : 1.0
        let spec = StructureDrawSpec(
            cx: cx, baseY: baseY, w: w, h: h,
            wallLit: col(wallBase, opacity: op),
            wallShade: col(HorizonSceneGeometry.lerpArgb(wallBase, shadeAnchor, isNight ? 0.52 : 0.26), opacity: op),
            roofLit: col(roofBase, opacity: op),
            roofShade: col(HorizonSceneGeometry.lerpArgb(roofBase, shadeAnchor, isNight ? 0.56 : 0.32), opacity: op),
            shadow: shadowCol,
            glow: col(wash.windowWarmGlowArgb, opacity: 0.90 * op * glowScale),
            recipe: recipe, op: op, phase: phase, reduceMotion: reduceMotion, isNight: isNight
        )
        if recipe.hasGroundContactShadow {
            context.fill(
                Path(ellipseIn: CGRect(x: cx - w * 0.48, y: baseY - h * 0.035, width: w * 0.96, height: h * 0.095)),
                with: .color(shadowCol))
        }
        switch structure.structureId.archetype {
        case .cafeAwning: drawCafe(spec, in: &context)
        case .parkCanopy: drawPark(spec, in: &context)
        case .gableHome: drawHome(spec, in: &context)
        case .quietCottage: drawSleepingCottage(spec, in: &context)
        case .archedLibrary: drawLibrary(spec, in: &context)
        case .studioOffice: drawStudio(spec, in: &context)
        case .transitStation: drawStation(spec, in: &context)
        case .marketStalls: drawMarket(spec, in: &context)
        case .pavilionGym: drawBathhouse(spec, in: &context)
        case .travelTower: drawAirportTerminal(spec, in: &context)
        }
    }

    private static func poly(_ pts: [(CGFloat, CGFloat)]) -> Path {
        var path = Path()
        guard let first = pts.first else { return path }
        path.move(to: CGPoint(x: first.0, y: first.1))
        for pt in pts.dropFirst() { path.addLine(to: CGPoint(x: pt.0, y: pt.1)) }
        path.closeSubpath()
        return path
    }

    private static func drawTwoPlaneWall(
        _ s: StructureDrawSpec, x: CGFloat, y: CGFloat, frontW: CGFloat, sideW: CGFloat, h: CGFloat,
        texture: String = "plaster", in ctx: inout GraphicsContext
    ) {
        ctx.fill(
            Path(CGRect(x: x, y: y, width: frontW + 0.5, height: h)),
            with: .linearGradient(
                Gradient(colors: [s.wallLit, s.wallShade.opacity(s.op * 0.96)]),
                startPoint: CGPoint(x: x, y: y), endPoint: CGPoint(x: x, y: y + h)))
        switch texture {
        case "brick": drawMasonry(s, x: x, y: y, w: frontW, h: h, bwFrac: 0.14, bhFrac: 0.09, in: &ctx)
        case "stone": drawMasonry(s, x: x, y: y, w: frontW, h: h, bwFrac: 0.22, bhFrac: 0.13, in: &ctx)
        case "wood": drawWoodPlanks(s, x: x, y: y, w: frontW, h: h, count: 7, in: &ctx)
        default: drawPlasterMottle(s, x: x, y: y, w: frontW, h: h, in: &ctx)
        }
        if sideW > 0.5 {
            ctx.fill(Path(CGRect(x: x + frontW, y: y, width: sideW, height: h)), with: .color(s.wallShade))
            if texture == "wood" { drawWoodPlanks(s, x: x + frontW, y: y, w: sideW, h: h, count: 3, in: &ctx) }
        }
        let ph = max(h * 0.10, 2.5)
        ctx.fill(Path(CGRect(x: x, y: y + h - ph, width: frontW + sideW, height: ph)), with: .color(s.wallShade))
    }

    private static func drawPlasterMottle(
        _ s: StructureDrawSpec, x: CGFloat, y: CGFloat, w: CGFloat, h: CGFloat, in ctx: inout GraphicsContext
    ) {
        let hi = col(0xFFFF_FBF2, opacity: (s.isNight ? 0.06 : 0.16) * s.op)
        let lo = s.shadow.opacity((s.isNight ? 0.10 : 0.08) * s.op)
        ctx.fill(
            Path(ellipseIn: CGRect(x: x + w * 0.08, y: y + h * 0.14, width: w * 0.38, height: h * 0.24)),
            with: .color(hi))
        ctx.fill(
            Path(ellipseIn: CGRect(x: x + w * 0.46, y: y + h * 0.42, width: w * 0.42, height: h * 0.26)),
            with: .color(lo))
        ctx.fill(
            Path(ellipseIn: CGRect(x: x + w * 0.18, y: y + h * 0.68, width: w * 0.32, height: h * 0.20)),
            with: .color(hi))
    }

    private static func drawMasonry(
        _ s: StructureDrawSpec, x: CGFloat, y: CGFloat, w: CGFloat, h: CGFloat,
        bwFrac: CGFloat, bhFrac: CGFloat, in ctx: inout GraphicsContext
    ) {
        let bw = max(w * bwFrac, 4.0)
        let bh = max(h * bhFrac, 2.5)
        let hi = col(0xFFFF_F0D8, opacity: (s.isNight ? 0.14 : 0.26) * s.op)
        let lo = col(0xFF42_2826, opacity: (s.isNight ? 0.18 : 0.24) * s.op)
        let coords: [(CGFloat, CGFloat)] = [
            (0.10, 0.14), (0.56, 0.18), (0.24, 0.38), (0.68, 0.46), (0.12, 0.64), (0.46, 0.72)
        ]
        for (idx, pt) in coords.enumerated() {
            ctx.fill(
                Path(roundedRect: CGRect(x: x + w * pt.0, y: y + h * pt.1, width: bw, height: bh), cornerRadius: 1.2),
                with: .color(idx.isMultiple(of: 2) ? lo : hi))
        }
    }

    private static func drawWoodPlanks(
        _ s: StructureDrawSpec, x: CGFloat, y: CGFloat, w: CGFloat, h: CGFloat, count: Int,
        in ctx: inout GraphicsContext
    ) {
        let pw = w / CGFloat(count)
        let hi = col(0xFFFF_F2DC, opacity: (s.isNight ? 0.08 : 0.16) * s.op)
        let lo = col(0xFF3E_291F, opacity: (s.isNight ? 0.10 : 0.18) * s.op)
        for i in 0..<count {
            ctx.fill(
                Path(CGRect(x: x + CGFloat(i) * pw, y: y, width: max(pw - 0.8, 1), height: h)),
                with: .color(i.isMultiple(of: 2) ? hi : lo))
        }
    }

    private static func drawBrassSconce(
        _ s: StructureDrawSpec, x: CGFloat, y: CGFloat, sc: CGFloat, in ctx: inout GraphicsContext
    ) {
        ctx.fill(
            poly([
                (x - sc * 0.45, y + sc * 0.25), (x + sc * 0.45, y + sc * 0.25), (x + sc * 1.9, y + sc * 4.0),
                (x - sc * 1.9, y + sc * 4.0)
            ]),
            with: .linearGradient(
                Gradient(colors: [s.glow.opacity((s.isNight ? 0.50 : 0.22) * s.op), .clear]),
                startPoint: CGPoint(x: x, y: y), endPoint: CGPoint(x: x, y: y + sc * 4.0)))
        ctx.fill(
            Path(
                roundedRect: CGRect(x: x - sc * 0.22, y: y - sc * 0.65, width: sc * 0.44, height: sc * 0.90),
                cornerRadius: 1.5), with: .color(col(0xFF8C_663B, opacity: s.op)))
        ctx.fill(
            poly([
                (x - sc * 0.26, y - sc * 0.22), (x + sc * 0.26, y - sc * 0.22), (x + sc * 0.72, y + sc * 0.30),
                (x - sc * 0.72, y + sc * 0.30)
            ]), with: .color(col(0xFFD2_A45E, opacity: s.op)))
        ctx.fill(
            Path(ellipseIn: CGRect(x: x - sc * 0.24, y: y + sc * 0.22, width: sc * 0.48, height: sc * 0.36)),
            with: .color(col(0xFFFF_EEB0, opacity: s.op)))
    }

    private static func drawHangingLantern(
        _ s: StructureDrawSpec, cx: CGFloat, topY: CGFloat, sc: CGFloat, in ctx: inout GraphicsContext
    ) {
        let cy = topY + sc
        let hr = sc * 4.2
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - hr, y: cy - hr, width: hr * 2, height: hr * 2)),
            with: .radialGradient(
                Gradient(colors: [s.glow.opacity((s.isNight ? 0.85 : 0.46) * s.op), .clear]),
                center: CGPoint(x: cx, y: cy), startRadius: 1, endRadius: hr))
        ctx.fill(
            poly([(cx, topY), (cx + sc * 0.95, topY + sc * 0.45), (cx - sc * 0.95, topY + sc * 0.45)]),
            with: .color(col(0xFF56_423B, opacity: s.op)))
        ctx.fill(
            poly([
                (cx - sc * 0.62, topY + sc * 0.45), (cx + sc * 0.62, topY + sc * 0.45),
                (cx + sc * 0.42, topY + sc * 1.38), (cx - sc * 0.42, topY + sc * 1.38)
            ]), with: .color(col(0xFFFF_EBA8, opacity: s.op)))
        ctx.fill(
            Path(CGRect(x: cx - sc * 0.50, y: topY + sc * 1.36, width: sc, height: max(sc * 0.20, 1.8))),
            with: .color(col(0xFF56_423B, opacity: s.op)))
    }

    private static func drawChochinLantern(
        _ s: StructureDrawSpec, cx: CGFloat, cy: CGFloat, lw: CGFloat, lh: CGFloat, in ctx: inout GraphicsContext
    ) {
        let hr = max(lw, lh) * 2.1
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - hr, y: cy - hr, width: hr * 2, height: hr * 2)),
            with: .radialGradient(
                Gradient(colors: [col(0xFFFF_D484, opacity: (s.isNight ? 0.72 : 0.36) * s.op), .clear]),
                center: CGPoint(x: cx, y: cy), startRadius: 1, endRadius: hr))
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - lw * 0.5, y: cy - lh * 0.5, width: lw, height: lh)),
            with: .radialGradient(
                Gradient(colors: [
                    col(0xFFFF_ECAA, opacity: s.op), col(0xFFF0_7B4E, opacity: s.op), col(0xFFC0_4236, opacity: s.op)
                ]),
                center: CGPoint(x: cx - lw * 0.06, y: cy - lh * 0.08), startRadius: 0.5, endRadius: lh * 0.65))
        let ribCol = col(0xFF5A_221C, opacity: 0.30 * s.op)
        for rf: CGFloat in [-0.24, 0, 0.24] {
            ctx.fill(
                Path(ellipseIn: CGRect(x: cx - lw * 0.48, y: cy + lh * rf - 0.8, width: lw * 0.96, height: 1.6)),
                with: .color(ribCol))
        }
        let capW = lw * 0.58
        let capH = max(lh * 0.14, 1.8)
        ctx.fill(
            Path(
                roundedRect: CGRect(x: cx - capW * 0.5, y: cy - lh * 0.5 - capH * 0.25, width: capW, height: capH),
                cornerRadius: 1.2), with: .color(col(0xFF28_1D1E, opacity: s.op)))
        ctx.fill(
            Path(
                roundedRect: CGRect(x: cx - capW * 0.5, y: cy + lh * 0.5 - capH * 0.75, width: capW, height: capH),
                cornerRadius: 1.2), with: .color(col(0xFF28_1D1E, opacity: s.op)))
        let ty = cy + lh * 0.5 + capH * 0.2
        ctx.fill(
            poly([(cx - 1, ty), (cx + 1, ty), (cx + 2.4, ty + lh * 0.26), (cx - 2.4, ty + lh * 0.26)]),
            with: .color(col(0xFFA8_3430, opacity: s.op)))
    }

    private static func drawCutoutWindow(
        _ s: StructureDrawSpec, x: CGFloat, y: CGFloat, w: CGFloat, h: CGFloat,
        shutters: Color? = nil, flowerbox: Bool = false, in ctx: inout GraphicsContext
    ) {
        if s.isNight {
            let gr = max(w, h) * 1.25
            let c = CGPoint(x: x + w * 0.5, y: y + h * 0.5)
            ctx.fill(
                Path(ellipseIn: CGRect(x: c.x - gr, y: c.y - gr, width: gr * 2, height: gr * 2)),
                with: .radialGradient(
                    Gradient(colors: [s.glow.opacity(0.50 * s.op), .clear]), center: c, startRadius: 1, endRadius: gr))
        }
        if let shutters {
            let shW = w * 0.26
            ctx.fill(
                Path(roundedRect: CGRect(x: x - shW - 1.5, y: y, width: shW, height: h), cornerRadius: 2),
                with: .color(shutters.opacity(s.op)))
            ctx.fill(
                Path(roundedRect: CGRect(x: x + w + 1.5, y: y, width: shW, height: h), cornerRadius: 2),
                with: .color(shutters.opacity(0.78 * s.op)))
        }
        ctx.fill(
            Path(roundedRect: CGRect(x: x - 1.5, y: y - 1.5, width: w + 3, height: h + 3), cornerRadius: w * 0.16),
            with: .color(s.shadow.opacity(0.50 * s.op)))
        ctx.fill(
            Path(roundedRect: CGRect(x: x, y: y, width: w, height: h), cornerRadius: w * 0.14), with: .color(s.glow))
        let mCol = col(s.isNight ? 0xFF28_1F34 : 0xFFFF_F8EC, opacity: 0.88 * s.op)
        let mw = min(max(w * 0.06, 1.0), 2.2)
        ctx.fill(Path(CGRect(x: x + w * 0.5 - mw * 0.5, y: y, width: mw, height: h)), with: .color(mCol))
        ctx.fill(Path(CGRect(x: x, y: y + h * 0.54 - mw * 0.5, width: w, height: mw)), with: .color(mCol))
        if flowerbox {
            let bh = max(h * 0.22, 3.5)
            ctx.fill(
                Path(roundedRect: CGRect(x: x - 1, y: y + h - 0.5, width: w + 2, height: bh), cornerRadius: 2),
                with: .color(col(0xFF9F_5B48, opacity: s.op)))
            let br = bh * 0.36
            ctx.fill(
                Path(ellipseIn: CGRect(x: x + w * 0.26 - br, y: y + h - bh * 0.2 - br, width: br * 2, height: br * 2)),
                with: .color(col(0xFFCF_5C58, opacity: s.op)))
            ctx.fill(
                Path(ellipseIn: CGRect(x: x + w * 0.68 - br, y: y + h - bh * 0.2 - br, width: br * 2, height: br * 2)),
                with: .color(col(0xFFF2_9A8C, opacity: s.op)))
        }
    }

    private static func drawBush(
        _ s: StructureDrawSpec, bx: CGFloat, by: CGFloat, scale: CGFloat, in ctx: inout GraphicsContext
    ) {
        let r0 = scale * 0.72
        let r1 = scale * 0.68
        let r2 = scale * 0.56
        ctx.fill(
            Path(
                ellipseIn: CGRect(x: bx - scale * 0.36 - r0, y: by - scale * 0.56 - r0, width: r0 * 2, height: r0 * 2)),
            with: .color(col(s.recipe.foliageDeepArgb, opacity: s.op)))
        ctx.fill(
            Path(
                ellipseIn: CGRect(x: bx + scale * 0.30 - r1, y: by - scale * 0.52 - r1, width: r1 * 2, height: r1 * 2)),
            with: .color(col(s.recipe.foliageMidArgb, opacity: s.op)))
        ctx.fill(
            Path(ellipseIn: CGRect(x: bx - r2, y: by - scale * 0.90 - r2, width: r2 * 2, height: r2 * 2)),
            with: .color(col(s.recipe.foliageLightArgb, opacity: 0.92 * s.op)))
    }

    private static func drawAwning(
        _ s: StructureDrawSpec, left: CGFloat, right: CGFloat, topY: CGFloat, botY: CGFloat, primary: Color,
        in ctx: inout GraphicsContext
    ) {
        ctx.fill(
            Path(CGRect(x: left + 2, y: botY, width: max(right - left - 4, 1), height: (botY - topY) * 0.52)),
            with: .color(s.shadow))
        let count = HorizonArchitectureCatalog.awningScallopCount
        let seg = (right - left) / CGFloat(count)
        for idx in 0..<count {
            let sx0 = left + CGFloat(idx) * seg
            let sx1 = sx0 + seg
            ctx.fill(
                poly([(sx0 + 1, topY), (sx1 + 1, topY), (sx1, botY), (sx0, botY)]),
                with: .color(idx.isMultiple(of: 2) ? primary : s.wallLit))
            var scallop = Path()
            scallop.move(to: CGPoint(x: sx0, y: botY))
            scallop.addLine(to: CGPoint(x: sx1, y: botY))
            scallop.addQuadCurve(
                to: CGPoint(x: sx0, y: botY), control: CGPoint(x: (sx0 + sx1) * 0.5, y: botY + (botY - topY) * 0.52))
            scallop.closeSubpath()
            ctx.fill(scallop, with: .color(idx.isMultiple(of: 2) ? s.roofShade : s.wallShade))
        }
    }

    private static func drawSoftSteam(_ s: StructureDrawSpec, x: CGFloat, topY: CGFloat, in ctx: inout GraphicsContext)
    {
        let d = s.smokeDrift
        let r1 = max(s.w * 0.032, 2.0)
        let r2 = max(s.w * 0.044, 2.5)
        ctx.fill(
            Path(ellipseIn: CGRect(x: x + d * 0.4 - r1, y: topY - s.h * 0.06 - r1, width: r1 * 2, height: r1 * 2)),
            with: .color(Color.white.opacity(0.42 * s.op)))
        ctx.fill(
            Path(ellipseIn: CGRect(x: x + d - r2, y: topY - s.h * 0.14 - r2, width: r2 * 2, height: r2 * 2)),
            with: .color(Color.white.opacity(0.30 * s.op)))
    }

    private static func drawCafe(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        let left = cx - w * 0.39
        let fW = w * 0.58
        let sW = w * 0.18
        let eavesY = baseY - h * 0.68
        ctx.fill(
            Path(CGRect(x: left + fW + sW * 0.3, y: baseY - h * 0.94, width: w * 0.07, height: h * 0.24)),
            with: .color(s.roofShade))
        drawSoftSteam(s, x: left + fW + sW * 0.6, topY: baseY - h * 0.95, in: &ctx)
        ctx.fill(
            poly([
                (left - w * 0.04, eavesY), (left + w * 0.06, baseY - h * 0.89), (left + fW, baseY - h * 0.89),
                (left + fW, eavesY)
            ]), with: .color(s.roofLit))
        ctx.fill(
            poly([
                (left + fW, baseY - h * 0.89), (left + fW + sW - w * 0.04, baseY - h * 0.89),
                (left + fW + sW + w * 0.04, eavesY), (left + fW, eavesY)
            ]), with: .color(s.roofShade))
        ctx.fill(
            Path(
                roundedRect: CGRect(x: left + fW * 0.34, y: baseY - h * 0.92, width: w * 0.19, height: h * 0.24),
                cornerRadius: w * 0.09), with: .color(s.wallLit))
        drawCutoutWindow(s, x: left + fW * 0.38, y: baseY - h * 0.86, w: w * 0.11, h: h * 0.13, in: &ctx)
        ctx.fill(
            Path(CGRect(x: left + fW * 0.30, y: baseY - h * 0.72, width: w * 0.26, height: 2)),
            with: .color(col(0xFF3A_353E, opacity: s.op)))
        ctx.fill(
            Path(ellipseIn: CGRect(x: left + fW * 0.38 - 2.5, y: baseY - h * 0.73 - 2.5, width: 5, height: 5)),
            with: .color(col(0xFFD6_5E58, opacity: s.op)))
        ctx.fill(
            Path(ellipseIn: CGRect(x: left + fW * 0.45 - 2.5, y: baseY - h * 0.735 - 2.5, width: 5, height: 5)),
            with: .color(col(0xFF56_844E, opacity: s.op)))
        drawTwoPlaneWall(s, x: left, y: eavesY, frontW: fW, sideW: sW, h: h * 0.68, texture: "stone", in: &ctx)
        ctx.fill(Path(CGRect(x: left, y: eavesY, width: fW + sW, height: h * 0.055)), with: .color(s.shadow))
        ctx.fill(
            Path(
                roundedRect: CGRect(x: left + fW * 0.12, y: baseY - h * 0.63, width: fW * 0.76, height: h * 0.095),
                cornerRadius: 3), with: .color(col(0xFF4C_332D, opacity: s.op)))
        drawCutoutWindow(
            s, x: left + fW * 0.10, y: baseY - h * 0.31, w: fW * 0.44, h: h * 0.24, flowerbox: true, in: &ctx)
        drawCutoutWindow(s, x: left + fW * 0.62, y: baseY - h * 0.31, w: fW * 0.28, h: h * 0.31, in: &ctx)
        drawBrassSconce(s, x: left + fW * 0.575, y: baseY - h * 0.27, sc: w * 0.024, in: &ctx)
        drawAwning(
            s, left: left - w * 0.04, right: left + fW + w * 0.02, topY: baseY - h * 0.46, botY: baseY - h * 0.34,
            primary: col(0xFFBC_4E4B, opacity: s.op), in: &ctx)
        drawBush(s, bx: left + fW + sW + w * 0.04, by: baseY, scale: w * 0.085, in: &ctx)
    }

    private static func drawPark(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        let trunk = col(0xFF6A_4834, opacity: s.op)
        ctx.fill(
            poly([
                (cx - w * 0.34, baseY), (cx - w * 0.28, baseY), (cx - w * 0.23, baseY - h * 0.54),
                (cx - w * 0.28, baseY - h * 0.54)
            ]), with: .color(trunk))
        ctx.fill(
            poly([
                (cx + w * 0.28, baseY), (cx + w * 0.33, baseY), (cx + w * 0.27, baseY - h * 0.48),
                (cx + w * 0.22, baseY - h * 0.48)
            ]), with: .color(trunk))
        for puff in HorizonArchitectureCatalog.parkCanopyPuffs() {
            let r = h * puff.radiusFrac
            let c = CGPoint(x: cx + w * puff.dxFrac, y: baseY + h * puff.dyFrac)
            let argb =
                puff.tier == 0
                ? s.recipe.foliageDeepArgb : (puff.tier == 1 ? s.recipe.foliageMidArgb : s.recipe.foliageLightArgb)
            ctx.fill(
                Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: r * 2, height: r * 2)),
                with: .color(col(argb, opacity: (puff.tier == 2 ? 0.90 : 0.96) * s.op)))
        }
        let gw = w * 0.40
        let gl = cx - gw * 0.5
        let roofY = baseY - h * 0.47
        ctx.fill(Path(CGRect(x: gl, y: baseY - h * 0.07, width: gw * 0.65, height: h * 0.07)), with: .color(s.wallLit))
        ctx.fill(
            Path(CGRect(x: gl + gw * 0.65, y: baseY - h * 0.07, width: gw * 0.35, height: h * 0.07)),
            with: .color(s.wallShade))
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - gw * 0.46, y: baseY - h * 0.04, width: gw * 0.92, height: h * 0.09)),
            with: .color((s.isNight ? s.glow : col(0xFFFF_F0C4)).opacity((s.isNight ? 0.26 : 0.32) * s.op)))
        ctx.fill(
            poly([(gl + gw * 0.06, roofY + 2), (gl + gw * 0.06, roofY + h * 0.11), (gl + gw * 0.22, roofY + 2)]),
            with: .color(col(0xFF8C_5A38, opacity: s.op)))
        ctx.fill(
            poly([(gl + gw * 0.94, roofY + 2), (gl + gw * 0.94, roofY + h * 0.11), (gl + gw * 0.78, roofY + 2)]),
            with: .color(col(0xFF7D_4E30, opacity: s.op)))
        ctx.fill(
            poly([(gl - w * 0.07, roofY + h * 0.03), (cx, roofY - h * 0.26), (cx + gw * 0.06, roofY + h * 0.03)]),
            with: .color(s.roofLit))
        ctx.fill(
            poly([(cx + gw * 0.06, roofY + h * 0.03), (cx, roofY - h * 0.26), (gl + gw + w * 0.07, roofY + h * 0.03)]),
            with: .color(s.roofShade))
        drawHangingLantern(s, cx: cx, topY: roofY + h * 0.04, sc: w * 0.035, in: &ctx)
    }

    private static func drawHome(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        let left = cx - w * 0.37
        let fW = w * 0.48
        let sW = w * 0.20
        let wallTop = baseY - h * 0.50
        let peakX = left + fW * 0.50
        ctx.fill(
            Path(CGRect(x: left + fW * 0.18, y: baseY - h * 0.92, width: w * 0.08, height: h * 0.28)),
            with: .color(col(0xFF9C_8D7E, opacity: s.op)))
        drawSoftSteam(s, x: left + fW * 0.22, topY: baseY - h * 0.92, in: &ctx)
        drawTwoPlaneWall(s, x: left, y: wallTop, frontW: fW, sideW: sW, h: h * 0.50, texture: "plaster", in: &ctx)
        ctx.fill(poly([(left, wallTop), (peakX, baseY - h * 0.85), (left + fW, wallTop)]), with: .color(s.wallLit))
        ctx.fill(
            poly([
                (left - w * 0.07, wallTop + h * 0.05), (peakX, baseY - h * 0.89), (peakX, baseY - h * 0.77),
                (left - w * 0.02, wallTop + h * 0.09)
            ]), with: .color(s.roofLit))
        ctx.fill(
            poly([
                (peakX, baseY - h * 0.89), (left + fW + sW + w * 0.07, wallTop + h * 0.20),
                (left + fW + sW + w * 0.02, wallTop + h * 0.24), (left + fW, wallTop + h * 0.07)
            ]), with: .color(s.roofShade))
        drawCutoutWindow(s, x: peakX - w * 0.07, y: baseY - h * 0.67, w: w * 0.14, h: w * 0.14, in: &ctx)
        drawCutoutWindow(
            s, x: left + fW * 0.14, y: baseY - h * 0.35, w: fW * 0.38, h: h * 0.21, shutters: col(0xFF47_634C),
            flowerbox: true, in: &ctx)
        ctx.fill(
            Path(
                roundedRect: CGRect(x: left + fW * 0.66, y: baseY - h * 0.30, width: fW * 0.24, height: h * 0.30),
                cornerRadius: w * 0.06), with: .color(col(0xFF8F_523E, opacity: s.op)))
        drawBrassSconce(s, x: left + fW * 0.94, y: baseY - h * 0.32, sc: w * 0.021, in: &ctx)
        drawBush(s, bx: left - w * 0.03, by: baseY, scale: w * 0.09, in: &ctx)
    }

    private static func drawSleepingCottage(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        let left = cx - w * 0.36
        let fW = w * 0.52
        let sW = w * 0.18
        let wallTop = baseY - h * 0.44
        ctx.fill(
            Path(CGRect(x: cx - w * 0.26, y: baseY - h * 0.88, width: w * 0.075, height: h * 0.24)),
            with: .color(col(0xFF7D_6B68, opacity: s.op)))
        drawTwoPlaneWall(s, x: left, y: wallTop, frontW: fW, sideW: sW, h: h * 0.44, texture: "plaster", in: &ctx)
        var th = Path()
        th.move(to: CGPoint(x: left - w * 0.09, y: wallTop + h * 0.06))
        th.addCurve(
            to: CGPoint(x: cx, y: baseY - h * 0.90), control1: CGPoint(x: left - w * 0.03, y: baseY - h * 0.72),
            control2: CGPoint(x: cx - w * 0.12, y: baseY - h * 0.90))
        th.addCurve(
            to: CGPoint(x: left + fW + sW + w * 0.09, y: wallTop + h * 0.06),
            control1: CGPoint(x: cx + w * 0.12, y: baseY - h * 0.90),
            control2: CGPoint(x: left + fW + sW + w * 0.03, y: baseY - h * 0.72))
        th.addQuadCurve(
            to: CGPoint(x: left - w * 0.09, y: wallTop + h * 0.06), control: CGPoint(x: cx, y: wallTop - h * 0.04))
        th.closeSubpath()
        ctx.fill(th, with: .color(s.roofLit))
        ctx.drawLayer { layer in
            layer.clip(to: th)
            var sh = Path()
            sh.move(to: CGPoint(x: cx - w * 0.04, y: baseY - h * 0.92))
            sh.addCurve(
                to: CGPoint(x: cx + w * 0.08, y: wallTop + h * 0.10),
                control1: CGPoint(x: cx + w * 0.16, y: baseY - h * 0.76),
                control2: CGPoint(x: cx + w * 0.14, y: baseY - h * 0.54))
            sh.addLine(to: CGPoint(x: cx + w * 0.6, y: wallTop + h * 0.10))
            sh.addLine(to: CGPoint(x: cx + w * 0.6, y: baseY - h * 0.92))
            sh.closeSubpath()
            layer.fill(sh, with: .color(s.roofShade.opacity(0.78 * s.op)))
        }
        drawCutoutWindow(s, x: cx - w * 0.09, y: baseY - h * 0.68, w: w * 0.17, h: h * 0.16, in: &ctx)
        drawCutoutWindow(
            s, x: left + fW * 0.14, y: baseY - h * 0.30, w: fW * 0.34, h: h * 0.19, shutters: col(0xFF56_4258), in: &ctx
        )
        ctx.fill(
            Path(
                roundedRect: CGRect(x: left + fW * 0.64, y: baseY - h * 0.30, width: fW * 0.28, height: h * 0.30),
                cornerRadius: w * 0.06), with: .color(col(0xFF56_3E52, opacity: s.op)))
        ctx.fill(
            Path(CGRect(x: left + fW * 0.66, y: baseY - h * 0.155, width: fW * 0.24, height: 1.8)),
            with: .color(s.glow.opacity((s.isNight ? 0.76 : 0.40) * s.op)))
        ctx.fill(
            Path(ellipseIn: CGRect(x: left + fW * 0.83 - 2, y: baseY - h * 0.18 - 2, width: 4, height: 4)),
            with: .color(col(0xFFD9_B266, opacity: s.op)))
        drawBush(s, bx: left - w * 0.03, by: baseY, scale: w * 0.085, in: &ctx)
    }

    private static func drawLibrary(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        let left = cx - w * 0.41
        let bw = w * 0.82
        let wallTop = baseY - h * 0.50
        ctx.fill(
            Path(CGRect(x: cx - w * 0.22, y: baseY - h * 0.64, width: w * 0.26, height: h * 0.16)),
            with: .color(s.wallLit))
        ctx.fill(
            Path(CGRect(x: cx + w * 0.04, y: baseY - h * 0.64, width: w * 0.18, height: h * 0.16)),
            with: .color(s.wallShade))
        let domeR = CGRect(x: cx - w * 0.23, y: baseY - h * 0.88, width: w * 0.46, height: h * 0.56)
        ctx.fill(
            Path { p in
                p.move(to: CGPoint(x: domeR.midX, y: domeR.midY))
                p.addArc(
                    center: CGPoint(x: domeR.midX, y: domeR.midY), radius: domeR.width * 0.5, startAngle: .degrees(180),
                    endAngle: .degrees(360), clockwise: false)
                p.closeSubpath()
            }, with: .color(s.roofLit))
        ctx.fill(
            Path { p in
                p.move(to: CGPoint(x: domeR.midX, y: domeR.midY))
                p.addArc(
                    center: CGPoint(x: domeR.midX, y: domeR.midY), radius: domeR.width * 0.5, startAngle: .degrees(270),
                    endAngle: .degrees(360), clockwise: false)
                p.closeSubpath()
            }, with: .color(s.roofShade))
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - w * 0.20, y: baseY - h * 0.72, width: w * 0.40, height: h * 0.055)),
            with: .color(col(0xFF9A_D4C8, opacity: (s.isNight ? 0.16 : 0.30) * s.op)))
        ctx.fill(
            Path(CGRect(x: cx - w * 0.04, y: baseY - h * 0.94, width: w * 0.08, height: h * 0.06)),
            with: .color(s.wallLit))
        let fr = max(w * 0.025, 2.0)
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - fr, y: baseY - h * 0.98 - fr, width: fr * 2, height: fr * 2)),
            with: .color(col(0xFFD9_B266, opacity: s.op)))
        drawTwoPlaneWall(
            s, x: left, y: wallTop, frontW: bw * 0.78, sideW: bw * 0.22, h: h * 0.50, texture: "stone", in: &ctx)
        ctx.fill(
            poly([(cx - w * 0.18, wallTop), (cx, wallTop - h * 0.12), (cx + w * 0.18, wallTop)]),
            with: .color(s.wallLit))
        for i in -1...1 {
            drawCutoutWindow(
                s, x: cx + CGFloat(i) * w * 0.22 - w * 0.068, y: baseY - h * 0.39, w: w * 0.136, h: h * 0.28, in: &ctx)
        }
        for tx in [left - w * 0.03, left + bw + w * 0.03] {
            ctx.fill(
                Path(ellipseIn: CGRect(x: tx - w * 0.04, y: baseY - h * 0.44, width: w * 0.08, height: h * 0.40)),
                with: .color(col(0xFF45_6651, opacity: s.op)))
        }
    }

    private static func drawStudio(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        let left = cx - w * 0.39
        let fW = w * 0.56
        let sW = w * 0.16
        let skyTint = col(s.isNight ? 0xFFFF_DE8A : 0xFF91_B8C8, opacity: 0.88 * s.op)
        for i in 0...2 {
            let bayW = fW / 3
            let bx = left + bayW * CGFloat(i)
            ctx.fill(
                poly([(bx, baseY - h * 0.64), (bx + bayW, baseY - h * 0.88), (bx + bayW, baseY - h * 0.64)]),
                with: .color(s.roofLit))
            ctx.fill(
                poly([(bx + 3, baseY - h * 0.64), (bx + bayW - 2, baseY - h * 0.83), (bx + bayW - 2, baseY - h * 0.64)]
                ), with: .color(skyTint))
        }
        drawTwoPlaneWall(
            s, x: left, y: baseY - h * 0.64, frontW: fW, sideW: sW, h: h * 0.64, texture: "brick", in: &ctx)
        for i in 0...4 {
            let ir = max(w * 0.022, 1.8)
            let ix = left + 2 + (i.isMultiple(of: 2) ? 1.5 : -1.5)
            let iy = baseY - h * (0.52 - CGFloat(i) * 0.10)
            ctx.fill(
                Path(ellipseIn: CGRect(x: ix - ir, y: iy - ir, width: ir * 2, height: ir * 2)),
                with: .color(col(i.isMultiple(of: 2) ? 0xFF47_6B4C : 0xFF77_A168, opacity: s.op)))
        }
        ctx.fill(
            Path(CGRect(x: left - 1, y: baseY - h * 0.64, width: fW + sW + 2, height: h * 0.048)),
            with: .color(col(0xFFD8_D0C6, opacity: s.op)))
        for row in 0...1 {
            for colIdx in 0...2 {
                drawCutoutWindow(
                    s, x: left + fW * (0.07 + CGFloat(colIdx) * 0.30), y: baseY - h * (0.52 - CGFloat(row) * 0.24),
                    w: fW * 0.22, h: h * 0.18, in: &ctx)
            }
        }
        drawBush(s, bx: left + fW + sW + w * 0.06, by: baseY, scale: w * 0.08, in: &ctx)
    }

    private static func drawStation(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        let twX = cx - w * 0.37
        let twF = w * 0.15
        let twS = w * 0.08
        drawTwoPlaneWall(
            s, x: twX, y: baseY - h * 0.88, frontW: twF, sideW: twS, h: h * 0.78, texture: "stone", in: &ctx)
        ctx.fill(
            poly([(twX - 2, baseY - h * 0.88), (twX + twF * 0.75, baseY - h), (twX + twF, baseY - h * 0.88)]),
            with: .color(s.roofLit))
        ctx.fill(
            poly([(twX + twF * 0.75, baseY - h), (twX + twF + twS + 2, baseY - h * 0.88), (twX + twF, baseY - h * 0.88)]
            ), with: .color(s.roofShade))
        let clR = twF * 0.44
        let clC = CGPoint(x: twX + twF * 0.5, y: baseY - h * 0.74)
        let rim = clR * 1.14
        ctx.fill(
            Path(ellipseIn: CGRect(x: clC.x - rim, y: clC.y - rim, width: rim * 2, height: rim * 2)),
            with: .color(col(0xFFC5_9B50, opacity: s.op)))
        ctx.fill(
            Path(ellipseIn: CGRect(x: clC.x - clR, y: clC.y - clR, width: clR * 2, height: clR * 2)),
            with: .color(col(0xFFFF_F8E8, opacity: s.op)))
        for t in 0..<12 {
            let ang = CGFloat(t) * (.pi / 6.0)
            let tr: CGFloat = t.isMultiple(of: 3) ? 1.3 : 0.7
            ctx.fill(
                Path(
                    ellipseIn: CGRect(
                        x: clC.x + cos(ang) * clR * 0.78 - tr, y: clC.y + sin(ang) * clR * 0.78 - tr, width: tr * 2,
                        height: tr * 2)), with: .color(col(0xFF42_322E, opacity: s.op)))
        }
        ctx.fill(
            Path(CGRect(x: clC.x - 1, y: clC.y - clR * 0.58, width: 2, height: clR * 0.58)),
            with: .color(col(0xFF42_322E, opacity: s.op)))
        drawCutoutWindow(s, x: clC.x - twF * 0.24, y: baseY - h * 0.54, w: twF * 0.48, h: h * 0.22, in: &ctx)
        ctx.fill(
            Path(CGRect(x: cx - w * 0.46, y: baseY - h * 0.10, width: w * 0.92, height: h * 0.10)),
            with: .color(col(0xFFCB_BBA0, opacity: s.op)))
        ctx.fill(
            Path(CGRect(x: cx - w * 0.45, y: baseY - h * 0.04, width: w * 0.90, height: h * 0.022)),
            with: .color(col(0xFFE2_B84E, opacity: s.op)))
        let left = cx - w * 0.14
        let cw = w * 0.60
        drawCutoutWindow(s, x: left + cw * 0.24, y: baseY - h * 0.46, w: cw * 0.52, h: h * 0.36, in: &ctx)
        var vault = Path()
        vault.move(to: CGPoint(x: left - w * 0.03, y: baseY - h * 0.50))
        vault.addCurve(
            to: CGPoint(x: left + cw + w * 0.03, y: baseY - h * 0.50),
            control1: CGPoint(x: left + cw * 0.22, y: baseY - h * 0.86),
            control2: CGPoint(x: left + cw * 0.78, y: baseY - h * 0.86))
        vault.closeSubpath()
        ctx.fill(vault, with: .color(s.roofLit))
    }

    private static func drawMarket(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        let sx = cx - w * 0.46
        let sw = w * 0.40
        ctx.fill(
            Path(CGRect(x: sx, y: baseY - h * 0.25, width: sw, height: h * 0.25)),
            with: .color(col(0xFFBA_885E, opacity: s.op)))
        for (idx, argb) in [UInt32(0xFFE5_7449), 0xFFF2_B63D, 0xFF6B_9C52].enumerated() {
            let bx = sx + sw * (0.06 + CGFloat(idx) * 0.30)
            ctx.fill(
                Path(
                    roundedRect: CGRect(x: bx, y: baseY - h * 0.29, width: sw * 0.25, height: h * 0.07),
                    cornerRadius: 1.5), with: .color(col(0xFF7D_5236, opacity: s.op)))
            let cr = sw * 0.06
            ctx.fill(
                Path(
                    ellipseIn: CGRect(x: bx + sw * 0.12 - cr, y: baseY - h * 0.31 - cr, width: cr * 2, height: cr * 2)),
                with: .color(col(argb, opacity: s.op)))
        }
        drawAwning(
            s, left: sx - w * 0.02, right: sx + sw + w * 0.02, topY: baseY - h * 0.68, botY: baseY - h * 0.50,
            primary: col(0xFFC8_5D4A, opacity: s.op), in: &ctx)
        let rx = cx + w * 0.02
        let rw = w * 0.44
        drawTwoPlaneWall(
            s, x: rx, y: baseY - h * 0.58, frontW: rw * 0.78, sideW: rw * 0.22, h: h * 0.58, texture: "wood", in: &ctx)
        ctx.fill(
            Path(CGRect(x: rx - 1, y: baseY - h * 0.54, width: rw + 2, height: h * 0.042)),
            with: .color(col(0xFFBA_885E, opacity: s.op)))
        drawCutoutWindow(s, x: rx + rw * 0.10, y: baseY - h * 0.36, w: rw * 0.62, h: h * 0.28, in: &ctx)
        for i in 0...2 {
            let nx = rx + rw * (0.06 + CGFloat(i) * 0.24)
            ctx.fill(
                Path(
                    roundedRect: CGRect(x: nx, y: baseY - h * 0.50, width: rw * 0.20, height: h * 0.18), cornerRadius: 2
                ), with: .color(col(i.isMultiple(of: 2) ? 0xFF31_4462 : 0xFF28_3650, opacity: s.op)))
        }
        ctx.fill(
            poly([
                (rx - w * 0.04, baseY - h * 0.54), (rx + rw * 0.40, baseY - h * 0.72),
                (rx + rw * 0.78, baseY - h * 0.54)
            ]), with: .color(s.roofLit))
        ctx.fill(
            poly([
                (rx + rw * 0.40, baseY - h * 0.72), (rx + rw + w * 0.06, baseY - h * 0.54),
                (rx + rw * 0.78, baseY - h * 0.54)
            ]), with: .color(s.roofShade))
        drawChochinLantern(s, cx: rx + rw * 0.07, cy: baseY - h * 0.40, lw: w * 0.058, lh: h * 0.11, in: &ctx)
        drawChochinLantern(s, cx: rx + rw * 0.89, cy: baseY - h * 0.40, lw: w * 0.058, lh: h * 0.11, in: &ctx)
    }

    private static func drawBathhouse(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - w * 0.46, y: baseY - h * 0.02, width: w * 0.92, height: h * 0.12)),
            with: .color(col(s.isNight ? 0xFF2A_6876 : 0xFF56_B0B8, opacity: 0.92 * s.op)))
        ctx.fill(
            Path(
                roundedRect: CGRect(x: cx - w * 0.28, y: baseY + h * 0.015, width: w * 0.28, height: 2.5),
                cornerRadius: 1.2), with: .color(col(0xFFDF_F8FA, opacity: 0.55 * s.op)))
        let sr1 = max(w * 0.032, 2.0)
        let sr2 = max(w * 0.038, 2.2)
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - w * 0.26 - sr1, y: baseY - h * 0.05 - sr1, width: sr1 * 2, height: sr1 * 2)),
            with: .color(Color.white.opacity(0.34 * s.op)))
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx + w * 0.20 - sr2, y: baseY - h * 0.07 - sr2, width: sr2 * 2, height: sr2 * 2)),
            with: .color(Color.white.opacity(0.26 * s.op)))
        var vault = Path()
        vault.move(to: CGPoint(x: cx - w * 0.40, y: baseY))
        vault.addLine(to: CGPoint(x: cx - w * 0.40, y: baseY - h * 0.42))
        vault.addCurve(
            to: CGPoint(x: cx + w * 0.40, y: baseY - h * 0.42),
            control1: CGPoint(x: cx - w * 0.22, y: baseY - h * 0.92),
            control2: CGPoint(x: cx + w * 0.22, y: baseY - h * 0.92))
        vault.addLine(to: CGPoint(x: cx + w * 0.40, y: baseY))
        vault.closeSubpath()
        ctx.fill(vault, with: .color(s.wallLit))
        ctx.drawLayer { layer in
            layer.clip(to: vault)
            drawWoodPlanks(s, x: cx - w * 0.40, y: baseY - h * 0.92, w: w * 0.80, h: h * 0.92, count: 12, in: &layer)
            layer.fill(
                Path(CGRect(x: cx - w * 0.40, y: baseY - h * 0.92, width: w * 0.80, height: h * 0.92)),
                with: .linearGradient(
                    Gradient(colors: [.clear, s.wallShade.opacity(0.55 * s.op)]),
                    startPoint: CGPoint(x: cx - w * 0.08, y: baseY), endPoint: CGPoint(x: cx + w * 0.40, y: baseY)))
        }
        var glass = Path()
        glass.move(to: CGPoint(x: cx - w * 0.28, y: baseY - h * 0.48))
        glass.addCurve(
            to: CGPoint(x: cx + w * 0.28, y: baseY - h * 0.48),
            control1: CGPoint(x: cx - w * 0.14, y: baseY - h * 0.80),
            control2: CGPoint(x: cx + w * 0.14, y: baseY - h * 0.80))
        glass.closeSubpath()
        ctx.fill(glass, with: .color(s.isNight ? s.glow.opacity(0.90 * s.op) : s.roofLit.opacity(0.90 * s.op)))
        ctx.fill(
            Path(CGRect(x: cx - w * 0.24, y: baseY - h * 0.62, width: w * 0.48, height: 1.8)),
            with: .color(col(0xFF6B_4E3C, opacity: s.op)))
        drawCutoutWindow(s, x: cx - w * 0.13, y: baseY - h * 0.34, w: w * 0.26, h: h * 0.34, in: &ctx)
        let umbR = w * 0.09
        ctx.fill(
            Path { p in
                p.addArc(
                    center: CGPoint(x: cx + w * 0.35, y: baseY - h * 0.17), radius: umbR, startAngle: .degrees(180),
                    endAngle: .degrees(360), clockwise: false)
                p.closeSubpath()
            }, with: .color(col(0xFFD9_6E56, opacity: s.op)))
        drawBush(s, bx: cx - w * 0.42, by: baseY, scale: w * 0.075, in: &ctx)
    }

    private static func drawAirportTerminal(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        ctx.fill(
            poly([
                (cx - w * 0.11, baseY - h * 0.26), (cx - w * 0.06, baseY - h * 0.72), (cx + w * 0.01, baseY - h * 0.72),
                (cx + w * 0.01, baseY - h * 0.26)
            ]), with: .color(s.wallLit))
        ctx.fill(
            poly([
                (cx + w * 0.01, baseY - h * 0.26), (cx + w * 0.01, baseY - h * 0.72), (cx + w * 0.06, baseY - h * 0.72),
                (cx + w * 0.11, baseY - h * 0.26)
            ]), with: .color(s.wallShade))
        ctx.fill(
            poly([
                (cx - w * 0.11, baseY - h * 0.72), (cx - w * 0.18, baseY - h * 0.87), (cx + w * 0.02, baseY - h * 0.87),
                (cx + w * 0.02, baseY - h * 0.72)
            ]), with: .color(s.isNight ? s.glow.opacity(0.94 * s.op) : col(0xFF8A_BCC4, opacity: 0.94 * s.op)))
        ctx.fill(
            poly([
                (cx + w * 0.02, baseY - h * 0.72), (cx + w * 0.02, baseY - h * 0.87), (cx + w * 0.18, baseY - h * 0.87),
                (cx + w * 0.11, baseY - h * 0.72)
            ]), with: .color(col(s.isNight ? 0xFFE6_B650 : 0xFF63_949C, opacity: 0.94 * s.op)))
        ctx.fill(
            Path(
                roundedRect: CGRect(x: cx - w * 0.20, y: baseY - h * 0.91, width: w * 0.40, height: h * 0.048),
                cornerRadius: 3), with: .color(col(0xFF4F_5D6B, opacity: s.op)))
        let br = max(w * 0.025, 2.0)
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - br, y: baseY - h * 0.99 - br, width: br * 2, height: br * 2)),
            with: .color(col(0xFFE2_6658, opacity: s.op)))
        drawTwoPlaneWall(
            s, x: cx - w * 0.40, y: baseY - h * 0.25, frontW: w * 0.56, sideW: w * 0.24, h: h * 0.25,
            texture: "plaster", in: &ctx)
        ctx.fill(
            poly([
                (cx - w * 0.46, baseY - h * 0.30), (cx, baseY - h * 0.44), (cx, baseY - h * 0.34),
                (cx - w * 0.44, baseY - h * 0.24)
            ]), with: .color(s.roofLit))
        ctx.fill(
            poly([
                (cx, baseY - h * 0.44), (cx + w * 0.46, baseY - h * 0.30), (cx + w * 0.44, baseY - h * 0.24),
                (cx, baseY - h * 0.34)
            ]), with: .color(s.roofShade))
        for i in -1...1 {
            drawCutoutWindow(
                s, x: cx + CGFloat(i) * w * 0.24 - w * 0.08, y: baseY - h * 0.21, w: w * 0.16, h: h * 0.15, in: &ctx)
        }
    }
}
