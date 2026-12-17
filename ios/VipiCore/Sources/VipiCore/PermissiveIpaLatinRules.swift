import Foundation

/// Clean-room Latin-script orthographic-to-IPA rule tables for Vipi's 11 Latin
/// transparent-orthography Piper VITS voices (`sw, eo, sq, lv, et, cy, mt, is, af, lt, ga`).
/// Table-driven for low cyclomatic complexity and mirrored identically in Kotlin `:core`.
enum PermissiveIpaLatinRules {
    private struct MultiRule: Sendable {
        let scalars: [Unicode.Scalar]
        let segments: [IpaSegment]

        init(_ literal: String, _ ipa: String, isVowel: Bool) {
            self.scalars = Array(literal.unicodeScalars)
            self.segments = [IpaSegment(ipa: ipa, isVowel: isVowel)]
        }

        init(_ literal: String, segments: [IpaSegment]) {
            self.scalars = Array(literal.unicodeScalars)
            self.segments = segments
        }
    }

    private static let defaultConsonants: [Unicode.Scalar: String] = [
        "b": "b", "c": "k", "d": "d", "f": "f", "g": "ɡ", "h": "h", "j": "j",
        "k": "k", "l": "l", "m": "m", "n": "n", "p": "p", "q": "k", "r": "r",
        "s": "s", "t": "t", "v": "v", "w": "w", "x": "ks", "y": "j", "z": "z"
    ]

    private static func matches(_ word: [Unicode.Scalar], at index: Int, _ needle: [Unicode.Scalar]) -> Bool {
        guard index + needle.count <= word.count else { return false }
        for k in needle.indices where word[index + k] != needle[k] {
            return false
        }
        return true
    }

    private static func matchRule(_ word: [Unicode.Scalar], at index: Int, in rules: [MultiRule]) -> MultiRule? {
        rules.first { matches(word, at: index, $0.scalars) }
    }

    private static func inSet(_ scalar: Unicode.Scalar, _ chars: String) -> Bool {
        chars.unicodeScalars.contains(scalar)
    }

    private static func applyTable(
        _ word: [Unicode.Scalar],
        multi: [MultiRule],
        single: [Unicode.Scalar: IpaSegment],
        stress: StressRule
    ) -> String {
        var segs: [IpaSegment] = []
        var i = 0
        while i < word.count {
            if let hit = matchRule(word, at: i, in: multi) {
                segs.append(contentsOf: hit.segments)
                i += hit.scalars.count
            } else {
                let ch = word[i]
                if let mapped = single[ch] {
                    segs.append(mapped)
                } else if ch != "'", let c = defaultConsonants[ch] {
                    segs.append(IpaSegment(ipa: c, isVowel: false))
                }
                i += 1
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, rule: stress)
    }

    // 1. Swahili (sw)
    private static let swMulti: [MultiRule] = [
        MultiRule("ng'", "ŋ", isVowel: false), MultiRule("ch", "tʃ", isVowel: false),
        MultiRule("dh", "ð", isVowel: false), MultiRule("gh", "ɣ", isVowel: false),
        MultiRule("kh", "x", isVowel: false), MultiRule("ng", "ŋɡ", isVowel: false),
        MultiRule("ny", "ɲ", isVowel: false), MultiRule("sh", "ʃ", isVowel: false),
        MultiRule("th", "θ", isVowel: false)
    ]
    private static let swSingle: [Unicode.Scalar: IpaSegment] = [
        "a": IpaSegment(ipa: "a", isVowel: true), "e": IpaSegment(ipa: "ɛ", isVowel: true),
        "i": IpaSegment(ipa: "i", isVowel: true), "o": IpaSegment(ipa: "ɔ", isVowel: true),
        "u": IpaSegment(ipa: "u", isVowel: true), "c": IpaSegment(ipa: "tʃ", isVowel: false),
        "j": IpaSegment(ipa: "dʒ", isVowel: false), "r": IpaSegment(ipa: "ɾ", isVowel: false)
    ]
    static func phonemizeSwahili(_ word: [Unicode.Scalar]) -> String {
        applyTable(word, multi: swMulti, single: swSingle, stress: .penultimate)
    }

    // 2. Esperanto (eo)
    private static let eoSingle: [Unicode.Scalar: IpaSegment] = [
        "a": IpaSegment(ipa: "a", isVowel: true), "e": IpaSegment(ipa: "e", isVowel: true),
        "i": IpaSegment(ipa: "i", isVowel: true), "o": IpaSegment(ipa: "o", isVowel: true),
        "u": IpaSegment(ipa: "u", isVowel: true), "c": IpaSegment(ipa: "ts", isVowel: false),
        "ĉ": IpaSegment(ipa: "tʃ", isVowel: false), "ĝ": IpaSegment(ipa: "dʒ", isVowel: false),
        "ĥ": IpaSegment(ipa: "x", isVowel: false), "ĵ": IpaSegment(ipa: "ʒ", isVowel: false),
        "ŝ": IpaSegment(ipa: "ʃ", isVowel: false), "ŭ": IpaSegment(ipa: "w", isVowel: false)
    ]
    static func phonemizeEsperanto(_ word: [Unicode.Scalar]) -> String {
        applyTable(word, multi: [], single: eoSingle, stress: .penultimate)
    }

    // 3. Albanian (sq)
    private static let sqMulti: [MultiRule] = [
        MultiRule("dh", "ð", isVowel: false), MultiRule("gj", "ɟ", isVowel: false),
        MultiRule("ll", "ɫ", isVowel: false), MultiRule("nj", "ɲ", isVowel: false),
        MultiRule("rr", "r", isVowel: false), MultiRule("sh", "ʃ", isVowel: false),
        MultiRule("th", "θ", isVowel: false), MultiRule("xh", "dʒ", isVowel: false),
        MultiRule("zh", "ʒ", isVowel: false)
    ]
    private static let sqSingle: [Unicode.Scalar: IpaSegment] = [
        "a": IpaSegment(ipa: "a", isVowel: true), "e": IpaSegment(ipa: "ɛ", isVowel: true),
        "ë": IpaSegment(ipa: "ə", isVowel: true), "i": IpaSegment(ipa: "i", isVowel: true),
        "o": IpaSegment(ipa: "ɔ", isVowel: true), "u": IpaSegment(ipa: "u", isVowel: true),
        "y": IpaSegment(ipa: "y", isVowel: true), "c": IpaSegment(ipa: "ts", isVowel: false),
        "ç": IpaSegment(ipa: "tʃ", isVowel: false), "q": IpaSegment(ipa: "c", isVowel: false),
        "r": IpaSegment(ipa: "ɾ", isVowel: false), "x": IpaSegment(ipa: "dz", isVowel: false)
    ]
    static func phonemizeAlbanian(_ word: [Unicode.Scalar]) -> String {
        applyTable(word, multi: sqMulti, single: sqSingle, stress: .penultimate)
    }

    // 4. Latvian (lv)
    private static let lvMulti: [MultiRule] = [
        MultiRule("dž", "dʒ", isVowel: false), MultiRule("dz", "dz", isVowel: false),
        MultiRule("ie", "iɛ", isVowel: true)
    ]
    private static let lvSingle: [Unicode.Scalar: IpaSegment] = [
        "a": IpaSegment(ipa: "a", isVowel: true), "ā": IpaSegment(ipa: "aː", isVowel: true),
        "e": IpaSegment(ipa: "ɛ", isVowel: true), "ē": IpaSegment(ipa: "ɛː", isVowel: true),
        "i": IpaSegment(ipa: "i", isVowel: true), "ī": IpaSegment(ipa: "iː", isVowel: true),
        "o": IpaSegment(ipa: "ɔ", isVowel: true), "u": IpaSegment(ipa: "u", isVowel: true),
        "ū": IpaSegment(ipa: "uː", isVowel: true), "c": IpaSegment(ipa: "ts", isVowel: false),
        "č": IpaSegment(ipa: "tʃ", isVowel: false), "ģ": IpaSegment(ipa: "ɟ", isVowel: false),
        "h": IpaSegment(ipa: "x", isVowel: false), "ķ": IpaSegment(ipa: "c", isVowel: false),
        "ļ": IpaSegment(ipa: "ʎ", isVowel: false), "ņ": IpaSegment(ipa: "ɲ", isVowel: false),
        "š": IpaSegment(ipa: "ʃ", isVowel: false), "ž": IpaSegment(ipa: "ʒ", isVowel: false)
    ]
    static func phonemizeLatvian(_ word: [Unicode.Scalar]) -> String {
        applyTable(word, multi: lvMulti, single: lvSingle, stress: .initial)
    }

    // 5. Estonian (et)
    private static let etVowels: [Unicode.Scalar: String] = [
        "a": "ɑ", "e": "e", "i": "i", "o": "o", "u": "u", "õ": "ɤ", "ä": "æ", "ö": "ø", "ü": "y", "y": "y"
    ]
    private static let etSpecialCons: [Unicode.Scalar: String] = ["c": "ts", "š": "ʃ", "ž": "ʒ", "w": "v"]
    static func phonemizeEstonian(_ word: [Unicode.Scalar]) -> String {
        var segs: [IpaSegment] = []
        var i = 0
        while i < word.count {
            let ch = word[i]
            let doubled = i + 1 < word.count && word[i + 1] == ch
            if let vowel = etVowels[ch] {
                segs.append(IpaSegment(ipa: doubled ? "\(vowel)ː" : vowel, isVowel: true))
                i += doubled ? 2 : 1
            } else if let special = etSpecialCons[ch] {
                segs.append(IpaSegment(ipa: special, isVowel: false))
                i += 1
            } else if let cons = defaultConsonants[ch] {
                let geminate = doubled && inSet(ch, "ptkslmnrfv")
                segs.append(IpaSegment(ipa: geminate ? "\(cons)ː" : cons, isVowel: false))
                i += geminate ? 2 : 1
            } else {
                i += 1
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, rule: .initial)
    }

    // 6. Welsh (cy)
    private static let cyMulti: [MultiRule] = [
        MultiRule("ch", "x", isVowel: false), MultiRule("dd", "ð", isVowel: false),
        MultiRule("ff", "f", isVowel: false), MultiRule("ph", "f", isVowel: false),
        MultiRule("ng", "ŋ", isVowel: false), MultiRule("ll", "ɬ", isVowel: false),
        MultiRule("rh", "r", isVowel: false), MultiRule("th", "θ", isVowel: false),
        MultiRule("ae", "ai", isVowel: true), MultiRule("ai", "ai", isVowel: true),
        MultiRule("au", "ai", isVowel: true), MultiRule("aw", "au", isVowel: true),
        MultiRule("ei", "əi", isVowel: true), MultiRule("eu", "əi", isVowel: true),
        MultiRule("ew", "ɛu", isVowel: true), MultiRule("oe", "ɔi", isVowel: true),
        MultiRule("oi", "ɔi", isVowel: true), MultiRule("ow", "ɔu", isVowel: true),
        MultiRule("wy", "ʊi", isVowel: true), MultiRule("yw", "əu", isVowel: true)
    ]
    private static let cySingle: [Unicode.Scalar: IpaSegment] = [
        "a": IpaSegment(ipa: "a", isVowel: true), "â": IpaSegment(ipa: "aː", isVowel: true),
        "e": IpaSegment(ipa: "ɛ", isVowel: true), "ê": IpaSegment(ipa: "eː", isVowel: true),
        "i": IpaSegment(ipa: "ɪ", isVowel: true), "î": IpaSegment(ipa: "iː", isVowel: true),
        "o": IpaSegment(ipa: "ɔ", isVowel: true), "ô": IpaSegment(ipa: "oː", isVowel: true),
        "u": IpaSegment(ipa: "ɨ", isVowel: true), "û": IpaSegment(ipa: "ɨː", isVowel: true),
        "ŵ": IpaSegment(ipa: "uː", isVowel: true), "ŷ": IpaSegment(ipa: "ɨː", isVowel: true),
        "f": IpaSegment(ipa: "v", isVowel: false), "j": IpaSegment(ipa: "dʒ", isVowel: false)
    ]
    static func phonemizeWelsh(_ word: [Unicode.Scalar]) -> String {
        var segs: [IpaSegment] = []
        var i = 0
        while i < word.count {
            if matches(word, at: i, Array("si".unicodeScalars)), i + 2 < word.count,
                inSet(word[i + 2], "aâeêoôuûwŵ")
            {
                segs.append(IpaSegment(ipa: "ʃ", isVowel: false))
                i += 2
            } else if let hit = matchRule(word, at: i, in: cyMulti) {
                segs.append(contentsOf: hit.segments)
                i += hit.scalars.count
            } else {
                let ch = word[i]
                if ch == "w" {
                    let initialGlide = i == 0 && i + 1 < word.count && inSet(word[i + 1], "aâeêiîoôuûyŷ")
                    segs.append(IpaSegment(ipa: initialGlide ? "w" : "ʊ", isVowel: !initialGlide))
                } else if ch == "y" {
                    let hasLater = (i + 1..<word.count).contains { inSet(word[$0], "aâeêiîoôuûwŵyŷ") }
                    segs.append(IpaSegment(ipa: hasLater ? "ə" : "ɨ", isVowel: true))
                } else if let mapped = cySingle[ch] {
                    segs.append(mapped)
                } else if let c = defaultConsonants[ch] {
                    segs.append(IpaSegment(ipa: c, isVowel: false))
                }
                i += 1
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, rule: .penultimate)
    }

    // 7. Maltese (mt)
    private static let mtVowels: [Unicode.Scalar: (ipa: String, accented: Bool)] = [
        "a": ("a", false), "à": ("a", true), "e": ("ɛ", false), "è": ("ɛ", true),
        "i": ("ɪ", false), "ì": ("ɪ", true), "o": ("ɔ", false), "ò": ("ɔ", true),
        "u": ("ʊ", false), "ù": ("ʊ", true)
    ]
    private static let mtGhVowels: [Unicode.Scalar: String] = [
        "a": "aː", "à": "aː", "e": "ɛː", "è": "ɛː", "i": "iː", "ì": "iː",
        "o": "ɔː", "ò": "ɔː", "u": "uː", "ù": "uː"
    ]
    private static let mtCons: [Unicode.Scalar: String] = [
        "ċ": "tʃ", "ġ": "dʒ", "ħ": "ħ", "q": "ʔ", "r": "ɾ", "x": "ʃ", "z": "ts", "ż": "z"
    ]
    static func phonemizeMaltese(_ word: [Unicode.Scalar]) -> String {
        var segs: [IpaSegment] = []
        var accentedIdx: Int?
        var vowelCount = 0
        var i = 0
        while i < word.count {
            if matches(word, at: i, Array("għ".unicodeScalars)) {
                if let last = segs.last, last.isVowel, !last.ipa.hasSuffix("ː") {
                    segs[segs.count - 1] = IpaSegment(ipa: "\(last.ipa)ː", isVowel: true)
                    i += 2
                } else if i + 2 < word.count, let longV = mtGhVowels[word[i + 2]] {
                    segs.append(IpaSegment(ipa: longV, isVowel: true))
                    vowelCount += 1
                    i += 3
                } else {
                    i += 2
                }
            } else if matches(word, at: i, Array("ie".unicodeScalars)) {
                segs.append(IpaSegment(ipa: "iː", isVowel: true))
                vowelCount += 1
                i += 2
            } else if matches(word, at: i, Array("zz".unicodeScalars)) {
                segs.append(IpaSegment(ipa: "tts", isVowel: false))
                i += 2
            } else {
                let ch = word[i]
                if let v = mtVowels[ch] {
                    segs.append(IpaSegment(ipa: v.ipa, isVowel: true))
                    if v.accented { accentedIdx = vowelCount }
                    vowelCount += 1
                } else if ch == "h" {
                    if i == word.count - 1 { segs.append(IpaSegment(ipa: "ħ", isVowel: false)) }
                } else if let c = mtCons[ch] ?? defaultConsonants[ch] {
                    segs.append(IpaSegment(ipa: c, isVowel: false))
                }
                i += 1
            }
        }
        return PermissiveIpaPhonemizer.applyStress(
            segs, rule: accentedIdx.map { .explicitVowel($0) } ?? .penultimate)
    }

    // 8. Icelandic (is)
    private static let isMulti: [MultiRule] = [
        MultiRule("au", "œi", isVowel: true), MultiRule("ei", "ei", isVowel: true),
        MultiRule("ey", "ei", isVowel: true),
        MultiRule("pp", segments: [IpaSegment(ipa: "h", isVowel: false), IpaSegment(ipa: "p", isVowel: false)]),
        MultiRule("tt", segments: [IpaSegment(ipa: "h", isVowel: false), IpaSegment(ipa: "t", isVowel: false)]),
        MultiRule("kk", segments: [IpaSegment(ipa: "h", isVowel: false), IpaSegment(ipa: "k", isVowel: false)]),
        MultiRule("hv", segments: [IpaSegment(ipa: "k", isVowel: false), IpaSegment(ipa: "v", isVowel: false)]),
        MultiRule("hj", "ç", isVowel: false), MultiRule("kj", "c", isVowel: false),
        MultiRule("gj", "ɟ", isVowel: false),
        MultiRule("ng", segments: [IpaSegment(ipa: "ŋ", isVowel: false), IpaSegment(ipa: "ɡ", isVowel: false)]),
        MultiRule("nk", segments: [IpaSegment(ipa: "ŋ", isVowel: false), IpaSegment(ipa: "k", isVowel: false)])
    ]
    private static let isSingle: [Unicode.Scalar: [IpaSegment]] = [
        "a": [IpaSegment(ipa: "a", isVowel: true)], "á": [IpaSegment(ipa: "au", isVowel: true)],
        "e": [IpaSegment(ipa: "ɛ", isVowel: true)],
        "é": [IpaSegment(ipa: "j", isVowel: false), IpaSegment(ipa: "ɛ", isVowel: true)],
        "i": [IpaSegment(ipa: "ɪ", isVowel: true)], "í": [IpaSegment(ipa: "i", isVowel: true)],
        "ý": [IpaSegment(ipa: "i", isVowel: true)], "o": [IpaSegment(ipa: "ɔ", isVowel: true)],
        "ó": [IpaSegment(ipa: "ou", isVowel: true)], "u": [IpaSegment(ipa: "ʏ", isVowel: true)],
        "ú": [IpaSegment(ipa: "u", isVowel: true)], "y": [IpaSegment(ipa: "ɪ", isVowel: true)],
        "æ": [IpaSegment(ipa: "ai", isVowel: true)], "ö": [IpaSegment(ipa: "œ", isVowel: true)],
        "ð": [IpaSegment(ipa: "ð", isVowel: false)], "þ": [IpaSegment(ipa: "θ", isVowel: false)],
        "b": [IpaSegment(ipa: "p", isVowel: false)], "d": [IpaSegment(ipa: "t", isVowel: false)],
        "x": [IpaSegment(ipa: "xs", isVowel: false)]
    ]
    static func phonemizeIcelandic(_ word: [Unicode.Scalar]) -> String {
        var segs: [IpaSegment] = []
        var i = 0
        while i < word.count {
            if i > 0, matches(word, at: i, Array("ll".unicodeScalars)) {
                segs.append(contentsOf: [IpaSegment(ipa: "t", isVowel: false), IpaSegment(ipa: "l", isVowel: false)])
                i += 2
            } else if let hit = matchRule(word, at: i, in: isMulti) {
                segs.append(contentsOf: hit.segments)
                i += hit.scalars.count
            } else {
                let ch = word[i]
                let prevV = i > 0 && inSet(word[i - 1], "aáeéiíoóuúyýæö")
                let nextV = i + 1 < word.count && inSet(word[i + 1], "aáeéiíoóuúyýæö")
                if ch == "f" {
                    segs.append(IpaSegment(ipa: (prevV && (nextV || i == word.count - 1)) ? "v" : "f", isVowel: false))
                } else if ch == "g" {
                    segs.append(IpaSegment(ipa: (prevV && nextV) ? "ɣ" : "ɡ", isVowel: false))
                } else if let mapped = isSingle[ch] {
                    segs.append(contentsOf: mapped)
                } else if let c = defaultConsonants[ch] {
                    segs.append(IpaSegment(ipa: c, isVowel: false))
                }
                i += 1
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, rule: .initial)
    }

    // 9. Afrikaans (af)
    private static let afMulti: [MultiRule] = [
        MultiRule("aai", "ɑːi", isVowel: true), MultiRule("eeu", "iːu", isVowel: true),
        MultiRule("ieu", "iːu", isVowel: true), MultiRule("ooi", "oːi", isVowel: true),
        MultiRule("oei", "ui", isVowel: true), MultiRule("aa", "ɑː", isVowel: true),
        MultiRule("ee", "eː", isVowel: true), MultiRule("ie", "i", isVowel: true),
        MultiRule("oo", "oː", isVowel: true), MultiRule("uu", "yː", isVowel: true),
        MultiRule("oe", "u", isVowel: true), MultiRule("eu", "øː", isVowel: true),
        MultiRule("ui", "œy", isVowel: true), MultiRule("ei", "əi", isVowel: true),
        MultiRule("ou", "əu", isVowel: true), MultiRule("au", "əu", isVowel: true),
        MultiRule("ch", "x", isVowel: false), MultiRule("dj", "dʒ", isVowel: false),
        MultiRule("gh", "ɡ", isVowel: false), MultiRule("ng", "ŋ", isVowel: false),
        MultiRule("nk", segments: [IpaSegment(ipa: "ŋ", isVowel: false), IpaSegment(ipa: "k", isVowel: false)]),
        MultiRule("sj", "ʃ", isVowel: false), MultiRule("tj", "tʃ", isVowel: false)
    ]
    private static let afSingle: [Unicode.Scalar: IpaSegment] = [
        "a": IpaSegment(ipa: "a", isVowel: true), "ê": IpaSegment(ipa: "ɛː", isVowel: true),
        "ë": IpaSegment(ipa: "ɛ", isVowel: true), "i": IpaSegment(ipa: "ə", isVowel: true),
        "î": IpaSegment(ipa: "iː", isVowel: true), "ï": IpaSegment(ipa: "i", isVowel: true),
        "o": IpaSegment(ipa: "ɔ", isVowel: true), "ô": IpaSegment(ipa: "ɔː", isVowel: true),
        "u": IpaSegment(ipa: "œ", isVowel: true), "û": IpaSegment(ipa: "œː", isVowel: true),
        "y": IpaSegment(ipa: "əi", isVowel: true), "g": IpaSegment(ipa: "x", isVowel: false),
        "h": IpaSegment(ipa: "ɦ", isVowel: false), "v": IpaSegment(ipa: "f", isVowel: false)
    ]
    static func phonemizeAfrikaans(_ word: [Unicode.Scalar]) -> String {
        let prefixes = ["ver", "her", "ont", "ge", "be"].map { Array($0.unicodeScalars) }
        let hasPrefix = prefixes.contains { word.count >= $0.count + 3 && matches(word, at: 0, $0) }
        var segs: [IpaSegment] = []
        var i = 0
        while i < word.count {
            if let hit = matchRule(word, at: i, in: afMulti) {
                segs.append(contentsOf: hit.segments)
                i += hit.scalars.count
            } else {
                let ch = word[i]
                if ch == "e" {
                    let schwa = (i == word.count - 1 && segs.contains(where: \.isVowel)) || (hasPrefix && i <= 2)
                    segs.append(IpaSegment(ipa: schwa ? "ə" : "ɛ", isVowel: true))
                } else if ch == "d" {
                    segs.append(IpaSegment(ipa: i == word.count - 1 ? "t" : "d", isVowel: false))
                } else if ch == "w" {
                    segs.append(IpaSegment(ipa: i == 0 ? "v" : "w", isVowel: false))
                } else if let mapped = afSingle[ch] {
                    segs.append(mapped)
                } else if let c = defaultConsonants[ch] {
                    segs.append(IpaSegment(ipa: c, isVowel: false))
                }
                i += 1
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, rule: hasPrefix ? .explicitVowel(1) : .initial)
    }

    // 10. Lithuanian (lt)
    private static let ltVowelsMulti: [MultiRule] = [
        MultiRule("ai", "aɪ", isVowel: true), MultiRule("au", "aʊ", isVowel: true),
        MultiRule("ei", "eɪ", isVowel: true), MultiRule("oi", "ɔɪ", isVowel: true),
        MultiRule("ou", "oʊ", isVowel: true), MultiRule("ie", "iɛ", isVowel: true),
        MultiRule("uo", "uɔ", isVowel: true), MultiRule("ch", "x", isVowel: false)
    ]
    private static let ltVowelsSingle: [Unicode.Scalar: String] = [
        "a": "a", "ą": "aː", "e": "ɛ", "ę": "ɛː", "ė": "eː",
        "į": "iː", "y": "iː", "o": "oː", "u": "ʊ", "ų": "uː", "ū": "uː"
    ]
    private static let ltSpecialCons: [Unicode.Scalar: String] = [
        "c": "ts", "č": "tʃ", "h": "ɣ", "š": "ʃ", "ž": "ʒ"
    ]
    static func phonemizeLithuanian(_ word: [Unicode.Scalar]) -> String {
        let frontVowels = "eęėiįy"
        var segs: [IpaSegment] = []
        var i = 0
        while i < word.count {
            if let hit = matchRule(word, at: i, in: ltVowelsMulti) {
                segs.append(contentsOf: hit.segments)
                i += hit.scalars.count
            } else if matches(word, at: i, Array("dž".unicodeScalars))
                || matches(word, at: i, Array("dz".unicodeScalars))
            {
                let base = word[i + 1] == "ž" ? "dʒ" : "dz"
                let pal = i + 2 < word.count && inSet(word[i + 2], frontVowels)
                segs.append(IpaSegment(ipa: pal ? "\(base)ʲ" : base, isVowel: false))
                i += 2
            } else {
                let ch = word[i]
                let nextFront = i + 1 < word.count && inSet(word[i + 1], frontVowels)
                if ch == "i" {
                    let softens =
                        i > 0 && !inSet(word[i - 1], "aąeęėiįyoųūu")
                        && i + 1 < word.count && inSet(word[i + 1], "aąoųūu")
                    if !softens { segs.append(IpaSegment(ipa: "ɪ", isVowel: true)) }
                } else if let v = ltVowelsSingle[ch] {
                    segs.append(IpaSegment(ipa: v, isVowel: true))
                } else if ch == "l" {
                    segs.append(IpaSegment(ipa: nextFront ? "lʲ" : "ɫ", isVowel: false))
                } else if let c = ltSpecialCons[ch] ?? defaultConsonants[ch] {
                    let pal = nextFront && ch != "j" && ch != "h"
                    segs.append(IpaSegment(ipa: pal ? "\(c)ʲ" : c, isVowel: false))
                }
                i += 1
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, rule: .initial)
    }

    // 11. Irish (ga)
    private static let gaVowelGroups: [MultiRule] = [
        MultiRule("aoi", "iː", isVowel: true), MultiRule("uío", "iː", isVowel: true),
        MultiRule("aei", "eː", isVowel: true), MultiRule("eai", "a", isVowel: true),
        MultiRule("eoi", "oː", isVowel: true), MultiRule("iai", "iə", isVowel: true),
        MultiRule("uai", "uə", isVowel: true), MultiRule("ae", "eː", isVowel: true),
        MultiRule("éa", "eː", isVowel: true), MultiRule("éi", "eː", isVowel: true),
        MultiRule("ao", "iː", isVowel: true), MultiRule("ío", "iː", isVowel: true),
        MultiRule("eá", "aː", isVowel: true), MultiRule("ái", "aː", isVowel: true),
        MultiRule("eo", "oː", isVowel: true), MultiRule("eó", "oː", isVowel: true),
        MultiRule("ói", "oː", isVowel: true), MultiRule("iú", "uː", isVowel: true),
        MultiRule("úi", "uː", isVowel: true), MultiRule("ia", "iə", isVowel: true),
        MultiRule("ua", "uə", isVowel: true), MultiRule("ea", "a", isVowel: true),
        MultiRule("ai", "a", isVowel: true), MultiRule("ei", "ɛ", isVowel: true),
        MultiRule("oi", "ɛ", isVowel: true), MultiRule("io", "ɪ", isVowel: true),
        MultiRule("ui", "ɪ", isVowel: true), MultiRule("iu", "ʊ", isVowel: true)
    ]
    private static let gaSingleVowels: [Unicode.Scalar: String] = [
        "a": "a", "á": "aː", "e": "ɛ", "é": "eː", "i": "ɪ", "í": "iː",
        "o": "ɔ", "ó": "oː", "u": "ʊ", "ú": "uː"
    ]
    private static let gaEclipsis: [(prefix: [Unicode.Scalar], broad: String, slender: String)] = [
        (Array("bhf".unicodeScalars), "w", "vʲ"), (Array("mb".unicodeScalars), "m", "mʲ"),
        (Array("gc".unicodeScalars), "ɡ", "ɡʲ"), (Array("nd".unicodeScalars), "n", "nʲ"),
        (Array("ng".unicodeScalars), "ŋ", "ŋ"), (Array("bp".unicodeScalars), "b", "bʲ"),
        (Array("dt".unicodeScalars), "d", "dʲ")
    ]

    private static func isIrishSlender(_ word: [Unicode.Scalar], start: Int, endExclusive: Int) -> Bool {
        let prev = start > 0 && inSet(word[start - 1], "eéií")
        let next = endExclusive < word.count && inSet(word[endExclusive], "eéií")
        return prev || next
    }

    private static func consumeIrishLenition(
        _ word: [Unicode.Scalar], at i: Int, segs: inout [IpaSegment]
    ) -> Int? {
        guard i + 1 < word.count, word[i + 1] == "h" else { return nil }
        let slender = isIrishSlender(word, start: i, endExclusive: i + 2)
        switch word[i] {
        case "f": return 2
        case "b", "m":
            segs.append(IpaSegment(ipa: slender ? "vʲ" : (i == 0 ? "w" : "v"), isVowel: false))
            return 2
        case "c":
            segs.append(IpaSegment(ipa: slender ? "ç" : "x", isVowel: false))
            return 2
        case "d", "g":
            if i == 0 {
                segs.append(IpaSegment(ipa: slender ? "j" : "ɣ", isVowel: false))
            } else if let last = segs.last, last.isVowel, !last.ipa.hasSuffix("ː") {
                segs[segs.count - 1] = IpaSegment(ipa: "\(last.ipa)ː", isVowel: true)
            }
            return 2
        case "p":
            segs.append(IpaSegment(ipa: "f", isVowel: false))
            return 2
        case "s":
            segs.append(IpaSegment(ipa: slender ? "ç" : "h", isVowel: false))
            return 2
        case "t":
            if i + 2 < word.count { segs.append(IpaSegment(ipa: "h", isVowel: false)) }
            return 2
        default: return nil
        }
    }

    static func phonemizeIrish(_ word: [Unicode.Scalar]) -> String {
        var segs: [IpaSegment] = []
        var i = 0
        if let hit = gaEclipsis.first(where: { matches(word, at: 0, $0.prefix) }) {
            let slender = isIrishSlender(word, start: 0, endExclusive: hit.prefix.count)
            segs.append(IpaSegment(ipa: slender ? hit.slender : hit.broad, isVowel: false))
            i = hit.prefix.count
        }
        while i < word.count {
            if let hit = matchRule(word, at: i, in: gaVowelGroups) {
                segs.append(contentsOf: hit.segments)
                i += hit.scalars.count
            } else if let consumed = consumeIrishLenition(word, at: i, segs: &segs) {
                i += consumed
            } else {
                let ch = word[i]
                let slender = isIrishSlender(word, start: i, endExclusive: i + 1)
                if let v = gaSingleVowels[ch] {
                    segs.append(IpaSegment(ipa: v, isVowel: true))
                } else if ch == "s" {
                    segs.append(IpaSegment(ipa: slender ? "ʃ" : "s", isVowel: false))
                } else if ch == "r" {
                    segs.append(IpaSegment(ipa: slender ? "ɾʲ" : "ɾ", isVowel: false))
                } else if ch != "'", let c = defaultConsonants[ch] {
                    let pal = slender && inSet(ch, "bcdfglmnpdt")
                    segs.append(IpaSegment(ipa: pal ? "\(c)ʲ" : c, isVowel: false))
                }
                i += 1
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, rule: .initial)
    }
}
