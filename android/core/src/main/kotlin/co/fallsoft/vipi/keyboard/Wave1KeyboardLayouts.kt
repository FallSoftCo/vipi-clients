package co.fallsoft.vipi.keyboard

import co.fallsoft.vipi.immersion.KeyboardLayoutId
import co.fallsoft.vipi.immersion.KeyboardTextNormalizer

enum class Wave1KeyRole {
    CHAR,
    SHIFT,
    BACKSPACE,
    LAYER_NUMBERS,
    LAYER_LETTERS,
    LAYER_SYMBOLS,
    LAYER_EMOJI,
    LANGUAGE_TOGGLE,
    SPACE,
    PUNCTUATION,
    DICTATE,
    RETURN,
}

enum class Wave1KeyboardLayer {
    LETTERS,
    NUMBERS,
    SYMBOLS,
    EMOJI,
}

enum class Wave1ShiftState {
    LOWER,
    SHIFTED_ONCE,
    CAPS_LOCK;

    val isUppercaseActive: Boolean
        get() = this != LOWER
}

data class Wave1KeySpec(
    val id: String,
    val role: Wave1KeyRole,
    val primary: String,
    val shifted: String = primary,
    val phoneticHint: String? = null,
    val longPressVariants: List<String> = emptyList(),
    val widthTenths: Int = 10,
) {
    fun activeLabel(shiftState: Wave1ShiftState): String =
        if (role == Wave1KeyRole.CHAR && shiftState.isUppercaseActive) shifted else primary
}

data class Wave1LayoutSpec(
    val languageCode: String,
    val nativeDisplayName: String,
    val shortPillCode: String,
    val layoutId: KeyboardLayoutId,
    val isRtl: Boolean,
    val isNonLatinScript: Boolean,
    val phoneticHintsDefaultOn: Boolean,
    val usesHangulJamoAutomaton: Boolean,
    val spacebarLabel: String,
    val returnLabel: String,
    val primaryPunctuation: String,
    val secondaryPunctuationVariants: List<String>,
    val letterRows: List<List<Wave1KeySpec>>,
    val transliterationSuggestions: Map<String, List<String>>,
    val prefixSuggestions: List<String>,
)

object Wave1KeyboardLayouts {
    const val SCHEMA_VERSION: Int = 1

    val WAVE1_LANGUAGE_CODES: List<String> =
        listOf("en", "es", "fr", "de", "it", "pt", "sw", "ru", "el", "ar", "he", "ko")

    private val WAVE1_SET: Set<String> = WAVE1_LANGUAGE_CODES.toSet()

    val CURATED_EMOJI_ROWS: List<List<String>> =
        listOf(
            listOf("😊", "😂", "🥰", "🙌", "👍", "🙏", "❤️", "🎉"),
            listOf("☕", "🍵", "🥐", "🍜", "🌿", "☀️", "🌙", "🎵"),
            listOf("👋", "🤝", "🫶", "😌", "🤔", "😅", "🥳", "💬"),
        )

    private val specsByCode: Map<String, Wave1LayoutSpec> by lazy {
        listOf(
                buildEnglishSpec(),
                buildSpanishSpec(),
                buildFrenchSpec(),
                buildGermanSpec(),
                buildItalianSpec(),
                buildPortugueseSpec(),
                buildSwahiliSpec(),
                buildRussianSpec(),
                buildGreekSpec(),
                buildArabicSpec(),
                buildHebrewSpec(),
                buildKoreanSpec(),
            )
            .associateBy { it.languageCode }
    }

    fun isWave1Supported(rawLanguage: String): Boolean =
        KeyboardTextNormalizer.canonicalLanguage(rawLanguage) in WAVE1_SET

    fun specFor(rawLanguage: String): Wave1LayoutSpec {
        val canonical = KeyboardTextNormalizer.canonicalLanguage(rawLanguage)
        return specsByCode[canonical] ?: specsByCode.getValue("en")
    }

    fun allWave1Specs(): List<Wave1LayoutSpec> = WAVE1_LANGUAGE_CODES.map {
        specsByCode.getValue(it)
    }

    fun effectivePhoneticHintsEnabled(spec: Wave1LayoutSpec, userOverride: Boolean?): Boolean =
        userOverride ?: spec.phoneticHintsDefaultOn

    fun rowsForLayer(spec: Wave1LayoutSpec, layer: Wave1KeyboardLayer): List<List<Wave1KeySpec>> =
        when (layer) {
            Wave1KeyboardLayer.LETTERS -> buildFullLetterDeck(spec)
            Wave1KeyboardLayer.NUMBERS -> buildNumbersDeck(spec)
            Wave1KeyboardLayer.SYMBOLS -> buildSymbolsDeck(spec)
            Wave1KeyboardLayer.EMOJI -> buildEmojiDeck(spec)
        }

    private fun buildFullLetterDeck(spec: Wave1LayoutSpec): List<List<Wave1KeySpec>> {
        val r0 = spec.letterRows[0]
        val r1 = spec.letterRows[1]
        val r2Core = spec.letterRows[2]
        val shiftKey =
            Wave1KeySpec(
                id = "key_shift",
                role = Wave1KeyRole.SHIFT,
                primary = "⇧",
                shifted = "⇧",
                widthTenths = 14,
            )
        val backspaceKey =
            Wave1KeySpec(
                id = "key_backspace",
                role = Wave1KeyRole.BACKSPACE,
                primary = "⌫",
                shifted = "⌫",
                widthTenths = 14,
            )
        val r2 = buildList {
            add(shiftKey)
            addAll(r2Core)
            add(backspaceKey)
        }
        return listOf(r0, r1, r2, buildBottomRow(spec, Wave1KeyboardLayer.LETTERS))
    }

    private fun buildNumbersDeck(spec: Wave1LayoutSpec): List<List<Wave1KeySpec>> {
        val r0 = "1234567890".map { ch -> charKey(ch.toString()) }
        val r1 = listOf("-", "/", ":", ";", "(", ")", "$", "&", "@", "\"").map { charKey(it) }
        val symToggle =
            Wave1KeySpec("key_symbols", Wave1KeyRole.LAYER_SYMBOLS, "#+=", widthTenths = 15)
        val bksp = Wave1KeySpec("key_backspace", Wave1KeyRole.BACKSPACE, "⌫", widthTenths = 15)
        val punc =
            if (spec.languageCode == "ar") listOf(".", "،", "؟", "!", "'")
            else listOf(".", ",", "?", "!", "'")
        val r2 = buildList {
            add(symToggle)
            punc.forEach { add(charKey(it, widthTenths = 14)) }
            add(bksp)
        }
        return listOf(r0, r1, r2, buildBottomRow(spec, Wave1KeyboardLayer.NUMBERS))
    }

    private fun buildSymbolsDeck(spec: Wave1LayoutSpec): List<List<Wave1KeySpec>> {
        val r0 = listOf("[", "]", "{", "}", "#", "%", "^", "*", "+", "=").map { charKey(it) }
        val r1 = listOf("_", "\\", "|", "~", "<", ">", "€", "£", "¥", "•").map { charKey(it) }
        val numToggle =
            Wave1KeySpec("key_numbers", Wave1KeyRole.LAYER_NUMBERS, "123", widthTenths = 15)
        val bksp = Wave1KeySpec("key_backspace", Wave1KeyRole.BACKSPACE, "⌫", widthTenths = 15)
        val punc = listOf(".", ",", "?", "!", "'")
        val r2 = buildList {
            add(numToggle)
            punc.forEach { add(charKey(it, widthTenths = 14)) }
            add(bksp)
        }
        return listOf(r0, r1, r2, buildBottomRow(spec, Wave1KeyboardLayer.SYMBOLS))
    }

    private fun buildEmojiDeck(spec: Wave1LayoutSpec): List<List<Wave1KeySpec>> {
        val r0 = CURATED_EMOJI_ROWS[0].map { charKey(it, widthTenths = 12) }
        val r1 = CURATED_EMOJI_ROWS[1].map { charKey(it, widthTenths = 12) }
        val r2 = buildList {
            CURATED_EMOJI_ROWS[2].take(7).forEach { add(charKey(it, widthTenths = 12)) }
            add(Wave1KeySpec("key_backspace", Wave1KeyRole.BACKSPACE, "⌫", widthTenths = 14))
        }
        return listOf(r0, r1, r2, buildBottomRow(spec, Wave1KeyboardLayer.EMOJI))
    }

    private fun buildBottomRow(
        spec: Wave1LayoutSpec,
        layer: Wave1KeyboardLayer,
    ): List<Wave1KeySpec> {
        val leadingLayerKey =
            if (layer == Wave1KeyboardLayer.LETTERS) {
                Wave1KeySpec("key_numbers", Wave1KeyRole.LAYER_NUMBERS, "123", widthTenths = 13)
            } else {
                Wave1KeySpec("key_letters", Wave1KeyRole.LAYER_LETTERS, "ABC", widthTenths = 13)
            }
        val emojiOrLetters =
            if (layer == Wave1KeyboardLayer.EMOJI) {
                Wave1KeySpec("key_letters_alt", Wave1KeyRole.LAYER_LETTERS, "ABC", widthTenths = 11)
            } else {
                Wave1KeySpec("key_emoji", Wave1KeyRole.LAYER_EMOJI, "☺", widthTenths = 11)
            }
        val langKey =
            Wave1KeySpec(
                id = "key_lang_toggle",
                role = Wave1KeyRole.LANGUAGE_TOGGLE,
                primary = spec.shortPillCode,
                widthTenths = 12,
            )
        val spaceKey =
            Wave1KeySpec(
                id = "key_space",
                role = Wave1KeyRole.SPACE,
                primary = spec.spacebarLabel,
                widthTenths = 38,
            )
        val punctKey =
            Wave1KeySpec(
                id = "key_punct",
                role = Wave1KeyRole.PUNCTUATION,
                primary = spec.primaryPunctuation,
                longPressVariants = spec.secondaryPunctuationVariants,
                widthTenths = 10,
            )
        val returnKey =
            Wave1KeySpec(
                id = "key_return",
                role = Wave1KeyRole.RETURN,
                primary = spec.returnLabel,
                widthTenths = 16,
            )
        return listOf(leadingLayerKey, emojiOrLetters, langKey, spaceKey, punctKey, returnKey)
    }

    private fun charKey(
        lower: String,
        upper: String = lower.uppercase(),
        hint: String? = null,
        variants: List<String> = emptyList(),
        widthTenths: Int = 10,
    ): Wave1KeySpec =
        Wave1KeySpec(
            id = "char_$lower",
            role = Wave1KeyRole.CHAR,
            primary = lower,
            shifted = upper,
            phoneticHint = hint,
            longPressVariants = variants,
            widthTenths = widthTenths,
        )

    private fun latinRows(
        row0: String,
        row1: String,
        row2: String,
        accents: Map<Char, List<String>>,
    ): List<List<Wave1KeySpec>> =
        listOf(row0, row1, row2).map { row ->
            row.map { ch ->
                charKey(
                    lower = ch.toString(),
                    upper = ch.uppercaseChar().toString(),
                    variants = accents[ch].orEmpty(),
                )
            }
        }

    private fun buildEnglishSpec(): Wave1LayoutSpec =
        Wave1LayoutSpec(
            languageCode = "en",
            nativeDisplayName = "English",
            shortPillCode = "EN",
            layoutId = KeyboardLayoutId.QWERTY,
            isRtl = false,
            isNonLatinScript = false,
            phoneticHintsDefaultOn = false,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "space",
            returnLabel = "return",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", "?", "!", "'", "-"),
            letterRows =
                latinRows(
                    row0 = "qwertyuiop",
                    row1 = "asdfghjkl",
                    row2 = "zxcvbnm",
                    accents =
                        mapOf(
                            'e' to listOf("é", "è", "ê", "ë", "ē"),
                            'a' to listOf("á", "à", "â", "ä", "ã", "å"),
                            'i' to listOf("í", "ì", "î", "ï"),
                            'o' to listOf("ó", "ò", "ô", "ö", "õ", "ø"),
                            'u' to listOf("ú", "ù", "û", "ü"),
                            'c' to listOf("ç"),
                            'n' to listOf("ñ"),
                            's' to listOf("ß", "ś", "š"),
                        ),
                ),
            transliterationSuggestions = emptyMap(),
            prefixSuggestions = listOf("hello", "morning", "thanks", "tomorrow", "coffee"),
        )

    private fun buildSpanishSpec(): Wave1LayoutSpec =
        Wave1LayoutSpec(
            languageCode = "es",
            nativeDisplayName = "Español",
            shortPillCode = "ES",
            layoutId = KeyboardLayoutId.QWERTY,
            isRtl = false,
            isNonLatinScript = false,
            phoneticHintsDefaultOn = false,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "espacio",
            returnLabel = "intro",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", "¿", "?", "¡", "!"),
            letterRows =
                latinRows(
                    row0 = "qwertyuiop",
                    row1 = "asdfghjklñ",
                    row2 = "zxcvbnm",
                    accents =
                        mapOf(
                            'a' to listOf("á", "à", "ä", "â", "ã"),
                            'e' to listOf("é", "è", "ë", "ê"),
                            'i' to listOf("í", "ï", "ì", "î"),
                            'o' to listOf("ó", "ò", "ö", "ô", "õ"),
                            'u' to listOf("ú", "ü", "ù", "û"),
                            'n' to listOf("ñ", "ń"),
                            'c' to listOf("ç"),
                        ),
                ),
            transliterationSuggestions = emptyMap(),
            prefixSuggestions = listOf("hola", "mañana", "gracias", "café", "buenos"),
        )

    private fun buildFrenchSpec(): Wave1LayoutSpec =
        Wave1LayoutSpec(
            languageCode = "fr",
            nativeDisplayName = "Français",
            shortPillCode = "FR",
            layoutId = KeyboardLayoutId.AZERTY,
            isRtl = false,
            isNonLatinScript = false,
            phoneticHintsDefaultOn = false,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "espace",
            returnLabel = "retour",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", "'", "?", "!", "«", "»"),
            letterRows =
                latinRows(
                    row0 = "azertyuiop",
                    row1 = "qsdfghjklm",
                    row2 = "wxcvbn",
                    accents =
                        mapOf(
                            'e' to listOf("é", "è", "ê", "ë", "œ"),
                            'a' to listOf("à", "â", "æ", "á", "ä"),
                            'i' to listOf("î", "ï", "í", "ì"),
                            'o' to listOf("ô", "œ", "ó", "ò", "ö"),
                            'u' to listOf("ù", "û", "ü", "ú"),
                            'c' to listOf("ç"),
                            'y' to listOf("ÿ"),
                        ),
                ),
            transliterationSuggestions = emptyMap(),
            prefixSuggestions = listOf("bonjour", "merci", "demain", "café", "très"),
        )

    private fun buildGermanSpec(): Wave1LayoutSpec =
        Wave1LayoutSpec(
            languageCode = "de",
            nativeDisplayName = "Deutsch",
            shortPillCode = "DE",
            layoutId = KeyboardLayoutId.QWERTZ,
            isRtl = false,
            isNonLatinScript = false,
            phoneticHintsDefaultOn = false,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "Leerzeichen",
            returnLabel = "Eingabe",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", "?", "!", "-"),
            letterRows =
                latinRows(
                    row0 = "qwertzuiopü",
                    row1 = "asdfghjklöä",
                    row2 = "yxcvbnm",
                    accents =
                        mapOf(
                            's' to listOf("ß", "ś", "š"),
                            'a' to listOf("ä", "á", "à", "â"),
                            'o' to listOf("ö", "ó", "ò", "ô"),
                            'u' to listOf("ü", "ú", "ù", "û"),
                            'e' to listOf("é", "è", "ê", "ë"),
                        ),
                ),
            transliterationSuggestions = emptyMap(),
            prefixSuggestions = listOf("hallo", "danke", "morgen", "schön", "natürlich"),
        )

    private fun buildItalianSpec(): Wave1LayoutSpec =
        Wave1LayoutSpec(
            languageCode = "it",
            nativeDisplayName = "Italiano",
            shortPillCode = "IT",
            layoutId = KeyboardLayoutId.QWERTY,
            isRtl = false,
            isNonLatinScript = false,
            phoneticHintsDefaultOn = false,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "spazio",
            returnLabel = "invio",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", "'", "?", "!"),
            letterRows =
                latinRows(
                    row0 = "qwertyuiop",
                    row1 = "asdfghjkl",
                    row2 = "zxcvbnm",
                    accents =
                        mapOf(
                            'e' to listOf("è", "é", "ê", "ë"),
                            'a' to listOf("à", "á", "â", "ä"),
                            'i' to listOf("ì", "í", "î", "ï"),
                            'o' to listOf("ò", "ó", "ô", "ö"),
                            'u' to listOf("ù", "ú", "û", "ü"),
                        ),
                ),
            transliterationSuggestions = emptyMap(),
            prefixSuggestions = listOf("ciao", "grazie", "domani", "caffè", "buongiorno"),
        )

    private fun buildPortugueseSpec(): Wave1LayoutSpec =
        Wave1LayoutSpec(
            languageCode = "pt",
            nativeDisplayName = "Português",
            shortPillCode = "PT",
            layoutId = KeyboardLayoutId.QWERTY,
            isRtl = false,
            isNonLatinScript = false,
            phoneticHintsDefaultOn = false,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "espaço",
            returnLabel = "retorno",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", "?", "!", "-"),
            letterRows =
                latinRows(
                    row0 = "qwertyuiop",
                    row1 = "asdfghjklç",
                    row2 = "zxcvbnm",
                    accents =
                        mapOf(
                            'a' to listOf("ã", "á", "à", "â", "ä"),
                            'e' to listOf("é", "ê", "è", "ë"),
                            'i' to listOf("í", "ì", "î", "ï"),
                            'o' to listOf("õ", "ó", "ô", "ò", "ö"),
                            'u' to listOf("ú", "ü", "ù", "û"),
                            'c' to listOf("ç"),
                        ),
                ),
            transliterationSuggestions = emptyMap(),
            prefixSuggestions = listOf("olá", "obrigado", "amanhã", "café", "coração"),
        )

    private fun buildSwahiliSpec(): Wave1LayoutSpec =
        Wave1LayoutSpec(
            languageCode = "sw",
            nativeDisplayName = "Kiswahili",
            shortPillCode = "SW",
            layoutId = KeyboardLayoutId.QWERTY,
            isRtl = false,
            isNonLatinScript = false,
            phoneticHintsDefaultOn = false,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "nafasi",
            returnLabel = "ingiza",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", "'", "?", "!"),
            letterRows =
                latinRows(
                    row0 = "qwertyuiop",
                    row1 = "asdfghjkl",
                    row2 = "zxcvbnm",
                    accents =
                        mapOf(
                            'n' to listOf("ng'", "ñ"),
                            'a' to listOf("á", "à"),
                            'e' to listOf("é", "è"),
                            'i' to listOf("í"),
                            'o' to listOf("ó"),
                            'u' to listOf("ú"),
                        ),
                ),
            transliterationSuggestions = emptyMap(),
            prefixSuggestions = listOf("habari", "asante", "karibu", "kesho", "rafiki"),
        )

    private fun buildRussianSpec(): Wave1LayoutSpec {
        val r0 =
            listOf(
                charKey("й", "Й", "y"),
                charKey("ц", "Ц", "ts"),
                charKey("у", "У", "u"),
                charKey("к", "К", "k"),
                charKey("е", "Е", "ye", listOf("ё")),
                charKey("н", "Н", "n"),
                charKey("г", "Г", "g"),
                charKey("ш", "Ш", "sh"),
                charKey("щ", "Щ", "shch"),
                charKey("з", "З", "z"),
                charKey("х", "Х", "kh", listOf("ъ")),
            )
        val r1 =
            listOf(
                charKey("ф", "Ф", "f"),
                charKey("ы", "Ы", "y"),
                charKey("в", "В", "v"),
                charKey("а", "А", "a"),
                charKey("п", "П", "p"),
                charKey("р", "Р", "r"),
                charKey("о", "О", "o"),
                charKey("л", "Л", "l"),
                charKey("д", "Д", "d"),
                charKey("ж", "Ж", "zh"),
                charKey("э", "Э", "e"),
            )
        val r2 =
            listOf(
                charKey("я", "Я", "ya"),
                charKey("ч", "Ч", "ch"),
                charKey("с", "С", "s"),
                charKey("м", "М", "m"),
                charKey("и", "И", "i"),
                charKey("т", "Т", "t"),
                charKey("ь", "Ь", "'", listOf("ъ")),
                charKey("б", "Б", "b"),
                charKey("ю", "Ю", "yu"),
            )
        return Wave1LayoutSpec(
            languageCode = "ru",
            nativeDisplayName = "Русский",
            shortPillCode = "RU",
            layoutId = KeyboardLayoutId.QWERTY,
            isRtl = false,
            isNonLatinScript = true,
            phoneticHintsDefaultOn = true,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "пробел",
            returnLabel = "ввод",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", "?", "!", "—"),
            letterRows = listOf(r0, r1, r2),
            transliterationSuggestions =
                mapOf(
                    "privet" to listOf("привет", "приветик"),
                    "spasibo" to listOf("спасибо", "пожалуйста"),
                    "khorosho" to listOf("хорошо"),
                    "zavtra" to listOf("завтра"),
                ),
            prefixSuggestions = listOf("привет", "спасибо", "хорошо", "завтра", "сегодня"),
        )
    }

    private fun buildGreekSpec(): Wave1LayoutSpec {
        val r0 =
            listOf(
                charKey("ς", "Σ", "s", listOf(";")),
                charKey("ε", "Ε", "e", listOf("έ")),
                charKey("ρ", "Ρ", "r"),
                charKey("τ", "Τ", "t"),
                charKey("υ", "Υ", "y", listOf("ύ", "ϋ", "ΰ")),
                charKey("θ", "Θ", "th"),
                charKey("ι", "Ι", "i", listOf("ί", "ϊ", "ΐ")),
                charKey("ο", "Ο", "o", listOf("ό")),
                charKey("π", "Π", "p"),
            )
        val r1 =
            listOf(
                charKey("α", "Α", "a", listOf("ά")),
                charKey("σ", "Σ", "s"),
                charKey("δ", "Δ", "d"),
                charKey("φ", "Φ", "f"),
                charKey("γ", "Γ", "g"),
                charKey("η", "Η", "i", listOf("ή")),
                charKey("ξ", "Ξ", "ks"),
                charKey("κ", "Κ", "k"),
                charKey("λ", "Λ", "l"),
            )
        val r2 =
            listOf(
                charKey("ζ", "Ζ", "z"),
                charKey("χ", "Χ", "ch"),
                charKey("ψ", "Ψ", "ps"),
                charKey("ω", "Ω", "o", listOf("ώ")),
                charKey("β", "Β", "v"),
                charKey("ν", "Ν", "n"),
                charKey("μ", "Μ", "m"),
            )
        return Wave1LayoutSpec(
            languageCode = "el",
            nativeDisplayName = "Ελληνικά",
            shortPillCode = "EL",
            layoutId = KeyboardLayoutId.QWERTY,
            isRtl = false,
            isNonLatinScript = true,
            phoneticHintsDefaultOn = true,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "διάστημα",
            returnLabel = "εισαγωγή",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", ";", "!", "·"),
            letterRows = listOf(r0, r1, r2),
            transliterationSuggestions =
                mapOf(
                    "kalimera" to listOf("καλημέρα"),
                    "efxaristo" to listOf("ευχαριστώ"),
                    "parakalo" to listOf("παρακαλώ"),
                ),
            prefixSuggestions = listOf("καλημέρα", "ευχαριστώ", "παρακαλώ", "αύριο", "ωραία"),
        )
    }

    private fun buildArabicSpec(): Wave1LayoutSpec {
        val r0 =
            listOf(
                charKey("ض", "َ", "d", listOf("َ")),
                charKey("ص", "ً", "s", listOf("ً")),
                charKey("ث", "ُ", "th", listOf("ُ")),
                charKey("ق", "ٌ", "q", listOf("ٌ")),
                charKey("ف", "ﻹ", "f", listOf("ڤ")),
                charKey("غ", "إ", "gh"),
                charKey("ع", "‘", "'a"),
                charKey("ه", "÷", "h", listOf("ة")),
                charKey("خ", "×", "kh"),
                charKey("ح", "؛", "h"),
                charKey("ج", "<", "j", listOf("چ")),
            )
        val r1 =
            listOf(
                charKey("ش", "ِ", "sh", listOf("ِ")),
                charKey("س", "ٍ", "s", listOf("ٍ")),
                charKey("ي", "]", "y", listOf("ئ", "ى")),
                charKey("ب", "[", "b", listOf("پ")),
                charKey("ل", "ﻷ", "l", listOf("لا", "لأ", "لإ", "لآ")),
                charKey("ا", "أ", "a", listOf("أ", "إ", "آ", "ٱ")),
                charKey("ت", "ـ", "t", listOf("ة")),
                charKey("ن", "،", "n"),
                charKey("م", "/", "m"),
                charKey("ك", ":", "k"),
                charKey("ط", "\"", "t"),
            )
        val r2 =
            listOf(
                charKey("ذ", "ّ", "dh", listOf("ّ")),
                charKey("ء", "ْ", "'", listOf("ؤ", "ئ", "ْ")),
                charKey("ر", "{", "r"),
                charKey("ى", "}", "a", listOf("ئ")),
                charKey("ة", "’", "h/t"),
                charKey("و", ",", "w", listOf("ؤ")),
                charKey("ز", ".", "z"),
                charKey("ظ", "؟", "z"),
                charKey("د", ">", "d"),
            )
        return Wave1LayoutSpec(
            languageCode = "ar",
            nativeDisplayName = "العربية",
            shortPillCode = "AR",
            layoutId = KeyboardLayoutId.QWERTY,
            isRtl = true,
            isNonLatinScript = true,
            phoneticHintsDefaultOn = true,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "مسافة",
            returnLabel = "إدخال",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf("،", "؟", "؛", "!"),
            letterRows = listOf(r0, r1, r2),
            transliterationSuggestions =
                mapOf(
                    "marhaba" to listOf("مرحباً", "مرحبا"),
                    "shukran" to listOf("شكراً", "عفواً"),
                    "habibi" to listOf("حبيبي", "أهلاً"),
                    "yalla" to listOf("يلا"),
                ),
            prefixSuggestions = listOf("مرحباً", "شكراً", "أهلاً", "صباح الخير", "إن شاء الله"),
        )
    }

    private fun buildHebrewSpec(): Wave1LayoutSpec {
        val r0 =
            listOf(
                charKey("'", "'", "'", listOf("״", "׳")),
                charKey("ק", "ק", "k"),
                charKey("ר", "ר", "r"),
                charKey("א", "א", "a/'", listOf("אַ", "אָ", "אֶ")),
                charKey("ט", "ט", "t"),
                charKey("ו", "ו", "v/o", listOf("וּ", "וֹ")),
                charKey("ן", "ן", "n"),
                charKey("ם", "ם", "m"),
                charKey("פ", "פ", "p/f"),
            )
        val r1 =
            listOf(
                charKey("ש", "ש", "sh", listOf("שׁ", "שׂ")),
                charKey("ד", "ד", "d"),
                charKey("ג", "ג", "g"),
                charKey("כ", "כ", "k/kh"),
                charKey("ע", "ע", "'a"),
                charKey("י", "י", "y/i"),
                charKey("ח", "ח", "ch"),
                charKey("ל", "ל", "l"),
                charKey("ך", "ך", "kh"),
                charKey("ף", "ף", "f"),
            )
        val r2 =
            listOf(
                charKey("ז", "ז", "z"),
                charKey("ס", "ס", "s"),
                charKey("ב", "ב", "b/v"),
                charKey("ה", "ה", "h"),
                charKey("נ", "נ", "n"),
                charKey("מ", "מ", "m"),
                charKey("צ", "צ", "ts"),
                charKey("ת", "ת", "t"),
                charKey("ץ", "ץ", "ts"),
            )
        return Wave1LayoutSpec(
            languageCode = "he",
            nativeDisplayName = "עברית",
            shortPillCode = "HE",
            layoutId = KeyboardLayoutId.QWERTY,
            isRtl = true,
            isNonLatinScript = true,
            phoneticHintsDefaultOn = true,
            usesHangulJamoAutomaton = false,
            spacebarLabel = "רווח",
            returnLabel = "אנטר",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", "?", "!", "״", "׳"),
            letterRows = listOf(r0, r1, r2),
            transliterationSuggestions =
                mapOf(
                    "shalom" to listOf("שלום"),
                    "toda" to listOf("תודה"),
                    "bevakasha" to listOf("בבקשה"),
                ),
            prefixSuggestions = listOf("שלום", "תודה", "בבקשה", "בוקר טוב", "מחר"),
        )
    }

    private fun buildKoreanSpec(): Wave1LayoutSpec {
        val r0 =
            listOf(
                charKey("ㅂ", "ㅃ", "b/p", listOf("ㅃ")),
                charKey("ㅈ", "ㅉ", "j", listOf("ㅉ")),
                charKey("ㄷ", "ㄸ", "d/t", listOf("ㄸ")),
                charKey("ㄱ", "ㄲ", "g/k", listOf("ㄲ")),
                charKey("ㅅ", "ㅆ", "s", listOf("ㅆ")),
                charKey("ㅛ", "ㅛ", "yo"),
                charKey("ㅕ", "ㅕ", "yeo"),
                charKey("ㅑ", "ㅑ", "ya"),
                charKey("ㅐ", "ㅒ", "ae", listOf("ㅒ")),
                charKey("ㅔ", "ㅖ", "e", listOf("ㅖ")),
            )
        val r1 =
            listOf(
                charKey("ㅁ", "ㅁ", "m"),
                charKey("ㄴ", "ㄴ", "n"),
                charKey("ㅇ", "ㅇ", "ng/-"),
                charKey("ㄹ", "ㄹ", "r/l"),
                charKey("ㅎ", "ㅎ", "h"),
                charKey("ㅗ", "ㅗ", "o"),
                charKey("ㅓ", "ㅓ", "eo"),
                charKey("ㅏ", "ㅏ", "a"),
                charKey("ㅣ", "ㅣ", "i"),
            )
        val r2 =
            listOf(
                charKey("ㅋ", "ㅋ", "k"),
                charKey("ㅌ", "ㅌ", "t"),
                charKey("ㅊ", "ㅊ", "ch"),
                charKey("ㅍ", "ㅍ", "p"),
                charKey("ㅠ", "ㅠ", "yu"),
                charKey("ㅜ", "ㅜ", "u"),
                charKey("ㅡ", "ㅡ", "eu"),
            )
        return Wave1LayoutSpec(
            languageCode = "ko",
            nativeDisplayName = "한국어",
            shortPillCode = "KO",
            layoutId = KeyboardLayoutId.QWERTY,
            isRtl = false,
            isNonLatinScript = true,
            phoneticHintsDefaultOn = true,
            usesHangulJamoAutomaton = true,
            spacebarLabel = "간격",
            returnLabel = "입력",
            primaryPunctuation = ".",
            secondaryPunctuationVariants = listOf(",", "?", "!", "~"),
            letterRows = listOf(r0, r1, r2),
            transliterationSuggestions =
                mapOf(
                    "annyeong" to listOf("안녕하세요", "안녕"),
                    "gamsahamnida" to listOf("감사합니다", "고마워요"),
                    "gwaenchana" to listOf("괜찮아요"),
                ),
            prefixSuggestions = listOf("안녕하세요", "감사합니다", "좋아요", "내일 봐요", "괜찮아요"),
        )
    }
}
