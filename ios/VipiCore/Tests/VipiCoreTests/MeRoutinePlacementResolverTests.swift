import XCTest
@testable import VipiCore

final class MeRoutinePlacementResolverTests: XCTestCase {
    func testZeroGpsDefaultsBuildingBackedTimeSlotsWeekendShiftAndZeroLlmOverrides() {
        let defaults = MeHorizonRhythmConfig()
        XCTAssertNil(defaults.primaryPlaceId)
        XCTAssertFalse(defaults.gpsAutoUpdateOptIn)

        let cfg = MeHorizonRhythmConfig(
            primaryPlaceId: "us/nyc/brooklyn/williamsburg",
            gpsAutoUpdateOptIn: false,
            wakeMinuteOfDay: 450,
            morningVibe: .coffeeRun,
            commuteMode: .trainSubway,
            daytimeAnchor: .office,
            daytimeStartMinute: 570,
            daytimeEndMinute: 1050,
            secondaryDaytimePlaceId: "us/nyc/manhattan/midtown",
            eveningAnchors: [.gymRun, .readingWindDown],
            slowerWeekends: true,
            sleepStartMinute: 1350,
            gentleFriendChimes: true
        )

        let morning = MeRoutinePlacementResolver.resolve(
            config: cfg,
            dayOfWeekIso1To7: 2,
            localMinuteOfDay: 480
        )
        XCTAssertEqual(morning.slotKind, .morningStart)
        XCTAssertEqual(morning.buildingId, "neighborhood_bakery")
        XCTAssertFalse(morning.isQuietHours)

        let commute = MeRoutinePlacementResolver.resolve(
            config: cfg,
            dayOfWeekIso1To7: 2,
            localMinuteOfDay: 545
        )
        XCTAssertEqual(commute.slotKind, .commuteOut)
        XCTAssertEqual(commute.buildingId, "big_ben_clock_spire")

        let midday = MeRoutinePlacementResolver.resolve(
            config: cfg,
            dayOfWeekIso1To7: 2,
            localMinuteOfDay: 780
        )
        XCTAssertEqual(midday.slotKind, .daytimeAnchor)
        XCTAssertEqual(midday.buildingId, "modern_office_tower")
        XCTAssertEqual(midday.neighborhoodId, "us/nyc/manhattan/midtown")

        let saturdayEarly = MeRoutinePlacementResolver.resolve(
            config: cfg,
            dayOfWeekIso1To7: 6,
            localMinuteOfDay: 495
        )
        XCTAssertEqual(saturdayEarly.slotKind, .sleepQuiet)
        XCTAssertTrue(saturdayEarly.isQuietHours && saturdayEarly.dimmedLantern)

        let sundayMidday = MeRoutinePlacementResolver.resolve(
            config: cfg,
            dayOfWeekIso1To7: 7,
            localMinuteOfDay: 780
        )
        XCTAssertEqual(sundayMidday.buildingId, "neighborhood_bakery")

        let earlyEve = MeRoutinePlacementResolver.resolve(
            config: cfg,
            dayOfWeekIso1To7: 3,
            localMinuteOfDay: 1110
        )
        XCTAssertEqual(earlyEve.slotKind, .eveningAnchor)
        XCTAssertEqual(earlyEve.buildingId, "community_dojo")

        let lateEve = MeRoutinePlacementResolver.resolve(
            config: cfg,
            dayOfWeekIso1To7: 3,
            localMinuteOfDay: 1245
        )
        XCTAssertEqual(lateEve.slotKind, .eveningAnchor)
        XCTAssertEqual(lateEve.buildingId, "corner_bookshop")

        let sleep = MeRoutinePlacementResolver.resolve(
            config: cfg,
            dayOfWeekIso1To7: 3,
            localMinuteOfDay: 1410
        )
        XCTAssertEqual(sleep.slotKind, .sleepQuiet)
        XCTAssertTrue(sleep.isQuietHours && sleep.dimmedLantern)

        let search = MeRoutinePlacementResolver.browsePlaces(query: "williams")
        XCTAssertTrue(search.contains { $0.id == "us/nyc/brooklyn/williamsburg" })

        let nowMs: Int64 = 1_766_700_000_000
        let override = MeRoutinePlacementResolver.parseZeroLlmChatOverride(
            rawText: "working from a cafe in Park Slope today",
            nowMs: nowMs
        )
        XCTAssertEqual(override?.placeIdOverride, "us/nyc/brooklyn/park_slope")
        XCTAssertEqual(override?.daytimeAnchorOverride, .cafe)
        XCTAssertNil(
            MeRoutinePlacementResolver.parseZeroLlmChatOverride(
                rawText: "yesterday I was working from a cafe in Park Slope",
                nowMs: nowMs
            )
        )

        let overridden = MeRoutinePlacementResolver.resolve(
            config: cfg,
            dayOfWeekIso1To7: 2,
            localMinuteOfDay: 780,
            nowMs: nowMs + 1_000,
            activeOverride: override
        )
        XCTAssertEqual(overridden.neighborhoodId, "us/nyc/brooklyn/park_slope")
        XCTAssertEqual(overridden.buildingId, "neighborhood_bakery")

        if let override {
            let expired = MeRoutinePlacementResolver.resolve(
                config: cfg,
                dayOfWeekIso1To7: 2,
                localMinuteOfDay: 780,
                nowMs: override.expiresAtMs + 1,
                activeOverride: override
            )
            XCTAssertEqual(expired.neighborhoodId, "us/nyc/manhattan/midtown")
            XCTAssertEqual(expired.buildingId, "modern_office_tower")
        }
    }
}
