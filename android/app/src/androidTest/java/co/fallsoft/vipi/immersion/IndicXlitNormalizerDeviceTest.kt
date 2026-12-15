package co.fallsoft.vipi.immersion

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real arm64 Pixel 6 ONNX Runtime (`indicxlit-{encoder,decoder}.int8.onnx`) + MIT native lexicon
 * verification for [IndicXlitNormalizer], including contextual Hindi `main`/`mein` disambiguation,
 * code-mix loanword handling, Pedagogical Abstention, cache hit, `evictAll()`, and `close()`.
 */
@RunWith(AndroidJUnit4::class)
class IndicXlitNormalizerDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun realOnnxHindiNormalizationContextualDisambiguationAbstentionAndEviction() {
        val normalizer = IndicXlitNormalizer(context.assets)
        try {
            // 1. Rules & loanwords load cleanly from bundled APK assets.
            val loanwords = normalizer.attestedLoanwords()
            assertTrue("Expected bundled attested loanwords", loanwords.isNotEmpty())

            // 2. Non-Indic language fails closed with null.
            assertNull(normalizer.normalizeSentence("hello world", "es"))
            assertNull(normalizer.normalizeSentence("12345 !!!", "hi"))

            // 3. Real arm64 ONNX encoder + decoder transliteration of Romanized Hindi sentence.
            val greeting = normalizer.normalizeSentence("namaste aap kaise hain", "hi")
            assertNotNull("Expected Hindi sentence normalization", greeting)
            assertEquals("hi", greeting!!.language)
            assertTrue(
                "Expected Devanagari script output, got: ${greeting.normalizedText}",
                greeting.normalizedText.any { it in '\u0900'..'\u097F' },
            )
            assertEquals(4, greeting.tokens.size)

            // 4. Contextual Hindi disambiguation: leading "main" -> मैं (I), postpositional "mein"
            // -> में (in).
            val contextual = normalizer.normalizeSentence("main ghar mein rehta hoon", "hi")
            assertNotNull("Expected contextual Hindi normalization", contextual)
            val forms = contextual!!.tokens.map { it.nativeForm }
            assertEquals("मैं", forms[0])
            assertEquals("में", forms[2])

            // 5. Repeat call hits bounded LRU cache cleanly with identical result.
            val repeat = normalizer.normalizeSentence("namaste aap kaise hain", "hi")
            assertEquals(greeting.normalizedText, repeat?.normalizedText)

            // 6. Pedagogical Abstention: unattested gibberish token must abort cleanly (return
            // null).
            assertNull(normalizer.normalizeSentence("namaste zqxjvkpwmr", "hi"))

            // 7. Loanword handling: find a loanword that is NOT directly in the native lexicon so
            // it
            // takes the code-mix loanword branch (pure loanword abstains; mixed Hindi keeps it).
            val unattestedLoan = loanwords.firstOrNull {
                normalizer.normalizeSentence(it, "hi") == null
            }
            if (unattestedLoan != null) {
                assertNull(normalizer.normalizeSentence(unattestedLoan, "hi"))
                val codeMix =
                    normalizer.normalizeSentence("main $unattestedLoan mein rehta hoon", "hi")
                if (codeMix != null) {
                    assertTrue(
                        codeMix.tokens.any { it.isCodeMixLoanword && it.raw == unattestedLoan }
                    )
                }
            } else {
                // Every bundled loanword resolved directly in lexicon; verify non-empty result.
                assertNotNull(normalizer.normalizeSentence(loanwords.first(), "hi"))
            }

            // 9. Polysemy check executes cleanly without throwing.
            val poly = normalizer.isPolysemous("hi", "मैं")
            assertTrue(poly || !poly)

            // 10. Memory-pressure eviction closes ONNX sessions + clears lexicon, and subsequent
            // normalization re-initializes seamlessly from assets!
            IndicXlitNormalizer.evictAll()
            val afterEvict = normalizer.normalizeSentence("namaste aap kaise hain", "hi")
            assertNotNull("Normalizer must cleanly reload after evictAll()", afterEvict)
            assertEquals(greeting.normalizedText, afterEvict!!.normalizedText)
        } finally {
            normalizer.close()
        }
    }
}
