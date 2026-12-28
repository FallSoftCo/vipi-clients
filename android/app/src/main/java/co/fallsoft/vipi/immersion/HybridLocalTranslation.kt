package co.fallsoft.vipi.immersion

import android.content.Context
import co.fallsoft.vipi.core.slang.SlangAugmentResult
import co.fallsoft.vipi.core.slang.SlangTranslationAugmenter
import co.fallsoft.vipi.core.slang.Vsl1PackReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Three-tier strictly offline on-device translator:
 * - **Tier 0 (`0 MB` extra app storage):** ML Kit GenAI Prompt API (system AICore / Gemini Nano)
 *   when already `FeatureStatus.AVAILABLE` for a verified high-resource pair, supporting both
 *   full-message and contextual single-word translation.
 * - **Tier 1 (Play Asset Delivery on-demand packs, 56 languages):** Mozilla Firefox Translations
 *   v3.0 (`Bergamot`, MPL-2.0) via [BergamotTranslationEngine], supporting direct `en↔xx`, two-hop
 *   `xx→en→yy` pivot, and cross-engine hybrid pivot (`ML Kit ↔ Bergamot`).
 * - **Tier 2 (universal offline floor):** ML Kit Translate (`17.0.3`, [LocalTranslation]) for the 8
 *   ML Kit-only languages (`sw, cy, eo, ga, ht, ka, mk, mt`), 32-bit devices, existing
 *   pre-installed ML Kit packs, sideloaded non-Play builds, and runtime fallback.
 *
 * No server fallback; translation calls never trigger an implicit download.
 */
class HybridLocalTranslation
internal constructor(
    private val fallback: LanguageTranslation = LocalTranslation(),
    private val genAi: GenAiTranslator? = GenAiTranslationEngine.createDefault(),
    private val bergamot: BergamotTranslationEngine? = BergamotEnginePool.defaultOrNull(),
    private val mlKitSupportedCodesProvider: () -> Set<String> = { mlKitTranslationCodes },
    private val slangPackProvider: ((String) -> Vsl1PackReader?)? =
        SlangPackStore.defaultProviderOrNull(),
) : LanguageTranslation {
    constructor() :
        this(
            fallback = LocalTranslation(),
            genAi = GenAiTranslationEngine.createDefault(),
            bergamot = BergamotEnginePool.defaultOrNull(),
            slangPackProvider = SlangPackStore.defaultProviderOrNull(),
        )

    constructor(
        context: Context
    ) : this(
        fallback = LocalTranslation(),
        genAi = GenAiTranslationEngine.createDefault(),
        bergamot = BergamotEnginePool.defaultOrNull(context.applicationContext),
        slangPackProvider = SlangPackStore.defaultProviderOrNull(context.applicationContext),
    )

    override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) {
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        if (src == dst) return
        SlangPackStore.prefetchForPairInBackground(src, dst, cellularAllowed)
        val activeBergamot = bergamot?.takeIf { it.isSupported }
        if (activeBergamot == null) {
            fallback.prepare(src, dst, cellularAllowed)
            return
        }
        val mlKitCodes = mlKitSupportedCodesProvider()
        val needed = listOf(src, dst).filter { it != "en" }.distinct()
        for (code in needed) {
            if (code in BergamotCatalog.SUPPORTED_CODES) {
                if (withContext(Dispatchers.IO) { activeBergamot.isLanguageInstalled(code) }) {
                    continue
                }
                try {
                    activeBergamot.downloadLanguage(code, cellularAllowed)
                    continue
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: BergamotPackException) {
                    if (
                        error.kind == BergamotPackFailureKind.DISTRIBUTION_UNAVAILABLE &&
                            code in mlKitCodes
                    ) {
                        fallback.prepare("en", code, cellularAllowed)
                        continue
                    }
                    throw error
                }
            }
            if (code in mlKitCodes) {
                fallback.prepare("en", code, cellularAllowed)
            } else {
                error("No offline translation engine available for language '$code'")
            }
        }
    }

    override suspend fun isReady(source: String, target: String): Boolean {
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        if (src == dst) return true
        val activeBergamot = bergamot?.takeIf { it.isSupported }
        if (activeBergamot == null) {
            return fallback.isReady(src, dst)
        }
        return planOfflineRoute(src, dst, activeBergamot) != null
    }

    override suspend fun translate(text: String, source: String, target: String): String {
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        require(src != dst)
        require(text.length <= 65_536)
        if (!MessageSegmentation.containsAnyLetter(text)) return text
        val effectiveText =
            if (slangPackProvider != null) {
                when (
                    val result =
                        SlangTranslationAugmenter.augment(text, src, dst, slangPackProvider)
                ) {
                    is SlangAugmentResult.DirectBypass -> return result.translated
                    is SlangAugmentResult.CanonicalizedForNmt -> result.rewritten
                    SlangAugmentResult.Passthrough -> text
                }
            } else {
                text
            }
        genAi?.translateOrNull(effectiveText, src, dst)?.let {
            return it
        }
        val activeBergamot = bergamot?.takeIf { it.isSupported }
        if (activeBergamot == null) {
            check(fallback.isReady(src, dst)) {
                "Local translation fallback model is not prepared; no download fallback"
            }
            return fallback.translate(effectiveText, src, dst)
        }
        val plan =
            planOfflineRoute(src, dst, activeBergamot)
                ?: error("Local translation model is not prepared; no download fallback")
        return executePlan(effectiveText, plan, activeBergamot)
    }

    override suspend fun translateWordInContext(
        word: String,
        sentence: String,
        source: String,
        target: String,
    ): String {
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        require(src != dst)
        require(word.length <= 65_536)
        if (!MessageSegmentation.containsAnyLetter(word)) return word
        genAi?.translateWordInContextOrNull(word, sentence, src, dst)?.let {
            return it
        }
        val activeBergamot = bergamot?.takeIf { it.isSupported }
        if (activeBergamot == null) {
            check(fallback.isReady(src, dst)) {
                "Local translation fallback model is not prepared; no download fallback"
            }
            return fallback.translateWordInContext(word, sentence, src, dst)
        }
        val plan =
            planOfflineRoute(src, dst, activeBergamot)
                ?: error("Local translation model is not prepared; no download fallback")
        if (plan.hops.size == 1 && plan.hops[0].engine == BergamotRouteEngine.ML_KIT) {
            return fallback.translateWordInContext(word, sentence, src, dst)
        }
        return executePlan(word, plan, activeBergamot)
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

    private suspend fun planOfflineRoute(
        src: String,
        dst: String,
        activeBergamot: BergamotTranslationEngine,
    ): BergamotRoutePlan? {
        val needed = setOf(src, dst) - "en"
        val bergamotInstalled =
            withContext(Dispatchers.IO) { activeBergamot.installedLanguages(needed) }
        val remaining = needed - bergamotInstalled
        val mlKitCodes = mlKitSupportedCodesProvider()
        val mlKitInstalled =
            if (remaining.isEmpty()) emptySet()
            else remaining.filter { it in mlKitCodes && fallback.isReady("en", it) }.toSet()
        return BergamotCatalog.planRoute(
            source = src,
            target = dst,
            bergamotInstalled = bergamotInstalled,
            mlKitInstalled = mlKitInstalled,
            bergamotSupported = true,
            mlKitSupportedCodes = mlKitCodes,
        )
    }

    private suspend fun executePlan(
        text: String,
        plan: BergamotRoutePlan,
        activeBergamot: BergamotTranslationEngine,
    ): String {
        var current = text
        for (hop in plan.hops) {
            current =
                when (hop.engine) {
                    BergamotRouteEngine.ML_KIT ->
                        fallback.translate(current, hop.source, hop.target)
                    BergamotRouteEngine.BERGAMOT ->
                        try {
                            activeBergamot.translateLeg(current, hop.source, hop.target)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            if (fallback.isReady(hop.source, hop.target)) {
                                fallback.translate(current, hop.source, hop.target)
                            } else {
                                throw error
                            }
                        }
                }
        }
        return current
    }
}
