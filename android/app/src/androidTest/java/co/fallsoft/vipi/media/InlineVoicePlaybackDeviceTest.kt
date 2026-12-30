package co.fallsoft.vipi

import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.chat.VoiceNoteCaptionSection
import co.fallsoft.vipi.media.InlineVoicePlayer
import co.fallsoft.vipi.media.VoiceCaptionOptInStore
import co.fallsoft.vipi.media.VoiceNoteTranscriptController
import co.fallsoft.vipi.media.VoiceNoteTranscriptEngine
import co.fallsoft.vipi.media.VoiceTranscriptCapability
import co.fallsoft.vipi.media.VoiceTranscriptEngineProbe
import co.fallsoft.vipi.media.VoiceTranscriptLocaleMatch
import co.fallsoft.vipi.media.VoiceTranscriptMetadata
import co.fallsoft.vipi.media.VoiceTranscriptSegment
import co.fallsoft.vipi.media.VoiceTranscriptUnavailableReason
import co.fallsoft.vipi.media.stopInlineVoicePlayback
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class InlineVoicePlaybackDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun retriesOnTapAndCancelsAnOlderPendingNote() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val path = File(app.cacheDir, "inline-player-${UUID.randomUUID()}.wav")
        val rate = 8_000
        val count = rate * 5
        val data = ByteBuffer.allocate(44 + count * 2).order(ByteOrder.LITTLE_ENDIAN)
        data
            .put("RIFF".toByteArray())
            .putInt(36 + count * 2)
            .put("WAVEfmt ".toByteArray())
            .putInt(16)
            .putShort(1)
            .putShort(1)
            .putInt(rate)
            .putInt(rate * 2)
            .putShort(2)
            .putShort(16)
            .put("data".toByteArray())
            .putInt(count * 2)
        repeat(count) {
            data.putShort((sin(2 * Math.PI * 220 * it / rate) * 1800).toInt().toShort())
        }
        path.writeBytes(data.array())
        fun open() = ParcelFileDescriptor.open(path, ParcelFileDescriptor.MODE_READ_ONLY)
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        var retries = 0
        val play = app.getString(R.string.media_open_voice)
        val pause = app.getString(R.string.media_pause)
        try {
            compose.setContent {
                MaterialTheme {
                    Column {
                        InlineVoicePlayer(5_000) {
                            firstStarted.complete(Unit)
                            releaseFirst.await()
                            open()
                        }
                        InlineVoicePlayer(5_000) {
                            if (retries++ == 0) throw FileNotFoundException()
                            open()
                        }
                    }
                }
            }
            compose.onAllNodesWithContentDescription(play)[0].performClick()
            compose.waitUntil(3_000) { firstStarted.isCompleted }
            compose.onNodeWithContentDescription(play).performClick()
            compose.onNodeWithText(app.getString(R.string.media_open_error)).assertExists()
            releaseFirst.complete(Unit)
            compose.onNodeWithContentDescription(app.getString(R.string.try_again)).performClick()
            compose.waitUntil(6_000) {
                compose.onAllNodesWithContentDescription(pause).fetchSemanticsNodes().size == 1
            }
            compose.waitUntil(6_000) {
                compose
                    .onAllNodesWithText("0:01 / 0:05", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty() ||
                    compose
                        .onAllNodesWithText("00:01 / 00:05", useUnmergedTree = true)
                        .fetchSemanticsNodes()
                        .isNotEmpty()
            }
            compose.onNodeWithContentDescription(pause).performClick()
            compose.onAllNodesWithContentDescription(play).assertCountEquals(2)
            compose.runOnIdle { stopInlineVoicePlayback() }
            compose.onAllNodesWithContentDescription(play).assertCountEquals(2)
            check(retries == 2)
        } finally {
            releaseFirst.complete(Unit)
            path.delete()
        }
    }

    @Test
    fun captionsStayOutsideCompactVoiceBubbleAndGateBehindOptInDialog() {
        val density =
            InstrumentationRegistry.getInstrumentation()
                .targetContext
                .resources
                .displayMetrics
                .density
        val blockedId = UUID.randomUUID().toString()
        val activeId = UUID.randomUUID().toString()
        val optInStore =
            object : VoiceCaptionOptInStore {
                private val state = MutableStateFlow(false)
                override val enabled: StateFlow<Boolean> = state.asStateFlow()

                override fun setEnabled(enabled: Boolean) {
                    state.value = enabled
                }
            }
        val unavailableEngine =
            object : VoiceNoteTranscriptEngine {
                override fun isDeviceSupported(): Boolean = false

                override suspend fun probeCandidateLanguages(candidateLanguageCodes: List<String>) =
                    VoiceTranscriptEngineProbe(
                        VoiceTranscriptCapability.Unavailable(
                            VoiceTranscriptUnavailableReason.OS_UNSUPPORTED
                        )
                    )

                override suspend fun transcribe(
                    openAudio: suspend () -> ParcelFileDescriptor,
                    languageCode: String,
                    audioDurationMs: Long,
                ): VoiceTranscriptMetadata = error("unreachable")
            }
        val availableEngine =
            object : VoiceNoteTranscriptEngine {
                override fun isDeviceSupported(): Boolean = true

                override suspend fun probeCandidateLanguages(candidateLanguageCodes: List<String>) =
                    VoiceTranscriptEngineProbe(
                        capability =
                            VoiceTranscriptCapability.AvailableOffline(
                                engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                                localeIdentifier = "es-ES",
                                maxAudioDurationMs = 180_000L,
                            ),
                        installedMatches = listOf(VoiceTranscriptLocaleMatch("es", "es-ES")),
                    )

                override suspend fun transcribe(
                    openAudio: suspend () -> ParcelFileDescriptor,
                    languageCode: String,
                    audioDurationMs: Long,
                ) =
                    VoiceTranscriptMetadata(
                        engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                        languageCode = "es",
                        localeIdentifier = "es-ES",
                        audioDurationMs = 5_000L,
                        segments =
                            listOf(
                                VoiceTranscriptSegment(0, "Hola", 0L, 450L),
                                VoiceTranscriptSegment(1, "amigos,", 470L, 520L),
                                VoiceTranscriptSegment(2, "¿café", 1_000L, 480L),
                                VoiceTranscriptSegment(3, "mañana?", 1_500L, 600L),
                            ),
                        fullText = "Hola amigos, ¿café mañana?",
                        generatedAtEpochMs = 1_765_500_000_000L,
                    )
            }

        compose.setContent {
            MaterialTheme {
                val scope = rememberCoroutineScope()
                val blocked =
                    remember(scope) {
                        VoiceNoteTranscriptController(
                            attachmentId = blockedId,
                            candidateLanguages = listOf("sw", "en"),
                            durationMs = 5_000L,
                            vault = null,
                            engine = unavailableEngine,
                            optInStore = optInStore,
                            scope = scope,
                        )
                    }
                val active =
                    remember(scope) {
                        VoiceNoteTranscriptController(
                            attachmentId = activeId,
                            candidateLanguages = listOf("es", "en"),
                            durationMs = 5_000L,
                            vault = null,
                            engine = availableEngine,
                            optInStore = optInStore,
                            scope = scope,
                        )
                    }
                Column(Modifier.widthIn(max = 340.dp)) {
                    InlineVoicePlayer(5_000) { error("unused") }
                    VoiceNoteCaptionSection(
                        controller = blocked,
                        params =
                            co.fallsoft.vipi.chat.VoiceNoteCaptionParams(
                                outgoing = false,
                                elapsedMs = 0L,
                                practiceLanguage = "sw",
                                nativeLanguage = "en",
                                translation = null,
                            ),
                        motionEnabled = false,
                    ) {
                        error("unused")
                    }
                    InlineVoicePlayer(5_000) { error("unused") }
                    VoiceNoteCaptionSection(
                        controller = active,
                        params =
                            co.fallsoft.vipi.chat.VoiceNoteCaptionParams(
                                outgoing = false,
                                elapsedMs = 500L,
                                practiceLanguage = "es",
                                nativeLanguage = "en",
                                translation = null,
                            ),
                        motionEnabled = false,
                    ) {
                        error("unused")
                    }
                }
            }
        }

        val players = compose.onAllNodesWithTag("inline-voice-player")
        compose.onNodeWithTag("voice-captions-toggle-$blockedId").assertDoesNotExist()
        compose.onNodeWithTag("voice-captions-toggle-$activeId").assertIsDisplayed()

        // First tap gates behind explicit Android opt-in caveat dialog.
        compose.onNodeWithTag("voice-captions-toggle-$activeId").performClick()
        compose.onNodeWithTag("voice-captions-opt-in-dialog").assertIsDisplayed()
        compose.onNodeWithTag("voice-captions-body").assertDoesNotExist()

        // Confirming opt-in expands transcript card cleanly below the compact 216dp player.
        compose.onNodeWithTag("voice-captions-opt-in-confirm").performClick()
        compose.waitUntil(3_000) {
            compose.onAllNodesWithTag("voice-captions-body").fetchSemanticsNodes().size == 1
        }
        val compactBounds = players[1].fetchSemanticsNode().boundsInWindow
        val cardBounds =
            compose
                .onNodeWithTag("voice-captions-card-$activeId")
                .fetchSemanticsNode()
                .boundsInWindow
        assertTrue(
            "Compact voice bubble stays <= 216dp (${compactBounds.width / density}dp)",
            compactBounds.width <= 216.5f * density,
        )
        assertTrue(
            "Collapsible transcript card renders cleanly below compact voice bubble",
            cardBounds.top >= compactBounds.bottom - 1f,
        )
    }
}
