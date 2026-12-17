package co.fallsoft.vipi

import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageBubble
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.FullMessageTextView
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.WordReplacement
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.immersion.installedPracticeVoices
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.LocalSpeechPair
import co.fallsoft.vipi.speech.LocalVoice
import co.fallsoft.vipi.speech.MessageSpeech
import co.fallsoft.vipi.speech.NeuralVoiceState
import co.fallsoft.vipi.speech.NeuralVoiceStore
import co.fallsoft.vipi.speech.PlaybackWords
import co.fallsoft.vipi.speech.SpeechPiece
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechProjection
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.speech.TimedPcm
import co.fallsoft.vipi.speech.TimedSpeech
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SpokenWordDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    private val context
        get() = instrumentation.targetContext

    private suspend fun ensureNeuralVoice(language: String) {
        if (NeuralVoiceStore.isInstalled(context, language)) return
        assertTrue(NeuralVoiceStore.startDownload(context, language, allowCellular = true))
        withTimeout(180_000) {
            while (!NeuralVoiceStore.isInstalled(context, language)) {
                val st = NeuralVoiceStore.stateFor(context, language)
                assertFalse("Download failed for $language: $st", st is NeuralVoiceState.Failed)
                delay(250)
            }
        }
    }

    @Test
    fun spokenPracticeRunsContainExactDisjointSilenceAndPreserveAdjacentProsody() = runBlocking {
        ensureNeuralVoice("sw")
        val installedSystem = withContext(Dispatchers.Main) { installedPracticeVoices(context) }
        val practiceLang = if ("es" in installedSystem) "es" else "sw"
        val original = "red blue behind red"
        val w1 = if (practiceLang == "es") "rojo" else "nyekundu"
        val w2 = if (practiceLang == "es") "azul" else "bluu"
        val words =
            listOf(
                WordReplacement(0, 3, "red", w1),
                WordReplacement(4, 4, "blue", w2),
                WordReplacement(16, 3, "red", w1),
            )
        val mixed =
            FullMessageTranslation(
                original,
                WordReplacement.compose(original, words, false),
                original,
                "en",
                practiceLang,
                "en",
                words = words,
            )
        val parts = MessageSpeech.pieces(mixed)
        val secondOffset = w1.length + 1 + w2.length + " behind ".length
        assertEquals(
            listOf(SpeechPiece("$w1 $w2", 0), SpeechPiece(w1, secondOffset, true)),
            parts,
        )
        val pair =
            withContext(Dispatchers.Main) { LocalSpeechPair(context, practiceLang, practiceLang) }
        try {
            pair.prepare(mapOf(practiceLang to if (practiceLang == "es") "Hola" else "Habari"))
            val timed = TimedSpeech(pair, practiceLang, SpeechProjection.build(context, mixed))
            val output = Channel<TimedPcm>(Channel.UNLIMITED)
            for (part in parts) timed.enqueue(part, output)
            output.close()
            val packets = mutableListOf<TimedPcm>()
            for (packet in output) packets += packet
            val gap = packets.single { packet -> packet.wave.samples.all { it.toInt() == 0 } }
            assertEquals(160.0, gap.wave.durationMs, 0.01)
            assertTrue(gap.cues.isEmpty())
            assertEquals(
                listOf(
                    0 until w1.length,
                    (w1.length + 1) until (w1.length + 1 + w2.length),
                    secondOffset until (secondOffset + w1.length),
                ),
                packets.flatMap { it.cues }.map { it.word!!.script },
            )
            val timeline = PlaybackWords()
            var count = 0L
            for (packet in packets) {
                timeline.append(packet)
                if (packet === gap) assertNull(timeline.at(count))
                count += packet.wave.samples.size / 2
            }
            assertNull(timeline.at(count))
            val fixture = "habari yako rafiki"
            val file = java.io.File.createTempFile("sw-word-", ".wav", context.cacheDir)
            val swVoice = withContext(Dispatchers.Main) { LocalVoice(context, "sw") }
            try {
                val actual = swVoice.render(fixture, file)
                assertTrue("Expected non-empty Swahili audio", actual.milliseconds > 300.0)
                if (actual.marks.isNotEmpty()) {
                    assertTrue(actual.marks.zipWithNext().all { (a, b) -> a.frame <= b.frame })
                }
            } finally {
                withContext(Dispatchers.Main) { swVoice.close() }
                file.delete()
            }
        } finally {
            withContext(Dispatchers.Main) { pair.close() }
        }
    }

    @Test
    fun tappingFullMessageHighlightsTheAudibleWordsInPinyinAndScriptAndClearsOnStop(): Unit =
        runBlocking {
            ensureNeuralVoice("zh")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val original = "Where are we meeting tomorrow?"
            val mandarin = "明天我们在哪里见面？"
            val model =
                object : LanguageTranslation {
                    override suspend fun prepare(
                        source: String,
                        target: String,
                        cellularAllowed: Boolean,
                    ) = Unit

                    override suspend fun translate(text: String, source: String, target: String) =
                        if (text == original) mandarin else error("Unexpected input")

                    override fun close() = Unit
                }
            val translation =
                ConversationTranslation(
                    context,
                    "en",
                    "zh",
                    translator = model,
                    language =
                        object : MessageTranslationLanguage {
                            override suspend fun identify(text: String) = "en"

                            override fun close() = Unit
                        },
                    mode = ImmersionMode.FULL_MESSAGES,
                )
            val speech =
                withContext(Dispatchers.Main) {
                    SpeechPlayback(context, "zh", scope).also { it.prepare(mapOf("zh" to "好")) }
                }
            val audio =
                withContext(Dispatchers.Main) {
                    ConversationAutoplay(translation, speech, scope) {}
                }
            val gestures = FullMessageGestures()
            try {
                compose.setContent {
                    Column(Modifier.testTag("chat").fullMessageGestures(gestures)) {
                        FullMessageBubble(original, "sample", translation, gestures, audio) {}
                    }
                }
                val snapshot = translation.resolve("sample", original)
                assertEquals(mandarin, snapshot.practiceText)
                val reading = requireNotNull(snapshot.practiceReading)
                withTimeout(90_000) { while (speech.state == SpeechState.PREPARING) delay(10) }
                assertEquals(SpeechState.READY, speech.state)
                fun paragraph(): FullMessageTextView {
                    fun find(v: View): FullMessageTextView? {
                        if (v is FullMessageTextView && v.originalMessage == original) return v
                        if (v is ViewGroup)
                            for (i in 0 until v.childCount) find(v.getChildAt(i))?.let {
                                return it
                            }
                        return null
                    }
                    return ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED)
                        .firstNotNullOf { find(it.window.decorView) }
                }
                compose.waitForIdle()
                for (native in listOf(false, true)) {
                    val expected = if (native) mandarin else reading
                    if (native)
                        compose.runOnIdle {
                            assertTrue(
                                "The visible Mandarin bubble must offer its script",
                                gestures.canSwitchScript,
                            )
                            gestures.toggleScript()
                            assertTrue(gestures.nativeScript)
                        }
                    compose.waitForIdle()
                    compose.runOnIdle {
                        assertEquals(
                            "Visible face before playback",
                            expected,
                            paragraph().text.toString(),
                        )
                    }
                    withContext(Dispatchers.Main) {
                        assertTrue(
                            paragraph()
                                .performAccessibilityAction(
                                    android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,
                                    null,
                                )
                        )
                    }
                    val seen = linkedSetOf<IntRange>()
                    withTimeout(30_000) {
                        while (seen.size < 2) {
                            withContext(Dispatchers.Main) {
                                val view = paragraph()
                                val styled = view.text as Spanned
                                val highlight =
                                    styled
                                        .getSpans(0, styled.length, ForegroundColorSpan::class.java)
                                        .singleOrNull()
                                if (highlight != null) {
                                    val visible =
                                        styled.getSpanStart(highlight) until
                                            styled.getSpanEnd(highlight)
                                    assertEquals(expected, styled.toString())
                                    assertEquals(view.highlightedWord, visible)
                                    assertTrue(styled.substring(visible).isNotBlank())
                                    seen.add(visible)
                                }
                            }
                            delay(12)
                        }
                    }
                    withContext(Dispatchers.Main) { audio.stopPlayback() }
                    compose.waitForIdle()
                    withContext(Dispatchers.Main) {
                        assertNull(paragraph().highlightedWord)
                        assertNull(speech.activeMessage)
                    }
                }
            } finally {
                withContext(Dispatchers.Main) {
                    audio.close()
                    translation.close()
                    speech.close()
                    scope.cancel()
                }
            }
        }
}
