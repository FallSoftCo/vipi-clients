import Foundation

/// Pure deterministic zero-LLM dual-lexicon autocorrect engine shared with Android `:core`.
public enum MultilingualAutocorrectEngine: Sendable {
    public static let baseScoreMp: Int = 5000
    public static let freqTierWeightMp: Int = 60
    public static let activeLanguagePriorMp: Int = 250
    public static let firstCharBonusMp: Int = 150
    public static let minCommitScoreMp: Int = 3200
    public static let crossLanguageTieMarginMp: Int = 120
    public static let transpositionCostMp: Int = 420
    public static let diacriticCheapCostMp: Int = 180
    public static let diacriticInactiveCostMp: Int = 320
    public static let adjacentSubCostMp: Int = 450
    public static let diagonalSubCostMp: Int = 720
    public static let stretchSubCostMp: Int = 950
    public static let distantSubCostMp: Int = 1350
    public static let adjacentInsertCostMp: Int = 600
    public static let defaultInsertCostMp: Int = 1000
    public static let omissionDeleteCostMp: Int = 950

    private enum TokenAffiliation: Sendable, Equatable {
        case knownExclusive
        case targetExclusive
        case sharedOrNeutral
    }

    private struct ScoredCandidate: Sendable {
        let word: String
        let language: String
        let editCostMp: Int
        let scoreMp: Int
    }

    public static func evaluate(
        rawToken: String,
        context: AutocorrectContext,
        lexicon: MultilingualLexicon = .defaultSeed
    ) -> AutocorrectDecision {
        let knownLang = KeyboardTextNormalizer.canonicalLanguage(context.knownLanguage)
        let targetLang = KeyboardTextNormalizer.canonicalLanguage(context.targetLanguage)
        let effectiveLang = resolveEffectiveLanguage(
            knownLang: knownLang,
            targetLang: targetLang,
            context: context,
            lexicon: lexicon
        )

        if isNonWordLiteralOrAcronym(rawToken) {
            return unchanged(rawToken, reason: .literalProtected, effectiveLanguage: effectiveLang)
        }

        let lower = KeyboardTextNormalizer.asciiLowercase(rawToken)
        if context.suppressedWords.contains(lower) {
            return unchanged(rawToken, reason: .userOverrideSuppressed, effectiveLanguage: effectiveLang)
        }
        if context.personalLexicon[lower] != nil {
            return unchanged(rawToken, reason: .personalLexiconMatch, effectiveLanguage: effectiveLang)
        }
        if isMidSentenceProperNoun(rawToken, precedingTokens: context.precedingTokens) {
            return unchanged(rawToken, reason: .literalProtected, effectiveLanguage: effectiveLang)
        }

        if let shielded = checkShieldsAndDiacritics(
            rawToken: rawToken,
            lower: lower,
            knownLang: knownLang,
            targetLang: targetLang,
            effectiveLang: effectiveLang,
            lexicon: lexicon
        ) {
            return shielded
        }

        return scoreSpatialCandidates(
            rawToken: rawToken,
            lower: lower,
            knownLang: knownLang,
            targetLang: targetLang,
            effectiveLang: effectiveLang,
            layout: context.layout,
            lexicon: lexicon
        )
    }

    public static func resolveEffectiveLanguage(
        knownLang: String,
        targetLang: String,
        context: AutocorrectContext,
        lexicon: MultilingualLexicon = .defaultSeed
    ) -> String {
        if knownLang == targetLang { return knownLang }
        let baseLang: String
        switch context.keyboardMode {
        case .known:
            baseLang = knownLang
        case .practiceNative, .practiceRomanized:
            baseLang = targetLang
        }

        let affiliations = context.precedingTokens
            .filter { !$0.isEmpty }
            .map { classifyTokenAffiliation($0, knownLang: knownLang, targetLang: targetLang, lexicon: lexicon) }
        let nonNeutral = affiliations.filter { $0 != .sharedOrNeutral }
        guard let lastNonNeutral = nonNeutral.last, let lastAny = affiliations.last else {
            return baseLang
        }

        if baseLang == knownLang {
            let immediateIsTarget = (lastAny == .targetExclusive)
            let recentWindow = nonNeutral.suffix(3)
            let targetCount = recentWindow.filter { $0 == .targetExclusive }.count
            let switched = (lastNonNeutral == .targetExclusive) && (immediateIsTarget || targetCount >= 2)
            return switched ? targetLang : knownLang
        }

        if context.keyboardMode == .practiceNative && nonNeutral.count >= 2 {
            let lastTwo = nonNeutral.suffix(2)
            if lastTwo.allSatisfy({ $0 == .knownExclusive }) {
                return knownLang
            }
        }
        return baseLang
    }

    private static func classifyTokenAffiliation(
        _ token: String,
        knownLang: String,
        targetLang: String,
        lexicon: MultilingualLexicon
    ) -> TokenAffiliation {
        let lower = KeyboardTextNormalizer.asciiLowercase(token)
        let inKnown = lexicon.words(for: knownLang)[lower] != nil
        let inTarget =
            lexicon.words(for: targetLang)[lower] != nil
            || lexicon.romanized(for: targetLang)[lower] != nil
            || lexicon.unambiguousDiacritic(for: targetLang, asciiLower: lower) != nil
        if inKnown && !inTarget { return .knownExclusive }
        if inTarget && !inKnown { return .targetExclusive }
        return .sharedOrNeutral
    }

    private static func isNonWordLiteralOrAcronym(_ rawToken: String) -> Bool {
        let scalars = Array(rawToken.unicodeScalars)
        if scalars.count < 2 { return true }
        if KeyboardFallbackPolicy.isInlineProtectedLiteralToken(rawToken) { return true }
        if isArabiziOrGreeklishProtected(rawToken) { return false }

        var hasUpper = false
        var hasLower = false
        for (idx, scalar) in scalars.enumerated() {
            if CharacterSet.decimalDigits.contains(scalar) { return true }
            if !CharacterSet.letters.contains(scalar) && scalar.value != 0x27 { return true }
            if scalar.value > 0x024F { return true }
            if CharacterSet.uppercaseLetters.contains(scalar) {
                hasUpper = true
                if idx > 0 && hasLower { return true }
            } else {
                hasLower = true
            }
        }
        return hasUpper && !hasLower
    }

    private static func isMidSentenceProperNoun(_ rawToken: String, precedingTokens: [String]) -> Bool {
        guard !precedingTokens.isEmpty else { return false }
        let scalars = Array(rawToken.unicodeScalars)
        guard let first = scalars.first, CharacterSet.uppercaseLetters.contains(first) else {
            return false
        }
        return scalars.dropFirst().contains { CharacterSet.lowercaseLetters.contains($0) }
    }

    private static func isArabiziOrGreeklishProtected(_ rawToken: String) -> Bool {
        let lower = KeyboardTextNormalizer.asciiLowercase(rawToken)
        var hasLetter = false
        var hasDigit = false
        let allowedDigits: Set<UInt32> = [0x32, 0x33, 0x35, 0x37, 0x38, 0x39]
        for scalar in lower.unicodeScalars {
            if scalar.value >= 0x61 && scalar.value <= 0x7A {
                hasLetter = true
            } else if allowedDigits.contains(scalar.value) {
                hasDigit = true
            } else {
                return false
            }
        }
        return hasLetter && hasDigit
    }

    private static func checkShieldsAndDiacritics(
        rawToken: String,
        lower: String,
        knownLang: String,
        targetLang: String,
        effectiveLang: String,
        lexicon: MultilingualLexicon
    ) -> AutocorrectDecision? {
        let primaryWords = lexicon.words(for: effectiveLang)
        if let minimalAccent = lexicon.minimalPairDiacritic(for: effectiveLang, asciiLower: lower),
            primaryWords[lower] != nil
        {
            let suggestion = KeyboardTextNormalizer.transferCasing(from: rawToken, to: minimalAccent)
            return AutocorrectDecision(
                originalToken: rawToken,
                committedToken: rawToken,
                action: .noChange,
                reason: .ambiguousDiacriticMinimalPair,
                effectiveLanguage: effectiveLang,
                suggestions: [suggestion]
            )
        }

        if primaryWords[lower] != nil {
            return unchanged(rawToken, reason: .exactPrimaryWord, effectiveLanguage: effectiveLang)
        }

        if effectiveLang == targetLang,
            let accented = lexicon.unambiguousDiacritic(for: targetLang, asciiLower: lower)
        {
            let committed = KeyboardTextNormalizer.transferCasing(from: rawToken, to: accented)
            return AutocorrectDecision(
                originalToken: rawToken,
                committedToken: committed,
                action: .diacriticRestoration,
                reason: .diacriticRestored,
                effectiveLanguage: effectiveLang,
                suggestions: [committed, rawToken]
            )
        }

        if lexicon.romanized(for: targetLang)[lower] != nil || isArabiziOrGreeklishProtected(rawToken) {
            return unchanged(rawToken, reason: .romanizedTargetProtected, effectiveLanguage: effectiveLang)
        }

        let secondaryLang = (effectiveLang == knownLang) ? targetLang : knownLang
        if lexicon.words(for: secondaryLang)[lower] != nil {
            return unchanged(rawToken, reason: .foreignLexiconProtected, effectiveLanguage: effectiveLang)
        }
        if let accented = lexicon.unambiguousDiacritic(for: targetLang, asciiLower: lower) {
            let suggestion = KeyboardTextNormalizer.transferCasing(from: rawToken, to: accented)
            return AutocorrectDecision(
                originalToken: rawToken,
                committedToken: rawToken,
                action: .noChange,
                reason: .foreignLexiconProtected,
                effectiveLanguage: effectiveLang,
                suggestions: [suggestion]
            )
        }

        if lexicon.chatSlangShield.contains(lower) {
            return unchanged(rawToken, reason: .slangProtected, effectiveLanguage: effectiveLang)
        }
        return nil
    }

    private static func scoreSpatialCandidates(
        rawToken: String,
        lower: String,
        knownLang: String,
        targetLang: String,
        effectiveLang: String,
        layout: KeyboardLayoutId,
        lexicon: MultilingualLexicon
    ) -> AutocorrectDecision {
        let lowerScalars = Array(lower.unicodeScalars)
        let maxEditCost = maxAllowedEditCostMp(length: lowerScalars.count)
        if maxEditCost <= 0 {
            return unchanged(rawToken, reason: .noConfidentCandidate, effectiveLanguage: effectiveLang)
        }

        var candidates: [ScoredCandidate] = []
        collectLanguageCandidates(
            lowerScalars: lowerScalars,
            candLang: knownLang,
            effectiveLang: effectiveLang,
            words: lexicon.words(for: knownLang),
            layout: layout,
            maxEditCost: maxEditCost,
            out: &candidates
        )
        if targetLang != knownLang {
            collectLanguageCandidates(
                lowerScalars: lowerScalars,
                candLang: targetLang,
                effectiveLang: effectiveLang,
                words: lexicon.words(for: targetLang),
                layout: layout,
                maxEditCost: maxEditCost,
                out: &candidates
            )
            collectLanguageCandidates(
                lowerScalars: lowerScalars,
                candLang: targetLang,
                effectiveLang: effectiveLang,
                words: lexicon.romanized(for: targetLang),
                layout: layout,
                maxEditCost: maxEditCost,
                out: &candidates
            )
        }

        guard !candidates.isEmpty else {
            return unchanged(rawToken, reason: .noConfidentCandidate, effectiveLanguage: effectiveLang)
        }

        candidates.sort { lhs, rhs in
            if lhs.scoreMp != rhs.scoreMp { return lhs.scoreMp > rhs.scoreMp }
            if lhs.editCostMp != rhs.editCostMp { return lhs.editCostMp < rhs.editCostMp }
            return lhs.word < rhs.word
        }

        let winner = candidates[0]
        if winner.scoreMp < minCommitScoreMp {
            return unchanged(rawToken, reason: .noConfidentCandidate, effectiveLanguage: effectiveLang)
        }

        if let runnerUp = candidates.first(where: { $0.language != winner.language }),
            winner.editCostMp >= 900,
            winner.scoreMp - runnerUp.scoreMp < crossLanguageTieMarginMp
        {
            return AutocorrectDecision(
                originalToken: rawToken,
                committedToken: rawToken,
                action: .noChange,
                reason: .ambiguousCrossLanguageTie,
                effectiveLanguage: effectiveLang,
                suggestions: uniqueCasedSuggestions(candidates.prefix(3), rawToken: rawToken)
            )
        }

        let committed = KeyboardTextNormalizer.transferCasing(from: rawToken, to: winner.word)
        return AutocorrectDecision(
            originalToken: rawToken,
            committedToken: committed,
            action: .autocorrect,
            reason: .spatialTypoCorrected,
            effectiveLanguage: effectiveLang,
            suggestions: uniqueCasedSuggestions(candidates.prefix(3), rawToken: rawToken),
            winningScoreMp: winner.scoreMp
        )
    }

    private static func uniqueCasedSuggestions(
        _ slice: ArraySlice<ScoredCandidate>,
        rawToken: String
    ) -> [String] {
        var seen: Set<String> = []
        var result: [String] = []
        for item in slice {
            let cased = KeyboardTextNormalizer.transferCasing(from: rawToken, to: item.word)
            if seen.insert(cased).inserted {
                result.append(cased)
            }
        }
        return result
    }

    private static func collectLanguageCandidates(
        lowerScalars: [UnicodeScalar],
        candLang: String,
        effectiveLang: String,
        words: [String: Int],
        layout: KeyboardLayoutId,
        maxEditCost: Int,
        out: inout [ScoredCandidate]
    ) {
        let allowCheapDiacritic = (candLang == effectiveLang)
        let langPrior = (candLang == effectiveLang) ? activeLanguagePriorMp : 0
        for (word, tier) in words {
            let wordScalars = Array(word.unicodeScalars)
            if abs(wordScalars.count - lowerScalars.count) > 2 { continue }
            let editCost = spatialDamerauLevenshteinMp(
                source: lowerScalars,
                target: wordScalars,
                layout: layout,
                allowCheapDiacritic: allowCheapDiacritic
            )
            if editCost <= 0 || editCost > maxEditCost { continue }
            let firstMatch =
                KeyboardTextNormalizer.foldAsciiBase(lowerScalars[0])
                == KeyboardTextNormalizer.foldAsciiBase(wordScalars[0])
            let firstBonus = firstMatch ? firstCharBonusMp : 0
            let score = baseScoreMp + tier * freqTierWeightMp + langPrior + firstBonus - editCost * 2
            out.append(ScoredCandidate(word: word, language: candLang, editCostMp: editCost, scoreMp: score))
        }
    }

    public static func spatialDamerauLevenshteinMp(
        source: [UnicodeScalar],
        target: [UnicodeScalar],
        layout: KeyboardLayoutId,
        allowCheapDiacritic: Bool
    ) -> Int {
        let m = source.count
        let n = target.count
        if m == 0 { return n * omissionDeleteCostMp }
        if n == 0 { return m * defaultInsertCostMp }

        var dp = Array(repeating: Array(repeating: 0, count: n + 1), count: m + 1)
        for i in 1...m {
            let adjPrev =
                i >= 2 && KeyboardLayoutGeometry.isDirectNeighbor(source[i - 1], source[i - 2], layout: layout)
            dp[i][0] = dp[i - 1][0] + (adjPrev ? adjacentInsertCostMp : defaultInsertCostMp)
        }
        for j in 1...n {
            dp[0][j] = dp[0][j - 1] + omissionDeleteCostMp
        }

        for i in 1...m {
            let sCh = source[i - 1]
            for j in 1...n {
                let tCh = target[j - 1]
                let sub =
                    dp[i - 1][j - 1]
                    + charSubstitutionCostMp(sCh, tCh, layout: layout, allowCheapDiacritic: allowCheapDiacritic)
                let adjExtra =
                    (i >= 2 && KeyboardLayoutGeometry.isDirectNeighbor(sCh, source[i - 2], layout: layout))
                    || KeyboardLayoutGeometry.isDirectNeighbor(sCh, tCh, layout: layout)
                let insCost = adjExtra ? adjacentInsertCostMp : defaultInsertCostMp
                var best = min(sub, min(dp[i - 1][j] + insCost, dp[i][j - 1] + omissionDeleteCostMp))

                if i >= 2 && j >= 2 {
                    let sPrevBase = KeyboardTextNormalizer.foldAsciiBase(source[i - 2])
                    let sCurrBase = KeyboardTextNormalizer.foldAsciiBase(sCh)
                    let tPrevBase = KeyboardTextNormalizer.foldAsciiBase(target[j - 2])
                    let tCurrBase = KeyboardTextNormalizer.foldAsciiBase(tCh)
                    if sCurrBase == tPrevBase && sPrevBase == tCurrBase && sCurrBase != sPrevBase {
                        let accentCost =
                            (sCh != target[j - 2] ? diacriticCheapCostMp : 0)
                            + (source[i - 2] != tCh ? diacriticCheapCostMp : 0)
                        let trans = dp[i - 2][j - 2] + transpositionCostMp + accentCost
                        if trans < best { best = trans }
                    }
                }
                dp[i][j] = best
            }
        }
        return dp[m][n]
    }

    private static func charSubstitutionCostMp(
        _ a: UnicodeScalar,
        _ b: UnicodeScalar,
        layout: KeyboardLayoutId,
        allowCheapDiacritic: Bool
    ) -> Int {
        if a == b { return 0 }
        let baseA = KeyboardTextNormalizer.foldAsciiBase(a)
        let baseB = KeyboardTextNormalizer.foldAsciiBase(b)
        if baseA == baseB {
            return allowCheapDiacritic ? diacriticCheapCostMp : diacriticInactiveCostMp
        }
        guard let dSq = KeyboardLayoutGeometry.squaredDistanceQuarterKeys(baseA, baseB, layout: layout) else {
            return distantSubCostMp
        }
        if dSq <= 25 { return adjacentSubCostMp }
        if dSq <= 52 { return diagonalSubCostMp }
        if dSq <= 64 { return stretchSubCostMp }
        return distantSubCostMp
    }

    private static func maxAllowedEditCostMp(length: Int) -> Int {
        if length <= 2 { return 0 }
        if length <= 4 { return 1050 }
        if length <= 7 { return 1550 }
        return 2100
    }

    private static func unchanged(
        _ rawToken: String,
        reason: AutocorrectReason,
        effectiveLanguage: String
    ) -> AutocorrectDecision {
        AutocorrectDecision(
            originalToken: rawToken,
            committedToken: rawToken,
            action: .noChange,
            reason: reason,
            effectiveLanguage: effectiveLanguage
        )
    }
}

/// Pure `Sendable` value-type session state machine for live commits, single-backspace undo, and suppression.
public struct MultilingualAutocorrectSession: Sendable, Equatable {
    public struct UndoRecord: Sendable, Equatable {
        public let prefixBeforeWord: String
        public let originalToken: String
        public let committedSegment: String
    }

    public struct CommitOutcome: Sendable, Equatable {
        public let buffer: String
        public let decision: AutocorrectDecision
        public let session: MultilingualAutocorrectSession
    }

    public struct BackspaceOutcome: Sendable, Equatable {
        public let buffer: String
        public let didRevertAutocorrect: Bool
        public let revertedToToken: String?
        public let session: MultilingualAutocorrectSession
    }

    public let buffer: String
    public let suppressedWords: Set<String>
    public let personalLexicon: [String: Int]
    public let lastUndoRecord: UndoRecord?

    public init(
        buffer: String = "",
        suppressedWords: Set<String> = [],
        personalLexicon: [String: Int] = [:],
        lastUndoRecord: UndoRecord? = nil
    ) {
        self.buffer = buffer
        self.suppressedWords = suppressedWords
        self.personalLexicon = personalLexicon
        self.lastUndoRecord = lastUndoRecord
    }

    public func appendText(_ raw: String) -> MultilingualAutocorrectSession {
        guard !raw.isEmpty else { return self }
        return MultilingualAutocorrectSession(
            buffer: buffer + raw,
            suppressedWords: suppressedWords,
            personalLexicon: personalLexicon,
            lastUndoRecord: nil
        )
    }

    public func typeAndCommit(
        word: String,
        delimiter: String,
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode,
        layout: KeyboardLayoutId,
        lexicon: MultilingualLexicon = .defaultSeed
    ) -> CommitOutcome {
        appendText(word).commitPendingWord(
            delimiter: delimiter,
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            keyboardMode: keyboardMode,
            layout: layout,
            lexicon: lexicon
        )
    }

    public func commitPendingWord(
        delimiter: String,
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode,
        layout: KeyboardLayoutId,
        lexicon: MultilingualLexicon = .defaultSeed
    ) -> CommitOutcome {
        let (prefix, pendingWord) = splitTrailingWord(buffer)
        if pendingWord.isEmpty {
            let eff =
                keyboardMode == .known
                ? KeyboardTextNormalizer.canonicalLanguage(knownLanguage)
                : KeyboardTextNormalizer.canonicalLanguage(targetLanguage)
            let decision = AutocorrectDecision(
                originalToken: "",
                committedToken: "",
                action: .noChange,
                reason: .literalProtected,
                effectiveLanguage: eff
            )
            let nextBuf = buffer + delimiter
            let nextSession = MultilingualAutocorrectSession(
                buffer: nextBuf,
                suppressedWords: suppressedWords,
                personalLexicon: personalLexicon,
                lastUndoRecord: nil
            )
            return CommitOutcome(buffer: nextBuf, decision: decision, session: nextSession)
        }

        let preceding = extractCurrentClauseTokens(prefix)
        let evalContext = AutocorrectContext(
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            keyboardMode: keyboardMode,
            layout: layout,
            precedingTokens: preceding,
            suppressedWords: suppressedWords,
            personalLexicon: personalLexicon
        )
        let decision = MultilingualAutocorrectEngine.evaluate(
            rawToken: pendingWord,
            context: evalContext,
            lexicon: lexicon
        )
        let committedSegment = decision.committedToken + delimiter
        let nextBuffer = prefix + committedSegment
        let nextUndo: UndoRecord? =
            decision.committedToken != pendingWord
            ? UndoRecord(
                prefixBeforeWord: prefix,
                originalToken: pendingWord,
                committedSegment: committedSegment
            )
            : nil
        let nextSession = MultilingualAutocorrectSession(
            buffer: nextBuffer,
            suppressedWords: suppressedWords,
            personalLexicon: personalLexicon,
            lastUndoRecord: nextUndo
        )
        return CommitOutcome(buffer: nextBuffer, decision: decision, session: nextSession)
    }

    public func onBackspace(isComposingHangulJamo: Bool = false) -> BackspaceOutcome {
        if let undo = lastUndoRecord, buffer == undo.prefixBeforeWord + undo.committedSegment {
            let revertedBuffer = undo.prefixBeforeWord + undo.originalToken
            var nextSuppressed = suppressedWords
            nextSuppressed.insert(KeyboardTextNormalizer.asciiLowercase(undo.originalToken))
            let nextSession = MultilingualAutocorrectSession(
                buffer: revertedBuffer,
                suppressedWords: nextSuppressed,
                personalLexicon: personalLexicon,
                lastUndoRecord: nil
            )
            return BackspaceOutcome(
                buffer: revertedBuffer,
                didRevertAutocorrect: true,
                revertedToToken: undo.originalToken,
                session: nextSession
            )
        }
        let shortened = KeyboardBackspacePolicy.deleteBackward(
            buffer,
            isComposingHangulJamo: isComposingHangulJamo
        )
        let nextSession = MultilingualAutocorrectSession(
            buffer: shortened,
            suppressedWords: suppressedWords,
            personalLexicon: personalLexicon,
            lastUndoRecord: nil
        )
        return BackspaceOutcome(
            buffer: shortened,
            didRevertAutocorrect: false,
            revertedToToken: nil,
            session: nextSession
        )
    }

    public func reset() -> MultilingualAutocorrectSession { MultilingualAutocorrectSession() }

    private func splitTrailingWord(_ text: String) -> (String, String) {
        let scalars = Array(text.unicodeScalars)
        var idx = scalars.count
        while idx > 0 && isTokenScalar(scalars[idx - 1]) {
            idx -= 1
        }
        var pre = String.UnicodeScalarView()
        var tail = String.UnicodeScalarView()
        for i in 0..<idx {
            pre.append(scalars[i])
        }
        for i in idx..<scalars.count {
            tail.append(scalars[i])
        }
        return (String(pre), String(tail))
    }

    private func extractCurrentClauseTokens(_ prefix: String) -> [String] {
        let boundaries: Set<UInt32> = [0x2E, 0x21, 0x3F, 0x3002, 0x061F, 0x0A]
        let scalars = Array(prefix.unicodeScalars)
        var clauseStart = 0
        for (i, scalar) in scalars.enumerated() where boundaries.contains(scalar.value) {
            clauseStart = i + 1
        }
        var tokens: [String] = []
        var current = String.UnicodeScalarView()
        for i in clauseStart..<scalars.count {
            let s = scalars[i]
            if isTokenScalar(s) {
                current.append(s)
            } else if !current.isEmpty {
                tokens.append(String(current))
                current = String.UnicodeScalarView()
            }
        }
        if !current.isEmpty { tokens.append(String(current)) }
        return tokens
    }

    private func isTokenScalar(_ scalar: UnicodeScalar) -> Bool {
        if CharacterSet.alphanumerics.contains(scalar) { return true }
        let extras: Set<UInt32> = [0x27, 0x40, 0x23, 0x5F, 0x2D]
        return extras.contains(scalar.value)
    }
}
