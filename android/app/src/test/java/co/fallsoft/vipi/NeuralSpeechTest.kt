package co.fallsoft.vipi

import co.fallsoft.vipi.readings.ChineseReadings
import co.fallsoft.vipi.speech.NeuralVoiceCatalog
import co.fallsoft.vipi.speech.NeuralVoiceSpec
import co.fallsoft.vipi.speech.NeuralVoiceStore
import co.fallsoft.vipi.speech.PermissiveIpaPhonemizer
import co.fallsoft.vipi.speech.PiperPhonemizer
import co.fallsoft.vipi.speech.PiperVoiceConfig
import co.fallsoft.vipi.speech.RefCountedSlot
import co.fallsoft.vipi.speech.estimateWordMarks
import co.fallsoft.vipi.speech.piperEmptyEncodedCount
import co.fallsoft.vipi.speech.piperPhonemeIds
import co.fallsoft.vipi.speech.piperTokenIds
import co.fallsoft.vipi.speech.resolveSpeakerId
import java.io.File
import java.text.Normalizer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        assertEquals(3, piperEmptyEncodedCount(map))
    }

    @Test
    fun piperPhonemeIdsWithNfcPreservesPrecomposedDiacriticsAndEmptyFramingCount() {
        val textMap =
            mapOf(
                "_" to listOf(77),
                "^" to emptyList(),
                "$" to emptyList(),
                "ñ" to listOf(73),
                "á" to listOf(70),
                "è" to listOf(31),
                " " to listOf(13),
            )
        // Decomposed NFD input must NFC-compose for grapheme ("phoneme_type": "text") models.
        val ids = piperPhonemeIds("n\u0303a\u0301 e\u0300", textMap, Normalizer.Form.NFC)
        assertArrayEquals(longArrayOf(77, 73, 77, 70, 77, 13, 77, 31, 77), ids)
        assertEquals(1, piperEmptyEncodedCount(textMap))
        val single = piperPhonemeIds("á", textMap, Normalizer.Form.NFC)
        assertArrayEquals(longArrayOf(77, 70, 77), single)
        assertTrue(single.size > piperEmptyEncodedCount(textMap))
        assertEquals(
            listOf("नमस्ते।", "आज मौसम अच्छा है।"),
            PiperPhonemizer.splitSentences("नमस्ते। आज मौसम अच्छा है।"),
        )
    }

    @Test
    fun piperVoiceConfigParsesInferenceAndPhonemeMap() {
        val json =
            """
            {
              "audio": { "sample_rate": 22050 },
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
        assertEquals("rule_ipa", parsed.phonemeType)
        assertEquals(1, parsed.numSpeakers)
        assertNull(parsed.defaultSpeakerId)
        assertEquals(0.667f, parsed.noiseScale, 1e-5f)
        assertEquals(1.0f, parsed.lengthScale, 1e-5f)
        assertEquals(0.8f, parsed.noiseW, 1e-5f)
        assertEquals(listOf(27), parsed.phonemeIdMap["o"])
    }

    @Test
    fun piperVoiceConfigParsesMultiSpeakerAndPhonemeTypes() {
        val multiSpeakerJson =
            """
            {
              "audio": { "sample_rate": 22050 },
              "phoneme_type": "lithuanian",
              "num_speakers": 7,
              "default_speaker_id": 2,
              "inference": { "noise_scale": 0.5, "length_scale": 1.0, "noise_w": 0.333 },
              "phoneme_id_map": { "_": [0], "^": [1], "$": [2], "a": [14], "ɪ": [74], "aɪ": [161] }
            }
            """
                .trimIndent()
        val parsed = PiperVoiceConfig.parse(multiSpeakerJson)
        assertEquals("lithuanian", parsed.phonemeType)
        assertEquals(7, parsed.numSpeakers)
        assertEquals(2, parsed.defaultSpeakerId)
        assertArrayEquals(
            longArrayOf(1, 0, 161, 0, 2),
            piperPhonemeIds("aɪ", parsed.phonemeIdMap, matchMultiChar = true),
        )

        val baseSpec = NeuralVoiceCatalog.forLanguage("cy")!!
        assertEquals(0, baseSpec.speakerId)
        assertEquals(0L, resolveSpeakerId(baseSpec, parsed))
        assertEquals(3L, resolveSpeakerId(baseSpec.copy(speakerId = 3), parsed))
        assertEquals(2L, resolveSpeakerId(baseSpec.copy(speakerId = null), parsed))
        assertEquals(6L, resolveSpeakerId(baseSpec.copy(speakerId = 99), parsed))
        assertEquals(0L, resolveSpeakerId(baseSpec.copy(speakerId = -4), parsed))

        val pinyinJson =
            """
            {
              "audio": { "sample_rate": 22050 },
              "phoneme_type": "pinyin",
              "num_speakers": 1,
              "phoneme_id_map": { "_": [0], "^": [1], "$": [2], "Ø": [3] }
            }
            """
                .trimIndent()
        val pinyinConfig = PiperVoiceConfig.parse(pinyinJson)
        assertEquals("pinyin", pinyinConfig.phonemeType)
        assertEquals(1, pinyinConfig.numSpeakers)
        assertNull(pinyinConfig.defaultSpeakerId)
    }

    @Test
    fun piperPinyinPhonemizerDecomposesMandarinSyllablesDigitsAndSentences() {
        assertEquals(listOf("n", "i", "3"), PiperPhonemizer.splitPinyinSyllable("nǐ"))
        assertEquals(listOf("h", "ao", "3"), PiperPhonemizer.splitPinyinSyllable("hǎo"))
        assertEquals(listOf("zh", "ong", "1"), PiperPhonemizer.splitPinyinSyllable("zhōng"))
        assertEquals(listOf("Ø", "ai", "4"), PiperPhonemizer.splitPinyinSyllable("ài"))
        assertEquals(listOf("Ø", "er", "2"), PiperPhonemizer.splitPinyinSyllable("ér"))
        assertEquals(listOf("l", "v", "4"), PiperPhonemizer.splitPinyinSyllable("lǜ"))
        assertEquals(listOf("l", "ue", "4"), PiperPhonemizer.splitPinyinSyllable("lüè"))
        assertEquals(listOf("m", "a", "5"), PiperPhonemizer.splitPinyinSyllable("ma"))
        assertEquals(listOf("h", "eng", "5"), PiperPhonemizer.splitPinyinSyllable("hng"))
        assertEquals(listOf("m", "en", "4"), PiperPhonemizer.splitPinyinSyllable("m̀"))
        assertEquals("一", PiperPhonemizer.expandMandarinDigits("1"))

        val pinyinMap =
            mapOf(
                "_" to listOf(0),
                "^" to listOf(1),
                "$" to listOf(2),
                "Ø" to listOf(3),
                "n" to listOf(10),
                "h" to listOf(14),
                "y" to listOf(25),
                "w" to listOf(26),
                "o" to listOf(28),
                "ao" to listOf(32),
                "ong" to listOf(38),
                "i" to listOf(39),
                "1" to listOf(64),
                "3" to listOf(66),
                "4" to listOf(67),
                "。" to listOf(69),
                "，" to listOf(72),
            )
        val encoded = piperTokenIds(listOf("n", "i", "3", "h", "ao", "3", "。"), pinyinMap)
        assertArrayEquals(
            longArrayOf(1, 0, 10, 0, 39, 0, 66, 0, 14, 0, 32, 0, 66, 0, 69, 0, 2),
            encoded,
        )

        val dataFile =
            listOf(
                    File("../../data/readings/chinese-ordinary.json"),
                    File("../data/readings/chinese-ordinary.json"),
                    File("data/readings/chinese-ordinary.json"),
                )
                .first { it.isFile }
        val readings = ChineseReadings(dataFile.readBytes())

        // Warmup digit "1" must expand to Mandarin yī (y + i + 1) so neural warmup succeeds.
        val warmup = PiperPhonemizer.pinyinSentences(readings, "1", pinyinMap)
        assertEquals(listOf(listOf("y", "i", "1")), warmup)

        // Unconverted ASCII Latin tokens (e.g. "app") must not leak as bare phoneme symbols.
        val mixed = PiperPhonemizer.pinyinSentences(readings, "我用app。", pinyinMap)
        assertEquals(listOf(listOf("w", "o", "3", "y", "ong", "4", "。")), mixed)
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
        val zhText = "明天我们在哪里见面？"
        val zhMarks = estimateWordMarks(zhText, totalFrames = 22050)
        assertEquals(9, zhMarks.size)
        assertTrue(zhMarks.zipWithNext().all { (a, b) -> a.end <= b.start && a.frame < b.frame })
    }

    @Test
    fun neuralVoiceCatalogIntegrityAndCommercialLicenseCompliance() {
        val hex64 = Regex("^[0-9a-f]{64}$")
        val disallowedLicenseTokens =
            listOf("nc", "non-commercial", "personal", "gpl", "agpl", "unknown")
        val allowedLicenses =
            setOf(
                "Public Domain",
                "Unlicense",
                "CC0",
                "MIT",
                "Apache-2.0",
                "CC-BY",
                "CC-BY 4.0",
                "CC-BY-SA 3.0 ES",
                "CC-BY-SA 4.0",
                "Open RAIL-D 1.0",
            )
        assertEquals(
            "Catalog must contain 20 curated eSpeak-free voices",
            20,
            NeuralVoiceCatalog.all.size,
        )
        val languages = mutableSetOf<String>()
        val ids = mutableSetOf<String>()
        val multiSpeakerLanguages = setOf("af", "cy", "et", "gu", "mr")
        val allowedPhonemeTypes = setOf("rule_ipa", "text", "pinyin")
        val allowedRoots =
            listOf(
                NeuralVoiceSpec.BASE_URL,
                "https://github.com/FallSoftCo/vipi-clients/releases/download/",
            )
        for (spec in NeuralVoiceCatalog.all) {
            assertTrue("Duplicate language ${spec.language}", languages.add(spec.language))
            assertTrue("Duplicate voice id ${spec.id}", ids.add(spec.id))
            assertEquals(spec, NeuralVoiceCatalog.forLanguage(spec.language))
            assertTrue(
                "Invalid sample rate ${spec.sampleRate} for ${spec.id}",
                spec.sampleRate in setOf(16000, 22050),
            )
            assertTrue(
                "Unexpected phonemeType ${spec.phonemeType} for ${spec.id}",
                spec.phonemeType in allowedPhonemeTypes,
            )
            if (spec.phonemeType == "rule_ipa") {
                assertTrue(
                    "PermissiveIpaPhonemizer missing support for ${spec.language}",
                    PermissiveIpaPhonemizer.supports(spec.language),
                )
            }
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
            assertTrue(
                "Non-HTTPS onnxUrl for ${spec.id}",
                NeuralVoiceStore.isSafeVoiceUrl(spec.onnxUrl),
            )
            assertTrue(
                "Non-HTTPS configUrl for ${spec.id}",
                NeuralVoiceStore.isSafeVoiceUrl(spec.configUrl),
            )
            assertTrue(
                "Unexpected onnxUrl host for ${spec.id}: ${spec.onnxUrl}",
                allowedRoots.any { spec.onnxUrl.startsWith(it) },
            )
            assertTrue(
                "Unexpected configUrl host for ${spec.id}: ${spec.configUrl}",
                allowedRoots.any { spec.configUrl.startsWith(it) },
            )
            if (spec.language in multiSpeakerLanguages) {
                assertEquals("Expected speakerId=0 for ${spec.id}", 0, spec.speakerId)
            } else {
                assertNull("Expected null speakerId for single-speaker ${spec.id}", spec.speakerId)
            }
            assertTrue(
                "License '${spec.license}' on ${spec.id} not in commercial allowlist",
                spec.license in allowedLicenses,
            )
            val normalizedLicense = spec.license.lowercase()
            for (forbidden in disallowedLicenseTokens) {
                assertFalse(
                    "Disallowed license token '$forbidden' on ${spec.id}: ${spec.license}",
                    Regex("\\b${Regex.escape(forbidden)}\\b").containsMatchIn(normalizedLicense),
                )
            }
        }
        val expectedLanguages =
            listOf(
                "af",
                "be",
                "cy",
                "eo",
                "et",
                "ga",
                "gl",
                "gu",
                "hi",
                "ht",
                "is",
                "ka",
                "lt",
                "lv",
                "mk",
                "mr",
                "mt",
                "sq",
                "sw",
                "zh",
            )
        for (lang in expectedLanguages) {
            assertNotNull("Expected neural voice for $lang", NeuralVoiceCatalog.forLanguage(lang))
        }
        assertEquals(expectedLanguages.toSet(), NeuralVoiceCatalog.availableLanguages)
    }

    @Test
    fun neuralVoiceSpecResolvesCustomBaseUrlAndValidatesHttps() {
        val manifestJson =
            """
            {
              "version": 1,
              "defaultBaseUrl": "https://huggingface.co/rhasspy/piper-voices/resolve/main/",
              "voices": [
                {
                  "language": "xx",
                  "id": "xx_XX-custom-medium",
                  "phonemeType": "rule_ipa",
                  "sampleRate": 22050,
                  "speakerId": 2,
                  "baseUrl": "https://github.com/fallsoft/vipi-voices/releases/download/v1",
                  "onnxPath": "xx_XX-custom-medium.onnx",
                  "onnxBytes": 20000000,
                  "onnxSha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                  "configPath": "/xx_XX-custom-medium.onnx.json",
                  "configBytes": 4096,
                  "configSha256": "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210",
                  "license": "CC0"
                }
              ]
            }
            """
                .trimIndent()
        val parsed = NeuralVoiceCatalog.parse(manifestJson)
        assertEquals(1, parsed.size)
        val spec = parsed.single()
        assertEquals(2, spec.speakerId)
        assertEquals(
            "https://github.com/fallsoft/vipi-voices/releases/download/v1/xx_XX-custom-medium.onnx",
            spec.onnxUrl,
        )
        assertEquals(
            "https://github.com/fallsoft/vipi-voices/releases/download/v1/xx_XX-custom-medium.onnx.json",
            spec.configUrl,
        )
        assertTrue(NeuralVoiceStore.isSafeVoiceUrl(spec.onnxUrl))
        assertFalse(NeuralVoiceStore.isSafeVoiceUrl("http://example.com/voice.onnx"))
        assertFalse(NeuralVoiceStore.isSafeVoiceUrl("ftp://example.com/voice.onnx"))
        assertFalse(NeuralVoiceStore.isSafeVoiceUrl("not-a-url"))
    }

    private class FakeNativeSession : AutoCloseable {
        val closeCount = AtomicInteger(0)
        val closed: Boolean
            get() = closeCount.get() > 0

        override fun close() {
            closeCount.incrementAndGet()
        }
    }

    @Test
    fun refCountedSlotDefersCloseUntilInFlightLeaseReleasesOnEvictAndClear() {
        val slot = RefCountedSlot<FakeNativeSession>()
        val first = FakeNativeSession()
        val lease1 = slot.installAndAcquire("es-voice", first, slot.epoch())

        // Synchronous evict while lease1 is in flight must not close native handle prematurely.
        slot.evict("es-voice")
        assertFalse(first.closed)
        assertNull(slot.acquireIfMatching("es-voice"))

        // Releasing the lease closes the retired handle exactly once (and close() is idempotent).
        lease1.close()
        lease1.close()
        assertEquals(1, first.closeCount.get())

        // Same invariant holds for clear() and replacement.
        val second = FakeNativeSession()
        val lease2 = slot.installAndAcquire("fr-voice", second, slot.epoch())
        val third = FakeNativeSession()
        val lease3 = slot.installAndAcquire("de-voice", third, slot.epoch())
        assertFalse("Replaced handle must remain open while lease2 is active", second.closed)
        lease2.close()
        assertEquals(1, second.closeCount.get())

        slot.clear()
        assertFalse("Cleared handle must remain open while lease3 is active", third.closed)
        lease3.close()
        assertEquals(1, third.closeCount.get())
    }

    @Test
    fun refCountedSlotDoesNotCacheResourceLoadedBeforeEvictionEpoch() {
        val slot = RefCountedSlot<FakeNativeSession>()
        val staleEpoch = slot.epoch()
        // Simulate onTrimMemory / remove happening while createSession() is running on IO.
        slot.clear()

        val stale = FakeNativeSession()
        val lease = slot.installAndAcquire("es-voice", stale, staleEpoch)
        assertFalse(stale.closed)
        assertNull(
            "Stale load must not repopulate evicted cache",
            slot.acquireIfMatching("es-voice"),
        )
        lease.close()
        assertEquals(1, stale.closeCount.get())
    }

    @Test
    fun refCountedSlotConcurrentEvictClearAndUseNeverClosesInUseHandle() {
        val slot = RefCountedSlot<FakeNativeSession>()
        val created = CopyOnWriteArrayList<FakeNativeSession>()
        val prematureClose = AtomicBoolean(false)
        val done = AtomicBoolean(false)
        val started = CountDownLatch(4)
        val workersDone = CountDownLatch(2)
        val pool = Executors.newFixedThreadPool(4)

        try {
            // Two render/loader threads repeatedly acquiring/installing and asserting liveness.
            repeat(2) { worker ->
                pool.execute {
                    started.countDown()
                    try {
                        val ids = listOf("voice-a", "voice-b")
                        for (i in 0 until 400) {
                            val id = ids[(i + worker) % ids.size]
                            val lease =
                                slot.acquireIfMatching(id)
                                    ?: run {
                                        val epoch = slot.epoch()
                                        val fresh = FakeNativeSession().also { created.add(it) }
                                        slot.installAndAcquire(id, fresh, epoch)
                                    }
                            lease.use { active ->
                                if (active.value.closed) prematureClose.set(true)
                                Thread.yield()
                                if (active.value.closed) prematureClose.set(true)
                            }
                        }
                    } finally {
                        workersDone.countDown()
                    }
                }
            }
            // Two eviction/trim threads hammering evict() and clear() concurrently.
            repeat(2) { evictor ->
                pool.execute {
                    started.countDown()
                    while (!done.get()) {
                        if (evictor == 0) slot.evict("voice-a") else slot.clear()
                        Thread.yield()
                    }
                }
            }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            assertTrue(workersDone.await(10, TimeUnit.SECONDS))
            done.set(true)
            pool.shutdown()
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
        } finally {
            done.set(true)
            pool.shutdownNow()
        }

        slot.clear()
        assertFalse(
            "Observed use-after-free: native session closed while leased",
            prematureClose.get(),
        )
        assertTrue("Expected concurrent sessions to be created", created.isNotEmpty())
        for (session in created) {
            assertEquals("Every session must be closed exactly once", 1, session.closeCount.get())
        }
    }

    @Test
    fun neuralVoiceStoreHttpClientBlocksSslDowngradeRedirects() {
        val client = NeuralVoiceStore.createHttpClient()
        assertTrue(client.followRedirects)
        assertFalse(client.followSslRedirects)
    }
}
