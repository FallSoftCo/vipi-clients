import CoreGraphics
import Foundation
import SwiftUI
import VipiCore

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

    private final class VectorCache: @unchecked Sendable {
        static let shared = VectorCache()
        private let maxPathEntries = 512
        private let maxColorEntries = 256
        private let lock = NSLock()
        private var paths: [String: CGPath] = [:]
        private var pathOrder: [String] = []
        private var rgbMap: [String: (red: Double, green: Double, blue: Double)] = [:]
        private var rgbOrder: [String] = []
        private var medallionGrain: CGImage?

        private static func pathKey(for commands: [MirrorPathCommand]) -> String {
            var key = ""
            key.reserveCapacity(commands.count * 20)
            for command in commands {
                switch command {
                case .moveTo(let x, let y):
                    key.append("M\(x.bitPattern),\(y.bitPattern);")
                case .lineTo(let x, let y):
                    key.append("L\(x.bitPattern),\(y.bitPattern);")
                case .quadTo(let x1, let y1, let x, let y):
                    key.append("Q\(x1.bitPattern),\(y1.bitPattern),\(x.bitPattern),\(y.bitPattern);")
                case .cubicTo(let x1, let y1, let x2, let y2, let x, let y):
                    key.append(
                        "C\(x1.bitPattern),\(y1.bitPattern),\(x2.bitPattern),\(y2.bitPattern),\(x.bitPattern),\(y.bitPattern);"
                    )
                case .close:
                    key.append("Z;")
                }
            }
            return key
        }

        func medallionGrainOverlay() -> CGImage? {
            lock.lock()
            if let cached = medallionGrain {
                lock.unlock()
                return cached
            }
            lock.unlock()

            let side = 512
            guard
                let ctx = CGContext(
                    data: nil, width: side, height: side, bitsPerComponent: 8, bytesPerRow: 0,
                    space: CGColorSpaceCreateDeviceRGB(),
                    bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
                )
            else { return nil }
            ctx.translateBy(x: 0, y: CGFloat(side))
            ctx.scaleBy(x: 2, y: -2)
            var s: UInt64 = 0x517C_C1B7_2722_0A95
            for i in 0..<180 {
                s ^= s << 13
                s ^= s >> 7
                s ^= s << 17
                let x = 18.0 + CGFloat(s & 0xFFFF) / 65535.0 * 220.0
                let y = 18.0 + CGFloat((s >> 16) & 0xFFFF) / 65535.0 * 220.0
                let r = 0.55 + CGFloat((s >> 32) & 0xFF) / 255.0 * 0.95
                if (i & 1) == 0 {
                    ctx.setFillColor(red: 1.0, green: 0.973, blue: 0.933, alpha: 0.105)
                } else {
                    ctx.setFillColor(red: 0.227, green: 0.141, blue: 0.176, alpha: 0.052)
                }
                ctx.fillEllipse(in: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2))
                if i % 4 == 0 {
                    ctx.setStrokeColor(red: 0.227, green: 0.141, blue: 0.176, alpha: 0.032)
                    ctx.setLineWidth(0.95)
                    ctx.setLineCap(.round)
                    ctx.move(to: CGPoint(x: x, y: y))
                    ctx.addLine(to: CGPoint(x: x + 6.0, y: y + 1.9))
                    ctx.strokePath()
                }
            }
            ctx.setStrokeColor(red: 1.0, green: 0.992, blue: 0.973, alpha: 0.88)
            ctx.setLineWidth(3.6)
            ctx.strokeEllipse(in: CGRect(x: 26.8, y: 26.8, width: 202.4, height: 202.4))
            guard let img = ctx.makeImage() else { return nil }

            lock.lock()
            medallionGrain = img
            lock.unlock()
            return img
        }

        func cgPath(for commands: [MirrorPathCommand]) -> CGPath {
            let key = Self.pathKey(for: commands)
            lock.lock()
            if let existing = paths[key] {
                if let idx = pathOrder.firstIndex(of: key) {
                    pathOrder.remove(at: idx)
                    pathOrder.append(key)
                }
                lock.unlock()
                return existing
            }
            lock.unlock()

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
            let immutable = path.copy() ?? path

            lock.lock()
            if let existing = paths[key] {
                lock.unlock()
                return existing
            }
            if pathOrder.count >= maxPathEntries, let evict = pathOrder.first {
                pathOrder.removeFirst()
                paths.removeValue(forKey: evict)
            }
            paths[key] = immutable
            pathOrder.append(key)
            lock.unlock()
            return immutable
        }

        func rgb(for hex: String) -> (red: Double, green: Double, blue: Double)? {
            lock.lock()
            if let cached = rgbMap[hex] {
                if let idx = rgbOrder.firstIndex(of: hex) {
                    rgbOrder.remove(at: idx)
                    rgbOrder.append(hex)
                }
                lock.unlock()
                return cached
            }
            lock.unlock()

            guard let normalized = MirrorGuavaPalette.normalizeHexColor(hex) else { return nil }
            let hexDigits = normalized.dropFirst()
            guard let rgb = UInt32(hexDigits, radix: 16) else { return nil }
            let parsed = (
                red: Double((rgb >> 16) & 0xFF) / 255.0,
                green: Double((rgb >> 8) & 0xFF) / 255.0,
                blue: Double(rgb & 0xFF) / 255.0
            )

            lock.lock()
            if rgbMap[hex] == nil {
                if rgbOrder.count >= maxColorEntries, let evict = rgbOrder.first {
                    rgbOrder.removeFirst()
                    rgbMap.removeValue(forKey: evict)
                }
                rgbOrder.append(hex)
            }
            rgbMap[hex] = parsed
            lock.unlock()
            return parsed
        }
    }

    static func buildCGPath(commands: [MirrorPathCommand]) -> CGPath {
        VectorCache.shared.cgPath(for: commands)
    }

    static func medallionGrainOverlay() -> CGImage? {
        VectorCache.shared.medallionGrainOverlay()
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
        guard let rgb = VectorCache.shared.rgb(for: hex) else { return nil }
        let clampedAlpha = opacity.isFinite ? min(1.0, max(0.0, opacity)) : 0.0
        return (red: rgb.red, green: rgb.green, blue: rgb.blue, alpha: clampedAlpha)
    }

    static func parseColor(hex: String, opacity: Double = 1.0) -> Color? {
        guard let rgba = parseRGBA(hex: hex, opacity: opacity) else { return nil }
        return Color(.sRGB, red: rgba.red, green: rgba.green, blue: rgba.blue, opacity: rgba.alpha)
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

    /// Rasterizes a compiled `MirrorCompiledScene` (`portrait` or `fullBody`) into an sRGB `CGImage`.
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
        ctx.scaleBy(x: 1, y: -1)
        ctx.setAllowsAntialiasing(true)
        ctx.setShouldAntialias(true)

        let flipHorizontal = facingLeft != scene.mirrorHorizontal
        if scene.framing == .fullBody {
            let vbW = max(1.0, CGFloat(scene.viewBoxWidth))
            let vbH = max(1.0, CGFloat(scene.viewBoxHeight))
            let sc = min(CGFloat(pixelSize) / vbW, CGFloat(pixelSize) / vbH)
            ctx.translateBy(
                x: (CGFloat(pixelSize) - vbW * sc) * 0.5,
                y: (CGFloat(pixelSize) - vbH * sc) * 0.5
            )
            ctx.scaleBy(x: sc, y: sc)
            if flipHorizontal {
                ctx.translateBy(x: vbW, y: 0)
                ctx.scaleBy(x: -1, y: 1)
            }
            for layer in scene.layers where !(layer.slot == "bg_shape" && borderless) {
                drawLayerInCGContext(ctx, layer: layer, colorSpace: colorSpace)
            }
            return ctx.makeImage()
        }

        let scale = CGFloat(pixelSize) / CGFloat(MirrorPolicy.viewboxSize)
        ctx.scaleBy(x: scale, y: scale)
        let outerR = CGFloat(MirrorPolicy.outerMaskRadius)
        let cx = CGFloat(MirrorPolicy.opticalCenterX)
        let cy = CGFloat(MirrorPolicy.opticalCenterY)
        if !borderless {
            ctx.addEllipse(
                in: CGRect(x: cx - outerR, y: cy - outerR, width: outerR * 2, height: outerR * 2)
            )
            ctx.clip()
        }
        if flipHorizontal {
            ctx.translateBy(x: CGFloat(MirrorPolicy.viewboxSize), y: 0)
            ctx.scaleBy(x: -1, y: 1)
        }
        if let crop = scene.portraitCrop {
            let cropScale = CGFloat(MirrorPolicy.viewboxSize / max(1.0, crop.size))
            ctx.translateBy(
                x: cx - CGFloat(crop.centerX) * cropScale,
                y: cy - CGFloat(crop.centerY) * cropScale
            )
            ctx.scaleBy(x: cropScale, y: cropScale)
        }

        let hasMedallion = scene.layers.contains { $0.slot == "bg_shape" } && !borderless
        for layer in scene.layers where !(scene.portraitCrop != nil && layer.slot == "shadow_ground") {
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
