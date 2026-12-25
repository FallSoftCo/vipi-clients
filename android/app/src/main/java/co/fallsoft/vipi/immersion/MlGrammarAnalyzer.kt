package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.MlGrammarRules.CASE_SUFFIXES_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.CHILLU_SET
import co.fallsoft.vipi.immersion.MlGrammarRules.CLOSED_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.DERIV_SUFFIXES_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.ENCLITICS_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.FUSED_PRON_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.IRREG_VERBS_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.ML_ATTRIBUTION
import co.fallsoft.vipi.immersion.MlGrammarRules.ML_CHAR_RE
import co.fallsoft.vipi.immersion.MlGrammarRules.NUM_RE_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.PLURAL_SUFFIXES_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.PUNCT_RE_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.TOKEN_RE_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.VERB_ENDINGS_ML
import co.fallsoft.vipi.immersion.MlGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.MlGrammarRules.foldMl
import co.fallsoft.vipi.immersion.MlGrammarRules.romanizeMl
import co.fallsoft.vipi.immersion.MlGrammarRules.translateMalayalamDigits
import java.io.File
import java.util.Locale

private data class MlPeelState(
    var work: String,
    val trailMorphs: MutableList<MorphemePiece>,
    val trailCards: MutableList<String>,
    val feats: MutableMap<String, String>,
)

private data class MlStemMatch(
    val prio: Int,
    val idx: Int,
    val row: GrammarLexRow,
    val geminated: Boolean,
)

/**
 * Offline Malayalam (`ml`, മലയാളം + ISO-15919) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class MlGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = ML_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("ml", dbFile))

    private fun mlLex(norm: String): List<GrammarLexRow> = queryLexIndic(norm, closedFreqCap = 1500)

    private fun mlInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces = tokenizeMalayalam(text)
        val wIdxsInPieces =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val pieceToOrd = HashMap<Int, Int>(wIdxsInPieces.size)
        for ((ord, pi) in wIdxsInPieces.withIndex()) pieceToOrd[pi] = ord

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> {
                    val ascii = translateMalayalamDigits(piece.raw)
                    tokens +=
                        buildNumberToken(piece, ascii, "ml:pos:propn_num", includeReading = true)
                }
                else -> {
                    val wOrd = pieceToOrd[pi] ?: 0
                    val prevW = if (wOrd > 0) rawPieces[wIdxsInPieces[wOrd - 1]].raw else ""
                    tokens += resolveMlWordToken(piece, prevW, regFlags)
                }
            }
        }
        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldMl(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined = tokJoined)
        val constructions = detectConstructions(tokens, wordIdxs)
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                "താങ്കൾ" in lemsSeen -> "formal_thankal"
                "നിങ്ങൾ" in lemsSeen -> "polite_ningal"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun tokenizeMalayalam(text: String): List<V2RawPiece> =
        scanStandardChunks(text, TOKEN_RE_ML) { v, st, en ->
            val kind =
                when {
                    PUNCT_RE_ML.matches(v) -> "punct"
                    NUM_RE_ML.matches(v) -> "num_tok"
                    ML_CHAR_RE.containsMatchIn(v) -> "word"
                    else -> "other"
                }
            listOf(V2RawPiece(kind, v, st, en))
        }

    private fun resolveMlWordToken(
        piece: V2RawPiece,
        prevW: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldMl(piece.raw)
        val rm = support.regMarkers[norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val prim = analyzeWord(piece.raw, prevW) ?: rm?.let { buildRegFallback(piece.raw, it) }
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

    private fun buildMlEntry(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cards: List<UniversalCard>,
        reading: String,
        subpos: String = "",
        morphemes: List<MorphemePiece>? = null,
        features: Map<String, String> = emptyMap(),
        meta: V2NotesConcepts = V2NotesConcepts(),
    ): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface,
                lemma,
                pos,
                shortGloss,
                senses,
                cards,
                reading,
                subpos,
                morphemes,
                features,
                if (pos == "verb") mlParadigm(lemma) else emptyMap(),
                meta,
            )
        )

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        val short = rm.stdEquiv.take(18)
        return buildMlEntry(
            raw,
            rm.localForm,
            "intj",
            short,
            listOf(rm.note),
            cardsForIds("ml:polite:chat"),
            romanizeMl(raw),
            vLow,
            listOf(MorphemePiece(raw, short, "chat")),
            mapOf("register" to vLow),
            meta =
                V2NotesConcepts(
                    extraNote = rm.note,
                    extraConcepts = listOf("core:register", "core:discourse_marker"),
                ),
        )
    }

    private fun mlParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            out["citation"] = lemma
            out["png_agreement"] = "ZERO (identical for all persons!)"
            if (lemma.endsWith("ുക") && lemma.length >= 4) {
                val st = lemma.dropLast(2)
                out["present_all_persons"] = "${st}ുന്നു"
                out["future_all_persons"] = "${st}ും"
            }
            out
        }

    private fun enrichCardsMl(
        initial: List<UniversalCard>,
        norm: String,
        pos: String,
    ): List<UniversalCard> {
        val out = initial.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        if (out.isEmpty()) {
            val cid = FALLBACK_CARDS[pos] ?: "ml:pos:noun"
            support.cards[cid]?.let {
                seen += cid
                out += it
            }
        }
        if (norm.any { it in CHILLU_SET } && "ml:ortho:chillu" !in seen) {
            support.cards["ml:ortho:chillu"]?.let { out += it }
        }
        return out
    }

    private fun restoreMlNounStem(
        st: String,
        strippedTt: Boolean = false,
    ): Pair<GrammarLexRow, Boolean>? {
        val cands = mutableListOf<Pair<String, Boolean>>()
        if (strippedTt) cands += ("${st}ം" to true)
        if ((st.endsWith("ട്ട") || st.endsWith("ട്ട്")) && st.length >= 3) {
            cands += ("${st.dropLast(3)}ട്" to true)
        }
        if (st.endsWith("റ്റ") && st.length >= 3) cands += ("${st.dropLast(3)}റ്" to true)
        cands += ("${st}്" to false)
        cands += (st to false)
        if (!strippedTt) cands += ("${st}ം" to true)
        for ((chB, chC) in CHILLU_REV) {
            if (st.endsWith(chB) && st.length >= 2) cands += (st.dropLast(1) + chC to false)
        }
        val matches = mutableListOf<MlStemMatch>()
        for ((idx, pair) in cands.withIndex()) {
            val hit = mlLex(foldMl(pair.first)).firstOrNull { it.pos in NOMINAL_POS } ?: continue
            val prio = if (strippedTt && idx == 0) -1 else hit.freqRank
            matches += MlStemMatch(prio, idx, hit, pair.second)
        }
        val best = matches.minWithOrNull(compareBy<MlStemMatch> { it.prio }.thenBy { it.idx })
        return best?.let { it.row to it.geminated }
    }

    private fun findMlVerbLemma(st: String): GrammarLexRow? {
        val cands = mutableListOf("${st}ുക", "${st}ിക", "${st}ക്കുക", st)
        if (st.endsWith("യ്") && st.length >= 3) {
            cands += listOf("${st}യുക", "${st.dropLast(2)}യുക")
        }
        if (st.endsWith("ക്ക") && st.length >= 3) {
            cands += listOf("${st}ുക", "${st.dropLast(3)}ക്കുക")
        }
        if (st.endsWith("ച്ച") && st.length >= 3) {
            val base = st.dropLast(3)
            cands += listOf("${base}ക്കുക", "${base}യ്ക്കുക", "${base}യുക")
        }
        if (st.endsWith("ഞ്ഞ") && st.length >= 3) cands += "${st.dropLast(3)}യുക"
        if (st.endsWith("ത്ത") && st.length >= 3) {
            cands += listOf("${st.dropLast(3)}ക്കുക", "${st}ുക")
        }
        if (st.endsWith("ന്ന") && st.length >= 3) {
            val base = st.dropLast(3)
            cands += listOf("${base}ൽക്കുക", "${base}ല്കുക", "${base}യുക")
        }
        if (st.endsWith("ത") && st.length >= 2) cands += "${st}ുക"
        if (st.endsWith("യ") && st.length >= 2) cands += listOf("${st}്യുക", "${st}ുക")
        for (c in cands) {
            val hit = mlLex(foldMl(c)).firstOrNull { it.pos == "verb" || it.pos == "aux" }
            if (hit != null) return hit
        }
        return null
    }

    private fun analyzeWord(raw: String, prevRaw: String): UniversalEntry? {
        val norm = foldMl(raw)
        val romAuto = romanizeMl(raw)
        if (norm == "എന്നാൽ" && prevRaw.isEmpty()) {
            return buildMlEntry(
                raw,
                "എന്നാൽ",
                "adv",
                "however / but",
                listOf("discourse connector ‘however / on the other hand’"),
                enrichCardsMl(cardsForIds("ml:conj:core"), norm, "adv"),
                romAuto,
                "discourse",
                listOf(MorphemePiece(raw, "however", "adv")),
            )
        }
        FUSED_PRON_ML[norm]?.let {
            return buildFusedPronEntry(raw, norm, romAuto, it)
        }
        IRREG_VERBS_ML[norm]?.let {
            return buildIrregVerbEntry(raw, norm, romAuto, it)
        }
        CLOSED_ML[norm]?.let {
            return buildClosedEntry(raw, norm, romAuto, it)
        }
        val lexAll = mlLex(norm)
        val inflAll = mlInfl(norm)
        val bestLex = lexAll.firstOrNull()
        val bestInfl = inflAll.firstOrNull()
        if (
            bestLex != null &&
                (bestInfl == null || bestLex.freqRank <= 30000 || bestLex.pos in DIRECT_LEX_POS)
        ) {
            return buildDirectLexEntry(raw, norm, romAuto, bestLex)
        }
        peelMalayalamMorphology(raw, norm, romAuto)?.let {
            return it
        }
        return bestInfl?.let { buildInflEntry(raw, norm, romAuto, it) }
    }

    private fun buildFusedPronEntry(
        raw: String,
        norm: String,
        rom: String,
        sp: MlFusedPronSpec,
    ): UniversalEntry {
        val cl = enrichCardsMl(cardsForIds(sp.card1, sp.card2), norm, sp.pos)
        val fd = LinkedHashMap<String, String>()
        for (kc in FUSED_CASES) {
            if (kc in sp.subpos) fd["case"] = kc
        }
        if ("incl" in sp.subpos) fd["clusivity"] = "incl"
        else if ("excl" in sp.subpos) fd["clusivity"] = "excl"
        if ("formal" in sp.subpos) fd["polite"] = "thankal"
        else if ("hon" in sp.subpos) fd["polite"] = "ningal"
        val morphs =
            listOf(
                MorphemePiece(sp.stemDisp, sp.lemma, "pron"),
                MorphemePiece(sp.postpDisp, sp.postpGloss, "case"),
            )
        val exc = if ("polite" in fd) listOf("ml:thankal_ningal_politeness") else emptyList()
        return buildMlEntry(
            raw,
            sp.lemma,
            sp.pos,
            sp.gloss,
            listOf("${sp.gloss} (${sp.lemma})"),
            cl,
            rom,
            sp.subpos,
            morphs,
            fd,
            meta =
                V2NotesConcepts(
                    extraNote = "Inflected Malayalam pronoun of ${sp.lemma} (${sp.subpos}).",
                    extraConcepts = exc,
                ),
        )
    }

    private fun buildIrregVerbEntry(
        raw: String,
        norm: String,
        rom: String,
        sp: MlIrregVerbSpec,
    ): UniversalEntry {
        val cl = enrichCardsMl(cardsForIds(sp.cardId), norm, sp.pos)
        val unote = firstUsageNote(mlLex(sp.lemma)).ifEmpty { firstUsageNote(mlLex(norm)) }
        val extra =
            if (sp.features["png_agreement"] == "none") listOf("ml:zero_verb_png_agreement")
            else emptyList()
        val par = if (sp.pos == "verb" || sp.pos == "aux") mlParadigm(sp.lemma) else emptyMap()
        return buildEntry(
            V2EntrySpec(
                raw,
                sp.lemma,
                sp.pos,
                sp.gloss,
                listOf("${sp.gloss} (${sp.lemma})"),
                cl,
                rom,
                sp.subpos,
                listOf(MorphemePiece(raw, sp.gloss, sp.pos)),
                sp.features,
                par,
                V2NotesConcepts(
                    usageNotes = unote,
                    extraNote = unote,
                    conceptPos = if (sp.pos == "aux") "verb" else sp.pos,
                    extraConcepts = extra,
                ),
            )
        )
    }

    private fun buildClosedEntry(
        raw: String,
        norm: String,
        rom: String,
        sp: MlClosedSpec,
    ): UniversalEntry {
        val cl = enrichCardsMl(cardsForIds(sp.cardId), norm, sp.pos)
        val unote = firstUsageNote(mlLex(norm)).ifEmpty { firstUsageNote(mlLex(sp.lemma)) }
        val fd = LinkedHashMap<String, String>()
        if (sp.lemma == "നമ്മൾ" || sp.lemma == "നാം") fd["clusivity"] = "incl"
        else if (sp.lemma == "ഞങ്ങൾ") fd["clusivity"] = "excl"
        if (sp.lemma == "താങ്കൾ") fd["polite"] = "thankal"
        else if (sp.lemma == "നിങ്ങൾ") fd["polite"] = "ningal"
        var morphs = listOf(MorphemePiece(raw, sp.gloss, sp.pos))
        if (norm == "സുഖമാണോ") {
            morphs =
                listOf(
                    MorphemePiece("സുഖം", "well-being", "noun"),
                    MorphemePiece("ആണ്", "is", "copula"),
                    MorphemePiece("ഓ", "Q?", "q_clitic"),
                )
            fd["q"] = "yes"
        } else if (norm == "കുഴപ്പമില്ല") {
            morphs =
                listOf(
                    MorphemePiece("കുഴപ്പം", "trouble", "noun"),
                    MorphemePiece("ഇല്ല", "none", "neg"),
                )
            fd["neg"] = "yes"
        }
        return buildMlEntry(
            raw,
            sp.lemma,
            sp.pos,
            sp.gloss,
            listOf("${sp.gloss} (${sp.lemma})"),
            cl,
            rom,
            sp.subpos,
            morphs,
            fd,
            meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
        )
    }

    private fun buildDirectLexEntry(
        raw: String,
        norm: String,
        romAuto: String,
        b: GrammarLexRow,
    ): UniversalEntry =
        buildMlEntry(
            raw,
            b.lemma,
            b.pos,
            b.shortGloss,
            splitSenses(b.senses, 3),
            enrichCardsMl(emptyList(), norm, b.pos),
            b.reading.ifEmpty { romAuto },
            b.subpos,
            listOf(MorphemePiece(raw, b.shortGloss, b.pos)),
            if (b.pos == "verb") mapOf("png_agreement" to "none") else emptyMap(),
            V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
        )

    private fun buildInflEntry(
        raw: String,
        norm: String,
        romAuto: String,
        row: GrammarInflRow,
    ): UniversalEntry {
        val lemRows = mlLex(foldMl(row.lemma))
        val base = lemRows.firstOrNull { it.pos == row.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: row.lemma
        val senses = base?.let { splitSenses(it.senses, 3) } ?: listOf(row.lemma)
        val unote = base?.usageNotes.orEmpty()
        return buildMlEntry(
            raw,
            row.lemma,
            row.pos,
            short,
            senses,
            enrichCardsMl(emptyList(), norm, row.pos),
            romAuto,
            row.features.lowercase(Locale.ROOT).replace(';', ' '),
            listOf(MorphemePiece(raw, short, row.pos)),
            if (row.pos == "verb") mapOf("png_agreement" to "none") else emptyMap(),
            V2NotesConcepts(usageNotes = unote, extraNote = unote),
        )
    }

    private fun peelMalayalamMorphology(raw: String, norm: String, rom: String): UniversalEntry? {
        val st = MlPeelState(norm, mutableListOf(), mutableListOf(), LinkedHashMap())
        peelOuterEncliticMl(st)
        if (st.trailMorphs.isNotEmpty()) {
            resolveEncliticBaseMl(raw, norm, rom, st)?.let {
                return it
            }
        }
        peelDerivMl(raw, norm, rom, st)?.let {
            return it
        }
        peelCasePluralMl(raw, norm, rom, st)?.let {
            return it
        }
        peelVerbEndingsMl(raw, norm, rom, st)?.let {
            return it
        }
        return peelAttributiveStemMl(raw, norm, rom, st)
    }

    private fun peelOuterEncliticMl(st: MlPeelState) {
        if (st.work.endsWith("യാണെന്ന്") && st.work.length > 8) {
            st.work = st.work.dropLast(8)
            st.trailMorphs.addAll(
                0,
                listOf(
                    MorphemePiece("ആണ്", "is (copula)", "copula"),
                    MorphemePiece("എന്ന്", "that (quot.)", "comp"),
                ),
            )
            st.trailCards += listOf("ml:verb:copula_split", "ml:conj:core")
            return
        }
        for (enc in ENCLITICS_ML) {
            if (!st.work.endsWith(enc.suffix) || st.work.length <= enc.suffix.length + 1) continue
            val stE = st.work.dropLast(enc.suffix.length)
            val matched = matchEncliticStemMl(stE, enc.suffix) ?: continue
            st.work = matched
            st.trailMorphs.add(0, MorphemePiece(enc.display, enc.gloss, enc.role))
            st.trailCards += enc.cardId
            if ("q" in enc.role) st.feats["q"] = "yes"
            if ("neg" in enc.role) st.feats["neg"] = "yes"
            return
        }
    }

    private fun matchEncliticStemMl(stE: String, encSuf: String): String? {
        val cands = mutableListOf(stE)
        if (encSuf.startsWith("മ") || encSuf.startsWith("വ")) cands.add(0, "${stE}ം")
        cands += listOf("${stE}്", "${stE}ു")
        if (stE.endsWith("ന")) cands += "${stE.dropLast(1)}ൻ"
        if (stE.endsWith("ള")) cands += "${stE.dropLast(1)}ൾ"
        if (stE.endsWith("ര")) cands += "${stE.dropLast(1)}ർ"
        if (stE.endsWith("ല")) cands += "${stE.dropLast(1)}ൽ"
        return cands.firstOrNull { c ->
            c in CLOSED_ML ||
                c in IRREG_VERBS_ML ||
                c in FUSED_PRON_ML ||
                mlLex(c).isNotEmpty() ||
                c.endsWith("ുക")
        }
    }

    private fun resolveEncliticBaseMl(
        raw: String,
        norm: String,
        rom: String,
        st: MlPeelState,
    ): UniversalEntry? {
        CLOSED_ML[st.work]?.let { sp ->
            return buildMlEntry(
                raw,
                sp.lemma,
                sp.pos,
                sp.gloss,
                listOf("${sp.gloss} (${sp.lemma})"),
                enrichCardsMl(cardsForIds(listOf(sp.cardId) + st.trailCards), norm, sp.pos),
                rom,
                sp.subpos,
                listOf(MorphemePiece(st.work, sp.gloss, sp.pos)) + st.trailMorphs,
                HashMap(st.feats),
                meta = V2NotesConcepts(extraConcepts = listOf("core:clitic")),
            )
        }
        IRREG_VERBS_ML[st.work]?.let { sp ->
            val merged = LinkedHashMap(sp.features).apply { putAll(st.feats) }
            return buildEntry(
                V2EntrySpec(
                    raw,
                    sp.lemma,
                    sp.pos,
                    sp.gloss,
                    listOf("${sp.gloss} (${sp.lemma})"),
                    enrichCardsMl(cardsForIds(listOf(sp.cardId) + st.trailCards), norm, sp.pos),
                    rom,
                    sp.subpos,
                    listOf(MorphemePiece(st.work, sp.gloss, sp.pos)) + st.trailMorphs,
                    merged,
                    mlParadigm(sp.lemma),
                    V2NotesConcepts(extraConcepts = listOf("ml:zero_verb_png_agreement")),
                )
            )
        }
        val b = mlLex(st.work).firstOrNull() ?: return null
        val fd = LinkedHashMap<String, String>()
        if (b.pos == "verb") fd["png_agreement"] = "none"
        fd.putAll(st.feats)
        val cidD = if (b.pos == "verb" && st.work.endsWith("ുക")) "ml:aspect:prog_perf" else ""
        val exc = listOf(if (b.pos == "verb") "ml:zero_verb_png_agreement" else "core:clitic")
        return buildMlEntry(
            raw,
            b.lemma,
            b.pos,
            b.shortGloss,
            splitSenses(b.senses, 3),
            enrichCardsMl(cardsForIds(listOf(cidD) + st.trailCards), norm, b.pos),
            rom,
            st.trailMorphs.joinToString(" + ") { it.form },
            listOf(MorphemePiece(b.surf, b.shortGloss, b.pos)) + st.trailMorphs,
            fd,
            V2NotesConcepts(
                usageNotes = b.usageNotes,
                extraNote = b.usageNotes,
                extraConcepts = exc,
            ),
        )
    }

    private fun peelDerivMl(
        raw: String,
        norm: String,
        rom: String,
        st: MlPeelState,
    ): UniversalEntry? {
        for (dr in DERIV_SUFFIXES_ML) {
            if (!st.work.endsWith(dr.suffix) || st.work.length <= dr.suffix.length + 1) continue
            val resD =
                restoreMlNounStem(
                    st.work.dropLast(dr.suffix.length),
                    strippedTt = dr.suffix.startsWith("മ"),
                ) ?: continue
            val bD = resD.first
            val cidD = if (dr.outPos == "adv") "ml:pos:adv" else "ml:pos:adj"
            val morphs =
                listOf(
                    MorphemePiece(bD.surf, bD.shortGloss, bD.pos),
                    MorphemePiece(dr.display, dr.label, "deriv"),
                ) + st.trailMorphs
            return buildMlEntry(
                raw,
                bD.lemma,
                dr.outPos,
                bD.shortGloss,
                splitSenses(bD.senses, 3),
                enrichCardsMl(cardsForIds(listOf(cidD) + st.trailCards), norm, dr.outPos),
                rom,
                dr.label,
                morphs,
                HashMap(st.feats),
                meta = V2NotesConcepts(usageNotes = bD.usageNotes, extraNote = bD.usageNotes),
            )
        }
        return null
    }

    private fun peelCasePluralMl(
        raw: String,
        norm: String,
        rom: String,
        st: MlPeelState,
    ): UniversalEntry? {
        var cur = st.work
        var caseM: MorphemePiece? = null
        var plM: MorphemePiece? = null
        var isTtCase = false
        for (cr in CASE_SUFFIXES_ML) {
            if (!cur.endsWith(cr.suffix) || cur.length <= cr.suffix.length + 1) continue
            val stC = cur.dropLast(cr.suffix.length)
            val ttFlag = cr.suffix.startsWith("ത്ത")
            if (PL_CASE_STEMS.any(stC::endsWith) || restoreMlNounStem(stC, ttFlag) != null) {
                cur = stC
                isTtCase = ttFlag
                caseM = MorphemePiece(cr.suffix, cr.gloss, "case")
                st.feats["case"] = cr.tag
                st.trailCards.add(0, cr.cardId)
                break
            }
        }
        for (pr in PLURAL_SUFFIXES_ML) {
            if (!cur.endsWith(pr.suffix) || cur.length <= pr.suffix.length + 1) continue
            val candP = cur.dropLast(pr.suffix.length) + pr.repl
            if (restoreMlNounStem(candP) != null) {
                cur = candP
                isTtCase = false
                plM = MorphemePiece(pr.display, "plural (-${pr.display})", "plural")
                st.feats["num"] = "pl"
                st.trailCards.add(0, "ml:pos:noun")
                break
            }
        }
        if (caseM == null && plM == null && st.trailMorphs.isEmpty()) return null
        val (baseN, gem) = restoreMlNounStem(cur, strippedTt = isTtCase) ?: return null
        if (gem) {
            st.feats["sandhi"] = "gemination"
            st.trailCards.add(0, "ml:sandhi:gemination")
        }
        val mList = mutableListOf(MorphemePiece(baseN.surf, baseN.shortGloss, baseN.pos))
        if (plM != null) mList += plM
        if (caseM != null) mList += caseM
        mList += st.trailMorphs
        val subS =
            listOfNotNull(plM, caseM).joinToString(" + ") { it.gloss }.ifEmpty { baseN.subpos }
        return buildMlEntry(
            raw,
            baseN.lemma,
            baseN.pos,
            baseN.shortGloss,
            splitSenses(baseN.senses, 3),
            enrichCardsMl(cardsForIds(st.trailCards), norm, baseN.pos),
            rom,
            subS,
            mList,
            HashMap(st.feats),
            meta =
                V2NotesConcepts(
                    usageNotes = baseN.usageNotes,
                    extraNote = baseN.usageNotes,
                    extraConcepts = listOf("ml:seven_cases_sandhi"),
                ),
        )
    }

    private fun peelVerbEndingsMl(
        raw: String,
        norm: String,
        rom: String,
        st: MlPeelState,
    ): UniversalEntry? {
        for (vr in VERB_ENDINGS_ML) {
            if (!st.work.endsWith(vr.suffix) || st.work.length <= vr.suffix.length) continue
            val vLem = findMlVerbLemma(st.work.dropLast(vr.suffix.length)) ?: continue
            val merged = LinkedHashMap(vr.features).apply { putAll(st.feats) }
            val morphs =
                listOf(
                    MorphemePiece(vLem.surf, vLem.shortGloss, "verb_stem"),
                    MorphemePiece(vr.suffix, vr.label, "ending"),
                ) + st.trailMorphs
            return buildMlEntry(
                raw,
                vLem.lemma,
                "verb",
                vLem.shortGloss,
                splitSenses(vLem.senses, 3),
                enrichCardsMl(cardsForIds(listOf(vr.cardId) + st.trailCards), norm, "verb"),
                rom,
                vr.label,
                morphs,
                merged,
                V2NotesConcepts(
                    usageNotes = vLem.usageNotes,
                    extraNote = vLem.usageNotes,
                    extraConcepts = listOf("ml:zero_verb_png_agreement"),
                ),
            )
        }
        return null
    }

    private fun peelAttributiveStemMl(
        raw: String,
        norm: String,
        rom: String,
        st: MlPeelState,
    ): UniversalEntry? {
        val cands =
            listOf(
                "${st.work}ം" to "attributive stem (-ം dropped)",
                (if (st.work.endsWith("ാ")) st.work.dropLast(1) else "") to "attributive stem",
            )
        for ((attrCand, attrLbl) in cands) {
            if (attrCand.length < 3) continue
            val bA = mlLex(foldMl(attrCand)).firstOrNull { it.pos in ATTR_POS } ?: continue
            return buildMlEntry(
                raw,
                bA.lemma,
                bA.pos,
                bA.shortGloss,
                splitSenses(bA.senses, 3),
                enrichCardsMl(cardsForIds(st.trailCards), norm, bA.pos),
                rom,
                attrLbl,
                listOf(MorphemePiece(raw, bA.shortGloss, bA.pos)) + st.trailMorphs,
                HashMap(st.feats),
                meta = V2NotesConcepts(usageNotes = bA.usageNotes, extraNote = bA.usageNotes),
            )
        }
        return null
    }

    companion object {
        private val FALLBACK_CARDS =
            mapOf(
                "prep" to "ml:case:gen_loc",
                "pron" to "ml:pron:clusivity",
                "det" to "ml:pron:clusivity",
                "conj" to "ml:conj:core",
                "conj_sub" to "ml:conj:core",
                "part" to "ml:part:clitics",
                "adj" to "ml:pos:adj",
                "adv" to "ml:pos:adv",
                "intj" to "ml:pos:adv",
                "propn" to "ml:pos:propn_num",
                "num" to "ml:pos:propn_num",
                "aux" to "ml:verb:copula_split",
                "verb" to "ml:verb:zero_png",
            )
        private val CHILLU_REV = listOf("ന" to "ൻ", "ള" to "ൾ", "ര" to "ർ", "ല" to "ൽ", "ണ" to "ൺ")
        private val NOMINAL_POS = setOf("noun", "propn", "num", "pron", "adj")
        private val DIRECT_LEX_POS = setOf("noun", "adj", "adv", "prep", "propn", "num")
        private val ATTR_POS = setOf("noun", "propn", "adj")
        private val FUSED_CASES = listOf("acc", "dat", "gen", "soc", "inst")
        private val PL_CASE_STEMS = listOf("കൾ", "ക്കൾ", "മാർ", "കള", "ക്കള", "മാര")
    }
}
