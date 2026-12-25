package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.FaGrammarRules.translatePersoArabicDigits
import co.fallsoft.vipi.immersion.UrGrammarRules.CLAUSE_RESET_PUNCTS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.CLOSED_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.COMPOUND_POSTP_TAILS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.FUSED_PRON_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.IRREG_VERBS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.NUM_RE_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.POSTPOSITIONS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.PUNCT_RE_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.SENT_END_PUNCTS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.TOKEN_RE_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.UR_ATTRIBUTION
import co.fallsoft.vipi.immersion.UrGrammarRules.UR_CHAR_RE
import co.fallsoft.vipi.immersion.UrGrammarRules.VERB_ENDINGS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.foldUr
import co.fallsoft.vipi.immersion.UrGrammarRules.hasIzafatUr
import co.fallsoft.vipi.immersion.UrGrammarRules.humanUrFeats
import co.fallsoft.vipi.immersion.UrGrammarRules.normUr
import co.fallsoft.vipi.immersion.UrGrammarRules.romanizeUr
import java.io.File
import java.util.Locale

/**
 * Offline Urdu (`ur`, RTL Nastaliq + Roman Urdu) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class UrGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = true, attribution = UR_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("ur", dbFile))

    private fun urLex(norm: String): List<GrammarLexRow> =
        queryLexRtlOrIndic(norm, includeDet = true)

    private data class UrWordCtx(
        val raw: String,
        val norm: String,
        val prevN: String,
        val nextN: String,
        val prevPos: String,
        val romAuto: String,
        val izafat: Boolean,
        val isSentStart: Boolean,
        val hasNeBefore: Boolean,
    )

    override fun explain(text: String): UniversalMessage {
        val rawPieces = tokenizeUrdu(text)
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        resolveUrduPieces(rawPieces, tokens, regFlags)

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldUr(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, foldUr(text), rawSubstringMatch = true)
        val constructions = UrGrammarSyntax.detectConstructions(tokens, wordIdxs)
        val regStatus = finalizeUrduRegister(tokens, wordIdxs, regFlags, constructions)
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun tokenizeUrdu(text: String): List<V2RawPiece> =
        scanStandardChunks(text, TOKEN_RE_UR) { v, startU16, endU16 ->
            val kind =
                when {
                    PUNCT_RE_UR.matches(v) -> "punct"
                    NUM_RE_UR.matches(v) -> "num_tok"
                    UR_CHAR_RE.containsMatchIn(v) -> "word"
                    else -> "other"
                }
            listOf(V2RawPiece(kind, v, startU16, endU16))
        }

    private fun resolveUrduPieces(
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
                    if (piece.kind == "punct" && piece.raw in CLAUSE_RESET_PUNCTS_UR) {
                        clauseHasNe = false
                    }
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                }
                "num_tok" -> {
                    val ascii = translatePersoArabicDigits(piece.raw)
                    tokens +=
                        buildNumberToken(piece, ascii, "ur:pos:propn_num", includeReading = true)
                }
                else -> {
                    val ord = pieceToOrd[pi] ?: 0
                    val prevW = if (ord > 0) rawPieces[wPieceIdxs[ord - 1]].raw else ""
                    val nextW =
                        if (ord + 1 < wPieceIdxs.size) rawPieces[wPieceIdxs[ord + 1]].raw else ""
                    val norm = foldUr(piece.raw)
                    if (norm == "نے") clauseHasNe = true
                    val ctx =
                        UrWordCtx(
                            raw = piece.raw,
                            norm = norm,
                            prevN = foldUr(prevW),
                            nextN = foldUr(nextW),
                            prevPos = prevResolvedWordPos(tokens),
                            romAuto = if (piece.raw.length <= 128) romanizeUr(piece.raw) else "",
                            izafat = hasIzafatUr(piece.raw),
                            isSentStart = isSentenceStart(tokens, SENT_END_PUNCTS_UR),
                            hasNeBefore = clauseHasNe,
                        )
                    tokens += resolveUrWordToken(piece, ctx, regFlags)
                }
            }
        }
    }

    private fun finalizeUrduRegister(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        regFlags: List<UniversalRegisterFlag>,
        constructions: MutableList<ClauseBracket>,
    ): String {
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val adabWords = setOf("جی", "تشریف", "فرمائیے", "مہربانی")
        val hasAdab = wordIdxs.any { foldUr(tokens[it].raw) in adabWords }
        if ("آپ" in lemsSeen || hasAdab) {
            constructions +=
                ClauseBracket(
                    "politeness_adab",
                    "آپ / آداب",
                    "Courteous آداب register (آپ / جی / تشریف)",
                    "آپ / جی",
                    "Uses Urdu’s respectful آپ courtesy tier and/or آداب honorific markers.",
                )
        }
        return when {
            regFlags.any { it.variety == "COLL" || it.variety == "SLANG" } -> "chat_slang_detected"
            "آپ" in lemsSeen || hasAdab -> "polite_adab"
            "تم" in lemsSeen -> "familiar_tum"
            else -> "standard"
        }
    }

    private fun resolveUrWordToken(
        piece: V2RawPiece,
        ctx: UrWordCtx,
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
                        cardsForIds("ur:pos:adv"),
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
        val cNotes = mutableListOf<String>()
        if (rm != null) cNotes += rm.note
        if (piece.raw.any { it == 'ي' || it == 'ك' || it == 'ه' }) {
            cNotes += "Arabic ي/ك/ه normalized to standard Urdu Nastaliq ی/ک/ہ."
        }
        return UniversalToken(
            kind = "word",
            raw = piece.raw,
            startUtf16 = piece.startUtf16,
            endUtf16 = piece.endUtf16,
            resolved = prim != null,
            chatNotes = cNotes,
            primary = prim,
        )
    }

    private fun urParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            out["infinitive"] = lemma
            if (lemma.endsWith("نا") && lemma.length >= 3) {
                val st = lemma.dropLast(2)
                out["stem"] = st
                out["hab_m_sg"] = "${st}تا"
                out["subj_1s"] = "${st}وں"
                out["imp_tum"] =
                    when (lemma) {
                        "کرنا" -> "کرو"
                        "لینا" -> "لو"
                        "دینا" -> "دو"
                        else -> "${st}و"
                    }
                out["imp_aap"] =
                    when (lemma) {
                        "کرنا" -> "کیجیے"
                        "لینا" -> "لیجیے"
                        "دینا" -> "دیجیے"
                        else -> "${st}یے"
                    }
            }
            out
        }

    private fun enrichCardsUr(
        initial: List<UniversalCard>,
        norm: String,
        lem: String,
        pos: String,
        izafat: Boolean = false,
    ): List<UniversalCard> {
        val cards = initial.toMutableList()
        if (izafat) {
            support.cards["ur:syntax:izafat"]?.let { izCard ->
                if (cards.none { it.cardId == izCard.cardId }) cards.add(0, izCard)
            }
        }
        if (cards.isNotEmpty()) return cards
        return cardsForIds(defaultUrCardId(norm, lem, pos))
    }

    private fun defaultUrCardId(norm: String, lem: String, pos: String): String =
        when {
            norm == "نے" -> "ur:postp:ne"
            norm == "کو" -> "ur:postp:ko"
            norm in setOf("کا", "کے", "کی") -> "ur:postp:ka_ke_ki"
            pos == "prep" -> "ur:postp:loc_abl"
            pos == "pron" || pos == "det" -> "ur:pron:core"
            pos == "conj" || pos == "conj_sub" -> "ur:conj:core"
            pos == "part" -> "ur:part:focus_neg"
            pos == "adj" -> "ur:pos:adj"
            pos == "adv" || pos == "intj" -> "ur:pos:adv"
            pos == "propn" || pos == "num" -> "ur:pos:propn_num"
            pos == "aux" -> "ur:verb:copula"
            pos == "verb" ->
                if (lem.endsWith("نا") && (norm.endsWith("نا") || norm.endsWith("نے")))
                    "ur:form:NFIN_KAR"
                else "ur:aspect:pfv"
            else -> "ur:pos:noun"
        }

    private fun analyzeWord(ctx: UrWordCtx): UniversalEntry? {
        if (ctx.norm.isEmpty()) return null
        analyzeMeinOrKiyaUr(ctx)?.let {
            return it
        }
        analyzeKiOrKarUr(ctx)?.let {
            return it
        }
        analyzeClosedOrIrregUr(ctx)?.let {
            return it
        }
        analyzePreAuxStemUr(ctx)?.let {
            return it
        }
        lookupLexOrInflUr(ctx)?.let {
            return it
        }
        if (ctx.norm.length > 64) return null
        return peelUrduVerbOrNominal(ctx)
    }

    private fun analyzePreAuxStemUr(ctx: UrWordCtx): UniversalEntry? {
        val auxTriggers =
            setOf("رہا", "رہی", "رہے", "سکتا", "سکتی", "سکتے", "پایا", "چکا", "چکی", "چکے", "کر")
        if (ctx.norm.length > 64 || ctx.nextN !in auxTriggers) return null
        val b = urLex("${ctx.norm}نا").firstOrNull { it.pos == "verb" } ?: return null
        val cid =
            if (ctx.nextN == "کر") "ur:form:NFIN_KAR"
            else if (ctx.nextN.startsWith("رہ")) "ur:aspect:prog" else "ur:verb:vector_modal"
        val extraC = if (cid == "ur:aspect:prog") "ur:progressive_raha" else "ur:light_vector_verbs"
        val rom = if (b.reading.endsWith("nā")) b.reading.dropLast(2) else ctx.romAuto
        return buildEntry(
            V2EntrySpec(
                ctx.raw,
                b.lemma,
                "verb",
                b.shortGloss,
                splitSenses(b.senses, 3),
                cardsForIds(cid),
                reading = rom,
                subpos = "bare stem",
                morphemes = listOf(MorphemePiece(ctx.raw, b.shortGloss, "verb_stem")),
                features = mapOf("form" to "stem"),
                paradigm = urParadigm(b.lemma),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = b.usageNotes,
                        extraConcepts = listOf(extraC),
                    ),
            )
        )
    }

    private fun lookupLexOrInflUr(ctx: UrWordCtx): UniversalEntry? {
        val lexAll = urLex(ctx.norm)
        val inflAll = queryInfl(ctx.norm, limit = 18)
        var bestLex = lexAll.firstOrNull()
        var bestInfl = inflAll.firstOrNull()

        if (
            inflAll.isNotEmpty() &&
                (ctx.nextN in POSTPOSITIONS_UR || ctx.nextN in COMPOUND_POSTP_TAILS_UR)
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
            return buildFromLexUr(ctx, chosenLex)
        }
        return bestInfl?.let { buildFromInflUr(ctx, it) }
    }

    private fun buildFromLexUr(ctx: UrWordCtx, lex: GrammarLexRow): UniversalEntry {
        val fDict = LinkedHashMap<String, String>()
        if (lex.subpos == "m" || lex.subpos == "f") fDict["gen"] = lex.subpos
        if (ctx.izafat) fDict["izafat"] = "yes"
        val initC =
            if (lex.pos == "verb" && lex.lemma.endsWith("نا")) cardsForIds("ur:form:NFIN_KAR")
            else emptyList()
        val cards = enrichCardsUr(initC, ctx.norm, lex.lemma, lex.pos, ctx.izafat)
        val romOut = lex.reading.ifEmpty { ctx.romAuto } + if (ctx.izafat) "-e" else ""
        val morphs =
            listOf(MorphemePiece(normUr(ctx.raw), lex.shortGloss, lex.pos)) +
                if (ctx.izafat) listOf(MorphemePiece("ـِ", "izafat (-e)", "linker"))
                else emptyList()
        return buildEntry(
            V2EntrySpec(
                ctx.raw,
                lex.lemma,
                lex.pos,
                lex.shortGloss,
                splitSenses(lex.senses, 3),
                cards,
                reading = romOut,
                subpos = if (ctx.izafat) "+izafat" else lex.subpos,
                morphemes = morphs,
                features = fDict,
                paradigm = if (lex.pos == "verb") urParadigm(lex.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = lex.usageNotes,
                        extraNote = lex.preferredNote,
                        extraConcepts =
                            if (ctx.izafat) listOf("ur:perso_arabic_izafat") else emptyList(),
                    ),
            )
        )
    }

    private fun buildFromInflUr(ctx: UrWordCtx, infl: GrammarInflRow): UniversalEntry {
        val lemRows = urLex(foldUr(infl.lemma))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(infl.lemma)
        val unote = base?.usageNotes.orEmpty()
        val (fd0, fCards, fLbl) = humanUrFeats(infl.features)
        val fDict = if (ctx.izafat) fd0 + ("izafat" to "yes") else fd0
        val cards = enrichCardsUr(cardsForIds(fCards), ctx.norm, infl.lemma, infl.pos, ctx.izafat)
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
                morphemes = listOf(MorphemePiece(normUr(ctx.raw), mGl, infl.pos)),
                features = fDict,
                paradigm = if (infl.pos == "verb") urParadigm(infl.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            if (fDict["case"] == "obl") listOf("ur:postpositions_oblique")
                            else emptyList(),
                    ),
            )
        )
    }

    private fun analyzeMeinOrKiyaUr(ctx: UrWordCtx): UniversalEntry? {
        if (ctx.norm == "میں") {
            val nonNomPrev = ctx.prevPos !in setOf("noun", "propn", "adj", "det")
            val isPronI =
                (ctx.isSentStart ||
                    ctx.nextN in setOf("نے", "بھی", "تو") ||
                    (ctx.nextN.endsWith("وں") && ctx.nextN != "ہوں" && nonNomPrev) ||
                    ctx.prevPos in setOf("", "conj", "conj_sub", "punct", "part") ||
                    ctx.prevN in setOf("کہ", "اگر", "لیکن", "اور")) &&
                    ctx.prevN !in setOf("بارے", "اس", "ان", "جس", "کس")
            val unote = firstUsageNote(urLex("میں"))
            return if (isPronI) {
                buildEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "میں",
                        "pron",
                        "I",
                        listOf("1st-person singular subject pronoun (میں maiṉ)"),
                        cardsForIds("ur:pron:core"),
                        reading = "maiṉ",
                        subpos = "1sg",
                        morphemes = listOf(MorphemePiece("میں", "I", "pron")),
                        features = mapOf("per" to "1", "num" to "sg"),
                        meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
                    )
                )
            } else {
                buildEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "میں",
                        "prep",
                        "in / inside",
                        listOf(
                            "locative postposition ‘in / inside’ (میں meṉ, triggering oblique case before it)"
                        ),
                        cardsForIds("ur:postp:loc_abl"),
                        reading = "meṉ",
                        subpos = "loc",
                        morphemes = listOf(MorphemePiece("میں", "in", "postp")),
                        meta =
                            V2NotesConcepts(
                                usageNotes = unote,
                                extraNote = unote,
                                extraConcepts = listOf("ur:postpositions_oblique"),
                            ),
                    )
                )
            }
        }
        if (ctx.norm == "کیا") return analyzeKiyaHomographUr(ctx)
        return null
    }

    private fun analyzeKiyaHomographUr(ctx: UrWordCtx): UniversalEntry {
        val hasSukunQ = '\u0652' in ctx.raw
        val hasKasraV = '\u0650' in ctx.raw
        val isVerbKiya =
            hasKasraV ||
                (!hasSukunQ &&
                    !ctx.isSentStart &&
                    (ctx.hasNeBefore ||
                        ctx.nextN in setOf("گیا", "جا", "جاتا", "تھا") ||
                        (ctx.nextN.isEmpty() && ctx.prevPos == "noun")))
        val unote = firstUsageNote(urLex("کیا")).ifEmpty { firstUsageNote(urLex("کرنا")) }
        if (isVerbKiya) {
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    "کرنا",
                    "verb",
                    "did / made (m.sg)",
                    listOf("masculine singular perfective participle of کرنا (‘did / made’)"),
                    cardsForIds("ur:aspect:pfv"),
                    reading = "kiyā",
                    subpos = "m.sg pfv.",
                    morphemes = listOf(MorphemePiece(ctx.raw, "did (m.sg)", "verb")),
                    features = mapOf("gen" to "m", "num" to "sg", "aspect" to "pfv"),
                    paradigm = urParadigm("کرنا"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts =
                                if (ctx.hasNeBefore) listOf("ur:ergative_ne_agreement")
                                else emptyList(),
                        ),
                )
            )
        }
        val kp = if (ctx.isSentStart) "part" else "pron"
        return buildEntry(
            V2EntrySpec(
                ctx.raw,
                "کیا",
                kp,
                if (ctx.isSentStart) "yes/no Q?" else "what?",
                listOf(
                    if (ctx.isSentStart) "sentence-initial yes/no question particle"
                    else "interrogative pronoun ‘what?’"
                ),
                cardsForIds("ur:part:focus_neg"),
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

    private fun analyzeKiOrKarUr(ctx: UrWordCtx): UniversalEntry? {
        val kiAfter = setOf("ہے", "تھی", "ہیں", "گئی", "جاتی", "اور", "لیکن", "کہ")
        if (
            ctx.norm == "کی" &&
                (ctx.nextN.isEmpty() || ctx.nextN in kiAfter) &&
                ctx.prevN !in setOf("", "کے") &&
                ctx.hasNeBefore
        ) {
            val unote = firstUsageNote(urLex("کرنا"))
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    "کرنا",
                    "verb",
                    "did / made (f.)",
                    listOf(
                        "feminine perfective participle of کرنا (agreeing with feminine object under نے!)"
                    ),
                    cardsForIds("ur:aspect:pfv"),
                    reading = "kī",
                    subpos = "f. pfv.",
                    morphemes = listOf(MorphemePiece(ctx.raw, "did (f.)", "verb")),
                    features = mapOf("gen" to "f", "aspect" to "pfv"),
                    paradigm = urParadigm("کرنا"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = listOf("ur:ergative_ne_agreement"),
                        ),
                )
            )
        }
        if (ctx.norm == "کر") {
            val isConv =
                ctx.prevPos == "verb" &&
                    ctx.nextN !in setOf("رہا", "رہی", "رہے", "سکتا", "سکتی", "سکتے")
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    if (isConv) "کر" else "کرنا",
                    if (isConv) "part" else "verb",
                    if (isConv) "having ~ed" else "do (stem)",
                    listOf(
                        if (isConv) "conjunctive participle marker (‘having done X, then…’)"
                        else "bare stem / intimate imperative of کرنا (‘do’)"
                    ),
                    cardsForIds("ur:form:NFIN_KAR"),
                    reading = "kar",
                    subpos = if (isConv) "conj. linker" else "bare stem",
                    morphemes =
                        listOf(
                            MorphemePiece(
                                ctx.raw,
                                if (isConv) "having ~ed" else "do",
                                if (isConv) "suffix" else "verb_stem",
                            )
                        ),
                    features = mapOf("form" to if (isConv) "conv" else "stem"),
                    paradigm = if (isConv) emptyMap() else urParadigm("کرنا"),
                    meta = V2NotesConcepts(conceptPos = "verb"),
                )
            )
        }
        return null
    }

    private fun analyzeClosedOrIrregUr(ctx: UrWordCtx): UniversalEntry? {
        FUSED_PRON_UR[ctx.norm]?.let { sp ->
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    sp.lemma,
                    sp.pos,
                    sp.gloss,
                    listOf("${sp.gloss} (${sp.stemDisp} + ${sp.postpDisp})"),
                    cardsForIds(sp.card1, sp.card2),
                    reading = sp.reading,
                    subpos = sp.subpos,
                    morphemes =
                        listOf(
                            MorphemePiece(sp.stemDisp, sp.lemma, "pron"),
                            MorphemePiece(sp.postpDisp, sp.postpGloss, "postp"),
                        ),
                    features = mapOf("case" to if (sp.postpDisp == "کو") "dat" else "obl"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Fused oblique pronoun ${sp.lemma} + ${sp.postpDisp}.",
                            extraConcepts = listOf("ur:postpositions_oblique"),
                        ),
                )
            )
        }
        if (!(ctx.norm == "لیے" && ctx.prevN == "کے")) {
            IRREG_VERBS_UR[ctx.norm]?.let { sp ->
                val cl =
                    enrichCardsUr(cardsForIds(sp.cardId), ctx.norm, sp.lemma, sp.pos, ctx.izafat)
                val unote = firstUsageNote(urLex(foldUr(sp.lemma)))
                return buildEntry(
                    V2EntrySpec(
                        ctx.raw,
                        sp.lemma,
                        sp.pos,
                        sp.gloss,
                        listOf("${sp.gloss} (${sp.lemma})"),
                        cl,
                        reading = sp.reading,
                        subpos = sp.subpos,
                        morphemes = listOf(MorphemePiece(ctx.raw, sp.gloss, sp.pos)),
                        features = sp.features,
                        paradigm =
                            if (sp.lemma.endsWith("نا")) urParadigm(sp.lemma) else emptyMap(),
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
        return analyzeClosedExactUr(ctx)
    }

    private fun analyzeClosedExactUr(ctx: UrWordCtx): UniversalEntry? {
        val sp = CLOSED_UR[ctx.norm] ?: return null
        var pos = sp.pos
        val nonDetNext = setOf("ہے", "تھا", "تھی", "ہیں", "بھی", "تو", "ہی", "نہیں")
        if (
            (ctx.norm == "یہ" || ctx.norm == "وہ") &&
                ctx.nextN.isNotEmpty() &&
                ctx.nextN !in POSTPOSITIONS_UR &&
                ctx.nextN !in nonDetNext
        ) {
            val nxt = urLex(ctx.nextN).firstOrNull()
            if (nxt != null && (nxt.pos == "noun" || nxt.pos == "adj")) pos = "det"
        }
        val cl = enrichCardsUr(cardsForIds(sp.cardId), ctx.norm, sp.lemma, pos, ctx.izafat)
        val unote =
            firstUsageNote(urLex(foldUr(sp.lemma))).ifEmpty { firstUsageNote(urLex(ctx.norm)) }
        val feats =
            (if ("obl" in sp.subpos) mapOf("case" to "obl") else emptyMap()) +
                if (ctx.izafat) mapOf("izafat" to "yes") else emptyMap()
        val rom = sp.reading + if (ctx.izafat && !sp.reading.endsWith("-e")) "-e" else ""
        return buildEntry(
            V2EntrySpec(
                ctx.raw,
                sp.lemma,
                pos,
                sp.gloss,
                listOf("${sp.gloss} (${sp.lemma})"),
                cl,
                reading = rom,
                subpos = sp.subpos,
                morphemes = listOf(MorphemePiece(normUr(ctx.raw), sp.gloss, pos)),
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            if (ctx.norm == "نے") listOf("ur:ergative_ne_agreement")
                            else emptyList(),
                    ),
            )
        )
    }

    private data class UrNomTrial(
        val cand: String,
        val suf: String,
        val label: String,
        val feats: Map<String, String>,
        val cardId: String,
    )

    private fun peelUrduVerbOrNominal(ctx: UrWordCtx): UniversalEntry? {
        for (rule in VERB_ENDINGS_UR) {
            if (!ctx.norm.endsWith(rule.suffix) || ctx.norm.length <= rule.suffix.length) continue
            val st = ctx.norm.dropLast(rule.suffix.length)
            val b = urLex("${st}نا").firstOrNull { it.pos == "verb" } ?: continue
            val isFutSubj = ctx.nextN in setOf("گا", "گی", "گے")
            val useCid = if (isFutSubj) "ur:tense:FUT" else rule.cardId
            val cl = enrichCardsUr(cardsForIds(useCid), ctx.norm, b.lemma, "verb", ctx.izafat)
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    b.lemma,
                    "verb",
                    b.shortGloss,
                    splitSenses(b.senses, 3),
                    cl,
                    reading = ctx.romAuto,
                    subpos = if (isFutSubj) "fut. base" else rule.label,
                    morphemes =
                        listOf(
                            MorphemePiece(st, b.shortGloss, "verb_stem"),
                            MorphemePiece(rule.suffix, rule.label, "ending"),
                        ),
                    features = if (isFutSubj) rule.features + ("tense" to "fut") else rule.features,
                    paradigm = urParadigm(b.lemma),
                    meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.usageNotes),
                )
            )
        }
        val bareNext =
            setOf(
                "رہا",
                "رہی",
                "رہے",
                "سکتا",
                "سکتی",
                "سکتے",
                "پایا",
                "چکا",
                "چکی",
                "چکے",
                "گیا",
                "گئی",
                "گئے",
                "لیا",
                "دیا",
                "لو",
                "دو",
                "جاؤ",
                "کر",
            )
        if (ctx.nextN in bareNext) {
            val b = urLex("${ctx.norm}نا").firstOrNull { it.pos == "verb" }
            if (b != null) {
                val cid =
                    if (ctx.nextN == "کر") "ur:form:NFIN_KAR"
                    else if (ctx.nextN.startsWith("رہ")) "ur:aspect:prog"
                    else "ur:verb:vector_modal"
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
                        paradigm = urParadigm(b.lemma),
                        meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.usageNotes),
                    )
                )
            }
        }
        return tryPeelNominalUr(ctx)
    }

    private fun tryPeelNominalUr(ctx: UrWordCtx): UniversalEntry? {
        val trials = buildUrNomTrials(ctx.norm, ctx.nextN)
        for (tr in trials) {
            val b = urLex(tr.cand).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
            val cl = enrichCardsUr(cardsForIds(tr.cardId), ctx.norm, b.lemma, b.pos, ctx.izafat)
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    b.lemma,
                    b.pos,
                    b.shortGloss,
                    splitSenses(b.senses, 3),
                    cl,
                    reading = ctx.romAuto,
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
                                    if (tr.feats["case"] == "obl") "ur:postpositions_oblique"
                                    else "core:plural"
                                ),
                        ),
                )
            )
        }
        return null
    }

    private fun buildUrNomTrials(norm: String, nextN: String): List<UrNomTrial> {
        val trials = mutableListOf<UrNomTrial>()
        if (norm.endsWith("یوں") && norm.length >= 4) {
            trials +=
                UrNomTrial(
                    norm.dropLast(3) + "ی",
                    "یوں",
                    "f.pl obl.",
                    mapOf("gen" to "f", "num" to "pl", "case" to "obl"),
                    "ur:case:oblique",
                )
        }
        if (norm.endsWith("یاں") && norm.length >= 4) {
            trials +=
                UrNomTrial(
                    norm.dropLast(3) + "ی",
                    "یاں",
                    "f.pl",
                    mapOf("gen" to "f", "num" to "pl"),
                    "ur:pos:noun",
                )
        }
        if (norm.endsWith("وں") && norm.length >= 3) {
            trials +=
                UrNomTrial(
                    norm.dropLast(2) + "ا",
                    "وں",
                    "pl obl.",
                    mapOf("num" to "pl", "case" to "obl"),
                    "ur:case:oblique",
                )
            trials +=
                UrNomTrial(
                    norm.dropLast(2) + "ہ",
                    "وں",
                    "pl obl.",
                    mapOf("num" to "pl", "case" to "obl"),
                    "ur:case:oblique",
                )
            trials +=
                UrNomTrial(
                    norm.dropLast(2),
                    "وں",
                    "pl obl.",
                    mapOf("num" to "pl", "case" to "obl"),
                    "ur:case:oblique",
                )
        }
        if (norm.endsWith("یں") && norm.length >= 3) {
            trials +=
                UrNomTrial(
                    norm.dropLast(2),
                    "یں",
                    "f.pl",
                    mapOf("gen" to "f", "num" to "pl"),
                    "ur:pos:noun",
                )
        }
        if (norm.endsWith("ات") && norm.length >= 4) {
            trials +=
                UrNomTrial(
                    norm.dropLast(2),
                    "ات",
                    "Ar. pl (-āt)",
                    mapOf("num" to "pl"),
                    "ur:syntax:izafat",
                )
            trials +=
                UrNomTrial(
                    norm.dropLast(2) + "ہ",
                    "ات",
                    "Ar. pl (-āt)",
                    mapOf("num" to "pl"),
                    "ur:syntax:izafat",
                )
        }
        if (norm.endsWith("ے") && norm.length >= 3) {
            val isObl = nextN in POSTPOSITIONS_UR || nextN in COMPOUND_POSTP_TAILS_UR
            val cidE = if (isObl) "ur:case:oblique" else "ur:pos:noun"
            val fdE =
                mapOf("gen" to "m") + if (isObl) mapOf("case" to "obl") else mapOf("num" to "pl")
            val lblE = if (isObl) "m.obl" else "m.pl/obl"
            trials += UrNomTrial(norm.dropLast(1) + "ا", "ے", lblE, fdE, cidE)
            trials += UrNomTrial(norm.dropLast(1) + "ہ", "ے", lblE, fdE, cidE)
        }
        if (norm.endsWith("ی") && norm.length >= 3) {
            trials +=
                UrNomTrial(norm.dropLast(1) + "ا", "ی", "f.", mapOf("gen" to "f"), "ur:pos:adj")
        }
        return trials
    }
}
