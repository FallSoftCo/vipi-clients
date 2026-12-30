package co.fallsoft.vipi.immersion

import java.text.Normalizer

internal data class V2RawPiece(
    val kind: String,
    val raw: String,
    val startUtf16: Int,
    val endUtf16: Int,
)

internal data class V2PhrasalRule(
    val partWords: List<String>,
    val isSeparable: Boolean,
    val gloss: String,
    val cardId: String,
)

internal data class V2NotesConcepts(
    val usageNotes: String = "",
    val extraNote: String = "",
    val registerTag: String = "",
    val conceptPos: String? = null,
    val extraConcepts: List<String> = emptyList(),
)

internal data class V2EntrySpec(
    val surface: String,
    val lemma: String,
    val pos: String,
    val shortGloss: String,
    val senses: List<String>,
    val cards: List<UniversalCard>,
    val reading: String = "",
    val subpos: String = "",
    val morphemes: List<MorphemePiece>? = null,
    val features: Map<String, String> = emptyMap(),
    val paradigm: Map<String, String> = emptyMap(),
    val meta: V2NotesConcepts = V2NotesConcepts(),
)

/**
 * Shared reusable `vipi-grammar-db-2` SQLite reader, UTF-16 protected-span tokenizer, phrase
 * matcher, and concept-graph entry builder eliminating per-language boilerplate across Wave 3+
 * offline grammar analyzers (`en, it, he, fa, hi, ur` and future waves).
 */
internal abstract class V2GrammarPackEngine(
    protected val support: GrammarDbSupport,
    override val isRtl: Boolean,
    override val attribution: String = DEFAULT_UNIMORPH_ATTRIBUTION,
) : GrammarPackEngine {
    override val lang: String
        get() = support.lang

    override val concepts: Map<String, ConceptNode>
        get() = support.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = support.crossLang

    protected val paradigmCache =
        GrammarBoundedCache<String, Map<String, String>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)

    private val hasIsColloquialColumn: Boolean = detectColumn("lexicon", "is_colloquial")
    private val hasUsageNotesColumn: Boolean = detectColumn("lexicon", "usage_notes")
    private val hasReadingNormColumn: Boolean = detectColumn("lexicon", "reading_norm")
    private val hasWordFreqTable: Boolean = detectTable("word_freq")
    private val inflFreqCache =
        GrammarBoundedCache<String, List<GrammarInflRow>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)

    override fun close() {
        try {
            paradigmCache.clear()
            inflFreqCache.clear()
        } finally {
            support.close()
        }
    }

    override fun inspectLemma(lemma: String): UniversalToken? =
        explain(lemma).tokens.firstOrNull { it.kind == "word" && it.resolved }

    protected fun buildEntry(spec: V2EntrySpec): UniversalEntry {
        val morphs =
            spec.morphemes ?: listOf(MorphemePiece(spec.surface, spec.shortGloss, spec.pos))
        val cids =
            support.collectConcepts(
                spec.meta.conceptPos ?: spec.pos,
                spec.cards,
                spec.meta.extraConcepts,
            )
        return UniversalEntry(
            surface = spec.surface,
            reading = spec.reading,
            shortGloss = spec.shortGloss,
            senses = spec.senses,
            lemma = spec.lemma,
            pos = spec.pos,
            subpos = spec.subpos,
            morphemes = morphs,
            features = spec.features,
            paradigm = spec.paradigm,
            chars = emptyList(),
            extraNote = spec.meta.extraNote,
            cards = spec.cards,
            conceptIds = cids,
            wiktUsageNotes = spec.meta.usageNotes,
            registerTag = spec.meta.registerTag,
        )
    }

    protected fun cardsForIds(vararg ids: String): List<UniversalCard> {
        val out = ArrayList<UniversalCard>(ids.size)
        val seen = HashSet<String>(ids.size)
        for (id in ids) {
            if (id.isNotEmpty() && seen.add(id)) {
                support.cards[id]?.let(out::add)
            }
        }
        return out
    }

    protected fun cardsForIds(ids: Iterable<String>): List<UniversalCard> {
        val out = mutableListOf<UniversalCard>()
        val seen = HashSet<String>()
        for (id in ids) {
            if (id.isNotEmpty() && seen.add(id)) {
                support.cards[id]?.let(out::add)
            }
        }
        return out
    }

    protected fun queryLexEn(norm: String): List<GrammarLexRow> {
        val collOrder = if (hasIsColloquialColumn) "is_colloquial ASC, " else ""
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 CASE WHEN short_gloss LIKE 'The name of%' OR short_gloss LIKE 'letter %' THEN 2 ELSE 0 END,
                 ${collOrder}freq_rank ASC, rowid ASC
               LIMIT 12""",
            arrayOf(norm),
            "en:$norm",
        )
    }

    protected fun queryLexIt(norm: String): List<GrammarLexRow> {
        val collOrder = if (hasIsColloquialColumn) "is_colloquial ASC, " else ""
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 CASE WHEN short_gloss LIKE 'The name of%' OR short_gloss LIKE 'letter %' THEN 2 ELSE 0 END,
                 CASE WHEN pos IN ('prep','det','pron','conj','part') AND freq_rank <= 600 THEN 0 ELSE 1 END,
                 ${collOrder}freq_rank ASC
               LIMIT 10""",
            arrayOf(norm),
            "it:$norm",
        )
    }

    protected fun queryLexRtlOrIndic(norm: String, includeDet: Boolean): List<GrammarLexRow> {
        val closedSet =
            if (includeDet) "('prep','pron','conj','part','adv','det')"
            else "('prep','pron','conj','part','adv')"
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 CASE WHEN short_gloss LIKE 'letter %' OR short_gloss LIKE '% letter%' THEN 2 ELSE 0 END,
                 CASE WHEN pos IN $closedSet AND freq_rank <= 900 THEN 0 ELSE 1 END,
                 freq_rank ASC
               LIMIT 10""",
            arrayOf(norm),
            "$lang:$norm",
        )
    }

    protected fun queryLexWave4(
        norm: String,
        closedFreqCap: Int = 700,
        useColloquialOrder: Boolean = false,
    ): List<GrammarLexRow> {
        val collOrder =
            if (useColloquialOrder && hasIsColloquialColumn) "is_colloquial ASC, " else ""
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 CASE WHEN short_gloss LIKE 'The name of%' OR short_gloss LIKE 'letter %' THEN 2 ELSE 0 END,
                 CASE WHEN pos IN ('prep','det','pron','conj','part') AND freq_rank <= $closedFreqCap THEN 0 ELSE 1 END,
                 ${collOrder}freq_rank ASC
               LIMIT 10""",
            arrayOf(norm),
            "$lang:$closedFreqCap:$useColloquialOrder:$norm",
        )
    }

    protected fun queryLexWave5(norm: String): List<GrammarLexRow> =
        support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY freq_rank ASC, rowid ASC
               LIMIT 10""",
            arrayOf(norm),
            "w5:$lang:$norm",
        )

    protected fun queryLexSea(norm: String): List<GrammarLexRow> {
        val usageOrder =
            if (hasUsageNotesColumn) "CASE WHEN usage_notes != '' THEN 0 ELSE 1 END, " else ""
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 ${usageOrder}CASE WHEN pos IN ('noun','verb','adj') THEN 0 ELSE 1 END,
                 freq_rank ASC
               LIMIT 8""",
            arrayOf(norm),
            "sea:$lang:$norm",
        )
    }

    protected fun queryLexByReadingNorm(norm: String): List<GrammarLexRow> {
        if (!hasReadingNormColumn) return emptyList()
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE reading_norm = ?
               ORDER BY freq_rank ASC
               LIMIT 5""",
            arrayOf(norm),
            "rn:$lang:$norm",
        )
    }

    protected fun queryLexWave6(norm: String, closedFreqCap: Int = 0): List<GrammarLexRow> {
        val closedOrder =
            if (closedFreqCap > 0) {
                "CASE WHEN pos IN ('prep','conj','pron','det','part') AND freq_rank <= $closedFreqCap THEN 0 ELSE 1 END, "
            } else {
                ""
            }
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 CASE WHEN short_gloss LIKE 'letter %' OR short_gloss LIKE 'The % letter%' THEN 2 ELSE 0 END,
                 ${closedOrder}freq_rank ASC
               LIMIT 10""",
            arrayOf(norm),
            "w6:$lang:$closedFreqCap:$norm",
        )
    }

    protected fun queryLexThai(surf: String): List<GrammarLexRow> {
        val usageOrder =
            if (hasUsageNotesColumn) "CASE WHEN usage_notes != '' THEN 0 ELSE 1 END, " else ""
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf = ?
               ORDER BY
                 ${usageOrder}CASE WHEN pos IN ('part','aux','prep','conj','conj_sub','pron','det','classifier') AND freq_rank <= 2000 THEN 0 ELSE 1 END,
                 freq_rank ASC
               LIMIT 6""",
            arrayOf(surf),
            "th:$surf",
        )
    }

    protected fun queryLexIndic(norm: String, closedFreqCap: Int = 1200): List<GrammarLexRow> {
        val cap = if (closedFreqCap >= 1500) 1500 else 1200
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 CASE WHEN short_gloss LIKE 'letter %' OR short_gloss LIKE '% letter%' THEN 2 ELSE 0 END,
                 CASE WHEN pos IN ('prep','pron','conj','part','adv','det') AND freq_rank <= $cap THEN 0 ELSE 1 END,
                 freq_rank ASC
               LIMIT 10""",
            arrayOf(norm),
            "ind:$lang:$cap:$norm",
        )
    }

    protected fun queryLexWave7(
        norm: String,
        limit: Int = 8,
        matchTheLetter: Boolean = true,
    ): List<GrammarLexRow> {
        val effLimit = if (limit >= 10) 10 else 8
        val letterCond =
            if (matchTheLetter) "short_gloss LIKE 'letter %' OR short_gloss LIKE 'The % letter%'"
            else "short_gloss LIKE 'letter %'"
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 CASE WHEN $letterCond THEN 2 ELSE 0 END,
                 freq_rank ASC
               LIMIT $effLimit""",
            arrayOf(norm),
            "w7:$lang:$effLimit:$matchTheLetter:$norm",
        )
    }

    protected fun queryLexSimple(norm: String, limit: Int = 6): List<GrammarLexRow> {
        val effLimit = if (limit >= 8) 8 else 6
        return support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY freq_rank ASC
               LIMIT $effLimit""",
            arrayOf(norm),
            "smp:$lang:$effLimit:$norm",
        )
    }

    protected fun loadSurfMinFreqRanks(): MutableMap<String, Int> {
        val out = HashMap<String, Int>(4096)
        support.backend
            .rawQuery("SELECT surf, MIN(freq_rank) FROM lexicon GROUP BY surf", null)
            .use { c ->
                while (c.moveToNext()) {
                    val s = c.getString(0)
                    if (s.isNotEmpty()) out[s] = c.getInt(1)
                }
            }
        return out
    }

    protected fun loadSingleWordKnownRoots(
        includeInflectionLemmas: Boolean = false
    ): MutableSet<String> {
        val out = HashSet<String>(4096)
        support.backend
            .rawQuery("SELECT DISTINCT surf_norm FROM lexicon WHERE surf_norm NOT LIKE '% %'", null)
            .use { c ->
                while (c.moveToNext()) {
                    val v = c.getString(0)
                    if (v.isNotEmpty()) out += v
                }
            }
        if (includeInflectionLemmas) {
            support.backend.rawQuery("SELECT DISTINCT lemma FROM inflections", null).use { c ->
                while (c.moveToNext()) {
                    val v = c.getString(0).lowercase(java.util.Locale.ROOT)
                    if (v.isNotEmpty()) out += v
                }
            }
        }
        return out
    }

    protected fun loadMultiWordLexiconNorms(): Set<String> {
        val out = HashSet<String>(2048)
        support.backend
            .rawQuery("SELECT DISTINCT surf_norm FROM lexicon WHERE surf_norm LIKE '% %'", null)
            .use { c ->
                while (c.moveToNext()) {
                    val v = c.getString(0)
                    if (v.isNotEmpty()) out += v
                }
            }
        return out
    }

    protected fun queryInflByFreq(norm: String, limit: Int = 18): List<GrammarInflRow> {
        if (!hasWordFreqTable) return queryInfl(norm, limit = limit)
        val effLimit = if (limit >= 18) 18 else 16
        return inflFreqCache.getOrPut("$effLimit:$norm") {
            val out = mutableListOf<GrammarInflRow>()
            support.backend
                .rawQuery(
                    """SELECT i.surf, i.lemma, i.pos, i.features
                       FROM inflections i
                       LEFT JOIN word_freq w ON w.word_norm = lower(i.lemma)
                       WHERE i.surf_norm = ?
                       ORDER BY COALESCE(w.rank, 999999) ASC
                       LIMIT $effLimit""",
                    arrayOf(norm),
                )
                .use { c ->
                    while (c.moveToNext()) {
                        out +=
                            GrammarInflRow(
                                c.getString(0),
                                c.getString(1),
                                c.getString(2),
                                c.getString(3),
                            )
                    }
                }
            out
        }
    }

    protected fun loadOrderedSepPrefixes(): List<String> {
        val out = mutableListOf<String>()
        support.backend
            .rawQuery(
                "SELECT surface FROM morph_rules WHERE kind='sep_prefix' ORDER BY priority ASC",
                null,
            )
            .use { c ->
                while (c.moveToNext()) {
                    val v = c.getString(0)
                    if (v.isNotEmpty()) out += v
                }
            }
        return out
    }

    protected fun queryInfl(norm: String, limit: Int = 16): List<GrammarInflRow> =
        support.getInflByNorm(norm, limit = limit)

    protected fun queryInflIt(norm: String): List<GrammarInflRow> {
        val out = mutableListOf<GrammarInflRow>()
        support.backend
            .rawQuery(
                """SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ?
                   ORDER BY CASE WHEN pos = 'verb' AND (lemma LIKE '%are' OR lemma LIKE '%ere' OR lemma LIKE '%ire' OR lemma LIKE '%rre') THEN 0 ELSE 1 END
                   LIMIT 20""",
                arrayOf(norm),
            )
            .use { c ->
                while (c.moveToNext()) {
                    out +=
                        GrammarInflRow(
                            c.getString(0),
                            c.getString(1),
                            c.getString(2),
                            c.getString(3),
                        )
                }
            }
        return out
    }

    protected fun queryVerbInflections(lemma: String, limit: Int = 40): List<Pair<String, String>> {
        val sql =
            if (limit > 0) {
                "SELECT surf, features FROM inflections WHERE lemma = ? AND pos = 'verb' LIMIT $limit"
            } else {
                "SELECT surf, features FROM inflections WHERE lemma = ? AND pos = 'verb'"
            }
        val out = mutableListOf<Pair<String, String>>()
        support.backend.rawQuery(sql, arrayOf(lemma)).use { c ->
            while (c.moveToNext()) {
                out += c.getString(0) to c.getString(1)
            }
        }
        return out
    }

    protected fun firstUsageNote(rows: List<GrammarLexRow>): String =
        rows.firstOrNull { it.usageNotes.isNotEmpty() }?.usageNotes.orEmpty()

    protected fun loadEnPhrasalRules(): Map<String, List<V2PhrasalRule>> {
        if (!detectColumn("morph_rules", "attaches_to")) return emptyMap()
        val out = HashMap<String, MutableList<V2PhrasalRule>>()
        support.backend
            .rawQuery(
                "SELECT kind, surface, attaches_to, gloss, card_id FROM morph_rules WHERE kind IN ('phrasal_sep','phrasal_insep') ORDER BY priority ASC",
                null,
            )
            .use { c ->
                while (c.moveToNext()) {
                    val kind = c.getString(0)
                    val partWords =
                        c.getString(1).trim().split(WS_SPLIT_RE).filter(String::isNotEmpty)
                    val verbLem = c.getString(2)
                    if (partWords.isNotEmpty() && verbLem.isNotEmpty()) {
                        out.getOrPut(verbLem) { mutableListOf() } +=
                            V2PhrasalRule(
                                partWords = partWords,
                                isSeparable = kind == "phrasal_sep",
                                gloss = c.getString(3),
                                cardId = c.getString(4),
                            )
                    }
                }
            }
        return out
    }

    protected fun loadFaStemRules(
        foldFn: (String) -> String
    ): Pair<Map<String, String>, Map<String, String>> {
        if (!detectColumn("morph_rules", "adds")) return emptyMap<String, String>() to emptyMap()
        val pres = HashMap<String, String>()
        val past = HashMap<String, String>()
        support.backend
            .rawQuery(
                "SELECT kind, surface, adds FROM morph_rules WHERE kind IN ('pres_stem', 'past_stem')",
                null,
            )
            .use { c ->
                while (c.moveToNext()) {
                    val kind = c.getString(0)
                    val sn = foldFn(c.getString(1))
                    val lem = c.getString(2)
                    if (sn.isEmpty() || lem.isEmpty()) continue
                    if (kind == "pres_stem" && sn !in pres) pres[sn] = lem
                    else if (kind == "past_stem" && sn !in past) past[sn] = lem
                }
            }
        return pres to past
    }

    protected fun scanProtectedAndChunks(
        text: String,
        chunkRe: Regex,
        classifySegment: (segment: String, baseStartU16: Int) -> List<V2RawPiece>,
    ): List<V2RawPiece> {
        val out = mutableListOf<V2RawPiece>()
        for ((isProtected, seg, baseStart) in GrammarDbSupport.splitProtected(text)) {
            if (isProtected) {
                out += V2RawPiece("protected", seg, baseStart, baseStart + seg.length)
            } else {
                out += classifySegment(seg, baseStart)
            }
        }
        return out
    }

    protected fun scanStandardChunks(
        text: String,
        chunkRe: Regex,
        classifyChunk: (chunk: String, startU16: Int, endU16: Int) -> List<V2RawPiece>,
    ): List<V2RawPiece> =
        scanProtectedAndChunks(text, chunkRe) { seg, baseStart ->
            val pieces = mutableListOf<V2RawPiece>()
            var pos = baseStart
            for (m in chunkRe.findAll(seg)) {
                val v = m.value
                val endPos = pos + v.length
                if (!v.all(Char::isWhitespace)) {
                    pieces += classifyChunk(v, pos, endPos)
                }
                pos = endPos
            }
            pieces
        }

    protected fun buildNumberToken(
        piece: V2RawPiece,
        asciiVal: String,
        cardId: String,
        includeReading: Boolean = false,
    ): UniversalToken {
        val cards = cardsForIds(cardId)
        val entry =
            buildEntry(
                V2EntrySpec(
                    surface = piece.raw,
                    lemma = piece.raw,
                    pos = "num",
                    shortGloss = asciiVal,
                    senses = listOf("number $asciiVal"),
                    cards = cards,
                    reading = if (includeReading) asciiVal else "",
                    subpos = "digits",
                    morphemes = listOf(MorphemePiece(piece.raw, asciiVal, "num")),
                )
            )
        return UniversalToken(
            kind = "word",
            raw = piece.raw,
            startUtf16 = piece.startUtf16,
            endUtf16 = piece.endUtf16,
            resolved = true,
            primary = entry,
        )
    }

    protected fun isSentenceStart(tokens: List<UniversalToken>, endPuncts: Set<String>): Boolean {
        val prev = tokens.lastOrNull { it.kind != "other" } ?: return true
        return prev.kind == "punct" && prev.raw in endPuncts
    }

    protected fun prevResolvedWordPos(tokens: List<UniversalToken>): String =
        tokens.lastOrNull { it.kind == "word" }?.primary?.pos.orEmpty()

    protected fun matchPhrases(
        tokJoined: String,
        rawJoined: String = "",
        rawSubstringMatch: Boolean = false,
    ): List<UniversalPhrase> {
        val paddedTok = " $tokJoined "
        val paddedRaw = if (rawJoined.isNotEmpty()) " $rawJoined " else ""
        return support.phrases
            .filter { rule ->
                val pat = rule.pattern
                " $pat " in paddedTok ||
                    (paddedRaw.isNotEmpty() && " $pat " in paddedRaw) ||
                    (rawSubstringMatch && rawJoined.isNotEmpty() && pat in rawJoined)
            }
            .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
    }

    protected fun assembleMessage(
        input: String,
        registerStatus: String,
        registerFlags: List<UniversalRegisterFlag>,
        phrases: List<UniversalPhrase>,
        constructions: List<ClauseBracket>,
        tokens: List<UniversalToken>,
    ): UniversalMessage =
        UniversalMessage(
            lang = lang,
            isRtl = isRtl,
            input = input,
            registerStatus = registerStatus,
            registerFlags = registerFlags,
            phrases = phrases,
            constructions = constructions,
            conceptOccurrences = GrammarDbSupport.buildOcc(tokens),
            tokens = tokens,
        )

    private fun detectTable(table: String): Boolean {
        return try {
            support.backend
                .rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                    arrayOf(table),
                )
                .use { c -> c.moveToNext() }
        } catch (_: Exception) {
            false
        }
    }

    private fun detectColumn(table: String, column: String): Boolean {
        val cols = HashSet<String>()
        try {
            support.backend.rawQuery("PRAGMA table_info($table)", null).use { c ->
                while (c.moveToNext()) {
                    if (c.columnCount() > 1) cols += c.getString(1)
                }
            }
        } catch (_: Exception) {
            return false
        }
        return column in cols
    }

    companion object {
        const val DEFAULT_UNIMORPH_ATTRIBUTION =
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT)"

        private val WS_SPLIT_RE = Regex("""\s+""")
        private val ARCHAIC_GLOSS_RE =
            Regex(
                """^(?:obsolete|archaic|dated|rare)\b|\b(?:obsolete spelling|obsolete form|archaic form|archaic spelling)\b|^the name of\b""",
                RegexOption.IGNORE_CASE,
            )
        private val SC_FIELD_RE = Regex(""""sc"\s*:\s*(\d+)""")
        private val ASP_FIELD_RE = Regex(""""asp"\s*:\s*"([^"]*)"""")
        private val GEN_FIELD_RE = Regex(""""gen"\s*:\s*"([^"]*)"""")

        fun isArchaicOrObsoleteGloss(gloss: String): Boolean {
            val clean = gloss.trim()
            return clean.isEmpty() || ARCHAIC_GLOSS_RE.containsMatchIn(clean)
        }

        /**
         * Cleans SQLite `short_gloss` values without ever slicing words mid-token: recovers full
         * leading sense when SQLite truncated at ~18 chars (e.g. `"dative of tú and v"`), collapses
         * erratic whitespace (e.g. `"first then"`), and trims cleanly at clause or word bounds.
         */
        fun cleanPrimaryGloss(rawGloss: String, senses: String = "", maxLen: Int = 24): String {
            val trimmed = collapseWhitespace(rawGloss)
            val firstSense =
                senses
                    .split(" | ")
                    .map(::collapseWhitespace)
                    .firstOrNull { it.isNotEmpty() && !isArchaicOrObsoleteGloss(it) }
                    .orEmpty()
            val candidate =
                when {
                    trimmed.isEmpty() -> firstSense
                    firstSense.isNotEmpty() &&
                        trimmed.length in 15..20 &&
                        firstSense.startsWith(trimmed, ignoreCase = true) &&
                        firstSense.length > trimmed.length -> firstSense
                    else -> trimmed
                }
            if (candidate.isEmpty()) return ""
            val clause =
                candidate
                    .substringBefore(';')
                    .substringBefore(" — ")
                    .substringBefore(" (")
                    .trim()
                    .trimEnd(',', ':', '-')
                    .ifEmpty { candidate }
            if (clause.length <= maxLen) return clause
            val head = clause.substringBefore(',').trim()
            if (head.length in 2..maxLen) return head
            val cut = clause.lastIndexOf(' ', startIndex = maxLen)
            return if (cut > 0) clause.substring(0, cut).trimEnd(',', ':', '-')
            else clause.substringBefore(' ').ifEmpty { clause }
        }

        fun splitSenses(raw: String, limit: Int = 3): List<String> =
            raw.split(" | ").filter(String::isNotEmpty).take(limit)

        fun extractSenseCount(extraJson: String): Int {
            if (!extraJson.startsWith("{")) return 1
            return SC_FIELD_RE.find(extraJson)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        }

        fun extractJsonField(extraJson: String, key: String): String {
            if (!extraJson.startsWith("{")) return ""
            val re =
                when (key) {
                    "asp" -> ASP_FIELD_RE
                    "gen" -> GEN_FIELD_RE
                    else -> Regex(""""${Regex.escape(key)}"\s*:\s*"([^"]*)"""")
                }
            return re.find(extraJson)?.groupValues?.get(1).orEmpty()
        }

        fun capitalizeFirst(text: String): String {
            if (text.isEmpty()) return ""
            return text.replaceFirstChar { it.uppercase(java.util.Locale.ROOT) }
        }

        fun stripNonSpacingMarks(text: String): String {
            val dec = Normalizer.normalize(text, Normalizer.Form.NFD)
            return buildString(dec.length) {
                for (c in dec) {
                    if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) append(c)
                }
            }
        }

        fun collapseWhitespace(text: String): String = text.trim().replace(WS_SPLIT_RE, " ")

        fun isAsciiDigits(s: String): Boolean = s.isNotEmpty() && s.all { it in '0'..'9' }

        fun parseTableRows(raw: String): List<List<String>> =
            raw.lineSequence()
                .map(String::trim)
                .filter(String::isNotEmpty)
                .map { it.split('|') }
                .toList()

        fun parseFeatMap(raw: String): Map<String, String> {
            if (raw.isEmpty()) return emptyMap()
            val out = LinkedHashMap<String, String>()
            for (pair in raw.split(',')) {
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    out[pair.substring(0, idx)] = pair.substring(idx + 1)
                }
            }
            return out
        }
    }
}
