import Foundation

/// Self-issued IANA timezone hint piggybacked inside 1:1 encrypted `ChatPayload` JSON.
/// Wire format (cross-platform parity with Android):
/// `"timezone_hint": { "version": 1, "revision": <epoch_ms>, "tz": "Asia/Tokyo" }`
/// or `"tz": null` revision-bumped tombstone when opted out.
public struct PeerTimezoneHint: Codable, Equatable, Hashable, Sendable {
    public static let currentVersion = 1
    public static let maxTimezoneIDLength = 64

    public let version: Int
    public let revision: Int64
    public let tz: String?

    public var isShared: Bool { tz != nil }

    public enum Failure: Error, Equatable, Sendable {
        case invalidHint
    }

    public init(
        version: Int = PeerTimezoneHint.currentVersion,
        revision: Int64,
        tz: String?
    ) throws {
        guard version == Self.currentVersion, revision > 0 else {
            throw Failure.invalidHint
        }
        if let tz {
            guard let normalized = Self.normalizeTimezoneID(tz) else {
                throw Failure.invalidHint
            }
            self.version = version
            self.revision = revision
            self.tz = normalized
        } else {
            self.version = version
            self.revision = revision
            self.tz = nil
        }
    }

    public static func cleared(revision: Int64) throws -> PeerTimezoneHint {
        try PeerTimezoneHint(version: currentVersion, revision: revision, tz: nil)
    }

    private enum CodingKeys: String, CodingKey {
        case version
        case revision
        case tz
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let decodedVersion = try container.decode(Int.self, forKey: .version)
        let decodedRevision = try container.decode(Int64.self, forKey: .revision)
        guard decodedVersion == Self.currentVersion, decodedRevision > 0 else {
            throw Failure.invalidHint
        }
        let decodedTZ: String?
        if container.contains(.tz) {
            if try container.decodeNil(forKey: .tz) {
                decodedTZ = nil
            } else {
                let raw = try container.decode(String.self, forKey: .tz)
                guard let normalized = Self.normalizeTimezoneID(raw) else {
                    throw Failure.invalidHint
                }
                decodedTZ = normalized
            }
        } else {
            decodedTZ = nil
        }
        self.version = decodedVersion
        self.revision = decodedRevision
        self.tz = decodedTZ
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(version, forKey: .version)
        try container.encode(revision, forKey: .revision)
        if let tz {
            try container.encode(tz, forKey: .tz)
        } else {
            try container.encodeNil(forKey: .tz)
        }
    }

    /// Validates that this hint is well-formed (cleared tombstones always validate).
    public func validated() -> PeerTimezoneHint? {
        guard version == Self.currentVersion, revision > 0 else { return nil }
        guard let tz else { return self }
        guard let normalized = Self.normalizeTimezoneID(tz) else { return nil }
        return try? PeerTimezoneHint(version: version, revision: revision, tz: normalized)
    }

    /// Stable local fingerprint distinguishing materially different outbound states.
    public var fingerprint: String {
        guard let tz else { return "0|" }
        return "1|\(tz)"
    }

    public static func normalizeTimezoneID(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty,
            trimmed.count <= maxTimezoneIDLength,
            trimmed.range(of: "^[A-Za-z0-9_+\\-/]+$", options: .regularExpression) != nil,
            TimeZone(identifier: trimmed) != nil
        else {
            return nil
        }
        return trimmed
    }
}

/// Fault-tolerant wire wrapper mirroring `EncodedLearningContext`: malformed or future
/// `timezone_hint` payloads never drop or fail an authenticated 1:1 message.
public struct EncodedTimezoneHint: Codable, Equatable, Sendable {
    public let value: PeerTimezoneHint?

    public init(_ hint: PeerTimezoneHint) {
        self.value = hint
    }

    public init(from decoder: Decoder) throws {
        self.value = try? PeerTimezoneHint(from: decoder)
    }

    public func encode(to encoder: Encoder) throws {
        try value?.encode(to: encoder)
    }
}

/// Snapshot of a peer's local clock when their timezone differs by at least 2 hours.
public struct PeerLocalTimeSnapshot: Equatable, Hashable, Sendable {
    public let peerTimeZoneID: String
    public let peerOffsetSeconds: Int
    public let localOffsetSeconds: Int
    public let offsetDeltaSeconds: Int
    public let peerHour24: Int
    public let peerMinute: Int
    public let isQuietHours: Bool
    public let formattedClock: String
    public let localeIdentifier: String

    public init(
        peerTimeZoneID: String,
        peerOffsetSeconds: Int,
        localOffsetSeconds: Int,
        offsetDeltaSeconds: Int,
        peerHour24: Int,
        peerMinute: Int,
        isQuietHours: Bool,
        formattedClock: String,
        localeIdentifier: String = "en"
    ) {
        self.peerTimeZoneID = peerTimeZoneID
        self.peerOffsetSeconds = peerOffsetSeconds
        self.localOffsetSeconds = localOffsetSeconds
        self.offsetDeltaSeconds = offsetDeltaSeconds
        self.peerHour24 = peerHour24
        self.peerMinute = peerMinute
        self.isQuietHours = isQuietHours
        self.formattedClock = formattedClock
        self.localeIdentifier = localeIdentifier
    }

    /// Formats a calm localized whisper label across all 14 supported locales
    /// (matching Android `peer_local_time_for_name` byte-for-byte).
    public func whisperLabel(peerName: String, locale: Locale? = nil) -> String {
        Self.formatWhisperLabel(
            formattedClock: formattedClock,
            peerName: peerName,
            localeIdentifier: locale?.identifier ?? localeIdentifier
        )
    }

    public static func formatWhisperLabel(
        formattedClock: String,
        peerName: String,
        localeIdentifier: String
    ) -> String {
        let trimmed = peerName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return formattedClock }
        switch AmbientChromeLocale.canonicalCode(localeIdentifier) {
        case "ar":
            return "\(formattedClock) لـ \(trimmed)"
        case "de":
            return "\(formattedClock) für \(trimmed)"
        case "es", "pt":
            return "\(formattedClock) para \(trimmed)"
        case "fr":
            return "\(formattedClock) pour \(trimmed)"
        case "it":
            return "\(formattedClock) per \(trimmed)"
        case "ja", "zh":
            return "\(formattedClock)（\(trimmed)）"
        case "ko":
            return "\(formattedClock) (\(trimmed))"
        case "sw":
            return "\(formattedClock) kwa \(trimmed)"
        default:
            return "\(formattedClock) for \(trimmed)"
        }
    }

    /// Compact signed hour offset relative to local time, e.g. `"+14h"`, `"-5h"`, `"+5.5h"`.
    public var relativeOffsetLabel: String {
        let signedSeconds = peerOffsetSeconds - localOffsetSeconds
        let sign = signedSeconds >= 0 ? "+" : "-"
        let absMinutes = abs(signedSeconds) / 60
        let hours = absMinutes / 60
        let remainderMinutes = absMinutes % 60
        if remainderMinutes == 0 {
            return "\(sign)\(hours)h"
        }
        if remainderMinutes == 30 {
            return "\(sign)\(hours).5h"
        }
        return String(format: "%@%dh %02dm", sign, hours, remainderMinutes)
    }
}

/// Pure policy evaluating cross-timezone delta (`>= 2h`) and quiet hours (`22:00-07:00`).
public enum PeerLocalTimePolicy: Sendable {
    public static let minimumOffsetDeltaSeconds = 7200
    public static let quietHoursStartHour = 22
    public static let quietHoursEndHour = 7

    public static func isQuietHour(_ hour24: Int) -> Bool {
        hour24 >= quietHoursStartHour || hour24 < quietHoursEndHour
    }

    public static func evaluate(
        peerTimeZoneID: String?,
        localTimeZone: TimeZone = .current,
        now: Date = Date(),
        locale: Locale = .current
    ) -> PeerLocalTimeSnapshot? {
        guard let normalized = PeerTimezoneHint.normalizeTimezoneID(peerTimeZoneID),
            let peerTZ = TimeZone(identifier: normalized)
        else { return nil }

        let peerOffset = peerTZ.secondsFromGMT(for: now)
        let localOffset = localTimeZone.secondsFromGMT(for: now)
        let delta = abs(peerOffset - localOffset)
        guard delta >= minimumOffsetDeltaSeconds else { return nil }

        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = peerTZ
        let components = calendar.dateComponents([.hour, .minute], from: now)
        let hour = components.hour ?? 0
        let minute = components.minute ?? 0

        let formatter = DateFormatter()
        formatter.calendar = calendar
        formatter.timeZone = peerTZ
        formatter.locale = locale
        formatter.dateStyle = .none
        formatter.timeStyle = .short
        let clock = formatter.string(from: now)

        return PeerLocalTimeSnapshot(
            peerTimeZoneID: normalized,
            peerOffsetSeconds: peerOffset,
            localOffsetSeconds: localOffset,
            offsetDeltaSeconds: delta,
            peerHour24: hour,
            peerMinute: minute,
            isQuietHours: isQuietHour(hour),
            formattedClock: clock,
            localeIdentifier: locale.identifier
        )
    }
}
