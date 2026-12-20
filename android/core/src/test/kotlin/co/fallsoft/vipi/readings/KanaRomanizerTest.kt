package co.fallsoft.vipi.readings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KanaRomanizerTest {
    @Test
    fun romanizesStandardKanaGeminatesLongVowelsAndMoraicN() {
        assertEquals("konnichiha", KanaRomanizer.romanize("こんにちは"))
        assertEquals("kōhī", KanaRomanizer.romanize("コーヒー"))
        assertEquals("gakkou", KanaRomanizer.romanize("がっこう"))
        assertEquals("gakkō", KanaRomanizer.romanize("ガッコー"))
        assertEquals("matcha", KanaRomanizer.romanize("まっちゃ"))
        assertEquals("shin'yuu", KanaRomanizer.romanize("しんゆう"))
        assertEquals("shin'yū", KanaRomanizer.romanize("シンユー"))
        assertEquals("kon'ya", KanaRomanizer.romanize("こんや"))
        assertEquals("fā", KanaRomanizer.romanize("ファー"))
        assertEquals("pātī", KanaRomanizer.romanize("パーティー"))
    }

    @Test
    fun normalizesHalfwidthAndCombiningKanaWhileTrackingSourceRanges() {
        val halfwidth = KanaRomanizer.normalizeKana("ｶﾞｯｺｳ")
        assertEquals("ガッコウ", halfwidth.text)
        assertEquals(0 until 2, halfwidth.sourceRange(0, 1))
        assertEquals(2 until 5, halfwidth.sourceRange(1, 4))
        assertEquals("gakkou", KanaRomanizer.romanize("ｶﾞｯｺｳ"))

        val combining = KanaRomanizer.normalizeKana("か\u3099")
        assertEquals("が", combining.text)
        assertEquals(0 until 2, combining.sourceRange(0, 1))
        assertEquals("ga", KanaRomanizer.romanize("か\u3099"))
    }

    @Test
    fun rendersTerminalGeminateAndFailsClosedOnEmptyLeadingProlongationOrNonKana() {
        assertEquals("a'", KanaRomanizer.romanize("あっ"))
        assertEquals("e'", KanaRomanizer.romanize("えっ"))
        assertNull(KanaRomanizer.romanize(""))
        assertNull(KanaRomanizer.romanize("ーあ"))
        assertNull(KanaRomanizer.romanize("abc"))
        assertNull(KanaRomanizer.romanize("あ".repeat(FullReadingLimits.MAX_KANA_UTF16 + 1)))
    }
}
