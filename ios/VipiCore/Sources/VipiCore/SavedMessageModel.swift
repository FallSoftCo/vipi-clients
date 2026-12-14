import Foundation

/// Encrypted-at-rest local bookmark record for a saved 1:1 or group message.
/// Stored privately on-device in `MessageVault` under `kind = "saved-message"`.
public struct SavedMessageRecord: Codable, Equatable, Hashable, Identifiable, Sendable {
    public static let currentVersion = 1

    public var id: String { "\(conversationKey)/\(messageID.uuidString.lowercased())" }

    public let version: Int
    public let conversationKey: String
    public let messageID: UUID
    public let messageTimestampMs: Int64
    public let savedAtMs: Int64
    public let outgoing: Bool
    public let senderID: UUID?
    public let excerpt: String
    public let attachmentKind: String?

    public init(
        version: Int = SavedMessageRecord.currentVersion,
        conversationKey: String,
        messageID: UUID,
        messageTimestampMs: Int64,
        savedAtMs: Int64,
        outgoing: Bool,
        senderID: UUID?,
        excerpt: String,
        attachmentKind: String? = nil
    ) {
        self.version = version
        self.conversationKey = conversationKey
        self.messageID = messageID
        self.messageTimestampMs = messageTimestampMs
        self.savedAtMs = savedAtMs
        self.outgoing = outgoing
        self.senderID = senderID
        self.excerpt = SavedMessageText.excerpt(from: excerpt, attachmentKind: attachmentKind)
        self.attachmentKind = attachmentKind
    }

    public static func storageKey(conversationKey: String, messageID: UUID) -> String {
        "\(conversationKey)/\(messageID.uuidString.lowercased())"
    }
}

/// Local reminder metadata stored privately inside `MessageVault` so reminders can be
/// cancelled cleanly on conversation delete, group leave, or account erasure.
public struct MessageReminderRecord: Codable, Equatable, Hashable, Identifiable, Sendable {
    public var id: String { notificationIdentifier }

    public let notificationIdentifier: String
    public let conversationKey: String
    public let messageID: UUID
    public let messageTimestampMs: Int64
    public let fireAtMs: Int64

    public init(
        notificationIdentifier: String,
        conversationKey: String,
        messageID: UUID,
        messageTimestampMs: Int64,
        fireAtMs: Int64
    ) {
        self.notificationIdentifier = notificationIdentifier
        self.conversationKey = conversationKey
        self.messageID = messageID
        self.messageTimestampMs = messageTimestampMs
        self.fireAtMs = fireAtMs
    }

    public static func makeNotificationIdentifier(
        account: UUID,
        conversationKey: String,
        messageID: UUID
    ) -> String {
        "vipi.reminder.\(account.uuidString.lowercased()).\(conversationKey).\(messageID.uuidString.lowercased())"
    }

    public static func accountPrefix(for account: UUID) -> String {
        "vipi.reminder.\(account.uuidString.lowercased())."
    }
}

/// Preset options for strictly local "Remind me" notifications.
public enum MessageReminderPreset: String, CaseIterable, Codable, Equatable, Hashable, Identifiable, Sendable {
    case inOneHour
    case tonight8PM
    case tomorrow9AM

    public var id: String { rawValue }

    public var defaultTitle: String {
        switch self {
        case .inOneHour: "In 1 hour"
        case .tonight8PM: "Tonight · 8:00 PM"
        case .tomorrow9AM: "Tomorrow · 9:00 AM"
        }
    }

    /// Computes a strictly future fire date for the given preset.
    public func fireDate(from now: Date = Date(), calendar: Calendar = .current) -> Date {
        switch self {
        case .inOneHour:
            return now.addingTimeInterval(3600)
        case .tonight8PM:
            var components = calendar.dateComponents([.year, .month, .day], from: now)
            components.hour = 20
            components.minute = 0
            components.second = 0
            if let todayAt8 = calendar.date(from: components), todayAt8.timeIntervalSince(now) > 60 {
                return todayAt8
            }
            if let nextDay = calendar.date(byAdding: .day, value: 1, to: now) {
                var tomorrowComponents = calendar.dateComponents([.year, .month, .day], from: nextDay)
                tomorrowComponents.hour = 20
                tomorrowComponents.minute = 0
                tomorrowComponents.second = 0
                if let tomorrowAt8 = calendar.date(from: tomorrowComponents) {
                    return tomorrowAt8
                }
            }
            return now.addingTimeInterval(3600)
        case .tomorrow9AM:
            if let nextDay = calendar.date(byAdding: .day, value: 1, to: now) {
                var components = calendar.dateComponents([.year, .month, .day], from: nextDay)
                components.hour = 9
                components.minute = 0
                components.second = 0
                if let tomorrowAt9 = calendar.date(from: components) {
                    return tomorrowAt9
                }
            }
            return now.addingTimeInterval(24 * 3600)
        }
    }
}

/// Sanitizes and bounds bookmark excerpts without leaking control characters.
public enum SavedMessageText: Sendable {
    public static let maxExcerptChars = 160

    private static let voicePlaceholderTitles: Set<String> = [
        "Voice message", "Mensaje de voz", "Message vocal", "Sprachnachricht", "Messaggio vocale",
        "Mensagem de voz", "音声メッセージ", "ボイスメッセージ", "음성 메시지", "语音消息", "語音訊息",
        "رسالة صوتية", "Ujumbe wa sauti"
    ]

    public static func excerpt(
        from text: String,
        attachmentKind: String? = nil,
        maxChars: Int = maxExcerptChars
    ) -> String {
        let cleaned =
            text
            .unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) || $0 == "\n" || $0 == "\t" }
            .reduce(into: "") { $0.unicodeScalars.append($1) }
            .split(whereSeparator: { $0.isWhitespace })
            .joined(separator: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines)

        let isVoicePlaceholder = attachmentKind == "voice" && voicePlaceholderTitles.contains(cleaned)
        if cleaned.isEmpty || isVoicePlaceholder {
            switch attachmentKind {
            case "photo": return "Photo"
            case "video": return "Video"
            case "voice": return "Voice note"
            default: return "Saved message"
            }
        }
        guard cleaned.count > maxChars else { return cleaned }
        return String(cleaned.prefix(max(1, maxChars - 1))).trimmingCharacters(in: .whitespaces) + "…"
    }
}
