package co.fallsoft.vipi.immersion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveComposerLensPolicyTest {
    @Test
    fun policyConstantsMatchCrossPlatformSpec() {
        assertEquals(600L, LiveComposerLensPolicy.IDLE_DELAY_MS)
        assertEquals(2, LiveComposerLensPolicy.MIN_NON_WHITESPACE_CHARS)
    }

    @Test
    fun eligibilityGuardsBlockEmptySingleCharMidCursorSelectionRevealAndUnreadyPair() {
        // Empty, whitespace-only, and single non-whitespace character are blocked.
        for (shortDraft in listOf("", " ", "   ", "\n\t", "y", " y", "y ", " a ")) {
            assertFalse(
                "Expected '$shortDraft' to be blocked",
                LiveComposerLensPolicy.canEnterLens(
                    text = shortDraft,
                    selectionCollapsed = true,
                    cursorAtEnd = true,
                    revealedDraftText = null,
                    pairReady = true,
                ),
            )
        }

        // 2+ non-whitespace chars allowed when collapsed at end, pairReady, and not revealed.
        assertTrue(
            LiveComposerLensPolicy.canEnterLens(
                text = "hi",
                selectionCollapsed = true,
                cursorAtEnd = true,
                revealedDraftText = null,
                pairReady = true,
            )
        )
        assertTrue(
            LiveComposerLensPolicy.canEnterLens(
                text = "a b",
                selectionCollapsed = true,
                cursorAtEnd = true,
                revealedDraftText = null,
                pairReady = true,
            )
        )

        // Pair not ready blocked.
        assertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text = "Hello",
                selectionCollapsed = true,
                cursorAtEnd = true,
                revealedDraftText = null,
                pairReady = false,
            )
        )

        // Mid-sentence cursor blocked.
        assertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text = "Hello",
                selectionCollapsed = true,
                cursorAtEnd = false,
                revealedDraftText = null,
                pairReady = true,
            )
        )

        // Non-collapsed selection blocked.
        assertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text = "Hello",
                selectionCollapsed = false,
                cursorAtEnd = true,
                revealedDraftText = null,
                pairReady = true,
            )
        )

        // User-tapped reveal matching current draft stays blocked.
        assertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text = "Hello",
                selectionCollapsed = true,
                cursorAtEnd = true,
                revealedDraftText = "Hello",
                pairReady = true,
            )
        )
    }

    @Test
    fun previewSuppressionRejectsBlankAndEquivalentOutputs() {
        assertFalse(LiveComposerLensPolicy.shouldDisplayPreview("Hello", ""))
        assertFalse(LiveComposerLensPolicy.shouldDisplayPreview("Hello", "   "))
        assertFalse(LiveComposerLensPolicy.shouldDisplayPreview("Hello", "Hello"))
        assertFalse(LiveComposerLensPolicy.shouldDisplayPreview("Hello", "hello"))
        assertFalse(LiveComposerLensPolicy.shouldDisplayPreview("  Hello ", "HELLO"))
        assertTrue(LiveComposerLensPolicy.shouldDisplayPreview("Hello", "Hola"))
        assertTrue(LiveComposerLensPolicy.shouldDisplayPreview("Coffee?", "¿Café?"))
    }

    @Test
    fun stateMachineDropsBackToEditingOnTapCursorMoveSelectionAndRearmsOnlyAfterNewEdit() {
        val previewHello =
            LiveComposerLensPreview(
                sourceText = "Hello",
                displayText = "Hola",
                spokenText = "Hola",
                spokenLanguage = "es",
            )
        var state = LiveComposerLensState(pairReady = true)
        assertEquals(LiveComposerLensPhase.EDITING, state.phase)

        // Typing 1 char stays ineligible.
        state = state.onEditorChanged("H", selectionCollapsed = true, cursorAtEnd = true)
        assertFalse(state.canEnterLens)
        assertFalse(state.lensVisible)

        // Completing "Hello" makes lens eligible and resolves into LENS_VISIBLE.
        state = state.onEditorChanged("Hello", selectionCollapsed = true, cursorAtEnd = true)
        assertTrue(state.canEnterLens)
        state = state.onPreviewResolved(previewHello)
        assertTrue(state.lensVisible)
        assertEquals(LiveComposerLensPhase.LENS_VISIBLE, state.phase)

        // Tap anywhere on immersed text drops back to EDITING and keeps revealedDraftText =
        // "Hello".
        state = state.onTapToReveal()
        assertEquals(LiveComposerLensPhase.EDITING, state.phase)
        assertFalse(state.lensVisible)
        assertFalse(state.canEnterLens)
        assertEquals("Hello", state.revealedDraftText)
        assertNull(state.preview)

        // Even if cursor moves around or preview resolves without editing, revealed draft stays
        // revealed.
        state = state.onEditorChanged("Hello", selectionCollapsed = true, cursorAtEnd = false)
        assertFalse(state.canEnterLens)
        state = state.onEditorChanged("Hello", selectionCollapsed = true, cursorAtEnd = true)
        assertFalse(state.canEnterLens)
        state = state.onPreviewResolved(previewHello)
        assertFalse(state.lensVisible)

        // New edit clears revealedDraftText and re-arms.
        state = state.onEditorChanged("Hello!", selectionCollapsed = true, cursorAtEnd = true)
        assertNull(state.revealedDraftText)
        assertTrue(state.canEnterLens)

        // Stale preview from previous text is rejected.
        state = state.onPreviewResolved(previewHello)
        assertFalse(state.lensVisible)

        // Matching preview enters LENS_VISIBLE.
        val previewBang =
            previewHello.copy(sourceText = "Hello!", displayText = "¡Hola!", spokenText = "¡Hola!")
        state = state.onPreviewResolved(previewBang)
        assertTrue(state.lensVisible)

        // Mid-sentence cursor or range selection immediately exits LENS_VISIBLE.
        state = state.onEditorChanged("Hello!", selectionCollapsed = true, cursorAtEnd = false)
        assertEquals(LiveComposerLensPhase.EDITING, state.phase)
        assertNull(state.preview)

        // Returning cursor to end and re-resolving, then selecting a range exits again.
        state = state.onEditorChanged("Hello!", selectionCollapsed = true, cursorAtEnd = true)
        state = state.onPreviewResolved(previewBang)
        assertTrue(state.lensVisible)
        state = state.onEditorChanged("Hello!", selectionCollapsed = false, cursorAtEnd = false)
        assertFalse(state.lensVisible)
        assertEquals(LiveComposerLensPhase.EDITING, state.phase)
    }

    @Test
    fun backspacingAfterTapRevealRearmsOldTextAndUnreadyPairClearsPreview() {
        val previewHello =
            LiveComposerLensPreview(
                sourceText = "Hello",
                displayText = "Hola",
                spokenText = "Hola",
                spokenLanguage = "es",
            )
        var state =
            LiveComposerLensState(pairReady = true)
                .onEditorChanged("Hello", selectionCollapsed = true, cursorAtEnd = true)
                .onPreviewResolved(previewHello)
                .onTapToReveal()
        assertFalse(state.canEnterLens)

        // Edit forward then backspace back to "Hello": must re-arm rather than stay suppressed.
        state = state.onEditorChanged("Hello!", selectionCollapsed = true, cursorAtEnd = true)
        state = state.onEditorChanged("Hello", selectionCollapsed = true, cursorAtEnd = true)
        assertTrue(state.canEnterLens)
        state = state.onPreviewResolved(previewHello)
        assertTrue(state.lensVisible)

        // Pair becoming unready drops lens immediately.
        state = state.onPairReadyChanged(false)
        assertFalse(state.lensVisible)
        assertNull(state.preview)
    }
}
