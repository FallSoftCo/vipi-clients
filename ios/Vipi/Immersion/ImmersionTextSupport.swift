import UIKit

extension NSAttributedString.Key {
    static let vipiOriginalRange = NSAttributedString.Key("co.fallsoft.vipi.original-range")
    static let vipiWordID = NSAttributedString.Key("co.fallsoft.vipi.word-id")
    static let vipiSpokenHighlight = NSAttributedString.Key("co.fallsoft.vipi.spoken-highlight")
}

/// Derives paragraph writing direction from the dominant source language and isolates inline
/// Shallow-immersion practice words using Unicode Bidi isolates (`U+2068` FSI ... `U+2069` PDI).
enum ImmersionBidi {
    static let fsi = "\u{2068}"
    static let pdi = "\u{2069}"
    private static let rtlPrimaryLanguages: Set<String> = [
        "ar", "he", "iw", "fa", "ur", "ps", "sd", "yi", "dv"
    ]

    static func isRTL(language: String?) -> Bool {
        guard let language else { return false }
        let primary =
            language
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .split(whereSeparator: { $0 == "-" || $0 == "_" })
            .first
            .map { String($0).lowercased() } ?? ""
        return rtlPrimaryLanguages.contains(primary)
    }

    static func baseWritingDirection(for language: String?) -> NSWritingDirection {
        guard let language, !language.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return .natural
        }
        return isRTL(language: language) ? .rightToLeft : .leftToRight
    }

    static func isolate(_ text: String) -> String {
        guard !text.isEmpty else { return text }
        return fsi + text + pdi
    }

    static func stripIsolates(_ text: String) -> String {
        text.replacingOccurrences(of: fsi, with: "").replacingOccurrences(of: pdi, with: "")
    }
}

enum ImmersionHighlightRange {
    private static let edgeTrimCharacters: CharacterSet = CharacterSet.punctuationCharacters
        .union(.whitespacesAndNewlines)
        .union(.symbols)

    /// Trims leading and trailing punctuation/whitespace so karaoke highlights wrap only the spoken word
    /// (e.g. `"¡Sí,"` -> `"Sí"`), never bleeding onto adjacent `¡`, `¿`, `,`, `.`, `?`, or `!`.
    static func trimmedWordRange(_ range: NSRange, in text: NSString) -> NSRange {
        guard range.location >= 0, range.length > 0, NSMaxRange(range) <= text.length else {
            return NSRange(location: NSNotFound, length: 0)
        }
        var start = range.location
        var end = NSMaxRange(range)
        while start < end {
            let seq = text.rangeOfComposedCharacterSequence(at: start)
            if text.substring(with: seq).unicodeScalars.allSatisfy({ edgeTrimCharacters.contains($0) }) {
                start = NSMaxRange(seq)
            } else {
                break
            }
        }
        while end > start {
            let seq = text.rangeOfComposedCharacterSequence(at: end - 1)
            if text.substring(with: seq).unicodeScalars.allSatisfy({ edgeTrimCharacters.contains($0) }) {
                end = seq.location
            } else {
                break
            }
        }
        return end > start ? NSRange(location: start, length: end - start) : NSRange(location: NSNotFound, length: 0)
    }
}

final class ImmersionHighlightLayoutManager: NSLayoutManager {
    override func drawBackground(forGlyphRange glyphsToShow: NSRange, at origin: CGPoint) {
        super.drawBackground(forGlyphRange: glyphsToShow, at: origin)
        guard let storage = textStorage, let container = textContainers.first,
            let ctx = UIGraphicsGetCurrentContext()
        else { return }
        let full = storage.string as NSString
        let charRange = characterRange(forGlyphRange: glyphsToShow, actualGlyphRange: nil)
        storage.enumerateAttribute(.vipiSpokenHighlight, in: charRange, options: []) { value, range, _ in
            guard let fill = value as? UIColor else { return }
            let leadPad: CGFloat = {
                guard range.location > 0 else { return 2.0 }
                let prev = full.substring(with: full.rangeOfComposedCharacterSequence(at: range.location - 1))
                return prev.unicodeScalars.allSatisfy({ CharacterSet.whitespacesAndNewlines.contains($0) }) ? 2.0 : 0.5
            }()
            let trailPad: CGFloat = {
                let after = NSMaxRange(range)
                guard after < full.length else { return 2.0 }
                let next = full.substring(with: full.rangeOfComposedCharacterSequence(at: after))
                return next.unicodeScalars.allSatisfy({ CharacterSet.whitespacesAndNewlines.contains($0) }) ? 2.0 : 0.5
            }()
            let highlightGlyphs = glyphRange(forCharacterRange: range, actualCharacterRange: nil)
            enumerateEnclosingRects(
                forGlyphRange: highlightGlyphs,
                withinSelectedGlyphRange: NSRange(location: NSNotFound, length: 0),
                in: container
            ) { rect, _ in
                let pill = CGRect(
                    x: rect.minX + origin.x - leadPad,
                    y: rect.minY + origin.y - 1.0,
                    width: rect.width + leadPad + trailPad,
                    height: rect.height + 2.0
                )
                ctx.saveGState()
                fill.setFill()
                UIBezierPath(roundedRect: pill, cornerRadius: 5).fill()
                ctx.restoreGState()
            }
        }
    }
}
