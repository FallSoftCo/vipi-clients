package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.immersion.BrowserHighlightSpan
import co.fallsoft.vipi.immersion.BrowserImmersionMode
import co.fallsoft.vipi.immersion.BrowserTranslatedSegment
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.HumanPronunciationBridge
import co.fallsoft.vipi.immersion.HumanSpeechStitcher
import co.fallsoft.vipi.immersion.ImmersionBrowserSpeechExtractor
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.OggOpusDecoder
import co.fallsoft.vipi.immersion.OpusAudioDecoder
import co.fallsoft.vipi.immersion.PracticeOptions
import co.fallsoft.vipi.immersion.PronunciationCdnClient
import co.fallsoft.vipi.immersion.PronunciationDownloadCoordinator
import co.fallsoft.vipi.immersion.PronunciationPackState
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.immersion.PronunciationWordTokenizer
import co.fallsoft.vipi.immersion.ReaderParagraph
import co.fallsoft.vipi.immersion.ReaderParagraphKind
import co.fallsoft.vipi.immersion.ReaderParagraphStatus
import co.fallsoft.vipi.immersion.ShallowWordHitTester
import co.fallsoft.vipi.immersion.TranslatedReaderParagraph
import co.fallsoft.vipi.immersion.WordReplacement
import co.fallsoft.vipi.speech.MessageSpeech
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Targeted regression suite covering every Android P0 and P1 fix from the Shallow & Deep Language
 * Pack Audit using real CRC32C-verified `.vpack` binaries and real loopback HTTP CDN servers.
 */
class PronunciationShallowDeepFixesUnitTest {

    private class LoopbackCdn(
        private val routes: Map<String, Pair<Int, ByteArray>>,
        private val delayByPathMs: Map<String, Long> = emptyMap(),
    ) : AutoCloseable {
        private val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val requestPaths = CopyOnWriteArrayList<String>()
        val baseUrl: String
            get() = "http://127.0.0.1:${server.localPort}"

        private val worker =
            thread(start = true, isDaemon = true, name = "pron-fixes-loopback") {
                while (running.get()) {
                    val sock = runCatching { server.accept() }.getOrNull() ?: break
                    thread(start = true, isDaemon = true, name = "pron-fixes-conn") {
                        runCatching {
                            sock.use { s ->
                                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                                val reqLine = reader.readLine() ?: return@use
                                val path = reqLine.split(' ').getOrNull(1).orEmpty()
                                while (true) {
                                    val line = reader.readLine() ?: break
                                    if (line.isEmpty()) break
                                }
                                requestPaths.add(path)
                                val delayMs = delayByPathMs[path] ?: 0L
                                if (delayMs > 0L) Thread.sleep(delayMs)
                                val (code, body) = routes[path] ?: (404 to ByteArray(0))
                                val status = if (code == 200) "OK" else "Error"
                                val out = s.getOutputStream()
                                out.write(
                                    ("HTTP/1.1 $code $status\r\n" +
                                            "Content-Length: ${body.size}\r\n" +
                                            "Connection: close\r\n\r\n")
                                        .toByteArray(Charsets.US_ASCII)
                                )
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

    private class SyntheticToneDecoder(private val durationMs: Int = 220) : OpusAudioDecoder {
        val decodeCount = AtomicInteger(0)

        override fun decodeToPcm24k(oggOpusBytes: ByteArray): ShortArray {
            OggOpusDecoder.validateCompressedInput(oggOpusBytes, 0, oggOpusBytes.size)
            decodeCount.incrementAndGet()
            val count = HumanSpeechStitcher.msToSamples(durationMs)
            return ShortArray(count) { i ->
                val phase = 2.0 * PI * 280.0 * i.toDouble() / HumanSpeechStitcher.SAMPLE_RATE
                (sin(phase) * 12_000.0).roundToInt().toShort()
            }
        }
    }

    private fun sampleOggBytes(): ByteArray {
        val candidates =
            listOf(
                File("../../qa/protocol/pronunciation-vectors-v1.json"),
                File("../qa/protocol/pronunciation-vectors-v1.json"),
                File("qa/protocol/pronunciation-vectors-v1.json"),
            )
        val file = candidates.first { it.isFile }
        val vectors = JSONObject(file.readText(Charsets.UTF_8))
        val arr = vectors.getJSONArray("vpack_valid_fixtures")
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.getString("name") == "es_core_two_accents") {
                val hex = obj.getString("vpack_hex")
                val bytes =
                    ByteArray(hex.length / 2) { idx ->
                        hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
                    }
                val reader = VpackReader.parse(bytes)
                return reader.readClipAudio(reader.lookup("cafetería")!!.clips.first())
            }
        }
        error("Fixture missing")
    }

    /** Builds a 100% genuine CRC32C-verified `VPK1` `.vpack` binary from canonical terms. */
    private fun buildVpack(
        language: String,
        packKind: VpackPackKind,
        terms: List<String>,
        accent: String = "$language-XX".take(6),
        speakerName: String = "TestSpeaker_$language",
        audioBytes: ByteArray = sampleOggBytes(),
        vadBoundsByTerm: Map<String, Triple<Int, Int, Int>> = emptyMap(),
    ): ByteArray {
        val stringPool = ByteArrayOutputStream()
        val stringOffsets = HashMap<String, Pair<Int, Int>>()
        fun intern(s: String): Pair<Int, Int> =
            stringOffsets.getOrPut(s) {
                val raw = s.toByteArray(Charsets.UTF_8)
                val off = stringPool.size()
                stringPool.write(raw)
                off to raw.size
            }

        val (spkNameOff, spkNameLen) = intern(speakerName)
        val (spkSrcOff, spkSrcLen) = intern("lingualibre")
        val (spkUrlOff, spkUrlLen) = intern("https://lingualibre.org")
        val (slugOff, slugLen) = intern("lingualibre")

        data class TermEntry(val key: String, val hash: ULong)

        val sortedTerms =
            terms
                .distinct()
                .map { TermEntry(it, VpackBucketKey.termKeyHash64(language, it)) }
                .sortedWith(compareBy<TermEntry> { it.hash }.thenBy { it.key })

        val termRecords = ByteArrayOutputStream()
        val clipRecords = ByteArrayOutputStream()
        val blobBytes = ByteArrayOutputStream()

        for ((idx, entry) in sortedTerms.withIndex()) {
            val (keyOff, keyLen) = intern(entry.key)
            val audioRelOff = blobBytes.size()
            blobBytes.write(audioBytes)

            val termBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            termBuf.putLong(entry.hash.toLong())
            termBuf.putInt(keyOff)
            termBuf.putShort(keyLen.toShort())
            termBuf.putShort(1) // clip_run_len
            termBuf.putInt(idx) // first_clip_idx
            termBuf.putInt(0) // meta_off
            termBuf.putShort(0) // meta_len
            termBuf.putShort(VpackTerm.TERM_FLAG_SURFACE.toShort())
            termBuf.putInt(0)
            termRecords.write(termBuf.array())

            val (durMs, vadStartMs, vadEndMs) = vadBoundsByTerm[entry.key] ?: Triple(320, 10, 300)
            val clipBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            clipBuf.putInt(audioRelOff)
            clipBuf.putInt(audioBytes.size)
            clipBuf.putInt(slugOff)
            clipBuf.putShort(0) // speaker_idx
            clipBuf.putShort(durMs.toShort()) // duration_ms
            clipBuf.putShort(vadStartMs.toShort()) // vad_start_ms
            clipBuf.putShort(vadEndMs.toShort()) // vad_end_ms
            clipBuf.putShort((-4096).toShort()) // lufs_q8
            clipBuf.putShort(160) // f0
            clipBuf.put(slugLen.toByte())
            clipBuf.put(VpackClip.CLIP_FLAG_ANCHOR.toByte())
            val accentRaw = accent.toByteArray(Charsets.US_ASCII)
            val paddedAccent = ByteArray(6)
            accentRaw.copyInto(paddedAccent, 0, 0, minOf(6, accentRaw.size))
            clipBuf.put(paddedAccent)
            clipRecords.write(clipBuf.array())
        }

        val speakerBuf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        speakerBuf.putInt(spkNameOff)
        speakerBuf.putInt(spkSrcOff)
        speakerBuf.putInt(spkUrlOff)
        speakerBuf.putShort(spkNameLen.toShort())
        speakerBuf.putShort(spkSrcLen.toShort())
        speakerBuf.putShort(spkUrlLen.toShort())
        speakerBuf.putShort(160)
        speakerBuf.put(VpackLicense.CC_BY_4_0.id.toByte())
        speakerBuf.put(1)
        speakerBuf.putShort(0)

        val termBytes = termRecords.toByteArray()
        val clipBytes = clipRecords.toByteArray()
        val spkBytes = speakerBuf.array()
        val strBytes = stringPool.toByteArray()
        val audioBlob = blobBytes.toByteArray()

        val termOff = VpackReader.HEADER_BYTES
        val clipOff = termOff + termBytes.size
        val speakerOff = clipOff + clipBytes.size
        val stringOff = speakerOff + spkBytes.size
        val blobOff = stringOff + strBytes.size
        val totalBytes = blobOff + audioBlob.size

        val full = ByteArray(totalBytes)
        val headerBuf = ByteBuffer.wrap(full, 0, 64).order(ByteOrder.LITTLE_ENDIAN)
        headerBuf.put(byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A))
        headerBuf.putShort(1)
        headerBuf.putShort(packKind.wireValue.toShort())
        val langRaw = language.toByteArray(Charsets.US_ASCII)
        val paddedLang = ByteArray(8)
        langRaw.copyInto(paddedLang, 0, 0, minOf(8, langRaw.size))
        headerBuf.put(paddedLang)
        headerBuf.putInt(1)
        headerBuf.putInt(sortedTerms.size)
        headerBuf.putInt(sortedTerms.size)
        headerBuf.putInt(1)
        headerBuf.putInt(termOff)
        headerBuf.putInt(clipOff)
        headerBuf.putInt(speakerOff)
        headerBuf.putInt(stringOff)
        headerBuf.putInt(blobOff)
        headerBuf.putInt(totalBytes)
        headerBuf.putInt(0) // crc placeholder

        termBytes.copyInto(full, termOff)
        clipBytes.copyInto(full, clipOff)
        spkBytes.copyInto(full, speakerOff)
        strBytes.copyInto(full, stringOff)
        audioBlob.copyInto(full, blobOff)

        val src = ByteArraySource(full)
        var crc = src.updateCrc32c(0xFFFFFFFF.toInt(), 0, 60)
        crc = src.updateCrc32c(crc, 64, full.size - 64)
        val finalCrc = VpackCrc32c.finalize(crc).toInt()
        ByteBuffer.wrap(full, 60, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(finalCrc)
        // Verify our fixture passes full CRC32C + structural parse.
        VpackReader.parse(full)
        return full
    }

    private fun buildCatalogJson(
        language: String,
        coreBytes: ByteArray,
        bloomBytes: ByteArray?,
        numBuckets: Int = 64,
    ): ByteArray {
        val entry =
            JSONObject()
                .put("lang", language)
                .put("pack_rev", 1)
                .put(
                    "core_pack",
                    JSONObject()
                        .put("path", "v1/$language/$language-core-v1.vpack")
                        .put("bytes", coreBytes.size)
                        .put("sha256", PronunciationCdnClient.sha256Hex(coreBytes))
                        .put("terms", 1)
                        .put("clips", 1)
                        .put("speakers", 1),
                )
                .put(
                    "buckets",
                    JSONObject()
                        .put("num_buckets", numBuckets)
                        .put("url_template", "v1/$language/b/{bucket_hex}.vpack"),
                )
        if (bloomBytes != null) {
            entry.put(
                "bloom",
                JSONObject()
                    .put("path", "v1/$language/bloom-v1.bin")
                    .put("bytes", bloomBytes.size)
                    .put("sha256", PronunciationCdnClient.sha256Hex(bloomBytes)),
            )
        } else {
            entry.put("bloom", JSONObject.NULL)
        }
        return JSONObject()
            .put("schema_version", 1)
            .put("cdn_base_url", "https://voices.mambovipi.app")
            .put("languages", JSONArray().put(entry))
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    @Test
    fun p0_1_autoDownloadRespectsOfflineOnlyDeduplicatesInFlightAndSwallowsErrors() = runBlocking {
        val esCore = buildVpack("es", VpackPackKind.CORE, listOf("hola"), accent = "es-MX")
        val esBloom = VpackBloomFilter.build("es", listOf("café"), 1024, 5).encode()
        val catalog = buildCatalogJson("es", esCore, esBloom)
        val tmp = Files.createTempDirectory("vipi-p01-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        LoopbackCdn(
                routes =
                    mapOf(
                        "/v1/catalog-v1.json" to (200 to catalog),
                        "/v1/es/es-core-v1.vpack" to (200 to esCore),
                        "/v1/es/bloom-v1.bin" to (200 to esBloom),
                    ),
                delayByPathMs = mapOf("/v1/es/es-core-v1.vpack" to 250L),
            )
            .use { server ->
                try {
                    val offlineOnly = AtomicBoolean(true)
                    val wifiAvailable = AtomicBoolean(false)
                    val cellAvailable = AtomicBoolean(true)
                    val cdn = PronunciationCdnClient(server.baseUrl, allowCleartextLoopback = true)
                    val store =
                        PronunciationStoreInstance(
                            noBackupFilesDir = File(tmp, "noBackup"),
                            cacheDir = File(tmp, "cache"),
                            cdnClient = cdn,
                            isOfflineOnlyProvider = { offlineOnly.get() },
                        )
                    val coordinator =
                        PronunciationDownloadCoordinator(
                            storeProvider = { store },
                            isOfflineOnlyProvider = { offlineOnly.get() },
                            canDownloadOnNetworkProvider = { allowCell ->
                                if (allowCell) cellAvailable.get() || wifiAvailable.get()
                                else wifiAvailable.get()
                            },
                            scope = scope,
                        )

                    // 1. offlineOnly == true blocks auto-download completely (0 requests)
                    assertFalse(coordinator.autoDownloadIfNeeded("es", allowCellular = true))
                    assertEquals(0, server.requestPaths.size)

                    // 2. Wi-Fi-only policy (allowCellular=false) skips when only cellular is active
                    offlineOnly.set(false)
                    assertFalse(coordinator.autoDownloadIfNeeded("es", allowCellular = false))
                    assertEquals(0, server.requestPaths.size)

                    // 3. Wi-Fi available: concurrent calls MUST NOT duplicate in-flight download!
                    wifiAvailable.set(true)
                    assertTrue(coordinator.autoDownloadIfNeeded("es", allowCellular = false))
                    assertFalse(
                        "Second concurrent autoDownload while in-flight must be deduplicated",
                        coordinator.autoDownloadIfNeeded("es", allowCellular = false),
                    )
                    coordinator.awaitActiveDownload("es")
                    assertTrue(store.isCorePackInstalled("es"))
                    assertTrue(coordinator.currentState("es") is PronunciationPackState.Installed)
                    assertEquals(
                        "Core pack must be fetched exactly once",
                        1,
                        server.requestPaths.count { it == "/v1/es/es-core-v1.vpack" },
                    )

                    // 4. Already-installed pack never triggers a duplicate download
                    assertFalse(coordinator.autoDownloadIfNeeded("es", allowCellular = true))
                    assertEquals(
                        1,
                        server.requestPaths.count { it == "/v1/es/es-core-v1.vpack" },
                    )

                    // 5. Absent catalog language transitions cleanly to Unavailable (never throws!)
                    assertTrue(coordinator.autoDownloadIfNeeded("fr", allowCellular = true))
                    coordinator.awaitActiveDownload("fr")
                    assertEquals(PronunciationPackState.Unavailable, coordinator.currentState("fr"))
                } finally {
                    scope.cancel()
                    tmp.deleteRecursively()
                }
            }

        // 6. Unreachable/500 catalog server during autoDownload never throws and stays Idle
        val brokenTmp = Files.createTempDirectory("vipi-p01-err-").toFile()
        val brokenScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        LoopbackCdn(routes = mapOf("/v1/catalog-v1.json" to (500 to ByteArray(0)))).use { badServer
            ->
            try {
                val cdn = PronunciationCdnClient(badServer.baseUrl, allowCleartextLoopback = true)
                val store =
                    PronunciationStoreInstance(
                        noBackupFilesDir = File(brokenTmp, "noBackup"),
                        cacheDir = File(brokenTmp, "cache"),
                        cdnClient = cdn,
                    )
                val coord =
                    PronunciationDownloadCoordinator(
                        storeProvider = { store },
                        isOfflineOnlyProvider = { false },
                        canDownloadOnNetworkProvider = { true },
                        scope = brokenScope,
                    )
                assertTrue(coord.autoDownloadIfNeeded("es", allowCellular = true))
                coord.awaitActiveDownload("es")
                assertEquals(
                    "Auto-download must swallow transient catalog failure without red Failed state",
                    PronunciationPackState.Idle,
                    coord.currentState("es"),
                )
            } finally {
                brokenScope.cancel()
                brokenTmp.deleteRecursively()
            }
        }
    }

    @Test
    fun p0_2_strictExactBeforeFallbackNeverPlaysWrongWordAcrossEsSwAr() = runBlocking {
        val esCore = buildVpack("es", VpackPackKind.CORE, listOf("ano", "hablo"), accent = "es-MX")
        val esStage2Ano =
            buildVpack(
                "es",
                VpackPackKind.BUCKET,
                listOf("año"),
                accent = "es-ES",
                speakerName = "ExactSpeaker",
            )
        val swCore = buildVpack("sw", VpackPackKind.CORE, listOf("kula"), accent = "sw-KE")
        val arCore = buildVpack("ar", VpackPackKind.CORE, listOf("كتاب"), accent = "ar-EG")

        val bucketCount = 64
        val anoStage2Path = "/" + VpackBucketKey.bucketPath("es", "año", bucketCount)
        val esBloom = VpackBloomFilter.build("es", listOf("año"), 1024, 5).encode()

        val tmp = Files.createTempDirectory("vipi-p02-").toFile()
        LoopbackCdn(routes = mapOf(anoStage2Path to (200 to esStage2Ano))).use { server ->
            try {
                val store =
                    PronunciationStoreInstance(
                        noBackupFilesDir = File(tmp, "noBackup"),
                        cacheDir = File(tmp, "cache"),
                        cdnClient =
                            PronunciationCdnClient(server.baseUrl, allowCleartextLoopback = true),
                        isOfflineOnlyProvider = { false },
                    )
                store.installCorePackBytes("es", esCore)
                store.installCorePackBytes("sw", swCore)
                store.installCorePackBytes("ar", arCore)

                // Without Stage 2 "año", "año" MUST NEVER match "ano"!
                assertNull("año must NEVER play ano", store.lookupOffline("es", "año"))
                assertNull("habló must NEVER play hablo", store.lookupTerm("es", "habló"))
                assertNull("ninakula must NEVER play kula", store.lookupTerm("sw", "ninakula"))
                assertNull("الكتاب must NEVER play كتاب", store.lookupTerm("ar", "الكتاب"))

                // Exact forms still match cleanly!
                assertEquals("ano", store.lookupOffline("es", "ano")!!.term.canonicalKey)
                assertEquals("hablo", store.lookupOffline("es", "hablo")!!.term.canonicalKey)
                assertEquals("kula", store.lookupOffline("sw", "kula")!!.term.canonicalKey)
                assertEquals("كتاب", store.lookupOffline("ar", "كتاب")!!.term.canonicalKey)

                // With Stage 2 Bloom containing "año", Stage 1 "ano" NEVER shadows Stage 2 "año"!
                store.installBloomFilterBytes("es", esBloom, bucketCount = bucketCount)
                val exactStage2 = store.lookupTerm("es", "año", allowNetwork = true)
                assertNotNull(
                    "Stage 2 exact 'año' must resolve even when Stage 1 has 'ano'",
                    exactStage2,
                )
                assertEquals("año", exactStage2!!.term.canonicalKey)
                assertEquals(VpackPackKind.BUCKET, exactStage2.packKind)
                assertEquals("ExactSpeaker", exactStage2.clips.single().speaker.name)
            } finally {
                tmp.deleteRecursively()
            }
        }
    }

    @Test
    fun p0_3_zeroSilentWordDeletionZeroTruncationCoveragePolicyAndShallowBrowserExtraction() =
        runBlocking {
            val esCore =
                buildVpack(
                    "es",
                    VpackPackKind.CORE,
                    listOf("hola", "mundo", "café"),
                    accent = "es-MX",
                )
            val tmp = Files.createTempDirectory("vipi-p03-").toFile()
            try {
                val store =
                    PronunciationStoreInstance(
                        noBackupFilesDir = File(tmp, "noBackup"),
                        cacheDir = File(tmp, "cache"),
                        isOfflineOnlyProvider = { true },
                    )
                store.installCorePackBytes("es", esCore)

                // 1. Missing word whose neuralWordFallback returns null/empty MUST abort cleanly!
                val stitcher = HumanSpeechStitcher(store = store, decoder = SyntheticToneDecoder())
                val plan = stitcher.planUtterance("hola mundo raro", "es", hasNeuralTts = true)
                val decision =
                    PronunciationPlaybackCyclePolicy.availableDecisions(plan.capabilities).first {
                        it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL
                    }
                assertNull(
                    "Must abort stitching (never drop missing word 'raro') when TTS fallback is null",
                    stitcher.synthesize(plan, decision) { _, _ -> null },
                )
                assertNull(
                    "Must abort stitching when TTS fallback returns empty PCM",
                    stitcher.synthesize(plan, decision) { _, _ -> ShortArray(0) },
                )

                // 2. Exceeding safety cap (e.g. 20s) MUST abort cleanly (never chop words off end!)
                val twentySecCap = HumanSpeechStitcher.SAMPLE_RATE * 20
                val cappedStitcher =
                    HumanSpeechStitcher(
                        store = store,
                        decoder = SyntheticToneDecoder(durationMs = 500),
                        maxUtteranceSamples = twentySecCap,
                    )
                val shortPlan =
                    cappedStitcher.planUtterance("hola mundo café", "es", hasNeuralTts = true)
                val shortDecision =
                    PronunciationPlaybackCyclePolicy.availableDecisions(shortPlan.capabilities)
                        .first { it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL }
                assertNotNull(
                    "Short sentence within 20s cap must stitch cleanly",
                    cappedStitcher.synthesize(shortPlan, shortDecision),
                )
                val longSentence = List(75) { "hola" }.joinToString(" ") // ~27s > 20s
                val longPlan = cappedStitcher.planUtterance(longSentence, "es", hasNeuralTts = true)
                val longDecision =
                    PronunciationPlaybackCyclePolicy.availableDecisions(longPlan.capabilities)
                        .first { it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL }
                assertNull(
                    "Stitched utterance exceeding safety cap must abort cleanly rather than truncate",
                    cappedStitcher.synthesize(longPlan, longDecision),
                )

                // 3. 100% (<= 2 words) & >= 65% (>= 3 words) coverage policy via bridge
                val bridge =
                    HumanPronunciationBridge(store = store, decoder = SyntheticToneDecoder())
                // 1 of 2 matched (50% < 100%) -> Neural TTS normal
                val twoWordHalf =
                    bridge.planNextTapWithFormatter("t-2w", listOf("hola raro"), "es")!!
                assertEquals(
                    PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                    twoWordHalf.decision.cycleDecision.mode,
                )
                // 2 of 4 matched (50% < 65%) -> Neural TTS normal
                val fourWordHalf =
                    bridge.planNextTapWithFormatter("t-4w", listOf("hola mundo raro uno"), "es")!!
                assertEquals(
                    PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                    fourWordHalf.decision.cycleDecision.mode,
                )
                // 2 of 3 matched (66.7% >= 65%) -> HUMAN_WORDS_NORMAL
                val threeWordTwoThirds =
                    bridge.planNextTapWithFormatter("t-3w", listOf("hola mundo raro"), "es")!!
                assertEquals(
                    PronunciationPlaybackMode.HUMAN_WORDS_NORMAL,
                    threeWordTwoThirds.decision.cycleDecision.mode,
                )
            } finally {
                tmp.deleteRecursively()
            }

            // 4. Shallow Browser speech extraction MUST extract ONLY translated target-language
            // spans!
            val seg1 =
                BrowserTranslatedSegment(
                    id = "t1",
                    originalText = "Fresh coffee every morning wakes the room.",
                    immersedText = "Fresh café every mañana wakes the room.",
                    highlights =
                        listOf(
                            BrowserHighlightSpan(6, 10), // café
                            BrowserHighlightSpan(17, 23), // mañana
                        ),
                )
            val seg2 =
                BrowserTranslatedSegment(
                    id = "t2",
                    originalText = "Good bread pairs with cold water.",
                    immersedText = "Good pan pairs with cold agua.",
                    highlights =
                        listOf(
                            BrowserHighlightSpan(5, 8), // pan
                            BrowserHighlightSpan(25, 29), // agua
                        ),
                )
            val offscreenSeg =
                BrowserTranslatedSegment(
                    id = "t3",
                    originalText = "Offscreen chocolate dessert.",
                    immersedText = "Offscreen chocolate postre.",
                    highlights = listOf(BrowserHighlightSpan(20, 26)),
                )
            val rawDomDump =
                "Fresh café every mañana wakes the room. Good pan pairs with cold agua."
            val shallowExtracted =
                ImmersionBrowserSpeechExtractor.extractLiveDomSpeech(
                    mode = BrowserImmersionMode.SHALLOW,
                    visibleDomText = rawDomDump,
                    translatedSegments = listOf(seg2, offscreenSeg, seg1),
                    sourceLanguage = "en",
                    targetLanguage = "es",
                )
            assertEquals("café, mañana, pan, agua", shallowExtracted)
            assertFalse(shallowExtracted.contains("Fresh"))
            assertFalse(shallowExtracted.contains("wakes"))
            assertFalse(shallowExtracted.contains("postre"))

            // Untranslated English page in Shallow or OFF mode -> empty (never English into Spanish
            // TTS)
            assertEquals(
                "",
                ImmersionBrowserSpeechExtractor.extractLiveDomSpeech(
                    mode = BrowserImmersionMode.SHALLOW,
                    visibleDomText = "Untranslated English article body.",
                    translatedSegments = emptyList(),
                    sourceLanguage = "en",
                    targetLanguage = "es",
                ),
            )
            assertEquals(
                "",
                ImmersionBrowserSpeechExtractor.extractLiveDomSpeech(
                    mode = BrowserImmersionMode.OFF,
                    visibleDomText = rawDomDump,
                    translatedSegments = listOf(seg1, seg2),
                    sourceLanguage = "en",
                    targetLanguage = "es",
                ),
            )

            // Deep Reader speech extraction includes ONLY translated paragraphs (skips
            // PENDING/FAILED!)
            val readerSpeech =
                ImmersionBrowserSpeechExtractor.extractDeepReaderSpeech(
                    title = "Morning Coffee",
                    translatedTitle = "Café de la mañana",
                    paragraphs =
                        listOf(
                            TranslatedReaderParagraph(
                                ReaderParagraph("r1", ReaderParagraphKind.PARAGRAPH, "English one"),
                                translatedText = "Español uno.",
                                status = ReaderParagraphStatus.TRANSLATED,
                            ),
                            TranslatedReaderParagraph(
                                ReaderParagraph(
                                    "r2",
                                    ReaderParagraphKind.PARAGRAPH,
                                    "English pending",
                                ),
                                translatedText = null,
                                status = ReaderParagraphStatus.PENDING,
                            ),
                            TranslatedReaderParagraph(
                                ReaderParagraph(
                                    "r3",
                                    ReaderParagraphKind.PARAGRAPH,
                                    "English failed",
                                ),
                                translatedText = null,
                                status = ReaderParagraphStatus.FAILED,
                            ),
                            TranslatedReaderParagraph(
                                ReaderParagraph(
                                    "r4",
                                    ReaderParagraphKind.PARAGRAPH,
                                    "English four",
                                ),
                                translatedText = "Español cuatro.",
                                status = ReaderParagraphStatus.TRANSLATED,
                            ),
                        ),
                    startParagraphIndex = 0,
                    includeTitle = true,
                    sourceLanguage = "en",
                    targetLanguage = "es",
                )
            assertEquals("Café de la mañana\n\nEspañol uno.\n\nEspañol cuatro.", readerSpeech)
            assertFalse(readerSpeech.contains("English"))
        }

    @Test
    fun p0_5_bloomPreservedAcrossTransientClearLazyRehydratedWithBackoffAndWipedOnPackDelete() =
        runBlocking {
            val esCore = buildVpack("es", VpackPackKind.CORE, listOf("hola"), accent = "es-MX")
            val esBucket =
                buildVpack("es", VpackPackKind.BUCKET, listOf("madrugada"), accent = "es-MX")
            val bucketCount = 64
            val bucketPath = "/" + VpackBucketKey.bucketPath("es", "madrugada", bucketCount)
            val esBloom = VpackBloomFilter.build("es", listOf("madrugada"), 1024, 5).encode()
            val catalog = buildCatalogJson("es", esCore, esBloom, numBuckets = bucketCount)

            val tmp = Files.createTempDirectory("vipi-p05-").toFile()
            var nowMs = 1_000_000L

            LoopbackCdn(
                    routes =
                        mapOf(
                            "/v1/catalog-v1.json" to (200 to catalog),
                            "/v1/es/es-core-v1.vpack" to (200 to esCore),
                            "/v1/es/bloom-v1.bin" to (200 to esBloom),
                            bucketPath to (200 to esBucket),
                        )
                )
                .use { server ->
                    try {
                        val store =
                            PronunciationStoreInstance(
                                noBackupFilesDir = File(tmp, "noBackup"),
                                cacheDir = File(tmp, "cache"),
                                cdnClient =
                                    PronunciationCdnClient(
                                        server.baseUrl,
                                        allowCleartextLoopback = true,
                                    ),
                                isOfflineOnlyProvider = { false },
                                clockMs = { nowMs },
                            )
                        store.downloadCorePackFromCdn("es")
                        assertTrue(store.bloomFile("es").isFile)

                        // 1. Stage 2 fetch works & populates bucket cache
                        val firstHit = store.lookupTerm("es", "madrugada")
                        assertNotNull(firstHit)
                        assertTrue(store.bucketCacheBytesUsed() > 0L)

                        // 2. clearTransientCache() wipes buckets but PRESERVES installed Bloom!
                        store.clearTransientCache()
                        assertEquals(0L, store.bucketCacheBytesUsed())
                        assertTrue(store.bloomFile("es").isFile)
                        assertNotNull(
                            "Stage 2 must keep working after clearTransientCache()",
                            store.lookupTerm("es", "madrugada"),
                        )

                        // 3. Delete bloom-v1.bin AND wipe buckets while Core Pack stays installed
                        // ->
                        //    next lookup MUST lazily re-hydrate bloom-v1.bin and restore Stage 2!
                        store.clearTransientCache(clearInstalledBloom = true)
                        assertFalse(store.bloomFile("es").exists())
                        assertTrue(store.isCorePackInstalled("es"))
                        val bloomFetchesBefore =
                            server.requestPaths.count { it == "/v1/es/bloom-v1.bin" }

                        val rehydratedHit = store.lookupTerm("es", "madrugada")
                        assertNotNull(
                            "Lazy Bloom re-hydration must restore Stage 2 lookup automatically",
                            rehydratedHit,
                        )
                        assertTrue(store.bloomFile("es").isFile)
                        assertEquals(
                            bloomFetchesBefore + 1,
                            server.requestPaths.count { it == "/v1/es/bloom-v1.bin" },
                        )

                        // 4. P1-5: deleteCorePack(lang) wipes Core + Stage 2 buckets/{lang}/ +
                        // Bloom!
                        assertTrue(store.bucketCacheBytesUsed() > 0L)
                        store.deleteCorePack("es")
                        assertFalse(store.isCorePackInstalled("es"))
                        assertFalse(store.corePackFile("es").exists())
                        assertFalse(store.bloomFile("es").exists())
                        assertFalse(store.bucketMetaFile("es").exists())
                        assertEquals(0L, store.bucketCacheBytesUsed())
                    } finally {
                        tmp.deleteRecursively()
                    }
                }

            // 5. Bounded backoff when offline/failing during lazy Bloom re-hydration (never loops!)
            val offlineTmp = Files.createTempDirectory("vipi-p05-backoff-").toFile()
            var clock = 50_000L
            LoopbackCdn(routes = mapOf("/v1/catalog-v1.json" to (503 to ByteArray(0)))).use {
                failingServer ->
                try {
                    val store =
                        PronunciationStoreInstance(
                            noBackupFilesDir = File(offlineTmp, "noBackup"),
                            cacheDir = File(offlineTmp, "cache"),
                            cdnClient =
                                PronunciationCdnClient(
                                    failingServer.baseUrl,
                                    allowCleartextLoopback = true,
                                ),
                            isOfflineOnlyProvider = { false },
                            clockMs = { clock },
                        )
                    store.installCorePackBytes("es", esCore)
                    assertNull(store.lookupTerm("es", "madrugada"))
                    assertEquals(1, failingServer.requestPaths.size)
                    // Within 30s backoff -> 0 extra requests!
                    clock += 10_000L
                    assertNull(store.lookupTerm("es", "madrugada"))
                    assertEquals(1, failingServer.requestPaths.size)
                    // After 30s backoff elapses -> retries once cleanly!
                    clock += 25_000L
                    assertNull(store.lookupTerm("es", "madrugada"))
                    assertEquals(2, failingServer.requestPaths.size)
                } finally {
                    offlineTmp.deleteRecursively()
                }
            }
        }

    @Test
    fun p1_2_cjkThaiSegmentationAndFrenchHyphenatedCompoundFallback() = runBlocking {
        val jaCore =
            buildVpack(
                "ja",
                VpackPackKind.CORE,
                listOf("今日", "は", "いい", "天気", "です"),
                accent = "ja-JP",
            )
        val zhCore =
            buildVpack("zh", VpackPackKind.CORE, listOf("今天", "天气", "很", "好"), accent = "zh-CN")
        val thCore =
            buildVpack("th", VpackPackKind.CORE, listOf("สวัสดี", "ครับ", "ผม"), accent = "th-TH")
        val frCore =
            buildVpack(
                "fr",
                VpackPackKind.CORE,
                listOf("le", "eau", "de", "accord", "rendez", "vous"),
                accent = "fr-FR",
            )
        val tmp = Files.createTempDirectory("vipi-p12-").toFile()
        try {
            val store =
                PronunciationStoreInstance(
                    noBackupFilesDir = File(tmp, "noBackup"),
                    cacheDir = File(tmp, "cache"),
                    isOfflineOnlyProvider = { true },
                )
            store.installCorePackBytes("ja", jaCore)
            store.installCorePackBytes("zh", zhCore)
            store.installCorePackBytes("th", thCore)
            store.installCorePackBytes("fr", frCore)

            val decoder = SyntheticToneDecoder(durationMs = 180)

            // 1. Thai unspaced sentence via BreakIterator (no custom splitter needed on JVM!)
            val thSpans = PronunciationWordTokenizer.tokenize("สวัสดีครับผม!", "th")
            assertEquals(listOf("สวัสดี", "ครับ", "ผม"), thSpans.map { it.canonicalKey })
            assertEquals("!", thSpans.last().punctuationAfter)
            val thStitcher = HumanSpeechStitcher(store = store, decoder = decoder)
            val thPlan = thStitcher.planUtterance("สวัสดีครับผม!", "th")
            assertEquals(3, thPlan.capabilities.totalWordCount)
            assertEquals(3, thPlan.capabilities.matchedHumanWordCount)
            val thDec =
                PronunciationPlaybackCyclePolicy.availableDecisions(thPlan.capabilities).first {
                    it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL
                }
            val thStitched = thStitcher.synthesize(thPlan, thDec)
            assertNotNull(thStitched)
            assertEquals(3, thStitched!!.humanWordCount)

            // 2. Japanese unspaced sentence: BreakIterator splits script boundaries + punctuation
            // stripped
            val jaRawSpans = PronunciationWordTokenizer.tokenize("今日はいい天気です。", "ja")
            assertTrue(
                "Japanese sentence must segment into multiple words, got ${jaRawSpans.map { it.token }}",
                jaRawSpans.size >= 3,
            )
            assertEquals("。", jaRawSpans.last().punctuationAfter)
            // With ICU-style dictionary ranges for ja & zh -> 100% stitched!
            val jaStitcher =
                HumanSpeechStitcher(
                    store = store,
                    decoder = decoder,
                    wordRangeSplitter = { _, _ -> listOf(0..1, 2..2, 3..4, 5..6, 7..8) },
                )
            val jaPlan = jaStitcher.planUtterance("今日はいい天気です。", "ja")
            assertEquals(5, jaPlan.capabilities.matchedHumanWordCount)
            val jaDec =
                PronunciationPlaybackCyclePolicy.availableDecisions(jaPlan.capabilities).first {
                    it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL
                }
            assertEquals(5, jaStitcher.synthesize(jaPlan, jaDec)!!.humanWordCount)

            // 3. Chinese unspaced sentence (punctuation filtered, exact ranges preserved)
            val zhStitcher =
                HumanSpeechStitcher(
                    store = store,
                    decoder = decoder,
                    wordRangeSplitter = { _, _ -> listOf(0..1, 2..3, 4..4, 5..5) },
                )
            val zhPlan = zhStitcher.planUtterance("今天天气很好。", "zh")
            assertEquals(listOf("今天", "天气", "很", "好"), zhPlan.spans.map { it.canonicalKey })
            assertEquals(4, zhPlan.capabilities.matchedHumanWordCount)
            val zhDec =
                PronunciationPlaybackCyclePolicy.availableDecisions(zhPlan.capabilities).first {
                    it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL
                }
            assertEquals(4, zhStitcher.synthesize(zhPlan, zhDec)!!.humanWordCount)

            // 4. French apostrophe elisions ("l'eau", "d'accord") & hyphenated ("rendez-vous")
            val frStitcher = HumanSpeechStitcher(store = store, decoder = decoder)
            val frPlan = frStitcher.planUtterance("l'eau, d'accord rendez-vous", "fr")
            assertEquals(3, frPlan.spans.size)
            assertEquals(
                "All 3 compound/elided tokens must resolve via sequential parts",
                3,
                frPlan.capabilities.matchedHumanWordCount,
            )
            val frDec =
                PronunciationPlaybackCyclePolicy.availableDecisions(frPlan.capabilities).first {
                    it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL
                }
            val decodesBefore = decoder.decodeCount.get()
            val frStitched = frStitcher.synthesize(frPlan, frDec)
            assertNotNull(frStitched)
            assertEquals(3, frStitched!!.humanWordCount)
            assertEquals(
                "Must decode all 6 constituent spoken parts (le+eau, de+accord, rendez+vous)",
                6,
                decoder.decodeCount.get() - decodesBefore,
            )

            // 5. Partial compound miss ("l'inconnu" -> "le" exists, "inconnu" missing) MUST NOT
            // drop "inconnu"!
            val partialPlan = frStitcher.planUtterance("l'eau l'inconnu", "fr")
            assertEquals(1, partialPlan.capabilities.matchedHumanWordCount)
            assertFalse(
                PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(
                    partialPlan.capabilities
                )
            )
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun p1_3_p1_6_p1_7_ttsFreeOptionsSlowFallbackAndMultiWordShallowHitTest() {
        // P1-3: Installed Human Pack clears missingVoice even with zero OS TTS voices!
        val optionsWithoutHuman =
            PracticeOptions(
                neuralAvailable = emptySet(),
                installed = emptySet(),
                bergamotEnabled = false,
                humanInstalled = emptySet(),
            )
        assertTrue(optionsWithoutHuman.missingVoice("es"))
        assertTrue(optionsWithoutHuman.missingVoice("fr"))

        val optionsWithHuman =
            PracticeOptions(
                neuralAvailable = emptySet(),
                installed = emptySet(),
                bergamotEnabled = false,
                humanInstalled = setOf("es"),
            )
        assertFalse(optionsWithHuman.missingVoice("es"))
        assertTrue(optionsWithHuman.missingVoice("fr"))

        // P1-6: Unsupported AudioTrack slow playback rate degrades cleanly instead of mislabeling
        // 1.0x as Slow
        val humanSlowDecision =
            PronunciationCycleDecision(
                mode = PronunciationPlaybackMode.HUMAN_SLOW,
                stepIndex = 1,
                totalSteps = 4,
                playbackRate = 0.78,
                usesWholePhraseClip = true,
                preferAlternateAccent = true,
                badgeKey = "human_slow",
                accentLabel = "es-ES",
                speakerLabel = "Carmen_ES",
            )
        val neuralFallback =
            HumanPronunciationBridge.resolvePlaybackSpeedSupport(
                decision = humanSlowDecision,
                supportsHumanSlow = false,
                hasNeuralTts = true,
            )
        assertEquals(PronunciationPlaybackMode.NEURAL_TTS_SLOW, neuralFallback.mode)
        assertEquals(
            "Neural · Slow",
            HumanPronunciationBridge.formatDefaultModeLabel(neuralFallback),
        )

        val humanOnlyDowngrade =
            HumanPronunciationBridge.resolvePlaybackSpeedSupport(
                decision = humanSlowDecision,
                supportsHumanSlow = false,
                hasNeuralTts = false,
            )
        assertEquals(PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL, humanOnlyDowngrade.mode)
        assertEquals(1.0, humanOnlyDowngrade.playbackRate, 0.001)
        assertFalse(
            HumanPronunciationBridge.formatDefaultModeLabel(humanOnlyDowngrade).contains("Slow")
        )

        // P1-7: Multi-word Shallow bubble hit-testing + exact focused word extraction
        val boxes =
            listOf(
                ShallowWordHitTester.WordHitBox(
                    wordIndex = 0,
                    left = 40f,
                    top = 0f,
                    right = 85f,
                    bottom = 30f,
                ),
                ShallowWordHitTester.WordHitBox(
                    wordIndex = 1,
                    left = 130f,
                    top = 0f,
                    right = 185f,
                    bottom = 30f,
                ),
            )
        assertEquals(0, ShallowWordHitTester.hitTest(60f, 15f, boxes, slopPx = 8f))
        assertEquals(1, ShallowWordHitTester.hitTest(155f, 15f, boxes, slopPx = 8f))
        assertEquals(-1, ShallowWordHitTester.hitTest(105f, 15f, boxes, slopPx = 8f))
        assertEquals(1, ShallowWordHitTester.hitTest(126f, 15f, boxes, slopPx = 8f)) // within slop

        val original = "I want bread and water"
        val words =
            listOf(
                WordReplacement(start = 7, length = 5, source = "bread", target = "pan"),
                WordReplacement(start = 17, length = 5, source = "water", target = "agua"),
            )
        val composed = WordReplacement.compose(original, words, reading = false)
        assertEquals("I want pan and agua", composed)
        val face =
            FullMessageTranslation(
                original = original,
                practiceText = composed,
                meaningText = original,
                inputLanguage = "en",
                practiceLanguage = "es",
                meaningLanguage = "en",
                words = words,
                mode = ImmersionMode.NEW_WORD,
            )
        // Focused tap on 2nd highlighted word ("agua") speaks ONLY "agua" at exact shifted offset
        // 15!
        val focusedPieces = MessageSpeech.pieces(face, focusedWordIndex = 1)
        assertEquals(1, focusedPieces.size)
        assertEquals("agua", focusedPieces[0].text)
        assertEquals(15, focusedPieces[0].start)
        assertFalse(focusedPieces[0].pauseBefore)
        // Whole-bubble tap (focusedWordIndex = null) still speaks both replaced words!
        val allPieces = MessageSpeech.pieces(face, focusedWordIndex = null)
        assertEquals(listOf("pan", "agua"), allPieces.map { it.text })
    }

    @Test
    fun rc5_clipSpeechDurationPlausibilityRejectsTruncatedArabicClipsAndFallsBackCleanly() =
        runBlocking {
            // Exact parity assertions matching iOS HumanSpeechStitcher.swift & Python audio_dsp.py.
            assertFalse(HumanSpeechStitcher.isClipSpeechDurationPlausible("الجديدة", 0, 130))
            assertFalse(HumanSpeechStitcher.isClipSpeechDurationPlausible("الأزمة", 0, 20))
            assertFalse(HumanSpeechStitcher.isClipSpeechDurationPlausible("مَسْئُوْلِيَّة", 0, 160))
            assertFalse(HumanSpeechStitcher.isClipSpeechDurationPlausible("الج\u0640ديدة", 0, 130))
            assertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible("جديدة", 0, 600))
            assertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible("أين", 0, 400))
            assertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible("تقع", 0, 410))
            assertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible("no", 0, 120))
            assertTrue(HumanSpeechStitcher.isClipSpeechDurationPlausible("الجديدة", 0, 0))

            // Real CRC32C-verified Arabic .vpack with corrupt 'الجديدة' (130ms) + healthy
            // 'أين'/'تقع'
            // and healthy 'جديدة' (600ms).
            val arCore =
                buildVpack(
                    language = "ar",
                    packKind = VpackPackKind.CORE,
                    terms = listOf("اين", "تقع", "الجديدة", "جديدة", "اين تقع الجديدة"),
                    accent = "ar-EG",
                    vadBoundsByTerm =
                        mapOf(
                            "اين" to Triple(450, 10, 410),
                            "تقع" to Triple(460, 10, 420),
                            "الجديدة" to Triple(310, 0, 130),
                            "جديدة" to Triple(640, 10, 610),
                            "اين تقع الجديدة" to Triple(310, 0, 130),
                        ),
                )
            val tmp = Files.createTempDirectory("vipi-rc5-vad-").toFile()
            try {
                val store =
                    PronunciationStoreInstance(
                        noBackupFilesDir = File(tmp, "noBackup"),
                        cacheDir = File(tmp, "cache"),
                        isOfflineOnlyProvider = { true },
                    )
                store.installCorePackBytes("ar", arCore)
                val stitcher =
                    HumanSpeechStitcher(store = store, decoder = SyntheticToneDecoder(320))

                // 1. Corrupt phrase clip rejected + corrupt word 'الجديدة' treated as missing (2/3
                // matched) so Neural TTS bridges it cleanly instead of playing a 130 ms dead blip!
                val plan = stitcher.planUtterance("أين تقع الجديدة", "ar", hasNeuralTts = true)
                assertFalse(plan.capabilities.hasHumanPhrase)
                assertEquals(3, plan.capabilities.totalWordCount)
                assertEquals(2, plan.capabilities.matchedHumanWordCount)
                val decision =
                    PronunciationPlaybackCyclePolicy.availableDecisions(plan.capabilities).first {
                        it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL
                    }
                val bridgedTerms = CopyOnWriteArrayList<String>()
                val stitched =
                    stitcher.synthesize(plan, decision) { word, _ ->
                        bridgedTerms.add(word)
                        ShortArray(HumanSpeechStitcher.msToSamples(240)) { i ->
                            (sin(2.0 * PI * 240.0 * i / HumanSpeechStitcher.SAMPLE_RATE) * 10_000.0)
                                .roundToInt()
                                .toShort()
                        }
                    }
                assertNotNull(stitched)
                assertEquals(listOf("الجديدة"), bridgedTerms)
                assertEquals(2, stitched!!.humanWordCount)
                assertEquals(1, stitched.neuralFallbackCount)

                // 2. Single corrupt word falls back cleanly to Neural TTS (0 matched).
                val singleCorrupt = stitcher.planUtterance("الجديدة", "ar", hasNeuralTts = true)
                assertEquals(0, singleCorrupt.capabilities.matchedHumanWordCount)
                assertFalse(singleCorrupt.capabilities.hasHumanPhrase)

                // 3. Healthy 'جديدة' (600ms VAD) still matches and synthesizes.
                val healthy = stitcher.planUtterance("جديدة", "ar", hasNeuralTts = true)
                assertEquals(1, healthy.capabilities.matchedHumanWordCount)
            } finally {
                tmp.deleteRecursively()
            }
        }
}
