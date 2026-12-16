import Foundation
import NaturalLanguage
import VipiCore

/// Ownership: Platform-native word tokenizer extending `VipiCore.PronunciationTextNormalizer`
/// with Apple `NLTokenizer(unit: .word)` segmentation for unspaced scripts (`ja`, `zh`, `th`)
/// while preserving byte-identical UTF-16 span semantics for all spaced scripts.
enum PronunciationTokenizer: Sendable {
    private static let unspacedLanguages: Set<String> = ["ja", "zh", "th"]
    private static let openingPunct: Set<Unicode.Scalar> = Set("([{¿¡«“‘「『【（《〈".unicodeScalars)

    /// Segments `text` into exact UTF-16 `PronunciationWordSpan`s using `NLTokenizer(unit: .word)`
    /// for unspaced scripts (`ja`, `zh`, `th`) and `VipiCore.PronunciationTextNormalizer.tokenize`
    /// for all other languages.
    nonisolated static func tokenize(_ text: String, language: String) -> [PronunciationWordSpan] {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !text.isEmpty else { return [] }
        guard unspacedLanguages.contains(baseLang) else {
            return PronunciationTextNormalizer.tokenize(text, language: baseLang)
        }
        return tokenizeUnspaced(text, rawLanguage: language, baseLang: baseLang)
    }

    nonisolated private static func tokenizeUnspaced(
        _ text: String,
        rawLanguage: String,
        baseLang: String
    ) -> [PronunciationWordSpan] {
        let tokenizer = NLTokenizer(unit: .word)
        tokenizer.string = text
        tokenizer.setLanguage(nlLanguage(forRawLanguage: rawLanguage, baseLang: baseLang))

        var rawRanges: [(range: Range<String.Index>, token: String, canonical: String)] = []
        tokenizer.enumerateTokens(in: text.startIndex..<text.endIndex) { range, _ in
            let token = String(text[range])
            let canonical = PronunciationTextNormalizer.normalize(token, language: baseLang)
            if !canonical.isEmpty {
                rawRanges.append((range, token, canonical))
            }
            return true
        }

        guard !rawRanges.isEmpty else {
            return PronunciationTextNormalizer.tokenize(text, language: baseLang)
        }

        var spans: [PronunciationWordSpan] = []
        spans.reserveCapacity(rawRanges.count)
        let utf16 = text.utf16

        for idx in 0..<rawRanges.count {
            let current = rawRanges[idx]
            let nextStart = (idx + 1 < rawRanges.count) ? rawRanges[idx + 1].range.lowerBound : text.endIndex
            let gap = text[current.range.upperBound..<nextStart]
            var punctScalars = String.UnicodeScalarView()
            for scalar in gap.unicodeScalars {
                if !scalar.properties.isWhitespace && !openingPunct.contains(scalar) && !isVariationSelector(scalar) {
                    punctScalars.append(scalar)
                }
            }
            let punctAfter = String(punctScalars)
            let startUTF16 = utf16.distance(from: utf16.startIndex, to: current.range.lowerBound)
            let endUTF16 = utf16.distance(from: utf16.startIndex, to: current.range.upperBound)
            spans.append(
                PronunciationWordSpan(
                    token: current.token,
                    startUTF16: startUTF16,
                    endUTF16: endUTF16,
                    canonicalKey: current.canonical,
                    punctuationAfter: punctAfter,
                    pauseNormalMs: PronunciationTextNormalizer.pauseDurationMs(
                        punctuationAfter: punctAfter, slow: false),
                    pauseSlowMs: PronunciationTextNormalizer.pauseDurationMs(
                        punctuationAfter: punctAfter, slow: true)
                )
            )
        }
        return spans
    }

    nonisolated static func nlLanguage(forRawLanguage rawLanguage: String, baseLang: String) -> NLLanguage {
        switch baseLang {
        case "ja": return .japanese
        case "zh":
            let subtags =
                rawLanguage
                .trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
                .replacingOccurrences(of: "_", with: "-")
                .split(separator: "-")
                .dropFirst()
            if subtags.contains(where: { $0 == "hant" || $0 == "tw" || $0 == "hk" || $0 == "mo" }) {
                return .traditionalChinese
            }
            return .simplifiedChinese
        case "th": return .thai
        default: return NLLanguage(rawValue: baseLang)
        }
    }

    nonisolated private static func isVariationSelector(_ scalar: Unicode.Scalar) -> Bool {
        let v = scalar.value
        return (0xFE00...0xFE0F).contains(v) || (0xE0100...0xE01EF).contains(v)
    }
}
