package co.fallsoft.vipi.pronunciation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class StudioPhraseResolverTest {

    @Test
    fun licenseId7StrictlyExcludedFromOpenLicenses() {
        assertFalse(StudioPhraseResolver.isOpenLicenseEligible(VpackLicense.STUDIO_VOICE))
        assertEquals(7, VpackLicense.STUDIO_VOICE.id)
        assertTrue(StudioPhraseResolver.isOpenLicenseEligible(VpackLicense.CC0_1_0))
        assertTrue(StudioPhraseResolver.isOpenLicenseEligible(VpackLicense.CC_BY_4_0))
        assertTrue(StudioPhraseResolver.isOpenLicenseEligible(VpackLicense.CC_BY_SA_4_0))
    }

    @Test
    fun highBitsBucketRoutingHonorsDynamicCatalogBucketCounts() {
        val hash = VpackBucketKey.termKeyHash64("en", "have you seen it")
        val expected64 = "%02x".format(((hash shr 58) and 0x3FUL).toInt())
        val expected128 = "%02x".format(((hash shr 57) and 0x7FUL).toInt())
        val expected256 = "%02x".format(((hash shr 56) and 0xFFUL).toInt())
        assertEquals(
            expected64,
            StudioPhraseResolver.routeBucketHex("en-US", "have you seen it", 64),
        )
        assertEquals(
            expected128,
            StudioPhraseResolver.routeBucketHex("en", "have you seen it", 128),
        )
        assertEquals(
            expected256,
            StudioPhraseResolver.routeBucketHex("en", "have you seen it", 256),
        )
        try {
            StudioPhraseResolver.routeBucketHex("en", "have you seen it", 100)
            fail("Non-power-of-two num_buckets must fail closed")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }

    @Test
    fun resolveSelectedPhraseEnforcesTwoToSixWordsAndSurrogateSafety() {
        val draft = "Hey Maya 👋, ¿cómo estás hoy? Let me know if you can come!"
        val selStart = draft.indexOf("¿cómo")
        val selEnd = draft.indexOf("hoy?") + "hoy?".length

        val resolved =
            StudioPhraseResolver.resolveSelectedPhrase(
                text = draft,
                selectionStartUtf16 = selStart,
                selectionEndUtf16 = selEnd,
                language = "es-MX",
            )
        assertNotNull(resolved)
        assertEquals("¿cómo estás hoy?", resolved!!.surfaceText)
        assertEquals("cómo estás hoy", resolved.canonicalKey)
        assertEquals("es", resolved.language)
        assertEquals(3, resolved.wordCount)

        // Reversed selection bounds resolve identically.
        assertEquals(
            resolved,
            StudioPhraseResolver.resolveSelectedPhrase(draft, selEnd, selStart, "es"),
        )

        // Collapsed cursor, 1-word selection, and 7-word selection must all return null.
        assertNull(StudioPhraseResolver.resolveSelectedPhrase(draft, selStart, selStart, "es"))
        val oneWordEnd = selStart + "¿cómo".length
        assertNull(StudioPhraseResolver.resolveSelectedPhrase(draft, selStart, oneWordEnd, "es"))
        assertNull(
            StudioPhraseResolver.resolveSelectedPhrase(
                "uno dos tres cuatro cinco seis siete",
                0,
                "uno dos tres cuatro cinco seis siete".length,
                "es",
            )
        )

        // Splitting an emoji surrogate pair at selection edge never crashes.
        val emojiLowIdx = draft.indexOf("👋") + 1
        val withEmoji = StudioPhraseResolver.resolveSelectedPhrase(draft, emojiLowIdx, selEnd, "es")
        assertNotNull(withEmoji)
        assertEquals("cómo estás hoy", withEmoji!!.canonicalKey)
    }

    @Test
    fun resolveFocusedPracticeRunMergesAdjacentConversationalPhraseRunsOnly() {
        // Non-adjacent words ("I want pan and agua") must stay isolated single-word taps.
        val nonAdjacent = "I want pan and agua"
        val panRange = 7..9
        val aguaRange = 15..18
        val focusedAgua =
            StudioPhraseResolver.resolveFocusedPracticeRun(
                practiceText = nonAdjacent,
                wordRangesUtf16 = listOf(panRange, aguaRange),
                focusedWordIndex = 1,
                language = "es",
            )!!
        assertEquals("agua", focusedAgua.text)
        assertEquals(15, focusedAgua.startUtf16)
        assertEquals(listOf(1), focusedAgua.wordIndices)
        assertFalse(focusedAgua.isStudioPhraseEligible)

        // Adjacent 3-word conversational phrase run ("Hey, ¿cómo estás hoy? See you") merges
        // whether user taps "cómo", "estás", or "hoy"!
        val adjacent = "Hey, ¿cómo estás hoy? See you"
        val r0 = adjacent.indexOf("cómo") until (adjacent.indexOf("cómo") + "cómo".length)
        val r1 = adjacent.indexOf("estás") until (adjacent.indexOf("estás") + "estás".length)
        val r2 = adjacent.indexOf("hoy") until (adjacent.indexOf("hoy") + "hoy".length)
        for (tapIdx in 0..2) {
            val run =
                StudioPhraseResolver.resolveFocusedPracticeRun(
                    practiceText = adjacent,
                    wordRangesUtf16 = listOf(r0, r1, r2),
                    focusedWordIndex = tapIdx,
                    language = "es",
                )!!
            assertEquals("cómo estás hoy", run.text)
            assertEquals(listOf(0, 1, 2), run.wordIndices)
            assertEquals(3, run.practiceWordCount)
            assertTrue(run.isStudioPhraseEligible)
        }
    }

    @Test
    fun greedySubPhrasePlannerPrefersLongestPhraseAndRespectsPunctuationBoundaries() {
        val localPhrases = setOf("have you", "have you seen it", "on the table", "it yes")
        val spans1 = PronunciationTextNormalizer.tokenize("Have you seen it on the table?", "en")
        val segments1 = StudioPhraseResolver.planGreedySubPhraseSpans(spans1) { it in localPhrases }
        assertEquals(
            listOf(
                PhraseStitchSegment.Phrase(0, 4, "have you seen it"),
                PhraseStitchSegment.Phrase(4, 7, "on the table"),
            ),
            segments1,
        )

        // Comma/clause boundary between "it" and "yes" MUST block "it yes" from bridging across
        // punctuation!
        val spans2 = PronunciationTextNormalizer.tokenize("I saw it, yes indeed", "en")
        val segments2 = StudioPhraseResolver.planGreedySubPhraseSpans(spans2) { it in localPhrases }
        assertTrue(segments2.none { it is PhraseStitchSegment.Phrase })
        assertEquals(5, segments2.size)
    }
}
