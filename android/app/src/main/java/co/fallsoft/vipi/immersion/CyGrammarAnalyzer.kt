package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.CyGrammarRules.CLOSED_EXACT_CY
import co.fallsoft.vipi.immersion.CyGrammarRules.CY_AM_TRIGGERS
import co.fallsoft.vipi.immersion.CyGrammarRules.CY_ATTRIBUTION
import co.fallsoft.vipi.immersion.CyGrammarRules.CY_BOD_FORMS
import co.fallsoft.vipi.immersion.CyGrammarRules.CY_CLITIC_SPLIT_ORDER
import co.fallsoft.vipi.immersion.CyGrammarRules.CY_CLITIC_SUFFIXES
import co.fallsoft.vipi.immersion.CyGrammarRules.CY_CONJ_PREPS
import co.fallsoft.vipi.immersion.CyGrammarRules.CY_NM_TRIGGERS
import co.fallsoft.vipi.immersion.CyGrammarRules.CY_SM_TRIGGERS
import co.fallsoft.vipi.immersion.CyGrammarRules.CY_VERB_SUFFIX_RULES
import co.fallsoft.vipi.immersion.CyGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.CyGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.CyGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.CyGrammarRules.TOKEN_RE_CY
import co.fallsoft.vipi.immersion.CyGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.CyGrammarRules.foldCy
import co.fallsoft.vipi.immersion.CyGrammarRules.humanCyFeats
import co.fallsoft.vipi.immersion.CyGrammarRules.unmutateCandidatesCy
import java.io.File
import java.util.Locale

/** Offline Welsh (`cy`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class CyGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = CY_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("cy", dbFile))

    private fun cyLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun cyInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 20)

    private fun tokenizeCy(text: String): List<V2RawPiece> =
        scanStandardChunks(text, TOKEN_RE_CY) { v, st, en ->
            when {
                PUNCT_RE.matches(v) -> listOf(V2RawPiece("punct", v, st, en))
                NUM_RE.matches(v) -> listOf(V2RawPiece("num_tok", v, st, en))
                LETTER_RE.containsMatchIn(v) -> splitWelshClitic(v, st, en)
                else -> listOf(V2RawPiece("other", v, st, en))
            }
        }

    private fun splitWelshClitic(v: String, st: Int, en: Int): List<V2RawPiece> {
        val lowV = v.replace('’', '\'').lowercase(Locale.ROOT)
        if (lowV != "su'mae") {
            for (csuf in CY_CLITIC_SPLIT_ORDER) {
                if (lowV.endsWith(csuf) && v.length > csuf.length) {
                    val basePart = v.dropLast(csuf.length)
                    val cliticPart = v.takeLast(csuf.length)
                    val bl = basePart.length
                    return listOf(
                        V2RawPiece("word", basePart, st, st + bl),
                        V2RawPiece("word", cliticPart, st + bl, st + bl + cliticPart.length),
                    )
                }
            }
        }
        return listOf(V2RawPiece("word", v, st, en))
    }

    override fun explain(text: String): UniversalMessage {
        val rawPieces = tokenizeCy(text)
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "cy:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevLow =
                        if (wo > 0) {
                            rawPieces[wIdxs[wo - 1]].raw.replace('’', '\'').lowercase(Locale.ROOT)
                        } else ""
                    val nextLow =
                        if (wo + 1 < wIdxs.size) {
                            rawPieces[wIdxs[wo + 1]].raw.replace('’', '\'').lowercase(Locale.ROOT)
                        } else ""
                    val rm = support.regMarkers[foldCy(piece.raw)]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim =
                        analyzeWord(piece.raw, prevLow, nextLow)
                            ?: rm?.let { buildRegFallback(piece.raw, it) }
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

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawJoined = foldCy(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldCy(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rm.stdEquiv,
                pos = "intj",
                shortGloss = rm.stdEquiv.take(18),
                senses = listOf(rm.note),
                cards = cardsForIds("cy:pos:adv"),
                subpos = vLow,
                features = mapOf("register" to vLow),
                meta =
                    V2NotesConcepts(
                        extraNote = rm.note,
                        extraConcepts = listOf("core:register"),
                    ),
            )
        )
    }

    private fun enrichCards(
        base: List<UniversalCard>,
        pos: String,
        mut: String = "",
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        when (mut) {
            "soft" -> push("cy:mut:soft", front = true)
            "nasal" -> push("cy:mut:nasal", front = true)
            "aspirate" -> push("cy:mut:aspirate", front = true)
        }
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> "cy:prep:core"
                "conj",
                "conj_sub" -> "cy:conj:core"
                "pron" -> "cy:pron:core"
                "det" -> "cy:det:article"
                "adj" -> "cy:pos:adj"
                "adv",
                "part",
                "intj" -> "cy:pos:adv"
                "verb" -> "cy:verb:vn"
                "aux" -> "cy:verb:bod"
                else -> "cy:pos:noun"
            }
        push(fb)
        return out
    }

    private fun isMutationStubGloss(gloss: String): Boolean {
        val gl = gloss.lowercase(Locale.ROOT)
        return gl.startsWith("soft mutation") ||
            gl.startsWith("nasal mutation") ||
            gl.startsWith("aspirate mutation") ||
            gl.startsWith("mutated")
    }

    private fun mutCardId(mtype: String): String =
        when (mtype) {
            "soft" -> "cy:mut:soft"
            "nasal" -> "cy:mut:nasal"
            else -> "cy:mut:aspirate"
        }

    private fun mutTitle(mtype: String): String =
        when (mtype) {
            "soft" -> "Soft Mutation (Treiglad Meddal)"
            "nasal" -> "Nasal Mutation (Treiglad Trwynol)"
            else -> "Aspirate Mutation (Treiglad Llaes)"
        }

    private fun mutConcepts(mtype: String): List<String> =
        when (mtype) {
            "soft" -> listOf("cy:soft_mutation")
            "nasal",
            "aspirate" -> listOf("cy:nasal_aspirate_mutation")
            else -> emptyList()
        }

    private fun shouldSkipMutationCand(cand: CyMutationCand, prevLow: String): Boolean {
        if (cand.rule == "g → ∅" && prevLow !in CY_SM_TRIGGERS && prevLow !in ART_PREVS) return true
        if (
            cand.mutType == "nasal" &&
                (cand.rule == "b → m" || cand.rule == "d → n") &&
                prevLow !in CY_NM_TRIGGERS
        ) {
            return true
        }
        return false
    }

    private data class MutLexHit(
        val freqRank: Int,
        val idx: Int,
        val row: GrammarLexRow,
        val cand: CyMutationCand,
    )

    private fun tryReverseMutation(raw: String, low: String, prevLow: String): UniversalEntry? {
        if (low.length > 64) return null
        val cands = unmutateCandidatesCy(low, prevLow)
        val lexHits = mutableListOf<MutLexHit>()
        for ((idx, c) in cands.withIndex()) {
            if (shouldSkipMutationCand(c, prevLow)) continue
            val b =
                cyLex(foldCy(c.radicalLow)).firstOrNull {
                    it.pos in MUTABLE_POS && !isMutationStubGloss(it.shortGloss)
                }
            if (b != null) lexHits += MutLexHit(b.freqRank, idx, b, c)
        }
        if (lexHits.isNotEmpty()) {
            lexHits.sortWith(
                compareBy({ if (it.freqRank < 999999) 0 else 1 }, { it.freqRank }, { it.idx })
            )
            val best = lexHits[0]
            val b = best.row
            val c = best.cand
            val cards = enrichCards(cardsForIds(mutCardId(c.mutType)), b.pos, mut = c.mutType)
            val mTitle = mutTitle(c.mutType)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = b.pos,
                    shortGloss = b.shortGloss,
                    senses = listOf("$mTitle (${c.rule}) of ${b.lemma} (${b.shortGloss})"),
                    cards = cards,
                    subpos = "${c.mutType} mut. (${c.rule})",
                    morphemes =
                        listOf(
                            MorphemePiece(raw, "${b.shortGloss} ← ${b.lemma} (${c.rule})", b.pos)
                        ),
                    features = mapOf("mutation" to c.mutType, "mut_rule" to c.rule),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote =
                                "Welsh $mTitle: radical “${b.lemma}” mutates (${c.rule}) → “$raw”.",
                            extraConcepts = mutConcepts(c.mutType),
                        ),
                )
            )
        }
        return tryReverseMutationInfl(raw, prevLow, cands)
    }

    private fun tryReverseMutationInfl(
        raw: String,
        prevLow: String,
        cands: List<CyMutationCand>,
    ): UniversalEntry? {
        for (c in cands) {
            if (shouldSkipMutationCand(c, prevLow)) continue
            val row = cyInfl(foldCy(c.radicalLow)).firstOrNull { it.pos in MUTABLE_POS } ?: continue
            val lemAll = cyLex(foldCy(row.lemma))
            val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
            val fr = humanCyFeats(row.features)
            val fDict = LinkedHashMap(fr.features)
            fDict["mutation"] = c.mutType
            fDict["mut_rule"] = c.rule
            val cids = listOf(mutCardId(c.mutType)) + fr.cardIds
            val cards = enrichCards(cardsForIds(cids), row.pos, mut = c.mutType)
            val short = base?.shortGloss ?: row.lemma
            val mTitle = mutTitle(c.mutType)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = row.lemma,
                    pos = row.pos,
                    shortGloss = short,
                    senses = listOf("$mTitle (${c.rule}) of ${row.lemma} ($short)"),
                    cards = cards,
                    subpos = "${c.mutType} mut. (${c.rule})",
                    morphemes =
                        listOf(MorphemePiece(raw, "$short ← ${row.lemma} (${c.rule})", row.pos)),
                    features = fDict,
                    meta =
                        V2NotesConcepts(
                            usageNotes = base?.usageNotes.orEmpty(),
                            extraNote =
                                "Welsh $mTitle: radical “${row.lemma}” mutates (${c.rule}) → “$raw”.",
                            extraConcepts = mutConcepts(c.mutType),
                        ),
                )
            )
        }
        return null
    }

    private fun analyzeWord(raw: String, prevLow: String, nextLow: String): UniversalEntry? {
        val low = raw.replace('’', '\'').lowercase(Locale.ROOT)
        val norm = foldCy(raw)

        analyzeConjPrep(raw, norm)?.let {
            return it
        }
        analyzeCliticSuffix(raw, low, nextLow)?.let {
            return it
        }
        tryContextTriggeredMutation(raw, low, norm, prevLow)?.let {
            return it
        }
        analyzeClosed(raw, norm, prevLow, nextLow)?.let {
            return it
        }
        analyzeLexOrInfl(raw, norm, prevLow)?.let {
            return it
        }
        tryReverseMutation(raw, low, prevLow)?.let {
            return it
        }
        tryProductiveVerb(raw, norm)?.let {
            return it
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards = cardsForIds("cy:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun analyzeConjPrep(raw: String, norm: String): UniversalEntry? {
        val spec = CY_CONJ_PREPS[norm] ?: return null
        val cards = enrichCards(cardsForIds("cy:prep:conj"), "prep")
        val unote = cyLex(foldCy(spec.basePrep)).firstOrNull()?.usageNotes.orEmpty()
        val feats = LinkedHashMap(spec.features)
        feats["conj_prep"] = "yes"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = spec.basePrep,
                pos = "prep",
                shortGloss = spec.gloss,
                senses = listOf("conjugated preposition ${spec.basePrep} (${spec.gloss})"),
                cards = cards,
                subpos = "conj. prep.",
                morphemes = listOf(MorphemePiece(raw, "${spec.basePrep} + ${spec.gloss}", "prep")),
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote =
                            "Welsh conjugated form of preposition “${spec.basePrep}” (${spec.gloss}).",
                        extraConcepts = listOf("cy:conjugated_prepositions"),
                    ),
            )
        )
    }

    private fun analyzeCliticSuffix(raw: String, low: String, nextLow: String): UniversalEntry? {
        val spec = CY_CLITIC_SUFFIXES[low] ?: return null
        var rp = spec.pos
        if (low == "'n" && nextLow.isNotEmpty()) {
            val nxtLex = cyLex(foldCy(nextLow))
            if (nxtLex.isNotEmpty() && nxtLex[0].pos == "verb") rp = "aux"
        }
        val cards = enrichCards(cardsForIds(spec.cardIds), rp)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = spec.lemma,
                pos = rp,
                shortGloss = spec.gloss,
                senses = listOf("${spec.gloss} (${spec.lemma})"),
                cards = cards,
                subpos = "clitic",
                features = spec.features,
            )
        )
    }

    private fun tryContextTriggeredMutation(
        raw: String,
        low: String,
        norm: String,
        prevLow: String,
    ): UniversalEntry? {
        if (prevLow in NM_CTX_PREVS && low !in CLOSED_EXACT_CY) {
            val hit = tryReverseMutation(raw, low, prevLow)
            if (hit?.features?.get("mutation") == "nasal") return hit
        }
        if (
            prevLow in AM_CTX_PREVS &&
                (low.startsWith("ch") || low.startsWith("ph") || low.startsWith("th")) &&
                low != "chi"
        ) {
            val hit = tryReverseMutation(raw, low, prevLow)
            if (hit?.features?.get("mutation") == "aspirate") return hit
        }
        if (prevLow in CY_SM_TRIGGERS && low !in CLOSED_EXACT_CY) {
            val ownLex = cyLex(norm).filter { !isMutationStubGloss(it.shortGloss) }
            if (ownLex.isEmpty() || low in KNOWN_SM_OVERRIDES) {
                tryReverseMutation(raw, low, prevLow)?.let {
                    return it
                }
            }
        }
        return null
    }

    private fun analyzeClosed(
        raw: String,
        norm: String,
        prevLow: String,
        nextLow: String,
    ): UniversalEntry? {
        val spec = CLOSED_EXACT_CY[norm] ?: return null
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = LinkedHashMap(spec.features)
        var cids = spec.cardIds
        if (
            norm == "i" &&
                (prevLow in CY_BOD_FORMS || prevLow in I_SUBJ_PREVS || nextLow in I_SUBJ_NEXTS)
        ) {
            rp = "pron"
            rlem = "fi"
            rgl = "I (subject)"
            feats = linkedMapOf("per" to "1", "num" to "sg")
            cids = listOf("cy:pron:core")
        } else if (norm == "yn") {
            if (nextLow in YN_PREP_NEXTS) {
                rp = "prep"
                rgl = "in (+ Nasal Mut.)"
                cids = listOf("cy:mut:nasal", "cy:prep:core")
            } else if (nextLow.isNotEmpty()) {
                val nxtLex = cyLex(foldCy(nextLow))
                when {
                    nxtLex.isNotEmpty() && nxtLex[0].pos == "verb" -> {
                        rp = "aux"
                        rgl = "progressive aspect"
                        cids = listOf("cy:asp:yn")
                    }
                    nxtLex.isNotEmpty() &&
                        (nxtLex[0].pos == "noun" || nxtLex[0].pos == "propn") -> {
                        rp = "prep"
                        rgl = "in"
                        cids = listOf("cy:prep:core")
                    }
                }
            }
        }
        val cards = enrichCards(cardsForIds(cids), rp, mut = feats["mutation"].orEmpty())
        val unote = cyLex(foldCy(rlem)).firstOrNull()?.usageNotes.orEmpty()
        val exC =
            if (rlem == "bod" || rlem == "yn" || rlem == "wedi") {
                listOf("cy:bod_yn_wedi_aspect")
            } else emptyList()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rlem,
                pos = rp,
                shortGloss = rgl,
                senses = listOf("$rgl ($rlem)"),
                cards = cards,
                subpos = feats["tense"].orEmpty().ifEmpty { feats["mutation"].orEmpty() },
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = exC,
                    ),
            )
        )
    }

    private fun analyzeLexOrInfl(raw: String, norm: String, prevLow: String): UniversalEntry? {
        if (norm.length > 80) return null
        val lex = cyLex(norm)
        val infl = cyInfl(norm)
        val cleanLex = lex.filter { !isMutationStubGloss(it.shortGloss) }
        val bestLex = cleanLex.firstOrNull()
        val bestInfl =
            infl
                .sortedWith(
                    compareBy(
                        {
                            when {
                                "MUT_NM" in it.features && prevLow in CY_NM_TRIGGERS -> 0
                                "MUT_AM" in it.features && prevLow in CY_AM_TRIGGERS -> 0
                                "MUT_SM" in it.features && prevLow in CY_SM_TRIGGERS -> 0
                                else -> 1
                            }
                        },
                        { if (it.pos == "verb") 0 else 1 },
                    )
                )
                .firstOrNull()

        if (bestInfl != null && shouldUseInfl(bestLex, bestInfl)) {
            return buildInflEntry(raw, bestInfl)
        }
        if (bestLex != null) {
            val fDict = if (bestLex.pos == "verb") mapOf("form" to "vn") else emptyMap()
            val cards = enrichCards(emptyList(), bestLex.pos)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = bestLex.lemma,
                    pos = bestLex.pos,
                    shortGloss = bestLex.shortGloss,
                    senses = splitSenses(bestLex.senses),
                    cards = cards,
                    reading = bestLex.reading,
                    subpos = bestLex.subpos,
                    features = fDict,
                    meta =
                        V2NotesConcepts(
                            usageNotes = bestLex.usageNotes,
                            extraNote = bestLex.preferredNote,
                        ),
                )
            )
        }
        return null
    }

    private fun shouldUseInfl(bestLex: GrammarLexRow?, bestInfl: GrammarInflRow): Boolean {
        if (bestLex == null) return true
        return foldCy(bestInfl.surf) != foldCy(bestInfl.lemma) &&
            bestLex.pos !in CLOSED_POS &&
            ("MUT_" in bestInfl.features ||
                "PST" in bestInfl.features ||
                "FUT" in bestInfl.features ||
                "PL" in bestInfl.features)
    }

    private fun buildInflEntry(raw: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = cyLex(foldCy(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val fr = humanCyFeats(row.features)
        val mut = fr.features["mutation"].orEmpty()
        val cards = enrichCards(cardsForIds(fr.cardIds), row.pos, mut = mut)
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val unote = base?.usageNotes.orEmpty()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                subpos = fr.label,
                features = fr.features,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = mutConcepts(mut),
                    ),
            )
        )
    }

    private fun tryProductiveVerb(raw: String, norm: String): UniversalEntry? {
        if (norm.length > 64) return null
        for (rule in CY_VERB_SUFFIX_RULES) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length + 2) continue
            val st = norm.dropLast(rule.suffix.length)
            for (add in VERB_STEM_ADDS) {
                val b = cyLex(st + add).firstOrNull { it.pos == "verb" } ?: continue
                val lbl =
                    rule.features["tense"].orEmpty().ifEmpty { rule.features["mood"].orEmpty() }
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("$lbl of ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds(rule.cardId),
                        subpos = lbl,
                        features = rule.features,
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val MUTABLE_POS = setOf("noun", "adj", "verb", "propn")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val ART_PREVS = setOf("y", "yr", "'r")
        private val NM_CTX_PREVS = setOf("fy", "ym", "yng")
        private val AM_CTX_PREVS = setOf("a", "â", "gyda", "tri", "chwe")
        private val KNOWN_SM_OVERRIDES =
            setOf(
                "gi",
                "gath",
                "fawr",
                "fach",
                "dref",
                "dda",
                "ddrwg",
                "ardd",
                "gar",
                "goffi",
                "funud",
                "fwrdd",
                "fod",
                "fynd",
                "falch",
                "brydferth",
                "barod",
                "gwaith",
                "gaerdydd",
                "nghaerdydd",
                "nhy",
                "nhŷ",
                "mrawd",
            )
        private val I_SUBJ_PREVS =
            setOf(
                "es",
                "des",
                "gwnes",
                "gwela",
                "gwelais",
                "prynais",
                "gen",
                "arna",
                "wrtha",
                "dywedais",
            )
        private val I_SUBJ_NEXTS = setOf("'n", "yn", "wedi", "ddim", "eisiau", "di", "yma")
        private val YN_PREP_NEXTS =
            setOf(
                "y",
                "yr",
                "'r",
                "nhŷ",
                "nhy",
                "nghaerdydd",
                "mangor",
                "fy",
                "dy",
                "ei",
                "ein",
                "eich",
                "eu",
                "hyn",
                "hynny",
            )
        private val VERB_STEM_ADDS = listOf("", "u", "i", "io", "o", "a", "ed", "d")
    }
}
