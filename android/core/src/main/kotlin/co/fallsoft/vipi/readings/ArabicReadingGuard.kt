package co.fallsoft.vipi.readings

/**
 * Pure JVM guard determining whether Arabic-script text contains sufficient harakat short-vowel
 * diacritics to support an honest phonetic reading without emitting consonant soup.
 */
object ArabicReadingGuard {
    fun isArabicVocalized(text: String): Boolean {
        var arabicLetters = 0
        var harakat = 0
        var arabicWords = 0
        var inArabicWord = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val isArabicLetter =
                cp in 0x0621..0x064A || cp in 0x0671..0x06D3 || cp in 0x06FA..0x06FC
            val isHarakat = cp in 0x064B..0x0652 || cp == 0x0670
            if (isArabicLetter) {
                arabicLetters++
                if (!inArabicWord) {
                    arabicWords++
                    inArabicWord = true
                }
            } else if (isHarakat) {
                harakat++
            } else if (
                !Character.isLetter(cp) &&
                    Character.getType(cp) != Character.NON_SPACING_MARK.toInt()
            ) {
                inArabicWord = false
            }
            i += Character.charCount(cp)
        }
        if (arabicLetters == 0) return true
        if (harakat == 0) return false
        return if (arabicWords >= 3) harakat * 2 >= arabicWords else true
    }
}
