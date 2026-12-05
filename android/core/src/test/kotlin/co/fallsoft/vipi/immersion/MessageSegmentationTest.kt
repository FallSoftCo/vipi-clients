package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.MessageSegmentation
import co.fallsoft.vipi.immersion.ScriptRunKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageSegmentationTest {
    @Test
    fun shortTargetHypothesisMatchesBelowHighConfidenceThresholdAndRejectsMixedOrCognates() {
        assertTrue(
            MessageSegmentation.matchesShortTarget(
                "como estas",
                target = "es",
                source = "en",
                hypotheses = listOf("es" to 0.55f, "pt" to 0.12f),
            )
        )
        assertTrue(
            MessageSegmentation.matchesShortTarget(
                "buenos días",
                target = "es",
                source = "en",
                hypotheses = listOf("es" to 0.38f),
            )
        )
        assertFalse(
            MessageSegmentation.matchesShortTarget(
                "Chocolate",
                target = "es",
                source = "en",
                hypotheses = listOf("es" to 0.52f, "en" to 0.44f),
            )
        )
        assertFalse(
            MessageSegmentation.matchesShortTarget(
                "Hola, can we meet?",
                target = "es",
                source = "en",
                hypotheses = listOf("es" to 0.62f, "en" to 0.25f),
            )
        )
    }

    @Test
    fun binaryRoutingBlocksThirdLanguageOnShortAmbiguousInput() {
        val nlShort =
            MessageSegmentation.classifySegment(
                "Water, water!",
                source = "en",
                target = "es",
                hypotheses = listOf("nl" to 0.85f, "en" to 0.09f),
                tokenCountProvider = { _, _ -> 2 },
            )
        assertEquals("en", nlShort.language)
        assertFalse(nlShort.mixedDistinctScripts)

        val genuineThird =
            MessageSegmentation.classifySegment(
                "Bonjour mon ami.",
                source = "en",
                target = "es",
                hypotheses = listOf("fr" to 0.96f, "en" to 0.02f),
                tokenCountProvider = { _, _ -> 3 },
            )
        assertEquals("fr", genuineThird.language)
    }

    @Test
    fun ellNonLatinToEnglishRecognizesShortAndMixedMessagesProperly() {
        val pureEnglishShort =
            MessageSegmentation.classifySegment(
                "Good morning!",
                source = "ja",
                target = "en",
                hypotheses = emptyList(),
                tokenCountProvider = { _, _ -> 2 },
            )
        assertEquals("en", pureEnglishShort.language)
        assertFalse(pureEnglishShort.mixedDistinctScripts)

        val mixedArabicEnglish =
            MessageSegmentation.classifySegment(
                "أريد coffee جداً",
                source = "ar",
                target = "en",
                hypotheses = listOf("en" to 0.6f, "ar" to 0.4f),
            )
        assertEquals("ar", mixedArabicEnglish.language)
        assertTrue(mixedArabicEnglish.mixedDistinctScripts)
    }

    @Test
    fun scriptRunsIsolateForeignTokensWithoutDroppingSpacing() {
        val enJa = "Let's eat 寿司 today!"
        val runs = MessageSegmentation.scriptRuns(enJa, "en", "ja")
        assertEquals(
            listOf("Let's eat", " ", "寿司", " ", "today!"),
            runs.map { enJa.substring(it.start, it.end) },
        )
        assertEquals(
            listOf(
                ScriptRunKind.SOURCE,
                ScriptRunKind.LITERAL,
                ScriptRunKind.TARGET,
                ScriptRunKind.LITERAL,
                ScriptRunKind.SOURCE,
            ),
            runs.map { it.kind },
        )

        val arEn = "أريد coffee جداً"
        val arRuns = MessageSegmentation.scriptRuns(arEn, "ar", "en")
        assertEquals(
            listOf("أريد", " ", "coffee", " ", "جداً"),
            arRuns.map { arEn.substring(it.start, it.end) },
        )
    }

    @Test
    fun sentenceRangesSplitMultipleSentencesWhilePreservingUrlsAndDecimals() {
        val mixed = "Hola. Can we meet at 6?"
        val parts =
            MessageSegmentation.sentenceRanges(mixed).map { mixed.substring(it.first, it.last + 1) }
        assertEquals(listOf("Hola.", "Can we meet at 6?"), parts)

        val cjk = "駅に着いたよ。Can you see me?"
        val cjkParts =
            MessageSegmentation.sentenceRanges(cjk).map { cjk.substring(it.first, it.last + 1) }
        assertEquals(listOf("駅に着いたよ。", "Can you see me?"), cjkParts)

        val url = "Check https://example.com/v1.2 today!"
        val urlParts =
            MessageSegmentation.sentenceRanges(url).map { url.substring(it.first, it.last + 1) }
        assertEquals(listOf("Check https://example.com/v1.2 today!"), urlParts)

        val multiLine = "Buenos días\nCan we meet?"
        val lineParts =
            MessageSegmentation.sentenceRanges(multiLine).map {
                multiLine.substring(it.first, it.last + 1)
            }
        assertEquals(listOf("Buenos días", "Can we meet?"), lineParts)
    }
}
