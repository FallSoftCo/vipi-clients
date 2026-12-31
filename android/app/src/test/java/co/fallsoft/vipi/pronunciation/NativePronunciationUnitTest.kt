package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.immersion.HumanPronunciationBridge
import co.fallsoft.vipi.immersion.HumanSpeechStitcher
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.OggOpusDecodeException
import co.fallsoft.vipi.immersion.OggOpusDecoder
import co.fallsoft.vipi.immersion.OpusAudioDecoder
import co.fallsoft.vipi.immersion.PronunciationCdnClient
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.immersion.SliceMediaDataSource
import co.fallsoft.vipi.speech.PlaybackWords
import co.fallsoft.vipi.speech.PlayingWord
import co.fallsoft.vipi.speech.TimedPcm
import co.fallsoft.vipi.speech.WordCue
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class NativePronunciationUnitTest {

    private data class CapturedHttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
    )

    private class LoopbackCdnServer(
        private val routes: Map<String, Pair<Int, ByteArray>>,
        private val delayByPathMs: Map<String, Long> = emptyMap(),
    ) : AutoCloseable {
        private val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val requests = CopyOnWriteArrayList<CapturedHttpRequest>()
        val baseUrl: String
            get() = "http://127.0.0.1:${server.localPort}"

        private val worker =
            thread(start = true, isDaemon = true, name = "pronunciation-loopback-cdn") {
                while (running.get()) {
                    val socket =
                        try {
                            server.accept()
                        } catch (_: Exception) {
                            break
                        }
                    thread(start = true, isDaemon = true, name = "pronunciation-loopback-conn") {
                        runCatching {
                            socket.use { s ->
                                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                                val reqLine = reader.readLine() ?: return@use
                                val parts = reqLine.split(' ')
                                val method = parts.getOrNull(0).orEmpty()
                                val path = parts.getOrNull(1).orEmpty()
                                val headers = LinkedHashMap<String, String>()
                                while (true) {
                                    val line = reader.readLine() ?: break
                                    if (line.isEmpty()) break
                                    val colon = line.indexOf(':')
                                    if (colon > 0) {
                                        headers[line.substring(0, colon).trim()] =
                                            line.substring(colon + 1).trim()
                                    }
                                }
                                requests.add(CapturedHttpRequest(method, path, headers))
                                val delayMs = delayByPathMs[path] ?: 0L
                                if (delayMs > 0L) {
                                    try {
                                        Thread.sleep(delayMs)
                                    } catch (_: InterruptedException) {
                                        return@use
                                    }
                                }
                                val (code, body) = routes[path] ?: (404 to ByteArray(0))
                                val statusText = if (code == 200) "OK" else "Not Found"
                                val out = s.getOutputStream()
                                val headerText =
                                    "HTTP/1.1 $code $statusText\r\n" +
                                        "Content-Length: ${body.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                out.write(headerText.toByteArray(Charsets.US_ASCII))
                                if (body.isNotEmpty()) out.write(body)
                                out.flush()
                            }
                        }
                    }
                }
            }

        override fun close() {
            running.set(false)
            runCatching { server.close() }
            worker.join(1_000)
        }
    }

    private fun loadProtocolVectors(): JSONObject {
        val candidates =
            listOf(
                File("../../qa/protocol/pronunciation-vectors-v1.json"),
                File("../qa/protocol/pronunciation-vectors-v1.json"),
                File("qa/protocol/pronunciation-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Could not locate qa/protocol/pronunciation-vectors-v1.json")
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    private fun fixtureBytes(vectors: JSONObject, arrayKey: String, name: String): ByteArray {
        val arr = vectors.getJSONArray(arrayKey)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.getString("name") == name) {
                return hexToBytes(obj.getString("vpack_hex"))
            }
        }
        error("Fixture '$name' not found in $arrayKey")
    }

    private fun hexToBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0)
        return ByteArray(hex.length / 2) { idx ->
            hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }

    /** Deterministic non-silent synthetic 24 kHz sine decoder for pure-JVM DSP unit tests. */
    private class SyntheticToneDecoder(
        private val durationMs: Int = 240,
        private val freqHz: Double = 220.0,
        private val amplitude: Double = 14_000.0,
    ) : OpusAudioDecoder {
        val decodeCount = AtomicInteger(0)

        override fun decodeToPcm24k(oggOpusBytes: ByteArray): ShortArray {
            OggOpusDecoder.validateCompressedInput(oggOpusBytes, 0, oggOpusBytes.size)
            decodeCount.incrementAndGet()
            val count = HumanSpeechStitcher.msToSamples(durationMs)
            return ShortArray(count) { i ->
                val phase = 2.0 * PI * freqHz * i.toDouble() / HumanSpeechStitcher.SAMPLE_RATE
                (sin(phase) * amplitude).roundToInt().toShort()
            }
        }
    }

    @Test
    fun fullOneTapDegradingCycleAndWrapAndIdleReset() = runBlocking {
        val vectors = loadProtocolVectors()
        val esCore = fixtureBytes(vectors, "vpack_valid_fixtures", "es_core_two_accents")
        val tmpRoot = Files.createTempDirectory("vipi-pron-cycle-").toFile()
        try {
            val store =
                PronunciationStoreInstance(
                    noBackupFilesDir = File(tmpRoot, "noBackup"),
                    cacheDir = File(tmpRoot, "cache"),
                    isOfflineOnlyProvider = { true },
                )
            store.installCorePackBytes("es", esCore)

            var nowMs = 10_000L
            val bridge =
                HumanPronunciationBridge(
                    store = store,
                    decoder = SyntheticToneDecoder(),
                    clockMs = { nowMs },
                )

            // Multi-word phrase with both phrase clip (2 accents) and per-word clips -> full 5-step
            // degrading cycle + wrap!
            val targetId = "msg-1\u0000¿Cómo estás?"
            val expectedModes =
                listOf(
                    PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL to "Human · Mexico",
                    PronunciationPlaybackMode.HUMAN_WORDS_NORMAL to "Human · Mexico",
                    PronunciationPlaybackMode.HUMAN_SLOW to "Human · Slow · Spain",
                    PronunciationPlaybackMode.NEURAL_TTS_NORMAL to "Neural",
                    PronunciationPlaybackMode.NEURAL_TTS_SLOW to "Neural · Slow",
                    PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL to "Human · Mexico",
                )
            for ((idx, expected) in expectedModes.withIndex()) {
                val planned =
                    bridge.planNextTapWithFormatter(
                        targetId = targetId,
                        pieceTexts = listOf("¿Cómo estás?"),
                        language = "es",
                    )
                assertNotNull("Step $idx should produce a plan", planned)
                assertEquals(
                    "Step $idx mode mismatch",
                    expected.first,
                    planned!!.decision.cycleDecision.mode,
                )
                assertEquals("Step $idx label mismatch", expected.second, planned.decision.label)
                val expectedRate =
                    if (
                        expected.first == PronunciationPlaybackMode.HUMAN_SLOW ||
                            expected.first == PronunciationPlaybackMode.NEURAL_TTS_SLOW
                    ) {
                        0.78f
                    } else {
                        1.0f
                    }
                assertEquals(expectedRate, planned.decision.playbackRate, 0.001f)
                nowMs += 900L
                bridge.onPlaybackEnded(targetId)
                nowMs += 500L
            }

            // Advancing past the 12s idle reset window returns cleanly to step 0.
            nowMs += PronunciationPlaybackCyclePolicy.DEFAULT_IDLE_RESET_WINDOW_MS + 1L
            val afterIdle =
                bridge.planNextTapWithFormatter(
                    targetId = targetId,
                    pieceTexts = listOf("¿Cómo estás?"),
                    language = "es",
                )
            assertEquals(
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                afterIdle!!.decision.cycleDecision.mode,
            )

            // Single-word utterance deduplicates HUMAN_WORDS_NORMAL (skips repeating same clip).
            val single1 =
                bridge.planNextTapWithFormatter(
                    targetId = "msg-2\u0000cafetería",
                    pieceTexts = listOf("cafetería"),
                    language = "es",
                )
            assertEquals(
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                single1!!.decision.cycleDecision.mode,
            )
            bridge.onPlaybackEnded("msg-2\u0000cafetería")
            nowMs += 200L
            val single2 =
                bridge.planNextTapWithFormatter(
                    targetId = "msg-2\u0000cafetería",
                    pieceTexts = listOf("cafetería"),
                    language = "es",
                )
            assertEquals(
                PronunciationPlaybackMode.HUMAN_SLOW,
                single2!!.decision.cycleDecision.mode,
            )
            assertTrue(single2.decision.cycleDecision.preferAlternateAccent)
            assertEquals("Human · Slow · Spain", single2.decision.label)

            // Completely unmatched utterance gracefully degrades to NEURAL_TTS_NORMAL -> SLOW.
            val miss1 =
                bridge.planNextTapWithFormatter(
                    targetId = "msg-3\u0000desconocido",
                    pieceTexts = listOf("desconocido"),
                    language = "es",
                )
            assertEquals(
                PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                miss1!!.decision.cycleDecision.mode,
            )
            assertFalse(miss1.decision.isHumanMode)
            bridge.onPlaybackEnded("msg-3\u0000desconocido")
            nowMs += 200L
            val miss2 =
                bridge.planNextTapWithFormatter(
                    targetId = "msg-3\u0000desconocido",
                    pieceTexts = listOf("desconocido"),
                    language = "es",
                )
            assertEquals(
                PronunciationPlaybackMode.NEURAL_TTS_SLOW,
                miss2!!.decision.cycleDecision.mode,
            )
            assertEquals(0.78f, miss2.decision.playbackRate, 0.001f)
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    @Test
    fun stitcherRoomToneCrossfadePausesAnchorSpeakerAndExactKaraoke() = runBlocking {
        val vectors = loadProtocolVectors()
        val esCore = fixtureBytes(vectors, "vpack_valid_fixtures", "es_core_two_accents")
        val tmpRoot = Files.createTempDirectory("vipi-pron-stitch-").toFile()
        try {
            val store =
                PronunciationStoreInstance(
                    noBackupFilesDir = File(tmpRoot, "noBackup"),
                    cacheDir = File(tmpRoot, "cache"),
                    isOfflineOnlyProvider = { true },
                )
            store.installCorePackBytes("es", esCore)
            // High-amplitude step waveform proves 18ms Hann fade smooths clip boundaries cleanly.
            val decoder =
                SyntheticToneDecoder(durationMs = 260, freqHz = 330.0, amplitude = 18_000.0)
            val stitcher = HumanSpeechStitcher(store = store, decoder = decoder)

            val utterance = "¿Cómo estás, cafetería rara? ¡Cafetería!"
            val plan = stitcher.planUtterance(utterance, "es", hasNeuralTts = true)
            assertEquals(5, plan.spans.size)
            assertEquals(4, plan.capabilities.matchedHumanWordCount)
            assertEquals("Marreromarco", plan.capabilities.anchorWordSpeaker)
            assertEquals("es-MX", plan.capabilities.anchorWordAccent)
            assertEquals("Carmen_ES", plan.capabilities.alternateWordSpeaker)
            assertEquals("es-ES", plan.capabilities.alternateWordAccent)

            val neuralCalls = mutableListOf<String>()
            val neuralFallback: suspend (String, String) -> ShortArray? = { word, _ ->
                neuralCalls.add(word)
                ShortArray(HumanSpeechStitcher.msToSamples(200)) { i ->
                    val phase = 2.0 * PI * 440.0 * i.toDouble() / HumanSpeechStitcher.SAMPLE_RATE
                    (sin(phase) * 8_000.0).roundToInt().toShort()
                }
            }

            // 1. Normal stitched words mode
            val normalDecision =
                PronunciationPlaybackCyclePolicy.availableDecisions(plan.capabilities).first {
                    it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL
                }
            val normalSpeech = stitcher.synthesize(plan, normalDecision, neuralFallback)
            assertNotNull(normalSpeech)
            normalSpeech!!
            assertEquals(24_000, normalSpeech.wave.sampleRate)
            assertEquals(1, normalSpeech.wave.channels)
            assertEquals(4, normalSpeech.humanWordCount)
            assertEquals(1, normalSpeech.neuralFallbackCount)
            assertEquals(listOf("rara"), neuralCalls)
            assertEquals(5, normalSpeech.timedWords.size)

            // Anchor speaker consistency across all 4 human words (including cafetería which also
            // has Carmen_ES).
            val humanWords = normalSpeech.timedWords.filter { it.isHuman }
            assertEquals(4, humanWords.size)
            assertTrue(
                humanWords.all { it.speakerName == "Marreromarco" && it.accentCode == "es-MX" }
            )
            assertFalse(normalSpeech.timedWords[3].isHuman)

            // Exact UTF-16 ranges & exact SpeechMark frame offsets (±0 samples)
            for ((idx, tw) in normalSpeech.timedWords.withIndex()) {
                assertEquals(tw.token, utterance.substring(tw.startUtf16, tw.endUtf16))
                assertEquals(tw.startFrame, normalSpeech.wave.marks[idx].frame)
                assertEquals(tw.startUtf16, normalSpeech.wave.marks[idx].start)
                assertEquals(tw.endUtf16, normalSpeech.wave.marks[idx].end)
            }

            // Exact punctuation pause gaps in normal mode: 65ms, 140ms (comma), 65ms, 260ms (?).
            val tw = normalSpeech.timedWords
            assertEquals(HumanSpeechStitcher.msToSamples(65), tw[1].startFrame - tw[0].endFrame)
            assertEquals(HumanSpeechStitcher.msToSamples(140), tw[2].startFrame - tw[1].endFrame)
            assertEquals(HumanSpeechStitcher.msToSamples(65), tw[3].startFrame - tw[2].endFrame)
            assertEquals(HumanSpeechStitcher.msToSamples(260), tw[4].startFrame - tw[3].endFrame)

            // Verify filtered room-tone bed inside the 260ms sentence pause is non-zero & ~-62
            // dBFS.
            val allSamples = OggOpusDecoder.pcm16BytesToShorts(normalSpeech.wave.samples)
            val gapStart = tw[3].endFrame
            val gapEnd = tw[4].startFrame
            var sumSq = 0.0
            var nonZeroCount = 0
            for (i in gapStart until gapEnd) {
                val s = allSamples[i].toDouble()
                if (s != 0.0) nonZeroCount++
                sumSq += s * s
            }
            assertTrue(
                "Inter-word pause must contain room tone, not dead zero air",
                nonZeroCount > 100,
            )
            val gapRms = sqrt(sumSq / (gapEnd - gapStart).toDouble())
            val gapDbfs = 20.0 * log10(gapRms / 32768.0)
            assertTrue(
                "Room-tone floor should sit near -62 dBFS, got $gapDbfs dBFS",
                gapDbfs in -66.0..-58.0,
            )

            // Verify 18ms Hann crossfade prevents hard step click right at word boundary.
            val boundaryJump =
                abs(allSamples[tw[0].startFrame].toInt() - allSamples[tw[0].startFrame - 1].toInt())
            assertTrue(
                "Expected smooth Hann onset without step click, got delta=$boundaryJump",
                boundaryJump < 250,
            )

            // Verify PlaybackWords karaoke cursor hits every word at ±0 frame error.
            val timeline = PlaybackWords()
            val cues = buildList {
                for (word in tw) {
                    add(WordCue(word.startFrame, PlayingWord(word.utf16Range, null)))
                    add(WordCue(word.endFrame, null))
                }
            }
            timeline.append(TimedPcm(normalSpeech.wave, cues))
            assertNull(timeline.at(0))
            assertEquals(tw[0].utf16Range, timeline.at(tw[0].startFrame.toLong())?.script)
            assertNull(timeline.at(tw[0].endFrame.toLong()))
            assertEquals(tw[2].utf16Range, timeline.at(tw[2].startFrame.toLong())?.script)
            assertEquals(tw[4].utf16Range, timeline.at(tw[4].startFrame.toLong())?.script)

            // 2. Slow mode: 180ms / 240ms / 380ms pauses + alternate accent speaker (Carmen_ES).
            val slowDecision =
                PronunciationPlaybackCyclePolicy.availableDecisions(plan.capabilities).first {
                    it.mode == PronunciationPlaybackMode.HUMAN_SLOW
                }
            val slowSpeech = stitcher.synthesize(plan, slowDecision, neuralFallback)!!
            val slowTw = slowSpeech.timedWords
            assertEquals(
                HumanSpeechStitcher.msToSamples(180),
                slowTw[1].startFrame - slowTw[0].endFrame,
            )
            assertEquals(
                HumanSpeechStitcher.msToSamples(240),
                slowTw[2].startFrame - slowTw[1].endFrame,
            )
            assertEquals(
                HumanSpeechStitcher.msToSamples(180),
                slowTw[3].startFrame - slowTw[2].endFrame,
            )
            assertEquals(
                HumanSpeechStitcher.msToSamples(380),
                slowTw[4].startFrame - slowTw[3].endFrame,
            )
            // On cafetería (indices 2 and 4), alternate accent Carmen_ES (es-ES) is chosen!
            assertEquals("Carmen_ES", slowTw[2].speakerName)
            assertEquals("es-ES", slowTw[2].accentCode)
            assertEquals("Carmen_ES", slowTw[4].speakerName)
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    @Test
    fun oggOpusDecoderBoundsAndBombProtection() {
        // Bad magic rejected
        try {
            OggOpusDecoder.validateCompressedInput(ByteArray(64), 0, 64)
            fail("Expected OggOpusDecodeException for missing OggS header")
        } catch (_: OggOpusDecodeException) {}

        // Oversized compressed slice rejected
        val oversized = ByteArray(OggOpusDecoder.MAX_INPUT_BYTES + 1)
        oversized[0] = 'O'.code.toByte()
        oversized[1] = 'g'.code.toByte()
        oversized[2] = 'g'.code.toByte()
        oversized[3] = 'S'.code.toByte()
        try {
            OggOpusDecoder.validateCompressedInput(oversized, 0, oversized.size)
            fail("Expected OggOpusDecodeException for oversized slice")
        } catch (_: OggOpusDecodeException) {}

        // Exact 8.0s / 384,000 samples at 48 kHz passes; 384,001 samples or 8.1s rejected!
        OggOpusDecoder.validateDecodedBounds(384_000L, 48_000, 1)
        try {
            OggOpusDecoder.validateDecodedBounds(384_001L, 48_000, 1)
            fail("Expected decompression bomb guard on > 384,000 samples")
        } catch (_: OggOpusDecodeException) {}
        try {
            OggOpusDecoder.validateDecodedBounds(200_000L, 24_000, 1) // 8.33s > 8.0s
            fail("Expected decompression bomb guard on > 8.0s duration")
        } catch (_: OggOpusDecodeException) {}

        // SliceMediaDataSource boundary reads
        val backing = byteArrayOf(10, 20, 30, 40, 50, 60)
        val src = SliceMediaDataSource(backing, sliceOffset = 1, sliceLength = 4)
        assertEquals(4L, src.size)
        val out = ByteArray(10)
        assertEquals(4, src.readAt(0L, out, 0, 10))
        assertEquals(20, out[0].toInt())
        assertEquals(50, out[3].toInt())
        assertEquals(-1, src.readAt(4L, out, 0, 2))
        assertEquals(-1, src.readAt(-1L, out, 0, 2))

        // PCM16 bytes <-> shorts round-trip
        val shorts = shortArrayOf(-32768, -1234, 0, 1234, 32767)
        assertTrue(
            shorts.contentEquals(
                OggOpusDecoder.pcm16BytesToShorts(OggOpusDecoder.pcm16ShortsToBytes(shorts))
            )
        )
    }

    @Test
    fun stage2UnauthenticatedCdnBloomOfflineGateLruEvictionAttributionAndErasure() = runBlocking {
        // HTTPS-only guard refuses cleartext non-loopback endpoints even when loopback flag is
        // true.
        try {
            PronunciationCdnClient("http://voices.mambovipi.app", allowCleartextLoopback = false)
            fail("Expected cleartext HTTPS enforcement rejection")
        } catch (_: IllegalArgumentException) {}
        try {
            PronunciationCdnClient("http://voices.mambovipi.app", allowCleartextLoopback = true)
            fail("Expected cleartext non-loopback rejection")
        } catch (_: IllegalArgumentException) {}

        val vectors = loadProtocolVectors()
        val esCore = fixtureBytes(vectors, "vpack_valid_fixtures", "es_core_two_accents")
        val arBucket = fixtureBytes(vectors, "vpack_valid_fixtures", "ar_bucket_single_term")
        val disallowedLicenseVpack =
            fixtureBytes(vectors, "vpack_invalid_fixtures", "disallowed_license_id")
        val tamperedArBucket =
            arBucket.copyOf().also {
                it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte()
            }

        val arBucketCount = 64
        val arYesPath = "/" + VpackBucketKey.bucketPath("ar", "نعم", arBucketCount)
        val arTamperedKey = "تالف"
        val arTamperedPath = "/" + VpackBucketKey.bucketPath("ar", arTamperedKey, arBucketCount)
        val arBadLicKey = "كتاب"
        val arBadLicPath = "/" + VpackBucketKey.bucketPath("ar", arBadLicKey, arBucketCount)
        assertEquals(
            "Test bucket paths must be distinct",
            3,
            setOf(arYesPath, arTamperedPath, arBadLicPath).size,
        )

        val arBloomBytes =
            VpackBloomFilter.build("ar", listOf("نعم", arTamperedKey, arBadLicKey), 1024, 5)
                .encode()
        val esBloomBytes =
            VpackBloomFilter.build("es", listOf("cafetería", "cómo", "estás"), 1024, 5).encode()

        val catalogJson =
            JSONObject()
                .put("schema_version", 1)
                .put("cdn_base_url", "https://voices.mambovipi.app")
                .put(
                    "languages",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("lang", "es")
                                .put("pack_rev", 1)
                                .put(
                                    "core_pack",
                                    JSONObject()
                                        .put("path", "v1/es/es-core-v1.vpack")
                                        .put("bytes", esCore.size)
                                        .put("sha256", PronunciationCdnClient.sha256Hex(esCore))
                                        .put("terms", 4)
                                        .put("clips", 6)
                                        .put("speakers", 2),
                                )
                                .put(
                                    "buckets",
                                    JSONObject()
                                        .put("num_buckets", 64)
                                        .put("url_template", "v1/es/b/{bucket_hex}.vpack"),
                                )
                                .put(
                                    "bloom",
                                    JSONObject()
                                        .put("path", "v1/es/bloom-v1.bin")
                                        .put("bytes", esBloomBytes.size)
                                        .put(
                                            "sha256",
                                            PronunciationCdnClient.sha256Hex(esBloomBytes),
                                        ),
                                )
                        ),
                )
                .toString()

        val tmpRoot = Files.createTempDirectory("vipi-pron-store-").toFile()
        LoopbackCdnServer(
                mapOf(
                    "/v1/catalog-v1.json" to (200 to catalogJson.toByteArray(Charsets.UTF_8)),
                    "/v1/es/es-core-v1.vpack" to (200 to esCore),
                    "/v1/es/bloom-v1.bin" to (200 to esBloomBytes),
                    arYesPath to (200 to arBucket),
                    arTamperedPath to (200 to tamperedArBucket),
                    arBadLicPath to (200 to disallowedLicenseVpack),
                )
            )
            .use { server ->
                try {
                    val offlineFlag = AtomicBoolean(false)
                    val cdn = PronunciationCdnClient(server.baseUrl, allowCleartextLoopback = true)
                    val store =
                        PronunciationStoreInstance(
                            noBackupFilesDir = File(tmpRoot, "noBackup"),
                            cacheDir = File(tmpRoot, "cache"),
                            cdnClient = cdn,
                            isOfflineOnlyProvider = { offlineFlag.get() },
                        )

                    // 1. Stage 1 Core Pack verified download from catalog (SHA-256 + CRC32C)
                    val downloaded = store.downloadCorePackFromCdn("es")
                    assertEquals(4, downloaded.header.termCount)
                    assertTrue(store.isCorePackInstalled("es"))
                    val requestsAfterCoreInstall = server.requests.size

                    // Stage 1 lookup MUST make 0 network requests!
                    val coreHit = store.lookupTerm("es", "cafetería")
                    assertNotNull(coreHit)
                    assertEquals("cafetería", coreHit!!.term.canonicalKey)
                    assertEquals(requestsAfterCoreInstall, server.requests.size)

                    // 2. Missing Bloom filter for Arabic -> 0 network requests!
                    assertNull(store.lookupTerm("ar", "نَعَم"))
                    assertEquals(requestsAfterCoreInstall, server.requests.size)

                    // 3. Install Bloom filter, lookup absent word ("لا") -> 0 network requests!
                    store.installBloomFilterBytes("ar", arBloomBytes, bucketCount = arBucketCount)
                    assertNull(store.lookupTerm("ar", "لا"))
                    assertEquals(requestsAfterCoreInstall, server.requests.size)

                    // 4. "Offline pronunciations only" ON -> 0 network requests even for Bloom hit!
                    offlineFlag.set(true)
                    assertNull(store.lookupTerm("ar", "نَعَم"))
                    assertEquals(requestsAfterCoreInstall, server.requests.size)

                    // 5. Offline-only OFF -> fetches anonymous k~=100 bucket with ZERO auth/cookie
                    // headers!
                    offlineFlag.set(false)
                    val bucketHit = store.lookupTerm("ar", "نَعَم")
                    assertNotNull(bucketHit)
                    assertEquals("نعم", bucketHit!!.term.canonicalKey)
                    assertEquals("Zinou2go", bucketHit.clips.single().speaker.name)
                    assertEquals(VpackLicense.CC_BY_4_0, bucketHit.clips.single().speaker.license)
                    assertEquals(requestsAfterCoreInstall + 1, server.requests.size)
                    val bucketReq = server.requests.last()
                    assertEquals("GET", bucketReq.method)
                    assertEquals(arYesPath, bucketReq.path)
                    for (headerName in bucketReq.headers.keys) {
                        assertFalse(
                            "CDN request must never include Authorization",
                            headerName.equals("Authorization", ignoreCase = true),
                        )
                        assertFalse(
                            "CDN request must never include Cookie",
                            headerName.equals("Cookie", ignoreCase = true),
                        )
                        assertFalse(
                            "CDN request must never include X-Vipi-* header: $headerName",
                            headerName.startsWith("X-Vipi-", ignoreCase = true),
                        )
                    }

                    // Second lookup hits Stage 2 local LRU cache -> 0 new network requests!
                    val cachedHit = store.lookupTerm("ar", "نَعَم")
                    assertNotNull(cachedHit)
                    assertEquals(requestsAfterCoreInstall + 1, server.requests.size)

                    // Verify VipiHttpClients.pronunciationCdnClient actively strips forbidden
                    // auth/cookie/device headers even if injected on a raw Request!
                    val rawClient =
                        co.fallsoft.vipi.transport.VipiHttpClients.pronunciationCdnClient(
                            allowCleartextLoopback = true
                        )
                    val hostileReq =
                        okhttp3.Request.Builder()
                            .url("${server.baseUrl}$arYesPath")
                            .header("Authorization", "Bearer leaked-secret")
                            .header("Cookie", "session=leaked")
                            .header("X-Vipi-Device-Id", "device-123")
                            .get()
                            .build()
                    rawClient.newCall(hostileReq).execute().use { resp ->
                        assertEquals(200, resp.code)
                    }
                    val scrubbedReq = server.requests.last()
                    for (headerName in scrubbedReq.headers.keys) {
                        assertFalse(headerName.equals("Authorization", ignoreCase = true))
                        assertFalse(headerName.equals("Cookie", ignoreCase = true))
                        assertFalse(headerName.startsWith("X-Vipi-", ignoreCase = true))
                    }

                    // 6. Tampered CRC32C and disallowed NC license buckets rejected without
                    // caching!
                    assertNull(store.lookupTerm("ar", arTamperedKey))
                    assertNull(store.lookupTerm("ar", arBadLicKey))
                    val tamperedHex = VpackBucketKey.bucketHex("ar", arTamperedKey, arBucketCount)
                    val badLicHex = VpackBucketKey.bucketHex("ar", arBadLicKey, arBucketCount)
                    assertFalse(store.bucketFile("ar", tamperedHex).exists())
                    assertFalse(store.bucketFile("ar", badLicHex).exists())

                    // 7. License attribution ledger covers Stage 1 + Stage 2 speakers & licenses!
                    val attributions = store.collectAudioAttributions()
                    assertTrue(
                        attributions.any {
                            it.speakerName == "Marreromarco" &&
                                it.license == VpackLicense.CC_BY_SA_4_0
                        }
                    )
                    assertTrue(
                        attributions.any {
                            it.speakerName == "Carmen_ES" && it.license == VpackLicense.CC0_1_0
                        }
                    )
                    assertTrue(
                        attributions.any {
                            it.speakerName == "Zinou2go" && it.license == VpackLicense.CC_BY_4_0
                        }
                    )
                    val formatted =
                        NativePronunciationStore.formatAudioAttributionNotice(attributions)
                    assertTrue(
                        formatted.any { it.contains("Marreromarco") && it.contains("CC-BY-SA-4.0") }
                    )
                    assertTrue(
                        formatted.any { it.contains("Zinou2go") && it.contains("CC-BY-4.0") }
                    )

                    // 8. Atomic clearTransientCache() wipes Stage 2 buckets & non-installed Bloom,
                    //    preserves Stage 1 Core Pack AND its installed Bloom filter (P0-5)!
                    store.clearTransientCache()
                    assertEquals(0L, store.bucketCacheBytesUsed())
                    assertFalse(
                        File(tmpRoot, "cache/${PronunciationStoreInstance.BUCKETS_DIR_NAME}")
                            .exists()
                    )
                    assertTrue(
                        "Stage 1 core pack must remain intact",
                        store.isCorePackInstalled("es"),
                    )
                    assertTrue(
                        "Installed Core Pack Bloom filter must survive clearTransientCache()",
                        store.bloomFile("es").isFile,
                    )
                    assertFalse(
                        "Uninstalled language Bloom filter should be pruned on clearTransientCache()",
                        store.bloomFile("ar").exists(),
                    )
                    // Full account-deletion wipe (clearInstalledBloom = true) clears ALL Bloom!
                    store.clearTransientCache(clearInstalledBloom = true)
                    assertFalse(store.bloomFile("es").exists())

                    // 9. Deterministic LRU eviction under strict cache byte budget!
                    val tightBudget = arBucket.size.toLong() * 2L + 32L
                    val lruStore =
                        PronunciationStoreInstance(
                            noBackupFilesDir = File(tmpRoot, "lruNoBackup"),
                            cacheDir = File(tmpRoot, "lruCache"),
                            maxBucketCacheBytes = tightBudget,
                        )
                    lruStore.putVerifiedBucket("ar", "01", arBucket)
                    lruStore.putVerifiedBucket("ar", "02", arBucket)
                    assertTrue(lruStore.bucketFile("ar", "01").isFile)
                    assertTrue(lruStore.bucketFile("ar", "02").isFile)
                    // Touch bucket "01" via re-put/read so "02" becomes least recently used.
                    lruStore.putVerifiedBucket("ar", "01", arBucket)
                    // Inserting "03" must evict "02" and keep total bytes <= tightBudget!
                    lruStore.putVerifiedBucket("ar", "03", arBucket)
                    assertTrue(
                        "Cache used ${lruStore.bucketCacheBytesUsed()} > cap $tightBudget",
                        lruStore.bucketCacheBytesUsed() <= tightBudget,
                    )
                    assertTrue(
                        "Recently used bucket 01 should survive",
                        lruStore.bucketFile("ar", "01").isFile,
                    )
                    assertFalse(
                        "LRU bucket 02 should be evicted",
                        lruStore.bucketFile("ar", "02").isFile,
                    )
                    assertTrue(
                        "Newly written bucket 03 should exist",
                        lruStore.bucketFile("ar", "03").isFile,
                    )
                } finally {
                    tmpRoot.deleteRecursively()
                }
            }
    }

    @Test
    fun zeroCopyMmapReloadBoundedBucketCacheAndAtomicReplace() = runBlocking {
        val vectors = loadProtocolVectors()
        val esCore = fixtureBytes(vectors, "vpack_valid_fixtures", "es_core_two_accents")
        val arBucket = fixtureBytes(vectors, "vpack_valid_fixtures", "ar_bucket_single_term")
        val tmpRoot = Files.createTempDirectory("vipi-pron-mmap-").toFile()
        try {
            val noBackup = File(tmpRoot, "noBackup")
            val cache = File(tmpRoot, "cache")
            val store1 =
                PronunciationStoreInstance(
                    noBackupFilesDir = noBackup,
                    cacheDir = cache,
                    isOfflineOnlyProvider = { true },
                )
            store1.installCorePackBytes("es", esCore)
            // Atomic replace over an existing core pack must succeed cleanly without vanishing!
            store1.installCorePackBytes("es", esCore)
            assertTrue(store1.corePackFile("es").isFile)

            // Cold-start instance opens already-verified pack via FileChannel.map + openVerified!
            val coldStore =
                PronunciationStoreInstance(
                    noBackupFilesDir = noBackup,
                    cacheDir = cache,
                    isOfflineOnlyProvider = { true },
                )
            assertTrue(coldStore.isCorePackInstalled("es"))
            val coldHit = coldStore.lookupOffline("es", "cafetería")
            assertNotNull(coldHit)
            assertEquals("cafetería", coldHit!!.term.canonicalKey)

            // Insert 12 distinct verified buckets -> in-memory reader map stays strictly <= 8!
            for (i in 0 until 12) {
                val hex = "%02x".format(i)
                coldStore.putVerifiedBucket("ar", hex, arBucket)
            }
            assertTrue(
                "In-memory bucketReaders must stay bounded <= ${PronunciationStoreInstance.MAX_IN_MEMORY_BUCKET_READERS}, was ${coldStore.inMemoryBucketReaderCount()}",
                coldStore.inMemoryBucketReaderCount() <=
                    PronunciationStoreInstance.MAX_IN_MEMORY_BUCKET_READERS,
            )
            // Collecting attributions across all 12 buckets must NOT blow past bounded reader
            // cache!
            val attrs = coldStore.collectAudioAttributions()
            assertTrue(attrs.any { it.speakerName == "Marreromarco" })
            assertTrue(attrs.any { it.speakerName == "Zinou2go" })
            assertTrue(
                coldStore.inMemoryBucketReaderCount() <=
                    PronunciationStoreInstance.MAX_IN_MEMORY_BUCKET_READERS
            )
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    @Test
    fun stage2ConcurrentPrefetchBoundedTimeoutPreventsSequentialHang() = runBlocking {
        val vectors = loadProtocolVectors()
        val arBucket = fixtureBytes(vectors, "vpack_valid_fixtures", "ar_bucket_single_term")
        val bucketCount = 64
        val fastWord = "نعم"
        val slowWords = listOf("بيت", "كتاب", "شمس", "قمر")
        val fastPath = "/" + VpackBucketKey.bucketPath("ar", fastWord, bucketCount)
        val slowPaths = slowWords.map { "/" + VpackBucketKey.bucketPath("ar", it, bucketCount) }
        val distinctPaths = (listOf(fastPath) + slowPaths).distinct()
        assertTrue("Need distinct slow paths", distinctPaths.size >= 3)
        val bloomBytes =
            VpackBloomFilter.build("ar", listOf(fastWord) + slowWords, 2048, 5).encode()
        val tmpRoot = Files.createTempDirectory("vipi-pron-timeout-").toFile()

        val routes =
            buildMap<String, Pair<Int, ByteArray>> {
                put(fastPath, 200 to arBucket)
                for (sp in slowPaths) {
                    if (sp != fastPath) put(sp, 200 to arBucket)
                }
            }
        val delays =
            buildMap<String, Long> {
                for (sp in slowPaths) {
                    if (sp != fastPath) put(sp, 5_000L)
                }
            }
        LoopbackCdnServer(routes = routes, delayByPathMs = delays).use { server ->
            try {
                val cdn = PronunciationCdnClient(server.baseUrl, allowCleartextLoopback = true)
                val store =
                    PronunciationStoreInstance(
                        noBackupFilesDir = File(tmpRoot, "noBackup"),
                        cacheDir = File(tmpRoot, "cache"),
                        cdnClient = cdn,
                        isOfflineOnlyProvider = { false },
                    )
                store.installBloomFilterBytes("ar", bloomBytes, bucketCount = bucketCount)
                val bridge =
                    HumanPronunciationBridge(
                        store = store,
                        decoder = SyntheticToneDecoder(),
                        stage2PrefetchTimeoutMs = 450L,
                    )
                val startNs = System.nanoTime()
                val planned =
                    bridge.planNextTapWithFormatter(
                        targetId = "msg-hang-guard",
                        pieceTexts = listOf((slowWords + fastWord).joinToString(" ")),
                        language = "ar",
                        allowNetwork = true,
                    )
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                assertNotNull(planned)
                assertTrue(
                    "Stage 2 prefetch must terminate near 450ms timeout (never 4x5s hang), took ${elapsedMs}ms",
                    elapsedMs < 2_000L,
                )
                assertTrue(
                    "Fast bucket word must still be fetched concurrently and matched",
                    planned!!.capabilities.matchedHumanWordCount >= 1,
                )
            } finally {
                tmpRoot.deleteRecursively()
            }
        }
    }

    @Test
    fun capParityAndUtteranceCeiling120SecondsAndDecoderCancellation() = runBlocking {
        // P2-5A constant parity with iOS
        assertEquals(2_880_000, HumanSpeechStitcher.MAX_UTTERANCE_SAMPLES)
        assertEquals(
            PronunciationCatalogParser.MAX_CORE_PACK_BYTES,
            PronunciationCdnClient.MAX_CORE_PACK_BYTES,
        )
        assertEquals(2L * 1024L * 1024L, PronunciationCdnClient.MAX_BUCKET_BYTES)
        assertEquals(1_800L, PronunciationStoreInstance.STAGE2_PREFETCH_TIMEOUT_MS)

        val vectors = loadProtocolVectors()
        val esCore = fixtureBytes(vectors, "vpack_valid_fixtures", "es_core_two_accents")
        val tmpRoot = Files.createTempDirectory("vipi-pron-cap-").toFile()
        try {
            val store =
                PronunciationStoreInstance(
                    noBackupFilesDir = File(tmpRoot, "noBackup"),
                    cacheDir = File(tmpRoot, "cache"),
                    isOfflineOnlyProvider = { true },
                )
            store.installCorePackBytes("es", esCore)

            // 1. 400 repetitions x 500ms = 200s > 120s ceiling -> MUST abort cleanly (return null)
            //    so playback falls back smoothly to Neural TTS instead of silently truncating!
            val longDecoder = SyntheticToneDecoder(durationMs = 500)
            val stitcher = HumanSpeechStitcher(store = store, decoder = longDecoder)
            val longText = List(400) { "cafetería" }.joinToString(" ")
            val plan =
                stitcher.planUtterance(longText, "es", hasNeuralTts = true, allowNetwork = false)
            val wordsDecision =
                PronunciationPlaybackCyclePolicy.availableDecisions(plan.capabilities).first {
                    it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL
                }
            val stitched = stitcher.synthesize(plan, wordsDecision)
            assertNull(
                "Utterance exceeding 120s safety cap must abort cleanly rather than truncate",
                stitched,
            )
            assertTrue(
                "Should have aborted before decoding all 400 words, decoded=${longDecoder.decodeCount.get()}",
                longDecoder.decodeCount.get() < 400,
            )

            // 2. Coroutine cancellation mid-stitch propagates CancellationException immediately!
            var cancelledCaught = false
            val cancelingDecoder =
                object : OpusAudioDecoder {
                    var count = 0

                    override fun decodeToPcm24k(oggOpusBytes: ByteArray): ShortArray =
                        ShortArray(240)

                    override suspend fun decodeToPcm24kCancellable(
                        oggOpusBytes: ByteArray
                    ): ShortArray {
                        count++
                        if (count == 2) throw CancellationException("rapid tap cancelled decode")
                        return ShortArray(240)
                    }
                }
            val cancelStitcher = HumanSpeechStitcher(store = store, decoder = cancelingDecoder)
            val shortPlan =
                cancelStitcher.planUtterance("¿Cómo estás cafetería?", "es", allowNetwork = false)
            val job = launch {
                try {
                    cancelStitcher.synthesize(shortPlan, wordsDecision)
                } catch (_: CancellationException) {
                    cancelledCaught = true
                }
            }
            job.join()
            assertTrue(
                "CancellationException must propagate cleanly out of synthesize()",
                cancelledCaught,
            )
            assertEquals(
                "Must stop immediately upon cancellation without decoding remaining words",
                2,
                cancelingDecoder.count,
            )
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    @Test
    fun catalogParserIntegrationTtlCachingDeletionResetAndOrphanSweep() = runBlocking {
        val vectors = loadProtocolVectors()
        val esCore = fixtureBytes(vectors, "vpack_valid_fixtures", "es_core_two_accents")
        val arBucket = fixtureBytes(vectors, "vpack_valid_fixtures", "ar_bucket_single_term")
        val esSha = PronunciationCdnClient.sha256Hex(esCore)

        // Catalog exercises optional bloom=null, omitted url_template default, and unknown future
        // fields!
        val validCatalogBytes =
            JSONObject()
                .put("schema_version", 1)
                .put("cdn_base_url", "https://voices.mambovipi.app")
                .put("future_catalog_flag", true)
                .put(
                    "languages",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("lang", "es")
                                .put("pack_rev", 2)
                                .put("future_lang_meta", JSONObject().put("tier", "gold"))
                                .put(
                                    "core_pack",
                                    JSONObject()
                                        .put("path", "v1/es/es-core-v1.vpack")
                                        .put("bytes", esCore.size)
                                        .put("sha256", esSha)
                                        .put("terms", 4)
                                        .put("clips", 6)
                                        .put("speakers", 2),
                                )
                                .put("buckets", JSONObject().put("num_buckets", 64))
                                .put("bloom", JSONObject.NULL)
                        ),
                )
                .toString()
                .toByteArray(Charsets.UTF_8)

        val badNumBucketsCatalog =
            JSONObject()
                .put("schema_version", 1)
                .put(
                    "languages",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("lang", "es")
                                .put(
                                    "core_pack",
                                    JSONObject()
                                        .put("path", "v1/es/es-core-v1.vpack")
                                        .put("bytes", esCore.size)
                                        .put("sha256", esSha),
                                )
                                .put("buckets", JSONObject().put("num_buckets", 300))
                        ),
                )
                .toString()
                .toByteArray(Charsets.UTF_8)

        val tmpRoot = Files.createTempDirectory("vipi-pron-audit-").toFile()
        val noBackup = File(tmpRoot, "noBackup")
        val cache = File(tmpRoot, "cache")

        LoopbackCdnServer(
                routes =
                    mapOf(
                        "/v1/catalog-v1.json" to (200 to validCatalogBytes),
                        "/v1/es/es-core-v1.vpack" to (200 to esCore),
                    )
            )
            .use { server ->
                try {
                    var nowMs = 1_765_670_400_000L
                    val cdn = PronunciationCdnClient(server.baseUrl, allowCleartextLoopback = true)
                    val store =
                        PronunciationStoreInstance(
                            noBackupFilesDir = noBackup,
                            cacheDir = cache,
                            cdnClient = cdn,
                            isOfflineOnlyProvider = { false },
                            clockMs = { nowMs },
                            catalogTtlMs = 30L * 60_000L,
                        )

                    // 1. Canonical :core parser accepts optional bloom=null, default url_template,
                    // unknown keys
                    val cat1 = store.getCatalog()
                    val esEntry = cat1.entry("es-MX")
                    assertNotNull(esEntry)
                    assertNull(esEntry!!.bloom)
                    assertEquals("v1/es/b/{bucket_hex}.vpack", esEntry.buckets.urlTemplate)
                    assertEquals(1, server.requests.count { it.path == "/v1/catalog-v1.json" })

                    // 2. Bounded TTL cache serves second request with 0 extra HTTP calls!
                    nowMs += 10L * 60_000L
                    assertEquals(cat1, store.getCatalog())
                    assertEquals(1, server.requests.count { it.path == "/v1/catalog-v1.json" })

                    // 3. Advancing past TTL triggers fresh CDN fetch
                    nowMs += 25L * 60_000L
                    store.getCatalog()
                    assertEquals(2, server.requests.count { it.path == "/v1/catalog-v1.json" })

                    // 4. clearTransientCache() (AccountDeletion) resets cached catalog immediately!
                    store.clearTransientCache()
                    store.getCatalog()
                    assertEquals(3, server.requests.count { it.path == "/v1/catalog-v1.json" })

                    // 5. Download verified core pack + check orphan sweep leaves active downloads
                    // untouched!
                    store.downloadCorePackFromCdn("es")
                    assertTrue(store.isCorePackInstalled("es"))

                    val coreOrphan =
                        File(
                            noBackup,
                            "${PronunciationStoreInstance.CORE_DIR_NAME}/fr-core-v1.vpack.partial",
                        )
                    val activeDownload =
                        File(
                            noBackup,
                            "${PronunciationStoreInstance.CORE_DIR_NAME}/de-core-v1.vpack.partial",
                        )
                    val bucketOrphan =
                        File(
                            cache,
                            "${PronunciationStoreInstance.BUCKETS_DIR_NAME}/ar/01.vpack.tmp-deadbeef",
                        )
                    val bloomOrphan =
                        File(
                            cache,
                            "${PronunciationStoreInstance.BLOOM_DIR_NAME}/ar-bloom-v1.bin.partial-99",
                        )
                    listOf(coreOrphan, activeDownload, bucketOrphan, bloomOrphan).forEach {
                        it.parentFile!!.mkdirs()
                        it.writeBytes(byteArrayOf(1, 2, 3))
                    }

                    // Active file protected during live sweep; stale orphans deleted!
                    val liveRemoved =
                        store.sweepOrphanTempFiles(extraActiveFiles = setOf(activeDownload))
                    assertEquals(3, liveRemoved)
                    assertFalse(coreOrphan.exists())
                    assertFalse(bucketOrphan.exists())
                    assertFalse(bloomOrphan.exists())
                    assertTrue(
                        "Active download .partial must remain untouched",
                        activeDownload.exists(),
                    )
                    assertTrue(
                        "Installed valid core .vpack must remain intact",
                        store.corePackFile("es").isFile,
                    )

                    // Cold-start init automatically sweeps any leftover orphan .partial!
                    val coldStore =
                        PronunciationStoreInstance(
                            noBackupFilesDir = noBackup,
                            cacheDir = cache,
                            cdnClient = cdn,
                            isOfflineOnlyProvider = { true },
                        )
                    assertFalse(
                        "Cold-start sweep must delete leftover .partial",
                        activeDownload.exists(),
                    )
                    assertTrue(coldStore.isCorePackInstalled("es"))

                    // 6. Corrupt on-disk .vpack and bloom files self-delete cleanly on load
                    // failure!
                    val yesHex =
                        VpackBucketKey.bucketHex("ar", "نعم", VpackBucketKey.MIN_BUCKET_COUNT)
                    coldStore.putVerifiedBucket("ar", yesHex, arBucket)
                    coldStore.evictInMemoryBucketReaders()
                    assertEquals(0, coldStore.inMemoryBucketReaderCount())
                    val corruptBucket = coldStore.bucketFile("ar", yesHex)
                    corruptBucket.writeBytes("corrupted-vpack-bytes".toByteArray())
                    assertNull(coldStore.lookupOffline("ar", "نعم"))
                    assertFalse(
                        "Corrupt bucket .vpack must self-delete on load failure",
                        corruptBucket.exists(),
                    )

                    val corruptBloom = store.bloomFile("fr")
                    corruptBloom.parentFile!!.mkdirs()
                    corruptBloom.writeBytes("not-a-vbf1-bloom".toByteArray())
                    assertNull(store.lookupTerm("fr", "bonjour", allowNetwork = true))
                    assertFalse(
                        "Corrupt bloom .bin must self-delete on load failure",
                        corruptBloom.exists(),
                    )

                    val corruptCore = coldStore.corePackFile("de")
                    corruptCore.parentFile!!.mkdirs()
                    corruptCore.writeBytes("corrupted-core-vpack".toByteArray())
                    assertFalse(coldStore.isCorePackInstalled("de"))
                    assertFalse(
                        "Corrupt core .vpack must self-delete on load failure",
                        corruptCore.exists(),
                    )

                    coldStore.clearAll()
                    assertFalse(coldStore.corePackFile("es").exists())
                } finally {
                    tmpRoot.deleteRecursively()
                }
            }

        // 7. Malformed catalog (non-power-of-2 num_buckets=300) fails closed at CDN parse time!
        LoopbackCdnServer(routes = mapOf("/v1/catalog-v1.json" to (200 to badNumBucketsCatalog)))
            .use { badServer ->
                val badCdn =
                    PronunciationCdnClient(badServer.baseUrl, allowCleartextLoopback = true)
                try {
                    badCdn.fetchCatalog()
                    fail(
                        "Expected PronunciationCatalogParseException for non-power-of-2 num_buckets"
                    )
                } catch (err: PronunciationCatalogParseException) {
                    assertEquals(PronunciationCatalogErrorCode.INVALID_BUCKET_COUNT, err.code)
                }
            }
    }

    @Test
    fun audioInterruptionResetReturnsCycleToStepOneHumanPhraseNormal() = runBlocking {
        val vectors = loadProtocolVectors()
        val esCore = fixtureBytes(vectors, "vpack_valid_fixtures", "es_core_two_accents")
        val tmpRoot = Files.createTempDirectory("vipi-pron-interrupt-").toFile()
        try {
            val store =
                PronunciationStoreInstance(
                    noBackupFilesDir = File(tmpRoot, "noBackup"),
                    cacheDir = File(tmpRoot, "cache"),
                    isOfflineOnlyProvider = { true },
                )
            store.installCorePackBytes("es", esCore)
            var nowMs = 5_000L
            val bridge =
                HumanPronunciationBridge(
                    store = store,
                    decoder = SyntheticToneDecoder(),
                    clockMs = { nowMs },
                )
            val targetId = "msg-int\u0000¿Cómo estás?"

            // Tap 1 -> HUMAN_PHRASE_NORMAL; Tap 2 -> HUMAN_WORDS_NORMAL
            val tap1 =
                bridge.planNextTapWithFormatter(
                    targetId,
                    listOf("¿Cómo estás?"),
                    "es",
                    allowNetwork = false,
                )!!
            assertEquals(
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                tap1.decision.cycleDecision.mode,
            )
            bridge.onPlaybackEnded(targetId)
            nowMs += 400L

            val tap2 =
                bridge.planNextTapWithFormatter(
                    targetId,
                    listOf("¿Cómo estás?"),
                    "es",
                    allowNetwork = false,
                )!!
            assertEquals(
                PronunciationPlaybackMode.HUMAN_WORDS_NORMAL,
                tap2.decision.cycleDecision.mode,
            )

            // Simulate audio focus loss / Bluetooth ACTION_AUDIO_BECOMING_NOISY interruption
            bridge.reset()
            nowMs += 400L

            // Next tap MUST restart cleanly at step 1 (HUMAN_PHRASE_NORMAL), NOT step 3
            // (HUMAN_SLOW)!
            val afterInterruption =
                bridge.planNextTapWithFormatter(
                    targetId,
                    listOf("¿Cómo estás?"),
                    "es",
                    allowNetwork = false,
                )!!
            assertEquals(
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                afterInterruption.decision.cycleDecision.mode,
            )
            assertEquals(1.0f, afterInterruption.decision.playbackRate)
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
