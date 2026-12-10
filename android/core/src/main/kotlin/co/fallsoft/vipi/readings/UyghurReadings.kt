package co.fallsoft.vipi.readings

/**
 * Pure JVM Uyghur Perso-Arabic (UEY) to Uyghur Latin Yëziqi (ULY) phonetic reader.
 *
 * Unlike Arabic/Persian/Urdu abjads, modern Uyghur writes all 8 vowels explicitly as full letters
 * (`ا، ە، ې، ى، و، ۇ، ۆ، ۈ`). Standard ICU `Arabic-Latin` leaves Uyghur extended vowel letters (`ۆ
 * U+06C6`, `ۇ U+06C7`, `ۈ U+06C8`) untransliterated; this deterministic mapper handles the full
 * 32-letter Uyghur alphabet while leaving foreign scripts untouched so callers reject mixed
 * unresolved scripts cleanly.
 */
object UyghurReadings {
    data class Piece(val startUTF16: Int, val endUTF16: Int, val rendered: String)

    data class Result(val reading: String, val pieces: List<Piece>)

    private val letterMap: Map<Char, String> =
        mapOf(
            '\u0627' to "a", // ا
            '\u06D5' to "e", // ە
            '\u0628' to "b", // ب
            '\u067E' to "p", // پ
            '\u062A' to "t", // ت
            '\u062C' to "j", // ج
            '\u0686' to "ch", // چ
            '\u062E' to "x", // خ
            '\u062F' to "d", // د
            '\u0631' to "r", // ر
            '\u0632' to "z", // ز
            '\u0698' to "zh", // ژ
            '\u0633' to "s", // س
            '\u0634' to "sh", // ش
            '\u063A' to "gh", // غ
            '\u0641' to "f", // ف
            '\u0642' to "q", // ق
            '\u0643' to "k", // ك
            '\u06A9' to "k", // ک (alternate kaf)
            '\u06AF' to "g", // گ
            '\u06AD' to "ng", // ڭ
            '\u0644' to "l", // ل
            '\u0645' to "m", // م
            '\u0646' to "n", // ن
            '\u06BE' to "h", // ھ
            '\u0647' to "h", // ه (alternate heh)
            '\u0648' to "o", // و
            '\u06C7' to "u", // ۇ
            '\u06C6' to "ö", // ۆ
            '\u06C8' to "ü", // ۈ
            '\u06CB' to "w", // ۋ
            '\u06D0' to "ë", // ې
            '\u0649' to "i", // ى
            '\u064A' to "y", // ي
            '\u06CC' to "i", // ی (alternate yeh)
            '\u060C' to ",", // ،
            '\u061B' to ";", // ؛
            '\u061F' to "?", // ؟
            '\u0640' to "", // tatweel
        )

    private const val HAMZA = '\u0626' // ئ

    private fun isUyghurWordChar(ch: Char): Boolean =
        ch == HAMZA || ch in letterMap && ch.isLetter()

    fun resolve(text: String): Result {
        if (text.isEmpty()) return Result("", emptyList())
        val out = StringBuilder(text.length * 2)
        val pieces = mutableListOf<Piece>()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (isUyghurWordChar(ch)) {
                val start = i
                val word = StringBuilder()
                while (i < text.length && isUyghurWordChar(text[i])) {
                    val cur = text[i]
                    if (cur == HAMZA) {
                        // Word-initial ئ marks a vowel onset (silent in ULY); medial ئ separates
                        // syllables with an apostrophe when preceded by a word letter.
                        if (i > start) word.append('\'')
                    } else {
                        word.append(letterMap[cur] ?: cur)
                    }
                    i++
                }
                val rendered = word.toString()
                out.append(rendered)
                pieces += Piece(start, i, rendered)
            } else {
                val start = i
                val mapped =
                    when (ch) {
                        in '\u0660'..'\u0669' -> ('0' + (ch.code - 0x0660)).toString()
                        in '\u06F0'..'\u06F9' -> ('0' + (ch.code - 0x06F0)).toString()
                        else -> letterMap[ch] ?: ch.toString()
                    }
                out.append(mapped)
                pieces += Piece(start, i + 1, mapped)
                i++
            }
        }
        return Result(out.toString(), pieces)
    }

    fun containsRemainingArabicLetters(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.ARABIC) return true
            i += Character.charCount(cp)
        }
        return false
    }
}
