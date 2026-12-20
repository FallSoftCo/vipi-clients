import Foundation

/// Pure Swift Uyghur Perso-Arabic (UEY) to Uyghur Latin Yëziqi (ULY) phonetic reader.
/// Mirrored identically from Android `UyghurReadings.kt`.
public enum UyghurReadings {
    public struct Piece: Sendable, Equatable {
        public let startUTF16: Int
        public let endUTF16: Int
        public let rendered: String
    }

    public struct Result: Sendable, Equatable {
        public let reading: String
        public let pieces: [Piece]
    }

    private static let letterMap: [Unicode.Scalar: String] = [
        "\u{0627}": "a",  // ا
        "\u{06D5}": "e",  // ە
        "\u{0628}": "b",  // ب
        "\u{067E}": "p",  // پ
        "\u{062A}": "t",  // ت
        "\u{062C}": "j",  // ج
        "\u{0686}": "ch",  // چ
        "\u{062E}": "x",  // خ
        "\u{062F}": "d",  // د
        "\u{0631}": "r",  // ر
        "\u{0632}": "z",  // ز
        "\u{0698}": "zh",  // ژ
        "\u{0633}": "s",  // س
        "\u{0634}": "sh",  // ش
        "\u{063A}": "gh",  // غ
        "\u{0641}": "f",  // ف
        "\u{0642}": "q",  // ق
        "\u{0643}": "k",  // ك
        "\u{06A9}": "k",  // ک (alternate kaf)
        "\u{06AF}": "g",  // گ
        "\u{06AD}": "ng",  // ڭ
        "\u{0644}": "l",  // ل
        "\u{0645}": "m",  // م
        "\u{0646}": "n",  // ن
        "\u{06BE}": "h",  // ھ
        "\u{0647}": "h",  // ه (alternate heh)
        "\u{0648}": "o",  // و
        "\u{06C7}": "u",  // ۇ
        "\u{06C6}": "ö",  // ۆ
        "\u{06C8}": "ü",  // ۈ
        "\u{06CB}": "w",  // ۋ
        "\u{06D0}": "ë",  // ې
        "\u{0649}": "i",  // ى
        "\u{064A}": "y",  // ي
        "\u{06CC}": "i",  // ی (alternate yeh)
        "\u{060C}": ",",  // ،
        "\u{061B}": ";",  // ؛
        "\u{061F}": "?",  // ؟
        "\u{0640}": ""  // tatweel
    ]

    private static let hamza: Unicode.Scalar = "\u{0626}"  // ئ

    private static func isUyghurWordScalar(_ scalar: Unicode.Scalar) -> Bool {
        if scalar == hamza { return true }
        guard letterMap[scalar] != nil else { return false }
        return scalar.properties.isAlphabetic
    }

    public static func resolve(_ text: String) -> Result {
        guard !text.isEmpty else { return Result(reading: "", pieces: []) }
        let scalars = Array(text.unicodeScalars)
        var out = ""
        out.reserveCapacity(text.count * 2)
        var pieces: [Piece] = []
        var utf16Offset = 0
        var i = 0
        while i < scalars.count {
            let s = scalars[i]
            if isUyghurWordScalar(s) {
                let startUTF16 = utf16Offset
                let wordStart = i
                var word = ""
                while i < scalars.count && isUyghurWordScalar(scalars[i]) {
                    let cur = scalars[i]
                    if cur == hamza {
                        if i > wordStart { word.append("'") }
                    } else {
                        word += letterMap[cur] ?? String(cur)
                    }
                    utf16Offset += cur.utf16.count
                    i += 1
                }
                out += word
                pieces.append(Piece(startUTF16: startUTF16, endUTF16: utf16Offset, rendered: word))
            } else {
                let startUTF16 = utf16Offset
                let v = s.value
                let mapped: String
                if (0x0660...0x0669).contains(v), let digit = Unicode.Scalar(0x30 + (v - 0x0660)) {
                    mapped = String(digit)
                } else if (0x06F0...0x06F9).contains(v), let digit = Unicode.Scalar(0x30 + (v - 0x06F0)) {
                    mapped = String(digit)
                } else {
                    mapped = letterMap[s] ?? String(s)
                }
                utf16Offset += s.utf16.count
                out += mapped
                pieces.append(Piece(startUTF16: startUTF16, endUTF16: utf16Offset, rendered: mapped))
                i += 1
            }
        }
        return Result(reading: out, pieces: pieces)
    }

    public static func containsRemainingArabicLetters(_ text: String) -> Bool {
        for scalar in text.unicodeScalars {
            let v = scalar.value
            if (0x0600...0x06FF).contains(v) || (0x0750...0x077F).contains(v) || (0x08A0...0x08FF).contains(v)
                || (0xFB50...0xFDFF).contains(v) || (0xFE70...0xFEFF).contains(v)
            {
                if scalar.properties.isAlphabetic { return true }
            }
        }
        return false
    }
}
