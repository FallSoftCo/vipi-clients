package co.fallsoft.vipi.immersion

import java.text.Normalizer
import java.util.Locale

/**
 * Pedagogical integrity gates for local Romanized (`-Latn`) translation and vocabulary learning:
 * - **Gate 4 (Post-NMT validation):** rejects blank output, un-translated Latin copy-through into
 *   non-Latin targets (including `sr`, `ml`, `ug`), or verbatim Romanized copy-through into Latin
 *   targets.
 * - **Gate 3 (Dual-Translation Context Attestation):** verifies an isolated word translation is
 *   contextually attested inside the full normalized sentence translation before introducing it
 *   into `IntroducedWords`, using word-boundary checks for spaced scripts so short words (e.g.
 *   `"in"`, `"car"`) cannot falsely match inside unrelated words (`"going"`, `"scared"`).
 */
object TranslationIntegrityGuard {
    private val NO_SPACE_SCRIPTS = setOf("zh", "ja", "th")
    private val WORD_TOKEN_REGEX = Regex("[\\p{L}\\p{M}]+")
    private val ARABIC_PROCLITICS =
        listOf(
            "وبال",
            "وكال",
            "ولل",
            "فبال",
            "فكال",
            "فلل",
            "وال",
            "فال",
            "بال",
            "كال",
            "لل",
            "ال",
            "و",
            "ف",
            "ب",
            "ل",
            "ك",
        )
    private val ARABIC_VERB_PREFIXES = listOf("سا", "ست", "سي", "سن", "ا", "ت", "ي", "ن")

    /**
     * Returns true when [practiceText] is a valid local translation of a Romanized utterance from
     * [inputLanguage] to [targetLanguage], rejecting silent copy-through or empty output.
     */
    fun isValidRomanizedTranslation(
        rawOriginal: String,
        normalizedNative: String,
        practiceText: String,
        inputLanguage: String,
        targetLanguage: String,
    ): Boolean {
        val trimmed = practiceText.trim()
        if (trimmed.isEmpty()) return false
        val targetCode = canonicalLanguageTag(targetLanguage)
        val inputCode = canonicalLanguageTag(inputLanguage)
        if (inputCode == targetCode) {
            // Native-script practice face of a Romanized utterance targeting the same language.
            return MessageSegmentation.containsLetters(trimmed, targetCode)
        }
        val targetScript = MessageSegmentation.primaryScript(targetCode)
        if (targetScript != ScriptFamily.LATIN) {
            // Non-Latin target must actually contain target-script letters (not raw Latin
            // copy-through). Covers sr (Cyrillic), ml (Malayalam), ug (Arabic), etc.
            return MessageSegmentation.containsLetters(trimmed, targetCode)
        }
        // Latin-script target (e.g. en, es, fr): must not simply echo the raw Romanized input
        // or return the normalized native script untranslated.
        if (MessageSegmentation.containsLetters(trimmed, inputCode)) return false
        val normRaw = canonicalAscii(rawOriginal)
        val normPractice = canonicalAscii(trimmed)
        if (normRaw.isNotEmpty() && normRaw == normPractice) return false
        val normNative = Normalizer.normalize(normalizedNative.trim(), Normalizer.Form.NFC)
        if (normNative == Normalizer.normalize(trimmed, Normalizer.Form.NFC)) return false
        return true
    }

    /**
     * Returns true when [fullSentenceTranslation] is a genuine non-echo translation of
     * [sourceSentence] suitable for enforcing Gate 3 context attestation. Blank outputs, missing
     * values (`null`), or verbatim source echoes return false so test stubs and untranslatable
     * sentences degrade cleanly without stalling progression.
     */
    fun shouldEnforceContextAttestation(
        sourceSentence: String,
        fullSentenceTranslation: String?,
    ): Boolean {
        val sentence = fullSentenceTranslation?.trim().orEmpty()
        val source = sourceSentence.trim()
        if (sentence.isEmpty() || source.isEmpty()) return false
        val normSource = Normalizer.normalize(source, Normalizer.Form.NFC)
        val normSentence = Normalizer.normalize(sentence, Normalizer.Form.NFC)
        return !normSource.equals(normSentence, ignoreCase = true)
    }

    /**
     * Gate 3: verifies that [isolatedWordTranslation] is genuinely attested in the full-sentence
     * translation [fullSentenceTranslation] so polysemous/context-shifted words (like Hindi `कल`
     * "yesterday"/"tomorrow") never teach a wrong standalone sense in `NEW_WORD` mode.
     */
    fun isContextuallyAttested(
        isolatedWordTranslation: String,
        fullSentenceTranslation: String,
        targetLanguage: String,
    ): Boolean {
        val word = isolatedWordTranslation.trim()
        val sentence = fullSentenceTranslation.trim()
        if (word.isEmpty() || sentence.isEmpty()) return false
        val targetCode = canonicalLanguageTag(targetLanguage)
        val locale = Locale.forLanguageTag(targetCode)
        val normWord = Normalizer.normalize(word, Normalizer.Form.NFC).lowercase(locale)
        val normSentence = Normalizer.normalize(sentence, Normalizer.Form.NFC).lowercase(locale)

        if (targetCode in NO_SPACE_SCRIPTS) {
            if (normSentence.contains(normWord)) return true
        } else if (containsAtWordBoundary(normSentence, normWord)) {
            return true
        }

        if (targetCode == "ar") {
            return isArabicContextuallyAttested(normWord, normSentence)
        }

        val wordTokens = extractContentTokens(normWord)
        val sentenceTokens = extractContentTokens(normSentence)
        if (wordTokens.isEmpty() || sentenceTokens.isEmpty()) return false

        val primary = wordTokens.maxByOrNull { it.length } ?: return false
        if (primary in sentenceTokens) return true

        // Korean nouns/stems attach short postpositional particles without whitespace (e.g. 커피 ->
        // 커피를); require left-aligned prefix matching with bounded particle delta.
        if (
            targetCode == "ko" &&
                primary.length >= 2 &&
                sentenceTokens.any { it.startsWith(primary) && it.length - primary.length <= 3 }
        ) {
            return true
        }

        // For inflected scripts (Latin/Cyrillic/Greek/Indic/Malayalam/etc.), accept a matching
        // content-word stem of at least 4 characters (never truncating a 4-char word down to 3
        // chars, e.g. "work" matches "working"/"works" but not "world").
        if (primary.length >= 4) {
            val stemLen = minOf(primary.length, maxOf(4, (primary.length * 3) / 4))
            val stem = primary.substring(0, stemLen)
            if (
                sentenceTokens.any {
                    it.startsWith(stem) && kotlin.math.abs(it.length - primary.length) <= 4
                }
            ) {
                return true
            }
        }
        return false
    }

    /**
     * Normalizes Arabic text for Gate 3 attestation by stripping harakat/tashkeel and tatweel,
     * folding alef hamza/madda/wasl variants (`أ/إ/آ/ٱ -> ا`), and folding alef maqsura (`ى -> ي`).
     */
    fun normalizeArabicForAttestation(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val code = ch.code
            if (
                code == 0x0640 ||
                    code in 0x0610..0x061A ||
                    code in 0x064B..0x065F ||
                    code == 0x0670 ||
                    code in 0x06D6..0x06ED
            ) {
                continue
            }
            sb.append(
                when (ch) {
                    '\u0623',
                    '\u0625',
                    '\u0622',
                    '\u0671' -> '\u0627'
                    '\u0649',
                    '\u06CC',
                    '\u06D2' -> '\u064A'
                    '\u06A9' -> '\u0643'
                    '\u06C0' -> '\u0629'
                    '\u06C1' -> '\u0647'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    private fun isArabicContextuallyAttested(normWord: String, normSentence: String): Boolean {
        val arWord = normalizeArabicForAttestation(normWord)
        val arSentence = normalizeArabicForAttestation(normSentence)
        if (arWord.isEmpty() || arSentence.isEmpty()) return false
        if (containsAtWordBoundary(arSentence, arWord)) return true

        val wordTokens = extractContentTokens(arWord)
        val sentenceTokens = extractContentTokens(arSentence)
        if (wordTokens.isEmpty() || sentenceTokens.isEmpty()) return false

        val primary = wordTokens.maxByOrNull { it.length } ?: return false
        if (primary in sentenceTokens) return true

        val wordNounStems = arabicProcliticStems(primary)
        val wordVerbStems = arabicVerbStems(primary)
        for (candidate in sentenceTokens) {
            val sentNounStems = arabicProcliticStems(candidate)
            for (ws in wordNounStems) {
                for (ss in sentNounStems) {
                    if (arabicStemsMatch(ws, ss)) return true
                }
            }
            val sentVerbStems = arabicVerbStems(candidate)
            for (ws in wordVerbStems) {
                for (ss in sentVerbStems) {
                    if (arabicStemsMatch(ws, ss)) return true
                }
            }
        }
        return false
    }

    private fun arabicProcliticStems(token: String): List<String> {
        val out = ArrayList<String>(3)
        out.add(token)
        for (prefix in ARABIC_PROCLITICS) {
            if (token.startsWith(prefix) && token.length - prefix.length >= 3) {
                out.add(token.substring(prefix.length))
            }
        }
        return out
    }

    private fun arabicVerbStems(token: String): List<String> {
        val out = ArrayList<String>(3)
        out.add(token)
        if (token.startsWith("ال")) return out
        for (prefix in ARABIC_VERB_PREFIXES) {
            if (token.startsWith(prefix) && token.length - prefix.length >= 3) {
                out.add(token.substring(prefix.length))
            }
        }
        return out
    }

    private fun arabicStemsMatch(a: String, b: String): Boolean {
        if (a == b) return true
        if (canonicalFinalTaa(a) == canonicalFinalTaa(b)) return true
        val shorter: String
        val longer: String
        if (a.length <= b.length) {
            shorter = a
            longer = b
        } else {
            shorter = b
            longer = a
        }
        if (longer.length - shorter.length > 3) return false
        if (shorter.length >= 3 && longer.startsWith(shorter)) return true
        if (shorter.endsWith('\u0629') || shorter.endsWith('\u0647')) {
            val withTaa = shorter.substring(0, shorter.length - 1) + '\u062A'
            if (withTaa.length >= 3 && longer.startsWith(withTaa)) return true
            val stripped = shorter.substring(0, shorter.length - 1)
            if (
                stripped.length >= 3 &&
                    longer.startsWith(stripped) &&
                    longer.length - stripped.length <= 3
            ) {
                return true
            }
        }
        return false
    }

    private fun canonicalFinalTaa(token: String): String =
        if (token.endsWith('\u0629') || token.endsWith('\u0647')) {
            token.substring(0, token.length - 1) + '\u0629'
        } else {
            token
        }

    private fun containsAtWordBoundary(haystack: String, needle: String): Boolean {
        var searchFrom = 0
        while (searchFrom <= haystack.length - needle.length) {
            val idx = haystack.indexOf(needle, searchFrom)
            if (idx < 0) return false
            val leftOk = idx == 0 || !isWordBoundaryBlocker(haystack.codePointBefore(idx))
            val end = idx + needle.length
            val rightOk =
                end == haystack.length || !isWordBoundaryBlocker(haystack.codePointAt(end))
            if (leftOk && rightOk) return true
            searchFrom = idx + 1
        }
        return false
    }

    private fun isWordBoundaryBlocker(codePoint: Int): Boolean {
        if (Character.isLetterOrDigit(codePoint)) return true
        val type = Character.getType(codePoint)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }

    private fun extractContentTokens(text: String): List<String> =
        WORD_TOKEN_REGEX.findAll(text).map { it.value }.filter { it.length >= 2 }.toList()

    private fun canonicalAscii(text: String): String =
        text.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ").trim()
}
