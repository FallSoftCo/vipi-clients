package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.ConceptNode
import co.fallsoft.vipi.immersion.CrossLangRow
import co.fallsoft.vipi.immersion.DeGrammarAnalyzer
import co.fallsoft.vipi.immersion.EsGrammarAnalyzer
import co.fallsoft.vipi.immersion.FrGrammarAnalyzer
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
import co.fallsoft.vipi.immersion.KoGrammarAnalyzer
import co.fallsoft.vipi.immersion.PtGrammarAnalyzer
import co.fallsoft.vipi.immersion.RuGrammarAnalyzer
import co.fallsoft.vipi.immersion.TrGrammarAnalyzer
import co.fallsoft.vipi.immersion.UniversalMessage
import co.fallsoft.vipi.immersion.UniversalToken
import co.fallsoft.vipi.immersion.ZhGrammarAnalyzer
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import co.fallsoft.vipi.transport.VipiHttpClients
import com.sun.net.httpserver.HttpServer
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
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
import org.json.JSONArray
import org.json.JSONObject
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

    @Test
    fun frenchAndPortugueseAnalyzersHandleElisionInversionCliticsContractionsAndUsageNotes() {
        val frBackend =
            InMemoryGrammarSqlBackend(
                lexByNorm =
                    mapOf(
                        "ecole" to
                            listOf(
                                lexRow(
                                    "école",
                                    "noun",
                                    "f",
                                    "école",
                                    "school",
                                    reading = "/e.kɔl/",
                                    usageNotes = "Always feminine: l'école.",
                                    etymo = "From Latin schola.",
                                )
                            ),
                        "ami" to
                            listOf(
                                lexRow(
                                    "ami",
                                    "noun",
                                    "m",
                                    "ami",
                                    "friend",
                                    etymo = "From Latin amicus.",
                                )
                            ),
                        "haricots" to
                            listOf(
                                lexRow(
                                    "haricots",
                                    "noun",
                                    "m",
                                    "haricot",
                                    "beans",
                                    extraJson = """{"h_asp":true}""",
                                )
                            ),
                        "donner" to
                            listOf(lexRow("donner", "verb", "", "donner", "give", freq = 80)),
                        "aller" to listOf(lexRow("aller", "verb", "", "aller", "go", freq = 40)),
                        "etre" to
                            listOf(
                                lexRow(
                                    "être",
                                    "verb",
                                    "",
                                    "être",
                                    "be",
                                    usageNotes = "Motion/reflexive auxiliary in passé composé.",
                                )
                            ),
                    ),
                inflByNorm =
                    mapOf(
                        "donne" to
                            listOf(
                                GrammarInflRow("donné", "donner", "verb", "V.PTCP;PST;MASC;SG"),
                                GrammarInflRow("donne", "donner", "verb", "V;IND;PRS;1;SG"),
                            ),
                        "alle" to
                            listOf(GrammarInflRow("allé", "aller", "verb", "V.PTCP;PST;MASC;SG")),
                        "vais" to listOf(GrammarInflRow("vais", "aller", "verb", "V;IND;PRS;1;SG")),
                    ),
            )
        FrGrammarAnalyzer(GrammarDbSupport("fr", frBackend)).use { fr ->
            val msg = fr.explain("Avez-vous donné les amis, mon ami et les haricots à l'école?")
            val byRaw = msg.tokens.filter { it.kind == "word" }.associateBy { it.raw }
            assertEquals("avoir", byRaw["Avez"]?.primary?.lemma)
            assertEquals("vous", byRaw["-vous"]?.primary?.lemma)
            assertEquals("formal_vous", msg.registerStatus)
            assertEquals("le", byRaw["l'"]?.primary?.lemma)
            assertEquals("det", byRaw["l'"]?.primary?.pos)
            // v7 non-empty usage_notes wins over etymology for extraNote
            assertEquals("Always feminine: l'école.", byRaw["école"]?.primary?.extraNote)
            // v6 empty usage_notes cleanly falls back to etymology
            assertEquals("From Latin amicus.", byRaw["ami"]?.primary?.extraNote)
            // Liaison fires before vowel-initial amis, blocked before h-aspiré haricots
            val lesTokens = msg.tokens.filter { it.raw == "les" }
            assertEquals(2, lesTokens.size)
            assertTrue(lesTokens[0].chatNotes.any { "Liaison:" in it })
            assertTrue(lesTokens[1].chatNotes.none { "Liaison:" in it })

            val pc = fr.explain("Elle n'est jamais allée et je lui en donne.")
            val pcTypes = pc.constructions.map { it.type }
            assertTrue("negation_bracket" in pcTypes)
            assertTrue("passe_compose" in pcTypes)
            assertTrue("clitic_chain" in pcTypes)
            assertEquals(
                "aller",
                pc.tokens.first { it.raw == "allée" }.primary?.lemma,
            )

            val neQue = fr.explain("Nous n'avons que deux amis.")
            assertTrue(neQue.constructions.any { it.type == "restrictive_ne_que" })
        }

        val ptBackend =
            InMemoryGrammarSqlBackend(
                lexByNorm =
                    mapOf(
                        "ir" to listOf(lexRow("ir", "verb", "", "ir", "go", freq = 30)),
                        "dar" to listOf(lexRow("dar", "verb", "", "dar", "give", freq = 50)),
                        "fazer" to
                            listOf(
                                lexRow(
                                    "fazer",
                                    "verb",
                                    "",
                                    "fazer",
                                    "do / make",
                                    usageNotes = "Irregular future subjunctive: fizer.",
                                    etymo = "From Latin facere.",
                                )
                            ),
                        "dizer" to listOf(lexRow("dizer", "verb", "", "dizer", "say / tell")),
                        "chegar" to listOf(lexRow("chegar", "verb", "", "chegar", "arrive")),
                        "livro" to
                            listOf(
                                lexRow(
                                    "livro",
                                    "noun",
                                    "m",
                                    "livro",
                                    "book",
                                    etymo = "From Latin liber.",
                                )
                            ),
                    ),
                inflByNorm =
                    mapOf(
                        "vou" to listOf(GrammarInflRow("vou", "ir", "verb", "V;IND;PRS;1;SG")),
                        "dar" to listOf(GrammarInflRow("dar", "dar", "verb", "V;NFIN")),
                        "da" to listOf(GrammarInflRow("dá", "dar", "verb", "V;IND;PRS;3;SG")),
                        "fazer" to listOf(GrammarInflRow("fazer", "fazer", "verb", "V;NFIN")),
                        "fazermos" to
                            listOf(GrammarInflRow("fazermos", "fazer", "verb", "V;NFIN;1;PL")),
                        "chegar" to
                            listOf(
                                GrammarInflRow("chegar", "chegar", "verb", "V;NFIN"),
                                GrammarInflRow("chegar", "chegar", "verb", "V;SBJV;FUT;3;SG"),
                            ),
                    ),
                futSubjTriggers = listOf("quando", "se"),
            )
        PtGrammarAnalyzer(GrammarDbSupport("pt", ptBackend)).use { pt ->
            val cl = pt.explain("dar-te fazê-lo dir-te-ei livro")
            val byRaw = cl.tokens.filter { it.kind == "word" }.associateBy { it.raw }
            assertEquals("dar", byRaw["dar-te"]?.primary?.lemma)
            assertEquals("fazer", byRaw["fazê-lo"]?.primary?.lemma)
            assertEquals("dizer", byRaw["dir-te-ei"]?.primary?.lemma)
            assertEquals("From Latin liber.", byRaw["livro"]?.primary?.extraNote)
            assertEquals(
                listOf("enclisis", "enclisis", "mesoclisis"),
                cl.constructions.map { it.type },
            )

            val moods = pt.explain("Quando chegar e se for")
            assertEquals(
                listOf("future_subjunctive", "future_subjunctive"),
                moods.constructions.map { it.type },
            )
            val persInf = pt.explain("Para fazermos o livro")
            assertEquals(
                listOf("personal_infinitive"),
                persInf.constructions.map { it.type },
            )
            assertEquals(
                "Irregular future subjunctive: fizer.",
                persInf.tokens.first { it.raw == "fazermos" }.primary?.extraNote,
            )

            val contr = pt.explain("Vou à escola pelo centro nos dias")
            assertEquals("a + a", contr.tokens.first { it.raw == "à" }.primary?.lemma)
            assertEquals("por + o", contr.tokens.first { it.raw == "pelo" }.primary?.lemma)
            assertEquals("em + os", contr.tokens.first { it.raw == "nos" }.primary?.lemma)
        }
    }

    @Test
    fun frenchAndPortugueseAdversarialNfdSurrogatesBoundaryAndLegacySchemaRegressions() {
        val frBackend =
            InMemoryGrammarSqlBackend(
                lexByNorm =
                    mapOf(
                        "heros" to listOf(lexRow("héros", "noun", "m", "héros", "hero")),
                        "heroine" to listOf(lexRow("héroïne", "noun", "f", "héroïne", "heroine")),
                        "ami" to listOf(lexRow("ami", "noun", "m", "ami", "friend")),
                        "ecole" to
                            listOf(
                                lexRow(
                                    "école",
                                    "noun",
                                    "f",
                                    "école",
                                    "school",
                                    etymo = "From Latin schola.",
                                )
                            ),
                        "lent" to listOf(lexRow("lent", "adj", "m", "lent", "slow")),
                    ),
                phrases =
                    listOf(
                        listOf("fr:phr:ca_va", "ca va", "Ça va ?", "How's it going?", "Greeting"),
                        listOf(
                            "fr:phr:sil_vous_plait",
                            "s'il vous plait",
                            "s’il vous plaît",
                            "please",
                            "Polite request",
                        ),
                        listOf(
                            "fr:phr:cest_parti",
                            "c'est parti",
                            "c’est parti !",
                            "here we go!",
                            "Idiom",
                        ),
                    ),
                subjTriggers = listOf("bien que", "il faut que"),
            )
        FrGrammarAnalyzer(GrammarDbSupport("fr", frBackend)).use { fr ->
            // 1. Static h-aspiré blocks liaison on "les héros" (without extra_json h_asp) while
            // allowing "les héroïnes"
            val hMsg = fr.explain("les héros et les héroïnes")
            val lesToks = hMsg.tokens.filter { it.raw == "les" }
            assertEquals(2, lesToks.size)
            assertTrue(lesToks[0].chatNotes.none { "Liaison:" in it })
            assertTrue(lesToks[1].chatNotes.any { "Liaison:" in it })

            // 2. Word-boundary phrase & subjunctive trigger safety (no substring false positives)
            assertTrue(fr.explain("Ça vaut dix euros.").phrases.isEmpty())
            assertEquals(listOf("fr:phr:ca_va"), fr.explain("Ça va ?").phrases.map { it.phraseId })
            assertEquals(
                listOf("fr:phr:sil_vous_plait", "fr:phr:cest_parti"),
                fr.explain("S'il vous plaît, c'est parti !").phrases.map { it.phraseId },
            )
            assertTrue(
                fr.explain("Combien que tu veux").constructions.none {
                    it.type == "subjunctive_trigger"
                }
            )

            // 3. NFD combining diacritics + emoji surrogate pairs + U+2028 line separator + Unicode
            // digits
            val nfdText = "😀 A\u0300 l'e\u0301cole\u2028lenteme\u0301nt ٢ - -- ' ''"
            val nfdMsg = fr.explain(nfdText)
            for (tok in nfdMsg.tokens) {
                assertEquals(tok.raw, nfdText.substring(tok.startUtf16, tok.endUtf16))
            }
            assertEquals("à", nfdMsg.tokens.first { it.raw == "A\u0300" }.primary?.lemma)
            assertEquals("le", nfdMsg.tokens.first { it.raw == "l'" }.primary?.lemma)
            assertEquals("école", nfdMsg.tokens.first { it.raw == "e\u0301cole" }.primary?.lemma)
            val advTok = nfdMsg.tokens.first { it.raw == "lenteme\u0301nt" }
            assertEquals("adv", advTok.primary?.pos)
            assertEquals("lente", advTok.primary?.morphemes?.firstOrNull()?.form)
            assertEquals("other", nfdMsg.tokens.first { it.raw == "٢" }.kind)

            // 4. Adversarial 10k-char chained elisions must run linearly without StackOverflowError
            val tenK = "l'".repeat(5_000) + "ami"
            val tenKMsg = fr.explain(tenK)
            assertEquals(5_001, tenKMsg.tokens.size)
            assertEquals("ami", tenKMsg.tokens.last().primary?.lemma)
        }

        val ptBackend =
            InMemoryGrammarSqlBackend(
                lexByNorm =
                    mapOf(
                        "fazer" to listOf(lexRow("fazer", "verb", "", "fazer", "do / make")),
                        "chegar" to listOf(lexRow("chegar", "verb", "", "chegar", "arrive")),
                        "avisar" to listOf(lexRow("avisar", "verb", "", "avisar", "notify")),
                        "estacao" to listOf(lexRow("estação", "noun", "f", "estação", "station")),
                        "rapido" to listOf(lexRow("rápido", "adj", "m", "rápido", "fast")),
                    ),
                inflByNorm =
                    mapOf(
                        "fazer" to listOf(GrammarInflRow("fazer", "fazer", "verb", "V;NFIN")),
                        "chegar" to
                            listOf(
                                GrammarInflRow("chegar", "chegar", "verb", "V;NFIN"),
                                GrammarInflRow("chegar", "chegar", "verb", "V;SBJV;FUT;3;SG"),
                            ),
                        "avise" to
                            listOf(GrammarInflRow("avise", "avisar", "verb", "V;SBJV;PRS;3;SG")),
                    ),
                futSubjTriggers = listOf("assim que", "logo que", "quando", "se"),
            )
        PtGrammarAnalyzer(GrammarDbSupport("pt", ptBackend)).use { pt ->
            // Multi-word fut_subj_trigger across subject pronoun ("Assim que você chegar, avise.")
            val futMsg = pt.explain("Assim que voce\u0302 chegar, avise.")
            for (tok in futMsg.tokens) {
                assertEquals(
                    tok.raw,
                    "Assim que voce\u0302 chegar, avise.".substring(tok.startUtf16, tok.endUtf16),
                )
            }
            assertEquals(
                "fut_subj",
                futMsg.tokens.first { it.raw == "chegar" }.primary?.features?.get("mood"),
            )
            assertEquals(
                "subj",
                futMsg.tokens.first { it.raw == "avise" }.primary?.features?.get("mood"),
            )
            assertEquals(listOf("future_subjunctive"), futMsg.constructions.map { it.type })
            assertEquals("Assim … chegar", futMsg.constructions.single().surface)

            // NFD crase, NFD enclisis, NFD -mente, ordinal "1-o" non-enclisis, Unicode digit "٢"
            val nfdPt = "😀 a\u0300 estac\u0327a\u0303o\u2028faze\u0302-lo rapidamente 1-o ٢"
            val nfdPtMsg = pt.explain(nfdPt)
            for (tok in nfdPtMsg.tokens) {
                assertEquals(tok.raw, nfdPt.substring(tok.startUtf16, tok.endUtf16))
            }
            assertEquals("a + a", nfdPtMsg.tokens.first { it.raw == "a\u0300" }.primary?.lemma)
            assertEquals(
                "estação",
                nfdPtMsg.tokens.first { it.raw == "estac\u0327a\u0303o" }.primary?.lemma,
            )
            assertEquals(
                "fazer",
                nfdPtMsg.tokens.first { it.raw == "faze\u0302-lo" }.primary?.lemma,
            )
            assertEquals(
                null,
                nfdPtMsg.tokens.first { it.raw == "1-o" }.primary?.features?.get("clitic"),
            )
            assertEquals("other", nfdPtMsg.tokens.first { it.raw == "٢" }.kind)

            // Adversarial 10k-char hyphen chain must not trigger JVM Pattern StackOverflowError
            val tenKHyphen = "a-".repeat(5_000) + "livro"
            val tenKPtMsg = pt.explain(tenKHyphen)
            assertEquals(1, tenKPtMsg.tokens.size)
        }

        // Legacy v6 SQLite schema without usage_notes column loads cleanly via PRAGMA fallback
        val legacyDb = Files.createTempFile("vipi-legacy-v6-", ".sqlite").toFile()
        try {
            ProcessBuilder(
                    "python3",
                    "-c",
                    """
                    import sqlite3, sys
                    con = sqlite3.connect(sys.argv[1])
                    con.executescript('''
                        CREATE TABLE concepts (concept_id TEXT PRIMARY KEY, lang TEXT, title TEXT, local_term TEXT, level INTEGER, plain_def TEXT, example TEXT, extra_note TEXT);
                        CREATE TABLE concept_edges (from_id TEXT, rel TEXT, to_id TEXT);
                        CREATE TABLE concept_cross_lang (concept_id TEXT, lang TEXT, form TEXT, gloss TEXT, note TEXT);
                        CREATE TABLE grammar_cards (card_id TEXT PRIMARY KEY, category TEXT, code TEXT, local_form TEXT, title TEXT, explanation TEXT, example TEXT);
                        CREATE TABLE chat_phrases (phrase_id TEXT, pattern_norm TEXT, display_form TEXT, meaning TEXT, explanation TEXT);
                        CREATE TABLE register_markers (marker_norm TEXT, variety TEXT, local_form TEXT, std_equiv TEXT, note TEXT);
                        CREATE TABLE morph_rules (kind TEXT, surface TEXT, gloss TEXT, card_id TEXT, priority INTEGER);
                        CREATE TABLE lexicon (surf TEXT, surf_norm TEXT, reading TEXT, pos TEXT, subpos TEXT, lemma TEXT, short_gloss TEXT, senses TEXT, etymology TEXT, example_text TEXT, register TEXT, extra_json TEXT, freq_rank INTEGER);
                        CREATE TABLE inflections (surf TEXT, surf_norm TEXT, lemma TEXT, pos TEXT, features TEXT);
                        CREATE TABLE char_info (ch TEXT PRIMARY KEY, reading TEXT, meaning TEXT, radical TEXT, strokes INTEGER, grade TEXT, reading_alt TEXT);
                        INSERT INTO lexicon VALUES ('Haus','haus','','noun','n','Haus','house','house','From Proto-Germanic husa.','','','{}',10);
                    ''')
                    con.commit()
                    con.close()
                    """
                        .trimIndent(),
                    legacyDb.absolutePath,
                )
                .start()
                .also { check(it.waitFor() == 0) }
            DeGrammarAnalyzer(GrammarDbSupport("de", PythonSqliteGrammarSqlBackend(legacyDb)))
                .use { de ->
                    val res = de.explain("Haus")
                    assertEquals("house", res.tokens.single().primary?.shortGloss)
                    assertEquals(
                        "From Proto-Germanic husa.",
                        res.tokens.single().primary?.extraNote,
                    )
                }
        } finally {
            legacyDb.delete()
        }
    }

    @Test
    fun spanishCafeTieBreakerAndPostNominalContext() {
        val cafeDb = Files.createTempFile("vipi-es-cafe-", ".sqlite").toFile()
        try {
            ProcessBuilder(
                    "python3",
                    "-c",
                    """
                    import sqlite3, sys
                    con = sqlite3.connect(sys.argv[1])
                    con.executescript('''
                        CREATE TABLE concepts (concept_id TEXT PRIMARY KEY, lang TEXT, title TEXT, local_term TEXT, level INTEGER, plain_def TEXT, example TEXT, extra_note TEXT);
                        CREATE TABLE concept_edges (from_id TEXT, rel TEXT, to_id TEXT);
                        CREATE TABLE concept_cross_lang (concept_id TEXT, lang TEXT, form TEXT, gloss TEXT, note TEXT);
                        CREATE TABLE grammar_cards (card_id TEXT PRIMARY KEY, category TEXT, code TEXT, local_form TEXT, title TEXT, explanation TEXT, example TEXT);
                        CREATE TABLE chat_phrases (phrase_id TEXT, pattern_norm TEXT, display_form TEXT, meaning TEXT, explanation TEXT);
                        CREATE TABLE register_markers (marker_norm TEXT, variety TEXT, local_form TEXT, std_equiv TEXT, note TEXT);
                        CREATE TABLE morph_rules (kind TEXT, surface TEXT, gloss TEXT, card_id TEXT, priority INTEGER);
                        CREATE TABLE lexicon (surf TEXT, surf_norm TEXT, reading TEXT, pos TEXT, subpos TEXT, lemma TEXT, short_gloss TEXT, senses TEXT, etymology TEXT, example_text TEXT, register TEXT, extra_json TEXT, freq_rank INTEGER, is_colloquial INTEGER NOT NULL DEFAULT 0, usage_notes TEXT NOT NULL DEFAULT '');
                        CREATE TABLE inflections (surf TEXT, surf_norm TEXT, lemma TEXT, pos TEXT, features TEXT);
                        CREATE TABLE char_info (ch TEXT PRIMARY KEY, reading TEXT, meaning TEXT, radical TEXT, strokes INTEGER, grade TEXT, reading_alt TEXT);
                        -- Mirror spanish-grammar-v1.sqlite insertion order: adj row precedes noun row at freq_rank=617.
                        INSERT INTO lexicon (rowid, surf, surf_norm, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, is_colloquial, usage_notes) VALUES
                          (912, 'café', 'cafe', '', 'adj', '', 'café', 'brown', 'brown', '', '', '', '{}', 617, 0, ''),
                          (913, 'café', 'cafe', '', 'noun', 'm', 'café', 'coffee', 'coffee', '', '', '', '{}', 617, 0, ''),
                          (100, 'un', 'un', '', 'det', 'm', 'uno', 'a / an', 'a / an', '', '', '', '{}', 11, 0, ''),
                          (101, 'por', 'por', '', 'prep', '', 'por', 'for / by', 'for / by', '', '', '', '{}', 12, 0, ''),
                          (102, 'favor', 'favor', '', 'noun', 'm', 'favor', 'favor', 'favor', '', '', '', '{}', 102, 0, ''),
                          (103, 'mañana', 'mañana', '', 'noun', 'f', 'mañana', 'tomorrow', 'tomorrow', '', '', '', '{}', 120, 0, ''),
                          (104, 'camisa', 'camisa', '', 'noun', 'f', 'camisa', 'shirt', 'shirt', '', '', '', '{}', 2116, 1, ''),
                          (105, 'tengo', 'tengo', '', 'verb', '', 'tener', 'have', 'have', '', '', '', '{}', 80, 0, ''),
                          (106, 'es', 'es', '', 'verb', '', 'ser', 'be', 'be', '', '', '', '{}', 10, 0, ''),
                          (107, 'malo', 'malo', '', 'adj', '', 'malo', 'bad', 'bad', '', '', '', '{}', 476, 0, ''),
                          (108, 'malo', 'malo', '', 'noun', 'm', 'malo', 'devil', 'devil', '', '', '', '{}', 476, 0, ''),
                          (109, 'parece', 'parece', '', 'verb', '', 'parecer', 'seem', 'seem', '', '', '', '{}', 220, 0, ''),
                          (110, 'fuerte', 'fuerte', '', 'adj', '', 'fuerte', 'strong', 'strong', '', '', '', '{}', 450, 0, ''),
                          (111, 'fuerte', 'fuerte', '', 'noun', 'm', 'fuerte', 'fort', 'fort', '', '', '', '{}', 450, 0, ''),
                          (112, 'abrazo', 'abrazo', '', 'noun', 'm', 'abrazo', 'hug', 'hug', '', '', '', '{}', 1200, 0, ''),
                          (113, 'queda', 'queda', '', 'verb', '', 'quedar', 'remain', 'remain', '', '', '', '{}', 300, 0, ''),
                          (114, 'claro', 'claro', '', 'adj', '', 'claro', 'clear', 'clear', '', '', '', '{}', 420, 0, ''),
                          (115, 'claro', 'claro', '', 'noun', 'm', 'claro', 'clearing', 'clearing', '', '', '', '{}', 420, 0, ''),
                          (116, 'guardar', 'guardar', '', 'verb', '', 'guardar', 'save / keep', 'save / keep', '', '', '', '{}', 900, 0, ''),
                          (117, 'cena', 'cena', '', 'noun', 'f', 'cena', 'dinner', 'dinner', '', '', '', '{}', 1100, 0, ''),
                          (118, 'caliente', 'caliente', '', 'adj', '', 'caliente', 'warm / hot', 'warm / hot', '', '', '', '{}', 1050, 0, '');
                        INSERT INTO inflections (surf, surf_norm, lemma, pos, features) VALUES
                          ('guardé', 'guarde', 'guardar', 'verb', 'V;IND;PST;PFV;1;SG');
                    ''')
                    con.commit()
                    con.close()
                    """
                        .trimIndent(),
                    cafeDb.absolutePath,
                )
                .start()
                .also { check(it.waitFor() == 0) }

            fun assertCafeBehavior(es: EsGrammarAnalyzer, label: String) {
                val q = es.explain("¿Café mañana?")
                val qCafe = q.tokens.first { it.raw.equals("Café", ignoreCase = true) }.primary
                assertEquals("$label ¿Café mañana? pos", "noun", qCafe?.pos)
                assertTrue(
                    "$label ¿Café mañana? gloss=${qCafe?.shortGloss}",
                    qCafe?.shortGloss?.contains("coffee", ignoreCase = true) == true,
                )
                assertFalse(
                    "$label ¿Café mañana? must not be brown",
                    qCafe?.shortGloss?.contains("brown", ignoreCase = true) == true,
                )

                val det = es.explain("un café por favor")
                val detCafe = det.tokens.first { it.raw.equals("café", ignoreCase = true) }.primary
                assertEquals("$label un café por favor pos", "noun", detCafe?.pos)
                assertTrue(
                    "$label un café por favor gloss=${detCafe?.shortGloss}",
                    detCafe?.shortGloss?.contains("coffee", ignoreCase = true) == true,
                )
                assertFalse(
                    "$label un café por favor must not be brown",
                    detCafe?.shortGloss?.contains("brown", ignoreCase = true) == true,
                )

                val afterBoundary = es.explain("Tengo camisa. ¿Café mañana?")
                val boundaryCafe =
                    afterBoundary.tokens.first { it.raw.equals("Café", ignoreCase = true) }.primary
                assertEquals("$label after sentence boundary pos", "noun", boundaryCafe?.pos)
                assertTrue(
                    "$label after sentence boundary gloss=${boundaryCafe?.shortGloss}",
                    boundaryCafe?.shortGloss?.contains("coffee", ignoreCase = true) == true,
                )

                val adj = es.explain("camisa café")
                val adjCafe = adj.tokens.first { it.raw.equals("café", ignoreCase = true) }.primary
                assertEquals("$label camisa café pos", "adj", adjCafe?.pos)
                assertTrue(
                    "$label camisa café gloss=${adjCafe?.shortGloss}",
                    adjCafe?.shortGloss?.contains("brown", ignoreCase = true) == true,
                )

                val malo = es.explain("es malo")
                val maloTok = malo.tokens.first { it.raw.equals("malo", ignoreCase = true) }.primary
                if (maloTok != null) {
                    assertEquals("$label es malo pos", "adj", maloTok.pos)
                    assertTrue(
                        "$label es malo gloss=${maloTok.shortGloss}",
                        maloTok.shortGloss.contains("bad", ignoreCase = true),
                    )
                }

                val pareceMalo = es.explain("parece malo")
                val pareceMaloTok =
                    pareceMalo.tokens.first { it.raw.equals("malo", ignoreCase = true) }.primary
                assertEquals("$label parece malo pos", "adj", pareceMaloTok?.pos)

                val fuerte = es.explain("un fuerte abrazo")
                val fuerteTok =
                    fuerte.tokens.first { it.raw.equals("fuerte", ignoreCase = true) }.primary
                assertEquals("$label un fuerte abrazo pos", "adj", fuerteTok?.pos)

                val claro = es.explain("queda claro")
                val claroTok =
                    claro.tokens.first { it.raw.equals("claro", ignoreCase = true) }.primary
                assertEquals("$label queda claro pos", "adj", claroTok?.pos)

                val unCafe = es.explain("un café")
                val unCafeTok =
                    unCafe.tokens.first { it.raw.equals("café", ignoreCase = true) }.primary
                assertEquals("$label un café pos", "noun", unCafeTok?.pos)
                assertTrue(
                    "$label un café gloss=${unCafeTok?.shortGloss}",
                    unCafeTok?.shortGloss?.contains("coffee", ignoreCase = true) == true,
                )

                val guarde = es.explain("guardé cena caliente")
                val guardeWords = guarde.tokens.filter { it.kind == "word" }.map { it.primary?.pos }
                assertEquals(
                    "$label guardé cena caliente pos sequence",
                    listOf("verb", "noun", "adj"),
                    guardeWords,
                )
            }

            EsGrammarAnalyzer(GrammarDbSupport("es", PythonSqliteGrammarSqlBackend(cafeDb))).use {
                es ->
                assertCafeBehavior(es, "synthetic")
            }

            val realEsPack =
                File("/home/ai/Development/vipi-grammar-lab/dist/spanish-grammar-v1.sqlite")
            if (realEsPack.isFile) {
                EsGrammarAnalyzer(GrammarDbSupport("es", PythonSqliteGrammarSqlBackend(realEsPack)))
                    .use { es -> assertCafeBehavior(es, "real-spanish-pack") }
            }
        } finally {
            cafeDb.delete()
        }
    }

    @Test
    fun canonical66VectorsManifestAndLiveSqliteParityWhenDistPresent() {
        val repoRoot =
            listOf(File("../.."), File(".."), File(".")).firstOrNull {
                File(it, "qa/protocol/grammar/french-grammar-vectors-v1.json").isFile
            } ?: error("Could not locate qa/protocol/grammar from ${File(".").absolutePath}")

        val allVectorSpecs =
            listOf(
                Triple("ar", "arabic-grammar-vectors-v1.json", "arabic-grammar-msa-v1.sqlite"),
                Triple("de", "de-grammar-vectors-v1.json", "german-grammar-v1.sqlite"),
                Triple("es", "es-grammar-vectors-v1.json", "spanish-grammar-v1.sqlite"),
                Triple("fr", "french-grammar-vectors-v1.json", "french-grammar-v1.sqlite"),
                Triple("ja", "ja-grammar-vectors-v1.json", "japanese-grammar-v1.sqlite"),
                Triple("ko", "ko-grammar-vectors-v1.json", "korean-grammar-v1.sqlite"),
                Triple("pt", "portuguese-grammar-vectors-v1.json", "portuguese-grammar-v1.sqlite"),
                Triple("ru", "ru-grammar-vectors-v1.json", "russian-grammar-v1.sqlite"),
                Triple("tr", "tr-grammar-vectors-v1.json", "turkish-grammar-v1.sqlite"),
                Triple("zh", "zh-grammar-vectors-v1.json", "chinese-grammar-v1.sqlite"),
            )

        var manifestTotal = 0
        for ((_, vecName, _) in allVectorSpecs) {
            val vecFile = File(repoRoot, "qa/protocol/grammar/$vecName")
            assertTrue("Missing vector file $vecName", vecFile.isFile)
            val arr = JSONObject(vecFile.readText(Charsets.UTF_8)).getJSONArray("vectors")
            manifestTotal += arr.length()
        }
        assertEquals("Expected 66 total golden vectors across 10 languages", 66, manifestTotal)

        val distDir = File("/home/ai/.gemini/antigravity-cli/scratch/vipi-grammar-lab/dist")
        if (!distDir.isDirectory) return

        var verifiedCount = 0
        var frVerified = 0
        var ptVerified = 0
        for ((lang, vecName, packName) in allVectorSpecs) {
            if (lang == "ar") continue // Arabic uses dedicated Android SQLiteDatabase repository
            val dbFile = File(distDir, packName)
            if (!dbFile.isFile) continue
            val support = GrammarDbSupport(lang, PythonSqliteGrammarSqlBackend(dbFile))
            val engine: GrammarPackEngine =
                when (lang) {
                    "de" -> DeGrammarAnalyzer(support)
                    "es" -> EsGrammarAnalyzer(support)
                    "fr" -> FrGrammarAnalyzer(support)
                    "ja" -> JaGrammarAnalyzer(support)
                    "ko" -> KoGrammarAnalyzer(support)
                    "pt" -> PtGrammarAnalyzer(support)
                    "ru" -> RuGrammarAnalyzer(support)
                    "tr" -> TrGrammarAnalyzer(support)
                    "zh" -> ZhGrammarAnalyzer(support)
                    else -> error("Unexpected lang $lang")
                }
            engine.use { eng ->
                val crossTotal = eng.crossLang.values.sumOf { it.size }
                assertTrue(
                    "$lang cross_lang total should be >= 100 and divisible by 10, got $crossTotal",
                    crossTotal >= 100 && crossTotal % 10 == 0,
                )
                val negLangs = eng.crossLang["core:negation"].orEmpty().map { it.lang }.toSet()
                assertTrue(
                    "$lang core:negation should span >= 10 languages, got ${negLangs.size}",
                    negLangs.size >= 10,
                )
                val missingFlagship = GrammarCatalog.FLAGSHIP_LANGUAGES.filterNot { it in negLangs }
                assertTrue(
                    "$lang core:negation missing flagship languages: $missingFlagship",
                    missingFlagship.isEmpty(),
                )

                val vecFile = File(repoRoot, "qa/protocol/grammar/$vecName")
                val vectors = JSONObject(vecFile.readText(Charsets.UTF_8)).getJSONArray("vectors")
                for (i in 0 until vectors.length()) {
                    val vec = vectors.getJSONObject(i)
                    val name = vec.getString("name")
                    val input = vec.getString("input")
                    val result = eng.explain(input)

                    if (lang == "fr" || lang == "pt") {
                        assertEquals(
                            "$lang/$name register_status",
                            vec.getString("register_status"),
                            result.registerStatus,
                        )
                        val expPhrases = vec.getJSONArray("phrases")
                        val expPhraseList =
                            (0 until expPhrases.length()).map { expPhrases.getString(it) }
                        assertEquals(
                            "$lang/$name phrases",
                            expPhraseList,
                            result.phrases.map { it.phraseId },
                        )
                        val expConstrs = vec.getJSONArray("constructions")
                        val expConstrList =
                            (0 until expConstrs.length()).map { expConstrs.getString(it) }
                        assertEquals(
                            "$lang/$name constructions",
                            expConstrList,
                            result.constructions.map { it.type },
                        )
                    }

                    val expectedTokens = vec.getJSONArray("tokens")
                    assertEquals(
                        "$lang/$name token count",
                        expectedTokens.length(),
                        result.tokens.size,
                    )
                    for (ti in 0 until expectedTokens.length()) {
                        val exp = expectedTokens.getJSONObject(ti)
                        val got = result.tokens[ti]
                        assertEquals("$lang/$name[$ti] kind", exp.getString("kind"), got.kind)
                        assertEquals("$lang/$name[$ti] raw", exp.getString("raw"), got.raw)
                        assertEquals(
                            "$lang/$name[$ti] start_utf16",
                            exp.getInt("start_utf16"),
                            got.startUtf16,
                        )
                        assertEquals(
                            "$lang/$name[$ti] end_utf16",
                            exp.getInt("end_utf16"),
                            got.endUtf16,
                        )
                        if (exp.has("resolved") && !exp.isNull("resolved")) {
                            assertEquals(
                                "$lang/$name[$ti] resolved",
                                exp.getBoolean("resolved"),
                                got.resolved,
                            )
                        }
                        got.primary?.let { primary ->
                            if (exp.has("lemma") && !exp.isNull("lemma")) {
                                assertEquals(
                                    "$lang/$name[$ti] lemma",
                                    exp.getString("lemma"),
                                    primary.lemma,
                                )
                            }
                            if (exp.has("pos") && !exp.isNull("pos")) {
                                val expectedPos =
                                    if (
                                        lang == "es" &&
                                            name == "es_vamonos_slang" &&
                                            got.raw == "ya"
                                    ) {
                                        // Checkpoint 4 fix: everyday adverb "ya" ("already / now")
                                        // supersedes the rare correlative conjunction "first then"
                                        // captured in the older es-grammar-vectors-v1.json file.
                                        "adv"
                                    } else {
                                        exp.getString("pos")
                                    }
                                assertEquals(
                                    "$lang/$name[$ti] pos",
                                    expectedPos,
                                    primary.pos,
                                )
                            }
                            if (
                                (lang == "fr" || lang == "pt") &&
                                    exp.has("short_gloss") &&
                                    !exp.isNull("short_gloss")
                            ) {
                                assertEquals(
                                    "$lang/$name[$ti] short_gloss",
                                    exp.getString("short_gloss"),
                                    primary.shortGloss,
                                )
                            }
                        }
                    }
                    verifiedCount++
                    if (lang == "fr") frVerified++
                    if (lang == "pt") ptVerified++
                }

                // Verify live v7 usage_notes surfaced as extraNote for fr & pt
                if (lang == "fr") {
                    val enMsg = eng.explain("J'en veux.")
                    val enTok = enMsg.tokens.first { it.raw == "en" }
                    assertTrue(
                        "Expected French usage_notes on 'en', got '${enTok.primary?.extraNote}'",
                        enTok.primary?.extraNote?.contains("Clitic pronoun") == true,
                    )
                } else if (lang == "pt") {
                    val estarMsg = eng.explain("Estou aqui.")
                    val estarTok = estarMsg.tokens.first { it.raw == "Estou" }
                    assertTrue(
                        "Expected Portuguese usage_notes on 'Estou' (estar), got '${estarTok.primary?.extraNote}'",
                        estarTok.primary?.extraNote?.contains("Temporary state") == true,
                    )
                }
            }
        }
        assertEquals("Expected 6/6 French live SQLite golden vectors verified", 6, frVerified)
        assertEquals("Expected 6/6 Portuguese live SQLite golden vectors verified", 6, ptVerified)
        assertEquals(
            "Expected all 52 non-Arabic v2 SQLite vectors verified (6 fr + 6 pt + 40 existing)",
            52,
            verifiedCount,
        )
    }

    private class PythonSqliteGrammarSqlBackend(dbFile: File) : GrammarSqlBackend {
        private val proc: Process =
            ProcessBuilder(
                    "python3",
                    "-u",
                    "-c",
                    """
                    import json, sqlite3, sys
                    conn = sqlite3.connect(f"file:{sys.argv[1]}?mode=ro", uri=True)
                    for line in sys.stdin:
                        req = json.loads(line)
                        cur = conn.execute(req["sql"], req["args"])
                        print(json.dumps(cur.fetchall()), flush=True)
                    conn.close()
                    """
                        .trimIndent(),
                    dbFile.absolutePath,
                )
                .redirectErrorStream(false)
                .start()
        private val writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
        private val reader = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8))

        override fun rawQuery(sql: String, args: Array<String>?): GrammarSqlCursor {
            val payload =
                JSONObject()
                    .put("sql", sql)
                    .put("args", JSONArray(args?.toList().orEmpty()))
                    .toString()
            writer.write(payload)
            writer.newLine()
            writer.flush()
            val resp = reader.readLine() ?: error("SQLite worker exited unexpectedly for $sql")
            val arr = JSONArray(resp)
            val rows =
                (0 until arr.length()).map { i ->
                    val rowArr = arr.getJSONArray(i)
                    (0 until rowArr.length()).map { j ->
                        if (rowArr.isNull(j)) null else rowArr.get(j)
                    }
                }
            return ListSqlCursor(rows)
        }

        override fun close() {
            try {
                writer.close()
            } finally {
                try {
                    reader.close()
                } finally {
                    proc.destroyForcibly()
                }
            }
        }
    }

    private class InMemoryGrammarSqlBackend(
        private val lexByNorm: Map<String, List<GrammarLexRow>> = emptyMap(),
        private val lexBySurf: Map<String, List<GrammarLexRow>> = emptyMap(),
        private val inflByNorm: Map<String, List<GrammarInflRow>> = emptyMap(),
        private val registerMarkers: List<List<String>> = emptyList(),
        private val cards: List<List<String>> = emptyList(),
        private val phrases: List<List<String>> = emptyList(),
        private val subjTriggers: List<String> = emptyList(),
        private val futSubjTriggers: List<String> = emptyList(),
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
                    "FROM morph_rules WHERE kind='subj_trigger'" in sql ->
                        subjTriggers.map { listOf(it) }
                    "FROM morph_rules WHERE kind='fut_subj_trigger'" in sql ->
                        futSubjTriggers.map { listOf(it) }
                    "FROM register_markers" in sql -> registerMarkers
                    "FROM grammar_cards" in sql -> cards
                    "FROM chat_phrases" in sql -> phrases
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
                r.usageNotes,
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

        override fun columnCount(): Int = rows.getOrNull(idx)?.size ?: 0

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
        etymo: String = "",
        extraJson: String = "",
        usageNotes: String = "",
    ): GrammarLexRow =
        GrammarLexRow(
            surf = surf,
            reading = reading,
            pos = pos,
            subpos = subpos,
            lemma = lemma,
            shortGloss = gloss,
            senses = gloss,
            etymo = etymo,
            example = "",
            register = "",
            extraJson = extraJson,
            freqRank = freq,
            usageNotes = usageNotes,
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
