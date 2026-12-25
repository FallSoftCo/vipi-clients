package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.EtGrammarRules.CLOSED_ET
import co.fallsoft.vipi.immersion.EtGrammarRules.ET_CASE_SUFS
import co.fallsoft.vipi.immersion.EtGrammarRules.ET_VERB_SUFS
import co.fallsoft.vipi.immersion.EtGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.EtGrammarRules.TOKEN_RE_ET
import co.fallsoft.vipi.immersion.EtGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.EtGrammarRules.foldEt
import co.fallsoft.vipi.immersion.EtGrammarRules.humanEtFeats
import co.fallsoft.vipi.immersion.EtGrammarRules.restoreGenStemEt
import java.io.File

/** Offline Estonian (`et`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class EtGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("et", dbFile))

    private fun etLex(norm: String): List<GrammarLexRow> = queryLexWave5(norm)

    private fun etInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 14)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_ET) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        v.isNotEmpty() && v[0].isDigit() && v.none(Char::isLetter) -> "num_tok"
                        v.any(Char::isLetter) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        var prevWordNorm = ""
        for (piece in rawPieces) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> {
                    tokens += buildNumberToken(piece, piece.raw, "et:pos:adj_adv_num")
                    prevWordNorm = piece.raw
                }
                else -> {
                    val norm = foldEt(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val sentStart = isSentenceStart(tokens, SENT_END_PUNCTS)
                    val prim = analyzeWord(piece.raw, prevWordNorm, sentStart)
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
                    prevWordNorm = norm
                }
            }
        }

        val folded = foldEt(text)
        val phrases = matchPhrases(tokJoined = "", rawJoined = folded, rawSubstringMatch = true)
        val wToks = tokens.filter { it.kind == "word" && it.primary != null }
        val constructions = detectConstructions(wToks)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCards(cards: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (cards.isNotEmpty()) return cards
        val cid = FALLBACK_CARDS[pos] ?: "et:pos:noun"
        support.cards[cid]?.let {
            return listOf(it)
        }
        return support.cards.values.take(1)
    }

    private fun prim(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cardIds: List<String>,
        reading: String = "",
        subpos: String = "",
        morphemes: List<MorphemePiece>? = null,
        features: Map<String, String> = emptyMap(),
        meta: V2NotesConcepts = V2NotesConcepts(),
    ): UniversalEntry {
        val resolvedCards = enrichCards(cardsForIds(cardIds), pos)
        val effMeta =
            if (meta.extraNote.isEmpty() && meta.usageNotes.isNotEmpty()) {
                meta.copy(extraNote = meta.usageNotes)
            } else {
                meta
            }
        return buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = senses.take(3).ifEmpty { listOf(shortGloss) },
                cards = resolvedCards,
                reading = reading,
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                paradigm =
                    if (pos == "verb" || pos == "aux") mapOf("dict" to lemma) else emptyMap(),
                meta = effMeta,
            )
        )
    }

    private fun lookupCoreEt(raw: String, norm: String): UniversalEntry? {
        CLOSED_ET[norm]?.let { cl ->
            val un = firstUsageNote(etLex(cl.lemma)).ifEmpty { firstUsageNote(etLex(norm)) }
            val fd = LinkedHashMap<String, String>()
            if (norm in CLOSED_NEG_WORDS) fd["neg"] = "yes"
            if (norm == "olevat") fd["mood"] = "quot"
            val exc =
                when {
                    fd["neg"] != null -> listOf("et:negation_ei")
                    fd["mood"] == "quot" -> listOf("et:compounds_quotative")
                    else -> emptyList()
                }
            return prim(
                surface = raw,
                lemma = cl.lemma,
                pos = cl.pos,
                shortGloss = cl.shortGloss,
                senses = listOf(cl.shortGloss),
                cardIds = listOf(cl.cardId),
                features = fd,
                meta = V2NotesConcepts(usageNotes = un, extraConcepts = exc),
            )
        }
        val lex = etLex(norm)
        val infl = etInfl(norm)
        if (lex.isNotEmpty() && (infl.isEmpty() || lex[0].freqRank <= 10_000)) {
            val b = lex[0]
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = emptyList(),
                reading = b.reading,
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        if (infl.isNotEmpty()) return buildInflEntryEt(raw, norm, infl)
        if (lex.isNotEmpty()) {
            val b = lex[0]
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = emptyList(),
                reading = b.reading,
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        return null
    }

    private fun buildInflEntryEt(
        raw: String,
        norm: String,
        infl: List<GrammarInflRow>,
    ): UniversalEntry {
        val best =
            infl.minWithOrNull(
                compareBy(
                    { if (it.pos == "verb" && it.lemma.endsWith("ma")) 0 else 1 },
                    { it.lemma.length },
                )
            ) ?: infl[0]
        val lemAll = etLex(foldEt(best.lemma))
        val base = lemAll.firstOrNull { it.pos == best.pos } ?: lemAll.firstOrNull()
        val fr = humanEtFeats(best.features)
        val short = base?.shortGloss ?: best.lemma
        val morphLabel = if (fr.label.isNotEmpty()) "$short (${fr.label})" else short
        val reading = if (base != null && foldEt(base.surf) == norm) base.reading else ""
        return prim(
            surface = raw,
            lemma = best.lemma,
            pos = best.pos,
            shortGloss = short,
            senses = base?.let { splitSenses(it.senses) } ?: listOf(best.lemma),
            cardIds = fr.cardIds,
            reading = reading,
            subpos = fr.label,
            morphemes = listOf(MorphemePiece(raw, morphLabel, best.pos)),
            features = fr.features,
            meta =
                V2NotesConcepts(
                    usageNotes = base?.usageNotes.orEmpty(),
                    extraConcepts =
                        if ("case" in fr.features) listOf("et:cases_14") else emptyList(),
                ),
        )
    }

    private fun peelNominalEt(
        raw: String,
        norm: String,
        outerM: List<MorphemePiece>,
        outerCids: List<String>,
    ): UniversalEntry? {
        for ((candSt, isGrad) in restoreGenStemEt(norm)) {
            if (candSt == norm) continue
            val b = etLex(candSt).firstOrNull { it.pos in BARE_NOMINAL_POS } ?: continue
            val gradNote = if (isGrad) " · gradated" else ""
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = listOf("et:c:nom_gen") + outerCids,
                reading = b.reading,
                subpos = "gen / short ill.",
                morphemes =
                    listOf(MorphemePiece(norm, "${b.shortGloss} (gen./ill.)", b.pos)) + outerM,
                features = mapOf("case" to "gen"),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = "${b.lemma} (genitive / short Q3 illative stem)$gradNote",
                        extraConcepts = listOf("et:cases_14", "et:gradation_3lengths"),
                    ),
            )
        }
        for (rule in ET_CASE_SUFS) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 2) continue
            val stRaw = norm.dropLast(rule.suffix.length)
            matchCaseStemEt(raw, stRaw, rule, outerM, outerCids)?.let {
                return it
            }
        }
        return null
    }

    private fun matchCaseStemEt(
        raw: String,
        stRaw: String,
        rule: EtCaseRule,
        outerM: List<MorphemePiece>,
        outerCids: List<String>,
    ): UniversalEntry? {
        for ((candSt, isGrad) in restoreGenStemEt(stRaw)) {
            val b = etLex(candSt).firstOrNull { it.pos in CASE_NOMINAL_POS } ?: continue
            val morphs =
                listOf(
                    MorphemePiece(stRaw, b.shortGloss, b.pos),
                    MorphemePiece(rule.suffix, rule.gloss, "case"),
                ) + outerM
            val gradNote = if (isGrad) " · gradated" else ""
            val exc =
                if (isGrad) listOf("et:cases_14", "et:gradation_3lengths")
                else listOf("et:cases_14")
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = listOf(rule.cardId) + outerCids,
                reading = b.reading,
                subpos = rule.code,
                morphemes = morphs,
                features = mapOf("case" to rule.code.substringBefore('_')),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = "${b.lemma} + -${rule.suffix} (${rule.gloss})$gradNote",
                        extraConcepts = exc,
                    ),
            )
        }
        return null
    }

    private fun peelVerbEt(
        raw: String,
        norm: String,
        outerM: List<MorphemePiece>,
        outerCids: List<String>,
    ): UniversalEntry? {
        for (rule in ET_VERB_SUFS) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 2) continue
            val st = norm.dropLast(rule.suffix.length)
            matchVerbStemEt(raw, st, rule, outerM, outerCids)?.let {
                return it
            }
        }
        return null
    }

    private fun matchVerbStemEt(
        raw: String,
        st: String,
        rule: EtVerbSufRule,
        outerM: List<MorphemePiece>,
        outerCids: List<String>,
    ): UniversalEntry? {
        for ((candSt, isGrad) in restoreGenStemEt(st)) {
            val probes =
                listOf(candSt + "ma", st + "ma", candSt + "ama", candSt + "ima", candSt + "ema")
            val b =
                probes.firstNotNullOfOrNull { p ->
                    etLex(p).firstOrNull { it.pos == "verb" || it.pos == "aux" }
                } ?: continue
            val morphs =
                listOf(
                    MorphemePiece(st, b.shortGloss, "stem"),
                    MorphemePiece(rule.suffix, rule.gloss, "suffix"),
                ) + outerM
            val exc =
                if (isGrad) listOf("et:ma_vs_da_infinitive", "et:gradation_3lengths")
                else listOf("et:ma_vs_da_infinitive")
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = listOf(rule.cardId) + outerCids,
                reading = b.reading,
                subpos = rule.gloss,
                morphemes = morphs,
                features = LinkedHashMap(rule.features),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = "${b.lemma} + -${rule.suffix} (${rule.gloss})",
                        extraConcepts = exc,
                    ),
            )
        }
        return null
    }

    private fun splitCompoundEt(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 7) return null
        for (idx in (norm.length - 3) downTo 3) {
            val left = norm.substring(0, idx)
            val right = norm.substring(idx)
            val lCands = listOf(left) + restoreGenStemEt(left).map { it.first }
            val lHit =
                lCands.firstNotNullOfOrNull { lc ->
                    etLex(lc).firstOrNull { it.pos in BARE_NOMINAL_POS }
                } ?: continue
            val rHit =
                lookupCoreEt(right, right) ?: peelNominalEt(right, right, emptyList(), emptyList())
            if (rHit != null && rHit.pos in COMP_RIGHT_POS) {
                val compLem = left + rHit.lemma
                val morphs = listOf(MorphemePiece(left, lHit.shortGloss, lHit.pos)) + rHit.morphemes
                val cids = rHit.cards.map { it.cardId }.ifEmpty { listOf("et:pos:noun") }
                return prim(
                    surface = raw,
                    lemma = compLem,
                    pos = rHit.pos,
                    shortGloss = "${lHit.shortGloss} + ${rHit.shortGloss}".take(24),
                    senses =
                        listOf(
                            "compound liitsõna: ${lHit.lemma} (${lHit.shortGloss}) + ${rHit.lemma} (${rHit.shortGloss})"
                        ),
                    cardIds = cids,
                    subpos = rHit.subpos.ifEmpty { "compound" },
                    morphemes = morphs,
                    features = rHit.features,
                    meta =
                        V2NotesConcepts(
                            extraNote = "Compound liitsõna: ${lHit.lemma} + ${rHit.lemma}",
                            extraConcepts = listOf("et:compounds_quotative"),
                        ),
                )
            }
        }
        return null
    }

    private fun peelGiKiClitic(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 4 || (!norm.endsWith("gi") && !norm.endsWith("ki"))) return null
        val esuf = norm.takeLast(2)
        val baseN = norm.dropLast(2)
        val em = listOf(MorphemePiece(esuf, "also / even", "clitic"))
        val bhit =
            lookupCoreEt(baseN, baseN)
                ?: peelNominalEt(raw, baseN, em, listOf("et:s:clitic_gi_ki"))
                ?: peelVerbEt(raw, baseN, em, listOf("et:s:clitic_gi_ki"))
                ?: return null
        val newMorphs =
            if (bhit.morphemes.lastOrNull()?.form != esuf) bhit.morphemes + em else bhit.morphemes
        val newCards = bhit.cards.toMutableList()
        val clCard = support.cards["et:s:clitic_gi_ki"]
        if (clCard != null && newCards.none { it.cardId == "et:s:clitic_gi_ki" }) newCards += clCard
        val newFeats = LinkedHashMap(bhit.features)
        newFeats["clitic"] = esuf
        return bhit.copy(
            surface = raw,
            morphemes = newMorphs,
            cards = newCards,
            features = newFeats,
        )
    }

    private fun analyzeWord(raw: String, prevNorm: String, isSentStart: Boolean): UniversalEntry? {
        val norm = foldEt(raw)
        if (norm == "ära" && !isSentStart) {
            return prim(
                surface = raw,
                lemma = "ära",
                pos = "adv",
                shortGloss = "away / completely done",
                senses = listOf("telic completion adverb ('done / away')"),
                cardIds = listOf("et:pos:postp_part"),
                meta = V2NotesConcepts(usageNotes = firstUsageNote(etLex("ära"))),
            )
        }
        lookupCoreEt(raw, norm)?.let {
            return it
        }
        peelGiKiClitic(raw, norm)?.let {
            return it
        }
        if (prevNorm == "ei" || prevNorm == "ära") {
            for (probe in listOf(norm + "ma", norm + "da")) {
                val b = etLex(probe).firstOrNull { it.pos == "verb" } ?: continue
                return prim(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses),
                    cardIds = listOf("et:v:neg_pole"),
                    subpos = "connegative",
                    features = mapOf("neg" to "conneg"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraConcepts = listOf("et:negation_ei"),
                        ),
                )
            }
        }
        peelNominalEt(raw, norm, emptyList(), emptyList())?.let {
            return it
        }
        peelVerbEt(raw, norm, emptyList(), emptyList())?.let {
            return it
        }
        splitCompoundEt(raw, norm)?.let {
            return it
        }
        if (raw.any(Char::isDigit)) {
            return prim(
                raw,
                raw,
                "num",
                raw,
                listOf("number $raw"),
                listOf("et:pos:adj_adv_num"),
                subpos = "digits",
            )
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return prim(
                raw,
                raw,
                "propn",
                raw,
                listOf("proper noun ($raw)"),
                listOf("et:pos:noun"),
                subpos = "name",
            )
        }
        return null
    }

    companion object {
        private val SENT_END_PUNCTS = setOf(".", "!", "?")
        private val CLOSED_NEG_WORDS = setOf("ei", "pole", "polnud", "poleks", "ära", "ärge")
        private val FALLBACK_CARDS =
            mapOf(
                "noun" to "et:pos:noun",
                "propn" to "et:pos:noun",
                "adj" to "et:pos:adj_adv_num",
                "num" to "et:pos:adj_adv_num",
                "verb" to "et:v:pres_past",
                "aux" to "et:v:pres_past",
                "pron" to "et:pos:pron",
                "det" to "et:pos:pron",
                "prep" to "et:pos:postp_part",
                "conj" to "et:pos:conj_q",
                "conj_sub" to "et:pos:conj_q",
                "adv" to "et:pos:adj_adv_num",
                "part" to "et:pos:postp_part",
                "intj" to "et:pos:conj_q",
            )
        private val BARE_NOMINAL_POS = setOf("noun", "propn", "adj", "num")
        private val CASE_NOMINAL_POS = setOf("noun", "propn", "adj", "pron", "num")
        private val COMP_RIGHT_POS = setOf("noun", "adj", "propn")
    }
}
