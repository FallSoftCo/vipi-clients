import Foundation

/// Learning immersion depth advertised inside E2EE peer learning context.
public enum LearningContextMode: String, Codable, Equatable, Hashable, Sendable {
    case shallow
    case deep
}

/// Self-issued language learning metadata piggybacked inside encrypted direct
/// (`ChatPayload`) and group (`GroupCleartext`) payloads.
public struct PeerLearningContext: Codable, Equatable, Hashable, Sendable {
    public static let currentVersion = 1

    public let version: Int
    public let revision: Int64
    public let practice: String?
    public let known: String?
    public let mode: LearningContextMode?
    public let allowGentleRecasts: Bool

    public var isShared: Bool { practice != nil }

    public init(
        version: Int = PeerLearningContext.currentVersion,
        revision: Int64,
        practice: String?,
        known: String? = nil,
        mode: LearningContextMode? = nil,
        allowGentleRecasts: Bool = false
    ) throws {
        guard version == Self.currentVersion, revision > 0 else {
            throw Failure.invalidContext
        }
        if let practice {
            guard let normalizedPractice = Self.normalizeLanguageCode(practice) else {
                throw Failure.invalidContext
            }
            let normalizedKnown = Self.normalizeLanguageCode(known).flatMap { $0 == normalizedPractice ? nil : $0 }
            self.version = version
            self.revision = revision
            self.practice = normalizedPractice
            self.known = normalizedKnown
            self.mode = mode
            self.allowGentleRecasts = allowGentleRecasts
        } else {
            self.version = version
            self.revision = revision
            self.practice = nil
            self.known = nil
            self.mode = nil
            self.allowGentleRecasts = false
        }
    }

    public static func cleared(revision: Int64) throws -> PeerLearningContext {
        try PeerLearningContext(
            version: currentVersion,
            revision: revision,
            practice: nil,
            known: nil,
            mode: nil,
            allowGentleRecasts: false
        )
    }

    public enum Failure: Error, Equatable, Sendable {
        case invalidContext
    }

    private enum CodingKeys: String, CodingKey {
        case version
        case revision
        case practice
        case known
        case mode
        case allowGentleRecasts = "allow_gentle_recasts"
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let decodedVersion = try container.decode(Int.self, forKey: .version)
        let decodedRevision = try container.decode(Int64.self, forKey: .revision)
        guard decodedVersion == Self.currentVersion, decodedRevision > 0 else {
            throw Failure.invalidContext
        }
        let decodedPractice: String?
        if container.contains(.practice) {
            if try container.decodeNil(forKey: .practice) {
                decodedPractice = nil
            } else {
                let raw = try container.decode(String.self, forKey: .practice)
                guard let normalized = Self.normalizeLanguageCode(raw) else {
                    throw Failure.invalidContext
                }
                decodedPractice = normalized
            }
        } else {
            decodedPractice = nil
        }
        guard let practiceCode = decodedPractice else {
            self.version = decodedVersion
            self.revision = decodedRevision
            self.practice = nil
            self.known = nil
            self.mode = nil
            self.allowGentleRecasts = false
            return
        }
        let rawKnown = try? container.decodeIfPresent(String.self, forKey: .known)
        let decodedKnown = Self.normalizeLanguageCode(rawKnown).flatMap { $0 == practiceCode ? nil : $0 }
        let rawMode = try? container.decodeIfPresent(String.self, forKey: .mode)
        let decodedMode = rawMode.flatMap(LearningContextMode.init(rawValue:))
        let decodedAllowRecasts = (try? container.decodeIfPresent(Bool.self, forKey: .allowGentleRecasts)) ?? false
        self.version = decodedVersion
        self.revision = decodedRevision
        self.practice = practiceCode
        self.known = decodedKnown
        self.mode = decodedMode
        self.allowGentleRecasts = decodedAllowRecasts
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(version, forKey: .version)
        try container.encode(revision, forKey: .revision)
        if let practice {
            try container.encode(practice, forKey: .practice)
        } else {
            try container.encodeNil(forKey: .practice)
        }
        if let known {
            try container.encode(known, forKey: .known)
        } else {
            try container.encodeNil(forKey: .known)
        }
        if let mode {
            try container.encode(mode.rawValue, forKey: .mode)
        } else {
            try container.encodeNil(forKey: .mode)
        }
        if practice != nil, allowGentleRecasts {
            try container.encode(true, forKey: .allowGentleRecasts)
        }
    }

    /// Validates against an optional allowed language catalog.
    /// Cleared tombstones (`practice == nil`) always validate so opt-outs clear cleanly.
    public func validated(allowedLanguageCodes: Set<String>?) -> PeerLearningContext? {
        guard version == Self.currentVersion, revision > 0 else { return nil }
        guard let practice else { return self }
        if let allowedLanguageCodes, !allowedLanguageCodes.contains(practice) {
            return nil
        }
        let validKnown: String?
        if let known, known != practice, allowedLanguageCodes?.contains(known) ?? true {
            validKnown = known
        } else {
            validKnown = nil
        }
        return try? PeerLearningContext(
            version: version,
            revision: revision,
            practice: practice,
            known: validKnown,
            mode: mode,
            allowGentleRecasts: allowGentleRecasts
        )
    }

    /// Stable local fingerprint distinguishing materially different outbound states.
    public var fingerprint: String {
        guard let practice else { return "0|||" }
        let base = "1|\(practice)|\(known ?? "")|\(mode?.rawValue ?? "")"
        return allowGentleRecasts ? "\(base)|recast=1" : base
    }

    public static func normalizeLanguageCode(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let trimmed =
            raw
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "_", with: "-")
            .lowercased()
        guard (2...16).contains(trimmed.count),
            trimmed.range(of: "^[a-z]{2,3}(-[a-z0-9]{2,8}){0,2}$", options: .regularExpression) != nil
        else {
            return nil
        }
        return trimmed
    }
}

/// Independent wire wrapper mirroring `EncodedProfileAvatar`: malformed or
/// future `learning_context` payloads never drop or fail an authenticated message.
public struct EncodedLearningContext: Codable, Equatable, Sendable {
    public let value: PeerLearningContext?

    public init(_ context: PeerLearningContext) {
        self.value = context
    }

    public init(from decoder: Decoder) throws {
        self.value = try? PeerLearningContext(from: decoder)
    }

    public func encode(to encoder: Encoder) throws {
        try value?.encode(to: encoder)
    }
}

/// Relationship between your conversation learning setup and a peer's shared context.
public enum LanguageBridgeRelation: Equatable, Sendable {
    /// Both people speak the other's practice language (`peer.practice == myKnown && peer.known == myPractice`).
    case tandem
    /// Both people are practicing the same target language (`peer.practice == myPractice`).
    case sharedTarget
    /// Different targets without a full tandem overlap.
    case oneWay
    /// Peer hasn't shared (or cleared their sharing, or runs an older client).
    case unshared
}

public enum LanguageBridgePolicy: Sendable {
    public static func relation(
        myKnown: String,
        myPractice: String,
        peer: PeerLearningContext?
    ) -> LanguageBridgeRelation {
        guard let peerPractice = peer?.practice else { return .unshared }
        if peerPractice == myKnown && peer?.known == myPractice {
            return .tandem
        }
        if peerPractice == myPractice {
            return .sharedTarget
        }
        return .oneWay
    }

    /// Returns a matchable target language when matching the peer is useful and valid
    /// (i.e. peer is learning a language different from both your current target and your known language).
    public static func suggestedMatchTarget(
        myKnown: String,
        myPractice: String,
        peer: PeerLearningContext?,
        allowedLanguageCodes: Set<String>? = nil
    ) -> String? {
        guard let peerPractice = peer?.practice,
            peerPractice != myPractice,
            peerPractice != myKnown,
            allowedLanguageCodes?.contains(peerPractice) ?? true
        else {
            return nil
        }
        return peerPractice
    }

    public static func shortCode(_ code: String) -> String {
        (code.split(separator: "-").first.map(String.init) ?? code).uppercased()
    }
}

/// Pure Day-1 retirement policy for the resting top-outer corner reaction cue.
public enum ReactionCornerHintPolicy: Sendable {
    public static let retirementOpenCount = 3

    public static func isRetired(openCount: Int) -> Bool {
        openCount >= retirementOpenCount
    }

    public static func shouldShowRestingCue(
        openCount: Int,
        isLatestReactionCapableWithoutReactions: Bool
    ) -> Bool {
        !isRetired(openCount: openCount) && isLatestReactionCapableWithoutReactions
    }
}
