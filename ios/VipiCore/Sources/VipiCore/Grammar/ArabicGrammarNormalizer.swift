import Foundation

struct ArabicTokenSpan: Sendable {
    let kind: String
    let raw: String
    let startUtf16: Int
    let endUtf16: Int
    let cleanUnfolded: String
    let norm: String
    let hasDiacritics: Bool
    let userDiacSkeleton: String
    let trailingTanween: String
    let chatNotes: [String]
}

public enum ArabicGrammarNormalizer {
    private static let harakatRegex = try! NSRegularExpression(
        pattern: #"[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED]"#
    )
    private static let shortVowelOnlyRegex = try! NSRegularExpression(
        pattern: #"[\u0610-\u061A\u064B-\u0650\u0652-\u065F\u0670\u06D6-\u06ED\u0640#]"#
    )
    private static let arabicTokenRegex = try! NSRegularExpression(
        pattern: #"[\u0621-\u064A\u0671][\u0621-\u064A\u0671\u064B-\u065F\u0670\u0640]*"#
    )
    private static let protectedRegex = try! NSRegularExpression(
        pattern: #"https?://\S+|www\.\S+|[\w.+-]+@[\w-]+\.[\w.-]+|`[^`]+`|@[A-Za-z0-9_.\-]+|#[A-Za-z0-9_]+"#
    )
    private static let elongatedRegex = try! NSRegularExpression(
        pattern: #"([\u0621-\u064A])\1{2,}"#
    )

    static let tatweel: Unicode.Scalar = "\u{0640}"
    static let fatha: Unicode.Scalar = "\u{064E}"
    static let damma: Unicode.Scalar = "\u{064F}"
    static let kasra: Unicode.Scalar = "\u{0650}"
    static let shadda: Unicode.Scalar = "\u{0651}"
    static let sukun: Unicode.Scalar = "\u{0652}"
    static let fathatan: Unicode.Scalar = "\u{064B}"
    static let dammatan: Unicode.Scalar = "\u{064C}"
    static let kasratan: Unicode.Scalar = "\u{064D}"

    private static let tanweenSet: Set<Unicode.Scalar> = [fathatan, dammatan, kasratan]
    private static let punctScalars = Set(".,!?;:،؛؟\"'()[]{}«»…-–—/".unicodeScalars)

    public static func foldScalar(_ scalar: Unicode.Scalar) -> Unicode.Scalar {
        switch scalar.value {
        case 0x0623, 0x0625, 0x0622, 0x0671: "\u{0627}"  // أ إ آ ٱ -> ا
        case 0x0649: "\u{064A}"  // ى -> ي
        case 0x0629: "\u{0647}"  // ة -> ه
        case 0x0624: "\u{0648}"  // ؤ -> و
        case 0x0626: "\u{064A}"  // ئ -> ي
        default: scalar
        }
    }

    public static func stripAll(_ value: String) -> String {
        let stripped = replaceRegex(harakatRegex, in: value, with: "")
        return
            stripped
            .replacingOccurrences(of: "\u{0640}", with: "")
            .replacingOccurrences(of: "\u{0671}", with: "\u{0627}")
            .replacingOccurrences(of: "#", with: "")
    }

    public static func normAr(_ value: String) -> String {
        guard !value.isEmpty else { return "" }
        let clean = stripAll(value)
        var scalars = String.UnicodeScalarView()
        scalars.reserveCapacity(clean.unicodeScalars.count)
        for s in clean.unicodeScalars {
            scalars.append(foldScalar(s))
        }
        return String(scalars).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    public static func skelAr(_ value: String) -> String {
        replaceRegex(shortVowelOnlyRegex, in: value, with: "")
            .replacingOccurrences(of: "\u{0671}", with: "\u{0627}")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    public static func isHarakat(_ scalar: Unicode.Scalar) -> Bool {
        let code = scalar.value
        return (0x0610...0x061A).contains(code)
            || (0x064B...0x065F).contains(code)
            || code == 0x0670
            || (0x06D6...0x06ED).contains(code)
    }

    static func containsHarakat(_ value: String) -> Bool {
        value.unicodeScalars.contains(where: isHarakat)
    }

    static func extractTrailingTanween(_ word: String) -> String {
        let clean = word.replacingOccurrences(of: "\u{0640}", with: "")
        let scalars = Array(clean.unicodeScalars)
        guard let last = scalars.last else { return "" }
        if tanweenSet.contains(last) { return String(last) }
        if scalars.count >= 2 && last == "\u{0627}" && tanweenSet.contains(scalars[scalars.count - 2]) {
            return String(scalars[scalars.count - 2])
        }
        return ""
    }

    static func tokenize(_ text: String) -> [ArabicTokenSpan] {
        guard !text.isEmpty else { return [] }
        let ns = text as NSString
        let total = ns.length
        let protRanges = protectedRegex.matches(in: text, range: NSRange(location: 0, length: total)).map(\.range)
        var spans: [ArabicTokenSpan] = []
        var protIdx = 0
        var pos = 0

        while pos < total {
            if protIdx < protRanges.count && pos == protRanges[protIdx].location {
                let r = protRanges[protIdx]
                spans.append(makeSpan(kind: "protected", raw: ns.substring(with: r), startUtf16: r.location))
                pos = NSMaxRange(r)
                protIdx += 1
                continue
            }
            let limit = protIdx < protRanges.count ? protRanges[protIdx].location : total
            let segRange = NSRange(location: pos, length: limit - pos)
            guard let match = arabicTokenRegex.firstMatch(in: text, range: segRange) else {
                emitNonArabic(ns.substring(with: segRange), basePos: pos, into: &spans)
                pos = limit
                continue
            }
            let mRange = match.range
            if mRange.location > pos {
                emitNonArabic(
                    ns.substring(with: NSRange(location: pos, length: mRange.location - pos)),
                    basePos: pos,
                    into: &spans
                )
            }
            spans.append(makeSpan(kind: "arabic", raw: ns.substring(with: mRange), startUtf16: mRange.location))
            pos = NSMaxRange(mRange)
        }
        return spans
    }

    private static func makeSpan(kind: String, raw: String, startUtf16: Int) -> ArabicTokenSpan {
        let endUtf16 = startUtf16 + (raw as NSString).length
        guard kind == "arabic" else {
            return ArabicTokenSpan(
                kind: kind, raw: raw, startUtf16: startUtf16, endUtf16: endUtf16,
                cleanUnfolded: "", norm: "", hasDiacritics: false,
                userDiacSkeleton: "", trailingTanween: "", chatNotes: []
            )
        }
        var notes: [String] = []
        let noTatweel = raw.replacingOccurrences(of: "\u{0640}", with: "")
        if noTatweel != raw { notes.append("Kashida stretching removed.") }
        let hasDiac = containsHarakat(noTatweel)
        let trailingTan = extractTrailingTanween(noTatweel)
        let unfolded = replaceRegex(harakatRegex, in: noTatweel, with: "")
            .replacingOccurrences(of: "\u{0671}", with: "\u{0627}")
        let collapsed = replaceRegex(elongatedRegex, in: unfolded, with: "$1")
        if collapsed != unfolded {
            notes.append("Elongation collapsed (“\(unfolded)” → “\(collapsed)”).")
        }
        return ArabicTokenSpan(
            kind: "arabic",
            raw: raw,
            startUtf16: startUtf16,
            endUtf16: endUtf16,
            cleanUnfolded: collapsed,
            norm: normAr(collapsed),
            hasDiacritics: hasDiac,
            userDiacSkeleton: hasDiac ? noTatweel : "",
            trailingTanween: trailingTan,
            chatNotes: notes
        )
    }

    private static func emitNonArabic(_ seg: String, basePos: Int, into spans: inout [ArabicTokenSpan]) {
        guard !seg.isEmpty else { return }
        var bufKind: String?
        var bufStart = basePos
        var buf = ""
        var utf16Offset = basePos
        for ch in seg {
            let kind: String
            if ch.isWhitespace {
                kind = "space"
            } else if ch.unicodeScalars.count == 1, let s = ch.unicodeScalars.first, punctScalars.contains(s) {
                kind = "punct"
            } else {
                kind = "other"
            }
            if let current = bufKind, current != kind {
                spans.append(makeSpan(kind: current, raw: buf, startUtf16: bufStart))
                buf = ""
                bufStart = utf16Offset
            }
            bufKind = kind
            buf.append(ch)
            utf16Offset += ch.utf16.count
        }
        if let current = bufKind, !buf.isEmpty {
            spans.append(makeSpan(kind: current, raw: buf, startUtf16: bufStart))
        }
    }

    private static func replaceRegex(_ regex: NSRegularExpression, in value: String, with template: String) -> String {
        let len = (value as NSString).length
        guard len > 0 else { return value }
        return regex.stringByReplacingMatches(
            in: value,
            range: NSRange(location: 0, length: len),
            withTemplate: template
        )
    }
}
