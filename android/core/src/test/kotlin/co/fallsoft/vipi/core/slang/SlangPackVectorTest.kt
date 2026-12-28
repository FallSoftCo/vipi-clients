package co.fallsoft.vipi.core.slang

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SlangPackVectorTest {
    @Suppress("UNCHECKED_CAST")
    private fun loadVectors(): Map<String, Any?> {
        val candidates =
            listOf(
                File("../../qa/protocol/slang-norm-vectors-v1.json"),
                File("../qa/protocol/slang-norm-vectors-v1.json"),
                File("qa/protocol/slang-norm-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error(
                    "Could not locate qa/protocol/slang-norm-vectors-v1.json from ${File(".").absolutePath}"
                )
        return checkNotNull(SlangJsonParser(file.readText(Charsets.UTF_8)).parseRootObject())
    }

    @Suppress("UNCHECKED_CAST")
    private fun decodePack(
        vectors: Map<String, Any?>,
        lang: String,
    ): Pair<ByteArray, Map<String, Any?>> {
        val packs = vectors["packs"] as Map<String, Any?>
        val meta = packs[lang] as Map<String, Any?>
        val bytes = Base64.getDecoder().decode(meta["base64"] as String)
        return bytes to meta
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun assertsAllFnv1a64Vectors() {
        val vectors = loadVectors()
        val items = vectors["fnv1a_64_vectors"] as List<Map<String, Any?>>
        assertEquals(7, items.size)
        for (item in items) {
            val input = item["input"] as String
            val expectedHex = item["fnv1a_64_hex"] as String
            val actualHex = SlangNormalizer.fnv1a64Hex(SlangNormalizer.fnv1a64Str(input))
            assertEquals("FNV-1a mismatch for '$input'", expectedHex, actualHex)
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun assertsAllNormalizationVectors() {
        val vectors = loadVectors()
        val items = vectors["normalization_vectors"] as List<Map<String, Any?>>
        assertTrue("Expected >= 40 normalization vectors, got ${items.size}", items.size >= 40)
        for (item in items) {
            val id = item["id"] as String
            val lang = item["lang"] as String
            val input = item["input"] as String
            val env = SlangNormalizer.normalizeForLookup(input, lang)

            assertEquals("$id leading_ws", item["leading_ws"], env.leadingWs)
            assertEquals("$id trailing_ws", item["trailing_ws"], env.trailingWs)
            assertEquals("$id leading_laughter", item["leading_laughter"], env.leadingLaughter)
            assertEquals("$id leading_punct", item["leading_punct"], env.leadingPunct)
            assertEquals("$id core_raw", item["core_raw"], env.coreRaw)
            assertEquals("$id core_norm", item["core_norm"], env.coreNorm)
            assertEquals(
                "$id core_accent_folded",
                item["core_accent_folded"],
                SlangNormalizer.foldAccents(env.coreNorm),
            )
            assertEquals(
                "$id elongation_candidates",
                item["elongation_candidates"],
                SlangNormalizer.elongationCandidates(env.coreNorm),
            )
            assertEquals("$id trailing_punct", item["trailing_punct"], env.trailingPunct)
            assertEquals("$id trailing_emoji", item["trailing_emoji"], env.trailingEmoji)
            assertEquals("$id polarity", item["polarity"], env.polarity)
            assertEquals("$id was_capitalized", item["was_capitalized"], env.wasCapitalized)
            assertEquals(
                "$id fnv1a_64_core_hex",
                item["fnv1a_64_core_hex"],
                SlangNormalizer.fnv1a64Hex(SlangNormalizer.fnv1a64Str(env.coreNorm)),
            )
            val expectedReattached = item["sample_reattached"] as? String
            if (expectedReattached != null) {
                val reattached =
                    SlangNormalizer.reattachEnvelope(env, "what's up", targetLang = "en")
                assertEquals("$id sample_reattached", expectedReattached, reattached)
            }
        }
    }

    @Test
    fun decodesGoldenPacksAndRejectsCorruption() {
        val vectors = loadVectors()
        for (lang in listOf("es", "fr")) {
            val (bytes, meta) = decodePack(vectors, lang)
            assertEquals((meta["raw_bytes"] as Long).toInt(), bytes.size)
            assertEquals(meta["raw_sha256"] as String, sha256Hex(bytes))

            val reader = Vsl1PackReader.fromBytes(bytes)
            assertEquals(lang, reader.lang)
            assertEquals((meta["sec1_count"] as Long).toInt(), reader.sec1Count)
            assertEquals((meta["sec2_count"] as Long).toInt(), reader.sec2Count)
            assertEquals((meta["sec3_count"] as Long).toInt(), reader.sec3Count)
            val crcHex = "0x${reader.payloadCrc32.toString(16).padStart(8, '0')}"
            assertEquals(meta["payload_crc32"] as String, crcHex)

            for (sec in 1..3) {
                for (rec in reader.iterSection(sec)) {
                    val hit = reader.lookupExact(sec, rec.key)
                    assertEquals("Round-trip failed for $lang sec$sec '${rec.key}'", rec, hit)
                }
            }

            // Also verify FileChannel.map / fromFile path matches fromBytes
            val tmpFile = Files.createTempFile("vipi-vsl1-$lang-", ".vsl1").toFile()
            try {
                tmpFile.writeBytes(bytes)
                val fileReader = Vsl1PackReader.fromFile(tmpFile)
                assertEquals(reader.lang, fileReader.lang)
                assertEquals(reader.sec1Count, fileReader.sec1Count)
                assertEquals(reader.payloadCrc32, fileReader.payloadCrc32)
            } finally {
                tmpFile.delete()
            }

            // Corrupt payload byte -> CRC32 mismatch rejected
            val badCrc = bytes.copyOf()
            badCrc[badCrc.size - 1] = (badCrc[badCrc.size - 1].toInt() xor 0xFF).toByte()
            assertThrowsIllegal("corrupt CRC32") { Vsl1PackReader.fromBytes(badCrc) }

            // Bad magic -> rejected
            val badMagic = bytes.copyOf()
            badMagic[0] = 'X'.code.toByte()
            assertThrowsIllegal("bad magic") { Vsl1PackReader.fromBytes(badMagic) }

            // Bad version -> rejected
            val badVersion = bytes.copyOf()
            badVersion[4] = 2
            assertThrowsIllegal("bad version") { Vsl1PackReader.fromBytes(badVersion) }

            // Non-zero reserved header byte -> rejected
            val badReserved = bytes.copyOf()
            badReserved[55] = 1
            assertThrowsIllegal("non-zero reserved") { Vsl1PackReader.fromBytes(badReserved) }

            // Truncated header -> rejected
            assertThrowsIllegal("truncated") { Vsl1PackReader.fromBytes(bytes.copyOf(32)) }
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun assertsAllPipelineCases() {
        val vectors = loadVectors()
        val esReader = Vsl1PackReader.fromBytes(decodePack(vectors, "es").first)
        val frReader = Vsl1PackReader.fromBytes(decodePack(vectors, "fr").first)
        val packs = mapOf("es" to esReader, "fr" to frReader)

        val cases = vectors["pipeline_cases"] as List<Map<String, Any?>>
        assertEquals(23, cases.size)
        for (tc in cases) {
            val id = tc["id"] as String
            val kind = tc["kind"] as String
            val src = tc["source_lang"] as String
            val dst = tc["target_lang"] as String
            val input = tc["input"] as String
            val expected = tc["expected"] as? String

            when (kind) {
                "sec1_direct" -> {
                    val actual = SlangTranslationAugmenter.augment(input, src, dst) { packs[it] }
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
                        assertEquals(
                            id,
                            expected,
                            (actual as SlangAugmentResult.DirectBypass).translated,
                        )
                    }
                }
                "two_hop_sec1_sec3" -> {
                    val actual = SlangTranslationAugmenter.augment(input, src, dst) { packs[it] }
                    assertTrue(
                        "$id expected DirectBypass, got $actual",
                        actual is SlangAugmentResult.DirectBypass,
                    )
                    assertEquals(
                        id,
                        expected,
                        (actual as SlangAugmentResult.DirectBypass).translated,
                    )
                }
                "sec3_direct" -> {
                    val actual = SlangTranslationAugmenter.augment(input, src, dst) { packs[it] }
                    assertTrue(
                        "$id expected DirectBypass, got $actual",
                        actual is SlangAugmentResult.DirectBypass,
                    )
                    assertEquals(
                        id,
                        expected,
                        (actual as SlangAugmentResult.DirectBypass).translated,
                    )
                }
                "sec2_rewrite" -> {
                    val reader = checkNotNull(packs[src])
                    val (rewritten, matched) = reader.applyShorthandRewrites(input)
                    if (expected == null) {
                        assertTrue(
                            "$id expected no Sec 2 matches, got $matched",
                            matched.isEmpty(),
                        )
                        assertEquals(id, input, rewritten)
                    } else {
                        assertTrue("$id expected Sec 2 matches", matched.isNotEmpty())
                        assertEquals(id, expected, rewritten)
                    }
                }
                else -> fail("Unknown pipeline case kind '$kind'")
            }
        }
    }

    @Test
    fun canonicalizesLanguagesAndValidatesCatalogUrls() {
        assertEquals("nb", SlangTranslationAugmenter.canonicalSlangLanguage("no"))
        assertEquals("nb", SlangTranslationAugmenter.canonicalSlangLanguage("nn-NO"))
        assertEquals("tl", SlangTranslationAugmenter.canonicalSlangLanguage("fil-PH"))
        assertEquals("zh", SlangTranslationAugmenter.canonicalSlangLanguage("zh-Hans"))
        assertEquals("pt", SlangTranslationAugmenter.canonicalSlangLanguage("pt_BR"))
        assertEquals("he", SlangTranslationAugmenter.canonicalSlangLanguage("iw"))
        assertEquals("id", SlangTranslationAugmenter.canonicalSlangLanguage("in"))

        val shaA = "a".repeat(64)
        val shaB = "b".repeat(64)
        val catalogJson =
            """
            {
              "schema": "vipi-slang-cdn-catalog-1",
              "generated_at": "2026-12-28T00:00:00Z",
              "pack_count": 1,
              "total_gzip_bytes": 120,
              "total_raw_bytes": 300,
              "packs": [
                {
                  "lang": "es",
                  "language_name": "Spanish",
                  "remote_path": "slang-v1/es/slang-es-v1-aaaaaaaa.vsl1.gz",
                  "raw_bytes": 300,
                  "raw_sha256": "$shaA",
                  "gzip_bytes": 120,
                  "gzip_sha256": "$shaB",
                  "sec1_count": 10,
                  "sec2_count": 2,
                  "sec3_count": 4,
                  "payload_crc32": "0x47da8c63"
                }
              ]
            }
            """
                .trimIndent()
        val catalog = SlangCatalog.parse(catalogJson)
        val es = catalog.specFor("es-MX")
        assertNotNull(es)
        assertEquals("slang-es-v1-aaaaaaaa.vsl1", es!!.localFileName)
        assertEquals(
            "https://voices.mambovipi.app/slang-v1/es/slang-es-v1-aaaaaaaa.vsl1.gz",
            SlangCatalog.resolveDownloadUrl(SlangCatalog.CDN_BASE_URL, es),
        )
        assertNull(catalog.specFor("ja"))

        // Empty catalog is valid for builds before packs are compiled
        val emptyJson = """{"schema":"vipi-slang-cdn-catalog-1","pack_count":0,"packs":[]}"""
        assertTrue(SlangCatalog.parse(emptyJson).packs.isEmpty())

        assertThrowsIllegal("non-https") {
            SlangCatalog.resolveDownloadUrl("http://voices.mambovipi.app", es)
        }
        assertThrowsIllegal("credentials") {
            SlangCatalog.resolveDownloadUrl("https://u:p@voices.mambovipi.app", es)
        }
        assertThrowsIllegal("query") {
            SlangCatalog.resolveDownloadUrl("https://voices.mambovipi.app?k=v", es)
        }
        assertThrowsIllegal("path traversal") {
            SlangCatalog.parse(catalogJson.replace("slang-v1/es/", "slang-v1/../"))
        }
        assertTrue(
            SlangCatalog.resolveDownloadUrl(
                    "http://127.0.0.1:9999",
                    es,
                    allowLoopbackHttp = true,
                )
                .startsWith("http://127.0.0.1:9999/slang-v1/es/")
        )
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun shorthandRewriteProtectsUrlsHostnamesAndEmailsWhileRewritingSentenceEnd() {
        val vectors = loadVectors()
        val esReader = Vsl1PackReader.fromBytes(decodePack(vectors, "es").first)
        val frReader = Vsl1PackReader.fromBytes(decodePack(vectors, "fr").first)

        val esUrl = "Revisa pool.ntp.org por favor"
        val (esUrlOut, esUrlMatches) = esReader.applyShorthandRewrites(esUrl)
        assertTrue(esUrlMatches.isEmpty())
        assertEquals(esUrl, esUrlOut)

        val frHost = "Regarde www.mdr.de merci"
        val (frHostOut, frHostMatches) = frReader.applyShorthandRewrites(frHost)
        assertTrue(frHostMatches.isEmpty())
        assertEquals(frHost, frHostOut)

        val frEmail = "Écris à info@tkt.fr merci"
        val (frEmailOut, frEmailMatches) = frReader.applyShorthandRewrites(frEmail)
        assertTrue(frEmailMatches.isEmpty())
        assertEquals(frEmail, frEmailOut)

        val frSentenceEnd = "tkt. j'arrive"
        val (frSentenceEndOut, frSentenceEndMatches) =
            frReader.applyShorthandRewrites(frSentenceEnd)
        assertTrue(frSentenceEndMatches.isNotEmpty())
        assertEquals("ne t'inquiète pas. j'arrive", frSentenceEndOut)

        // Whitespace-only input short-circuits before invoking packProvider.
        var providerCalls = 0
        val blankResult =
            SlangTranslationAugmenter.augment("   \n\t  ", "es", "en") {
                providerCalls++
                esReader
            }
        assertTrue(blankResult is SlangAugmentResult.Passthrough)
        assertEquals(0, providerCalls)
    }

    @Test
    fun parsesBundledCatalogAndVerifiesCompiledDistPacksWhenProvided() {
        val catalogCandidates =
            listOf(
                File("../../data/slang/slang-catalog-v1.json"),
                File("../data/slang/slang-catalog-v1.json"),
                File("data/slang/slang-catalog-v1.json"),
            )
        val catalogFile =
            catalogCandidates.firstOrNull { it.isFile }
                ?: error("Could not locate data/slang/slang-catalog-v1.json")
        val catalog = SlangCatalog.parse(catalogFile.readText(Charsets.UTF_8))
        assertEquals(65, catalog.packs.size)
        for (spec in catalog.packs.values) {
            assertTrue(
                "Pack ${spec.lang} rawBytes=${spec.rawBytes} exceeds 2 MiB NSE mmap budget",
                spec.rawBytes in 1L..2_097_152L,
            )
            assertTrue(
                "Pack ${spec.lang} gzipBytes=${spec.gzipBytes} invalid",
                spec.gzipBytes in 1L..spec.rawBytes,
            )
        }

        val distDirPath = System.getenv("VIPI_SLANG_DIST_DIR")?.trim().orEmpty()
        if (distDirPath.isEmpty()) return
        val distDir = File(distDirPath)
        assertTrue("VIPI_SLANG_DIST_DIR does not exist: $distDirPath", distDir.isDirectory)

        val loaded = LinkedHashMap<String, Vsl1PackReader>(catalog.packs.size)
        for (spec in catalog.packs.values) {
            val packFile = File(distDir, "slang-${spec.lang}-v1.vsl1")
            assertTrue("Missing compiled pack: ${packFile.path}", packFile.isFile)
            assertEquals("rawBytes mismatch for ${spec.lang}", spec.rawBytes, packFile.length())
            assertEquals(
                "rawSha256 mismatch for ${spec.lang}",
                spec.rawSha256,
                sha256Hex(packFile.readBytes()),
            )
            val reader = Vsl1PackReader.fromFile(packFile)
            assertEquals(spec.lang, reader.lang)
            assertEquals("sec1Count mismatch for ${spec.lang}", spec.sec1Count, reader.sec1Count)
            assertEquals("sec2Count mismatch for ${spec.lang}", spec.sec2Count, reader.sec2Count)
            assertEquals("sec3Count mismatch for ${spec.lang}", spec.sec3Count, reader.sec3Count)
            assertTrue(
                "Expected >= 5000 sec3 entries for ${spec.lang}, got ${reader.sec3Count}",
                reader.sec3Count >= 5000,
            )
            loaded[spec.lang] = reader
        }

        val provider: (String) -> Vsl1PackReader? = { loaded[it] }
        val enToTa =
            SlangTranslationAugmenter.augment("How are you?", "en", "ta", provider)
                as SlangAugmentResult.DirectBypass
        assertEquals("எப்படி இருக்க?", enToTa.translated)

        val enToTaNoQ =
            SlangTranslationAugmenter.augment("what are you doing", "en", "ta", provider)
                as SlangAugmentResult.DirectBypass
        assertEquals("என்ன பண்ற?", enToTaNoQ.translated)

        val taToEn =
            SlangTranslationAugmenter.augment("சாப்பிட்டியா?", "ta", "en", provider)
                as SlangAugmentResult.DirectBypass
        assertTrue(taToEn.translated.lowercase().contains("eat"))

        val taToEs =
            SlangTranslationAugmenter.augment("என்ன பண்ற?", "ta", "es", provider)
                as SlangAugmentResult.DirectBypass
        assertTrue(taToEs.translated.isNotBlank())
    }

    private fun assertThrowsIllegal(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException for $label")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }
}
