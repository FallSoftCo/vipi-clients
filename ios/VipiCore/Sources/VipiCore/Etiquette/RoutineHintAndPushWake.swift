import CryptoKit
import Foundation

/// Uniform trust gate shared across `routine_hint`, `timezone_hint`, and `notification_sound`.
public struct EtiquetteTrustContext: Equatable, Hashable, Sendable {
    public let isTrusted: Bool
    public let isBlocked: Bool
    public let isGuest: Bool
    public let hasUnreviewedIdentityChange: Bool

    public init(
        isTrusted: Bool,
        isBlocked: Bool = false,
        isGuest: Bool = false,
        hasUnreviewedIdentityChange: Bool = false
    ) {
        self.isTrusted = isTrusted
        self.isBlocked = isBlocked
        self.isGuest = isGuest
        self.hasUnreviewedIdentityChange = hasUnreviewedIdentityChange
    }

    public var canShareOrAcceptProfileHints: Bool {
        isTrusted && !isBlocked && !isGuest && !hasUnreviewedIdentityChange
    }
}

/// Privacy-rounded 30-min window inside `PeerRoutineHint` (zero custom labels).
public struct RoutineHintWindow: Codable, Equatable, Hashable, Sendable {
    public let kind: RoutineWindowKind
    public let days: Int
    public let startMin: Int
    public let endMin: Int

    public init(kind: RoutineWindowKind, days: Int, startMin: Int, endMin: Int) {
        self.kind = kind
        self.days = days
        self.startMin = startMin
        self.endMin = endMin
    }

    private enum CodingKeys: String, CodingKey {
        case kind
        case days
        case startMin = "start_min"
        case endMin = "end_min"
    }

    public var isValidWire: Bool {
        WeekdayMask.isValid(days)
            && (0...1440).contains(startMin)
            && (0...1440).contains(endMin)
            && startMin % LocalRoutineEngine.routineQuantumMin == 0
            && endMin % LocalRoutineEngine.routineQuantumMin == 0
            && startMin != endMin
    }

    public func toCollabJson() -> CollabJsonValue {
        .object([
            "kind": .string(kind.rawValue),
            "days": .int(Int64(days)),
            "start_min": .int(Int64(startMin)),
            "end_min": .int(Int64(endMin))
        ])
    }
}

/// Trust-gated E2EE `ChatPayload.routine_hint` piggyback (default ON for trusted friends, max 4
/// windows, 30-min multiples only, zero custom labels, tombstoned when opted out).
public struct PeerRoutineHint: Codable, Equatable, Hashable, Sendable {
    public static let fieldName = "routine_hint"
    public static let currentVersion = 1
    public static let maxWindows = 4

    public let version: Int
    public let revision: Int64
    public let enabled: Bool
    public let tz: String?
    public let windows: [RoutineHintWindow]

    public init(
        version: Int = PeerRoutineHint.currentVersion,
        revision: Int64,
        enabled: Bool,
        tz: String?,
        windows: [RoutineHintWindow]
    ) {
        self.version = version
        self.revision = revision
        self.enabled = enabled
        self.tz = tz
        self.windows = windows
    }

    public static func tombstone(revision: Int64) -> PeerRoutineHint {
        precondition(revision > 0, "revision must be positive")
        return PeerRoutineHint(
            version: currentVersion,
            revision: revision,
            enabled: false,
            tz: nil,
            windows: []
        )
    }

    public func validated() -> PeerRoutineHint? {
        guard version == Self.currentVersion, revision > 0 else { return nil }
        if !enabled {
            guard tz == nil, windows.isEmpty else { return nil }
            return self
        }
        guard let cleanTz = PeerTimezoneHint.normalizeTimezoneID(tz),
            windows.count <= Self.maxWindows,
            windows.allSatisfy(\.isValidWire)
        else {
            return nil
        }
        return PeerRoutineHint(
            version: version,
            revision: revision,
            enabled: true,
            tz: cleanTz,
            windows: windows
        )
    }

    public var canonicalJSONString: String {
        CollabJsonValue.object([
            "version": .int(Int64(version)),
            "revision": .int(revision),
            "enabled": .bool(enabled),
            "tz": tz.map(CollabJsonValue.string) ?? .null,
            "windows": .array(windows.map { $0.toCollabJson() })
        ]).canonicalJSONString
    }

    public static func parseWire(_ json: String, trust: EtiquetteTrustContext) -> PeerRoutineHint? {
        guard trust.canShareOrAcceptProfileHints,
            let decoded = try? JSONDecoder().decode(PeerRoutineHint.self, from: Data(json.utf8))
        else {
            return nil
        }
        return decoded.validated()
    }

    public static func shouldAcceptRevision(storedRevision: Int64?, incomingRevision: Int64) -> Bool {
        guard incomingRevision > 0 else { return false }
        guard let storedRevision else { return true }
        return incomingRevision > storedRevision
    }
}

/// Fault-tolerant wire wrapper so malformed or future `routine_hint` payloads never drop a message.
public struct EncodedRoutineHint: Codable, Equatable, Sendable {
    public let value: PeerRoutineHint?

    public init(_ hint: PeerRoutineHint) {
        self.value = hint.validated()
    }

    public init(from decoder: Decoder) throws {
        self.value = (try? PeerRoutineHint(from: decoder))?.validated()
    }

    public func encode(to encoder: Encoder) throws {
        try value?.encode(to: encoder)
    }
}

/// Deterministic `push_wakes` 30-min UTC bucket quantization and HMAC-SHA256 anti-stampede jitter.
public enum PushWakeScheduleMath: Sendable {
    public static let wakeBucketMs: Int64 = 1_800_000
    public static let maxHorizonMs: Int64 = 172_800_000

    public static func quantizeTo30MinUtcBucket(targetMs: Int64, createdAtMs: Int64) -> Int64 {
        let clamped = min(max(targetMs, createdAtMs), createdAtMs + maxHorizonMs)
        return ((clamped + wakeBucketMs - 1) / wakeBucketMs) * wakeBucketMs
    }

    public static func deterministicJitterMs(
        secret: Data,
        deviceId: String,
        wakeBucketAtMs: Int64,
        spreadMs: Int64
    ) -> Int64 {
        precondition(spreadMs > 0, "spreadMs must be positive")
        let normalizedId = deviceId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let message = Data("\(normalizedId):\(wakeBucketAtMs / 1000)".utf8)
        let mac = HMAC<SHA256>.authenticationCode(for: message, using: SymmetricKey(data: secret))
        var raw: UInt64 = 0
        for byte in mac.prefix(8) {
            raw = (raw << 8) | UInt64(byte)
        }
        return Int64(raw % UInt64(spreadMs))
    }

    public static func computeFireAtMs(
        secret: Data,
        deviceId: String,
        createdAtMs: Int64,
        targetMs: Int64,
        spreadMs: Int64
    ) -> Int64 {
        let bucket = quantizeTo30MinUtcBucket(targetMs: targetMs, createdAtMs: createdAtMs)
        return bucket
            + deterministicJitterMs(
                secret: secret,
                deviceId: deviceId,
                wakeBucketAtMs: bucket,
                spreadMs: spreadMs
            )
    }
}

/// Enforces the anti-pull-forward invariant on outgoing post-send edits and incoming replays.
public enum EtiquetteMutationGuard: Sendable {
    public static func isSenderPostSendEditAllowed(
        original: EtiquettePayload,
        attempted: EtiquettePayload
    ) -> Bool {
        false
    }

    private static func quietnessRank(_ mode: EtiquetteMode) -> Int {
        switch mode {
        case .silent:
            return 3
        case .defer, .digest, .holdBurst:
            return 2
        case .standard:
            return 1
        case .urgentKnock:
            return 0
        }
    }

    public static func reconcileIncomingReplay(
        existing: EtiquettePayload,
        replayed: EtiquettePayload
    ) -> EtiquettePayload {
        let existingRank = quietnessRank(existing.mode)
        let replayedRank = quietnessRank(replayed.mode)
        if existingRank > replayedRank { return existing }
        if replayedRank > existingRank { return replayed }
        if existing.mode == .defer && replayed.mode == .defer {
            let existingTs = existing.deliverAlertAtMs ?? 0
            let replayedTs = replayed.deliverAlertAtMs ?? 0
            return replayedTs > existingTs ? replayed : existing
        }
        if existing.mode == .holdBurst && replayed.mode == .holdBurst {
            let existingHold = existing.burstHoldSec ?? EtiquettePayload.defaultBurstHoldSec
            let replayedHold = replayed.burstHoldSec ?? EtiquettePayload.defaultBurstHoldSec
            return replayedHold > existingHold ? replayed : existing
        }
        return existing
    }
}
