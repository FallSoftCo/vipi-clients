package co.fallsoft.vipi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SpeechSpanTest {
    @Test
    fun preservesTextAndSpokenLanguage() {
        val span = SpeechSpan("こんにちは", "ja")
        assertEquals("こんにちは", span.text)
        assertEquals("ja", span.language)
        assertEquals(SpeechSpan("こんにちは", "ja"), span)
        assertNotEquals(SpeechSpan("konnichiwa", "ja"), span)
    }
}
