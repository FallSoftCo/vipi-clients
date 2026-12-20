import Foundation

/// Deterministic phonological schwa-deletion romanizer for Indo-Aryan scripts (`hi`, `mr`, `gu`,
/// `bn`) with exact UTF-16 piece alignment for tap-to-speak highlighting.
public enum IndoAryanReadings {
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

    public static let supportedLanguages: Set<String> = ["hi", "mr", "gu", "bn"]

    public static func supports(_ language: String) -> Bool {
        supportedLanguages.contains(language)
    }

    public static func resolve(_ text: String, language: String) -> Result {
        precondition(supports(language), "Unsupported Indo-Aryan reading language: \(language)")
        let utf16 = Array(text.utf16)
        let protected = LexiconReadings.protectedRanges(in: text)
        var pieces: [Piece] = []
        var out = ""
        var offset = 0
        for range in protected {
            if range.location > offset {
                resolveSlice(
                    utf16, start: offset, end: range.location, language: language, pieces: &pieces, out: &out)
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
            resolveSlice(utf16, start: offset, end: utf16.count, language: language, pieces: &pieces, out: &out)
        }
        return Result(reading: out, pieces: pieces)
    }

    private static func resolveSlice(
        _ utf16: [UInt16], start sliceStart: Int, end sliceEnd: Int, language: String,
        pieces: inout [Piece], out: inout String
    ) {
        var i = sliceStart
        while i < sliceEnd {
            let start = i
            if isScriptCodeUnit(utf16[i], language: language) {
                while i < sliceEnd && isScriptCodeUnit(utf16[i], language: language) { i += 1 }
                let word = String(decoding: utf16[start..<i], as: UTF16.self)
                let rendered = romanizeWord(word, language: language)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: word, rendered: rendered))
                out += rendered
            } else {
                while i < sliceEnd && !isScriptCodeUnit(utf16[i], language: language) { i += 1 }
                let literal = String(decoding: utf16[start..<i], as: UTF16.self)
                pieces.append(Piece(startUTF16: start, endUTF16: i, source: literal, rendered: literal))
                out += literal
            }
        }
    }

    private static func isScriptCodeUnit(_ cu: UInt16, language: String) -> Bool {
        switch language {
        case "hi", "mr": return (0x0900...0x0963).contains(cu) || (0x0970...0x097F).contains(cu)
        case "gu": return (0x0A80...0x0AE5).contains(cu) || (0x0AF0...0x0AFF).contains(cu)
        case "bn": return (0x0980...0x09E5).contains(cu) || (0x09F0...0x09FF).contains(cu)
        default: return false
        }
    }

    private enum UnitKind { case consonant, vowel, other }

    private struct Unit {
        let kind: UnitKind
        let base: String
        var vowel: String = ""
        var hasExplicitVowel: Bool = false
        var hasHalant: Bool = false
        var hasAnusvara: Bool = false
        var hasChandrabindu: Bool = false
        var hasVisarga: Bool = false
        let isConjunct: Bool
    }

    private static func romanizeWord(_ word: String, language: String) -> String {
        var units = parseUnits(word, language: language)
        guard !units.isEmpty else { return word }
        applySchwaDeletion(&units, language: language)
        var sb = ""
        for idx in units.indices {
            let u = units[idx]
            sb += u.base
            if u.kind == .consonant { sb += u.vowel }
            if u.hasAnusvara {
                let nextBase = (idx + 1 < units.count && units[idx + 1].kind == .consonant) ? units[idx + 1].base : nil
                sb += homorganicNasal(nextBase)
            }
            if u.hasChandrabindu {
                sb += (idx == units.count - 1) ? "\u{0303}" : "n"
            }
            if u.hasVisarga { sb += "ḥ" }
        }
        return sb
    }

    private static func homorganicNasal(_ nextBase: String?) -> String {
        guard let nextBase else { return "n" }
        if nextBase.hasPrefix("p") || nextBase.hasPrefix("b") || nextBase.hasPrefix("m") { return "m" }
        return "n"
    }

    private static func parseUnits(_ word: String, language: String) -> [Unit] {
        let scalars = Array(word.unicodeScalars.map(\.value))
        var units: [Unit] = []
        let inherent = language == "bn" ? "o" : "a"
        let halant: UInt32 = language == "gu" ? 0x0ACD : (language == "bn" ? 0x09CD : 0x094D)
        let nukta: UInt32 = language == "gu" ? 0x0ABC : (language == "bn" ? 0x09BC : 0x093C)
        let anusvara: UInt32 = language == "gu" ? 0x0A82 : (language == "bn" ? 0x0982 : 0x0902)
        let chandrabindu: UInt32 = language == "gu" ? 0x0A81 : (language == "bn" ? 0x0981 : 0x0901)
        let visarga: UInt32 = language == "gu" ? 0x0A83 : (language == "bn" ? 0x0983 : 0x0903)

        var i = 0
        while i < scalars.count {
            let v = scalars[i]
            if var roman = consonantMap(v, language: language) {
                var next = i + 1
                if next < scalars.count && scalars[next] == nukta {
                    if let nuktaRoman = nuktaConsonant(v, language: language) { roman = nuktaRoman }
                    next += 1
                }
                let afterHalant = units.last?.hasHalant == true
                let isKhandaTa = v == 0x09CE
                var u = Unit(
                    kind: .consonant, base: roman, vowel: isKhandaTa ? "" : inherent,
                    hasExplicitVowel: isKhandaTa, hasHalant: isKhandaTa, isConjunct: afterHalant)
                if next < scalars.count {
                    let m = scalars[next]
                    if m == halant {
                        u.vowel = ""
                        u.hasHalant = true
                        u.hasExplicitVowel = true
                        next += 1
                    } else if let matra = matraMap(m, language: language) {
                        u.vowel = matra
                        u.hasExplicitVowel = true
                        next += 1
                    }
                }
                next = appendTrailingModifiers(
                    scalars, from: next, into: &u, anusvara: anusvara, chandrabindu: chandrabindu, visarga: visarga)
                units.append(u)
                i = next
                continue
            }
            if let indVowel = independentVowelMap(v, language: language) {
                var u = Unit(kind: .vowel, base: indVowel, hasExplicitVowel: true, isConjunct: false)
                let next = appendTrailingModifiers(
                    scalars, from: i + 1, into: &u, anusvara: anusvara, chandrabindu: chandrabindu, visarga: visarga)
                units.append(u)
                i = next
                continue
            }
            if v == anusvara || v == chandrabindu || v == visarga {
                if !units.isEmpty {
                    let last = units.count - 1
                    if v == anusvara { units[last].hasAnusvara = true }
                    if v == chandrabindu { units[last].hasChandrabindu = true }
                    if v == visarga { units[last].hasVisarga = true }
                }
                i += 1
                continue
            }
            if v == 0x200C || v == 0x200D || v == halant || v == nukta || isAvagraha(v) {
                i += 1
                continue
            }
            if let special = specialUnit(for: v) {
                units.append(special)
                i += 1
                continue
            }
            if let s = Unicode.Scalar(v) {
                units.append(Unit(kind: .other, base: String(s), isConjunct: false))
            }
            i += 1
        }
        return units
    }

    private static func appendTrailingModifiers(
        _ scalars: [UInt32], from start: Int, into unit: inout Unit,
        anusvara: UInt32, chandrabindu: UInt32, visarga: UInt32
    ) -> Int {
        var next = start
        while next < scalars.count {
            if scalars[next] == anusvara {
                unit.hasAnusvara = true
            } else if scalars[next] == chandrabindu {
                unit.hasChandrabindu = true
            } else if scalars[next] == visarga {
                unit.hasVisarga = true
            } else {
                break
            }
            next += 1
        }
        return next
    }

    private static func isAvagraha(_ v: UInt32) -> Bool {
        v == 0x093D || v == 0x09BD || v == 0x0ABD
    }

    private static func specialUnit(for v: UInt32) -> Unit? {
        if v == 0x0950 || v == 0x0AD0 {
            return Unit(kind: .vowel, base: "oṃ", hasExplicitVowel: true, isConjunct: false)
        }
        return nil
    }

    private static func applySchwaDeletion(_ units: inout [Unit], language: String) {
        guard units.count > 1 else { return }

        let lastIdx = units.count - 1
        let last = units[lastIdx]
        if last.kind == .consonant && !last.hasExplicitVowel && !last.hasAnusvara && !last.hasChandrabindu
            && !last.hasVisarga && !last.isConjunct
        {
            let prev = units[lastIdx - 1]
            let keepFinalYa = last.base == "y" && (prev.vowel == "i" || prev.vowel == "ī" || prev.vowel == "u")
            let keepBengaliFinalO = language == "bn" && prev.vowel == "o" && units.count == 2 && last.base == "ch"
            if !keepFinalYa && !keepBengaliFinalO {
                units[lastIdx].vowel = ""
            }
        }

        if units.count > 2 {
            for idx in 1..<lastIdx {
                let u = units[idx]
                if u.kind != .consonant || u.hasExplicitVowel || u.hasHalant || u.hasAnusvara || u.hasChandrabindu
                    || u.hasVisarga || u.isConjunct
                {
                    continue
                }
                let prev = units[idx - 1]
                let next = units[idx + 1]
                let prevHasVowel = prev.kind == .vowel || (prev.kind == .consonant && !prev.vowel.isEmpty)
                let nextHasFullVowel =
                    next.kind == .consonant && !next.hasHalant && !next.vowel.isEmpty
                    && (next.hasExplicitVowel || idx + 1 < lastIdx)
                if prevHasVowel && nextHasFullVowel {
                    units[idx].vowel = ""
                }
            }
        }

        if language == "bn" && units.count >= 3 && units[0].kind == .consonant && !units[0].hasExplicitVowel
            && units[0].vowel == "o" && units[1].kind == .consonant && units[1].vowel.isEmpty
        {
            units[0].vowel = "a"
        }
    }

    private static func independentVowelMap(_ v: UInt32, language: String) -> String? {
        switch language {
        case "hi", "mr":
            switch v {
            case 0x0905: return "a"
            case 0x0906: return "ā"
            case 0x0907: return "i"
            case 0x0908: return "ī"
            case 0x0909: return "u"
            case 0x090A: return "ū"
            case 0x090B: return "ṛ"
            case 0x090D, 0x0972: return "ĕ"
            case 0x090E, 0x090F: return "e"
            case 0x0910: return "ai"
            case 0x0911: return "ŏ"
            case 0x0912, 0x0913: return "o"
            case 0x0914: return "au"
            default: return nil
            }
        case "gu":
            switch v {
            case 0x0A85: return "a"
            case 0x0A86: return "ā"
            case 0x0A87: return "i"
            case 0x0A88: return "ī"
            case 0x0A89: return "u"
            case 0x0A8A: return "ū"
            case 0x0A8B: return "ṛ"
            case 0x0A8D: return "ĕ"
            case 0x0A8F: return "e"
            case 0x0A90: return "ai"
            case 0x0A91: return "ŏ"
            case 0x0A93: return "o"
            case 0x0A94: return "au"
            default: return nil
            }
        case "bn":
            switch v {
            case 0x0985: return "o"
            case 0x0986: return "ā"
            case 0x0987: return "i"
            case 0x0988: return "ī"
            case 0x0989: return "u"
            case 0x098A: return "ū"
            case 0x098B: return "ṛ"
            case 0x098F: return "e"
            case 0x0990: return "oi"
            case 0x0993: return "o"
            case 0x0994: return "ou"
            default: return nil
            }
        default: return nil
        }
    }

    private static func matraMap(_ v: UInt32, language: String) -> String? {
        switch language {
        case "hi", "mr":
            switch v {
            case 0x093E: return "ā"
            case 0x093F: return "i"
            case 0x0940: return "ī"
            case 0x0941: return "u"
            case 0x0942: return "ū"
            case 0x0943: return "ṛ"
            case 0x0945: return "ĕ"
            case 0x0946, 0x0947: return "e"
            case 0x0948: return "ai"
            case 0x0949: return "ŏ"
            case 0x094A, 0x094B: return "o"
            case 0x094C: return "au"
            default: return nil
            }
        case "gu":
            switch v {
            case 0x0ABE: return "ā"
            case 0x0ABF: return "i"
            case 0x0AC0: return "ī"
            case 0x0AC1: return "u"
            case 0x0AC2: return "ū"
            case 0x0AC3: return "ṛ"
            case 0x0AC5: return "ĕ"
            case 0x0AC7: return "e"
            case 0x0AC8: return "ai"
            case 0x0AC9: return "ŏ"
            case 0x0ACB: return "o"
            case 0x0ACC: return "au"
            default: return nil
            }
        case "bn":
            switch v {
            case 0x09BE: return "ā"
            case 0x09BF: return "i"
            case 0x09C0: return "ī"
            case 0x09C1: return "u"
            case 0x09C2: return "ū"
            case 0x09C3: return "ṛ"
            case 0x09C7: return "e"
            case 0x09C8: return "oi"
            case 0x09CB: return "o"
            case 0x09CC: return "ou"
            default: return nil
            }
        default: return nil
        }
    }

    private static func consonantMap(_ v: UInt32, language: String) -> String? {
        let base: UInt32 = language == "gu" ? 0x0A95 : (language == "bn" ? 0x0995 : 0x0915)
        if v >= base && v <= base + 38 {
            switch Int(v - base) {
            case 0: return "k"
            case 1: return "kh"
            case 2: return "g"
            case 3: return "gh"
            case 4: return "ṅ"
            case 5: return "c"
            case 6: return "ch"
            case 7: return "j"
            case 8: return "jh"
            case 9: return "ñ"
            case 10: return "ṭ"
            case 11: return "ṭh"
            case 12: return "ḍ"
            case 13: return "ḍh"
            case 14: return "ṇ"
            case 15: return "t"
            case 16: return "th"
            case 17: return "d"
            case 18: return "dh"
            case 19, 20: return "n"
            case 21: return "p"
            case 22: return "ph"
            case 23: return "b"
            case 24: return "bh"
            case 25: return "m"
            case 26: return "y"
            case 27, 28: return "r"
            case 29: return "l"
            case 30, 31: return "ḷ"
            case 32: return language == "bn" ? "b" : "v"
            case 33: return "sh"
            case 34: return "ṣ"
            case 35: return "s"
            case 36: return "h"
            default: return nil
            }
        }
        switch v {
        case 0x0958: return "q"
        case 0x0959: return "kh"
        case 0x095A: return "ġ"
        case 0x095B: return "z"
        case 0x095C, 0x09DC: return "ṛ"
        case 0x095D, 0x09DD: return "ṛh"
        case 0x095E: return "f"
        case 0x095F, 0x09DF: return "y"
        case 0x09CE: return "t"
        default: return nil
        }
    }

    private static func nuktaConsonant(_ v: UInt32, language: String) -> String? {
        switch language {
        case "hi", "mr":
            switch v {
            case 0x0915: return "q"
            case 0x0916: return "kh"
            case 0x0917: return "ġ"
            case 0x091C: return "z"
            case 0x0921: return "ṛ"
            case 0x0922: return "ṛh"
            case 0x092B: return "f"
            case 0x092F: return "y"
            default: return nil
            }
        case "bn":
            switch v {
            case 0x09A1: return "ṛ"
            case 0x09A2: return "ṛh"
            case 0x09AF: return "y"
            default: return nil
            }
        default: return nil
        }
    }
}
