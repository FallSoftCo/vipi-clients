import XCTest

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
            localMinuteOfDay: 541,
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
            localMinuteOfDay: 542,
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

    func testAnimationPolicyUsesNativeRefreshWhenInteractingAndSmooth30FpsWhenExpanded() {
        XCTAssertNil(LivingHorizonAnimationPolicy.timelineIntervalSeconds(isInteracting: true))
        let passive = LivingHorizonAnimationPolicy.timelineIntervalSeconds(isInteracting: false)
        XCTAssertNotNil(passive)
        XCTAssertLessThanOrEqual(passive ?? 1.0, 1.0 / 30.0 + 0.0001)

        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: false, reduceMotion: false, isInteracting: true, expandFraction: 1.0))
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true, reduceMotion: true, isInteracting: true, expandFraction: 1.0))
        XCTAssertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true, reduceMotion: false, isInteracting: false, expandFraction: 0.0))
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true, reduceMotion: false, isInteracting: true, expandFraction: 0.0))
        XCTAssertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientTimeline(
                scenePhaseActive: true, reduceMotion: false, isInteracting: false, expandFraction: 0.6))
    }
}
