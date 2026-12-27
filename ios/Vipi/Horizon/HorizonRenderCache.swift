import CoreGraphics
import Foundation
import SwiftUI

/// Immutable invalidation key for the offscreen static Horizon world backdrop `CGImage`.
/// Ambient animation phase ticks are intentionally excluded so the backdrop rasterizes ONCE per
/// discrete world state change instead of on every display frame.
public struct HorizonBackdropCacheKey: Equatable, Hashable, Sendable {
    public let widthPx: Int
    public let heightPx: Int
    public let minuteBucket: Int
    public let placeIds: [String]
    public let buildingIds: [String]
    public let expandBucket: Int
    public let darkTheme: Bool
    public let aloneTimeActive: Bool
    public let panBucketPt: Int
    public let activeStudioScene: Bool
    public let activeRitualWindow: Bool
    public let hasTimezoneStops: Bool

    public init(
        widthPt: CGFloat,
        heightPt: CGFloat,
        scale: CGFloat,
        localMinuteOfDay: Int,
        placeIds: [String],
        selfBuildingId: String?,
        peerBuildingIds: [String: String],
        foregroundBuildingIds: [String],
        expandFraction: CGFloat,
        darkTheme: Bool,
        aloneTimeActive: Bool,
        panOffsetPt: CGFloat,
        activeStudioScene: Bool,
        activeRitualWindow: Bool,
        hasTimezoneStops: Bool
    ) {
        let safeScale = max(1, scale)
        self.widthPx = max(1, Int((widthPt * safeScale).rounded()))
        self.heightPx = max(1, Int((heightPt * safeScale).rounded()))
        let modMin = ((localMinuteOfDay % 1440) + 1440) % 1440
        self.minuteBucket = modMin / 2
        self.placeIds = placeIds
        var blds: [String] = []
        blds.reserveCapacity(foregroundBuildingIds.count + peerBuildingIds.count + 1)
        if let selfB = selfBuildingId, !selfB.isEmpty { blds.append("self:\(selfB)") }
        for (k, v) in peerBuildingIds.sorted(by: { $0.key < $1.key }) { blds.append("\(k):\(v)") }
        blds.append(contentsOf: foregroundBuildingIds)
        self.buildingIds = blds
        self.expandBucket = Int((min(max(expandFraction, 0), 1) * 100).rounded())
        self.darkTheme = darkTheme
        self.aloneTimeActive = aloneTimeActive
        self.panBucketPt = Int(panOffsetPt.rounded())
        self.activeStudioScene = activeStudioScene
        self.activeRitualWindow = activeRitualWindow
        self.hasTimezoneStops = hasTimezoneStops
    }
}

/// Thread-safe cache for tiled grain `CGImage` patterns and offscreen static Horizon backdrops.
/// Swift 6 strict-concurrency clean (`CGImage` is immutable & `Sendable`).
public final class HorizonRenderCache: @unchecked Sendable {
    public static let shared = HorizonRenderCache()

    private struct GrainTileKey: Hashable {
        let kind: UInt8
        let argb: UInt32
        let alphaMilli: Int
        let scaleMilli: Int
    }

    private let maxBackdropEntries = 6
    private let lock = NSLock()
    private var grainTiles: [GrainTileKey: CGImage] = [:]
    private var backdrops: [HorizonBackdropCacheKey: CGImage] = [:]
    private var backdropOrder: [HorizonBackdropCacheKey] = []
    private var backdropHits = 0
    private var backdropMisses = 0

    public var cachedGrainTileCount: Int {
        lock.lock()
        defer { lock.unlock() }
        return grainTiles.count
    }

    public var cachedBackdropCount: Int {
        lock.lock()
        defer { lock.unlock() }
        return backdrops.count
    }

    public var backdropCacheHits: Int {
        lock.lock()
        defer { lock.unlock() }
        return backdropHits
    }

    public var backdropCacheMisses: Int {
        lock.lock()
        defer { lock.unlock() }
        return backdropMisses
    }

    public func clearForTests() {
        lock.lock()
        defer { lock.unlock() }
        grainTiles.removeAll()
        backdrops.removeAll()
        backdropOrder.removeAll()
        backdropHits = 0
        backdropMisses = 0
    }

    /// Generates & caches a seamless tiled paper grain `CGImage` once per `(inkArgb, alpha)`.
    public func horizonPaperGrainTile(inkArgb: UInt32, alpha: Double, tileSize: Int = 128) -> CGImage? {
        let key = GrainTileKey(
            kind: 1, argb: inkArgb, alphaMilli: Int((alpha * 1000).rounded()), scaleMilli: tileSize
        )
        lock.lock()
        if let existing = grainTiles[key] {
            lock.unlock()
            return existing
        }
        lock.unlock()

        guard let tile = Self.renderHorizonGrainTile(inkArgb: inkArgb, alpha: alpha, side: max(64, tileSize))
        else { return nil }

        lock.lock()
        grainTiles[key] = tile
        lock.unlock()
        return tile
    }

    /// Generates & caches a seamless tiled water grain `CGImage` once per `(dark, listSurface)` —
    /// replacing the 5,100–6,300 per-frame ellipse loop in `ConversationWaterScene`.
    public func waterGrainTile(dark: Bool, listSurface: Bool) -> CGImage? {
        let argb: UInt32 = dark ? 0xF9EC_E4 : 0x3522_33
        let alpha: Double = listSurface ? 0.055 : 0.025
        let step: Int = listSurface ? 7 : 12
        let key = GrainTileKey(
            kind: 2, argb: argb, alphaMilli: Int((alpha * 1000).rounded()), scaleMilli: step
        )
        lock.lock()
        if let existing = grainTiles[key] {
            lock.unlock()
            return existing
        }
        lock.unlock()

        let cells = 13
        let side = cells * step
        let dotDiam: CGFloat = listSurface ? 0.64 : 0.44
        guard let tile = Self.renderWaterGrainTile(argb: argb, alpha: alpha, cells: cells, side: side, dotDiam: dotDiam)
        else { return nil }

        lock.lock()
        grainTiles[key] = tile
        lock.unlock()
        return tile
    }

    /// Returns a cached static Horizon backdrop `CGImage`, rasterizing offscreen only when `key` changes.
    @MainActor
    public func resolveBackdropImage(
        key: HorizonBackdropCacheKey,
        sizePt: CGSize,
        renderer: @escaping (inout GraphicsContext, CGSize) -> Void
    ) -> CGImage? {
        lock.lock()
        if let cached = backdrops[key] {
            backdropHits += 1
            if let idx = backdropOrder.firstIndex(of: key) {
                backdropOrder.remove(at: idx)
                backdropOrder.append(key)
            }
            lock.unlock()
            return cached
        }
        lock.unlock()

        let scale = max(1, CGFloat(key.widthPx) / max(1, sizePt.width))
        let rendered = Self.rasterizeSwiftUIGraphics(sizePt: sizePt, scale: scale, draw: renderer)
        guard let rendered else { return nil }

        lock.lock()
        if let existing = backdrops[key] {
            backdropHits += 1
            lock.unlock()
            return existing
        }
        backdropMisses += 1
        if backdropOrder.count >= maxBackdropEntries, let evict = backdropOrder.first {
            backdropOrder.removeFirst()
            backdrops.removeValue(forKey: evict)
        }
        backdrops[key] = rendered
        backdropOrder.append(key)
        lock.unlock()
        return rendered
    }

    @MainActor
    private static func rasterizeSwiftUIGraphics(
        sizePt: CGSize,
        scale: CGFloat,
        draw: @escaping (inout GraphicsContext, CGSize) -> Void
    ) -> CGImage? {
        guard sizePt.width > 1, sizePt.height > 1 else { return nil }
        let safeScale = min(max(scale, 1), 3)
        let renderer = ImageRenderer(
            content: Canvas { context, size in
                draw(&context, size)
            }
            .frame(width: sizePt.width, height: sizePt.height)
        )
        renderer.scale = safeScale
        renderer.isOpaque = false
        return renderer.cgImage
    }

    private static func renderHorizonGrainTile(inkArgb: UInt32, alpha: Double, side: Int) -> CGImage? {
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        guard
            let ctx = CGContext(
                data: nil, width: side, height: side, bitsPerComponent: 8, bytesPerRow: 0,
                space: colorSpace, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            )
        else { return nil }
        let r = CGFloat((inkArgb >> 16) & 0xFF) / 255.0
        let g = CGFloat((inkArgb >> 8) & 0xFF) / 255.0
        let b = CGFloat(inkArgb & 0xFF) / 255.0
        ctx.setFillColor(red: r, green: g, blue: b, alpha: CGFloat(alpha))
        let step: CGFloat = 19
        let cols = max(1, Int(ceil(CGFloat(side) / step)))
        let rows = max(1, Int(ceil(CGFloat(side) / step)))
        for row in 0..<rows {
            for col in 0..<cols {
                let hash = ((row * 31 + col * 17) % 13 + 13) % 13
                let jitter = CGFloat(hash) / 13.0
                let x = (CGFloat(col) + jitter) * step
                let y = (CGFloat(row) + (1 - jitter)) * step
                ctx.fillEllipse(in: CGRect(x: x, y: y, width: 1.15, height: 1.15))
            }
        }
        return ctx.makeImage()
    }

    private static func renderWaterGrainTile(
        argb: UInt32,
        alpha: Double,
        cells: Int,
        side: Int,
        dotDiam: CGFloat
    ) -> CGImage? {
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        guard
            let ctx = CGContext(
                data: nil, width: side, height: side, bitsPerComponent: 8, bytesPerRow: 0,
                space: colorSpace, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            )
        else { return nil }
        let r = CGFloat((argb >> 16) & 0xFF) / 255.0
        let g = CGFloat((argb >> 8) & 0xFF) / 255.0
        let b = CGFloat(argb & 0xFF) / 255.0
        ctx.setFillColor(red: r, green: g, blue: b, alpha: CGFloat(alpha))
        let cell = CGFloat(side) / CGFloat(cells)
        for row in -1...cells {
            for col in -1...cells {
                let hash = ((row * 31 + col * 17) % cells + cells) % cells
                let jitter = CGFloat(hash) / CGFloat(cells)
                let x = (CGFloat(col) + jitter) * cell
                let y = (CGFloat(row) + (1 - jitter)) * cell
                ctx.fillEllipse(in: CGRect(x: x, y: y, width: dotDiam, height: dotDiam))
            }
        }
        return ctx.makeImage()
    }
}
