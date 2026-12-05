package co.fallsoft.vipi.speech

import co.fallsoft.vipi.chat.MessageTimelineMetadata
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.ImmersionTutorialSource
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CorePrimitivesTest {
    @Test
    fun speechChunksSplitLongUtterancesWithoutDroppingCharacters() {
        val sentence = "Hello world. ".repeat(20)
        val chunks = SpeechChunks.plan(listOf(SpeechSpan(sentence, "en")))
        assertTrue(chunks.size >= 2)
        assertEquals(sentence, chunks.flatten().joinToString("") { it.text })
        assertTrue(chunks.all { chunk -> chunk.sumOf { it.text.length } <= 160 })
    }

    @Test
    fun pcmWaveRoundTripsMarksAndSamplesThroughWavFile() {
        val samples = ByteArray(2400 * 2)
        for (i in 0 until 2400) {
            val s = (10000 * sin(2 * Math.PI * 440.0 * i / 24000)).roundToInt()
            samples[i * 2] = s.toByte()
            samples[i * 2 + 1] = (s shr 8).toByte()
        }
        val wave = PcmWave(24000, 1, samples, listOf(SpeechMark(0, 5, 100), SpeechMark(6, 11, 900)))
        val temp = File.createTempFile("vipi-pcm-test-", ".wav")
        try {
            wave.write(temp)
            val restored = PcmWave.read(temp)
            assertEquals(wave, restored)
            assertEquals(100.0, restored.durationMs, 0.1)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun deepSpeechTimingProducesMonotonicWordCues() {
        val samples = ByteArray(24000 * 2)
        for (i in 1000 until 22000) {
            val s = (10000 * sin(2 * Math.PI * 440.0 * i / 24000)).roundToInt()
            samples[i * 2] = s.toByte()
            samples[i * 2 + 1] = (s shr 8).toByte()
        }
        val text = "Hello world"
        val words = listOf(0..4, 6..10)
        val cues = DeepSpeechTiming.cues(text, words, PcmWave(24000, 1, samples))
        val wordCues = cues.filter { it.range != null }
        assertEquals(words, wordCues.map { it.range })
        assertTrue(wordCues[0].frame < wordCues[1].frame)
    }

    @Test
    fun immersionTutorialSourceAndTimelineMetadataRemainDeterministic() {
        assertEquals("Coffee tomorrow?", ImmersionTutorialSource.text("en"))
        assertEquals("¿Café mañana?", ImmersionTutorialSource.text("es"))
        assertEquals("immersion-tutorial-v2-en-ja", ImmersionTutorialSource.messageID("en", "ja"))
        assertTrue(MessageTimelineMetadata.exactTime(1_700_000_000_000L, Locale.US).isNotBlank())
    }
}
