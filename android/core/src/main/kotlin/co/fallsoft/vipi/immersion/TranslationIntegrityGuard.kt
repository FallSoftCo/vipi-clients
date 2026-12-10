package co.fallsoft.vipi.immersion

import java.text.Normalizer
import java.util.Locale

/**
 * Pedagogical integrity gates for local Romanized (`-Latn`) translation and vocabulary learning:
 * - **Gate 4 (Post-NMT validation):** rejects blank output, un-translated Latin copy-through into
 *   non-Latin targets, or verbatim Romanized copy-through into Latin targets.
 * - **Gate 3 (Dual-Translation Context Attestation):** verifies an isolated word translation is
 *   contextually attested inside the full normalized sentence translation before introducing it
 *   into `IntroducedWords`.
 */
object TranslationIntegrityGuard {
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
            // copy-through).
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

        if (normSentence.contains(normWord)) return true

        // For inflected Latin/Cyrillic/Greek languages, accept matching content-word stem (>= 4
        // chars)
        val wordTokens = extractContentTokens(normWord)
        val sentenceTokens = extractContentTokens(normSentence)
        if (wordTokens.isEmpty() || sentenceTokens.isEmpty()) return false

        val primary = wordTokens.maxByOrNull { it.length } ?: return false
        if (primary in sentenceTokens) return true
        if (primary.length >= 4) {
            val stemLen = minOf(primary.length - 1, maxOf(4, (primary.length * 3) / 4))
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

    private fun extractContentTokens(text: String): List<String> =
        Regex("\\p{L}+").findAll(text).map { it.value }.filter { it.length >= 2 }.toList()

    private fun canonicalAscii(text: String): String =
        text.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ").trim()
}
