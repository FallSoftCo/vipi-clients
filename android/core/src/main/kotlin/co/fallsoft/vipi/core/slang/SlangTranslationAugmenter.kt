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

    // Short-phrase VSL1 Sec 1 / Sec 2 source-language hint (100% parity with iOS).

    private val COMMON_ENGLISH_WORDS: Set<String> =
        setOf(
            "a",
            "about",
            "abs",
            "ace",
            "after",
            "all",
            "also",
            "am",
            "an",
            "and",
            "any",
            "app",
            "are",
            "as",
            "at",
            "back",
            "bad",
            "be",
            "because",
            "been",
            "before",
            "being",
            "bro",
            "but",
            "buy",
            "by",
            "bye",
            "call",
            "can",
            "cant",
            "cc",
            "check",
            "clock",
            "come",
            "coming",
            "config",
            "cool",
            "could",
            "day",
            "dew",
            "did",
            "didnt",
            "do",
            "does",
            "doing",
            "done",
            "dont",
            "down",
            "dsl",
            "dude",
            "even",
            "fine",
            "for",
            "from",
            "get",
            "give",
            "go",
            "going",
            "good",
            "got",
            "grave",
            "great",
            "had",
            "has",
            "have",
            "he",
            "hello",
            "help",
            "her",
            "here",
            "hey",
            "hi",
            "him",
            "his",
            "how",
            "i",
            "idk",
            "if",
            "im",
            "in",
            "install",
            "into",
            "is",
            "issue",
            "it",
            "its",
            "just",
            "know",
            "lap",
            "let",
            "lets",
            "like",
            "lol",
            "lmao",
            "made",
            "make",
            "man",
            "map",
            "me",
            "merge",
            "message",
            "moment",
            "more",
            "morning",
            "most",
            "msg",
            "much",
            "my",
            "nap",
            "need",
            "new",
            "nice",
            "night",
            "no",
            "not",
            "now",
            "of",
            "off",
            "ok",
            "okay",
            "old",
            "omg",
            "on",
            "one",
            "only",
            "open",
            "or",
            "other",
            "our",
            "out",
            "over",
            "pat",
            "pb",
            "please",
            "power",
            "pr",
            "problem",
            "protocol",
            "put",
            "quick",
            "real",
            "really",
            "rep",
            "right",
            "saw",
            "say",
            "see",
            "self",
            "send",
            "sent",
            "server",
            "she",
            "should",
            "so",
            "some",
            "sorry",
            "still",
            "super",
            "sure",
            "sync",
            "take",
            "tap",
            "tbh",
            "tell",
            "text",
            "than",
            "thank",
            "thanks",
            "that",
            "the",
            "their",
            "them",
            "then",
            "there",
            "they",
            "theyre",
            "think",
            "this",
            "time",
            "to",
            "today",
            "told",
            "tomorrow",
            "tonight",
            "too",
            "took",
            "top",
            "toy",
            "two",
            "up",
            "update",
            "us",
            "use",
            "very",
            "want",
            "was",
            "way",
            "we",
            "well",
            "were",
            "what",
            "when",
            "where",
            "who",
            "why",
            "will",
            "with",
            "wont",
            "working",
            "worries",
            "worry",
            "would",
            "wtf",
            "yeah",
            "yep",
            "yes",
            "you",
            "your",
            "youre",
        )

    private val STRONG_ENGLISH_MARKERS: Set<String> =
        setOf(
            "about",
            "after",
            "already",
            "always",
            "and",
            "are",
            "because",
            "been",
            "before",
            "being",
            "call",
            "cannot",
            "cant",
            "check",
            "clock",
            "coming",
            "config",
            "could",
            "did",
            "didnt",
            "does",
            "doing",
            "done",
            "dont",
            "down",
            "from",
            "getting",
            "going",
            "good",
            "great",
            "had",
            "has",
            "have",
            "hello",
            "help",
            "here",
            "his",
            "how",
            "im",
            "install",
            "into",
            "is",
            "issue",
            "its",
            "just",
            "know",
            "lets",
            "like",
            "made",
            "make",
            "message",
            "more",
            "morning",
            "most",
            "much",
            "my",
            "need",
            "never",
            "night",
            "not",
            "now",
            "off",
            "only",
            "other",
            "our",
            "out",
            "over",
            "please",
            "problem",
            "protocol",
            "really",
            "right",
            "see",
            "send",
            "sent",
            "server",
            "she",
            "should",
            "some",
            "sorry",
            "still",
            "sync",
            "take",
            "text",
            "than",
            "thank",
            "thanks",
            "that",
            "the",
            "their",
            "them",
            "then",
            "there",
            "they",
            "theyre",
            "think",
            "this",
            "time",
            "today",
            "tomorrow",
            "tonight",
            "too",
            "update",
            "very",
            "want",
            "was",
            "way",
            "were",
            "what",
            "when",
            "where",
            "who",
            "why",
            "will",
            "with",
            "wont",
            "working",
            "worries",
            "worry",
            "would",
            "you",
            "your",
            "youre",
        )

    private fun normalizedWordTokens(text: String): List<String> {
        val tokens = ArrayList<String>()
        val current = StringBuilder()
        val lower = SlangNormalizer.localeLower(SlangNormalizer.unifyQuotes(text), "en")
        var i = 0
        while (i < lower.length) {
            val cp = lower.codePointAt(i)
            val count = Character.charCount(cp)
            if (Character.isAlphabetic(cp) || cp == '\''.code) {
                if (cp != '\''.code) current.appendCodePoint(cp)
            } else if (current.isNotEmpty()) {
                tokens.add(current.toString())
                current.setLength(0)
            }
            i += count
        }
        if (current.isNotEmpty()) {
            tokens.add(current.toString())
        }
        return tokens
    }

    private fun isCommonEnglishWord(token: String): Boolean {
        val cleaned = token.replace("'", "")
        if (cleaned.isEmpty()) return false
        return SlangNormalizer.elongationCandidates(cleaned).any { it in COMMON_ENGLISH_WORDS }
    }

    private fun orderedNonEnglishCandidateLanguages(
        known: String,
        target: String,
        installedLanguages: Collection<String>,
    ): List<String> {
        val candidates = ArrayList<String>()
        val seen = HashSet<String>()
        seen.add("en")
        if (target.isNotEmpty() && seen.add(target)) candidates.add(target)
        if (known.isNotEmpty() && seen.add(known)) candidates.add(known)
        for (raw in installedLanguages.map(::canonicalSlangLanguage).sorted()) {
            if (raw.isNotEmpty() && seen.add(raw)) {
                candidates.add(raw)
            }
        }
        return candidates
    }

    private fun hasNonAsciiLetter(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp > 0x7F && Character.isLetter(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun resolveSec1LanguageHint(
        trimmed: String,
        known: String,
        target: String,
        englishContext: Boolean,
        candidateLangs: List<String>,
        enPack: Vsl1PackReader?,
        packProvider: (String) -> Vsl1PackReader?,
    ): String? {
        if (enPack?.lookupWholeUtterance(trimmed, section = 1, langOverride = "en") != null) {
            return null
        }
        if (
            target.isNotEmpty() &&
                target != "en" &&
                packProvider(target)?.lookupEnglishToLocal(trimmed) != null
        ) {
            return null
        }
        val env = SlangNormalizer.normalizeForLookup(trimmed, "en")
        val coreTokens = normalizedWordTokens(env.coreNorm)
        if (englishContext && coreTokens.isNotEmpty() && coreTokens.all(::isCommonEnglishWord)) {
            return null
        }
        val nonAscii = hasNonAsciiLetter(trimmed)
        for (candidate in candidateLangs) {
            val isThirdLanguage = candidate != target && candidate != known
            if (isThirdLanguage && coreTokens.size < 2 && !nonAscii) continue
            val pack = packProvider(candidate) ?: continue
            if (englishContext && pack.lookupEnglishToLocal(trimmed) != null) continue
            val (rec, hitEnv) =
                pack.lookupWholeUtterance(trimmed, section = 1, langOverride = candidate)
                    ?: continue
            if (isThirdLanguage && !hasDirectBypassIntoTarget(rec, hitEnv, target, packProvider)) {
                continue
            }
            return candidate
        }
        return null
    }

    private fun hasDirectBypassIntoTarget(
        srcRec: Vsl1Record,
        env: NormalizedEnvelope,
        target: String,
        packProvider: (String) -> Vsl1PackReader?,
    ): Boolean {
        if (srcRec.primary.isEmpty()) return false
        if (target == "en") return primaryDisplayVariant(srcRec.primary).isNotEmpty()
        if (target.isEmpty()) return false
        val dstPack = packProvider(target) ?: return false
        val yRec =
            lookupEnglishVariantsToLocal(
                dstPack = dstPack,
                englishPrimary = srcRec.primary,
                polarityOverride = env.polarity,
            ) ?: return false
        return primaryDisplayVariant(yRec.primary).isNotEmpty()
    }

    private fun resolveSec2LanguageHint(
        trimmed: String,
        known: String,
        target: String,
        predicted: String?,
        predictedConfidence: Double,
        englishContext: Boolean,
        enPack: Vsl1PackReader?,
        packProvider: (String) -> Vsl1PackReader?,
    ): String? {
        if (target.isEmpty() || target == "en" || target == known) return null
        if (predicted == "en" && predictedConfidence >= 0.85) return null
        val targetPack = packProvider(target) ?: return null
        val allTokens = normalizedWordTokens(trimmed)
        if (allTokens.isEmpty() || allTokens.size > 12) return null
        if (
            englishContext &&
                enPack != null &&
                enPack.applyShorthandRewrites(trimmed, langOverride = "en").second.isNotEmpty()
        ) {
            return null
        }
        val (rewritten, matched) = targetPack.applyShorthandRewrites(trimmed, langOverride = target)
        if (matched.isEmpty() || rewritten == trimmed) return null
        if (matched.none { !isCommonEnglishWord(it.key) }) return null
        if (englishContext) {
            val matchedKeys = matched.flatMapTo(HashSet()) { normalizedWordTokens(it.key) }
            val remainingTokens = allTokens.filter { it !in matchedKeys }
            if (remainingTokens.any { it in STRONG_ENGLISH_MARKERS }) return null
        }
        return target
    }

    /**
     * Resolves a deterministic `VSL1` Sec 1 / Sec 2 source-language hint when on-device LID
     * misclassifies short foreign slang or shorthand (e.g. `"no mames"`, `"ntp, nos vemos manana"`)
     * as `"en"` or returns low-confidence / undetermined.
     */
    fun resolveSourceLanguageHint(
        text: String,
        knownLang: String,
        targetLang: String,
        predictedLang: String?,
        predictedConfidence: Double = 0.0,
        installedLanguages: Collection<String> = emptyList(),
        packProvider: (String) -> Vsl1PackReader?,
    ): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.toByteArray(Charsets.UTF_8).size > 256) return null

        val known = canonicalSlangLanguage(knownLang)
        val target = canonicalSlangLanguage(targetLang)
        val predicted = predictedLang?.let(::canonicalSlangLanguage)?.takeIf { it.isNotEmpty() }
        if (predicted != null && target.isNotEmpty() && predicted == target) return null

        val shouldProbe =
            predicted == null ||
                predicted == "en" ||
                predicted == known ||
                predictedConfidence < 0.85
        if (!shouldProbe) return null

        val candidateLangs =
            orderedNonEnglishCandidateLanguages(
                known = known,
                target = target,
                installedLanguages = installedLanguages,
            )
        if (candidateLangs.isEmpty()) return null

        val enPack = packProvider("en")
        val englishContext = predicted == "en" || known == "en"
        resolveSec1LanguageHint(
                trimmed = trimmed,
                known = known,
                target = target,
                englishContext = englishContext,
                candidateLangs = candidateLangs,
                enPack = enPack,
                packProvider = packProvider,
            )
            ?.let {
                return it
            }
        return resolveSec2LanguageHint(
            trimmed = trimmed,
            known = known,
            target = target,
            predicted = predicted,
            predictedConfidence = predictedConfidence,
            englishContext = englishContext,
            enPack = enPack,
            packProvider = packProvider,
        )
    }
}
