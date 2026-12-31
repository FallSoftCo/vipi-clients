package co.fallsoft.vipi.core.slang

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.CRC32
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

    @Test
    fun resolvesShortPhraseSourceLanguageHintAndGuardsEnglishAndOrdinaryProse() {
        val vectors = loadVectors()
        val esPack = Vsl1PackReader.fromBytes(decodePack(vectors, "es").first)
        val frPack = Vsl1PackReader.fromBytes(decodePack(vectors, "fr").first)
        val packs = mapOf("es" to esPack, "fr" to frPack)
        val installed = listOf("es", "fr")
        val provider: (String) -> Vsl1PackReader? = { packs[it] }

        // 1. "no mames" with known=en, target=es (when LID wrongly predicts "en") -> "es" -> "no
        // way"
        val esHint =
            SlangTranslationAugmenter.resolveSourceLanguageHint(
                text = "no mames",
                knownLang = "en",
                targetLang = "es",
                predictedLang = "en",
                predictedConfidence = 0.91,
                installedLanguages = installed,
                packProvider = provider,
            )
        assertEquals("es", esHint)
        val esToEn = SlangTranslationAugmenter.augment("no mames", esHint!!, "en", provider)
        assertTrue("Expected DirectBypass, got $esToEn", esToEn is SlangAugmentResult.DirectBypass)
        assertEquals("no way", (esToEn as SlangAugmentResult.DirectBypass).translated)

        // 2. "no mames" with known=en, target=fr (with es.vsl1 + fr.vsl1) -> "es" -> two-hop es->fr
        val frChatHint =
            SlangTranslationAugmenter.resolveSourceLanguageHint(
                text = "no mames",
                knownLang = "en",
                targetLang = "fr",
                predictedLang = "en",
                predictedConfidence = 0.90,
                installedLanguages = installed,
                packProvider = provider,
            )
        assertEquals("es", frChatHint)
        val twoHopGolden =
            SlangTranslationAugmenter.augment("no mames", frChatHint!!, "fr", provider)
        assertTrue(twoHopGolden is SlangAugmentResult.DirectBypass)
        assertEquals("pas question", (twoHopGolden as SlangAugmentResult.DirectBypass).translated)

        // Two-hop es -> fr -> "pas possible" with a fr.vsl1 mapping "no way" -> "pas possible".
        val customFrPack =
            makeSyntheticVsl1Pack(
                lang = "fr",
                sec1 = emptyList(),
                sec3 = listOf(SyntheticEntry("no way", "pas possible", "", "")),
            )
        val customPacks = mapOf("es" to esPack, "fr" to customFrPack)
        val customHint =
            SlangTranslationAugmenter.resolveSourceLanguageHint(
                text = "no mames",
                knownLang = "en",
                targetLang = "fr",
                predictedLang = "en",
                predictedConfidence = 0.88,
                installedLanguages = listOf("es", "fr"),
                packProvider = { customPacks[it] },
            )
        assertEquals("es", customHint)
        val twoHopCustom =
            SlangTranslationAugmenter.augment("no mames", customHint!!, "fr") { customPacks[it] }
        assertTrue(twoHopCustom is SlangAugmentResult.DirectBypass)
        assertEquals("pas possible", (twoHopCustom as SlangAugmentResult.DirectBypass).translated)

        // 3. "ntp, nos vemos manana" (ASCII without tilde) with known=en, target=es -> "es"
        val ntpHint =
            SlangTranslationAugmenter.resolveSourceLanguageHint(
                text = "ntp, nos vemos manana",
                knownLang = "en",
                targetLang = "es",
                predictedLang = "en",
                predictedConfidence = 0.82,
                installedLanguages = installed,
                packProvider = provider,
            )
        assertEquals("es", ntpHint)
        val ntpExpanded =
            SlangTranslationAugmenter.augment("ntp, nos vemos manana", ntpHint!!, "en", provider)
        assertEquals(
            SlangAugmentResult.CanonicalizedForNmt("no te preocupes, nos vemos manana"),
            ntpExpanded,
        )

        // 4. Zero false positives on English phrases, bare domains, English sentences, and ordinary
        // Spanish — even if a rogue non-en pack listed English phrases in Sec 1!
        val enPack =
            makeSyntheticVsl1Pack(
                lang = "en",
                sec1 =
                    listOf(
                        SyntheticEntry("no way", "impossible", "no way", ""),
                        SyntheticEntry("no worries", "don't worry", "no worries", ""),
                    ),
                sec3 = emptyList(),
            )
        val rogueEsPack =
            makeSyntheticVsl1Pack(
                lang = "es",
                sec1 =
                    listOf(
                        SyntheticEntry("no way", "no way", "de ninguna manera", ""),
                        SyntheticEntry("no worries", "no worries", "sin problema", ""),
                    ),
                sec3 = emptyList(),
            )
        for (packMap in
            listOf(
                packs,
                mapOf("en" to enPack, "es" to rogueEsPack, "fr" to frPack),
                mapOf("es" to rogueEsPack),
            )) {
            val mapProvider: (String) -> Vsl1PackReader? = { packMap[it] }
            val mapInstalled = packMap.keys.sorted()
            for (englishPhrase in listOf("no way", "no worries", "No way!", "No worries!")) {
                assertNull(
                    "English phrase '$englishPhrase' must never be stolen",
                    SlangTranslationAugmenter.resolveSourceLanguageHint(
                        text = englishPhrase,
                        knownLang = "en",
                        targetLang = "es",
                        predictedLang = "en",
                        predictedConfidence = 0.90,
                        installedLanguages = mapInstalled,
                        packProvider = mapProvider,
                    ),
                )
            }
        }
        assertNull(
            SlangTranslationAugmenter.resolveSourceLanguageHint(
                text = "check pool.ntp.org tomorrow",
                knownLang = "en",
                targetLang = "es",
                predictedLang = "en",
                predictedConfidence = 0.95,
                installedLanguages = installed,
                packProvider = provider,
            )
        )
        assertNull(
            SlangTranslationAugmenter.resolveSourceLanguageHint(
                text = "check ntp tomorrow",
                knownLang = "en",
                targetLang = "es",
                predictedLang = "en",
                predictedConfidence = 0.80,
                installedLanguages = installed,
                packProvider = provider,
            )
        )
        assertNull(
            SlangTranslationAugmenter.resolveSourceLanguageHint(
                text = "mi padre llegó",
                knownLang = "en",
                targetLang = "es",
                predictedLang = "es",
                predictedConfidence = 0.95,
                installedLanguages = installed,
                packProvider = provider,
            )
        )
        assertNull(
            SlangTranslationAugmenter.resolveSourceLanguageHint(
                text = "mi padre llegó",
                knownLang = "en",
                targetLang = "es",
                predictedLang = null,
                predictedConfidence = 0.0,
                installedLanguages = installed,
                packProvider = provider,
            )
        )

        // 5. Cross-platform zero-FP guards (iOS a36278c4 parity):
        // High-confidence English (>= 0.85) never triggers Sec 2; colliding English words/acronyms
        // ("toy", "pr", "pb", "msg", "top", "grave", "super") never trigger Sec 1 or Sec 2 even
        // when present in shipped/synthetic non-en packs; 3rd-language single tokens and entries
        // without a real two-hop target bypass are rejected.
        val collisionEsPack =
            makeSyntheticVsl1Pack(
                lang = "es",
                sec1 =
                    listOf(
                        SyntheticEntry("top", "top", "genial", ""),
                        SyntheticEntry("grave", "serious", "grave", ""),
                        SyntheticEntry("super", "super", "genial", ""),
                        SyntheticEntry("sin puente", "no bridge", "sin puente", ""),
                    ),
                sec2 =
                    listOf(
                        SyntheticEntry("toy", "estoy", "estoy", ""),
                        SyntheticEntry("pr", "para", "para", ""),
                        SyntheticEntry("pb", "problema", "problema", ""),
                        SyntheticEntry("msg", "mensaje", "mensaje", ""),
                        SyntheticEntry("ntp", "no te preocupes", "no te preocupes", ""),
                    ),
                sec3 = emptyList(),
            )
        val collisionPacks = mapOf("es" to collisionEsPack, "fr" to frPack)
        val collisionProvider: (String) -> Vsl1PackReader? = { collisionPacks[it] }
        for (englishCollision in
            listOf(
                "buy a toy",
                "nice toy",
                "open pr",
                "merge pr",
                "new pb",
                "quick msg",
                "top",
                "grave",
                "super",
            )) {
            for (target in listOf("es", "fr")) {
                assertNull(
                    "English collision '$englishCollision' must return null for target=$target",
                    SlangTranslationAugmenter.resolveSourceLanguageHint(
                        text = englishCollision,
                        knownLang = "en",
                        targetLang = target,
                        predictedLang = "en",
                        predictedConfidence = 0.70,
                        installedLanguages = listOf("es", "fr"),
                        packProvider = collisionProvider,
                    ),
                )
            }
        }
        // High-confidence English (>= 0.85) unconditionally blocks Sec 2 even on non-English token.
        assertNull(
            SlangTranslationAugmenter.resolveSourceLanguageHint(
                text = "ntp, nos vemos manana",
                knownLang = "en",
                targetLang = "es",
                predictedLang = "en",
                predictedConfidence = 0.86,
                installedLanguages = listOf("es", "fr"),
                packProvider = collisionProvider,
            )
        )
        // 3rd-language multi-word Sec 1 phrase without a matching two-hop target Sec 3 entry is
        // rejected.
        assertNull(
            SlangTranslationAugmenter.resolveSourceLanguageHint(
                text = "sin puente",
                knownLang = "en",
                targetLang = "fr",
                predictedLang = "en",
                predictedConfidence = 0.60,
                installedLanguages = listOf("es", "fr"),
                packProvider = collisionProvider,
            )
        )
    }

    private data class SyntheticEntry(
        val key: String,
        val primary: String,
        val canon: String,
        val gloss: String,
    )

    private fun makeSyntheticVsl1Pack(
        lang: String,
        sec1: List<SyntheticEntry>,
        sec3: List<SyntheticEntry>,
        sec2: List<SyntheticEntry> = emptyList(),
    ): Vsl1PackReader {
        val pool = ByteArrayOutputStream()
        fun intern(s: String): Pair<Int, Int> {
            val bytes = s.toByteArray(Charsets.UTF_8)
            val off = pool.size()
            pool.write(bytes)
            return off to bytes.size
        }
        fun encodeSection(items: List<SyntheticEntry>): ByteArray {
            val sorted =
                items
                    .map { SlangNormalizer.fnv1a64Str(it.key) to it }
                    .sortedWith(
                        compareBy<Pair<ULong, SyntheticEntry>> { it.first }.thenBy { it.second.key }
                    )
            val buf =
                ByteBuffer.allocate(sorted.size * SlangNormalizer.VSL1_RECORD_SIZE)
                    .order(ByteOrder.LITTLE_ENDIAN)
            for ((hash, spec) in sorted) {
                val (kOff, kLen) = intern(spec.key)
                val (pOff, pLen) = intern(spec.primary)
                val (cOff, cLen) = intern(spec.canon)
                val (gOff, gLen) = intern(spec.gloss)
                buf.putLong(hash.toLong())
                buf.putInt(kOff)
                buf.putShort(kLen.toShort())
                buf.putShort(0)
                buf.putInt(pOff)
                buf.putShort(pLen.toShort())
                buf.putShort(cLen.toShort())
                buf.putInt(cOff)
                buf.putInt(gOff)
                buf.putShort(gLen.toShort())
                buf.putShort(0)
            }
            return buf.array()
        }
        val s1Data = encodeSection(sec1)
        val s2Data = encodeSection(sec2)
        val s3Data = encodeSection(sec3)
        val poolData = pool.toByteArray()
        val s1Off = SlangNormalizer.VSL1_HEADER_SIZE
        val s2Off = s1Off + s1Data.size
        val s3Off = s2Off + s2Data.size
        val poolOff = s3Off + s3Data.size

        val payload = ByteArrayOutputStream()
        payload.write(s1Data)
        payload.write(s2Data)
        payload.write(s3Data)
        payload.write(poolData)
        val payloadBytes = payload.toByteArray()

        val crc = CRC32().apply { update(payloadBytes) }.value.toInt()
        val header =
            ByteBuffer.allocate(SlangNormalizer.VSL1_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        header.put(
            byteArrayOf('V'.code.toByte(), 'S'.code.toByte(), 'L'.code.toByte(), '1'.code.toByte())
        )
        header.putShort(1)
        header.putShort(0)
        val langBytes = lang.toByteArray(Charsets.UTF_8)
        val paddedLang = ByteArray(8)
        langBytes.copyInto(paddedLang, 0, 0, minOf(8, langBytes.size))
        header.put(paddedLang)
        header.putInt(s1Off)
        header.putInt(sec1.size)
        header.putInt(s2Off)
        header.putInt(sec2.size)
        header.putInt(s3Off)
        header.putInt(sec3.size)
        header.putInt(poolOff)
        header.putInt(poolData.size)
        header.putInt(crc)
        header.put(ByteArray(12))

        val full = ByteArray(header.capacity() + payloadBytes.size)
        header.array().copyInto(full, 0)
        payloadBytes.copyInto(full, header.capacity())
        return Vsl1PackReader.fromBytes(full)
    }
}
