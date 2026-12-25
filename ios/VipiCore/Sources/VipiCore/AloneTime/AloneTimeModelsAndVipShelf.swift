import Foundation

/// Canonical Phase 7 Alone Time protocol, policy, and safety bounds.
public enum AloneTimeConstants: Sendable {
    public static let schemaVersion = 1
    public static let maxVipPeers = 2
    public static let maxShelfItems = 3
    public static let minSessionDurationMs: Int64 = 900_000
    public static let defaultManualDurationMs: Int64 = 3_600_000
    public static let maxSessionDurationMs: Int64 = 43_200_000
    public static let quickCheckPassDurationMs: Int64 = 300_000
    public static let maxQuickCheckPassesPerWindow = 2
    public static let earlyExitAutoCooldownMs: Int64 = 1_800_000
    public static let minMeaningfulMomentMs: Int64 = 300_000
    public static let hapticBreathInhaleSec = 4
    public static let hapticBreathExhaleSec = 6
    public static let escalatingWaitSeconds: [Int] = [3, 5, 8]
    public static let iosDeviceActivityMinIntervalMin = 15
    public static let minDriftThresholdSec = 60
    public static let defaultDriftThresholdSec = 600
    public static let maxDriftThresholdSec = 7_200
    public static let maxAppGroupSnapshotBytes = 4_096
    public static let maxOpaqueTokenHashes = 32

    public static let historyBackupStrippedVaultKinds: Set<String> = [
        "alone-time-session",
        "alone-time-cooldown",
        "alone-time-guardian-tokens"
    ]

    public static let allLocalVaultKinds: Set<String> = [
        "alone-time-session",
        "alone-time-cooldown",
        "alone-time-guardian-tokens",
        "alone-time-shelf",
        "alone-time-vip-peers",
        "alone-time-moments-ledger"
    ]

    public static let appGroupSnapshotKeys: Set<String> = [
        "alone_time_guardian_snapshot_v1",
        "alone_time_shield_state_v1"
    ]

    public static let curatedHobbyPresets: Set<String> = [
        "guitar",
        "piano",
        "sketch",
        "read_book",
        "stretch",
        "tea",
        "walk",
        "journal",
        "meditate",
        "cook"
    ]
}

/// Deterministic Alone Time session lifecycle states.
public enum AloneTimePhase: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case inactive = "inactive"
    case active = "active"
    case quickCheckPass = "quick_check_pass"
    case cooldown = "cooldown"
    case reEntryReflection = "re_entry_reflection"

    public var isSanctuaryActive: Bool {
        switch self {
        case .active, .quickCheckPass, .reEntryReflection:
            return true
        case .inactive, .cooldown:
            return false
        }
    }

    public var holdsNonVipAlerts: Bool {
        isSanctuaryActive
    }
}

/// Origin of an active Alone Time window.
public enum AloneTimeActivationSource: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case none = "none"
    case manual = "manual"
    case scheduledRoutine = "scheduled_routine"
}

/// Privacy-preserving rounding quantum for VipiTown `"alone_time_until"` emission.
public enum AloneTimeRoundingGranularity: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case fifteenMin = "15m"
    case thirtyMin = "30m"

    public var minutes: Int {
        switch self {
        case .fifteenMin:
            return 15
        case .thirtyMin:
            return 30
        }
    }

    public var quantumMs: Int64 {
        Int64(minutes) * 60_000
    }
}

/// Coarse ambient VipiTown status preset (zero private app-usage or freeform text leakage).
public enum AloneTimeAmbientPreset: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case none = "none"
    case quietlyAlone = "quietly_alone"
    case listeningToMusic = "listening_to_music"
    case readingOffline = "reading_offline"
}

/// Curated restorative off-ramp categories on the pre-committed Alone Time Shelf.
public enum AloneTimeShelfKind: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case mediaQueue = "media_queue"
    case offlineHobby = "offline_hobby"
    case immersionBite = "immersion_bite"
}

/// Candidate peer evaluated for Alone Time VIP bypass (`0..2` max).
public struct AloneTimeVipCandidate: Equatable, Hashable, Sendable {
    public let peerId: String
    public let trust: EtiquetteTrustContext
    public let isPendingMessageRequest: Bool

    public init(
        peerId: String,
        trust: EtiquetteTrustContext,
        isPendingMessageRequest: Bool = false
    ) {
        self.peerId = peerId
        self.trust = trust
        self.isPendingMessageRequest = isPendingMessageRequest
    }
}

/// Explicit reason why a candidate peer was rejected from Alone Time VIP bypass.
public struct AloneTimeVipRejection: Equatable, Hashable, Sendable {
    public let peerId: String
    public let reason: String

    public init(peerId: String, reason: String) {
        self.peerId = peerId
        self.reason = reason
    }
}

/// Result of validating candidate VIP peers for Alone Time.
public struct AloneTimeVipValidationResult: Equatable, Hashable, Sendable {
    public let acceptedPeerIds: [String]
    public let rejected: [AloneTimeVipRejection]

    public init(acceptedPeerIds: [String], rejected: [AloneTimeVipRejection]) {
        self.acceptedPeerIds = acceptedPeerIds
        self.rejected = rejected
    }
}

/// Input for resolving incoming message alert behavior during Alone Time via `EtiquettePolicy`.
public struct AloneTimeVipDeliveryInput: Equatable, Hashable, Sendable {
    public let selfPeerId: String
    public let senderPeerId: String
    public let configuredVipPeerIds: [String]
    public let senderTrust: EtiquetteTrustContext
    public let isPendingMessageRequest: Bool
    public let aloneTimeSchedule: LocalRoutineSchedule
    public let etiquetteInput: EtiquettePolicyInput

    public init(
        selfPeerId: String,
        senderPeerId: String,
        configuredVipPeerIds: [String],
        senderTrust: EtiquetteTrustContext,
        isPendingMessageRequest: Bool = false,
        aloneTimeSchedule: LocalRoutineSchedule,
        etiquetteInput: EtiquettePolicyInput
    ) {
        self.selfPeerId = selfPeerId
        self.senderPeerId = senderPeerId
        self.configuredVipPeerIds = configuredVipPeerIds
        self.senderTrust = senderTrust
        self.isPendingMessageRequest = isPendingMessageRequest
        self.aloneTimeSchedule = aloneTimeSchedule
        self.etiquetteInput = etiquetteInput
    }
}

/// Enforces Alone Time `0..2` VIP bypass cap, fail-closed trust checks, and zero-duplicate
/// delegation into `EtiquettePolicy.resolve`.
public enum AloneTimeVipPolicy: Sendable {
    public static func validateCandidates(
        selfPeerId: String,
        candidates: [AloneTimeVipCandidate]
    ) -> AloneTimeVipValidationResult {
        let cleanSelf = selfPeerId.trimmingCharacters(in: .whitespacesAndNewlines)
        var seen: Set<String> = []
        var accepted: [String] = []
        var rejected: [AloneTimeVipRejection] = []
        for candidate in candidates {
            let cleanId = candidate.peerId.trimmingCharacters(in: .whitespacesAndNewlines)
            if cleanId.isEmpty || cleanId == cleanSelf {
                rejected.append(AloneTimeVipRejection(peerId: cleanId, reason: "invalid_or_self"))
                continue
            }
            if !seen.insert(cleanId).inserted {
                rejected.append(AloneTimeVipRejection(peerId: cleanId, reason: "duplicate_peer"))
                continue
            }
            let rejectionReason: String?
            if candidate.trust.isBlocked {
                rejectionReason = "blocked_peer"
            } else if candidate.trust.hasUnreviewedIdentityChange {
                rejectionReason = "unreviewed_identity_change"
            } else if !candidate.trust.isTrusted || candidate.trust.isGuest || candidate.isPendingMessageRequest {
                rejectionReason = "message_request_or_untrusted"
            } else if accepted.count >= AloneTimeConstants.maxVipPeers {
                rejectionReason = "vip_cap_exceeded"
            } else {
                rejectionReason = nil
            }
            if let rejectionReason {
                rejected.append(AloneTimeVipRejection(peerId: cleanId, reason: rejectionReason))
            } else {
                accepted.append(cleanId)
            }
        }
        return AloneTimeVipValidationResult(acceptedPeerIds: accepted, rejected: rejected)
    }

    public static func resolveIncomingDelivery(_ input: AloneTimeVipDeliveryInput) -> EtiquettePolicyDecision {
        let cleanSelf = input.selfPeerId.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanSender = input.senderPeerId.trimmingCharacters(in: .whitespacesAndNewlines)
        var cappedVipSet: Set<String> = []
        for rawVip in input.configuredVipPeerIds {
            let trimmed = rawVip.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && trimmed != cleanSelf {
                cappedVipSet.insert(trimmed)
                if cappedVipSet.count == AloneTimeConstants.maxVipPeers {
                    break
                }
            }
        }
        let liveVipEligible =
            !cleanSender.isEmpty
            && cleanSender != cleanSelf
            && cappedVipSet.contains(cleanSender)
            && input.senderTrust.canShareOrAcceptProfileHints
            && !input.isPendingMessageRequest
        let base = input.etiquetteInput
        let effectiveOverride: ContactEtiquetteOverride
        if base.contactOverride == .quiet {
            effectiveOverride = .quiet
        } else if liveVipEligible {
            effectiveOverride = .vip
        } else {
            effectiveOverride = .default
        }
        let resolvedInput = EtiquettePolicyInput(
            nowMs: base.nowMs,
            createdAtMs: base.createdAtMs,
            accountState: base.accountState,
            isBlocked: base.isBlocked || input.senderTrust.isBlocked,
            hasUnreviewedIdentityChange: base.hasUnreviewedIdentityChange
                || input.senderTrust.hasUnreviewedIdentityChange,
            isNonTimelineControl: base.isNonTimelineControl,
            isChatMuted: base.isChatMuted,
            isTrusted: base.isTrusted && input.senderTrust.isTrusted && !input.isPendingMessageRequest,
            isGuestPeer: base.isGuestPeer || input.senderTrust.isGuest,
            osFocusActive: base.osFocusActive,
            contactOverride: effectiveOverride,
            vipUrgentOnly: base.vipUrgentOnly,
            globalUrgentKnockEnabled: base.globalUrgentKnockEnabled,
            lastUrgentKnockAtMs: base.lastUrgentKnockAtMs,
            receiverSchedule: input.aloneTimeSchedule,
            senderMode: base.senderMode,
            senderDeliverAtMs: base.senderDeliverAtMs,
            isRepeatedBurst: base.isRepeatedBurst,
            allowCustomSound: base.allowCustomSound
        )
        return EtiquettePolicy.resolve(resolvedInput)
    }
}

/// Single curated restorative off-ramp item on the pre-committed Alone Time Shelf.
public struct AloneTimeShelfItem: Codable, Equatable, Hashable, Sendable {
    public let id: String
    public let kind: AloneTimeShelfKind
    public let targetRef: String
    public let durationMinutes: Int

    public init(id: String, kind: AloneTimeShelfKind, targetRef: String, durationMinutes: Int) {
        self.id = id
        self.kind = kind
        self.targetRef = targetRef
        self.durationMinutes = durationMinutes
    }
}

/// Rejection record for an invalid or excess Alone Time Shelf item.
public struct AloneTimeShelfRejection: Equatable, Hashable, Sendable {
    public let id: String
    public let reason: String

    public init(id: String, reason: String) {
        self.id = id
        self.reason = reason
    }
}

/// Bounded (`0..3`) pre-committed restorative off-ramp shelf.
public struct AloneTimeShelf: Codable, Equatable, Hashable, Sendable {
    public let items: [AloneTimeShelfItem]

    public init(items: [AloneTimeShelfItem] = []) {
        self.items = items
    }
}

/// Result of validating a user's Alone Time Shelf configuration.
public struct AloneTimeShelfValidationResult: Equatable, Hashable, Sendable {
    public let shelf: AloneTimeShelf
    public let rejected: [AloneTimeShelfRejection]

    public init(shelf: AloneTimeShelf, rejected: [AloneTimeShelfRejection]) {
        self.shelf = shelf
        self.rejected = rejected
    }
}

/// Validates Alone Time Shelf items (zero feed scraping, zero arbitrary URLs, bounded `0..3`).
public enum AloneTimeShelfValidator: Sendable {
    public static func buildShelf(candidates: [AloneTimeShelfItem]) -> AloneTimeShelfValidationResult {
        var seenIds: Set<String> = []
        var accepted: [AloneTimeShelfItem] = []
        var rejected: [AloneTimeShelfRejection] = []
        for item in candidates {
            let cleanId = item.id.trimmingCharacters(in: .whitespacesAndNewlines)
            let cleanRef = item.targetRef.trimmingCharacters(in: .whitespacesAndNewlines)
            if !isSafeIdentifier(cleanId) || !isSafeIdentifier(cleanRef) {
                rejected.append(
                    AloneTimeShelfRejection(id: cleanId, reason: "arbitrary_url_or_unsafe_ref_forbidden")
                )
                continue
            }
            if !seenIds.insert(cleanId).inserted {
                rejected.append(AloneTimeShelfRejection(id: cleanId, reason: "duplicate_shelf_item"))
                continue
            }
            if let kindError = validateKindSpecifics(
                kind: item.kind,
                cleanRef: cleanRef,
                durationMinutes: item.durationMinutes
            ) {
                rejected.append(AloneTimeShelfRejection(id: cleanId, reason: kindError))
                continue
            }
            if accepted.count >= AloneTimeConstants.maxShelfItems {
                rejected.append(AloneTimeShelfRejection(id: cleanId, reason: "shelf_cap_exceeded"))
                continue
            }
            accepted.append(
                AloneTimeShelfItem(
                    id: cleanId,
                    kind: item.kind,
                    targetRef: cleanRef,
                    durationMinutes: item.durationMinutes
                )
            )
        }
        return AloneTimeShelfValidationResult(
            shelf: AloneTimeShelf(items: accepted),
            rejected: rejected
        )
    }

    private static func isSafeIdentifier(_ raw: String) -> Bool {
        guard !raw.isEmpty, raw.utf8.count <= 64 else { return false }
        let lower = raw.lowercased()
        if lower.contains("://")
            || lower.hasPrefix("www.")
            || lower.hasPrefix("http:")
            || lower.hasPrefix("https:")
            || lower.hasPrefix("javascript:")
            || lower.hasPrefix("data:")
            || lower.hasPrefix("file:")
            || lower.contains("..")
        {
            return false
        }
        return raw.unicodeScalars.allSatisfy { scalar in
            let v = scalar.value
            return (v >= 0x30 && v <= 0x39)
                || (v >= 0x41 && v <= 0x5A)
                || (v >= 0x61 && v <= 0x7A)
                || v == 0x5F
                || v == 0x2D
        }
    }

    private static func isValidShortBcp47(_ raw: String) -> Bool {
        let parts = raw.split(separator: "-", omittingEmptySubsequences: false)
        guard parts.count == 1 || parts.count == 2 else { return false }
        let primary = parts[0]
        guard (2...3).contains(primary.count),
            primary.unicodeScalars.allSatisfy({ $0.value >= 0x61 && $0.value <= 0x7A })
        else {
            return false
        }
        if parts.count == 2 {
            let sub = parts[1]
            guard (2...4).contains(sub.count),
                sub.unicodeScalars.allSatisfy({ scalar in
                    let v = scalar.value
                    return (v >= 0x30 && v <= 0x39)
                        || (v >= 0x41 && v <= 0x5A)
                        || (v >= 0x61 && v <= 0x7A)
                })
            else {
                return false
            }
        }
        return true
    }

    private static func validateKindSpecifics(
        kind: AloneTimeShelfKind,
        cleanRef: String,
        durationMinutes: Int
    ) -> String? {
        switch kind {
        case .mediaQueue:
            return (5...180).contains(durationMinutes) ? nil : "invalid_duration_minutes"
        case .offlineHobby:
            if !AloneTimeConstants.curatedHobbyPresets.contains(cleanRef) {
                return "unsupported_hobby_preset"
            }
            return (5...180).contains(durationMinutes) ? nil : "invalid_duration_minutes"
        case .immersionBite:
            if !isValidShortBcp47(cleanRef) {
                return "invalid_language_tag"
            }
            return (1...5).contains(durationMinutes) ? nil : "invalid_duration_minutes"
        }
    }
}
