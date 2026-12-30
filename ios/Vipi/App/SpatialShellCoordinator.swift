import CoreGraphics
import Foundation
import Observation
import VipiCore

/// Shared Spatial Shell State Coordinator driving smooth continuous transitions across
/// `Floor -1` (`"Me"` `← Mirror` | `Alone Time →`), `Floor 0` (`Chat List` + Omnibar),
/// `Floor +0.5` (`Living Horizon` + Parcel), and `Floor +1` (`Broadcasts & Daily Rituals`).
@MainActor
@Observable
final class SpatialShellCoordinator {
    let meStore: MeSpaceStore
    let aloneTimeStore: AloneTimeLocalStore
    let mirrorVault: MirrorLocalVault
    let broadcastsStore: BroadcastsLocalStore
    let omnibar: UniversalOmnibarModel

    /// Search lives 100% in the bottom Universal Omnibar; top pull-down is never `.searchable`.
    let usesTopPullDownSearch = false

    /// Tracks active full-screen dark surfaces so `VipiApp`'s root `WindowGroup`
    /// flips the real UIKit status bar to `.lightContent` on physical devices.
    enum DarkStatusBarSource: Hashable, Sendable {
        case aloneTimeSanctuary
        case floor1Broadcasts
    }

    private var savedRiverScrollOffsetPt = 0
    private(set) var authTier: SpatialAuthTier
    private(set) var currentFloor: SpatialFloor = .zeroChats {
        didSet { syncDarkStatusBarForCurrentDestination() }
    }
    private(set) var minus1SideRoom: FloorMinus1SideRoom = .centerMe {
        didSet { syncDarkStatusBarForCurrentDestination() }
    }
    private(set) var forcesDarkStatusBar: Bool = false
    @ObservationIgnored private var darkStatusBarSources: Set<DarkStatusBarSource> = []
    private(set) var horizonSnapshot: HorizonSnapshot = LivingHorizonPhysics.initial() {
        didSet { syncCompactedRiver() }
    }
    private(set) var compactedRiver: Bool = false
    private(set) var horizonExpandFraction: CGFloat = 0
    private(set) var horizonPanOffsetPt: CGFloat = 0
    private(set) var climbToBroadcastsPullFraction: CGFloat = 0
    private(set) var meExitPullFraction: CGFloat = 0
    private(set) var undergroundBottomPullFraction: CGFloat = 0
    private(set) var parcelSession = HorizonParcelSessionState()
    private(set) var inboxSearchQuery = ""
    private(set) var pendingOpenPeerId: String?
    private(set) var pendingAuxiliaryDestination: SpatialAuxiliaryDestination?
    private(set) var pendingWayfinderQuery: String?
    private(set) var focusedBroadcastSenderId: String?
    private(set) var dismissedRitualMomentKeys: Set<String> = []
    private(set) var completedRitualMomentKeys: Set<String> = []

    init(
        meStore: MeSpaceStore,
        aloneTimeStore: AloneTimeLocalStore,
        mirrorVault: MirrorLocalVault = .shared,
        broadcastsStore: BroadcastsLocalStore,
        initialAuthTier: SpatialAuthTier = .fullAccount
    ) {
        self.meStore = meStore
        self.aloneTimeStore = aloneTimeStore
        self.mirrorVault = mirrorVault
        self.broadcastsStore = broadcastsStore
        self.authTier = initialAuthTier
        self.omnibar = UniversalOmnibarModel(meEngineProvider: { meStore.engine })
    }

    static func makeDefault(
        baseDirectory: URL = URL.applicationSupportDirectory,
        defaults: UserDefaults = .standard,
        knownLanguage: String = "en",
        targetLanguage: String = "es",
        selfUserId: String = "self",
        selfDisplayName: String = "You",
        contacts: [MeBotContact] = [],
        mirrorVault: MirrorLocalVault = .shared,
        initialAuthTier: SpatialAuthTier = .fullAccount
    ) -> SpatialShellCoordinator {
        SpatialShellCoordinator(
            meStore: MeSpaceStore(
                baseDirectory: baseDirectory, defaults: defaults, knownLanguage: knownLanguage,
                targetLanguage: targetLanguage, initialContacts: contacts),
            aloneTimeStore: AloneTimeLocalStore(
                baseDirectory: baseDirectory, defaults: defaults, selfPeerId: selfUserId),
            mirrorVault: mirrorVault,
            broadcastsStore: BroadcastsLocalStore(
                baseDirectory: baseDirectory, defaults: defaults, selfUserId: selfUserId,
                selfDisplayName: selfDisplayName),
            initialAuthTier: initialAuthTier
        )
    }

    func syncAuthTier(userId: String?, isGuest: Bool) {
        let trimmed = userId?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        authTier = trimmed.isEmpty ? .signedOut : (isGuest ? .guestStarter : .fullAccount)
        if authTier == .signedOut {
            horizonPanOffsetPt = 0
            if currentFloor != .zeroChats {
                (currentFloor, minus1SideRoom) = (.zeroChats, .centerMe)
                darkStatusBarSources.removeAll()
                forcesDarkStatusBar = false
                (horizonExpandFraction, climbToBroadcastsPullFraction, meExitPullFraction) = (0, 0, 0)
                undergroundBottomPullFraction = 0
            }
        } else if authTier == .guestStarter && currentFloor == .plus1Broadcasts {
            currentFloor = .plus05Horizon
            (horizonExpandFraction, climbToBroadcastsPullFraction, meExitPullFraction) = (1, 0, 0)
            undergroundBottomPullFraction = 0
        }
    }

    private func syncCompactedRiver() {
        let shouldCompact = horizonSnapshot.riverScrollOffsetPt >= 72
        if compactedRiver != shouldCompact {
            compactedRiver = shouldCompact
        }
    }

    func setDarkStatusBar(_ active: Bool, for source: DarkStatusBarSource) {
        if active {
            darkStatusBarSources.insert(source)
        } else {
            darkStatusBarSources.remove(source)
        }
        let shouldForce = !darkStatusBarSources.isEmpty
        if forcesDarkStatusBar != shouldForce {
            forcesDarkStatusBar = shouldForce
        }
    }

    private func syncDarkStatusBarForCurrentDestination() {
        let showingAloneTime = currentFloor == .minus1Me && minus1SideRoom == .trailingAloneTime
        setDarkStatusBar(showingAloneTime, for: .aloneTimeSanctuary)
        if currentFloor != .plus1Broadcasts {
            setDarkStatusBar(false, for: .floor1Broadcasts)
        }
    }

    func updateHorizonPanOffset(_ offsetPt: CGFloat) {
        horizonPanOffsetPt = offsetPt.isFinite ? offsetPt : 0
    }

    func onRiverScroll(
        scrollOffsetPt: Int,
        signals: HorizonAmbientSignals = HorizonAmbientSignals(),
        reduceMotion: Bool = false
    ) {
        guard currentFloor == .zeroChats else { return }
        savedRiverScrollOffsetPt = max(0, scrollOffsetPt)
        horizonSnapshot = LivingHorizonPhysics.onRiverScroll(
            current: horizonSnapshot, newScrollOffsetPt: savedRiverScrollOffsetPt, signals: signals,
            reduceMotion: reduceMotion)
    }

    func onTopPullChanged(
        pullDistancePt: Int, gestureStartedAtTop: Bool, riverScrollOffsetPt: Int? = nil
    ) {
        let offsetPt = riverScrollOffsetPt ?? horizonSnapshot.riverScrollOffsetPt
        guard authTier != .signedOut else {
            (horizonExpandFraction, climbToBroadcastsPullFraction, meExitPullFraction) = (0, 0, 0)
            return
        }
        let travel = CGFloat(LivingHorizonPhysics.stageExpandTravelPt)
        switch currentFloor {
        case .zeroChats:
            guard canUnfoldFromTop(startedAtTop: gestureStartedAtTop, offsetPt: offsetPt, pullPt: pullDistancePt)
            else {
                (horizonExpandFraction, climbToBroadcastsPullFraction) = (0, 0)
                return
            }
            horizonExpandFraction = min(max(CGFloat(pullDistancePt) / travel, 0), 1)
            climbToBroadcastsPullFraction = 0
        case .plus05Horizon:
            if pullDistancePt >= 0 {
                horizonExpandFraction = 1
                climbToBroadcastsPullFraction = min(max(CGFloat(pullDistancePt) / travel, 0), 1)
            } else {
                climbToBroadcastsPullFraction = 0
                horizonExpandFraction = min(max(1 + CGFloat(pullDistancePt) / travel, 0), 1)
            }
        case .minus1Me:
            if pullDistancePt >= 0 {
                undergroundBottomPullFraction = 0
                meExitPullFraction = SpatialFloorTransitionEngine.meExitPullFraction(
                    pullDownPt: pullDistancePt,
                    isAtTop: gestureStartedAtTop,
                    sideRoom: minus1SideRoom
                )
            } else {
                meExitPullFraction = 0
                undergroundBottomPullFraction = SpatialFloorTransitionEngine.undergroundEdgePullFraction(
                    pullDistancePt: pullDistancePt,
                    isAtEdge: gestureStartedAtTop && minus1SideRoom == .centerMe
                )
            }
        case .minus2RoutineSounds, .minus3PrivacyAccount:
            if pullDistancePt >= 0 {
                undergroundBottomPullFraction = 0
                meExitPullFraction = SpatialFloorTransitionEngine.undergroundEdgePullFraction(
                    pullDistancePt: pullDistancePt,
                    isAtEdge: gestureStartedAtTop
                )
            } else {
                meExitPullFraction = 0
                let canDescend = currentFloor == .minus2RoutineSounds
                undergroundBottomPullFraction =
                    canDescend
                    ? SpatialFloorTransitionEngine.undergroundEdgePullFraction(
                        pullDistancePt: pullDistancePt,
                        isAtEdge: gestureStartedAtTop
                    ) : 0
            }
        case .plus1Broadcasts:
            break
        }
    }

    @discardableResult
    func onVerticalPullRelease(
        pullDistancePt: Int,
        flingVelocityPtPerSec: Int,
        gestureStartedAtTop: Bool,
        gestureStartedAtBottom: Bool? = nil,
        riverScrollOffsetPt: Int? = nil,
        signals: HorizonAmbientSignals = HorizonAmbientSignals(),
        reduceMotion: Bool = false
    ) -> Bool {
        let offsetPt = riverScrollOffsetPt ?? horizonSnapshot.riverScrollOffsetPt
        let isAtBottom = gestureStartedAtBottom ?? gestureStartedAtTop
        guard authTier != .signedOut else {
            (horizonExpandFraction, climbToBroadcastsPullFraction) = (0, 0)
            (meExitPullFraction, undergroundBottomPullFraction) = (0, 0)
            return false
        }
        switch currentFloor {
        case .zeroChats:
            return releaseFromZeroChats(
                pullPt: pullDistancePt, velPt: flingVelocityPtPerSec,
                startedAtTop: gestureStartedAtTop, offsetPt: offsetPt,
                signals: signals, reduceMotion: reduceMotion)
        case .plus05Horizon:
            return releaseFromHorizon(
                pullPt: pullDistancePt, velPt: flingVelocityPtPerSec,
                signals: signals, reduceMotion: reduceMotion)
        case .plus1Broadcasts:
            guard pullDistancePt < 0,
                meetsThreshold(distancePt: -pullDistancePt, velocityPt: -flingVelocityPtPerSec)
            else { return false }
            stepDownFromBroadcasts()
            return !reduceMotion
        case .minus1Me, .minus2RoutineSounds, .minus3PrivacyAccount:
            return releaseFromUnderground(
                pullDistancePt: pullDistancePt,
                flingVelocityPtPerSec: flingVelocityPtPerSec,
                isAtTop: gestureStartedAtTop,
                isAtBottom: isAtBottom,
                reduceMotion: reduceMotion
            )
        }
    }

    private func releaseFromUnderground(
        pullDistancePt: Int,
        flingVelocityPtPerSec: Int,
        isAtTop: Bool,
        isAtBottom: Bool,
        reduceMotion: Bool
    ) -> Bool {
        (meExitPullFraction, undergroundBottomPullFraction) = (0, 0)
        guard
            let nextFloor = SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor: currentFloor,
                pullDistancePt: pullDistancePt,
                flingVelocityPtPerSec: flingVelocityPtPerSec,
                isAtTop: isAtTop,
                isAtBottom: isAtBottom,
                sideRoom: minus1SideRoom
            )
        else { return false }
        transitionToFloor(nextFloor)
        return !reduceMotion
    }

    private func transitionToFloor(_ target: SpatialFloor) {
        switch target {
        case .minus3PrivacyAccount: jumpToPrivacyAndAccount()
        case .minus2RoutineSounds: jumpToRoutineAndSounds()
        case .minus1Me: jumpToMe(sideRoom: .centerMe)
        case .zeroChats: jumpToChats()
        case .plus05Horizon: unfoldToHorizon()
        case .plus1Broadcasts: if !openBroadcasts() { unfoldToHorizon() }
        }
    }

    private func canUnfoldFromTop(startedAtTop: Bool, offsetPt: Int, pullPt: Int) -> Bool {
        startedAtTop && offsetPt <= 0 && pullPt > 0
            && inboxSearchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private func releaseFromZeroChats(
        pullPt: Int, velPt: Int, startedAtTop: Bool, offsetPt: Int,
        signals: HorizonAmbientSignals, reduceMotion: Bool
    ) -> Bool {
        climbToBroadcastsPullFraction = 0
        guard canUnfoldFromTop(startedAtTop: startedAtTop, offsetPt: offsetPt, pullPt: pullPt) else {
            horizonExpandFraction = 0
            return false
        }
        let anchored = LivingHorizonPhysics.onRiverScroll(
            current: LivingHorizonPhysics.initial(signals: signals, reduceMotion: reduceMotion),
            newScrollOffsetPt: 0, signals: signals, reduceMotion: reduceMotion)
        horizonSnapshot = LivingHorizonPhysics.onVerticalPullRelease(
            current: anchored, pullDistancePt: pullPt, flingVelocityPtPerSec: velPt,
            gestureStartedAtTop: true, signals: signals, reduceMotion: reduceMotion)
        guard horizonSnapshot.stage == .expanded2x else {
            horizonExpandFraction = 0
            return false
        }
        (currentFloor, horizonExpandFraction) = (.plus05Horizon, 1)
        return horizonSnapshot.emitsHapticDetentTick
    }

    private func releaseFromHorizon(
        pullPt: Int, velPt: Int, signals: HorizonAmbientSignals, reduceMotion: Bool
    ) -> Bool {
        climbToBroadcastsPullFraction = 0
        if pullPt > 0 {
            horizonExpandFraction = 1
            guard meetsThreshold(distancePt: pullPt, velocityPt: velPt),
                !(parcelSession.isMountedInHorizon && parcelSession.isUnwrapOpen)
            else { return false }
            guard authTier != .guestStarter else {
                pendingAuxiliaryDestination = .guestClaimAccount
                return false
            }
            focusedBroadcastSenderId = nil
            currentFloor = .plus1Broadcasts
            return !reduceMotion
        }
        if pullPt < 0 {
            let base = LivingHorizonPhysics.initial(signals: signals, reduceMotion: reduceMotion)
            let expanded =
                horizonSnapshot.stage == .expanded2x
                ? horizonSnapshot
                : LivingHorizonPhysics.onTapOrAccessibilityToggle(
                    current: base, signals: signals, reduceMotion: reduceMotion)
            let next = LivingHorizonPhysics.onVerticalPullRelease(
                current: expanded, pullDistancePt: pullPt, flingVelocityPtPerSec: velPt,
                gestureStartedAtTop: true, signals: signals, reduceMotion: reduceMotion)
            if next.stage != .expanded2x {
                horizonSnapshot = LivingHorizonPhysics.onRiverScroll(
                    current: base, newScrollOffsetPt: max(0, savedRiverScrollOffsetPt),
                    signals: signals, reduceMotion: reduceMotion)
                (currentFloor, horizonExpandFraction) = (.zeroChats, 0)
                return next.emitsHapticDetentTick
            }
            horizonSnapshot = next
        }
        horizonExpandFraction = 1
        return false
    }

    private func meetsThreshold(distancePt: Int, velocityPt: Int) -> Bool {
        guard distancePt > 0 else { return false }
        let ratioBp = (distancePt * 10_000) / LivingHorizonPhysics.stageExpandTravelPt
        return ratioBp >= LivingHorizonPhysics.snapDetentBp
            || (velocityPt >= LivingHorizonPhysics.flingVelocityPtPerSec
                && ratioBp >= LivingHorizonPhysics.flingMinPullBp)
    }

    func stepFloorVertically(deltaRank: Int) {
        guard deltaRank != 0 else { return }
        guard authTier != .signedOut else {
            pendingAuxiliaryDestination = .guestClaimAccount
            return
        }
        transitionToFloor(SpatialFloor.fromRankClamped(currentFloor.rank + deltaRank))
    }

    func jumpToMe(sideRoom: FloorMinus1SideRoom = .centerMe) {
        guard authTier != .signedOut else {
            pendingAuxiliaryDestination = .guestClaimAccount
            return
        }
        if currentFloor == .zeroChats { savedRiverScrollOffsetPt = horizonSnapshot.riverScrollOffsetPt }
        (currentFloor, minus1SideRoom) = (.minus1Me, sideRoom)
        (horizonExpandFraction, climbToBroadcastsPullFraction, meExitPullFraction) = (0, 0, 0)
        undergroundBottomPullFraction = 0
    }

    func jumpToRoutineAndSounds() {
        guard authTier != .signedOut else {
            pendingAuxiliaryDestination = .guestClaimAccount
            return
        }
        if currentFloor == .zeroChats { savedRiverScrollOffsetPt = horizonSnapshot.riverScrollOffsetPt }
        (currentFloor, minus1SideRoom) = (.minus2RoutineSounds, .centerMe)
        (horizonExpandFraction, climbToBroadcastsPullFraction, meExitPullFraction) = (0, 0, 0)
        undergroundBottomPullFraction = 0
    }

    func jumpToPrivacyAndAccount() {
        guard authTier != .signedOut else {
            pendingAuxiliaryDestination = .guestClaimAccount
            return
        }
        if currentFloor == .zeroChats { savedRiverScrollOffsetPt = horizonSnapshot.riverScrollOffsetPt }
        (currentFloor, minus1SideRoom) = (.minus3PrivacyAccount, .centerMe)
        (horizonExpandFraction, climbToBroadcastsPullFraction, meExitPullFraction) = (0, 0, 0)
        undergroundBottomPullFraction = 0
    }

    func onUndergroundEdgePullChanged(pullDownPt: Int, pullUpPt: Int, isAtTop: Bool, isAtBottom: Bool) {
        guard authTier != .signedOut, currentFloor.isUnderground else {
            (meExitPullFraction, undergroundBottomPullFraction) = (0, 0)
            return
        }
        if pullDownPt > 0 && isAtTop {
            undergroundBottomPullFraction = 0
            meExitPullFraction =
                currentFloor == .minus1Me
                ? SpatialFloorTransitionEngine.meExitPullFraction(
                    pullDownPt: pullDownPt, isAtTop: true, sideRoom: minus1SideRoom)
                : SpatialFloorTransitionEngine.undergroundEdgePullFraction(
                    pullDistancePt: pullDownPt, isAtEdge: true)
        } else if pullUpPt > 0 && isAtBottom && currentFloor != .minus3PrivacyAccount {
            meExitPullFraction = 0
            let allowed = currentFloor != .minus1Me || minus1SideRoom == .centerMe
            undergroundBottomPullFraction =
                allowed
                ? SpatialFloorTransitionEngine.undergroundEdgePullFraction(
                    pullDistancePt: pullUpPt, isAtEdge: true) : 0
        } else {
            (meExitPullFraction, undergroundBottomPullFraction) = (0, 0)
        }
    }

    @discardableResult
    func onBottomPullReleaseFromUnderground(
        pullUpPt: Int,
        flingVelocityPtPerSec: Int,
        isAtBottom: Bool,
        reduceMotion: Bool = false
    ) -> Bool {
        undergroundBottomPullFraction = 0
        guard authTier != .signedOut, currentFloor.isUnderground,
            currentFloor != .minus3PrivacyAccount
        else { return false }
        return releaseFromUnderground(
            pullDistancePt: -abs(pullUpPt),
            flingVelocityPtPerSec: flingVelocityPtPerSec,
            isAtTop: false,
            isAtBottom: isAtBottom,
            reduceMotion: reduceMotion
        )
    }

    @discardableResult
    func onTopPullReleaseFromMe(
        pullDownPt: Int,
        flingVelocityPtPerSec: Int,
        isAtTop: Bool,
        reduceMotion: Bool = false
    ) -> Bool {
        meExitPullFraction = 0
        guard currentFloor == .minus1Me, authTier != .signedOut else { return false }
        guard
            SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                pullDownPt: pullDownPt,
                flingVelocityPtPerSec: flingVelocityPtPerSec,
                isAtTop: isAtTop,
                sideRoom: minus1SideRoom
            )
        else { return false }
        jumpToChats()
        return !reduceMotion
    }

    @discardableResult
    func onBottomUpPullReleaseToMe(
        pullUpDistancePt: Int, flingVelocityPtPerSec: Int, reduceMotion: Bool = false
    ) -> Bool {
        guard currentFloor == .zeroChats,
            meetsThreshold(distancePt: pullUpDistancePt, velocityPt: -flingVelocityPtPerSec)
        else { return false }
        guard authTier != .signedOut else {
            pendingAuxiliaryDestination = .guestClaimAccount
            return false
        }
        jumpToMe(sideRoom: .centerMe)
        return !reduceMotion
    }

    func openMinus1SideRoom(_ room: FloorMinus1SideRoom) { jumpToMe(sideRoom: room) }
    func returnToCenterMe() { minus1SideRoom = .centerMe }

    @discardableResult
    func stepMinus1Horizontal(dxPt: Int, isRtl: Bool) -> FloorMinus1SideRoom {
        guard currentFloor == .minus1Me, minus1SideRoom != .leadingMirror else { return minus1SideRoom }
        let signedDx = isRtl ? -dxPt : dxPt
        if minus1SideRoom == .centerMe {
            if signedDx >= 72 {
                minus1SideRoom = .leadingMirror
            } else if signedDx <= -72 {
                minus1SideRoom = .trailingAloneTime
            }
        } else if minus1SideRoom == .trailingAloneTime, signedDx >= 72 {
            minus1SideRoom = .centerMe
        }
        return minus1SideRoom
    }

    func jumpToChats() {
        horizonSnapshot = LivingHorizonPhysics.onRiverScroll(
            current: LivingHorizonPhysics.initial(),
            newScrollOffsetPt: max(0, savedRiverScrollOffsetPt),
            signals: HorizonAmbientSignals(), reduceMotion: false)
        (currentFloor, minus1SideRoom) = (.zeroChats, .centerMe)
        darkStatusBarSources.removeAll()
        forcesDarkStatusBar = false
        (horizonExpandFraction, climbToBroadcastsPullFraction, meExitPullFraction) = (0, 0, 0)
        undergroundBottomPullFraction = 0
    }

    func returnToChatsForNavigation() {
        jumpToChats()
    }

    func unfoldToHorizon() {
        guard authTier != .signedOut else {
            pendingAuxiliaryDestination = .guestClaimAccount
            return
        }
        if currentFloor == .zeroChats { savedRiverScrollOffsetPt = horizonSnapshot.riverScrollOffsetPt }
        if horizonSnapshot.stage != .expanded2x {
            horizonSnapshot = LivingHorizonPhysics.onTapOrAccessibilityToggle(
                current: horizonSnapshot, signals: HorizonAmbientSignals(), reduceMotion: false)
        }
        currentFloor = .plus05Horizon
        (horizonExpandFraction, climbToBroadcastsPullFraction) = (1, 0)
    }

    @discardableResult
    func openBroadcasts(focusedSenderId: String? = nil) -> Bool {
        guard authTier == .fullAccount else {
            pendingAuxiliaryDestination = .guestClaimAccount
            return false
        }
        let clean = focusedSenderId?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        focusedBroadcastSenderId = clean.isEmpty ? nil : clean
        currentFloor = .plus1Broadcasts
        (horizonExpandFraction, climbToBroadcastsPullFraction) = (1, 0)
        return true
    }

    func dismissContextualRitualMoment(_ momentKey: String) {
        let clean = momentKey.trimmingCharacters(in: .whitespacesAndNewlines)
        if !clean.isEmpty { dismissedRitualMomentKeys.insert(clean) }
    }

    func completeContextualRitualMoment(_ momentKey: String) {
        let clean = momentKey.trimmingCharacters(in: .whitespacesAndNewlines)
        if !clean.isEmpty { completedRitualMomentKeys.insert(clean) }
    }

    func stepDownFromBroadcasts() {
        guard currentFloor == .plus1Broadcasts else { return }
        focusedBroadcastSenderId = nil
        currentFloor = .plus05Horizon
        (horizonExpandFraction, climbToBroadcastsPullFraction) = (1, 0)
    }

    func updateSearchQuery(_ query: String) {
        inboxSearchQuery = query
        if omnibar.query != query { omnibar.updateQuery(query) }
    }

    func routeAtlasDestination(_ destination: HorizonAtlasDestination) {
        guard authTier != .signedOut else {
            pendingAuxiliaryDestination = .guestClaimAccount
            return
        }
        switch destination {
        case .me: jumpToMe(sideRoom: .centerMe)
        case .mirror: jumpToMe(sideRoom: .leadingMirror)
        case .aloneTime: jumpToMe(sideRoom: .trailingAloneTime)
        case .broadcasts: _ = openBroadcasts()
        case .appThemes:
            jumpToMe(sideRoom: .centerMe)
            meStore.openThemePicker()
        case .grammar: pendingAuxiliaryDestination = .grammar
        case .customSounds: routeFullAccountDestination(.customSounds)
        case .etiquette: routeFullAccountDestination(.etiquette)
        case .shareTarget: routeFullAccountDestination(.shareTarget)
        }
    }

    func routeMeDirectoryDestination(_ destination: MeDirectoryDestination) {
        switch destination {
        case .setupWizard: meStore.openSetupWizard()
        case .appThemes: meStore.openThemePicker()
        case .mirror: openMinus1SideRoom(.leadingMirror)
        case .aloneTime: openMinus1SideRoom(.trailingAloneTime)
        case .customSounds: jumpToRoutineAndSounds()
        case .routineAndEtiquette: jumpToRoutineAndSounds()
        case .learnedPhrases: pendingAuxiliaryDestination = .grammar
        case .historyBackup: jumpToPrivacyAndAccount()
        case .deleteAccount: jumpToPrivacyAndAccount()
        }
    }

    private func routeFullAccountDestination(_ target: SpatialAuxiliaryDestination) {
        pendingAuxiliaryDestination = (authTier == .fullAccount) ? target : .guestClaimAccount
    }

    func executeOmnibarCommandInMe(_ rawCommand: String) {
        submitOmnibarTurnToMe(rawCommand, forceNotePrefix: false)
    }

    func saveOmnibarNoteToMe(_ rawNote: String) {
        submitOmnibarTurnToMe(rawNote, forceNotePrefix: true)
    }

    private func submitOmnibarTurnToMe(_ rawText: String, forceNotePrefix: Bool) {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        updateSearchQuery("")
        omnibar.clearQuery()
        guard authTier != .signedOut else {
            pendingAuxiliaryDestination = .guestClaimAccount
            return
        }
        let payload =
            (forceNotePrefix && !trimmed.lowercased().hasPrefix("note:")) ? "note: \(trimmed)" : trimmed
        meStore.setComposerMode(.note)
        _ = meStore.processTurn(payload)
        jumpToMe(sideRoom: .centerMe)
    }

    func openOmnibarPeerChat(_ peerId: String) {
        let trimmed = peerId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        updateSearchQuery("")
        omnibar.clearQuery()
        returnToChatsForNavigation()
        pendingOpenPeerId = trimmed
    }

    func openOmnibarWayfinder(_ rawQuery: String) {
        updateSearchQuery("")
        omnibar.clearQuery()
        pendingWayfinderQuery = rawQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        pendingAuxiliaryDestination = .wayfinder
    }

    func consumePendingAuxiliaryDestination() -> SpatialAuxiliaryDestination? {
        defer { pendingAuxiliaryDestination = nil }
        return pendingAuxiliaryDestination
    }

    func consumePendingOpenPeerId() -> String? {
        defer { pendingOpenPeerId = nil }
        return pendingOpenPeerId
    }

    func mountFirstFridayParcel(_ parcel: HorizonParcelSpec?) {
        parcelSession = HorizonParcelStateMachine.initial(
            parcel: parcel, dismissedParcelIds: parcelSession.dismissedParcelIds,
            completedParcelIds: parcelSession.completedParcelIds,
            archivedPreInstallParcelIds: parcelSession.archivedPreInstallParcelIds)
    }

    func unwrapParcel(reduceMotion: Bool = false) {
        parcelSession = HorizonParcelStateMachine.unwrap(state: parcelSession, reduceMotion: reduceMotion)
    }

    func selectParcelCard(_ index: Int) {
        parcelSession = HorizonParcelStateMachine.selectCard(state: parcelSession, index: index)
    }

    func tryParcelCard(_ cardId: String) {
        parcelSession = HorizonParcelStateMachine.markCardTried(state: parcelSession, cardId: cardId)
    }

    func dismissParcelPermanently() {
        parcelSession = HorizonParcelStateMachine.dismissPermanently(state: parcelSession)
    }

    func completeParcelPermanently() {
        parcelSession = HorizonParcelStateMachine.completePermanently(state: parcelSession)
    }

    func acknowledgeParcelArchiveNote() {
        parcelSession = HorizonParcelStateMachine.acknowledgeArchiveNote(state: parcelSession)
    }

    @discardableResult
    func handleBackPress() -> Bool {
        switch currentFloor {
        case .minus3PrivacyAccount:
            jumpToRoutineAndSounds()
            return true
        case .minus2RoutineSounds:
            jumpToMe(sideRoom: .centerMe)
            return true
        case .minus1Me:
            if minus1SideRoom != .centerMe { returnToCenterMe() } else { jumpToChats() }
            return true
        case .plus1Broadcasts:
            stepDownFromBroadcasts()
            return true
        case .plus05Horizon:
            jumpToChats()
            return true
        case .zeroChats:
            guard !inboxSearchQuery.isEmpty else { return false }
            updateSearchQuery("")
            omnibar.clearQuery()
            return true
        }
    }

    func resetForSignOutOrErasure(
        baseDirectory: URL = URL.applicationSupportDirectory,
        defaults: UserDefaults = .standard,
        isAccountDeletion: Bool = false
    ) {
        omnibar.clearQuery()
        inboxSearchQuery = ""
        savedRiverScrollOffsetPt = 0
        (currentFloor, minus1SideRoom) = (.zeroChats, .centerMe)
        darkStatusBarSources.removeAll()
        forcesDarkStatusBar = false
        horizonSnapshot = LivingHorizonPhysics.initial()
        horizonPanOffsetPt = 0
        (horizonExpandFraction, climbToBroadcastsPullFraction, meExitPullFraction) = (0, 0, 0)
        undergroundBottomPullFraction = 0
        parcelSession = HorizonParcelSessionState()
        (pendingOpenPeerId, pendingAuxiliaryDestination, pendingWayfinderQuery) = (nil, nil, nil)
        focusedBroadcastSenderId = nil
        dismissedRitualMomentKeys = []
        completedRitualMomentKeys = []
        if isAccountDeletion {
            mirrorVault.resetForAccountDeletion()
        } else {
            mirrorVault.clearForAccountSwitch()
        }
        MeSpaceStore.wipeAllLocalData(baseDirectory: baseDirectory, defaults: defaults)
        AloneTimeLocalStore.wipeAllLocalData(baseDirectory: baseDirectory, defaults: defaults)
        BroadcastsLocalStore.wipeAllLocalData(baseDirectory: baseDirectory, defaults: defaults)
    }

    static func wipeAllStoresForSignOut(
        baseDirectory: URL = URL.applicationSupportDirectory,
        defaults: UserDefaults = .standard
    ) {
        MeSpaceStore.wipeAllLocalData(baseDirectory: baseDirectory, defaults: defaults)
        AloneTimeLocalStore.wipeAllLocalData(baseDirectory: baseDirectory, defaults: defaults)
        MirrorLocalVault.shared.clearForAccountSwitch()
        BroadcastsLocalStore.wipeAllLocalData(baseDirectory: baseDirectory, defaults: defaults)
    }
}
