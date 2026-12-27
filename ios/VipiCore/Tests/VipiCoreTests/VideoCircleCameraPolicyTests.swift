import XCTest
@testable import VipiCore

final class VideoCircleCameraPolicyTests: XCTestCase {
    func testCameraPolicyGatesOnExpressVideoCircleAuthorizedForegroundAndCallIdle() {
        let idle = VideoCircleCameraPolicy.evaluate(
            swipePhase: .idle,
            permission: .authorized,
            isAppForeground: true,
            hasActiveSurfaceOrSession: true
        )
        XCTAssertFalse(idle.shouldRunSession)
        XCTAssertEqual(idle.selectedLens, .none)
        XCTAssertFalse(idle.showLivePreviewLayer)
        XCTAssertTrue(idle.showFallbackGlyph)

        let ptt = VideoCircleCameraPolicy.evaluate(
            swipePhase: .expressWalkiePtt,
            permission: .authorized,
            isAppForeground: true,
            hasActiveSurfaceOrSession: true
        )
        XCTAssertFalse(ptt.shouldRunSession)
        XCTAssertTrue(ptt.showFallbackGlyph)

        let liveFront = VideoCircleCameraPolicy.evaluate(
            swipePhase: .expressVideoCircle,
            permission: .authorized,
            isAppForeground: true,
            hasFrontCamera: true,
            hasBackCamera: true,
            hasActiveSurfaceOrSession: true
        )
        XCTAssertTrue(liveFront.shouldRunSession)
        XCTAssertEqual(liveFront.selectedLens, .front)
        XCTAssertTrue(liveFront.showLivePreviewLayer)
        XCTAssertFalse(liveFront.showFallbackGlyph)

        let rearFallback = VideoCircleCameraPolicy.evaluate(
            swipePhase: .expressVideoCircle,
            permission: .authorized,
            isAppForeground: true,
            hasFrontCamera: false,
            hasBackCamera: true,
            hasActiveSurfaceOrSession: true
        )
        XCTAssertTrue(rearFallback.shouldRunSession)
        XCTAssertEqual(rearFallback.selectedLens, .back)

        for unauth: VideoCircleCameraPermissionState in [.notDetermined, .denied, .restricted] {
            let decision = VideoCircleCameraPolicy.evaluate(
                swipePhase: .expressVideoCircle,
                permission: unauth,
                isAppForeground: true,
                hasActiveSurfaceOrSession: true
            )
            XCTAssertFalse(decision.shouldRunSession)
            XCTAssertEqual(decision.selectedLens, .none)
            XCTAssertTrue(decision.showFallbackGlyph)
        }

        let cancelSlide = VideoCircleCameraPolicy.evaluate(
            swipePhase: .expressCancelZone,
            permission: .authorized,
            isAppForeground: true,
            hasActiveSurfaceOrSession: true
        )
        XCTAssertFalse(cancelSlide.shouldRunSession)

        let backgrounded = VideoCircleCameraPolicy.evaluate(
            swipePhase: .expressVideoCircle,
            permission: .authorized,
            isAppForeground: false,
            hasActiveSurfaceOrSession: true
        )
        XCTAssertFalse(backgrounded.shouldRunSession)

        let callActive = VideoCircleCameraPolicy.evaluate(
            swipePhase: .expressVideoCircle,
            permission: .authorized,
            isAppForeground: true,
            isVoiceCallActive: true,
            hasActiveSurfaceOrSession: true
        )
        XCTAssertFalse(callActive.shouldRunSession)
    }

    func testBeat3NeighborhoodPickerSurfacesShardedScenesAndSlugSearch() {
        let store = HorizonPlaceSceneStore.shared
        XCTAssertGreaterThanOrEqual(store.allPlaceIds().count, 62)
        XCTAssertTrue(
            MeRoutinePlacementResolver.hasStudioPlaceScene(
                placeId: "us/nyc/brooklyn/dumbo", sceneStore: store))
        XCTAssertTrue(
            MeRoutinePlacementResolver.hasStudioPlaceScene(placeId: "us/portland", sceneStore: store))
        XCTAssertTrue(
            MeRoutinePlacementResolver.hasStudioPlaceScene(placeId: "au/sydney", sceneStore: store))
        XCTAssertFalse(
            MeRoutinePlacementResolver.hasStudioPlaceScene(
                placeId: "zz/unmapped/nowhere", sceneStore: store))

        let initial = Set(
            MeRoutinePlacementResolver.browsePlaces(limit: 28, sceneStore: store).map(\.id))
        for expected in [
            "us/nyc/brooklyn/dumbo",
            "us/nyc/manhattan/soho",
            "us/nyc/manhattan/west_village",
            "us/nyc/queens/astoria",
            "us/portland",
            "us/la/santa_monica",
            "us/la/silver_lake",
            "us/la/venice",
            "us/miami/south_beach",
            "us/miami/wynwood",
            "us/napa_valley"
        ] {
            XCTAssertTrue(initial.contains(expected), "Expected Beat 3 picker to surface \(expected)")
        }

        let licSearch = MeRoutinePlacementResolver.browsePlaces(query: "lic", sceneStore: store)
        XCTAssertEqual(licSearch.first?.id, "us/nyc/queens/lic")

        let dumboOverride = MeRoutinePlacementResolver.parseZeroLlmChatOverride(
            rawText: "I'm in DUMBO today",
            nowMs: 1_000
        )
        XCTAssertEqual(dumboOverride?.placeIdOverride, "us/nyc/brooklyn/dumbo")

        let missingShardStore = HorizonPlaceSceneStore(
            manifest: store.manifest,
            resourceLoader: { _ in nil }
        )
        XCTAssertNil(missingShardStore.byId("us/nyc/brooklyn/dumbo"))
        XCTAssertNotNil(missingShardStore.byId("us/nyc/brooklyn/williamsburg"))
    }
}
