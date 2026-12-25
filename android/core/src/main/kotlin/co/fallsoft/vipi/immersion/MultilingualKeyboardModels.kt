package co.fallsoft.vipi.immersion

import java.util.Locale

enum class KeyboardMode(val wire: String) {
    KNOWN("known"),
    PRACTICE_NATIVE("practice_native"),
    PRACTICE_ROMANIZED("practice_romanized");

    companion object {
        fun fromWire(raw: String): KeyboardMode =
            entries.firstOrNull { it.wire.equals(raw.trim(), ignoreCase = true) }
                ?: error("Unknown KeyboardMode '$raw'")
    }
}

enum class KeyboardLayoutId(val wire: String) {
    QWERTY("qwerty"),
    AZERTY("azerty"),
    QWERTZ("qwertz");

    companion object {
        fun fromWire(raw: String): KeyboardLayoutId =
            entries.firstOrNull { it.wire.equals(raw.trim(), ignoreCase = true) }
                ?: error("Unknown KeyboardLayoutId '$raw'")
    }
}

enum class AutocorrectAction(val wire: String) {
    NO_CHANGE("NO_CHANGE"),
    AUTOCORRECT("AUTOCORRECT"),
    DIACRITIC_RESTORATION("DIACRITIC_RESTORATION"),
}

enum class AutocorrectReason(val wire: String) {
    LITERAL_PROTECTED("LITERAL_PROTECTED"),
    USER_OVERRIDE_SUPPRESSED("USER_OVERRIDE_SUPPRESSED"),
    PERSONAL_LEXICON_MATCH("PERSONAL_LEXICON_MATCH"),
    EXACT_PRIMARY_WORD("EXACT_PRIMARY_WORD"),
    DIACRITIC_RESTORED("DIACRITIC_RESTORED"),
    AMBIGUOUS_DIACRITIC_MINIMAL_PAIR("AMBIGUOUS_DIACRITIC_MINIMAL_PAIR"),
    FOREIGN_LEXICON_PROTECTED("FOREIGN_LEXICON_PROTECTED"),
    ROMANIZED_TARGET_PROTECTED("ROMANIZED_TARGET_PROTECTED"),
    SLANG_PROTECTED("SLANG_PROTECTED"),
    SPATIAL_TYPO_CORRECTED("SPATIAL_TYPO_CORRECTED"),
    AMBIGUOUS_CROSS_LANGUAGE_TIE("AMBIGUOUS_CROSS_LANGUAGE_TIE"),
    NO_CONFIDENT_CANDIDATE("NO_CONFIDENT_CANDIDATE"),
}

data class AutocorrectContext(
    val knownLanguage: String,
    val targetLanguage: String,
    val keyboardMode: KeyboardMode = KeyboardMode.PRACTICE_NATIVE,
    val layout: KeyboardLayoutId = KeyboardLayoutId.QWERTY,
    val precedingTokens: List<String> = emptyList(),
    val suppressedWords: Set<String> = emptySet(),
    val personalLexicon: Map<String, Int> = emptyMap(),
)

data class AutocorrectDecision(
    val originalToken: String,
    val committedToken: String,
    val action: AutocorrectAction,
    val reason: AutocorrectReason,
    val effectiveLanguage: String,
    val suggestions: List<String> = emptyList(),
    val winningScoreMp: Int? = null,
)

enum class KeyboardFieldSemanticType(val wire: String) {
    CHAT_COMPOSER("chat_composer"),
    ME_COMPOSER("me_composer"),
    SEARCH_OMNIBAR("search_omnibar"),
    PASSWORD("password"),
    NEW_PASSWORD("new_password"),
    ONE_TIME_CODE("one_time_code"),
    EMAIL_ADDRESS("email_address"),
    URL("url"),
    USERNAME("username"),
    AUTHENTICATION("authentication"),
    CREDIT_CARD("credit_card"),
    PHONE_NUMBER("phone_number");

    companion object {
        fun fromWire(raw: String): KeyboardFieldSemanticType =
            entries.firstOrNull { it.wire.equals(raw.trim(), ignoreCase = true) }
                ?: error("Unknown KeyboardFieldSemanticType '$raw'")
    }
}

enum class KeyboardRoute(val wire: String) {
    VIPI_BUILTIN_KEYBOARD("VIPI_BUILTIN_KEYBOARD"),
    OS_SYSTEM_KEYBOARD("OS_SYSTEM_KEYBOARD"),
    HARDWARE_PASSTHROUGH("HARDWARE_PASSTHROUGH"),
}

enum class KeyboardFallbackReason(val wire: String) {
    NONE("NONE"),
    SECURE_ENTRY("SECURE_ENTRY"),
    PASSWORD_FIELD("PASSWORD_FIELD"),
    OTP_AUTOFILL("OTP_AUTOFILL"),
    AUTH_AUTOFILL("AUTH_AUTOFILL"),
    EMAIL_FIELD("EMAIL_FIELD"),
    URL_FIELD("URL_FIELD"),
    USERNAME_FIELD("USERNAME_FIELD"),
    UNSUPPORTED_SCRIPT("UNSUPPORTED_SCRIPT"),
    HARDWARE_KEYBOARD("HARDWARE_KEYBOARD"),
}

data class KeyboardFieldContext(
    val semanticType: KeyboardFieldSemanticType = KeyboardFieldSemanticType.CHAT_COMPOSER,
    val isSecureTextEntry: Boolean = false,
    val hasSystemAutofillCredentialHint: Boolean = false,
    val hasHardwareKeyboardAttached: Boolean = false,
    val activeLanguage: String = "en",
    val draftTextBeforeCursor: String = "",
)

data class KeyboardFallbackDecision(
    val route: KeyboardRoute,
    val reason: KeyboardFallbackReason,
    val suppressAutocorrectForActiveToken: Boolean,
)

/**
 * Deterministic 2D key-center coordinates in integer quarter-key units (`1.0 key = 4 units`, so
 * `1.0 key^2 = 16 dSq`), avoiding IEEE-754 floating-point drift across JVM and Swift.
 */
object KeyboardLayoutGeometry {
    data class KeyPoint(val xQuarter: Int, val yQuarter: Int)

    private val qwertyCoords: Map<Char, KeyPoint> =
        buildCoords(
            row0 = "qwertyuiop",
            row1 = "asdfghjklñ",
            row2 = "zxcvbnm",
        )

    private val azertyCoords: Map<Char, KeyPoint> =
        buildCoords(
            row0 = "azertyuiop",
            row1 = "qsdfghjklm",
            row2 = "wxcvbn",
        )

    private val qwertzCoords: Map<Char, KeyPoint> =
        buildCoords(
            row0 = "qwertzuiopü",
            row1 = "asdfghjklöä",
            row2 = "yxcvbnm",
        )

    private fun buildCoords(row0: String, row1: String, row2: String): Map<Char, KeyPoint> {
        val out = HashMap<Char, KeyPoint>(32)
        row0.forEachIndexed { idx, ch -> out[ch] = KeyPoint(idx * 4, 0) }
        row1.forEachIndexed { idx, ch -> out[ch] = KeyPoint(idx * 4 + 1, 4) }
        row2.forEachIndexed { idx, ch -> out[ch] = KeyPoint(idx * 4 + 3, 8) }
        return out
    }

    fun coordinatesFor(layout: KeyboardLayoutId): Map<Char, KeyPoint> =
        when (layout) {
            KeyboardLayoutId.QWERTY -> qwertyCoords
            KeyboardLayoutId.AZERTY -> azertyCoords
            KeyboardLayoutId.QWERTZ -> qwertzCoords
        }

    fun squaredDistanceQuarterKeys(a: Char, b: Char, layout: KeyboardLayoutId): Int? {
        val table = coordinatesFor(layout)
        val pa = table[a] ?: table[KeyboardTextNormalizer.foldAsciiBase(a)] ?: return null
        val pb = table[b] ?: table[KeyboardTextNormalizer.foldAsciiBase(b)] ?: return null
        val dx = pa.xQuarter - pb.xQuarter
        val dy = pa.yQuarter - pb.yQuarter
        return dx * dx + dy * dy
    }

    fun isDirectNeighbor(a: Char, b: Char, layout: KeyboardLayoutId): Boolean {
        val dSq = squaredDistanceQuarterKeys(a, b, layout) ?: return false
        return dSq in 1..25
    }
}

/** Locale-invariant ASCII and Latin diacritic folding utilities shared across keyboard gates. */
object KeyboardTextNormalizer {
    private val accentToBase: Map<Char, Char> = buildAccentMap()

    private fun buildAccentMap(): Map<Char, Char> {
        val groups =
            listOf(
                'a' to "áàâäãåāăą",
                'e' to "éèêëēĕėęě",
                'i' to "íìîïīĭįı",
                'o' to "óòôöõøōŏő",
                'u' to "úùûüũūŭůűų",
                'y' to "ýÿ",
                'n' to "ñńņň",
                'c' to "çćĉċč",
                's' to "śŝşš",
                'z' to "źżž",
                'l' to "ľļł",
            )
        val map = HashMap<Char, Char>(96)
        for ((base, chars) in groups) {
            for (ch in chars) {
                map[ch] = base
                map[ch.uppercaseChar()] = base
            }
        }
        return map
    }

    fun canonicalLanguage(rawTag: String): String {
        val primary = rawTag.trim().split('-', '_').firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
        return when (primary) {
            "cmn" -> "zh"
            "iw" -> "he"
            "in" -> "id"
            "nb" -> "no"
            "fil" -> "tl"
            else -> primary
        }
    }

    fun asciiLowercase(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val lower =
                if (ch in 'A'..'Z') {
                    (ch.code + 32).toChar()
                } else {
                    ch.lowercaseChar()
                }
            sb.append(lower)
        }
        return sb.toString()
    }

    fun foldAsciiBase(ch: Char): Char {
        val lower = if (ch in 'A'..'Z') (ch.code + 32).toChar() else ch.lowercaseChar()
        return accentToBase[lower] ?: lower
    }

    fun foldAsciiSkeleton(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(foldAsciiBase(ch))
        }
        return sb.toString()
    }

    fun transferCasing(sourceToken: String, targetWord: String): String {
        if (sourceToken.isEmpty() || targetWord.isEmpty()) return targetWord
        val firstUpper = sourceToken[0].isUpperCase()
        val restLower = sourceToken.drop(1).none { it.isUpperCase() }
        if (firstUpper && restLower) {
            val firstCp = targetWord.codePointAt(0)
            val firstLen = Character.charCount(firstCp)
            val upperFirst = String(Character.toChars(Character.toUpperCase(firstCp)))
            return upperFirst + targetWord.substring(firstLen)
        }
        return targetWord
    }
}

/**
 * Strict context-gated OS keyboard fallback detector ensuring Vipi's built-in keyboard yields to
 * the OS keyboard strictly on auth/autofill/password/OTP/email/URL/`@username` and unbuilt scripts.
 */
object KeyboardFallbackPolicy {
    val supportedBuiltinLanguages: Set<String> =
        setOf(
            "en",
            "es",
            "fr",
            "de",
            "it",
            "pt",
            "sw",
            "ru",
            "el",
            "ar",
            "he",
            "ko",
            "zh",
            "ja",
            "hi",
            "th",
            "fa",
            "ur",
        )

    private val bareDomainTlds: Set<String> =
        setOf("com", "org", "net", "io", "co", "app", "dev", "edu", "gov", "me", "ai")

    private val directSemanticFallbacks: Map<KeyboardFieldSemanticType, KeyboardFallbackReason> =
        mapOf(
            KeyboardFieldSemanticType.PASSWORD to KeyboardFallbackReason.PASSWORD_FIELD,
            KeyboardFieldSemanticType.NEW_PASSWORD to KeyboardFallbackReason.PASSWORD_FIELD,
            KeyboardFieldSemanticType.ONE_TIME_CODE to KeyboardFallbackReason.OTP_AUTOFILL,
            KeyboardFieldSemanticType.AUTHENTICATION to KeyboardFallbackReason.AUTH_AUTOFILL,
            KeyboardFieldSemanticType.CREDIT_CARD to KeyboardFallbackReason.AUTH_AUTOFILL,
            KeyboardFieldSemanticType.PHONE_NUMBER to KeyboardFallbackReason.AUTH_AUTOFILL,
            KeyboardFieldSemanticType.EMAIL_ADDRESS to KeyboardFallbackReason.EMAIL_FIELD,
            KeyboardFieldSemanticType.URL to KeyboardFallbackReason.URL_FIELD,
            KeyboardFieldSemanticType.USERNAME to KeyboardFallbackReason.USERNAME_FIELD,
        )

    fun evaluate(context: KeyboardFieldContext): KeyboardFallbackDecision {
        if (context.isSecureTextEntry) {
            return osFallback(KeyboardFallbackReason.SECURE_ENTRY)
        }
        directSemanticFallbacks[context.semanticType]?.let { reason ->
            return osFallback(reason)
        }
        if (context.hasSystemAutofillCredentialHint) {
            return osFallback(KeyboardFallbackReason.AUTH_AUTOFILL)
        }

        val activeToken = trailingNonWhitespaceToken(context.draftTextBeforeCursor)
        if (context.semanticType == KeyboardFieldSemanticType.SEARCH_OMNIBAR) {
            omnibarTokenFallback(activeToken)?.let { reason ->
                return osFallback(reason)
            }
        }

        val lang = KeyboardTextNormalizer.canonicalLanguage(context.activeLanguage)
        if (lang !in supportedBuiltinLanguages) {
            return KeyboardFallbackDecision(
                route = KeyboardRoute.OS_SYSTEM_KEYBOARD,
                reason = KeyboardFallbackReason.UNSUPPORTED_SCRIPT,
                suppressAutocorrectForActiveToken = false,
            )
        }

        val inlineProtected = isInlineProtectedLiteralToken(activeToken)
        if (context.hasHardwareKeyboardAttached) {
            return KeyboardFallbackDecision(
                route = KeyboardRoute.HARDWARE_PASSTHROUGH,
                reason = KeyboardFallbackReason.HARDWARE_KEYBOARD,
                suppressAutocorrectForActiveToken = inlineProtected,
            )
        }
        return KeyboardFallbackDecision(
            route = KeyboardRoute.VIPI_BUILTIN_KEYBOARD,
            reason = KeyboardFallbackReason.NONE,
            suppressAutocorrectForActiveToken = inlineProtected,
        )
    }

    private fun osFallback(reason: KeyboardFallbackReason): KeyboardFallbackDecision =
        KeyboardFallbackDecision(
            route = KeyboardRoute.OS_SYSTEM_KEYBOARD,
            reason = reason,
            suppressAutocorrectForActiveToken = true,
        )

    private fun omnibarTokenFallback(token: String): KeyboardFallbackReason? {
        if (token.isEmpty()) return null
        if (token.startsWith("@")) return KeyboardFallbackReason.USERNAME_FIELD
        if (looksLikeUrlToken(token)) return KeyboardFallbackReason.URL_FIELD
        if (looksLikeEmailToken(token)) return KeyboardFallbackReason.EMAIL_FIELD
        return null
    }

    fun isInlineProtectedLiteralToken(token: String): Boolean {
        if (token.isEmpty()) return false
        if (
            token.startsWith("@") ||
                token.startsWith("#") ||
                token.startsWith("/") ||
                token.startsWith("`")
        ) {
            return true
        }
        if (looksLikeUrlToken(token) || looksLikeEmailToken(token)) return true
        return token.length >= 3 && token.all { it.isDigit() }
    }

    fun looksLikeUrlToken(token: String): Boolean {
        val lower = KeyboardTextNormalizer.asciiLowercase(token)
        if (
            lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("www.")
        ) {
            return true
        }
        if ("://" in lower) return true
        val hostPart = lower.substringBefore('/')
        if ('@' in hostPart) return false
        val dotIdx = hostPart.lastIndexOf('.')
        if (dotIdx <= 0 || dotIdx == hostPart.length - 1) return false
        val tld = hostPart.substring(dotIdx + 1)
        return tld in bareDomainTlds
    }

    fun looksLikeEmailToken(token: String): Boolean {
        val atIdx = token.indexOf('@')
        return atIdx > 0 && token.indexOf('@', atIdx + 1) < 0
    }

    private fun trailingNonWhitespaceToken(text: String): String {
        if (text.isEmpty() || text.last().isWhitespace()) return ""
        var idx = text.length - 1
        while (idx >= 0 && !text[idx].isWhitespace()) {
            idx--
        }
        return text.substring(idx + 1)
    }
}

/**
 * Deterministic cross-platform Unicode backspace policy handling non-Latin combining mark peeling
 * (harakat, niqqud, Indic matras, Thai tones), Hangul jamo step-back, ZWJ emoji, and regional
 * flags.
 */
object KeyboardBackspacePolicy {
    private val compatChoseong =
        charArrayOf(
            'ㄱ',
            'ㄲ',
            'ㄴ',
            'ㄷ',
            'ㄸ',
            'ㄹ',
            'ㅁ',
            'ㅂ',
            'ㅃ',
            'ㅅ',
            'ㅆ',
            'ㅇ',
            'ㅈ',
            'ㅉ',
            'ㅊ',
            'ㅋ',
            'ㅌ',
            'ㅍ',
            'ㅎ',
        )

    private val compoundJongseongFirstPart: Map<Int, Int> =
        mapOf(
            3 to 1,
            5 to 4,
            6 to 4,
            9 to 8,
            10 to 8,
            11 to 8,
            12 to 8,
            13 to 8,
            14 to 8,
            15 to 8,
            18 to 17,
        )

    fun deleteBackward(text: String, isComposingHangulJamo: Boolean = false): String {
        if (text.isEmpty()) return ""
        if (text.endsWith("\r\n")) return text.substring(0, text.length - 2)

        val scalars = IntArray(text.codePointCount(0, text.length))
        var i = 0
        var outIdx = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            scalars[outIdx++] = cp
            i += Character.charCount(cp)
        }
        val last = scalars[scalars.size - 1]

        if (isComposingHangulJamo && last in 0xAC00..0xD7A3) {
            return stepBackHangulSyllable(scalars, last)
        }
        if (isPeelableScriptCombiningMark(last)) {
            return scalarsToString(scalars, scalars.size - 1)
        }
        if (isRegionalIndicator(last)) {
            var riCount = 0
            var k = scalars.size - 1
            while (k >= 0 && isRegionalIndicator(scalars[k])) {
                riCount++
                k--
            }
            val drop = if (riCount % 2 == 0) 2 else 1
            return scalarsToString(scalars, scalars.size - drop)
        }

        val cutIndex = consumeExtendedClusterStart(scalars)
        return scalarsToString(scalars, cutIndex)
    }

    private fun stepBackHangulSyllable(scalars: IntArray, syllableCp: Int): String {
        val prefix = scalarsToString(scalars, scalars.size - 1)
        val offset = syllableCp - 0xAC00
        val jong = offset % 28
        if (jong > 0) {
            val reducedJong = compoundJongseongFirstPart[jong] ?: 0
            val nextCp = syllableCp - jong + reducedJong
            return prefix + String(Character.toChars(nextCp))
        }
        val cho = offset / 588
        return prefix + compatChoseong[cho]
    }

    private fun consumeExtendedClusterStart(scalars: IntArray): Int {
        var idx = scalars.size - 1
        idx = consumeClusterModifiersAndBase(scalars, idx)
        while (idx > 0 && scalars[idx - 1] == 0x200D) {
            idx -= 2
            if (idx < 0) return 0
            idx = consumeClusterModifiersAndBase(scalars, idx)
        }
        return idx
    }

    private fun consumeClusterModifiersAndBase(scalars: IntArray, startIdx: Int): Int {
        var idx = startIdx
        while (idx > 0 && isClusterTrailingModifier(scalars[idx])) {
            idx--
        }
        return idx
    }

    private fun isPeelableScriptCombiningMark(cp: Int): Boolean =
        cp in 0x064B..0x065F ||
            cp == 0x0670 ||
            cp in 0x06D6..0x06ED ||
            cp in 0x0591..0x05BD ||
            cp == 0x05BF ||
            cp in 0x05C1..0x05C2 ||
            cp in 0x05C4..0x05C5 ||
            cp == 0x05C7 ||
            isIndicCombiningSign(cp) ||
            cp == 0x0E31 ||
            cp in 0x0E34..0x0E3A ||
            cp in 0x0E47..0x0E4E

    private fun isIndicCombiningSign(cp: Int): Boolean {
        if (cp !in 0x0900..0x0D7F) return false
        val type = Character.getType(cp).toByte()
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
    }

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

    private fun isClusterTrailingModifier(cp: Int): Boolean =
        cp in 0x0300..0x036F ||
            cp in 0x1AB0..0x1AFF ||
            cp in 0x1DC0..0x1DFF ||
            cp in 0x20D0..0x20FF ||
            cp in 0xFE00..0xFE0F ||
            cp in 0xFE20..0xFE2F ||
            cp in 0x1F3FB..0x1F3FF ||
            cp in 0xE0020..0xE007F ||
            cp in 0xE0100..0xE01EF

    private fun scalarsToString(scalars: IntArray, endExclusive: Int): String {
        if (endExclusive <= 0) return ""
        val sb = StringBuilder(endExclusive * 2)
        for (idx in 0 until endExclusive) {
            sb.appendCodePoint(scalars[idx])
        }
        return sb.toString()
    }
}

/**
 * Built-in seed dual-language & romanized frequency lexicon shared across Kotlin `:core` and Swift
 * `VipiCore`, extensible with on-disk packs and encrypted `MessageVault` personal adaptations.
 */
data class MultilingualLexicon(
    val languageWords: Map<String, Map<String, Int>>,
    val unambiguousDiacritics: Map<String, Map<String, String>>,
    val minimalPairDiacritics: Map<String, Map<String, String>>,
    val romanizedWords: Map<String, Map<String, Int>>,
    val chatSlangShield: Set<String>,
) {
    fun wordsFor(language: String): Map<String, Int> =
        languageWords[KeyboardTextNormalizer.canonicalLanguage(language)].orEmpty()

    fun romanizedFor(language: String): Map<String, Int> =
        romanizedWords[KeyboardTextNormalizer.canonicalLanguage(language)].orEmpty()

    fun unambiguousDiacriticFor(language: String, asciiLower: String): String? =
        unambiguousDiacritics[KeyboardTextNormalizer.canonicalLanguage(language)]?.get(asciiLower)

    fun minimalPairDiacriticFor(language: String, asciiLower: String): String? =
        minimalPairDiacritics[KeyboardTextNormalizer.canonicalLanguage(language)]?.get(asciiLower)

    companion object {
        private fun tieredWords(vararg tiers: Pair<Int, String>): Map<String, Int> {
            val map = LinkedHashMap<String, Int>()
            for ((tier, spaceSeparated) in tiers) {
                for (word in spaceSeparated.split(' ')) {
                    if (word.isNotEmpty()) map[word] = tier
                }
            }
            return map
        }

        val DEFAULT_SEED: MultilingualLexicon by lazy { buildDefaultSeed() }

        fun defaultSeed(): MultilingualLexicon = DEFAULT_SEED

        private fun buildDefaultSeed(): MultilingualLexicon =
            MultilingualLexicon(
                languageWords =
                    mapOf(
                        "en" to buildEnglishSeed(),
                        "es" to buildSpanishSeed(),
                        "fr" to buildFrenchSeed(),
                        "de" to buildGermanSeed(),
                    ),
                unambiguousDiacritics =
                    mapOf(
                        "es" to
                            mapOf(
                                "manana" to "mañana",
                                "cafe" to "café",
                                "espanol" to "español",
                                "tambien" to "también",
                                "corazon" to "corazón",
                                "facil" to "fácil",
                                "musica" to "música",
                                "numero" to "número",
                                "dias" to "días",
                                "adios" to "adiós",
                                "cancion" to "canción",
                                "avion" to "avión",
                            ),
                        "fr" to
                            mapOf(
                                "cafe" to "café",
                                "francais" to "français",
                                "deja" to "déjà",
                                "apres" to "après",
                                "tres" to "très",
                                "etre" to "être",
                                "ecole" to "école",
                                "garcon" to "garçon",
                                "cote" to "côté",
                                "meme" to "même",
                            ),
                        "de" to
                            mapOf(
                                "uber" to "über",
                                "fur" to "für",
                                "mussen" to "müssen",
                                "konnen" to "können",
                                "zuruck" to "zurück",
                                "naturlich" to "natürlich",
                                "spater" to "später",
                                "strasse" to "straße",
                                "heissen" to "heißen",
                            ),
                    ),
                minimalPairDiacritics =
                    mapOf(
                        "es" to
                            mapOf(
                                "ano" to "año",
                                "papa" to "papá",
                                "esta" to "está",
                                "hablo" to "habló",
                                "si" to "sí",
                                "tu" to "tú",
                                "el" to "él",
                                "mas" to "más",
                                "como" to "cómo",
                                "donde" to "dónde",
                                "cuando" to "cuándo",
                                "que" to "qué",
                            ),
                        "fr" to
                            mapOf(
                                "ou" to "où",
                                "la" to "là",
                                "a" to "à",
                                "sur" to "sûr",
                                "du" to "dû",
                            ),
                        "de" to mapOf("schon" to "schön"),
                    ),
                romanizedWords = buildRomanizedSeed(),
                chatSlangShield =
                    "tbh ngl idk imo imho omg lol lmao brb btw rn irl smh fyi nvm ikr plz pls thx ty gonna wanna gotta kinda sorta yall nah yep yup nope haha hahaha jaja jajaja mdr ptdr"
                        .split(' ')
                        .toSet(),
            )

        private fun buildEnglishSeed(): Map<String, Int> =
            tieredWords(
                10 to "the and for you that with this have from not",
                9 to
                    "are was but all can out day get has him his how new now old see two way who its let put say she too use",
                8 to
                    "hello morning tomorrow today tonight thanks thank please coffee lunch dinner work home time good great fine soon meet going coming took called grab busy free here there where when what about after before friend friends people message",
                7 to
                    "hold hole come banana domain mercy morgan night bitten bitter gracious arrogant ashtray okra chai cheek melted acres apes aver sore may ten cat book music train airport downtown working leaving invite many hilarious cute so at an in on to of is am be my me we us it as by or if up go do hey welcome helpful one definitely playing read ask",
                6 to "cafe uber hotel taxi menu super no ok okay",
            )

        private fun buildSpanishSeed(): Map<String, Int> =
            tieredWords(
                10 to "que de la el en es por con para una los las del al",
                9 to
                    "hola gracias pero como cómo amigo amiga vamos ahora hasta luego mañana café español también bien muy más mas nos vemos",
                8 to
                    "buenos buenas días tardes noches tacos queso pan agua casa tiempo día hoy ayer siempre nunca todo nada algo hablamos quiero puedo tengo donde dónde cuando cuándo porque",
                7 to
                    "corazón fácil música número adiós canción avión esta está este esto papa papá ano año hablo habló si sí tu tú él qué sin",
            )

        private fun buildFrenchSeed(): Map<String, Int> =
            tieredWords(
                10 to "de la le les des un une du au aux et est en que qui dans pour sur ou a",
                9 to
                    "bonjour bonsoir salut merci beaucoup oui non avec sans demain café français déjà après très être mais mois",
                8 to
                    "boulangerie maison livre temps travail ami amie fais vais suis sont nous vous ils elles aller allons allez voir viens ce",
                7 to
                    "école garçon côté même peut tout bien ici quoi je tu il elle on là dû où sûr à",
            )

        private fun buildGermanSeed(): Map<String, Int> =
            tieredWords(
                10 to "und der die das den dem ein eine ist sind nicht mit für auf",
                9 to
                    "hallo guten morgen tag abend nacht danke bitte wichtig heute gestern jetzt zeit weit über müssen können wir ihr sie ich du er",
                8 to
                    "sprechen reden treffen gehen kommen sehen machen haben sein buch musik haus arbeit freund gut viel alles bis",
                7 to "zurück natürlich später groß straße heißen schon schön oder aber",
            )

        private fun buildRomanizedSeed(): Map<String, Map<String, Int>> =
            mapOf(
                "ja" to
                    tieredWords(
                        9 to
                            "konnichiwa konbanwa ohayo ohayou arigato arigatou gozaimasu sumimasen ashita gomennasai sayonara kyou kinou genki desu masu onegai onegaishimasu daijoubu daijobu watashi kawaii oishii tanoshii yokatta ikimashou tabemashou ramen sushi matcha hojicha sugoi hontou jaane mata"
                    ),
                "ar" to
                    tieredWords(
                        9 to
                            "marhaba mar7aba habibi 7abibi habibti yalla shukran shokran ahlan sabah 9abah kheir khair bokra bukra wallah inshallah mashallah hamdullah tamam kwayes tayeb khalas 5alas mafi mushkila kifak keefak 3ala 3andi ta3al"
                    ),
                "hi" to
                    tieredWords(
                        9 to
                            "namaste dhanyavaad dhanyawad bhai yaar dost ghar bahut bohot theek thik accha achha acha hai hain hoon kal aaj abhi haan nahi nahin kya kaise kahan milte milna chalo baat zaroor bilkul shayad aap mera tumhara"
                    ),
                "ko" to
                    tieredWords(
                        9 to
                            "annyeong annyeonghaseyo gamsahamnida gomawo mianhae saranghae gwaenchana jinjja daebak naeil oneul oppa unnie hwaiting"
                    ),
                "ru" to
                    tieredWords(
                        9 to
                            "privet poka spasibo pozhaluysta khorosho horosho zavtra segodnya davai davay ladno ochen"
                    ),
                "el" to
                    tieredWords(
                        9 to
                            "kalimera kalispera efxaristo efcharisto parakalo entaxei entaxi avrio simera oraia"
                    ),
                "he" to
                    tieredWords(
                        9 to "shalom toda bevakasha slicha boker tov mahar sababa beseder lehitraot"
                    ),
            )
    }
}
