package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.MrGrammarRules.ATTACHED_POSTP_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.CLOSED_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.FALLBACK_CARDS_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.FOCUS_CLITICS_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.FUSED_PRON_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.IRREG_OBLIQUE_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.IRREG_VERBS_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.MR_ATTRIBUTION
import co.fallsoft.vipi.immersion.MrGrammarRules.MR_CHAR_RE
import co.fallsoft.vipi.immersion.MrGrammarRules.NUM_RE_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.PLURAL_RULES_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.PUNCT_RE_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.TOKEN_RE_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.VERB_ENDINGS_MR
import co.fallsoft.vipi.immersion.MrGrammarRules.detectConstructionsMr
import co.fallsoft.vipi.immersion.MrGrammarRules.foldMr
import co.fallsoft.vipi.immersion.MrGrammarRules.romanizeMr
import co.fallsoft.vipi.immersion.MrGrammarRules.translateDevanagariDigits
import java.io.File
import java.util.Locale

/**
 * Offline Marathi (`mr`, मराठी Devanagari + IAST) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class MrGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = MR_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("mr", dbFile))

    private fun mrLex(norm: String): List<GrammarLexRow> = queryLexIndic(norm, closedFreqCap = 1200)

    private fun mrParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            out["infinitive"] = lemma
            if (lemma.endsWith("णे") && lemma.length >= 3) {
                val st = lemma.dropLast(2)
                out["stem"] = st
                out["pres_m"] = "${st}तो"
                out["pres_f"] = "${st}ते"
                out["fut_1s"] = "${st}ईन"
                out["hort_1pl"] = "${st}ऊया"
            }
            out
        }

    private fun enrichCardsMr(
        initial: List<UniversalCard>,
        norm: String,
        lem: String,
        pos: String,
    ): List<UniversalCard> {
        if (initial.isNotEmpty()) return initial
        val cid =
            when (pos) {
                "prep" -> if (norm in CHA_FORMS) "mr:postp:cha" else "mr:postp:attached"
                "verb" ->
                    if (lem.endsWith("णे") && norm.endsWith("णे")) "mr:form:nonfin"
                    else "mr:aspect:pfv"
                else -> FALLBACK_CARDS_MR[pos] ?: "mr:pos:noun"
            }
        return cardsForIds(cid)
    }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_MR) { v, startU16, endU16 ->
                val kind =
                    when {
                        PUNCT_RE_MR.matches(v) -> "punct"
                        NUM_RE_MR.matches(v) -> "num_tok"
                        MR_CHAR_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, startU16, endU16))
            }
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        resolveMrPieces(rawPieces, tokens, regFlags)

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldMr(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined)
        val constructions = detectConstructionsMr(tokens, wordIdxs)
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                "तुम्ही" in lemsSeen || "आपण" in lemsSeen -> "polite_tumhi"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun resolveMrPieces(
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
                    val ascii = translateDevanagariDigits(piece.raw)
                    tokens +=
                        buildNumberToken(piece, ascii, "mr:pos:propn_num", includeReading = true)
                }
                else -> {
                    val ord = pieceToOrd[pi] ?: 0
                    val nextW = if (ord + 1 < wIdxs.size) rawPieces[wIdxs[ord + 1]].raw else ""
                    val nxtPiece = if (pi + 1 < rawPieces.size) rawPieces[pi + 1] else null
                    val clauseEnd =
                        nxtPiece == null ||
                            (nxtPiece.kind == "punct" && "?" in nxtPiece.raw) ||
                            nxtPiece.kind == "protected" ||
                            nxtPiece.kind == "other"
                    tokens += resolveMrWordToken(piece, nextW, clauseEnd, regFlags)
                }
            }
        }
    }

    private fun resolveMrWordToken(
        piece: V2RawPiece,
        nextW: String,
        clauseEnd: Boolean,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldMr(piece.raw)
        val rm = support.regMarkers[norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val prim =
            analyzeWord(piece.raw, nextW, clauseEnd)
                ?: rm?.let { buildRegFallbackMr(piece.raw, it) }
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

    private fun buildRegFallbackMr(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        val gl = rm.stdEquiv.take(18)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rm.localForm,
                pos = "intj",
                shortGloss = gl,
                senses = listOf(rm.note),
                cards = cardsForIds("mr:polite:chat"),
                reading = romanizeMr(raw),
                subpos = vLow,
                morphemes = listOf(MorphemePiece(raw, gl, "chat")),
                features = mapOf("register" to vLow),
                meta =
                    V2NotesConcepts(
                        extraNote = rm.note,
                        extraConcepts = listOf("core:register", "core:discourse_marker"),
                    ),
            )
        )
    }

    private fun analyzeWord(raw: String, nextRaw: String, isClauseEnd: Boolean): UniversalEntry? {
        val norm = foldMr(raw)
        val nextN = foldMr(nextRaw)
        val romAuto = romanizeMr(raw)

        if (norm == "का") return buildKaEntryMr(raw, isClauseEnd)
        FUSED_PRON_MR[norm]?.let {
            return buildFusedPronMr(raw, romAuto, it)
        }
        IRREG_VERBS_MR[norm]?.let {
            return buildIrregVerbMr(raw, norm, romAuto, it)
        }
        CLOSED_MR[norm]?.let {
            return buildClosedMr(raw, norm, nextN, romAuto, it)
        }

        val lexAll = mrLex(norm)
        val inflAll = queryInfl(norm, limit = 18)
        val bestLex = lexAll.firstOrNull()
        val bestInfl = inflAll.firstOrNull()
        if (
            bestLex != null &&
                (bestInfl == null || bestLex.freqRank <= 30000 || bestLex.pos in DIRECT_LEX_POS)
        ) {
            return buildDirectLexMr(raw, norm, romAuto, bestLex)
        }
        peelMarathiMorphology(raw, norm, romAuto)?.let {
            return it
        }
        return bestInfl?.let { buildInflMr(raw, norm, romAuto, it) }
    }

    private fun buildKaEntryMr(raw: String, isClauseEnd: Boolean): UniversalEntry {
        val kp = if (isClauseEnd) "part" else "adv"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "का",
                pos = kp,
                shortGloss = if (isClauseEnd) "yes/no Q?" else "why?",
                senses =
                    listOf(
                        if (isClauseEnd) "clause-final yes/no question marker"
                        else "interrogative adverb ‘why?’"
                    ),
                cards = cardsForIds("mr:part:question"),
                reading = "kā",
                subpos = if (isClauseEnd) "final Q" else "why",
                morphemes = listOf(MorphemePiece(raw, if (isClauseEnd) "Q?" else "why?", kp)),
                features = mapOf("q" to "yes"),
                meta = V2NotesConcepts(extraConcepts = listOf("core:question")),
            )
        )
    }

    private fun buildFusedPronMr(
        raw: String,
        rom: String,
        sp: MrFusedPronSpec,
    ): UniversalEntry {
        val fd = LinkedHashMap<String, String>()
        if (sp.gen.isNotEmpty()) fd["gen"] = sp.gen
        when {
            "erg" in sp.subpos -> fd["case"] = "erg"
            "dat" in sp.subpos -> fd["case"] = "dat"
            "obl" in sp.subpos -> fd["case"] = "obl"
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = sp.lemma,
                pos = sp.pos,
                shortGloss = sp.gloss,
                senses = listOf("${sp.gloss} (${sp.lemma})"),
                cards = cardsForIds(sp.card1, sp.card2),
                reading = rom,
                subpos = sp.subpos,
                morphemes =
                    listOf(
                        MorphemePiece(sp.stemDisp, sp.lemma, "pron"),
                        MorphemePiece(sp.postpDisp, sp.postpGloss, "postp"),
                    ),
                features = fd,
                meta =
                    V2NotesConcepts(
                        extraNote = "Inflected Marathi pronoun (${sp.lemma} + -${sp.postpDisp}).",
                        extraConcepts =
                            if (sp.gen.isNotEmpty()) listOf("mr:three_grammatical_genders")
                            else emptyList(),
                    ),
            )
        )
    }

    private fun buildIrregVerbMr(
        raw: String,
        norm: String,
        rom: String,
        sp: MrIrregVerbSpec,
    ): UniversalEntry {
        val cl = enrichCardsMr(cardsForIds(sp.cardId), norm, sp.lemma, sp.pos)
        val unote = firstUsageNote(mrLex(foldMr(sp.lemma))).ifEmpty { firstUsageNote(mrLex(norm)) }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = sp.lemma,
                pos = sp.pos,
                shortGloss = sp.gloss,
                senses = listOf("${sp.gloss} (${sp.lemma})"),
                cards = cl,
                reading = rom,
                subpos = sp.subpos,
                morphemes = listOf(MorphemePiece(raw, sp.gloss, sp.pos)),
                features = sp.features,
                paradigm = if (sp.lemma.endsWith("णे")) mrParadigm(sp.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = if (sp.pos == "aux") "verb" else sp.pos,
                    ),
            )
        )
    }

    private fun buildClosedMr(
        raw: String,
        norm: String,
        nextN: String,
        rom: String,
        sp: MrClosedSpec,
    ): UniversalEntry {
        var pos = sp.pos
        if (norm in DET_PRONS_MR && nextN.isNotEmpty()) {
            val nxt = mrLex(nextN).firstOrNull()
            if (nxt != null && (nxt.pos == "noun" || nxt.pos == "adj")) pos = "det"
        }
        val cl = enrichCardsMr(cardsForIds(sp.cardId), norm, sp.lemma, pos)
        val unote = firstUsageNote(mrLex(norm)).ifEmpty { firstUsageNote(mrLex(foldMr(sp.lemma))) }
        val subParts = sp.subpos.split(' ')
        val fd =
            when {
                "m" in subParts -> mapOf("gen" to "m")
                "f" in subParts -> mapOf("gen" to "f")
                "n" in subParts || "n.sg" in sp.subpos -> mapOf("gen" to "n")
                else -> emptyMap()
            }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = sp.lemma,
                pos = pos,
                shortGloss = sp.gloss,
                senses = listOf("${sp.gloss} (${sp.lemma})"),
                cards = cl,
                reading = rom,
                subpos = sp.subpos,
                morphemes = listOf(MorphemePiece(raw, sp.gloss, pos)),
                features = fd,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun buildDirectLexMr(
        raw: String,
        norm: String,
        romAuto: String,
        row: GrammarLexRow,
    ): UniversalEntry {
        val hasGen = row.subpos in GENDER_TAGS
        val fDict = if (hasGen) mapOf("gen" to row.subpos) else emptyMap()
        val cInit = if (hasGen) cardsForIds("mr:gender:three") else emptyList()
        val cards = enrichCardsMr(cInit, norm, row.lemma, row.pos)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses, 3),
                cards = cards,
                reading = row.reading.ifEmpty { romAuto },
                subpos = row.subpos,
                morphemes = listOf(MorphemePiece(raw, row.shortGloss, row.pos)),
                features = fDict,
                paradigm = if (row.pos == "verb") mrParadigm(row.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = row.usageNotes, extraNote = row.preferredNote),
            )
        )
    }

    private fun buildInflMr(
        raw: String,
        norm: String,
        romAuto: String,
        infl: GrammarInflRow,
    ): UniversalEntry {
        val lemRows = mrLex(foldMr(infl.lemma))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(infl.lemma)
        val unote = base?.usageNotes.orEmpty()
        val cards = enrichCardsMr(emptyList(), norm, infl.lemma, infl.pos)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = infl.lemma,
                pos = infl.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                reading = romAuto,
                subpos = infl.features.lowercase(Locale.ROOT).replace(';', ' '),
                morphemes = listOf(MorphemePiece(raw, short, infl.pos)),
                paradigm = if (infl.pos == "verb") mrParadigm(infl.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun restoreSamanyarupStem(obl: String): GrammarLexRow? {
        IRREG_OBLIQUE_MR[obl]?.let { irr ->
            return mrLex(foldMr(irr.lemma)).firstOrNull()
                ?: GrammarLexRow(
                    surf = irr.lemma,
                    reading = romanizeMr(irr.lemma),
                    pos = irr.pos,
                    subpos = "",
                    lemma = irr.lemma,
                    shortGloss = irr.gloss,
                    senses = irr.gloss,
                    etymo = "",
                    example = "",
                    register = "",
                    extraJson = "{}",
                    freqRank = 500,
                    usageNotes = "",
                )
        }
        for (c in buildSamanyarupCandidates(obl)) {
            val hit = mrLex(foldMr(c)).firstOrNull { it.pos in SAMANYARUP_POS }
            if (hit != null) return hit
        }
        return null
    }

    private fun buildSamanyarupCandidates(obl: String): List<String> {
        val cands = mutableListOf(obl)
        if (obl.endsWith("यां") && obl.length >= 4) {
            val b = obl.dropLast(3)
            cands += listOf("${b}ा", "${b}ी", "${b}े")
        }
        if (obl.endsWith("ां") && obl.length >= 3) {
            val b = obl.dropLast(2)
            cands += listOf(b, "${b}ा", "${b}े")
        }
        if (obl.endsWith("ीं") && obl.length >= 3) {
            val b = obl.dropLast(2)
            cands += listOf("${b}ी", b)
        }
        if (obl.endsWith("ूं") && obl.length >= 3) {
            val b = obl.dropLast(2)
            cands += listOf("${b}ू", b)
        }
        if (obl.endsWith("्या") && obl.length >= 4) {
            val b = obl.dropLast(3)
            cands += listOf("${b}ा", "${b}े", "${b}ी", b)
        }
        if (obl.endsWith("ा") && obl.length >= 3) {
            val b = obl.dropLast(1)
            cands += listOf(b, "${b}े")
        }
        if (obl.endsWith("शा") && obl.length >= 3) cands += obl.dropLast(2) + "सा"
        if (obl.endsWith("े") && obl.length >= 3) {
            val b = obl.dropLast(1)
            cands += listOf(b, "${b}ा")
        }
        if (obl.endsWith("ी") && obl.length >= 3) {
            val bi = obl.dropLast(1)
            cands += bi
            val li = bi.lastIndexOf('ि')
            if (li >= 0) cands += bi.substring(0, li) + "ी" + bi.substring(li + 1)
        }
        if (obl.endsWith("ा") && "णस" in obl) {
            cands += obl.dropLast(1).replace("णस", "णूस")
        }
        return cands
    }

    private fun peelMarathiMorphology(raw: String, norm: String, rom: String): UniversalEntry? {
        val trailMorphs = mutableListOf<MorphemePiece>()
        val trailCards = mutableListOf<String>()
        val work = stripFocusCliticMr(norm, trailMorphs, trailCards)

        if (trailMorphs.isNotEmpty()) {
            resolveCliticStemMr(raw, work, rom, trailMorphs, trailCards)?.let {
                return it
            }
        }
        if (work == "घरी") return buildOldLocativeGhari(raw, rom, trailMorphs, trailCards)
        peelAttachedPostpMr(raw, norm, work, rom, trailMorphs, trailCards)?.let {
            return it
        }
        peelVerbMr(raw, norm, work, rom, trailMorphs, trailCards)?.let {
            return it
        }
        return peelNominalPluralMr(raw, norm, work, rom, trailMorphs, trailCards)
    }

    private fun stripFocusCliticMr(
        norm: String,
        trailMorphs: MutableList<MorphemePiece>,
        trailCards: MutableList<String>,
    ): String {
        for ((fSuf, fGl) in FOCUS_CLITICS_MR) {
            if (!norm.endsWith(fSuf) || norm.length <= fSuf.length + 1) continue
            val candF = norm.dropLast(fSuf.length)
            val validHost =
                candF in FUSED_PRON_MR ||
                    candF in CLOSED_MR ||
                    mrLex(candF).isNotEmpty() ||
                    ATTACHED_POSTP_MR.any { candF.endsWith(it.suffix) }
            if (validHost) {
                trailMorphs.add(0, MorphemePiece(fSuf, fGl, "focus_clitic"))
                trailCards += "mr:part:focus"
                return candF
            }
        }
        return norm
    }

    private fun resolveCliticStemMr(
        raw: String,
        work: String,
        rom: String,
        trailMorphs: List<MorphemePiece>,
        trailCards: List<String>,
    ): UniversalEntry? {
        CLOSED_MR[work]?.let { sp ->
            val cl = cardsForIds(listOf(sp.cardId) + trailCards)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} + focus clitic"),
                    cards = cl,
                    reading = rom,
                    subpos = sp.subpos,
                    morphemes = listOf(MorphemePiece(work, sp.gloss, sp.pos)) + trailMorphs,
                    meta = V2NotesConcepts(extraConcepts = listOf("core:clitic")),
                )
            )
        }
        FUSED_PRON_MR[work]?.let { sp ->
            val cl = cardsForIds(listOf(sp.card1, sp.card2) + trailCards)
            val morphs =
                listOf(
                    MorphemePiece(sp.stemDisp, sp.lemma, "pron"),
                    MorphemePiece(sp.postpDisp, sp.postpGloss, "postp"),
                ) + trailMorphs
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} + focus clitic"),
                    cards = cl,
                    reading = rom,
                    subpos = sp.subpos,
                    morphemes = morphs,
                    features = if (sp.gen.isNotEmpty()) mapOf("gen" to sp.gen) else emptyMap(),
                    meta = V2NotesConcepts(extraConcepts = listOf("core:clitic")),
                )
            )
        }
        return null
    }

    private fun buildOldLocativeGhari(
        raw: String,
        rom: String,
        trailMorphs: List<MorphemePiece>,
        trailCards: List<String>,
    ): UniversalEntry {
        val cl = cardsForIds(listOf("mr:case:samanyarup", "mr:postp:attached") + trailCards)
        val morphs =
            listOf(
                MorphemePiece("घर", "house/home", "noun"),
                MorphemePiece("ई", "at (loc.)", "case"),
            ) + trailMorphs
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "घर",
                pos = "noun",
                shortGloss = "at home",
                senses = listOf("locative of घर (‘at home / to home’)"),
                cards = cl,
                reading = rom,
                subpos = "loc. (-ई)",
                morphemes = morphs,
                features = mapOf("case" to "loc", "gen" to "n"),
                meta = V2NotesConcepts(extraConcepts = listOf("mr:samanyarup_oblique")),
            )
        )
    }

    private fun peelAttachedPostpMr(
        raw: String,
        norm: String,
        work: String,
        rom: String,
        trailMorphs: List<MorphemePiece>,
        trailCards: List<String>,
    ): UniversalEntry? {
        for (pp in ATTACHED_POSTP_MR) {
            if (!work.endsWith(pp.suffix) || work.length <= pp.suffix.length + 1) continue
            val obl = work.dropLast(pp.suffix.length)
            if (pp.suffix == "त" && LOC_TA_STEM_ENDS.none(obl::endsWith)) continue
            val base = restoreSamanyarupStem(obl) ?: continue
            val isPl = PL_OBL_ENDS.any(obl::endsWith) || pp.suffix == "नी" || pp.suffix == "ना"
            val fd = LinkedHashMap<String, String>()
            fd["case"] = pp.caseTag
            fd["obl"] = "samanyarup"
            if (isPl) fd["num"] = "pl"
            if (base.subpos in GENDER_TAGS) fd["gen"] = base.subpos
            when (pp.suffix) {
                "चा" -> fd["poss_gen"] = "m"
                "ची" -> fd["poss_gen"] = "f"
                "चे" -> fd["poss_gen"] = "n"
            }
            val cInit = cardsForIds(listOf(pp.cardId, "mr:case:samanyarup") + trailCards)
            val cl = enrichCardsMr(cInit, norm, base.lemma, base.pos)
            val morphs =
                listOf(
                    MorphemePiece(obl, "${base.shortGloss} (सामान्यरूप)", "oblique_stem"),
                    MorphemePiece(pp.suffix, pp.gloss, "postp"),
                ) + trailMorphs
            val extraC =
                if (pp.caseTag == "erg") listOf("mr:samanyarup_oblique", "mr:split_ergative_ne_ni")
                else listOf("mr:samanyarup_oblique")
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = base.lemma,
                    pos = base.pos,
                    shortGloss = base.shortGloss,
                    senses = splitSenses(base.senses, 3),
                    cards = cl,
                    reading = rom,
                    subpos = "obl + -${pp.suffix} (${pp.gloss})",
                    morphemes = morphs,
                    features = fd,
                    meta =
                        V2NotesConcepts(
                            usageNotes = base.usageNotes,
                            extraNote =
                                "सामान्यरूप oblique stem ${obl}- (from ${base.lemma}) + attached -${pp.suffix}.",
                            extraConcepts = extraC,
                        ),
                )
            )
        }
        return null
    }

    private fun peelVerbMr(
        raw: String,
        norm: String,
        work: String,
        rom: String,
        trailMorphs: List<MorphemePiece>,
        trailCards: List<String>,
    ): UniversalEntry? {
        for (rule in VERB_ENDINGS_MR) {
            if (!work.endsWith(rule.suffix) || work.length <= rule.suffix.length) continue
            val st = work.dropLast(rule.suffix.length)
            val stemTrials = if (st.endsWith("ित")) listOf(st, st.dropLast(2)) else listOf(st)
            for (stC in stemTrials) {
                val b = mrLex(foldMr("${stC}णे")).firstOrNull { it.pos == "verb" } ?: continue
                val cl =
                    enrichCardsMr(
                        cardsForIds(listOf(rule.cardId) + trailCards),
                        norm,
                        b.lemma,
                        "verb",
                    )
                val morphs =
                    listOf(
                        MorphemePiece(stC, b.shortGloss, "verb_stem"),
                        MorphemePiece(rule.suffix, rule.label, "ending"),
                    ) + trailMorphs
                val extraC =
                    if (!rule.features["gen"].isNullOrEmpty())
                        listOf("mr:three_grammatical_genders")
                    else emptyList()
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = splitSenses(b.senses, 3),
                        cards = cl,
                        reading = rom,
                        subpos = rule.label,
                        morphemes = morphs,
                        features = LinkedHashMap(rule.features),
                        paradigm = mrParadigm(b.lemma),
                        meta =
                            V2NotesConcepts(
                                usageNotes = b.usageNotes,
                                extraNote = b.usageNotes,
                                extraConcepts = extraC,
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun peelNominalPluralMr(
        raw: String,
        norm: String,
        work: String,
        rom: String,
        trailMorphs: List<MorphemePiece>,
        trailCards: List<String>,
    ): UniversalEntry? {
        for (rule in PLURAL_RULES_MR) {
            if (!work.endsWith(rule.suffix) || work.length < 3) continue
            val candN = work.dropLast(rule.suffix.length) + rule.replacement
            val b =
                mrLex(foldMr(candN)).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
            val cl =
                enrichCardsMr(
                    cardsForIds(listOf("mr:gender:three") + trailCards),
                    norm,
                    b.lemma,
                    b.pos,
                )
            val morphs =
                listOf(
                    MorphemePiece(candN, b.shortGloss, b.pos),
                    MorphemePiece(rule.suffix, rule.label, "suffix"),
                ) + trailMorphs
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = b.pos,
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses, 3),
                    cards = cl,
                    reading = rom,
                    subpos = rule.label,
                    morphemes = morphs,
                    features = LinkedHashMap(rule.features),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote = b.usageNotes,
                            extraConcepts = listOf("mr:three_grammatical_genders"),
                        ),
                )
            )
        }
        return null
    }

    companion object {
        private val CHA_FORMS = setOf("चा", "ची", "चे", "च्या")
        private val DET_PRONS_MR = setOf("तो", "ती", "ते")
        private val GENDER_TAGS = setOf("m", "f", "n")
        private val DIRECT_LEX_POS = setOf("noun", "adj", "adv", "prep", "propn", "num")
        private val SAMANYARUP_POS = setOf("noun", "propn", "adj", "pron", "num")
        private val LOC_TA_STEM_ENDS = listOf("ा", "ी", "ू", "े")
        private val PL_OBL_ENDS = listOf("ां", "ीं", "ूं", "यां")
    }
}
