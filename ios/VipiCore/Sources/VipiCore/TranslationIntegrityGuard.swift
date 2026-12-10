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

        let wordTokens = extractContentTokens(normWord)
        let sentenceTokens = extractContentTokens(normSentence)
        guard let primary = wordTokens.max(by: { $0.count < $1.count }), !sentenceTokens.isEmpty else { return false }
        if sentenceTokens.contains(primary) { return true }
        if targetCode == "ko",
            sentenceTokens.contains(where: { $0.hasPrefix(primary) && $0.count - primary.count <= 3 })
        {
            return true
        }
        if primary.count >= 4 {
            let stemLen = max(4, (primary.count * 3) / 4)
            let stem = String(primary.prefix(stemLen))
            if sentenceTokens.contains(where: { $0.hasPrefix(stem) && abs($0.count - primary.count) <= 4 }) {
                return true
            }
        }
        return false
    }

    private static let letterRegex = try! NSRegularExpression(pattern: #"\p{L}+"#)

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
