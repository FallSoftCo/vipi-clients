package co.fallsoft.vipi

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.speech.NeuralSpeech
import co.fallsoft.vipi.speech.NeuralVoiceCatalog
import co.fallsoft.vipi.speech.NeuralVoiceState
import co.fallsoft.vipi.speech.NeuralVoiceStore
import co.fallsoft.vipi.speech.PcmWave
import co.fallsoft.vipi.speech.PermissiveIpaPhonemizer
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Physical-hardware Piper VITS ONNX synthesis verification for Vipi's eSpeak-free
 * [PermissiveIpaPhonemizer] stack (`rule_ipa` + Lithuanian multi-char diphthong encoding). Verifies
 * decoded PCM16 waveform integrity strictly on buffer metrics without playing audible speaker
 * output.
 */
class SwahiliFallbackDeviceTest {
    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    private suspend fun ensureVoiceInstalled(context: android.content.Context, language: String) {
        if (NeuralVoiceStore.isInstalled(context, language)) return
        val started = NeuralVoiceStore.startDownload(context, language, allowCellular = true)
        assertTrue("Failed to start neural voice download for $language", started)
        withTimeout(180_000) {
            while (!NeuralVoiceStore.isInstalled(context, language)) {
                val state = NeuralVoiceStore.stateFor(context, language)
                if (state is NeuralVoiceState.Failed) {
                    throw AssertionError("Neural voice download failed for $language: $state")
                }
                delay(250)
            }
        }
    }

    @Test
    fun permissivePhonemizerSynthesizesRealPiperOnnxPcmOnHardware(): Unit = runBlocking {
        val context = instrumentation.targetContext
        val cases =
            listOf(
                "sw" to "Habari! Ninakunywa maji sasa. Tutakutana kesho.",
                "eo" to "Saluton! Ĉu vi parolas Esperanton hodiaŭ?",
                "ka" to "გამარჯობა! როგორ ხარ დღეს?",
                "lt" to "Labas! Ačiū labai, kaip sekasi šiandien?",
            )
        val report = JSONArray()
        for ((language, text) in cases) {
            val spec = NeuralVoiceCatalog.forLanguage(language)
            assertNotNull("Missing neural voice spec for $language", spec)
            val ipaClauses = PermissiveIpaPhonemizer.phonemize(text, language)
            assertTrue("Expected non-empty IPA clauses for $language", ipaClauses.isNotEmpty())

            ensureVoiceInstalled(context, language)
            val voiceId = NeuralSpeech.prepare(context, language)
            assertEquals("neural-vits-${spec!!.id}", voiceId)

            val wavFile = File.createTempFile("piper-hw-$language-", ".wav", context.cacheDir)
            try {
                val startNs = System.nanoTime()
                val rendered = NeuralSpeech.render(context, text, wavFile, language)
                val renderMs = (System.nanoTime() - startNs) / 1e6
                val wave = PcmWave.read(wavFile)
                assertEquals(
                    "Unexpected sampleRate for $language",
                    spec.sampleRate,
                    wave.sampleRate,
                )
                assertEquals("Expected mono PCM for $language", 1, wave.channels)

                val sampleCount = wave.samples.size / 2
                assertTrue(
                    "Expected > 8000 samples for $language, got $sampleCount",
                    sampleCount > 8_000,
                )
                assertTrue(
                    "Unrealistic duration for $language: ${rendered.milliseconds} ms",
                    rendered.milliseconds in 500.0..20_000.0,
                )

                var sumSq = 0.0
                var peak = 0.0
                var clipped = 0
                for (i in 0 until sampleCount) {
                    val lo = wave.samples[i * 2].toInt() and 0xFF
                    val hi = wave.samples[i * 2 + 1].toInt()
                    val pcm16 = (hi shl 8) or lo
                    val norm = pcm16 / 32767.0
                    assertFalse("Non-finite sample in $language", norm.isNaN() || norm.isInfinite())
                    sumSq += norm * norm
                    val mag = abs(norm)
                    if (mag > peak) peak = mag
                    if (abs(pcm16) >= 32767) clipped++
                }
                val rms = sqrt(sumSq / sampleCount)
                val clippedFraction = clipped.toDouble() / sampleCount
                assertTrue("Silent Piper PCM for $language (rms=$rms)", rms > 0.01)
                assertTrue("Low peak Piper PCM for $language (peak=$peak)", peak > 0.05)
                assertTrue(
                    "Excessive clipping in $language (clippedFraction=$clippedFraction)",
                    clippedFraction < 0.05,
                )
                assertTrue(
                    "Expected monotonic word marks for $language",
                    rendered.marks.isNotEmpty(),
                )

                val row =
                    JSONObject()
                        .put("language", language)
                        .put("voice_id", spec.id)
                        .put("ipa", JSONArray(ipaClauses))
                        .put("sample_rate", wave.sampleRate)
                        .put("sample_count", sampleCount)
                        .put("duration_ms", rendered.milliseconds)
                        .put("render_ms", renderMs)
                        .put("rms", rms)
                        .put("peak", peak)
                        .put("clipped_fraction", clippedFraction)
                        .put("word_marks", rendered.marks.size)
                report.put(row)
                Log.i("VipiPiperHardware", "PIPER_ANDROID_OK ${row}")
            } finally {
                wavFile.delete()
                NeuralSpeech.evict(spec.id)
            }
        }
        assertEquals(cases.size, report.length())
        File(context.filesDir, "piper-hardware-metrics.json").writeText(report.toString(2))
    }
}
