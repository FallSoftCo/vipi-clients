package co.fallsoft.vipi

import androidx.compose.foundation.layout.WindowInsetsSides
import co.fallsoft.vipi.chat.ConversationWindowInsets
import co.fallsoft.vipi.chat.TranscriptActions
import co.fallsoft.vipi.immersion.FullMessageTextAccessibility
import co.fallsoft.vipi.immersion.SpeechNoticeDedupe
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.speech.shouldClearUnavailableSpeechFailures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for RC6-A16c polish & inset fixes:
 * - Part A Bug #5: `FullMessageTextAccessibility` long-click exposure and dispatch policy
 * - Part B Bug #3: `ConversationWindowInsets` vertical scaffold / horizontal content split
 * - Part B Bug #6b: `SpeechNoticeDedupe` single-surface missing-TTS-voice error rendering
 *
 * (Part B Bug #1a Bergamot garbled-placeholder fallback proof lives in
 * `BergamotHybridTranslationTest` so it runs cleanly against unfixed `HEAD` for RED->GREEN.)
 */
class Rc6A16cPolishAndInsetsUnitTest {

    @Test
    fun fullMessageLongClickPolicyOmitsActionWhenNullAndDispatchesWhenPresent() {
        val absent = FullMessageTextAccessibility.longClickSpec(null)
        assertFalse(absent.isLongClickable)
        assertFalse(absent.exposeLongClickAction)
        assertFalse(FullMessageTextAccessibility.handleLongClick(null))

        var invoked = 0
        val callback: () -> Unit = { invoked++ }
        val present = FullMessageTextAccessibility.longClickSpec(callback)
        assertTrue(present.isLongClickable)
        assertTrue(present.exposeLongClickAction)
        assertTrue(FullMessageTextAccessibility.handleLongClick(callback))
        assertEquals(1, invoked)

        val actions = TranscriptActions()
        var dmOpened = 0
        var groupOpened = 0
        actions.registerAction("dm-1") { dmOpened++ }
        actions.registerAction("msg-42") { groupOpened++ }
        assertNull(actions.actionFor("unregistered-id"))
        actions.actionFor("dm-1")?.invoke()
        actions.actionFor("group:grp-7:msg-42")?.invoke()
        assertEquals(1, dmOpened)
        assertEquals(1, groupOpened)
        actions.unregisterAction("msg-42")
        assertNull(actions.actionFor("group:grp-7:msg-42"))
    }

    @Test
    fun speechNoticeDedupePreventsDuplicateMissingVoiceNoticesAndPreservesUniqueErrors() {
        // Missing TTS voice: SpeechPreparationHelp owns the notice; suppress bubble + plain text.
        val missingVoice = "No offline voice installed for Spanish."
        assertNull(
            SpeechNoticeDedupe.standaloneComposerError(
                speechState = SpeechState.UNAVAILABLE,
                speechError = missingVoice,
                showVoiceHelp = true,
                bubbleFailures = listOf(missingVoice),
            )
        )
        assertNull(
            SpeechNoticeDedupe.bubbleFailureText(
                bubbleFailure = missingVoice,
                speechState = SpeechState.UNAVAILABLE,
                speechError = missingVoice,
                composerHelpVisible = true,
            )
        )

        // Help banner visible even before UNAVAILABLE: still suppress duplicate plain error line.
        assertNull(
            SpeechNoticeDedupe.standaloneComposerError(
                speechState = SpeechState.READY,
                speechError = "Audio engine busy.",
                showVoiceHelp = true,
                bubbleFailures = emptyList(),
            )
        )

        // Distinct per-bubble failure stays visible alongside a different composer banner error.
        assertEquals(
            "Decoder timeout on this message.",
            SpeechNoticeDedupe.bubbleFailureText(
                bubbleFailure = "Decoder timeout on this message.",
                speechState = SpeechState.UNAVAILABLE,
                speechError = missingVoice,
                composerHelpVisible = true,
            ),
        )

        // When no help banner is open and no bubble shows the error, standalone composer displays
        // it.
        assertEquals(
            "Playback interrupted.",
            SpeechNoticeDedupe.standaloneComposerError(
                speechState = SpeechState.READY,
                speechError = "Playback interrupted.",
                showVoiceHelp = false,
                bubbleFailures = emptyList(),
            ),
        )

        // When no help banner is open and a bubble already shows the identical error, composer
        // suppresses it.
        assertNull(
            SpeechNoticeDedupe.standaloneComposerError(
                speechState = SpeechState.READY,
                speechError = "Playback interrupted.",
                showVoiceHelp = false,
                bubbleFailures = listOf("Playback interrupted."),
            )
        )
        assertEquals(
            "Playback interrupted.",
            SpeechNoticeDedupe.bubbleFailureText(
                bubbleFailure = "Playback interrupted.",
                speechState = SpeechState.READY,
                speechError = "Playback interrupted.",
                composerHelpVisible = false,
            ),
        )

        // Blank errors never surface.
        assertNull(
            SpeechNoticeDedupe.standaloneComposerError(
                speechState = SpeechState.READY,
                speechError = "   ",
                showVoiceHelp = false,
                bubbleFailures = emptyList(),
            )
        )
        assertNull(
            SpeechNoticeDedupe.bubbleFailureText(
                bubbleFailure = "",
                speechState = SpeechState.READY,
                speechError = null,
                composerHelpVisible = false,
            )
        )
    }

    @Test
    fun conversationWindowInsetsKeepScaffoldVerticalOnlyAndContentHorizontalOnly() {
        assertEquals(WindowInsetsSides.Vertical, ConversationWindowInsets.scaffoldSides)
        assertEquals(
            WindowInsetsSides.Horizontal,
            ConversationWindowInsets.horizontalContentSides,
        )
    }

    @Test
    fun staleUnavailableSpeechFailuresClearOnPreparingOrReadyWithoutHidingActiveErrors() {
        val missingVoice = "No offline voice installed for Spanish."
        val failures = mutableMapOf("m1" to missingVoice)

        // While UNAVAILABLE, SpeechPreparationHelp owns the notice and bubble suppresses duplicate.
        assertNull(
            SpeechNoticeDedupe.bubbleFailureText(
                bubbleFailure = failures["m1"],
                speechState = SpeechState.UNAVAILABLE,
                speechError = missingVoice,
                composerHelpVisible = true,
            )
        )

        // Transitioning UNAVAILABLE -> PREPARING (retry tapped) clears stale failure immediately.
        assertTrue(
            shouldClearUnavailableSpeechFailures(SpeechState.UNAVAILABLE, SpeechState.PREPARING)
        )
        if (shouldClearUnavailableSpeechFailures(SpeechState.UNAVAILABLE, SpeechState.PREPARING)) {
            failures.clear()
        }
        assertNull(
            SpeechNoticeDedupe.bubbleFailureText(
                bubbleFailure = failures["m1"],
                speechState = SpeechState.PREPARING,
                speechError = missingVoice,
                composerHelpVisible = false,
            )
        )

        // Direct UNAVAILABLE -> READY transition also clears stale failure.
        assertTrue(shouldClearUnavailableSpeechFailures(SpeechState.UNAVAILABLE, SpeechState.READY))
        assertFalse(
            shouldClearUnavailableSpeechFailures(SpeechState.UNAVAILABLE, SpeechState.UNAVAILABLE)
        )

        // Normal playback/prep cycles never wipe unrelated per-message playback errors.
        assertFalse(shouldClearUnavailableSpeechFailures(SpeechState.READY, SpeechState.PREPARING))
        assertFalse(shouldClearUnavailableSpeechFailures(SpeechState.RENDERING, SpeechState.READY))
        assertFalse(shouldClearUnavailableSpeechFailures(SpeechState.PLAYING, SpeechState.READY))
        assertFalse(shouldClearUnavailableSpeechFailures(SpeechState.PREPARING, SpeechState.READY))
    }
}
