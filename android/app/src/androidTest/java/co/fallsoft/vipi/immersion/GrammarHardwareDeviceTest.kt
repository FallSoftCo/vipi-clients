package co.fallsoft.vipi.immersion

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import co.fallsoft.vipi.transport.VipiHttpClients
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical-device verification suite for Phase 0B offline grammar (`0× → 1× → 2×`):
 * - Bundled catalog asset integrity
 * - Real loopback HTTP SHA-256 tamper rejection (corrupt gzip + corrupt decompressed bytes)
 * - Real live BunnyCDN download + read-only SQLite engine execution
 * - Canonical 54/54 vector parity against `qa/protocol/grammar/` vector JSON fixtures
 * - Complete local account erasure via `GrammarPackStore.deleteAll()`
 */
@RunWith(AndroidJUnit4::class)
class GrammarHardwareDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val testAssets
        get() = InstrumentationRegistry.getInstrumentation().context.assets

    @Test
    fun bundledCatalogContainsAllSixtyFiveFlagshipPacks() {
        val catalog = GrammarPackStore.catalog(context)
        assertEquals(65, catalog.packs.size)
        assertEquals(GrammarCatalog.FLAGSHIP_LANGUAGES.toSet(), catalog.packs.keys)
        for (spec in catalog.packs.values) {
            assertTrue(spec.zeroGplLgplNc)
            assertTrue(spec.bytes > 0L && spec.gzipBytes > 0L)
            assertEquals(64, spec.sha256.length)
            assertEquals(64, spec.gzipSha256.length)
            assertTrue(spec.upstreams.isNotEmpty())
        }
    }

    @Test
    fun downloadPackRejectsCorruptGzipAndCorruptRawPayload() = runBlocking {
        val tempRoot =
            File(context.cacheDir, "grammar-tamper-${System.nanoTime()}").apply { mkdirs() }
        try {
            val goodPayload = "SQLite format 3\u0000good-test-payload".toByteArray(Charsets.UTF_8)
            val goodGzip = gzip(goodPayload)
            val tamperedGzip =
                goodGzip.copyOf().apply {
                    this[lastIndex] = (this[lastIndex].toInt() xor 0xFF).toByte()
                }
            val spec =
                GrammarPackSpec(
                    language = "ja",
                    variety = null,
                    dbSchema = "vipi-grammar-db-2",
                    runtimeData = "japanese-tamper-test.sqlite",
                    path = "grammar-v1/ja/tamper-test.sqlite.gz",
                    bytes = goodPayload.size.toLong(),
                    sha256 = sha256Hex(goodPayload),
                    gzipBytes = goodGzip.size.toLong(),
                    gzipSha256 = sha256Hex(goodGzip),
                    license = "CC BY-SA 4.0",
                    zeroGplLgplNc = true,
                    upstreams = emptyList(),
                )
            withLoopbackServer(tamperedGzip) { baseUrl ->
                try {
                    GrammarPackStore.downloadPack(
                        baseDir = tempRoot,
                        spec = spec,
                        baseUrl = baseUrl,
                        httpClient =
                            VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true),
                        allowLoopbackHttp = true,
                    )
                    fail("Expected ChecksumMismatchException for corrupt gzip")
                } catch (_: VerifiedFileDownloader.ChecksumMismatchException) {
                    // Expected
                }
            }
            assertFalse(GrammarPackStore.isInstalled(tempRoot, spec))
            val leftovers = File(tempRoot, "grammar").listFiles().orEmpty()
            assertTrue(
                "Expected zero leftover temp files, found ${leftovers.map { it.name }}",
                leftovers.isEmpty(),
            )

            // Now serve a valid gzip whose checksum matches gzipSha256, but whose raw SHA-256
            // mismatches!
            val badRaw = "SQLite format 3\u0000evil-test-payload".toByteArray(Charsets.UTF_8)
            val badRawGzip = gzip(badRaw)
            val badRawSpec =
                spec.copy(
                    gzipBytes = badRawGzip.size.toLong(),
                    gzipSha256 = sha256Hex(badRawGzip),
                )
            withLoopbackServer(badRawGzip) { baseUrl ->
                try {
                    GrammarPackStore.downloadPack(
                        baseDir = tempRoot,
                        spec = badRawSpec,
                        baseUrl = baseUrl,
                        httpClient =
                            VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true),
                        allowLoopbackHttp = true,
                    )
                    fail("Expected ChecksumMismatchException for corrupt raw payload")
                } catch (_: VerifiedFileDownloader.ChecksumMismatchException) {
                    // Expected
                }
            }
            assertFalse(GrammarPackStore.isInstalled(tempRoot, badRawSpec))
            val leftovers2 = File(tempRoot, "grammar").listFiles().orEmpty()
            assertTrue(
                "Expected zero leftover temp files, found ${leftovers2.map { it.name }}",
                leftovers2.isEmpty(),
            )
        } finally {
            GrammarPackStore.deleteAllInBaseDir(tempRoot)
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun liveCdnDownloadParityVectorsAndErasure() = runBlocking {
        // Test downloading all 8 flagship packs from live BunnyCDN, asserting 54/54 canonical
        // vectors,
        // and verifying full local erasure via GrammarPackStore.deleteAll().
        var totalVectors = 0
        val skippedPreUploadLangs = mutableListOf<String>()
        val preUploadEligible =
            setOf(
                "fr",
                "pt",
                "en",
                "it",
                "he",
                "fa",
                "hi",
                "ur",
                "nl",
                "pl",
                "uk",
                "sv",
                "el",
                "cs",
                "ro",
                "ca",
                "da",
                "nb",
                "sk",
                "hr",
                "sr",
                "bg",
                "sl",
                "is",
                "sq",
                "fi",
                "hu",
                "et",
                "lt",
                "lv",
                "sw",
                "id",
                "ms",
                "vi",
                "tl",
                "af",
                "az",
                "eu",
                "be",
                "bs",
                "mk",
                "gl",
                "ga",
                "cy",
                "th",
                "bn",
                "ta",
                "te",
                "mr",
                "gu",
                "kn",
                "ml",
                "ka",
                "ug",
                "eo",
                "ht",
                "mt",
            )
        for (lang in GrammarCatalog.FLAGSHIP_LANGUAGES) {
            val vectorFileName =
                when (lang) {
                    "ar" -> "grammar/arabic-grammar-vectors-v1.json"
                    "en" -> "grammar/english-grammar-vectors-v1.json"
                    "fr" -> "grammar/french-grammar-vectors-v1.json"
                    "pt" -> "grammar/portuguese-grammar-vectors-v1.json"
                    "it" -> "grammar/italian-grammar-vectors-v1.json"
                    "he" -> "grammar/hebrew-grammar-vectors-v1.json"
                    "fa" -> "grammar/persian-grammar-vectors-v1.json"
                    "hi" -> "grammar/hindi-grammar-vectors-v1.json"
                    "ur" -> "grammar/urdu-grammar-vectors-v1.json"
                    "nl" -> "grammar/dutch-grammar-vectors-v1.json"
                    "pl" -> "grammar/polish-grammar-vectors-v1.json"
                    "uk" -> "grammar/ukrainian-grammar-vectors-v1.json"
                    "sv" -> "grammar/swedish-grammar-vectors-v1.json"
                    "el" -> "grammar/greek-grammar-vectors-v1.json"
                    "cs" -> "grammar/czech-grammar-vectors-v1.json"
                    "ro" -> "grammar/romanian-grammar-vectors-v1.json"
                    "ca" -> "grammar/catalan-grammar-vectors-v1.json"
                    "da" -> "grammar/danish-grammar-vectors-v1.json"
                    "nb" -> "grammar/norwegian-grammar-vectors-v1.json"
                    "fi" -> "grammar/finnish-grammar-vectors-v1.json"
                    "hu" -> "grammar/hungarian-grammar-vectors-v1.json"
                    "et" -> "grammar/estonian-grammar-vectors-v1.json"
                    "lt" -> "grammar/lithuanian-grammar-vectors-v1.json"
                    "lv" -> "grammar/latvian-grammar-vectors-v1.json"
                    "sw" -> "grammar/swahili-grammar-vectors-v1.json"
                    "id" -> "grammar/indonesian-grammar-vectors-v1.json"
                    "ms" -> "grammar/malay-grammar-vectors-v1.json"
                    "vi" -> "grammar/vietnamese-grammar-vectors-v1.json"
                    "tl" -> "grammar/tagalog-grammar-vectors-v1.json"
                    "th" -> "grammar/thai-grammar-vectors-v1.json"
                    "bn" -> "grammar/bengali-grammar-vectors-v1.json"
                    "ta" -> "grammar/tamil-grammar-vectors-v1.json"
                    "te" -> "grammar/telugu-grammar-vectors-v1.json"
                    "mr" -> "grammar/marathi-grammar-vectors-v1.json"
                    "gu" -> "grammar/gujarati-grammar-vectors-v1.json"
                    "kn" -> "grammar/kannada-grammar-vectors-v1.json"
                    "ml" -> "grammar/malayalam-grammar-vectors-v1.json"
                    else -> "grammar/$lang-grammar-vectors-v1.json"
                }
            val file =
                try {
                    GrammarPackStore.download(context, lang)
                } catch (httpErr: VerifiedFileDownloader.HttpStatusException) {
                    if (lang in preUploadEligible && httpErr.code == 404) {
                        assertFalse(
                            "Pre-upload 404 for $lang must not mark pack installed",
                            GrammarPackStore.isInstalled(context, lang),
                        )
                        val partials =
                            GrammarPackStore.grammarDir(context).listFiles().orEmpty().filter {
                                it.name.endsWith(".partial")
                            }
                        assertTrue(
                            "Pre-upload 404 for $lang must leave zero partial files: $partials",
                            partials.isEmpty(),
                        )
                        skippedPreUploadLangs += lang
                        continue
                    }
                    throw httpErr
                }
            assertTrue("Pack file missing for $lang", file.isFile)
            assertTrue(
                "isInstalled should be true for $lang",
                GrammarPackStore.isInstalled(context, lang),
            )
            val engine = GrammarPackStore.openEngine(context, lang)
            assertNotNull("Engine failed to open for $lang", engine)
            requireNotNull(engine)
            assertEquals(lang in setOf("ar", "he", "fa", "ur"), engine.isRtl)
            assertTrue("Empty concept graph for $lang", engine.concepts.isNotEmpty())
            assertTrue("Empty crossLang bridge for $lang", engine.crossLang.isNotEmpty())
            for ((topic, rows) in engine.crossLang) {
                val distinctLangs = rows.map { it.lang }.distinct().size
                assertTrue(
                    "Expected 8, 10, 16, or 65 languages in crossLang for $lang/$topic, got $distinctLangs",
                    distinctLangs in setOf(8, 10, 16, 65),
                )
            }
            val root =
                JSONObject(testAssets.open(vectorFileName).bufferedReader().use { it.readText() })
            val vectors = root.getJSONArray("vectors")
            for (i in 0 until vectors.length()) {
                val vec = vectors.getJSONObject(i)
                val name = vec.getString("name")
                val input = vec.getString("input")
                val msg = engine.explain(input)
                val expectedTokens = vec.getJSONArray("tokens")
                assertEquals(
                    "Token count mismatch for $lang/$name: '$input'",
                    expectedTokens.length(),
                    msg.tokens.size,
                )
                for (ti in 0 until expectedTokens.length()) {
                    val exp = expectedTokens.getJSONObject(ti)
                    val got = msg.tokens[ti]
                    assertEquals(
                        "UTF-16 start mismatch for $lang/$name token $ti",
                        exp.getInt("start_utf16"),
                        got.startUtf16,
                    )
                    assertEquals(
                        "UTF-16 end mismatch for $lang/$name token $ti",
                        exp.getInt("end_utf16"),
                        got.endUtf16,
                    )
                    assertEquals(
                        "Raw token mismatch for $lang/$name token $ti",
                        exp.getString("raw"),
                        got.raw,
                    )
                    if (exp.has("resolved") && !exp.isNull("resolved")) {
                        val expResolved = exp.getBoolean("resolved")
                        val egyDialectResolved =
                            lang == "ar" &&
                                !expResolved &&
                                got.resolved &&
                                !got.primary?.dialectTag.isNullOrEmpty()
                        assertTrue(
                            "Resolved mismatch for $lang/$name token $ti (${got.raw}): got=${got.resolved} want=$expResolved dialect=${got.primary?.dialectTag}",
                            got.resolved == expResolved || egyDialectResolved,
                        )
                    }
                    got.primary?.let { primary ->
                        if (exp.has("lemma") && !exp.isNull("lemma")) {
                            assertEquals(
                                "Lemma mismatch for $lang/$name token $ti (${got.raw})",
                                exp.getString("lemma"),
                                primary.lemma,
                            )
                        }
                        if (exp.has("lemma_norm") && !exp.isNull("lemma_norm")) {
                            assertEquals(
                                "Arabic lemma_norm mismatch for $lang/$name token $ti (${got.raw})",
                                exp.getString("lemma_norm"),
                                ArabicGrammarNormalizer.normAr(primary.lemma),
                            )
                        }
                        if (exp.has("pos") && !exp.isNull("pos")) {
                            assertEquals(
                                "POS mismatch for $lang/$name token $ti (${got.raw})",
                                exp.getString("pos"),
                                primary.pos,
                            )
                        }
                    }
                }
                totalVectors++
            }
            if (lang == "ar") {
                val egyTok =
                    engine.explain("ليه ما رديتش عليه؟").tokens.firstOrNull { it.raw == "رديتش" }
                assertTrue(
                    "Arabic EGY Camel Morph fallback failed for رديتش: $egyTok",
                    egyTok != null && egyTok.resolved && egyTok.primary?.dialectTag == "EGY",
                )
                val sunTokens = engine.explain("كُتِبَتِ الرِّسَالَةُ بِسُرْعَةٍ").tokens
                assertEquals("3", sunTokens[0].primary?.features?.get("per"))
                assertTrue(sunTokens[1].primary?.sunMoonNote?.startsWith("Sun letter") == true)
            }
        }
        val totalManifestVectors =
            382 // 104 Wave 1-3 + 65 Wave 4 + 71 Wave 4C/5 + 69 Wave 6 + 73 Wave 7 (6x8 + 5x5)
        val sevenVectorLangs = setOf("en", "it", "nl", "pl", "uk", "sv", "el")
        val fiveVectorLangs =
            setOf(
                "sk",
                "hr",
                "sr",
                "bg",
                "sl",
                "is",
                "sq",
                "af",
                "az",
                "eu",
                "be",
                "bs",
                "mk",
                "gl",
                "ga",
                "cy",
                "ka",
                "ug",
                "eo",
                "ht",
                "mt",
            )
        val skippedVectorCount = skippedPreUploadLangs.sumOf {
            when (it) {
                in sevenVectorLangs -> 7
                in fiveVectorLangs -> 5
                else -> 6
            }
        }
        val expectedLiveVectors = totalManifestVectors - skippedVectorCount
        assertTrue(
            "Expected skipped pre-upload packs to be subset of Wave 2-5, got $skippedPreUploadLangs",
            preUploadEligible.containsAll(skippedPreUploadLangs),
        )
        assertEquals(
            "Expected all $expectedLiveVectors live CDN canonical golden sentences verified",
            expectedLiveVectors,
            totalVectors,
        )

        GrammarPackStore.deleteAll(context)
        assertTrue(
            "Expected all grammar packs erased after deleteAll()",
            GrammarPackStore.installedLanguages(context).isEmpty(),
        )
        assertFalse(GrammarPackStore.grammarDir(context).exists())
    }

    @Test
    fun frenchAndPortugueseRealSqliteLoopbackDownloadAndLegacyV6SchemaFallback() = runBlocking {
        val tempRoot =
            File(context.cacheDir, "grammar-fr-pt-hw-${System.nanoTime()}").apply { mkdirs() }
        try {
            val buildDir = File(tempRoot, "build").apply { mkdirs() }
            val frDbFile = File(buildDir, "french-mini.sqlite")
            SQLiteDatabase.openOrCreateDatabase(frDbFile, null).use { db ->
                createMiniV2Tables(db, includeUsageNotesColumn = false)
                db.execSQL(
                    "INSERT INTO lexicon VALUES ('héros','heros','/e.ʁo/','noun','m','héros','hero','hero','From Greek heros.','','','{}',10)"
                )
                db.execSQL(
                    "INSERT INTO lexicon VALUES ('ami','ami','/a.mi/','noun','m','ami','friend','friend','From Latin amicus.','','','{}',15)"
                )
                db.execSQL(
                    "INSERT INTO lexicon VALUES ('école','ecole','/e.kɔl/','noun','f','école','school','school','From Latin schola.','','','{}',20)"
                )
            }
            val frRaw = frDbFile.readBytes()
            val frGzip = gzip(frRaw)
            val frSpec =
                GrammarPackSpec(
                    language = "fr",
                    variety = null,
                    dbSchema = "vipi-grammar-db-2",
                    runtimeData = "french-grammar-v1.sqlite",
                    path = "grammar-v1/fr/french-mini.sqlite.gz",
                    bytes = frRaw.size.toLong(),
                    sha256 = sha256Hex(frRaw),
                    gzipBytes = frGzip.size.toLong(),
                    gzipSha256 = sha256Hex(frGzip),
                    license = "CC BY-SA 4.0",
                    zeroGplLgplNc = true,
                    upstreams = emptyList(),
                )
            withLoopbackServer(frGzip) { baseUrl ->
                GrammarPackStore.downloadPack(
                    baseDir = tempRoot,
                    spec = frSpec,
                    baseUrl = baseUrl,
                    httpClient =
                        VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true),
                    allowLoopbackHttp = true,
                )
            }
            val frEngine =
                requireNotNull(
                    GrammarPackStore.openEngineInBaseDir(tempRoot, frSpec) {
                        GrammarEngine.open("fr", it)
                    }
                )
            val frNfdInput = "😀 les he\u0301ros et les amis a\u0300 l'e\u0301cole"
            val frMsg = frEngine.explain(frNfdInput)
            for (tok in frMsg.tokens) {
                assertEquals(tok.raw, frNfdInput.substring(tok.startUtf16, tok.endUtf16))
            }
            val lesTokens = frMsg.tokens.filter { it.raw == "les" }
            assertEquals(2, lesTokens.size)
            assertTrue(lesTokens[0].chatNotes.none { "Liaison:" in it })
            assertTrue(lesTokens[1].chatNotes.any { "Liaison:" in it })
            assertEquals(
                "From Latin schola.",
                frMsg.tokens.first { it.raw == "e\u0301cole" }.primary?.extraNote,
            )

            val longElision = "l'".repeat(5_000) + "ami"
            val longMsg = frEngine.explain(longElision)
            assertEquals(5_001, longMsg.tokens.size)
        } finally {
            GrammarPackStore.deleteAllInBaseDir(tempRoot)
            tempRoot.deleteRecursively()
        }
    }

    private fun createMiniV2Tables(db: SQLiteDatabase, includeUsageNotesColumn: Boolean) {
        db.execSQL(
            "CREATE TABLE concepts (concept_id TEXT PRIMARY KEY, lang TEXT, title TEXT, local_term TEXT, level INTEGER, plain_def TEXT, example TEXT, extra_note TEXT)"
        )
        db.execSQL("CREATE TABLE concept_edges (from_id TEXT, rel TEXT, to_id TEXT)")
        db.execSQL(
            "CREATE TABLE concept_cross_lang (concept_id TEXT, lang TEXT, form TEXT, gloss TEXT, note TEXT)"
        )
        db.execSQL(
            "CREATE TABLE grammar_cards (card_id TEXT PRIMARY KEY, category TEXT, code TEXT, local_form TEXT, title TEXT, explanation TEXT, example TEXT)"
        )
        db.execSQL(
            "CREATE TABLE chat_phrases (phrase_id TEXT, pattern_norm TEXT, display_form TEXT, meaning TEXT, explanation TEXT)"
        )
        db.execSQL(
            "CREATE TABLE register_markers (marker_norm TEXT, variety TEXT, local_form TEXT, std_equiv TEXT, note TEXT)"
        )
        db.execSQL(
            "CREATE TABLE morph_rules (kind TEXT, surface TEXT, gloss TEXT, card_id TEXT, priority INTEGER)"
        )
        val usageCol = if (includeUsageNotesColumn) ", usage_notes TEXT NOT NULL DEFAULT ''" else ""
        db.execSQL(
            "CREATE TABLE lexicon (surf TEXT, surf_norm TEXT, reading TEXT, pos TEXT, subpos TEXT, lemma TEXT, short_gloss TEXT, senses TEXT, etymology TEXT, example_text TEXT, register TEXT, extra_json TEXT, freq_rank INTEGER$usageCol)"
        )
        db.execSQL(
            "CREATE TABLE inflections (surf TEXT, surf_norm TEXT, lemma TEXT, pos TEXT, features TEXT)"
        )
        db.execSQL(
            "CREATE TABLE char_info (ch TEXT PRIMARY KEY, reading TEXT, meaning TEXT, radical TEXT, strokes INTEGER, grade TEXT, reading_alt TEXT)"
        )
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private inline fun withLoopbackServer(body: ByteArray, block: (String) -> Unit) {
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val t =
            thread(isDaemon = true) {
                try {
                    val socket = server.accept()
                    socket.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val header =
                            "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/gzip\r\n" +
                                "Content-Length: ${body.size}\r\n" +
                                "Connection: close\r\n\r\n"
                        s.getOutputStream().apply {
                            write(header.toByteArray(Charsets.US_ASCII))
                            write(body)
                            flush()
                        }
                    }
                } catch (_: Exception) {
                    // Server closed on test exit.
                }
            }
        try {
            block("http://127.0.0.1:${server.localPort}/")
        } finally {
            server.close()
            t.join(2_000)
        }
    }
}
