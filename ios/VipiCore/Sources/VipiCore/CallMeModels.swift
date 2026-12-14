import Foundation

public enum CallMeAction: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case request = "request"
    case ack = "ack"
    case cancel = "cancel"
    case resolved = "resolved"
}

public enum CallMeUrgency: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case casual = "casual"
    case soon = "soon"
    case urgent = "urgent"

    public var sendsSilently: Bool {
        self == .casual
    }

    public var title: String {
        switch self {
        case .casual: return "Casual"
        case .soon: return "Soon"
        case .urgent: return "Urgent"
        }
    }

    public var subtitle: String {
        switch self {
        case .casual: return "Quiet — no sound or buzz"
        case .soon: return "Standard alert"
        case .urgent: return "Priority callback ping"
        }
    }
}

public enum CallMeWindow: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case whenFree = "when_free"
    case afterDelay = "after_delay"
    case availableFor = "available_for"
}

public enum CallMeTimingPreset: String, Equatable, Hashable, CaseIterable, Identifiable, Sendable {
    case whenFree
    case in20Min
    case after1Hr
    case freeFor30m

    public var id: String { rawValue }

    public var title: String {
        switch self {
        case .whenFree: return "When free"
        case .in20Min: return "In 20 min"
        case .after1Hr: return "After 1 hr"
        case .freeFor30m: return "Free for 30m"
        }
    }

    public var window: CallMeWindow {
        switch self {
        case .whenFree: return .whenFree
        case .in20Min, .after1Hr: return .afterDelay
        case .freeFor30m: return .availableFor
        }
    }

    public var delayMin: Int {
        switch self {
        case .whenFree: return 0
        case .in20Min: return 20
        case .after1Hr: return 60
        case .freeFor30m: return 30
        }
    }

    public var ttlMs: Int64 {
        switch self {
        case .whenFree: return 12 * 60 * 60 * 1000
        case .in20Min: return (6 * 60 + 20) * 60 * 1000
        case .after1Hr: return (6 * 60 + 60) * 60 * 1000
        case .freeFor30m: return 30 * 60 * 1000
        }
    }
}

/// Wire payload carried under `"call_me"` inside 1:1 `ChatPayload` (exact Android parity).
public struct CallMePayload: Codable, Equatable, Hashable, Sendable {
    public static let currentVersion = 1
    public static let maxTopicLength = 80
    public static let maxDelayMinutes = 1440
    public static let urgentCooldownMs: Int64 = 30 * 60 * 1000
    public static let defaultSnoozeMinutes = 30

    public let version: Int
    public let id: String
    public let action: CallMeAction
    public let urgency: CallMeUrgency
    public let window: CallMeWindow
    public let delayMin: Int?
    public let expiresAtMs: Int64
    public let topic: String?

    public init(
        version: Int = CallMePayload.currentVersion,
        id: String,
        action: CallMeAction,
        urgency: CallMeUrgency,
        window: CallMeWindow,
        delayMin: Int? = nil,
        expiresAtMs: Int64,
        topic: String? = nil
    ) {
        self.version = version
        self.id = id.lowercased()
        self.action = action
        self.urgency = urgency
        self.window = window
        self.delayMin = delayMin ?? 0
        self.expiresAtMs = expiresAtMs
        self.topic = Self.sanitizeTopic(topic)
    }

    private enum CodingKeys: String, CodingKey {
        case version
        case id
        case action
        case urgency
        case window
        case delayMin = "delay_min"
        case expiresAtMs = "expires_at_ms"
        case topic
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = try c.decode(Int.self, forKey: .version)
        id = try c.decode(String.self, forKey: .id).lowercased()
        action = try c.decode(CallMeAction.self, forKey: .action)
        urgency = try c.decode(CallMeUrgency.self, forKey: .urgency)
        window = try c.decode(CallMeWindow.self, forKey: .window)
        delayMin = try c.decodeIfPresent(Int.self, forKey: .delayMin) ?? 0
        expiresAtMs = try c.decode(Int64.self, forKey: .expiresAtMs)
        topic = Self.sanitizeTopic(try c.decodeIfPresent(String.self, forKey: .topic))
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(version, forKey: .version)
        try c.encode(id, forKey: .id)
        try c.encode(action, forKey: .action)
        try c.encode(urgency, forKey: .urgency)
        try c.encode(window, forKey: .window)
        try c.encode(delayMin ?? 0, forKey: .delayMin)
        try c.encode(expiresAtMs, forKey: .expiresAtMs)
        try c.encodeIfPresent(topic, forKey: .topic)
    }

    public static func makeRequest(
        id: UUID = UUID(),
        urgency: CallMeUrgency,
        preset: CallMeTimingPreset,
        topic: String?,
        nowMs: Int64
    ) -> CallMePayload {
        CallMePayload(
            version: currentVersion,
            id: id.uuidString.lowercased(),
            action: .request,
            urgency: urgency,
            window: preset.window,
            delayMin: preset.delayMin,
            expiresAtMs: max(1, nowMs + preset.ttlMs),
            topic: sanitizeTopic(topic)
        )
    }

    public func makeFollowUp(action: CallMeAction) -> CallMePayload {
        CallMePayload(
            version: Self.currentVersion,
            id: id,
            action: action,
            urgency: urgency,
            window: window,
            delayMin: delayMin,
            expiresAtMs: expiresAtMs,
            topic: topic
        )
    }

    public static func sanitizeTopic(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let normalizedNewlines =
            raw
            .replacingOccurrences(of: "\r\n", with: " ")
            .replacingOccurrences(of: "\n", with: " ")
            .replacingOccurrences(of: "\r", with: " ")
        let stripped = String(
            normalizedNewlines.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) }
        )
        let trimmed = stripped.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        return String(trimmed.prefix(maxTopicLength))
    }

    public func validated() -> CallMePayload? {
        guard version == Self.currentVersion,
            let uuid = UUID(uuidString: id),
            expiresAtMs > 0
        else { return nil }
        if let delayMin, !(0...Self.maxDelayMinutes).contains(delayMin) {
            return nil
        }
        return CallMePayload(
            version: version,
            id: uuid.uuidString.lowercased(),
            action: action,
            urgency: urgency,
            window: window,
            delayMin: delayMin,
            expiresAtMs: expiresAtMs,
            topic: Self.sanitizeTopic(topic)
        )
    }

    /// True when the transport envelope should set `silent: true` (Casual requests & all state updates).
    public var shouldSendSilently: Bool {
        switch action {
        case .request:
            return urgency.sendsSilently
        case .ack, .cancel, .resolved:
            return true
        }
    }

    /// Clean human-readable plain-text fallback for older builds without `409` lockouts.
    public func fallbackText() -> String {
        switch action {
        case .request:
            let timing = windowSummary
            let prefix = urgency == .urgent ? "📞 Call me (Urgent) · \(timing)" : "📞 Call me · \(timing)"
            if let topic, !topic.isEmpty {
                return "\(prefix) — \(topic)"
            }
            return prefix
        case .ack:
            return "📞 Can’t call today"
        case .cancel:
            return "📞 Never mind, callback sorted"
        case .resolved:
            return "📞 Callback resolved"
        }
    }

    public var windowSummary: String {
        switch window {
        case .whenFree:
            return "When free"
        case .afterDelay:
            if let delayMin, delayMin >= 60 {
                let hours = delayMin / 60
                return hours == 1 ? "After 1 hr" : "After \(hours) hr"
            }
            if let delayMin, delayMin > 0 {
                return "In \(delayMin) min"
            }
            return "Later"
        case .availableFor:
            if let delayMin, delayMin > 0 {
                return "Free for \(delayMin)m"
            }
            return "Free now"
        }
    }

    public func isExpired(at nowMs: Int64) -> Bool {
        nowMs >= expiresAtMs
    }
}

/// Fault-tolerant wire wrapper so malformed or future `call_me` JSON never drops valid messages.
public struct EncodedCallMePayload: Codable, Equatable, Sendable {
    public let value: CallMePayload?

    public init(_ payload: CallMePayload) {
        self.value = payload
    }

    public init(from decoder: Decoder) throws {
        self.value = try? CallMePayload(from: decoder)
    }

    public func encode(to encoder: Encoder) throws {
        try value?.encode(to: encoder)
    }
}

/// Persisted active `"Call Me"` record stored encrypted in `MessageVault` (`kind = "call-me-active"`).
public struct CallMeActiveRecord: Codable, Equatable, Hashable, Sendable {
    public let payload: CallMePayload
    public let peerID: String
    public let outgoing: Bool
    public let createdAtMs: Int64
    public var snoozedUntilMs: Int64?
    public var acknowledgedAtMs: Int64?
    public var resolvedAtMs: Int64?
    public var cancelledAtMs: Int64?

    public init(
        payload: CallMePayload,
        peerID: String,
        outgoing: Bool,
        createdAtMs: Int64,
        snoozedUntilMs: Int64? = nil,
        acknowledgedAtMs: Int64? = nil,
        resolvedAtMs: Int64? = nil,
        cancelledAtMs: Int64? = nil
    ) {
        self.payload = payload
        self.peerID = peerID.lowercased()
        self.outgoing = outgoing
        self.createdAtMs = createdAtMs
        self.snoozedUntilMs = snoozedUntilMs
        self.acknowledgedAtMs = acknowledgedAtMs
        self.resolvedAtMs = resolvedAtMs
        self.cancelledAtMs = cancelledAtMs
    }

    public func isTerminal(at nowMs: Int64) -> Bool {
        resolvedAtMs != nil || cancelledAtMs != nil || acknowledgedAtMs != nil || payload.isExpired(at: nowMs)
    }

    public func isSnoozed(at nowMs: Int64) -> Bool {
        guard let snoozedUntilMs else { return false }
        return nowMs < snoozedUntilMs
    }

    public func isActionable(at nowMs: Int64, includeSnoozed: Bool = false) -> Bool {
        guard !isTerminal(at: nowMs) else { return false }
        if !includeSnoozed && !outgoing && isSnoozed(at: nowMs) {
            return false
        }
        return true
    }

    /// Inbox row badge label (e.g., `"Wants a call · Soon"` or `"Asked for a call · Casual"`).
    public var inboxBadgeText: String {
        if outgoing {
            return "Asked for a call · \(payload.urgency.title)"
        }
        return "Wants a call · \(payload.urgency.title)"
    }

    public static func snoozeNotificationIdentifier(account: UUID, peerKey: String, pingID: String) -> String {
        "vipi-callme-snooze-\(account.uuidString.lowercased())-\(peerKey.lowercased())-\(pingID.lowercased())"
    }

    public static func snoozeAccountPrefix(account: UUID) -> String {
        "vipi-callme-snooze-\(account.uuidString.lowercased())-"
    }
}
