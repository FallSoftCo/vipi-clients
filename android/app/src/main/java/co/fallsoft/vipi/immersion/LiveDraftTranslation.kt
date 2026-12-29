package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.readings.FullMessageReadingStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val LIVE_COMPOSER_PREVIEW_ID = "__live_composer_preview__"
private const val LIVE_COMPOSER_PREVIEW_KEY = "__live_composer_preview_key__"
private const val LIVE_PREVIEW_TIMEOUT_MS = 15_000L

internal data class LiveDraftTranslation(
    val preview: LiveComposerLensPreview,
    val prepared: FullMessageTranslation?,
)

/**
 * Computes an on-device, strictly read-only live preview for [draftText] using this conversation's
 * existing translator and detector. Never mutates [IntroducedWords], never writes to
 * [FullMessageTranslationStore], and never requests language model downloads.
 */
internal suspend fun ConversationTranslation.previewLiveDraft(
    draftText: String,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): LiveDraftTranslation? =
    withContext(dispatcher) {
        if (closed || draftText.trim().length < LiveComposerLensPolicy.MIN_NON_WHITESPACE_CHARS) {
            return@withContext null
        }
        if (!translator.isReady(source, target) && !translator.isReady(target, source)) {
            return@withContext null
        }
        val groups = classifyGroups(draftText, forcedInput = null)
        currentCoroutineContext().ensureActive()

        if (groups.all { it.language == target }) {
            return@withContext previewTargetDraftMeaning(draftText, groups)
        }

        if (mode == ImmersionMode.FULL_MESSAGES) {
            return@withContext previewDeepForward(draftText, groups)
        }

        previewShallowReadOnly(draftText, groups)
    }

private suspend fun ConversationTranslation.previewTargetDraftMeaning(
    draftText: String,
    groups: List<ClassifiedSegmentGroup>,
): LiveDraftTranslation? {
    if (!translator.isReady(target, source)) return null
    val practice =
        if (groups.size == 1 && groups.first().inputScript == InputScript.ROMANIZED) {
            val assessment = groups.first().romanizedAssessment ?: return null
            romanizedNormalizer?.normalize(draftText, assessment)?.normalizedText ?: return null
        } else if (groups.any { it.inputScript == InputScript.ROMANIZED }) {
            return null
        } else {
            draftText
        }
    currentCoroutineContext().ensureActive()
    val meaning = modelExecution.withLock {
        withTimeout(LIVE_PREVIEW_TIMEOUT_MS) {
            resolveReverseMeaning(practice, meaningLanguage = source, fromLanguage = target)
        }
    }
    currentCoroutineContext().ensureActive()
    if (!LiveComposerLensPolicy.shouldDisplayPreview(draftText, meaning)) return null
    val reading = safeReading(practice)
    val prepared =
        FullMessageTranslation(
            original = draftText,
            practiceText = practice,
            meaningText = meaning,
            inputLanguage = target,
            practiceLanguage = target,
            meaningLanguage = source,
            practiceReading = reading.text,
            readingPolicy = readingPolicy,
            readingStatus = reading.status,
            readingFailure = reading.failure,
            words = null,
            mode = mode,
        )
    return LiveDraftTranslation(
        preview =
            LiveComposerLensPreview(
                sourceText = draftText,
                displayText = meaning,
                spokenText = practice,
                spokenLanguage = target,
                isReverseMeaning = true,
                targetHighlights = emptyList(),
                dominantLanguage = source,
            ),
        prepared = prepared,
    )
}

private suspend fun ConversationTranslation.previewDeepForward(
    draftText: String,
    groups: List<ClassifiedSegmentGroup>,
): LiveDraftTranslation? {
    if (!areGroupsReadyForForward(draftText, groups)) return null
    val translated = modelExecution.withLock {
        withTimeout(LIVE_PREVIEW_TIMEOUT_MS) {
            fullMessage(draftText, key = LIVE_COMPOSER_PREVIEW_KEY, forcedInput = null)
        }
    }
    currentCoroutineContext().ensureActive()
    if (!LiveComposerLensPolicy.shouldDisplayPreview(draftText, translated.practiceText)) {
        return null
    }
    val reading = safeReading(translated.practiceText)
    val prepared =
        translated.copy(
            practiceReading = reading.text,
            readingPolicy = readingPolicy,
            readingStatus = reading.status,
            readingFailure = reading.failure,
        )
    return LiveDraftTranslation(
        preview =
            LiveComposerLensPreview(
                sourceText = draftText,
                displayText = prepared.practiceText,
                spokenText = prepared.practiceText,
                spokenLanguage = target,
                isReverseMeaning = false,
                targetHighlights = emptyList(),
                dominantLanguage = target,
            ),
        prepared = prepared,
    )
}

private suspend fun ConversationTranslation.previewShallowReadOnly(
    draftText: String,
    groups: List<ClassifiedSegmentGroup>,
): LiveDraftTranslation? {
    val shallowInput =
        when {
            groups.size == 1 && groups.first().inputScript == InputScript.ROMANIZED ->
                groups.first().language
            groups.any { it.inputScript == InputScript.ROMANIZED } -> source
            groups.size == 1 -> groups.first().language
            else -> source
        }
    val shallowReady =
        shallowInput != target &&
            (shallowInput == source || translator.isReady(shallowInput, target)) &&
            translator.isReady(shallowInput, target)
    if (shallowReady) {
        val shallowResult =
            try {
                modelExecution.withLock {
                    withTimeout(LIVE_PREVIEW_TIMEOUT_MS) {
                        incrementalMessage(
                            id = LIVE_COMPOSER_PREVIEW_ID,
                            text = draftText,
                            key = LIVE_COMPOSER_PREVIEW_KEY,
                            mayIntroduce = true,
                            forcedInput = null,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        currentCoroutineContext().ensureActive()
        val prepared = shallowResult?.first
        val spans = prepared?.words.orEmpty()
        if (
            prepared != null &&
                spans.isNotEmpty() &&
                prepared.readingStatus != FullMessageReadingStatus.UNAVAILABLE &&
                LiveComposerLensPolicy.shouldDisplayPreview(
                    draftText,
                    prepared.practiceReading ?: prepared.practiceText,
                )
        ) {
            val spoken = spans.joinToString(" ") { it.target }
            if (spoken.isNotBlank()) {
                val reading = prepared.practiceReading?.takeIf { it.isNotBlank() }
                val showReading = reading != null
                return LiveDraftTranslation(
                    preview =
                        LiveComposerLensPreview(
                            sourceText = draftText,
                            displayText = reading ?: prepared.practiceText,
                            spokenText = spoken,
                            spokenLanguage = target,
                            isReverseMeaning = false,
                            targetHighlights = WordReplacement.ranges(spans, reading = showReading),
                            dominantLanguage = prepared.inputLanguage,
                        ),
                    prepared = prepared,
                )
            }
        }
    }

    // Quiet source->target fallback when no single word was selected read-only.
    // Keep prepared = null so sending still runs the normal shallow word pipeline.
    if (!areGroupsReadyForForward(draftText, groups)) return null
    val fallback = modelExecution.withLock {
        withTimeout(LIVE_PREVIEW_TIMEOUT_MS) {
            fullMessage(draftText, key = LIVE_COMPOSER_PREVIEW_KEY, forcedInput = null)
        }
    }
    currentCoroutineContext().ensureActive()
    if (!LiveComposerLensPolicy.shouldDisplayPreview(draftText, fallback.practiceText)) {
        return null
    }
    return LiveDraftTranslation(
        preview =
            LiveComposerLensPreview(
                sourceText = draftText,
                displayText = fallback.practiceText,
                spokenText = fallback.practiceText,
                spokenLanguage = target,
                isReverseMeaning = false,
                targetHighlights = emptyList(),
                dominantLanguage = target,
            ),
        prepared = null,
    )
}

private suspend fun ConversationTranslation.areGroupsReadyForForward(
    draftText: String,
    groups: List<ClassifiedSegmentGroup>,
): Boolean {
    for (group in groups) {
        if (group.inputScript == InputScript.ROMANIZED) {
            val piece =
                if (groups.size == 1) draftText else draftText.substring(group.start, group.end)
            val norm = group.romanizedAssessment?.let { romanizedNormalizer?.normalize(piece, it) }
            if (
                norm != null &&
                    group.language != target &&
                    !translator.isReady(group.language, target)
            ) {
                return false
            }
        } else if (group.language != target && !translator.isReady(group.language, target)) {
            return false
        }
    }
    return true
}
