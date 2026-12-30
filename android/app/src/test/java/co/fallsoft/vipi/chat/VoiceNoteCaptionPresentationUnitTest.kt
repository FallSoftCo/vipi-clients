package co.fallsoft.vipi.chat

import co.fallsoft.vipi.media.VoiceTranscriptMetadata
import co.fallsoft.vipi.media.VoiceTranscriptSegment
import co.fallsoft.vipi.media.VoiceTranscriptUiState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceNoteCaptionPresentationUnitTest {

    private fun sampleTranscript(
        text: String = "Hola buenos días",
        languageCode: String = "es",
        truncated: Boolean = false,
    ): VoiceTranscriptMetadata =
        VoiceTranscriptMetadata(
            engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
            languageCode = languageCode,
            localeIdentifier = "$languageCode-ES",
            audioDurationMs = if (truncated) 75_000L else 4_200L,
            segments =
                text.split(" ").mapIndexed { idx, word ->
                    VoiceTranscriptSegment(idx, word, idx * 400L, 380L)
                },
            fullText = text,
            generatedAtEpochMs = 1_765_500_000_000L,
            truncatedAtMs = if (truncated) 60_000L else null,
        )

    @Test
    fun untrustedPeerAlwaysHidesCaptionsAndTrigger() {
        val ready = VoiceTranscriptUiState.Ready(sampleTranscript())
        val state =
            resolveVoiceNoteCaptionPresentation(
                hasTrustedPeer = false,
                canShowTrigger = true,
                sanitizedPreview = "Hola",
                previewLanguageCode = "es",
                expanded = true,
                uiState = ready,
            )
        assertEquals(VoiceNoteCaptionPresentation.Hidden, state)
    }

    @Test
    fun readyTranscriptShowsDirectlyWithoutToggleEvenBeforeManualExpand() {
        val ready = VoiceTranscriptUiState.Ready(sampleTranscript(truncated = true))
        val state =
            resolveVoiceNoteCaptionPresentation(
                hasTrustedPeer = true,
                canShowTrigger = true,
                sanitizedPreview = "Hola",
                previewLanguageCode = "es",
                expanded = false,
                uiState = ready,
            )
        assertEquals(
            VoiceNoteCaptionPresentation.Caption(
                text = "Hola buenos días",
                isInstantPreview = false,
                languageCode = "es",
                isTruncated = true,
            ),
            state,
        )
    }

    @Test
    fun instantPreviewRendersAsUnifiedCaptionAndTriggerOnlyAppearsWhenEmpty() {
        val previewState =
            resolveVoiceNoteCaptionPresentation(
                hasTrustedPeer = true,
                canShowTrigger = false,
                sanitizedPreview = "Te veo a las cinco",
                previewLanguageCode = "es",
                expanded = false,
                uiState = VoiceTranscriptUiState.Idle,
            )
        assertEquals(
            VoiceNoteCaptionPresentation.Caption(
                text = "Te veo a las cinco",
                isInstantPreview = true,
                languageCode = "es",
                isTruncated = false,
            ),
            previewState,
        )

        val transcribing =
            resolveVoiceNoteCaptionPresentation(
                hasTrustedPeer = true,
                canShowTrigger = true,
                sanitizedPreview = "Te veo a las cinco",
                previewLanguageCode = "es",
                expanded = true,
                uiState = VoiceTranscriptUiState.Transcribing,
            )
        assertEquals(VoiceNoteCaptionPresentation.Transcribing, transcribing)

        val triggerOnly =
            resolveVoiceNoteCaptionPresentation(
                hasTrustedPeer = true,
                canShowTrigger = true,
                sanitizedPreview = null,
                previewLanguageCode = null,
                expanded = false,
                uiState = VoiceTranscriptUiState.Idle,
            )
        assertEquals(VoiceNoteCaptionPresentation.Trigger, triggerOnly)

        val packMissing =
            resolveVoiceNoteCaptionPresentation(
                hasTrustedPeer = true,
                canShowTrigger = true,
                sanitizedPreview = null,
                previewLanguageCode = null,
                expanded = true,
                uiState = VoiceTranscriptUiState.LanguagePackMissing(listOf("es"), true),
            )
        assertEquals(VoiceNoteCaptionPresentation.PackMissing(listOf("es")), packMissing)

        val failed =
            resolveVoiceNoteCaptionPresentation(
                hasTrustedPeer = true,
                canShowTrigger = true,
                sanitizedPreview = null,
                previewLanguageCode = null,
                expanded = true,
                uiState = VoiceTranscriptUiState.Failed("timeout"),
            )
        assertEquals(VoiceNoteCaptionPresentation.Failed, failed)
    }

    @Test
    fun voiceCaptionSectionUsesFullMessageBubbleWithoutCardChromeOrExtraButtons() {
        val src = File("src/main/java/co/fallsoft/vipi/chat/VoiceNoteCaptionSection.kt").readText()
        assertTrue(src.contains("FullMessageBubble("))
        assertFalse(src.contains("voice_captions_hide"))
        assertFalse(src.contains("voice_captions_translate"))
        assertFalse(src.contains("voice_captions_show_original"))
        assertFalse(src.contains("voice_captions_hold_translate"))
        assertFalse(src.contains("voice_captions_hold_original"))
        assertFalse(src.contains("voice-captions-lang-switch"))
        assertFalse(src.contains("voice-captions-translate-"))
        assertFalse(src.contains("SwapHoriz"))
        assertFalse(src.contains("Surface("))
        assertFalse(src.contains("BorderStroke"))

        val dmRow = File("src/main/java/co/fallsoft/vipi/chat/FriendConversationRow.kt").readText()
        val groupRow = File("src/main/java/co/fallsoft/vipi/groups/GroupMessageRow.kt").readText()
        assertTrue(dmRow.contains("voiceCaptionContent ="))
        assertTrue(groupRow.contains("voiceCaptionContent ="))
    }
}
