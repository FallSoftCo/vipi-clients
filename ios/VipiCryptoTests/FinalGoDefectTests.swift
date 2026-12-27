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

    func testFloorMinus1HeaderSwipeUpReturnsToChatsWithoutStealingHorizontalGestures() {
        XCTAssertTrue(SpatialFloorMinus1StageView.shouldReturnToChatsFromSwipe(dxPt: 0, dyPt: -72))
        XCTAssertTrue(SpatialFloorMinus1StageView.shouldReturnToChatsFromSwipe(dxPt: 18, dyPt: -56))
        XCTAssertFalse(SpatialFloorMinus1StageView.shouldReturnToChatsFromSwipe(dxPt: 0, dyPt: -40))
        XCTAssertFalse(SpatialFloorMinus1StageView.shouldReturnToChatsFromSwipe(dxPt: 0, dyPt: 80))
        XCTAssertFalse(SpatialFloorMinus1StageView.shouldReturnToChatsFromSwipe(dxPt: 90, dyPt: -60))
        XCTAssertFalse(SpatialFloorMinus1StageView.shouldReturnToChatsFromSwipe(dxPt: -90, dyPt: -60))
    }
}
