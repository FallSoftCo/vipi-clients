package co.fallsoft.vipi.immersion

/**
 * Tier 0 + Tier 1 hybrid on-device translator:
 * - **Tier 0 (0 MB extra app storage):** ML Kit GenAI Prompt API (system AICore / Gemini Nano) when
 *   already `FeatureStatus.AVAILABLE` for a verified high-resource pair, supporting both
 *   full-message and contextual single-word translation.
 * - **Tier 1 (guaranteed universal offline floor):** ML Kit Translate (`17.0.3`,
 *   [LocalTranslation]) for long (`>1200`-char) messages, background push deliveries
 *   (`BACKGROUND_USE_BLOCKED`), non-allowlisted languages, prompt-injection rejections, and any
 *   runtime fallback.
 *
 * Readiness tracks the installed ML Kit fallback pack (`source == target || fallback.isReady`) so
 * offline availability stays consistent with `LanguageDownloadsScreen` and never fails silently. No
 * server fallback; translation calls never trigger an implicit download.
 */
class HybridLocalTranslation
internal constructor(
    private val fallback: LanguageTranslation = LocalTranslation(),
    private val genAi: GenAiTranslator? = GenAiTranslationEngine.createDefault(),
) : LanguageTranslation {
    constructor() : this(LocalTranslation(), GenAiTranslationEngine.createDefault())

    override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) {
        fallback.prepare(source, target, cellularAllowed)
    }

    override suspend fun isReady(source: String, target: String): Boolean =
        source == target || fallback.isReady(source, target)

    override suspend fun translate(text: String, source: String, target: String): String {
        require(source != target)
        require(text.length <= 65_536)
        if (!MessageSegmentation.containsAnyLetter(text)) return text
        genAi?.translateOrNull(text, source, target)?.let {
            return it
        }
        check(fallback.isReady(source, target)) {
            "Local translation fallback model is not prepared; no download fallback"
        }
        return fallback.translate(text, source, target)
    }

    override suspend fun translateWordInContext(
        word: String,
        sentence: String,
        source: String,
        target: String,
    ): String {
        require(source != target)
        require(word.length <= 65_536)
        if (!MessageSegmentation.containsAnyLetter(word)) return word
        genAi?.translateWordInContextOrNull(word, sentence, source, target)?.let {
            return it
        }
        check(fallback.isReady(source, target)) {
            "Local translation fallback model is not prepared; no download fallback"
        }
        return fallback.translateWordInContext(word, sentence, source, target)
    }

    override fun close() {
        val genAiError = runCatching { genAi?.close() }.exceptionOrNull()
        val fallbackError = runCatching { fallback.close() }.exceptionOrNull()
        if (genAiError != null) {
            if (fallbackError != null) genAiError.addSuppressed(fallbackError)
            throw genAiError
        }
        if (fallbackError != null) throw fallbackError
    }
}
