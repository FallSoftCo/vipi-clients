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

    // Mixed multi-sentence message: verify forward directions first, keep pure-target
    // sentences verbatim on the practice face, and reverse-translate them on hold.
    for (group in groups) {
        if (group.language != target) ensureDirectionReady(group.language, target)
    }
    publish(key, MessageTranslationState(MessageTranslationPhase.TRANSLATING))
    val practiceBuilder = StringBuilder(text.length)
    val meaningBuilder = StringBuilder(text.length)
    var cursor = 0
    for (group in groups) {
        if (group.start > cursor) {
            val gap = text.substring(cursor, group.start)
            practiceBuilder.append(gap)
            meaningBuilder.append(gap)
        }
        val piece = text.substring(group.start, group.end)
        if (group.language == target) {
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
