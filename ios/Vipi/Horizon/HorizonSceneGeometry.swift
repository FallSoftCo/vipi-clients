import CoreGraphics
import Foundation
import VipiCore

/// Solar watercolor sky phase along the 24-hour local civil clock.
public enum HorizonSkyPhase: String, CaseIterable, Equatable, Hashable, Sendable {
    case dawn = "dawn"
    case daylight = "daylight"
    case goldenHour = "golden_hour"
    case twilight = "twilight"
}

/// Architectural silhouette family shared between `+0.5` Horizon and `+2` VipiTown.
public enum HorizonSilhouetteArchetype: String, CaseIterable, Equatable, Hashable, Sendable {
    case gableHome = "gable_home"
    case studioOffice = "studio_office"
    case cafeAwning = "cafe_awning"
    case parkCanopy = "park_canopy"
    case archedLibrary = "arched_library"
    case pavilionGym = "pavilion_gym"
    case transitStation = "transit_station"
    case marketStalls = "market_stalls"
    case travelTower = "travel_tower"
    case quietCottage = "quiet_cottage"
}

/// Illustrated VipiTown structure catalog (opaque `place_id` enums only; never venue names or GPS).
public enum HorizonStructureId: String, CaseIterable, Equatable, Hashable, Sendable {
    case home = "home"
    case office = "office"
    case cafeBakery = "cafe_bakery"
    case park = "park"
    case library = "library"
    case gymPool = "gym_pool"
    case trainSubway = "train_subway"
    case marketBazaar = "market_bazaar"
    case airport = "airport"
    case sleeping = "sleeping"

    public var archetype: HorizonSilhouetteArchetype {
        switch self {
        case .home: return .gableHome
        case .office: return .studioOffice
        case .cafeBakery: return .cafeAwning
        case .park: return .parkCanopy
        case .library: return .archedLibrary
        case .gymPool: return .pavilionGym
        case .trainSubway: return .transitStation
        case .marketBazaar: return .marketStalls
        case .airport: return .travelTower
        case .sleeping: return .quietCottage
        }
    }

    public static func fromPresenceZone(_ zone: HorizonPresenceZone) -> HorizonStructureId? {
        switch zone {
        case .home: return .home
        case .work: return .office
        case .cafe: return .cafeBakery
        case .market: return .marketBazaar
        case .park: return .park
        case .gym: return .gymPool
        case .transit: return .trainSubway
        case .travel: return .airport
        case .study: return .library
        case .sleeping: return .sleeping
        case .quietOffMap: return nil
        }
    }

    public static func fromVipiTownZone(_ zone: VipiTownZone) -> HorizonStructureId {
        switch zone {
        case .home: return .home
        case .work: return .office
        case .cafe: return .cafeBakery
        case .market: return .marketBazaar
        case .park: return .park
        case .gym: return .gymPool
        case .transit: return .trainSubway
        case .travel: return .airport
        case .study: return .library
        case .sleeping: return .sleeping
        }
    }
}

/// Opaque 32-bit ARGB color stops for the watercolor sky, horizon hills, and solar lamp.
public struct HorizonSkyWash: Equatable, Hashable, Sendable {
    public let phase: HorizonSkyPhase
    public let zenithArgb: UInt32
    public let upperMidArgb: UInt32
    public let lowerMidArgb: UInt32
    public let horizonGlowArgb: UInt32
    public let distantHillArgb: UInt32
    public let foregroundMeadowArgb: UInt32
    public let lampCoreArgb: UInt32
    public let lampHaloArgb: UInt32
    public let structureInkArgb: UInt32
    public let structureFillArgb: UInt32
    public let windowWarmGlowArgb: UInt32
    public let paperGrainAlpha: CGFloat
    public let ritualVignetteAlpha: CGFloat
    public let isSanctuaryDesaturated: Bool
}

/// Active peer presence projected onto the Floor `+0.5` Living Horizon.
public struct HorizonPeerPresence: Equatable, Hashable, Sendable {
    public let peerId: String
    public let displayName: String
    public let zone: HorizonPresenceZone
    public let structureOverride: HorizonStructureId?
    public let localMinuteOfDay: Int?
    public let isWalkieReady: Bool
    public let hasActiveChatter: Bool
    public let avatarSlot: Int
    public let avatarJpeg: Data?
    public let aroundUntilMs: Int64?

    public init(
        peerId: String,
        displayName: String,
        zone: HorizonPresenceZone,
        structureOverride: HorizonStructureId? = nil,
        localMinuteOfDay: Int? = nil,
        isWalkieReady: Bool = false,
        hasActiveChatter: Bool = false,
        avatarSlot: Int = 0,
        avatarJpeg: Data? = nil,
        aroundUntilMs: Int64? = nil
    ) {
        self.peerId = peerId
        self.displayName = displayName
        self.zone = zone
        self.structureOverride = structureOverride
        self.localMinuteOfDay = localMinuteOfDay
        self.isWalkieReady = isWalkieReady
        self.hasActiveChatter = hasActiveChatter
        self.avatarSlot = avatarSlot
        self.avatarJpeg = avatarJpeg
        self.aroundUntilMs = aroundUntilMs
    }

    public func resolvedStructure(nowMs: Int64) -> HorizonStructureId? {
        if let until = aroundUntilMs, until <= nowMs { return nil }
        if zone == .quietOffMap { return nil }
        return structureOverride ?? HorizonStructureId.fromPresenceZone(zone)
    }
}

/// Waiting `+1 Broadcasts` preview item rendered inside the floating thought-bubble cluster.
public struct HorizonBroadcastBubbleItem: Equatable, Hashable, Sendable {
    public let senderId: String
    public let senderName: String
    public let avatarSlot: Int
    public let isFresh: Bool

    public init(
        senderId: String,
        senderName: String,
        avatarSlot: Int = 0,
        isFresh: Bool = true
    ) {
        self.senderId = senderId
        self.senderName = senderName
        self.avatarSlot = avatarSlot
        self.isFresh = isFresh
    }
}

/// Summary of an active First-Friday `Parcel` resting on the Horizon meadow.
public struct HorizonParcelSummary: Equatable, Hashable, Sendable {
    public let parcelId: String
    public let sequenceNumber: Int
    public let title: String
    public let cardCount: Int

    public init(parcelId: String, sequenceNumber: Int, title: String, cardCount: Int) {
        self.parcelId = parcelId
        self.sequenceNumber = sequenceNumber
        self.title = title
        self.cardCount = cardCount
    }
}

/// Interactive try-it card kind inside the transient `Parcel` unwrap slot (`<= 3` cards).
public enum HorizonParcelSandboxKind: String, CaseIterable, Equatable, Hashable, Sendable {
    case walkieSquelchPuck = "walkie_squelch_puck"
    case videoCircleLoop = "video_circle_loop"
    case cutoutStickerLift = "cutout_sticker_lift"
    case depthSwipeMini = "depth_swipe_mini"
    case spoilerShimmerRub = "spoiler_shimmer_rub"
}

/// Single hands-on try-it card inside a First-Friday `Parcel` (`15-20s` muscle-memory exercise).
public struct HorizonParcelCardSpec: Equatable, Hashable, Sendable {
    public let cardId: String
    public let title: String
    public let prompt: String
    public let sandboxKind: HorizonParcelSandboxKind
    public let estimatedSeconds: Int

    public init(
        cardId: String,
        title: String,
        prompt: String,
        sandboxKind: HorizonParcelSandboxKind,
        estimatedSeconds: Int = 18
    ) {
        self.cardId = cardId
        self.title = title
        self.prompt = prompt
        self.sandboxKind = sandboxKind
        self.estimatedSeconds = estimatedSeconds
    }
}

/// Complete specification for a First-Friday `Parcel` release.
public struct HorizonParcelSpec: Equatable, Hashable, Sendable {
    public let parcelId: String
    public let sequenceNumber: Int
    public let title: String
    public let cards: [HorizonParcelCardSpec]

    public init(
        parcelId: String,
        sequenceNumber: Int,
        title: String,
        cards: [HorizonParcelCardSpec]
    ) {
        self.parcelId = parcelId
        self.sequenceNumber = sequenceNumber
        self.title = title
        self.cards = cards
    }

    public var cappedCards: [HorizonParcelCardSpec] {
        Array(cards.prefix(HorizonParcelStateMachine.maxTryItCards))
    }

    public var totalEstimatedSeconds: Int {
        let sum = cappedCards.reduce(0) { acc, card in
            acc + min(max(card.estimatedSeconds, 5), 20)
        }
        return min(sum, HorizonParcelStateMachine.maxTotalDurationSeconds)
    }

    public func toSummary() -> HorizonParcelSummary {
        HorizonParcelSummary(
            parcelId: parcelId,
            sequenceNumber: sequenceNumber,
            title: title,
            cardCount: cappedCards.count
        )
    }
}

/// Pure deterministic state for the transient First-Friday `Parcel` unwrap slot.
public struct HorizonParcelSessionState: Equatable, Hashable, Sendable {
    public let parcel: HorizonParcelSpec?
    public let dismissedParcelIds: Set<String>
    public let completedParcelIds: Set<String>
    public let archivedPreInstallParcelIds: Set<String>
    public let triedCardIds: Set<String>
    public let isUnwrapOpen: Bool
    public let activeCardIndex: Int
    public let waxSealPopAnimated: Bool
    public let showsQuietArchiveNote: Bool
    public let osBadgeDelta: Int
    public let telemetryRequestsEmitted: Int

    public init(
        parcel: HorizonParcelSpec? = nil,
        dismissedParcelIds: Set<String> = [],
        completedParcelIds: Set<String> = [],
        archivedPreInstallParcelIds: Set<String> = [],
        triedCardIds: Set<String> = [],
        isUnwrapOpen: Bool = false,
        activeCardIndex: Int = 0,
        waxSealPopAnimated: Bool = false,
        showsQuietArchiveNote: Bool = false,
        osBadgeDelta: Int = 0,
        telemetryRequestsEmitted: Int = 0
    ) {
        self.parcel = parcel
        self.dismissedParcelIds = dismissedParcelIds
        self.completedParcelIds = completedParcelIds
        self.archivedPreInstallParcelIds = archivedPreInstallParcelIds
        self.triedCardIds = triedCardIds
        self.isUnwrapOpen = isUnwrapOpen
        self.activeCardIndex = activeCardIndex
        self.waxSealPopAnimated = waxSealPopAnimated
        self.showsQuietArchiveNote = showsQuietArchiveNote
        self.osBadgeDelta = osBadgeDelta
        self.telemetryRequestsEmitted = telemetryRequestsEmitted
    }

    public var isMountedInHorizon: Bool {
        guard let active = parcel, !active.cappedCards.isEmpty else { return false }
        return !dismissedParcelIds.contains(active.parcelId)
            && !completedParcelIds.contains(active.parcelId)
            && !archivedPreInstallParcelIds.contains(active.parcelId)
    }

    public var visibleCards: [HorizonParcelCardSpec] {
        parcel?.cappedCards ?? []
    }
}

/// Pure state machine governing First-Friday `Parcel` visibility, unwrap, and 1-tap permanent vanish.
public enum HorizonParcelStateMachine: Sendable {
    public static let maxTryItCards = 3
    public static let maxTotalDurationSeconds = 60

    public static func initial(
        parcel: HorizonParcelSpec?,
        dismissedParcelIds: Set<String> = [],
        completedParcelIds: Set<String> = [],
        archivedPreInstallParcelIds: Set<String> = []
    ) -> HorizonParcelSessionState {
        HorizonParcelSessionState(
            parcel: parcel,
            dismissedParcelIds: dismissedParcelIds,
            completedParcelIds: completedParcelIds,
            archivedPreInstallParcelIds: archivedPreInstallParcelIds
        )
    }

    public static func unwrap(
        state: HorizonParcelSessionState,
        reduceMotion: Bool
    ) -> HorizonParcelSessionState {
        guard state.isMountedInHorizon else { return state }
        return HorizonParcelSessionState(
            parcel: state.parcel,
            dismissedParcelIds: state.dismissedParcelIds,
            completedParcelIds: state.completedParcelIds,
            archivedPreInstallParcelIds: state.archivedPreInstallParcelIds,
            triedCardIds: state.triedCardIds,
            isUnwrapOpen: true,
            activeCardIndex: 0,
            waxSealPopAnimated: !reduceMotion,
            showsQuietArchiveNote: false,
            osBadgeDelta: 0,
            telemetryRequestsEmitted: 0
        )
    }

    public static func selectCard(
        state: HorizonParcelSessionState,
        index: Int
    ) -> HorizonParcelSessionState {
        let cards = state.visibleCards
        guard state.isUnwrapOpen, !cards.isEmpty else { return state }
        let clamped = min(max(index, 0), cards.count - 1)
        return HorizonParcelSessionState(
            parcel: state.parcel,
            dismissedParcelIds: state.dismissedParcelIds,
            completedParcelIds: state.completedParcelIds,
            archivedPreInstallParcelIds: state.archivedPreInstallParcelIds,
            triedCardIds: state.triedCardIds,
            isUnwrapOpen: true,
            activeCardIndex: clamped,
            waxSealPopAnimated: state.waxSealPopAnimated,
            showsQuietArchiveNote: state.showsQuietArchiveNote,
            osBadgeDelta: 0,
            telemetryRequestsEmitted: 0
        )
    }

    public static func markCardTried(
        state: HorizonParcelSessionState,
        cardId: String
    ) -> HorizonParcelSessionState {
        guard state.visibleCards.contains(where: { $0.cardId == cardId }) else { return state }
        var updated = state.triedCardIds
        updated.insert(cardId)
        return HorizonParcelSessionState(
            parcel: state.parcel,
            dismissedParcelIds: state.dismissedParcelIds,
            completedParcelIds: state.completedParcelIds,
            archivedPreInstallParcelIds: state.archivedPreInstallParcelIds,
            triedCardIds: updated,
            isUnwrapOpen: state.isUnwrapOpen,
            activeCardIndex: state.activeCardIndex,
            waxSealPopAnimated: state.waxSealPopAnimated,
            showsQuietArchiveNote: state.showsQuietArchiveNote,
            osBadgeDelta: 0,
            telemetryRequestsEmitted: 0
        )
    }

    public static func dismissPermanently(
        state: HorizonParcelSessionState
    ) -> HorizonParcelSessionState {
        guard let active = state.parcel else { return state }
        var dismissed = state.dismissedParcelIds
        dismissed.insert(active.parcelId)
        return HorizonParcelSessionState(
            parcel: state.parcel,
            dismissedParcelIds: dismissed,
            completedParcelIds: state.completedParcelIds,
            archivedPreInstallParcelIds: state.archivedPreInstallParcelIds,
            triedCardIds: state.triedCardIds,
            isUnwrapOpen: false,
            activeCardIndex: state.activeCardIndex,
            waxSealPopAnimated: false,
            showsQuietArchiveNote: true,
            osBadgeDelta: 0,
            telemetryRequestsEmitted: 0
        )
    }

    public static func completePermanently(
        state: HorizonParcelSessionState
    ) -> HorizonParcelSessionState {
        guard let active = state.parcel else { return state }
        var completed = state.completedParcelIds
        completed.insert(active.parcelId)
        return HorizonParcelSessionState(
            parcel: state.parcel,
            dismissedParcelIds: state.dismissedParcelIds,
            completedParcelIds: completed,
            archivedPreInstallParcelIds: state.archivedPreInstallParcelIds,
            triedCardIds: state.triedCardIds,
            isUnwrapOpen: false,
            activeCardIndex: state.activeCardIndex,
            waxSealPopAnimated: false,
            showsQuietArchiveNote: true,
            osBadgeDelta: 0,
            telemetryRequestsEmitted: 0
        )
    }

    public static func acknowledgeArchiveNote(
        state: HorizonParcelSessionState
    ) -> HorizonParcelSessionState {
        HorizonParcelSessionState(
            parcel: state.parcel,
            dismissedParcelIds: state.dismissedParcelIds,
            completedParcelIds: state.completedParcelIds,
            archivedPreInstallParcelIds: state.archivedPreInstallParcelIds,
            triedCardIds: state.triedCardIds,
            isUnwrapOpen: state.isUnwrapOpen,
            activeCardIndex: state.activeCardIndex,
            waxSealPopAnimated: state.waxSealPopAnimated,
            showsQuietArchiveNote: false,
            osBadgeDelta: 0,
            telemetryRequestsEmitted: 0
        )
    }
}

/// Positioned draggable Sun / Moon Lamp representing your own `LocalRoutine` orb.
public struct HorizonLampLayout: Equatable, Hashable, Sendable {
    public let centerXPt: CGFloat
    public let centerYPt: CGFloat
    public let radiusPt: CGFloat
    public let haloRadiusPt: CGFloat
    public let isMoonLamp: Bool
    public let quantizedMinuteOfDay: Int
    public let formattedClock: String
    public let routineWindowKind: RoutineWindowKind
    public let routineZone: VipiTownZone
    public let routineVibe: VipiTownVibe
}

/// Positioned occupied-only VipiTown architectural silhouette along the horizon ridge.
public struct HorizonStructureLayout: Equatable, Hashable, Sendable {
    public let structureId: HorizonStructureId
    public let centerXPt: CGFloat
    public let baselineYPt: CGFloat
    public let widthPt: CGFloat
    public let heightPt: CGFloat
    public let opacity: CGFloat
    public let occupantPeerIds: [String]
}

/// Positioned friend orb (`96×96` at full fill `expandFraction == 1`).
public struct HorizonPeerOrbLayout: Equatable, Hashable, Sendable {
    public let peerId: String
    public let displayName: String
    public let monogram: String
    public let structureId: HorizonStructureId
    public let centerXPt: CGFloat
    public let centerYPt: CGFloat
    public let diameterPt: CGFloat
    public let avatarSlot: Int
    public let avatarJpeg: Data?
    public let isWalkieReady: Bool
    public let audioRippleRings: Int
    public let showsChatterBubble: Bool
}

/// Positioned Broadcast thought-bubble cluster (`+1 Broadcasts` glanceable density preview).
public struct HorizonBroadcastClusterLayout: Equatable, Hashable, Sendable {
    public let centerXPt: CGFloat
    public let centerYPt: CGFloat
    public let widthPt: CGFloat
    public let heightPt: CGFloat
    public let totalCount: Int
    public let previewMonograms: [String]
    public let previewAvatarSlots: [Int]
    public let hasFreshBroadcast: Bool
}

/// Positioned folded-envelope pebble for held Etiquette `push_wakes` alerts (`heldCount > 0`).
public struct HorizonEnvelopePebbleLayout: Equatable, Hashable, Sendable {
    public let centerXPt: CGFloat
    public let centerYPt: CGFloat
    public let widthPt: CGFloat
    public let heightPt: CGFloat
    public let heldCount: Int
}

/// Positioned Wayfinder edge road shimmer (`commuteDelayMinutes >= 6` only).
public struct HorizonWayfinderShimmerLayout: Equatable, Hashable, Sendable {
    public let startXPt: CGFloat
    public let endXPt: CGFloat
    public let baselineYPt: CGFloat
    public let delayMinutes: Int
}

/// Positioned prominent wrapped First-Friday `Parcel` resting on the foreground meadow.
public struct HorizonWrappedParcelLayout: Equatable, Hashable, Sendable {
    public let centerXPt: CGFloat
    public let centerYPt: CGFloat
    public let widthPt: CGFloat
    public let heightPt: CGFloat
    public let summary: HorizonParcelSummary
}

/// Input bundle for computing a complete `HorizonSceneLayout`.
public struct HorizonSceneInput: Equatable, Sendable {
    public let viewportWidthPt: CGFloat
    public let viewportHeightPt: CGFloat
    public let expandFraction: CGFloat
    public let localMinuteOfDay: Int
    public let isRtl: Bool
    public let darkTheme: Bool
    public let reduceMotion: Bool
    public let aloneTimeActive: Bool
    public let activeRitualWindow: Bool
    public let compactedRiver: Bool
    public let peers: [HorizonPeerPresence]
    public let broadcastItems: [HorizonBroadcastBubbleItem]
    public let heldAlertCount: Int
    public let commuteDelayMinutes: Int
    public let activeParcel: HorizonParcelSummary?
    public let nowMs: Int64

    public init(
        viewportWidthPt: CGFloat,
        viewportHeightPt: CGFloat,
        expandFraction: CGFloat,
        localMinuteOfDay: Int,
        isRtl: Bool = false,
        darkTheme: Bool = false,
        reduceMotion: Bool = false,
        aloneTimeActive: Bool = false,
        activeRitualWindow: Bool = false,
        compactedRiver: Bool = false,
        peers: [HorizonPeerPresence] = [],
        broadcastItems: [HorizonBroadcastBubbleItem] = [],
        heldAlertCount: Int = 0,
        commuteDelayMinutes: Int = 0,
        activeParcel: HorizonParcelSummary? = nil,
        nowMs: Int64 = 0
    ) {
        self.viewportWidthPt = viewportWidthPt
        self.viewportHeightPt = viewportHeightPt
        self.expandFraction = expandFraction
        self.localMinuteOfDay = localMinuteOfDay
        self.isRtl = isRtl
        self.darkTheme = darkTheme
        self.reduceMotion = reduceMotion
        self.aloneTimeActive = aloneTimeActive
        self.activeRitualWindow = activeRitualWindow
        self.compactedRiver = compactedRiver
        self.peers = peers
        self.broadcastItems = broadcastItems
        self.heldAlertCount = heldAlertCount
        self.commuteDelayMinutes = commuteDelayMinutes
        self.activeParcel = activeParcel
        self.nowMs = nowMs
    }
}

/// Complete resolved Floor `+0.5` 2D Living Horizon layout across `0...1` scroll-to-fill.
public struct HorizonSceneLayout: Equatable, Sendable {
    public let expandFraction: CGFloat
    public let canvasWidthPt: CGFloat
    public let canvasHeightPt: CGFloat
    public let horizonRidgeYPt: CGFloat
    public let snapshot: HorizonSnapshot
    public let skyWash: HorizonSkyWash
    public let transitionDurationMs: Int
    public let isCalmEmptyDaySky: Bool
    public let isRtl: Bool
    public let reduceMotion: Bool
    public let lamp: HorizonLampLayout
    public let structures: [HorizonStructureLayout]
    public let peerOrbs: [HorizonPeerOrbLayout]
    public let broadcastCluster: HorizonBroadcastClusterLayout?
    public let heldEnvelopePebble: HorizonEnvelopePebbleLayout?
    public let wayfinderShimmer: HorizonWayfinderShimmerLayout?
    public let wrappedParcel: HorizonWrappedParcelLayout?
}

/// Result of dragging or tapping the Sun/Moon Lamp along the solar arc.
public struct HorizonRoutineDragAdjustment: Equatable, Hashable, Sendable {
    public let quantizedMinuteOfDay: Int
    public let formattedClock: String
    public let isMoonLamp: Bool
    public let windowKind: RoutineWindowKind
    public let zone: VipiTownZone
    public let vibe: VipiTownVibe
}

/// CoreGraphics `CGPath` builders for occupied-only VipiTown silhouettes and Wayfinder road curves.
public enum HorizonSilhouettePaths: Sendable {
    public static func structureOutlinePath(for structure: HorizonStructureLayout) -> CGPath {
        let cx = structure.centerXPt
        let baseY = structure.baselineYPt
        let w = structure.widthPt
        let h = structure.heightPt
        let path = CGMutablePath()

        switch structure.structureId.archetype {
        case .cafeAwning:
            let bodyRect = CGRect(x: cx - w * 0.38, y: baseY - h * 0.68, width: w * 0.76, height: h * 0.68)
            path.addRoundedRect(in: bodyRect, cornerWidth: 6, cornerHeight: 6)
            path.move(to: CGPoint(x: bodyRect.minX - w * 0.06, y: bodyRect.minY + h * 0.20))
            path.addLine(to: CGPoint(x: bodyRect.minX + w * 0.04, y: bodyRect.minY))
            path.addLine(to: CGPoint(x: bodyRect.maxX - w * 0.04, y: bodyRect.minY))
            path.addLine(to: CGPoint(x: bodyRect.maxX + w * 0.06, y: bodyRect.minY + h * 0.20))
            path.closeSubpath()
        case .parkCanopy:
            let leftCanopy = CGRect(
                x: cx - w * 0.22 - h * 0.34,
                y: baseY - h * 0.58 - h * 0.34,
                width: h * 0.68,
                height: h * 0.68
            )
            let rightCanopy = CGRect(
                x: cx + w * 0.20 - h * 0.28,
                y: baseY - h * 0.50 - h * 0.28,
                width: h * 0.56,
                height: h * 0.56
            )
            path.addEllipse(in: leftCanopy)
            path.addEllipse(in: rightCanopy)
            path.move(to: CGPoint(x: cx - w * 0.22, y: baseY))
            path.addLine(to: CGPoint(x: cx - w * 0.22, y: baseY - h * 0.42))
            path.move(to: CGPoint(x: cx + w * 0.20, y: baseY))
            path.addLine(to: CGPoint(x: cx + w * 0.20, y: baseY - h * 0.36))
        case .studioOffice:
            path.move(to: CGPoint(x: cx - w * 0.40, y: baseY))
            path.addLine(to: CGPoint(x: cx - w * 0.40, y: baseY - h * 0.62))
            path.addLine(to: CGPoint(x: cx - w * 0.08, y: baseY - h * 0.86))
            path.addLine(to: CGPoint(x: cx - w * 0.08, y: baseY - h * 0.64))
            path.addLine(to: CGPoint(x: cx + w * 0.38, y: baseY - h * 0.88))
            path.addLine(to: CGPoint(x: cx + w * 0.38, y: baseY))
            path.closeSubpath()
        case .archedLibrary:
            let dome = CGRect(
                x: cx - w * 0.22,
                y: baseY - h * 0.60 - w * 0.22,
                width: w * 0.44,
                height: w * 0.44
            )
            path.addEllipse(in: dome)
            let wing = CGRect(x: cx - w * 0.40, y: baseY - h * 0.60, width: w * 0.80, height: h * 0.60)
            path.addRoundedRect(in: wing, cornerWidth: 4, cornerHeight: 4)
        case .pavilionGym, .transitStation:
            path.move(to: CGPoint(x: cx - w * 0.42, y: baseY))
            path.addLine(to: CGPoint(x: cx - w * 0.42, y: baseY - h * 0.48))
            path.addCurve(
                to: CGPoint(x: cx + w * 0.42, y: baseY - h * 0.48),
                control1: CGPoint(x: cx - w * 0.20, y: baseY - h * 0.92),
                control2: CGPoint(x: cx + w * 0.20, y: baseY - h * 0.92)
            )
            path.addLine(to: CGPoint(x: cx + w * 0.42, y: baseY))
            path.closeSubpath()
        case .marketStalls:
            path.move(to: CGPoint(x: cx - w * 0.42, y: baseY))
            path.addLine(to: CGPoint(x: cx - w * 0.42, y: baseY - h * 0.46))
            path.addLine(to: CGPoint(x: cx - w * 0.20, y: baseY - h * 0.78))
            path.addLine(to: CGPoint(x: cx, y: baseY - h * 0.48))
            path.addLine(to: CGPoint(x: cx + w * 0.22, y: baseY - h * 0.80))
            path.addLine(to: CGPoint(x: cx + w * 0.42, y: baseY - h * 0.46))
            path.addLine(to: CGPoint(x: cx + w * 0.42, y: baseY))
            path.closeSubpath()
        case .travelTower:
            let hall = CGRect(x: cx - w * 0.38, y: baseY - h * 0.44, width: w * 0.76, height: h * 0.44)
            let spire = CGRect(x: cx - w * 0.10, y: baseY - h * 0.94, width: w * 0.20, height: h * 0.54)
            path.addRoundedRect(in: hall, cornerWidth: 4, cornerHeight: 4)
            path.addRoundedRect(in: spire, cornerWidth: 3, cornerHeight: 3)
        case .gableHome, .quietCottage:
            path.move(to: CGPoint(x: cx - w * 0.34, y: baseY))
            path.addLine(to: CGPoint(x: cx - w * 0.34, y: baseY - h * 0.56))
            path.addLine(to: CGPoint(x: cx, y: baseY - h * 0.90))
            path.addLine(to: CGPoint(x: cx + w * 0.34, y: baseY - h * 0.56))
            path.addLine(to: CGPoint(x: cx + w * 0.34, y: baseY))
            path.closeSubpath()
        }
        return path
    }

    public static func solarArcPath(layout: HorizonSceneLayout, steps: Int = 28) -> CGPath {
        let path = CGMutablePath()
        let count = max(steps, 4)
        for step in 0...count {
            let minute = Int((Double(step) / Double(count) * 1439.0).rounded())
            let pt = HorizonSceneGeometry.solarArcPoint(
                localMinuteOfDay: minute,
                canvasWidthPt: layout.canvasWidthPt,
                canvasHeightPt: layout.canvasHeightPt,
                expandFraction: layout.expandFraction,
                isRtl: layout.isRtl
            )
            if step == 0 {
                path.move(to: pt)
            } else {
                path.addLine(to: pt)
            }
        }
        return path
    }

    public static func wayfinderRoadPath(shimmer: HorizonWayfinderShimmerLayout) -> CGPath {
        let path = CGMutablePath()
        let midX = (shimmer.startXPt + shimmer.endXPt) * 0.5
        path.move(to: CGPoint(x: shimmer.startXPt, y: shimmer.baselineYPt + 5))
        path.addCurve(
            to: CGPoint(x: shimmer.endXPt, y: shimmer.baselineYPt - 3),
            control1: CGPoint(x: (shimmer.startXPt + midX) * 0.5, y: shimmer.baselineYPt - 7),
            control2: CGPoint(x: (midX + shimmer.endXPt) * 0.5, y: shimmer.baselineYPt + 8)
        )
        return path
    }
}

/// Pure cross-platform geometry, solar-arc watercolor palette interpolation, and `LocalRoutine` mapping.
public enum HorizonSceneGeometry: Sendable {
    public static let minWayfinderDelayMinutes = 6
    public static let fullFillOrbDiameterPt: CGFloat = 96
    public static let restingOrbDiameterPt: CGFloat = 38
    private static let minutesPerDay = 1440
    private static let phaseBlendWindowMin: CGFloat = 45

    private struct RawSkyPalette {
        let zenith: UInt32
        let upperMid: UInt32
        let lowerMid: UInt32
        let horizonGlow: UInt32
        let distantHill: UInt32
        let meadow: UInt32
        let lampCore: UInt32
        let lampHalo: UInt32
        let structureInk: UInt32
        let structureFill: UInt32
        let windowGlow: UInt32
    }

    public static func normalizeMinuteOfDay(_ rawMinute: Int) -> Int {
        let m = rawMinute % minutesPerDay
        return m < 0 ? m + minutesPerDay : m
    }

    public static func classifySkyPhase(_ localMinuteOfDay: Int) -> HorizonSkyPhase {
        let minute = normalizeMinuteOfDay(localMinuteOfDay)
        switch minute {
        case 300..<510: return .dawn
        case 510..<990: return .daylight
        case 990..<1200: return .goldenHour
        default: return .twilight
        }
    }

    public static func isMoonMinute(_ localMinuteOfDay: Int) -> Bool {
        let minute = normalizeMinuteOfDay(localMinuteOfDay)
        return minute < 360 || minute >= 1140
    }

    public static func formatClockHm(_ localMinuteOfDay: Int) -> String {
        let minute = normalizeMinuteOfDay(localMinuteOfDay)
        return String(format: "%02d:%02d", minute / 60, minute % 60)
    }

    public static func monogramFor(_ displayName: String) -> String {
        let words = displayName.split(whereSeparator: { $0.isWhitespace })
        guard let first = words.first?.first else { return "?" }
        let head = String(first).uppercased()
        let tail = words.count > 1 ? (words.last?.first.map { String($0).uppercased() } ?? "") : ""
        return head + tail
    }

    public static func interpolatedHeightPt(
        expandFraction: CGFloat,
        signals: HorizonAmbientSignals,
        fullViewportHeightPt: CGFloat,
        compactedRiver: Bool = false,
        reduceMotion: Bool = false
    ) -> CGFloat {
        let clamped = min(max(expandFraction, 0), 1)
        let base = LivingHorizonPhysics.initial(signals: signals, reduceMotion: reduceMotion)
        let restingPt =
            compactedRiver
            ? CGFloat(LivingHorizonPhysics.height0xPt)
            : CGFloat(base.headerHeightPt)
        let fullPt = max(fullViewportHeightPt, restingPt)
        return lerpCGFloat(restingPt, fullPt, clamped)
    }

    public static func mapDragXToRoutineAdjustment(
        touchXPt: CGFloat,
        canvasWidthPt: CGFloat,
        isRtl: Bool
    ) -> HorizonRoutineDragAdjustment {
        let safeWidth = max(canvasWidthPt, 1)
        let margin = safeWidth * 0.08
        let usable = max(safeWidth - 2 * margin, 1)
        let rawNorm = min(max((touchXPt - margin) / usable, 0), 1)
        let solarProgress = isRtl ? (1 - rawNorm) : rawNorm
        let rawMinute = Int((solarProgress * CGFloat(minutesPerDay)).rounded())
        let rounded = LocalRoutineEngine.roundTo30Min(rawMinute) % minutesPerDay
        return routineAdjustmentForMinute(rounded)
    }

    public static func stepRoutineMinute(
        currentMinuteOfDay: Int,
        deltaMinutes: Int
    ) -> HorizonRoutineDragAdjustment {
        let stepped = normalizeMinuteOfDay(currentMinuteOfDay + deltaMinutes)
        let rounded = LocalRoutineEngine.roundTo30Min(stepped) % minutesPerDay
        return routineAdjustmentForMinute(rounded)
    }

    public static func routineAdjustmentForMinute(_ localMinuteOfDay: Int) -> HorizonRoutineDragAdjustment {
        let minute = normalizeMinuteOfDay(localMinuteOfDay)
        let kind: RoutineWindowKind
        let zone: VipiTownZone
        let vibe: VipiTownVibe
        if minute < 420 || minute >= 1320 {
            kind = .downtime
            zone = .sleeping
            vibe = .quiet
        } else if (540..<720).contains(minute) || (810..<1020).contains(minute) {
            kind = .focus
            zone = .work
            vibe = .focus
        } else if (720..<810).contains(minute) {
            kind = .lunch
            zone = .cafe
            vibe = .relaxed
        } else {
            kind = .afterWork
            zone = .home
            vibe = .around
        }
        return HorizonRoutineDragAdjustment(
            quantizedMinuteOfDay: minute,
            formattedClock: formatClockHm(minute),
            isMoonLamp: isMoonMinute(minute),
            windowKind: kind,
            zone: zone,
            vibe: vibe
        )
    }

    public static func solarArcPoint(
        localMinuteOfDay: Int,
        canvasWidthPt: CGFloat,
        canvasHeightPt: CGFloat,
        expandFraction: CGFloat,
        isRtl: Bool
    ) -> CGPoint {
        let clamped = min(max(expandFraction, 0), 1)
        let progress = CGFloat(normalizeMinuteOfDay(localMinuteOfDay)) / CGFloat(minutesPerDay)
        let ltrXNorm = 0.10 + 0.80 * progress
        let xNorm = isRtl ? (1 - ltrXNorm) : ltrXNorm
        let arch = CGFloat(sin(Double(progress) * Double.pi))
        let lowYNorm = lerpCGFloat(0.56, 0.46, clamped)
        let peakLiftNorm = lerpCGFloat(0.26, 0.28, clamped)
        let yNorm = min(max(lowYNorm - peakLiftNorm * arch, 0.12), 0.72)
        return CGPoint(x: canvasWidthPt * xNorm, y: canvasHeightPt * yNorm)
    }

    public static func resolveSkyWash(
        localMinuteOfDay: Int,
        darkTheme: Bool,
        aloneTimeActive: Bool,
        activeRitualWindow: Bool,
        expandFraction: CGFloat = 1
    ) -> HorizonSkyWash {
        let minute = normalizeMinuteOfDay(localMinuteOfDay)
        let primaryPhase = classifySkyPhase(minute)
        let (baseA, baseB, blendT) = phaseBlendPair(minute: minute, darkTheme: darkTheme)

        var zenith = lerpArgb(baseA.zenith, baseB.zenith, blendT)
        var upperMid = lerpArgb(baseA.upperMid, baseB.upperMid, blendT)
        var lowerMid = lerpArgb(baseA.lowerMid, baseB.lowerMid, blendT)
        var horizonGlow = lerpArgb(baseA.horizonGlow, baseB.horizonGlow, blendT)
        var distantHill = lerpArgb(baseA.distantHill, baseB.distantHill, blendT)
        var meadow = lerpArgb(baseA.meadow, baseB.meadow, blendT)
        var lampCore = lerpArgb(baseA.lampCore, baseB.lampCore, blendT)
        var lampHalo = lerpArgb(baseA.lampHalo, baseB.lampHalo, blendT)
        let structureInk = lerpArgb(baseA.structureInk, baseB.structureInk, blendT)
        var structureFill = lerpArgb(baseA.structureFill, baseB.structureFill, blendT)
        var windowGlow = lerpArgb(baseA.windowGlow, baseB.windowGlow, blendT)

        if aloneTimeActive {
            let anchor: UInt32 = darkTheme ? 0xFF33_292E : 0xFFE9_DFD4
            zenith = desaturateTowardSanctuary(zenith, anchor: anchor, grayMix: 0.44, anchorMix: 0.34)
            upperMid = desaturateTowardSanctuary(upperMid, anchor: anchor, grayMix: 0.44, anchorMix: 0.36)
            lowerMid = desaturateTowardSanctuary(lowerMid, anchor: anchor, grayMix: 0.42, anchorMix: 0.38)
            horizonGlow = desaturateTowardSanctuary(horizonGlow, anchor: anchor, grayMix: 0.38, anchorMix: 0.36)
            distantHill = desaturateTowardSanctuary(distantHill, anchor: anchor, grayMix: 0.40, anchorMix: 0.30)
            meadow = desaturateTowardSanctuary(meadow, anchor: anchor, grayMix: 0.42, anchorMix: 0.28)
            lampCore = desaturateTowardSanctuary(lampCore, anchor: anchor, grayMix: 0.30, anchorMix: 0.22)
            lampHalo = desaturateTowardSanctuary(lampHalo, anchor: anchor, grayMix: 0.38, anchorMix: 0.32)
            structureFill = desaturateTowardSanctuary(structureFill, anchor: anchor, grayMix: 0.35, anchorMix: 0.24)
            windowGlow = desaturateTowardSanctuary(windowGlow, anchor: anchor, grayMix: 0.35, anchorMix: 0.25)
        }

        let clamped = min(max(expandFraction, 0), 1)
        let ritualAlpha: CGFloat = activeRitualWindow ? lerpCGFloat(0.10, 0.24, clamped) : 0
        let grainAlpha: CGFloat = darkTheme ? 0.036 : 0.045

        return HorizonSkyWash(
            phase: primaryPhase,
            zenithArgb: zenith,
            upperMidArgb: upperMid,
            lowerMidArgb: lowerMid,
            horizonGlowArgb: horizonGlow,
            distantHillArgb: distantHill,
            foregroundMeadowArgb: meadow,
            lampCoreArgb: lampCore,
            lampHaloArgb: lampHalo,
            structureInkArgb: structureInk,
            structureFillArgb: structureFill,
            windowWarmGlowArgb: windowGlow,
            paperGrainAlpha: grainAlpha,
            ritualVignetteAlpha: ritualAlpha,
            isSanctuaryDesaturated: aloneTimeActive
        )
    }

    public static func resolveScene(_ input: HorizonSceneInput) -> HorizonSceneLayout {
        let clampedExpand = min(max(input.expandFraction, 0), 1)
        let width = max(input.viewportWidthPt, 120)
        let activePeers = input.peers.filter { $0.resolvedStructure(nowMs: input.nowMs) != nil }
        let signals = HorizonAmbientSignals(
            aroundPeerCount: activePeers.count + input.broadcastItems.count,
            activeRitualWindow: input.activeRitualWindow,
            untriedDropCount: input.activeParcel != nil ? 1 : 0,
            commuteDelayMinutes: input.commuteDelayMinutes
        )
        let snapshot = buildContinuousSnapshot(
            signals: signals,
            expandFraction: clampedExpand,
            compactedRiver: input.compactedRiver,
            reduceMotion: input.reduceMotion
        )
        let height = interpolatedHeightPt(
            expandFraction: clampedExpand,
            signals: signals,
            fullViewportHeightPt: input.viewportHeightPt,
            compactedRiver: input.compactedRiver,
            reduceMotion: input.reduceMotion
        )
        let ridgeY = height * lerpCGFloat(0.76, 0.68, clampedExpand)
        let skyWash = resolveSkyWash(
            localMinuteOfDay: input.localMinuteOfDay,
            darkTheme: input.darkTheme,
            aloneTimeActive: input.aloneTimeActive,
            activeRitualWindow: input.activeRitualWindow,
            expandFraction: clampedExpand
        )
        let lamp = resolveLampLayout(
            localMinuteOfDay: input.localMinuteOfDay,
            width: width,
            height: height,
            expand: clampedExpand,
            isRtl: input.isRtl
        )
        let (structures, orbs) = resolveOccupiedStructuresAndOrbs(
            activePeers: activePeers,
            nowMs: input.nowMs,
            width: width,
            ridgeY: ridgeY,
            expand: clampedExpand,
            isRtl: input.isRtl
        )
        let broadcastCluster = resolveBroadcastCluster(
            items: input.broadcastItems,
            width: width,
            height: height,
            expand: clampedExpand,
            isRtl: input.isRtl
        )
        let pebble = resolveEnvelopePebble(
            heldCount: input.heldAlertCount,
            width: width,
            height: height,
            ridgeY: ridgeY,
            expand: clampedExpand,
            isRtl: input.isRtl
        )
        let shimmer = resolveWayfinderShimmer(
            delayMinutes: input.commuteDelayMinutes,
            width: width,
            ridgeY: ridgeY,
            isRtl: input.isRtl
        )
        let wrappedParcel = resolveWrappedParcel(
            parcel: input.activeParcel,
            width: width,
            height: height,
            ridgeY: ridgeY,
            expand: clampedExpand
        )
        let durationMs =
            input.reduceMotion
            ? LivingHorizonPhysics.reducedMotionFadeMs
            : LivingHorizonPhysics.springDurationMs

        return HorizonSceneLayout(
            expandFraction: clampedExpand,
            canvasWidthPt: width,
            canvasHeightPt: height,
            horizonRidgeYPt: ridgeY,
            snapshot: snapshot,
            skyWash: skyWash,
            transitionDurationMs: durationMs,
            isCalmEmptyDaySky: structures.isEmpty,
            isRtl: input.isRtl,
            reduceMotion: input.reduceMotion,
            lamp: lamp,
            structures: structures,
            peerOrbs: orbs,
            broadcastCluster: broadcastCluster,
            heldEnvelopePebble: pebble,
            wayfinderShimmer: shimmer,
            wrappedParcel: wrappedParcel
        )
    }

    private static func buildContinuousSnapshot(
        signals: HorizonAmbientSignals,
        expandFraction: CGFloat,
        compactedRiver: Bool,
        reduceMotion: Bool
    ) -> HorizonSnapshot {
        let base = LivingHorizonPhysics.initial(signals: signals, reduceMotion: reduceMotion)
        if expandFraction >= 0.5 {
            return LivingHorizonPhysics.onTapOrAccessibilityToggle(
                current: base,
                signals: signals,
                reduceMotion: reduceMotion
            )
        }
        if compactedRiver {
            return LivingHorizonPhysics.onRiverScroll(
                current: base,
                newScrollOffsetPt: LivingHorizonPhysics.compactScrollPt,
                signals: signals,
                reduceMotion: reduceMotion
            )
        }
        return base
    }

    private static func resolveLampLayout(
        localMinuteOfDay: Int,
        width: CGFloat,
        height: CGFloat,
        expand: CGFloat,
        isRtl: Bool
    ) -> HorizonLampLayout {
        let rounded = LocalRoutineEngine.roundTo30Min(normalizeMinuteOfDay(localMinuteOfDay)) % minutesPerDay
        let pt = solarArcPoint(
            localMinuteOfDay: rounded,
            canvasWidthPt: width,
            canvasHeightPt: height,
            expandFraction: expand,
            isRtl: isRtl
        )
        let adjustment = routineAdjustmentForMinute(rounded)
        let radius = lerpCGFloat(13, 24, expand)
        return HorizonLampLayout(
            centerXPt: pt.x,
            centerYPt: pt.y,
            radiusPt: radius,
            haloRadiusPt: radius * lerpCGFloat(1.9, 2.5, expand),
            isMoonLamp: adjustment.isMoonLamp,
            quantizedMinuteOfDay: adjustment.quantizedMinuteOfDay,
            formattedClock: adjustment.formattedClock,
            routineWindowKind: adjustment.windowKind,
            routineZone: adjustment.zone,
            routineVibe: adjustment.vibe
        )
    }

    private static func resolveOccupiedStructuresAndOrbs(
        activePeers: [HorizonPeerPresence],
        nowMs: Int64,
        width: CGFloat,
        ridgeY: CGFloat,
        expand: CGFloat,
        isRtl: Bool
    ) -> ([HorizonStructureLayout], [HorizonPeerOrbLayout]) {
        guard !activePeers.isEmpty else { return ([], []) }
        var orderedKeys: [HorizonStructureId] = []
        var grouped: [HorizonStructureId: [HorizonPeerPresence]] = [:]
        for peer in activePeers {
            guard let structureId = peer.resolvedStructure(nowMs: nowMs) else { continue }
            if grouped[structureId] == nil {
                orderedKeys.append(structureId)
                grouped[structureId] = []
            }
            grouped[structureId]?.append(peer)
        }
        guard !orderedKeys.isEmpty else { return ([], []) }

        let count = orderedKeys.count
        let margin = width * 0.16
        let span = max(width - 2 * margin, 1)
        let structureWidth = lerpCGFloat(46, 118, expand)
        let structureHeight = lerpCGFloat(30, 84, expand)
        let structureOpacity = lerpCGFloat(0.28, 1.0, expand)
        let orbDiameter = lerpCGFloat(restingOrbDiameterPt, fullFillOrbDiameterPt, expand)

        var structures: [HorizonStructureLayout] = []
        var orbs: [HorizonPeerOrbLayout] = []

        for (index, structureId) in orderedKeys.enumerated() {
            let occupants = grouped[structureId] ?? []
            let ltrFrac = count == 1 ? 0.5 : CGFloat(index) / CGFloat(count - 1)
            let frac = isRtl ? (1 - ltrFrac) : ltrFrac
            let centerX = count == 1 ? (width * 0.5) : (margin + span * frac)
            structures.append(
                HorizonStructureLayout(
                    structureId: structureId,
                    centerXPt: centerX,
                    baselineYPt: ridgeY,
                    widthPt: structureWidth,
                    heightPt: structureHeight,
                    opacity: structureOpacity,
                    occupantPeerIds: occupants.map(\.peerId)
                )
            )

            let occCount = occupants.count
            let spreadStep = min(orbDiameter * 0.78, max(width / CGFloat(activePeers.count + 2), 28))
            for (occIdx, peer) in occupants.enumerated() {
                let centeredIdx = CGFloat(occIdx) - CGFloat(occCount - 1) / 2.0
                let signedOffset = (isRtl ? -centeredIdx : centeredIdx) * spreadStep
                let minX = orbDiameter * 0.55
                let maxX = max(minX, width - orbDiameter * 0.55)
                let orbX = min(max(centerX + signedOffset, minX), maxX)
                let arcLift = CGFloat(cos(Double(centeredIdx) * 0.45)) * lerpCGFloat(4, 12, expand)
                let orbY = max(orbDiameter * 0.55, ridgeY - structureHeight * 0.58 - orbDiameter * 0.34 - arcLift)
                let slot = ((peer.avatarSlot % 4) + 4) % 4
                orbs.append(
                    HorizonPeerOrbLayout(
                        peerId: peer.peerId,
                        displayName: peer.displayName,
                        monogram: monogramFor(peer.displayName),
                        structureId: structureId,
                        centerXPt: orbX,
                        centerYPt: orbY,
                        diameterPt: orbDiameter,
                        avatarSlot: slot,
                        avatarJpeg: peer.avatarJpeg,
                        isWalkieReady: peer.isWalkieReady,
                        audioRippleRings: peer.isWalkieReady ? 2 : 0,
                        showsChatterBubble: peer.hasActiveChatter
                    )
                )
            }
        }
        return (structures, orbs)
    }

    private static func resolveBroadcastCluster(
        items: [HorizonBroadcastBubbleItem],
        width: CGFloat,
        height: CGFloat,
        expand: CGFloat,
        isRtl: Bool
    ) -> HorizonBroadcastClusterLayout? {
        guard !items.isEmpty else { return nil }
        let clusterW = lerpCGFloat(64, 128, expand)
        let clusterH = lerpCGFloat(30, 54, expand)
        let ltrX = width - clusterW * 0.62 - 14
        let cx = isRtl ? (width - ltrX) : ltrX
        let cy = max(clusterH * 0.6, lerpCGFloat(height * 0.34, height * 0.22, expand))
        let top3 = Array(items.prefix(3))
        return HorizonBroadcastClusterLayout(
            centerXPt: cx,
            centerYPt: cy,
            widthPt: clusterW,
            heightPt: clusterH,
            totalCount: items.count,
            previewMonograms: top3.map { monogramFor($0.senderName) },
            previewAvatarSlots: top3.map { (($0.avatarSlot % 4) + 4) % 4 },
            hasFreshBroadcast: items.contains(where: \.isFresh)
        )
    }

    private static func resolveEnvelopePebble(
        heldCount: Int,
        width: CGFloat,
        height: CGFloat,
        ridgeY: CGFloat,
        expand: CGFloat,
        isRtl: Bool
    ) -> HorizonEnvelopePebbleLayout? {
        guard heldCount > 0 else { return nil }
        let pebbleW = lerpCGFloat(42, 56, expand)
        let pebbleH = lerpCGFloat(28, 38, expand)
        let ltrX = 18 + pebbleW * 0.5
        let cx = isRtl ? (width - ltrX) : ltrX
        let cy = min(ridgeY + lerpCGFloat(6, 26, expand), height - pebbleH * 0.62)
        return HorizonEnvelopePebbleLayout(
            centerXPt: cx,
            centerYPt: cy,
            widthPt: pebbleW,
            heightPt: pebbleH,
            heldCount: heldCount
        )
    }

    private static func resolveWayfinderShimmer(
        delayMinutes: Int,
        width: CGFloat,
        ridgeY: CGFloat,
        isRtl: Bool
    ) -> HorizonWayfinderShimmerLayout? {
        guard delayMinutes >= minWayfinderDelayMinutes else { return nil }
        let segWidth = min(width * 0.26, 118)
        let ltrStart = width - segWidth - 14
        let ltrEnd = width - 14
        let startX = isRtl ? (width - ltrStart) : ltrStart
        let endX = isRtl ? (width - ltrEnd) : ltrEnd
        return HorizonWayfinderShimmerLayout(
            startXPt: startX,
            endXPt: endX,
            baselineYPt: ridgeY + 4,
            delayMinutes: delayMinutes
        )
    }

    private static func resolveWrappedParcel(
        parcel: HorizonParcelSummary?,
        width: CGFloat,
        height: CGFloat,
        ridgeY: CGFloat,
        expand: CGFloat
    ) -> HorizonWrappedParcelLayout? {
        guard let parcel, parcel.cardCount > 0 else { return nil }
        let cardW = min(width - 48, lerpCGFloat(168, 252, expand))
        let cardH = lerpCGFloat(38, 64, expand)
        let cx = width * 0.5
        let targetY = lerpCGFloat(
            ridgeY - 2,
            min(ridgeY + (height - ridgeY) * 0.48, height - cardH * 0.72),
            expand
        )
        let minY = cardH * 0.55
        let maxY = max(minY, height - cardH * 0.58)
        return HorizonWrappedParcelLayout(
            centerXPt: cx,
            centerYPt: min(max(targetY, minY), maxY),
            widthPt: cardW,
            heightPt: cardH,
            summary: parcel
        )
    }

    private static func paletteForPhase(_ phase: HorizonSkyPhase, darkTheme: Bool) -> RawSkyPalette {
        if !darkTheme {
            switch phase {
            case .dawn:
                return RawSkyPalette(
                    zenith: 0xFF6B_5978, upperMid: 0xFFC7_8687, lowerMid: 0xFFF3_BFAE,
                    horizonGlow: 0xFFFF_EFE0, distantHill: 0xFFD7_AFA8, meadow: 0xFFEA_D7CB,
                    lampCore: 0xFFFF_E5A3, lampHalo: 0xFFF7_B9A1, structureInk: 0xFF47_2C3B,
                    structureFill: 0xFFF5_E5DA, windowGlow: 0xFFF7_D58B
                )
            case .daylight:
                return RawSkyPalette(
                    zenith: 0xFFD7_E5E3, upperMid: 0xFFEB_E8E0, lowerMid: 0xFFF8_ECDD,
                    horizonGlow: 0xFFFF_F8EF, distantHill: 0xFFD6_CFC4, meadow: 0xFFEB_DDD0,
                    lampCore: 0xFFFF_E39A, lampHalo: 0xFFFA_D3A2, structureInk: 0xFF35_2233,
                    structureFill: 0xFFFF_F7EE, windowGlow: 0xFFF6_DB8D
                )
            case .goldenHour:
                return RawSkyPalette(
                    zenith: 0xFF8C_5368, upperMid: 0xFFD1_7D74, lowerMid: 0xFFF4_BAAA,
                    horizonGlow: 0xFFFB_E2BB, distantHill: 0xFFC3_847B, meadow: 0xFFE5_C4B5,
                    lampCore: 0xFFFF_E79E, lampHalo: 0xFFF7_B28B, structureInk: 0xFF3D_2232,
                    structureFill: 0xFFF9_E6DC, windowGlow: 0xFFFF_DE8A
                )
            case .twilight:
                return RawSkyPalette(
                    zenith: 0xFF28_1F31, upperMid: 0xFF46_3247, lowerMid: 0xFF6F_4B5C,
                    horizonGlow: 0xFFA2_7677, distantHill: 0xFF3A_2939, meadow: 0xFF2D_212C,
                    lampCore: 0xFFFF_F2D6, lampHalo: 0xFFC7_A8BA, structureInk: 0xFFF4_E4DB,
                    structureFill: 0xFF3D_2D3B, windowGlow: 0xFFF6_D58E
                )
            }
        }
        switch phase {
        case .dawn:
            return RawSkyPalette(
                zenith: 0xFF24_1C2D, upperMid: 0xFF4E_3446, lowerMid: 0xFF7B_4E56,
                horizonGlow: 0xFFA3_6E6B, distantHill: 0xFF3B_2935, meadow: 0xFF2B_2029,
                lampCore: 0xFFFF_E3A4, lampHalo: 0xFFB8_7874, structureInk: 0xFFF6_E7E0,
                structureFill: 0xFF3C_2B36, windowGlow: 0xFFF6_D68B
            )
        case .daylight:
            return RawSkyPalette(
                zenith: 0xFF24_2631, upperMid: 0xFF32_3640, lowerMid: 0xFF46_424A,
                horizonGlow: 0xFF5D_5053, distantHill: 0xFF34_2B34, meadow: 0xFF28_2028,
                lampCore: 0xFFFF_E4A6, lampHalo: 0xFF9F_8776, structureInk: 0xFFF9_ECE4,
                structureFill: 0xFF38_2C36, windowGlow: 0xFFF2_D48F
            )
        case .goldenHour:
            return RawSkyPalette(
                zenith: 0xFF2B_1E2D, upperMid: 0xFF5A_3546, lowerMid: 0xFF87_4D56,
                horizonGlow: 0xFFB3_766A, distantHill: 0xFF42_2A35, meadow: 0xFF2E_2029,
                lampCore: 0xFFFF_E49F, lampHalo: 0xFFC5_7D6E, structureInk: 0xFFF9_ECE4,
                structureFill: 0xFF42_2D37, windowGlow: 0xFFFF_DC8E
            )
        case .twilight:
            return RawSkyPalette(
                zenith: 0xFF19_1420, upperMid: 0xFF29_2033, lowerMid: 0xFF3E_2D42,
                horizonGlow: 0xFF5B_4150, distantHill: 0xFF25_1C28, meadow: 0xFF1E_1720,
                lampCore: 0xFFFF_F0D4, lampHalo: 0xFF7D_6880, structureInk: 0xFFF2_E2D9,
                structureFill: 0xFF2F_2330, windowGlow: 0xFFEE_C97F
            )
        }
    }

    private static func phaseBlendPair(
        minute: Int,
        darkTheme: Bool
    ) -> (RawSkyPalette, RawSkyPalette, CGFloat) {
        let current = classifySkyPhase(minute)
        let currentPalette = paletteForPhase(current, darkTheme: darkTheme)
        let boundaries: [(Int, HorizonSkyPhase, HorizonSkyPhase)] = [
            (300, .twilight, .dawn),
            (510, .dawn, .daylight),
            (990, .daylight, .goldenHour),
            (1200, .goldenHour, .twilight)
        ]
        for (boundary, fromPhase, toPhase) in boundaries {
            let delta = CGFloat(minute - boundary)
            if abs(delta) <= phaseBlendWindowMin {
                let t = min(max((delta + phaseBlendWindowMin) / (2 * phaseBlendWindowMin), 0), 1)
                return (
                    paletteForPhase(fromPhase, darkTheme: darkTheme),
                    paletteForPhase(toPhase, darkTheme: darkTheme),
                    t
                )
            }
        }
        return (currentPalette, currentPalette, 0)
    }

    public static func lerpCGFloat(_ start: CGFloat, _ stop: CGFloat, _ fraction: CGFloat) -> CGFloat {
        let t = min(max(fraction, 0), 1)
        return start + (stop - start) * t
    }

    public static func lerpArgb(_ startArgb: UInt32, _ stopArgb: UInt32, _ fraction: CGFloat) -> UInt32 {
        let t = min(max(fraction, 0), 1)
        let a0 = CGFloat((startArgb >> 24) & 0xFF)
        let r0 = CGFloat((startArgb >> 16) & 0xFF)
        let g0 = CGFloat((startArgb >> 8) & 0xFF)
        let b0 = CGFloat(startArgb & 0xFF)

        let a1 = CGFloat((stopArgb >> 24) & 0xFF)
        let r1 = CGFloat((stopArgb >> 16) & 0xFF)
        let g1 = CGFloat((stopArgb >> 8) & 0xFF)
        let b1 = CGFloat(stopArgb & 0xFF)

        let a = UInt32(min(max(Int((a0 + (a1 - a0) * t).rounded()), 0), 255))
        let r = UInt32(min(max(Int((r0 + (r1 - r0) * t).rounded()), 0), 255))
        let g = UInt32(min(max(Int((g0 + (g1 - g0) * t).rounded()), 0), 255))
        let b = UInt32(min(max(Int((b0 + (b1 - b0) * t).rounded()), 0), 255))
        return (a << 24) | (r << 16) | (g << 8) | b
    }

    public static func desaturateTowardSanctuary(
        _ argb: UInt32,
        anchor: UInt32,
        grayMix: CGFloat,
        anchorMix: CGFloat
    ) -> UInt32 {
        let r = CGFloat((argb >> 16) & 0xFF)
        let g = CGFloat((argb >> 8) & 0xFF)
        let b = CGFloat(argb & 0xFF)
        let luma = 0.299 * r + 0.587 * g + 0.114 * b
        let sr = UInt32(min(max(Int(lerpCGFloat(r, luma, grayMix).rounded()), 0), 255))
        let sg = UInt32(min(max(Int(lerpCGFloat(g, luma, grayMix).rounded()), 0), 255))
        let sb = UInt32(min(max(Int(lerpCGFloat(b, luma, grayMix).rounded()), 0), 255))
        let softened: UInt32 = (0xFF << 24) | (sr << 16) | (sg << 8) | sb
        return lerpArgb(softened, anchor, anchorMix)
    }
}
