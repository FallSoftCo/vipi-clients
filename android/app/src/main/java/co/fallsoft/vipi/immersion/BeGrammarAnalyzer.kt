package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.BeGrammarRules.BE_AKANNE_PAIRS
import co.fallsoft.vipi.immersion.BeGrammarRules.BE_PREP_CASES
import co.fallsoft.vipi.immersion.BeGrammarRules.BE_VOCATIVE_EXACT
import co.fallsoft.vipi.immersion.BeGrammarRules.CASE_FALLBACK_BE
import co.fallsoft.vipi.immersion.BeGrammarRules.CLOSED_EXACT_BE
import co.fallsoft.vipi.immersion.BeGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.BeGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.BeGrammarRules.PAST_FALLBACK_BE
import co.fallsoft.vipi.immersion.BeGrammarRules.PRES_FALLBACK_BE
import co.fallsoft.vipi.immersion.BeGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.BeGrammarRules.TOKEN_RE_BE
import co.fallsoft.vipi.immersion.BeGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.BeGrammarRules.foldBe
import co.fallsoft.vipi.immersion.BeGrammarRules.humanBeFeats
import co.fallsoft.vipi.immersion.BeGrammarRules.romanizeBe
import java.io.File
import java.util.Locale

/** Offline Belarusian (`be`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class BeGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(
        support,
        isRtl = false,
        attribution =
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Belarusian-HSE (CC BY-SA 4.0)",
    ) {
    constructor(dbFile: File) : this(GrammarDbSupport("be", dbFile))

    private fun beLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun beInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 20)

    private fun beParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 40)) {
                val ps = feats.split(';').toSet()
                when {
                    "1s_pres" !in out && ("PRS" in ps || "FUT" in ps) && "1" in ps && "SG" in ps ->
                        out["1s_pres"] = surf
                    "3s_pres" !in out && ("PRS" in ps || "FUT" in ps) && "3" in ps && "SG" in ps ->
                        out["3s_pres"] = surf
                    "past_m" !in out && "PST" in ps && "MASC" in ps && "SG" in ps ->
                        out["past_m"] = surf
                    "past_pl" !in out && "PST" in ps && "PL" in ps -> out["past_pl"] = surf
                }
            }
            out
        }

    private fun buildBeEntry(spec: V2EntrySpec): UniversalEntry =
        buildEntry(
            spec.copy(
                reading = spec.reading.ifEmpty { romanizeBe(spec.surface) },
                meta =
                    spec.meta.copy(
                        conceptPos =
                            spec.meta.conceptPos ?: if (spec.pos == "aux") "verb" else spec.pos
                    ),
            )
        )

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_BE) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        NUM_RE.matches(v) -> "num_tok"
                        LETTER_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }
        val wIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val p2ord = HashMap<Int, Int>(wIdxs.size)
        for ((ord, pi) in wIdxs.withIndex()) p2ord[pi] = ord

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" ->
                    tokens +=
                        buildNumberToken(piece, piece.raw, "be:pos:noun", includeReading = true)
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevN = if (wo > 0) foldBe(rawPieces[wIdxs[wo - 1]].raw) else ""
                    val nextN =
                        if (wo + 1 < wIdxs.size) foldBe(rawPieces[wIdxs[wo + 1]].raw) else ""
                    tokens += processWordToken(piece, prevN, nextN, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawJoined = foldBe(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldBe(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun processWordToken(
        piece: V2RawPiece,
        prevN: String,
        nextN: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val rm = support.regMarkers[foldBe(piece.raw)]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(piece.raw, prevN, nextN, depth = 0)
        if (prim == null && rm != null) {
            val varLow = rm.variety.lowercase(Locale.ROOT)
            prim =
                buildBeEntry(
                    V2EntrySpec(
                        surface = piece.raw,
                        lemma = rm.stdEquiv,
                        pos = "intj",
                        shortGloss = rm.stdEquiv.take(18),
                        senses = listOf(rm.note),
                        cards = cardsForIds("be:pos:adv"),
                        subpos = varLow,
                        features = mapOf("register" to varLow),
                        meta =
                            V2NotesConcepts(
                                extraNote = rm.note,
                                extraConcepts = listOf("core:register"),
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

    private fun enrichCardsBe(
        base: List<UniversalCard>,
        norm: String,
        pos: String,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String) {
            val card = support.cards[cid] ?: return
            if (seen.add(cid)) out += card
        }
        if ('ў' in norm) push("be:phon:short_u")
        if (norm in BE_AKANNE_PAIRS) push("be:phon:akanne")
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> "be:prep:core"
                "conj",
                "conj_sub" -> "be:conj:core"
                "pron",
                "det" -> "be:pron:core"
                "adj" -> "be:pos:adj"
                "adv",
                "part",
                "intj" -> "be:pos:adv"
                "verb" ->
                    if (INF_ENDINGS.any { norm.endsWith(it) }) "be:form:NFIN" else "be:tense:PRS"
                "aux" -> "be:tense:PRS"
                else -> "be:pos:noun"
            }
        push(fb)
        return out
    }

    private fun analyzeWord(
        raw: String,
        prevNorm: String,
        nextNorm: String,
        depth: Int,
    ): UniversalEntry? {
        val norm = foldBe(raw)
        analyzeVocativeExact(raw, norm, prevNorm)?.let {
            return it
        }
        analyzeClosedExact(raw, norm)?.let {
            return it
        }
        analyzeLexOrInfl(raw, norm, prevNorm)?.let {
            return it
        }
        tryHyphenCompound(raw, norm, depth)?.let {
            return it
        }
        tryProductiveFallbackBe(raw, norm)?.let {
            return it
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildBeEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards = enrichCardsBe(cardsForIds("be:pos:noun"), norm, "propn"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun analyzeVocativeExact(
        raw: String,
        norm: String,
        prevNorm: String,
    ): UniversalEntry? {
        val voc = BE_VOCATIVE_EXACT[norm] ?: return null
        if (norm == "сябра" && prevNorm !in SYABRA_VOC_PREVS) return null
        val (vlem, vgl) = voc
        return buildBeEntry(
            V2EntrySpec(
                surface = raw,
                lemma = vlem,
                pos = "noun",
                shortGloss = vgl,
                senses = listOf("vocative direct address of $vlem ($vgl)"),
                cards = enrichCardsBe(cardsForIds("be:case:VOC"), norm, "noun"),
                subpos = "voc",
                features = mapOf("case" to "voc", "num" to "sg"),
                meta = V2NotesConcepts(extraConcepts = listOf("be:six_cases_voc")),
            )
        )
    }

    private fun analyzeClosedExact(raw: String, norm: String): UniversalEntry? {
        val spec = CLOSED_EXACT_BE[norm] ?: return null
        val unote = beLex(foldBe(spec.lemma)).firstOrNull()?.usageNotes.orEmpty()
        val exC = buildList {
            if ('ў' in norm) add("be:short_u_orthography")
            if (norm == "ці") add("be:ci_questions_chat")
        }
        return buildBeEntry(
            V2EntrySpec(
                surface = raw,
                lemma = spec.lemma,
                pos = spec.pos,
                shortGloss = spec.gloss,
                senses = listOf("${spec.gloss} (${spec.lemma})"),
                cards = enrichCardsBe(cardsForIds(spec.cardIds), norm, spec.pos),
                subpos = spec.features["case"] ?: spec.features["tense"] ?: "",
                features = spec.features,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote, extraConcepts = exC),
            )
        )
    }

    private fun analyzeLexOrInfl(raw: String, norm: String, prevNorm: String): UniversalEntry? {
        var lex = beLex(norm)
        var infl = beInfl(norm)
        if (lex.isEmpty() && infl.isEmpty() && norm.startsWith("ў") && norm.length >= 3) {
            val altN = "у${norm.substring(1)}"
            lex = beLex(altN)
            infl = beInfl(altN)
        }
        val bestLex = lex.firstOrNull()
        val bestInfl =
            infl
                .sortedWith(
                    compareBy(
                        {
                            if (prevNorm in BE_PREP_CASES && it.pos in PREP_TARGET_POS) 0
                            else if (it.pos == "verb") 0 else 1
                        },
                        {
                            if ("PST" in it.features && PAST_ENDINGS.any { e -> norm.endsWith(e) })
                                0
                            else 1
                        },
                        { if (CORE_FEAT_TAGS.any { t -> t in it.features }) 0 else 1 },
                    )
                )
                .firstOrNull()
        if (bestInfl != null && shouldUseInfl(norm, bestLex, bestInfl)) {
            return buildInflEntry(raw, norm, bestInfl)
        }
        if (bestLex != null) {
            return buildLexEntry(raw, norm, bestLex, bestInfl)
        }
        return null
    }

    private fun shouldUseInfl(
        norm: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
    ): Boolean {
        if (bestLex == null) return true
        if (foldBe(bestInfl.surf) != foldBe(bestInfl.lemma) && bestLex.pos !in CLOSED_POS) {
            return !(bestLex.pos == "noun" &&
                foldBe(bestLex.surf) == norm &&
                bestLex.freqRank < 1200 &&
                bestInfl.pos != "noun")
        }
        return false
    }

    private fun buildInflEntry(raw: String, norm: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = beLex(foldBe(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val asp = base?.let { extractJsonField(it.extraJson, "asp") }.orEmpty()
        val fr = humanBeFeats(row.features, asp)
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val akNote = BE_AKANNE_PAIRS[norm]?.second.orEmpty()
        val exC = buildList {
            if ('ў' in norm) add("be:short_u_orthography")
            if (norm in BE_AKANNE_PAIRS) add("be:akanne_yakanne")
        }
        return buildBeEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = enrichCardsBe(cardsForIds(fr.cardIds), norm, row.pos),
                reading = romanizeBe(raw),
                subpos = fr.label,
                morphemes =
                    listOf(
                        MorphemePiece(
                            raw,
                            if (fr.label.isNotEmpty()) "$short (${fr.label})" else short,
                            row.pos,
                        )
                    ),
                features = fr.features,
                paradigm = if (row.pos == "verb") beParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = base?.usageNotes.orEmpty(),
                        extraNote = akNote.ifEmpty { base?.preferredNote.orEmpty() },
                        extraConcepts = exC,
                    ),
            )
        )
    }

    private fun buildLexEntry(
        raw: String,
        norm: String,
        row: GrammarLexRow,
        bestInfl: GrammarInflRow?,
    ): UniversalEntry {
        val gen = extractJsonField(row.extraJson, "gen")
        val asp = extractJsonField(row.extraJson, "asp")
        var fDict = LinkedHashMap<String, String>()
        val fCards = mutableListOf<String>()
        var fLbl = row.subpos
        if (gen.isNotEmpty()) fDict["gen"] = gen
        if (asp.isNotEmpty()) {
            fDict["asp"] = asp
            fCards += if (asp == "pfv") "be:asp:PFV" else "be:asp:IPFV"
        }
        if (bestInfl != null && bestInfl.pos == row.pos) {
            val fr = humanBeFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            fCards += fr.cardIds
            fLbl = fr.label
        }
        val akNote = BE_AKANNE_PAIRS[norm]?.second.orEmpty()
        val exC = buildList {
            if ('ў' in norm) add("be:short_u_orthography")
            if (norm in BE_AKANNE_PAIRS) add("be:akanne_yakanne")
        }
        return buildBeEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = enrichCardsBe(cardsForIds(fCards), norm, row.pos),
                reading = row.reading.ifEmpty { romanizeBe(raw) },
                subpos = fLbl,
                features = fDict,
                paradigm = if (row.pos == "verb") beParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = akNote.ifEmpty { row.preferredNote },
                        extraConcepts = exC,
                    ),
            )
        )
    }

    private fun tryHyphenCompound(raw: String, norm: String, depth: Int): UniversalEntry? {
        if (depth >= 2 || '-' !in raw || norm.startsWith("-")) return null
        val partsH = raw.split('-').filter(String::isNotEmpty)
        if (partsH.size < 2) return null
        val headP = analyzeWord(partsH.last(), "", "", depth = depth + 1) ?: return null
        val leftP = analyzeWord(partsH.first(), "", "", depth = depth + 1)
        return buildBeEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "${leftP?.lemma ?: partsH.first()}-${headP.lemma}",
                pos = headP.pos,
                shortGloss = headP.shortGloss,
                senses = listOf("hyphenated compound (${partsH.first()} + ${partsH.last()})"),
                cards = headP.cards,
                subpos = headP.subpos,
                morphemes =
                    listOf(
                        MorphemePiece(
                            partsH.first(),
                            leftP?.shortGloss ?: partsH.first(),
                            leftP?.pos ?: "noun",
                        ),
                        MorphemePiece("-${partsH.last()}", headP.shortGloss, headP.pos),
                    ),
                features = LinkedHashMap(headP.features),
            )
        )
    }

    private fun tryProductiveFallbackBe(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 4) return null
        tryReflexiveFallback(raw, norm)?.let {
            return it
        }
        tryVerbFallback(raw, norm)?.let {
            return it
        }
        return tryCaseFallback(raw, norm)
    }

    private fun tryReflexiveFallback(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 5 || (!norm.endsWith("ся") && !norm.endsWith("ца"))) return null
        if (norm.endsWith("цца")) {
            val stem = norm.dropLast(3)
            for (end in listOf("ць", "ці")) {
                val b = beLex(stem + end).firstOrNull { it.pos == "verb" } ?: continue
                return buildBeEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("reflexive form of ${b.lemma} (${b.shortGloss})"),
                        cards = enrichCardsBe(cardsForIds("be:tense:PRS"), norm, "verb"),
                        subpos = "refl.",
                        features = mapOf("refl" to "yes"),
                    )
                )
            }
        }
        val baseS = norm.dropLast(2)
        val inflRow = beInfl(baseS).firstOrNull()
        val lexRow = if (inflRow == null) beLex(baseS).firstOrNull { it.pos == "verb" } else null
        val lem = inflRow?.lemma ?: lexRow?.lemma ?: return null
        val feats = inflRow?.features.orEmpty()
        val base = beLex(foldBe(lem)).firstOrNull()
        val fr = if (feats.isNotEmpty()) humanBeFeats(feats) else null
        val fDict = LinkedHashMap(fr?.features.orEmpty())
        fDict["refl"] = "yes"
        val fLbl = fr?.label.orEmpty()
        return buildBeEntry(
            V2EntrySpec(
                surface = raw,
                lemma = lem,
                pos = "verb",
                shortGloss = base?.shortGloss ?: lem,
                senses = listOf("reflexive form of $lem"),
                cards = enrichCardsBe(cardsForIds(fr?.cardIds.orEmpty()), norm, "verb"),
                subpos = "$fLbl refl.".trim(),
                features = fDict,
            )
        )
    }

    private fun tryVerbFallback(raw: String, norm: String): UniversalEntry? {
        for (rule in PAST_FALLBACK_BE) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length + 2) continue
            val st = norm.dropLast(rule.suffix.length)
            for (end in listOf("ць", "ці")) {
                val b = beLex(st + end).firstOrNull { it.pos == "verb" } ?: continue
                return buildBeEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("past tense of ${b.lemma} (${b.shortGloss})"),
                        cards = enrichCardsBe(cardsForIds("be:tense:PST"), norm, "verb"),
                        subpos = "past",
                        features = rule.features,
                    )
                )
            }
        }
        for (rule in PRES_FALLBACK_BE) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length + 2) continue
            val st = norm.dropLast(rule.suffix.length)
            for (end in PRES_INF_ENDINGS) {
                val b = beLex(st + end).firstOrNull { it.pos == "verb" } ?: continue
                return buildBeEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("conjugated form of ${b.lemma} (${b.shortGloss})"),
                        cards = enrichCardsBe(cardsForIds("be:tense:PRS"), norm, "verb"),
                        subpos = "pres/fut",
                        features = rule.features,
                    )
                )
            }
        }
        return null
    }

    private fun tryCaseFallback(raw: String, norm: String): UniversalEntry? {
        for (rule in CASE_FALLBACK_BE) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length + 2) continue
            val st = norm.dropLast(rule.suffix.length)
            val cands = buildList {
                add(st)
                add("${st}а")
                add("${st}я")
                add("${st}о")
                add("${st}е")
                add("${st}ы")
                add("${st}і")
                if (st.endsWith("дз")) add("${st.dropLast(2)}д")
                if (st.endsWith("ц")) add("${st.dropLast(1)}т")
            }
            for (c in cands) {
                val b = beLex(c).firstOrNull { it.pos in FALLBACK_POS } ?: continue
                val caseId = rule.features["case"]?.uppercase(Locale.ROOT)?.let { "be:case:$it" }
                val cids = if (caseId != null) listOf(caseId) else emptyList()
                return buildBeEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards = enrichCardsBe(cardsForIds(cids), norm, b.pos),
                        subpos = rule.label,
                        features = rule.features,
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val INF_ENDINGS = listOf("ць", "ці", "чы")
        private val PAST_ENDINGS = listOf("ў", "ла", "ло", "лі")
        private val SYABRA_VOC_PREVS = setOf("прывітанне", "добры", "дзякуй", "пакуль", ",")
        private val PREP_TARGET_POS = setOf("noun", "adj", "pron")
        private val CORE_FEAT_TAGS = listOf("NOM", "ACC", "GEN", "LOC", "INS", "PRS")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val PRES_INF_ENDINGS = listOf("аць", "яць", "іць", "ыць", "ваць", "ець", "ць")
        private val FALLBACK_POS = setOf("noun", "adj", "propn")
    }
}
