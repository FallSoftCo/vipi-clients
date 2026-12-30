package co.fallsoft.vipi.immersion

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import co.fallsoft.vipi.chat.TranscriptActions
import co.fallsoft.vipi.ui.VipiThemeId
import co.fallsoft.vipi.ui.VipiThemePalettes
import java.io.File
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the in-bubble morphing grammar UX (`0× → 1× → 2× → 1× → 0×`):
 * 1. State transitions through [GrammarPinchZoomPolicy] and [TranscriptActions] (including
 *    second-pinch promotion, continuous deep pinch, pinch-in reversal, and expanded-bubble hit
 *    priority).
 * 2. WCAG AA `>= 4.5:1` editorial ink contrast against actual incoming, outgoing, and surface
 *    backdrops across every [VipiThemeId] family in Light, Dark, and Increased Contrast modes.
 * 3. Structural invariants guaranteeing `1×` grammar replaces message text INSIDE the bubble (never
 *    detached below the bubble) in both 1:1 and Group rows, and `2×` opens a true full-screen
 *    `Dialog` (zero `ModalBottomSheet` or `grammar-sheet-1x` half-sheet drawer chrome).
 */
class GrammarBubbleMorphUnitTest {
    private fun androidAppRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            val candidate = File(dir, "app/src/main/java/co/fallsoft/vipi")
            if (candidate.isDirectory) return File(dir, "app")
            val nested = File(dir, "android/app/src/main/java/co/fallsoft/vipi")
            if (nested.isDirectory) return File(dir, "android/app")
            dir = dir.parentFile
        }
        error("Could not locate android/app from ${System.getProperty("user.dir")}")
    }

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = max(fg.luminance(), bg.luminance())
        val l2 = min(fg.luminance(), bg.luminance())
        return (l1 + 0.05f) / (l2 + 0.05f)
    }

    private fun registerGrammarMessage(
        actions: TranscriptActions,
        id: String,
        text: String,
        language: String,
        bounds: Rect,
        outgoing: Boolean = false,
    ) {
        actions.hits[id] =
            TranscriptActions.Hit(
                id = id,
                bounds = bounds,
                outgoing = outgoing,
                reply = {},
                actions = {},
            )
        actions.registerGrammarTargetFactory(id) {
            GrammarSheetTarget(
                messageId = id,
                text = text,
                language = language,
                initialZoomLevel = GrammarZoomLevel.INLINE.value,
            )
        }
    }

    @Test
    fun pinchZoomStateMachineCompletesZeroToOneToTwoToOneToZeroCycle() {
        val actions = TranscriptActions()
        val msgId = "msg-morph-1"
        registerGrammarMessage(
            actions = actions,
            id = msgId,
            text = "Ya voy en camino",
            language = "es",
            bounds = Rect(24f, 200f, 360f, 272f),
        )

        // 0× -> 1× (first pinch-out crosses RESTING_TO_INLINE_SCALE)
        val deadzone =
            GrammarPinchZoomPolicy.evaluateTransition(
                startLevel = GrammarZoomLevel.RESTING.value,
                currentLevel = GrammarZoomLevel.RESTING.value,
                scale = GrammarPinchZoomPolicy.RESTING_TO_INLINE_SCALE - 0.01f,
            )
        assertNull(deadzone)
        val toInline =
            GrammarPinchZoomPolicy.evaluateTransition(
                startLevel = GrammarZoomLevel.RESTING.value,
                currentLevel = GrammarZoomLevel.RESTING.value,
                scale = GrammarPinchZoomPolicy.RESTING_TO_INLINE_SCALE,
            )
        assertEquals(GrammarZoomLevel.INLINE.value, toInline)
        actions.openInlineGrammar(msgId)
        assertEquals(msgId, actions.inlineGrammarMessageId)
        assertNull(actions.grammarTarget)

        // 1× -> 2× (second pinch-out crosses INLINE_TO_FULL_SCALE)
        val toFull =
            GrammarPinchZoomPolicy.evaluateTransition(
                startLevel = GrammarZoomLevel.INLINE.value,
                currentLevel = GrammarZoomLevel.INLINE.value,
                scale = GrammarPinchZoomPolicy.INLINE_TO_FULL_SCALE,
            )
        assertEquals(GrammarZoomLevel.FULL.value, toFull)
        actions.promoteToFullGrammar(msgId, initialTokIdx = 1)
        assertEquals(msgId, actions.inlineGrammarMessageId)
        val promoted = actions.grammarTarget
        assertNotNull(promoted)
        assertEquals(GrammarZoomLevel.FULL.value, promoted?.initialZoomLevel)
        assertEquals(1, promoted?.initialTokIdx)
        assertEquals("Ya voy en camino", promoted?.text)

        // 2× -> 1× (pinch-in crosses FULL_TO_INLINE_SCALE, preserving expanded 1× bubble)
        val backToInline =
            GrammarPinchZoomPolicy.evaluateTransition(
                startLevel = GrammarZoomLevel.FULL.value,
                currentLevel = GrammarZoomLevel.FULL.value,
                scale = GrammarPinchZoomPolicy.FULL_TO_INLINE_SCALE,
            )
        assertEquals(GrammarZoomLevel.INLINE.value, backToInline)
        actions.grammarTarget = null
        assertEquals(msgId, actions.inlineGrammarMessageId)

        // 1× -> 0× (pinch-in crosses INLINE_TO_RESTING_SCALE, collapsing back to resting bubble)
        val backToResting =
            GrammarPinchZoomPolicy.evaluateTransition(
                startLevel = GrammarZoomLevel.INLINE.value,
                currentLevel = GrammarZoomLevel.INLINE.value,
                scale = GrammarPinchZoomPolicy.INLINE_TO_RESTING_SCALE,
            )
        assertEquals(GrammarZoomLevel.RESTING.value, backToResting)
        actions.collapseInlineGrammar(msgId)
        assertNull(actions.inlineGrammarMessageId)
        assertNull(actions.grammarTarget)
    }

    @Test
    fun continuousDeepPinchIneligibleGuardAndExpandedBubblePriorityWork() {
        val actions = TranscriptActions()
        registerGrammarMessage(
            actions = actions,
            id = "m-open",
            text = "Hola amigo",
            language = "es",
            bounds = Rect(24f, 180f, 380f, 340f),
        )
        registerGrammarMessage(
            actions = actions,
            id = "m-other",
            text = "Nos vemos",
            language = "es",
            bounds = Rect(24f, 360f, 300f, 430f),
        )

        // Continuous pinch from 0× past RESTING_TO_FULL_SCALE promotes straight to 2×.
        val directFull =
            GrammarPinchZoomPolicy.evaluateTransition(
                startLevel = GrammarZoomLevel.RESTING.value,
                currentLevel = GrammarZoomLevel.INLINE.value,
                scale = GrammarPinchZoomPolicy.RESTING_TO_FULL_SCALE,
            )
        assertEquals(GrammarZoomLevel.FULL.value, directFull)

        // Ineligible message ignores inline & full promotion.
        actions.openInlineGrammar("ineligible-callme")
        assertNull(actions.inlineGrammarMessageId)
        actions.promoteToFullGrammar("ineligible-callme")
        assertNull(actions.grammarTarget)

        // Switching 1× bubble cleanly moves inlineGrammarMessageId to the new bubble.
        actions.openInlineGrammar("m-open")
        assertEquals("m-open", actions.inlineGrammarMessageId)
        // Expanded 1× bubble takes priority inside its vertical band.
        assertEquals(
            "m-open",
            actions.resolveGrammarPinchTargetId(
                windowCentroid = Offset(200f, 352f),
                firstDownWindowPos = null,
                rowSlopPx = 28f,
            ),
        )
        actions.openInlineGrammar("m-other")
        assertEquals("m-other", actions.inlineGrammarMessageId)
        actions.collapseInlineGrammar("m-open")
        assertEquals("m-other", actions.inlineGrammarMessageId)
    }

    @Test
    fun editorialInkMeetsWcagContrastAcrossAllSixThemesAndBubbleBackdrops() {
        for (theme in VipiThemeId.entries) {
            for (dark in listOf(false, true)) {
                for (increased in listOf(false, true)) {
                    val palette = VipiThemePalettes.resolve(theme, dark, increased)
                    val surfaces =
                        listOf(
                            "incoming" to (palette.incoming to palette.ink),
                            "outgoing" to (palette.outgoing to palette.outgoingInk),
                            "surface" to (palette.surface to palette.ink),
                        )
                    for ((surfaceName, pair) in surfaces) {
                        val (bg, fallbackInk) = pair
                        val effectiveDark = bg.luminance() < 0.4f
                        for (role in GrammarPosRole.entries) {
                            val fg = role.editorialInkColor(effectiveDark, bg, fallbackInk)
                            val ratio = contrastRatio(fg, bg)
                            assertTrue(
                                "${theme.name} dark=$dark hc=$increased $surfaceName ${role.name} contrast $ratio must be >= 4.5:1",
                                ratio >= 4.5f,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun stripComments(src: String): String =
        src.replace(Regex("""/\*[\s\S]*?\*/"""), "").replace(Regex("""//[^\n]*"""), "")

    @Test
    fun directAndGroupRowsMorphInBubbleWithoutDetachedSectionAndPromoteFullScreen() {
        val mainDir = File(androidAppRoot(), "src/main/java/co/fallsoft/vipi")
        val friendRow = stripComments(File(mainDir, "chat/FriendConversationRow.kt").readText())
        val groupRow = stripComments(File(mainDir, "groups/GroupMessageRow.kt").readText())
        val zoomView = stripComments(File(mainDir, "immersion/GrammarZoomView.kt").readText())
        val zoomPane = stripComments(File(mainDir, "immersion/GrammarZoomPane.kt").readText())
        val anatomy =
            stripComments(File(mainDir, "immersion/GrammarAnatomyComponents.kt").readText())

        listOf("FriendConversationRow.kt" to friendRow, "GroupMessageRow.kt" to groupRow).forEach {
            (name, src) ->
            assertTrue(
                "$name must animate bubble container size via bubblePinchModifier",
                src.contains("animateContentSize(animationSpec = grammarBubbleSizeSpring(") ||
                    src.contains("animationSpec = grammarBubbleSizeSpring("),
            )
            assertTrue(
                "$name must morph message body inside AnimatedContent",
                src.contains("AnimatedContent(") && src.contains("grammarBubbleMorphTransition("),
            )
            assertTrue(
                "$name must render GrammarZoomInlineSection with LocalGrammarInlineBubbleStyle",
                src.contains("LocalGrammarInlineBubbleStyle provides") &&
                    src.contains("GrammarInlineBubbleStyle("),
            )
            assertTrue(
                "$name must supply backdrop matched to outgoing vs incoming fill",
                src.contains("backdrop = bubbleBackdrop") &&
                    src.contains("palette.outgoing else palette.incoming"),
            )
            assertTrue(
                "$name must suppress voice caption slot while inline grammar replaces it",
                src.contains("!inlineGrammarOpen"),
            )
            // Ensure no detached GrammarZoomInlineSection sits outside AnimatedContent after
            // VipiMessageMediaBody.
            val detachedIndex = src.indexOf("if (inlineGrammarOpen) {")
            assertEquals(
                "$name must not render a detached if (inlineGrammarOpen) block below the bubble",
                -1,
                detachedIndex,
            )
        }

        // True full-screen 2× presentation (zero ModalBottomSheet or half-sheet drawer chrome).
        assertFalse(zoomView.contains("ModalBottomSheet"))
        assertFalse(zoomView.contains("grammar-sheet-1x"))
        assertFalse(zoomView.contains("GrammarSheetHeader"))
        assertTrue(zoomView.contains("usePlatformDefaultWidth = false"))
        assertTrue(zoomView.contains("decorFitsSystemWindows = false"))
        assertTrue(zoomView.contains("StatusBarHeaderAppearanceEffect("))
        assertTrue(zoomView.contains(".statusBarsPadding()"))
        assertTrue(zoomView.contains(".navigationBarsPadding()"))
        assertTrue(
            zoomView.contains("GrammarFullScreenPane(") &&
                zoomView.contains("initialZoomLevel: Int = GrammarZoomLevel.FULL.value")
        )
        assertTrue(zoomView.contains("LocalGrammarBackdrop provides resolvedBackdrop"))
        assertTrue(zoomView.contains("LocalGrammarDividerColor provides hairlineColor"))
        assertTrue(zoomPane.contains("grammar-fullscreen-2x"))
        assertTrue(zoomPane.contains(".statusBarsPadding()"))
        assertTrue(zoomPane.contains(".navigationBarsPadding()"))
        assertTrue(anatomy.contains("val LocalGrammarBackdrop"))
        assertTrue(anatomy.contains("val LocalGrammarDividerColor"))
        assertTrue(anatomy.contains("compactHeader: Boolean = false"))
    }
}
