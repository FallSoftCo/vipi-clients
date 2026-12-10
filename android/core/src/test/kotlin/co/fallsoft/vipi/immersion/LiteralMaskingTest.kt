package co.fallsoft.vipi.immersion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiteralMaskingTest {
    @Test
    fun masksAndRestoresStrictlyAndFuzzilyWithSharedLinearHelper() {
        val original =
            "Check https://example.com/a_(b)?x=1, @dev_1, `val y = 2`, and <msg>tag</msg>."
        val withTags = LiteralMasking.mask(original, maskWrapperTags = true)
        assertFalse(withTags.masked.contains("<msg>"))
        assertFalse(withTags.masked.contains("</msg>"))
        assertEquals(
            original,
            LiteralMasking.restore(
                withTags.masked,
                withTags.placeholders,
                allowFuzzyCaseAndSpacing = false,
            ),
        )
        // Strict mode rejects lowercased or whitespace-split tokens (GenAI safety).
        val lowered = withTags.masked.replace("VURL0V", "vurl0v")
        assertNull(
            LiteralMasking.restore(lowered, withTags.placeholders, allowFuzzyCaseAndSpacing = false)
        )
        // Fuzzy mode recovers SentencePiece lowercasing and spacing (Bergamot safety).
        assertEquals(
            original,
            LiteralMasking.restore(
                lowered.replace("VCOD0V", "VCOD 0 V"),
                withTags.placeholders,
                allowFuzzyCaseAndSpacing = true,
            ),
        )

        val withoutTags = LiteralMasking.mask(original, maskWrapperTags = false)
        assertTrue(withoutTags.masked.contains("<msg>"))
        assertEquals(3, withoutTags.placeholders.size)
        assertEquals(
            original,
            LiteralMasking.restore(
                withoutTags.masked,
                withoutTags.placeholders,
                allowFuzzyCaseAndSpacing = true,
            ),
        )
    }

    @Test
    fun stripPlaceholdersAndTrailingUrlPunctuationRunInLinearTime() {
        val parensUrl = "https://vipi.app" + ")".repeat(65_000)
        val start = System.nanoTime()
        val maskedGenAi = GenAiTranslationPrompt.maskTechnicalLiterals(parensUrl)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L
        assertEquals("https://vipi.app", maskedGenAi.placeholders.single().original)
        assertTrue(
            "Expected linear GenAI masking (< 2000ms), took ${elapsedMs}ms",
            elapsedMs < 2000,
        )

        assertEquals(
            "https://vipi.app/{id}" to "}.",
            LiteralMasking.splitTrailingUrlPunctuation("https://vipi.app/{id}}."),
        )

        val manyHandles = (1..8_000).joinToString(" ") { "@u" }
        val masked = LiteralMasking.mask(manyHandles, maskWrapperTags = true)
        assertEquals(8_000, masked.placeholders.size)
        val stripped = LiteralMasking.stripPlaceholders(masked.masked, masked.placeholders)
        assertTrue(stripped.isBlank())
        assertEquals(
            manyHandles,
            LiteralMasking.restore(
                masked.masked,
                masked.placeholders,
                allowFuzzyCaseAndSpacing = false,
            ),
        )
    }
}
