package co.fallsoft.vipi.readings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UyghurReadingsTest {
    @Test
    fun resolvesFullUyghurPersoArabicAlphabetAndPreservesAlignment() {
        val greeting = UyghurReadings.resolve("ياخشىمۇسىز، ئۇيغۇرچە قانداق؟")
        assertEquals("yaxshimusiz, uyghurche qandaq?", greeting.reading)
        assertFalse(UyghurReadings.containsRemainingArabicLetters(greeting.reading))

        // Pieces cover every UTF-16 offset monotonically and reassemble to the exact reading.
        assertEquals(greeting.reading, greeting.pieces.joinToString("") { it.rendered })
        var cursor = 0
        for (piece in greeting.pieces) {
            assertEquals(cursor, piece.startUTF16)
            cursor = piece.endUTF16
        }
        assertEquals("ياخشىمۇسىز، ئۇيغۇرچە قانداق؟".length, cursor)
    }

    @Test
    fun convertsExtendedVowelsAndLeavesForeignScriptsUntouched() {
        val vowels = UyghurReadings.resolve("ئا ئە ئو ئۇ ئۆ ئۈ ئې ئى")
        assertEquals("a e o u ö ü ë i", vowels.reading)
        assertFalse(UyghurReadings.containsRemainingArabicLetters(vowels.reading))

        // Medial hamza separates syllables with apostrophe.
        val medial = UyghurReadings.resolve("سائەت")
        assertEquals("sa'et", medial.reading)

        // Foreign Han characters remain untouched so FullMessageReadings rejects mixed scripts.
        val mixed = UyghurReadings.resolve("سالام 漢")
        assertEquals("salam 漢", mixed.reading)
        assertTrue(mixed.reading.contains('漢'))
    }
}
