import Foundation

/// Pure-core state machine, scroll/detent physics, gesture axis classifier, isolated Room draft
/// buffer, zero-tab Universal Omnibar router, and 3-tier `LocalPresenceArbiter` for **The Living
/// Horizon (`0× / 1× / 2×`)**.
public enum HorizonZoomStage: String, CaseIterable, Equatable, Hashable, Sendable {
    case compacted0x = "0x"
    case resting1x = "1x"
    case expanded2x = "2x"
}

public enum HorizonMotionMode: String, Equatable, Hashable, Sendable {
    case spring = "spring"
    case reducedFade = "reduced_fade"
}

public enum HorizonTouchAxisOwner: String, Equatable, Hashable, Sendable {
    case systemBackEdge = "system_back_edge"
    case horizontalRowSwipe = "horizontal_row_swipe"
    case verticalRiverOrHorizon = "vertical_river_or_horizon"
}

public struct HorizonAmbientSignals: Equatable, Hashable, Sendable {
    public let aroundPeerCount: Int
    public let activeRitualWindow: Bool
    public let untriedDropCount: Int
    public let commuteDelayMinutes: Int

    public init(
        aroundPeerCount: Int = 0,
        activeRitualWindow: Bool = false,
        untriedDropCount: Int = 0,
        commuteDelayMinutes: Int = 0
    ) {
        self.aroundPeerCount = aroundPeerCount
        self.activeRitualWindow = activeRitualWindow
        self.untriedDropCount = untriedDropCount
        self.commuteDelayMinutes = commuteDelayMinutes
    }

    public var hasLivePeekContent: Bool {
        aroundPeerCount > 0 || activeRitualWindow || untriedDropCount > 0 || commuteDelayMinutes >= 6
    }
}

public struct HorizonSnapshot: Equatable, Hashable, Sendable {
    public let stage: HorizonZoomStage
    public let riverScrollOffsetPt: Int
    public let savedRiverScrollOffsetPt: Int
    public var headerHeightPt: Int
    public let transitionDurationMs: Int
    public let motionMode: HorizonMotionMode
    public var emitsHapticDetentTick: Bool
    public let calmEmptySky: Bool
}

public enum LivingHorizonPhysics: Sendable {
    public static let height0xPt = 52
    public static let height1xCalmPt = 76
    public static let height1xLivePt = 116
    public static let stageExpandTravelPt = 240
    public static let snapDetentBp = 3_500
    public static let flingVelocityPtPerSec = 650
    public static let flingMinPullBp = 1_000
    public static let compactScrollPt = 72
    public static let restore1xScrollPt = 24
    public static let springDurationMs = 320
    public static let reducedMotionFadeMs = 120
    public static let leadingEdgePopPt = 20
    public static let horizontalRatioBp = 14_000

    public static func initial(
        signals: HorizonAmbientSignals = HorizonAmbientSignals(),
        reduceMotion: Bool = false
    ) -> HorizonSnapshot {
        let calm = !signals.hasLivePeekContent
        return HorizonSnapshot(
            stage: .resting1x,
            riverScrollOffsetPt: 0,
            savedRiverScrollOffsetPt: 0,
            headerHeightPt: calm ? height1xCalmPt : height1xLivePt,
            transitionDurationMs: reduceMotion ? reducedMotionFadeMs : springDurationMs,
            motionMode: reduceMotion ? .reducedFade : .spring,
            emitsHapticDetentTick: false,
            calmEmptySky: calm
        )
    }

    public static func onRiverScroll(
        current: HorizonSnapshot,
        newScrollOffsetPt: Int,
        signals: HorizonAmbientSignals,
        reduceMotion: Bool
    ) -> HorizonSnapshot {
        if current.stage == .expanded2x { return current }
        let clamped = max(0, newScrollOffsetPt)
        let nextStage: HorizonZoomStage
        if clamped >= compactScrollPt {
            nextStage = .compacted0x
        } else if current.stage == .compacted0x && clamped > restore1xScrollPt {
            nextStage = .compacted0x
        } else {
            nextStage = .resting1x
        }
        return buildSettledSnapshot(
            stage: nextStage,
            riverOffsetPt: clamped,
            savedOffsetPt: clamped,
            signals: signals,
            reduceMotion: reduceMotion,
            haptic: false
        )
    }

    public static func onVerticalPullRelease(
        current: HorizonSnapshot,
        pullDistancePt: Int,
        flingVelocityPtPerSec velocity: Int,
        gestureStartedAtTop: Bool,
        signals: HorizonAmbientSignals,
        reduceMotion: Bool
    ) -> HorizonSnapshot {
        if current.stage != .expanded2x {
            if !gestureStartedAtTop || current.riverScrollOffsetPt > 0 || pullDistancePt <= 0 {
                var unchanged = current
                unchanged.emitsHapticDetentTick = false
                return unchanged
            }
            let pullBp = (pullDistancePt * 10_000) / stageExpandTravelPt
            let shouldExpand =
                pullBp >= snapDetentBp
                || (velocity >= flingVelocityPtPerSec && pullBp >= flingMinPullBp)
            if shouldExpand {
                return buildSettledSnapshot(
                    stage: .expanded2x,
                    riverOffsetPt: 0,
                    savedOffsetPt: current.riverScrollOffsetPt,
                    signals: signals,
                    reduceMotion: reduceMotion,
                    haptic: !reduceMotion
                )
            }
            return buildSettledSnapshot(
                stage: .resting1x,
                riverOffsetPt: current.riverScrollOffsetPt,
                savedOffsetPt: current.riverScrollOffsetPt,
                signals: signals,
                reduceMotion: reduceMotion,
                haptic: false
            )
        }

        let collapsePullPt = max(0, -pullDistancePt)
        let collapseBp = (collapsePullPt * 10_000) / stageExpandTravelPt
        let shouldCollapse =
            collapseBp >= snapDetentBp
            || (velocity <= -flingVelocityPtPerSec && collapseBp >= flingMinPullBp)
        if !shouldCollapse {
            var unchanged = current
            unchanged.emitsHapticDetentTick = false
            return unchanged
        }
        return collapseFromStage(current: current, signals: signals, reduceMotion: reduceMotion)
    }

    public static func onTapOrAccessibilityToggle(
        current: HorizonSnapshot,
        signals: HorizonAmbientSignals,
        reduceMotion: Bool
    ) -> HorizonSnapshot {
        if current.stage == .expanded2x {
            return collapseFromStage(current: current, signals: signals, reduceMotion: reduceMotion)
        }
        return buildSettledSnapshot(
            stage: .expanded2x,
            riverOffsetPt: current.riverScrollOffsetPt,
            savedOffsetPt: current.riverScrollOffsetPt,
            signals: signals,
            reduceMotion: reduceMotion,
            haptic: !reduceMotion
        )
    }

    private static func collapseFromStage(
        current: HorizonSnapshot,
        signals: HorizonAmbientSignals,
        reduceMotion: Bool
    ) -> HorizonSnapshot {
        let restored = max(0, current.savedRiverScrollOffsetPt)
        let targetStage: HorizonZoomStage = restored >= compactScrollPt ? .compacted0x : .resting1x
        return buildSettledSnapshot(
            stage: targetStage,
            riverOffsetPt: restored,
            savedOffsetPt: restored,
            signals: signals,
            reduceMotion: reduceMotion,
            haptic: !reduceMotion
        )
    }

    private static func buildSettledSnapshot(
        stage: HorizonZoomStage,
        riverOffsetPt: Int,
        savedOffsetPt: Int,
        signals: HorizonAmbientSignals,
        reduceMotion: Bool,
        haptic: Bool
    ) -> HorizonSnapshot {
        let calm = !signals.hasLivePeekContent
        let height: Int
        switch stage {
        case .compacted0x:
            height = height0xPt
        case .resting1x:
            height = calm ? height1xCalmPt : height1xLivePt
        case .expanded2x:
            height = height1xLivePt + stageExpandTravelPt
        }
        return HorizonSnapshot(
            stage: stage,
            riverScrollOffsetPt: riverOffsetPt,
            savedRiverScrollOffsetPt: savedOffsetPt,
            headerHeightPt: height,
            transitionDurationMs: reduceMotion ? reducedMotionFadeMs : springDurationMs,
            motionMode: reduceMotion ? .reducedFade : .spring,
            emitsHapticDetentTick: haptic,
            calmEmptySky: calm
        )
    }

    public static func classifyTouchAxis(
        startXPt: Int,
        viewportWidthPt: Int,
        dxPt: Int,
        dyPt: Int,
        rowSettledOffsetPt: Int,
        isRightToLeft: Bool
    ) -> HorizonTouchAxisOwner {
        if rowSettledOffsetPt == 0 && viewportWidthPt > 0 {
            let inLeadingEdge =
                isRightToLeft
                ? (viewportWidthPt - startXPt) < leadingEdgePopPt
                : startXPt < leadingEdgePopPt
            if inLeadingEdge { return .systemBackEdge }
        }
        if abs(dxPt) * 10_000 > abs(dyPt) * horizontalRatioBp {
            return .horizontalRowSwipe
        }
        return .verticalRiverOrHorizon
    }
}

public struct RoomDraft: Equatable, Hashable, Sendable {
    public let text: String
    public let hasVoiceDraft: Bool

    public init(text: String = "", hasVoiceDraft: Bool = false) {
        self.text = text
        self.hasVoiceDraft = hasVoiceDraft
    }

    public var isNonEmpty: Bool { !text.isEmpty || hasVoiceDraft }
}

public struct SentRoomMessage: Equatable, Hashable, Sendable {
    public let recipientPeerId: String
    public let text: String
    public let hadVoiceDraft: Bool
}

public struct HorizonRoomDraftStore: Equatable, Sendable {
    public private(set) var activePeerId: String?
    public private(set) var lens: String = "town"
    private var roomDrafts: [String: RoomDraft] = [:]

    public init(initialActivePeerId: String? = nil) {
        self.activePeerId = initialActivePeerId
    }

    public var tetherTargetPeerId: String? { activePeerId }

    public var sendPillAvatarPeerId: String? { activePeerId }

    public func activeDraft() -> RoomDraft {
        guard let peer = activePeerId else { return RoomDraft() }
        return roomDrafts[peer] ?? RoomDraft()
    }

    public func savedDraftPeers() -> Set<String> {
        Set(roomDrafts.compactMap { $0.value.isNonEmpty ? $0.key : nil })
    }

    @discardableResult
    public mutating func toggleLens() -> String {
        lens = lens == "town" ? "bubbles" : "town"
        return lens
    }

    public mutating func updateActiveDraft(_ text: String, hasVoiceDraft: Bool = false) {
        guard let peer = activePeerId else { return }
        let draft = RoomDraft(text: text, hasVoiceDraft: hasVoiceDraft)
        if draft.isNonEmpty {
            roomDrafts[peer] = draft
        } else {
            roomDrafts.removeValue(forKey: peer)
        }
    }

    @discardableResult
    public mutating func selectPeer(_ newPeerId: String) -> Bool {
        let changed = activePeerId != newPeerId
        activePeerId = newPeerId
        return changed
    }

    public mutating func sendActiveDraft() -> SentRoomMessage? {
        guard let peer = activePeerId, let draft = roomDrafts[peer], draft.isNonEmpty else {
            return nil
        }
        roomDrafts.removeValue(forKey: peer)
        return SentRoomMessage(
            recipientPeerId: peer,
            text: draft.text,
            hadVoiceDraft: draft.hasVoiceDraft
        )
    }

    public mutating func clearAll() {
        activePeerId = nil
        roomDrafts.removeAll()
    }
}

public enum OmnibarRouteKind: String, Equatable, Hashable, Sendable {
    case openCapabilityAtlas = "open_capability_atlas"
    case filterOrOpenPeer = "filter_or_open_peer"
    case routeWayfinder = "route_wayfinder"
    case routeMeCommand = "route_me_command"
    case routeMeJournal = "route_me_journal"
    case searchPeopleAndMessages = "search_people_and_messages"
}

public struct OmnibarRouteDecision: Equatable, Hashable, Sendable {
    public let kind: OmnibarRouteKind
    public let matchedPeerId: String?
    public let meIntent: MeBotIntent?
    public let isE2eeSurface: Bool
    public let offersSaveToMeChip: Bool

    public init(
        kind: OmnibarRouteKind,
        matchedPeerId: String? = nil,
        meIntent: MeBotIntent? = nil,
        isE2eeSurface: Bool = true,
        offersSaveToMeChip: Bool = false
    ) {
        self.kind = kind
        self.matchedPeerId = matchedPeerId
        self.meIntent = meIntent
        self.isE2eeSurface = isE2eeSurface
        self.offersSaveToMeChip = offersSaveToMeChip
    }
}

public enum HorizonOmnibarRouter: Sendable {
    private static let wayfinderPrefixes = [
        "wayfind ", "wayfinder", "traffic", "commute", "eta to "
    ]

    public static func route(
        rawInput: String,
        openAtlasTapped: Bool,
        meEngine: MeBotEngine
    ) -> OmnibarRouteDecision {
        if openAtlasTapped || rawInput.trimmingCharacters(in: .whitespacesAndNewlines) == "[atlas]" {
            return OmnibarRouteDecision(kind: .openCapabilityAtlas)
        }
        let folded = MeBotNormalizer.foldText(rawInput)
        if folded.isEmpty {
            return OmnibarRouteDecision(kind: .searchPeopleAndMessages)
        }
        let matchesWayfinder = wayfinderPrefixes.contains { prefix in
            folded == prefix.trimmingCharacters(in: .whitespaces) || folded.hasPrefix(prefix)
        }
        if matchesWayfinder {
            return OmnibarRouteDecision(kind: .routeWayfinder, isE2eeSurface: false)
        }
        if folded.hasPrefix("@") {
            let handle = String(folded.dropFirst()).split(separator: " ").first.map(String.init) ?? ""
            if let peer = meEngine.contacts.first(where: { MeBotNormalizer.foldText($0.handle) == handle }) {
                return OmnibarRouteDecision(kind: .filterOrOpenPeer, matchedPeerId: peer.id)
            }
        }
        let exactMatches = meEngine.contacts.filter {
            MeBotNormalizer.foldText($0.displayName) == folded
                || MeBotNormalizer.foldText($0.handle) == folded
        }
        if exactMatches.count == 1 {
            return OmnibarRouteDecision(kind: .filterOrOpenPeer, matchedPeerId: exactMatches[0].id)
        }

        var probe = MeBotEngine(
            knownLanguage: meEngine.knownLanguage,
            targetLanguage: meEngine.targetLanguage,
            initialContacts: meEngine.contacts,
            initialVault: meEngine.vault
        )
        let result = probe.processInput(rawInput)
        if result.intent != .journalCapture && result.confidenceBp >= MeBotEngine.tauDirectBp {
            return OmnibarRouteDecision(kind: .routeMeCommand, meIntent: result.intent)
        }
        if result.narrativeCaptured || folded.hasPrefix("note:") || folded.contains(" #") {
            return OmnibarRouteDecision(kind: .routeMeJournal, meIntent: .journalCapture)
        }
        return OmnibarRouteDecision(kind: .searchPeopleAndMessages, offersSaveToMeChip: true)
    }
}

public enum HorizonPresenceZone: String, CaseIterable, Equatable, Hashable, Sendable {
    case home = "home"
    case work = "work"
    case cafe = "cafe"
    case market = "market"
    case park = "park"
    case gym = "gym"
    case transit = "transit"
    case travel = "travel"
    case study = "study"
    case sleeping = "sleeping"
    case quietOffMap = "quiet_off_map"
}

public struct PresenceManualException: Equatable, Hashable, Sendable {
    public let zone: HorizonPresenceZone
    public let vibe: String
    public let expiresAtMs: Int64
    public let pausedQuiet: Bool

    public init(zone: HorizonPresenceZone, vibe: String, expiresAtMs: Int64, pausedQuiet: Bool = false) {
        self.zone = zone
        self.vibe = vibe
        self.expiresAtMs = expiresAtMs
        self.pausedQuiet = pausedQuiet
    }
}

public struct PresenceLocalGeofenceState: Equatable, Hashable, Sendable {
    public let zone: HorizonPresenceZone
    public let enteredAtMs: Int64?
    public let exitedAtMs: Int64?

    public init(zone: HorizonPresenceZone, enteredAtMs: Int64?, exitedAtMs: Int64? = nil) {
        self.zone = zone
        self.enteredAtMs = enteredAtMs
        self.exitedAtMs = exitedAtMs
    }
}

public struct PresenceResolution: Equatable, Hashable, Sendable {
    public let zone: HorizonPresenceZone
    public let vibe: String
    public let sourceTier: String
    public let aroundUntilMs: Int64?
    public let emitsBroadcast: Bool
    public let canViewLivePeerOccupancy: Bool
}

public enum LocalPresenceArbiter: Sendable {
    public static let geofenceDwellMs: Int64 = 180_000
    public static let maxBroadcastTtlMs: Int64 = 12 * 60 * 60 * 1_000

    public static func resolve(
        nowMs: Int64,
        localMinuteOfDay: Int,
        localDayBit: Int,
        manualException: PresenceManualException?,
        geofence: PresenceLocalGeofenceState?,
        routineWindows: [RoutineWindowKind: RoutineWindowSpec]
    ) -> PresenceResolution {
        if let manual = manualException, nowMs < manual.expiresAtMs {
            if manual.pausedQuiet || manual.zone == .quietOffMap {
                return PresenceResolution(
                    zone: .quietOffMap,
                    vibe: "quiet",
                    sourceTier: "manual_exception",
                    aroundUntilMs: manual.expiresAtMs,
                    emitsBroadcast: false,
                    canViewLivePeerOccupancy: false
                )
            }
            return PresenceResolution(
                zone: manual.zone,
                vibe: manual.vibe,
                sourceTier: "manual_exception",
                aroundUntilMs: min(manual.expiresAtMs, nowMs + maxBroadcastTtlMs),
                emitsBroadcast: true,
                canViewLivePeerOccupancy: true
            )
        }

        if let gf = geofence, isGeofenceSettledActive(nowMs: nowMs, gf: gf) {
            return PresenceResolution(
                zone: gf.zone,
                vibe: gf.zone == .work ? "focus" : "around",
                sourceTier: "local_geofence",
                aroundUntilMs: nowMs + 2 * 60 * 60 * 1_000,
                emitsBroadcast: true,
                canViewLivePeerOccupancy: true
            )
        }

        let activeRoutine = findActiveRoutineKind(
            minuteOfDay: localMinuteOfDay,
            dayBit: localDayBit,
            windows: routineWindows
        )
        let (zone, vibe): (HorizonPresenceZone, String)
        switch activeRoutine {
        case .downtime:
            (zone, vibe) = (.sleeping, "sleeping")
        case .focus:
            (zone, vibe) = (.work, "focus")
        case .lunch:
            (zone, vibe) = (.cafe, "relaxed")
        case .afterWork, .none:
            (zone, vibe) = (.home, "relaxed")
        }
        return PresenceResolution(
            zone: zone,
            vibe: vibe,
            sourceTier: "default_routine",
            aroundUntilMs: nowMs + 4 * 60 * 60 * 1_000,
            emitsBroadcast: true,
            canViewLivePeerOccupancy: true
        )
    }

    private static func isGeofenceSettledActive(nowMs: Int64, gf: PresenceLocalGeofenceState) -> Bool {
        guard let entered = gf.enteredAtMs, nowMs - entered >= geofenceDwellMs else {
            return false
        }
        if let exited = gf.exitedAtMs, nowMs - exited >= geofenceDwellMs {
            return false
        }
        return true
    }

    private static func findActiveRoutineKind(
        minuteOfDay: Int,
        dayBit: Int,
        windows: [RoutineWindowKind: RoutineWindowSpec]
    ) -> RoutineWindowKind? {
        let order: [RoutineWindowKind] = [.downtime, .focus, .lunch, .afterWork]
        for kind in order {
            guard let spec = windows[kind], (spec.daysMask & dayBit) != 0 else { continue }
            let inWindow =
                spec.startMin <= spec.endMin
                ? (minuteOfDay >= spec.startMin && minuteOfDay < spec.endMin)
                : (minuteOfDay >= spec.startMin || minuteOfDay < spec.endMin)
            if inWindow { return kind }
        }
        return nil
    }

    public static func buildWidgetAutoDecaySchedule(
        nowMs: Int64,
        peerAroundUntilMs: [Int64]
    ) -> [Int64] {
        let step15: Int64 = 15 * 60 * 1_000
        let step30: Int64 = 30 * 60 * 1_000
        var points: Set<Int64> = [nowMs]
        for until in peerAroundUntilMs where until > nowMs {
            if nowMs + step15 < until { points.insert(nowMs + step15) }
            if nowMs + step30 < until { points.insert(nowMs + step30) }
            points.insert(until)
        }
        return points.sorted()
    }
}
