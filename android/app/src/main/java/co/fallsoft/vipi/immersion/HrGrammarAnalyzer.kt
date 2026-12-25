package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.HrGrammarRules.CASE_FALLBACK_HR
import co.fallsoft.vipi.immersion.HrGrammarRules.CLOSED_EXACT_HR
import co.fallsoft.vipi.immersion.HrGrammarRules.HR_CLITIC_SLOTS
import co.fallsoft.vipi.immersion.HrGrammarRules.HR_FUT_CLITICS
import co.fallsoft.vipi.immersion.HrGrammarRules.HR_PREP_CASES
import co.fallsoft.vipi.immersion.HrGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.HrGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.HrGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.HrGrammarRules.TOKEN_RE_HR
import co.fallsoft.vipi.immersion.HrGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.HrGrammarRules.foldHr
import co.fallsoft.vipi.immersion.HrGrammarRules.humanHrFeats
import co.fallsoft.vipi.immersion.HrGrammarRules.isIjekavianHr
import java.io.File
import java.util.Locale

/** Offline Croatian (`hr`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class HrGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(
        support,
        isRtl = false,
        attribution =
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Croatian-SET (CC BY-SA 4.0) · FrequencyWords (MIT)",
    ) {
    constructor(dbFile: File) : this(GrammarDbSupport("hr", dbFile))

    private fun hrLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun hrInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 20)

    private fun hrParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 40)) {
                val ps = feats.split(';').toSet()
                when {
                    "1s_pres" !in out && ps.containsAll(listOf("PRS", "1", "SG")) ->
                        out["1s_pres"] = surf
                    "3s_pres" !in out && ps.containsAll(listOf("PRS", "3", "SG")) ->
                        out["3s_pres"] = surf
                    "1p_pres" !in out && ps.containsAll(listOf("PRS", "1", "PL")) ->
                        out["1p_pres"] = surf
                    "past_m" !in out &&
                        ("PST" in ps || "V.PTCP" in ps) &&
                        "MASC" in ps &&
                        "SG" in ps -> out["past_m"] = surf
                }
            }
            out
        }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_HR) { v, st, en ->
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "hr:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevLow =
                        if (wo > 0) rawPieces[wIdxs[wo - 1]].raw.lowercase(Locale.ROOT) else ""
                    val nextLow =
                        if (wo + 1 < wIdxs.size) rawPieces[wIdxs[wo + 1]].raw.lowercase(Locale.ROOT)
                        else ""
                    tokens += processWordToken(piece, prevLow, nextLow, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawJoined = foldHr(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldHr(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun processWordToken(
        piece: V2RawPiece,
        prevLow: String,
        nextLow: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val rm = support.regMarkers[foldHr(piece.raw)]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(piece.raw, prevLow, nextLow)
        if (prim == null && rm != null) {
            val varLow = rm.variety.lowercase(Locale.ROOT)
            prim =
                buildEntry(
                    V2EntrySpec(
                        surface = piece.raw,
                        lemma = rm.stdEquiv,
                        pos = "intj",
                        shortGloss = rm.stdEquiv.take(18),
                        senses = listOf(rm.note),
                        cards = cardsForIds("hr:pos:adv"),
                        subpos = varLow,
                        features = mapOf("register" to varLow),
                        meta =
                            V2NotesConcepts(
                                extraNote = rm.note,
                                extraConcepts = listOf("core:register"),
                            ),
                    )
                )
        }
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

    private fun enrichCardsHr(
        base: List<UniversalCard>,
        low: String,
        pos: String,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String) {
            val card = support.cards[cid] ?: return
            if (seen.add(cid)) out += card
        }
        if (isIjekavianHr(low)) push("hr:phon:ije_je")
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> "hr:prep:core"
                "conj",
                "conj_sub" -> "hr:conj:core"
                "pron",
                "det" -> "hr:pron:core"
                "adj" -> "hr:pos:adj"
                "adv",
                "part",
                "intj" -> "hr:pos:adv"
                "verb" ->
                    if (low.endsWith("ti") || low.endsWith("ći")) "hr:form:NFIN" else "hr:tense:PRS"
                "aux" -> "hr:tense:PRS"
                else -> "hr:pos:noun"
            }
        push(fb)
        return out
    }

    private fun analyzeWord(raw: String, prevLow: String, nextLow: String): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT)
        val norm = foldHr(raw)
        tryTruncatedFuture(raw, low, nextLow)?.let {
            return it
        }
        analyzeClosedExact(raw, low, prevLow, nextLow)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, norm, prevLow)?.let {
            return it
        }
        productiveFallbackHr(raw, low)?.let {
            return it
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards = cardsForIds("hr:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun tryTruncatedFuture(raw: String, low: String, nextLow: String): UniversalEntry? {
        if (nextLow !in HR_FUT_CLITICS || !low.endsWith("t") || low.length < 4) return null
        val candInf = "${low}i"
        val b =
            hrLex(foldHr(candInf)).firstOrNull {
                it.pos == "verb" && it.surf.lowercase(Locale.ROOT) == candInf
            } ?: return null
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = b.lemma,
                pos = "verb",
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cards = enrichCardsHr(cardsForIds("hr:tense:FUT", "hr:form:NFIN"), low, "verb"),
                subpos = "fut trunc. inf",
                morphemes = listOf(MorphemePiece(raw, "${b.shortGloss} (truncated -ti)", "verb")),
                features = mapOf("form" to "inf", "tense" to "fut"),
                paradigm = hrParadigm(b.lemma),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote =
                            "Croatian Future I drops final -i from ${b.lemma} before enclitic “$nextLow” ($raw $nextLow).",
                        extraConcepts = listOf("hr:future_infinitive"),
                    ),
            )
        )
    }

    private fun analyzeClosedExact(
        raw: String,
        low: String,
        prevLow: String,
        nextLow: String,
    ): UniversalEntry? {
        val spec = CLOSED_EXACT_HR[low] ?: return null
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        when {
            low == "mi" && prevLow in MI_DAT_PREVS -> {
                rlem = "ja"
                rgl = "to me (dat. clitic)"
                feats = mapOf("case" to "dat", "per" to "1", "num" to "sg")
                cids = listOf("hr:clitic:cluster", "hr:case:DAT")
            }
            low == "ti" && prevLow in TI_DAT_PREVS -> {
                rlem = "ti"
                rgl = "to you (dat. clitic)"
                feats = mapOf("case" to "dat", "per" to "2", "num" to "sg")
                cids = listOf("hr:clitic:cluster", "hr:case:DAT")
            }
            low == "je" && nextLow in JE_ACC_NEXTS -> {
                rp = "pron"
                rlem = "on"
                rgl = "her (acc. clitic)"
                feats = mapOf("case" to "acc", "per" to "3", "num" to "sg", "gen" to "f")
                cids = listOf("hr:clitic:cluster", "hr:case:ACC")
            }
        }
        val unote = hrLex(foldHr(rlem)).firstOrNull()?.usageNotes.orEmpty()
        val exC = if (low in HR_CLITIC_SLOTS) listOf("hr:clitic_cluster") else emptyList()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rlem,
                pos = rp,
                shortGloss = rgl,
                senses = listOf("$rgl ($rlem)"),
                cards = enrichCardsHr(cardsForIds(cids), low, rp),
                subpos = feats["case"] ?: feats["tense"] ?: "",
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = if (rp == "aux") "verb" else rp,
                        extraConcepts = exC,
                    ),
            )
        )
    }

    private fun analyzeLexOrInfl(
        raw: String,
        low: String,
        norm: String,
        prevLow: String,
    ): UniversalEntry? {
        val lex = hrLex(norm)
        val infl = hrInfl(norm)
        val bestLex = lex.firstOrNull { it.surf.lowercase(Locale.ROOT) == low } ?: lex.firstOrNull()
        val exactInfl = infl.filter { it.surf.lowercase(Locale.ROOT) == low }
        val inflPool = exactInfl.ifEmpty { infl }
        val bestInfl =
            inflPool
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        { if ("VOC" in it.features && prevLow in VOC_PREVS_HR) 0 else 1 },
                        {
                            if (prevLow in HR_PREP_CASES && it.pos in PREP_TARGET_POS) 0
                            else if (it.pos == "verb") 0 else 1
                        },
                        {
                            if (
                                "NOM" in it.features ||
                                    "ACC" in it.features ||
                                    "PRS" in it.features ||
                                    "PST" in it.features
                            )
                                0
                            else 1
                        },
                    )
                )
                .firstOrNull()
        if (bestInfl != null && shouldUseInfl(low, bestLex, bestInfl)) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (bestLex != null) {
            return buildLexEntry(raw, low, bestLex, bestInfl)
        }
        return null
    }

    private fun shouldUseInfl(
        low: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
    ): Boolean {
        if (bestLex == null) return true
        val inflLow = bestInfl.surf.lowercase(Locale.ROOT)
        val lexLow = bestLex.surf.lowercase(Locale.ROOT)
        if (inflLow == low && lexLow != low) return true
        if (inflLow != bestInfl.lemma.lowercase(Locale.ROOT) && bestLex.pos !in CLOSED_POS) {
            return !(bestLex.pos == "noun" &&
                lexLow == low &&
                bestLex.freqRank < 1200 &&
                bestInfl.pos != "noun")
        }
        return false
    }

    private fun buildInflEntry(raw: String, low: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = hrLex(foldHr(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val asp = base?.let { extractJsonField(it.extraJson, "asp") }.orEmpty()
        val fr = humanHrFeats(row.features, asp)
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val exC = buildList {
            if (fr.features["case"] != null) add("hr:seven_cases_voc")
            if (isIjekavianHr(low)) add("hr:ije_je_reflex")
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = enrichCardsHr(cardsForIds(fr.cardIds), low, row.pos),
                subpos = fr.label,
                morphemes =
                    listOf(
                        MorphemePiece(
                            raw,
                            if (fr.label.isNotEmpty()) "$short (${fr.label})" else short,
                            row.pos,
                        )
                    ),
                features = fr.features,
                paradigm = if (row.pos == "verb") hrParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = base?.usageNotes.orEmpty(),
                        extraNote = base?.preferredNote.orEmpty(),
                        conceptPos = if (row.pos == "aux") "verb" else row.pos,
                        extraConcepts = exC,
                    ),
            )
        )
    }

    private fun buildLexEntry(
        raw: String,
        low: String,
        row: GrammarLexRow,
        bestInfl: GrammarInflRow?,
    ): UniversalEntry {
        val gen = extractJsonField(row.extraJson, "gen")
        val asp = extractJsonField(row.extraJson, "asp")
        var fDict = LinkedHashMap<String, String>()
        val fCards = mutableListOf<String>()
        var fLbl = row.subpos
        if (gen.isNotEmpty()) fDict["gen"] = gen
        if (asp.isNotEmpty()) {
            fDict["asp"] = asp
            fCards += if (asp == "pfv") "hr:asp:PFV" else "hr:asp:IPFV"
        }
        if (
            bestInfl != null &&
                bestInfl.surf.lowercase(Locale.ROOT) == low &&
                bestInfl.pos == row.pos
        ) {
            val fr = humanHrFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            fCards += fr.cardIds
            fLbl = fr.label
        }
        val exC = if (isIjekavianHr(low)) listOf("hr:ije_je_reflex") else emptyList()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = enrichCardsHr(cardsForIds(fCards), low, row.pos),
                reading = row.reading,
                subpos = fLbl,
                features = fDict,
                paradigm = if (row.pos == "verb") hrParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                        conceptPos = if (row.pos == "aux") "verb" else row.pos,
                        extraConcepts = exC,
                    ),
            )
        )
    }

    private fun productiveFallbackHr(raw: String, low: String): UniversalEntry? {
        if (low.length < 4) return null
        for (rule in CASE_FALLBACK_HR) {
            if (!low.endsWith(rule.suffix) || low.length <= rule.suffix.length + 2) continue
            val st = foldHr(low.dropLast(rule.suffix.length))
            for (cand in listOf(st, "${st}a", "${st}o", "${st}e", "${st}i")) {
                val b = hrLex(cand).firstOrNull { it.pos in FALLBACK_POS } ?: continue
                val caseId = rule.features["case"]?.uppercase(Locale.ROOT)?.let { "hr:case:$it" }
                val cids = if (caseId != null) listOf(caseId) else emptyList()
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards = enrichCardsHr(cardsForIds(cids), low, b.pos),
                        subpos = rule.label,
                        features = rule.features,
                        meta = V2NotesConcepts(extraConcepts = listOf("hr:seven_cases_voc")),
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val MI_DAT_PREVS =
            setOf(
                "dao",
                "dala",
                "daj",
                "javi",
                "reci",
                "pomoći",
                "sviđa",
                "hladno",
                "žao",
                "drago",
                "sam",
                "si",
                "su",
                "ću",
                "ćeš",
                "će",
                "bih",
                "bi",
                "se",
                "da",
                "ne",
                "li",
                "ona",
                "on",
            )
        private val TI_DAT_PREVS =
            setOf(
                "dao",
                "dala",
                "poslati",
                "javim",
                "kažem",
                "sam",
                "ću",
                "bih",
                "da",
                "ne",
                "li",
                "on",
                "ona",
            )
        private val JE_ACC_NEXTS = setOf("sam", "si", "smo", "ste", "su", "ću", "ćeš", "bih", "bi")
        private val VOC_PREVS_HR =
            setOf(
                "bok",
                "ej",
                "dragi",
                "draga",
                "moj",
                "moja",
                "hej",
                "poštovani",
                "gospodine",
                ",",
            )
        private val PREP_TARGET_POS = setOf("noun", "adj", "pron")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val FALLBACK_POS = setOf("noun", "adj", "propn")
    }
}
