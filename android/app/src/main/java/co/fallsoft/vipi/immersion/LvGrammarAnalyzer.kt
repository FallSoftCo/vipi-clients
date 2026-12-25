package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.LvGrammarRules.CLOSED_LV
import co.fallsoft.vipi.immersion.LvGrammarRules.LV_NEG_CLOSED
import co.fallsoft.vipi.immersion.LvGrammarRules.LV_NOUN_ENDINGS
import co.fallsoft.vipi.immersion.LvGrammarRules.LV_QUOT_CLOSED
import co.fallsoft.vipi.immersion.LvGrammarRules.LV_UNPALATALIZE
import co.fallsoft.vipi.immersion.LvGrammarRules.LV_VERBAL_PREFIXES
import co.fallsoft.vipi.immersion.LvGrammarRules.LV_VERB_ENDINGS
import co.fallsoft.vipi.immersion.LvGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.LvGrammarRules.TOKEN_RE_LV
import co.fallsoft.vipi.immersion.LvGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.LvGrammarRules.foldLv
import co.fallsoft.vipi.immersion.LvGrammarRules.humanLvFeats
import java.io.File

/**
 * Offline Latvian (`lv`) 7-case, macron/palatalization, `jā-` debitive, `-ties` reflexive, and
 * `ne-/nav` grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
 */
internal class LvGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("lv", dbFile))

    private fun lvLex(norm: String): List<GrammarLexRow> = queryLexWave5(norm)

    private fun lvInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 14)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_LV) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        v[0].isDigit() && v.none(Char::isLetter) -> "num_tok"
                        v.any(Char::isLetter) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for (piece in rawPieces) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "lv:pos:adj_def")
                else -> {
                    val norm = foldLv(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim = analyzeWord(piece.raw)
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

        val folded = foldLv(text)
        val phrases =
            support.phrases
                .filter { it.pattern.isNotEmpty() && it.pattern in folded }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val wToks = tokens.filter { it.kind == "word" && it.primary != null }
        val constructions = detectConstructions(wToks)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCards(cards: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (cards.isNotEmpty()) return cards
        val cid = POS_FALLBACK_CARDS[pos] ?: "lv:c:nom_voc"
        return support.cards[cid]?.let(::listOf) ?: support.cards.values.take(1)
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
        val cleanSenses = senses.filter(String::isNotEmpty).take(3).ifEmpty { listOf(shortGloss) }
        val cards = enrichCards(cardsForIds(cardIds), pos)
        val paradigm = if (pos == "verb" || pos == "aux") mapOf("dict" to lemma) else emptyMap()
        return buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = cleanSenses,
                cards = cards,
                reading = reading,
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                paradigm = paradigm,
                meta = meta.copy(extraNote = meta.extraNote.ifEmpty { meta.usageNotes }),
            )
        )
    }

    private fun lookupCoreLv(raw: String, norm: String): UniversalEntry? {
        CLOSED_LV[norm]?.let { cl ->
            val un = firstUsageNote(lvLex(cl.lemma)).ifEmpty { firstUsageNote(lvLex(norm)) }
            val fd = LinkedHashMap<String, String>()
            if (norm in LV_NEG_CLOSED) fd["neg"] = "yes"
            if (norm == "jābūt") fd["mood"] = "deb"
            if (norm in LV_QUOT_CLOSED) fd["mood"] = "quot"
            return prim(
                surface = raw,
                lemma = cl.lemma,
                pos = cl.pos,
                shortGloss = cl.gloss,
                senses = listOf(cl.gloss),
                cardIds = listOf(cl.cardId),
                features = fd,
                meta = V2NotesConcepts(usageNotes = un),
            )
        }
        val lex = lvLex(norm)
        val infl = lvInfl(norm)
        if (lex.isNotEmpty() && (infl.isEmpty() || lex[0].freqRank <= 12000)) {
            val b = lex[0]
            val cids =
                if (b.pos == "verb" && norm.endsWith("ties")) listOf("lv:v:refl_neg")
                else emptyList()
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = cids,
                reading = b.reading,
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        if (infl.isNotEmpty()) return buildInflEntry(raw, norm, infl)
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

    private fun buildInflEntry(
        raw: String,
        norm: String,
        infl: List<GrammarInflRow>,
    ): UniversalEntry {
        val best =
            infl.minWith(compareBy({ r -> if (r.pos == "verb") 0 else 1 }, { r -> r.lemma.length }))
        val lemRows = lvLex(foldLv(best.lemma))
        val base = lemRows.firstOrNull { it.pos == best.pos } ?: lemRows.firstOrNull()
        val fr = humanLvFeats(best.features)
        val fd = LinkedHashMap(fr.features)
        val fcids = fr.cardIds.toMutableList()
        if (best.pos == "verb" && best.lemma.endsWith("ties")) {
            fd["refl"] = "yes"
            fcids += "lv:v:refl_neg"
        }
        val short = base?.shortGloss ?: best.lemma
        val senses = base?.let { splitSenses(it.senses) } ?: listOf(best.lemma)
        val reading = if (base != null && foldLv(base.surf) == norm) base.reading else ""
        val morphGloss = if (fr.label.isNotEmpty()) "$short (${fr.label})" else short
        return prim(
            surface = raw,
            lemma = best.lemma,
            pos = best.pos,
            shortGloss = short,
            senses = senses,
            cardIds = fcids,
            reading = reading,
            subpos = fr.label,
            morphemes = listOf(MorphemePiece(raw, morphGloss, best.pos)),
            features = fd,
            meta =
                V2NotesConcepts(
                    usageNotes = base?.usageNotes.orEmpty(),
                    extraConcepts = if ("case" in fd) listOf("lv:cases_7") else emptyList(),
                ),
        )
    }

    private fun tryBare3rdVerbLv(st: String): UniversalEntry? {
        val cands = mutableListOf(st)
        if ("ē" in st) cands += st.replaceFirst("ē", "i")
        if ("ie" in st) cands += st.replaceFirst("ie", "i")
        for (sc in cands) {
            for (infE in BARE_INF_ENDINGS) {
                val probe =
                    if (sc.endsWith("a") && infE != "āt") sc.dropLast(1) + infE else sc + infE
                val b = lvLex(probe).firstOrNull { it.pos == "verb" || it.pos == "aux" } ?: continue
                return prim(
                    surface = st,
                    lemma = b.lemma,
                    pos = b.pos,
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses),
                    cardIds = listOf("lv:v:pres_past_fut"),
                    meta = V2NotesConcepts(usageNotes = b.usageNotes),
                )
            }
        }
        return null
    }

    private fun matchBare3rdOrPrefixedVerbLv(vform: String): UniversalEntry? {
        tryBare3rdVerbLv(vform)?.let {
            return it
        }
        for (pfx in LV_VERBAL_PREFIXES) {
            if (!vform.startsWith(pfx) || vform.length - pfx.length < 3) continue
            val rest = vform.substring(pfx.length)
            val bhit = lookupCoreLv(rest, rest) ?: peelVerbLv(rest, rest) ?: tryBare3rdVerbLv(rest)
            if (bhit == null || (bhit.pos != "verb" && bhit.pos != "aux")) continue
            if (bhit.lemma.startsWith(pfx)) continue
            val fullLem = pfx + bhit.lemma
            val flRows = lvLex(foldLv(fullLem))
            val short = flRows.firstOrNull()?.shortGloss ?: bhit.shortGloss
            val senses = flRows.firstOrNull()?.let { splitSenses(it.senses) } ?: bhit.senses
            return prim(
                surface = vform,
                lemma = fullLem,
                pos = "verb",
                shortGloss = short,
                senses = senses,
                cardIds = bhit.cards.map { it.cardId },
                subpos = bhit.subpos,
                morphemes = listOf(MorphemePiece(pfx, "pfv. prefix", "prefix")) + bhit.morphemes,
                features = bhit.features,
                meta =
                    V2NotesConcepts(extraNote = "Prefixed verb $pfx- + ${bhit.lemma} → $fullLem."),
            )
        }
        return null
    }

    private fun peelDebitiveAndNegLv(raw: String, norm: String): UniversalEntry? {
        if (norm.startsWith("jā") && norm.length >= 5 && norm != "jā") {
            val v3 = norm.substring(2)
            val bhit =
                lookupCoreLv(v3, v3) ?: peelVerbLv(v3, v3) ?: matchBare3rdOrPrefixedVerbLv(v3)
            if (bhit != null && (bhit.pos == "verb" || bhit.pos == "aux")) {
                return prim(
                    surface = raw,
                    lemma = bhit.lemma,
                    pos = bhit.pos,
                    shortGloss = "must ${bhit.shortGloss}".take(22),
                    senses = bhit.senses,
                    cardIds = listOf("lv:v:debitive"),
                    subpos = "debitive (jā-)",
                    morphemes =
                        listOf(
                            MorphemePiece("jā", "must (debitive)", "prefix"),
                            MorphemePiece(v3, bhit.shortGloss, "verb"),
                        ),
                    features = mapOf("mood" to "deb"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Latvian debitive mood: jā- + 3rd-person (${bhit.lemma}) — experiencer takes DATIVE, object takes NOMINATIVE!",
                            extraConcepts = listOf("lv:debitive_ja"),
                        ),
                )
            }
        }
        if (norm.startsWith("ne") && norm.length >= 5) {
            val rest = norm.substring(2)
            val bhit =
                lookupCoreLv(rest, rest) ?: peelVerbLv(rest, rest) ?: peelNominalLv(rest, rest)
            if (bhit != null && bhit.pos in NEGABLE_POS) {
                val cids = listOf("lv:v:refl_neg") + bhit.cards.map { it.cardId }
                return prim(
                    surface = raw,
                    lemma = bhit.lemma,
                    pos = bhit.pos,
                    shortGloss = "not ${bhit.shortGloss}".take(22),
                    senses = bhit.senses,
                    cardIds = cids,
                    subpos = "neg ${bhit.subpos}".trim(),
                    morphemes = listOf(MorphemePiece("ne", "not", "prefix")) + bhit.morphemes,
                    features = bhit.features + ("neg" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Attached ne- negation on ${bhit.lemma}.",
                            extraConcepts = listOf("lv:reflexive_ies", "core:negation"),
                        ),
                )
            }
        }
        return null
    }

    private fun peelVerbLv(raw: String, norm: String): UniversalEntry? {
        for (rule in LV_VERB_ENDINGS) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 2) continue
            val st = norm.dropLast(rule.suffix.length)
            val stCands = buildVerbStemCandidates(st)
            for (sc in stCands) {
                for (rEnd in rule.restores) {
                    val match = resolveVerbStem(sc, rEnd) ?: continue
                    val (b, lemFinal) = match
                    val extraC =
                        when {
                            rule.features["mood"] in QUOT_COND_MOODS ->
                                listOf("lv:relative_mood_participles")
                            rule.features["refl"] != null -> listOf("lv:reflexive_ies")
                            else -> emptyList()
                        }
                    return prim(
                        surface = raw,
                        lemma = lemFinal,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = splitSenses(b.senses),
                        cardIds = listOf(rule.cardId),
                        reading = b.reading,
                        subpos = rule.gloss,
                        morphemes =
                            listOf(
                                MorphemePiece(st, b.shortGloss, "stem"),
                                MorphemePiece(rule.suffix, rule.gloss, "suffix"),
                            ),
                        features = rule.features,
                        meta =
                            V2NotesConcepts(
                                usageNotes = b.usageNotes,
                                extraNote = "$lemFinal (${rule.gloss})",
                                extraConcepts = extraC,
                            ),
                    )
                }
            }
        }
        return null
    }

    private fun buildVerbStemCandidates(st: String): List<String> {
        val out = mutableListOf(st)
        for ((pal, baseC) in LV_UNPALATALIZE) {
            if (st.endsWith(pal)) out += st.dropLast(pal.length) + baseC
        }
        if ("ie" in st) out += st.replaceFirst("ie", "i")
        if ("ē" in st) out += st.replaceFirst("ē", "i")
        return out
    }

    private fun resolveVerbStem(sc: String, rEnd: String): Pair<GrammarLexRow, String>? {
        val direct = lvLex(sc + rEnd).firstOrNull { it.pos == "verb" || it.pos == "aux" }
        if (direct != null) return direct to direct.lemma
        if (rEnd.endsWith("ties")) {
            val baseT = sc + rEnd.dropLast(3)
            val b = lvLex(baseT).firstOrNull { it.pos == "verb" || it.pos == "aux" }
            if (b != null) {
                val lemFinal = if (b.lemma.endsWith("t")) b.lemma + "ies" else b.lemma
                return b to lemFinal
            }
        }
        return null
    }

    private fun peelNominalLv(raw: String, norm: String): UniversalEntry? {
        if (norm.startsWith("vis") && "āk" in norm && norm.length >= 7) {
            val idx = norm.indexOf("āk")
            if (idx >= 3) {
                val adjSt = norm.substring(3, idx)
                for (ae in SUPERLATIVE_ADJ_ENDS) {
                    val b = lvLex(adjSt + ae).firstOrNull { it.pos == "adj" } ?: continue
                    return prim(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "adj",
                        shortGloss = "most ${b.shortGloss}".take(22),
                        senses = splitSenses(b.senses),
                        cardIds = listOf("lv:pos:adj_def"),
                        subpos = "superlative",
                        features = mapOf("def" to "yes"),
                    )
                }
            }
        }
        for (rule in LV_NOUN_ENDINGS) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 2) continue
            val st = norm.dropLast(rule.suffix.length)
            val stCands = mutableListOf(st)
            for ((pal, baseC) in LV_UNPALATALIZE) {
                if (st.endsWith(pal)) stCands += st.dropLast(pal.length) + baseC
            }
            for (sc in stCands) {
                val isPal = sc != st
                for (rEnd in rule.restores) {
                    val b = lvLex(sc + rEnd).firstOrNull { it.pos in NOMINAL_POS } ?: continue
                    val hasMacron = rule.suffix.any { it in "āēīū" }
                    val exc =
                        if (isPal || hasMacron) listOf("lv:cases_7", "lv:macrons_palatalization")
                        else listOf("lv:cases_7")
                    val feats = LinkedHashMap<String, String>()
                    feats["case"] = rule.caseCode.substringBefore('_')
                    if ("def" in rule.caseCode) feats["def"] = "yes"
                    val palNote = if (isPal) " · palatalized" else ""
                    return prim(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = splitSenses(b.senses),
                        cardIds = listOf(rule.cardId),
                        reading = b.reading,
                        subpos = rule.caseCode,
                        morphemes =
                            listOf(
                                MorphemePiece(st, b.shortGloss, b.pos),
                                MorphemePiece(rule.suffix, rule.gloss, "case"),
                            ),
                        features = feats,
                        meta =
                            V2NotesConcepts(
                                usageNotes = b.usageNotes,
                                extraNote = "${b.lemma} + -${rule.suffix} (${rule.gloss})$palNote",
                                extraConcepts = exc,
                            ),
                    )
                }
            }
        }
        return null
    }

    private fun analyzeWord(raw: String): UniversalEntry? {
        val norm = foldLv(raw)
        lookupCoreLv(raw, norm)?.let {
            return it
        }
        peelDebitiveAndNegLv(raw, norm)?.let {
            return it
        }
        peelNominalLv(raw, norm)?.let {
            return it
        }
        val vhit = peelVerbLv(raw, norm) ?: matchBare3rdOrPrefixedVerbLv(norm)
        if (vhit != null) return vhit.copy(surface = raw)
        if (norm.endsWith("i") && norm.length >= 5) {
            for (ae in ADV_ADJ_ENDS) {
                val b = lvLex(norm.dropLast(1) + ae).firstOrNull { it.pos == "adj" } ?: continue
                return prim(
                    surface = raw,
                    lemma = norm,
                    pos = "adv",
                    shortGloss = "${b.shortGloss} (-ly)".take(22),
                    senses = listOf("adverb from ${b.lemma}"),
                    cardIds = listOf("lv:pos:conj_q_adv"),
                    subpos = "-i",
                )
            }
        }
        if (raw.any(Char::isDigit)) {
            return prim(
                surface = raw,
                lemma = raw,
                pos = "num",
                shortGloss = raw,
                senses = listOf("number $raw"),
                cardIds = listOf("lv:pos:adj_def"),
                subpos = "digits",
            )
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return prim(
                surface = raw,
                lemma = raw,
                pos = "propn",
                shortGloss = raw,
                senses = listOf("proper noun ($raw)"),
                cardIds = listOf("lv:c:nom_voc"),
                subpos = "name",
            )
        }
        return null
    }

    companion object {
        private val POS_FALLBACK_CARDS: Map<String, String> =
            mapOf(
                "noun" to "lv:c:nom_voc",
                "propn" to "lv:c:nom_voc",
                "adj" to "lv:pos:adj_def",
                "num" to "lv:pos:adj_def",
                "verb" to "lv:v:pres_past_fut",
                "aux" to "lv:v:pres_past_fut",
                "pron" to "lv:pos:pron_det",
                "det" to "lv:pos:pron_det",
                "prep" to "lv:pos:prep",
                "conj" to "lv:pos:conj_q_adv",
                "conj_sub" to "lv:pos:conj_q_adv",
                "adv" to "lv:pos:conj_q_adv",
                "part" to "lv:pos:conj_q_adv",
                "intj" to "lv:pos:conj_q_adv",
            )
        private val BARE_INF_ENDINGS = listOf("t", "ēt", "īt", "āt", "ot")
        private val NEGABLE_POS = setOf("verb", "aux", "adj", "adv")
        private val QUOT_COND_MOODS = setOf("quot", "cond")
        private val SUPERLATIVE_ADJ_ENDS = listOf("s", "š", "a")
        private val NOMINAL_POS = setOf("noun", "propn", "adj", "pron", "num")
        private val ADV_ADJ_ENDS = listOf("s", "š")
    }
}
