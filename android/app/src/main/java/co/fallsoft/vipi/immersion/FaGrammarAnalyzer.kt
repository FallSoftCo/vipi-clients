package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.FaGrammarRules.CLOSED_FA
import co.fallsoft.vipi.immersion.FaGrammarRules.FA_ATTRIBUTION
import co.fallsoft.vipi.immersion.FaGrammarRules.FA_CHAR_RE
import co.fallsoft.vipi.immersion.FaGrammarRules.FA_CORE_VERBS
import co.fallsoft.vipi.immersion.FaGrammarRules.LIGHT_VERBS_FA
import co.fallsoft.vipi.immersion.FaGrammarRules.NUM_RE_FA
import co.fallsoft.vipi.immersion.FaGrammarRules.PUNCT_RE_FA
import co.fallsoft.vipi.immersion.FaGrammarRules.SPOKEN_PREP_CLITICS_FA
import co.fallsoft.vipi.immersion.FaGrammarRules.TEHRANI_LEX_MAP
import co.fallsoft.vipi.immersion.FaGrammarRules.TOKEN_RE_FA
import co.fallsoft.vipi.immersion.FaGrammarRules.ZWNJ
import co.fallsoft.vipi.immersion.FaGrammarRules.foldFa
import co.fallsoft.vipi.immersion.FaGrammarRules.hasExplicitEzafe
import co.fallsoft.vipi.immersion.FaGrammarRules.humanFaFeats
import co.fallsoft.vipi.immersion.FaGrammarRules.normFa
import co.fallsoft.vipi.immersion.FaGrammarRules.translatePersoArabicDigits
import java.io.File
import java.util.Locale

/**
 * Offline Persian / Farsi (`fa`, RTL) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class FaGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = true, attribution = FA_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("fa", dbFile))

    internal data class FaVerbGloss(
        val short: String,
        val senses: List<String>,
        val rom: String,
        val unote: String,
    )

    internal val presStems: Map<String, Pair<String, Boolean>>
    internal val pastStems: Map<String, Pair<String, Boolean>>
    private val syntax = FaGrammarSyntax(this)

    init {
        val pres = HashMap<String, Pair<String, Boolean>>()
        val past = HashMap<String, Pair<String, Boolean>>()
        for ((inf, spec) in FA_CORE_VERBS) {
            if (' ' in inf) continue
            val isColInf = inf == "اومدن"
            past[foldFa(spec.pastStem)] = (if (isColInf) "آمدن" else inf) to isColInf
            for (s in spec.litPresStems) pres[foldFa(s)] = inf to false
            for (s in spec.colPresStems) {
                val fn = foldFa(s)
                if (fn !in pres) pres[fn] = inf to true
            }
        }
        val (dbPres, dbPast) = loadFaStemRules(::foldFa)
        for ((sn, lem) in dbPres) if (sn !in pres) pres[sn] = lem to false
        for ((sn, lem) in dbPast) if (sn !in past) past[sn] = lem to false
        presStems = pres
        pastStems = past
    }

    internal fun faLex(norm: String): List<GrammarLexRow> =
        queryLexRtlOrIndic(norm, includeDet = false)

    internal fun makeEntry(spec: V2EntrySpec): UniversalEntry = buildEntry(spec)

    internal fun cards(vararg ids: String): List<UniversalCard> = cardsForIds(*ids)

    internal fun cards(ids: Iterable<String>): List<UniversalCard> = cardsForIds(ids)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_FA) { v, startU16, endU16 ->
                val kind =
                    when {
                        PUNCT_RE_FA.matches(v) -> "punct"
                        NUM_RE_FA.matches(v) -> "num_tok"
                        FA_CHAR_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, startU16, endU16))
            }

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        val wPieceIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val pieceToOrd = HashMap<Int, Int>(wPieceIdxs.size)
        wPieceIdxs.forEachIndexed { ord, pi -> pieceToOrd[pi] = ord }

        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> {
                    val ascii = translatePersoArabicDigits(piece.raw)
                    tokens +=
                        buildNumberToken(piece, ascii, "fa:pos:propn_num", includeReading = true)
                }
                else -> {
                    val ord = pieceToOrd[pi] ?: 0
                    val nextW =
                        if (ord + 1 < wPieceIdxs.size) rawPieces[wPieceIdxs[ord + 1]].raw else ""
                    tokens += resolveFaWordToken(piece, nextW, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldFa(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, foldFa(text), rawSubstringMatch = true)
        val constructions = syntax.detectConstructions(tokens, wordIdxs)
        val hasCol = wordIdxs.any { tokens[it].primary?.features?.get("register") == "colloquial" }
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val regStatus =
            when {
                regFlags.isNotEmpty() || hasCol -> "chat_slang_detected"
                "شما" in lemsSeen -> "polite_shoma"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun resolveFaWordToken(
        piece: V2RawPiece,
        nextW: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldFa(piece.raw)
        var rm = support.regMarkers[norm]
        if (rm != null && norm == "رو" && hasExplicitEzafe(piece.raw)) rm = null
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(piece.raw, nextW)
        if (prim == null && rm != null) {
            prim =
                buildEntry(
                    V2EntrySpec(
                        piece.raw,
                        rm.stdEquiv.substringBefore(" / "),
                        "intj",
                        rm.stdEquiv.take(18),
                        listOf(rm.note),
                        cardsForIds("fa:reg:tehrani"),
                        subpos = rm.variety.lowercase(Locale.ROOT),
                        morphemes = listOf(MorphemePiece(piece.raw, rm.stdEquiv.take(18), "slang")),
                        features = mapOf("register" to rm.variety.lowercase(Locale.ROOT)),
                        meta =
                            V2NotesConcepts(
                                extraNote = rm.note,
                                extraConcepts = listOf("core:register", "fa:tehrani_spoken_shifts"),
                            ),
                    )
                )
        }
        val cNotes = mutableListOf<String>()
        if (rm != null) cNotes += rm.note
        if ('ي' in piece.raw || 'ك' in piece.raw) {
            cNotes += "Arabic ي/ك normalized to standard Persian ی/ک."
        }
        if (ZWNJ in piece.raw) {
            cNotes += "Contains Persian ZWNJ (نیم‌فاصله) keeping affix boundaries crisp."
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

    internal fun faParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            out["infinitive"] = lemma
            val core = FA_CORE_VERBS[lemma]
            if (core != null) {
                out["past_3s"] = core.pastStem
                out["pres_1s"] = "می‌${core.litPresStems[0]}م"
                out["subj_1s"] =
                    if (lemma == "بودن" || lemma == "داشتن") core.litPresStems[0]
                    else "ب${core.litPresStems[0]}م"
            } else {
                for ((sf, ft) in queryVerbInflections(lemma, limit = 30)) {
                    val ps = ft.split(';').toSet()
                    when {
                        "pres_1s" !in out &&
                            ps.containsAll(listOf("V", "1", "SG", "PRS")) &&
                            "SBJV" !in ps &&
                            "COL" !in ps -> out["pres_1s"] = sf
                        "past_3s" !in out &&
                            ps.containsAll(listOf("V", "3", "SG", "PST")) &&
                            "IPFV" !in ps -> out["past_3s"] = sf
                        "subj_1s" !in out &&
                            ps.containsAll(listOf("V", "1", "SG", "SBJV", "PRS")) &&
                            "COL" !in ps -> out["subj_1s"] = sf
                    }
                }
            }
            out
        }

    internal fun enrichCardsFa(
        initial: List<UniversalCard>,
        norm: String,
        lem: String,
        pos: String,
        ezafe: Boolean = false,
    ): List<UniversalCard> {
        val cards = initial.toMutableList()
        val seen = cards.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (seen.add(cid)) {
                if (front) cards.add(0, card) else cards += card
            }
        }
        if (ezafe) push("fa:syntax:ezafe", front = true)
        if (pos == "verb") LIGHT_VERBS_FA[lem]?.let { push(it) }
        if (cards.isNotEmpty()) return cards
        push(defaultFaCardId(norm, pos))
        return cards
    }

    private fun defaultFaCardId(norm: String, pos: String): String =
        when {
            norm == "را" || norm == "رو" -> "fa:postp:ra"
            pos == "pron" || pos == "det" -> "fa:pron:core"
            pos == "prep" -> "fa:prep:core"
            pos == "conj" || pos == "conj_sub" -> "fa:conj:core"
            pos == "adj" -> "fa:pos:adj"
            pos in setOf("adv", "intj", "part") -> "fa:pos:adv"
            pos == "propn" || pos == "num" -> "fa:pos:propn_num"
            pos == "verb" || pos == "aux" ->
                if (norm.endsWith("ن")) "fa:form:NFIN" else "fa:tense:PRS"
            else -> "fa:pos:noun"
        }

    internal fun verbGlossAndNote(inf: String): FaVerbGloss {
        val all = faLex(foldFa(inf))
        val base = all.firstOrNull { it.pos == "verb" } ?: all.firstOrNull()
        val short = FA_CORE_VERBS[inf]?.gloss ?: base?.shortGloss ?: inf
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(short)
        return FaVerbGloss(short, senses, base?.reading.orEmpty(), base?.usageNotes.orEmpty())
    }

    private fun analyzeWord(raw: String, nextRaw: String): UniversalEntry? {
        val ezafe = hasExplicitEzafe(raw)
        val norm = foldFa(raw)
        if (norm.isEmpty()) return null
        val nextN = foldFa(nextRaw)

        analyzeSpokenRoOrCliticFa(raw, norm, nextN, ezafe)?.let {
            return it
        }
        analyzeClosedOrTehraniFa(raw, norm, nextN, ezafe)?.let {
            return it
        }
        if (norm.length <= 64 && (norm.startsWith("می") || norm.startsWith("نمی"))) {
            syntax.peelPersianVerb(raw, norm)?.let {
                return it
            }
        }
        analyzeBeZwnjAdverbFa(raw, norm)?.let {
            return it
        }
        lookupInflOrLexFa(raw, norm, ezafe)?.let {
            return it
        }
        if (norm.length > 64) return null
        return syntax.peelNominalFa(raw, norm, ezafe) ?: syntax.peelPersianVerb(raw, norm)
    }

    private fun analyzeBeZwnjAdverbFa(raw: String, norm: String): UniversalEntry? {
        if (ZWNJ !in raw || !raw.startsWith("به$ZWNJ") || norm.length !in 4..64) return null
        val remBe = norm.substring(2)
        val b =
            faLex(remBe).firstOrNull()
                ?: (if (remBe.endsWith("ی")) faLex(remBe.dropLast(1)).firstOrNull() else null)
                ?: return null
        return buildEntry(
            V2EntrySpec(
                raw,
                normFa(raw),
                "adv",
                "in/with ${b.shortGloss}".take(18),
                listOf("به + ${b.lemma} (${b.shortGloss})"),
                cardsForIds("fa:pos:adv"),
                reading = if (b.reading.isNotEmpty()) "be-${b.reading}" else "",
                subpos = "به+ZWNJ",
                morphemes =
                    listOf(
                        MorphemePiece("به", "in/to", "prep"),
                        MorphemePiece(remBe, b.shortGloss, b.pos),
                    ),
                meta = V2NotesConcepts(extraNote = "ZWNJ adverbial phrase with به."),
            )
        )
    }

    private fun lookupInflOrLexFa(raw: String, norm: String, ezafe: Boolean): UniversalEntry? {
        val inflAll = queryInfl(norm, limit = 16)
        val bestLex = faLex(norm).firstOrNull()
        val preferInfl =
            inflAll.isNotEmpty() &&
                (bestLex == null ||
                    bestLex.pos == "verb" ||
                    norm.startsWith("می") ||
                    norm.startsWith("نمی"))
        if (preferInfl) {
            val infl = inflAll[0]
            val vg = verbGlossAndNote(infl.lemma)
            val (fDict, fCards, fLbl) = humanFaFeats(infl.features)
            val cards = enrichCardsFa(cardsForIds(fCards), norm, infl.lemma, infl.pos, ezafe)
            val mGl = if (fLbl.isNotEmpty()) "${vg.short} ($fLbl)" else vg.short
            return buildEntry(
                V2EntrySpec(
                    raw,
                    infl.lemma,
                    infl.pos,
                    vg.short,
                    vg.senses,
                    cards,
                    reading = if (foldFa(infl.lemma) == norm) vg.rom else "",
                    subpos = fLbl,
                    morphemes = listOf(MorphemePiece(normFa(raw), mGl, infl.pos)),
                    features = fDict,
                    paradigm = faParadigm(infl.lemma),
                    meta =
                        V2NotesConcepts(
                            usageNotes = vg.unote,
                            extraNote = vg.unote,
                            extraConcepts = listOf("fa:mi_be_verb_prefixes"),
                        ),
                )
            )
        }
        if (bestLex == null) return null
        val initC =
            if (bestLex.pos == "verb" && bestLex.lemma.endsWith("ن")) cardsForIds("fa:form:NFIN")
            else emptyList()
        val cards = enrichCardsFa(initC, norm, bestLex.lemma, bestLex.pos, ezafe)
        val morphs =
            listOf(MorphemePiece(normFa(raw), bestLex.shortGloss, bestLex.pos)) +
                if (ezafe) listOf(MorphemePiece("ـِ", "ezafe (-e/-ye)", "linker")) else emptyList()
        return buildEntry(
            V2EntrySpec(
                raw,
                bestLex.lemma,
                bestLex.pos,
                bestLex.shortGloss,
                splitSenses(bestLex.senses, 3),
                cards,
                reading = bestLex.reading + if (ezafe && bestLex.reading.isNotEmpty()) "-e" else "",
                subpos = if (ezafe) "+ezafe" else bestLex.subpos,
                morphemes = morphs,
                features = if (ezafe) mapOf("ezafe" to "yes") else emptyMap(),
                paradigm = if (bestLex.pos == "verb") faParadigm(bestLex.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = bestLex.usageNotes,
                        extraNote = bestLex.preferredNote,
                        extraConcepts = if (ezafe) listOf("fa:ezafe_linker") else emptyList(),
                    ),
            )
        )
    }

    private fun analyzeSpokenRoOrCliticFa(
        raw: String,
        norm: String,
        nextN: String,
        ezafe: Boolean,
    ): UniversalEntry? {
        val roNextVerbs =
            setOf("میخوام", "میدونم", "دیدم", "گرفتم", "خریدم", "خوردم", "بده", "بگیر", "ببین")
        val isSpokenRo =
            norm == "رو" &&
                !ezafe &&
                (nextN.isEmpty() ||
                    nextN in roNextVerbs ||
                    listOf("می", "نمی", "ب", "ن").any(nextN::startsWith))
        if (isSpokenRo) {
            val unote = firstUsageNote(faLex("را"))
            return buildEntry(
                V2EntrySpec(
                    raw,
                    "را",
                    "part",
                    "DO (spoken را)",
                    listOf("spoken Tehrani form of را (specific direct-object postposition)"),
                    cardsForIds("fa:postp:ra", "fa:reg:tehrani"),
                    reading = "ro",
                    subpos = "spoken را",
                    morphemes = listOf(MorphemePiece(raw, "DO (را)", "postp")),
                    features = mapOf("register" to "colloquial", "obj_ra" to "yes"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts =
                                listOf("fa:ra_object_marker", "fa:tehrani_spoken_shifts"),
                        ),
                )
            )
        }
        val sp = SPOKEN_PREP_CLITICS_FA[norm] ?: return null
        val isMano = norm == "منو"
        val cids =
            if (isMano) listOf("fa:postp:ra", "fa:reg:tehrani")
            else listOf("fa:clitic:pron", "fa:reg:tehrani")
        val shortGl =
            if (isMano) "me (DO)"
            else "${sp.prepGloss} ${sp.sufGloss.substringAfterLast('(').trimEnd(')')}"
        val pos = if (isMano) "pron" else "prep"
        return buildEntry(
            V2EntrySpec(
                raw,
                sp.prepLem,
                pos,
                shortGl,
                listOf(
                    if (isMano) "spoken Tehrani من + را (‘me’)"
                    else "spoken contraction of ${sp.prepLem} + ${sp.sufGloss}"
                ),
                cardsForIds(cids),
                reading = sp.reading,
                subpos = sp.sufGloss,
                morphemes =
                    listOf(
                        MorphemePiece(sp.prepLem, sp.prepGloss, pos),
                        MorphemePiece(if (isMano) "و" else norm.takeLast(1), sp.sufGloss, "clitic"),
                    ),
                features = mapOf("per" to sp.per, "num" to sp.num, "register" to "colloquial"),
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Spoken Tehrani contraction of ${sp.prepLem} + ${if (isMano) "را" else sp.sufGloss}.",
                        conceptPos = "prep",
                        extraConcepts = listOf("fa:enclitic_pronouns", "fa:tehrani_spoken_shifts"),
                    ),
            )
        )
    }

    private fun analyzeClosedOrTehraniFa(
        raw: String,
        norm: String,
        nextN: String,
        ezafe: Boolean,
    ): UniversalEntry? {
        CLOSED_FA[norm]?.let { sp ->
            var pos = sp.pos
            if (
                (norm == "این" || norm == "آن") &&
                    (nextN.isEmpty() ||
                        nextN in setOf("را", "رو", "است", "بود", "نیست", "که", "هم"))
            ) {
                pos = "pron"
            }
            val cl = enrichCardsFa(cardsForIds(sp.cardId), norm, sp.lemma, pos, ezafe)
            val unote =
                firstUsageNote(faLex(foldFa(sp.lemma))).ifEmpty { firstUsageNote(faLex(norm)) }
            val par =
                if ((pos == "verb" || pos == "aux") && sp.lemma.endsWith("ن")) faParadigm(sp.lemma)
                else emptyMap()
            return buildEntry(
                V2EntrySpec(
                    raw,
                    sp.lemma,
                    pos,
                    sp.gloss,
                    listOf("${sp.gloss} (${sp.lemma})"),
                    cl,
                    reading = sp.reading,
                    subpos = sp.subpos,
                    morphemes = listOf(MorphemePiece(normFa(raw), sp.gloss, pos)),
                    features = if (ezafe) mapOf("ezafe" to "yes") else emptyMap(),
                    paradigm = par,
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts =
                                if (norm == "را") listOf("fa:ra_object_marker") else emptyList(),
                        ),
                )
            )
        }
        val (stdLem, noteT) = TEHRANI_LEX_MAP[norm] ?: return null
        val b = faLex(foldFa(stdLem)).firstOrNull()
        val cl = enrichCardsFa(cardsForIds("fa:reg:tehrani"), norm, stdLem, "noun", ezafe)
        val rom = if (norm == "خونه") "khune" else if (norm == "نون") "nun" else ""
        val feats =
            if (ezafe) mapOf("register" to "colloquial", "ezafe" to "yes")
            else mapOf("register" to "colloquial")
        return buildEntry(
            V2EntrySpec(
                raw,
                stdLem,
                "noun",
                b?.shortGloss ?: noteT.substringBefore(" ("),
                listOf(noteT),
                cl,
                reading = rom,
                subpos = "spoken Tehrani",
                morphemes = listOf(MorphemePiece(normFa(raw), b?.shortGloss ?: stdLem, "noun")),
                features = feats,
                meta =
                    V2NotesConcepts(
                        extraNote = "Spoken Tehrani ân → un shift of $stdLem.",
                        extraConcepts = listOf("fa:tehrani_spoken_shifts"),
                    ),
            )
        )
    }
}
