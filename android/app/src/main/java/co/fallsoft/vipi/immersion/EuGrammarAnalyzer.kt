package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.EuGrammarRules.CLOSED_EXACT_EU
import co.fallsoft.vipi.immersion.EuGrammarRules.EU_ATTRIBUTION
import co.fallsoft.vipi.immersion.EuGrammarRules.EU_CASE_SUFFIXES
import co.fallsoft.vipi.immersion.EuGrammarRules.EU_POLYPERSONAL_AUX
import co.fallsoft.vipi.immersion.EuGrammarRules.EU_SYNTHETIC_VERBS
import co.fallsoft.vipi.immersion.EuGrammarRules.EU_WORD_RE
import co.fallsoft.vipi.immersion.EuGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.EuGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.EuGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.EuGrammarRules.TOKEN_RE_EU
import co.fallsoft.vipi.immersion.EuGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.EuGrammarRules.foldEu
import java.io.File
import java.util.Locale

/**
 * Offline Basque / Euskara (`eu`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
 */
internal class EuGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = EU_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("eu", dbFile))

    private fun euLex(norm: String): List<GrammarLexRow> = queryLexWave6(norm, closedFreqCap = 0)

    private fun euInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 15)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_EU) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        NUM_RE.matches(v) -> "num_tok"
                        LETTER_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }

        val hasTransAux = detectTransitiveAux(rawPieces)
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for (piece in rawPieces) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "eu:pos:noun")
                else -> {
                    val norm = foldEu(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim =
                        analyzeWord(piece.raw, hasTransAux = hasTransAux)
                            ?: rm?.let { buildRegFallback(piece.raw, it) }
                    tokens +=
                        UniversalToken(
                            kind = "word",
                            raw = piece.raw,
                            startUtf16 = piece.startUtf16,
                            endUtf16 = piece.endUtf16,
                            resolved = prim != null,
                            chatNotes = if (rm != null) listOf(rm.note) else emptyList(),
                            primary = prim,
                        )
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldEu(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined = tokJoined)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun detectTransitiveAux(rawPieces: List<V2RawPiece>): Boolean {
        for (piece in rawPieces) {
            if (piece.kind != "word") continue
            val w = foldEu(piece.raw)
            val aux = EU_POLYPERSONAL_AUX[w]
            if (aux != null && "Nork" in aux.systemTag) return true
            val syn = EU_SYNTHETIC_VERBS[w]
            if (syn != null && "nork" in syn.features) return true
            if (w.startsWith("ba") && w.length >= 4) {
                val baSyn = EU_SYNTHETIC_VERBS[w.substring(2)]
                if (baSyn != null && "nork" in baSyn.features) return true
            }
        }
        return false
    }

    private fun enrichCardsEu(cards: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (cards.isNotEmpty()) return cards
        val cid = FALLBACK_CARDS[pos] ?: "eu:pos:noun"
        return support.cards[cid]?.let(::listOf) ?: emptyList()
    }

    private fun buildEuEntry(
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
    ): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = senses,
                cards = cards,
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                meta = meta.copy(conceptPos = meta.conceptPos ?: if (pos == "aux") "verb" else pos),
            )
        )

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        return buildEuEntry(
            surface = raw,
            lemma = rm.stdEquiv.substringBefore(" / "),
            pos = "intj",
            shortGloss = rm.stdEquiv.take(18),
            senses = listOf(rm.note),
            cards = cardsForIds("eu:pos:adj_adv"),
            subpos = vLow,
            features = mapOf("register" to vLow),
            meta = V2NotesConcepts(extraNote = rm.note),
        )
    }

    private fun peelAspectVerbEu(raw: String, norm: String): UniversalEntry? {
        for (fsuf in FUTURE_SUFS) {
            if (!norm.endsWith(fsuf) || norm.length < 5) continue
            val b = euLex(norm.dropLast(2)).firstOrNull { it.pos == "verb" } ?: continue
            val stemRaw = raw.dropLast(minOf(2, raw.length))
            return buildEuEntry(
                surface = raw,
                lemma = b.lemma,
                pos = "verb",
                shortGloss = "will ${b.shortGloss}".take(18),
                senses = listOf("future participle (-$fsuf) of ${b.lemma} (${b.shortGloss})"),
                cards = cardsForIds("eu:asp:periphrastic"),
                subpos = "fut. -$fsuf",
                morphemes =
                    listOf(
                        MorphemePiece(stemRaw, b.shortGloss, "verb"),
                        MorphemePiece("-$fsuf", "future", "suffix"),
                    ),
                features = mapOf("aspect" to "fut"),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraConcepts = listOf("eu:periphrastic_aspect"),
                    ),
            )
        }
        for ((isuf, restores) in IMPF_SUFS) {
            if (!norm.endsWith(isuf) || norm.length < isuf.length + 2) continue
            val st = norm.dropLast(isuf.length)
            for (rEnd in restores) {
                val b = euLex(st + rEnd).firstOrNull { it.pos == "verb" } ?: continue
                val stemRaw = raw.dropLast(minOf(isuf.length, raw.length))
                return buildEuEntry(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses =
                        listOf("imperfective/habitual (-$isuf) of ${b.lemma} (${b.shortGloss})"),
                    cards = cardsForIds("eu:asp:periphrastic"),
                    subpos = "impf. -$isuf",
                    morphemes =
                        listOf(
                            MorphemePiece(stemRaw, b.shortGloss, "verb"),
                            MorphemePiece("-$isuf", "imperfective", "suffix"),
                        ),
                    features = mapOf("aspect" to "impf"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraConcepts = listOf("eu:periphrastic_aspect"),
                        ),
                )
            }
        }
        return null
    }

    private fun peelDeclensionEu(
        raw: String,
        norm: String,
        hasTransAux: Boolean,
    ): UniversalEntry? {
        if (norm.length < 3) return null
        for (rule in EU_CASE_SUFFIXES) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length + 1) continue
            val st = norm.dropLast(rule.suffix.length)
            val cands = mutableListOf(st, st + "a")
            if (st.endsWith("r") && st.length >= 4) cands += st.dropLast(1)
            for (cand in cands) {
                val lr = euLex(cand).filter { it.pos in DECL_POS }
                if (lr.isEmpty() && raw.isNotEmpty() && raw[0].isUpperCase() && cand.length >= 3) {
                    buildPropnDeclEntry(raw, st, rule, hasTransAux)?.let {
                        return it
                    }
                    continue
                }
                if (lr.isNotEmpty()) {
                    return buildLexDeclEntry(raw, rule, lr[0], hasTransAux)
                }
            }
        }
        return null
    }

    private fun buildPropnDeclEntry(
        raw: String,
        st: String,
        rule: EuCaseSuffixRule,
        hasTransAux: Boolean,
    ): UniversalEntry? {
        val rawPre = raw.take(minOf(st.length, raw.length))
        val pLem = rawPre + if (rawPre.lowercase(Locale.ROOT) == "bilb") "o" else ""
        if (pLem.isEmpty()) return null
        val lrP = euLex(pLem.lowercase(Locale.ROOT))
        val bLem = lrP.firstOrNull()?.lemma ?: rawPre
        val bGl = lrP.firstOrNull()?.shortGloss ?: bLem
        val feats = LinkedHashMap(rule.features)
        if (feats["case"] == "erg_or_pl") feats["case"] = if (hasTransAux) "erg" else "abs"
        val stemRaw = raw.dropLast(minOf(rule.suffix.length, raw.length))
        return buildEuEntry(
            surface = raw,
            lemma = bLem,
            pos = "propn",
            shortGloss = bGl.take(18),
            senses = listOf("${rule.label} of $bLem"),
            cards = cardsForIds(rule.cardId),
            subpos = rule.label,
            morphemes =
                listOf(
                    MorphemePiece(stemRaw, bGl, "propn"),
                    MorphemePiece("-${rule.suffix}", rule.label, "case"),
                ),
            features = feats,
            meta = V2NotesConcepts(extraConcepts = listOf("eu:agglutinative_cases")),
        )
    }

    private fun buildLexDeclEntry(
        raw: String,
        rule: EuCaseSuffixRule,
        b: GrammarLexRow,
        hasTransAux: Boolean,
    ): UniversalEntry {
        val feats = LinkedHashMap(rule.features)
        var cardUse = rule.cardId
        var lblUse = rule.label
        if (feats["case"] == "erg_or_pl") {
            if (hasTransAux) {
                feats["case"] = "erg"
                feats["num"] = "sg"
                cardUse = "eu:case:ERG"
                lblUse = "the (erg.sg. -ak)"
            } else {
                feats["case"] = "abs"
                feats["num"] = "pl"
                cardUse = "eu:det:postposed_a"
                lblUse = "the ~s (abs.pl. -ak)"
            }
        }
        val cids = mutableListOf(cardUse)
        if (feats["def"] == "def" && cardUse != "eu:det:postposed_a") cids += "eu:det:postposed_a"
        val exc = mutableListOf("eu:agglutinative_cases")
        if (feats["case"] == "erg" || feats["case"] == "abs") exc += "eu:ergative_absolutive"
        if (feats["def"] == "def") exc += "eu:postposed_article_a_ak"
        val stemRaw = raw.dropLast(minOf(rule.suffix.length, raw.length))
        return buildEuEntry(
            surface = raw,
            lemma = b.lemma,
            pos = b.pos,
            shortGloss = b.shortGloss,
            senses = listOf("$lblUse of ${b.lemma} (${b.shortGloss})"),
            cards = cardsForIds(cids),
            subpos = lblUse,
            morphemes =
                listOf(
                    MorphemePiece(stemRaw, b.shortGloss, b.pos),
                    MorphemePiece("-${rule.suffix}", lblUse, "suffix"),
                ),
            features = feats,
            meta = V2NotesConcepts(usageNotes = b.usageNotes, extraConcepts = exc),
        )
    }

    private fun analyzeWord(raw: String, hasTransAux: Boolean): UniversalEntry? {
        val norm = foldEu(raw)
        analyzeCoreClosedEu(raw, norm)?.let {
            return it
        }
        val lex = euLex(norm)
        if (lex.isNotEmpty() && foldEu(lex[0].lemma) == norm) {
            val b = lex[0]
            return buildEuEntry(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cards = enrichCardsEu(emptyList(), b.pos),
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        peelAspectVerbEu(raw, norm)?.let {
            return it
        }
        peelDeclensionEu(raw, norm, hasTransAux)?.let {
            return it
        }
        return analyzeFallbackEu(raw, norm, lex)
    }

    private fun analyzeCoreClosedEu(raw: String, norm: String): UniversalEntry? {
        EU_POLYPERSONAL_AUX[norm]?.let { aux ->
            val unote = euLex(aux.lemma).firstOrNull()?.usageNotes.orEmpty()
            return buildEuEntry(
                surface = raw,
                lemma = aux.lemma,
                pos = "aux",
                shortGloss = aux.gloss.take(18),
                senses = listOf("${aux.systemTag} polypersonal auxiliary (${aux.gloss})"),
                cards = cardsForIds(aux.cardId),
                subpos = aux.systemTag,
                features = aux.features,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = "Basque ${aux.systemTag} auxiliary: ${aux.gloss}.",
                        extraConcepts =
                            listOf("eu:polypersonal_aux_nor_nori_nork", "eu:ergative_absolutive"),
                    ),
            )
        }
        if (norm.startsWith("ba") && norm.length >= 4) {
            analyzeBaPrefix(raw, norm.substring(2))?.let {
                return it
            }
        }
        EU_SYNTHETIC_VERBS[norm]?.let { syn ->
            val unote = euLex(syn.lemma).firstOrNull()?.usageNotes.orEmpty()
            return buildEuEntry(
                surface = raw,
                lemma = syn.lemma,
                pos = "verb",
                shortGloss = syn.gloss.take(18),
                senses = listOf("synthetic form of ${syn.lemma} (${syn.gloss})"),
                cards = cardsForIds("eu:verb:synthetic"),
                subpos = "synthetic",
                features = syn.features,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraConcepts = listOf("eu:polypersonal_aux_nor_nori_nork"),
                    ),
            )
        }
        CLOSED_EXACT_EU[norm]?.let { cl ->
            val unote = euLex(cl.lemma).firstOrNull()?.usageNotes.orEmpty()
            val c = cl.features["case"]
            val exc =
                if (c == "erg" || c == "abs") listOf("eu:ergative_absolutive") else emptyList()
            return buildEuEntry(
                surface = raw,
                lemma = cl.lemma,
                pos = cl.pos,
                shortGloss = cl.gloss,
                senses = listOf(cl.gloss),
                cards = cardsForIds(cl.cardIds),
                subpos = c.orEmpty(),
                features = cl.features,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote, extraConcepts = exc),
            )
        }
        return null
    }

    private fun analyzeBaPrefix(raw: String, sub: String): UniversalEntry? {
        EU_SYNTHETIC_VERBS[sub]?.let { syn ->
            val unote = euLex(syn.lemma).firstOrNull()?.usageNotes.orEmpty()
            val feats = LinkedHashMap<String, String>()
            feats["prefix"] = "ba"
            feats.putAll(syn.features)
            return buildEuEntry(
                surface = raw,
                lemma = syn.lemma,
                pos = "verb",
                shortGloss = "${syn.gloss} (indeed/if)".take(18),
                senses = listOf("ba- + synthetic $sub (${syn.lemma}: ${syn.gloss})"),
                cards = cardsForIds("eu:verb:synthetic", "eu:neg:ez_ba"),
                subpos = "ba- + synth.",
                morphemes =
                    listOf(
                        MorphemePiece("ba-", "affirmative / if", "prefix"),
                        MorphemePiece(raw.drop(2), syn.gloss, "verb"),
                    ),
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraConcepts =
                            listOf("eu:polypersonal_aux_nor_nori_nork", "eu:periphrastic_aspect"),
                    ),
            )
        }
        EU_POLYPERSONAL_AUX[sub]?.let { aux ->
            val feats = LinkedHashMap<String, String>()
            feats["prefix"] = "ba"
            feats.putAll(aux.features)
            return buildEuEntry(
                surface = raw,
                lemma = aux.lemma,
                pos = "aux",
                shortGloss = "have / if (${aux.gloss})".take(18),
                senses = listOf("ba- + ${aux.systemTag} $sub (${aux.gloss})"),
                cards = cardsForIds(aux.cardId, "eu:neg:ez_ba"),
                subpos = "ba- ${aux.systemTag}",
                morphemes =
                    listOf(
                        MorphemePiece("ba-", "have / if", "prefix"),
                        MorphemePiece(raw.drop(2), aux.gloss, "aux"),
                    ),
                features = feats,
                meta = V2NotesConcepts(extraConcepts = listOf("eu:polypersonal_aux_nor_nori_nork")),
            )
        }
        return null
    }

    private fun analyzeFallbackEu(
        raw: String,
        norm: String,
        lex: List<GrammarLexRow>,
    ): UniversalEntry? {
        val infl = euInfl(norm)
        if (infl.isNotEmpty()) {
            val row = infl[0]
            val b = euLex(foldEu(row.lemma)).firstOrNull()
            val cid =
                when {
                    "ERG" in row.features -> "eu:case:ERG"
                    "DAT" in row.features -> "eu:case:DAT"
                    row.pos == "verb" -> "eu:asp:periphrastic"
                    else -> "eu:det:postposed_a"
                }
            return buildEuEntry(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = b?.shortGloss ?: row.lemma,
                senses = listOf("inflected form of ${row.lemma}"),
                cards = cardsForIds(cid),
                subpos = row.features.lowercase(Locale.ROOT),
                features = if ("ERG" in row.features) mapOf("case" to "erg") else emptyMap(),
            )
        }
        if (lex.isNotEmpty()) {
            val b = lex[0]
            return buildEuEntry(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cards = enrichCardsEu(emptyList(), b.pos),
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes),
            )
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildEuEntry(
                surface = raw,
                lemma = raw,
                pos = "propn",
                shortGloss = raw.take(18),
                senses = listOf("proper noun ($raw)"),
                cards = cardsForIds("eu:pos:noun"),
                subpos = "name",
            )
        }
        for ((degS, degL) in DEGREE_SUFS) {
            if (norm.endsWith(degS) && norm.length > degS.length + 1) {
                val st = norm.dropLast(degS.length)
                val b = euLex(st).firstOrNull()
                val bLem = b?.lemma ?: st
                val bGl = b?.shortGloss ?: st
                return buildEuEntry(
                    surface = raw,
                    lemma = bLem,
                    pos = "adj",
                    shortGloss = degL.replace("~", bGl).take(18),
                    senses = listOf("$degL of $bLem"),
                    cards = cardsForIds("eu:pos:adj_adv"),
                    subpos = degL,
                )
            }
        }
        if (EU_WORD_RE.matches(norm) && norm.length >= 2) {
            return if (norm.endsWith("tu") || norm.endsWith("du")) {
                buildEuEntry(
                    surface = raw,
                    lemma = norm,
                    pos = "verb",
                    shortGloss = norm.take(18),
                    senses = listOf("Basque participle ($norm)"),
                    cards = cardsForIds("eu:asp:periphrastic"),
                )
            } else {
                buildEuEntry(
                    surface = raw,
                    lemma = norm,
                    pos = "noun",
                    shortGloss = norm.take(18),
                    senses = listOf("Basque stem ($norm)"),
                    cards = cardsForIds("eu:pos:noun"),
                )
            }
        }
        return null
    }

    companion object {
        private val FALLBACK_CARDS =
            mapOf(
                "verb" to "eu:asp:periphrastic",
                "aux" to "eu:aux:NOR_izan",
                "noun" to "eu:pos:noun",
                "propn" to "eu:pos:noun",
                "adj" to "eu:pos:adj_adv",
                "adv" to "eu:pos:adj_adv",
                "pron" to "eu:pron:core",
                "det" to "eu:det:postposed_a",
                "conj" to "eu:conj:subord",
                "part" to "eu:part:modal_q",
                "intj" to "eu:pos:adj_adv",
                "num" to "eu:pos:noun",
            )
        private val FUTURE_SUFS = listOf("ko", "go")
        private val IMPF_SUFS =
            listOf(
                "tzen" to listOf("tu", "du", "i", ""),
                "ten" to listOf("i", "n", "tu", ""),
            )
        private val DECL_POS = setOf("noun", "adj", "propn", "pron")
        private val DEGREE_SUFS =
            listOf(
                "egiak" to "too ~ (pl.)",
                "egia" to "too ~ (sg.)",
                "egi" to "too ~",
                "agoak" to "more ~ (pl.)",
                "agoa" to "more ~ (sg.)",
                "ago" to "more ~",
            )
    }
}
