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
 * Live-SQLite verification suite for the FINAL Grammar Wave 7 (`th, bn, ta, te, mr, gu, kn, ml, ka,
 * ug, eo, ht, mt` — expanding offline grammar from 52 to all 65/65 Vipi languages!):
 * - Bundled `data/grammar/grammar-catalog-v1.json` 65-pack SHA-256 & byte-count parity against real
 *   compiled `.sqlite` and `.sqlite.gz` packs (including real GZIP decompression verification)
 * - 100% of all 73 canonical golden vectors (`6×8 Thai/Indic + 5×5 ka/ug/eo/ht/mt`)
 * - Deep morphological invariants across all 13 languages: Thai unspaced TCC-aware Viterbi
 *   segmentation/RTGS/classifiers/aspect/polite particles, Bengali enclitic classifiers/case
 *   stacking/honorifics, Tamil vallinam doubling sandhi/Dravidian cases/tense-PNG, Telugu vowel
 *   harmony/cases/inclusivity, Marathi 3-gender agreement/samanyarup/split-ergative `ने`, Gujarati
 *   ergative `-એ`/attached postpositions, Kannada 7 cases/tense-PNG, Malayalam chillu
 *   letters/zero-PNG verbs, Georgian 7-case split-ergative/preverbs, Uyghur RTL Perso-Arabic vowel
 *   raising/6 cases, Esperanto `-j/-n` & correlatives/affixes, Haitian Creole TMA chains/postposed
 *   determiners/predicate cleft, and Maltese sun-letter assimilation/`ma … -x` circumfix negation
 * - 650-row (`65 languages × 10 core concepts`) cross-language bridge verification per pack
 * - `10,000`-character adversarial stress tests & emoji/URL/@handle UTF-16 offset verification
 * - Legacy v6 `usage_notes`/`is_colloquial`/`reading_norm`/`word_freq`-less SQLite compatibility
 * - Turkish (`tr-TR`) default-locale case-folding invariance across all 13 analyzers
 */
class Wave7GrammarLiveSqliteTest {
    private data class Wave7Spec(
        val lang: String,
        val vectorFile: String,
        val sqliteFile: String,
        val expectedVectors: Int,
        val isRtl: Boolean = false,
    )

    private val wave7Specs =
        listOf(
            Wave7Spec("th", "thai-grammar-vectors-v1.json", "thai-grammar-v1.sqlite", 6),
            Wave7Spec("bn", "bengali-grammar-vectors-v1.json", "bengali-grammar-v1.sqlite", 6),
            Wave7Spec("ta", "tamil-grammar-vectors-v1.json", "tamil-grammar-v1.sqlite", 6),
            Wave7Spec("te", "telugu-grammar-vectors-v1.json", "telugu-grammar-v1.sqlite", 6),
            Wave7Spec("mr", "marathi-grammar-vectors-v1.json", "marathi-grammar-v1.sqlite", 6),
            Wave7Spec("gu", "gujarati-grammar-vectors-v1.json", "gujarati-grammar-v1.sqlite", 6),
            Wave7Spec("kn", "kannada-grammar-vectors-v1.json", "kannada-grammar-v1.sqlite", 6),
            Wave7Spec("ml", "malayalam-grammar-vectors-v1.json", "malayalam-grammar-v1.sqlite", 6),
            Wave7Spec("ka", "ka-grammar-vectors-v1.json", "georgian-grammar-v1.sqlite", 5),
            Wave7Spec(
                "ug",
                "ug-grammar-vectors-v1.json",
                "uyghur-grammar-v1.sqlite",
                5,
                isRtl = true,
            ),
            Wave7Spec("eo", "eo-grammar-vectors-v1.json", "esperanto-grammar-v1.sqlite", 5),
            Wave7Spec("ht", "ht-grammar-vectors-v1.json", "haitian-creole-grammar-v1.sqlite", 5),
            Wave7Spec("mt", "mt-grammar-vectors-v1.json", "maltese-grammar-v1.sqlite", 5),
        )

    private fun locateRepoRoot(): File =
        listOf(File("../.."), File(".."), File(".")).firstOrNull {
            File(it, "qa/protocol/grammar/thai-grammar-vectors-v1.json").isFile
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

    private fun openWave7Analyzer(lang: String, backend: GrammarSqlBackend): GrammarPackEngine {
        val support = GrammarDbSupport(lang, backend)
        return when (lang) {
            "th" -> ThGrammarAnalyzer(support)
            "bn" -> BnGrammarAnalyzer(support)
            "ta" -> TaGrammarAnalyzer(support)
            "te" -> TeGrammarAnalyzer(support)
            "mr" -> MrGrammarAnalyzer(support)
            "gu" -> GuGrammarAnalyzer(support)
            "kn" -> KnGrammarAnalyzer(support)
            "ml" -> MlGrammarAnalyzer(support)
            "ka" -> KaGrammarAnalyzer(support)
            "ug" -> UgGrammarAnalyzer(support)
            "eo" -> EoGrammarAnalyzer(support)
            "ht" -> HtGrammarAnalyzer(support)
            "mt" -> MtGrammarAnalyzer(support)
            else -> error("Unexpected Wave 7 language: $lang")
        }
    }

    private fun materializeDbFile(packsDir: File, sqliteFile: String): Pair<File, File?> {
        val raw = File(packsDir, sqliteFile)
        if (raw.isFile) return raw to null
        val gz = File(packsDir, "$sqliteFile.gz")
        assertTrue(
            "Missing compiled Wave 7 pack (.sqlite or .sqlite.gz): ${raw.absolutePath}",
            gz.isFile,
        )
        val tmp = File.createTempFile("vipi-w7-", ".sqlite")
        GZIPInputStream(gz.inputStream().buffered()).use { ins ->
            tmp.outputStream().buffered().use { out -> ins.copyTo(out) }
        }
        return tmp to tmp
    }

    @Test
    fun all73CanonicalWave7VectorsPassAgainstLiveCompiledSqlitePacks() {
        val repoRoot = locateRepoRoot()
        val catalogFile = File(repoRoot, "data/grammar/grammar-catalog-v1.json")
        assertTrue("Missing bundled grammar catalog", catalogFile.isFile)
        val catalog = GrammarCatalog.parse(catalogFile.readText(Charsets.UTF_8))
        assertEquals(65, catalog.packs.size)
        assertEquals(477_068_653L, catalog.totalGzipBytes)
        assertEquals(1_617_375_232L, catalog.totalRawBytes)
        assertTrue(catalog.packs.values.all { it.zeroGplLgplNc })

        var manifestVectorTotal = 0
        for (spec in wave7Specs) {
            val vf = File(repoRoot, "qa/protocol/grammar/${spec.vectorFile}")
            assertTrue("Missing golden vector file ${spec.vectorFile}", vf.isFile)
            val arr = JSONObject(vf.readText(Charsets.UTF_8)).getJSONArray("vectors")
            assertEquals("Vector count for ${spec.lang}", spec.expectedVectors, arr.length())
            manifestVectorTotal += arr.length()
        }
        assertEquals("Expected 73 total Wave 7 golden vectors", 73, manifestVectorTotal)

        val packsDir = resolvePacksDir()
        assumeTrue(
            "Skipping live SQLite Wave 7 vector execution in external CI without compiled dist packs",
            packsDir != null,
        )
        requireNotNull(packsDir)

        var verifiedVectors = 0
        for (spec in wave7Specs) {
            val catSpec = catalog.specFor(spec.lang)
            assertNotNull("Missing catalog entry for ${spec.lang}", catSpec)
            requireNotNull(catSpec)
            assertEquals("${spec.lang} catalog isRtl", spec.isRtl, catSpec.isRtl)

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

                openWave7Analyzer(spec.lang, PythonSqliteBackend(dbFile)).use { engine ->
                    assertEquals("${spec.lang} isRtl", spec.isRtl, engine.isRtl)
                    assertTrue("${spec.lang} concepts non-empty", engine.concepts.isNotEmpty())
                    val crossTotal = engine.crossLang.values.sumOf { it.size }
                    assertEquals("${spec.lang} 65x10 crossLang matrix", 650, crossTotal)
                    val negLangs =
                        engine.crossLang["core:negation"].orEmpty().map { it.lang }.distinct().size
                    assertEquals("${spec.lang} core:negation distinct langs", 65, negLangs)

                    val vf = File(repoRoot, "qa/protocol/grammar/${spec.vectorFile}")
                    val vectors = JSONObject(vf.readText(Charsets.UTF_8)).getJSONArray("vectors")
                    for (i in 0 until vectors.length()) {
                        verifySingleVector(spec.lang, spec.isRtl, engine, vectors.getJSONObject(i))
                        verifiedVectors++
                    }
                    verifyLanguageSpecificInvariants(spec.lang, engine)
                }
            } finally {
                tempToDelete?.delete()
            }
        }
        assertEquals("Expected 100% of all 73 Wave 7 vectors verified", 73, verifiedVectors)
    }

    private fun entriesByRaw(msg: UniversalMessage): Map<String, UniversalEntry> =
        msg.tokens
            .filter { it.kind == "word" && it.primary != null }
            .associate { it.raw to it.primary!! }

    private fun verifyLanguageSpecificInvariants(lang: String, engine: GrammarPackEngine) {
        when (lang) {
            "th" -> {
                val msg = engine.explain("ฉันกำลังอ่านหนังสือสองเล่มที่บ้านแล้วค่ะ")
                val byRaw = entriesByRaw(msg)
                assertEquals("กำลัง", byRaw["กำลัง"]?.lemma)
                assertEquals("เล่ม", byRaw["เล่ม"]?.lemma)
                assertEquals("nangsue", byRaw["หนังสือ"]?.reading)
                assertTrue(msg.constructions.any { it.type == "aspect_marker" })
                assertTrue(msg.constructions.any { it.type == "classifier_phrase" })
                assertTrue(msg.constructions.any { it.type == "politeness_particle" })
            }
            "bn" -> {
                val msg =
                    engine.explain("বইটা টেবিলের উপরে আছে এবং আমি ছেলেটাকে নতুন বইগুলো দিলাম।")
                val byRaw = entriesByRaw(msg)
                assertEquals("বই", byRaw["বইটা"]?.lemma)
                assertEquals("টেবিল", byRaw["টেবিলের"]?.lemma)
                assertEquals("ছেলে", byRaw["ছেলেটাকে"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "classifier_enclitic" })
                assertTrue(msg.constructions.any { it.type == "genitive_postposition" })
            }
            "ta" -> {
                val msg =
                    engine.explain(
                        "இந்தப் பையன் அந்தப் புத்தகத்தைப் படித்தான் மற்றும் வீட்டுக்குப் போனான்."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("இந்த", byRaw["இந்தப்"]?.lemma)
                assertEquals("புத்தகம்", byRaw["புத்தகத்தைப்"]?.lemma)
                assertEquals("படி", byRaw["படித்தான்"]?.lemma)
                assertEquals("வீடு", byRaw["வீட்டுக்குப்"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "vallinam_sandhi_doubling" })
                assertTrue(msg.constructions.any { it.type == "agglutinative_case_chain" })
            }
            "te" -> {
                val msg =
                    engine.explain(
                        "ఆ మనుషులు ఇంటికి వెళ్తున్నారు మరియు నేను పుస్తకాన్ని చదువుతున్నాను."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("మనిషి", byRaw["మనుషులు"]?.lemma)
                assertEquals("ఇల్లు", byRaw["ఇంటికి"]?.lemma)
                assertEquals("పుస్తకం", byRaw["పుస్తకాన్ని"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "telugu_vowel_harmony" })
                assertTrue(msg.constructions.any { it.type == "agglutinative_case_postp" })
            }
            "mr" -> {
                val msg = engine.explain("मुलाने काल एक नवीन पुस्तक वाचले आणि तू सगळे काम केलेस!")
                val byRaw = entriesByRaw(msg)
                assertEquals("मुलगा", byRaw["मुलाने"]?.lemma)
                assertEquals("वाचणे", byRaw["वाचले"]?.lemma)
                assertEquals("करणे", byRaw["केलेस"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "split_ergative_ne" })
                assertTrue(msg.constructions.any { it.type == "split_ergative_2sg_s" })
            }
            "gu" -> {
                val msg =
                    engine.explain("મેં આજે સવારે ગરમ ચા પીધી અને છોકરીએ બધું કામ સમયસર કર્યું.")
                val byRaw = entriesByRaw(msg)
                assertEquals("હું", byRaw["મેં"]?.lemma)
                assertEquals("છોકરી", byRaw["છોકરીએ"]?.lemma)
                assertEquals("કરવું", byRaw["કર્યું"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "ergative_e_agreement" })
                assertTrue(msg.constructions.any { it.type == "attached_case_postposition" })
            }
            "kn" -> {
                val msg =
                    engine.explain("ನಾನು ಹೊಸ ಪುಸ್ತಕವನ್ನು ಓದಿದೆ; ನನ್ನ ಸ್ನೇಹಿತ ಈಗ ಮನೆಯಲ್ಲಿ ಇದ್ದಾನೆ.")
                val byRaw = entriesByRaw(msg)
                assertEquals("ಪುಸ್ತಕ", byRaw["ಪುಸ್ತಕವನ್ನು"]?.lemma)
                assertEquals("ಮನೆ", byRaw["ಮನೆಯಲ್ಲಿ"]?.lemma)
                assertEquals("ಓದು", byRaw["ಓದಿದೆ"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "vibhakti_case_chain" })
                assertTrue(msg.constructions.any { it.type == "tense_png_verb_chain" })
            }
            "ml" -> {
                val msg =
                    engine.explain(
                        "ഞാൻ ഇന്ന് പോകുന്നു, നീ നാളെ പോകും, അവൻ ഇന്നലെ വന്നു, അവളും വരും!"
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("പോകുക", byRaw["പോകുന്നു"]?.lemma)
                assertEquals("വരിക", byRaw["വന്നു"]?.lemma)
                assertEquals("അവൾ", byRaw["അവളും"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "chillu_consonant" })
                assertTrue(msg.constructions.any { it.type == "zero_png_verb_agreement" })
            }
            "ka" -> {
                val msg =
                    engine.explain(
                        "მეგობარმა წერილი დაწერა და გიორგიმ წიგნი წაიკითხა, მე კი დღეს ვმუშაობ."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("მეგობარი", byRaw["მეგობარმა"]?.lemma)
                assertEquals("გიორგი", byRaw["გიორგიმ"]?.lemma)
                assertEquals("megobarma", byRaw["მეგობარმა"]?.reading)
                assertTrue(msg.constructions.any { it.type == "split_ergative_agent_ka" })
            }
            "ug" -> {
                val msg =
                    engine.explain(
                        "بالىلار مەكتەپتە كىتابلىرىنى ئوقۇدى؛ دوستۇمنىڭ ئۆيى شەھەرنىڭ مەركىزىدە."
                    )
                val byRaw = entriesByRaw(msg)
                assertTrue(msg.isRtl)
                assertEquals("بالا", byRaw["بالىلار"]?.lemma)
                assertEquals("مەكتەپ", byRaw["مەكتەپتە"]?.lemma)
                assertEquals("كىتاب", byRaw["كىتابلىرىنى"]?.lemma)
                assertEquals("balilar", byRaw["بالىلار"]?.reading)
                assertTrue(msg.constructions.any { it.type == "vowel_raising_ug" })
            }
            "eo" -> {
                val msg =
                    engine.explain(
                        "Miaj bonaj amikoj legas belajn novajn librojn kaj li malfermis la pordon ĉi tie."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("amiko", byRaw["amikoj"]?.lemma)
                assertEquals("libro", byRaw["librojn"]?.lemma)
                assertEquals("malfermi", byRaw["malfermis"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "accusative_n_eo" })
                assertTrue(msg.constructions.any { it.type == "derivational_affix_eo" })
                assertTrue(msg.constructions.any { it.type == "proximity_cxi_eo" })
            }
            "ht" -> {
                val msg =
                    engine.explain(
                        "Se kouri m ap kouri jodi a; liv la sou tab la epi timoun yo nan lekòl la."
                    )
                val byRaw = entriesByRaw(msg)
                assertEquals("mwen", byRaw["m"]?.lemma)
                assertEquals("la", byRaw["a"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "predicate_cleft_ht" })
                assertTrue(msg.constructions.any { it.type == "tma_chain_ht" })
                assertTrue(msg.constructions.any { it.type == "postposed_determiner_ht" })
            }
            "mt" -> {
                val msg =
                    engine.explain("Ix-xemx tiddi fuq id-dar; ma nafx fejn hu u għaddew jumejn.")
                val byRaw = entriesByRaw(msg)
                assertEquals("il-", byRaw["Ix-"]?.lemma)
                assertEquals("il-", byRaw["id-"]?.lemma)
                assertEquals("naf", byRaw["nafx"]?.lemma)
                assertEquals("jum", byRaw["jumejn"]?.lemma)
                assertTrue(msg.constructions.any { it.type == "sun_letter_assimilation_mt" })
                assertTrue(msg.constructions.any { it.type == "circumfix_negation_ma_x_mt" })
                assertTrue(msg.constructions.any { it.type == "dual_number_mt" })
            }
        }
    }

    private fun verifySingleVector(
        lang: String,
        expectedRtl: Boolean,
        engine: GrammarPackEngine,
        vec: JSONObject,
    ) {
        val name = vec.getString("name")
        val input = vec.getString("input")
        val msg = engine.explain(input)

        assertEquals("$lang/$name isRtl", expectedRtl, msg.isRtl)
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
        assumeTrue("Skipping live SQLite Wave 7 stress test without dist packs", packsDir != null)
        requireNotNull(packsDir)

        val cases =
            listOf(
                Triple(
                    "th",
                    "สวัสดีครับขอบคุณมาก ".repeat(520) + "หนังสือ",
                    "🐘🇹🇭 สวัสดี @somchai https://vipi.app/th ฉันกำลังอ่านหนังสืออยู่ที่บ้านครับ!",
                ),
                Triple(
                    "bn",
                    "বইগুলো টেবিলের ".repeat(700) + "ছেলেটাকে",
                    "🐯🇧🇩 নমস্কার @rahul https://vipi.app/bn বইটা টেবিলের উপরে আছে!",
                ),
                Triple(
                    "ta",
                    "புத்தகத்தைப் வீட்டுக்குப் ".repeat(420) + "படித்தான்",
                    "🪷🇮🇳 வணக்கம் @kumar https://vipi.app/ta இந்தப் பையன் புத்தகத்தைப் படித்தான்!",
                ),
                Triple(
                    "te",
                    "పుస్తకాన్ని చదువుతున్నాను ".repeat(410) + "ఇంటికి",
                    "🌺🇮🇳 నమస్కారం @ravi https://vipi.app/te నేను పుస్తకాన్ని చదువుతున్నాను!",
                ),
                Triple(
                    "mr",
                    "मुलाने कामासाठी ".repeat(650) + "पुस्तक",
                    "🏔️🇮🇳 नमस्कार @amit https://vipi.app/mr मुलाने नवीन पुस्तक वाचले!",
                ),
                Triple(
                    "gu",
                    "અમદાવાદમાં ટ્રેનથી ".repeat(560) + "છોકરીએ",
                    "🦁🇮🇳 નમસ્તે @raj https://vipi.app/gu અમે ટ્રેનથી અમદાવાદમાં આવ્યા!",
                ),
                Triple(
                    "kn",
                    "ಪುಸ್ತಕವನ್ನು ಮನೆಯಲ್ಲಿ ".repeat(480) + "ಓದಿದೆ",
                    "🌿🇮🇳 ನಮಸ್ಕಾರ @kiran https://vipi.app/kn ನಾನು ಹೊಸ ಪುಸ್ತಕವನ್ನು ಓದಿದೆ!",
                ),
                Triple(
                    "ml",
                    "പോകുന്നു അവളും ".repeat(700) + "നാളെ",
                    "🥥🇮🇳 നമസ്കാരം @arun https://vipi.app/ml ഞാൻ ഇന്ന് പോകുന്നു!",
                ),
                Triple(
                    "ka",
                    "მეგობარმა წაიკითხა ".repeat(540) + "წიგნი",
                    "🍇🇬🇪 გამარჯობა @giorgi https://vipi.app/ka მეგობარმა წერილი დაწერა!",
                ),
                Triple(
                    "ug",
                    "كىتابلىرىنى مەكتەپتە ".repeat(500) + "بالىلار",
                    "🌙 ياخشىمۇسىز @alim https://vipi.app/ug بالىلار مەكتەپتە كىتاب ئوقۇدى!",
                ),
                Triple(
                    "eo",
                    "malfermis librojn ".repeat(580) + "amikoj",
                    "⭐ Saluton @klara https://vipi.app/eo Miaj bonaj amikoj legas librojn ĉi tie!",
                ),
                Triple(
                    "ht",
                    "timoun yo lekòl la ".repeat(540) + "kouri",
                    "🌴🇭🇹 Bonjou @jean https://vipi.app/ht Liv la sou tab la epi timoun yo nan lekòl la!",
                ),
                Triple(
                    "mt",
                    "ix-xemx m'għandix ".repeat(580) + "jumejn",
                    "☀️🇲🇹 Bongu @mark https://vipi.app/mt Ix-xemx tiddi fuq id-dar u ma nafx fejn hu!",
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
                val spec = wave7Specs.first { it.lang == lang }
                val (dbFile, tmp) = materializeDbFile(packsDir, spec.sqliteFile)
                try {
                    openWave7Analyzer(lang, PythonSqliteBackend(dbFile)).use { engine ->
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
        val legacyDb = File.createTempFile("vipi-wave7-legacy-v6-", ".sqlite")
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
                        INSERT INTO lexicon VALUES ('กาแฟ','กาแฟ','kafae','noun','','กาแฟ','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('কফি','কফি','kaphi','noun','','কফি','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('காபி','காபி','kāpi','noun','','காபி','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('కాఫీ','కాఫీ','kāphī','noun','','కాఫీ','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('कॉफी','कॉफी','kŏphī','noun','','कॉफी','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('કોફી','કોફી','kophī','noun','','કોફી','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('ಕಾಫಿ','ಕಾಫಿ','kāphi','noun','','ಕಾಫಿ','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('കാപ്പി','കാപ്പി','kāppi','noun','','കാപ്പി','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('ყავა','ყავა','qʼava','noun','','ყავა','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('قەھۋە','قەھۋە','qehwe','noun','','قەھۋە','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('kafo','kafo','','noun','','kafo','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('kafe','kafe','','noun','','kafe','coffee','coffee','','','','{}',50);
                        INSERT INTO lexicon VALUES ('kafè','kafe','','noun','','kafè','coffee','coffee','','','','{}',50);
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
                    "th" to "กาแฟ",
                    "bn" to "কফি",
                    "ta" to "காபி",
                    "te" to "కాఫీ",
                    "mr" to "कॉफी",
                    "gu" to "કોફી",
                    "kn" to "ಕಾಫಿ",
                    "ml" to "കാപ്പി",
                    "ka" to "ყავა",
                    "ug" to "قەھۋە",
                    "eo" to "kafo",
                    "ht" to "kafe",
                    "mt" to "kafè",
                )
            for ((lang, word) in probes) {
                openWave7Analyzer(lang, PythonSqliteBackend(legacyDb)).use { engine ->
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
