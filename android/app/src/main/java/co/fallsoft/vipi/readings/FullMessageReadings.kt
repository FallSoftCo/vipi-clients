package co.fallsoft.vipi.readings

import android.content.Context
import android.icu.text.Transliterator
import co.fallsoft.vipi.speech.MessageSpeech
import co.fallsoft.vipi.speech.PlayingWord
import kotlinx.coroutines.CancellationException

internal enum class FullMessageReadingStatus {
    NOT_NEEDED,
    AVAILABLE,
    UNAVAILABLE,
}

internal enum class FullMessageReadingFailure {
    INPUT_LIMIT,
    OUTPUT_LIMIT,
    UNRESOLVED,
    UNSUPPORTED,
    PRODUCER_FAILURE,
}

/** Display metadata, independent of complete translation and native speech. */
internal data class FullMessageReading(
    val status: FullMessageReadingStatus,
    val text: String? = null,
    val failure: FullMessageReadingFailure? = null,
) {
    init {
        require(
            when (status) {
                FullMessageReadingStatus.NOT_NEEDED -> text == null && failure == null
                FullMessageReadingStatus.AVAILABLE -> !text.isNullOrBlank() && failure == null
                FullMessageReadingStatus.UNAVAILABLE -> text == null && failure != null
            }
        )
    }

    companion object {
        fun notNeeded() = FullMessageReading(FullMessageReadingStatus.NOT_NEEDED)

        fun available(text: String) = FullMessageReading(FullMessageReadingStatus.AVAILABLE, text)

        fun unavailable(reason: FullMessageReadingFailure) =
            FullMessageReading(FullMessageReadingStatus.UNAVAILABLE, failure = reason)
    }
}

/**
 * Live reading only. No source detection, phrase overrides or translation gate. Native practice
 * text remains audio authority; authored original remains copy authority.
 */
internal object FullMessageReadings {
    internal val scriptTransforms =
        mapOf(
            "be" to "Belarusian-Latin/BGN",
            "bg" to "Bulgarian-Latin/BGN",
            "mk" to "Macedonian-Latin/BGN",
            "ru" to "Russian-Latin/BGN",
            "sr" to "Serbian-Latin/BGN",
            "uk" to "Ukrainian-Latin/BGN",
            "bn" to "Bengali-Latin",
            "el" to "Greek-Latin/BGN",
            "gu" to "Gujarati-Latin",
            "hi" to "Devanagari-Latin",
            "mr" to "Devanagari-Latin",
            "ka" to "Georgian-Latin",
            "kn" to "Kannada-Latin",
            "ml" to "Malayalam-Latin",
            "ta" to "Tamil-Latin",
            "te" to "Telugu-Latin",
            "ug" to "Arabic-Latin; Latin-ASCII",
        )
    private val dedicatedReaders = setOf("ar", "fa", "he", "ja", "ko", "th", "ur", "zh")

    fun supports(language: String) = language in dedicatedReaders || language in scriptTransforms

    fun policy(language: String): String =
        listOf(
                "full-message-readings-6:indo-aryan-schwa-2:${ArabicReadings.POLICY}:lex-1:script-fixes-1:status-1:full-text-65536:kana-65536:ja-native-span-16384:reading-720896",
                language,
                when (language) {
                    "zh" -> "${ChineseReadings.POLICY}:${ChineseReadings.DATA_SHA256}"
                    "ar" -> "${ArabicReadings.POLICY}:${ArabicReadings.DATA_SHA256}"
                    in LexiconReadings.supportedLanguages -> LexiconReadings.policyFor(language)
                    else -> "native-reader-1"
                },
                android.os.Build.VERSION.SDK_INT.toString(),
                android.os.Build.VERSION.INCREMENTAL,
            )
            .joinToString(":")

    private var chinese: ChineseReadings? = null
    private var arabic: ArabicReadings? = null
    private val lexicons = mutableMapOf<String, LexiconReadings>()

    @Synchronized
    private fun lexicon(context: Context, language: String): LexiconReadings {
        lexicons[language]?.let {
            return it
        }
        val stem = LexiconReadings.resourceStem(language)
        val loaded =
            runCatching {
                context.assets.open("readings/$stem.tsv").use {
                    LexiconReadings.fromTsvStream(language, it)
                }
            }
                .getOrNull()
                ?: runCatching {
                    context.assets.open("readings/$stem.tsv.gz").use {
                        LexiconReadings.fromGzipStream(language, it)
                    }
                }
                    .getOrNull()
                ?: LexiconReadings.fromClasspath(language)
                ?: LexiconReadings.empty(language)
        lexicons[language] = loaded
        return loaded
    }

    internal fun thaiWordRanges(slice: String): List<IntRange> {
        if (slice.isEmpty()) return emptyList()
        val iterator =
            android.icu.text.BreakIterator.getWordInstance(java.util.Locale.forLanguageTag("th"))
        iterator.setText(slice)
        val ranges = mutableListOf<IntRange>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != android.icu.text.BreakIterator.DONE) {
            if (end > start) ranges += start until end
            start = end
            end = iterator.next()
        }
        return ranges
    }

    @Synchronized
    private fun chinese(context: Context): ChineseReadings? {
        if (chinese == null)
            chinese =
                runCatching {
                    ChineseReadings(
                        context.assets.open("readings/chinese-ordinary.json").use { it.readBytes() }
                    )
                }
                    .getOrNull()
        return chinese
    }

    @Synchronized
    private fun arabic(context: Context): ArabicReadings {
        if (arabic == null)
            arabic =
                runCatching {
                    // AGP/AAPT2 strips `.gz` and decompresses gzipped assets inside the APK
                    // (matching `scriptcore/indic-lexicon.tsv`), while Robolectric preserves `.gz`.
                    context.assets.open("readings/arabic-vocalized.tsv").use {
                        ArabicReadings.fromTsvStream(it)
                    }
                }
                    .getOrNull()
                    ?: runCatching {
                        context.assets.open("readings/arabic-vocalized.tsv.gz").use {
                            ArabicReadings.fromGzipStream(it)
                        }
                    }
                        .getOrNull()
                    ?: ArabicReadings.fromClasspath()
                    ?: ArabicReadings.empty()
        return arabic!!
    }

    internal fun chineseReadings(context: Context): ChineseReadings? = chinese(context)

    internal fun arabicReadings(context: Context): ArabicReadings = arabic(context)

    // Generic literal protection only; these ranges never authorize or prevent
    // translation. Actual @ anchors avoid rescanning long non-email identifiers.
    private val literals =
        Regex(
            "```[\\s\\S]*?(?:```|$)|`[^`\\r\\n]*(?:`|$)|(?i:https?://|www\\.)[^\\s<>\\\"「」『』，。！？；、]+"
        )
    private val email =
        Regex("[\\p{L}\\p{N}\\p{M}_.+%-]+@[\\p{L}\\p{N}\\p{M}_.-]+\\.[\\p{L}\\p{M}]{2,}")
    private val emailCategories =
        setOf(
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt(),
            Character.LETTER_NUMBER.toInt(),
            Character.OTHER_NUMBER.toInt(),
        )
    private val literalScripts =
        setOf(
            Character.UnicodeScript.LATIN,
            Character.UnicodeScript.COMMON,
            Character.UnicodeScript.INHERITED,
        )

    private fun emailLocal(point: Int) =
        Character.isLetterOrDigit(point) ||
            Character.getType(point) in emailCategories ||
            "_.+%-".any { it.code == point }

    private fun protectedRanges(text: String): List<IntRange> {
        val ranges = literals.findAll(text).map { it.range }.toMutableList()
        for (at in text.indices) if (text[at] == '@') {
            var start = at
            while (start > 0) {
                val point = text.codePointBefore(start)
                if (!emailLocal(point)) break
                start -= Character.charCount(point)
            }
            if (start < at) email.matchAt(text, start)?.let { ranges += it.range }
        }
        return ranges
            .sortedBy { it.first }
            .fold(mutableListOf<IntRange>()) { merged, range ->
                if (merged.isNotEmpty() && range.first <= merged.last().last + 1)
                    merged[merged.lastIndex] =
                        merged.last().first..maxOf(merged.last().last, range.last)
                else merged += range
                merged
            }
    }

    private fun nonLatinLetter(point: Int) =
        Character.isLetter(point) && Character.UnicodeScript.of(point) !in literalScripts

    private enum class ScriptContent {
        LITERAL,
        NON_LATIN,
        MALFORMED,
    }

    private fun scriptContent(text: String, protected: List<IntRange>): ScriptContent {
        var offset = 0
        var range = 0
        var hasBase = false
        var content = ScriptContent.LITERAL
        while (offset < text.length) {
            if (range < protected.size && offset == protected[range].first) {
                offset = protected[range++].last + 1
                hasBase = false
                continue
            }
            val point = text.codePointAt(offset)
            val mark = Character.getType(point) in combiningMarks
            if (
                point == 0xfffd ||
                    point == 0x25cc ||
                    (mark &&
                        !hasBase &&
                        !android.icu.lang.UCharacter.hasBinaryProperty(
                            point,
                            android.icu.lang.UProperty.VARIATION_SELECTOR,
                        ))
            )
                return ScriptContent.MALFORMED
            if (
                nonLatinLetter(point) ||
                    (mark && Character.UnicodeScript.of(point) !in literalScripts)
            )
                content = ScriptContent.NON_LATIN
            if (!mark)
                hasBase =
                    Character.isLetterOrDigit(point) ||
                        Character.getType(point) == Character.OTHER_SYMBOL.toInt()
            offset += Character.charCount(point)
        }
        return content
    }

    private val combiningMarks =
        setOf(
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt(),
        )

    internal fun normalizeForPlatform(slice: String, language: String?): String =
        when (language) {
            "bg" -> slice.replace('\u040D', '\u0418').replace('\u045D', '\u0438')
            "mk" ->
                slice
                    .replace('\u040D', '\u0418')
                    .replace('\u045D', '\u0438')
                    .replace('\u0400', '\u0415')
                    .replace('\u0450', '\u0435')
            "ka" ->
                buildString(slice.length) {
                    for (ch in slice) {
                        if (ch in '\u1C90'..'\u1CBA') append((ch.code - 0x1C90 + 0x10D0).toChar())
                        else append(ch)
                    }
                }
            else -> slice
        }

    internal fun sanitizePlatformOutput(output: String, language: String?): String =
        when (language) {
            "ml" ->
                output
                    .replace("\u0D7F", "k")
                    .replace("\u0D54", "m")
                    .replace("\u0D55", "y")
                    .replace("\u0D56", "l")
                    .replace("\u0D3D", "")
            "ta" -> output.replace("\u0BD0", "om")
            "te" -> output.replace("\u0C3D", "").replace("\u0C58", "ts").replace("\u0C59", "dz")
            "kn" -> output.replace("\u0CDD", "n")
            else -> output
        }

    private fun platform(
        text: String,
        id: String,
        protected: List<IntRange>,
        language: String? = null,
    ): String {
        val converter = Transliterator.getInstance(id)
        fun convertSlice(slice: String): String {
            val normalized = normalizeForPlatform(slice, language)
            val base = converter.transliterate(normalized)
            return sanitizePlatformOutput(base, language)
        }
        val output = StringBuilder()
        var offset = 0
        for (range in protected) {
            output.append(convertSlice(text.substring(offset, range.first)))
            output.append(text, range.first, range.last + 1)
            offset = range.last + 1
        }
        output.append(convertSlice(text.substring(offset)))
        return output.toString()
    }

    private fun uyghur(text: String, protected: List<IntRange>): String {
        fun convertSlice(slice: String): String {
            val uly = UyghurReadings.resolve(slice).reading
            return if (UyghurReadings.containsRemainingArabicLetters(uly)) {
                Transliterator.getInstance(scriptTransforms.getValue("ug")).transliterate(uly)
            } else {
                uly
            }
        }
        val output = StringBuilder()
        var offset = 0
        for (range in protected) {
            output.append(convertSlice(text.substring(offset, range.first)))
            output.append(text, range.first, range.last + 1)
            offset = range.last + 1
        }
        output.append(convertSlice(text.substring(offset)))
        return output.toString()
    }

    private fun indoAryan(text: String, language: String, protected: List<IntRange>): String =
        IndoAryanReadings.resolve(text, language).reading

    private fun complete(text: String?): FullMessageReading =
        when {
            text.isNullOrBlank() ->
                FullMessageReading.unavailable(FullMessageReadingFailure.UNRESOLVED)
            text.length > FullReadingLimits.MAX_READING_UTF16 ->
                FullMessageReading.unavailable(FullMessageReadingFailure.OUTPUT_LIMIT)
            scriptContent(text, protectedRanges(text)) != ScriptContent.LITERAL ->
                FullMessageReading.unavailable(FullMessageReadingFailure.UNRESOLVED)
            else -> FullMessageReading.available(text)
        }

    /**
     * Convert each spoken word with the same transform as the display. Compare the assembled
     * spelling below before accepting any offsets, since a transform can depend on context.
     */
    private fun platformAlignment(text: String, language: String): List<Pair<IntRange, String>> {
        val transform = scriptTransforms[language] ?: return emptyList()
        val converter = Transliterator.getInstance(transform)
        val literals = protectedRanges(text)
        val words =
            android.icu.text.BreakIterator.getWordInstance(
                java.util.Locale.forLanguageTag(language)
            )
        words.setText(text)
        return buildList {
            var offset = 0
            var literalIndex = 0
            while (offset < text.length) {
                val literal = literals.getOrNull(literalIndex)
                val end: Int
                val rendered: String
                if (literal != null && offset == literal.first) {
                    end = literal.last + 1
                    rendered = text.substring(offset, end)
                    literalIndex++
                } else {
                    end = minOf(words.following(offset), literal?.first ?: text.length)
                    val normalized = normalizeForPlatform(text.substring(offset, end), language)
                    val base = converter.transliterate(normalized)
                    rendered = sanitizePlatformOutput(base, language)
                }
                add((offset until end) to rendered)
                offset = end
            }
        }
    }

    fun spokenAlignment(
        context: Context,
        text: String,
        displayed: String,
        language: String,
    ): List<PlayingWord> {
        if (text == displayed)
            return MessageSpeech.lexicalRanges(text, language).map { PlayingWord(it, it) }
        val pieces: List<Pair<IntRange, String>> =
            when (language) {
                "zh" ->
                    chinese(context)?.resolve(text)?.pieces.orEmpty().map {
                        (it.startUTF16 until it.endUTF16) to it.reading
                    }
                "ja" ->
                    JapaneseReadings.read(text).pieces.map { (it.start until it.end) to it.value }
                "ko" ->
                    KoreanReadings.resolve(text).pieces.map {
                        (it.startUTF16 until it.endUTF16) to it.rendered
                    }
                "ar" ->
                    arabic(context).resolve(text).pieces.map {
                        (it.startUTF16 until it.endUTF16) to it.rendered
                    }
                in LexiconReadings.supportedLanguages ->
                    lexicon(context, language)
                        .resolve(text, if (language == "th") ::thaiWordRanges else null)
                        .pieces
                        .map { (it.startUTF16 until it.endUTF16) to it.rendered }
                "ug" ->
                    UyghurReadings.resolve(text).pieces.map {
                        (it.startUTF16 until it.endUTF16) to it.rendered
                    }
                in IndoAryanReadings.supportedLanguages ->
                    IndoAryanReadings.resolve(text, language).pieces.map {
                        (it.startUTF16 until it.endUTF16) to it.rendered
                    }
                else -> platformAlignment(text, language)
            }
        val result = mutableListOf<PlayingWord>()
        var cursor = 0
        for ((source, spelling) in pieces) {
            if (spelling.isEmpty()) continue
            while (
                !displayed.startsWith(spelling, cursor) &&
                    cursor < displayed.length &&
                    (displayed[cursor] == ' ' || displayed[cursor] == '\'')
            ) cursor++
            if (!displayed.startsWith(spelling, cursor)) return emptyList()
            result += PlayingWord(source, cursor until cursor + spelling.length)
            cursor += spelling.length
        }
        return if (cursor == displayed.length) result else emptyList()
    }

    fun read(context: Context, text: String, language: String): FullMessageReading {
        val protected = protectedRanges(text)
        when (scriptContent(text, protected)) {
            ScriptContent.LITERAL -> return FullMessageReading.notNeeded()
            ScriptContent.MALFORMED ->
                return FullMessageReading.unavailable(FullMessageReadingFailure.UNRESOLVED)
            ScriptContent.NON_LATIN -> Unit
        }
        if (!supports(language))
            return FullMessageReading.unavailable(FullMessageReadingFailure.UNSUPPORTED)
        if (text.length > FullReadingLimits.MAX_TEXT_UTF16)
            return FullMessageReading.unavailable(FullMessageReadingFailure.INPUT_LIMIT)
        return try {
            when (language) {
                "ja" -> {
                    val result = JapaneseReadings.read(text)
                    when {
                        JapaneseReadings.Issue.INPUT_LIMIT in result.issues ->
                            FullMessageReading.unavailable(FullMessageReadingFailure.INPUT_LIMIT)
                        JapaneseReadings.Issue.OUTPUT_LIMIT in result.issues ->
                            FullMessageReading.unavailable(FullMessageReadingFailure.OUTPUT_LIMIT)
                        JapaneseReadings.Issue.UNSUPPORTED_API in result.issues ->
                            FullMessageReading.unavailable(FullMessageReadingFailure.UNSUPPORTED)
                        result.issues.isNotEmpty() ->
                            FullMessageReading.unavailable(FullMessageReadingFailure.UNRESOLVED)
                        else -> complete(result.reading)
                    }
                }
                "ko" -> {
                    val result = KoreanReadings.resolve(text)
                    when {
                        "input_length" in result.issues ->
                            FullMessageReading.unavailable(FullMessageReadingFailure.INPUT_LIMIT)
                        "output_length" in result.issues ->
                            FullMessageReading.unavailable(FullMessageReadingFailure.OUTPUT_LIMIT)
                        result.issues.isNotEmpty() ->
                            FullMessageReading.unavailable(FullMessageReadingFailure.UNRESOLVED)
                        else -> complete(result.reading)
                    }
                }
                "zh" ->
                    complete(
                        chinese(context)?.resolve(text)?.reading
                            ?: platform(text, "Han-Latin", protected)
                    )
                "ar" -> complete(arabic(context).resolve(text).reading)
                in LexiconReadings.supportedLanguages ->
                    complete(readLexicon(context, text, language))
                "ug" -> complete(uyghur(text, protected))
                in IndoAryanReadings.supportedLanguages ->
                    complete(indoAryan(text, language, protected))
                else ->
                    complete(
                        platform(text, scriptTransforms.getValue(language), protected, language)
                    )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            FullMessageReading.unavailable(FullMessageReadingFailure.PRODUCER_FAILURE)
        }
    }

    private fun readLexicon(context: Context, text: String, language: String): String =
        lexicon(context, language)
            .resolve(text, if (language == "th") ::thaiWordRanges else null)
            .reading
}
