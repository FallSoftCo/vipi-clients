import CoreGraphics
import SwiftUI
import VipiCore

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
        in context: inout GraphicsContext
    ) {
        let vbW = max(1, CGFloat(building.viewBoxW))
        let scale = targetWidth / vbW
        let groundY = CGFloat(HorizonBuildingPackCodec.buildingsPackV1.groundY)
        let alphaScale = min(max(opacity, 0), 1)
        guard alphaScale > 0.005 else { return }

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

    nonisolated private static func drawPrimitive(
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
        guard g.stops.count >= 2 else { return nil }
        let sorted = g.stops.sorted { $0.offset < $1.offset }
        var stops: [Gradient.Stop] = []
        stops.reserveCapacity(sorted.count)
        for st in sorted {
            let sa = Double(min(max(CGFloat(st.alpha) * alphaScale, 0), 1))
            guard let col = parseHex(st.hex, alpha: sa) else { return nil }
            stops.append(.init(color: col, location: CGFloat(min(max(st.offset, 0), 1))))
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
        let trimmed = hex.trimmingCharacters(in: .whitespacesAndNewlines)
        let s = trimmed.hasPrefix("#") ? String(trimmed.dropFirst()) : trimmed
        guard s.count == 6, let rgb = Int(s, radix: 16) else { return nil }
        let r = Double((rgb >> 16) & 0xFF) / 255.0
        let g = Double((rgb >> 8) & 0xFF) / 255.0
        let b = Double(rgb & 0xFF) / 255.0
        return Color(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }

    nonisolated static func parseSvgPath(_ d: String) -> Path {
        var cursor = SvgPathCursor(tokens: tokenizeSvgPath(d))
        cursor.run()
        return cursor.path
    }

    private struct SvgPathCursor {
        let tokens: [String]
        var path = Path()
        var i = 0
        var cmd: Character = " "
        var cx: CGFloat = 0
        var cy: CGFloat = 0
        var sx: CGFloat = 0
        var sy: CGFloat = 0

        nonisolated mutating func next() -> CGFloat? {
            guard i < tokens.count, let v = Double(tokens[i]) else { return nil }
            i += 1
            return CGFloat(v)
        }

        nonisolated mutating func run() {
            while i < tokens.count {
                let tok = tokens[i]
                if tok.count == 1, let ch = tok.first, ch.isLetter {
                    cmd = ch
                    i += 1
                }
                let rel = cmd.isLowercase
                let ok: Bool
                switch cmd.uppercased() {
                case "M": ok = stepMove(rel: rel)
                case "L": ok = stepLine(rel: rel)
                case "H": ok = stepHoriz(rel: rel)
                case "V": ok = stepVert(rel: rel)
                case "Q": ok = stepQuad(rel: rel)
                case "C": ok = stepCubic(rel: rel)
                case "Z": ok = stepClose()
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
            cmd = rel ? "l" : "L"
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

    nonisolated private static func tokenizeSvgPath(_ d: String) -> [String] {
        var tokens: [String] = []
        var cur = ""
        for ch in d {
            if ch.isLetter && ch != "e" && ch != "E" {
                if !cur.isEmpty {
                    tokens.append(cur)
                    cur = ""
                }
                tokens.append(String(ch))
            } else if ch == " " || ch == "," || ch == "\n" || ch == "\t" {
                if !cur.isEmpty {
                    tokens.append(cur)
                    cur = ""
                }
            } else if ch == "-" && !cur.isEmpty && cur.last != "e" && cur.last != "E" {
                tokens.append(cur)
                cur = "-"
            } else {
                cur.append(ch)
            }
        }
        if !cur.isEmpty { tokens.append(cur) }
        return tokens
    }
}
