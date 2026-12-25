import Foundation

/// Interactive hands-on try-it card inside a First-Friday `ParcelDefinition` (`<= 60s`).
public struct ParcelTryItCard: Equatable, Hashable, Sendable {
    public let cardId: String
    public let featureSlug: String
    public let title: String
    public let sandboxKind: String
    public let estimatedSeconds: Int
    public let supportsMeSandbox: Bool

    public init(
        cardId: String,
        featureSlug: String,
        title: String,
        sandboxKind: String,
        estimatedSeconds: Int,
        supportsMeSandbox: Bool = true
    ) {
        self.cardId = cardId
        self.featureSlug = featureSlug
        self.title = title
        self.sandboxKind = sandboxKind
        self.estimatedSeconds = estimatedSeconds
        self.supportsMeSandbox = supportsMeSandbox
    }
}

/// Validated First-Friday `Parcel` drop definition (`1..3` interactive try-it cards, `<= 60s`).
public struct ParcelDefinition: Equatable, Hashable, Sendable {
    public let parcelId: String
    public let sequenceNumber: Int
    public let title: String
    public let subtitle: String
    public let unlockAtMs: Int64
    public let activeUntilMs: Int64
    public let cards: [ParcelTryItCard]

    public var totalEstimatedSeconds: Int {
        cards.reduce(0) { $0 + $1.estimatedSeconds }
    }

    public var cardIds: Set<String> {
        Set(cards.map(\.cardId))
    }

    public init(
        parcelId: String,
        sequenceNumber: Int,
        title: String,
        subtitle: String,
        unlockAtMs: Int64,
        activeUntilMs: Int64,
        cards: [ParcelTryItCard]
    ) {
        self.parcelId = parcelId
        self.sequenceNumber = sequenceNumber
        self.title = title
        self.subtitle = subtitle
        self.unlockAtMs = unlockAtMs
        self.activeUntilMs = activeUntilMs
        self.cards = cards
    }
}

/// Local-only (`MessageVault` `parcel-unwrap-state`) per-parcel progress & permanent vanish state.
public struct ParcelProgress: Equatable, Hashable, Sendable {
    public let parcelId: String
    public let unwrappedAtMs: Int64?
    public let completedCardIds: Set<String>
    public let dismissedAtMs: Int64?
    public let completedAtMs: Int64?
    public let archivedPreInstall: Bool

    public var isPermanentlyVanished: Bool {
        dismissedAtMs != nil || completedAtMs != nil || archivedPreInstall
    }

    public init(
        parcelId: String,
        unwrappedAtMs: Int64? = nil,
        completedCardIds: Set<String> = [],
        dismissedAtMs: Int64? = nil,
        completedAtMs: Int64? = nil,
        archivedPreInstall: Bool = false
    ) {
        self.parcelId = parcelId
        self.unwrappedAtMs = unwrappedAtMs
        self.completedCardIds = completedCardIds
        self.dismissedAtMs = dismissedAtMs
        self.completedAtMs = completedAtMs
        self.archivedPreInstall = archivedPreInstall
    }
}

/// Deterministic evaluation of the transient `Parcel` unwrap slot between Floor `+0.5 Horizon` and
/// Floor `+1 Broadcasts`, enforcing Vipi's hard anti-nagging laws.
public struct ParcelSlotEvaluation: Equatable, Hashable, Sendable {
    public let parcelId: String
    public let shouldMountTransientSlot: Bool
    public let isPermanentlyVanished: Bool
    public let completedCardCount: Int
    public let totalCardCount: Int
    public let osBadgeDelta: Int = 0
    public let emitsTelemetry: Bool = false
    public let sendsMarketingPush: Bool = false
    public let archivedInAtlas: Bool = true

    public init(
        parcelId: String,
        shouldMountTransientSlot: Bool,
        isPermanentlyVanished: Bool,
        completedCardCount: Int,
        totalCardCount: Int
    ) {
        self.parcelId = parcelId
        self.shouldMountTransientSlot = shouldMountTransientSlot
        self.isPermanentlyVanished = isPermanentlyVanished
        self.completedCardCount = completedCardCount
        self.totalCardCount = totalCardCount
    }
}

/// Pure state machine & validator for Floor `+0.5` Transient `Parcel` Unwrap.
public enum ParcelUnwrapEngine: Sendable {
    private static func isValidParcelSlug(_ raw: String) -> Bool {
        let bytes = Array(raw.utf8)
        guard let first = bytes.first, bytes.count <= 64 else { return false }
        let firstOk = (first >= 0x61 && first <= 0x7A) || (first >= 0x30 && first <= 0x39)
        guard firstOk else { return false }
        return bytes.dropFirst().allSatisfy { b in
            (b >= 0x61 && b <= 0x7A)
                || (b >= 0x30 && b <= 0x39)
                || b == 0x5F
                || b == 0x2D
        }
    }

    public static func firstFridayDayOfMonth(year: Int, month: Int) -> Int? {
        guard (2024...2100).contains(year), (1...12).contains(month) else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        guard let firstDay = cal.date(from: DateComponents(year: year, month: month, day: 1))
        else {
            return nil
        }
        // Gregorian Calendar weekday: 1 = Sunday ... 6 = Friday, 7 = Saturday
        let weekday = cal.component(.weekday, from: firstDay)
        let offset = (6 - weekday + 7) % 7
        return 1 + offset
    }

    public static func firstFridayUnlockEpochMs(
        year: Int,
        month: Int,
        localZoneId: String,
        unlockHour: Int = 17,
        unlockMinute: Int = 0
    ) -> Int64? {
        guard let day = firstFridayDayOfMonth(year: year, month: month),
            (0...23).contains(unlockHour),
            (0...59).contains(unlockMinute),
            let cleanZone = PeerTimezoneHint.normalizeTimezoneID(localZoneId),
            let tz = TimeZone(identifier: cleanZone)
        else {
            return nil
        }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = tz
        let comps = DateComponents(
            year: year, month: month, day: day, hour: unlockHour, minute: unlockMinute, second: 0
        )
        guard let date = cal.date(from: comps) else { return nil }
        return Int64((date.timeIntervalSince1970 * 1_000.0).rounded())
    }

    public static func validateDefinition(
        _ raw: ParcelDefinition
    ) -> BroadcastCodecResult<ParcelDefinition> {
        if !isValidParcelSlug(raw.parcelId) { return .err("invalid_parcel_id") }
        if raw.sequenceNumber < 1 { return .err("invalid_parcel_sequence") }
        let cleanTitle = BroadcastGraphemes.sanitizeSingleLine(raw.title)
        if cleanTitle.isEmpty || BroadcastGraphemes.count(cleanTitle) > 80 {
            return .err("invalid_parcel_title")
        }
        let cleanSubtitle = BroadcastGraphemes.sanitizeSingleLine(raw.subtitle)
        if cleanSubtitle.isEmpty || BroadcastGraphemes.count(cleanSubtitle) > 120 {
            return .err("invalid_parcel_subtitle")
        }
        if raw.unlockAtMs <= 0 || raw.activeUntilMs <= raw.unlockAtMs {
            return .err("invalid_parcel_window")
        }
        if raw.cards.isEmpty { return .err("parcel_cards_empty") }
        if raw.cards.count > BroadcastsPolicy.maxParcelCards {
            return .err("parcel_too_many_cards")
        }
        switch validateParcelCards(raw.cards) {
        case .err(let code):
            return .err(code)
        case .ok(let cleanCards):
            return .ok(
                ParcelDefinition(
                    parcelId: raw.parcelId,
                    sequenceNumber: raw.sequenceNumber,
                    title: cleanTitle,
                    subtitle: cleanSubtitle,
                    unlockAtMs: raw.unlockAtMs,
                    activeUntilMs: raw.activeUntilMs,
                    cards: cleanCards
                )
            )
        }
    }

    private static func validateParcelCards(
        _ cards: [ParcelTryItCard]
    ) -> BroadcastCodecResult<[ParcelTryItCard]> {
        var seenIds: Set<String> = []
        var cleanCards: [ParcelTryItCard] = []
        var totalSeconds = 0
        for card in cards {
            if !isValidParcelSlug(card.cardId) { return .err("invalid_parcel_card_id") }
            if !seenIds.insert(card.cardId).inserted { return .err("duplicate_parcel_card_id") }
            if !BroadcastsPolicy.isValidKindSlug(card.featureSlug) {
                return .err("invalid_parcel_feature_slug")
            }
            if !BroadcastsPolicy.isValidKindSlug(card.sandboxKind) {
                return .err("invalid_parcel_sandbox_kind")
            }
            let cardTitle = BroadcastGraphemes.sanitizeSingleLine(card.title)
            if cardTitle.isEmpty || BroadcastGraphemes.count(cardTitle) > 80 {
                return .err("invalid_parcel_card_title")
            }
            if card.estimatedSeconds < 1
                || card.estimatedSeconds > BroadcastsPolicy.maxParcelCardSeconds
            {
                return .err("invalid_parcel_card_duration")
            }
            totalSeconds += card.estimatedSeconds
            cleanCards.append(
                ParcelTryItCard(
                    cardId: card.cardId,
                    featureSlug: card.featureSlug,
                    title: cardTitle,
                    sandboxKind: card.sandboxKind,
                    estimatedSeconds: card.estimatedSeconds,
                    supportsMeSandbox: card.supportsMeSandbox
                )
            )
        }
        if totalSeconds > BroadcastsPolicy.maxParcelTotalSeconds {
            return .err("parcel_total_duration_exceeded")
        }
        return .ok(cleanCards)
    }

    public static func unwrap(progress: ParcelProgress, nowMs: Int64) -> ParcelProgress {
        if progress.isPermanentlyVanished || progress.unwrappedAtMs != nil { return progress }
        return ParcelProgress(
            parcelId: progress.parcelId,
            unwrappedAtMs: nowMs,
            completedCardIds: progress.completedCardIds,
            dismissedAtMs: progress.dismissedAtMs,
            completedAtMs: progress.completedAtMs,
            archivedPreInstall: progress.archivedPreInstall
        )
    }

    public static func dismissOneTap(progress: ParcelProgress, nowMs: Int64) -> ParcelProgress {
        if progress.dismissedAtMs != nil { return progress }
        return ParcelProgress(
            parcelId: progress.parcelId,
            unwrappedAtMs: progress.unwrappedAtMs,
            completedCardIds: progress.completedCardIds,
            dismissedAtMs: nowMs,
            completedAtMs: progress.completedAtMs,
            archivedPreInstall: progress.archivedPreInstall
        )
    }

    public static func completeTryItCard(
        definition: ParcelDefinition,
        progress: ParcelProgress,
        cardId: String,
        nowMs: Int64
    ) -> ParcelProgress {
        let validIds = definition.cardIds
        guard validIds.contains(cardId) else { return progress }
        var updated = progress.completedCardIds
        updated.insert(cardId)
        let allDone = validIds.isSubset(of: updated)
        return ParcelProgress(
            parcelId: progress.parcelId,
            unwrappedAtMs: progress.unwrappedAtMs ?? nowMs,
            completedCardIds: updated,
            dismissedAtMs: progress.dismissedAtMs,
            completedAtMs: progress.completedAtMs ?? (allDone ? nowMs : nil),
            archivedPreInstall: progress.archivedPreInstall
        )
    }

    public static func evaluateSlot(
        definition: ParcelDefinition,
        progress: ParcelProgress?,
        nowMs: Int64,
        installedAtMs: Int64 = 0,
        hasUrgentInterruption: Bool = false
    ) -> ParcelSlotEvaluation {
        let eff = progress ?? ParcelProgress(parcelId: definition.parcelId)
        let preInstallBacklog = installedAtMs > definition.unlockAtMs || eff.archivedPreInstall
        let permanentlyVanished = eff.isPermanentlyVanished || preInstallBacklog
        let isActiveWindow = nowMs >= definition.unlockAtMs && nowMs < definition.activeUntilMs
        let validIds = definition.cardIds
        let completedCount = eff.completedCardIds.filter { validIds.contains($0) }.count
        let allCardsDone = completedCount >= definition.cards.count
        let shouldMount =
            isActiveWindow && !permanentlyVanished && !allCardsDone && !hasUrgentInterruption
        return ParcelSlotEvaluation(
            parcelId: definition.parcelId,
            shouldMountTransientSlot: shouldMount,
            isPermanentlyVanished: permanentlyVanished || allCardsDone,
            completedCardCount: completedCount,
            totalCardCount: definition.cards.count
        )
    }
}

/// Local Sender-Key circle audience slot state (`0..63`) with automatic epoch bump on peer wipe.
public struct CircleSlotKeyState: Equatable, Hashable, Sendable {
    public let circleSlot: Int
    public let distributionId: String
    public let keyEpoch: Int
    public let memberPeerIds: Set<String>
    public let needsKeyRotation: Bool

    public var distributionHash: String {
        BroadcastsPolicy.distributionHash(distributionId: distributionId, circleSlot: circleSlot)
    }

    public init(
        circleSlot: Int,
        distributionId: String,
        keyEpoch: Int,
        memberPeerIds: Set<String>,
        needsKeyRotation: Bool = false
    ) {
        self.circleSlot = circleSlot
        self.distributionId = distributionId
        self.keyEpoch = keyEpoch
        self.memberPeerIds = memberPeerIds
        self.needsKeyRotation = needsKeyRotation
    }
}

/// Unified pure-core local state container guaranteeing zero residue on `wipePeer` and
/// `wipeForAccountDeletion`.
public struct BroadcastsLocalState: Equatable, Sendable {
    public let activePayloads: [String: DecryptedBroadcastRecord]
    public let circleSlots: [Int: CircleSlotKeyState]
    public let peerSenderKeyDistributions: [String: Set<String>]
    public let peerTimezoneHints: [String: PeerTimezoneHint]
    public let blockedPeerIds: Set<String>
    public let ritualKeepsakes: RitualKeepsakeLedger
    public let widgetSnapshot: WidgetBroadcastSnapshot?
    public let pendingDmReplyStubs: [String: BroadcastDmReplyStub]
    public let parcelDefinitions: [String: ParcelDefinition]
    public let parcelProgress: [String: ParcelProgress]

    public init(
        activePayloads: [String: DecryptedBroadcastRecord] = [:],
        circleSlots: [Int: CircleSlotKeyState] = [:],
        peerSenderKeyDistributions: [String: Set<String>] = [:],
        peerTimezoneHints: [String: PeerTimezoneHint] = [:],
        blockedPeerIds: Set<String> = [],
        ritualKeepsakes: RitualKeepsakeLedger = RitualKeepsakeLedger(),
        widgetSnapshot: WidgetBroadcastSnapshot? = nil,
        pendingDmReplyStubs: [String: BroadcastDmReplyStub] = [:],
        parcelDefinitions: [String: ParcelDefinition] = [:],
        parcelProgress: [String: ParcelProgress] = [:]
    ) {
        self.activePayloads = activePayloads
        self.circleSlots = circleSlots
        self.peerSenderKeyDistributions = peerSenderKeyDistributions
        self.peerTimezoneHints = peerTimezoneHints
        self.blockedPeerIds = blockedPeerIds
        self.ritualKeepsakes = ritualKeepsakes
        self.widgetSnapshot = widgetSnapshot
        self.pendingDmReplyStubs = pendingDmReplyStubs
        self.parcelDefinitions = parcelDefinitions
        self.parcelProgress = parcelProgress
    }

    public var isCompletelyEmpty: Bool {
        activePayloads.isEmpty
            && circleSlots.isEmpty
            && peerSenderKeyDistributions.isEmpty
            && peerTimezoneHints.isEmpty
            && blockedPeerIds.isEmpty
            && !ritualKeepsakes.optedIn
            && ritualKeepsakes.countsByPeer.isEmpty
            && ritualKeepsakes.seenBroadcastIdsByPeer.isEmpty
            && (widgetSnapshot == nil || widgetSnapshot?.items.isEmpty == true)
            && pendingDmReplyStubs.isEmpty
            && parcelDefinitions.isEmpty
            && parcelProgress.isEmpty
    }

    public func hasResidueForPeer(_ peerId: String) -> Bool {
        if activePayloads.values.contains(where: { $0.authenticatedSenderId == peerId }) {
            return true
        }
        if circleSlots.values.contains(where: { $0.memberPeerIds.contains(peerId) }) {
            return true
        }
        if peerSenderKeyDistributions[peerId] != nil { return true }
        if peerTimezoneHints[peerId] != nil { return true }
        if ritualKeepsakes.countsByPeer[peerId] != nil { return true }
        if ritualKeepsakes.seenBroadcastIdsByPeer[peerId] != nil { return true }
        if pendingDmReplyStubs.values.contains(where: { $0.recipientPeerId == peerId }) {
            return true
        }
        return false
    }

    public func wipePeer(_ peerId: String, nowMs: Int64 = 0) -> BroadcastsLocalState {
        if peerId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return self }
        let removedBroadcastIds = Set(
            activePayloads.values
                .filter { $0.authenticatedSenderId == peerId }
                .map(\.envelope.broadcastId)
        )
        let remainingPayloads = activePayloads.filter { $0.value.authenticatedSenderId != peerId }
        var updatedSlots: [Int: CircleSlotKeyState] = [:]
        for (k, slot) in circleSlots {
            if slot.memberPeerIds.contains(peerId) {
                var nextMembers = slot.memberPeerIds
                nextMembers.remove(peerId)
                updatedSlots[k] = CircleSlotKeyState(
                    circleSlot: slot.circleSlot,
                    distributionId: slot.distributionId,
                    keyEpoch: slot.keyEpoch + 1,
                    memberPeerIds: nextMembers,
                    needsKeyRotation: true
                )
            } else {
                updatedSlots[k] = slot
            }
        }
        var nextDists = peerSenderKeyDistributions
        nextDists.removeValue(forKey: peerId)
        var nextHints = peerTimezoneHints
        nextHints.removeValue(forKey: peerId)
        let remainingStubs = pendingDmReplyStubs.filter { _, stub in
            stub.recipientPeerId != peerId && !removedBroadcastIds.contains(stub.broadcastId)
        }
        let updatedWidget: WidgetBroadcastSnapshot?
        if widgetSnapshot != nil {
            updatedWidget = BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
                records: Array(remainingPayloads.values),
                nowMs: nowMs,
                blockedPeerIds: blockedPeerIds
            )
        } else {
            updatedWidget = nil
        }
        return BroadcastsLocalState(
            activePayloads: remainingPayloads,
            circleSlots: updatedSlots,
            peerSenderKeyDistributions: nextDists,
            peerTimezoneHints: nextHints,
            blockedPeerIds: blockedPeerIds,
            ritualKeepsakes: ritualKeepsakes.wipePeer(peerId),
            widgetSnapshot: updatedWidget,
            pendingDmReplyStubs: remainingStubs,
            parcelDefinitions: parcelDefinitions,
            parcelProgress: parcelProgress
        )
    }

    public func purgeExpired(nowMs: Int64) -> BroadcastsLocalState {
        let freshPayloads = activePayloads.filter { nowMs < $0.value.envelope.expiresAtMs }
        let freshStubs = pendingDmReplyStubs.filter { nowMs < $0.value.broadcastExpiresAtMs }
        let freshWidget = widgetSnapshot?.purgeExpired(nowMs: nowMs)
        return BroadcastsLocalState(
            activePayloads: freshPayloads,
            circleSlots: circleSlots,
            peerSenderKeyDistributions: peerSenderKeyDistributions,
            peerTimezoneHints: peerTimezoneHints,
            blockedPeerIds: blockedPeerIds,
            ritualKeepsakes: ritualKeepsakes,
            widgetSnapshot: freshWidget,
            pendingDmReplyStubs: freshStubs,
            parcelDefinitions: parcelDefinitions,
            parcelProgress: parcelProgress
        )
    }

    public func withPeerTimezone(
        peerId: String,
        zoneId: String?,
        revisionMs: Int64
    ) -> BroadcastsLocalState {
        if peerId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || revisionMs <= 0 {
            return self
        }
        guard let hint = try? PeerTimezoneHint(revision: revisionMs, tz: zoneId) else {
            return self
        }
        var updatedHints = peerTimezoneHints
        updatedHints[peerId] = hint
        return BroadcastsLocalState(
            activePayloads: activePayloads,
            circleSlots: circleSlots,
            peerSenderKeyDistributions: peerSenderKeyDistributions,
            peerTimezoneHints: updatedHints,
            blockedPeerIds: blockedPeerIds,
            ritualKeepsakes: ritualKeepsakes,
            widgetSnapshot: widgetSnapshot,
            pendingDmReplyStubs: pendingDmReplyStubs,
            parcelDefinitions: parcelDefinitions,
            parcelProgress: parcelProgress
        )
    }

    public func wipeForAccountDeletion() -> BroadcastsLocalState {
        BroadcastsLocalState()
    }
}
