package co.fallsoft.vipi.immersion

import android.content.Context
import android.content.res.AssetManager

/**
 * Unified local offline Romanized (`-Latn`) normalizer combining:
 * - [IndicXlitNormalizer] (MIT AI4Bharat IndicXlit INT8 ONNX + frequency lexicon) for Tier 1 Indic
 * - [SlavicGreekNormalizer] (pure beam-WFST + MIT FrequencyWords lexicon) for Tier 1 Slavic/Greek
 * - Strict Pedagogical Abstention (`null`) for Tier 2/3/4 veto-only languages and OOV utterances.
 */
internal class RomanizedNormalizer(private val assets: AssetManager) {
    private val indic = IndicXlitNormalizer(assets)
    @Volatile private var slavicGreek: SlavicGreekNormalizer? = null
    private val lock = Any()

    private fun slavicGreekNormalizer(): SlavicGreekNormalizer? {
        slavicGreek?.let {
            return it
        }
        return synchronized(lock) {
            slavicGreek
                ?: runCatching {
                    val loans = indic.attestedLoanwords()
                    runCatching {
                        assets.open("scriptcore/slavic-greek-lexicon.tsv").use { stream ->
                            SlavicGreekNormalizer.loadFromPlain(stream, loans)
                        }
                    }
                        .getOrElse {
                            assets.open("scriptcore/slavic-greek-lexicon.tsv.gz").use { stream ->
                                SlavicGreekNormalizer.loadFromGzip(stream, loans)
                            }
                        }
                }
                    .getOrNull()
                    ?.also { slavicGreek = it }
        }
    }

    fun normalize(text: String, assessment: RomanizedAssessment): NormalizationResult? =
        when (assessment.tier) {
            RomanizedTier.VETO_ONLY -> null
            RomanizedTier.TIER1_INDIC ->
                runCatching { indic.normalizeSentence(text, assessment.language) }.getOrNull()
            RomanizedTier.TIER1_SLAVIC,
            RomanizedTier.TIER1_GREEK -> runCatching {
                    slavicGreekNormalizer()?.normalizeSentence(text, assessment.language)
                }
                    .getOrNull()
        }

    fun isPolysemous(language: String, nativeForm: String): Boolean = runCatching {
        indic.isPolysemous(language, nativeForm)
    }
        .getOrDefault(false)

    companion object {
        @Volatile private var instance: RomanizedNormalizer? = null

        fun shared(context: Context): RomanizedNormalizer =
            instance
                ?: synchronized(this) {
                    instance
                        ?: RomanizedNormalizer(context.applicationContext.assets).also {
                            instance = it
                        }
                }
    }
}
