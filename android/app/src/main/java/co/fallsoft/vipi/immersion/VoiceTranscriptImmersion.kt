package co.fallsoft.vipi.immersion

import android.content.Context
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.media.VoiceTranscriptCatalog
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import co.fallsoft.vipi.readings.FullMessageReadings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class VoiceTranscriptTranslationStatus {
    READY,
    SAME_LANGUAGE,
    MODEL_NOT_DOWNLOADED,
    FAILED,
}

internal data class VoiceTranscriptTranslationResult(
    val sourceLanguage: String,
    val targetLanguage: String,
    val translatedText: String?,
    val readingText: String?,
    val status: VoiceTranscriptTranslationStatus,
) {
    val isReady: Boolean
        get() = status == VoiceTranscriptTranslationStatus.READY && !translatedText.isNullOrBlank()
}

/**
 * Strictly on-device offline translation & phonetic reading helper for voice note transcripts.
 *
 * Always checks [LanguageTranslation.isReady] before translating so captioning or tapping Translate
 * on a voice note NEVER triggers a hidden network model download.
 */
internal object VoiceTranscriptImmersion {
    /**
     * Picks the complementary translation target for a voice transcript:
     * - Foreign voice note spoken in [practiceLanguage] -> translate to [nativeLanguage] (meaning).
     * - Native voice note spoken in [nativeLanguage] -> translate to [practiceLanguage]
     *   (immersion).
     * - Any other spoken language -> translate to [nativeLanguage].
     */
    fun targetLanguageFor(
        spokenLanguage: String,
        practiceLanguage: String,
        nativeLanguage: String,
    ): String {
        val spoken = VoiceTranscriptCatalog.canonicalBaseCode(spokenLanguage)
        val practice = VoiceTranscriptCatalog.canonicalBaseCode(practiceLanguage)
        val native = VoiceTranscriptCatalog.canonicalBaseCode(nativeLanguage)
        return when {
            spoken == practice && native.isNotBlank() -> native
            spoken == native && practice.isNotBlank() -> practice
            native.isNotBlank() -> native
            else -> practice
        }
    }

    suspend fun translateOffline(
        context: Context,
        text: String,
        spokenLanguage: String,
        practiceLanguage: String,
        nativeLanguage: String,
        translator: LanguageTranslation?,
    ): VoiceTranscriptTranslationResult =
        translateOfflineInternal(
            text = text,
            spokenLanguage = spokenLanguage,
            practiceLanguage = practiceLanguage,
            nativeLanguage = nativeLanguage,
            translator = translator,
            readingProvider = { sample, code ->
                FullMessageReadings.read(context.applicationContext, sample, code)
            },
        )

    internal suspend fun translateOfflineInternal(
        text: String,
        spokenLanguage: String,
        practiceLanguage: String,
        nativeLanguage: String,
        translator: LanguageTranslation?,
        readingProvider: suspend (String, String) -> FullMessageReading,
    ): VoiceTranscriptTranslationResult {
        val trimmed = text.trim()
        val src = VoiceTranscriptCatalog.canonicalBaseCode(spokenLanguage)
        val dst = targetLanguageFor(src, practiceLanguage, nativeLanguage)
        if (trimmed.isEmpty() || src.isBlank() || dst.isBlank() || src == dst) {
            return VoiceTranscriptTranslationResult(
                sourceLanguage = src,
                targetLanguage = dst,
                translatedText = null,
                readingText = null,
                status = VoiceTranscriptTranslationStatus.SAME_LANGUAGE,
            )
        }
        if (translator == null || src !in translationCodes || dst !in translationCodes) {
            return VoiceTranscriptTranslationResult(
                sourceLanguage = src,
                targetLanguage = dst,
                translatedText = null,
                readingText = null,
                status = VoiceTranscriptTranslationStatus.MODEL_NOT_DOWNLOADED,
            )
        }
        return withContext(Dispatchers.Default) {
            val ready =
                try {
                    translator.isReady(src, dst)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    false
                }
            if (!ready) {
                return@withContext VoiceTranscriptTranslationResult(
                    sourceLanguage = src,
                    targetLanguage = dst,
                    translatedText = null,
                    readingText = null,
                    status = VoiceTranscriptTranslationStatus.MODEL_NOT_DOWNLOADED,
                )
            }
            val translated =
                try {
                    translator.translate(trimmed, src, dst).trim()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
            if (translated.isNullOrBlank()) {
                return@withContext VoiceTranscriptTranslationResult(
                    sourceLanguage = src,
                    targetLanguage = dst,
                    translatedText = null,
                    readingText = null,
                    status = VoiceTranscriptTranslationStatus.FAILED,
                )
            }
            val reading = suspendRunCatching {
                readingProvider(translated, dst)
            }
                .getOrNull()
                ?.takeIf {
                    it.status == FullMessageReadingStatus.AVAILABLE &&
                        !it.text.isNullOrBlank() &&
                        it.text != translated
                }
                ?.text
            VoiceTranscriptTranslationResult(
                sourceLanguage = src,
                targetLanguage = dst,
                translatedText = translated,
                readingText = reading,
                status = VoiceTranscriptTranslationStatus.READY,
            )
        }
    }
}
