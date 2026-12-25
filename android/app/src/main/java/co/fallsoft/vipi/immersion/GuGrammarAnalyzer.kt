package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.GuGrammarRules.ADJ_ENDINGS_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.ATTACHED_CASE_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.ATTACHED_CASE_NON_PL_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.CLOSED_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.FUSED_PRON_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.GU_ATTRIBUTION
import co.fallsoft.vipi.immersion.GuGrammarRules.GU_CHAR_RE
import co.fallsoft.vipi.immersion.GuGrammarRules.HONORIFIC_SUFS_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.IRREG_VERBS_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.LOC_NOUNS_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.NUM_RE_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.PUNCT_RE_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.TOKEN_RE_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.VERB_ENDINGS_GU
import co.fallsoft.vipi.immersion.GuGrammarRules.detectConstructionsGu
import co.fallsoft.vipi.immersion.GuGrammarRules.foldGu
import co.fallsoft.vipi.immersion.GuGrammarRules.humanGuFeats
import co.fallsoft.vipi.immersion.GuGrammarRules.romanizeGu
import co.fallsoft.vipi.immersion.GuGrammarRules.translateGujaratiDigits
import java.io.File
import java.util.Locale

/**
 * Offline Gujarati (`gu`, ગુજરાતી + IAST) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class GuGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = GU_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("gu", dbFile))

    private fun guLex(norm: String): List<GrammarLexRow> = queryLexIndic(norm, closedFreqCap = 1200)

    private fun guParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            out["infinitive"] = lemma
            if (lemma.endsWith("વું") && lemma.length >= 4) {
                val st = lemma.dropLast(3)
                out["stem"] = st
                out["pres_1s"] = "${st}ું છું"
                out["fut_1s"] = "${st}ીશ"
                out["fut_3"] = "${st}શે"
            }
            out
        }

    private fun enrichCardsGu(
        initial: List<UniversalCard>,
        norm: String,
        lem: String,
        pos: String,
    ): List<UniversalCard> {
        if (initial.isNotEmpty()) return initial
        val cid =
            when (pos) {
                "prep" -> if (norm in NO_NI_NU_FORMS) "gu:postp:no_ni_nu" else "gu:postp:relational"
                "pron",
                "det" -> "gu:pron:inclusive"
                "conj",
                "conj_sub" -> "gu:conj:core"
                "part" -> if (norm in NEG_PARTS_GU) "gu:part:neg" else "gu:part:focus"
                "adj" -> "gu:pos:adj"
                "adv",
                "intj" -> "gu:pos:adv"
                "propn",
                "num" -> "gu:pos:propn_num"
                "aux" -> "gu:verb:aux_chu_hatu"
                "verb" ->
                    if (lem.endsWith("વું") && norm.endsWith("વું")) "gu:form:nonfin"
                    else "gu:aspect:pfv"
                else -> "gu:pos:noun"
            }
        return cardsForIds(cid)
    }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_GU) { v, startU16, endU16 ->
                val kind =
                    when {
                        PUNCT_RE_GU.matches(v) -> "punct"
                        NUM_RE_GU.matches(v) -> "num_tok"
                        GU_CHAR_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, startU16, endU16))
            }
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        resolveGuPieces(rawPieces, tokens, regFlags)

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldGu(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined)
        val constructions = detectConstructionsGu(tokens, wordIdxs)
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                "તમે" in lemsSeen || "આપ" in lemsSeen -> "polite_tame"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun resolveGuPieces(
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
                    val ascii = translateGujaratiDigits(piece.raw)
                    tokens +=
                        buildNumberToken(piece, ascii, "gu:pos:propn_num", includeReading = true)
                }
                else -> {
                    val ord = pieceToOrd[pi] ?: 0
                    val prevW = if (ord > 0) rawPieces[wIdxs[ord - 1]].raw else ""
                    val nextW = if (ord + 1 < wIdxs.size) rawPieces[wIdxs[ord + 1]].raw else ""
                    tokens += resolveGuWordToken(piece, prevW, nextW, regFlags)
                }
            }
        }
    }

    private fun resolveGuWordToken(
        piece: V2RawPiece,
        prevW: String,
        nextW: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldGu(piece.raw)
        val rm = support.regMarkers[norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val prim =
            analyzeWord(piece.raw, prevW, nextW) ?: rm?.let { buildRegFallbackGu(piece.raw, it) }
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

    private fun buildRegFallbackGu(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        val gl = rm.stdEquiv.take(18)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rm.localForm,
                pos = "intj",
                shortGloss = gl,
                senses = listOf(rm.note),
                cards = cardsForIds("gu:polite:chat"),
                reading = romanizeGu(raw),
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

    private fun analyzeWord(raw: String, prevRaw: String, nextRaw: String): UniversalEntry? {
        val norm = foldGu(raw)
        val nextN = foldGu(nextRaw)
        val romAuto = romanizeGu(raw)

        if (norm == "પણ" && prevRaw.isEmpty()) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "પણ",
                    pos = "conj",
                    shortGloss = "but / however",
                    senses = listOf("adversative conjunction ‘but / however’"),
                    cards = cardsForIds("gu:conj:core"),
                    reading = "paṇ",
                    subpos = "advers",
                    morphemes = listOf(MorphemePiece(raw, "but", "conj")),
                )
            )
        }
        FUSED_PRON_GU[norm]?.let {
            return buildFusedPronGu(raw, romAuto, it)
        }
        IRREG_VERBS_GU[norm]?.let {
            return buildIrregVerbGu(raw, norm, romAuto, it)
        }
        CLOSED_GU[norm]?.let {
            return buildClosedGu(raw, norm, nextN, romAuto, it)
        }
        return analyzeOpenClassGu(raw, norm, romAuto)
    }

    private fun analyzeOpenClassGu(raw: String, norm: String, romAuto: String): UniversalEntry? {
        val lexAll = guLex(norm)
        val inflAll = queryInfl(norm, limit = 18)
        val bestLex = lexAll.firstOrNull()
        val bestInfl = inflAll.firstOrNull()
        if (
            bestLex != null &&
                (bestInfl == null || bestLex.freqRank <= 30000 || bestLex.pos in DIRECT_LEX_POS)
        ) {
            return buildDirectLexGu(raw, norm, romAuto, bestLex)
        }
        if (
            ATTACHED_CASE_NON_PL_GU.any {
                norm.endsWith(it.suffix) && norm.length > it.suffix.length + 1
            }
        ) {
            val peeledCs = peelGujaratiMorphology(raw, norm, romAuto)
            if (peeledCs != null && peeledCs.morphemes.any { it.role == "case" }) {
                return peeledCs
            }
        }
        bestInfl?.let {
            return buildInflGu(raw, norm, romAuto, it)
        }
        return peelGujaratiMorphology(raw, norm, romAuto)
    }

    private fun buildFusedPronGu(
        raw: String,
        rom: String,
        sp: GuFusedPronSpec,
    ): UniversalEntry {
        val fd = LinkedHashMap<String, String>()
        if (sp.gen.isNotEmpty()) fd["gen"] = sp.gen
        when {
            "erg" in sp.subpos -> fd["case"] = "erg"
            "dat" in sp.subpos || "compul" in sp.subpos -> fd["case"] = "dat"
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
                        MorphemePiece(sp.postpDisp, sp.postpGloss, "case"),
                    ),
                features = fd,
                meta =
                    V2NotesConcepts(
                        extraNote = "Inflected Gujarati pronoun (${sp.lemma} + -${sp.postpDisp}).",
                        extraConcepts =
                            if (fd["case"] == "erg") listOf("gu:ergative_e_object_agreement")
                            else emptyList(),
                    ),
            )
        )
    }

    private fun buildIrregVerbGu(
        raw: String,
        norm: String,
        rom: String,
        sp: GuIrregVerbSpec,
    ): UniversalEntry {
        val cl = enrichCardsGu(cardsForIds(sp.cardId), norm, sp.lemma, sp.pos)
        val unote = firstUsageNote(guLex(foldGu(sp.lemma))).ifEmpty { firstUsageNote(guLex(norm)) }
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
                paradigm = if (sp.lemma.endsWith("વું")) guParadigm(sp.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = if (sp.pos == "aux") "verb" else sp.pos,
                    ),
            )
        )
    }

    private fun buildClosedGu(
        raw: String,
        norm: String,
        nextN: String,
        rom: String,
        sp: GuClosedSpec,
    ): UniversalEntry {
        var pos = sp.pos
        if ((norm == "તે" || norm == "એ") && nextN.isNotEmpty()) {
            val nxt = guLex(nextN).firstOrNull()
            if (nxt != null && (nxt.pos == "noun" || nxt.pos == "adj")) pos = "det"
        }
        val cl = enrichCardsGu(cardsForIds(sp.cardId), norm, sp.lemma, pos)
        val unote = firstUsageNote(guLex(norm)).ifEmpty { firstUsageNote(guLex(foldGu(sp.lemma))) }
        val fd =
            when {
                "m.sg" in sp.subpos || "m.pl" in sp.subpos -> mapOf("gen" to "m")
                "f." in sp.subpos -> mapOf("gen" to "f")
                "n.sg" in sp.subpos || "n.pl" in sp.subpos -> mapOf("gen" to "n")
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

    private fun buildDirectLexGu(
        raw: String,
        norm: String,
        romAuto: String,
        row: GrammarLexRow,
    ): UniversalEntry {
        val hasGen = row.subpos in GENDER_TAGS
        val fDict = if (hasGen) mapOf("gen" to row.subpos) else emptyMap()
        val cInit = if (hasGen) cardsForIds("gu:gender:three") else emptyList()
        val cards = enrichCardsGu(cInit, norm, row.lemma, row.pos)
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
                paradigm = if (row.pos == "verb") guParadigm(row.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = row.usageNotes, extraNote = row.preferredNote),
            )
        )
    }

    private fun buildInflGu(
        raw: String,
        norm: String,
        romAuto: String,
        infl: GrammarInflRow,
    ): UniversalEntry {
        val lemRows = guLex(foldGu(infl.lemma))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(infl.lemma)
        val unote = base?.usageNotes.orEmpty()
        val fr = humanGuFeats(infl.features)
        val cards = enrichCardsGu(cardsForIds(fr.cardIds), norm, infl.lemma, infl.pos)
        val mGloss = if (fr.label.isNotEmpty()) "$short (${fr.label})" else short
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = infl.lemma,
                pos = infl.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                reading = romAuto,
                subpos = fr.label,
                morphemes = listOf(MorphemePiece(raw, mGloss, infl.pos)),
                features = fr.features,
                paradigm = if (infl.pos == "verb") guParadigm(infl.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun restoreGuNominalStem(st: String): GrammarLexRow? {
        val cands = mutableListOf(st)
        if (st.endsWith("ા") && st.length >= 3) {
            val b = st.dropLast(1)
            cands += listOf("${b}ો", "${b}ું", b)
        }
        if (st.endsWith("ી") && st.length >= 3) cands += st
        for (c in cands) {
            val hit = guLex(foldGu(c)).firstOrNull { it.pos in NOMINAL_STEM_POS }
            if (hit != null) return hit
        }
        return null
    }

    private fun peelGujaratiMorphology(raw: String, norm: String, rom: String): UniversalEntry? {
        peelHonorificGu(raw, norm, rom)?.let {
            return it
        }
        peelMatraEGu(raw, norm, rom)?.let {
            return it
        }
        peelAttachedCaseGu(raw, norm, rom)?.let {
            return it
        }
        peelVerbGu(raw, norm, rom)?.let {
            return it
        }
        return peelAdjGu(raw, norm, rom)
    }

    private fun peelHonorificGu(raw: String, norm: String, rom: String): UniversalEntry? {
        for ((honSuf, honGl) in HONORIFIC_SUFS_GU) {
            if (!norm.endsWith(honSuf) || norm.length <= honSuf.length + 1) continue
            val nm = norm.dropLast(honSuf.length)
            val lxN = guLex(nm).firstOrNull()
            val baseGl = lxN?.shortGloss ?: capitalizeFirst(romanizeGu(nm))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = nm,
                    pos = "propn",
                    shortGloss = "$baseGl (-$honSuf)".take(18),
                    senses =
                        listOf("Proper name/kinship $nm + Gujarati respectful suffix -$honSuf"),
                    cards = cardsForIds("gu:polite:tame_tu"),
                    reading = rom,
                    subpos = "+-$honSuf hon.",
                    morphemes =
                        listOf(
                            MorphemePiece(nm, baseGl, "propn"),
                            MorphemePiece(honSuf, honGl, "honorific"),
                        ),
                    features = mapOf("polite" to "tame"),
                    meta = V2NotesConcepts(extraConcepts = listOf("core:politeness")),
                )
            )
        }
        return null
    }

    private fun peelMatraEGu(raw: String, norm: String, rom: String): UniversalEntry? {
        if (!norm.endsWith("ે") || norm.length < 3) return null
        val cBase = norm.dropLast(1)
        val b = guLex(cBase).firstOrNull { it.pos == "noun" || it.pos == "propn" } ?: return null
        val isLocNoun = cBase in LOC_NOUNS_GU
        val cid = if (isLocNoun) "gu:postp:attached" else "gu:case:ergative_e"
        val roleLbl = if (isLocNoun) "loc. (‘at/to’)" else "ergative (-એ)"
        val cl = enrichCardsGu(cardsForIds(cid), norm, b.lemma, b.pos)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses, 3),
                cards = cl,
                reading = rom,
                subpos = roleLbl,
                morphemes =
                    listOf(
                        MorphemePiece(b.surf, b.shortGloss, b.pos),
                        MorphemePiece("એ", roleLbl, "case"),
                    ),
                features = mapOf("case" to if (isLocNoun) "loc" else "erg"),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = b.usageNotes,
                        extraConcepts =
                            if (!isLocNoun) listOf("gu:ergative_e_object_agreement")
                            else emptyList(),
                    ),
            )
        )
    }

    private fun peelAttachedCaseGu(raw: String, norm: String, rom: String): UniversalEntry? {
        for (cs in ATTACHED_CASE_GU) {
            if (!norm.endsWith(cs.suffix) || norm.length <= cs.suffix.length + 1) continue
            val st = norm.dropLast(cs.suffix.length)
            val base = restoreGuNominalStem(st) ?: continue
            val fd = LinkedHashMap<String, String>()
            fd["case"] = cs.caseTag
            if (cs.suffix.startsWith("ઓ")) fd["num"] = "pl"
            if (base.subpos in GENDER_TAGS) fd["gen"] = base.subpos
            when (cs.suffix) {
                "નો" -> fd["poss_gen"] = "m"
                "ની" -> fd["poss_gen"] = "f"
                "નું",
                "નાં" -> fd["poss_gen"] = "n"
            }
            val cl = enrichCardsGu(cardsForIds(cs.cardId), norm, base.lemma, base.pos)
            val extraC =
                listOf(
                    if (cs.caseTag == "erg") "gu:ergative_e_object_agreement"
                    else "gu:attached_case_postpositions"
                )
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = base.lemma,
                    pos = base.pos,
                    shortGloss = base.shortGloss,
                    senses = splitSenses(base.senses, 3),
                    cards = cl,
                    reading = rom,
                    subpos = "+-${cs.suffix} (${cs.gloss})",
                    morphemes =
                        listOf(
                            MorphemePiece(st, base.shortGloss, base.pos),
                            MorphemePiece(cs.suffix, cs.gloss, "case"),
                        ),
                    features = fd,
                    meta =
                        V2NotesConcepts(
                            usageNotes = base.usageNotes,
                            extraNote = base.usageNotes,
                            extraConcepts = extraC,
                        ),
                )
            )
        }
        return null
    }

    private fun peelVerbGu(raw: String, norm: String, rom: String): UniversalEntry? {
        for (rule in VERB_ENDINGS_GU) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length) continue
            val st = norm.dropLast(rule.suffix.length)
            val b = guLex(foldGu("${st}વું")).firstOrNull { it.pos == "verb" } ?: continue
            val cl = enrichCardsGu(cardsForIds(rule.cardId), norm, b.lemma, "verb")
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
                    morphemes =
                        listOf(
                            MorphemePiece(st, b.shortGloss, "verb_stem"),
                            MorphemePiece(rule.suffix, rule.label, "ending"),
                        ),
                    features = LinkedHashMap(rule.features),
                    paradigm = guParadigm(b.lemma),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote = b.usageNotes,
                            extraConcepts =
                                if (!rule.features["gen"].isNullOrEmpty())
                                    listOf("gu:three_genders_o_i_u")
                                else emptyList(),
                        ),
                )
            )
        }
        return null
    }

    private fun peelAdjGu(raw: String, norm: String, rom: String): UniversalEntry? {
        if (norm.length < 3) return null
        for (rule in ADJ_ENDINGS_GU) {
            if (!norm.endsWith(rule.suffix)) continue
            val stem = norm.dropLast(rule.suffix.length)
            val b = guLex(foldGu("${stem}ું")).firstOrNull { it.pos == "adj" } ?: continue
            val cl = enrichCardsGu(cardsForIds("gu:gender:three"), norm, b.lemma, "adj")
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "adj",
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses, 3),
                    cards = cl,
                    reading = rom,
                    subpos = rule.label,
                    morphemes =
                        listOf(
                            MorphemePiece(stem, b.shortGloss, "adj"),
                            MorphemePiece(rule.suffix, rule.label, "gender"),
                        ),
                    features = LinkedHashMap(rule.features),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote = b.usageNotes,
                            extraConcepts = listOf("gu:three_genders_o_i_u"),
                        ),
                )
            )
        }
        return null
    }

    companion object {
        private val NO_NI_NU_FORMS = setOf("નો", "ની", "નું", "ના", "નાં")
        private val NEG_PARTS_GU = setOf("ના", "નહીં", "નહિ")
        private val GENDER_TAGS = setOf("m", "f", "n")
        private val DIRECT_LEX_POS = setOf("noun", "adj", "adv", "prep", "propn", "num")
        private val NOMINAL_STEM_POS = setOf("noun", "propn", "adj", "num")
    }
}
