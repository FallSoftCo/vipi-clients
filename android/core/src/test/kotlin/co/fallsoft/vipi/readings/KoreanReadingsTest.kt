package co.fallsoft.vipi.readings

import co.fallsoft.vipi.readings.FullReadingLimits
import co.fallsoft.vipi.readings.KoreanLetterRules
import co.fallsoft.vipi.readings.KoreanReadings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KoreanReadingsTest {
    @Test
    fun romanizesHangulAndPreservesLatinUrlsEmailsAndCode() {
        val hello = KoreanReadings.resolve("안녕하세요")
        assertTrue(hello.issues.isEmpty())
        assertEquals("annyeonghaseyo", hello.reading)
        assertEquals("안녕하세요", hello.pieces.joinToString("") { it.source })

        val mixed = KoreanReadings.resolve("한국어 coffee https://example.com/한글 `코드`")
        assertTrue(mixed.issues.isEmpty())
        assertEquals("hangug-eo coffee https://example.com/한글 `코드`", mixed.reading)
        assertTrue(mixed.pieces.any { it.kind == "opaque" && it.source == "`코드`" })

        val email = KoreanReadings.resolve("연락 user@example.com 해요")
        assertTrue(email.issues.isEmpty())
        assertEquals("yeonlag user@example.com haeyo", email.reading)
    }

    @Test
    fun declinesEmptyOverlongUnresolvedScriptsAndLatinOnlyInputs() {
        assertNull(KoreanReadings.resolve("").reading)
        assertTrue("input_length" in KoreanReadings.resolve("").issues)
        assertNull(KoreanReadings.resolve("가".repeat(FullReadingLimits.MAX_TEXT_UTF16 + 1)).reading)
        assertNull(KoreanReadings.resolve("hello world").reading)
        assertTrue(KoreanReadings.resolve("hello world").issues.isEmpty())

        val unresolved = KoreanReadings.resolve("안녕 مرحبا")
        assertNull(unresolved.reading)
        assertTrue("untranscribed_script" in unresolved.issues)
    }

    @Test
    fun letterRulesRequirePurePrecomposedHangul() {
        assertEquals("seoul", KoreanLetterRules.romanize("서울"))
        assertEquals("busan", KoreanLetterRules.romanize("부산"))
        assertTrue(runCatching { KoreanLetterRules.romanize("abc") }.isFailure)
    }
}
