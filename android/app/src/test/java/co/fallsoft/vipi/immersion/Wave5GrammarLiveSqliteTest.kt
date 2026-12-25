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
 * Live-SQLite verification suite for Grammar Wave 4C + Wave 5 (`sk, hr, sr, bg, sl, is, sq, fi, hu,
 * et, lt, lv, sw` — expanding offline grammar from 26 to 39 languages):
 * - Bundled `data/grammar/grammar-catalog-v1.json` 39-pack SHA-256 & byte-count parity against real
 *   compiled `.sqlite` and `.sqlite.gz` packs (including real GZIP decompression verification)
 * - 100% of all 71 canonical golden vectors (`5×7 Wave 4C + 6×6 Wave 5`)
 * - Deep morphological invariants: Serbian Cyrillic/Latin dual-script parity, Swahili Bantu verb
 *   peeler (`ni-na-ku-pend-a`), Finnish/Hungarian vowel-harmony case peelers, Icelandic suffixed
 *   articles, Bulgarian postposed definite enclitics & evidential, Slovenian dual, Albanian
 *   admirative, Slovak rhythmic law, Croatian Future I, Estonian gradation, Lithuanian mobile
 *   reflexive `-si-`, and Latvian debitive `jā-`
 * - 650-row (`65 languages × 10 core concepts`) cross-language bridge verification per pack
 * - `10,000`-character adversarial stress tests & emoji/URL/@handle UTF-16 offset verification
 * - Legacy v6 `usage_notes`/`is_colloquial`/`word_freq`/`id`-less SQLite schema compatibility
 * - Turkish (`tr-TR`) default-locale case-folding invariance across all 13 analyzers
 */
class Wave5GrammarLiveSqliteTest {
    private data class Wave5Spec(
        val lang: String,
        val vectorFile: String,
        val sqliteFile: String,
        val expectedVectors: Int,
    )

    private val wave5Specs =
        listOf(
            Wave5Spec("sk", "sk-grammar-vectors-v1.json", "slovak-grammar-v1.sqlite", 5),
            Wave5Spec("hr", "hr-grammar-vectors-v1.json", "croatian-grammar-v1.sqlite", 5),
            Wave5Spec("sr", "sr-grammar-vectors-v1.json", "serbian-grammar-v1.sqlite", 5),
            Wave5Spec("bg", "bg-grammar-vectors-v1.json", "bulgarian-grammar-v1.sqlite", 5),
            Wave5Spec("sl", "sl-grammar-vectors-v1.json", "slovenian-grammar-v1.sqlite", 5),
            Wave5Spec("is", "is-grammar-vectors-v1.json", "icelandic-grammar-v1.sqlite", 5),
            Wave5Spec("sq", "sq-grammar-vectors-v1.json", "albanian-grammar-v1.sqlite", 5),
            Wave5Spec("fi", "finnish-grammar-vectors-v1.json", "finnish-grammar-v1.sqlite", 6),
            Wave5Spec("hu", "hungarian-grammar-vectors-v1.json", "hungarian-grammar-v1.sqlite", 6),
            Wave5Spec("et", "estonian-grammar-vectors-v1.json", "estonian-grammar-v1.sqlite", 6),
            Wave5Spec(
                "lt",
                "lithuanian-grammar-vectors-v1.json",
                "lithuanian-grammar-v1.sqlite",
                6,
            ),
            Wave5Spec("lv", "latvian-grammar-vectors-v1.json", "latvian-grammar-v1.sqlite", 6),
            Wave5Spec("sw", "swahili-grammar-vectors-v1.json", "swahili-grammar-v1.sqlite", 6),
        )

    private fun locateRepoRoot(): File =
        listOf(File("../.."), File(".."), File(".")).firstOrNull {
            File(it, "qa/protocol/grammar/swahili-grammar-vectors-v1.json").isFile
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

    private fun openWave5Analyzer(lang: String, backend: GrammarSqlBackend): GrammarPackEngine {
        val support = GrammarDbSupport(lang, backend)
        return when (lang) {
            "sk" -> SkGrammarAnalyzer(support)
            "hr" -> HrGrammarAnalyzer(support)
            "sr" -> SrGrammarAnalyzer(support)
            "bg" -> BgGrammarAnalyzer(support)
            "sl" -> SlGrammarAnalyzer(support)
            "is" -> IsGrammarAnalyzer(support)
            "sq" -> SqGrammarAnalyzer(support)
            "fi" -> FiGrammarAnalyzer(support)
            "hu" -> HuGrammarAnalyzer(support)
            "et" -> EtGrammarAnalyzer(support)
            "lt" -> LtGrammarAnalyzer(support)
            "lv" -> LvGrammarAnalyzer(support)
            "sw" -> SwGrammarAnalyzer(support)
            else -> error("Unexpected Wave 4C/5 language: $lang")
        }
    }

    private fun materializeDbFile(packsDir: File, sqliteFile: String): Pair<File, File?> {
        val raw = File(packsDir, sqliteFile)
        if (raw.isFile) return raw to null
        val gz = File(packsDir, "$sqliteFile.gz")
        assertTrue(
            "Missing compiled Wave 4C/5 pack (.sqlite or .sqlite.gz): ${raw.absolutePath}",
            gz.isFile,
        )
        val tmp = File.createTempFile("vipi-w5-", ".sqlite")
        GZIPInputStream(gz.inputStream().buffered()).use { ins ->
            tmp.outputStream().buffered().use { out -> ins.copyTo(out) }
        }
        return tmp to tmp
    }

    @Test
    fun all71CanonicalWave4CAnd5VectorsPassAgainstLiveCompiledSqlitePacks() {
        val repoRoot = locateRepoRoot()
        val catalogFile = File(repoRoot, "data/grammar/grammar-catalog-v1.json")
        assertTrue("Missing bundled grammar catalog", catalogFile.isFile)
        val catalog = GrammarCatalog.parse(catalogFile.readText(Charsets.UTF_8))
        assertEquals(39, catalog.packs.size)
        assertEquals(378_883_699L, catalog.totalGzipBytes)
        assertEquals(1_277_923_328L, catalog.totalRawBytes)
        assertTrue(catalog.packs.values.all { it.zeroGplLgplNc })

        var manifestVectorTotal = 0
        for (spec in wave5Specs) {
            val vf = File(repoRoot, "qa/protocol/grammar/${spec.vectorFile}")
            assertTrue("Missing golden vector file ${spec.vectorFile}", vf.isFile)
            val arr = JSONObject(vf.readText(Charsets.UTF_8)).getJSONArray("vectors")
            assertEquals("Vector count for ${spec.lang}", spec.expectedVectors, arr.length())
            manifestVectorTotal += arr.length()
        }
        assertEquals("Expected 71 total Wave 4C/5 golden vectors", 71, manifestVectorTotal)

        val packsDir = resolvePacksDir()
        assumeTrue(
            "Skipping live SQLite Wave 4C/5 vector execution in external CI without compiled dist packs",
            packsDir != null,
        )
        requireNotNull(packsDir)

        var verifiedVectors = 0
        for (spec in wave5Specs) {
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

                openWave5Analyzer(spec.lang, PythonSqliteBackend(dbFile)).use { engine ->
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
        assertEquals("Expected 100% of all 71 Wave 4C/5 vectors verified", 71, verifiedVectors)
    }

    private fun verifyLanguageSpecificInvariants(lang: String, engine: GrammarPackEngine) {
        when (lang) {
            "sr" -> {
                val cyr = engine.explain("Хоћу да идем кући и радићу сутра; љубав.")
                val lat = engine.explain("Hoću da idem kući i radiću sutra; ljubav.")
                val wc = cyr.tokens.filter { it.kind == "word" }
                val wl = lat.tokens.filter { it.kind == "word" }
                assertEquals("sr dual-script word count", wc.size, wl.size)
                for (i in wc.indices) {
                    assertEquals("sr dual-script pos[$i]", wc[i].primary?.pos, wl[i].primary?.pos)
                    assertEquals("sr cyr->lat reading[$i]", wl[i].raw, wc[i].primary?.reading)
                    assertEquals("sr lat->cyr reading[$i]", wc[i].raw, wl[i].primary?.reading)
                }
                val radicu = wc.first { it.raw == "радићу" }.primary!!
                assertEquals("радити", radicu.lemma)
                assertEquals(listOf("ради", "ћу"), radicu.morphemes.map { it.form })
            }
            "sw" -> {
                val msg = engine.explain("Ninakupenda, hawakuja jana, tulionana nyumbani kizuri!")
                val byRaw =
                    msg.tokens.filter { it.kind == "word" }.associate { it.raw to it.primary!! }
                assertEquals("penda", byRaw["Ninakupenda"]?.lemma)
                assertEquals(
                    listOf("ni", "na", "ku", "pend", "a"),
                    byRaw["Ninakupenda"]?.morphemes?.map { it.form },
                )
                assertEquals("ja", byRaw["hawakuja"]?.lemma)
                assertEquals(
                    listOf("hawa", "ku", "j", "a"),
                    byRaw["hawakuja"]?.morphemes?.map { it.form },
                )
                assertEquals("nyumba", byRaw["nyumbani"]?.lemma)
                assertEquals("loc", byRaw["nyumbani"]?.features?.get("case"))
                assertEquals("zuri", byRaw["kizuri"]?.lemma)
            }
            "fi" -> {
                val msg = engine.explain("Asun Helsingissä kaupassa; tuletko talossanikin?")
                val byRaw =
                    msg.tokens.filter { it.kind == "word" }.associate { it.raw to it.primary!! }
                assertEquals("helsinki", byRaw["Helsingissä"]?.lemma?.lowercase(Locale.ROOT))
                assertEquals("kauppa", byRaw["kaupassa"]?.lemma)
                assertEquals("talo", byRaw["talossanikin"]?.lemma)
            }
            "hu" -> {
                val msg = engine.explain("Busszal megyek a barátommal a házamban.")
                val byRaw =
                    msg.tokens.filter { it.kind == "word" }.associate { it.raw to it.primary!! }
                assertEquals("busz", byRaw["Busszal"]?.lemma)
                assertEquals("barát", byRaw["barátommal"]?.lemma)
                assertEquals("ház", byRaw["házamban"]?.lemma)
            }
            "is" -> {
                val msg = engine.explain("Börnin fara, hesturinn stendur og mér finnst þetta.")
                val byRaw =
                    msg.tokens.filter { it.kind == "word" }.associate { it.raw to it.primary!! }
                assertEquals("barn", byRaw["Börnin"]?.lemma)
                assertEquals("hestur", byRaw["hesturinn"]?.lemma)
                assertEquals("mid", byRaw["finnst"]?.features?.get("voice"))
            }
            "bg" -> {
                val msg = engine.explain("Градът е красив и книгата е на масата.")
                val byRaw =
                    msg.tokens.filter { it.kind == "word" }.associate { it.raw to it.primary!! }
                assertEquals("град", byRaw["Градът"]?.lemma)
                assertEquals("def", byRaw["Градът"]?.features?.get("def"))
                assertEquals("книга", byRaw["книгата"]?.lemma)
                val evid = engine.explain("Той дошъл вчера.")
                assertTrue(evid.constructions.any { it.type == "renarrated_evidential_bg" })
            }
            "sl" -> {
                val msg = engine.explain("Midva sva dobra prijatelja, imava dva psa.")
                val byRaw =
                    msg.tokens.filter { it.kind == "word" }.associate { it.raw to it.primary!! }
                assertEquals("du", byRaw["Midva"]?.features?.get("num"))
                assertEquals("du", byRaw["sva"]?.features?.get("num"))
                assertEquals("du", byRaw["imava"]?.features?.get("num"))
            }
            "sq" -> {
                val msg = engine.explain("Libri i mikut qenka këtu.")
                val byRaw =
                    msg.tokens.filter { it.kind == "word" }.associate { it.raw to it.primary!! }
                assertEquals("libër", byRaw["Libri"]?.lemma)
                assertEquals("adm", byRaw["qenka"]?.features?.get("mood"))
            }
            "lv" -> {
                val msg = engine.explain("Man tagad jāiet uz staciju Rīgā.")
                val byRaw =
                    msg.tokens.filter { it.kind == "word" }.associate { it.raw to it.primary!! }
                assertEquals("iet", byRaw["jāiet"]?.lemma)
                assertEquals("deb", byRaw["jāiet"]?.features?.get("mood"))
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
        assumeTrue("Skipping live SQLite Wave 5 stress test without dist packs", packsDir != null)
        requireNotNull(packsDir)

        val cases =
            listOf(
                Triple(
                    "sk",
                    "krásny-".repeat(1_500) + "neviem",
                    "🏔️🇸🇰 Čau @jana https://vipi.app/sk Včera som sa mu to pokúsil vysvetliť!",
                ),
                Triple(
                    "hr",
                    "prijatelju-".repeat(950) + "mlijeko",
                    "🌊🇭🇷 Bok @ivan https://vipi.app/hr Radit ću sutra ujutro u Zagrebu!",
                ),
                Triple(
                    "sr",
                    "љубав-džep ".repeat(950) + "радићу",
                    "🎵🇷🇸 Ћао @marko https://vipi.app/sr Хоћу да идем кући и radiću sutra!",
                ),
                Triple(
                    "bg",
                    "градът-".repeat(1_500) + "книгата",
                    "🌹🇧🇬 Здрасти @elena https://vipi.app/bg Градът е красив и ще дойда утре!",
                ),
                Triple(
                    "sl",
                    "midva-".repeat(1_700) + "imava",
                    "⛰️🇸🇮 Živjo @luka https://vipi.app/sl Midva sva dobra prijatelja!",
                ),
                Triple(
                    "is",
                    "hesturinn-".repeat(1_050) + "börnin",
                    "🌋🇮🇸 Hæ @bjorn https://vipi.app/is Mér finnst þetta flott og börnin fara!",
                ),
                Triple(
                    "sq",
                    "shtëpinë-".repeat(1_150) + "qenka",
                    "🦅🇦🇱 Çkemi @arben https://vipi.app/sq Libri i mikut qenka këtu!",
                ),
                Triple(
                    "fi",
                    "talossanikin ".repeat(800) + "Helsingissä",
                    "❄️🇫🇮 Moi @mikko https://vipi.app/fi Asun Helsingissä; tuletko talossanikin?",
                ),
                Triple(
                    "hu",
                    "barátommal ".repeat(950) + "házamban",
                    "🎻🇭🇺 Szia @zsolt https://vipi.app/hu Busszal megyek a házamban!",
                ),
                Triple(
                    "et",
                    "raudteejaamas ".repeat(750) + "sõbraga",
                    "🌲🇪🇪 Tere @kati https://vipi.app/et Elan Tallinnas ja ta olevat kohal!",
                ),
                Triple(
                    "lt",
                    "nesijaudink ".repeat(860) + "džiaugiuosi",
                    "🏰🇱🇹 Labas @jonas https://vipi.app/lt Labai džiaugiuosi ir nesijaudink!",
                ),
                Triple(
                    "lv",
                    "neuztraucies ".repeat(800) + "jāiet",
                    "🌊🇱🇻 Čau @anna https://vipi.app/lv Man tagad jāiet uz staciju Rīgā!",
                ),
                Triple(
                    "sw",
                    "ninakupenda ".repeat(860) + "tulionana",
                    "🌍🇰🇪 Mambo @amina https://vipi.app/sw Ninakupenda sana, tulionana sokoni!",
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
                val spec = wave5Specs.first { it.lang == lang }
                val (dbFile, tmp) = materializeDbFile(packsDir, spec.sqliteFile)
                try {
                    openWave5Analyzer(lang, PythonSqliteBackend(dbFile)).use { engine ->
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
    fun legacyV6SqliteWithoutUsageNotesIdWordFreqOrIsColloquialNeverCrashesAcrossAll13() {
        val legacyDb = File.createTempFile("vipi-wave5-legacy-v6-", ".sqlite")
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
                        INSERT INTO lexicon VALUES ('káva','kava','','noun','f','káva','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kava','kava','','noun','f','kava','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('кафа','kafa','','noun','f','кафа','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('кафе','кафе','kafe','noun','n','кафе','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kaffi','kaffi','','noun','n','kaffi','coffee','coffee','From Danish kaffe.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kafe','kafe','','noun','f','kafe','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kahvi','kahvi','','noun','','kahvi','coffee','coffee','From Swedish kaffe.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kávé','kávé','','noun','','kávé','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kohv','kohv','','noun','','kohv','coffee','coffee','From German Kaffee.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kava','kava','','noun','f','kava','coffee','coffee','From Polish kawa.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kafija','kafija','','noun','f','kafija','coffee','coffee','From German Kaffee.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kahawa','kahawa','','noun','9/10','kahawa','coffee','coffee','From Arabic qahwa.','','','{}',50);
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
                    "sk" to "káva",
                    "hr" to "kava",
                    "sr" to "кафа",
                    "bg" to "кафе",
                    "sl" to "kava",
                    "is" to "kaffi",
                    "sq" to "kafe",
                    "fi" to "kahvi",
                    "hu" to "kávé",
                    "et" to "kohv",
                    "lt" to "kava",
                    "lv" to "kafija",
                    "sw" to "kahawa",
                )
            for ((lang, word) in probes) {
                openWave5Analyzer(lang, PythonSqliteBackend(legacyDb)).use { engine ->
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
