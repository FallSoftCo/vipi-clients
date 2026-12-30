import SwiftUI
import UIKit

private struct IllustratedWallpaperCacheKey: Hashable, Sendable {
    let widthPx: Int
    let heightPx: Int
    let scaleMilli: Int
    let wallpaperId: String
    let canvasHex: UInt32
    let actionHex: UInt32
    let dark: Bool
    let listSurface: Bool
    let calmWatermark: Bool
}

/// LRU cache of static rasterized illustrated wallpapers so resting conversations and list
/// surfaces render with `0%` idle CPU and zero per-frame path tessellation.
@MainActor
final class IllustratedWallpaperStaticCache {
    static let shared = IllustratedWallpaperStaticCache()
    private static let maxDimensionPx: CGFloat = 4096
    private var images: [IllustratedWallpaperCacheKey: CGImage] = [:]
    private var order: [IllustratedWallpaperCacheKey] = []
    private let maxEntries = 6

    func clearForTests() {
        images.removeAll()
        order.removeAll()
    }

    func image(
        sizePt: CGSize,
        scale: CGFloat,
        wallpaper: ConversationWallpaper,
        themeId: VipiThemeId,
        dark: Bool,
        listSurface: Bool,
        calmWatermark: Bool
    ) -> CGImage? {
        guard sizePt.width.isFinite, sizePt.height.isFinite, sizePt.width > 1, sizePt.height > 1 else {
            return nil
        }
        let safeScale = (scale.isFinite && scale > 0) ? min(max(scale, 1), 3) : 2
        let maxPt = Self.maxDimensionPx / safeScale
        let safeWidth = min(sizePt.width, maxPt)
        let safeHeight = min(sizePt.height, maxPt)
        let canvasStop = VipiThemePalettes.resolvedStop(.canvas, theme: themeId, dark: dark)
        let actionStop = VipiThemePalettes.resolvedStop(.action, theme: themeId, dark: dark)
        let maxPx = Int(Self.maxDimensionPx)
        let key = IllustratedWallpaperCacheKey(
            widthPx: min(maxPx, max(1, Int((safeWidth * safeScale).rounded()))),
            heightPx: min(maxPx, max(1, Int((safeHeight * safeScale).rounded()))),
            scaleMilli: Int((safeScale * 1000).rounded()),
            wallpaperId: wallpaper.wireId,
            canvasHex: canvasStop.hex,
            actionHex: actionStop.hex,
            dark: dark,
            listSurface: listSurface,
            calmWatermark: calmWatermark
        )
        if let cached = images[key] {
            if let idx = order.firstIndex(of: key) {
                order.remove(at: idx)
                order.append(key)
            }
            return cached
        }
        let renderer = ImageRenderer(
            content: Canvas(opaque: true) { context, size in
                ConversationWallpaperPainters.draw(
                    in: &context,
                    size: size,
                    wallpaper: wallpaper,
                    canvas: canvasStop.color,
                    action: actionStop.color,
                    dark: dark,
                    listSurface: listSurface,
                    calmWatermark: calmWatermark,
                    miniPreview: false
                )
            }
            .frame(width: safeWidth, height: safeHeight)
        )
        renderer.scale = safeScale
        guard let cgImage = renderer.cgImage else { return nil }
        images[key] = cgImage
        order.append(key)
        while order.count > maxEntries {
            let evicted = order.removeFirst()
            images.removeValue(forKey: evicted)
        }
        return cgImage
    }
}

/// Static illustrated `Canvas` wallpaper preview used inside 3-column mini-chat preview tiles.
struct ConversationWallpaperCanvasPreview: View {
    let wallpaper: ConversationWallpaper
    let themeId: VipiThemeId
    let dark: Bool

    var body: some View {
        let canvas = VipiThemePalettes.resolvedStop(.canvas, theme: themeId, dark: dark).color
        let action = VipiThemePalettes.resolvedStop(.action, theme: themeId, dark: dark).color
        Canvas(opaque: true) { context, size in
            ConversationWallpaperPainters.draw(
                in: &context,
                size: size,
                wallpaper: wallpaper,
                canvas: canvas,
                action: action,
                dark: dark,
                listSurface: false,
                calmWatermark: false,
                miniPreview: true
            )
        }
        .clipped()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// Bespoke static `Canvas` wallpaper painters for all 7 `ConversationWallpaper` options.
/// Every non-`.mambo` wallpaper contains zero swimming fish.
enum ConversationWallpaperPainters {
    static func draw(
        in context: inout GraphicsContext,
        size: CGSize,
        wallpaper: ConversationWallpaper,
        canvas: Color,
        action: Color,
        dark: Bool,
        listSurface: Bool,
        calmWatermark: Bool,
        miniPreview: Bool
    ) {
        let alphaScale: Double = calmWatermark ? 0.55 : (listSurface ? 0.65 : 1.0)
        switch wallpaper {
        case .plain:
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(canvas))
        case .mambo:
            drawMamboPreview(in: &context, size: size, canvas: canvas, dark: dark)
        case .studioLinen:
            drawStudioLinen(
                in: &context, size: size, canvas: canvas, action: action,
                dark: dark, alphaScale: alphaScale, miniPreview: miniPreview)
        case .terracotta:
            drawTerracotta(
                in: &context, size: size, action: action,
                dark: dark, alphaScale: alphaScale, miniPreview: miniPreview)
        case .botanicalMatcha:
            drawBotanicalMatcha(
                in: &context, size: size, canvas: canvas,
                dark: dark, alphaScale: alphaScale, miniPreview: miniPreview)
        case .starlight:
            drawStarlight(
                in: &context, size: size, dark: dark, alphaScale: alphaScale, miniPreview: miniPreview)
        case .coastal:
            drawCoastal(
                in: &context, size: size, canvas: canvas,
                dark: dark, alphaScale: alphaScale, miniPreview: miniPreview)
        }
    }

    private static func hexColor(_ hex: UInt32, alpha: Double = 1.0) -> Color {
        Color(
            red: Double((hex >> 16) & 255) / 255.0,
            green: Double((hex >> 8) & 255) / 255.0,
            blue: Double(hex & 255) / 255.0,
            opacity: alpha
        )
    }

    /// Static thumbnail preview for the Mambo fish theme tile (zero animation loop).
    private static func drawMamboPreview(
        in context: inout GraphicsContext,
        size: CGSize,
        canvas: Color,
        dark: Bool
    ) {
        let bounds = Path(CGRect(origin: .zero, size: size))
        let stops =
            dark
            ? [hexColor(0x221B22), hexColor(0x292934), hexColor(0x243A44)]
            : [hexColor(0xFFF8EF), hexColor(0xF2EAE0), hexColor(0xD2DEDB)]
        context.fill(
            bounds,
            with: .linearGradient(
                Gradient(colors: stops), startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
        var ray = Path()
        ray.move(to: CGPoint(x: size.width * 0.14, y: 0))
        ray.addLine(to: CGPoint(x: size.width * 0.38, y: 0))
        ray.addLine(to: CGPoint(x: size.width * 0.78, y: size.height))
        ray.addLine(to: CGPoint(x: size.width * 0.48, y: size.height))
        ray.closeSubpath()
        context.fill(ray, with: .color(.white.opacity(dark ? 0.045 : 0.22)))

        var ripple = Path()
        ripple.move(to: CGPoint(x: 0, y: size.height * 0.68))
        ripple.addCurve(
            to: CGPoint(x: size.width, y: size.height * 0.67),
            control1: CGPoint(x: size.width * 0.32, y: size.height * 0.61),
            control2: CGPoint(x: size.width * 0.68, y: size.height * 0.75))
        context.stroke(
            ripple,
            with: .color(hexColor(dark ? 0x9AC0C8 : 0x6B8A90, alpha: dark ? 0.24 : 0.20)),
            lineWidth: 1.0)

        let fishAlpha = dark ? 0.34 : 0.28
        let fishTint = hexColor(dark ? 0xBFD4D8 : 0x526D77, alpha: fishAlpha)
        let cx = size.width * 0.56
        let cy = size.height * 0.62
        let fw = size.width * 0.58
        let fh = fw * 0.22
        var fish = Path()
        fish.move(to: CGPoint(x: cx - fw * 0.38, y: cy))
        fish.addCurve(
            to: CGPoint(x: cx + fw * 0.48, y: cy),
            control1: CGPoint(x: cx - fw * 0.18, y: cy - fh * 0.65),
            control2: CGPoint(x: cx + fw * 0.22, y: cy - fh * 0.55))
        fish.addCurve(
            to: CGPoint(x: cx - fw * 0.38, y: cy),
            control1: CGPoint(x: cx + fw * 0.22, y: cy + fh * 0.55),
            control2: CGPoint(x: cx - fw * 0.18, y: cy + fh * 0.65))
        fish.closeSubpath()
        fish.move(to: CGPoint(x: cx - fw * 0.34, y: cy))
        fish.addLine(to: CGPoint(x: cx - fw * 0.54, y: cy - fh * 0.62))
        fish.addLine(to: CGPoint(x: cx - fw * 0.46, y: cy))
        fish.addLine(to: CGPoint(x: cx - fw * 0.54, y: cy + fh * 0.62))
        fish.closeSubpath()
        context.fill(fish, with: .color(fishTint))

        let eyeR = fh * 0.08
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: cx + fw * 0.32 - eyeR, y: cy - fh * 0.1 - eyeR, width: eyeR * 2, height: eyeR * 2)),
            with: .color(canvas.opacity(min(1.0, fishAlpha * 1.4))))
    }

    /// Studio / Linen: warm stationery paper with woven grain and botanical ink sprigs.
    private static func drawStudioLinen(
        in context: inout GraphicsContext,
        size: CGSize,
        canvas: Color,
        action: Color,
        dark: Bool,
        alphaScale: Double,
        miniPreview: Bool
    ) {
        let bounds = Path(CGRect(origin: .zero, size: size))
        let washBottom = hexColor(dark ? 0x282621 : 0xF0E8DA)
        context.fill(
            bounds,
            with: .linearGradient(
                Gradient(colors: [canvas, washBottom]),
                startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))

        let weaveBase = (dark ? 0.06 : 0.075) * alphaScale
        let weaveColor = hexColor(dark ? 0xD6CEC0 : 0x8C7E6A, alpha: weaveBase)
        let weaveStep: CGFloat = miniPreview ? 9 : 22
        let strokeThin: CGFloat = miniPreview ? 0.45 : 0.6
        var y = weaveStep * 0.5
        while y < size.height {
            var line = Path()
            line.move(to: CGPoint(x: 0, y: y))
            line.addLine(to: CGPoint(x: size.width, y: y))
            context.stroke(line, with: .color(weaveColor), lineWidth: strokeThin)
            y += weaveStep
        }
        var x = weaveStep * 0.5
        let verticalColor = hexColor(dark ? 0xD6CEC0 : 0x8C7E6A, alpha: weaveBase * 0.65)
        while x < size.width {
            var line = Path()
            line.move(to: CGPoint(x: x, y: 0))
            line.addLine(to: CGPoint(x: x, y: size.height))
            context.stroke(line, with: .color(verticalColor), lineWidth: strokeThin)
            x += weaveStep
        }
        if !miniPreview {
            var margin = Path()
            let marginX = size.width * 0.09
            margin.move(to: CGPoint(x: marginX, y: 0))
            margin.addLine(to: CGPoint(x: marginX, y: size.height))
            context.stroke(margin, with: .color(action.opacity(0.07 * alphaScale)), lineWidth: 0.9)
        }
        let sprigAlpha = (dark ? 0.22 : 0.20) * alphaScale
        let sprigStroke: CGFloat = miniPreview ? 0.9 : 1.25
        let sprigHex: UInt32 = dark ? 0xC5CEB9 : 0x5A6652
        drawBotanicalSprig(
            in: &context, origin: CGPoint(x: size.width * 0.86, y: size.height * 0.96),
            length: size.height * (miniPreview ? 0.46 : 0.34), angleDeg: -26,
            color: hexColor(sprigHex, alpha: sprigAlpha), strokeWidth: sprigStroke)
        drawBotanicalSprig(
            in: &context, origin: CGPoint(x: size.width * 0.14, y: size.height * 0.04),
            length: size.height * (miniPreview ? 0.38 : 0.28), angleDeg: 152,
            color: hexColor(sprigHex, alpha: sprigAlpha * 0.82), strokeWidth: sprigStroke)
        if !miniPreview {
            drawBotanicalSprig(
                in: &context, origin: CGPoint(x: size.width * 0.04, y: size.height * 0.62),
                length: size.height * 0.22, angleDeg: 32,
                color: hexColor(sprigHex, alpha: sprigAlpha * 0.68), strokeWidth: sprigStroke)
            drawBotanicalSprig(
                in: &context, origin: CGPoint(x: size.width * 0.94, y: size.height * 0.36),
                length: size.height * 0.20, angleDeg: -148,
                color: hexColor(sprigHex, alpha: sprigAlpha * 0.62), strokeWidth: sprigStroke)
        }
    }

    private static func drawBotanicalSprig(
        in context: inout GraphicsContext,
        origin: CGPoint,
        length: CGFloat,
        angleDeg: Double,
        color: Color,
        strokeWidth: CGFloat
    ) {
        var local = context
        local.translateBy(x: origin.x, y: origin.y)
        local.rotate(by: .degrees(angleDeg))
        var stem = Path()
        stem.move(to: .zero)
        stem.addCurve(
            to: CGPoint(x: -length * 0.02, y: -length),
            control1: CGPoint(x: -length * 0.08, y: -length * 0.34),
            control2: CGPoint(x: length * 0.10, y: -length * 0.68))
        local.stroke(stem, with: .color(color), style: StrokeStyle(lineWidth: strokeWidth, lineCap: .round))
        let leafStops: [CGFloat] = [0.24, 0.44, 0.64, 0.82]
        for (idx, t) in leafStops.enumerated() {
            let side: CGFloat = idx.isMultiple(of: 2) ? 1 : -1
            let leafLen = length * (0.20 - CGFloat(idx) * 0.02)
            let baseX = sin(Double(t) * 3.1) * Double(length) * 0.03
            let baseY = -length * t
            var leaf = Path()
            leaf.move(to: CGPoint(x: baseX, y: baseY))
            leaf.addQuadCurve(
                to: CGPoint(x: CGFloat(baseX) + side * leafLen, y: baseY - leafLen * 0.52),
                control: CGPoint(x: CGFloat(baseX) + side * leafLen * 0.55, y: baseY - leafLen * 0.12))
            leaf.addQuadCurve(
                to: CGPoint(x: baseX, y: baseY),
                control: CGPoint(x: CGFloat(baseX) + side * leafLen * 0.42, y: baseY - leafLen * 0.68))
            leaf.closeSubpath()
            local.fill(leaf, with: .color(color.opacity(0.28)))
            local.stroke(
                leaf, with: .color(color), style: StrokeStyle(lineWidth: strokeWidth * 0.8, lineCap: .round))
        }
    }

    /// Terracotta / Sunset: warm sunset horizon glow and layered desert clay arches.
    private static func drawTerracotta(
        in context: inout GraphicsContext,
        size: CGSize,
        action: Color,
        dark: Bool,
        alphaScale: Double,
        miniPreview: Bool
    ) {
        let bounds = Path(CGRect(origin: .zero, size: size))
        let skyStops =
            dark
            ? [hexColor(0x281B18), hexColor(0x3A241E), hexColor(0x1F1512)]
            : [hexColor(0xFDEEE1), hexColor(0xF7DBC7), hexColor(0xF2DFD1)]
        context.fill(
            bounds,
            with: .linearGradient(
                Gradient(colors: skyStops), startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))

        let sunCenter = CGPoint(x: size.width * 0.72, y: size.height * 0.26)
        let sunRadius = size.width * (miniPreview ? 0.56 : 0.44)
        let glowColor = hexColor(dark ? 0xE88A65 : 0xF49D72, alpha: (dark ? 0.26 : 0.34) * alphaScale)
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: sunCenter.x - sunRadius, y: sunCenter.y - sunRadius,
                    width: sunRadius * 2, height: sunRadius * 2)),
            with: .radialGradient(
                Gradient(colors: [glowColor, .clear]), center: sunCenter,
                startRadius: 0, endRadius: sunRadius))
        let orbR = size.width * (miniPreview ? 0.14 : 0.09)
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: sunCenter.x - orbR, y: sunCenter.y - orbR, width: orbR * 2, height: orbR * 2)),
            with: .color(hexColor(dark ? 0xF2AD88 : 0xEF9364, alpha: (dark ? 0.22 : 0.26) * alphaScale)))

        drawClayArch(
            in: &context, bottomCenter: CGPoint(x: size.width * 0.28, y: size.height),
            width: size.width * 0.54, height: size.height * 0.42,
            color: hexColor(dark ? 0x6B3C2D : 0xE4AE92, alpha: (dark ? 0.28 : 0.30) * alphaScale))
        drawClayArch(
            in: &context, bottomCenter: CGPoint(x: size.width * 0.76, y: size.height),
            width: size.width * 0.62, height: size.height * 0.52,
            color: hexColor(dark ? 0x8C4E38 : 0xD68D6D, alpha: (dark ? 0.22 : 0.24) * alphaScale))
        drawClayArch(
            in: &context, bottomCenter: CGPoint(x: size.width * 0.52, y: size.height),
            width: size.width * 0.42, height: size.height * 0.28,
            color: hexColor(dark ? 0x4F2B20 : 0xCC7C5A, alpha: (dark ? 0.28 : 0.18) * alphaScale))

        var dune = Path()
        dune.move(to: CGPoint(x: 0, y: size.height * 0.78))
        dune.addCurve(
            to: CGPoint(x: size.width, y: size.height * 0.75),
            control1: CGPoint(x: size.width * 0.30, y: size.height * 0.70),
            control2: CGPoint(x: size.width * 0.68, y: size.height * 0.84))
        context.stroke(
            dune, with: .color(action.opacity((dark ? 0.16 : 0.12) * alphaScale)),
            lineWidth: miniPreview ? 0.9 : 1.3)
    }

    private static func drawClayArch(
        in context: inout GraphicsContext,
        bottomCenter: CGPoint,
        width: CGFloat,
        height: CGFloat,
        color: Color
    ) {
        let halfW = width * 0.5
        let topY = max(0, bottomCenter.y - height)
        let springY = min(bottomCenter.y, topY + halfW)
        var arch = Path()
        arch.move(to: CGPoint(x: bottomCenter.x - halfW, y: bottomCenter.y))
        arch.addLine(to: CGPoint(x: bottomCenter.x - halfW, y: springY))
        arch.addCurve(
            to: CGPoint(x: bottomCenter.x, y: topY),
            control1: CGPoint(x: bottomCenter.x - halfW, y: topY + halfW * 0.44),
            control2: CGPoint(x: bottomCenter.x - halfW * 0.56, y: topY))
        arch.addCurve(
            to: CGPoint(x: bottomCenter.x + halfW, y: springY),
            control1: CGPoint(x: bottomCenter.x + halfW * 0.56, y: topY),
            control2: CGPoint(x: bottomCenter.x + halfW, y: topY + halfW * 0.44))
        arch.addLine(to: CGPoint(x: bottomCenter.x + halfW, y: bottomCenter.y))
        arch.closeSubpath()
        context.fill(arch, with: .color(color))
    }

    /// Botanical / Matcha: soft sage and jade leaf silhouettes with watercolor pools.
    private static func drawBotanicalMatcha(
        in context: inout GraphicsContext,
        size: CGSize,
        canvas: Color,
        dark: Bool,
        alphaScale: Double,
        miniPreview: Bool
    ) {
        let bounds = Path(CGRect(origin: .zero, size: size))
        context.fill(
            bounds,
            with: .linearGradient(
                Gradient(colors: [canvas, hexColor(dark ? 0x1A281A : 0xE6EEDC)]),
                startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
        let poolACenter = CGPoint(x: size.width * 0.18, y: size.height * 0.22)
        let poolAR = size.width * 0.56
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: poolACenter.x - poolAR, y: poolACenter.y - poolAR,
                    width: poolAR * 2, height: poolAR * 2)),
            with: .radialGradient(
                Gradient(colors: [
                    hexColor(dark ? 0x476A45 : 0xBBD4AE, alpha: (dark ? 0.24 : 0.26) * alphaScale), .clear
                ]),
                center: poolACenter, startRadius: 0, endRadius: poolAR))

        let poolBCenter = CGPoint(x: size.width * 0.85, y: size.height * 0.72)
        let poolBR = size.width * 0.62
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: poolBCenter.x - poolBR, y: poolBCenter.y - poolBR,
                    width: poolBR * 2, height: poolBR * 2)),
            with: .radialGradient(
                Gradient(colors: [
                    hexColor(dark ? 0x2D5444 : 0xC2DBC9, alpha: (dark ? 0.22 : 0.24) * alphaScale), .clear
                ]),
                center: poolBCenter, startRadius: 0, endRadius: poolBR))

        let deepLeaf = hexColor(dark ? 0x7FA979 : 0x567F52, alpha: (dark ? 0.22 : 0.18) * alphaScale)
        let softLeaf = hexColor(dark ? 0x567D54 : 0x83A87A, alpha: (dark ? 0.22 : 0.16) * alphaScale)
        drawBotanicalBranch(
            in: &context, base: CGPoint(x: size.width * 0.08, y: size.height * 1.02),
            tip: CGPoint(x: size.width * 0.54, y: size.height * 0.56),
            color: deepLeaf, leafScale: miniPreview ? 1.05 : 0.92)
        drawBotanicalBranch(
            in: &context, base: CGPoint(x: size.width * 0.96, y: size.height * 0.04),
            tip: CGPoint(x: size.width * 0.52, y: size.height * 0.36),
            color: softLeaf, leafScale: miniPreview ? 0.95 : 0.82)
        if !miniPreview {
            drawBotanicalBranch(
                in: &context, base: CGPoint(x: size.width * 0.94, y: size.height * 0.94),
                tip: CGPoint(x: size.width * 0.66, y: size.height * 0.66),
                color: softLeaf.opacity(0.85), leafScale: 0.75)
        }
    }

    private static func drawBotanicalBranch(
        in context: inout GraphicsContext,
        base: CGPoint,
        tip: CGPoint,
        color: Color,
        leafScale: CGFloat
    ) {
        let mid = CGPoint(x: (base.x + tip.x) * 0.5 - (tip.y - base.y) * 0.08, y: (base.y + tip.y) * 0.5)
        var stem = Path()
        stem.move(to: base)
        stem.addQuadCurve(to: tip, control: mid)
        context.stroke(stem, with: .color(color), style: StrokeStyle(lineWidth: 1.3, lineCap: .round))
        let dx = Double(tip.x - base.x)
        let dy = Double(tip.y - base.y)
        let dist = max(1.0, hypot(dx, dy))
        let baseAngle = atan2(dy, dx) * 180.0 / .pi
        let leafPositions: [CGFloat] = [0.26, 0.48, 0.70, 0.90]
        for (idx, t) in leafPositions.enumerated() {
            let omt = 1 - t
            let px = omt * omt * base.x + 2 * omt * t * mid.x + t * t * tip.x
            let py = omt * omt * base.y + 2 * omt * t * mid.y + t * t * tip.y
            let side = idx.isMultiple(of: 2) ? 1.0 : -1.0
            let leafLen = CGFloat(dist) * 0.22 * leafScale * (1 - CGFloat(idx) * 0.08)
            let leafWid = leafLen * 0.46
            var local = context
            local.translateBy(x: px, y: py)
            local.rotate(by: .degrees(baseAngle + side * 42.0))
            var blade = Path()
            blade.move(to: .zero)
            blade.addCurve(
                to: CGPoint(x: leafLen, y: 0),
                control1: CGPoint(x: leafLen * 0.28, y: -leafWid),
                control2: CGPoint(x: leafLen * 0.78, y: -leafWid * 0.72))
            blade.addCurve(
                to: .zero,
                control1: CGPoint(x: leafLen * 0.78, y: leafWid * 0.72),
                control2: CGPoint(x: leafLen * 0.28, y: leafWid))
            blade.closeSubpath()
            local.fill(blade, with: .color(color))
        }
    }

    /// Starlight / Indigo: twilight sky with crescent moon, constellations, and four-point stars.
    private static func drawStarlight(
        in context: inout GraphicsContext,
        size: CGSize,
        dark: Bool,
        alphaScale: Double,
        miniPreview: Bool
    ) {
        let skyTop = hexColor(dark ? 0x0E1122 : 0xE3E6F6)
        let skyMid = hexColor(dark ? 0x181D36 : 0xECEEF9)
        let skyHorizon = hexColor(dark ? 0x23294B : 0xF3F3FA)
        context.fill(
            Path(CGRect(origin: .zero, size: size)),
            with: .linearGradient(
                Gradient(colors: [skyTop, skyMid, skyHorizon]),
                startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
        let moonCenter = CGPoint(x: size.width * 0.78, y: size.height * 0.19)
        let shimmerR = size.width * 0.56
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: moonCenter.x - shimmerR, y: moonCenter.y - shimmerR,
                    width: shimmerR * 2, height: shimmerR * 2)),
            with: .radialGradient(
                Gradient(colors: [
                    hexColor(dark ? 0x7D8BE0 : 0x8C96D6, alpha: (dark ? 0.16 : 0.18) * alphaScale), .clear
                ]),
                center: moonCenter, startRadius: 0, endRadius: shimmerR))
        let moonR = size.width * (miniPreview ? 0.13 : 0.068)
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: moonCenter.x - moonR, y: moonCenter.y - moonR, width: moonR * 2, height: moonR * 2)),
            with: .color(hexColor(dark ? 0xF3EBC8 : 0x4A5394, alpha: (dark ? 0.78 : 0.34) * alphaScale)))
        let cutR = moonR * 0.84
        context.fill(
            Path(
                ellipseIn: CGRect(
                    x: moonCenter.x + moonR * 0.38 - cutR, y: moonCenter.y - moonR * 0.18 - cutR,
                    width: cutR * 2, height: cutR * 2)),
            with: .color(skyTop))

        let starAlpha = (dark ? 0.65 : 0.30) * alphaScale
        let starHex: UInt32 = dark ? 0xE7EBFF : 0x424B8C
        let coords: [(CGFloat, CGFloat, Double)] = [
            (0.16, 0.14, 1.0), (0.32, 0.24, 0.65), (0.24, 0.42, 0.85), (0.56, 0.12, 0.6),
            (0.48, 0.34, 0.9), (0.84, 0.44, 0.75), (0.68, 0.62, 0.95), (0.20, 0.72, 0.7),
            (0.42, 0.82, 0.8), (0.88, 0.80, 0.65), (0.12, 0.54, 0.5), (0.60, 0.88, 0.6)
        ]
        for (a, b) in [(0, 1), (1, 4), (4, 3), (2, 7), (6, 8)] {
            var link = Path()
            link.move(to: CGPoint(x: size.width * coords[a].0, y: size.height * coords[a].1))
            link.addLine(to: CGPoint(x: size.width * coords[b].0, y: size.height * coords[b].1))
            context.stroke(
                link, with: .color(hexColor(starHex, alpha: starAlpha * 0.28)),
                lineWidth: miniPreview ? 0.45 : 0.7)
        }
        for (idx, (fx, fy, weight)) in coords.enumerated() {
            let center = CGPoint(x: size.width * fx, y: size.height * fy)
            let dotR = (miniPreview ? 1.3 : 1.8) * weight
            let color = hexColor(starHex, alpha: starAlpha * weight)
            if idx.isMultiple(of: 3) {
                drawFourPointStar(in: &context, center: center, radius: dotR * 2.8, color: color)
            } else {
                context.fill(
                    Path(ellipseIn: CGRect(x: center.x - dotR, y: center.y - dotR, width: dotR * 2, height: dotR * 2)),
                    with: .color(color))
            }
        }
    }

    private static func drawFourPointStar(
        in context: inout GraphicsContext,
        center: CGPoint,
        radius: Double,
        color: Color
    ) {
        let inner = radius * 0.24
        var path = Path()
        for i in 0..<8 {
            let r = i.isMultiple(of: 2) ? radius : inner
            let angle = Double(i) * .pi / 4.0 - .pi / 2.0
            let pt = CGPoint(x: Double(center.x) + cos(angle) * r, y: Double(center.y) + sin(angle) * r)
            if i == 0 { path.move(to: pt) } else { path.addLine(to: pt) }
        }
        path.closeSubpath()
        context.fill(path, with: .color(color))
    }

    /// Coastal / Tide: sea-glass waves and gentle tide contour lines (zero fish).
    private static func drawCoastal(
        in context: inout GraphicsContext,
        size: CGSize,
        canvas: Color,
        dark: Bool,
        alphaScale: Double,
        miniPreview: Bool
    ) {
        let top = hexColor(dark ? 0x142225 : 0xECF6F6)
        let bottom = hexColor(dark ? 0x1D393E : 0xCDE5E6)
        context.fill(
            Path(CGRect(origin: .zero, size: size)),
            with: .linearGradient(
                Gradient(colors: [top, canvas, bottom]),
                startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
        let bands: [CGFloat] = [0.54, 0.68, 0.80, 0.90]
        let bandHexes: [UInt32] =
            dark
            ? [0x284F55, 0x21464C, 0x2E5E66, 0x1A3A40]
            : [0xD2EAEA, 0xBAE0E1, 0xA2D2D5, 0xC5E3E4]
        let contour = hexColor(dark ? 0x9AD9DF : 0x3E7880, alpha: (dark ? 0.20 : 0.16) * alphaScale)
        for (idx, fracY) in bands.enumerated() {
            let y0 = size.height * fracY
            let amp = size.height * (0.025 + CGFloat(idx % 2) * 0.012)
            let shift = CGFloat(idx) * 0.18
            var crest = Path()
            crest.move(to: CGPoint(x: 0, y: y0))
            crest.addCurve(
                to: CGPoint(x: size.width, y: y0 - amp * 0.25),
                control1: CGPoint(x: size.width * (0.28 + shift * 0.2), y: y0 - amp),
                control2: CGPoint(x: size.width * (0.68 - shift * 0.2), y: y0 + amp))
            var waveFill = crest
            waveFill.addLine(to: CGPoint(x: size.width, y: size.height))
            waveFill.addLine(to: CGPoint(x: 0, y: size.height))
            waveFill.closeSubpath()
            context.fill(
                waveFill,
                with: .color(hexColor(bandHexes[idx], alpha: (dark ? 0.34 : 0.36) * alphaScale)))
            context.stroke(crest, with: .color(contour), lineWidth: miniPreview ? 0.7 : 1.05)
        }
        let upperContourCount = miniPreview ? 2 : 4
        for idx in 0..<upperContourCount {
            let y = size.height * (0.14 + CGFloat(idx) * 0.10)
            var arc = Path()
            arc.move(to: CGPoint(x: -size.width * 0.05, y: y))
            arc.addCurve(
                to: CGPoint(x: size.width * 1.05, y: y + size.height * 0.008),
                control1: CGPoint(x: size.width * 0.32, y: y + size.height * 0.024),
                control2: CGPoint(x: size.width * 0.70, y: y - size.height * 0.024))
            context.stroke(arc, with: .color(contour.opacity(0.55)), lineWidth: miniPreview ? 0.55 : 0.8)
        }
        let foam = hexColor(dark ? 0xB5E6EA : 0xFFFFFF, alpha: (dark ? 0.18 : 0.45) * alphaScale)
        let pebbleSpecs: [(CGFloat, CGFloat, CGFloat)] = [
            (0.18, 0.73, 2.5), (0.76, 0.62, 3.2), (0.46, 0.86, 2.2)
        ]
        for (px, py, r) in pebbleSpecs {
            let w = r * (miniPreview ? 1.6 : 2.4)
            let h = r * (miniPreview ? 1.0 : 1.4)
            context.fill(
                Path(ellipseIn: CGRect(x: size.width * px, y: size.height * py, width: w, height: h)),
                with: .color(foam))
        }
    }
}
