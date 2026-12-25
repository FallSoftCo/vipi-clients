package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.ItGrammarRules.APOCOPE_ADJ_DET
import co.fallsoft.vipi.immersion.ItGrammarRules.AVERE_FORMS
import co.fallsoft.vipi.immersion.ItGrammarRules.CONTR_IT
import co.fallsoft.vipi.immersion.ItGrammarRules.DECADE_APOS_RE
import co.fallsoft.vipi.immersion.ItGrammarRules.ELISION_PREFIX_IT_RE
import co.fallsoft.vipi.immersion.ItGrammarRules.ENCLITIC_FAST_TAILS
import co.fallsoft.vipi.immersion.ItGrammarRules.ESSERE_FORMS
import co.fallsoft.vipi.immersion.ItGrammarRules.IT_LETTER_RE
import co.fallsoft.vipi.immersion.ItGrammarRules.KEEP_WHOLE_APOS
import co.fallsoft.vipi.immersion.ItGrammarRules.KNOWN_PARTICIPLES_IT
import co.fallsoft.vipi.immersion.ItGrammarRules.NON_VERB_LOOKALIKES_IT
import co.fallsoft.vipi.immersion.ItGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.ItGrammarRules.RAW_CHUNK_RE
import co.fallsoft.vipi.immersion.ItGrammarRules.SENT_END_PUNCTS
import co.fallsoft.vipi.immersion.ItGrammarRules.VERB_LOOKALIKES_IT
import co.fallsoft.vipi.immersion.ItGrammarRules.foldIt
import co.fallsoft.vipi.immersion.ItGrammarRules.humanItFeats
import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Offline Italian (`it`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class ItGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("it", dbFile))

    internal data class ItWordCtx(
        val raw: String,
        val rawNfc: String,
        val low: String,
        val norm: String,
        val prevRaw: String,
        val nextRaw: String,
        val prevLow: String,
        val nextLow: String,
        val prevN: String,
        val nextN: String,
        val prevPos: String,
        val isSentStart: Boolean,
        val inSubjCtx: Boolean,
        val nextIsVerb: Boolean,
    )

    private val inflItCache =
        GrammarBoundedCache<String, List<GrammarInflRow>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)
    private val disambiguator = ItGrammarDisambiguator(this)
    private val syntax = ItGrammarSyntax(this)

    override fun close() {
        try {
            inflItCache.clear()
        } finally {
            super.close()
        }
    }

    internal fun itLex(norm: String): List<GrammarLexRow> = queryLexIt(norm)

    internal fun getInflIt(norm: String): List<GrammarInflRow> =
        inflItCache.getOrPut(norm) { queryInflIt(norm) }

    internal fun makeEntry(spec: V2EntrySpec): UniversalEntry = buildEntry(spec)

    internal fun cards(vararg ids: String): List<UniversalCard> = cardsForIds(*ids)

    internal fun cards(ids: Iterable<String>): List<UniversalCard> = cardsForIds(ids)

    internal fun regMarkerNote(low: String): String? = support.regMarkers[low]?.note

    internal fun usageNoteFor(norm: String): String = firstUsageNote(queryLexIt(norm))

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, RAW_CHUNK_RE) { v, startU16, endU16 ->
                when {
                    PUNCT_RE.matches(v) || v == "'" || v == "’" ->
                        listOf(V2RawPiece("punct", v, startU16, endU16))
                    isAsciiDigits(v) -> listOf(V2RawPiece("num_tok", v, startU16, endU16))
                    IT_LETTER_RE.containsMatchIn(v) -> splitItalianToken(v, startU16)
                    else -> listOf(V2RawPiece("other", v, startU16, endU16))
                }
            }

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        val wPieceIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val pieceToOrd = HashMap<Int, Int>(wPieceIdxs.size)
        wPieceIdxs.forEachIndexed { ord, pi -> pieceToOrd[pi] = ord }
        val wNorms = wPieceIdxs.map { foldIt(rawPieces[it].raw) }

        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "it:pos:propn_num")
                else -> {
                    val ord = pieceToOrd[pi] ?: 0
                    val prevW = if (ord > 0) rawPieces[wPieceIdxs[ord - 1]].raw else ""
                    val nextW =
                        if (ord + 1 < wPieceIdxs.size) rawPieces[wPieceIdxs[ord + 1]].raw else ""
                    val backStr = wNorms.subList(maxOf(0, ord - 4), ord).joinToString(" ")
                    val inSubj = support.subjTriggers.any { it in backStr }
                    tokens += resolveItWordToken(piece, prevW, nextW, inSubj, tokens, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawJoined = foldIt(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldIt(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions =
            syntax.detectConstructions(tokens, wordIdxs, rawJoined, tokJoined, support.subjTriggers)
        val regStatus = syntax.appendRegisterIt(tokens, wordIdxs, regFlags, constructions)
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun resolveItWordToken(
        piece: V2RawPiece,
        prevW: String,
        nextW: String,
        inSubj: Boolean,
        tokensSoFar: List<UniversalToken>,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val sentStart = isSentenceStart(tokensSoFar, SENT_END_PUNCTS)
        val prevPos = prevResolvedWordPos(tokensSoFar)
        val norm = foldIt(piece.raw)
        var rm = support.regMarkers[norm]
        if (
            rm != null &&
                norm == "dai" &&
                !(sentStart || nextW in setOf(",", "!", "?", ".") || looksLikeVerb(nextW))
        ) {
            rm = null
        }
        val detPrev = setOf("il", "un", "questo", "quel", "ogni", "che", "del")
        if (
            rm != null &&
                (norm == "tipo" || norm == "cavolo") &&
                prevW.lowercase(Locale.ROOT) in detPrev
        ) {
            rm = null
        }
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val ctx = makeItCtx(piece.raw, prevW, nextW, prevPos, sentStart, inSubj)
        var prim = analyzeWord(ctx, allowCompound = true)
        if (prim == null && rm != null) {
            prim =
                buildEntry(
                    V2EntrySpec(
                        surface = piece.raw,
                        lemma = rm.stdEquiv,
                        pos = "intj",
                        shortGloss = rm.stdEquiv.take(18),
                        senses = listOf(rm.note),
                        cards = cardsForIds("it:pos:adv"),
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

    private fun makeItCtx(
        raw: String,
        prevRaw: String,
        nextRaw: String,
        prevPos: String,
        isSentStart: Boolean,
        inSubjCtx: Boolean,
    ): ItWordCtx {
        val rawNfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val prevNfc = Normalizer.normalize(prevRaw, Normalizer.Form.NFC)
        val nextNfc = Normalizer.normalize(nextRaw, Normalizer.Form.NFC)
        return ItWordCtx(
            raw = raw,
            rawNfc = rawNfc,
            low = rawNfc.lowercase(Locale.ROOT).replace('’', '\''),
            norm = foldIt(rawNfc),
            prevRaw = prevRaw,
            nextRaw = nextRaw,
            prevLow = prevNfc.lowercase(Locale.ROOT).replace('’', '\''),
            nextLow = nextNfc.lowercase(Locale.ROOT).replace('’', '\''),
            prevN = foldIt(prevNfc),
            nextN = foldIt(nextNfc),
            prevPos = prevPos,
            isSentStart = isSentStart,
            inSubjCtx = inSubjCtx,
            nextIsVerb = looksLikeVerb(nextRaw),
        )
    }

    private fun splitItalianToken(chunk: String, startU16: Int): List<V2RawPiece> {
        if (chunk.length <= 8) {
            val low0 = chunk.lowercase(Locale.ROOT).replace('’', '\'')
            if (low0 in KEEP_WHOLE_APOS || DECADE_APOS_RE.matches(chunk)) {
                return listOf(V2RawPiece("word", chunk, startU16, startU16 + chunk.length))
            }
        }
        val leading = mutableListOf<V2RawPiece>()
        val trailingRev = mutableListOf<V2RawPiece>()
        var rem = chunk
        var curStart = startU16

        while (rem.length > 1 && (rem[0] == '\'' || rem[0] == '’')) {
            if (rem.length <= 4 && DECADE_APOS_RE.matches(rem)) {
                return leading + V2RawPiece("word", rem, curStart, curStart + rem.length)
            }
            leading += V2RawPiece("punct", rem.substring(0, 1), curStart, curStart + 1)
            curStart += 1
            rem = rem.substring(1)
        }

        var curEnd = curStart + rem.length
        while (rem.length > 1 && (rem.last() == '\'' || rem.last() == '’')) {
            if (rem.length <= 12) {
                val lowRem = rem.lowercase(Locale.ROOT).replace('’', '\'')
                if (lowRem in KEEP_WHOLE_APOS || lowRem in CONTR_IT || lowRem == "gliel'") break
            }
            trailingRev += V2RawPiece("punct", rem.substring(rem.length - 1), curEnd - 1, curEnd)
            curEnd -= 1
            rem = rem.substring(0, rem.length - 1)
        }
        return leading + splitItalianElisionChain(rem, curStart) + trailingRev.asReversed()
    }

    private fun splitItalianElisionChain(initialRem: String, initialStart: Int): List<V2RawPiece> {
        val middle = mutableListOf<V2RawPiece>()
        var rem = initialRem
        var curStart = initialStart
        while (rem.isNotEmpty()) {
            if (rem.length <= 8) {
                val lowRem = rem.lowercase(Locale.ROOT).replace('’', '\'')
                if (lowRem in KEEP_WHOLE_APOS || DECADE_APOS_RE.matches(rem)) {
                    middle += V2RawPiece("word", rem, curStart, curStart + rem.length)
                    break
                }
            }
            val probe = if (rem.length > 16) rem.substring(0, 16) else rem
            val mEl = ELISION_PREFIX_IT_RE.find(probe)
            if (mEl != null && mEl.range.first == 0 && rem.length > mEl.range.last + 1) {
                val splitAt = mEl.range.last + 1
                val pref = rem.substring(0, splitAt)
                middle += V2RawPiece("word", pref, curStart, curStart + pref.length)
                curStart += pref.length
                rem = rem.substring(splitAt)
                if (isAsciiDigits(rem)) {
                    middle += V2RawPiece("num_tok", rem, curStart, curStart + rem.length)
                    break
                }
                continue
            }
            middle += V2RawPiece("word", rem, curStart, curStart + rem.length)
            break
        }
        return middle
    }

    internal fun itParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 0)) {
                val ps = feats.split(';').toSet()
                when {
                    "1s_pres" !in out && ps.containsAll(listOf("V", "IND", "PRS", "1", "SG")) ->
                        out["1s_pres"] = surf
                    "3s_pres" !in out && ps.containsAll(listOf("V", "IND", "PRS", "3", "SG")) ->
                        out["3s_pres"] = surf
                    "1p_pres" !in out && ps.containsAll(listOf("V", "IND", "PRS", "1", "PL")) ->
                        out["1p_pres"] = surf
                    "1s_impf" !in out &&
                        ps.containsAll(listOf("V", "IND", "PST", "IPFV", "1", "SG")) ->
                        out["1s_impf"] = surf
                    "1s_fut" !in out && ps.containsAll(listOf("V", "IND", "FUT", "1", "SG")) ->
                        out["1s_fut"] = surf
                    "3s_sbjv" !in out && ps.containsAll(listOf("V", "SBJV", "PRS", "3", "SG")) ->
                        out["3s_sbjv"] = surf
                    "participle" !in out &&
                        "V.PTCP" in ps &&
                        "PST" in ps &&
                        "FEM" !in ps &&
                        "PL" !in ps -> out["participle"] = surf
                }
            }
            out
        }

    internal fun looksLikeVerb(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val nfc = Normalizer.normalize(wordRaw, Normalizer.Form.NFC)
        val low = nfc.lowercase(Locale.ROOT).replace('’', '\'')
        if (low in ESSERE_FORMS || low in AVERE_FORMS) return true
        val wn = foldIt(low.trimEnd('\''))
        if (wn in VERB_LOOKALIKES_IT) return true
        if (low in NON_VERB_LOOKALIKES_IT) return false
        val infl = getInflIt(wn)
        if (infl.any { it.pos == "verb" && "V.PTCP" !in it.features }) {
            val lex = queryLexIt(wn)
            if (lex.isEmpty() || lex[0].pos == "verb") return true
        }
        return false
    }

    internal fun isParticipleSurface(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val nfc = Normalizer.normalize(wordRaw, Normalizer.Form.NFC)
        val low = nfc.lowercase(Locale.ROOT)
        val wn = foldIt(nfc)
        if (low in KNOWN_PARTICIPLES_IT) return true
        if (getInflIt(wn).any { "V.PTCP" in it.features && "PST" in it.features }) return true
        return wn.length >= 4 &&
            wn.last() in "aie" &&
            getInflIt(wn.dropLast(1) + "o").any { "V.PTCP" in it.features && "PST" in it.features }
    }

    internal fun enrichCardsIt(
        initial: List<UniversalCard>,
        low: String,
        lem: String,
        pos: String,
    ): List<UniversalCard> {
        val cards = initial.toMutableList()
        val ln = foldIt(lem)
        if ((ln == "essere" || ln == "avere") && (pos == "aux" || pos == "verb")) {
            support.cards["it:aux:essere_avere"]?.let { c ->
                if (cards.none { it.cardId == c.cardId }) cards.add(0, c)
            }
        }
        if (cards.isNotEmpty()) return cards
        return cardsForIds(defaultItCardId(low, pos))
    }

    private fun defaultItCardId(low: String, pos: String): String {
        val dirClitics =
            setOf(
                "mi",
                "m'",
                "ti",
                "t'",
                "si",
                "s'",
                "vi",
                "v'",
                "lo",
                "la",
                "li",
                "le",
                "gli",
                "l'",
            )
        if (low in setOf("non", "mai", "niente", "nulla", "nessuno", "mica"))
            return "it:neg:non_mica"
        if (pos == "pron") {
            return when {
                low == "ci" || low == "c'" -> "it:clitic:ci"
                low == "ne" || low == "n'" -> "it:clitic:ne"
                low in dirClitics -> "it:clitic:direct_indirect"
                else -> "it:pron:tu_lei"
            }
        }
        return defaultNonPronItCardId(low, pos)
    }

    private fun defaultNonPronItCardId(low: String, pos: String): String =
        when (pos) {
            "det" ->
                if (low in setOf("un", "uno", "una", "un'", "l'")) "it:elision:art"
                else "it:det:core"
            "prep" -> "it:prep:core"
            "conj",
            "conj_sub" -> "it:conj:core"
            "adj" -> "it:pos:adj"
            "adv",
            "part",
            "intj" -> "it:pos:adv"
            "propn",
            "num" -> "it:pos:propn_num"
            "verb" ->
                if (listOf("are", "ere", "ire", "rre").any(low::endsWith)) "it:form:NFIN"
                else "it:tense:PRS"
            "aux" -> "it:tense:PRS"
            else -> "it:pos:noun"
        }

    private fun analyzeWord(ctx: ItWordCtx, allowCompound: Boolean): UniversalEntry? {
        disambiguator.resolveClosedOrClitic(ctx)?.let {
            return it
        }
        analyzeLexOrInflIt(ctx)?.let {
            return it
        }
        return analyzeProductiveIt(ctx, allowCompound)
    }

    private fun analyzeLexOrInflIt(ctx: ItWordCtx): UniversalEntry? {
        val isAllUpper =
            ctx.rawNfc.any(Char::isLetter) &&
                ctx.rawNfc.filter(Char::isLetter).all(Char::isUpperCase)
        if (
            !ctx.isSentStart &&
                ctx.rawNfc.length >= 2 &&
                ctx.rawNfc[0].isUpperCase() &&
                !isAllUpper &&
                ctx.low != "lei"
        ) {
            return buildCapitalizedEntryIt(ctx)
        }
        if (
            ctx.norm.length in 3..64 &&
                listOf("ar", "er", "ir").any(ctx.norm::endsWith) &&
                queryLexIt(ctx.norm).isEmpty()
        ) {
            queryLexIt(ctx.norm + "e")
                .firstOrNull { it.pos == "verb" }
                ?.let { b ->
                    val outPos =
                        if (b.lemma in setOf("potere", "dovere", "volere") && ctx.nextIsVerb) "aux"
                        else "verb"
                    return buildEntry(
                        V2EntrySpec(
                            ctx.raw,
                            b.lemma,
                            outPos,
                            b.shortGloss,
                            splitSenses(b.senses, 3),
                            cardsForIds("it:form:NFIN"),
                            subpos = "apoc. infinitive",
                            features = mapOf("form" to "inf", "apocope" to "yes"),
                            paradigm = itParadigm(b.lemma),
                            meta =
                                V2NotesConcepts(
                                    usageNotes = b.usageNotes,
                                    extraNote = "Apocopated infinitive of ${b.lemma}.",
                                    extraConcepts = listOf("it:elision_apocope"),
                                ),
                        )
                    )
                }
        }
        return resolveScoredItLexInfl(ctx)
    }

    private fun buildCapitalizedEntryIt(ctx: ItWordCtx): UniversalEntry {
        if (
            ctx.low == "stato" &&
                ctx.prevLow in
                    setOf("lo", "uno", "questo", "dello", "nello", "allo", "dallo", "sullo")
        ) {
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    "stato",
                    "noun",
                    "state / nation",
                    listOf("sovereign state / government"),
                    cardsForIds("it:pos:noun"),
                    features = mapOf("gen" to "m"),
                )
            )
        }
        val b =
            queryLexIt(ctx.norm).firstOrNull {
                it.pos == "propn" || (it.surf.isNotEmpty() && it.surf[0].isUpperCase())
            }
        return buildEntry(
            V2EntrySpec(
                ctx.raw,
                b?.lemma ?: ctx.raw,
                "propn",
                (b?.shortGloss ?: ctx.rawNfc).take(18),
                b?.let { splitSenses(it.senses, 2) } ?: listOf("proper name (${ctx.raw})"),
                cardsForIds("it:pos:propn_num"),
                reading = b?.reading.orEmpty(),
                subpos = "name",
            )
        )
    }

    private fun resolveScoredItLexInfl(ctx: ItWordCtx): UniversalEntry? {
        val afterNominalCtx = isAfterNominalCtxIt(ctx)
        val afterAux = isAfterAuxIt(ctx)
        val bestLex =
            queryLexIt(ctx.norm)
                .minWithOrNull(
                    compareBy<GrammarLexRow>(
                        { if (it.surf.lowercase(Locale.ROOT) == ctx.low) 0 else 1 },
                        { if (afterNominalCtx && (it.pos == "noun" || it.pos == "adj")) 0 else 1 },
                        { if (ctx.prevPos == "noun" && it.pos == "adj") 0 else 1 },
                        { it.freqRank },
                    )
                )
        var bestInfl =
            getInflIt(ctx.norm)
                .minWithOrNull(
                    compareBy<GrammarInflRow>(
                        { if (it.surf.lowercase(Locale.ROOT) == ctx.low) 0 else 1 },
                        { itInflPosPri(it, ctx.prevPos, afterNominalCtx, afterAux) },
                        { itInflMoodPri(it, ctx.inSubjCtx) },
                    )
                )
        if (shouldProbeAgreedParticipleIt(bestLex, bestInfl, afterNominalCtx, afterAux)) {
            tryAgreedParticipleIt(ctx.raw, ctx.norm)?.let { bestInfl = it }
        }
        if ((bestLex == null && bestInfl == null) || ENCLITIC_FAST_TAILS.any(ctx.norm::endsWith)) {
            syntax.trySplitEnclitics(ctx.raw, ctx.norm)?.let {
                return it
            }
        }
        return chooseBetweenItInflAndLex(ctx, bestLex, bestInfl, afterNominalCtx, afterAux)
    }

    private fun isAfterNominalCtxIt(ctx: ItWordCtx): Boolean =
        ctx.prevLow in CONTR_IT ||
            ctx.prevPos in setOf("det", "contraction", "num") ||
            (ctx.prevPos == "prep" && !listOf("are", "ere", "ire", "rre").any(ctx.low::endsWith)) ||
            (ctx.prevPos == "adj" && ctx.prevLow in APOCOPE_ADJ_DET)

    private fun isAfterAuxIt(ctx: ItWordCtx): Boolean =
        ctx.prevLow in ESSERE_FORMS ||
            ctx.prevLow in AVERE_FORMS ||
            ctx.prevN in setOf("venne", "vennero", "viene", "vengono", "gia", "mai", "appena")

    private fun shouldProbeAgreedParticipleIt(
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow?,
        afterNominalCtx: Boolean,
        afterAux: Boolean,
    ): Boolean {
        if (!afterAux && afterNominalCtx) return false
        val badInfl =
            bestInfl == null ||
                (afterAux && "V.PTCP" !in bestInfl.features) ||
                (bestInfl.pos == "verb" &&
                    !listOf("are", "ere", "ire", "rre").any(bestInfl.lemma::endsWith))
        return badInfl && (afterAux || bestLex == null || bestInfl?.pos == "verb")
    }

    private fun itInflPosPri(
        r: GrammarInflRow,
        prevPos: String,
        afterNominalCtx: Boolean,
        afterAux: Boolean,
    ): Int =
        when {
            afterNominalCtx && !afterAux -> if (r.pos == "noun" || r.pos == "adj") 0 else 2
            prevPos == "noun" && !afterAux && r.pos == "adj" -> 0
            afterAux -> if (r.pos == "verb" && "V.PTCP" in r.features) 0 else 1
            else -> if (r.pos == "verb") 0 else 1
        }

    private fun itInflMoodPri(r: GrammarInflRow, inSubjCtx: Boolean): Int =
        if (inSubjCtx && "SBJV" in r.features) 0
        else if (
            listOf("IND", "NFIN", "V.CVB", "V.PTCP").any { it in r.features } ||
                r.pos == "noun" ||
                r.pos == "adj"
        )
            0
        else 1

    private fun chooseBetweenItInflAndLex(
        ctx: ItWordCtx,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow?,
        afterNominalCtx: Boolean,
        afterAux: Boolean,
    ): UniversalEntry? {
        if (
            bestInfl != null &&
                shouldPreferItInfl(ctx, bestLex, bestInfl, afterNominalCtx, afterAux)
        ) {
            return buildFromItInfl(ctx, bestInfl)
        }
        if (bestLex == null) return null
        var fDict =
            if (bestLex.subpos in setOf("m", "f")) mapOf("gen" to bestLex.subpos) else emptyMap()
        var initCards = emptyList<UniversalCard>()
        var fLbl = bestLex.subpos
        if (
            bestLex.pos == "verb" &&
                bestInfl != null &&
                bestInfl.surf.lowercase(Locale.ROOT) == ctx.low
        ) {
            val (fd2, fc2, fl2) = humanItFeats(bestInfl.features)
            fDict = fd2
            fLbl = fl2
            initCards = cardsForIds(fc2)
        }
        val cards = enrichCardsIt(initCards, ctx.low, bestLex.lemma, bestLex.pos)
        return buildEntry(
            V2EntrySpec(
                surface = ctx.raw,
                lemma = bestLex.lemma,
                pos = bestLex.pos,
                shortGloss = bestLex.shortGloss,
                senses = splitSenses(bestLex.senses, 3),
                cards = cards,
                reading = bestLex.reading,
                subpos = fLbl,
                features = fDict,
                paradigm = if (bestLex.pos == "verb") itParadigm(bestLex.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = bestLex.usageNotes,
                        extraNote = bestLex.preferredNote,
                        registerTag = bestLex.register,
                    ),
            )
        )
    }

    private fun shouldPreferItInfl(
        ctx: ItWordCtx,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
        afterNominalCtx: Boolean,
        afterAux: Boolean,
    ): Boolean {
        val inflAccOk = bestInfl.surf.lowercase(Locale.ROOT) == ctx.low || ctx.norm == ctx.low
        if (!inflAccOk) return false
        if (bestLex == null) return true
        val exactLexMatch = bestLex.surf.lowercase(Locale.ROOT) == ctx.low
        if (
            isPreferredNominalLexIt(bestLex, exactLexMatch, ctx.prevPos, afterNominalCtx, afterAux)
        ) {
            return false
        }
        if (ctx.norm != ctx.low && !exactLexMatch) return true
        if (afterAux && "V.PTCP" in bestInfl.features) return true
        val closedPos = setOf("prep", "conj", "det", "pron", "adv", "intj", "num")
        val commonExactNoun =
            bestLex.pos == "noun" && exactLexMatch && bestLex.freqRank < 1500 && !afterAux
        return !bestInfl.surf.equals(bestInfl.lemma, ignoreCase = true) &&
            bestLex.pos !in closedPos &&
            !commonExactNoun
    }

    private fun isPreferredNominalLexIt(
        bestLex: GrammarLexRow,
        exactLexMatch: Boolean,
        prevPos: String,
        afterNominalCtx: Boolean,
        afterAux: Boolean,
    ): Boolean {
        if (!exactLexMatch || bestLex.pos !in setOf("noun", "adj", "num")) return false
        if (afterNominalCtx) return true
        if (prevPos == "adj" && bestLex.pos == "noun" && bestLex.freqRank < 6000) return true
        return bestLex.pos == "noun" &&
            bestLex.freqRank < 800 &&
            !afterAux &&
            prevPos !in setOf("pron", "adv")
    }

    private fun buildFromItInfl(ctx: ItWordCtx, infl: GrammarInflRow): UniversalEntry {
        val lem = if (infl.lemma == "metterci") "mettere" else infl.lemma
        val lemRows = queryLexIt(foldIt(lem))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: lem
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(lem)
        val unote = base?.usageNotes.orEmpty()
        val (fDict, fCards, rawLbl) = humanItFeats(infl.features)
        val fLbl =
            if ((infl.pos == "noun" || infl.pos == "adj") && rawLbl.isEmpty()) {
                if ("PL" in infl.features) "pl" else if ("FEM" in infl.features) "f" else ""
            } else rawLbl
        val cards = enrichCardsIt(cardsForIds(fCards), ctx.low, lem, infl.pos)
        val isModalAux =
            infl.pos == "verb" &&
                lem in setOf("potere", "dovere", "volere", "stare", "venire") &&
                (ctx.nextIsVerb || isParticipleSurface(ctx.nextRaw))
        val extraC =
            when {
                fDict["form"] == "ptcp" -> listOf("it:passato_prossimo_aux")
                fDict["mood"] == "subj" -> listOf("it:congiuntivo_triggers")
                else -> emptyList()
            }
        val reading =
            if (base != null && infl.surf.equals(base.surf, ignoreCase = true)) base.reading else ""
        val mGloss = if (fLbl.isNotEmpty()) "$short ($fLbl)" else short
        return buildEntry(
            V2EntrySpec(
                surface = ctx.raw,
                lemma = lem,
                pos = if (isModalAux) "aux" else infl.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                reading = reading,
                subpos = fLbl,
                morphemes = listOf(MorphemePiece(ctx.raw, mGloss, infl.pos)),
                features = fDict,
                paradigm = if (infl.pos == "verb") itParadigm(lem) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { base?.etymo.orEmpty() },
                        conceptPos = infl.pos,
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun tryAgreedParticipleIt(raw: String, norm: String): GrammarInflRow? {
        if (norm.length !in 4..64 || norm.last() !in "aie") return null
        val syn =
            when (norm.last()) {
                'a' -> "V.PTCP;PST;FEM;SG"
                'i' -> "V.PTCP;PST;MASC;PL"
                else -> "V.PTCP;PST;FEM;PL"
            }
        val hit =
            getInflIt(norm.dropLast(1) + "o").firstOrNull {
                it.pos == "verb" &&
                    "V.PTCP" in it.features &&
                    "PST" in it.features &&
                    listOf("are", "ere", "ire", "rre").any(it.lemma::endsWith)
            } ?: return null
        return GrammarInflRow(raw, hit.lemma, "verb", syn)
    }

    private fun analyzeProductiveIt(ctx: ItWordCtx, allowCompound: Boolean): UniversalEntry? {
        if (allowCompound && '-' in ctx.raw && !ctx.raw.startsWith("-")) {
            val parts = ctx.raw.split('-').filter(String::isNotEmpty)
            if (parts.size >= 2) {
                val hp =
                    if (parts.size <= 8) {
                        analyzeWord(
                            makeItCtx(
                                parts.last(),
                                parts[parts.size - 2],
                                ctx.nextRaw,
                                "",
                                false,
                                false,
                            ),
                            false,
                        )
                    } else null
                val outPos = hp?.pos ?: if (ctx.rawNfc[0].isUpperCase()) "propn" else "adj"
                return buildEntry(
                    V2EntrySpec(
                        ctx.raw,
                        if (outPos == "propn") ctx.raw else ctx.low,
                        outPos,
                        ctx.rawNfc.replace('-', ' ').take(18),
                        listOf("compound (${parts.take(8).joinToString(" + ")})"),
                        enrichCardsIt(emptyList(), ctx.low, ctx.low, outPos),
                        subpos = "compound",
                    )
                )
            }
        }
        if (ctx.norm.length in 7..64 && ctx.norm.endsWith("mente") && ctx.rawNfc.length > 5) {
            val stM = ctx.norm.dropLast(5)
            val cands = listOf(if (stM.endsWith("a")) stM.dropLast(1) + "o" else "", stM + "e", stM)
            for (adjC in cands) {
                if (adjC.length < 3) continue
                val b = queryLexIt(adjC).firstOrNull { it.pos == "adj" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        ctx.raw,
                        ctx.low,
                        "adv",
                        "${b.shortGloss} (-ly)".take(18),
                        listOf("adverb from ${b.lemma} + -mente"),
                        enrichCardsIt(emptyList(), ctx.low, ctx.low, "adv"),
                        subpos = "-mente",
                        morphemes =
                            listOf(
                                MorphemePiece(ctx.rawNfc.dropLast(5), b.shortGloss, "adj"),
                                MorphemePiece("mente", "-ly", "suffix"),
                            ),
                    )
                )
            }
        }
        if (
            ctx.norm.length in 7..64 &&
                listOf("issimo", "issima", "issimi", "issime").any(ctx.norm::endsWith)
        ) {
            val stS = ctx.norm.dropLast(6)
            for (addV in listOf("o", "e", "a")) {
                val b =
                    queryLexIt(stS + addV).firstOrNull { it.pos == "adj" || it.pos == "adv" }
                        ?: continue
                return buildEntry(
                    V2EntrySpec(
                        ctx.raw,
                        b.lemma,
                        b.pos,
                        "very ${b.shortGloss}".take(18),
                        listOf("absolute superlative of ${b.lemma}"),
                        enrichCardsIt(emptyList(), ctx.low, b.lemma, b.pos),
                        subpos = "superlative",
                        features = mapOf("deg" to "abs_sup"),
                    )
                )
            }
        }
        return analyzeAgreementOrLoanIt(ctx)
    }

    private fun analyzeAgreementOrLoanIt(ctx: ItWordCtx): UniversalEntry? {
        if (ctx.norm.length in 4..64 && ctx.norm.last() in "ieao") {
            for ((stC, fdC, slblC) in buildItAgreementCandidates(ctx.norm)) {
                val b =
                    queryLexIt(stC).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        ctx.raw,
                        b.lemma,
                        b.pos,
                        b.shortGloss,
                        splitSenses(b.senses, 3),
                        enrichCardsIt(emptyList(), ctx.low, b.lemma, b.pos),
                        subpos = slblC,
                        features = fdC,
                        meta =
                            V2NotesConcepts(
                                extraNote = "Inflected form ($slblC) of ${b.lemma}.",
                                extraConcepts =
                                    listOf(
                                        if (fdC["num"] == "pl") "core:plural" else "core:gender"
                                    ),
                            ),
                    )
                )
            }
            if (ctx.norm.last() in "aie") {
                tryAgreedParticipleIt(ctx.raw, ctx.norm)?.let { ag ->
                    val (fD, fC, fL) = humanItFeats(ag.features)
                    return buildEntry(
                        V2EntrySpec(
                            ctx.raw,
                            ag.lemma,
                            "verb",
                            ag.lemma,
                            listOf("participle of ${ag.lemma}"),
                            enrichCardsIt(cardsForIds(fC), ctx.low, ag.lemma, "verb"),
                            subpos = fL,
                            features = fD,
                        )
                    )
                }
            }
        }
        if (ctx.rawNfc.isNotEmpty() && ctx.rawNfc[0].isUpperCase()) {
            return buildEntry(
                V2EntrySpec(
                    ctx.raw,
                    ctx.raw,
                    "propn",
                    ctx.rawNfc.take(18),
                    listOf("proper name (${ctx.raw})"),
                    cardsForIds("it:pos:propn_num"),
                    subpos = "name",
                )
            )
        }
        val loans =
            setOf(
                "ex",
                "habitat",
                "show",
                "leader",
                "team",
                "club",
                "web",
                "media",
                "record",
                "partner",
                "test",
            )
        if (ctx.low !in loans) return null
        val lp = if (ctx.low == "ex") "adj" else "noun"
        return buildEntry(
            V2EntrySpec(
                ctx.raw,
                ctx.low,
                lp,
                ctx.low,
                listOf("invariant loanword (${ctx.low})"),
                cardsForIds(if (lp == "adj") "it:pos:adj" else "it:pos:noun"),
                subpos = "invariant",
            )
        )
    }

    private fun buildItAgreementCandidates(
        norm: String
    ): List<Triple<String, Map<String, String>, String>> {
        val out = mutableListOf<Triple<String, Map<String, String>, String>>()
        when {
            norm.endsWith("chi") ->
                out += Triple(norm.dropLast(3) + "co", mapOf("num" to "pl", "gen" to "m"), "m.pl")
            norm.endsWith("che") ->
                out += Triple(norm.dropLast(3) + "ca", mapOf("num" to "pl", "gen" to "f"), "f.pl")
            norm.endsWith("ghi") ->
                out += Triple(norm.dropLast(3) + "go", mapOf("num" to "pl", "gen" to "m"), "m.pl")
            norm.endsWith("ghe") ->
                out += Triple(norm.dropLast(3) + "ga", mapOf("num" to "pl", "gen" to "f"), "f.pl")
        }
        val base = norm.dropLast(1)
        when (norm.last()) {
            'i' -> {
                out += Triple(base + "o", mapOf("num" to "pl", "gen" to "m"), "m.pl")
                out += Triple(base + "e", mapOf("num" to "pl"), "pl")
                out += Triple(base + "io", mapOf("num" to "pl", "gen" to "m"), "m.pl")
                out += Triple(base + "a", mapOf("num" to "pl", "gen" to "m"), "m.pl")
            }
            'e' -> {
                out += Triple(base + "a", mapOf("num" to "pl", "gen" to "f"), "f.pl")
                out += Triple(base + "o", mapOf("num" to "pl", "gen" to "f"), "f.pl")
            }
            'a' -> out += Triple(base + "o", mapOf("num" to "sg", "gen" to "f"), "f.sg")
        }
        return out
    }
}
