package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.SlGrammarRules.CASE_FALLBACKS_SL
import co.fallsoft.vipi.immersion.SlGrammarRules.CLOSED_EXACT_SL
import co.fallsoft.vipi.immersion.SlGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.SlGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.SlGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.SlGrammarRules.SL_ATTRIBUTION
import co.fallsoft.vipi.immersion.SlGrammarRules.SL_CLITIC_SLOTS
import co.fallsoft.vipi.immersion.SlGrammarRules.SL_DUAL_TRIGGERS
import co.fallsoft.vipi.immersion.SlGrammarRules.SL_MOTION_VERBS
import co.fallsoft.vipi.immersion.SlGrammarRules.SL_NEG_GEN_TRIGGERS
import co.fallsoft.vipi.immersion.SlGrammarRules.SL_PREP_CASES
import co.fallsoft.vipi.immersion.SlGrammarRules.TOKEN_RE_SL
import co.fallsoft.vipi.immersion.SlGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.SlGrammarRules.foldSl
import co.fallsoft.vipi.immersion.SlGrammarRules.humanSlFeats
import java.io.File
import java.util.Locale

/** Offline Slovenian (`sl`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class SlGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = SL_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("sl", dbFile))

    private fun slLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun slInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 25)

    private fun getParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 40)) {
                val ps = feats.split(';').toSet()
                when {
                    "1s_pres" !in out && "PRS" in ps && "1" in ps && "SG" in ps ->
                        out["1s_pres"] = surf
                    "1d_dual" !in out && "PRS" in ps && "1" in ps && "DU" in ps ->
                        out["1d_dual"] = surf
                    "1p_pres" !in out && "PRS" in ps && "1" in ps && "PL" in ps ->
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
            scanStandardChunks(text, TOKEN_RE_SL) { v, st, en ->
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
        val wLows = wIdxs.map { rawPieces[it].raw.lowercase(Locale.ROOT) }

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "sl:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevLow = if (wo > 0) wLows[wo - 1] else ""
                    val nextLow = if (wo + 1 < wLows.size) wLows[wo + 1] else ""
                    val winStart = maxOf(0, wo - 3)
                    val winEnd = minOf(wLows.size, wo + 2)
                    val inDualCtx = (winStart until winEnd).any { wLows[it] in SL_DUAL_TRIGGERS }
                    val rm = support.regMarkers[foldSl(piece.raw)]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim =
                        analyzeWord(piece.raw, prevLow, nextLow, inDualCtx)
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
        val rawJoined = foldSl(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldSl(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rm.stdEquiv,
                pos = "intj",
                shortGloss = rm.stdEquiv.take(18),
                senses = listOf(rm.note),
                cards = cardsForIds("sl:pos:adv"),
                subpos = vLow,
                features = mapOf("register" to vLow),
                meta =
                    V2NotesConcepts(
                        extraNote = rm.note,
                        extraConcepts = listOf("core:register"),
                    ),
            )
        )
    }

    private fun enrichCards(
        base: List<UniversalCard>,
        low: String,
        pos: String,
        isDual: Boolean = false,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        if (isDual) push("sl:num:DUAL", front = true)
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> "sl:prep:core"
                "conj",
                "conj_sub" -> "sl:conj:core"
                "pron",
                "det" -> "sl:pron:core"
                "adj" -> "sl:pos:adj"
                "adv",
                "part",
                "intj" -> "sl:pos:adv"
                "verb" ->
                    if (low.endsWith("ti") || low.endsWith("či")) "sl:form:NFIN" else "sl:tense:PRS"
                "aux" -> "sl:tense:PRS"
                else -> "sl:pos:noun"
            }
        push(fb)
        return out
    }

    private fun analyzeWord(
        raw: String,
        prevLow: String,
        nextLow: String,
        inDualCtx: Boolean,
    ): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT)
        val norm = foldSl(raw)

        trySupine(raw, low, prevLow)?.let {
            return it
        }
        analyzeClosed(raw, low, prevLow, inDualCtx)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, norm, prevLow, inDualCtx)?.let {
            return it
        }
        tryProductiveFallback(raw, low, inDualCtx)?.let {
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
                    cards = cardsForIds("sl:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun trySupine(raw: String, low: String, prevLow: String): UniversalEntry? {
        if (prevLow !in SL_MOTION_VERBS || low.length < 4) return null
        if (!low.endsWith("t") && !low.endsWith("č")) return null
        val candInf = low + "i"
        val b =
            slLex(foldSl(candInf)).firstOrNull {
                it.pos == "verb" && it.surf.lowercase(Locale.ROOT) == candInf
            } ?: return null
        val cards = enrichCards(cardsForIds("sl:form:SUP"), low, "verb")
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = b.lemma,
                pos = "verb",
                shortGloss = "to ${b.shortGloss} (supine)".take(18),
                senses =
                    listOf(
                        "supine (namenilnik) of ${b.lemma} (${b.shortGloss}) after motion verb “$prevLow”"
                    ),
                cards = cards,
                subpos = "supine",
                morphemes =
                    listOf(
                        MorphemePiece(raw, "${b.shortGloss} (supine: ${b.lemma} minus -i)", "verb")
                    ),
                features = mapOf("form" to "supine"),
                paradigm = getParadigm(b.lemma),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote =
                            "Slovenian drops final -i from ${b.lemma} → $raw (supine / namenilnik) after motion verb “$prevLow”!",
                        extraConcepts = listOf("sl:supine_motion"),
                    ),
            )
        )
    }

    private fun analyzeClosed(
        raw: String,
        low: String,
        prevLow: String,
        inDualCtx: Boolean,
    ): UniversalEntry? {
        val spec = CLOSED_EXACT_SL[low] ?: return null
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = LinkedHashMap(spec.features)
        var cids = spec.cardIds
        if (low == "mi" && prevLow in MI_DAT_PREVS) {
            rlem = "jaz"
            rgl = "to me (dat. clitic)"
            feats = linkedMapOf("case" to "dat", "per" to "1", "num" to "sg")
            cids = listOf("sl:clitic:order", "sl:case:DAT")
        } else if (low == "bila" && inDualCtx) {
            feats["num"] = "du"
            feats["gen"] = "m"
            cids = listOf("sl:num:DUAL", "sl:tense:PST")
        }
        val isDu = feats["num"] == "du"
        val cards = enrichCards(cardsForIds(cids), low, spec.pos, isDual = isDu)
        val unote = slLex(foldSl(rlem)).firstOrNull()?.usageNotes.orEmpty()
        val exC = buildList {
            if (isDu) add("sl:dual_number")
            if (low in SL_CLITIC_SLOTS) add("sl:clitic_order")
        }
        val ct = feats["case"].orEmpty().ifEmpty { feats["tense"].orEmpty() }
        val sub = if (isDu) "DUAL $ct".trim() else ct
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rlem,
                pos = spec.pos,
                shortGloss = rgl,
                senses = listOf("$rgl ($rlem)"),
                cards = cards,
                subpos = sub,
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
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
        inDualCtx: Boolean,
    ): UniversalEntry? {
        val lex = slLex(norm)
        val infl = slInfl(norm)
        val bestLex = lex.firstOrNull { it.surf.lowercase(Locale.ROOT) == low } ?: lex.firstOrNull()
        val exactInfl = infl.filter { it.surf.lowercase(Locale.ROOT) == low }
        val inflPool = exactInfl.ifEmpty { infl }
        val bestInfl = pickBestInfl(inflPool, low, prevLow, inDualCtx)
        if (bestInfl != null && shouldUseInfl(low, inDualCtx, bestLex, bestInfl)) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (bestLex != null) {
            return buildLexEntry(raw, low, bestLex, bestInfl)
        }
        return null
    }

    private fun pickBestInfl(
        pool: List<GrammarInflRow>,
        low: String,
        prevLow: String,
        inDualCtx: Boolean,
    ): GrammarInflRow? {
        if (pool.isEmpty()) return null
        val genCtx = prevLow in SL_NEG_GEN_TRIGGERS || prevLow in GEN_PREPS
        val duEnds = DUAL_UNAMBIG_ENDS.any { low.endsWith(it) }
        val prepCtx = prevLow in SL_PREP_CASES
        val motionCtx = prevLow in SL_MOTION_VERBS
        return pool
            .sortedWith(
                compareBy(
                    { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                    { if ("GEN" in it.features && genCtx) 0 else 1 },
                    {
                        when {
                            "DU" in it.features && (inDualCtx || duEnds) -> 0
                            "DU" in it.features && it.pos == "verb" && low.endsWith("ta") -> 0
                            else -> 1
                        }
                    },
                    { if ("SUP" in it.features && motionCtx) 0 else 1 },
                    {
                        when {
                            prepCtx && it.pos in NOUN_ADJ_PRON -> 0
                            it.pos == "verb" -> 0
                            else -> 1
                        }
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
    }

    private fun shouldUseInfl(
        low: String,
        inDualCtx: Boolean,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
    ): Boolean {
        if (bestLex == null) return true
        val infSurfLow = bestInfl.surf.lowercase(Locale.ROOT)
        val lexSurfLow = bestLex.surf.lowercase(Locale.ROOT)
        if (infSurfLow == low && lexSurfLow != low) return true
        if ("DU" in bestInfl.features && (inDualCtx || low.endsWith("va") || low.endsWith("ma")))
            return true
        if (infSurfLow != bestInfl.lemma.lowercase(Locale.ROOT) && bestLex.pos !in CLOSED_POS) {
            val keepCommonNoun =
                bestLex.pos == "noun" &&
                    lexSurfLow == low &&
                    bestLex.freqRank < 1200 &&
                    bestInfl.pos != "noun"
            return !keepCommonNoun
        }
        return false
    }

    private fun buildInflEntry(raw: String, low: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = slLex(foldSl(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val asp = base?.let { extractJsonField(it.extraJson, "asp") }.orEmpty()
        val fr = humanSlFeats(row.features, asp)
        val isDu = fr.features["num"] == "du"
        val cards = enrichCards(cardsForIds(fr.cardIds), low, row.pos, isDual = isDu)
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val unote = base?.usageNotes.orEmpty()
        val exC = buildList {
            if (isDu) add("sl:dual_number")
            if (fr.features["case"] != null) add("sl:six_cases")
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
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
                paradigm = if (row.pos == "verb") getParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { base?.etymo.orEmpty() },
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
        val fCardIds = mutableListOf<String>()
        var fLbl = row.subpos
        if (gen.isNotEmpty()) fDict["gen"] = gen
        if (asp.isNotEmpty()) {
            fDict["asp"] = asp
            fCardIds += if (asp == "pfv") "sl:asp:PFV" else "sl:asp:IPFV"
        }
        if (
            bestInfl != null &&
                bestInfl.surf.lowercase(Locale.ROOT) == low &&
                bestInfl.pos == row.pos
        ) {
            val fr = humanSlFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            fCardIds += fr.cardIds
            fLbl = fr.label
        }
        val isDu = fDict["num"] == "du"
        val cards = enrichCards(cardsForIds(fCardIds), low, row.pos, isDual = isDu)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = cards,
                reading = row.reading,
                subpos = fLbl,
                features = fDict,
                paradigm = if (row.pos == "verb") getParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                        extraConcepts = if (isDu) listOf("sl:dual_number") else emptyList(),
                    ),
            )
        )
    }

    private fun tryProductiveFallback(
        raw: String,
        low: String,
        inDualCtx: Boolean,
    ): UniversalEntry? {
        if (low.length < 4) return null
        tryDualVerbFallback(raw, low)?.let {
            return it
        }
        tryDualDatInsFallback(raw, low)?.let {
            return it
        }
        for (rule in CASE_FALLBACKS_SL) {
            if (!low.endsWith(rule.suffix) || low.length <= rule.suffix.length + 2) continue
            val st = foldSl(low.dropLast(rule.suffix.length))
            for (cand in listOf(st, st + "a", st + "o", st + "e", st + "i")) {
                val b = slLex(cand).firstOrNull { it.pos in NOUN_ADJ_PROPN } ?: continue
                val fd =
                    if (rule.dualOverride && inDualCtx) mapOf("case" to "nom", "num" to "du")
                    else rule.features
                val lbl = if (rule.dualOverride && inDualCtx) "DUAL" else rule.label
                val isDu = fd["num"] == "du"
                val cids =
                    fd["case"]?.let { listOf("sl:case:${it.uppercase(Locale.ROOT)}") }.orEmpty()
                val cards = enrichCards(cardsForIds(cids), low, b.pos, isDual = isDu)
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards = cards,
                        subpos = lbl,
                        features = fd,
                        meta =
                            V2NotesConcepts(
                                extraConcepts =
                                    if (isDu) listOf("sl:dual_number") else listOf("sl:six_cases")
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun tryDualVerbFallback(raw: String, low: String): UniversalEntry? {
        if (low.length <= 4) return null
        for ((dsuf, per) in listOf("va" to "1", "ta" to "3")) {
            if (!low.endsWith(dsuf)) continue
            val st = foldSl(low.dropLast(2))
            val ends =
                if (st.endsWith("a") || st.endsWith("e") || st.endsWith("i")) listOf("ti")
                else listOf("ti", "ati", "eti", "iti")
            for (end in ends) {
                val b = slLex(st + end).firstOrNull { it.pos == "verb" } ?: continue
                val cards =
                    enrichCards(
                        cardsForIds("sl:num:DUAL", "sl:tense:PRS"),
                        low,
                        "verb",
                        isDual = true,
                    )
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("${per}du DUAL present of ${b.lemma} (${b.shortGloss})"),
                        cards = cards,
                        subpos = "DUAL ${per}du pres",
                        features = mapOf("num" to "du", "per" to per, "tense" to "pres"),
                        meta = V2NotesConcepts(extraConcepts = listOf("sl:dual_number")),
                    )
                )
            }
        }
        return null
    }

    private fun tryDualDatInsFallback(raw: String, low: String): UniversalEntry? {
        if (low.length <= 5) return null
        for ((suf, adds) in DUAL_DAT_INS_RULES) {
            if (!low.endsWith(suf)) continue
            val st = foldSl(low.dropLast(suf.length))
            for (a in adds) {
                val b =
                    slLex(st + a).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
                val cards =
                    enrichCards(
                        cardsForIds("sl:num:DUAL", "sl:case:DAT"),
                        low,
                        b.pos,
                        isDual = true,
                    )
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = listOf("DUAL dat/ins of ${b.lemma} (${b.shortGloss})"),
                        cards = cards,
                        subpos = "DUAL dat/ins",
                        features = mapOf("num" to "du", "case" to "dat"),
                        meta =
                            V2NotesConcepts(
                                extraConcepts = listOf("sl:dual_number", "sl:six_cases")
                            ),
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val MI_DAT_PREVS =
            setOf(
                "dal",
                "dala",
                "daj",
                "povej",
                "pomagaj",
                "všeč",
                "hladno",
                "žao",
                "sem",
                "si",
                "je",
                "sva",
                "sta",
                "so",
                "bom",
                "bo",
                "bi",
                "se",
                "da",
                "ne",
                "ona",
                "on",
            )
        private val GEN_PREPS = setOf("iz", "od", "do", "brez", "zaradi")
        private val DUAL_UNAMBIG_ENDS = listOf("va", "ma", "ema", "ama", "oma")
        private val NOUN_ADJ_PRON = setOf("noun", "adj", "pron")
        private val NOUN_ADJ_PROPN = setOf("noun", "adj", "propn")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val DUAL_DAT_INS_RULES =
            listOf(
                "ema" to listOf("", "e"),
                "ama" to listOf("a", ""),
                "oma" to listOf("o", ""),
            )
    }
}
