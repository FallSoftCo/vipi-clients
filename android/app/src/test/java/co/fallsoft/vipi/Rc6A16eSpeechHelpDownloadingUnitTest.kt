package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.shouldShowSpeechPreparationHelp
import co.fallsoft.vipi.speech.NeuralVoiceCatalog
import co.fallsoft.vipi.speech.NeuralVoiceState
import co.fallsoft.vipi.speech.NeuralVoiceStore
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.speech.resolveSpeechPlaybackError
import co.fallsoft.vipi.speech.shouldShowSystemVoiceDownloadNeeded
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for RC6-A16e: suppress the system TTS missing-voice prompt and `SpeechPreparationHelp`
 * recovery row while Vipi's curated Piper neural voice pack for the target language is actively
 * downloading (when downloads are enabled), dynamically restoring `voice_download_needed` if the
 * download fails or cancels, and synchronously updating Compose `states` on the main looper.
 */
class Rc6A16eSpeechHelpDownloadingUnitTest {
    @Test
    fun downloadingCatalogNeuralVoiceSuppressesSystemVoicePromptAndHelp() {
        assertNotNull(NeuralVoiceCatalog.forLanguage("sw"))
        for (progress in listOf(0f, 0.42f, 1f)) {
            val downloading = NeuralVoiceState.Downloading(progress)
            assertFalse(
                "progress=$progress must suppress voice_download_needed",
                shouldShowSystemVoiceDownloadNeeded(
                    hasNeuralVoiceCatalogEntry = true,
                    neuralVoiceState = downloading,
                ),
            )
            assertFalse(
                "progress=$progress must suppress SpeechPreparationHelp when UNAVAILABLE",
                shouldShowSpeechPreparationHelp(
                    showVoiceHelp = true,
                    speechState = SpeechState.UNAVAILABLE,
                    hasNeuralVoiceCatalogEntry = true,
                    neuralVoiceState = downloading,
                ),
            )
            assertFalse(
                "progress=$progress must suppress SpeechPreparationHelp even without showVoiceHelp",
                shouldShowSpeechPreparationHelp(
                    showVoiceHelp = false,
                    speechState = SpeechState.UNAVAILABLE,
                    hasNeuralVoiceCatalogEntry = true,
                    neuralVoiceState = downloading,
                ),
            )
            assertFalse(
                "progress=$progress must suppress SpeechPreparationHelp when READY with voiceHelp",
                shouldShowSpeechPreparationHelp(
                    showVoiceHelp = true,
                    speechState = SpeechState.READY,
                    hasNeuralVoiceCatalogEntry = true,
                    neuralVoiceState = downloading,
                ),
            )
        }
    }

    @Test
    fun downloadsDisabledWhileDownloadingKeepsHelpVisible() {
        val downloading = NeuralVoiceState.Downloading(0.35f)
        assertTrue(
            shouldShowSystemVoiceDownloadNeeded(
                hasNeuralVoiceCatalogEntry = true,
                neuralVoiceState = downloading,
                downloadsEnabled = false,
            )
        )
        assertTrue(
            shouldShowSpeechPreparationHelp(
                showVoiceHelp = false,
                speechState = SpeechState.UNAVAILABLE,
                hasNeuralVoiceCatalogEntry = true,
                neuralVoiceState = downloading,
                downloadsEnabled = false,
            )
        )
        assertTrue(
            shouldShowSpeechPreparationHelp(
                showVoiceHelp = true,
                speechState = SpeechState.READY,
                hasNeuralVoiceCatalogEntry = true,
                neuralVoiceState = downloading,
                downloadsEnabled = false,
            )
        )
    }

    @Test
    fun dynamicErrorRestoresOnDownloadFailureOrCancelAndPreservesNonVoiceErrors() {
        val prompt = "Download the Swahili voice in your phone's speech settings, then retry."
        assertNull(
            resolveSpeechPlaybackError(
                rawError = prompt,
                isSystemVoicePrompt = true,
                hasNeuralVoiceCatalogEntry = true,
                neuralVoiceState = NeuralVoiceState.Downloading(0.1f),
            )
        )
        assertEquals(
            prompt,
            resolveSpeechPlaybackError(
                rawError = prompt,
                isSystemVoicePrompt = true,
                hasNeuralVoiceCatalogEntry = true,
                neuralVoiceState = NeuralVoiceState.Failed,
            ),
        )
        assertEquals(
            prompt,
            resolveSpeechPlaybackError(
                rawError = prompt,
                isSystemVoicePrompt = true,
                hasNeuralVoiceCatalogEntry = true,
                neuralVoiceState = NeuralVoiceState.Idle,
            ),
        )
        assertEquals(
            prompt,
            resolveSpeechPlaybackError(
                rawError = prompt,
                isSystemVoicePrompt = true,
                hasNeuralVoiceCatalogEntry = false,
                neuralVoiceState = NeuralVoiceState.Downloading(0.5f),
            ),
        )
        assertEquals(
            "Voices aren't ready yet.",
            resolveSpeechPlaybackError(
                rawError = "Voices aren't ready yet.",
                isSystemVoicePrompt = false,
                hasNeuralVoiceCatalogEntry = true,
                neuralVoiceState = NeuralVoiceState.Downloading(0.5f),
            ),
        )
    }

    @Test
    fun publishStateUpdatesSnapshotSynchronouslyOnMainLooperOverStaleIdle() {
        val language = "sw"
        val previousCheck = NeuralVoiceStore.isMainLooperForTest
        NeuralVoiceStore.isMainLooperForTest = { true }
        try {
            NeuralVoiceStore.publishStateForTest(language, NeuralVoiceState.Idle)
            assertEquals(NeuralVoiceState.Idle, NeuralVoiceStore.states[language])

            NeuralVoiceStore.publishStateForTest(language, NeuralVoiceState.Downloading(0f))
            assertEquals(NeuralVoiceState.Downloading(0f), NeuralVoiceStore.states[language])
            assertEquals(
                NeuralVoiceState.Downloading(0f),
                NeuralVoiceStore.statesFlow.value[language],
            )

            NeuralVoiceStore.publishStateForTest(language, NeuralVoiceState.Failed)
            assertEquals(NeuralVoiceState.Failed, NeuralVoiceStore.states[language])

            NeuralVoiceStore.publishStateForTest(language, NeuralVoiceState.Idle)
            assertEquals(NeuralVoiceState.Idle, NeuralVoiceStore.states[language])
        } finally {
            NeuralVoiceStore.resetLanguageStateForTest(language)
            NeuralVoiceStore.isMainLooperForTest = previousCheck
        }
    }

    @Test
    fun idleFailedOrInstalledCatalogVoiceKeepsSystemVoicePromptAndHelp() {
        for (state in
            listOf(NeuralVoiceState.Idle, NeuralVoiceState.Failed, NeuralVoiceState.Installed)) {
            assertTrue(
                "state=$state must still allow voice_download_needed",
                shouldShowSystemVoiceDownloadNeeded(
                    hasNeuralVoiceCatalogEntry = true,
                    neuralVoiceState = state,
                ),
            )
            assertTrue(
                "state=$state must show SpeechPreparationHelp when UNAVAILABLE",
                shouldShowSpeechPreparationHelp(
                    showVoiceHelp = false,
                    speechState = SpeechState.UNAVAILABLE,
                    hasNeuralVoiceCatalogEntry = true,
                    neuralVoiceState = state,
                ),
            )
            assertTrue(
                "state=$state must show SpeechPreparationHelp when showVoiceHelp is true",
                shouldShowSpeechPreparationHelp(
                    showVoiceHelp = true,
                    speechState = SpeechState.READY,
                    hasNeuralVoiceCatalogEntry = true,
                    neuralVoiceState = state,
                ),
            )
            assertFalse(
                "state=$state must stay hidden when READY and showVoiceHelp is false",
                shouldShowSpeechPreparationHelp(
                    showVoiceHelp = false,
                    speechState = SpeechState.READY,
                    hasNeuralVoiceCatalogEntry = true,
                    neuralVoiceState = state,
                ),
            )
        }
    }

    @Test
    fun languageWithoutCatalogEntryAlwaysKeepsSystemVoicePromptAndHelp() {
        assertNull(NeuralVoiceCatalog.forLanguage("xx-none"))
        for (state in
            listOf(
                NeuralVoiceState.Idle,
                NeuralVoiceState.Downloading(0.5f),
                NeuralVoiceState.Failed,
                NeuralVoiceState.Installed,
            )) {
            assertTrue(
                "missing catalog entry with state=$state must still prompt system voice",
                shouldShowSystemVoiceDownloadNeeded(
                    hasNeuralVoiceCatalogEntry = false,
                    neuralVoiceState = state,
                ),
            )
            assertTrue(
                "missing catalog entry with state=$state must still show SpeechPreparationHelp",
                shouldShowSpeechPreparationHelp(
                    showVoiceHelp = false,
                    speechState = SpeechState.UNAVAILABLE,
                    hasNeuralVoiceCatalogEntry = false,
                    neuralVoiceState = state,
                ),
            )
        }
    }
}
