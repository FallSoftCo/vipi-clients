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
 * Live-SQLite verification suite for Grammar Wave 4 (`nl, pl, uk, sv, el, cs, ro, ca, da, nb`):
 * - Bundled `data/grammar/grammar-catalog-v1.json` SHA-256 & byte-count parity against real dist
 *   `.sqlite` and `.sqlite.gz` packs (including real GZIP decompression verification)
 * - 100% of all 65 canonical Wave 4 golden vectors (`7×5 Wave 4A + 6×5 Wave 4B`)
 * - 650-row (`65 languages × 10 core concepts`) cross-language bridge verification per pack
 * - `10,000`-character adversarial stress tests & emoji/URL/@handle UTF-16 offset verification
 * - Legacy v6 `usage_notes`/`is_colloquial`/`word_freq`-less SQLite schema backward-compatibility
 * - Turkish (`tr-TR`) default-locale case-folding invariance across all 10 analyzers
 */
class Wave4GrammarLiveSqliteTest {
    private data class Wave4Spec(
        val lang: String,
        val vectorFile: String,
        val sqliteFile: String,
        val expectedVectors: Int,
    )

    private val wave4Specs =
        listOf(
            Wave4Spec("nl", "dutch-grammar-vectors-v1.json", "dutch-grammar-v1.sqlite", 7),
            Wave4Spec("pl", "polish-grammar-vectors-v1.json", "polish-grammar-v1.sqlite", 7),
            Wave4Spec("uk", "ukrainian-grammar-vectors-v1.json", "ukrainian-grammar-v1.sqlite", 7),
            Wave4Spec("sv", "swedish-grammar-vectors-v1.json", "swedish-grammar-v1.sqlite", 7),
            Wave4Spec("el", "greek-grammar-vectors-v1.json", "greek-grammar-v1.sqlite", 7),
            Wave4Spec("cs", "czech-grammar-vectors-v1.json", "czech-grammar-v1.sqlite", 6),
            Wave4Spec("ro", "romanian-grammar-vectors-v1.json", "romanian-grammar-v1.sqlite", 6),
            Wave4Spec("ca", "catalan-grammar-vectors-v1.json", "catalan-grammar-v1.sqlite", 6),
            Wave4Spec("da", "danish-grammar-vectors-v1.json", "danish-grammar-v1.sqlite", 6),
            Wave4Spec("nb", "norwegian-grammar-vectors-v1.json", "norwegian-grammar-v1.sqlite", 6),
        )

    private fun locateRepoRoot(): File =
        listOf(File("../.."), File(".."), File(".")).firstOrNull {
            File(it, "qa/protocol/grammar/dutch-grammar-vectors-v1.json").isFile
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

    private fun openWave4Analyzer(lang: String, backend: GrammarSqlBackend): GrammarPackEngine {
        val support = GrammarDbSupport(lang, backend)
        return when (lang) {
            "nl" -> NlGrammarAnalyzer(support)
            "pl" -> PlGrammarAnalyzer(support)
            "uk" -> UkGrammarAnalyzer(support)
            "sv" -> SvGrammarAnalyzer(support)
            "el" -> ElGrammarAnalyzer(support)
            "cs" -> CsGrammarAnalyzer(support)
            "ro" -> RoGrammarAnalyzer(support)
            "ca" -> CaGrammarAnalyzer(support)
            "da" -> DaGrammarAnalyzer(support)
            "nb" -> NbGrammarAnalyzer(support)
            else -> error("Unexpected Wave 4 language: $lang")
        }
    }

    private fun materializeDbFile(packsDir: File, sqliteFile: String): Pair<File, File?> {
        val raw = File(packsDir, sqliteFile)
        if (raw.isFile) return raw to null
        val gz = File(packsDir, "$sqliteFile.gz")
        assertTrue(
            "Missing compiled Wave 4 pack (.sqlite or .sqlite.gz): ${raw.absolutePath}",
            gz.isFile,
        )
        val tmp = File.createTempFile("vipi-w4-", ".sqlite")
        GZIPInputStream(gz.inputStream().buffered()).use { ins ->
            tmp.outputStream().buffered().use { out -> ins.copyTo(out) }
        }
        return tmp to tmp
    }

    @Test
    fun all65CanonicalWave4VectorsPassAgainstLiveCompiledSqlitePacks() {
        val repoRoot = locateRepoRoot()
        val catalogFile = File(repoRoot, "data/grammar/grammar-catalog-v1.json")
        assertTrue("Missing bundled grammar catalog", catalogFile.isFile)
        val catalog = GrammarCatalog.parse(catalogFile.readText(Charsets.UTF_8))
        assertEquals(65, catalog.packs.size)
        assertEquals(catalog.specFor("nb"), catalog.specFor("no"))

        var manifestVectorTotal = 0
        for (spec in wave4Specs) {
            val vf = File(repoRoot, "qa/protocol/grammar/${spec.vectorFile}")
            assertTrue("Missing golden vector file ${spec.vectorFile}", vf.isFile)
            val arr = JSONObject(vf.readText(Charsets.UTF_8)).getJSONArray("vectors")
            assertEquals("Vector count for ${spec.lang}", spec.expectedVectors, arr.length())
            manifestVectorTotal += arr.length()
        }
        assertEquals("Expected 65 total Wave 4 golden vectors", 65, manifestVectorTotal)

        val packsDir = resolvePacksDir()
        assumeTrue(
            "Skipping live SQLite Wave 4 vector execution in external CI without compiled dist packs",
            packsDir != null,
        )
        requireNotNull(packsDir)

        var verifiedVectors = 0
        for (spec in wave4Specs) {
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

                openWave4Analyzer(spec.lang, PythonSqliteBackend(dbFile)).use { engine ->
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
                }
            } finally {
                tempToDelete?.delete()
            }
        }
        assertEquals("Expected 100% of all 65 Wave 4 vectors verified", 65, verifiedVectors)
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
        }
    }

    @Test
    fun adversarial10kInputsAndEmojiUrlHandleUtf16OffsetsAndTurkishLocaleHoldAcrossAllTenLanguages() {
        val packsDir = resolvePacksDir()
        assumeTrue("Skipping live SQLite Wave 4 stress test without dist packs", packsDir != null)
        requireNotNull(packsDir)

        val cases =
            listOf(
                Triple(
                    "nl",
                    "z'n ".repeat(2_600) + "opbellen",
                    "🚲🌷 Hoi @bram https://vipi.app/nl Ik bel je op 't terrasje op!",
                ),
                Triple(
                    "pl",
                    "gdybym-".repeat(1_500) + "zrobił",
                    "🥟🇵🇱 Cześć @kasia https://vipi.app/pl Chciałbym kawę bez mleka!",
                ),
                Triple(
                    "uk",
                    "м'я\u0301со-".repeat(1_500) + "чекатиму",
                    "🌻🇺🇦 Привіт @olena https://vipi.app/uk Друже, чекатиму завтра!",
                ),
                Triple(
                    "sv",
                    "tågstationen ".repeat(850) + "boken",
                    "☕🇸🇪 Hej @erik https://vipi.app/sv Den nya boken har inte kommit!",
                ),
                Triple(
                    "el",
                    "όνομά ".repeat(1_700) + "στον",
                    "🏛️🇬🇷 Γεια @nikos https://vipi.app/el Θέλω να πάω στο γραφείο;",
                ),
                Triple(
                    "cs",
                    "nejnej".repeat(1_700) + "lepší",
                    "🏰🇨🇿 Ahoj @petr https://vipi.app/cs Koupil jsem si ho v Praze!",
                ),
                Triple(
                    "ro",
                    "s-mi-".repeat(2_100) + "am-o",
                    "🏔️🇷🇴 Salut @ion https://vipi.app/ro Mi-a spus că am văzut-o pe Maria!",
                ),
                Triple(
                    "ca",
                    "l'd'm't's'n'".repeat(900) + "dona-m'ho",
                    "🌊✨ Hola @marc https://vipi.app/ca Ahir vaig comprar-ho al mercat!",
                ),
                Triple(
                    "da",
                    "togstationen ".repeat(850) + "huset",
                    "🚲🇩🇰 Hej @sofie https://vipi.app/da I morgen tager I toget!",
                ),
                Triple(
                    "nb",
                    "arbeidsdagen ".repeat(850) + "huset",
                    "⛷️🇳🇴 Hei @ingrid https://vipi.app/nb Det store huset er kjempebra!",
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
                val spec = wave4Specs.first { it.lang == lang }
                val (dbFile, tmp) = materializeDbFile(packsDir, spec.sqliteFile)
                try {
                    openWave4Analyzer(lang, PythonSqliteBackend(dbFile)).use { engine ->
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
    fun legacyV6SqliteWithoutUsageNotesWordFreqOrIsColloquialNeverCrashesAcrossWave4() {
        val legacyDb = File.createTempFile("vipi-wave4-legacy-v6-", ".sqlite")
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
                        INSERT INTO lexicon VALUES ('koffie','koffie','','noun','de','koffie','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kawa','kawa','','noun','f','kawa','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('кава','кава','kava','noun','f','кава','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kaffe','kaffe','','noun','n','kaffe','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('καφές','καφες','kafés','noun','m','καφές','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('káva','kava','','noun','f','káva','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('cafea','cafea','','noun','f','cafea','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('cafè','cafe','','noun','m','cafè','coffee','coffee','From Turkish kahve.','','','{}',50);
                        INSERT INTO lexicon VALUES ('kaffe','kaffe','','noun','en','kaffe','coffee','coffee','From Turkish kahve.','','','{}',50);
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
                    "nl" to "koffie",
                    "pl" to "kawa",
                    "uk" to "кава",
                    "sv" to "kaffe",
                    "el" to "καφές",
                    "cs" to "káva",
                    "ro" to "cafea",
                    "ca" to "cafè",
                    "da" to "kaffe",
                    "nb" to "kaffe",
                )
            for ((lang, word) in probes) {
                openWave4Analyzer(lang, PythonSqliteBackend(legacyDb)).use { engine ->
                    val res = engine.explain(word)
                    val tok = res.tokens.single()
                    assertTrue("$lang legacy token should resolve", tok.resolved)
                    assertTrue(
                        "$lang legacy etymology fallback should populate extraNote",
                        tok.primary?.extraNote?.isNotEmpty() == true,
                    )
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
