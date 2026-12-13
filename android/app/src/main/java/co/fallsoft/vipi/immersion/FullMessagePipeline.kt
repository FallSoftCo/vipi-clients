package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.readings.FullMessageReadingFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Full-message immersion pipeline translating entire utterances locally via ML Kit while keeping
 * exact authored original (or reverse target->source translation) on hold. Execution serializes
 * under [ConversationTranslation.modelExecution] and commits zero vocabulary progression.
 */
internal suspend fun ConversationTranslation.resolveFullMessage(
    text: String,
    key: String,
    resident: FullMessageTranslation?,
    inputOverride: String?,
): FullMessageTranslation {
    val cached =
        resident
            ?: try {
                store?.let { withContext(Dispatchers.IO) { it.read(key, mode) } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
    return cached?.also {
        require(
            it.mode == mode &&
                it.original == text &&
                it.practiceLanguage == target &&
                it.meaningLanguage == source
        )
    }
        ?: modelExecution.withLock {
            withTimeout(60_000) { fullMessage(text, key, inputOverride) }
        }
}

internal suspend fun ConversationTranslation.safeReading(text: String): FullMessageReading =
    try {
        reading(text, target)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        FullMessageReading.unavailable(FullMessageReadingFailure.PRODUCER_FAILURE)
    }

/**
 * Reuses the pre-incremental local whole-message route, with exact authored original as the held
 * face (or target->source meaning when input is already in target). No vocabulary commit.
 */
internal suspend fun ConversationTranslation.fullMessage(
    text: String,
    key: String,
    forcedInput: String? = null,
): FullMessageTranslation {
    val groups = classifyGroups(text, forcedInput)
    currentCoroutineContext().ensureActive()
    if (groups.size == 1) {
        val single = groups.first()
        val input = single.language
        if (single.inputScript == InputScript.ROMANIZED) {
            return resolveRomanizedFullMessage(text, key, single)
        }
        if (input == target) {
            val meaning =
                resolveReverseMeaning(text, meaningLanguage = source, fromLanguage = target)
            currentCoroutineContext().ensureActive()
            return FullMessageTranslation(
                text,
                text,
                meaning,
                input,
                target,
                source,
                mode = ImmersionMode.FULL_MESSAGES,
            )
        }
        ensureDirectionReady(input, target)
        publish(key, MessageTranslationState(MessageTranslationPhase.TRANSLATING))
        val practice = translateForDirection(text, input, target, single.mixedDistinctScripts)
        currentCoroutineContext().ensureActive()
        require(practice.isNotBlank()) { "Empty local translation" }
        val meaning =
            if (input != source && translator.isReady(input, source))
                resolveReverseMeaning(text, meaningLanguage = source, fromLanguage = input)
            else text
        return FullMessageTranslation(
            text,
            practice,
            meaning,
            input,
            target,
            source,
            mode = ImmersionMode.FULL_MESSAGES,
        )
    }

    // Mixed multi-sentence message: normalize Tier 1 Romanized pieces locally, verify required
    // forward directions first, keep pure-target sentences verbatim on the practice face, and
    // abstain cleanly on Tier 2-4 / unattested Romanized pieces.
    val normalizedByGroup = HashMap<Int, NormalizationResult?>()
    for ((idx, group) in groups.withIndex()) {
        if (group.inputScript == InputScript.ROMANIZED) {
            val piece = text.substring(group.start, group.end)
            val norm = group.romanizedAssessment?.let { romanizedNormalizer?.normalize(piece, it) }
            normalizedByGroup[idx] = norm
            if (norm != null && group.language != target) {
                ensureDirectionReady(group.language, target)
            }
        } else if (group.language != target) {
            ensureDirectionReady(group.language, target)
        }
    }
    publish(key, MessageTranslationState(MessageTranslationPhase.TRANSLATING))
    val practiceBuilder = StringBuilder(text.length)
    val meaningBuilder = StringBuilder(text.length)
    var cursor = 0
    for ((idx, group) in groups.withIndex()) {
        if (group.start > cursor) {
            val gap = text.substring(cursor, group.start)
            practiceBuilder.append(gap)
            meaningBuilder.append(gap)
        }
        val piece = text.substring(group.start, group.end)
        if (group.inputScript == InputScript.ROMANIZED) {
            val norm = normalizedByGroup[idx]
            if (norm == null) {
                // Pedagogical Abstention: preserve exact authored original.
                practiceBuilder.append(piece)
                meaningBuilder.append(piece)
            } else if (group.language == target) {
                practiceBuilder.append(norm.normalizedText)
                meaningBuilder.append(
                    resolveReverseMeaning(
                        norm.normalizedText,
                        meaningLanguage = source,
                        fromLanguage = target,
                    )
                )
            } else {
                val translated =
                    translateWithBoundedRetry(norm.normalizedText, group.language, target).trim()
                if (
                    TranslationIntegrityGuard.isValidRomanizedTranslation(
                        piece,
                        norm.normalizedText,
                        translated,
                        group.language,
                        target,
                    )
                ) {
                    practiceBuilder.append(translated)
                    meaningBuilder.append(
                        if (group.language != source && translator.isReady(group.language, source))
                            resolveReverseMeaning(
                                norm.normalizedText,
                                meaningLanguage = source,
                                fromLanguage = group.language,
                            )
                        else piece
                    )
                } else {
                    practiceBuilder.append(piece)
                    meaningBuilder.append(piece)
                }
            }
        } else if (group.language == target) {
            practiceBuilder.append(piece)
            meaningBuilder.append(
                resolveReverseMeaning(piece, meaningLanguage = source, fromLanguage = target)
            )
        } else {
            practiceBuilder.append(
                translateForDirection(piece, group.language, target, group.mixedDistinctScripts)
            )
            meaningBuilder.append(
                if (group.language != source && translator.isReady(group.language, source))
                    resolveReverseMeaning(
                        piece,
                        meaningLanguage = source,
                        fromLanguage = group.language,
                    )
                else piece
            )
        }
        currentCoroutineContext().ensureActive()
        cursor = group.end
    }
    if (cursor < text.length) {
        val tail = text.substring(cursor)
        practiceBuilder.append(tail)
        meaningBuilder.append(tail)
    }
    val practice = practiceBuilder.toString()
    val meaning = meaningBuilder.toString().ifBlank { text }
    currentCoroutineContext().ensureActive()
    require(practice.isNotBlank()) { "Empty local translation" }
    val resolvedInput = if (groups.all { it.language == target }) target else source
    return FullMessageTranslation(
        text,
        practice,
        meaning,
        resolvedInput,
        target,
        source,
        mode = ImmersionMode.FULL_MESSAGES,
    )
}

private suspend fun ConversationTranslation.resolveRomanizedFullMessage(
    text: String,
    key: String,
    group: ClassifiedSegmentGroup,
): FullMessageTranslation {
    val input = group.language
    val assessment = group.romanizedAssessment
    val normalized = assessment?.let { romanizedNormalizer?.normalize(text, it) }
    currentCoroutineContext().ensureActive()
    if (normalized == null) {
        // Pedagogical Abstention: never guess or emit unverified translations for Tier 2-4 or OOV.
        return FullMessageTranslation(
            text,
            text,
            text,
            input,
            target,
            source,
            mode = ImmersionMode.FULL_MESSAGES,
        )
    }
    if (input == target) {
        val meaning =
            resolveReverseMeaning(
                normalized.normalizedText,
                meaningLanguage = source,
                fromLanguage = target,
            )
        currentCoroutineContext().ensureActive()
        return FullMessageTranslation(
            text,
            normalized.normalizedText,
            meaning,
            target,
            target,
            source,
            mode = ImmersionMode.FULL_MESSAGES,
        )
    }
    ensureDirectionReady(input, target)
    publish(key, MessageTranslationState(MessageTranslationPhase.TRANSLATING))
    val practice = translateWithBoundedRetry(normalized.normalizedText, input, target).trim()
    currentCoroutineContext().ensureActive()
    if (
        !TranslationIntegrityGuard.isValidRomanizedTranslation(
            text,
            normalized.normalizedText,
            practice,
            input,
            target,
        )
    ) {
        return FullMessageTranslation(
            text,
            text,
            text,
            input,
            target,
            source,
            mode = ImmersionMode.FULL_MESSAGES,
        )
    }
    val meaning =
        if (input != source && translator.isReady(input, source))
            resolveReverseMeaning(
                normalized.normalizedText,
                meaningLanguage = source,
                fromLanguage = input,
            )
        else text
    return FullMessageTranslation(
        text,
        practice,
        meaning,
        input,
        target,
        source,
        mode = ImmersionMode.FULL_MESSAGES,
    )
}

/**
 * Lazily translates a link preview title through [translator] strictly when the local model
 * direction is already ready (zero network downloads, zero error banners, and zero vocabulary
 * mutation). Returns `null` when unavailable or unchanged so the original title stays at rest.
 */
internal suspend fun ConversationTranslation.translateLinkTitleIfReady(title: String): String? {
    val clean = title.trim()
    if (clean.isEmpty() || closed) return null
    val cacheKey = "$mode|$source->$target|$clean"
    synchronized(lock) {
        if (closed) return null
        linkTitleCache[cacheKey]?.let {
            return it
        }
    }
    return try {
        val groups = classifyGroups(clean, forcedInput = null)
        currentCoroutineContext().ensureActive()
        if (groups.isEmpty()) return null
        val single = groups.singleOrNull()
        val fromLanguage =
            if (single != null && single.inputScript != InputScript.ROMANIZED) {
                single.language
            } else {
                source
            }
        if (fromLanguage == target) return null
        if (!translator.isReady(fromLanguage, target)) return null
        val translated =
            modelExecution
                .withLock {
                    withTimeout(10_000L) {
                        if (closed) return@withTimeout null
                        translateForDirection(
                            clean,
                            fromLanguage,
                            target,
                            single?.mixedDistinctScripts == true,
                        )
                    }
                }
                ?.trim()
                ?.takeIf { it.isNotEmpty() && it != clean } ?: return null
        synchronized(lock) {
            if (!closed) {
                if (linkTitleCache.size >= 128) {
                    linkTitleCache.remove(linkTitleCache.keys.first())
                }
                linkTitleCache[cacheKey] = translated
            }
        }
        translated
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
