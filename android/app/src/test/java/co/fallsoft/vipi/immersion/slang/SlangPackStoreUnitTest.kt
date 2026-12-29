package co.fallsoft.vipi.immersion.slang

import co.fallsoft.vipi.core.slang.SlangCatalog
import co.fallsoft.vipi.core.slang.SlangJsonParser
import co.fallsoft.vipi.core.slang.SlangPackSpec
import co.fallsoft.vipi.core.slang.Vsl1PackReader
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.HybridLocalTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.IncrementalWords
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.SlangCatalogLoader
import co.fallsoft.vipi.immersion.SlangPackLookupProvider
import co.fallsoft.vipi.immersion.SlangPackStore
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import co.fallsoft.vipi.transport.VipiHttpClients
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class SlangPackStoreUnitTest {
    private lateinit var tempDir: File
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private lateinit var esRaw: ByteArray
    private lateinit var esGz: ByteArray

    @Before
    fun setUp() {
        SlangPackStore.clearCacheForTest()
        tempDir = Files.createTempDirectory("vipi-slang-store-test").toFile()
        esRaw = loadGoldenPackBytes("es")
        esGz = gzipBytes(esRaw)
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
        SlangPackStore.deleteAllInBaseDir(tempDir)
        tempDir.deleteRecursively()
    }

    @Suppress("UNCHECKED_CAST")
    private fun loadGoldenPackBytes(lang: String): ByteArray {
        val candidates =
            listOf(
                File("../../qa/protocol/slang-norm-vectors-v1.json"),
                File("../qa/protocol/slang-norm-vectors-v1.json"),
                File("qa/protocol/slang-norm-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error(
                    "Could not locate slang-norm-vectors-v1.json from ${File(".").absolutePath}"
                )
        val root = checkNotNull(SlangJsonParser(file.readText(Charsets.UTF_8)).parseRootObject())
        val packs = root["packs"] as Map<String, Any?>
        val meta = packs[lang] as Map<String, Any?>
        return Base64.getDecoder().decode(meta["base64"] as String)
    }

    private fun gzipBytes(raw: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(raw) }
        return bos.toByteArray()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun specFor(
        lang: String,
        raw: ByteArray,
        gz: ByteArray,
        rawBytesOverride: Long = raw.size.toLong(),
        rawShaOverride: String = sha256(raw),
        gzipShaOverride: String = sha256(gz),
    ): SlangPackSpec {
        val sha8 = gzipShaOverride.take(8)
        return SlangPackSpec(
            lang = lang,
            languageName = lang,
            remotePath = "slang-v1/$lang/slang-$lang-v1-$sha8.vsl1.gz",
            rawBytes = rawBytesOverride,
            rawSha256 = rawShaOverride,
            gzipBytes = gz.size.toLong(),
            gzipSha256 = gzipShaOverride,
            sec1Count = 0,
            sec2Count = 0,
            sec3Count = 0,
            payloadCrc32 = "",
        )
    }

    @Test
    fun downloadsVerifiesInstallsAtomicallyAndServesFromCache() = runBlocking {
        val spec = specFor("es", esRaw, esGz)
        server.createContext("/${spec.remotePath}") { exchange ->
            exchange.sendResponseHeaders(200, esGz.size.toLong())
            exchange.responseBody.use { it.write(esGz) }
        }
        val client = VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true)
        val installed =
            SlangPackStore.downloadPack(
                baseDir = tempDir,
                spec = spec,
                baseUrl = baseUrl,
                httpClient = client,
                allowLoopbackHttp = true,
            )
        assertTrue(installed.isFile)
        assertEquals(esRaw.size.toLong(), installed.length())
        assertTrue(SlangPackStore.isInstalled(tempDir, spec))
        assertTrue(
            SlangPackStore.slangDir(tempDir).listFiles().orEmpty().none {
                it.name.endsWith(".partial")
            }
        )

        val reader = SlangPackStore.getInstalledPackInBaseDir(tempDir, spec)
        assertNotNull(reader)
        val hit = reader!!.lookupWholeUtterance("no mames")
        assertNotNull(hit)
        assertEquals("no way", hit!!.first.primary)
        assertEquals(1, SlangPackStore.cachedReaderCountForTest())

        // Account erasure wipes cache and files completely.
        SlangPackStore.deleteAllInBaseDir(tempDir)
        assertEquals(0, SlangPackStore.cachedReaderCountForTest())
        assertFalse(SlangPackStore.isInstalled(tempDir, spec))
        assertFalse(SlangPackStore.slangDir(tempDir).exists())
    }

    @Test
    fun rejectsCorruptGzipChecksumWithoutLeavingPartials() = runBlocking {
        val spec = specFor("es", esRaw, esGz, gzipShaOverride = "0".repeat(64))
        server.createContext("/${spec.remotePath}") { exchange ->
            exchange.sendResponseHeaders(200, esGz.size.toLong())
            exchange.responseBody.use { it.write(esGz) }
        }
        val client = VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true)
        try {
            SlangPackStore.downloadPack(tempDir, spec, baseUrl, client, allowLoopbackHttp = true)
            fail("Expected ChecksumMismatchException")
        } catch (_: VerifiedFileDownloader.ChecksumMismatchException) {
            // Expected
        }
        assertFalse(SlangPackStore.isInstalled(tempDir, spec))
        assertTrue(
            SlangPackStore.slangDir(tempDir).listFiles().orEmpty().none {
                it.name.endsWith(".partial")
            }
        )
    }

    @Test
    fun rejectsDecompressionBombExceedingRawBytes() = runBlocking {
        val bombRaw = ByteArray(128 * 1024) { 'A'.code.toByte() }
        val bombGz = gzipBytes(bombRaw)
        val spec = specFor("es", bombRaw, bombGz, rawBytesOverride = 4096L)
        server.createContext("/${spec.remotePath}") { exchange ->
            exchange.sendResponseHeaders(200, bombGz.size.toLong())
            exchange.responseBody.use { it.write(bombGz) }
        }
        val client = VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true)
        try {
            SlangPackStore.downloadPack(tempDir, spec, baseUrl, client, allowLoopbackHttp = true)
            fail("Expected SizeExceededException")
        } catch (_: VerifiedFileDownloader.SizeExceededException) {
            // Expected
        }
        assertFalse(SlangPackStore.isInstalled(tempDir, spec))
    }

    @Test
    fun rejectsRawSha256MismatchEvenWhenGzipMatches() = runBlocking {
        val spec = specFor("es", esRaw, esGz, rawShaOverride = "f".repeat(64))
        server.createContext("/${spec.remotePath}") { exchange ->
            exchange.sendResponseHeaders(200, esGz.size.toLong())
            exchange.responseBody.use { it.write(esGz) }
        }
        val client = VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true)
        try {
            SlangPackStore.downloadPack(tempDir, spec, baseUrl, client, allowLoopbackHttp = true)
            fail("Expected ChecksumMismatchException")
        } catch (_: VerifiedFileDownloader.ChecksumMismatchException) {
            // Expected
        }
        assertFalse(SlangPackStore.isInstalled(tempDir, spec))
    }

    @Test
    fun refusesHttpRedirectsAndNonHttpsUrls() = runBlocking {
        val spec = specFor("es", esRaw, esGz)
        server.createContext("/${spec.remotePath}") { exchange ->
            exchange.responseHeaders.add("Location", "$baseUrl/redirected.vsl1.gz")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        val client = VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true)
        try {
            SlangPackStore.downloadPack(tempDir, spec, baseUrl, client, allowLoopbackHttp = true)
            fail("Expected InsecureRedirectException")
        } catch (_: VerifiedFileDownloader.InsecureRedirectException) {
            // Expected
        }

        try {
            SlangPackStore.downloadPack(
                baseDir = tempDir,
                spec = spec,
                baseUrl = "http://voices.mambovipi.app",
                httpClient = client,
                allowLoopbackHttp = false,
            )
            fail("Expected IllegalArgumentException for non-HTTPS URL")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }

    @Test
    fun handlesMissingOrInvalidCatalogGracefully() {
        assertEquals(SlangCatalog.empty(), SlangCatalogLoader.parseOrEmpty(""))
        assertEquals(SlangCatalog.empty(), SlangCatalogLoader.parseOrEmpty("not-json"))
        assertEquals(
            SlangCatalog.empty(),
            SlangCatalogLoader.parseOrEmpty("""{"schema":"wrong","packs":[]}"""),
        )
    }

    @Test
    fun deleteAllCancelsPrefetchAndPreventsInFlightDownloadResurrection() = runBlocking {
        val spec = specFor("es", esRaw, esGz)
        val requestStarted = CountDownLatch(1)
        val releaseResponse = CountDownLatch(1)
        server.createContext("/${spec.remotePath}") { exchange ->
            requestStarted.countDown()
            releaseResponse.await(5, TimeUnit.SECONDS)
            exchange.sendResponseHeaders(200, esGz.size.toLong())
            exchange.responseBody.use { it.write(esGz) }
        }
        val client = VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true)

        val prefetchJob = SlangPackStore.launchPrefetchJobForTest { delay(30_000L) }
        val inFlight =
            async(Dispatchers.IO) {
                SlangPackStore.downloadPack(
                    baseDir = tempDir,
                    spec = spec,
                    baseUrl = baseUrl,
                    httpClient = client,
                    allowLoopbackHttp = true,
                )
            }
        assertTrue(requestStarted.await(5, TimeUnit.SECONDS))

        SlangPackStore.deleteAllInBaseDir(tempDir)
        assertTrue("Expected deleteAll to cancel active prefetch job", prefetchJob.isCancelled)
        releaseResponse.countDown()

        try {
            inFlight.await()
            fail("Expected CancellationException when deleteAll raced download")
        } catch (_: CancellationException) {
            // Expected: deleteEpoch prevented stale atomicReplaceFile/cache insertion.
        }
        assertFalse(SlangPackStore.isInstalled(tempDir, spec))
        assertEquals(0, SlangPackStore.cachedReaderCountForTest())
        val remaining = SlangPackStore.slangDir(tempDir).listFiles().orEmpty()
        assertTrue(
            "Expected no resurrected files, found ${remaining.map { it.name }}",
            remaining.isEmpty(),
        )

        // Subsequent download after deleteAll still succeeds cleanly.
        val afterClear =
            SlangPackStore.downloadPack(
                baseDir = tempDir,
                spec = spec,
                baseUrl = baseUrl,
                httpClient = client,
                allowLoopbackHttp = true,
            )
        assertTrue(afterClear.isFile)
        assertTrue(SlangPackStore.isInstalled(tempDir, spec))
    }

    @Test
    fun hybridLocalTranslationBypassesSlangAndCanonicalizesShorthand() = runBlocking {
        val esReader = Vsl1PackReader.fromBytes(esRaw)
        val frReader = Vsl1PackReader.fromBytes(loadGoldenPackBytes("fr"))
        val packs = mapOf("es" to esReader, "fr" to frReader)
        val seenByFallback = ArrayList<String>()
        val recorder =
            object : LanguageTranslation {
                override suspend fun prepare(
                    source: String,
                    target: String,
                    cellularAllowed: Boolean,
                ) = Unit

                override suspend fun isReady(source: String, target: String): Boolean = true

                override suspend fun translate(
                    text: String,
                    source: String,
                    target: String,
                ): String {
                    seenByFallback.add(text)
                    return "NMT:$text"
                }

                override fun close() = Unit
            }
        val hybrid =
            HybridLocalTranslation(
                fallback = recorder,
                genAi = null,
                bergamot = null,
                slangPackProvider = { packs[it] },
            )
        // Direct Sec 1 bypass (no NMT call)
        assertEquals("haha, what's up? 😂", hybrid.translate("haha, ¿qué onda? 😂", "es", "en"))
        assertTrue(seenByFallback.isEmpty())
        // Two-hop Sec 1 -> Sec 3 bypass (es -> en -> fr)
        assertEquals("pas question", hybrid.translate("no mames", "es", "fr"))
        assertTrue(seenByFallback.isEmpty())
        // Sec 2 shorthand canonicalization before NMT
        assertEquals(
            "NMT:no te preocupes, nos vemos mañana",
            hybrid.translate("ntp, nos vemos mañana", "es", "en"),
        )
        assertEquals(listOf("no te preocupes, nos vemos mañana"), seenByFallback)
        // Ordinary text passes through untouched
        assertEquals("NMT:mi padre llegó", hybrid.translate("mi padre llegó", "es", "en"))
        assertEquals("mi padre llegó", seenByFallback.last())
        // Single-word contextual probe bypasses slang augmentation completely
        assertEquals(
            "NMT:chapeau",
            hybrid.translateWordInContext("chapeau", "Il porte un chapeau.", "fr", "en"),
        )
        assertEquals("chapeau", seenByFallback.last())
    }

    @Test
    fun installedLanguagesDiscoveryAndConversationTranslationTwoHopLidHint() = runBlocking {
        val esSpec = specFor("es", esRaw, esGz)
        val frRaw = loadGoldenPackBytes("fr")
        val frGz = gzipBytes(frRaw)
        val frSpec = specFor("fr", frRaw, frGz)
        val dir = SlangPackStore.slangDir(tempDir).apply { mkdirs() }
        File(dir, esSpec.localFileName).writeBytes(esRaw)
        File(dir, frSpec.localFileName).writeBytes(frRaw)
        val catalog =
            SlangCatalog(
                schema = SlangCatalog.CATALOG_SCHEMA,
                generatedAt = "2026-12-28T00:00:00Z",
                totalGzipBytes = esSpec.gzipBytes + frSpec.gzipBytes,
                totalRawBytes = esSpec.rawBytes + frSpec.rawBytes,
                packs = mapOf("es" to esSpec, "fr" to frSpec),
            )
        assertEquals(
            listOf("es", "fr"),
            SlangPackStore.installedLanguagesInBaseDir(tempDir, catalog),
        )

        val esReader = Vsl1PackReader.fromBytes(esRaw)
        val frReader = Vsl1PackReader.fromBytes(frRaw)
        val packs = mapOf("es" to esReader, "fr" to frReader)
        val lookup =
            SlangPackLookupProvider(
                packProvider = { packs[it] },
                installedLanguages = { listOf("es", "fr") },
            )
        val wrongEnglishLid =
            object : MessageTranslationLanguage {
                override suspend fun identify(text: String): String = "en"

                override suspend fun identifyPossible(text: String): List<Pair<String, Float>> =
                    listOf("en" to 0.92f)

                override fun close() = Unit
            }
        val frOnlyTranslator =
            object : LanguageTranslation {
                override suspend fun prepare(
                    source: String,
                    target: String,
                    cellularAllowed: Boolean,
                ) = Unit

                // Only en<->fr NMT is ready; es NMT is NOT installed!
                override suspend fun isReady(source: String, target: String): Boolean =
                    setOf(source, target) == setOf("en", "fr")

                override suspend fun translate(
                    text: String,
                    source: String,
                    target: String,
                ): String = "NMT($source->$target):$text"

                override fun close() = Unit
            }

        val conversation =
            ConversationTranslation(
                context = null,
                source = "en",
                target = "fr",
                translator = frOnlyTranslator,
                language = wrongEnglishLid,
                reading = { _, _ -> FullMessageReading.notNeeded() },
                mode = ImmersionMode.FULL_MESSAGES,
                romanizedNormalizer = null,
                mainDispatcher = Dispatchers.Unconfined,
                slangLookup = lookup,
            )
        try {
            val result = conversation.resolve("msg-no-mames", "no mames")
            assertEquals("es", result.inputLanguage)
            assertEquals("pas question", result.practiceText)
            assertEquals("no way", result.meaningText)

            // Multi-sentence 3rd-language VSL1 DirectBypass must succeed without es NMT installed.
            val multiLine = conversation.resolve("msg-multi-slang", "Hello friend!\nno mames")
            assertEquals("NMT(en->fr):Hello friend!\npas question", multiLine.practiceText)
            assertEquals("Hello friend!\nno way", multiLine.meaningText)

            val multiSentence =
                conversation.resolve("msg-multi-slang-cap", "Hello friend. No mames")
            assertEquals("NMT(en->fr):Hello friend. Pas question", multiSentence.practiceText)
            assertEquals("Hello friend. No way", multiSentence.meaningText)
        } finally {
            conversation.close()
        }

        // Verify IncrementalWords bare-domain literal guard handles uppercase domains without
        // blocking accented non-spaceless words like "coût", "frères", "değil".
        val tokens =
            IncrementalWords.tokens(
                "foo.coût x.frères a.değil check pool.ntp.org POOL.NTP.ORG",
                "fr",
            )
        val tokenTexts = tokens.map { it.text }.toSet()
        assertTrue("Expected foo.coût in $tokenTexts", "foo.coût" in tokenTexts)
        assertTrue("Expected x.frères in $tokenTexts", "x.frères" in tokenTexts)
        assertTrue("Expected a.değil in $tokenTexts", "a.değil" in tokenTexts)
        assertTrue("check" in tokenTexts)
        assertTrue(
            "Bare domains must be excluded from IncrementalWords tokens: $tokenTexts",
            tokenTexts.none { "pool" in it.lowercase() || "ntp" in it.lowercase() },
        )

        // Zero StackOverflowError on 2 KB dot-heavy input + exact LiteralMasking boundary parity.
        val longDots = "a.".repeat(1000) + " docs.github.io/guideを見て done.IN caféfoo.com"
        val longTokens = IncrementalWords.tokens(longDots, "en").map { it.text }.toSet()
        assertTrue("Expected done.IN to remain tokenized: $longTokens", "done.IN" in longTokens)
        assertTrue(
            "Expected caféfoo.com to remain tokenized: $longTokens",
            "caféfoo.com" in longTokens,
        )
        assertTrue(
            "Expected docs.github.io/guide to be excluded while keeping CJK clause: $longTokens",
            longTokens.none { "github" in it.lowercase() || "guide" in it.lowercase() },
        )
        assertTrue(
            "Expected CJK clause after bare domain to remain tokenized: $longTokens",
            longTokens.any { "見て" in it || "を" in it },
        )
    }
}
