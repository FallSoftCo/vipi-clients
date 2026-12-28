import Foundation
import VipiCore
import XCTest
@testable import Vipi

final class CharacterEtiquetteWizardPolicyTests: XCTestCase {
    func testMakeDraftFallsBackToHorizonRhythmWhenScheduleEmpty() {
        let schedule = LocalRoutineSchedule(
            tz: "America/New_York",
            blocks: [],
            shareRoutineHint: false,
            serverQuietWindowEnabled: true,
            exception: nil
        )
        let rhythm = MeHorizonRhythmConfig(
            primaryPlaceId: "tokyo-shibuya",
            wakeMinuteOfDay: 6 * 60 + 30,
            slowerWeekends: false,
            sleepStartMinute: 23 * 60,
            gentleFriendChimes: false
        )

        let draft = CharacterEtiquetteWizardPolicy.makeDraft(
            schedule: schedule,
            rhythm: rhythm,
            urgentKnockEnabled: true
        )

        XCTAssertEqual(draft.wakeMinuteOfDay, 390)
        XCTAssertEqual(draft.sleepStartMinute, 1_380)
        XCTAssertFalse(draft.shareRoutineHint)
        XCTAssertTrue(draft.serverQuietWindowEnabled)
        XCTAssertTrue(draft.urgentKnockEnabled)
        XCTAssertFalse(draft.slowerWeekends)
        XCTAssertFalse(draft.gentleFriendChimes)
        XCTAssertFalse(draft.focusEnabled)
        XCTAssertFalse(draft.lunchEnabled)
        XCTAssertFalse(draft.afterWorkEnabled)
    }

    func testMakeDraftPrefersExistingDowntimeBlockAndPreservesException() {
        let exception = LocalRoutineException(
            kind: .pauseRoutine, zone: .home, vibe: .around, expiresAtMs: 9_999_999
        )
        let schedule = LocalRoutineSchedule(
            tz: "UTC",
            blocks: [
                LocalRoutineBlock(
                    id: "downtime", kind: .downtime, zone: .sleeping, vibe: .quiet,
                    days: WeekdayMask.allDays, startMin: 22 * 60 + 30, endMin: 7 * 60 + 30
                ),
                LocalRoutineBlock(
                    id: "focus", kind: .focus, zone: .work, vibe: .focus,
                    days: WeekdayMask.weekdays, startMin: 10 * 60, endMin: 12 * 60
                ),
                LocalRoutineBlock(
                    id: "lunch", kind: .lunch, zone: .cafe, vibe: .relaxed,
                    days: WeekdayMask.weekdays, startMin: 12 * 60 + 30, endMin: 13 * 60 + 30
                )
            ],
            shareRoutineHint: true,
            serverQuietWindowEnabled: false,
            exception: exception
        )
        let draft = CharacterEtiquetteWizardPolicy.makeDraft(
            schedule: schedule,
            rhythm: MeHorizonRhythmConfig(wakeMinuteOfDay: 6 * 60, sleepStartMinute: 21 * 60),
            urgentKnockEnabled: false
        )

        XCTAssertEqual(draft.sleepStartMinute, 22 * 60 + 30)
        XCTAssertEqual(draft.wakeMinuteOfDay, 7 * 60 + 30)
        XCTAssertTrue(draft.focusEnabled)
        XCTAssertEqual(draft.focusStartMin, 10 * 60)
        XCTAssertTrue(draft.lunchEnabled)
        XCTAssertFalse(draft.afterWorkEnabled)
        XCTAssertEqual(draft.activeException, exception)
    }

    func testBuildScheduleAppliesSlowerWeekendsMaskAndOmitsDisabledOrZeroLengthBlocks() {
        var draft = CharacterEtiquetteWizardPolicy.Draft(
            wakeMinuteOfDay: 7 * 60,
            sleepStartMinute: 22 * 60,
            focusEnabled: true,
            focusStartMin: 9 * 60,
            focusEndMin: 12 * 60,
            lunchEnabled: true,
            lunchStartMin: 12 * 60,
            lunchEndMin: 12 * 60,
            afterWorkEnabled: false,
            shareRoutineHint: true,
            serverQuietWindowEnabled: true,
            slowerWeekends: true
        )

        let weekdayOnly = CharacterEtiquetteWizardPolicy.buildSchedule(
            from: draft, timeZoneIdentifier: "Europe/Paris"
        )
        XCTAssertEqual(weekdayOnly.tz, "Europe/Paris")
        XCTAssertEqual(weekdayOnly.blocks.count, 2)
        let downtime = weekdayOnly.blocks.first { $0.kind == .downtime }
        XCTAssertEqual(downtime?.startMin, 22 * 60)
        XCTAssertEqual(downtime?.endMin, 7 * 60)
        XCTAssertEqual(downtime?.days, WeekdayMask.allDays)
        let focus = weekdayOnly.blocks.first { $0.kind == .focus }
        XCTAssertEqual(focus?.days, WeekdayMask.weekdays)

        draft.slowerWeekends = false
        let everyDay = CharacterEtiquetteWizardPolicy.buildSchedule(
            from: draft, timeZoneIdentifier: "Europe/Paris"
        )
        XCTAssertEqual(everyDay.blocks.first { $0.kind == .focus }?.days, WeekdayMask.allDays)
    }

    func testApplyDraftToHorizonRhythmPreservesUnrelatedFields() {
        let base = MeHorizonRhythmConfig(
            primaryPlaceId: "brooklyn-williamsburg",
            gpsAutoUpdateOptIn: true,
            wakeMinuteOfDay: 450,
            morningVibe: .morningWalk,
            commuteMode: .trainSubway,
            daytimeAnchor: .cafe,
            eveningAnchors: [.cookingDinner],
            slowerWeekends: true,
            sleepStartMinute: 1_350,
            gentleFriendChimes: true,
            homeBuildingId: "brownstone_v1"
        )
        let draft = CharacterEtiquetteWizardPolicy.Draft(
            wakeMinuteOfDay: 6 * 60,
            sleepStartMinute: 23 * 60,
            slowerWeekends: false,
            gentleFriendChimes: false
        )

        let updated = CharacterEtiquetteWizardPolicy.apply(draft: draft, to: base)
        XCTAssertEqual(updated.primaryPlaceId, "brooklyn-williamsburg")
        XCTAssertTrue(updated.gpsAutoUpdateOptIn)
        XCTAssertEqual(updated.morningVibe, .morningWalk)
        XCTAssertEqual(updated.commuteMode, .trainSubway)
        XCTAssertEqual(updated.daytimeAnchor, .cafe)
        XCTAssertEqual(updated.eveningAnchors, [.cookingDinner])
        XCTAssertEqual(updated.homeBuildingId, "brownstone_v1")
        XCTAssertEqual(updated.wakeMinuteOfDay, 6 * 60)
        XCTAssertEqual(updated.sleepStartMinute, 23 * 60)
        XCTAssertFalse(updated.slowerWeekends)
        XCTAssertFalse(updated.gentleFriendChimes)
    }

    func testRoundTripScheduleStabilityAndDurationMath() {
        let draft = CharacterEtiquetteWizardPolicy.Draft(
            wakeMinuteOfDay: 7 * 60,
            sleepStartMinute: 22 * 60 + 30,
            focusEnabled: true,
            focusStartMin: 9 * 60,
            focusEndMin: 11 * 60,
            shareRoutineHint: false,
            serverQuietWindowEnabled: true,
            slowerWeekends: true,
            gentleFriendChimes: true
        )
        let first = CharacterEtiquetteWizardPolicy.buildSchedule(from: draft, timeZoneIdentifier: "UTC")
        let rehydrated = CharacterEtiquetteWizardPolicy.makeDraft(
            schedule: first,
            rhythm: CharacterEtiquetteWizardPolicy.apply(draft: draft, to: MeHorizonRhythmConfig()),
            urgentKnockEnabled: false
        )
        let second = CharacterEtiquetteWizardPolicy.buildSchedule(from: rehydrated, timeZoneIdentifier: "UTC")
        XCTAssertEqual(first, second)
        XCTAssertEqual(
            CharacterEtiquetteWizardPolicy.quietDurationMinutes(sleepStart: 22 * 60 + 30, wake: 7 * 60),
            510
        )
        XCTAssertEqual(CharacterEtiquetteWizardPolicy.formatClock(450), "07:30")
        XCTAssertEqual(
            CharacterEtiquetteWizardPolicy.snappedHalfHour(1_500, range: CharacterEtiquetteWizardPolicy.sleepRange),
            CharacterEtiquetteWizardPolicy.sleepRange.upperBound
        )
    }

    func testEarlyMorningSleepMinutesMapToUpperBound2330() {
        for midnightMinute in [0, 30, 90, 239] {
            XCTAssertEqual(
                CharacterEtiquetteWizardPolicy.clampedSleepMinute(midnightMinute),
                CharacterEtiquetteWizardPolicy.sleepRange.upperBound
            )
            let draft = CharacterEtiquetteWizardPolicy.Draft(
                wakeMinuteOfDay: 7 * 60,
                sleepStartMinute: midnightMinute
            )
            let schedule = CharacterEtiquetteWizardPolicy.buildSchedule(
                from: draft, timeZoneIdentifier: "UTC"
            )
            XCTAssertEqual(
                schedule.blocks.first(where: { $0.kind == .downtime })?.startMin,
                23 * 60 + 30
            )
        }
        // Standard evening value stays unchanged.
        XCTAssertEqual(CharacterEtiquetteWizardPolicy.clampedSleepMinute(22 * 60), 22 * 60)
        // Before sleepRange (e.g. 18:00) still clamps to lowerBound (19:00).
        XCTAssertEqual(CharacterEtiquetteWizardPolicy.clampedSleepMinute(18 * 60), 19 * 60)
    }
}
