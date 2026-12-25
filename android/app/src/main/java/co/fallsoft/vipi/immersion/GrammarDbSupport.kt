package co.fallsoft.vipi.immersion

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Shared read-only SQLite infrastructure and bounded LRU caches for `vipi-grammar-db-2` packs.
 *
 * Ownership: Each per-language analyzer owns one [GrammarDbSupport] wrapping a single
 * `OPEN_READONLY` [SQLiteDatabase] handle closed via [close]. All caches are bounded and
 * thread-safe; SQL queries use explicit branches with zero dynamic column interpolation.
 */
internal interface GrammarSqlCursor : AutoCloseable {
    fun moveToFirst(): Boolean

    fun moveToNext(): Boolean

    fun getString(index: Int): String

    fun optString(index: Int): String?

    fun getInt(index: Int): Int

    fun getDouble(index: Int): Double

    fun columnCount(): Int
}

internal interface GrammarSqlBackend : AutoCloseable {
    fun rawQuery(sql: String, args: Array<String>? = null): GrammarSqlCursor
}

internal class AndroidGrammarSqlBackend(dbFile: File) : GrammarSqlBackend {
    private val db: SQLiteDatabase =
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)

    override fun rawQuery(sql: String, args: Array<String>?): GrammarSqlCursor {
        val cursor: Cursor = db.rawQuery(sql, args)
        return object : GrammarSqlCursor {
            override fun moveToFirst(): Boolean = cursor.moveToFirst()

            override fun moveToNext(): Boolean = cursor.moveToNext()

            override fun getString(index: Int): String = cursor.getString(index)

            override fun optString(index: Int): String? =
                if (cursor.isNull(index)) null else cursor.getString(index)

            override fun getInt(index: Int): Int = cursor.getInt(index)

            override fun getDouble(index: Int): Double = cursor.getDouble(index)

            override fun columnCount(): Int = cursor.columnCount

            override fun close() = cursor.close()
        }
    }

    override fun close() = db.close()
}

internal data class GrammarLexRow(
    val surf: String,
    val reading: String,
    val pos: String,
    val subpos: String,
    val lemma: String,
    val shortGloss: String,
    val senses: String,
    val etymo: String,
    val example: String,
    val register: String,
    val extraJson: String,
    val freqRank: Int,
    val usageNotes: String = "",
) {
    val preferredNote: String
        get() = usageNotes.ifEmpty { etymo }
}

internal data class GrammarInflRow(
    val surf: String,
    val lemma: String,
    val pos: String,
    val features: String,
)

internal data class GrammarPhraseRule(
    val pattern: String,
    val id: String,
    val displayForm: String,
    val meaning: String,
    val explanation: String,
)

internal class GrammarDbSupport(val lang: String, val backend: GrammarSqlBackend) : AutoCloseable {
    constructor(lang: String, dbFile: File) : this(lang, AndroidGrammarSqlBackend(dbFile))

    val concepts: Map<String, ConceptNode>
    val crossLang: Map<String, List<CrossLangRow>>
    val cards: Map<String, UniversalCard>
    val phrases: List<GrammarPhraseRule>
    val regMarkers: Map<String, UniversalRegisterFlag>
    val jaParticles: Set<String>
    val subjTriggers: List<String>
    val futSubjTriggers: Set<String>
    val koParticles: List<Triple<String, String, String>>
    val sepPrefixes: Set<String>
    private val hasUsageNotesColumn: Boolean
    private val hasIsColloquialColumn: Boolean

    private val lexCache =
        GrammarBoundedCache<String, List<GrammarLexRow>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)
    private val inflCache =
        GrammarBoundedCache<String, List<GrammarInflRow>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)
    private val charCache =
        GrammarBoundedCache<String, CharBreakdown?>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)

    init {
        val loaded = loadAllMetadata(backend, lang)
        concepts = loaded.concepts
        crossLang = loaded.crossLang
        cards = loaded.cards
        phrases = loaded.phrases
        regMarkers = loaded.regMarkers
        jaParticles = loaded.jaParticles
        subjTriggers = loaded.subjTriggers
        futSubjTriggers = loaded.futSubjTriggers
        koParticles = loaded.koParticles
        sepPrefixes = loaded.sepPrefixes
        hasUsageNotesColumn = detectLexiconColumn(backend, "usage_notes")
        hasIsColloquialColumn = detectLexiconColumn(backend, "is_colloquial")
    }

    override fun close() {
        lexCache.clear()
        inflCache.clear()
        charCache.clear()
        backend.close()
    }

    fun queryLex(sql: String, args: Array<String>, cacheKey: String): List<GrammarLexRow> =
        lexCache.getOrPut(cacheKey) {
            var effectiveSql =
                if (hasUsageNotesColumn) sql
                else sql.replace(", usage_notes", ", '' AS usage_notes")
            if (!hasIsColloquialColumn) {
                effectiveSql = effectiveSql.replace("is_colloquial ASC,", "")
            }
            val out = mutableListOf<GrammarLexRow>()
            backend.rawQuery(effectiveSql, args).use { c ->
                while (c.moveToNext()) {
                    out +=
                        GrammarLexRow(
                            surf = c.getString(0),
                            reading = c.getString(1),
                            pos = c.getString(2),
                            subpos = c.getString(3),
                            lemma = c.getString(4),
                            shortGloss = c.getString(5),
                            senses = c.getString(6),
                            etymo = c.getString(7),
                            example = c.getString(8),
                            register = c.getString(9),
                            extraJson = c.getString(10),
                            freqRank = c.getInt(11),
                            usageNotes =
                                if (c.columnCount() > 12) c.optString(12).orEmpty() else "",
                        )
                }
            }
            out
        }

    fun getInflByNorm(surf: String, limit: Int = 12): List<GrammarInflRow> =
        inflCache.getOrPut("n$limit:$surf") {
            val sql =
                when {
                    limit >= 25 ->
                        "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 25"
                    limit >= 20 ->
                        "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 20"
                    limit >= 18 ->
                        "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 18"
                    limit >= 16 ->
                        "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 16"
                    limit == 15 ->
                        "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 15"
                    limit >= 14 ->
                        "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 14"
                    limit <= 8 ->
                        "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 8"
                    else ->
                        "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 12"
                }
            val out = mutableListOf<GrammarInflRow>()
            backend.rawQuery(sql, arrayOf(surf)).use { c ->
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

    fun getInflBySurf(surf: String): List<GrammarInflRow> =
        inflCache.getOrPut("s:$surf") {
            val out = mutableListOf<GrammarInflRow>()
            backend
                .rawQuery(
                    "SELECT surf, lemma, pos, features FROM inflections WHERE surf = ? LIMIT 12",
                    arrayOf(surf),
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

    fun getChar(ch: String): CharBreakdown? =
        charCache.getOrPut(ch) {
            backend
                .rawQuery(
                    "SELECT reading, meaning, radical, strokes, grade, reading_alt FROM char_info WHERE ch = ?",
                    arrayOf(ch),
                )
                .use { c ->
                    if (c.moveToFirst()) {
                        CharBreakdown(
                            ch = ch,
                            reading = c.getString(0),
                            meaning = c.getString(1),
                            radical = c.getString(2),
                            strokes = c.getInt(3),
                            grade = c.getString(4),
                            readingAlt = c.optString(5).orEmpty(),
                        )
                    } else null
                }
        }

    fun collectConcepts(
        pos: String,
        cardList: List<UniversalCard>,
        extra: List<String> = emptyList(),
    ): List<String> {
        val ids = LinkedHashSet<String>()
        POS_TO_CONCEPT[pos]?.let { if (it in concepts) ids += it }
        extra.forEach { if (it in concepts) ids += it }
        cardList.forEach { card ->
            LINK_RE.findAll(card.explanation).forEach { match ->
                val target = match.groupValues[1]
                if (target in concepts) ids += target
            }
        }
        return ids.toList()
    }

    private data class LoadedMetadata(
        val concepts: Map<String, ConceptNode>,
        val crossLang: Map<String, List<CrossLangRow>>,
        val cards: Map<String, UniversalCard>,
        val phrases: List<GrammarPhraseRule>,
        val regMarkers: Map<String, UniversalRegisterFlag>,
        val jaParticles: Set<String>,
        val subjTriggers: List<String>,
        val futSubjTriggers: Set<String>,
        val koParticles: List<Triple<String, String, String>>,
        val sepPrefixes: Set<String>,
    )

    companion object {
        val LINK_RE = Regex("""\[\[([a-z]+:[a-z0-9_]+)\|([^\]]+)]]""")
        private val PROTECTED_RE =
            Regex(
                """https?://\S+|www\.\S+|[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}|@[A-Za-z0-9_.\-]+|#[A-Za-z0-9_]+|`[^`]+`"""
            )
        private val POS_TO_CONCEPT =
            mapOf(
                "noun" to "core:noun",
                "propn" to "core:noun",
                "verb" to "core:verb",
                "adj" to "core:adjective",
                "adv" to "core:adverb",
                "pron" to "core:pronoun",
                "prep" to "core:preposition",
                "conj" to "core:conjunction",
                "part" to "core:particle",
                "classifier" to "core:classifier",
                "counter" to "core:classifier",
                "det" to "core:definite",
                "aux" to "core:verb",
            )

        fun splitProtected(text: String): List<Triple<Boolean, String, Int>> {
            val out = mutableListOf<Triple<Boolean, String, Int>>()
            var pos = 0
            for (m in PROTECTED_RE.findAll(text)) {
                if (m.range.first > pos)
                    out += Triple(false, text.substring(pos, m.range.first), pos)
                out += Triple(true, m.value, m.range.first)
                pos = m.range.last + 1
            }
            if (pos < text.length) out += Triple(false, text.substring(pos), pos)
            return out
        }

        fun buildOcc(tokens: List<UniversalToken>): Map<String, List<Int>> {
            val out = LinkedHashMap<String, MutableList<Int>>()
            tokens.forEachIndexed { idx, tok ->
                tok.primary?.conceptIds?.forEach { cid ->
                    out.getOrPut(cid) { mutableListOf() }.add(idx)
                }
            }
            return out
        }

        private fun detectLexiconColumn(backend: GrammarSqlBackend, column: String): Boolean {
            val cols = HashSet<String>()
            try {
                backend.rawQuery("PRAGMA table_info(lexicon)", null).use { c ->
                    while (c.moveToNext()) {
                        if (c.columnCount() > 1) cols += c.getString(1)
                    }
                }
            } catch (_: Exception) {
                return true
            }
            return cols.isEmpty() || column in cols
        }

        private fun loadAllMetadata(backend: GrammarSqlBackend, lang: String): LoadedMetadata {
            val (concepts, crossLang) = loadConceptsAndCrossLang(backend)
            val (cards, jaParticles, phrases, regMarkers) =
                loadCardsPhrasesAndRegisters(backend, lang)
            val (subjTriggers, futSubjTriggers, koParticles, sepPrefixes) =
                loadMorphRules(backend, lang)
            return LoadedMetadata(
                concepts = concepts,
                crossLang = crossLang,
                cards = cards,
                phrases = phrases,
                regMarkers = regMarkers,
                jaParticles = jaParticles,
                subjTriggers = subjTriggers,
                futSubjTriggers = futSubjTriggers,
                koParticles = koParticles,
                sepPrefixes = sepPrefixes,
            )
        }

        private fun loadConceptsAndCrossLang(
            backend: GrammarSqlBackend
        ): Pair<Map<String, ConceptNode>, Map<String, List<CrossLangRow>>> {
            val edges = HashMap<String, MutableList<ConceptEdge>>()
            backend.rawQuery("SELECT from_id, rel, to_id FROM concept_edges", null).use { c ->
                while (c.moveToNext()) {
                    edges
                        .getOrPut(c.getString(0)) { mutableListOf() }
                        .add(ConceptEdge(c.getString(1), c.getString(2)))
                }
            }
            val concepts = HashMap<String, ConceptNode>(96)
            backend
                .rawQuery(
                    "SELECT concept_id, lang, title, local_term, level, plain_def, example, extra_note FROM concepts",
                    null,
                )
                .use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0)
                        concepts[id] =
                            ConceptNode(
                                id,
                                c.getString(1),
                                c.getString(2),
                                c.getString(3),
                                c.getInt(4),
                                c.getString(5),
                                c.getString(6),
                                c.getString(7),
                                edges[id].orEmpty(),
                            )
                    }
                }
            val crossLang = HashMap<String, MutableList<CrossLangRow>>(16)
            backend
                .rawQuery(
                    "SELECT concept_id, lang, form, gloss, note FROM concept_cross_lang",
                    null,
                )
                .use { c ->
                    while (c.moveToNext()) {
                        crossLang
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
            return concepts to crossLang
        }

        private data class CardsPhrasesBundle(
            val cards: Map<String, UniversalCard>,
            val jaParticles: Set<String>,
            val phrases: List<GrammarPhraseRule>,
            val regMarkers: Map<String, UniversalRegisterFlag>,
        )

        private fun loadCardsPhrasesAndRegisters(
            backend: GrammarSqlBackend,
            lang: String,
        ): CardsPhrasesBundle {
            val cards = HashMap<String, UniversalCard>(64)
            val jaParticles = HashSet<String>()
            backend
                .rawQuery(
                    "SELECT card_id, category, code, local_form, title, explanation, example FROM grammar_cards",
                    null,
                )
                .use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0)
                        val cat = c.getString(1)
                        cards[id] =
                            UniversalCard(
                                id,
                                cat,
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                                c.getString(5),
                                c.getString(6),
                            )
                        if (lang == "ja" && cat == "particle") jaParticles += c.getString(2)
                    }
                }
            val phrases = mutableListOf<GrammarPhraseRule>()
            backend
                .rawQuery(
                    "SELECT phrase_id, pattern_norm, display_form, meaning, explanation FROM chat_phrases",
                    null,
                )
                .use { c ->
                    while (c.moveToNext()) {
                        phrases +=
                            GrammarPhraseRule(
                                pattern = c.getString(1),
                                id = c.getString(0),
                                displayForm = c.getString(2),
                                meaning = c.getString(3),
                                explanation = c.getString(4),
                            )
                    }
                }
            phrases.sortByDescending { it.pattern.length }
            val regMarkers = HashMap<String, UniversalRegisterFlag>(32)
            backend
                .rawQuery(
                    "SELECT marker_norm, variety, local_form, std_equiv, note FROM register_markers",
                    null,
                )
                .use { c ->
                    while (c.moveToNext()) {
                        regMarkers[c.getString(0)] =
                            UniversalRegisterFlag(
                                c.getString(0),
                                c.getString(1),
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                            )
                    }
                }
            return CardsPhrasesBundle(cards, jaParticles, phrases, regMarkers)
        }

        private data class MorphRulesBundle(
            val subjTriggers: List<String>,
            val futSubjTriggers: Set<String>,
            val koParticles: List<Triple<String, String, String>>,
            val sepPrefixes: Set<String>,
        )

        private fun loadMorphRules(backend: GrammarSqlBackend, lang: String): MorphRulesBundle {
            val subjTriggers = mutableListOf<String>()
            val futSubjTriggers = HashSet<String>()
            val koParticles = mutableListOf<Triple<String, String, String>>()
            val sepPrefixes = HashSet<String>()
            when (lang) {
                "es",
                "fr",
                "it" ->
                    backend
                        .rawQuery(
                            "SELECT surface FROM morph_rules WHERE kind='subj_trigger' ORDER BY priority ASC",
                            null,
                        )
                        .use { c -> while (c.moveToNext()) subjTriggers += c.getString(0) }
                "pt" -> {
                    backend
                        .rawQuery(
                            "SELECT surface FROM morph_rules WHERE kind='subj_trigger' ORDER BY priority ASC",
                            null,
                        )
                        .use { c -> while (c.moveToNext()) subjTriggers += c.getString(0) }
                    backend
                        .rawQuery(
                            "SELECT surface FROM morph_rules WHERE kind='fut_subj_trigger'",
                            null,
                        )
                        .use { c -> while (c.moveToNext()) futSubjTriggers += c.getString(0) }
                }
                "ko" ->
                    backend
                        .rawQuery(
                            "SELECT surface, gloss, card_id FROM morph_rules WHERE kind='particle' ORDER BY priority ASC, LENGTH(surface) DESC",
                            null,
                        )
                        .use { c ->
                            while (c.moveToNext()) {
                                koParticles +=
                                    Triple(c.getString(0), c.getString(1), c.getString(2))
                            }
                        }
                "de" ->
                    backend
                        .rawQuery("SELECT surface FROM morph_rules WHERE kind='sep_prefix'", null)
                        .use { c -> while (c.moveToNext()) sepPrefixes += c.getString(0) }
            }
            return MorphRulesBundle(subjTriggers, futSubjTriggers, koParticles, sepPrefixes)
        }
    }
}
