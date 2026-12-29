package co.fallsoft.vipi.core.slang

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SlangPairPackVectorTest {
    @Suppress("UNCHECKED_CAST")
    private fun loadPairVectors(): Map<String, Any?> {
        val candidates =
            listOf(
                File("../../qa/protocol/slang-pair-vectors-v2.json"),
                File("../qa/protocol/slang-pair-vectors-v2.json"),
                File("qa/protocol/slang-pair-vectors-v2.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Could not locate qa/protocol/slang-pair-vectors-v2.json")
        return checkNotNull(SlangJsonParser(file.readText(Charsets.UTF_8)).parseRootObject())
    }

    @Suppress("UNCHECKED_CAST")
    private fun loadVsl1Vectors(): Map<String, Any?> {
        val candidates =
            listOf(
                File("../../qa/protocol/slang-norm-vectors-v1.json"),
                File("../qa/protocol/slang-norm-vectors-v1.json"),
                File("qa/protocol/slang-norm-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Could not locate qa/protocol/slang-norm-vectors-v1.json")
        return checkNotNull(SlangJsonParser(file.readText(Charsets.UTF_8)).parseRootObject())
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun assertThrowsIllegal(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException for $label")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun decodesAllGoldenVsl2PacksAndRejectsCorruption() {
        val vectors = loadPairVectors()
        assertEquals("vipi-slang-pair-vectors-2", vectors["schema"])
        val packs = vectors["packs"] as Map<String, Map<String, Any?>>
        assertEquals(setOf("ja-ko", "hi-ta", "es-pt", "ar-tr"), packs.keys)

        for ((pairId, meta) in packs) {
            val bytes = Base64.getDecoder().decode(meta["base64"] as String)
            assertEquals("$pairId raw_bytes", (meta["raw_bytes"] as Long).toInt(), bytes.size)
            assertEquals("$pairId raw_sha256", meta["raw_sha256"] as String, sha256Hex(bytes))

            val reader = Vsl2PairPackReader.fromBytes(bytes)
            assertEquals(pairId, reader.pairId)
            assertEquals(meta["lang_a"] as String, reader.langA)
            assertEquals(meta["lang_b"] as String, reader.langB)
            assertEquals((meta["ab_count"] as Long).toInt(), reader.abCount)
            assertEquals((meta["ba_count"] as Long).toInt(), reader.baCount)
            val crcHex = "0x${reader.payloadCrc32.toString(16).padStart(8, '0')}"
            assertEquals("$pairId crc32", meta["payload_crc32"] as String, crcHex)

            for (dir in listOf(Vsl2PairPackReader.DIRECTION_AB, Vsl2PairPackReader.DIRECTION_BA)) {
                for (rec in reader.iterDirection(dir)) {
                    val found = reader.lookupExact(dir, rec.key)
                    assertEquals("Round-trip failed for $pairId dir=$dir '${rec.key}'", rec, found)
                }
            }

            // Non-Latin pairs must NEVER contain folded aliases
            if (pairId in setOf("ja-ko", "hi-ta")) {
                assertFalse(reader.iterDirection(0).any { it.isFoldedAlias })
                assertFalse(reader.iterDirection(1).any { it.isFoldedAlias })
            }

            // FileChannel.map / fromFile path matches fromBytes
            val tmpFile = Files.createTempFile("vipi-vsl2-$pairId-", ".vsl2").toFile()
            try {
                tmpFile.writeBytes(bytes)
                val fileReader = Vsl2PairPackReader.fromFile(tmpFile)
                assertEquals(reader.pairId, fileReader.pairId)
                assertEquals(reader.abCount, fileReader.abCount)
                assertEquals(reader.baCount, fileReader.baCount)
                assertEquals(reader.payloadCrc32, fileReader.payloadCrc32)
            } finally {
                tmpFile.delete()
            }

            // Corruption rejections
            val badCrc = bytes.copyOf()
            badCrc[badCrc.size - 1] = (badCrc[badCrc.size - 1].toInt() xor 0xFF).toByte()
            assertThrowsIllegal("corrupt CRC32") { Vsl2PairPackReader.fromBytes(badCrc) }

            val badMagic = bytes.copyOf()
            badMagic[3] = '1'.code.toByte()
            assertThrowsIllegal("bad magic") { Vsl2PairPackReader.fromBytes(badMagic) }

            val badVersion = bytes.copyOf()
            badVersion[4] = 9
            assertThrowsIllegal("bad version") { Vsl2PairPackReader.fromBytes(badVersion) }

            val badReserved = bytes.copyOf()
            badReserved[58] = 1
            assertThrowsIllegal("non-zero reserved") { Vsl2PairPackReader.fromBytes(badReserved) }

            // Swapped langA / langB violates langA < langB canonical ordering
            val swappedLangs = bytes.copyOf()
            for (i in 0 until 8) {
                val tmp = swappedLangs[8 + i]
                swappedLangs[8 + i] = swappedLangs[16 + i]
                swappedLangs[16 + i] = tmp
            }
            assertThrowsIllegal("non-canonical lang order") {
                Vsl2PairPackReader.fromBytes(swappedLangs)
            }

            // Reserved pack-level flag bit (bit 1) rejected
            val badPackFlags = bytes.copyOf()
            badPackFlags[6] = 0x03
            assertThrowsIllegal("non-zero reserved pack flags") {
                Vsl2PairPackReader.fromBytes(badPackFlags)
            }

            // Interior-NUL garbage in lang_a rejected (aligned with Swift & Python)
            val badInteriorNul = bytes.copyOf()
            badInteriorNul[12] = 'x'.code.toByte()
            assertThrowsIllegal("interior-NUL lang garbage") {
                Vsl2PairPackReader.fromBytes(badInteriorNul)
            }

            // Overlapping ab/ba byte ranges rejected (set ba_off == ab_off)
            val overlapping = bytes.copyOf()
            for (i in 0 until 4) {
                overlapping[32 + i] = overlapping[24 + i]
            }
            assertThrowsIllegal("overlapping ab/ba tables") {
                Vsl2PairPackReader.fromBytes(overlapping)
            }

            assertThrowsIllegal("truncated") { Vsl2PairPackReader.fromBytes(bytes.copyOf(32)) }
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun assertsAllDirectLookupVectorsAndAugmenterFallback() {
        val vectors = loadPairVectors()
        val rawPacks = vectors["packs"] as Map<String, Map<String, Any?>>
        val readers = rawPacks.mapValues { (_, meta) ->
            Vsl2PairPackReader.fromBytes(Base64.getDecoder().decode(meta["base64"] as String))
        }

        val cases = vectors["direct_lookup_cases"] as List<Map<String, Any?>>
        assertTrue("Expected >= 19 direct lookup cases", cases.size >= 19)

        val pairProvider: (String, String) -> Vsl2PairPackReader? = { a, b -> readers["$a-$b"] }

        for (tc in cases) {
            val id = tc["id"] as String
            val src = tc["source_lang"] as String
            val dst = tc["target_lang"] as String
            val input = tc["input"] as String
            val expected = tc["expected"] as? String
            val expectedCultural = tc["expected_cultural"] as Boolean

            val actual =
                SlangTranslationAugmenter.augment(
                    text = input,
                    sourceLang = src,
                    targetLang = dst,
                    pairPackProvider = pairProvider,
                    packProvider = { null },
                )

            if (expected == null) {
                assertTrue(
                    "$id expected Passthrough, got $actual",
                    actual is SlangAugmentResult.Passthrough,
                )
            } else {
                assertTrue(
                    "$id expected DirectBypass, got $actual",
                    actual is SlangAugmentResult.DirectBypass,
                )
                assertEquals(id, expected, (actual as SlangAugmentResult.DirectBypass).translated)

                val pairKey = checkNotNull(SlangPairCatalog.canonicalPairId(src, dst))
                val hit = checkNotNull(readers[pairKey]).lookupDirect(input, src, dst)
                assertNotNull("$id lookupDirect should hit", hit)
                assertEquals("$id cultural flag", expectedCultural, hit!!.first.isCulturalIdiom)
            }
        }

        // Verify automatic fallback to VSL1 hub when pair pack is missing or misses!
        val v1Vectors = loadVsl1Vectors()
        val v1Packs = v1Vectors["packs"] as Map<String, Map<String, Any?>>
        val esV1 =
            Vsl1PackReader.fromBytes(
                Base64.getDecoder().decode(v1Packs["es"]!!["base64"] as String)
            )
        val frV1 =
            Vsl1PackReader.fromBytes(
                Base64.getDecoder().decode(v1Packs["fr"]!!["base64"] as String)
            )
        val v1Provider: (String) -> Vsl1PackReader? = { mapOf("es" to esV1, "fr" to frV1)[it] }

        // es -> fr is NOT in `readers` (VSL2 absent), so augmenter MUST fall back cleanly to VSL1
        // two-hop!
        val fallbackTwoHop =
            SlangTranslationAugmenter.augment(
                text = "no mames",
                sourceLang = "es",
                targetLang = "fr",
                pairPackProvider = pairProvider,
                packProvider = v1Provider,
            )
        assertEquals(SlangAugmentResult.DirectBypass("pas question", "disbelief"), fallbackTwoHop)

        // es -> pt IS in `readers`, AND when an utterance misses VSL2 ("ntp, nos vemos"), falls
        // back to VSL1 Sec 2!
        val fallbackSec2 =
            SlangTranslationAugmenter.augment(
                text = "ntp, nos vemos",
                sourceLang = "es",
                targetLang = "pt",
                pairPackProvider = pairProvider,
                packProvider = v1Provider,
            )
        assertEquals(
            SlangAugmentResult.CanonicalizedForNmt("no te preocupes, nos vemos"),
            fallbackSec2,
        )
    }

    @Test
    fun parsesAndValidatesSlangPairCatalogSecurity() {
        val shaA = "a".repeat(64)
        val shaB = "b".repeat(64)
        val validJson =
            """
            {
              "schema": "vipi-slang-pair-cdn-catalog-2",
              "version": 2,
              "generated_at": "2026-12-29T00:00:00Z",
              "pair_count": 1,
              "direction_count": 2,
              "total_gzip_bytes": 280000,
              "total_raw_bytes": 680000,
              "pairs": [
                {
                  "pair": "hi-ta",
                  "lang_a": "hi",
                  "lang_b": "ta",
                  "lang_a_name": "Hindi",
                  "lang_b_name": "Tamil",
                  "tier": 1,
                  "remote_path": "pairs/hi-ta/pair-hi-ta-v2-abcdef01.vsl2.gz",
                  "raw_bytes": 680000,
                  "raw_sha256": "$shaA",
                  "gzip_bytes": 280000,
                  "gzip_sha256": "$shaB",
                  "ab_count": 5250,
                  "ba_count": 5260,
                  "cultural_ab_count": 210,
                  "cultural_ba_count": 215,
                  "refined_ab_count": 620,
                  "refined_ba_count": 635,
                  "payload_crc32": "0x12345678"
                }
              ]
            }
            """
                .trimIndent()

        val cat = SlangPairCatalog.parse(validJson)
        assertEquals(1, cat.pairs.size)
        // Bidirectional & regional BCP-47 lookup canonicalization
        val spec1 = cat.specFor("ta-IN", "hi-IN")
        val spec2 = cat.specFor("hi", "ta")
        assertNotNull(spec1)
        assertEquals(spec1, spec2)
        assertEquals("pair-hi-ta-v2-abcdef01.vsl2", spec1!!.localFileName)
        assertNull(cat.specFor("ta", "ta"))

        assertEquals(
            "https://voices.mambovipi.app/pairs/hi-ta/pair-hi-ta-v2-abcdef01.vsl2.gz",
            SlangPairCatalog.resolveDownloadUrl(spec = spec1),
        )
        assertThrowsIllegal("non-HTTPS CDN URL") {
            SlangPairCatalog.resolveDownloadUrl(baseUrl = "http://evil.example", spec = spec1)
        }
        assertEquals(
            "http://127.0.0.1:8080/pairs/hi-ta/pair-hi-ta-v2-abcdef01.vsl2.gz",
            SlangPairCatalog.resolveDownloadUrl(
                baseUrl = "http://127.0.0.1:8080",
                spec = spec1,
                allowLoopbackHttp = true,
            ),
        )

        // Reject non-canonical pair order in catalog JSON
        val badOrder =
            validJson
                .replace("\"pair\": \"hi-ta\"", "\"pair\": \"ta-hi\"")
                .replace("\"lang_a\": \"hi\"", "\"lang_a\": \"ta\"")
                .replace("\"lang_b\": \"ta\"", "\"lang_b\": \"hi\"")
        assertThrowsIllegal("non-canonical catalog pair") { SlangPairCatalog.parse(badOrder) }

        // Reject path traversal
        val badPath =
            validJson.replace(
                "pairs/hi-ta/pair-hi-ta-v2-abcdef01.vsl2.gz",
                "pairs/hi-ta/../evil.vsl2.gz",
            )
        assertThrowsIllegal("path traversal") { SlangPairCatalog.parse(badPath) }
    }

    @Test
    fun parsesRealRepoPairsCatalogV2WithAll300Tier1ThroughTier3Pairs() {
        val candidates =
            listOf(
                File("../../data/slang/pairs-catalog-v2.json"),
                File("../data/slang/pairs-catalog-v2.json"),
                File("data/slang/pairs-catalog-v2.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Could not locate data/slang/pairs-catalog-v2.json")
        val catalog = SlangPairCatalog.parse(file.readText(Charsets.UTF_8))
        assertTrue("Expected >= 300 pairs, got ${catalog.pairs.size}", catalog.pairs.size >= 300)

        val probePairs =
            listOf(
                "ja" to "ko",
                "hi" to "ta",
                "ml" to "ta",
                "es" to "pt",
                "ar" to "tr",
                "id" to "ms",
                "de" to "nl",
                "ru" to "uk",
                "bn" to "ta",
                "id" to "tl",
                "es" to "nl",
                "de" to "el",
                "ar" to "he",
                "fa" to "tr",
                "cs" to "sk",
                "et" to "fi",
                "ar" to "sw",
                "ar" to "ml",
                "cy" to "ga",
                "fr" to "ht",
                "ka" to "ru",
                "ug" to "zh",
                "el" to "tr",
                "af" to "nl",
                "be" to "uk",
                "is" to "nb",
                "sw" to "zh",
            )
        for ((a, b) in probePairs) {
            val forward = catalog.specFor(a, b)
            val reverse = catalog.specFor(b, a)
            assertNotNull("Missing catalog entry for $a-$b", forward)
            assertEquals("Bidirectional lookup mismatch for $a-$b", forward, reverse)
            assertTrue("${forward!!.pair} abCount >= 5000", forward.abCount >= 5000)
            assertTrue("${forward.pair} baCount >= 5000", forward.baCount >= 5000)
            assertTrue("${forward.pair} culturalAbCount >= 150", forward.culturalAbCount >= 150)
            assertTrue("${forward.pair} culturalBaCount >= 150", forward.culturalBaCount >= 150)
        }
    }
}
