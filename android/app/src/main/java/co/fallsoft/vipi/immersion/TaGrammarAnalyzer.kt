package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.TaGrammarRules.CASE_SUFFIXES_TA
import co.fallsoft.vipi.immersion.TaGrammarRules.CLOSED_TA
import co.fallsoft.vipi.immersion.TaGrammarRules.FUSED_PRON_TA
import co.fallsoft.vipi.immersion.TaGrammarRules.IRREG_VERBS_TA
import co.fallsoft.vipi.immersion.TaGrammarRules.NONFIN_ENDINGS_TA
import co.fallsoft.vipi.immersion.TaGrammarRules.NUM_RE_TA
import co.fallsoft.vipi.immersion.TaGrammarRules.PNG_TABLE_TA
import co.fallsoft.vipi.immersion.TaGrammarRules.PUNCT_RE_TA
import co.fallsoft.vipi.immersion.TaGrammarRules.TA_ATTRIBUTION
import co.fallsoft.vipi.immersion.TaGrammarRules.TA_CHAR_RE
import co.fallsoft.vipi.immersion.TaGrammarRules.TENSE_INFIXES_TA
import co.fallsoft.vipi.immersion.TaGrammarRules.TOKEN_RE_TA
import co.fallsoft.vipi.immersion.TaGrammarRules.VALLINAM_DOUBLES
import co.fallsoft.vipi.immersion.TaGrammarRules.VALLINAM_INITIALS
import co.fallsoft.vipi.immersion.TaGrammarRules.foldTa
import co.fallsoft.vipi.immersion.TaGrammarRules.romanizeTa
import co.fallsoft.vipi.immersion.TaGrammarRules.translateTamilDigits
import java.io.File
import java.util.Locale

/**
 * Offline Tamil (`ta`, தமிழ் + ISO-15919) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class TaGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = TA_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("ta", dbFile))

    private data class TaEncliticRule(
        val mat: String,
        val disp: String,
        val gloss: String,
        val role: String,
        val cardId: String,
    )

    private data class TaAdvDerivRule(
        val suf: String,
        val disp: String,
        val label: String,
        val pos: String,
    )

    private data class TaPeelState(
        val raw: String,
        val norm: String,
        val rom: String,
        var work: String,
        val trailMorphs: MutableList<MorphemePiece>,
        val trailCards: MutableList<String>,
        val feats: LinkedHashMap<String, String>,
    )

    private fun taLex(norm: String): List<GrammarLexRow> = queryLexIndic(norm, closedFreqCap = 1500)

    private fun taInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces = tokenizeTamil(text)
        val tokens = ArrayList<UniversalToken>(rawPieces.size)
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        resolveTamilPieces(rawPieces, tokens, regFlags)

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldTa(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined)
        val (constructions, hasSpoken) = detectConstructions(tokens, wordIdxs)
        val regStatus = finalizeTamilRegister(tokens, wordIdxs, hasSpoken, regFlags, constructions)
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun tokenizeTamil(text: String): List<V2RawPiece> =
        scanStandardChunks(text, TOKEN_RE_TA) { v, st, en ->
            val kind =
                when {
                    PUNCT_RE_TA.matches(v) -> "punct"
                    NUM_RE_TA.matches(v) -> "num_tok"
                    TA_CHAR_RE.containsMatchIn(v) -> "word"
                    else -> "other"
                }
            listOf(V2RawPiece(kind, v, st, en))
        }

    private fun resolveTamilPieces(
        rawPieces: List<V2RawPiece>,
        tokens: MutableList<UniversalToken>,
        regFlags: MutableList<UniversalRegisterFlag>,
    ) {
        for (piece in rawPieces) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> {
                    val ascii = translateTamilDigits(piece.raw)
                    tokens +=
                        buildNumberToken(piece, ascii, "ta:pos:propn_num", includeReading = true)
                }
                else -> {
                    val norm = foldTa(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim = analyzeWord(piece.raw) ?: rm?.let { buildRegFallback(piece.raw, it) }
                    tokens +=
                        UniversalToken(
                            kind = "word",
                            raw = piece.raw,
                            startUtf16 = piece.startUtf16,
                            endUtf16 = piece.endUtf16,
                            resolved = prim != null,
                            chatNotes = if (rm != null) listOf(rm.note) else emptyList(),
                            primary = prim,
                        )
                }
            }
        }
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
                cards = cardsForIds("ta:register:pecchu"),
                reading = if (raw.length <= 128) romanizeTa(raw) else "",
                subpos = vLow,
                morphemes = listOf(MorphemePiece(raw, short, "chat")),
                features = mapOf("register" to "spoken"),
                meta =
                    V2NotesConcepts(
                        extraNote = rm.note,
                        extraConcepts = listOf("core:register", "ta:pecchu_vs_centamil"),
                    ),
            )
        )
    }

    private fun taParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            mapOf(
                "root" to lemma,
                "polite_imp" to if (lemma.endsWith("உ")) "${lemma}ங்கள்" else "${lemma}ுங்கள்",
            )
        }

    private fun enrichCardsTa(initial: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (initial.isNotEmpty()) return initial
        return cardsForIds(FALLBACK_CARDS[pos] ?: "ta:pos:noun")
    }

    private fun restoreTaNounStem(st: String): GrammarLexRow? {
        val cands = mutableListOf(st)
        for ((suf, minLen, drop, add) in NOUN_STEM_TRANSFORMS) {
            if (st.endsWith(suf) && st.length >= minLen) cands += st.dropLast(drop) + add
        }
        if (st.endsWith("ின") && st.length >= 4) {
            cands += st.dropLast(2) + "ு"
            cands += st.dropLast(2)
        }
        cands += "${st}ு"
        cands += "${st}்"
        for (c in cands) {
            val hit = taLex(foldTa(c)).firstOrNull { it.pos in NOMINAL_POS }
            if (hit != null) return hit
        }
        return null
    }

    private fun findTaVerbRoot(st: String): GrammarLexRow? {
        val cands = mutableListOf(st, "${st}ு", "${st}்")
        if (st.endsWith("்") && st.length >= 3) {
            cands += st.dropLast(1) + "ு"
            cands += st.dropLast(1)
        }
        if (st.length >= 4 && VERB_GEMINATE_TAILS.any(st::endsWith)) {
            cands += st.dropLast(3) + "்"
        }
        if (st.length >= 3 && (st.endsWith("ய்") || st.endsWith("வ்"))) {
            cands += st.dropLast(2)
        }
        if (st.endsWith("க்க") && st.length >= 4) cands += st.dropLast(3)
        if (st.endsWith("க") && st.length >= 3) {
            val d1 = st.dropLast(1)
            cands += d1
            cands += "${d1}ு"
            cands += "${d1}்"
        }
        for (c in cands) {
            val hit = taLex(foldTa(c)).firstOrNull { it.pos == "verb" || it.pos == "aux" }
            if (hit != null) return hit
        }
        return null
    }

    private fun analyzeWord(raw: String): UniversalEntry? {
        val norm = foldTa(raw)
        if (norm.isEmpty()) return null
        val romAuto = if (raw.length <= 128) romanizeTa(raw) else ""

        analyzeFusedIrregOrClosedTa(raw, norm, romAuto)?.let {
            return it
        }
        val lexAll = taLex(norm)
        val inflAll = taInfl(norm)
        val bestLex = lexAll.firstOrNull()
        val bestInfl = inflAll.firstOrNull()
        if (
            bestLex != null &&
                (bestInfl == null || bestLex.freqRank <= 30000 || bestLex.pos in PREFER_LEX_POS)
        ) {
            return buildDirectLexTa(raw, romAuto, bestLex)
        }
        if (norm.length <= 64) {
            peelTamilMorphology(raw, norm, romAuto)?.let {
                return it
            }
        }
        return bestInfl?.let { buildFromInflTa(raw, romAuto, it) }
    }

    private fun analyzeFusedIrregOrClosedTa(
        raw: String,
        norm: String,
        romAuto: String,
    ): UniversalEntry? {
        FUSED_PRON_TA[norm]?.let { sp ->
            val fd = LinkedHashMap<String, String>()
            for (kc in CASE_KEYS_IN_SUB) {
                if (kc in sp.subpos) fd["case"] = kc
            }
            if ("incl" in sp.subpos) fd["clusivity"] = "incl"
            else if ("excl" in sp.subpos) fd["clusivity"] = "excl"
            if ("spoken" in sp.subpos) fd["register"] = "spoken"
            val morphs =
                mutableListOf(MorphemePiece(sp.stemDisp, sp.lemma, "pron")).apply {
                    if (sp.caseDisp != "∅") add(MorphemePiece(sp.caseDisp, sp.caseGloss, "case"))
                }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} (${sp.lemma})"),
                    cards = cardsForIds(sp.card1, sp.card2),
                    reading = romAuto,
                    subpos = sp.subpos,
                    morphemes = morphs,
                    features = fd,
                    meta =
                        V2NotesConcepts(
                            extraNote = "Inflected Tamil pronoun of ${sp.lemma} (${sp.subpos}).",
                            extraConcepts =
                                if ("clusivity" in fd) listOf("ta:inclusive_vs_exclusive_we")
                                else emptyList(),
                        ),
                )
            )
        }
        IRREG_VERBS_TA[norm]?.let { sp ->
            val cards = enrichCardsTa(cardsForIds(sp.cardId), sp.pos)
            val unote = firstUsageNote(taLex(sp.lemma)).ifEmpty { firstUsageNote(taLex(norm)) }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} (${sp.lemma})"),
                    cards = cards,
                    reading = romAuto,
                    subpos = sp.subpos,
                    morphemes = listOf(MorphemePiece(raw, sp.gloss, sp.pos)),
                    features = sp.features,
                    paradigm = if (sp.pos == "verb") taParadigm(sp.lemma) else emptyMap(),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            conceptPos = if (sp.pos == "aux") "verb" else sp.pos,
                            extraConcepts =
                                if (sp.features["register"] == "spoken")
                                    listOf("ta:pecchu_vs_centamil")
                                else emptyList(),
                        ),
                )
            )
        }
        return analyzeClosedTa(raw, norm, romAuto)
    }

    private fun analyzeClosedTa(raw: String, norm: String, romAuto: String): UniversalEntry? {
        val sp = CLOSED_TA[norm] ?: return null
        val cards = enrichCardsTa(cardsForIds(sp.cardId), sp.pos)
        val unote = firstUsageNote(taLex(norm)).ifEmpty { firstUsageNote(taLex(sp.lemma)) }
        val fd = LinkedHashMap<String, String>()
        if (sp.lemma == "நாம்") fd["clusivity"] = "incl"
        else if (sp.lemma == "நாங்கள்") fd["clusivity"] = "excl"
        if ("spoken" in sp.subpos) fd["register"] = "spoken"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = sp.lemma,
                pos = sp.pos,
                shortGloss = sp.gloss,
                senses = listOf("${sp.gloss} (${sp.lemma})"),
                cards = cards,
                reading = romAuto,
                subpos = sp.subpos,
                morphemes = listOf(MorphemePiece(raw, sp.gloss, sp.pos)),
                features = fd,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun buildDirectLexTa(
        raw: String,
        romAuto: String,
        row: GrammarLexRow,
    ): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses, 3),
                cards = enrichCardsTa(emptyList(), row.pos),
                reading = row.reading.ifEmpty { romAuto },
                subpos = row.subpos,
                morphemes = listOf(MorphemePiece(raw, row.shortGloss, row.pos)),
                paradigm = if (row.pos == "verb") taParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                    ),
            )
        )

    private fun buildFromInflTa(
        raw: String,
        romAuto: String,
        infl: GrammarInflRow,
    ): UniversalEntry {
        val lemRows = taLex(foldTa(infl.lemma))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(infl.lemma)
        val unote = base?.usageNotes.orEmpty()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = infl.lemma,
                pos = infl.pos,
                shortGloss = short,
                senses = senses,
                cards = enrichCardsTa(emptyList(), infl.pos),
                reading = romAuto,
                subpos = infl.features.lowercase(Locale.ROOT).replace(';', ' '),
                morphemes = listOf(MorphemePiece(raw, short, infl.pos)),
                paradigm = if (infl.pos == "verb") taParadigm(infl.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun peelTamilMorphology(raw: String, norm: String, rom: String): UniversalEntry? {
        val st =
            TaPeelState(raw, norm, rom, norm, mutableListOf(), mutableListOf(), LinkedHashMap())
        peelVallinamSandhiTa(st)?.let {
            return it
        }
        peelOuterEncliticTa(st)?.let {
            return it
        }
        peelAdverbialDerivTa(st)?.let {
            return it
        }
        peelCaseAndPluralTa(st)?.let {
            return it
        }
        peelTensePngTa(st)?.let {
            return it
        }
        return peelNonfinTa(st)
    }

    private fun peelVallinamSandhiTa(st: TaPeelState): UniversalEntry? {
        for (vd in VALLINAM_DOUBLES) {
            if (st.work.endsWith(vd) && st.work.length >= 4) {
                val withoutV = st.work.dropLast(2)
                if (withoutV.last() != '்') {
                    st.work = withoutV
                    st.trailMorphs += MorphemePiece(vd, "vallinam sandhi doubling", "sandhi")
                    st.trailCards += "ta:sandhi:vallinam"
                    st.feats["sandhi"] = vd
                    break
                }
            }
        }
        if (st.trailMorphs.isEmpty()) return null
        CLOSED_TA[st.work]?.let { sp ->
            val cards = cardsForIds("ta:sandhi:vallinam", sp.cardId)
            return buildEntry(
                V2EntrySpec(
                    surface = st.raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} + vallinam sandhi ${st.trailMorphs[0].form}"),
                    cards = cards,
                    reading = st.rom,
                    subpos = "${sp.subpos} + sandhi",
                    morphemes = listOf(MorphemePiece(st.work, sp.gloss, sp.pos)) + st.trailMorphs,
                    features = HashMap(st.feats),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Written Tamil doubles क्/च्/त्/प् across tight word boundaries.",
                            extraConcepts = listOf("ta:vallinam_sandhi_doubling"),
                        ),
                )
            )
        }
        FUSED_PRON_TA[st.work]?.let { sp ->
            return buildEntry(
                V2EntrySpec(
                    surface = st.raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} + vallinam sandhi"),
                    cards = cardsForIds("ta:sandhi:vallinam", sp.card1, sp.card2),
                    reading = st.rom,
                    subpos = sp.subpos,
                    morphemes =
                        listOf(
                            MorphemePiece(sp.stemDisp, sp.lemma, "pron"),
                            MorphemePiece(sp.caseDisp, sp.caseGloss, "case"),
                        ) + st.trailMorphs,
                    features = HashMap(st.feats),
                    meta = V2NotesConcepts(extraConcepts = listOf("ta:vallinam_sandhi_doubling")),
                )
            )
        }
        IRREG_VERBS_TA[st.work]?.let { sp ->
            val merged = LinkedHashMap(sp.features).apply { putAll(st.feats) }
            return buildEntry(
                V2EntrySpec(
                    surface = st.raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} + vallinam sandhi"),
                    cards = cardsForIds("ta:sandhi:vallinam", sp.cardId),
                    reading = st.rom,
                    subpos = sp.subpos,
                    morphemes = listOf(MorphemePiece(st.work, sp.gloss, sp.pos)) + st.trailMorphs,
                    features = merged,
                    paradigm = taParadigm(sp.lemma),
                    meta = V2NotesConcepts(extraConcepts = listOf("ta:vallinam_sandhi_doubling")),
                )
            )
        }
        return null
    }

    private fun peelOuterEncliticTa(st: TaPeelState): UniversalEntry? {
        for (enc in ENCLITICS_TA) {
            if (!st.work.endsWith(enc.mat) || st.work.length <= enc.mat.length + 1) continue
            val candE = st.work.dropLast(enc.mat.length)
            var matched = false
            for (restore in listOf(candE, "${candE}ு", "${candE}்")) {
                if (
                    restore in CLOSED_TA ||
                        restore in FUSED_PRON_TA ||
                        restore in IRREG_VERBS_TA ||
                        taLex(restore).isNotEmpty()
                ) {
                    st.work = restore
                    st.trailMorphs.add(0, MorphemePiece(enc.disp, enc.gloss, enc.role))
                    st.trailCards += enc.cardId
                    if (enc.role == "q_clitic") {
                        st.feats["q"] = "yes"
                    } else if (enc.role == "polite_clitic") {
                        st.feats["polite"] = "ningal"
                        st.feats["register"] = "spoken"
                    }
                    matched = true
                    break
                }
            }
            if (matched) break
        }
        if (st.trailMorphs.isEmpty()) return null
        val sp = CLOSED_TA[st.work] ?: return null
        return buildEntry(
            V2EntrySpec(
                surface = st.raw,
                lemma = sp.lemma,
                pos = sp.pos,
                shortGloss = sp.gloss,
                senses = listOf("${sp.gloss} (${sp.lemma})"),
                cards = cardsForIds(listOf(sp.cardId) + st.trailCards),
                reading = st.rom,
                subpos = sp.subpos,
                morphemes = listOf(MorphemePiece(st.work, sp.gloss, sp.pos)) + st.trailMorphs,
                features = HashMap(st.feats),
                meta = V2NotesConcepts(extraConcepts = listOf("core:clitic")),
            )
        )
    }

    private fun peelAdverbialDerivTa(st: TaPeelState): UniversalEntry? {
        for (rule in ADV_DERIV_TA) {
            if (!st.work.endsWith(rule.suf) || st.work.length <= rule.suf.length + 1) continue
            val bAdv = restoreTaNounStem(st.work.dropLast(rule.suf.length)) ?: continue
            val cards = enrichCardsTa(cardsForIds(listOf("ta:pos:adv") + st.trailCards), rule.pos)
            return buildEntry(
                V2EntrySpec(
                    surface = st.raw,
                    lemma = bAdv.lemma,
                    pos = rule.pos,
                    shortGloss = bAdv.shortGloss,
                    senses = splitSenses(bAdv.senses, 3),
                    cards = cards,
                    reading = st.rom,
                    subpos = rule.label,
                    morphemes =
                        listOf(
                            MorphemePiece(bAdv.surf, bAdv.shortGloss, bAdv.pos),
                            MorphemePiece(rule.disp, rule.label, "deriv"),
                        ) + st.trailMorphs,
                    features = HashMap(st.feats),
                    meta =
                        V2NotesConcepts(usageNotes = bAdv.usageNotes, extraNote = bAdv.usageNotes),
                )
            )
        }
        return null
    }

    private fun peelCaseAndPluralTa(st: TaPeelState): UniversalEntry? {
        var cur = st.work
        var caseM: MorphemePiece? = null
        var plM: MorphemePiece? = null

        for (cs in CASE_SUFFIXES_TA) {
            if (!cur.endsWith(cs.mat) || cur.length <= cs.mat.length + 1) continue
            val stC = cur.dropLast(cs.mat.length)
            if (PL_STEM_TAILS.any(stC::endsWith) || restoreTaNounStem(stC) != null) {
                cur = stC
                caseM = MorphemePiece(cs.disp, cs.gloss, "case")
                st.feats["case"] = cs.tag
                if (cs.mat == "ல") st.feats["register"] = "spoken"
                st.trailCards.add(0, cs.cardId)
                break
            }
        }
        for ((plSuf, repl) in PLURAL_RULES_TA) {
            if (!cur.endsWith(plSuf) || cur.length <= plSuf.length + 1) continue
            val candP = cur.dropLast(plSuf.length) + repl
            if (restoreTaNounStem(candP) != null) {
                cur = candP
                plM = MorphemePiece("கள்", "plural (-கள்)", "plural")
                st.feats["num"] = "pl"
                st.trailCards.add(0, "ta:pos:noun")
                break
            }
        }
        if (caseM == null && plM == null && st.trailMorphs.isEmpty()) return null
        val baseN = restoreTaNounStem(cur) ?: return null
        val morphs = mutableListOf(MorphemePiece(baseN.surf, baseN.shortGloss, baseN.pos))
        if (plM != null) morphs += plM
        if (caseM != null) morphs += caseM
        morphs += st.trailMorphs
        val cards = enrichCardsTa(cardsForIds(st.trailCards), baseN.pos)
        val subS = listOfNotNull(plM?.gloss, caseM?.gloss).joinToString(" + ")
        return buildEntry(
            V2EntrySpec(
                surface = st.raw,
                lemma = baseN.lemma,
                pos = baseN.pos,
                shortGloss = baseN.shortGloss,
                senses = splitSenses(baseN.senses, 3),
                cards = cards,
                reading = st.rom,
                subpos = subS,
                morphemes = morphs,
                features = HashMap(st.feats),
                meta =
                    V2NotesConcepts(
                        usageNotes = baseN.usageNotes,
                        extraNote = baseN.usageNotes,
                        extraConcepts = listOf("ta:eight_cases_oblique"),
                    ),
            )
        )
    }

    private fun peelTensePngTa(st: TaPeelState): UniversalEntry? {
        for (png in PNG_TABLE_TA) {
            if (!st.work.endsWith(png.suffix) || st.work.length <= png.suffix.length + 1) continue
            val rem = st.work.dropLast(png.suffix.length)
            for (ti in TENSE_INFIXES_TA) {
                if (!rem.endsWith(ti.infix) || rem.length <= ti.infix.length) continue
                val vRoot = findTaVerbRoot(rem.dropLast(ti.infix.length)) ?: continue
                val mergedF =
                    LinkedHashMap<String, String>().apply {
                        putAll(ti.features)
                        putAll(png.features)
                        putAll(st.feats)
                    }
                val cidUse =
                    if (mergedF["register"] == "spoken") "ta:register:pecchu" else ti.cardId
                val cards = enrichCardsTa(cardsForIds(listOf(cidUse) + st.trailCards), "verb")
                return buildEntry(
                    V2EntrySpec(
                        surface = st.raw,
                        lemma = vRoot.lemma,
                        pos = "verb",
                        shortGloss = vRoot.shortGloss,
                        senses = splitSenses(vRoot.senses, 3),
                        cards = cards,
                        reading = st.rom,
                        subpos = "${ti.label} + ${png.label}",
                        morphemes =
                            listOf(
                                MorphemePiece(vRoot.surf, vRoot.shortGloss, "verb_root"),
                                MorphemePiece(ti.disp, ti.label, "tense_infix"),
                                MorphemePiece(png.suffix, png.label, "png_suffix"),
                            ) + st.trailMorphs,
                        features = mergedF,
                        paradigm = taParadigm(vRoot.lemma),
                        meta =
                            V2NotesConcepts(
                                usageNotes = vRoot.usageNotes,
                                extraNote = vRoot.usageNotes,
                                extraConcepts = listOf("ta:tense_png_chains"),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun peelNonfinTa(st: TaPeelState): UniversalEntry? {
        for (rule in NONFIN_ENDINGS_TA) {
            if (!st.work.endsWith(rule.suffix) || st.work.length <= rule.suffix.length + 1) continue
            val vRoot = findTaVerbRoot(st.work.dropLast(rule.suffix.length)) ?: continue
            val cards = enrichCardsTa(cardsForIds(listOf(rule.cardId) + st.trailCards), "verb")
            val mergedF = LinkedHashMap(rule.features).apply { putAll(st.feats) }
            return buildEntry(
                V2EntrySpec(
                    surface = st.raw,
                    lemma = vRoot.lemma,
                    pos = "verb",
                    shortGloss = vRoot.shortGloss,
                    senses = splitSenses(vRoot.senses, 3),
                    cards = cards,
                    reading = st.rom,
                    subpos = rule.label,
                    morphemes =
                        listOf(
                            MorphemePiece(vRoot.surf, vRoot.shortGloss, "verb_root"),
                            MorphemePiece(rule.suffix, rule.label, "ending"),
                        ) + st.trailMorphs,
                    features = mergedF,
                    paradigm = taParadigm(vRoot.lemma),
                    meta =
                        V2NotesConcepts(
                            usageNotes = vRoot.usageNotes,
                            extraNote = vRoot.usageNotes,
                            extraConcepts = listOf("ta:tense_png_chains"),
                        ),
                )
            )
        }
        return null
    }

    private fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): Pair<MutableList<ClauseBracket>, Boolean> {
        val out = mutableListOf<ClauseBracket>()
        var hasSpoken = false
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary
            val f1 = p1?.features.orEmpty()
            val m1 = p1?.morphemes.orEmpty()
            if (f1["register"] == "spoken") hasSpoken = true

            if (f1["sandhi"] != null || m1.any { it.role == "sandhi" }) {
                val endWi =
                    if (
                        k + 1 < wordIdxs.size &&
                            tokens[wordIdxs[k + 1]].raw.firstOrNull() in VALLINAM_INITIALS
                    ) {
                        wordIdxs[k + 1]
                    } else {
                        wi
                    }
                val surfS =
                    tokens
                        .subList(wi, endWi + 1)
                        .filter { it.kind == "word" }
                        .joinToString(" ") { it.raw }
                out +=
                    ClauseBracket(
                        "vallinam_sandhi_doubling",
                        "க்/ச்/த்/ப் sandhi",
                        "Vallinam stop doubling ($surfS)",
                        surfS,
                        "Hard stop ${f1["sandhi"].orEmpty()} doubles at the end of “${tokens[wi].raw}” before the following क्/च्/त्/प्-initial word.",
                        wi,
                        endWi,
                    )
            }
            if (m1.any { it.role == "case" }) {
                out +=
                    ClauseBracket(
                        "agglutinative_case_chain",
                        "வேற்றுமை case",
                        "Tamil case suffix chain (${tokens[wi].raw})",
                        tokens[wi].raw,
                        "Agglutinative Tamil case ending attached to “${p1?.lemma}”.",
                        wi,
                        wi,
                    )
            }
            if (m1.any { it.role == "tense_infix" }) {
                out +=
                    ClauseBracket(
                        "tense_png_verb_chain",
                        "root+tense+PNG",
                        "Tamil tense-infix + PNG chain (${tokens[wi].raw})",
                        tokens[wi].raw,
                        "Verb root “${p1?.lemma}” + tense infix + person-number-gender suffix.",
                        wi,
                        wi,
                    )
            }
        }
        return out to hasSpoken
    }

    private fun finalizeTamilRegister(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        hasSpoken: Boolean,
        regFlags: List<UniversalRegisterFlag>,
        constructions: MutableList<ClauseBracket>,
    ): String {
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        if ("நாம்" in lemsSeen || "நாங்கள்" in lemsSeen) {
            val isIncl = "நாம்" in lemsSeen
            val which =
                if (isIncl) "நாம் (inclusive ‘you & I’)" else "நாங்கள் (exclusive ‘we, not you’)"
            constructions +=
                ClauseBracket(
                    "inclusive_exclusive_we",
                    "நாம் vs. நாங்கள்",
                    "Clusivity distinction: $which",
                    if (isIncl) "நாம்" else "நாங்கள்",
                    "Tamil distinguishes inclusive நாம் from exclusive நாங்கள் — here using $which.",
                )
        }
        if (hasSpoken) {
            constructions +=
                ClauseBracket(
                    "spoken_pecchu_tamil",
                    "பேச்சுத் தமிழ்",
                    "Spoken Tamil (பேச்சுத் தமிழ்) diglossia",
                    "பேச்சுத் தமிழ்",
                    "Uses conversational Spoken Tamil contractions (-றேன், -ங்க, -ல, இல்ல) rather than formal Literary Centamil.",
                )
        }
        return when {
            regFlags.isNotEmpty() -> "chat_slang_detected"
            hasSpoken -> "spoken_pecchu_tamil"
            "நீங்கள்" in lemsSeen -> "polite_ningal"
            else -> "standard"
        }
    }

    companion object {
        private data class StemTransform(
            val suf: String,
            val minLen: Int,
            val drop: Int,
            val add: String,
        )

        private val NOUN_STEM_TRANSFORMS =
            listOf(
                StemTransform("த்து", 4, 3, "ம்"),
                StemTransform("த்த", 4, 3, "ம்"),
                StemTransform("த்", 4, 2, "ம்"),
                StemTransform("ட்டு", 4, 3, "டு"),
                StemTransform("ட்ட", 4, 3, "டு"),
                StemTransform("ட்", 3, 1, "ு"),
                StemTransform("ற்று", 4, 3, "று"),
                StemTransform("ற்ற", 4, 3, "று"),
                StemTransform("ய்", 3, 2, ""),
                StemTransform("வ்", 3, 2, ""),
                StemTransform("ய", 3, 1, ""),
                StemTransform("வ", 3, 1, ""),
                StemTransform("்", 3, 1, "ு"),
            )
        private val VERB_GEMINATE_TAILS = listOf("ய்ய", "ல்ல", "ண்ண", "ள்ள")
        private val PL_STEM_TAILS = listOf("கள்", "க்கள்", "ங்கள்", "கள", "க்கள", "ங்கள")
        private val PLURAL_RULES_TA =
            listOf(
                "ங்கள்" to "ம்",
                "ங்கள" to "ம்",
                "க்கள்" to "",
                "க்கள" to "",
                "கள்" to "",
                "கள" to "",
            )
        private val ENCLITICS_TA =
            listOf(
                TaEncliticRule("தான்", "தான்", "indeed / only", "focus_clitic", "ta:part:clitics"),
                TaEncliticRule(
                    "ங்க",
                    "ங்க",
                    "polite softener (spoken)",
                    "polite_clitic",
                    "ta:register:pecchu",
                ),
                TaEncliticRule("ும்", "உம்", "also / and", "clitic", "ta:part:clitics"),
                TaEncliticRule("ா", "ஆ", "yes/no question?", "q_clitic", "ta:part:question"),
                TaEncliticRule("ே", "ஏ", "emphatic ‘only’", "focus_clitic", "ta:part:clitics"),
            )
        private val ADV_DERIV_TA =
            listOf(
                TaAdvDerivRule("ாக", "ஆக", "adverbial / ‘as’ (-ஆக)", "adv"),
                TaAdvDerivRule("ாய்", "ஆய்", "adverbial (-ஆய்)", "adv"),
                TaAdvDerivRule("ாவது", "ஆவது", "ordinal (-ஆவது)", "adj"),
            )
        private val CASE_KEYS_IN_SUB = listOf("acc", "dat", "gen", "inst", "loc", "soc")
        private val NOMINAL_POS = setOf("noun", "propn", "num", "pron", "adj")
        private val PREFER_LEX_POS = setOf("noun", "adj", "adv", "prep", "propn", "num")
        private val FALLBACK_CARDS =
            mapOf(
                "prep" to "ta:case:gen_loc",
                "pron" to "ta:pron:clusivity",
                "det" to "ta:pron:clusivity",
                "conj" to "ta:conj:core",
                "conj_sub" to "ta:conj:core",
                "part" to "ta:part:clitics",
                "adj" to "ta:pos:adj",
                "adv" to "ta:pos:adv",
                "intj" to "ta:pos:adv",
                "propn" to "ta:pos:propn_num",
                "num" to "ta:pos:propn_num",
                "aux" to "ta:verb:modal",
                "verb" to "ta:tense:pres",
            )
    }
}
