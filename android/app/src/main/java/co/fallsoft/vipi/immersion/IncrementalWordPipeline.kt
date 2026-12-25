package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Shallow / incremental-word immersion pipeline. Serializes vocabulary progression under
 * [IntroducedWords.progression] and commits each message's immutable [WordMessagePlan] atomically
 * with at most one newly introduced word so historical messages never re-roll or duplicate words.
 */
internal suspend fun ConversationTranslation.resolveIncrementalMessage(
    id: String,
    text: String,
    key: String,
    planKey: String,
    resident: FullMessageTranslation?,
    inputOverride: String?,
    onBeforePersist: ((FullMessageTranslation) -> Boolean)? = null,
): FullMessageTranslation {
    val marker =
        store?.let { withContext(Dispatchers.IO) { it.plan(planKey) } }
            ?: vocabulary.transientPlan(planKey)
    val markerWords = marker?.let { withContext(Dispatchers.IO) { referencedWords(text, it) } }
    val cached =
        resident
            ?: try {
                store
                    ?.let { withContext(Dispatchers.IO) { it.read(key) } }
                    ?.also { value ->
                        require(
                            value.original == text &&
                                value.practiceLanguage == target &&
                                value.meaningLanguage == source
                        )
                        if (marker != null) {
                            require(value.inputLanguage == marker.input)
                            require(
                                value.words?.map { Triple(it.start, it.length, it.target) } ==
                                    markerWords?.map { Triple(it.start, it.length, it.target) }
                            )
                        }
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (marker == null) throw failure else null
            }
    currentCoroutineContext().ensureActive()
    if (
        cached != null &&
            marker != null &&
            !hasStaleEmptyPlan(marker, cached, target, readingPolicy)
    ) {
        return cached
    }
    return vocabulary.progression.withLock {
        modelExecution.withLock {
            currentCoroutineContext().ensureActive()
            // A cache may disappear; the immutable progression
            // snapshot is authoritative and never allocates twice.
            val mayIntroduce =
                store?.let { withContext(Dispatchers.IO) { it.mayIntroduce(id, text) } } ?: true
            val prior =
                loadOrHealWordPlan(
                    text = text,
                    key = key,
                    planKey = planKey,
                    cached = cached,
                    mayIntroduce = mayIntroduce,
                    store = store,
                    vocabulary = vocabulary,
                    source = source,
                    target = target,
                    readingPolicy = readingPolicy,
                )
            if (prior != null) restoreWordPlan(text, prior)
            else {
                check(cached == null || marker?.words?.isEmpty() == true) {
                    "Derived word cache has no authoritative plan"
                }
                val result =
                    withTimeout(60_000) {
                        incrementalMessage(id, text, key, mayIntroduce, inputOverride)
                    }
                val snapshot =
                    withContext(Dispatchers.IO) { markerFor(result.first, result.second) }
                currentCoroutineContext().ensureActive()
                if (synchronized(lock) { closed }) {
                    throw CancellationException("Translation owner closed")
                }
                if (onBeforePersist != null && !onBeforePersist(result.first)) {
                    uiState.flushOnMain()
                    throw QuotaPausedTaskException()
                }
                withContext(Dispatchers.IO) {
                    if (store != null) {
                        store.commit(
                            key,
                            planKey,
                            result.first,
                            snapshot,
                            result.second,
                            vocabulary,
                            messageId = id,
                        )
                    } else {
                        result.second?.let(vocabulary::commit)
                        vocabulary.commitTransientPlan(planKey, snapshot)
                        if (vocabulary.recordCommittedWordsInTransaction(planKey, result.first)) {
                            EncounteredVocabStore.bumpRevision()
                        }
                    }
                }
                result.first
            }
        }
    }
}

internal suspend fun ConversationTranslation.refreshWordReading(
    value: FullMessageTranslation
): FullMessageTranslation {
    val results = mutableMapOf<String, FullMessageReading>()
    val words =
        requireNotNull(value.words).map { word ->
            val guide =
                results[word.target] ?: safeReading(word.target).also { results[word.target] = it }
            word.copy(reading = guide.text)
        }
    val failure =
        results.values.firstOrNull { it.status == FullMessageReadingStatus.UNAVAILABLE }?.failure
    val hasGuide = words.any { it.reading != null }
    return value.copy(
        words = words,
        practiceReading =
            if (hasGuide) WordReplacement.compose(value.original, words, reading = true) else null,
        readingPolicy = readingPolicy,
        readingStatus =
            when {
                hasGuide -> FullMessageReadingStatus.AVAILABLE
                failure != null -> FullMessageReadingStatus.UNAVAILABLE
                else -> FullMessageReadingStatus.NOT_NEEDED
            },
        readingFailure = if (hasGuide) null else failure,
    )
}

internal fun ConversationTranslation.markerFor(
    value: FullMessageTranslation,
    addition: IntroducedWord?,
): WordMessagePlan =
    WordMessagePlan(
        WordMessagePlan.hash(value.original),
        value.inputLanguage,
        target,
        source,
        value.words?.map { word ->
            WordPlanReference(
                word.start,
                word.length,
                vocabulary.reference(
                    value.inputLanguage,
                    target,
                    word.vocabularyKey
                        ?: IncrementalWords.normalized(word.source, value.inputLanguage),
                ),
            )
        },
        addition?.let { vocabulary.reference(it.source, it.target, it.key) },
    )

internal fun ConversationTranslation.referencedWords(
    text: String,
    plan: WordMessagePlan,
): List<WordReplacement>? {
    require(
        plan.originalHash == WordMessagePlan.hash(text) &&
            plan.target == target &&
            plan.meaningLanguage == source
    )
    if (plan.words == null) {
        require(plan.input == target && plan.introducedID == null)
        return null
    }
    var end = 0
    val nonLatinInput = MessageSegmentation.primaryScript(plan.input) != ScriptFamily.LATIN
    val spans =
        plan.words.map { ref ->
            require(ref.start >= end && ref.length > 0 && ref.start + ref.length <= text.length)
            val original = text.substring(ref.start, ref.start + ref.length)
            val word = vocabulary.referenced(ref.wordID, plan.input, target)
            val exactNativeMatch = word.key == IncrementalWords.normalized(original, plan.input)
            val romanizedNativeMatch =
                nonLatinInput &&
                    !MessageSegmentation.containsNonLatinLetters(original) &&
                    MessageSegmentation.containsLetters(word.key, plan.input)
            require(exactNativeMatch || romanizedNativeMatch)
            end = ref.start + ref.length
            WordReplacement(
                ref.start,
                ref.length,
                original,
                word.translation,
                word.reading,
                vocabularyKey = word.key.takeIf { !exactNativeMatch },
            )
        }
    if (plan.introducedID != null) require(plan.words.any { it.wordID == plan.introducedID })
    return spans
}

internal suspend fun ConversationTranslation.restoreWordPlan(
    text: String,
    plan: WordMessagePlan,
): FullMessageTranslation {
    val spans =
        withContext(Dispatchers.IO) { referencedWords(text, plan) }
            ?: run {
                val practice =
                    if (
                        plan.input == target &&
                            MessageSegmentation.primaryScript(target) != ScriptFamily.LATIN &&
                            !MessageSegmentation.containsNonLatinLetters(text)
                    ) {
                        RomanizedScriptShield.assess(text, emptyList(), source, target)
                            ?.takeIf { it.language == target }
                            ?.let { romanizedNormalizer?.normalize(text, it)?.normalizedText }
                            ?: text
                    } else text
                val meaning =
                    resolveReverseMeaning(practice, meaningLanguage = source, fromLanguage = target)
                val guide = safeReading(practice)
                return FullMessageTranslation(
                    text,
                    practice,
                    meaning,
                    plan.input,
                    target,
                    source,
                    practiceReading = guide.text,
                    readingPolicy = readingPolicy,
                    readingStatus = guide.status,
                    readingFailure = guide.failure,
                )
            }
    return refreshWordReading(
        FullMessageTranslation(
            text,
            WordReplacement.compose(text, spans, false),
            text,
            plan.input,
            target,
            source,
            words = spans,
        )
    )
}

internal suspend fun ConversationTranslation.incrementalMessage(
    id: String,
    text: String,
    key: String,
    mayIntroduce: Boolean,
    forcedInput: String? = null,
): Pair<FullMessageTranslation, IntroducedWord?> {
    val groups = classifyGroups(text, forcedInput)
    currentCoroutineContext().ensureActive()
    if (groups.size == 1 && groups.first().inputScript == InputScript.ROMANIZED) {
        return incrementalRomanizedMessage(id, text, key, mayIntroduce, groups.first())
    }
    if (groups.any { it.inputScript == InputScript.ROMANIZED }) {
        // Mixed multi-sentence containing a Romanized segment: abstain cleanly on Romanized spans
        // by blocking them from incremental word replacement.
        val blockedRomanized =
            groups.filter { it.inputScript == InputScript.ROMANIZED }.map { it.start until it.end }
        if (groups.all { it.inputScript == InputScript.ROMANIZED }) {
            return FullMessageTranslation(
                text,
                text,
                text,
                groups.first().language,
                target,
                source,
                words = emptyList(),
            ) to null
        }
        val input = source
        val blockedTargetRanges =
            groups
                .filter { it.language == target || it.inputScript == InputScript.ROMANIZED }
                .map { it.start until it.end }
        return incrementalNativeTokens(
            id,
            text,
            key,
            mayIntroduce,
            input,
            blockedTargetRanges,
            blockedRomanized,
        )
    }
    val input =
        when {
            groups.all { it.language == target } -> target
            groups.size == 1 -> groups.first().language
            else -> source
        }
    if (input == target) {
        val meaning = resolveReverseMeaning(text, meaningLanguage = source, fromLanguage = target)
        return FullMessageTranslation(text, text, meaning, input, target, source) to null
    }
    val blockedTargetRanges =
        if (groups.size > 1) groups.filter { it.language == target }.map { it.start until it.end }
        else emptyList()
    return incrementalNativeTokens(
        id,
        text,
        key,
        mayIntroduce,
        input,
        blockedTargetRanges,
        emptyList(),
    )
}

private suspend fun ConversationTranslation.incrementalRomanizedMessage(
    id: String,
    text: String,
    key: String,
    mayIntroduce: Boolean,
    group: ClassifiedSegmentGroup,
): Pair<FullMessageTranslation, IntroducedWord?> {
    val input = group.language
    val assessment = group.romanizedAssessment
    val normalized = assessment?.let { romanizedNormalizer?.normalize(text, it) }
    currentCoroutineContext().ensureActive()
    if (normalized == null) {
        // Pedagogical Abstention: commit 0 words, preserve exact authored original.
        return FullMessageTranslation(
            text,
            text,
            text,
            input,
            target,
            source,
            words = emptyList(),
        ) to null
    }
    if (input == target) {
        val meaning =
            resolveReverseMeaning(
                normalized.normalizedText,
                meaningLanguage = source,
                fromLanguage = target,
            )
        return FullMessageTranslation(
            text,
            normalized.normalizedText,
            meaning,
            target,
            target,
            source,
        ) to null
    }

    // Native-script vocabulary keys ONLY: never store raw -Latn tokens in IntroducedWords.
    val nativeTokens =
        normalized.tokens.filter { !it.isCodeMixLoanword && it.nativeForm.isNotBlank() }
    val known = mutableMapOf<String, IntroducedWord>()
    var targetCharacters = 0L
    var guideCharacters = 0L
    for (tok in nativeTokens) {
        val nativeKey = IncrementalWords.normalized(tok.nativeForm, input)
        if (nativeKey !in known) {
            withContext(Dispatchers.IO) { vocabulary.word(input, target, nativeKey) }
                ?.let {
                    targetCharacters += it.translation.length
                    guideCharacters += (it.reading ?: it.translation).length
                    check(targetCharacters <= 2_097_152L && guideCharacters <= 2_097_152L) {
                        "Word snapshot exceeds message record capacity"
                    }
                    known[nativeKey] = it
                }
        }
    }

    var addition: IntroducedWord? = null
    val candidates =
        nativeTokens
            .distinctBy { IncrementalWords.normalized(it.nativeForm, input) }
            .filter { tok ->
                val nativeKey = IncrementalWords.normalized(tok.nativeForm, input)
                nativeKey !in known &&
                    tok.confidenceMargin >= 0.25 &&
                    romanizedNormalizer?.isPolysemous(input, tok.nativeForm) != true
            }
    if (mayIntroduce && candidates.isNotEmpty() && translator.isReady(input, target)) {
        publish(key, MessageTranslationState(MessageTranslationPhase.TRANSLATING))
        val fullSentenceTarget =
            try {
                translateWithBoundedRetry(normalized.normalizedText, input, target).trim()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        currentCoroutineContext().ensureActive()
        if (
            fullSentenceTarget != null &&
                TranslationIntegrityGuard.isValidRomanizedTranslation(
                    text,
                    normalized.normalizedText,
                    fullSentenceTarget,
                    input,
                    target,
                )
        ) {
            val encounters =
                withContext(Dispatchers.IO) {
                    vocabulary.encounters(
                        input,
                        candidates.map { IncrementalWords.normalized(it.nativeForm, input) },
                    )
                }
            val start = IncrementalWords.candidateStart(id, candidates.size)
            val ordered =
                SpacedExposureScorer.prioritizeCandidates(
                    candidates = candidates,
                    nowMs = System.currentTimeMillis(),
                    baseStartIndex = start,
                    encounterFor = { tok ->
                        encounters[IncrementalWords.normalized(tok.nativeForm, input)]
                    },
                )
            for (tok in ordered) {
                val nativeKey = IncrementalWords.normalized(tok.nativeForm, input)
                val translated =
                    translateWordInContextWithBoundedRetry(
                            tok.nativeForm,
                            normalized.normalizedText,
                            input,
                            target,
                        )
                        .trim()
                currentCoroutineContext().ensureActive()
                require(translated.toByteArray(Charsets.UTF_8).size <= 2_097_152) {
                    "Word equivalent exceeds record capacity"
                }
                if (
                    translated.isBlank() ||
                        IncrementalWords.normalized(translated, input) == nativeKey
                ) {
                    continue
                }
                // Gate 3: Dual-Translation Context Attestation
                if (
                    !TranslationIntegrityGuard.isContextuallyAttested(
                        translated,
                        fullSentenceTarget,
                        target,
                    )
                ) {
                    continue
                }
                val guide = safeReading(translated)
                if (guide.status == FullMessageReadingStatus.UNAVAILABLE) {
                    continue
                }
                val word =
                    IntroducedWord(
                        input,
                        target,
                        nativeKey,
                        translated,
                        guide.text,
                        readingPolicy,
                    )
                known[nativeKey] = word
                addition = word
                break
            }
        }
    }

    val spans = nativeTokens.mapNotNull { tok ->
        val nativeKey = IncrementalWords.normalized(tok.nativeForm, input)
        known[nativeKey]?.let { word ->
            WordReplacement(
                tok.start,
                tok.end - tok.start,
                tok.raw,
                word.translation,
                word.reading,
                vocabularyKey = nativeKey,
            )
        }
    }
    var value =
        FullMessageTranslation(
            text,
            WordReplacement.compose(text, spans, reading = false),
            text,
            input,
            target,
            source,
            words = spans,
        )
    value = refreshWordReading(value)
    return value to addition
}

private suspend fun ConversationTranslation.incrementalNativeTokens(
    id: String,
    text: String,
    key: String,
    mayIntroduce: Boolean,
    input: String,
    blockedTargetRanges: List<IntRange>,
    @Suppress("UNUSED_PARAMETER") blockedRomanizedRanges: List<IntRange>,
): Pair<FullMessageTranslation, IntroducedWord?> {
    val distinctScripts = MessageSegmentation.hasDistinctScripts(input, target)
    val tokens =
        IncrementalWords.tokens(text, input).filter { token ->
            blockedTargetRanges.none { token.start <= it.last && token.end > it.first } &&
                (!distinctScripts || !MessageSegmentation.containsLetters(token.text, target))
        }
    val known = mutableMapOf<String, IntroducedWord>()
    var targetCharacters = 0L
    var guideCharacters = 0L
    for (token in tokens) if (token.key !in known)
        withContext(Dispatchers.IO) { vocabulary.word(input, target, token.key) }
            ?.let {
                targetCharacters += it.translation.length
                guideCharacters += (it.reading ?: it.translation).length
                check(targetCharacters <= 2_097_152L && guideCharacters <= 2_097_152L) {
                    "Word snapshot exceeds message record capacity"
                }
                known[token.key] = it
            }
    var addition: IntroducedWord? = null
    // ICU supplies lexical boundaries, not POS. Randomize only the
    // unfamiliar, literal-safe distinct candidates; old plans bypass this.
    val distinctTokenCount = tokens.distinctBy { it.key }.size
    val candidates = prioritizeContentCandidates(tokens, known, input)
    val encounters =
        withContext(Dispatchers.IO) { vocabulary.encounters(input, candidates.map { it.key }) }
    val readingCache = mutableMapOf<String, FullMessageReading>()
    val selected =
        selectAttestedNativeCandidate(
            NativeCandidateConfig(id, text, target, distinctTokenCount, candidates, mayIntroduce),
            NativeCandidateHooks(
                shouldSkipCandidate = { token ->
                    !distinctScripts &&
                        candidates.size > 1 &&
                        MessageSegmentation.matchesShortTarget(
                            token.text,
                            target,
                            input,
                            possibleLanguages(token.text),
                        )
                },
                ensureReady = {
                    if (
                        (input != source || translator.requiresStrictPrimaryReadiness) &&
                            !translator.isReady(input, target)
                    ) {
                        recordMissingLanguages(input, target)
                        error("Required language models are not prepared; no download fallback")
                    }
                },
                onTranslating = {
                    publish(key, MessageTranslationState(MessageTranslationPhase.TRANSLATING))
                },
                translateFullSentence = {
                    val mixed = distinctScripts && MessageSegmentation.containsLetters(text, target)
                    translateForDirection(text, input, target, mixed)
                },
                translateWordInContext = { word ->
                    translateWordInContextWithBoundedRetry(word, text, input, target)
                },
                normalizeForInput = { IncrementalWords.normalized(it, input) },
                encounterFor = { encounters[it.key] },
                isAcceptedReading = { _, translated ->
                    readingCache.getOrPut(translated) { safeReading(translated) }.status !=
                        FullMessageReadingStatus.UNAVAILABLE
                },
            ),
        )
    if (selected != null) {
        val (token, translated) = selected
        val guide = readingCache.getOrPut(translated) { safeReading(translated) }
        if (guide.status != FullMessageReadingStatus.UNAVAILABLE) {
            val word =
                IntroducedWord(input, target, token.key, translated, guide.text, readingPolicy)
            known[token.key] = word
            addition = word
        }
    }
    return finalizeNativeTokens(this, text, input, target, source, tokens, known, addition)
}

private fun prioritizeContentCandidates(
    tokens: List<IncrementalWords.Token>,
    known: Map<String, IntroducedWord>,
    input: String,
): List<IncrementalWords.Token> {
    val all = tokens.distinctBy { it.key }.filterNot { it.key in known }
    return all.filterNot { TranslationIntegrityGuard.isLowPriorityFunctionWord(it.text, input) }
        .ifEmpty { all }
}

private suspend fun finalizeNativeTokens(
    owner: ConversationTranslation,
    text: String,
    input: String,
    target: String,
    source: String,
    tokens: List<IncrementalWords.Token>,
    known: Map<String, IntroducedWord>,
    initialAddition: IntroducedWord?,
): Pair<FullMessageTranslation, IntroducedWord?> {
    var addition = initialAddition
    val spans = buildWordSpans(tokens, known)
    var value =
        owner.refreshWordReading(
            FullMessageTranslation(
                text,
                WordReplacement.compose(text, spans, reading = false),
                text,
                input,
                target,
                source,
                words = spans,
            )
        )
    if (value.readingStatus == FullMessageReadingStatus.UNAVAILABLE && addition != null) {
        val droppedKey = addition.key
        addition = null
        val filtered = spans.filterNot {
            IncrementalWords.normalized(it.source, input) == droppedKey
        }
        value =
            owner.refreshWordReading(
                FullMessageTranslation(
                    text,
                    WordReplacement.compose(text, filtered, reading = false),
                    text,
                    input,
                    target,
                    source,
                    words = filtered,
                )
            )
    }
    return value to addition
}

private fun buildWordSpans(
    tokens: List<IncrementalWords.Token>,
    known: Map<String, IntroducedWord>,
): List<WordReplacement> = tokens.mapNotNull { token ->
    known[token.key]?.let { word ->
        WordReplacement(
            token.start,
            token.end - token.start,
            token.text,
            word.translation,
            word.reading,
        )
    }
}

private fun hasStaleEmptyPlan(
    plan: WordMessagePlan,
    cached: FullMessageTranslation?,
    target: String,
    readingPolicy: String,
): Boolean =
    plan.words != null &&
        plan.words.isEmpty() &&
        plan.input != target &&
        (cached == null || cached.readingPolicy != readingPolicy)

private suspend fun loadOrHealWordPlan(
    text: String,
    key: String,
    planKey: String,
    cached: FullMessageTranslation?,
    mayIntroduce: Boolean,
    store: FullMessageTranslationStore?,
    vocabulary: IntroducedWords,
    source: String,
    target: String,
    readingPolicy: String,
): WordMessagePlan? {
    val prior =
        store?.let { withContext(Dispatchers.IO) { it.plan(planKey) } }
            ?: vocabulary.transientPlan(planKey)
            ?: return null
    val eligibleToHeal =
        mayIntroduce &&
            hasStaleEmptyPlan(prior, cached, target, readingPolicy) &&
            RomanizedScriptShield.assess(text, emptyList(), source, target) == null &&
            hasEligibleSourceTokens(text, prior.input, target)
    if (!eligibleToHeal) return prior
    withContext(Dispatchers.IO) {
        if (store != null) store.removeEmptyPlan(key, planKey)
        else vocabulary.removeEmptyTransientPlan(planKey)
    }
    return null
}

private fun hasEligibleSourceTokens(text: String, input: String, target: String): Boolean {
    val distinctScripts = MessageSegmentation.hasDistinctScripts(input, target)
    return IncrementalWords.tokens(text, input).any { token ->
        !distinctScripts || !MessageSegmentation.containsLetters(token.text, target)
    }
}
