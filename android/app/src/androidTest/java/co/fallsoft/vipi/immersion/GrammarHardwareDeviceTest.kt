package co.fallsoft.vipi.immersion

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
    fun bundledCatalogContainsAllTenFlagshipPacks() {
        val catalog = GrammarPackStore.catalog(context)
        assertEquals(10, catalog.packs.size)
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
        for (lang in GrammarCatalog.FLAGSHIP_LANGUAGES) {
            val file = GrammarPackStore.download(context, lang)
            assertTrue("Pack file missing for $lang", file.isFile)
            assertTrue(
                "isInstalled should be true for $lang",
                GrammarPackStore.isInstalled(context, lang),
            )
            val engine = GrammarPackStore.openEngine(context, lang)
            assertNotNull("Engine failed to open for $lang", engine)
            requireNotNull(engine)
            assertEquals(lang == "ar", engine.isRtl)
            assertTrue("Empty concept graph for $lang", engine.concepts.isNotEmpty())
            assertTrue("Empty crossLang bridge for $lang", engine.crossLang.isNotEmpty())
            for ((topic, rows) in engine.crossLang) {
                val distinctLangs = rows.map { it.lang }.distinct().size
                assertTrue(
                    "Expected 8 or 10 languages in crossLang for $lang/$topic, got $distinctLangs",
                    distinctLangs in setOf(8, 10),
                )
            }
            val vectorFileName =
                when (lang) {
                    "ar" -> "grammar/arabic-grammar-vectors-v1.json"
                    "fr" -> "grammar/french-grammar-vectors-v1.json"
                    "pt" -> "grammar/portuguese-grammar-vectors-v1.json"
                    else -> "grammar/$lang-grammar-vectors-v1.json"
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
        assertEquals("Expected all 66 canonical golden sentences verified", 66, totalVectors)

        GrammarPackStore.deleteAll(context)
        assertTrue(
            "Expected all grammar packs erased after deleteAll()",
            GrammarPackStore.installedLanguages(context).isEmpty(),
        )
        assertFalse(GrammarPackStore.grammarDir(context).exists())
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
