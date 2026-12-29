import Foundation

/// Pure cross-platform policy, E2EE wire payload codec, and calm word-diff engine for
/// Wave 2 Opt-In Gentle Friend Recasts (`$0` server cost, strictly E2EE, zero `100/24h` quota cost).
///
/// Mirrored 1:1 in Kotlin (`co.fallsoft.vipi.immersion.GentleRecastCore`) and verified against
/// canonical golden vectors in `qa/protocol/gentle-recast-v1.json`.
public enum GentleRecastCore: Sendable {
    public static let currentVersion = 1
    public static let maxSuggestedBytes = 600
    public static let maxNoteChars = 140
    public static let consumesImmersionQuota = false

    public enum DiffKind: String, Codable, Equatable, Sendable {
        case equal
        case removed
        case suggested
    }

    public struct DiffSpan: Codable, Equatable, Sendable {
        public let kind: DiffKind
        public let text: String

        public init(kind: DiffKind, text: String) {
            self.kind = kind
            self.text = text
        }
    }

    public struct Payload: Codable, Equatable, Hashable, Sendable {
        public let version: Int
        public let targetMessageID: String
        public let suggestedText: String
        public let note: String?
        public let language: String?

        private enum CodingKeys: String, CodingKey {
            case version
            case targetMessageID = "target_message_id"
            case suggestedText = "suggested_text"
            case note
            case language
        }

        public init?(
            version: Int = GentleRecastCore.currentVersion,
            targetMessageID: String,
            suggestedText: String,
            note: String? = nil,
            language: String? = nil
        ) {
            guard version == GentleRecastCore.currentVersion else { return nil }
            guard let cleanID = GentleRecastCore.canonicalUUID(targetMessageID) else { return nil }
            let cleanSuggested = GentleRecastCore.sanitizeText(suggestedText)
            guard !cleanSuggested.isEmpty,
                cleanSuggested.utf8.count <= GentleRecastCore.maxSuggestedBytes
            else { return nil }
            let cleanNote = note.map(GentleRecastCore.sanitizeText).flatMap {
                $0.isEmpty ? nil : String($0.prefix(GentleRecastCore.maxNoteChars))
            }
            let cleanLang = PeerLearningContext.normalizeLanguageCode(language)
            self.version = version
            self.targetMessageID = cleanID
            self.suggestedText = cleanSuggested
            self.note = cleanNote
            self.language = cleanLang
        }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            let v = try c.decode(Int.self, forKey: .version)
            let rawID = try c.decode(String.self, forKey: .targetMessageID)
            let rawSuggested = try c.decode(String.self, forKey: .suggestedText)
            let rawNote = try c.decodeIfPresent(String.self, forKey: .note)
            let rawLang = try c.decodeIfPresent(String.self, forKey: .language)
            guard
                let valid = Payload(
                    version: v,
                    targetMessageID: rawID,
                    suggestedText: rawSuggested,
                    note: rawNote,
                    language: rawLang
                )
            else {
                throw DecodingError.dataCorrupted(
                    .init(codingPath: c.codingPath, debugDescription: "Invalid GentleRecastPayload")
                )
            }
            self = valid
        }
    }

    /// Strict E2EE trust + explicit peer opt-in gate for offering or displaying a gentle recast.
    public static func canOfferGentleRecast(
        isPeerTrustedLive: Bool,
        peerBlocked: Bool,
        peerIdentityChanged: Bool,
        isMessageRequest: Bool,
        peerAllowGentleRecasts: Bool,
        targetMessageOutgoing: Bool,
        originalText: String,
        suggestedText: String
    ) -> Bool {
        guard isPeerTrustedLive,
            !peerBlocked,
            !peerIdentityChanged,
            !isMessageRequest,
            peerAllowGentleRecasts,
            !targetMessageOutgoing
        else { return false }

        let orig = sanitizeText(originalText)
        let sugg = sanitizeText(suggestedText)
        guard !orig.isEmpty, !sugg.isEmpty,
            orig.utf8.count <= maxSuggestedBytes,
            sugg.utf8.count <= maxSuggestedBytes
        else { return false }

        return orig.precomposedStringWithCanonicalMapping.caseInsensitiveCompare(
            sugg.precomposedStringWithCanonicalMapping
        ) != .orderedSame
    }

    /// Deterministic LCS word-level diff producing calm `equal` / `removed` / `suggested` spans.
    public static func computeDiffSpans(original: String, suggested: String) -> [DiffSpan] {
        let a = splitTokens(original)
        let b = splitTokens(suggested)
        let n = a.count
        let m = b.count
        if n == 0 { return b.map { DiffSpan(kind: .suggested, text: $0) } }
        if m == 0 { return a.map { DiffSpan(kind: .removed, text: $0) } }

        var dp = Array(repeating: Array(repeating: 0, count: m + 1), count: n + 1)
        for i in stride(from: n - 1, through: 0, by: -1) {
            for j in stride(from: m - 1, through: 0, by: -1) {
                if a[i] == b[j] {
                    dp[i][j] = dp[i + 1][j + 1] + 1
                } else {
                    dp[i][j] = max(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        var spans: [DiffSpan] = []
        spans.reserveCapacity(n + m)
        var i = 0
        var j = 0
        while i < n && j < m {
            if a[i] == b[j] {
                spans.append(DiffSpan(kind: .equal, text: b[j]))
                i += 1
                j += 1
            } else if dp[i + 1][j] >= dp[i][j + 1] {
                spans.append(DiffSpan(kind: .removed, text: a[i]))
                i += 1
            } else {
                spans.append(DiffSpan(kind: .suggested, text: b[j]))
                j += 1
            }
        }
        while i < n {
            spans.append(DiffSpan(kind: .removed, text: a[i]))
            i += 1
        }
        while j < m {
            spans.append(DiffSpan(kind: .suggested, text: b[j]))
            j += 1
        }
        return spans
    }

    public static func canonicalUUID(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let parsed = UUID(uuidString: trimmed) else { return nil }
        return parsed.uuidString.lowercased()
    }

    public static func sanitizeText(_ raw: String) -> String {
        let filtered = raw.unicodeScalars.filter { scalar in
            scalar.value == 0x20 || scalar.value == 0x0A || scalar.value >= 0x20
        }
        return String(String.UnicodeScalarView(filtered))
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func splitTokens(_ text: String) -> [String] {
        sanitizeText(text)
            .split(whereSeparator: { $0.isWhitespace })
            .map(String.init)
    }
}
