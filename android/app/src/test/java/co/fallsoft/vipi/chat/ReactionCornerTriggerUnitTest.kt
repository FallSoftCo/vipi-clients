package co.fallsoft.vipi.chat

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReactionCornerTriggerUnitTest {
    private val oneX = Density(1f)
    private val pixel6 = Density(2.75f)

    private fun registerHit(
        actions: TranscriptActions,
        id: String,
        bounds: Rect,
        outgoing: Boolean,
    ): TranscriptActions.Hit {
        val hit =
            TranscriptActions.Hit(
                id = id,
                bounds = bounds,
                outgoing = outgoing,
                reply = {},
                actions = {},
            )
        actions.hits[id] = hit
        return hit
    }

    @Test
    fun badgeOutsideBubbleTriggersInLtrAndRtlForIncomingAndOutgoing() {
        data class Case(
            val label: String,
            val outgoing: Boolean,
            val rtl: Boolean,
            val bounds: Rect,
            val outerDirection: Float,
        )
        val cases =
            listOf(
                Case(
                    "LTR incoming",
                    outgoing = false,
                    rtl = false,
                    Rect(20f, 100f, 220f, 160f),
                    1f,
                ),
                Case(
                    "LTR outgoing",
                    outgoing = true,
                    rtl = false,
                    Rect(120f, 100f, 320f, 160f),
                    -1f,
                ),
                Case(
                    "RTL incoming",
                    outgoing = false,
                    rtl = true,
                    Rect(120f, 100f, 320f, 160f),
                    -1f,
                ),
                Case("RTL outgoing", outgoing = true, rtl = true, Rect(20f, 100f, 220f, 160f), 1f),
            )

        for (density in listOf(oneX, pixel6)) {
            val d = density.density
            for (case in cases) {
                val actions = TranscriptActions()
                val scaledBounds =
                    Rect(
                        left = case.bounds.left * d,
                        top = case.bounds.top * d,
                        right = case.bounds.right * d,
                        bottom = case.bounds.bottom * d,
                    )
                val hit = registerHit(actions, case.label, scaledBounds, case.outgoing)
                val outerEdgeX =
                    if (case.outerDirection > 0f) scaledBounds.right else scaledBounds.left
                val innerEdgeX =
                    if (case.outerDirection > 0f) scaledBounds.left else scaledBounds.right

                // 12.dp outside the top-outer edge hits cleanly.
                val twelveDpOutside =
                    Offset(
                        x = outerEdgeX + case.outerDirection * 12f * d,
                        y = scaledBounds.top + 8f * d,
                    )
                assertSame(
                    "${case.label} @ ${d}x 12dp outside",
                    hit,
                    actions.hitReactionCornerAt(twelveDpOutside, case.rtl, density),
                )

                // Exact visible chip center (gap + radius outside, centerY from top) hits cleanly.
                val chipCenterOffsetX =
                    with(density) {
                        (REACTION_HINT_OUTER_GAP + REACTION_HINT_CHIP_DIAMETER / 2).toPx()
                    }
                val chipCenterY =
                    scaledBounds.top + with(density) { REACTION_HINT_CENTER_Y_FROM_TOP.toPx() }
                val chipCenter =
                    Offset(
                        x = outerEdgeX + case.outerDirection * chipCenterOffsetX,
                        y = chipCenterY,
                    )
                assertSame(
                    "${case.label} @ ${d}x chip center",
                    hit,
                    actions.hitReactionCornerAt(chipCenter, case.rtl, density),
                )

                // 12.dp above the bubble top edge on the outer edge hits cleanly (within 14dp cap).
                val aboveOuter =
                    Offset(
                        x = outerEdgeX + case.outerDirection * 12f * d,
                        y = scaledBounds.top - 12f * d,
                    )
                assertSame(
                    "${case.label} @ ${d}x 12dp above",
                    hit,
                    actions.hitReactionCornerAt(aboveOuter, case.rtl, density),
                )

                // 18.dp above the bubble top edge misses so it never steals a bubble above.
                val tooFarAbove =
                    Offset(
                        x = outerEdgeX + case.outerDirection * 12f * d,
                        y = scaledBounds.top - 18f * d,
                    )
                assertNull(
                    "${case.label} @ ${d}x 18dp above misses",
                    actions.hitReactionCornerAt(tooFarAbove, case.rtl, density),
                )

                // Inner edge opposite the badge does not trigger reactions.
                val innerPoint =
                    Offset(
                        x = innerEdgeX - case.outerDirection * 12f * d,
                        y = scaledBounds.top + 8f * d,
                    )
                assertNull(
                    "${case.label} @ ${d}x inner side",
                    actions.hitReactionCornerAt(innerPoint, case.rtl, density),
                )

                // Bubble center remains free for text taps and hold-to-reveal.
                assertNull(
                    "${case.label} @ ${d}x bubble center",
                    actions.hitReactionCornerAt(scaledBounds.center, case.rtl, density),
                )

                // Far beyond outward padding misses cleanly.
                val farOutside =
                    Offset(
                        x = outerEdgeX + case.outerDirection * 42f * d,
                        y = scaledBounds.top + 10f * d,
                    )
                assertNull(
                    "${case.label} @ ${d}x far outside",
                    actions.hitReactionCornerAt(farOutside, case.rtl, density),
                )
            }
        }
    }

    @Test
    fun shortOneLineBubbleTightensDownwardAndUpwardBoundsToProtectHoldToReveal() {
        for (density in listOf(oneX, pixel6)) {
            val d = density.density
            val bubble = Rect(left = 20f * d, top = 200f * d, right = 140f * d, bottom = 244f * d)
            val maxUpwardPx = with(density) { 14.dp.toPx() }
            val minOutwardPx = with(density) { 28.dp.toPx() }
            val expectedDownwardPx = bubble.height * REACTION_CORNER_DOWNWARD_HEIGHT_RATIO

            for (rtl in listOf(false, true)) {
                for (outgoing in listOf(false, true)) {
                    val zone = reactionCornerHitRect(bubble, outgoing, rtl, density)
                    val outerOnRight = if (rtl) outgoing else !outgoing
                    val outwardReach =
                        if (outerOnRight) zone.right - bubble.right else bubble.left - zone.left
                    assertTrue(
                        "outward >= 28dp (was ${outwardReach / d}dp)",
                        outwardReach >= minOutwardPx - 0.5f,
                    )
                    val upwardReach = bubble.top - zone.top
                    assertTrue(
                        "upward <= 14dp (was ${upwardReach / d}dp)",
                        upwardReach <= maxUpwardPx + 0.5f,
                    )
                    val downwardReach = zone.bottom - bubble.top
                    assertEquals(expectedDownwardPx, downwardReach, 0.5f)
                    assertTrue(
                        "downward <= 45% of 1-line bubble height",
                        downwardReach <= bubble.height * 0.45f + 0.5f,
                    )

                    // Center and lower half of a 1-line bubble stay free for Hold-to-Reveal.
                    val actions = TranscriptActions()
                    registerHit(actions, "short", bubble, outgoing)
                    assertNull(actions.hitReactionCornerAt(bubble.center, rtl, density))
                    val outerEdgeX = if (outerOnRight) bubble.right else bubble.left
                    val lowerOuter =
                        Offset(
                            x = outerEdgeX + (if (outerOnRight) -6f else 6f) * d,
                            y = bubble.top + bubble.height * 0.65f,
                        )
                    assertNull(actions.hitReactionCornerAt(lowerOuter, rtl, density))
                }
            }
        }
    }

    @Test
    fun narrowBubbleStillHitsOutsideCornerAndIgnoresEmptyBounds() {
        val actions = TranscriptActions()
        registerHit(actions, "empty", Rect.Zero, outgoing = false)
        assertNull(actions.hitReactionCornerAt(Offset(0f, 0f), rtl = false, density = oneX))

        val narrow = Rect(left = 40f, top = 100f, right = 84f, bottom = 144f) // 44dp x 44dp ("Ok")
        val narrowHit = registerHit(actions, "narrow", narrow, outgoing = false)
        val zone = reactionCornerHitRect(narrow, outgoing = false, rtl = false, density = oneX)
        assertEquals(52f, zone.width, 0.01f)
        assertEquals(33.8f, zone.height, 0.05f)
        assertNull(actions.hitReactionCornerAt(narrow.center, rtl = false, density = oneX))
        assertSame(
            narrowHit,
            actions.hitReactionCornerAt(Offset(narrow.right + 12f, narrow.top + 8f), false, oneX),
        )
    }

    @Test
    fun containingBubbleWinsAndOutsideOverlapIsOrderIndependent() {
        val upper = Rect(left = 20f, top = 100f, right = 140f, bottom = 144f)
        val lower = Rect(left = 20f, top = 152f, right = 140f, bottom = 196f)
        // Touch inside upper's bottom-right corner — within lower's 14dp upward slop!
        val insideUpperLowerRight = Offset(x = 135f, y = 142f)

        val actionsA = TranscriptActions()
        registerHit(actionsA, "upper", upper, outgoing = false)
        registerHit(actionsA, "lower", lower, outgoing = false)
        assertNull(actionsA.hitReactionCornerAt(insideUpperLowerRight, rtl = false, density = oneX))

        val actionsB = TranscriptActions()
        registerHit(actionsB, "lower", lower, outgoing = false)
        registerHit(actionsB, "upper", upper, outgoing = false)
        assertNull(actionsB.hitReactionCornerAt(insideUpperLowerRight, rtl = false, density = oneX))

        // Outside both bubble bodies, equidistant overlap chooses deterministically by corner
        // anchor.
        val nearUpperCorner = Offset(x = 152f, y = 112f)
        val nearLowerCorner = Offset(x = 152f, y = 150f)
        assertEquals(
            "upper",
            actionsA.hitReactionCornerAt(nearUpperCorner, rtl = false, density = oneX)?.id,
        )
        assertEquals(
            "upper",
            actionsB.hitReactionCornerAt(nearUpperCorner, rtl = false, density = oneX)?.id,
        )
        assertEquals(
            "lower",
            actionsA.hitReactionCornerAt(nearLowerCorner, rtl = false, density = oneX)?.id,
        )
        assertEquals(
            "lower",
            actionsB.hitReactionCornerAt(nearLowerCorner, rtl = false, density = oneX)?.id,
        )
    }

    @Test
    fun interactiveCornerBadgeAndInlineGrammarSuppressParentGestures() {
        val gestures = co.fallsoft.vipi.immersion.FullMessageGestures()
        val bubble = Rect(left = 20f, top = 100f, right = 220f, bottom = 180f)
        var tapped = false
        gestures.register("m1", bubble) { tapped = true }
        gestures.registerBubble("m1", bubble)
        registerHit(gestures.actions, "m1", bubble, outgoing = false)

        // Register interactive reaction hint covering the top-outer shoulder.
        val hintRect = Rect(left = 216f, top = 90f, right = 264f, bottom = 138f)
        gestures.actions.registerInteractiveCornerBounds("hint:m1", hintRect)
        val badgePoint = Offset(230f, 110f)
        assertTrue(gestures.actions.isInsideInteractiveCornerBadge(badgePoint))
        assertNull(gestures.actions.hitReactionCornerAt(badgePoint, rtl = false, density = oneX))
        gestures.beginPress(badgePoint)
        assertNull(gestures.pressedMessageId)
        gestures.tap(badgePoint)
        assertTrue(!tapped)

        // Register inline 1x grammar card inside bubble.
        val grammarRect = Rect(left = 28f, top = 128f, right = 212f, bottom = 176f)
        gestures.registerInlineGrammarBounds("m1", grammarRect)
        val grammarPoint = Offset(100f, 150f)
        assertTrue(gestures.isInsideInlineGrammar(grammarPoint))
        gestures.beginPress(grammarPoint)
        assertNull(gestures.pressedMessageId)
        gestures.tap(grammarPoint)
        assertTrue(!tapped)

        // Outside both exclusions, bubble press/tap still works normally.
        val bodyPoint = Offset(100f, 112f)
        gestures.beginPress(bodyPoint)
        assertEquals("m1", gestures.pressedMessageId)
        gestures.tap(bodyPoint)
        assertTrue(tapped)
    }

    @Test
    fun resolveGrammarPinchTargetCapturesWhitespaceAroundShortBubble() {
        val actions = TranscriptActions()
        val shortBubble = Rect(left = 20f, top = 200f, right = 110f, bottom = 244f)
        registerHit(actions, "hola", shortBubble, outgoing = false)
        actions.registerGrammarTargetFactory("hola") {
            co.fallsoft.vipi.immersion.GrammarSheetTarget("hola", "Hola", "es")
        }

        // Centroid sits in whitespace to the right and slightly above the 1-line "Hola" bubble.
        val resolved =
            actions.resolveGrammarPinchTargetId(
                windowCentroid = Offset(x = 220f, y = 186f),
                firstDownWindowPos = Offset(x = 60f, y = 220f),
                rowSlopPx = 28f,
            )
        assertEquals("hola", resolved)

        // Even if neither finger is inside the tiny bubble bounds, vertical band still resolves it.
        val whitespaceOnly =
            actions.resolveGrammarPinchTargetId(
                windowCentroid = Offset(x = 240f, y = 210f),
                firstDownWindowPos = Offset(x = 200f, y = 210f),
                rowSlopPx = 28f,
            )
        assertEquals("hola", whitespaceOnly)
    }
}
