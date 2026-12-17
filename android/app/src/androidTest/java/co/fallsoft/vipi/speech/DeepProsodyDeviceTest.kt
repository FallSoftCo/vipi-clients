package co.fallsoft.vipi

import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.installedPracticeVoices
import co.fallsoft.vipi.speech.DeepSpeechTiming
import co.fallsoft.vipi.speech.LocalSpeechPair
import co.fallsoft.vipi.speech.LocalVoice
import co.fallsoft.vipi.speech.MessageSpeech
import co.fallsoft.vipi.speech.NeuralVoiceState
import co.fallsoft.vipi.speech.NeuralVoiceStore
import co.fallsoft.vipi.speech.PcmWave
import co.fallsoft.vipi.speech.SpeechProjection
import co.fallsoft.vipi.speech.TimedPcm
import co.fallsoft.vipi.speech.TimedSpeech
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DeepProsodyDeviceTest {
    @Test
    fun realOfflinePcmWithNativeAndMissingMarks(): Unit = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        require(args.getString("vipiDedicatedEmulator") == "true" && BuildConfig.DEBUG)
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(ctx.filesDir, "prosody-" + args.getString("vipiJourneyRun"))
        check(output.mkdir())
        val report = JSONArray()
        for (neuralLang in listOf("zh", "sw")) {
            if (!NeuralVoiceStore.isInstalled(ctx, neuralLang)) {
                assertTrue(NeuralVoiceStore.startDownload(ctx, neuralLang, allowCellular = true))
                withTimeout(180_000) {
                    while (!NeuralVoiceStore.isInstalled(ctx, neuralLang)) {
                        val st = NeuralVoiceStore.stateFor(ctx, neuralLang)
                        assertFalse(
                            "Download failed for $neuralLang: $st",
                            st is NeuralVoiceState.Failed,
                        )
                        delay(250)
                    }
                }
            }
        }
        val installedSystem = withContext(Dispatchers.Main) { installedPracticeVoices(ctx) }
        val cases = buildMap {
            put("en", "Can't we meet at six? I'll bring the coffee. See you there!")
            if ("es" in installedSystem) {
                put("es", "¿Nos vemos a las seis? Llevaré el café. ¡Hasta luego!")
            }
            put("sw", "Habari rafiki? Nitaleta kahawa saa sita. Tutakutana pale!")
            put("zh", "我们六点见面吗？我会带咖啡。到时候见！")
        }
        for ((language, text) in cases) {
            val pair = withContext(Dispatchers.Main) { LocalSpeechPair(ctx, language, language) }
            val voice = withContext(Dispatchers.Main) { LocalVoice(ctx, language) }
            try {
                val voiceId = voice.select()
                pair.prepare(mapOf(language to "1"))
                val value =
                    FullMessageTranslation(
                        text,
                        text,
                        text,
                        language,
                        language,
                        language,
                        mode = ImmersionMode.FULL_MESSAGES,
                    )
                val projection = SpeechProjection.build(ctx, value)
                suspend fun play(): List<TimedPcm> {
                    val channel = Channel<TimedPcm>(Channel.UNLIMITED)
                    val timed = TimedSpeech(pair, language, projection, fullUtterance = true)
                    for (piece in MessageSpeech.pieces(value)) timed.enqueue(piece, channel)
                    channel.close()
                    val packets = mutableListOf<TimedPcm>()
                    for (packet in channel) packets += packet
                    return packets
                }
                val cold = play()
                val native = pair.render(listOf(SpeechSpan(text, language)))
                val wave = PcmWave.read(native.file)
                assertArrayEquals(wave.samples, cold.single().wave.samples)
                val words = MessageSpeech.lexicalRanges(text, language)
                for (label in listOf("native", "partial", "missing")) {
                    val marks =
                        when (label) {
                            "partial" -> wave.marks.filterIndexed { i, _ -> i % 2 == 0 }
                            "missing" -> emptyList()
                            else -> wave.marks
                        }
                    val input = wave.copy(marks = marks)
                    input.write(native.file)
                    val cues = DeepSpeechTiming.cues(text, words, input)
                    val highlights = cues.filter { it.range != null }
                    assertTrue(highlights.size > 1 && cues.last().range == null)
                    assertTrue(cues.zipWithNext().all { (a, b) -> a.frame <= b.frame })
                    val errors =
                        highlights
                            .filter { !it.native }
                            .mapNotNull { cue ->
                                wave.marks
                                    .singleOrNull { it.start == cue.range!!.first }
                                    ?.let {
                                        abs(cue.frame - it.frame) * 1000.0 / wave.sampleRate
                                    }
                            }
                            .sorted()
                    val packets = play()
                    val pcm = ByteArrayOutputStream()
                    packets.forEach { pcm.write(it.wave.samples) }
                    val result = wave.copy(samples = pcm.toByteArray(), marks = emptyList())
                    result.write(File(output, "$language-$label.wav"))
                    report.put(
                        JSONObject()
                            .put("language", language)
                            .put("voice", voiceId)
                            .put("marks", marks.size)
                            .put("type", label)
                            .put("pieces", packets.size)
                            .put("cues", packets.sumOf { it.cues.size })
                            .put("nativeOnsets", highlights.count { it.native })
                            .put("estimatedOnsets", highlights.count { !it.native })
                            .put("estimatedOnsetErrorsMs", JSONArray(errors))
                            .put("coldPackets", cold.size)
                            .put("cacheFile", native.file.name)
                            .put("originalMs", wave.durationMs)
                            .put("playedMs", result.durationMs)
                            .put("originalPcm", wave.samples.contentEquals(result.samples))
                    )
                    assertArrayEquals(
                        "Use the actual full-utterance PCM even with incomplete timings",
                        wave.samples,
                        result.samples,
                    )
                }
                wave.write(native.file)
            } finally {
                withContext(Dispatchers.Main) {
                    voice.close()
                    pair.close()
                }
            }
        }
        File(output, "report.json").writeText(report.toString(2))
    }
}
