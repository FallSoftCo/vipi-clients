import Foundation

/// Deterministic learner-friendly Arabic phonetic romanizer with bundled offline MSA vocalization
/// lexicon (`data/readings/arabic-vocalized.tsv.gz`), proclitic morphological fallback, sun-letter
/// assimilation, exact UTF-16 `Piece` alignment, and zero ISO-233 artifacts.
public final class ArabicReadings: Sendable {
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

    public static let policy = "ar-readings-2"
    public static let dataSHA256 = "c5dd0e423e4356c58623b07c1adaec58dbbd66d63a36b51a331dcfaffc16bda3"

    public static let shared: ArabicReadings = {
        let candidates: [URL?] = [
            Bundle.module.url(forResource: "arabic-vocalized.tsv", withExtension: "gz"),
            Bundle.module.url(forResource: "arabic-vocalized", withExtension: "tsv.gz"),
            Bundle.main.url(forResource: "arabic-vocalized.tsv", withExtension: "gz"),
            Bundle.main.url(forResource: "arabic-vocalized", withExtension: "tsv.gz")
        ]
        for url in candidates.compactMap({ $0 }) {
            if let data = try? Data(contentsOf: url), let loaded = ArabicReadings.load(gzipData: data) {
                return loaded
            }
        }
        return ArabicReadings.empty()
    }()

    private let exactLexicon: [String: String]
    private let foldedLexicon: [String: String]

    public var entryCount: Int { exactLexicon.count }

    private init(exactLexicon: [String: String], foldedLexicon: [String: String]) {
        self.exactLexicon = exactLexicon
        self.foldedLexicon = foldedLexicon
    }

    public static func empty() -> ArabicReadings {
        ArabicReadings(exactLexicon: [:], foldedLexicon: [:])
    }

    public static func load(gzipData: Data) -> ArabicReadings? {
        guard let raw = SlavicGreekNormalizer.gunzip(gzipData),
            let text = String(data: raw, encoding: .utf8)
        else { return nil }
        return fromTsv(text)
    }

    public static func fromTsv(_ text: String) -> ArabicReadings {
        var exact: [String: String] = [:]
        var folded: [String: String] = [:]
        exact.reserveCapacity(26_000)
        folded.reserveCapacity(26_000)
        text.enumerateLines { line, _ in
            guard let tab = line.firstIndex(of: "\t") else { return }
            let key = String(line[..<tab])
            let after = line.index(after: tab)
            guard !key.isEmpty, after < line.endIndex else { return }
            let value = String(line[after...])
            if exact[key] == nil { exact[key] = value }
            let fk = foldLookupKey(key)
            if folded[fk] == nil { folded[fk] = value }
        }
        return ArabicReadings(exactLexicon: exact, foldedLexicon: folded)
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
        var i = sliceStart
        while i < sliceEnd {
            let cu = utf16[i]
            if Self.isArabicLetter(cu) {
                let start = i
                i += 1
                while i < sliceEnd && (Self.isArabicLetter(utf16[i]) || Self.isArabicMarkOrTatweel(utf16[i])) {
                    i += 1
                }
                let word = String(decoding: utf16[start..<i], as: UTF16.self)
                let rendered = resolveWord(word)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: word, rendered: rendered))
                out += rendered
            } else if Self.isArabicMarkOrTatweel(cu) {
                let start = i
                while i < sliceEnd && Self.isArabicMarkOrTatweel(utf16[i]) { i += 1 }
                let src = String(decoding: utf16[start..<i], as: UTF16.self)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: src, rendered: ""))
            } else {
                let start = i
                var mapped: [UInt16] = []
                while i < sliceEnd && !Self.isArabicLetter(utf16[i]) && !Self.isArabicMarkOrTatweel(utf16[i]) {
                    mapped.append(Self.mapNonArabicCodeUnit(utf16[i]))
                    i += 1
                }
                let src = String(decoding: utf16[start..<i], as: UTF16.self)
                let rendered = String(decoding: mapped, as: UTF16.self)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: src, rendered: rendered))
                out += rendered
            }
        }
    }

    private struct Cluster {
        let base: UInt16
        var shortVowel: Character? = nil
        var tanween: Character? = nil
        var hasShadda: Bool = false
        var hasSukun: Bool = false
        var hasDaggerAlef: Bool = false
    }

    private func resolveWord(_ rawWord: String) -> String {
        let clusters = Self.parseClusters(rawWord)
        guard !clusters.isEmpty else { return "" }
        if Self.hasInternalVocalization(clusters) {
            return Self.romanizeClusters(clusters, afterDefinite: false)
        }
        let trailingTanween = Self.extractTrailingTanween(clusters)
        let exactKey = Self.buildExactKey(clusters)
        if let voc = lookupLexicon(exactKey) {
            var vocClusters = Self.parseClusters(voc)
            Self.applyTrailingTanween(&vocClusters, tanween: trailingTanween)
            return Self.romanizeClusters(vocClusters, afterDefinite: false)
        }
        for rule in Self.procliticRules {
            guard exactKey.hasPrefix(rule.arabic) else { continue }
            let stemKey = String(exactKey.dropFirst(rule.arabic.count))
            guard stemKey.count >= rule.minStemLength, let stemVoc = lookupLexicon(stemKey) else { continue }
            var stemClusters = Self.parseClusters(stemVoc)
            guard !stemClusters.isEmpty else { continue }
            Self.applyTrailingTanween(&stemClusters, tanween: trailingTanween)
            if rule.isDefinite {
                let firstBase = stemClusters[0].base
                let sun = Self.isSunLetter(firstBase)
                let coda = sun ? Self.consonantBase(firstBase) : "l"
                if sun { stemClusters[0].hasShadda = false }
                return rule.latin + coda + "-" + Self.romanizeClusters(stemClusters, afterDefinite: true)
            } else {
                return rule.latin + Self.romanizeClusters(stemClusters, afterDefinite: false)
            }
        }
        return Self.romanizeClusters(clusters, afterDefinite: false)
    }

    private func lookupLexicon(_ exactKey: String) -> String? {
        exactLexicon[exactKey] ?? foldedLexicon[Self.foldLookupKey(exactKey)]
    }

    private static func parseClusters(_ word: String) -> [Cluster] {
        var list: [Cluster] = []
        for cu in word.utf16 {
            if cu == 0x0640 { continue }
            let norm = normalizeLetter(cu)
            if isArabicLetter(norm) {
                list.append(Cluster(base: norm))
            } else if !list.isEmpty {
                let last = list.count - 1
                switch cu {
                case 0x064E: list[last].shortVowel = "a"
                case 0x064F: list[last].shortVowel = "u"
                case 0x0650: list[last].shortVowel = "i"
                case 0x0651: list[last].hasShadda = true
                case 0x0652: list[last].hasSukun = true
                case 0x0670: list[last].hasDaggerAlef = true
                case 0x064B: list[last].tanween = "a"
                case 0x064C: list[last].tanween = "u"
                case 0x064D: list[last].tanween = "i"
                default: break
                }
            }
        }
        return list
    }

    private static func hasInternalVocalization(_ clusters: [Cluster]) -> Bool {
        guard !clusters.isEmpty else { return false }
        let limit = clusters.count <= 2 ? clusters.count : clusters.count - 1
        for idx in 0..<limit {
            if clusters[idx].shortVowel != nil || clusters[idx].hasDaggerAlef { return true }
        }
        return false
    }

    private static func extractTrailingTanween(_ clusters: [Cluster]) -> Character? {
        guard let last = clusters.last else { return nil }
        if let t = last.tanween { return t }
        if last.base == 0x0627 && clusters.count >= 2 && clusters[clusters.count - 2].tanween == "a" {
            return "a"
        }
        return nil
    }

    private static func applyTrailingTanween(_ clusters: inout [Cluster], tanween: Character?) {
        guard let tanween, !clusters.isEmpty, extractTrailingTanween(clusters) == nil else { return }
        let targetIdx =
            (tanween == "a" && clusters.last?.base == 0x0627 && clusters.count >= 2)
            ? clusters.count - 2 : clusters.count - 1
        clusters[targetIdx].shortVowel = nil
        clusters[targetIdx].tanween = tanween
    }

    private static func buildExactKey(_ clusters: [Cluster]) -> String {
        String(decoding: clusters.map(\.base), as: UTF16.self)
    }

    private static func romanizeClusters(_ clusters: [Cluster], afterDefinite: Bool) -> String {
        guard !clusters.isEmpty else { return "" }
        if !afterDefinite {
            let bare = buildExactKey(clusters)
            let allahBase: String? =
                switch bare {
                case "الله": "allāh"
                case "والله": "wallāh"
                case "بالله": "billāh"
                case "لله": "lillāh"
                default: nil
                }
            if let allahBase {
                return allahBase + renderVowel(clusters[clusters.count - 1])
            }
        }

        var sb = ""
        sb.reserveCapacity(clusters.count * 2)
        var stemStart = 0
        var suppressShaddaAt = -1

        if !afterDefinite, let defMatch = matchDefinitePrefix(clusters) {
            let (latinPrefix, startIdx) = defMatch
            let nextBase = clusters[startIdx].base
            let sun = isSunLetter(nextBase)
            let coda = sun ? consonantBase(nextBase) : "l"
            sb += latinPrefix
            sb += coda
            sb += "-"
            stemStart = startIdx
            if sun { suppressShaddaAt = startIdx }
        }

        for idx in stemStart..<clusters.count {
            appendCluster(
                to: &sb, clusters: clusters, idx: idx, stemStart: stemStart, suppressShaddaAt: suppressShaddaAt)
        }
        return sb
    }

    private static func appendCluster(
        to sb: inout String, clusters: [Cluster], idx: Int, stemStart: Int, suppressShaddaAt: Int
    ) {
        let c = clusters[idx]
        let isWordStart = idx == stemStart
        let isWordEnd = idx == clusters.count - 1
        let shadda = c.hasShadda && idx != suppressShaddaAt
        let vowel = renderVowel(c)

        switch c.base {
        case 0x0622:
            if !isWordStart { sb += "'" }
            sb += "ā"
        case 0x0649:
            appendAlefMaqsura(to: &sb, cluster: c)
        case 0x0621, 0x0623, 0x0624, 0x0625, 0x0626:
            appendHamza(to: &sb, cluster: c, isWordStart: isWordStart, vowel: vowel)
        case 0x0629:
            appendTaaMarbuta(to: &sb, isWordEnd: isWordEnd, vowel: vowel)
        case 0x0627:
            appendAlef(
                to: &sb, clusters: clusters, idx: idx, stemStart: stemStart, isWordStart: isWordStart,
                isWordEnd: isWordEnd, vowel: vowel)
        case 0x0648:
            appendWaw(
                to: &sb, clusters: clusters, idx: idx, isWordStart: isWordStart, isWordEnd: isWordEnd, shadda: shadda,
                vowel: vowel)
        case 0x064A:
            appendYeh(
                to: &sb, clusters: clusters, idx: idx, isWordStart: isWordStart, isWordEnd: isWordEnd, shadda: shadda,
                vowel: vowel)
        default:
            let base = consonantBase(c.base)
            sb += base
            if shadda { sb += base }
            sb += vowel
        }
    }

    private static func appendAlefMaqsura(to sb: inout String, cluster: Cluster) {
        if sb.hasSuffix("a") { sb.removeLast() }
        sb += cluster.tanween == "a" ? "an" : "ā"
    }

    private static func appendHamza(to sb: inout String, cluster: Cluster, isWordStart: Bool, vowel: String) {
        guard isWordStart else {
            sb += "'"
            sb += vowel
            return
        }
        if !vowel.isEmpty {
            sb += vowel
            return
        }
        if let fallback = hamzaDefaultVowel[cluster.base] {
            sb += fallback
        }
    }

    private static func appendTaaMarbuta(to sb: inout String, isWordEnd: Bool, vowel: String) {
        if !isWordEnd || !vowel.isEmpty {
            sb += "t"
            sb += vowel
        } else if sb.hasSuffix("ā") {
            sb += "h"
        } else if !sb.hasSuffix("a") {
            sb += "a"
        }
    }

    private static func appendAlef(
        to sb: inout String, clusters: [Cluster], idx: Int, stemStart: Int, isWordStart: Bool, isWordEnd: Bool,
        vowel: String
    ) {
        let c = clusters[idx]
        if isWordEnd && c.tanween == "a" {
            if sb.hasSuffix("a") { sb.removeLast() }
            sb += "an"
            return
        }
        if isWordEnd && idx > stemStart && clusters[idx - 1].tanween == "a" { return }
        if isWordEnd && idx > stemStart && c.shortVowel == nil && c.tanween == nil
            && (sb.hasSuffix("ū") || sb.hasSuffix("aw"))
        {
            return
        }
        if isWordStart {
            sb += vowel.isEmpty ? "a" : vowel
        } else if c.shortVowel != nil {
            sb += vowel
        } else if sb.hasSuffix("a") {
            sb.removeLast()
            sb += "ā"
        } else if !sb.hasSuffix("ā") {
            sb += "ā"
        }
    }

    private static func appendWaw(
        to sb: inout String, clusters: [Cluster], idx: Int, isWordStart: Bool, isWordEnd: Bool, shadda: Bool,
        vowel: String
    ) {
        let c = clusters[idx]
        if shadda {
            sb += "ww"
            sb += vowel
        } else if !vowel.isEmpty || c.hasSukun || isWordStart {
            sb += "w"
            sb += vowel
        } else if sb.hasSuffix("u") {
            sb.removeLast()
            sb += "ū"
        } else if sb.hasSuffix("a") || sb.hasSuffix("ū")
            || (!isWordEnd && glideTriggers.contains(clusters[idx + 1].base))
        {
            sb += "w"
        } else {
            sb += "ū"
        }
    }

    private static func appendYeh(
        to sb: inout String, clusters: [Cluster], idx: Int, isWordStart: Bool, isWordEnd: Bool, shadda: Bool,
        vowel: String
    ) {
        let c = clusters[idx]
        if shadda {
            sb += "yy"
            sb += vowel
        } else if !vowel.isEmpty || c.hasSukun || isWordStart {
            sb += "y"
            sb += vowel
        } else if sb.hasSuffix("i") {
            sb.removeLast()
            sb += "ī"
        } else if sb.hasSuffix("a") || sb.hasSuffix("ī") || (!isWordEnd && clusters[idx + 1].base == 0x0627) {
            sb += "y"
        } else {
            sb += "ī"
        }
    }

    private static func isUnmarkedBase(_ clusters: [Cluster], at idx: Int, expected: UInt16) -> Bool {
        let c = clusters[idx]
        return c.base == expected && c.shortVowel == nil && !c.hasShadda
    }

    private static func isLiLam(_ clusters: [Cluster], at idx: Int) -> Bool {
        let c = clusters[idx]
        return c.base == 0x0644 && (c.shortVowel == nil || c.shortVowel == "i")
    }

    private static func matchDefinitePrefix(_ clusters: [Cluster]) -> (String, Int)? {
        let n = clusters.count
        if n >= 6 && isUnmarkedBase(clusters, at: 2, expected: 0x0627)
            && isUnmarkedBase(clusters, at: 3, expected: 0x0644)
        {
            let key = (UInt32(clusters[0].base) << 16) | UInt32(clusters[1].base)
            if let prefix = compoundAlPrefixes[key] { return (prefix, 4) }
        }
        if n >= 5 && isLiLam(clusters, at: 1) && isUnmarkedBase(clusters, at: 2, expected: 0x0644) {
            if let prefix = compoundLilPrefixes[clusters[0].base] { return (prefix, 3) }
        }
        if n >= 5 && isUnmarkedBase(clusters, at: 1, expected: 0x0627)
            && isUnmarkedBase(clusters, at: 2, expected: 0x0644)
        {
            if let prefix = singleAlPrefixes[clusters[0].base] { return (prefix, 3) }
        }
        if n >= 4 && isLiLam(clusters, at: 0) && isUnmarkedBase(clusters, at: 1, expected: 0x0644) {
            return ("li", 2)
        }
        if n >= 4 && isUnmarkedBase(clusters, at: 0, expected: 0x0627)
            && isUnmarkedBase(clusters, at: 1, expected: 0x0644)
        {
            return ("a", 2)
        }
        return nil
    }

    private static func renderVowel(_ c: Cluster) -> String {
        if c.hasDaggerAlef { return "ā" }
        if c.tanween == "a" { return "an" }
        if c.tanween == "u" { return "un" }
        if c.tanween == "i" { return "in" }
        if let v = c.shortVowel { return String(v) }
        return ""
    }

    private struct ProcliticRule: Sendable {
        let arabic: String
        let latin: String
        let isDefinite: Bool
        let minStemLength: Int
    }

    private static let procliticRules: [ProcliticRule] = [
        .init(arabic: "وبال", latin: "wa-bi", isDefinite: true, minStemLength: 3),
        .init(arabic: "وكال", latin: "wa-ka", isDefinite: true, minStemLength: 3),
        .init(arabic: "ولل", latin: "wa-li", isDefinite: true, minStemLength: 3),
        .init(arabic: "فبال", latin: "fa-bi", isDefinite: true, minStemLength: 3),
        .init(arabic: "فكال", latin: "fa-ka", isDefinite: true, minStemLength: 3),
        .init(arabic: "فلل", latin: "fa-li", isDefinite: true, minStemLength: 3),
        .init(arabic: "وال", latin: "wa", isDefinite: true, minStemLength: 3),
        .init(arabic: "فال", latin: "fa", isDefinite: true, minStemLength: 3),
        .init(arabic: "بال", latin: "bi", isDefinite: true, minStemLength: 3),
        .init(arabic: "كال", latin: "ka", isDefinite: true, minStemLength: 3),
        .init(arabic: "لل", latin: "li", isDefinite: true, minStemLength: 3),
        .init(arabic: "ال", latin: "a", isDefinite: true, minStemLength: 3),
        .init(arabic: "و", latin: "wa-", isDefinite: false, minStemLength: 2),
        .init(arabic: "ف", latin: "fa-", isDefinite: false, minStemLength: 2),
        .init(arabic: "ب", latin: "bi-", isDefinite: false, minStemLength: 3),
        .init(arabic: "ل", latin: "li-", isDefinite: false, minStemLength: 3),
        .init(arabic: "ك", latin: "ka-", isDefinite: false, minStemLength: 3)
    ]

    static func foldLookupKey(_ key: String) -> String {
        var out: [UInt16] = []
        out.reserveCapacity(key.utf16.count)
        for cu in key.utf16 {
            switch cu {
            case 0x0623, 0x0625, 0x0622, 0x0671: out.append(0x0627)
            case 0x0649: out.append(0x064A)
            default: out.append(cu)
            }
        }
        return String(decoding: out, as: UTF16.self)
    }

    private static func normalizeLetter(_ cu: UInt16) -> UInt16 {
        switch cu {
        case 0x0671: return 0x0627
        case 0x06A9: return 0x0643
        case 0x06CC, 0x06D2: return 0x064A
        case 0x06C0: return 0x0629
        case 0x06C1: return 0x0647
        default: return cu
        }
    }

    private static func isArabicLetter(_ cu: UInt16) -> Bool {
        (0x0621...0x063A).contains(cu) || (0x0641...0x064A).contains(cu) || cu == 0x0671 || cu == 0x067E
            || cu == 0x0686 || cu == 0x0698 || cu == 0x06A4 || cu == 0x06A9 || cu == 0x06AF || cu == 0x06C0
            || cu == 0x06C1 || cu == 0x06CC || cu == 0x06D2
    }

    private static func isArabicMarkOrTatweel(_ cu: UInt16) -> Bool {
        cu == 0x0640 || (0x0610...0x061A).contains(cu) || (0x064B...0x065F).contains(cu) || cu == 0x0670
            || (0x06D6...0x06ED).contains(cu)
    }

    private static let glideTriggers: Set<UInt16> = [0x0627, 0x0648, 0x064A]
    private static let hamzaDefaultVowel: [UInt16: String] = [0x0625: "i", 0x0624: "u", 0x0623: "a"]
    private static let compoundAlPrefixes: [UInt32: String] = [
        (0x0648 << 16) | 0x0628: "wa-bi",
        (0x0648 << 16) | 0x0643: "wa-ka",
        (0x0641 << 16) | 0x0628: "fa-bi",
        (0x0641 << 16) | 0x0643: "fa-ka"
    ]
    private static let compoundLilPrefixes: [UInt16: String] = [0x0648: "wa-li", 0x0641: "fa-li"]
    private static let singleAlPrefixes: [UInt16: String] = [0x0648: "wa", 0x0641: "fa", 0x0628: "bi", 0x0643: "ka"]
    private static let sunLetters: Set<UInt16> = [
        0x062A, 0x062B, 0x062F, 0x0630, 0x0631, 0x0632, 0x0633, 0x0634, 0x0635, 0x0636, 0x0637, 0x0638, 0x0644, 0x0646
    ]
    private static let consonantMap: [UInt16: String] = [
        0x0628: "b", 0x062A: "t", 0x062B: "th", 0x062C: "j", 0x062D: "ḥ", 0x062E: "kh", 0x062F: "d", 0x0630: "dh",
        0x0631: "r", 0x0632: "z", 0x0633: "s", 0x0634: "sh", 0x0635: "ṣ", 0x0636: "ḍ", 0x0637: "ṭ", 0x0638: "ẓ",
        0x0639: "ʿ", 0x063A: "gh", 0x0641: "f", 0x0642: "q", 0x0643: "k", 0x0644: "l", 0x0645: "m", 0x0646: "n",
        0x0647: "h", 0x0648: "w", 0x064A: "y", 0x067E: "p", 0x0686: "ch", 0x0698: "zh", 0x06A4: "v", 0x06AF: "g"
    ]

    private static func isSunLetter(_ cu: UInt16) -> Bool {
        sunLetters.contains(cu)
    }

    private static func consonantBase(_ cu: UInt16) -> String {
        consonantMap[cu] ?? String(decoding: [cu], as: UTF16.self)
    }

    private static func mapNonArabicCodeUnit(_ cu: UInt16) -> UInt16 {
        if (0x0660...0x0669).contains(cu) { return 0x0030 + (cu - 0x0660) }
        if (0x06F0...0x06F9).contains(cu) { return 0x0030 + (cu - 0x06F0) }
        switch cu {
        case 0x061F: return 0x003F  // ؟ -> ?
        case 0x060C: return 0x002C  // ، -> ,
        case 0x061B: return 0x003B  // ؛ -> ;
        case 0x066A: return 0x0025  // ٪ -> %
        default: return cu
        }
    }

    private static let protectedLiteralsRegex = try! NSRegularExpression(
        pattern:
            #"(?s)```.*?(?:```|$)|`[^`\r\n]*(?:`|$)|(?i:https?://|www\.)[^\s<>\"“”‘’「」『』，。！？；、]+|(?:^|(?<=[\s(\[{]))[@#][A-Za-z0-9_]+"#
    )
    private static let emailRegex = try! NSRegularExpression(
        pattern: #"[\p{L}\p{N}\p{M}_.+%-]+@[\p{L}\p{N}\p{M}_.-]+\.[\p{L}\p{M}]{2,}"#
    )

    private static func protectedRanges(in text: String) -> [NSRange] {
        let ns = text as NSString
        let whole = NSRange(location: 0, length: ns.length)
        var ranges = protectedLiteralsRegex.matches(in: text, range: whole).map(\.range)
        if text.contains("@") {
            ranges += emailRegex.matches(in: text, range: whole).map(\.range)
        }
        guard !ranges.isEmpty else { return [] }
        ranges.sort { $0.location < $1.location }
        var merged: [NSRange] = []
        for r in ranges {
            if let last = merged.last, r.location <= NSMaxRange(last) {
                let end = max(NSMaxRange(last), NSMaxRange(r))
                merged[merged.count - 1] = NSRange(location: last.location, length: end - last.location)
            } else {
                merged.append(r)
            }
        }
        return merged
    }
}
