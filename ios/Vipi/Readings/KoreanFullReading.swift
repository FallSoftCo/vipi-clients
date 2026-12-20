// Native OS reading adapter. No model preparation or sound-change rules.
import Foundation
import VipiCore
import CoreFoundation

/// Retains Core Foundation's spelling-based Hangul transcription, including its
/// hyphens. This is not a claim of pronunciation-oriented Revised Romanization.
enum KoreanFullReading {
    static let policy = "cf-hangul-orthographic-guard-1"
    struct Piece: Sendable, Codable {
        let startUTF16: Int, endUTF16: Int, source: String, rendered: String
        let kind: String, insertedSeparator: Bool, issue: String?
    }
    struct Token: Sendable, Codable {
        let startUTF16: Int, endUTF16: Int, source: String, rawLatin: String?
    }
    struct Result: Sendable, Codable {
        let reading: String?, inspection: String
        let pieces: [Piece], tokens: [Token], issues: [String]
    }
    private static let opaquePatterns = [
        #"```[\s\S]*?```"#, #"`[^`\r\n]+`"#,
        #"(?i)(?:https?://|www\.)[^\s<>\"“”‘’，。！？；、]+"#,
        #"[\p{Latin}\p{M}\p{N}._%+\-]+@[\p{Latin}\p{M}\p{N}.\-]+\.[\p{Latin}\p{M}]{2,}"#,
        #"[\p{Latin}\p{M}\p{N}]+(?:[\-_'’./:][\p{Latin}\p{M}\p{N}]+)*"#
    ]
    private static let opaqueExpressions = opaquePatterns.map { try! NSRegularExpression(pattern: $0) }
    private static func romanizeCompatJamo(_ source: String) -> String {
        source.unicodeScalars.compactMap { compatJamoMap[$0.value] }.joined()
    }
    private static func hangul(_ scalar: Unicode.Scalar) -> Bool {
        (0xAC00...0xD7A3).contains(scalar.value)
    }
    private static func compatJamo(_ scalar: Unicode.Scalar) -> Bool {
        (0x3131...0x318E).contains(scalar.value)
    }
    private static let compatJamoMap: [UInt32: String] = [
        0x3131: "g", 0x3132: "kk", 0x3133: "gs", 0x3134: "n", 0x3135: "nj", 0x3136: "nh",
        0x3137: "d", 0x3138: "tt", 0x3139: "r", 0x313A: "lg", 0x313B: "lm", 0x313C: "lb",
        0x313D: "ls", 0x313E: "lt", 0x313F: "lp", 0x3140: "lh", 0x3141: "m", 0x3142: "b",
        0x3143: "pp", 0x3144: "bs", 0x3145: "s", 0x3146: "ss", 0x3147: "ng", 0x3148: "j",
        0x3149: "jj", 0x314A: "ch", 0x314B: "k", 0x314C: "t", 0x314D: "p", 0x314E: "h",
        0x314F: "a", 0x3150: "ae", 0x3151: "ya", 0x3152: "yae", 0x3153: "eo", 0x3154: "e",
        0x3155: "yeo", 0x3156: "ye", 0x3157: "o", 0x3158: "wa", 0x3159: "wae", 0x315A: "oe",
        0x315B: "yo", 0x315C: "u", 0x315D: "wo", 0x315E: "we", 0x315F: "wi", 0x3160: "yu",
        0x3161: "eu", 0x3162: "ui", 0x3163: "i"
    ]
    private static func unknownLetter(_ scalar: Unicode.Scalar) -> Bool {
        CharacterSet.letters.contains(scalar)
            && String(scalar).range(of: #"\p{Latin}"#, options: .regularExpression) == nil
    }
    private static func usable(_ latin: String) -> Bool {
        // Do not modify native hyphenation or infer unobserved pronunciation.
        latin.range(of: #"\A[A-Za-z]+(?:[ -][A-Za-z]+)*\z"#, options: .regularExpression) != nil
    }
    static func resolve(_ text: String) -> Result {
        let native = text as NSString
        guard (1...FullMessageBudget.recordBytes).contains(text.utf8.count) else {
            return .init(reading: nil, inspection: text, pieces: [], tokens: [], issues: ["input_length"])
        }
        var mask = [Bool](repeating: false, count: native.length)
        for regex in opaqueExpressions {
            for match in regex.matches(in: text, range: NSRange(location: 0, length: native.length)) {
                let span = match.range.location..<NSMaxRange(match.range)
                guard !span.contains(where: { mask[$0] }) else { continue }
                for position in span { mask[position] = true }
            }
        }
        let scalars = Array(text.unicodeScalars)
        var offsets = [0]
        for scalar in scalars { offsets.append(offsets.last! + scalar.utf16.count) }
        func classification(_ i: Int) -> String {
            if (offsets[i]..<offsets[i + 1]).allSatisfy({ mask[$0] }) { return "opaque" }
            if hangul(scalars[i]) { return "hangul" }
            if compatJamo(scalars[i]) { return "compat_jamo" }
            return unknownLetter(scalars[i]) ? "unresolved" : "literal"
        }
        var pieces: [Piece] = [], tokens: [Token] = [], issues: [String] = [], inspection = ""
        var previousConverted = false, convertedAny = false
        func append(_ range: NSRange, rendered: String, kind: String, issue: String? = nil) {
            let converted = kind == "converted"
            let separator =
                (previousConverted || converted)
                && inspection.unicodeScalars.last.map(CharacterSet.alphanumerics.contains) == true
                && rendered.unicodeScalars.first.map(CharacterSet.alphanumerics.contains) == true
            if separator { inspection += " " }
            inspection += rendered
            pieces.append(
                .init(
                    startUTF16: range.location, endUTF16: NSMaxRange(range),
                    source: native.substring(with: range), rendered: rendered, kind: kind,
                    insertedSeparator: separator, issue: issue))
            if let issue { issues.append(issue) }
            previousConverted = converted
            convertedAny = convertedAny || converted
        }
        var index = 0
        while index < scalars.count {
            let kind = classification(index), first = index
            index += 1
            while index < scalars.count && classification(index) == kind { index += 1 }
            let span = NSRange(location: offsets[first], length: offsets[index] - offsets[first])
            let source = native.substring(with: span)
            if kind == "compat_jamo" {
                append(span, rendered: Self.romanizeCompatJamo(source), kind: "converted")
                continue
            }
            guard kind == "hangul" else {
                append(
                    span, rendered: source, kind: kind,
                    issue: kind == "unresolved" ? "untranscribed_script" : nil)
                continue
            }
            tokenizeHangulSpan(span, source: source, native: native, tokens: &tokens, issues: &issues, append: append)
        }
        return .init(
            reading: issues.isEmpty && convertedAny ? inspection : nil,
            inspection: inspection, pieces: pieces, tokens: tokens, issues: issues)
    }

    private static func tokenizeHangulSpan(
        _ span: NSRange, source: String, native: NSString,
        tokens: inout [Token], issues: inout [String],
        append: (NSRange, String, String, String?) -> Void
    ) {
        let run = source as NSString
        let options =
            CFOptionFlags(kCFStringTokenizerUnitWord) | CFOptionFlags(kCFStringTokenizerAttributeLatinTranscription)
        guard
            let tokenizer = CFStringTokenizerCreate(
                nil, source as CFString,
                CFRange(location: 0, length: run.length), options,
                CFLocaleCreate(nil, CFLocaleIdentifier(rawValue: "ko" as CFString)))
        else {
            append(span, source, "unresolved", "tokenizer_unavailable")
            return
        }
        var end = 0
        while CFStringTokenizerAdvanceToNextToken(tokenizer).rawValue != 0 {
            let raw = CFStringTokenizerGetCurrentTokenRange(tokenizer)
            guard raw.location >= end, raw.length > 0, raw.location <= run.length,
                raw.length <= run.length - raw.location
            else {
                issues.append("invalid_native_range")
                continue
            }
            if raw.location > end {
                let gap = NSRange(location: span.location + end, length: raw.location - end)
                append(gap, native.substring(with: gap), "unresolved", "untokenized_hangul")
            }
            let range = NSRange(location: span.location + raw.location, length: raw.length)
            let latin =
                CFStringTokenizerCopyCurrentTokenAttribute(
                    tokenizer,
                    CFOptionFlags(kCFStringTokenizerAttributeLatinTranscription)) as? String
            tokens.append(
                .init(
                    startUTF16: range.location, endUTF16: NSMaxRange(range),
                    source: native.substring(with: range), rawLatin: latin))
            if let latin, usable(latin) {
                append(range, latin, "converted", nil)
            } else {
                append(range, native.substring(with: range), "unresolved", "missing_or_non_latin_reading")
            }
            end = raw.location + raw.length
        }
        if end < run.length {
            let gap = NSRange(location: span.location + end, length: run.length - end)
            append(gap, native.substring(with: gap), "unresolved", "untokenized_hangul")
        }
    }
}
