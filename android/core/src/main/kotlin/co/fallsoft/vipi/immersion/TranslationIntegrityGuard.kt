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
    private val HEBREW_PROCLITICS =
        listOf(
            "וה",
            "וב",
            "ול",
            "וכ",
            "ומ",
            "וש",
            "שה",
            "שב",
            "של",
            "כש",
            "מה",
            "לה",
            "בה",
            "כה",
            "ה",
            "ו",
            "ב",
            "ל",
            "כ",
            "מ",
            "ש",
            "א",
            "ת",
            "י",
            "נ",
        )
    private val HEBREW_SUFFIXES =
        listOf(
            "יהמ",
            "יהנ",
            "יכמ",
            "יכנ",
            "ות",
            "ימ",
            "נו",
            "המ",
            "הנ",
            "כמ",
            "כנ",
            "י",
            "כ",
            "ו",
            "ה",
        )
    private val PERSIAN_PREFIXES = listOf("\u0646\u0645\u064A", "\u0645\u064A", "\u0628")
    private val SWAHILI_SUBJECT_PREFIXES =
        listOf(
            "ha",
            "si",
            "ni",
            "tu",
            "wa",
            "vi",
            "ki",
            "li",
            "zi",
            "ya",
            "pa",
            "ku",
            "u",
            "a",
            "m",
            "i",
        )
    private val SWAHILI_TENSE_MARKERS =
        listOf("na", "li", "ta", "me", "ka", "hu", "ki", "po", "ja", "si")
    private val SWAHILI_OBJECT_PREFIXES =
        listOf("ni", "ku", "mu", "tu", "wa", "ki", "vi", "li", "ya", "zi", "pa", "m", "i", "u")
    private val SWAHILI_NOUN_PREFIXES =
        listOf(
            "mw",
            "wa",
            "mi",
            "ch",
            "ki",
            "vy",
            "vi",
            "ny",
            "ji",
            "ma",
            "pa",
            "ku",
            "m",
            "n",
            "u",
        )
    private val SWAHILI_VERB_SUFFIXES = listOf("iwa", "ewa", "ia", "ea", "ni", "wa", "a")
    private val KOREAN_PARTICLES =
        listOf(
            "에서",
            "으로",
            "에게",
            "한테",
            "까지",
            "부터",
            "처럼",
            "보다",
            "은",
            "는",
            "이",
            "가",
            "을",
            "를",
            "에",
            "의",
            "로",
            "도",
            "만",
            "와",
            "과",
            "께",
        )
    private val DEFINITE_PREFIX_ARTICLES =
        mapOf(
            "es" to listOf("los ", "las ", "el ", "la "),
            "fr" to listOf("les ", "le ", "la ", "l'"),
            "de" to listOf("der ", "die ", "das ", "den ", "dem "),
            "it" to listOf("gli ", "il ", "lo ", "la ", "le ", "i ", "l'"),
            "pt" to listOf("os ", "as ", "o ", "a "),
            "nl" to listOf("de ", "het "),
            "el" to listOf("τον ", "την ", "του ", "της ", "το ", "η ", "ο "),
        )
    private val FUNCTION_WORDS =
        setOf(
            "a",
            "an",
            "the",
            "is",
            "are",
            "was",
            "were",
            "be",
            "been",
            "being",
            "am",
            "of",
            "to",
            "in",
            "on",
            "at",
            "for",
            "with",
            "by",
            "from",
            "as",
            "it",
            "this",
            "that",
            "these",
            "those",
            "i",
            "you",
            "he",
            "she",
            "we",
            "they",
            "me",
            "him",
            "her",
            "us",
            "them",
            "my",
            "your",
            "his",
            "its",
            "our",
            "their",
            "and",
            "or",
            "but",
            "if",
            "so",
            "not",
            "no",
            "do",
            "does",
            "did",
            "have",
            "has",
            "had",
            "can",
            "could",
            "will",
            "would",
            "should",
            "may",
            "might",
            "into",
            "about",
            "up",
            "out",
            "just",
            "el",
            "la",
            "los",
            "las",
            "un",
            "una",
            "de",
            "del",
            "en",
            "es",
            "y",
            "o",
            "que",
            "le",
            "les",
            "des",
            "du",
            "et",
            "est",
            "dans",
            "pour",
            "der",
            "die",
            "das",
            "ein",
            "eine",
            "und",
            "ist",
            "in",
            "zu",
            "von",
        )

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

        checkLanguageSpecificAttestation(normWord, normSentence, targetCode)?.let {
            return it
        }

        val wordTokens = extractContentTokens(normWord)
        val sentenceTokens = extractContentTokens(normSentence)
        if (wordTokens.isEmpty() || sentenceTokens.isEmpty()) return false

        val primary = wordTokens.maxByOrNull { it.codePointCount(0, it.length) } ?: return false
        if (primary in sentenceTokens) return true

        return matchesStemOrKorean(primary, normWord, sentenceTokens, targetCode)
    }

    private fun checkLanguageSpecificAttestation(
        normWord: String,
        normSentence: String,
        targetCode: String,
    ): Boolean? =
        when (targetCode) {
            "ar" -> isArabicContextuallyAttested(normWord, normSentence)
            "he" -> isHebrewContextuallyAttested(normWord, normSentence)
            "fa",
            "ur",
            "ug" -> isPersoArabicContextuallyAttested(normWord, normSentence, targetCode)
            "el" -> isGreekContextuallyAttested(normWord, normSentence)
            "sw" -> isSwahiliContextuallyAttested(normWord, normSentence)
            "ja" -> if (isJapaneseStemAttested(normWord, normSentence)) true else null
            "ko" -> {
                val sentenceTokens = extractContentTokens(normSentence)
                if (isKoreanNounOrVerbAttested(normWord.trim(), sentenceTokens)) true else null
            }
            else -> null
        }

    private fun matchesStemOrKorean(
        primary: String,
        normWord: String,
        sentenceTokens: List<String>,
        targetCode: String,
    ): Boolean {
        val primaryScalars = primary.codePointCount(0, primary.length)
        if (targetCode == "ko") {
            if (isKoreanNounOrVerbAttested(normWord.trim(), sentenceTokens)) return true
            if (
                primaryScalars >= 2 &&
                    sentenceTokens.any {
                        it.startsWith(primary) &&
                            it.codePointCount(0, it.length) - primaryScalars <= 3
                    }
            ) {
                return true
            }
        }
        if (primaryScalars < 4) return false
        val isNonLatin = MessageSegmentation.primaryScript(targetCode) != ScriptFamily.LATIN
        val minStem = if (isNonLatin && primaryScalars in 4..5) 3 else 4
        val stemLen = minOf(primaryScalars, maxOf(minStem, (primaryScalars * 3) / 4))
        val stemEnd = primary.offsetByCodePoints(0, stemLen)
        val stem = primary.substring(0, stemEnd)
        val maxDelta = if (isNonLatin && stemLen == 3) 3 else 4
        return sentenceTokens.any { candidate ->
            val candScalars = candidate.codePointCount(0, candidate.length)
            candidate.startsWith(stem) && kotlin.math.abs(candScalars - primaryScalars) <= maxDelta
        }
    }

    /** Strips a redundant leading definite article when the preceding source token is `"the"`. */
    fun stripRedundantLeadingArticle(
        sourcePrefix: String,
        translation: String,
        targetLanguage: String,
    ): String {
        val trimmedTrans = translation.trim()
        if (trimmedTrans.isEmpty()) return translation
        val prevWord =
            WORD_TOKEN_REGEX.findAll(sourcePrefix).lastOrNull()?.value?.lowercase(Locale.ROOT)
                ?: return translation
        if (prevWord != "the") return translation
        val targetCode = canonicalLanguageTag(targetLanguage)
        when (targetCode) {
            "ar" -> {
                if (trimmedTrans.startsWith("ال") && trimmedTrans.length >= 4) {
                    return trimmedTrans.substring(2)
                }
            }
            "he" -> {
                if (trimmedTrans.startsWith("ה") && trimmedTrans.length >= 3) {
                    return trimmedTrans.substring(1)
                }
            }
            else -> {
                val lower = trimmedTrans.lowercase(Locale.forLanguageTag(targetCode))
                for (prefix in DEFINITE_PREFIX_ARTICLES[targetCode].orEmpty()) {
                    if (lower.startsWith(prefix) && trimmedTrans.length > prefix.length + 1) {
                        return trimmedTrans.substring(prefix.length)
                    }
                }
            }
        }
        return translation
    }

    /**
     * Returns true for common closed-class function words so content words are introduced first.
     */
    fun isLowPriorityFunctionWord(word: String, language: String): Boolean {
        val norm =
            Normalizer.normalize(word.trim(), Normalizer.Form.NFC)
                .lowercase(Locale.forLanguageTag(canonicalLanguageTag(language)))
        return norm in FUNCTION_WORDS
    }

    private fun isHebrewContextuallyAttested(normWord: String, normSentence: String): Boolean {
        val heWord = normalizeHebrewForAttestation(normWord)
        val heSentence = normalizeHebrewForAttestation(normSentence)
        if (heWord.isEmpty() || heSentence.isEmpty()) return false
        if (containsAtWordBoundary(heSentence, heWord)) return true
        val wordTokens = extractContentTokens(heWord)
        val sentenceTokens = extractContentTokens(heSentence)
        val primary = wordTokens.maxByOrNull { it.length } ?: return false
        if (primary in sentenceTokens) return true
        val wordStems = hebrewCandidateStems(primary)
        for (candidate in sentenceTokens) {
            val sentStems = hebrewCandidateStems(candidate)
            if (wordStems.any { ws -> sentStems.any { ss -> ws == ss } }) return true
        }
        return false
    }

    private fun normalizeHebrewForAttestation(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (ch in '\u0591'..'\u05C7') continue
            sb.append(
                when (ch) {
                    '\u05DA' -> '\u05DB'
                    '\u05DD' -> '\u05DE'
                    '\u05DF' -> '\u05E0'
                    '\u05E3' -> '\u05E4'
                    '\u05E5' -> '\u05E6'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    private fun hebrewCandidateStems(token: String): Set<String> {
        val bases = mutableSetOf(token)
        for (prefix in HEBREW_PROCLITICS) {
            if (token.startsWith(prefix) && token.length - prefix.length >= 3) {
                bases += token.substring(prefix.length)
            }
        }
        val expanded = mutableSetOf<String>()
        expanded += bases
        for (b in bases) {
            for (suffix in HEBREW_SUFFIXES) {
                if (b.endsWith(suffix) && b.length - suffix.length >= 3) {
                    expanded += b.substring(0, b.length - suffix.length)
                }
            }
        }
        return expanded
    }

    private fun isPersoArabicContextuallyAttested(
        normWord: String,
        normSentence: String,
        targetCode: String,
    ): Boolean {
        var w = normalizeArabicForAttestation(normWord).replace("\u200C", "")
        var s = normalizeArabicForAttestation(normSentence).replace("\u200C", "")
        if (targetCode == "ur") {
            w = w.replace('\u06BE', '\u0647')
            s = s.replace('\u06BE', '\u0647')
        }
        if (w.isEmpty() || s.isEmpty()) return false
        if (containsAtWordBoundary(s, w)) return true
        val wordTokens = extractContentTokens(w)
        val sentenceTokens = extractContentTokens(s)
        val primary = wordTokens.maxByOrNull { it.length } ?: return false
        if (primary in sentenceTokens) return true
        val wordStems = persoArabicStems(primary, targetCode)
        for (candidate in sentenceTokens) {
            val sentStems = persoArabicStems(candidate, targetCode)
            if (wordStems.any { ws -> sentStems.any { ss -> arabicStemsMatch(ws, ss) } }) {
                return true
            }
        }
        return false
    }

    private fun persoArabicStems(token: String, targetCode: String): Set<String> {
        val out = mutableSetOf(token)
        if (targetCode == "fa") {
            for (prefix in PERSIAN_PREFIXES) {
                if (token.startsWith(prefix) && token.length - prefix.length >= 3) {
                    out += token.substring(prefix.length)
                }
            }
        }
        return out
    }

    private fun isGreekContextuallyAttested(normWord: String, normSentence: String): Boolean {
        val gWord = normalizeGreekForAttestation(normWord)
        val gSentence = normalizeGreekForAttestation(normSentence)
        if (gWord.isEmpty() || gSentence.isEmpty()) return false
        if (containsAtWordBoundary(gSentence, gWord)) return true
        val wordTokens = extractContentTokens(gWord)
        val sentenceTokens = extractContentTokens(gSentence)
        val primary = wordTokens.maxByOrNull { it.length } ?: return false
        if (primary in sentenceTokens) return true
        if (primary.length >= 4) {
            val stemLen = maxOf(3, (primary.length * 3) / 4)
            val stem = primary.substring(0, stemLen)
            return sentenceTokens.any {
                it.startsWith(stem) && kotlin.math.abs(it.length - primary.length) <= 4
            }
        }
        return false
    }

    private fun normalizeGreekForAttestation(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (ch in '\u0300'..'\u036F') continue
            sb.append(if (ch == '\u03C2') '\u03C3' else ch)
        }
        return sb.toString()
    }

    private fun isSwahiliContextuallyAttested(normWord: String, normSentence: String): Boolean {
        val wordTokens = extractContentTokens(normWord)
        val sentenceTokens = extractContentTokens(normSentence)
        val primary = wordTokens.maxByOrNull { it.length } ?: return false
        if (primary in sentenceTokens) return true
        val wordRoots = swahiliRootStems(primary)
        for (candidate in sentenceTokens) {
            val sentRoots = swahiliRootStems(candidate)
            if (wordRoots.any { wr -> sentRoots.any { sr -> wr == sr } }) return true
        }
        return false
    }

    private fun swahiliRootStems(token: String): Set<String> {
        val stems = mutableSetOf(token)
        fun addIfRoot(s: String) {
            if (s.length >= 3) stems += s
        }
        // Verb prefix chains: [subject][tense][object] + stem
        if (token.startsWith("ku") || token.startsWith("kw")) addIfRoot(token.substring(2))
        for (subj in SWAHILI_SUBJECT_PREFIXES) {
            if (!token.startsWith(subj)) continue
            val afterSubj = token.substring(subj.length)
            addIfRoot(afterSubj)
            for (tense in SWAHILI_TENSE_MARKERS) {
                if (!afterSubj.startsWith(tense)) continue
                val afterTense = afterSubj.substring(tense.length)
                addIfRoot(afterTense)
                for (obj in SWAHILI_OBJECT_PREFIXES) {
                    if (afterTense.startsWith(obj)) addIfRoot(afterTense.substring(obj.length))
                }
            }
        }
        // Noun class prefixes
        for (prefix in SWAHILI_NOUN_PREFIXES) {
            if (token.startsWith(prefix)) addIfRoot(token.substring(prefix.length))
        }
        // Locative / applicative / passive suffixes on collected stems
        val withSuffixes = mutableSetOf<String>()
        withSuffixes += stems
        for (s in stems) {
            for (suf in SWAHILI_VERB_SUFFIXES) {
                if (s.endsWith(suf) && s.length - suf.length >= 3) {
                    withSuffixes += s.substring(0, s.length - suf.length)
                }
            }
        }
        return withSuffixes
    }

    private fun isKoreanNounOrVerbAttested(word: String, sentenceTokens: List<String>): Boolean {
        if (word.codePointCount(0, word.length) == 1) {
            val cp = word.codePointAt(0)
            if (cp in 0xAC00..0xD7A3) {
                return sentenceTokens.any { token ->
                    token == word ||
                        (token.startsWith(word) && token.substring(word.length) in KOREAN_PARTICLES)
                }
            }
        }
        if (word.codePointCount(0, word.length) >= 2 && word.endsWith("다")) {
            val stem = word.dropLast(1)
            if (stem.isNotEmpty() && sentenceTokens.any { it.startsWith(stem) }) {
                return true
            }
        }
        return false
    }

    private fun isJapaneseStemAttested(normWord: String, normSentence: String): Boolean {
        val kanjiPrefix = buildString {
            var i = 0
            while (i < normWord.length) {
                val cp = normWord.codePointAt(i)
                val isKanji = cp in 0x4E00..0x9FFF || cp in 0x3400..0x4DBF
                if (isKanji) {
                    appendCodePoint(cp)
                    i += Character.charCount(cp)
                } else {
                    break
                }
            }
        }
        if (kanjiPrefix.isEmpty() || kanjiPrefix == normWord) return false
        val idx = normSentence.indexOf(kanjiPrefix)
        if (idx < 0) return false
        val after = idx + kanjiPrefix.length
        return after < normSentence.length && normSentence.codePointAt(after) in 0x3041..0x309F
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
