package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.HeGrammarRules.BINYAN_CARDS
import co.fallsoft.vipi.immersion.HeGrammarRules.CLOSED_HE
import co.fallsoft.vipi.immersion.HeGrammarRules.DEF_PREP_NIQQUD_RE
import co.fallsoft.vipi.immersion.HeGrammarRules.HE_ATTRIBUTION
import co.fallsoft.vipi.immersion.HeGrammarRules.HE_CHAR_RE
import co.fallsoft.vipi.immersion.HeGrammarRules.INFLECTED_PREPS_HE
import co.fallsoft.vipi.immersion.HeGrammarRules.NIQQUD_RE
import co.fallsoft.vipi.immersion.HeGrammarRules.NUM_RE_HE
import co.fallsoft.vipi.immersion.HeGrammarRules.PREFIX_CHAINS_HE
import co.fallsoft.vipi.immersion.HeGrammarRules.PREF_ATOM
import co.fallsoft.vipi.immersion.HeGrammarRules.PUNCT_RE_HE
import co.fallsoft.vipi.immersion.HeGrammarRules.TOKEN_RE_HE
import co.fallsoft.vipi.immersion.HeGrammarRules.fixFinalHe
import co.fallsoft.vipi.immersion.HeGrammarRules.foldHe
import co.fallsoft.vipi.immersion.HeGrammarRules.humanHeFeats
import co.fallsoft.vipi.immersion.HeGrammarRules.stripNiqqud
import java.io.File
import java.util.Locale

/**
 * Offline Modern Hebrew (`he`, RTL Abjad) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class HeGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = true, attribution = HE_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("he", dbFile))

    internal fun heLex(norm: String): List<GrammarLexRow> =
        queryLexRtlOrIndic(norm, includeDet = false)

    internal fun makeEntry(spec: V2EntrySpec): UniversalEntry = buildEntry(spec)

    internal fun cards(vararg ids: String): List<UniversalCard> = cardsForIds(*ids)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_HE) { v, startU16, endU16 ->
                val kind =
                    when {
                        PUNCT_RE_HE.matches(v) -> "punct"
                        NUM_RE_HE.matches(v) -> "num_tok"
                        HE_CHAR_RE.containsMatchIn(v) -> "word"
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "he:pos:propn_num")
                else -> {
                    val ord = pieceToOrd[pi] ?: 0
                    val prevW = if (ord > 0) rawPieces[wPieceIdxs[ord - 1]].raw else ""
                    val nextW =
                        if (ord + 1 < wPieceIdxs.size) rawPieces[wPieceIdxs[ord + 1]].raw else ""
                    tokens += resolveHeWordToken(piece, prevW, nextW, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldHe(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined)
        val constructions = HeGrammarSyntax.detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun resolveHeWordToken(
        piece: V2RawPiece,
        prevW: String,
        nextW: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldHe(piece.raw)
        val rm = support.regMarkers[norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(piece.raw, prevW, nextW)
        if (prim == null && rm != null) {
            prim =
                buildEntry(
                    V2EntrySpec(
                        surface = piece.raw,
                        lemma = rm.localForm,
                        pos = "intj",
                        shortGloss = rm.stdEquiv.take(18),
                        senses = listOf(rm.note),
                        cards = cardsForIds("he:pos:adv"),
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
        if (NIQQUD_RE.containsMatchIn(piece.raw)) {
            cNotes +=
                "Niqqud vowel marks stripped for normalized lookup while informing prefix vocalization."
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

    private fun heParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 40)) {
                val ps = feats.split(';').toSet()
                when {
                    "1s_past" !in out && ps.containsAll(listOf("V", "1", "SG", "PST")) ->
                        out["1s_past"] = surf
                    "m_sg_pres" !in out &&
                        ("PRS" in ps || "V.PTCP" in ps) &&
                        "MASC" in ps &&
                        "SG" in ps -> out["m_sg_pres"] = surf
                    "3ms_fut" !in out && ps.containsAll(listOf("V", "3", "SG", "FUT", "MASC")) ->
                        out["3ms_fut"] = surf
                    "infinitive" !in out && ("NFIN" in ps || "V.MSDR" in ps) ->
                        out["infinitive"] = if (surf.startsWith("ל")) surf else "ל$surf"
                }
            }
            out
        }

    private fun binyanCardForLemma(
        lem: String,
        subpos: String = "",
        extraJson: String = "",
    ): Pair<String, String> {
        extractBinyanFromJson(extraJson)?.let {
            BINYAN_CARDS[it]?.let { hit ->
                return hit
            }
        }
        BINYAN_CARDS[subpos.lowercase(Locale.ROOT)]?.let {
            return it
        }
        for (r in heLex(foldHe(lem))) {
            if (r.pos == "verb") {
                BINYAN_CARDS[r.subpos.lowercase(Locale.ROOT)]?.let {
                    return it
                }
                extractBinyanFromJson(r.extraJson)?.let {
                    BINYAN_CARDS[it]?.let { hit ->
                        return hit
                    }
                }
            }
        }
        val ln = foldHe(lem)
        return when {
            listOf("הת", "הסת", "השת", "הצט", "הזד").any(ln::startsWith) ->
                "he:binyan:hitpael" to "Hitpa'el"
            ln.length >= 4 && ln.startsWith("הו") && 'י' !in ln.substring(2) ->
                "he:binyan:hufal" to "Huf'al"
            ln.length >= 4 && ln.startsWith("ה") && 'י' in ln.substring(2) ->
                "he:binyan:hifil" to "Hif'il"
            ln.length >= 4 && ln.startsWith("נ") -> "he:binyan:nifal" to "Nif'al"
            ln.length == 4 && ln[1] == 'ו' -> "he:binyan:pual" to "Pu'al"
            ln.length == 4 && ln[1] == 'י' -> "he:binyan:piel" to "Pi'el"
            else -> "he:binyan:paal" to "Pa'al"
        }
    }

    private fun extractBinyanFromJson(extraJson: String): String? {
        if (!extraJson.startsWith("{")) return null
        val m = BINYAN_JSON_RE.find(extraJson) ?: return null
        return m.groupValues[1].lowercase(Locale.ROOT)
    }

    internal fun enrichCardsHe(
        initial: List<UniversalCard>,
        norm: String,
        pos: String,
        binyanCid: String = "",
    ): List<UniversalCard> {
        val cards = initial.toMutableList()
        if (pos == "verb" && binyanCid.isNotEmpty()) {
            support.cards[binyanCid]?.let { bc ->
                if (cards.none { it.cardId == bc.cardId }) cards += bc
            }
        }
        if (cards.isNotEmpty()) return cards
        if (pos == "verb" || pos == "aux") {
            return cardsForIds(binyanCid.ifEmpty { "he:binyan:paal" }, "he:tense:PRS")
        }
        return cardsForIds(defaultHeCardId(norm, pos))
    }

    private fun defaultHeCardId(norm: String, pos: String): String =
        when {
            norm == "יש" || norm == "אין" -> "he:pred:yesh_ein"
            norm == "לא" || norm == "אל" -> "he:neg:lo_al"
            norm == "את" && (pos == "prep" || pos == "part") -> "he:part:et"
            pos == "pron" -> "he:pron:core"
            pos == "prep" -> "he:prep:core"
            pos == "conj" || pos == "conj_sub" -> "he:conj:core"
            pos == "adj" -> "he:pos:adj"
            pos in setOf("adv", "intj", "part") -> "he:pos:adv"
            pos == "propn" || pos == "num" -> "he:pos:propn_num"
            else -> "he:pos:noun"
        }

    private fun analyzeWord(raw: String, prevRaw: String, nextRaw: String): UniversalEntry? {
        val clean = stripNiqqud(raw)
        val norm = foldHe(raw)
        if (norm.isEmpty()) return null
        val nextNorm = foldHe(nextRaw)

        if (norm == "את") return analyzeEtOrAt(raw, nextNorm)
        if (norm == "אל" && nextNorm.startsWith("ת")) {
            val nxtInfl = queryInfl(nextNorm)
            if ('\u05B7' in raw || nxtInfl.any { "FUT" in it.features && "2" in it.features }) {
                val unote = firstUsageNote(heLex("אל"))
                return buildEntry(
                    V2EntrySpec(
                        raw,
                        "אל",
                        "adv",
                        "don’t! (neg. imp.)",
                        listOf("negative command particle אַל (+ 2nd-person future verb)"),
                        cardsForIds("he:neg:lo_al"),
                        reading = "al",
                        subpos = "neg. command",
                        morphemes = listOf(MorphemePiece("אל", "don’t!", "particle")),
                        features = mapOf("neg" to "yes", "mood" to "prohibitive"),
                        meta =
                            V2NotesConcepts(
                                usageNotes = unote,
                                extraNote = unote,
                                conceptPos = "part",
                                extraConcepts = listOf("core:negation", "core:imperative"),
                            ),
                    )
                )
            }
        }
        PREF_ATOM[norm]?.let { sp ->
            return buildEntry(
                V2EntrySpec(
                    raw,
                    norm,
                    sp.role,
                    sp.gloss,
                    listOf("Hebrew prefix/particle $norm (${sp.gloss})"),
                    cardsForIds(sp.cardId),
                    reading = sp.rom,
                    subpos = "proclitic",
                    morphemes = listOf(MorphemePiece(norm, sp.gloss, sp.role)),
                    meta = V2NotesConcepts(extraConcepts = listOf("he:proclitic_prefixes")),
                )
            )
        }
        if ('"' in clean && norm.length >= 2) return analyzeHebrewAcronym(raw, clean, norm)

        var direct = lookupBareStem(norm, raw, afterHa = false)
        if (direct != null && shouldPreferHaArticleOverVerbHe(norm, prevRaw, direct)) {
            direct = null
        }
        if (direct != null) return direct
        if (norm.length > 64) return null
        return peelProcliticChain(raw, norm)
    }

    private fun shouldPreferHaArticleOverVerbHe(
        norm: String,
        prevRaw: String,
        direct: UniversalEntry,
    ): Boolean {
        if (
            !norm.startsWith("ה") ||
                norm.length < 3 ||
                direct.pos != "verb" ||
                heLex(norm).isNotEmpty()
        ) {
            return false
        }
        val remH = fixFinalHe(norm.substring(1))
        val remNom = heLex(remH).filter { it.pos in setOf("noun", "adj", "propn") }
        if (remNom.isEmpty()) return false
        val prevNorm = foldHe(prevRaw)
        val vRank =
            heLex(foldHe(direct.lemma)).firstOrNull { it.pos == "verb" }?.freqRank ?: 999_999
        val nomPreps =
            setOf(
                "את",
                "של",
                "על",
                "אל",
                "עם",
                "מול",
                "לפני",
                "אחרי",
                "תחת",
                "בין",
                "ליד",
                "בתוך",
                "מתוך",
                "כל",
            )
        val afterNomCtx =
            prevNorm in nomPreps ||
                (prevNorm.isNotEmpty() && queryInfl(prevNorm).any { "CONST" in it.features })
        return afterNomCtx || remNom[0].freqRank < vRank
    }

    private fun analyzeEtOrAt(raw: String, nextNorm: String): UniversalEntry {
        val hasTsereSegol = '\u05B5' in raw || '\u05B6' in raw
        val hasPatach = '\u05B7' in raw
        val nextLooksNominal =
            nextNorm.startsWith("ה") ||
                nextNorm in setOf("זה", "זאת", "מי", "מה", "כל", "אותו", "אותה") ||
                (nextNorm.isNotEmpty() &&
                    heLex(nextNorm).any { it.pos == "noun" || it.pos == "propn" })
        val unote = firstUsageNote(heLex("את"))
        if (hasPatach || (!hasTsereSegol && !nextLooksNominal && nextNorm.isNotEmpty())) {
            val nxtInfl = queryInfl(nextNorm)
            if (
                hasPatach ||
                    nxtInfl.any {
                        "FEM" in it.features && ("PRS" in it.features || "PST" in it.features)
                    }
            ) {
                return buildEntry(
                    V2EntrySpec(
                        raw,
                        "את",
                        "pron",
                        "you (f.sg)",
                        listOf("2nd-person feminine singular subject pronoun (אַתְּ)"),
                        cardsForIds("he:pron:core"),
                        reading = "at",
                        subpos = "2f.sg",
                        morphemes = listOf(MorphemePiece("את", "you (f.sg)", "pron")),
                        features = mapOf("per" to "2", "num" to "sg", "gen" to "f"),
                        meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
                    )
                )
            }
        }
        return buildEntry(
            V2EntrySpec(
                raw,
                "את",
                "prep",
                "DO (definite)",
                listOf(
                    "untranslatable definite direct-object marker (אֶת) before definite nouns, names & possessives"
                ),
                cardsForIds("he:part:et"),
                reading = "et",
                subpos = "def. DO marker",
                morphemes = listOf(MorphemePiece("את", "def. object", "particle")),
                features = mapOf("def_obj" to "yes"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = "part",
                        extraConcepts =
                            listOf("he:et_definite_object", "core:object", "core:definite"),
                    ),
            )
        )
    }

    private fun analyzeHebrewAcronym(raw: String, clean: String, norm: String): UniversalEntry {
        support.regMarkers[norm]?.let { rm ->
            return buildEntry(
                V2EntrySpec(
                    raw,
                    clean,
                    "adv",
                    rm.stdEquiv.take(18),
                    listOf(rm.note),
                    cardsForIds("he:pos:adv"),
                    subpos = "acronym slang",
                    morphemes = listOf(MorphemePiece(raw, rm.stdEquiv.take(18), "acronym")),
                    features = mapOf("acronym" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote = rm.note,
                            extraConcepts = listOf("core:register", "core:discourse_marker"),
                        ),
                )
            )
        }
        val b = heLex(norm).firstOrNull()
        val posAc = b?.pos ?: "propn"
        val shortAc = b?.shortGloss ?: clean
        return buildEntry(
            V2EntrySpec(
                raw,
                clean,
                posAc,
                shortAc,
                b?.let { splitSenses(it.senses, 2) }
                    ?: listOf("Hebrew acronym (ראשי תיבות): $clean"),
                cardsForIds("he:pos:propn_num"),
                reading = b?.reading.orEmpty(),
                subpos = "acronym (ראשי תיבות)",
                morphemes = listOf(MorphemePiece(raw, shortAc, posAc)),
                features = mapOf("acronym" to "yes"),
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Gershayim (״) before the final letter marks a Hebrew multi-word acronym."
                    ),
            )
        )
    }

    private fun lookupBareStem(
        stemNorm: String,
        rawDisplay: String,
        afterHa: Boolean,
    ): UniversalEntry? {
        INFLECTED_PREPS_HE[stemNorm]?.let { sp ->
            val cid =
                when (sp.lemma) {
                    "את" -> "he:part:et"
                    "אין" -> "he:pred:yesh_ein"
                    else -> "he:pron:prep_suf"
                }
            val cids =
                if (cid != "he:pron:prep_suf") listOf(cid, "he:pron:prep_suf") else listOf(cid)
            val unote = firstUsageNote(heLex(foldHe(sp.lemma)))
            val sufForm =
                if (stemNorm.length > sp.prepForm.length && stemNorm.startsWith(sp.prepForm))
                    stemNorm.substring(sp.prepForm.length)
                else stemNorm.takeLast(1)
            return buildEntry(
                V2EntrySpec(
                    rawDisplay,
                    sp.lemma,
                    sp.pos,
                    sp.gloss,
                    listOf("${sp.gloss} (${sp.prepForm} + ${sp.sufGloss})"),
                    cardsForIds(cids),
                    reading = sp.reading,
                    subpos = sp.sufGloss,
                    morphemes =
                        listOf(
                            MorphemePiece(sp.prepForm, sp.prepGloss, sp.pos),
                            MorphemePiece(sufForm, sp.sufGloss, "pron"),
                        ),
                    features = sp.features,
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = listOf("he:pronominal_preps", "core:clitic"),
                        ),
                )
            )
        }
        CLOSED_HE[stemNorm]?.let { sp ->
            return buildClosedHeEntry(stemNorm, rawDisplay, sp)
        }
        lookupLexOrInflHe(stemNorm, rawDisplay, afterHa)?.let {
            return it
        }
        if (stemNorm.length > 64) return null
        return HeGrammarSyntax.lookupProductive(this, stemNorm, rawDisplay)
    }

    private fun buildClosedHeEntry(
        stemNorm: String,
        rawDisplay: String,
        sp: HeGrammarRules.ClosedHeSpec,
    ): UniversalEntry {
        val bCid =
            when {
                sp.pos != "verb" -> ""
                "Pi'el" in sp.subpos -> "he:binyan:piel"
                "Hif'il" in sp.subpos -> "he:binyan:hifil"
                "Pa'al" in sp.subpos -> "he:binyan:paal"
                else -> ""
            }
        val cl = enrichCardsHe(cardsForIds(sp.cardId), stemNorm, sp.pos, bCid)
        val unote =
            firstUsageNote(heLex(foldHe(sp.lemma))).ifEmpty { firstUsageNote(heLex(stemNorm)) }
        val morphs =
            if (sp.subpos.startsWith("inf") && stemNorm.startsWith("ל")) {
                listOf(
                    MorphemePiece("ל", "to (inf.)", "prefix"),
                    MorphemePiece(stemNorm.substring(1), sp.gloss.removePrefix("to "), "verb"),
                )
            } else listOf(MorphemePiece(stemNorm, sp.gloss, sp.pos))
        return buildEntry(
            V2EntrySpec(
                rawDisplay,
                sp.lemma,
                sp.pos,
                sp.gloss,
                listOf("${sp.gloss} (${sp.lemma})"),
                cl,
                reading = sp.reading,
                subpos = sp.subpos,
                morphemes = morphs,
                features = if (sp.subpos.startsWith("inf")) mapOf("form" to "inf") else emptyMap(),
                paradigm = if (sp.pos == "verb") heParadigm(sp.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            if (sp.lemma == "יש" || sp.lemma == "אין")
                                listOf("he:yesh_ein_possession")
                            else emptyList(),
                    ),
            )
        )
    }

    private fun lookupLexOrInflHe(
        stemNorm: String,
        rawDisplay: String,
        afterHa: Boolean,
    ): UniversalEntry? {
        val foldedDbl = stemNorm.replace("יי", "י").replace("וו", "ו")
        val lexRows =
            heLex(stemNorm).ifEmpty { if (foldedDbl != stemNorm) heLex(foldedDbl) else emptyList() }
        val inflRows =
            queryInfl(stemNorm).ifEmpty {
                if (foldedDbl != stemNorm) queryInfl(foldedDbl) else emptyList()
            }
        val bestLex = lexRows.firstOrNull()
        val coreFeats = listOf("PST", "PRS", "FUT", "NFIN", "PL", "CONST")
        val bestInfl =
            inflRows.minWithOrNull(
                compareBy<GrammarInflRow>(
                    { if (coreFeats.any { f -> f in it.features }) 0 else 1 },
                    { if (it.pos == "verb") 0 else 1 },
                )
            )
        if (bestLex != null && shouldPreferHeLexOverInfl(bestLex, bestInfl, afterHa)) {
            return buildHeFromLex(bestLex, bestInfl, stemNorm, rawDisplay)
        }
        return bestInfl?.let { buildHeFromInfl(it, stemNorm, rawDisplay) }
    }

    private fun shouldPreferHeLexOverInfl(
        bestLex: GrammarLexRow,
        bestInfl: GrammarInflRow?,
        afterHa: Boolean,
    ): Boolean {
        if (bestInfl == null) return true
        val isStrongVerbInfl =
            !afterHa &&
                bestInfl.pos == "verb" &&
                ("PRS" in bestInfl.features || "V.PTCP" in bestInfl.features) &&
                (heLex(foldHe(bestInfl.lemma)).firstOrNull { it.pos == "verb" }?.freqRank
                    ?: 999_999) < bestLex.freqRank
        if (isStrongVerbInfl) return false
        if (bestLex.pos in setOf("prep", "adv", "conj", "pron", "intj", "num", "propn", "verb")) {
            return true
        }
        val inflIsObscureVerb =
            bestInfl.pos == "verb" &&
                listOf("PRS", "V.PTCP", "PST", "NFIN").none { it in bestInfl.features }
        return (bestLex.pos == "noun" || bestLex.pos == "adj") &&
            (inflIsObscureVerb || bestLex.freqRank <= 3500)
    }

    private fun buildHeFromLex(
        lex: GrammarLexRow,
        bestInfl: GrammarInflRow?,
        stemNorm: String,
        rawDisplay: String,
    ): UniversalEntry {
        var (bCid, bLbl) =
            if (lex.pos == "verb") binyanCardForLemma(lex.lemma, lex.subpos, lex.extraJson)
            else "" to ""
        if (
            lex.pos == "adj" && bCid.isEmpty() && stemNorm.length >= 4 && stemNorm.startsWith("מ")
        ) {
            if (stemNorm.startsWith("מו")) bCid = "he:binyan:hufal"
            else if (stemNorm.length >= 5 && stemNorm[2] == 'ו') bCid = "he:binyan:pual"
        }
        val fDict = LinkedHashMap<String, String>()
        if (bLbl.isNotEmpty()) fDict["binyan"] = bLbl
        else if (lex.subpos == "m" || lex.subpos == "f") fDict["gen"] = lex.subpos
        val fCards = mutableListOf<String>()
        if (lex.pos == "adj" && bCid.isNotEmpty()) fCards += bCid
        var fLbl = bLbl.ifEmpty { lex.subpos }
        if (bestInfl != null && bestInfl.lemma == lex.lemma) {
            val (fd2, fc2, fl2) = humanHeFeats(bestInfl.features)
            fDict.putAll(fd2)
            fCards.addAll(fc2)
            if (fl2.isNotEmpty()) fLbl = "$bLbl $fl2".trim()
        }
        val cards = enrichCardsHe(cardsForIds(fCards), stemNorm, lex.pos, bCid)
        return buildEntry(
            V2EntrySpec(
                surface = rawDisplay,
                lemma = lex.lemma,
                pos = lex.pos,
                shortGloss = lex.shortGloss,
                senses = splitSenses(lex.senses, 3),
                cards = cards,
                reading = lex.reading,
                subpos = fLbl,
                morphemes = listOf(MorphemePiece(stemNorm, lex.shortGloss, lex.pos)),
                features = fDict,
                paradigm = if (lex.pos == "verb") heParadigm(lex.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = lex.usageNotes,
                        extraNote = lex.preferredNote,
                        registerTag = lex.register,
                        extraConcepts =
                            if (lex.pos == "verb") listOf("he:binyanim") else emptyList(),
                    ),
            )
        )
    }

    private fun buildHeFromInfl(
        infl: GrammarInflRow,
        stemNorm: String,
        rawDisplay: String,
    ): UniversalEntry {
        val lemRows = heLex(foldHe(infl.lemma))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(infl.lemma)
        val rom = if (base != null && foldHe(base.surf) == stemNorm) base.reading else ""
        val unote = base?.usageNotes.orEmpty()
        val (bCid, bLbl) =
            if (infl.pos == "verb")
                binyanCardForLemma(infl.lemma, base?.subpos.orEmpty(), base?.extraJson.orEmpty())
            else "" to ""
        val (fd0, fCards, fl0) = humanHeFeats(infl.features)
        val fDict = LinkedHashMap(fd0)
        var fLbl = fl0
        if (bLbl.isNotEmpty()) {
            fDict["binyan"] = bLbl
            fLbl = "$bLbl $fLbl".trim()
        }
        val cards = enrichCardsHe(cardsForIds(fCards), stemNorm, infl.pos, bCid)
        val isInfL = fDict["form"] == "inf" && stemNorm.startsWith("ל") && stemNorm.length >= 3
        val morphs =
            if (isInfL) {
                listOf(
                    MorphemePiece("ל", "to (inf.)", "prefix"),
                    MorphemePiece(stemNorm.substring(1), short, "verb"),
                )
            } else {
                val gl = if (fLbl.isNotEmpty()) "$short ($fLbl)" else short
                listOf(MorphemePiece(stemNorm, gl, infl.pos))
            }
        return buildEntry(
            V2EntrySpec(
                surface = rawDisplay,
                lemma = infl.lemma,
                pos = infl.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                reading = rom,
                subpos = fLbl,
                morphemes = morphs,
                features = fDict,
                paradigm = if (infl.pos == "verb") heParadigm(infl.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            if (infl.pos == "verb") listOf("he:binyanim") else emptyList(),
                    ),
            )
        )
    }

    private fun peelProcliticChain(raw: String, norm: String): UniversalEntry? {
        val hasAbsorbedHa = DEF_PREP_NIQQUD_RE.containsMatchIn(raw)
        val haAllowedPron = setOf("זה", "זאת", "אלה", "אלו", "הוא", "היא", "הם", "הן")
        for ((pStr, atoms) in PREFIX_CHAINS_HE) {
            if (!norm.startsWith(pStr) || norm.length - pStr.length < 2) continue
            val rem = fixFinalHe(norm.substring(pStr.length))
            val stemCands = mutableListOf(rem)
            if ((rem.startsWith("וו") || rem.startsWith("יי")) && rem.length >= 3) {
                stemCands += rem.substring(1)
            }
            if (atoms.last() == "ל") stemCands.add(0, "ל$rem")

            for (cand in stemCands) {
                val hit =
                    lookupBareStem(cand, raw, afterHa = atoms.last() == "ה" || hasAbsorbedHa)
                        ?: continue
                if (!isValidPrefixedHitHe(atoms.last(), cand, hit, haAllowedPron)) continue
                return mergePrefixedHeEntry(raw, hit, atoms, cand, rem, hasAbsorbedHa)
            }
        }
        return null
    }

    private fun isValidPrefixedHitHe(
        lastAtom: String,
        cand: String,
        hit: UniversalEntry,
        haAllowedPron: Set<String>,
    ): Boolean {
        val hTense = hit.features["tense"]
        if (lastAtom == "ה") {
            if (hit.pos == "verb" && (hTense == "past" || hTense == "fut")) return false
            if (
                hit.pos in setOf("prep", "conj", "conj_sub") ||
                    (hit.pos == "pron" && cand !in haAllowedPron)
            ) {
                return false
            }
        }
        if (
            lastAtom in setOf("ב", "כ", "מ") &&
                hit.pos == "verb" &&
                (hTense == "past" || hTense == "fut")
        ) {
            return false
        }
        return true
    }

    private fun mergePrefixedHeEntry(
        raw: String,
        hit: UniversalEntry,
        atoms: List<String>,
        cand: String,
        rem: String,
        hasAbsorbedHa: Boolean,
    ): UniversalEntry {
        val usedAtoms =
            if (cand.startsWith("ל") && atoms.last() == "ל" && cand != rem) atoms.dropLast(1)
            else atoms
        val pMorphs = mutableListOf<MorphemePiece>()
        val pCardIds = mutableListOf<String>()
        val romParts = mutableListOf<String>()
        for (a in usedAtoms) {
            val sp = PREF_ATOM.getValue(a)
            var agl = sp.gloss
            var arom = sp.rom
            if (a in setOf("ב", "ל", "כ") && hasAbsorbedHa) {
                arom = mapOf("ב" to "ba", "ל" to "la", "כ" to "ka").getValue(a)
            } else if (a in setOf("ב", "ל", "כ") && (hit.pos == "noun" || hit.pos == "adj")) {
                agl = "$agl (or +the)"
            }
            pMorphs += MorphemePiece(a, agl, sp.role)
            romParts += arom
            pCardIds += sp.cardId
            if (a in setOf("ב", "ל", "כ") && hasAbsorbedHa) {
                pMorphs += MorphemePiece("ה", "the (absorbed)", "det")
                pCardIds += "he:pre:ha"
            }
        }
        val pCards = cardsForIds(pCardIds)
        val pSeen = pCards.mapTo(HashSet()) { it.cardId }
        val mergedCards = pCards + hit.cards.filter { it.cardId !in pSeen }
        val fullRom =
            if (hit.reading.isNotEmpty()) "${romParts.joinToString("")}-${hit.reading}" else ""
        val feats = LinkedHashMap(hit.features)
        feats["prefixes"] = usedAtoms.joinToString("+") + if (hasAbsorbedHa) "+ה" else ""
        if ("ה" in usedAtoms || hasAbsorbedHa) feats["def"] = "yes"
        var chainNote =
            "Prefix chain ${pMorphs.joinToString(" + ") { "${it.form}־" }} attached to ${hit.lemma}."
        if (
            usedAtoms.any { it in setOf("ב", "ל", "כ") } &&
                !hasAbsorbedHa &&
                (hit.pos == "noun" || hit.pos == "adj")
        ) {
            chainNote +=
                " Note: unvocalized ב/ל/כ can also include absorbed definite article ה־ (ba-/la-/ka-)."
        }
        return hit.copy(
            surface = raw,
            reading = fullRom.ifEmpty { hit.reading },
            morphemes = pMorphs + hit.morphemes,
            features = feats,
            extraNote = "$chainNote ${hit.extraNote}".trim(),
            cards = mergedCards,
            conceptIds =
                support.collectConcepts(
                    hit.pos,
                    mergedCards,
                    listOf("he:proclitic_prefixes", "core:clitic"),
                ),
        )
    }

    companion object {
        private val BINYAN_JSON_RE = Regex(""""binyan"\s*:\s*"([^"]+)"""")
    }
}
