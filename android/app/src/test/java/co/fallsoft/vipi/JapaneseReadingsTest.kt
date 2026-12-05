package co.fallsoft.vipi

import co.fallsoft.vipi.readings.FullReadingLimits
import co.fallsoft.vipi.readings.JapaneseReadings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JapaneseReadingsTest {
    @Test
    fun enforcesApiFloorAndInputLimits() {
        val unsupported = JapaneseReadings.read("こんにちは", sdkInt = 27)
        assertNull(unsupported.reading)
        assertEquals(setOf(JapaneseReadings.Issue.UNSUPPORTED_API), unsupported.issues)

        val blank = JapaneseReadings.read("   ", sdkInt = 29)
        assertNull(blank.reading)
        assertEquals(setOf(JapaneseReadings.Issue.INPUT_LIMIT), blank.issues)

        val tooLong =
            JapaneseReadings.read("あ".repeat(FullReadingLimits.MAX_TEXT_UTF16 + 1), sdkInt = 29)
        assertNull(tooLong.reading)
        assertEquals(setOf(JapaneseReadings.Issue.INPUT_LIMIT), tooLong.issues)
    }

    @Test
    fun resolvesKuromojiReadingsCopularNanAndPreservesLiterals() {
        val greeting = JapaneseReadings.read("今日はいい天気です。", sdkInt = 29)
        assertTrue(greeting.issues.isEmpty())
        assertNotNull(greeting.reading)
        assertEquals("今日はいい天気です。", greeting.pieces.joinToString("") { it.original })

        val copular = JapaneseReadings.read("何ですか？", sdkInt = 29)
        assertTrue(copular.issues.isEmpty())
        assertEquals("nan desu ka？", copular.reading)
        assertTrue(copular.pieces.any { JapaneseReadings.Basis.COPULAR_NAN in it.bases })

        val withCode = JapaneseReadings.read("`東京` に行きます", sdkInt = 29)
        assertTrue(withCode.issues.isEmpty())
        assertTrue(withCode.reading!!.startsWith("`東京` "))

        val ambiguousUrl = JapaneseReadings.read("https://example.com/東京 に行く", sdkInt = 29)
        assertNull(ambiguousUrl.reading)
        assertTrue(JapaneseReadings.Issue.AMBIGUOUS_IDENTIFIER in ambiguousUrl.issues)
    }
}
