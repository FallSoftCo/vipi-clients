package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.BnGrammarRules.BN_ATTRIBUTION
import co.fallsoft.vipi.immersion.BnGrammarRules.BN_CHAR_RE
import co.fallsoft.vipi.immersion.BnGrammarRules.CASE_SUFFIXES_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.CLASSIFIERS_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.CLF_TAILS_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.CLOSED_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.FUSED_PRON_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.HIGH_TO_MID_STEM_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.IRREG_VERBS_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.LIGHT_VERBS_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.LIGHT_VERB_HEADS_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.NUM_RE_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.POSTPOSITIONS_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.PUNCT_RE_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.TOKEN_RE_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.VERB_ENDINGS_BN
import co.fallsoft.vipi.immersion.BnGrammarRules.foldBn
import co.fallsoft.vipi.immersion.BnGrammarRules.humanBnFeats
import co.fallsoft.vipi.immersion.BnGrammarRules.normBn
import co.fallsoft.vipi.immersion.BnGrammarRules.romanizeBn
import co.fallsoft.vipi.immersion.BnGrammarRules.translateBengaliDigits
import java.io.File
import java.util.Locale

/**
 * Offline Bengali / Bangla (`bn`, বাংলা + IAST) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class BnGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = BN_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("bn", dbFile))

    private data class BnPeelState(
        val raw: String,
        val norm: String,
        val rom: String,
        var work: String,
        val trailMorphs: MutableList<MorphemePiece>,
        val trailCards: MutableList<String>,
        val feats: LinkedHashMap<String, String>,
    )

    private fun bnLex(norm: String): List<GrammarLexRow> = queryLexIndic(norm, closedFreqCap = 1200)

    private fun bnInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces = tokenizeBengali(text)
        val tokens = ArrayList<UniversalToken>(rawPieces.size)
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        resolveBengaliPieces(rawPieces, tokens, regFlags)

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldBn(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined)
        val constructions = detectConstructions(tokens, wordIdxs)
        val pols = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.features?.get("polite") }
        val regStatus = finalizeBengaliRegister(pols, regFlags, constructions)
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun tokenizeBengali(text: String): List<V2RawPiece> =
        scanStandardChunks(text, TOKEN_RE_BN) { v, st, en ->
            val kind =
                when {
                    PUNCT_RE_BN.matches(v) -> "punct"
                    NUM_RE_BN.matches(v) -> "num_tok"
                    BN_CHAR_RE.containsMatchIn(v) -> "word"
                    else -> "other"
                }
            listOf(V2RawPiece(kind, v, st, en))
        }

    private fun resolveBengaliPieces(
        rawPieces: List<V2RawPiece>,
        tokens: MutableList<UniversalToken>,
        regFlags: MutableList<UniversalRegisterFlag>,
    ) {
        val wIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val pieceToOrd = HashMap<Int, Int>(wIdxs.size)
        wIdxs.forEachIndexed { ord, pi -> pieceToOrd[pi] = ord }

        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> {
                    val ascii = translateBengaliDigits(piece.raw)
                    tokens +=
                        buildNumberToken(piece, ascii, "bn:pos:propn_num", includeReading = true)
                }
                else -> {
                    val ord = pieceToOrd[pi] ?: 0
                    val prevW = if (ord > 0) rawPieces[wIdxs[ord - 1]].raw else ""
                    val nextW = if (ord + 1 < wIdxs.size) rawPieces[wIdxs[ord + 1]].raw else ""
                    val norm = foldBn(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim =
                        analyzeWord(piece.raw, prevW, nextW)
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
    }

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        val short = rm.stdEquiv.take(18)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rm.localForm,
                pos = "intj",
                shortGloss = short,
                senses = listOf(rm.note),
                cards = cardsForIds("bn:polite:kinship"),
                reading = if (raw.length <= 128) romanizeBn(raw) else "",
                subpos = vLow,
                morphemes = listOf(MorphemePiece(raw, short, "chat")),
                features = mapOf("register" to vLow),
                meta =
                    V2NotesConcepts(
                        extraNote = rm.note,
                        extraConcepts = listOf("core:register", "core:discourse_marker"),
                    ),
            )
        )
    }

    private fun bnParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            out["verbal_noun"] = lemma
            if (lemma.endsWith(NORM_OYA) && lemma.length >= 4) {
                val st = lemma.dropLast(3)
                out["pres_1"] = "${st}ই"
                out["pres_apni"] = "${st}ন"
            } else if (lemma.endsWith("া") && lemma.length >= 3) {
                val st = lemma.dropLast(1)
                out["stem"] = st
                out["pres_1"] = "${st}ি"
                out["pres_tumi"] = "${st}ো"
                out["pres_tui"] = "${st}িস"
                out["pres_apni"] = "${st}েন"
                out["fut_1"] = "${st}ব"
            }
            out
        }

    private fun enrichCardsBn(
        initial: List<UniversalCard>,
        norm: String,
        pos: String,
    ): List<UniversalCard> {
        if (initial.isNotEmpty()) return initial
        val cid =
            if (pos == "part") {
                if (norm in NEG_PARTICLES) "bn:part:neg" else "bn:part:focus"
            } else {
                FALLBACK_CARDS[pos] ?: "bn:pos:noun"
            }
        return cardsForIds(cid)
    }

    private fun findVerbLemma(stem: String): GrammarLexRow? {
        val cands = ArrayList<String>(7)
        HIGH_TO_MID_STEM_BN[stem]?.let(cands::add)
        cands += "${stem}া"
        cands += "${stem}$NORM_OYA"
        cands += "${stem}নো"
        if ('ি' in stem) cands += stem.replaceFirst('ি', 'ে') + "া"
        if ('ু' in stem) cands += stem.replaceFirst('ু', 'ো') + "া"
        if ('ে' in stem) cands += stem.replaceFirst('ে', 'া') + "া"
        for (c in cands) {
            val hit = bnLex(foldBn(c)).firstOrNull { it.pos == "verb" || it.pos == "aux" }
            if (hit != null) return hit
        }
        return null
    }

    private fun restoreBnNominal(st: String): List<GrammarLexRow> {
        val direct = bnLex(st).filter { it.pos in NOMINAL_POS }
        if (direct.isNotEmpty()) return direct
        for (alt in listOf(st.replace('ন', 'ণ'), st.replace('স', 'ষ'), st.replace('শ', 'ষ'))) {
            if (alt != st) {
                val hit = bnLex(alt).filter { it.pos in NOMINAL_POS }
                if (hit.isNotEmpty()) return hit
            }
        }
        return emptyList()
    }

    private fun analyzeWord(raw: String, prevRaw: String, nextRaw: String): UniversalEntry? {
        val norm = foldBn(raw)
        if (norm.isEmpty()) return null
        val romAuto = if (raw.length <= 128) romanizeBn(raw) else ""

        analyzeContextO(raw, norm, prevRaw, nextRaw)?.let {
            return it
        }
        analyzeFusedIrregOrClosedBn(raw, norm, romAuto)?.let {
            return it
        }
        if (norm.length in 4..64 && CLF_TAILS_BN.any(norm::endsWith)) {
            val peeledClf = peelBengaliMorphology(raw, norm, romAuto)
            if (peeledClf != null && peeledClf.morphemes.any { it.role == "classifier" }) {
                return peeledClf
            }
        }
        analyzeLexOrInflBn(raw, norm, romAuto)?.let {
            return it
        }
        if (norm.length > 64) return null
        return peelBengaliMorphology(raw, norm, romAuto)
    }

    private fun analyzeContextO(
        raw: String,
        norm: String,
        prevRaw: String,
        nextRaw: String,
    ): UniversalEntry? {
        if (norm != NORM_O || prevRaw.isEmpty() || nextRaw.isEmpty()) return null
        val nextN = foldBn(nextRaw)
        if (nextN in O_SKIP_NEXT) return null
        val prevTop = bnLex(foldBn(prevRaw)).firstOrNull() ?: return null
        val nextTop = bnLex(nextN).firstOrNull() ?: return null
        if (prevTop.pos !in O_COORD_POS || nextTop.pos !in O_COORD_POS) return null
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = norm,
                pos = "conj",
                shortGloss = "and",
                senses = listOf("coordinating conjunction ‘and’"),
                cards = cardsForIds("bn:conj:core"),
                reading = "o",
                subpos = "coord",
                morphemes = listOf(MorphemePiece(raw, "and", "conj")),
            )
        )
    }

    private fun analyzeFusedIrregOrClosedBn(
        raw: String,
        norm: String,
        romAuto: String,
    ): UniversalEntry? {
        FUSED_PRON_BN[norm]?.let { sp ->
            val fd = LinkedHashMap<String, String>()
            if ("gen" in sp.subpos) fd["case"] = "gen"
            else if ("obj" in sp.subpos) fd["case"] = "acc"
            when {
                "hon" in sp.subpos -> fd["polite"] = "apni"
                "fam" in sp.subpos -> fd["polite"] = "tumi"
                "int" in sp.subpos -> fd["polite"] = "tui"
            }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} (${sp.lemma})"),
                    cards = cardsForIds(sp.card1, sp.card2),
                    reading = romAuto,
                    subpos = sp.subpos,
                    morphemes =
                        listOf(
                            MorphemePiece(sp.stemDisp, sp.lemma, "pron"),
                            MorphemePiece(sp.sufDisp, sp.sufGloss, "case"),
                        ),
                    features = fd,
                    meta =
                        V2NotesConcepts(
                            extraNote = "Inflected pronoun of ${sp.lemma} (${sp.subpos}).",
                            extraConcepts =
                                if ("polite" in fd) listOf("bn:four_tier_politeness")
                                else emptyList(),
                        ),
                )
            )
        }
        IRREG_VERBS_BN[norm]?.let { sp ->
            val cards = enrichCardsBn(cardsForIds(sp.cardId), norm, sp.pos)
            val unote = firstUsageNote(bnLex(sp.lemma)).ifEmpty { firstUsageNote(bnLex(norm)) }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} (${sp.lemma})"),
                    cards = cards,
                    reading = romAuto,
                    subpos = sp.subpos,
                    morphemes = listOf(MorphemePiece(raw, sp.gloss, sp.pos)),
                    features = sp.features,
                    paradigm = if (sp.pos == "verb") bnParadigm(sp.lemma) else emptyMap(),
                    meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
                )
            )
        }
        return analyzeClosedBn(raw, norm, romAuto)
    }

    private fun analyzeClosedBn(raw: String, norm: String, romAuto: String): UniversalEntry? {
        val sp = CLOSED_BN[norm] ?: return null
        val cards = enrichCardsBn(cardsForIds(sp.cardId), norm, sp.pos)
        val unote = firstUsageNote(bnLex(norm)).ifEmpty { firstUsageNote(bnLex(sp.lemma)) }
        val fd = LinkedHashMap<String, String>()
        when (norm) {
            NORM_APNI,
            NORM_TINI -> fd["polite"] = "apni"
            NORM_TUMI -> fd["polite"] = "tumi"
            NORM_TUI -> fd["polite"] = "tui"
        }
        val morphs =
            if (sp.subpos.startsWith("num+")) {
                val clfPart =
                    if (NUM_CLF_2_TAILS.any(raw::endsWith)) raw.takeLast(2) else raw.takeLast(1)
                listOf(
                    MorphemePiece(sp.lemma, sp.lemma, "num"),
                    MorphemePiece(clfPart, "classifier", "classifier"),
                )
            } else {
                listOf(MorphemePiece(raw, sp.gloss, sp.pos))
            }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = sp.lemma,
                pos = sp.pos,
                shortGloss = sp.gloss,
                senses = listOf("${sp.gloss} (${sp.lemma})"),
                cards = cards,
                reading = romAuto,
                subpos = sp.subpos,
                morphemes = morphs,
                features = fd,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun analyzeLexOrInflBn(raw: String, norm: String, romAuto: String): UniversalEntry? {
        val lexAll = bnLex(norm)
        val inflAll = bnInfl(norm)
        val bestLex = lexAll.firstOrNull()
        val bestInfl = inflAll.firstOrNull()
        if (
            bestLex != null &&
                (bestInfl == null || bestLex.freqRank <= 30000 || bestLex.pos in PREFER_LEX_POS)
        ) {
            val cards = enrichCardsBn(emptyList(), norm, bestLex.pos)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = bestLex.lemma,
                    pos = bestLex.pos,
                    shortGloss = bestLex.shortGloss,
                    senses = splitSenses(bestLex.senses, 3),
                    cards = cards,
                    reading = bestLex.reading.ifEmpty { romAuto },
                    subpos = bestLex.subpos,
                    morphemes = listOf(MorphemePiece(raw, bestLex.shortGloss, bestLex.pos)),
                    paradigm = if (bestLex.pos == "verb") bnParadigm(bestLex.lemma) else emptyMap(),
                    meta =
                        V2NotesConcepts(
                            usageNotes = bestLex.usageNotes,
                            extraNote = bestLex.preferredNote,
                        ),
                )
            )
        }
        val chosenInfl = inflAll.firstOrNull { ';' in it.features } ?: bestInfl ?: return null
        return buildFromInflBn(raw, norm, romAuto, chosenInfl)
    }

    private fun buildFromInflBn(
        raw: String,
        norm: String,
        romAuto: String,
        infl: GrammarInflRow,
    ): UniversalEntry {
        val lemRows = bnLex(foldBn(infl.lemma))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(infl.lemma)
        val unote = base?.usageNotes.orEmpty()
        val (fDict, fCards, fLbl) = humanBnFeats(infl.features)
        if (infl.pos == "verb" && "polite" !in fDict) {
            when {
                TUI_INFL_TAILS.any(norm::endsWith) -> {
                    fDict["polite"] = "tui"
                    fCards += "bn:polite:verbs"
                }
                APNI_INFL_TAILS.any(norm::endsWith) -> {
                    fDict["polite"] = "apni"
                    fCards += "bn:polite:verbs"
                }
                TUMI_INFL_TAILS.any(norm::endsWith) -> {
                    fDict["polite"] = "tumi"
                    fCards += "bn:polite:verbs"
                }
            }
        }
        val cards = enrichCardsBn(cardsForIds(fCards), norm, infl.pos)
        val mGloss = if (fLbl.isNotEmpty()) "$short ($fLbl)" else short
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = infl.lemma,
                pos = infl.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                reading = romAuto,
                subpos = fLbl,
                morphemes = listOf(MorphemePiece(raw, mGloss, infl.pos)),
                features = fDict,
                paradigm = if (infl.pos == "verb") bnParadigm(infl.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            if ("polite" in fDict) listOf("bn:four_tier_politeness")
                            else emptyList(),
                    ),
            )
        )
    }

    private fun peelBengaliMorphology(raw: String, norm: String, rom: String): UniversalEntry? {
        val st =
            BnPeelState(raw, norm, rom, norm, mutableListOf(), mutableListOf(), LinkedHashMap())
        peelFocusCliticBn(st)?.let {
            return it
        }
        peelNominalChainBn(st)?.let {
            return it
        }
        return peelVerbEndingsBn(st)
    }

    private fun peelFocusCliticBn(st: BnPeelState): UniversalEntry? {
        for ((fSuf, fGl) in FOCUS_CLITICS_BN) {
            if (st.work.endsWith(fSuf) && st.work.length >= 4) {
                val baseTry = st.work.dropLast(fSuf.length)
                val validBase =
                    bnLex(baseTry).isNotEmpty() ||
                        bnInfl(baseTry).isNotEmpty() ||
                        baseTry in FUSED_PRON_BN ||
                        baseTry in CLOSED_BN ||
                        CASE_SUFFIXES_BN.any { baseTry.endsWith(it.normSuf) } ||
                        CLASSIFIERS_BN.any { baseTry.endsWith(it.normSuf) }
                if (validBase) {
                    st.work = baseTry
                    st.trailMorphs.add(0, MorphemePiece(fSuf, fGl, "focus_clitic"))
                    st.trailCards += "bn:part:focus"
                    break
                }
            }
        }
        if (st.trailMorphs.isEmpty()) return null
        FUSED_PRON_BN[st.work]?.let { sp ->
            val cards = cardsForIds(listOf(sp.card1, sp.card2) + st.trailCards)
            return buildEntry(
                V2EntrySpec(
                    surface = st.raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} + focus clitic"),
                    cards = cards,
                    reading = st.rom,
                    subpos = sp.subpos,
                    morphemes =
                        listOf(
                            MorphemePiece(sp.stemDisp, sp.lemma, "pron"),
                            MorphemePiece(sp.sufDisp, sp.sufGloss, "case"),
                        ) + st.trailMorphs,
                    meta = V2NotesConcepts(extraConcepts = listOf("core:clitic")),
                )
            )
        }
        CLOSED_BN[st.work]?.let { sp ->
            val cards = cardsForIds(listOf(sp.cardId) + st.trailCards)
            return buildEntry(
                V2EntrySpec(
                    surface = st.raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} + focus clitic"),
                    cards = cards,
                    reading = st.rom,
                    subpos = sp.subpos,
                    morphemes = listOf(MorphemePiece(st.work, sp.gloss, sp.pos)) + st.trailMorphs,
                    meta = V2NotesConcepts(extraConcepts = listOf("core:clitic")),
                )
            )
        }
        return null
    }

    private fun peelNominalChainBn(st: BnPeelState): UniversalEntry? {
        var cur = st.work
        var caseM: MorphemePiece? = null
        var clfM: MorphemePiece? = null

        for (cs in CASE_SUFFIXES_BN) {
            if (cur.endsWith(cs.normSuf) && cur.length > cs.normSuf.length + 1) {
                val cand = cur.dropLast(cs.normSuf.length)
                if (
                    restoreBnNominal(cand).isNotEmpty() ||
                        CLASSIFIERS_BN.any { cand.endsWith(it.normSuf) }
                ) {
                    cur = cand
                    caseM = MorphemePiece(cs.rawSuf, cs.gloss, "case")
                    st.feats["case"] = cs.tag
                    st.trailCards.add(0, cs.cardId)
                    break
                }
            }
        }
        if (caseM == null) {
            val matraHit = peelMatraCaseOrVerbalNounGenBn(st, cur)
            if (matraHit.second != null) return matraHit.second
            if (matraHit.first != null) {
                cur = matraHit.first!!.first
                caseM = matraHit.first!!.second
            }
        }
        for (cl in CLASSIFIERS_BN) {
            if (cur.endsWith(cl.normSuf) && cur.length > cl.normSuf.length) {
                val cand = cur.dropLast(cl.normSuf.length)
                if (restoreBnNominal(cand).isNotEmpty() || cand in CLOSED_BN) {
                    cur = cand
                    clfM = MorphemePiece(cl.rawSuf, cl.gloss, "classifier")
                    st.feats["def"] = "def"
                    if ("pl." in cl.gloss) st.feats["num"] = "pl"
                    st.trailCards.add(0, cl.cardId)
                    break
                }
            }
        }
        if (clfM == null && caseM == null && st.trailMorphs.isEmpty()) return null
        val lx =
            restoreBnNominal(cur).ifEmpty {
                if (st.trailMorphs.isNotEmpty() && clfM == null && caseM == null) bnLex(cur)
                else emptyList()
            }
        val b = lx.firstOrNull() ?: return null
        val morphs = mutableListOf(MorphemePiece(b.surf, b.shortGloss, b.pos))
        if (clfM != null) morphs += clfM
        if (caseM != null) morphs += caseM
        morphs += st.trailMorphs
        val cards = enrichCardsBn(cardsForIds(st.trailCards), st.norm, b.pos)
        val subParts = listOfNotNull(clfM?.gloss, caseM?.gloss).joinToString(" + ")
        return buildEntry(
            V2EntrySpec(
                surface = st.raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses, 3),
                cards = cards,
                reading = st.rom,
                subpos = subParts,
                morphemes = morphs,
                features = st.feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = b.usageNotes,
                        extraConcepts =
                            listOf(
                                if (clfM != null) "bn:classifier_enclitics"
                                else "bn:zero_gender_case_suffixes"
                            ),
                    ),
            )
        )
    }

    private fun peelMatraCaseOrVerbalNounGenBn(
        st: BnPeelState,
        cur: String,
    ): Pair<Pair<String, MorphemePiece>?, UniversalEntry?> {
        for (mc in MATRA_CASES_BN) {
            if (cur.endsWith(mc.normSuf) && cur.length > mc.normSuf.length + 1) {
                val cand = cur.dropLast(mc.normSuf.length)
                if (restoreBnNominal(cand).isNotEmpty()) {
                    st.feats["case"] = mc.tag
                    st.trailCards.add(0, mc.cardId)
                    return (cand to MorphemePiece(mc.rawSuf, mc.gloss, "case")) to null
                }
            }
        }
        if (cur.endsWith("ার") && cur.length >= 4) {
            val vnCand = cur.dropLast(1)
            val b = bnLex(vnCand).firstOrNull { it.pos == "verb" || it.pos == "noun" }
            if (b != null) {
                val cards =
                    enrichCardsBn(
                        cardsForIds(listOf("bn:case:gen", "bn:form:nonfin") + st.trailCards),
                        st.norm,
                        b.pos,
                    )
                val entry =
                    buildEntry(
                        V2EntrySpec(
                            surface = st.raw,
                            lemma = b.lemma,
                            pos = b.pos,
                            shortGloss = b.shortGloss,
                            senses = splitSenses(b.senses, 3),
                            cards = cards,
                            reading = st.rom,
                            subpos = "verbal noun + gen. -র",
                            morphemes =
                                listOf(
                                    MorphemePiece(b.surf, b.shortGloss, b.pos),
                                    MorphemePiece("র", "genitive", "case"),
                                ) + st.trailMorphs,
                            features = mapOf("case" to "gen", "form" to "ger"),
                            paradigm = if (b.pos == "verb") bnParadigm(b.lemma) else emptyMap(),
                            meta =
                                V2NotesConcepts(
                                    usageNotes = b.usageNotes,
                                    extraNote = b.usageNotes,
                                    extraConcepts = listOf("bn:zero_gender_case_suffixes"),
                                ),
                        )
                    )
                return null to entry
            }
        }
        return null to null
    }

    private fun peelVerbEndingsBn(st: BnPeelState): UniversalEntry? {
        for (rule in VERB_ENDINGS_BN) {
            if (!st.work.endsWith(rule.normSuf) || st.work.length <= rule.normSuf.length) continue
            val stem = st.work.dropLast(rule.normSuf.length)
            val b = findVerbLemma(stem) ?: continue
            val cards =
                enrichCardsBn(cardsForIds(listOf(rule.cardId) + st.trailCards), st.norm, b.pos)
            return buildEntry(
                V2EntrySpec(
                    surface = st.raw,
                    lemma = b.lemma,
                    pos = b.pos,
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses, 3),
                    cards = cards,
                    reading = st.rom,
                    subpos = rule.label,
                    morphemes =
                        listOf(
                            MorphemePiece(stem, b.shortGloss, "verb_stem"),
                            MorphemePiece(rule.dispSuf, rule.label, "ending"),
                        ) + st.trailMorphs,
                    features = rule.features,
                    paradigm = bnParadigm(b.lemma),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote = b.usageNotes,
                            conceptPos = "verb",
                            extraConcepts =
                                if ("polite" in rule.features) listOf("bn:four_tier_politeness")
                                else emptyList(),
                        ),
                )
            )
        }
        return null
    }

    private fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): MutableList<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        var genSubjWi = -1
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary
            val w1n = foldBn(tokens[wi].raw)
            val f1 = p1?.features.orEmpty()
            val m1 = p1?.morphemes.orEmpty()

            if (m1.any { it.role == "classifier" }) {
                out +=
                    ClauseBracket(
                        "classifier_enclitic",
                        "-টা/-গুলো clf",
                        "Bengali classifier enclitic (${tokens[wi].raw})",
                        tokens[wi].raw,
                        "Classifier enclitic attached to “${p1?.lemma}” marking definiteness or counted quantity.",
                        wi,
                        wi,
                    )
            }
            if (f1["case"] == "gen" && p1?.pos == "pron") genSubjWi = wi
            if (genSubjWi in 0 until wi && (p1?.lemma == NORM_LAGA || w1n == NORM_DORKAR)) {
                out +=
                    ClauseBracket(
                        "genitive_experiencer",
                        "আমার + লাগা",
                        "Genitive experiencer subject (${tokens[genSubjWi].raw} … ${tokens[wi].raw})",
                        "${tokens[genSubjWi].raw} … ${tokens[wi].raw}",
                        "Bengali marks the experiencer of feelings/needs in the genitive (“${tokens[genSubjWi].raw}”) with 3rd-person “${tokens[wi].raw}”.",
                        genSubjWi,
                        wi,
                    )
                genSubjWi = -1
            }
            if (k + 1 < wordIdxs.size) {
                appendPairConstructions(tokens, wi, wordIdxs[k + 1], w1n, p1, f1, out)
            }
        }
        return out
    }

    private fun appendPairConstructions(
        tokens: List<UniversalToken>,
        wi: Int,
        wj: Int,
        w1n: String,
        p1: UniversalEntry?,
        f1: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        val p2 = tokens[wj].primary
        val w2n = foldBn(tokens[wj].raw)
        if (w1n in LIGHT_VERB_HEADS_BN && p2?.lemma in LIGHT_VERBS_BN) {
            out +=
                ClauseBracket(
                    "conjunct_light_verb",
                    "light verb",
                    "Conjunct light verb (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Nominal/adjectival head “${tokens[wi].raw}” + light verb “${p2?.lemma}” (“${tokens[wj].raw}”).",
                    wi,
                    wj,
                )
        }
        if (p1?.pos == "verb" && w2n in NEG_PARTICLES) {
            out +=
                ClauseBracket(
                    "post_verbal_negation",
                    "verb + না",
                    "Post-verbal negation (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Unlike Hindi/Spanish, Bengali places negation “${tokens[wj].raw}” AFTER the conjugated verb “${tokens[wi].raw}”.",
                    wi,
                    wj,
                )
        }
        if (f1["case"] == "gen" && w2n in POSTPOSITIONS_BN) {
            out +=
                ClauseBracket(
                    "genitive_postposition",
                    "-র + postp",
                    "Genitive-governed postposition (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Bengali postposition “${tokens[wj].raw}” governs genitive -র/-এর on “${tokens[wi].raw}”.",
                    wi,
                    wj,
                )
        }
    }

    private fun finalizeBengaliRegister(
        pols: Set<String>,
        regFlags: List<UniversalRegisterFlag>,
        constructions: MutableList<ClauseBracket>,
    ): String {
        if ("apni" in pols) {
            constructions +=
                ClauseBracket(
                    "politeness_apni",
                    "আপনি hon.",
                    "Honorific আপনি register (-এন / -উন)",
                    "আপনি",
                    "Uses respectful আপনি/তিনি pronoun tier and/or honorific -এন/-উন verb conjugation.",
                )
        } else if ("tui" in pols) {
            constructions +=
                ClauseBracket(
                    "politeness_tui",
                    "তুই int.",
                    "Intimate তুই register (-ইস)",
                    "তুই",
                    "Uses intimate তুই pronoun tier and/or -ইস/-ছিস/-বি verb conjugation.",
                )
        }
        return when {
            regFlags.isNotEmpty() -> "chat_slang_detected"
            "apni" in pols -> "honorific_apni"
            "tui" in pols -> "intimate_tui"
            "tumi" in pols -> "familiar_tumi"
            else -> "standard"
        }
    }

    companion object {
        private val NORM_OYA = normBn("ওয়া")
        private val NORM_O = normBn("ও")
        private val NORM_APNI = normBn("আপনি")
        private val NORM_TINI = normBn("তিনি")
        private val NORM_TUMI = normBn("তুমি")
        private val NORM_TUI = normBn("তুই")
        private val NORM_LAGA = normBn("লাগা")
        private val NORM_DORKAR = normBn("দরকার")
        private val NEG_PARTICLES = setOf(normBn("না"), normBn("নি"), normBn("নাই"))
        private val O_SKIP_NEXT =
            setOf(normBn("কি"), normBn("কী"), normBn("কেমন"), normBn("কোথায়"))
        private val O_COORD_POS = setOf("noun", "propn", "adj")
        private val NOMINAL_POS = setOf("noun", "propn", "num", "adj", "pron")
        private val PREFER_LEX_POS = setOf("noun", "adj", "adv", "prep", "propn", "num")
        private val NUM_CLF_2_TAILS = listOf("টা", "টি", "টো", "টে", "জন")
        private val TUI_INFL_TAILS = listOf("িস", "ছিস", "লি", "বি").map(::normBn)
        private val APNI_INFL_TAILS = listOf("েন", "ুন", "ছেন", "লেন", "বেন").map(::normBn)
        private val TUMI_INFL_TAILS = listOf("ো", "ছো", "েছো").map(::normBn)
        private val FOCUS_CLITICS_BN = listOf("ই" to "only (emph.)", "ও" to "also / even")
        private val MATRA_CASES_BN =
            listOf(
                BnGrammarRules.BnCaseRule("এর", normBn("ের"), "genitive", "gen", "bn:case:gen"),
                BnGrammarRules.BnCaseRule("এতে", normBn("েতে"), "locative", "loc", "bn:case:loc"),
                BnGrammarRules.BnCaseRule("এ", normBn("ে"), "loc / inst", "loc", "bn:case:loc"),
            )
        private val FALLBACK_CARDS =
            mapOf(
                "prep" to "bn:postp:core",
                "pron" to "bn:pron:core",
                "det" to "bn:pron:core",
                "conj" to "bn:conj:core",
                "conj_sub" to "bn:conj:core",
                "adj" to "bn:pos:adj",
                "adv" to "bn:pos:adv",
                "intj" to "bn:pos:adv",
                "propn" to "bn:pos:propn_num",
                "num" to "bn:pos:propn_num",
                "aux" to "bn:verb:modal",
                "verb" to "bn:tense:pres",
            )
    }
}
