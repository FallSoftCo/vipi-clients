package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.IntelligibilityIpaDiffCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave2FRecallAndKaraokeUnitTest {
    @Test
    fun photoVisionRecallGradesExactDiacriticAndRetryAndGraduates() {
        val recall = PhotoVisionRecallState()
        assertFalse(recall.recallMode)
        assertFalse(recall.isBlurred("tag-1"))

        recall.toggleRecallMode()
        assertTrue(recall.recallMode)
        assertTrue(recall.isBlurred("tag-1"))
        recall.selectForRecall("tag-1")

        // Wrong guess stays blurred
        recall.attemptText = "libro"
        val retry = recall.submitAttempt("tag-1", "café")
        assertEquals(IntelligibilityIpaDiffCore.RecallOutcome.RETRY, retry)
        assertTrue(recall.isBlurred("tag-1"))

        // Close diacritic reveals with accent hint
        recall.attemptText = "cafe"
        val close = recall.submitAttempt("tag-1", "café")
        assertEquals(IntelligibilityIpaDiffCore.RecallOutcome.CLOSE_DIACRITIC, close)
        assertFalse(recall.isBlurred("tag-1"))

        // Exact match reveals AND triggers active-production graduation callback
        recall.selectForRecall("tag-2")
        assertTrue(recall.isBlurred("tag-2"))
        var graduated: String? = null
        recall.attemptText = "Cà phê"
        val exact = recall.submitAttempt("tag-2", "cà phê") { graduated = it }
        assertEquals(IntelligibilityIpaDiffCore.RecallOutcome.EXACT, exact)
        assertFalse(recall.isBlurred("tag-2"))
        assertEquals("cà phê", graduated)
    }

    @Test
    fun readerKaraokeAdvancesMonotonicallyAcrossParagraphAndCompletes() {
        val karaoke = ReaderKaraokeState()
        assertFalse(karaoke.active)

        karaoke.start("Hola buenos días amigo", index = 0)
        assertTrue(karaoke.active)
        assertEquals(4, karaoke.words.size)
        assertEquals(0, karaoke.cursor)

        val u1 = karaoke.applySpokenTranscript("hola buenos")
        assertEquals(2, u1.nextCursor)
        assertEquals(listOf(0, 1), u1.newlyClearedIndices)
        assertEquals(0.5, karaoke.completedFraction, 1e-6)
        assertFalse(karaoke.isParagraphComplete)

        // Accessible 1-tap word step
        karaoke.advanceOneWord()
        assertEquals(3, karaoke.cursor)
        karaoke.applySpokenTranscript("amigo")
        assertEquals(4, karaoke.cursor)
        assertTrue(karaoke.isParagraphComplete)
        assertEquals(1.0, karaoke.completedFraction, 1e-6)
    }
}
