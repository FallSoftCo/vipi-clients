import Foundation
import VipiCore

/// Offline phonemization helpers for Piper voices using `phoneme_type: "pinyin"` (such as Mandarin
/// `zh_CN-chaowen-medium`), reusing Vipi's bundled MIT-licensed `ChineseFullReading` table.
enum PiperPhonemizer {
    private static let pauseTokens: Set<String> = [" ", "，", ",", "、", "：", ":", "；", ";", "—", "…"]
    private static let pinyinPunctuation: Set<String> = [
        "。", ".", "？", "?", "！", "!", "—", "…", "、", "，", ",", "：", ":", "；", ";", " "
    ]

    static func pinyinSentences(
        readings: ChineseFullReading,
        text: String,
        phonemeIdMap: [String: [Int]]
    ) -> [[String]] {
        var result: [[String]] = []
        for sentence in PiperPhonemeEncoder.splitSentences(text) {
            let expanded = PiperPhonemeEncoder.expandMandarinDigits(sentence)
            guard !expanded.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                let resolved = try? readings.resolve(expanded, preserveOpaque: false)
            else { continue }

            var tokens: [String] = []
            tokens.reserveCapacity(resolved.pieces.count * 3)
            var hasSyllable = false

            for piece in resolved.pieces {
                if piece.converted {
                    let syllableTokens = PiperPhonemeEncoder.splitPinyinSyllable(piece.reading)
                    if syllableTokens.count == 3, syllableTokens.allSatisfy({ phonemeIdMap[$0] != nil }) {
                        tokens.append(contentsOf: syllableTokens)
                        hasSyllable = true
                    }
                } else {
                    for scalar in piece.source.unicodeScalars {
                        let symbol = String(scalar)
                        if pinyinPunctuation.contains(symbol), phonemeIdMap[symbol] != nil {
                            let isPause = pauseTokens.contains(symbol)
                            if !isPause || (tokens.last.map { !pauseTokens.contains($0) } ?? false) {
                                tokens.append(symbol)
                            }
                        }
                    }
                }
            }
            if hasSyllable && !tokens.isEmpty {
                result.append(tokens)
            }
        }
        return result
    }
}
