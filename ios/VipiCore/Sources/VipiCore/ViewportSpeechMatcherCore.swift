import Foundation

/// Sub-2ms cross-platform Viewport Speech Matcher & Global Triple-Tap policy core:
/// matches a learner's spoken IPA sequence (from `Dual-Head v3`) against any currently visible
/// target-language candidate on screen (full message, sub-phrase, or single word) using
/// phonetic-feature-weighted edit distance so mispronounced words still lock onto the intended
/// visible text, with gentle spatial proximity tie-breaking and strict noise/chatter rejection.
public enum ViewportSpeechMatcherCore {
    public static let tripleTapWindowMs: Int64 = 240
    public static let vadEndpointSilenceMs: Int64 = 420
    public static let minUtteranceSpeechMs: Int64 = 220
    public static let maxUtteranceMs: Int64 = 6_000
    public static let idleAutoSleepMs: Int64 = 8_000
    public static let minMatchConfidence: Double = 0.56
    public static let spatialTieBreakWeight: Double = 0.06
    public static let consumesImmersionQuota: Bool = false

    public enum SourceKind: String, Equatable, Sendable {
        case chatBubble
        case voiceNoteCaption
        case photoVisionTag
        case readerParagraph
        case grammarStage
        case composerLens
        case meChip
    }

    public struct VisibleSpeechCandidate: Equatable, Sendable {
        public let id: String
        public let text: String
        public let language: String
        public let centerYNormalized: Double
        public let readingHint: String?
        public let ipaHint: String?
        public let hasReferenceAudio: Bool
        public let sourceKind: SourceKind

        public init(
            id: String,
            text: String,
            language: String,
            centerYNormalized: Double,
            readingHint: String? = nil,
            ipaHint: String? = nil,
            hasReferenceAudio: Bool = false,
            sourceKind: SourceKind = .chatBubble
        ) {
            self.id = id
            self.text = text
            self.language = language
            self.centerYNormalized = centerYNormalized
            self.readingHint = readingHint
            self.ipaHint = ipaHint
            self.hasReferenceAudio = hasReferenceAudio
            self.sourceKind = sourceKind
        }
    }

    public struct WordTokenSpan: Equatable, Sendable {
        public let wordIndex: Int
        public let surface: String
        public let charStart: Int
        public let charEndExclusive: Int
        public let ipaTokens: [String]
    }

    public struct ViewportMatchResult: Equatable, Sendable {
        public let candidateID: String
        public let matchedText: String
        public let wordStart: Int
        public let wordEndInclusive: Int
        public let charStart: Int
        public let charEndExclusive: Int
        public let language: String
        public let confidence: Double
        public let acousticSimilarity: Double
        public let matchedWordTokens: [WordTokenSpan]
        public let hasReferenceAudio: Bool
        public let sourceKind: SourceKind

        public init(
            candidateID: String,
            matchedText: String,
            wordStart: Int,
            wordEndInclusive: Int,
            charStart: Int,
            charEndExclusive: Int,
            language: String,
            confidence: Double,
            acousticSimilarity: Double,
            matchedWordTokens: [WordTokenSpan],
            hasReferenceAudio: Bool,
            sourceKind: SourceKind
        ) {
            self.candidateID = candidateID
            self.matchedText = matchedText
            self.wordStart = wordStart
            self.wordEndInclusive = wordEndInclusive
            self.charStart = charStart
            self.charEndExclusive = charEndExclusive
            self.language = language
            self.confidence = confidence
            self.acousticSimilarity = acousticSimilarity
            self.matchedWordTokens = matchedWordTokens
            self.hasReferenceAudio = hasReferenceAudio
            self.sourceKind = sourceKind
        }
    }

    public enum VadEvent: String, Equatable, Sendable {
        case idle
        case speaking
        case utteranceReady
        case autoSleep
    }

    public struct VadFrameState: Equatable, Sendable {
        public var speechActive: Bool
        public var speechMs: Int64
        public var trailingSilenceMs: Int64
        public var idleMs: Int64

        public init(
            speechActive: Bool = false,
            speechMs: Int64 = 0,
            trailingSilenceMs: Int64 = 0,
            idleMs: Int64 = 0
        ) {
            self.speechActive = speechActive
            self.speechMs = speechMs
            self.trailingSilenceMs = trailingSilenceMs
            self.idleMs = idleMs
        }
    }

    public static func stepVadFrame(
        state: VadFrameState,
        frameRms: Double,
        frameMs: Int64 = 20,
        speechThreshold: Double = 0.018
    ) -> (VadFrameState, VadEvent) {
        if frameRms >= speechThreshold {
            let nextSpeechMs = state.speechMs + frameMs
            let next = VadFrameState(speechActive: true, speechMs: nextSpeechMs)
            return nextSpeechMs >= maxUtteranceMs ? (VadFrameState(), .utteranceReady) : (next, .speaking)
        }
        if state.speechActive {
            let nextSilence = state.trailingSilenceMs + frameMs
            if nextSilence >= vadEndpointSilenceMs {
                return state.speechMs >= minUtteranceSpeechMs
                    ? (VadFrameState(), .utteranceReady)
                    : (VadFrameState(idleMs: nextSilence), .idle)
            }
            var updated = state
            updated.trailingSilenceMs = nextSilence
            return (updated, .speaking)
        }
        let nextIdle = state.idleMs + frameMs
        return (VadFrameState(idleMs: nextIdle), nextIdle >= idleAutoSleepMs ? .autoSleep : .idle)
    }

    public static func frameRms(_ samples: [Float]) -> Double {
        guard !samples.isEmpty else { return 0.0 }
        var sumSq = 0.0
        for s in samples { sumSq += Double(s) * Double(s) }
        return sqrt(sumSq / Double(samples.count))
    }

    public static func matchVisibleCandidate(
        spokenIpaTokens: [String],
        candidates: [VisibleSpeechCandidate],
        anchorYNormalized: Double? = nil
    ) -> ViewportMatchResult? {
        let spoken = spokenIpaTokens.compactMap(normalizePhoneme)
        guard spoken.count >= 2, !candidates.isEmpty else { return nil }
        var best: ViewportMatchResult? = nil
        var bestRank = -Double.infinity
        for candidate in candidates {
            if let pair = bestSpanInCandidate(
                spoken: spoken, candidate: candidate, anchorYNormalized: anchorYNormalized),
                pair.1 > bestRank
            {
                bestRank = pair.1
                best = pair.0
            }
        }
        return best
    }

    private static func bestSpanInCandidate(
        spoken: [String],
        candidate: VisibleSpeechCandidate,
        anchorYNormalized: Double?
    ) -> (ViewportMatchResult, Double)? {
        let spans = tokenizeWithIpa(
            text: candidate.text, language: candidate.language,
            readingHint: candidate.readingHint, ipaHint: candidate.ipaHint
        )
        guard !spans.isEmpty else { return nil }
        let spatialBonus =
            anchorYNormalized.map {
                (1.0 - min(1.0, max(0.0, abs(candidate.centerYNormalized - $0)))) * spatialTieBreakWeight
            } ?? 0.0

        var best: (ViewportMatchResult, Double)? = nil
        let maxWindow = min(spans.count, 8)
        let utf16 = candidate.text as NSString
        for startIdx in 0..<spans.count {
            var concatIpa: [String] = []
            concatIpa.reserveCapacity(24)
            for endIdx in startIdx..<min(spans.count, startIdx + maxWindow) {
                concatIpa.append(contentsOf: spans[endIdx].ipaTokens)
                guard !concatIpa.isEmpty else { continue }
                let ratio = Double(min(spoken.count, concatIpa.count)) / Double(max(spoken.count, concatIpa.count))
                guard ratio >= 0.42 else { continue }
                let sim = phoneticSimilarity(spoken, concatIpa)
                guard sim >= minMatchConfidence else { continue }
                let spanBonus = (startIdx == 0 && endIdx == spans.count - 1) ? 0.015 : 0.0
                let rank = sim + spatialBonus + spanBonus
                if best == nil || rank > best!.1 {
                    let cStart = spans[startIdx].charStart
                    let cEnd = spans[endIdx].charEndExclusive
                    let slice = utf16.substring(with: NSRange(location: cStart, length: max(0, cEnd - cStart)))
                    best = (
                        ViewportMatchResult(
                            candidateID: candidate.id, matchedText: slice,
                            wordStart: startIdx, wordEndInclusive: endIdx,
                            charStart: cStart, charEndExclusive: cEnd,
                            language: candidate.language, confidence: min(1.0, sim),
                            acousticSimilarity: sim, matchedWordTokens: Array(spans[startIdx...endIdx]),
                            hasReferenceAudio: candidate.hasReferenceAudio, sourceKind: candidate.sourceKind
                        ),
                        rank
                    )
                }
            }
        }
        return best
    }

    public static func tokenizeWithIpa(
        text: String,
        language: String,
        readingHint: String? = nil,
        ipaHint: String? = nil
    ) -> [WordTokenSpan] {
        let rawWords = extractWordSpans(text)
        guard !rawWords.isEmpty else { return [] }
        let lang = canonicalLang(language)
        if let fromIpa = tokenizeFromIpaHint(rawWords: rawWords, ipaHint: ipaHint) { return fromIpa }

        let readingWords =
            (readingHint?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false)
            ? extractWordSpans(readingHint!) : []
        return rawWords.enumerated().map { idx, w in
            let src: String
            if readingWords.count == rawWords.count {
                src = readingWords[idx].surface
            } else if rawWords.count == 1, let readingHint,
                !readingHint.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            {
                src = readingHint
            } else {
                src = w.surface
            }
            return WordTokenSpan(
                wordIndex: idx, surface: w.surface, charStart: w.start, charEndExclusive: w.end,
                ipaTokens: approximateWordIpa(src, language: lang)
            )
        }
    }

    private static func tokenizeFromIpaHint(rawWords: [RawSpan], ipaHint: String?) -> [WordTokenSpan]? {
        guard let ipaHint, !ipaHint.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        let groups = ipaHint.split(whereSeparator: \.isWhitespace).map(String.init)
        if groups.count == rawWords.count {
            return rawWords.enumerated().map { idx, w in
                WordTokenSpan(
                    wordIndex: idx, surface: w.surface, charStart: w.start, charEndExclusive: w.end,
                    ipaTokens: splitIpaString(groups[idx]))
            }
        }
        if rawWords.count == 1 {
            return [
                WordTokenSpan(
                    wordIndex: 0, surface: rawWords[0].surface, charStart: rawWords[0].start,
                    charEndExclusive: rawWords[0].end, ipaTokens: splitIpaString(ipaHint))
            ]
        }
        return nil
    }

    public static func approximateWordIpa(_ word: String, language: String) -> [String] {
        let lang = canonicalLang(language)
        if PermissiveIpaPhonemizer.supportedLanguages.contains(lang) {
            let parsed = splitIpaString(PermissiveIpaPhonemizer.phonemizeWord(word, language: lang))
            if !parsed.isEmpty { return parsed }
        }
        let chars = stripDiacritics(word.lowercased())
        var out: [String] = []
        out.reserveCapacity(chars.count)
        var i = 0
        while i < chars.count {
            if i + 1 < chars.count, let digraph = lookupDigraph(String([chars[i], chars[i + 1]]), lang: lang) {
                out.append(contentsOf: digraph)
                i += 2
            } else {
                let next: Character = i + 1 < chars.count ? chars[i + 1] : "\u{0}"
                if let tok = lookupSingleChar(chars[i], next: next, isLast: i == chars.count - 1, lang: lang) {
                    out.append(tok)
                }
                i += 1
            }
        }
        return out
    }

    private static func stripDiacritics(_ text: String) -> [Character] {
        text.decomposedStringWithCanonicalMapping.unicodeScalars.compactMap { scalar in
            scalar.properties.generalCategory == .nonspacingMark ? nil : Character(scalar)
        }
    }

    private static func lookupDigraph(_ pair: String, lang: String) -> [String]? {
        langDigraphs["\(lang):\(pair)"] ?? commonDigraphs[pair]
    }

    private static func lookupSingleChar(_ c: Character, next: Character, isLast: Bool, lang: String) -> String? {
        if isLast && lang == "fr" && frenchSilentFinals.contains(c) { return nil }
        if isLast && lang == "en" && c == "e" { return nil }
        if c == "h" && silentHLangs.contains(lang) { return nil }
        if c == "c" && (next == "e" || next == "i") { return "s" }
        if c == "g" && lang == "fr" && (next == "e" || next == "i") { return "ʒ" }
        return langCharOverrides["\(lang):\(c)"] ?? baseCharIpa[c]
    }

    public static func phoneticSimilarity(_ spoken: [String], _ target: [String]) -> Double {
        let n = spoken.count
        let m = target.count
        guard n > 0, m > 0 else { return 0.0 }
        var dp = Array(repeating: Array(repeating: 0.0, count: m + 1), count: n + 1)
        for i in 0...n { dp[i][0] = Double(i) }
        for j in 0...m { dp[0][j] = Double(j) }
        for i in 1...n {
            for j in 1...m {
                let sub = dp[i - 1][j - 1] + phonemeDistance(spoken[i - 1], target[j - 1])
                dp[i][j] = min(sub, min(dp[i - 1][j] + 1.0, dp[i][j - 1] + 1.0))
            }
        }
        return max(0.0, min(1.0, 1.0 - dp[n][m] / Double(max(n, m))))
    }

    public static func phonemeDistance(_ aRaw: String, _ bRaw: String) -> Double {
        guard let a = normalizePhoneme(aRaw), let b = normalizePhoneme(bRaw) else { return 1.0 }
        if a == b { return 0.0 }
        let pair = a < b ? "\(a)|\(b)" : "\(b)|\(a)"
        if closePhonePairs.contains(pair) { return 0.25 }
        if vowels.contains(a) && vowels.contains(b) { return 0.45 }
        if placeGroups.contains(where: { $0.contains(a) && $0.contains(b) }) { return 0.55 }
        return 1.0
    }

    private static func canonicalLang(_ language: String) -> String {
        let lower = language.lowercased()
        return lower.split(whereSeparator: { $0 == "-" || $0 == "_" }).first.map(String.init) ?? lower
    }

    private static func normalizePhoneme(_ raw: String) -> String? {
        let clean =
            raw
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "ː", with: "")
            .replacingOccurrences(of: "ˈ", with: "")
            .replacingOccurrences(of: "ˌ", with: "")
            .replacingOccurrences(of: "g", with: "ɡ")
        return clean.isEmpty ? nil : clean
    }

    private static func splitIpaString(_ ipa: String) -> [String] {
        var out: [String] = []
        let chars = Array(ipa.trimmingCharacters(in: .whitespacesAndNewlines))
        var i = 0
        while i < chars.count {
            let ch = chars[i]
            if ch.isWhitespace || ipaSkipChars.contains(ch) {
                i += 1
                continue
            }
            if i + 1 < chars.count {
                let two = String([ch, chars[i + 1]])
                if multiCharIpa.contains(two) {
                    out.append(two)
                    i += 2
                    continue
                }
            }
            if let norm = normalizePhoneme(String(ch)) { out.append(norm) }
            i += 1
        }
        return out
    }

    private struct RawSpan {
        let surface: String
        let start: Int
        let end: Int
    }

    private static func extractWordSpans(_ text: String) -> [RawSpan] {
        var out: [RawSpan] = []
        let ns = text as NSString
        var idx = 0
        let len = ns.length
        while idx < len {
            var r = ns.rangeOfComposedCharacterSequence(at: idx)
            var s = ns.substring(with: r)
            while idx < len && !isWordStart(s) {
                idx = NSMaxRange(r)
                if idx < len {
                    r = ns.rangeOfComposedCharacterSequence(at: idx)
                    s = ns.substring(with: r)
                }
            }
            if idx >= len { break }
            let start = idx
            while idx < len {
                r = ns.rangeOfComposedCharacterSequence(at: idx)
                s = ns.substring(with: r)
                if !isWordBody(s) { break }
                idx = NSMaxRange(r)
            }
            if idx > start {
                out.append(
                    RawSpan(
                        surface: ns.substring(with: NSRange(location: start, length: idx - start)), start: start,
                        end: idx))
            }
        }
        return out
    }

    private static func isWordStart(_ cluster: String) -> Bool {
        cluster.unicodeScalars.contains { CharacterSet.alphanumerics.contains($0) }
    }

    private static func isWordBody(_ cluster: String) -> Bool {
        cluster == "'" || cluster == "’" || isWordStart(cluster)
    }

    private static let commonDigraphs: [String: [String]] = [
        "ph": ["f"], "ch": ["tʃ"], "sh": ["ʃ"], "th": ["t"], "ng": ["ŋ"], "rr": ["r"], "qu": ["k"]
    ]
    private static let langDigraphs: [String: [String]] = [
        "fr:ch": ["ʃ"], "en:th": ["θ"], "es:gu": ["ɡ"], "fr:gu": ["ɡ"], "pt:gu": ["ɡ"],
        "ja:ou": ["o"], "fr:ou": ["u"], "en:ea": ["i"], "es:ue": ["w", "e"]
    ]
    private static let baseCharIpa: [Character: String] = [
        "a": "a", "e": "e", "i": "i", "y": "i", "o": "o", "u": "u",
        "đ": "d", "b": "b", "c": "k", "d": "d", "f": "f", "g": "ɡ",
        "h": "h", "j": "dʒ", "k": "k", "l": "l", "m": "m", "n": "n",
        "ñ": "ɲ", "p": "p", "q": "k", "r": "r", "s": "s", "t": "t",
        "v": "v", "w": "w", "x": "k", "z": "z"
    ]
    private static let langCharOverrides: [String: String] = [
        "vi:o": "ɔ", "fr:u": "y", "es:j": "x", "fr:j": "ʒ", "pt:j": "ʒ", "de:j": "j",
        "fr:r": "ʁ", "es:r": "ɾ", "ja:r": "ɾ", "en:r": "ɹ",
        "es:v": "b", "vi:x": "s", "zh:x": "s"
    ]
    private static let frenchSilentFinals: Set<Character> = ["e", "s", "t"]
    private static let silentHLangs: Set<String> = ["es", "fr", "it"]
    private static let ipaSkipChars: Set<Character> = ["/", "[", "]", "ˈ", "ˌ", ".", "ː"]
    private static let multiCharIpa: Set<String> = [
        "tʃ", "dʒ", "ts", "dz", "tɕ", "dʑ", "pʰ", "tʰ", "kʰ", "bʱ", "dʱ", "ɡʱ"
    ]
    private static let vowels: Set<String> = [
        "a", "ɑ", "æ", "e", "ɛ", "ə", "ɜ", "i", "ɪ", "o", "ɔ", "u", "ʊ", "y", "ø", "œ", "ɯ", "ɤ", "ʌ"
    ]
    private static let closePhonePairs: Set<String> = [
        "r|ɾ", "r|ʁ", "r|ɹ", "ɾ|ɹ", "l|ɹ", "l|ɾ",
        "s|θ", "z|ð", "d|ð", "t|θ",
        "i|ɪ", "u|ʊ", "u|y", "e|ɛ", "e|ə", "o|ɔ", "o|ə", "a|ɑ", "a|æ", "a|ə",
        "b|p", "d|t", "ɡ|k", "f|v", "s|z", "ʃ|ʒ", "s|ʃ",
        "k|q", "h|x", "n|ŋ", "n|ɲ", "b|v", "tʃ|ʃ", "dʒ|ʒ"
    ]
    private static let placeGroups: [Set<String>] = [
        ["p", "b", "m", "f", "v", "w"],
        ["t", "d", "n", "s", "z", "l", "r", "ɾ", "ɹ", "θ", "ð"],
        ["ʃ", "ʒ", "tʃ", "dʒ", "j", "ɲ"],
        ["k", "ɡ", "ŋ", "x", "ʁ", "q", "h"]
    ]
}
