import SwiftUI

extension ReactionGlyphPainter {
    // All peak transformed extents remain strictly within ±15.2u (half-canvas = 16.0u)
    // so zero clipping occurs even at 17pt badge rendering.

    // MARK: - 3. Joy (giggle rock + twin arcing sky-blue tears)

    static func paintJoy(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let rot = ReactionMath.keyframes(
            t,
            [(0.0, 0.0), (0.18, -9.5), (0.38, 9.5), (0.58, -5.5), (0.78, 2.5), (1.0, 0.0)]
        )
        let bounceY = ReactionMath.keyframes(t, [(0.0, 1.0), (0.28, -1.2), (0.56, 0.6), (0.80, -0.3), (1.0, 0.0)]) * u
        let scale = ReactionMath.keyframes(t, [(0.0, 0.88), (0.26, 1.07), (0.62, 0.97), (1.0, 1.0)])
        let offset = CGSize(width: 0, height: bounceY)

        withTransform(&context, center: center, offset: offset, scaleX: scale, scaleY: scale, rotationDeg: rot) {
            layer in
            paintWarmFaceBase(&layer, u: u, isDark: isDark)
            paintCheekBlush(&layer, u: u, y: 2.0)

            for side in [-1.0, 1.0] {
                var eye = Path()
                eye.move(to: CGPoint(x: side * 2.8 * u, y: -1.6 * u))
                eye.addQuadCurve(
                    to: CGPoint(x: side * 7.6 * u, y: -1.8 * u),
                    control: CGPoint(x: side * 5.2 * u, y: -5.2 * u)
                )
                layer.stroke(
                    eye,
                    with: .color(ReactionPalette.plumInk),
                    style: StrokeStyle(lineWidth: strokeWidth(1.8, u: u), lineCap: .round)
                )
            }

            var mouth = Path()
            mouth.move(to: CGPoint(x: -6.8 * u, y: 1.4 * u))
            mouth.addLine(to: CGPoint(x: 6.8 * u, y: 1.4 * u))
            mouth.addCurve(
                to: CGPoint(x: -6.8 * u, y: 1.4 * u),
                control1: CGPoint(x: 6.0 * u, y: 9.6 * u),
                control2: CGPoint(x: -6.0 * u, y: 9.6 * u)
            )
            mouth.closeSubpath()
            layer.fill(mouth, with: .color(ReactionPalette.plumInk))

            // GPU layer clip avoids per-frame CPU boolean Path.intersection.
            layer.drawLayer { mouthLayer in
                mouthLayer.clip(to: mouth)
                var teeth = Path()
                teeth.addRoundedRect(
                    in: CGRect(x: -5.6 * u, y: 1.7 * u, width: 11.2 * u, height: 2.2 * u),
                    cornerSize: CGSize(width: 0.9 * u, height: 0.9 * u)
                )
                mouthLayer.fill(teeth, with: .color(ReactionPalette.cream))
                let tongue = Path(ellipseIn: CGRect(x: -3.2 * u, y: 4.8 * u, width: 6.4 * u, height: 3.0 * u))
                mouthLayer.fill(tongue, with: .color(ReactionPalette.coralTongue))
            }

            let burst = ReactionMath.burstEnvelope(t, peakAt: 0.35)
            let tearShift = burst * 3.0 * u
            let tearDrop = burst * 1.2 * u
            for side in [-1.0, 1.0] {
                withTransform(
                    &layer,
                    center: CGPoint(x: side * (9.0 * u + tearShift * 0.50), y: 1.2 * u + tearDrop),
                    rotationDeg: side * -48.0
                ) { tearLayer in
                    let tear = teardropPath(width: 4.4 * u, height: 5.8 * u)
                    tearLayer.fill(tear, with: .color(ReactionPalette.skyTear))
                    tearLayer.stroke(
                        tear,
                        with: .color(ReactionPalette.plumInk.opacity(0.42)),
                        lineWidth: strokeWidth(0.75, u: u)
                    )
                    let dot = Path(ellipseIn: CGRect(x: -0.9 * u, y: -0.4 * u, width: 1.5 * u, height: 1.8 * u))
                    tearLayer.fill(dot, with: .color(ReactionPalette.skyHighlight))
                }
            }
        }
    }

    // MARK: - 4. Surprised (eyebrow lift + expanding halo ring ripple)

    static func paintSurprised(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let ringAlpha = ReactionMath.burstEnvelope(t, peakAt: 0.18)
        if ringAlpha > 0.01 {
            let r = ReactionMath.lerp(10.8, 14.0, ReactionMath.easeOutCubic(t)) * u
            let rect = CGRect(x: center.x - r, y: center.y - r, width: r * 2, height: r * 2)
            context.stroke(
                Path(ellipseIn: rect),
                with: .color(ReactionPalette.lanternGold.opacity(ringAlpha * 0.9)),
                lineWidth: strokeWidth(1.6, u: u)
            )
        }

        let browLift = ReactionMath.keyframes(t, [(0.0, 1.0), (0.28, -2.5), (0.64, -0.8), (1.0, 0.0)]) * u
        let mouthScale = ReactionMath.keyframes(t, [(0.0, 0.72), (0.30, 1.24), (0.66, 0.96), (1.0, 1.0)])
        let scale = ReactionMath.keyframes(t, [(0.0, 0.88), (0.28, 1.10), (0.64, 0.98), (1.0, 1.0)])

        withTransform(&context, center: center, scaleX: scale, scaleY: scale) { layer in
            paintWarmFaceBase(&layer, u: u, isDark: isDark)
            paintCheekBlush(&layer, u: u, y: 1.8)

            for side in [-1.0, 1.0] {
                var brow = Path()
                brow.move(to: CGPoint(x: side * 2.4 * u, y: -6.8 * u + browLift))
                brow.addQuadCurve(
                    to: CGPoint(x: side * 7.2 * u, y: -6.0 * u + browLift),
                    control: CGPoint(x: side * 4.8 * u, y: -9.2 * u + browLift)
                )
                layer.stroke(
                    brow,
                    with: .color(ReactionPalette.plumInk.opacity(0.86)),
                    style: StrokeStyle(lineWidth: strokeWidth(1.45, u: u), lineCap: .round)
                )
                let eyeRect = CGRect(x: side * 4.6 * u - 2.0 * u, y: -3.2 * u, width: 4.0 * u, height: 4.6 * u)
                layer.fill(Path(ellipseIn: eyeRect), with: .color(ReactionPalette.plumInk))
                let glintRect = CGRect(x: side * 4.6 * u - 0.9 * u, y: -2.4 * u, width: 1.6 * u, height: 1.6 * u)
                layer.fill(Path(ellipseIn: glintRect), with: .color(ReactionPalette.cream))
            }

            withTransform(&layer, center: CGPoint(x: 0, y: 5.0 * u), scaleX: mouthScale, scaleY: mouthScale) {
                mouthLayer in
                let oRect = CGRect(x: -3.3 * u, y: -4.1 * u, width: 6.6 * u, height: 8.2 * u)
                mouthLayer.fill(Path(ellipseIn: oRect), with: .color(ReactionPalette.crimsonDeep))
                mouthLayer.stroke(
                    Path(ellipseIn: oRect),
                    with: .color(ReactionPalette.plumInk.opacity(0.75)),
                    lineWidth: strokeWidth(1.0, u: u)
                )
            }
        }
    }

    // MARK: - 5. Sad (single luminous teardrop sliding down & fading)

    static func paintSad(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let tilt = ReactionMath.keyframes(t, [(0.0, 0.0), (0.35, -5.0), (0.72, 2.0), (1.0, 0.0)])
        withTransform(&context, center: center, rotationDeg: tilt) { layer in
            paintWarmFaceBase(&layer, u: u, isDark: isDark)
            paintCheekBlush(&layer, u: u, y: 2.2)

            for side in [-1.0, 1.0] {
                var brow = Path()
                brow.move(to: CGPoint(x: side * 2.3 * u, y: -5.8 * u))
                brow.addQuadCurve(
                    to: CGPoint(x: side * 7.2 * u, y: -3.2 * u),
                    control: CGPoint(x: side * 5.0 * u, y: -5.2 * u)
                )
                layer.stroke(
                    brow,
                    with: .color(ReactionPalette.plumInk.opacity(0.78)),
                    style: StrokeStyle(lineWidth: strokeWidth(1.35, u: u), lineCap: .round)
                )
                let eyeRect = CGRect(x: side * 4.7 * u - 1.7 * u, y: -2.0 * u, width: 3.4 * u, height: 3.7 * u)
                layer.fill(Path(ellipseIn: eyeRect), with: .color(ReactionPalette.plumInk))
                let glintRect = CGRect(x: side * 4.7 * u - 0.8 * u, y: -1.4 * u, width: 1.4 * u, height: 1.4 * u)
                layer.fill(Path(ellipseIn: glintRect), with: .color(ReactionPalette.cream.opacity(0.9)))
            }

            var frown = Path()
            frown.move(to: CGPoint(x: -4.8 * u, y: 6.4 * u))
            frown.addQuadCurve(to: CGPoint(x: 4.8 * u, y: 6.4 * u), control: CGPoint(x: 0, y: 2.8 * u))
            layer.stroke(
                frown,
                with: .color(ReactionPalette.plumInk),
                style: StrokeStyle(lineWidth: strokeWidth(1.65, u: u), lineCap: .round)
            )

            let tearY: Double
            let tearOpacity: Double
            if t < 0.99 {
                tearY = ReactionMath.lerp(1.2, 8.6, ReactionMath.easeOutCubic(t)) * u
                tearOpacity = t < 0.72 ? 1.0 : ReactionMath.lerp(1.0, 0.2, (t - 0.72) / 0.27)
            } else {
                tearY = 3.2 * u
                tearOpacity = 0.95
            }
            withTransform(&layer, center: CGPoint(x: 6.6 * u, y: tearY)) { tearLayer in
                let tear = teardropPath(width: 4.4 * u, height: 6.2 * u)
                tearLayer.fill(tear, with: .color(ReactionPalette.skyTear.opacity(tearOpacity)))
                tearLayer.stroke(
                    tear,
                    with: .color(ReactionPalette.plumInk.opacity(0.38 * tearOpacity)),
                    lineWidth: strokeWidth(0.7, u: u)
                )
                let glint = Path(ellipseIn: CGRect(x: -0.9 * u, y: -0.2 * u, width: 1.4 * u, height: 1.7 * u))
                tearLayer.fill(glint, with: .color(ReactionPalette.skyHighlight.opacity(tearOpacity)))
            }
        }
    }

    // MARK: - 6. Gratitude (clasped hands + golden lantern halo bloom)

    static func paintGratitude(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let haloPulse = ReactionMath.burstEnvelope(t, peakAt: 0.30)
        let haloR = (10.2 + haloPulse * 3.8) * u
        let haloRect = CGRect(x: center.x - haloR, y: center.y - 1.2 * u - haloR, width: haloR * 2, height: haloR * 2)
        context.fill(
            Path(ellipseIn: haloRect),
            with: .radialGradient(
                Gradient(colors: [
                    ReactionPalette.lanternGold.opacity(0.45 + haloPulse * 0.45),
                    ReactionPalette.lanternGold.opacity(0.08 + haloPulse * 0.16),
                    .clear
                ]),
                center: CGPoint(x: center.x, y: center.y - 1.2 * u),
                startRadius: 1.5 * u,
                endRadius: haloR
            )
        )

        if haloPulse > 0.02 {
            for deg in [-132.0, -108.0, -72.0, -48.0] {
                let rad = deg * .pi / 180.0
                let r1 = (9.4 + haloPulse * 1.1) * u
                let r2 = (11.8 + haloPulse * 1.8) * u
                paintTickLine(
                    &context,
                    from: CGPoint(x: center.x + cos(rad) * r1, y: center.y - 1.2 * u + sin(rad) * r1),
                    to: CGPoint(x: center.x + cos(rad) * r2, y: center.y - 1.2 * u + sin(rad) * r2),
                    color: ReactionPalette.amber.opacity(haloPulse * 0.85),
                    width: strokeWidth(1.45, u: u)
                )
            }
        }

        let scale = ReactionMath.keyframes(t, [(0.0, 0.88), (0.34, 1.09), (0.68, 0.98), (1.0, 1.0)])
        let liftY = ReactionMath.keyframes(t, [(0.0, 1.5), (0.35, -1.4), (0.72, 0.4), (1.0, 0.0)]) * u
        let offset = CGSize(width: 0, height: liftY)
        withTransform(&context, center: center, offset: offset, scaleX: scale, scaleY: scale) { layer in
            for side in [-1.0, 1.0] {
                var palm = Path()
                palm.move(to: CGPoint(x: 0, y: -11.0 * u))
                palm.addCurve(
                    to: CGPoint(x: side * 2.8 * u, y: -9.8 * u),
                    control1: CGPoint(x: side * 1.2 * u, y: -11.4 * u),
                    control2: CGPoint(x: side * 2.5 * u, y: -10.8 * u)
                )
                palm.addLine(to: CGPoint(x: side * 8.6 * u, y: 4.8 * u))
                palm.addCurve(
                    to: CGPoint(x: side * 4.4 * u, y: 9.2 * u),
                    control1: CGPoint(x: side * 9.6 * u, y: 7.4 * u),
                    control2: CGPoint(x: side * 6.8 * u, y: 9.6 * u)
                )
                palm.addLine(to: CGPoint(x: 0, y: 7.4 * u))
                palm.closeSubpath()

                let shade = side < 0 ? ReactionPalette.ochre : ReactionPalette.ochreWarm
                layer.fill(palm, with: .color(shade))
                layer.stroke(
                    palm,
                    with: .color(ReactionPalette.outline(isDark: isDark)),
                    style: StrokeStyle(lineWidth: strokeWidth(1.15, u: u), lineJoin: .round)
                )

                var cuff = Path()
                cuff.move(to: CGPoint(x: side * 8.6 * u, y: 4.6 * u))
                cuff.addLine(to: CGPoint(x: side * 10.6 * u, y: 9.4 * u))
                cuff.addLine(to: CGPoint(x: side * 5.2 * u, y: 11.4 * u))
                cuff.addLine(to: CGPoint(x: side * 3.8 * u, y: 7.2 * u))
                cuff.closeSubpath()
                layer.fill(cuff, with: .color(ReactionPalette.cuff(isDark: isDark)))
                layer.stroke(
                    cuff,
                    with: .color(ReactionPalette.outline(isDark: isDark, lightAlpha: 0.65, darkAlpha: 0.60)),
                    lineWidth: strokeWidth(1.0, u: u)
                )
            }
            paintTickLine(
                &layer,
                from: CGPoint(x: 0, y: -10.2 * u),
                to: CGPoint(x: 0, y: 7.2 * u),
                color: ReactionPalette.plumInk.opacity(0.6),
                width: strokeWidth(1.15, u: u)
            )
        }
    }

    // MARK: - 7. Fire (flickering flame lick + rising embers)

    static func paintFire(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let emberAlpha = ReactionMath.burstEnvelope(t, peakAt: 0.25)
        if emberAlpha > 0.01 {
            let rise = ReactionMath.easeOutCubic(t) * 5.5 * u
            let e1 = CGRect(x: center.x - 5.2 * u, y: center.y - 8.2 * u - rise, width: 2.2 * u, height: 2.2 * u)
            let e2 = CGRect(x: center.x + 3.6 * u, y: center.y - 6.0 * u - rise * 1.15, width: 1.8 * u, height: 1.8 * u)
            context.fill(Path(ellipseIn: e1), with: .color(ReactionPalette.lanternGold.opacity(emberAlpha)))
            context.fill(Path(ellipseIn: e2), with: .color(ReactionPalette.flameMid.opacity(emberAlpha)))
        }

        let stretchY = ReactionMath.keyframes(t, [(0.0, 0.84), (0.24, 1.15), (0.48, 0.94), (0.72, 1.08), (1.0, 1.0)])
        let stretchX = 1.0 / sqrt(stretchY)
        let sway = ReactionMath.keyframes(t, [(0.0, -4.0), (0.30, 6.0), (0.62, -3.5), (1.0, 0.0)])
        let flameCenter = CGPoint(x: center.x, y: center.y + 1.8 * u)

        withTransform(&context, center: flameCenter, scaleX: stretchX, scaleY: stretchY, rotationDeg: sway) {
            layer in
            var outer = Path()
            outer.move(to: CGPoint(x: 0, y: 10.6 * u))
            outer.addCurve(
                to: CGPoint(x: -9.8 * u, y: 0.8 * u),
                control1: CGPoint(x: -6.2 * u, y: 10.6 * u),
                control2: CGPoint(x: -10.4 * u, y: 6.2 * u)
            )
            outer.addCurve(
                to: CGPoint(x: -1.4 * u, y: -13.0 * u),
                control1: CGPoint(x: -9.0 * u, y: -5.8 * u),
                control2: CGPoint(x: -0.6 * u, y: -7.8 * u)
            )
            outer.addCurve(
                to: CGPoint(x: 4.8 * u, y: -3.6 * u),
                control1: CGPoint(x: 1.8 * u, y: -9.6 * u),
                control2: CGPoint(x: 4.2 * u, y: -7.2 * u)
            )
            outer.addCurve(
                to: CGPoint(x: 9.8 * u, y: 1.6 * u),
                control1: CGPoint(x: 6.4 * u, y: -5.0 * u),
                control2: CGPoint(x: 10.0 * u, y: -2.4 * u)
            )
            outer.addCurve(
                to: CGPoint(x: 0, y: 10.6 * u),
                control1: CGPoint(x: 9.6 * u, y: 7.4 * u),
                control2: CGPoint(x: 5.4 * u, y: 10.6 * u)
            )
            outer.closeSubpath()
            layer.fill(outer, with: .color(ReactionPalette.flameOuter))
            layer.stroke(
                outer,
                with: .color(ReactionPalette.outline(isDark: isDark, lightAlpha: 0.55, darkAlpha: 0.56)),
                style: StrokeStyle(lineWidth: strokeWidth(1.1, u: u), lineJoin: .round)
            )

            var mid = Path()
            mid.move(to: CGPoint(x: 0, y: 9.8 * u))
            mid.addCurve(
                to: CGPoint(x: -5.8 * u, y: 2.2 * u),
                control1: CGPoint(x: -4.0 * u, y: 9.8 * u),
                control2: CGPoint(x: -6.2 * u, y: 6.2 * u)
            )
            mid.addCurve(
                to: CGPoint(x: -0.2 * u, y: -6.2 * u),
                control1: CGPoint(x: -5.4 * u, y: -2.4 * u),
                control2: CGPoint(x: -1.4 * u, y: -3.8 * u)
            )
            mid.addCurve(
                to: CGPoint(x: 5.8 * u, y: 2.6 * u),
                control1: CGPoint(x: 2.8 * u, y: -3.2 * u),
                control2: CGPoint(x: 5.8 * u, y: -1.0 * u)
            )
            mid.addCurve(
                to: CGPoint(x: 0, y: 9.8 * u),
                control1: CGPoint(x: 5.8 * u, y: 6.8 * u),
                control2: CGPoint(x: 3.2 * u, y: 9.8 * u)
            )
            mid.closeSubpath()
            layer.fill(mid, with: .color(ReactionPalette.flameMid))
            layer.fill(
                Path(ellipseIn: CGRect(x: -2.8 * u, y: 2.0 * u, width: 5.6 * u, height: 6.8 * u)),
                with: .color(ReactionPalette.flameCore)
            )
        }
    }

    // MARK: - 8. Heart Eyes (twin pulsing mini-hearts)

    static func paintHeartEyes(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let faceTilt = ReactionMath.keyframes(t, [(0.0, 0.0), (0.28, -5.5), (0.60, 4.0), (1.0, 0.0)])
        let eyePulse = ReactionMath.keyframes(t, [(0.0, 0.72), (0.26, 1.30), (0.48, 0.94), (0.70, 1.14), (1.0, 1.0)])

        withTransform(&context, center: center, rotationDeg: faceTilt) { layer in
            paintWarmFaceBase(&layer, u: u, isDark: isDark)
            paintCheekBlush(&layer, u: u, y: 2.6)

            for side in [-1.0, 1.0] {
                let eyeCenter = CGPoint(x: side * 5.0 * u, y: -2.2 * u)
                withTransform(&layer, center: eyeCenter, scaleX: eyePulse, scaleY: eyePulse, rotationDeg: side * 8.0) {
                    eyeLayer in
                    let heart = heartPath(scale: 0.42 * u)
                    eyeLayer.fill(heart, with: .color(ReactionPalette.crimson))
                    eyeLayer.stroke(
                        heart,
                        with: .color(ReactionPalette.plumInk.opacity(0.45)),
                        lineWidth: strokeWidth(0.75, u: u)
                    )
                }
            }

            var smile = Path()
            smile.move(to: CGPoint(x: -5.6 * u, y: 3.4 * u))
            smile.addQuadCurve(to: CGPoint(x: 5.6 * u, y: 3.4 * u), control: CGPoint(x: 0, y: 8.6 * u))
            layer.stroke(
                smile,
                with: .color(ReactionPalette.plumInk),
                style: StrokeStyle(lineWidth: strokeWidth(1.65, u: u), lineCap: .round)
            )
        }
    }

    // MARK: - 9. Clap (converging hands + burst ticks)

    static func paintClap(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let tickAlpha = ReactionMath.burstEnvelope(t, peakAt: 0.28)
        if tickAlpha > 0.01 {
            let spread = ReactionMath.lerp(0.68, 1.06, ReactionMath.easeOutCubic(t))
            for deg in [-126.0, -90.0, -54.0] {
                let rad = deg * .pi / 180.0
                let r1 = 9.4 * spread * u
                let r2 = 12.2 * spread * u
                paintTickLine(
                    &context,
                    from: CGPoint(x: center.x + cos(rad) * r1, y: center.y - 1.0 * u + sin(rad) * r1),
                    to: CGPoint(x: center.x + cos(rad) * r2, y: center.y - 1.0 * u + sin(rad) * r2),
                    color: ReactionPalette.lanternGold.opacity(tickAlpha),
                    width: strokeWidth(1.7, u: u)
                )
            }
        }

        let openAngle = ReactionMath.keyframes(t, [(0.0, 14.0), (0.24, -2.0), (0.44, 10.0), (0.66, -1.0), (1.0, 3.0)])
        withTransform(&context, center: CGPoint(x: center.x, y: center.y + 1.4 * u)) { layer in
            withTransform(&layer, center: CGPoint(x: -1.6 * u, y: 0), rotationDeg: -16.0 - openAngle * 0.65) { hand in
                let path = Path(
                    roundedRect: CGRect(x: -3.2 * u, y: -11.0 * u, width: 7.4 * u, height: 17.6 * u),
                    cornerRadius: 3.6 * u
                )
                hand.fill(path, with: .color(ReactionPalette.ochreWarm))
                hand.stroke(
                    path,
                    with: .color(ReactionPalette.outline(isDark: isDark, lightAlpha: 0.65, darkAlpha: 0.60)),
                    lineWidth: strokeWidth(1.1, u: u)
                )
            }
            withTransform(&layer, center: CGPoint(x: 1.6 * u, y: 0.6 * u), rotationDeg: -4.0 + openAngle * 0.65) {
                hand in
                let path = Path(
                    roundedRect: CGRect(x: -3.4 * u, y: -10.4 * u, width: 7.8 * u, height: 17.2 * u),
                    cornerRadius: 3.8 * u
                )
                hand.fill(path, with: .color(ReactionPalette.ochre))
                hand.stroke(
                    path,
                    with: .color(ReactionPalette.outline(isDark: isDark)),
                    lineWidth: strokeWidth(1.15, u: u)
                )
                let cuff = Path(
                    roundedRect: CGRect(x: -3.8 * u, y: 4.8 * u, width: 8.6 * u, height: 4.4 * u),
                    cornerRadius: 1.6 * u
                )
                hand.fill(cuff, with: .color(ReactionPalette.cuff(isDark: isDark)))
                hand.stroke(
                    cuff,
                    with: .color(ReactionPalette.outline(isDark: isDark, lightAlpha: 0.65, darkAlpha: 0.60)),
                    lineWidth: strokeWidth(1.0, u: u)
                )
            }
        }
    }

    // MARK: - 10. Sparkles (staggered 4-point gold star twinkle)

    static func paintSparkles(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let heroScale = ReactionMath.keyframes(t, [(0.0, 0.56), (0.28, 1.16), (0.58, 0.94), (1.0, 1.0)])
        let heroRot = ReactionMath.keyframes(t, [(0.0, -16.0), (0.50, 8.0), (1.0, 0.0)])
        let topScale = ReactionMath.keyframes(t, [(0.0, 0.44), (0.48, 1.18), (0.76, 0.94), (1.0, 1.0)])
        let botScale = ReactionMath.keyframes(t, [(0.0, 0.42), (0.64, 1.18), (0.86, 0.96), (1.0, 1.0)])
        let strokeColor = ReactionPalette.sparklesStroke(isDark: isDark)
        let coreColor = ReactionPalette.sparklesCore(isDark: isDark)

        withTransform(
            &context,
            center: CGPoint(x: center.x - 2.6 * u, y: center.y - 1.2 * u),
            scaleX: heroScale, scaleY: heroScale, rotationDeg: heroRot
        ) { layer in
            let star = starPath(radius: 9.0 * u, inner: 2.9 * u)
            layer.fill(
                star,
                with: .linearGradient(
                    Gradient(colors: [coreColor, ReactionPalette.lanternGold, ReactionPalette.amber]),
                    startPoint: CGPoint(x: -4 * u, y: -9 * u),
                    endPoint: CGPoint(x: 6 * u, y: 9 * u)
                )
            )
            layer.stroke(
                star,
                with: .color(strokeColor),
                style: StrokeStyle(lineWidth: strokeWidth(1.05, u: u), lineJoin: .round)
            )
        }

        withTransform(
            &context,
            center: CGPoint(x: center.x + 8.0 * u, y: center.y - 6.8 * u),
            scaleX: topScale, scaleY: topScale
        ) { layer in
            let star = starPath(radius: 5.0 * u, inner: 1.7 * u)
            layer.fill(star, with: .color(isDark ? ReactionPalette.lanternGold : ReactionPalette.amber))
            layer.stroke(star, with: .color(strokeColor), lineWidth: strokeWidth(0.90, u: u))
        }

        withTransform(
            &context,
            center: CGPoint(x: center.x + 6.4 * u, y: center.y + 7.2 * u),
            scaleX: botScale, scaleY: botScale
        ) { layer in
            let star = starPath(radius: 4.3 * u, inner: 1.5 * u)
            layer.fill(star, with: .color(isDark ? ReactionPalette.amber : ReactionPalette.ochreSparkleCore))
            layer.stroke(star, with: .color(strokeColor), lineWidth: strokeWidth(0.85, u: u))
        }
    }

    // MARK: - 11. Hundred (crisp underlined "100" spring stamp, readable at 17pt)

    static func paintHundred(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let scale = ReactionMath.keyframes(t, [(0.0, 1.12), (0.30, 0.92), (0.58, 1.06), (0.82, 0.98), (1.0, 1.0)])
        let rot = ReactionMath.keyframes(t, [(0.0, -10.0), (0.36, 3.0), (0.70, -6.5), (1.0, -5.0)])
        let underlineProgress = ReactionMath.smoothBand(t, from: 0.18, to: 0.72)

        withTransform(&context, center: center, scaleX: scale, scaleY: scale, rotationDeg: rot) { layer in
            let stroke = strokeWidth(u < 0.7 ? 1.75 : 2.1, u: u)
            let style = StrokeStyle(lineWidth: stroke, lineCap: .round, lineJoin: .round)
            let digitColor = ReactionPalette.hundredText(isDark: isDark)

            // "1" kept cleanly clear of first "0" and strictly inside ±15.2u at peak scale/rotation.
            var one = Path()
            one.move(to: CGPoint(x: -10.8 * u, y: -5.0 * u))
            one.addLine(to: CGPoint(x: -8.8 * u, y: -7.0 * u))
            one.addLine(to: CGPoint(x: -8.8 * u, y: 2.2 * u))
            layer.stroke(one, with: .color(digitColor), style: style)

            // Widened gap between "0"s so digits stay crisp and never fuse at 17pt.
            let zero1 = Path(ellipseIn: CGRect(x: -5.4 * u, y: -7.0 * u, width: 5.8 * u, height: 9.2 * u))
            layer.stroke(zero1, with: .color(digitColor), style: style)

            let zero2 = Path(ellipseIn: CGRect(x: 3.8 * u, y: -7.0 * u, width: 5.8 * u, height: 9.2 * u))
            layer.stroke(zero2, with: .color(digitColor), style: style)

            let maxX1 = ReactionMath.lerp(-10.2, 9.8, underlineProgress) * u
            let maxX2 = ReactionMath.lerp(-8.4, 8.4, ReactionMath.smoothBand(t, from: 0.30, to: 0.85)) * u
            paintTickLine(
                &layer,
                from: CGPoint(x: -10.2 * u, y: 6.2 * u),
                to: CGPoint(x: maxX1, y: 5.6 * u),
                color: ReactionPalette.hundredUnderline(isDark: isDark),
                width: strokeWidth(u < 0.7 ? 1.5 : 1.9, u: u)
            )
            if underlineProgress > 0.15 {
                paintTickLine(
                    &layer,
                    from: CGPoint(x: -8.4 * u, y: 9.4 * u),
                    to: CGPoint(x: maxX2, y: 8.8 * u),
                    color: ReactionPalette.hundredSecondaryUnderline(isDark: isDark),
                    width: strokeWidth(u < 0.7 ? 1.25 : 1.55, u: u)
                )
            }
        }
    }
}
