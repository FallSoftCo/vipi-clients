import CryptoKit
import Foundation

/// Clamped iOS `DeviceActivitySchedule` plan enforcing Apple's `>= 15 min` interval floor.
public struct IosDeviceActivitySchedulePlan: Equatable, Hashable, Sendable {
    public let startMinOfDay: Int
    public let effectiveEndMinOfDay: Int
    public let effectiveDurationMinutes: Int
    public let clampedToMinFloor: Bool
    public let spansMidnight: Bool
    public let effectiveDriftThresholdSec: Int
    public let effectiveWarningLeadSec: Int
    public let includesPastActivity: Bool

    public init(
        startMinOfDay: Int,
        effectiveEndMinOfDay: Int,
        effectiveDurationMinutes: Int,
        clampedToMinFloor: Bool,
        spansMidnight: Bool,
        effectiveDriftThresholdSec: Int,
        effectiveWarningLeadSec: Int,
        includesPastActivity: Bool
    ) {
        self.startMinOfDay = startMinOfDay
        self.effectiveEndMinOfDay = effectiveEndMinOfDay
        self.effectiveDurationMinutes = effectiveDurationMinutes
        self.clampedToMinFloor = clampedToMinFloor
        self.spansMidnight = spansMidnight
        self.effectiveDriftThresholdSec = effectiveDriftThresholdSec
        self.effectiveWarningLeadSec = effectiveWarningLeadSec
        self.includesPastActivity = includesPastActivity
    }
}

/// Policy clamping iOS `DeviceActivityMonitor` schedules and thresholds.
public enum IosDeviceActivityPolicy: Sendable {
    public static func clampSchedule(
        startMinOfDay: Int,
        endMinOfDay: Int,
        requestedDriftThresholdSec: Int = AloneTimeConstants.defaultDriftThresholdSec,
        requestedWarningLeadSec: Int = 0
    ) -> IosDeviceActivitySchedulePlan {
        let cleanStart = min(max(startMinOfDay, 0), 1439)
        let cleanEndRaw = min(max(endMinOfDay, 0), 1440)
        let rawDurationMin: Int
        if cleanEndRaw > cleanStart {
            rawDurationMin = cleanEndRaw - cleanStart
        } else if cleanEndRaw < cleanStart {
            rawDurationMin = (1440 - cleanStart) + cleanEndRaw
        } else {
            rawDurationMin = 0
        }
        let effectiveDurationMin = min(
            max(rawDurationMin, AloneTimeConstants.iosDeviceActivityMinIntervalMin),
            1440
        )
        let clampedToFloor = rawDurationMin < AloneTimeConstants.iosDeviceActivityMinIntervalMin
        let sumMin = cleanStart + effectiveDurationMin
        let effectiveEnd = sumMin == 1440 ? 1440 : (sumMin % 1440)
        let maxDriftSec = min(AloneTimeConstants.maxDriftThresholdSec, effectiveDurationMin * 60)
        let effectiveDriftSec = min(
            max(requestedDriftThresholdSec, AloneTimeConstants.minDriftThresholdSec),
            maxDriftSec
        )
        let effectiveWarningSec: Int
        if requestedWarningLeadSec <= 0 || requestedWarningLeadSec >= effectiveDriftSec {
            effectiveWarningSec = 0
        } else {
            effectiveWarningSec = requestedWarningLeadSec
        }
        return IosDeviceActivitySchedulePlan(
            startMinOfDay: cleanStart,
            effectiveEndMinOfDay: effectiveEnd,
            effectiveDurationMinutes: effectiveDurationMin,
            clampedToMinFloor: clampedToFloor,
            spansMidnight: sumMin > 1440,
            effectiveDriftThresholdSec: effectiveDriftSec,
            effectiveWarningLeadSec: effectiveWarningSec,
            includesPastActivity: true
        )
    }
}

/// Minimal App Group JSON state snapshot read by `DeviceActivityMonitor` / `ShieldConfiguration`
/// extensions (**zero `MessageVault` keys, zero plaintext app names/bundle IDs**).
public struct IosGuardianAppGroupSnapshot: Equatable, Hashable, Sendable {
    public static let currentVersion = 1

    private static let allowedKeys: Set<String> = [
        "version",
        "phase",
        "session_ends_at_ms",
        "quick_check_ends_at_ms",
        "cooldown_ends_at_ms",
        "drift_count",
        "drift_threshold_sec",
        "opaque_token_hashes",
        "shelf_off_ramp_kinds"
    ]

    private static let hexDigits: [Character] = Array("0123456789abcdef")

    public let version: Int
    public let phase: AloneTimePhase
    public let sessionEndsAtMs: Int64?
    public let quickCheckEndsAtMs: Int64?
    public let cooldownEndsAtMs: Int64?
    public let driftCount: Int
    public let driftThresholdSec: Int
    public let opaqueTokenHashes: [String]
    public let shelfOffRampKinds: [AloneTimeShelfKind]

    public init(
        version: Int = IosGuardianAppGroupSnapshot.currentVersion,
        phase: AloneTimePhase,
        sessionEndsAtMs: Int64?,
        quickCheckEndsAtMs: Int64?,
        cooldownEndsAtMs: Int64?,
        driftCount: Int,
        driftThresholdSec: Int,
        opaqueTokenHashes: [String],
        shelfOffRampKinds: [AloneTimeShelfKind]
    ) {
        self.version = version
        self.phase = phase
        self.sessionEndsAtMs = sessionEndsAtMs
        self.quickCheckEndsAtMs = quickCheckEndsAtMs
        self.cooldownEndsAtMs = cooldownEndsAtMs
        self.driftCount = driftCount
        self.driftThresholdSec = driftThresholdSec
        self.opaqueTokenHashes = opaqueTokenHashes
        self.shelfOffRampKinds = shelfOffRampKinds
    }

    public func validated() -> IosGuardianAppGroupSnapshot? {
        guard version == Self.currentVersion, driftCount >= 0 else { return nil }
        let driftBounds =
            AloneTimeConstants.minDriftThresholdSec...AloneTimeConstants.maxDriftThresholdSec
        guard driftBounds.contains(driftThresholdSec) else { return nil }
        guard opaqueTokenHashes.count <= AloneTimeConstants.maxOpaqueTokenHashes,
            opaqueTokenHashes.allSatisfy({ Self.isValidSha256Hex($0) }),
            shelfOffRampKinds.count <= AloneTimeConstants.maxShelfItems
        else {
            return nil
        }
        let normalized = IosGuardianAppGroupSnapshot(
            version: version,
            phase: phase,
            sessionEndsAtMs: sessionEndsAtMs,
            quickCheckEndsAtMs: quickCheckEndsAtMs,
            cooldownEndsAtMs: cooldownEndsAtMs,
            driftCount: driftCount,
            driftThresholdSec: driftThresholdSec,
            opaqueTokenHashes: Array(Set(opaqueTokenHashes)).sorted(),
            shelfOffRampKinds: shelfOffRampKinds
        )
        guard normalized.canonicalJSONString.utf8.count <= AloneTimeConstants.maxAppGroupSnapshotBytes else {
            return nil
        }
        return normalized
    }

    public var canonicalJSONString: String {
        CollabJsonValue.object([
            "version": .int(Int64(version)),
            "phase": .string(phase.rawValue),
            "session_ends_at_ms": sessionEndsAtMs.map(CollabJsonValue.int) ?? .null,
            "quick_check_ends_at_ms": quickCheckEndsAtMs.map(CollabJsonValue.int) ?? .null,
            "cooldown_ends_at_ms": cooldownEndsAtMs.map(CollabJsonValue.int) ?? .null,
            "drift_count": .int(Int64(driftCount)),
            "drift_threshold_sec": .int(Int64(driftThresholdSec)),
            "opaque_token_hashes": .array(opaqueTokenHashes.map(CollabJsonValue.string)),
            "shelf_off_ramp_kinds": .array(shelfOffRampKinds.map { .string($0.rawValue) })
        ]).canonicalJSONString
    }

    public static func hashOpaqueToken(_ rawTokenBytes: Data) -> String {
        let digest = SHA256.hash(data: rawTokenBytes)
        var out = ""
        out.reserveCapacity(64)
        for byte in digest {
            out.append(hexDigits[Int(byte >> 4)])
            out.append(hexDigits[Int(byte & 0x0F)])
        }
        return out
    }

    public static func isValidSha256Hex(_ candidate: String) -> Bool {
        guard candidate.utf8.count == 64 else { return false }
        return candidate.unicodeScalars.allSatisfy { scalar in
            let v = scalar.value
            return (v >= 0x30 && v <= 0x39) || (v >= 0x61 && v <= 0x66)
        }
    }

    public static func parseAndValidate(_ json: String) -> IosGuardianAppGroupSnapshot? {
        let rawBytes = Data(json.utf8)
        guard rawBytes.count <= AloneTimeConstants.maxAppGroupSnapshotBytes,
            let root = try? JSONDecoder().decode(CollabJsonValue.self, from: rawBytes),
            let dict = root.objectValue,
            allowedKeys.isSuperset(of: dict.keys),
            let versionVal = dict["version"]?.intValue,
            let phaseStr = dict["phase"]?.stringValue,
            let phase = AloneTimePhase(rawValue: phaseStr),
            let sessionEnd = parseOptionalInt64(dict["session_ends_at_ms"]),
            let quickCheckEnd = parseOptionalInt64(dict["quick_check_ends_at_ms"]),
            let cooldownEnd = parseOptionalInt64(dict["cooldown_ends_at_ms"]),
            let driftCount = dict["drift_count"]?.intValue,
            let driftThreshold = dict["drift_threshold_sec"]?.intValue,
            let rawHashes = dict["opaque_token_hashes"]?.arrayValue,
            rawHashes.count <= AloneTimeConstants.maxOpaqueTokenHashes,
            let rawKinds = dict["shelf_off_ramp_kinds"]?.arrayValue,
            rawKinds.count <= AloneTimeConstants.maxShelfItems
        else {
            return nil
        }
        var hashes: [String] = []
        hashes.reserveCapacity(rawHashes.count)
        for item in rawHashes {
            guard let str = item.stringValue else { return nil }
            hashes.append(str)
        }
        var kinds: [AloneTimeShelfKind] = []
        kinds.reserveCapacity(rawKinds.count)
        for item in rawKinds {
            guard let str = item.stringValue, let kind = AloneTimeShelfKind(rawValue: str) else {
                return nil
            }
            kinds.append(kind)
        }
        return IosGuardianAppGroupSnapshot(
            version: Int(versionVal),
            phase: phase,
            sessionEndsAtMs: sessionEnd.value,
            quickCheckEndsAtMs: quickCheckEnd.value,
            cooldownEndsAtMs: cooldownEnd.value,
            driftCount: Int(driftCount),
            driftThresholdSec: Int(driftThreshold),
            opaqueTokenHashes: hashes,
            shelfOffRampKinds: kinds
        ).validated()
    }

    private struct BoxedOptionalInt64 {
        let value: Int64?
    }

    private static func parseOptionalInt64(_ entry: CollabJsonValue?) -> BoxedOptionalInt64? {
        guard let entry, entry != .null else {
            return BoxedOptionalInt64(value: nil)
        }
        guard let val = entry.intValue else { return nil }
        return BoxedOptionalInt64(value: val)
    }
}

/// Operating modes for Android Tier 2 `UsageStatsManager` guardian (never `AccessibilityService`).
public enum AndroidGuardianMode: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case forbiddenAccessibilityRejected = "forbidden_accessibility_rejected"
    case idleSessionInactive = "idle_session_inactive"
    case pausedQuickCheck = "paused_quick_check"
    case tier1FallbackPermissionRevoked = "tier1_fallback_permission_revoked"
    case tier1FallbackFgsTimeout = "tier1_fallback_fgs_timeout"
    case tier1FallbackNoNudgeSurface = "tier1_fallback_no_nudge_surface"
    case degradedBatterySaver = "degraded_battery_saver"
    case activeGuardian = "active_guardian"
}

/// Calm intervention surface chosen on Android when cumulative drift threshold is crossed.
public enum AndroidNudgeSurface: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case none = "none"
    case calmNotification = "calm_notification"
    case softOverlayCard = "soft_overlay_card"
    case inAppShelfOnly = "in_app_shelf_only"
}

/// Live OS permission, Battery Saver, and FGS lifecycle inputs on Android.
public struct AndroidGuardianRuntimeInput: Equatable, Hashable, Sendable {
    public let sessionPhase: AloneTimePhase
    public let usageStatsPermissionGranted: Bool
    public let notificationsPermissionGranted: Bool
    public let overlayPermissionGranted: Bool
    public let batterySaverActive: Bool
    public let fgsTimedOut: Bool
    public let cumulativeForegroundDriftSec: Int
    public let driftThresholdSec: Int
    public let accessibilityServiceRequested: Bool

    public init(
        sessionPhase: AloneTimePhase,
        usageStatsPermissionGranted: Bool,
        notificationsPermissionGranted: Bool,
        overlayPermissionGranted: Bool = false,
        batterySaverActive: Bool = false,
        fgsTimedOut: Bool = false,
        cumulativeForegroundDriftSec: Int = 0,
        driftThresholdSec: Int = AloneTimeConstants.defaultDriftThresholdSec,
        accessibilityServiceRequested: Bool = false
    ) {
        self.sessionPhase = sessionPhase
        self.usageStatsPermissionGranted = usageStatsPermissionGranted
        self.notificationsPermissionGranted = notificationsPermissionGranted
        self.overlayPermissionGranted = overlayPermissionGranted
        self.batterySaverActive = batterySaverActive
        self.fgsTimedOut = fgsTimedOut
        self.cumulativeForegroundDriftSec = cumulativeForegroundDriftSec
        self.driftThresholdSec = driftThresholdSec
        self.accessibilityServiceRequested = accessibilityServiceRequested
    }
}

/// Deterministic degradation and nudge routing decision for Android `UsageStatsManager` guardian.
public struct AndroidGuardianDecision: Equatable, Hashable, Sendable {
    public let mode: AndroidGuardianMode
    public let reason: String
    public let shouldRunSpecialUseFgs: Bool
    public let recommendedPollIntervalSec: Int
    public let nudgeSurface: AndroidNudgeSurface
    public let tier1SanctuaryPreserved: Bool

    public init(
        mode: AndroidGuardianMode,
        reason: String,
        shouldRunSpecialUseFgs: Bool,
        recommendedPollIntervalSec: Int,
        nudgeSurface: AndroidNudgeSurface,
        tier1SanctuaryPreserved: Bool
    ) {
        self.mode = mode
        self.reason = reason
        self.shouldRunSpecialUseFgs = shouldRunSpecialUseFgs
        self.recommendedPollIntervalSec = recommendedPollIntervalSec
        self.nudgeSurface = nudgeSurface
        self.tier1SanctuaryPreserved = tier1SanctuaryPreserved
    }
}

/// Evaluates Android `UsageStatsManager` health, Battery Saver backoff, FGS `onTimeout`, and revocation.
public enum AndroidGuardianHealthPolicy: Sendable {
    public static let normalPollIntervalSec = 15
    public static let coarsePollIntervalSec = 60

    public static func evaluate(_ input: AndroidGuardianRuntimeInput) -> AndroidGuardianDecision {
        if input.accessibilityServiceRequested {
            return AndroidGuardianDecision(
                mode: .forbiddenAccessibilityRejected,
                reason: "accessibility_service_forbidden",
                shouldRunSpecialUseFgs: false,
                recommendedPollIntervalSec: 0,
                nudgeSurface: .none,
                tier1SanctuaryPreserved: input.sessionPhase.isSanctuaryActive
            )
        }
        if !input.sessionPhase.isSanctuaryActive {
            return AndroidGuardianDecision(
                mode: .idleSessionInactive,
                reason: "session_not_active",
                shouldRunSpecialUseFgs: false,
                recommendedPollIntervalSec: 0,
                nudgeSurface: .none,
                tier1SanctuaryPreserved: false
            )
        }
        if !input.usageStatsPermissionGranted {
            return AndroidGuardianDecision(
                mode: .tier1FallbackPermissionRevoked,
                reason: "usage_stats_permission_revoked",
                shouldRunSpecialUseFgs: false,
                recommendedPollIntervalSec: 0,
                nudgeSurface: .inAppShelfOnly,
                tier1SanctuaryPreserved: true
            )
        }
        if input.fgsTimedOut {
            return AndroidGuardianDecision(
                mode: .tier1FallbackFgsTimeout,
                reason: "fgs_on_timeout_graceful_stop",
                shouldRunSpecialUseFgs: false,
                recommendedPollIntervalSec: 0,
                nudgeSurface: .inAppShelfOnly,
                tier1SanctuaryPreserved: true
            )
        }
        if !input.notificationsPermissionGranted && !input.overlayPermissionGranted {
            return AndroidGuardianDecision(
                mode: .tier1FallbackNoNudgeSurface,
                reason: "no_out_of_app_nudge_permission",
                shouldRunSpecialUseFgs: false,
                recommendedPollIntervalSec: 0,
                nudgeSurface: .inAppShelfOnly,
                tier1SanctuaryPreserved: true
            )
        }
        if input.sessionPhase == .quickCheckPass {
            return AndroidGuardianDecision(
                mode: .pausedQuickCheck,
                reason: "quick_check_pass_active",
                shouldRunSpecialUseFgs: input.notificationsPermissionGranted,
                recommendedPollIntervalSec: coarsePollIntervalSec,
                nudgeSurface: .none,
                tier1SanctuaryPreserved: true
            )
        }
        let cleanThreshold = min(
            max(input.driftThresholdSec, AloneTimeConstants.minDriftThresholdSec),
            AloneTimeConstants.maxDriftThresholdSec
        )
        let driftExceeded = input.cumulativeForegroundDriftSec >= cleanThreshold
        if input.batterySaverActive {
            let nudge: AndroidNudgeSurface
            if !driftExceeded {
                nudge = .none
            } else if input.notificationsPermissionGranted {
                nudge = .calmNotification
            } else {
                nudge = .inAppShelfOnly
            }
            return AndroidGuardianDecision(
                mode: .degradedBatterySaver,
                reason: "battery_saver_coarse_polling",
                shouldRunSpecialUseFgs: input.notificationsPermissionGranted,
                recommendedPollIntervalSec: coarsePollIntervalSec,
                nudgeSurface: nudge,
                tier1SanctuaryPreserved: true
            )
        }
        let nudge: AndroidNudgeSurface
        if !driftExceeded {
            nudge = .none
        } else if input.overlayPermissionGranted {
            nudge = .softOverlayCard
        } else if input.notificationsPermissionGranted {
            nudge = .calmNotification
        } else {
            nudge = .inAppShelfOnly
        }
        let reason = driftExceeded ? "drift_threshold_crossed" : "monitoring_within_budget"
        return AndroidGuardianDecision(
            mode: .activeGuardian,
            reason: reason,
            shouldRunSpecialUseFgs: input.notificationsPermissionGranted,
            recommendedPollIntervalSec: normalPollIntervalSec,
            nudgeSurface: nudge,
            tier1SanctuaryPreserved: true
        )
    }
}
