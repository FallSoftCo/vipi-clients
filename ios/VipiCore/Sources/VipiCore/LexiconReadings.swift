import CoreFoundation
import Foundation

/// Shared deterministic offline reading-lexicon resolver for Thai (`th`), Persian (`fa`),
/// Urdu (`ur`), and Hebrew (`he`). Mirrored identically from Android `LexiconReadings.kt`.
public final class LexiconReadings: Sendable {
    public struct Piece: Sendable, Equatable {
        public let startUTF16: Int
        public let endUTF16: Int
        public let source: String
        public let rendered: String
    }

    public struct Result: Sendable, Equatable {
        public let reading: String
        public let pieces: [Piece]
    }

    public static let thaiPolicy = "th-readings-1"
    public static let thaiDataSHA256 = "db9ab703a669066c652bff9192a72dcafc4898c8fc1f5d3618605272e21db6f1"
    public static let persianPolicy = "fa-readings-1"
    public static let persianDataSHA256 = "b35fa4a8a8bd8c9baea2f515ce9194cf2c61c73498ee1de0ca46aaace7b67e49"
    public static let urduPolicy = "ur-readings-1"
    public static let urduDataSHA256 = "f9b127b42605966fe57e73fc4dc82956c9eed5cc3edc88eaadcb7a57e7fdcbd3"
    public static let hebrewPolicy = "he-readings-1"
    public static let hebrewDataSHA256 = "98658968b4ffc3370901734b1abaef82796f62c3918f63b7eab8a66d9b30c6e6"

    public static let supportedLanguages: Set<String> = ["th", "fa", "ur", "he"]

    public static let thai: LexiconReadings = loadBundled(language: "th", stem: "thai-reading")
    public static let persian: LexiconReadings = loadBundled(language: "fa", stem: "persian-reading")
    public static let urdu: LexiconReadings = loadBundled(language: "ur", stem: "urdu-reading")
    public static let hebrew: LexiconReadings = loadBundled(language: "he", stem: "hebrew-reading")

    public static func supports(_ language: String) -> Bool {
        supportedLanguages.contains(language)
    }

    public static func shared(for language: String) -> LexiconReadings? {
        switch language {
        case "th": return thai
        case "fa": return persian
        case "ur": return urdu
        case "he": return hebrew
        default: return nil
        }
    }

    public static func policy(for language: String) -> String {
        switch language {
        case "th": return "\(thaiPolicy):\(thaiDataSHA256)"
        case "fa": return "\(persianPolicy):\(persianDataSHA256)"
        case "ur": return "\(urduPolicy):\(urduDataSHA256)"
        case "he": return "\(hebrewPolicy):\(hebrewDataSHA256)"
        default: return "native-reader-1"
        }
    }

    private let language: String
    private let exactLexicon: [String: String]
    private let foldedLexicon: [String: String]

    public var entryCount: Int { exactLexicon.count }

    private init(language: String, exactLexicon: [String: String], foldedLexicon: [String: String]) {
        self.language = language
        self.exactLexicon = exactLexicon
        self.foldedLexicon = foldedLexicon
    }

    public static func empty(language: String) -> LexiconReadings {
        LexiconReadings(language: language, exactLexicon: [:], foldedLexicon: [:])
    }

    public static func load(language: String, gzipData: Data) -> LexiconReadings? {
        guard let raw = SlavicGreekNormalizer.gunzip(gzipData),
            let text = String(data: raw, encoding: .utf8)
        else { return nil }
        return fromTsv(language: language, text: text)
    }

    public static func fromTsv(language: String, text: String) -> LexiconReadings {
        var exact: [String: String] = [:]
        var folded: [String: String] = [:]
        exact.reserveCapacity(34_000)
        folded.reserveCapacity(34_000)
        text.enumerateLines { line, _ in
            guard let tab = line.firstIndex(of: "\t") else { return }
            let key = String(line[..<tab])
            let after = line.index(after: tab)
            guard !key.isEmpty, after < line.endIndex else { return }
            let value = String(line[after...])
            if exact[key] == nil { exact[key] = value }
            let fk = key.replacingOccurrences(of: "\u{200C}", with: "")
            if folded[fk] == nil { folded[fk] = value }
        }
        return LexiconReadings(language: language, exactLexicon: exact, foldedLexicon: folded)
    }

    private static func loadBundled(language: String, stem: String) -> LexiconReadings {
        let candidates: [URL?] = [
            Bundle.module.url(forResource: "\(stem).tsv", withExtension: "gz"),
            Bundle.module.url(forResource: stem, withExtension: "tsv.gz"),
            Bundle.main.url(forResource: "\(stem).tsv", withExtension: "gz"),
            Bundle.main.url(forResource: stem, withExtension: "tsv.gz")
        ]
        for url in candidates.compactMap({ $0 }) {
            if let data = try? Data(contentsOf: url), let loaded = load(language: language, gzipData: data) {
                return loaded
            }
        }
        return empty(language: language)
    }

    public func resolve(_ text: String) -> Result {
        guard !text.isEmpty else { return Result(reading: "", pieces: []) }
        let utf16 = Array(text.utf16)
        let protected = Self.protectedRanges(in: text)
        var pieces: [Piece] = []
        var out = ""
        out.reserveCapacity(text.count * 2)
        var offset = 0
        for range in protected {
            if range.location > offset {
                resolveSlice(utf16, start: offset, end: range.location, pieces: &pieces, out: &out)
            }
            let start = max(offset, range.location)
            let end = NSMaxRange(range)
            if end > start {
                let literal = String(decoding: utf16[start..<end], as: UTF16.self)
                pieces.append(Piece(startUTF16: start, endUTF16: end, source: literal, rendered: literal))
                out += literal
                offset = end
            }
        }
        if offset < utf16.count {
            resolveSlice(utf16, start: offset, end: utf16.count, pieces: &pieces, out: &out)
        }
        return Result(reading: out, pieces: pieces)
    }

    private func resolveSlice(
        _ utf16: [UInt16], start sliceStart: Int, end sliceEnd: Int, pieces: inout [Piece], out: inout String
    ) {
        switch language {
        case "th":
            resolveThaiSlice(utf16, start: sliceStart, end: sliceEnd, pieces: &pieces, out: &out)
        case "fa":
            resolvePersoArabicSlice(utf16, start: sliceStart, end: sliceEnd, isUrdu: false, pieces: &pieces, out: &out)
        case "ur":
            resolvePersoArabicSlice(utf16, start: sliceStart, end: sliceEnd, isUrdu: true, pieces: &pieces, out: &out)
        case "he":
            resolveHebrewSlice(utf16, start: sliceStart, end: sliceEnd, pieces: &pieces, out: &out)
        default:
            let raw = String(decoding: utf16[sliceStart..<sliceEnd], as: UTF16.self)
            pieces.append(Piece(startUTF16: sliceStart, endUTF16: sliceEnd, source: raw, rendered: raw))
            out += raw
        }
    }

    // ---- Thai (th) ----

    private func resolveThaiSlice(
        _ utf16: [UInt16], start sliceStart: Int, end sliceEnd: Int, pieces: inout [Piece], out: inout String
    ) {
        let slice = String(decoding: utf16[sliceStart..<sliceEnd], as: UTF16.self)
        let nsSlice = slice as NSString
        let ranges = Self.icuThaiWordRanges(slice)
        var cursor = 0
        var lastThaiReading: String?
        var lastPieceWasThaiWord = false

        func emitLiteral(start: Int, end: Int) {
            guard end > start else { return }
            let raw = nsSlice.substring(with: NSRange(location: start, length: end - start))
            let mapped = Self.mapThaiDigits(raw)
            pieces.append(
                Piece(startUTF16: sliceStart + start, endUTF16: sliceStart + end, source: raw, rendered: mapped))
            out += mapped
            if raw.contains(where: { !$0.isWhitespace }) {
                lastPieceWasThaiWord = false
            }
        }

        for range in ranges {
            let start = max(cursor, range.location)
            let end = min(nsSlice.length, NSMaxRange(range))
            guard end > start else { continue }
            if start > cursor { emitLiteral(start: cursor, end: start) }
            let token = nsSlice.substring(with: NSRange(location: start, length: end - start))
            let hasThai = token.utf16.contains(where: Self.isThaiLetter)
            let isMaiyamokOnly = !token.isEmpty && token.utf16.allSatisfy { $0 == Self.maiyamok }
            if isMaiyamokOnly {
                let repeated =
                    lastThaiReading.map {
                        String(repeating: $0 + " ", count: token.utf16.count)
                            .trimmingCharacters(in: .whitespaces)
                    } ?? ""
                if !repeated.isEmpty && !out.isEmpty && Self.endsWithWordChar(out) { out += " " }
                pieces.append(
                    Piece(
                        startUTF16: sliceStart + start, endUTF16: sliceStart + end,
                        source: token, rendered: repeated))
                out += repeated
                if !repeated.isEmpty { lastPieceWasThaiWord = true }
            } else if hasThai {
                var tokenCU = Array(token.utf16)
                var trailingRepeat = 0
                while let last = tokenCU.last, last == Self.maiyamok {
                    trailingRepeat += 1
                    tokenCU.removeLast()
                }
                let core = String(decoding: tokenCU, as: UTF16.self)
                let coreReading = lookupThaiToken(core)
                let rendered: String
                if trailingRepeat > 0 && !coreReading.isEmpty {
                    rendered = Array(repeating: coreReading, count: trailingRepeat + 1).joined(separator: " ")
                } else {
                    rendered = coreReading
                }
                if lastPieceWasThaiWord && !rendered.isEmpty && !out.isEmpty && Self.endsWithWordChar(out) {
                    out += " "
                }
                pieces.append(
                    Piece(
                        startUTF16: sliceStart + start, endUTF16: sliceStart + end,
                        source: token, rendered: rendered))
                out += rendered
                if !coreReading.isEmpty {
                    lastThaiReading = coreReading
                    lastPieceWasThaiWord = true
                }
            } else {
                emitLiteral(start: start, end: end)
            }
            cursor = end
        }
        if cursor < nsSlice.length { emitLiteral(start: cursor, end: nsSlice.length) }
    }

    private static func icuThaiWordRanges(_ slice: String) -> [NSRange] {
        let ns = slice as NSString
        guard ns.length > 0 else { return [] }
        guard
            let tokenizer = CFStringTokenizerCreate(
                nil, slice as CFString, CFRange(location: 0, length: ns.length),
                CFOptionFlags(kCFStringTokenizerUnitWord),
                CFLocaleCreate(nil, CFLocaleIdentifier(rawValue: "th" as CFString)))
        else { return [NSRange(location: 0, length: ns.length)] }
        var ranges: [NSRange] = []
        while CFStringTokenizerAdvanceToNextToken(tokenizer).rawValue != 0 {
            let r = CFStringTokenizerGetCurrentTokenRange(tokenizer)
            if r.length > 0 { ranges.append(NSRange(location: r.location, length: r.length)) }
        }
        return ranges
    }

    private func lookupThaiToken(_ raw: String) -> String {
        let cleanCU = raw.utf16.filter(Self.isThaiLetter)
        guard !cleanCU.isEmpty else { return "" }
        let clean = String(decoding: cleanCU, as: UTF16.self)
        if let hit = exactLexicon[clean] { return hit }
        var parts: [String] = []
        var pos = 0
        while pos < cleanCU.count {
            var matched = 0
            let maxLen = min(24, cleanCU.count - pos)
            if maxLen >= 2 {
                for len in stride(from: maxLen, through: 2, by: -1) {
                    let sub = String(decoding: cleanCU[pos..<(pos + len)], as: UTF16.self)
                    if let hit = exactLexicon[sub] {
                        parts.append(hit)
                        matched = len
                        break
                    }
                }
            }
            if matched > 0 {
                pos += matched
            } else {
                let cu = cleanCU[pos]
                let ch = String(decoding: [cu], as: UTF16.self)
                if let hit = exactLexicon[ch] {
                    parts.append(hit)
                } else if let fb = Self.thaiFallback[cu], !fb.isEmpty {
                    parts.append(fb)
                }
                pos += 1
            }
        }
        return parts.joined()
    }

    // ---- Persian (fa) & Urdu (ur) ----

    private func resolvePersoArabicSlice(
        _ utf16: [UInt16], start sliceStart: Int, end sliceEnd: Int, isUrdu: Bool,
        pieces: inout [Piece], out: inout String
    ) {
        var i = sliceStart
        while i < sliceEnd {
            let cu = utf16[i]
            if Self.isPersoArabicWordUnit(cu) {
                let start = i
                i += 1
                while i < sliceEnd
                    && (Self.isPersoArabicWordUnit(utf16[i]) || Self.isPersoArabicMarkOrTatweel(utf16[i])
                        || utf16[i] == Self.zwnj)
                {
                    i += 1
                }
                let raw = String(decoding: utf16[start..<i], as: UTF16.self)
                let rendered = isUrdu ? resolveUrduWord(raw) : resolvePersianWord(raw)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: raw, rendered: rendered))
                out += rendered
            } else if Self.isPersoArabicMarkOrTatweel(cu) || cu == Self.zwnj {
                let start = i
                while i < sliceEnd && (Self.isPersoArabicMarkOrTatweel(utf16[i]) || utf16[i] == Self.zwnj) {
                    i += 1
                }
                let raw = String(decoding: utf16[start..<i], as: UTF16.self)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: raw, rendered: ""))
            } else {
                let start = i
                var literalUnits: [UInt16] = []
                while i < sliceEnd && !Self.isPersoArabicWordUnit(utf16[i])
                    && !Self.isPersoArabicMarkOrTatweel(utf16[i]) && utf16[i] != Self.zwnj
                {
                    literalUnits.append(Self.mapPersoArabicPunctOrDigitUnit(utf16[i]))
                    i += 1
                }
                let raw = String(decoding: utf16[start..<i], as: UTF16.self)
                let literal = String(decoding: literalUnits, as: UTF16.self)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: raw, rendered: literal))
                out += literal
            }
        }
    }

    private static func normalizePersian(_ raw: String) -> String {
        var result: [UInt16] = []
        result.reserveCapacity(raw.utf16.count)
        for cu in raw.utf16 {
            switch cu {
            case 0x064A, 0x0649: result.append(0x06CC)
            case 0x0643: result.append(0x06A9)
            case 0x0629, 0x06C1: result.append(0x0647)
            case 0x06C0:
                result.append(0x0647)
                result.append(0x200C)
                result.append(0x06CC)
            case 0x0640, 0x064B...0x065F, 0x0670: continue
            default: result.append(cu)
            }
        }
        while result.first == zwnj { result.removeFirst() }
        while result.last == zwnj { result.removeLast() }
        return String(decoding: result, as: UTF16.self)
    }

    private func resolvePersianWord(_ raw: String) -> String {
        let norm = Self.normalizePersian(raw)
        guard !norm.isEmpty else { return "" }
        if let hit = exactLexicon[norm] { return hit }
        let noZwnj = norm.replacingOccurrences(of: "\u{200C}", with: "")
        if let hit = exactLexicon[noZwnj] ?? foldedLexicon[noZwnj] { return hit }
        for (prefix, roman) in Self.persianProclitics where norm.hasPrefix(prefix) {
            let stem = String(norm.dropFirst(prefix.count))
                .trimmingCharacters(in: CharacterSet(charactersIn: "\u{200C}"))
            if stem.utf16.count >= 2 {
                let stemNoZwnj = stem.replacingOccurrences(of: "\u{200C}", with: "")
                if let hit = exactLexicon[stem] ?? exactLexicon[stemNoZwnj] ?? foldedLexicon[stemNoZwnj] {
                    return roman + hit
                }
            }
        }
        if noZwnj.utf16.first == 0x0628 && noZwnj.utf16.count >= 4 {
            let stem = String(decoding: Array(noZwnj.utf16.dropFirst()), as: UTF16.self)
            if let hit = exactLexicon[stem] ?? foldedLexicon[stem] { return "be" + hit }
        }
        return Self.fallbackPersoArabic(noZwnj, isUrdu: false)
    }

    private static func normalizeUrdu(_ raw: String) -> String {
        var result: [UInt16] = []
        result.reserveCapacity(raw.utf16.count)
        for cu in raw.utf16 {
            switch cu {
            case 0x064A, 0x0649: result.append(0x06CC)
            case 0x0643: result.append(0x06A9)
            case 0x0647: result.append(0x06C1)
            case 0x0629: result.append(0x06C3)
            case 0x0640, 0x064B...0x065F, 0x0670: continue
            default: result.append(cu)
            }
        }
        while result.first == zwnj { result.removeFirst() }
        while result.last == zwnj { result.removeLast() }
        return String(decoding: result, as: UTF16.self)
    }

    private func resolveUrduWord(_ raw: String) -> String {
        let norm = Self.normalizeUrdu(raw)
        guard !norm.isEmpty else { return "" }
        if let hit = exactLexicon[norm] { return hit }
        let noZwnj = norm.replacingOccurrences(of: "\u{200C}", with: "")
        if let hit = exactLexicon[noZwnj] ?? foldedLexicon[noZwnj] { return hit }
        return Self.fallbackPersoArabic(noZwnj, isUrdu: true)
    }

    private static func fallbackPersoArabic(_ word: String, isUrdu: Bool) -> String {
        let units = Array(word.utf16)
        var out = ""
        out.reserveCapacity(units.count * 2)
        var i = 0
        while i < units.count {
            let cu = units[i]
            if isUrdu && i + 1 < units.count && units[i + 1] == 0x06BE, let asp = urduAspirates[cu] {
                out += asp
                i += 2
                continue
            }
            out += (isUrdu ? urduFallback[cu] : persianFallback[cu]) ?? ""
            i += 1
        }
        return out
    }

    // ---- Hebrew (he) ----

    private func resolveHebrewSlice(
        _ utf16: [UInt16], start sliceStart: Int, end sliceEnd: Int, pieces: inout [Piece], out: inout String
    ) {
        var i = sliceStart
        while i < sliceEnd {
            let cu = utf16[i]
            if Self.isHebrewLetter(cu) {
                let start = i
                i += 1
                while i < sliceEnd && (Self.isHebrewLetter(utf16[i]) || Self.isHebrewMark(utf16[i])) { i += 1 }
                let raw = String(decoding: utf16[start..<i], as: UTF16.self)
                let rendered = resolveHebrewWord(raw)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: raw, rendered: rendered))
                out += rendered
            } else if Self.isHebrewMark(cu) {
                let start = i
                while i < sliceEnd && Self.isHebrewMark(utf16[i]) { i += 1 }
                let raw = String(decoding: utf16[start..<i], as: UTF16.self)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: raw, rendered: ""))
            } else {
                let start = i
                var literalUnits: [UInt16] = []
                while i < sliceEnd && !Self.isHebrewLetter(utf16[i]) && !Self.isHebrewMark(utf16[i]) {
                    literalUnits.append(Self.mapHebrewPunctUnit(utf16[i]))
                    i += 1
                }
                let raw = String(decoding: utf16[start..<i], as: UTF16.self)
                let literal = String(decoding: literalUnits, as: UTF16.self)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: raw, rendered: literal))
                out += literal
            }
        }
    }

    private func resolveHebrewWord(_ raw: String) -> String {
        let bareCU = raw.utf16.filter { !Self.isHebrewMark($0) }
        guard !bareCU.isEmpty else { return "" }
        let bare = String(decoding: bareCU, as: UTF16.self)
        if let hit = exactLexicon[bare] { return hit }
        for (prefix, roman) in Self.hebrewProclitics where bare.hasPrefix(prefix) {
            let stem = String(bare.dropFirst(prefix.count))
            guard stem.utf16.count >= 2 else { continue }
            if prefix.utf16.count == 1 && stem.utf16.count < 3 && !Self.hebrewShortStems.contains(stem) { continue }
            if let stemReading = exactLexicon[stem] {
                let sep =
                    Self.shouldInsertHebrewGlottal(prefixRoman: roman, stem: stem, stemReading: stemReading)
                    ? "'" : ""
                return roman + sep + stemReading
            }
        }
        return Self.fallbackHebrew(bareCU)
    }

    private static func shouldInsertHebrewGlottal(prefixRoman: String, stem: String, stemReading: String) -> Bool {
        guard let last = prefixRoman.last, let first = stemReading.first else { return false }
        let prefixEndsVowel = "aeiou".contains(last)
        let stemStartsVowel = "aeiou".contains(first)
        let stemFirst = stem.utf16.first
        let stemStartsGuttural = stemFirst == 0x05D0 || stemFirst == 0x05E2
        return prefixEndsVowel && (stemStartsVowel || stemStartsGuttural)
    }

    private static func fallbackHebrew(_ bareCU: [UInt16]) -> String {
        var out = ""
        out.reserveCapacity(bareCU.count * 2)
        for i in bareCU.indices {
            let cu = bareCU[i]
            switch cu {
            case 0x05D0, 0x05E2: if i > 0 && i < bareCU.count - 1 { out += "'" }
            case 0x05D1: out += (i == 0 ? "b" : "v")
            case 0x05DA, 0x05DB: out += (i == 0 ? "k" : "kh")
            case 0x05E3, 0x05E4: out += (i == 0 ? "p" : "f")
            default: out += hebrewFallback[cu] ?? ""
            }
        }
        return out
    }

    // ---- Shared Literal Protection & Tables ----

    private static let literalRegex = try! NSRegularExpression(
        pattern: #"```[\s\S]*?(?:```|$)|`[^`\r\n]*(?:`|$)|(?i:https?://|www\.)[^\s<>\"「」『』，。！？；、]+"#)
    private static let emailRegex = try! NSRegularExpression(
        pattern: #"[\p{L}\p{N}\p{M}_.+%-]+@[\p{L}\p{N}\p{M}_.-]+\.[\p{L}\p{M}]{2,}"#)

    private static func isEmailLocal(_ s: Unicode.Scalar) -> Bool {
        CharacterSet.alphanumerics.contains(s) || CharacterSet.nonBaseCharacters.contains(s)
            || "_.+%-".unicodeScalars.contains(s)
    }

    static func protectedRanges(in text: String) -> [NSRange] {
        let ns = text as NSString
        var ranges = literalRegex.matches(in: text, range: NSRange(location: 0, length: ns.length)).map(\.range)
        let scalars = Array(text.unicodeScalars)
        var offsets = [0]
        for s in scalars { offsets.append(offsets.last! + s.utf16.count) }
        for at in scalars.indices where scalars[at] == "@" {
            var start = at
            while start > 0 && isEmailLocal(scalars[start - 1]) { start -= 1 }
            guard start < at else { continue }
            let startUTF16 = offsets[start]
            if let match = emailRegex.firstMatch(
                in: text, options: .anchored,
                range: NSRange(location: startUTF16, length: ns.length - startUTF16))
            {
                ranges.append(match.range)
            }
        }
        ranges.sort { $0.location < $1.location }
        var merged: [NSRange] = []
        for r in ranges {
            if let last = merged.last, r.location <= NSMaxRange(last) {
                merged[merged.count - 1] = NSRange(
                    location: last.location, length: max(NSMaxRange(last), NSMaxRange(r)) - last.location)
            } else {
                merged.append(r)
            }
        }
        return merged
    }

    private static let maiyamok: UInt16 = 0x0E46
    private static let zwnj: UInt16 = 0x200C

    private static func isThaiLetter(_ cu: UInt16) -> Bool {
        (0x0E01...0x0E3A).contains(cu) || (0x0E40...0x0E45).contains(cu) || (0x0E47...0x0E4E).contains(cu)
    }

    private static func mapThaiDigits(_ raw: String) -> String {
        var out: [UInt16] = []
        out.reserveCapacity(raw.utf16.count)
        for cu in raw.utf16 {
            if (0x0E50...0x0E59).contains(cu) { out.append(0x30 + (cu - 0x0E50)) } else { out.append(cu) }
        }
        return String(decoding: out, as: UTF16.self)
    }

    private static func endsWithWordChar(_ s: String) -> Bool {
        guard let last = s.unicodeScalars.last else { return false }
        return CharacterSet.alphanumerics.contains(last) || last == "'"
    }

    private static func isPersoArabicWordUnit(_ cu: UInt16) -> Bool {
        if cu == 0x060C || cu == 0x061B || cu == 0x061F || cu == 0x06D4 { return false }
        if cu == 0x0640 || (0x064B...0x065F).contains(cu) || cu == 0x0670 { return false }
        if (0x0660...0x0669).contains(cu) || (0x06F0...0x06F9).contains(cu) { return false }
        return (0x0621...0x064A).contains(cu) || (0x0671...0x06D3).contains(cu)
            || cu == 0x06D5 || (0x0750...0x077F).contains(cu)
    }

    private static func isPersoArabicMarkOrTatweel(_ cu: UInt16) -> Bool {
        (0x064B...0x065F).contains(cu) || cu == 0x0670 || cu == 0x0640
    }

    private static func mapPersoArabicPunctOrDigitUnit(_ cu: UInt16) -> UInt16 {
        switch cu {
        case 0x060C: return 0x2C
        case 0x061B: return 0x3B
        case 0x061F: return 0x3F
        case 0x06D4: return 0x2E
        case 0x0660...0x0669: return 0x30 + (cu - 0x0660)
        case 0x06F0...0x06F9: return 0x30 + (cu - 0x06F0)
        default: return cu
        }
    }

    private static func isHebrewLetter(_ cu: UInt16) -> Bool { (0x05D0...0x05EA).contains(cu) }
    private static func isHebrewMark(_ cu: UInt16) -> Bool { (0x0591...0x05C7).contains(cu) }

    private static func mapHebrewPunctUnit(_ cu: UInt16) -> UInt16 {
        switch cu {
        case 0x05BE: return 0x2D
        case 0x05F3: return 0x27
        case 0x05F4: return 0x22
        default: return cu
        }
    }

    private static let persianProclitics: [(String, String)] = [
        ("نمی\u{200C}", "nemi"), ("می\u{200C}", "mi"), ("نمی", "nemi"), ("می", "mi")
    ]

    private static let hebrewProclitics: [(String, String)] = [
        ("וה", "veha"), ("וב", "uve"), ("ול", "ule"), ("וכ", "ukhe"), ("ומ", "ume"),
        ("וש", "veshe"), ("שה", "sheha"), ("שב", "shebe"), ("של", "shele"), ("כש", "kshe"),
        ("מה", "meha"), ("לה", "leha"), ("בה", "beha"), ("כה", "keha"),
        ("ה", "ha"), ("ו", "ve"), ("ב", "be"), ("ל", "le"), ("כ", "ke"), ("מ", "me"), ("ש", "she")
    ]

    private static let hebrewShortStems: Set<String> = [
        "לי", "לו", "לה", "בו", "בה", "פה", "שם", "גם", "כל", "ים", "אב"
    ]

    private static let thaiFallback: [UInt16: String] = [
        0x0E01: "k", 0x0E02: "kh", 0x0E03: "kh", 0x0E04: "kh", 0x0E05: "kh", 0x0E06: "kh",
        0x0E07: "ng", 0x0E08: "ch", 0x0E09: "ch", 0x0E0A: "ch", 0x0E0B: "s", 0x0E0C: "ch",
        0x0E0D: "y", 0x0E0E: "d", 0x0E0F: "t", 0x0E10: "th", 0x0E11: "th", 0x0E12: "th",
        0x0E13: "n", 0x0E14: "d", 0x0E15: "t", 0x0E16: "th", 0x0E17: "th", 0x0E18: "th",
        0x0E19: "n", 0x0E1A: "b", 0x0E1B: "p", 0x0E1C: "ph", 0x0E1D: "f", 0x0E1E: "ph",
        0x0E1F: "f", 0x0E20: "ph", 0x0E21: "m", 0x0E22: "y", 0x0E23: "r", 0x0E24: "rue",
        0x0E25: "l", 0x0E27: "w", 0x0E28: "s", 0x0E29: "s", 0x0E2A: "s", 0x0E2B: "h",
        0x0E2C: "l", 0x0E2D: "o", 0x0E2E: "h",
        0x0E30: "a", 0x0E32: "a", 0x0E33: "am", 0x0E34: "i", 0x0E35: "i", 0x0E36: "ue",
        0x0E37: "ue", 0x0E38: "u", 0x0E39: "u", 0x0E40: "e", 0x0E41: "ae", 0x0E42: "o",
        0x0E43: "ai", 0x0E44: "ai", 0x0E31: "a"
    ]

    private static let persianFallback: [UInt16: String] = [
        0x0627: "a", 0x0622: "a", 0x0628: "b", 0x067E: "p", 0x062A: "t", 0x062B: "s",
        0x062C: "j", 0x0686: "ch", 0x062D: "h", 0x062E: "kh", 0x062F: "d", 0x0630: "z",
        0x0631: "r", 0x0632: "z", 0x0698: "zh", 0x0633: "s", 0x0634: "sh", 0x0635: "s",
        0x0636: "z", 0x0637: "t", 0x0638: "z", 0x0639: "'", 0x063A: "q", 0x0641: "f",
        0x0642: "q", 0x06A9: "k", 0x06AF: "g", 0x0644: "l", 0x0645: "m", 0x0646: "n",
        0x0648: "v", 0x0647: "h", 0x06CC: "i", 0x0626: "'", 0x0621: "'", 0x0623: "a",
        0x0625: "e", 0x0624: "o"
    ]

    private static let urduAspirates: [UInt16: String] = [
        0x0628: "bh", 0x067E: "ph", 0x062A: "th", 0x0679: "th", 0x062C: "jh",
        0x0686: "chh", 0x062F: "dh", 0x0688: "dh", 0x0691: "rh", 0x06A9: "kh", 0x06AF: "gh"
    ]

    private static let urduFallback: [UInt16: String] = [
        0x0627: "a", 0x0622: "aa", 0x0628: "b", 0x067E: "p", 0x062A: "t", 0x0679: "t",
        0x062B: "s", 0x062C: "j", 0x0686: "ch", 0x062D: "h", 0x062E: "kh", 0x062F: "d",
        0x0688: "d", 0x0630: "z", 0x0631: "r", 0x0691: "r", 0x0632: "z", 0x0698: "zh",
        0x0633: "s", 0x0634: "sh", 0x0635: "s", 0x0636: "z", 0x0637: "t", 0x0638: "z",
        0x0639: "a", 0x063A: "gh", 0x0641: "f", 0x0642: "q", 0x06A9: "k", 0x06AF: "g",
        0x0644: "l", 0x0645: "m", 0x0646: "n", 0x06BA: "n", 0x0648: "o", 0x06C1: "h",
        0x06BE: "h", 0x06C3: "t", 0x06CC: "i", 0x06D2: "e", 0x0626: "i", 0x0621: "'",
        0x0623: "a", 0x0625: "i", 0x0624: "o"
    ]

    private static let hebrewFallback: [UInt16: String] = [
        0x05D2: "g", 0x05D3: "d", 0x05D4: "h", 0x05D5: "v", 0x05D6: "z", 0x05D7: "ch",
        0x05D8: "t", 0x05D9: "y", 0x05DC: "l", 0x05DE: "m", 0x05DD: "m", 0x05E0: "n",
        0x05DF: "n", 0x05E1: "s", 0x05E6: "tz", 0x05E5: "tz", 0x05E7: "k", 0x05E8: "r",
        0x05E9: "sh", 0x05EA: "t"
    ]
}
