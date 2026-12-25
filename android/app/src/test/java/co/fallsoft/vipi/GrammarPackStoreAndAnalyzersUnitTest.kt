package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.ConceptNode
import co.fallsoft.vipi.immersion.CrossLangRow
import co.fallsoft.vipi.immersion.DeGrammarAnalyzer
import co.fallsoft.vipi.immersion.EsGrammarAnalyzer
import co.fallsoft.vipi.immersion.GrammarCatalog
import co.fallsoft.vipi.immersion.GrammarDbSupport
import co.fallsoft.vipi.immersion.GrammarInflRow
import co.fallsoft.vipi.immersion.GrammarLexRow
import co.fallsoft.vipi.immersion.GrammarPackEngine
import co.fallsoft.vipi.immersion.GrammarPackSpec
import co.fallsoft.vipi.immersion.GrammarPackStore
import co.fallsoft.vipi.immersion.GrammarSqlBackend
import co.fallsoft.vipi.immersion.GrammarSqlCursor
import co.fallsoft.vipi.immersion.JaGrammarAnalyzer
import co.fallsoft.vipi.immersion.RuGrammarAnalyzer
import co.fallsoft.vipi.immersion.TrGrammarAnalyzer
import co.fallsoft.vipi.immersion.UniversalMessage
import co.fallsoft.vipi.immersion.UniversalToken
import co.fallsoft.vipi.immersion.ZhGrammarAnalyzer
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import co.fallsoft.vipi.transport.VipiHttpClients
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Pure-JVM unit tests for [GrammarPackStore] (loopback gzip decompression-bomb rejection, raw
 * SQLite SHA-256 verification, and `GuardedGrammarPackEngine` read/write lock concurrency safety),
 * Turkish `tr-TR` default-locale invariance across analyzers, and Japanese multi-step
 * deconjugation.
 */
class GrammarPackStoreAndAnalyzersUnitTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("vipi-grammar-store-unit").toFile()
    }

    @After
    fun tearDown() {
        GrammarPackStore.deleteAllInBaseDir(tempDir)
        tempDir.deleteRecursively()
    }

    @Test
    fun downloadPackRejectsGzipDecompressionBombExceedingDeclaredRawBytes() = runBlocking {
        val inflatedBomb = ByteArray(256 * 1024) // 256 KiB of zeros compresses to ~290 bytes
        val validGzip = gzip(inflatedBomb)
        val bombSpec =
            testPackSpec(
                lang = "ja",
                runtimeData = "ja-bomb-test.sqlite",
                rawBytes = 4_096L,
                rawSha256 = sha256Hex(ByteArray(4_096)),
                gzBytes = validGzip.size.toLong(),
                gzSha256 = sha256Hex(validGzip),
            )

        withLoopbackServer(validGzip) { baseUrl ->
            try {
                GrammarPackStore.downloadPack(
                    baseDir = tempDir,
                    spec = bombSpec,
                    baseUrl = baseUrl,
                    httpClient =
                        VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true),
                    allowLoopbackHttp = true,
                )
                fail("Expected SizeExceededException for gzip decompression bomb")
            } catch (_: VerifiedFileDownloader.SizeExceededException) {
                // Expected decompression cap enforcement (kills M16)
            }
        }
        assertFalse(GrammarPackStore.isInstalled(tempDir, bombSpec))
        val leftovers = File(tempDir, "grammar").listFiles().orEmpty()
        assertTrue(
            "Decompression bomb must leave zero partial files, found ${leftovers.map { it.name }}",
            leftovers.isEmpty(),
        )
    }

    @Test
    fun downloadPackRejectsTamperedRawSqliteSha256EvenWhenGzipEnvelopeMatches() = runBlocking {
        val expectedRaw = "SQLite format 3\u0000expected-verified-pack-bytes".toByteArray()
        val tamperedRaw = "SQLite format 3\u0000tampered-corrupt!-pack-bytes".toByteArray()
        assertEquals(expectedRaw.size, tamperedRaw.size)
        val tamperedGzip = gzip(tamperedRaw)
        val spec =
            testPackSpec(
                lang = "de",
                runtimeData = "de-rawsha-test.sqlite",
                rawBytes = expectedRaw.size.toLong(),
                rawSha256 = sha256Hex(expectedRaw),
                gzBytes = tamperedGzip.size.toLong(),
                gzSha256 = sha256Hex(tamperedGzip),
            )

        withLoopbackServer(tamperedGzip) { baseUrl ->
            try {
                GrammarPackStore.downloadPack(
                    baseDir = tempDir,
                    spec = spec,
                    baseUrl = baseUrl,
                    httpClient =
                        VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true),
                    allowLoopbackHttp = true,
                )
                fail("Expected ChecksumMismatchException for raw SQLite SHA-256 mismatch")
            } catch (_: VerifiedFileDownloader.ChecksumMismatchException) {
                // Expected post-gunzip SHA-256 check (kills M17)
            }
        }
        assertFalse(GrammarPackStore.isInstalled(tempDir, spec))
        val leftovers = File(tempDir, "grammar").listFiles().orEmpty()
        assertTrue(leftovers.isEmpty())
    }

    @Test
    fun downloadPackInstallsAndConcurrentDeleteWaitsForActiveExplainReader() = runBlocking {
        val validRaw = "SQLite format 3\u0000valid-sqlite-fixture-pack".toByteArray()
        val validGzip = gzip(validRaw)
        val spec =
            testPackSpec(
                lang = "es",
                runtimeData = "es-concurrency-test.sqlite",
                rawBytes = validRaw.size.toLong(),
                rawSha256 = sha256Hex(validRaw),
                gzBytes = validGzip.size.toLong(),
                gzSha256 = sha256Hex(validGzip),
            )

        val installed =
            withLoopbackServer(validGzip) { baseUrl ->
                GrammarPackStore.downloadPack(
                    baseDir = tempDir,
                    spec = spec,
                    baseUrl = baseUrl,
                    httpClient =
                        VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true),
                    allowLoopbackHttp = true,
                )
            }
        assertTrue(installed.isFile)
        assertTrue(GrammarPackStore.isInstalled(tempDir, spec))

        val enteredExplain = CountDownLatch(1)
        val allowFinishExplain = CountDownLatch(1)
        val delegateClosed = AtomicBoolean(false)
        val readerFailure = AtomicReference<Throwable?>(null)
        val readerMessage = AtomicReference<UniversalMessage?>(null)
        val deleteFinished = CountDownLatch(1)

        val guardedEngine =
            requireNotNull(
                GrammarPackStore.openEngineInBaseDir(tempDir, spec) {
                    object : GrammarPackEngine {
                        override val lang: String = "es"
                        override val isRtl: Boolean = false
                        override val attribution: String = "test"
                        override val concepts: Map<String, ConceptNode> = emptyMap()
                        override val crossLang: Map<String, List<CrossLangRow>> = emptyMap()

                        override fun explain(text: String): UniversalMessage {
                            enteredExplain.countDown()
                            check(allowFinishExplain.await(5, TimeUnit.SECONDS))
                            check(!delegateClosed.get()) {
                                "SQLite engine closed while explain() was still executing!"
                            }
                            return UniversalMessage(
                                lang = "es",
                                isRtl = false,
                                input = text,
                                registerStatus = "standard",
                                registerFlags = emptyList(),
                                phrases = emptyList(),
                                constructions = emptyList(),
                                conceptOccurrences = emptyMap(),
                                tokens = emptyList(),
                            )
                        }

                        override fun inspectLemma(lemma: String): UniversalToken? {
                            check(!delegateClosed.get())
                            return UniversalToken("word", lemma, 0, lemma.length, resolved = true)
                        }

                        override fun close() {
                            delegateClosed.set(true)
                        }
                    }
                }
            )

        val readerThread = Thread {
            try {
                readerMessage.set(guardedEngine.explain("Hola mundo"))
            } catch (t: Throwable) {
                readerFailure.set(t)
            }
        }
        val deleterThread = Thread {
            check(enteredExplain.await(5, TimeUnit.SECONDS))
            GrammarPackStore.deleteAllInBaseDir(tempDir)
            deleteFinished.countDown()
        }
        readerThread.start()
        assertTrue(enteredExplain.await(5, TimeUnit.SECONDS))
        deleterThread.start()

        // Writer must wait on writeLock while reader holds readLock inside explain()!
        assertFalse(deleteFinished.await(75, TimeUnit.MILLISECONDS))
        assertFalse(delegateClosed.get())

        allowFinishExplain.countDown()
        readerThread.join(5_000)
        deleterThread.join(5_000)

        assertNull("Active reader must never crash during deleteAll", readerFailure.get())
        assertEquals("standard", readerMessage.get()?.registerStatus)
        assertTrue(delegateClosed.get())
        assertFalse(GrammarPackStore.isInstalled(tempDir, spec))

        // Post-close calls return clean "closed" / null without touching closed SQLite delegate.
        assertEquals("closed", guardedEngine.explain("Hola").registerStatus)
        assertNull(guardedEngine.inspectLemma("hola"))
    }

    @Test
    fun analyzersAndCatalogRemainDeterministicUnderTurkishDefaultLocale() {
        val savedLocale = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        try {
            // 1. GrammarCatalog & language tag normalization under Turkish tr-TR locale ('I' !=
            // 'ı')
            assertEquals("id", co.fallsoft.vipi.immersion.canonicalLanguageTag("ID-ID"))
            val spec =
                testPackSpec(
                    lang = "tr",
                    runtimeData = "turkish-v1.sqlite",
                    rawBytes = 128L,
                    rawSha256 = "a".repeat(64),
                    gzBytes = 64L,
                    gzSha256 = "b".repeat(64),
                )
            assertEquals(
                "HTTPS://VOICES.MAMBOVIPI.APP/grammar-v1/tr/turkish-v1.sqlite.gz",
                GrammarCatalog.resolveDownloadUrl("HTTPS://VOICES.MAMBOVIPI.APP/", spec),
            )
            assertEquals(
                "http://LOCALHOST:8080/grammar-v1/tr/turkish-v1.sqlite.gz",
                GrammarCatalog.resolveDownloadUrl(
                    baseUrl = "http://LOCALHOST:8080/",
                    spec = spec,
                    allowLoopbackHttp = true,
                ),
            )

            // 2. German ("Ich", "IN", and "NOM" inflection features with uppercase 'I')
            val deBackend =
                InMemoryGrammarSqlBackend(
                    lexByNorm =
                        mapOf(
                            "in" to listOf(lexRow("in", "prep", "", "in", "in", freq = 10)),
                            "berlin" to
                                listOf(
                                    lexRow("Berlin", "propn", "", "Berlin", "Berlin", freq = 120)
                                ),
                        ),
                    inflByNorm =
                        mapOf(
                            "idee" to listOf(GrammarInflRow("Idee", "Idee", "noun", "N;NOM;SG;FEM"))
                        ),
                )
            DeGrammarAnalyzer(GrammarDbSupport("de", deBackend)).use { de ->
                val msg = de.explain("Ich bin IN Berlin mit Idee")
                val words = msg.tokens.filter { it.kind == "word" }.associateBy { it.raw }
                assertEquals("ich", words["Ich"]?.primary?.lemma)
                assertEquals("in", words["IN"]?.primary?.lemma)
                assertEquals("nom", words["Idee"]?.primary?.features?.get("case"))
            }

            // 3. Spanish ("IR SIN TI" + "V;IND;PRS;1;SG" — 'I' in IR, SIN, TI, IND!)
            val esBackend =
                InMemoryGrammarSqlBackend(
                    lexByNorm =
                        mapOf(
                            "ir" to listOf(lexRow("ir", "verb", "", "ir", "to go", freq = 40)),
                            "sin" to listOf(lexRow("sin", "prep", "", "sin", "without", freq = 30)),
                            "ti" to listOf(lexRow("ti", "pron", "", "tú", "you", freq = 50)),
                            "vivo" to
                                listOf(lexRow("vivo", "verb", "", "vivir", "to live", freq = 90)),
                        ),
                    inflByNorm =
                        mapOf(
                            "ir" to listOf(GrammarInflRow("ir", "ir", "verb", "V;NFIN")),
                            "vivo" to
                                listOf(GrammarInflRow("vivo", "vivir", "verb", "V;IND;PRS;1;SG")),
                        ),
                )
            EsGrammarAnalyzer(GrammarDbSupport("es", esBackend)).use { es ->
                val msg = es.explain("IR SIN TI VIVO")
                val words = msg.tokens.filter { it.kind == "word" }.associateBy { it.raw }
                assertEquals("ir", words["IR"]?.primary?.lemma)
                assertEquals("sin", words["SIN"]?.primary?.lemma)
                assertEquals("tú", words["TI"]?.primary?.lemma)
                assertEquals("ind", words["VIVO"]?.primary?.features?.get("mood"))
            }

            // 4. Russian ("N;INS;SG;MASC" — uppercase 'I' in "INS" -> must lowercase to "ins", NOT
            // "ıns"!)
            val ruBackend =
                InMemoryGrammarSqlBackend(
                    lexByNorm =
                        mapOf(
                            "друг" to
                                listOf(lexRow("друг", "noun", "", "друг", "friend", freq = 60))
                        ),
                    inflByNorm =
                        mapOf(
                            "другом" to
                                listOf(GrammarInflRow("другом", "друг", "noun", "N;INS;SG;MASC"))
                        ),
                )
            RuGrammarAnalyzer(GrammarDbSupport("ru", ruBackend)).use { ru ->
                val msg = ru.explain("с другом")
                val drugom = msg.tokens.first { it.raw == "другом" }
                assertEquals("ins", drugom.primary?.features?.get("case"))
            }

            // 5. Chinese ("VIP" register marker — uppercase 'I' in "VIP" -> must match "vip", NOT
            // "vıp"!)
            val zhBackend =
                InMemoryGrammarSqlBackend(
                    lexBySurf =
                        mapOf(
                            "客" to listOf(lexRow("客", "noun", "", "客", "guest", freq = 200)),
                            "客户" to listOf(lexRow("客户", "noun", "", "客户", "client", freq = 150)),
                        ),
                    registerMarkers =
                        listOf(listOf("vip", "chat", "VIP", "贵宾", "VIP customer shorthand")),
                )
            ZhGrammarAnalyzer(GrammarDbSupport("zh", zhBackend)).use { zh ->
                val msg = zh.explain("VIP客户")
                assertEquals("chat_slang_detected", msg.registerStatus)
                assertEquals("VIP", msg.registerFlags.single().surface)
                assertEquals("贵宾", msg.registerFlags.single().stdEquiv)
            }

            // 6. Turkish ("İstanbul" -> "istanbul", "Işık" -> "ışık")
            val trBackend =
                InMemoryGrammarSqlBackend(
                    lexByNorm =
                        mapOf(
                            "istanbul" to
                                listOf(
                                    lexRow(
                                        "İstanbul",
                                        "propn",
                                        "",
                                        "İstanbul",
                                        "Istanbul",
                                        freq = 50,
                                    )
                                ),
                            "ışık" to
                                listOf(lexRow("ışık", "noun", "", "ışık", "light", freq = 180)),
                        )
                )
            TrGrammarAnalyzer(GrammarDbSupport("tr", trBackend)).use { tr ->
                val msg = tr.explain("İstanbul Işık")
                val words = msg.tokens.filter { it.kind == "word" }.associateBy { it.raw }
                assertEquals("İstanbul", words["İstanbul"]?.primary?.lemma)
                assertEquals("ışık", words["Işık"]?.primary?.lemma)
            }
        } finally {
            Locale.setDefault(savedLocale)
        }
    }

    @Test
    fun japaneseAnalyzerDeconjugatesCausativePassiveNegativePastAdjectivesAndGodanVerbs() {
        // Populate ONLY base dictionary lemmas so every inflected surface MUST go through jaDeconj!
        val jaBackend =
            InMemoryGrammarSqlBackend(
                lexBySurf =
                    mapOf(
                        "食べる" to
                            listOf(
                                lexRow(
                                    surf = "食べる",
                                    pos = "verb",
                                    subpos = "v1",
                                    lemma = "食べる",
                                    gloss = "to eat",
                                    reading = "たべる",
                                    freq = 120,
                                )
                            ),
                        "高い" to
                            listOf(
                                lexRow(
                                    surf = "高い",
                                    pos = "adj",
                                    subpos = "adj-i",
                                    lemma = "高い",
                                    gloss = "tall; expensive",
                                    reading = "たかい",
                                    freq = 180,
                                )
                            ),
                        "読む" to
                            listOf(
                                lexRow(
                                    surf = "読む",
                                    pos = "verb",
                                    subpos = "v5m",
                                    lemma = "読む",
                                    gloss = "to read",
                                    reading = "よむ",
                                    freq = 210,
                                )
                            ),
                        "行く" to
                            listOf(
                                lexRow(
                                    surf = "行く",
                                    pos = "verb",
                                    subpos = "v5k",
                                    lemma = "行く",
                                    gloss = "to go",
                                    reading = "いく",
                                    freq = 50,
                                )
                            ),
                    ),
                cards =
                    listOf(
                        listOf(
                            "ja:s:causative",
                            "suffix",
                            "させる",
                            "させる",
                            "Causative",
                            "Make/let someone do.",
                            "食べさせる",
                        ),
                        listOf(
                            "ja:s:passive",
                            "suffix",
                            "られる",
                            "られる",
                            "Passive",
                            "Passive / potential.",
                            "食べられる",
                        ),
                        listOf(
                            "ja:s:nai",
                            "suffix",
                            "ない",
                            "ない",
                            "Negative",
                            "Plain negative.",
                            "食べない",
                        ),
                        listOf(
                            "ja:s:ta",
                            "suffix",
                            "た",
                            "た",
                            "Past",
                            "Plain past.",
                            "行った",
                        ),
                    ),
            )

        JaGrammarAnalyzer(GrammarDbSupport("ja", jaBackend)).use { ja ->
            val causPassNegPast = ja.explain("食べさせられなかった")
            val tok1 = causPassNegPast.tokens.single { it.kind == "word" }
            assertTrue(tok1.resolved)
            val entry1 = requireNotNull(tok1.primary)
            assertEquals("食べる", entry1.lemma)
            assertEquals("verb", entry1.pos)
            assertEquals("v1", entry1.subpos)
            assertEquals(
                listOf("食べ", "させ", "られ", "なかった"),
                entry1.morphemes.map { it.form },
            )

            val adjPast = ja.explain("高かった").tokens.single { it.kind == "word" }
            assertEquals("高い", adjPast.primary?.lemma)
            assertEquals("adj-i", adjPast.primary?.subpos)

            val godanNeg = ja.explain("読まない").tokens.single { it.kind == "word" }
            assertEquals("読む", godanNeg.primary?.lemma)
            assertEquals("v5m", godanNeg.primary?.subpos)

            val ikuPast = ja.explain("行った").tokens.single { it.kind == "word" }
            assertEquals("行く", ikuPast.primary?.lemma)
            assertEquals("v5k", ikuPast.primary?.subpos)
        }
    }

    private class InMemoryGrammarSqlBackend(
        private val lexByNorm: Map<String, List<GrammarLexRow>> = emptyMap(),
        private val lexBySurf: Map<String, List<GrammarLexRow>> = emptyMap(),
        private val inflByNorm: Map<String, List<GrammarInflRow>> = emptyMap(),
        private val registerMarkers: List<List<String>> = emptyList(),
        private val cards: List<List<String>> = emptyList(),
    ) : GrammarSqlBackend {
        override fun rawQuery(sql: String, args: Array<String>?): GrammarSqlCursor {
            val rows: List<List<Any?>> =
                when {
                    "FROM lexicon WHERE surf = ? OR surf_norm = ?" in sql -> {
                        val key = args?.firstOrNull().orEmpty()
                        val alt = args?.getOrNull(1).orEmpty()
                        val matched = lexBySurf[key] ?: lexBySurf[alt] ?: lexByNorm[alt].orEmpty()
                        matched.map(::lexToRow)
                    }
                    "FROM lexicon WHERE surf = ?" in sql -> {
                        val key = args?.firstOrNull().orEmpty()
                        lexBySurf[key].orEmpty().map(::lexToRow)
                    }
                    "FROM lexicon WHERE surf_norm = ?" in sql -> {
                        val key = args?.firstOrNull().orEmpty()
                        lexByNorm[key].orEmpty().map(::lexToRow)
                    }
                    "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ?" in
                        sql -> {
                        val key = args?.firstOrNull().orEmpty()
                        inflByNorm[key].orEmpty().map {
                            listOf(it.surf, it.lemma, it.pos, it.features)
                        }
                    }
                    "SELECT surf, features FROM inflections WHERE lemma = ?" in sql -> {
                        val lem = args?.firstOrNull().orEmpty()
                        inflByNorm.values
                            .flatten()
                            .filter { it.lemma == lem && it.pos == "verb" }
                            .map { listOf(it.surf, it.features) }
                    }
                    "FROM register_markers" in sql -> registerMarkers
                    "FROM grammar_cards" in sql -> cards
                    else -> emptyList()
                }
            return ListSqlCursor(rows)
        }

        override fun close() = Unit

        private fun lexToRow(r: GrammarLexRow): List<Any?> =
            listOf(
                r.surf,
                r.reading,
                r.pos,
                r.subpos,
                r.lemma,
                r.shortGloss,
                r.senses,
                r.etymo,
                r.example,
                r.register,
                r.extraJson,
                r.freqRank,
            )
    }

    private class ListSqlCursor(private val rows: List<List<Any?>>) : GrammarSqlCursor {
        private var idx = -1

        override fun moveToFirst(): Boolean {
            idx = 0
            return rows.isNotEmpty()
        }

        override fun moveToNext(): Boolean {
            idx++
            return idx < rows.size
        }

        override fun getString(index: Int): String = rows[idx][index]?.toString().orEmpty()

        override fun optString(index: Int): String? = rows[idx].getOrNull(index)?.toString()

        override fun getInt(index: Int): Int = (rows[idx][index] as? Number)?.toInt() ?: 0

        override fun getDouble(index: Int): Double =
            (rows[idx][index] as? Number)?.toDouble() ?: 0.0

        override fun close() = Unit
    }

    private fun lexRow(
        surf: String,
        pos: String,
        subpos: String,
        lemma: String,
        gloss: String,
        reading: String = "",
        freq: Int = 100,
    ): GrammarLexRow =
        GrammarLexRow(
            surf = surf,
            reading = reading,
            pos = pos,
            subpos = subpos,
            lemma = lemma,
            shortGloss = gloss,
            senses = gloss,
            etymo = "",
            example = "",
            register = "",
            extraJson = "",
            freqRank = freq,
        )

    private fun testPackSpec(
        lang: String,
        runtimeData: String,
        rawBytes: Long,
        rawSha256: String,
        gzBytes: Long,
        gzSha256: String,
    ): GrammarPackSpec =
        GrammarPackSpec(
            language = lang,
            variety = null,
            dbSchema = "vipi-grammar-db-2",
            runtimeData = runtimeData,
            path = "grammar-v1/$lang/$runtimeData.gz",
            bytes = rawBytes,
            sha256 = rawSha256,
            gzipBytes = gzBytes,
            gzipSha256 = gzSha256,
            license = "CC BY-SA 4.0",
            zeroGplLgplNc = true,
            upstreams = emptyList(),
        )

    private fun gzip(raw: ByteArray): ByteArray =
        ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gzos -> gzos.write(raw) }
            baos.toByteArray()
        }

    private fun sha256Hex(raw: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) }

    private suspend fun <T> withLoopbackServer(
        payload: ByteArray,
        block: suspend (baseUrl: String) -> T,
    ): T {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.start()
        return try {
            block("http://127.0.0.1:${server.address.port}/")
        } finally {
            server.stop(0)
        }
    }
}
