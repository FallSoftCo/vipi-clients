import Foundation
import SwiftUI
import VipiCore
import XCTest

@testable import Vipi

/// Hardware & Simulator integration tests verifying Vipi's Live Root Spatial Shell
/// (`-1 ↔ 0 ↔ +0.5 ↔ +1`), continuous pull-down physics, transient First-Friday Parcel gating,
/// bottom-up `"Me"` escape hatch, LTR/RTL side-room isolation, internal auxiliary routes,
/// destinations, guest/signed-out guards, zero `.searchable` hijack, and atomic sign-out /
/// account-deletion erasure across `MeSpaceStore`, `AloneTimeLocalStore`, `MirrorLocalVault`, and
/// `BroadcastsLocalStore`.
@MainActor
final class SpatialShellHardwareTests: XCTestCase {
    private let sampleContacts: [MeBotContact] = [
        MeBotContact(id: "peer-alex", displayName: "Alex Rivera", handle: "alex_r", trusted: true),
        MeBotContact(id: "peer-mina", displayName: "Mina Park", handle: "mina_p", trusted: true)
    ]

    private struct SpatialTestHarness {
        let shell: SpatialShellCoordinator
        let tempRoot: URL
        let mirrorDir: URL
        let testDefaults: UserDefaults
    }

    private func withCoordinator(
        authTier: SpatialAuthTier = .fullAccount,
        _ body: (SpatialTestHarness) throws -> Void
    ) throws {
        let tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-spatial-shell-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempRoot, withIntermediateDirectories: true)
        let suiteName = "co.fallsoft.vipi.spatialshell.tests.\(UUID().uuidString)"
        let testDefaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            UserDefaults().removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: tempRoot)
        }

        let fixedNowMs: Int64 = 1_798_200_000_000
        let utc = TimeZone(secondsFromGMT: 0) ?? .current
        let mirrorDir = tempRoot.appendingPathComponent("MirrorVaultV1", isDirectory: true)
        let mirrorGifts = tempRoot.appendingPathComponent("MirrorGiftExports", isDirectory: true)

        let meStore = MeSpaceStore(
            baseDirectory: tempRoot,
            defaults: testDefaults,
            knownLanguage: "en",
            targetLanguage: "es",
            initialContacts: sampleContacts,
            clockMs: { fixedNowMs }
        )
        let aloneStore = AloneTimeLocalStore(
            baseDirectory: tempRoot,
            defaults: testDefaults,
            selfPeerId: "self-user",
            timeZoneProvider: { utc },
            clockMs: { fixedNowMs }
        )
        let mirrorVault = MirrorLocalVault(
            vaultDirectory: mirrorDir,
            giftExportDirectory: mirrorGifts
        )
        let broadcastsStore = BroadcastsLocalStore(
            baseDirectory: tempRoot,
            defaults: testDefaults,
            selfUserId: "self-user",
            selfDisplayName: "You",
            timeZoneProvider: { utc },
            clockMs: { fixedNowMs }
        )
        let shell = SpatialShellCoordinator(
            meStore: meStore,
            aloneTimeStore: aloneStore,
            mirrorVault: mirrorVault,
            broadcastsStore: broadcastsStore,
            initialAuthTier: authTier
        )
        try body(
            SpatialTestHarness(
                shell: shell,
                tempRoot: tempRoot,
                mirrorDir: mirrorDir,
                testDefaults: testDefaults
            )
        )
    }

    func testBoundedSpatialFloorsExposeOnlyLiveAltitudesWithZeroPlus2OrPlus3Overflow() throws {
        try withCoordinator { harness in
            let shell = harness.shell
            XCTAssertEqual(SpatialFloor.allCases.count, 6)
            XCTAssertEqual(SpatialFloor.allCases.map(\.altitude), [-3.0, -2.0, -1.0, 0.0, 0.5, 1.0])
            XCTAssertEqual(shell.currentFloor, .zeroChats)
            XCTAssertFalse(shell.usesTopPullDownSearch)

            shell.stepFloorVertically(deltaRank: 1)
            XCTAssertEqual(shell.currentFloor, .plus05Horizon)
            XCTAssertEqual(shell.horizonExpandFraction, 1.0, accuracy: 0.0001)

            shell.stepFloorVertically(deltaRank: 1)
            XCTAssertEqual(shell.currentFloor, .plus1Broadcasts)

            // Stepping or pulling above +1 clamps strictly at +1 Broadcasts (zero +2/+3 exposure).
            shell.stepFloorVertically(deltaRank: 5)
            XCTAssertEqual(shell.currentFloor, .plus1Broadcasts)
            XCTAssertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt: 260,
                    flingVelocityPtPerSec: 1_200,
                    gestureStartedAtTop: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .plus1Broadcasts)

            shell.stepFloorVertically(deltaRank: -1)
            XCTAssertEqual(shell.currentFloor, .plus05Horizon)
            shell.stepFloorVertically(deltaRank: -1)
            XCTAssertEqual(shell.currentFloor, .zeroChats)
            shell.stepFloorVertically(deltaRank: -1)
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            shell.stepFloorVertically(deltaRank: -1)
            XCTAssertEqual(shell.currentFloor, .minus2RoutineSounds)
            shell.stepFloorVertically(deltaRank: -5)
            XCTAssertEqual(shell.currentFloor, .minus3PrivacyAccount)

            // Pulling UP (-220) on Floor -3 strictly clamps at -3 Privacy & Account.
            XCTAssertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt: -220,
                    flingVelocityPtPerSec: -900,
                    gestureStartedAtTop: false,
                    gestureStartedAtBottom: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .minus3PrivacyAccount)

            // Pulling DOWN (+220) at top ascends -3 -> -2 -> -1 -> 0.
            XCTAssertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt: 220,
                    flingVelocityPtPerSec: 900,
                    gestureStartedAtTop: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .minus2RoutineSounds)
            XCTAssertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt: 220,
                    flingVelocityPtPerSec: 900,
                    gestureStartedAtTop: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .minus1Me)

            // Scrolled down inside Me (isAtTop = false): pulling DOWN scrolls notes, never exits.
            shell.onTopPullChanged(pullDistancePt: 120, gestureStartedAtTop: false)
            XCTAssertEqual(shell.meExitPullFraction, 0, accuracy: 0.001)
            XCTAssertFalse(
                shell.onTopPullReleaseFromMe(
                    pullDownPt: 120,
                    flingVelocityPtPerSec: 900,
                    isAtTop: false
                )
            )
            XCTAssertEqual(shell.currentFloor, .minus1Me)

            // Pulling DOWN (+220) at top ascends back to Floor 0 Chats.
            shell.onTopPullChanged(pullDistancePt: 34, gestureStartedAtTop: true)
            XCTAssertEqual(shell.meExitPullFraction, 0.5, accuracy: 0.001)
            XCTAssertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt: 220,
                    flingVelocityPtPerSec: 900,
                    gestureStartedAtTop: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .zeroChats)
            XCTAssertEqual(shell.meExitPullFraction, 0, accuracy: 0.001)
        }
    }

    func testFloorMinus1TopPullPolicyAndAllSixVerticalTransitionsObeyLockedScrollLaw() throws {
        try withCoordinator { harness in
            let shell = harness.shell

            // 1. Pull DOWN past threshold at top ascends -1 -> 0.
            XCTAssertTrue(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt: SpatialFloorTransitionEngine.meExitSnapDistancePt,
                    flingVelocityPtPerSec: 0,
                    isAtTop: true
                )
            )
            XCTAssertTrue(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt: 24,
                    flingVelocityPtPerSec: 650,
                    isAtTop: true
                )
            )
            XCTAssertTrue(
                SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                    dxPt: 12,
                    dyPt: 72,
                    isAtTop: true
                )
            )

            // 2. Pull DOWN when scrolled down inside Me (isAtTop = false) stays on -1.
            XCTAssertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt: 120,
                    flingVelocityPtPerSec: 900,
                    isAtTop: false
                )
            )
            XCTAssertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                    dxPt: 0,
                    dyPt: 120,
                    isAtTop: false
                )
            )

            // 3. Pull UP (scrolling down into Me notes, dy < 0) NEVER exits Floor -1.
            XCTAssertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt: -72,
                    flingVelocityPtPerSec: -900,
                    isAtTop: true
                )
            )
            XCTAssertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                    dxPt: 0,
                    dyPt: -72,
                    isAtTop: true
                )
            )

            // 4. Small pull DOWN below threshold (e.g. 24pt slow drag) stays on -1.
            XCTAssertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt: 24,
                    flingVelocityPtPerSec: 120,
                    isAtTop: true
                )
            )
            XCTAssertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                    dxPt: 0,
                    dyPt: 40,
                    isAtTop: true
                )
            )

            // Side-room and horizontal dominance guards.
            XCTAssertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt: 120,
                    flingVelocityPtPerSec: 900,
                    isAtTop: true,
                    sideRoom: .leadingMirror
                )
            )
            XCTAssertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                    dxPt: 90,
                    dyPt: 60,
                    isAtTop: true
                )
            )
            XCTAssertFalse(SpatialFloorTransitionEngine.shouldStepMinus1Horizontal(dxPt: 75, dyPt: 120))
            XCTAssertTrue(SpatialFloorTransitionEngine.shouldStepMinus1Horizontal(dxPt: 84, dyPt: 10))
            XCTAssertTrue(SpatialFloorTransitionEngine.shouldStepMinus1Horizontal(dxPt: -84, dyPt: -10))

            // 5. All 6 adjacent transitions obey one consistent sign law.
            XCTAssertEqual(
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor: .minus1Me, pullDistancePt: 90, flingVelocityPtPerSec: 200, isAtTop: true
                ),
                .zeroChats
            )
            XCTAssertEqual(
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor: .zeroChats, pullDistancePt: 96, flingVelocityPtPerSec: 200, isAtTop: true
                ),
                .plus05Horizon
            )
            XCTAssertEqual(
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor: .plus05Horizon, pullDistancePt: 96, flingVelocityPtPerSec: 200, isAtTop: true
                ),
                .plus1Broadcasts
            )
            XCTAssertEqual(
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor: .plus1Broadcasts, pullDistancePt: -96, flingVelocityPtPerSec: -200,
                    isAtBottom: true
                ),
                .plus05Horizon
            )
            XCTAssertEqual(
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor: .plus05Horizon, pullDistancePt: -96, flingVelocityPtPerSec: -200,
                    isAtBottom: true
                ),
                .zeroChats
            )
            XCTAssertEqual(
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor: .zeroChats, pullDistancePt: -96, flingVelocityPtPerSec: -200,
                    isAtBottom: true
                ),
                .minus1Me
            )

            // Verify coordinator rejects pulling UP on Floor -1 and honors pulling DOWN at top.
            shell.jumpToMe()
            XCTAssertFalse(
                shell.onTopPullReleaseFromMe(pullDownPt: -96, flingVelocityPtPerSec: -800, isAtTop: true)
            )
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertFalse(
                shell.onTopPullReleaseFromMe(pullDownPt: 24, flingVelocityPtPerSec: 100, isAtTop: true)
            )
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertTrue(
                shell.onTopPullReleaseFromMe(pullDownPt: 72, flingVelocityPtPerSec: 200, isAtTop: true)
            )
            XCTAssertEqual(shell.currentFloor, .zeroChats)
        }
    }

    func testContinuousPullDownUnfoldsHorizonAndPromotesToBroadcastsWithParcelGate() throws {
        try withCoordinator { harness in
            let shell = harness.shell

            // Sub-detent pull (< 35% of 240pt = 84pt) interpolates smoothly then snaps back to 0.
            shell.onTopPullChanged(pullDistancePt: 60, gestureStartedAtTop: true, riverScrollOffsetPt: 0)
            XCTAssertEqual(shell.horizonExpandFraction, 0.25, accuracy: 0.001)
            XCTAssertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt: 60,
                    flingVelocityPtPerSec: 120,
                    gestureStartedAtTop: true,
                    riverScrollOffsetPt: 0
                )
            )
            XCTAssertEqual(shell.currentFloor, .zeroChats)
            XCTAssertEqual(shell.horizonExpandFraction, 0, accuracy: 0.001)

            // >= 35% pull (90pt >= 84pt) unfolds cleanly to Floor +0.5 Horizon.
            shell.onTopPullChanged(pullDistancePt: 90, gestureStartedAtTop: true, riverScrollOffsetPt: 0)
            XCTAssertGreaterThanOrEqual(shell.horizonExpandFraction, 0.37)
            XCTAssertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt: 90,
                    flingVelocityPtPerSec: 200,
                    gestureStartedAtTop: true,
                    riverScrollOffsetPt: 0
                )
            )
            XCTAssertEqual(shell.currentFloor, .plus05Horizon)
            XCTAssertEqual(shell.horizonExpandFraction, 1.0, accuracy: 0.001)

            // Open First-Friday Parcel gates accidental promotion until dismissed.
            let parcel = HorizonParcelSpec(
                parcelId: "parcel-2026-12",
                sequenceNumber: 1,
                title: "Winter Walkie Drop",
                cards: [
                    HorizonParcelCardSpec(
                        cardId: "card-walkie",
                        title: "Express Walkie",
                        prompt: "Swipe right to talk.",
                        sandboxKind: .walkieSquelchPuck
                    )
                ]
            )
            shell.mountFirstFridayParcel(parcel)
            shell.unwrapParcel(reduceMotion: false)
            XCTAssertTrue(shell.parcelSession.isMountedInHorizon && shell.parcelSession.isUnwrapOpen)

            XCTAssertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt: 120,
                    flingVelocityPtPerSec: 800,
                    gestureStartedAtTop: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .plus05Horizon)

            shell.dismissParcelPermanently()
            XCTAssertFalse(shell.parcelSession.isMountedInHorizon)

            XCTAssertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt: 110,
                    flingVelocityPtPerSec: 400,
                    gestureStartedAtTop: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .plus1Broadcasts)

            XCTAssertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt: -100,
                    flingVelocityPtPerSec: -300,
                    gestureStartedAtTop: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .plus05Horizon)
            XCTAssertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt: -100,
                    flingVelocityPtPerSec: -300,
                    gestureStartedAtTop: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .zeroChats)
            XCTAssertEqual(shell.horizonExpandFraction, 0, accuracy: 0.001)
        }
    }

    func testNonTopScrollAndActiveOmnibarSearchNeverHijackHorizonPullDown() throws {
        try withCoordinator { harness in
            let shell = harness.shell

            shell.onRiverScroll(scrollOffsetPt: 140)
            XCTAssertEqual(shell.horizonSnapshot.stage, .compacted0x)
            XCTAssertEqual(shell.horizonSnapshot.headerHeightPt, LivingHorizonPhysics.height0xPt)

            shell.onTopPullChanged(pullDistancePt: 150, gestureStartedAtTop: false)
            XCTAssertEqual(shell.horizonExpandFraction, 0, accuracy: 0.001)
            XCTAssertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt: 150,
                    flingVelocityPtPerSec: 900,
                    gestureStartedAtTop: false
                )
            )
            XCTAssertEqual(shell.currentFloor, .zeroChats)

            shell.onRiverScroll(scrollOffsetPt: 0)
            shell.updateSearchQuery("matcha")
            XCTAssertEqual(shell.omnibar.query, "matcha")
            shell.onTopPullChanged(pullDistancePt: 160, gestureStartedAtTop: true, riverScrollOffsetPt: 0)
            XCTAssertEqual(shell.horizonExpandFraction, 0, accuracy: 0.001)
            XCTAssertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt: 160,
                    flingVelocityPtPerSec: 950,
                    gestureStartedAtTop: true,
                    riverScrollOffsetPt: 0
                )
            )
            XCTAssertEqual(shell.currentFloor, .zeroChats)

            XCTAssertTrue(shell.handleBackPress())
            XCTAssertEqual(shell.inboxSearchQuery, "")
            XCTAssertEqual(shell.omnibar.query, "")
            XCTAssertFalse(shell.handleBackPress())
        }
    }

    func testBottomUpPullAndOneTapMeJumpPreserveScrollDepthAndIsolateMirrorDrags() throws {
        try withCoordinator { harness in
            let shell = harness.shell

            shell.onRiverScroll(scrollOffsetPt: 2_400)
            shell.jumpToMe()
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertEqual(shell.minus1SideRoom, .centerMe)
            shell.jumpToChats()
            XCTAssertEqual(shell.currentFloor, .zeroChats)
            XCTAssertEqual(shell.horizonSnapshot.riverScrollOffsetPt, 2_400)

            XCTAssertFalse(
                shell.onBottomUpPullReleaseToMe(pullUpDistancePt: 40, flingVelocityPtPerSec: -120)
            )
            XCTAssertEqual(shell.currentFloor, .zeroChats)

            XCTAssertTrue(
                shell.onBottomUpPullReleaseToMe(pullUpDistancePt: 96, flingVelocityPtPerSec: -700)
            )
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertEqual(shell.minus1SideRoom, .centerMe)

            // LTR transitions: -90 -> Alone Time, +90 -> Center Me, +90 -> Mirror.
            XCTAssertEqual(shell.stepMinus1Horizontal(dxPt: -90, isRtl: false), .trailingAloneTime)
            XCTAssertEqual(shell.stepMinus1Horizontal(dxPt: 90, isRtl: false), .centerMe)
            XCTAssertEqual(shell.stepMinus1Horizontal(dxPt: 90, isRtl: false), .leadingMirror)

            // 2D Mirror canvas drag isolation.
            XCTAssertEqual(shell.stepMinus1Horizontal(dxPt: -320, isRtl: false), .leadingMirror)
            XCTAssertEqual(shell.stepMinus1Horizontal(dxPt: 320, isRtl: true), .leadingMirror)
            XCTAssertTrue(shell.handleBackPress())
            XCTAssertEqual(shell.minus1SideRoom, .centerMe)

            // RTL mirroring.
            XCTAssertEqual(shell.stepMinus1Horizontal(dxPt: 90, isRtl: true), .trailingAloneTime)
            XCTAssertEqual(shell.stepMinus1Horizontal(dxPt: -90, isRtl: true), .centerMe)
            XCTAssertEqual(shell.stepMinus1Horizontal(dxPt: -90, isRtl: true), .leadingMirror)
            shell.returnToCenterMe()
            XCTAssertTrue(shell.handleBackPress())
            XCTAssertEqual(shell.currentFloor, .zeroChats)
        }
    }

    func testAllNineCapabilityAtlasDestinationsAndOmnibarRoutesJumpDirectlyToLiveSurfaces() throws {
        try withCoordinator { harness in
            let shell = harness.shell
            shell.routeAtlasDestination(.me)
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertEqual(shell.minus1SideRoom, .centerMe)

            shell.routeAtlasDestination(.mirror)
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertEqual(shell.minus1SideRoom, .leadingMirror)

            shell.routeAtlasDestination(.aloneTime)
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertEqual(shell.minus1SideRoom, .trailingAloneTime)

            shell.routeAtlasDestination(.broadcasts)
            XCTAssertEqual(shell.currentFloor, .plus1Broadcasts)

            shell.routeAtlasDestination(.appThemes)
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertEqual(shell.minus1SideRoom, .centerMe)
            XCTAssertTrue(shell.meStore.isThemePickerOpen)
            shell.meStore.dismissThemePicker()

            let expectedAux: [(HorizonAtlasDestination, SpatialAuxiliaryDestination)] = [
                (.grammar, .grammar),
                (.customSounds, .customSounds),
                (.etiquette, .etiquette),
                (.shareTarget, .shareTarget)
            ]
            for (atlasDest, auxDest) in expectedAux {
                shell.routeAtlasDestination(atlasDest)
                XCTAssertEqual(shell.consumePendingAuxiliaryDestination(), auxDest)
                XCTAssertNil(shell.consumePendingAuxiliaryDestination())
            }

            shell.executeOmnibarCommandInMe("set downtime 23:00 to 07:00")
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertNotNil(shell.meStore.vaultState.routineWindows[.downtime])
            XCTAssertEqual(shell.meStore.undoDepth, 1)

            shell.jumpToChats()
            shell.saveOmnibarNoteToMe("buy ceremonial matcha")
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertTrue(
                shell.meStore.vaultState.journalEntries.contains { $0.contains("ceremonial matcha") }
            )

            shell.openOmnibarPeerChat("peer-alex")
            XCTAssertEqual(shell.currentFloor, .zeroChats)
            XCTAssertEqual(shell.consumePendingOpenPeerId(), "peer-alex")

            shell.openOmnibarWayfinder("wayfind shibuya station")
            XCTAssertEqual(shell.consumePendingAuxiliaryDestination(), .wayfinder)
            XCTAssertEqual(shell.pendingWayfinderQuery, "wayfind shibuya station")
        }
    }

    func testSignedOutAndGuestStarterTiersEnforceSpatialGuardsCleanly() throws {
        try withCoordinator { harness in
            let shell = harness.shell

            shell.syncAuthTier(userId: nil, isGuest: false)
            XCTAssertEqual(shell.authTier, .signedOut)
            shell.jumpToMe()
            XCTAssertEqual(shell.currentFloor, .zeroChats)
            XCTAssertEqual(shell.consumePendingAuxiliaryDestination(), .guestClaimAccount)

            XCTAssertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt: 180,
                    flingVelocityPtPerSec: 950,
                    gestureStartedAtTop: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .zeroChats)

            shell.syncAuthTier(userId: "guest:1234", isGuest: true)
            XCTAssertEqual(shell.authTier, .guestStarter)

            shell.jumpToMe(sideRoom: .trailingAloneTime)
            XCTAssertEqual(shell.currentFloor, .minus1Me)
            XCTAssertEqual(shell.minus1SideRoom, .trailingAloneTime)

            shell.unfoldToHorizon()
            XCTAssertEqual(shell.currentFloor, .plus05Horizon)
            XCTAssertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt: 140,
                    flingVelocityPtPerSec: 850,
                    gestureStartedAtTop: true
                )
            )
            XCTAssertEqual(shell.currentFloor, .plus05Horizon)
            XCTAssertEqual(shell.consumePendingAuxiliaryDestination(), .guestClaimAccount)

            shell.routeAtlasDestination(.grammar)
            XCTAssertEqual(shell.consumePendingAuxiliaryDestination(), .grammar)

            for restricted in [
                HorizonAtlasDestination.broadcasts,
                .customSounds,
                .etiquette,
                .shareTarget
            ] {
                shell.routeAtlasDestination(restricted)
                XCTAssertEqual(shell.consumePendingAuxiliaryDestination(), .guestClaimAccount)
            }
        }
    }

    func testSignOutAndAccountDeletionResetFloorToZeroAndWipeAllFourLocalSpatialStores() throws {
        try withCoordinator { harness in
            let shell = harness.shell
            let mirrorDir = harness.mirrorDir
            let tempRoot = harness.tempRoot
            let testDefaults = harness.testDefaults
            let nowMs: Int64 = 1_798_200_000_000

            shell.meStore.selectTheme(.warmEspresso, nowMs: nowMs)
            _ = shell.meStore.processTurn("note: secret private journal entry", nowMs: nowMs)
            XCTAssertFalse(shell.meStore.timeline.isEmpty)

            _ = shell.aloneTimeStore.startSession(preset: .minutes45, nowMs: nowMs)
            XCTAssertTrue(shell.aloneTimeStore.sessionState.phase.isSanctuaryActive)

            let customMirror = try shell.mirrorVault.saveActiveIdentity(
                MirrorIdentityDescriptor(
                    version: MirrorPolicy.schemaVersion,
                    revision: 2,
                    mode: .avatar,
                    speciesId: "moon_bear"
                )
            )
            XCTAssertEqual(customMirror.speciesId, "moon_bear")
            XCTAssertTrue(FileManager.default.fileExists(atPath: mirrorDir.path))

            let broadcastEnv = BroadcastInnerEnvelope(
                broadcastId: "11111111-2222-4333-8444-555555555555",
                sentAtMs: nowMs,
                expiresAtMs: nowMs + Int64(BroadcastsPolicy.defaultTtlSeconds) * 1_000,
                audienceSubsetId: "circle.close",
                keyEpoch: 1,
                content: .statusNote(StatusNotePayload(text: "Warm tea on the balcony"))
            )
            XCTAssertTrue(
                shell.broadcastsStore.ingestDecryptedRecord(
                    DecryptedBroadcastRecord(
                        authenticatedSenderId: "peer-alex",
                        senderDisplayName: "Alex Rivera",
                        envelope: broadcastEnv,
                        receivedAtMs: nowMs,
                        isSeen: false
                    ),
                    nowMs: nowMs
                )
            )
            XCTAssertEqual(shell.broadcastsStore.localState.activePayloads.count, 1)

            shell.openBroadcasts(focusedSenderId: "peer-alex")
            XCTAssertEqual(shell.focusedBroadcastSenderId, "peer-alex")
            shell.dismissContextualRitualMoment("2026-12-25:morning_sunrise")
            shell.completeContextualRitualMoment("2026-12-25:goodnight_lantern")
            XCTAssertTrue(shell.dismissedRitualMomentKeys.contains("2026-12-25:morning_sunrise"))
            XCTAssertTrue(shell.completedRitualMomentKeys.contains("2026-12-25:goodnight_lantern"))
            shell.updateSearchQuery("balcony")
            XCTAssertEqual(shell.currentFloor, .plus1Broadcasts)

            shell.resetForSignOutOrErasure(
                baseDirectory: tempRoot,
                defaults: testDefaults,
                isAccountDeletion: true
            )

            XCTAssertNil(shell.focusedBroadcastSenderId)
            XCTAssertTrue(shell.dismissedRitualMomentKeys.isEmpty)
            XCTAssertTrue(shell.completedRitualMomentKeys.isEmpty)

            XCTAssertEqual(shell.currentFloor, .zeroChats)
            XCTAssertEqual(shell.minus1SideRoom, .centerMe)
            XCTAssertEqual(shell.horizonExpandFraction, 0, accuracy: 0.001)
            XCTAssertEqual(shell.inboxSearchQuery, "")
            XCTAssertEqual(shell.omnibar.query, "")

            XCTAssertTrue(shell.meStore.timeline.isEmpty)
            XCTAssertEqual(shell.meStore.activeTheme, .guavaCream)
            XCTAssertFalse(shell.aloneTimeStore.sessionState.phase.isSanctuaryActive)
            XCTAssertNil(shell.mirrorVault.state.activeIdentity)
            XCTAssertTrue(shell.broadcastsStore.localState.activePayloads.isEmpty)

            XCTAssertFalse(
                FileManager.default.fileExists(
                    atPath: tempRoot.appendingPathComponent(MeSpaceStore.directoryName).path
                )
            )
            XCTAssertFalse(
                FileManager.default.fileExists(
                    atPath: tempRoot.appendingPathComponent(AloneTimeLocalStore.directoryName).path
                )
            )
            XCTAssertFalse(FileManager.default.fileExists(atPath: mirrorDir.path))
            XCTAssertFalse(
                FileManager.default.fileExists(
                    atPath: tempRoot.appendingPathComponent(BroadcastsLocalStore.directoryName).path
                )
            )
        }
    }

    func testHomeHorizonHeaderPolicyAndPullDownAscent() throws {
        XCTAssertFalse(HomeHorizonHeaderPolicy.showGlobalLanguagePicker)
        XCTAssertFalse(HomeHorizonHeaderPolicy.shouldShowGlobalLanguagePicker())
        XCTAssertFalse(HomeHorizonHeaderPolicy.shouldShowSettingsGlobalLanguageValue())

        XCTAssertTrue(
            HomeHorizonHeaderPolicy.shouldUseFullBleedHeader(
                spatialActive: true, searching: false, selectionMode: false))
        XCTAssertFalse(
            HomeHorizonHeaderPolicy.shouldUseFullBleedHeader(
                spatialActive: false, searching: false, selectionMode: false))
        XCTAssertFalse(
            HomeHorizonHeaderPolicy.shouldUseFullBleedHeader(
                spatialActive: true, searching: true, selectionMode: false))
        XCTAssertFalse(
            HomeHorizonHeaderPolicy.shouldUseFullBleedHeader(
                spatialActive: true, searching: false, selectionMode: true))

        XCTAssertFalse(HomeHorizonHeaderPolicy.shouldExpandFromTap(hitFloatingChrome: true))
        XCTAssertTrue(HomeHorizonHeaderPolicy.shouldExpandFromTap(hitFloatingChrome: false))
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopSafeAreaInset(windowTopInset: 0), 0,
            "Landscape 0pt top safe area must never stay stuck at portrait height"
        )
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopSafeAreaInset(windowTopInset: 59), 59)
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopSafeAreaInset(windowTopInset: nil),
            HomeHorizonHeaderPolicy.currentWindowTopSafeAreaInset())
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopSafeAreaInset(windowTopInset: 47, explicitTopInset: 0), 0)
        // Status-bar scrim adapts cleanly to Light Mode daylight, Light Mode dark skies, and Dark Mode.
        let dayLum = HomeHorizonHeaderPolicy.relativeLuminance(argb: 0xFFD7_E5E3)
        let dawnLum = HomeHorizonHeaderPolicy.relativeLuminance(argb: 0xFF6B_5978)
        let goldLum = HomeHorizonHeaderPolicy.relativeLuminance(argb: 0xFF8C_5368)
        let twilLum = HomeHorizonHeaderPolicy.relativeLuminance(argb: 0xFF28_1F31)
        XCTAssertEqual(dayLum, 0.76, accuracy: 0.02)
        XCTAssertEqual(dawnLum, 0.116, accuracy: 0.01)
        XCTAssertEqual(goldLum, 0.128, accuracy: 0.01)
        XCTAssertEqual(twilLum, 0.017, accuracy: 0.01)
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopScrim(darkTheme: false, skyZenithLuminance: dayLum),
            .none,
            "Light Mode bright daylight sky must use zero darkening scrim"
        )
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopScrim(darkTheme: false, skyZenithLuminance: dawnLum),
            .lightMist(alpha: HomeHorizonHeaderPolicy.headerLightMistTopAlpha)
        )
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopScrim(darkTheme: false, skyZenithLuminance: goldLum),
            .lightMist(alpha: HomeHorizonHeaderPolicy.headerLightMistTopAlpha)
        )
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopScrim(darkTheme: false, skyZenithLuminance: twilLum),
            .lightMist(alpha: HomeHorizonHeaderPolicy.headerLightMistTopAlpha)
        )
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopScrim(darkTheme: true, skyZenithLuminance: dayLum),
            .dark(alpha: HomeHorizonHeaderPolicy.headerScrimTopAlpha)
        )
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopScrim(darkTheme: true, skyZenithLuminance: twilLum),
            .dark(alpha: HomeHorizonHeaderPolicy.headerScrimTopAlpha)
        )
        // Light mist must hold full alpha across the entire status-bar inset on SE, notch, and
        // Dynamic Island so dark status-bar glyphs clear WCAG AA 4.5:1 even over Twilight skies.
        for inset: CGFloat in [20, 47, 59] {
            let stops = HomeHorizonHeaderPolicy.lightMistGradientStops(
                alpha: HomeHorizonHeaderPolicy.headerLightMistTopAlpha,
                topInset: inset
            )
            XCTAssertEqual(stops.count, 3)
            XCTAssertEqual(stops[0].location, 0, accuracy: 0.0001)
            XCTAssertEqual(
                stops[1].location,
                Double(inset / (inset + HomeHorizonHeaderPolicy.headerLightMistHeightPt)),
                accuracy: 0.0001
            )
            XCTAssertEqual(stops[2].location, 1, accuracy: 0.0001)
            XCTAssertEqual(stops[0].color, stops[1].color)
        }
        let landscapeStops = HomeHorizonHeaderPolicy.lightMistGradientStops(
            alpha: HomeHorizonHeaderPolicy.headerLightMistTopAlpha,
            topInset: 0
        )
        XCTAssertEqual(landscapeStops.count, 2)
        XCTAssertEqual(landscapeStops[0].location, 0, accuracy: 0.0001)
        XCTAssertEqual(landscapeStops[1].location, 1, accuracy: 0.0001)

        try withCoordinator { harness in
            let shell = harness.shell
            XCTAssertEqual(shell.currentFloor, .zeroChats)
            shell.onTopPullChanged(pullDistancePt: 110, gestureStartedAtTop: true, riverScrollOffsetPt: 0)
            XCTAssertGreaterThan(shell.horizonExpandFraction, 0.3)
            XCTAssertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt: 110, flingVelocityPtPerSec: 330,
                    gestureStartedAtTop: true, riverScrollOffsetPt: 0, reduceMotion: false))
            XCTAssertEqual(shell.currentFloor, .plus05Horizon)

            XCTAssertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt: 180, flingVelocityPtPerSec: 540,
                    gestureStartedAtTop: true, riverScrollOffsetPt: 0, reduceMotion: false))
            XCTAssertEqual(shell.currentFloor, .plus1Broadcasts)

            shell.stepDownFromBroadcasts()
            XCTAssertEqual(shell.currentFloor, .plus05Horizon)
            shell.jumpToChats()
            XCTAssertEqual(shell.currentFloor, .zeroChats)
        }
    }

    func testHorizonPanOffsetPersistsAcrossFloor0AndPlus05AndResetsOnSignOut() throws {
        try withCoordinator { harness in
            let shell = harness.shell
            XCTAssertEqual(shell.horizonPanOffsetPt, 0, accuracy: 0.0001)

            // Pan from NYC to Tokyo on Floor 0.
            shell.updateHorizonPanOffset(640.5)
            XCTAssertEqual(shell.horizonPanOffsetPt, 640.5, accuracy: 0.0001)

            // Expand to Floor +0.5 -> stays on Tokyo.
            shell.unfoldToHorizon()
            XCTAssertEqual(shell.currentFloor, .plus05Horizon)
            XCTAssertEqual(shell.horizonPanOffsetPt, 640.5, accuracy: 0.0001)

            // Pan further on Floor +0.5 and return to Floor 0 -> preserved.
            shell.updateHorizonPanOffset(1024)
            shell.jumpToChats()
            XCTAssertEqual(shell.currentFloor, .zeroChats)
            XCTAssertEqual(shell.horizonPanOffsetPt, 1024, accuracy: 0.0001)

            // Non-finite input sanitizes to 0.
            shell.updateHorizonPanOffset(.nan)
            XCTAssertEqual(shell.horizonPanOffsetPt, 0, accuracy: 0.0001)

            // Sign-out / erasure strictly resets pan offset to 0.
            shell.updateHorizonPanOffset(312)
            shell.resetForSignOutOrErasure(
                baseDirectory: harness.tempRoot,
                defaults: harness.testDefaults
            )
            XCTAssertEqual(shell.horizonPanOffsetPt, 0, accuracy: 0.0001)

            // Signed-out tier sync also clears pan offset.
            shell.updateHorizonPanOffset(220)
            shell.syncAuthTier(userId: nil, isGuest: false)
            XCTAssertEqual(shell.horizonPanOffsetPt, 0, accuracy: 0.0001)
        }
    }

    func testGrammarAtlasTileRoutesToGrammarLabOrderingAll65Languages() throws {
        try withCoordinator { harness in
            let shell = harness.shell
            shell.routeAtlasDestination(.grammar)
            XCTAssertEqual(shell.consumePendingAuxiliaryDestination(), .grammar)

            let ordered = GrammarLabView.orderedLanguages(
                targetLanguage: "ja",
                knownLanguage: "en",
                installedCodes: ["de", "ar"]
            )
            XCTAssertEqual(ordered.count, GrammarLanguage.allCases.count)
            XCTAssertEqual(Set(ordered), Set(GrammarLanguage.allCases))
            XCTAssertEqual(ordered.prefix(4).map(\.rawValue), ["ja", "ar", "de", "en"])
            XCTAssertNotEqual(GrammarLabView.localizedName(for: "ja"), "JA")
            XCTAssertFalse(GrammarLabView.localizedName(for: "mt").isEmpty)
            XCTAssertNotEqual(
                GrammarLabView.localizedName(for: "mt"),
                GrammarLabView.localizedName(for: "en")
            )

            // Active language selected from the 65-item menu must always pin to the front of the chip rail.
            let pinned = GrammarLabView.orderedLanguages(
                targetLanguage: "ja",
                knownLanguage: "en",
                installedCodes: ["de", "ar"],
                activeLanguage: "mt"
            )
            XCTAssertEqual(pinned.first, .mt)

            // Every single one of the 65 GrammarLanguage cases (including Norwegian `nb` -> `no`)
            // must resolve to a non-empty bundled sample sentence.
            XCTAssertFalse(
                GrammarLabView.defaultSampleText(for: GrammarLanguage.nb.rawValue).isEmpty,
                "Norwegian (nb) must map to bundled 'no' sample sentence"
            )
            XCTAssertNotEqual(
                GrammarLabView.defaultSampleText(for: GrammarLanguage.nb.rawValue),
                GrammarLabView.defaultSampleText(for: GrammarLanguage.en.rawValue),
                "Norwegian (nb) must load its native Norwegian example, not English fallback"
            )
            for lang in GrammarLanguage.allCases {
                let sample = GrammarLabView.defaultSampleText(for: lang.rawValue)
                XCTAssertFalse(sample.isEmpty, "Missing sample text for grammar language \(lang.rawValue)")
            }
        }
    }
}
