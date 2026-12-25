package co.fallsoft.vipi.immersion

/**
 * Pure deterministic zero-LLM dual-lexicon autocorrect engine and single-backspace undo session
 * state machine shared across Android (`:core`) and iOS (`VipiCore`).
 */
object MultilingualAutocorrectEngine {
    const val BASE_SCORE_MP: Int = 5000
    const val FREQ_TIER_WEIGHT_MP: Int = 60
    const val ACTIVE_LANGUAGE_PRIOR_MP: Int = 250
    const val FIRST_CHAR_BONUS_MP: Int = 150
    const val MIN_COMMIT_SCORE_MP: Int = 3200
    const val CROSS_LANGUAGE_TIE_MARGIN_MP: Int = 120
    const val TRANSPOSITION_COST_MP: Int = 420
    const val DIACRITIC_CHEAP_COST_MP: Int = 180
    const val DIACRITIC_INACTIVE_COST_MP: Int = 320
    const val ADJACENT_SUB_COST_MP: Int = 450
    const val DIAGONAL_SUB_COST_MP: Int = 720
    const val STRETCH_SUB_COST_MP: Int = 950
    const val DISTANT_SUB_COST_MP: Int = 1350
    const val ADJACENT_INSERT_COST_MP: Int = 600
    const val DEFAULT_INSERT_COST_MP: Int = 1000
    const val OMISSION_DELETE_COST_MP: Int = 950

    private enum class TokenAffiliation {
        KNOWN_EXCLUSIVE,
        TARGET_EXCLUSIVE,
        SHARED_OR_NEUTRAL,
    }

    private data class ScoredCandidate(
        val word: String,
        val language: String,
        val editCostMp: Int,
        val scoreMp: Int,
    )

    fun evaluate(
        rawToken: String,
        context: AutocorrectContext,
        lexicon: MultilingualLexicon = MultilingualLexicon.defaultSeed(),
    ): AutocorrectDecision {
        val knownLang = KeyboardTextNormalizer.canonicalLanguage(context.knownLanguage)
        val targetLang = KeyboardTextNormalizer.canonicalLanguage(context.targetLanguage)
        val effectiveLang = resolveEffectiveLanguage(knownLang, targetLang, context, lexicon)

        if (isNonWordLiteralOrAcronym(rawToken)) {
            return unchanged(rawToken, AutocorrectReason.LITERAL_PROTECTED, effectiveLang)
        }

        val lower = KeyboardTextNormalizer.asciiLowercase(rawToken)
        if (lower in context.suppressedWords) {
            return unchanged(rawToken, AutocorrectReason.USER_OVERRIDE_SUPPRESSED, effectiveLang)
        }
        if (lower in context.personalLexicon) {
            return unchanged(rawToken, AutocorrectReason.PERSONAL_LEXICON_MATCH, effectiveLang)
        }
        if (isMidSentenceProperNoun(rawToken, context.precedingTokens)) {
            return unchanged(rawToken, AutocorrectReason.LITERAL_PROTECTED, effectiveLang)
        }

        checkShieldsAndDiacritics(rawToken, lower, knownLang, targetLang, effectiveLang, lexicon)
            ?.let {
                return it
            }

        return scoreSpatialCandidates(
            rawToken = rawToken,
            lower = lower,
            knownLang = knownLang,
            targetLang = targetLang,
            effectiveLang = effectiveLang,
            layout = context.layout,
            lexicon = lexicon,
        )
    }

    fun resolveEffectiveLanguage(
        knownLang: String,
        targetLang: String,
        context: AutocorrectContext,
        lexicon: MultilingualLexicon = MultilingualLexicon.defaultSeed(),
    ): String {
        if (knownLang == targetLang) return knownLang
        val baseLang =
            when (context.keyboardMode) {
                KeyboardMode.KNOWN -> knownLang
                KeyboardMode.PRACTICE_NATIVE,
                KeyboardMode.PRACTICE_ROMANIZED -> targetLang
            }
        val affiliations =
            context.precedingTokens
                .filter { it.isNotEmpty() }
                .map { classifyTokenAffiliation(it, knownLang, targetLang, lexicon) }
        val nonNeutral = affiliations.filter { it != TokenAffiliation.SHARED_OR_NEUTRAL }
        if (nonNeutral.isEmpty()) return baseLang

        if (baseLang == knownLang) {
            val immediateIsTarget = affiliations.last() == TokenAffiliation.TARGET_EXCLUSIVE
            val recentWindow = nonNeutral.takeLast(3)
            val targetCount = recentWindow.count { it == TokenAffiliation.TARGET_EXCLUSIVE }
            val switchedToTarget =
                nonNeutral.last() == TokenAffiliation.TARGET_EXCLUSIVE &&
                    (immediateIsTarget || targetCount >= 2)
            return if (switchedToTarget) targetLang else knownLang
        }

        if (context.keyboardMode == KeyboardMode.PRACTICE_NATIVE && nonNeutral.size >= 2) {
            val lastTwo = nonNeutral.takeLast(2)
            if (lastTwo.all { it == TokenAffiliation.KNOWN_EXCLUSIVE }) {
                return knownLang
            }
        }
        return baseLang
    }

    private fun classifyTokenAffiliation(
        token: String,
        knownLang: String,
        targetLang: String,
        lexicon: MultilingualLexicon,
    ): TokenAffiliation {
        val lower = KeyboardTextNormalizer.asciiLowercase(token)
        val inKnown = lower in lexicon.wordsFor(knownLang)
        val inTarget =
            lower in lexicon.wordsFor(targetLang) ||
                lower in lexicon.romanizedFor(targetLang) ||
                lexicon.unambiguousDiacriticFor(targetLang, lower) != null
        return when {
            inKnown && !inTarget -> TokenAffiliation.KNOWN_EXCLUSIVE
            inTarget && !inKnown -> TokenAffiliation.TARGET_EXCLUSIVE
            else -> TokenAffiliation.SHARED_OR_NEUTRAL
        }
    }

    private fun isNonWordLiteralOrAcronym(rawToken: String): Boolean {
        if (rawToken.length < 2) return true
        if (KeyboardFallbackPolicy.isInlineProtectedLiteralToken(rawToken)) return true
        if (isArabiziOrGreeklishProtected(rawToken)) return false

        var hasAsciiUpper = false
        var hasAsciiLower = false
        for (idx in rawToken.indices) {
            val ch = rawToken[idx]
            if (ch.isDigit()) return true
            if (!ch.isLetter() && ch != '\'') return true
            if (ch.code > 0x024F) return true
            if (ch.isUpperCase()) {
                hasAsciiUpper = true
                if (idx > 0 && hasAsciiLower) return true
            } else {
                hasAsciiLower = true
            }
        }
        return hasAsciiUpper && !hasAsciiLower
    }

    private fun isMidSentenceProperNoun(rawToken: String, precedingTokens: List<String>): Boolean =
        precedingTokens.isNotEmpty() &&
            rawToken.isNotEmpty() &&
            rawToken[0].isUpperCase() &&
            rawToken.drop(1).any { it.isLowerCase() }

    private fun isArabiziOrGreeklishProtected(rawToken: String): Boolean {
        val lower = KeyboardTextNormalizer.asciiLowercase(rawToken)
        var hasLetter = false
        var hasTranslitDigit = false
        for (ch in lower) {
            when {
                ch in 'a'..'z' -> hasLetter = true
                ch in "235789" -> hasTranslitDigit = true
                else -> return false
            }
        }
        return hasLetter && hasTranslitDigit
    }

    private fun checkShieldsAndDiacritics(
        rawToken: String,
        lower: String,
        knownLang: String,
        targetLang: String,
        effectiveLang: String,
        lexicon: MultilingualLexicon,
    ): AutocorrectDecision? {
        val primaryWords = lexicon.wordsFor(effectiveLang)
        val minimalPairAccent = lexicon.minimalPairDiacriticFor(effectiveLang, lower)
        if (minimalPairAccent != null && lower in primaryWords) {
            val casedSuggestion = KeyboardTextNormalizer.transferCasing(rawToken, minimalPairAccent)
            return AutocorrectDecision(
                originalToken = rawToken,
                committedToken = rawToken,
                action = AutocorrectAction.NO_CHANGE,
                reason = AutocorrectReason.AMBIGUOUS_DIACRITIC_MINIMAL_PAIR,
                effectiveLanguage = effectiveLang,
                suggestions = listOf(casedSuggestion),
            )
        }

        if (lower in primaryWords) {
            return unchanged(rawToken, AutocorrectReason.EXACT_PRIMARY_WORD, effectiveLang)
        }

        if (effectiveLang == targetLang) {
            lexicon.unambiguousDiacriticFor(targetLang, lower)?.let { accented ->
                val committed = KeyboardTextNormalizer.transferCasing(rawToken, accented)
                return AutocorrectDecision(
                    originalToken = rawToken,
                    committedToken = committed,
                    action = AutocorrectAction.DIACRITIC_RESTORATION,
                    reason = AutocorrectReason.DIACRITIC_RESTORED,
                    effectiveLanguage = effectiveLang,
                    suggestions = listOf(committed, rawToken),
                )
            }
        }

        if (lower in lexicon.romanizedFor(targetLang) || isArabiziOrGreeklishProtected(rawToken)) {
            return unchanged(rawToken, AutocorrectReason.ROMANIZED_TARGET_PROTECTED, effectiveLang)
        }

        val secondaryLang = if (effectiveLang == knownLang) targetLang else knownLang
        if (lower in lexicon.wordsFor(secondaryLang)) {
            return unchanged(rawToken, AutocorrectReason.FOREIGN_LEXICON_PROTECTED, effectiveLang)
        }
        lexicon.unambiguousDiacriticFor(targetLang, lower)?.let { accented ->
            val suggestion = KeyboardTextNormalizer.transferCasing(rawToken, accented)
            return AutocorrectDecision(
                originalToken = rawToken,
                committedToken = rawToken,
                action = AutocorrectAction.NO_CHANGE,
                reason = AutocorrectReason.FOREIGN_LEXICON_PROTECTED,
                effectiveLanguage = effectiveLang,
                suggestions = listOf(suggestion),
            )
        }

        if (lower in lexicon.chatSlangShield) {
            return unchanged(rawToken, AutocorrectReason.SLANG_PROTECTED, effectiveLang)
        }
        return null
    }

    private fun scoreSpatialCandidates(
        rawToken: String,
        lower: String,
        knownLang: String,
        targetLang: String,
        effectiveLang: String,
        layout: KeyboardLayoutId,
        lexicon: MultilingualLexicon,
    ): AutocorrectDecision {
        val maxEditCost = maxAllowedEditCostMp(lower.length)
        if (maxEditCost <= 0) {
            return unchanged(rawToken, AutocorrectReason.NO_CONFIDENT_CANDIDATE, effectiveLang)
        }

        val candidates = ArrayList<ScoredCandidate>()
        collectLanguageCandidates(
            lower = lower,
            candLang = knownLang,
            effectiveLang = effectiveLang,
            words = lexicon.wordsFor(knownLang),
            layout = layout,
            maxEditCost = maxEditCost,
            out = candidates,
        )
        if (targetLang != knownLang) {
            collectLanguageCandidates(
                lower = lower,
                candLang = targetLang,
                effectiveLang = effectiveLang,
                words = lexicon.wordsFor(targetLang),
                layout = layout,
                maxEditCost = maxEditCost,
                out = candidates,
            )
            collectLanguageCandidates(
                lower = lower,
                candLang = targetLang,
                effectiveLang = effectiveLang,
                words = lexicon.romanizedFor(targetLang),
                layout = layout,
                maxEditCost = maxEditCost,
                out = candidates,
            )
        }

        if (candidates.isEmpty()) {
            return unchanged(rawToken, AutocorrectReason.NO_CONFIDENT_CANDIDATE, effectiveLang)
        }

        candidates.sortWith(
            compareByDescending<ScoredCandidate> { it.scoreMp }
                .thenBy { it.editCostMp }
                .thenBy { it.word }
        )

        val winner = candidates.first()
        if (winner.scoreMp < MIN_COMMIT_SCORE_MP) {
            return unchanged(rawToken, AutocorrectReason.NO_CONFIDENT_CANDIDATE, effectiveLang)
        }

        val crossLangRunnerUp = candidates.firstOrNull { it.language != winner.language }
        if (
            crossLangRunnerUp != null &&
                winner.editCostMp >= 900 &&
                winner.scoreMp - crossLangRunnerUp.scoreMp < CROSS_LANGUAGE_TIE_MARGIN_MP
        ) {
            val topSuggestions =
                candidates
                    .take(3)
                    .map { KeyboardTextNormalizer.transferCasing(rawToken, it.word) }
                    .distinct()
            return AutocorrectDecision(
                originalToken = rawToken,
                committedToken = rawToken,
                action = AutocorrectAction.NO_CHANGE,
                reason = AutocorrectReason.AMBIGUOUS_CROSS_LANGUAGE_TIE,
                effectiveLanguage = effectiveLang,
                suggestions = topSuggestions,
            )
        }

        val committed = KeyboardTextNormalizer.transferCasing(rawToken, winner.word)
        val topSuggestions =
            candidates
                .take(3)
                .map { KeyboardTextNormalizer.transferCasing(rawToken, it.word) }
                .distinct()
        return AutocorrectDecision(
            originalToken = rawToken,
            committedToken = committed,
            action = AutocorrectAction.AUTOCORRECT,
            reason = AutocorrectReason.SPATIAL_TYPO_CORRECTED,
            effectiveLanguage = effectiveLang,
            suggestions = topSuggestions,
            winningScoreMp = winner.scoreMp,
        )
    }

    private fun collectLanguageCandidates(
        lower: String,
        candLang: String,
        effectiveLang: String,
        words: Map<String, Int>,
        layout: KeyboardLayoutId,
        maxEditCost: Int,
        out: MutableList<ScoredCandidate>,
    ) {
        val allowCheapDiacritic = candLang == effectiveLang
        val langPrior = if (candLang == effectiveLang) ACTIVE_LANGUAGE_PRIOR_MP else 0
        for ((word, tier) in words) {
            if (kotlin.math.abs(word.length - lower.length) > 2) continue
            val editCost =
                spatialDamerauLevenshteinMp(
                    source = lower,
                    target = word,
                    layout = layout,
                    allowCheapDiacritic = allowCheapDiacritic,
                )
            if (editCost <= 0 || editCost > maxEditCost) continue
            val firstMatch =
                KeyboardTextNormalizer.foldAsciiBase(lower[0]) ==
                    KeyboardTextNormalizer.foldAsciiBase(word[0])
            val firstBonus = if (firstMatch) FIRST_CHAR_BONUS_MP else 0
            val score =
                BASE_SCORE_MP + tier * FREQ_TIER_WEIGHT_MP + langPrior + firstBonus - editCost * 2
            out.add(ScoredCandidate(word, candLang, editCost, score))
        }
    }

    fun spatialDamerauLevenshteinMp(
        source: String,
        target: String,
        layout: KeyboardLayoutId,
        allowCheapDiacritic: Boolean,
    ): Int {
        val m = source.length
        val n = target.length
        if (m == 0) return n * OMISSION_DELETE_COST_MP
        if (n == 0) return m * DEFAULT_INSERT_COST_MP

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 1..m) {
            val adjPrev =
                i >= 2 &&
                    KeyboardLayoutGeometry.isDirectNeighbor(source[i - 1], source[i - 2], layout)
            val cost = if (adjPrev) ADJACENT_INSERT_COST_MP else DEFAULT_INSERT_COST_MP
            dp[i][0] = dp[i - 1][0] + cost
        }
        for (j in 1..n) {
            dp[0][j] = dp[0][j - 1] + OMISSION_DELETE_COST_MP
        }

        for (i in 1..m) {
            val sCh = source[i - 1]
            for (j in 1..n) {
                val tCh = target[j - 1]
                val sub =
                    dp[i - 1][j - 1] + charSubstitutionCostMp(sCh, tCh, layout, allowCheapDiacritic)
                val adjExtra =
                    (i >= 2 &&
                        KeyboardLayoutGeometry.isDirectNeighbor(sCh, source[i - 2], layout)) ||
                        KeyboardLayoutGeometry.isDirectNeighbor(sCh, tCh, layout)
                val insCost = if (adjExtra) ADJACENT_INSERT_COST_MP else DEFAULT_INSERT_COST_MP
                val delFromSource = dp[i - 1][j] + insCost
                val omitFromTarget = dp[i][j - 1] + OMISSION_DELETE_COST_MP
                var best = minOf(sub, delFromSource, omitFromTarget)

                if (i >= 2 && j >= 2) {
                    val sPrevBase = KeyboardTextNormalizer.foldAsciiBase(source[i - 2])
                    val sCurrBase = KeyboardTextNormalizer.foldAsciiBase(sCh)
                    val tPrevBase = KeyboardTextNormalizer.foldAsciiBase(target[j - 2])
                    val tCurrBase = KeyboardTextNormalizer.foldAsciiBase(tCh)
                    if (
                        sCurrBase == tPrevBase && sPrevBase == tCurrBase && sCurrBase != sPrevBase
                    ) {
                        val accentCost =
                            (if (sCh != target[j - 2]) DIACRITIC_CHEAP_COST_MP else 0) +
                                (if (source[i - 2] != tCh) DIACRITIC_CHEAP_COST_MP else 0)
                        val trans = dp[i - 2][j - 2] + TRANSPOSITION_COST_MP + accentCost
                        if (trans < best) best = trans
                    }
                }
                dp[i][j] = best
            }
        }
        return dp[m][n]
    }

    private fun charSubstitutionCostMp(
        a: Char,
        b: Char,
        layout: KeyboardLayoutId,
        allowCheapDiacritic: Boolean,
    ): Int {
        if (a == b) return 0
        val baseA = KeyboardTextNormalizer.foldAsciiBase(a)
        val baseB = KeyboardTextNormalizer.foldAsciiBase(b)
        if (baseA == baseB) {
            return if (allowCheapDiacritic) DIACRITIC_CHEAP_COST_MP else DIACRITIC_INACTIVE_COST_MP
        }
        val dSq =
            KeyboardLayoutGeometry.squaredDistanceQuarterKeys(baseA, baseB, layout)
                ?: return DISTANT_SUB_COST_MP
        return when {
            dSq <= 25 -> ADJACENT_SUB_COST_MP
            dSq <= 52 -> DIAGONAL_SUB_COST_MP
            dSq <= 64 -> STRETCH_SUB_COST_MP
            else -> DISTANT_SUB_COST_MP
        }
    }

    private fun maxAllowedEditCostMp(length: Int): Int =
        when {
            length <= 2 -> 0
            length <= 4 -> 1050
            length <= 7 -> 1550
            else -> 2100
        }

    private fun unchanged(
        rawToken: String,
        reason: AutocorrectReason,
        effectiveLanguage: String,
    ): AutocorrectDecision =
        AutocorrectDecision(
            originalToken = rawToken,
            committedToken = rawToken,
            action = AutocorrectAction.NO_CHANGE,
            reason = reason,
            effectiveLanguage = effectiveLanguage,
        )
}

/**
 * Immutable session state machine managing live draft buffer commits, single-backspace autocorrect
 * revert (`UndoRecord`), and per-session user-override suppression (`suppressedWords`).
 */
data class MultilingualAutocorrectSession(
    val buffer: String = "",
    val suppressedWords: Set<String> = emptySet(),
    val personalLexicon: Map<String, Int> = emptyMap(),
    val lastUndoRecord: UndoRecord? = null,
) {
    data class UndoRecord(
        val prefixBeforeWord: String,
        val originalToken: String,
        val committedSegment: String,
    )

    data class CommitOutcome(
        val buffer: String,
        val decision: AutocorrectDecision,
        val session: MultilingualAutocorrectSession,
    )

    data class BackspaceOutcome(
        val buffer: String,
        val didRevertAutocorrect: Boolean,
        val revertedToToken: String?,
        val session: MultilingualAutocorrectSession,
    )

    fun appendText(raw: String): MultilingualAutocorrectSession {
        if (raw.isEmpty()) return this
        return copy(buffer = buffer + raw, lastUndoRecord = null)
    }

    fun typeAndCommit(
        word: String,
        delimiter: String,
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode,
        layout: KeyboardLayoutId,
        lexicon: MultilingualLexicon = MultilingualLexicon.defaultSeed(),
    ): CommitOutcome =
        appendText(word)
            .commitPendingWord(
                delimiter = delimiter,
                knownLanguage = knownLanguage,
                targetLanguage = targetLanguage,
                keyboardMode = keyboardMode,
                layout = layout,
                lexicon = lexicon,
            )

    fun commitPendingWord(
        delimiter: String,
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode,
        layout: KeyboardLayoutId,
        lexicon: MultilingualLexicon = MultilingualLexicon.defaultSeed(),
    ): CommitOutcome {
        val (prefix, pendingWord) = splitTrailingWord(buffer)
        if (pendingWord.isEmpty()) {
            val eff =
                if (keyboardMode == KeyboardMode.KNOWN) {
                    KeyboardTextNormalizer.canonicalLanguage(knownLanguage)
                } else {
                    KeyboardTextNormalizer.canonicalLanguage(targetLanguage)
                }
            val decision =
                AutocorrectDecision(
                    originalToken = "",
                    committedToken = "",
                    action = AutocorrectAction.NO_CHANGE,
                    reason = AutocorrectReason.LITERAL_PROTECTED,
                    effectiveLanguage = eff,
                )
            val nextBuf = buffer + delimiter
            return CommitOutcome(nextBuf, decision, copy(buffer = nextBuf, lastUndoRecord = null))
        }

        val preceding = extractCurrentClauseTokens(prefix)
        val evalContext =
            AutocorrectContext(
                knownLanguage = knownLanguage,
                targetLanguage = targetLanguage,
                keyboardMode = keyboardMode,
                layout = layout,
                precedingTokens = preceding,
                suppressedWords = suppressedWords,
                personalLexicon = personalLexicon,
            )
        val decision = MultilingualAutocorrectEngine.evaluate(pendingWord, evalContext, lexicon)
        val committedSegment = decision.committedToken + delimiter
        val nextBuffer = prefix + committedSegment
        val nextUndo =
            if (decision.committedToken != pendingWord) {
                UndoRecord(
                    prefixBeforeWord = prefix,
                    originalToken = pendingWord,
                    committedSegment = committedSegment,
                )
            } else {
                null
            }
        val nextSession = copy(buffer = nextBuffer, lastUndoRecord = nextUndo)
        return CommitOutcome(nextBuffer, decision, nextSession)
    }

    fun onBackspace(isComposingHangulJamo: Boolean = false): BackspaceOutcome {
        val undo = lastUndoRecord
        if (undo != null && buffer == undo.prefixBeforeWord + undo.committedSegment) {
            val revertedBuffer = undo.prefixBeforeWord + undo.originalToken
            val nextSuppressed =
                suppressedWords + KeyboardTextNormalizer.asciiLowercase(undo.originalToken)
            val nextSession =
                copy(
                    buffer = revertedBuffer,
                    suppressedWords = nextSuppressed,
                    lastUndoRecord = null,
                )
            return BackspaceOutcome(
                buffer = revertedBuffer,
                didRevertAutocorrect = true,
                revertedToToken = undo.originalToken,
                session = nextSession,
            )
        }
        val shortened = KeyboardBackspacePolicy.deleteBackward(buffer, isComposingHangulJamo)
        val nextSession = copy(buffer = shortened, lastUndoRecord = null)
        return BackspaceOutcome(
            buffer = shortened,
            didRevertAutocorrect = false,
            revertedToToken = null,
            session = nextSession,
        )
    }

    fun reset(): MultilingualAutocorrectSession = MultilingualAutocorrectSession()

    private fun splitTrailingWord(text: String): Pair<String, String> {
        var idx = text.length
        while (idx > 0 && isTokenChar(text[idx - 1])) {
            idx--
        }
        return text.substring(0, idx) to text.substring(idx)
    }

    private fun extractCurrentClauseTokens(prefix: String): List<String> {
        var clauseStart = 0
        for (i in prefix.indices) {
            if (prefix[i] in ".!?。؟\n") {
                clauseStart = i + 1
            }
        }
        val slice = prefix.substring(clauseStart)
        val tokens = ArrayList<String>()
        val current = StringBuilder()
        for (ch in slice) {
            if (isTokenChar(ch)) {
                current.append(ch)
            } else if (current.isNotEmpty()) {
                tokens.add(current.toString())
                current.setLength(0)
            }
        }
        if (current.isNotEmpty()) tokens.add(current.toString())
        return tokens
    }

    private fun isTokenChar(ch: Char): Boolean =
        ch.isLetterOrDigit() || ch == '\'' || ch == '@' || ch == '#' || ch == '_' || ch == '-'
}
