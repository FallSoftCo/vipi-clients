import Foundation
import zlib

public struct NormalizedToken: Sendable, Equatable {
    public let startUTF16: Int
    public let endUTF16: Int
    public let raw: String
    public let nativeForm: String
    public let confidenceMargin: Double
    public let isCodeMixLoanword: Bool

    public init(
        startUTF16: Int, endUTF16: Int, raw: String, nativeForm: String,
        confidenceMargin: Double, isCodeMixLoanword: Bool = false
    ) {
        self.startUTF16 = startUTF16
        self.endUTF16 = endUTF16
        self.raw = raw
        self.nativeForm = nativeForm
        self.confidenceMargin = confidenceMargin
        self.isCodeMixLoanword = isCodeMixLoanword
    }
}

public struct NormalizationResult: Sendable, Equatable {
    public let language: String
    public let normalizedText: String
    public let tokens: [NormalizedToken]

    public init(language: String, normalizedText: String, tokens: [NormalizedToken]) {
        self.language = language
        self.normalizedText = normalizedText
        self.tokens = tokens
    }
}

/// Pure Swift beam-WFST normalizer + MIT frequency-lexicon rescorer for Tier 1 Slavic (`ru`, `uk`,
/// `bg`, `mk`) and Greeklish (`el`) Romanized utterances.
public final class SlavicGreekNormalizer: Sendable {
    public static let supportedLanguages: Set<String> = ["ru", "uk", "bg", "mk", "el"]

    private struct Rule: Sendable {
        let src: String
        let dst: String
        let cost: Double
    }

    private let lexicons: [String: [String: (String, Double)]]
    private let attestedLoanwords: Set<String>

    public init(lexicons: [String: [String: (String, Double)]], attestedLoanwords: Set<String> = []) {
        self.lexicons = lexicons
        self.attestedLoanwords = attestedLoanwords
    }

    public func supports(_ language: String) -> Bool {
        let code = RomanizedScriptShield.canonicalBase(language)
        return Self.supportedLanguages.contains(code) && lexicons[code] != nil
    }

    public static func stripGreekAccents(_ input: String) -> String {
        let decomposed = input.lowercased().decomposedStringWithCanonicalMapping
        var out = ""
        out.reserveCapacity(decomposed.count)
        for scalar in decomposed.unicodeScalars {
            if !CharacterSet.nonBaseCharacters.contains(scalar) {
                out.append(scalar == "ς" ? "σ" : Character(scalar))
            }
        }
        return out
    }

    public static func gunzip(_ data: Data) -> Data? {
        guard !data.isEmpty else { return nil }
        var stream = z_stream()
        var status = inflateInit2_(&stream, 16 + MAX_WBITS, ZLIB_VERSION, Int32(MemoryLayout<z_stream>.size))
        guard status == Z_OK else { return nil }
        defer { inflateEnd(&stream) }

        var output = Data()
        let chunkSize = 65_536
        var buffer = [UInt8](repeating: 0, count: chunkSize)
        let ok: Bool = data.withUnsafeBytes { rawBuf in
            guard let base = rawBuf.bindMemory(to: Bytef.self).baseAddress else { return false }
            stream.next_in = UnsafeMutablePointer(mutating: base)
            stream.avail_in = uInt(data.count)
            repeat {
                let produced: Int = buffer.withUnsafeMutableBytes { outBuf in
                    stream.next_out = outBuf.bindMemory(to: Bytef.self).baseAddress
                    stream.avail_out = uInt(chunkSize)
                    status = inflate(&stream, Z_NO_FLUSH)
                    return chunkSize - Int(stream.avail_out)
                }
                if produced > 0 { output.append(buffer, count: produced) }
            } while status == Z_OK
            return status == Z_STREAM_END
        }
        return ok ? output : nil
    }

    public static func load(gzipData: Data, attestedLoanwords: Set<String> = []) -> SlavicGreekNormalizer? {
        guard let raw = gunzip(gzipData), let text = String(data: raw, encoding: .utf8) else { return nil }
        var lexicons: [String: [String: (String, Double)]] = [:]
        text.enumerateLines { line, _ in
            let parts = line.split(separator: "\t", maxSplits: 2, omittingEmptySubsequences: false)
            guard parts.count == 3 else { return }
            let lang = String(parts[0])
            guard supportedLanguages.contains(lang) else { return }
            let word = String(parts[1])
            guard let lp = Double(parts[2]) else { return }
            let key = lang == "el" ? stripGreekAccents(word) : word
            if let existing = lexicons[lang]?[key], existing.1 >= lp { return }
            lexicons[lang, default: [:]][key] = (word, lp)
        }
        return SlavicGreekNormalizer(lexicons: lexicons, attestedLoanwords: attestedLoanwords)
    }

    private static let tokenRegex = try! NSRegularExpression(pattern: #"[A-Za-z0-9']+"#)

    public func normalizeSentence(_ text: String, language: String) -> NormalizationResult? {
        let lang = RomanizedScriptShield.canonicalBase(language)
        guard let lexicon = lexicons[lang] else { return nil }
        let ns = text as NSString
        let matches = Self.tokenRegex.matches(in: text, range: NSRange(location: 0, length: ns.length))
        guard !matches.isEmpty else { return nil }

        var out = ""
        var normalizedTokens: [NormalizedToken] = []
        var cursor = 0
        var alphaCount = 0
        var loanwordCount = 0

        for match in matches {
            let range = match.range
            if range.location > cursor {
                out += ns.substring(with: NSRange(location: cursor, length: range.location - cursor))
            }
            let raw = ns.substring(with: range)
            let lower = raw.lowercased()
            let hasLetter = lower.contains(where: { $0 >= "a" && $0 <= "z" })
            if !hasLetter {
                out += raw
                cursor = NSMaxRange(range)
                continue
            }
            alphaCount += 1
            if let (nativeWord, margin) = resolveWord(lower, lang: lang, lexicon: lexicon) {
                let cased = applyCase(raw: raw, nativeWord: nativeWord, lang: lang)
                out += cased
                normalizedTokens.append(
                    NormalizedToken(
                        startUTF16: range.location, endUTF16: NSMaxRange(range),
                        raw: raw, nativeForm: nativeWord, confidenceMargin: margin))
            } else if attestedLoanwords.contains(lower) {
                loanwordCount += 1
                out += raw
                normalizedTokens.append(
                    NormalizedToken(
                        startUTF16: range.location, endUTF16: NSMaxRange(range),
                        raw: raw, nativeForm: raw, confidenceMargin: 1.0, isCodeMixLoanword: true))
            } else {
                return nil
            }
            cursor = NSMaxRange(range)
        }
        if cursor < ns.length {
            out += ns.substring(with: NSRange(location: cursor, length: ns.length - cursor))
        }
        guard alphaCount > 0, alphaCount > loanwordCount, loanwordCount * 2 <= alphaCount else { return nil }
        return NormalizationResult(language: lang, normalizedText: out, tokens: normalizedTokens)
    }

    private func resolveWord(
        _ word: String, lang: String, lexicon: [String: (String, Double)]
    ) -> (String, Double)? {
        let chars = Array(word)
        guard !chars.isEmpty, chars.count <= 28 else { return nil }
        let rules = rulesFor(lang)
        let beamSize = 28
        var chart = Array(repeating: [String: Double](), count: chars.count + 1)
        chart[0][""] = 0.0

        for i in 0..<chars.count {
            let current = chart[i]
            guard !current.isEmpty else { continue }
            let slice = String(chars[i...])
            let items: [(String, Double)] =
                current.count > beamSize
                ? Array(current.sorted(by: { $0.value > $1.value }).prefix(beamSize))
                : Array(current)
            for (prefix, score) in items {
                for rule in rules where slice.hasPrefix(rule.src) {
                    let nextPos = i + rule.src.count
                    let nextStr = prefix + rule.dst
                    let nextScore = score + rule.cost
                    if let existing = chart[nextPos][nextStr], existing >= nextScore { continue }
                    chart[nextPos][nextStr] = nextScore
                }
            }
        }
        let finals = chart[chars.count]
        guard !finals.isEmpty else { return nil }

        var attested: [String: Double] = [:]
        for (surface, wfstScore) in finals {
            let key: String
            if lang == "el" {
                let fin = surface.hasSuffix("σ") ? String(surface.dropLast()) + "ς" : surface
                key = Self.stripGreekAccents(fin)
            } else {
                key = surface
            }
            guard let entry = lexicon[key] else { continue }
            let combined = wfstScore + 0.22 * entry.1
            if let existing = attested[entry.0], existing >= combined { continue }
            attested[entry.0] = combined
        }
        guard !attested.isEmpty else { return nil }
        let ranked = attested.sorted { $0.value > $1.value }
        let best = ranked[0]
        let margin = ranked.count >= 2 ? (best.value - ranked[1].value) : 10.0
        return (best.key, margin)
    }

    private func applyCase(raw: String, nativeWord: String, lang: String) -> String {
        guard let firstRaw = raw.first, firstRaw.isUppercase, let firstNative = nativeWord.first else {
            return nativeWord
        }
        return String(firstNative).uppercased(with: Locale(identifier: lang)) + String(nativeWord.dropFirst())
    }

    private func rulesFor(_ lang: String) -> [Rule] {
        switch lang {
        case "ru": return Self.ruRules
        case "uk": return Self.ukRules
        case "bg": return Self.bgRules
        case "mk": return Self.mkRules
        case "el": return Self.elRules
        default: return []
        }
    }

    private static let ruRules: [Rule] = [
        .init(src: "shch", dst: "щ", cost: 0.0), .init(src: "sch", dst: "щ", cost: -0.2),
        .init(src: "zh", dst: "ж", cost: 0.0), .init(src: "kh", dst: "х", cost: 0.0),
        .init(src: "ts", dst: "ц", cost: 0.0), .init(src: "ch", dst: "ч", cost: 0.0),
        .init(src: "sh", dst: "ш", cost: 0.0), .init(src: "sh", dst: "шь", cost: -0.22),
        .init(src: "yu", dst: "ю", cost: 0.0), .init(src: "ju", dst: "ю", cost: -0.1),
        .init(src: "ya", dst: "я", cost: 0.0), .init(src: "ja", dst: "я", cost: -0.1),
        .init(src: "yo", dst: "ё", cost: 0.0), .init(src: "jo", dst: "ё", cost: -0.1),
        .init(src: "ye", dst: "е", cost: -0.1), .init(src: "je", dst: "е", cost: -0.15),
        .init(src: "iy", dst: "ий", cost: -0.05), .init(src: "iy", dst: "ый", cost: -0.08),
        .init(src: "yy", dst: "ый", cost: -0.05), .init(src: "ij", dst: "ий", cost: -0.08),
        .init(src: "yj", dst: "ый", cost: -0.08), .init(src: "a", dst: "а", cost: 0.0),
        .init(src: "b", dst: "б", cost: 0.0), .init(src: "v", dst: "в", cost: 0.0),
        .init(src: "w", dst: "в", cost: -0.2), .init(src: "g", dst: "г", cost: 0.0),
        .init(src: "d", dst: "д", cost: 0.0), .init(src: "d", dst: "дь", cost: -0.3),
        .init(src: "e", dst: "е", cost: 0.0), .init(src: "e", dst: "ё", cost: -0.25),
        .init(src: "e", dst: "э", cost: -0.35), .init(src: "z", dst: "з", cost: 0.0),
        .init(src: "i", dst: "и", cost: 0.0), .init(src: "i", dst: "й", cost: -0.25),
        .init(src: "i", dst: "ы", cost: -0.4), .init(src: "y", dst: "ы", cost: 0.0),
        .init(src: "y", dst: "й", cost: -0.12), .init(src: "y", dst: "и", cost: -0.3),
        .init(src: "y", dst: "ь", cost: -0.45), .init(src: "j", dst: "й", cost: 0.0),
        .init(src: "j", dst: "ж", cost: -0.35), .init(src: "k", dst: "к", cost: 0.0),
        .init(src: "l", dst: "л", cost: 0.0), .init(src: "l", dst: "ль", cost: -0.22),
        .init(src: "m", dst: "м", cost: 0.0), .init(src: "n", dst: "н", cost: 0.0),
        .init(src: "n", dst: "нь", cost: -0.25), .init(src: "o", dst: "о", cost: 0.0),
        .init(src: "p", dst: "п", cost: 0.0), .init(src: "r", dst: "р", cost: 0.0),
        .init(src: "r", dst: "рь", cost: -0.3), .init(src: "s", dst: "с", cost: 0.0),
        .init(src: "s", dst: "сь", cost: -0.28), .init(src: "t", dst: "т", cost: 0.0),
        .init(src: "t", dst: "ть", cost: -0.22), .init(src: "u", dst: "у", cost: 0.0),
        .init(src: "f", dst: "ф", cost: 0.0), .init(src: "h", dst: "х", cost: -0.05),
        .init(src: "c", dst: "ц", cost: -0.05), .init(src: "c", dst: "ч", cost: -0.3),
        .init(src: "'", dst: "ь", cost: 0.0), .init(src: "'", dst: "ъ", cost: -0.25),
        .init(src: "'", dst: "", cost: -0.4)
    ]

    private static let ukRules: [Rule] = [
        .init(src: "shch", dst: "щ", cost: 0.0), .init(src: "zh", dst: "ж", cost: 0.0),
        .init(src: "kh", dst: "х", cost: 0.0), .init(src: "ts", dst: "ц", cost: 0.0),
        .init(src: "ch", dst: "ч", cost: 0.0), .init(src: "sh", dst: "ш", cost: 0.0),
        .init(src: "yu", dst: "ю", cost: 0.0), .init(src: "iu", dst: "ю", cost: -0.05),
        .init(src: "ya", dst: "я", cost: 0.0), .init(src: "ia", dst: "я", cost: -0.05),
        .init(src: "ye", dst: "є", cost: 0.0), .init(src: "ie", dst: "є", cost: -0.08),
        .init(src: "yi", dst: "ї", cost: 0.0), .init(src: "a", dst: "а", cost: 0.0),
        .init(src: "b", dst: "б", cost: 0.0), .init(src: "v", dst: "в", cost: 0.0),
        .init(src: "h", dst: "г", cost: 0.0), .init(src: "h", dst: "х", cost: -0.18),
        .init(src: "g", dst: "г", cost: -0.05), .init(src: "g", dst: "ґ", cost: -0.25),
        .init(src: "d", dst: "д", cost: 0.0), .init(src: "d", dst: "дь", cost: -0.25),
        .init(src: "e", dst: "е", cost: 0.0), .init(src: "e", dst: "є", cost: -0.3),
        .init(src: "z", dst: "з", cost: 0.0), .init(src: "y", dst: "и", cost: 0.0),
        .init(src: "y", dst: "й", cost: -0.15), .init(src: "y", dst: "ь", cost: -0.4),
        .init(src: "i", dst: "і", cost: 0.0), .init(src: "i", dst: "и", cost: -0.18),
        .init(src: "i", dst: "ї", cost: -0.3), .init(src: "i", dst: "й", cost: -0.3),
        .init(src: "j", dst: "й", cost: 0.0), .init(src: "k", dst: "к", cost: 0.0),
        .init(src: "l", dst: "л", cost: 0.0), .init(src: "l", dst: "ль", cost: -0.22),
        .init(src: "m", dst: "м", cost: 0.0), .init(src: "n", dst: "н", cost: 0.0),
        .init(src: "n", dst: "нь", cost: -0.25), .init(src: "o", dst: "о", cost: 0.0),
        .init(src: "p", dst: "п", cost: 0.0), .init(src: "r", dst: "р", cost: 0.0),
        .init(src: "s", dst: "с", cost: 0.0), .init(src: "s", dst: "сь", cost: -0.22),
        .init(src: "t", dst: "т", cost: 0.0), .init(src: "t", dst: "ть", cost: -0.22),
        .init(src: "u", dst: "у", cost: 0.0), .init(src: "f", dst: "ф", cost: 0.0),
        .init(src: "c", dst: "ц", cost: -0.05), .init(src: "'", dst: "ь", cost: 0.0),
        .init(src: "'", dst: "'", cost: -0.15)
    ]

    private static let bgRules: [Rule] = [
        .init(src: "sht", dst: "щ", cost: 0.0), .init(src: "6t", dst: "щ", cost: 0.0),
        .init(src: "zh", dst: "ж", cost: 0.0), .init(src: "ch", dst: "ч", cost: 0.0),
        .init(src: "sh", dst: "ш", cost: 0.0), .init(src: "ts", dst: "ц", cost: 0.0),
        .init(src: "yu", dst: "ю", cost: 0.0), .init(src: "iu", dst: "ю", cost: -0.05),
        .init(src: "ya", dst: "я", cost: 0.0), .init(src: "ia", dst: "я", cost: -0.05),
        .init(src: "4", dst: "ч", cost: 0.0), .init(src: "6", dst: "ш", cost: 0.0),
        .init(src: "a", dst: "а", cost: 0.0), .init(src: "a", dst: "ъ", cost: -0.18),
        .init(src: "b", dst: "б", cost: 0.0), .init(src: "v", dst: "в", cost: 0.0),
        .init(src: "w", dst: "в", cost: -0.15), .init(src: "g", dst: "г", cost: 0.0),
        .init(src: "d", dst: "д", cost: 0.0), .init(src: "e", dst: "е", cost: 0.0),
        .init(src: "z", dst: "з", cost: 0.0), .init(src: "i", dst: "и", cost: 0.0),
        .init(src: "i", dst: "й", cost: -0.2), .init(src: "y", dst: "й", cost: 0.0),
        .init(src: "y", dst: "ъ", cost: -0.15), .init(src: "y", dst: "и", cost: -0.2),
        .init(src: "j", dst: "й", cost: 0.0), .init(src: "j", dst: "ж", cost: -0.3),
        .init(src: "k", dst: "к", cost: 0.0), .init(src: "l", dst: "л", cost: 0.0),
        .init(src: "m", dst: "м", cost: 0.0), .init(src: "n", dst: "н", cost: 0.0),
        .init(src: "o", dst: "о", cost: 0.0), .init(src: "p", dst: "п", cost: 0.0),
        .init(src: "r", dst: "р", cost: 0.0), .init(src: "s", dst: "с", cost: 0.0),
        .init(src: "t", dst: "т", cost: 0.0), .init(src: "u", dst: "у", cost: 0.0),
        .init(src: "u", dst: "ъ", cost: -0.22), .init(src: "f", dst: "ф", cost: 0.0),
        .init(src: "h", dst: "х", cost: 0.0), .init(src: "c", dst: "ц", cost: 0.0),
        .init(src: "c", dst: "ч", cost: -0.25), .init(src: "'", dst: "ь", cost: 0.0)
    ]

    private static let mkRules: [Rule] = [
        .init(src: "dzh", dst: "џ", cost: 0.0), .init(src: "dz", dst: "ѕ", cost: 0.0),
        .init(src: "gj", dst: "ѓ", cost: 0.0), .init(src: "kj", dst: "ќ", cost: 0.0),
        .init(src: "lj", dst: "љ", cost: 0.0), .init(src: "nj", dst: "њ", cost: 0.0),
        .init(src: "zh", dst: "ж", cost: 0.0), .init(src: "ch", dst: "ч", cost: 0.0),
        .init(src: "sh", dst: "ш", cost: 0.0), .init(src: "ts", dst: "ц", cost: 0.0),
        .init(src: "a", dst: "а", cost: 0.0), .init(src: "b", dst: "б", cost: 0.0),
        .init(src: "v", dst: "в", cost: 0.0), .init(src: "g", dst: "г", cost: 0.0),
        .init(src: "d", dst: "д", cost: 0.0), .init(src: "e", dst: "е", cost: 0.0),
        .init(src: "z", dst: "з", cost: 0.0), .init(src: "i", dst: "и", cost: 0.0),
        .init(src: "j", dst: "ј", cost: 0.0), .init(src: "k", dst: "к", cost: 0.0),
        .init(src: "k", dst: "ќ", cost: -0.25), .init(src: "l", dst: "л", cost: 0.0),
        .init(src: "m", dst: "м", cost: 0.0), .init(src: "n", dst: "н", cost: 0.0),
        .init(src: "o", dst: "о", cost: 0.0), .init(src: "p", dst: "п", cost: 0.0),
        .init(src: "r", dst: "р", cost: 0.0), .init(src: "s", dst: "с", cost: 0.0),
        .init(src: "t", dst: "т", cost: 0.0), .init(src: "u", dst: "у", cost: 0.0),
        .init(src: "f", dst: "ф", cost: 0.0), .init(src: "h", dst: "х", cost: 0.0),
        .init(src: "c", dst: "ц", cost: 0.0), .init(src: "c", dst: "ч", cost: -0.22)
    ]

    private static let elRules: [Rule] = [
        .init(src: "th", dst: "θ", cost: 0.0), .init(src: "ch", dst: "χ", cost: 0.0),
        .init(src: "ps", dst: "ψ", cost: 0.0), .init(src: "ks", dst: "ξ", cost: 0.0),
        .init(src: "ph", dst: "φ", cost: 0.0), .init(src: "mp", dst: "μπ", cost: 0.0),
        .init(src: "nt", dst: "ντ", cost: 0.0), .init(src: "gk", dst: "γκ", cost: 0.0),
        .init(src: "ou", dst: "ου", cost: 0.0), .init(src: "ai", dst: "αι", cost: 0.0),
        .init(src: "ei", dst: "ει", cost: 0.0), .init(src: "oi", dst: "οι", cost: 0.0),
        .init(src: "av", dst: "αυ", cost: 0.0), .init(src: "af", dst: "αυ", cost: -0.08),
        .init(src: "ev", dst: "ευ", cost: 0.0), .init(src: "ef", dst: "ευ", cost: -0.05),
        .init(src: "8", dst: "θ", cost: 0.0), .init(src: "3", dst: "ξ", cost: 0.0),
        .init(src: "4", dst: "ψ", cost: 0.0), .init(src: "0", dst: "ο", cost: 0.0),
        .init(src: "a", dst: "α", cost: 0.0), .init(src: "b", dst: "β", cost: -0.05),
        .init(src: "v", dst: "β", cost: 0.0), .init(src: "g", dst: "γ", cost: 0.0),
        .init(src: "d", dst: "δ", cost: 0.0), .init(src: "e", dst: "ε", cost: 0.0),
        .init(src: "e", dst: "αι", cost: -0.22), .init(src: "z", dst: "ζ", cost: 0.0),
        .init(src: "h", dst: "η", cost: 0.0), .init(src: "i", dst: "ι", cost: 0.0),
        .init(src: "i", dst: "η", cost: -0.08), .init(src: "i", dst: "υ", cost: -0.14),
        .init(src: "i", dst: "ει", cost: -0.16), .init(src: "i", dst: "οι", cost: -0.22),
        .init(src: "y", dst: "υ", cost: 0.0), .init(src: "y", dst: "η", cost: -0.1),
        .init(src: "y", dst: "ι", cost: -0.15), .init(src: "y", dst: "γ", cost: -0.25),
        .init(src: "k", dst: "κ", cost: 0.0), .init(src: "l", dst: "λ", cost: 0.0),
        .init(src: "m", dst: "μ", cost: 0.0), .init(src: "n", dst: "ν", cost: 0.0),
        .init(src: "x", dst: "χ", cost: 0.0), .init(src: "x", dst: "ξ", cost: -0.08),
        .init(src: "o", dst: "ο", cost: 0.0), .init(src: "o", dst: "ω", cost: -0.12),
        .init(src: "w", dst: "ω", cost: 0.0), .init(src: "p", dst: "π", cost: 0.0),
        .init(src: "r", dst: "ρ", cost: 0.0), .init(src: "s", dst: "σ", cost: 0.0),
        .init(src: "t", dst: "τ", cost: 0.0), .init(src: "u", dst: "υ", cost: 0.0),
        .init(src: "u", dst: "ου", cost: -0.2), .init(src: "f", dst: "φ", cost: 0.0)
    ]
}
