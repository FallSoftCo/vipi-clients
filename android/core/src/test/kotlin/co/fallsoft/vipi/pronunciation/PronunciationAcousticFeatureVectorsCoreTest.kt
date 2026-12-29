package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PronunciationAcousticFeatureVectorsCoreTest {
    private fun loadFixture(): Map<String, CollabJsonValue> {
        val candidates =
            listOf(
                File("../../qa/protocol/pronunciation-features-v1.json"),
                File("../qa/protocol/pronunciation-features-v1.json"),
                File("qa/protocol/pronunciation-features-v1.json"),
            )
        val file = candidates.firstOrNull { it.isFile }
        assertTrue("Missing qa/protocol/pronunciation-features-v1.json", file != null)
        return (CollabJsonValue.parse(file!!.readText(Charsets.UTF_8)) as CollabJsonValue.Obj)
            .entries
    }

    private fun generateWaveform(generator: String, numSamples: Int): FloatArray {
        val sr = 16_000.0
        return when (generator) {
            "rising_chirp_180_250_hz" -> {
                val dur = numSamples / sr
                FloatArray(numSamples) { i ->
                    val t = i / sr
                    val phase = 2.0 * PI * (180.0 * t + 0.5 * 70.0 / dur * t * t)
                    val sig =
                        0.35 * sin(phase) +
                            0.22 * sin(2.0 * phase) +
                            0.14 * sin(3.0 * phase) +
                            0.08 * sin(4.0 * phase)
                    val env = min(1.0, min(i / 320.0, (numSamples - 1 - i) / 320.0))
                    (sig * env).toFloat()
                }
            }
            "steady_harmonics_220_hz" -> {
                FloatArray(numSamples) { i ->
                    val t = i / sr
                    val sig =
                        0.30 * sin(2.0 * PI * 220.0 * t) +
                            0.25 * sin(2.0 * PI * 440.0 * t + 0.3) +
                            0.18 * sin(2.0 * PI * 660.0 * t + 0.7) +
                            0.12 * sin(2.0 * PI * 1100.0 * t) +
                            0.06 * sin(2.0 * PI * 2420.0 * t)
                    val env = min(1.0, min(i / 240.0, (numSamples - 1 - i) / 240.0))
                    (sig * env).toFloat()
                }
            }
            "zero_pcm" -> FloatArray(numSamples)
            else -> error("Unknown generator: $generator")
        }
    }

    private fun asDouble(v: CollabJsonValue): Double =
        when (v) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Expected numeric JSON value: $v")
        }

    @Test
    fun matchesCanonicalTrainingFeatureVectorsByteClosely() {
        val root = loadFixture()
        val cases = (root["cases"] as CollabJsonValue.Arr).items
        assertEquals(3, cases.size)

        for (raw in cases) {
            val obj = (raw as CollabJsonValue.Obj).entries
            val id = (obj["id"] as CollabJsonValue.Str).value
            val generator = (obj["generator"] as CollabJsonValue.Str).value
            val numSamples = obj["num_samples"]!!.asLongOrNull()!!.toInt()
            val expectedFrames = obj["expected_frames"]!!.asLongOrNull()!!.toInt()
            val expectedMean = asDouble(obj["fbank_mean"]!!)
            val expectedStd = asDouble(obj["fbank_std"]!!)

            val wav = generateWaveform(generator, numSamples)
            val mat = PronunciationAcousticFeatureCore.extract85Dim(wav)
            assertEquals("Frame count mismatch for $id", expectedFrames, mat.frames)
            assertEquals(85, mat.featureDim)

            var sum = 0.0
            var count = 0
            for (f in 0 until mat.frames) {
                for (b in 0 until 80) {
                    sum += mat.valueAt(f, b).toDouble()
                    count++
                }
            }
            val mean = sum / count
            var sq = 0.0
            for (f in 0 until mat.frames) {
                for (b in 0 until 80) {
                    val d = mat.valueAt(f, b).toDouble() - mean
                    sq += d * d
                }
            }
            val std = sqrt(sq / count)
            assertTrue(
                "$id fbank mean=$mean expected=$expectedMean",
                abs(mean - expectedMean) <= 0.03,
            )
            assertTrue(
                "$id fbank std=$std expected=$expectedStd",
                abs(std - expectedStd) <= 0.03,
            )

            val sampled = (obj["sampled_frames"] as CollabJsonValue.Arr).items
            for (sfRaw in sampled) {
                val sf = (sfRaw as CollabJsonValue.Obj).entries
                val fIdx = sf["frame_index"]!!.asLongOrNull()!!.toInt()
                val fbankExp = (sf["fbank_80"] as CollabJsonValue.Arr).items
                for (b in 0 until 80) {
                    val got = mat.valueAt(fIdx, b).toDouble()
                    val want = asDouble(fbankExp[b])
                    assertTrue(
                        "$id f=$fIdx bin=$b got=$got want=$want",
                        abs(got - want) <= 0.05,
                    )
                }
                val prosExp = (sf["prosody_5"] as CollabJsonValue.Arr).items
                for (p in 0 until 5) {
                    val got = mat.valueAt(fIdx, 80 + p).toDouble()
                    val want = asDouble(prosExp[p])
                    assertTrue(
                        "$id f=$fIdx pros=$p got=$got want=$want",
                        abs(got - want) <= 0.03,
                    )
                }
            }
        }
    }

    @Test
    fun resamples48kAudioTo16kCleanly() {
        val sr48 = 48_000
        val input = FloatArray(sr48 / 2) { i -> sin(2.0 * PI * 220.0 * i / sr48).toFloat() }
        val resampled = PronunciationAcousticFeatureCore.resampleTo16k(input, sr48)
        assertEquals(8_000, resampled.size)
        val mat = PronunciationAcousticFeatureCore.extract85Dim(resampled)
        assertEquals(50, mat.frames)
        assertTrue(mat.valueAt(25, 82) > 0.9f)
    }
}
