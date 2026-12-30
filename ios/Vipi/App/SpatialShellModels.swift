import CoreGraphics
import Foundation
import VipiCore

/// Bounded live vertical altitudes of Vipi's Root Spatial Shell
/// (`-3 ↔ -2 ↔ -1 ↔ 0 ↔ +0.5 ↔ +1`).
enum SpatialFloor: String, CaseIterable, Equatable, Hashable, Sendable {
    case minus3PrivacyAccount = "floor_minus_3_privacy_account"
    case minus2RoutineSounds = "floor_minus_2_routine_sounds"
    case minus1Me = "floor_minus_1_me"
    case zeroChats = "floor_0_chats"
    case plus05Horizon = "floor_plus_0_5_horizon"
    case plus1Broadcasts = "floor_plus_1_broadcasts"

    static let minRank = -3
    static let maxRank = 2

    var rank: Int {
        switch self {
        case .minus3PrivacyAccount: -3
        case .minus2RoutineSounds: -2
        case .minus1Me: -1
        case .zeroChats: 0
        case .plus05Horizon: 1
        case .plus1Broadcasts: 2
        }
    }

    var altitude: Double {
        switch self {
        case .minus3PrivacyAccount: -3.0
        case .minus2RoutineSounds: -2.0
        case .minus1Me: -1.0
        case .zeroChats: 0.0
        case .plus05Horizon: 0.5
        case .plus1Broadcasts: 1.0
        }
    }

    var isUnderground: Bool {
        rank < 0
    }

    static func fromRankClamped(_ rank: Int) -> SpatialFloor {
        switch min(max(rank, minRank), maxRank) {
        case -3: .minus3PrivacyAccount
        case -2: .minus2RoutineSounds
        case -1: .minus1Me
        case 0: .zeroChats
        case 1: .plus05Horizon
        default: .plus1Broadcasts
        }
    }
}

/// Horizontal rooms on Floor `-1` (`[ Mirror Studio ] ← [ {user name} ] → [ Alone Time ]`).
enum FloorMinus1SideRoom: String, CaseIterable, Equatable, Hashable, Sendable {
    case leadingMirror = "mirror"
    case centerMe = "me"
    case trailingAloneTime = "alone_time"
}

/// Authentication tier governing guest-mode & signed-out spatial guards.
enum SpatialAuthTier: String, Equatable, Hashable, Sendable {
    case signedOut = "signed_out"
    case guestStarter = "guest_starter"
    case fullAccount = "full_account"
}

/// Host screens/full-screen flows triggered in 1 tap from the Omnibar or Underground floors.
enum SpatialAuxiliaryDestination: String, Equatable, Hashable, Identifiable, Sendable {
    case grammar = "grammar"
    case customSounds = "custom_sounds"
    case etiquette = "etiquette"
    case shareTarget = "share_target"
    case settings = "settings"
    case backup = "backup"
    case guestClaimAccount = "guest_claim_account"
    case wayfinder = "wayfinder"

    var id: String { rawValue }
}

/// Pure directional scroll policy enforcing the locked Spatial Floor Bidirectional Scroll Law:
/// `+1 (Broadcasts) ↑ +0.5 (Living Horizon) ↑ 0 (Chats) ↓ -1 ({user name}) ↓ -2 (Routine & Sounds) ↓ -3 (Privacy & Account)`.
///
/// - Pull DOWN (`dyPt > 0`, at top of floor) ascends UP one altitude (`-3 → -2 → -1 → 0 → +0.5 → +1`).
/// - Pull UP (`dyPt < 0`, at bottom of floor) descends DOWN one altitude (`+1 → +0.5 → 0 → -1 → -2 → -3`).
enum SpatialFloorTransitionEngine {
    static let meExitSnapDistancePt = 68
    static let meExitFlingMinPullPt = 24
    static let meExitFlingVelocityPtPerSec = LivingHorizonPhysics.flingVelocityPtPerSec
    static let meTopScrollTolerancePt = 4
    static let horizontalSwipeMinPt = 72
    static let verticalDominanceRatio: CGFloat = 1.5
    static let horizontalDominanceRatio: CGFloat = 1.25

    nonisolated static func meExitPullFraction(
        pullDownPt: Int,
        isAtTop: Bool,
        sideRoom: FloorMinus1SideRoom = .centerMe
    ) -> CGFloat {
        guard sideRoom == .centerMe, isAtTop, pullDownPt > 0 else { return 0 }
        return min(max(CGFloat(pullDownPt) / CGFloat(meExitSnapDistancePt), 0), 1)
    }

    nonisolated static func undergroundEdgePullFraction(
        pullDistancePt: Int,
        isAtEdge: Bool
    ) -> CGFloat {
        guard isAtEdge, pullDistancePt != 0 else { return 0 }
        return min(max(CGFloat(abs(pullDistancePt)) / CGFloat(meExitSnapDistancePt), 0), 1)
    }

    nonisolated static func shouldExitMeByTopPullRelease(
        pullDownPt: Int,
        flingVelocityPtPerSec: Int,
        isAtTop: Bool,
        sideRoom: FloorMinus1SideRoom = .centerMe
    ) -> Bool {
        guard sideRoom == .centerMe, isAtTop, pullDownPt > 0 else { return false }
        return pullDownPt >= meExitSnapDistancePt
            || (flingVelocityPtPerSec >= meExitFlingVelocityPtPerSec
                && pullDownPt >= meExitFlingMinPullPt)
    }

    nonisolated static func shouldDescendUndergroundByBottomPullRelease(
        pullUpPt: Int,
        flingVelocityPtPerSec: Int,
        isAtBottom: Bool,
        sideRoom: FloorMinus1SideRoom = .centerMe
    ) -> Bool {
        guard sideRoom == .centerMe, isAtBottom, pullUpPt > 0 else { return false }
        return pullUpPt >= meExitSnapDistancePt
            || (flingVelocityPtPerSec <= -meExitFlingVelocityPtPerSec
                && pullUpPt >= meExitFlingMinPullPt)
    }

    nonisolated static func shouldExitMeByHeaderPullDown(
        dxPt: CGFloat,
        dyPt: CGFloat,
        isAtTop: Bool,
        sideRoom: FloorMinus1SideRoom = .centerMe,
        flingVelocityPtPerSec: Int = 0
    ) -> Bool {
        guard dyPt > 0, abs(dyPt) > abs(dxPt) * verticalDominanceRatio else { return false }
        return shouldExitMeByTopPullRelease(
            pullDownPt: Int(dyPt),
            flingVelocityPtPerSec: flingVelocityPtPerSec,
            isAtTop: isAtTop,
            sideRoom: sideRoom
        )
    }

    nonisolated static func shouldStepMinus1Horizontal(dxPt: CGFloat, dyPt: CGFloat) -> Bool {
        abs(dxPt) >= CGFloat(horizontalSwipeMinPt)
            && abs(dxPt) >= abs(dyPt) * horizontalDominanceRatio
    }

    nonisolated private static func meetsStandardThreshold(
        distancePt: Int,
        velocityPtPerSec: Int
    ) -> Bool {
        guard distancePt > 0 else { return false }
        let ratioBp = (distancePt * 10_000) / LivingHorizonPhysics.stageExpandTravelPt
        return ratioBp >= LivingHorizonPhysics.snapDetentBp
            || (velocityPtPerSec >= LivingHorizonPhysics.flingVelocityPtPerSec
                && ratioBp >= LivingHorizonPhysics.flingMinPullBp)
    }

    nonisolated static func resolveVerticalTransition(
        currentFloor: SpatialFloor,
        pullDistancePt: Int,
        flingVelocityPtPerSec: Int,
        isAtTop: Bool = true,
        isAtBottom: Bool = true,
        sideRoom: FloorMinus1SideRoom = .centerMe
    ) -> SpatialFloor? {
        if pullDistancePt > 0 {
            guard isAtTop else { return nil }
            let target = SpatialFloor.fromRankClamped(currentFloor.rank + 1)
            guard target != currentFloor else { return nil }
            let allowed: Bool
            if currentFloor.isUnderground {
                let effectiveSideRoom: FloorMinus1SideRoom = currentFloor == .minus1Me ? sideRoom : .centerMe
                allowed = shouldExitMeByTopPullRelease(
                    pullDownPt: pullDistancePt,
                    flingVelocityPtPerSec: flingVelocityPtPerSec,
                    isAtTop: isAtTop,
                    sideRoom: effectiveSideRoom
                )
            } else {
                allowed = meetsStandardThreshold(
                    distancePt: pullDistancePt, velocityPtPerSec: flingVelocityPtPerSec)
            }
            return allowed ? target : nil
        }
        if pullDistancePt < 0 {
            guard isAtBottom else { return nil }
            let target = SpatialFloor.fromRankClamped(currentFloor.rank - 1)
            guard target != currentFloor else { return nil }
            let allowed: Bool
            if currentFloor.isUnderground {
                let effectiveSideRoom: FloorMinus1SideRoom = currentFloor == .minus1Me ? sideRoom : .centerMe
                allowed = shouldDescendUndergroundByBottomPullRelease(
                    pullUpPt: -pullDistancePt,
                    flingVelocityPtPerSec: flingVelocityPtPerSec,
                    isAtBottom: isAtBottom,
                    sideRoom: effectiveSideRoom
                )
            } else {
                allowed = meetsStandardThreshold(
                    distancePt: -pullDistancePt, velocityPtPerSec: -flingVelocityPtPerSec)
            }
            return allowed ? target : nil
        }
        return nil
    }
}
