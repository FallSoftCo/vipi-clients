import XCTest
@testable import Vipi

final class FinalGoDefectTests: XCTestCase {
    func testFloorMinus1ExposesReturnToChatsPillEvenWithProfileHeader() {
        XCTAssertTrue(
            MeSpaceView.shouldShowReturnToChatsPill(
                hasProfileHeader: true,
                hasReturnCallback: true,
                showingWizard: false
            )
        )
        XCTAssertFalse(
            MeSpaceView.shouldShowReturnToChatsPill(
                hasProfileHeader: false,
                hasReturnCallback: true,
                showingWizard: false
            )
        )
        XCTAssertFalse(
            MeSpaceView.shouldShowReturnToChatsPill(
                hasProfileHeader: true,
                hasReturnCallback: false,
                showingWizard: false
            )
        )
        XCTAssertFalse(
            MeSpaceView.shouldShowReturnToChatsPill(
                hasProfileHeader: true,
                hasReturnCallback: true,
                showingWizard: true
            )
        )
    }

    func testFloorMinus1TopPullDownReturnsToChatsWithoutInvertingOrStealingHorizontalGestures() {
        XCTAssertTrue(
            SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                dxPt: 0, dyPt: 72, isAtTop: true))
        XCTAssertTrue(
            SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                dxPt: 18, dyPt: 68, isAtTop: true))
        XCTAssertFalse(
            SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                dxPt: 0, dyPt: 72, isAtTop: false))
        XCTAssertFalse(
            SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                dxPt: 0, dyPt: 24, isAtTop: true))
        XCTAssertFalse(
            SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                dxPt: 0, dyPt: -72, isAtTop: true))
        XCTAssertFalse(
            SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                dxPt: 90, dyPt: 60, isAtTop: true))
        XCTAssertFalse(
            SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                dxPt: -90, dyPt: 60, isAtTop: true))
    }
}
