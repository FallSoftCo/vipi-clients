import Foundation

/// Exact UTF-16 word span produced by `PronunciationTextNormalizer.tokenize(_:language:)`.
/// `startUTF16` is inclusive and `endUTF16` is exclusive, matching JVM/Swift UTF-16 code units.
public struct PronunciationWordSpan: Sendable, Equatable, Hashable {
    public let token: String
    public let startUTF16: Int
    public let endUTF16: Int
    public let canonicalKey: String
    public let punctuationAfter: String
    public let pauseNormalMs: Int
    public let pauseSlowMs: Int

    public var utf16Range: Range<Int> { startUTF16..<endUTF16 }

    public init(
        token: String,
        startUTF16: Int,
        endUTF16: Int,
        canonicalKey: String,
        punctuationAfter: String,
        pauseNormalMs: Int,
        pauseSlowMs: Int
    ) {
        self.token = token
        self.startUTF16 = startUTF16
        self.endUTF16 = endUTF16
        self.canonicalKey = canonicalKey
        self.punctuationAfter = punctuationAfter
        self.pauseNormalMs = pauseNormalMs
        self.pauseSlowMs = pauseSlowMs
    }
}

/// Deterministic cross-platform text normalizer, candidate generator, and word tokenizer shared
/// identically between Swift (`VipiCore`) and Kotlin (`:core`).
public enum PronunciationTextNormalizer: Sendable {
    public static let standardGapNormalMs = 65
    public static let standardGapSlowMs = 180
    public static let clausePauseNormalMs = 140
    public static let clausePauseSlowMs = 240
    public static let sentencePauseNormalMs = 260
    public static let sentencePauseSlowMs = 380

    private static let latinAccentLanguages: Set<String> = ["es", "fr", "de", "it", "pt", "en"]
    private static let arabicSingleProclitics: [Unicode.Scalar] = [
        "\u{0648}", "\u{0628}", "\u{0644}", "\u{0641}", "\u{0643}"
    ]
    private static let swahiliSubjectPrefixes: [String] = ["ni", "tu", "wa", "u", "a", "m"]
    private static let swahiliTamMarkers: [String] = ["na", "li", "ta", "me"]

    private static let clausePunct: Set<Unicode.Scalar> = Set(",;:،؛、，：；".unicodeScalars)
    private static let sentenceEndPunct: Set<Unicode.Scalar> = Set(".?!؟。？！…".unicodeScalars)
    private static let openingPunct: Set<Unicode.Scalar> = Set("([{¿¡«“‘「『【".unicodeScalars)

    /// Extracts the canonical lowercase primary language subtag (e.g. `"es-MX"` -> `"es"`).
    public static func canonicalizeLanguage(_ language: String) -> String {
        let cleaned = language.trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .replacingOccurrences(of: "_", with: "-")
        guard !cleaned.isEmpty else { return "" }
        if let dash = cleaned.firstIndex(of: "-") {
            return String(cleaned[..<dash])
        }
        return cleaned
    }

    /// Returns the punctuation-sensitive inter-word pause duration in milliseconds.
    public static func pauseDurationMs(punctuationAfter: String, slow: Bool) -> Int {
        for scalar in punctuationAfter.unicodeScalars where sentenceEndPunct.contains(scalar) {
            return slow ? sentencePauseSlowMs : sentencePauseNormalMs
        }
        for scalar in punctuationAfter.unicodeScalars where clausePunct.contains(scalar) {
            return slow ? clausePauseSlowMs : clausePauseNormalMs
        }
        return slow ? standardGapSlowMs : standardGapNormalMs
    }

    /// Normalizes a single word or multi-word phrase into its canonical lookup key.
    public static func normalize(_ text: String, language: String) -> String {
        let spans = tokenize(text, language: language)
        var parts: [String] = []
        parts.reserveCapacity(spans.count)
        for span in spans where !span.canonicalKey.isEmpty {
            parts.append(span.canonicalKey)
        }
        return parts.joined(separator: " ")
    }

    /// Returns ordered, deduplicated canonical lookup candidates (exact canonical key first,
    /// followed by language-specific fallback candidates).
    public static func lookupCandidates(_ text: String, language: String) -> [String] {
        let baseLang = canonicalizeLanguage(language)
        let primary = normalize(text, language: baseLang)
        guard !primary.isEmpty else { return [] }

        var result: [String] = []
        result.reserveCapacity(4)
        func addUnique(_ candidate: String) {
            if !candidate.isEmpty && !result.contains(candidate) {
                result.append(candidate)
            }
        }

        addUnique(primary)
        if baseLang == "ar" {
            func addWithTaMarbuta(_ value: String) {
                addUnique(value)
                if value.contains("\u{0629}") {
                    addUnique(value.replacingOccurrences(of: "\u{0629}", with: "\u{0647}"))
                }
            }
            addWithTaMarbuta(primary)
            if !primary.contains(" ") {
                let scalars = Array(primary.unicodeScalars)
                if primary.hasPrefix("ال"), scalars.count >= 4 {
                    addWithTaMarbuta(String(String.UnicodeScalarView(scalars.dropFirst(2))))
                }
                if let first = scalars.first, scalars.count >= 4, arabicSingleProclitics.contains(first) {
                    let restScalars = Array(scalars.dropFirst(1))
                    let rest = String(String.UnicodeScalarView(restScalars))
                    addWithTaMarbuta(rest)
                    if rest.hasPrefix("ال"), restScalars.count >= 4 {
                        addWithTaMarbuta(String(String.UnicodeScalarView(restScalars.dropFirst(2))))
                    }
                }
            }
        } else if baseLang == "sw" {
            if !primary.contains(" "), primary.count >= 5 {
                for subject in swahiliSubjectPrefixes where primary.hasPrefix(subject) {
                    let afterSubject = String(primary.dropFirst(subject.count))
                    for tam in swahiliTamMarkers where afterSubject.hasPrefix(tam) {
                        let stem = String(afterSubject.dropFirst(tam.count))
                        if stem.count >= 2 {
                            addUnique(stem)
                            if !stem.hasPrefix("ku") && !stem.hasPrefix("kw") {
                                addUnique("ku" + stem)
                            }
                        }
                        break
                    }
                    break
                }
            }
        } else if latinAccentLanguages.contains(baseLang) {
            addUnique(stripLatinAccents(primary))
        }
        return result
    }

    /// Tokenizes `text` into exact UTF-16 word spans with canonical keys, trailing punctuation,
    /// and normal/slow pause durations.
    public static func tokenize(_ text: String, language: String) -> [PronunciationWordSpan] {
        let baseLang = canonicalizeLanguage(language)
        let scalars = Array(text.unicodeScalars)
        let n = scalars.count
        guard n > 0 else { return [] }

        var utf16Offsets = [Int](repeating: 0, count: n + 1)
        var acc = 0
        for idx in 0..<n {
            utf16Offsets[idx] = acc
            acc += scalars[idx].utf16.count
        }
        utf16Offsets[n] = acc

        var rawRanges: [(Int, Int)] = []
        var i = 0
        while i < n {
            if isWordStartScalar(scalars[i]) {
                let start = i
                i += 1
                while i < n {
                    if isWordContinuationScalar(scalars[i]) {
                        i += 1
                    } else if isInternalJoiner(scalars[i]), i + 1 < n, isWordStartScalar(scalars[i + 1]) {
                        i += 1
                    } else {
                        break
                    }
                }
                rawRanges.append((start, i))
            } else {
                i += 1
            }
        }

        guard !rawRanges.isEmpty else { return [] }

        var spans: [PronunciationWordSpan] = []
        spans.reserveCapacity(rawRanges.count)
        for idx in 0..<rawRanges.count {
            let (start, end) = rawRanges[idx]
            let nextStart = (idx + 1 < rawRanges.count) ? rawRanges[idx + 1].0 : n
            var punctScalars = String.UnicodeScalarView()
            for g in end..<nextStart {
                let s = scalars[g]
                if !isWhitespaceScalar(s) && !isWordContinuationScalar(s) && !isVariationSelector(s)
                    && !openingPunct.contains(s)
                {
                    punctScalars.append(s)
                }
            }
            let token = String(String.UnicodeScalarView(scalars[start..<end]))
            let canonical = normalizeSingleToken(token, baseLang: baseLang)
            let punctAfter = String(punctScalars)
            spans.append(
                PronunciationWordSpan(
                    token: token,
                    startUTF16: utf16Offsets[start],
                    endUTF16: utf16Offsets[end],
                    canonicalKey: canonical,
                    punctuationAfter: punctAfter,
                    pauseNormalMs: pauseDurationMs(punctuationAfter: punctAfter, slow: false),
                    pauseSlowMs: pauseDurationMs(punctuationAfter: punctAfter, slow: true)
                )
            )
        }
        return spans
    }

    private static func normalizeSingleToken(_ token: String, baseLang: String) -> String {
        let nfkc = token.precomposedStringWithCompatibilityMapping
        let lowered = nfkc.lowercased()
        var out = String.UnicodeScalarView()
        for scalar in lowered.unicodeScalars {
            if isApostrophe(scalar) {
                out.append("'")
            } else if scalar == "-" || isWordContinuationScalar(scalar) {
                out.append(scalar)
            }
        }
        let trimmed = trimJoiners(String(out))
        return baseLang == "ar" ? normalizeArabicCore(trimmed) : trimmed
    }

    private static func trimJoiners(_ text: String) -> String {
        let scalars = Array(text.unicodeScalars)
        var start = 0
        var end = scalars.count
        while start < end && (scalars[start] == "'" || scalars[start] == "-") {
            start += 1
        }
        while end > start && (scalars[end - 1] == "'" || scalars[end - 1] == "-") {
            end -= 1
        }
        return String(String.UnicodeScalarView(scalars[start..<end]))
    }

    private static func normalizeArabicCore(_ text: String) -> String {
        var out = String.UnicodeScalarView()
        for scalar in text.unicodeScalars {
            let v = scalar.value
            if (0x064B...0x065F).contains(v) || v == 0x0670 || v == 0x0640 {
                continue
            }
            switch v {
            case 0x0623, 0x0625, 0x0622, 0x0671:
                out.append("\u{0627}")
            default:
                out.append(scalar)
            }
        }
        return String(out)
    }

    private static func stripLatinAccents(_ text: String) -> String {
        let nfd = text.decomposedStringWithCanonicalMapping
        var out = String.UnicodeScalarView()
        for scalar in nfd.unicodeScalars where !(0x0300...0x036F).contains(scalar.value) {
            out.append(scalar)
        }
        return String(out).precomposedStringWithCanonicalMapping
    }

    private static func isVariationSelector(_ scalar: Unicode.Scalar) -> Bool {
        let v = scalar.value
        return (0xFE00...0xFE0F).contains(v) || (0xE0100...0xE01EF).contains(v)
    }

    private static func isWordStartScalar(_ scalar: Unicode.Scalar) -> Bool {
        switch scalar.properties.generalCategory {
        case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter,
            .decimalNumber:
            return true
        default:
            return false
        }
    }

    private static func isWordContinuationScalar(_ scalar: Unicode.Scalar) -> Bool {
        if isVariationSelector(scalar) { return false }
        if isWordStartScalar(scalar) { return true }
        switch scalar.properties.generalCategory {
        case .nonspacingMark, .spacingMark:
            return true
        default:
            return false
        }
    }

    private static func isWhitespaceScalar(_ scalar: Unicode.Scalar) -> Bool {
        let v = scalar.value
        if v == 0x20 || v == 0x09 || v == 0x0A || v == 0x0D || v == 0x0B || v == 0x0C {
            return true
        }
        switch scalar.properties.generalCategory {
        case .spaceSeparator, .lineSeparator, .paragraphSeparator:
            return true
        default:
            return false
        }
    }

    private static func isApostrophe(_ scalar: Unicode.Scalar) -> Bool {
        scalar.value == 0x27 || scalar.value == 0x2019 || scalar.value == 0x02BC
    }

    private static func isInternalJoiner(_ scalar: Unicode.Scalar) -> Bool {
        isApostrophe(scalar) || scalar.value == 0x2D
    }
}
