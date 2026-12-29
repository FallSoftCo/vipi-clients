import Foundation

/// Pure cross-platform Wave 2 speech-intelligibility & active-recall core (`$0` cost, offline):
/// 1. OS ASR Intelligibility IPA-Diff (`compareAsrIntelligibility`).
/// 2. `ImmersionReaderView` Karaoke Read-Aloud real-time word-clearing cursor (`advanceKaraokeCursor`).
/// 3. `PhotoVisionOverlay` Blur-to-Recall evaluation (`evaluateRecallAttempt`).
///
/// Mirrored 1:1 in Kotlin (`co.fallsoft.vipi.pronunciation.IntelligibilityIpaDiffCore`) and pinned
/// to canonical golden vectors in `qa/protocol/intelligibility-ipa-diff-v1.json`.
public enum IntelligibilityIpaDiffCore: Sendable {
    public static let defaultLookaheadWindow = 3

    public enum ContrastKind: String, Codable, Equatable, Sendable {
        case substitution
        case deletion
        case insertion
    }

    public struct PhonemeContrast: Codable, Equatable, Sendable {
        public let kind: ContrastKind
        public let intendedPhone: String?
        public let heardPhone: String?

        public init(kind: ContrastKind, intendedPhone: String?, heardPhone: String?) {
            self.kind = kind
            self.intendedPhone = intendedPhone
            self.heardPhone = heardPhone
        }
    }

    public struct IntelligibilityDiffResult: Codable, Equatable, Sendable {
        public let isExactMatch: Bool
        public let intelligibilityScore: Double
        public let firstContrast: PhonemeContrast?

        public init(
            isExactMatch: Bool,
            intelligibilityScore: Double,
            firstContrast: PhonemeContrast?
        ) {
            self.isExactMatch = isExactMatch
            self.intelligibilityScore = intelligibilityScore
            self.firstContrast = firstContrast
        }
    }

    public struct KaraokeCursorUpdate: Codable, Equatable, Sendable {
        public let nextCursor: Int
        public let newlyClearedIndices: [Int]
        public let completedFraction: Double

        public init(nextCursor: Int, newlyClearedIndices: [Int], completedFraction: Double) {
            self.nextCursor = nextCursor
            self.newlyClearedIndices = newlyClearedIndices
            self.completedFraction = completedFraction
        }
    }

    public enum RecallOutcome: String, Codable, Equatable, Sendable {
        case exact
        case closeDiacritic = "close_diacritic"
        case retry
    }

    /// Compares on-device OS ASR transcript against intended text + IPA to surface a single
    /// actionable phoneme contrast without requiring any external LLM or cloud API.
    public static func compareAsrIntelligibility(
        intendedText: String,
        heardText: String,
        intendedIpa: String,
        heardIpa: String
    ) -> IntelligibilityDiffResult {
        let normIntended = normalizeText(intendedText, stripDiacritics: false)
        let normHeard = normalizeText(heardText, stripDiacritics: false)
        if !normIntended.isEmpty && normIntended == normHeard {
            return IntelligibilityDiffResult(isExactMatch: true, intelligibilityScore: 1.0, firstContrast: nil)
        }

        let a = tokenizeIpa(intendedIpa)
        let b = tokenizeIpa(heardIpa)
        if a.isEmpty && b.isEmpty {
            return IntelligibilityDiffResult(isExactMatch: false, intelligibilityScore: 0.0, firstContrast: nil)
        }

        let n = a.count
        let m = b.count
        var dp = Array(repeating: Array(repeating: 0, count: m + 1), count: n + 1)
        for i in 0...n { dp[i][0] = i }
        for j in 0...m { dp[0][j] = j }
        for i in 1...n {
            for j in 1...m {
                let cost = a[i - 1] == b[j - 1] ? 0 : 1
                dp[i][j] = min(
                    dp[i - 1][j - 1] + cost,
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1)
                )
            }
        }

        let edits = dp[n][m]
        if edits == 0 {
            return IntelligibilityDiffResult(isExactMatch: true, intelligibilityScore: 1.0, firstContrast: nil)
        }

        var ops: [PhonemeContrast] = []
        var i = n
        var j = m
        while i > 0 || j > 0 {
            if i > 0 && j > 0 && a[i - 1] == b[j - 1] && dp[i][j] == dp[i - 1][j - 1] {
                i -= 1
                j -= 1
            } else if i > 0 && j > 0 && dp[i][j] == dp[i - 1][j - 1] + 1 {
                ops.append(PhonemeContrast(kind: .substitution, intendedPhone: a[i - 1], heardPhone: b[j - 1]))
                i -= 1
                j -= 1
            } else if i > 0 && dp[i][j] == dp[i - 1][j] + 1 {
                ops.append(PhonemeContrast(kind: .deletion, intendedPhone: a[i - 1], heardPhone: nil))
                i -= 1
            } else {
                ops.append(PhonemeContrast(kind: .insertion, intendedPhone: nil, heardPhone: b[j - 1]))
                j -= 1
            }
        }

        let firstContrast = ops.reversed().first
        let denom = Double(max(1, max(n, m)))
        let score = max(0.0, 1.0 - Double(edits) / denom)
        return IntelligibilityDiffResult(
            isExactMatch: false,
            intelligibilityScore: score,
            firstContrast: firstContrast
        )
    }

    /// Advances the real-time Karaoke Read-Aloud cursor monotonically using streaming ASR tokens.
    public static func advanceKaraokeCursor(
        expectedWords: [String],
        spokenTranscript: String,
        currentCursor: Int,
        lookahead: Int = defaultLookaheadWindow
    ) -> KaraokeCursorUpdate {
        let total = expectedWords.count
        guard total > 0 else {
            return KaraokeCursorUpdate(nextCursor: 0, newlyClearedIndices: [], completedFraction: 0.0)
        }
        let start = max(0, min(total, currentCursor))
        let window = max(1, lookahead)
        let spokenTokens = splitNormalizedWords(spokenTranscript, stripDiacritics: true)
        guard !spokenTokens.isEmpty, start < total else {
            return KaraokeCursorUpdate(
                nextCursor: start,
                newlyClearedIndices: [],
                completedFraction: Double(start) / Double(total)
            )
        }

        let normalizedExpected = expectedWords.map { normalizeText($0, stripDiacritics: true) }
        var cursor = start
        for token in spokenTokens {
            if cursor >= total { break }
            let endSearch = min(total - 1, cursor + window)
            if let matchIndex = (cursor...endSearch).first(where: { normalizedExpected[$0] == token }) {
                cursor = matchIndex + 1
            }
        }

        let cleared = cursor > start ? Array(start..<cursor) : []
        return KaraokeCursorUpdate(
            nextCursor: cursor,
            newlyClearedIndices: cleared,
            completedFraction: Double(cursor) / Double(total)
        )
    }

    /// Evaluates a learner's Photo Vision Blur-to-Recall guess (`exact`, `close_diacritic`, or `retry`).
    public static func evaluateRecallAttempt(target: String, attempt: String) -> RecallOutcome {
        let normTarget = normalizeText(target, stripDiacritics: false)
        let normAttempt = normalizeText(attempt, stripDiacritics: false)
        guard !normTarget.isEmpty, !normAttempt.isEmpty else { return .retry }
        if normTarget == normAttempt { return .exact }

        let foldedTarget = normalizeText(target, stripDiacritics: true)
        let foldedAttempt = normalizeText(attempt, stripDiacritics: true)
        if !foldedTarget.isEmpty && foldedTarget == foldedAttempt { return .closeDiacritic }
        return .retry
    }

    /// Splits an IPA string into phonetic units (combining diacritics and IPA modifiers stay attached).
    public static func tokenizeIpa(_ raw: String) -> [String] {
        let wrappers: Set<Unicode.Scalar> = ["/", "[", "]", "ˈ", "ˌ", ".", " ", "\t", "\n", "|", "‖"]
        let modifiers: Set<Unicode.Scalar> = ["ː", "ˑ", "ʰ", "ʱ", "ʼ", "ʲ", "ʷ", "ˤ", "ˠ", "̚", "̃", "̯"]
        var units: [String] = []
        for scalar in raw.precomposedStringWithCanonicalMapping.unicodeScalars {
            if wrappers.contains(scalar) { continue }
            let isCombining =
                scalar.properties.generalCategory == .nonspacingMark
                || scalar.properties.generalCategory == .spacingMark
            if (isCombining || modifiers.contains(scalar)), !units.isEmpty {
                units[units.count - 1].unicodeScalars.append(scalar)
            } else {
                units.append(String(scalar))
            }
        }
        return units
    }

    private static func normalizeText(_ raw: String, stripDiacritics: Bool) -> String {
        let words = splitNormalizedWords(raw, stripDiacritics: stripDiacritics)
        return words.joined(separator: " ")
    }

    private static func splitNormalizedWords(_ raw: String, stripDiacritics: Bool) -> [String] {
        let source = stripDiacritics ? stripCombiningDiacritics(raw) : raw.precomposedStringWithCanonicalMapping
        var tokens: [String] = []
        var current = ""
        for scalar in source.lowercased().unicodeScalars {
            if CharacterSet.letters.contains(scalar) || CharacterSet.decimalDigits.contains(scalar) {
                current.unicodeScalars.append(scalar)
            } else if !current.isEmpty {
                tokens.append(current)
                current.removeAll(keepingCapacity: true)
            }
        }
        if !current.isEmpty { tokens.append(current) }
        return tokens
    }

    private static func stripCombiningDiacritics(_ raw: String) -> String {
        let decomposed = raw.decomposedStringWithCanonicalMapping
        let scalars = decomposed.unicodeScalars.filter {
            $0.properties.generalCategory != .nonspacingMark
        }
        return String(String.UnicodeScalarView(scalars)).precomposedStringWithCanonicalMapping
    }
}
