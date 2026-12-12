import VipiCore
import XCTest

final class NavigationMotionMathTests: XCTestCase {
    func testStepDirectionResolvesForwardAndBackwardAcrossPageIndices() {
        XCTAssertEqual(NavigationMotionMath.stepDirection(from: 0, to: 1), .forward)
        XCTAssertEqual(NavigationMotionMath.stepDirection(from: 1, to: 3), .forward)
        XCTAssertEqual(NavigationMotionMath.stepDirection(from: 2, to: 2), .forward)
        XCTAssertEqual(NavigationMotionMath.stepDirection(from: 3, to: 2), .backward)
        XCTAssertEqual(NavigationMotionMath.stepDirection(from: 2, to: 0), .backward)
    }

    func testStepTransitionSpecHonorsDirectionAndReduceMotion() {
        let forward = NavigationMotionMath.stepTransitionSpec(direction: .forward, reduceMotion: false)
        XCTAssertEqual(
            forward,
            StepTransitionSpec(insertionEdge: .trailing, removalEdge: .leading, usesOpacity: true)
        )

        let backward = NavigationMotionMath.stepTransitionSpec(direction: .backward, reduceMotion: false)
        XCTAssertEqual(
            backward,
            StepTransitionSpec(insertionEdge: .leading, removalEdge: .trailing, usesOpacity: true)
        )

        let reducedForward = NavigationMotionMath.stepTransitionSpec(direction: .forward, reduceMotion: true)
        let reducedBackward = NavigationMotionMath.stepTransitionSpec(direction: .backward, reduceMotion: true)
        let expectedReduced = StepTransitionSpec(insertionEdge: nil, removalEdge: nil, usesOpacity: true)
        XCTAssertEqual(reducedForward, expectedReduced)
        XCTAssertEqual(reducedBackward, expectedReduced)
    }

    func testRootScreenPrioritizesDeletionAuthenticatedGuestAndOnboarding() {
        XCTAssertEqual(
            NavigationMotionMath.rootScreen(deletionActive: true, isAuthenticated: true, guestMode: true),
            .deletion
        )
        XCTAssertEqual(
            NavigationMotionMath.rootScreen(deletionActive: false, isAuthenticated: true, guestMode: true),
            .authenticated
        )
        XCTAssertEqual(
            NavigationMotionMath.rootScreen(deletionActive: false, isAuthenticated: false, guestMode: true),
            .guest
        )
        XCTAssertEqual(
            NavigationMotionMath.rootScreen(deletionActive: false, isAuthenticated: false, guestMode: false),
            .onboarding
        )
    }

    func testBannerTransitionResolvesEnterExitAndReducedModes() {
        XCTAssertEqual(NavigationMotionMath.bannerTransition(isPresented: true, reduceMotion: false), .enter)
        XCTAssertEqual(NavigationMotionMath.bannerTransition(isPresented: false, reduceMotion: false), .exit)
        XCTAssertEqual(NavigationMotionMath.bannerTransition(isPresented: true, reduceMotion: true), .reduced)
        XCTAssertEqual(NavigationMotionMath.bannerTransition(isPresented: false, reduceMotion: true), .reduced)
    }

    func testInboxReorderGateDoesNotAnimateInitialPopulateThenArmsForReordering() {
        var gate = InboxReorderGate()
        XCTAssertFalse(gate.hasLoadedOnce)
        XCTAssertFalse(gate.canAnimateReorder)

        // Initial empty mount stays unarmed.
        gate.markInitialMountSettled(hasItems: false)
        XCTAssertFalse(gate.hasLoadedOnce)
        XCTAssertFalse(gate.canAnimateReorder)

        // First async population marks loaded without animating initial appearance.
        XCTAssertFalse(gate.handleItemsChanged(isEmpty: false))
        XCTAssertTrue(gate.hasLoadedOnce)
        XCTAssertFalse(gate.canAnimateReorder)

        gate.armAfterInitialPopulate()
        XCTAssertTrue(gate.canAnimateReorder)

        // Subsequent reorder animates.
        XCTAssertTrue(gate.handleItemsChanged(isEmpty: false))

        gate.reset()
        XCTAssertFalse(gate.hasLoadedOnce)
        XCTAssertFalse(gate.canAnimateReorder)

        // Non-empty initial mount arms cleanly post-mount.
        gate.markInitialMountSettled(hasItems: true)
        XCTAssertTrue(gate.hasLoadedOnce)
        XCTAssertTrue(gate.canAnimateReorder)
        XCTAssertTrue(gate.handleItemsChanged(isEmpty: false))
    }

    func testMotionConstantsMatchPhase3Contract() {
        XCTAssertEqual(NavigationMotionMath.primaryPressScale, 0.97, accuracy: 0.0001)
        XCTAssertEqual(NavigationMotionMath.badgePopScale, 0.72, accuracy: 0.0001)
    }
}
