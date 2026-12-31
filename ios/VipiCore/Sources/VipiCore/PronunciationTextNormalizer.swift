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
    public static let minStudioPhraseWords = 2
    public static let maxStudioPhraseWords = 6

    private static let clausePunct: Set<Unicode.Scalar> = Set(",;:،؛、，：；".unicodeScalars)
    private static let sentenceEndPunct: Set<Unicode.Scalar> = Set(".?!؟。？！…".unicodeScalars)
    private static let openingPunct: Set<Unicode.Scalar> = Set("([{¿¡«“‘「『【".unicodeScalars)
    private static let slavicAcuteLanguages: Set<String> = ["ru", "uk", "be", "bg", "sr", "mk"]
    private static let persianUrduLanguages: Set<String> = ["fa", "ur"]
    private static let indicJoinerLanguages: Set<String> = [
        "ml", "hi", "bn", "ta", "te", "kn", "mr", "gu", "pa", "si"
    ]
    private static let indicViramas: Set<UInt32> = [
        0x094D, 0x09CD, 0x0A4D, 0x0ACD, 0x0B4D, 0x0BCD, 0x0C4D, 0x0CCD, 0x0D4D, 0x0DCA
    ]

    /// ISO-639-1 / ISO-639-2(B/T) / ISO-639-3 / macrolanguage & legacy aliases -> Vipi canonical code
    /// (mirrored identically from `ops/pronunciation_ingest/normalizer.py`).
    private static let isoToVipiLang: [String: String] = [
        // 11 Core languages
        "en": "en", "eng": "en",
        "es": "es", "spa": "es",
        "fr": "fr", "fra": "fr", "fre": "fr",
        "de": "de", "deu": "de", "ger": "de",
        "it": "it", "ita": "it",
        "pt": "pt", "por": "pt",
        "ja": "ja", "jpn": "ja",
        "ko": "ko", "kor": "ko",
        "zh": "zh", "zho": "zh", "chi": "zh", "cmn": "zh", "yue": "zh", "wuu": "zh",
        "ar": "ar", "ara": "ar", "arb": "ar", "arz": "ar", "arq": "ar", "ary": "ar",
        "apc": "ar", "ars": "ar", "acm": "ar", "acw": "ar", "ajp": "ar",
        "sw": "sw", "swa": "sw", "swh": "sw", "swc": "sw",
        // 48 Additional ML Kit languages
        "af": "af", "afr": "af",
        "be": "be", "bel": "be",
        "bg": "bg", "bul": "bg",
        "bn": "bn", "ben": "bn",
        "ca": "ca", "cat": "ca",
        "cs": "cs", "ces": "cs", "cze": "cs",
        "cy": "cy", "cym": "cy", "wel": "cy",
        "da": "da", "dan": "da",
        "el": "el", "ell": "el", "gre": "el",
        "eo": "eo", "epo": "eo",
        "et": "et", "est": "et", "ekk": "et",
        "fa": "fa", "fas": "fa", "pes": "fa", "per": "fa", "prs": "fa",
        "fi": "fi", "fin": "fi",
        "ga": "ga", "gle": "ga",
        "gl": "gl", "glg": "gl",
        "gu": "gu", "guj": "gu",
        "he": "he", "heb": "he", "iw": "he",
        "hi": "hi", "hin": "hi",
        "hr": "hr", "hrv": "hr",
        "ht": "ht", "hat": "ht",
        "hu": "hu", "hun": "hu",
        "id": "id", "ind": "id", "in": "id",
        "is": "is", "isl": "is", "ice": "is",
        "ka": "ka", "kat": "ka", "geo": "ka",
        "kn": "kn", "kan": "kn",
        "lt": "lt", "lit": "lt",
        "lv": "lv", "lav": "lv", "lvs": "lv",
        "mk": "mk", "mkd": "mk", "mac": "mk",
        "mr": "mr", "mar": "mr",
        "ms": "ms", "msa": "ms", "zsm": "ms", "zlm": "ms", "may": "ms",
        "mt": "mt", "mlt": "mt",
        "nl": "nl", "nld": "nl", "dut": "nl",
        "no": "no", "nor": "no", "nob": "no", "nno": "no", "nb": "no", "nn": "no",
        "pl": "pl", "pol": "pl",
        "ro": "ro", "ron": "ro", "rum": "ro", "mo": "ro", "mol": "ro",
        "ru": "ru", "rus": "ru",
        "sk": "sk", "slk": "sk", "slo": "sk",
        "sl": "sl", "slv": "sl",
        "sq": "sq", "sqi": "sq", "alb": "sq", "als": "sq", "aln": "sq",
        "sv": "sv", "swe": "sv",
        "ta": "ta", "tam": "ta",
        "te": "te", "tel": "te",
        "th": "th", "tha": "th",
        "tl": "tl", "tgl": "tl", "fil": "tl",
        "tr": "tr", "tur": "tr",
        "uk": "uk", "ukr": "uk",
        "ur": "ur", "urd": "ur",
        "vi": "vi", "vie": "vi",
        // 6 Bergamot-only languages
        "az": "az", "aze": "az", "azj": "az", "azb": "az",
        "bs": "bs", "bos": "bs",
        "eu": "eu", "eus": "eu", "baq": "eu",
        "ml": "ml", "mal": "ml",
        "sr": "sr", "srp": "sr",
        "ug": "ug", "uig": "ug"
    ]

    /// Extracts the canonical lowercase Vipi language code (e.g. `"es-MX"` -> `"es"`, `"nb-NO"` -> `"no"`,
    /// `"iw"` -> `"he"`, `"fil"` -> `"tl"`, `"cmn-Hans"` -> `"zh"`).
    public static func canonicalizeLanguage(_ language: String) -> String {
        let cleaned = language.trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .replacingOccurrences(of: "_", with: "-")
        guard !cleaned.isEmpty else { return "" }
        let primary: String
        if let dash = cleaned.firstIndex(of: "-") {
            primary = String(cleaned[..<dash])
        } else {
            primary = cleaned
        }
        return isoToVipiLang[primary] ?? primary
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

    /// Returns `true` iff `wordCount` falls inside the `studio-phrases-v1` `2...6` word window.
    public static func isStudioPhraseWordCount(_ wordCount: Int) -> Bool {
        wordCount >= minStudioPhraseWords && wordCount <= maxStudioPhraseWords
    }

    /// Returns `true` iff `text` tokenizes to an everyday `2...6` word phrase eligible for
    /// `studio-phrases-v1/` lookup (strictly excluding single-word taps and long sentences).
    public static func isEligibleStudioPhrase(_ text: String, language: String) -> Bool {
        let baseLang = canonicalizeLanguage(language)
        guard !baseLang.isEmpty else { return false }
        let count = tokenize(text, language: baseLang).reduce(0) { $0 + ($1.canonicalKey.isEmpty ? 0 : 1) }
        return isStudioPhraseWordCount(count)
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
                    let s = scalars[i]
                    if isWordContinuationScalar(s) {
                        i += 1
                    } else if s.value == 0x200C && persianUrduLanguages.contains(baseLang) {
                        var j = i
                        while j < n && scalars[j].value == 0x200C {
                            j += 1
                        }
                        if j < n && isWordStartScalar(scalars[j]) {
                            i = j
                        } else {
                            break
                        }
                    } else if (s.value == 0x200C || s.value == 0x200D) && indicJoinerLanguages.contains(baseLang) {
                        var j = i
                        while j < n && (scalars[j].value == 0x200C || scalars[j].value == 0x200D) {
                            j += 1
                        }
                        if j < n && isWordStartScalar(scalars[j]) {
                            i = j
                        } else if s.value == 0x200D,
                            i > start,
                            indicViramas.contains(scalars[i - 1].value)
                        {
                            i += 1
                        } else {
                            break
                        }
                    } else if isInternalJoiner(s, baseLang: baseLang), i + 1 < n, isWordStartScalar(scalars[i + 1]) {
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
                    && !openingPunct.contains(s) && s.value != 0x200C && s.value != 0x200D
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
        let lowered: String
        if baseLang == "tr" || baseLang == "az" {
            lowered = lowercaseTurkic(nfkc)
        } else {
            lowered = nfkc.lowercased()
        }

        let keepHebrewJoiners = baseLang == "he"
        let keepZWNJ = persianUrduLanguages.contains(baseLang) || indicJoinerLanguages.contains(baseLang)
        let keepZWJ = indicJoinerLanguages.contains(baseLang)

        var out = String.UnicodeScalarView()
        for scalar in lowered.unicodeScalars {
            if isApostrophe(scalar) {
                out.append("'")
            } else if isHyphen(scalar) {
                out.append("-")
            } else if keepHebrewJoiners && (scalar.value == 0x05F3 || scalar.value == 0x05F4) {
                out.append(scalar)
            } else if keepZWNJ && scalar.value == 0x200C {
                out.append(scalar)
            } else if keepZWJ && scalar.value == 0x200D {
                out.append(scalar)
            } else if isWordContinuationScalar(scalar) {
                out.append(scalar)
            }
        }
        let trimmed = trimJoiners(String(out), baseLang: baseLang)
        let scriptNormalized: String
        switch baseLang {
        case "ar":
            scriptNormalized = normalizeArabicCore(trimmed)
        case "el":
            scriptNormalized = normalizeGreekFinalSigma(trimmed)
        case "he":
            scriptNormalized = stripHebrewNiqqud(trimmed)
        case let lang where slavicAcuteLanguages.contains(lang):
            scriptNormalized = stripCyrillicStressAcute(trimmed)
        case let lang where persianUrduLanguages.contains(lang):
            scriptNormalized = normalizePersianUrdu(trimmed)
        default:
            scriptNormalized = trimmed
        }
        return trimJoiners(scriptNormalized, baseLang: baseLang).precomposedStringWithCanonicalMapping
    }

    private static func lowercaseTurkic(_ nfkc: String) -> String {
        var prefolded = String.UnicodeScalarView()
        for scalar in nfkc.unicodeScalars {
            switch scalar.value {
            case 0x0130:  // İ -> i
                prefolded.append("\u{0069}")
            case 0x0049:  // I -> ı
                prefolded.append("\u{0131}")
            default:
                prefolded.append(scalar)
            }
        }
        let lowered = String(prefolded).lowercased()
        var out = String.UnicodeScalarView()
        var prevWasSmallI = false
        for scalar in lowered.unicodeScalars {
            if prevWasSmallI && scalar.value == 0x0307 {
                continue
            }
            out.append(scalar)
            prevWasSmallI = (scalar.value == 0x0069)
        }
        return String(out)
    }

    private static func normalizeGreekFinalSigma(_ text: String) -> String {
        var scalars = Array(text.unicodeScalars)
        guard !scalars.isEmpty else { return text }
        // Fold any un-NFKC'd capital lunate sigma (U+03F9) to lowercase sigma first.
        for idx in 0..<scalars.count where scalars[idx].value == 0x03F9 {
            scalars[idx] = "\u{03C3}"
        }
        for idx in 0..<scalars.count where scalars[idx].value == 0x03C3 {
            // Preceded by a cased letter (skipping Unicode Case_Ignorable scalars such as Mn/apostrophe,
            // never crossing `-`).
            var prev = idx - 1
            while prev >= 0 && isGreekCaseIgnorable(scalars[prev]) {
                prev -= 1
            }
            let hasPrecedingCased = prev >= 0 && scalars[prev].properties.isCased
            guard hasPrecedingCased else { continue }

            // NOT followed by a cased letter (skipping Unicode Case_Ignorable scalars).
            var next = idx + 1
            while next < scalars.count && isGreekCaseIgnorable(scalars[next]) {
                next += 1
            }
            let hasFollowingCased = next < scalars.count && scalars[next].properties.isCased
            if !hasFollowingCased {
                scalars[idx] = "\u{03C2}"
            }
        }
        return String(String.UnicodeScalarView(scalars))
    }

    private static func isGreekCaseIgnorable(_ scalar: Unicode.Scalar) -> Bool {
        if scalar.value == 0x2D { return false }
        return scalar.value == 0x27 || scalar.properties.isCaseIgnorable
    }

    private static func stripHebrewNiqqud(_ text: String) -> String {
        var out = String.UnicodeScalarView()
        for scalar in text.unicodeScalars where !(0x0591...0x05C7).contains(scalar.value) {
            out.append(scalar)
        }
        return String(out)
    }

    private static func stripCyrillicStressAcute(_ text: String) -> String {
        var out = String.UnicodeScalarView()
        var afterCyrillic = false
        for scalar in text.unicodeScalars {
            let v = scalar.value
            if v == 0x0301 && afterCyrillic {
                continue
            }
            out.append(scalar)
            if (0x0400...0x052F).contains(v) {
                afterCyrillic = true
            } else if scalar.properties.generalCategory != .nonspacingMark {
                afterCyrillic = false
            }
        }
        return String(out)
    }

    private static func normalizePersianUrdu(_ text: String) -> String {
        var out = String.UnicodeScalarView()
        var prevWasZWNJ = false
        for scalar in text.unicodeScalars {
            let v = scalar.value
            if (0x064B...0x065F).contains(v) || (0x06D6...0x06ED).contains(v) || v == 0x0670 || v == 0x0640 {
                continue
            }
            if v == 0x200C {
                if prevWasZWNJ { continue }
                out.append(scalar)
                prevWasZWNJ = true
                continue
            }
            prevWasZWNJ = false
            switch v {
            case 0x064A:
                out.append("\u{06CC}")
            case 0x0643:
                out.append("\u{06A9}")
            default:
                out.append(scalar)
            }
        }
        return String(out)
    }

    private static func trimJoiners(_ text: String, baseLang: String) -> String {
        let scalars = Array(text.unicodeScalars)
        var start = 0
        var end = scalars.count
        let isIndic = indicJoinerLanguages.contains(baseLang)
        func isRemovableEdge(_ s: Unicode.Scalar) -> Bool {
            let v = s.value
            return v == 0x27 || v == 0x2D || v == 0x05F3 || v == 0x05F4 || v == 0x200C || v == 0x200D
        }
        while start < end && isRemovableEdge(scalars[start]) {
            start += 1
        }
        while end > start {
            let last = scalars[end - 1]
            if last.value == 0x200D && isIndic && end - 1 > start && indicViramas.contains(scalars[end - 2].value) {
                break
            }
            if isRemovableEdge(last) {
                end -= 1
            } else {
                break
            }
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

    private static func isInternalJoiner(_ scalar: Unicode.Scalar, baseLang: String) -> Bool {
        if isApostrophe(scalar) || isHyphen(scalar) { return true }
        let v = scalar.value
        if baseLang == "he", v == 0x05F3 || v == 0x05F4 { return true }
        if persianUrduLanguages.contains(baseLang), v == 0x200C { return true }
        if indicJoinerLanguages.contains(baseLang), v == 0x200C || v == 0x200D { return true }
        return false
    }

    private static let regionalAccentLabels: [String: String] = [
        "es-MX": "Mexico",
        "es-AR": "Argentina",
        "es-CO": "Colombia",
        "es-ES": "Spain",
        "es-419": "Latin America",
        "ar-EG": "Egypt",
        "ar-LB": "Lebanon",
        "ar-MA": "Morocco",
        "ar-SA": "Saudi Arabia",
        "ar-001": "Modern Standard",
        "nl-BE": "Belgium",
        "nl-NL": "Netherlands",
        "zh-TW": "Taiwan",
        "zh-CN": "China",
        "de-AT": "Austria",
        "de-CH": "Switzerland",
        "de-DE": "Germany",
        "fr-CA": "Canada",
        "fr-FR": "France",
        "pt-PT": "Portugal",
        "pt-BR": "Brazil",
        "en-US": "US",
        "en-GB": "UK",
        "en-AU": "Australia",
        "en-IN": "India",
        "en-CA": "Canada",
        "en-IE": "Ireland",
        "en-NZ": "New Zealand",
        "en-ZA": "South Africa"
    ]

    /// Formats a BCP-47 regional accent tag (e.g. `"ar-MA"`, `"nl-BE"`, `"es-419"`) into a
    /// concise human-readable regional label. Returns `nil` for bare base-language tags (`"es"`).
    public static func formatRegionalAccentLabel(_ accent: String?) -> String? {
        guard let raw = accent?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        let parts = raw.replacingOccurrences(of: "_", with: "-").split(separator: "-").map(String.init)
        guard parts.count >= 2, !parts[0].isEmpty, !parts[1].isEmpty else { return nil }
        let lang = parts[0].lowercased()
        let regionSubtag = parts.dropFirst().first { part in
            (part.count == 2 && part.allSatisfy { $0.isASCII && $0.isLetter })
                || (part.count == 3 && part.allSatisfy { $0.isASCII && $0.isNumber })
        }
        guard let region = regionSubtag?.uppercased() else { return raw }
        let canonicalKey = "\(lang)-\(region)"
        if let label = regionalAccentLabels[canonicalKey] {
            return label
        }
        if region == "001" {
            return "Modern Standard"
        }
        if let localized = Locale(identifier: "en").localizedString(forRegionCode: region)?
            .trimmingCharacters(in: .whitespacesAndNewlines),
            !localized.isEmpty,
            localized.caseInsensitiveCompare(region) != .orderedSame,
            localized.caseInsensitiveCompare("Unknown Region") != .orderedSame
        {
            return localized
        }
        return canonicalKey
    }
}
