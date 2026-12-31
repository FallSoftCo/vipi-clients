package co.fallsoft.vipi.pronunciation

import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.BrowserHighlightSpan
import co.fallsoft.vipi.immersion.BrowserTranslatedSegment
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageTextView
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.HumanPronunciationBridge
import co.fallsoft.vipi.immersion.HumanSpeechStitcher
import co.fallsoft.vipi.immersion.ImmersionBrowserSpeechExtractor
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.OggOpusDecodeException
import co.fallsoft.vipi.immersion.OggOpusDecoder
import co.fallsoft.vipi.immersion.PracticeOptions
import co.fallsoft.vipi.immersion.PronunciationCdnClient
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.immersion.PronunciationWordTokenizer
import co.fallsoft.vipi.immersion.WordReplacement
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.MessageSpeech
import co.fallsoft.vipi.speech.PcmSpeechPlayer
import co.fallsoft.vipi.speech.PlaybackWords
import co.fallsoft.vipi.speech.PlayingWord
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.speech.TimedPcm
import co.fallsoft.vipi.speech.WordCue
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Dedicated physical Pixel 6 (`arm64-v8a`) hardware verification for Vipi's Native Human
 * Pronunciation Engine:
 * 1. Real `MediaExtractor` + `SliceMediaDataSource` + `MediaCodec("audio/opus")` decoding on every
 *    canonical `ffmpeg`-encoded `.vpack` clip from `qa/protocol/pronunciation-vectors-v1.json` plus
 *    real 9-second Opus decompression bomb rejection.
 * 2. Real multi-word Opus stitching + Piper/TTS bridge + `-62 dBFS` room-tone + exact punctuation
 *    pauses + sample-exact `PlaybackWords` karaoke + real `PcmSpeechPlayer` playback at `1.0x` and
 *    `0.78x` (`PlaybackParams` pitch-preserved) on physical Pixel 6 audio hardware.
 * 3. Live `127.0.0.1` loopback Stage 2 `k ~= 100` CDN fetch asserting zero auth/cookie/`X-Vipi-*`
 *    headers, CRC32C verification, tamper rejection, local LRU caching, attribution ledger, and
 *    unconditional erasure on `AccountDeletion.eraseLocal` and `Authentication.signOutLocally`.
 */
@RunWith(AndroidJUnit4::class)
class NativePronunciationHardwareDeviceTest {

    private data class CapturedRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
    )

    private class DeviceLoopbackServer(
        private val routes: Map<String, Pair<Int, ByteArray>>,
        private val delaysMs: Map<String, Long> = emptyMap(),
    ) : AutoCloseable {
        private val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val requests = CopyOnWriteArrayList<CapturedRequest>()
        val baseUrl: String
            get() = "http://127.0.0.1:${server.localPort}"

        private val worker =
            thread(start = true, isDaemon = true, name = "pixel6-pronunciation-loopback") {
                while (running.get()) {
                    val socket =
                        try {
                            server.accept()
                        } catch (_: Exception) {
                            break
                        }
                    thread(start = true, isDaemon = true, name = "pixel6-pron-req") {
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
                                requests.add(CapturedRequest(method, path, headers))
                                val delayMs = delaysMs[path] ?: 0L
                                if (delayMs > 0L) Thread.sleep(delayMs)
                                val (code, body) = routes[path] ?: (404 to ByteArray(0))
                                val status = if (code == 200) "OK" else "Not Found"
                                val out = s.getOutputStream()
                                val head =
                                    "HTTP/1.1 $code $status\r\n" +
                                        "Content-Length: ${body.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                out.write(head.toByteArray(Charsets.US_ASCII))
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

    private fun loadVectors(): JSONObject {
        val inst = InstrumentationRegistry.getInstrumentation()
        val text =
            inst.context.assets.open("pronunciation-vectors-v1.json").bufferedReader().use {
                it.readText()
            }
        return JSONObject(text)
    }

    private fun validFixtureBytes(vectors: JSONObject, name: String): ByteArray {
        val arr = vectors.getJSONArray("vpack_valid_fixtures")
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.getString("name") == name) {
                return hexToBytes(obj.getString("vpack_hex"))
            }
        }
        error("Fixture $name missing")
    }

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    private fun measureRmsDbfsAndPeak(samples: ShortArray): Pair<Double, Int> {
        var sumSq = 0.0
        var peak = 0
        for (s in samples) {
            val v = s.toInt()
            sumSq += v.toDouble() * v.toDouble()
            val a = abs(v)
            if (a > peak) peak = a
        }
        val rms = sqrt(sumSq / samples.size.coerceAtLeast(1).toDouble())
        val dbfs = 20.0 * log10(maxOf(rms / 32768.0, 1e-9))
        return dbfs to peak
    }

    @Test
    fun realArm64OpusHardwareDecodeAllCanonicalVectorClipsAndRejectBomb() {
        val inst = InstrumentationRegistry.getInstrumentation()
        Log.i(
            TAG,
            "Device=${Build.MODEL} ABIs=${Build.SUPPORTED_ABIS.joinToString(",")}",
        )
        assertTrue(
            "Expected arm64-v8a hardware device, got ${Build.SUPPORTED_ABIS.joinToString()}",
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" },
        )

        val vectors = loadVectors()
        val esReader = VpackReader.parse(validFixtureBytes(vectors, "es_core_two_accents"))
        val arReader = VpackReader.parse(validFixtureBytes(vectors, "ar_bucket_single_term"))

        val decodeTargets =
            listOf(
                Triple("es:cómo", esReader, esReader.lookup("cómo")!!),
                Triple("es:estás", esReader, esReader.lookup("estás")!!),
                Triple("es:cafetería", esReader, esReader.lookup("cafetería")!!),
                Triple("es:cómo estás", esReader, esReader.lookup("cómo estás")!!),
                Triple("ar:نعم", arReader, arReader.lookup("نعم")!!),
            )

        var decodedClipCount = 0
        var totalDecodeMs = 0.0
        for ((label, reader, term) in decodeTargets) {
            for (clip in term.clips) {
                val opusBytes = reader.readClipAudio(clip)
                val t0 = SystemClock.elapsedRealtimeNanos()
                val pcm24k = OggOpusDecoder.decodeToPcm24k(opusBytes)
                val elapsedMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000.0
                totalDecodeMs += elapsedMs
                decodedClipCount++

                val (rmsDbfs, peak) = measureRmsDbfsAndPeak(pcm24k)
                val decodedDurationMs = pcm24k.size * 1000.0 / OggOpusDecoder.TARGET_SAMPLE_RATE
                Log.i(
                    TAG,
                    "HW_OPUS_DECODE clip=$label accent=${clip.accentCode} " +
                        "opusBytes=${opusBytes.size} samples24k=${pcm24k.size} " +
                        "decodedMs=${"%.1f".format(decodedDurationMs)} " +
                        "decodeLatencyMs=${"%.2f".format(elapsedMs)} " +
                        "rmsDbfs=${"%.1f".format(rmsDbfs)} peak=$peak",
                )

                assertTrue("Decoded PCM empty for $label", pcm24k.size > 1_000)
                assertTrue(
                    "Decoded PCM exceeded 24 kHz safety cap for $label",
                    pcm24k.size <= OggOpusDecoder.MAX_OUTPUT_SAMPLES_24K,
                )
                assertTrue(
                    "Decoded PCM for $label appears silent (peak=$peak, rms=$rmsDbfs)",
                    peak > 500 && rmsDbfs > -55.0,
                )
                assertTrue(
                    "Expected fast hardware/native Opus decode (< 1000ms), got ${elapsedMs}ms",
                    elapsedMs < 1_000.0,
                )
            }
        }
        assertEquals("Expected all 7 canonical Ogg Opus clips decoded", 7, decodedClipCount)
        Log.i(
            TAG,
            "HW_OPUS_SUMMARY clips=$decodedClipCount avgDecodeMs=${"%.2f".format(totalDecodeMs / decodedClipCount)}",
        )

        // Real 9.0-second ffmpeg-encoded Ogg Opus decompression bomb MUST be hard-rejected!
        val bombBytes =
            inst.context.assets.open("pronunciation/bomb_9s.opus").use { it.readBytes() }
        assertTrue(
            "Bomb fixture must fit under compressed cap",
            bombBytes.size < OggOpusDecoder.MAX_INPUT_BYTES,
        )
        try {
            OggOpusDecoder.decodeToPcm24k(bombBytes)
            fail("Expected OggOpusDecodeException for 9.0s Opus decompression bomb")
        } catch (expected: OggOpusDecodeException) {
            Log.i(TAG, "HW_OPUS_BOMB_REJECTED bytes=${bombBytes.size} reason=${expected.message}")
        }
    }

    @Test
    fun realHardwareOpusStitchingKaraokeAndPcmSpeechPlayerNormalAndSlow() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vectors = loadVectors()
        val esCore = validFixtureBytes(vectors, "es_core_two_accents")
        val store = NativePronunciationStore.instance(context)
        try {
            store.installCorePackBytes("es", esCore)
            var nowMs = 50_000L
            val bridge =
                HumanPronunciationBridge(
                    store = store,
                    decoder = OggOpusDecoder,
                    clockMs = { nowMs },
                )

            // Verify real 5-step Founder cycle with real Android Context string formatting
            val cycleTarget = "hw-msg-1\u0000¿Cómo estás?"
            val tap1 = bridge.planNextTap(context, cycleTarget, listOf("¿Cómo estás?"), "es")!!
            assertEquals(
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                tap1.decision.cycleDecision.mode,
            )
            assertEquals("Human · Mexico", tap1.decision.label)
            bridge.onPlaybackEnded(cycleTarget)
            nowMs += 300L

            val tap2 = bridge.planNextTap(context, cycleTarget, listOf("¿Cómo estás?"), "es")!!
            assertEquals(
                PronunciationPlaybackMode.HUMAN_WORDS_NORMAL,
                tap2.decision.cycleDecision.mode,
            )
            assertEquals("Human · Mexico", tap2.decision.label)
            bridge.onPlaybackEnded(cycleTarget)
            nowMs += 300L

            val tap3 = bridge.planNextTap(context, cycleTarget, listOf("¿Cómo estás?"), "es")!!
            assertEquals(PronunciationPlaybackMode.HUMAN_SLOW, tap3.decision.cycleDecision.mode)
            assertEquals("Human · Slow · Spain", tap3.decision.label)
            assertEquals(0.78f, tap3.decision.playbackRate, 0.001f)

            // Stitch real decoded Pixel 6 Opus words + rare missing word fallback ("rara")
            val stitcher = HumanSpeechStitcher(store = store, decoder = OggOpusDecoder)
            val utterance = "¿Cómo estás, cafetería rara?"
            val plan = stitcher.planUtterance(utterance, "es", hasNeuralTts = true)
            val wordsDecision =
                PronunciationPlaybackCyclePolicy.availableDecisions(plan.capabilities).first {
                    it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL
                }
            val tStitch0 = SystemClock.elapsedRealtimeNanos()
            val stitched =
                stitcher.synthesize(plan, wordsDecision) { _, _ ->
                    // Real 24 kHz Piper-equivalent fallback PCM for missing word "rara"
                    ShortArray(HumanSpeechStitcher.msToSamples(220)) { i ->
                        val p = 2.0 * PI * 320.0 * i.toDouble() / HumanSpeechStitcher.SAMPLE_RATE
                        (sin(p) * 10_000.0).roundToInt().toShort()
                    }
                }
            val stitchMs = (SystemClock.elapsedRealtimeNanos() - tStitch0) / 1_000_000.0
            assertNotNull(stitched)
            stitched!!
            assertEquals(3, stitched.humanWordCount)
            assertEquals(1, stitched.neuralFallbackCount)
            assertEquals(4, stitched.timedWords.size)
            assertEquals(
                HumanSpeechStitcher.msToSamples(65),
                stitched.timedWords[1].startFrame - stitched.timedWords[0].endFrame,
            )
            assertEquals(
                HumanSpeechStitcher.msToSamples(140),
                stitched.timedWords[2].startFrame - stitched.timedWords[1].endFrame,
            )
            assertEquals(
                HumanSpeechStitcher.msToSamples(65),
                stitched.timedWords[3].startFrame - stitched.timedWords[2].endFrame,
            )
            Log.i(
                TAG,
                "HW_STITCH_COMPLETE stitchMs=${"%.2f".format(stitchMs)} " +
                    "totalMs=${"%.1f".format(stitched.wave.durationMs)} " +
                    "humanWords=${stitched.humanWordCount} neuralFallback=${stitched.neuralFallbackCount}",
            )

            // Play stitched 1.0x human+bridge audio through REAL Pixel 6 AudioTrack
            // (PcmSpeechPlayer)
            val attrs =
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            val timeline = PlaybackWords()
            val cues = buildList {
                for (tw in stitched.timedWords) {
                    add(WordCue(tw.startFrame, PlayingWord(tw.utf16Range, null)))
                    add(WordCue(tw.endFrame, null))
                }
            }
            timeline.append(TimedPcm(stitched.wave, cues))

            withContext(Dispatchers.IO) {
                PcmSpeechPlayer(24_000, 1, attrs, playbackSpeed = 1.0f).use { player ->
                    var started = false
                    player.append(stitched.wave) { started = true }
                    assertTrue("PcmSpeechPlayer must start playback on Pixel 6", started)
                    player.finish()
                    assertTrue("AudioTrack must advance frames", player.playedFrames > 0L)
                }

                // Also play whole-phrase alternate accent es-ES at 0.78x pitch-preserved slow
                // speed!
                val phraseSlow = bridge.synthesizePiece(tap3.piecePlans.single(), tap3.decision)!!
                assertEquals("es-ES", phraseSlow.accentCode)
                assertEquals("Carmen_ES", phraseSlow.speakerName)
                PcmSpeechPlayer(24_000, 1, attrs, playbackSpeed = 0.78f).use { slowPlayer ->
                    assertTrue(
                        "Pixel 6 AudioTrack must apply 0.78x PlaybackParams",
                        slowPlayer.playbackParamsApplied,
                    )
                    slowPlayer.append(phraseSlow.wave) {}
                    slowPlayer.finish()
                    assertTrue(slowPlayer.playedFrames > 0L)
                }
            }
        } finally {
            store.removeCorePack("es")
            NativePronunciationStore.clearTransientCache(context)
        }
    }

    @Test
    fun realLoopbackStage2BucketFetchPrivacyZeroAuthHeadersAndAccountDeletionWipe() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vectors = loadVectors()
        val esCore = validFixtureBytes(vectors, "es_core_two_accents")
        val arBucket = validFixtureBytes(vectors, "ar_bucket_single_term")
        val tamperedBucket =
            arBucket.copyOf().also {
                it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte()
            }

        val bucketCount = 64
        val arYesPath = "/" + VpackBucketKey.bucketPath("ar", "نعم", bucketCount)
        val arTamperedKey = "تالف"
        val arTamperedPath = "/" + VpackBucketKey.bucketPath("ar", arTamperedKey, bucketCount)
        assertTrue(arYesPath != arTamperedPath)

        val arBloom = VpackBloomFilter.build("ar", listOf("نعم", arTamperedKey), 1024, 5).encode()

        NativePronunciationStore.clearTransientCache(context)
        NativePronunciationStore.setOfflineOnly(context, false)

        DeviceLoopbackServer(
                mapOf(
                    arYesPath to (200 to arBucket),
                    arTamperedPath to (200 to tamperedBucket),
                )
            )
            .use { server ->
                val cdn = PronunciationCdnClient(server.baseUrl, allowCleartextLoopback = true)
                val store =
                    PronunciationStoreInstance(
                        noBackupFilesDir = context.noBackupFilesDir,
                        cacheDir = context.cacheDir,
                        cdnClient = cdn,
                        isOfflineOnlyProvider = { NativePronunciationStore.isOfflineOnly(context) },
                    )
                try {
                    store.installCorePackBytes("es", esCore)
                    store.installBloomFilterBytes("ar", arBloom, bucketCount = bucketCount)

                    // 1. Offline-only toggle blocks network completely (0 requests)
                    NativePronunciationStore.setOfflineOnly(context, true)
                    assertNull(store.lookupTerm("ar", "نَعَم"))
                    assertEquals(0, server.requests.size)

                    // 2. Live unauthenticated Stage 2 fetch over Pixel 6 loopback
                    NativePronunciationStore.setOfflineOnly(context, false)
                    val fetched = store.lookupTerm("ar", "نَعَم")
                    assertNotNull("Expected Stage 2 loopback fetch hit for نعم", fetched)
                    assertEquals("Zinou2go", fetched!!.clips.single().speaker.name)
                    assertEquals(VpackLicense.CC_BY_4_0, fetched.clips.single().speaker.license)
                    assertEquals(1, server.requests.size)

                    // Assert ZERO auth, cookie, or X-Vipi-* headers on the wire!
                    val captured = server.requests.single()
                    assertEquals("GET", captured.method)
                    assertEquals(arYesPath, captured.path)
                    for (header in captured.headers.keys) {
                        assertFalse(header.equals("Authorization", ignoreCase = true))
                        assertFalse(header.equals("Cookie", ignoreCase = true))
                        assertFalse(header.startsWith("X-Vipi-", ignoreCase = true))
                    }

                    // Decode the fetched Arabic Ogg Opus clip on real Pixel 6 MediaCodec!
                    val arPcm = OggOpusDecoder.decodeToPcm24k(fetched.clips.single().audioBytes)
                    val (arDbfs, arPeak) = measureRmsDbfsAndPeak(arPcm)
                    assertTrue(
                        "Fetched Arabic Opus must decode non-silent PCM",
                        arPeak > 500 && arDbfs > -55.0,
                    )

                    // 3. Second lookup served from Stage 2 local LRU cache (still 1 HTTP request!)
                    assertNotNull(store.lookupTerm("ar", "نَعَم"))
                    assertEquals(1, server.requests.size)

                    // 4. Tampered CRC32C bucket hard-rejected & never cached!
                    assertNull(store.lookupTerm("ar", arTamperedKey))
                    val tamperedHex = VpackBucketKey.bucketHex("ar", arTamperedKey, bucketCount)
                    assertFalse(store.bucketFile("ar", tamperedHex).exists())

                    // 5. Attribution registry surfaces both Stage 1 and Stage 2 speakers/licenses!
                    val attributions = NativePronunciationStore.collectAudioAttributions(context)
                    assertTrue(
                        attributions.any {
                            it.speakerName == "Marreromarco" &&
                                it.license == VpackLicense.CC_BY_SA_4_0
                        }
                    )
                    assertTrue(
                        attributions.any {
                            it.speakerName == "Zinou2go" && it.license == VpackLicense.CC_BY_4_0
                        }
                    )

                    // 6. AccountDeletion.eraseLocal wipes Stage 2 buckets, Bloom, and offline pref!
                    NativePronunciationStore.setOfflineOnly(context, true)
                    val bucketsDir =
                        File(context.cacheDir, PronunciationStoreInstance.BUCKETS_DIR_NAME)
                    val bloomDir =
                        File(context.noBackupFilesDir, PronunciationStoreInstance.BLOOM_DIR_NAME)
                    assertTrue(bucketsDir.exists())
                    assertTrue(bloomDir.exists())

                    AccountDeletion.eraseLocal(
                        context,
                        DeletionRecord(
                            account = UUID.randomUUID(),
                            userID = "user_hw_pron_wipe",
                            secret = "test-secret",
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                    assertFalse(
                        "AccountDeletion.eraseLocal must wipe Stage 2 buckets",
                        bucketsDir.exists(),
                    )
                    assertFalse(
                        "AccountDeletion.eraseLocal must wipe Bloom filters",
                        bloomDir.exists(),
                    )
                    assertFalse(
                        "AccountDeletion.eraseLocal must reset offline-only pref",
                        NativePronunciationStore.isOfflineOnly(context),
                    )

                    // 7. Authentication.signOutLocally wipes Stage 2 buckets & uninstalled Bloom,
                    // while PRESERVING installed Core Pack Bloom (P0-5)!
                    val esBloom =
                        VpackBloomFilter.build("es", listOf("cafetería"), 1024, 5).encode()
                    store.installCorePackBytes("es", esCore)
                    store.installBloomFilterBytes("es", esBloom, bucketCount = bucketCount)
                    store.installBloomFilterBytes("ar", arBloom, bucketCount = bucketCount)
                    store.putVerifiedBucket("ar", "01", arBucket)
                    assertTrue(bucketsDir.exists())
                    assertTrue(store.bloomFile("es").exists())
                    assertTrue(store.bloomFile("ar").exists())

                    withContext(Dispatchers.Main) { Authentication(context).signOutLocally() }
                    assertFalse(
                        "Authentication.signOutLocally must wipe Stage 2 buckets",
                        bucketsDir.exists(),
                    )
                    assertTrue(
                        "Authentication.signOutLocally must preserve installed Core Pack Bloom (P0-5)",
                        store.bloomFile("es").exists(),
                    )
                    assertFalse(
                        "Authentication.signOutLocally must prune uninstalled language Bloom",
                        store.bloomFile("ar").exists(),
                    )
                } finally {
                    store.deleteCorePack("es")
                    NativePronunciationStore.clearForAccountDeletion(context)
                    NativePronunciationStore.setOfflineOnly(context, false)
                }
            }
    }

    @Test
    fun zeroCopyMmapOpenVerifiedAndBoundedBucketCacheOnPixel6(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vectors = loadVectors()
        val esCore = validFixtureBytes(vectors, "es_core_two_accents")
        val arBucket = validFixtureBytes(vectors, "ar_bucket_single_term")
        val root = File(context.cacheDir, "hw-pron-mmap-${UUID.randomUUID()}")
        val noBackup = File(root, "nobackup")
        val cache = File(root, "cache")
        try {
            val writerStore =
                PronunciationStoreInstance(
                    noBackupFilesDir = noBackup,
                    cacheDir = cache,
                    isOfflineOnlyProvider = { true },
                )
            writerStore.installCorePackBytes("es", esCore)
            for (i in 0 until 10) {
                writerStore.putVerifiedBucket("ar", "%02x".format(i), arBucket)
            }

            // Cold-start instance opens already-verified .vpack files via
            // FileChannel.map(READ_ONLY)
            // + VpackReader.openVerified(ByteBufferSource(mapped)) with zero heap array copy.
            val coldStore =
                PronunciationStoreInstance(
                    noBackupFilesDir = noBackup,
                    cacheDir = cache,
                    isOfflineOnlyProvider = { true },
                )
            val cafe = coldStore.lookupTerm("es", "cafetería")
            assertNotNull("Cold mmap openVerified must serve cafetería", cafe)
            val pcm = OggOpusDecoder.decodeToPcm24k(cafe!!.clips.first().audioBytes)
            val (dbfs, peak) = measureRmsDbfsAndPeak(pcm)
            assertTrue("Decoded mmap clip must be non-silent", peak > 500 && dbfs > -55.0)

            // Exercise all 10 cached buckets and verify bounded <= 8 in-memory reader LRU
            val bloom =
                VpackBloomFilter.build(
                        "ar",
                        (0 until 10).map { "word_$it" } + "نعم",
                        1024,
                        5,
                    )
                    .encode()
            coldStore.installBloomFilterBytes("ar", bloom, bucketCount = 64)
            for (i in 0 until 10) {
                coldStore.putVerifiedBucket("ar", "%02x".format(i), arBucket)
            }
            assertTrue(
                "In-memory bucket reader map must stay capped at <= ${PronunciationStoreInstance.MAX_IN_MEMORY_BUCKET_READERS}, was ${coldStore.inMemoryBucketReaderCount()}",
                coldStore.inMemoryBucketReaderCount() <=
                    PronunciationStoreInstance.MAX_IN_MEMORY_BUCKET_READERS,
            )

            // Attribution scan reads speaker headers via lightweight mmap openVerified
            val attributions = coldStore.collectAudioAttributions()
            assertTrue(attributions.any { it.speakerName == "Marreromarco" })
            assertTrue(attributions.any { it.speakerName == "Zinou2go" })
            Log.i(
                TAG,
                "HW_MMAP_ZERO_COPY PASSED | coldLookup=OK | bucketReaders=${coldStore.inMemoryBucketReaderCount()}/${PronunciationStoreInstance.MAX_IN_MEMORY_BUCKET_READERS} | attributions=${attributions.size}",
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun stage2PrefetchTimeoutAndCancellableOpusDecoderOnPixel6(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vectors = loadVectors()
        val arBucket = validFixtureBytes(vectors, "ar_bucket_single_term")
        val root = File(context.cacheDir, "hw-pron-timeout-${UUID.randomUUID()}")
        val noBackup = File(root, "nobackup")
        val cache = File(root, "cache")
        val bucketCount = 64
        val slowWord1 = "بطيء"
        val slowWord2 = "متوقف"
        val slowPath1 = "/" + VpackBucketKey.bucketPath("ar", slowWord1, bucketCount)
        val slowPath2 = "/" + VpackBucketKey.bucketPath("ar", slowWord2, bucketCount)
        val bloom = VpackBloomFilter.build("ar", listOf(slowWord1, slowWord2), 1024, 5).encode()

        DeviceLoopbackServer(
                routes = mapOf(slowPath1 to (200 to arBucket), slowPath2 to (200 to arBucket)),
                delaysMs = mapOf(slowPath1 to 5_000L, slowPath2 to 5_000L),
            )
            .use { server ->
                try {
                    val cdn = PronunciationCdnClient(server.baseUrl, allowCleartextLoopback = true)
                    val store =
                        PronunciationStoreInstance(
                            noBackupFilesDir = noBackup,
                            cacheDir = cache,
                            cdnClient = cdn,
                            isOfflineOnlyProvider = { false },
                        )
                    store.installBloomFilterBytes("ar", bloom, bucketCount = bucketCount)
                    val bridge =
                        HumanPronunciationBridge(
                            store = store,
                            decoder = OggOpusDecoder,
                            stage2PrefetchTimeoutMs = 450L,
                        )

                    val t0 = SystemClock.elapsedRealtime()
                    bridge.planNextTap(
                        context = context,
                        targetId = "hw-slow-prefetch",
                        pieceTexts = listOf("$slowWord1 $slowWord2"),
                        language = "ar",
                        hasNeuralTts = true,
                    )
                    val elapsedMs = SystemClock.elapsedRealtime() - t0
                    assertTrue(
                        "Stage 2 prefetch must obey bounded timeout (< 2500ms, never 10s hang), took ${elapsedMs}ms",
                        elapsedMs < 2_500L,
                    )

                    // Cancellable Opus decoder immediately honors cancelled coroutine context
                    val arReader = VpackReader.parse(arBucket)
                    val clipBytes = arReader.readClipAudio(arReader.lookup("نعم")!!.clips.first())
                    val cancelledJob = kotlinx.coroutines.Job().apply { cancel() }
                    try {
                        withContext(cancelledJob) {
                            OggOpusDecoder.decodeSliceToPcm24kCancellable(
                                clipBytes,
                                0,
                                clipBytes.size,
                            )
                        }
                        fail("Expected CancellationException for pre-cancelled Opus decode")
                    } catch (_: CancellationException) {
                        // Expected!
                    }
                    Log.i(
                        TAG,
                        "HW_PREFETCH_TIMEOUT_AND_CANCEL PASSED | boundedPrefetchMs=$elapsedMs | cancelDecoder=OK",
                    )
                } finally {
                    root.deleteRecursively()
                }
            }
    }

    @Test
    fun rapidTapMidPlaybackAdvancesDegradingCycleOnPixel6(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vectors = loadVectors()
        val esCore = validFixtureBytes(vectors, "es_core_two_accents")
        val store = NativePronunciationStore.instance(context)
        val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var speech: SpeechPlayback? = null
        try {
            store.installCorePackBytes("es", esCore)
            val player =
                withContext(Dispatchers.Main) {
                    SpeechPlayback(context, "es", mainScope).also {
                        it.prepare(mapOf("es" to "Hola"))
                    }
                }
            speech = player
            withTimeout(30_000L) {
                while (
                    withContext(Dispatchers.Main) {
                        player.state == SpeechState.PREPARING
                    }
                ) {
                    delay(50L)
                }
            }
            val readyState = withContext(Dispatchers.Main) { player.state }
            assertEquals(
                "SpeechPlayback must reach READY on Pixel 6",
                SpeechState.READY,
                readyState,
            )

            val spans = listOf(SpeechSpan("¿Cómo estás?", "es"))
            val msgId = "rapid-tap-hw-${UUID.randomUUID()}"

            // Tap 1: HUMAN_PHRASE_NORMAL ("Human · es-MX")
            withContext(Dispatchers.Main) { player.toggle(msgId, spans) }
            val label1 =
                withTimeout(10_000L) {
                    var label: String? = null
                    while (label == null) {
                        label = withContext(Dispatchers.Main) { player.activePronunciationLabel }
                        if (label == null) delay(20L)
                    }
                    label
                }
            assertEquals("Human · Mexico", label1)
            assertEquals(msgId, withContext(Dispatchers.Main) { player.activeMessage })

            // Tap 2 mid-playback on SAME message: advances to HUMAN_WORDS_NORMAL (does NOT stop!)
            withContext(Dispatchers.Main) { player.toggle(msgId, spans) }
            assertEquals(msgId, withContext(Dispatchers.Main) { player.activeMessage })
            val label2 =
                withTimeout(10_000L) {
                    var label: String? = null
                    while (label == null) {
                        label = withContext(Dispatchers.Main) { player.activePronunciationLabel }
                        if (label == null) delay(20L)
                    }
                    label
                }
            assertEquals("Human · Mexico", label2)

            // Tap 3 mid-playback on SAME message: advances to HUMAN_SLOW ("Human · Slow · es-ES")!
            withContext(Dispatchers.Main) { player.toggle(msgId, spans) }
            assertEquals(msgId, withContext(Dispatchers.Main) { player.activeMessage })
            val label3 =
                withTimeout(10_000L) {
                    var label: String? = null
                    while (label == null) {
                        label = withContext(Dispatchers.Main) { player.activePronunciationLabel }
                        if (label == null) delay(20L)
                    }
                    label
                }
            assertEquals("Human · Slow · Spain", label3)
            Log.i(
                TAG,
                "HW_RAPID_TAP_CYCLE PASSED | tap1=$label1 -> tap2=$label2 -> tap3=$label3",
            )
        } finally {
            withContext(Dispatchers.Main) { speech?.close() }
            mainScope.cancel()
            store.removeCorePack("es")
            NativePronunciationStore.clearTransientCache(context)
        }
    }

    @Test
    fun audioInterruptionAndBecomingNoisyResetPronunciationCadenceOnPixel6(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vectors = loadVectors()
        val esCore = validFixtureBytes(vectors, "es_core_two_accents")
        val store = NativePronunciationStore.instance(context)
        val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var speech: SpeechPlayback? = null
        try {
            store.installCorePackBytes("es", esCore)
            val player =
                withContext(Dispatchers.Main) {
                    SpeechPlayback(context, "es", mainScope).also {
                        it.prepare(mapOf("es" to "Hola"))
                    }
                }
            speech = player
            withTimeout(30_000L) {
                while (withContext(Dispatchers.Main) { player.state == SpeechState.PREPARING }) {
                    delay(50L)
                }
            }
            assertEquals(SpeechState.READY, withContext(Dispatchers.Main) { player.state })

            val spans = listOf(SpeechSpan("¿Cómo estás?", "es"))
            val msgId = "interrupt-hw-${UUID.randomUUID()}"

            suspend fun awaitLabel(): String =
                withTimeout(10_000L) {
                    var label: String? = null
                    while (label == null) {
                        label = withContext(Dispatchers.Main) { player.activePronunciationLabel }
                        if (label == null) delay(20L)
                    }
                    label
                }

            // Tap 1 (HUMAN_PHRASE_NORMAL) -> Tap 2 (HUMAN_WORDS_NORMAL)
            withContext(Dispatchers.Main) { player.toggle(msgId, spans) }
            assertEquals("Human · Mexico", awaitLabel())
            withContext(Dispatchers.Main) { player.toggle(msgId, spans) }
            assertEquals("Human · Mexico", awaitLabel())

            // Simulate Bluetooth / headphone disconnect (ACTION_AUDIO_BECOMING_NOISY) mid-playback
            val beforeInt = withContext(Dispatchers.Main) { player.interruption }
            withContext(Dispatchers.Main) { player.handleAudioBecomingNoisy() }
            assertEquals(beforeInt + 1L, withContext(Dispatchers.Main) { player.interruption })
            assertNull(withContext(Dispatchers.Main) { player.activeMessage })
            assertEquals(SpeechState.READY, withContext(Dispatchers.Main) { player.state })

            // Next tap MUST reset to step 1 ("Human · es-MX", 1.0x), NOT jump to step 3 ("Human ·
            // Slow · es-ES")!
            withContext(Dispatchers.Main) { player.toggle(msgId, spans) }
            val afterNoisyLabel = awaitLabel()
            assertEquals("Human · Mexico", afterNoisyLabel)
            assertEquals(1.0f, withContext(Dispatchers.Main) { player.currentRate })

            // Also verify cold-start orphan .partial/.tmp-* sweep on real Pixel 6 filesystem
            val sweepRoot = File(context.cacheDir, "hw-pron-sweep-${UUID.randomUUID()}")
            try {
                val noBackup = File(sweepRoot, "nobackup")
                val cache = File(sweepRoot, "cache")
                val orphanPartial =
                    File(
                        noBackup,
                        "${PronunciationStoreInstance.CORE_DIR_NAME}/es-core-v1.vpack.partial",
                    )
                val orphanTmp =
                    File(
                        cache,
                        "${PronunciationStoreInstance.BUCKETS_DIR_NAME}/ar/00.vpack.tmp-abc",
                    )
                orphanPartial.parentFile!!.mkdirs()
                orphanTmp.parentFile!!.mkdirs()
                orphanPartial.writeBytes(byteArrayOf(1, 2, 3))
                orphanTmp.writeBytes(byteArrayOf(4, 5, 6))
                PronunciationStoreInstance(noBackupFilesDir = noBackup, cacheDir = cache)
                assertFalse(orphanPartial.exists())
                assertFalse(orphanTmp.exists())
            } finally {
                sweepRoot.deleteRecursively()
            }
            Log.i(TAG, "HW_AUDIO_INTERRUPTION_AND_SWEEP PASSED | afterNoisy=$afterNoisyLabel")
        } finally {
            withContext(Dispatchers.Main) { speech?.close() }
            mainScope.cancel()
            store.removeCorePack("es")
            NativePronunciationStore.clearTransientCache(context)
        }
    }

    @Test
    fun shallowPronunciationExactPedagogyCjkElisionPerWordTapAndTtsFreeOnPixel6(): Unit =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val vectors = loadVectors()
            val esCanonicalCore = validFixtureBytes(vectors, "es_core_two_accents")
            val canonicalReader = VpackReader.parse(esCanonicalCore)
            val realOpusClip =
                canonicalReader.readClipAudio(canonicalReader.lookup("cafetería")!!.clips.first())
            val root = File(context.cacheDir, "hw-pron-shallow-${UUID.randomUUID()}")
            val noBackup = File(root, "nobackup")
            val cache = File(root, "cache")
            val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            var ttsFreeSpeech: SpeechPlayback? = null
            val sharedStore = NativePronunciationStore.instance(context)

            try {
                // 1. P0-2 Strict Exact-Before-Fallback Pedagogy (Stage 1 never shadows Stage 2)
                val bucketCount = 64
                val esCoreWrongWords =
                    PronunciationHardwareTestFixtures.buildVpack(
                        language = "es",
                        packKind = VpackPackKind.CORE,
                        terms = listOf("ano", "hablo"),
                        audioBytes = realOpusClip,
                        accent = "es-MX",
                        speakerName = "WrongCoreSpeaker",
                    )
                val esExactAnoBucket =
                    PronunciationHardwareTestFixtures.buildVpack(
                        language = "es",
                        packKind = VpackPackKind.BUCKET,
                        terms = listOf("año"),
                        audioBytes = realOpusClip,
                        accent = "es-MX",
                        speakerName = "ExactYearSpeaker",
                    )
                val swCore =
                    PronunciationHardwareTestFixtures.buildVpack(
                        language = "sw",
                        packKind = VpackPackKind.CORE,
                        terms = listOf("kula"),
                        audioBytes = realOpusClip,
                        accent = "sw-KE",
                    )
                val arCore =
                    PronunciationHardwareTestFixtures.buildVpack(
                        language = "ar",
                        packKind = VpackPackKind.CORE,
                        terms = listOf("كتاب"),
                        audioBytes = realOpusClip,
                        accent = "ar-SA",
                    )
                val esAnoBucketPath = "/" + VpackBucketKey.bucketPath("es", "año", bucketCount)
                val esAnoBloom = VpackBloomFilter.build("es", listOf("año"), 1024, 5).encode()

                DeviceLoopbackServer(mapOf(esAnoBucketPath to (200 to esExactAnoBucket))).use {
                    server ->
                    val cdn = PronunciationCdnClient(server.baseUrl, allowCleartextLoopback = true)
                    val store =
                        PronunciationStoreInstance(
                            noBackupFilesDir = noBackup,
                            cacheDir = cache,
                            cdnClient = cdn,
                            isOfflineOnlyProvider = { false },
                        )
                    store.installCorePackBytes("es", esCoreWrongWords)
                    store.installCorePackBytes("sw", swCore)
                    store.installCorePackBytes("ar", arCore)

                    // Must NEVER play wrong degraded words offline
                    assertNull("año must NEVER play ano", store.lookupOffline("es", "año"))
                    assertNull("habló must NEVER play hablo", store.lookupOffline("es", "habló"))
                    assertNull(
                        "ninakula must NEVER play kula",
                        store.lookupOffline("sw", "ninakula"),
                    )
                    assertNull("الكتاب must NEVER play كتاب", store.lookupOffline("ar", "الكتاب"))

                    // Stage 2 exact "año" resolves & decodes on real Pixel 6 MediaCodec
                    store.installBloomFilterBytes("es", esAnoBloom, bucketCount = bucketCount)
                    val exactStage2 = store.lookupTerm("es", "año", allowNetwork = true)
                    assertNotNull(
                        "Stage 2 exact 'año' must not be shadowed by Stage 1 'ano'",
                        exactStage2,
                    )
                    assertEquals("año", exactStage2!!.term.canonicalKey)
                    assertEquals("ExactYearSpeaker", exactStage2.clips.single().speaker.name)
                    val exactPcm =
                        OggOpusDecoder.decodeToPcm24k(exactStage2.clips.single().audioBytes)
                    val (exactDbfs, exactPeak) = measureRmsDbfsAndPeak(exactPcm)
                    assertTrue(
                        "Decoded Stage 2 'año' PCM must be non-silent",
                        exactPeak > 500 && exactDbfs > -55.0,
                    )

                    // 2. P1-2 Real Android ICU BreakIterator CJK (ja, zh) & Thai (th) + French
                    // elisions/hyphens
                    val jaSpans = PronunciationWordTokenizer.tokenize("今日はいい天気です", "ja")
                    val zhSpans = PronunciationWordTokenizer.tokenize("今天天气很好", "zh")
                    val thSpans = PronunciationWordTokenizer.tokenize("สวัสดีครับผม", "th")
                    assertTrue(
                        "Expected ICU Japanese segmentation (>= 3 tokens), got $jaSpans",
                        jaSpans.size >= 3,
                    )
                    assertEquals("今日はいい天気です", jaSpans.joinToString("") { it.token })
                    assertTrue(
                        "Expected ICU Chinese segmentation (>= 2 tokens), got $zhSpans",
                        zhSpans.size >= 2,
                    )
                    assertEquals("今天天气很好", zhSpans.joinToString("") { it.token })
                    assertTrue(
                        "Expected ICU Thai segmentation (>= 2 tokens), got $thSpans",
                        thSpans.size >= 2,
                    )
                    assertEquals("สวัสดีครับผม", thSpans.joinToString("") { it.token })

                    store.installCorePackBytes(
                        "ja",
                        PronunciationHardwareTestFixtures.buildVpack(
                            "ja",
                            VpackPackKind.CORE,
                            jaSpans.map { it.canonicalKey },
                            realOpusClip,
                            accent = "ja-JP",
                        ),
                    )
                    store.installCorePackBytes(
                        "zh",
                        PronunciationHardwareTestFixtures.buildVpack(
                            "zh",
                            VpackPackKind.CORE,
                            zhSpans.map { it.canonicalKey },
                            realOpusClip,
                            accent = "zh-CN",
                        ),
                    )
                    store.installCorePackBytes(
                        "th",
                        PronunciationHardwareTestFixtures.buildVpack(
                            "th",
                            VpackPackKind.CORE,
                            thSpans.map { it.canonicalKey },
                            realOpusClip,
                            accent = "th-TH",
                        ),
                    )
                    store.installCorePackBytes(
                        "fr",
                        PronunciationHardwareTestFixtures.buildVpack(
                            "fr",
                            VpackPackKind.CORE,
                            listOf("le", "eau", "de", "accord", "rendez", "vous"),
                            realOpusClip,
                            accent = "fr-FR",
                        ),
                    )

                    val stitcher = HumanSpeechStitcher(store = store, decoder = OggOpusDecoder)
                    for ((lang, text, expectedCount) in
                        listOf(
                            Triple("ja", "今日はいい天気です", jaSpans.size),
                            Triple("zh", "今天天气很好", zhSpans.size),
                            Triple("th", "สวัสดีครับผม", thSpans.size),
                            Triple("fr", "l'eau d'accord rendez-vous", 3),
                        )) {
                        val plan = stitcher.planUtterance(text, lang, hasNeuralTts = false)
                        assertEquals(
                            "All words must resolve for $lang ($text)",
                            expectedCount,
                            plan.capabilities.matchedHumanWordCount,
                        )
                        val dec =
                            PronunciationPlaybackCyclePolicy.availableDecisions(plan.capabilities)
                                .first { it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL }
                        val stitched = stitcher.synthesize(plan, dec)
                        assertNotNull("Real Opus stitching must succeed for $lang", stitched)
                        assertEquals(expectedCount, stitched!!.humanWordCount)
                        assertEquals(0, stitched.neuralFallbackCount)
                        assertTrue(
                            "Stitched $lang duration must be > 100ms",
                            stitched.wave.durationMs > 100.0,
                        )
                    }
                }

                // 3. P1-7 Real Android FullMessageTextView multi-word Shallow per-word tap hit-test
                val displayed = "I want pan and agua"
                val panStart = displayed.indexOf("pan")
                val aguaStart = displayed.indexOf("agua")
                val wantStart = displayed.indexOf("want")
                val shallowFace =
                    FullMessageTranslation(
                        original = "I want bread and water",
                        practiceText = displayed,
                        meaningText = "I want bread and water",
                        inputLanguage = "en",
                        practiceLanguage = "es",
                        meaningLanguage = "en",
                        mode = ImmersionMode.NEW_WORD,
                        words =
                            listOf(
                                WordReplacement(
                                    start = panStart,
                                    length = 3,
                                    source = "bread",
                                    target = "pan",
                                ),
                                WordReplacement(
                                    start = aguaStart,
                                    length = 4,
                                    source = "water",
                                    target = "agua",
                                ),
                            ),
                    )
                val hitResults =
                    withContext(Dispatchers.Main) {
                        val view = FullMessageTextView(context)
                        view.bind(
                            displayed = displayed,
                            original = shallowFace.original,
                            variants = listOf(displayed, shallowFace.original),
                            color = Color.BLACK,
                            highlights =
                                listOf(
                                    panStart until (panStart + 3),
                                    aguaStart until (aguaStart + 4),
                                ),
                            highlightColor = Color.YELLOW,
                        )
                        val widthSpec =
                            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY)
                        val heightSpec =
                            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.AT_MOST)
                        view.measure(widthSpec, heightSpec)
                        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                        val textLayout = view.layout
                        assertNotNull(
                            "FullMessageTextView must produce real Android Layout",
                            textLayout,
                        )

                        fun centerOf(start: Int, end: Int): Pair<Float, Float> {
                            val path = Path()
                            val rect = RectF()
                            textLayout.getSelectionPath(start, end, path)
                            path.computeBounds(rect, true)
                            return rect.centerX() to rect.centerY()
                        }

                        val (panX, panY) = centerOf(panStart, panStart + 3)
                        val (aguaX, aguaY) = centerOf(aguaStart, aguaStart + 4)
                        val (wantX, wantY) = centerOf(wantStart, wantStart + 4)
                        Triple(
                            view.highlightedWordIndexAtWindow(panX, panY),
                            view.highlightedWordIndexAtWindow(aguaX, aguaY),
                            view.highlightedWordIndexAtWindow(wantX, wantY),
                        )
                    }
                assertEquals("Tapping 'pan' must hit highlighted word index 0", 0, hitResults.first)
                assertEquals(
                    "Tapping 'agua' must hit highlighted word index 1",
                    1,
                    hitResults.second,
                )
                assertEquals("Tapping non-highlighted 'want' must return -1", -1, hitResults.third)

                val aguaOnlyPieces = MessageSpeech.pieces(shallowFace, focusedWordIndex = 1)
                assertEquals(1, aguaOnlyPieces.size)
                assertEquals("agua", aguaOnlyPieces.single().text)
                assertEquals(aguaStart, aguaOnlyPieces.single().start)
                val bothPieces = MessageSpeech.pieces(shallowFace, focusedWordIndex = null)
                assertEquals(listOf("pan", "agua"), bothPieces.map { it.text })

                // 4. P1-3 TTS-independent installed Human Pack (real ULocale + real SpeechPlayback)
                val optsNoHuman = PracticeOptions(emptySet(), emptySet(), false, emptySet())
                assertTrue(optsNoHuman.missingVoice("es"))
                assertFalse(optsNoHuman.targets("en", null).any { it.code == "es" })
                val optsWithHuman = PracticeOptions(emptySet(), emptySet(), false, setOf("es"))
                assertFalse(optsWithHuman.missingVoice("es"))
                assertTrue(optsWithHuman.targets("en", null).any { it.code == "es" })

                sharedStore.installCorePackBytes("es", esCanonicalCore)
                val player =
                    withContext(Dispatchers.Main) {
                        SpeechPlayback(context, "es", mainScope).also {
                            it.forceOfflineVoiceUnavailableForTest = true
                            it.prepare(mapOf("es" to "Hola"))
                        }
                    }
                ttsFreeSpeech = player
                withTimeout(15_000L) {
                    while (
                        withContext(Dispatchers.Main) { player.state == SpeechState.PREPARING }
                    ) {
                        delay(30L)
                    }
                }
                assertEquals(
                    "SpeechPlayback must reach READY with installed Human Pack even when TTS is unavailable",
                    SpeechState.READY,
                    withContext(Dispatchers.Main) { player.state },
                )
                val ttsFreeMsg = "tts-free-hw-${UUID.randomUUID()}"
                withContext(Dispatchers.Main) {
                    player.toggle(ttsFreeMsg, listOf(SpeechSpan("¿Cómo estás?", "es")))
                }
                val ttsFreeLabel =
                    withTimeout(10_000L) {
                        var label: String? = null
                        while (label == null) {
                            label =
                                withContext(Dispatchers.Main) { player.activePronunciationLabel }
                            if (label == null) delay(20L)
                        }
                        label
                    }
                assertEquals("Human · Mexico", ttsFreeLabel)
                withTimeout(10_000L) {
                    while (withContext(Dispatchers.Main) { player.activeMessage != null }) {
                        delay(30L)
                    }
                }
                assertNull(
                    "TTS-free human playback must finish without error",
                    withContext(Dispatchers.Main) { player.error },
                )
                Log.i(
                    TAG,
                    "HW_SHALLOW_FIXES PASSED | exact=OK | icu(ja/zh/th)+fr=OK | perWordTap=$hitResults | ttsFree=$ttsFreeLabel",
                )
            } finally {
                withContext(Dispatchers.Main) { ttsFreeSpeech?.close() }
                mainScope.cancel()
                sharedStore.deleteCorePack("es")
                NativePronunciationStore.clearForAccountDeletion(context)
                root.deleteRecursively()
            }
        }

    @Test
    fun deepPronunciationZeroDeletionCoverageStage2UpgradeLazyBloomAndMidPlaybackCycleOnPixel6():
        Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vectors = loadVectors()
        val esCanonicalCore = validFixtureBytes(vectors, "es_core_two_accents")
        val canonicalReader = VpackReader.parse(esCanonicalCore)
        val realOpusClip =
            canonicalReader.readClipAudio(canonicalReader.lookup("cafetería")!!.clips.first())
        val root = File(context.cacheDir, "hw-pron-deep-${UUID.randomUUID()}")
        val noBackup = File(root, "nobackup")
        val cache = File(root, "cache")
        val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var speech: SpeechPlayback? = null
        var autoplay: ConversationAutoplay? = null
        var translation: ConversationTranslation? = null
        val sharedStore = NativePronunciationStore.instance(context)

        try {
            // 1. P0-3 Zero silent word deletion + 65%/100% coverage + zero truncation + Shallow
            // Browser
            val bucketCount = 64
            val esCoreTwoWords =
                PronunciationHardwareTestFixtures.buildVpack(
                    language = "es",
                    packKind = VpackPackKind.CORE,
                    terms = listOf("hola", "mundo"),
                    audioBytes = realOpusClip,
                    accent = "es-MX",
                    speakerName = "CoreSpeaker",
                )
            val esStage2CafeBucket =
                PronunciationHardwareTestFixtures.buildVpack(
                    language = "es",
                    packKind = VpackPackKind.BUCKET,
                    terms = listOf("café"),
                    audioBytes = realOpusClip,
                    accent = "es-MX",
                    speakerName = "Stage2Speaker",
                )
            val esBloom = VpackBloomFilter.build("es", listOf("café"), 1024, 5).encode()
            val catalogBytes =
                PronunciationHardwareTestFixtures.buildCatalogJson(
                    language = "es",
                    coreBytes = esCoreTwoWords,
                    bloomBytes = esBloom,
                    numBuckets = bucketCount,
                )
            val cafeBucketPath = "/" + VpackBucketKey.bucketPath("es", "café", bucketCount)

            DeviceLoopbackServer(
                    mapOf(
                        "/v1/catalog-v1.json" to (200 to catalogBytes),
                        "/v1/es/bloom-v1.bin" to (200 to esBloom),
                        cafeBucketPath to (200 to esStage2CafeBucket),
                    )
                )
                .use { server ->
                    val cdn = PronunciationCdnClient(server.baseUrl, allowCleartextLoopback = true)
                    val store =
                        PronunciationStoreInstance(
                            noBackupFilesDir = noBackup,
                            cacheDir = cache,
                            cdnClient = cdn,
                            isOfflineOnlyProvider = { false },
                        )
                    store.installCorePackBytes("es", esCoreTwoWords)
                    store.installBloomFilterBytes("es", esBloom, bucketCount = bucketCount)

                    // P0-3: Zero silent word deletion on real Pixel 6 MediaCodec
                    val stitcher = HumanSpeechStitcher(store = store, decoder = OggOpusDecoder)
                    val missingPlan =
                        stitcher.planUtterance("hola mundo raro", "es", hasNeuralTts = true)
                    val wordsDecision =
                        PronunciationPlaybackCyclePolicy.availableDecisions(
                                missingPlan.capabilities
                            )
                            .first { it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL }
                    assertNull(
                        "Stitcher MUST abort cleanly instead of dropping missing word 'raro'",
                        stitcher.synthesize(missingPlan, wordsDecision) { _, _ -> null },
                    )
                    // Tight cap MUST abort instead of truncating mid-sentence (2 words + 12ms lead
                    // + 160ms tail + 65ms gap ~= 384ms < 480ms; 4 words ~= 661ms > 480ms).
                    val tinyCapStitcher =
                        HumanSpeechStitcher(
                            store = store,
                            decoder = OggOpusDecoder,
                            maxUtteranceSamples = HumanSpeechStitcher.msToSamples(480),
                        )
                    val twoWordPlan =
                        tinyCapStitcher.planUtterance("hola mundo", "es", hasNeuralTts = true)
                    val twoWordDec =
                        PronunciationPlaybackCyclePolicy.availableDecisions(
                                twoWordPlan.capabilities
                            )
                            .first { it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL }
                    assertNotNull(
                        "2-word utterance under 480ms cap must stitch cleanly",
                        tinyCapStitcher.synthesize(twoWordPlan, twoWordDec),
                    )
                    val fourWordPlan =
                        tinyCapStitcher.planUtterance(
                            "hola mundo hola mundo",
                            "es",
                            hasNeuralTts = true,
                        )
                    val fourWordDec =
                        PronunciationPlaybackCyclePolicy.availableDecisions(
                                fourWordPlan.capabilities
                            )
                            .first { it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL }
                    assertNull(
                        "Stitcher MUST abort when exceeding maxUtteranceSamples instead of truncating",
                        tinyCapStitcher.synthesize(fourWordPlan, fourWordDec),
                    )

                    // P0-3: 100% (<=2 words) and >=65% (>=3 words) coverage policy
                    val bridge = HumanPronunciationBridge(store = store, decoder = OggOpusDecoder)
                    val twoWordHalf =
                        bridge.planNextTap(context, "cov-2w", listOf("hola raro"), "es")!!
                    assertEquals(
                        PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                        twoWordHalf.decision.cycleDecision.mode,
                    )
                    val fourWordHalf =
                        bridge.planNextTap(context, "cov-4w", listOf("hola mundo raro uno"), "es")!!
                    assertEquals(
                        PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                        fourWordHalf.decision.cycleDecision.mode,
                    )

                    // Partial-match Stage 2 parallel upgrade: 2 Stage 1 + 1 Stage 2 -> 3/3 100%
                    // human!
                    val upgradedTap =
                        bridge.planNextTap(context, "upgrade-3w", listOf("hola mundo café"), "es")!!
                    assertEquals(
                        PronunciationPlaybackMode.HUMAN_WORDS_NORMAL,
                        upgradedTap.decision.cycleDecision.mode,
                    )
                    val upgradedAudio =
                        bridge.synthesizePiece(
                            upgradedTap.piecePlans.single(),
                            upgradedTap.decision,
                        )
                    assertNotNull("Stage 2 upgraded 3-word stitch must succeed", upgradedAudio)
                    assertEquals(3, upgradedAudio!!.humanWordCount)
                    assertEquals(0, upgradedAudio.neuralFallbackCount)

                    // P0-5: Delete Bloom on disk while Core Pack stays installed -> lazy
                    // re-hydration!
                    assertTrue(store.bloomFile("es").delete())
                    store.clearTransientCache(clearInstalledBloom = false)
                    assertFalse(store.bloomFile("es").exists())
                    val rehydrated = store.lookupTerm("es", "café", allowNetwork = true)
                    assertNotNull("Lazy Bloom re-hydration must restore Stage 2 lookup", rehydrated)
                    assertTrue(
                        "bloom-v1.bin must be restored on disk after lazy re-hydration",
                        store.bloomFile("es").exists(),
                    )
                    assertEquals("Stage2Speaker", rehydrated!!.clips.single().speaker.name)

                    // P1-5: deleteCorePack wipes Stage 1, Stage 2 buckets/es/, Bloom, and meta!
                    store.deleteCorePack("es")
                    assertFalse(store.isCorePackInstalled("es"))
                    assertFalse(store.bloomFile("es").exists())
                    assertFalse(
                        File(cache, "${PronunciationStoreInstance.BUCKETS_DIR_NAME}/es").exists()
                    )
                }

            // P0-3: Shallow Browser extraction speaks ONLY translated target spans
            val shallowSeg =
                BrowserTranslatedSegment(
                    id = "s1",
                    originalText = "Morning coffee tastes great.",
                    immersedText = "Morning café tastes great.",
                    highlights = listOf(BrowserHighlightSpan(8, 12)),
                )
            val shallowSpeech =
                ImmersionBrowserSpeechExtractor.extractShallowTargetSpans(
                    visibleDomText = "Morning café tastes great.",
                    translatedSegments = listOf(shallowSeg),
                )
            assertEquals("café", shallowSpeech)

            // 2. P1-1 Mid-playback ConversationAutoplay cycle advance + P1-6 hold/fade & slow
            // fallback
            sharedStore.installCorePackBytes("es", esCanonicalCore)
            val player =
                withContext(Dispatchers.Main) {
                    SpeechPlayback(context, "es", mainScope).also {
                        it.modeLabelHoldAfterPlaybackMs = 600L
                        it.prepare(mapOf("es" to "Hola"))
                    }
                }
            speech = player
            withTimeout(30_000L) {
                while (withContext(Dispatchers.Main) { player.state == SpeechState.PREPARING }) {
                    delay(40L)
                }
            }
            assertEquals(SpeechState.READY, withContext(Dispatchers.Main) { player.state })

            val convTranslation =
                ConversationTranslation(
                    context = context,
                    source = "en",
                    target = "es",
                    translator =
                        object : LanguageTranslation {
                            override suspend fun prepare(
                                source: String,
                                target: String,
                                cellularAllowed: Boolean,
                            ) = Unit

                            override suspend fun translate(
                                text: String,
                                source: String,
                                target: String,
                            ): String = "¿Cómo estás?"

                            override fun close() = Unit
                        },
                    language =
                        object : MessageTranslationLanguage {
                            override suspend fun identify(text: String): String = "en"

                            override fun close() = Unit
                        },
                    reading = { _, _ -> FullMessageReading.notNeeded() },
                    mode = ImmersionMode.FULL_MESSAGES,
                )
            translation = convTranslation
            val controller =
                withContext(Dispatchers.Main) {
                    ConversationAutoplay(convTranslation, player, mainScope) {}
                }
            autoplay = controller

            val deepFace =
                FullMessageTranslation(
                    original = "How are you?",
                    practiceText = "¿Cómo estás?",
                    meaningText = "How are you?",
                    inputLanguage = "en",
                    practiceLanguage = "es",
                    meaningLanguage = "en",
                    mode = ImmersionMode.FULL_MESSAGES,
                )
            val msgId = "hw-deep-cycle-${UUID.randomUUID()}"

            suspend fun awaitLabel(): String =
                withTimeout(10_000L) {
                    var label: String? = null
                    while (label == null) {
                        label = withContext(Dispatchers.Main) { player.activePronunciationLabel }
                        if (label == null) delay(20L)
                    }
                    label
                }

            // Tap 1: HUMAN_PHRASE_NORMAL
            withContext(Dispatchers.Main) { controller.manual(msgId, deepFace.original, deepFace) }
            val label1 = awaitLabel()
            assertEquals("Human · Mexico", label1)
            assertEquals(msgId, withContext(Dispatchers.Main) { player.activeMessage })

            // Tap 2 MID-PLAYBACK on SAME bubble via ConversationAutoplay.manual -> advances (NO
            // stop!)
            withContext(Dispatchers.Main) { controller.manual(msgId, deepFace.original, deepFace) }
            assertEquals(msgId, withContext(Dispatchers.Main) { player.activeMessage })
            val label2 = awaitLabel()
            assertEquals("Human · Mexico", label2)

            // Tap 3 MID-PLAYBACK -> advances straight to HUMAN_SLOW (0.78x on real Pixel 6
            // AudioTrack!)
            withContext(Dispatchers.Main) { controller.manual(msgId, deepFace.original, deepFace) }
            assertEquals(msgId, withContext(Dispatchers.Main) { player.activeMessage })
            val label3 = awaitLabel()
            assertEquals("Human · Slow · Spain", label3)
            assertEquals(0.78f, withContext(Dispatchers.Main) { player.currentRate }, 0.001f)

            // Wait for Tap 3 playback to finish -> P1-6 mode pill MUST stay held briefly, then
            // clear!
            withTimeout(10_000L) {
                while (withContext(Dispatchers.Main) { player.activeMessage != null }) {
                    delay(20L)
                }
            }
            assertEquals(
                "Mode pill label must stay visible during post-playback hold window",
                "Human · Slow · Spain",
                withContext(Dispatchers.Main) { player.activePronunciationLabel },
            )
            assertEquals(
                msgId,
                withContext(Dispatchers.Main) { player.activePronunciationMessageId },
            )
            withTimeout(3_000L) {
                while (
                    withContext(Dispatchers.Main) {
                        player.activePronunciationLabel != null ||
                            player.activePronunciationMessageId != null
                    }
                ) {
                    delay(30L)
                }
            }

            // P1-6: AudioTrack 0.78x PlaybackParams failure MUST fall back cleanly:
            // to "Neural · Slow" when offline TTS is available, or honest 1.0x human otherwise.
            val slowFailMsg = "hw-slow-fallback-${UUID.randomUUID()}"
            val expectedEsFallback =
                if (withContext(Dispatchers.Main) { player.hasNeuralTts }) "Neural · Slow"
                else "Human · Spain"
            withContext(Dispatchers.Main) {
                player.playbackParamsApplierForTest = { _, params ->
                    if (params.speed < 0.99f) {
                        throw IllegalArgumentException("Simulated OEM unsupported 0.78x speed")
                    }
                }
                controller.manual(slowFailMsg, deepFace.original, deepFace)
            }
            assertEquals("Human · Mexico", awaitLabel())
            withContext(Dispatchers.Main) {
                controller.manual(slowFailMsg, deepFace.original, deepFace)
            }
            assertEquals("Human · Mexico", awaitLabel())
            withContext(Dispatchers.Main) {
                controller.manual(slowFailMsg, deepFace.original, deepFace)
            }
            val esFallbackLabel =
                withTimeout(15_000L) {
                    var current: String? = null
                    while (current != expectedEsFallback) {
                        current = withContext(Dispatchers.Main) { player.activePronunciationLabel }
                        if (current != expectedEsFallback) delay(25L)
                    }
                    current
                }
            assertEquals(expectedEsFallback, esFallbackLabel)

            // Unconditionally verify the "Neural · Slow" fallback path using a language with a
            // real offline system TTS voice on the device ("en").
            val enCorePack =
                PronunciationHardwareTestFixtures.buildVpack(
                    language = "en",
                    packKind = VpackPackKind.CORE,
                    terms = listOf("hello"),
                    audioBytes = realOpusClip,
                    accent = "en-US",
                    speakerName = "EnCoreSpeaker",
                )
            sharedStore.installCorePackBytes("en", enCorePack)
            val enPlayer =
                withContext(Dispatchers.Main) {
                    SpeechPlayback(context, "en", mainScope).also {
                        it.prepare(mapOf("en" to "Hello"))
                    }
                }
            val fallbackLabel: String
            try {
                withTimeout(30_000L) {
                    while (
                        withContext(Dispatchers.Main) { enPlayer.state == SpeechState.PREPARING }
                    ) {
                        delay(40L)
                    }
                }
                assertTrue(
                    "Expected real offline English TTS voice on device",
                    withContext(Dispatchers.Main) { enPlayer.hasNeuralTts },
                )
                val enSlowFailMsg = "hw-en-slow-fallback-${UUID.randomUUID()}"
                withContext(Dispatchers.Main) {
                    enPlayer.playbackParamsApplierForTest = { _, params ->
                        if (params.speed < 0.99f) {
                            throw IllegalArgumentException("Simulated OEM unsupported 0.78x speed")
                        }
                    }
                    enPlayer.toggle(enSlowFailMsg, listOf(SpeechSpan("Hello", "en")))
                }
                val enLabel1 =
                    withTimeout(10_000L) {
                        var current: String? = null
                        while (current == null) {
                            current =
                                withContext(Dispatchers.Main) { enPlayer.activePronunciationLabel }
                            if (current == null) delay(20L)
                        }
                        current
                    }
                assertEquals("Human · US", enLabel1)
                withTimeout(10_000L) {
                    while (withContext(Dispatchers.Main) { enPlayer.activeMessage != null }) {
                        delay(20L)
                    }
                }
                withContext(Dispatchers.Main) {
                    enPlayer.toggle(enSlowFailMsg, listOf(SpeechSpan("Hello", "en")))
                }
                fallbackLabel =
                    withTimeout(15_000L) {
                        var current: String? = null
                        while (current != "Neural · Slow") {
                            current =
                                withContext(Dispatchers.Main) { enPlayer.activePronunciationLabel }
                            if (current != "Neural · Slow") delay(25L)
                        }
                        current
                    }
                assertEquals("Neural · Slow", fallbackLabel)
            } finally {
                withContext(Dispatchers.Main) { enPlayer.close() }
                sharedStore.deleteCorePack("en")
            }
            Log.i(
                TAG,
                "HW_DEEP_FIXES PASSED | zeroDel=OK | stage2Upgrade=3/3 | lazyBloom=OK | midTapCycle=$label1->$label2->$label3 | esFallback=$esFallbackLabel | slowFallback=$fallbackLabel",
            )
        } finally {
            withContext(Dispatchers.Main) {
                autoplay?.close()
                speech?.close()
            }
            translation?.close()
            mainScope.cancel()
            sharedStore.deleteCorePack("es")
            NativePronunciationStore.clearForAccountDeletion(context)
            root.deleteRecursively()
        }
    }

    companion object {
        private const val TAG = "VipiPronunciationHw"
    }
}
