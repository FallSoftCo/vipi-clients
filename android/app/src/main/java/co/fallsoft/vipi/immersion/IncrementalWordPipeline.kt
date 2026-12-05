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
    if (cached != null && marker != null) return cached
    return vocabulary.progression.withLock {
        modelExecution.withLock {
            currentCoroutineContext().ensureActive()
            // A cache may disappear; the immutable progression
            // snapshot is authoritative and never allocates twice.
            val prior = store?.plan(planKey) ?: vocabulary.transientPlan(planKey)
            if (prior != null) restoreWordPlan(text, prior)
            else {
                check(cached == null) { "Derived word cache has no authoritative plan" }
                val mayIntroduce = store?.mayIntroduce(id, text) ?: true
                val result =
                    withTimeout(60_000) {
                        incrementalMessage(id, text, key, mayIntroduce, inputOverride)
                    }
                val snapshot = markerFor(result.first, result.second)
                currentCoroutineContext().ensureActive()
                withContext(Dispatchers.IO) {
                    synchronized(lock) {
                        if (closed) throw CancellationException("Translation owner closed")
                        if (store != null)
                            store.commit(
                                key,
                                planKey,
                                result.first,
                                snapshot,
                                result.second,
                                vocabulary,
                            )
                        else {
                            result.second?.let(vocabulary::commit)
                            vocabulary.commitTransientPlan(planKey, snapshot)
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
            if (failure == null && hasGuide)
                WordReplacement.compose(value.original, words, reading = true)
            else null,
        readingPolicy = readingPolicy,
        readingStatus =
            if (failure != null) FullMessageReadingStatus.UNAVAILABLE
            else if (hasGuide) FullMessageReadingStatus.AVAILABLE
            else FullMessageReadingStatus.NOT_NEEDED,
        readingFailure = failure,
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
                    IncrementalWords.normalized(word.source, value.inputLanguage),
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
    val spans =
        plan.words.map { ref ->
            require(ref.start >= end && ref.length > 0 && ref.start + ref.length <= text.length)
            val original = text.substring(ref.start, ref.start + ref.length)
            val word = vocabulary.referenced(ref.wordID, plan.input, target)
            require(word.key == IncrementalWords.normalized(original, plan.input))
            end = ref.start + ref.length
            WordReplacement(ref.start, ref.length, original, word.translation, word.reading)
        }
    if (plan.introducedID != null) require(plan.words.any { it.wordID == plan.introducedID })
    return spans
}

internal suspend fun ConversationTranslation.restoreWordPlan(
    text: String,
    plan: WordMessagePlan,
): FullMessageTranslation {
    val spans =
        referencedWords(text, plan)
            ?: run {
                val meaning =
                    resolveReverseMeaning(text, meaningLanguage = source, fromLanguage = target)
                val guide = safeReading(text)
                return FullMessageTranslation(
                    text,
                    text,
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
        vocabulary.word(input, target, token.key)?.let {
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
    val candidates = tokens.distinctBy { it.key }.filterNot { it.key in known }
    val start =
        if (candidates.isEmpty()) 0 else IncrementalWords.candidateStart(id, candidates.size)
    for (offset in candidates.indices) {
        if (!mayIntroduce) break
        val token = candidates[(start + offset) % candidates.size]
        if (!distinctScripts && candidates.size > 1) {
            val wordHyps = possibleLanguages(token.text)
            if (MessageSegmentation.matchesShortTarget(token.text, target, input, wordHyps)) {
                continue
            }
        }
        if (
            (input != source || translator is LocalTranslation) &&
                !translator.isReady(input, target)
        ) {
            missingInputLanguages = missingInputLanguages + input + target
            if (input == source) preparationFailed = true
            error("Required language models are not prepared; no download fallback")
        }
        publish(key, MessageTranslationState(MessageTranslationPhase.TRANSLATING))
        val translated = translateWithBoundedRetry(token.text, input, target).trim()
        currentCoroutineContext().ensureActive()
        require(translated.toByteArray(Charsets.UTF_8).size <= 2_097_152) {
            "Word equivalent exceeds record capacity"
        }
        if (translated.isBlank() || IncrementalWords.normalized(translated, input) == token.key)
            continue
        val guide = safeReading(translated)
        check(guide.status != FullMessageReadingStatus.UNAVAILABLE) {
            "Required word reading unavailable"
        }
        val word = IntroducedWord(input, target, token.key, translated, guide.text, readingPolicy)
        known[token.key] = word
        addition = word
        break
    }
    val spans = tokens.mapNotNull { token ->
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
    // Only inserted practice text is transliterated; source words and all
    // punctuation remain exactly authored. A policy refresh cannot add words.
    value = refreshWordReading(value)
    check(value.readingStatus != FullMessageReadingStatus.UNAVAILABLE) {
        "Required word reading unavailable"
    }
    return value to addition
}
