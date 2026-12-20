import Foundation
import VipiCore

/// Live full-text transliteration only. No authored sentence overrides or
/// translation dictionaries participate; native-script audio is authoritative.
struct FullSentenceReadings: Sendable {
    let chinese: ChineseFullReading?
    static let policy =
        "live-full-text-2-byte-contract:" + ChineseFullReading.policy + ":" + ChineseFullReading.dataSHA256 + ":"
        + KoreanFullReading.policy + "-jamo-1:" + JapaneseFullReading.policy + "-sokuon-end-1"
        + ":indo-aryan-schwa-2:" + ArabicReadings.policy + ":" + ArabicReadings.dataSHA256
        + ":lex-1:" + LexiconReadings.policy(for: "th") + ":" + LexiconReadings.policy(for: "fa")
        + ":" + LexiconReadings.policy(for: "ur") + ":" + LexiconReadings.policy(for: "he")
        + ":uyghur-uly-1:script-fixes-1:cf-language-latin-literals-2"
    static let statePolicy = "reading-status-5:" + policy
    private static let namedTransforms = [
        "be": "Belarusian-Latin/BGN", "bg": "Bulgarian-Latin/BGN", "mk": "Macedonian-Latin/BGN",
        "ru": "Russian-Latin/BGN", "sr": "Serbian-Latin/BGN", "uk": "Ukrainian-Latin/BGN",
        "el": "Greek-Latin/BGN"
    ]

    static func normalizePlatformScript(_ text: String, language: String) -> String {
        switch language {
        case "bg":
            return text.replacingOccurrences(of: "\u{040D}", with: "\u{0418}")
                .replacingOccurrences(of: "\u{045D}", with: "\u{0438}")
        case "mk":
            return text.replacingOccurrences(of: "\u{040D}", with: "\u{0418}")
                .replacingOccurrences(of: "\u{045D}", with: "\u{0438}")
                .replacingOccurrences(of: "\u{0400}", with: "\u{0415}")
                .replacingOccurrences(of: "\u{0450}", with: "\u{0435}")
        case "ka":
            var out = ""
            out.reserveCapacity(text.count)
            for s in text.unicodeScalars {
                if (0x1C90...0x1CBA).contains(s.value), let folded = Unicode.Scalar(s.value - 0x1C90 + 0x10D0) {
                    out.unicodeScalars.append(folded)
                } else {
                    out.unicodeScalars.append(s)
                }
            }
            return out
        default:
            return text
        }
    }

    static func sanitizePlatformOutput(_ output: String, language: String) -> String {
        switch language {
        case "ml":
            return output.replacingOccurrences(of: "\u{0D7F}", with: "k")
                .replacingOccurrences(of: "\u{0D54}", with: "m")
                .replacingOccurrences(of: "\u{0D55}", with: "y")
                .replacingOccurrences(of: "\u{0D56}", with: "l")
                .replacingOccurrences(of: "\u{0D3D}", with: "")
        case "ta":
            return output.replacingOccurrences(of: "\u{0BD0}", with: "om")
        case "te":
            return output.replacingOccurrences(of: "\u{0C3D}", with: "")
                .replacingOccurrences(of: "\u{0C58}", with: "ts")
                .replacingOccurrences(of: "\u{0C59}", with: "dz")
        case "kn":
            return output.replacingOccurrences(of: "\u{0CDD}", with: "n")
        default:
            return output
        }
    }

    private static func romanize(_ text: String, language: String) -> String? {
        let normalized = normalizePlatformScript(text, language: language)
        let raw: String?
        if let name = namedTransforms[language],
            let value = normalized.applyingTransform(.init(rawValue: name), reverse: false)
        {
            raw = value
        } else {
            raw = normalized.applyingTransform(.toLatin, reverse: false)
        }
        return raw.map { sanitizePlatformOutput($0, language: language) }
    }
    static func state(text: String, language: String, reading: FullReading?, failure: FullReading.Failure? = nil)
        -> FullMessageReadingState
    {
        guard text.utf8.count <= FullMessageBudget.recordBytes else {
            return .init(status: .unavailable, failure: .inputLimit, policy: statePolicy)
        }
        guard FullReadingRequirement.needsReading(text) else { return .init(status: .notNeeded, policy: statePolicy) }
        guard LocalLanguageCatalog.codes.contains(language) else {
            return .init(status: .unavailable, failure: .unsupportedLanguage, policy: statePolicy)
        }
        if let reason = reading?.failure ?? failure {
            return .init(
                status: .unavailable, failure: reason == .outputLimit ? .outputLimit : .unresolved, policy: statePolicy)
        }
        guard let reading else {
            return .init(status: .unavailable, failure: .producerUnavailable, policy: statePolicy)
        }
        guard reading.text.utf8.count <= FullMessageBudget.recordBytes else {
            return .init(status: .unavailable, failure: .outputLimit, policy: statePolicy)
        }
        guard !reading.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            !FullReadingRequirement.needsReading(reading.text), !reading.text.unicodeScalars.contains("◌")
        else {
            return .init(status: .unavailable, failure: .unresolved, policy: statePolicy)
        }
        return .init(status: .available, policy: statePolicy)
    }
    /// Compatibility callers receive only a usable reading or nil. Detailed
    /// failure metadata belongs to the conversation producer, never display text.
    func reading(_ text: String, language: String) -> FullReading? {
        guard let value = detailedReading(text, language: language), value.failure == nil else { return nil }
        return value
    }
    func detailedReading(_ text: String, language: String) -> FullReading? {
        guard (1...FullMessageBudget.recordBytes).contains(text.utf8.count) else { return nil }
        guard FullReadingRequirement.needsReading(text) else { return nil }
        func failed(_ reason: FullReading.Failure) -> FullReading {
            .init(text: "", provenance: .localTransliteration, failure: reason)
        }
        let value: String?
        switch language {
        case "zh":
            // Missing reader/throw is unavailable; explicit unresolved spans are
            // known static output failure, not an endlessly retryable nil.
            guard let chinese, let result = try? chinese.resolve(text) else { return nil }
            if !result.unresolved.isEmpty { return failed(.unresolved) }
            value = result.reading
        case "ja":
            let result = JapaneseFullReading.resolve(text)
            if result.issues.contains("tokenizer_unavailable") { return nil }
            if !result.issues.isEmpty { return failed(.unresolved) }
            value = result.reading
        case "ko":
            let result = KoreanFullReading.resolve(text)
            if result.issues.contains("tokenizer_unavailable") { return nil }
            if !result.issues.isEmpty { return failed(.unresolved) }
            value = result.reading
        case "ar":
            value = ArabicReadings.shared.resolve(text).reading
        case _ where LexiconReadings.supports(language):
            value = LexiconReadings.shared(for: language)?.resolve(text).reading
        case "ug":
            value = FullReadingRequirement.transformingReadableText(text) { slice in
                let uly = UyghurReadings.resolve(slice).reading
                return UyghurReadings.containsRemainingArabicLetters(uly)
                    ? uly.applyingTransform(.toLatin, reverse: false)
                    : uly
            }
        case _ where IndoAryanReadings.supports(language):
            value = IndoAryanReadings.resolve(text, language: language).reading
        default:
            guard LocalLanguageCatalog.codes.contains(language) else { return nil }
            value = FullReadingRequirement.transformingReadableText(text) {
                Self.romanize($0, language: language)
            }
        }
        // Native failure never invokes a different reader or translation provider.
        guard let value else { return nil }
        guard value.utf8.count <= FullMessageBudget.recordBytes else { return failed(.outputLimit) }
        guard !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            !FullReadingRequirement.needsReading(value), !value.unicodeScalars.contains("◌")
        else { return failed(.unresolved) }
        return .init(text: value, provenance: .localTransliteration)
    }
    struct Alignment: Sendable {
        let source: NSRange, displayed: NSRange
    }
    /// The same complete reader that produced the visible face supplies its
    /// alignment. Never divide romanization proportionally or guess syllables.
    private static func alignmentPieces(text: String, reading: String, language: String) -> [(NSRange, String)]? {
        switch language {
        case "ja":
            let result = JapaneseFullReading.resolve(text)
            guard result.reading?.utf8.elementsEqual(reading.utf8) == true else { return nil }
            return result.pieces.map {
                (NSRange(location: $0.startUTF16, length: $0.endUTF16 - $0.startUTF16), $0.rendered)
            }
        case "ko":
            let result = KoreanFullReading.resolve(text)
            guard result.reading?.utf8.elementsEqual(reading.utf8) == true else { return nil }
            return result.pieces.map {
                (NSRange(location: $0.startUTF16, length: $0.endUTF16 - $0.startUTF16), $0.rendered)
            }
        case "zh":
            guard let result = try? current.chinese?.resolve(text),
                result.reading?.utf8.elementsEqual(reading.utf8) == true
            else { return nil }
            return result.pieces.map {
                (NSRange(location: $0.startUTF16, length: $0.endUTF16 - $0.startUTF16), $0.reading)
            }
        case "ar":
            let result = ArabicReadings.shared.resolve(text)
            guard result.reading.utf8.elementsEqual(reading.utf8) else { return nil }
            return result.pieces.map {
                (NSRange(location: $0.startUTF16, length: $0.endUTF16 - $0.startUTF16), $0.rendered)
            }
        case _ where LexiconReadings.supports(language):
            guard let reader = LexiconReadings.shared(for: language) else { return nil }
            let result = reader.resolve(text)
            guard result.reading.utf8.elementsEqual(reading.utf8) else { return nil }
            return result.pieces.map {
                (NSRange(location: $0.startUTF16, length: $0.endUTF16 - $0.startUTF16), $0.rendered)
            }
        case "ug":
            let result = UyghurReadings.resolve(text)
            guard result.reading.utf8.elementsEqual(reading.utf8) else { return nil }
            return result.pieces.map {
                (NSRange(location: $0.startUTF16, length: $0.endUTF16 - $0.startUTF16), $0.rendered)
            }
        case _ where IndoAryanReadings.supports(language):
            let result = IndoAryanReadings.resolve(text, language: language)
            guard result.reading.utf8.elementsEqual(reading.utf8) else { return nil }
            return result.pieces.map {
                (NSRange(location: $0.startUTF16, length: $0.endUTF16 - $0.startUTF16), $0.rendered)
            }
        default:
            return wordAlignmentPieces(text: text, language: language)
        }
    }

    private static func wordAlignmentPieces(text: String, language: String) -> [(NSRange, String)] {
        let source = text as NSString
        var cursor = 0
        var pieces: [(NSRange, String)] = []
        text.enumerateSubstrings(in: text.startIndex..<text.endIndex, options: .byWords) { _, range, _, _ in
            let native = NSRange(range, in: text)
            if native.location > cursor {
                let gap = NSRange(location: cursor, length: native.location - cursor)
                pieces.append((gap, source.substring(with: gap)))
            }
            let word = source.substring(with: native)
            pieces.append((native, romanize(word, language: language) ?? word))
            cursor = NSMaxRange(native)
        }
        if cursor < source.length {
            let gap = NSRange(location: cursor, length: source.length - cursor)
            pieces.append((gap, source.substring(with: gap)))
        }
        return pieces
    }

    static func alignment(text: String, reading: String, language: String) -> [Alignment] {
        if text.utf8.elementsEqual(reading.utf8) {
            return [
                .init(
                    source: NSRange(location: 0, length: text.utf16.count),
                    displayed: NSRange(location: 0, length: reading.utf16.count))
            ]
        }
        guard let pieces = alignmentPieces(text: text, reading: reading, language: language) else { return [] }
        let display = reading as NSString
        var cursor = 0, result: [Alignment] = []
        for (source, value) in pieces {
            guard !value.isEmpty else { continue }
            let found = display.range(
                of: value, options: .literal, range: NSRange(location: cursor, length: display.length - cursor))
            guard found.location != NSNotFound else { return [] }
            let separator = display.substring(with: NSRange(location: cursor, length: found.location - cursor))
            guard separator.allSatisfy({ $0 == " " || $0 == "'" }) else { return [] }
            result.append(.init(source: source, displayed: found))
            cursor = NSMaxRange(found)
        }
        guard cursor == display.length else { return [] }
        return result
    }
    static func displayedRange(_ native: NSRange, text: String, reading: String, alignment: [Alignment]) -> NSRange? {
        guard native.location >= 0, native.length > 0, NSMaxRange(native) <= text.utf16.count else { return nil }
        if text.utf8.elementsEqual(reading.utf8) { return native }
        let matches = alignment.filter { NSIntersectionRange($0.source, native).length > 0 }
        guard let first = matches.first, let last = matches.last else { return nil }
        return NSRange(
            location: first.displayed.location, length: NSMaxRange(last.displayed) - first.displayed.location)
    }
    private static let current: Self = {
        guard let file = Bundle.main.url(forResource: "chinese-ordinary", withExtension: "json"),
            let bytes = try? Data(contentsOf: file), let reader = try? ChineseFullReading(data: bytes)
        else { return .init(chinese: nil) }
        return .init(chinese: reader)
    }()
    static var chineseReader: ChineseFullReading? { current.chinese }
    static func resolve(_ text: String, language: String) -> FullReading? { current.reading(text, language: language) }
    static func resolveDetailed(_ text: String, language: String) -> FullReading? {
        current.detailedReading(text, language: language)
    }
}
