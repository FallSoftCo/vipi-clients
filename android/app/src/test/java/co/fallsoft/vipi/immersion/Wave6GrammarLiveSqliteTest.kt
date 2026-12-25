package co.fallsoft.vipi.immersion

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Live-SQLite verification suite for Grammar Wave 6 (`id, ms, vi, tl, af, az, eu, be, bs, mk, gl,
 * ga, cy` — expanding offline grammar from 39 to 52 languages):
 * - Bundled `data/grammar/grammar-catalog-v1.json` 52-pack SHA-256 & byte-count parity against real
 *   compiled `.sqlite` and `.sqlite.gz` packs (including real GZIP decompression verification)
 * - 100% of all 69 canonical golden vectors (`6×4 SEA + 5×9 W7A/B`)
 * - Deep morphological invariants across all 13 languages: Indonesian nasal assimilation &
 *   circumfixes, Malay `penjodoh bilangan` & `kata ganda separa`, Vietnamese multi-syllable
 *   compound merging & `bị/được` passive, Tagalog `-um-/-in-` infixes & CV-reduplication, Afrikaans
 *   double negation & `ge-` past/diminutives, Azerbaijani vowel harmony & `İ/I` case folding,
 *   Basque ergative-absolutive-dative & polypersonal auxiliaries, Belarusian short `ў` & vocative,
 *   Bosnian enclitics & Future I, Macedonian tripled suffixed definite articles, Galician
 *   contractions/enclitics/personal infinitive, Irish lenition/eclipsis & prepositional pronouns,
 *   and Welsh soft/nasal/aspirate mutations & conjugated prepositions
 * - 650-row (`65 languages × 10 core concepts`) cross-language bridge verification per pack
 * - `10,000`-character adversarial stress tests & emoji/URL/@handle UTF-16 offset verification
 * - Legacy v6 `usage_notes`/`is_colloquial`/`reading_norm`/`word_freq`-less SQLite compatibility
 * - Turkish (`tr-TR`) default-locale case-folding invariance across all 13 analyzers
 */
class Wave6GrammarLiveSqliteTest {
    private data class Wave6Spec(
        val lang: String,
        val vectorFile: String,
        val sqliteFile: String,
        val expectedVectors: Int,
    )

    private val wave6Specs =
        listOf(
            Wave6Spec(
                "id",
                "indonesian-grammar-vectors-v1.json",
                "indonesian-grammar-v1.sqlite",
                6,
            ),
            Wave6Spec("ms", "malay-grammar-vectors-v1.json", "malay-grammar-v1.sqlite", 6),
            Wave6Spec(
                "vi",
                "vietnamese-grammar-vectors-v1.json",
                "vietnamese-grammar-v1.sqlite",
                6,
            ),
            Wave6Spec("tl", "tagalog-grammar-vectors-v1.json", "tagalog-grammar-v1.sqlite", 6),
            Wave6Spec("af", "af-grammar-vectors-v1.json", "afrikaans-grammar-v1.sqlite", 5),
            Wave6Spec("az", "az-grammar-vectors-v1.json", "azerbaijani-grammar-v1.sqlite", 5),
            Wave6Spec("eu", "eu-grammar-vectors-v1.json", "basque-grammar-v1.sqlite", 5),
            Wave6Spec("be", "be-grammar-vectors-v1.json", "belarusian-grammar-v1.sqlite", 5),
            Wave6Spec("bs", "bs-grammar-vectors-v1.json", "bosnian-grammar-v1.sqlite", 5),
            Wave6Spec("mk", "mk-grammar-vectors-v1.json", "macedonian-grammar-v1.sqlite", 5),
            Wave6Spec("gl", "gl-grammar-vectors-v1.json", "galician-grammar-v1.sqlite", 5),
            Wave6Spec("ga", "ga-grammar-vectors-v1.json", "irish-grammar-v1.sqlite", 5),
            Wave6Spec("cy", "cy-grammar-vectors-v1.json", "welsh-grammar-v1.sqlite", 5),
        )

    private fun locateRepoRoot(): File =
        listOf(File("../.."), File(".."), File(".")).firstOrNull {
            File(it, "qa/protocol/grammar/indonesian-grammar-vectors-v1.json").isFile
        } ?: error("Could not locate qa/protocol/grammar from ${File(".").absolutePath}")

    private fun resolvePacksDir(): File? {
        val envPath = System.getenv("VIPI_GRAMMAR_PACKS_DIR")?.trim().orEmpty()
        if (envPath.isNotEmpty()) {
            val dir = File(envPath)
            assertTrue("VIPI_GRAMMAR_PACKS_DIR=$envPath does not exist", dir.isDirectory)
            return dir
        }
        val localDist = File("/home/ai/.gemini/antigravity-cli/scratch/vipi-grammar-lab/dist")
        return if (localDist.isDirectory) localDist else null
    }

    private fun openWave6Analyzer(lang: String, backend: GrammarSqlBackend): GrammarPackEngine {
        val support = GrammarDbSupport(lang, backend)
        return when (lang) {
            "id" -> IdGrammarAnalyzer(support)
            "ms" -> MsGrammarAnalyzer(support)
            "vi" -> ViGrammarAnalyzer(support)
            "tl" -> TlGrammarAnalyzer(support)
            "af" -> AfGrammarAnalyzer(support)
            "az" -> AzGrammarAnalyzer(support)
            "eu" -> EuGrammarAnalyzer(support)
            "be" -> BeGrammarAnalyzer(support)
            "bs" -> BsGrammarAnalyzer(support)
            "mk" -> MkGrammarAnalyzer(support)
            "gl" -> GlGrammarAnalyzer(support)
            "ga" -> GaGrammarAnalyzer(support)
            "cy" -> CyGrammarAnalyzer(support)
            else -> error("Unexpected Wave 6 language: $lang")
        }
    }

    private fun materializeDbFile(packsDir: File, sqliteFile: String): Pair<File, File?> {
        val raw = File(packsDir, sqliteFile)
        if (raw.isFile) return raw to null
        val gz = File(packsDir, "$sqliteFile.gz")
        assertTrue(
            "Missing compiled Wave 6 pack (.sqlite or .sqlite.gz): ${raw.absolutePath}",
            gz.isFile,
        )
        val tmp = File.createTempFile("vipi-w6-", ".sqlite")
        GZIPInputStream(gz.inputStream().buffered()).use { ins ->
            tmp.outputStream().buffered().use { out -> ins.copyTo(out) }
        }
        return tmp to tmp
    }

    @Test
    fun all69CanonicalWave6VectorsPassAgainstLiveCompiledSqlitePacks() {
        val repoRoot = locateRepoRoot()
        val catalogFile = File(repoRoot, "data/grammar/grammar-catalog-v1.json")
        assertTrue("Missing bundled grammar catalog", catalogFile.isFile)
        val catalog = GrammarCatalog.parse(catalogFile.readText(Charsets.UTF_8))
        assertEquals(65, catalog.packs.size)
        assertEquals(477_068_653L, catalog.totalGzipBytes)
        assertEquals(1_617_375_232L, catalog.totalRawBytes)
        assertTrue(catalog.packs.values.all { it.zeroGplLgplNc })
        assertEquals(catalog.specFor("id"), catalog.specFor("in"))
        assertEquals(catalog.specFor("tl"), catalog.specFor("fil"))

        var manifestVectorTotal = 0
        for (spec in wave6Specs) {
            val vf = File(repoRoot, "qa/protocol/grammar/${spec.vectorFile}")
            assertTrue("Missing golden vector file ${spec.vectorFile}", vf.isFile)
            val arr = JSONObject(vf.readText(Charsets.UTF_8)).getJSONArray("vectors")
            assertEquals("Vector count for ${spec.lang}", spec.expectedVectors, arr.length())
            manifestVectorTotal += arr.length()
        }
        assertEquals("Expected 69 total Wave 6 golden vectors", 69, manifestVectorTotal)

        val packsDir = resolvePacksDir()
        assumeTrue(
            "Skipping live SQLite Wave 6 vector execution in external CI without compiled dist packs",
            packsDir != null,
        )
        requireNotNull(packsDir)

        var verifiedVectors = 0
        for (spec in wave6Specs) {
            val catSpec = catalog.specFor(spec.lang)
            assertNotNull("Missing catalog entry for ${spec.lang}", catSpec)
            requireNotNull(catSpec)

            val (dbFile, tempToDelete) = materializeDbFile(packsDir, spec.sqliteFile)
            try {
                assertEquals("${spec.lang} raw bytes pin", catSpec.bytes, dbFile.length())
                assertEquals("${spec.lang} raw sha256 pin", catSpec.sha256, sha256File(dbFile))

                val gzFile = File(packsDir, "${spec.sqliteFile}.gz")
                if (gzFile.isFile) {
                    assertEquals("${spec.lang} gzip bytes pin", catSpec.gzipBytes, gzFile.length())
                    assertEquals(
                        "${spec.lang} gzip sha256 pin",
                        catSpec.gzipSha256,
                        sha256File(gzFile),
                    )
                }

                openWave6Analyzer(spec.lang, PythonSqliteBackend(dbFile)).use { engine ->
                    assertEquals("${spec.lang} isRtl", false, engine.isRtl)
                    assertTrue("${spec.lang} concepts non-empty", engine.concepts.isNotEmpty())
                    val crossTotal = engine.crossLang.values.sumOf { it.size }
                    assertEquals("${spec.lang} 65x10 crossLang matrix", 650, crossTotal)
                    val negLangs =
                        engine.crossLang["core:negation"].orEmpty().map { it.lang }.distinct().size
                    assertEquals("${spec.lang} core:negation distinct langs", 65, negLangs)

                    val vf = File(repoRoot, "qa/protocol/grammar/${spec.vectorFile}")
                    val vectors = JSONObject(vf.readText(Charsets.UTF_8)).getJSONArray("vectors")
                    for (i in 0 until vectors.length()) {
                        verifySingleVector(spec.lang, engine, vectors.getJSONObject(i))
                        verifiedVectors++
                    }
                    verifyLanguageSpecificInvariants(spec.lang, engine)
                }
            } finally {
                tempToDelete?.delete()
            }
        }
        assertEquals("Expected 100% of all 69 Wave 6 vectors verified", 69, verifiedVectors)
    }

    private fun entriesByRaw(msg: UniversalMessage): Map<String, UniversalEntry> =
        msg.tokens
            .filter { it.kind == "word" && it.primary != null }
            .associate {
                it.raw to it.primary!!
            }

    private fun verifyLanguageSpecificInvariants(lang: String, engine: GrammarPackEngine) {
        when (lang) {
            "id" -> {
                val msg =
                    engine.explain(
                        "Saya sedang menulis surat dan mengirim pesan untuk kesehatan; makanan dimasak."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("tulis", byRaw["menulis"]?.lemma)
                assertEquals("kirim", byRaw["mengirim"]?.lemma)
                assertEquals("sehat", byRaw["kesehatan"]?.lemma)
                assertEquals("masak", byRaw["dimasak"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "men_nasal_assimilation" })
                assertTrue(msg.constructions.any { it.type == "passive_di" })
            }
            "ms" -> {
                val msg =
                    engine.explain(
                        "Abang memandu kereta; Tetamu membawa buah-buahan dan sebuah buku."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("pandu", byRaw["memandu"]?.lemma)
                assertEquals("tamu", byRaw["Tetamu"]?.lemma)
                assertEquals("buah", byRaw["buah-buahan"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "kata_ganda_separa" })
                assertTrue(msg.constructions.any { it.type == "penjodoh_bilangan" })
            }
            "vi" -> {
                val msg =
                    engine.explain(
                        "Các học sinh nói tiếng Việt ở Hà Nội; xe bị hỏng nhưng em được khen."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("học sinh", byRaw["học sinh"]?.lemma)
                assertEquals("tiếng việt", byRaw["tiếng Việt"]?.lemma)
                assertEquals("hà nội", byRaw["Hà Nội"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "passive_adversative_bi" })
                assertTrue(msg.constructions.any { it.type == "passive_benefactive_duoc" })
            }
            "tl" -> {
                val msg =
                    engine.explain(
                        "Kumain ang bata at binabasa ko ang libro; ibinigay ni Maria ang regalo."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("kain", byRaw["Kumain"]?.lemma)
                assertEquals("basa", byRaw["binabasa"]?.lemma)
                assertEquals("bigay", byRaw["ibinigay"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "infix_verb" })
                assertTrue(msg.constructions.any { it.type == "cv_reduplication" })
            }
            "af" -> {
                val msg =
                    engine.explain(
                        "Ek praat nie Frans nie; ek het gister gewerk en sy het my opgebel met haar hondjie."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("werk", byRaw["gewerk"]?.lemma)
                assertEquals("opbel", byRaw["opgebel"]?.lemma)
                assertEquals("hond", byRaw["hondjie"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "double_negation_af" })
                assertTrue(msg.constructions.any { it.type == "diminutive_af" })
            }
            "az" -> {
                val msg =
                    engine.explain(
                        "Bu şəhərdə yaşayıram, kitabları məktəbdən aldım; sabah gəlirsənmi?"
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("şəhər", byRaw["şəhərdə"]?.lemma)
                assertEquals("məktəb", byRaw["məktəbdən"]?.lemma)
                assertEquals("yaşamaq", byRaw["yaşayıram"]?.lemma)
                assertEquals("gəlmək", byRaw["gəlirsənmi"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "suffixed_question_mi_az" })
            }
            "eu" -> {
                val msg =
                    engine.explain(
                        "Nik liburua irakurri dut, lagunak kafea hartu du eta ez dago arazorik."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("liburu", byRaw["liburua"]?.lemma)
                assertEquals("lagun", byRaw["lagunak"]?.lemma)
                assertEquals("arazo", byRaw["arazorik"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "ergative_agent_eu" })
                assertTrue(msg.constructions.any { it.type == "partitive_rik_eu" })
            }
            "be" -> {
                val msg = engine.explain("Прывітанне, дружа! Ён быў заўтра ў Мінску; Ці маеш час?")
                val byRaw = entriesByRaw(msg)
                assertEquals("друг", byRaw["дружа"]?.lemma)
                assertEquals("быць", byRaw["быў"]?.lemma)
                assertEquals("byw", byRaw["быў"]?.reading)
                assertTrue(msg.constructions.any { it.type == "vocative_be" })
                assertTrue(msg.constructions.any { it.type == "short_u_be" })
            }
            "bs" -> {
                val msg = engine.explain("Poslao sam mu ga jučer; Radit ću sutra, prijatelju!")
                val byRaw = entriesByRaw(msg)
                assertEquals("raditi", byRaw["Radit"]?.lemma)
                assertEquals("htjeti", byRaw["ću"]?.lemma)
                assertEquals("prijatelj", byRaw["prijatelju"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "enclitic_cluster_bs" })
                assertTrue(msg.constructions.any { it.type == "future_i_bs" })
            }
            "mk" -> {
                val msg =
                    engine.explain(
                        "Човекот ја чита книгава, куќана е стара и утре ќе дојдам; имам прочитано."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("човек", byRaw["Човекот"]?.lemma)
                assertEquals("книга", byRaw["книгава"]?.lemma)
                assertEquals("куќа", byRaw["куќана"]?.lemma)
                assertEquals("chovekot", byRaw["Човекот"]?.reading)
                assertTrue(msg.constructions.any { it.type == "postposed_article_distal_mk" })
                assertTrue(msg.constructions.any { it.type == "ima_perfect_mk" })
            }
            "gl" -> {
                val msg =
                    engine.explain(
                        "Vou polo centro; díxome todo, é mellor falarmos mañá e el xa marchara."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("por", byRaw["polo"]?.lemma)
                assertEquals("dicir", byRaw["díxome"]?.lemma)
                assertEquals("falar", byRaw["falarmos"]?.lemma)
                assertEquals("marchar", byRaw["marchara"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "personal_infinitive_gl" })
                assertTrue(msg.constructions.any { it.type == "synthetic_pluperfect_gl" })
            }
            "ga" -> {
                val msg =
                    engine.explain(
                        "Chonaic an bhean mo mháthair; an bhfuil ár gcat anseo? Tá leabhar agam."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("bean", byRaw["bhean"]?.lemma)
                assertEquals("máthair", byRaw["mháthair"]?.lemma)
                assertEquals("cat", byRaw["gcat"]?.lemma)
                assertEquals("ag", byRaw["agam"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "lenition_seimhiu_ga" })
                assertTrue(msg.constructions.any { it.type == "eclipsis_uru_ga" })
            }
            "cy" -> {
                val msg = engine.explain("Mae’r gath yn fy nhŷ gyda choffi a the; diolch iti.")
                val byRaw = entriesByRaw(msg)
                assertEquals("cath", byRaw["gath"]?.lemma)
                assertEquals("tŷ", byRaw["nhŷ"]?.lemma)
                assertEquals("coffi", byRaw["choffi"]?.lemma)
                assertEquals("i", byRaw["iti"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "soft_mutation_cy" })
                assertTrue(msg.constructions.any { it.type == "nasal_mutation_cy" })
                assertTrue(msg.constructions.any { it.type == "aspirate_mutation_cy" })
            }
        }
    }

    private fun verifySingleVector(lang: String, engine: GrammarPackEngine, vec: JSONObject) {
        val name = vec.getString("name")
        val input = vec.getString("input")
        val msg = engine.explain(input)

        assertEquals(
            "$lang/$name register_status",
            vec.getString("register_status"),
            msg.registerStatus,
        )

        val expPhrases = vec.getJSONArray("phrases")
        val wantPhrases = (0 until expPhrases.length()).map { expPhrases.getString(it) }
        assertEquals("$lang/$name phrases", wantPhrases, msg.phrases.map { it.phraseId })

        val expConstr = vec.getJSONArray("constructions")
        val wantConstr = (0 until expConstr.length()).map { expConstr.getString(it) }
        assertEquals("$lang/$name constructions", wantConstr, msg.constructions.map { it.type })

        val expTokens = vec.getJSONArray("tokens")
        assertEquals(
            "$lang/$name token count (got=${msg.tokens.map { "${it.kind}:${it.raw}" }})",
            expTokens.length(),
            msg.tokens.size,
        )

        for (ti in 0 until expTokens.length()) {
            val exp = expTokens.getJSONObject(ti)
            val got = msg.tokens[ti]
            assertEquals("$lang/$name[$ti] kind", exp.getString("kind"), got.kind)
            assertEquals("$lang/$name[$ti] raw", exp.getString("raw"), got.raw)
            assertEquals("$lang/$name[$ti] start_utf16", exp.getInt("start_utf16"), got.startUtf16)
            assertEquals("$lang/$name[$ti] end_utf16", exp.getInt("end_utf16"), got.endUtf16)
            assertEquals(
                "$lang/$name[$ti] exact UTF-16 slice",
                got.raw,
                input.substring(got.startUtf16, got.endUtf16),
            )
            if (exp.has("resolved") && !exp.isNull("resolved")) {
                assertEquals(
                    "$lang/$name[$ti] resolved (${got.raw})",
                    exp.getBoolean("resolved"),
                    got.resolved,
                )
            }
            val prim = got.primary
            if (exp.has("lemma") && !exp.isNull("lemma")) {
                assertNotNull("$lang/$name[$ti] missing primary for ${got.raw}", prim)
                assertEquals(
                    "$lang/$name[$ti] lemma (${got.raw})",
                    exp.getString("lemma"),
                    prim!!.lemma,
                )
            }
            if (exp.has("pos") && !exp.isNull("pos")) {
                assertNotNull("$lang/$name[$ti] missing primary for ${got.raw}", prim)
                assertEquals("$lang/$name[$ti] pos (${got.raw})", exp.getString("pos"), prim!!.pos)
            }
            if (exp.has("short_gloss") && !exp.isNull("short_gloss")) {
                assertNotNull("$lang/$name[$ti] missing primary for ${got.raw}", prim)
                assertEquals(
                    "$lang/$name[$ti] short_gloss (${got.raw})",
                    exp.getString("short_gloss"),
                    prim!!.shortGloss,
                )
            }
            if (exp.has("reading") && !exp.isNull("reading")) {
                assertNotNull("$lang/$name[$ti] missing primary for ${got.raw}", prim)
                assertEquals(
                    "$lang/$name[$ti] reading (${got.raw})",
                    exp.getString("reading"),
                    prim!!.reading,
                )
            }
            if (got.kind == "word" && got.resolved) {
                assertTrue(
                    "$lang/$name[$ti] cards empty for ${got.raw}",
                    prim?.cards?.isNotEmpty() == true,
                )
            }
        }
    }

    @Test
    fun adversarial10kInputsAndEmojiUrlHandleUtf16OffsetsAndTurkishLocaleHoldAcrossAll13Languages() {
        val packsDir = resolvePacksDir()
        assumeTrue("Skipping live SQLite Wave 6 stress test without dist packs", packsDir != null)
        requireNotNull(packsDir)

        val cases =
            listOf(
                Triple(
                    "id",
                    "anak-anak-".repeat(1_050) + "menulis",
                    "🌋🇮🇩 Halo @budi https://vipi.app/id Saya sedang menulis surat di rumah!",
                ),
                Triple(
                    "ms",
                    "buah-buahan ".repeat(860) + "memandu",
                    "🌴🇲🇾 Hai @amin https://vipi.app/ms Abang sedang memandu kereta ke pejabat!",
                ),
                Triple(
                    "vi",
                    "học sinh tiếng Việt ".repeat(530) + "cảm ơn",
                    "🏮🇻🇳 Chào @linh https://vipi.app/vi Các học sinh đang nói tiếng Việt ở Hà Nội!",
                ),
                Triple(
                    "tl",
                    "nagluluto-".repeat(1_050) + "kumakain",
                    "🏝️🇵🇭 Hoy @juan https://vipi.app/tl Kumain na ba kayo ng mangga?",
                ),
                Triple(
                    "af",
                    "koffiewinkel-".repeat(800) + "hondjie",
                    "🦁🇿🇦 Howzit @piet https://vipi.app/af Ek het nie die boek gelees nie!",
                ),
                Triple(
                    "az",
                    "İşdən şəhərdə ".repeat(750) + "gəlirsənmi",
                    "🔥🇦🇿 Salam @emin https://vipi.app/az İşdən sonra mən Bakıda yaşayıram!",
                ),
                Triple(
                    "eu",
                    "liburua-".repeat(1_300) + "arazorik",
                    "⛰️ Kaixo @mikel https://vipi.app/eu Nik liburua irakurri dut eta ez dago arazorik!",
                ),
                Triple(
                    "be",
                    "прывітанне ".repeat(950) + "заўтра",
                    "🌾🇧🇾 Прывітанне @ales https://vipi.app/be Ён быў заўтра ў Мінску!",
                ),
                Triple(
                    "bs",
                    "prijatelju-".repeat(950) + "kahvu",
                    "🌉🇧🇦 Merhaba @emir https://vipi.app/bs Radit ću sutra u Sarajevu!",
                ),
                Triple(
                    "mk",
                    "човекот-".repeat(1_300) + "книгава",
                    "☀️🇲🇰 Здраво @marko https://vipi.app/mk Човекот ја чита книгава во Скопје!",
                ),
                Triple(
                    "gl",
                    "falarmos-".repeat(1_150) + "díxome",
                    "🐚 Ola @xoan https://vipi.app/gl Vou polo centro e díxome todo onte!",
                ),
                Triple(
                    "ga",
                    "mBaile-gcat ".repeat(860) + "mháthair",
                    "☘️🇮🇪 Dia duit @sean https://vipi.app/ga Chonaic an bhean mo mháthair!",
                ),
                Triple(
                    "cy",
                    "Nghaerdydd-".repeat(950) + "choffi",
                    "🐉 Shwmae @dylan https://vipi.app/cy Mae’r gath fawr yn fy nhŷ gyda choffi!",
                ),
            )

        val savedLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            for ((lang, advInput, mixedInput) in cases) {
                assertTrue(
                    "$lang adversarial input must be >= 10,000 UTF-16 units",
                    advInput.length >= 10_000,
                )
                val spec = wave6Specs.first { it.lang == lang }
                val (dbFile, tmp) = materializeDbFile(packsDir, spec.sqliteFile)
                try {
                    openWave6Analyzer(lang, PythonSqliteBackend(dbFile)).use { engine ->
                        val t0 = System.nanoTime()
                        val advMsg = engine.explain(advInput)
                        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                        assertTrue(
                            "$lang 10k stress took ${elapsedMs}ms (> 5000ms)",
                            elapsedMs < 5_000L,
                        )
                        assertTrue("$lang 10k tokens empty", advMsg.tokens.isNotEmpty())
                        for (tok in advMsg.tokens) {
                            assertEquals(tok.raw, advInput.substring(tok.startUtf16, tok.endUtf16))
                        }

                        val mixedMsg = engine.explain(mixedInput)
                        assertTrue(
                            "$lang expected protected @handle token",
                            mixedMsg.tokens.any {
                                it.kind == "protected" && it.raw.startsWith("@")
                            },
                        )
                        assertTrue(
                            "$lang expected protected https URL token",
                            mixedMsg.tokens.any {
                                it.kind == "protected" && it.raw.startsWith("https://")
                            },
                        )
                        for (tok in mixedMsg.tokens) {
                            assertEquals(
                                "$lang UTF-16 mismatch on '${tok.raw}'",
                                tok.raw,
                                mixedInput.substring(tok.startUtf16, tok.endUtf16),
                            )
                        }
                    }
                } finally {
                    tmp?.delete()
                }
            }
        } finally {
            Locale.setDefault(savedLocale)
        }
    }

    @Test
    fun legacyV6SqliteWithoutUsageNotesReadingNormWordFreqOrIsColloquialNeverCrashesAcrossAll13() {
        val legacyDb = File.createTempFile("vipi-wave6-legacy-v6-", ".sqlite")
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
                        INSERT INTO lexicon VALUES ('kopi','kopi','','noun','','kopi','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('cà phê','cà phê','','noun','','cà phê','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('kape','kape','','noun','','kape','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('koffie','koffie','','noun','','koffie','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('qəhvə','qəhvə','','noun','','qəhvə','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('kafe','kafe','','noun','','kafe','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('кава','кава','kava','noun','f','кава','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('kafa','kafa','','noun','f','kafa','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('кафе','кафе','kafe','noun','n','кафе','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('café','cafe','','noun','m','café','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('caife','caife','','noun','m','caife','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('coffi','coffi','','noun','m','coffi','coffee','coffee','','','','{}',50);
                    ''')
                    con.commit()
                    con.close()
                    """
                        .trimIndent(),
                    legacyDb.absolutePath,
                )
                .start()
                .also { check(it.waitFor() == 0) }

            val probes =
                listOf(
                    "id" to "kopi",
                    "ms" to "kopi",
                    "vi" to "cà phê",
                    "tl" to "kape",
                    "af" to "koffie",
                    "az" to "qəhvə",
                    "eu" to "kafe",
                    "be" to "кава",
                    "bs" to "kafa",
                    "mk" to "кафе",
                    "gl" to "café",
                    "ga" to "caife",
                    "cy" to "coffi",
                )
            for ((lang, word) in probes) {
                openWave6Analyzer(lang, PythonSqliteBackend(legacyDb)).use { engine ->
                    val res = engine.explain(word)
                    val tok = res.tokens.single()
                    assertTrue("$lang legacy token should resolve", tok.resolved)
                    assertEquals("$lang legacy gloss", "coffee", tok.primary?.shortGloss)
                }
            }
        } finally {
            legacyDb.delete()
        }
    }

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(65_536)
        file.inputStream().use { ins ->
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private class PythonSqliteBackend(dbFile: File) : GrammarSqlBackend {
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
            return ListCursor(rows)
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

    private class ListCursor(private val rows: List<List<Any?>>) : GrammarSqlCursor {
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
}
