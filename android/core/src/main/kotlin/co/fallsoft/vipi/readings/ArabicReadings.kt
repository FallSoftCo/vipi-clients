package co.fallsoft.vipi.readings

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Deterministic learner-friendly Arabic phonetic romanizer with bundled offline MSA vocalization
 * lexicon (`data/readings/arabic-vocalized.tsv.gz`), proclitic morphological fallback, sun-letter
 * assimilation, exact UTF-16 [Piece] alignment, and zero ISO-233 artifacts.
 */
class ArabicReadings
private constructor(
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

    fun resolve(text: String): Result {
        if (text.isEmpty()) return Result("", emptyList())
        val protected = protectedRanges(text)
        val pieces = mutableListOf<Piece>()
        val out = StringBuilder(text.length * 2)
        var offset = 0
        for (range in protected) {
            if (range.first > offset) {
                resolveSlice(text, offset, range.first, pieces, out)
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
            resolveSlice(text, offset, text.length, pieces, out)
        }
        return Result(out.toString(), pieces)
    }

    private fun resolveSlice(
        text: String,
        sliceStart: Int,
        sliceEnd: Int,
        pieces: MutableList<Piece>,
        out: StringBuilder,
    ) {
        var i = sliceStart
        while (i < sliceEnd) {
            val ch = text[i]
            if (isArabicLetter(ch)) {
                val start = i
                i++
                while (
                    i < sliceEnd && (isArabicLetter(text[i]) || isArabicMarkOrTatweel(text[i]))
                ) {
                    i++
                }
                val word = text.substring(start, i)
                val rendered = resolveWord(word)
                pieces += Piece(start, i, word, rendered)
                out.append(rendered)
            } else if (isArabicMarkOrTatweel(ch)) {
                val start = i
                while (i < sliceEnd && isArabicMarkOrTatweel(text[i])) i++
                pieces += Piece(start, i, text.substring(start, i), "")
            } else {
                val start = i
                val literal = StringBuilder()
                while (
                    i < sliceEnd && !isArabicLetter(text[i]) && !isArabicMarkOrTatweel(text[i])
                ) {
                    literal.append(mapNonArabicChar(text[i]))
                    i++
                }
                val rendered = literal.toString()
                pieces += Piece(start, i, text.substring(start, i), rendered)
                out.append(rendered)
            }
        }
    }

    private fun resolveWord(rawWord: String): String {
        val clusters = parseClusters(rawWord)
        if (clusters.isEmpty()) return ""
        if (hasInternalVocalization(clusters)) {
            return romanizeClusters(clusters, afterDefinite = false)
        }
        val trailingTanween = extractTrailingTanween(clusters)
        val exactKey = buildExactKey(clusters)
        lookupLexicon(exactKey)?.let { voc ->
            val vocClusters = parseClusters(voc)
            applyTrailingTanween(vocClusters, trailingTanween)
            return romanizeClusters(vocClusters, afterDefinite = false)
        }
        for (rule in PROCLITIC_RULES) {
            if (!exactKey.startsWith(rule.arabic)) continue
            val stemKey = exactKey.substring(rule.arabic.length)
            if (stemKey.length < rule.minStemLength) continue
            val stemVoc = lookupLexicon(stemKey) ?: continue
            val stemClusters = parseClusters(stemVoc)
            if (stemClusters.isEmpty()) continue
            applyTrailingTanween(stemClusters, trailingTanween)
            return if (rule.isDefinite) {
                val firstBase = stemClusters[0].base
                val sun = isSunLetter(firstBase)
                val coda = if (sun) consonantBase(firstBase) else "l"
                if (sun) stemClusters[0] = stemClusters[0].copy(hasShadda = false)
                rule.latin + coda + "-" + romanizeClusters(stemClusters, afterDefinite = true)
            } else {
                rule.latin + romanizeClusters(stemClusters, afterDefinite = false)
            }
        }
        return romanizeClusters(clusters, afterDefinite = false)
    }

    private fun lookupLexicon(exactKey: String): String? =
        exactLexicon[exactKey] ?: foldedLexicon[foldLookupKey(exactKey)]

    private data class Cluster(
        val base: Char,
        var shortVowel: Char? = null,
        var tanween: Char? = null,
        var hasShadda: Boolean = false,
        var hasSukun: Boolean = false,
        var hasDaggerAlef: Boolean = false,
    )

    private fun parseClusters(word: String): MutableList<Cluster> {
        val list = mutableListOf<Cluster>()
        for (idx in word.indices) {
            val raw = word[idx]
            if (raw == '\u0640') continue
            val norm = normalizeLetter(raw)
            if (isArabicLetter(norm)) {
                list += Cluster(norm)
            } else if (list.isNotEmpty()) {
                val last = list[list.lastIndex]
                when (raw) {
                    '\u064E' -> last.shortVowel = 'a'
                    '\u064F' -> last.shortVowel = 'u'
                    '\u0650' -> last.shortVowel = 'i'
                    '\u0651' -> last.hasShadda = true
                    '\u0652' -> last.hasSukun = true
                    '\u0670' -> last.hasDaggerAlef = true
                    '\u064B' -> last.tanween = 'a'
                    '\u064C' -> last.tanween = 'u'
                    '\u064D' -> last.tanween = 'i'
                }
            }
        }
        return list
    }

    private fun hasInternalVocalization(clusters: List<Cluster>): Boolean {
        if (clusters.isEmpty()) return false
        val limit = if (clusters.size <= 2) clusters.size else clusters.size - 1
        for (idx in 0 until limit) {
            val c = clusters[idx]
            if (c.shortVowel != null || c.hasDaggerAlef) return true
        }
        return false
    }

    private fun extractTrailingTanween(clusters: List<Cluster>): Char? {
        if (clusters.isEmpty()) return null
        val last = clusters.last()
        if (last.tanween != null) return last.tanween
        if (
            last.base == '\u0627' &&
                clusters.size >= 2 &&
                clusters[clusters.size - 2].tanween == 'a'
        ) {
            return 'a'
        }
        return null
    }

    private fun applyTrailingTanween(clusters: MutableList<Cluster>, tanween: Char?) {
        if (tanween == null || clusters.isEmpty()) return
        if (extractTrailingTanween(clusters) != null) return
        val targetIdx =
            if (tanween == 'a' && clusters.last().base == '\u0627' && clusters.size >= 2) {
                clusters.size - 2
            } else {
                clusters.lastIndex
            }
        val target = clusters[targetIdx]
        target.shortVowel = null
        target.tanween = tanween
    }

    private fun buildExactKey(clusters: List<Cluster>): String {
        val sb = StringBuilder(clusters.size)
        for (c in clusters) sb.append(c.base)
        return sb.toString()
    }

    private fun romanizeClusters(clusters: List<Cluster>, afterDefinite: Boolean): String {
        if (clusters.isEmpty()) return ""
        if (!afterDefinite) {
            val bare = buildExactKey(clusters)
            val allahBase =
                when (bare) {
                    "الله" -> "allāh"
                    "والله" -> "wallāh"
                    "بالله" -> "billāh"
                    "لله" -> "lillāh"
                    else -> null
                }
            if (allahBase != null) {
                return allahBase + renderVowel(clusters.last())
            }
        }

        val sb = StringBuilder(clusters.size * 2)
        var stemStart = 0
        var suppressShaddaAt = -1

        if (!afterDefinite) {
            val defMatch = matchDefinitePrefix(clusters)
            if (defMatch != null) {
                val (latinPrefix, startIdx) = defMatch
                val nextBase = clusters[startIdx].base
                val sun = isSunLetter(nextBase)
                val coda = if (sun) consonantBase(nextBase) else "l"
                sb.append(latinPrefix).append(coda).append('-')
                stemStart = startIdx
                if (sun) suppressShaddaAt = startIdx
            }
        }

        for (idx in stemStart until clusters.size) {
            appendCluster(sb, clusters, idx, stemStart, suppressShaddaAt)
        }
        return sb.toString()
    }

    private fun appendCluster(
        sb: StringBuilder,
        clusters: List<Cluster>,
        idx: Int,
        stemStart: Int,
        suppressShaddaAt: Int,
    ) {
        val c = clusters[idx]
        val isWordStart = idx == stemStart
        val isWordEnd = idx == clusters.lastIndex
        val shadda = c.hasShadda && idx != suppressShaddaAt
        val vowel = renderVowel(c)

        when (c.base) {
            '\u0622' -> {
                if (!isWordStart) sb.append('\'')
                sb.append('ā')
            }
            '\u0649' -> appendAlefMaqsura(sb, c)
            '\u0621',
            '\u0623',
            '\u0624',
            '\u0625',
            '\u0626' -> appendHamza(sb, c, isWordStart, vowel)
            '\u0629' -> appendTaaMarbuta(sb, isWordEnd, vowel)
            '\u0627' -> appendAlef(sb, clusters, idx, stemStart, isWordStart, isWordEnd, vowel)
            '\u0648' -> appendWaw(sb, clusters, idx, isWordStart, isWordEnd, shadda, vowel)
            '\u064A' -> appendYeh(sb, clusters, idx, isWordStart, isWordEnd, shadda, vowel)
            else -> {
                val base = consonantBase(c.base)
                sb.append(base)
                if (shadda) sb.append(base)
                sb.append(vowel)
            }
        }
    }

    private fun appendAlefMaqsura(sb: StringBuilder, c: Cluster) {
        if (sb.endsWith("a")) sb.setLength(sb.length - 1)
        sb.append(if (c.tanween == 'a') "an" else "ā")
    }

    private fun appendHamza(
        sb: StringBuilder,
        c: Cluster,
        isWordStart: Boolean,
        vowel: String,
    ) {
        if (!isWordStart) {
            sb.append('\'').append(vowel)
            return
        }
        if (vowel.isNotEmpty()) {
            sb.append(vowel)
            return
        }
        HAMZA_DEFAULT_VOWEL[c.base]?.let { sb.append(it) }
    }

    private fun appendTaaMarbuta(sb: StringBuilder, isWordEnd: Boolean, vowel: String) {
        if (!isWordEnd || vowel.isNotEmpty()) {
            sb.append('t').append(vowel)
        } else if (sb.endsWith("ā")) {
            sb.append('h')
        } else if (!sb.endsWith("a")) {
            sb.append('a')
        }
    }

    private fun appendAlef(
        sb: StringBuilder,
        clusters: List<Cluster>,
        idx: Int,
        stemStart: Int,
        isWordStart: Boolean,
        isWordEnd: Boolean,
        vowel: String,
    ) {
        val c = clusters[idx]
        if (isWordEnd && c.tanween == 'a') {
            if (sb.endsWith("a")) sb.setLength(sb.length - 1)
            sb.append("an")
            return
        }
        if (isWordEnd && idx > stemStart && clusters[idx - 1].tanween == 'a') return
        if (
            isWordEnd &&
                idx > stemStart &&
                c.shortVowel == null &&
                c.tanween == null &&
                (sb.endsWith("ū") || sb.endsWith("aw"))
        ) {
            return
        }
        if (isWordStart) {
            sb.append(if (vowel.isNotEmpty()) vowel else "a")
        } else if (c.shortVowel != null) {
            sb.append(vowel)
        } else if (sb.endsWith("a")) {
            sb.setLength(sb.length - 1)
            sb.append('ā')
        } else if (!sb.endsWith("ā")) {
            sb.append('ā')
        }
    }

    private fun appendWaw(
        sb: StringBuilder,
        clusters: List<Cluster>,
        idx: Int,
        isWordStart: Boolean,
        isWordEnd: Boolean,
        shadda: Boolean,
        vowel: String,
    ) {
        val c = clusters[idx]
        if (shadda) {
            sb.append("ww").append(vowel)
        } else if (vowel.isNotEmpty() || c.hasSukun || isWordStart) {
            sb.append('w').append(vowel)
        } else if (sb.endsWith("u")) {
            sb.setLength(sb.length - 1)
            sb.append('ū')
        } else if (
            sb.endsWith("a") ||
                sb.endsWith("ū") ||
                (!isWordEnd && clusters[idx + 1].base in GLIDE_TRIGGERS)
        ) {
            sb.append('w')
        } else {
            sb.append('ū')
        }
    }

    private fun appendYeh(
        sb: StringBuilder,
        clusters: List<Cluster>,
        idx: Int,
        isWordStart: Boolean,
        isWordEnd: Boolean,
        shadda: Boolean,
        vowel: String,
    ) {
        val c = clusters[idx]
        if (shadda) {
            sb.append("yy").append(vowel)
        } else if (vowel.isNotEmpty() || c.hasSukun || isWordStart) {
            sb.append('y').append(vowel)
        } else if (sb.endsWith("i")) {
            sb.setLength(sb.length - 1)
            sb.append('ī')
        } else if (
            sb.endsWith("a") ||
                sb.endsWith("ī") ||
                (!isWordEnd && clusters[idx + 1].base == '\u0627')
        ) {
            sb.append('y')
        } else {
            sb.append('ī')
        }
    }

    private fun isUnmarkedBase(clusters: List<Cluster>, idx: Int, expected: Char): Boolean {
        val c = clusters[idx]
        return c.base == expected && c.shortVowel == null && !c.hasShadda
    }

    private fun isLiLam(clusters: List<Cluster>, idx: Int): Boolean {
        val c = clusters[idx]
        return c.base == '\u0644' && (c.shortVowel == null || c.shortVowel == 'i')
    }

    private fun matchDefinitePrefix(clusters: List<Cluster>): Pair<String, Int>? {
        val n = clusters.size
        if (
            n >= 6 && isUnmarkedBase(clusters, 2, '\u0627') && isUnmarkedBase(clusters, 3, '\u0644')
        ) {
            COMPOUND_AL_PREFIXES[clusters[0].base to clusters[1].base]?.let {
                return it to 4
            }
        }
        if (n >= 5 && isLiLam(clusters, 1) && isUnmarkedBase(clusters, 2, '\u0644')) {
            COMPOUND_LIL_PREFIXES[clusters[0].base]?.let {
                return it to 3
            }
        }
        if (
            n >= 5 && isUnmarkedBase(clusters, 1, '\u0627') && isUnmarkedBase(clusters, 2, '\u0644')
        ) {
            SINGLE_AL_PREFIXES[clusters[0].base]?.let {
                return it to 3
            }
        }
        if (n >= 4 && isLiLam(clusters, 0) && isUnmarkedBase(clusters, 1, '\u0644')) {
            return "li" to 2
        }
        if (
            n >= 4 && isUnmarkedBase(clusters, 0, '\u0627') && isUnmarkedBase(clusters, 1, '\u0644')
        ) {
            return "a" to 2
        }
        return null
    }

    private fun renderVowel(c: Cluster): String =
        when {
            c.hasDaggerAlef -> "ā"
            c.tanween == 'a' -> "an"
            c.tanween == 'u' -> "un"
            c.tanween == 'i' -> "in"
            c.shortVowel != null -> c.shortVowel.toString()
            else -> ""
        }

    private data class ProcliticRule(
        val arabic: String,
        val latin: String,
        val isDefinite: Boolean,
        val minStemLength: Int,
    )

    companion object {
        const val POLICY = "ar-readings-2"
        const val DATA_SHA256 = "c5dd0e423e4356c58623b07c1adaec58dbbd66d63a36b51a331dcfaffc16bda3"

        private val PROCLITIC_RULES =
            listOf(
                ProcliticRule("وبال", "wa-bi", true, 3),
                ProcliticRule("وكال", "wa-ka", true, 3),
                ProcliticRule("ولل", "wa-li", true, 3),
                ProcliticRule("فبال", "fa-bi", true, 3),
                ProcliticRule("فكال", "fa-ka", true, 3),
                ProcliticRule("فلل", "fa-li", true, 3),
                ProcliticRule("وال", "wa", true, 3),
                ProcliticRule("فال", "fa", true, 3),
                ProcliticRule("بال", "bi", true, 3),
                ProcliticRule("كال", "ka", true, 3),
                ProcliticRule("لل", "li", true, 3),
                ProcliticRule("ال", "a", true, 3),
                ProcliticRule("و", "wa-", false, 2),
                ProcliticRule("ف", "fa-", false, 2),
                ProcliticRule("ب", "bi-", false, 3),
                ProcliticRule("ل", "li-", false, 3),
                ProcliticRule("ك", "ka-", false, 3),
            )

        private val PROTECTED_LITERALS =
            Regex(
                "```[\\s\\S]*?(?:```|$)|`[^`\\r\\n]*(?:`|$)|" +
                    "(?i:https?://|www\\.)[^\\s<>\"“”‘’「」『』，。！？；、]+|" +
                    "(?:^|(?<=[\\s(\\[{]))[@#][A-Za-z0-9_]+"
            )
        private val EMAIL_REGEX =
            Regex("[\\p{L}\\p{N}\\p{M}_.+%-]+@[\\p{L}\\p{N}\\p{M}_.-]+\\.[\\p{L}\\p{M}]{2,}")

        fun empty(): ArabicReadings = ArabicReadings(emptyMap(), emptyMap())

        fun fromGzipBytes(bytes: ByteArray): ArabicReadings =
            fromGzipStream(ByteArrayInputStream(bytes))

        fun fromTsvStream(stream: InputStream): ArabicReadings =
            fromTsv(stream.bufferedReader(Charsets.UTF_8).use { it.readText() })

        fun fromGzipStream(stream: InputStream): ArabicReadings =
            fromTsvStream(GZIPInputStream(stream))

        fun fromClasspath(): ArabicReadings? {
            val stream =
                ArabicReadings::class.java.getResourceAsStream("/readings/arabic-vocalized.tsv.gz")
                    ?: return null
            return stream.use { fromGzipStream(it) }
        }

        fun fromTsv(text: String): ArabicReadings {
            val exact = HashMap<String, String>(32768)
            val folded = HashMap<String, String>(32768)
            text.lineSequence().forEach { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0 || tab == line.length - 1) return@forEach
                val key = line.substring(0, tab)
                val value = line.substring(tab + 1)
                exact.putIfAbsent(key, value)
                folded.putIfAbsent(foldLookupKey(key), value)
            }
            return ArabicReadings(exact, folded)
        }

        internal fun foldLookupKey(key: String): String {
            val sb = StringBuilder(key.length)
            for (ch in key) {
                sb.append(
                    when (ch) {
                        '\u0623',
                        '\u0625',
                        '\u0622',
                        '\u0671' -> '\u0627'
                        '\u0649' -> '\u064A'
                        else -> ch
                    }
                )
            }
            return sb.toString()
        }

        private fun normalizeLetter(ch: Char): Char =
            when (ch) {
                '\u0671' -> '\u0627' // ٱ -> ا
                '\u06A9' -> '\u0643' // ک -> ك
                '\u06CC',
                '\u06D2' -> '\u064A' // ی/ے -> ي
                '\u06C0' -> '\u0629' // ۀ -> ة
                '\u06C1' -> '\u0647' // ہ -> ه
                else -> ch
            }

        private fun isArabicLetter(ch: Char): Boolean {
            val c = ch.code
            return c in 0x0621..0x063A ||
                c in 0x0641..0x064A ||
                c == 0x0671 ||
                c == 0x067E ||
                c == 0x0686 ||
                c == 0x0698 ||
                c == 0x06A4 ||
                c == 0x06A9 ||
                c == 0x06AF ||
                c == 0x06C0 ||
                c == 0x06C1 ||
                c == 0x06CC ||
                c == 0x06D2
        }

        private fun isArabicMarkOrTatweel(ch: Char): Boolean {
            val c = ch.code
            return c == 0x0640 ||
                c in 0x0610..0x061A ||
                c in 0x064B..0x065F ||
                c == 0x0670 ||
                c in 0x06D6..0x06ED
        }

        private val GLIDE_TRIGGERS = setOf('\u0627', '\u0648', '\u064A')
        private val HAMZA_DEFAULT_VOWEL = mapOf('\u0625' to 'i', '\u0624' to 'u', '\u0623' to 'a')
        private val COMPOUND_AL_PREFIXES =
            mapOf(
                ('\u0648' to '\u0628') to "wa-bi",
                ('\u0648' to '\u0643') to "wa-ka",
                ('\u0641' to '\u0628') to "fa-bi",
                ('\u0641' to '\u0643') to "fa-ka",
            )
        private val COMPOUND_LIL_PREFIXES = mapOf('\u0648' to "wa-li", '\u0641' to "fa-li")
        private val SINGLE_AL_PREFIXES =
            mapOf('\u0648' to "wa", '\u0641' to "fa", '\u0628' to "bi", '\u0643' to "ka")
        private val SUN_LETTERS =
            setOf(
                '\u062A',
                '\u062B',
                '\u062F',
                '\u0630',
                '\u0631',
                '\u0632',
                '\u0633',
                '\u0634',
                '\u0635',
                '\u0636',
                '\u0637',
                '\u0638',
                '\u0644',
                '\u0646',
            )
        private val CONSONANT_MAP =
            mapOf(
                '\u0628' to "b",
                '\u062A' to "t",
                '\u062B' to "th",
                '\u062C' to "j",
                '\u062D' to "ḥ",
                '\u062E' to "kh",
                '\u062F' to "d",
                '\u0630' to "dh",
                '\u0631' to "r",
                '\u0632' to "z",
                '\u0633' to "s",
                '\u0634' to "sh",
                '\u0635' to "ṣ",
                '\u0636' to "ḍ",
                '\u0637' to "ṭ",
                '\u0638' to "ẓ",
                '\u0639' to "ʿ",
                '\u063A' to "gh",
                '\u0641' to "f",
                '\u0642' to "q",
                '\u0643' to "k",
                '\u0644' to "l",
                '\u0645' to "m",
                '\u0646' to "n",
                '\u0647' to "h",
                '\u0648' to "w",
                '\u064A' to "y",
                '\u067E' to "p",
                '\u0686' to "ch",
                '\u0698' to "zh",
                '\u06A4' to "v",
                '\u06AF' to "g",
            )

        private fun isSunLetter(ch: Char): Boolean = ch in SUN_LETTERS

        private fun consonantBase(ch: Char): String = CONSONANT_MAP[ch] ?: ch.toString()

        private fun mapNonArabicChar(ch: Char): Char =
            when (ch) {
                in '\u0660'..'\u0669' -> ('0'.code + (ch.code - 0x0660)).toChar()
                in '\u06F0'..'\u06F9' -> ('0'.code + (ch.code - 0x06F0)).toChar()
                '\u061F' -> '?'
                '\u060C' -> ','
                '\u061B' -> ';'
                '\u066A' -> '%'
                else -> ch
            }

        private fun isEmailLocal(cp: Int): Boolean {
            val type = Character.getType(cp)
            return Character.isLetterOrDigit(cp) ||
                type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() ||
                "_.+%-".any { it.code == cp }
        }

        private fun protectedRanges(text: String): List<IntRange> {
            val ranges = PROTECTED_LITERALS.findAll(text).map { it.range }.toMutableList()
            for (at in text.indices) {
                if (text[at] != '@') continue
                var start = at
                while (start > 0) {
                    val cp = text.codePointBefore(start)
                    if (!isEmailLocal(cp)) break
                    start -= Character.charCount(cp)
                }
                if (start < at) {
                    EMAIL_REGEX.matchAt(text, start)?.let { ranges += it.range }
                }
            }
            if (ranges.isEmpty()) return emptyList()
            return ranges
                .sortedBy { it.first }
                .fold(mutableListOf()) { merged, range ->
                    if (merged.isNotEmpty() && range.first <= merged.last().last + 1) {
                        merged[merged.lastIndex] =
                            merged.last().first..maxOf(merged.last().last, range.last)
                    } else {
                        merged += range
                    }
                    merged
                }
        }
    }
}
