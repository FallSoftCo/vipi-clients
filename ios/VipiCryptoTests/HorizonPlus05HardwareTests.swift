import CoreGraphics
import Foundation
import SwiftUI
import VipiCore
import XCTest
@testable import Vipi

final class HorizonPlus05HardwareTests: XCTestCase {
    func testEmptyDayCalmHonestyMountsZeroStructuresAndFiltersQuietOrExpiredPeers() {
        let calm = HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(
                viewportWidthPt: 375,
                viewportHeightPt: 667,
                expandFraction: 0,
                localMinuteOfDay: 8 * 60 + 30,
                peers: []
            )
        )
        XCTAssertTrue(calm.isCalmEmptyDaySky)
        XCTAssertTrue(calm.structures.isEmpty)
        XCTAssertTrue(calm.peerOrbs.isEmpty)
        XCTAssertNil(calm.broadcastCluster)
        XCTAssertNil(calm.heldEnvelopePebble)
        XCTAssertNil(calm.wayfinderShimmer)
        XCTAssertNil(calm.wrappedParcel)
        XCTAssertEqual(calm.canvasHeightPt, 76, accuracy: 0.01)

        let quietOrExpired = [
            HorizonPeerPresence(
                peerId: "quiet-peer",
                displayName: "Mina",
                zone: .quietOffMap
            ),
            HorizonPeerPresence(
                peerId: "expired-peer",
                displayName: "Tomas",
                zone: .cafe,
                aroundUntilMs: 5_000
            )
        ]
        let filtered = HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(
                viewportWidthPt: 375,
                viewportHeightPt: 667,
                expandFraction: 1,
                localMinuteOfDay: 10 * 60,
                peers: quietOrExpired,
                nowMs: 5_000
            )
        )
        XCTAssertTrue(filtered.isCalmEmptyDaySky)
        XCTAssertTrue(filtered.structures.isEmpty)
        XCTAssertTrue(filtered.peerOrbs.isEmpty)
    }

    func testOccupiedOnlySilhouettesScaleOrbsTo96x96AndBuildDistinctCGPaths() {
        let peers = [
            HorizonPeerPresence(
                peerId: "maya",
                displayName: "Maya Lin",
                zone: .cafe,
                isWalkieReady: true,
                hasActiveChatter: true,
                avatarSlot: 1
            ),
            HorizonPeerPresence(
                peerId: "kenji",
                displayName: "Kenji Sato",
                zone: .cafe,
                avatarSlot: 2
            ),
            HorizonPeerPresence(
                peerId: "sofia",
                displayName: "Sofia Alvarez",
                zone: .park,
                isWalkieReady: true,
                avatarSlot: 3
            )
        ]

        let fullFill = HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(
                viewportWidthPt: 390,
                viewportHeightPt: 700,
                expandFraction: 1,
                localMinuteOfDay: 17 * 60 + 30,
                peers: peers
            )
        )
        XCTAssertFalse(fullFill.isCalmEmptyDaySky)
        XCTAssertEqual(fullFill.canvasHeightPt, 700, accuracy: 0.01)
        XCTAssertEqual(fullFill.structures.map(\.structureId), [.cafeBakery, .park])
        XCTAssertEqual(fullFill.structures[0].occupantPeerIds, ["maya", "kenji"])
        XCTAssertEqual(fullFill.peerOrbs.count, 3)

        for orb in fullFill.peerOrbs {
            XCTAssertEqual(orb.diameterPt, 96, accuracy: 0.01)
        }

        // Verify CoreGraphics CGPath geometry across every VipiTown structure catalog entry.
        for structureId in HorizonStructureId.allCases {
            let sample = HorizonStructureLayout(
                structureId: structureId,
                centerXPt: 180,
                baselineYPt: 420,
                widthPt: 118,
                heightPt: 84,
                opacity: 1,
                occupantPeerIds: ["p1"]
            )
            let cgPath = HorizonSilhouettePaths.structureOutlinePath(for: sample)
            XCTAssertFalse(cgPath.isEmpty, "CGPath must not be empty for \(structureId.rawValue)")
            let bounds = cgPath.boundingBoxOfPath
            XCTAssertGreaterThan(bounds.width, 40)
            XCTAssertGreaterThan(bounds.height, 30)
        }

        let arcPath = HorizonSilhouettePaths.solarArcPath(layout: fullFill)
        XCTAssertFalse(arcPath.isEmpty)
        XCTAssertGreaterThan(arcPath.boundingBoxOfPath.width, 250)
    }

    func testHeldEnvelopePebbleAndWayfinderShimmerEnforceExactThresholds() {
        let belowThresholds = HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(
                viewportWidthPt: 375,
                viewportHeightPt: 667,
                expandFraction: 1,
                localMinuteOfDay: 540,
                heldAlertCount: 0,
                commuteDelayMinutes: 5
            )
        )
        XCTAssertNil(belowThresholds.heldEnvelopePebble)
        XCTAssertNil(belowThresholds.wayfinderShimmer)

        let atThresholds = HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(
                viewportWidthPt: 375,
                viewportHeightPt: 667,
                expandFraction: 1,
                localMinuteOfDay: 540,
                heldAlertCount: 1,
                commuteDelayMinutes: 6
            )
        )
        XCTAssertEqual(atThresholds.heldEnvelopePebble?.heldCount, 1)
        XCTAssertEqual(atThresholds.wayfinderShimmer?.delayMinutes, 6)
        if let shimmer = atThresholds.wayfinderShimmer {
            let roadPath = HorizonSilhouettePaths.wayfinderRoadPath(shimmer: shimmer)
            XCTAssertFalse(roadPath.isEmpty)
            XCTAssertGreaterThan(roadPath.boundingBoxOfPath.width, 40)
        }
    }

    func testSunMoonLampDragQuantizesTo30MinutesAndIntegratesWithLocalRoutineEngine() {
        let width: CGFloat = 400
        let nightAdj = HorizonSceneGeometry.mapDragXToRoutineAdjustment(
            touchXPt: 46,
            canvasWidthPt: width,
            isRtl: false
        )
        XCTAssertEqual(nightAdj.quantizedMinuteOfDay % 30, 0)
        XCTAssertTrue(nightAdj.isMoonLamp)
        XCTAssertEqual(nightAdj.windowKind, .downtime)

        let lunchAdj = HorizonSceneGeometry.routineAdjustmentForMinute(12 * 60 + 30)
        XCTAssertEqual(lunchAdj.formattedClock, "12:30")
        XCTAssertEqual(lunchAdj.windowKind, .lunch)
        XCTAssertEqual(lunchAdj.zone, .cafe)
        XCTAssertFalse(lunchAdj.isMoonLamp)

        let steppedBack = HorizonSceneGeometry.stepRoutineMinute(
            currentMinuteOfDay: 0,
            deltaMinutes: -30
        )
        XCTAssertEqual(steppedBack.quantizedMinuteOfDay, 23 * 60 + 30)

        let schedule = LocalRoutineSchedule(
            tz: "UTC",
            blocks: [
                LocalRoutineBlock(
                    id: "horizon-lamp",
                    kind: nightAdj.windowKind,
                    zone: nightAdj.zone,
                    vibe: nightAdj.vibe,
                    days: WeekdayMask.allDays,
                    startMin: nightAdj.quantizedMinuteOfDay,
                    endMin: (nightAdj.quantizedMinuteOfDay + 120) % 1440
                )
            ]
        )
        let evaluation = LocalRoutineEngine.evaluate(
            schedule: schedule,
            nowMs: Int64(nightAdj.quantizedMinuteOfDay) * 60_000 + 60_000
        )
        XCTAssertTrue(evaluation.isAlertHolding)
        XCTAssertEqual(evaluation.activeKind, .downtime)
    }

    func testSolarSkyPalettesAndAloneTimeSanctuaryDesaturationMath() {
        XCTAssertEqual(HorizonSceneGeometry.classifySkyPhase(6 * 60), .dawn)
        XCTAssertEqual(HorizonSceneGeometry.classifySkyPhase(12 * 60), .daylight)
        XCTAssertEqual(HorizonSceneGeometry.classifySkyPhase(18 * 60), .goldenHour)
        XCTAssertEqual(HorizonSceneGeometry.classifySkyPhase(22 * 60), .twilight)

        let vivid = HorizonSceneGeometry.resolveSkyWash(
            localMinuteOfDay: 18 * 60,
            darkTheme: false,
            aloneTimeActive: false,
            activeRitualWindow: false
        )
        let sanctuary = HorizonSceneGeometry.resolveSkyWash(
            localMinuteOfDay: 18 * 60,
            darkTheme: false,
            aloneTimeActive: true,
            activeRitualWindow: true,
            expandFraction: 1
        )
        XCTAssertFalse(vivid.isSanctuaryDesaturated)
        XCTAssertTrue(sanctuary.isSanctuaryDesaturated)
        XCTAssertLessThan(rgbChroma(sanctuary.zenithArgb), rgbChroma(vivid.zenithArgb))
        XCTAssertLessThan(rgbChroma(sanctuary.lowerMidArgb), rgbChroma(vivid.lowerMidArgb))
        XCTAssertEqual(sanctuary.ritualVignetteAlpha, 0.24, accuracy: 0.001)
    }

    func testFirstFridayParcelThreeCardCapAndOneTapPermanentVanish() {
        let cards = (1...5).map { idx in
            HorizonParcelCardSpec(
                cardId: "card-\(idx)",
                title: "Feature \(idx)",
                prompt: "Try feature \(idx)",
                sandboxKind: .walkieSquelchPuck,
                estimatedSeconds: 25
            )
        }
        let spec = HorizonParcelSpec(
            parcelId: "parcel-001",
            sequenceNumber: 1,
            title: "Parcel #1 · Expressive Voice, Video & Cutouts",
            cards: cards
        )
        XCTAssertEqual(spec.cappedCards.count, 3)
        XCTAssertLessThanOrEqual(spec.totalEstimatedSeconds, 60)

        let initial = HorizonParcelStateMachine.initial(parcel: spec)
        XCTAssertTrue(initial.isMountedInHorizon)

        let unwrapped = HorizonParcelStateMachine.unwrap(state: initial, reduceMotion: false)
        XCTAssertTrue(unwrapped.isUnwrapOpen)
        XCTAssertTrue(unwrapped.waxSealPopAnimated)

        let unwrappedReduced = HorizonParcelStateMachine.unwrap(state: initial, reduceMotion: true)
        XCTAssertFalse(unwrappedReduced.waxSealPopAnimated)

        let tried = HorizonParcelStateMachine.markCardTried(state: unwrapped, cardId: "card-2")
        XCTAssertTrue(tried.triedCardIds.contains("card-2"))

        let dismissed = HorizonParcelStateMachine.dismissPermanently(state: tried)
        XCTAssertFalse(dismissed.isMountedInHorizon)
        XCTAssertFalse(dismissed.isUnwrapOpen)
        XCTAssertTrue(dismissed.showsQuietArchiveNote)
        XCTAssertEqual(dismissed.osBadgeDelta, 0)
        XCTAssertEqual(dismissed.telemetryRequestsEmitted, 0)

        let reloaded = HorizonParcelStateMachine.initial(
            parcel: spec,
            dismissedParcelIds: dismissed.dismissedParcelIds
        )
        XCTAssertFalse(reloaded.isMountedInHorizon)
    }

    func testReduceMotion120MsCrossFadeAndFullRtlMirroring() {
        let peers = [
            HorizonPeerPresence(peerId: "p1", displayName: "Noor", zone: .cafe, isWalkieReady: true),
            HorizonPeerPresence(peerId: "p2", displayName: "Zayd", zone: .study)
        ]
        let broadcasts = [HorizonBroadcastBubbleItem(senderId: "b1", senderName: "Layla", avatarSlot: 1)]
        let width: CGFloat = 390

        let ltr = HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(
                viewportWidthPt: width,
                viewportHeightPt: 620,
                expandFraction: 1,
                localMinuteOfDay: 9 * 60 + 30,
                isRtl: false,
                reduceMotion: false,
                peers: peers,
                broadcastItems: broadcasts,
                heldAlertCount: 2,
                commuteDelayMinutes: 8
            )
        )
        let rtlReduced = HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(
                viewportWidthPt: width,
                viewportHeightPt: 620,
                expandFraction: 1,
                localMinuteOfDay: 9 * 60 + 30,
                isRtl: true,
                reduceMotion: true,
                peers: peers,
                broadcastItems: broadcasts,
                heldAlertCount: 2,
                commuteDelayMinutes: 8
            )
        )

        XCTAssertEqual(ltr.transitionDurationMs, LivingHorizonPhysics.springDurationMs)
        XCTAssertEqual(rtlReduced.transitionDurationMs, 120)
        XCTAssertEqual(rtlReduced.snapshot.motionMode, .reducedFade)
        XCTAssertFalse(rtlReduced.snapshot.emitsHapticDetentTick)

        XCTAssertEqual(ltr.lamp.centerXPt + rtlReduced.lamp.centerXPt, width, accuracy: 0.02)
        XCTAssertEqual(ltr.structures[0].centerXPt + rtlReduced.structures[0].centerXPt, width, accuracy: 0.02)
        XCTAssertEqual(ltr.peerOrbs[0].centerXPt + rtlReduced.peerOrbs[0].centerXPt, width, accuracy: 0.02)
        XCTAssertEqual(
            (ltr.broadcastCluster?.centerXPt ?? 0) + (rtlReduced.broadcastCluster?.centerXPt ?? 0),
            width,
            accuracy: 0.02
        )
        XCTAssertEqual(
            (ltr.heldEnvelopePebble?.centerXPt ?? 0) + (rtlReduced.heldEnvelopePebble?.centerXPt ?? 0),
            width,
            accuracy: 0.02
        )
    }

    private func rgbChroma(_ argb: UInt32) -> UInt32 {
        let r = (argb >> 16) & 0xFF
        let g = (argb >> 8) & 0xFF
        let b = argb & 0xFF
        return max(r, g, b) - min(r, g, b)
    }

    func testLiveV62PlaceScenes54StudioBuildingsAndPromenadeEnsembles() {
        let defaultState = LivingHorizonUiState()
        XCTAssertEqual(defaultState.placeId, "us/ny/nyc/brooklyn/williamsburg")
        XCTAssertEqual(
            HorizonFlattenedWorldPainter.normalizePlaceId(defaultState.placeId),
            "us/nyc/brooklyn/williamsburg"
        )

        XCTAssertGreaterThanOrEqual(HorizonPlaceScenePackCodec.placeScenesV1.scenes.count, 35)
        XCTAssertEqual(HorizonBuildingPackCodec.buildingsPackV1.buildings.count, 70)
        XCTAssertEqual(HorizonGeoBiomeAtlas.worldAtlasV1.nodes.count, 221)

        for placeId in [
            "us/ny/nyc/brooklyn/williamsburg",
            "us/nyc/manhattan/midtown",
            "us/nyc/brooklyn/park_slope",
            "ch/bernese_oberland/lauterbrunnen",
            "ma/marrakech/medina/jemaa"
        ] {
            let scene = HorizonFlattenedWorldPainter.resolvePlaceScene(placeId)
            XCTAssertNotNil(scene, "Expected live studio place scene for \(placeId)")
            XCTAssertGreaterThan(scene?.totalPrimitives() ?? 0, 100)
        }

        XCTAssertNotNil(HorizonFlattenedWorldPainter.resolvePlaceScene("au/sydney"))
        XCTAssertNil(HorizonFlattenedWorldPainter.resolvePlaceScene("zz/unmapped/nowhere"))
        let sydney = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback("au/sydney")
        XCTAssertNotNil(sydney)
        XCTAssertTrue(sydney?.signatureBuildings.contains("sydney_sail_opera") == true)

        let collapsed = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
            canvasWidthPt: 390,
            canvasHeightPt: 116,
            expandFraction: 0
        )
        let expanded = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
            canvasWidthPt: 390,
            canvasHeightPt: 540,
            expandFraction: 1
        )
        XCTAssertTrue((0.78...0.88).contains(collapsed.promenadeFootFraction))
        XCTAssertTrue((0.78...0.88).contains(expanded.promenadeFootFraction))
        XCTAssertEqual(collapsed.characterHeightPt, 34, accuracy: 0.01)
        XCTAssertEqual(expanded.characterHeightPt, 64, accuracy: 0.01)

        let multiPlaces = HorizonFlattenedWorldPainter.distinctNormalizedPlaceIds(
            primaryPlaceId: "us/ny/nyc/brooklyn/williamsburg",
            peerPlaceIds: [
                "us/nyc/brooklyn/williamsburg",
                "ch/bernese_oberland/lauterbrunnen",
                "ma/marrakech/medina/jemaa",
                "jp/kyoto/gion",
                "fr/paris/marais"
            ]
        )
        XCTAssertEqual(
            multiPlaces,
            [
                "us/nyc/brooklyn/williamsburg",
                "ch/bernese_oberland/lauterbrunnen",
                "ma/marrakech/medina/jemaa",
                "jp/kyoto/gion"
            ]
        )
        XCTAssertEqual(HorizonConnectorPackCodec.connectorsPackV1.connectors.count, 36)

        let focusScene = HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(
                viewportWidthPt: 390,
                viewportHeightPt: 760,
                expandFraction: 1,
                localMinuteOfDay: 17 * 60 + 45,
                peers: [
                    HorizonPeerPresence(peerId: "maya", displayName: "Maya", zone: .cafe),
                    HorizonPeerPresence(peerId: "kenji", displayName: "Kenji", zone: .park)
                ]
            )
        )
        let mayaFrac = HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac(
            layout: focusScene,
            focusedPeerId: "maya"
        )
        let kenjiFrac = HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac(
            layout: focusScene,
            focusedPeerId: "kenji"
        )
        XCTAssertNotEqual(mayaFrac, kenjiFrac)
        XCTAssertEqual(
            HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac(layout: focusScene, focusedPeerId: nil),
            0.5,
            accuracy: 0.001
        )
        XCTAssertGreaterThan(
            HorizonFlattenedWorldPainter.layerVerticalParallaxUnits(layerName: "far_horizon", expandFraction: 0),
            8
        )
        XCTAssertEqual(
            HorizonFlattenedWorldPainter.layerVerticalParallaxUnits(layerName: "far_horizon", expandFraction: 1),
            0,
            accuracy: 0.001
        )

        XCTAssertEqual(
            HorizonFlattenedWorldPainter.computeSolarNightGlow(localMinuteOfDay: 12 * 60), 0, accuracy: 0.001)
        XCTAssertGreaterThan(HorizonFlattenedWorldPainter.computeSolarNightGlow(localMinuteOfDay: 19 * 60 + 30), 0.6)
        XCTAssertEqual(
            HorizonFlattenedWorldPainter.computeSolarNightGlow(localMinuteOfDay: 22 * 60), 1, accuracy: 0.001)

        for slot in 0..<12 {
            let ensemble = HorizonFlattenedWorldPainter.promenadeEnsemble(forSlot: slot)
            let compiled = MirrorLayerGraph.compileScene(
                identity: MirrorIdentityDescriptor(revision: 1, speciesId: ensemble.speciesId, parts: ensemble.parts),
                catalog: MirrorV3CatalogCodec.corePackV3,
                framing: .fullBody,
                viewAngle: .threeQuarterRight
            )
            XCTAssertTrue(compiled.valid, "Promenade ensemble \(slot) (\(ensemble.speciesId)) must compile cleanly")
        }
    }

    @MainActor
    func testShardedPlaceSceneStoreAndShard02HardwareGpuRasterization() throws {
        let store = HorizonPlaceSceneStore.shared
        store.clearCache()
        XCTAssertTrue(store.cachedShardIds().isEmpty)
        XCTAssertGreaterThanOrEqual(store.allPlaceIds().count, 62)

        for shard02Id in [
            "us/nyc/brooklyn/dumbo",
            "us/nyc/manhattan/soho",
            "us/nyc/manhattan/west_village",
            "us/nyc/queens/astoria",
            "us/portland",
            "us/or/portland"
        ] {
            let scene = HorizonFlattenedWorldPainter.resolvePlaceScene(shard02Id)
            XCTAssertNotNil(scene, "Expected live shard-02 place scene for \(shard02Id)")
            XCTAssertGreaterThan(scene?.totalPrimitives() ?? 0, 50)
        }
        XCTAssertTrue(store.cachedShardIds().contains("shard-02"))
        XCTAssertLessThanOrEqual(store.cachedShardIds().count, 3)

        let brokenStore = HorizonPlaceSceneStore(
            manifest: store.manifest,
            resourceLoader: { _ in nil }
        )
        XCTAssertNil(
            HorizonFlattenedWorldPainter.resolvePlaceScene("us/nyc/brooklyn/dumbo", store: brokenStore)
        )
        XCTAssertNotNil(HorizonFlattenedWorldPainter.resolveGeoBiomeFallback("us/nyc/brooklyn/dumbo"))

        for placeId in ["us/nyc/brooklyn/dumbo", "us/portland"] {
            let canvasView = LivingHorizonCanvas(
                state: LivingHorizonUiState(
                    expandFraction: 1.0,
                    fullFillHeightPt: 320,
                    localMinuteOfDay: 16 * 60 + 30,
                    peers: [HorizonPeerPresence(peerId: "maya", displayName: "Maya", zone: .cafe)],
                    placeId: placeId
                ),
                actions: LivingHorizonActions(),
                reduceMotionOverride: true
            )
            .frame(width: 360, height: 320)

            let renderer = ImageRenderer(content: canvasView)
            renderer.scale = 1.0
            let cgImage = try XCTUnwrap(renderer.cgImage, "Expected GPU CGImage for \(placeId)")
            let data = try XCTUnwrap(cgImage.dataProvider?.data)
            let ptr = try XCTUnwrap(CFDataGetBytePtr(data))
            let len = CFDataGetLength(data)
            var quantized = Set<Int>()
            var idx = 0
            while idx + 3 < len {
                let b0 = Int(ptr[idx]) >> 4
                let b1 = Int(ptr[idx + 1]) >> 4
                let b2 = Int(ptr[idx + 2]) >> 4
                quantized.insert((b0 << 8) | (b1 << 4) | b2)
                idx += 64
            }
            XCTAssertGreaterThanOrEqual(
                quantized.count,
                24,
                "Shard-02 scene \(placeId) must rasterize richly on iOS hardware (\(quantized.count) buckets)"
            )
        }

        let pickerIds = Set(MeRoutinePlacementResolver.browsePlaces(limit: 28).map(\.id))
        for expected in [
            "us/nyc/brooklyn/dumbo",
            "us/nyc/manhattan/soho",
            "us/nyc/manhattan/west_village",
            "us/portland",
            "us/nyc/queens/astoria",
            "us/la/santa_monica",
            "us/miami/wynwood",
            "us/napa_valley"
        ] {
            XCTAssertTrue(pickerIds.contains(expected), "Expected Beat 3 picker to surface \(expected)")
        }
    }
}
