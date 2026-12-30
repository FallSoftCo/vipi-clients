import SwiftUI
import VipiCore

/// 4-plane v3 SwiftUI `Canvas` atmosphere, distant rooftop skyline silhouette, continuous street
/// infill, foreshortened cobblestone promenade with amber spill pools, gooseneck lamps, festoon
/// string lights, fireflies, and stylized strolling animal friends matching Android 1:1.
enum HorizonArtworkPainter {
    static func isNightWash(_ wash: HorizonSkyWash) -> Bool {
        Double((wash.zenithArgb >> 16) & 0xFF) < 70
    }

    static func color(_ argb: UInt32, opacity: Double = 1.0) -> Color {
        let r = Double((argb >> 16) & 0xFF) / 255.0
        let g = Double((argb >> 8) & 0xFF) / 255.0
        let b = Double(argb & 0xFF) / 255.0
        return Color(.sRGB, red: r, green: g, blue: b, opacity: opacity)
    }

    static func drawSkyAndHills(
        layout: HorizonSceneLayout,
        phase: CGFloat,
        reduceMotion: Bool,
        includeProceduralHills: Bool = true,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let wash = layout.skyWash
        let isNight = isNightWash(wash)
        let atmo = HorizonArchitectureCatalog.atmosphere(
            for: wash.phase, darkTheme: isNight, aloneTimeActive: wash.isSanctuaryDesaturated
        )
        drawSkyBloomsStarsAndClouds(
            layout: layout, atmo: atmo, phase: phase, reduceMotion: reduceMotion,
            in: &context, size: size
        )
        guard includeProceduralHills else { return }
        let metrics = HorizonArchitectureCatalog.promenadeMetrics(
            canvasHeightPt: layout.canvasHeightPt, expandFraction: layout.expandFraction
        )
        drawDistantHillsAndSkyline(
            wash: wash, groundY: metrics.groundYPt, expand: layout.expandFraction,
            isNight: isNight, in: &context, size: size
        )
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
            Path(rect),
            with: .linearGradient(skyGradient, startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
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

    private static func drawDistantHillsAndSkyline(
        wash: HorizonSkyWash, groundY: CGFloat, expand: CGFloat, isNight: Bool,
        in context: inout GraphicsContext, size: CGSize
    ) {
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
        context.fill(farHill, with: .color(color(wash.distantHillArgb, opacity: isNight ? 0.52 : 0.32)))

        let skyBase = groundY - (10 + 16 * expand)
        let unitH: CGFloat = 26 + 30 * expand
        let segs: [(CGFloat, CGFloat)] = [
            (0.00, 0.52), (0.08, 0.52), (0.11, 0.82), (0.14, 0.54), (0.22, 0.54),
            (0.25, 0.76), (0.31, 0.76), (0.34, 0.48), (0.42, 0.48), (0.45, 0.96),
            (0.49, 0.96), (0.52, 0.60), (0.62, 0.60), (0.66, 1.02), (0.70, 1.02),
            (0.73, 0.62), (0.84, 0.62), (0.88, 0.84), (0.93, 0.54), (1.00, 0.60)
        ]
        var skyline = Path()
        skyline.move(to: CGPoint(x: 0, y: size.height))
        for (fx, hy) in segs {
            skyline.addLine(to: CGPoint(x: size.width * fx, y: skyBase - unitH * hy))
        }
        skyline.addLine(to: CGPoint(x: size.width, y: size.height))
        skyline.closeSubpath()
        context.fill(skyline, with: .color(color(wash.distantHillArgb, opacity: isNight ? 0.58 : 0.28)))

        var midHill = Path()
        midHill.move(to: CGPoint(x: 0, y: groundY - 6))
        midHill.addCurve(
            to: CGPoint(x: size.width, y: groundY - 18),
            control1: CGPoint(x: size.width * 0.30, y: groundY - 26),
            control2: CGPoint(x: size.width * 0.66, y: groundY - 2))
        midHill.addLine(to: CGPoint(x: size.width, y: size.height))
        midHill.addLine(to: CGPoint(x: 0, y: size.height))
        midHill.closeSubpath()
        context.fill(midHill, with: .color(color(wash.distantHillArgb, opacity: isNight ? 0.68 : 0.38)))
    }

    static func drawMidgroundStreetInfill(
        layout: HorizonSceneLayout,
        density: HorizonStreetscapeDensity = .suburban,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        guard !layout.isCalmEmptyDaySky else { return }
        let wash = layout.skyWash
        let metrics = HorizonArchitectureCatalog.promenadeMetrics(
            canvasHeightPt: layout.canvasHeightPt, expandFraction: layout.expandFraction
        )
        let groundY = metrics.groundYPt
        let isNight = isNightWash(wash)
        let sc = max(size.width / 560, 0.45)
        if density == .rural {
            let wallLit = color(isNight ? 0xFF4B_4250 : 0xFFCB_BBA4)
            let wallSh = color(isNight ? 0xFF33_2C3C : 0xFF9F_8F7B)
            let rail = color(isNight ? 0xFF3E_3034 : 0xFF8E_6D4F)
            let postH = (12 + 8 * layout.expandFraction) * sc
            let segW = 28 * sc
            var x: CGFloat = 0
            var idx = 0
            while x < size.width + segW {
                let sw = (14 + CGFloat(idx % 3) * 5) * sc
                let sh = (6 + CGFloat(idx % 2) * 3) * sc
                context.fill(
                    Path(roundedRect: CGRect(x: x, y: groundY - sh, width: sw, height: sh + 2), cornerRadius: 3.5 * sc),
                    with: .color(idx % 2 == 0 ? wallLit : wallSh))
                if idx % 3 == 0 {
                    context.fill(
                        Path(CGRect(x: x + 2, y: groundY - postH, width: 3.2 * sc, height: postH)),
                        with: .color(rail))
                }
                x += segW * 0.85
                idx += 1
            }
            context.fill(
                Path(CGRect(x: 0, y: groundY - postH * 0.76, width: size.width, height: 2.4 * sc)),
                with: .color(rail.opacity(0.85)))
            context.fill(
                Path(CGRect(x: 0, y: groundY - postH * 0.42, width: size.width, height: 2.2 * sc)),
                with: .color(rail.opacity(0.72)))
            return
        }
        let wallCol = color(wash.structureFillArgb, opacity: isNight ? 0.72 : 0.56)
        let roofCol = color(wash.distantHillArgb, opacity: isNight ? 0.80 : 0.68)
        let slots: [(CGFloat, CGFloat)] =
            density == .urban
            ? [(0.04, 76), (0.15, 88), (0.27, 72), (0.40, 96), (0.54, 80), (0.67, 92), (0.80, 78), (0.93, 86)]
            : [(0.05, 58), (0.26, 50), (0.46, 54), (0.66, 56), (0.84, 52), (0.96, 60)]
        for (idx, (fx, baseH)) in slots.enumerated() {
            let bw = (density == .urban ? 58 : 52 + CGFloat(idx % 2) * 12) * sc
            let bh = (baseH * (0.68 + 0.34 * layout.expandFraction)) * sc
            let bx = size.width * fx - bw * 0.5
            let by = groundY - bh
            context.fill(Path(CGRect(x: bx, y: by, width: bw, height: bh)), with: .color(wallCol))
            var roof = Path()
            if density == .urban {
                roof.addRect(CGRect(x: bx - sc, y: by - 5 * sc, width: bw + 2 * sc, height: 5 * sc))
            } else if idx % 2 == 0 {
                roof.move(to: CGPoint(x: bx - 3 * sc, y: by + 2))
                roof.addLine(to: CGPoint(x: bx + bw * 0.5, y: by - bh * 0.28))
                roof.addLine(to: CGPoint(x: bx + bw + 3 * sc, y: by + 2))
            } else {
                roof.move(to: CGPoint(x: bx - 2 * sc, y: by + 2))
                roof.addLine(to: CGPoint(x: bx + bw * 0.14, y: by - bh * 0.22))
                roof.addLine(to: CGPoint(x: bx + bw * 0.86, y: by - bh * 0.22))
                roof.addLine(to: CGPoint(x: bx + bw + 2 * sc, y: by + 2))
            }
            roof.closeSubpath()
            context.fill(roof, with: .color(roofCol))
        }
        guard density == .suburban else { return }
        let hedgeR = (10 + 12 * layout.expandFraction) * sc
        let deepHedge = color(isNight ? 0xFF20_302E : 0xFF60_7B56, opacity: 0.88)
        let litHedge = color(isNight ? 0xFF33_4942 : 0xFF8A_A670, opacity: 0.68)
        var hx = -hedgeR
        var idx = 0
        while hx < size.width + hedgeR {
            let r = hedgeR * (0.85 + CGFloat(idx % 3) * 0.14)
            context.fill(
                Path(ellipseIn: CGRect(x: hx - r * 0.6, y: groundY - r * 1.1, width: r * 1.4, height: r * 1.2)),
                with: .color(deepHedge))
            context.fill(
                Path(ellipseIn: CGRect(x: hx - r * 0.42, y: groundY - r * 1.18, width: r * 0.95, height: r * 0.74)),
                with: .color(litHedge))
            hx += 20 * sc
            idx += 1
        }
    }

    static func drawCobblestoneAndLamps(
        layout: HorizonSceneLayout,
        phase: CGFloat,
        density: HorizonStreetscapeDensity = .suburban,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let wash = layout.skyWash
        let isNight = isNightWash(wash)
        let metrics = HorizonArchitectureCatalog.promenadeMetrics(
            canvasHeightPt: layout.canvasHeightPt, expandFraction: layout.expandFraction
        )
        let atmo = HorizonArchitectureCatalog.atmosphere(
            for: wash.phase, darkTheme: isNight, aloneTimeActive: wash.isSanctuaryDesaturated
        )
        let groundY = metrics.groundYPt
        let curbY = min(metrics.curbBottomYPt, size.height)
        let sc = max(size.width / 560, 0.45)

        let endMeadow = HorizonSceneGeometry.lerpArgb(wash.foregroundMeadowArgb, wash.distantHillArgb, 0.30)
        let meadowGrad = Gradient(colors: [color(wash.foregroundMeadowArgb), color(endMeadow)])
        context.fill(
            Path(CGRect(x: 0, y: curbY, width: size.width, height: max(size.height - curbY, 1))),
            with: .linearGradient(
                meadowGrad, startPoint: CGPoint(x: 0, y: curbY), endPoint: CGPoint(x: 0, y: size.height)))

        if !layout.isCalmEmptyDaySky {
            let streetTop = HorizonSceneGeometry.lerpArgb(wash.structureFillArgb, wash.distantHillArgb, 0.24)
            let streetBot = HorizonSceneGeometry.lerpArgb(wash.structureFillArgb, wash.distantHillArgb, 0.56)
            context.fill(
                Path(CGRect(x: 0, y: groundY - 2, width: size.width, height: max(curbY - groundY + 4, 8))),
                with: .linearGradient(
                    Gradient(colors: [color(streetTop), color(streetBot)]),
                    startPoint: CGPoint(x: 0, y: groundY), endPoint: CGPoint(x: 0, y: curbY)))
            let rows = min(max(3 + Int(layout.expandFraction * 2), 3), 5)
            let span = max(curbY - groundY, 10)
            var curY = groundY + 1
            for row in 0..<rows {
                let rowH = span * (0.14 + 0.14 * (CGFloat(row + 1) / CGFloat(rows))) / 0.72
                let stoneW = (28 + CGFloat(row) * 12) * sc
                var sx: CGFloat = row % 2 == 0 ? 0 : -stoneW * 0.48
                while sx < size.width + stoneW && curY < curbY - 1 {
                    let dh = max(min(rowH, curbY - curY) - 1.6, 2)
                    let rect = CGRect(x: sx + 1, y: curY + 0.8, width: max(stoneW - 2, 2), height: dh)
                    context.stroke(
                        Path(roundedRect: rect, cornerRadius: 2.5),
                        with: .color(color(wash.structureInkArgb, opacity: 0.10)), lineWidth: 0.65)
                    sx += stoneW
                }
                curY += rowH
            }
            if density == .urban {
                let railY = groundY + (curbY - groundY) * 0.64
                let railCol = color(isNight ? 0xFFAA_B8C8 : 0xFF68_7480, opacity: 0.42)
                context.fill(Path(CGRect(x: 0, y: railY, width: size.width, height: 1.4)), with: .color(railCol))
                context.fill(
                    Path(CGRect(x: 0, y: railY + 5, width: size.width, height: 1.2)),
                    with: .color(railCol.opacity(0.75)))
            }
            var topRim = Path()
            topRim.move(to: CGPoint(x: 0, y: groundY))
            topRim.addLine(to: CGPoint(x: size.width, y: groundY))
            context.stroke(topRim, with: .color(color(wash.horizonGlowArgb, opacity: 0.60)), lineWidth: 1.4)
            var curb = Path()
            curb.move(to: CGPoint(x: 0, y: curbY))
            curb.addLine(to: CGPoint(x: size.width, y: curbY))
            context.stroke(curb, with: .color(color(wash.structureInkArgb, opacity: 0.24)), lineWidth: 1.2)
            drawStreetLampsAndStrings(
                metrics: metrics, groundY: groundY, expand: layout.expandFraction,
                wash: wash, isNight: isNight, in: &context, size: size)
        }

        if layout.expandFraction > 0.20 {
            let alpha = Double(min(max((layout.expandFraction - 0.20) / 0.80, 0), 1))
            let tuftColor = color(wash.structureInkArgb, opacity: 0.24 * alpha)
            for tuft in atmo.grassTufts {
                let tx = size.width * tuft.xFrac
                let ty = min(curbY + tuft.yOffsetFromRidgePt, size.height - 6)
                let s = tuft.scale * 4.2
                var blades = Path()
                blades.move(to: CGPoint(x: tx, y: ty))
                blades.addLine(to: CGPoint(x: tx - s * 0.6, y: ty - s))
                blades.move(to: CGPoint(x: tx, y: ty))
                blades.addLine(to: CGPoint(x: tx + s * 0.7, y: ty - s * 0.85))
                context.stroke(blades, with: .color(tuftColor), style: StrokeStyle(lineWidth: 0.9, lineCap: .round))
                if tuft.hasBlossom {
                    context.fill(
                        Path(ellipseIn: CGRect(x: tx - 1.8, y: ty - s * 1.15 - 1.8, width: 3.6, height: 3.6)),
                        with: .color(color(tuft.blossomArgb, opacity: 0.80 * alpha)))
                }
            }
            if isNight {
                let fireflies: [(CGFloat, CGFloat)] = [
                    (0.18, 0.34), (0.31, 0.66), (0.48, 0.30), (0.64, 0.58), (0.79, 0.36), (0.88, 0.68)
                ]
                let remH = max(size.height - curbY, 20)
                for (idx, (fx, fy)) in fireflies.enumerated() {
                    let pulse = 0.45 + 0.55 * abs(sin(Double(phase + CGFloat(idx) * 0.19) * .pi))
                    let pt = CGPoint(x: size.width * fx, y: curbY + remH * fy)
                    let r: CGFloat = 6
                    context.fill(
                        Path(ellipseIn: CGRect(x: pt.x - r, y: pt.y - r, width: r * 2, height: r * 2)),
                        with: .radialGradient(
                            Gradient(colors: [color(0xFFFF_EA9E, opacity: 0.68 * pulse * alpha), .clear]),
                            center: pt, startRadius: 0.5, endRadius: r))
                }
            }
        }
    }

    private static func drawStreetLampsAndStrings(
        metrics: PromenadeHorizonMetrics, groundY: CGFloat, expand: CGFloat,
        wash: HorizonSkyWash, isNight: Bool, in context: inout GraphicsContext, size: CGSize
    ) {
        let lampH = HorizonSceneGeometry.lerpCGFloat(18, 46, expand)
        let postCol = color(isNight ? 0xFF17_1320 : 0xFF42_3638, opacity: 0.82)
        var tops: [CGPoint] = []
        for frac in metrics.streetLampFracs {
            let lx = size.width * frac
            let ly = groundY - lampH
            tops.append(CGPoint(x: lx, y: ly + 2))
            var post = Path()
            post.move(to: CGPoint(x: lx, y: groundY))
            post.addLine(to: CGPoint(x: lx, y: ly))
            context.stroke(post, with: .color(postCol), style: StrokeStyle(lineWidth: 1.6, lineCap: .round))
            let hr = HorizonSceneGeometry.lerpCGFloat(10, 26, expand)
            let grad = Gradient(colors: [color(wash.windowWarmGlowArgb, opacity: isNight ? 0.72 : 0.44), .clear])
            context.fill(
                Path(ellipseIn: CGRect(x: lx - hr, y: ly - hr, width: hr * 2, height: hr * 2)),
                with: .radialGradient(grad, center: CGPoint(x: lx, y: ly), startRadius: 1, endRadius: hr))
            context.fill(
                Path(ellipseIn: CGRect(x: lx - 2.8, y: ly - 2.8, width: 5.6, height: 5.6)),
                with: .color(color(wash.windowWarmGlowArgb)))
        }
        guard tops.count >= 2 else { return }
        let sag = HorizonSceneGeometry.lerpCGFloat(8, 18, expand)
        for idx in 0..<(tops.count - 1) {
            let p0 = tops[idx]
            let p1 = tops[idx + 1]
            let mid = CGPoint(x: (p0.x + p1.x) * 0.5, y: (p0.y + p1.y) * 0.5 + sag)
            var wire = Path()
            wire.move(to: p0)
            wire.addQuadCurve(to: p1, control: mid)
            context.stroke(wire, with: .color(postCol.opacity(0.44)), lineWidth: 0.9)
            for b in 1...6 {
                let t = CGFloat(b) / 7.0
                let inv = 1 - t
                let bx = inv * inv * p0.x + 2 * inv * t * mid.x + t * t * p1.x
                let by = inv * inv * p0.y + 2 * inv * t * mid.y + t * t * p1.y
                context.fill(
                    Path(ellipseIn: CGRect(x: bx - 3.2, y: by - 3.2, width: 6.4, height: 6.4)),
                    with: .color(color(wash.windowWarmGlowArgb, opacity: isNight ? 0.46 : 0.24)))
                context.fill(
                    Path(ellipseIn: CGRect(x: bx - 1.3, y: by - 1.3, width: 2.6, height: 2.6)),
                    with: .color(color(0xFFFF_F4D2)))
            }
        }
    }

    /// Soft single-rect vertical atmospheric depth veil behind the promenade character plane so
    /// foreground figures read effortlessly against richly detailed watercolor facades.
    static func drawAtmosphericPromenadeVeil(
        promenadeFootYPt: CGFloat,
        characterHeightPt: CGFloat,
        skyWash: HorizonSkyWash,
        in context: inout GraphicsContext,
        size: CGSize
    ) {
        let startY = promenadeFootYPt - characterHeightPt * 1.45
        let endY = promenadeFootYPt + 6
        let clampedTop = max(0, startY)
        let clampedBot = min(size.height, endY)
        guard clampedBot > clampedTop else { return }

        let isNight = isNightWash(skyWash)
        let (veilArgb, peakAlpha, midAlpha): (UInt32, Double, Double)
        if isNight || skyWash.phase == .twilight {
            (veilArgb, peakAlpha, midAlpha) = (0xFF15_1228, 0.30, 0.22)
        } else {
            switch skyWash.phase {
            case .dawn:
                (veilArgb, peakAlpha, midAlpha) = (0xFFFD_F0E6, 0.24, 0.16)
            case .daylight:
                (veilArgb, peakAlpha, midAlpha) = (0xFFFB_F7F0, 0.28, 0.18)
            case .goldenHour:
                (veilArgb, peakAlpha, midAlpha) = (0xFFFF_EBD4, 0.24, 0.16)
            case .twilight:
                (veilArgb, peakAlpha, midAlpha) = (0xFF15_1228, 0.30, 0.22)
            }
        }
        let veilGrad = Gradient(stops: [
            .init(color: color(veilArgb, opacity: 0.0), location: 0.00),
            .init(color: color(veilArgb, opacity: peakAlpha), location: 0.42),
            .init(color: color(veilArgb, opacity: midAlpha), location: 0.78),
            .init(color: color(veilArgb, opacity: 0.0), location: 1.00)
        ])
        context.fill(
            Path(CGRect(x: 0, y: clampedTop, width: size.width, height: clampedBot - clampedTop)),
            with: .linearGradient(
                veilGrad,
                startPoint: CGPoint(x: 0, y: startY),
                endPoint: CGPoint(x: 0, y: endY)
            )
        )
    }

    /// Contrast-tuned ambient rim halo + two-stage grounded AO contact shadow (penumbra + tight shoe umbra).
    static func drawPromenadeContactShadowAndHalo(
        cx: CGFloat,
        footY: CGFloat,
        w: CGFloat,
        h: CGFloat,
        wash: HorizonSkyWash,
        isSelf: Bool,
        isFocused: Bool,
        in context: inout GraphicsContext
    ) {
        let isNight = isNightWash(wash)
        let rimR = h * (isFocused ? 0.78 : (isSelf ? 0.64 : 0.60))
        let rimCy = footY - h * 0.48
        let haloArgb: UInt32 = isNight ? wash.windowWarmGlowArgb : 0xFFFF_FDF7
        let haloAlpha: Double
        if isNight {
            haloAlpha = isFocused ? 0.62 : (isSelf ? 0.46 : 0.42)
        } else {
            haloAlpha = isFocused ? 0.50 : (isSelf ? 0.32 : 0.26)
        }
        context.fill(
            Path(ellipseIn: CGRect(x: cx - rimR, y: rimCy - rimR, width: rimR * 2, height: rimR * 2)),
            with: .radialGradient(
                Gradient(colors: [color(haloArgb, opacity: haloAlpha), .clear]),
                center: CGPoint(x: cx, y: rimCy),
                startRadius: 1,
                endRadius: rimR
            )
        )
        if isFocused {
            let spotRect = CGRect(x: cx - w * 0.58, y: footY - h * 0.08, width: w * 1.16, height: h * 0.17)
            context.stroke(
                Path(ellipseIn: spotRect),
                with: .color(color(0xFFFF_F8EC, opacity: isNight ? 0.74 : 0.82)),
                lineWidth: 1.6
            )
        }
        // Stage 1: wide soft ambient occlusion penumbra
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: cx - w * 0.53,
                    y: footY - h * 0.06,
                    width: w * 1.06,
                    height: h * 0.14
                )
            ),
            with: .color(color(wash.structureInkArgb, opacity: isNight ? 0.30 : 0.18))
        )
        // Stage 2: tight crisp contact umbra directly beneath shoes
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: cx - w * 0.33,
                    y: footY - h * 0.035,
                    width: w * 0.66,
                    height: h * 0.08
                )
            ),
            with: .color(color(0xFF26_1824, opacity: isNight ? 0.60 : 0.44))
        )
    }

    /// Blits a cached `CGImage` promenade character sprite (with baked outer-silhouette storybook paper
    /// margin) aligned cleanly to `footY`. Returns `false` if the scene cannot compile.
    static func drawCachedPromenadeCharacterSprite(
        identity: MirrorIdentityDescriptor,
        appearance: MirrorAppearance,
        isWalking: Bool,
        quantizedMs: Int64,
        reduceMotion: Bool,
        viewAngle: MirrorViewAngle,
        cx: CGFloat,
        footY: CGFloat,
        characterHeightPt: CGFloat,
        renderScale: CGFloat,
        in context: inout GraphicsContext
    ) -> Bool {
        let vbW = CGFloat(MirrorPolicy.fullBodyViewboxWidth)
        let vbH = CGFloat(MirrorPolicy.fullBodyViewboxHeight)
        let visFrac = CGFloat((MirrorPolicy.fullBodyGroundY - 18.0) / Double(vbH))
        let sc = (characterHeightPt / visFrac) / vbH
        let baseW = vbW * sc
        let baseH = vbH * sc
        let groundOff = CGFloat(MirrorPolicy.fullBodyGroundY) * sc
        guard
            let sprite = HorizonRenderCache.shared.resolvePromenadeSprite(
                identity: identity,
                appearance: appearance,
                isWalking: isWalking,
                quantizedMs: quantizedMs,
                reduceMotion: reduceMotion,
                viewAngle: viewAngle,
                targetWidthPt: baseW,
                targetHeightPt: baseH,
                scale: renderScale
            )
        else { return false }
        let padPtX = baseW * CGFloat(sprite.padPx) / CGFloat(max(1, sprite.fgWidthPx))
        let padPtY = baseH * CGFloat(sprite.padPx) / CGFloat(max(1, sprite.fgHeightPx))
        let paddedRect = CGRect(
            x: cx - baseW * 0.5 - padPtX,
            y: footY - groundOff - padPtY,
            width: baseW + padPtX * 2,
            height: baseH + padPtY * 2
        )
        context.draw(Image(decorative: sprite.image, scale: sprite.scale), in: paddedRect)
        return true
    }

    static func drawPromenadeFriendCharacter(
        _ orb: HorizonPeerOrbLayout, layout: HorizonSceneLayout,
        phase: CGFloat, reduceMotion: Bool,
        footYPtOverride: CGFloat? = nil,
        characterHeightPtOverride: CGFloat? = nil,
        isFocused: Bool = false,
        selfXPt: CGFloat? = nil,
        coOccupantXs: [CGFloat] = [],
        ambientMotionActive: Bool? = nil,
        renderScale: CGFloat = 2.0,
        mirrorIdentityOverride: MirrorIdentityDescriptor? = nil,
        in context: inout GraphicsContext
    ) {
        let metrics = HorizonArchitectureCatalog.promenadeMetrics(
            canvasHeightPt: layout.canvasHeightPt, expandFraction: layout.expandFraction
        )
        let isAmbientActive = ambientMotionActive ?? !reduceMotion
        let pose = HorizonArchitectureCatalog.computeWalkPose(
            peerId: orb.peerId, expandFraction: layout.expandFraction,
            ambientPhase: phase, reduceMotion: reduceMotion
        )
        let wash = layout.skyWash
        let cx = orb.centerXPt + pose.xOffsetPt
        let footY = (footYPtOverride ?? metrics.groundYPt) + (isFocused ? 2.5 : 0) + pose.bobYPt
        let h = (characterHeightPtOverride ?? metrics.characterHeightPt) * (isFocused ? 1.15 : 1.0)
        let w = h * 0.62
        let isNight = isNightWash(wash)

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
        drawPromenadeContactShadowAndHalo(
            cx: cx, footY: footY, w: w, h: h, wash: wash, isSelf: false, isFocused: isFocused, in: &context
        )

        let friendIdentity: MirrorIdentityDescriptor =
            mirrorIdentityOverride
            ?? {
                let ensemble = HorizonFlattenedWorldPainter.promenadeEnsemble(forSlot: orb.avatarSlot)
                return MirrorIdentityDescriptor(revision: 1, speciesId: ensemble.speciesId, parts: ensemble.parts)
            }()
        let qMs = HorizonRenderCache.promenadeQuantizeMs
        let quantizedMs: Int64 = reduceMotion ? 0 : (Int64(phase * 1100.0) / qMs) * qMs
        let isActivelyStrolling = layout.expandFraction >= 0.45 && !reduceMotion && isAmbientActive
        let viewAngle = HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
            peerXPt: Float(cx),
            selfXPt: selfXPt.map { Float($0) },
            coOccupantXs: coOccupantXs.map { Float($0) },
            canvasWidthPt: Float(layout.canvasWidthPt),
            expandFraction: Float(layout.expandFraction),
            walkFacingRight: pose.facingRight,
            reduceMotion: reduceMotion,
            ambientMotionActive: isAmbientActive
        )
        let drewSprite = drawCachedPromenadeCharacterSprite(
            identity: friendIdentity,
            appearance: isNight ? .dark : .light,
            isWalking: isActivelyStrolling,
            quantizedMs: quantizedMs,
            reduceMotion: reduceMotion,
            viewAngle: viewAngle,
            cx: cx,
            footY: footY,
            characterHeightPt: h,
            renderScale: renderScale,
            in: &context
        )
        if !drewSprite {
            let ink = color(wash.structureInkArgb, opacity: 0.78)
            let stroke = StrokeStyle(lineWidth: min(max(h * 0.030, 0.8), 1.7), lineCap: .round, lineJoin: .round)
            let archetype = PromenadeFriendArchetype.fromSlot(orb.avatarSlot)
            let (furArgb, sweaterArgb, scarfArgb): (UInt32, UInt32, UInt32)
            switch archetype {
            case .fox: (furArgb, sweaterArgb, scarfArgb) = (0xFFD9_804D, 0xFFF0_DFC6, 0xFFBC_5A52)
            case .bear: (furArgb, sweaterArgb, scarfArgb) = (0xFF9C_7258, 0xFFD9_8A7C, 0xFF5D_7A68)
            case .cat: (furArgb, sweaterArgb, scarfArgb) = (0xFFEA_E2DC, 0xFFE4_C573, 0xFF6B_8494)
            case .owl: (furArgb, sweaterArgb, scarfArgb) = (0xFFAC_8F7A, 0xFF7E_987F, 0xFFE0_B462)
            }
            drawFriendLegsAndTorso(
                cx: cx, footY: footY, w: w, h: h, pose: pose, sweaterArgb: sweaterArgb, scarfArgb: scarfArgb,
                ink: ink, stroke: stroke, in: &context)
            drawFriendHeadAndProps(
                archetype: archetype, cx: cx, footY: footY, w: w, h: h, pose: pose, furArgb: furArgb,
                wash: wash, orb: orb, ink: ink, stroke: stroke, in: &context)
            return
        }
        if orb.showsChatterBubble {
            let br = min(max(h * 0.10, 3.5), 7.0)
            let bRect = CGRect(x: cx + w * 0.44 - br, y: footY - h * 0.98 - br, width: br * 2, height: br * 2)
            context.fill(Path(ellipseIn: bRect), with: .color(color(0xFFFF_FCF6, opacity: 0.95)))
            context.stroke(
                Path(ellipseIn: bRect), with: .color(color(wash.structureInkArgb, opacity: 0.42)), lineWidth: 0.9)
        }
    }

    private static func drawFriendLegsAndTorso(
        cx: CGFloat, footY: CGFloat, w: CGFloat, h: CGFloat, pose: PromenadeWalkPose,
        sweaterArgb: UInt32, scarfArgb: UInt32, ink: Color, stroke: StrokeStyle,
        in context: inout GraphicsContext
    ) {
        let dir: CGFloat = pose.facingRight ? 1 : -1
        let (backDx, backLift, frontDx, frontLift): (CGFloat, CGFloat, CGFloat, CGFloat)
        if pose.stridePhase > 0.35 {
            (backDx, backLift, frontDx, frontLift) = (-0.19, 0.015, 0.21, 0.0)
        } else if pose.stridePhase < -0.35 {
            (backDx, backLift, frontDx, frontLift) = (0.20, 0.0, -0.18, 0.015)
        } else if pose.stridePhase >= 0 {
            (backDx, backLift, frontDx, frontLift) = (-0.07, 0.03, 0.05, 0.0)
        } else {
            (backDx, backLift, frontDx, frontLift) = (0.06, 0.0, -0.06, 0.03)
        }
        let shoeW = max(w * 0.20, 3.2)
        let shoeH = max(h * 0.075, 1.8)
        let backFx = cx + dir * w * backDx
        let backFy = footY - h * backLift
        let frontFx = cx + dir * w * frontDx
        let frontFy = footY - h * frontLift
        var legs = Path()
        legs.move(to: CGPoint(x: cx - dir * w * 0.06, y: footY - h * 0.22))
        legs.addLine(to: CGPoint(x: backFx, y: backFy - shoeH * 0.4))
        legs.move(to: CGPoint(x: cx + dir * w * 0.06, y: footY - h * 0.22))
        legs.addLine(to: CGPoint(x: frontFx, y: frontFy - shoeH * 0.4))
        context.stroke(legs, with: .color(ink), style: StrokeStyle(lineWidth: max(w * 0.13, 1.8), lineCap: .round))
        let backShoeX = pose.facingRight ? (backFx - shoeW * 0.28) : (backFx - shoeW * 0.72)
        let frontShoeX = pose.facingRight ? (frontFx - shoeW * 0.28) : (frontFx - shoeW * 0.72)
        context.fill(
            Path(ellipseIn: CGRect(x: backShoeX, y: backFy - shoeH, width: shoeW, height: shoeH)),
            with: .color(ink))
        context.fill(
            Path(ellipseIn: CGRect(x: frontShoeX, y: frontFy - shoeH, width: shoeW, height: shoeH)),
            with: .color(ink))
        let torso = Path(
            roundedRect: CGRect(x: cx - w * 0.29, y: footY - h * 0.56, width: w * 0.58, height: h * 0.38),
            cornerRadius: w * 0.26)
        context.fill(torso, with: .color(color(sweaterArgb)))
        context.stroke(torso, with: .color(ink), style: stroke)
        context.fill(
            Path(
                roundedRect: CGRect(x: cx - w * 0.31, y: footY - h * 0.58, width: w * 0.62, height: h * 0.095),
                cornerRadius: w * 0.10),
            with: .color(color(scarfArgb)))
    }

    private static func drawFriendHeadAndProps(
        archetype: PromenadeFriendArchetype, cx: CGFloat, footY: CGFloat, w: CGFloat, h: CGFloat,
        pose: PromenadeWalkPose, furArgb: UInt32, wash: HorizonSkyWash, orb: HorizonPeerOrbLayout,
        ink: Color, stroke: StrokeStyle, in context: inout GraphicsContext
    ) {
        let fur = color(furArgb)
        let headY = footY - h * 0.73
        let headR = w * 0.36
        let headRect = CGRect(x: cx - headR, y: headY - headR * 0.88, width: headR * 2, height: headR * 1.76)
        if archetype == .fox || archetype == .cat {
            var ears = Path()
            ears.move(to: CGPoint(x: cx - headR * 0.78, y: headY - headR * 0.28))
            ears.addLine(to: CGPoint(x: cx - headR * 0.62, y: headY - headR * 1.26))
            ears.addLine(to: CGPoint(x: cx - headR * 0.12, y: headY - headR * 0.72))
            ears.closeSubpath()
            ears.move(to: CGPoint(x: cx + headR * 0.12, y: headY - headR * 0.72))
            ears.addLine(to: CGPoint(x: cx + headR * 0.62, y: headY - headR * 1.26))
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
                    x: cx - headR * 0.38, y: headY - headR * 0.04, width: headR * 1.02, height: headR * 0.65)),
            with: .color(color(0xFFFF_F6EB)))
        let eyeR = max(h * 0.025, 1.1)
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: cx - headR * 0.08 - eyeR, y: headY - headR * 0.12 - eyeR, width: eyeR * 2, height: eyeR * 2)),
            with: .color(ink))
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: cx + headR * 0.30 - eyeR, y: headY - headR * 0.12 - eyeR, width: eyeR * 2, height: eyeR * 2)),
            with: .color(ink))
        if isNightWash(wash) {
            let lx = cx + w * (pose.facingRight ? 0.38 : -0.38)
            let ly = footY - h * 0.36
            let r = h * 0.18
            context.fill(
                Path(ellipseIn: CGRect(x: lx - r, y: ly - r, width: r * 2, height: r * 2)),
                with: .radialGradient(
                    Gradient(colors: [color(0xFFFF_E59E, opacity: 0.70), .clear]),
                    center: CGPoint(x: lx, y: ly), startRadius: 0.5, endRadius: r))
            let lr = max(w * 0.09, 2)
            context.fill(
                Path(ellipseIn: CGRect(x: lx - lr, y: ly - lr, width: lr * 2, height: lr * 2)),
                with: .color(color(0xFFFF_F2C8)))
        }
        if orb.showsChatterBubble {
            let br = min(max(h * 0.10, 3.5), 7.0)
            let bRect = CGRect(x: cx + w * 0.44 - br, y: footY - h * 0.98 - br, width: br * 2, height: br * 2)
            context.fill(Path(ellipseIn: bRect), with: .color(color(0xFFFF_FCF6, opacity: 0.95)))
            context.stroke(
                Path(ellipseIn: bRect), with: .color(color(wash.structureInkArgb, opacity: 0.42)), lineWidth: 0.9)
        }
    }
}
