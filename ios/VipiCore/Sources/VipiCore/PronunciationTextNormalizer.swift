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

    /// Returns ordered, phonetically faithful canonical lookup candidates.
    ///
    /// Never performs meaning- or pronunciation-changing degradation (never strips Latin diacritics,
    /// Swahili verbal prefixes, or Arabic `"ال"` / proclitics). Only orthographically invariant
    /// normalization (NFKC/NFC, case folding, punctuation/variation-selector trimming, curly
    /// apostrophe/hyphen unification, and optional Arabic `tashkeel`/tatweel removal) is applied so
    /// Vipi never pronounces a different word (e.g. `"año"` never falls back to `"ano"`).
    public static func lookupCandidates(_ text: String, language: String) -> [String] {
        let baseLang = canonicalizeLanguage(language)
        let primary = normalize(text, language: baseLang)
        guard !primary.isEmpty else { return [] }
        return [primary]
    }

    /// Safe sequential fallback splitter for word-stitching when an exact compound/elided token
    /// misses the pack.
    ///
    /// Callers MUST always try the exact token first (e.g. `"l'eau"`, `"d'accord"`, `"c'est"`,
    /// `"rendez-vous"`). Only on exact miss may they fall back to these ordered spoken parts:
    /// - Hyphenated compounds (`"rendez-vous"` -> `["rendez", "vous"]`) across any language.
    /// - Explicit French/Italian/Catalan apostrophe elisions (`l'`, `d'`, `j'`, `n'`, `s'`, `t'`,
    ///   `c'`, `m'`, `qu'`) expanded into their ordered spoken clitic + stem (NEVER dropping the
    ///   prefix!).
    ///
    /// Returns `[]` if `token` is not a supported compound/elision (e.g. English `"don't"`,
    /// Swahili `"ng'ombe"`, French `"aujourd'hui"`).
    public static func splitCompoundFallback(_ token: String, language: String) -> [String] {
        let baseLang = canonicalizeLanguage(language)
        let canonical = normalize(token, language: baseLang)
        guard !canonical.isEmpty, !canonical.contains(" ") else { return [] }

        if canonical.contains("-") {
            let parts = canonical.split(separator: "-", omittingEmptySubsequences: true).map(String.init)
            return parts.count >= 2 ? parts : []
        }

        guard baseLang == "fr" || baseLang == "it" || baseLang == "ca" else { return [] }
        guard let aposIdx = canonical.firstIndex(of: "'") else { return [] }
        let afterApos = canonical.index(after: aposIdx)
        guard aposIdx > canonical.startIndex, afterApos < canonical.endIndex else { return [] }
        let rest = String(canonical[afterApos...])
        guard !rest.contains("'") else { return [] }

        let prefix = String(canonical[...aposIdx])
        let expanded: String?
        switch baseLang {
        case "fr":
            switch prefix {
            case "l'": expanded = "le"
            case "d'": expanded = "de"
            case "j'": expanded = "je"
            case "n'": expanded = "ne"
            case "s'": expanded = (rest == "il" || rest == "ils") ? "si" : "se"
            case "t'": expanded = "te"
            case "c'": expanded = "ce"
            case "m'": expanded = "me"
            case "qu'": expanded = "que"
            default: expanded = nil
            }
        case "it":
            switch prefix {
            case "l'": expanded = "la"
            case "d'": expanded = "di"
            case "c'": expanded = "ci"
            case "s'": expanded = "si"
            case "t'": expanded = "ti"
            case "m'": expanded = "mi"
            case "n'": expanded = "ne"
            default: expanded = nil
            }
        case "ca":
            switch prefix {
            case "l'": expanded = "el"
            case "d'": expanded = "de"
            case "m'": expanded = "me"
            case "t'": expanded = "te"
            case "s'": expanded = "se"
            case "n'": expanded = "ne"
            default: expanded = nil
            }
        default:
            expanded = nil
        }
        guard let expanded else { return [] }
        return [expanded, rest]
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
            } else if isHyphen(scalar) {
                out.append("-")
            } else if isWordContinuationScalar(scalar) {
                out.append(scalar)
            }
        }
        let trimmed = trimJoiners(String(out))
        let normalized = baseLang == "ar" ? normalizeArabicCore(trimmed) : trimmed
        return normalized.precomposedStringWithCanonicalMapping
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
            if (0x0610...0x061A).contains(v)
                || (0x064B...0x065F).contains(v)
                || (0x06D6...0x06ED).contains(v)
                || v == 0x0670
                || v == 0x0640
            {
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
        let v = scalar.value
        return v == 0x27 || v == 0x2019 || v == 0x02BC || v == 0x2018 || v == 0x02B9 || v == 0x60
    }

    private static func isHyphen(_ scalar: Unicode.Scalar) -> Bool {
        let v = scalar.value
        return v == 0x2D || v == 0x2010 || v == 0x2011
    }

    private static func isInternalJoiner(_ scalar: Unicode.Scalar) -> Bool {
        isApostrophe(scalar) || isHyphen(scalar)
    }
}
