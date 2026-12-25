package co.fallsoft.vipi.immersion

import android.database.sqlite.SQLiteDatabase
import java.io.File

internal data class ArPhraseRule(
    val phraseId: String,
    val tokens: List<String>,
    val arabicDiac: String,
    val literalGloss: String,
    val meaning: String,
    val register: String,
    val explanation: String,
)

internal data class ArDialectRule(
    val dialect: String,
    val arabic: String,
    val msaEquiv: String,
    val note: String,
)

/**
 * Read-only SQLite data repository and bounded LRU caches for [ArabicGrammarEngine].
 *
 * Ownership: Opens a single `OPEN_READONLY` [SQLiteDatabase] handle shared with
 * [ArabicEgyFallback], preloads static compatibility/card/concept/phrase tables, and bounds all hot
 * prefix/stem/suffix/Wiktionary/frequency lookups via [GrammarBoundedCache].
 */
internal class ArabicGrammarDbRepository(dbFile: File) : AutoCloseable {
    private val db: SQLiteDatabase =
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
    private val egy = ArabicEgyFallback(db)

    private val compatAb = HashSet<Long>(8_192)
    private val compatBc = HashSet<Long>(16_384)
    private val compatAc = HashSet<Long>(4_096)
    private val catIds = HashMap<String, Long>(2_048)

    val cards = HashMap<String, GrammarCard>(512)
    val concepts = HashMap<String, ConceptNode>(128)
    val crossLang = HashMap<String, List<CrossLangRow>>(16)
    val patterns = HashMap<String, ArPatternRow>(64)
    val governorEffects = HashMap<String, String>(64)
    val phrases = mutableListOf<ArPhraseRule>()
    val dialectMarkers = HashMap<String, ArDialectRule>(128)

    private val prefCache =
        GrammarBoundedCache<String, List<ArPrefRow>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)
    private val suffCache =
        GrammarBoundedCache<String, List<ArSuffRow>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)
    private val stemCache =
        GrammarBoundedCache<String, List<ArStemRow>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)
    private val wiktSkelCache =
        GrammarBoundedCache<String, List<ArWiktRow>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)
    private val wiktNormCache =
        GrammarBoundedCache<String, List<ArWiktRow>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)
    private val freqCache = GrammarBoundedCache<String, Int>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)
    private val rootSibCache =
        GrammarBoundedCache<Pair<String, String>, List<RootSibling>>(
            GrammarCatalog.DEFAULT_CACHE_CAPACITY
        )

    init {
        loadTables()
    }

    override fun close() {
        prefCache.clear()
        suffCache.clear()
        stemCache.clear()
        wiktSkelCache.clear()
        wiktNormCache.clear()
        freqCache.clear()
        rootSibCache.clear()
        db.close()
    }

    fun analyzeEgy(wordNorm: String): UniversalEntry? = egy.analyze(wordNorm)

    fun isCompatible(pCat: String, sCat: String, xCat: String): Boolean =
        catKey(pCat, sCat) in compatAb &&
            catKey(sCat, xCat) in compatBc &&
            catKey(pCat, xCat) in compatAc

    private fun catKey(a: String, b: String): Long {
        val idA = catIds.getOrPut(a) { catIds.size.toLong() + 1L }
        val idB = catIds.getOrPut(b) { catIds.size.toLong() + 1L }
        return (idA shl 32) or (idB and 0xffffffffL)
    }

    private fun hasTable(name: String): Boolean =
        db.rawQuery(
                "SELECT count(*) FROM sqlite_master WHERE type='table' AND name=?",
                arrayOf(name),
            )
            .use { c -> c.moveToFirst() && c.getInt(0) > 0 }

    private fun loadTables() {
        db.rawQuery("SELECT p_cat, s_cat FROM compat_ab", null).use { c ->
            while (c.moveToNext()) compatAb.add(catKey(c.getString(0), c.getString(1)))
        }
        db.rawQuery("SELECT s_cat, x_cat FROM compat_bc", null).use { c ->
            while (c.moveToNext()) compatBc.add(catKey(c.getString(0), c.getString(1)))
        }
        db.rawQuery("SELECT p_cat, x_cat FROM compat_ac", null).use { c ->
            while (c.moveToNext()) compatAc.add(catKey(c.getString(0), c.getString(1)))
        }
        db.rawQuery(
                "SELECT card_id, category, code, arabic, title, explanation, example, source FROM grammar_cards",
                null,
            )
            .use { c ->
                while (c.moveToNext()) {
                    val cid = c.getString(0)
                    val cat = c.getString(1)
                    val code = c.getString(2)
                    val ar = c.getString(3)
                    if (cat == "governor_effect") governorEffects[code] = ar
                    else {
                        cards[cid] =
                            GrammarCard(
                                cid,
                                cat,
                                code,
                                ar,
                                c.getString(4),
                                c.getString(5),
                                c.getString(6),
                                c.getString(7),
                            )
                    }
                }
            }
        loadPhrasesAndConcepts()
    }

    private fun loadPhrasesAndConcepts() {
        db.rawQuery(
                "SELECT phrase_id, pattern_norm, arabic_diac, literal_gloss, meaning, register, explanation FROM chat_phrases",
                null,
            )
            .use { c ->
                while (c.moveToNext()) {
                    phrases +=
                        ArPhraseRule(
                            c.getString(0),
                            c.getString(1).split(" "),
                            c.getString(2),
                            c.getString(3),
                            c.getString(4),
                            c.getString(5),
                            c.getString(6),
                        )
                }
            }
        phrases.sortByDescending { it.tokens.size }
        db.rawQuery(
                "SELECT marker_norm, dialect, arabic, msa_equiv, note FROM dialect_markers",
                null,
            )
            .use { c ->
                while (c.moveToNext()) {
                    dialectMarkers[c.getString(0)] =
                        ArDialectRule(
                            c.getString(1),
                            c.getString(2),
                            c.getString(3),
                            c.getString(4),
                        )
                }
            }
        val edgesByFrom = HashMap<String, MutableList<ConceptEdge>>()
        db.rawQuery("SELECT from_id, rel, to_id FROM concept_edges", null).use { c ->
            while (c.moveToNext()) {
                edgesByFrom
                    .getOrPut(c.getString(0)) { mutableListOf() }
                    .add(ConceptEdge(c.getString(1), c.getString(2)))
            }
        }
        db.rawQuery(
                "SELECT concept_id, lang, title, local_term, level, plain_def, example, extra_note FROM concepts",
                null,
            )
            .use { c ->
                while (c.moveToNext()) {
                    val cid = c.getString(0)
                    concepts[cid] =
                        ConceptNode(
                            cid,
                            c.getString(1),
                            c.getString(2),
                            c.getString(3),
                            c.getInt(4),
                            c.getString(5),
                            c.getString(6),
                            c.getString(7),
                            edgesByFrom[cid].orEmpty(),
                        )
                }
            }
        loadOptionalCrossLangAndPatterns()
    }

    private fun loadOptionalCrossLangAndPatterns() {
        if (hasTable("concept_cross_lang")) {
            val clMap = HashMap<String, MutableList<CrossLangRow>>()
            db.rawQuery("SELECT concept_id, lang, form, gloss, note FROM concept_cross_lang", null)
                .use { c ->
                    while (c.moveToNext()) {
                        clMap
                            .getOrPut(c.getString(0)) { mutableListOf() }
                            .add(
                                CrossLangRow(
                                    c.getString(1),
                                    c.getString(2),
                                    c.getString(3),
                                    c.getString(4),
                                )
                            )
                    }
                }
            crossLang.putAll(clMap)
        }
        if (hasTable("morph_patterns")) {
            db.rawQuery(
                    "SELECT pattern_key, template, category, concept_id, title, explanation FROM morph_patterns",
                    null,
                )
                .use { c ->
                    while (c.moveToNext()) {
                        val k = c.getString(0)
                        patterns[k] =
                            ArPatternRow(
                                k,
                                c.getString(1),
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                                c.getString(5),
                            )
                    }
                }
        }
    }

    fun getPrefs(surf: String): List<ArPrefRow> =
        prefCache.getOrPut(surf) {
            val out = mutableListOf<ArPrefRow>()
            db.rawQuery(
                    "SELECT cat, diac, gloss, prc3, prc2, prc1, prc0 FROM morph_prefixes WHERE surf = ?",
                    arrayOf(surf),
                )
                .use { c ->
                    while (c.moveToNext()) {
                        out +=
                            ArPrefRow(
                                c.getString(0),
                                c.getString(1),
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                                c.getString(5),
                                c.getString(6),
                            )
                    }
                }
            out
        }

    fun getSuffs(surf: String): List<ArSuffRow> =
        suffCache.getOrPut(surf) {
            val out = mutableListOf<ArSuffRow>()
            db.rawQuery(
                    "SELECT cat, diac, gloss, enc0, cas, stt, mod, gen, num, bw FROM morph_suffixes WHERE surf = ?",
                    arrayOf(surf),
                )
                .use { c ->
                    while (c.moveToNext()) {
                        out +=
                            ArSuffRow(
                                c.getString(0),
                                c.getString(1),
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                                c.getString(5),
                                c.getString(6),
                                c.getString(7),
                                c.getString(8),
                                c.getString(9),
                            )
                    }
                }
            out
        }

    fun getStems(surf: String): List<ArStemRow> =
        stemCache.getOrPut(surf) {
            val out = mutableListOf<ArStemRow>()
            db.rawQuery(
                    """SELECT cat, diac, lex, lex_norm, pos, ud, gloss, root, pattern,
                              pattern_abstract, asp, vox, mod, per, gen, num, stt, cas,
                              rat, pos_lex_logprob
                       FROM morph_stems WHERE surf = ?""",
                    arrayOf(surf),
                )
                .use { c ->
                    while (c.moveToNext()) {
                        out +=
                            ArStemRow(
                                c.getString(0),
                                c.getString(1),
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                                c.getString(5),
                                c.getString(6),
                                c.getString(7),
                                c.getString(8),
                                c.getString(9),
                                c.getString(10),
                                c.getString(11),
                                c.getString(12),
                                c.getString(13),
                                c.getString(14),
                                c.getString(15),
                                c.getString(16),
                                c.getString(17),
                                c.getString(18),
                                c.getDouble(19),
                            )
                    }
                }
            out
        }

    fun getWiktBySkel(key: String): List<ArWiktRow> =
        wiktSkelCache.getOrPut(key) {
            queryWiktRows(
                "SELECT pos, root, verb_form, verb_info, deriv_type, glosses, usage_notes, etymology, example_text, plurals, register, is_colloquial FROM wiktionary_entries WHERE word_skel = ?",
                key,
            )
        }

    fun getWiktByNorm(key: String): List<ArWiktRow> =
        wiktNormCache.getOrPut(key) {
            queryWiktRows(
                "SELECT pos, root, verb_form, verb_info, deriv_type, glosses, usage_notes, etymology, example_text, plurals, register, is_colloquial FROM wiktionary_entries WHERE word_norm = ?",
                key,
            )
        }

    private fun queryWiktRows(sql: String, key: String): List<ArWiktRow> {
        val out = mutableListOf<ArWiktRow>()
        db.rawQuery(sql, arrayOf(key)).use { c ->
            while (c.moveToNext()) {
                out +=
                    ArWiktRow(
                        c.getString(0),
                        c.getString(1),
                        c.getString(2),
                        c.getString(3),
                        c.getString(4),
                        c.getString(5),
                        c.getString(6),
                        c.getString(7),
                        c.getString(8),
                        c.getString(9),
                        c.getString(10),
                        c.getInt(11) != 0,
                    )
            }
        }
        return out
    }

    fun getFreq(wordNorm: String): Int =
        freqCache.getOrPut(wordNorm) {
            db.rawQuery("SELECT freq FROM word_freq WHERE word_norm = ?", arrayOf(wordNorm)).use { c
                ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }

    fun getRootSiblings(root: String, excludeLemmaNorm: String): List<RootSibling> {
        if (root.isEmpty() || !root.contains('.')) return emptyList()
        return rootSibCache.getOrPut(root to excludeLemmaNorm) {
            val out = mutableListOf<RootSibling>()
            db.rawQuery(
                    """SELECT lex, pos, gloss, MAX(pos_lex_logprob) AS lp
                       FROM morph_stems
                       WHERE root = ? AND pos_lex_logprob > -14 AND pos != 'noun_prop' AND lex_norm != ?
                       GROUP BY lex_norm
                       ORDER BY lp DESC
                       LIMIT 5""",
                    arrayOf(root, excludeLemmaNorm),
                )
                .use { c ->
                    while (c.moveToNext()) {
                        out +=
                            RootSibling(
                                c.getString(0),
                                c.getString(1),
                                c.getString(2).substringBefore(';').trim().take(24),
                            )
                    }
                }
            out
        }
    }

    fun lookupWiktionary(pos: String, lemmaNorm: String, lemmaSkel: String): ArWiktRow? {
        val baseDesired = ArabicGrammarConstants.POS_WIKT_MAP[pos] ?: setOf(pos)
        val desired = if (lemmaNorm == "مع") baseDesired + "prep" else baseDesired
        var rows = getWiktBySkel(lemmaSkel).filter { it.pos in desired }
        if (rows.isEmpty()) {
            val normRows = getWiktByNorm(lemmaNorm).filter { it.pos in desired }
            rows =
                if (pos == "verb" && lemmaSkel.contains(ArabicGrammarNormalizer.SHADDA)) {
                    emptyList()
                } else normRows
        }
        return rows.minByOrNull { r ->
            (if (r.isColloquial) 100 else 0) +
                (if (r.usageNotes.isEmpty()) 20 else 0) +
                (if (pos == "verb" && r.verbForm.isNotEmpty()) 0 else 5) +
                (if (r.derivType.isEmpty()) 2 else 0)
        }
    }

    fun getVerbParadigm(cand: AnalyzedCandidate): Map<String, String> {
        val r = cand.raw
        if (r.pos != "verb" || r.lemmaNorm.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        out["past"] = r.lemmaDiac
        Regex("""non-past\s+(\S+)""").find(r.wikt.verbInfo)?.let {
            out["present"] = it.groupValues[1]
        }
        Regex("""verbal noun\s+(\S+)""").find(r.wikt.verbInfo)?.let {
            out["maṣdar"] = it.groupValues[1]
        }
        db.rawQuery(
                "SELECT asp, vox, diac FROM morph_stems WHERE lex_norm = ? AND pos = 'verb' AND per IN ('3','2') AND num = 's' AND pos_lex_logprob > -16 LIMIT 24",
                arrayOf(r.lemmaNorm),
            )
            .use { c ->
                while (c.moveToNext()) {
                    val asp = c.getString(0)
                    val vox = c.getString(1)
                    val d = c.getString(2).replace("#", "").replace("\u0640", "")
                    if (asp == "p" && vox == "p" && "passive" !in out) out["passive"] = d
                    else if (asp == "c" && vox == "a" && "imperative" !in out) out["imperative"] = d
                }
            }
        return out
    }
}
