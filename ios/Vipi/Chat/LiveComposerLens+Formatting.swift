import Foundation
import SwiftUI
import VipiCore

extension LiveComposerLensInput {
    static func shallowAttributedText(
        original: String,
        words: [WordReplacement],
        dominantLanguage: String,
        practiceLanguage: String,
        showReadingGuide: Bool = false,
        typeSize: DynamicTypeSize = .large
    ) -> AttributedString {
        let source = original as NSString
        func renderedWord(_ word: WordReplacement) -> String {
            if showReadingGuide, let guide = word.reading, !guide.isEmpty { return guide }
            return word.target
        }
        let needsIsolation =
            ImmersionBidi.isRTL(language: dominantLanguage)
            || ImmersionBidi.isRTL(language: practiceLanguage)
            || words.contains { ImmersionBidi.hasStrongRTLScript(renderedWord($0)) }
        var output = AttributedString()
        var cursor = 0
        for word in words {
            if word.start > cursor {
                let prefix = source.substring(with: NSRange(location: cursor, length: word.start - cursor))
                var part = AttributedString(prefix)
                part.font = .body
                part.foregroundColor = VipiDesign.ink
                output.append(part)
            }
            if needsIsolation {
                var open = AttributedString(ImmersionBidi.fsi)
                open.font = .body
                open.foregroundColor = VipiDesign.ink
                output.append(open)
            }
            let rendered = renderedWord(word)
            var targetPart = AttributedString(rendered)
            targetPart.font = ArabicTypography.dynamicFont(
                textStyle: .body, weight: .semibold, typeSize: typeSize, for: rendered, language: practiceLanguage)
            targetPart.foregroundColor = VipiDesign.practiceInk
            output.append(targetPart)
            if needsIsolation {
                var close = AttributedString(ImmersionBidi.pdi)
                close.font = .body
                close.foregroundColor = VipiDesign.ink
                output.append(close)
            }
            cursor = word.start + word.length
        }
        if cursor < source.length {
            var tail = AttributedString(source.substring(from: cursor))
            tail.font = .body
            tail.foregroundColor = VipiDesign.ink
            output.append(tail)
        }
        return output
    }
}
