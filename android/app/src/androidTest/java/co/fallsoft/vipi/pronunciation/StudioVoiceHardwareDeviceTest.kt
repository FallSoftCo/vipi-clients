package co.fallsoft.vipi.pronunciation

import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.immersion.HumanPronunciationBridge
import co.fallsoft.vipi.immersion.HumanSpeechStitcher
import co.fallsoft.vipi.immersion.OggOpusDecoder
import co.fallsoft.vipi.immersion.PronunciationCdnClient
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.immersion.StudioPhrasesStore
import co.fallsoft.vipi.immersion.StudioVoiceLabel
import co.fallsoft.vipi.immersion.StudioVoiceStore
import co.fallsoft.vipi.speech.PcmSpeechPlayer
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical arm64 (`Pixel 6`) hardware verification for Vipi's disjoint Studio Voice (`studio-v1/`,
 * `.vpack` v2, `license_id = 7`) pronunciation subsystem:
 * 1. Real loopback HTTP `studio-v1/catalog-v1.json` + `.vpack` v2 download, zero auth/cookie/
 *    `X-Vipi-*` headers, strict human/studio cross-isolation, disjoint disk directories, real
 *    `MediaCodec("audio/opus")` arm64 decode to non-silent 24 kHz PCM, and full account erasure.
 * 2. Real mixed Human (v1) + Studio Voice (v2) `HumanPronunciationBridge` cycling, honest `"Studio
 *    Voice"` badges, `HumanSpeechStitcher` arm64 stitching, CC-attribution exclusion, and real
 *    `PcmSpeechPlayer` (`AudioTrack`) playback at `1.0x` and `0.78x` `PlaybackParams`.
 * 3. Live production CDN probe against `https://voices.mambovipi.app/studio-v1/catalog-v1.json`:
 *    downloads & hardware-decodes a real published Studio Voice pack if HTTP 200, or verifies clean
 *    non-fatal 404 resilience while the CDN upload is still in flight.
 */
@RunWith(AndroidJUnit4::class)
class StudioVoiceHardwareDeviceTest {

    private data class CapturedRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
    )

    private class StudioLoopbackServer(private val routes: Map<String, Pair<Int, ByteArray>>) :
        AutoCloseable {
        private val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val requests = CopyOnWriteArrayList<CapturedRequest>()
        val baseUrl: String
            get() = "http://127.0.0.1:${server.localPort}"

        private val worker =
            thread(start = true, isDaemon = true, name = "pixel6-studio-loopback") {
                while (running.get()) {
                    val socket =
                        try {
                            server.accept()
                        } catch (_: Exception) {
                            break
                        }
                    thread(start = true, isDaemon = true, name = "pixel6-studio-req") {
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
                                val (status, body) =
                                    routes[path] ?: (404 to "Not found".toByteArray(Charsets.UTF_8))
                                val statusText = if (status == 200) "OK" else "Not Found"
                                val out = s.getOutputStream()
                                val respHead =
                                    "HTTP/1.1 $status $statusText\r\n" +
                                        "Content-Length: ${body.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                out.write(respHead.toByteArray(Charsets.US_ASCII))
                                out.write(body)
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

    private fun loadRealOpusAudioClips(): Map<String, ByteArray> {
        val inst = InstrumentationRegistry.getInstrumentation()
        val text =
            inst.context.assets.open("pronunciation-vectors-v1.json").bufferedReader().use {
                it.readText()
            }
        val vectors = JSONObject(text)
        val arr = vectors.getJSONArray("vpack_valid_fixtures")
        var esHex: String? = null
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.getString("name") == "es_core_two_accents") {
                esHex = obj.getString("vpack_hex")
                break
            }
        }
        assertNotNull("Missing es_core_two_accents fixture", esHex)
        val raw = hexToBytes(esHex!!)
        val reader = VpackReader.parse(raw)
        val keys = listOf("cómo estás", "cómo", "estás", "cafetería")
        return keys.associateWith { key ->
            val term = reader.lookup(key)!!
            reader.readClipAudio(term.clips.first())
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun buildStudioVpackWithRealOpus(
        language: String,
        packKind: VpackPackKind,
        entries: Map<String, ByteArray>,
        accents: List<String>,
        version: Int = 2,
        licenseId: Int = VpackLicense.STUDIO_VOICE.id,
    ): ByteArray {
        require(accents.isNotEmpty())
        val stringPool = ByteArrayOutputStream()
        val stringOffsets = HashMap<String, Pair<Int, Int>>()
        fun intern(s: String): Pair<Int, Int> =
            stringOffsets.getOrPut(s) {
                val raw = s.toByteArray(Charsets.UTF_8)
                val off = stringPool.size()
                stringPool.write(raw)
                off to raw.size
            }

        val sourceLabel =
            if (licenseId == VpackLicense.STUDIO_VOICE.id) "gemini_3_8_flash_tts" else "lingualibre"
        val (srcOff, srcLen) = intern(sourceLabel)
        val (urlOff, urlLen) = intern("https://mambovipi.app")
        val (slugOff, slugLen) = intern(sourceLabel)

        val speakerRecords = ByteArrayOutputStream()
        for (idx in accents.indices) {
            val (nameOff, nameLen) = intern("StudioVoice_${language}_$idx")
            val spk = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            spk.putInt(nameOff)
            spk.putInt(srcOff)
            spk.putInt(urlOff)
            spk.putShort(nameLen.toShort())
            spk.putShort(srcLen.toShort())
            spk.putShort(urlLen.toShort())
            spk.putShort(160)
            spk.put(licenseId.toByte())
            spk.put(1)
            spk.putShort(0)
            speakerRecords.write(spk.array())
        }

        data class TermItem(val key: String, val hash: ULong, val audio: ByteArray)

        val sorted =
            entries
                .map { (k, audio) -> TermItem(k, VpackBucketKey.termKeyHash64(language, k), audio) }
                .sortedWith(compareBy<TermItem> { it.hash }.thenBy { it.key })

        val termRecords = ByteArrayOutputStream()
        val clipRecords = ByteArrayOutputStream()
        val blobBytes = ByteArrayOutputStream()
        var clipCursor = 0

        for (item in sorted) {
            val (keyOff, keyLen) = intern(item.key)
            val termBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            termBuf.putLong(item.hash.toLong())
            termBuf.putInt(keyOff)
            termBuf.putShort(keyLen.toShort())
            termBuf.putShort(accents.size.toShort())
            termBuf.putInt(clipCursor)
            termBuf.putInt(0)
            termBuf.putShort(0)
            termBuf.putShort(VpackTerm.TERM_FLAG_SURFACE.toShort())
            termBuf.putInt(0)
            termRecords.write(termBuf.array())

            val isPhrase = item.key.contains(' ')
            for ((spkIdx, accent) in accents.withIndex()) {
                val audioRelOff = blobBytes.size()
                blobBytes.write(item.audio)
                val clipBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
                clipBuf.putInt(audioRelOff)
                clipBuf.putInt(item.audio.size)
                clipBuf.putInt(slugOff)
                clipBuf.putShort(spkIdx.toShort())
                clipBuf.putShort(420)
                clipBuf.putShort(15)
                clipBuf.putShort(400)
                clipBuf.putShort((-4096).toShort())
                clipBuf.putShort(160)
                clipBuf.put(slugLen.toByte())
                var flags = VpackClip.CLIP_FLAG_STUDIO
                if (spkIdx == 0) flags = flags or VpackClip.CLIP_FLAG_ANCHOR
                if (isPhrase) flags = flags or VpackClip.CLIP_FLAG_PHRASE
                clipBuf.put(flags.toByte())
                val accentRaw = accent.toByteArray(Charsets.US_ASCII)
                val paddedAccent = ByteArray(6)
                accentRaw.copyInto(paddedAccent, 0, 0, minOf(6, accentRaw.size))
                clipBuf.put(paddedAccent)
                clipRecords.write(clipBuf.array())
                clipCursor += 1
            }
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
        val header = ByteBuffer.wrap(full, 0, 64).order(ByteOrder.LITTLE_ENDIAN)
        header.put(byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A))
        header.putShort(version.toShort())
        header.putShort(packKind.wireValue.toShort())
        val langRaw = language.toByteArray(Charsets.US_ASCII)
        val paddedLang = ByteArray(8)
        langRaw.copyInto(paddedLang, 0, 0, minOf(8, langRaw.size))
        header.put(paddedLang)
        header.putInt(1)
        header.putInt(sorted.size)
        header.putInt(clipCursor)
        header.putInt(accents.size)
        header.putInt(termOff)
        header.putInt(clipOff)
        header.putInt(speakerOff)
        header.putInt(stringOff)
        header.putInt(blobOff)
        header.putInt(totalBytes)
        header.putInt(0)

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
        return full
    }

    private fun assertNonSilentPcmWave24k(label: String, wave: co.fallsoft.vipi.speech.PcmWave) {
        val shorts = ShortArray(wave.samples.size / 2)
        ByteBuffer.wrap(wave.samples).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
        assertNonSilentPcm24k(label, shorts)
    }

    private fun assertNonSilentPcm24k(label: String, pcm24k: ShortArray) {
        assertTrue("Decoded PCM too short for $label (${pcm24k.size})", pcm24k.size >= 480)
        assertTrue(
            "Decoded PCM exceeded 24 kHz cap for $label",
            pcm24k.size <= OggOpusDecoder.MAX_OUTPUT_SAMPLES_24K,
        )
        var sumSq = 0.0
        var peak = 0
        for (sample in pcm24k) {
            val v = sample.toInt()
            sumSq += v.toDouble() * v.toDouble()
            val a = abs(v)
            if (a > peak) peak = a
        }
        val rms = sqrt(sumSq / pcm24k.size.toDouble())
        val rmsDbfs = 20.0 * log10(maxOf(rms / 32768.0, 1e-9))
        assertTrue(
            "Decoded PCM silent for $label (peak=$peak, rmsDbfs=$rmsDbfs)",
            peak > 300 && rmsDbfs > -60.0,
        )
        Log.i(
            TAG,
            "STUDIO_HW_PCM label=$label samples=${pcm24k.size} peak=$peak rmsDbfs=${"%.1f".format(rmsDbfs)}",
        )
    }

    @Test
    fun studioVoiceLoopbackCdnCrossIsolationHardwareOpusDecodeAndErasure(): Unit = runBlocking {
        assertTrue(
            "Expected arm64-v8a hardware device, got ${Build.SUPPORTED_ABIS.joinToString()}",
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" },
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val realOpus = loadRealOpusAudioClips()
        val studioCoreBytes =
            buildStudioVpackWithRealOpus(
                language = "es",
                packKind = VpackPackKind.CORE,
                entries = mapOf("cafetería" to realOpus["cafetería"]!!),
                accents = listOf("es-419", "es-ES"),
            )
        val humanV1Bytes =
            PronunciationHardwareTestFixtures.buildVpack(
                language = "es",
                packKind = VpackPackKind.CORE,
                terms = listOf("cafetería"),
                audioBytes = realOpus["cafetería"]!!,
                accent = "es-MX",
            )
        val coreSha = PronunciationCdnClient.sha256Hex(studioCoreBytes)
        val coreRelPath = "studio-v1/es/es-core-v1-${coreSha.take(8)}.vpack"

        val catalogObj =
            JSONObject()
                .put("schema_version", 1)
                .put("pack_kind", "studio_tts")
                .put("vpack_version", 2)
                .put("source_id", "gemini_3_8_flash_tts")
                .put("license_id", VpackLicense.STUDIO_VOICE.id)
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
                                        .put("path", coreRelPath)
                                        .put("bytes", studioCoreBytes.size)
                                        .put("sha256", coreSha)
                                        .put("terms", 1)
                                        .put("clips", 2)
                                        .put("speakers", 2),
                                )
                                .put(
                                    "buckets",
                                    JSONObject()
                                        .put("num_buckets", 64)
                                        .put("url_template", "studio-v1/es/b/{bucket_hex}.vpack"),
                                )
                        ),
                )

        val workRoot = File(context.cacheDir, "studio-hw-${UUID.randomUUID()}").apply { mkdirs() }
        val noBackup = File(workRoot, "noBackup").apply { mkdirs() }
        val cache = File(workRoot, "cache").apply { mkdirs() }
        val server =
            StudioLoopbackServer(
                routes =
                    mapOf(
                        "/studio-v1/catalog-v1.json" to
                            (200 to
                                catalogObj
                                    .put("cdn_base_url", "https://voices.mambovipi.app")
                                    .toString()
                                    .toByteArray(Charsets.UTF_8)),
                        "/$coreRelPath" to (200 to studioCoreBytes),
                    )
            )
        try {
            val studioClient =
                PronunciationCdnClient.studio(
                    baseUrl = server.baseUrl,
                    allowCleartextLoopback = true,
                )
            val humanClientOnStudio =
                PronunciationCdnClient(
                    baseUrl = server.baseUrl,
                    allowCleartextLoopback = true,
                    catalogPath = "studio-v1/catalog-v1.json",
                    allowStudio = false,
                )

            // Cross-isolation: human client MUST refuse studio catalog; v1 parser MUST refuse v2;
            // studio parser MUST refuse v1.
            try {
                humanClientOnStudio.fetchCatalog()
                fail("Human PronunciationCdnClient must reject studio_tts catalog")
            } catch (_: Exception) {
                // Expected refusal
            }
            try {
                VpackReader.parse(studioCoreBytes)
                fail("Human VpackReader must reject .vpack v2 / license_id=7")
            } catch (_: Exception) {
                // Expected refusal
            }
            try {
                VpackReader.parseStudio(humanV1Bytes)
                fail("Studio VpackReader must reject human .vpack v1 / CC-BY")
            } catch (_: Exception) {
                // Expected refusal
            }

            val studioStore =
                StudioVoiceStore.create(
                    noBackupFilesDir = noBackup,
                    cacheDir = cache,
                    cdnClient = studioClient,
                )
            val manifest = studioStore.getCatalog(forceRefresh = true)
            assertTrue("Expected studio catalog", manifest.isStudioCatalog)
            val entry =
                assertNotNull("Missing es entry", manifest.entry("es")).let {
                    manifest.entry("es")!!
                }
            val targetFile = studioStore.corePackFile("es")
            assertTrue(targetFile.path.contains(StudioVoiceStore.CORE_DIR_NAME))
            assertFalse(targetFile.path.contains("/${PronunciationStoreInstance.CORE_DIR_NAME}/"))

            val reader =
                studioClient.downloadVerifiedCorePack(
                    language = "es",
                    spec = entry.corePack,
                    targetFile = targetFile,
                )
            assertTrue("Expected Studio Voice vpack reader", reader.isStudioPack)
            assertEquals(2, reader.header.version)

            // Verify zero identity headers on every Studio Voice CDN HTTP request
            assertTrue("Expected at least 2 loopback CDN requests", server.requests.size >= 2)
            for (req in server.requests) {
                for (name in req.headers.keys) {
                    val lower = name.lowercase()
                    assertFalse(
                        "Unexpected Authorization header on studio CDN",
                        lower == "authorization",
                    )
                    assertFalse("Unexpected Cookie header on studio CDN", lower == "cookie")
                    assertFalse(
                        "Unexpected X-Vipi header on studio CDN",
                        lower.startsWith("x-vipi"),
                    )
                }
            }

            // Real arm64 Pixel 6 MediaCodec("audio/opus") decode of downloaded Studio Voice clip
            val term = reader.lookup("cafetería")!!
            assertEquals(2, term.clips.size)
            val opusBytes = reader.readClipAudio(term.clips.first())
            val t0 = SystemClock.elapsedRealtimeNanos()
            val pcm24k = OggOpusDecoder.decodeToPcm24k(opusBytes)
            val decodeMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000.0
            assertNonSilentPcm24k("studio:cafetería", pcm24k)
            Log.i(
                TAG,
                "STUDIO_HW_OPUS_DECODE bytes=${opusBytes.size} decodeMs=${"%.2f".format(decodeMs)}",
            )

            // Full erasure via StudioVoiceStore.clearForAccountDeletion on real app context
            val appStudio = StudioVoiceStore.instance(context)
            appStudio.installCorePackBytes("es", studioCoreBytes)
            val appCoreFile = appStudio.corePackFile("es")
            assertTrue("Installed studio core file must exist before erasure", appCoreFile.exists())
            StudioVoiceStore.clearForAccountDeletion(context)
            assertFalse("Studio core file must be erased on account deletion", appCoreFile.exists())
        } finally {
            server.close()
            workRoot.deleteRecursively()
        }
    }

    @Test
    fun mixedHumanAndStudioVoiceStitchingCyclingHonestLabelsAndHardwarePlayback(): Unit =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val realOpus = loadRealOpusAudioClips()
            val workRoot =
                File(context.cacheDir, "studio-mix-${UUID.randomUUID()}").apply { mkdirs() }
            val noBackup = File(workRoot, "noBackup").apply { mkdirs() }
            val cache = File(workRoot, "cache").apply { mkdirs() }
            try {
                val studioStore =
                    StudioVoiceStore.create(
                        noBackupFilesDir = noBackup,
                        cacheDir = cache,
                        cdnClient =
                            PronunciationCdnClient.studio(
                                baseUrl = "http://127.0.0.1:1",
                                allowCleartextLoopback = true,
                            ),
                    )
                val humanStore =
                    PronunciationStoreInstance(
                        noBackupFilesDir = noBackup,
                        cacheDir = cache,
                        cdnClient =
                            PronunciationCdnClient(
                                baseUrl = "http://127.0.0.1:1",
                                allowCleartextLoopback = true,
                            ),
                        companionStudioStore = studioStore,
                    )

                val humanEsBytes =
                    PronunciationHardwareTestFixtures.buildVpack(
                        language = "es",
                        packKind = VpackPackKind.CORE,
                        terms = listOf("cómo", "estás", "cafetería"),
                        audioBytes = realOpus["cafetería"]!!,
                        accent = "es-MX",
                        speakerName = "HumanSpeakerMX",
                    )
                val studioEsBytes =
                    buildStudioVpackWithRealOpus(
                        language = "es",
                        packKind = VpackPackKind.CORE,
                        entries =
                            mapOf(
                                "cómo estás" to realOpus["cómo estás"]!!,
                                "cómo" to realOpus["cómo"]!!,
                                "estás" to realOpus["estás"]!!,
                                "cafetería" to realOpus["cafetería"]!!,
                            ),
                        accents = listOf("es-419", "es-ES"),
                    )
                val studioAfBytes =
                    buildStudioVpackWithRealOpus(
                        language = "af",
                        packKind = VpackPackKind.CORE,
                        entries = mapOf("dankie" to realOpus["cafetería"]!!),
                        accents = listOf("af", "af"),
                    )

                humanStore.installCorePackBytes("es", humanEsBytes)
                studioStore.installCorePackBytes("es", studioEsBytes)
                studioStore.installCorePackBytes("af", studioAfBytes)

                // Audio Credits attribution ledger MUST NEVER include Studio Voice (license_id = 7)
                val attributions = humanStore.collectAudioAttributions()
                assertTrue(
                    "Expected open-licensed human speaker attribution",
                    attributions.isNotEmpty(),
                )
                assertFalse(
                    "Studio Voice must never appear in CC open-license attributions",
                    attributions.any { it.license == VpackLicense.STUDIO_VOICE },
                )

                // Verify multi-tap cycle on shared term ("cafetería"):
                // Human -> Human Slow -> Studio Voice (es-419) -> Studio Voice Slow (es-ES)
                var nowMs = 80_000L
                val bridge =
                    HumanPronunciationBridge(
                        store = humanStore,
                        decoder = OggOpusDecoder,
                        clockMs = { nowMs },
                    )
                val target = "hw-studio-msg\u0000cafetería"
                val t1 =
                    bridge.planNextTap(
                        context,
                        target,
                        listOf("cafetería"),
                        "es",
                        allowNetwork = false,
                    )!!
                assertEquals(
                    PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                    t1.decision.cycleDecision.mode,
                )
                assertTrue(t1.decision.isHumanMode)
                bridge.onPlaybackEnded(target)
                nowMs += 300L

                val t2 =
                    bridge.planNextTap(
                        context,
                        target,
                        listOf("cafetería"),
                        "es",
                        allowNetwork = false,
                    )!!
                assertEquals(PronunciationPlaybackMode.HUMAN_SLOW, t2.decision.cycleDecision.mode)
                bridge.onPlaybackEnded(target)
                nowMs += 300L

                val t3 =
                    bridge.planNextTap(
                        context,
                        target,
                        listOf("cafetería"),
                        "es",
                        allowNetwork = false,
                    )!!
                assertEquals(
                    PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                    t3.decision.cycleDecision.mode,
                )
                assertFalse(
                    "Studio Voice must never report isHumanMode=true",
                    t3.decision.isHumanMode,
                )
                assertTrue(t3.decision.isRecordedMode)
                assertEquals(
                    StudioVoiceLabel.format(accent = "es-419", slow = false),
                    t3.decision.label,
                )
                bridge.onPlaybackEnded(target)
                nowMs += 300L

                val t4 =
                    bridge.planNextTap(
                        context,
                        target,
                        listOf("cafetería"),
                        "es",
                        allowNetwork = false,
                    )!!
                assertEquals(
                    PronunciationPlaybackMode.STUDIO_VOICE_SLOW,
                    t4.decision.cycleDecision.mode,
                )
                assertEquals(0.78f, t4.decision.playbackRate, 0.001f)
                assertEquals(
                    StudioVoiceLabel.format(accent = "es-ES", slow = true),
                    t4.decision.label,
                )

                // Studio-only expansion word (`af`: "dankie") starts directly on Studio Voice
                val afTap =
                    bridge.planNextTap(
                        context,
                        "hw-af\u0000dankie",
                        listOf("dankie"),
                        "af",
                        allowNetwork = false,
                    )!!
                assertEquals(
                    PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                    afTap.decision.cycleDecision.mode,
                )
                assertEquals("Studio Voice", afTap.decision.label)

                // Stitch real decoded Pixel 6 Studio Voice Opus clips + play through real
                // AudioTrack
                val stitcher = HumanSpeechStitcher(store = humanStore, decoder = OggOpusDecoder)
                val plan =
                    stitcher.planUtterance(
                        "cómo estás",
                        "es",
                        hasNeuralTts = true,
                        allowNetwork = false,
                    )
                val studioNormalDecision =
                    PronunciationPlaybackCyclePolicy.availableDecisions(plan.capabilities).first {
                        it.mode == PronunciationPlaybackMode.STUDIO_VOICE_NORMAL
                    }
                val studioSlowDecision =
                    PronunciationPlaybackCyclePolicy.availableDecisions(plan.capabilities).first {
                        it.mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW
                    }

                val stitchedNormal =
                    stitcher.synthesize(plan, studioNormalDecision) { _, _ -> null }
                assertNotNull("Expected stitched Studio Voice normal PCM", stitchedNormal)
                assertTrue("Expected studioWordCount >= 1", stitchedNormal!!.studioWordCount >= 1)
                assertEquals(0, stitchedNormal.humanWordCount)
                assertNonSilentPcmWave24k("stitched:studio:normal", stitchedNormal.wave)

                val stitchedSlow = stitcher.synthesize(plan, studioSlowDecision) { _, _ -> null }
                assertNotNull("Expected stitched Studio Voice slow PCM", stitchedSlow)
                assertTrue("Expected studioWordCount >= 1", stitchedSlow!!.studioWordCount >= 1)
                assertNonSilentPcmWave24k("stitched:studio:slow", stitchedSlow.wave)

                val attrs =
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                withContext(Dispatchers.IO) {
                    PcmSpeechPlayer(24_000, 1, attrs, playbackSpeed = 1.0f).use { player ->
                        var started = false
                        player.append(stitchedNormal.wave) { started = true }
                        assertTrue(
                            "Pixel 6 AudioTrack must start Studio Voice 1.0x playback",
                            started,
                        )
                        player.finish()
                        assertTrue(
                            "AudioTrack must advance frames for Studio Voice",
                            player.playedFrames > 0L,
                        )
                    }
                    PcmSpeechPlayer(24_000, 1, attrs, playbackSpeed = 0.78f).use { slowPlayer ->
                        assertTrue(
                            "Pixel 6 AudioTrack must apply 0.78x PlaybackParams for Studio Voice Slow",
                            slowPlayer.playbackParamsApplied,
                        )
                        slowPlayer.append(stitchedSlow.wave) {}
                        slowPlayer.finish()
                        assertTrue(
                            "AudioTrack must advance frames for Studio Voice Slow",
                            slowPlayer.playedFrames > 0L,
                        )
                    }
                }
            } finally {
                workRoot.deleteRecursively()
            }
        }

    @Test
    fun liveProductionStudioCdnProbeOrDownloadAndHardwareDecode(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val workDir =
            File(context.cacheDir, "live-studio-cdn-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val client = PronunciationCdnClient.studio()
            val catalog =
                try {
                    client.fetchCatalog()
                } catch (ex: Exception) {
                    val msg = ex.message.orEmpty()
                    if (msg.contains("404") || msg.contains("missing", ignoreCase = true)) {
                        Log.i(
                            TAG,
                            "VIPI_STUDIO_LIVE_CDN platform=android status=404_upload_in_progress msg=$msg",
                        )
                        // Verify background download handles 404 gracefully without throwing.
                        StudioVoiceStore.startBackgroundCoreDownload(
                            context,
                            "es",
                            allowCellular = true,
                        )
                        return@runBlocking
                    }
                    throw ex
                }

            assertTrue("Live studio catalog must set isStudioCatalog=true", catalog.isStudioCatalog)
            assertTrue(
                "Expected >= 65 languages in live studio catalog, got ${catalog.orderedLanguages.size}",
                catalog.orderedLanguages.size >= 65,
            )

            // Live human v1/ catalog must remain 100% untouched and strictly non-studio.
            val humanClient = PronunciationCdnClient()
            val humanCatalog = humanClient.fetchCatalog()
            assertFalse("Live human v1/ catalog must not be studio", humanCatalog.isStudioCatalog)
            assertTrue(
                "Expected >= 65 languages in live human catalog, got ${humanCatalog.orderedLanguages.size}",
                humanCatalog.orderedLanguages.size >= 65,
            )

            // Verify multi-language live studio-v1 Core + VBF1 Bloom + Stage 2 bucket + accent6 +
            // human-reader cross-rejection + arm64 MediaCodec Opus decode.
            val targets =
                listOf(
                    "af" to setOf("af"),
                    "ar" to setOf("ar-001", "ar-EG"),
                    "en" to setOf("en-AU", "en-GB", "en-IN", "en-US"),
                    "es" to setOf("es-419", "es-ES"),
                )
            var liveStudioEsBytes: ByteArray? = null
            var liveStudioEsReader: VpackReader? = null
            var liveStudioEsBucketMultiAccentWord: String? = null

            for ((lang, requiredAccents) in targets) {
                val entry =
                    catalog.entry(lang)
                        ?: error("Missing language '$lang' in live studio-v1 catalog")
                val coreFile = File(workDir, "$lang-studio-core-v1.vpack")
                val coreReader =
                    client.downloadVerifiedCorePack(
                        language = lang,
                        spec = entry.corePack,
                        targetFile = coreFile,
                    )
                assertTrue("Live $lang core pack must be Studio Voice v2", coreReader.isStudioPack)
                assertEquals(VpackPackKind.CORE, coreReader.header.packKind)
                val coreBytes = coreFile.readBytes()
                assertFailsWithVpackError("human reader must reject live studio-v1/$lang core") {
                    VpackReader.parse(coreBytes)
                }

                val bloomSpec =
                    entry.bloom ?: error("Missing VBF1 bloom entry for live studio-v1/$lang")
                val bloomBytes = client.fetchBloomFilter(bloomSpec)
                val bloom = VpackBloomFilter.parse(bloomBytes)

                val bucketHex =
                    when {
                        entry.buckets.numBuckets <= 256 -> "00"
                        entry.buckets.numBuckets <= 4096 -> "000"
                        else -> "0000"
                    }
                val bucketBytes =
                    client.fetchBucket(
                        language = lang,
                        bucketHex = bucketHex,
                        bucketsSpec = entry.buckets,
                    ) ?: error("Missing live bucket $bucketHex for studio-v1/$lang")
                val bucketReader = VpackReader.parseStudio(bucketBytes)
                assertTrue("Live $lang bucket must be Studio Voice v2", bucketReader.isStudioPack)
                assertEquals(VpackPackKind.BUCKET, bucketReader.header.packKind)
                assertFailsWithVpackError("human reader must reject live studio-v1/$lang bucket") {
                    VpackReader.parse(bucketBytes)
                }

                val observedAccents = linkedSetOf<String>()
                var decodedClip = false
                val bucketTermKeys = extractTermKeys(bucketBytes, bucketReader, limit = 60)
                assertTrue(
                    "Expected non-empty bucket $bucketHex for $lang",
                    bucketTermKeys.isNotEmpty(),
                )
                val firstBucketKey = bucketTermKeys.first()
                assertTrue(
                    "Live VBF1 bloom for $lang must report mightContain=true for bucket term '$firstBucketKey'",
                    bloom.mightContain(lang, firstBucketKey),
                )
                for (key in bucketTermKeys) {
                    val term = bucketReader.lookup(key) ?: continue
                    for (clip in term.clips) {
                        assertEquals(
                            VpackLicense.STUDIO_VOICE,
                            bucketReader.speakerFor(clip).license,
                        )
                        if (clip.accentCode.isNotEmpty()) observedAccents += clip.accentCode
                        if (!decodedClip) {
                            val pcm24k =
                                OggOpusDecoder.decodeToPcm24k(bucketReader.readClipAudio(clip))
                            assertNonSilentPcm24k(
                                "live_studio:$lang:$key:${clip.accentCode}",
                                pcm24k,
                            )
                            decodedClip = true
                        }
                    }
                }
                assertTrue("Expected decoded live clip for $lang", decodedClip)
                for (reqAccent in requiredAccents) {
                    assertTrue(
                        "Expected accent '$reqAccent' in live studio-v1/$lang bucket $bucketHex, saw $observedAccents",
                        reqAccent in observedAccents,
                    )
                }
                Log.i(
                    TAG,
                    "VIPI_STUDIO_LIVE_CDN platform=android status=200 lang=$lang " +
                        "coreTerms=${coreReader.header.termCount} coreClips=${coreReader.header.clipCount} " +
                        "bucket=$bucketHex bucketTerms=${bucketReader.header.termCount} " +
                        "bloomBytes=${bloomBytes.size} accents=${observedAccents.sorted()}",
                )
                if (lang == "es") {
                    liveStudioEsBytes = coreBytes
                    liveStudioEsReader = coreReader
                    liveStudioEsBucketMultiAccentWord = bucketTermKeys.firstOrNull { key ->
                        if (coreReader.lookup(key) != null) return@firstOrNull false
                        val bTerm = bucketReader.lookup(key) ?: return@firstOrNull false
                        val accents =
                            bTerm.clips.map { it.accentCode }.filter { it.isNotEmpty() }.toSet()
                        "es-419" in accents && "es-ES" in accents
                    }
                }
            }

            // Live Human (v1/es) + Studio (studio-v1/es) coexistence, Stage 2 live bucket regional
            // accent rotation, Open Licenses exclusion of license_id=7, and Studio Voice erasure.
            val humanEsEntry =
                humanCatalog.entry("es") ?: error("Missing 'es' in live human v1 catalog")
            val humanEsFile = File(workDir, "es-human-core-v1.vpack")
            val humanEsReader =
                humanClient.downloadVerifiedCorePack(
                    language = "es",
                    spec = humanEsEntry.corePack,
                    targetFile = humanEsFile,
                )
            assertFalse("Live human v1/es pack must not be studio", humanEsReader.isStudioPack)
            val humanEsBytes = humanEsFile.readBytes()
            val studioEsBytes = checkNotNull(liveStudioEsBytes)
            val studioEsReader = checkNotNull(liveStudioEsReader)
            val bucketWord =
                checkNotNull(liveStudioEsBucketMultiAccentWord) {
                    "Expected at least one non-core word in live studio-v1/es bucket with both es-419 & es-ES"
                }

            val sharedWord =
                extractTermKeys(humanEsBytes, humanEsReader, limit = 500).firstOrNull { key ->
                    studioEsReader.lookup(key) != null
                }
                    ?: error(
                        "Expected at least one shared Spanish word across live v1/es & studio-v1/es core packs"
                    )

            val noBackup = File(workDir, "live-noBackup").apply { mkdirs() }
            val cache = File(workDir, "live-cache").apply { mkdirs() }
            val studioStore =
                StudioVoiceStore.create(
                    noBackupFilesDir = noBackup,
                    cacheDir = cache,
                    cdnClient = client,
                )
            val humanStore =
                PronunciationStoreInstance(
                    noBackupFilesDir = noBackup,
                    cacheDir = cache,
                    cdnClient = humanClient,
                    companionStudioStore = studioStore,
                )
            humanStore.installCorePackBytes("es", humanEsBytes)
            studioStore.installCorePackBytes("es", studioEsBytes)

            val credits = humanStore.collectAudioAttributions()
            assertTrue(
                "Live human v1/es must produce open-license attributions",
                credits.isNotEmpty(),
            )
            assertFalse(
                "Live Open Licenses must strictly exclude license_id=7 (STUDIO_VOICE)",
                credits.any { it.license == VpackLicense.STUDIO_VOICE },
            )

            // 1. Live Human + Studio Core coexistence on shared Spanish word
            var nowMs = 95_000L
            val bridge =
                HumanPronunciationBridge(
                    store = humanStore,
                    decoder = OggOpusDecoder,
                    clockMs = { nowMs },
                )
            val targetId = "live-es\u0000$sharedWord"
            val tap1 =
                bridge.planNextTap(
                    context,
                    targetId,
                    listOf(sharedWord),
                    "es",
                    allowNetwork = false,
                )!!
            assertEquals(
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                tap1.decision.cycleDecision.mode,
            )
            bridge.onPlaybackEnded(targetId)
            nowMs += 300L
            val tap2 =
                bridge.planNextTap(
                    context,
                    targetId,
                    listOf(sharedWord),
                    "es",
                    allowNetwork = false,
                )!!
            assertEquals(PronunciationPlaybackMode.HUMAN_SLOW, tap2.decision.cycleDecision.mode)
            bridge.onPlaybackEnded(targetId)
            nowMs += 300L
            val tap3 =
                bridge.planNextTap(
                    context,
                    targetId,
                    listOf(sharedWord),
                    "es",
                    allowNetwork = false,
                )!!
            assertEquals(
                PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                tap3.decision.cycleDecision.mode,
            )
            bridge.onPlaybackEnded(targetId)
            nowMs += 300L
            val tap4 =
                bridge.planNextTap(
                    context,
                    targetId,
                    listOf(sharedWord),
                    "es",
                    allowNetwork = false,
                )!!
            assertEquals(
                PronunciationPlaybackMode.STUDIO_VOICE_SLOW,
                tap4.decision.cycleDecision.mode,
            )

            // 2. Live Stage 2 CDN privacy bucket lookup & regional accent rotation (es-419 / es-ES)
            val liveBucketMatch =
                studioStore.lookupTerm(
                    language = "es",
                    rawText = bucketWord,
                    allowNetwork = true,
                )
            assertNotNull(
                "Live Stage 2 studio-v1/es lookup must resolve '$bucketWord' over HTTPS",
                liveBucketMatch,
            )
            val bucketTargetId = "live-es-bucket\u0000$bucketWord"
            val bTap1 =
                bridge.planNextTap(
                    context,
                    bucketTargetId,
                    listOf(bucketWord),
                    "es",
                    allowNetwork = false,
                )!!
            assertEquals(
                PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                bTap1.decision.cycleDecision.mode,
            )
            bridge.onPlaybackEnded(bucketTargetId)
            nowMs += 300L
            val bTap2 =
                bridge.planNextTap(
                    context,
                    bucketTargetId,
                    listOf(bucketWord),
                    "es",
                    allowNetwork = false,
                )!!
            assertEquals(
                PronunciationPlaybackMode.STUDIO_VOICE_SLOW,
                bTap2.decision.cycleDecision.mode,
            )
            val rotatedAccents =
                setOfNotNull(
                    bTap1.decision.cycleDecision.accentLabel,
                    bTap2.decision.cycleDecision.accentLabel,
                )
            assertEquals(
                "Live Stage 2 Studio Voice cycle on '$bucketWord' must rotate es-419 and es-ES accents",
                setOf("es-419", "es-ES"),
                rotatedAccents,
            )

            // 3. Account erasure wipes StudioVoicePacks + StudioVoiceBuckets while leaving Human
            // intact.
            assertTrue(
                "Live studio es core file must exist before erasure",
                studioStore.corePackFile("es").exists(),
            )
            val studioBucketDir = File(cache, StudioVoiceStore.BUCKETS_DIR_NAME)
            studioStore.clearAll()
            assertFalse(
                "Studio Voice erasure must remove live studio es core file",
                studioStore.corePackFile("es").exists(),
            )
            assertTrue(
                "Studio Voice erasure must empty Studio Voice bucket cache",
                !studioBucketDir.exists() || studioBucketDir.walkTopDown().none { it.isFile },
            )
            assertTrue(
                "Studio Voice erasure must leave live human v1/es core file intact",
                humanStore.corePackFile("es").exists(),
            )
            Log.i(
                TAG,
                "VIPI_STUDIO_LIVE_COEXIST platform=android sharedWord=$sharedWord bucketWord=$bucketWord " +
                    "rotatedAccents=${rotatedAccents.sorted()} humanCredits=${credits.size} erasure=verified",
            )
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun liveProductionStudioPhrasesCdnDownloadDecodeV1V2CycleAndLifecycleErasure(): Unit =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val workDir =
                File(context.cacheDir, "live-studio-phrases-${UUID.randomUUID()}").apply {
                    mkdirs()
                }
            try {
                val phrasesClient = PronunciationCdnClient.studioPhrases()
                val catalog = phrasesClient.fetchCatalog()
                assertTrue(
                    "Live studio-phrases-v1 catalog must set isStudioCatalog=true",
                    catalog.isStudioCatalog,
                )
                assertTrue(
                    "Live studio-phrases-v1 catalog must set isStudioPhrasesCatalog=true",
                    catalog.isStudioPhrasesCatalog,
                )
                assertEquals(65, catalog.orderedLanguages.size)

                // Cross-isolation: human v1/ and studio-v1/ clients must reject studio-phrases-v1.
                val humanOnPhrases =
                    PronunciationCdnClient(
                        catalogPath = PronunciationCatalogParser.STUDIO_PHRASES_CATALOG_PATH,
                        allowStudio = false,
                    )
                try {
                    humanOnPhrases.fetchCatalog()
                    fail("Human v1 client must refuse live studio-phrases-v1 catalog")
                } catch (_: Exception) {
                    // Expected fail-closed rejection
                }

                val enEntry =
                    catalog.entry("en")
                        ?: error("Missing 'en' entry in live studio-phrases-v1 catalog")
                assertEquals(64, enEntry.buckets.numBuckets)
                val bloomSpec =
                    enEntry.bloom ?: error("Missing bloom entry for live studio-phrases-v1/en")
                val bloomBytes = phrasesClient.fetchBloomFilter(bloomSpec)
                val bloom = VpackBloomFilter.parse(bloomBytes)

                val samplePhrase = "Have you seen it?"
                val normalizedKey = PronunciationTextNormalizer.normalize(samplePhrase, "en")
                assertEquals("have you seen it", normalizedKey)
                assertTrue(StudioPhrasesStore.isEligiblePhrase(samplePhrase, "en"))
                assertFalse(StudioPhrasesStore.isEligiblePhrase("hello", "en"))
                assertTrue(
                    "Live VBF1 bloom must match '$normalizedKey'",
                    bloom.mightContain("en", normalizedKey),
                )

                // Fetch Stage-2 bucket dynamically using catalog num_buckets & url_template.
                val bucketHex =
                    VpackBucketKey.bucketHex("en", normalizedKey, enEntry.buckets.numBuckets)
                val bucketBytes =
                    phrasesClient.fetchBucket("en", bucketHex, enEntry.buckets)
                        ?: error("Missing live studio-phrases-v1/en bucket $bucketHex")
                val bucketReader = VpackReader.parseStudio(bucketBytes)
                assertTrue(bucketReader.isStudioPack)
                assertEquals(VpackPackKind.BUCKET, bucketReader.header.packKind)
                assertFailsWithVpackError(
                    "Human reader must reject live studio-phrases-v1 bucket"
                ) {
                    VpackReader.parse(bucketBytes)
                }
                val liveTerm =
                    bucketReader.lookup(normalizedKey)
                        ?: error("Missing '$normalizedKey' in live studio-phrases-v1/en/$bucketHex")
                assertEquals(2, liveTerm.clips.size)
                for (clip in liveTerm.clips) {
                    assertEquals(VpackLicense.STUDIO_VOICE, bucketReader.speakerFor(clip).license)
                    val pcm24k = OggOpusDecoder.decodeToPcm24k(bucketReader.readClipAudio(clip))
                    assertNonSilentPcm24k("live_phrases:en:${clip.sourceSlug}", pcm24k)
                }

                // Full isolated store lookup, v1 -> v2 cycling via HumanPronunciationBridge,
                // Open Licenses exclusion, and atomic lifecycle erasure of studio_phrase_*.
                val noBackup = File(workDir, "noBackup").apply { mkdirs() }
                val cache = File(workDir, "cache").apply { mkdirs() }
                val phrasesStore =
                    StudioPhrasesStore.create(
                        noBackupFilesDir = noBackup,
                        cacheDir = cache,
                        cdnClient = phrasesClient,
                    )
                val humanStore =
                    PronunciationStoreInstance(
                            noBackupFilesDir = noBackup,
                            cacheDir = cache,
                            cdnClient = PronunciationCdnClient(),
                        )
                        .apply { companionStudioPhrasesStore = phrasesStore }

                var nowMs = 120_000L
                val bridge =
                    HumanPronunciationBridge(
                        store = humanStore,
                        decoder = OggOpusDecoder,
                        clockMs = { nowMs },
                    )
                val targetId = "live-phrases-en\u0000$samplePhrase"
                val tap1 =
                    bridge.planNextTap(
                        context,
                        targetId,
                        listOf(samplePhrase),
                        "en",
                        allowNetwork = true,
                    )!!
                assertEquals(
                    PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                    tap1.decision.cycleDecision.mode,
                )
                assertTrue(tap1.decision.cycleDecision.usesWholePhraseClip)
                val rendered1 = bridge.synthesizePiece(tap1.piecePlans.first(), tap1.decision)!!
                assertNonSilentPcmWave24k("live_phrases:render:v1", rendered1.wave)
                bridge.onPlaybackEnded(targetId)
                nowMs += 300L

                val tap2 =
                    bridge.planNextTap(
                        context,
                        targetId,
                        listOf(samplePhrase),
                        "en",
                        allowNetwork = false,
                    )!!
                assertEquals(
                    PronunciationPlaybackMode.STUDIO_VOICE_SLOW,
                    tap2.decision.cycleDecision.mode,
                )
                assertTrue(tap2.decision.cycleDecision.usesWholePhraseClip)
                assertTrue(tap2.decision.cycleDecision.preferAlternateAccent)
                val rendered2 = bridge.synthesizePiece(tap2.piecePlans.first(), tap2.decision)!!
                assertNonSilentPcmWave24k("live_phrases:render:v2", rendered2.wave)
                assertTrue(
                    "Tap 1 and Tap 2 must cycle distinct v1/v2 speakers (${rendered1.speakerName} vs ${rendered2.speakerName})",
                    rendered1.speakerName != rendered2.speakerName,
                )

                assertTrue(phrasesStore.collectAudioAttributions().isEmpty())
                assertTrue(phrasesStore.bucketFile("en", bucketHex).isFile)
                assertEquals(
                    File(File(noBackup, StudioPhrasesStore.BUCKETS_DIR_NAME), "en"),
                    phrasesStore.bucketFile("en", bucketHex).parentFile,
                )

                // Account deletion & sign-out wipe StudioPhrasePacks / StudioPhraseBuckets cleanly.
                val appPhrases = StudioPhrasesStore.instance(context)
                appPhrases.putVerifiedBucket("en", bucketHex, bucketBytes)
                val appBucketFile = appPhrases.bucketFile("en", bucketHex)
                assertTrue(appBucketFile.isFile)
                StudioPhrasesStore.clearForAccountSwitch(context)
                assertFalse(appBucketFile.exists())
                appPhrases.putVerifiedBucket("en", bucketHex, bucketBytes)
                assertTrue(appPhrases.bucketFile("en", bucketHex).isFile)
                StudioPhrasesStore.clearForAccountDeletion(context)
                assertFalse(appPhrases.bucketFile("en", bucketHex).exists())

                Log.i(
                    TAG,
                    "VIPI_STUDIO_PHRASES_LIVE platform=android phrase='$normalizedKey' bucket=$bucketHex " +
                        "v1=${rendered1.speakerName} v2=${rendered2.speakerName} erasure=verified",
                )
            } finally {
                workDir.deleteRecursively()
            }
        }

    private fun extractTermKeys(bytes: ByteArray, reader: VpackReader, limit: Int): List<String> {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val termBase = reader.header.termOffset.toInt()
        val strBase = reader.header.stringOffset.toInt()
        val count = minOf(reader.header.termCount, limit)
        val out = ArrayList<String>(count)
        for (i in 0 until count) {
            val off = termBase + i * VpackReader.TERM_RECORD_BYTES
            val keyOff = buf.getInt(off + 8)
            val keyLen = buf.getShort(off + 12).toInt() and 0xFFFF
            out += String(bytes, strBase + keyOff, keyLen, Charsets.UTF_8)
        }
        return out
    }

    private fun assertFailsWithVpackError(message: String, block: () -> Unit) {
        try {
            block()
            fail(message)
        } catch (_: VpackParseException) {
            // Expected fail-closed rejection.
        }
    }

    private companion object {
        private const val TAG = "StudioVoiceHwTest"
    }
}
