import CoreGraphics
import Foundation
import SwiftUI
import UIKit
import VipiCore

/// Live SwiftUI `Canvas` + `TimelineView` vector character view (`32pt` chat token -> `286pt`
/// Floor `-1` full-body Mirror Studio turnaround stage, plus borderless `facingLeft` promenade
/// support for `+0.5` Living Horizon streets).
struct MirrorAvatarCanvas: View {
    let identity: MirrorIdentityDescriptor?
    var catalog: MirrorCatalog = MirrorV3CatalogCodec.corePackV3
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
    @Environment(\.scenePhase) private var scenePhase
    @State private var animationAnchorDate = Date()

    private var effectiveReduceMotion: Bool {
        explicitReduceMotion || systemReduceMotion
    }

    private func shouldAnimateContinuously(clips: [MirrorActiveClipInstance]) -> Bool {
        guard scenePhase == .active, !effectiveReduceMotion, !clips.isEmpty else { return false }
        if surface == .mirrorStudio { return true }
        return clips != MirrorVectorGraphics.defaultIdleClips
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
        let resolvedIdentity = MirrorV3CatalogCodec.upgradeLegacyIdentity(activeIdentity, catalog: catalog)
        let resolvedClips = MirrorV3CatalogCodec.upgradeLegacyClips(activeClips, catalog: catalog)
        let animating = shouldAnimateContinuously(clips: resolvedClips)
        let interval: TimeInterval? = surface == .mirrorStudio ? nil : (1.0 / 30.0)
        return TimelineView(
            .animation(
                minimumInterval: interval,
                paused: !animating
            )
        ) { timeline in
            let elapsedMs = animating ? computeElapsedMs(now: timeline.date) : 0
            let scene = MirrorLayerGraph.compileScene(
                identity: resolvedIdentity,
                catalog: catalog,
                appearance: appearance,
                activeClips: resolvedClips,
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
                        identity: MirrorV3CatalogCodec.upgradeLegacyIdentity(
                            activeIdentity,
                            catalog: catalog
                        ),
                        catalog: catalog,
                        appearance: appearance,
                        activeClips: MirrorV3CatalogCodec.upgradeLegacyClips(
                            activeClips,
                            catalog: catalog
                        ),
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

            let useSingleShadow = min(size.width, size.height) <= 48
            let hasMedallion = scene.layers.contains { $0.slot == "bg_shape" } && !borderless
            for layer in scene.layers {
                if scene.portraitCrop != nil && layer.slot == "shadow_ground" { continue }
                Self.drawLayer(layer, singleShadowPass: useSingleShadow, into: rootCtx)
            }
            if hasMedallion {
                drawPaperGrainAndRim(into: rootCtx)
            }
        }
        .drawingGroup()
    }

    nonisolated static func drawLayer(
        _ layer: MirrorCompiledLayer,
        singleShadowPass: Bool = false,
        into parentContext: GraphicsContext
    ) {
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
                if singleShadowPass {
                    var sCtx = layerCtx
                    sCtx.translateBy(x: CGFloat(sh.dx), y: CGFloat(sh.dy))
                    sCtx.fill(
                        path,
                        with: .color(shColor.opacity(0.42)),
                        style: FillStyle(eoFill: primitive.fillRule == .evenodd)
                    )
                } else {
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
        if let grainImage = MirrorVectorGraphics.medallionGrainOverlay() {
            ctx.draw(
                Image(decorative: grainImage, scale: 1),
                in: CGRect(x: 0, y: 0, width: 256, height: 256)
            )
            return
        }
        let rim = Path(ellipseIn: CGRect(x: 26.8, y: 26.8, width: 202.4, height: 202.4))
        ctx.stroke(
            rim,
            with: .color(Color(.sRGB, red: 1.0, green: 0.992, blue: 0.973, opacity: 0.88)),
            style: StrokeStyle(lineWidth: 3.6)
        )
    }
}
