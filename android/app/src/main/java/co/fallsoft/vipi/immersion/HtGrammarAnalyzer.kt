package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.HtGrammarRules.CLOSED_EXACT_HT
import co.fallsoft.vipi.immersion.HtGrammarRules.HT_ATTRIBUTION
import co.fallsoft.vipi.immersion.HtGrammarRules.HT_FUSED_CHAT
import co.fallsoft.vipi.immersion.HtGrammarRules.HT_PRONOUNS
import co.fallsoft.vipi.immersion.HtGrammarRules.HT_TMA_MARKERS
import co.fallsoft.vipi.immersion.HtGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.HtGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.HtGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.HtGrammarRules.TOKEN_RE_HT
import co.fallsoft.vipi.immersion.HtGrammarRules.asciiFoldHt
import co.fallsoft.vipi.immersion.HtGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.HtGrammarRules.foldHt
import java.io.File
import java.util.Locale

/**
 * Offline Haitian Creole (`ht`) TMA-chain, postposed determiner allomorphy, and predicate-cleft
 * grammar analyzer backed by `vipi-grammar-db-2`.
 */
internal class HtGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = HT_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("ht", dbFile))

    private fun htLex(norm: String): List<GrammarLexRow> {
        val rows = queryLexWave7(norm, limit = 8, matchTheLetter = false)
        if (rows.isNotEmpty()) return rows
        val asc = asciiFoldHt(norm)
        return if (asc != norm) queryLexSimple(asc, limit = 6) else emptyList()
    }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_HT) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        NUM_RE.matches(v) -> "num_tok"
                        LETTER_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }

        val wIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val p2ord = HashMap<Int, Int>(wIdxs.size)
        for ((ord, pi) in wIdxs.withIndex()) p2ord[pi] = ord

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "ht:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevNorm = if (wo > 0) foldHt(rawPieces[wIdxs[wo - 1]].raw) else ""
                    val nextNorm =
                        if (wo + 1 < wIdxs.size) foldHt(rawPieces[wIdxs[wo + 1]].raw) else ""
                    tokens += resolveHtWordToken(piece, prevNorm, nextNorm, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val ascJoined = wordIdxs.joinToString(" ") { asciiFoldHt(tokens[it].raw) }
        val normChat =
            " $ascJoined "
                .replace(" sa k pase ", " sak pase ")
                .replace(" nap ", " n ap ")
                .replace(" mwen byen ", " mwen byen ")
                .trim()
        val phrases = matchPhrases(tokJoined = ascJoined, rawJoined = normChat)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun resolveHtWordToken(
        piece: V2RawPiece,
        prevNorm: String,
        nextNorm: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldHt(piece.raw)
        val asc = asciiFoldHt(piece.raw)
        val rm = support.regMarkers[norm] ?: support.regMarkers[asc]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val prim =
            analyzeWord(piece.raw, prevNorm, nextNorm)
                ?: rm?.let { buildRegFallback(piece.raw, it) }
        return UniversalToken(
            kind = "word",
            raw = piece.raw,
            startUtf16 = piece.startUtf16,
            endUtf16 = piece.endUtf16,
            resolved = prim != null,
            chatNotes = if (rm != null) listOf(rm.note) else emptyList(),
            primary = prim,
        )
    }

    private fun buildHtEntry(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cards: List<UniversalCard>,
        subpos: String = "",
        morphemes: List<MorphemePiece>? = null,
        features: Map<String, String> = emptyMap(),
        meta: V2NotesConcepts = V2NotesConcepts(),
    ): UniversalEntry {
        val effConceptPos =
            meta.conceptPos
                ?: when (pos) {
                    "aux" -> "verb"
                    "part_neg" -> "part"
                    else -> pos
                }
        return buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = senses,
                cards = cards,
                reading = "",
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                paradigm = emptyMap(),
                meta = meta.copy(conceptPos = effConceptPos),
            )
        )
    }

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        return buildHtEntry(
            surface = raw,
            lemma = rm.stdEquiv.substringBefore(" / "),
            pos = "intj",
            shortGloss = rm.stdEquiv.take(18),
            senses = listOf(rm.note),
            cards = cardsForIds("ht:pos:adv"),
            subpos = vLow,
            features = mapOf("register" to vLow),
            meta = V2NotesConcepts(extraNote = rm.note),
        )
    }

    private fun looksNominalPrev(prevNorm: String): Boolean {
        if (prevNorm.isEmpty()) return false
        if (prevNorm in NOMINAL_PREV_EXACT) return true
        if (prevNorm in HT_TMA_MARKERS || prevNorm in NON_NOMINAL_PREV) return false
        val lx = htLex(prevNorm)
        return lx.isNotEmpty() && lx[0].pos in NOMINAL_PREV_POS
    }

    private fun analyzeWord(raw: String, prevNorm: String, nextNorm: String): UniversalEntry? {
        val norm = foldHt(raw)
        val asc = asciiFoldHt(raw)
        HT_FUSED_CHAT[norm]?.let {
            return buildFusedEntry(raw, it)
        }
        if (norm in DET_ALLOMORPHS) return analyzePostposedDetHt(raw, norm, prevNorm, nextNorm)
        if (norm == "nan") return analyzeNanHt(raw, prevNorm, nextNorm)
        if (norm == "yo") return analyzeYoHt(raw, prevNorm, nextNorm)
        HT_TMA_MARKERS[norm]?.let {
            return buildTmaEntry(raw, it)
        }
        HT_PRONOUNS[norm]?.let {
            return buildPronEntry(raw, it)
        }
        (CLOSED_EXACT_HT[norm] ?: CLOSED_EXACT_HT[asc])?.let {
            return buildClosedEntry(raw, it)
        }
        val lex = htLex(norm)
        if (lex.isNotEmpty()) {
            val b = lex[0]
            val cid = FB_CARD_MAP[b.pos] ?: "ht:pos:noun"
            return buildHtEntry(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cards = cardsForIds(cid),
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        return analyzeFallbackHt(raw, norm)
    }

    private fun buildFusedEntry(raw: String, spec: HtFusedSpec): UniversalEntry {
        val partsStr = spec.morphemes.joinToString(" + ") { it.form }
        return buildHtEntry(
            surface = raw,
            lemma = spec.lemma,
            pos = spec.pos,
            shortGloss = spec.gloss.take(18),
            senses = listOf(spec.gloss),
            cards = cardsForIds(spec.cardIds),
            subpos = "contracted TMA",
            morphemes = spec.morphemes,
            features = spec.features,
            meta =
                V2NotesConcepts(
                    extraNote = "Contracted Haitian Creole spoken/chat form ($partsStr).",
                    extraConcepts = listOf("ht:tma_preverbal_chains"),
                ),
        )
    }

    private fun analyzePostposedDetHt(
        raw: String,
        norm: String,
        prevNorm: String,
        nextNorm: String,
    ): UniversalEntry {
        if (norm == "a" && prevNorm in PRON_BEFORE_FUT_A && nextNorm.isNotEmpty()) {
            if (htLex(nextNorm).firstOrNull()?.pos == "verb") {
                return buildHtEntry(
                    surface = raw,
                    lemma = "va",
                    pos = "aux",
                    shortGloss = "will (fut. a/va)",
                    senses = listOf("future TMA particle a (from va)"),
                    cards = cardsForIds("ht:tma:ap"),
                    subpos = "FUT",
                    features = mapOf("tma" to "va", "tense" to "fut"),
                    meta = V2NotesConcepts(extraConcepts = listOf("ht:tma_preverbal_chains")),
                )
            }
        }
        if (norm == "la" && prevNorm in PREV_BEFORE_ADV_LA) {
            return buildHtEntry(
                surface = raw,
                lemma = "la",
                pos = "adv",
                shortGloss = "there / here",
                senses = listOf("locative adverb la"),
                cards = cardsForIds("ht:pos:adv"),
                subpos = "loc.",
            )
        }
        val note = ALLOMORPH_NOTES[norm].orEmpty()
        val unote = htLex("la").firstOrNull()?.usageNotes.orEmpty()
        return buildHtEntry(
            surface = raw,
            lemma = "la",
            pos = "det",
            shortGloss = "the ($norm)",
            senses = listOf("postposed definite determiner $norm — $note"),
            cards = cardsForIds("ht:det:postposed_sg"),
            subpos = "def.sg ($norm)",
            features = mapOf("def" to "def", "num" to "sg", "allomorph" to norm),
            meta =
                V2NotesConcepts(
                    usageNotes = unote,
                    extraNote = "Haitian postposed definite article allomorph “$norm” ($note).",
                    extraConcepts = listOf("ht:postposed_det_allomorphy", "core:definite"),
                ),
        )
    }

    private fun analyzeNanHt(raw: String, prevNorm: String, nextNorm: String): UniversalEntry {
        val prevIsNasalNom =
            (prevNorm.endsWith("m") || prevNorm.endsWith("n") || prevNorm.endsWith("ng")) &&
                prevNorm !in NOT_NASAL_DET_PREV &&
                looksNominalPrev(prevNorm)
        val nextStartsNp =
            nextNorm in NEXT_NP_STARTERS ||
                (nextNorm.isNotEmpty() &&
                    nextNorm !in NEXT_NOT_NP &&
                    htLex(nextNorm).any { it.pos == "noun" || it.pos == "propn" })
        val unote = htLex("nan").firstOrNull()?.usageNotes.orEmpty()
        if (prevIsNasalNom && !nextStartsNp) {
            return buildHtEntry(
                surface = raw,
                lemma = "la",
                pos = "det",
                shortGloss = "the (nasal nan!)",
                senses =
                    listOf("postposed definite determiner nan (after nasal consonant m/n/ng!)"),
                cards = cardsForIds("ht:det:postposed_sg"),
                subpos = "def.sg (nan)",
                features = mapOf("def" to "def", "num" to "sg", "allomorph" to "nan"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote =
                            "Postposed definite article allomorph “nan” assimilated to nasal consonant at end of “$prevNorm”!",
                        extraConcepts = listOf("ht:postposed_det_allomorphy", "core:definite"),
                    ),
            )
        }
        return buildHtEntry(
            surface = raw,
            lemma = "nan",
            pos = "prep",
            shortGloss = "in / at / to / from",
            senses = listOf("versatile preposition nan (in, into, at, from)"),
            cards = cardsForIds("ht:prep:core"),
            subpos = "prep.",
            meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
        )
    }

    private fun analyzeYoHt(raw: String, prevNorm: String, nextNorm: String): UniversalEntry {
        val unote = htLex("yo").firstOrNull()?.usageNotes.orEmpty()
        val isDet =
            prevNorm in YO_DET_PREV_PRON ||
                (prevNorm.isNotEmpty() &&
                    prevNorm !in YO_NOT_DET_PREV &&
                    htLex(prevNorm).any { it.pos == "noun" || it.pos == "adj" } &&
                    nextNorm !in YO_NOT_DET_NEXT)
        if (isDet) {
            return buildHtEntry(
                surface = raw,
                lemma = "yo",
                pos = "det",
                shortGloss = "the (plural yo!)",
                senses = listOf("postposed definite plural determiner yo"),
                cards = cardsForIds("ht:det:plural_yo"),
                subpos = "def.pl (yo)",
                features = mapOf("def" to "def", "num" to "pl"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote =
                            "Postposed plural definite determiner “yo” marks both ‘the’ and plural!",
                        extraConcepts =
                            listOf("ht:postposed_det_allomorphy", "core:plural", "core:definite"),
                    ),
            )
        }
        return buildHtEntry(
            surface = raw,
            lemma = "yo",
            pos = "pron",
            shortGloss = "they / them / their",
            senses = listOf("3rd-person plural pronoun yo"),
            cards = cardsForIds("ht:pron:five"),
            subpos = "3pl",
            features = mapOf("per" to "3", "num" to "pl"),
            meta =
                V2NotesConcepts(
                    usageNotes = unote,
                    extraConcepts = listOf("ht:pronoun_clitics_poss"),
                ),
        )
    }

    private fun buildTmaEntry(raw: String, spec: HtTmaSpec): UniversalEntry {
        val unote = htLex(spec.lemma).firstOrNull()?.usageNotes.orEmpty()
        return buildHtEntry(
            surface = raw,
            lemma = spec.lemma,
            pos = "aux",
            shortGloss = spec.label.take(18),
            senses = listOf("Haitian Creole preverbal TMA particle (${spec.label})"),
            cards = cardsForIds(spec.cardId),
            subpos = spec.label,
            features = spec.features,
            meta =
                V2NotesConcepts(
                    usageNotes = unote,
                    extraConcepts = listOf("ht:tma_preverbal_chains"),
                ),
        )
    }

    private fun buildPronEntry(raw: String, spec: HtPronSpec): UniversalEntry {
        val unote = htLex(spec.lemma).firstOrNull()?.usageNotes.orEmpty()
        return buildHtEntry(
            surface = raw,
            lemma = spec.lemma,
            pos = "pron",
            shortGloss = spec.gloss.take(18),
            senses = listOf(spec.gloss),
            cards = cardsForIds("ht:pron:five"),
            subpos = if (!spec.features["clitic"].isNullOrEmpty()) "clitic" else "pron.",
            features = spec.features,
            meta =
                V2NotesConcepts(
                    usageNotes = unote,
                    extraConcepts = listOf("ht:pronoun_clitics_poss"),
                ),
        )
    }

    private fun buildClosedEntry(raw: String, spec: HtClosedSpec): UniversalEntry {
        val unote = htLex(foldHt(spec.lemma)).firstOrNull()?.usageNotes.orEmpty()
        return buildHtEntry(
            surface = raw,
            lemma = spec.lemma,
            pos = spec.pos,
            shortGloss = spec.gloss,
            senses = listOf(spec.gloss),
            cards = cardsForIds(spec.cardIds),
            subpos = spec.features["copula"].orEmpty(),
            features = spec.features,
            meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
        )
    }

    private fun analyzeFallbackHt(raw: String, norm: String): UniversalEntry? {
        if (norm.length >= 6 && PRODUCTIVE_SUFS.any(norm::endsWith)) {
            val isNoun = norm.endsWith("syon") || norm in MAN_NOUNS
            val pOut = if (isNoun) "noun" else "adv"
            val cid = if (isNoun) "ht:pos:noun" else "ht:pos:adv"
            return buildHtEntry(
                surface = raw,
                lemma = norm,
                pos = pOut,
                shortGloss = norm.take(18),
                senses = listOf("Haitian Creole $pOut ($norm)"),
                cards = cardsForIds(cid),
            )
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildHtEntry(
                surface = raw,
                lemma = raw,
                pos = "propn",
                shortGloss = raw.take(18),
                senses = listOf("proper noun ($raw)"),
                cards = cardsForIds("ht:pos:noun"),
                subpos = "name",
            )
        }
        return null
    }

    companion object {
        private val DET_ALLOMORPHS = setOf("la", "a", "an", "lan")
        private val PRON_BEFORE_FUT_A =
            setOf("m", "w", "l", "n", "y", "mwen", "ou", "li", "nou", "yo")
        private val PREV_BEFORE_ADV_LA = setOf("te", "se", "t", "ap", "pa")
        private val ALLOMORPH_NOTES =
            mapOf(
                "la" to "after oral consonant (liv la, kay la)",
                "a" to "after oral vowel (kafe a, peyi a, sa a)",
                "an" to "after nasal vowel (tan an, maten an, chen an)",
                "lan" to "after nasal syllable (chanm lan)",
            )
        private val NOMINAL_PREV_EXACT =
            setOf(
                "sa",
                "isit",
                "kounye",
                "jodi",
                "lòt",
                "mwen",
                "m",
                "ou",
                "w",
                "li",
                "l",
                "nou",
                "n",
            )
        private val NON_NOMINAL_PREV =
            setOf("pa", "p", "epi", "men", "ki", "èske", "se", "pou", "ak", "avèk", "sou", "anba")
        private val NOMINAL_PREV_POS = setOf("noun", "adj", "propn", "verb")
        private val NOT_NASAL_DET_PREV =
            setOf("anvan", "san", "men", "konbyen", "kouman", "kijan", "non", "yon")
        private val NEXT_NP_STARTERS =
            setOf("yon", "tout", "chak", "lòt", "bèl", "bon", "gwo", "ti", "nouvo")
        private val NEXT_NOT_NP =
            setOf(
                "la",
                "a",
                "an",
                "lan",
                "nan",
                "yo",
                "epi",
                "men",
                "ak",
                "avèk",
                "ki",
                "kote",
                "lè",
                "paske",
                "pou",
                "sou",
                "devan",
                "te",
                "ap",
                "pral",
                "ta",
                "pa",
            )
        private val YO_DET_PREV_PRON = setOf("mwen", "m", "ou", "w", "li", "l", "nou", "n", "sa")
        private val YO_NOT_DET_PREV =
            setOf("epi", "e", "men", "paske", "lè", "si", "ke", "pou", "ak", "avèk", "sou", "nan")
        private val YO_NOT_DET_NEXT = setOf("ale", "vini", "t", "te", "ap", "pral", "ta", "pa")
        private val FB_CARD_MAP =
            mapOf(
                "verb" to "ht:verb:bare_serial",
                "noun" to "ht:pos:noun",
                "propn" to "ht:pos:noun",
                "adj" to "ht:pos:adj",
                "adv" to "ht:pos:adv",
                "prep" to "ht:prep:core",
                "conj" to "ht:conj:core",
                "conj_sub" to "ht:conj:core",
                "pron" to "ht:pron:five",
                "det" to "ht:det:yon_dem",
                "num" to "ht:pos:noun",
                "intj" to "ht:pos:adv",
            )
        private val PRODUCTIVE_SUFS = listOf("asyon", "isyon", "syon", "man")
        private val MAN_NOUNS = setOf("presantiman", "santiman", "mouvman", "gouvènman")
    }
}
