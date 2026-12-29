import Foundation
import NaturalLanguage
import VipiCore

enum ScriptKind: Hashable {
    case latin, arabic, cyrillic, devanagari, bengali, gujarati, kannada, malayalam, tamil, telugu, greek, hebrew,
        georgian, hangul, kana, han, thai, other

    static func of(_ scalar: Unicode.Scalar) -> ScriptKind? {
        guard CharacterSet.letters.contains(scalar) else { return nil }
        switch scalar.value {
        case 0x0041...0x024F, 0x1E00...0x1EFF, 0x2C60...0x2C7F, 0xA720...0xA7FF:
            return .latin
        case 0x0370...0x03FF, 0x1F00...0x1FFF:
            return .greek
        case 0x0400...0x052F, 0x2DE0...0x2DFF, 0xA640...0xA69F:
            return .cyrillic
        case 0x0590...0x05FF, 0xFB1D...0xFB4F:
            return .hebrew
        case 0x0600...0x06FF, 0x0750...0x077F, 0x08A0...0x08FF, 0xFB50...0xFDFF, 0xFE70...0xFEFF:
            return .arabic
        case 0x0900...0x097F:
            return .devanagari
        case 0x0980...0x09FF:
            return .bengali
        case 0x0A80...0x0AFF:
            return .gujarati
        case 0x0B80...0x0BFF:
            return .tamil
        case 0x0C00...0x0C7F:
            return .telugu
        case 0x0C80...0x0CFF:
            return .kannada
        case 0x0D00...0x0D7F:
            return .malayalam
        case 0x0E00...0x0E7F:
            return .thai
        case 0x10A0...0x10FF, 0x2D00...0x2D2F:
            return .georgian
        case 0x1100...0x11FF, 0x3130...0x318F, 0xA960...0xA97F, 0xAC00...0xD7AF, 0xD7B0...0xD7FF:
            return .hangul
        case 0x3040...0x309F, 0x30A0...0x30FF, 0x31F0...0x31FF, 0xFF65...0xFF9F:
            return .kana
        case 0x3400...0x4DBF, 0x4E00...0x9FFF, 0xF900...0xFAFF, 0x20000...0x2A6DF:
            return .han
        default:
            return .other
        }
    }

    static func primary(for language: String) -> ScriptKind {
        switch LocalLanguageCatalog.canonicalCode(language) {
        case "ar", "fa", "ur", "ug": return .arabic
        case "ru", "uk", "bg", "be", "mk", "sr": return .cyrillic
        case "hi", "mr": return .devanagari
        case "bn": return .bengali
        case "gu": return .gujarati
        case "kn": return .kannada
        case "ml": return .malayalam
        case "ta": return .tamil
        case "te": return .telugu
        case "el": return .greek
        case "he": return .hebrew
        case "ka": return .georgian
        case "ko": return .hangul
        case "ja": return .kana
        case "zh": return .han
        case "th": return .thai
        default: return .latin
        }
    }

    static func hasDistinctScripts(source: String, target: String) -> Bool {
        let s = LocalLanguageCatalog.canonicalCode(source)
        let t = LocalLanguageCatalog.canonicalCode(target)
        if Set([s, t]) == ["zh", "ja"] { return false }
        return primary(for: s) != primary(for: t)
    }

    static func containsLetters(_ text: String, matching language: String) -> Bool {
        let canonical = LocalLanguageCatalog.canonicalCode(language)
        if canonical == "ja" {
            return text.unicodeScalars.contains {
                let kind = of($0)
                return kind == .kana || kind == .han
            }
        }
        let target = primary(for: canonical)
        return text.unicodeScalars.contains { of($0) == target }
    }

    static func containsNonLatinLetters(_ text: String) -> Bool {
        text.unicodeScalars.contains {
            guard let kind = of($0) else { return false }
            return kind != .latin
        }
    }

    static func containsAnyLetter(_ text: String) -> Bool {
        text.unicodeScalars.contains { of($0) != nil }
    }
}

struct SentenceSpan: Sendable {
    let range: Range<String.Index>
    let text: String
}

/// Native classification is advisory: the caller falls back to the configured
/// source whenever this device cannot identify short or ambiguous text.
/// Runs CLD3, `NLLanguageRecognizer`, and `NLTokenizer` off `@MainActor`.
final class MessageLanguage: Sendable {
    private let slangPackProvider: @Sendable (String) -> Vsl1PackReader?
    private let installedSlangLanguagesProvider: @Sendable () -> [String]

    init(
        slangPackProvider: @escaping @Sendable (String) -> Vsl1PackReader? = {
            SlangPackLookupProvider.shared.reader(for: $0)
        },
        installedSlangLanguagesProvider: @escaping @Sendable () -> [String] = {
            SlangPackLookupProvider.shared.installedLanguages()
        }
    ) {
        self.slangPackProvider = slangPackProvider
        self.installedSlangLanguagesProvider = installedSlangLanguagesProvider
    }

    /// Languages absent from Apple's `NLLanguageRecognizer` where Apache-2.0 CLD3 prevents
    /// high-confidence cross-linguistic misrouting (e.g., `sw -> id`, `tl -> id`, `af -> nl`).
    private static let nlBlindCodes: Set<String> = [
        "af", "az", "be", "bs", "cy", "eo", "et", "eu", "ga", "gl",
        "ht", "lt", "lv", "mk", "mt", "sl", "sq", "sr", "sw", "tl", "ug"
    ]

    /// Unique Uyghur Arabic-script vowels/consonants (`ۆ`, `ۈ`, `ې`, `ڭ`, `ھ`, `ۇ`, `ە`)
    /// distinguishing Uyghur (`ug`) from Arabic/Persian/Urdu without extra CLD3 weights.
    private static let uyghurDistinctScalars: Set<UInt32> = [
        0x06C6, 0x06C7, 0x06C8, 0x06CB, 0x06D0, 0x06D5, 0x06AD
    ]

    /// Returns raw BCP-47 language hypotheses (including `-Latn` Romanized tags such as `hi-Latn`,
    /// `ru-Latn`, `el-Latn`, `bg-Latn`, `ja-Latn`, `zh-Latn`) from on-device Apache-2.0 CLD3
    /// before any base-code stripping.
    func identifyRawHypotheses(_ text: String) async -> [(String, Double)] {
        await Task.detached(priority: .userInitiated) {
            Self.identifyRawHypothesesSync(text)
        }.value
    }

    static func identifyRawHypothesesSync(_ text: String) -> [(String, Double)] {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.utf8.count <= 32_768 else { return [] }
        return BergamotNative.identifyCLD3(trimmed, maxResults: 5)
            .filter { $0.probability >= 0.01 }
            .map { ($0.language, $0.probability) }
    }

    /// Evaluates whether `text` is Romanized (`-Latn`) using both on-device Apache-2.0 CLD3
    /// raw tags and the deterministic `RomanizedScriptShield`.
    func assessRomanized(_ text: String, source: String, target: String) async -> RomanizedAssessment? {
        await Task.detached(priority: .userInitiated) {
            let raw = Self.identifyRawHypothesesSync(text)
            return RomanizedScriptShield.assess(text, rawHypotheses: raw, source: source, target: target)
        }.value
    }

    func identify(_ text: String, automatic: Bool = false) async throws -> String? {
        try Task.checkCancellation()
        return try await Task.detached(priority: .userInitiated) {
            try Self.identifySync(text)
        }.value
    }

    static func identifySync(_ text: String) throws -> String? {
        try Task.checkCancellation()
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, text.utf8.count <= 32_768 else {
            return nil
        }
        let cld3 = BergamotNative.identifyCLD3(trimmed, maxResults: 5)
        let raw = cld3.filter { $0.probability >= 0.01 }.map { ($0.language, $0.probability) }
        if RomanizedScriptShield.assess(text, rawHypotheses: raw) != nil {
            return nil
        }
        if Self.looksLikeUyghur(trimmed) {
            return "ug"
        }
        if let top = cld3.first, top.isReliable, top.probability >= 0.80, !top.language.contains("-Latn") {
            let canonical = LocalLanguageCatalog.canonicalCode(top.language)
            if Self.nlBlindCodes.contains(canonical) {
                return canonical
            }
        }
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(text)
        try Task.checkCancellation()
        if let code = recognizer.dominantLanguage?.rawValue {
            return LocalLanguageCatalog.canonicalCode(code)
        }
        if let top = cld3.first, top.isReliable, !top.language.contains("-Latn") {
            return LocalLanguageCatalog.canonicalCode(top.language)
        }
        return nil
    }

    private static func looksLikeUyghur(_ text: String) -> Bool {
        var arabicLetters = 0
        var uyghurMarkers = 0
        for scalar in text.unicodeScalars {
            if ScriptKind.of(scalar) == .arabic {
                arabicLetters += 1
                if uyghurDistinctScalars.contains(scalar.value) {
                    uyghurMarkers += 1
                }
            }
        }
        return arabicLetters >= 3 && uyghurMarkers >= 2
    }

    func matchesShortTarget(_ text: String, target: String, source: String? = nil) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.utf8.count <= 32_768 else { return false }
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(trimmed)
        let targetCode = LocalLanguageCatalog.canonicalCode(target)
        let sourceCode = source.map(LocalLanguageCatalog.canonicalCode)
        let distinctScript = ScriptKind.containsNonLatinLetters(trimmed)
        if let sourceCode, ScriptKind.hasDistinctScripts(source: sourceCode, target: targetCode) {
            let hasSourceScript = ScriptKind.containsLetters(trimmed, matching: sourceCode)
            let hasTargetScript = ScriptKind.containsLetters(trimmed, matching: targetCode)
            if hasSourceScript && hasTargetScript { return false }
        }
        let hypotheses = recognizer.languageHypotheses(withMaximum: 4)
        var targetScore = 0.0
        var sourceScore = 0.0
        for (language, score) in hypotheses {
            let code = LocalLanguageCatalog.canonicalCode(language.rawValue)
            if code == targetCode { targetScore = max(targetScore, score) }
            if let sourceCode, code == sourceCode { sourceScore = max(sourceScore, score) }
        }
        if let dominant = recognizer.dominantLanguage?.rawValue,
            LocalLanguageCatalog.canonicalCode(dominant) == targetCode,
            distinctScript,
            sourceScore < 0.15
        {
            return true
        }
        if sourceCode != nil, sourceScore >= 0.20, !distinctScript {
            return false
        }
        let hasDiacritic = trimmed.unicodeScalars.contains { !$0.isASCII && CharacterSet.letters.contains($0) }
        let threshold = (hasDiacritic || distinctScript) ? 0.35 : 0.45
        if targetScore < threshold { return false }
        if sourceCode != nil && !distinctScript && targetScore <= sourceScore + 0.15 { return false }
        return true
    }

    static func sentenceSpans(in text: String) -> [SentenceSpan] {
        guard !text.isEmpty else { return [] }
        var spans: [SentenceSpan] = []
        var lineStart = text.startIndex
        func appendSentences(in range: Range<String.Index>) {
            let tokenizer = NLTokenizer(unit: .sentence)
            tokenizer.string = text
            var count = 0
            func appendTrimmed(_ r: Range<String.Index>) {
                var s = r.lowerBound, e = r.upperBound
                while s < e && text[s].isWhitespace { s = text.index(after: s) }
                while e > s && text[text.index(before: e)].isWhitespace { e = text.index(before: e) }
                if s < e {
                    spans.append(SentenceSpan(range: s..<e, text: String(text[s..<e])))
                    count += 1
                }
            }
            tokenizer.enumerateTokens(in: range) { sentenceRange, _ in
                appendTrimmed(sentenceRange)
                return true
            }
            if count == 0 {
                appendTrimmed(range)
            }
        }
        var cursor = text.startIndex
        while cursor < text.endIndex {
            if text[cursor].isNewline {
                if lineStart < cursor { appendSentences(in: lineStart..<cursor) }
                while cursor < text.endIndex && text[cursor].isNewline {
                    cursor = text.index(after: cursor)
                }
                lineStart = cursor
            } else {
                cursor = text.index(after: cursor)
            }
        }
        if lineStart < text.endIndex { appendSentences(in: lineStart..<text.endIndex) }
        return spans.isEmpty ? [SentenceSpan(range: text.startIndex..<text.endIndex, text: text)] : spans
    }

    private func corroboratedThirdLanguage(
        _ trimmed: String, best: String, bestScore: Double, competingScore: Double, words: Int
    ) -> String? {
        // Require long text + overwhelming NL confidence + reliable CLD3 agreement before ever
        // classifying Latin text into an unsolicited third language (prevents hr/id/fi/it prompts).
        guard words >= 6, bestScore >= 0.90, bestScore > competingScore + 0.45 else { return nil }
        let cld3 = BergamotNative.identifyCLD3(trimmed, maxResults: 3)
        guard let top = cld3.first, top.isReliable, top.probability >= 0.90,
            !top.language.contains("-Latn"),
            LocalLanguageCatalog.canonicalCode(top.language) == best
        else { return nil }
        return best
    }

    private func cld3PairMatch(_ trimmed: String, sourceCode: String, targetCode: String) -> String? {
        guard Self.nlBlindCodes.contains(sourceCode) || Self.nlBlindCodes.contains(targetCode) else { return nil }
        let cld3 = BergamotNative.identifyCLD3(trimmed, maxResults: 5)
        guard let top = cld3.first, !top.language.contains("-Latn") else { return nil }
        let topCode = LocalLanguageCatalog.canonicalCode(top.language)
        if (topCode == targetCode || topCode == sourceCode) && top.isReliable && top.probability >= 0.70 {
            return topCode
        }
        return cld3.first {
            !$0.language.contains("-Latn") && $0.isReliable && $0.probability >= 0.65
                && [sourceCode, targetCode].contains(LocalLanguageCatalog.canonicalCode($0.language))
        }.map { LocalLanguageCatalog.canonicalCode($0.language) }
    }

    private func nlStrongThirdLanguage(
        _ trimmed: String, excluded: Set<String>, competingCodes: [String], words: Int
    ) -> String? {
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(trimmed)
        let hyps = recognizer.languageHypotheses(withMaximum: 4)
        guard let best = recognizer.dominantLanguage.map({ LocalLanguageCatalog.canonicalCode($0.rawValue) }),
            !excluded.contains(best), LocalLanguageCatalog.codes.contains(best)
        else { return nil }
        let bestScore = hyps.first { LocalLanguageCatalog.canonicalCode($0.key.rawValue) == best }?.value ?? 0
        let competing =
            competingCodes.map { code in
                hyps.first { LocalLanguageCatalog.canonicalCode($0.key.rawValue) == code }?.value ?? 0
            }.max() ?? 0
        return corroboratedThirdLanguage(
            trimmed, best: best, bestScore: bestScore, competingScore: competing, words: words)
    }

    private func slangLanguageHint(_ trimmed: String, sourceCode: String, targetCode: String) -> String? {
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(trimmed)
        let dominant = recognizer.dominantLanguage.map { LocalLanguageCatalog.canonicalCode($0.rawValue) }
        let hyps = recognizer.languageHypotheses(withMaximum: 4)
        let confidence =
            dominant.flatMap { dom in
                hyps.first { LocalLanguageCatalog.canonicalCode($0.key.rawValue) == dom }?.value
            } ?? 0.0
        return SlangTranslationAugmenter.resolveSourceLanguageHint(
            text: trimmed,
            knownLang: sourceCode,
            targetLang: targetCode,
            predictedLang: dominant,
            predictedConfidence: confidence,
            installedLanguages: installedSlangLanguagesProvider(),
            packProvider: slangPackProvider
        )
    }

    func classifySegment(
        _ segment: String, source: String, target: String,
        customIdentify: (@MainActor (String) async throws -> String?)? = nil
    ) async -> String {
        let trimmed = segment.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, ScriptKind.containsAnyLetter(trimmed) else { return source }
        let sourceCode = LocalLanguageCatalog.canonicalCode(source)
        let targetCode = LocalLanguageCatalog.canonicalCode(target)
        let distinctScripts = ScriptKind.hasDistinctScripts(source: sourceCode, target: targetCode)
        let hasSourceScript = ScriptKind.containsLetters(trimmed, matching: sourceCode)
        let hasTargetScript = ScriptKind.containsLetters(trimmed, matching: targetCode)
        let hasNonLatin = ScriptKind.containsNonLatinLetters(trimmed)

        func tokenCount(language: String) -> Int {
            let tokenizer = NLTokenizer(unit: .word)
            tokenizer.string = trimmed
            tokenizer.setLanguage(NLLanguage(rawValue: language))
            var count = 0
            tokenizer.enumerateTokens(in: trimmed.startIndex..<trimmed.endIndex) { range, _ in
                if trimmed[range].unicodeScalars.contains(where: CharacterSet.letters.contains) {
                    count += 1
                }
                return count < 8
            }
            return count
        }

        if distinctScripts {
            if hasSourceScript && hasTargetScript { return sourceCode }
            if hasTargetScript && !hasSourceScript {
                if targetCode == "ug", Self.looksLikeUyghur(trimmed) { return "ug" }
                let targetTokens = tokenCount(language: targetCode)
                if customIdentify == nil {
                    if let matched = cld3PairMatch(trimmed, sourceCode: sourceCode, targetCode: targetCode) {
                        return matched
                    }
                    if matchesShortTarget(trimmed, target: targetCode, source: sourceCode) { return targetCode }
                    if hasNonLatin { return targetCode }
                    if !hasNonLatin && targetTokens < 3 {
                        let recognizer = NLLanguageRecognizer()
                        recognizer.processString(trimmed)
                        let dominant = recognizer.dominantLanguage.map {
                            LocalLanguageCatalog.canonicalCode($0.rawValue)
                        }
                        if dominant == nil || dominant == targetCode { return targetCode }
                    }
                    if targetTokens >= 3, !hasNonLatin {
                        if let confirmed = nlStrongThirdLanguage(
                            trimmed, excluded: [sourceCode, targetCode], competingCodes: [targetCode],
                            words: targetTokens)
                        {
                            return confirmed
                        }
                        let recognizer = NLLanguageRecognizer()
                        recognizer.processString(trimmed)
                        if recognizer.dominantLanguage.map({ LocalLanguageCatalog.canonicalCode($0.rawValue) })
                            == targetCode
                        {
                            return targetCode
                        }
                    }
                    if let hinted = slangLanguageHint(trimmed, sourceCode: sourceCode, targetCode: targetCode) {
                        return hinted
                    }
                    return sourceCode
                } else {
                    let cand = (try? await customIdentify?(trimmed)).map(LocalLanguageCatalog.canonicalCode)
                    if cand == targetCode { return targetCode }
                    if let cand, cand != sourceCode, LocalLanguageCatalog.codes.contains(cand), targetTokens >= 3 {
                        return cand
                    }
                    return cand == nil ? sourceCode : targetCode
                }
            }
            if !hasSourceScript && !hasTargetScript {
                let cand: String? =
                    if let customIdentify {
                        (try? await customIdentify(trimmed)).map(LocalLanguageCatalog.canonicalCode)
                    } else {
                        try? await identify(trimmed)
                    }
                if let cand, cand != sourceCode, LocalLanguageCatalog.codes.contains(cand),
                    hasNonLatin || tokenCount(language: sourceCode) >= 3
                {
                    return cand
                }
                return sourceCode
            }
            let sourceTokens = tokenCount(language: sourceCode)
            if sourceTokens >= 3 {
                if let customIdentify {
                    let cand = (try? await customIdentify(trimmed)).map(LocalLanguageCatalog.canonicalCode)
                    if let cand, cand != sourceCode, cand != targetCode, LocalLanguageCatalog.codes.contains(cand) {
                        return cand
                    }
                } else if let confirmed = nlStrongThirdLanguage(
                    trimmed, excluded: [sourceCode, targetCode], competingCodes: [sourceCode], words: sourceTokens)
                {
                    return confirmed
                }
            }
            if customIdentify == nil,
                let hinted = slangLanguageHint(trimmed, sourceCode: sourceCode, targetCode: targetCode)
            {
                return hinted
            }
            return sourceCode
        }

        if hasNonLatin {
            let cand: String? =
                if let customIdentify {
                    (try? await customIdentify(trimmed)).map(LocalLanguageCatalog.canonicalCode)
                } else {
                    try? await identify(trimmed)
                }
            return (cand.flatMap { LocalLanguageCatalog.codes.contains($0) ? $0 : nil }) ?? sourceCode
        }

        let count = tokenCount(language: sourceCode)
        if let customIdentify {
            let cand = (try? await customIdentify(trimmed)).map(LocalLanguageCatalog.canonicalCode)
            if cand == targetCode { return targetCode }
            if let cand, cand != sourceCode, LocalLanguageCatalog.codes.contains(cand), count >= 3 { return cand }
            return sourceCode
        }

        if let matched = cld3PairMatch(trimmed, sourceCode: sourceCode, targetCode: targetCode) { return matched }
        if matchesShortTarget(trimmed, target: targetCode, source: sourceCode) { return targetCode }
        if count >= 3 {
            let recognizer = NLLanguageRecognizer()
            recognizer.processString(trimmed)
            let hyps = recognizer.languageHypotheses(withMaximum: 4)
            let sScore = hyps.first { LocalLanguageCatalog.canonicalCode($0.key.rawValue) == sourceCode }?.value ?? 0
            let tScore = hyps.first { LocalLanguageCatalog.canonicalCode($0.key.rawValue) == targetCode }?.value ?? 0
            if tScore >= 0.50 && sScore < 0.20 && tScore > sScore + 0.15 { return targetCode }
            if let confirmed = nlStrongThirdLanguage(
                trimmed, excluded: [sourceCode, targetCode], competingCodes: [sourceCode, targetCode], words: count)
            {
                return confirmed
            }
        }
        if let hinted = slangLanguageHint(trimmed, sourceCode: sourceCode, targetCode: targetCode) {
            return hinted
        }
        return sourceCode
    }
}
