package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.NbGrammarRules.AUX_FORMS_NB
import co.fallsoft.vipi.immersion.NbGrammarRules.CLOSED_EXACT_NB
import co.fallsoft.vipi.immersion.NbGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.NbGrammarRules.MODAL_PARTICLES_NB
import co.fallsoft.vipi.immersion.NbGrammarRules.MORPH_RULES_NB
import co.fallsoft.vipi.immersion.NbGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.NbGrammarRules.TOKEN_RE_NB
import co.fallsoft.vipi.immersion.NbGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.NbGrammarRules.foldNb
import co.fallsoft.vipi.immersion.NbGrammarRules.foldNbPhrase
import co.fallsoft.vipi.immersion.NbGrammarRules.humanNbFeats
import java.io.File
import java.util.Locale

/**
 * Offline Norwegian Bokmål (`nb` / `no`) grammar & concept-graph analyzer backed by
 * `vipi-grammar-db-2`.
 */
internal class NbGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("nb", dbFile))

    private fun nbLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 600, useColloquialOrder = true)

    private fun nbInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_NB) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        LETTER_RE.containsMatchIn(v) -> "word"
                        isAsciiDigits(v) -> "num_tok"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }
        val wordIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val p2w = HashMap<Int, Int>(wordIdxs.size)
        for ((ord, pi) in wordIdxs.withIndex()) p2w[pi] = ord

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "nb:pos:propn_num")
                else -> {
                    val wi = p2w[pi] ?: 0
                    val prevRaw = if (wi > 0) rawPieces[wordIdxs[wi - 1]].raw else ""
                    val nextRaw =
                        if (wi + 1 < wordIdxs.size) rawPieces[wordIdxs[wi + 1]].raw else ""
                    val rm = support.regMarkers[foldNbPhrase(piece.raw)]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim = analyzeWord(piece.raw, prevRaw, nextRaw)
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

        val wToks = tokens.filter { it.kind == "word" }
        val joined = wToks.joinToString(" ") { foldNbPhrase(it.raw) }
        val phrases = matchPhrases(joined)
        val constructions = detectConstructions(tokens, wToks)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCards(
        base: List<UniversalCard>,
        low: String,
        pos: String,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        when {
            low in MODAL_PARTICLES_NB -> push("nb:part:modal", front = true)
            low in setOf("ikke", "aldri", "ingen", "ingenting") -> push("nb:neg:ikke", front = true)
            low in setOf("en", "ei", "et") && pos == "det" -> push("nb:art:indef", front = true)
            low == "å" && pos == "part" -> push("nb:form:NFIN", front = true)
            pos == "aux" -> push("nb:aux:modal", front = true)
        }
        if (out.isNotEmpty()) return out
        when {
            pos == "prep" -> push("nb:prep:core")
            pos in setOf("conj", "conj_sub") -> push("nb:conj:core")
            pos == "pron" -> push("nb:pron:core")
            pos == "det" -> push("nb:det:core")
            pos == "adj" -> push("nb:pos:adj")
            pos in setOf("adv", "part", "intj") -> push("nb:pos:adv")
            pos in setOf("propn", "num") -> push("nb:pos:propn_num")
            pos == "verb" -> push(if (low.endsWith("r")) "nb:tense:PRS" else "nb:form:NFIN")
            else -> push("nb:pos:noun")
        }
        return out
    }

    private fun splitCompound(norm: String): Pair<List<Pair<String, GrammarLexRow>>, String>? {
        for (ds in listOf("ene", "en", "et", "a")) {
            if (norm.length >= 8 && norm.endsWith(ds)) {
                val cand = norm.dropLast(ds.length)
                if (cand.length >= 6) {
                    val res = dpSplit(cand)
                    if (res != null) return res to ds
                }
            }
        }
        val res = dpSplit(norm) ?: return null
        return res to ""
    }

    private fun dpSplit(norm: String): List<Pair<String, GrammarLexRow>>? {
        val n = norm.length
        if (n !in 6..34) return null
        val scores = DoubleArray(n + 1) { -1e9 }
        val prevIdx = IntArray(n + 1) { -1 }
        val pSub = arrayOfNulls<String>(n + 1)
        val pRow = arrayOfNulls<GrammarLexRow>(n + 1)
        scores[0] = 0.0
        for (i in 0 until n) {
            if (scores[i] <= -1e8) continue
            for (len in minOf(16, n - i) downTo 3) {
                val sub = norm.substring(i, i + len)
                val top =
                    nbLex(sub).firstOrNull {
                        it.pos in setOf("noun", "adj", "verb") && it.freqRank < 85000
                    } ?: continue
                val sc = len * len * 1.4 + if (top.pos == "noun") 1.6 else 0.0
                if (scores[i] + sc > scores[i + len]) {
                    scores[i + len] = scores[i] + sc
                    prevIdx[i + len] = i
                    pSub[i + len] = sub
                    pRow[i + len] = top
                }
                val end = i + len + 1
                if (
                    end < n &&
                        (norm[i + len] == 's' || norm[i + len] == 'e') &&
                        scores[i] + sc - 0.5 > scores[end]
                ) {
                    scores[end] = scores[i] + sc - 0.5
                    prevIdx[end] = i
                    pSub[end] = sub
                    pRow[end] = top
                }
            }
        }
        if (scores[n] <= -1e8) return null
        val out = mutableListOf<Pair<String, GrammarLexRow>>()
        var cur = n
        while (cur > 0) {
            val prev = prevIdx[cur]
            val sub = pSub[cur]
            val row = pRow[cur]
            if (prev < 0 || sub == null || row == null) return null
            out += sub to row
            cur = prev
        }
        out.reverse()
        return if (out.size in 2..5) out else null
    }

    private fun tryNbMorphFallback(raw: String, norm: String): UniversalEntry? {
        if (norm.startsWith("kjempe") && norm.length >= 9) {
            val tail = norm.substring(6)
            val tRows =
                nbLex(tail).ifEmpty {
                    if (tail.endsWith("t") || tail.endsWith("e")) nbLex(tail.dropLast(1))
                    else emptyList()
                }
            val b = tRows.firstOrNull()
            if (b != null) {
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = norm,
                        pos = b.pos,
                        shortGloss = "super ${b.shortGloss}".take(18),
                        senses = listOf("kjempe- (‘giant / super’) + ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds("nb:pos:compound"),
                        subpos = "kjempe- intensifier",
                        morphemes =
                            listOf(
                                MorphemePiece("kjempe", "super / giant", "prefix"),
                                MorphemePiece(raw.substring(6), b.shortGloss, b.pos),
                            ),
                        features = mapOf("compound" to "yes", "register" to "colloquial"),
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Productive Norwegian intensifier prefix kjempe- + ${b.lemma}.",
                                extraConcepts = listOf("nb:compound_nouns"),
                            ),
                    )
                )
            }
        }
        tryNbGenOrSPassive(raw, norm)?.let {
            return it
        }
        for (rule in MORPH_RULES_NB) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 3) continue
            val st = norm.dropLast(rule.suffix.length)
            for (rep in rule.reps) {
                val b = nbLex(st + rep).firstOrNull { it.pos in rule.wantPos } ?: continue
                val isVPast = b.pos == "verb" && rule.suffix == "et"
                val useCid =
                    if (isVPast) "nb:tense:PST"
                    else if (b.pos == "verb" && rule.suffix == "er") "nb:tense:PRS" else rule.cardId
                val useFd = if (isVPast) mapOf("tense" to "past") else rule.features
                val lbl = if (isVPast) "past" else rule.subpos
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss =
                            if (useFd["def"] != null) "the ${b.shortGloss}".take(18)
                            else b.shortGloss,
                        senses = splitSenses(b.senses),
                        cards = cardsForIds(useCid),
                        subpos = lbl,
                        morphemes =
                            listOf(
                                MorphemePiece(
                                    raw.dropLast(rule.suffix.length),
                                    b.shortGloss,
                                    b.pos,
                                ),
                                MorphemePiece(raw.takeLast(rule.suffix.length), lbl, "suffix"),
                            ),
                        features = useFd,
                        meta =
                            V2NotesConcepts(
                                extraNote = "${b.lemma} + -${rule.suffix} ($lbl).",
                                extraConcepts =
                                    if (useFd["def"] != null) listOf("nb:double_definiteness")
                                    else emptyList(),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun tryNbGenOrSPassive(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 4 || !norm.endsWith("s") || norm.endsWith("ss")) return null
        val stem = norm.dropLast(1)
        val stInfl = nbInfl(stem).firstOrNull { it.pos == "noun" }
        if (stInfl != null) {
            val b = nbLex(foldNb(stInfl.lemma)).firstOrNull()
            val shortBase = b?.shortGloss ?: stInfl.lemma
            val feats = LinkedHashMap<String, String>()
            feats["case"] = "gen"
            if ("DEF" in stInfl.features) feats["def"] = "def"
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = stInfl.lemma,
                    pos = "noun",
                    shortGloss = "$shortBase’s".take(18),
                    senses = listOf("genitive/possessive -s of ${stInfl.lemma}"),
                    cards = cardsForIds("nb:case:GEN_S"),
                    subpos = "def gen (-s)",
                    morphemes =
                        listOf(
                            MorphemePiece(raw.dropLast(1), shortBase, "noun"),
                            MorphemePiece("s", "’s (gen.)", "clitic"),
                        ),
                    features = feats,
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Norwegian possessive -s on ${stInfl.lemma} (no apostrophe!).",
                            extraConcepts = listOf("nb:double_definiteness"),
                        ),
                )
            )
        }
        val b = nbLex(stem).firstOrNull { it.pos in setOf("noun", "propn", "verb") } ?: return null
        if (b.pos == "verb") {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = "be ${b.shortGloss}".take(18),
                    senses = listOf("synthetic -s passive of ${b.lemma} (${b.shortGloss})"),
                    cards = cardsForIds("nb:voice:s_pass"),
                    subpos = "-s passive",
                    morphemes =
                        listOf(
                            MorphemePiece(raw.dropLast(1), b.shortGloss, "verb"),
                            MorphemePiece("s", "passive", "suffix"),
                        ),
                    features = mapOf("voice" to "pass"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Synthetic Norwegian -s passive of ${b.lemma}.",
                            extraConcepts = listOf("nb:s_passive_bli"),
                        ),
                )
            )
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = "${b.shortGloss}’s".take(18),
                senses = listOf("genitive/possessive -s of ${b.lemma}"),
                cards = cardsForIds("nb:case:GEN_S"),
                subpos = "gen (-s)",
                morphemes =
                    listOf(
                        MorphemePiece(raw.dropLast(1), b.shortGloss, b.pos),
                        MorphemePiece("s", "’s (gen.)", "clitic"),
                    ),
                features = mapOf("case" to "gen"),
                meta =
                    V2NotesConcepts(
                        extraNote = "Norwegian possessive -s on ${b.lemma} (no apostrophe!)."
                    ),
            )
        )
    }

    private fun analyzeWord(raw: String, prevRaw: String, nextRaw: String): UniversalEntry? {
        val low = foldNb(raw)
        val prevLow = foldNb(prevRaw)
        val nextLow = foldNb(nextRaw)

        analyzeContextFunc(raw, low, prevLow, nextLow)?.let {
            return it
        }
        analyzeAuxOrClosed(raw, low, nextRaw, nextLow)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, prevRaw, prevLow)?.let {
            return it
        }
        if (low.startsWith("kjempe") && low.length >= 9) {
            tryNbMorphFallback(raw, low)?.let {
                return it
            }
        }
        tryCompound(raw, low)?.let {
            return it
        }
        tryNbMorphFallback(raw, low)?.let {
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
                    cards = cardsForIds("nb:pos:propn_num"),
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw.take(18), "propn")),
                )
            )
        }
        return null
    }

    private fun analyzeContextFunc(
        raw: String,
        low: String,
        prevLow: String,
        nextLow: String,
    ): UniversalEntry? {
        if (low == "går" && prevLow != "i") {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "gå",
                    pos = "verb",
                    shortGloss = "goes / walks",
                    senses = listOf("present tense of gå (‘to go / walk’)"),
                    cards = cardsForIds("nb:tense:PRS"),
                    subpos = "pres",
                    morphemes = listOf(MorphemePiece(raw, "goes", "verb")),
                    features = mapOf("tense" to "pres"),
                )
            )
        }
        if (
            low == "si" &&
                (prevLow in setOf("å", "kan", "vil", "skal", "må", "bare") || nextLow == "ifra")
        ) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "si",
                    pos = "verb",
                    shortGloss = "say / tell",
                    senses = listOf("infinitive/imperative of si (‘to say / tell’)"),
                    cards = cardsForIds("nb:form:NFIN"),
                    subpos = "inf/imp",
                    morphemes = listOf(MorphemePiece(raw, "say", "verb")),
                    features = mapOf("form" to "inf"),
                )
            )
        }
        if (low == "som") {
            val nxtIsClause =
                nextLow in AUX_FORMS_NB ||
                    nextLow in SOM_CLAUSE_HINTS_NB ||
                    nbInfl(nextLow).any { it.pos == "verb" && "IMP" !in it.features }
            val sp = if (nxtIsClause) "conj_sub" else "prep"
            val unote = firstUsageNote(nbLex("som"))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "som",
                    pos = sp,
                    shortGloss = if (sp == "conj_sub") "who / which" else "as / like",
                    senses =
                        listOf(
                            if (sp == "conj_sub") "relative pronoun ‘who/which/that’"
                            else "preposition ‘as / like’"
                        ),
                    cards = cardsForIds(if (sp == "conj_sub") "nb:pron:core" else "nb:prep:core"),
                    subpos = if (sp == "conj_sub") "rel" else "",
                    morphemes =
                        listOf(
                            MorphemePiece(raw, if (sp == "conj_sub") "who/which" else "as/like", sp)
                        ),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts =
                                if (sp == "conj_sub") listOf("core:relative_clause")
                                else emptyList(),
                        ),
                )
            )
        }
        if (low == "om" && nextLow in OM_SUBJ_HINTS_NB) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "om",
                    pos = "conj_sub",
                    shortGloss = "whether / if",
                    senses = listOf("subordinating conjunction ‘whether / if’"),
                    cards = cardsForIds("nb:conj:core"),
                    subpos = "if/whether",
                    morphemes = listOf(MorphemePiece(raw, "if/whether", "conj_sub")),
                )
            )
        }
        return null
    }

    private fun analyzeAuxOrClosed(
        raw: String,
        low: String,
        nextRaw: String,
        nextLow: String,
    ): UniversalEntry? {
        AUX_FORMS_NB[low]?.let { a ->
            var ap = a.pos
            if (low == "har" || low == "hadde") {
                val nxtPtcp =
                    nextLow in HAR_PTCP_HINTS_NB || nbInfl(nextLow).any { "V.PTCP" in it.features }
                if (!nxtPtcp) ap = "verb"
            }
            val cid =
                when {
                    a.features["tense"] == "past" -> "nb:tense:PST"
                    a.features["form"] == "ptcp" -> "nb:form:PTCP"
                    a.features["form"] == "inf" -> "nb:form:NFIN"
                    else -> "nb:tense:PRS"
                }
            val unote = firstUsageNote(nbLex(a.lemma))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = a.lemma,
                    pos = ap,
                    shortGloss = a.gloss,
                    senses = listOf("${a.lemma} — ${a.subpos}"),
                    cards = enrichCards(cardsForIds(cid), low, ap),
                    subpos = a.subpos,
                    morphemes = listOf(MorphemePiece(raw, a.gloss, ap)),
                    features = a.features,
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            conceptPos = "verb",
                            extraConcepts =
                                if (a.lemma == "bli") listOf("nb:s_passive_bli") else emptyList(),
                        ),
                )
            )
        }
        CLOSED_EXACT_NB[low]?.let { c ->
            var cp = c.pos
            var clem = c.lemma
            if (low in setOf("det", "den", "de", "dette", "disse")) {
                if (isNbDetContext(nextRaw, nextLow)) {
                    cp = "det"
                    clem = if (low == "dette" || low == "disse") "denne" else "den"
                } else {
                    cp = "pron"
                    clem = if (low in setOf("de", "dette", "disse")) low else "den"
                }
            }
            val unote = firstUsageNote(nbLex(foldNb(clem)))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = clem,
                    pos = cp,
                    shortGloss = c.gloss,
                    senses = listOf("${c.gloss} ($clem)"),
                    cards = enrichCards(emptyList(), low, cp),
                    subpos = c.subpos,
                    morphemes = listOf(MorphemePiece(raw, c.gloss, cp)),
                    features = if (c.subpos.isNotEmpty()) mapOf("role" to c.subpos) else emptyMap(),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts =
                                if (low in MODAL_PARTICLES_NB) listOf("nb:modal_particles")
                                else emptyList(),
                        ),
                )
            )
        }
        return null
    }

    private fun isNbDetContext(nextRaw: String, nextLow: String): Boolean {
        if (nextRaw.isEmpty() || nextLow in AUX_FORMS_NB) return false
        if (CLOSED_EXACT_NB[nextLow]?.pos in setOf("adj", "num") || nextLow in DET_ADJ_HINTS_NB)
            return true
        if (nextLow in CLOSED_EXACT_NB) return false
        val nxtL = nbLex(nextLow)
        if (nxtL.isNotEmpty() && nxtL[0].pos in setOf("adj", "noun", "num")) return true
        val nxtI = nbInfl(nextLow)
        return nxtI.isNotEmpty() &&
            nxtI.any { it.pos == "adj" || it.pos == "noun" } &&
            nxtI.none { it.pos == "verb" }
    }

    private fun analyzeLexOrInfl(
        raw: String,
        low: String,
        prevRaw: String,
        prevLow: String,
    ): UniversalEntry? {
        val afterDet = prevLow in AFTER_DET_NB
        val afterAux = prevLow in AFTER_AUX_NB
        val lexAll = nbLex(low)
        val bestLex = lexAll.firstOrNull()
        if (
            raw.isNotEmpty() &&
                raw[0].isUpperCase() &&
                prevRaw.isNotEmpty() &&
                lexAll.any { it.pos == "propn" }
        ) {
            val pr = lexAll.first { it.pos == "propn" }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = pr.lemma,
                    pos = "propn",
                    shortGloss = pr.shortGloss,
                    senses = splitSenses(pr.senses),
                    cards = cardsForIds("nb:pos:propn_num"),
                    reading = pr.reading,
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, pr.shortGloss, "propn")),
                )
            )
        }
        val bestInfl = pickBestNbInfl(low, prevRaw, bestLex, afterAux, afterDet)
        if (bestInfl != null && shouldUseNbInfl(bestLex, bestInfl, afterAux, afterDet)) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (bestLex != null) return buildLexEntry(raw, low, bestLex, bestInfl)
        return null
    }

    private fun pickBestNbInfl(
        low: String,
        prevRaw: String,
        bestLex: GrammarLexRow?,
        afterAux: Boolean,
        afterDet: Boolean,
    ): GrammarInflRow? {
        var inflAll = nbInfl(low)
        if (
            inflAll.isNotEmpty() &&
                bestLex != null &&
                bestLex.pos in setOf("noun", "adj", "adv", "propn") &&
                prevRaw.isNotEmpty()
        ) {
            inflAll = inflAll.filter { !(it.pos == "verb" && "IMP" in it.features) }
        }
        return inflAll
            .sortedWith(
                compareBy(
                    {
                        if (afterAux && it.pos == "verb") 0
                        else if (afterDet && (it.pos == "noun" || it.pos == "adj")) 0 else 1
                    },
                    { if ("DEF" in it.features || "PASS" in it.features) 0 else 1 },
                    { if (it.pos == "verb" && "IMP" in it.features) 1 else 0 },
                    { nbLex(foldNb(it.lemma)).firstOrNull()?.freqRank ?: 999999 },
                    { if (it.pos == "verb") 0 else 1 },
                )
            )
            .firstOrNull()
    }

    private fun shouldUseNbInfl(
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
        afterAux: Boolean,
        afterDet: Boolean,
    ): Boolean {
        if (afterDet && bestLex != null && (bestLex.pos == "noun" || bestLex.pos == "adj"))
            return false
        if (bestLex == null || (afterAux && bestInfl.pos == "verb")) return true
        val diffLem = bestInfl.surf.lowercase(Locale.ROOT) != bestInfl.lemma.lowercase(Locale.ROOT)
        if (!diffLem) return false
        if ("DEF" in bestInfl.features || "PASS" in bestInfl.features) return true
        return bestLex.pos !in setOf("prep", "conj", "det", "pron", "adv", "intj")
    }

    private fun buildInflEntry(raw: String, low: String, row: GrammarInflRow): UniversalEntry {
        val lemLex = nbLex(foldNb(row.lemma))
        val base = lemLex.firstOrNull { it.pos == row.pos } ?: lemLex.firstOrNull()
        val fr = humanNbFeats(row.features, surf = raw)
        val short = base?.shortGloss ?: row.lemma
        val unote = base?.usageNotes.orEmpty()
        val extraC =
            if (fr.features["def"] == "def") listOf("nb:double_definiteness")
            else if (fr.features["voice"] == "pass") listOf("nb:s_passive_bli") else emptyList()
        val reading =
            if (base != null && row.surf.lowercase(Locale.ROOT) == base.surf.lowercase(Locale.ROOT))
                base.reading
            else ""
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss =
                    if (fr.features["def"] == "def" && row.pos == "noun") "the $short".take(18)
                    else short,
                senses = if (base != null) base.senses.split(" | ").take(3) else listOf(row.lemma),
                cards = enrichCards(cardsForIds(fr.cardIds), low, row.pos),
                reading = reading,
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
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { base?.etymo.orEmpty() },
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun buildLexEntry(
        raw: String,
        low: String,
        row: GrammarLexRow,
        bestInfl: GrammarInflRow?,
    ): UniversalEntry {
        var fDict: Map<String, String> =
            if (row.subpos in setOf("en", "ei", "et", "ei/en")) mapOf("gen" to row.subpos)
            else emptyMap()
        var cards = emptyList<UniversalCard>()
        var fLbl = row.subpos
        if (row.pos == "verb" && bestInfl != null) {
            val fr = humanNbFeats(bestInfl.features, surf = raw)
            fDict = fr.features
            cards = cardsForIds(fr.cardIds)
            fLbl = fr.label
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = enrichCards(cards, low, row.pos),
                reading = row.reading,
                subpos = fLbl,
                morphemes = listOf(MorphemePiece(raw, row.shortGloss, row.pos)),
                features = fDict,
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                        extraConcepts =
                            if (row.pos == "noun") listOf("nb:double_definiteness")
                            else emptyList(),
                    ),
            )
        )
    }

    private fun tryCompound(raw: String, low: String): UniversalEntry? {
        val (pieces, defSuf) = splitCompound(low) ?: return null
        val head = pieces.last().second
        val morphs = pieces.map { (s, r) -> MorphemePiece(s, r.shortGloss, r.pos) }.toMutableList()
        if (defSuf.isNotEmpty()) morphs += MorphemePiece(defSuf, "the (def.)", "suffix")
        val cids = mutableListOf("nb:pos:compound")
        if (defSuf.isNotEmpty()) {
            cids +=
                when (defSuf) {
                    "ene" -> "nb:art:def_pl"
                    "et" -> "nb:art:def_et"
                    "a" -> "nb:art:def_a"
                    else -> "nb:art:def_en"
                }
        }
        val fd = LinkedHashMap<String, String>()
        fd["compound"] = "yes"
        if (defSuf.isNotEmpty()) fd["def"] = "def"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = if (defSuf.isNotEmpty()) low.dropLast(defSuf.length) else low,
                pos = "noun",
                shortGloss = "${pieces.first().second.shortGloss} ${head.shortGloss}".take(18),
                senses = pieces.map { (s, r) -> "$s: ${r.shortGloss}" },
                cards = cardsForIds(cids),
                subpos = "compound${if (defSuf.isNotEmpty()) " +def" else ""}",
                morphemes = morphs,
                features = fd,
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Compound: ${pieces.joinToString(" + ") { it.first }}" +
                                if (defSuf.isNotEmpty()) " + -$defSuf" else "",
                        extraConcepts = listOf("nb:compound_nouns"),
                    ),
            )
        )
    }

    companion object {
        private val SOM_CLAUSE_HINTS_NB =
            setOf(
                "jeg",
                "du",
                "han",
                "hun",
                "vi",
                "dere",
                "de",
                "det",
                "man",
                "ikke",
                "ofte",
                "alltid",
                "aldri",
            )
        private val OM_SUBJ_HINTS_NB =
            setOf("jeg", "du", "han", "hun", "vi", "dere", "de", "det", "den", "man", "ikke")
        private val HAR_PTCP_HINTS_NB =
            setOf(
                "vært",
                "hatt",
                "blitt",
                "fått",
                "gått",
                "sett",
                "gjort",
                "sagt",
                "lagt",
                "kommet",
                "skrevet",
                "sendt",
                "tatt",
                "gitt",
                "lest",
                "ikke",
                "ofte",
                "alltid",
                "aldri",
                "allerede",
                "også",
                "bare",
                "jo",
                "vel",
                "nok",
            )
        private val DET_ADJ_HINTS_NB =
            setOf(
                "store",
                "nye",
                "gamle",
                "første",
                "siste",
                "fleste",
                "beste",
                "mange",
                "andre",
                "samme",
                "hele",
                "norske",
                "egen",
                "egne",
                "annen",
                "annet",
                "flere",
            )
        private val AFTER_DET_NB =
            setOf(
                "en",
                "ei",
                "et",
                "den",
                "det",
                "de",
                "denne",
                "dette",
                "disse",
                "min",
                "mi",
                "mitt",
                "mine",
                "din",
                "di",
                "ditt",
                "dine",
                "sin",
                "si",
                "sitt",
                "sine",
                "hans",
                "hennes",
                "vår",
                "vårt",
                "våre",
                "deres",
                "mange",
                "flere",
                "alle",
                "ingen",
                "hver",
                "i",
                "på",
                "til",
                "fra",
                "med",
                "av",
                "om",
                "for",
            )
        private val AFTER_AUX_NB =
            setOf(
                "har",
                "hadde",
                "er",
                "var",
                "blir",
                "ble",
                "kan",
                "kunne",
                "vil",
                "ville",
                "skal",
                "skulle",
                "må",
                "måtte",
                "å",
            )
    }
}
