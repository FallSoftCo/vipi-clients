import Foundation

/// Pure diacritic- and case-insensitive matcher across original and cached translated text.
public enum BilingualSearchMatcher: Sendable {
    public enum MatchField: Sendable, Equatable {
        case original
        case translated
        case reading
    }

    public static func normalize(_ text: String) -> String {
        text.trimmingCharacters(in: .whitespacesAndNewlines)
            .folding(options: [.diacriticInsensitive, .caseInsensitive, .widthInsensitive], locale: .current)
            .precomposedStringWithCanonicalMapping
    }

    public static func tokens(in query: String) -> [String] {
        let folded = normalize(query)
        guard !folded.isEmpty else { return [] }
        return folded.split(whereSeparator: { $0.isWhitespace }).map(String.init)
    }

    private static func text(_ candidate: String?, containsAll tokens: [String], fullQuery: String) -> Bool {
        guard let candidate else { return false }
        let folded = normalize(candidate)
        guard !folded.isEmpty else { return false }
        if folded.contains(fullQuery) { return true }
        return tokens.allSatisfy { folded.contains($0) }
    }

    public static func matchedField(
        query: String,
        original: String?,
        translated: String?,
        reading: String? = nil
    ) -> MatchField? {
        let queryTokens = tokens(in: query)
        guard !queryTokens.isEmpty else { return .original }
        let fullQuery = normalize(query)
        if text(original, containsAll: queryTokens, fullQuery: fullQuery) { return .original }
        if text(translated, containsAll: queryTokens, fullQuery: fullQuery) { return .translated }
        if text(reading, containsAll: queryTokens, fullQuery: fullQuery) { return .reading }
        return nil
    }

    public static func matches(
        query: String,
        original: String?,
        translated: String?,
        reading: String? = nil
    ) -> Bool {
        matchedField(query: query, original: original, translated: translated, reading: reading) != nil
    }

    /// Matches when every query token appears in at least one candidate field (such as
    /// combining a contact display name and a translated preview line in inbox search).
    public static func matchesAcrossFields(query: String, fields: [String?]) -> Bool {
        let queryTokens = tokens(in: query)
        guard !queryTokens.isEmpty else { return true }
        let normalizedFields = fields.compactMap { field -> String? in
            guard let field else { return nil }
            let folded = normalize(field)
            return folded.isEmpty ? nil : folded
        }
        guard !normalizedFields.isEmpty else { return false }
        let fullQuery = normalize(query)
        if normalizedFields.contains(where: { $0.contains(fullQuery) }) { return true }
        return queryTokens.allSatisfy { token in
            normalizedFields.contains(where: { $0.contains(token) })
        }
    }
}
