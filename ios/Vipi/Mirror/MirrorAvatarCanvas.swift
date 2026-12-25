import CoreGraphics
import Foundation
import SwiftUI
import UIKit
import VipiCore

/// Exported `.vipiavatarpack` gift result verified by `MirrorPackCodec`.
struct ExportedMirrorGiftPack: Sendable {
    let envelope: MirrorAvatarPackEnvelope
    let canonicalJson: String
    let packFileURL: URL
}

/// Pure CoreGraphics & SwiftUI Canvas vector bridge for `VipiCore` `MirrorCompiledScene`.
enum MirrorVectorGraphics {
    struct GrainSpeck: Sendable {
        let x: CGFloat
        let y: CGFloat
        let r: CGFloat
        let warm: Bool
    }

    static let defaultIdleClips: [MirrorActiveClipInstance] = [
        MirrorActiveClipInstance(clipId: "idle_alive")
    ]

    static let paperGrainSpecks: [GrainSpeck] = {
        var list: [GrainSpeck] = []
        list.reserveCapacity(180)
        var s: UInt64 = 0x517C_C1B7_2722_0A95
        for i in 0..<180 {
            s ^= s << 13
            s ^= s >> 7
            s ^= s << 17
            let x = 18.0 + CGFloat(s & 0xFFFF) / 65535.0 * 220.0
            let y = 18.0 + CGFloat((s >> 16) & 0xFFFF) / 65535.0 * 220.0
            let r = 0.55 + CGFloat((s >> 32) & 0xFF) / 255.0 * 0.95
            list.append(GrainSpeck(x: x, y: y, r: r, warm: (i & 1) == 0))
        }
        return list
    }()

    static func buildCGPath(commands: [MirrorPathCommand]) -> CGPath {
        let path = CGMutablePath()
        for command in commands {
            switch command {
            case .moveTo(let x, let y):
                path.move(to: CGPoint(x: x, y: y))
            case .lineTo(let x, let y):
                path.addLine(to: CGPoint(x: x, y: y))
            case .quadTo(let x1, let y1, let x, let y):
                path.addQuadCurve(to: CGPoint(x: x, y: y), control: CGPoint(x: x1, y: y1))
            case .cubicTo(let x1, let y1, let x2, let y2, let x, let y):
                path.addCurve(
                    to: CGPoint(x: x, y: y),
                    control1: CGPoint(x: x1, y: y1),
                    control2: CGPoint(x: x2, y: y2)
                )
            case .close:
                path.closeSubpath()
            }
        }
        return path
    }

    static func toCGAffineTransform(_ transform: MirrorTransform2D) -> CGAffineTransform {
        CGAffineTransform(
            a: CGFloat(transform.a),
            b: CGFloat(transform.b),
            c: CGFloat(transform.c),
            d: CGFloat(transform.d),
            tx: CGFloat(transform.tx),
            ty: CGFloat(transform.ty)
        )
    }

    static func mapCGLineCap(_ cap: MirrorLineCap) -> CGLineCap {
        switch cap {
        case .round: return .round
        case .butt: return .butt
        case .square: return .square
        }
    }

    static func parseRGBA(
        hex: String,
        opacity: Double = 1.0
    ) -> (red: Double, green: Double, blue: Double, alpha: Double)? {
        guard let normalized = MirrorGuavaPalette.normalizeHexColor(hex) else { return nil }
        let hexDigits = String(normalized.dropFirst())
        guard let rgb = UInt32(hexDigits, radix: 16) else { return nil }
        let clampedAlpha = opacity.isFinite ? min(1.0, max(0.0, opacity)) : 0.0
        return (
            red: Double((rgb >> 16) & 0xFF) / 255.0,
            green: Double((rgb >> 8) & 0xFF) / 255.0,
            blue: Double(rgb & 0xFF) / 255.0,
            alpha: clampedAlpha
        )
    }

    static func parseColor(hex: String, opacity: Double = 1.0) -> Color? {
        guard let rgba = parseRGBA(hex: hex, opacity: opacity) else { return nil }
        return Color(
            .sRGB,
            red: rgba.red,
            green: rgba.green,
            blue: rgba.blue,
            opacity: rgba.alpha
        )
    }

    static func buildSwiftUIGradient(_ grad: MirrorResolvedGradient) -> Gradient? {
        guard grad.stops.count >= 2 else { return nil }
        let sorted = grad.stops.sorted { $0.offset < $1.offset }
        var stops: [Gradient.Stop] = []
        stops.reserveCapacity(sorted.count)
        for stop in sorted {
            guard let color = parseColor(hex: stop.hex, opacity: stop.opacity) else { return nil }
            stops.append(Gradient.Stop(color: color, location: min(1.0, max(0.0, stop.offset))))
        }
        return Gradient(stops: stops)
    }

    static func resolveAppearance(
        colorScheme: ColorScheme,
        contrast: ColorSchemeContrast
    ) -> MirrorAppearance {
        let isDark = colorScheme == .dark
        let isHigh = contrast == .increased
        switch (isDark, isHigh) {
        case (true, true): return .increasedContrastDark
        case (true, false): return .dark
        case (false, true): return .increasedContrastLight
        case (false, false): return .light
        }
    }

    static func hasContinuousOrActiveMotion(
        activeClips: [MirrorActiveClipInstance],
        catalog: MirrorCatalog,
        elapsedTimeMs: Int64,
        reduceMotion: Bool
    ) -> Bool {
        if reduceMotion || activeClips.isEmpty { return false }
        for instance in activeClips {
            guard let clip = catalog.clips[instance.clipId] else { continue }
            if instance.weight <= 0.0 || clip.durationMs <= 0 { continue }
            switch clip.playbackMode {
            case .loop, .pingPong:
                return true
            case .oneShot:
                if elapsedTimeMs - instance.startTimeMs < clip.durationMs {
                    return true
                }
            }
        }
        return false
    }

    /// Rasterizes a compiled `MirrorCompiledScene` into an sRGB `CGImage` using top-left `256×256`
    /// coordinates for hardware test verification and snapshot export.
    static func renderToCGImage(
        scene: MirrorCompiledScene,
        pixelSize: Int = 256,
        facingLeft: Bool = false,
        borderless: Bool = false
    ) -> CGImage? {
        guard scene.valid, pixelSize > 0 else { return nil }
        let colorSpace = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        let bitmapInfo = CGImageAlphaInfo.premultipliedLast.rawValue
        guard
            let ctx = CGContext(
                data: nil,
                width: pixelSize,
                height: pixelSize,
                bitsPerComponent: 8,
                bytesPerRow: pixelSize * 4,
                space: colorSpace,
                bitmapInfo: bitmapInfo
            )
        else { return nil }

        ctx.translateBy(x: 0, y: CGFloat(pixelSize))
        let scale = CGFloat(pixelSize) / CGFloat(MirrorPolicy.viewboxSize)
        ctx.scaleBy(x: scale, y: -scale)
        ctx.setAllowsAntialiasing(true)
        ctx.setShouldAntialias(true)

        let outerR = CGFloat(MirrorPolicy.outerMaskRadius)
        let cx = CGFloat(MirrorPolicy.opticalCenterX)
        let cy = CGFloat(MirrorPolicy.opticalCenterY)
        if !borderless {
            ctx.addEllipse(
                in: CGRect(x: cx - outerR, y: cy - outerR, width: outerR * 2, height: outerR * 2)
            )
            ctx.clip()
        }
        if facingLeft {
            ctx.translateBy(x: CGFloat(MirrorPolicy.viewboxSize), y: 0)
            ctx.scaleBy(x: -1, y: 1)
        }

        let hasMedallion = scene.layers.contains { $0.slot == "bg_shape" } && !borderless
        for layer in scene.layers {
            drawLayerInCGContext(ctx, layer: layer, colorSpace: colorSpace)
        }
        if hasMedallion {
            drawPaperGrainAndRimCG(ctx, colorSpace: colorSpace)
        }
        return ctx.makeImage()
    }

    private static func drawLayerInCGContext(
        _ ctx: CGContext,
        layer: MirrorCompiledLayer,
        colorSpace: CGColorSpace
    ) {
        ctx.saveGState()
        defer { ctx.restoreGState() }
        ctx.concatenate(toCGAffineTransform(layer.worldTransform))

        for mask in layer.appliedClipMasks {
            ctx.addPath(buildCGPath(commands: mask.commands))
            ctx.clip(using: .winding)
        }

        for primitive in layer.primitives where primitive.opacity > 0.0 {
            let cgPath = buildCGPath(commands: primitive.commands)
            if let sh = primitive.shadow,
                let rgba = parseRGBA(hex: sh.hex, opacity: sh.opacity),
                let cgColor = CGColor(
                    colorSpace: colorSpace,
                    components: [rgba.red, rgba.green, rgba.blue, rgba.alpha]
                )
            {
                ctx.saveGState()
                ctx.setShadow(
                    offset: CGSize(width: sh.dx, height: sh.dy),
                    blur: CGFloat(sh.blur),
                    color: cgColor
                )
                ctx.addPath(cgPath)
                ctx.setFillColor(cgColor.copy(alpha: 0.01) ?? cgColor)
                ctx.fillPath(using: primitive.fillRule == .evenodd ? .evenOdd : .winding)
                ctx.restoreGState()
            }
            if let grad = primitive.fillGradient {
                drawCGGradient(
                    ctx, path: cgPath, grad: grad, rule: primitive.fillRule, colorSpace: colorSpace)
            } else if let fillHex = primitive.fillHex,
                let rgba = parseRGBA(hex: fillHex, opacity: primitive.opacity),
                let cgColor = CGColor(
                    colorSpace: colorSpace,
                    components: [rgba.red, rgba.green, rgba.blue, rgba.alpha]
                )
            {
                ctx.saveGState()
                ctx.addPath(cgPath)
                ctx.setFillColor(cgColor)
                ctx.fillPath(using: primitive.fillRule == .evenodd ? .evenOdd : .winding)
                ctx.restoreGState()
            }
            if let strokeHex = primitive.strokeHex,
                primitive.strokeWidth > 0.0,
                let rgba = parseRGBA(hex: strokeHex, opacity: primitive.opacity),
                let cgColor = CGColor(
                    colorSpace: colorSpace,
                    components: [rgba.red, rgba.green, rgba.blue, rgba.alpha]
                )
            {
                ctx.saveGState()
                ctx.addPath(cgPath)
                ctx.setStrokeColor(cgColor)
                ctx.setLineWidth(CGFloat(primitive.strokeWidth))
                ctx.setLineCap(mapCGLineCap(primitive.lineCap))
                ctx.setLineJoin(.round)
                ctx.strokePath()
                ctx.restoreGState()
            }
        }
    }

    private static func drawCGGradient(
        _ ctx: CGContext,
        path: CGPath,
        grad: MirrorResolvedGradient,
        rule: MirrorFillRule,
        colorSpace: CGColorSpace
    ) {
        let sorted = grad.stops.sorted { $0.offset < $1.offset }
        guard sorted.count >= 2 else { return }
        var cgColors: [CGColor] = []
        var locations: [CGFloat] = []
        for stop in sorted {
            guard let rgba = parseRGBA(hex: stop.hex, opacity: stop.opacity),
                let cgColor = CGColor(
                    colorSpace: colorSpace,
                    components: [rgba.red, rgba.green, rgba.blue, rgba.alpha]
                )
            else { return }
            cgColors.append(cgColor)
            locations.append(CGFloat(min(1.0, max(0.0, stop.offset))))
        }
        guard
            let cgGradient = CGGradient(
                colorsSpace: colorSpace,
                colors: cgColors as CFArray,
                locations: locations
            )
        else { return }
        ctx.saveGState()
        ctx.addPath(path)
        ctx.clip(using: rule == .evenodd ? .evenOdd : .winding)
        switch grad.kind {
        case .linear:
            ctx.drawLinearGradient(
                cgGradient,
                start: CGPoint(x: grad.x0, y: grad.y0),
                end: CGPoint(x: grad.x1, y: grad.y1),
                options: [.drawsBeforeStartLocation, .drawsAfterEndLocation]
            )
        case .radial:
            let center = CGPoint(x: grad.x0, y: grad.y0)
            ctx.drawRadialGradient(
                cgGradient,
                startCenter: center,
                startRadius: 0,
                endCenter: center,
                endRadius: CGFloat(max(0.5, grad.radius)),
                options: [.drawsAfterEndLocation]
            )
        }
        ctx.restoreGState()
    }

    private static func drawPaperGrainAndRimCG(_ ctx: CGContext, colorSpace: CGColorSpace) {
        guard
            let warmColor = CGColor(colorSpace: colorSpace, components: [1.0, 0.973, 0.933, 0.105]),
            let inkColor = CGColor(colorSpace: colorSpace, components: [0.227, 0.141, 0.176, 0.052]),
            let fiberColor = CGColor(colorSpace: colorSpace, components: [0.227, 0.141, 0.176, 0.032]),
            let rimColor = CGColor(colorSpace: colorSpace, components: [1.0, 0.992, 0.973, 0.88])
        else { return }
        for speck in paperGrainSpecks {
            ctx.setFillColor(speck.warm ? warmColor : inkColor)
            ctx.fillEllipse(
                in: CGRect(
                    x: speck.x - speck.r, y: speck.y - speck.r, width: speck.r * 2, height: speck.r * 2)
            )
        }
        ctx.setStrokeColor(fiberColor)
        ctx.setLineWidth(0.95)
        ctx.setLineCap(.round)
        for i in stride(from: 0, to: paperGrainSpecks.count, by: 4) {
            let sp = paperGrainSpecks[i]
            ctx.move(to: CGPoint(x: sp.x, y: sp.y))
            ctx.addLine(to: CGPoint(x: sp.x + 6.0, y: sp.y + 1.9))
            ctx.strokePath()
        }
        ctx.setStrokeColor(rimColor)
        ctx.setLineWidth(3.6)
        ctx.strokeEllipse(in: CGRect(x: 26.8, y: 26.8, width: 202.4, height: 202.4))
    }
}

/// Live SwiftUI `Canvas` + `TimelineView` vector character view (`32pt` chat token -> `240pt`
/// Floor `-1` Mirror Studio stage, plus borderless `facingLeft` promenade support for `+0.5`
/// Living Horizon streets).
struct MirrorAvatarCanvas: View {
    let identity: MirrorIdentityDescriptor?
    var catalog: MirrorCatalog = MirrorStarterAnimalPack.catalog
    var surface: MirrorRenderSurface = .chatList
    var activeClips: [MirrorActiveClipInstance] = MirrorVectorGraphics.defaultIdleClips
    var explicitReduceMotion: Bool = false
    var profilePhoto: UIImage?
    var monogramText: String = "?"
    var showHybridCornerBadge: Bool = true
    var facingLeft: Bool = false
    var borderless: Bool = false
    var framing: MirrorFraming = .portrait
    var viewAngle: MirrorViewAngle = .front
    var accessibilityLabelText: String?

    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.colorSchemeContrast) private var colorSchemeContrast
    @State private var animationAnchorDate = Date()

    private var effectiveReduceMotion: Bool {
        explicitReduceMotion || systemReduceMotion
    }

    private var appearance: MirrorAppearance {
        MirrorVectorGraphics.resolveAppearance(
            colorScheme: colorScheme,
            contrast: colorSchemeContrast
        )
    }

    private var presentation: MirrorSurfacePresentation {
        MirrorLayerGraph.resolveSurfacePresentation(
            identity: identity,
            surface: surface,
            hasProfilePhoto: profilePhoto != nil
        )
    }

    var body: some View {
        let base = contentBody
        if let label = accessibilityLabelText {
            base.accessibilityElement(children: .ignore)
                .accessibilityLabel(Text(verbatim: label))
                .accessibilityAddTraits(.isImage)
        } else {
            base
        }
    }

    @ViewBuilder
    private var contentBody: some View {
        switch presentation {
        case .vectorAvatar:
            animatedVectorStage(
                for: identity ?? MirrorIdentityDescriptor(revision: 1, speciesId: "red_fox")
            )
        case .profilePhoto:
            photoOrMonogramStage
        case .monogramFallback:
            monogramCircle
        }
    }

    private func animatedVectorStage(for activeIdentity: MirrorIdentityDescriptor) -> some View {
        TimelineView(
            .animation(
                minimumInterval: 1.0 / 60.0,
                paused: effectiveReduceMotion || activeClips.isEmpty
            )
        ) { timeline in
            let elapsedMs = computeElapsedMs(now: timeline.date)
            let scene = MirrorLayerGraph.compileScene(
                identity: activeIdentity,
                catalog: catalog,
                appearance: appearance,
                activeClips: activeClips,
                timeMs: elapsedMs,
                reduceMotion: effectiveReduceMotion,
                framing: framing,
                viewAngle: viewAngle
            )
            ZStack(alignment: .bottomTrailing) {
                MirrorCompiledSceneCanvasView(
                    scene: scene,
                    facingLeft: facingLeft,
                    borderless: borderless
                )
                if showHybridCornerBadge,
                    activeIdentity.mode == .hybrid,
                    let photo = profilePhoto,
                    surface == .mirrorStudio
                {
                    GeometryReader { proxy in
                        let pip = min(proxy.size.width, proxy.size.height) * 0.28
                        Image(uiImage: photo)
                            .resizable()
                            .scaledToFill()
                            .frame(width: pip, height: pip)
                            .clipShape(Circle())
                            .overlay(Circle().stroke(VipiDesign.outline, lineWidth: 1.5))
                            .frame(
                                maxWidth: .infinity,
                                maxHeight: .infinity,
                                alignment: .bottomTrailing
                            )
                    }
                }
            }
        }
        .onChange(of: activeClips) { _, _ in
            animationAnchorDate = Date()
        }
    }

    private var photoOrMonogramStage: some View {
        GeometryReader { proxy in
            let side = min(proxy.size.width, proxy.size.height)
            ZStack(alignment: .bottomTrailing) {
                if let photo = profilePhoto {
                    Image(uiImage: photo)
                        .resizable()
                        .scaledToFill()
                        .frame(width: side, height: side)
                        .clipShape(Circle())
                        .overlay(Circle().stroke(VipiDesign.separator, lineWidth: 1.5))
                } else {
                    monogramCircle
                }
                if showHybridCornerBadge,
                    let activeIdentity = identity,
                    activeIdentity.mode == .hybrid
                {
                    let badgeSide = side * 0.38
                    let badgeScene = MirrorLayerGraph.compileScene(
                        identity: activeIdentity,
                        catalog: catalog,
                        appearance: appearance,
                        activeClips: activeClips,
                        timeMs: 0,
                        reduceMotion: true
                    )
                    MirrorCompiledSceneCanvasView(scene: badgeScene)
                        .frame(width: badgeSide, height: badgeSide)
                        .background(VipiDesign.surface, in: Circle())
                        .clipShape(Circle())
                        .overlay(Circle().stroke(VipiDesign.separator, lineWidth: 1))
                }
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
        }
    }

    private var monogramCircle: some View {
        let bgHex = MirrorGuavaPalette.resolveBackgroundSlotHex(slotIndex: 0, appearance: appearance)
        let bgColor = MirrorVectorGraphics.parseColor(hex: bgHex) ?? VipiDesign.subdued
        let trimmed = monogramText.trimmingCharacters(in: .whitespacesAndNewlines)
        let glyph = trimmed.isEmpty ? "?" : String(trimmed.prefix(1)).uppercased()
        return ZStack {
            Circle().fill(bgColor)
            Circle().stroke(VipiDesign.separator, lineWidth: 1)
            Text(verbatim: glyph)
                .font(.callout.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
        }
    }

    private func computeElapsedMs(now: Date) -> Int64 {
        if effectiveReduceMotion { return 0 }
        let delta = now.timeIntervalSince(animationAnchorDate)
        return max(0, Int64((delta * 1_000.0).rounded()))
    }
}

struct MirrorCompiledSceneCanvasView: View {
    let scene: MirrorCompiledScene
    var facingLeft: Bool = false
    var borderless: Bool = false

    var body: some View {
        Canvas(opaque: false, rendersAsynchronously: false) { context, size in
            guard scene.valid, min(size.width, size.height) > 0 else { return }
            let flipHorizontal = facingLeft != scene.mirrorHorizontal
            if scene.framing == .fullBody {
                let vbW = max(1.0, CGFloat(scene.viewBoxWidth))
                let vbH = max(1.0, CGFloat(scene.viewBoxHeight))
                let scale = min(size.width / vbW, size.height / vbH)
                let ox = (size.width - vbW * scale) * 0.5
                let oy = (size.height - vbH * scale) * 0.5
                var rootCtx = context
                rootCtx.translateBy(x: ox, y: oy)
                rootCtx.scaleBy(x: scale, y: scale)
                if flipHorizontal {
                    rootCtx.translateBy(x: vbW, y: 0)
                    rootCtx.scaleBy(x: -1, y: 1)
                }
                for layer in scene.layers {
                    if layer.slot == "bg_shape" && borderless { continue }
                    Self.drawLayer(layer, into: rootCtx)
                }
                return
            }

            let side = min(size.width, size.height)
            let scale = side / CGFloat(MirrorPolicy.viewboxSize)
            let offsetX = (size.width - side) * 0.5
            let offsetY = (size.height - side) * 0.5

            var rootCtx = context
            rootCtx.translateBy(x: offsetX, y: offsetY)
            rootCtx.scaleBy(x: scale, y: scale)

            let r = CGFloat(MirrorPolicy.outerMaskRadius)
            let cx = CGFloat(MirrorPolicy.opticalCenterX)
            let cy = CGFloat(MirrorPolicy.opticalCenterY)
            if !borderless {
                let outerFrame = Path(
                    ellipseIn: CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2)
                )
                rootCtx.clip(to: outerFrame)
            }
            if flipHorizontal {
                rootCtx.translateBy(x: CGFloat(MirrorPolicy.viewboxSize), y: 0)
                rootCtx.scaleBy(x: -1, y: 1)
            }
            if let crop = scene.portraitCrop {
                let cropScale = CGFloat(MirrorPolicy.viewboxSize / max(1.0, crop.size))
                rootCtx.translateBy(
                    x: cx - CGFloat(crop.centerX) * cropScale,
                    y: cy - CGFloat(crop.centerY) * cropScale
                )
                rootCtx.scaleBy(x: cropScale, y: cropScale)
            }

            let hasMedallion = scene.layers.contains { $0.slot == "bg_shape" } && !borderless
            for layer in scene.layers {
                if scene.portraitCrop != nil && layer.slot == "shadow_ground" { continue }
                Self.drawLayer(layer, into: rootCtx)
            }
            if hasMedallion {
                drawPaperGrainAndRim(into: rootCtx)
            }
        }
    }

    nonisolated static func drawLayer(_ layer: MirrorCompiledLayer, into parentContext: GraphicsContext) {
        var layerCtx = parentContext
        layerCtx.concatenate(MirrorVectorGraphics.toCGAffineTransform(layer.worldTransform))

        for mask in layer.appliedClipMasks {
            let maskPath = Path(MirrorVectorGraphics.buildCGPath(commands: mask.commands))
            layerCtx.clip(to: maskPath, style: FillStyle(eoFill: false))
        }

        for primitive in layer.primitives where primitive.opacity > 0.0 {
            let path = Path(MirrorVectorGraphics.buildCGPath(commands: primitive.commands))
            if let sh = primitive.shadow,
                let shColor = MirrorVectorGraphics.parseColor(hex: sh.hex, opacity: sh.opacity)
            {
                let taps = 3
                for i in 0..<taps {
                    let factor = CGFloat(0.55 + Double(i) * 0.45)
                    let alphaScale = (0.48 / Double(taps)) * (1.2 - Double(i) * 0.28)
                    let c = shColor.opacity(min(1.0, max(0.0, alphaScale)))
                    var sCtx = layerCtx
                    sCtx.translateBy(x: CGFloat(sh.dx) * factor, y: CGFloat(sh.dy) * factor)
                    sCtx.fill(path, with: .color(c), style: FillStyle(eoFill: primitive.fillRule == .evenodd))
                    if sh.blur > 0.5 {
                        sCtx.stroke(
                            path,
                            with: .color(c.opacity(0.55)),
                            style: StrokeStyle(
                                lineWidth: CGFloat(sh.blur * 0.55) * factor,
                                lineJoin: .round
                            )
                        )
                    }
                }
            }
            if let grad = primitive.fillGradient,
                let swiftGrad = MirrorVectorGraphics.buildSwiftUIGradient(grad)
            {
                var gCtx = layerCtx
                gCtx.opacity = primitive.opacity
                let shading: GraphicsContext.Shading =
                    grad.kind == .linear
                    ? .linearGradient(
                        swiftGrad,
                        startPoint: CGPoint(x: grad.x0, y: grad.y0),
                        endPoint: CGPoint(x: grad.x1, y: grad.y1)
                    )
                    : .radialGradient(
                        swiftGrad,
                        center: CGPoint(x: grad.x0, y: grad.y0),
                        startRadius: 0,
                        endRadius: CGFloat(max(0.5, grad.radius))
                    )
                gCtx.fill(
                    path,
                    with: shading,
                    style: FillStyle(eoFill: primitive.fillRule == .evenodd)
                )
            } else if let fillHex = primitive.fillHex,
                let color = MirrorVectorGraphics.parseColor(hex: fillHex, opacity: primitive.opacity)
            {
                layerCtx.fill(
                    path,
                    with: .color(color),
                    style: FillStyle(eoFill: primitive.fillRule == .evenodd)
                )
            }
            if let strokeHex = primitive.strokeHex,
                primitive.strokeWidth > 0.0,
                let color = MirrorVectorGraphics.parseColor(
                    hex: strokeHex,
                    opacity: primitive.opacity
                )
            {
                let strokeStyle = StrokeStyle(
                    lineWidth: CGFloat(primitive.strokeWidth),
                    lineCap: MirrorVectorGraphics.mapCGLineCap(primitive.lineCap),
                    lineJoin: .round
                )
                layerCtx.stroke(path, with: .color(color), style: strokeStyle)
            }
        }
    }

    private func drawPaperGrainAndRim(into ctx: GraphicsContext) {
        let warm = Color(.sRGB, red: 1.0, green: 0.973, blue: 0.933, opacity: 0.105)
        let ink = Color(.sRGB, red: 0.227, green: 0.141, blue: 0.176, opacity: 0.052)
        let fiber = Color(.sRGB, red: 0.227, green: 0.141, blue: 0.176, opacity: 0.032)
        for sp in MirrorVectorGraphics.paperGrainSpecks {
            let dot = Path(
                ellipseIn: CGRect(x: sp.x - sp.r, y: sp.y - sp.r, width: sp.r * 2, height: sp.r * 2))
            ctx.fill(dot, with: .color(sp.warm ? warm : ink))
        }
        for i in stride(from: 0, to: MirrorVectorGraphics.paperGrainSpecks.count, by: 4) {
            let sp = MirrorVectorGraphics.paperGrainSpecks[i]
            var line = Path()
            line.move(to: CGPoint(x: sp.x, y: sp.y))
            line.addLine(to: CGPoint(x: sp.x + 6.0, y: sp.y + 1.9))
            ctx.stroke(line, with: .color(fiber), style: StrokeStyle(lineWidth: 0.95, lineCap: .round))
        }
        let rim = Path(ellipseIn: CGRect(x: 26.8, y: 26.8, width: 202.4, height: 202.4))
        ctx.stroke(
            rim,
            with: .color(Color(.sRGB, red: 1.0, green: 0.992, blue: 0.973, opacity: 0.88)),
            style: StrokeStyle(lineWidth: 3.6)
        )
    }
}
