package co.fallsoft.vipi.readings

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Shared deterministic offline reading-lexicon resolver for Thai (`th`), Persian (`fa`), Urdu
 * (`ur`), and Hebrew (`he`).
 *
 * Uses pure Zero-GPL lexicons under `data/readings/{thai,persian,urdu,hebrew}-reading.tsv.gz`,
 * keeps exact UTF-16 [Piece] offsets for tap-to-speak highlighting, preserves URLs/emails/code
 * verbatim, and guarantees zero ISO-233/259/11940 or dotted-circle (`◌`) artifacts.
 */
class LexiconReadings
private constructor(
    val language: String,
    private val exactLexicon: Map<String, String>,
    private val foldedLexicon: Map<String, String>,
) {
    data class Piece(
        val startUTF16: Int,
        val endUTF16: Int,
        val source: String,
        val rendered: String,
    )

    data class Result(val reading: String, val pieces: List<Piece>)

    val entryCount: Int
        get() = exactLexicon.size

    fun resolve(
        text: String,
        thaiWordRanges: ((String) -> List<IntRange>)? = null,
    ): Result {
        if (text.isEmpty()) return Result("", emptyList())
        val protected = protectedRanges(text)
        val pieces = mutableListOf<Piece>()
        val out = StringBuilder(text.length * 2)
        var offset = 0
        for (range in protected) {
            if (range.first > offset) {
                resolveSlice(text, offset, range.first, thaiWordRanges, pieces, out)
            }
            val start = maxOf(offset, range.first)
            val end = range.last + 1
            if (end > start) {
                val literal = text.substring(start, end)
                pieces += Piece(start, end, literal, literal)
                out.append(literal)
                offset = end
            }
        }
        if (offset < text.length) {
            resolveSlice(text, offset, text.length, thaiWordRanges, pieces, out)
        }
        return Result(out.toString(), pieces)
    }

    private fun resolveSlice(
        text: String,
        sliceStart: Int,
        sliceEnd: Int,
        thaiWordRanges: ((String) -> List<IntRange>)?,
        pieces: MutableList<Piece>,
        out: StringBuilder,
    ) {
        when (language) {
            "th" -> resolveThaiSlice(text, sliceStart, sliceEnd, thaiWordRanges, pieces, out)
            "fa" -> resolvePersianOrUrduSlice(text, sliceStart, sliceEnd, false, pieces, out)
            "ur" -> resolvePersianOrUrduSlice(text, sliceStart, sliceEnd, true, pieces, out)
            "he" -> resolveHebrewSlice(text, sliceStart, sliceEnd, pieces, out)
            else -> {
                val raw = text.substring(sliceStart, sliceEnd)
                pieces += Piece(sliceStart, sliceEnd, raw, raw)
                out.append(raw)
            }
        }
    }

    // ---- Thai (th) ----

    private fun resolveThaiSlice(
        text: String,
        sliceStart: Int,
        sliceEnd: Int,
        thaiWordRanges: ((String) -> List<IntRange>)?,
        pieces: MutableList<Piece>,
        out: StringBuilder,
    ) {
        val slice = text.substring(sliceStart, sliceEnd)
        val ranges = thaiWordRanges?.invoke(slice) ?: defaultThaiRanges(slice)
        var cursor = 0
        var lastThaiReading: String? = null
        var lastPieceWasThaiWord = false

        fun emitLiteral(start: Int, end: Int) {
            if (end <= start) return
            val raw = slice.substring(start, end)
            val mapped = mapThaiDigits(raw)
            pieces += Piece(sliceStart + start, sliceStart + end, raw, mapped)
            out.append(mapped)
            if (raw.any { !it.isWhitespace() }) {
                lastPieceWasThaiWord = false
            }
        }

        for (range in ranges) {
            val start = maxOf(cursor, range.first)
            val end = minOf(slice.length, range.last + 1)
            if (end <= start) continue
            if (start > cursor) emitLiteral(cursor, start)
            val token = slice.substring(start, end)
            val hasThaiLetter = token.any(::isThaiLetter)
            val isMaiyamokOnly = token.isNotEmpty() && token.all { it == MAIYAMOK }
            when {
                isMaiyamokOnly -> {
                    val repeated =
                        lastThaiReading?.let { prev ->
                            List(token.length) { prev }.joinToString(" ")
                        } ?: ""
                    if (repeated.isNotEmpty() && out.isNotEmpty() && endsWithWordChar(out)) {
                        out.append(' ')
                    }
                    pieces += Piece(sliceStart + start, sliceStart + end, token, repeated)
                    out.append(repeated)
                    if (repeated.isNotEmpty()) lastPieceWasThaiWord = true
                }
                hasThaiLetter -> {
                    val rendered = renderThaiWordWithMaiyamok(token)
                    if (
                        lastPieceWasThaiWord &&
                            rendered.isNotEmpty() &&
                            out.isNotEmpty() &&
                            endsWithWordChar(out)
                    ) {
                        out.append(' ')
                    }
                    pieces += Piece(sliceStart + start, sliceStart + end, token, rendered)
                    out.append(rendered)
                    if (rendered.isNotEmpty()) {
                        lastThaiReading = lookupThaiToken(token.trimEnd(MAIYAMOK))
                        lastPieceWasThaiWord = true
                    }
                }
                else -> emitLiteral(start, end)
            }
            cursor = end
        }
        if (cursor < slice.length) emitLiteral(cursor, slice.length)
    }

    private fun renderThaiWordWithMaiyamok(token: String): String {
        val trailingRepeat = token.takeLastWhile { it == MAIYAMOK }.length
        val core = if (trailingRepeat > 0) token.dropLast(trailingRepeat) else token
        val coreReading = lookupThaiToken(core)
        return if (trailingRepeat > 0 && coreReading.isNotEmpty()) {
            List(trailingRepeat + 1) { coreReading }.joinToString(" ")
        } else {
            coreReading
        }
    }

    private fun defaultThaiRanges(slice: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var i = 0
        while (i < slice.length) {
            if (isThaiLetter(slice[i]) || slice[i] == MAIYAMOK) {
                val runStart = i
                while (i < slice.length && (isThaiLetter(slice[i]) || slice[i] == MAIYAMOK)) i++
                val runEnd = i
                var pos = runStart
                while (pos < runEnd) {
                    if (slice[pos] == MAIYAMOK) {
                        var mEnd = pos
                        while (mEnd < runEnd && slice[mEnd] == MAIYAMOK) mEnd++
                        ranges += pos until mEnd
                        pos = mEnd
                        continue
                    }
                    var matched = 0
                    val maxLen = minOf(24, runEnd - pos)
                    for (len in maxLen downTo 2) {
                        val candidate = slice.substring(pos, pos + len)
                        if (exactLexicon.containsKey(candidate)) {
                            matched = len
                            break
                        }
                    }
                    if (matched > 0) {
                        var end = pos + matched
                        while (end < runEnd && slice[end] == MAIYAMOK) end++
                        ranges += pos until end
                        pos = end
                    } else {
                        var end = pos + 1
                        while (
                            end < runEnd &&
                                slice[end] != MAIYAMOK &&
                                !startsKnownThaiWord(slice, end, runEnd)
                        ) {
                            end++
                        }
                        ranges += pos until end
                        pos = end
                    }
                }
            } else {
                val start = i
                while (i < slice.length && !isThaiLetter(slice[i]) && slice[i] != MAIYAMOK) i++
                ranges += start until i
            }
        }
        return ranges
    }

    private fun startsKnownThaiWord(slice: String, pos: Int, end: Int): Boolean {
        val maxLen = minOf(24, end - pos)
        for (len in maxLen downTo 2) {
            if (exactLexicon.containsKey(slice.substring(pos, pos + len))) return true
        }
        return false
    }

    private fun lookupThaiToken(raw: String): String {
        val clean = raw.filter(::isThaiLetter)
        if (clean.isEmpty()) return ""
        exactLexicon[clean]?.let {
            return it
        }
        // Greedy longest-match split into lexicon fragments for rare compound tokens.
        val parts = mutableListOf<String>()
        var pos = 0
        while (pos < clean.length) {
            var matched = 0
            val maxLen = minOf(24, clean.length - pos)
            for (len in maxLen downTo 2) {
                val sub = clean.substring(pos, pos + len)
                if (exactLexicon.containsKey(sub)) {
                    parts += exactLexicon.getValue(sub)
                    matched = len
                    break
                }
            }
            if (matched > 0) {
                pos += matched
            } else {
                val ch = clean[pos]
                exactLexicon[ch.toString()]?.let { parts += it }
                    ?: THAI_FALLBACK[ch]?.let { if (it.isNotEmpty()) parts += it }
                pos++
            }
        }
        return parts.joinToString("")
    }

    // ---- Persian (fa) & Urdu (ur) ----

    private fun resolvePersianOrUrduSlice(
        text: String,
        sliceStart: Int,
        sliceEnd: Int,
        isUrdu: Boolean,
        pieces: MutableList<Piece>,
        out: StringBuilder,
    ) {
        var i = sliceStart
        while (i < sliceEnd) {
            val ch = text[i]
            if (isPersoArabicWordChar(ch)) {
                val start = i
                i++
                while (
                    i < sliceEnd &&
                        (isPersoArabicWordChar(text[i]) ||
                            isPersoArabicMarkOrTatweel(text[i]) ||
                            text[i] == ZWNJ)
                ) {
                    i++
                }
                val raw = text.substring(start, i)
                val rendered = if (isUrdu) resolveUrduWord(raw) else resolvePersianWord(raw)
                pieces += Piece(start, i, raw, rendered)
                out.append(rendered)
            } else if (isPersoArabicMarkOrTatweel(ch) || ch == ZWNJ) {
                val start = i
                while (i < sliceEnd && (isPersoArabicMarkOrTatweel(text[i]) || text[i] == ZWNJ)) {
                    i++
                }
                pieces += Piece(start, i, text.substring(start, i), "")
            } else {
                val start = i
                val literal = StringBuilder()
                while (
                    i < sliceEnd &&
                        !isPersoArabicWordChar(text[i]) &&
                        !isPersoArabicMarkOrTatweel(text[i]) &&
                        text[i] != ZWNJ
                ) {
                    literal.append(mapPersoArabicPunctOrDigit(text[i]))
                    i++
                }
                val rendered = literal.toString()
                pieces += Piece(start, i, text.substring(start, i), rendered)
                out.append(rendered)
            }
        }
    }

    private fun normalizePersian(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                '\u064A',
                '\u0649' -> sb.append('\u06CC')
                '\u0643' -> sb.append('\u06A9')
                '\u0629',
                '\u06C1' -> sb.append('\u0647')
                '\u06C0' -> sb.append("\u0647\u200C\u06CC")
                '\u0640' -> Unit
                in '\u064B'..'\u065F',
                '\u0670' -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim(ZWNJ)
    }

    private fun resolvePersianWord(raw: String): String {
        val norm = normalizePersian(raw)
        if (norm.isEmpty()) return ""
        exactLexicon[norm]?.let {
            return it
        }
        val noZwnj = norm.replace(ZWNJ.toString(), "")
        exactLexicon[noZwnj]?.let {
            return it
        }
        foldedLexicon[noZwnj]?.let {
            return it
        }
        for ((prefix, roman) in PERSIAN_PROCLITICS) {
            if (norm.startsWith(prefix)) {
                val stem = norm.substring(prefix.length).trim(ZWNJ)
                if (stem.length >= 2) {
                    val stemReading =
                        exactLexicon[stem]
                            ?: exactLexicon[stem.replace(ZWNJ.toString(), "")]
                            ?: foldedLexicon[stem.replace(ZWNJ.toString(), "")]
                    if (stemReading != null) return roman + stemReading
                }
            }
        }
        if (noZwnj.startsWith('\u0628') && noZwnj.length >= 4) {
            val stem = noZwnj.substring(1)
            (exactLexicon[stem] ?: foldedLexicon[stem])?.let {
                return "be$it"
            }
        }
        return fallbackPersoArabic(noZwnj, isUrdu = false)
    }

    private fun normalizeUrdu(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                '\u064A',
                '\u0649' -> sb.append('\u06CC')
                '\u0643' -> sb.append('\u06A9')
                '\u0647' -> sb.append('\u06C1') // Preserve U+06BE do-chashmee he.
                '\u0629' -> sb.append('\u06C3')
                '\u0640' -> Unit
                in '\u064B'..'\u065F',
                '\u0670' -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim(ZWNJ)
    }

    private fun resolveUrduWord(raw: String): String {
        val norm = normalizeUrdu(raw)
        if (norm.isEmpty()) return ""
        exactLexicon[norm]?.let {
            return it
        }
        val noZwnj = norm.replace(ZWNJ.toString(), "")
        exactLexicon[noZwnj]?.let {
            return it
        }
        foldedLexicon[noZwnj]?.let {
            return it
        }
        return fallbackPersoArabic(noZwnj, isUrdu = true)
    }

    private fun fallbackPersoArabic(word: String, isUrdu: Boolean): String {
        val sb = StringBuilder(word.length * 2)
        var i = 0
        while (i < word.length) {
            val ch = word[i]
            if (isUrdu && i + 1 < word.length && word[i + 1] == '\u06BE') {
                val asp = URDU_ASPIRATES[ch]
                if (asp != null) {
                    sb.append(asp)
                    i += 2
                    continue
                }
            }
            sb.append(if (isUrdu) URDU_FALLBACK[ch] ?: "" else PERSIAN_FALLBACK[ch] ?: "")
            i++
        }
        return sb.toString().ifEmpty { "" }
    }

    // ---- Hebrew (he) ----

    private fun resolveHebrewSlice(
        text: String,
        sliceStart: Int,
        sliceEnd: Int,
        pieces: MutableList<Piece>,
        out: StringBuilder,
    ) {
        var i = sliceStart
        while (i < sliceEnd) {
            val ch = text[i]
            if (isHebrewLetter(ch)) {
                val start = i
                i++
                while (i < sliceEnd && (isHebrewLetter(text[i]) || isHebrewMark(text[i]))) {
                    i++
                }
                val raw = text.substring(start, i)
                val rendered = resolveHebrewWord(raw)
                pieces += Piece(start, i, raw, rendered)
                out.append(rendered)
            } else if (isHebrewMark(ch)) {
                val start = i
                while (i < sliceEnd && isHebrewMark(text[i])) i++
                pieces += Piece(start, i, text.substring(start, i), "")
            } else {
                val start = i
                val literal = StringBuilder()
                while (i < sliceEnd && !isHebrewLetter(text[i]) && !isHebrewMark(text[i])) {
                    literal.append(mapHebrewPunct(text[i]))
                    i++
                }
                val rendered = literal.toString()
                pieces += Piece(start, i, text.substring(start, i), rendered)
                out.append(rendered)
            }
        }
    }

    private fun stripHebrewNiqqud(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (!isHebrewMark(ch)) sb.append(ch)
        }
        return sb.toString()
    }

    private fun resolveHebrewWord(raw: String): String {
        val bare = stripHebrewNiqqud(raw)
        if (bare.isEmpty()) return ""
        exactLexicon[bare]?.let {
            return it
        }
        for ((prefix, roman) in HEBREW_PROCLITICS) {
            if (bare.startsWith(prefix) && bare.length - prefix.length >= 2) {
                val stem = bare.substring(prefix.length)
                if (prefix.length == 1 && stem.length < 3 && stem !in HEBREW_SHORT_STEMS) continue
                exactLexicon[stem]?.let { stemReading ->
                    val sep = if (shouldInsertHebrewGlottal(roman, stem, stemReading)) "'" else ""
                    return roman + sep + stemReading
                }
            }
        }
        return fallbackHebrew(bare)
    }

    private fun shouldInsertHebrewGlottal(
        prefixRoman: String,
        stem: String,
        stemReading: String,
    ): Boolean {
        if (prefixRoman.isEmpty() || stemReading.isEmpty()) return false
        val last = prefixRoman.last()
        val first = stemReading.first()
        val prefixEndsVowel = last in "aeiou"
        val stemStartsVowel = first in "aeiou"
        val stemStartsGuttural = stem.firstOrNull() == '\u05D0' || stem.firstOrNull() == '\u05E2'
        return prefixEndsVowel && (stemStartsVowel || stemStartsGuttural)
    }

    private fun fallbackHebrew(bare: String): String {
        val sb = StringBuilder(bare.length * 2)
        for (i in bare.indices) {
            val ch = bare[i]
            when (ch) {
                '\u05D0',
                '\u05E2' -> if (i > 0 && i < bare.lastIndex) sb.append('\'')
                '\u05D1' -> sb.append(if (i == 0) "b" else "v")
                '\u05DA',
                '\u05DB' -> sb.append(if (i == 0) "k" else "kh")
                '\u05E3',
                '\u05E4' -> sb.append(if (i == 0) "p" else "f")
                else -> sb.append(HEBREW_FALLBACK[ch] ?: "")
            }
        }
        return sb.toString()
    }

    companion object {
        const val THAI_POLICY = "th-readings-1"
        const val THAI_DATA_SHA256 =
            "db9ab703a669066c652bff9192a72dcafc4898c8fc1f5d3618605272e21db6f1"
        const val PERSIAN_POLICY = "fa-readings-1"
        const val PERSIAN_DATA_SHA256 =
            "b35fa4a8a8bd8c9baea2f515ce9194cf2c61c73498ee1de0ca46aaace7b67e49"
        const val URDU_POLICY = "ur-readings-1"
        const val URDU_DATA_SHA256 =
            "f9b127b42605966fe57e73fc4dc82956c9eed5cc3edc88eaadcb7a57e7fdcbd3"
        const val HEBREW_POLICY = "he-readings-1"
        const val HEBREW_DATA_SHA256 =
            "98658968b4ffc3370901734b1abaef82796f62c3918f63b7eab8a66d9b30c6e6"

        val supportedLanguages: Set<String> = setOf("th", "fa", "ur", "he")

        private const val MAIYAMOK = '\u0E46'
        private const val ZWNJ = '\u200C'

        fun resourceStem(language: String): String =
            when (language) {
                "th" -> "thai-reading"
                "fa" -> "persian-reading"
                "ur" -> "urdu-reading"
                "he" -> "hebrew-reading"
                else -> error("Unsupported lexicon reading language: $language")
            }

        fun policyFor(language: String): String =
            when (language) {
                "th" -> "$THAI_POLICY:$THAI_DATA_SHA256"
                "fa" -> "$PERSIAN_POLICY:$PERSIAN_DATA_SHA256"
                "ur" -> "$URDU_POLICY:$URDU_DATA_SHA256"
                "he" -> "$HEBREW_POLICY:$HEBREW_DATA_SHA256"
                else -> "native-reader-1"
            }

        fun empty(language: String) = LexiconReadings(language, emptyMap(), emptyMap())

        fun fromTsvStream(language: String, stream: InputStream): LexiconReadings {
            val exact = HashMap<String, String>(36_000)
            val folded = HashMap<String, String>(36_000)
            stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    val tab = line.indexOf('\t')
                    if (tab <= 0 || tab == line.lastIndex) continue
                    val key = line.substring(0, tab)
                    val value = line.substring(tab + 1)
                    if (!exact.containsKey(key)) exact[key] = value
                    val fk = key.replace(ZWNJ.toString(), "")
                    if (!folded.containsKey(fk)) folded[fk] = value
                }
            }
            return LexiconReadings(language, exact, folded)
        }

        fun fromGzipStream(language: String, stream: InputStream): LexiconReadings =
            GZIPInputStream(stream).use { fromTsvStream(language, it) }

        fun fromGzipBytes(language: String, bytes: ByteArray): LexiconReadings =
            fromGzipStream(language, ByteArrayInputStream(bytes))

        fun fromClasspath(language: String): LexiconReadings? {
            val path = "/readings/${resourceStem(language)}.tsv.gz"
            val stream = LexiconReadings::class.java.getResourceAsStream(path) ?: return null
            return stream.use { fromGzipStream(language, it) }
        }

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

        private fun emailLocal(point: Int) =
            Character.isLetterOrDigit(point) ||
                Character.getType(point) in emailCategories ||
                "_.+%-".any { it.code == point }

        internal fun protectedRanges(text: String): List<IntRange> {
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
                .fold(mutableListOf()) { merged, range ->
                    if (merged.isNotEmpty() && range.first <= merged.last().last + 1)
                        merged[merged.lastIndex] =
                            merged.last().first..maxOf(merged.last().last, range.last)
                    else merged += range
                    merged
                }
        }

        private fun isThaiLetter(ch: Char): Boolean =
            ch in '\u0E01'..'\u0E3A' || ch in '\u0E40'..'\u0E45' || ch in '\u0E47'..'\u0E4E'

        private fun mapThaiDigits(raw: String): String =
            buildString(raw.length) {
                for (ch in raw) {
                    if (ch in '\u0E50'..'\u0E59') append(('0' + (ch.code - 0x0E50))) else append(ch)
                }
            }

        private fun endsWithWordChar(sb: CharSequence): Boolean =
            sb.isNotEmpty() && (sb.last().isLetterOrDigit() || sb.last() == '\'')

        private fun isPersoArabicWordChar(ch: Char): Boolean {
            if (ch == '\u060C' || ch == '\u061B' || ch == '\u061F' || ch == '\u06D4') {
                return false
            }
            if (ch == '\u0640' || ch in '\u064B'..'\u065F' || ch == '\u0670') return false
            if (ch in '\u0660'..'\u0669' || ch in '\u06F0'..'\u06F9') return false
            return ch in '\u0621'..'\u064A' ||
                ch in '\u0671'..'\u06D3' ||
                ch == '\u06D5' ||
                ch in '\u0750'..'\u077F'
        }

        private fun isPersoArabicMarkOrTatweel(ch: Char): Boolean =
            ch in '\u064B'..'\u065F' || ch == '\u0670' || ch == '\u0640'

        private fun mapPersoArabicPunctOrDigit(ch: Char): String =
            when (ch) {
                '\u060C' -> ","
                '\u061B' -> ";"
                '\u061F' -> "?"
                '\u06D4' -> "."
                in '\u0660'..'\u0669' -> ('0' + (ch.code - 0x0660)).toString()
                in '\u06F0'..'\u06F9' -> ('0' + (ch.code - 0x06F0)).toString()
                else -> ch.toString()
            }

        private fun isHebrewLetter(ch: Char): Boolean = ch in '\u05D0'..'\u05EA'

        private fun isHebrewMark(ch: Char): Boolean = ch in '\u0591'..'\u05C7'

        private fun mapHebrewPunct(ch: Char): String =
            when (ch) {
                '\u05BE' -> "-"
                '\u05F3' -> "'"
                '\u05F4' -> "\""
                else -> ch.toString()
            }

        private val PERSIAN_PROCLITICS =
            listOf(
                "نمی\u200C" to "nemi",
                "می\u200C" to "mi",
                "نمی" to "nemi",
                "می" to "mi",
            )

        private val HEBREW_PROCLITICS =
            listOf(
                "וה" to "veha",
                "וב" to "uve",
                "ול" to "ule",
                "וכ" to "ukhe",
                "ומ" to "ume",
                "וש" to "veshe",
                "שה" to "sheha",
                "שב" to "shebe",
                "של" to "shele",
                "כש" to "kshe",
                "מה" to "meha",
                "לה" to "leha",
                "בה" to "beha",
                "כה" to "keha",
                "ה" to "ha",
                "ו" to "ve",
                "ב" to "be",
                "ל" to "le",
                "כ" to "ke",
                "מ" to "me",
                "ש" to "she",
            )

        private val HEBREW_SHORT_STEMS =
            setOf("לי", "לו", "לה", "בו", "בה", "פה", "שם", "גם", "כל", "ים", "אב")

        private val THAI_FALLBACK: Map<Char, String> =
            mapOf(
                'ก' to "k",
                'ข' to "kh",
                'ฃ' to "kh",
                'ค' to "kh",
                'ฅ' to "kh",
                'ฆ' to "kh",
                'ง' to "ng",
                'จ' to "ch",
                'ฉ' to "ch",
                'ช' to "ch",
                'ซ' to "s",
                'ฌ' to "ch",
                'ญ' to "y",
                'ฎ' to "d",
                'ฏ' to "t",
                'ฐ' to "th",
                'ฑ' to "th",
                'ฒ' to "th",
                'ณ' to "n",
                'ด' to "d",
                'ต' to "t",
                'ถ' to "th",
                'ท' to "th",
                'ธ' to "th",
                'น' to "n",
                'บ' to "b",
                'ป' to "p",
                'ผ' to "ph",
                'ฝ' to "f",
                'พ' to "ph",
                'ฟ' to "f",
                'ภ' to "ph",
                'ม' to "m",
                'ย' to "y",
                'ร' to "r",
                'ฤ' to "rue",
                'ล' to "l",
                'ว' to "w",
                'ศ' to "s",
                'ษ' to "s",
                'ส' to "s",
                'ห' to "h",
                'ฬ' to "l",
                'อ' to "o",
                'ฮ' to "h",
                'ะ' to "a",
                'า' to "a",
                'ำ' to "am",
                'ิ' to "i",
                'ี' to "i",
                'ึ' to "ue",
                'ื' to "ue",
                'ุ' to "u",
                'ู' to "u",
                'เ' to "e",
                'แ' to "ae",
                'โ' to "o",
                'ใ' to "ai",
                'ไ' to "ai",
                'ั' to "a",
                '็' to "",
                '่' to "",
                '้' to "",
                '๊' to "",
                '๋' to "",
                '์' to "",
                'ฺ' to "",
            )

        private val PERSIAN_FALLBACK: Map<Char, String> =
            mapOf(
                'ا' to "a",
                'آ' to "a",
                'ب' to "b",
                'پ' to "p",
                'ت' to "t",
                'ث' to "s",
                'ج' to "j",
                'چ' to "ch",
                'ح' to "h",
                'خ' to "kh",
                'د' to "d",
                'ذ' to "z",
                'ر' to "r",
                'ز' to "z",
                'ژ' to "zh",
                'س' to "s",
                'ش' to "sh",
                'ص' to "s",
                'ض' to "z",
                'ط' to "t",
                'ظ' to "z",
                'ع' to "'",
                'غ' to "q",
                'ف' to "f",
                'ق' to "q",
                'ک' to "k",
                'گ' to "g",
                'ل' to "l",
                'م' to "m",
                'ن' to "n",
                'و' to "v",
                'ه' to "h",
                'ی' to "i",
                'ئ' to "'",
                'ء' to "'",
                'أ' to "a",
                'إ' to "e",
                'ؤ' to "o",
            )

        private val URDU_ASPIRATES: Map<Char, String> =
            mapOf(
                'ب' to "bh",
                'پ' to "ph",
                'ت' to "th",
                'ٹ' to "th",
                'ج' to "jh",
                'چ' to "chh",
                'د' to "dh",
                'ڈ' to "dh",
                'ڑ' to "rh",
                'ک' to "kh",
                'گ' to "gh",
            )

        private val URDU_FALLBACK: Map<Char, String> =
            mapOf(
                'ا' to "a",
                'آ' to "aa",
                'ب' to "b",
                'پ' to "p",
                'ت' to "t",
                'ٹ' to "t",
                'ث' to "s",
                'ج' to "j",
                'چ' to "ch",
                'ح' to "h",
                'خ' to "kh",
                'د' to "d",
                'ڈ' to "d",
                'ذ' to "z",
                'ر' to "r",
                'ڑ' to "r",
                'ز' to "z",
                'ژ' to "zh",
                'س' to "s",
                'ش' to "sh",
                'ص' to "s",
                'ض' to "z",
                'ط' to "t",
                'ظ' to "z",
                'ع' to "a",
                'غ' to "gh",
                'ف' to "f",
                'ق' to "q",
                'ک' to "k",
                'گ' to "g",
                'ل' to "l",
                'م' to "m",
                'ن' to "n",
                'ں' to "n",
                'و' to "o",
                'ہ' to "h",
                'ھ' to "h",
                'ۃ' to "t",
                'ی' to "i",
                'ے' to "e",
                'ئ' to "i",
                'ء' to "'",
                'أ' to "a",
                'إ' to "i",
                'ؤ' to "o",
            )

        private val HEBREW_FALLBACK: Map<Char, String> =
            mapOf(
                'ג' to "g",
                'ד' to "d",
                'ה' to "h",
                'ו' to "v",
                'ז' to "z",
                'ח' to "ch",
                'ט' to "t",
                'י' to "y",
                'ל' to "l",
                'מ' to "m",
                'ם' to "m",
                'נ' to "n",
                'ן' to "n",
                'ס' to "s",
                'צ' to "tz",
                'ץ' to "tz",
                'ק' to "k",
                'ר' to "r",
                'ש' to "sh",
                'ת' to "t",
            )
    }
}
