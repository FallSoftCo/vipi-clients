import SwiftUI
import VipiCore

/// Grouped immutable drawing spec for all 10 lineless cut-paper VipiTown vignettes on iOS.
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

/// Lineless Monument Valley × Studio Ghibli cut-paper SwiftUI `Canvas` renderers for all 10
/// VipiTown structures, matching Android `HorizonArchitectureArtwork.kt` +
/// `HorizonArchitectureDetails.kt` 1:1 (two-plane 3/4 lighting, cast eaves shadow, recessed
/// glowing windows with thin filled mullions, ZERO dark wireframe outlines).
enum HorizonStructuresPainter {
    private static func col(_ argb: UInt32, opacity: Double = 1.0) -> Color {
        HorizonArtworkPainter.color(argb, opacity: opacity)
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
        let mix: CGFloat = wash.isSanctuaryDesaturated ? 0.55 : 0.16
        let roofMix: CGFloat = wash.isSanctuaryDesaturated ? 0.50 : 0.10
        let wallBase = HorizonSceneGeometry.lerpArgb(recipe.wallTintArgb, wash.structureFillArgb, mix)
        let roofBase = HorizonSceneGeometry.lerpArgb(recipe.roofTintArgb, wash.distantHillArgb, roofMix)
        let shadeAnchor: UInt32 = isNight ? 0xFF1F_1930 : 0xFF6B_5C6E
        let shadowCol = col(isNight ? 0xFF0E_0A1A : 0xFF3E_2C3E, opacity: (isNight ? 0.44 : 0.18) * op)
        let glowScale = wash.isSanctuaryDesaturated ? Double(recipe.dimmedSanctuaryGlowFactor) : 1.0
        let spec = StructureDrawSpec(
            cx: cx, baseY: baseY, w: w, h: h,
            wallLit: col(wallBase, opacity: op),
            wallShade: col(HorizonSceneGeometry.lerpArgb(wallBase, shadeAnchor, isNight ? 0.46 : 0.24), opacity: op),
            roofLit: col(roofBase, opacity: op),
            roofShade: col(HorizonSceneGeometry.lerpArgb(roofBase, shadeAnchor, isNight ? 0.52 : 0.30), opacity: op),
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
        in ctx: inout GraphicsContext
    ) {
        ctx.fill(Path(CGRect(x: x, y: y, width: frontW + 0.5, height: h)), with: .color(s.wallLit))
        if sideW > 0.5 {
            ctx.fill(Path(CGRect(x: x + frontW, y: y, width: sideW, height: h)), with: .color(s.wallShade))
        }
        let ph = max(h * 0.09, 2.5)
        ctx.fill(Path(CGRect(x: x, y: y + h - ph, width: frontW + sideW, height: ph)), with: .color(s.wallShade))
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
                    Gradient(colors: [s.glow.opacity(0.48 * s.op), .clear]), center: c, startRadius: 1, endRadius: gr))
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
            with: .color(s.shadow.opacity(0.48 * s.op)))
        ctx.fill(
            Path(roundedRect: CGRect(x: x, y: y, width: w, height: h), cornerRadius: w * 0.14),
            with: .color(s.glow))
        let mCol = col(s.isNight ? 0xFF28_1F34 : 0xFFFF_F8EC, opacity: 0.85 * s.op)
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
                with: .color(idx % 2 == 0 ? primary : s.wallLit))
            var scallop = Path()
            scallop.move(to: CGPoint(x: sx0, y: botY))
            scallop.addLine(to: CGPoint(x: sx1, y: botY))
            scallop.addQuadCurve(
                to: CGPoint(x: sx0, y: botY),
                control: CGPoint(x: (sx0 + sx1) * 0.5, y: botY + (botY - topY) * 0.52))
            scallop.closeSubpath()
            ctx.fill(scallop, with: .color(idx % 2 == 0 ? s.roofShade : s.wallShade))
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
            ]), with: .color(col(0xFF5D_6B7A, opacity: s.op)))
        ctx.fill(
            poly([
                (left + fW, baseY - h * 0.89), (left + fW + sW - w * 0.04, baseY - h * 0.89),
                (left + fW + sW + w * 0.04, eavesY), (left + fW, eavesY)
            ]), with: .color(col(0xFF42_4E5C, opacity: s.op)))
        ctx.fill(
            Path(
                roundedRect: CGRect(x: left + fW * 0.34, y: baseY - h * 0.92, width: w * 0.19, height: h * 0.24),
                cornerRadius: w * 0.09), with: .color(s.wallLit))
        drawCutoutWindow(s, x: left + fW * 0.38, y: baseY - h * 0.86, w: w * 0.11, h: h * 0.13, in: &ctx)
        drawTwoPlaneWall(s, x: left, y: eavesY, frontW: fW, sideW: sW, h: h * 0.68, in: &ctx)
        ctx.fill(Path(CGRect(x: left, y: eavesY, width: fW + sW, height: h * 0.055)), with: .color(s.shadow))
        ctx.fill(
            Path(
                roundedRect: CGRect(x: left + fW * 0.12, y: baseY - h * 0.63, width: fW * 0.76, height: h * 0.095),
                cornerRadius: 3), with: .color(col(0xFF4C_332D, opacity: s.op)))
        drawCutoutWindow(
            s, x: left + fW * 0.10, y: baseY - h * 0.31, w: fW * 0.44, h: h * 0.24, flowerbox: true, in: &ctx)
        drawCutoutWindow(s, x: left + fW * 0.62, y: baseY - h * 0.31, w: fW * 0.28, h: h * 0.31, in: &ctx)
        drawAwning(
            s, left: left - w * 0.04, right: left + fW + w * 0.02, topY: baseY - h * 0.46, botY: baseY - h * 0.34,
            primary: col(s.recipe.awningPrimaryArgb, opacity: s.op), in: &ctx)
        drawBush(s, bx: left + fW + sW + w * 0.04, by: baseY, scale: w * 0.085, in: &ctx)
    }

    private static func drawPark(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        let trunk = col(s.recipe.roofTintArgb, opacity: s.op)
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
            poly([(gl - w * 0.07, roofY + h * 0.03), (cx, roofY - h * 0.26), (cx + gw * 0.06, roofY + h * 0.03)]),
            with: .color(col(0xFF6B_9888, opacity: s.op)))
        ctx.fill(
            poly([(cx + gw * 0.06, roofY + h * 0.03), (cx, roofY - h * 0.26), (gl + gw + w * 0.07, roofY + h * 0.03)]),
            with: .color(col(0xFF47_6B5E, opacity: s.op)))
        let ly = roofY + h * 0.13
        let lr = w * 0.14
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - lr, y: ly - lr, width: lr * 2, height: lr * 2)),
            with: .radialGradient(
                Gradient(colors: [s.glow.opacity(0.72), .clear]), center: CGPoint(x: cx, y: ly), startRadius: 1,
                endRadius: lr))
        let cr = max(w * 0.028, 2.0)
        ctx.fill(Path(ellipseIn: CGRect(x: cx - cr, y: ly - cr, width: cr * 2, height: cr * 2)), with: .color(s.glow))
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
            with: .color(s.roofShade))
        drawSoftSteam(s, x: left + fW * 0.22, topY: baseY - h * 0.92, in: &ctx)
        drawTwoPlaneWall(s, x: left, y: wallTop, frontW: fW, sideW: sW, h: h * 0.50, in: &ctx)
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
            s, x: left + fW * 0.14, y: baseY - h * 0.35, w: fW * 0.38, h: h * 0.21, shutters: col(0xFF5D_7A68),
            flowerbox: true, in: &ctx)
        ctx.fill(
            Path(
                roundedRect: CGRect(x: left + fW * 0.66, y: baseY - h * 0.30, width: fW * 0.24, height: h * 0.30),
                cornerRadius: w * 0.06), with: .color(col(s.recipe.trimAccentArgb, opacity: s.op)))
        drawBush(s, bx: left - w * 0.03, by: baseY, scale: w * 0.09, in: &ctx)
    }

    private static func drawSleepingCottage(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let copy = StructureDrawSpec(
            cx: s.cx, baseY: s.baseY, w: s.w * 0.96, h: s.h * 0.94,
            wallLit: s.wallLit, wallShade: s.wallShade, roofLit: s.roofLit, roofShade: s.roofShade,
            shadow: s.shadow, glow: s.glow, recipe: s.recipe, op: s.op,
            phase: s.phase, reduceMotion: true, isNight: s.isNight)
        drawHome(copy, in: &ctx)
        let lift = s.reduceMotion ? 0 : sin(s.phase * 2 * .pi) * s.h * 0.04
        ctx.fill(
            Path(
                ellipseIn: CGRect(
                    x: s.cx + s.w * 0.24 - 2.2, y: s.baseY - s.h * 0.92 + lift - 2.2, width: 4.4, height: 4.4)),
            with: .color(s.glow.opacity(0.68 * s.op)))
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
        let fr = max(w * 0.028, 2.0)
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - fr, y: baseY - h * 0.94 - fr, width: fr * 2, height: fr * 2)),
            with: .color(col(0xFFD9_B266, opacity: s.op)))
        drawTwoPlaneWall(s, x: left, y: wallTop, frontW: bw * 0.78, sideW: bw * 0.22, h: h * 0.50, in: &ctx)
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
        let skyTint = col(s.isNight ? 0xFFFF_DE8A : 0xFFA0_C3D0, opacity: 0.88 * s.op)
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
        drawTwoPlaneWall(s, x: left, y: baseY - h * 0.64, frontW: fW, sideW: sW, h: h * 0.64, in: &ctx)
        ctx.fill(
            Path(CGRect(x: left - 1, y: baseY - h * 0.64, width: fW + sW + 2, height: h * 0.048)),
            with: .color(s.roofShade))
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
        drawTwoPlaneWall(s, x: twX, y: baseY - h * 0.88, frontW: twF, sideW: twS, h: h * 0.78, in: &ctx)
        ctx.fill(
            poly([(twX - 2, baseY - h * 0.88), (twX + twF * 0.75, baseY - h), (twX + twF, baseY - h * 0.88)]),
            with: .color(s.roofLit))
        ctx.fill(
            poly([(twX + twF * 0.75, baseY - h), (twX + twF + twS + 2, baseY - h * 0.88), (twX + twF, baseY - h * 0.88)]
            ), with: .color(s.roofShade))
        let clR = twF * 0.42
        let clC = CGPoint(x: twX + twF * 0.5, y: baseY - h * 0.74)
        ctx.fill(
            Path(ellipseIn: CGRect(x: clC.x - clR, y: clC.y - clR, width: clR * 2, height: clR * 2)),
            with: .color(col(0xFFFF_F8E8, opacity: s.op)))
        ctx.fill(
            Path(CGRect(x: clC.x - 1, y: clC.y - clR * 0.58, width: 2, height: clR * 0.58)),
            with: .color(col(0xFF42_322E, opacity: s.op)))
        drawCutoutWindow(s, x: clC.x - twF * 0.24, y: baseY - h * 0.54, w: twF * 0.48, h: h * 0.22, in: &ctx)
        ctx.fill(
            Path(CGRect(x: cx - w * 0.46, y: baseY - h * 0.10, width: w * 0.92, height: h * 0.10)),
            with: .color(s.wallLit))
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
        drawTwoPlaneWall(s, x: sx, y: baseY - h * 0.25, frontW: sw * 0.78, sideW: sw * 0.22, h: h * 0.25, in: &ctx)
        for (idx, argb) in [UInt32(0xFFE5_7449), 0xFFF2_B63D, 0xFF7C_A456].enumerated() {
            let bx = sx + sw * (0.06 + CGFloat(idx) * 0.30)
            let cr = sw * 0.06
            ctx.fill(
                Path(
                    ellipseIn: CGRect(x: bx + sw * 0.12 - cr, y: baseY - h * 0.29 - cr, width: cr * 2, height: cr * 2)),
                with: .color(col(argb, opacity: s.op)))
        }
        drawAwning(
            s, left: sx - w * 0.02, right: sx + sw + w * 0.02, topY: baseY - h * 0.68, botY: baseY - h * 0.50,
            primary: col(0xFFC8_5D4A, opacity: s.op), in: &ctx)
        let rx = cx + w * 0.02
        let rw = w * 0.44
        drawTwoPlaneWall(s, x: rx, y: baseY - h * 0.58, frontW: rw * 0.78, sideW: rw * 0.22, h: h * 0.58, in: &ctx)
        drawCutoutWindow(s, x: rx + rw * 0.10, y: baseY - h * 0.36, w: rw * 0.62, h: h * 0.28, in: &ctx)
        for i in 0...2 {
            let nx = rx + rw * (0.06 + CGFloat(i) * 0.24)
            ctx.fill(
                Path(
                    roundedRect: CGRect(x: nx, y: baseY - h * 0.50, width: rw * 0.20, height: h * 0.18), cornerRadius: 2
                ), with: .color(col(i % 2 == 0 ? 0xFF3E_4E68 : 0xFF2D_394E, opacity: s.op)))
        }
        ctx.fill(
            poly([
                (rx - w * 0.04, baseY - h * 0.54), (rx + rw * 0.40, baseY - h * 0.72),
                (rx + rw * 0.78, baseY - h * 0.54)
            ]), with: .color(col(0xFF4A_5362, opacity: s.op)))
        ctx.fill(
            poly([
                (rx + rw * 0.40, baseY - h * 0.72), (rx + rw + w * 0.06, baseY - h * 0.54),
                (rx + rw * 0.78, baseY - h * 0.54)
            ]), with: .color(col(0xFF32_3944, opacity: s.op)))
        let lr = max(w * 0.03, 2.0)
        ctx.fill(
            Path(ellipseIn: CGRect(x: rx + rw * 0.08 - lr, y: baseY - h * 0.41 - lr, width: lr * 2, height: lr * 2)),
            with: .color(col(0xFFE0_624C, opacity: s.op)))
    }

    private static func drawBathhouse(_ s: StructureDrawSpec, in ctx: inout GraphicsContext) {
        let (cx, baseY, w, h) = (s.cx, s.baseY, s.w, s.h)
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - w * 0.46, y: baseY - h * 0.02, width: w * 0.92, height: h * 0.12)),
            with: .color(col(s.isNight ? 0xFF2B_6878 : 0xFF5C_B2BA, opacity: 0.90 * s.op)))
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
        ctx.fill(
            Path(CGRect(x: cx - w * 0.40, y: baseY - h * 0.26, width: w * 0.52, height: h * 0.26)),
            with: .color(col(0xFFB8_8B68, opacity: 0.92 * s.op)))
        ctx.fill(
            Path(CGRect(x: cx + w * 0.12, y: baseY - h * 0.26, width: w * 0.28, height: h * 0.26)),
            with: .color(col(0xFF9C_7050, opacity: 0.92 * s.op)))
        var glass = Path()
        glass.move(to: CGPoint(x: cx - w * 0.28, y: baseY - h * 0.48))
        glass.addCurve(
            to: CGPoint(x: cx + w * 0.28, y: baseY - h * 0.48),
            control1: CGPoint(x: cx - w * 0.14, y: baseY - h * 0.80),
            control2: CGPoint(x: cx + w * 0.14, y: baseY - h * 0.80))
        glass.closeSubpath()
        ctx.fill(glass, with: .color(s.isNight ? s.glow.opacity(0.90 * s.op) : col(0xFF95_C4CC, opacity: 0.90 * s.op)))
        drawCutoutWindow(s, x: cx - w * 0.13, y: baseY - h * 0.34, w: w * 0.26, h: h * 0.34, in: &ctx)
        let umbR = w * 0.09
        ctx.fill(
            Path { p in
                p.addArc(
                    center: CGPoint(x: cx + w * 0.35, y: baseY - h * 0.17), radius: umbR, startAngle: .degrees(180),
                    endAngle: .degrees(360), clockwise: false)
                p.closeSubpath()
            }, with: .color(col(0xFFD9_725B, opacity: s.op)))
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
            ]), with: .color(s.isNight ? s.glow.opacity(0.94 * s.op) : col(0xFFAA_D2D6, opacity: 0.94 * s.op)))
        ctx.fill(
            poly([
                (cx + w * 0.02, baseY - h * 0.72), (cx + w * 0.02, baseY - h * 0.87), (cx + w * 0.18, baseY - h * 0.87),
                (cx + w * 0.11, baseY - h * 0.72)
            ]), with: .color(col(s.isNight ? 0xFFE6_B650 : 0xFF7C_A7AC, opacity: 0.94 * s.op)))
        ctx.fill(
            Path(
                roundedRect: CGRect(x: cx - w * 0.20, y: baseY - h * 0.91, width: w * 0.40, height: h * 0.048),
                cornerRadius: 3), with: .color(s.roofShade))
        let br = max(w * 0.025, 2.0)
        ctx.fill(
            Path(ellipseIn: CGRect(x: cx - br, y: baseY - h * 0.99 - br, width: br * 2, height: br * 2)),
            with: .color(col(0xFFE2_6658, opacity: s.op)))
        drawTwoPlaneWall(
            s, x: cx - w * 0.40, y: baseY - h * 0.25, frontW: w * 0.56, sideW: w * 0.24, h: h * 0.25, in: &ctx)
        ctx.fill(
            poly([
                (cx - w * 0.46, baseY - h * 0.30), (cx, baseY - h * 0.44), (cx, baseY - h * 0.34),
                (cx - w * 0.44, baseY - h * 0.24)
            ]), with: .color(col(0xFFB8_8864, opacity: s.op)))
        ctx.fill(
            poly([
                (cx, baseY - h * 0.44), (cx + w * 0.46, baseY - h * 0.30), (cx + w * 0.44, baseY - h * 0.24),
                (cx, baseY - h * 0.34)
            ]), with: .color(col(0xFF8C_6244, opacity: s.op)))
        for i in -1...1 {
            drawCutoutWindow(
                s, x: cx + CGFloat(i) * w * 0.24 - w * 0.08, y: baseY - h * 0.21, w: w * 0.16, h: h * 0.15, in: &ctx)
        }
    }
}
