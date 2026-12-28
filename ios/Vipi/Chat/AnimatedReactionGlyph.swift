import SwiftUI
import VipiCore

/// Bespoke warm gouache/editorial illustrated reaction glyph with strictly one-shot GPU animation.
///
/// Zero idle CPU: never uses `TimelineView` or `.repeatForever`. At rest (`progress == 1.0`),
/// the glyph is completely static. Changing `trigger` fires a single 520–660ms animation burst.
struct AnimatedReactionGlyph: View {
    let kind: ReactionGlyphKind
    var size: CGFloat = 28
    var trigger: Int = 0

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    init(emoji: String, size: CGFloat = 28, trigger: Int = 0) {
        self.kind = ReactionGlyphKind.resolve(emoji)
        self.size = size
        self.trigger = trigger
    }

    init(kind: ReactionGlyphKind, size: CGFloat = 28, trigger: Int = 0) {
        self.kind = kind
        self.size = size
        self.trigger = trigger
    }

    private var duration: Double {
        switch kind {
        case .heart, .joy, .sparkles: return 0.64
        case .sad, .gratitude: return 0.66
        case .fire, .heartEyes: return 0.62
        case .surprised, .clap: return 0.58
        case .thumbsUp, .hundred: return 0.56
        case .generic: return 0.52
        }
    }

    var body: some View {
        Group {
            switch kind {
            case .generic(let emoji):
                genericGlyph(emoji)
            default:
                if reduceMotion {
                    ReactionVectorCanvas(kind: kind, size: size, progress: 1.0)
                } else {
                    KeyframeAnimator(initialValue: 1.0, trigger: trigger) { progress in
                        ReactionVectorCanvas(kind: kind, size: size, progress: progress)
                    } keyframes: { _ in
                        LinearKeyframe(0.0, duration: 0.001)
                        LinearKeyframe(1.0, duration: duration)
                    }
                }
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private func genericGlyph(_ emoji: String) -> some View {
        let base = Text(emoji)
            .font(.system(size: size * 0.86))
            .minimumScaleFactor(0.5)
            .lineLimit(1)
        if reduceMotion {
            base
        } else {
            KeyframeAnimator(initialValue: 1.0, trigger: trigger) { progress in
                base.scaleEffect(ReactionMath.genericPopScale(progress))
            } keyframes: { _ in
                LinearKeyframe(0.0, duration: 0.001)
                LinearKeyframe(1.0, duration: duration)
            }
        }
    }
}

private struct ReactionVectorCanvas: View {
    let kind: ReactionGlyphKind
    let size: CGFloat
    let progress: Double
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let isDark = colorScheme == .dark
        Canvas(opaque: false, rendersAsynchronously: false) { context, canvasSize in
            ReactionGlyphPainter.paint(kind, in: &context, size: canvasSize, progress: progress, isDark: isDark)
        }
        .frame(width: size, height: size)
    }
}

enum ReactionPalette {
    static let plumInk = Color(red: 0x35 / 255.0, green: 0x22 / 255.0, blue: 0x33 / 255.0)
    static let parchmentRim = Color(red: 0xF3 / 255.0, green: 0xDE / 255.0, blue: 0xC6 / 255.0)
    static let crimson = Color(red: 0xC8 / 255.0, green: 0x43 / 255.0, blue: 0x4D / 255.0)
    static let crimsonDark = Color(red: 0xF0 / 255.0, green: 0x62 / 255.0, blue: 0x6B / 255.0)
    static let crimsonHighlight = Color(red: 0xE8 / 255.0, green: 0x74 / 255.0, blue: 0x6A / 255.0)
    static let crimsonDeep = Color(red: 0x8F / 255.0, green: 0x27 / 255.0, blue: 0x3B / 255.0)
    static let berryCuff = Color(red: 0x87 / 255.0, green: 0x38 / 255.0, blue: 0x52 / 255.0)
    static let berryCuffDark = Color(red: 0xC4 / 255.0, green: 0x5B / 255.0, blue: 0x7E / 255.0)
    static let ochre = Color(red: 0xF5 / 255.0, green: 0xC4 / 255.0, blue: 0x69 / 255.0)
    static let ochreWarm = Color(red: 0xE2 / 255.0, green: 0x9C / 255.0, blue: 0x49 / 255.0)
    static let ochreShadow = Color(red: 0xC9 / 255.0, green: 0x7C / 255.0, blue: 0x36 / 255.0)
    static let ochreDeepStroke = Color(red: 0x8F / 255.0, green: 0x55 / 255.0, blue: 0x16 / 255.0)
    static let ochreSparkleCore = Color(red: 0xE0 / 255.0, green: 0x8A / 255.0, blue: 0x22 / 255.0)
    static let blush = Color(red: 0xE8 / 255.0, green: 0x7D / 255.0, blue: 0x70 / 255.0)
    static let lanternGold = Color(red: 0xF8 / 255.0, green: 0xD5 / 255.0, blue: 0x7A / 255.0)
    static let amber = Color(red: 0xE6 / 255.0, green: 0x95 / 255.0, blue: 0x37 / 255.0)
    static let flameOuter = Color(red: 0xD9 / 255.0, green: 0x52 / 255.0, blue: 0x38 / 255.0)
    static let flameMid = Color(red: 0xF2 / 255.0, green: 0x93 / 255.0, blue: 0x3E / 255.0)
    static let flameCore = Color(red: 0xFC / 255.0, green: 0xE4 / 255.0, blue: 0x9B / 255.0)
    static let skyTear = Color(red: 0x5E / 255.0, green: 0xA8 / 255.0, blue: 0xD6 / 255.0)
    static let skyHighlight = Color(red: 0xC4 / 255.0, green: 0xE9 / 255.0, blue: 0xFA / 255.0)
    static let cream = Color(red: 0xFF / 255.0, green: 0xF7 / 255.0, blue: 0xE8 / 255.0)
    static let coralTongue = Color(red: 0xE5 / 255.0, green: 0x6D / 255.0, blue: 0x63 / 255.0)

    static func outline(isDark: Bool, lightAlpha: Double = 0.68, darkAlpha: Double = 0.62) -> Color {
        isDark ? parchmentRim.opacity(darkAlpha) : plumInk.opacity(lightAlpha)
    }

    static func cuff(isDark: Bool) -> Color {
        isDark ? berryCuffDark : berryCuff
    }

    static func hundredText(isDark: Bool) -> Color {
        isDark ? crimsonDark : crimson
    }

    static func hundredUnderline(isDark: Bool) -> Color {
        isDark ? Color(red: 0xF2 / 255.0, green: 0xB8 / 255.0, blue: 0x6B / 255.0) : berryCuff
    }

    static func hundredSecondaryUnderline(isDark: Bool) -> Color {
        isDark ? lanternGold : ochreDeepStroke
    }

    static func sparklesStroke(isDark: Bool) -> Color {
        isDark ? Color(red: 0xE8 / 255.0, green: 0xA8 / 255.0, blue: 0x45 / 255.0).opacity(0.90) : ochreDeepStroke
    }

    static func sparklesCore(isDark: Bool) -> Color {
        isDark ? cream : ochreSparkleCore
    }
}

enum ReactionMath {
    static func clamp01(_ value: Double) -> Double {
        min(max(value, 0.0), 1.0)
    }

    static func lerp(_ start: Double, _ end: Double, _ t: Double) -> Double {
        start + (end - start) * t
    }

    static func easeOutCubic(_ t: Double) -> Double {
        let u = 1.0 - clamp01(t)
        return 1.0 - u * u * u
    }

    static func smoothBand(_ t: Double, from start: Double, to end: Double) -> Double {
        guard end > start else { return t >= end ? 1.0 : 0.0 }
        let x = clamp01((t - start) / (end - start))
        return x * x * (3.0 - 2.0 * x)
    }

    /// Piecewise smooth interpolation across ordered `(time, value)` control points.
    static func keyframes(_ t: Double, _ points: [(Double, Double)]) -> Double {
        let x = clamp01(t)
        guard let first = points.first else { return 0 }
        if x <= first.0 { return first.1 }
        for index in 1..<points.count {
            let prev = points[index - 1]
            let next = points[index]
            if x <= next.0 {
                let u = smoothBand(x, from: prev.0, to: next.0)
                return lerp(prev.1, next.1, u)
            }
        }
        return points.last?.1 ?? 0
    }

    static func genericPopScale(_ t: Double) -> Double {
        keyframes(t, [(0.0, 0.72), (0.34, 1.22), (0.62, 0.95), (0.82, 1.04), (1.0, 1.0)])
    }

    /// Envelope that peaks softly around 0.25–0.45 and fades cleanly to 0 at rest (`t == 1`).
    static func burstEnvelope(_ t: Double, peakAt: Double = 0.25) -> Double {
        let x = clamp01(t)
        if x >= 0.999 { return 0.0 }
        let rise = smoothBand(x, from: 0.0, to: peakAt)
        let fall = 1.0 - smoothBand(x, from: peakAt, to: 1.0)
        return rise * fall
    }
}

enum ReactionGlyphPainter {
    static func paint(
        _ kind: ReactionGlyphKind,
        in context: inout GraphicsContext,
        size: CGSize,
        progress: Double,
        isDark: Bool
    ) {
        let dim = min(size.width, size.height)
        guard dim > 0 else { return }
        let u = dim / 32.0
        let t = ReactionMath.clamp01(progress)
        let center = CGPoint(x: size.width * 0.5, y: size.height * 0.5)

        switch kind {
        case .heart: paintHeart(&context, center: center, u: u, t: t, isDark: isDark)
        case .thumbsUp: paintThumbsUp(&context, center: center, u: u, t: t, isDark: isDark)
        case .joy: paintJoy(&context, center: center, u: u, t: t, isDark: isDark)
        case .surprised: paintSurprised(&context, center: center, u: u, t: t, isDark: isDark)
        case .sad: paintSad(&context, center: center, u: u, t: t, isDark: isDark)
        case .gratitude: paintGratitude(&context, center: center, u: u, t: t, isDark: isDark)
        case .fire: paintFire(&context, center: center, u: u, t: t, isDark: isDark)
        case .heartEyes: paintHeartEyes(&context, center: center, u: u, t: t, isDark: isDark)
        case .clap: paintClap(&context, center: center, u: u, t: t, isDark: isDark)
        case .sparkles: paintSparkles(&context, center: center, u: u, t: t, isDark: isDark)
        case .hundred: paintHundred(&context, center: center, u: u, t: t, isDark: isDark)
        case .generic: break
        }
    }

    // MARK: - Shared Helpers

    static func strokeWidth(_ nominal: Double, u: Double) -> CGFloat {
        CGFloat(max(nominal * u, u < 0.7 ? 0.85 : 1.0))
    }

    static func withTransform(
        _ context: inout GraphicsContext,
        center: CGPoint,
        offset: CGSize = .zero,
        scaleX: Double = 1.0,
        scaleY: Double = 1.0,
        rotationDeg: Double = 0.0,
        draw: (inout GraphicsContext) -> Void
    ) {
        context.drawLayer { layer in
            layer.translateBy(x: center.x + offset.width, y: center.y + offset.height)
            if rotationDeg != 0 {
                layer.rotate(by: .degrees(rotationDeg))
            }
            if scaleX != 1.0 || scaleY != 1.0 {
                layer.scaleBy(x: scaleX, y: scaleY)
            }
            draw(&layer)
        }
    }

    static func heartPath(scale s: Double) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: 0, y: 10.6 * s))
        path.addCurve(
            to: CGPoint(x: -11.4 * s, y: -2.2 * s),
            control1: CGPoint(x: -4.2 * s, y: 7.4 * s),
            control2: CGPoint(x: -11.4 * s, y: 2.6 * s)
        )
        path.addCurve(
            to: CGPoint(x: -5.6 * s, y: -9.8 * s),
            control1: CGPoint(x: -11.4 * s, y: -7.0 * s),
            control2: CGPoint(x: -8.6 * s, y: -9.8 * s)
        )
        path.addCurve(
            to: CGPoint(x: 0, y: -5.6 * s),
            control1: CGPoint(x: -2.8 * s, y: -9.8 * s),
            control2: CGPoint(x: -0.9 * s, y: -7.8 * s)
        )
        path.addCurve(
            to: CGPoint(x: 5.6 * s, y: -9.8 * s),
            control1: CGPoint(x: 0.9 * s, y: -7.8 * s),
            control2: CGPoint(x: 2.8 * s, y: -9.8 * s)
        )
        path.addCurve(
            to: CGPoint(x: 11.4 * s, y: -2.2 * s),
            control1: CGPoint(x: 8.6 * s, y: -9.8 * s),
            control2: CGPoint(x: 11.4 * s, y: -7.0 * s)
        )
        path.addCurve(
            to: CGPoint(x: 0, y: 10.6 * s),
            control1: CGPoint(x: 11.4 * s, y: 2.6 * s),
            control2: CGPoint(x: 4.2 * s, y: 7.4 * s)
        )
        path.closeSubpath()
        return path
    }

    static func starPath(radius outer: Double, inner: Double) -> Path {
        var path = Path()
        for i in 0..<8 {
            let angle = (Double(i) * .pi / 4.0) - (.pi / 2.0)
            let r = i.isMultiple(of: 2) ? outer : inner
            let pt = CGPoint(x: cos(angle) * r, y: sin(angle) * r)
            if i == 0 { path.move(to: pt) } else { path.addLine(to: pt) }
        }
        path.closeSubpath()
        return path
    }

    static func teardropPath(width w: Double, height h: Double) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: 0, y: -h * 0.55))
        path.addCurve(
            to: CGPoint(x: w * 0.5, y: h * 0.12),
            control1: CGPoint(x: w * 0.16, y: -h * 0.25),
            control2: CGPoint(x: w * 0.5, y: -h * 0.08)
        )
        path.addArc(
            center: CGPoint(x: 0, y: h * 0.12),
            radius: w * 0.5,
            startAngle: .degrees(0),
            endAngle: .degrees(180),
            clockwise: false
        )
        path.addCurve(
            to: CGPoint(x: 0, y: -h * 0.55),
            control1: CGPoint(x: -w * 0.5, y: -h * 0.08),
            control2: CGPoint(x: -w * 0.16, y: -h * 0.25)
        )
        path.closeSubpath()
        return path
    }

    static func paintWarmFaceBase(_ layer: inout GraphicsContext, u: Double, isDark: Bool) {
        let radius = 12.2 * u
        let rect = CGRect(x: -radius, y: -radius, width: radius * 2, height: radius * 2)
        layer.fill(
            Path(ellipseIn: rect),
            with: .radialGradient(
                Gradient(colors: [
                    Color(red: 1.0, green: 0.87, blue: 0.55),
                    ReactionPalette.ochre,
                    ReactionPalette.ochreWarm
                ]),
                center: CGPoint(x: -3.2 * u, y: -4.2 * u),
                startRadius: 1.0 * u,
                endRadius: 16.5 * u
            )
        )
        layer.stroke(
            Path(ellipseIn: rect),
            with: .color(ReactionPalette.outline(isDark: isDark)),
            lineWidth: strokeWidth(1.25, u: u)
        )
    }

    static func paintCheekBlush(_ layer: inout GraphicsContext, u: Double, y: Double = 2.6) {
        let w = 4.6 * u
        let h = 2.8 * u
        for side in [-1.0, 1.0] {
            let rect = CGRect(x: side * 7.2 * u - w * 0.5, y: y * u - h * 0.5, width: w, height: h)
            layer.fill(Path(ellipseIn: rect), with: .color(ReactionPalette.blush.opacity(0.42)))
        }
    }

    static func paintTickLine(
        _ layer: inout GraphicsContext,
        from start: CGPoint,
        to end: CGPoint,
        color: Color,
        width: CGFloat
    ) {
        var path = Path()
        path.move(to: start)
        path.addLine(to: end)
        layer.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: width, lineCap: .round))
    }

    // MARK: - 1. Heart (double-beat pulse + 4 gold radial spark dots)

    static func paintHeart(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let sparkAlpha = ReactionMath.burstEnvelope(t, peakAt: 0.22)
        if sparkAlpha > 0.01 {
            let dist = ReactionMath.lerp(7.5, 13.8, ReactionMath.easeOutCubic(t)) * u
            let dotR = ReactionMath.lerp(1.9, 0.9, t) * u
            for deg in [-135.0, -45.0, 45.0, 135.0] {
                let rad = deg * .pi / 180.0
                let rect = CGRect(
                    x: center.x + cos(rad) * dist - dotR,
                    y: center.y + sin(rad) * dist - dotR,
                    width: dotR * 2, height: dotR * 2
                )
                context.fill(Path(ellipseIn: rect), with: .color(ReactionPalette.lanternGold.opacity(sparkAlpha)))
            }
        }

        let scale = ReactionMath.keyframes(
            t,
            [(0.0, 0.84), (0.20, 1.18), (0.38, 0.95), (0.58, 1.11), (0.80, 0.98), (1.0, 1.0)]
        )
        withTransform(&context, center: center, scaleX: scale, scaleY: scale) { layer in
            let outer = heartPath(scale: 1.00 * u)
            layer.fill(
                outer,
                with: .linearGradient(
                    Gradient(colors: [
                        ReactionPalette.crimsonHighlight,
                        ReactionPalette.crimson,
                        ReactionPalette.crimsonDeep
                    ]),
                    startPoint: CGPoint(x: -5 * u, y: -10 * u),
                    endPoint: CGPoint(x: 6 * u, y: 11 * u)
                )
            )
            layer.stroke(
                outer,
                with: .color(ReactionPalette.outline(isDark: isDark, lightAlpha: 0.62, darkAlpha: 0.60)),
                style: StrokeStyle(lineWidth: strokeWidth(1.2, u: u), lineJoin: .round)
            )
            var gloss = Path()
            gloss.move(to: CGPoint(x: -7.2 * u, y: -2.0 * u))
            gloss.addQuadCurve(
                to: CGPoint(x: -3.0 * u, y: -6.2 * u),
                control: CGPoint(x: -6.9 * u, y: -5.6 * u)
            )
            layer.stroke(
                gloss,
                with: .color(ReactionPalette.cream.opacity(0.72)),
                style: StrokeStyle(lineWidth: strokeWidth(1.85, u: u), lineCap: .round)
            )
        }
    }

    // MARK: - 2. Thumbs Up (tilt-up spring + sunburst ticks)

    static func paintThumbsUp(_ context: inout GraphicsContext, center: CGPoint, u: Double, t: Double, isDark: Bool) {
        let tickAlpha = ReactionMath.burstEnvelope(t, peakAt: 0.24)
        if tickAlpha > 0.01 {
            let spread = ReactionMath.lerp(0.66, 1.02, ReactionMath.easeOutCubic(t))
            for (deg, baseDist) in [(-125.0, 9.0), (-92.0, 9.8), (-58.0, 9.2)] {
                let rad = deg * .pi / 180.0
                let r1 = baseDist * spread * u
                let r2 = (baseDist + 2.4) * spread * u
                paintTickLine(
                    &context,
                    from: CGPoint(x: center.x + cos(rad) * r1, y: center.y - 1.2 * u + sin(rad) * r1),
                    to: CGPoint(x: center.x + cos(rad) * r2, y: center.y - 1.2 * u + sin(rad) * r2),
                    color: ReactionPalette.lanternGold.opacity(tickAlpha),
                    width: strokeWidth(1.75, u: u)
                )
            }
        }

        let rot = ReactionMath.keyframes(t, [(0.0, -16.0), (0.34, 8.5), (0.62, -4.0), (0.84, 1.5), (1.0, 0.0)])
        let scale = ReactionMath.keyframes(t, [(0.0, 0.86), (0.32, 1.08), (0.64, 0.98), (1.0, 1.0)])
        let offset = CGSize(width: 0, height: 1.0 * u)
        withTransform(&context, center: center, offset: offset, scaleX: scale, scaleY: scale, rotationDeg: rot) {
            layer in
            let cuffRect = CGRect(x: -11.0 * u, y: -1.4 * u, width: 5.2 * u, height: 10.4 * u)
            let cuff = Path(roundedRect: cuffRect, cornerRadius: 2.0 * u)
            layer.fill(cuff, with: .color(ReactionPalette.cuff(isDark: isDark)))
            layer.stroke(
                cuff,
                with: .color(ReactionPalette.outline(isDark: isDark)),
                lineWidth: strokeWidth(1.15, u: u)
            )

            var hand = Path()
            hand.move(to: CGPoint(x: -5.8 * u, y: -0.6 * u))
            hand.addLine(to: CGPoint(x: -2.6 * u, y: -4.8 * u))
            hand.addCurve(
                to: CGPoint(x: -0.6 * u, y: -10.8 * u),
                control1: CGPoint(x: -1.6 * u, y: -6.8 * u),
                control2: CGPoint(x: -2.0 * u, y: -10.4 * u)
            )
            hand.addCurve(
                to: CGPoint(x: 2.6 * u, y: -7.6 * u),
                control1: CGPoint(x: 1.8 * u, y: -11.4 * u),
                control2: CGPoint(x: 3.1 * u, y: -9.5 * u)
            )
            hand.addLine(to: CGPoint(x: 2.2 * u, y: -2.8 * u))
            hand.addLine(to: CGPoint(x: 7.4 * u, y: -2.8 * u))
            hand.addCurve(
                to: CGPoint(x: 9.8 * u, y: -0.2 * u),
                control1: CGPoint(x: 9.0 * u, y: -2.8 * u),
                control2: CGPoint(x: 10.0 * u, y: -1.7 * u)
            )
            hand.addCurve(
                to: CGPoint(x: 8.6 * u, y: 6.4 * u),
                control1: CGPoint(x: 9.7 * u, y: 2.6 * u),
                control2: CGPoint(x: 9.4 * u, y: 4.8 * u)
            )
            hand.addCurve(
                to: CGPoint(x: 5.4 * u, y: 8.8 * u),
                control1: CGPoint(x: 7.9 * u, y: 8.0 * u),
                control2: CGPoint(x: 6.8 * u, y: 8.8 * u)
            )
            hand.addLine(to: CGPoint(x: -5.8 * u, y: 8.8 * u))
            hand.closeSubpath()

            layer.fill(
                hand,
                with: .linearGradient(
                    Gradient(colors: [
                        Color(red: 1.0, green: 0.85, blue: 0.52),
                        ReactionPalette.ochre,
                        ReactionPalette.ochreWarm
                    ]),
                    startPoint: CGPoint(x: -2 * u, y: -10 * u),
                    endPoint: CGPoint(x: 8 * u, y: 9 * u)
                )
            )
            layer.stroke(
                hand,
                with: .color(ReactionPalette.outline(isDark: isDark)),
                style: StrokeStyle(lineWidth: strokeWidth(1.2, u: u), lineJoin: .round)
            )
            for dy in [0.8, 4.0] {
                paintTickLine(
                    &layer,
                    from: CGPoint(x: 4.4 * u, y: dy * u),
                    to: CGPoint(x: 8.1 * u, y: dy * u),
                    color: ReactionPalette.ochreShadow.opacity(0.62),
                    width: strokeWidth(1.0, u: u)
                )
            }
        }
    }
}
