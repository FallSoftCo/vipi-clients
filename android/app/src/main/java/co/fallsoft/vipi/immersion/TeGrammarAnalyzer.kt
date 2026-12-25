package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.TeGrammarRules.CASE_SUFFIXES_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.CLOSED_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.FALLBACK_CARDS_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.FUSED_PRON_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.GARU_RULES_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.INFLECTED_TAILS_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.IRREG_OBLIQUE_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.IRREG_VERBS_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.NUM_RE_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.OUTER_CLITICS_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.PUNCT_RE_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.TE_ATTRIBUTION
import co.fallsoft.vipi.immersion.TeGrammarRules.TE_CHAR_RE
import co.fallsoft.vipi.immersion.TeGrammarRules.TOKEN_RE_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.VERB_ENDINGS_TE
import co.fallsoft.vipi.immersion.TeGrammarRules.detectConstructionsTe
import co.fallsoft.vipi.immersion.TeGrammarRules.foldTe
import co.fallsoft.vipi.immersion.TeGrammarRules.romanizeTe
import co.fallsoft.vipi.immersion.TeGrammarRules.translateTeluguDigits
import java.io.File
import java.util.Locale

/**
 * Offline Telugu (`te`, తెలుగు + ISO-15919) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class TeGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = TE_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("te", dbFile))

    private fun teLex(norm: String): List<GrammarLexRow> = queryLexIndic(norm, closedFreqCap = 1500)

    private fun teParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            out["citation"] = lemma
            if (lemma.endsWith("ు") && lemma.length >= 3) {
                val st = lemma.dropLast(1)
                out["prog_1s"] = "${st}ుతున్నాను"
                out["fut_1s"] = "${st}ుతాను"
                out["polite_imp"] = "${st}ండి"
            }
            out
        }

    private fun enrichCardsTe(initial: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (initial.isNotEmpty()) return initial
        val cid = FALLBACK_CARDS_TE[pos] ?: "te:pos:noun"
        return cardsForIds(cid)
    }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_TE) { v, startU16, endU16 ->
                val kind =
                    when {
                        PUNCT_RE_TE.matches(v) -> "punct"
                        NUM_RE_TE.matches(v) -> "num_tok"
                        TE_CHAR_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, startU16, endU16))
            }
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for (piece in rawPieces) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> {
                    val ascii = translateTeluguDigits(piece.raw)
                    tokens +=
                        buildNumberToken(piece, ascii, "te:pos:propn_num", includeReading = true)
                }
                else -> tokens += resolveTeWordToken(piece, regFlags)
            }
        }
        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldTe(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined)
        val constructions = detectConstructionsTe(tokens, wordIdxs)
        val regStatus = computeTeRegisterStatus(tokens, wordIdxs, regFlags)
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun resolveTeWordToken(
        piece: V2RawPiece,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldTe(piece.raw)
        val rm = support.regMarkers[norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val prim = analyzeWord(piece.raw) ?: rm?.let { buildRegFallbackTe(piece.raw, it) }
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

    private fun buildRegFallbackTe(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        val gl = rm.stdEquiv.take(18)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rm.localForm,
                pos = "intj",
                shortGloss = gl,
                senses = listOf(rm.note),
                cards = cardsForIds("te:polite:chat"),
                reading = romanizeTe(raw),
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

    private fun computeTeRegisterStatus(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        regFlags: List<UniversalRegisterFlag>,
    ): String {
        if (regFlags.isNotEmpty()) return "chat_slang_detected"
        val isPolite = wordIdxs.any { wi ->
            val p = tokens[wi].primary
            p?.lemma == "మీరు" ||
                p?.features?.get("polite") == "miru" ||
                p?.features?.get("polite") == "garu"
        }
        return if (isPolite) "polite_miru_garu" else "standard"
    }

    private fun analyzeWord(raw: String): UniversalEntry? {
        val norm = foldTe(raw)
        val romAuto = romanizeTe(raw)
        FUSED_PRON_TE[norm]?.let {
            return buildFusedPronTe(raw, romAuto, it)
        }
        IRREG_VERBS_TE[norm]?.let {
            return buildIrregVerbTe(raw, norm, romAuto, it)
        }
        CLOSED_TE[norm]?.let {
            return buildClosedTe(raw, norm, romAuto, it)
        }
        val lexAll = teLex(norm)
        val inflAll = queryInfl(norm, limit = 18)
        val bestLex = lexAll.firstOrNull()
        val bestInfl = inflAll.firstOrNull()
        if (
            bestLex != null &&
                (bestInfl == null || bestLex.freqRank <= 30000 || bestLex.pos in DIRECT_LEX_POS)
        ) {
            return buildDirectLexTe(raw, romAuto, bestLex)
        }
        peelTeluguMorphology(raw, norm, romAuto)?.let {
            return it
        }
        return bestInfl?.let { buildInflTe(raw, romAuto, it) }
    }

    private fun buildFusedPronTe(
        raw: String,
        rom: String,
        sp: TeFusedPronSpec,
    ): UniversalEntry {
        val cl = cardsForIds(sp.card1, sp.card2)
        val fd = LinkedHashMap<String, String>()
        for (kc in CASE_KEYS) {
            if (kc in sp.subpos) fd["case"] = kc
        }
        when {
            "incl" in sp.subpos -> fd["clusivity"] = "incl"
            "excl" in sp.subpos -> fd["clusivity"] = "excl"
        }
        if ("harm." in sp.postpGloss) {
            fd["harmony"] =
                if (sp.postpDisp == "కి" || sp.postpDisp == "ని") "front_i" else "back_u"
        }
        val morphs = buildList {
            add(MorphemePiece(sp.stemDisp, sp.lemma, "pron"))
            if (sp.postpDisp != "∅") {
                add(MorphemePiece(sp.postpDisp, sp.postpGloss, "case"))
            }
        }
        val extraC =
            if ("clusivity" in fd) listOf("te:inclusive_manam_exclusive_memu") else emptyList()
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
                morphemes = morphs,
                features = fd,
                meta =
                    V2NotesConcepts(
                        extraNote = "Inflected Telugu pronoun of ${sp.lemma} (${sp.subpos}).",
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun buildIrregVerbTe(
        raw: String,
        norm: String,
        rom: String,
        sp: TeIrregVerbSpec,
    ): UniversalEntry {
        val cl = enrichCardsTe(cardsForIds(sp.cardId), sp.pos)
        val unote = firstUsageNote(teLex(foldTe(sp.lemma))).ifEmpty { firstUsageNote(teLex(norm)) }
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
                paradigm = if (sp.pos == "verb") teParadigm(sp.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = if (sp.pos == "aux") "verb" else sp.pos,
                    ),
            )
        )
    }

    private fun buildClosedTe(
        raw: String,
        norm: String,
        rom: String,
        sp: TeClosedSpec,
    ): UniversalEntry {
        val cl = enrichCardsTe(cardsForIds(sp.cardId), sp.pos)
        val unote = firstUsageNote(teLex(norm)).ifEmpty { firstUsageNote(teLex(foldTe(sp.lemma))) }
        val fd =
            when (sp.lemma) {
                "మనం" -> mapOf("clusivity" to "incl")
                "మేము" -> mapOf("clusivity" to "excl")
                else -> emptyMap()
            }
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
                features = fd,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun buildDirectLexTe(raw: String, romAuto: String, row: GrammarLexRow): UniversalEntry {
        val cards = enrichCardsTe(emptyList(), row.pos)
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
                paradigm = if (row.pos == "verb") teParadigm(row.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = row.usageNotes, extraNote = row.preferredNote),
            )
        )
    }

    private fun buildInflTe(raw: String, romAuto: String, infl: GrammarInflRow): UniversalEntry {
        val lemRows = teLex(foldTe(infl.lemma))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(infl.lemma)
        val unote = base?.usageNotes.orEmpty()
        val cards = enrichCardsTe(emptyList(), infl.pos)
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
                paradigm = if (infl.pos == "verb") teParadigm(infl.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun restoreTeNounStem(st: String): Pair<GrammarLexRow, Boolean>? {
        IRREG_OBLIQUE_TE[st]?.let { irr ->
            val lx = teLex(foldTe(irr.lemma))
            val harm = st.startsWith("మనుషు") || st.endsWith("ి")
            val row =
                lx.firstOrNull()
                    ?: GrammarLexRow(
                        surf = irr.lemma,
                        reading = romanizeTe(irr.lemma),
                        pos = irr.pos,
                        subpos = "",
                        lemma = irr.lemma,
                        shortGloss = irr.gloss,
                        senses = irr.gloss,
                        etymo = "",
                        example = "",
                        register = "",
                        extraJson = "{}",
                        freqRank = 400,
                        usageNotes = "",
                    )
            return row to harm
        }
        for ((cand, harm) in buildTeNounCandidates(st)) {
            val hit = teLex(foldTe(cand)).firstOrNull { it.pos in NOUN_STEM_POS }
            if (hit != null) return hit to harm
        }
        return null
    }

    private fun buildTeNounCandidates(st: String): List<Pair<String, Boolean>> {
        val cands = mutableListOf(st to false)
        if (st.endsWith("ం") && st.length >= 2) cands += (st.dropLast(1) + "ము") to false
        if (st.endsWith("ాని") && st.length >= 4) {
            cands += (st.dropLast(3) + "ం") to true
            cands += (st.dropLast(3) + "ము") to true
        }
        if (st.endsWith("ాన్") && st.length >= 4) {
            cands += (st.dropLast(3) + "ం") to true
            cands += (st.dropLast(3) + "ము") to true
        }
        if (st.endsWith("ా") && st.length >= 3) {
            cands += (st.dropLast(1) + "ం") to false
            cands += (st.dropLast(1) + "ము") to false
        }
        if (st.endsWith("డి") && st.length >= 3) cands += (st.dropLast(2) + "డు") to true
        if (st.endsWith("ని") && st.length >= 3) cands += (st.dropLast(2) + "ను") to true
        if (st.endsWith("య") && st.length >= 3) cands += (st.dropLast(1) + "యి") to false
        if (st.endsWith("ు") && st.length >= 3) {
            val baseU = st.dropLast(1)
            cands += (st + "డు") to false
            cands += (baseU + "ి") to true
            if ('ు' in baseU) cands += (baseU.replace('ు', 'ి') + "ి") to true
        }
        cands += (st + "ు") to false
        cands += (st + "ము") to false
        cands += (st + "డు") to false
        return cands
    }

    private fun findTeVerbLemma(st: String): GrammarLexRow? {
        val cands = mutableListOf(st, "${st}ు", "${st}చు", "${st}యు")
        if (st.endsWith("స్") && st.length >= 3) {
            val b = st.dropLast(2)
            cands += listOf("${b}యు", "${b}చు", "${b}ు")
        }
        if (st.endsWith("శ") && st.length >= 2) {
            val b = st.dropLast(1)
            cands += listOf("${b}యు", "${b}చు")
        }
        if (st.endsWith("చ") && st.length >= 2) {
            val b = st.dropLast(1)
            cands += listOf("${b}చు", "${b}యు")
        }
        if (st.endsWith("్") && st.length >= 2) {
            val b = st.dropLast(1)
            cands += listOf("${b}ు", "${b}చు")
        }
        for (c in cands) {
            val hit = teLex(foldTe(c)).firstOrNull { it.pos == "verb" || it.pos == "aux" }
            if (hit != null) return hit
        }
        return null
    }

    private fun isKnownCliticHost(restore: String): Boolean =
        restore in CLOSED_TE ||
            restore in IRREG_VERBS_TE ||
            restore in FUSED_PRON_TE ||
            teLex(restore).isNotEmpty() ||
            INFLECTED_TAILS_TE.any(restore::endsWith)

    private fun peelTeluguMorphology(raw: String, norm: String, rom: String): UniversalEntry? {
        val trailMorphs = mutableListOf<MorphemePiece>()
        val trailCards = mutableListOf<String>()
        val feats = LinkedHashMap<String, String>()

        var work = stripAndiClitic(norm, trailMorphs, trailCards, feats)
        peelGaruHonorific(raw, work, rom, trailMorphs, trailCards, feats)?.let {
            return it
        }
        work = stripOuterVowelClitic(work, trailMorphs, trailCards, feats)
        if (trailMorphs.isNotEmpty()) {
            resolveCliticStemTe(raw, work, rom, trailMorphs, trailCards, feats)?.let {
                return it
            }
        }
        peelNominalChainTe(raw, work, rom, trailMorphs, trailCards, feats)?.let {
            return it
        }
        return peelVerbChainTe(raw, work, rom, trailMorphs, trailCards, feats)
    }

    private fun stripAndiClitic(
        norm: String,
        trailMorphs: MutableList<MorphemePiece>,
        trailCards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): String {
        for (andiSuf in ANDI_SUFS) {
            if (!norm.endsWith(andiSuf) || norm.length < 4) continue
            val stemA = norm.dropLast(andiSuf.length)
            for (restore in listOf("${stemA}ు", "${stemA}ి", stemA)) {
                if (isKnownCliticHost(restore)) {
                    trailMorphs.add(
                        0,
                        MorphemePiece("అండీ", "polite addressee clitic", "polite_clitic"),
                    )
                    trailCards += "te:polite:garu_andi"
                    feats["polite"] = "miru"
                    return restore
                }
            }
        }
        return norm
    }

    private fun peelGaruHonorific(
        raw: String,
        work: String,
        rom: String,
        trailMorphs: List<MorphemePiece>,
        trailCards: List<String>,
        feats: Map<String, String>,
    ): UniversalEntry? {
        for (gr in GARU_RULES_TE) {
            if (!work.endsWith(gr.suffix) || work.length <= gr.suffix.length + 1) continue
            val nm = work.dropLast(gr.suffix.length)
            val lxN = teLex(nm).firstOrNull()
            val bPos = lxN?.pos ?: "propn"
            val bGl = lxN?.shortGloss ?: capitalizeFirst(romanizeTe(nm))
            val bLem = lxN?.lemma ?: nm
            val cl = cardsForIds(listOf("te:polite:garu_andi") + trailCards)
            val mList =
                mutableListOf(
                    MorphemePiece(nm, bGl, bPos),
                    MorphemePiece("గారు", "honorific title", "honorific"),
                )
            if (gr.caseTag != "nom") {
                mList += MorphemePiece(gr.suffix.drop(3), gr.caseTag, "case")
            }
            mList += trailMorphs
            val mergedFeats = LinkedHashMap<String, String>()
            mergedFeats["polite"] = "garu"
            mergedFeats["case"] = gr.caseTag
            mergedFeats.putAll(feats)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = bLem,
                    pos = bPos,
                    shortGloss = "$bGl (hon.)".take(18),
                    senses = listOf("$bLem + Telugu honorific suffix -గారు (${gr.label})"),
                    cards = cl,
                    reading = rom,
                    subpos = gr.label,
                    morphemes = mList,
                    features = mergedFeats,
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "-గారు triggers respectful plural verb agreement (-ఆరు/-ఉన్నారు)!",
                            extraConcepts = listOf("te:garu_andi_politeness"),
                        ),
                )
            )
        }
        return null
    }

    private fun stripOuterVowelClitic(
        work: String,
        trailMorphs: MutableList<MorphemePiece>,
        trailCards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): String {
        for (rule in OUTER_CLITICS_TE) {
            if (!work.endsWith(rule.suffix) || work.length < 3 + rule.suffix.length) continue
            val stV = work.dropLast(rule.suffix.length)
            val candidates =
                if (rule.suffix == "నా") listOf(stV) else listOf("${stV}ు", "${stV}ి", stV)
            for (restore in candidates) {
                if (isKnownCliticHost(restore)) {
                    trailMorphs.add(0, MorphemePiece(rule.display, rule.gloss, rule.role))
                    trailCards += rule.cardId
                    if (rule.role == "q_clitic") feats["q"] = "yes"
                    return restore
                }
            }
        }
        return work
    }

    private fun resolveCliticStemTe(
        raw: String,
        work: String,
        rom: String,
        trailMorphs: List<MorphemePiece>,
        trailCards: List<String>,
        feats: Map<String, String>,
    ): UniversalEntry? {
        CLOSED_TE[work]?.let { sp ->
            val cl = cardsForIds(listOf(sp.cardId) + trailCards)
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
                    morphemes = listOf(MorphemePiece(work, sp.gloss, sp.pos)) + trailMorphs,
                    features = LinkedHashMap(feats),
                    meta = V2NotesConcepts(extraConcepts = listOf("core:clitic")),
                )
            )
        }
        IRREG_VERBS_TE[work]?.let { sp ->
            val cl = cardsForIds(listOf(sp.cardId) + trailCards)
            val mergedFeats = LinkedHashMap(sp.features)
            mergedFeats.putAll(feats)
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
                    morphemes = listOf(MorphemePiece(work, sp.gloss, sp.pos)) + trailMorphs,
                    features = mergedFeats,
                    paradigm = teParadigm(sp.lemma),
                    meta = V2NotesConcepts(extraConcepts = listOf("core:clitic")),
                )
            )
        }
        return null
    }

    private data class TeNominalSplit(
        val stem: String,
        val caseM: MorphemePiece?,
        val plM: MorphemePiece?,
        val hasHarm: Boolean,
    )

    private fun stripTeCaseAndPlural(
        work: String,
        trailCards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): TeNominalSplit {
        var cur = work
        var caseM: MorphemePiece? = null
        var hasHarm = false

        for (cs in CASE_SUFFIXES_TE) {
            if (!cur.endsWith(cs.suffix) || cur.length <= cs.suffix.length + 1) continue
            val stC = cur.dropLast(cs.suffix.length)
            if (stC.endsWith("ల") || restoreTeNounStem(stC) != null) {
                cur = stC
                caseM = MorphemePiece(cs.suffix, cs.gloss, "case")
                feats["case"] = cs.caseTag
                if (cs.suffix == "కి" || cs.suffix == "ని") {
                    hasHarm = true
                    feats["harmony"] = "front_i"
                } else if (cs.suffix == "కు" || cs.suffix == "ను") {
                    feats["harmony"] = "back_u"
                }
                trailCards.add(0, cs.cardId)
                break
            }
        }
        return stripTePlural(cur, caseM, hasHarm, trailCards, feats)
    }

    private fun stripTePlural(
        curIn: String,
        caseM: MorphemePiece?,
        hasHarmIn: Boolean,
        trailCards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): TeNominalSplit {
        var cur = curIn
        var plM: MorphemePiece? = null
        var hasHarm = hasHarmIn

        if (cur == "ఇళ్ళు") {
            plM = MorphemePiece("లు", "plural (-లు → -ళ్ళు)", "plural")
            feats["num"] = "pl"
            cur = "ఇంటి"
        } else if (cur.endsWith("లు") && cur.length >= 3 && caseM == null) {
            val stP = cur.dropLast(2)
            val resP = restoreTeNounStem(stP)
            if (resP != null) {
                cur = stP
                plM = MorphemePiece("లు", "plural (-లు)", "plural")
                feats["num"] = "pl"
                if (resP.second) {
                    hasHarm = true
                    feats["harmony"] = "u_plural"
                    trailCards.add(0, "te:harmony:vowels")
                } else {
                    trailCards.add(0, "te:pos:noun")
                }
            }
        } else if (cur.endsWith("ల") && cur.length >= 3 && caseM != null) {
            val stP = cur.dropLast(1)
            if (restoreTeNounStem(stP) != null) {
                cur = stP
                plM = MorphemePiece("ల", "plural oblique (-ల-)", "plural")
                feats["num"] = "pl"
            }
        }
        return TeNominalSplit(cur, caseM, plM, hasHarm)
    }

    private fun peelNominalChainTe(
        raw: String,
        work: String,
        rom: String,
        trailMorphs: List<MorphemePiece>,
        trailCards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): UniversalEntry? {
        val split = stripTeCaseAndPlural(work, trailCards, feats)
        if (split.caseM == null && split.plM == null && trailMorphs.isEmpty()) return null
        val (baseN, stemHarm) = restoreTeNounStem(split.stem) ?: return null
        var hasHarm = split.hasHarm
        if (stemHarm) {
            hasHarm = true
            if ("harmony" !in feats) feats["harmony"] = "vowel_harmony"
            trailCards.add(0, "te:harmony:vowels")
        }
        val mList = buildList {
            add(MorphemePiece(baseN.surf, baseN.shortGloss, baseN.pos))
            split.plM?.let(::add)
            split.caseM?.let(::add)
            addAll(trailMorphs)
        }
        val cl = enrichCardsTe(cardsForIds(trailCards), baseN.pos)
        val subS = listOfNotNull(split.plM?.gloss, split.caseM?.gloss).joinToString(" + ")
        val extraC = listOf(if (hasHarm) "te:vowel_harmony" else "te:case_postpositions_oblique")
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = baseN.lemma,
                pos = baseN.pos,
                shortGloss = baseN.shortGloss,
                senses = splitSenses(baseN.senses, 3),
                cards = cl,
                reading = rom,
                subpos = subS,
                morphemes = mList,
                features = LinkedHashMap(feats),
                meta =
                    V2NotesConcepts(
                        usageNotes = baseN.usageNotes,
                        extraNote = baseN.usageNotes,
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun peelVerbChainTe(
        raw: String,
        work: String,
        rom: String,
        trailMorphs: List<MorphemePiece>,
        trailCards: List<String>,
        feats: Map<String, String>,
    ): UniversalEntry? {
        for (rule in VERB_ENDINGS_TE) {
            if (!work.endsWith(rule.suffix) || work.length <= rule.suffix.length) continue
            val vLem = findTeVerbLemma(work.dropLast(rule.suffix.length)) ?: continue
            val cl = enrichCardsTe(cardsForIds(listOf(rule.cardId) + trailCards), "verb")
            val mergedFeats = LinkedHashMap(rule.features)
            mergedFeats.putAll(feats)
            val morphs =
                listOf(
                    MorphemePiece(vLem.surf, vLem.shortGloss, "verb_stem"),
                    MorphemePiece(rule.suffix, rule.label, "ending"),
                ) + trailMorphs
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = vLem.lemma,
                    pos = "verb",
                    shortGloss = vLem.shortGloss,
                    senses = splitSenses(vLem.senses, 3),
                    cards = cl,
                    reading = rom,
                    subpos = rule.label,
                    morphemes = morphs,
                    features = mergedFeats,
                    paradigm = teParadigm(vLem.lemma),
                    meta =
                        V2NotesConcepts(
                            usageNotes = vLem.usageNotes,
                            extraNote = vLem.usageNotes,
                            extraConcepts = listOf("te:tense_aspect_png"),
                        ),
                )
            )
        }
        return null
    }

    companion object {
        private val DIRECT_LEX_POS = setOf("noun", "adj", "adv", "prep", "propn", "num")
        private val NOUN_STEM_POS = setOf("noun", "propn", "num", "pron")
        private val CASE_KEYS = listOf("acc", "dat", "gen", "com")
        private val ANDI_SUFS = listOf("ండీ", "ండి")
    }
}
