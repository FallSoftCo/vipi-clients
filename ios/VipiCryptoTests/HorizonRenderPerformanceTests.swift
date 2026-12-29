import QuartzCore
import SwiftUI
import XCTest
import VipiCore

@testable import Vipi

@MainActor
final class HorizonRenderPerformanceTests: XCTestCase {
    func testSvgPathCacheHitsOnRepeatCallsAndMatchesUncachedBounds() {
        let cache = HorizonPackRenderCache.shared
        cache.clearForTests()
        let d = "M0,0 L40,0 Q55,10 55,25 C55,40 35,50 20,50 H5 V10 Z"
        let first = cache.cgPath(for: d)
        XCTAssertEqual(cache.pathCacheHits, 0)
        XCTAssertEqual(cache.pathCacheMisses, 1)

        let second = cache.cgPath(for: d)
        XCTAssertEqual(cache.pathCacheHits, 1)
        XCTAssertEqual(cache.pathCacheMisses, 1)
        XCTAssertEqual(cache.cachedPathCount, 1)

        let uncached = HorizonBuildingPackPainter.parseSvgCGPathUncached(d)
        XCTAssertEqual(first.boundingBoxOfPath, uncached.boundingBoxOfPath)
        XCTAssertEqual(first.boundingBoxOfPath, second.boundingBoxOfPath)
    }

    func testTiledGrainCachesGenerateAndReuseImages() {
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let h1 = cache.horizonPaperGrainTile(inkArgb: 0x241720, alpha: 0.04)
        let h2 = cache.horizonPaperGrainTile(inkArgb: 0x241720, alpha: 0.04)
        XCTAssertNotNil(h1)
        XCTAssertTrue(h1 === h2)

        let w1 = cache.waterGrainTile(dark: false, listSurface: true)
        let w2 = cache.waterGrainTile(dark: false, listSurface: true)
        XCTAssertNotNil(w1)
        XCTAssertTrue(w1 === w2)

        let m1 = MirrorVectorGraphics.medallionGrainOverlay()
        let m2 = MirrorVectorGraphics.medallionGrainOverlay()
        XCTAssertNotNil(m1)
        XCTAssertTrue(m1 === m2)
        XCTAssertEqual(cache.cachedGrainTileCount, 2)
    }

    func testBackdropCacheKeyBucketsMinutesAndInvalidatesOnVisualChanges() {
        let base = HorizonBackdropCacheKey(
            widthPt: 375, heightPt: 156, scale: 2,
            localMinuteOfDay: 540,
            placeIds: ["us/nyc/brooklyn/williamsburg"],
            selfBuildingId: "brownstone_home",
            peerBuildingIds: ["p1": "cafe_corner"],
            foregroundBuildingIds: ["brownstone_home", "cafe_corner"],
            expandFraction: 0.0,
            darkTheme: false,
            aloneTimeActive: false,
            panOffsetPt: 0,
            activeStudioScene: true,
            activeRitualWindow: false,
            hasTimezoneStops: false
        )
        let sameBucket = HorizonBackdropCacheKey(
            widthPt: 375, heightPt: 156, scale: 2,
            localMinuteOfDay: 549,
            placeIds: ["us/nyc/brooklyn/williamsburg"],
            selfBuildingId: "brownstone_home",
            peerBuildingIds: ["p1": "cafe_corner"],
            foregroundBuildingIds: ["brownstone_home", "cafe_corner"],
            expandFraction: 0.0,
            darkTheme: false,
            aloneTimeActive: false,
            panOffsetPt: 0,
            activeStudioScene: true,
            activeRitualWindow: false,
            hasTimezoneStops: false
        )
        XCTAssertEqual(base, sameBucket)

        let differentMinute = HorizonBackdropCacheKey(
            widthPt: 375, heightPt: 156, scale: 2,
            localMinuteOfDay: 550,
            placeIds: ["us/nyc/brooklyn/williamsburg"],
            selfBuildingId: "brownstone_home",
            peerBuildingIds: ["p1": "cafe_corner"],
            foregroundBuildingIds: ["brownstone_home", "cafe_corner"],
            expandFraction: 0.0,
            darkTheme: false,
            aloneTimeActive: false,
            panOffsetPt: 0,
            activeStudioScene: true,
            activeRitualWindow: false,
            hasTimezoneStops: false
        )
        XCTAssertNotEqual(base, differentMinute)
    }

    func testBackdropCacheKeySanitizesNaNInfinityAndNonPositiveScale() {
        let key = HorizonBackdropCacheKey(
            widthPt: .nan, heightPt: .infinity, scale: 0,
            localMinuteOfDay: -30,
            placeIds: [],
            selfBuildingId: nil,
            peerBuildingIds: [:],
            foregroundBuildingIds: [],
            expandFraction: .nan,
            darkTheme: false,
            aloneTimeActive: false,
            panOffsetPt: -.infinity,
            activeStudioScene: false,
            activeRitualWindow: false,
            hasTimezoneStops: false
        )
        XCTAssertEqual(key.widthPx, 2)
        XCTAssertEqual(key.heightPx, 2)
        XCTAssertEqual(key.expandBucket, 0)
        XCTAssertEqual(key.panBucketPt, 0)
        XCTAssertGreaterThanOrEqual(key.minuteBucket, 0)
        XCTAssertLessThan(key.minuteBucket, 144)
    }

    func testHorizonPaperGrainTileIsSeamlessMultipleOfCellStep() {
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let tile = cache.horizonPaperGrainTile(inkArgb: 0x241720, alpha: 0.04, tileSize: 128)
        XCTAssertNotNil(tile)
        if let tile {
            XCTAssertEqual(tile.width % 19, 0)
            XCTAssertEqual(tile.height % 19, 0)
        }
    }

    func testPromenadeSceneCacheHitsOnRepeatCalls() {
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let ensemble = HorizonFlattenedWorldPainter.promenadeEnsemble(forSlot: 0)
        let id = MirrorIdentityDescriptor(revision: 1, speciesId: ensemble.speciesId, parts: ensemble.parts)
        let s1 = cache.resolvePromenadeScene(
            identity: id, appearance: .light, isWalking: true, quantizedMs: 0,
            reduceMotion: false, viewAngle: .threeQuarterRight
        )
        let s2 = cache.resolvePromenadeScene(
            identity: id, appearance: .light, isWalking: true, quantizedMs: 0,
            reduceMotion: false, viewAngle: .threeQuarterRight
        )
        XCTAssertEqual(s1.valid, s2.valid)
        XCTAssertEqual(cache.sceneCacheMisses, 1)
        XCTAssertEqual(cache.sceneCacheHits, 1)
        XCTAssertEqual(cache.cachedPromenadeSceneCount, 1)
    }

    func testBuildingPackPainterIgnoresNonFiniteAndNonPositiveWidths() {
        let cache = HorizonPackRenderCache.shared
        cache.clearForTests()
        guard let building = HorizonBuildingPackCodec.buildingsPackV1.buildings.first else {
            XCTFail("Expected non-empty buildings pack")
            return
        }
        for badWidth: CGFloat in [.nan, .infinity, -.infinity, 0, -16] {
            let renderer = ImageRenderer(
                content: Canvas { context, _ in
                    HorizonBuildingPackPainter.draw(
                        building,
                        centerX: 100,
                        baselineY: 100,
                        targetWidth: badWidth,
                        nightGlow: 0.5,
                        opacity: 1,
                        in: &context
                    )
                }
                .frame(width: 200, height: 200)
            )
            _ = renderer.cgImage
        }
        XCTAssertEqual(cache.cachedPathCount, 0)
        XCTAssertEqual(cache.pathCacheMisses, 0)
    }

    func testCoordinatorSyncsCompactedRiverOnResetAndScroll() throws {
        let suiteName = "co.fallsoft.vipi.test.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }
        let tempDir = FileManager.default.temporaryDirectory.appendingPathComponent(suiteName)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }
        let utc = TimeZone(secondsFromGMT: 0) ?? .current
        let meStore = MeSpaceStore(
            baseDirectory: tempDir, defaults: defaults, knownLanguage: "en", targetLanguage: "es",
            initialContacts: [], clockMs: { 1_798_200_000_000 }
        )
        let aloneStore = AloneTimeLocalStore(
            baseDirectory: tempDir, defaults: defaults, selfPeerId: "self-user",
            timeZoneProvider: { utc }, clockMs: { 1_798_200_000_000 }
        )
        let mirrorVault = MirrorLocalVault(
            vaultDirectory: tempDir.appendingPathComponent("mirror"),
            giftExportDirectory: tempDir.appendingPathComponent("gifts")
        )
        let broadcastsStore = BroadcastsLocalStore(
            baseDirectory: tempDir, defaults: defaults, selfUserId: "self-user",
            selfDisplayName: "You", timeZoneProvider: { utc }, clockMs: { 1_798_200_000_000 }
        )
        let coordinator = SpatialShellCoordinator(
            meStore: meStore, aloneTimeStore: aloneStore, mirrorVault: mirrorVault,
            broadcastsStore: broadcastsStore, initialAuthTier: .fullAccount
        )
        coordinator.onRiverScroll(scrollOffsetPt: 120, reduceMotion: true)
        XCTAssertTrue(coordinator.compactedRiver)
        coordinator.resetForSignOutOrErasure(baseDirectory: tempDir, defaults: defaults)
        XCTAssertFalse(coordinator.compactedRiver)
    }

    func testAnimationPolicyUsesNativeRefreshWhenActiveOrSettlingAndPausesWhenIdle() {
        XCTAssertGreaterThanOrEqual(LivingHorizonAnimationPolicy.settleWindowSeconds, 2.5)
        XCTAssertLessThanOrEqual(LivingHorizonAnimationPolicy.settleWindowSeconds, 3.0)
        XCTAssertNil(
            LivingHorizonAnimationPolicy.timelineIntervalSeconds(
                isInteracting: true, inSettleWindow: false))
        XCTAssertNil(
            LivingHorizonAnimationPolicy.timelineIntervalSeconds(
                isInteracting: false, inSettleWindow: true))
        let passive = LivingHorizonAnimationPolicy.timelineIntervalSeconds(
            isInteracting: false, inSettleWindow: false)
        XCTAssertNotNil(passive)
        XCTAssertLessThanOrEqual(passive ?? 1.0, 1.0 / 30.0 + 0.0001)

        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: false, reduceMotion: false, isInteracting: true, inSettleWindow: true))
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true, reduceMotion: true, isInteracting: true, inSettleWindow: true))
        // Resting completely idle after settle window pauses to 0 FPS across ALL floors.
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true, reduceMotion: false, isInteracting: false, inSettleWindow: false))
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true, reduceMotion: false, isInteracting: true, inSettleWindow: false))
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true, reduceMotion: false, isInteracting: false, inSettleWindow: true))
    }

    func testMultiCityPanoramicStripHitsCacheWithZeroMissesAcrossTenPanOffsets() {
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let places = ["us/nyc/brooklyn/williamsburg", "uk/london/soho", "jp/tokyo/shibuya"]
        let panOffsets: [CGFloat] = (0..<10).map { CGFloat($0) * 42 }
        var firstImg: CGImage?
        for (idx, panPt) in panOffsets.enumerated() {
            let key = HorizonBackdropCacheKey(
                widthPt: 375, heightPt: 260, scale: 2,
                localMinuteOfDay: 600,
                placeIds: places,
                selfBuildingId: "brownstone_home",
                peerBuildingIds: ["p1": "cafe_corner", "p2": "tea_house"],
                foregroundBuildingIds: ["brownstone_home", "cafe_corner", "tea_house"],
                expandFraction: 0.85,
                darkTheme: false,
                aloneTimeActive: false,
                panOffsetPt: panPt,
                activeStudioScene: true,
                activeRitualWindow: false,
                hasTimezoneStops: true,
                worldCircumferencePt: 900
            )
            XCTAssertTrue(key.isPanoramicStrip)
            XCTAssertEqual(key.panBucketPt, 0)
            XCTAssertLessThanOrEqual(key.stripWidthPx, HorizonBackdropCacheKey.maxPanoramaStripPx)
            XCTAssertEqual(key.buildingIds, [])
            let img = cache.resolveBackdropImage(
                key: key,
                sizePt: CGSize(width: 900, height: 260)
            ) { ctx, sz in
                ctx.fill(Path(CGRect(origin: .zero, size: sz)), with: .color(.blue))
            }
            XCTAssertNotNil(img)
            if idx == 0 {
                firstImg = img
            } else {
                XCTAssertTrue(img === firstImg, "Pan offset \(panPt) must hit cached panorama strip")
            }
        }
        XCTAssertEqual(cache.backdropCacheMisses, 1)
        XCTAssertEqual(cache.backdropCacheHits, 9)

        // Exceeding 4x maxPanoramaStripPx (16,384px) or non-finite falls back to pan-keyed viewport cache.
        let fallback = HorizonBackdropCacheKey(
            widthPt: 375, heightPt: 260, scale: 2,
            localMinuteOfDay: 600,
            placeIds: places,
            selfBuildingId: nil,
            peerBuildingIds: [:],
            foregroundBuildingIds: [],
            expandFraction: 0.85,
            darkTheme: false,
            aloneTimeActive: false,
            panOffsetPt: 135,
            activeStudioScene: true,
            activeRitualWindow: false,
            hasTimezoneStops: true,
            worldCircumferencePt: 9_000
        )
        XCTAssertFalse(fallback.isPanoramicStrip)
        XCTAssertEqual(fallback.panBucketPt, 135)
        XCTAssertFalse(HorizonBackdropCacheKey.canCachePanoramaStrip(worldCircumferencePx: .nan, heightPx: 520))
        XCTAssertEqual(
            HorizonBackdropCacheKey.resolvePanoramaStripWidthPx(worldCircumferencePx: 6_000, heightPx: 520),
            HorizonBackdropCacheKey.maxPanoramaStripPx
        )
        XCTAssertEqual(
            HorizonBackdropCacheKey.resolvePanoramaStripWidthPx(worldCircumferencePx: 14_000, heightPx: 520),
            HorizonBackdropCacheKey.maxPanoramaStripPx
        )
    }

    func testCyclicSliceFeatherAlphaMatchesAtWrapSeamAndPixelsStayContinuous() {
        let feather: CGFloat = 48
        let circ: CGFloat = 1200
        let alphaAtStart = HorizonForegroundBuildingPainter.cyclicSliceFeatherAlpha(
            x: 0, segLeft: 0, feather: feather)
        let alphaAtWrap = HorizonForegroundBuildingPainter.cyclicSliceFeatherAlpha(
            x: circ, segLeft: circ, feather: feather)
        XCTAssertEqual(alphaAtStart, 0.5, accuracy: 0.0001)
        XCTAssertEqual(alphaAtWrap, 0.5, accuracy: 0.0001)
        XCTAssertEqual(
            HorizonForegroundBuildingPainter.cyclicSliceFeatherAlpha(
                x: circ - feather, segLeft: circ, feather: feather),
            0.0, accuracy: 0.0001)
        XCTAssertEqual(
            HorizonForegroundBuildingPainter.cyclicSliceFeatherAlpha(
                x: feather, segLeft: 0, feather: feather),
            1.0, accuracy: 0.0001)

        // Real ImageRenderer pixel continuity proof across the wrapped multi-city strip seam.
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let places = ["us/nyc/brooklyn/williamsburg", "uk/london/soho", "jp/tokyo/shibuya"]
        let vp = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
            canvasWidthPt: 375, canvasHeightPt: 220, expandFraction: 0.85)
        let skyWash = HorizonSceneGeometry.resolveSkyWash(
            localMinuteOfDay: 600, darkTheme: false, aloneTimeActive: false, activeRitualWindow: false)
        let key = HorizonBackdropCacheKey(
            widthPt: 375, heightPt: 220, scale: 2, localMinuteOfDay: 600,
            placeIds: places, selfBuildingId: nil, peerBuildingIds: [:], foregroundBuildingIds: [],
            expandFraction: 0.85, darkTheme: false, aloneTimeActive: false, panOffsetPt: 0,
            activeStudioScene: true, activeRitualWindow: false, hasTimezoneStops: true,
            worldCircumferencePt: 900, timezoneStopsSignature: "0:-300,333:0,667:540"
        )
        let strip = cache.resolveBackdropImage(key: key, sizePt: CGSize(width: 900, height: 220)) { ctx, sz in
            HorizonForegroundBuildingPainter.drawCyclicMultiPlacePanorama(
                placeIds: places, viewport: vp, localMinuteOfDay: 600, expandFraction: 0.85,
                skyWash: skyWash, aloneTimeActive: false, worldCircumferencePt: 900,
                panOffsetPt: 0, isPanoramicStrip: true, in: &ctx, size: sz
            )
        }
        XCTAssertNotNil(strip)
        if let strip, let data = strip.dataProvider?.data, let ptr = CFDataGetBytePtr(data) {
            let w = strip.width
            let bpr = strip.bytesPerRow
            let bpp = max(4, strip.bitsPerPixel / 8)
            var totalDiff = 0.0
            let sampleRows = stride(from: strip.height / 4, to: (strip.height * 3) / 4, by: 4)
            var rowCount = 0
            for y in sampleRows {
                let leftOff = y * bpr
                let rightOff = y * bpr + (w - 1) * bpp
                let dr = abs(Int(ptr[leftOff]) - Int(ptr[rightOff]))
                let dg = abs(Int(ptr[leftOff + 1]) - Int(ptr[rightOff + 1]))
                let db = abs(Int(ptr[leftOff + 2]) - Int(ptr[rightOff + 2]))
                totalDiff += Double(dr + dg + db) / 3.0
                rowCount += 1
            }
            let meanDiff = totalDiff / Double(max(1, rowCount))
            XCTAssertLessThan(
                meanDiff, 18.0,
                "Expected smooth wrap seam across x=0 and x=w-1, got mean diff \(meanDiff)"
            )
        }
    }

    func testDownsampledPanoramaStripPreservesRoundAspectRatio() {
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let circPt: CGFloat = 2000
        let heightPt: CGFloat = 200
        let scale: CGFloat = 3
        let key = HorizonBackdropCacheKey(
            widthPt: 390, heightPt: heightPt, scale: scale, localMinuteOfDay: 600,
            placeIds: ["us/nyc/brooklyn/williamsburg", "jp/tokyo/shibuya"],
            selfBuildingId: nil, peerBuildingIds: [:], foregroundBuildingIds: [],
            expandFraction: 0.85, darkTheme: false, aloneTimeActive: false, panOffsetPt: 0,
            activeStudioScene: true, activeRitualWindow: false, hasTimezoneStops: false,
            worldCircumferencePt: circPt
        )
        XCTAssertTrue(key.isPanoramicStrip)
        XCTAssertEqual(key.stripWidthPx, HorizonBackdropCacheKey.maxPanoramaStripPx)
        let stripScaleX = HorizonBackdropCacheKey.panoramaScaleX(
            worldCircumferencePx: circPt * scale, stripWidthPx: key.stripWidthPx)
        XCTAssertEqual(stripScaleX * ((circPt * scale) / CGFloat(key.stripWidthPx)), 1.0, accuracy: 0.001)

        // Render a perfect 100×100 circle centered in logical space into the downsampled strip.
        let strip = cache.resolveBackdropImage(key: key, sizePt: CGSize(width: circPt, height: heightPt)) { ctx, sz in
            let rect = CGRect(x: sz.width * 0.5 - 50, y: sz.height * 0.5 - 50, width: 100, height: 100)
            ctx.fill(Path(ellipseIn: rect), with: .color(.red))
        }
        XCTAssertNotNil(strip)
        if let strip {
            XCTAssertLessThanOrEqual(strip.width, HorizonBackdropCacheKey.maxPanoramaStripPx)
            // Measure rendered ellipse aspect ratio when stretched back to circPt.
            let stretchedRenderer = ImageRenderer(
                content: Canvas { ctx, sz in
                    ctx.draw(Image(decorative: strip, scale: scale), in: CGRect(origin: .zero, size: sz))
                }
                .frame(width: circPt, height: heightPt)
            )
            stretchedRenderer.scale = 1
            if let out = stretchedRenderer.cgImage,
                let data = out.dataProvider?.data,
                let ptr = CFDataGetBytePtr(data)
            {
                let bpr = out.bytesPerRow
                let bpp = max(4, out.bitsPerPixel / 8)
                var minX = out.width, maxX = 0, minY = out.height, maxY = 0
                for y in 0..<out.height {
                    for x in 0..<out.width {
                        let a = ptr[y * bpr + x * bpp + 3]
                        if a > 128 {
                            if x < minX { minX = x }
                            if x > maxX { maxX = x }
                            if y < minY { minY = y }
                            if y > maxY { maxY = y }
                        }
                    }
                }
                let measuredW = CGFloat(maxX - minX + 1)
                let measuredH = CGFloat(maxY - minY + 1)
                let ratio = measuredW / max(1, measuredH)
                XCTAssertEqual(
                    ratio, 1.0, accuracy: 0.08,
                    "Downsampled strip must preserve 1:1 round aspect ratio, got \(ratio)"
                )
            }
        }
    }

    func testPanAxisLockCommitsHorizontalDragOnDiagonalReleaseAndRejectsVerticalStart() {
        let lock = HorizonPanAxisLock()
        // Gesture 1: starts clearly horizontal, drifts diagonally before lifting -> MUST commit!
        XCTAssertTrue(lock.lockForNewGesture(translation: CGSize(width: 24, height: 4)))
        let diagonalCommit = HorizonPanGestureState.commitDelta(
            lockedHorizontal: lock.consume(),
            translation: CGSize(width: 120, height: 110)
        )
        XCTAssertEqual(diagonalCommit, -120, accuracy: 0.001)

        // Gesture 2: starts vertical, drifts diagonally -> MUST NOT jump!
        XCTAssertFalse(lock.lockForNewGesture(translation: CGSize(width: 4, height: 24)))
        let verticalCommit = HorizonPanGestureState.commitDelta(
            lockedHorizontal: lock.consume(),
            translation: CGSize(width: 120, height: 80)
        )
        XCTAssertEqual(verticalCommit, 0, accuracy: 0.001)

        // Gesture 3: cancelled horizontal gesture followed by fresh vertical gesture must reset cleanly!
        XCTAssertTrue(lock.lockForNewGesture(translation: CGSize(width: -28, height: 2)))
        // Simulates cancel (no consume()), then new vertical gesture starts:
        XCTAssertFalse(lock.lockForNewGesture(translation: CGSize(width: 2, height: 28)))
        XCTAssertEqual(
            HorizonPanGestureState.commitDelta(
                lockedHorizontal: lock.consume(),
                translation: CGSize(width: 90, height: 60)
            ),
            0, accuracy: 0.001
        )
        XCTAssertNil(lock.isHorizontal)
    }

    func testDownsampledPanoramaStripPostScaleOverlayStaysUnstretched() {
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let circPt: CGFloat = 2000
        let heightPt: CGFloat = 200
        let scale: CGFloat = 3
        let key = HorizonBackdropCacheKey(
            widthPt: 390, heightPt: heightPt, scale: scale, localMinuteOfDay: 600,
            placeIds: ["us/nyc/brooklyn/williamsburg", "jp/tokyo/shibuya"],
            selfBuildingId: nil, peerBuildingIds: [:], foregroundBuildingIds: [],
            expandFraction: 0.85, darkTheme: false, aloneTimeActive: false, panOffsetPt: 0,
            activeStudioScene: true, activeRitualWindow: false, hasTimezoneStops: false,
            worldCircumferencePt: circPt
        )
        XCTAssertTrue(key.isPanoramicStrip)
        // Draw a 100×100 circle in postScaleOverlay (strip-pixel space, unscaled by stripScaleX).
        let strip = cache.resolveBackdropImage(
            key: key,
            sizePt: CGSize(width: circPt, height: heightPt),
            postScaleOverlay: { ctx, sz in
                let rect = CGRect(x: sz.width * 0.5 - 50, y: sz.height * 0.5 - 50, width: 100, height: 100)
                ctx.fill(Path(ellipseIn: rect), with: .color(.blue))
            },
            renderer: { _, _ in }
        )
        XCTAssertNotNil(strip)
        if let strip, let data = strip.dataProvider?.data, let ptr = CFDataGetBytePtr(data) {
            let bpr = strip.bytesPerRow
            let bpp = max(4, strip.bitsPerPixel / 8)
            var minX = strip.width, maxX = 0, minY = strip.height, maxY = 0
            for y in 0..<strip.height {
                for x in 0..<strip.width {
                    if ptr[y * bpr + x * bpp + 3] > 128 {
                        if x < minX { minX = x }
                        if x > maxX { maxX = x }
                        if y < minY { minY = y }
                        if y > maxY { maxY = y }
                    }
                }
            }
            let ratio = CGFloat(maxX - minX + 1) / max(1, CGFloat(maxY - minY + 1))
            XCTAssertEqual(
                ratio, 1.0, accuracy: 0.05,
                "postScaleOverlay (paper grain) must stay 1:1 unstretched in strip pixels, got \(ratio)"
            )
        }
    }

    func testPhaseHolderPausesWithoutJumpAndResumesSmoothly() {
        let holder = HorizonPhaseHolder()
        let p0 = holder.resolve(seconds: 100.0, paused: false)
        let p1 = holder.resolve(seconds: 100.9, paused: false)
        XCTAssertEqual(Double(p1 - p0), 0.25, accuracy: 0.001)

        // Pausing holds the exact current phase instead of snapping to 0.35.
        let pPaused = holder.resolve(seconds: 120.0, paused: true)
        XCTAssertEqual(pPaused, p1, accuracy: 0.0001)

        // Resuming after a long idle period continues seamlessly from the held phase.
        let pResume0 = holder.resolve(seconds: 150.0, paused: false)
        XCTAssertEqual(pResume0, p1, accuracy: 0.0001)
        let pResume1 = holder.resolve(seconds: 150.36, paused: false)
        XCTAssertEqual(Double(pResume1 - p1), 0.10, accuracy: 0.001)
    }

    func testBackdropCacheKeyInvalidatesOnTimezoneStopOffsetChange() {
        let places = ["us/nyc/brooklyn/williamsburg", "uk/london/soho"]
        let sigA = HorizonBackdropCacheKey.timezoneSignature([
            HorizonTimezoneStop(xFrac: 0, utcOffsetMinutes: -300, cityLabel: "NYC"),
            HorizonTimezoneStop(xFrac: 0.5, utcOffsetMinutes: 0, cityLabel: "London")
        ])
        let sigB = HorizonBackdropCacheKey.timezoneSignature([
            HorizonTimezoneStop(xFrac: 0, utcOffsetMinutes: -240, cityLabel: "NYC-DST"),
            HorizonTimezoneStop(xFrac: 0.5, utcOffsetMinutes: 60, cityLabel: "London-BST")
        ])
        let keyA = HorizonBackdropCacheKey(
            widthPt: 375, heightPt: 260, scale: 2, localMinuteOfDay: 600,
            placeIds: places, selfBuildingId: nil, peerBuildingIds: [:], foregroundBuildingIds: [],
            expandFraction: 0.85, darkTheme: false, aloneTimeActive: false, panOffsetPt: 0,
            activeStudioScene: true, activeRitualWindow: false, hasTimezoneStops: true,
            worldCircumferencePt: 900, timezoneStopsSignature: sigA
        )
        let keyB = HorizonBackdropCacheKey(
            widthPt: 375, heightPt: 260, scale: 2, localMinuteOfDay: 600,
            placeIds: places, selfBuildingId: nil, peerBuildingIds: [:], foregroundBuildingIds: [],
            expandFraction: 0.85, darkTheme: false, aloneTimeActive: false, panOffsetPt: 0,
            activeStudioScene: true, activeRitualWindow: false, hasTimezoneStops: true,
            worldCircumferencePt: 900, timezoneStopsSignature: sigB
        )
        XCTAssertNotEqual(keyA, keyB)
        XCTAssertEqual(HorizonBackdropCacheKey.timezoneSignature([]), "")
    }

    func testFriendNamePillClampsInsideLandscapeSafeArea() {
        let hitH: CGFloat = 84
        let centerLandscape = HorizonOverlayBounds.clampedFriendHitCenterYPt(
            groundYPt: 306,
            charHeightPt: 64,
            hitHeightPt: hitH,
            canvasHeightPt: 287,
            bottomSafeInsetPt: 0
        )
        XCTAssertGreaterThanOrEqual(centerLandscape - hitH * 0.5, 0)
        XCTAssertLessThanOrEqual(
            centerLandscape + hitH * 0.5,
            287 - HorizonOverlayBounds.friendPillBottomMarginPt + 0.001
        )

        let centerWithInset = HorizonOverlayBounds.clampedFriendHitCenterYPt(
            groundYPt: 290,
            charHeightPt: 64,
            hitHeightPt: hitH,
            canvasHeightPt: 287,
            bottomSafeInsetPt: 21
        )
        XCTAssertGreaterThanOrEqual(centerWithInset - hitH * 0.5, 0)
        XCTAssertLessThanOrEqual(
            centerWithInset + hitH * 0.5,
            287 - 21 - HorizonOverlayBounds.friendPillBottomMarginPt + 0.001
        )
    }

    func testDisplayLinkFrameIntervalsOnDevice() {
        let collector = DisplayLinkCollector(targetFrames: 24)
        let exp = expectation(description: "Collect real CADisplayLink frame intervals")
        collector.start {
            exp.fulfill()
        }
        wait(for: [exp], timeout: 3.0)
        collector.stop()

        let deltas = collector.frameDeltasMs
        XCTAssertGreaterThanOrEqual(deltas.count, 10, "Expected >= 10 real CADisplayLink frame intervals")
        let sorted = deltas.sorted()
        let p50 = sorted[sorted.count / 2]
        let p95 = sorted[min(sorted.count - 1, Int(Double(sorted.count) * 0.95))]
        NSLog("[DisplayLinkProof] frames=%d p50=%.2fms p95=%.2fms max=%.2fms", deltas.count, p50, p95, sorted.last ?? 0)
        XCTAssertLessThanOrEqual(p50, 20.0, "Expected smooth P50 frame delta <= 20ms, got \(p50)ms")
    }

    func testConversationWaterScenePausesOnListSurfaceCalmWatermarkAndRestingChats() {
        // Resting Floor 0 inbox / Archived Chats (listSurface: true) MUST pause at 0 FPS.
        XCTAssertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                presented: true, motionEnabled: true, reduceMotion: false,
                reduceTransparency: false, scenePhaseActive: true,
                listSurface: true, calmWatermark: false, animateMotion: true))
        // Onboarding calm watermark MUST pause at 0 FPS.
        XCTAssertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                presented: true, motionEnabled: true, reduceMotion: false,
                reduceTransparency: false, scenePhaseActive: true,
                listSurface: false, calmWatermark: true, animateMotion: true))
        // Default resting 1:1/group chat (animateMotion: false) MUST pause at 0 FPS.
        XCTAssertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                presented: true, motionEnabled: true, reduceMotion: false,
                reduceTransparency: false, scenePhaseActive: true,
                listSurface: false, calmWatermark: false, animateMotion: false))
        // Reduced motion / transparency / background / hidden MUST pause even with opt-in.
        XCTAssertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                presented: false, motionEnabled: true, reduceMotion: false,
                reduceTransparency: false, scenePhaseActive: true,
                listSurface: false, calmWatermark: false, animateMotion: true))
        XCTAssertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                presented: true, motionEnabled: true, reduceMotion: true,
                reduceTransparency: false, scenePhaseActive: true,
                listSurface: false, calmWatermark: false, animateMotion: true))
        XCTAssertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                presented: true, motionEnabled: true, reduceMotion: false,
                reduceTransparency: true, scenePhaseActive: true,
                listSurface: false, calmWatermark: false, animateMotion: true))
        XCTAssertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                presented: true, motionEnabled: true, reduceMotion: false,
                reduceTransparency: false, scenePhaseActive: false,
                listSurface: false, calmWatermark: false, animateMotion: true))
        // Explicit opt-in on active non-list, non-watermark surface animates at capped 30 FPS.
        XCTAssertTrue(
            ConversationWaterAnimationPolicy.shouldAnimate(
                presented: true, motionEnabled: true, reduceMotion: false,
                reduceTransparency: false, scenePhaseActive: true,
                listSurface: false, calmWatermark: false, animateMotion: true))
        XCTAssertEqual(ConversationWaterAnimationPolicy.timelineIntervalSeconds(), 1.0 / 30.0, accuracy: 0.0001)
    }

    func testConversationWaterStaticCacheHitsAndRejectsInvalidSizes() {
        let cache = ConversationWaterStaticCache.shared
        cache.clearForTests()
        let water = [Color.white, Color.gray]
        XCTAssertNil(
            cache.image(
                sizePt: CGSize(width: CGFloat.nan, height: 100), scale: 2, dark: false, deep: false,
                listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: 8.0, water: water))
        XCTAssertNil(
            cache.image(
                sizePt: CGSize(width: 0, height: 100), scale: 2, dark: false, deep: false,
                listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: 8.0, water: water))
        let img1 = cache.image(
            sizePt: CGSize(width: 120, height: 240), scale: 2, dark: false, deep: false,
            listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: 8.0, water: water)
        let img2 = cache.image(
            sizePt: CGSize(width: 120, height: 240), scale: 2, dark: false, deep: false,
            listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: 8.0, water: water)
        XCTAssertNotNil(img1)
        XCTAssertTrue(img1 === img2)
        XCTAssertEqual(cache.misses, 1)
        XCTAssertEqual(cache.hits, 1)
        XCTAssertEqual(cache.cachedCount, 1)
        // NaN/Infinity/negative timestamps sanitize to default 8.0s instead of trapping.
        let nanTs = cache.image(
            sizePt: CGSize(width: 120, height: 240), scale: 2, dark: false, deep: false,
            listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: .nan, water: water)
        let infTs = cache.image(
            sizePt: CGSize(width: 120, height: 240), scale: 2, dark: false, deep: false,
            listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: .infinity, water: water)
        let negTs = cache.image(
            sizePt: CGSize(width: 120, height: 240), scale: 2, dark: false, deep: false,
            listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: -5.0, water: water)
        XCTAssertTrue(nanTs === img1)
        XCTAssertTrue(infTs === img1)
        XCTAssertTrue(negTs === img1)
        // Identical pixel dimensions at different scales MUST NOT alias.
        let samePxScale2 = cache.image(
            sizePt: CGSize(width: 150, height: 150), scale: 2, dark: false, deep: false,
            listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: 8.0, water: water)
        let samePxScale3 = cache.image(
            sizePt: CGSize(width: 100, height: 100), scale: 3, dark: false, deep: false,
            listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: 8.0, water: water)
        XCTAssertNotNil(samePxScale2)
        XCTAssertNotNil(samePxScale3)
        XCTAssertFalse(samePxScale2 === samePxScale3)
        // Cycle boundary (91.96s vs 92.0s) shares secondsDeci=920 but MUST NOT collide.
        let endCycle0 = cache.image(
            sizePt: CGSize(width: 80, height: 80), scale: 2, dark: false, deep: false,
            listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: 91.96, water: water)
        let startCycle1 = cache.image(
            sizePt: CGSize(width: 80, height: 80), scale: 2, dark: false, deep: false,
            listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: 92.0, water: water)
        XCTAssertNotNil(endCycle0)
        XCTAssertNotNil(startCycle1)
        XCTAssertFalse(endCycle0 === startCycle1)
        // Oversized dimensions clamp rendered pixels to 4096 even at 3x scale (matching Android MAX_STATIC_LAYER_PX).
        let oversized = cache.image(
            sizePt: CGSize(width: 20_000, height: 100), scale: 3, dark: false, deep: false,
            listSurface: true, calmWatermark: false, reduceTransparency: false, seconds: 8.0, water: water)
        XCTAssertNotNil(oversized)
        XCTAssertEqual(oversized?.width, 4096)
        XCTAssertEqual(oversized?.height, 300)
        // LRU cache stays strictly bounded at maxEntries == 4.
        XCTAssertLessThanOrEqual(cache.cachedCount, 4)
    }

    func testExpandBucketQuantizesToFourCoarseStepsAcross100Frames() {
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let places = ["us/nyc/brooklyn/williamsburg", "uk/london/soho", "jp/tokyo/shibuya"]
        var buckets = Set<Int>()
        for i in 0..<100 {
            let expand = CGFloat(i) / 99.0
            let key = HorizonBackdropCacheKey(
                widthPt: 390, heightPt: 260, scale: 3,
                localMinuteOfDay: 600,
                placeIds: places,
                selfBuildingId: "brownstone_home",
                peerBuildingIds: ["p1": "cafe_corner"],
                foregroundBuildingIds: ["brownstone_home", "cafe_corner"],
                expandFraction: expand,
                darkTheme: false,
                aloneTimeActive: false,
                panOffsetPt: 0,
                activeStudioScene: true,
                activeRitualWindow: false,
                hasTimezoneStops: true,
                worldCircumferencePt: 1_200
            )
            XCTAssertTrue((0...4).contains(key.expandBucket))
            buckets.insert(key.expandBucket)
            _ = cache.resolveBackdropImage(key: key, sizePt: CGSize(width: 1_200, height: 260)) { ctx, sz in
                ctx.fill(Path(CGRect(origin: .zero, size: sz)), with: .color(.blue))
            }
        }
        XCTAssertEqual(buckets, Set(0...4))
        XCTAssertLessThanOrEqual(cache.backdropCacheMisses, 5)
        XCTAssertGreaterThanOrEqual(cache.backdropCacheHits, 95)
    }

    func testLargeFourCityWorldAt3xDpiStaysPanoramicWithZeroPanMisses() {
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let cities = [
            "us/nyc/brooklyn/williamsburg",
            "uk/london/soho",
            "jp/tokyo/shibuya",
            "fr/paris/marais"
        ]
        // 21 lots × ~172pt stride ≈ 3,612pt -> 10,836px at @3x (fits inside 4 × 4096 = 16,384px).
        let scale: CGFloat = 3.0
        let circPt: CGFloat = 21 * 172
        let peerBuildings = Dictionary(uniqueKeysWithValues: (1...20).map { ("p\($0)", "cafe_corner") })
        let scaleX = HorizonBackdropCacheKey.panoramaScaleX(
            worldCircumferencePx: circPt * scale,
            stripWidthPx: HorizonBackdropCacheKey.maxPanoramaStripPx
        )
        XCTAssertGreaterThanOrEqual(scaleX, 0.25)
        XCTAssertEqual(
            scaleX * ((circPt * scale) / CGFloat(HorizonBackdropCacheKey.maxPanoramaStripPx)),
            1.0,
            accuracy: 0.001
        )
        var firstImg: CGImage?
        for step in 0..<10 {
            let key = HorizonBackdropCacheKey(
                widthPt: 430, heightPt: 300, scale: scale,
                localMinuteOfDay: 600,
                placeIds: cities,
                selfBuildingId: "brownstone_home",
                peerBuildingIds: peerBuildings,
                foregroundBuildingIds: ["brownstone_home", "cafe_corner"],
                expandFraction: 1.0,
                darkTheme: false,
                aloneTimeActive: false,
                panOffsetPt: CGFloat(step * 180),
                activeStudioScene: true,
                activeRitualWindow: false,
                hasTimezoneStops: true,
                worldCircumferencePt: circPt
            )
            XCTAssertTrue(key.isPanoramicStrip)
            XCTAssertEqual(key.stripWidthPx, HorizonBackdropCacheKey.maxPanoramaStripPx)
            XCTAssertEqual(key.panBucketPt, 0)
            let img = cache.resolveBackdropImage(key: key, sizePt: CGSize(width: circPt, height: 300)) { ctx, sz in
                ctx.fill(Path(CGRect(origin: .zero, size: sz)), with: .color(.teal))
            }
            XCTAssertNotNil(img)
            if step == 0 {
                firstImg = img
            } else {
                XCTAssertTrue(img === firstImg)
            }
        }
        XCTAssertEqual(cache.backdropCacheMisses, 1)
        XCTAssertEqual(cache.backdropCacheHits, 9)
    }

    func testBuildingSpriteCacheHitsAndEvictsAt32Entries() {
        let cache = HorizonPackRenderCache.shared
        cache.clearForTests()
        guard let building = HorizonBuildingPackCodec.buildingsPackV1.buildings.first else {
            XCTFail("Expected non-empty buildings pack")
            return
        }
        let s1 = cache.resolveBuildingSprite(
            building: building, targetWidthPx: 120, nightGlow: 0.5, opacity: 1.0
        )
        let s2 = cache.resolveBuildingSprite(
            building: building, targetWidthPx: 120, nightGlow: 0.5, opacity: 1.0
        )
        XCTAssertNotNil(s1)
        XCTAssertTrue(s1?.image === s2?.image)
        XCTAssertEqual(cache.buildingSpriteCacheMisses, 1)
        XCTAssertEqual(cache.buildingSpriteCacheHits, 1)

        // Changing glow bucket creates a distinct cached sprite entry.
        let sNight = cache.resolveBuildingSprite(
            building: building, targetWidthPx: 120, nightGlow: 1.0, opacity: 1.0
        )
        XCTAssertNotNil(sNight)
        XCTAssertFalse(s1?.image === sNight?.image)
        XCTAssertEqual(cache.buildingSpriteCacheMisses, 2)

        // Insert > 32 distinct width buckets to verify LRU eviction bounds cache at 32.
        for i in 0..<40 {
            _ = cache.resolveBuildingSprite(
                building: building, targetWidthPx: CGFloat(40 + i * 4), nightGlow: 0.0, opacity: 1.0
            )
        }
        XCTAssertEqual(cache.cachedBuildingSpriteCount, 32)
    }

    func testPanoramaPanRejectedWhileDraggingLamp() {
        XCTAssertFalse(
            HorizonPanGestureState.shouldAcceptPan(
                enabled: true, activeStudioScene: true, isDraggingLamp: true
            )
        )
        XCTAssertFalse(
            HorizonPanGestureState.shouldAcceptPan(
                enabled: false, activeStudioScene: true, isDraggingLamp: false
            )
        )
        XCTAssertFalse(
            HorizonPanGestureState.shouldAcceptPan(
                enabled: true, activeStudioScene: false, isDraggingLamp: false
            )
        )
        XCTAssertTrue(
            HorizonPanGestureState.shouldAcceptPan(
                enabled: true, activeStudioScene: true, isDraggingLamp: false
            )
        )
    }

    func testBuildingSpriteMatchesDirectRenderingOrientationColorsAndAlpha() {
        let cache = HorizonPackRenderCache.shared
        cache.clearForTests()
        let canvasSize = CGSize(width: 180, height: 180)
        let centerX: CGFloat = 90
        let baselineY: CGFloat = 152
        let targetWidth: CGFloat = 120
        let renderScale: CGFloat = 3.0

        for buildingId in ["night_diner", "neighborhood_bakery"] {
            guard let building = HorizonBuildingPackCodec.buildingsPackV1.byId(buildingId) else {
                XCTFail("Expected building \(buildingId) in pack")
                continue
            }
            let cachedRenderer = ImageRenderer(
                content: Canvas { ctx, _ in
                    HorizonBuildingPackPainter.draw(
                        building,
                        centerX: centerX,
                        baselineY: baselineY,
                        targetWidth: targetWidth,
                        nightGlow: 0.85,
                        opacity: 0.98,
                        renderScale: renderScale,
                        in: &ctx
                    )
                }
                .frame(width: canvasSize.width, height: canvasSize.height)
            )
            cachedRenderer.scale = 1.0
            cachedRenderer.isOpaque = false

            let directRenderer = ImageRenderer(
                content: Canvas { ctx, _ in
                    HorizonBuildingPackPainter.drawDirect(
                        building,
                        centerX: centerX,
                        baselineY: baselineY,
                        targetWidth: targetWidth,
                        nightGlow: 0.85,
                        opacity: 0.98,
                        in: &ctx
                    )
                }
                .frame(width: canvasSize.width, height: canvasSize.height)
            )
            directRenderer.scale = 1.0
            directRenderer.isOpaque = false

            guard let cachedImg = cachedRenderer.cgImage, let directImg = directRenderer.cgImage
            else {
                XCTFail("Failed to rasterize \(buildingId)")
                continue
            }
            let w = cachedImg.width
            let h = cachedImg.height
            XCTAssertEqual(w, directImg.width)
            XCTAssertEqual(h, directImg.height)

            guard let cachedPx = Self.rgbaBytes(of: cachedImg),
                let directPx = Self.rgbaBytes(of: directImg)
            else {
                XCTFail("Failed to read RGBA bytes for \(buildingId)")
                continue
            }

            var uprightError: Double = 0
            var flippedError: Double = 0
            var nonZeroAlpha = 0
            for y in 0..<h {
                let fy = h - 1 - y
                for x in 0..<w {
                    let idx = (y * w + x) * 4
                    let fIdx = (fy * w + x) * 4
                    if directPx[idx + 3] > 20 || cachedPx[idx + 3] > 20 {
                        nonZeroAlpha += 1
                    }
                    for c in 0..<4 {
                        uprightError += abs(Double(cachedPx[idx + c]) - Double(directPx[idx + c]))
                        flippedError += abs(Double(cachedPx[fIdx + c]) - Double(directPx[idx + c]))
                    }
                }
            }
            let totalSamples = Double(w * h * 4)
            let uprightMAE = uprightError / totalSamples
            let flippedMAE = flippedError / totalSamples
            XCTAssertGreaterThan(nonZeroAlpha, 500, "Building \(buildingId) rendered blank")
            XCTAssertLessThan(
                uprightMAE, 4.0,
                "Expected near-identical cached vs direct pixels for \(buildingId), got MAE \(uprightMAE)"
            )
            XCTAssertGreaterThan(
                flippedMAE, uprightMAE * 4.0,
                "Sprite \(buildingId) may be upside-down (upright MAE=\(uprightMAE), flipped MAE=\(flippedMAE))"
            )
        }

        // @3x Retina scale must resolve a 360px sprite bucket (NOT hardcoded 240px @2x).
        guard let bakery = HorizonBuildingPackCodec.buildingsPackV1.byId("neighborhood_bakery") else {
            XCTFail("Expected neighborhood_bakery")
            return
        }
        let sprite3x = cache.resolveBuildingSprite(
            building: bakery, targetWidthPx: targetWidth * renderScale, nightGlow: 0.85, opacity: 0.98
        )
        XCTAssertEqual(sprite3x?.bucketW, 360)
    }

    func testBuildingSpriteCacheRejectsSubThresholdAlphaAndIsThreadSafe() {
        let cache = HorizonPackRenderCache.shared
        cache.clearForTests()
        guard let building = HorizonBuildingPackCodec.buildingsPackV1.buildings.first else {
            XCTFail("Expected non-empty buildings pack")
            return
        }
        // opacity 0.02 passes draw()'s >0.005 check but rounds alphaBucket to 0 -> must return nil
        // so draw() falls back to drawDirect instead of painting invisible pixels.
        XCTAssertNil(
            cache.resolveBuildingSprite(
                building: building, targetWidthPx: 120, nightGlow: 0.5, opacity: 0.02
            )
        )

        let buildings = Array(HorizonBuildingPackCodec.buildingsPackV1.buildings.prefix(12))
        DispatchQueue.concurrentPerform(iterations: 64) { i in
            let b = buildings[i % buildings.count]
            let w = CGFloat(64 + (i % 16) * 16)
            _ = cache.resolveBuildingSprite(
                building: b, targetWidthPx: w, nightGlow: CGFloat(i % 5) / 4.0, opacity: 0.98
            )
        }
        XCTAssertLessThanOrEqual(cache.cachedBuildingSpriteCount, 32)
    }

    func testSettleWindowPausesWhenForcePausedAndWakesOnResume() {
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldRunSettleWindow(
                scenePhaseActive: true, reduceMotion: false, forcePauseAmbient: true
            )
        )
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldRunSettleWindow(
                scenePhaseActive: true, reduceMotion: false, forcePauseAmbient: false
            )
        )
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldRunSettleWindow(
                scenePhaseActive: false, reduceMotion: false, forcePauseAmbient: false
            )
        )
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldRunSettleWindow(
                scenePhaseActive: true, reduceMotion: true, forcePauseAmbient: false
            )
        )
    }

    func testWakeTokenIgnoresMinuteTicksAndPeerPresenceChurnButWakesOnInteractionAndSanctuary() {
        let baseState = LivingHorizonUiState(
            expandFraction: 0,
            localMinuteOfDay: 540,
            aloneTimeActive: false,
            peers: [],
            placeId: "us/ny/nyc/brooklyn/williamsburg",
            peerPlaceIds: []
        )
        let baseToken = LivingHorizonAnimationPolicy.makeWakeToken(
            sceneActive: true, reduceMotion: false, forcePauseAmbient: false,
            isInteracting: false, wakeSeq: 0, state: baseState
        )

        // Passive minute tick (+10 min) and peer presence churn MUST NOT alter WakeToken.
        var passiveChurnState = baseState
        passiveChurnState.localMinuteOfDay = 550
        passiveChurnState.placeId = "jp/tokyo/shibuya"
        passiveChurnState.peerPlaceIds = ["uk/london/soho", "fr/paris/marais"]
        passiveChurnState.peers = [
            HorizonPeerPresence(peerId: "p1", displayName: "A", zone: .cafe)
        ]
        let passiveToken = LivingHorizonAnimationPolicy.makeWakeToken(
            sceneActive: true, reduceMotion: false, forcePauseAmbient: false,
            isInteracting: false, wakeSeq: 0, state: passiveChurnState
        )
        XCTAssertEqual(baseToken, passiveToken)

        // Real user interaction, expand transition, or sanctuary toggle MUST wake the settle loop.
        XCTAssertNotEqual(
            baseToken,
            LivingHorizonAnimationPolicy.makeWakeToken(
                sceneActive: true, reduceMotion: false, forcePauseAmbient: false,
                isInteracting: true, wakeSeq: 0, state: baseState
            )
        )
        XCTAssertNotEqual(
            baseToken,
            LivingHorizonAnimationPolicy.makeWakeToken(
                sceneActive: true, reduceMotion: false, forcePauseAmbient: false,
                isInteracting: false, wakeSeq: 1, state: baseState
            )
        )
        var expandedState = baseState
        expandedState.expandFraction = 0.5
        XCTAssertNotEqual(
            baseToken,
            LivingHorizonAnimationPolicy.makeWakeToken(
                sceneActive: true, reduceMotion: false, forcePauseAmbient: false,
                isInteracting: false, wakeSeq: 0, state: expandedState
            )
        )
        var sanctuaryState = baseState
        sanctuaryState.aloneTimeActive = true
        XCTAssertNotEqual(
            baseToken,
            LivingHorizonAnimationPolicy.makeWakeToken(
                sceneActive: true, reduceMotion: false, forcePauseAmbient: false,
                isInteracting: false, wakeSeq: 0, state: sanctuaryState
            )
        )
    }

    func testCachedBackdropImageReturnsNilOnMissAndHitsAfterAsyncResolve() {
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let key = HorizonBackdropCacheKey(
            widthPt: 375, heightPt: 156, scale: 2, localMinuteOfDay: 600,
            placeIds: ["us/nyc/brooklyn/williamsburg"], selfBuildingId: nil,
            peerBuildingIds: [:], foregroundBuildingIds: [], expandFraction: 0,
            darkTheme: false, aloneTimeActive: false, panOffsetPt: 0,
            activeStudioScene: true, activeRitualWindow: false, hasTimezoneStops: false
        )
        XCTAssertNil(cache.cachedBackdropImage(for: key))
        XCTAssertEqual(cache.backdropCacheMisses, 0)

        let resolved = cache.resolveBackdropImage(key: key, sizePt: CGSize(width: 375, height: 156)) { ctx, sz in
            ctx.fill(Path(CGRect(origin: .zero, size: sz)), with: .color(.blue))
        }
        XCTAssertNotNil(resolved)
        let cached = cache.cachedBackdropImage(for: key)
        XCTAssertTrue(cached === resolved)
        XCTAssertEqual(cache.backdropCacheHits, 1)
    }

    func testForegroundOverlaySkipsDoubleDrawWhenPanoramicFallbackOccurs() {
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldDrawForegroundOverlay(
                activeStudioScene: true, isMultiPlace: false, drewPanoramicBackdrop: false
            )
        )
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldDrawForegroundOverlay(
                activeStudioScene: true, isMultiPlace: true, drewPanoramicBackdrop: true
            )
        )
        // Multi-place fallback (staticBackdrop == nil) already drew foreground buildings inside drawStaticBackdrop.
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldDrawForegroundOverlay(
                activeStudioScene: true, isMultiPlace: true, drewPanoramicBackdrop: false
            )
        )
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldDrawForegroundOverlay(
                activeStudioScene: false, isMultiPlace: false, drewPanoramicBackdrop: false
            )
        )
    }

    func testGeoBiomeFallbackForwards3xRenderScaleToSpriteCache() {
        let cache = HorizonPackRenderCache.shared
        cache.clearForTests()
        guard let geo = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback("us/nyc/brooklyn/williamsburg")
        else {
            XCTFail("Expected geo biome fallback for williamsburg")
            return
        }
        let skyWash = HorizonSceneGeometry.resolveSkyWash(
            localMinuteOfDay: 600, darkTheme: false, aloneTimeActive: false, activeRitualWindow: false
        )
        let vp = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
            canvasWidthPt: 390,
            canvasHeightPt: 300,
            expandFraction: 1.0,
            viewBoxW: 960,
            viewBoxH: 480,
            sceneGroundY: 360
        )
        let renderer = ImageRenderer(
            content: Canvas { ctx, sz in
                HorizonFlattenedWorldPainter.drawGeoBiomeFallbackScene(
                    geo,
                    viewport: vp,
                    localMinuteOfDay: 600,
                    skyWash: skyWash,
                    aloneTimeActive: false,
                    renderScale: 3.0,
                    in: &ctx,
                    size: sz
                )
            }
            .frame(width: 390, height: 300)
        )
        renderer.scale = 1.0
        XCTAssertNotNil(renderer.cgImage)
        XCTAssertGreaterThan(cache.cachedBuildingSpriteCount, 0)

        // Compare misses when drawing the exact same scene at renderScale: 2.0 (must differ from @3x cache keys).
        let missesAfter3x = cache.buildingSpriteCacheMisses
        let renderer2x = ImageRenderer(
            content: Canvas { ctx, sz in
                HorizonFlattenedWorldPainter.drawGeoBiomeFallbackScene(
                    geo,
                    viewport: vp,
                    localMinuteOfDay: 600,
                    skyWash: skyWash,
                    aloneTimeActive: false,
                    renderScale: 2.0,
                    in: &ctx,
                    size: sz
                )
            }
            .frame(width: 390, height: 300)
        )
        renderer2x.scale = 1.0
        XCTAssertNotNil(renderer2x.cgImage)
        XCTAssertGreaterThan(cache.buildingSpriteCacheMisses, missesAfter3x)
    }

    func testOneToOneChatHeaderCharactersFaceEachOtherAndExpandedStrollFacesWalkDirection() {
        let selfX: Float = 96
        let peerX: Float = 284
        let canvasW: Float = 390

        // Compact 1:1 Chat Horizon header (expandFraction = 0): self (left) faces right, peer (right) faces left.
        let selfAngle = HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
            selfXPt: selfX,
            visiblePeerXs: [peerX],
            canvasWidthPt: canvasW
        )
        let peerAngle = HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
            peerXPt: peerX,
            selfXPt: selfX,
            coOccupantXs: [],
            canvasWidthPt: canvasW,
            expandFraction: 0.0,
            walkFacingRight: true,
            reduceMotion: false,
            ambientMotionActive: true
        )
        XCTAssertEqual(selfAngle, .threeQuarterRight)
        XCTAssertEqual(peerAngle, .threeQuarterLeft)

        // Expanded Living Horizon actively strolling peer faces walk direction.
        let strollingRight = HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
            peerXPt: peerX,
            selfXPt: selfX,
            coOccupantXs: [],
            canvasWidthPt: canvasW,
            expandFraction: 0.75,
            walkFacingRight: true,
            reduceMotion: false,
            ambientMotionActive: true
        )
        XCTAssertEqual(strollingRight, .threeQuarterRight)

        // Resting/settled expanded peer (ambientMotionActive = false) or reduceMotion turns back toward self.
        let settledFacingSelf = HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
            peerXPt: peerX,
            selfXPt: selfX,
            coOccupantXs: [],
            canvasWidthPt: canvasW,
            expandFraction: 0.75,
            walkFacingRight: true,
            reduceMotion: false,
            ambientMotionActive: false
        )
        XCTAssertEqual(settledFacingSelf, .threeQuarterLeft)

        // Solo self on right side faces toward canvas center (left).
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
                selfXPt: 260,
                visiblePeerXs: [],
                canvasWidthPt: canvasW
            ),
            .threeQuarterLeft
        )
    }

    func testPromenadeCharacterSpriteCacheHitsBakesPaperMarginAndEvictsOnMemoryWarning() throws {
        let cache = HorizonRenderCache.shared
        cache.clearForTests()
        let identity = MirrorIdentityDescriptor(
            revision: 1,
            speciesId: "red_fox",
            parts: ["outfit_outer": "trench_editorial", "shoes": "hiking_boots"]
        )
        let sprite1 = try XCTUnwrap(
            cache.resolvePromenadeSprite(
                identity: identity,
                appearance: .light,
                isWalking: false,
                quantizedMs: 0,
                reduceMotion: true,
                viewAngle: .threeQuarterRight,
                targetWidthPt: 48,
                targetHeightPt: 64,
                scale: 2.0
            )
        )
        XCTAssertEqual(cache.promenadeSpriteCacheMisses, 1)
        XCTAssertEqual(cache.promenadeSpriteCacheHits, 0)
        XCTAssertEqual(cache.cachedPromenadeSpriteCount, 1)
        XCTAssertGreaterThan(cache.cachedPromenadeSpriteBytes, 0)
        XCTAssertEqual(sprite1.image.width, sprite1.fgWidthPx + sprite1.padPx * 2)
        XCTAssertEqual(sprite1.image.height, sprite1.fgHeightPx + sprite1.padPx * 2)

        // Second lookup with identical key must hit cache with identical CGImage reference.
        let sprite2 = try XCTUnwrap(
            cache.resolvePromenadeSprite(
                identity: identity,
                appearance: .light,
                isWalking: false,
                quantizedMs: 0,
                reduceMotion: true,
                viewAngle: .threeQuarterRight,
                targetWidthPt: 48,
                targetHeightPt: 64,
                scale: 2.0
            )
        )
        XCTAssertTrue(sprite2.image === sprite1.image)
        XCTAssertEqual(cache.promenadeSpriteCacheHits, 1)
        XCTAssertEqual(cache.promenadeSpriteCacheMisses, 1)

        // Verify sprite has non-transparent rendered pixels AND warm ivory paper-cut rim pixels.
        let rgba = try XCTUnwrap(Self.rgbaBytes(of: sprite1.image))
        let totalPx = sprite1.image.width * sprite1.image.height
        var opaqueCount = 0
        var ivoryRimCount = 0
        for idx in 0..<totalPx {
            let r = rgba[idx * 4]
            let g = rgba[idx * 4 + 1]
            let b = rgba[idx * 4 + 2]
            let a = rgba[idx * 4 + 3]
            if a > 200 { opaqueCount += 1 }
            // Premultiplied warm ivory rim (~0.82 alpha of #FFFBF3): high R/G/B and semi-opaque alpha.
            if a >= 140 && a <= 230 && r >= 130 && g >= 125 && b >= 115 {
                ivoryRimCount += 1
            }
        }
        XCTAssertGreaterThan(opaqueCount, 400, "Promenade sprite must contain crisp rendered character pixels")
        XCTAssertGreaterThan(ivoryRimCount, 40, "Light promenade sprite must bake warm storybook paper rim")

        // Dark mode sprite uses distinct cache key and renders cleanly.
        let darkSprite = try XCTUnwrap(
            cache.resolvePromenadeSprite(
                identity: identity,
                appearance: .dark,
                isWalking: false,
                quantizedMs: 0,
                reduceMotion: true,
                viewAngle: .threeQuarterLeft,
                targetWidthPt: 48,
                targetHeightPt: 64,
                scale: 2.0
            )
        )
        XCTAssertNotEqual(ObjectIdentifier(darkSprite.image), ObjectIdentifier(sprite1.image))
        XCTAssertEqual(cache.cachedPromenadeSpriteCount, 2)

        // Memory warning and account erasure must clear cached sprites & byte accounting to zero.
        cache.handleMemoryWarning()
        XCTAssertEqual(cache.cachedPromenadeSpriteCount, 0)
        XCTAssertEqual(cache.cachedPromenadeSpriteBytes, 0)
    }

    private static func rgbaBytes(of image: CGImage) -> [UInt8]? {
        let w = image.width
        let h = image.height
        var bytes = [UInt8](repeating: 0, count: w * h * 4)
        let colorSpace = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        guard
            let ctx = CGContext(
                data: &bytes,
                width: w,
                height: h,
                bitsPerComponent: 8,
                bytesPerRow: w * 4,
                space: colorSpace,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            )
        else { return nil }
        ctx.draw(image, in: CGRect(x: 0, y: 0, width: w, height: h))
        return bytes
    }
}

@MainActor
private final class DisplayLinkCollector: NSObject {
    private let targetFrames: Int
    private var link: CADisplayLink?
    private var lastTimestamp: CFTimeInterval?
    private var completion: (() -> Void)?
    private(set) var frameDeltasMs: [Double] = []

    init(targetFrames: Int) {
        self.targetFrames = targetFrames
    }

    func start(onComplete: @escaping () -> Void) {
        self.completion = onComplete
        let dl = CADisplayLink(target: self, selector: #selector(step(_:)))
        self.link = dl
        dl.add(to: .main, forMode: .common)
    }

    func stop() {
        link?.invalidate()
        link = nil
        completion = nil
    }

    @objc private func step(_ sender: CADisplayLink) {
        let ts = sender.timestamp
        if let prev = lastTimestamp {
            frameDeltasMs.append((ts - prev) * 1000.0)
        }
        lastTimestamp = ts
        if frameDeltasMs.count >= targetFrames {
            let cb = completion
            stop()
            cb?()
        }
    }
}
