import Foundation

/// Per-group (`group_member_cursors.etiquette_mode`) or per-device (`devices.etiquette_mode`)
/// receiver etiquette preference synced with `vipi-backend` commit `6dd65a6c`.
public enum GroupEtiquettePreferenceMode: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case `default` = "default"
    case nextOpen = "next_open"
    case silent = "silent"
    case holdBurst = "hold_burst"

    public static func fromWire(_ raw: String?) -> GroupEtiquettePreferenceMode {
        guard let raw, let parsed = GroupEtiquettePreferenceMode(rawValue: raw) else {
            return .default
        }
        return parsed
    }

    public static func fromWireStrict(_ raw: String?) -> GroupEtiquettePreferenceMode? {
        guard let raw else { return nil }
        return GroupEtiquettePreferenceMode(rawValue: raw)
    }
}

/// Validated group or device etiquette preference pairing `etiquette_mode` and `burst_hold_seconds`.
public struct GroupEtiquettePreference: Codable, Equatable, Hashable, Sendable {
    public static let `default` = GroupEtiquettePreference()
    public static let presetBurstHoldSeconds: [Int] = [90, 120, 150, 180]

    public let mode: GroupEtiquettePreferenceMode
    public let burstHoldSeconds: Int?

    public init(mode: GroupEtiquettePreferenceMode = .default, burstHoldSeconds: Int? = nil) {
        self.mode = mode
        self.burstHoldSeconds = burstHoldSeconds
    }

    public var effectiveBurstHoldSeconds: Int? {
        guard mode == .holdBurst else { return nil }
        let raw = burstHoldSeconds ?? EtiquettePayload.defaultBurstHoldSec
        return min(max(raw, EtiquettePayload.minBurstHoldSec), EtiquettePayload.maxBurstHoldSec)
    }

    public var isValidWire: Bool {
        switch mode {
        case .holdBurst:
            guard let sec = burstHoldSeconds else { return true }
            return (EtiquettePayload.minBurstHoldSec...EtiquettePayload.maxBurstHoldSec).contains(sec)
        case .default, .nextOpen, .silent:
            return burstHoldSeconds == nil
        }
    }

    public func normalized() -> GroupEtiquettePreference {
        if mode == .holdBurst {
            return GroupEtiquettePreference(mode: .holdBurst, burstHoldSeconds: effectiveBurstHoldSeconds)
        }
        return GroupEtiquettePreference(mode: mode, burstHoldSeconds: nil)
    }

    public var canonicalJSONString: String {
        CollabJsonValue.object([
            "etiquette_mode": .string(mode.rawValue),
            "burst_hold_seconds": effectiveBurstHoldSeconds.map { .int(Int64($0)) } ?? .null
        ]).canonicalJSONString
    }

    public static func fromWire(modeRaw: String?, burstHoldSeconds: Int?) -> GroupEtiquettePreference {
        let mode = GroupEtiquettePreferenceMode.fromWire(modeRaw)
        let hold: Int?
        if mode == .holdBurst {
            let raw = burstHoldSeconds ?? EtiquettePayload.defaultBurstHoldSec
            hold = min(max(raw, EtiquettePayload.minBurstHoldSec), EtiquettePayload.maxBurstHoldSec)
        } else {
            hold = nil
        }
        return GroupEtiquettePreference(mode: mode, burstHoldSeconds: hold)
    }
}

/// Outer transport `delivery_mode` values accepted by `vipi-backend` `6dd65a6c` across
/// `POST /v1/messages`, `POST /v1/groups/{id}/broadcast`, and `POST /v1/groups/{id}/messages`.
public enum WireDeliveryMode: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case standard = "standard"
    case immediate = "immediate"
    case control = "control"
    case silentNow = "silent_now"
    case silent = "silent"
    case `defer` = "defer"
    case nextOpen = "next_open"
    case holdBurst = "hold_burst"

    /// Mirrors backend `_norm_mode`: `immediate -> standard`, `silent -> silent_now`.
    public func normalizedForBackend() -> WireDeliveryMode {
        switch self {
        case .immediate:
            return .standard
        case .silent:
            return .silentNow
        default:
            return self
        }
    }

    public var isAllowedForGroupMember: Bool {
        self != .control
    }

    public static func fromWire(_ raw: String?) -> WireDeliveryMode? {
        guard let raw else { return nil }
        return WireDeliveryMode(rawValue: raw)
    }

    public static func validateBurstHoldSeconds(_ raw: Int?) -> Int? {
        guard let raw else { return EtiquettePayload.defaultBurstHoldSec }
        guard (EtiquettePayload.minBurstHoldSec...EtiquettePayload.maxBurstHoldSec).contains(raw) else {
            return nil
        }
        return raw
    }
}

/// Validated outer HTTP delivery metadata for `POST /v1/messages` (1:1 direct send).
public struct DirectDeliveryWirePlan: Equatable, Hashable, Sendable {
    public let silent: Bool
    public let deliveryMode: WireDeliveryMode?
    public let wakeBucketAtMs: Int64?
    public let burstHoldSeconds: Int?

    public init(
        silent: Bool,
        deliveryMode: WireDeliveryMode?,
        wakeBucketAtMs: Int64?,
        burstHoldSeconds: Int?
    ) {
        self.silent = silent
        self.deliveryMode = deliveryMode
        self.wakeBucketAtMs = wakeBucketAtMs
        self.burstHoldSeconds = burstHoldSeconds
    }
}

/// Plans outer HTTP metadata for 1:1 `POST /v1/messages` matching `SendInput` in backend `6dd65a6c`.
public enum DirectEtiquetteWirePlanner: Sendable {
    public static func planDirect(
        etiquette: EtiquettePayload?,
        createdAtMs: Int64,
        resolvedDeliverAtMs: Int64? = nil,
        transportSilent: Bool = false,
        isNonTimelineControl: Bool = false,
        urgency: String? = nil
    ) -> DirectDeliveryWirePlan {
        if isNonTimelineControl || (urgency != nil && urgency != "normal") {
            let silent = urgency == "call" ? false : (transportSilent || isNonTimelineControl)
            return DirectDeliveryWirePlan(
                silent: silent,
                deliveryMode: nil,
                wakeBucketAtMs: nil,
                burstHoldSeconds: nil
            )
        }
        guard let etiquette else {
            return DirectDeliveryWirePlan(
                silent: transportSilent,
                deliveryMode: nil,
                wakeBucketAtMs: nil,
                burstHoldSeconds: nil
            )
        }
        switch etiquette.mode {
        case .silent:
            return DirectDeliveryWirePlan(
                silent: true,
                deliveryMode: .silentNow,
                wakeBucketAtMs: nil,
                burstHoldSeconds: nil
            )
        case .holdBurst:
            let holdSec = HoldBurstCoalescer.clampHoldSeconds(etiquette.burstHoldSec)
            return DirectDeliveryWirePlan(
                silent: false,
                deliveryMode: .holdBurst,
                wakeBucketAtMs: nil,
                burstHoldSeconds: holdSec
            )
        case .defer:
            let targetMs = resolvedDeliverAtMs ?? etiquette.deliverAlertAtMs
            let bucketMs = targetMs.map {
                PushWakeScheduleMath.quantizeTo30MinUtcBucket(targetMs: $0, createdAtMs: createdAtMs)
            }
            let wireMode: WireDeliveryMode?
            if etiquette.bucket == .nextOpen {
                wireMode = .nextOpen
            } else if bucketMs != nil {
                wireMode = .defer
            } else {
                wireMode = nil
            }
            return DirectDeliveryWirePlan(
                silent: false,
                deliveryMode: wireMode,
                wakeBucketAtMs: bucketMs,
                burstHoldSeconds: nil
            )
        case .standard, .urgentKnock, .digest:
            return DirectDeliveryWirePlan(
                silent: transportSilent,
                deliveryMode: nil,
                wakeBucketAtMs: nil,
                burstHoldSeconds: nil
            )
        }
    }
}

/// Active open `hold_burst` coalescing window tracked per conversation (`<= 180s` hard ceiling).
public struct HoldBurstWindowState: Equatable, Hashable, Sendable {
    public let burstGroupId: String?
    public let burstStartedAtMs: Int64
    public let burstCapAtMs: Int64
    public let fireAtMs: Int64
    public let holdSeconds: Int
    public let messageIds: [String]

    public var burstCount: Int { messageIds.count }

    public init(
        burstGroupId: String? = nil,
        burstStartedAtMs: Int64,
        burstCapAtMs: Int64,
        fireAtMs: Int64,
        holdSeconds: Int,
        messageIds: [String]
    ) {
        self.burstGroupId = burstGroupId
        self.burstStartedAtMs = burstStartedAtMs
        self.burstCapAtMs = burstCapAtMs
        self.fireAtMs = fireAtMs
        self.holdSeconds = holdSeconds
        self.messageIds = messageIds
    }
}

/// Deterministic outcome of scheduling or coalescing a `hold_burst` message.
public struct HoldBurstStepResult: Equatable, Hashable, Sendable {
    public let state: HoldBurstWindowState?
    public let releaseAtMs: Int64
    public let coalesced: Bool
    public let cappedAtCeiling: Bool
    public let overriddenByQuietWindow: Bool
    public let burstCount: Int

    public init(
        state: HoldBurstWindowState?,
        releaseAtMs: Int64,
        coalesced: Bool,
        cappedAtCeiling: Bool,
        overriddenByQuietWindow: Bool,
        burstCount: Int
    ) {
        self.state = state
        self.releaseAtMs = releaseAtMs
        self.coalesced = coalesced
        self.cappedAtCeiling = cappedAtCeiling
        self.overriddenByQuietWindow = overriddenByQuietWindow
        self.burstCount = burstCount
    }
}

/// Pure deterministic `hold_burst` (`90..180s`, `<= 180s` ceiling) coalescing engine mirroring
/// `backend/vipi/push/deferred_schedule.py::schedule_hold_burst_wakes_batch`.
public enum HoldBurstCoalescer: Sendable {
    public static let minHoldSec = EtiquettePayload.minBurstHoldSec
    public static let maxHoldSec = EtiquettePayload.maxBurstHoldSec
    public static let defaultHoldSec = EtiquettePayload.defaultBurstHoldSec
    public static let maxBurstCapMs = EtiquettePayload.maxBurstCapMs

    public static func clampHoldSeconds(_ raw: Int?) -> Int {
        min(max(raw ?? defaultHoldSec, minHoldSec), maxHoldSec)
    }

    public static func scheduleOrCoalesce(
        existing: HoldBurstWindowState?,
        messageId: String,
        nowMs: Int64,
        requestedHoldSec: Int? = nil,
        receiverSchedule: LocalRoutineSchedule? = nil,
        burstGroupId: String? = nil
    ) -> HoldBurstStepResult {
        let holdSec = clampHoldSeconds(requestedHoldSec)
        let holdMs = Int64(holdSec) * 1_000
        let openExisting: HoldBurstWindowState? =
            (existing != nil && existing!.fireAtMs > nowMs && existing!.burstCapAtMs > nowMs)
            ? existing : nil

        if let openExisting, openExisting.messageIds.contains(messageId) {
            return HoldBurstStepResult(
                state: openExisting,
                releaseAtMs: openExisting.fireAtMs,
                coalesced: true,
                cappedAtCeiling: openExisting.fireAtMs >= openExisting.burstCapAtMs,
                overriddenByQuietWindow: false,
                burstCount: openExisting.burstCount
            )
        }

        let tentativeFire: Int64
        if let openExisting {
            let hardCap = min(openExisting.burstCapAtMs, openExisting.burstStartedAtMs + maxBurstCapMs)
            tentativeFire = min(max(openExisting.fireAtMs, nowMs + holdMs), hardCap)
        } else {
            tentativeFire = min(nowMs + holdMs, nowMs + maxBurstCapMs)
        }

        if let quietOverrideEnd = quietWindowOverrideEndMs(
            schedule: receiverSchedule, nowMs: nowMs, tentativeFireMs: tentativeFire
        ),
            quietOverrideEnd > tentativeFire
        {
            return HoldBurstStepResult(
                state: nil,
                releaseAtMs: quietOverrideEnd,
                coalesced: openExisting != nil,
                cappedAtCeiling: false,
                overriddenByQuietWindow: true,
                burstCount: (openExisting?.burstCount ?? 0) + 1
            )
        }

        if let openExisting {
            let hardCap = min(openExisting.burstCapAtMs, openExisting.burstStartedAtMs + maxBurstCapMs)
            let candidateFire = nowMs + holdMs
            let newFire = min(max(openExisting.fireAtMs, candidateFire), hardCap)
            let newHold = max(openExisting.holdSeconds, holdSec)
            let updated = HoldBurstWindowState(
                burstGroupId: openExisting.burstGroupId ?? burstGroupId,
                burstStartedAtMs: openExisting.burstStartedAtMs,
                burstCapAtMs: hardCap,
                fireAtMs: newFire,
                holdSeconds: newHold,
                messageIds: openExisting.messageIds + [messageId]
            )
            return HoldBurstStepResult(
                state: updated,
                releaseAtMs: newFire,
                coalesced: true,
                cappedAtCeiling: candidateFire > hardCap,
                overriddenByQuietWindow: false,
                burstCount: updated.burstCount
            )
        }

        let capAt = nowMs + maxBurstCapMs
        let fireAt = min(nowMs + holdMs, capAt)
        let created = HoldBurstWindowState(
            burstGroupId: burstGroupId,
            burstStartedAtMs: nowMs,
            burstCapAtMs: capAt,
            fireAtMs: fireAt,
            holdSeconds: holdSec,
            messageIds: [messageId]
        )
        return HoldBurstStepResult(
            state: created,
            releaseAtMs: fireAt,
            coalesced: false,
            cappedAtCeiling: false,
            overriddenByQuietWindow: false,
            burstCount: 1
        )
    }

    static func quietWindowOverrideEndMs(
        schedule: LocalRoutineSchedule?,
        nowMs: Int64,
        tentativeFireMs: Int64
    ) -> Int64? {
        guard let schedule else { return nil }
        let evalNow = LocalRoutineEngine.evaluate(schedule: schedule, nowMs: nowMs)
        let endNow = evalNow.isAlertHolding ? evalNow.holdEndsAtMs : nil
        let endAtFire = LocalRoutineEngine.nextOpenAtOrAfter(schedule: schedule, atMs: tentativeFireMs)
        let candidateFireEnd: Int64? = endAtFire > tentativeFireMs ? endAtFire : nil
        let best = [endNow, candidateFireEnd].compactMap { $0 }.max()
        guard let best, best > tentativeFireMs else { return nil }
        return best
    }
}

/// Per-member input for Groups v2 single-ciphertext broadcast etiquette planning.
public struct GroupBroadcastMemberEtiquetteInput: Equatable, Hashable, Sendable {
    public let memberId: String
    public let tz: String?
    public let routineHint: PeerRoutineHint?
    public let explicitMode: WireDeliveryMode?
    public let explicitBurstHoldSec: Int?

    public init(
        memberId: String,
        tz: String? = nil,
        routineHint: PeerRoutineHint? = nil,
        explicitMode: WireDeliveryMode? = nil,
        explicitBurstHoldSec: Int? = nil
    ) {
        self.memberId = memberId
        self.tz = tz
        self.routineHint = routineHint
        self.explicitMode = explicitMode
        self.explicitBurstHoldSec = explicitBurstHoldSec
    }
}

/// Outer HTTP wire metadata for `POST /v1/groups/{id}/broadcast` (strictly outside the untouched
/// Sender-Key ciphertext blob), matching `BroadcastSendInput` in backend `6dd65a6c`.
public struct GroupBroadcastEtiquetteWirePlan: Equatable, Hashable, Sendable {
    public let isControl: Bool
    public let silent: Bool
    public let deliveryMode: WireDeliveryMode?
    public let wakeBucketAtMs: Int64?
    public let burstHoldSeconds: Int?
    public let memberWakeBucketsMs: [String: Int64]
    public let memberDeliveryModes: [String: WireDeliveryMode]
    public let memberBurstHoldSeconds: [String: Int]

    public init(
        isControl: Bool = false,
        silent: Bool = false,
        deliveryMode: WireDeliveryMode? = nil,
        wakeBucketAtMs: Int64? = nil,
        burstHoldSeconds: Int? = nil,
        memberWakeBucketsMs: [String: Int64] = [:],
        memberDeliveryModes: [String: WireDeliveryMode] = [:],
        memberBurstHoldSeconds: [String: Int] = [:]
    ) {
        self.isControl = isControl
        self.silent = silent
        self.deliveryMode = deliveryMode
        self.wakeBucketAtMs = wakeBucketAtMs
        self.burstHoldSeconds = burstHoldSeconds
        self.memberWakeBucketsMs = memberWakeBucketsMs
        self.memberDeliveryModes = memberDeliveryModes
        self.memberBurstHoldSeconds = memberBurstHoldSeconds
    }

    private static let controlForbiddenModes: Set<WireDeliveryMode> = [
        .defer, .silentNow, .standard, .nextOpen, .holdBurst
    ]
    private static let wakeForbiddenTopModes: Set<WireDeliveryMode> = [
        .standard, .control, .silentNow, .holdBurst
    ]
    private static let memberWakeForbiddenModes: Set<WireDeliveryMode> = [
        .standard, .silentNow, .holdBurst
    ]
    private static let implicitWakeForbiddenTopModes: Set<WireDeliveryMode> = [
        .standard, .control, .silentNow
    ]

    /// Enforces all 11 invariants of `BroadcastSendInput.validate_broadcast_delivery`.
    public func isValidForBackend() -> Bool {
        let topMode = deliveryMode?.normalizedForBackend()
        let hasWake = wakeBucketAtMs != nil || !memberWakeBucketsMs.isEmpty
        if memberDeliveryModes.values.contains(where: { !$0.isAllowedForGroupMember }) { return false }
        let normMemberModes = memberDeliveryModes.mapValues { $0.normalizedForBackend() }
        if isControl { return validateControlPlan(topMode: topMode, hasWake: hasWake) }
        guard validateTopLevelRules(topMode: topMode, hasWake: hasWake, normMemberModes: normMemberModes) else {
            return false
        }
        return validateMemberMaps(topMode: topMode, normMemberModes: normMemberModes)
    }

    private func validateControlPlan(topMode: WireDeliveryMode?, hasWake: Bool) -> Bool {
        !hasWake
            && burstHoldSeconds == nil
            && memberDeliveryModes.isEmpty
            && memberBurstHoldSeconds.isEmpty
            && !(topMode.map { Self.controlForbiddenModes.contains($0) } ?? false)
    }

    private func validateTopLevelRules(
        topMode: WireDeliveryMode?,
        hasWake: Bool,
        normMemberModes: [String: WireDeliveryMode]
    ) -> Bool {
        let hasBurst = topMode == .holdBurst || normMemberModes.values.contains(.holdBurst)
        if let burstHoldSeconds {
            guard hasBurst, WireDeliveryMode.validateBurstHoldSeconds(burstHoldSeconds) != nil else {
                return false
            }
        }
        if topMode == .defer && !hasWake { return false }
        if topMode == .holdBurst && (silent || wakeBucketAtMs != nil) { return false }
        if topMode == .nextOpen && silent { return false }
        if topMode == .standard && silent { return false }
        if wakeBucketAtMs != nil && (silent || (topMode.map { Self.wakeForbiddenTopModes.contains($0) } ?? false)) {
            return false
        }
        if silent && (!memberWakeBucketsMs.isEmpty || normMemberModes.values.contains(where: { $0 != .silentNow })) {
            return false
        }
        return true
    }

    private func validateMemberMaps(
        topMode: WireDeliveryMode?,
        normMemberModes: [String: WireDeliveryMode]
    ) -> Bool {
        for (uid, sec) in memberBurstHoldSeconds {
            guard WireDeliveryMode.validateBurstHoldSeconds(sec) != nil else { return false }
            if (normMemberModes[uid] ?? topMode) != .holdBurst { return false }
        }
        for (uid, normM) in normMemberModes {
            if normM == .defer && wakeBucketAtMs == nil && memberWakeBucketsMs[uid] == nil { return false }
            if Self.memberWakeForbiddenModes.contains(normM) && memberWakeBucketsMs[uid] != nil { return false }
        }
        for uid in memberWakeBucketsMs.keys {
            if normMemberModes[uid] == nil
                && (topMode.map { Self.implicitWakeForbiddenTopModes.contains($0) } ?? false)
            {
                return false
            }
        }
        return true
    }

    public var canonicalWireJSONString: String {
        var entries: [String: CollabJsonValue] = ["silent": .bool(silent)]
        if let deliveryMode {
            entries["delivery_mode"] = .string(deliveryMode.rawValue)
        }
        if let wakeBucketAtMs {
            entries["wake_bucket_at"] = .string(Self.formatISO8601UTC(epochMs: wakeBucketAtMs))
        }
        if let burstHoldSeconds {
            entries["burst_hold_seconds"] = .int(Int64(burstHoldSeconds))
        }
        if !memberWakeBucketsMs.isEmpty {
            var wakes: [String: CollabJsonValue] = [:]
            for (k, v) in memberWakeBucketsMs {
                wakes[k] = .string(Self.formatISO8601UTC(epochMs: v))
            }
            entries["member_wake_buckets"] = .object(wakes)
        }
        if !memberDeliveryModes.isEmpty {
            var modes: [String: CollabJsonValue] = [:]
            for (k, v) in memberDeliveryModes {
                modes[k] = .string(v.rawValue)
            }
            entries["member_delivery_modes"] = .object(modes)
        }
        if !memberBurstHoldSeconds.isEmpty {
            var holds: [String: CollabJsonValue] = [:]
            for (k, v) in memberBurstHoldSeconds {
                holds[k] = .int(Int64(v))
            }
            entries["member_burst_hold_seconds"] = .object(holds)
        }
        return CollabJsonValue.object(entries).canonicalJSONString
    }

    /// Formats UTC epoch milliseconds identically to Java `Instant.ofEpochMilli(ms).toString()`.
    public static func formatISO8601UTC(epochMs: Int64) -> String {
        func pad(_ value: Int64, width: Int) -> String {
            let digits = String(value)
            if digits.count >= width { return digits }
            return String(repeating: "0", count: width - digits.count) + digits
        }
        let q = epochMs / 1_000
        let r = epochMs % 1_000
        let wholeSeconds: Int64 = r < 0 ? q - 1 : q
        let millis: Int64 = r < 0 ? r + 1_000 : r
        let daySeconds: Int64 = 86_400
        var days = wholeSeconds / daySeconds
        var secOfDay = wholeSeconds % daySeconds
        if secOfDay < 0 {
            days -= 1
            secOfDay += daySeconds
        }
        let civil = EtiquetteCivilDate.fromEpochDays(Int(days))
        let hour = secOfDay / 3_600
        let minute = (secOfDay % 3_600) / 60
        let second = secOfDay % 60
        let base =
            "\(pad(Int64(civil.year), width: 4))-\(pad(Int64(civil.month), width: 2))-\(pad(Int64(civil.day), width: 2))T"
            + "\(pad(hour, width: 2)):\(pad(minute, width: 2)):\(pad(second, width: 2))"
        if millis == 0 {
            return "\(base)Z"
        }
        return "\(base).\(pad(millis, width: 3))Z"
    }
}

/// Receiver-side wake routing outcome mirroring backend `enqueue_broadcast_pushes`.
public enum GroupMemberWakeRouteKind: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case suppressed = "suppressed"
    case silent = "silent"
    case deferredBucket = "deferred_bucket"
    case holdBurst = "hold_burst"
    case immediate = "immediate"
}

/// Per-member receiver wake deferral verdict matching backend `6dd65a6c` `enqueue_broadcast_pushes`.
public struct GroupMemberWakeDeferralVerdict: Equatable, Hashable, Sendable {
    public let route: GroupMemberWakeRouteKind
    public let wakeBucketAtMs: Int64?
    public let burstHoldSeconds: Int?
    public let reason: String

    public init(
        route: GroupMemberWakeRouteKind,
        wakeBucketAtMs: Int64? = nil,
        burstHoldSeconds: Int? = nil,
        reason: String
    ) {
        self.route = route
        self.wakeBucketAtMs = wakeBucketAtMs
        self.burstHoldSeconds = burstHoldSeconds
        self.reason = reason
    }
}

/// Pure Groups v2 etiquette planner for outbound per-receiver wake/mode metadata and receiver-side
/// wake deferral parity with `vipi-backend` commit `6dd65a6c`.
public enum GroupEtiquettePlanner: Sendable {
    public static let maxMemberOverrides = 500

    public static func planBroadcast(
        etiquette: EtiquettePayload?,
        createdAtMs: Int64,
        senderTz: String,
        members: [GroupBroadcastMemberEtiquetteInput] = [],
        transportSilent: Bool = false,
        isControl: Bool = false
    ) -> GroupBroadcastEtiquetteWirePlan {
        if isControl {
            return GroupBroadcastEtiquetteWirePlan(isControl: true, silent: true)
        }
        guard let etiquette else {
            return GroupBroadcastEtiquetteWirePlan(
                silent: transportSilent,
                deliveryMode: transportSilent ? .silentNow : nil
            )
        }
        switch etiquette.mode {
        case .silent:
            return GroupBroadcastEtiquetteWirePlan(silent: true, deliveryMode: .silentNow)
        case .holdBurst:
            return planHoldBurstBroadcast(etiquette: etiquette, createdAtMs: createdAtMs, members: members)
        case .defer:
            return planDeferredBroadcast(
                etiquette: etiquette, createdAtMs: createdAtMs, senderTz: senderTz, members: members
            )
        case .standard, .urgentKnock, .digest:
            return GroupBroadcastEtiquetteWirePlan(
                silent: transportSilent,
                deliveryMode: transportSilent ? .silentNow : nil
            )
        }
    }

    private static func canonicalUUID(_ raw: String) -> String? {
        guard raw.count == 36, let parsed = UUID(uuidString: raw) else { return nil }
        let lower = parsed.uuidString.lowercased()
        return raw.lowercased() == lower ? lower : nil
    }

    private static func planHoldBurstBroadcast(
        etiquette: EtiquettePayload,
        createdAtMs: Int64,
        members: [GroupBroadcastMemberEtiquetteInput]
    ) -> GroupBroadcastEtiquetteWirePlan {
        let topHold = HoldBurstCoalescer.clampHoldSeconds(etiquette.burstHoldSec)
        var memberWakes: [String: Int64] = [:]
        var memberModes: [String: WireDeliveryMode] = [:]
        var memberHolds: [String: Int] = [:]
        for member in members.prefix(maxMemberOverrides) {
            guard let uid = canonicalUUID(member.memberId) else { continue }
            let expMode = member.explicitMode.flatMap { $0.isAllowedForGroupMember ? $0 : nil }
            switch expMode?.normalizedForBackend() {
            case .silentNow:
                memberModes[uid] = .silentNow
            case .standard:
                memberModes[uid] = .standard
            case .nextOpen:
                memberModes[uid] = .nextOpen
                if let wake = resolveMemberBucketMs(bucket: .nextOpen, createdAtMs: createdAtMs, member: member) {
                    memberWakes[uid] = wake
                }
            case .defer:
                if let wake = resolveMemberBucketMs(bucket: .nextOpen, createdAtMs: createdAtMs, member: member) {
                    memberModes[uid] = .defer
                    memberWakes[uid] = wake
                }
            case .holdBurst, .none:
                if let explicitHold = member.explicitBurstHoldSec {
                    let clamped = HoldBurstCoalescer.clampHoldSeconds(explicitHold)
                    if clamped != topHold {
                        memberHolds[uid] = clamped
                    }
                }
            case .control, .immediate, .silent:
                break
            }
        }
        return GroupBroadcastEtiquetteWirePlan(
            silent: false,
            deliveryMode: .holdBurst,
            wakeBucketAtMs: nil,
            burstHoldSeconds: topHold,
            memberWakeBucketsMs: memberWakes,
            memberDeliveryModes: memberModes,
            memberBurstHoldSeconds: memberHolds
        )
    }

    private static func planDeferredBroadcast(
        etiquette: EtiquettePayload,
        createdAtMs: Int64,
        senderTz: String,
        members: [GroupBroadcastMemberEtiquetteInput]
    ) -> GroupBroadcastEtiquetteWirePlan {
        let bucket = etiquette.bucket
        let isNextOpen = bucket == .nextOpen
        var memberWakes: [String: Int64] = [:]
        var memberModes: [String: WireDeliveryMode] = [:]
        var memberHolds: [String: Int] = [:]
        for member in members.prefix(maxMemberOverrides) {
            guard let uid = canonicalUUID(member.memberId) else { continue }
            let expMode = member.explicitMode.flatMap { $0.isAllowedForGroupMember ? $0 : nil }
            switch expMode?.normalizedForBackend() {
            case .silentNow:
                memberModes[uid] = .silentNow
            case .standard:
                memberModes[uid] = .standard
            case .holdBurst:
                memberModes[uid] = .holdBurst
                memberHolds[uid] = HoldBurstCoalescer.clampHoldSeconds(member.explicitBurstHoldSec)
            case .nextOpen, .defer, .none:
                if let bucket, bucket != .custom,
                    let wake = resolveMemberBucketMs(bucket: bucket, createdAtMs: createdAtMs, member: member)
                {
                    memberWakes[uid] = wake
                }
            case .control, .immediate, .silent:
                break
            }
        }

        let defaultWakeMs: Int64?
        if isNextOpen {
            defaultWakeMs = etiquette.deliverAlertAtMs.map {
                PushWakeScheduleMath.quantizeTo30MinUtcBucket(targetMs: $0, createdAtMs: createdAtMs)
            }
        } else {
            let targetMs: Int64?
            if let explicit = etiquette.deliverAlertAtMs {
                targetMs = explicit
            } else if let bucket, bucket != .custom {
                let cleanSenderTz = PeerTimezoneHint.normalizeTimezoneID(senderTz) ?? "UTC"
                targetMs =
                    EtiquetteSlotResolver.resolveBucket(
                        bucket: bucket,
                        nowMs: createdAtMs,
                        senderTz: cleanSenderTz,
                        peerRoutineHint: nil,
                        peerTimezoneId: etiquette.targetTz ?? cleanSenderTz
                    ).deliverAlertAtMs
            } else {
                targetMs = nil
            }
            defaultWakeMs = targetMs.map {
                PushWakeScheduleMath.quantizeTo30MinUtcBucket(targetMs: $0, createdAtMs: createdAtMs)
            }
        }

        return GroupBroadcastEtiquetteWirePlan(
            silent: false,
            deliveryMode: isNextOpen ? .nextOpen : .defer,
            wakeBucketAtMs: defaultWakeMs,
            burstHoldSeconds: nil,
            memberWakeBucketsMs: memberWakes,
            memberDeliveryModes: memberModes,
            memberBurstHoldSeconds: memberHolds
        )
    }

    private static func resolveMemberBucketMs(
        bucket: EtiquetteBucket,
        createdAtMs: Int64,
        member: GroupBroadcastMemberEtiquetteInput
    ) -> Int64? {
        let validHint: PeerRoutineHint? = {
            guard let v = member.routineHint?.validated(), v.enabled, v.tz != nil else { return nil }
            return v
        }()
        guard let cleanTz = validHint?.tz ?? PeerTimezoneHint.normalizeTimezoneID(member.tz) else {
            return nil
        }
        let slot = EtiquetteSlotResolver.resolveBucket(
            bucket: bucket,
            nowMs: createdAtMs,
            senderTz: cleanTz,
            peerRoutineHint: validHint,
            peerTimezoneId: cleanTz
        )
        return PushWakeScheduleMath.quantizeTo30MinUtcBucket(
            targetMs: slot.deliverAlertAtMs, createdAtMs: createdAtMs
        )
    }

    /// Pure receiver wake-deferral router mirroring `vipi/groups/broadcast.py::enqueue_broadcast_pushes`
    /// in backend `6dd65a6c` for a single group member device.
    public static func resolveReceiverWakeDeferral(
        pushLevel: GroupPushLevel,
        isMentioned: Bool,
        senderDefaultMode: WireDeliveryMode?,
        senderMemberMode: WireDeliveryMode?,
        senderDefaultWakeBucketMs: Int64?,
        senderMemberWakeBucketMs: Int64?,
        senderBurstHoldSeconds: Int?,
        cursorPreference: GroupEtiquettePreference,
        devicePreference: GroupEtiquettePreference,
        nowMs: Int64,
        activeQuietWindowEndMs: Int64? = nil
    ) -> GroupMemberWakeDeferralVerdict {
        if pushLevel == .muted {
            return GroupMemberWakeDeferralVerdict(route: .suppressed, reason: "push_level_muted")
        }
        if pushLevel == .mentions && !isMentioned {
            return GroupMemberWakeDeferralVerdict(route: .suppressed, reason: "mentions_only_unmatched")
        }
        let senderMode = (senderMemberMode ?? senderDefaultMode)?.normalizedForBackend()
        if senderMode == .silentNow {
            return GroupMemberWakeDeferralVerdict(route: .silent, reason: "sender_silent")
        }
        if cursorPreference.mode == .silent {
            return GroupMemberWakeDeferralVerdict(route: .silent, reason: "cursor_etiquette_silent")
        }
        if devicePreference.mode == .silent {
            return GroupMemberWakeDeferralVerdict(route: .silent, reason: "device_etiquette_silent")
        }
        let explicitWake: Int64?
        if let memberWake = senderMemberWakeBucketMs {
            explicitWake = memberWake
        } else if senderMode == nil || senderMode == .defer || senderMode == .nextOpen {
            explicitWake = senderDefaultWakeBucketMs
        } else {
            explicitWake = nil
        }
        if let explicitWake {
            let finalWake: Int64
            if let qEnd = activeQuietWindowEndMs, qEnd > explicitWake {
                finalWake = PushWakeScheduleMath.quantizeTo30MinUtcBucket(targetMs: qEnd, createdAtMs: nowMs)
            } else {
                finalWake = explicitWake
            }
            return GroupMemberWakeDeferralVerdict(
                route: .deferredBucket,
                wakeBucketAtMs: finalWake,
                reason: "explicit_wake_bucket"
            )
        }
        if let qEnd = activeQuietWindowEndMs, qEnd > nowMs {
            let qBucket = PushWakeScheduleMath.quantizeTo30MinUtcBucket(targetMs: qEnd, createdAtMs: nowMs)
            return GroupMemberWakeDeferralVerdict(
                route: .deferredBucket,
                wakeBucketAtMs: qBucket,
                reason: "device_quiet_window_override"
            )
        }
        let burstTriggered =
            senderMode == .holdBurst || cursorPreference.mode == .holdBurst || devicePreference.mode == .holdBurst
        if burstTriggered {
            let sHold =
                senderMode == .holdBurst ? HoldBurstCoalescer.clampHoldSeconds(senderBurstHoldSeconds) : 0
            let cHold = cursorPreference.effectiveBurstHoldSeconds ?? 0
            let dHold = devicePreference.effectiveBurstHoldSeconds ?? 0
            let best = max(sHold, max(cHold, dHold))
            let resolvedHold = HoldBurstCoalescer.clampHoldSeconds(best > 0 ? best : nil)
            return GroupMemberWakeDeferralVerdict(
                route: .holdBurst,
                burstHoldSeconds: resolvedHold,
                reason: "hold_burst_scheduled"
            )
        }
        return GroupMemberWakeDeferralVerdict(route: .immediate, reason: "immediate_wake")
    }
}

/// Pure parser for backend `push/providers.py` wake/burst push metadata (`kind`, `wake`,
/// `wake_version`, `urgency`, `burst_count`), shared identically across Android FCM and iOS APNs/NSE.
public struct PushWakeNotificationMetadata: Equatable, Hashable, Sendable {
    private static let wakeV1Kinds: Set<String> = ["wake-v1", "wake_v1", "deferred_wake", "wake"]
    private static let wakeV1Values: Set<String> = ["wake-v1", "wake_v1"]
    private static let wakeV1Urgencies: Set<String> = ["wake-v1", "wake_v1", "deferred_wake"]

    public let isInboxChanged: Bool
    public let isWakeV1: Bool
    public let burstCount: Int?

    public var isHoldBurstWake: Bool {
        isWakeV1 && burstCount != nil
    }

    public init(isInboxChanged: Bool, isWakeV1: Bool, burstCount: Int?) {
        self.isInboxChanged = isInboxChanged
        self.isWakeV1 = isWakeV1
        self.burstCount = burstCount
    }

    public static func isWakeV1Kind(_ kind: String?) -> Bool {
        guard let clean = kind?.trimmingCharacters(in: .whitespacesAndNewlines), !clean.isEmpty else {
            return false
        }
        return wakeV1Kinds.contains(clean)
    }

    public static func parse(stringFields: [String: String]) -> PushWakeNotificationMetadata {
        var userInfo: [AnyHashable: Any] = [:]
        for (k, v) in stringFields {
            userInfo[k] = v
        }
        return parse(userInfo: userInfo)
    }

    public static func parse(userInfo: [AnyHashable: Any]) -> PushWakeNotificationMetadata {
        let kind = (userInfo["kind"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let wake = (userInfo["wake"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let wakeVersion = (userInfo["wake_version"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let urgency = (userInfo["urgency"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let isWake =
            isWakeV1Kind(kind)
            || (wake.map { wakeV1Values.contains($0) } ?? false)
            || (wakeVersion.map { wakeV1Values.contains($0) } ?? false)
            || (urgency.map { wakeV1Urgencies.contains($0) } ?? false)

        let rawBurst = userInfo["burst_count"]
        let parsedBurst: Int?
        if let numVal = rawBurst as? NSNumber {
            if type(of: numVal) == type(of: NSNumber(value: true)) {
                parsedBurst = nil
            } else {
                let v = numVal.intValue
                parsedBurst = (Double(v) == numVal.doubleValue && v >= 1) ? v : nil
            }
        } else if let strVal = rawBurst as? String,
            let parsed = Int(strVal.trimmingCharacters(in: .whitespacesAndNewlines)),
            parsed >= 1
        {
            parsedBurst = parsed
        } else {
            parsedBurst = nil
        }

        return PushWakeNotificationMetadata(
            isInboxChanged: kind == "inbox_changed",
            isWakeV1: isWake,
            burstCount: parsedBurst
        )
    }
}
