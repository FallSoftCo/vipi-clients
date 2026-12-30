import SwiftUI
import VipiCore

/// Exact Light/Dark cotton stationery & vintage airmail ink tokens for skeuomorphic Floor `+1` postcards.
enum PostcardStationeryPalette {
    static let lightTopHex: UInt32 = 0xFCF6EB
    static let lightBottomHex: UInt32 = 0xF3E8D5
    static let lightInkHex: UInt32 = 0x2C1E18
    static let darkTopHex: UInt32 = 0x31272B
    static let darkBottomHex: UInt32 = 0x261E22
    static let darkInkHex: UInt32 = 0xF9EFE4

    static func color(_ hex: UInt32, opacity: Double = 1.0) -> Color {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        return Color(red: r, green: g, blue: b, opacity: opacity)
    }

    static func paperTop(isDark: Bool) -> Color { color(isDark ? darkTopHex : lightTopHex) }
    static func paperBottom(isDark: Bool) -> Color { color(isDark ? darkBottomHex : lightBottomHex) }
    static func ink(isDark: Bool) -> Color { color(isDark ? darkInkHex : lightInkHex) }

    static func secondaryInk(isDark: Bool) -> Color {
        isDark
            ? Color(red: 0.79, green: 0.72, blue: 0.68)
            : Color(red: 0.42, green: 0.32, blue: 0.27)
    }

    static func borderRule(isDark: Bool) -> Color {
        isDark
            ? Color(red: 0.71, green: 0.60, blue: 0.53).opacity(0.40)
            : Color(red: 0.49, green: 0.37, blue: 0.29).opacity(0.38)
    }

    static func correspondenceRule(isDark: Bool) -> Color {
        isDark
            ? Color(red: 0.85, green: 0.76, blue: 0.70).opacity(0.14)
            : Color(red: 0.49, green: 0.36, blue: 0.27).opacity(0.18)
    }

    static func fiberStroke(isDark: Bool) -> Color {
        isDark
            ? Color(red: 0.96, green: 0.91, blue: 0.85).opacity(0.055)
            : Color(red: 0.44, green: 0.32, blue: 0.23).opacity(0.085)
    }

    static func postmarkInk(isDark: Bool) -> Color {
        isDark
            ? Color(red: 0.89, green: 0.76, blue: 0.66).opacity(0.68)
            : Color(red: 0.36, green: 0.22, blue: 0.19).opacity(0.72)
    }

    static let lightTerracottaHex: UInt32 = 0xBA4A38
    static let darkTerracottaHex: UInt32 = 0xE38269
    static let lightOnTerracottaHex: UInt32 = 0xFFFCF7
    static let darkOnTerracottaHex: UInt32 = 0x2C1E18

    static func terracotta(isDark: Bool) -> Color {
        color(isDark ? darkTerracottaHex : lightTerracottaHex)
    }

    static func onTerracotta(isDark: Bool) -> Color {
        color(isDark ? darkOnTerracottaHex : lightOnTerracottaHex)
    }

    static func airmailCrimson(isDark: Bool) -> Color {
        isDark
            ? Color(red: 0.78, green: 0.34, blue: 0.29).opacity(0.72)
            : Color(red: 0.72, green: 0.24, blue: 0.20).opacity(0.84)
    }

    static func airmailSlate(isDark: Bool) -> Color {
        isDark
            ? Color(red: 0.42, green: 0.54, blue: 0.70).opacity(0.72)
            : Color(red: 0.23, green: 0.35, blue: 0.50).opacity(0.82)
    }

    static func bevelHighlight(isDark: Bool) -> Color {
        isDark ? Color.white.opacity(0.14) : Color.white.opacity(0.72)
    }

    static func bevelThickness(isDark: Bool) -> Color {
        isDark
            ? Color.black.opacity(0.45)
            : Color(red: 0.46, green: 0.34, blue: 0.24).opacity(0.36)
    }

    static func waveformInactive(isDark: Bool) -> Color {
        isDark
            ? Color(red: 0.74, green: 0.65, blue: 0.60).opacity(0.40)
            : Color(red: 0.65, green: 0.54, blue: 0.46).opacity(0.45)
    }

    static func shadowColor(isDark: Bool) -> Color {
        isDark ? Color.black.opacity(0.52) : Color(red: 0.20, green: 0.12, blue: 0.08).opacity(0.26)
    }
}

/// Pure deterministic geometry helpers for sharp-cornered vintage cardstock, PAR AVION airmail
/// perimeter stripes, cotton fibers, scalloped postage perforations, non-clipping circular postmarks,
/// single-clock formatting, and sinusoidal cancellation waves (directly unit-testable).
enum PostcardGeometry {
    /// Physical vintage postcard corner radius — crisp cardstock, never rounded SaaS cards.
    static let cardCornerRadiusPt: CGFloat = 2.0
    static let airmailBandThicknessPt: CGFloat = 5.5
    static let airmailStripePitchPt: CGFloat = 14.0
    static let centerDividerXFraction: CGFloat = 0.58

    struct FiberSegment: Equatable, Sendable {
        let startXFrac: CGFloat
        let startYFrac: CGFloat
        let endXFrac: CGFloat
        let endYFrac: CGFloat
        let ctrlXFrac: CGFloat
        let ctrlYFrac: CGFloat
    }

    struct PostmarkCityLayout: Equatable, Sendable {
        let lines: [String]
        let fontSizePt: CGFloat
        let trackingPt: CGFloat
    }

    static func deterministicHash64(_ text: String) -> UInt64 {
        var hash: UInt64 = 14_695_981_039_346_656_037
        for byte in text.utf8 {
            hash ^= UInt64(byte)
            hash &*= 1_099_511_628_211
        }
        return hash
    }

    /// Subtle organic hand-placed tilt (`-0.65°` to `+0.55°`) so postcards never look like a grid UI.
    static func cardTiltDegrees(seedText: String) -> Double {
        let bucket = Int(deterministicHash64(seedText) % 13)
        let raw = Double(bucket - 6) * 0.10
        return abs(raw) < 0.05 ? 0.35 : max(-0.65, min(0.55, raw))
    }

    static func generateFiberSegments(seedText: String, count: Int = 48) -> [FiberSegment] {
        var state = deterministicHash64(seedText)
        func nextUnit() -> CGFloat {
            state = state &* 6_364_136_223_846_793_005 &+ 1_442_695_040_888_963_407
            let top = (state >> 33) & 0xFFFF
            return CGFloat(top) / CGFloat(0xFFFF)
        }
        var segments: [FiberSegment] = []
        segments.reserveCapacity(count)
        for _ in 0..<count {
            let sx = nextUnit()
            let sy = nextUnit()
            let angle = nextUnit() * .pi * 2.0
            let length = 0.025 + nextUnit() * 0.055
            let ex = min(1.0, max(0.0, sx + cos(angle) * length))
            let ey = min(1.0, max(0.0, sy + sin(angle) * length * 0.7))
            let cx = (sx + ex) * 0.5 + (nextUnit() - 0.5) * 0.018
            let cy = (sy + ey) * 0.5 + (nextUnit() - 0.5) * 0.018
            segments.append(
                FiberSegment(
                    startXFrac: sx, startYFrac: sy,
                    endXFrac: ex, endYFrac: ey,
                    ctrlXFrac: cx, ctrlYFrac: cy
                )
            )
        }
        return segments
    }

    static func scallopNotchCenters(rect: CGRect, spacing: CGFloat = 7.5) -> [CGPoint] {
        guard rect.width > 8, rect.height > 8 else { return [] }
        let step = max(4.0, spacing)
        var points: [CGPoint] = []
        let hCount = max(2, Int((rect.width / step).rounded()))
        let vCount = max(2, Int((rect.height / step).rounded()))
        let hStep = rect.width / CGFloat(hCount)
        let vStep = rect.height / CGFloat(vCount)
        for i in 1..<hCount {
            let x = rect.minX + CGFloat(i) * hStep
            points.append(CGPoint(x: x, y: rect.minY))
            points.append(CGPoint(x: x, y: rect.maxY))
        }
        for j in 1..<vCount {
            let y = rect.minY + CGFloat(j) * vStep
            points.append(CGPoint(x: rect.minX, y: y))
            points.append(CGPoint(x: rect.maxX, y: y))
        }
        return points
    }

    static func cancellationWavePoints(
        width: CGFloat,
        baselineY: CGFloat,
        amplitude: CGFloat = 2.6,
        cycles: CGFloat = 3.0,
        steps: Int = 28
    ) -> [CGPoint] {
        let safeSteps = max(4, steps)
        return (0...safeSteps).map { idx in
            let t = CGFloat(idx) / CGFloat(safeSteps)
            let x = t * width
            let y = baselineY + sin(t * cycles * .pi * 2.0) * amplitude
            return CGPoint(x: x, y: y)
        }
    }

    private static let clockSegmentRegex = try! NSRegularExpression(
        pattern: #"^\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?$"#
    )
    private static let trailingClockRegex = try! NSRegularExpression(
        pattern: #"\s+\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?$"#
    )

    static func stripEmbeddedClock(_ rawLabel: String) -> String {
        let parts = rawLabel.components(separatedBy: CharacterSet(charactersIn: "·,"))
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .compactMap { part -> String? in
                guard !part.isEmpty else { return nil }
                let fullRange = NSRange(location: 0, length: (part as NSString).length)
                if clockSegmentRegex.firstMatch(in: part, range: fullRange) != nil { return nil }
                let stripped = trailingClockRegex.stringByReplacingMatches(
                    in: part, range: fullRange, withTemplate: ""
                ).trimmingCharacters(in: .whitespacesAndNewlines)
                return stripped.isEmpty ? nil : stripped
            }
        let joined = parts.joined(separator: ", ")
        return joined.isEmpty ? "Horizon" : joined
    }

    static func formatSinglePlaceAndClock(placeLabel: String, minuteOfDay: Int) -> String {
        let cleanPlace = stripEmbeddedClock(placeLabel)
        let mod = ((minuteOfDay % 1440) + 1440) % 1440
        return String(format: "%@ · %02d:%02d", cleanPlace, mod / 60, mod % 60)
    }

    static func parseCityAndTime(from placeClockSubtitle: String) -> (city: String, localTime: String) {
        let parts = placeClockSubtitle.components(separatedBy: CharacterSet(charactersIn: "·,"))
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        let rawCity =
            parts.first { part in
                let range = NSRange(location: 0, length: (part as NSString).length)
                return clockSegmentRegex.firstMatch(in: part, range: range) == nil
            } ?? "VIPITOWN"
        let city = stripEmbeddedClock(rawCity).uppercased()
        let time = parts.dropFirst().first { $0.contains(":") } ?? ""
        return (city, String(time.prefix(8)))
    }

    /// Fits short, multi-word, and long city names (`"LAUTERBRUNNEN"`, `"SAN FRANCISCO"`) cleanly
    /// inside the circular postmark band without mid-word clipping.
    static func layoutPostmarkCity(_ city: String) -> PostmarkCityLayout {
        let normalized =
            city
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .uppercased()
            .split(whereSeparator: \.isWhitespace)
            .joined(separator: " ")
        guard !normalized.isEmpty else {
            return PostmarkCityLayout(lines: ["HOME"], fontSizePt: 6.2, trackingPt: 0.2)
        }
        let words = normalized.split(separator: " ").map(String.init)
        let lines: [String]
        if words.count >= 2 && normalized.count > 9 {
            let mid = (normalized.count + 1) / 2
            var bestSplit = 1
            var bestDiff = Int.max
            for i in 1..<words.count {
                let leftLen = words[0..<i].joined(separator: " ").count
                let diff = abs(leftLen - mid)
                if diff < bestDiff {
                    bestDiff = diff
                    bestSplit = i
                }
            }
            lines = [
                words[0..<bestSplit].joined(separator: " "),
                words[bestSplit...].joined(separator: " ")
            ]
        } else {
            lines = [normalized]
        }
        let longest = max(1, lines.map(\.count).max() ?? 1)
        let fontSize: CGFloat
        let tracking: CGFloat
        if longest <= 7 {
            fontSize = 6.2
            tracking = 0.2
        } else if longest <= 10 {
            fontSize = 5.4
            tracking = 0.0
        } else {
            fontSize = min(5.0, max(4.2, 42.0 / (CGFloat(longest) * 0.62)))
            tracking = -0.15
        }
        return PostmarkCityLayout(lines: lines, fontSizePt: fontSize, trackingPt: tracking)
    }

    static func postmarkTiltDegrees(seedText: String) -> Double {
        let bucket = Int(deterministicHash64(seedText) % 13)
        return Double(bucket - 8)
    }
}

/// Strictly private 1-to-1 reaction policy for Floor `+1` postcards: zero public aggregate counts.
enum PostcardPrivateReactionPolicy {
    static let showsPublicAggregateCounts = false
    static let glyphs: [String] = ["♥", "☕", "🏮"]

    /// Always returns ONLY the viewer's private glyph symbol — never an aggregate count like `"♥ 3"`.
    static func displayLabel(for glyph: String) -> String {
        glyph
    }

    static func accessibilityDescription(
        for glyph: String,
        peerFirstName: String,
        isSelected: Bool
    ) -> String {
        let noun: String
        switch glyph {
        case "♥": noun = String(localized: "heart")
        case "☕": noun = String(localized: "tea")
        case "🏮": noun = String(localized: "lantern")
        default: noun = String(localized: "reaction")
        }
        return isSelected
            ? String(format: String(localized: "Private %1$@ sent to %2$@"), noun, peerFirstName)
            : String(format: String(localized: "Send private %1$@ to %2$@"), noun, peerFirstName)
    }
}

/// Scalloped perforated stamp silhouette with semicircular notches along all 4 edges.
struct ScallopedPerforationShape: Shape {
    var notchRadius: CGFloat = 2.6
    var spacing: CGFloat = 7.5

    func path(in rect: CGRect) -> Path {
        var base = Path(rect)
        for center in PostcardGeometry.scallopNotchCenters(rect: rect, spacing: spacing) {
            let hole = CGRect(
                x: center.x - notchRadius,
                y: center.y - notchRadius,
                width: notchRadius * 2,
                height: notchRadius * 2
            )
            base = base.subtracting(Path(ellipseIn: hole))
        }
        return base
    }
}

/// Authentic sharp-cornered (`2pt` max) vintage mailed cardstock with deterministic cotton fibers,
/// alternating crimson/slate diagonal PAR AVION airmail perimeter stripes, vertical center divider,
/// subtle correspondence ink rules, physical edge bevel, and warm diffused drop shadow.
struct PostcardCottonPaperView: View {
    let seedKey: String
    let showCorrespondenceLines: Bool
    var showAirmailBorder: Bool = true
    var showCenterDivider: Bool = true
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let isDark = colorScheme == .dark
        let radius = PostcardGeometry.cardCornerRadiusPt
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)

        Canvas { context, size in
            let fullRect = CGRect(origin: .zero, size: size)
            context.fill(
                Path(fullRect),
                with: .linearGradient(
                    Gradient(colors: [
                        PostcardStationeryPalette.paperTop(isDark: isDark),
                        PostcardStationeryPalette.paperBottom(isDark: isDark)
                    ]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: size.width, y: size.height)
                )
            )
            let fiberColor = PostcardStationeryPalette.fiberStroke(isDark: isDark)
            for seg in PostcardGeometry.generateFiberSegments(seedText: seedKey) {
                var fiber = Path()
                fiber.move(to: CGPoint(x: seg.startXFrac * size.width, y: seg.startYFrac * size.height))
                fiber.addQuadCurve(
                    to: CGPoint(x: seg.endXFrac * size.width, y: seg.endYFrac * size.height),
                    control: CGPoint(x: seg.ctrlXFrac * size.width, y: seg.ctrlYFrac * size.height)
                )
                context.stroke(fiber, with: .color(fiberColor), style: StrokeStyle(lineWidth: 0.75, lineCap: .round))
            }

            if showAirmailBorder {
                drawAirmailPerimeter(in: &context, size: size, isDark: isDark)
            }

            let ruleColor = PostcardStationeryPalette.borderRule(isDark: isDark)
            let inset = showAirmailBorder ? PostcardGeometry.airmailBandThicknessPt + 3.0 : 6.0
            context.stroke(
                Path(fullRect.insetBy(dx: inset, dy: inset)),
                with: .color(ruleColor.opacity(0.75)),
                lineWidth: 0.7
            )

            let dividerX = size.width * PostcardGeometry.centerDividerXFraction
            if showCenterDivider {
                var divider = Path()
                divider.move(to: CGPoint(x: dividerX, y: inset + 8))
                divider.addLine(to: CGPoint(x: dividerX, y: min(size.height - 54, inset + 86)))
                context.stroke(divider, with: .color(ruleColor.opacity(0.85)), lineWidth: 0.75)
            }

            if showCorrespondenceLines {
                let lineColor = PostcardStationeryPalette.correspondenceRule(isDark: isDark)
                let leftX = inset + 10
                let rightX = size.width - inset - 10
                var y: CGFloat = size.height - 56
                var drawn = 0
                while y > inset + 58 && drawn < 3 {
                    var line = Path()
                    line.move(to: CGPoint(x: leftX, y: y))
                    line.addLine(to: CGPoint(x: rightX, y: y))
                    context.stroke(line, with: .color(lineColor), lineWidth: 0.7)
                    y -= 26
                    drawn += 1
                }
            }

            // Physical cardstock bevel: sunlit top/left edge + warm paper thickness bottom/right edge.
            var hi = Path()
            hi.move(to: CGPoint(x: 0.5, y: size.height - 0.5))
            hi.addLine(to: CGPoint(x: 0.5, y: 0.5))
            hi.addLine(to: CGPoint(x: size.width - 0.5, y: 0.5))
            context.stroke(hi, with: .color(PostcardStationeryPalette.bevelHighlight(isDark: isDark)), lineWidth: 1.0)

            var edge = Path()
            edge.move(to: CGPoint(x: size.width - 0.5, y: 0.5))
            edge.addLine(to: CGPoint(x: size.width - 0.5, y: size.height - 0.5))
            edge.addLine(to: CGPoint(x: 0.5, y: size.height - 0.5))
            context.stroke(edge, with: .color(PostcardStationeryPalette.bevelThickness(isDark: isDark)), lineWidth: 1.2)
        }
        .clipShape(shape)
        .shadow(color: PostcardStationeryPalette.shadowColor(isDark: isDark), radius: 15, x: 0, y: 8)
        .shadow(color: PostcardStationeryPalette.shadowColor(isDark: isDark).opacity(0.6), radius: 2, x: 0, y: 1.5)
    }

    private func drawAirmailPerimeter(in context: inout GraphicsContext, size: CGSize, isDark: Bool) {
        let band = PostcardGeometry.airmailBandThicknessPt
        let inner = CGRect(
            x: band, y: band, width: max(0, size.width - band * 2), height: max(0, size.height - band * 2))
        var borderBand = Path(CGRect(origin: .zero, size: size))
        borderBand.addRect(inner)

        let crimson = PostcardStationeryPalette.airmailCrimson(isDark: isDark)
        let slate = PostcardStationeryPalette.airmailSlate(isDark: isDark)
        let pitch = PostcardGeometry.airmailStripePitchPt
        let stripeW: CGFloat = 6.2
        let span = size.width + size.height

        context.drawLayer { layer in
            layer.clip(to: borderBand, style: FillStyle(eoFill: true))
            var x: CGFloat = -size.height
            var index = 0
            while x < span {
                var diag = Path()
                diag.move(to: CGPoint(x: x, y: size.height))
                diag.addLine(to: CGPoint(x: x + stripeW, y: size.height))
                diag.addLine(to: CGPoint(x: x + stripeW + size.height * 0.65, y: 0))
                diag.addLine(to: CGPoint(x: x + size.height * 0.65, y: 0))
                diag.closeSubpath()
                layer.fill(diag, with: .color(index.isMultiple(of: 2) ? crimson : slate))
                x += pitch
                index += 1
            }
        }
    }
}

/// Top-right scalloped perforated postage stamp carrying the sender's live Mirror portrait,
/// overlapped by a tilted circular ink postmark (non-clipping city layout) and cancellation waves.
struct PostcardStampAndPostmarkView: View {
    let avatarSlot: Int
    let placeClockSubtitle: String
    let seedKey: String
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let isDark = colorScheme == .dark
        let parsed = PostcardGeometry.parseCityAndTime(from: placeClockSubtitle)
        let cityLayout = PostcardGeometry.layoutPostmarkCity(parsed.city)
        let tilt = PostcardGeometry.postmarkTiltDegrees(seedText: seedKey)
        let ensemble = HorizonFlattenedWorldPainter.promenadeEnsemble(forSlot: avatarSlot)
        let identity = MirrorIdentityDescriptor(
            revision: 1, speciesId: ensemble.speciesId, parts: ensemble.parts
        )
        let inkColor = PostcardStationeryPalette.postmarkInk(isDark: isDark)

        ZStack(alignment: .topTrailing) {
            ZStack {
                Rectangle()
                    .fill(
                        isDark
                            ? Color(red: 0.96, green: 0.91, blue: 0.84)
                            : Color(red: 1.0, green: 0.99, blue: 0.96)
                    )
                VStack(spacing: 1) {
                    Text(verbatim: "PAR AVION")
                        .font(.system(size: 5.5, weight: .bold, design: .serif))
                        .tracking(0.6)
                        .foregroundStyle(Color(red: 0.42, green: 0.23, blue: 0.20))
                    MirrorAvatarCanvas(
                        identity: identity,
                        catalog: MirrorV3CatalogCodec.corePackV3,
                        surface: .mirrorStudio,
                        activeClips: [],
                        explicitReduceMotion: true,
                        showHybridCornerBadge: false,
                        borderless: true,
                        framing: .portrait
                    )
                    .frame(width: 42, height: 46)
                    .background(Color(red: 0.95, green: 0.88, blue: 0.78))
                    .overlay(
                        Rectangle()
                            .strokeBorder(Color(red: 0.56, green: 0.34, blue: 0.26).opacity(0.45), lineWidth: 0.7)
                    )
                }
                .padding(.horizontal, 6)
                .padding(.vertical, 5)
            }
            .frame(width: 54, height: 66)
            .clipShape(ScallopedPerforationShape(notchRadius: 2.3, spacing: 7.2))
            .shadow(color: Color.black.opacity(isDark ? 0.35 : 0.16), radius: 2.5, x: 0, y: 1.5)
            .rotationEffect(.degrees(2.2))

            Canvas { context, size in
                for idx in 0..<4 {
                    let y = 10 + CGFloat(idx) * 6.5
                    let pts = PostcardGeometry.cancellationWavePoints(
                        width: size.width, baselineY: y, amplitude: 2.1, cycles: 2.5
                    )
                    guard let first = pts.first else { continue }
                    var wave = Path()
                    wave.move(to: first)
                    for pt in pts.dropFirst() {
                        wave.addLine(to: pt)
                    }
                    context.stroke(wave, with: .color(inkColor.opacity(0.75)), lineWidth: 0.9)
                }
            }
            .frame(width: 58, height: 38)
            .offset(x: -24, y: 20)
            .allowsHitTesting(false)

            ZStack {
                Circle().strokeBorder(inkColor, lineWidth: 1.25)
                Circle().strokeBorder(inkColor.opacity(0.76), lineWidth: 0.65).padding(3.5)
                VStack(spacing: 0.5) {
                    ForEach(cityLayout.lines, id: \.self) { line in
                        Text(verbatim: line)
                            .font(.system(size: cityLayout.fontSizePt, weight: .bold, design: .serif))
                            .tracking(cityLayout.trackingPt)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                            .foregroundStyle(inkColor)
                    }
                    Rectangle()
                        .fill(inkColor.opacity(0.55))
                        .frame(width: 34, height: 0.6)
                        .padding(.vertical, 1)
                    Text(verbatim: parsed.localTime.isEmpty ? "AIR" : parsed.localTime)
                        .font(.system(size: 7.0, weight: .semibold, design: .monospaced))
                        .foregroundStyle(inkColor)
                }
                .padding(.horizontal, 6)
            }
            .frame(width: 58, height: 58)
            .rotationEffect(.degrees(tilt))
            .offset(x: -44, y: 6)
            .allowsHitTesting(false)
        }
        .accessibilityHidden(true)
    }
}
