import VipiCore
import XCTest

final class SwipeReplyCalibrationTests: XCTestCase {
    func testIncomingArmsAtExactRaw56PtEvenWithRubberBandDamping() {
        let beforeThreshold = SwipeReplyCalibration.evaluate(
            logicalDx: 55.9,
            outgoing: false,
            currentlyArmed: false
        )
        XCTAssertFalse(beforeThreshold.armed)
        XCTAssertFalse(beforeThreshold.didArm)
        XCTAssertEqual(beforeThreshold.visualOffset, 44 + (55.9 - 44) * 0.35, accuracy: 0.001)
        XCTAssertLessThan(beforeThreshold.progress, 1.0)

        // Prior bug required ~78.3pt raw drag because threshold was checked on damped output.
        let atThreshold = SwipeReplyCalibration.evaluate(
            logicalDx: 56.0,
            outgoing: false,
            currentlyArmed: false
        )
        XCTAssertTrue(atThreshold.armed)
        XCTAssertTrue(atThreshold.didArm)
        XCTAssertEqual(atThreshold.visualOffset, 48.2, accuracy: 0.001)
        XCTAssertEqual(atThreshold.progress, 1.0, accuracy: 0.001)

        // Subsequent updates above 56 stay armed without re-firing didArm.
        let beyondThreshold = SwipeReplyCalibration.evaluate(
            logicalDx: 72.0,
            outgoing: false,
            currentlyArmed: true
        )
        XCTAssertTrue(beyondThreshold.armed)
        XCTAssertFalse(beyondThreshold.didArm)
    }

    func testOutgoingUsesUnidirectionalSwipeRightAndIgnoresSwipeLeft() {
        let swipeLeft = SwipeReplyCalibration.evaluate(
            logicalDx: -80,
            outgoing: true,
            currentlyArmed: false
        )
        XCTAssertEqual(swipeLeft.visualOffset, 0)
        XCTAssertFalse(swipeLeft.armed)
        XCTAssertFalse(swipeLeft.didArm)

        let armedOutgoing = SwipeReplyCalibration.evaluate(
            logicalDx: 56,
            outgoing: true,
            currentlyArmed: false
        )
        XCTAssertTrue(armedOutgoing.armed)
        XCTAssertTrue(armedOutgoing.didArm)
        XCTAssertEqual(armedOutgoing.visualOffset, 48.2, accuracy: 0.001)
    }

    func testHysteresisKeepsArmedDownTo52PtAndDisarmsBelow52Pt() {
        let insideHysteresis = SwipeReplyCalibration.evaluate(
            logicalDx: 52.0,
            outgoing: false,
            currentlyArmed: true
        )
        XCTAssertTrue(insideHysteresis.armed)
        XCTAssertFalse(insideHysteresis.didArm)

        let belowDisarm = SwipeReplyCalibration.evaluate(
            logicalDx: 51.9,
            outgoing: false,
            currentlyArmed: true
        )
        XCTAssertFalse(belowDisarm.armed)
        XCTAssertFalse(belowDisarm.didArm)

        // Re-crossing 56 after disarming fires didArm again.
        let reArmed = SwipeReplyCalibration.evaluate(
            logicalDx: 56.0,
            outgoing: false,
            currentlyArmed: false
        )
        XCTAssertTrue(reArmed.armed)
        XCTAssertTrue(reArmed.didArm)
    }

    func testRubberBandCapsAt76PtMaxTravel() {
        let clampedIncoming = SwipeReplyCalibration.dampedTranslation(400, outgoing: false)
        XCTAssertEqual(clampedIncoming, 76, accuracy: 0.001)

        let clampedOutgoing = SwipeReplyCalibration.dampedTranslation(400, outgoing: true)
        XCTAssertEqual(clampedOutgoing, 76, accuracy: 0.001)

        let ignoredLeftOutgoing = SwipeReplyCalibration.dampedTranslation(-400, outgoing: true)
        XCTAssertEqual(ignoredLeftOutgoing, 0, accuracy: 0.001)

        let linearSegment = SwipeReplyCalibration.dampedTranslation(30, outgoing: false)
        XCTAssertEqual(linearSegment, 30, accuracy: 0.001)
    }

    func testVerticalDragCancelsReplyTrigger() {
        let verticalDominant = SwipeReplyCalibration.evaluate(
            logicalDx: 60,
            logicalDy: 40,
            outgoing: false,
            currentlyArmed: false
        )
        XCTAssertEqual(verticalDominant.visualOffset, 0)
        XCTAssertFalse(verticalDominant.armed)
        XCTAssertFalse(
            SwipeReplyCalibration.shouldTriggerOnEnd(
                logicalDx: 60,
                logicalDy: 40,
                outgoing: false,
                currentlyArmed: false
            )
        )
    }
}
