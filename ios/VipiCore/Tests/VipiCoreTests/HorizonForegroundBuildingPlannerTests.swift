import Foundation
import XCTest

@testable import VipiCore

final class HorizonForegroundBuildingPlannerTests: XCTestCase {
    func testDignifiedWidthsStayReadableWithTenLotsAndClearHeadroom() {
        var tenSlots: [HorizonActiveBuildingSlot] = [
            HorizonActiveBuildingSlot(
                slotId: "self",
                explicitBuildingId: "home_craftsman_bungalow",
                placeId: "us/nyc/brooklyn/williamsburg",
                isSelf: true
            )
        ]
        for i in 1...9 {
            let place: String
            switch i % 3 {
            case 0: place = "us/nyc/brooklyn/williamsburg"
            case 1: place = "jp/kyoto/higashiyama/gion"
            default: place = "gb/london"
            }
            tenSlots.append(
                HorizonActiveBuildingSlot(
                    slotId: "peer_\(i)",
                    structureWire: i % 2 == 0 ? "cafe_bakery" : "library",
                    placeId: place,
                    occupantPeerIds: ["peer-\(i)"]
                )
            )
        }
        let expanded = HorizonForegroundBuildingPlanner.plan(
            HorizonForegroundBuildingInput(
                canvasWidthPt: 390,
                canvasHeightPt: 480,
                promenadeFootYPt: 408,
                characterHeightPt: 64,
                expandFraction: 1,
                primaryLocalMinuteOfDay: 1_080,
                primaryPlaceId: "us/nyc/brooklyn/williamsburg",
                reservesTopBroadcastBand: true,
                slots: tenSlots
            )
        )
        XCTAssertEqual(expanded.totalLotCount, 10)
        XCTAssertGreaterThan(expanded.worldCircumferencePt, 900)
        XCTAssertFalse(expanded.placements.isEmpty)
        for p in expanded.placements {
            XCTAssertEqual(p.baselineYPt, 408, accuracy: 0.01)
            XCTAssertEqual(p.topYPt, p.baselineYPt - p.visualHeightPt, accuracy: 0.01)
            XCTAssertGreaterThanOrEqual(p.topYPt, 136)
            XCTAssertTrue((118...132).contains(p.targetWidthPt), "width=\(p.targetWidthPt)")
        }
        XCTAssertNotNil(expanded.selfPlacement)

        let slim92 = HorizonForegroundBuildingPlanner.plan(
            HorizonForegroundBuildingInput(
                canvasWidthPt: 390,
                canvasHeightPt: 92,
                promenadeFootYPt: 76,
                characterHeightPt: 34,
                expandFraction: 0,
                primaryLocalMinuteOfDay: 540,
                primaryPlaceId: "us/nyc/brooklyn/williamsburg",
                slots: tenSlots
            )
        )
        XCTAssertFalse(slim92.placements.isEmpty)
        for p in slim92.placements {
            XCTAssertEqual(p.baselineYPt, 76, accuracy: 0.01)
            XCTAssertGreaterThanOrEqual(p.topYPt, 5)
            XCTAssertGreaterThanOrEqual(p.targetWidthPt, 64)
        }
    }

    func testSeamless360WrapAroundPanAndUnrankedColocationOrdering() {
        let slots: [HorizonActiveBuildingSlot] = [
            HorizonActiveBuildingSlot(slotId: "self", placeId: "fr/paris", isSelf: true),
            HorizonActiveBuildingSlot(slotId: "p1", placeId: "jp/kyoto/higashiyama/gion"),
            HorizonActiveBuildingSlot(slotId: "p2", placeId: "gb/london"),
            HorizonActiveBuildingSlot(slotId: "p3", placeId: "jp/kyoto/higashiyama/gion"),
            HorizonActiveBuildingSlot(slotId: "p4", placeId: "mx/cdmx/roma_norte"),
            HorizonActiveBuildingSlot(slotId: "p5", placeId: "gb/london")
        ]
        let base = HorizonForegroundBuildingInput(
            canvasWidthPt: 390,
            canvasHeightPt: 320,
            promenadeFootYPt: 272,
            characterHeightPt: 58,
            expandFraction: 1,
            primaryLocalMinuteOfDay: 960,
            primaryPlaceId: "fr/paris",
            panOffsetPt: 0,
            sessionSeed: 20_261_227,
            slots: slots
        )
        let atZero = HorizonForegroundBuildingPlanner.plan(base)
        let circ = atZero.worldCircumferencePt
        XCTAssertGreaterThan(circ, 500)

        let fullLoopInput = HorizonForegroundBuildingInput(
            canvasWidthPt: 390, canvasHeightPt: 320, promenadeFootYPt: 272,
            characterHeightPt: 58, expandFraction: 1, primaryLocalMinuteOfDay: 960,
            primaryPlaceId: "fr/paris", panOffsetPt: circ, sessionSeed: 20_261_227, slots: slots
        )
        let atFullLoop = HorizonForegroundBuildingPlanner.plan(fullLoopInput)
        XCTAssertEqual(atFullLoop.wrappedPanOffsetPt, 0, accuracy: 0.05)
        XCTAssertEqual(atZero.placements.map(\.slotId), atFullLoop.placements.map(\.slotId))
        for (p0, p1) in zip(atZero.placements, atFullLoop.placements) {
            XCTAssertEqual(p0.centerXPt, p1.centerXPt, accuracy: 0.05)
        }

        let negInput = HorizonForegroundBuildingInput(
            canvasWidthPt: 390, canvasHeightPt: 320, promenadeFootYPt: 272,
            characterHeightPt: 58, expandFraction: 1, primaryLocalMinuteOfDay: 960,
            primaryPlaceId: "fr/paris", panOffsetPt: -48, sessionSeed: 20_261_227, slots: slots
        )
        let equivInput = HorizonForegroundBuildingInput(
            canvasWidthPt: 390, canvasHeightPt: 320, promenadeFootYPt: 272,
            characterHeightPt: 58, expandFraction: 1, primaryLocalMinuteOfDay: 960,
            primaryPlaceId: "fr/paris", panOffsetPt: circ - 48, sessionSeed: 20_261_227, slots: slots
        )
        let atNeg = HorizonForegroundBuildingPlanner.plan(negInput)
        let atEquiv = HorizonForegroundBuildingPlanner.plan(equivInput)
        XCTAssertEqual(atNeg.wrappedPanOffsetPt, circ - 48, accuracy: 0.05)
        XCTAssertEqual(atNeg.placements.map(\.centerXPt), atEquiv.placements.map(\.centerXPt))
        XCTAssertEqual(HorizonForegroundBuildingPlanner.positiveMod(-358, 400), 42, accuracy: 0.001)

        // Co-located friends remain adjacent & deterministic per seed
        let orderedA = HorizonForegroundBuildingPlanner.orderSlotsUnrankedWithColocation(
            rawSlots: slots, primaryPlaceId: "fr/paris", sessionSeed: 99
        )
        let orderedB = HorizonForegroundBuildingPlanner.orderSlotsUnrankedWithColocation(
            rawSlots: slots, primaryPlaceId: "fr/paris", sessionSeed: 99
        )
        XCTAssertEqual(orderedA.map(\.slotId), orderedB.map(\.slotId))
        XCTAssertEqual(orderedA.first?.slotId, "self")
        let kyotoIdx = orderedA.enumerated().compactMap { ["p1", "p3"].contains($0.element.slotId) ? $0.offset : nil }
        XCTAssertEqual(kyotoIdx.count, 2)
        XCTAssertEqual(abs(kyotoIdx[1] - kyotoIdx[0]), 1)
    }

    func testAllSixteenRealHomeStylesAndTimezoneSyncedNightGlow() throws {
        let pack = HorizonBuildingPackCodec.buildingsPackV1
        let realHomes = pack.byCategory(.home)
        XCTAssertEqual(pack.buildings.count, 70)
        XCTAssertEqual(realHomes.count, 16)

        let discovered = MeRoutinePlacementResolver.availableHomeBuildings(pack: pack)
        XCTAssertEqual(Set(discovered.prefix(16).map(\.id)), Set(realHomes.map(\.id)))

        let tzPlan = HorizonForegroundBuildingPlanner.plan(
            HorizonForegroundBuildingInput(
                canvasWidthPt: 1_200,
                canvasHeightPt: 460,
                promenadeFootYPt: 391,
                characterHeightPt: 64,
                expandFraction: 1,
                primaryLocalMinuteOfDay: 1_080,
                primaryPlaceId: "us/nyc/brooklyn/williamsburg",
                distinctPlaceIds: [
                    "us/nyc/brooklyn/williamsburg",
                    "gb/london",
                    "jp/kyoto/higashiyama/gion"
                ],
                timezoneStops: [
                    HorizonTimezoneStop(xFrac: 0, utcOffsetMinutes: -300, cityLabel: "Brooklyn"),
                    HorizonTimezoneStop(xFrac: 0.5, utcOffsetMinutes: 0, cityLabel: "London"),
                    HorizonTimezoneStop(xFrac: 1, utcOffsetMinutes: 540, cityLabel: "Kyoto")
                ],
                slots: [
                    HorizonActiveBuildingSlot(
                        slotId: "nyc",
                        structureWire: "home",
                        placeId: "us/nyc/brooklyn/williamsburg",
                        isSelf: true
                    ),
                    HorizonActiveBuildingSlot(
                        slotId: "lon",
                        explicitBuildingId: "london_mews_house",
                        placeId: "gb/london",
                        occupantPeerIds: ["peer-oliver"]
                    ),
                    HorizonActiveBuildingSlot(
                        slotId: "kyo",
                        explicitBuildingId: "kyoto_machiya_teahouse",
                        placeId: "jp/kyoto/higashiyama/gion",
                        occupantPeerIds: ["peer-hana"]
                    )
                ]
            )
        )
        let nyc = try XCTUnwrap(tzPlan.placements.first { $0.slotId == "nyc" })
        let lon = try XCTUnwrap(tzPlan.placements.first { $0.slotId == "lon" })
        let kyo = try XCTUnwrap(tzPlan.placements.first { $0.slotId == "kyo" })
        XCTAssertGreaterThan(lon.nightGlow, 0.90)
        XCTAssertLessThan(nyc.nightGlow, lon.nightGlow)
        XCTAssertLessThan(kyo.nightGlow, 0.35)
        XCTAssertLessThan(kyo.nightGlow, nyc.nightGlow)

        // Legacy JSON decode + round-trip persistence + all 5 Home hours routing
        let legacyJson = Data(#"{"wakeMinuteOfDay":480,"morningVibe":"home"}"#.utf8)
        let decodedLegacy = try JSONDecoder().decode(MeHorizonRhythmConfig.self, from: legacyJson)
        XCTAssertEqual(decodedLegacy.homeBuildingId, "")

        let chosenHomeId = "home_japanese_machiya_home"
        let cfg = MeHorizonRhythmConfig(
            primaryPlaceId: "us/nyc/brooklyn/williamsburg",
            wakeMinuteOfDay: 450,
            morningVibe: .home,
            daytimeAnchor: .workFromHome,
            daytimeStartMinute: 540,
            daytimeEndMinute: 1_050,
            eveningAnchors: [.cookingDinner, .readingWindDown],
            slowerWeekends: true,
            sleepStartMinute: 1_350,
            homeBuildingId: chosenHomeId
        )
        let roundTrip = try JSONDecoder().decode(
            MeHorizonRhythmConfig.self, from: try JSONEncoder().encode(cfg)
        )
        XCTAssertEqual(roundTrip.homeBuildingId, chosenHomeId)

        for (day, min) in [(2, 480), (3, 780), (4, 1_260), (4, 1_395), (6, 840)] {
            let res = MeRoutinePlacementResolver.resolve(
                config: cfg,
                dayOfWeekIso1To7: day,
                localMinuteOfDay: min,
                buildingPack: pack
            )
            XCTAssertEqual(res.buildingId, chosenHomeId, "day=\(day) min=\(min)")
        }
    }

    func testContextAwareHorizonFacingAnglesForSelfAndPeers() {
        // 1:1 Chat header: self on left, peer on right -> face each other!
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
                selfXPt: 88, visiblePeerXs: [292], canvasWidthPt: 390
            ),
            .threeQuarterRight
        )
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt: 292, selfXPt: 88, coOccupantXs: [], canvasWidthPt: 390,
                expandFraction: 0.0, walkFacingRight: true, reduceMotion: false
            ),
            .threeQuarterLeft
        )
        // Reversed / RTL: peer on left, self on right -> still face each other!
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
                selfXPt: 300, visiblePeerXs: [90], canvasWidthPt: 390
            ),
            .threeQuarterLeft
        )
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt: 90, selfXPt: 300, coOccupantXs: [], canvasWidthPt: 390,
                expandFraction: 0.0, walkFacingRight: false, reduceMotion: false
            ),
            .threeQuarterRight
        )
        // Solo self faces canvas center.
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
                selfXPt: 180, visiblePeerXs: [], canvasWidthPt: 390
            ),
            .threeQuarterRight
        )
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
                selfXPt: 240, visiblePeerXs: [], canvasWidthPt: 390
            ),
            .threeQuarterLeft
        )
        // Expanded strolling peer faces walk direction; reduceMotion or paused turns toward self.
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt: 292, selfXPt: 88, coOccupantXs: [], canvasWidthPt: 390,
                expandFraction: 0.60, walkFacingRight: true, reduceMotion: false, ambientMotionActive: true
            ),
            .threeQuarterRight
        )
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt: 292, selfXPt: 88, coOccupantXs: [], canvasWidthPt: 390,
                expandFraction: 0.60, walkFacingRight: true, reduceMotion: true, ambientMotionActive: true
            ),
            .threeQuarterLeft
        )
        // Off-screen self -> peer faces nearest co-occupant, or canvas center if solo.
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt: 290, selfXPt: -120, coOccupantXs: [140], canvasWidthPt: 390,
                expandFraction: 0.0, walkFacingRight: true, reduceMotion: false
            ),
            .threeQuarterLeft
        )
        XCTAssertEqual(
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt: 120, selfXPt: nil, coOccupantXs: [], canvasWidthPt: 390,
                expandFraction: 0.0, walkFacingRight: false, reduceMotion: false
            ),
            .threeQuarterRight
        )
    }
}
