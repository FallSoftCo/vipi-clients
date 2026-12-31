import Foundation
import UserNotifications

/// Signature CC0-1.0 default notification sound trio (USC Optical Sound Effects Archive / Craig Smith).
/// Used strictly when no custom per-contact notification sound is active; calls remain on their
/// existing system/CallKit ringtone.
enum VipiDefaultNotificationSound: String, CaseIterable, Sendable {
    case crisp = "vipi_ribbit_crisp.caf"
    case warm = "vipi_ribbit_warm.caf"
    case double = "vipi_ribbit_double.caf"

    /// Deterministic cross-platform FNV-1a 32-bit parity selector (matches Android
    /// `VipiDefaultNotificationSound.select`). Never uses Swift's per-process randomized `Hasher`.
    static func select(isReply: Bool, messageId: String?) -> String {
        if isReply { return Self.double.rawValue }
        guard let trimmed = messageId?.trimmingCharacters(in: .whitespacesAndNewlines),
            !trimmed.isEmpty
        else { return Self.crisp.rawValue }
        var hash: UInt32 = 0x811c_9dc5
        for byte in trimmed.lowercased().utf8 {
            hash ^= UInt32(byte)
            hash = hash &* 0x0100_0193
        }
        return (hash & 1) == 0 ? Self.crisp.rawValue : Self.warm.rawValue
    }

    /// Returns the bundled `.caf` filename for non-call push kinds, or `nil` for call alerts so
    /// incoming calls stay on their existing ringtone.
    static func select(for kind: VipiPushKind, isReply: Bool = false, messageId: String? = nil) -> String? {
        switch kind {
        case .dmMessage, .groupMessage:
            return select(isReply: isReply, messageId: messageId)
        case .groupInvite, .groupMembership, .messageRequest, .broadcastMoment:
            return Self.crisp.rawValue
        case .incomingCall, .missedCall, .callbackRequest:
            return nil
        }
    }

    static func notificationSound(isReply: Bool, messageId: String?) -> UNNotificationSound {
        UNNotificationSound(named: UNNotificationSoundName(rawValue: select(isReply: isReply, messageId: messageId)))
    }

    static func notificationSound(
        for kind: VipiPushKind, isReply: Bool = false, messageId: String? = nil
    ) -> UNNotificationSound {
        guard let fileName = select(for: kind, isReply: isReply, messageId: messageId) else {
            return .default
        }
        return UNNotificationSound(named: UNNotificationSoundName(rawValue: fileName))
    }

    static func applyIfNonCall(to content: UNMutableNotificationContent, for kind: VipiPushKind) {
        if let fileName = select(for: kind, isReply: false, messageId: nil) {
            content.sound = UNNotificationSound(named: UNNotificationSoundName(rawValue: fileName))
        }
    }
}

/// Canonical typed push taxonomy for zero-generic-notification routing on iOS.
/// Every backend push `kind` maps to a dedicated `UNNotificationCategory` and specific localized copy
/// — never `"You have a new message."`.
enum VipiPushKind: String, CaseIterable, Sendable {
    case dmMessage = "dm_message"
    case groupMessage = "group_message"
    case groupInvite = "group_invite"
    case groupMembership = "group_membership"
    case messageRequest = "message_request"
    case incomingCall = "incoming_call"
    case missedCall = "missed_call"
    case callbackRequest = "callback_request"
    case broadcastMoment = "broadcast_moment"

    static func parse(_ raw: String?) -> Self? {
        guard let clean = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !clean.isEmpty else {
            return nil
        }
        if clean == "inbox_changed" { return .dmMessage }
        return Self(rawValue: clean)
    }

    static func isHandledWireKind(_ raw: String?) -> Bool {
        guard let clean = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !clean.isEmpty else {
            return false
        }
        return Self(rawValue: clean) != nil
    }

    /// Resolves the typed push kind from a two-field push payload (`push_kind ?? kind`).
    /// Returns `nil` for bare `"inbox_changed"` (without `push_kind`) or unknown kinds,
    /// matching `VipiPushKind.parseFromPushData` on Android.
    static func parse(userInfo: [AnyHashable: Any]) -> Self? {
        let rawPushKind = (userInfo["push_kind"] as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let rawKind = (userInfo["kind"] as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let candidate =
            (rawPushKind?.isEmpty == false ? rawPushKind : nil)
            ?? (rawKind?.isEmpty == false ? rawKind : nil)
        guard let candidate, candidate != "inbox_changed" else { return nil }
        return Self(rawValue: candidate)
    }
}

enum NotificationTaxonomy {
    static let allCategoryIdentifiers: Set<String> = Set(VipiPushKind.allCases.map(\.rawValue))

    static func makeCategories(replyActionIdentifier: String) -> Set<UNNotificationCategory> {
        let replyAction = UNTextInputNotificationAction(
            identifier: replyActionIdentifier,
            title: String(localized: "Reply"),
            options: [.authenticationRequired],
            textInputButtonTitle: String(localized: "Send"),
            textInputPlaceholder: String(localized: "Type a reply…")
        )
        return Set(
            VipiPushKind.allCases.map { kind in
                let actions: [UNNotificationAction] =
                    (kind == .dmMessage || kind == .groupMessage) ? [replyAction] : []
                return UNNotificationCategory(
                    identifier: kind.rawValue,
                    actions: actions,
                    intentIdentifiers: [],
                    options: []
                )
            }
        )
    }

    static func fallbackBody(for kind: VipiPushKind) -> String {
        switch kind {
        case .dmMessage:
            return String(localized: "New direct message")
        case .groupMessage:
            return String(localized: "You have a new group message.")
        case .groupInvite:
            return String(localized: "You have a new group invitation.")
        case .groupMembership:
            return String(localized: "Your group membership changed.")
        case .messageRequest:
            return String(localized: "You have a new message request.")
        case .incomingCall:
            return String(localized: "Incoming call.")
        case .missedCall:
            return String(localized: "You missed a call.")
        case .callbackRequest:
            return String(localized: "Callback requested.")
        case .broadcastMoment:
            return String(localized: "New moment shared.")
        }
    }

    static func formatInviterLabel(displayName: String?, username: String?) -> String? {
        if let rawName = displayName {
            let clean = NotificationAccess.line(rawName, limit: 80)
            if !clean.isEmpty { return clean }
        }
        if let rawHandle = username {
            let stripped = NotificationAccess.line(rawHandle, limit: 80)
                .trimmingCharacters(in: CharacterSet(charactersIn: "@"))
            if !stripped.isEmpty { return "@\(stripped)" }
        }
        return nil
    }

    static func formatGroupInviteBody(inviterLabel: String?, groupTitle: String?) -> String {
        let cleanTitle = groupTitle.flatMap { raw -> String? in
            let line = NotificationAccess.line(raw, limit: 80)
            if line.isEmpty || line == "Group invitation" || line == "Encrypted group" {
                return nil
            }
            return line
        }
        let cleanInviter = inviterLabel.flatMap { raw -> String? in
            let line = NotificationAccess.line(raw, limit: 80)
            return line.isEmpty ? nil : line
        }
        switch (cleanInviter, cleanTitle) {
        case (let inviter?, let title?):
            return String(localized: "\(inviter) invited you to \(title)")
        case (nil, let title?):
            return String(localized: "You’re invited to join \(title).")
        default:
            return fallbackBody(for: .groupInvite)
        }
    }
}
