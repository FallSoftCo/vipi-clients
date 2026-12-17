import Foundation

struct IpaSegment: Sendable {
    let ipa: String
    let isVowel: Bool
}

enum StressRule: Sendable {
    case initial
    case penultimate
    case antepenultimate
    case explicitVowel(Int)
}

/// Clean-room, commercially permissible grapheme-to-IPA phonemizer for transparent-orthography
/// Piper VITS voices (`phonemeType = "rule_ipa"`). Authored from standard public IPA phonology
/// with zero GPL/eSpeak dependency, and mirrored identically in Kotlin `:core`
/// (`PermissiveIpaPhonemizer.kt`).
public enum PermissiveIpaPhonemizer {
    public static let supportedLanguages: Set<String> = [
        "sw", "eo", "ka", "mk", "sq", "lv", "et", "cy",
        "be", "mt", "is", "af", "lt", "gu", "mr", "ga"
    ]

    private static let digitWords: [String: [String]] = [
        "sw": ["sifuri", "moja", "mbili", "tatu", "nne", "tano", "sita", "saba", "nane", "tisa"],
        "eo": ["nulo", "unu", "du", "tri", "kvar", "kvin", "ses", "sep", "ok", "naŭ"],
        "ka": ["ნული", "ერთი", "ორი", "სამი", "ოთხი", "ხუთი", "ექვსი", "შვიდი", "რვა", "ცხრა"],
        "mk": ["нула", "еден", "два", "три", "четири", "пет", "шест", "седум", "осум", "девет"],
        "sq": ["zero", "një", "dy", "tre", "katër", "pesë", "gjashtë", "shtatë", "tetë", "nëntë"],
        "lv": ["nulle", "viens", "divi", "trīs", "četri", "pieci", "seši", "septiņi", "astoņi", "deviņi"],
        "et": ["null", "üks", "kaks", "kolm", "neli", "viis", "kuus", "seitse", "kaheksa", "üheksa"],
        "cy": ["sero", "un", "dau", "tri", "pedwar", "pump", "chwech", "saith", "wyth", "naw"],
        "be": ["нуль", "адзін", "два", "тры", "чатыры", "пяць", "шэсць", "сем", "восем", "дзевяць"],
        "mt": ["żero", "wieħed", "tnejn", "tlieta", "erbgħa", "ħamsa", "sitta", "sebgħa", "tmienja", "disgħa"],
        "is": ["núll", "einn", "tveir", "þrír", "fjórir", "fimm", "sex", "sjö", "átta", "níu"],
        "af": ["nul", "een", "twee", "drie", "vier", "vyf", "ses", "sewe", "agt", "nege"],
        "lt": ["nulis", "vienas", "du", "trys", "keturi", "penki", "šeši", "septyni", "aštuoni", "devyni"],
        "gu": ["શૂન્ય", "એક", "બે", "ત્રણ", "ચાર", "પાંચ", "છ", "સાત", "આઠ", "નવ"],
        "mr": ["शून्य", "एक", "दोन", "तीन", "चार", "पाच", "सहा", "सात", "आठ", "नऊ"],
        "ga": ["náid", "haon", "dó", "trí", "ceathair", "cúig", "sé", "seacht", "ocht", "naoi"]
    ]

    public static func canonicalLanguage(_ language: String) -> String {
        let raw =
            language
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "_", with: "-")
            .lowercased()
        let primary = raw.split(separator: "-").first.map(String.init) ?? raw
        switch primary {
        case "nb": return "no"
        case "iw": return "he"
        case "in": return "id"
        case "fil": return "tl"
        default: return primary
        }
    }

    public static func supports(_ language: String) -> Bool {
        supportedLanguages.contains(canonicalLanguage(language))
    }

    public static func phonemize(_ text: String, language: String) -> [String] {
        let lang = canonicalLanguage(language)
        guard supportedLanguages.contains(lang) else { return [] }
        let nfc = text.precomposedStringWithCanonicalMapping.replacingOccurrences(of: "\u{2019}", with: "'")
        let clauses = splitClauses(nfc)
        var output: [String] = []
        for (body, terminator) in clauses {
            let ipaClause = phonemizeClause(body, lang: lang)
            if !ipaClause.isEmpty {
                if let terminator {
                    output.append(ipaClause + String(terminator))
                } else {
                    output.append(ipaClause)
                }
            }
        }
        return output
    }

    public static func phonemizeWord(_ word: String, language: String) -> String {
        let lang = canonicalLanguage(language)
        guard supportedLanguages.contains(lang) else { return "" }
        let cleaned =
            word.precomposedStringWithCanonicalMapping
            .replacingOccurrences(of: "\u{2019}", with: "'")
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
        let scalars = Array(cleaned.unicodeScalars)
        guard !scalars.isEmpty else { return "" }
        if scalars.allSatisfy({ digitValue($0) != nil }) {
            guard let table = digitWords[lang] else { return "" }
            return
                scalars
                .compactMap { digitValue($0) }
                .map { phonemizeSingleWord(table[$0], lang: lang) }
                .filter { !$0.isEmpty }
                .joined(separator: " ")
        }
        return phonemizeSingleWord(cleaned, lang: lang)
    }

    private static func phonemizeClause(_ clause: String, lang: String) -> String {
        let tokens = tokenizeClause(clause)
        guard !tokens.isEmpty else { return "" }
        var result = ""
        var hasWord = false
        for token in tokens {
            switch token {
            case .word(let text):
                let ipa = phonemizeWord(text, language: lang)
                if !ipa.isEmpty {
                    if hasWord { result.append(" ") }
                    result.append(ipa)
                    hasWord = true
                }
            case .punctuation(let symbol):
                if hasWord {
                    result.append(Character(symbol))
                }
            }
        }
        return result
    }

    private static func phonemizeSingleWord(_ lowerWord: String, lang: String) -> String {
        let scalars = trimApostrophes(Array(lowerWord.unicodeScalars))
        guard !scalars.isEmpty else { return "" }
        switch lang {
        case "sw": return PermissiveIpaLatinRules.phonemizeSwahili(scalars)
        case "eo": return PermissiveIpaLatinRules.phonemizeEsperanto(scalars)
        case "sq": return PermissiveIpaLatinRules.phonemizeAlbanian(scalars)
        case "lv": return PermissiveIpaLatinRules.phonemizeLatvian(scalars)
        case "et": return PermissiveIpaLatinRules.phonemizeEstonian(scalars)
        case "cy": return PermissiveIpaLatinRules.phonemizeWelsh(scalars)
        case "mt": return PermissiveIpaLatinRules.phonemizeMaltese(scalars)
        case "is": return PermissiveIpaLatinRules.phonemizeIcelandic(scalars)
        case "af": return PermissiveIpaLatinRules.phonemizeAfrikaans(scalars)
        case "lt": return PermissiveIpaLatinRules.phonemizeLithuanian(scalars)
        case "ga": return PermissiveIpaLatinRules.phonemizeIrish(scalars)
        case "ka": return PermissiveIpaNonLatinRules.phonemizeGeorgian(scalars)
        case "mk": return PermissiveIpaNonLatinRules.phonemizeMacedonian(scalars)
        case "be": return PermissiveIpaNonLatinRules.phonemizeBelarusian(scalars)
        case "gu": return PermissiveIpaNonLatinRules.phonemizeGujarati(scalars)
        case "mr": return PermissiveIpaNonLatinRules.phonemizeMarathi(scalars)
        default: return ""
        }
    }

    static func applyStress(_ segments: [IpaSegment], rule: StressRule) -> String {
        guard !segments.isEmpty else { return "" }
        var vowelIndices: [Int] = []
        vowelIndices.reserveCapacity(segments.count)
        for i in segments.indices where segments[i].isVowel {
            vowelIndices.append(i)
        }
        guard !vowelIndices.isEmpty else {
            return segments.map(\.ipa).joined()
        }
        let targetPos: Int
        switch rule {
        case .initial:
            targetPos = 0
        case .penultimate:
            targetPos = vowelIndices.count >= 2 ? vowelIndices.count - 2 : 0
        case .antepenultimate:
            targetPos = vowelIndices.count >= 3 ? vowelIndices.count - 3 : 0
        case .explicitVowel(let pos):
            targetPos = min(max(pos, 0), vowelIndices.count - 1)
        }
        let targetVowelIdx = vowelIndices[targetPos]
        let insertIdx: Int
        if targetPos == 0 {
            insertIdx = 0
        } else {
            let prevVowelIdx = vowelIndices[targetPos - 1]
            let consonantGap = targetVowelIdx - prevVowelIdx - 1
            insertIdx = consonantGap <= 0 ? targetVowelIdx : targetVowelIdx - 1
        }
        var out = ""
        out.reserveCapacity(segments.count * 2 + 2)
        for i in segments.indices {
            if i == insertIdx { out.append("ˈ") }
            out.append(segments[i].ipa)
        }
        return out
    }

    private enum ClauseToken {
        case word(String)
        case punctuation(Unicode.Scalar)
    }

    private static func isSentenceTerminator(_ scalar: Unicode.Scalar) -> Bool {
        scalar == "." || scalar == "!" || scalar == "?" || scalar == "\u{0964}" || scalar == "\u{0965}"
    }

    private static func splitClauses(_ text: String) -> [(String, Unicode.Scalar?)] {
        let scalars = Array(text.unicodeScalars)
        var result: [(String, Unicode.Scalar?)] = []
        var current = ""
        var i = 0
        while i < scalars.count {
            let sc = scalars[i]
            if sc == "\n" || sc == "\r" {
                let body = current.trimmingCharacters(in: .whitespacesAndNewlines)
                if !body.isEmpty { result.append((body, nil)) }
                current = ""
            } else if isSentenceTerminator(sc) {
                let normalizedTerm: Unicode.Scalar = (sc == "\u{0964}" || sc == "\u{0965}") ? "." : sc
                while i + 1 < scalars.count && isSentenceTerminator(scalars[i + 1]) {
                    i += 1
                }
                let body = current.trimmingCharacters(in: .whitespacesAndNewlines)
                if !body.isEmpty { result.append((body, normalizedTerm)) }
                current = ""
            } else {
                current.unicodeScalars.append(sc)
            }
            i += 1
        }
        let tail = current.trimmingCharacters(in: .whitespacesAndNewlines)
        if !tail.isEmpty { result.append((tail, nil)) }
        return result
    }

    private static func tokenizeClause(_ clause: String) -> [ClauseToken] {
        var tokens: [ClauseToken] = []
        var wordBuf: [Unicode.Scalar] = []
        var currentIsDigit = false

        func flushWord() {
            if !wordBuf.isEmpty {
                let trimmed = trimApostrophes(wordBuf)
                if !trimmed.isEmpty {
                    tokens.append(.word(String(String.UnicodeScalarView(trimmed))))
                }
                wordBuf.removeAll(keepingCapacity: true)
            }
            currentIsDigit = false
        }

        for sc in clause.unicodeScalars {
            let isDigit = digitValue(sc) != nil
            let isLetter = isWordScalar(sc)
            if isDigit {
                if !wordBuf.isEmpty && !currentIsDigit { flushWord() }
                currentIsDigit = true
                wordBuf.append(sc)
            } else if isLetter {
                if !wordBuf.isEmpty && currentIsDigit { flushWord() }
                currentIsDigit = false
                wordBuf.append(sc)
            } else if sc == "'", !wordBuf.isEmpty, !currentIsDigit {
                wordBuf.append("'")
            } else if sc == "," || sc == ";" || sc == ":" {
                flushWord()
                tokens.append(.punctuation(sc))
            } else {
                flushWord()
            }
        }
        flushWord()
        return tokens
    }

    private static func trimApostrophes(_ scalars: [Unicode.Scalar]) -> [Unicode.Scalar] {
        var start = 0
        var end = scalars.count
        while start < end && scalars[start] == "'" { start += 1 }
        while end > start && scalars[end - 1] == "'" { end -= 1 }
        return Array(scalars[start..<end])
    }

    private static func digitValue(_ scalar: Unicode.Scalar) -> Int? {
        let v = scalar.value
        if v >= 0x0030 && v <= 0x0039 { return Int(v - 0x0030) }
        if v >= 0x0966 && v <= 0x096F { return Int(v - 0x0966) }
        if v >= 0x0AE6 && v <= 0x0AEF { return Int(v - 0x0AE6) }
        return nil
    }

    private static let wordScalarRanges: [ClosedRange<UInt32>] = [
        0x0041...0x005A, 0x0061...0x007A, 0x00C0...0x00D6, 0x00D8...0x00F6,
        0x00F8...0x024F, 0x0300...0x036F, 0x0400...0x052F, 0x0900...0x0963,
        0x0970...0x097F, 0x0A80...0x0AE3, 0x0AF0...0x0AFF, 0x10A0...0x10FF,
        0x1C90...0x1CBF, 0x1E00...0x1EFF
    ]

    private static func isWordScalar(_ scalar: Unicode.Scalar) -> Bool {
        let cp = scalar.value
        return wordScalarRanges.contains { $0.contains(cp) }
    }
}
