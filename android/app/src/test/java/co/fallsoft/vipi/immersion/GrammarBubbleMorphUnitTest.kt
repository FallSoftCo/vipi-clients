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

    private fun extractBlockBody(src: String, startMarker: String): String {
        val markerIdx = src.indexOf(startMarker)
        assertTrue("Expected marker '$startMarker' to exist", markerIdx >= 0)
        val openParen = src.indexOf('(', markerIdx)
        assertTrue("Expected '(' after '$startMarker'", openParen >= 0)
        var parenDepth = 0
        var closeParen = -1
        for (i in openParen until src.length) {
            when (src[i]) {
                '(' -> parenDepth++
                ')' -> {
                    parenDepth--
                    if (parenDepth == 0) {
                        closeParen = i
                        break
                    }
                }
            }
        }
        assertTrue("Unbalanced parentheses after '$startMarker'", closeParen >= 0)
        val openBrace = src.indexOf('{', closeParen)
        assertTrue("Expected '{' after parameter list of '$startMarker'", openBrace >= 0)
        val closeBrace = matchingCloseBrace(src, openBrace)
        assertTrue("Unbalanced braces after '$startMarker'", closeBrace >= 0)
        return src.substring(openBrace + 1, closeBrace)
    }

    private fun removeGuardedBlocks(src: String, conditionRegex: Regex): String {
        var result = src
        while (true) {
            val match = conditionRegex.find(result) ?: break
            val openBrace = result.indexOf('{', match.range.last)
            if (openBrace < 0) break
            var depth = 0
            var closeBrace = -1
            for (i in openBrace until result.length) {
                when (result[i]) {
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            closeBrace = i
                            break
                        }
                    }
                }
            }
            if (closeBrace < 0) break
            result = result.removeRange(match.range.first, closeBrace + 1)
        }
        return result
    }

    private fun matchingCloseBrace(src: String, openBrace: Int): Int {
        var depth = 0
        for (i in openBrace until src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }

    private fun removeElseOfGuardedBlocks(src: String, conditionRegex: Regex): String {
        var result = src
        var searchFrom = 0
        while (true) {
            val match = conditionRegex.find(result, searchFrom) ?: break
            val ifOpen = result.indexOf('{', match.range.last)
            if (ifOpen < 0) break
            val ifClose = matchingCloseBrace(result, ifOpen)
            if (ifClose < 0) break
            val elseMatch = Regex("""^\s*else\s*\{""").find(result.substring(ifClose + 1))
            if (elseMatch != null) {
                val elseStart = ifClose + 1
                val elseOpen = elseStart + elseMatch.range.last
                val elseClose = matchingCloseBrace(result, elseOpen)
                if (elseClose >= 0) {
                    result = result.removeRange(elseStart, elseClose + 1)
                }
            }
            searchFrom = ifClose + 1
        }
        return result
    }

    @Test
    fun inlineBubbleCustomAccessibilityActionsExposeExpandAndCollapse() {
        var expandCalls = 0
        var collapseCalls = 0
        val readyActions =
            buildGrammarInlineCustomActions(
                expandLabel = "Full breakdown",
                collapseLabel = "Close",
                canExpand = true,
                onExpand = { expandCalls++ },
                onCollapse = { collapseCalls++ },
            )
        assertEquals(listOf("Full breakdown", "Close"), readyActions.map { it.label })
        assertTrue(readyActions[0].action())
        assertEquals(1, expandCalls)
        assertEquals(0, collapseCalls)
        assertTrue(readyActions[1].action())
        assertEquals(1, collapseCalls)

        val unreadyActions =
            buildGrammarInlineCustomActions(
                expandLabel = "Full breakdown",
                collapseLabel = "Close",
                canExpand = false,
                onExpand = { expandCalls++ },
                onCollapse = { collapseCalls++ },
            )
        assertEquals(listOf("Close"), unreadyActions.map { it.label })
        assertTrue(unreadyActions[0].action())
        assertEquals(1, expandCalls)
        assertEquals(2, collapseCalls)
    }

    @Test
    fun simplifiedOneXInBubbleAndTwoXFullScreenOmitExtraControlsAndLegends() {
        val mainDir = File(androidAppRoot(), "src/main/java/co/fallsoft/vipi")
        val zoomView = stripComments(File(mainDir, "immersion/GrammarZoomView.kt").readText())
        val zoomPane = stripComments(File(mainDir, "immersion/GrammarZoomPane.kt").readText())
        val anatomy =
            stripComments(File(mainDir, "immersion/GrammarAnatomyComponents.kt").readText())

        // 1× in-bubble section: header bar + speaker/expand/close buttons strictly excluded when
        // inBubble == true; TalkBack custom actions and resting bubble padding remain attached.
        val inlineSectionBody = extractBlockBody(zoomView, "internal fun GrammarZoomInlineSection(")
        val inlineSectionWithoutNonBubbleBlocks =
            removeGuardedBlocks(inlineSectionBody, Regex("""if\s*\(\s*!inBubble\s*\)\s*"""))
        assertFalse(
            "1× in-bubble grammar must not render language/offline header label",
            inlineSectionWithoutNonBubbleBlocks.contains("grammar-inline-lang-label"),
        )
        assertFalse(
            "1× in-bubble grammar must not render offline badge",
            inlineSectionWithoutNonBubbleBlocks.contains("grammar_offline_badge"),
        )
        assertFalse(
            "1× in-bubble grammar must not render close icon button",
            inlineSectionWithoutNonBubbleBlocks.contains("grammar-collapse-1x-"),
        )
        assertFalse(
            "1× in-bubble grammar must not render expand icon button",
            inlineSectionWithoutNonBubbleBlocks.contains("grammar-expand-2x-"),
        )
        assertFalse(
            "1× in-bubble grammar must not render icon action buttons",
            inlineSectionWithoutNonBubbleBlocks.contains("GrammarIconAction("),
        )
        assertFalse(
            "1× in-bubble grammar must not render VolumeUp button",
            inlineSectionWithoutNonBubbleBlocks.contains("VolumeUp"),
        )
        assertTrue(
            "1× in-bubble grammar must attach custom accessibility actions",
            inlineSectionBody.contains("customActions =") &&
                inlineSectionBody.contains("buildGrammarInlineCustomActions("),
        )
        assertTrue(
            "1× in-bubble grammar must match resting message bubble padding",
            inlineSectionBody.contains("horizontal = 15.dp") &&
                inlineSectionBody.contains("vertical = EmbeddedMessageVerticalPadding"),
        )
        assertTrue(
            "1× in-bubble grammar must speak tapped word",
            inlineSectionBody.contains("if (inBubble && next >= 0)") &&
                inlineSectionBody.contains("session.onSpeak("),
        )

        assertTrue(
            "1× in-bubble grammar must pass compactHeader = inBubble",
            inlineSectionBody.contains("compactHeader = inBubble"),
        )

        // 1× inline gloss card: zero header, zero phrase cards, zero POS legend, zero spotlight
        // button chrome, and zero truncation button when compactHeader == true (in-bubble).
        val glossCardBody = extractBlockBody(anatomy, "internal fun GrammarInlineGlossCard(")
        val glossCardNoNegated =
            removeGuardedBlocks(
                glossCardBody,
                Regex("""if\s*\([^)]*!compactHeader[^)]*\)\s*"""),
            )
        val glossCardInBubble =
            removeElseOfGuardedBlocks(
                glossCardNoNegated,
                Regex("""if\s*\(\s*compactHeader\s*\)\s*"""),
            )
        assertFalse(
            "1× in-bubble gloss card must not render POS color legend",
            glossCardInBubble.contains("GrammarPosLegendRow("),
        )
        assertFalse(
            "1× in-bubble gloss card must not render spotlight toolbar chrome",
            glossCardInBubble.contains("GrammarWordSpotlightStrip("),
        )
        assertFalse(
            "1× in-bubble gloss card must not render phrase accent speaker cards",
            glossCardInBubble.contains("GrammarPhraseAccentCard("),
        )
        assertFalse(
            "1× in-bubble gloss card must not render icon action buttons",
            glossCardInBubble.contains("GrammarIconAction("),
        )
        assertFalse(
            "1× in-bubble gloss card must not render expand button",
            glossCardInBubble.contains("grammar-expand-2x-"),
        )
        assertFalse(
            "1× in-bubble gloss card must not render full-breakdown truncation button",
            glossCardInBubble.contains("grammar-full-breakdown-"),
        )
        assertTrue(
            "1× in-bubble gloss card must keep pure interlinear word tokens",
            glossCardInBubble.contains("GrammarEditorialToken("),
        )
        assertTrue(
            "1× in-bubble gloss card must keep concise 1-line tapped word note",
            glossCardInBubble.contains("GrammarCompactWordNote("),
        )
        assertTrue(
            "1× in-bubble gloss card must render GrammarSentenceExplainer summary directly",
            glossCardInBubble.contains("explanation.summary") &&
                glossCardInBubble.contains("grammar-inline-summary-"),
        )
        assertTrue(
            "1× in-bubble summary must use WCAG-safe resolveInlineSecondaryInk",
            glossCardInBubble.contains("resolveInlineSecondaryInk("),
        )

        // 2× full-screen header: ONLY back icon + single trailing speaker icon.
        val fullHeaderBody = extractBlockBody(zoomPane, "internal fun GrammarFullHeader(")
        assertTrue(fullHeaderBody.contains("grammar-close-2x"))
        assertTrue(fullHeaderBody.contains("Icons.AutoMirrored.Outlined.ArrowBack"))
        assertTrue(fullHeaderBody.contains("Icons.AutoMirrored.Outlined.VolumeUp"))
        assertTrue(fullHeaderBody.contains("grammar-speak-2x"))
        assertFalse(
            "2× top bar must not render redundant 'Back to chat' text",
            fullHeaderBody.contains("Text("),
        )
        assertFalse(
            "2× top bar must not render redundant language micro-label",
            fullHeaderBody.contains("localizedGrammarLanguageName(") ||
                fullHeaderBody.contains("grammar-language-label"),
        )
        assertFalse(
            "2× top bar must not render extra shrink fullscreen button",
            fullHeaderBody.contains("CloseFullscreen") ||
                fullHeaderBody.contains("grammar-shrink-1x"),
        )

        // 2× sentence rail: ZERO duplicate Listen button and ZERO POS color legend row.
        val sentenceRailBody = extractBlockBody(zoomPane, "private fun GrammarSentenceRail(")
        assertFalse(
            "2× sentence rail must not render POS color legend row",
            sentenceRailBody.contains("GrammarPosLegendRow("),
        )
        assertFalse(
            "2× sentence rail must not render duplicate Listen button",
            sentenceRailBody.contains("VolumeUp") ||
                sentenceRailBody.contains("grammar_speak") ||
                sentenceRailBody.contains("onSpeak"),
        )

        // 2× full-screen body: GrammarSentenceExplainer paragraph is immediately visible (NOT
        // hidden behind GrammarDisclosureCard or showExtras!).
        val fullScreenBody = extractBlockBody(zoomPane, "internal fun GrammarFullScreenPane(")
        assertTrue(
            "2× full-screen pane must compute GrammarSentenceExplainer.explain",
            fullScreenBody.contains("GrammarSentenceExplainer.explain("),
        )
        val scrollBody = extractBlockBody(zoomPane, "private fun GrammarPaneScrollBody(")
        val paragraphTagIdx = scrollBody.indexOf("grammar-paragraph-2x")
        val phrasesIdx = scrollBody.indexOf("if (data.phrases.isNotEmpty())")
        val whenCurrentIdx = scrollBody.indexOf("when (current)")
        val showExtrasIfIdx = scrollBody.indexOf("if (showExtras")
        assertTrue("2× body must render grammar-paragraph-2x", paragraphTagIdx >= 0)
        assertTrue(
            "2× explanation paragraph must appear above phrases and word inspector",
            paragraphTagIdx < phrasesIdx && paragraphTagIdx < whenCurrentIdx,
        )
        assertFalse(
            "2× explanation paragraph must not be hidden inside GrammarDisclosureCard",
            scrollBody.contains("GrammarDisclosureCard("),
        )
        assertTrue(
            "2× explanation paragraph must not be gated by showExtras",
            showExtrasIfIdx < 0 || paragraphTagIdx < showExtrasIfIdx,
        )
        val paragraphPrefix = scrollBody.substring(scrollBody.indexOf("Column("), paragraphTagIdx)
        assertTrue(
            "2× explanation paragraph must be gated solely on non-blank paragraph text",
            paragraphPrefix.contains("if (explanation.paragraph.isNotBlank())"),
        )
    }

    @Test
    fun spanishSentenceExplainerHandlesSqliteTokensWithoutMoodSubTag() {
        fun tok(
            raw: String,
            lemma: String,
            pos: String,
            gloss: String,
            features: Map<String, String> = emptyMap(),
        ) =
            UniversalToken(
                kind = "word",
                raw = raw,
                startUtf16 = 0,
                endUtf16 = raw.length,
                resolved = true,
                primary =
                    UniversalEntry(
                        surface = raw,
                        reading = "",
                        shortGloss = gloss,
                        senses = listOf(gloss),
                        lemma = lemma,
                        pos = pos,
                        subpos = "",
                        morphemes = emptyList(),
                        features = features,
                        paradigm = emptyMap(),
                        chars = emptyList(),
                        extraNote = "",
                        cards = emptyList(),
                        conceptIds = emptyList(),
                    ),
            )

        // Mirrors real SQLite EsGrammarAnalyzer output where `llegue` omits explicit
        // Mood=Sub/mood=subj.
        val msg =
            UniversalMessage(
                lang = "es",
                isRtl = false,
                input = "Ya te llamo en cinco minutos cuando llegue a la estación",
                registerStatus = "standard",
                registerFlags = emptyList(),
                phrases = emptyList(),
                constructions = emptyList(),
                conceptOccurrences = emptyMap(),
                tokens =
                    listOf(
                        tok("Ya", "ya", "adv", "already / now"),
                        tok("te", "tú", "pron", "you (object)"),
                        tok("llamo", "llamar", "verb", "call"),
                        tok("en", "en", "prep", "in / on / at"),
                        tok("cinco", "cinco", "num", "five"),
                        tok("minutos", "minuto", "noun", "minute"),
                        tok("cuando", "cuando", "conj", "when"),
                        tok("llegue", "llegar", "verb", "arrive", features = emptyMap()),
                        tok("a", "a", "prep", "to / at"),
                        tok("la", "el", "det", "the (f.)"),
                        tok(
                            "estación",
                            "estación",
                            "noun",
                            "station",
                            features = mapOf("gen" to "f"),
                        ),
                    ),
            )
        val explanation = GrammarSentenceExplainer.explain(msg)
        assertTrue(explanation.summary.isNotBlank())
        assertTrue(explanation.paragraph.isNotBlank())
        assertTrue("summary=${explanation.summary}", explanation.summary.contains("te llamo"))
        assertTrue("summary=${explanation.summary}", explanation.summary.contains("cuando llegue"))
        assertTrue(
            "summary=${explanation.summary}",
            explanation.summary.contains("subjunctive", ignoreCase = true),
        )
        assertTrue("paragraph=${explanation.paragraph}", explanation.paragraph.contains("te llamo"))
        assertTrue(
            "paragraph=${explanation.paragraph}",
            explanation.paragraph.contains("object pronoun", ignoreCase = true),
        )
        assertTrue(
            "paragraph=${explanation.paragraph}",
            explanation.paragraph.contains("cuando llegue"),
        )
        assertTrue(
            "paragraph=${explanation.paragraph}",
            explanation.paragraph.contains("subjunctive", ignoreCase = true),
        )
        assertTrue(
            "paragraph=${explanation.paragraph}",
            explanation.paragraph.contains("a la estación"),
        )
        assertFalse(explanation.summary.contains("POS:"))
        assertFalse(explanation.paragraph.contains("POS:"))

        // Also assert resolveInlineSecondaryInk hits >= 4.5:1 across all 6 themes × Light/Dark × HC
        // × backdrops.
        for (theme in VipiThemeId.entries) {
            for (dark in listOf(false, true)) {
                for (increased in listOf(false, true)) {
                    val palette = VipiThemePalettes.resolve(theme, dark, increased)
                    for ((name, bg) in
                        listOf(
                            "incoming" to palette.incoming,
                            "outgoing" to palette.outgoing,
                            "surface" to palette.surface,
                        )) {
                        val fg = resolveInlineSecondaryInk(bg, palette)
                        val ratio = contrastRatio(fg, bg)
                        assertTrue(
                            "${theme.name} dark=$dark hc=$increased $name inline secondary contrast $ratio < 4.5:1",
                            ratio >= 4.5f,
                        )
                    }
                }
            }
        }
    }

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
