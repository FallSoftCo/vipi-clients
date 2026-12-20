package co.fallsoft.vipi.pronunciation

import android.media.MediaCodec
import android.media.MediaExtractor
import co.fallsoft.vipi.app.filterAndGroupAudioAttributions
import co.fallsoft.vipi.app.resolveCatalogNoticeLinks
import co.fallsoft.vipi.immersion.HumanSpeechStitcher
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.OggOpusDecoder
import co.fallsoft.vipi.immersion.OpusAudioDecoder
import co.fallsoft.vipi.immersion.PronunciationCdnClient
import co.fallsoft.vipi.immersion.PronunciationDownloadCoordinator
import co.fallsoft.vipi.immersion.PronunciationPackState
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.immersion.isAllowedExternalSchemeUri
import co.fallsoft.vipi.media.VoiceCallAudioMuteState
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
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

/**
 * Comprehensive non-mock regression suite covering every P0, P1, and P2 Android audit fix:
 * - Broadcast DSP v3 (`PRE_ROLL_MS=100`, `RELEASE_TAIL_MS=180`) shallow & deep onset amplitude,
 *   bounded silence, rebased SpeechMarks, and asymmetric Hann fades for tight clips.
 * - CC-BY 4.0 §3(a) license deed URLs, Wikimedia `File:` URL normalization, corpus labels, and
 *   1,700+ speaker dedup / grouping / filtering.
 * - Race-safe `purgeEpoch` refusal across in-flight core/Bloom/bucket downloads + cancellation.
 * - Large-pack OkHttp timeouts, unified `MAX_CORE_PACK_BYTES`, `OggOpusDecoder` flag translation,
 *   `WebRtcVoiceEngine` audio-focus remote playout mute preservation, cold-start `url_template`,
 *   and case-insensitive `mailto:` / `tel:`.
 */
class PronunciationAuditFixesUnitTest {

    private class ControlledLoopbackCdn(
        private val routes: Map<String, Pair<Int, ByteArray>>,
        private val onRequestStart: (String) -> Unit = {},
        private val releaseGateByPath: Map<String, CountDownLatch> = emptyMap(),
    ) : AutoCloseable {
        private val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val requestPaths = CopyOnWriteArrayList<String>()
        val baseUrl: String
            get() = "http://127.0.0.1:${server.localPort}"

        private val worker =
            thread(start = true, isDaemon = true, name = "audit-loopback-cdn") {
                while (running.get()) {
                    val sock = runCatching { server.accept() }.getOrNull() ?: break
                    thread(start = true, isDaemon = true, name = "audit-loopback-conn") {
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
                                onRequestStart(path)
                                releaseGateByPath[path]?.await(5, TimeUnit.SECONDS)
                                val (code, body) = routes[path] ?: (404 to ByteArray(0))
                                val status = if (code == 200) "OK" else "Not Found"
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
            releaseGateByPath.values.forEach { it.countDown() }
            runCatching { server.close() }
            worker.join(1_000)
        }
    }

    private data class SpeakerSpec(
        val name: String,
        val source: String,
        val baseUrl: String,
        val license: VpackLicense,
    )

    private data class TermSpec(
        val key: String,
        val speakerIndex: Int = 0,
        val durationMs: Int = 680,
        val vadStartMs: Int = 100,
        val vadEndMs: Int = 500,
        val accent: String = "es-MX",
        val isPhrase: Boolean = false,
    )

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
        error("Canonical fixture missing")
    }

    private fun buildVpack(
        language: String,
        packKind: VpackPackKind,
        speakers: List<SpeakerSpec>,
        terms: List<TermSpec>,
        audioBytes: ByteArray = sampleOggBytes(),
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

        val (slugOff, slugLen) = intern("clip-slug")
        val sortedTerms =
            terms
                .map { it to VpackBucketKey.termKeyHash64(language, it.key) }
                .sortedWith(compareBy<Pair<TermSpec, ULong>> { it.second }.thenBy { it.first.key })

        val termRecords = ByteArrayOutputStream()
        val clipRecords = ByteArrayOutputStream()
        val blobBytes = ByteArrayOutputStream()
        // Share one verified OggS blob slice across clips so 1,750-speaker fixtures stay compact.
        blobBytes.write(audioBytes)

        for ((idx, pair) in sortedTerms.withIndex()) {
            val (spec, hash) = pair
            val (keyOff, keyLen) = intern(spec.key)
            val termFlags =
                if (spec.isPhrase) VpackTerm.TERM_FLAG_PHRASE else VpackTerm.TERM_FLAG_SURFACE
            val termBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            termBuf.putLong(hash.toLong())
            termBuf.putInt(keyOff)
            termBuf.putShort(keyLen.toShort())
            termBuf.putShort(1)
            termBuf.putInt(idx)
            termBuf.putInt(0)
            termBuf.putShort(0)
            termBuf.putShort(termFlags.toShort())
            termBuf.putInt(0)
            termRecords.write(termBuf.array())

            val clipBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            clipBuf.putInt(0) // audio_rel_off
            clipBuf.putInt(audioBytes.size)
            clipBuf.putInt(slugOff)
            clipBuf.putShort(spec.speakerIndex.toShort())
            clipBuf.putShort(spec.durationMs.toShort())
            clipBuf.putShort(spec.vadStartMs.toShort())
            clipBuf.putShort(spec.vadEndMs.toShort())
            clipBuf.putShort((-4096).toShort())
            clipBuf.putShort(160)
            clipBuf.put(slugLen.toByte())
            val clipFlags =
                VpackClip.CLIP_FLAG_ANCHOR or (if (spec.isPhrase) VpackClip.CLIP_FLAG_PHRASE else 0)
            clipBuf.put(clipFlags.toByte())
            val accentRaw = spec.accent.toByteArray(Charsets.US_ASCII)
            val paddedAccent = ByteArray(6)
            accentRaw.copyInto(paddedAccent, 0, 0, minOf(6, accentRaw.size))
            clipBuf.put(paddedAccent)
            clipRecords.write(clipBuf.array())
        }

        val speakerRecords = ByteArrayOutputStream()
        for (spk in speakers) {
            val (nameOff, nameLen) = intern(spk.name)
            val (srcOff, srcLen) = intern(spk.source)
            val (urlOff, urlLen) = intern(spk.baseUrl)
            val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(nameOff)
            buf.putInt(srcOff)
            buf.putInt(urlOff)
            buf.putShort(nameLen.toShort())
            buf.putShort(srcLen.toShort())
            buf.putShort(urlLen.toShort())
            buf.putShort(160)
            buf.put(spk.license.id.toByte())
            buf.put(1)
            buf.putShort(0)
            speakerRecords.write(buf.array())
        }

        val termBytes = termRecords.toByteArray()
        val clipBytes = clipRecords.toByteArray()
        val spkBytes = speakerRecords.toByteArray()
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
        headerBuf.putInt(speakers.size)
        headerBuf.putInt(termOff)
        headerBuf.putInt(clipOff)
        headerBuf.putInt(speakerOff)
        headerBuf.putInt(stringOff)
        headerBuf.putInt(blobOff)
        headerBuf.putInt(totalBytes)
        headerBuf.putInt(0)

        termBytes.copyInto(full, termOff)
        clipBytes.copyInto(full, clipOff)
        spkBytes.copyInto(full, speakerOff)
        strBytes.copyInto(full, stringOff)
        audioBlob.copyInto(full, blobOff)

        val src = ByteArraySource(full)
        var crc = src.updateCrc32c(0xFFFFFFFF.toInt(), 0, 60)
        crc = src.updateCrc32c(crc, 64, full.size - 64)
        ByteBuffer.wrap(full, 60, 4)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(VpackCrc32c.finalize(crc).toInt())
        VpackReader.parse(full)
        return full
    }

    private fun buildCatalog(
        language: String,
        coreBytes: ByteArray,
        bloomBytes: ByteArray?,
        numBuckets: Int = 64,
        urlTemplate: String = "v1/$language/b/{bucket_hex}.vpack",
        notices: String? = "v1/$language/THIRD_PARTY_AUDIO_NOTICES.json",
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
                    JSONObject().put("num_buckets", numBuckets).put("url_template", urlTemplate),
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
        if (notices != null) entry.put("notices", notices)
        return JSONObject()
            .put("schema_version", 1)
            .put("cdn_base_url", "https://voices.mambovipi.app")
            .put("languages", JSONArray().put(entry))
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    /**
     * Emits exact 0 silence outside `[activeStartMs, activeEndMs)` and constant `amplitude` inside.
     */
    private class StepOnsetDecoder(
        private val durationMs: Int,
        private val activeStartMs: Int,
        private val activeEndMs: Int,
        private val amplitude: Short = 20_000,
    ) : OpusAudioDecoder {
        override fun decodeToPcm24k(oggOpusBytes: ByteArray): ShortArray {
            OggOpusDecoder.validateCompressedInput(oggOpusBytes, 0, oggOpusBytes.size)
            val total = HumanSpeechStitcher.msToSamples(durationMs)
            val s0 = HumanSpeechStitcher.msToSamples(activeStartMs)
            val s1 = HumanSpeechStitcher.msToSamples(activeEndMs)
            return ShortArray(total) { i -> if (i in s0 until s1) amplitude else 0 }
        }
    }

    @Test
    fun p0_2_broadcastDspV3ShallowAndDeepPreserveOnsetAmplitudeBoundSilenceAndRebaseSpeechMarks() =
        runBlocking {
            val amplitude = 20_000
            val tmp = Files.createTempDirectory("vipi-dspv3-").toFile()
            try {
                val store =
                    PronunciationStoreInstance(
                        noBackupFilesDir = File(tmp, "noBackup"),
                        cacheDir = File(tmp, "cache"),
                        isOfflineOnlyProvider = { true },
                    )
                val speaker =
                    SpeakerSpec(
                        "StudioEs",
                        "commons_studio",
                        "https://commons.wikimedia.org/",
                        VpackLicense.CC_BY_4_0,
                    )
                // Broadcast DSP v3 timing: 100 ms pre-roll, 400 ms speech, 180 ms release tail.
                val v3Core =
                    buildVpack(
                        language = "es",
                        packKind = VpackPackKind.CORE,
                        speakers = listOf(speaker),
                        terms =
                            listOf(
                                TermSpec(
                                    "hola",
                                    0,
                                    durationMs = 680,
                                    vadStartMs = 100,
                                    vadEndMs = 500,
                                ),
                                TermSpec(
                                    "mundo",
                                    0,
                                    durationMs = 680,
                                    vadStartMs = 100,
                                    vadEndMs = 500,
                                ),
                                TermSpec(
                                    "hola mundo",
                                    0,
                                    durationMs = 680,
                                    vadStartMs = 100,
                                    vadEndMs = 500,
                                    isPhrase = true,
                                ),
                            ),
                    )
                store.installCorePackBytes("es", v3Core)

                val decoder =
                    StepOnsetDecoder(
                        durationMs = 680,
                        activeStartMs = 100,
                        activeEndMs = 500,
                        amplitude = amplitude.toShort(),
                    )
                val stitcher = HumanSpeechStitcher(store = store, decoder = decoder)

                // 1. Shallow single-word / whole-phrase path
                val singlePlan = stitcher.planUtterance("hola", "es", hasNeuralTts = true)
                val singleDecision =
                    PronunciationPlaybackCyclePolicy.availableDecisions(singlePlan.capabilities)
                        .first { it.usesWholePhraseClip }
                val shallow = stitcher.synthesize(singlePlan, singleDecision)!!
                val shallowPcm = OggOpusDecoder.pcm16BytesToShorts(shallow.wave.samples)
                val expectedLeadFrames =
                    HumanSpeechStitcher.msToSamples(
                        HumanSpeechStitcher.LEAD_PAD_MS +
                            HumanSpeechStitcher.WHOLE_PHRASE_PRE_PAD_MS
                    )
                val expectedTailFrames =
                    HumanSpeechStitcher.msToSamples(
                        HumanSpeechStitcher.WHOLE_PHRASE_POST_PAD_MS +
                            HumanSpeechStitcher.TAIL_PAD_MS
                    )
                val mark0 = shallow.wave.marks.single()
                assertEquals(
                    "Shallow SpeechMark must be rebased to trimmed onset (37 ms, not 112 ms)",
                    expectedLeadFrames,
                    mark0.frame,
                )
                assertEquals(mark0.frame, shallow.timedWords.single().startFrame)
                assertEquals(
                    "Shallow tail silence must be bounded to 85 ms (not 200 ms)",
                    expectedTailFrames,
                    shallowPcm.size - shallow.timedWords.single().endFrame,
                )
                // Active speech onset at rebased SpeechMark.frame MUST have >= 0.99 unity gain!
                assertTrue(
                    "Shallow onset amplitude must be >= 99% of unity, got ${shallowPcm[mark0.frame]}",
                    shallowPcm[mark0.frame].toInt() >= (amplitude * 0.99).toInt(),
                )
                // Sample right before onset is still quiet room-tone pre-pad (not shifted speech!)
                assertTrue(
                    "Sample before rebased onset must remain room-tone pre-pad, got ${shallowPcm[mark0.frame - 1]}",
                    abs(shallowPcm[mark0.frame - 1].toInt()) < 200,
                )

                // 2. Deep stitched path (`VAD_PRE_PAD_MS = 25 > CROSSFADE_MS = 18`)
                val deepPlan = stitcher.planUtterance("hola mundo", "es", hasNeuralTts = true)
                val deepDecision =
                    PronunciationPlaybackCyclePolicy.availableDecisions(deepPlan.capabilities)
                        .first { it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL }
                val deep = stitcher.synthesize(deepPlan, deepDecision)!!
                val deepPcm = OggOpusDecoder.pcm16BytesToShorts(deep.wave.samples)
                val prePadFrames =
                    HumanSpeechStitcher.msToSamples(HumanSpeechStitcher.VAD_PRE_PAD_MS)
                val activeFrames = HumanSpeechStitcher.msToSamples(400)
                for (tw in deep.timedWords) {
                    val onsetSample = deepPcm[tw.startFrame + prePadFrames].toInt()
                    val offsetSample =
                        deepPcm[tw.startFrame + prePadFrames + activeFrames - 1].toInt()
                    assertTrue(
                        "Deep onset for '${tw.token}' must be >= 99% unity, got $onsetSample",
                        onsetSample >= (amplitude * 0.99).toInt(),
                    )
                    assertTrue(
                        "Deep offset for '${tw.token}' must be >= 99% unity, got $offsetSample",
                        offsetSample >= (amplitude * 0.99).toInt(),
                    )
                }

                // 3. Tight legacy clip (`vadStartMs = 8 ms < CROSSFADE_MS = 18 ms`): asymmetric
                // fade
                // MUST clamp fadeIn to 8 ms so active onset speech is NEVER attenuated!
                val tightCore =
                    buildVpack(
                        language = "fr",
                        packKind = VpackPackKind.CORE,
                        speakers = listOf(speaker),
                        terms =
                            listOf(
                                TermSpec(
                                    "bonjour",
                                    0,
                                    durationMs = 260,
                                    vadStartMs = 8,
                                    vadEndMs = 240,
                                    accent = "fr-FR",
                                ),
                                TermSpec(
                                    "merci",
                                    0,
                                    durationMs = 260,
                                    vadStartMs = 8,
                                    vadEndMs = 240,
                                    accent = "fr-FR",
                                ),
                            ),
                    )
                store.installCorePackBytes("fr", tightCore)
                val tightDecoder =
                    StepOnsetDecoder(
                        durationMs = 260,
                        activeStartMs = 8,
                        activeEndMs = 240,
                        amplitude = amplitude.toShort(),
                    )
                val tightStitcher = HumanSpeechStitcher(store = store, decoder = tightDecoder)
                val tightPlan =
                    tightStitcher.planUtterance("bonjour merci", "fr", hasNeuralTts = true)
                val tightDecision =
                    PronunciationPlaybackCyclePolicy.availableDecisions(tightPlan.capabilities)
                        .first { it.mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL }
                val tightSpeech = tightStitcher.synthesize(tightPlan, tightDecision)!!
                val tightPcm = OggOpusDecoder.pcm16BytesToShorts(tightSpeech.wave.samples)
                val tightOnsetOffset = HumanSpeechStitcher.msToSamples(8)
                for (tw in tightSpeech.timedWords) {
                    val onset = tightPcm[tw.startFrame + tightOnsetOffset].toInt()
                    assertTrue(
                        "Tight clip (vadStartMs=8ms) onset for '${tw.token}' must be >= 99% unity, got $onset",
                        onset >= (amplitude * 0.99).toInt(),
                    )
                }
                // Ultra-tight clip (`vadStartMs = 2 ms`) still preserves 5 ms minimum click-free
                // floor.
                assertEquals(
                    HumanSpeechStitcher.msToSamples(5),
                    HumanSpeechStitcher.boundedFadeSamples(HumanSpeechStitcher.msToSamples(2)),
                )
            } finally {
                tmp.deleteRecursively()
            }
        }

    @Test
    fun p0_1_p1_2_p1_3_attributionDedup1700SpeakersLabelsNormalizedUrlsAndCatalogLedgers() {
        // 1. All corpus source display labels
        assertEquals(
            "Wikimedia Commons",
            NativePronunciationStore.formatPronunciationCorpusSource("commons_studio"),
        )
        assertEquals(
            "Lingua Libre / WikIPA",
            NativePronunciationStore.formatPronunciationCorpusSource("lingualibre_wikipa"),
        )
        assertEquals(
            "Lingua Libre",
            NativePronunciationStore.formatPronunciationCorpusSource("lingualibre"),
        )
        for (wikiSrc in
            listOf(
                "wiktionary_commons",
                "wikipa",
                "wiktionary",
                "wikimedia",
                "wikimedia_commons",
            )) {
            assertEquals(
                "Wiktionary / Wikimedia Commons",
                NativePronunciationStore.formatPronunciationCorpusSource(wikiSrc),
            )
        }
        assertEquals("Shtooka", NativePronunciationStore.formatPronunciationCorpusSource("shtooka"))
        assertEquals(
            "Shtooka",
            NativePronunciationStore.formatPronunciationCorpusSource("shtooka_swac"),
        )
        assertEquals("Tatoeba", NativePronunciationStore.formatPronunciationCorpusSource("tatoeba"))
        assertEquals(
            "Mozilla Common Voice",
            NativePronunciationStore.formatPronunciationCorpusSource("common_voice"),
        )
        assertEquals(
            "Mozilla Common Voice",
            NativePronunciationStore.formatPronunciationCorpusSource("commonvoice"),
        )
        assertEquals(
            "Google FLEURS",
            NativePronunciationStore.formatPronunciationCorpusSource("fleurs"),
        )
        assertEquals(
            "Google FLEURS",
            NativePronunciationStore.formatPronunciationCorpusSource("google_fleurs"),
        )
        assertEquals(
            "Google FLEURS (Word-Extracted)",
            NativePronunciationStore.formatPronunciationCorpusSource(
                "cv_extracted",
                license = VpackLicense.CC_BY_4_0,
            ),
        )
        assertEquals(
            "Google FLEURS (Word-Extracted)",
            NativePronunciationStore.formatPronunciationCorpusSource(
                "cv_extracted",
                license = VpackLicense.PUBLIC_DOMAIN,
                baseUrl = "https://huggingface.co/datasets/google/fleurs",
            ),
        )
        assertEquals(
            "Mozilla Common Voice (Word-Extracted)",
            NativePronunciationStore.formatPronunciationCorpusSource(
                "cv_extracted",
                license = VpackLicense.CC0_1_0,
            ),
        )
        assertEquals(
            "Common Voice / FLEURS (Word-Extracted)",
            NativePronunciationStore.formatPronunciationCorpusSource("cv_extracted"),
        )

        // 2. Real 1,750-speaker Core + overlapping Stage 2 Bucket deduplication & URL normalization
        val tmp = Files.createTempDirectory("vipi-1700-spk-").toFile()
        try {
            val store =
                PronunciationStoreInstance(
                    noBackupFilesDir = File(tmp, "noBackup"),
                    cacheDir = File(tmp, "cache"),
                    isOfflineOnlyProvider = { true },
                )
            val coreSpeakers =
                (0 until 1_750).map { i ->
                    when (i % 4) {
                        0 ->
                            SpeakerSpec(
                                name = "CommonsSpeaker_%04d".format(i),
                                source = "commons_studio",
                                baseUrl = "https://commons.wikimedia.org/wiki/File:",
                                license = VpackLicense.CC_BY_SA_4_0,
                            )
                        1 ->
                            SpeakerSpec(
                                name = "FleursSpeaker_%04d".format(i),
                                source = "cv_extracted",
                                baseUrl = "https://huggingface.co/datasets/google/fleurs",
                                license = VpackLicense.CC_BY_4_0,
                            )
                        2 ->
                            SpeakerSpec(
                                name = "CommonVoiceSpeaker_%04d".format(i),
                                source = "cv_extracted",
                                baseUrl = "https://commonvoice.mozilla.org/",
                                license = VpackLicense.CC0_1_0,
                            )
                        else ->
                            SpeakerSpec(
                                name = "ShtookaSpeaker_%04d".format(i),
                                source = "shtooka_swac",
                                baseUrl = "https://shtooka.net/",
                                license = VpackLicense.CC_BY_2_0_FR,
                            )
                    }
                }
            val corePack =
                buildVpack(
                    language = "es",
                    packKind = VpackPackKind.CORE,
                    speakers = coreSpeakers,
                    terms = listOf(TermSpec("hola", speakerIndex = 0)),
                )
            // Bucket contains 5 overlapping Core speakers (must dedup across CORE + BUCKET!) + 10
            // brand-new bucket-only speakers.
            val bucketSpeakers =
                coreSpeakers.take(5) +
                    (0 until 10).map { j ->
                        SpeakerSpec(
                            name = "BucketOnly_%02d".format(j),
                            source = "lingualibre",
                            baseUrl = "https://lingualibre.org/wiki/File:",
                            license = VpackLicense.CC_BY_4_0,
                        )
                    }
            val bucketPack =
                buildVpack(
                    language = "es",
                    packKind = VpackPackKind.BUCKET,
                    speakers = bucketSpeakers,
                    terms = listOf(TermSpec("madrugada", speakerIndex = 0)),
                )
            store.installCorePackBytes("es", corePack)
            store.putVerifiedBucket("es", "0a", bucketPack)

            val attributions = store.collectAudioAttributions()
            assertEquals(
                "Expected 1,750 core + 10 unique bucket speakers (5 overlaps deduplicated across pack kinds)",
                1_760,
                attributions.size,
            )
            assertTrue(
                "No attribution URL may keep Wikimedia /wiki/File: Bad-title prefix",
                attributions.none { it.baseUrl.contains("/wiki/File:", ignoreCase = true) },
            )
            assertTrue(
                attributions.any {
                    it.speakerName == "CommonsSpeaker_0000" &&
                        it.baseUrl == "https://commons.wikimedia.org/"
                }
            )
            assertTrue(
                attributions.any {
                    it.speakerName == "BucketOnly_00" && it.baseUrl == "https://lingualibre.org/"
                }
            )

            // 3. Grouping & filtering at 1,760 speakers
            val t0 = System.nanoTime()
            val allGroups = filterAndGroupAudioAttributions(attributions, "") { "Spanish" }
            val fleursFiltered =
                filterAndGroupAudioAttributions(attributions, "Google FLEURS (Word-Extracted)") {
                    "Spanish"
                }
            val licenseFiltered =
                filterAndGroupAudioAttributions(attributions, "CC-BY-2.0-FR") { "Spanish" }
            val singleFiltered =
                filterAndGroupAudioAttributions(attributions, "CommonsSpeaker_1748") { "Spanish" }
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
            assertEquals(1, allGroups.size)
            assertEquals(1_760, allGroups.single().speakers.size)
            assertEquals(438, fleursFiltered.single().speakers.size) // indices 1,5,...,1749
            assertEquals(437, licenseFiltered.single().speakers.size) // indices 3,7,...,1747
            assertEquals(1, singleFiltered.single().speakers.size)
            assertEquals(
                "CommonsSpeaker_1748",
                singleFiltered.single().speakers.single().speakerName,
            )
            assertTrue(
                "1,760-speaker filtering must stay fast (< 500 ms), took ${elapsedMs}ms",
                elapsedMs < 500L,
            )

            // 4. Per-language catalog notice link resolution
            val manifest =
                PronunciationCatalogParser.parse(buildCatalog("es", corePack, bloomBytes = null))
            val links = resolveCatalogNoticeLinks(manifest, setOf("es", "fr")) { "Spanish" }
            assertEquals(1, links.size)
            assertEquals(
                "https://voices.mambovipi.app/v1/es/THIRD_PARTY_AUDIO_NOTICES.json",
                links.single().url,
            )
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun p0_3_purgeEpochRefusesStaleInFlightWritesAndCoordinatorCancelsAllOnDeletion() =
        runBlocking {
            val spk =
                SpeakerSpec(
                    "Ana",
                    "lingualibre",
                    "https://lingualibre.org/",
                    VpackLicense.CC_BY_4_0,
                )
            val esCore = buildVpack("es", VpackPackKind.CORE, listOf(spk), listOf(TermSpec("hola")))
            val esBucket =
                buildVpack("es", VpackPackKind.BUCKET, listOf(spk), listOf(TermSpec("madrugada")))
            val esBloom = VpackBloomFilter.build("es", listOf("madrugada"), 1024, 5).encode()
            val bucketCount = 64
            val bucketPath = "/" + VpackBucketKey.bucketPath("es", "madrugada", bucketCount)
            val catalog = buildCatalog("es", esCore, esBloom, numBuckets = bucketCount)

            // 1. In-flight Stage 2 bucket fetch racing with clearTransientCache() MUST refuse to
            // write!
            run {
                val tmp = Files.createTempDirectory("vipi-race-bucket-").toFile()
                val bucketStarted = CountDownLatch(1)
                val releaseBucket = CountDownLatch(1)
                ControlledLoopbackCdn(
                        routes = mapOf(bucketPath to (200 to esBucket)),
                        onRequestStart = { p -> if (p == bucketPath) bucketStarted.countDown() },
                        releaseGateByPath = mapOf(bucketPath to releaseBucket),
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
                                )
                            store.installCorePackBytes("es", esCore)
                            store.installBloomFilterBytes("es", esBloom, bucketCount = bucketCount)

                            val deferred =
                                async(Dispatchers.IO) { store.lookupTerm("es", "madrugada") }
                            assertTrue(bucketStarted.await(3, TimeUnit.SECONDS))
                            store.clearTransientCache(clearInstalledBloom = false)
                            releaseBucket.countDown()

                            val result =
                                try {
                                    deferred.await()
                                } catch (_: CancellationException) {
                                    null
                                }
                            assertNull(
                                "Purged in-flight bucket lookup must not return cached term",
                                result,
                            )
                            assertEquals(0L, store.bucketCacheBytesUsed())
                            assertEquals(0, store.inMemoryBucketReaderCount())
                            val hex = VpackBucketKey.bucketHex("es", "madrugada", bucketCount)
                            assertFalse(store.bucketFile("es", hex).exists())
                        } finally {
                            tmp.deleteRecursively()
                        }
                    }
            }

            // 2. In-flight Bloom rehydration racing with
            // clearTransientCache(clearInstalledBloom=true)
            run {
                val tmp = Files.createTempDirectory("vipi-race-bloom-").toFile()
                val bloomStarted = CountDownLatch(1)
                val releaseBloom = CountDownLatch(1)
                ControlledLoopbackCdn(
                        routes =
                            mapOf(
                                "/v1/catalog-v1.json" to (200 to catalog),
                                "/v1/es/bloom-v1.bin" to (200 to esBloom),
                                bucketPath to (200 to esBucket),
                            ),
                        onRequestStart = { p ->
                            if (p == "/v1/es/bloom-v1.bin") bloomStarted.countDown()
                        },
                        releaseGateByPath = mapOf("/v1/es/bloom-v1.bin" to releaseBloom),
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
                                )
                            store.installCorePackBytes("es", esCore)
                            val deferred =
                                async(Dispatchers.IO) { store.lookupTerm("es", "madrugada") }
                            assertTrue(bloomStarted.await(3, TimeUnit.SECONDS))
                            store.clearTransientCache(clearInstalledBloom = true)
                            releaseBloom.countDown()

                            try {
                                deferred.await()
                            } catch (_: CancellationException) {}
                            assertFalse(
                                "Stale Bloom must not be written after account purge",
                                store.bloomFile("es").exists(),
                            )
                            assertFalse(
                                "Stale meta must not be written after account purge",
                                store.bucketMetaFile("es").exists(),
                            )
                        } finally {
                            tmp.deleteRecursively()
                        }
                    }
            }

            // 3. In-flight Core pack download racing with clearTransientCache(true) AND coordinator
            // cancelAllForAccountDeletion
            run {
                val tmp = Files.createTempDirectory("vipi-race-core-").toFile()
                val coreStarted = CountDownLatch(1)
                val releaseCore = CountDownLatch(1)
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                ControlledLoopbackCdn(
                        routes =
                            mapOf(
                                "/v1/catalog-v1.json" to (200 to catalog),
                                "/v1/es/es-core-v1.vpack" to (200 to esCore),
                                "/v1/es/bloom-v1.bin" to (200 to esBloom),
                            ),
                        onRequestStart = { p ->
                            if (p == "/v1/es/es-core-v1.vpack") coreStarted.countDown()
                        },
                        releaseGateByPath = mapOf("/v1/es/es-core-v1.vpack" to releaseCore),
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
                                )
                            val coord =
                                PronunciationDownloadCoordinator(
                                    storeProvider = { store },
                                    isOfflineOnlyProvider = { false },
                                    canDownloadOnNetworkProvider = { true },
                                    scope = scope,
                                )
                            assertTrue(coord.startCoreDownload("es"))
                            assertTrue(coreStarted.await(3, TimeUnit.SECONDS))
                            coord.cancelAllForAccountDeletion()
                            store.clearTransientCache(clearInstalledBloom = true)
                            releaseCore.countDown()
                            coord.awaitActiveDownload("es")

                            assertEquals(PronunciationPackState.Idle, coord.currentState("es"))
                            assertFalse(store.isCorePackInstalled("es"))
                            assertFalse(store.corePackFile("es").exists())
                            assertFalse(store.bloomFile("es").exists())
                        } finally {
                            scope.cancel()
                            tmp.deleteRecursively()
                        }
                    }
            }

            // 4. Cancellation during Bloom fetch inside downloadCorePackFromCdn MUST rethrow
            // CancellationException
            run {
                val tmp = Files.createTempDirectory("vipi-cancel-bloom-").toFile()
                val bloomStarted = CountDownLatch(1)
                val releaseBloom = CountDownLatch(1)
                ControlledLoopbackCdn(
                        routes =
                            mapOf(
                                "/v1/catalog-v1.json" to (200 to catalog),
                                "/v1/es/es-core-v1.vpack" to (200 to esCore),
                                "/v1/es/bloom-v1.bin" to (200 to esBloom),
                            ),
                        onRequestStart = { p ->
                            if (p == "/v1/es/bloom-v1.bin") bloomStarted.countDown()
                        },
                        releaseGateByPath = mapOf("/v1/es/bloom-v1.bin" to releaseBloom),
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
                                )
                            val job = async(Dispatchers.IO) { store.downloadCorePackFromCdn("es") }
                            assertTrue(bloomStarted.await(3, TimeUnit.SECONDS))
                            job.cancel()
                            releaseBloom.countDown()
                            try {
                                job.await()
                                fail("Expected CancellationException when Bloom fetch is cancelled")
                            } catch (_: CancellationException) {
                                // Expected!
                            }
                        } finally {
                            tmp.deleteRecursively()
                        }
                    }
            }
        }

    @Test
    fun p1_1_p2_1_p2_2_p2_3_p2_5_timeoutsOpusFlagsWebRtcMuteColdStartTemplateAndSchemeCase() =
        runBlocking {
            // P1-1: Large-pack OkHttp timeouts & unified MAX_CORE_PACK_BYTES
            assertEquals(
                PronunciationCatalogParser.MAX_CORE_PACK_BYTES,
                PronunciationCdnClient.MAX_CORE_PACK_BYTES,
            )
            val cdnClient = PronunciationCdnClient()
            assertEquals(45_000, cdnClient.metadataHttpClient.callTimeoutMillis)
            assertEquals(45_000, cdnClient.corePackHttpClient.readTimeoutMillis)
            assertEquals(0, cdnClient.corePackHttpClient.callTimeoutMillis)

            // P2-1: OggOpusDecoder sample-flag translation never leaks MediaExtractor flags into
            // MediaCodec BUFFER_FLAG_END_OF_STREAM (4) or BUFFER_FLAG_CODEC_CONFIG (2)!
            assertEquals(0, OggOpusDecoder.translateExtractorSampleFlags(0))
            assertEquals(
                MediaCodec.BUFFER_FLAG_KEY_FRAME,
                OggOpusDecoder.translateExtractorSampleFlags(MediaExtractor.SAMPLE_FLAG_SYNC),
            )
            assertEquals(
                0,
                OggOpusDecoder.translateExtractorSampleFlags(
                    MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME
                ),
            )
            assertEquals(
                0,
                OggOpusDecoder.translateExtractorSampleFlags(MediaExtractor.SAMPLE_FLAG_ENCRYPTED),
            )
            assertEquals(
                MediaCodec.BUFFER_FLAG_KEY_FRAME,
                OggOpusDecoder.translateExtractorSampleFlags(
                    MediaExtractor.SAMPLE_FLAG_SYNC or
                        MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME or
                        MediaExtractor.SAMPLE_FLAG_ENCRYPTED
                ),
            )

            // P2-2: WebRtcVoiceEngine VoiceCallAudioMuteState preserves focus-loss remote playout
            // mute
            val muteState = VoiceCallAudioMuteState()
            assertFalse(muteState.isMicEnabled)
            assertTrue(muteState.isRemotePlayoutMuted)
            // Answering / outgoing call unmutes both mic and playout
            muteState.reset(answeredOrOutgoing = true)
            assertTrue(muteState.isMicEnabled)
            assertFalse(muteState.isRemotePlayoutMuted)
            // Audio focus loss mutes remote playout
            muteState.callerRemotePlayoutMuted = true
            assertTrue(muteState.isRemotePlayoutMuted)
            // User toggling microphone mute ON then OFF must NOT clear remote playout mute!
            muteState.userMuted = true
            assertFalse(muteState.isMicEnabled)
            assertTrue(muteState.isRemotePlayoutMuted)
            muteState.userMuted = false
            assertTrue(muteState.isMicEnabled)
            assertTrue(muteState.isRemotePlayoutMuted)
            // Focus regain restores remote playout
            muteState.callerRemotePlayoutMuted = false
            assertFalse(muteState.isRemotePlayoutMuted)

            // P2-3: Cold-start url_template persistence in bloom/{lang}-meta.json
            val tmp = Files.createTempDirectory("vipi-cold-tpl-").toFile()
            val spk =
                SpeakerSpec(
                    "Zinou",
                    "lingualibre",
                    "https://lingualibre.org/",
                    VpackLicense.CC_BY_4_0,
                )
            val arCore =
                buildVpack(
                    "ar",
                    VpackPackKind.CORE,
                    listOf(spk),
                    listOf(TermSpec("كتاب", accent = "ar-EG")),
                )
            val arBucket =
                buildVpack(
                    "ar",
                    VpackPackKind.BUCKET,
                    listOf(spk),
                    listOf(TermSpec("نعم", accent = "ar-EG")),
                )
            val arBloom = VpackBloomFilter.build("ar", listOf("نعم"), 1024, 5).encode()
            val customTemplate = "v1/ar/custom-shard/{bucket_hex}.vpack"
            val hex = VpackBucketKey.bucketHex("ar", "نعم", 64)
            val customBucketPath = "/v1/ar/custom-shard/$hex.vpack"
            val catalog =
                buildCatalog(
                    language = "ar",
                    coreBytes = arCore,
                    bloomBytes = arBloom,
                    numBuckets = 64,
                    urlTemplate = customTemplate,
                )
            ControlledLoopbackCdn(
                    routes =
                        mapOf(
                            "/v1/catalog-v1.json" to (200 to catalog),
                            "/v1/ar/ar-core-v1.vpack" to (200 to arCore),
                            "/v1/ar/bloom-v1.bin" to (200 to arBloom),
                            customBucketPath to (200 to arBucket),
                        )
                )
                .use { server ->
                    try {
                        val noBackup = File(tmp, "noBackup")
                        val cache = File(tmp, "cache")
                        val cdn =
                            PronunciationCdnClient(server.baseUrl, allowCleartextLoopback = true)
                        val store1 =
                            PronunciationStoreInstance(
                                noBackupFilesDir = noBackup,
                                cacheDir = cache,
                                cdnClient = cdn,
                            )
                        store1.downloadCorePackFromCdn("ar")
                        val persistedMeta = JSONObject(store1.bucketMetaFile("ar").readText())
                        assertEquals(64, persistedMeta.getInt("bucket_count"))
                        assertEquals(customTemplate, persistedMeta.getString("url_template"))

                        // Cold start: brand-new PronunciationStoreInstance with null cachedCatalog!
                        val coldStore =
                            PronunciationStoreInstance(
                                noBackupFilesDir = noBackup,
                                cacheDir = cache,
                                cdnClient = cdn,
                            )
                        assertNull(coldStore.cachedCatalogSnapshot())
                        val coldHit = coldStore.lookupTerm("ar", "نَعَم")
                        assertNotNull(
                            "Cold-start lookup must resolve using persisted url_template",
                            coldHit,
                        )
                        assertEquals("نعم", coldHit!!.term.canonicalKey)
                        assertTrue(
                            "Expected request to custom template $customBucketPath, got ${server.requestPaths}",
                            customBucketPath in server.requestPaths,
                        )
                    } finally {
                        tmp.deleteRecursively()
                    }
                }

            // P2-5: Case-insensitive mailto: and tel: scheme matching
            assertTrue(isAllowedExternalSchemeUri("mailto:hello@example.com"))
            assertTrue(isAllowedExternalSchemeUri("MAILTO:HELLO@EXAMPLE.COM"))
            assertTrue(isAllowedExternalSchemeUri("MailTo:support@mambovipi.app"))
            assertTrue(isAllowedExternalSchemeUri("tel:+15551234567"))
            assertTrue(isAllowedExternalSchemeUri("TEL:911"))
            assertTrue(isAllowedExternalSchemeUri("Tel:+441234567890"))
            assertFalse(isAllowedExternalSchemeUri("javascript:alert(1)"))
            assertFalse(isAllowedExternalSchemeUri("intent://scan/#Intent;end"))
            assertFalse(isAllowedExternalSchemeUri("file:///etc/passwd"))
            assertFalse(isAllowedExternalSchemeUri("https://example.com"))
        }
}
