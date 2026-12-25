package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.KnGrammarRules.CASE_SUFFIXES_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.CLITICS_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.CLOSED_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.COP_SUFFIXES_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.FUSED_PRON_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.IRREG_VERBS_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.KN_ATTRIBUTION
import co.fallsoft.vipi.immersion.KnGrammarRules.KN_CHAR_RE
import co.fallsoft.vipi.immersion.KnGrammarRules.NUM_RE_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.PLURAL_SUFFIXES_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.PUNCT_RE_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.TOKEN_RE_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.VERB_ENDINGS_KN
import co.fallsoft.vipi.immersion.KnGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.KnGrammarRules.foldKn
import co.fallsoft.vipi.immersion.KnGrammarRules.romanizeKn
import co.fallsoft.vipi.immersion.KnGrammarRules.translateKannadaDigits
import java.io.File
import java.util.Locale

private data class KnPeelState(
    var work: String,
    val trailMorphs: MutableList<MorphemePiece>,
    val trailCards: MutableList<String>,
    val feats: MutableMap<String, String>,
)

/**
 * Offline Kannada (`kn`, ಕನ್ನಡ + ISO-15919) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class KnGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = KN_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("kn", dbFile))

    private fun knLex(norm: String): List<GrammarLexRow> = queryLexIndic(norm, closedFreqCap = 1500)

    private fun knInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces = tokenizeKannada(text)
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
                    val ascii = translateKannadaDigits(piece.raw)
                    tokens +=
                        buildNumberToken(piece, ascii, "kn:pos:propn_num", includeReading = true)
                }
                else -> tokens += resolveKnWordToken(piece, regFlags)
            }
        }
        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldKn(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined = tokJoined)
        val (constructions, hasSpoken) = detectConstructions(tokens, wordIdxs)
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                hasSpoken -> "spoken_bengaluru"
                "ನೀವು" in lemsSeen -> "polite_nivu"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun tokenizeKannada(text: String): List<V2RawPiece> =
        scanStandardChunks(text, TOKEN_RE_KN) { v, st, en ->
            val kind =
                when {
                    PUNCT_RE_KN.matches(v) -> "punct"
                    NUM_RE_KN.matches(v) -> "num_tok"
                    KN_CHAR_RE.containsMatchIn(v) -> "word"
                    else -> "other"
                }
            listOf(V2RawPiece(kind, v, st, en))
        }

    private fun resolveKnWordToken(
        piece: V2RawPiece,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldKn(piece.raw)
        val rm = support.regMarkers[norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val prim = analyzeWord(piece.raw) ?: rm?.let { buildRegFallback(piece.raw, it) }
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
                cards = cardsForIds("kn:polite:chat"),
                reading = romanizeKn(raw),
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

    private fun knParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            out["citation"] = lemma
            if (lemma.endsWith("ು") && lemma.length >= 3) {
                val st = lemma.dropLast(1)
                out["pres_1s"] = "${st}ುತ್ತೇನೆ"
                out["past_1s"] = "${st}ಿದೆ"
                out["fut_lit_1s"] = "${st}ುವೆ"
                out["polite_imp"] = "${st}ಿ"
            }
            out
        }

    private fun enrichCardsKn(initial: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (initial.isNotEmpty()) return initial
        return cardsForIds(FALLBACK_CARDS[pos] ?: "kn:pos:noun")
    }

    private fun restoreKnNounStem(st: String): GrammarLexRow? {
        val cands = mutableListOf(st, "${st}ು", "${st}ೆ", "${st}ಿ")
        if (st.endsWith("್") && st.length >= 3) {
            cands += "${st.dropLast(1)}ು"
            cands += st.dropLast(1)
        }
        for (c in cands) {
            val hit = knLex(foldKn(c)).firstOrNull { it.pos in NOMINAL_POS }
            if (hit != null) return hit
        }
        return null
    }

    private fun findKnVerbLemma(st: String): GrammarLexRow? {
        val cands = mutableListOf(st, "${st}ು", "${st}ಯು")
        if (st.endsWith("್") && st.length >= 2) {
            cands += "${st.dropLast(1)}ು"
            cands += st.dropLast(1)
        }
        for (c in cands) {
            val hit = knLex(foldKn(c)).firstOrNull { it.pos == "verb" || it.pos == "aux" }
            if (hit != null) return hit
        }
        return null
    }

    private fun analyzeWord(raw: String): UniversalEntry? {
        val norm = foldKn(raw)
        val romAuto = romanizeKn(raw)
        FUSED_PRON_KN[norm]?.let {
            return buildFusedPronEntry(raw, romAuto, it)
        }
        IRREG_VERBS_KN[norm]?.let {
            return buildIrregVerbEntry(raw, norm, romAuto, it)
        }
        CLOSED_KN[norm]?.let {
            return buildClosedEntry(raw, norm, romAuto, it)
        }
        val lexAll = knLex(norm)
        val inflAll = knInfl(norm)
        val bestLex = lexAll.firstOrNull()
        val bestInfl = inflAll.firstOrNull()
        if (
            bestLex != null &&
                (bestInfl == null || bestLex.freqRank <= 30000 || bestLex.pos in DIRECT_LEX_POS)
        ) {
            return buildDirectLexEntry(raw, romAuto, bestLex)
        }
        peelKannadaMorphology(raw, norm, romAuto)?.let {
            return it
        }
        return bestInfl?.let { buildInflEntry(raw, romAuto, it) }
    }

    private fun buildFusedPronEntry(
        raw: String,
        rom: String,
        sp: KnFusedPronSpec,
    ): UniversalEntry {
        val cl = cardsForIds(sp.card1, sp.card2)
        val fd = LinkedHashMap<String, String>()
        for (kc in FUSED_CASES) {
            if (kc in sp.subpos) fd["case"] = kc
        }
        if ("hon" in sp.subpos) fd["polite"] = "nivu"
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
                morphemes =
                    listOf(
                        MorphemePiece(sp.stemDisp, sp.lemma, "pron"),
                        MorphemePiece(sp.postpDisp, sp.postpGloss, "case"),
                    ),
                features = fd,
                meta =
                    V2NotesConcepts(
                        extraNote = "Inflected Kannada pronoun of ${sp.lemma} (${sp.subpos}).",
                        extraConcepts =
                            if ("polite" in fd) listOf("kn:nivu_ninu_avaru_politeness")
                            else emptyList(),
                    ),
            )
        )
    }

    private fun buildIrregVerbEntry(
        raw: String,
        norm: String,
        rom: String,
        sp: KnIrregVerbSpec,
    ): UniversalEntry {
        val cl = enrichCardsKn(cardsForIds(sp.cardId), sp.pos)
        val unote = firstUsageNote(knLex(sp.lemma)).ifEmpty { firstUsageNote(knLex(norm)) }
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
                paradigm = if (sp.pos == "verb") knParadigm(sp.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = if (sp.pos == "aux") "verb" else sp.pos,
                    ),
            )
        )
    }

    private fun buildClosedEntry(
        raw: String,
        norm: String,
        rom: String,
        sp: KnClosedSpec,
    ): UniversalEntry {
        val cl = enrichCardsKn(cardsForIds(sp.cardId), sp.pos)
        val unote = firstUsageNote(knLex(norm)).ifEmpty { firstUsageNote(knLex(sp.lemma)) }
        val fd = if (sp.lemma in POLITE_LEMMAS) mapOf("polite" to "nivu") else emptyMap()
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

    private fun buildDirectLexEntry(
        raw: String,
        romAuto: String,
        b: GrammarLexRow,
    ): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses, 3),
                cards = enrichCardsKn(emptyList(), b.pos),
                reading = b.reading.ifEmpty { romAuto },
                subpos = b.subpos,
                morphemes = listOf(MorphemePiece(raw, b.shortGloss, b.pos)),
                paradigm = if (b.pos == "verb") knParadigm(b.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        )

    private fun buildInflEntry(raw: String, romAuto: String, row: GrammarInflRow): UniversalEntry {
        val lemRows = knLex(foldKn(row.lemma))
        val base = lemRows.firstOrNull { it.pos == row.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: row.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(row.lemma)
        val unote = base?.usageNotes.orEmpty()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = enrichCardsKn(emptyList(), row.pos),
                reading = romAuto,
                subpos = row.features.lowercase(Locale.ROOT).replace(';', ' '),
                morphemes = listOf(MorphemePiece(raw, short, row.pos)),
                paradigm = if (row.pos == "verb") knParadigm(row.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun peelKannadaMorphology(raw: String, norm: String, rom: String): UniversalEntry? {
        val st = KnPeelState(norm, mutableListOf(), mutableListOf(), LinkedHashMap())
        peelOuterCliticKn(st)
        if (st.trailMorphs.isNotEmpty()) {
            CLOSED_KN[st.work]?.let { sp ->
                return buildCliticClosedEntry(raw, rom, st, sp)
            }
        }
        peelCopulaAdvKn(raw, rom, st)?.let {
            return it
        }
        peelCasePluralKn(raw, rom, st)?.let {
            return it
        }
        return peelVerbEndingsKn(raw, rom, st)
    }

    private fun peelOuterCliticKn(st: KnPeelState) {
        for (cl in CLITICS_KN) {
            if (!st.work.endsWith(cl.matra) || st.work.length < 4) continue
            val stV = st.work.dropLast(1)
            for (restore in listOf("${stV}ು", "${stV}ೆ", stV)) {
                val known =
                    restore in CLOSED_KN ||
                        restore in IRREG_VERBS_KN ||
                        restore in FUSED_PRON_KN ||
                        knLex(restore).isNotEmpty()
                if (known) {
                    st.work = restore
                    st.trailMorphs.add(0, MorphemePiece(cl.display, cl.gloss, cl.role))
                    st.trailCards += cl.cardId
                    if (cl.role == "q_clitic") st.feats["q"] = "yes"
                    return
                }
            }
        }
    }

    private fun buildCliticClosedEntry(
        raw: String,
        rom: String,
        st: KnPeelState,
        sp: KnClosedSpec,
    ): UniversalEntry {
        val cl = cardsForIds(listOf(sp.cardId) + st.trailCards)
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
                morphemes = listOf(MorphemePiece(st.work, sp.gloss, sp.pos)) + st.trailMorphs,
                features = HashMap(st.feats),
                meta = V2NotesConcepts(extraConcepts = listOf("core:clitic")),
            )
        )
    }

    private fun peelCopulaAdvKn(raw: String, rom: String, st: KnPeelState): UniversalEntry? {
        for (rule in COP_SUFFIXES_KN) {
            if (!st.work.endsWith(rule.suffix) || st.work.length <= rule.suffix.length + 1) continue
            val baseStem =
                st.work.dropLast(rule.suffix.length) + if (rule.suffix == "ದಲ್ಲ") "ದ" else ""
            val bCp = restoreKnNounStem(baseStem) ?: continue
            val outP = if (rule.outPos == "adv") "adv" else bCp.pos
            val cidCp =
                when {
                    outP == "adv" -> "kn:pos:adv"
                    "NOT" in rule.label -> "kn:verb:neg"
                    else -> "kn:tense:nonpast"
                }
            val cl = enrichCardsKn(cardsForIds(listOf(cidCp) + st.trailCards), outP)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = bCp.lemma,
                    pos = outP,
                    shortGloss = bCp.shortGloss,
                    senses = splitSenses(bCp.senses, 3),
                    cards = cl,
                    reading = rom,
                    subpos = rule.label,
                    morphemes =
                        listOf(
                            MorphemePiece(bCp.surf, bCp.shortGloss, bCp.pos),
                            MorphemePiece(rule.display, rule.label, "copula"),
                        ) + st.trailMorphs,
                    features = HashMap(st.feats),
                    meta = V2NotesConcepts(usageNotes = bCp.usageNotes, extraNote = bCp.usageNotes),
                )
            )
        }
        return null
    }

    private fun peelCasePluralKn(raw: String, rom: String, st: KnPeelState): UniversalEntry? {
        var cur = st.work
        var caseM: MorphemePiece? = null
        var plM: MorphemePiece? = null
        for (cr in CASE_SUFFIXES_KN) {
            if (!cur.endsWith(cr.suffix) || cur.length <= cr.suffix.length + 1) continue
            val stC = cur.dropLast(cr.suffix.length)
            if (cr.suffix == "ೇಲಿ" && restoreKnNounStem("${stC}ೆ") != null) {
                cur = "${stC}ೆ"
                caseM = MorphemePiece("ಏಲಿ", cr.gloss, "case")
                st.feats["case"] = "loc"
                st.feats["register"] = "spoken"
                st.trailCards.add(0, cr.cardId)
                break
            }
            if (PL_CASE_STEMS.any(stC::endsWith) || restoreKnNounStem(stC) != null) {
                cur = stC
                caseM = MorphemePiece(cr.suffix, cr.gloss, "case")
                st.feats["case"] = cr.tag
                st.trailCards.add(0, cr.cardId)
                break
            }
        }
        val plRes = peelPluralKn(cur, caseM, st)
        cur = plRes.first
        caseM = plRes.second
        plM = plRes.third
        if (caseM == null && plM == null && st.trailMorphs.isEmpty()) return null
        val baseN = restoreKnNounStem(cur) ?: return null
        val mList = mutableListOf(MorphemePiece(baseN.surf, baseN.shortGloss, baseN.pos))
        if (plM != null) mList += plM
        if (caseM != null) mList += caseM
        mList += st.trailMorphs
        val cl = enrichCardsKn(cardsForIds(st.trailCards), baseN.pos)
        val subS = listOfNotNull(plM, caseM).joinToString(" + ") { it.gloss }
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
                features = HashMap(st.feats),
                meta =
                    V2NotesConcepts(
                        usageNotes = baseN.usageNotes,
                        extraNote = baseN.usageNotes,
                        extraConcepts = listOf("kn:seven_cases_vibhakti"),
                    ),
            )
        )
    }

    private fun peelPluralKn(
        curIn: String,
        caseIn: MorphemePiece?,
        st: KnPeelState,
    ): Triple<String, MorphemePiece?, MorphemePiece?> {
        for (pr in PLURAL_SUFFIXES_KN) {
            if (!curIn.endsWith(pr.suffix) || curIn.length <= pr.suffix.length + 1) continue
            if (
                pr.suffix == "ರ" && caseIn == null && restoreKnNounStem(curIn.dropLast(1)) != null
            ) {
                st.feats["case"] = "gen"
                st.trailCards.add(0, "kn:case:gen_loc")
                return Triple(
                    curIn.dropLast(1),
                    MorphemePiece("ರ", "human gen./pl. (-ರ)", "case"),
                    null,
                )
            }
            val nextCur = curIn.dropLast(pr.suffix.length)
            if (restoreKnNounStem(nextCur) != null) {
                st.feats["num"] = "pl"
                st.trailCards.add(0, "kn:plural:galu_aru")
                return Triple(nextCur, caseIn, MorphemePiece(pr.display, pr.gloss, "plural"))
            }
        }
        return Triple(curIn, caseIn, null)
    }

    private fun peelVerbEndingsKn(raw: String, rom: String, st: KnPeelState): UniversalEntry? {
        for (vr in VERB_ENDINGS_KN) {
            if (!st.work.endsWith(vr.suffix) || st.work.length <= vr.suffix.length) continue
            val vLem = findKnVerbLemma(st.work.dropLast(vr.suffix.length)) ?: continue
            val cl = enrichCardsKn(cardsForIds(listOf(vr.cardId) + st.trailCards), "verb")
            val mergedFeats = LinkedHashMap(vr.features)
            mergedFeats.putAll(st.feats)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = vLem.lemma,
                    pos = "verb",
                    shortGloss = vLem.shortGloss,
                    senses = splitSenses(vLem.senses, 3),
                    cards = cl,
                    reading = rom,
                    subpos = vr.label,
                    morphemes =
                        listOf(
                            MorphemePiece(vLem.surf, vLem.shortGloss, "verb_root"),
                            MorphemePiece(vr.suffix, vr.label, "ending"),
                        ) + st.trailMorphs,
                    features = mergedFeats,
                    paradigm = knParadigm(vLem.lemma),
                    meta =
                        V2NotesConcepts(
                            usageNotes = vLem.usageNotes,
                            extraNote = vLem.usageNotes,
                            extraConcepts = listOf("kn:tense_png_chains"),
                        ),
                )
            )
        }
        return null
    }

    companion object {
        private val FALLBACK_CARDS =
            mapOf(
                "prep" to "kn:case:gen_loc",
                "pron" to "kn:pron:core",
                "det" to "kn:pron:core",
                "conj" to "kn:conj:core",
                "conj_sub" to "kn:conj:core",
                "part" to "kn:part:clitics",
                "adj" to "kn:pos:adj",
                "adv" to "kn:pos:adv",
                "intj" to "kn:pos:adv",
                "propn" to "kn:pos:propn_num",
                "num" to "kn:pos:propn_num",
                "aux" to "kn:verb:modal",
                "verb" to "kn:tense:nonpast",
            )
        private val NOMINAL_POS = setOf("noun", "propn", "num", "pron", "adj")
        private val DIRECT_LEX_POS = setOf("noun", "adj", "adv", "prep", "propn", "num")
        private val FUSED_CASES = listOf("acc", "dat", "gen", "inst")
        private val POLITE_LEMMAS = setOf("ನೀವು", "ಅವರು", "ಇವರು")
        private val PL_CASE_STEMS = listOf("ಗಳ", "ಗಳು", "ರ", "ರು")
    }
}
