import Foundation

/// Pedagogical integrity gates for local Romanized (`-Latn`) translation and vocabulary learning:
/// - **Gate 4:** Post-NMT copy-through / target-script validation.
/// - **Gate 3:** Dual-Translation Context Attestation for `NEW_WORD` introduction.
public enum TranslationIntegrityGuard {
    private static func containsLetters(in text: String, matchingScriptOf language: String) -> Bool {
        let code = RomanizedScriptShield.canonicalBase(language)
        for scalar in text.unicodeScalars where CharacterSet.letters.contains(scalar) {
            let v = scalar.value
            switch code {
            case "ar", "fa", "ur", "ug":
                if (0x0600...0x06FF).contains(v) || (0x0750...0x077F).contains(v) || (0x08A0...0x08FF).contains(v) {
                    return true
                }
            case "ru", "uk", "bg", "be", "mk", "sr":
                if (0x0400...0x052F).contains(v) { return true }
            case "hi", "mr":
                if (0x0900...0x097F).contains(v) { return true }
            case "bn":
                if (0x0980...0x09FF).contains(v) { return true }
            case "gu":
                if (0x0A80...0x0AFF).contains(v) { return true }
            case "ta":
                if (0x0B80...0x0BFF).contains(v) { return true }
            case "te":
                if (0x0C00...0x0C7F).contains(v) { return true }
            case "kn":
                if (0x0C80...0x0CFF).contains(v) { return true }
            case "ml":
                if (0x0D00...0x0D7F).contains(v) { return true }
            case "el":
                if (0x0370...0x03FF).contains(v) || (0x1F00...0x1FFF).contains(v) { return true }
            case "he":
                if (0x0590...0x05FF).contains(v) { return true }
            case "ka":
                if (0x10A0...0x10FF).contains(v) { return true }
            case "ko":
                if (0xAC00...0xD7AF).contains(v) || (0x1100...0x11FF).contains(v) { return true }
            case "ja":
                if (0x3040...0x30FF).contains(v) || (0x4E00...0x9FFF).contains(v) { return true }
            case "zh":
                if (0x4E00...0x9FFF).contains(v) || (0x3400...0x4DBF).contains(v) { return true }
            case "th":
                if (0x0E00...0x0E7F).contains(v) { return true }
            default:
                if (0x0041...0x024F).contains(v) { return true }
            }
        }
        return false
    }

    private static func isNonLatinLanguage(_ language: String) -> Bool {
        let code = RomanizedScriptShield.canonicalBase(language)
        return [
            "ar", "fa", "ur", "ug", "ru", "uk", "bg", "be", "mk", "sr", "hi", "mr", "bn", "gu", "ta", "te", "kn",
            "ml", "el", "he", "ka", "ko", "ja", "zh", "th"
        ].contains(code)
    }

    /// Gate 4: verifies that `practiceText` is a genuine translation rather than a silent copy-through.
    public static func isValidRomanizedTranslation(
        rawOriginal: String,
        normalizedNative: String,
        practiceText: String,
        inputLanguage: String,
        targetLanguage: String
    ) -> Bool {
        let trimmed = practiceText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return false }
        let targetCode = RomanizedScriptShield.canonicalBase(targetLanguage)
        let inputCode = RomanizedScriptShield.canonicalBase(inputLanguage)
        if inputCode == targetCode {
            return containsLetters(in: trimmed, matchingScriptOf: targetCode)
        }
        if isNonLatinLanguage(targetCode) {
            return containsLetters(in: trimmed, matchingScriptOf: targetCode)
        }
        if containsLetters(in: trimmed, matchingScriptOf: inputCode) { return false }
        let normRaw = canonicalAscii(rawOriginal)
        let normPractice = canonicalAscii(trimmed)
        if !normRaw.isEmpty && normRaw == normPractice { return false }
        if normalizedNative.trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
            == trimmed.precomposedStringWithCanonicalMapping
        {
            return false
        }
        return true
    }

    /// Returns true when `fullSentenceTranslation` is a genuine non-echo translation of
    /// `sourceSentence` suitable for enforcing Gate 3 context attestation. Blank outputs, missing
    /// values, or verbatim source echoes return false so stubs and untranslatable inputs degrade cleanly.
    public static func shouldEnforceContextAttestation(
        sourceSentence: String,
        fullSentenceTranslation: String?
    ) -> Bool {
        let sentence = fullSentenceTranslation?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let source = sourceSentence.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !sentence.isEmpty, !source.isEmpty else { return false }
        return source.precomposedStringWithCanonicalMapping.caseInsensitiveCompare(
            sentence.precomposedStringWithCanonicalMapping) != .orderedSame
    }

    private static let unspacedLanguages: Set<String> = ["ja", "zh", "th"]
    private static let arabicProclitics: [String] = [
        "وبال", "وكال", "ولل", "فبال", "فكال", "فلل", "وال", "فال", "بال", "كال", "لل", "ال", "و", "ف", "ب", "ل", "ك"
    ]
    private static let arabicVerbPrefixes: [String] = ["سا", "ست", "سي", "سن", "ا", "ت", "ي", "ن"]
    private static let hebrewProclitics: [String] = [
        "וה", "וב", "ול", "וכ", "ומ", "וש", "שה", "שב", "של", "כש", "מה", "לה", "בה", "כה",
        "ה", "ו", "ב", "ל", "כ", "מ", "ש", "א", "ת", "י", "נ"
    ]
    private static let hebrewSuffixes: [String] = [
        "יהמ", "יהנ", "יכמ", "יכנ", "ות", "ימ", "נו", "המ", "הנ", "כמ", "כנ", "י", "כ", "ו", "ה"
    ]
    private static let persianPrefixes: [String] = ["\u{0646}\u{0645}\u{064A}", "\u{0645}\u{064A}", "\u{0628}"]
    private static let swahiliSubjectPrefixes: [String] = [
        "ha", "si", "ni", "tu", "wa", "vi", "ki", "li", "zi", "ya", "pa", "ku", "u", "a", "m", "i"
    ]
    private static let swahiliTenseMarkers: [String] = ["na", "li", "ta", "me", "ka", "hu", "ki", "po", "ja", "si"]
    private static let swahiliObjectPrefixes: [String] = [
        "ni", "ku", "mu", "tu", "wa", "ki", "vi", "li", "ya", "zi", "pa", "m", "i", "u"
    ]
    private static let swahiliNounPrefixes: [String] = [
        "mw", "wa", "mi", "ch", "ki", "vy", "vi", "ny", "ji", "ma", "pa", "ku", "m", "n", "u"
    ]
    private static let swahiliVerbSuffixes: [String] = ["iwa", "ewa", "ia", "ea", "ni", "wa", "a"]
    private static let koreanParticles: Set<String> = [
        "에서", "으로", "에게", "한테", "까지", "부터", "처럼", "보다",
        "은", "는", "이", "가", "을", "를", "에", "의", "로", "도", "만", "와", "과", "께"
    ]
    private static let definitePrefixArticles: [String: [String]] = [
        "es": ["los ", "las ", "el ", "la "],
        "fr": ["les ", "le ", "la ", "l'"],
        "de": ["der ", "die ", "das ", "den ", "dem "],
        "it": ["gli ", "il ", "lo ", "la ", "le ", "i ", "l'"],
        "pt": ["os ", "as ", "o ", "a "],
        "nl": ["de ", "het "],
        "el": ["τον ", "την ", "του ", "της ", "το ", "η ", "ο "]
    ]
    private static let functionWords: Set<String> = [
        "a", "an", "the", "is", "are", "was", "were", "be", "been", "being", "am", "of",
        "to", "in", "on", "at", "for", "with", "by", "from", "as", "it", "this", "that",
        "these", "those", "i", "you", "he", "she", "we", "they", "me", "him", "her", "us",
        "them", "my", "your", "his", "its", "our", "their", "and", "or", "but", "if", "so",
        "not", "no", "do", "does", "did", "have", "has", "had", "can", "could", "will",
        "would", "should", "may", "might", "into", "about", "up", "out", "just",
        "el", "la", "los", "las", "un", "una", "de", "del", "en", "es", "y", "o", "que",
        "le", "les", "des", "du", "et", "est", "dans", "pour",
        "der", "die", "das", "ein", "eine", "und", "ist", "in", "zu", "von"
    ]

    /// Normalizes Arabic text for Gate 3 attestation by stripping harakat/tashkeel and tatweel,
    /// folding alef hamza/madda/wasl variants (`أ/إ/آ/ٱ -> ا`), and folding alef maqsura (`ى -> ي`).
    public static func normalizeArabicForAttestation(_ text: String) -> String {
        var out: [UInt16] = []
        out.reserveCapacity(text.utf16.count)
        for cu in text.utf16 {
            if cu == 0x0640 || (0x0610...0x061A).contains(cu) || (0x064B...0x065F).contains(cu) || cu == 0x0670
                || (0x06D6...0x06ED).contains(cu)
            {
                continue
            }
            switch cu {
            case 0x0623, 0x0625, 0x0622, 0x0671: out.append(0x0627)
            case 0x0649, 0x06CC, 0x06D2: out.append(0x064A)
            case 0x06A9: out.append(0x0643)
            case 0x06C0: out.append(0x0629)
            case 0x06C1: out.append(0x0647)
            default: out.append(cu)
            }
        }
        return String(decoding: out, as: UTF16.self)
    }

    /// Gate 3: verifies that an isolated word translation is contextually attested in the full
    /// sentence translation before allowing `NEW_WORD` vocabulary progression.
    public static func isContextuallyAttested(
        isolatedWordTranslation: String,
        fullSentenceTranslation: String,
        targetLanguage: String
    ) -> Bool {
        let word = isolatedWordTranslation.trimmingCharacters(in: .whitespacesAndNewlines)
        let sentence = fullSentenceTranslation.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !word.isEmpty, !sentence.isEmpty else { return false }
        let targetCode = RomanizedScriptShield.canonicalBase(targetLanguage)
        let locale = Locale(identifier: targetCode)
        let normWord = word.precomposedStringWithCanonicalMapping.lowercased(with: locale)
        let normSentence = sentence.precomposedStringWithCanonicalMapping.lowercased(with: locale)
        if unspacedLanguages.contains(targetCode) {
            if normSentence.contains(normWord) { return true }
        } else if containsAtWordBoundary(normWord, in: normSentence) {
            return true
        }

        if let scriptResult = checkLanguageSpecificAttestation(
            normWord: normWord, normSentence: normSentence, targetCode: targetCode)
        {
            return scriptResult
        }

        let wordTokens = extractContentTokens(normWord)
        let sentenceTokens = extractContentTokens(normSentence)
        guard let primary = wordTokens.max(by: { $0.unicodeScalars.count < $1.unicodeScalars.count }),
            !sentenceTokens.isEmpty
        else { return false }
        if sentenceTokens.contains(primary) { return true }
        return matchesStemOrKorean(
            primary: primary, normWord: normWord, sentenceTokens: sentenceTokens, targetCode: targetCode)
    }

    private static func checkLanguageSpecificAttestation(
        normWord: String, normSentence: String, targetCode: String
    ) -> Bool? {
        switch targetCode {
        case "ar": return isArabicContextuallyAttested(normWord: normWord, normSentence: normSentence)
        case "he": return isHebrewContextuallyAttested(normWord: normWord, normSentence: normSentence)
        case "fa", "ur", "ug":
            return isPersoArabicContextuallyAttested(
                normWord: normWord, normSentence: normSentence, targetCode: targetCode)
        case "el": return isGreekContextuallyAttested(normWord: normWord, normSentence: normSentence)
        case "sw": return isSwahiliContextuallyAttested(normWord: normWord, normSentence: normSentence)
        case "ja": return isJapaneseStemAttested(normWord: normWord, normSentence: normSentence) ? true : nil
        case "ko":
            let sentenceTokens = extractContentTokens(normSentence)
            return isKoreanNounOrVerbAttested(word: normWord, sentenceTokens: sentenceTokens) ? true : nil
        default: return nil
        }
    }

    private static func matchesStemOrKorean(
        primary: String, normWord: String, sentenceTokens: [String], targetCode: String
    ) -> Bool {
        let primaryScalars = primary.unicodeScalars.count
        if targetCode == "ko" {
            if isKoreanNounOrVerbAttested(word: normWord, sentenceTokens: sentenceTokens) { return true }
            if primaryScalars >= 2,
                sentenceTokens.contains(where: {
                    $0.hasPrefix(primary) && $0.unicodeScalars.count - primaryScalars <= 3
                })
            {
                return true
            }
        }
        guard primaryScalars >= 4 else { return false }
        let isNonLatin = isNonLatinLanguage(targetCode)
        let minStem = (isNonLatin && (4...5).contains(primaryScalars)) ? 3 : 4
        let stemLen = min(primaryScalars, max(minStem, (primaryScalars * 3) / 4))
        let stem = String(primary.unicodeScalars.prefix(stemLen))
        let maxDelta = (isNonLatin && stemLen == 3) ? 3 : 4
        return sentenceTokens.contains(where: {
            $0.hasPrefix(stem) && abs($0.unicodeScalars.count - primaryScalars) <= maxDelta
        })
    }

    private static let edgeSentencePunctuation: Set<Character> = [
        ".", ",", "!", "?", ";", ":", "،", "؟", "。", "！", "？", "؛"
    ]

    /// Strips leading and trailing whitespace and sentence punctuation (e.g. `"טוב."` -> `"טוב"`,
    /// `"nzuri,"` -> `"nzuri"`) from an isolated Shallow-mode word translation so sentence
    /// punctuation stays outside the highlighted target pill. Internal punctuation (e.g. `"don't"`,
    /// `"l'eau"`) is preserved; if stripping would empty the value, the trimmed input is returned.
    public static func stripEdgeSentencePunctuation(_ text: String) -> String {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "" }
        var start = trimmed.startIndex
        var end = trimmed.endIndex
        while start < end && (trimmed[start].isWhitespace || edgeSentencePunctuation.contains(trimmed[start])) {
            start = trimmed.index(after: start)
        }
        while end > start {
            let prev = trimmed.index(before: end)
            if trimmed[prev].isWhitespace || edgeSentencePunctuation.contains(trimmed[prev]) {
                end = prev
            } else {
                break
            }
        }
        guard start < end else { return trimmed }
        return String(trimmed[start..<end])
    }

    /// Aligns an isolated single-word/short-phrase translation's leading letter casing to the
    /// source token's casing so mid-sentence substitutions stay lowercase (e.g. `"tomorrow"` +
    /// `"Mañana"` -> `"mañana"`, `"live"` + `"En vivo"` -> `"en vivo"`), while preserving German
    /// capitalized nouns, ALL-CAPS acronyms (e.g. `"API"`), and non-cased scripts.
    public static func matchSourceCasing(
        source: String,
        translation: String,
        targetLanguage: String
    ) -> String {
        guard !source.isEmpty, !translation.isEmpty else { return translation }
        let sourceLetters = source.unicodeScalars.filter { CharacterSet.letters.contains($0) }
        let targetLetters = translation.unicodeScalars.filter { CharacterSet.letters.contains($0) }
        guard !sourceLetters.isEmpty, !targetLetters.isEmpty else { return translation }
        // Skip non-cased scripts (Arabic, Hebrew, CJK, Kana, Hangul, Devanagari, Thai, etc.).
        let hasCasedTarget = targetLetters.contains {
            let s = String($0)
            return s.lowercased() != s.uppercased()
        }
        guard hasCasedTarget else { return translation }
        let locale = Locale(identifier: targetLanguage)
        let sourceAllUpper =
            sourceLetters.count >= 2
            && sourceLetters.allSatisfy {
                let s = String($0)
                return s.lowercased() != s.uppercased() && s == s.uppercased()
            }
        if sourceAllUpper {
            return translation.uppercased(with: locale)
        }
        guard let firstSourceChar = source.first(where: { $0.isLetter }),
            let firstTargetIdx = translation.firstIndex(where: { $0.isLetter })
        else {
            return translation
        }
        let firstSourceScalar = String(firstSourceChar)
        let sourceIsUpper =
            firstSourceScalar.lowercased() != firstSourceScalar.uppercased()
            && firstSourceScalar == firstSourceScalar.uppercased()
        let sourceIsLower =
            firstSourceScalar.lowercased() != firstSourceScalar.uppercased()
            && firstSourceScalar == firstSourceScalar.lowercased()
        let firstTargetChar = translation[firstTargetIdx]
        let firstTargetStr = String(firstTargetChar)
        let isEnglishSingularI =
            sourceLetters.count == 1
            && firstSourceScalar == "I"
            && RomanizedScriptShield.canonicalBase(targetLanguage) != "en"
        if sourceIsUpper && !isEnglishSingularI {
            let upperFirst = firstTargetStr.uppercased(with: locale)
            guard upperFirst != firstTargetStr else { return translation }
            var out = translation
            out.replaceSubrange(firstTargetIdx...firstTargetIdx, with: upperFirst)
            return out
        }
        if sourceIsLower {
            // Preserve German noun capitalization (e.g. "coffee" -> "Kaffee").
            if RomanizedScriptShield.canonicalBase(targetLanguage) == "de" {
                return translation
            }
            // Preserve all-uppercase acronyms (e.g. "API", "TV", "Wi-Fi" first token).
            let firstWord = translation[firstTargetIdx...].prefix(while: { $0.isLetter })
            let isAcronym =
                firstWord.count >= 2
                && firstWord.allSatisfy {
                    let s = String($0)
                    return s.lowercased() != s.uppercased() && s == s.uppercased()
                }
            if isAcronym { return translation }
            let lowerFirst = firstTargetStr.lowercased(with: locale)
            guard lowerFirst != firstTargetStr else { return translation }
            var out = translation
            out.replaceSubrange(firstTargetIdx...firstTargetIdx, with: lowerFirst)
            return out
        }
        return translation
    }

    /// Strips a redundant leading definite article when the preceding source token is `"the"`.
    public static func stripRedundantLeadingArticle(
        sourcePrefix: String,
        translation: String,
        targetLanguage: String
    ) -> String {
        let trimmed = translation.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return translation }
        let ns = sourcePrefix as NSString
        guard let last = letterRegex.matches(in: sourcePrefix, range: NSRange(location: 0, length: ns.length)).last
        else { return translation }
        guard ns.substring(with: last.range).lowercased() == "the" else { return translation }
        let targetCode = RomanizedScriptShield.canonicalBase(targetLanguage)
        switch targetCode {
        case "ar":
            if trimmed.hasPrefix("ال"), trimmed.count >= 4 { return String(trimmed.dropFirst(2)) }
        case "he":
            if trimmed.hasPrefix("ה"), trimmed.count >= 3 { return String(trimmed.dropFirst(1)) }
        default:
            let lower = trimmed.lowercased(with: Locale(identifier: targetCode))
            for prefix in definitePrefixArticles[targetCode] ?? [] {
                if lower.hasPrefix(prefix), trimmed.count > prefix.count + 1 {
                    return String(trimmed.dropFirst(prefix.count))
                }
            }
        }
        return translation
    }

    /// Returns true for common closed-class function words so content words are introduced first.
    public static func isLowPriorityFunctionWord(_ word: String, language: String) -> Bool {
        let norm = word.trimmingCharacters(in: .whitespacesAndNewlines)
            .precomposedStringWithCanonicalMapping
            .lowercased(with: Locale(identifier: RomanizedScriptShield.canonicalBase(language)))
        return functionWords.contains(norm)
    }

    private static func isHebrewContextuallyAttested(normWord: String, normSentence: String) -> Bool {
        let heWord = normalizeHebrewForAttestation(normWord)
        let heSentence = normalizeHebrewForAttestation(normSentence)
        guard !heWord.isEmpty, !heSentence.isEmpty else { return false }
        if containsAtWordBoundary(heWord, in: heSentence) { return true }
        let wordTokens = extractContentTokens(heWord)
        let sentenceTokens = extractContentTokens(heSentence)
        guard let primary = wordTokens.max(by: { $0.count < $1.count }) else { return false }
        if sentenceTokens.contains(primary) { return true }
        let wordStems = hebrewCandidateStems(primary)
        for candidate in sentenceTokens {
            let sentStems = hebrewCandidateStems(candidate)
            if !wordStems.isDisjoint(with: sentStems) { return true }
        }
        return false
    }

    private static func normalizeHebrewForAttestation(_ text: String) -> String {
        var out: [UInt16] = []
        out.reserveCapacity(text.utf16.count)
        for cu in text.utf16 {
            if (0x0591...0x05C7).contains(cu) { continue }
            switch cu {
            case 0x05DA: out.append(0x05DB)
            case 0x05DD: out.append(0x05DE)
            case 0x05DF: out.append(0x05E0)
            case 0x05E3: out.append(0x05E4)
            case 0x05E5: out.append(0x05E6)
            default: out.append(cu)
            }
        }
        return String(decoding: out, as: UTF16.self)
    }

    private static func hebrewCandidateStems(_ token: String) -> Set<String> {
        var bases: Set<String> = [token]
        for prefix in hebrewProclitics where token.hasPrefix(prefix) && token.count - prefix.count >= 3 {
            bases.insert(String(token.dropFirst(prefix.count)))
        }
        var expanded = bases
        for b in bases {
            for suffix in hebrewSuffixes where b.hasSuffix(suffix) && b.count - suffix.count >= 3 {
                expanded.insert(String(b.dropLast(suffix.count)))
            }
        }
        return expanded
    }

    private static func isPersoArabicContextuallyAttested(
        normWord: String, normSentence: String, targetCode: String
    ) -> Bool {
        var w = normalizeArabicForAttestation(normWord).replacingOccurrences(of: "\u{200C}", with: "")
        var s = normalizeArabicForAttestation(normSentence).replacingOccurrences(of: "\u{200C}", with: "")
        if targetCode == "ur" {
            w = w.replacingOccurrences(of: "\u{06BE}", with: "\u{0647}")
            s = s.replacingOccurrences(of: "\u{06BE}", with: "\u{0647}")
        }
        guard !w.isEmpty, !s.isEmpty else { return false }
        if containsAtWordBoundary(w, in: s) { return true }
        let wordTokens = extractContentTokens(w)
        let sentenceTokens = extractContentTokens(s)
        guard let primary = wordTokens.max(by: { $0.count < $1.count }) else { return false }
        if sentenceTokens.contains(primary) { return true }
        let wordStems = persoArabicStems(primary, targetCode: targetCode)
        for candidate in sentenceTokens {
            let sentStems = persoArabicStems(candidate, targetCode: targetCode)
            for ws in wordStems {
                for ss in sentStems where arabicStemsMatch(ws, ss) { return true }
            }
        }
        return false
    }

    private static func persoArabicStems(_ token: String, targetCode: String) -> Set<String> {
        var out: Set<String> = [token]
        if targetCode == "fa" {
            for prefix in persianPrefixes where token.hasPrefix(prefix) && token.count - prefix.count >= 3 {
                out.insert(String(token.dropFirst(prefix.count)))
            }
        }
        return out
    }

    private static func isGreekContextuallyAttested(normWord: String, normSentence: String) -> Bool {
        let gWord = normalizeGreekForAttestation(normWord)
        let gSentence = normalizeGreekForAttestation(normSentence)
        guard !gWord.isEmpty, !gSentence.isEmpty else { return false }
        if containsAtWordBoundary(gWord, in: gSentence) { return true }
        let wordTokens = extractContentTokens(gWord)
        let sentenceTokens = extractContentTokens(gSentence)
        guard let primary = wordTokens.max(by: { $0.count < $1.count }) else { return false }
        if sentenceTokens.contains(primary) { return true }
        if primary.count >= 4 {
            let stemLen = max(3, (primary.count * 3) / 4)
            let stem = String(primary.prefix(stemLen))
            return sentenceTokens.contains(where: { $0.hasPrefix(stem) && abs($0.count - primary.count) <= 4 })
        }
        return false
    }

    private static func normalizeGreekForAttestation(_ text: String) -> String {
        let decomposed = text.decomposedStringWithCanonicalMapping
        var out = ""
        out.reserveCapacity(decomposed.count)
        for scalar in decomposed.unicodeScalars {
            if (0x0300...0x036F).contains(scalar.value) { continue }
            if scalar.value == 0x03C2 {
                out.append("σ")
            } else {
                out.unicodeScalars.append(scalar)
            }
        }
        return out
    }

    private static func isSwahiliContextuallyAttested(normWord: String, normSentence: String) -> Bool {
        let wordTokens = extractContentTokens(normWord)
        let sentenceTokens = extractContentTokens(normSentence)
        guard let primary = wordTokens.max(by: { $0.count < $1.count }) else { return false }
        if sentenceTokens.contains(primary) { return true }
        let wordRoots = swahiliRootStems(primary)
        for candidate in sentenceTokens {
            if !wordRoots.isDisjoint(with: swahiliRootStems(candidate)) { return true }
        }
        return false
    }

    private static func swahiliRootStems(_ token: String) -> Set<String> {
        var stems: Set<String> = [token]
        func addIfRoot(_ s: String) {
            if s.count >= 3 { stems.insert(s) }
        }
        if token.hasPrefix("ku") || token.hasPrefix("kw") { addIfRoot(String(token.dropFirst(2))) }
        for subj in swahiliSubjectPrefixes where token.hasPrefix(subj) {
            let afterSubj = String(token.dropFirst(subj.count))
            addIfRoot(afterSubj)
            for tense in swahiliTenseMarkers where afterSubj.hasPrefix(tense) {
                let afterTense = String(afterSubj.dropFirst(tense.count))
                addIfRoot(afterTense)
                for obj in swahiliObjectPrefixes where afterTense.hasPrefix(obj) {
                    addIfRoot(String(afterTense.dropFirst(obj.count)))
                }
            }
        }
        for prefix in swahiliNounPrefixes where token.hasPrefix(prefix) {
            addIfRoot(String(token.dropFirst(prefix.count)))
        }
        var withSuffixes = stems
        for s in stems {
            for suf in swahiliVerbSuffixes where s.hasSuffix(suf) && s.count - suf.count >= 3 {
                withSuffixes.insert(String(s.dropLast(suf.count)))
            }
        }
        return withSuffixes
    }

    private static func isKoreanNounOrVerbAttested(word: String, sentenceTokens: [String]) -> Bool {
        if word.unicodeScalars.count == 1, let s = word.unicodeScalars.first, (0xAC00...0xD7A3).contains(s.value) {
            return sentenceTokens.contains { token in
                token == word
                    || (token.hasPrefix(word) && koreanParticles.contains(String(token.dropFirst(word.count))))
            }
        }
        if word.unicodeScalars.count >= 2 && word.hasSuffix("다") {
            let stem = String(word.dropLast())
            if !stem.isEmpty && sentenceTokens.contains(where: { $0.hasPrefix(stem) }) { return true }
        }
        return false
    }

    private static func isJapaneseStemAttested(normWord: String, normSentence: String) -> Bool {
        var kanjiPrefix = ""
        for scalar in normWord.unicodeScalars {
            let v = scalar.value
            if (0x4E00...0x9FFF).contains(v) || (0x3400...0x4DBF).contains(v) {
                kanjiPrefix.unicodeScalars.append(scalar)
            } else {
                break
            }
        }
        guard !kanjiPrefix.isEmpty, kanjiPrefix != normWord, let found = normSentence.range(of: kanjiPrefix) else {
            return false
        }
        guard found.upperBound < normSentence.endIndex,
            let nextScalar = normSentence[found.upperBound...].unicodeScalars.first
        else { return false }
        return (0x3041...0x309F).contains(nextScalar.value)
    }

    private static func isArabicContextuallyAttested(normWord: String, normSentence: String) -> Bool {
        let arWord = normalizeArabicForAttestation(normWord)
        let arSentence = normalizeArabicForAttestation(normSentence)
        guard !arWord.isEmpty, !arSentence.isEmpty else { return false }
        if containsAtWordBoundary(arWord, in: arSentence) { return true }

        let wordTokens = extractContentTokens(arWord)
        let sentenceTokens = extractContentTokens(arSentence)
        guard let primary = wordTokens.max(by: { $0.count < $1.count }), !sentenceTokens.isEmpty else { return false }
        if sentenceTokens.contains(primary) { return true }

        let wordNounStems = arabicProcliticStems(primary)
        let wordVerbStems = arabicVerbStems(primary)
        for candidate in sentenceTokens {
            let sentNounStems = arabicProcliticStems(candidate)
            for ws in wordNounStems {
                for ss in sentNounStems where arabicStemsMatch(ws, ss) { return true }
            }
            let sentVerbStems = arabicVerbStems(candidate)
            for ws in wordVerbStems {
                for ss in sentVerbStems where arabicStemsMatch(ws, ss) { return true }
            }
        }
        return false
    }

    private static func arabicProcliticStems(_ token: String) -> [String] {
        var out = [token]
        for prefix in arabicProclitics where token.hasPrefix(prefix) && token.count - prefix.count >= 3 {
            out.append(String(token.dropFirst(prefix.count)))
        }
        return out
    }

    private static func arabicVerbStems(_ token: String) -> [String] {
        var out = [token]
        guard !token.hasPrefix("ال") else { return out }
        for prefix in arabicVerbPrefixes where token.hasPrefix(prefix) && token.count - prefix.count >= 3 {
            out.append(String(token.dropFirst(prefix.count)))
        }
        return out
    }

    private static func arabicStemsMatch(_ a: String, _ b: String) -> Bool {
        if a == b { return true }
        if canonicalFinalTaa(a) == canonicalFinalTaa(b) { return true }
        let (shorter, longer) = a.count <= b.count ? (a, b) : (b, a)
        guard longer.count - shorter.count <= 3 else { return false }
        if shorter.count >= 3 && longer.hasPrefix(shorter) { return true }
        if shorter.hasSuffix("\u{0629}") || shorter.hasSuffix("\u{0647}") {
            let stripped = String(shorter.dropLast())
            let withTaa = stripped + "\u{062A}"
            if withTaa.count >= 3 && longer.hasPrefix(withTaa) { return true }
            if stripped.count >= 3 && longer.hasPrefix(stripped) && longer.count - stripped.count <= 3 {
                return true
            }
        }
        return false
    }

    private static func canonicalFinalTaa(_ token: String) -> String {
        if token.hasSuffix("\u{0629}") || token.hasSuffix("\u{0647}") {
            return String(token.dropLast()) + "\u{0629}"
        }
        return token
    }

    private static let letterRegex = try! NSRegularExpression(pattern: #"(?:[\p{L}\p{M}])+"#)

    private static func isWordCharacter(_ character: Character) -> Bool {
        character.unicodeScalars.contains {
            CharacterSet.letters.contains($0) || CharacterSet.decimalDigits.contains($0)
                || CharacterSet.nonBaseCharacters.contains($0)
        }
    }

    private static func containsAtWordBoundary(_ needle: String, in haystack: String) -> Bool {
        guard !needle.isEmpty else { return false }
        var searchStart = haystack.startIndex
        while searchStart < haystack.endIndex,
            let range = haystack.range(of: needle, range: searchStart..<haystack.endIndex)
        {
            let leadingOK =
                range.lowerBound == haystack.startIndex
                || !isWordCharacter(haystack[haystack.index(before: range.lowerBound)])
            let trailingOK =
                range.upperBound == haystack.endIndex
                || !isWordCharacter(haystack[range.upperBound])
            if leadingOK && trailingOK { return true }
            searchStart = haystack.index(after: range.lowerBound)
        }
        return false
    }

    private static func extractContentTokens(_ text: String) -> [String] {
        let ns = text as NSString
        return letterRegex.matches(in: text, range: NSRange(location: 0, length: ns.length))
            .map { ns.substring(with: $0.range) }
            .filter { $0.count >= 2 }
    }

    private static func isAsciiAlphanumeric(_ scalar: UnicodeScalar) -> Bool {
        let v = scalar.value
        return (0x0061...0x007A).contains(v) || (0x0030...0x0039).contains(v)
    }

    private static func canonicalAscii(_ text: String) -> String {
        text.lowercased().unicodeScalars.map {
            isAsciiAlphanumeric($0) ? String($0) : " "
        }.joined().split(separator: " ").joined(separator: " ")
    }
}
