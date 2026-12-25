package co.fallsoft.vipi.immersion

import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Production ALMOR-style Arabic (MSA + EGY fallback) offline grammar & concept-graph engine.
 *
 * Ownership: Opens exactly ONE read-only [SQLiteDatabase] handle shared with [ArabicEgyFallback],
 * uses bounded LRU caches ([GrammarBoundedCache]) across all hot lookups, and keeps every SQL
 * statement static with explicit branches (zero dynamic column interpolation).
 */
internal class ArabicGrammarEngine(dbFile: File) : GrammarPackEngine {
    override val lang = "ar"
    override val isRtl = true
    override val attribution =
        "Camel Morph MSA & EGY (CC BY 4.0) · Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"

    private val db: SQLiteDatabase =
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
    private val egy = ArabicEgyFallback(db)

    private val compatAb = HashSet<Long>(8_192)
    private val compatBc = HashSet<Long>(16_384)
    private val compatAc = HashSet<Long>(4_096)
    private val catIds = HashMap<String, Long>(2_048)

    val cards = HashMap<String, GrammarCard>(512)
    override val concepts = HashMap<String, ConceptNode>(128)
    override val crossLang = HashMap<String, List<CrossLangRow>>(16)
    private val patterns = HashMap<String, ArPatternRow>(64)
    private val governorEffects = HashMap<String, String>(64)
    private val phrases = mutableListOf<PhraseRule>()
    private val dialectMarkers = HashMap<String, DialectRule>(128)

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

    private data class PhraseRule(
        val phraseId: String,
        val tokens: List<String>,
        val arabicDiac: String,
        val literalGloss: String,
        val meaning: String,
        val register: String,
        val explanation: String,
    )

    private data class DialectRule(
        val dialect: String,
        val arabic: String,
        val msaEquiv: String,
        val note: String,
    )

    private data class SplitSlice(val prefSurf: String, val stemSurf: String, val suffSurf: String)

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
                        PhraseRule(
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
                        DialectRule(c.getString(1), c.getString(2), c.getString(3), c.getString(4))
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

    private fun getPrefs(surf: String): List<ArPrefRow> =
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

    private fun getSuffs(surf: String): List<ArSuffRow> =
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

    private fun getStems(surf: String): List<ArStemRow> =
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

    private fun getWiktBySkel(key: String): List<ArWiktRow> =
        wiktSkelCache.getOrPut(key) {
            queryWiktRows(
                "SELECT pos, root, verb_form, verb_info, deriv_type, glosses, usage_notes, etymology, example_text, plurals, register, is_colloquial FROM wiktionary_entries WHERE word_skel = ?",
                key,
            )
        }

    private fun getWiktByNorm(key: String): List<ArWiktRow> =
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

    private fun getFreq(wordNorm: String): Int =
        freqCache.getOrPut(wordNorm) {
            db.rawQuery("SELECT freq FROM word_freq WHERE word_norm = ?", arrayOf(wordNorm)).use { c
                ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }

    private fun getRootSiblings(root: String, excludeLemmaNorm: String): List<RootSibling> {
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

    override fun inspectLemma(lemma: String): UniversalToken? {
        val t = explainWord(lemma)
        val p = t.primary ?: return null
        return UniversalToken(
            "word",
            t.raw,
            0,
            t.raw.length,
            true,
            t.chatNotes,
            convertCandidate(t, p, emptyList()),
        )
    }

    override fun explain(text: String): UniversalMessage {
        val res = explainMessage(text, maxAlternatives = 3)
        val tokens =
            res.tokens.map { tok ->
                val prim = tok.primary
                when {
                    tok.kind != "arabic" ->
                        UniversalToken(tok.kind, tok.raw, tok.startUtf16, tok.endUtf16)
                    tok.resolved && prim != null ->
                        UniversalToken(
                            "word",
                            tok.raw,
                            tok.startUtf16,
                            tok.endUtf16,
                            true,
                            tok.chatNotes,
                            convertCandidate(
                                tok,
                                prim,
                                tok.alternatives.map { convertCandidate(tok, it, emptyList()) },
                            ),
                        )
                    else -> resolveUnmatchedArabicToken(tok, res.dialectFlags)
                }
            }
        return UniversalMessage(
            lang = "ar",
            isRtl = true,
            input = text,
            registerStatus = res.msaStatus,
            registerFlags =
                res.dialectFlags.map {
                    UniversalRegisterFlag(it.surface, it.dialect, it.arabic, it.msaEquiv, it.note)
                },
            phrases =
                res.phrases.map {
                    UniversalPhrase(it.phraseId, it.arabicDiac, it.meaning, it.explanation)
                },
            constructions =
                res.constructions.map {
                    ClauseBracket(
                        it.type,
                        it.shortLabel,
                        it.label,
                        it.surface,
                        it.explanation,
                        it.firstTokenIndex,
                        it.secondTokenIndex,
                    )
                },
            conceptOccurrences = GrammarDbSupport.buildOcc(tokens),
            tokens = tokens,
        )
    }

    private fun resolveUnmatchedArabicToken(
        tok: ExplainedToken,
        dialectFlags: List<DialectFlag>,
    ): UniversalToken {
        egy.analyze(ArabicGrammarNormalizer.normAr(tok.raw))?.let {
            return UniversalToken(
                "word",
                tok.raw,
                tok.startUtf16,
                tok.endUtf16,
                true,
                tok.chatNotes + "Parsed via Camel Morph EGY.",
                it,
            )
        }
        val df = dialectFlags.firstOrNull { it.surface == tok.raw && it.arabic != "ما ... ش" }
        if (df != null) {
            val dGloss =
                Regex("""“([^”]+)”""")
                    .find(df.note)
                    ?.groupValues
                    ?.get(1)
                    ?.substringBefore("/")
                    ?.trim() ?: df.msaEquiv
            val dCard =
                UniversalCard(
                    "dialect:${tok.raw}",
                    "governor",
                    df.dialect,
                    df.arabic,
                    "${df.dialect} colloquial → MSA ${df.msaEquiv}",
                    df.note,
                    "",
                )
            val dEntry =
                UniversalEntry(
                    tok.raw,
                    df.arabic,
                    dGloss.take(20),
                    listOf(df.note),
                    df.msaEquiv,
                    "dialect",
                    df.dialect,
                    listOf(MorphemePiece(tok.raw, dGloss.take(20), "dialect")),
                    mapOf("dialect" to df.dialect),
                    emptyMap(),
                    emptyList(),
                    df.note,
                    listOf(dCard),
                    listOf("core:register"),
                    dialectTag = df.dialect,
                )
            return UniversalToken(
                "word",
                tok.raw,
                tok.startUtf16,
                tok.endUtf16,
                true,
                tok.chatNotes + "Colloquial (${df.dialect}) — MSA: ${df.msaEquiv}",
                dEntry,
            )
        }
        return UniversalToken("word", tok.raw, tok.startUtf16, tok.endUtf16, false, tok.chatNotes)
    }

    internal fun explainWord(word: String): ExplainedToken =
        explainMessage(word, maxAlternatives = 3).tokens.firstOrNull { it.kind == "arabic" }
            ?: ExplainedToken(kind = "arabic", raw = word, startUtf16 = 0, endUtf16 = word.length)

    internal fun explainMessage(text: String, maxAlternatives: Int = 3): ExplainedMessage {
        val spans = ArabicGrammarNormalizer.tokenize(text)
        val arTokens = spans.filter { it.kind == "arabic" }
        val phraseMatches = matchPhrases(arTokens)
        val dialectFlags = detectDialectFlags(arTokens)
        val allCands = arTokens.mapIndexed { idx, tok ->
            val nextAl = idx + 1 < arTokens.size && arTokens[idx + 1].norm.startsWith("ال")
            analyzeWord(
                ArWordQuery(
                    tok.norm,
                    tok.cleanUnfolded,
                    tok.userDiacSkeleton,
                    tok.trailingTanween,
                    nextAl,
                ),
                24,
            )
        }
        val chosen = rerankWithContext(allCands, arTokens)
        val constructions = detectConstructions(chosen, arTokens, spans)
        val tokens = mutableListOf<ExplainedToken>()
        val conceptOcc = HashMap<String, MutableList<Int>>()
        var arIdx = 0
        for (sp in spans) {
            if (sp.kind == "space") continue
            if (sp.kind != "arabic") {
                tokens += ExplainedToken(sp.kind, sp.raw, sp.startUtf16, sp.endUtf16)
                continue
            }
            val cands = chosen[arIdx++]
            if (cands.isEmpty()) {
                tokens +=
                    ExplainedToken(
                        "arabic",
                        sp.raw,
                        sp.startUtf16,
                        sp.endUtf16,
                        resolved = false,
                        chatNotes = sp.chatNotes,
                    )
                continue
            }
            val prim = serializeCandidate(cands[0], sp.norm)
            val alts = cands.drop(1).take(maxAlternatives).map { serializeCandidate(it, sp.norm) }
            val ambig = alts.isNotEmpty() && (cands[0].score - cands[1].score < 1.2)
            val tokPos = tokens.size
            for (cid in prim.conceptIds) conceptOcc.getOrPut(cid) { mutableListOf() }.add(tokPos)
            tokens +=
                ExplainedToken(
                    "arabic",
                    sp.raw,
                    sp.startUtf16,
                    sp.endUtf16,
                    resolved = true,
                    ambiguous = ambig,
                    chatNotes = sp.chatNotes,
                    primary = prim,
                    alternatives = alts,
                )
        }
        val strongDialect = dialectFlags.any {
            it.dialect != "PAN" || it.arabic !in setOf("يعني", "حبيبي")
        }
        val status =
            when {
                strongDialect -> "colloquial_markers_detected"
                arTokens.any { it.hasDiacritics } -> "msa_vocalized"
                else -> "msa_unvocalized"
            }
        return ExplainedMessage(
            text,
            status,
            dialectFlags,
            phraseMatches,
            constructions,
            conceptOcc,
            tokens,
        )
    }

    private fun detectDialectFlags(arTokens: List<TokenSpan>): List<DialectFlag> {
        val out = mutableListOf<DialectFlag>()
        for (i in arTokens.indices) {
            val tok = arTokens[i]
            dialectMarkers[tok.norm]?.let { dm ->
                out +=
                    DialectFlag(
                        tok.raw,
                        tok.startUtf16,
                        tok.endUtf16,
                        dm.dialect,
                        dm.arabic,
                        dm.msaEquiv,
                        dm.note,
                    )
            }
            if (
                i > 0 &&
                    arTokens[i - 1].norm == "ما" &&
                    tok.norm.endsWith("ش") &&
                    tok.norm.length >= 4
            ) {
                out +=
                    DialectFlag(
                        "${arTokens[i - 1].raw} ${tok.raw}",
                        arTokens[i - 1].startUtf16,
                        tok.endUtf16,
                        "EGY/LEV/MAG",
                        "ما ... ش",
                        "لَمْ / لَا",
                        "Colloquial circumfix negation wrapping a verb (MSA uses لَمْ + jussive or لَا).",
                    )
            }
        }
        return out
    }

    private fun matchPhrases(arTokens: List<TokenSpan>): List<PhraseMatch> {
        val out = mutableListOf<PhraseMatch>()
        val used = HashSet<Int>()
        val norms = arTokens.map { it.norm }
        var i = 0
        while (i < norms.size) {
            var hit = false
            for (phr in phrases) {
                val n = phr.tokens.size
                if (
                    i + n <= norms.size &&
                        norms.subList(i, i + n) == phr.tokens &&
                        (i until i + n).none { it in used }
                ) {
                    for (k in i until i + n) used.add(k)
                    out +=
                        PhraseMatch(
                            phr.phraseId,
                            i,
                            i + n,
                            arTokens[i].startUtf16,
                            arTokens[i + n - 1].endUtf16,
                            arTokens.subList(i, i + n).joinToString(" ") { it.raw },
                            phr.arabicDiac,
                            phr.literalGloss,
                            phr.meaning,
                            phr.register,
                            phr.explanation,
                        )
                    i += n
                    hit = true
                    break
                }
            }
            if (!hit) i++
        }
        return out
    }

    private fun analyzeWord(query: ArWordQuery, maxCandidates: Int): List<MorphCandidate> {
        val wordNorm = query.wordNorm
        if (wordNorm.isEmpty()) return emptyList()
        val n = wordNorm.length
        val prefMap = LinkedHashMap<Int, List<ArPrefRow>>()
        for (plen in 0..minOf(5, n - 1)) {
            val rows = getPrefs(wordNorm.substring(0, plen))
            if (rows.isNotEmpty()) prefMap[plen] = rows
        }
        val suffMap = LinkedHashMap<Int, List<ArSuffRow>>()
        for (slen in 0..minOf(7, n - 1)) {
            val ss = if (slen == 0) "" else wordNorm.substring(n - slen)
            val rows = getSuffs(ss)
            if (rows.isNotEmpty()) suffMap[slen] = rows
        }
        val candidates = mutableListOf<MorphCandidate>()
        val seenKeys = HashSet<String>()
        for ((plen, pRows) in prefMap) {
            for ((slen, xRows) in suffMap) {
                if (plen + slen >= n) continue
                val slice =
                    SplitSlice(
                        wordNorm.substring(0, plen),
                        wordNorm.substring(plen, n - slen),
                        if (slen == 0) "" else wordNorm.substring(n - slen),
                    )
                val sRows = getStems(slice.stemSurf)
                if (sRows.isEmpty()) continue
                collectWordCandidates(query, slice, pRows, sRows, xRows, seenKeys, candidates)
            }
        }
        if (candidates.isEmpty()) return wiktionaryFallbackCandidates(wordNorm, query.wordUnfolded)
        return collapseCandidates(candidates, maxCandidates)
    }

    private fun collectWordCandidates(
        query: ArWordQuery,
        slice: SplitSlice,
        pRows: List<ArPrefRow>,
        sRows: List<ArStemRow>,
        xRows: List<ArSuffRow>,
        seenKeys: MutableSet<String>,
        out: MutableList<MorphCandidate>,
    ) {
        for (p in pRows) {
            for (s in sRows) {
                if (catKey(p.cat, s.cat) !in compatAb) continue
                for (x in xRows) {
                    if (catKey(s.cat, x.cat) !in compatBc || catKey(p.cat, x.cat) !in compatAc) {
                        continue
                    }
                    buildMorphCandidate(query, slice, p, s, x, seenKeys)?.let(out::add)
                }
            }
        }
    }

    private fun buildMorphCandidate(
        query: ArWordQuery,
        slice: SplitSlice,
        p: ArPrefRow,
        s: ArStemRow,
        x: ArSuffRow,
        seenKeys: MutableSet<String>,
    ): MorphCandidate? {
        val cas = if (x.cas !in setOf("na", "u", "")) x.cas else s.cas
        val sttRaw = if (x.stt !in setOf("na", "u", "")) x.stt else s.stt
        val stt = if (p.prc0 == "Al_det" && sttRaw in setOf("i", "na", "u", "")) "d" else sttRaw
        val mod =
            if (s.pos == "verb" && s.asp == "i") {
                if (x.mod !in setOf("na", "u", "")) x.mod else s.mod
            } else "na"
        val genRaw = if (x.gen !in setOf("na", "")) x.gen else s.gen
        val numRaw = if (x.num !in setOf("na", "")) x.num else s.num
        val (per, gen, num) = resolveVerbPgn(s.pos, s.asp, p.gloss, x.bw, s.per, genRaw, numRaw)
        val wordDiacRaw = "${p.diac}${s.diac}${x.diac}".replace("#", "").replace("\u0640", "")
        val isMaPrep =
            s.lexNorm == "مع" &&
                s.pos == "noun" &&
                (wordDiacRaw == "مَعٌ" || (wordDiacRaw == "مَع" && cas == "u"))
        val wordDiac = if (isMaPrep) "مَعَ" else wordDiacRaw
        val casEff = if (isMaPrep) "a" else cas
        val dk =
            "$wordDiac|${s.lexNorm}|${s.pos}|${p.prc3}|${p.prc2}|${p.prc1}|${p.prc0}|${x.enc0}|${s.asp}|${s.vox}|$mod|$casEff"
        if (!seenKeys.add(dk)) return null
        val lSkel = ArabicGrammarNormalizer.skelAr(s.lex)
        val wikt = lookupWiktionary(s.pos, s.lexNorm, lSkel)
        val root = s.root.ifEmpty { wikt?.root?.replace('-', '.').orEmpty() }
        val vf =
            if (s.pos == "verb" && !wikt?.verbForm.isNullOrEmpty()) wikt.verbForm
            else inferVerbForm(s.patAbs, lSkel, s.pos)
        val wInfo =
            wikt?.let {
                WiktionaryInfo(
                    it.glosses,
                    it.usageNotes,
                    it.verbInfo,
                    it.derivType,
                    it.etymology,
                    it.exampleText,
                    it.plurals,
                    it.register,
                    it.isColloquial,
                )
            } ?: WiktionaryInfo()
        val (oPen, oNotes) = ArabicGrammarScoring.orthoPenalty(query.wordUnfolded, wordDiac)
        val dPen =
            ArabicGrammarScoring.diacMismatchPenalty(
                query.userVoc,
                wordDiac,
                query.nextStartsWithAl,
            )
        val score =
            ArabicGrammarScoring.scoreCandidate(
                ArScoreInput(query, s, p, x, wordDiac, casEff, stt, wInfo, getFreq(s.lexNorm)),
                oPen,
                dPen,
            )
        return MorphCandidate(
            "camel_morph",
            slice.prefSurf,
            slice.stemSurf,
            slice.suffSurf,
            p.diac.replace("#", ""),
            s.diac.replace("#", ""),
            x.diac.replace("#", ""),
            wordDiac,
            s.lex,
            s.lexNorm,
            lSkel,
            s.pos,
            s.ud,
            s.gloss,
            p.gloss,
            x.gloss,
            root,
            s.pattern,
            s.patAbs,
            vf,
            p.prc3,
            p.prc2,
            p.prc1,
            p.prc0,
            x.enc0,
            s.asp,
            s.vox,
            mod,
            per,
            gen,
            num,
            stt,
            casEff,
            s.rat,
            x.bw,
            s.lp,
            score,
            "",
            wInfo,
            oNotes,
        )
    }

    private fun wiktionaryFallbackCandidates(
        wordNorm: String,
        wordUnfolded: String,
    ): List<MorphCandidate> =
        getWiktByNorm(wordNorm).take(4).map { w ->
            MorphCandidate(
                "wiktionary_fallback",
                "",
                wordNorm,
                "",
                "",
                wordUnfolded,
                "",
                wordUnfolded,
                wordUnfolded,
                wordNorm,
                ArabicGrammarNormalizer.skelAr(wordUnfolded),
                w.pos,
                "",
                w.glosses,
                "",
                "",
                w.root.replace('-', '.'),
                "",
                "",
                if (w.pos == "verb") w.verbForm else "",
                "0",
                "0",
                "0",
                "0",
                "0",
                "na",
                "na",
                "na",
                "na",
                "na",
                "na",
                "na",
                "na",
                "na",
                "",
                -10.0,
                if (w.isColloquial) -3.0 else -2.0,
                "",
                WiktionaryInfo(
                    w.glosses,
                    w.usageNotes,
                    w.verbInfo,
                    w.derivType,
                    w.etymology,
                    w.exampleText,
                    w.plurals,
                    w.register,
                    w.isColloquial,
                ),
            )
        }

    private fun collapseCandidates(
        candidates: MutableList<MorphCandidate>,
        maxCandidates: Int,
    ): List<MorphCandidate> {
        candidates.sortWith(
            compareByDescending<MorphCandidate> { it.score }
                .thenBy { it.pos }
                .thenBy { it.lemmaNorm }
        )
        val collapsed = mutableListOf<MorphCandidate>()
        val seenDistinct = HashSet<String>()
        for (c in candidates) {
            val prc2Grp =
                if (c.prc2.startsWith("fa_")) "fa"
                else if (c.prc2.startsWith("wa_")) "wa" else c.prc2
            val k =
                "${c.lemmaSkel}|${c.pos}|${c.prc3}|$prc2Grp|${c.prc1}|${c.prc0}|${c.enc0}|${c.asp}|${c.vox}|${c.verbForm}|${if (c.pos == "verb") "${c.per}:${c.gen}:${c.num}" else ""}"
            if (!seenDistinct.add(k)) continue
            collapsed += c
            if (collapsed.size >= maxCandidates) break
        }
        return collapsed
    }

    private fun lookupWiktionary(pos: String, lemmaNorm: String, lemmaSkel: String): ArWiktRow? {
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

    private fun rerankWithContext(
        allCands: List<List<MorphCandidate>>,
        arTokens: List<TokenSpan>,
    ): List<List<MorphCandidate>> {
        val out = mutableListOf<List<MorphCandidate>>()
        for (i in allCands.indices) {
            val cands = allCands[i]
            if (cands.isEmpty()) {
                out.add(emptyList())
                continue
            }
            val prev = if (i > 0) out[i - 1].firstOrNull() else null
            val prevNorm = if (i > 0) arTokens[i - 1].norm else ""
            val prevUnf = if (i > 0) arTokens[i - 1].cleanUnfolded else ""
            val eff = resolveGovernorEffect(prev, prevNorm)
            val nextTok = arTokens.getOrNull(i + 1)
            val nextTop = allCands.getOrNull(i + 1)?.firstOrNull()
            val ranked = cands.sortedByDescending { c ->
                c.score + contextBonus(c, prev, eff, arTokens[i], nextTok, nextTop)
            }
            val top = ranked.first()
            val govMod =
                if (top.pos == "verb" && top.asp == "i") {
                    when {
                        eff == "jussive_next" -> "j"
                        eff == "subjunctive_next" ||
                            (prevNorm == "ان" && prevUnf != "إن" && prev?.lemmaDiac != "أَنَّ") ->
                            "s"
                        else -> ""
                    }
                } else ""
            out.add(
                if (govMod.isNotEmpty()) listOf(top.copy(governedMod = govMod)) + ranked.drop(1)
                else ranked
            )
        }
        return out
    }

    private fun resolveGovernorEffect(prev: MorphCandidate?, prevNorm: String): String {
        val base = if (prevNorm.isNotEmpty()) governorEffects[prevNorm].orEmpty() else ""
        if (prevNorm == "ان" && prev != null) {
            return when (prev.lemmaDiac) {
                "أَنْ" -> "subjunctive_next"
                "أَنَّ",
                "إِنَّ",
                "أَنّ",
                "إِنّ" -> "acc_subject"
                else -> base
            }
        }
        return base
    }

    private fun contextBonus(
        c: MorphCandidate,
        prev: MorphCandidate?,
        eff: String,
        tok: TokenSpan,
        nextTok: TokenSpan?,
        nextTop: MorphCandidate?,
    ): Double {
        var b = ArabicGrammarScoring.governorBonus(c, prev, eff)
        if (
            tok.norm == "علي" &&
                nextTok != null &&
                nextTok.norm != "ان" &&
                c.pos == "prep" &&
                c.enc0 == "0"
        ) {
            b += 1.0
        }
        if (
            tok.norm == "ان" &&
                tok.cleanUnfolded != "إن" &&
                !tok.userDiacSkeleton.contains(ArabicGrammarNormalizer.SHADDA) &&
                nextTop != null &&
                nextTop.pos == "verb" &&
                nextTop.asp == "i" &&
                c.lemmaDiac == "أَنْ"
        ) {
            b += 1.4
        }
        if (prev != null && prev.pos in ArabicGrammarConstants.NOUN_LIKE_POS && c.pos == "adj") {
            if (prev.stt == c.stt && c.stt in setOf("d", "i")) b += 0.6
            if (prev.gen == c.gen && c.gen in setOf("m", "f")) b += 0.4
        }
        return b
    }

    private fun detectConstructions(
        chosen: List<List<MorphCandidate>>,
        arTokens: List<TokenSpan>,
        spans: List<TokenSpan>,
    ): List<ConstructionNote> {
        val out = mutableListOf<ConstructionNote>()
        val arPositions =
            spans
                .filter { it.kind != "space" }
                .mapIndexedNotNull { idx, sp ->
                    if (sp.kind == "arabic") idx else null
                }
        for (i in 0 until chosen.size - 1) {
            val a = chosen[i].firstOrNull() ?: continue
            val b = chosen[i + 1].firstOrNull() ?: continue
            val ta = arTokens[i]
            val eff = governorEffects[ta.norm] ?: governorEffects[a.lemmaNorm].orEmpty()
            ArabicGrammarScoring.pairConstruction(
                    a,
                    b,
                    ta,
                    arTokens[i + 1],
                    arPositions[i] to arPositions[i + 1],
                    eff,
                )
                ?.let(out::add)
        }
        return out
    }

    private fun serializeCandidate(c: MorphCandidate, tokNorm: String): AnalyzedCandidate {
        val effMod = c.governedMod.ifEmpty { if (c.pos == "verb" && c.asp == "i") c.mod else "" }
        val cardList =
            ArabicGrammarScoring.collectCandidateCards(c, tokNorm, effMod, cards, patterns)
        val (shortGloss, senses) = buildGlossAndSenses(c)
        return AnalyzedCandidate(
            c,
            shortGloss,
            senses,
            cardList,
            collectCandidateConcepts(c, cardList),
            getRootSiblings(c.root, c.lemmaNorm),
            buildCandidateFeatures(c, effMod),
        )
    }

    private fun buildGlossAndSenses(c: MorphCandidate): Pair<String, List<String>> {
        val cParts = c.gloss.split(';').map(::cleanGloss).filter { it.isNotEmpty() }
        val wPartsRaw =
            c.wikt.glosses
                .split('|')
                .map { it.trim().trimEnd('.') }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
        val wParts = wPartsRaw.sortedBy { if (isDerivGloss(it)) 1 else 0 }
        val senses =
            when {
                wParts.isNotEmpty() -> wParts.take(3)
                cParts.isNotEmpty() -> listOf(cParts.take(3).joinToString("; "))
                else -> emptyList()
            }
        val concreteW = wParts.filterNot(::isDerivGloss)
        val wTerms = concreteW.flatMap { ws ->
            ws.replace(Regex("""\([^)]*\)"""), "")
                .lowercase()
                .split(',', ';', '/')
                .map { it.trim().removePrefix("to ").trim() }
                .filter { it.isNotEmpty() }
        }
        val wWords = wTerms.flatMap { it.split(' ') }.filter { it.isNotEmpty() }.toSet()
        val shared = cParts.filter { cp ->
            val cl = cp.lowercase()
            cp.length <= 15 && !cp.contains('(') && (cl in wTerms || cl in wWords)
        }
        val wiktShort =
            concreteW
                .firstOrNull()
                ?.substringBefore(',')
                ?.substringBefore(';')
                ?.trim()
                ?.removePrefix("to ")
                ?.trim()
                ?.takeIf { it.length in 1..15 && !it.contains('(') }
        val shortGlossRaw =
            shared.minWithOrNull(compareBy({ it.count { ch -> ch == ' ' } }, { it.length }))
                ?: wiktShort
                ?: cParts.firstOrNull()?.take(18).orEmpty()
        val shortGloss =
            if (c.lemmaNorm == "عن" && c.pos == "prep" && "about" in c.gloss.lowercase()) "about"
            else shortGlossRaw
        return shortGloss to senses
    }

    private fun collectCandidateConcepts(
        c: MorphCandidate,
        cardList: List<GrammarCard>,
    ): List<String> {
        val cIds = LinkedHashSet<String>()
        ArabicGrammarConstants.POS_TO_CONCEPT[c.pos]?.let { if (it in concepts) cIds += it }
        if (c.root.isNotEmpty() && "ar:root" in concepts) cIds += "ar:root"
        if (c.verbForm.isNotEmpty() && "ar:verb_form" in concepts) cIds += "ar:verb_form"
        if (c.prc3 != "0" || c.prc2 != "0" || c.prc1 != "0" || c.enc0 != "0") {
            cIds += "core:clitic"
        }
        for (gc in cardList) {
            ArabicGrammarConstants.CARD_TO_CONCEPT[gc.cardId]?.let {
                if (it in concepts) cIds += it
            }
            for (m in GrammarDbSupport.LINK_RE.findAll(gc.explanation)) {
                if (m.groupValues[1] in concepts) cIds += m.groupValues[1]
            }
        }
        return cIds.toList()
    }

    private fun buildCandidateFeatures(c: MorphCandidate, effMod: String): Map<String, String> =
        buildMap {
            if (c.asp !in setOf("", "na", "u")) put("asp", c.asp)
            if (c.vox !in setOf("", "na", "u")) put("vox", c.vox)
            if (effMod !in setOf("", "na", "u")) put("mod", effMod)
            if (c.per !in setOf("", "na", "u")) put("per", c.per)
            if (c.gen !in setOf("", "na", "u")) put("gen", c.gen)
            if (c.num !in setOf("", "na", "u")) put("num", c.num)
            if (c.stt !in setOf("", "na", "u")) put("stt", c.stt)
            if (c.cas !in setOf("", "na", "u")) put("cas", c.cas)
            if (c.prc3 != "0") put("prc3", c.prc3)
            if (c.prc2 != "0") put("prc2", c.prc2)
            if (c.prc1 != "0") put("prc1", c.prc1)
            if (c.prc0 != "0") put("prc0", c.prc0)
            if (c.enc0 != "0") put("enc0", c.enc0)
        }

    private fun inferVerbForm(patAbs: String, lemmaSkel: String, pos: String): String {
        if (pos != "verb") return ""
        val pa = patAbs.replace('ٱ', 'ا').replace('أ', 'ا').replace('إ', 'ا')
        if (pa.startsWith("است") || (lemmaSkel.startsWith("است") && lemmaSkel.length >= 6)) {
            return "X"
        }
        if (lemmaSkel.contains(ArabicGrammarNormalizer.SHADDA) && lemmaSkel.startsWith("ت")) {
            return "V"
        }
        if (lemmaSkel.contains(ArabicGrammarNormalizer.SHADDA)) return "II"
        return ""
    }

    private fun resolveVerbPgn(
        pos: String,
        asp: String,
        pGloss: String,
        bw: String,
        sPer: String,
        gen: String,
        num: String,
    ): Triple<String, String, String> {
        if (pos != "verb") return Triple(sPer, gen, num)
        Regex("""(?:PV|IV|CV)SUFF_SUBJ:([123])([MF]?)([SDP])""").find(bw)?.let { m ->
            val g = m.groupValues[2].lowercase().ifEmpty { gen }
            return Triple(
                m.groupValues[1],
                if (g in setOf("m", "f")) g else "u",
                m.groupValues[3].lowercase(),
            )
        }
        if (asp != "i") return Triple(sPer, gen, num)
        val pg = pGloss.lowercase()
        return when {
            "i_[sg.]" in pg || "+i_" in pg || pg == "i" -> Triple("1", "u", "s")
            "we_[pl.]" in pg || "+we_" in pg || pg == "we" -> Triple("1", "u", "p")
            "you_[fem.sg.]" in pg -> Triple("2", "f", "s")
            "you_[masc.sg.]" in pg -> Triple("2", "m", "s")
            "you_[du.]" in pg -> Triple("2", "u", "d")
            "you_[fem.pl.]" in pg -> Triple("2", "f", "p")
            "you_[masc.pl.]" in pg -> Triple("2", "m", "p")
            "you" in pg -> Triple("2", "u", "s")
            "she" in pg -> Triple("3", "f", "s")
            "they_[fem.pl.]" in pg -> Triple("3", "f", "p")
            "they_[masc.pl.]" in pg -> Triple("3", "m", "p")
            "they_[masc.du.]" in pg -> Triple("3", "m", "d")
            "they_[fem.du.]" in pg -> Triple("3", "f", "d")
            "he/it" in pg || "he_" in pg -> Triple("3", "m", "s")
            else -> Triple(sPer, gen, num)
        }
    }

    private fun getVerbParadigm(cand: AnalyzedCandidate): Map<String, String> {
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

    private fun detectSunMoon(cand: AnalyzedCandidate): String {
        val r = cand.raw
        if (r.prc0 != "Al_det") return ""
        val stemPlain =
            ArabicGrammarNormalizer.stripAll(r.stemDiac.replace("#", "").replace("\u0640", ""))
        if (stemPlain.isEmpty()) return ""
        val ch = stemPlain[0]
        return ArabicGrammarConstants.SUN_ROM[ch]?.let {
            "Sun letter $ch: ال assimilates (pronounced “a$it-$it…”)"
        } ?: "Moon letter $ch: ال pronounced clearly (“al-…”)"
    }

    private fun convertCandidate(
        tok: ExplainedToken,
        c: AnalyzedCandidate,
        alts: List<UniversalEntry>,
    ): UniversalEntry {
        val r = c.raw
        val morphs = buildList {
            val pg = cleanMorphGloss(r.prefixGloss)
            if (r.prefixDiac.isNotEmpty() && pg.isNotEmpty()) {
                add(MorphemePiece(r.prefixDiac, pg, "prefix"))
            }
            add(MorphemePiece(r.stemDiac.ifEmpty { tok.raw }, c.shortGloss, "stem"))
            val sg = cleanMorphGloss(r.suffixGloss)
            if (r.suffixDiac.isNotEmpty() && sg.isNotEmpty()) {
                add(MorphemePiece(r.suffixDiac, sg, "suffix"))
            }
        }
        val uCards =
            c.cards.map {
                UniversalCard(
                    it.cardId,
                    it.category,
                    it.code,
                    it.arabic,
                    it.title,
                    it.explanation,
                    it.example,
                )
            }
        val sm = detectSunMoon(c)
        val cids =
            (c.conceptIds +
                    if (sm.startsWith("Sun letter")) listOf("ar:sun_letters") else emptyList())
                .distinct()
        return UniversalEntry(
            surface = tok.raw,
            reading = r.wordDiac.ifEmpty { tok.raw },
            shortGloss = c.shortGloss,
            senses = c.senses,
            lemma = r.lemmaDiac,
            pos = r.pos,
            subpos = if (r.verbForm.isNotEmpty()) "Form ${r.verbForm}" else r.wikt.derivType,
            morphemes = morphs,
            features = c.features,
            paradigm = getVerbParadigm(c),
            chars = emptyList(),
            extraNote = r.orthoNotes.joinToString(" "),
            cards = uCards,
            conceptIds = cids,
            root = r.root,
            rootSiblings = c.rootSiblings,
            altReadings = alts,
            sunMoonNote = sm,
            wiktVerbInfo = r.wikt.verbInfo,
            wiktUsageNotes = r.wikt.usageNotes,
            wiktExample = r.wikt.exampleText,
            wiktEtymology = r.wikt.etymology,
            plurals = r.wikt.plurals,
            registerTag = r.wikt.register,
        )
    }

    private fun cleanMorphGloss(raw: String): String =
        raw.replace('+', ' ')
            .replace('_', ' ')
            .replace(Regex("""\[[^\]]*]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun isDerivGloss(s: String): Boolean =
        s.startsWith("verbal noun of", ignoreCase = true) ||
            s.startsWith("active participle of", ignoreCase = true) ||
            s.startsWith("passive participle of", ignoreCase = true)

    private fun cleanGloss(raw: String): String =
        raw.replace('_', ' ')
            .replace(Regex("""\[[^\]]*]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .removePrefix("to ")
            .trim()
}
