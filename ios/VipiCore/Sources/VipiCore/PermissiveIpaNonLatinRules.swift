import Foundation

/// Clean-room non-Latin orthographic-to-IPA rule tables for Vipi's 5 non-Latin
/// transparent-orthography Piper VITS voices (`ka, mk, be, gu, mr`).
/// Table-driven for low cyclomatic complexity and mirrored identically in Kotlin `:core`.
enum PermissiveIpaNonLatinRules {
    private static func inSet(_ scalar: Unicode.Scalar, _ chars: String) -> Bool {
        chars.unicodeScalars.contains(scalar)
    }

    // 12. Georgian (ka)
    private static let kaTable: [Unicode.Scalar: IpaSegment] = [
        "ა": IpaSegment(ipa: "ɑ", isVowel: true), "ე": IpaSegment(ipa: "ɛ", isVowel: true),
        "ი": IpaSegment(ipa: "i", isVowel: true), "ო": IpaSegment(ipa: "ɔ", isVowel: true),
        "უ": IpaSegment(ipa: "u", isVowel: true), "ბ": IpaSegment(ipa: "b", isVowel: false),
        "გ": IpaSegment(ipa: "ɡ", isVowel: false), "დ": IpaSegment(ipa: "d", isVowel: false),
        "ვ": IpaSegment(ipa: "v", isVowel: false), "ზ": IpaSegment(ipa: "z", isVowel: false),
        "თ": IpaSegment(ipa: "tʰ", isVowel: false), "კ": IpaSegment(ipa: "k", isVowel: false),
        "ლ": IpaSegment(ipa: "l", isVowel: false), "მ": IpaSegment(ipa: "m", isVowel: false),
        "ნ": IpaSegment(ipa: "n", isVowel: false), "პ": IpaSegment(ipa: "p", isVowel: false),
        "ჟ": IpaSegment(ipa: "ʒ", isVowel: false), "რ": IpaSegment(ipa: "ɾ", isVowel: false),
        "ს": IpaSegment(ipa: "s", isVowel: false), "ტ": IpaSegment(ipa: "t", isVowel: false),
        "ფ": IpaSegment(ipa: "pʰ", isVowel: false), "ქ": IpaSegment(ipa: "kʰ", isVowel: false),
        "ღ": IpaSegment(ipa: "ʁ", isVowel: false), "ყ": IpaSegment(ipa: "q", isVowel: false),
        "შ": IpaSegment(ipa: "ʃ", isVowel: false), "ჩ": IpaSegment(ipa: "tʃʰ", isVowel: false),
        "ც": IpaSegment(ipa: "tsʰ", isVowel: false), "ძ": IpaSegment(ipa: "dz", isVowel: false),
        "წ": IpaSegment(ipa: "ts", isVowel: false), "ჭ": IpaSegment(ipa: "tʃ", isVowel: false),
        "ხ": IpaSegment(ipa: "χ", isVowel: false), "ჯ": IpaSegment(ipa: "dʒ", isVowel: false),
        "ჰ": IpaSegment(ipa: "h", isVowel: false)
    ]

    static func phonemizeGeorgian(_ word: [Unicode.Scalar]) -> String {
        var segs: [IpaSegment] = []
        segs.reserveCapacity(word.count)
        for ch in word {
            let v = ch.value
            let c: Unicode.Scalar =
                (v >= 0x1C90 && v <= 0x1CBA) ? (Unicode.Scalar(v - 0x1C90 + 0x10D0) ?? ch) : ch
            if let mapped = kaTable[c] { segs.append(mapped) }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, rule: .initial)
    }

    // 13. Macedonian (mk)
    private static let mkTable: [Unicode.Scalar: IpaSegment] = [
        "а": IpaSegment(ipa: "a", isVowel: true), "е": IpaSegment(ipa: "ɛ", isVowel: true),
        "ѐ": IpaSegment(ipa: "ɛ", isVowel: true), "и": IpaSegment(ipa: "i", isVowel: true),
        "ѝ": IpaSegment(ipa: "i", isVowel: true), "о": IpaSegment(ipa: "ɔ", isVowel: true),
        "у": IpaSegment(ipa: "u", isVowel: true), "б": IpaSegment(ipa: "b", isVowel: false),
        "в": IpaSegment(ipa: "v", isVowel: false), "г": IpaSegment(ipa: "ɡ", isVowel: false),
        "д": IpaSegment(ipa: "d", isVowel: false), "ѓ": IpaSegment(ipa: "ɟ", isVowel: false),
        "ж": IpaSegment(ipa: "ʒ", isVowel: false), "з": IpaSegment(ipa: "z", isVowel: false),
        "ѕ": IpaSegment(ipa: "dz", isVowel: false), "ј": IpaSegment(ipa: "j", isVowel: false),
        "к": IpaSegment(ipa: "k", isVowel: false), "љ": IpaSegment(ipa: "ʎ", isVowel: false),
        "м": IpaSegment(ipa: "m", isVowel: false), "н": IpaSegment(ipa: "n", isVowel: false),
        "њ": IpaSegment(ipa: "ɲ", isVowel: false), "п": IpaSegment(ipa: "p", isVowel: false),
        "р": IpaSegment(ipa: "r", isVowel: false), "с": IpaSegment(ipa: "s", isVowel: false),
        "т": IpaSegment(ipa: "t", isVowel: false), "ќ": IpaSegment(ipa: "c", isVowel: false),
        "ф": IpaSegment(ipa: "f", isVowel: false), "х": IpaSegment(ipa: "x", isVowel: false),
        "ц": IpaSegment(ipa: "ts", isVowel: false), "ч": IpaSegment(ipa: "tʃ", isVowel: false),
        "џ": IpaSegment(ipa: "dʒ", isVowel: false), "ш": IpaSegment(ipa: "ʃ", isVowel: false)
    ]
    private static let mkFinalDevoiced: [Unicode.Scalar: String] = [
        "б": "p", "в": "f", "г": "k", "д": "t", "ѓ": "c", "ж": "ʃ", "з": "s", "ѕ": "ts", "џ": "tʃ"
    ]

    static func phonemizeMacedonian(_ word: [Unicode.Scalar]) -> String {
        var segs: [IpaSegment] = []
        segs.reserveCapacity(word.count)
        for i in word.indices {
            let ch = word[i]
            if ch == "л" {
                let soft = i + 1 < word.count && inSet(word[i + 1], "еиј")
                segs.append(IpaSegment(ipa: soft ? "l" : "ɫ", isVowel: false))
            } else if i == word.count - 1, let dev = mkFinalDevoiced[ch] {
                segs.append(IpaSegment(ipa: dev, isVowel: false))
            } else if let mapped = mkTable[ch] {
                segs.append(mapped)
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, rule: .antepenultimate)
    }

    // 14. Belarusian (be)
    private static let bePlainVowels: [Unicode.Scalar: String] = [
        "а": "a", "о": "ɔ", "у": "u", "ы": "ɨ", "э": "ɛ", "і": "i"
    ]
    private static let beIotatedVowels: [Unicode.Scalar: String] = [
        "е": "ɛ", "ё": "ɔ", "ю": "u", "я": "a"
    ]
    private static let beConsonants: [Unicode.Scalar: String] = [
        "б": "b", "в": "v", "г": "ɣ", "д": "d", "ж": "ʒ", "з": "z", "к": "k",
        "м": "m", "н": "n", "п": "p", "р": "r", "с": "s", "т": "t", "ф": "f",
        "х": "x", "ц": "ts", "ч": "tʃ", "ш": "ʃ"
    ]
    private static let beFinalDevoiced: [Unicode.Scalar: String] = [
        "б": "p", "в": "f", "г": "x", "д": "t", "ж": "ʃ", "з": "s"
    ]

    private static func isBelarusianPalatal(_ word: [Unicode.Scalar], nextIndex: Int) -> Bool {
        nextIndex < word.count && inSet(word[nextIndex], "еёіюяь")
    }

    private static func belarusianDigraph(_ word: [Unicode.Scalar], at i: Int) -> String? {
        guard word[i] == "д", i + 1 < word.count else { return nil }
        let second = word[i + 1]
        let isEnd = i + 2 == word.count
        if second == "з" {
            if isEnd { return "ts" }
            return isBelarusianPalatal(word, nextIndex: i + 2) ? "dzʲ" : "dz"
        }
        if second == "ж" {
            return isEnd ? "tʃ" : "dʒ"
        }
        return nil
    }

    private static func belarusianConsonant(_ word: [Unicode.Scalar], at i: Int) -> String? {
        let ch = word[i]
        let nextPal = isBelarusianPalatal(word, nextIndex: i + 1)
        let base: String?
        if ch == "л" {
            base = nextPal ? "l" : "ɫ"
        } else {
            base = (i == word.count - 1 ? beFinalDevoiced[ch] : nil) ?? beConsonants[ch]
        }
        guard let base else { return nil }
        return (nextPal && !inSet(ch, "жшчрц")) ? "\(base)ʲ" : base
    }

    static func phonemizeBelarusian(_ word: [Unicode.Scalar]) -> String {
        var segs: [IpaSegment] = []
        var yoVowelIndex: Int?
        var vowelCount = 0
        var i = 0
        while i < word.count {
            let ch = word[i]
            if let digraph = belarusianDigraph(word, at: i) {
                segs.append(IpaSegment(ipa: digraph, isVowel: false))
                i += 2
                continue
            }
            if let plainV = bePlainVowels[ch] {
                segs.append(IpaSegment(ipa: plainV, isVowel: true))
                vowelCount += 1
            } else if let iotV = beIotatedVowels[ch] {
                if i == 0 || inSet(word[i - 1], "аеёіоуыэюяь'") {
                    segs.append(IpaSegment(ipa: "j", isVowel: false))
                }
                segs.append(IpaSegment(ipa: iotV, isVowel: true))
                if ch == "ё" { yoVowelIndex = vowelCount }
                vowelCount += 1
            } else if ch == "ў" || ch == "й" {
                segs.append(IpaSegment(ipa: ch == "ў" ? "w" : "j", isVowel: false))
            } else if let cons = belarusianConsonant(word, at: i) {
                segs.append(IpaSegment(ipa: cons, isVowel: false))
            }
            i += 1
        }
        return PermissiveIpaPhonemizer.applyStress(
            segs, rule: yoVowelIndex.map { .explicitVowel($0) } ?? .penultimate)
    }

    // 15. Gujarati (gu) & 16. Marathi (mr) — shared Indic abugida driver.
    private static let guIndVowels: [Unicode.Scalar: String] = [
        "અ": "ə", "આ": "ɑː", "ઇ": "i", "ઈ": "iː", "ઉ": "u", "ઊ": "uː", "ઋ": "ɾu",
        "ઍ": "æ", "એ": "e", "ઐ": "əi", "ઑ": "ɔ", "ઓ": "o", "ઔ": "əu"
    ]
    private static let guConsonants: [Unicode.Scalar: String] = [
        "ક": "k", "ખ": "kʰ", "ગ": "ɡ", "ઘ": "ɡʰ", "ઙ": "ŋ",
        "ચ": "tʃ", "છ": "tʃʰ", "જ": "dʒ", "ઝ": "dʒʰ", "ઞ": "ɲ",
        "ટ": "ʈ", "ઠ": "ʈʰ", "ડ": "ɖ", "ઢ": "ɖʰ", "ણ": "ɳ",
        "ત": "t", "થ": "tʰ", "દ": "d", "ધ": "dʰ", "ન": "n",
        "પ": "p", "ફ": "pʰ", "બ": "b", "ભ": "bʰ", "મ": "m",
        "ય": "j", "ર": "ɾ", "લ": "l", "ળ": "ɭ", "વ": "ʋ",
        "શ": "ʃ", "ષ": "ʂ", "સ": "s", "હ": "ɦ"
    ]
    private static let guMatras: [Unicode.Scalar: String] = [
        "\u{0ABE}": "ɑː", "\u{0ABF}": "i", "\u{0AC0}": "iː", "\u{0AC1}": "u", "\u{0AC2}": "uː",
        "\u{0AC3}": "ɾu", "\u{0AC5}": "æ", "\u{0AC7}": "e", "\u{0AC8}": "əi",
        "\u{0AC9}": "ɔ", "\u{0ACB}": "o", "\u{0ACC}": "əu"
    ]

    private static let mrIndVowels: [Unicode.Scalar: String] = [
        "अ": "ə", "आ": "ɑː", "इ": "i", "ई": "iː", "उ": "u", "ऊ": "uː", "ऋ": "ɾu",
        "ऍ": "æ", "ॲ": "æ", "ए": "e", "ऐ": "əi", "ऑ": "ɔ", "ओ": "o", "औ": "əu"
    ]
    private static let mrConsonants: [Unicode.Scalar: String] = [
        "क": "k", "ख": "kʰ", "ग": "ɡ", "घ": "ɡʰ", "ङ": "ŋ",
        "च": "tʃ", "छ": "tʃʰ", "ज": "dʒ", "झ": "dʒʰ", "ञ": "ɲ",
        "ट": "ʈ", "ठ": "ʈʰ", "ड": "ɖ", "ढ": "ɖʰ", "ण": "ɳ",
        "त": "t", "थ": "tʰ", "द": "d", "ध": "dʰ", "न": "n",
        "प": "p", "फ": "pʰ", "ब": "b", "भ": "bʰ", "म": "m",
        "य": "j", "र": "ɾ", "ल": "l", "ळ": "ɭ", "व": "ʋ",
        "श": "ʃ", "ष": "ʂ", "स": "s", "ह": "ɦ"
    ]
    private static let mrNuktaConsonants: [Unicode.Scalar: String] = [
        "क": "q", "ख": "x", "ग": "ɣ", "ज": "z", "ड": "ɽ", "ढ": "ɽʰ", "फ": "f"
    ]
    private static let mrMatras: [Unicode.Scalar: String] = [
        "\u{093E}": "ɑː", "\u{093F}": "i", "\u{0940}": "iː", "\u{0941}": "u", "\u{0942}": "uː",
        "\u{0943}": "ɾu", "\u{0945}": "æ", "\u{0947}": "e", "\u{0948}": "əi",
        "\u{0949}": "ɔ", "\u{094B}": "o", "\u{094C}": "əu"
    ]

    private struct IndicScriptConfig: Sendable {
        let indVowels: [Unicode.Scalar: String]
        let consonants: [Unicode.Scalar: String]
        let nuktaConsonants: [Unicode.Scalar: String]
        let matras: [Unicode.Scalar: String]
        let virama: Unicode.Scalar
        let nukta: Unicode.Scalar?
        let anusvara: Unicode.Scalar
        let chandrabindu: Unicode.Scalar
        let visarga: Unicode.Scalar
        let modifiers: String
        let velarStops: String
        let palatalStops: String
        let retroflexStops: String
        let labialStops: String
    }

    private static let guConfig = IndicScriptConfig(
        indVowels: guIndVowels, consonants: guConsonants, nuktaConsonants: [:], matras: guMatras,
        virama: "\u{0ACD}", nukta: nil, anusvara: "\u{0A82}", chandrabindu: "\u{0A81}", visarga: "\u{0A83}",
        modifiers: "\u{0A82}\u{0A81}\u{0A83}", velarStops: "કખગઘ", palatalStops: "ચછજઝ",
        retroflexStops: "ટઠડઢ", labialStops: "પફબભમ")

    private static let mrConfig = IndicScriptConfig(
        indVowels: mrIndVowels, consonants: mrConsonants, nuktaConsonants: mrNuktaConsonants, matras: mrMatras,
        virama: "\u{094D}", nukta: "\u{093C}", anusvara: "\u{0902}", chandrabindu: "\u{0901}", visarga: "\u{0903}",
        modifiers: "\u{0902}\u{0901}\u{0903}", velarStops: "कखगघ", palatalStops: "चछजझ",
        retroflexStops: "टठडढ", labialStops: "पफबभम")

    static func phonemizeGujarati(_ word: [Unicode.Scalar]) -> String {
        phonemizeIndic(word, config: guConfig)
    }

    static func phonemizeMarathi(_ word: [Unicode.Scalar]) -> String {
        phonemizeIndic(word, config: mrConfig)
    }

    private static func phonemizeIndic(_ word: [Unicode.Scalar], config: IndicScriptConfig) -> String {
        var segs: [IpaSegment] = []
        var i = 0
        while i < word.count {
            let ch = word[i]
            if let v = config.indVowels[ch] {
                segs.append(IpaSegment(ipa: v, isVowel: true))
                i += 1
                continue
            }
            let hasNukta = config.nukta.map { i + 1 < word.count && word[i + 1] == $0 } ?? false
            let cons = (hasNukta ? config.nuktaConsonants[ch] : nil) ?? config.consonants[ch]
            if let cons {
                segs.append(IpaSegment(ipa: cons, isVowel: false))
                let afterIdx = hasNukta ? i + 2 : i + 1
                let next: Unicode.Scalar? = afterIdx < word.count ? word[afterIdx] : nil
                if next == config.virama {
                    i = afterIdx + 1
                } else if let next, let matra = config.matras[next] {
                    segs.append(IpaSegment(ipa: matra, isVowel: true))
                    i = afterIdx + 1
                } else {
                    let atEnd =
                        afterIdx >= word.count
                        || (afterIdx == word.count - 1 && inSet(word[afterIdx], config.modifiers))
                    let afterVirama = i > 0 && word[i - 1] == config.virama
                    if !(atEnd && segs.contains(where: \.isVowel) && !afterVirama) {
                        segs.append(IpaSegment(ipa: "ə", isVowel: true))
                    }
                    i = afterIdx
                }
                continue
            }
            if ch == config.anusvara {
                let next: Unicode.Scalar? = i + 1 < word.count ? word[i + 1] : nil
                segs.append(IpaSegment(ipa: nasalForNextStop(next, config: config), isVowel: false))
            } else if ch == config.chandrabindu {
                segs.append(IpaSegment(ipa: "\u{0303}", isVowel: false))
            } else if ch == config.visarga {
                segs.append(IpaSegment(ipa: "ɦ", isVowel: false))
            }
            i += 1
        }
        return PermissiveIpaPhonemizer.applyStress(segs, rule: .initial)
    }

    private static func nasalForNextStop(_ next: Unicode.Scalar?, config: IndicScriptConfig) -> String {
        guard let next else { return "n" }
        if inSet(next, config.velarStops) { return "ŋ" }
        if inSet(next, config.palatalStops) { return "ɲ" }
        if inSet(next, config.retroflexStops) { return "ɳ" }
        if inSet(next, config.labialStops) { return "m" }
        return "n"
    }
}
