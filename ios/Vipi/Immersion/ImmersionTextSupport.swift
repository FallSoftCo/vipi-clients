import UIKit

extension NSAttributedString.Key {
    static let vipiOriginalRange = NSAttributedString.Key("co.fallsoft.vipi.original-range")
    static let vipiWordID = NSAttributedString.Key("co.fallsoft.vipi.word-id")
    static let vipiSpokenHighlight = NSAttributedString.Key("co.fallsoft.vipi.spoken-highlight")
    static let vipiVoicePracticeHighlight = NSAttributedString.Key("co.fallsoft.vipi.voice-practice-highlight")
}

/// Derives paragraph writing direction from the dominant source language and isolates inline
/// Shallow-immersion practice words using Unicode Bidi isolates (`U+2068` FSI ... `U+2069` PDI).
enum ImmersionBidi {
    static let fsi = "\u{2068}"
    static let pdi = "\u{2069}"
    private static let rtlPrimaryLanguages: Set<String> = [
        "ar", "he", "iw", "fa", "ur", "ps", "sd", "yi", "ug", "dv", "ku", "ckb"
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

    static func hasStrongRTLScript(_ text: String) -> Bool {
        for scalar in text.unicodeScalars {
            let v = scalar.value
            if (0x0590...0x05FF).contains(v)
                || (0x0600...0x06FF).contains(v)
                || (0x0700...0x074F).contains(v)
                || (0x0750...0x077F).contains(v)
                || (0x0780...0x07BF).contains(v)
                || (0x08A0...0x08FF).contains(v)
                || (0xFB50...0xFDFF).contains(v)
                || (0xFE70...0xFEFF).contains(v)
            {
                return true
            }
        }
        return false
    }

    static func hasStrongLTRScript(_ text: String) -> Bool {
        for scalar in text.unicodeScalars where CharacterSet.letters.contains(scalar) {
            let v = scalar.value
            let isRTL =
                (0x0590...0x05FF).contains(v)
                || (0x0600...0x06FF).contains(v)
                || (0x0700...0x074F).contains(v)
                || (0x0750...0x077F).contains(v)
                || (0x0780...0x07BF).contains(v)
                || (0x08A0...0x08FF).contains(v)
                || (0xFB50...0xFDFF).contains(v)
                || (0xFE70...0xFEFF).contains(v)
            if !isRTL { return true }
        }
        return false
    }

    static func baseWritingDirection(for language: String?) -> NSWritingDirection {
        guard let language, !language.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return .natural
        }
        return isRTL(language: language) ? .rightToLeft : .leftToRight
    }

    /// Resolves explicit paragraph writing direction from actual script scalars first so LTR text
    /// (e.g. English/Spanish outgoing group bubbles in Shallow mode) never renders RTL punctuation
    /// even if language detection returned an RTL code or `nil`.
    static func baseWritingDirection(
        for language: String?, text: String, preferDominantLanguage: Bool = false
    ) -> NSWritingDirection {
        if preferDominantLanguage, let language,
            !language.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        {
            return isRTL(language: language) ? .rightToLeft : .leftToRight
        }
        let hasRTL = hasStrongRTLScript(text)
        let hasLTR = hasStrongLTRScript(text)
        if hasRTL && !hasLTR { return .rightToLeft }
        if hasLTR && !hasRTL { return .leftToRight }
        return isRTL(language: language) ? .rightToLeft : .leftToRight
    }

    static func appendIsolatedToken(
        _ token: NSAttributedString,
        to target: NSMutableAttributedString,
        attributes: [NSAttributedString.Key: Any],
        baseLanguage: String?,
        practiceLanguage: String?,
        value: String
    ) {
        if needsIsolation(baseLanguage: baseLanguage, practiceLanguage: practiceLanguage, text: value) {
            target.append(NSAttributedString(string: fsi, attributes: attributes))
            target.append(token)
            target.append(NSAttributedString(string: pdi, attributes: attributes))
        } else {
            target.append(token)
        }
    }

    static func needsIsolation(baseLanguage: String?, practiceLanguage: String?, text: String) -> Bool {
        isRTL(language: baseLanguage) || isRTL(language: practiceLanguage) || hasStrongRTLScript(text)
    }

    static func isolate(_ text: String) -> String {
        guard !text.isEmpty else { return text }
        return fsi + text + pdi
    }

    struct IsolatedText: Sendable, Equatable {
        let text: String
        let highlights: [NSRange]
    }

    static func isolateInsertedRanges(
        text: String,
        highlights: [NSRange],
        dominantLanguage: String?,
        practiceLanguage: String?
    ) -> IsolatedText {
        guard !highlights.isEmpty else { return IsolatedText(text: text, highlights: highlights) }
        let needsIsolation =
            isRTL(language: dominantLanguage) || isRTL(language: practiceLanguage) || hasStrongRTLScript(text)
        guard needsIsolation else { return IsolatedText(text: text, highlights: highlights) }

        let ns = text as NSString
        var prevEnd = 0
        for range in highlights {
            if range.location < prevEnd || range.length <= 0 || NSMaxRange(range) > ns.length {
                return IsolatedText(text: text, highlights: highlights)
            }
            prevEnd = NSMaxRange(range)
        }

        var out = ""
        out.reserveCapacity(text.count + highlights.count * 2)
        var outUTF16 = 0
        var cursor = 0
        var mapped: [NSRange] = []
        mapped.reserveCapacity(highlights.count)

        for range in highlights {
            if range.location > cursor {
                let prefix = ns.substring(with: NSRange(location: cursor, length: range.location - cursor))
                out += prefix
                outUTF16 += prefix.utf16.count
            }
            out += fsi
            outUTF16 += 1
            let word = ns.substring(with: range)
            let start = outUTF16
            let len = word.utf16.count
            out += word
            outUTF16 += len
            out += pdi
            outUTF16 += 1
            mapped.append(NSRange(location: start, length: len))
            cursor = NSMaxRange(range)
        }
        if cursor < ns.length {
            out += ns.substring(from: cursor)
        }
        return IsolatedText(text: out, highlights: mapped)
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

        // 1. Handmade 2-pass chisel-tip watercolor brush strokes for Voice Practice feedback.
        // Paint `.clear` sage washes first so `.polish` goldenrod/amber pops crisply on top.
        var practiceSpans: [(range: NSRange, info: VoicePracticeInlineHighlight)] = []
        storage.enumerateAttribute(.vipiVoicePracticeHighlight, in: charRange, options: []) { value, range, _ in
            guard let info = value as? VoicePracticeInlineHighlight, range.length > 0 else { return }
            practiceSpans.append((range: range, info: info))
        }
        if !practiceSpans.isEmpty {
            let used = usedRect(for: container)
            let clamp = CGRect(
                x: max(0, origin.x),
                y: max(0, origin.y),
                width: max(container.size.width, used.maxX) + origin.x,
                height: max(used.height + 2, 1)
            )
            let ordered = practiceSpans.sorted { lhs, rhs in
                if lhs.info.status == rhs.info.status { return lhs.range.location < rhs.range.location }
                return lhs.info.status == .clear && rhs.info.status == .polish
            }
            for span in ordered {
                let highlightGlyphs = glyphRange(forCharacterRange: span.range, actualCharacterRange: nil)
                var lineIndex = 0
                enumerateEnclosingRects(
                    forGlyphRange: highlightGlyphs,
                    withinSelectedGlyphRange: NSRange(location: NSNotFound, length: 0),
                    in: container
                ) { rect, _ in
                    let isPolish = span.info.status == .polish
                    let strokeRect = CGRect(
                        x: rect.minX + origin.x,
                        y: rect.minY + origin.y + 0.8,
                        width: rect.width,
                        height: max(4, rect.height - 2.2)
                    )
                    let lineSeed = span.info.seed ^ UInt64(lineIndex &* 0x9e37_79b9)
                    HandmadeHighlighterRenderer.drawTwoPassStroke(
                        in: ctx,
                        rect: strokeRect,
                        seed: lineSeed,
                        status: span.info.status,
                        isDark: span.info.isDark,
                        accompaniesPolish: span.info.accompaniesPolish,
                        horizontalBleed: isPolish ? 4.8 : 3.6,
                        verticalBleed: isPolish ? 2.4 : 1.5,
                        boundsClamp: clamp
                    )
                    lineIndex += 1
                }
            }
        }

        // 2. Spoken karaoke highlight pills (unchanged behavior for audio playback sync).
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
