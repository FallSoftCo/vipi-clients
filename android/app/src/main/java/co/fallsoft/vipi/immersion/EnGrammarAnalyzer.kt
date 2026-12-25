package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.EnGrammarRules.ASCII_LETTER_RE
import co.fallsoft.vipi.immersion.EnGrammarRules.COMMON_BASE_VERBS
import co.fallsoft.vipi.immersion.EnGrammarRules.DECADE_APOS_RE
import co.fallsoft.vipi.immersion.EnGrammarRules.DET_LIKE
import co.fallsoft.vipi.immersion.EnGrammarRules.DOUBLE_CONTR_RE
import co.fallsoft.vipi.immersion.EnGrammarRules.ENCLITIC_EN_RE
import co.fallsoft.vipi.immersion.EnGrammarRules.HOMOGRAPH_BASE_GUARDS
import co.fallsoft.vipi.immersion.EnGrammarRules.IRREG_PAST_PARTICIPLES
import co.fallsoft.vipi.immersion.EnGrammarRules.KEEP_WHOLE_APOS
import co.fallsoft.vipi.immersion.EnGrammarRules.MODALS
import co.fallsoft.vipi.immersion.EnGrammarRules.NEG_NT_RE
import co.fallsoft.vipi.immersion.EnGrammarRules.NEVER_BASE_VERBS
import co.fallsoft.vipi.immersion.EnGrammarRules.NON_NOMINAL_HEADS
import co.fallsoft.vipi.immersion.EnGrammarRules.OBJ_PRON
import co.fallsoft.vipi.immersion.EnGrammarRules.PHRASAL_PARTICLES
import co.fallsoft.vipi.immersion.EnGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.EnGrammarRules.RAW_CHUNK_RE
import co.fallsoft.vipi.immersion.EnGrammarRules.SENT_END_PUNCTS
import co.fallsoft.vipi.immersion.EnGrammarRules.SUBJ_3SG_PRON
import co.fallsoft.vipi.immersion.EnGrammarRules.SUBJ_PRON
import co.fallsoft.vipi.immersion.EnGrammarRules.SUFFIX_FALLBACKS
import co.fallsoft.vipi.immersion.EnGrammarRules.UNCOUNTABLE_TRAPS
import co.fallsoft.vipi.immersion.EnGrammarRules.foldEn
import co.fallsoft.vipi.immersion.EnGrammarRules.humanEnFeats
import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Offline English (`en`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class EnGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("en", dbFile))

    internal data class EnWordCtx(
        val raw: String,
        val rawNfc: String,
        val low: String,
        val norm: String,
        val prevRaw: String,
        val nextRaw: String,
        val next2Raw: String,
        val prevN: String,
        val nextN: String,
        val next2N: String,
        val prevPos: String,
        val isSentStart: Boolean,
    )

    private val disambiguator = EnGrammarDisambiguator(this)
    private val syntax = EnGrammarSyntax(this, loadEnPhrasalRules())

    internal fun enLex(norm: String): List<GrammarLexRow> = queryLexEn(norm)

    internal fun makeEntry(spec: V2EntrySpec): UniversalEntry = buildEntry(spec)

    internal fun cards(vararg ids: String): List<UniversalCard> = cardsForIds(*ids)

    internal fun cardById(id: String): UniversalCard? = support.cards[id]

    internal fun regMarkerNote(low: String): String? = support.regMarkers[low]?.note

    internal fun usageNoteFor(norm: String): String = firstUsageNote(queryLexEn(norm))

    override fun explain(text: String): UniversalMessage {
        val rawPieces = tokenizeEnglish(text)
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        val wordPieceIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val pieceToOrd = HashMap<Int, Int>(wordPieceIdxs.size)
        wordPieceIdxs.forEachIndexed { ord, pi -> pieceToOrd[pi] = ord }

        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "en:pos:propn_num")
                else -> {
                    val ord = pieceToOrd[pi] ?: 0
                    val prevW = if (ord > 0) rawPieces[wordPieceIdxs[ord - 1]].raw else ""
                    val nextW =
                        if (ord + 1 < wordPieceIdxs.size) rawPieces[wordPieceIdxs[ord + 1]].raw
                        else ""
                    val next2W =
                        if (ord + 2 < wordPieceIdxs.size) rawPieces[wordPieceIdxs[ord + 2]].raw
                        else ""
                    tokens += resolveWordToken(piece, prevW, nextW, next2W, tokens, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawJoined = foldEn(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldEn(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined)
        val constructions = syntax.detectConstructions(tokens, wordIdxs)
        val hasPolite =
            wordIdxs.withIndex().any { (k, wi) ->
                val fn = foldEn(tokens[wi].raw)
                (fn == "could" || fn == "would") &&
                    k + 1 < wordIdxs.size &&
                    foldEn(tokens[wordIdxs[k + 1]].raw) == "you"
            }
        val hasSpoken = wordIdxs.any { tokens[it].primary?.subpos == "spoken contr." }
        val regStatus =
            when {
                regFlags.isNotEmpty() || hasSpoken -> "chat_slang_detected"
                hasPolite -> "polite"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun resolveWordToken(
        piece: V2RawPiece,
        prevW: String,
        nextW: String,
        next2W: String,
        tokensSoFar: List<UniversalToken>,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldEn(piece.raw)
        val rm = support.regMarkers[norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val ctx =
            makeCtx(
                piece.raw,
                prevW,
                nextW,
                next2W,
                prevResolvedWordPos(tokensSoFar),
                isSentenceStart(tokensSoFar, SENT_END_PUNCTS),
            )
        var prim = analyzeWord(ctx, allowCompound = true)
        if (prim == null && rm != null) {
            val cid = if (rm.variety == "COLL") "en:contr:spoken" else "en:pos:adv"
            val pos = if (rm.variety == "CHAT" || rm.variety == "SLANG") "adv" else "intj"
            prim =
                buildEntry(
                    V2EntrySpec(
                        surface = piece.raw,
                        lemma = rm.stdEquiv,
                        pos = pos,
                        shortGloss = rm.stdEquiv.take(20),
                        senses = listOf(rm.note),
                        cards = cardsForIds(cid),
                        subpos = rm.variety.lowercase(Locale.ROOT),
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

    private fun makeCtx(
        raw: String,
        prevRaw: String,
        nextRaw: String,
        next2Raw: String,
        prevPos: String,
        isSentStart: Boolean,
    ): EnWordCtx {
        val rawNfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        return EnWordCtx(
            raw = raw,
            rawNfc = rawNfc,
            low = rawNfc.lowercase(Locale.ROOT).replace('’', '\''),
            norm = foldEn(rawNfc),
            prevRaw = prevRaw,
            nextRaw = nextRaw,
            next2Raw = next2Raw,
            prevN = foldEn(prevRaw),
            nextN = foldEn(nextRaw),
            next2N = foldEn(next2Raw),
            prevPos = prevPos,
            isSentStart = isSentStart,
        )
    }

    private fun tokenizeEnglish(text: String): List<V2RawPiece> =
        scanProtectedAndChunks(text, RAW_CHUNK_RE) { seg, baseStart ->
            val pieces = mutableListOf<V2RawPiece>()
            var pos = baseStart
            var quoteOpen = false
            for (m in RAW_CHUNK_RE.findAll(seg)) {
                val v = m.value
                val endPos = pos + v.length
                if (!v.all(Char::isWhitespace)) {
                    when {
                        PUNCT_RE.matches(v) -> pieces += V2RawPiece("punct", v, pos, endPos)
                        v == "'" || v == "’" -> {
                            pieces += V2RawPiece("punct", v, pos, endPos)
                            quoteOpen = !quoteOpen
                        }
                        isAsciiDigits(v) -> pieces += V2RawPiece("num_tok", v, pos, endPos)
                        ASCII_LETTER_RE.containsMatchIn(v) -> {
                            val (sub, nextQuote) = splitEnglishToken(v, pos, quoteOpen)
                            pieces += sub
                            quoteOpen = nextQuote
                        }
                        else -> pieces += V2RawPiece("other", v, pos, endPos)
                    }
                }
                pos = endPos
            }
            pieces
        }

    private fun splitEnglishToken(
        chunk: String,
        startU16: Int,
        initialQuoteOpen: Boolean,
    ): Pair<List<V2RawPiece>, Boolean> {
        if (chunk.length <= 24 && foldEn(chunk) in KEEP_WHOLE_APOS) {
            return listOf(V2RawPiece("word", chunk, startU16, startU16 + chunk.length)) to
                initialQuoteOpen
        }
        val leading = mutableListOf<V2RawPiece>()
        val trailingRev = mutableListOf<V2RawPiece>()
        var rem = chunk
        var curStart = startU16
        var quoteOpen = initialQuoteOpen

        while (rem.length > 1 && (rem[0] == '\'' || rem[0] == '’')) {
            if (rem.length <= 6 && DECADE_APOS_RE.matches(rem)) {
                return (leading + V2RawPiece("word", rem, curStart, curStart + rem.length)) to
                    quoteOpen
            }
            if (rem.length <= 24 && foldEn(rem) in KEEP_WHOLE_APOS) {
                return (leading + V2RawPiece("word", rem, curStart, curStart + rem.length)) to
                    quoteOpen
            }
            leading += V2RawPiece("punct", rem.substring(0, 1), curStart, curStart + 1)
            curStart += 1
            rem = rem.substring(1)
            quoteOpen = true
        }

        var curEnd = curStart + rem.length
        while (rem.length > 1 && (rem.last() == '\'' || rem.last() == '’')) {
            if (rem.length <= 24 && foldEn(rem) in KEEP_WHOLE_APOS) break
            val stem = rem.substring(0, rem.length - 1)
            val ap = rem.substring(rem.length - 1)
            val isPlPoss =
                !quoteOpen &&
                    stem.length >= 3 &&
                    (stem.last() == 's' || stem.last() == 'S') &&
                    stem.all(Char::isLetter)
            if (isPlPoss) {
                val out =
                    leading +
                        V2RawPiece("word", stem, curStart, curEnd - 1) +
                        V2RawPiece("word", ap, curEnd - 1, curEnd) +
                        trailingRev.asReversed()
                return out to false
            }
            trailingRev += V2RawPiece("punct", ap, curEnd - 1, curEnd)
            curEnd -= 1
            rem = stem
            quoteOpen = false
        }

        val core = splitEnglishContractionCore(rem, curStart)
        return (leading + core + trailingRev.asReversed()) to quoteOpen
    }

    private fun splitEnglishContractionCore(rem: String, startU16: Int): List<V2RawPiece> {
        val totalEnd = startU16 + rem.length
        if (rem.length <= 24 && foldEn(rem) in KEEP_WHOLE_APOS) {
            return listOf(V2RawPiece("word", rem, startU16, totalEnd))
        }
        if (rem.length <= 48) {
            DOUBLE_CONTR_RE.matchEntire(rem)?.let { m ->
                val p1 = m.groupValues[1].ifEmpty { m.groupValues[4] }
                val p2 = m.groupValues[2].ifEmpty { m.groupValues[5] }
                val p3 = m.groupValues[3].ifEmpty { m.groupValues[6] }
                val u1 = startU16 + p1.length
                val u2 = u1 + p2.length
                return listOf(
                    V2RawPiece("word", p1, startU16, u1),
                    V2RawPiece("word", p2, u1, u2),
                    V2RawPiece("word", p3, u2, totalEnd),
                )
            }
            NEG_NT_RE.matchEntire(rem)?.let { m ->
                val p1 = m.groupValues[1]
                if (p1.length >= 2) {
                    val u1 = startU16 + p1.length
                    return listOf(
                        V2RawPiece("word", p1, startU16, u1),
                        V2RawPiece("word", m.groupValues[2], u1, totalEnd),
                    )
                }
            }
            ENCLITIC_EN_RE.matchEntire(rem)?.let { m ->
                val p1 = m.groupValues[1]
                val u1 = startU16 + p1.length
                return listOf(
                    V2RawPiece("word", p1, startU16, u1),
                    V2RawPiece("word", m.groupValues[2], u1, totalEnd),
                )
            }
        }
        return listOf(V2RawPiece("word", rem, startU16, totalEnd))
    }

    internal fun enParadigm(lemma: String): Map<String, String> {
        val ll = lemma.lowercase(Locale.ROOT)
        return paradigmCache.getOrPut(ll) {
            when (ll) {
                "be" ->
                    linkedMapOf(
                        "base" to "be",
                        "1s_pres" to "am",
                        "3s_pres" to "is",
                        "past" to "was / were",
                        "participle" to "been",
                        "ing" to "being",
                    )
                "have" ->
                    linkedMapOf(
                        "base" to "have",
                        "3s_pres" to "has",
                        "past" to "had",
                        "participle" to "had",
                        "ing" to "having",
                    )
                "do" ->
                    linkedMapOf(
                        "base" to "do",
                        "3s_pres" to "does",
                        "past" to "did",
                        "participle" to "done",
                        "ing" to "doing",
                    )
                else -> {
                    val out = linkedMapOf("base" to ll)
                    for ((surf, feats) in queryVerbInflections(ll, limit = 0)) {
                        if ("3s_pres" !in out && "PRS;3;SG" in feats) out["3s_pres"] = surf
                        else if ("past" !in out && feats == "V;PST") out["past"] = surf
                        else if ("participle" !in out && "V.PTCP;PST" in feats)
                            out["participle"] = surf
                        else if ("ing" !in out && "V.PTCP;PRS" in feats) out["ing"] = surf
                    }
                    out
                }
            }
        }
    }

    internal fun canBeBaseVerb(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val wn = foldEn(wordRaw)
        if (wn in COMMON_BASE_VERBS) return true
        if (wordRaw[0].isUpperCase() || wn in DET_LIKE || wn in NEVER_BASE_VERBS) return false
        val lex = queryLexEn(wn)
        val vRows = lex.filter { it.pos == "verb" }
        if (vRows.isEmpty()) return false
        val nRows = lex.filter { it.pos == "noun" }
        val vSc = extractSenseCount(vRows[0].extraJson)
        return !(nRows.isNotEmpty() && extractSenseCount(nRows[0].extraJson) > vSc * 5 && vSc <= 3)
    }

    internal fun isPastParticiple(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val wn = foldEn(wordRaw)
        if (wn in IRREG_PAST_PARTICIPLES) return true
        return (wn.endsWith("ed") && wn.length >= 4) ||
            queryInfl(wn).any { "V.PTCP;PST" in it.features }
    }

    internal fun looksNominalHead(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val wn = foldEn(wordRaw)
        if (wn in DET_LIKE || wn in MODALS || wn in NON_NOMINAL_HEADS) return false
        if (wordRaw[0].isUpperCase()) return true
        return queryLexEn(wn).any { it.pos == "noun" || it.pos == "adj" || it.pos == "num" } ||
            queryInfl(wn).any { it.pos == "noun" }
    }

    internal fun enrichCardsEn(
        initial: List<UniversalCard>,
        low: String,
        lem: String,
        pos: String,
    ): List<UniversalCard> {
        val cards = initial.toMutableList()
        contrastCardIdEn(low, lem.lowercase(Locale.ROOT), pos)?.let { cid ->
            support.cards[cid]?.let { c ->
                if (cards.none { it.cardId == cid }) cards.add(0, c)
            }
        }
        if (cards.isNotEmpty()) return cards
        return cardsForIds(defaultEnCardId(low, lem.lowercase(Locale.ROOT), pos))
    }

    private fun contrastCardIdEn(low: String, ll: String, pos: String): String? =
        when {
            (ll == "make" || ll == "do") && pos == "verb" -> "en:contrast:make_do"
            (ll == "say" || ll == "tell") && pos == "verb" -> "en:contrast:say_tell"
            (low == "since" || low == "for") && (pos == "prep" || pos == "conj_sub") ->
                "en:contrast:since_for"
            low in UNCOUNTABLE_TRAPS -> "en:pos:noun"
            else -> null
        }

    private fun defaultEnCardId(low: String, ll: String, pos: String): String =
        when (pos) {
            "det" -> if (low in setOf("a", "an", "the")) "en:det:a_an_the" else "en:det:quant_dem"
            "pron" -> "en:pron:core"
            "prep" -> "en:prep:in_on_at"
            "conj",
            "conj_sub" -> "en:conj:core"
            "part" -> if (low == "to") "en:form:TO_INF" else "en:contr:neg_nt"
            "aux" -> if (ll in MODALS) "en:modal:core" else "en:aux:be_prog_pass"
            "adj" -> "en:pos:adj"
            "adv",
            "intj" -> "en:pos:adv"
            "propn",
            "num" -> "en:pos:propn_num"
            "verb" -> "en:tense:PRS"
            else -> "en:pos:noun"
        }

    private fun analyzeWord(ctx: EnWordCtx, allowCompound: Boolean): UniversalEntry? {
        disambiguator.resolveClosedOrClitic(ctx)?.let {
            return it
        }
        analyzeLexAndInfl(ctx)?.let {
            return it
        }
        return analyzeProductiveFallback(ctx, allowCompound)
    }

    private fun analyzeLexAndInfl(ctx: EnWordCtx): UniversalEntry? {
        val lexAll = queryLexEn(ctx.norm)
        val inflAll = queryInfl(ctx.norm)
        val propLex = lexAll.filter { it.pos == "propn" }
        val nonPropLex = lexAll.filter { it.pos != "propn" }

        if (ctx.rawNfc.isNotEmpty() && ctx.rawNfc[0].isUpperCase() && ctx.low != "i") {
            tryCapitalizedDemonymOrPropnEn(ctx, nonPropLex, propLex, inflAll)?.let {
                return it
            }
        }
        return resolveScoredLexOrInfl(ctx, nonPropLex, propLex, inflAll)
    }

    private fun tryCapitalizedDemonymOrPropnEn(
        ctx: EnWordCtx,
        nonPropLex: List<GrammarLexRow>,
        propLex: List<GrammarLexRow>,
        inflAll: List<GrammarInflRow>,
    ): UniversalEntry? {
        val adjCap = nonPropLex.filter { r ->
            r.pos == "adj" &&
                ("nationality" in r.senses.lowercase(Locale.ROOT) ||
                    "of or pertaining to" in r.senses.lowercase(Locale.ROOT) ||
                    listOf("an", "ish", "ese", "ch", "ic").any(ctx.rawNfc::endsWith))
        }
        if (
            adjCap.isNotEmpty() &&
                ctx.nextRaw.isNotEmpty() &&
                ctx.nextRaw[0].isLowerCase() &&
                looksNominalHead(ctx.nextRaw)
        ) {
            val b = adjCap[0]
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    ctx.rawNfc.lowercase(Locale.ROOT),
                    "adj",
                    b.shortGloss,
                    splitSenses(b.senses, 2),
                    cardsForIds("en:pos:adj"),
                    reading = b.reading,
                    subpos = "demonym",
                )
            )
        }
        val isAllUpper =
            ctx.rawNfc.any(Char::isLetter) &&
                ctx.rawNfc.filter(Char::isLetter).all(Char::isUpperCase)
        if (
            (!ctx.isSentStart && !isAllUpper) ||
                (propLex.isNotEmpty() && nonPropLex.isEmpty() && inflAll.isEmpty())
        ) {
            val b = propLex.firstOrNull()
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    b?.lemma ?: ctx.raw,
                    "propn",
                    (b?.shortGloss ?: ctx.rawNfc).take(20),
                    b?.let { splitSenses(it.senses, 2) } ?: listOf("proper noun (${ctx.raw})"),
                    cardsForIds("en:pos:propn_num"),
                    reading = b?.reading.orEmpty(),
                    subpos = "proper",
                )
            )
        }
        return null
    }

    private data class EnScoreFlags(
        val afterModalOrInf: Boolean,
        val afterNominalMod: Boolean,
        val afterPrep: Boolean,
        val afterBe: Boolean,
        val afterHave: Boolean,
        val afterSubj: Boolean,
        val beforeObjOrDet: Boolean,
    )

    private fun computeScoreFlags(ctx: EnWordCtx): EnScoreFlags {
        val afterModalOrInf =
            ctx.prevN in MODALS ||
                ctx.prevN in setOf("n't", "do", "does", "did", "gonna", "wanna", "gotta", "let") ||
                (ctx.prevN == "to" && ctx.prevPos == "part")
        val afterNominalMod = ctx.prevN in DET_LIKE || ctx.prevPos in setOf("det", "adj", "num")
        val afterPrep = ctx.prevPos == "prep"
        val afterBe =
            ctx.prevN in
                setOf("am", "is", "are", "was", "were", "be", "been", "being", "'m", "'re", "'s")
        val afterHave = ctx.prevN in setOf("have", "has", "had", "'ve", "'d")
        val impStart =
            ctx.isSentStart ||
                ctx.prevN in setOf("please", "and", "or", "then") ||
                ctx.prevRaw in setOf(",", ";", ":")
        val beforeObjOrDet =
            !afterNominalMod &&
                !afterPrep &&
                !afterBe &&
                (ctx.nextN in OBJ_PRON ||
                    (impStart && (ctx.nextN in DET_LIKE || ctx.nextN in PHRASAL_PARTICLES)))
        return EnScoreFlags(
            afterModalOrInf,
            afterNominalMod,
            afterPrep,
            afterBe,
            afterHave,
            ctx.prevN in SUBJ_PRON,
            beforeObjOrDet,
        )
    }

    private fun resolveScoredLexOrInfl(
        ctx: EnWordCtx,
        nonPropLex: List<GrammarLexRow>,
        propLex: List<GrammarLexRow>,
        inflAll: List<GrammarInflRow>,
    ): UniversalEntry? {
        val fl = computeScoreFlags(ctx)
        val bestLex =
            if (nonPropLex.isNotEmpty()) {
                nonPropLex.minWithOrNull(
                    compareBy<GrammarLexRow>(
                        { lexCtxPriority(it, ctx, fl) },
                        { it.freqRank },
                        { -extractSenseCount(it.extraJson) },
                    )
                )
            } else propLex.firstOrNull()

        val bestInfl =
            inflAll
                .filter { it.features != "V;NFIN" }
                .minWithOrNull(
                    compareBy<GrammarInflRow>(
                        { inflPosPriority(it, ctx, fl) },
                        { inflPtcpPriority(it, fl.afterHave || fl.afterBe) },
                        { -inflLemmaSenseCount(it) },
                    )
                )

        if (bestInfl != null && shouldUseEnInfl(ctx, bestLex, bestInfl, fl)) {
            return buildFromEnInfl(ctx, bestInfl)
        }
        if (bestLex == null) return null
        val cards = enrichCardsEn(emptyList(), ctx.low, bestLex.lemma, bestLex.pos)
        val fDict =
            if (bestLex.subpos == "uncountable" || ctx.low in UNCOUNTABLE_TRAPS)
                mapOf("count" to "uncountable")
            else emptyMap()
        return buildEntry(
            V2EntrySpec(
                surface = ctx.raw,
                lemma = bestLex.lemma,
                pos = bestLex.pos,
                shortGloss = bestLex.shortGloss,
                senses = splitSenses(bestLex.senses, 3),
                cards = cards,
                reading = bestLex.reading,
                subpos = bestLex.subpos,
                features = fDict,
                paradigm = if (bestLex.pos == "verb") enParadigm(bestLex.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = bestLex.usageNotes,
                        extraNote = bestLex.preferredNote,
                        registerTag = bestLex.register,
                    ),
            )
        )
    }

    private fun lexCtxPriority(r: GrammarLexRow, ctx: EnWordCtx, fl: EnScoreFlags): Int {
        val sc = extractSenseCount(r.extraJson)
        val nextLowerHead =
            ctx.nextRaw.isNotEmpty() &&
                ctx.nextRaw[0].isLowerCase() &&
                looksNominalHead(ctx.nextRaw)
        return when {
            fl.afterModalOrInf || fl.beforeObjOrDet ->
                if (r.pos == "verb") 0 else if (r.pos == "adv") 1 else 3
            fl.afterNominalMod -> nominalModLexPri(r.pos, nextLowerHead, sc)
            fl.afterPrep && !ctx.norm.endsWith("ing") ->
                if ((r.pos == "adj" && nextLowerHead) || r.pos in setOf("noun", "pron", "num")) 0
                else 2
            fl.afterSubj -> if (r.pos == "verb" || r.pos == "adv") 0 else 2
            fl.afterBe ->
                if (r.pos in setOf("adj", "adv", "prep")) 0
                else if (r.pos == "verb" || r.pos == "noun") 1 else 2
            else -> if (r.pos in setOf("noun", "adj", "adv") && sc >= 8) 0 else 1
        }
    }

    private fun nominalModLexPri(pos: String, nextLowerHead: Boolean, sc: Int): Int =
        when {
            (pos == "adj" && nextLowerHead && sc >= 4) || pos == "noun" || pos == "num" -> 0
            pos == "adj" -> 1
            else -> 3
        }

    private fun inflPosPriority(r: GrammarInflRow, ctx: EnWordCtx, fl: EnScoreFlags): Int {
        val lemLex = queryLexEn(foldEn(r.lemma))
        val nSc =
            lemLex.filter { it.pos == "noun" }.maxOfOrNull { extractSenseCount(it.extraJson) } ?: 0
        val vSc =
            lemLex.filter { it.pos == "verb" }.maxOfOrNull { extractSenseCount(it.extraJson) } ?: 0
        return when {
            fl.afterModalOrInf -> if (r.pos == "verb") 0 else 2
            fl.afterNominalMod || (fl.afterPrep && !ctx.norm.endsWith("ing")) ->
                if (r.pos == "noun" || r.pos == "adj") 0 else 2
            fl.afterHave || fl.afterBe -> if (r.pos == "verb" && "V.PTCP" in r.features) 0 else 1
            ctx.prevN in SUBJ_3SG_PRON && "PRS;3;SG" in r.features -> 0
            fl.afterSubj -> if (r.pos == "verb") 0 else 1
            "N;PL" in r.features &&
                ("PRS;3;SG" !in r.features || (r.pos == "noun" && nSc >= vSc)) -> 0
            else -> if (r.pos == "verb") 0 else 1
        }
    }

    private fun inflPtcpPriority(r: GrammarInflRow, afterAux: Boolean): Int =
        if ((afterAux && "V.PTCP;PST" in r.features) || (!afterAux && r.features == "V;PST")) 0
        else 1

    private fun inflLemmaSenseCount(r: GrammarInflRow): Int {
        val want = if (r.pos == "noun") "noun" else "verb"
        return queryLexEn(foldEn(r.lemma))
            .filter { it.pos == want }
            .maxOfOrNull { extractSenseCount(it.extraJson) } ?: 0
    }

    private fun shouldUseEnInfl(
        ctx: EnWordCtx,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
        fl: EnScoreFlags,
    ): Boolean {
        if (bestLex == null) return true
        if (foldEn(bestInfl.lemma) == ctx.norm || ctx.norm in HOMOGRAPH_BASE_GUARDS) return false
        val lexSc = extractSenseCount(bestLex.extraJson)
        val lexRk = bestLex.freqRank
        val lemRk = queryLexEn(foldEn(bestInfl.lemma)).minOfOrNull { it.freqRank } ?: 999_999
        if (lexRk < 3500 && lexSc >= 6 && lemRk > lexRk) return false
        if (bestLex.pos in setOf("prep", "conj", "det", "pron", "adv") && lexRk <= 3000)
            return false
        return !isLexicalizedIngOrEdEn(ctx, bestLex, lexSc, fl)
    }

    private fun isLexicalizedIngOrEdEn(
        ctx: EnWordCtx,
        bestLex: GrammarLexRow,
        lexSc: Int,
        fl: EnScoreFlags,
    ): Boolean {
        val nomIngCtx = fl.afterNominalMod || (fl.afterPrep && !looksNominalHead(ctx.nextRaw))
        if (
            nomIngCtx &&
                ctx.norm.endsWith("ing") &&
                (bestLex.pos == "noun" || bestLex.pos == "adj") &&
                lexSc >= 2
        ) {
            return true
        }
        if (fl.afterNominalMod && ctx.norm.endsWith("ed") && bestLex.pos == "adj" && lexSc >= 2) {
            return true
        }
        return fl.afterBe &&
            (ctx.norm.endsWith("ed") || ctx.norm.endsWith("ing")) &&
            bestLex.pos == "adj" &&
            lexSc >= 6 &&
            ctx.nextN != "by"
    }

    private fun buildFromEnInfl(ctx: EnWordCtx, infl: GrammarInflRow): UniversalEntry {
        val allLem = queryLexEn(foldEn(infl.lemma))
        val base = allLem.firstOrNull { it.pos == infl.pos } ?: allLem.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(infl.lemma)
        val unote = base?.usageNotes.orEmpty()
        val (fDict, fCards, fLbl) = humanEnFeats(infl.features)
        val cards = enrichCardsEn(cardsForIds(fCards), ctx.low, infl.lemma, infl.pos)
        val reading =
            if (base != null && infl.surf.equals(base.surf, ignoreCase = true)) base.reading else ""
        val mGloss = if (fLbl.isNotEmpty()) "$short ($fLbl)" else short
        return buildEntry(
            V2EntrySpec(
                surface = ctx.raw,
                lemma = infl.lemma,
                pos = infl.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                reading = reading,
                subpos = fLbl,
                morphemes = listOf(MorphemePiece(ctx.raw, mGloss, infl.pos)),
                features = fDict,
                paradigm = if (infl.pos == "verb") enParadigm(infl.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { base?.etymo.orEmpty() },
                    ),
            )
        )
    }

    private fun analyzeProductiveFallback(ctx: EnWordCtx, allowCompound: Boolean): UniversalEntry? {
        if (allowCompound && '-' in ctx.raw && !ctx.raw.startsWith("-")) {
            val parts = ctx.raw.split('-').filter(String::isNotEmpty)
            if (parts.size >= 2) {
                val headEntry =
                    if (parts.size <= 8) {
                        analyzeWord(
                            makeCtx(
                                parts.last(),
                                parts[parts.size - 2],
                                ctx.nextRaw,
                                "",
                                "",
                                false,
                            ),
                            false,
                        )
                    } else null
                val isMod =
                    looksNominalHead(ctx.nextRaw) &&
                        !(ctx.rawNfc[0].isUpperCase() && !ctx.isSentStart)
                val outPos =
                    if (isMod) "adj"
                    else headEntry?.pos ?: if (ctx.rawNfc[0].isUpperCase()) "propn" else "noun"
                val shownParts = parts.take(8)
                return buildEntry(
                    V2EntrySpec(
                        surface = ctx.raw,
                        lemma = if (outPos == "propn") ctx.raw else ctx.low,
                        pos = outPos,
                        shortGloss = ctx.rawNfc.replace('-', ' ').take(20),
                        senses = listOf("hyphenated compound (${shownParts.joinToString(" + ")})"),
                        cards = enrichCardsEn(emptyList(), ctx.low, ctx.low, outPos),
                        subpos = "compound",
                        morphemes =
                            shownParts.map { MorphemePiece(it, it.lowercase(Locale.ROOT), "part") },
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    if (isMod)
                                        "Pre-noun hyphenated units stay singular (a five-year-old child!)."
                                    else ""
                            ),
                    )
                )
            }
        }
        if (ctx.norm.length in 5..64 && ctx.norm.endsWith("ly")) {
            val cands =
                listOf(
                    ctx.norm.dropLast(2),
                    if (ctx.norm.endsWith("ily")) ctx.norm.dropLast(3) + "y" else "",
                    ctx.norm.dropLast(2) + "e",
                )
            for (adjSt in cands) {
                if (adjSt.length < 3) continue
                val b = queryLexEn(adjSt).firstOrNull { it.pos == "adj" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = ctx.raw,
                        lemma = ctx.low,
                        pos = "adv",
                        shortGloss = "${b.shortGloss} (-ly)".take(20),
                        senses = listOf("manner adverb from ${b.lemma} + -ly"),
                        cards = enrichCardsEn(emptyList(), ctx.low, ctx.low, "adv"),
                        subpos = "-ly",
                        morphemes =
                            listOf(
                                MorphemePiece(b.lemma, b.shortGloss, "adj"),
                                MorphemePiece("ly", "manner", "suffix"),
                            ),
                        meta = V2NotesConcepts(extraNote = "Adverb from ${b.lemma} + -ly."),
                    )
                )
            }
        }
        return trySuffixOrCapFallback(ctx)
    }

    private fun trySuffixOrCapFallback(ctx: EnWordCtx): UniversalEntry? {
        if (ctx.norm.length in 5..64) {
            for (rule in SUFFIX_FALLBACKS) {
                if (!ctx.norm.endsWith(rule.suffix) || ctx.norm.length - rule.suffix.length < 3)
                    continue
                val stem = ctx.norm.dropLast(rule.suffix.length)
                val cands = rule.restores.map { stem + it }.toMutableList()
                if (stem.length >= 4 && stem.last() == stem[stem.length - 2])
                    cands += stem.dropLast(1)
                for (cSt in cands) {
                    val b = queryLexEn(cSt).firstOrNull { it.pos in rule.posWant } ?: continue
                    val cl = enrichCardsEn(cardsForIds(rule.cardId), ctx.low, b.lemma, b.pos)
                    return buildEntry(
                        V2EntrySpec(
                            surface = ctx.raw,
                            lemma = b.lemma,
                            pos = b.pos,
                            shortGloss = b.shortGloss,
                            senses = splitSenses(b.senses, 3),
                            cards = cl,
                            subpos = rule.label,
                            morphemes =
                                listOf(
                                    MorphemePiece(b.lemma, b.shortGloss, b.pos),
                                    MorphemePiece(rule.suffix, rule.label, "suffix"),
                                ),
                            features = rule.features,
                            paradigm = if (b.pos == "verb") enParadigm(b.lemma) else emptyMap(),
                        )
                    )
                }
            }
        }
        if (ctx.raw.any { it in '0'..'9' }) {
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    ctx.raw,
                    "num",
                    ctx.rawNfc.take(18),
                    listOf("numeric expression (${ctx.raw})"),
                    cardsForIds("en:pos:propn_num"),
                    subpos = "numeric",
                )
            )
        }
        if (ctx.rawNfc.isNotEmpty() && ctx.rawNfc[0].isUpperCase()) {
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    ctx.raw,
                    "propn",
                    ctx.rawNfc.take(18),
                    listOf("proper name (${ctx.raw})"),
                    cardsForIds("en:pos:propn_num"),
                    subpos = "name",
                )
            )
        }
        return null
    }
}
