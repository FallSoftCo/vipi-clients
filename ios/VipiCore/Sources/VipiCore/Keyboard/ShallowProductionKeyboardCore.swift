import Foundation

/// Pure cross-platform Wave 2 Built-In Keyboard language-production core (`$0` cost, offline):
/// 1. Auto-fading per-key Latin phonetic keycap hints (`keycapHintAlpha` + hold-to-peek).
/// 2. Shallow Production 1-tap target swap chips driven by encrypted `SpacedExposureStore` words.
/// 3. Mixed-draft Code-Switch Bridge gap word extraction (preserves target tokens & cognates).
///
/// Mirrored 1:1 in Kotlin (`co.fallsoft.vipi.keyboard.ShallowProductionKeyboardCore`) and pinned
/// to canonical golden vectors in `qa/protocol/shallow-production-keyboard-v1.json`.
public enum ShallowProductionKeyboardCore: Sendable {
    public static let fullHintTapCeiling = 4
    public static let midFadeTapCeiling = 20
    public static let masteryTapThreshold = 25
    public static let maxStoredTaps = 30
    public static let missStepBack = 3
    public static let minPrefixChars = 2

    public struct ReadyWordCandidate: Codable, Equatable, Sendable {
        public let knownLemma: String
        public let targetLemma: String
        public let receptiveCount: Int
        public let producedCount: Int
        public let readingHint: String?

        public init(
            knownLemma: String,
            targetLemma: String,
            receptiveCount: Int,
            producedCount: Int = 0,
            readingHint: String? = nil
        ) {
            self.knownLemma = knownLemma
            self.targetLemma = targetLemma
            self.receptiveCount = receptiveCount
            self.producedCount = producedCount
            self.readingHint = readingHint
        }
    }

    public struct ShallowProductionChip: Codable, Equatable, Sendable {
        public let targetText: String
        public let sourceGloss: String
        public let replaceStart: Int
        public let replaceEnd: Int
        public let isProductionNudge: Bool
        public let isExactMatch: Bool
        public let readingHint: String?

        public init(
            targetText: String,
            sourceGloss: String,
            replaceStart: Int,
            replaceEnd: Int,
            isProductionNudge: Bool,
            isExactMatch: Bool,
            readingHint: String? = nil
        ) {
            self.targetText = targetText
            self.sourceGloss = sourceGloss
            self.replaceStart = replaceStart
            self.replaceEnd = replaceEnd
            self.isProductionNudge = isProductionNudge
            self.isExactMatch = isExactMatch
            self.readingHint = readingHint
        }
    }

    public struct CodeSwitchGap: Codable, Equatable, Sendable {
        public let token: String
        public let start: Int
        public let end: Int

        public init(token: String, start: Int, end: Int) {
            self.token = token
            self.start = start
            self.end = end
        }
    }

    /// Computes local per-key Latin phonetic hint opacity (`0.0 ... 1.0`).
    /// Hold-to-peek always restores `1.0` immediately.
    public static func keycapHintAlpha(correctTaps: Int, holdingToPeek: Bool) -> Double {
        if holdingToPeek { return 1.0 }
        let taps = max(0, correctTaps)
        if taps <= fullHintTapCeiling { return 1.0 }
        if taps <= midFadeTapCeiling {
            return max(0.15, 1.0 - Double(taps - fullHintTapCeiling) * 0.053125)
        }
        if taps < masteryTapThreshold {
            return max(0.0, 0.15 - Double(taps - midFadeTapCeiling) * 0.0375)
        }
        return 0.0
    }

    /// Updates a key's local touch-typing mastery counter (never synced off-device).
    public static func updateKeycapMasteryTaps(currentTaps: Int, wasCorrect: Bool) -> Int {
        let clamped = max(0, min(maxStoredTaps, currentTaps))
        if wasCorrect {
            return min(maxStoredTaps, clamped + 1)
        }
        return max(0, clamped - missStepBack)
    }

    /// Ranks up to `maxChips` calm 1-tap Shallow Production swap chips for the active trailing word.
    public static func suggestShallowProductionChips(
        draft: String,
        candidates: [ReadyWordCandidate],
        maxChips: Int = 3
    ) -> [ShallowProductionChip] {
        guard maxChips > 0, !draft.isEmpty, !candidates.isEmpty else { return [] }
        guard let lastChar = draft.last, !lastChar.isWhitespace else { return [] }
        guard let active = trailingActiveToken(in: draft) else { return [] }
        guard active.text.count >= minPrefixChars else { return [] }
        if active.hasProtectedPrefix { return [] }

        let activeLower = active.text.precomposedStringWithCanonicalMapping.lowercased()
        let existingTokens = Set(
            extractWordSpans(in: draft).map { $0.text.precomposedStringWithCanonicalMapping.lowercased() }
        )
        let shouldCapitalize = active.text.first?.isUppercase == true

        var scored: [(chip: ShallowProductionChip, receptiveCount: Int)] = []
        var seenTargets = Set<String>()

        for candidate in candidates {
            let knownLower = candidate.knownLemma
                .trimmingCharacters(in: .whitespacesAndNewlines)
                .precomposedStringWithCanonicalMapping
                .lowercased()
            let targetRaw = candidate.targetLemma.trimmingCharacters(in: .whitespacesAndNewlines)
            let targetLower = targetRaw.precomposedStringWithCanonicalMapping.lowercased()
            guard !knownLower.isEmpty, !targetRaw.isEmpty else { continue }
            if existingTokens.contains(targetLower) { continue }
            if !seenTargets.insert(targetLower).inserted { continue }

            let isExact = knownLower == activeLower
            let isPrefix = !isExact && knownLower.hasPrefix(activeLower)
            guard isExact || isPrefix else { continue }

            let displayTarget = shouldCapitalize ? capitalizeLeadingLetter(targetRaw) : targetRaw
            let chip = ShallowProductionChip(
                targetText: displayTarget,
                sourceGloss: knownLower,
                replaceStart: active.startUtf16,
                replaceEnd: active.endUtf16,
                isProductionNudge: candidate.producedCount == 0,
                isExactMatch: isExact,
                readingHint: candidate.readingHint
            )
            scored.append((chip, candidate.receptiveCount))
        }

        scored.sort { lhs, rhs in
            if lhs.chip.isExactMatch != rhs.chip.isExactMatch { return lhs.chip.isExactMatch }
            if lhs.chip.isProductionNudge != rhs.chip.isProductionNudge {
                return lhs.chip.isProductionNudge
            }
            if lhs.receptiveCount != rhs.receptiveCount {
                return lhs.receptiveCount > rhs.receptiveCount
            }
            return lhs.chip.targetText.localizedStandardCompare(rhs.chip.targetText) == .orderedAscending
        }

        return Array(scored.prefix(maxChips).map(\.chip))
    }

    /// Extracts known-language gap words inside a mixed target+known draft so the Code-Switch Bridge
    /// preserves target words/cognates untouched and bridges only genuine vocabulary gaps.
    public static func detectCodeSwitchGapWords(
        draft: String,
        knownLexicon: Set<String>,
        targetLexicon: Set<String>
    ) -> [CodeSwitchGap] {
        let spans = extractWordSpans(in: draft)
        guard !spans.isEmpty else { return [] }
        let normalizedKnown = Set(knownLexicon.map { $0.precomposedStringWithCanonicalMapping.lowercased() })
        let normalizedTarget = Set(targetLexicon.map { $0.precomposedStringWithCanonicalMapping.lowercased() })

        var hasTargetSignal = false
        var knownExclusive: [CodeSwitchGap] = []

        for span in spans {
            if span.hasProtectedPrefix { continue }
            let lower = span.text.precomposedStringWithCanonicalMapping.lowercased()
            let inKnown = normalizedKnown.contains(lower)
            let inTarget = normalizedTarget.contains(lower) || containsNonLatinLetter(span.text)
            if inTarget && !inKnown {
                hasTargetSignal = true
            } else if inKnown && !inTarget {
                knownExclusive.append(
                    CodeSwitchGap(token: span.text, start: span.startUtf16, end: span.endUtf16)
                )
            }
        }

        guard hasTargetSignal else { return [] }
        return knownExclusive
    }

    private struct WordSpan {
        let text: String
        let startUtf16: Int
        let endUtf16: Int
        let hasProtectedPrefix: Bool
    }

    private static func extractWordSpans(in text: String) -> [WordSpan] {
        var spans: [WordSpan] = []
        let utf16 = text.utf16
        var idx = text.startIndex
        while idx < text.endIndex {
            while idx < text.endIndex && !isWordChar(text[idx]) {
                idx = text.index(after: idx)
            }
            if idx == text.endIndex { break }
            let start = idx
            let hasProtected: Bool
            if start > text.startIndex {
                let prev = text[text.index(before: start)]
                hasProtected = prev == "@" || prev == "#" || prev == "/" || prev == ":"
            } else {
                hasProtected = false
            }
            while idx < text.endIndex && isWordChar(text[idx]) {
                idx = text.index(after: idx)
            }
            let startOffset = utf16.distance(from: text.startIndex, to: start)
            let endOffset = utf16.distance(from: text.startIndex, to: idx)
            spans.append(
                WordSpan(
                    text: String(text[start..<idx]),
                    startUtf16: startOffset,
                    endUtf16: endOffset,
                    hasProtectedPrefix: hasProtected
                )
            )
        }
        return spans
    }

    private static func trailingActiveToken(in text: String) -> WordSpan? {
        let spans = extractWordSpans(in: text)
        guard let last = spans.last, last.endUtf16 == text.utf16.count else { return nil }
        return last
    }

    private static func isWordChar(_ ch: Character) -> Bool {
        ch.unicodeScalars.contains { scalar in
            CharacterSet.letters.contains(scalar) || scalar == "'" || scalar == "’"
        }
    }

    private static func containsNonLatinLetter(_ text: String) -> Bool {
        text.unicodeScalars.contains { scalar in
            CharacterSet.letters.contains(scalar) && scalar.value >= 0x0250
        }
    }

    private static func capitalizeLeadingLetter(_ text: String) -> String {
        guard let first = text.first else { return text }
        return String(first).uppercased() + text.dropFirst()
    }
}
