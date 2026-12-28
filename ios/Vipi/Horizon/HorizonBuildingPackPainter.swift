import CoreGraphics
import Foundation
import SwiftUI
import VipiCore

/// Thread-safe bounded cache for Horizon v4.0/v5.1 parsed `CGPath` geometry, sRGB colors,
/// and sorted gradient stops — eliminating per-frame SVG tokenization & hex parsing inside `Canvas`.
final class HorizonPackRenderCache: @unchecked Sendable {
    static let shared = HorizonPackRenderCache()

    struct ParsedRGB: Sendable {
        let r: Double
        let g: Double
        let b: Double
    }

    struct ParsedGradientStop: Sendable {
        let rgb: ParsedRGB
        let alpha: Double
        let location: CGFloat
    }

    struct BuildingSpriteKey: Hashable, Sendable {
        let buildingId: String
        let widthBucketPx: Int
        let glowBucket: Int
        let alphaBucket: Int
    }

    struct CachedBuildingSprite: Sendable {
        let image: CGImage
        let widthPx: Int
        let heightPx: Int
        let bucketW: Int
        let groundOffsetPx: CGFloat
    }

    private let maxPathEntries = 1024
    private let maxColorEntries = 512
    private let maxGradientEntries = 512
    private let maxBuildingSpriteEntries = 32

    private let lock = NSLock()
    private var pathCache: [String: CGPath] = [:]
    private var pathOrder: [String] = []
    private var rgbCache: [String: ParsedRGB] = [:]
    private var rgbOrder: [String] = []
    private var gradientCache: [String: [ParsedGradientStop]] = [:]
    private var gradientOrder: [String] = []
    private var buildingSpriteCache: [BuildingSpriteKey: CachedBuildingSprite] = [:]
    private var buildingSpriteOrder: [BuildingSpriteKey] = []
    private var hits: Int = 0
    private var misses: Int = 0
    private var spriteHits: Int = 0
    private var spriteMisses: Int = 0

    var cachedPathCount: Int {
        lock.lock()
        defer { lock.unlock() }
        return pathCache.count
    }

    var pathCacheHits: Int {
        lock.lock()
        defer { lock.unlock() }
        return hits
    }

    var pathCacheMisses: Int {
        lock.lock()
        defer { lock.unlock() }
        return misses
    }

    var cachedBuildingSpriteCount: Int {
        lock.lock()
        defer { lock.unlock() }
        return buildingSpriteCache.count
    }

    var buildingSpriteCacheHits: Int {
        lock.lock()
        defer { lock.unlock() }
        return spriteHits
    }

    var buildingSpriteCacheMisses: Int {
        lock.lock()
        defer { lock.unlock() }
        return spriteMisses
    }

    func clearForTests() {
        lock.lock()
        defer { lock.unlock() }
        pathCache.removeAll()
        pathOrder.removeAll()
        rgbCache.removeAll()
        rgbOrder.removeAll()
        gradientCache.removeAll()
        gradientOrder.removeAll()
        buildingSpriteCache.removeAll()
        buildingSpriteOrder.removeAll()
        hits = 0
        misses = 0
        spriteHits = 0
        spriteMisses = 0
    }

    func resolveBuildingSprite(
        building: HorizonPackBuilding,
        targetWidthPx: CGFloat,
        nightGlow: CGFloat,
        opacity: CGFloat
    ) -> CachedBuildingSprite? {
        guard targetWidthPx.isFinite, targetWidthPx > 1 else { return nil }
        let vbW = max(1, CGFloat(building.viewBoxW))
        let vbH = max(1, CGFloat(building.viewBoxH))
        let rawW = min(max(Int(ceil(targetWidthPx)), 16), 512)
        let bucketW = ((rawW + 1) / 2) * 2
        let safeGlow = nightGlow.isFinite ? min(max(nightGlow, 0), 1) : 0
        let safeAlpha = opacity.isFinite ? min(max(opacity, 0), 1) : 1
        let glowBucket = Int((safeGlow * 20).rounded())
        let alphaBucket = Int((safeAlpha * 20).rounded())
        guard alphaBucket >= 1 else { return nil }
        let key = BuildingSpriteKey(
            buildingId: building.id,
            widthBucketPx: bucketW,
            glowBucket: glowBucket,
            alphaBucket: alphaBucket
        )
        lock.lock()
        if let cached = buildingSpriteCache[key] {
            spriteHits += 1
            if let idx = buildingSpriteOrder.firstIndex(of: key) {
                buildingSpriteOrder.remove(at: idx)
                buildingSpriteOrder.append(key)
            }
            lock.unlock()
            return cached
        }
        lock.unlock()

        let scale = CGFloat(bucketW) / vbW
        let groundY = CGFloat(HorizonBuildingPackCodec.buildingsPackV1.groundY)
        let pad = max(2, Int(ceil(8 * scale)))
        let spriteW = bucketW + pad * 2
        let spriteH = Int(ceil(vbH * scale)) + pad * 2
        guard spriteW >= 16, spriteH >= 16, spriteW <= 544, spriteH <= 512 else { return nil }
        let baselineInSprite = CGFloat(pad) + groundY * scale
        let effectiveGlow = CGFloat(glowBucket) / 20.0
        let effectiveAlpha = CGFloat(alphaBucket) / 20.0
        guard
            let image = HorizonBuildingPackPainter.renderBuildingSpriteCGImage(
                building: building,
                spriteW: spriteW,
                spriteH: spriteH,
                bucketW: bucketW,
                baselineInSprite: baselineInSprite,
                nightGlow: effectiveGlow,
                opacity: effectiveAlpha
            )
        else { return nil }
        let entry = CachedBuildingSprite(
            image: image,
            widthPx: spriteW,
            heightPx: spriteH,
            bucketW: bucketW,
            groundOffsetPx: baselineInSprite
        )
        lock.lock()
        if let existing = buildingSpriteCache[key] {
            spriteHits += 1
            if let idx = buildingSpriteOrder.firstIndex(of: key) {
                buildingSpriteOrder.remove(at: idx)
                buildingSpriteOrder.append(key)
            }
            lock.unlock()
            return existing
        }
        spriteMisses += 1
        if buildingSpriteOrder.count >= maxBuildingSpriteEntries, let evict = buildingSpriteOrder.first {
            buildingSpriteOrder.removeFirst()
            buildingSpriteCache.removeValue(forKey: evict)
        }
        buildingSpriteCache[key] = entry
        buildingSpriteOrder.append(key)
        lock.unlock()
        return entry
    }

    func cgPath(for d: String) -> CGPath {
        lock.lock()
        if let cached = pathCache[d] {
            hits += 1
            if let idx = pathOrder.firstIndex(of: d) {
                pathOrder.remove(at: idx)
                pathOrder.append(d)
            }
            lock.unlock()
            return cached
        }
        lock.unlock()

        let built = HorizonBuildingPackPainter.parseSvgCGPathUncached(d)

        lock.lock()
        if let existing = pathCache[d] {
            hits += 1
            lock.unlock()
            return existing
        }
        misses += 1
        if pathOrder.count >= maxPathEntries, let evict = pathOrder.first {
            pathOrder.removeFirst()
            pathCache.removeValue(forKey: evict)
        }
        pathCache[d] = built
        pathOrder.append(d)
        lock.unlock()
        return built
    }

    func rgb(for hex: String) -> ParsedRGB? {
        lock.lock()
        if let cached = rgbCache[hex] {
            if let idx = rgbOrder.firstIndex(of: hex) {
                rgbOrder.remove(at: idx)
                rgbOrder.append(hex)
            }
            lock.unlock()
            return cached
        }
        lock.unlock()

        let trimmed = hex.trimmingCharacters(in: .whitespacesAndNewlines)
        let s = trimmed.hasPrefix("#") ? trimmed.dropFirst() : trimmed[...]
        guard s.count == 6, let rgbVal = Int(s, radix: 16) else { return nil }
        let parsed = ParsedRGB(
            r: Double((rgbVal >> 16) & 0xFF) / 255.0,
            g: Double((rgbVal >> 8) & 0xFF) / 255.0,
            b: Double(rgbVal & 0xFF) / 255.0
        )

        lock.lock()
        if rgbCache[hex] == nil {
            if rgbOrder.count >= maxColorEntries, let evict = rgbOrder.first {
                rgbOrder.removeFirst()
                rgbCache.removeValue(forKey: evict)
            }
            rgbOrder.append(hex)
        }
        rgbCache[hex] = parsed
        lock.unlock()
        return parsed
    }

    func sortedStops(for g: HorizonPackGradient) -> [ParsedGradientStop]? {
        guard g.stops.count >= 2 else { return nil }
        let key = gradientKey(for: g)
        lock.lock()
        if let cached = gradientCache[key] {
            if let idx = gradientOrder.firstIndex(of: key) {
                gradientOrder.remove(at: idx)
                gradientOrder.append(key)
            }
            lock.unlock()
            return cached
        }
        lock.unlock()

        let sorted = g.stops.sorted { $0.offset < $1.offset }
        var out: [ParsedGradientStop] = []
        out.reserveCapacity(sorted.count)
        for st in sorted {
            guard let rgbVal = rgb(for: st.hex) else { return nil }
            out.append(
                ParsedGradientStop(
                    rgb: rgbVal,
                    alpha: Double(min(max(st.alpha, 0), 1)),
                    location: CGFloat(min(max(st.offset, 0), 1))
                )
            )
        }

        lock.lock()
        if gradientCache[key] == nil {
            if gradientOrder.count >= maxGradientEntries, let evict = gradientOrder.first {
                gradientOrder.removeFirst()
                gradientCache.removeValue(forKey: evict)
            }
            gradientOrder.append(key)
        }
        gradientCache[key] = out
        lock.unlock()
        return out
    }

    private func gradientKey(for g: HorizonPackGradient) -> String {
        var k = g.isRadial ? "R|" : "L|"
        k.reserveCapacity(16 + g.stops.count * 16)
        for st in g.stops {
            k.append(st.hex)
            k.append(":")
            k.append(String(Int((st.offset * 1000).rounded())))
            k.append(":")
            k.append(String(Int((st.alpha * 1000).rounded())))
            k.append(";")
        }
        return k
    }
}

/// Pure SwiftUI `GraphicsContext` painter for data-driven Horizon v4.0 lineless gouache buildings
/// (`buildings-pack-v1.json.gz`). All helpers are `nonisolated static func` for strict Swift 6
/// `Canvas` concurrency compliance.
enum HorizonBuildingPackPainter {
    nonisolated static func draw(
        _ building: HorizonPackBuilding,
        centerX: CGFloat,
        baselineY: CGFloat,
        targetWidth: CGFloat,
        nightGlow: CGFloat = 0,
        opacity: CGFloat = 1,
        renderScale: CGFloat = 2.0,
        in context: inout GraphicsContext
    ) {
        guard targetWidth.isFinite, targetWidth > 0 else { return }
        let alphaScale = min(max(opacity, 0), 1)
        guard alphaScale > 0.005 else { return }
        let safeScale = renderScale.isFinite ? min(max(renderScale, 1), 3) : 2
        let targetWidthPx = targetWidth * safeScale
        if targetWidthPx <= 512,
            let sprite = HorizonPackRenderCache.shared.resolveBuildingSprite(
                building: building,
                targetWidthPx: targetWidthPx,
                nightGlow: nightGlow,
                opacity: alphaScale
            )
        {
            let drawScale = targetWidth / CGFloat(sprite.bucketW)
            let dstW = CGFloat(sprite.widthPx) * drawScale
            let dstH = CGFloat(sprite.heightPx) * drawScale
            let dstX = centerX - dstW * 0.5
            let dstY = baselineY - sprite.groundOffsetPx * drawScale
            context.draw(
                Image(decorative: sprite.image, scale: 1.0),
                in: CGRect(x: dstX, y: dstY, width: dstW, height: dstH)
            )
            return
        }
        drawDirect(
            building,
            centerX: centerX,
            baselineY: baselineY,
            targetWidth: targetWidth,
            nightGlow: nightGlow,
            opacity: alphaScale,
            in: &context
        )
    }

    nonisolated static func drawDirect(
        _ building: HorizonPackBuilding,
        centerX: CGFloat,
        baselineY: CGFloat,
        targetWidth: CGFloat,
        nightGlow: CGFloat,
        opacity: CGFloat,
        in context: inout GraphicsContext
    ) {
        let vbW = max(1, CGFloat(building.viewBoxW))
        let scale = targetWidth / vbW
        let groundY = CGFloat(HorizonBuildingPackCodec.buildingsPackV1.groundY)
        let alphaScale = min(max(opacity, 0), 1)

        var ctx = context
        ctx.translateBy(x: centerX - (vbW * scale) * 0.5, y: baselineY - groundY * scale)
        ctx.scaleBy(x: scale, y: scale)

        for prim in building.primitives {
            drawPrimitive(prim, alphaScale: alphaScale, in: &ctx)
        }
        let glow = min(max(nightGlow, 0), 1)
        if glow > 0.01 && !building.litPrimitives.isEmpty {
            let litAlpha = alphaScale * glow
            for prim in building.litPrimitives {
                drawPrimitive(prim, alphaScale: litAlpha, in: &ctx)
            }
        }
    }

    nonisolated static func renderBuildingSpriteCGImage(
        building: HorizonPackBuilding,
        spriteW: Int,
        spriteH: Int,
        bucketW: Int,
        baselineInSprite: CGFloat,
        nightGlow: CGFloat,
        opacity: CGFloat
    ) -> CGImage? {
        let colorSpace = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        guard
            let cg = CGContext(
                data: nil,
                width: spriteW,
                height: spriteH,
                bitsPerComponent: 8,
                bytesPerRow: 0,
                space: colorSpace,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            )
        else { return nil }
        let vbW = max(1, CGFloat(building.viewBoxW))
        let scale = CGFloat(bucketW) / vbW
        let groundY = CGFloat(HorizonBuildingPackCodec.buildingsPackV1.groundY)
        cg.translateBy(x: 0, y: CGFloat(spriteH))
        cg.scaleBy(x: 1, y: -1)
        cg.translateBy(
            x: CGFloat(spriteW) * 0.5 - (vbW * scale) * 0.5,
            y: baselineInSprite - groundY * scale
        )
        cg.scaleBy(x: scale, y: scale)
        for prim in building.primitives {
            drawPrimitiveCG(prim, alphaScale: opacity, colorSpace: colorSpace, in: cg)
        }
        let glow = min(max(nightGlow, 0), 1)
        if glow > 0.01 && !building.litPrimitives.isEmpty {
            let litAlpha = opacity * glow
            for prim in building.litPrimitives {
                drawPrimitiveCG(prim, alphaScale: litAlpha, colorSpace: colorSpace, in: cg)
            }
        }
        return cg.makeImage()
    }

    nonisolated private static func drawPrimitiveCG(
        _ prim: HorizonPackPrimitive,
        alphaScale: CGFloat,
        colorSpace: CGColorSpace,
        in cg: CGContext
    ) {
        let cgPath: CGPath
        let fillHex: String?
        let gradient: HorizonPackGradient?
        let rawAlpha: Float
        switch prim {
        case .rect(let x, let y, let w, let h, let rx, let f, let g, let a):
            let rect = CGRect(x: CGFloat(x), y: CGFloat(y), width: CGFloat(w), height: CGFloat(h))
            cgPath =
                rx > 0
                ? CGPath(roundedRect: rect, cornerWidth: CGFloat(rx), cornerHeight: CGFloat(rx), transform: nil)
                : CGPath(rect: rect, transform: nil)
            (fillHex, gradient, rawAlpha) = (f, g, a)
        case .ellipse(let cx, let cy, let rx, let ry, let f, let g, let a):
            let rect = CGRect(
                x: CGFloat(cx - rx), y: CGFloat(cy - ry), width: CGFloat(rx * 2), height: CGFloat(ry * 2)
            )
            cgPath = CGPath(ellipseIn: rect, transform: nil)
            (fillHex, gradient, rawAlpha) = (f, g, a)
        case .path(let d, let f, let g, let a):
            cgPath = HorizonPackRenderCache.shared.cgPath(for: d)
            (fillHex, gradient, rawAlpha) = (f, g, a)
        }
        let a = min(max(CGFloat(rawAlpha) * alphaScale, 0), 1)
        guard a > 0.004 else { return }

        if let grad = gradient,
            let cachedStops = HorizonPackRenderCache.shared.sortedStops(for: grad)
        {
            var components: [CGFloat] = []
            var locations: [CGFloat] = []
            components.reserveCapacity(cachedStops.count * 4)
            locations.reserveCapacity(cachedStops.count)
            for st in cachedStops {
                components.append(CGFloat(st.rgb.r))
                components.append(CGFloat(st.rgb.g))
                components.append(CGFloat(st.rgb.b))
                components.append(min(max(CGFloat(st.alpha) * a, 0), 1))
                locations.append(st.location)
            }
            if let cgGrad = CGGradient(
                colorSpace: colorSpace,
                colorComponents: components,
                locations: locations,
                count: cachedStops.count
            ) {
                cg.saveGState()
                cg.addPath(cgPath)
                cg.clip()
                let opts: CGGradientDrawingOptions = [
                    .drawsBeforeStartLocation, .drawsAfterEndLocation
                ]
                if grad.isRadial {
                    let center = CGPoint(x: CGFloat(grad.x0), y: CGFloat(grad.y0))
                    cg.drawRadialGradient(
                        cgGrad,
                        startCenter: center,
                        startRadius: 0,
                        endCenter: center,
                        endRadius: max(0.5, CGFloat(grad.radius)),
                        options: opts
                    )
                } else {
                    cg.drawLinearGradient(
                        cgGrad,
                        start: CGPoint(x: CGFloat(grad.x0), y: CGFloat(grad.y0)),
                        end: CGPoint(x: CGFloat(grad.x1), y: CGFloat(grad.y1)),
                        options: opts
                    )
                }
                cg.restoreGState()
                return
            }
        }
        if let hex = fillHex, let rgb = HorizonPackRenderCache.shared.rgb(for: hex) {
            cg.setFillColor(red: CGFloat(rgb.r), green: CGFloat(rgb.g), blue: CGFloat(rgb.b), alpha: a)
            cg.addPath(cgPath)
            cg.fillPath()
        }
    }

    nonisolated static func drawPrimitive(
        _ prim: HorizonPackPrimitive,
        alphaScale: CGFloat,
        in context: inout GraphicsContext
    ) {
        let path: Path
        let fillHex: String?
        let gradient: HorizonPackGradient?
        let rawAlpha: Float
        switch prim {
        case .rect(let x, let y, let w, let h, let rx, let f, let g, let a):
            let rect = CGRect(x: CGFloat(x), y: CGFloat(y), width: CGFloat(w), height: CGFloat(h))
            path = rx > 0 ? Path(roundedRect: rect, cornerRadius: CGFloat(rx)) : Path(rect)
            (fillHex, gradient, rawAlpha) = (f, g, a)
        case .ellipse(let cx, let cy, let rx, let ry, let f, let g, let a):
            let rect = CGRect(
                x: CGFloat(cx - rx), y: CGFloat(cy - ry), width: CGFloat(rx * 2), height: CGFloat(ry * 2)
            )
            path = Path(ellipseIn: rect)
            (fillHex, gradient, rawAlpha) = (f, g, a)
        case .path(let d, let f, let g, let a):
            path = parseSvgPath(d)
            (fillHex, gradient, rawAlpha) = (f, g, a)
        }
        let a = min(max(CGFloat(rawAlpha) * alphaScale, 0), 1)
        guard a > 0.004 else { return }

        if let grad = gradient, let shading = buildShading(grad, alphaScale: a) {
            context.fill(path, with: shading)
        } else if let hex = fillHex, let col = parseHex(hex, alpha: Double(a)) {
            context.fill(path, with: .color(col))
        }
    }

    nonisolated private static func buildShading(
        _ g: HorizonPackGradient,
        alphaScale: CGFloat
    ) -> GraphicsContext.Shading? {
        guard let cachedStops = HorizonPackRenderCache.shared.sortedStops(for: g) else { return nil }
        var stops: [Gradient.Stop] = []
        stops.reserveCapacity(cachedStops.count)
        let alphaFactor = Double(alphaScale)
        for st in cachedStops {
            let sa = min(max(st.alpha * alphaFactor, 0), 1)
            let col = Color(.sRGB, red: st.rgb.r, green: st.rgb.g, blue: st.rgb.b, opacity: sa)
            stops.append(.init(color: col, location: st.location))
        }
        let gradient = Gradient(stops: stops)
        if g.isRadial {
            return .radialGradient(
                gradient,
                center: CGPoint(x: CGFloat(g.x0), y: CGFloat(g.y0)),
                startRadius: 0,
                endRadius: max(0.5, CGFloat(g.radius))
            )
        }
        return .linearGradient(
            gradient,
            startPoint: CGPoint(x: CGFloat(g.x0), y: CGFloat(g.y0)),
            endPoint: CGPoint(x: CGFloat(g.x1), y: CGFloat(g.y1))
        )
    }

    nonisolated static func parseHex(_ hex: String, alpha: Double) -> Color? {
        guard let rgb = HorizonPackRenderCache.shared.rgb(for: hex) else { return nil }
        return Color(.sRGB, red: rgb.r, green: rgb.g, blue: rgb.b, opacity: alpha)
    }

    nonisolated static func parseSvgPath(_ d: String) -> Path {
        Path(HorizonPackRenderCache.shared.cgPath(for: d))
    }

    nonisolated static func parseSvgCGPathUncached(_ d: String) -> CGPath {
        var cursor = SvgPathScanner(d)
        cursor.run()
        return cursor.path.copy() ?? cursor.path
    }

    /// Zero-array-allocation UTF-8 byte scanner for SVG paths (`M`/`L`/`H`/`V`/`Q`/`C`/`Z`).
    private struct SvgPathScanner {
        private let bytes: [UInt8]
        let path = CGMutablePath()
        private var i = 0
        private var cmd: UInt8 = 0
        private var cx: CGFloat = 0
        private var cy: CGFloat = 0
        private var sx: CGFloat = 0
        private var sy: CGFloat = 0

        nonisolated init(_ s: String) {
            self.bytes = Array(s.utf8)
        }

        nonisolated private mutating func skipSeparators() {
            while i < bytes.count {
                let b = bytes[i]
                if b == 32 || b == 44 || b == 10 || b == 13 || b == 9 {
                    i += 1
                } else {
                    break
                }
            }
        }

        nonisolated private mutating func next() -> CGFloat? {
            skipSeparators()
            let count = bytes.count
            guard i < count else { return nil }
            let start = i
            var sign: Double = 1.0
            if bytes[i] == 45 {
                sign = -1.0
                i += 1
            } else if bytes[i] == 43 {
                i += 1
            }
            var intPart: Double = 0
            var hasDigit = false
            while i < count {
                let b = bytes[i]
                if b >= 48 && b <= 57 {
                    intPart = intPart * 10 + Double(b - 48)
                    hasDigit = true
                    i += 1
                } else {
                    break
                }
            }
            var fracPart: Double = 0
            var fracScale: Double = 1
            if i < count && bytes[i] == 46 {
                i += 1
                while i < count {
                    let b = bytes[i]
                    if b >= 48 && b <= 57 {
                        fracPart = fracPart * 10 + Double(b - 48)
                        fracScale *= 10
                        hasDigit = true
                        i += 1
                    } else {
                        break
                    }
                }
            }
            guard hasDigit else {
                i = start
                return nil
            }
            var val = sign * (intPart + fracPart / fracScale)
            if i < count && (bytes[i] == 101 || bytes[i] == 69) {
                let expMark = i
                i += 1
                var expSign = 1
                if i < count && bytes[i] == 45 {
                    expSign = -1
                    i += 1
                } else if i < count && bytes[i] == 43 {
                    i += 1
                }
                var expVal = 0
                var hasExp = false
                while i < count {
                    let b = bytes[i]
                    if b >= 48 && b <= 57 {
                        expVal = expVal * 10 + Int(b - 48)
                        hasExp = true
                        i += 1
                    } else {
                        break
                    }
                }
                if hasExp {
                    val *= pow(10.0, Double(expSign * expVal))
                } else {
                    i = expMark
                }
            }
            return CGFloat(val)
        }

        nonisolated mutating func run() {
            while i < bytes.count {
                skipSeparators()
                guard i < bytes.count else { break }
                let b = bytes[i]
                if (b >= 65 && b <= 90) || (b >= 97 && b <= 122) {
                    cmd = b
                    i += 1
                }
                let rel = cmd >= 97 && cmd <= 122
                let upper = rel ? (cmd - 32) : cmd
                let ok: Bool
                switch upper {
                case 77: ok = stepMove(rel: rel)  // M
                case 76: ok = stepLine(rel: rel)  // L
                case 72: ok = stepHoriz(rel: rel)  // H
                case 86: ok = stepVert(rel: rel)  // V
                case 81: ok = stepQuad(rel: rel)  // Q
                case 67: ok = stepCubic(rel: rel)  // C
                case 90: ok = stepClose()  // Z
                default:
                    i += 1
                    ok = true
                }
                if !ok { break }
            }
        }

        nonisolated private mutating func stepMove(rel: Bool) -> Bool {
            guard let dx = next(), let dy = next() else { return false }
            let x = dx + (rel ? cx : 0)
            let y = dy + (rel ? cy : 0)
            path.move(to: CGPoint(x: x, y: y))
            (cx, cy, sx, sy) = (x, y, x, y)
            cmd = rel ? 108 : 76
            return true
        }

        nonisolated private mutating func stepLine(rel: Bool) -> Bool {
            guard let dx = next(), let dy = next() else { return false }
            let x = dx + (rel ? cx : 0)
            let y = dy + (rel ? cy : 0)
            path.addLine(to: CGPoint(x: x, y: y))
            (cx, cy) = (x, y)
            return true
        }

        nonisolated private mutating func stepHoriz(rel: Bool) -> Bool {
            guard let dx = next() else { return false }
            cx = dx + (rel ? cx : 0)
            path.addLine(to: CGPoint(x: cx, y: cy))
            return true
        }

        nonisolated private mutating func stepVert(rel: Bool) -> Bool {
            guard let dy = next() else { return false }
            cy = dy + (rel ? cy : 0)
            path.addLine(to: CGPoint(x: cx, y: cy))
            return true
        }

        nonisolated private mutating func stepQuad(rel: Bool) -> Bool {
            guard let a = next(), let b = next(), let c = next(), let d = next() else { return false }
            let ox = rel ? cx : 0
            let oy = rel ? cy : 0
            path.addQuadCurve(to: CGPoint(x: c + ox, y: d + oy), control: CGPoint(x: a + ox, y: b + oy))
            (cx, cy) = (c + ox, d + oy)
            return true
        }

        nonisolated private mutating func stepCubic(rel: Bool) -> Bool {
            guard let a = next(), let b = next(), let c = next(), let d = next(), let e = next(), let f = next()
            else { return false }
            let ox = rel ? cx : 0
            let oy = rel ? cy : 0
            path.addCurve(
                to: CGPoint(x: e + ox, y: f + oy),
                control1: CGPoint(x: a + ox, y: b + oy),
                control2: CGPoint(x: c + ox, y: d + oy)
            )
            (cx, cy) = (e + ox, f + oy)
            return true
        }

        nonisolated private mutating func stepClose() -> Bool {
            path.closeSubpath()
            (cx, cy) = (sx, sy)
            return true
        }
    }
}
