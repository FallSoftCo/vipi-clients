package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.HiGrammarRules.CLAUSE_RESET_PUNCTS_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.CLOSED_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.COMPOUND_POSTP_TAILS_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.FUSED_PRON_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.HI_CHAR_RE
import co.fallsoft.vipi.immersion.HiGrammarRules.IRREG_VERBS_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.NUM_RE_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.POSTPOSITIONS_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.PUNCT_RE_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.SENT_END_PUNCTS_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.TOKEN_RE_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.VERB_ENDINGS_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.foldHi
import co.fallsoft.vipi.immersion.HiGrammarRules.humanHiFeats
import co.fallsoft.vipi.immersion.HiGrammarRules.normHi
import co.fallsoft.vipi.immersion.HiGrammarRules.romanizeHi
import co.fallsoft.vipi.immersion.HiGrammarRules.translateDevanagariDigits
import java.io.File
import java.util.Locale

/**
 * Offline Hindi (`hi`, Devanagari + IAST) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class HiGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("hi", dbFile))

    private fun hiLex(norm: String): List<GrammarLexRow> =
        queryLexRtlOrIndic(norm, includeDet = true)

    private data class HiWordCtx(
        val raw: String,
        val norm: String,
        val prevN: String,
        val nextN: String,
        val romAuto: String,
        val isSentStart: Boolean,
        val hasNeBefore: Boolean,
    )

    override fun explain(text: String): UniversalMessage {
        val rawPieces = tokenizeHindi(text)
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        resolveHindiPieces(rawPieces, tokens, regFlags)

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldHi(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined)
        val constructions = HiGrammarSyntax.detectConstructions(tokens, wordIdxs)
        val regStatus = finalizeHindiRegister(tokens, wordIdxs, regFlags, constructions)
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun tokenizeHindi(text: String): List<V2RawPiece> =
        scanStandardChunks(text, TOKEN_RE_HI) { v, startU16, endU16 ->
            val kind =
                when {
                    PUNCT_RE_HI.matches(v) -> "punct"
                    NUM_RE_HI.matches(v) -> "num_tok"
                    HI_CHAR_RE.containsMatchIn(v) -> "word"
                    else -> "other"
                }
            listOf(V2RawPiece(kind, v, startU16, endU16))
        }

    private fun resolveHindiPieces(
        rawPieces: List<V2RawPiece>,
        tokens: MutableList<UniversalToken>,
        regFlags: MutableList<UniversalRegisterFlag>,
    ) {
        val wPieceIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val pieceToOrd = HashMap<Int, Int>(wPieceIdxs.size)
        wPieceIdxs.forEachIndexed { ord, pi -> pieceToOrd[pi] = ord }
        var clauseHasNe = false

        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" -> {
                    if (piece.kind == "punct" && piece.raw in CLAUSE_RESET_PUNCTS_HI) {
                        clauseHasNe = false
                    }
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                }
                "num_tok" -> {
                    val ascii = translateDevanagariDigits(piece.raw)
                    tokens +=
                        buildNumberToken(piece, ascii, "hi:pos:propn_num", includeReading = true)
                }
                else -> {
                    val ord = pieceToOrd[pi] ?: 0
                    val prevW = if (ord > 0) rawPieces[wPieceIdxs[ord - 1]].raw else ""
                    val nextW =
                        if (ord + 1 < wPieceIdxs.size) rawPieces[wPieceIdxs[ord + 1]].raw else ""
                    val sentStart = isSentenceStart(tokens, SENT_END_PUNCTS_HI)
                    val norm = foldHi(piece.raw)
                    if (norm == "ने" || FUSED_PRON_HI[norm]?.postpDisp == "ने") clauseHasNe = true
                    val ctx =
                        HiWordCtx(
                            raw = piece.raw,
                            norm = norm,
                            prevN = foldHi(prevW),
                            nextN = foldHi(nextW),
                            romAuto = if (piece.raw.length <= 128) romanizeHi(piece.raw) else "",
                            isSentStart = sentStart,
                            hasNeBefore = clauseHasNe,
                        )
                    tokens += resolveHiWordToken(piece, ctx, regFlags)
                }
            }
        }
    }

    private fun finalizeHindiRegister(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        regFlags: List<UniversalRegisterFlag>,
        constructions: MutableList<ClauseBracket>,
    ): String {
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val hasJi = wordIdxs.any { foldHi(tokens[it].raw) == "जी" }
        if ("आप" in lemsSeen || hasJi) {
            constructions +=
                ClauseBracket(
                    "politeness_aap",
                    "आप / जी",
                    "Respectful register (आप / जी)",
                    "आप / जी",
                    "Uses respectful आप tier and/or honorific particle जी.",
                )
        }
        return when {
            regFlags.isNotEmpty() -> "chat_slang_detected"
            "आप" in lemsSeen || hasJi -> "respectful_aap"
            "तुम" in lemsSeen -> "familiar_tum"
            else -> "standard"
        }
    }

    private fun resolveHiWordToken(
        piece: V2RawPiece,
        ctx: HiWordCtx,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val rm = support.regMarkers[ctx.norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(ctx)
        if (prim == null && rm != null) {
            prim =
                buildEntry(
                    V2EntrySpec(
                        piece.raw,
                        rm.localForm,
                        "intj",
                        rm.stdEquiv.take(18),
                        listOf(rm.note),
                        cardsForIds("hi:pos:adv"),
                        reading = ctx.romAuto,
                        subpos = rm.variety.lowercase(Locale.ROOT),
                        morphemes = listOf(MorphemePiece(piece.raw, rm.stdEquiv.take(18), "slang")),
                        features = mapOf("register" to rm.variety.lowercase(Locale.ROOT)),
                        meta =
                            V2NotesConcepts(
                                extraNote = rm.note,
                                extraConcepts = listOf("core:register", "core:discourse_marker"),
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

    private fun hiParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            out["infinitive"] = lemma
            if (lemma.endsWith("ना") && lemma.length >= 3) {
                val st = lemma.dropLast(2)
                out["stem"] = st
                out["hab_m_sg"] = "${st}ता"
                out["fut_1s_m"] = "${st}ऊँगा"
                out["imp_tum"] =
                    when (lemma) {
                        "करना" -> "करो"
                        "लेना" -> "लो"
                        "देना" -> "दो"
                        else -> "${st}ो"
                    }
                out["imp_aap"] =
                    when (lemma) {
                        "करना" -> "कीजिए"
                        "लेना" -> "लीजिए"
                        "देना" -> "दीजिए"
                        else -> "${st}इए"
                    }
            }
            out
        }

    private fun enrichCardsHi(
        initial: List<UniversalCard>,
        norm: String,
        lem: String,
        pos: String,
    ): List<UniversalCard> {
        if (initial.isNotEmpty()) return initial
        val cid =
            when {
                norm == "ने" -> "hi:postp:ne"
                norm == "को" -> "hi:postp:ko"
                norm in setOf("का", "के", "की") -> "hi:postp:ka_ke_ki"
                pos == "prep" -> "hi:postp:loc_abl"
                pos == "pron" || pos == "det" -> "hi:pron:core"
                pos == "conj" || pos == "conj_sub" -> "hi:conj:core"
                pos == "part" -> "hi:part:focus_neg"
                pos == "adj" -> "hi:pos:adj"
                pos == "adv" || pos == "intj" -> "hi:pos:adv"
                pos == "propn" || pos == "num" -> "hi:pos:propn_num"
                pos == "aux" -> "hi:verb:copula"
                pos == "verb" ->
                    if (lem.endsWith("ना") && (norm.endsWith("ना") || norm.endsWith("ने")))
                        "hi:form:NFIN_KAR"
                    else "hi:aspect:pfv"
                else -> "hi:pos:noun"
            }
        return cardsForIds(cid)
    }

    private fun analyzeWord(ctx: HiWordCtx): UniversalEntry? {
        if (ctx.norm.isEmpty()) return null
        analyzeHomographsHi(ctx)?.let {
            return it
        }
        analyzeFusedIrregOrClosedHi(ctx)?.let {
            return it
        }
        analyzePreAuxStemHi(ctx)?.let {
            return it
        }
        lookupLexOrInflHi(ctx)?.let {
            return it
        }
        if (ctx.norm.length > 64) return null
        return peelHindiVerbOrNominal(ctx.raw, ctx.norm, ctx.nextN, ctx.romAuto)
    }

    private fun analyzePreAuxStemHi(ctx: HiWordCtx): UniversalEntry? {
        val auxTriggers =
            setOf(
                "रहा",
                "रही",
                "रहे",
                "सकता",
                "सकती",
                "सकते",
                "सकूं",
                "सके",
                "पाया",
                "चुका",
                "चुकी",
                "चुके",
            )
        if (ctx.norm.length > 64 || ctx.nextN !in auxTriggers) return null
        val b = hiLex("${ctx.norm}ना").firstOrNull { it.pos == "verb" } ?: return null
        val cid = if (ctx.nextN.startsWith("रह")) "hi:aspect:prog" else "hi:verb:modal"
        val extraC =
            if (cid == "hi:aspect:prog") "hi:progressive_raha" else "hi:vector_compound_verbs"
        return buildEntry(
            V2EntrySpec(
                ctx.raw,
                b.lemma,
                "verb",
                b.shortGloss,
                splitSenses(b.senses, 3),
                cardsForIds(cid),
                reading = ctx.romAuto,
                subpos = "bare stem",
                morphemes = listOf(MorphemePiece(ctx.raw, b.shortGloss, "verb_stem")),
                features = mapOf("form" to "stem"),
                paradigm = hiParadigm(b.lemma),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = b.usageNotes,
                        extraConcepts = listOf(extraC),
                    ),
            )
        )
    }

    private fun lookupLexOrInflHi(ctx: HiWordCtx): UniversalEntry? {
        val lexAll = hiLex(ctx.norm)
        val inflAll = queryInfl(ctx.norm, limit = 18)
        var bestLex = lexAll.firstOrNull()
        var bestInfl = inflAll.firstOrNull()

        if (
            inflAll.isNotEmpty() &&
                (ctx.nextN in POSTPOSITIONS_HI || ctx.nextN in COMPOUND_POSTP_TAILS_HI)
        ) {
            val oblI = inflAll.firstOrNull { "OBL" in it.features }
            if (oblI != null) {
                bestInfl = oblI
                if (bestLex != null && bestLex.surf != bestInfl.lemma) bestLex = null
            }
        }
        val chosenLex = bestLex
        if (
            chosenLex != null &&
                (bestInfl == null ||
                    chosenLex.freqRank <= 25000 ||
                    chosenLex.pos in setOf("noun", "adj", "adv", "prep", "propn", "num"))
        ) {
            val initC =
                if (chosenLex.pos == "verb" && chosenLex.lemma.endsWith("ना"))
                    cardsForIds("hi:form:NFIN_KAR")
                else emptyList()
            val cards = enrichCardsHi(initC, ctx.norm, chosenLex.lemma, chosenLex.pos)
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    chosenLex.lemma,
                    chosenLex.pos,
                    chosenLex.shortGloss,
                    splitSenses(chosenLex.senses, 3),
                    cards,
                    reading = chosenLex.reading.ifEmpty { ctx.romAuto },
                    subpos = chosenLex.subpos,
                    morphemes =
                        listOf(MorphemePiece(normHi(ctx.raw), chosenLex.shortGloss, chosenLex.pos)),
                    features =
                        if (chosenLex.subpos == "m" || chosenLex.subpos == "f")
                            mapOf("gen" to chosenLex.subpos)
                        else emptyMap(),
                    paradigm =
                        if (chosenLex.pos == "verb") hiParadigm(chosenLex.lemma) else emptyMap(),
                    meta =
                        V2NotesConcepts(
                            usageNotes = chosenLex.usageNotes,
                            extraNote = chosenLex.preferredNote,
                        ),
                )
            )
        }
        return bestInfl?.let { buildFromInflHi(ctx, it) }
    }

    private fun buildFromInflHi(ctx: HiWordCtx, infl: GrammarInflRow): UniversalEntry {
        val lemRows = hiLex(foldHi(infl.lemma))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(infl.lemma)
        val unote = base?.usageNotes.orEmpty()
        val (fDict, fCards, fLbl) = humanHiFeats(infl.features)
        val cards = enrichCardsHi(cardsForIds(fCards), ctx.norm, infl.lemma, infl.pos)
        val mGl = if (fLbl.isNotEmpty()) "$short ($fLbl)" else short
        return buildEntry(
            V2EntrySpec(
                ctx.raw,
                infl.lemma,
                infl.pos,
                short,
                senses,
                cards,
                reading = ctx.romAuto,
                subpos = fLbl,
                morphemes = listOf(MorphemePiece(normHi(ctx.raw), mGl, infl.pos)),
                features = fDict,
                paradigm = if (infl.pos == "verb") hiParadigm(infl.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            if (fDict["case"] == "obl") listOf("hi:postpositions_oblique")
                            else emptyList(),
                    ),
            )
        )
    }

    private fun analyzeHomographsHi(ctx: HiWordCtx): UniversalEntry? {
        val kiAfterSet = setOf("है", "थी", "हैं", "थीं", "गई", "गयी", "जाती", "और", "लेकिन", "कि")
        if (
            ctx.norm == "की" &&
                (ctx.nextN.isEmpty() || ctx.nextN in kiAfterSet) &&
                ctx.prevN !in setOf("", "के") &&
                ctx.hasNeBefore
        ) {
            val unote = firstUsageNote(hiLex("करना"))
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    "करना",
                    "verb",
                    "did / made (f.)",
                    listOf(
                        "feminine perfective participle of करना (agreeing with a feminine direct object under ने!)"
                    ),
                    cardsForIds("hi:aspect:pfv"),
                    reading = "kī",
                    subpos = "f. pfv.",
                    morphemes = listOf(MorphemePiece(ctx.raw, "did (f.)", "verb")),
                    features = mapOf("gen" to "f", "aspect" to "pfv"),
                    paradigm = hiParadigm("करना"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = listOf("hi:ergative_ne_agreement"),
                        ),
                )
            )
        }
        if (ctx.norm == "क्या") {
            val kp = if (ctx.isSentStart) "part" else "pron"
            val unote = firstUsageNote(hiLex("क्या"))
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    "क्या",
                    kp,
                    if (ctx.isSentStart) "yes/no Q?" else "what?",
                    listOf(
                        if (ctx.isSentStart) "sentence-initial yes/no question marker"
                        else "interrogative pronoun ‘what?’"
                    ),
                    cardsForIds("hi:part:focus_neg"),
                    reading = "kyā",
                    subpos = if (ctx.isSentStart) "yes/no Q" else "interrog.",
                    morphemes =
                        listOf(MorphemePiece(ctx.raw, if (ctx.isSentStart) "Q?" else "what?", kp)),
                    features = mapOf("q" to "yes"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = listOf("core:question"),
                        ),
                )
            )
        }
        if (
            ctx.norm == "दो" &&
                ctx.prevN.isNotEmpty() &&
                hiLex("${ctx.prevN}ना").none { it.pos == "verb" } &&
                ctx.nextN.isNotEmpty() &&
                ctx.nextN !in setOf("है", "था", "तो", "ना")
        ) {
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    "दो",
                    "num",
                    "two",
                    listOf("cardinal number two (2)"),
                    cardsForIds("hi:pos:propn_num"),
                    reading = "do",
                    morphemes = listOf(MorphemePiece(ctx.raw, "two", "num")),
                )
            )
        }
        return null
    }

    private fun analyzeFusedIrregOrClosedHi(ctx: HiWordCtx): UniversalEntry? {
        FUSED_PRON_HI[ctx.norm]?.let { sp ->
            val caseVal =
                if (sp.postpDisp == "ने") "erg" else if (sp.postpDisp == "को") "dat" else "obl"
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    sp.lemma,
                    sp.pos,
                    sp.gloss,
                    listOf("${sp.gloss} (${sp.stemDisp} + ${sp.postpDisp})"),
                    cardsForIds(sp.card1, sp.card2),
                    reading = ctx.romAuto,
                    subpos = sp.subpos,
                    morphemes =
                        listOf(
                            MorphemePiece(sp.stemDisp, sp.lemma, "pron"),
                            MorphemePiece(sp.postpDisp, sp.postpGloss, "postp"),
                        ),
                    features = mapOf("case" to caseVal),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Fused oblique pronoun ${sp.lemma} + ${sp.postpDisp}.",
                            extraConcepts =
                                listOf(
                                    if (sp.postpDisp == "ने") "hi:ergative_ne_agreement"
                                    else "hi:postpositions_oblique"
                                ),
                        ),
                )
            )
        }
        if (!(ctx.norm == "लिए" && ctx.prevN == "के")) {
            IRREG_VERBS_HI[ctx.norm]?.let { sp ->
                val cl = enrichCardsHi(cardsForIds(sp.cardId), ctx.norm, sp.lemma, sp.pos)
                val unote = firstUsageNote(hiLex(foldHi(sp.lemma)))
                return buildEntry(
                    V2EntrySpec(
                        ctx.raw,
                        sp.lemma,
                        sp.pos,
                        sp.gloss,
                        listOf("${sp.gloss} (${sp.lemma})"),
                        cl,
                        reading = ctx.romAuto,
                        subpos = sp.subpos,
                        morphemes = listOf(MorphemePiece(ctx.raw, sp.gloss, sp.pos)),
                        features = sp.features,
                        paradigm =
                            if (sp.lemma.endsWith("ना")) hiParadigm(sp.lemma) else emptyMap(),
                        meta =
                            V2NotesConcepts(
                                usageNotes = unote,
                                extraNote = unote,
                                conceptPos = if (sp.pos == "aux") "verb" else sp.pos,
                            ),
                    )
                )
            }
        }
        return analyzeClosedExactHi(ctx)
    }

    private fun analyzeClosedExactHi(ctx: HiWordCtx): UniversalEntry? {
        val sp = CLOSED_HI[ctx.norm] ?: return null
        var pos = sp.pos
        val nonDetNext = setOf("है", "था", "थी", "हैं", "भी", "तो", "ही", "नहीं")
        if (
            (ctx.norm == "यह" || ctx.norm == "वह") &&
                ctx.nextN.isNotEmpty() &&
                ctx.nextN !in POSTPOSITIONS_HI &&
                ctx.nextN !in nonDetNext
        ) {
            val nxt = hiLex(ctx.nextN).firstOrNull()
            if (nxt != null && (nxt.pos == "noun" || nxt.pos == "adj")) pos = "det"
        }
        val cl = enrichCardsHi(cardsForIds(sp.cardId), ctx.norm, sp.lemma, pos)
        val unote =
            firstUsageNote(hiLex(foldHi(sp.lemma))).ifEmpty { firstUsageNote(hiLex(ctx.norm)) }
        return buildEntry(
            V2EntrySpec(
                ctx.raw,
                sp.lemma,
                pos,
                sp.gloss,
                listOf("${sp.gloss} (${sp.lemma})"),
                cl,
                reading = ctx.romAuto,
                subpos = sp.subpos,
                morphemes = listOf(MorphemePiece(normHi(ctx.raw), sp.gloss, pos)),
                features = if ("obl" in sp.subpos) mapOf("case" to "obl") else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            if (ctx.norm == "ने") listOf("hi:ergative_ne_agreement")
                            else emptyList(),
                    ),
            )
        )
    }

    private data class HiNomTrial(
        val cand: String,
        val suf: String,
        val label: String,
        val feats: Map<String, String>,
        val cardId: String,
    )

    private fun peelHindiVerbOrNominal(
        raw: String,
        norm: String,
        nextN: String,
        rom: String,
    ): UniversalEntry? {
        peelConvOrSuffixVerbHi(raw, norm, rom)?.let {
            return it
        }
        val bareNext =
            setOf(
                "रहा",
                "रही",
                "रहे",
                "सकता",
                "सकती",
                "सकते",
                "सकूं",
                "सके",
                "पाया",
                "चुका",
                "चुकी",
                "चुके",
                "गया",
                "गई",
                "गए",
                "लिया",
                "दिया",
                "लो",
                "दो",
                "जाओ",
                "कर",
            )
        if (nextN in bareNext) {
            val b = hiLex("${norm}ना").firstOrNull { it.pos == "verb" }
            if (b != null) {
                val cid =
                    if (nextN.startsWith("रह")) "hi:aspect:prog"
                    else if (listOf("सक", "पा", "चुक").any(nextN::startsWith)) "hi:verb:modal"
                    else "hi:verb:vector"
                return buildEntry(
                    V2EntrySpec(
                        raw,
                        b.lemma,
                        "verb",
                        b.shortGloss,
                        splitSenses(b.senses, 3),
                        cardsForIds(cid),
                        reading = rom,
                        subpos = "bare stem",
                        morphemes = listOf(MorphemePiece(raw, b.shortGloss, "verb_stem")),
                        features = mapOf("form" to "stem"),
                        paradigm = hiParadigm(b.lemma),
                        meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.usageNotes),
                    )
                )
            }
        }
        return tryPeelNominalHi(raw, norm, nextN, rom)
    }

    private fun peelConvOrSuffixVerbHi(raw: String, norm: String, rom: String): UniversalEntry? {
        if (norm == "करके") {
            return buildEntry(
                V2EntrySpec(
                    raw,
                    "करना",
                    "verb",
                    "having done",
                    listOf("conjunctive participle of करना (‘having done / by doing’)"),
                    cardsForIds("hi:form:NFIN_KAR"),
                    reading = "karke",
                    subpos = "conj. ptcp.",
                    morphemes =
                        listOf(
                            MorphemePiece("कर", "do", "verb_stem"),
                            MorphemePiece("के", "having ~ed", "suffix"),
                        ),
                    features = mapOf("form" to "conv"),
                    paradigm = hiParadigm("करना"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "करना takes -के instead of -कर to avoid repeating कर-कर!"
                        ),
                )
            )
        }
        if (norm.endsWith("कर") && norm.length >= 4) {
            val st = norm.dropLast(2)
            val b = hiLex("${st}ना").firstOrNull { it.pos == "verb" }
            if (b != null) {
                return buildEntry(
                    V2EntrySpec(
                        raw,
                        b.lemma,
                        "verb",
                        "having ${b.shortGloss}".take(18),
                        listOf("conjunctive participle of ${b.lemma} (‘having ~ed / and then’)"),
                        cardsForIds("hi:form:NFIN_KAR"),
                        reading = rom,
                        subpos = "+कर (having ~ed)",
                        morphemes =
                            listOf(
                                MorphemePiece(st, b.shortGloss, "verb_stem"),
                                MorphemePiece("कर", "having ~ed", "suffix"),
                            ),
                        features = mapOf("form" to "conv"),
                        paradigm = hiParadigm(b.lemma),
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "${b.lemma} stem + -कर chains two actions by the same subject."
                            ),
                    )
                )
            }
        }
        for (rule in VERB_ENDINGS_HI) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length) continue
            val st = norm.dropLast(rule.suffix.length)
            val b = hiLex("${st}ना").firstOrNull { it.pos == "verb" } ?: continue
            val cl = enrichCardsHi(cardsForIds(rule.cardId), norm, b.lemma, "verb")
            return buildEntry(
                V2EntrySpec(
                    raw,
                    b.lemma,
                    "verb",
                    b.shortGloss,
                    splitSenses(b.senses, 3),
                    cl,
                    reading = rom,
                    subpos = rule.label,
                    morphemes =
                        listOf(
                            MorphemePiece(st, b.shortGloss, "verb_stem"),
                            MorphemePiece(rule.suffix, rule.label, "ending"),
                        ),
                    features = rule.features,
                    paradigm = hiParadigm(b.lemma),
                    meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.usageNotes),
                )
            )
        }
        return null
    }

    private fun tryPeelNominalHi(
        raw: String,
        norm: String,
        nextN: String,
        rom: String,
    ): UniversalEntry? {
        val trials = mutableListOf<HiNomTrial>()
        if (norm.endsWith("ियों") && norm.length >= 5) {
            trials +=
                HiNomTrial(
                    norm.dropLast(4) + "ी",
                    "ियों",
                    "f.pl obl.",
                    mapOf("gen" to "f", "num" to "pl", "case" to "obl"),
                    "hi:case:oblique",
                )
        }
        if (norm.endsWith("ियां") && norm.length >= 5) {
            trials +=
                HiNomTrial(
                    norm.dropLast(4) + "ी",
                    "ियां",
                    "f.pl",
                    mapOf("gen" to "f", "num" to "pl"),
                    "hi:pos:noun",
                )
        }
        if (norm.endsWith("ों") && norm.length >= 3) {
            trials +=
                HiNomTrial(
                    norm.dropLast(2) + "ा",
                    "ों",
                    "pl obl.",
                    mapOf("num" to "pl", "case" to "obl"),
                    "hi:case:oblique",
                )
            trials +=
                HiNomTrial(
                    norm.dropLast(2),
                    "ों",
                    "pl obl.",
                    mapOf("num" to "pl", "case" to "obl"),
                    "hi:case:oblique",
                )
        }
        if (norm.endsWith("ें") && norm.length >= 3) {
            trials +=
                HiNomTrial(
                    norm.dropLast(2),
                    "ें",
                    "f.pl",
                    mapOf("gen" to "f", "num" to "pl"),
                    "hi:pos:noun",
                )
            trials +=
                HiNomTrial(
                    norm.dropLast(2) + "ा",
                    "ें",
                    "f.pl",
                    mapOf("gen" to "f", "num" to "pl"),
                    "hi:pos:noun",
                )
        }
        if (norm.endsWith("े") && norm.length >= 3) {
            val isObl = nextN in POSTPOSITIONS_HI || nextN in COMPOUND_POSTP_TAILS_HI
            trials +=
                HiNomTrial(
                    norm.dropLast(1) + "ा",
                    "े",
                    if (isObl) "m.obl" else "m.pl/obl",
                    mapOf("gen" to "m") +
                        if (isObl) mapOf("case" to "obl") else mapOf("num" to "pl"),
                    if (isObl) "hi:case:oblique" else "hi:pos:noun",
                )
        }
        if (norm.endsWith("ी") && norm.length >= 3) {
            trials +=
                HiNomTrial(norm.dropLast(1) + "ा", "ी", "f.", mapOf("gen" to "f"), "hi:pos:adj")
        }
        for (tr in trials) {
            val b = hiLex(tr.cand).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
            val cl = enrichCardsHi(cardsForIds(tr.cardId), norm, b.lemma, b.pos)
            return buildEntry(
                V2EntrySpec(
                    raw,
                    b.lemma,
                    b.pos,
                    b.shortGloss,
                    splitSenses(b.senses, 3),
                    cl,
                    reading = rom,
                    subpos = tr.label,
                    morphemes =
                        listOf(
                            MorphemePiece(tr.cand, b.shortGloss, b.pos),
                            MorphemePiece(tr.suf, tr.label, "suffix"),
                        ),
                    features = tr.feats,
                    meta =
                        V2NotesConcepts(
                            extraNote = "Inflected (${tr.label}) form of ${b.lemma}.",
                            extraConcepts =
                                listOf(
                                    if (tr.feats["case"] == "obl") "hi:postpositions_oblique"
                                    else "core:plural"
                                ),
                        ),
                )
            )
        }
        return null
    }
}
