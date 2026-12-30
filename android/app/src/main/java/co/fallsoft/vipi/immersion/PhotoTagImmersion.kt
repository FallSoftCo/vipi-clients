package co.fallsoft.vipi.immersion

import android.content.Context
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import co.fallsoft.vipi.readings.FullMessageReadings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * UI-ready photo tag resolved into target language, known-language meaning, and phonetic reading.
 */
internal data class ResolvedPhotoTag(
    val tag: PhotoVisionTag,
    val sourceLanguage: String,
    val targetText: String,
    val knownText: String,
    val readingText: String?,
    val targetTranslated: Boolean,
    val knownTranslated: Boolean,
    val speakLanguage: String = sourceLanguage,
) {
    val hasAlternateReading: Boolean
        get() = !readingText.isNullOrBlank() && readingText != targetText

    fun displayText(showReading: Boolean): String =
        if (showReading && hasAlternateReading) requireNotNull(readingText) else targetText
}

/**
 * Resolves raw on-device vision/OCR tags into the conversation's target & known languages plus
 * phonetic reading guides.
 *
 * Strictly checks [LanguageTranslation.isReady] before every translation call so viewing a photo
 * NEVER triggers a hidden translation model download.
 */
internal object PhotoTagImmersion {
    private val scriptToLanguageHint =
        mapOf(
            "Jpan" to "ja",
            "Kore" to "ko",
            "Hans" to "zh",
            "Hant" to "zh",
            "Deva" to "hi",
        )

    suspend fun resolve(
        context: Context,
        tags: List<PhotoVisionTag>,
        targetLanguage: String,
        knownLanguage: String,
        translator: LanguageTranslation?,
        languageDetector: MessageTranslationLanguage? = null,
        readingProvider: (String, String) -> FullMessageReading = { text, code ->
            FullMessageReadings.read(context.applicationContext, text, code)
        },
    ): List<ResolvedPhotoTag> =
        resolveInternal(
            tags = tags,
            targetLanguage = targetLanguage,
            knownLanguage = knownLanguage,
            translator = translator,
            languageDetector = languageDetector,
            createDefaultDetector = true,
            readingProvider = readingProvider,
        )

    internal suspend fun resolveInternal(
        tags: List<PhotoVisionTag>,
        targetLanguage: String,
        knownLanguage: String,
        translator: LanguageTranslation?,
        languageDetector: MessageTranslationLanguage? = null,
        createDefaultDetector: Boolean = false,
        readingProvider: (String, String) -> FullMessageReading,
    ): List<ResolvedPhotoTag> {
        if (tags.isEmpty()) return emptyList()
        return withContext(Dispatchers.Default) {
            val readiness = HashMap<Pair<String, String>, Boolean>()

            suspend fun canTranslate(src: String, dst: String): Boolean {
                if (translator == null || src == dst) return false
                if (src !in translationCodes || dst !in translationCodes) return false
                readiness[src to dst]?.let {
                    return it
                }
                val ready =
                    try {
                        translator.isReady(src, dst)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        false
                    }
                readiness[src to dst] = ready
                return ready
            }

            suspend fun safeTranslate(
                text: String,
                src: String,
                dst: String,
            ): Pair<String, Boolean> {
                if (src == dst) return text to true
                if (!canTranslate(src, dst)) return text to false
                val translated =
                    try {
                        translator?.translate(text, src, dst)?.trim()
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        null
                    }
                return if (!translated.isNullOrBlank()) translated to true else text to false
            }

            val ownDetector =
                if (
                    createDefaultDetector &&
                        languageDetector == null &&
                        tags.any { it.kind == PhotoVisionKind.TEXT }
                ) {
                    suspendRunCatching { NativeMessageTranslationLanguage() }.getOrNull()
                } else null
            val detector = languageDetector ?: ownDetector
            try {
                tags.map { tag ->
                    val sourceLang =
                        when (tag.kind) {
                            PhotoVisionKind.OBJECT -> "en"
                            PhotoVisionKind.TEXT ->
                                detectOcrLanguage(tag, targetLanguage, knownLanguage, detector)
                        }
                    val (targetText, targetTranslated) =
                        safeTranslate(tag.label, sourceLang, targetLanguage)
                    val (knownText, knownTranslated) =
                        safeTranslate(tag.label, sourceLang, knownLanguage)
                    val speakLanguage = if (targetTranslated) targetLanguage else sourceLang
                    val reading = suspendRunCatching {
                        readingProvider(targetText, speakLanguage)
                    }
                        .getOrNull()
                    val readingText =
                        if (
                            reading?.status == FullMessageReadingStatus.AVAILABLE &&
                                !reading.text.isNullOrBlank() &&
                                reading.text != targetText
                        ) {
                            reading.text
                        } else {
                            null
                        }
                    ResolvedPhotoTag(
                        tag = tag,
                        sourceLanguage = sourceLang,
                        targetText = targetText,
                        knownText = knownText,
                        readingText = readingText,
                        targetTranslated = targetTranslated,
                        knownTranslated = knownTranslated,
                        speakLanguage = speakLanguage,
                    )
                }
            } finally {
                suspendRunCatching { ownDetector?.close() }
            }
        }
    }

    private suspend fun detectOcrLanguage(
        tag: PhotoVisionTag,
        targetLanguage: String,
        knownLanguage: String,
        detector: MessageTranslationLanguage?,
    ): String {
        val detected =
            if (detector != null) {
                try {
                    withTimeoutOrNull(1_500) { detector.identify(tag.label) }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
            } else null
        if (detected != null && detected in translationCodes) return detected
        val scriptHint = tag.script?.let { scriptToLanguageHint[it] }
        if (scriptHint != null) {
            if (scriptHint == "hi" && targetLanguage in setOf("hi", "mr")) return targetLanguage
            if (scriptHint == "hi" && knownLanguage in setOf("hi", "mr")) return knownLanguage
            return scriptHint
        }
        return if (targetLanguage == "en" || knownLanguage == "en") "en" else knownLanguage
    }
}
