package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.core.slang.SlangAugmentResult
import co.fallsoft.vipi.core.slang.SlangTranslationAugmenter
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
        return resolveSingleGroupFullMessage(this, text, key, groups.first())
    }

    // Mixed multi-sentence message: normalize Tier 1 Romanized pieces locally, verify required
    // forward directions first (skipping pieces resolved via VSL1 DirectBypass), keep pure-target
    // sentences verbatim on the practice face, and abstain cleanly on Tier 2-4 / unattested
    // Romanized pieces.
    val normalizedByGroup = HashMap<Int, NormalizationResult?>()
    val slangBypassByGroup = HashMap<Int, String>()
    for ((idx, group) in groups.withIndex()) {
        val piece = text.substring(group.start, group.end)
        if (group.inputScript == InputScript.ROMANIZED) {
            val norm = group.romanizedAssessment?.let { romanizedNormalizer?.normalize(piece, it) }
            normalizedByGroup[idx] = norm
            if (norm != null && group.language != target) {
                ensureDirectionReady(group.language, target)
            }
        } else if (group.language != target) {
            val bypassed = resolveGroupDirectSlangBypass(this, piece, group.language)
            if (bypassed != null) slangBypassByGroup[idx] = bypassed
            else ensureDirectionReady(group.language, target)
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
                slangBypassByGroup[idx]
                    ?: translateForDirection(
                        piece,
                        group.language,
                        target,
                        group.mixedDistinctScripts,
                    )
            )
            meaningBuilder.append(
                if (group.language != source) {
                    resolveReverseMeaning(
                        piece,
                        meaningLanguage = source,
                        fromLanguage = group.language,
                    )
                } else {
                    piece
                }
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

private suspend fun resolveSingleGroupFullMessage(
    owner: ConversationTranslation,
    text: String,
    key: String,
    single: ClassifiedSegmentGroup,
): FullMessageTranslation {
    val input = single.language
    if (single.inputScript == InputScript.ROMANIZED) {
        return owner.resolveRomanizedFullMessage(text, key, single)
    }
    if (input == owner.target) {
        val meaning =
            owner.resolveReverseMeaning(
                text,
                meaningLanguage = owner.source,
                fromLanguage = owner.target,
            )
        currentCoroutineContext().ensureActive()
        return FullMessageTranslation(
            text,
            text,
            meaning,
            input,
            owner.target,
            owner.source,
            mode = ImmersionMode.FULL_MESSAGES,
        )
    }
    tryDirectSlangFullMessage(owner, text, input)?.let {
        return it
    }
    owner.ensureDirectionReady(input, owner.target)
    owner.publish(key, MessageTranslationState(MessageTranslationPhase.TRANSLATING))
    val practice =
        owner.translateForDirection(text, input, owner.target, single.mixedDistinctScripts)
    currentCoroutineContext().ensureActive()
    require(practice.isNotBlank()) { "Empty local translation" }
    val meaning =
        if (input != owner.source && owner.translator.isReady(input, owner.source))
            owner.resolveReverseMeaning(text, meaningLanguage = owner.source, fromLanguage = input)
        else text
    return FullMessageTranslation(
        text,
        practice,
        meaning,
        input,
        owner.target,
        owner.source,
        mode = ImmersionMode.FULL_MESSAGES,
    )
}

private fun resolveGroupDirectSlangBypass(
    owner: ConversationTranslation,
    piece: String,
    input: String,
): String? {
    val provider = owner.slangLookup?.packProvider ?: return null
    val aug =
        SlangTranslationAugmenter.augment(
            text = piece,
            sourceLang = input,
            targetLang = owner.target,
            packProvider = provider,
        )
    return (aug as? SlangAugmentResult.DirectBypass)?.translated?.trim()?.takeIf {
        it.isNotEmpty()
    }
}

private suspend fun tryDirectSlangFullMessage(
    owner: ConversationTranslation,
    text: String,
    input: String,
): FullMessageTranslation? {
    val provider = owner.slangLookup?.packProvider ?: return null
    val aug =
        SlangTranslationAugmenter.augment(
            text = text,
            sourceLang = input,
            targetLang = owner.target,
            packProvider = provider,
        )
    if (aug !is SlangAugmentResult.DirectBypass) return null
    val practice = aug.translated.trim()
    if (practice.isEmpty()) return null
    val meaning =
        if (input != owner.source) {
            owner.resolveReverseMeaning(
                targetText = text,
                meaningLanguage = owner.source,
                fromLanguage = input,
            )
        } else {
            text
        }
    return FullMessageTranslation(
        text,
        practice,
        meaning,
        input,
        owner.target,
        owner.source,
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
    return withContext(Dispatchers.Default) {
        try {
            val groups = classifyGroups(clean, forcedInput = null)
            currentCoroutineContext().ensureActive()
            if (groups.isEmpty()) return@withContext null
            val single = groups.singleOrNull()
            val fromLanguage =
                if (single != null && single.inputScript != InputScript.ROMANIZED) {
                    single.language
                } else {
                    source
                }
            if (fromLanguage == target) return@withContext null
            if (!translator.isReady(fromLanguage, target)) return@withContext null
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
                    ?.takeIf { it.isNotEmpty() && it != clean } ?: return@withContext null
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
}
