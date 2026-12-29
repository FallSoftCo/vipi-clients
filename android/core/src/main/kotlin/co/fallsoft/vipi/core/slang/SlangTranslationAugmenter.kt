package co.fallsoft.vipi.core.slang

import java.util.Locale

/** Result of consulting installed local `VSL1` packs before invoking on-device NMT. */
sealed interface SlangAugmentResult {
    data class DirectBypass(val translated: String, val gloss: String? = null) : SlangAugmentResult

    data class CanonicalizedForNmt(val rewritten: String) : SlangAugmentResult

    data object Passthrough : SlangAugmentResult
}

/**
 * Pure JVM multi-language slang/idiom augmentation pipeline. Never triggers network I/O; consults
 * only packs returned by `packProvider`.
 */
object SlangTranslationAugmenter {
    fun canonicalSlangLanguage(tag: String): String {
        val cleaned = tag.trim().replace('_', '-').lowercase(Locale.ROOT)
        val base = cleaned.substringBefore('-')
        return when (base) {
            "no",
            "nn" -> "nb"
            "fil" -> "tl"
            "iw" -> "he"
            "in" -> "id"
            "cmn" -> "zh"
            else -> base
        }
    }

    fun augment(
        text: String,
        sourceLang: String,
        targetLang: String,
        packProvider: (String) -> Vsl1PackReader?,
    ): SlangAugmentResult =
        augment(
            text = text,
            sourceLang = sourceLang,
            targetLang = targetLang,
            pairPackProvider = null,
            packProvider = packProvider,
        )

    fun augment(
        text: String,
        sourceLang: String,
        targetLang: String,
        pairPackProvider: ((String, String) -> Vsl2PairPackReader?)?,
        packProvider: (String) -> Vsl1PackReader?,
    ): SlangAugmentResult {
        val src = canonicalSlangLanguage(sourceLang)
        val dst = canonicalSlangLanguage(targetLang)
        if (src.isEmpty() || dst.isEmpty() || src == dst || text.isBlank()) {
            return SlangAugmentResult.Passthrough
        }
        if (pairPackProvider != null) {
            val (langA, langB) = if (src < dst) src to dst else dst to src
            val pairPack = pairPackProvider(langA, langB)
            pairPack?.lookupDirect(text, sourceLang = src, targetLang = dst)?.let { (rec, env) ->
                val displayTarget = primaryDisplayVariant(rec.target)
                if (displayTarget.isNotEmpty()) {
                    val out = SlangNormalizer.reattachEnvelope(env, displayTarget, targetLang = dst)
                    return SlangAugmentResult.DirectBypass(out, rec.gloss.ifEmpty { null })
                }
            }
        }
        return when {
            dst == "en" -> augmentToEnglish(text, src, packProvider)
            src == "en" -> augmentFromEnglish(text, dst, packProvider)
            else -> augmentCrossLanguage(text, src, dst, packProvider)
        }
    }

    private fun augmentToEnglish(
        text: String,
        src: String,
        packProvider: (String) -> Vsl1PackReader?,
    ): SlangAugmentResult {
        val srcPack = packProvider(src) ?: return SlangAugmentResult.Passthrough
        srcPack.lookupWholeUtterance(text, section = 1, langOverride = src)?.let { (rec, env) ->
            val displayPrimary = primaryDisplayVariant(rec.primary)
            if (displayPrimary.isNotEmpty()) {
                val out = SlangNormalizer.reattachEnvelope(env, displayPrimary, targetLang = "en")
                return SlangAugmentResult.DirectBypass(out, rec.gloss.ifEmpty { null })
            }
        }
        val (rewritten, matched) = srcPack.applyShorthandRewrites(text, langOverride = src)
        return if (matched.isNotEmpty() && rewritten != text) {
            SlangAugmentResult.CanonicalizedForNmt(rewritten)
        } else {
            SlangAugmentResult.Passthrough
        }
    }

    private fun augmentFromEnglish(
        text: String,
        dst: String,
        packProvider: (String) -> Vsl1PackReader?,
    ): SlangAugmentResult {
        val dstPack = packProvider(dst)
        if (dstPack != null) {
            val enEnv = SlangNormalizer.normalizeForLookup(text, "en")
            dstPack.lookupWithStages(section = 3, env = enEnv)?.let { rec ->
                val displayPrimary = primaryDisplayVariant(rec.primary)
                if (displayPrimary.isNotEmpty()) {
                    val out =
                        SlangNormalizer.reattachEnvelope(enEnv, displayPrimary, targetLang = dst)
                    return SlangAugmentResult.DirectBypass(out, null)
                }
            }
        }
        val enPack = packProvider("en") ?: return SlangAugmentResult.Passthrough
        enPack.lookupWholeUtterance(text, section = 1, langOverride = "en")?.let { (rec, env) ->
            if (rec.canon.isNotEmpty()) {
                val out = SlangNormalizer.reattachEnvelope(env, rec.canon, targetLang = "en")
                return SlangAugmentResult.CanonicalizedForNmt(out)
            }
        }
        val (rewritten, matched) = enPack.applyShorthandRewrites(text, langOverride = "en")
        return if (matched.isNotEmpty() && rewritten != text) {
            SlangAugmentResult.CanonicalizedForNmt(rewritten)
        } else {
            SlangAugmentResult.Passthrough
        }
    }

    private fun augmentCrossLanguage(
        text: String,
        src: String,
        dst: String,
        packProvider: (String) -> Vsl1PackReader?,
    ): SlangAugmentResult {
        val srcPack = packProvider(src) ?: return SlangAugmentResult.Passthrough
        srcPack.lookupWholeUtterance(text, section = 1, langOverride = src)?.let { (srcRec, env) ->
            val dstPack = packProvider(dst)
            if (dstPack != null && srcRec.primary.isNotEmpty()) {
                lookupEnglishVariantsToLocal(
                        dstPack = dstPack,
                        englishPrimary = srcRec.primary,
                        polarityOverride = env.polarity,
                    )
                    ?.let { yRec ->
                        val displayPrimary = primaryDisplayVariant(yRec.primary)
                        if (displayPrimary.isNotEmpty()) {
                            val out =
                                SlangNormalizer.reattachEnvelope(
                                    env,
                                    displayPrimary,
                                    targetLang = dst,
                                )
                            return SlangAugmentResult.DirectBypass(
                                out,
                                srcRec.gloss.ifEmpty { null },
                            )
                        }
                    }
            }
            if (srcRec.canon.isNotEmpty()) {
                val out = SlangNormalizer.reattachEnvelope(env, srcRec.canon, targetLang = src)
                return SlangAugmentResult.CanonicalizedForNmt(out)
            }
        }
        val (rewritten, matched) = srcPack.applyShorthandRewrites(text, langOverride = src)
        return if (matched.isNotEmpty() && rewritten != text) {
            SlangAugmentResult.CanonicalizedForNmt(rewritten)
        } else {
            SlangAugmentResult.Passthrough
        }
    }

    private fun primaryDisplayVariant(raw: String): String =
        raw.split(" / ").map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: raw.trim()

    private fun lookupEnglishVariantsToLocal(
        dstPack: Vsl1PackReader,
        englishPrimary: String,
        polarityOverride: String?,
    ): Vsl1Record? {
        val variants =
            englishPrimary
                .split(" / ")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty {
                    listOf(englishPrimary)
                }
        for (variant in variants) {
            dstPack.lookupEnglishToLocal(variant, polarityOverride = polarityOverride)?.let {
                return it
            }
        }
        return null
    }
}
