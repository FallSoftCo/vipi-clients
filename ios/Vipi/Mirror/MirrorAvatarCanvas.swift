import CoreGraphics
import Foundation
import SwiftUI
import UIKit
import VipiCore

///Exported `.vipiavatarpack` gift result verified by `MirrorPackCodec`.
struct ExportedMirrorGiftPack: Sendable {
    let envelope: MirrorAvatarPackEnvelope
    let canonicalJson: String
    let packFileURL: URL
}

/// Pure CoreGraphics & SwiftUI Canvas vector bridge for `VipiCore` `MirrorCompiledScene`.
enum MirrorVectorGraphics {
    static let defaultIdleClips: [MirrorActiveClipInstance] = [
        MirrorActiveClipInstance(clipId: "idle_alive")
    ]

    static func buildCGPath(commands: [MirrorPathCommand]) -> CGPath {
        let path = CGMutablePath()
        for command in commands {
            switch command {
            case .moveTo(let x, let y):
                path.move(to: CGPoint(x: x, y: y))
            case .lineTo(let x, let y):
                path.addLine(to: CGPoint(x: x, y: y))
            case .quadTo(let x1, let y1, let x, let y):
                path.addQuadCurve(
                    to: CGPoint(x: x, y: y),
                    control: CGPoint(x: x1, y: y1)
                )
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
    static func renderToCGImage(scene: MirrorCompiledScene, pixelSize: Int = 256) -> CGImage? {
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

        // Flip CoreGraphics origin from bottom-left to canonical top-left `256×256` space.
        ctx.translateBy(x: 0, y: CGFloat(pixelSize))
        let scale = CGFloat(pixelSize) / CGFloat(MirrorPolicy.viewboxSize)
        ctx.scaleBy(x: scale, y: -scale)
        ctx.setAllowsAntialiasing(true)
        ctx.setShouldAntialias(true)

        let outerR = CGFloat(MirrorPolicy.outerMaskRadius)
        let cx = CGFloat(MirrorPolicy.opticalCenterX)
        let cy = CGFloat(MirrorPolicy.opticalCenterY)
        ctx.addEllipse(in: CGRect(x: cx - outerR, y: cy - outerR, width: outerR * 2, height: outerR * 2))
        ctx.clip()

        for layer in scene.layers {
            drawLayerInCGContext(ctx, layer: layer, colorSpace: colorSpace)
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
            if let fillHex = primitive.fillHex,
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
}

/// Live SwiftUI `Canvas` + `TimelineView` vector character view (`32pt` chat token -> `240pt`
/// Floor `-1` Mirror Studio stage) with 3-way `avatar | photo | hybrid` presentation and strict
/// `accessibilityReduceMotion` calm hero-frame fallback.
struct MirrorAvatarCanvas: View {
    let identity: MirrorIdentityDescriptor?
    var catalog: MirrorCatalog = MirrorStarterAnimalPack.catalog
    var surface: MirrorRenderSurface = .chatList
    var activeClips: [MirrorActiveClipInstance] = MirrorVectorGraphics.defaultIdleClips
    var explicitReduceMotion: Bool = false
    var profilePhoto: UIImage?
    var monogramText: String = "?"
    var showHybridCornerBadge: Bool = true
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
                reduceMotion: effectiveReduceMotion
            )
            ZStack(alignment: .bottomTrailing) {
                MirrorCompiledSceneCanvasView(scene: scene)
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
                            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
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

    var body: some View {
        Canvas(opaque: false, rendersAsynchronously: false) { context, size in
            let side = min(size.width, size.height)
            guard scene.valid, side > 0 else { return }
            let scale = side / CGFloat(MirrorPolicy.viewboxSize)
            let offsetX = (size.width - side) * 0.5
            let offsetY = (size.height - side) * 0.5

            var rootCtx = context
            rootCtx.translateBy(x: offsetX, y: offsetY)
            rootCtx.scaleBy(x: scale, y: scale)

            let r = CGFloat(MirrorPolicy.outerMaskRadius)
            let cx = CGFloat(MirrorPolicy.opticalCenterX)
            let cy = CGFloat(MirrorPolicy.opticalCenterY)
            let outerFrame = Path(ellipseIn: CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2))
            rootCtx.clip(to: outerFrame)

            for layer in scene.layers {
                drawLayer(layer, into: rootCtx)
            }
        }
    }

    private func drawLayer(_ layer: MirrorCompiledLayer, into parentContext: GraphicsContext) {
        var layerCtx = parentContext
        layerCtx.concatenate(MirrorVectorGraphics.toCGAffineTransform(layer.worldTransform))

        for mask in layer.appliedClipMasks {
            let maskPath = Path(MirrorVectorGraphics.buildCGPath(commands: mask.commands))
            layerCtx.clip(to: maskPath, style: FillStyle(eoFill: false))
        }

        for primitive in layer.primitives where primitive.opacity > 0.0 {
            let path = Path(MirrorVectorGraphics.buildCGPath(commands: primitive.commands))
            if let fillHex = primitive.fillHex,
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
                let color = MirrorVectorGraphics.parseColor(hex: strokeHex, opacity: primitive.opacity)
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
}
