import Foundation

/// Resolved everyday `2...6` word conversational phrase from a user tap or text selection in chat,
/// composer, or grammar popover.
public struct ResolvedConversationalPhrase: Sendable, Equatable, Hashable {
    public let surfaceText: String
    public let canonicalKey: String
    public let language: String
    public let wordCount: Int
    public let startUTF16: Int
    public let endUTF16: Int

    public init(
        surfaceText: String,
        canonicalKey: String,
        language: String,
        wordCount: Int,
        startUTF16: Int,
        endUTF16: Int
    ) {
        self.surfaceText = surfaceText
        self.canonicalKey = canonicalKey
        self.language = language
        self.wordCount = wordCount
        self.startUTF16 = startUTF16
        self.endUTF16 = endUTF16
    }
}

/// Contiguous target-language practice run resolved when a user taps a highlighted word in a
/// Shallow immersion chat bubble.
public struct FocusedPracticeRun: Sendable, Equatable, Hashable {
    public let text: String
    public let startUTF16: Int
    public let endUTF16: Int
    public let wordIndices: [Int]
    public let practiceWordCount: Int
    public let isStudioPhraseEligible: Bool

    public init(
        text: String,
        startUTF16: Int,
        endUTF16: Int,
        wordIndices: [Int],
        practiceWordCount: Int,
        isStudioPhraseEligible: Bool
    ) {
        self.text = text
        self.startUTF16 = startUTF16
        self.endUTF16 = endUTF16
        self.wordIndices = wordIndices
        self.practiceWordCount = practiceWordCount
        self.isStudioPhraseEligible = isStudioPhraseEligible
    }
}

/// Segment emitted by `StudioPhraseResolver.planGreedySubPhraseSpans` when stitching local
/// `studio-phrases-v1` `2...6` word conversational phrases inside longer utterances.
public enum PhraseStitchSegment: Sendable, Equatable, Hashable {
    case phrase(startSpanIndex: Int, endSpanIndexExclusive: Int, canonicalKey: String)
    case singleWord(spanIndex: Int)

    public var wordCount: Int {
        switch self {
        case .phrase(let start, let end, _):
            return end - start
        case .singleWord:
            return 1
        }
    }
}

/// Pure cross-platform conversational phrase resolver for `studio-phrases-v1/` (`65` languages,
/// `.vpack` v2, `license_id = 7`, `2...6` word phrases).
///
/// Enforces 1:1 parity across iOS (`VipiCore`) and Android (`:core`):
/// - `2...6` word eligibility & UTF-16 surrogate-safe text selection extraction for Composer/Popover.
/// - Contiguous `2...6` word practice-run grouping when tapping adjacent immersed words in Chat.
/// - Punctuation-aware greedy `6 -> 2` word sub-phrase segmentation for offline Studio stitching.
/// - Dynamic canonical high-bits bucket routing (`key_hash64 >> (64 - bit_length(num_buckets - 1))`).
/// - Strict exclusion of `VpackLicense.studioVoice` (`license_id = 7`) from Open Licenses.
public enum StudioPhraseResolver: Sendable {

    /// Strictly excludes proprietary generated Studio audio (`license_id = 7`) from Open Licenses
    /// and Creative Commons speaker attribution ledgers.
    public static func isOpenLicenseEligible(_ license: VpackLicense) -> Bool {
        license != .studioVoice
    }

    /// Routes `canonicalPhraseKey` to its lowercase hex bucket (`00..3f` for `num_buckets = 64`)
    /// using canonical high-bits (`key_hash64 >> (64 - (num_buckets - 1).bit_length())`).
    public static func routeBucketHex(
        language: String,
        canonicalPhraseKey: String,
        numBuckets: Int
    ) throws -> String {
        guard PronunciationCatalogParser.isValidBucketCount(numBuckets) else {
            throw PronunciationCatalogError.invalidBucketCount
        }
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !baseLang.isEmpty,
            !canonicalPhraseKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        else {
            throw PronunciationCatalogError.invalidLanguage
        }
        return VpackBucketKey.bucketHex(
            language: baseLang,
            canonicalKey: canonicalPhraseKey,
            bucketCount: numBuckets
        )
    }

    /// Extracts an eligible `2...6` word conversational phrase from a UTF-16 selection range
    /// (`[selectionStartUTF16, selectionEndUTF16)`) in Composer or Popover text.
    ///
    /// Returns `nil` when the selection is collapsed, blank, `< 2` words, or `> 6` words.
    public static func resolveSelectedPhrase(
        in text: String,
        selectionStartUTF16: Int,
        selectionEndUTF16: Int,
        language: String,
        wordCounter: ((String, String) -> Int)? = nil
    ) -> ResolvedConversationalPhrase? {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let ns = text as NSString
        guard !baseLang.isEmpty, ns.length > 0 else { return nil }

        var lo = min(max(min(selectionStartUTF16, selectionEndUTF16), 0), ns.length)
        var hi = min(max(max(selectionStartUTF16, selectionEndUTF16), 0), ns.length)
        if lo > 0 && lo < ns.length && UTF16.isTrailSurrogate(ns.character(at: lo)) {
            lo -= 1
        }
        if hi > 0 && hi < ns.length && UTF16.isTrailSurrogate(ns.character(at: hi)) {
            hi += 1
        }
        guard lo < hi else { return nil }

        let rawSlice = ns.substring(with: NSRange(location: lo, length: hi - lo))
        let trimmed = rawSlice.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }

        let canonicalKey = PronunciationTextNormalizer.normalize(trimmed, language: baseLang)
        guard !canonicalKey.isEmpty else { return nil }

        let count = wordCounter?(trimmed, baseLang) ?? defaultWordCount(trimmed, canonicalLang: baseLang)
        guard PronunciationTextNormalizer.isStudioPhraseWordCount(count) else { return nil }

        let found = (rawSlice as NSString).range(of: trimmed)
        let leadTrim = found.location == NSNotFound ? 0 : found.location
        let resolvedStart = lo + leadTrim
        let resolvedEnd = min(hi, resolvedStart + (trimmed as NSString).length)
        return ResolvedConversationalPhrase(
            surfaceText: trimmed,
            canonicalKey: canonicalKey,
            language: baseLang,
            wordCount: count,
            startUTF16: resolvedStart,
            endUTF16: resolvedEnd
        )
    }

    /// Resolves a tap on `focusedWordIndex` inside `practiceText` where `wordRangesUTF16` are
    /// half-open UTF-16 `Range<Int>`s of highlighted practice words:
    /// - Adjacent practice words separated ONLY by whitespace, punctuation, or Bidi isolate controls
    ///   form a contiguous target-language run.
    /// - If the tapped word belongs to a multi-word contiguous run whose total word count is `2...6`,
    ///   returns the full contiguous conversational phrase run so `studio-phrases-v1/` plays natural
    ///   phrase audio.
    /// - Otherwise (non-adjacent single word like `"agua"` in `"I want pan and agua"`, or `> 6`
    ///   words), returns only the single tapped word entry.
    public static func resolveFocusedPracticeRun(
        in practiceText: String,
        wordRangesUTF16: [Range<Int>],
        focusedWordIndex: Int,
        language: String,
        wordCounter: ((String, String) -> Int)? = nil
    ) -> FocusedPracticeRun? {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        let ns = practiceText as NSString
        guard !baseLang.isEmpty, wordRangesUTF16.indices.contains(focusedWordIndex) else {
            return nil
        }

        var runs: [[Int]] = []
        for idx in wordRangesUTF16.indices {
            let current = wordRangesUTF16[idx]
            guard current.lowerBound >= 0, current.upperBound <= ns.length, !current.isEmpty else {
                return nil
            }
            if let lastRun = runs.last, let prevIdx = lastRun.last {
                let prevRange = wordRangesUTF16[prevIdx]
                if current.lowerBound >= prevRange.upperBound {
                    let gap = ns.substring(
                        with: NSRange(
                            location: prevRange.upperBound,
                            length: current.lowerBound - prevRange.upperBound
                        )
                    )
                    if isPurePhraseConnectorGap(gap) {
                        runs[runs.count - 1].append(idx)
                        continue
                    }
                }
            }
            runs.append([idx])
        }

        guard let containingRun = runs.first(where: { $0.contains(focusedWordIndex) }),
            let firstIdx = containingRun.first,
            let lastIdx = containingRun.last
        else {
            return nil
        }

        if containingRun.count >= 2 {
            let runStart = wordRangesUTF16[firstIdx].lowerBound
            let runEnd = wordRangesUTF16[lastIdx].upperBound
            let runText = ns.substring(with: NSRange(location: runStart, length: runEnd - runStart))
            let runWords =
                wordCounter?(runText, baseLang) ?? defaultWordCount(runText, canonicalLang: baseLang)
            if PronunciationTextNormalizer.isStudioPhraseWordCount(runWords) {
                return FocusedPracticeRun(
                    text: runText,
                    startUTF16: runStart,
                    endUTF16: runEnd,
                    wordIndices: containingRun,
                    practiceWordCount: runWords,
                    isStudioPhraseEligible: true
                )
            }
        }

        let single = wordRangesUTF16[focusedWordIndex]
        let singleText = ns.substring(
            with: NSRange(location: single.lowerBound, length: single.upperBound - single.lowerBound)
        )
        let singleWords =
            wordCounter?(singleText, baseLang) ?? defaultWordCount(singleText, canonicalLang: baseLang)
        return FocusedPracticeRun(
            text: singleText,
            startUTF16: single.lowerBound,
            endUTF16: single.upperBound,
            wordIndices: [focusedWordIndex],
            practiceWordCount: singleWords,
            isStudioPhraseEligible: PronunciationTextNormalizer.isStudioPhraseWordCount(singleWords)
        )
    }

    /// Deterministically segments `spans` into greedy `6 -> 2` word conversational sub-phrases
    /// matching `hasLocalPhraseMatch` (strictly local Core Pack / cached Stage-2 buckets) without
    /// crossing clause or sentence punctuation pauses.
    public static func planGreedySubPhraseSpans(
        _ spans: [PronunciationWordSpan],
        hasLocalPhraseMatch: (String) -> Bool
    ) -> [PhraseStitchSegment] {
        guard !spans.isEmpty else { return [] }
        var result: [PhraseStitchSegment] = []
        result.reserveCapacity(spans.count)
        var i = 0
        while i < spans.count {
            if spans[i].canonicalKey.isEmpty {
                result.append(.singleWord(spanIndex: i))
                i += 1
                continue
            }
            var maxEnd = i + 1
            let limit = min(spans.count, i + PronunciationTextNormalizer.maxStudioPhraseWords)
            while maxEnd < limit {
                let prev = spans[maxEnd - 1]
                let next = spans[maxEnd]
                if prev.pauseNormalMs > PronunciationTextNormalizer.standardGapNormalMs
                    || next.canonicalKey.isEmpty
                {
                    break
                }
                maxEnd += 1
            }

            var matched: PhraseStitchSegment?
            var len = maxEnd - i
            while len >= PronunciationTextNormalizer.minStudioPhraseWords {
                let key = spans[i..<(i + len)].map(\.canonicalKey).joined(separator: " ")
                if !key.isEmpty && hasLocalPhraseMatch(key) {
                    matched = .phrase(
                        startSpanIndex: i,
                        endSpanIndexExclusive: i + len,
                        canonicalKey: key
                    )
                    break
                }
                len -= 1
            }
            if let matched, case .phrase(_, let endExclusive, _) = matched {
                result.append(matched)
                i = endExclusive
            } else {
                result.append(.singleWord(spanIndex: i))
                i += 1
            }
        }
        return result
    }

    /// Returns `true` iff `gap` contains zero letters, digits, or symbol-words (allowing only
    /// whitespace, punctuation, and Unicode Bidi isolate/directional marks).
    public static func isPurePhraseConnectorGap(_ gap: String) -> Bool {
        for scalar in gap.unicodeScalars {
            let v = scalar.value
            if (0x2066...0x2069).contains(v) || v == 0x200E || v == 0x200F || (0x202A...0x202E).contains(v) {
                continue
            }
            switch scalar.properties.generalCategory {
            case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter,
                .decimalNumber, .letterNumber, .otherNumber, .otherSymbol:
                return false
            default:
                continue
            }
        }
        return true
    }

    private static func defaultWordCount(_ text: String, canonicalLang: String) -> Int {
        PronunciationTextNormalizer.tokenize(text, language: canonicalLang).reduce(0) {
            $0 + ($1.canonicalKey.isEmpty ? 0 : 1)
        }
    }
}
