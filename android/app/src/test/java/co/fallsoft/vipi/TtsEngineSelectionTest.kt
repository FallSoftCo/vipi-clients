package co.fallsoft.vipi

import co.fallsoft.vipi.speech.GOOGLE_TTS_ENGINE
import co.fallsoft.vipi.speech.preferredTtsEngines
import co.fallsoft.vipi.speech.shouldTryNextTtsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsEngineSelectionTest {
    @Test
    fun samsungPrefersGoogleTtsBeforeSystemDefault() {
        val installed = setOf("com.samsung.SMT", GOOGLE_TTS_ENGINE)
        assertEquals(
            listOf(GOOGLE_TTS_ENGINE, null),
            preferredTtsEngines(installed, defaultEngine = "com.samsung.SMT"),
        )
        assertEquals(
            listOf(GOOGLE_TTS_ENGINE, null),
            preferredTtsEngines(installed, defaultEngine = null),
        )
    }

    @Test
    fun pixelDeduplicatesGoogleTtsWhenAlreadyDefault() {
        val installed = setOf(GOOGLE_TTS_ENGINE)
        assertEquals(
            listOf(GOOGLE_TTS_ENGINE),
            preferredTtsEngines(installed, defaultEngine = GOOGLE_TTS_ENGINE),
        )
        assertFalse(
            shouldTryNextTtsEngine(
                triedEngine = GOOGLE_TTS_ENGINE,
                nextEngine = null,
                reportedDefaultEngine = GOOGLE_TTS_ENGINE,
            )
        )
    }

    @Test
    fun fallsBackToDefaultOnlyWhenGoogleTtsNotInstalled() {
        assertEquals(listOf(null), preferredTtsEngines(setOf("com.samsung.SMT")))
        assertEquals(listOf(null), preferredTtsEngines(emptySet()))
        assertTrue(
            shouldTryNextTtsEngine(
                triedEngine = GOOGLE_TTS_ENGINE,
                nextEngine = null,
                reportedDefaultEngine = "com.samsung.SMT",
            )
        )
    }
}
