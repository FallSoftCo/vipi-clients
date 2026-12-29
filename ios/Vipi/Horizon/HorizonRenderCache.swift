import CoreGraphics
import Foundation
import SwiftUI
import VipiCore

/// Immutable invalidation key for the offscreen static Horizon world backdrop `CGImage`.
/// Ambient animation phase ticks are intentionally excluded so the backdrop rasterizes ONCE per
/// discrete world state change instead of on every display frame. For multi-place cyclic worlds
/// whose ring fits within `maxPanoramaStripPx` (or safe 4× downsample), the full cyclic panorama
/// strip is cached ONCE and `panBucketPt` is forced to `0` so horizontal drags translate/wrap on
/// the GPU with zero re-rasterizations. All float inputs are sanitized against `NaN`/`Infinity`
/// so `Int(...rounded())` can never trap.
public struct HorizonBackdropCacheKey: Equatable, Hashable, Sendable {
    public static let maxPanoramaStripPx: Int = 4096
    public static let maxPanoramaCircumferenceScale: CGFloat = 4.0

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
    public let isPanoramicStrip: Bool
    public let stripWidthPx: Int
    public let stripHeightPx: Int
    public let timezoneStopsSignature: String

    public static func timezoneSignature(_ stops: [HorizonTimezoneStop]) -> String {
        guard stops.count >= 2 else { return "" }
        return stops.map { stop in
            let xMilli = stop.xFrac.isFinite ? Int((stop.xFrac * 1000).rounded()) : 0
            return "\(xMilli):\(stop.utcOffsetMinutes)"
        }.joined(separator: ",")
    }

    public static func panoramaScaleX(worldCircumferencePx: CGFloat, stripWidthPx: Int) -> CGFloat {
        guard worldCircumferencePx.isFinite, worldCircumferencePx >= 1, stripWidthPx >= 1 else {
            return 1
        }
        return min(max(CGFloat(stripWidthPx) / worldCircumferencePx, 0.25), 1.0)
    }

    public static func canCachePanoramaStrip(worldCircumferencePx: CGFloat, heightPx: CGFloat) -> Bool {
        guard worldCircumferencePx.isFinite, heightPx.isFinite else { return false }
        guard worldCircumferencePx >= 1, heightPx >= 1 else { return false }
        guard heightPx <= CGFloat(maxPanoramaStripPx) else { return false }
        return worldCircumferencePx <= CGFloat(maxPanoramaStripPx) * maxPanoramaCircumferenceScale
    }

    public static func resolvePanoramaStripWidthPx(worldCircumferencePx: CGFloat, heightPx: CGFloat) -> Int {
        guard canCachePanoramaStrip(worldCircumferencePx: worldCircumferencePx, heightPx: heightPx) else {
            return 0
        }
        return min(max(Int(worldCircumferencePx.rounded()), 1), maxPanoramaStripPx)
    }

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
        hasTimezoneStops: Bool,
        worldCircumferencePt: CGFloat = 0,
        timezoneStopsSignature: String = ""
    ) {
        let safeScale = (scale.isFinite && scale > 0) ? min(max(scale, 1), 3) : 2
        let safeW = (widthPt.isFinite && widthPt > 0) ? min(widthPt, CGFloat(Self.maxPanoramaStripPx)) : 1
        let safeH = (heightPt.isFinite && heightPt > 0) ? min(heightPt, CGFloat(Self.maxPanoramaStripPx)) : 1
        let resolvedHeightPx = min(max(1, Int((safeH * safeScale).rounded())), Self.maxPanoramaStripPx)
        let isMultiPlace = activeStudioScene && placeIds.count >= 2
        let circPx: CGFloat =
            (worldCircumferencePt.isFinite && worldCircumferencePt > 0)
            ? (worldCircumferencePt * safeScale)
            : 0
        let stripW =
            isMultiPlace
            ? Self.resolvePanoramaStripWidthPx(worldCircumferencePx: circPx, heightPx: CGFloat(resolvedHeightPx))
            : 0
        let usePanorama = stripW > 0

        self.widthPx = max(1, Int((safeW * safeScale).rounded()))
        self.heightPx = resolvedHeightPx
        let modMin = ((localMinuteOfDay % 1440) + 1440) % 1440
        self.minuteBucket = modMin / 10
        self.placeIds = placeIds
        if usePanorama {
            self.buildingIds = []
        } else {
            var blds: [String] = []
            blds.reserveCapacity(foregroundBuildingIds.count + peerBuildingIds.count + 1)
            if let selfB = selfBuildingId, !selfB.isEmpty { blds.append("self:\(selfB)") }
            for (k, v) in peerBuildingIds.sorted(by: { $0.key < $1.key }) { blds.append("\(k):\(v)") }
            blds.append(contentsOf: foregroundBuildingIds)
            self.buildingIds = blds
        }
        let safeExpand = expandFraction.isFinite ? min(max(expandFraction, 0), 1) : 0
        self.expandBucket = Int((safeExpand * 4).rounded())
        self.darkTheme = darkTheme
        self.aloneTimeActive = aloneTimeActive
        if isMultiPlace && !usePanorama {
            let safePan = panOffsetPt.isFinite ? min(max(panOffsetPt, -100_000), 100_000) : 0
            self.panBucketPt = Int(safePan.rounded())
        } else {
            self.panBucketPt = 0
        }
        self.activeStudioScene = activeStudioScene
        self.activeRitualWindow = activeRitualWindow
        self.hasTimezoneStops = hasTimezoneStops
        self.isPanoramicStrip = usePanorama
        self.stripWidthPx = stripW
        self.stripHeightPx = usePanorama ? resolvedHeightPx : 0
        self.timezoneStopsSignature = timezoneStopsSignature
    }
}

/// Minimal wake token controlling the 2.8s 60/120 Hz settle window in `LivingHorizonCanvas`.
/// Deliberately excludes periodic `localMinuteOfDay` ticks and passive peer presence churn so
/// only real user interaction, floor/expand transitions, or sanctuary state restart high-Hz frames.
public struct HorizonWakeToken: Equatable, Sendable {
    public let sceneActive: Bool
    public let reduceMotion: Bool
    public let forcePauseAmbient: Bool
    public let isInteracting: Bool
    public let wakeSeq: Int
    public let aloneTimeActive: Bool
    public let expandBucket: Int

    public init(
        sceneActive: Bool,
        reduceMotion: Bool,
        forcePauseAmbient: Bool,
        isInteracting: Bool,
        wakeSeq: Int,
        aloneTimeActive: Bool,
        expandBucket: Int
    ) {
        self.sceneActive = sceneActive
        self.reduceMotion = reduceMotion
        self.forcePauseAmbient = forcePauseAmbient
        self.isInteracting = isInteracting
        self.wakeSeq = wakeSeq
        self.aloneTimeActive = aloneTimeActive
        self.expandBucket = expandBucket
    }
}

/// Immutable snapshot of a rendered static Horizon backdrop held by the view while a newer
/// cache key rasterizes asynchronously off `body` evaluation.
public struct HorizonCachedBackdropSnapshot: Sendable {
    public let key: HorizonBackdropCacheKey
    public let image: CGImage
    public let isPanoramicStrip: Bool
    public let circumferencePt: CGFloat
    public let scale: CGFloat
}

/// Thread-safe bounded LRU cache for tiled grain `CGImage` patterns, compiled Mirror promenade
/// scenes, and offscreen static Horizon backdrops.
/// Swift 6 strict-concurrency clean (`CGImage` and `MirrorCompiledScene` are immutable & `Sendable`).
public final class HorizonRenderCache: @unchecked Sendable {
    public static let shared = HorizonRenderCache()
    public static let promenadeQuantizeMs: Int64 = 100

    private struct GrainTileKey: Hashable {
        let kind: UInt8
        let argb: UInt32
        let alphaMilli: Int
        let scaleMilli: Int
    }

    private struct PromenadeSceneKey: Hashable {
        let identity: MirrorIdentityDescriptor
        let appearance: MirrorAppearance
        let isWalking: Bool
        let quantizedMs: Int64
        let reduceMotion: Bool
        let viewAngle: MirrorViewAngle

        func hash(into hasher: inout Hasher) {
            hasher.combine(identity.version)
            hasher.combine(identity.revision)
            hasher.combine(identity.mode)
            hasher.combine(identity.speciesId)
            hasher.combine(identity.parts)
            hasher.combine(identity.tints)
            hasher.combine(identity.fallbacks)
            hasher.combine(identity.phaseSeed)
            hasher.combine(appearance)
            hasher.combine(isWalking)
            hasher.combine(quantizedMs)
            hasher.combine(reduceMotion)
            hasher.combine(viewAngle)
        }
    }

    private let maxBackdropEntries = 6
    private let maxPromenadeSceneEntries = 64
    private let lock = NSLock()
    private var grainTiles: [GrainTileKey: CGImage] = [:]
    private var backdrops: [HorizonBackdropCacheKey: CGImage] = [:]
    private var backdropOrder: [HorizonBackdropCacheKey] = []
    private var promenadeScenes: [PromenadeSceneKey: MirrorCompiledScene] = [:]
    private var promenadeSceneOrder: [PromenadeSceneKey] = []
    private var backdropHits = 0
    private var backdropMisses = 0
    private var sceneHits = 0
    private var sceneMisses = 0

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

    public var cachedPromenadeSceneCount: Int {
        lock.lock()
        defer { lock.unlock() }
        return promenadeScenes.count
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

    public var sceneCacheHits: Int {
        lock.lock()
        defer { lock.unlock() }
        return sceneHits
    }

    public var sceneCacheMisses: Int {
        lock.lock()
        defer { lock.unlock() }
        return sceneMisses
    }

    public func clearForTests() {
        lock.lock()
        defer { lock.unlock() }
        grainTiles.removeAll()
        backdrops.removeAll()
        backdropOrder.removeAll()
        promenadeScenes.removeAll()
        promenadeSceneOrder.removeAll()
        backdropHits = 0
        backdropMisses = 0
        sceneHits = 0
        sceneMisses = 0
    }

    /// Returns a cached compiled `MirrorCompiledScene` for Horizon promenade characters, eliminating
    /// per-frame layer graph compilation during 60/120 Hz drags.
    public func resolvePromenadeScene(
        identity: MirrorIdentityDescriptor,
        appearance: MirrorAppearance,
        isWalking: Bool,
        quantizedMs: Int64,
        reduceMotion: Bool,
        viewAngle: MirrorViewAngle
    ) -> MirrorCompiledScene {
        let key = PromenadeSceneKey(
            identity: identity,
            appearance: appearance,
            isWalking: isWalking,
            quantizedMs: quantizedMs,
            reduceMotion: reduceMotion,
            viewAngle: viewAngle
        )
        lock.lock()
        if let cached = promenadeScenes[key] {
            sceneHits += 1
            if let idx = promenadeSceneOrder.firstIndex(of: key) {
                promenadeSceneOrder.remove(at: idx)
                promenadeSceneOrder.append(key)
            }
            lock.unlock()
            return cached
        }
        lock.unlock()

        let clips =
            isWalking
            ? [
                MirrorActiveClipInstance(clipId: "idle_alive"),
                MirrorActiveClipInstance(clipId: "walking_stroll")
            ]
            : [MirrorActiveClipInstance(clipId: "idle_alive")]
        let compiled = MirrorLayerGraph.compileScene(
            identity: identity,
            catalog: MirrorV3CatalogCodec.corePackV3,
            appearance: appearance,
            activeClips: clips,
            timeMs: quantizedMs,
            reduceMotion: reduceMotion,
            framing: .fullBody,
            viewAngle: viewAngle
        )

        lock.lock()
        if let existing = promenadeScenes[key] {
            sceneHits += 1
            lock.unlock()
            return existing
        }
        sceneMisses += 1
        if promenadeSceneOrder.count >= maxPromenadeSceneEntries, let evict = promenadeSceneOrder.first {
            promenadeSceneOrder.removeFirst()
            promenadeScenes.removeValue(forKey: evict)
        }
        promenadeScenes[key] = compiled
        promenadeSceneOrder.append(key)
        lock.unlock()
        return compiled
    }

    /// Generates & caches a seamless periodic tiled paper grain `CGImage` once per `(inkArgb, alpha)`.
    public func horizonPaperGrainTile(inkArgb: UInt32, alpha: Double, tileSize: Int = 128) -> CGImage? {
        let safeAlpha = alpha.isFinite ? min(max(alpha, 0), 1) : 0
        let step = 19
        let cells = max(4, Int((CGFloat(max(64, tileSize)) / CGFloat(step)).rounded()))
        let side = cells * step
        let key = GrainTileKey(
            kind: 1, argb: inkArgb, alphaMilli: Int((safeAlpha * 1000).rounded()), scaleMilli: side
        )
        lock.lock()
        if let existing = grainTiles[key] {
            lock.unlock()
            return existing
        }
        lock.unlock()

        guard let tile = Self.renderHorizonGrainTile(inkArgb: inkArgb, alpha: safeAlpha, cells: cells, side: side)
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

    /// Synchronous cache-only lookup (never rasterizes). Returns the cached `CGImage` on hit or `nil` on miss.
    public func cachedBackdropImage(for key: HorizonBackdropCacheKey) -> CGImage? {
        lock.lock()
        defer { lock.unlock() }
        guard let cached = backdrops[key] else { return nil }
        backdropHits += 1
        if let idx = backdropOrder.firstIndex(of: key) {
            backdropOrder.remove(at: idx)
            backdropOrder.append(key)
        }
        return cached
    }

    /// Returns a cached static Horizon backdrop `CGImage`, rasterizing offscreen only when `key` changes.
    @MainActor
    public func resolveBackdropImage(
        key: HorizonBackdropCacheKey,
        sizePt: CGSize,
        postScaleOverlay: ((inout GraphicsContext, CGSize) -> Void)? = nil,
        renderer: @escaping (inout GraphicsContext, CGSize) -> Void
    ) -> CGImage? {
        guard sizePt.width.isFinite, sizePt.height.isFinite, sizePt.width > 1, sizePt.height > 1 else {
            return nil
        }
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

        let rawScale: CGFloat =
            key.isPanoramicStrip
            ? CGFloat(key.stripHeightPx) / max(1, sizePt.height)
            : CGFloat(key.widthPx) / max(1, sizePt.width)
        let scale = (rawScale.isFinite && rawScale > 0) ? min(max(rawScale, 0.5), 3) : 2
        let stripScaleX: CGFloat =
            key.isPanoramicStrip
            ? HorizonBackdropCacheKey.panoramaScaleX(
                worldCircumferencePx: sizePt.width * scale,
                stripWidthPx: key.stripWidthPx
            )
            : 1.0
        let renderSizePt: CGSize =
            key.isPanoramicStrip
            ? CGSize(
                width: max(1, sizePt.width * stripScaleX),
                height: sizePt.height
            )
            : sizePt
        let logicalSizePt = sizePt
        let rendered = Self.rasterizeSwiftUIGraphics(sizePt: renderSizePt, scale: scale) { ctx, _ in
            if stripScaleX < 0.9999 {
                var scaledCtx = ctx
                scaledCtx.scaleBy(x: stripScaleX, y: 1.0)
                renderer(&scaledCtx, logicalSizePt)
            } else {
                renderer(&ctx, logicalSizePt)
            }
            postScaleOverlay?(&ctx, renderSizePt)
        }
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
        guard sizePt.width.isFinite, sizePt.height.isFinite, sizePt.width > 1, sizePt.height > 1,
            scale.isFinite
        else { return nil }
        let safeScale = min(max(scale, 0.5), 3)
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

    private static func renderHorizonGrainTile(
        inkArgb: UInt32,
        alpha: Double,
        cells: Int,
        side: Int
    ) -> CGImage? {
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
        let cell = CGFloat(side) / CGFloat(cells)
        for row in -1...cells {
            for col in -1...cells {
                let hash = ((row * 31 + col * 17) % cells + cells) % cells
                let jitter = CGFloat(hash) / CGFloat(cells)
                let x = (CGFloat(col) + jitter) * cell
                let y = (CGFloat(row) + (1 - jitter)) * cell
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
