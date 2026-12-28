import Foundation

/// Output of Stages 1–3 of the deterministic 6-stage slang normalizer.
public struct SlangNormalizedEnvelope: Sendable, Equatable {
    public let original: String
    public let leadingWs: String
    public let trailingWs: String
    public let leadingLaughter: String
    public let leadingPunct: String
    public let coreRaw: String
    public let coreNorm: String
    public let trailingPunct: String
    public let trailingEmoji: String
    public let polarity: String
    public let wasCapitalized: Bool

    public init(
        original: String,
        leadingWs: String,
        trailingWs: String,
        leadingLaughter: String,
        leadingPunct: String,
        coreRaw: String,
        coreNorm: String,
        trailingPunct: String,
        trailingEmoji: String,
        polarity: String,
        wasCapitalized: Bool
    ) {
        self.original = original
        self.leadingWs = leadingWs
        self.trailingWs = trailingWs
        self.leadingLaughter = leadingLaughter
        self.leadingPunct = leadingPunct
        self.coreRaw = coreRaw
        self.coreNorm = coreNorm
        self.trailingPunct = trailingPunct
        self.trailingEmoji = trailingEmoji
        self.polarity = polarity
        self.wasCapitalized = wasCapitalized
    }
}

/// Bit-for-bit Swift port of `scripts/slang_normalizer.py`'s 6-stage deterministic normalizer
/// and FNV-1a 64-bit hash over UTF-8 bytes.
public enum SlangNormalizer {
    public static let fnv1a64Offset: UInt64 = 0xcbf2_9ce4_8422_2325
    public static let fnv1a64Prime: UInt64 = 0x0000_0100_0000_01b3

    // MARK: - FNV-1a 64-bit

    public static func fnv1a64(_ bytes: some Sequence<UInt8>) -> UInt64 {
        var hash = fnv1a64Offset
        for byte in bytes {
            hash ^= UInt64(byte)
            hash = hash &* fnv1a64Prime
        }
        return hash
    }

    public static func fnv1a64(_ text: String) -> UInt64 {
        fnv1a64(text.utf8)
    }

    // MARK: - Language & Casing Helpers

    private static func baseLang(_ lang: String) -> String {
        let lower = lang.lowercased()
        if let idx = lower.firstIndex(where: { $0 == "-" || $0 == "_" }) {
            return String(lower[..<idx])
        }
        return lower
    }

    public static func localeLower(_ text: String, lang: String = "") -> String {
        let base = baseLang(lang)
        var input = text
        if base == "tr" || base == "az" {
            input = input.replacingOccurrences(of: "\u{0130}", with: "i")
                .replacingOccurrences(of: "I", with: "\u{0131}")
        }
        return input.lowercased()
    }

    public static func localeUpperFirst(_ text: String, lang: String = "") -> String {
        guard !text.isEmpty else { return text }
        let scalars = Array(text.unicodeScalars)
        var idx = 0
        while idx < scalars.count && (scalars[idx].value == 0x00BF || scalars[idx].value == 0x00A1) {
            idx += 1
        }
        guard idx < scalars.count else { return text }
        let prefix = String(String.UnicodeScalarView(scalars[..<idx]))
        let firstScalar = scalars[idx]
        let rest = String(String.UnicodeScalarView(scalars[(idx + 1)...]))
        let base = baseLang(lang)
        if base == "tr" || base == "az" {
            if firstScalar == "i" { return prefix + "\u{0130}" + rest }
            if firstScalar == "\u{0131}" { return prefix + "I" + rest }
        }
        return prefix + String(firstScalar).uppercased() + rest
    }

    // MARK: - Stage 2 & Stage 3 Folding

    static func unifyQuotesAndLower(_ text: String, lang: String) -> String {
        let nfkc = text.precomposedStringWithCompatibilityMapping
        var scalars = String.UnicodeScalarView()
        scalars.reserveCapacity(nfkc.unicodeScalars.count)
        for scalar in nfkc.unicodeScalars {
            switch scalar.value {
            case 0x2019, 0x2018, 0x201B, 0x02BC:
                scalars.append("'")
            case 0x201C, 0x201D:
                scalars.append("\"")
            default:
                scalars.append(scalar)
            }
        }
        return localeLower(String(scalars), lang: lang)
    }

    public static func foldScript(_ text: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(text.unicodeScalars.count)
        var pendingSpace = false
        for scalar in text.unicodeScalars {
            let cp = scalar.value
            if cp == 0x0640 { continue }
            if (0x064B...0x065F).contains(cp) || cp == 0x0670 { continue }
            if (0x0591...0x05C7).contains(cp) { continue }
            if isWhitespace(scalar) {
                if !out.isEmpty { pendingSpace = true }
                continue
            }
            if pendingSpace {
                out.append(" ")
                pendingSpace = false
            }
            switch cp {
            case 0x0623, 0x0625, 0x0622:
                out.append(Unicode.Scalar(0x0627)!)
            case 0x0649:
                out.append(Unicode.Scalar(0x064A)!)
            case 0x03C2:
                out.append(Unicode.Scalar(0x03C3)!)
            default:
                out.append(scalar)
            }
        }
        return String(out)
    }

    public static func foldAccents(_ text: String) -> String {
        let decomposed = text.decomposedStringWithCanonicalMapping
        var stripped = String.UnicodeScalarView()
        stripped.reserveCapacity(decomposed.unicodeScalars.count)
        for scalar in decomposed.unicodeScalars where scalar.properties.generalCategory != .nonspacingMark {
            stripped.append(scalar)
        }
        return String(stripped).precomposedStringWithCanonicalMapping
    }

    // MARK: - Stage 5 Elongation Collapse

    private static func isUnicodeLetter(_ scalar: Unicode.Scalar) -> Bool {
        switch scalar.properties.generalCategory {
        case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter:
            return true
        default:
            return false
        }
    }

    public static func elongationCandidates(_ text: String) -> [String] {
        let scalars = Array(text.unicodeScalars)
        var hasElongation = false
        var two = String.UnicodeScalarView()
        var one = String.UnicodeScalarView()
        var i = 0
        while i < scalars.count {
            let cur = scalars[i]
            var j = i + 1
            if isUnicodeLetter(cur) {
                while j < scalars.count && scalars[j] == cur { j += 1 }
            }
            let runLen = j - i
            if runLen >= 3 {
                hasElongation = true
                two.append(cur)
                two.append(cur)
                one.append(cur)
            } else {
                for k in i..<j {
                    two.append(scalars[k])
                    one.append(scalars[k])
                }
            }
            i = j
        }
        var candidates = [text]
        if hasElongation {
            let twoStr = String(two)
            if !candidates.contains(twoStr) { candidates.append(twoStr) }
            let oneStr = String(one)
            if !candidates.contains(oneStr) { candidates.append(oneStr) }
        }
        return candidates
    }

    // MARK: - Stage 1 Envelope Peeling

    static func isWhitespace(_ scalar: Unicode.Scalar) -> Bool {
        if scalar.properties.isWhitespace { return true }
        let cp = scalar.value
        return (0x001C...0x001F).contains(cp) || cp == 0x0009 || cp == 0x000A
            || cp == 0x000B || cp == 0x000C || cp == 0x000D || cp == 0x0085
    }

    private static func isEmojiBase(_ cp: UInt32) -> Bool {
        (0x1F300...0x1FAFF).contains(cp)
            || (0x2600...0x27BF).contains(cp)
            || (0x2300...0x23FF).contains(cp)
            || (0x1F1E6...0x1F1FF).contains(cp)
            || (0x2B00...0x2BFF).contains(cp)
            || cp == 0x203C || cp == 0x2049 || cp == 0x2122 || cp == 0x2139
            || cp == 0x24C2 || cp == 0x2934 || cp == 0x2935 || cp == 0x3030
            || cp == 0x303D || cp == 0x3297 || cp == 0x3299
    }

    private static func isEmojiModifierOrJoiner(_ cp: UInt32) -> Bool {
        cp == 0x200D || cp == 0xFE0E || cp == 0xFE0F || cp == 0x20E3
            || (0x1F3FB...0x1F3FF).contains(cp)
            || (0xE0020...0xE007F).contains(cp)
    }

    private static func isKeycapBase(_ cp: UInt32) -> Bool {
        (0x0030...0x0039).contains(cp) || cp == 0x0023 || cp == 0x002A
    }

    static func peelTrailingEmoji(_ scalars: [Unicode.Scalar]) -> ([Unicode.Scalar], [Unicode.Scalar]) {
        var idx = scalars.count
        var foundEmoji = false
        while idx > 0 {
            let endCluster = idx
            var j = idx
            while j > 0 && isEmojiModifierOrJoiner(scalars[j - 1].value) { j -= 1 }
            if j == 0 { break }
            let cp = scalars[j - 1].value
            let hasKeycapMark = j < idx && scalars[j..<idx].contains { $0.value == 0x20E3 }
            let isKeycap = hasKeycapMark && isKeycapBase(cp)
            if !isEmojiBase(cp) && !isKeycap { break }
            j -= 1
            if (0x1F1E6...0x1F1FF).contains(cp) && j > 0 && (0x1F1E6...0x1F1FF).contains(scalars[j - 1].value) {
                j -= 1
            }
            while j > 0 && scalars[j - 1].value == 0x200D {
                var k = j - 1
                while k > 0 && isEmojiModifierOrJoiner(scalars[k - 1].value) { k -= 1 }
                if k == 0 || !isEmojiBase(scalars[k - 1].value) { break }
                j = k - 1
            }
            if j < endCluster {
                foundEmoji = true
                idx = j
            } else {
                break
            }
        }
        guard foundEmoji else { return (scalars, []) }
        let hasNonWs = scalars[..<idx].contains { !isWhitespace($0) }
        guard hasNonWs else { return (scalars, []) }
        var wsStart = idx
        while wsStart > 0 && isWhitespace(scalars[wsStart - 1]) { wsStart -= 1 }
        return (Array(scalars[..<wsStart]), Array(scalars[wsStart...]))
    }

    private static func isQuestionMark(_ cp: UInt32) -> Bool {
        cp == 0x003F || cp == 0x061F || cp == 0xFF1F
    }

    private static func isExclamationMark(_ cp: UInt32) -> Bool {
        cp == 0x0021 || cp == 0xFF01
    }

    private static func isTrailingPunct(_ cp: UInt32) -> Bool {
        isQuestionMark(cp) || isExclamationMark(cp) || cp == 0x002E || cp == 0x2026
    }

    static func peelPunctuationPolarity(
        _ scalars: [Unicode.Scalar]
    ) -> (leading: [Unicode.Scalar], core: [Unicode.Scalar], trailing: [Unicode.Scalar], polarity: String) {
        var start = 0
        var invPolarity = "neutral"
        while start < scalars.count && (scalars[start].value == 0x00BF || scalars[start].value == 0x00A1) {
            if invPolarity == "neutral" {
                invPolarity = scalars[start].value == 0x00BF ? "question" : "exclamation"
            }
            start += 1
        }
        var end = scalars.count
        while end > start && isTrailingPunct(scalars[end - 1].value) { end -= 1 }
        let leading = Array(scalars[..<start])
        let core = Array(scalars[start..<end])
        let trailing = Array(scalars[end...])

        let polarity: String
        if trailing.contains(where: { isQuestionMark($0.value) }) {
            polarity = "question"
        } else if trailing.contains(where: { isExclamationMark($0.value) }) {
            polarity = "exclamation"
        } else if trailing.contains(where: { $0.value == 0x2026 }) || containsThreeDots(trailing) {
            polarity = "ellipsis"
        } else {
            polarity = invPolarity
        }
        return (leading, core, trailing, polarity)
    }

    private static func containsThreeDots(_ scalars: [Unicode.Scalar]) -> Bool {
        var run = 0
        for s in scalars {
            if s.value == 0x002E {
                run += 1
                if run >= 3 { return true }
            } else {
                run = 0
            }
        }
        return false
    }

    private static func lowerASCII(_ cp: UInt32) -> UInt32 {
        (0x0041...0x005A).contains(cp) ? cp + 32 : cp
    }

    private static func matchLiteral(_ scalars: [Unicode.Scalar], at pos: Int, _ pattern: [UInt32]) -> Int? {
        guard pos + pattern.count <= scalars.count else { return nil }
        for idx in 0..<pattern.count where lowerASCII(scalars[pos + idx].value) != pattern[idx] {
            return nil
        }
        return pos + pattern.count
    }

    private static func matchRepeatedPair(
        _ scalars: [Unicode.Scalar],
        a: UInt32,
        b: UInt32,
        caseFoldCyrillic: Bool = false
    ) -> Int? {
        func fold(_ cp: UInt32) -> UInt32 {
            if caseFoldCyrillic {
                if cp == 0x0425 { return 0x0445 }
                if cp == 0x0410 { return 0x0430 }
            }
            return lowerASCII(cp)
        }
        var pos = 0
        var reps = 0
        while pos + 1 < scalars.count && fold(scalars[pos].value) == a && fold(scalars[pos + 1].value) == b {
            pos += 2
            reps += 1
        }
        guard reps >= 2 else { return nil }
        if pos < scalars.count && fold(scalars[pos].value) == a { pos += 1 }
        return pos
    }

    private static func matchRepeatedSingle(_ scalars: [Unicode.Scalar], target: UInt32, minCount: Int) -> Int? {
        var pos = 0
        while pos < scalars.count && lowerASCII(scalars[pos].value) == target { pos += 1 }
        return pos >= minCount ? pos : nil
    }

    private static func laughterTokenEnd(_ scalars: [Unicode.Scalar]) -> Int? {
        // Mirrors Python `_LAUGHTER_TOKEN_RE` alternation order exactly.
        if let e = matchRepeatedPair(scalars, a: 0x68, b: 0x61) { return e }  // ha
        if let e = matchRepeatedPair(scalars, a: 0x68, b: 0x65) { return e }  // he
        if let e = matchLiteral(scalars, at: 0, [0x6C, 0x6F, 0x6C]) { return e }  // lol
        if let e = matchLiteral(scalars, at: 0, [0x6C, 0x6D, 0x61, 0x6F]) { return e }  // lmao
        if let e = matchLiteral(scalars, at: 0, [0x6D, 0x64, 0x72]) { return e }  // mdr
        if let e = matchRepeatedPair(scalars, a: 0x6A, b: 0x61) { return e }  // ja
        if let e = matchRepeatedSingle(scalars, target: 0x6B, minCount: 3) { return e }  // k{3,}
        if let e = matchRepeatedSingle(scalars, target: 0x77, minCount: 3) { return e }  // w{3,}
        if let e = matchRepeatedSingle(scalars, target: 0x314B, minCount: 2) { return e }  // ㅋㅋ
        if let e = matchRepeatedSingle(scalars, target: 0x314E, minCount: 2) { return e }  // ㅎㅎ
        if let e = matchRepeatedSingle(scalars, target: 0x35, minCount: 3) { return e }  // 5{3,}
        if let e = matchRepeatedPair(scalars, a: 0x0445, b: 0x0430, caseFoldCyrillic: true) { return e }  // хаха
        if let e = matchRepeatedSingle(scalars, target: 0x05D7, minCount: 3) { return e }  // חחח
        if let e = matchRepeatedSingle(scalars, target: 0x0647, minCount: 3) { return e }  // ههه
        return nil
    }

    private static func isLaughterSeparator(_ scalar: Unicode.Scalar) -> Bool {
        let cp = scalar.value
        return cp == 0x2C || cp == 0x2E || cp == 0x21 || cp == 0xFF01 || isWhitespace(scalar)
    }

    private static func peelLeadingLaughter(_ scalars: [Unicode.Scalar]) -> ([Unicode.Scalar], [Unicode.Scalar]) {
        var peeled: [Unicode.Scalar] = []
        var cur = scalars
        while let tokEnd = laughterTokenEnd(cur) {
            var end = tokEnd
            var hasSep = false
            while end < cur.count && isLaughterSeparator(cur[end]) {
                hasSep = true
                end += 1
            }
            guard hasSep, cur[end...].contains(where: { !isWhitespace($0) }) else { break }
            peeled.append(contentsOf: cur[..<end])
            cur = Array(cur[end...])
        }
        return (peeled, cur)
    }

    static func detectCapitalization(_ scalars: [Unicode.Scalar]) -> Bool {
        for scalar in scalars where scalar.properties.isAlphabetic {
            if !scalar.properties.isLowercase && !scalar.properties.isUppercase {
                return false
            }
            return scalar.properties.isUppercase
        }
        return false
    }

    // MARK: - Public Entry Points

    public static func normalizeForLookup(_ text: String, lang: String = "") -> SlangNormalizedEnvelope {
        let scalars = Array(text.unicodeScalars)
        let n = scalars.count
        var lEnd = 0
        while lEnd < n && isWhitespace(scalars[lEnd]) { lEnd += 1 }
        var rStart = n
        while rStart > lEnd && isWhitespace(scalars[rStart - 1]) { rStart -= 1 }

        let leadingWs = String(String.UnicodeScalarView(scalars[..<lEnd]))
        let trailingWs = String(String.UnicodeScalarView(scalars[rStart...]))
        let trimmed = Array(scalars[lEnd..<rStart])

        let (withoutEmoji, emojiScalars) = peelTrailingEmoji(trimmed)
        let (laughterScalars, afterLaughter) = peelLeadingLaughter(withoutEmoji)
        let (leadPunctScalars, coreScalars, trailPunctScalars, polarity) = peelPunctuationPolarity(afterLaughter)
        let wasCapitalized = detectCapitalization(coreScalars)

        let coreRaw = String(String.UnicodeScalarView(coreScalars))
        let stage2 = unifyQuotesAndLower(coreRaw, lang: lang)
        let coreNorm = foldScript(stage2)

        return SlangNormalizedEnvelope(
            original: text,
            leadingWs: leadingWs,
            trailingWs: trailingWs,
            leadingLaughter: String(String.UnicodeScalarView(laughterScalars)),
            leadingPunct: String(String.UnicodeScalarView(leadPunctScalars)),
            coreRaw: coreRaw,
            coreNorm: coreNorm,
            trailingPunct: String(String.UnicodeScalarView(trailPunctScalars)),
            trailingEmoji: String(String.UnicodeScalarView(emojiScalars)),
            polarity: polarity,
            wasCapitalized: wasCapitalized
        )
    }

    public static func reattachEnvelope(
        _ env: SlangNormalizedEnvelope,
        replacement: String,
        targetLang: String = "",
        keepLeadingPunct: Bool? = nil
    ) -> String {
        var out = replacement
        if env.wasCapitalized && !out.isEmpty {
            out = localeUpperFirst(out, lang: targetLang)
        }
        let shouldKeepLeading = keepLeadingPunct ?? (baseLang(targetLang) == "es")
        let leadP =
            (shouldKeepLeading && !env.leadingPunct.isEmpty && !out.hasPrefix(env.leadingPunct))
            ? env.leadingPunct : ""

        var trailP = env.trailingPunct
        if !trailP.isEmpty && out.hasSuffix(trailP) {
            trailP = ""
        } else if let trailScalar = trailP.unicodeScalars.first, trailP.unicodeScalars.count == 1,
            let outLast = out.unicodeScalars.last
        {
            if isQuestionMark(outLast.value) && isQuestionMark(trailScalar.value) {
                trailP = ""
            } else if isExclamationMark(outLast.value) && isExclamationMark(trailScalar.value) {
                trailP = ""
            }
        }
        return "\(env.leadingWs)\(env.leadingLaughter)\(leadP)\(out)\(trailP)\(env.trailingEmoji)\(env.trailingWs)"
    }
}
