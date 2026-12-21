import Foundation
import CryptoKit
import NaturalLanguage
import VipiCore

/// Ownership: Deterministic per-message token selector for incremental immersion,
/// picking at most one new source word per message using `NLTokenizer` and SHA-256.
/// Threading: Pure, stateless value helpers safe to call from any actor; paired
/// with `IntroducedWords` for durable per-account familiarity tracking.
/// Security: Operates strictly on local text without network calls or invented
/// phrase dictionaries; identical message IDs yield stable selection across retries.
enum IncrementalWords {
    struct Token {
        let range: NSRange
        let text: String
        let key: String
        let preferred: Bool
    }
    static func normalized(_ word: String, language: String) -> String {
        word.precomposedStringWithCanonicalMapping.lowercased(with: Locale(identifier: language))
    }
    static func candidates(
        _ unknown: [Token],
        messageID: String,
        spacedBoosts: [String: Double] = [:]
    ) -> [Token] {
        var attempted = Set<String>()
        let distinct = unknown.filter { attempted.insert($0.key).inserted }
        // Preserve native content-word priority. The same immutable ID chooses
        // a stable start within each priority group, across reload and retry.
        func rotated<T>(_ values: [T]) -> [T] {
            guard !values.isEmpty else { return [] }
            let digest = SHA256.hash(data: Data(messageID.lowercased().utf8))
            let seed = digest.prefix(4).reduce(UInt32(0)) { ($0 << 8) | UInt32($1) }
            let offset = Int(seed % UInt32(values.count))
            return Array(values[offset...]) + Array(values[..<offset])
        }
        let baseOrder = rotated(distinct.filter(\.preferred)) + rotated(distinct.filter { !$0.preferred })
        guard !spacedBoosts.isEmpty else { return baseOrder }
        let ordered = SpacedExposureScorer.prioritizedIndices(
            for: baseOrder,
            key: \.key,
            isPreferred: \.preferred,
            spacedBoosts: spacedBoosts
        )
        return ordered.map { baseOrder[$0] }
    }
    static func tokens(_ text: String, language: String) -> [Token] {
        let whole = NSRange(text.startIndex..<text.endIndex, in: text)
        var protected: [NSRange] = []
        if let detector = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue) {
            protected += detector.matches(in: text, range: whole).map(\.range)
        }
        if let literals = try? NSRegularExpression(pattern: #"(?s)```.*?```|`[^`]*`|(?:[@#][\p{L}\p{N}_]+)|\S*\d\S*"#) {
            protected += literals.matches(in: text, range: whole).map(\.range)
        }
        let tokenizer = NLTokenizer(unit: .word)
        tokenizer.string = text
        tokenizer.setLanguage(NLLanguage(rawValue: language))
        let tagger = NLTagger(tagSchemes: [.lexicalClass, .nameType])
        tagger.string = text
        tagger.setLanguage(NLLanguage(rawValue: language), range: text.startIndex..<text.endIndex)
        var candidates: [(range: Range<String.Index>, ns: NSRange, word: String)] = []
        tokenizer.enumerateTokens(in: text.startIndex..<text.endIndex) { range, _ in
            let ns = NSRange(range, in: text), word = String(text[range])
            guard word.unicodeScalars.contains(where: CharacterSet.letters.contains),
                !protected.contains(where: { NSIntersectionRange($0, ns).length > 0 }),
                SourceOrthography.permitsReplacement(in: text, range: ns)
            else { return true }
            candidates.append((range: range, ns: ns, word: word))
            return true
        }
        var values: [Token] = []
        let filterProperNames = candidates.count > 1
        for item in candidates {
            if filterProperNames {
                let name = tagger.tag(at: item.range.lowerBound, unit: .word, scheme: .nameType).0
                if name == .personalName || name == .placeName || name == .organizationName { continue }
            }
            let kind = tagger.tag(at: item.range.lowerBound, unit: .word, scheme: .lexicalClass).0
            let isPreferred: Bool =
                if kind == .noun || kind == .verb || kind == .adjective || kind == .adverb {
                    true
                } else if kind == nil || kind == .other || kind == .otherWord {
                    !TranslationIntegrityGuard.isLowPriorityFunctionWord(item.word, language: language)
                } else {
                    false
                }
            values.append(
                Token(
                    range: item.ns, text: item.word, key: normalized(item.word, language: language),
                    preferred: isPreferred))
        }
        return values
    }
}

struct IntroducedWord: Codable, Equatable, Sendable {
    let source: String
    let target: String
    let key: String
    let translation: String
    let reading: String?
}

/// Individually indexed, encrypted records grow with actual vocabulary. Only
/// the small working cache is bounded; no product limit discards learned words.
@MainActor final class IntroducedWords {
    weak var vault: MessageVault?
    var shouldAbort: (@Sendable () -> Bool)?
    private var transient: [String: IntroducedWord] = [:]
    private func identity(source: String, target: String, key: String) -> String {
        let value = source + "\u{0}" + target + "\u{0}" + key
        return vault?.opaqueID(scope: "introduced-word-v1", value: value) ?? value
    }
    nonisolated static func storedWord(vault: MessageVault, source: String, target: String, key: String) throws
        -> IntroducedWord?
    {
        let id = vault.opaqueID(scope: "introduced-word-v1", value: [source, target, key].joined(separator: "\u{0}"))
        guard let bytes = try vault.get("introduced-word", id) else { return nil }
        let result = try JSONDecoder().decode(IntroducedWord.self, from: bytes)
        guard result.source == source, result.target == target, result.key == key else {
            throw MessageVault.Failure.invalidRecord
        }
        return result
    }
    func word(source: String, target: String, key: String) throws -> IntroducedWord? {
        guard let vault else { return transient[identity(source: source, target: target, key: key)] }
        if shouldAbort?() == true { throw CancellationError() }
        return try vault.readTransaction(shouldAbort: shouldAbort) {
            try Self.storedWord(vault: vault, source: source, target: target, key: key)
        }
    }
    /// Caller owns the vault transaction containing the immutable message plan.
    func commit(_ word: IntroducedWord) throws {
        let id = identity(source: word.source, target: word.target, key: word.key)
        if let vault { try vault.put("introduced-word", id, JSONEncoder().encode(word)) } else { transient[id] = word }
    }
    func close() {
        vault = nil
        shouldAbort = nil
        transient.removeAll()
    }
}
