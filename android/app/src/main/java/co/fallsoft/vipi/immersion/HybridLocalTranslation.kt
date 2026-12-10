package co.fallsoft.vipi.immersion

/**
 * Tier 0 + Tier 1 hybrid on-device translator:
 * - **Tier 0 (0 MB app storage):** ML Kit GenAI Prompt API (system AICore / Gemini Nano) when
 *   already `FeatureStatus.AVAILABLE`, supporting both full-message and contextual single-word
 *   translation.
 * - **Tier 1 (universal offline fallback):** ML Kit Translate (`17.0.3`, [LocalTranslation])
 *   whenever AICore is unavailable, circuit-broken, timed out, or returns output rejected by
 *   [GenAiTranslationPrompt] validation.
 *
 * Strictly preserves Vipi's offline contract: no server fallback, and translation calls NEVER
 * trigger an implicit download of either AICore or ML Kit language packs.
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

    override suspend fun isReady(source: String, target: String): Boolean {
        if (source == target) return true
        if (genAi?.isAvailableFor(source, target) == true) return true
        return fallback.isReady(source, target)
    }

    override suspend fun translate(text: String, source: String, target: String): String {
        require(source != target)
        require(text.length <= 65_536)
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
        if (genAiError != null) throw genAiError
        if (fallbackError != null) throw fallbackError
    }
}
