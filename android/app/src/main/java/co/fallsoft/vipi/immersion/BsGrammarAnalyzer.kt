package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.BsGrammarRules.BS_CLITIC_SLOTS
import co.fallsoft.vipi.immersion.BsGrammarRules.BS_DISTINCT_WORDS
import co.fallsoft.vipi.immersion.BsGrammarRules.BS_FUT_CLITICS
import co.fallsoft.vipi.immersion.BsGrammarRules.BS_PREP_CASES
import co.fallsoft.vipi.immersion.BsGrammarRules.CASE_FALLBACK_BS
import co.fallsoft.vipi.immersion.BsGrammarRules.CLOSED_EXACT_BS
import co.fallsoft.vipi.immersion.BsGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.BsGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.BsGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.BsGrammarRules.TOKEN_RE_BS
import co.fallsoft.vipi.immersion.BsGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.BsGrammarRules.foldBs
import co.fallsoft.vipi.immersion.BsGrammarRules.humanBsFeats
import co.fallsoft.vipi.immersion.BsGrammarRules.isBosnianMarker
import java.io.File
import java.util.Locale

/** Offline Bosnian (`bs`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class BsGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("bs", dbFile))

    private fun bsLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun bsInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 20)

    private fun bsParadigm(lemma: String): Map<String, String> =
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

    private fun buildBsEntry(spec: V2EntrySpec): UniversalEntry =
        buildEntry(
            spec.copy(
                meta =
                    spec.meta.copy(
                        conceptPos =
                            spec.meta.conceptPos ?: if (spec.pos == "aux") "verb" else spec.pos
                    )
            )
        )

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_BS) { v, st, en ->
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "bs:pos:noun")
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
        val rawJoined = foldBs(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldBs(tokens[it].raw) }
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
        val rm = support.regMarkers[foldBs(piece.raw)]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(piece.raw, prevLow, nextLow)
        if (prim == null && rm != null) {
            val varLow = rm.variety.lowercase(Locale.ROOT)
            prim =
                buildBsEntry(
                    V2EntrySpec(
                        surface = piece.raw,
                        lemma = rm.stdEquiv,
                        pos = "intj",
                        shortGloss = rm.stdEquiv.take(18),
                        senses = listOf(rm.note),
                        cards = cardsForIds("bs:pos:adv"),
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

    private fun enrichCardsBs(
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
        if (isBosnianMarker(low)) push("bs:lex:bosnian_h")
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> "bs:prep:core"
                "conj",
                "conj_sub" -> "bs:conj:core"
                "pron",
                "det" -> "bs:pron:core"
                "adj" -> "bs:pos:adj"
                "adv",
                "part",
                "intj" -> "bs:pos:adv"
                "verb" ->
                    if (low.endsWith("ti") || low.endsWith("ći")) "bs:form:NFIN" else "bs:tense:PRS"
                "aux" -> "bs:tense:PRS"
                else -> "bs:pos:noun"
            }
        push(fb)
        return out
    }

    private fun analyzeWord(raw: String, prevLow: String, nextLow: String): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT)
        val norm = foldBs(raw)
        tryTruncatedFuture(raw, low, nextLow)?.let {
            return it
        }
        analyzeClosedExact(raw, low, prevLow, nextLow)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, norm, prevLow)?.let {
            return it
        }
        productiveFallbackBs(raw, low)?.let {
            return it
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildBsEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards = cardsForIds("bs:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun tryTruncatedFuture(raw: String, low: String, nextLow: String): UniversalEntry? {
        if (nextLow !in BS_FUT_CLITICS || !low.endsWith("t") || low.length < 4) return null
        val candInf = "${low}i"
        val b =
            bsLex(foldBs(candInf)).firstOrNull {
                it.pos == "verb" && it.surf.lowercase(Locale.ROOT) == candInf
            } ?: return null
        return buildBsEntry(
            V2EntrySpec(
                surface = raw,
                lemma = b.lemma,
                pos = "verb",
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cards = enrichCardsBs(cardsForIds("bs:tense:FUT", "bs:form:NFIN"), low, "verb"),
                subpos = "fut trunc. inf",
                morphemes = listOf(MorphemePiece(raw, "${b.shortGloss} (truncated -ti)", "verb")),
                features = mapOf("form" to "inf", "tense" to "fut"),
                paradigm = bsParadigm(b.lemma),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote =
                            "Bosnian Future I drops final -i from ${b.lemma} before enclitic “$nextLow” ($raw $nextLow).",
                        extraConcepts = listOf("bs:future_i_truncated"),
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
        val spec = CLOSED_EXACT_BS[low] ?: return null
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
                cids = listOf("bs:clitic:cluster", "bs:case:DAT")
            }
            low == "ti" && prevLow in TI_DAT_PREVS -> {
                rlem = "ti"
                rgl = "to you (dat. clitic)"
                feats = mapOf("case" to "dat", "per" to "2", "num" to "sg")
                cids = listOf("bs:clitic:cluster", "bs:case:DAT")
            }
            low == "je" && nextLow in JE_ACC_NEXTS -> {
                rp = "pron"
                rlem = "on"
                rgl = "her (acc. clitic)"
                feats = mapOf("case" to "acc", "per" to "3", "num" to "sg", "gen" to "f")
                cids = listOf("bs:clitic:cluster", "bs:case:ACC")
            }
            low == "komšija" && prevLow in KOMSIJA_VOC_PREVS -> {
                feats = mapOf("case" to "voc", "gen" to "m", "num" to "sg")
                cids = listOf("bs:case:VOC", "bs:lex:bosnian_h")
            }
        }
        val unote = bsLex(foldBs(rlem)).firstOrNull()?.usageNotes.orEmpty()
        val exC = buildList {
            if (low in BS_CLITIC_SLOTS) add("bs:enclitic_cluster")
            if (low in BS_DISTINCT_WORDS) add("bs:ijekavian_bosnian_lexis")
        }
        return buildBsEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rlem,
                pos = rp,
                shortGloss = rgl,
                senses = listOf("$rgl ($rlem)"),
                cards = enrichCardsBs(cardsForIds(cids), low, rp),
                subpos = feats["case"] ?: feats["tense"] ?: "",
                features = feats,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote, extraConcepts = exC),
            )
        )
    }

    private fun analyzeLexOrInfl(
        raw: String,
        low: String,
        norm: String,
        prevLow: String,
    ): UniversalEntry? {
        val lex = bsLex(norm)
        val infl = bsInfl(norm)
        val bestLex = lex.firstOrNull { it.surf.lowercase(Locale.ROOT) == low } ?: lex.firstOrNull()
        val exactInfl = infl.filter { it.surf.lowercase(Locale.ROOT) == low }
        val inflPool = exactInfl.ifEmpty { infl }
        val bestInfl =
            inflPool
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        { if ("VOC" in it.features && prevLow in VOC_PREVS_BS) 0 else 1 },
                        {
                            if (prevLow in BS_PREP_CASES && it.pos in PREP_TARGET_POS) 0
                            else if (it.pos == "verb") 0 else 1
                        },
                        { if (CORE_FEAT_TAGS.any { t -> t in it.features }) 0 else 1 },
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
        val lemAll = bsLex(foldBs(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val asp = base?.let { extractJsonField(it.extraJson, "asp") }.orEmpty()
        val fr = humanBsFeats(row.features, asp)
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val exC = buildList {
            if (fr.features["case"] != null) add("bs:seven_cases_voc")
            if (isBosnianMarker(low)) add("bs:ijekavian_bosnian_lexis")
        }
        return buildBsEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = enrichCardsBs(cardsForIds(fr.cardIds), low, row.pos),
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
                paradigm = if (row.pos == "verb") bsParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = base?.usageNotes.orEmpty(),
                        extraNote = base?.preferredNote.orEmpty(),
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
            fCards += if (asp == "pfv") "bs:asp:PFV" else "bs:asp:IPFV"
        }
        if (
            bestInfl != null &&
                bestInfl.surf.lowercase(Locale.ROOT) == low &&
                bestInfl.pos == row.pos
        ) {
            val fr = humanBsFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            fCards += fr.cardIds
            fLbl = fr.label
        }
        if (
            row.pos == "verb" &&
                "form" !in fDict &&
                low == row.lemma.lowercase(Locale.ROOT) &&
                (low.endsWith("ti") || low.endsWith("ći"))
        ) {
            fDict["form"] = "inf"
            fCards += "bs:form:NFIN"
        }
        val exC = if (isBosnianMarker(low)) listOf("bs:ijekavian_bosnian_lexis") else emptyList()
        return buildBsEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = enrichCardsBs(cardsForIds(fCards), low, row.pos),
                reading = row.reading,
                subpos = fLbl,
                features = fDict,
                paradigm = if (row.pos == "verb") bsParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                        extraConcepts = exC,
                    ),
            )
        )
    }

    private fun productiveFallbackBs(raw: String, low: String): UniversalEntry? {
        if (low.length < 4) return null
        for (rule in CASE_FALLBACK_BS) {
            if (!low.endsWith(rule.suffix) || low.length <= rule.suffix.length + 2) continue
            val st = foldBs(low.dropLast(rule.suffix.length))
            for (cand in listOf(st, "${st}a", "${st}o", "${st}e", "${st}i")) {
                val b = bsLex(cand).firstOrNull { it.pos in FALLBACK_POS } ?: continue
                val caseId = rule.features["case"]?.uppercase(Locale.ROOT)?.let { "bs:case:$it" }
                val cids = if (caseId != null) listOf(caseId) else emptyList()
                return buildBsEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards = enrichCardsBs(cardsForIds(cids), low, b.pos),
                        subpos = rule.label,
                        features = rule.features,
                        meta = V2NotesConcepts(extraConcepts = listOf("bs:seven_cases_voc")),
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
                "recite",
                "pomoći",
                "drago",
                "sviđa",
                "sam",
                "si",
                "su",
                "ću",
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
                "ko",
                "dao",
                "dala",
                "poslao",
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
        private val KOMSIJA_VOC_PREVS = setOf("merhaba", "zdravo", "ej", "dragi", ",")
        private val VOC_PREVS_BS =
            setOf("merhaba", "zdravo", "pozdrav", "ej", "dragi", "draga", "moj", "moja", ",")
        private val PREP_TARGET_POS = setOf("noun", "adj", "pron")
        private val CORE_FEAT_TAGS = listOf("NOM", "ACC", "PRS", "PST")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val FALLBACK_POS = setOf("noun", "adj", "propn")
    }
}
