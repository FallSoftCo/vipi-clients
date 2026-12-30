import Foundation

/// Availability state for the device's built-in local AI model backing `"My Phone"`.
public enum MyPhoneAiAvailability: String, Sendable, Equatable, CaseIterable {
    case available
    case downloadable
    case downloading
    case modelNotReady = "model_not_ready"
    case appleIntelligenceDisabled = "apple_intelligence_disabled"
    case unavailable

    public var showsInInbox: Bool {
        switch self {
        case .available, .downloadable, .downloading, .modelNotReady:
            return true
        case .appleIntelligenceDisabled, .unavailable:
            return false
        }
    }

    public var canSendMessage: Bool {
        self == .available
    }

    public var canStartDownload: Bool {
        self == .downloadable
    }

    public var inboxSubtitle: String {
        switch self {
        case .available:
            return "Stays on this phone"
        case .downloadable:
            return "Tap to set up on this phone"
        case .downloading:
            return "Preparing on this phone…"
        case .modelNotReady:
            return "Getting ready on this phone…"
        case .appleIntelligenceDisabled:
            return "Turn on Apple Intelligence in Settings"
        case .unavailable:
            return "Not supported on this phone"
        }
    }

    public var setupMessage: String {
        switch self {
        case .available:
            return "Replies are created right on this phone and never leave it."
        case .downloadable:
            return "Download the on-device model to chat completely offline."
        case .downloading:
            return "Setting up the on-device model. You can stay here or come back soon."
        case .modelNotReady:
            return "Your phone is still finishing its local model setup."
        case .appleIntelligenceDisabled:
            return "Turn on Apple Intelligence in Settings to chat with My Phone."
        case .unavailable:
            return "This phone doesn't have an on-device language model available."
        }
    }

    public static func fromWire(_ value: String?) -> MyPhoneAiAvailability {
        guard let value else { return .unavailable }
        return MyPhoneAiAvailability(rawValue: value) ?? .unavailable
    }
}

/// Author role of a persisted `"My Phone"` message.
public enum MyPhoneAiRole: String, Sendable, Codable, Equatable {
    case user
    case assistant
}

/// Supported local multimodal attachment kinds in `"My Phone"`.
public enum MyPhoneAiAttachmentKind: String, Sendable, Codable, Equatable, CaseIterable {
    case photo
    case voiceNote = "voice_note"
    case video
    case videoCircle = "video_circle"

    public var previewLabel: String {
        switch self {
        case .photo: return "Photo"
        case .voiceNote: return "Voice message"
        case .video: return "Video"
        case .videoCircle: return "Video circle"
        }
    }
}

/// Encrypted local attachment metadata associated with a `"My Phone"` message.
public struct MyPhoneAiAttachment: Sendable, Codable, Equatable {
    public let kind: MyPhoneAiAttachmentKind
    public let relativePath: String
    public let mimeType: String
    public let durationMs: Int64?
    public let extractedContext: String?

    public init(
        kind: MyPhoneAiAttachmentKind,
        relativePath: String,
        mimeType: String,
        durationMs: Int64? = nil,
        extractedContext: String? = nil
    ) {
        self.kind = kind
        self.relativePath = relativePath
        self.mimeType = mimeType
        self.durationMs = durationMs
        self.extractedContext = extractedContext
    }
}

/// Single local message stored inside the encrypted `"My Phone"` thread.
public struct MyPhoneAiMessage: Sendable, Codable, Equatable, Identifiable {
    public let id: String
    public let role: MyPhoneAiRole
    public let text: String
    public let timestampMs: Int64
    public let attachment: MyPhoneAiAttachment?

    public init(
        id: String,
        role: MyPhoneAiRole,
        text: String,
        timestampMs: Int64,
        attachment: MyPhoneAiAttachment? = nil
    ) {
        self.id = id
        self.role = role
        self.text = text
        self.timestampMs = timestampMs
        self.attachment = attachment
    }
}

/// Classified failure kinds returned by the local on-device model without leaking raw errors.
public enum MyPhoneAiFailureKind: String, Sendable, Equatable {
    case contextWindowExceeded
    case busyOrRateLimited
    case batteryQuota
    case backgroundBlocked
    case unsupportedLanguage
    case safetyRefusal
    case notReady
    case cancelled
    case unavailable
    case other

    public var userNotice: String? {
        switch self {
        case .cancelled:
            return nil
        case .contextWindowExceeded:
            return "That message was a bit too long for this phone. Try sending a shorter note."
        case .busyOrRateLimited:
            return "Your phone is busy right now. Try sending that again in a moment."
        case .batteryQuota:
            return "Your phone paused local replies to save battery. Try again in a bit."
        case .backgroundBlocked:
            return "Keep Vipi open while your phone finishes replying."
        case .unsupportedLanguage:
            return "This phone's local model doesn't support that language yet."
        case .safetyRefusal:
            return "This phone couldn't reply to that message. Try phrasing it another way."
        case .notReady:
            return "Your phone is still getting its local model ready."
        case .unavailable:
            return "This phone's local model isn't available right now."
        case .other:
            return "Your phone couldn't finish that reply. Try again."
        }
    }
}

/// Pure, deterministic prompt building, context-window trimming, and search matching policies.
public enum MyPhoneAiPromptPolicy {
    public static let defaultDisplayName = "My Phone"
    public static let maxContextTurns = 10
    public static let maxContextChars = 6_000
    public static let maxOutputTokens = 512
    public static let maxPersistedMessages = 200
    public static let schemaVersion = 1

    public static func buildSystemInstructions(
        knownLanguage: String,
        targetLanguage: String,
        immersionEnabled: Bool
    ) -> String {
        let known = normalizeLanguageCode(knownLanguage) ?? "en"
        let target = normalizeLanguageCode(targetLanguage) ?? known
        let practiceActive = immersionEnabled && target != known
        let languageClause: String
        if practiceActive {
            languageClause =
                "The user is practicing \(target) (their home language is \(known)). "
                + "Reply naturally in \(target) using clear, everyday phrasing. "
                + "If the user explicitly asks for help in \(known), answer briefly in \(known)."
        } else {
            languageClause = "Reply naturally in \(known) using clear, everyday phrasing."
        }
        return "You are My Phone, a private on-device conversation partner running entirely on the "
            + "user's device with no internet access. Be warm, concise, and helpful. "
            + "Never pretend to be a real human contact and never claim to browse the web. "
            + languageClause
    }

    public static func isSafeAttachmentRelativePath(_ path: String) -> Bool {
        guard !path.isEmpty, path.utf8.count <= 128 else { return false }
        if path == "." || path.hasPrefix(".") || path.contains("..") { return false }
        if path.contains("/") || path.contains("\\") || path.contains("\0") { return false }
        return path.unicodeScalars.allSatisfy { scalar in
            let v = scalar.value
            if v < 0x20 || v == 0x7F { return false }
            let isAlpha = (v >= 65 && v <= 90) || (v >= 97 && v <= 122)
            let isDigit = v >= 48 && v <= 57
            return isAlpha || isDigit || v == 46 || v == 95 || v == 45
        }
    }

    public static func formatMultimodalTurn(
        userText: String,
        attachment: MyPhoneAiAttachment?
    ) -> String {
        let cleanedText = userText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let attachment else { return cleanedText }
        let tag = attachmentTag(for: attachment)
        let context = attachment.extractedContext?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let header = context.isEmpty ? tag : "\(tag) \(context)"
        return cleanedText.isEmpty ? header : "\(header)\n\(cleanedText)"
    }

    private static func attachmentTag(for attachment: MyPhoneAiAttachment) -> String {
        let durationSuffix: String
        if let ms = attachment.durationMs, ms > 0 {
            let seconds = max(1, Int((Double(ms) / 1_000.0).rounded()))
            durationSuffix = ", \(seconds)s"
        } else {
            durationSuffix = ""
        }
        switch attachment.kind {
        case .photo:
            return "[Photo]"
        case .voiceNote:
            return "[Voice note\(durationSuffix)]"
        case .video:
            return "[Video\(durationSuffix)]"
        case .videoCircle:
            return "[Video circle\(durationSuffix)]"
        }
    }

    public static func selectContextTurns(
        history: [MyPhoneAiMessage],
        maxTurns: Int = maxContextTurns,
        maxChars: Int = maxContextChars
    ) -> [MyPhoneAiMessage] {
        guard !history.isEmpty, maxTurns > 0, maxChars > 0 else { return [] }
        let nonBlank = history.filter {
            !formatMultimodalTurn(userText: $0.text, attachment: $0.attachment).isEmpty
        }
        guard !nonBlank.isEmpty else { return [] }
        let bounded = nonBlank.count > maxTurns ? Array(nonBlank.suffix(maxTurns)) : nonBlank
        var selected: [MyPhoneAiMessage] = []
        var totalChars = 0
        for message in bounded.reversed() {
            let cost = formatMultimodalTurn(userText: message.text, attachment: message.attachment).utf16.count
            if !selected.isEmpty && totalChars + cost > maxChars {
                break
            }
            selected.append(message)
            totalChars += cost
        }
        return selected.reversed()
    }

    public static func trimOldestTurns(
        turns: [MyPhoneAiMessage],
        dropCount: Int = 2
    ) -> [MyPhoneAiMessage] {
        guard !turns.isEmpty, dropCount > 0 else { return turns }
        return turns.count <= dropCount ? [] : Array(turns.dropFirst(dropCount))
    }

    public static func formatConversationTranscript(
        priorTurns: [MyPhoneAiMessage],
        latestUserText: String
    ) -> String {
        formatConversationTranscript(
            priorTurns: priorTurns,
            latestUserText: latestUserText,
            latestAttachment: nil
        )
    }

    public static func formatConversationTranscript(
        priorTurns: [MyPhoneAiMessage],
        latestUserText: String,
        latestAttachment: MyPhoneAiAttachment?
    ) -> String {
        let cleanedLatest = formatMultimodalTurn(
            userText: latestUserText,
            attachment: latestAttachment
        )
        guard !priorTurns.isEmpty else { return cleanedLatest }
        var lines: [String] = []
        lines.reserveCapacity(priorTurns.count + 2)
        for turn in priorTurns {
            let roleLabel = turn.role == .user ? "User" : "Assistant"
            let content = formatMultimodalTurn(userText: turn.text, attachment: turn.attachment)
            lines.append("\(roleLabel): \(content)")
        }
        lines.append("User: \(cleanedLatest)")
        lines.append("Assistant:")
        return lines.joined(separator: "\n")
    }

    public static func matchesSearchQuery(query: String, messages: [MyPhoneAiMessage]) -> Bool {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !trimmed.isEmpty else { return true }
        let title = defaultDisplayName.lowercased()
        if title.contains(trimmed) { return true }
        let tokens = trimmed.split(whereSeparator: { $0.isWhitespace }).map(String.init)
        if !tokens.isEmpty && tokens.allSatisfy({ title.contains($0) }) { return true }
        return messages.contains { message in
            let context = message.attachment?.extractedContext ?? ""
            let lower = "\(message.text) \(context)".lowercased()
            return tokens.allSatisfy { lower.contains($0) }
        }
    }

    public static func normalizeLanguageCode(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let cleaned =
            raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .replacingOccurrences(of: "_", with: "-")
        guard !cleaned.isEmpty, cleaned.count <= 16 else { return nil }
        let allowed = cleaned.unicodeScalars.allSatisfy { scalar in
            (scalar.value >= 97 && scalar.value <= 122)
                || (scalar.value >= 48 && scalar.value <= 57)
                || scalar.value == 45
        }
        return allowed ? cleaned : nil
    }
}

/// Persisted record for the encrypted `"My Phone"` conversation file.
public struct MyPhoneAiThreadRecord: Sendable, Codable, Equatable {
    public let version: Int
    public let messages: [MyPhoneAiMessage]
    public let practiceLanguageOverride: String?

    public init(
        version: Int = MyPhoneAiPromptPolicy.schemaVersion,
        messages: [MyPhoneAiMessage] = [],
        practiceLanguageOverride: String? = nil
    ) {
        self.version = version
        self.messages = messages
        self.practiceLanguageOverride = practiceLanguageOverride
    }
}

/// Deterministic JSON codec for `"My Phone"` thread persistence.
public enum MyPhoneAiCodec {
    public static func encode(_ record: MyPhoneAiThreadRecord) throws -> Data {
        let cappedMessages =
            record.messages.count > MyPhoneAiPromptPolicy.maxPersistedMessages
            ? Array(record.messages.suffix(MyPhoneAiPromptPolicy.maxPersistedMessages))
            : record.messages
        let normalized = MyPhoneAiThreadRecord(
            version: MyPhoneAiPromptPolicy.schemaVersion,
            messages: cappedMessages,
            practiceLanguageOverride: MyPhoneAiPromptPolicy.normalizeLanguageCode(
                record.practiceLanguageOverride
            )
        )
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        return try encoder.encode(normalized)
    }

    public static func decode(_ data: Data) -> MyPhoneAiThreadRecord? {
        guard let decoded = try? JSONDecoder().decode(MyPhoneAiThreadRecord.self, from: data) else {
            return nil
        }
        guard decoded.version == MyPhoneAiPromptPolicy.schemaVersion else {
            return nil
        }
        for message in decoded.messages {
            guard !message.id.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                return nil
            }
            if let attachment = message.attachment,
                !MyPhoneAiPromptPolicy.isSafeAttachmentRelativePath(attachment.relativePath)
            {
                return nil
            }
        }
        let capped =
            decoded.messages.count > MyPhoneAiPromptPolicy.maxPersistedMessages
            ? Array(decoded.messages.suffix(MyPhoneAiPromptPolicy.maxPersistedMessages))
            : decoded.messages
        return MyPhoneAiThreadRecord(
            version: decoded.version,
            messages: capped,
            practiceLanguageOverride: MyPhoneAiPromptPolicy.normalizeLanguageCode(
                decoded.practiceLanguageOverride
            )
        )
    }
}

/// Bespoke platform companion character rendered for `"My Phone"` on Android and iOS.
public struct MyPhoneAiPlatformCharacter: Sendable, Codable, Equatable {
    public let speciesId: String
    public let parts: [String: String]

    public init(speciesId: String, parts: [String: String]) {
        self.speciesId = speciesId
        self.parts = parts
    }

    public static let android = MyPhoneAiPlatformCharacter(
        speciesId: "tree_frog",
        parts: [
            "glasses": "glasses_round",
            "outfit_base": "hoodie_cozy",
            "outfit_outer": "crossbody_messenger",
            "bottoms": "jeans_cuffed",
            "shoes": "chunky_sneakers",
            "prop_hand": "open_book"
        ]
    )

    public static let ios = MyPhoneAiPlatformCharacter(
        speciesId: "snow_leopard",
        parts: [
            "glasses": "glasses_round",
            "outfit_base": "cozy_cardigan",
            "outfit_outer": "turtleneck_blazer",
            "bottoms": "wide_trousers",
            "shoes": "sneakers_canvas",
            "prop_hand": "open_book"
        ]
    )

    public func toMirrorIdentityDescriptor(
        revision: Int64 = 1,
        mode: MirrorIdentityMode = .avatar
    ) -> MirrorIdentityDescriptor {
        MirrorIdentityDescriptor(
            revision: revision,
            mode: mode,
            speciesId: speciesId,
            parts: parts
        )
    }

    public static func forPlatform(_ platform: String) -> MyPhoneAiPlatformCharacter? {
        switch platform.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "android":
            return .android
        case "ios":
            return .ios
        default:
            return nil
        }
    }
}

public typealias MyPhoneAiCharacterProfile = MyPhoneAiPlatformCharacter
