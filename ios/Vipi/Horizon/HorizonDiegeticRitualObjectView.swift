import SwiftUI
import VipiCore

/// Illustrated tactile game-world ritual object placed directly inside the Living Horizon sky:
/// - Evening / Night: Swaying pleated *chochin* paper lantern with golden halo & rising firefly motes
/// - Dawn / Morning: Copper morning kettle & sunbeam medallion with rising steam wisps & golden ripples
/// - Daytime / Afternoon: Patchwork diamond kite with fluttering ribbon tail & breeze sparkles
///
/// Honors `>= 44×44pt` hit targets, lamp clearance, Reduce Motion, and settles to `0 FPS` idle.
struct HorizonDiegeticRitualObjectView: View {
    let layout: HorizonSceneLayout
    let minuteOfDay: Int
    let isLit: Bool
    var topClearancePt: CGFloat = 0
    var reduceMotionOverride: Bool? = nil
    var onWake: (() -> Void)? = nil
    let onTap: () -> Void

    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.scenePhase) private var scenePhase
    @State private var burstStartSeconds: TimeInterval?
    @State private var burstToken: Int = 0
    @State private var inBurstWindow: Bool = false

    private var reduceMotion: Bool { reduceMotionOverride ?? systemReduceMotion }

    var body: some View {
        if let placement = HorizonDiegeticRitualPolicy.resolvePlacement(
            layout: layout,
            minuteOfDay: minuteOfDay,
            topClearancePt: topClearancePt
        ) {
            let animate = HorizonDiegeticRitualAnimationPolicy.shouldAnimateTimeline(
                scenePhaseActive: scenePhase == .active,
                reduceMotion: reduceMotion,
                inBurstWindow: inBurstWindow
            )
            Button {
                VipiHaptics.selectionChanged()
                onWake?()
                if !reduceMotion {
                    burstStartSeconds = Date().timeIntervalSinceReferenceDate
                    burstToken &+= 1
                }
                onTap()
            } label: {
                TimelineView(.animation(minimumInterval: nil, paused: !animate)) { timeline in
                    let elapsed: Double = {
                        guard animate, let start = burstStartSeconds else {
                            return isLit ? 1.0 : 0.0
                        }
                        return max(0, timeline.date.timeIntervalSinceReferenceDate - start)
                    }()
                    let progress = min(
                        1.0,
                        elapsed / HorizonDiegeticRitualAnimationPolicy.activationBurstSeconds
                    )
                    Canvas { context, size in
                        let cx = size.width * 0.5
                        let cy = size.height * 0.5
                        let scale = min(
                            placement.visualWidthPt / 40.0,
                            placement.visualHeightPt / 46.0
                        )
                        switch placement.kind {
                        case .eveningLantern:
                            drawChochinLantern(
                                in: &context,
                                center: CGPoint(x: cx, y: cy),
                                scale: scale,
                                cordLength: max(6, placement.centerYPt - placement.cordTopYPt - 18 * scale),
                                isLit: isLit,
                                progress: progress,
                                animate: animate
                            )
                        case .morningKettle:
                            drawCopperKettle(
                                in: &context,
                                center: CGPoint(x: cx, y: cy),
                                scale: scale,
                                isLit: isLit,
                                progress: progress,
                                animate: animate
                            )
                        case .afternoonKite:
                            drawPatchworkKite(
                                in: &context,
                                center: CGPoint(x: cx, y: cy),
                                scale: scale,
                                isLit: isLit,
                                progress: progress,
                                animate: animate
                            )
                        }
                    }
                    .frame(width: placement.hitSizePt.width, height: placement.hitSizePt.height)
                    .contentShape(Rectangle())
                }
            }
            .buttonStyle(VipiPressStyle())
            .position(x: placement.centerXPt, y: placement.centerYPt)
            .accessibilityLabel(placement.kind.accessibilityName(isLit: isLit))
            .accessibilityHint(placement.kind.accessibilityHint(isLit: isLit))
            .accessibilityAddTraits(.isButton)
            .accessibilityIdentifier("horizon-diegetic-\(placement.kind.rawValue)")
            .task(id: burstToken) {
                guard burstToken > 0, !reduceMotion, scenePhase == .active else {
                    inBurstWindow = false
                    return
                }
                inBurstWindow = true
                let ns = UInt64(HorizonDiegeticRitualAnimationPolicy.activationBurstSeconds * 1_000_000_000)
                try? await Task.sleep(nanoseconds: ns)
                if !Task.isCancelled {
                    inBurstWindow = false
                }
            }
            .onChange(of: reduceMotion) { _, reduced in
                if reduced {
                    inBurstWindow = false
                }
            }
        }
    }

    private func drawChochinLantern(
        in context: inout GraphicsContext,
        center: CGPoint,
        scale: CGFloat,
        cordLength: CGFloat,
        isLit: Bool,
        progress: Double,
        animate: Bool
    ) {
        let swayDeg: Double = animate ? sin(progress * .pi * 3.0) * (1.0 - progress * 0.65) * 7.0 : 0.0
        var cord = Path()
        cord.move(to: CGPoint(x: center.x, y: center.y - 16 * scale - min(cordLength, 32 * scale)))
        cord.addLine(to: CGPoint(x: center.x, y: center.y - 14 * scale))
        context.stroke(
            cord,
            with: .color(Color(red: 0.16, green: 0.11, blue: 0.14).opacity(0.68)),
            style: StrokeStyle(lineWidth: 1.4, lineCap: .round)
        )

        var lanternCtx = context
        lanternCtx.translateBy(x: center.x, y: center.y - 14 * scale)
        lanternCtx.rotate(by: .degrees(swayDeg))
        lanternCtx.translateBy(x: 0, y: 14 * scale)

        let haloRadius = (isLit ? 27.0 : 16.0) * scale * (animate && isLit ? (0.94 + 0.14 * sin(progress * .pi)) : 1.0)
        let haloAlpha = isLit ? 0.62 : 0.20
        let haloRect = CGRect(x: -haloRadius, y: -haloRadius, width: haloRadius * 2, height: haloRadius * 2)
        lanternCtx.fill(
            Path(ellipseIn: haloRect),
            with: .radialGradient(
                Gradient(colors: [
                    Color(red: 1.0, green: 0.84, blue: 0.44).opacity(haloAlpha),
                    Color(red: 0.96, green: 0.62, blue: 0.30).opacity(haloAlpha * 0.36),
                    .clear
                ]),
                center: .zero,
                startRadius: 2 * scale,
                endRadius: haloRadius
            )
        )

        let bodyW = 24.0 * scale
        let bodyH = 26.0 * scale
        let bodyRect = CGRect(x: -bodyW * 0.5, y: -bodyH * 0.5, width: bodyW, height: bodyH)
        let bodyPath = Path(roundedRect: bodyRect, cornerRadius: 11 * scale)
        let fillColors: [Color] =
            isLit
            ? [
                Color(red: 1.0, green: 0.94, blue: 0.72),
                Color(red: 0.98, green: 0.76, blue: 0.42),
                Color(red: 0.89, green: 0.52, blue: 0.28)
            ]
            : [
                Color(red: 0.96, green: 0.89, blue: 0.78),
                Color(red: 0.88, green: 0.72, blue: 0.58),
                Color(red: 0.72, green: 0.51, blue: 0.42)
            ]
        lanternCtx.fill(
            bodyPath,
            with: .radialGradient(
                Gradient(colors: fillColors),
                center: CGPoint(x: 0, y: 1 * scale),
                startRadius: 1 * scale,
                endRadius: bodyH * 0.68
            )
        )
        lanternCtx.stroke(
            bodyPath,
            with: .color(Color(red: 0.24, green: 0.14, blue: 0.16).opacity(0.60)),
            lineWidth: 1.0
        )

        drawLanternRibsCapsAndTassel(
            in: &lanternCtx,
            bodyW: bodyW,
            bodyH: bodyH,
            scale: scale,
            swayDeg: swayDeg
        )
        if isLit {
            drawLanternFireflyMotes(
                in: &context,
                center: center,
                scale: scale,
                progress: progress,
                animate: animate
            )
        }
    }

    private func drawLanternRibsCapsAndTassel(
        in lanternCtx: inout GraphicsContext,
        bodyW: CGFloat,
        bodyH: CGFloat,
        scale: CGFloat,
        swayDeg: Double
    ) {
        // Pleated bamboo ribs
        for ribFrac in [-0.30, -0.10, 0.10, 0.30] as [CGFloat] {
            let y = ribFrac * bodyH
            var rib = Path()
            rib.move(to: CGPoint(x: -bodyW * 0.45, y: y))
            rib.addQuadCurve(to: CGPoint(x: bodyW * 0.45, y: y), control: CGPoint(x: 0, y: y + 2.6 * scale))
            lanternCtx.stroke(
                rib,
                with: .color(Color(red: 0.36, green: 0.20, blue: 0.16).opacity(0.38)),
                style: StrokeStyle(lineWidth: 0.85, lineCap: .round)
            )
        }
        let capW = 13.0 * scale
        let capH = 3.6 * scale
        let topCap = CGRect(x: -capW * 0.5, y: -bodyH * 0.5 - capH * 0.4, width: capW, height: capH)
        let bottomCap = CGRect(x: -capW * 0.5, y: bodyH * 0.5 - capH * 0.6, width: capW, height: capH)
        lanternCtx.fill(
            Path(roundedRect: topCap, cornerRadius: 1.5),
            with: .color(Color(red: 0.18, green: 0.12, blue: 0.15))
        )
        lanternCtx.fill(
            Path(roundedRect: bottomCap, cornerRadius: 1.5),
            with: .color(Color(red: 0.18, green: 0.12, blue: 0.15))
        )
        var tassel = Path()
        tassel.move(to: CGPoint(x: 0, y: bodyH * 0.5 + 1.5 * scale))
        tassel.addLine(to: CGPoint(x: CGFloat(swayDeg * 0.16) * scale, y: bodyH * 0.5 + 8.5 * scale))
        lanternCtx.stroke(
            tassel,
            with: .color(Color(red: 0.78, green: 0.31, blue: 0.24)),
            style: StrokeStyle(lineWidth: 1.8 * scale, lineCap: .round)
        )
    }

    private func drawLanternFireflyMotes(
        in context: inout GraphicsContext,
        center: CGPoint,
        scale: CGFloat,
        progress: Double,
        animate: Bool
    ) {
        let motes: [(Double, Double, Double)] = [
            (-11, 0.0, 2.2), (-4, 0.22, 1.8), (6, 0.12, 2.4), (12, 0.35, 1.6), (0, 0.42, 2.0)
        ]
        for (xOff, phaseOff, radius) in motes {
            let p = animate ? ((progress + phaseOff).truncatingRemainder(dividingBy: 1.0)) : 0.42
            let mx = center.x + CGFloat(xOff) * scale + CGFloat(sin(p * .pi * 2.0 + phaseOff * 9)) * 3.5 * scale
            let my = center.y - 10 * scale - CGFloat(p * 18.0) * scale
            let alpha = animate ? sin(p * .pi) * 0.92 : 0.55
            let r = CGFloat(radius) * scale
            context.fill(
                Path(ellipseIn: CGRect(x: mx - r, y: my - r, width: r * 2, height: r * 2)),
                with: .color(Color(red: 1.0, green: 0.90, blue: 0.52).opacity(alpha))
            )
        }
    }

    private func drawCopperKettle(
        in context: inout GraphicsContext,
        center: CGPoint,
        scale: CGFloat,
        isLit: Bool,
        progress: Double,
        animate: Bool
    ) {
        // Golden sunbeam medallion behind kettle
        let medR = 16.5 * scale
        context.fill(
            Path(ellipseIn: CGRect(x: center.x - medR, y: center.y - medR, width: medR * 2, height: medR * 2)),
            with: .radialGradient(
                Gradient(colors: [
                    Color(red: 1.0, green: 0.91, blue: 0.62).opacity(isLit ? 0.66 : 0.28),
                    Color(red: 0.93, green: 0.68, blue: 0.36).opacity(isLit ? 0.24 : 0.08),
                    .clear
                ]),
                center: center,
                startRadius: 2 * scale,
                endRadius: medR
            )
        )

        // Golden ripple rings on activation
        if isLit {
            for ringIdx in 0..<2 {
                let phase = animate ? min(1.0, max(0.0, progress - Double(ringIdx) * 0.25)) : 0.55
                let r = (12.0 + CGFloat(phase) * 14.0) * scale
                let alpha = animate ? (1.0 - phase) * 0.58 : 0.26
                context.stroke(
                    Path(ellipseIn: CGRect(x: center.x - r, y: center.y - r, width: r * 2, height: r * 2)),
                    with: .color(Color(red: 0.98, green: 0.78, blue: 0.38).opacity(alpha)),
                    lineWidth: 1.2
                )
            }
        }

        // Kettle handle
        var handle = Path()
        handle.move(to: CGPoint(x: center.x - 8 * scale, y: center.y - 2 * scale))
        handle.addCurve(
            to: CGPoint(x: center.x + 7 * scale, y: center.y - 2 * scale),
            control1: CGPoint(x: center.x - 8 * scale, y: center.y - 16 * scale),
            control2: CGPoint(x: center.x + 7 * scale, y: center.y - 16 * scale)
        )
        context.stroke(
            handle,
            with: .color(Color(red: 0.28, green: 0.17, blue: 0.14)),
            style: StrokeStyle(lineWidth: 2.0 * scale, lineCap: .round)
        )

        // Gooseneck spout
        var spout = Path()
        spout.move(to: CGPoint(x: center.x + 7 * scale, y: center.y + 5 * scale))
        spout.addCurve(
            to: CGPoint(x: center.x + 15 * scale, y: center.y - 4 * scale),
            control1: CGPoint(x: center.x + 13 * scale, y: center.y + 4 * scale),
            control2: CGPoint(x: center.x + 12 * scale, y: center.y - 2 * scale)
        )
        context.stroke(
            spout,
            with: .color(Color(red: 0.72, green: 0.39, blue: 0.24)),
            style: StrokeStyle(lineWidth: 2.4 * scale, lineCap: .round)
        )

        drawKettleBodyAndGlint(in: &context, center: center, scale: scale, isLit: isLit)
        if isLit {
            drawKettleSteamWisps(
                in: &context,
                center: center,
                scale: scale,
                progress: progress,
                animate: animate
            )
        }
    }

    private func drawKettleBodyAndGlint(
        in context: inout GraphicsContext,
        center: CGPoint,
        scale: CGFloat,
        isLit: Bool
    ) {
        let bodyRect = CGRect(x: center.x - 10 * scale, y: center.y - 3 * scale, width: 20 * scale, height: 15 * scale)
        let bodyPath = Path(roundedRect: bodyRect, cornerRadius: 7 * scale)
        context.fill(
            bodyPath,
            with: .linearGradient(
                Gradient(colors: [
                    Color(red: 0.90, green: 0.56, blue: 0.35),
                    Color(red: 0.72, green: 0.38, blue: 0.23),
                    Color(red: 0.51, green: 0.26, blue: 0.17)
                ]),
                startPoint: CGPoint(x: bodyRect.minX, y: bodyRect.minY),
                endPoint: CGPoint(x: bodyRect.maxX, y: bodyRect.maxY)
            )
        )
        context.stroke(bodyPath, with: .color(Color(red: 0.28, green: 0.16, blue: 0.13).opacity(0.6)), lineWidth: 0.9)
        let finialRect = CGRect(
            x: center.x - 2.3 * scale, y: center.y - 6.5 * scale, width: 4.6 * scale, height: 4.6 * scale
        )
        context.fill(Path(ellipseIn: finialRect), with: .color(Color(red: 0.94, green: 0.76, blue: 0.44)))
        let glintRect = CGRect(
            x: center.x - 6 * scale, y: center.y + 0.5 * scale, width: 4.0 * scale, height: 6.5 * scale
        )
        context.fill(Path(ellipseIn: glintRect), with: .color(Color.white.opacity(isLit ? 0.42 : 0.24)))
    }

    private func drawKettleSteamWisps(
        in context: inout GraphicsContext,
        center: CGPoint,
        scale: CGFloat,
        progress: Double,
        animate: Bool
    ) {
        for (idx, xShift) in [13.5, 16.5].enumerated() {
            let lift = animate ? CGFloat((progress + Double(idx) * 0.25).truncatingRemainder(dividingBy: 1.0)) : 0.5
            var wisp = Path()
            let baseX = center.x + CGFloat(xShift) * scale
            let baseY = center.y - 6 * scale - lift * 6 * scale
            wisp.move(to: CGPoint(x: baseX, y: baseY))
            wisp.addCurve(
                to: CGPoint(x: baseX - 1.5 * scale, y: baseY - 11 * scale),
                control1: CGPoint(x: baseX - 4 * scale, y: baseY - 3.5 * scale),
                control2: CGPoint(x: baseX + 4 * scale, y: baseY - 7.5 * scale)
            )
            let wispAlpha = animate ? sin(Double(lift) * .pi) * 0.86 : 0.62
            context.stroke(
                wisp,
                with: .color(Color(red: 1.0, green: 0.98, blue: 0.92).opacity(wispAlpha)),
                style: StrokeStyle(lineWidth: 1.6 * scale, lineCap: .round)
            )
        }
    }

    private func drawPatchworkKite(
        in context: inout GraphicsContext,
        center: CGPoint,
        scale: CGFloat,
        isLit: Bool,
        progress: Double,
        animate: Bool
    ) {
        let tiltDeg = animate ? sin(progress * .pi * 2.5) * 6.0 - 8.0 : -8.0
        var kCtx = context
        kCtx.translateBy(x: center.x, y: center.y - 2 * scale)
        kCtx.rotate(by: .degrees(tiltDeg))

        if isLit {
            let haloR = 24 * scale
            kCtx.fill(
                Path(ellipseIn: CGRect(x: -haloR, y: -haloR, width: haloR * 2, height: haloR * 2)),
                with: .radialGradient(
                    Gradient(colors: [
                        Color(red: 1.0, green: 0.95, blue: 0.78).opacity(0.45),
                        .clear
                    ]),
                    center: .zero,
                    startRadius: 2 * scale,
                    endRadius: haloR
                )
            )
        }

        let top = CGPoint(x: 0, y: -14 * scale)
        let right = CGPoint(x: 11 * scale, y: -1 * scale)
        let bottom = CGPoint(x: 0, y: 12 * scale)
        let left = CGPoint(x: -11 * scale, y: -1 * scale)
        let mid = CGPoint(x: 0, y: -1 * scale)

        let quadrants: [(CGPoint, CGPoint, Color)] = [
            (top, left, Color(red: 0.85, green: 0.44, blue: 0.34)),
            (top, right, Color(red: 0.96, green: 0.86, blue: 0.59)),
            (bottom, left, Color(red: 0.56, green: 0.68, blue: 0.55)),
            (bottom, right, Color(red: 0.89, green: 0.65, blue: 0.60))
        ]
        for (a, b, color) in quadrants {
            var tri = Path()
            tri.move(to: mid)
            tri.addLine(to: a)
            tri.addLine(to: b)
            tri.closeSubpath()
            kCtx.fill(tri, with: .color(color))
        }

        // Cross spars & border stitching
        var cross = Path()
        cross.move(to: top)
        cross.addLine(to: bottom)
        cross.move(to: left)
        cross.addLine(to: right)
        kCtx.stroke(cross, with: .color(Color(red: 0.27, green: 0.19, blue: 0.16).opacity(0.68)), lineWidth: 1.0)

        var diamond = Path()
        diamond.move(to: top)
        diamond.addLine(to: right)
        diamond.addLine(to: bottom)
        diamond.addLine(to: left)
        diamond.closeSubpath()
        kCtx.stroke(diamond, with: .color(Color(red: 0.27, green: 0.19, blue: 0.16).opacity(0.75)), lineWidth: 1.0)

        // Fluttering ribbon tail + bows
        let flutter = animate ? CGFloat(sin(progress * .pi * 4.0) * 4.0) * scale : 1.5 * scale
        var tail = Path()
        tail.move(to: bottom)
        tail.addCurve(
            to: CGPoint(x: -5 * scale + flutter, y: 24 * scale),
            control1: CGPoint(x: 5 * scale - flutter, y: 16 * scale),
            control2: CGPoint(x: -7 * scale + flutter, y: 20 * scale)
        )
        kCtx.stroke(
            tail,
            with: .color(Color(red: 0.36, green: 0.25, blue: 0.22).opacity(0.70)),
            style: StrokeStyle(lineWidth: 1.1, lineCap: .round)
        )
        for bowY in [16.5, 20.5] as [CGFloat] {
            let bx = bowY == 16.5 ? (1.2 * scale - flutter * 0.35) : (-2.8 * scale + flutter * 0.5)
            let bowRect = CGRect(
                x: bx - 2.6 * scale,
                y: bowY * scale - 1.3 * scale,
                width: 5.2 * scale,
                height: 2.6 * scale
            )
            kCtx.fill(
                Path(ellipseIn: bowRect),
                with: .color(Color(red: 0.96, green: 0.86, blue: 0.59))
            )
        }

        // Breeze sparkles when active
        if isLit {
            for (sx, sy, ph) in [(-14.0, -9.0, 0.1), (14.0, -6.0, 0.45), (12.0, 8.0, 0.72)] {
                let p = animate ? ((progress + ph).truncatingRemainder(dividingBy: 1.0)) : 0.5
                let alpha = animate ? sin(p * .pi) * 0.88 : 0.60
                let pt = CGPoint(
                    x: center.x + CGFloat(sx) * scale + CGFloat(p * 6.0) * scale,
                    y: center.y + CGFloat(sy) * scale
                )
                var spark = Path()
                spark.move(to: CGPoint(x: pt.x - 2.5 * scale, y: pt.y))
                spark.addLine(to: CGPoint(x: pt.x + 2.5 * scale, y: pt.y))
                spark.move(to: CGPoint(x: pt.x, y: pt.y - 2.5 * scale))
                spark.addLine(to: CGPoint(x: pt.x, y: pt.y + 2.5 * scale))
                context.stroke(
                    spark,
                    with: .color(Color(red: 1.0, green: 0.96, blue: 0.82).opacity(alpha)),
                    style: StrokeStyle(lineWidth: 1.1, lineCap: .round)
                )
            }
        }
    }
}
