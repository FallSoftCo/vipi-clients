import VipiCore
import XCTest

final class MediaMotionMathTests: XCTestCase {
    func testPhotoViewerDismissMathScrimAndScaleAtKeyDistances() {
        let rest = PhotoViewerDismissMath.dragMetrics(dragY: 0)
        XCTAssertEqual(rest.progress, 0, accuracy: 0.0001)
        XCTAssertEqual(rest.scrimOpacity, 1.0, accuracy: 0.0001)
        XCTAssertEqual(rest.scale, 1.0, accuracy: 0.0001)
        XCTAssertFalse(rest.pastDismissThreshold)

        let halfway = PhotoViewerDismissMath.dragMetrics(dragY: 55)
        XCTAssertEqual(halfway.progress, 0.5, accuracy: 0.0001)
        XCTAssertEqual(halfway.scrimOpacity, 0.61, accuracy: 0.0001)
        XCTAssertEqual(halfway.scale, 0.94, accuracy: 0.0001)
        XCTAssertFalse(halfway.pastDismissThreshold)

        let exactBoundary = PhotoViewerDismissMath.dragMetrics(dragY: -110)
        XCTAssertEqual(exactBoundary.progress, 1.0, accuracy: 0.0001)
        XCTAssertEqual(exactBoundary.scrimOpacity, 0.22, accuracy: 0.0001)
        XCTAssertEqual(exactBoundary.scale, 0.88, accuracy: 0.0001)
        XCTAssertFalse(exactBoundary.pastDismissThreshold)

        let pastThreshold = PhotoViewerDismissMath.dragMetrics(dragY: 180)
        XCTAssertEqual(pastThreshold.progress, 1.0, accuracy: 0.0001)
        XCTAssertEqual(pastThreshold.scrimOpacity, 0.22, accuracy: 0.0001)
        XCTAssertEqual(pastThreshold.scale, 0.88, accuracy: 0.0001)
        XCTAssertTrue(pastThreshold.pastDismissThreshold)

        let nonFinite = PhotoViewerDismissMath.dragMetrics(dragY: .nan)
        XCTAssertEqual(nonFinite.scrimOpacity, 1.0, accuracy: 0.0001)
        XCTAssertEqual(nonFinite.scale, 1.0, accuracy: 0.0001)
    }

    func testPhotoViewerShouldDismissChecks110PtAndPredictedVelocity() {
        XCTAssertFalse(PhotoViewerDismissMath.shouldDismiss(translationY: 110, predictedEndY: 260))
        XCTAssertTrue(PhotoViewerDismissMath.shouldDismiss(translationY: 110.1, predictedEndY: 150))
        XCTAssertTrue(PhotoViewerDismissMath.shouldDismiss(translationY: -111, predictedEndY: -120))
        XCTAssertTrue(PhotoViewerDismissMath.shouldDismiss(translationY: 40, predictedEndY: 261))
        XCTAssertTrue(PhotoViewerDismissMath.shouldDismiss(translationY: -40, predictedEndY: -261))
    }

    func testVoiceDragCalibrationSlideToCancelAndLockProgress() {
        let idle = VoiceDragCalibration.evaluate(logicalDx: 12, dy: 8)
        XCTAssertEqual(idle.cancelProgress, 0, accuracy: 0.0001)
        XCTAssertEqual(idle.lockProgress, 0, accuracy: 0.0001)
        XCTAssertFalse(idle.shouldCancel)
        XCTAssertFalse(idle.shouldLock)

        let midCancel = VoiceDragCalibration.evaluate(logicalDx: -33, dy: -5)
        XCTAssertEqual(midCancel.cancelProgress, 0.5, accuracy: 0.0001)
        XCTAssertEqual(midCancel.lockProgress, 0, accuracy: 0.0001)
        XCTAssertFalse(midCancel.shouldCancel)
        XCTAssertFalse(midCancel.shouldLock)

        let triggerCancel = VoiceDragCalibration.evaluate(logicalDx: -66, dy: -5)
        XCTAssertEqual(triggerCancel.cancelProgress, 1.0, accuracy: 0.0001)
        XCTAssertTrue(triggerCancel.shouldCancel)
        XCTAssertFalse(triggerCancel.shouldLock)

        let midLock = VoiceDragCalibration.evaluate(logicalDx: -10, dy: -27)
        XCTAssertEqual(midLock.cancelProgress, 0, accuracy: 0.0001)
        XCTAssertEqual(midLock.lockProgress, 0.5, accuracy: 0.0001)
        XCTAssertFalse(midLock.shouldCancel)
        XCTAssertFalse(midLock.shouldLock)

        let triggerLock = VoiceDragCalibration.evaluate(logicalDx: 0, dy: -54)
        XCTAssertEqual(triggerLock.lockProgress, 1.0, accuracy: 0.0001)
        XCTAssertFalse(triggerLock.shouldCancel)
        XCTAssertTrue(triggerLock.shouldLock)

        let diagonalCancelDominates = VoiceDragCalibration.evaluate(logicalDx: -66, dy: -66)
        XCTAssertTrue(diagonalCancelDominates.shouldCancel)
        XCTAssertFalse(diagonalCancelDominates.shouldLock)
    }

    func testPhotoVisionPinStaggerCapsAt180MsAndRespectsReduceMotion() {
        XCTAssertEqual(PhotoVisionPinStagger.delayMilliseconds(forIndex: 0), 0)
        XCTAssertEqual(PhotoVisionPinStagger.delayMilliseconds(forIndex: 1), 15)
        XCTAssertEqual(PhotoVisionPinStagger.delayMilliseconds(forIndex: 5), 75)
        XCTAssertEqual(PhotoVisionPinStagger.delayMilliseconds(forIndex: 12), 180)
        XCTAssertEqual(PhotoVisionPinStagger.delayMilliseconds(forIndex: 24), 180)
        XCTAssertEqual(PhotoVisionPinStagger.delaySeconds(forIndex: -3), 0, accuracy: 0.0001)
        XCTAssertEqual(PhotoVisionPinStagger.delayMilliseconds(forIndex: 8, reduceMotion: true), 0)
    }
}
