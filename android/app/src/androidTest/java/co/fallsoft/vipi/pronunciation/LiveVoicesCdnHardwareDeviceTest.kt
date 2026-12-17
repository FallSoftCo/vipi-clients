package co.fallsoft.vipi.pronunciation

import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.immersion.OggOpusDecoder
import co.fallsoft.vipi.immersion.PronunciationCdnClient
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Live production CDN (`https://voices.mambovipi.app`) real-hardware verification on physical
 * Android arm64 device (100% muted — decodes real Ogg Opus clips in memory without speaker output).
 *
 * Verifies:
 * 1. Live `v1/catalog-v1.json` parses via production `PronunciationCdnClient`
 *    (`schema_version=1`, >= 65 languages, `pack_rev >= 2`, content-hashed URLs).
 * 2. Real SHA-256 + `VPACK` CRC32C + `VBF1` Bloom downloads for `es`, `tr`, `th`, `sw`.
 * 3. Wave 2A normalization & corpus hygiene: Turkish `'İzmir'` -> `'izmir'` & `'Irak'` -> `'ırak'`,
 *    Thai zero ASCII-only junk terms across the entire live `th` pack.
 * 4. Real `MediaCodec("audio/opus")` hardware decode to non-silent 24 kHz mono PCM for all 4 packs.
 */
@RunWith(AndroidJUnit4::class)
class LiveVoicesCdnHardwareDeviceTest {

    private fun extractAllCanonicalKeys(vpackFile: File, reader: VpackReader): List<String> {
        val bytes = vpackFile.readBytes()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val termBase = reader.header.termOffset.toInt()
        val strBase = reader.header.stringOffset.toInt()
        val keys = ArrayList<String>(reader.header.termCount)
        for (i in 0 until reader.header.termCount) {
            val recOff = termBase + i * VpackReader.TERM_RECORD_BYTES
            val keyOff = buf.getInt(recOff + 8)
            val keyLen = buf.getShort(recOff + 12).toInt() and 0xFFFF
            keys.add(String(bytes, strBase + keyOff, keyLen, Charsets.UTF_8))
        }
        return keys
    }

    private fun decodeAndAssertNonSilent(
        label: String,
        reader: VpackReader,
        term: VpackTerm,
    ): String {
        val clip = term.clips.first()
        val opusBytes = reader.readClipAudio(clip)
        val t0 = SystemClock.elapsedRealtimeNanos()
        val pcm24k = OggOpusDecoder.decodeToPcm24k(opusBytes)
        val decodeMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000.0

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
        return "term=$label key=${term.canonicalKey} opusBytes=${opusBytes.size} " +
            "samples=${pcm24k.size} rmsDbfs=${"%.1f".format(rmsDbfs)} peak=$peak " +
            "decodeMs=${"%.2f".format(decodeMs)}"
    }

    @Test
    fun liveVoicesCdnPackRev2DownloadIntegrityWave2ALookupAndMutedOpusDecode() = runBlocking {
        assertTrue(
            "Expected arm64-v8a hardware device, got ${Build.SUPPORTED_ABIS.joinToString()}",
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" },
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val workDir =
            File(context.cacheDir, "live-voices-cdn-${UUID.randomUUID()}").apply {
                check(mkdirs())
            }
        try {
            val client = PronunciationCdnClient()
            val catalog = client.fetchCatalog()
            assertEquals("Expected catalog schema_version=1", 1, catalog.schemaVersion)
            assertTrue(
                "Expected >= 65 live languages, got ${catalog.orderedLanguages.size}",
                catalog.orderedLanguages.size >= 65,
            )
            Log.i(
                TAG,
                "VIPI_LIVE_VOICES_CATALOG schema=${catalog.schemaVersion} " +
                    "languages=${catalog.orderedLanguages.size} base=${catalog.cdnBaseUrl}",
            )

            val contentHashedCore = Regex("^v1/[a-z]{2,3}/[a-z]{2,3}-core-v1-[0-9a-f]{8}\\.vpack$")
            val contentHashedBloom = Regex("^v1/[a-z]{2,3}/bloom-v1-[0-9a-f]{8}\\.bin$")

            for (lang in listOf("es", "tr", "th", "sw")) {
                val entry =
                    assertNotNull("Missing live catalog entry for $lang", catalog.entry(lang)).let {
                        catalog.entry(lang)!!
                    }
                assertTrue(
                    "Expected pack_rev >= 2 for $lang, got ${entry.packRevision}",
                    entry.packRevision >= 2L,
                )
                assertTrue(
                    "Expected content-hashed core pack path for $lang, got ${entry.corePack.path}",
                    contentHashedCore.matches(entry.corePack.path),
                )
                val bloomSpec = requireNotNull(entry.bloom) { "Missing Bloom spec for $lang" }
                assertTrue(
                    "Expected content-hashed bloom path for $lang, got ${bloomSpec.path}",
                    contentHashedBloom.matches(bloomSpec.path),
                )

                val targetFile = File(workDir, "$lang-core-v1.vpack")
                val reader =
                    client.downloadVerifiedCorePack(
                        language = lang,
                        spec = entry.corePack,
                        targetFile = targetFile,
                    )
                assertEquals(VpackPackKind.CORE, reader.header.packKind)
                assertEquals(lang, reader.header.language)
                assertEquals(entry.corePack.terms, reader.header.termCount)
                assertEquals(entry.corePack.clips, reader.header.clipCount)
                assertEquals(entry.corePack.speakers, reader.header.speakerCount)

                val bloomBytes = client.fetchBloomFilter(bloomSpec)
                val bloom = VpackBloomFilter.parse(bloomBytes)
                assertTrue("Bloom bitCount must be > 0 for $lang", bloom.bitCount > 0)

                val decodeReceipts = mutableListOf<String>()
                when (lang) {
                    "es" -> {
                        val hola =
                            requireNotNull(reader.lookupWithFallback("¡Hola!")) {
                                "Missing 'hola' in live es core pack"
                            }
                        assertEquals("hola", hola.canonicalKey)
                        assertNotNull(
                            "Missing 'agua' in live es core pack",
                            reader.lookupWithFallback("agua"),
                        )
                        decodeReceipts += decodeAndAssertNonSilent("es:¡Hola!", reader, hola)
                    }
                    "tr" -> {
                        val izmir =
                            requireNotNull(reader.lookupWithFallback("İzmir")) {
                                "Wave 2A Turkish dotted-I lookup 'İzmir' failed in live tr pack"
                            }
                        assertEquals("izmir", izmir.canonicalKey)
                        val irak =
                            requireNotNull(reader.lookupWithFallback("Irak")) {
                                "Wave 2A Turkish dotless-I lookup 'Irak' failed in live tr pack"
                            }
                        assertEquals("ırak", irak.canonicalKey)
                        decodeReceipts += decodeAndAssertNonSilent("tr:İzmir", reader, izmir)
                        decodeReceipts += decodeAndAssertNonSilent("tr:Irak", reader, irak)
                    }
                    "th" -> {
                        val allKeys = extractAllCanonicalKeys(targetFile, reader)
                        assertEquals(reader.header.termCount, allKeys.size)
                        val asciiJunk = allKeys.filter { key -> key.all { ch -> ch.code < 128 } }
                        assertEquals(
                            "Expected zero ASCII-only junk terms in live th pack, found: ${asciiJunk.take(5)}",
                            0,
                            asciiJunk.size,
                        )
                        val firstThai =
                            requireNotNull(reader.lookupWithFallback(allKeys.first())) {
                                "Lookup failed for first live Thai term ${allKeys.first()}"
                            }
                        decodeReceipts +=
                            decodeAndAssertNonSilent("th:${allKeys.first()}", reader, firstThai)
                    }
                    "sw" -> {
                        val jambo =
                            requireNotNull(reader.lookupWithFallback("Jambo!")) {
                                "Missing 'jambo' in live sw core pack"
                            }
                        assertEquals("jambo", jambo.canonicalKey)
                        assertNotNull(
                            "Missing 'habari' in live sw core pack",
                            reader.lookupWithFallback("habari"),
                        )
                        decodeReceipts += decodeAndAssertNonSilent("sw:Jambo!", reader, jambo)
                    }
                }

                Log.i(
                    TAG,
                    "VIPI_LIVE_VOICES_CDN_RECEIPT platform=android lang=$lang " +
                        "pack_rev=${entry.packRevision} path=${entry.corePack.path} " +
                        "sha256=${entry.corePack.sha256.take(16)} terms=${reader.header.termCount} " +
                        "bloomBytes=${bloomBytes.size} ${decodeReceipts.joinToString(" | ")}",
                )
            }
        } finally {
            workDir.deleteRecursively()
        }
    }

    companion object {
        private const val TAG = "VipiLiveVoicesCdn"
    }
}
