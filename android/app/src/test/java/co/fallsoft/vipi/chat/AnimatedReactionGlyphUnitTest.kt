package co.fallsoft.vipi.chat

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimatedReactionGlyphUnitTest {

    @Test
    fun normalizeStripsVariationSelectorsAndWhitespace() {
        assertEquals("\u2764", normalizeReactionEmoji("❤️"))
        assertEquals("\u2764", normalizeReactionEmoji("❤"))
        assertEquals("\u2764", normalizeReactionEmoji("  ❤\uFE0F  "))
        assertEquals("\u2764", normalizeReactionEmoji("❤\uFE0E"))
        assertEquals("👍", normalizeReactionEmoji("👍\uFE0F"))
    }

    @Test
    fun allElevenCanonicalReactionsResolveToBespokeKinds() {
        assertEquals(ReactionGlyphKind.HEART, resolveReactionGlyphKind("❤️"))
        assertEquals(ReactionGlyphKind.HEART, resolveReactionGlyphKind("❤"))
        assertEquals(ReactionGlyphKind.THUMBS_UP, resolveReactionGlyphKind("👍"))
        assertEquals(ReactionGlyphKind.LAUGH, resolveReactionGlyphKind("😂"))
        assertEquals(ReactionGlyphKind.WOW, resolveReactionGlyphKind("😮"))
        assertEquals(ReactionGlyphKind.SAD, resolveReactionGlyphKind("😢"))
        assertEquals(ReactionGlyphKind.PRAY, resolveReactionGlyphKind("🙏"))
        assertEquals(ReactionGlyphKind.FIRE, resolveReactionGlyphKind("🔥"))
        assertEquals(ReactionGlyphKind.HEART_EYES, resolveReactionGlyphKind("😍"))
        assertEquals(ReactionGlyphKind.CLAP, resolveReactionGlyphKind("👏"))
        assertEquals(ReactionGlyphKind.SPARKLES, resolveReactionGlyphKind("✨"))
        assertEquals(ReactionGlyphKind.HUNDRED, resolveReactionGlyphKind("💯"))
    }

    @Test
    fun skinToneVariantsAndUnknownEmojisFallBackToGeneric() {
        assertEquals(ReactionGlyphKind.GENERIC, resolveReactionGlyphKind("👍🏽"))
        assertEquals(ReactionGlyphKind.GENERIC, resolveReactionGlyphKind("🙏🏻"))
        assertEquals(ReactionGlyphKind.GENERIC, resolveReactionGlyphKind("👏🏿"))
        assertEquals(ReactionGlyphKind.GENERIC, resolveReactionGlyphKind("🎉"))
        assertEquals(ReactionGlyphKind.GENERIC, resolveReactionGlyphKind("☕"))
        assertEquals(ReactionGlyphKind.GENERIC, resolveReactionGlyphKind(""))
    }

    @Test
    fun burstDurationsStayWithinHighPerformanceOneShotBudget() {
        ReactionGlyphKind.entries.forEach { kind ->
            assert(kind.durationMs in 520..680) {
                "Expected ${kind.name} duration in 520..680ms, got ${kind.durationMs}"
            }
        }
    }

    @Test
    fun accessibilityLabelsMapAllCanonicalKindsAndFallbackForGeneric() {
        val seenIds = mutableSetOf<Int>()
        ReactionGlyphKind.entries.forEach { kind ->
            val resId = reactionGlyphLabelRes(kind)
            if (kind == ReactionGlyphKind.GENERIC) {
                assertNull(resId)
            } else {
                assertNotNull("Expected label resource for $kind", resId)
                assertTrue("Duplicate label resource for $kind", seenIds.add(resId!!))
            }
        }
        assertEquals("res:heart", reactionAccessibilityLabel("❤️") { "res:heart" })
        assertEquals("👍🏽", reactionAccessibilityLabel("👍🏽") { "should-not-use" })
        assertEquals("🎉", reactionAccessibilityLabel("🎉") { "should-not-use" })
    }

    @Test
    fun toggleReactionSelectionHandlesVariationSelectors() {
        assertNull(toggleReactionSelection("❤️", "❤"))
        assertNull(toggleReactionSelection("❤", "❤️"))
        assertNull(toggleReactionSelection("👍\uFE0F", "👍"))
        assertEquals("😂", toggleReactionSelection("❤️", "😂"))
        assertEquals("❤️", toggleReactionSelection(null, "❤️"))
        assertNull(toggleReactionSelection("❤️", null))
    }

    @Test
    fun laughMouthAlignsFlushWithTeethAndSadTeardropIsContinuous() {
        val mouthFlatTopRatio = LAUGH_MOUTH_TOP_OFFSET_RATIO + LAUGH_MOUTH_HEIGHT_RATIO * 0.5f
        assertEquals(LAUGH_TEETH_TOP_OFFSET_RATIO, mouthFlatTopRatio, 0.0001f)

        assertEquals(0f, sadTearSlideFraction(0f), 0.0001f)
        assertEquals(0.58f, sadTearSlideFraction(1f), 0.0001f)
        var prev = sadTearSlideFraction(0f)
        for (i in 1..100) {
            val cur = sadTearSlideFraction(i / 100f)
            assertTrue(
                "Teardrop jumped from $prev to $cur at t=${i / 100f}",
                abs(cur - prev) < 0.03f,
            )
            prev = cur
        }
    }
}
