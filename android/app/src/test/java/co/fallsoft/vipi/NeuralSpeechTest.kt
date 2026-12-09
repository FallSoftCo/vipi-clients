package co.fallsoft.vipi

import co.fallsoft.vipi.speech.NeuralVoiceCatalog
import co.fallsoft.vipi.speech.NeuralVoiceSpec
import co.fallsoft.vipi.speech.PiperVoiceConfig
import co.fallsoft.vipi.speech.estimateWordMarks
import co.fallsoft.vipi.speech.piperPhonemeIds
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeuralSpeechTest {
    @Test
    fun piperPhonemeIdsFramesWithBosPadEosAndDecomposesNfd() {
        val map =
            mapOf(
                "_" to listOf(0),
                "^" to listOf(1),
                "$" to listOf(2),
                "a" to listOf(14),
                "\u0303" to listOf(99), // combining tilde (NFD from 'ã')
                "b" to listOf(15),
            )
        // 'ã' (NFC U+00E3) decomposes to 'a' + U+0303 in NFD; '?' is unknown and skipped.
        val ids = piperPhonemeIds("\u00E3?b", map)
        assertArrayEquals(longArrayOf(1, 0, 14, 0, 99, 0, 15, 0, 2), ids)
    }

    @Test
    fun piperVoiceConfigParsesInferenceAndPhonemeMap() {
        val json =
            """
            {
              "audio": { "sample_rate": 22050 },
              "espeak": { "voice": "es-419" },
              "inference": { "noise_scale": 0.667, "length_scale": 1.0, "noise_w": 0.8 },
              "phoneme_id_map": {
                "_": [0],
                "^": [1],
                "$": [2],
                "o": [27]
              }
            }
            """
                .trimIndent()
        val parsed = PiperVoiceConfig.parse(json)
        assertEquals(22050, parsed.sampleRate)
        assertEquals("es-419", parsed.espeakVoice)
        assertEquals(0.667f, parsed.noiseScale, 1e-5f)
        assertEquals(1.0f, parsed.lengthScale, 1e-5f)
        assertEquals(0.8f, parsed.noiseW, 1e-5f)
        assertEquals(listOf(27), parsed.phonemeIdMap["o"])
    }

    @Test
    fun estimateWordMarksAreMonotonicAndBounded() {
        val text = "Hola, ¿cómo estás hoy?"
        val marks = estimateWordMarks(text, totalFrames = 22050)
        assertEquals(4, marks.size)
        assertEquals("Hola", text.substring(marks[0].start, marks[0].end))
        assertEquals("hoy", text.substring(marks.last().start, marks.last().end))
        var prevFrame = -1
        for (mark in marks) {
            assertTrue(mark.start >= 0 && mark.end <= text.length && mark.start < mark.end)
            assertTrue(mark.frame in 0 until 22050)
            assertTrue(mark.frame >= prevFrame)
            prevFrame = mark.frame
        }
        assertTrue(estimateWordMarks("   ...", totalFrames = 1000).isEmpty())
        assertTrue(estimateWordMarks("Hola", totalFrames = 0).isEmpty())
    }

    @Test
    fun neuralVoiceCatalogIntegrityAndCommercialLicenseCompliance() {
        val hex64 = Regex("^[0-9a-f]{64}$")
        val disallowedLicenseTokens = listOf("nc", "non-commercial", "gpl", "agpl")
        assertTrue("Catalog must contain curated languages", NeuralVoiceCatalog.all.size >= 25)
        val languages = mutableSetOf<String>()
        val ids = mutableSetOf<String>()
        for (spec in NeuralVoiceCatalog.all) {
            assertTrue("Duplicate language ${spec.language}", languages.add(spec.language))
            assertTrue("Duplicate voice id ${spec.id}", ids.add(spec.id))
            assertEquals(spec, NeuralVoiceCatalog.forLanguage(spec.language))
            assertTrue("Invalid sample rate for ${spec.id}", spec.sampleRate == 22050)
            assertTrue("Missing espeak voice for ${spec.id}", spec.espeakVoice.isNotBlank())
            assertTrue("Invalid onnx size for ${spec.id}", spec.onnxBytes > 10_000_000L)
            assertTrue("Invalid config size for ${spec.id}", spec.configBytes > 500L)
            assertTrue(
                "Invalid onnx sha256 for ${spec.id}",
                hex64.matches(spec.onnxSha256),
            )
            assertTrue(
                "Invalid config sha256 for ${spec.id}",
                hex64.matches(spec.configSha256),
            )
            assertTrue(spec.onnxUrl.startsWith(NeuralVoiceSpec.BASE_URL))
            assertTrue(spec.configUrl.startsWith(NeuralVoiceSpec.BASE_URL))
            val normalizedLicense = spec.license.lowercase()
            for (forbidden in disallowedLicenseTokens) {
                assertFalse(
                    "Disallowed license token '$forbidden' on ${spec.id}: ${spec.license}",
                    Regex("\\b${Regex.escape(forbidden)}\\b").containsMatchIn(normalizedLicense),
                )
            }
        }
        for (core in listOf("en", "es", "fr", "de", "it", "pt", "ar", "ru")) {
            assertNotNull("Expected neural voice for $core", NeuralVoiceCatalog.forLanguage(core))
        }
    }
}
