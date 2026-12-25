package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.SrGrammarRules.CASE_FALLBACK_SR
import co.fallsoft.vipi.immersion.SrGrammarRules.CLOSED_EXACT_SR
import co.fallsoft.vipi.immersion.SrGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.SrGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.SrGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.SrGrammarRules.SR_CLITIC_SLOTS
import co.fallsoft.vipi.immersion.SrGrammarRules.SR_FUSED_FUT_ENDINGS
import co.fallsoft.vipi.immersion.SrGrammarRules.SR_PREP_CASES
import co.fallsoft.vipi.immersion.SrGrammarRules.TOKEN_RE_SR
import co.fallsoft.vipi.immersion.SrGrammarRules.cyrToLatSr
import co.fallsoft.vipi.immersion.SrGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.SrGrammarRules.foldSr
import co.fallsoft.vipi.immersion.SrGrammarRules.humanSrFeats
import co.fallsoft.vipi.immersion.SrGrammarRules.isCyrillicSr
import co.fallsoft.vipi.immersion.SrGrammarRules.latToCyrSr
import co.fallsoft.vipi.immersion.SrGrammarRules.toLatLowSr
import java.io.File
import java.util.Locale

/**
 * Offline Serbian (`sr`) dual-script (Cyrillic + Latin) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class SrGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(
        support,
        isRtl = false,
        attribution =
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Serbian-SET (CC BY-SA 4.0) · FrequencyWords (MIT)",
    ) {
    constructor(dbFile: File) : this(GrammarDbSupport("sr", dbFile))

    private fun srLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun srInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 20)

    private fun twinScript(raw: String, isCyr: Boolean): String =
        if (isCyr) cyrToLatSr(raw) else latToCyrSr(raw)

    private fun matchScript(latWord: String, isCyr: Boolean): String =
        if (isCyr) latToCyrSr(latWord) else latWord

    private fun srParadigm(lemmaLat: String): Map<String, String> =
        paradigmCache.getOrPut(lemmaLat) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemmaLat, limit = 40)) {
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

    private fun buildSrEntry(spec: V2EntrySpec, isCyr: Boolean): UniversalEntry {
        val lemOut = matchScript(spec.lemma, isCyr)
        val parOut =
            if (isCyr) spec.paradigm.mapValues { (_, v) -> latToCyrSr(v) } else spec.paradigm
        val featsOut = LinkedHashMap(spec.features)
        featsOut["script"] = if (isCyr) "cyrillic" else "latin"
        return buildEntry(
            spec.copy(
                lemma = lemOut,
                reading = twinScript(spec.surface, isCyr),
                features = featsOut,
                paradigm = parOut,
                meta =
                    spec.meta.copy(
                        conceptPos =
                            spec.meta.conceptPos ?: if (spec.pos == "aux") "verb" else spec.pos
                    ),
            )
        )
    }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_SR) { v, st, en ->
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
                "num_tok" -> {
                    val entry =
                        buildSrEntry(
                            V2EntrySpec(
                                surface = piece.raw,
                                lemma = piece.raw,
                                pos = "num",
                                shortGloss = piece.raw,
                                senses = listOf("number ${piece.raw}"),
                                cards = cardsForIds("sr:pos:noun"),
                                subpos = "digits",
                            ),
                            isCyr = false,
                        )
                    tokens +=
                        UniversalToken(
                            kind = "word",
                            raw = piece.raw,
                            startUtf16 = piece.startUtf16,
                            endUtf16 = piece.endUtf16,
                            resolved = true,
                            primary = entry,
                        )
                }
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevLat = if (wo > 0) toLatLowSr(rawPieces[wIdxs[wo - 1]].raw) else ""
                    tokens += processWordToken(piece, prevLat, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawJoined = foldSr(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldSr(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun processWordToken(
        piece: V2RawPiece,
        prevLat: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val rm = support.regMarkers[foldSr(piece.raw)]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(piece.raw, prevLat)
        if (prim == null && rm != null) {
            val varLow = rm.variety.lowercase(Locale.ROOT)
            prim =
                buildSrEntry(
                    V2EntrySpec(
                        surface = piece.raw,
                        lemma = rm.stdEquiv,
                        pos = "intj",
                        shortGloss = rm.stdEquiv.take(18),
                        senses = listOf(rm.note),
                        cards = cardsForIds("sr:pos:adv"),
                        subpos = varLow,
                        features = mapOf("register" to varLow),
                        meta =
                            V2NotesConcepts(
                                extraNote = rm.note,
                                extraConcepts = listOf("core:register"),
                            ),
                    ),
                    isCyr = isCyrillicSr(piece.raw),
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

    private fun enrichCardsSr(
        base: List<UniversalCard>,
        latLow: String,
        pos: String,
        hasDigraph: Boolean = false,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String) {
            val card = support.cards[cid] ?: return
            if (seen.add(cid)) out += card
        }
        if (hasDigraph) push("sr:script:dual")
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> "sr:prep:core"
                "conj",
                "conj_sub" -> "sr:conj:core"
                "pron",
                "det" -> "sr:pron:core"
                "adj" -> "sr:pos:adj"
                "adv",
                "part",
                "intj" -> "sr:pos:adv"
                "verb" ->
                    if (latLow.endsWith("ti") || latLow.endsWith("ći")) "sr:form:NFIN"
                    else "sr:tense:PRS"
                "aux" -> "sr:tense:PRS"
                else -> "sr:pos:noun"
            }
        push(fb)
        return out
    }

    private fun trySplitFusedFutureSr(
        raw: String,
        latLow: String,
        isCyr: Boolean,
    ): UniversalEntry? {
        for (rule in SR_FUSED_FUT_ENDINGS) {
            if (!latLow.endsWith(rule.suffix) || latLow.length <= rule.suffix.length + 1) continue
            val stem = latLow.dropLast(rule.suffix.length)
            val cands =
                if (stem == "bi") {
                    listOf("biti")
                } else {
                    buildList {
                        add("${stem}ti")
                        if (stem.endsWith("s") || stem.endsWith("z")) {
                            add("${stem.dropLast(1)}sti")
                        }
                    }
                }
            for (infLat in cands) {
                val b =
                    srLex(foldSr(infLat)).firstOrNull {
                        (it.pos == "verb" || it.pos == "aux") &&
                            it.surf.lowercase(Locale.ROOT) == infLat
                    }
                if (b != null || infLat in KNOWN_FUSED_INFS) {
                    val lemLat = b?.lemma ?: infLat
                    val short = b?.shortGloss ?: if (infLat == "biti") "be" else infLat
                    val baseSenses = if (b != null) splitSenses(b.senses) else listOf(short)
                    val stemDisp = matchScript(stem, isCyr)
                    val clDisp = matchScript(rule.suffix, isCyr)
                    val lemDisp = matchScript(lemLat, isCyr)
                    val cards =
                        enrichCardsSr(cardsForIds("sr:fut:fused", "sr:tense:FUT"), latLow, "verb")
                    return buildSrEntry(
                        V2EntrySpec(
                            surface = raw,
                            lemma = lemLat,
                            pos = if (lemLat == "biti") "aux" else "verb",
                            shortGloss = "will $short".take(18),
                            senses =
                                listOf("fused Future I of $lemDisp ($short) + $clDisp") +
                                    baseSenses.take(2),
                            cards = cards,
                            subpos = "fut ${rule.per}${rule.num} fused",
                            morphemes =
                                listOf(
                                    MorphemePiece(stemDisp, "$short (stem of $lemDisp)", "verb"),
                                    MorphemePiece(
                                        clDisp,
                                        "will (${rule.per}${rule.num} enclitic)",
                                        "clitic",
                                    ),
                                ),
                            features =
                                mapOf(
                                    "tense" to "fut",
                                    "per" to rule.per,
                                    "num" to rule.num,
                                    "clitic" to "fused_future",
                                ),
                            paradigm = srParadigm(lemLat),
                            meta =
                                V2NotesConcepts(
                                    usageNotes = b?.usageNotes.orEmpty(),
                                    extraNote =
                                        "Serbian fuses -ti infinitive stem ($lemDisp) directly onto future enclitic -$clDisp as one word!",
                                    extraConcepts =
                                        listOf("sr:ekavian_fused_future", "core:clitic"),
                                ),
                        ),
                        isCyr = isCyr,
                    )
                }
            }
        }
        return null
    }

    private fun analyzeWord(raw: String, prevLat: String): UniversalEntry? {
        val isCyr = isCyrillicSr(raw)
        val latLow = toLatLowSr(raw)
        val norm = foldSr(raw)
        val hasDigraph = DIGRAPHS_SR.any { it in latLow }
        analyzeClosedExact(raw, latLow, prevLat, isCyr, hasDigraph)?.let {
            return it
        }
        if (SR_FUSED_FUT_ENDINGS.any { latLow.endsWith(it.suffix) }) {
            trySplitFusedFutureSr(raw, latLow, isCyr)?.let {
                return it
            }
        }
        analyzeLexOrInfl(raw, latLow, norm, prevLat, isCyr, hasDigraph)?.let {
            return it
        }
        productiveFallbackSr(raw, latLow, isCyr, hasDigraph)?.let {
            return it
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            val latProp = if (isCyr) cyrToLatSr(raw) else raw
            return buildSrEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = latProp,
                    pos = "propn",
                    shortGloss = latProp.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards =
                        enrichCardsSr(
                            cardsForIds("sr:pos:noun"),
                            latLow,
                            "propn",
                            hasDigraph = hasDigraph,
                        ),
                    subpos = "name",
                ),
                isCyr = isCyr,
            )
        }
        return null
    }

    private fun analyzeClosedExact(
        raw: String,
        latLow: String,
        prevLat: String,
        isCyr: Boolean,
        hasDigraph: Boolean,
    ): UniversalEntry? {
        val spec = CLOSED_EXACT_SR[latLow] ?: return null
        val rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if (latLow == "mi" && prevLat in MI_DAT_PREVS) {
            rlem = "ja"
            rgl = "to me (dat. clitic)"
            feats = mapOf("case" to "dat", "per" to "1", "num" to "sg")
            cids = listOf("sr:clitic:cluster", "sr:case:DAT")
        } else if (latLow == "ti" && prevLat in TI_DAT_PREVS) {
            rlem = "ti"
            rgl = "to you (dat. clitic)"
            feats = mapOf("case" to "dat", "per" to "2", "num" to "sg")
            cids = listOf("sr:clitic:cluster", "sr:case:DAT")
        }
        val unote = srLex(foldSr(rlem)).firstOrNull()?.usageNotes.orEmpty()
        val exC = buildList {
            if (latLow in SR_CLITIC_SLOTS) add("sr:enclitic_cluster")
            if (hasDigraph) add("sr:dual_script_digraphs")
        }
        return buildSrEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rlem,
                pos = rp,
                shortGloss = rgl,
                senses = listOf("$rgl (${matchScript(rlem, isCyr)})"),
                cards = enrichCardsSr(cardsForIds(cids), latLow, rp, hasDigraph = hasDigraph),
                subpos = feats["case"] ?: feats["tense"] ?: "",
                features = feats,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote, extraConcepts = exC),
            ),
            isCyr = isCyr,
        )
    }

    private fun analyzeLexOrInfl(
        raw: String,
        latLow: String,
        norm: String,
        prevLat: String,
        isCyr: Boolean,
        hasDigraph: Boolean,
    ): UniversalEntry? {
        val lex = srLex(norm)
        val infl = srInfl(norm)
        val bestLex =
            lex.firstOrNull { it.surf.lowercase(Locale.ROOT) == latLow } ?: lex.firstOrNull()
        val exactInfl = infl.filter { it.surf.lowercase(Locale.ROOT) == latLow }
        val inflPool = exactInfl.ifEmpty { infl }
        val bestInfl =
            inflPool
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == latLow) 0 else 1 },
                        { if ("VOC" in it.features && prevLat in VOC_PREVS_SR) 0 else 1 },
                        {
                            if (prevLat in SR_PREP_CASES && it.pos in PREP_TARGET_POS) 0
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
        if (bestInfl != null && shouldUseInfl(latLow, bestLex, bestInfl)) {
            return buildInflEntry(raw, latLow, bestInfl, isCyr, hasDigraph)
        }
        if (bestLex != null) {
            return buildLexEntry(raw, latLow, bestLex, bestInfl, isCyr, hasDigraph)
        }
        return null
    }

    private fun shouldUseInfl(
        latLow: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
    ): Boolean {
        if (bestLex == null) return true
        val inflLow = bestInfl.surf.lowercase(Locale.ROOT)
        val lexLow = bestLex.surf.lowercase(Locale.ROOT)
        if (inflLow == latLow && lexLow != latLow) return true
        if (inflLow != bestInfl.lemma.lowercase(Locale.ROOT) && bestLex.pos !in CLOSED_POS) {
            return !(bestLex.pos == "noun" &&
                lexLow == latLow &&
                bestLex.freqRank < 1200 &&
                bestInfl.pos != "noun")
        }
        return false
    }

    private fun buildInflEntry(
        raw: String,
        latLow: String,
        row: GrammarInflRow,
        isCyr: Boolean,
        hasDigraph: Boolean,
    ): UniversalEntry {
        val lemAll = srLex(foldSr(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val asp = base?.let { extractJsonField(it.extraJson, "asp") }.orEmpty()
        val fr = humanSrFeats(row.features, asp)
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val exC = buildList {
            if (fr.features["case"] != null) add("sr:seven_cases_voc")
            if (hasDigraph) add("sr:dual_script_digraphs")
        }
        return buildSrEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards =
                    enrichCardsSr(
                        cardsForIds(fr.cardIds),
                        latLow,
                        row.pos,
                        hasDigraph = hasDigraph,
                    ),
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
                paradigm = if (row.pos == "verb") srParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = base?.usageNotes.orEmpty(),
                        extraNote = base?.preferredNote.orEmpty(),
                        extraConcepts = exC,
                    ),
            ),
            isCyr = isCyr,
        )
    }

    private fun buildLexEntry(
        raw: String,
        latLow: String,
        row: GrammarLexRow,
        bestInfl: GrammarInflRow?,
        isCyr: Boolean,
        hasDigraph: Boolean,
    ): UniversalEntry {
        val gen = extractJsonField(row.extraJson, "gen")
        val asp = extractJsonField(row.extraJson, "asp")
        var fDict = LinkedHashMap<String, String>()
        val fCards = mutableListOf<String>()
        var fLbl = row.subpos
        if (gen.isNotEmpty()) fDict["gen"] = gen
        if (asp.isNotEmpty()) {
            fDict["asp"] = asp
            fCards += if (asp == "pfv") "sr:asp:PFV" else "sr:asp:IPFV"
        }
        if (
            bestInfl != null &&
                bestInfl.surf.lowercase(Locale.ROOT) == latLow &&
                bestInfl.pos == row.pos
        ) {
            val fr = humanSrFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            fCards += fr.cardIds
            fLbl = fr.label
        }
        val exC = if (hasDigraph) listOf("sr:dual_script_digraphs") else emptyList()
        return buildSrEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards =
                    enrichCardsSr(cardsForIds(fCards), latLow, row.pos, hasDigraph = hasDigraph),
                subpos = fLbl,
                features = fDict,
                paradigm = if (row.pos == "verb") srParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                        extraConcepts = exC,
                    ),
            ),
            isCyr = isCyr,
        )
    }

    private fun productiveFallbackSr(
        raw: String,
        latLow: String,
        isCyr: Boolean,
        hasDigraph: Boolean,
    ): UniversalEntry? {
        if (latLow.length < 4) return null
        for (rule in CASE_FALLBACK_SR) {
            if (!latLow.endsWith(rule.suffix) || latLow.length <= rule.suffix.length + 2) continue
            val st = foldSr(latLow.dropLast(rule.suffix.length))
            for (cand in listOf(st, "${st}a", "${st}o", "${st}e", "${st}i")) {
                val b = srLex(cand).firstOrNull { it.pos in FALLBACK_POS } ?: continue
                val caseId = rule.features["case"]?.uppercase(Locale.ROOT)?.let { "sr:case:$it" }
                val cids = if (caseId != null) listOf(caseId) else emptyList()
                return buildSrEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards =
                            enrichCardsSr(
                                cardsForIds(cids),
                                latLow,
                                b.pos,
                                hasDigraph = hasDigraph,
                            ),
                        subpos = rule.label,
                        features = rule.features,
                        meta = V2NotesConcepts(extraConcepts = listOf("sr:seven_cases_voc")),
                    ),
                    isCyr = isCyr,
                )
            }
        }
        return null
    }

    companion object {
        private val DIGRAPHS_SR = listOf("lj", "nj", "dž")
        private val KNOWN_FUSED_INFS =
            setOf(
                "biti",
                "raditi",
                "videti",
                "znati",
                "imati",
                "poslati",
                "kupiti",
                "uzeti",
                "čuti",
                "pričati",
                "zvati",
            )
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
        private val VOC_PREVS_SR =
            setOf(
                "ćao",
                "ej",
                "dragi",
                "draga",
                "moj",
                "moja",
                "hej",
                "poštovani",
                "gospodine",
                "oj",
                ",",
            )
        private val PREP_TARGET_POS = setOf("noun", "adj", "pron")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val FALLBACK_POS = setOf("noun", "adj", "propn")
    }
}
