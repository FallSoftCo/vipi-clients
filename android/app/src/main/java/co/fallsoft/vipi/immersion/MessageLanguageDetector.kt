package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.core.slang.SlangAugmentResult
import co.fallsoft.vipi.core.slang.SlangTranslationAugmenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Per-sentence language detection, script-run routing, and bounded-retry local ML Kit translation
 * helpers shared by [FullMessagePipeline] and [IncrementalWordPipeline].
 */
internal data class ClassifiedSegmentGroup(
    val start: Int,
    val end: Int,
    val language: String,
    val mixedDistinctScripts: Boolean,
    val inputScript: InputScript = InputScript.NATIVE,
    val romanizedAssessment: RomanizedAssessment? = null,
)

internal suspend fun ConversationTranslation.possibleLanguages(
    text: String
): List<Pair<String, Float>> =
    try {
        withTimeoutOrNull(2_000) { language.identifyPossible(text) }.orEmpty()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }

internal suspend fun ConversationTranslation.possibleRawLanguages(
    text: String
): List<Pair<String, Float>> =
    try {
        withTimeoutOrNull(2_000) { language.identifyPossibleRaw(text) }.orEmpty()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }

private fun filterNonLatnHypotheses(raw: List<Pair<String, Float>>): List<Pair<String, Float>> =
    raw.mapNotNull { (tag, score) ->
        if (RomanizedScriptShield.parseExplicitLatnBase(tag) != null) null
        else translationCode(tag)?.let { it to score }
    }

private fun resolveSlangSourceHint(
    segment: String,
    source: String,
    target: String,
    classifiedLang: String,
    mixedDistinctScripts: Boolean,
    hyps: List<Pair<String, Float>>,
    allowed: Set<String>,
    slangLookup: SlangPackLookupProvider?,
): String? {
    if (slangLookup == null || mixedDistinctScripts || classifiedLang == target) return null
    val top = hyps.firstOrNull()
    val hinted =
        SlangTranslationAugmenter.resolveSourceLanguageHint(
            text = segment,
            knownLang = source,
            targetLang = target,
            predictedLang = top?.first,
            predictedConfidence = top?.second?.toDouble() ?: 0.0,
            installedLanguages = slangLookup.installedLanguages(),
            packProvider = slangLookup.packProvider,
        ) ?: return null
    return canonicalLanguageTag(hinted).takeIf { it in allowed }
}

private fun classifyNonForcedSegment(
    segment: String,
    start: Int,
    end: Int,
    rawHyps: List<Pair<String, Float>>,
    source: String,
    target: String,
    allowed: Set<String>,
    slangLookup: SlangPackLookupProvider?,
): ClassifiedSegmentGroup {
    val assessment = RomanizedScriptShield.assess(segment, rawHyps, source, target)
    if (assessment != null) {
        return ClassifiedSegmentGroup(
            start,
            end,
            assessment.language,
            mixedDistinctScripts = false,
            inputScript = InputScript.ROMANIZED,
            romanizedAssessment = assessment,
        )
    }
    val hyps = filterNonLatnHypotheses(rawHyps)
    val result =
        MessageSegmentation.classifySegment(
            segment,
            source,
            target,
            hyps,
            allowedLanguages = allowed,
            tokenCountProvider = { s, lang -> IncrementalWords.tokens(s, lang).size },
        )
    val rawLang = result.language.takeIf { it in allowed } ?: source
    val lang =
        resolveSlangSourceHint(
            segment = segment,
            source = source,
            target = target,
            classifiedLang = rawLang,
            mixedDistinctScripts = result.mixedDistinctScripts,
            hyps = hyps,
            allowed = allowed,
            slangLookup = slangLookup,
        ) ?: rawLang
    return ClassifiedSegmentGroup(start, end, lang, result.mixedDistinctScripts)
}

internal suspend fun ConversationTranslation.classifyGroups(
    text: String,
    forcedInput: String?,
): List<ClassifiedSegmentGroup> {
    val allowed = translationCodes
    if (forcedInput != null) {
        if (
            RomanizedScriptShield.tierFor(forcedInput) != null &&
                !MessageSegmentation.containsNonLatinLetters(text)
        ) {
            val assessment = RomanizedScriptShield.assess(text, emptyList(), source, target)
            if (assessment != null && assessment.language == forcedInput) {
                return listOf(
                    ClassifiedSegmentGroup(
                        0,
                        text.length,
                        forcedInput,
                        mixedDistinctScripts = false,
                        inputScript = InputScript.ROMANIZED,
                        romanizedAssessment = assessment,
                    )
                )
            }
        }
        val mixed =
            MessageSegmentation.hasDistinctScripts(forcedInput, target) &&
                MessageSegmentation.containsLetters(text, forcedInput) &&
                MessageSegmentation.containsLetters(text, target)
        return listOf(ClassifiedSegmentGroup(0, text.length, forcedInput, mixed))
    }
    val ranges = MessageSegmentation.sentenceRanges(text)
    if (ranges.size <= 1) {
        val rawHyps = possibleRawLanguages(text)
        return listOf(
            classifyNonForcedSegment(
                text,
                0,
                text.length,
                rawHyps,
                source,
                target,
                allowed,
                slangLookup,
            )
        )
    }
    val groups = mutableListOf<ClassifiedSegmentGroup>()
    for (range in ranges) {
        val segment = text.substring(range.first, range.last + 1)
        val rawHyps = possibleRawLanguages(segment)
        val group =
            classifyNonForcedSegment(
                segment,
                range.first,
                range.last + 1,
                rawHyps,
                source,
                target,
                allowed,
                slangLookup,
            )
        val last = groups.lastOrNull()
        if (
            last != null &&
                last.language == group.language &&
                last.inputScript == group.inputScript &&
                last.inputScript == InputScript.NATIVE
        ) {
            groups[groups.lastIndex] =
                ClassifiedSegmentGroup(
                    last.start,
                    group.end,
                    group.language,
                    last.mixedDistinctScripts || group.mixedDistinctScripts,
                )
        } else {
            groups += group
        }
    }
    if (groups.size == 1) {
        val only = groups.first()
        return listOf(only.copy(start = 0, end = text.length))
    }
    return groups
}

internal suspend fun ConversationTranslation.ensureDirectionReady(input: String, out: String) {
    if (input == out) return
    if (
        (input != source || translator.requiresStrictPrimaryReadiness) &&
            !translator.isReady(input, out)
    ) {
        recordMissingLanguages(input, out)
        error("Required language models are not prepared")
    }
}

internal suspend fun ConversationTranslation.translateWithBoundedRetry(
    text: String,
    input: String,
    target: String,
): String {
    val maxAttempts = 3
    var attempt = 1
    while (true) {
        try {
            return withTimeout(30_000L) { translator.translate(text, input, target) }
        } catch (timeout: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (attempt >= maxAttempts) throw timeout
            attempt++
            delay(if (attempt == 2) 250L else 1_000L)
        }
    }
}

internal suspend fun ConversationTranslation.translateWordInContextWithBoundedRetry(
    word: String,
    sentence: String,
    input: String,
    target: String,
): String {
    val maxAttempts = 3
    var attempt = 1
    while (true) {
        try {
            return withTimeout(30_000L) {
                translator.translateWordInContext(word, sentence, input, target)
            }
        } catch (timeout: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (attempt >= maxAttempts) throw timeout
            attempt++
            delay(if (attempt == 2) 250L else 1_000L)
        }
    }
}

internal suspend fun ConversationTranslation.translateForDirection(
    text: String,
    input: String,
    out: String,
    mixedDistinctScripts: Boolean,
): String {
    if (!mixedDistinctScripts || !MessageSegmentation.hasDistinctScripts(input, out)) {
        return translateWithBoundedRetry(text, input, out)
    }
    val runs = MessageSegmentation.scriptRuns(text, input, out)
    val result = StringBuilder(text.length)
    for (run in runs) {
        val piece = text.substring(run.start, run.end)
        when (run.kind) {
            ScriptRunKind.SOURCE -> result.append(translateWithBoundedRetry(piece, input, out))
            ScriptRunKind.TARGET,
            ScriptRunKind.LITERAL -> result.append(piece)
        }
    }
    return result.toString()
}

internal suspend fun ConversationTranslation.resolveReverseMeaning(
    targetText: String,
    meaningLanguage: String = source,
    fromLanguage: String = target,
): String {
    if (fromLanguage == meaningLanguage) return targetText
    slangLookup?.packProvider?.let { provider ->
        val aug =
            SlangTranslationAugmenter.augment(
                text = targetText,
                sourceLang = fromLanguage,
                targetLang = meaningLanguage,
                packProvider = provider,
            )
        if (aug is SlangAugmentResult.DirectBypass && aug.translated.isNotBlank()) {
            return aug.translated.trim()
        }
    }
    if (!translator.isReady(fromLanguage, meaningLanguage)) return targetText
    val mixed =
        MessageSegmentation.hasDistinctScripts(fromLanguage, meaningLanguage) &&
            MessageSegmentation.containsLetters(targetText, fromLanguage) &&
            MessageSegmentation.containsLetters(targetText, meaningLanguage)
    return try {
        translateForDirection(targetText, fromLanguage, meaningLanguage, mixed).trim().takeIf {
            it.isNotBlank()
        } ?: targetText
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        targetText
    }
}
