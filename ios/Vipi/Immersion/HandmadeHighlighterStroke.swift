import SwiftUI
import UIKit
import VipiCore

/// Rich, unmistakable ink-and-watercolor palette for handmade highlighter strokes and live waveforms.
enum VoicePracticePalette {
    // Polish / focus word (e.g. `perro`, `mã`): rich vivid goldenrod/ochre/amber
    static let polishBleedLight = UIColor(red: 0xF4 / 255.0, green: 0xAD / 255.0, blue: 0x32 / 255.0, alpha: 1.0)
    static let polishCoreLight = UIColor(red: 0xE5 / 255.0, green: 0x92 / 255.0, blue: 0x1A / 255.0, alpha: 1.0)
    static let polishBleedDark = UIColor(red: 0xEB / 255.0, green: 0xA5 / 255.0, blue: 0x34 / 255.0, alpha: 1.0)
    static let polishCoreDark = UIColor(red: 0xC9 / 255.0, green: 0x7B / 255.0, blue: 0x18 / 255.0, alpha: 1.0)

    // Clear spoken phrase/words: rich botanical watercolor sage
    static let clearBleedLight = UIColor(red: 0x63 / 255.0, green: 0xAF / 255.0, blue: 0x82 / 255.0, alpha: 1.0)
    static let clearCoreLight = UIColor(red: 0x4D / 255.0, green: 0x9A / 255.0, blue: 0x6A / 255.0, alpha: 1.0)
    static let clearBleedDark = UIColor(red: 0x5B / 255.0, green: 0xA8 / 255.0, blue: 0x7B / 255.0, alpha: 1.0)
    static let clearCoreDark = UIColor(red: 0x4D / 255.0, green: 0x9A / 255.0, blue: 0x6A / 255.0, alpha: 1.0)

    // Multi-ribbon organic ink filaments for living acoustic waveforms
    static let mulberry = Color(red: 0x87 / 255.0, green: 0x38 / 255.0, blue: 0x52 / 255.0)
    static let guava = Color(red: 0xE0 / 255.0, green: 0x8E / 255.0, blue: 0x79 / 255.0)
    static let amber = Color(red: 0xE8 / 255.0, green: 0x9B / 255.0, blue: 0x2D / 255.0)
    static let sage = Color(red: 0x4D / 255.0, green: 0x9A / 255.0, blue: 0x6A / 255.0)

    static func polishDotColor(isDark: Bool) -> Color {
        Color(uiColor: isDark ? polishBleedDark : polishCoreLight)
    }

    static func clearDotColor(isDark: Bool) -> Color {
        Color(uiColor: isDark ? clearBleedDark : clearCoreLight)
    }

    static func strokeColors(
        status: PronunciationV3Core.WordVisualStatus,
        isDark: Bool,
        accompaniesPolish: Bool
    ) -> (bleed: UIColor, core: UIColor, bleedAlpha: CGFloat, coreAlpha: CGFloat)? {
        switch status {
        case .polish:
            if isDark {
                return (polishBleedDark, polishCoreDark, 0.44, 0.34)
            }
            return (polishBleedLight, polishCoreLight, 0.56, 0.40)
        case .clear:
            let scale: CGFloat = accompaniesPolish ? 0.68 : 1.0
            if isDark {
                return (clearBleedDark, clearCoreDark, 0.34 * scale, 0.24 * scale)
            }
            return (clearBleedLight, clearCoreLight, 0.38 * scale, 0.26 * scale)
        case .neutral:
            return nil
        }
    }
}

/// Deterministic inline highlight metadata attached to `NSAttributedString.Key.vipiVoicePracticeHighlight`.
final class VoicePracticeInlineHighlight: NSObject, Sendable {
    let status: PronunciationV3Core.WordVisualStatus
    let seed: UInt64
    let isDark: Bool
    let accompaniesPolish: Bool

    init(
        status: PronunciationV3Core.WordVisualStatus,
        seed: UInt64,
        isDark: Bool,
        accompaniesPolish: Bool = false
    ) {
        self.status = status
        self.seed = seed
        self.isDark = isDark
        self.accompaniesPolish = accompaniesPolish
    }

    var cacheKey: String {
        "\(status.rawValue)|\(seed)|\(isDark ? 1 : 0)|\(accompaniesPolish ? 1 : 0)"
    }
}

/// Shared deterministic 2-pass chisel-tip watercolor brush stroke renderer used by both TextKit
/// (`ImmersionHighlightLayoutManager` / `ImmersionWordAttachment`) and SwiftUI `Canvas` (`Deep dive`).
enum HandmadeHighlighterRenderer {
    /// Stable 64-bit FNV-1a hash so every word/fragment keeps its own handmade wobble without strobing.
    static func stableHash(_ text: String, index: Int) -> UInt64 {
        var hash: UInt64 = 0xcbf2_9ce4_8422_2325
        for byte in text.utf8 {
            hash ^= UInt64(byte)
            hash &*= 0x0000_0100_0000_01b3
        }
        var mixed = UInt64(bitPattern: Int64(index &+ 1))
        mixed &*= 0x9e37_79b9_7f4a_7c15
        hash ^= mixed
        hash &*= 0x0000_0100_0000_01b3
        return hash
    }

    private struct DeterministicRng {
        var state: UInt64

        init(seed: UInt64) {
            self.state = seed == 0 ? 0x5f37_59df_a1b2_c3d4 : seed
        }

        mutating func nextUnit() -> CGFloat {
            // SplitMix64 step for smooth, uniform deterministic jitter
            state &+= 0x9e37_79b9_7f4a_7c15
            var z = state
            z = (z ^ (z >> 30)) &* 0xbf58_476d_1ce4_e5b9
            z = (z ^ (z >> 27)) &* 0x94d0_49bb_1331_11eb
            z = z ^ (z >> 31)
            return CGFloat(Double(z & 0xFFFF_FFFF) / Double(0x1_0000_0000))
        }

        mutating func signed(_ magnitude: CGFloat) -> CGFloat {
            (nextUnit() * 2.0 - 1.0) * magnitude
        }
    }

    /// Builds a single angled chisel-tip marker/watercolor polygon with organic wavy Bezier edges.
    static func chiselStrokeCGPath(
        rect: CGRect,
        seed: UInt64,
        horizontalExpand: CGFloat,
        verticalExpand: CGFloat,
        offsetX: CGFloat = 0,
        offsetY: CGFloat = 0,
        tiltDegrees: CGFloat,
        waveAmplitude: CGFloat,
        boundsClamp: CGRect? = nil
    ) -> CGPath {
        var rng = DeterministicRng(seed: seed)
        let rawMinX = rect.minX - horizontalExpand + offsetX
        let rawMaxX = rect.maxX + horizontalExpand + offsetX
        let rawMinY = rect.minY - verticalExpand + offsetY
        let rawMaxY = rect.maxY + verticalExpand + offsetY

        let leftBevel = min(5.8, max(2.8, rect.height * 0.16)) + rng.signed(0.8)
        let rightBevel = min(5.8, max(2.8, rect.height * 0.16)) + rng.signed(0.8)

        let center = CGPoint(x: rect.midX + offsetX, y: rect.midY + offsetY)
        let angle = tiltDegrees * (.pi / 180.0)
        let cosA = cos(angle)
        let sinA = sin(angle)

        func rotateAndClamp(_ pt: CGPoint) -> CGPoint {
            let dx = pt.x - center.x
            let dy = pt.y - center.y
            var rx = center.x + dx * cosA - dy * sinA
            var ry = center.y + dx * sinA + dy * cosA
            if let clamp = boundsClamp {
                rx = min(clamp.maxX, max(clamp.minX, rx))
                ry = min(clamp.maxY, max(clamp.minY, ry))
            }
            return CGPoint(x: rx, y: ry)
        }

        // Real Stabilo/Tombow chisel angle: top leans right slightly ahead of bottom on both nib ends.
        let topLeft = rotateAndClamp(CGPoint(x: rawMinX + leftBevel * 0.55, y: rawMinY + rng.signed(0.9)))
        let topRight = rotateAndClamp(CGPoint(x: rawMaxX + rightBevel * 0.45, y: rawMinY + rng.signed(0.9)))
        let bottomRight = rotateAndClamp(CGPoint(x: rawMaxX - rightBevel * 0.55, y: rawMaxY + rng.signed(0.9)))
        let bottomLeft = rotateAndClamp(CGPoint(x: rawMinX - leftBevel * 0.45, y: rawMaxY + rng.signed(0.9)))

        let segments = max(3, min(7, Int((rect.width / 26.0).rounded(.up))))
        let path = CGMutablePath()
        path.move(to: topLeft)

        // Organic gently wavy top edge
        var prev = topLeft
        for idx in 1...segments {
            let t = CGFloat(idx) / CGFloat(segments)
            let edgePt: CGPoint
            if idx == segments {
                edgePt = topRight
            } else {
                let x = rawMinX + leftBevel * 0.55 + (rawMaxX + rightBevel * 0.45 - (rawMinX + leftBevel * 0.55)) * t
                let y = rawMinY + rng.signed(waveAmplitude)
                edgePt = rotateAndClamp(CGPoint(x: x, y: y))
            }
            let ctrl = rotateAndClamp(
                CGPoint(
                    x: (prev.x + edgePt.x) * 0.5 + rng.signed(1.2),
                    y: rawMinY + rng.signed(waveAmplitude * 1.15)
                )
            )
            path.addQuadCurve(to: edgePt, control: ctrl)
            prev = edgePt
        }

        // Angled right chisel tip edge (slightly bowed like nib lift-off)
        let rightCtrl = rotateAndClamp(
            CGPoint(
                x: (rawMaxX + rng.signed(1.0)),
                y: (rawMinY + rawMaxY) * 0.5 + rng.signed(0.8)
            )
        )
        path.addQuadCurve(to: bottomRight, control: rightCtrl)

        // Organic gently wavy bottom edge (right -> left)
        prev = bottomRight
        for idx in (0..<segments).reversed() {
            let t = CGFloat(idx) / CGFloat(segments)
            let edgePt: CGPoint
            if idx == 0 {
                edgePt = bottomLeft
            } else {
                let x =
                    rawMinX - leftBevel * 0.45
                    + (rawMaxX - rightBevel * 0.55 - (rawMinX - leftBevel * 0.45)) * t
                let y = rawMaxY + rng.signed(waveAmplitude)
                edgePt = rotateAndClamp(CGPoint(x: x, y: y))
            }
            let ctrl = rotateAndClamp(
                CGPoint(
                    x: (prev.x + edgePt.x) * 0.5 + rng.signed(1.2),
                    y: rawMaxY + rng.signed(waveAmplitude * 1.15)
                )
            )
            path.addQuadCurve(to: edgePt, control: ctrl)
            prev = edgePt
        }

        // Angled left chisel tip edge (nib touch-down)
        let leftCtrl = rotateAndClamp(
            CGPoint(
                x: (rawMinX + rng.signed(1.0)),
                y: (rawMinY + rawMaxY) * 0.5 + rng.signed(0.8)
            )
        )
        path.addQuadCurve(to: topLeft, control: leftCtrl)
        path.closeSubpath()
        return path
    }

    /// Paints the signature 2-pass translucent highlighter stroke into a CoreGraphics context.
    static func drawTwoPassStroke(
        in ctx: CGContext,
        rect: CGRect,
        seed: UInt64,
        status: PronunciationV3Core.WordVisualStatus,
        isDark: Bool,
        accompaniesPolish: Bool = false,
        horizontalBleed: CGFloat = 5.0,
        verticalBleed: CGFloat = 2.6,
        boundsClamp: CGRect? = nil
    ) {
        guard rect.width > 1, rect.height > 1,
            let palette = VoicePracticePalette.strokeColors(
                status: status, isDark: isDark, accompaniesPolish: accompaniesPolish)
        else { return }
        var rng = DeterministicRng(seed: seed ^ 0xa5a5_5a5a_1234_5678)
        let baseTilt = rng.signed(1.2)
        let coreTilt = max(-1.4, min(1.4, baseTilt + rng.signed(0.65)))
        let isPolish = status == .polish

        // Pass 1: slightly broader soft watercolor bleed wash
        let pass1 = chiselStrokeCGPath(
            rect: rect,
            seed: seed,
            horizontalExpand: horizontalBleed + (isPolish ? 1.4 : 0.4),
            verticalExpand: verticalBleed + (isPolish ? 1.0 : 0.2),
            offsetX: rng.signed(0.55),
            offsetY: rng.signed(0.55),
            tiltDegrees: baseTilt,
            waveAmplitude: isPolish ? 1.65 : 1.25,
            boundsClamp: boundsClamp
        )
        ctx.saveGState()
        ctx.setFillColor(palette.bleed.withAlphaComponent(palette.bleedAlpha).cgColor)
        ctx.addPath(pass1)
        ctx.fillPath()

        // Pass 2: slightly tighter, gently offset/divergent core stroke
        let pass2 = chiselStrokeCGPath(
            rect: rect,
            seed: seed ^ 0x9e37_79b9_7f4a_7c15,
            horizontalExpand: max(1.0, horizontalBleed - 2.0),
            verticalExpand: max(0.0, verticalBleed - 1.3),
            offsetX: rng.signed(0.95),
            offsetY: rng.signed(0.85),
            tiltDegrees: coreTilt,
            waveAmplitude: isPolish ? 1.35 : 0.95,
            boundsClamp: boundsClamp
        )
        ctx.setFillColor(palette.core.withAlphaComponent(palette.coreAlpha).cgColor)
        ctx.addPath(pass2)
        ctx.fillPath()
        ctx.restoreGState()
    }
}

/// SwiftUI `Canvas` wrapper painting a bespoke 2-pass handmade chisel highlighter behind a single
/// word inside the full-bleed `Deep dive` hero canvas (zero rounded pills).
/// Sweeps left-to-right (`0 -> 1`, `~280ms` easeOut with `35ms` word stagger) when `sweepToken`
/// increments on live feedback arrival, while starting at `1.0` so static captures stay crisp.
struct HandmadeHighlighterWordBackground: View {
    let word: String
    let index: Int
    let status: PronunciationV3Core.WordVisualStatus
    let isDark: Bool
    var accompaniesPolish = false
    var sweepToken = 0

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var sweepProgress: CGFloat = 1.0

    var body: some View {
        let seed = HandmadeHighlighterRenderer.stableHash(word, index: index)
        Canvas { context, size in
            let rect = CGRect(
                x: 6,
                y: 4,
                width: max(0, size.width - 12),
                height: max(0, size.height - 8)
            )
            context.withCGContext { cg in
                HandmadeHighlighterRenderer.drawTwoPassStroke(
                    in: cg,
                    rect: rect,
                    seed: seed,
                    status: status,
                    isDark: isDark,
                    accompaniesPolish: accompaniesPolish,
                    horizontalBleed: status == .polish ? 6.5 : 5.0,
                    verticalBleed: status == .polish ? 3.2 : 2.2,
                    boundsClamp: CGRect(origin: .zero, size: size)
                )
            }
        }
        .mask(alignment: .leading) {
            GeometryReader { geo in
                Rectangle()
                    .frame(width: max(0, geo.size.width * sweepProgress))
            }
        }
        .onChange(of: sweepToken) { _, newValue in
            guard newValue > 0, !reduceMotion else {
                sweepProgress = 1.0
                return
            }
            sweepProgress = 0.0
            withAnimation(.easeOut(duration: 0.28).delay(Double(index) * 0.035)) {
                sweepProgress = 1.0
            }
        }
    }
}

/// Lush, edge-to-edge multi-ribbon organic ink-and-watercolor live waveform used in BOTH the
/// morphed bottom Voice Practice bar and the full-width `Deep dive` lower speak surface.
struct LivingAcousticWaveformCanvas: View {
    let rms: Float
    let isActive: Bool
    let reduceMotion: Bool
    var accentTint: Color? = nil

    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let clampedRms = Double(min(1.0, max(0.0, rms)))
        let energy = isActive ? max(0.42, clampedRms) : 0.18
        TimelineView(.animation(paused: reduceMotion)) { timeline in
            let t = reduceMotion ? 1.35 : timeline.date.timeIntervalSinceReferenceDate
            LivingWaveformFrame(
                energy: energy,
                time: t,
                isActive: isActive,
                isDark: colorScheme == .dark,
                accentTint: accentTint
            )
            .animation(reduceMotion ? nil : .spring(response: 0.22, dampingFraction: 0.78), value: energy)
        }
        .accessibilityHidden(true)
    }
}

private struct LivingWaveformFrame: View, Animatable {
    var energy: Double
    let time: Double
    let isActive: Bool
    let isDark: Bool
    let accentTint: Color?

    nonisolated var animatableData: Double {
        get { energy }
        set { energy = newValue }
    }

    private struct RibbonSpec {
        let color: Color
        let frequency: Double
        let speed: Double
        let phase: Double
        let baseAmp: Double
        let activeAmp: Double
        let lineWidth: CGFloat
        let fillAlphaLight: Double
        let fillAlphaDark: Double
        let strokeAlphaLight: Double
        let strokeAlphaDark: Double
        let verticalOffset: Double
    }

    private static let ribbons: [RibbonSpec] = [
        RibbonSpec(
            color: VoicePracticePalette.sage,
            frequency: 1.85,
            speed: 1.45,
            phase: 0.4,
            baseAmp: 0.14,
            activeAmp: 0.44,
            lineWidth: 2.2,
            fillAlphaLight: 0.20,
            fillAlphaDark: 0.24,
            strokeAlphaLight: 0.72,
            strokeAlphaDark: 0.76,
            verticalOffset: 0.10
        ),
        RibbonSpec(
            color: VoicePracticePalette.amber,
            frequency: 2.45,
            speed: 1.95,
            phase: 1.7,
            baseAmp: 0.17,
            activeAmp: 0.56,
            lineWidth: 2.5,
            fillAlphaLight: 0.22,
            fillAlphaDark: 0.26,
            strokeAlphaLight: 0.80,
            strokeAlphaDark: 0.84,
            verticalOffset: 0.02
        ),
        RibbonSpec(
            color: VoicePracticePalette.guava,
            frequency: 3.15,
            speed: 2.35,
            phase: 3.1,
            baseAmp: 0.15,
            activeAmp: 0.62,
            lineWidth: 2.6,
            fillAlphaLight: 0.24,
            fillAlphaDark: 0.28,
            strokeAlphaLight: 0.84,
            strokeAlphaDark: 0.88,
            verticalOffset: -0.04
        ),
        RibbonSpec(
            color: VoicePracticePalette.mulberry,
            frequency: 2.15,
            speed: 1.75,
            phase: 4.5,
            baseAmp: 0.19,
            activeAmp: 0.68,
            lineWidth: 2.8,
            fillAlphaLight: 0.22,
            fillAlphaDark: 0.28,
            strokeAlphaLight: 0.88,
            strokeAlphaDark: 0.90,
            verticalOffset: -0.08
        )
    ]

    var body: some View {
        let dark = isDark
        let t = time
        Canvas { context, size in
            let w = size.width
            let h = size.height
            guard w > 4, h > 4 else { return }

            // Soft atmospheric base wash tinted by active verdict/listening warmth
            let baseTint = accentTint ?? VoicePracticePalette.mulberry
            context.fill(
                Path(CGRect(origin: .zero, size: size)),
                with: .linearGradient(
                    Gradient(colors: [
                        baseTint.opacity(dark ? (isActive ? 0.16 : 0.10) : (isActive ? 0.11 : 0.06)),
                        VoicePracticePalette.guava.opacity(
                            dark ? (isActive ? 0.14 : 0.08) : (isActive ? 0.10 : 0.05)
                        ),
                        VoicePracticePalette.amber.opacity(
                            dark ? (isActive ? 0.10 : 0.06) : (isActive ? 0.07 : 0.04)
                        )
                    ]),
                    startPoint: CGPoint(x: 0, y: 0),
                    endPoint: CGPoint(x: w, y: h)
                )
            )

            let midY = h * (isActive ? 0.48 : 0.54)
            let steps = max(48, Int(w / 5.0))

            for ribbon in Self.ribbons {
                let amp =
                    (ribbon.baseAmp + (ribbon.activeAmp - ribbon.baseAmp) * energy)
                    * h * (isActive ? 0.72 : 0.58)
                let centerLine = midY + ribbon.verticalOffset * h

                var strokePath = Path()
                var fillPath = Path()
                var firstPt = CGPoint.zero

                for i in 0...steps {
                    let u = Double(i) / Double(steps)
                    let x = CGFloat(u) * w
                    // Soft natural fade at outer edges while still undulating vividly across full width
                    let edgeWindow = 0.28 + 0.72 * pow(sin(u * .pi), 0.78)
                    let primary = sin(u * .pi * 2.0 * ribbon.frequency + t * ribbon.speed + ribbon.phase)
                    let harmonic =
                        0.38
                        * sin(
                            u * .pi * 2.0 * (ribbon.frequency * 1.9)
                                - t * ribbon.speed * 0.8 + ribbon.phase * 1.6
                        )
                    let swell =
                        0.22 * cos(u * .pi * 2.0 * 0.9 + t * 0.9 + ribbon.phase)
                    let y = centerLine + CGFloat((primary + harmonic + swell) * edgeWindow * amp * 0.62)
                    let pt = CGPoint(x: x, y: y)
                    if i == 0 {
                        firstPt = pt
                        strokePath.move(to: pt)
                        fillPath.move(to: CGPoint(x: 0, y: h))
                        fillPath.addLine(to: pt)
                    } else {
                        strokePath.addLine(to: pt)
                        fillPath.addLine(to: pt)
                    }
                }
                fillPath.addLine(to: CGPoint(x: w, y: h))
                fillPath.closeSubpath()

                let fillAlpha = dark ? ribbon.fillAlphaDark : ribbon.fillAlphaLight
                let strokeAlpha = dark ? ribbon.strokeAlphaDark : ribbon.strokeAlphaLight
                let activeBoost = isActive ? 1.0 : 0.72

                context.fill(
                    fillPath,
                    with: .linearGradient(
                        Gradient(colors: [
                            ribbon.color.opacity(fillAlpha * activeBoost),
                            ribbon.color.opacity(fillAlpha * 0.35 * activeBoost),
                            ribbon.color.opacity(0.03)
                        ]),
                        startPoint: CGPoint(x: firstPt.x, y: midY - amp),
                        endPoint: CGPoint(x: firstPt.x, y: h)
                    )
                )
                // Soft watercolor bleed glow behind the ink filament
                context.stroke(
                    strokePath,
                    with: .color(ribbon.color.opacity(strokeAlpha * 0.24 * activeBoost)),
                    style: StrokeStyle(lineWidth: ribbon.lineWidth * 3.1, lineCap: .round, lineJoin: .round)
                )
                // Crisp calligraphic ink filament
                context.stroke(
                    strokePath,
                    with: .color(ribbon.color.opacity(strokeAlpha * activeBoost)),
                    style: StrokeStyle(lineWidth: ribbon.lineWidth, lineCap: .round, lineJoin: .round)
                )
            }
        }
    }
}
