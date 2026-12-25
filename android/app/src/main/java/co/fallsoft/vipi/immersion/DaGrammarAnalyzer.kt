package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.DaGrammarRules.AUX_FORMS_DA
import co.fallsoft.vipi.immersion.DaGrammarRules.CLOSED_EXACT_DA
import co.fallsoft.vipi.immersion.DaGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.DaGrammarRules.MODAL_PARTICLES_DA
import co.fallsoft.vipi.immersion.DaGrammarRules.MORPH_RULES_DA
import co.fallsoft.vipi.immersion.DaGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.DaGrammarRules.TOKEN_RE_DA
import co.fallsoft.vipi.immersion.DaGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.DaGrammarRules.foldDa
import co.fallsoft.vipi.immersion.DaGrammarRules.foldDaPhrase
import co.fallsoft.vipi.immersion.DaGrammarRules.humanDaFeats
import java.io.File
import java.util.Locale

/** Offline Danish (`da`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class DaGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("da", dbFile))

    private fun daLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 600, useColloquialOrder = true)

    private fun daInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_DA) { v, st, en ->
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "da:pos:propn_num")
                else -> {
                    val wi = p2w[pi] ?: 0
                    val prevRaw = if (wi > 0) rawPieces[wordIdxs[wi - 1]].raw else ""
                    val nextRaw =
                        if (wi + 1 < wordIdxs.size) rawPieces[wordIdxs[wi + 1]].raw else ""
                    val pnorm = foldDaPhrase(piece.raw)
                    var rm = support.regMarkers[pnorm]
                    if (rm != null && pnorm == "na" && piece.raw.lowercase(Locale.ROOT) != "nå")
                        rm = null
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
        val joined = wToks.joinToString(" ") { foldDaPhrase(it.raw) }
        val phrases = matchPhrases(joined)
        val constructions = detectConstructions(tokens, wToks)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun looksLikeInfinitive(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val wn = foldDa(wordRaw)
        if (wn in COMMON_INF_DA) return true
        return daLex(wn).any { it.pos == "verb" } ||
            daInfl(wn).any { it.pos == "verb" && "NFIN" in it.features }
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
            low in MODAL_PARTICLES_DA -> push("da:part:modal", front = true)
            low in setOf("ikke", "aldrig", "ingen", "intet") -> push("da:neg:ikke", front = true)
            (low == "en" || low == "et") && pos == "det" -> push("da:art:indef", front = true)
            pos == "aux" -> push("da:aux:modal", front = true)
        }
        if (out.isNotEmpty()) return out
        when {
            pos == "prep" -> push("da:prep:core")
            pos in setOf("conj", "conj_sub") -> push("da:conj:core")
            pos == "pron" -> push("da:pron:core")
            pos == "det" -> push("da:det:core")
            pos == "adj" -> push("da:pos:adj")
            pos in setOf("adv", "part", "intj") -> push("da:pos:adv")
            pos in setOf("propn", "num") -> push("da:pos:propn_num")
            pos == "verb" -> push(if (low.endsWith("r")) "da:tense:PRS" else "da:form:NFIN")
            else -> push("da:pos:noun")
        }
        return out
    }

    private fun splitCompound(norm: String): Pair<List<Pair<String, GrammarLexRow>>, String>? {
        for (ds in listOf("ene", "rne", "en", "et")) {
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
                    daLex(sub).firstOrNull {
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

    private fun tryDaMorphFallback(raw: String, norm: String): UniversalEntry? {
        tryDaGenOrSPassive(raw, norm)?.let {
            return it
        }
        for (rule in MORPH_RULES_DA) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 3) continue
            val st = norm.dropLast(rule.suffix.length)
            for (rep in rule.reps) {
                val b = daLex(st + rep).firstOrNull { it.pos in rule.wantPos } ?: continue
                val useCid =
                    if (b.pos == "verb" && rule.suffix == "er") "da:tense:PRS" else rule.cardId
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss =
                            if (rule.features["def"] != null) "the ${b.shortGloss}".take(18)
                            else b.shortGloss,
                        senses = splitSenses(b.senses),
                        cards = cardsForIds(useCid),
                        subpos = rule.subpos,
                        morphemes =
                            listOf(
                                MorphemePiece(
                                    raw.dropLast(rule.suffix.length),
                                    b.shortGloss,
                                    b.pos,
                                ),
                                MorphemePiece(
                                    raw.takeLast(rule.suffix.length),
                                    rule.subpos,
                                    "suffix",
                                ),
                            ),
                        features = rule.features,
                        meta =
                            V2NotesConcepts(
                                extraNote = "${b.lemma} + -${rule.suffix} (${rule.subpos}).",
                                extraConcepts =
                                    if (rule.features["def"] != null) listOf("da:suffixed_definite")
                                    else emptyList(),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun tryDaGenOrSPassive(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 4 || !norm.endsWith("s") || norm.endsWith("ss")) return null
        val stem = norm.dropLast(1)
        val stInfl = daInfl(stem).firstOrNull { it.pos == "noun" }
        if (stInfl != null) {
            val b = daLex(foldDa(stInfl.lemma)).firstOrNull()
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
                    cards = cardsForIds("da:case:GEN_S"),
                    subpos = "def gen (-s)",
                    morphemes =
                        listOf(
                            MorphemePiece(raw.dropLast(1), shortBase, "noun"),
                            MorphemePiece("s", "’s (gen.)", "clitic"),
                        ),
                    features = feats,
                    meta =
                        V2NotesConcepts(
                            extraNote = "Danish possessive -s on ${stInfl.lemma} (no apostrophe!).",
                            extraConcepts = listOf("da:suffixed_definite"),
                        ),
                )
            )
        }
        val b = daLex(stem).firstOrNull { it.pos in setOf("noun", "propn", "verb") } ?: return null
        if (b.pos == "verb") {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = "be ${b.shortGloss}".take(18),
                    senses = listOf("synthetic -s passive of ${b.lemma} (${b.shortGloss})"),
                    cards = cardsForIds("da:voice:s_pass"),
                    subpos = "-s passive",
                    morphemes =
                        listOf(
                            MorphemePiece(raw.dropLast(1), b.shortGloss, "verb"),
                            MorphemePiece("s", "passive", "suffix"),
                        ),
                    features = mapOf("voice" to "pass"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Synthetic Danish -s passive of ${b.lemma}.",
                            extraConcepts = listOf("da:s_passive_bli"),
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
                cards = cardsForIds("da:case:GEN_S"),
                subpos = "gen (-s)",
                morphemes =
                    listOf(
                        MorphemePiece(raw.dropLast(1), b.shortGloss, b.pos),
                        MorphemePiece("s", "’s (gen.)", "clitic"),
                    ),
                features = mapOf("case" to "gen"),
                meta =
                    V2NotesConcepts(
                        extraNote = "Danish possessive -s on ${b.lemma} (no apostrophe!)."
                    ),
            )
        )
    }

    private fun analyzeWord(raw: String, prevRaw: String, nextRaw: String): UniversalEntry? {
        val low = foldDa(raw)
        val prevLow = foldDa(prevRaw)
        val nextLow = foldDa(nextRaw)

        analyzeContextFunc(raw, low, prevRaw, prevLow, nextRaw, nextLow)?.let {
            return it
        }
        analyzeAuxOrClosed(raw, low, nextRaw, nextLow)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, prevRaw, prevLow)?.let {
            return it
        }
        tryCompound(raw, low)?.let {
            return it
        }
        tryDaMorphFallback(raw, low)?.let {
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
                    cards = cardsForIds("da:pos:propn_num"),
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
        prevRaw: String,
        prevLow: String,
        nextRaw: String,
        nextLow: String,
    ): UniversalEntry? {
        if (low == "at") return analyzeDaAt(raw, nextRaw, nextLow)
        if (low == "der") return analyzeDaDer(raw, prevRaw, nextLow)
        if (low == "som") return analyzeDaSom(raw, nextLow)
        if (raw == "I" && prevRaw.isNotEmpty()) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "I",
                    pos = "pron",
                    shortGloss = "you all (2pl)",
                    senses =
                        listOf(
                            "2nd-person plural subject pronoun I (always capitalized in Danish!)"
                        ),
                    cards = cardsForIds("da:pron:core"),
                    subpos = "2pl",
                    morphemes = listOf(MorphemePiece(raw, "you all", "pron")),
                    features = mapOf("per" to "2", "num" to "pl"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Capitalized I = plural ‘you all’ (distinct from lowercase preposition i ‘in’!)."
                        ),
                )
            )
        }
        if (low == "ved" && prevLow in setOf("jeg", "du", "han", "hun", "vi", "de", "man", "det")) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "vide",
                    pos = "verb",
                    shortGloss = "know",
                    senses = listOf("present tense of vide (‘to know’)"),
                    cards = cardsForIds("da:tense:PRS"),
                    subpos = "pres",
                    morphemes = listOf(MorphemePiece(raw, "know", "verb")),
                    features = mapOf("tense" to "pres"),
                )
            )
        }
        return null
    }

    private fun analyzeDaAt(raw: String, nextRaw: String, nextLow: String): UniversalEntry {
        val isInf = looksLikeInfinitive(nextRaw) && nextLow !in AT_SUBJ_BLOCK_DA
        val ap = if (isInf) "part" else "conj_sub"
        val unote = firstUsageNote(daLex("at"))
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "at",
                pos = ap,
                shortGloss = if (isInf) "to (inf.)" else "that",
                senses =
                    listOf(
                        if (isInf) "infinitive marker at before verb"
                        else "subordinating conjunction ‘that’"
                    ),
                cards = cardsForIds(if (isInf) "da:form:NFIN" else "da:conj:core"),
                subpos = if (isInf) "inf marker" else "sub conj",
                morphemes = listOf(MorphemePiece(raw, if (isInf) "to" else "that", ap)),
                features = if (isInf) mapOf("form" to "inf") else emptyMap(),
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun analyzeDaDer(raw: String, prevRaw: String, nextLow: String): UniversalEntry {
        val nxtIsV =
            nextLow in AUX_FORMS_DA ||
                nextLow in DER_VERBS_DA ||
                daInfl(nextLow).any { it.pos == "verb" && "IMP" !in it.features }
        val dp = if (nxtIsV || prevRaw.isEmpty()) "pron" else "adv"
        val unote = firstUsageNote(daLex("der"))
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "der",
                pos = dp,
                shortGloss = if (dp == "pron") "there (is) / who" else "there",
                senses =
                    listOf(
                        if (dp == "pron")
                            "expletive ‘there’ or subject relative pronoun ‘who/which’"
                        else "place adverb ‘there’"
                    ),
                cards = cardsForIds(if (dp == "pron") "da:pron:core" else "da:pos:adv"),
                subpos = if (dp == "pron") "expl/rel" else "place",
                morphemes =
                    listOf(MorphemePiece(raw, if (dp == "pron") "there/who" else "there", dp)),
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun analyzeDaSom(raw: String, nextLow: String): UniversalEntry {
        val nxtIsV =
            nextLow in AUX_FORMS_DA ||
                nextLow in setOf("jeg", "du", "han", "hun", "vi", "de", "man", "ikke", "der") ||
                daInfl(nextLow).any { it.pos == "verb" && "IMP" !in it.features }
        val sp = if (nxtIsV) "pron" else "prep"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "som",
                pos = sp,
                shortGloss = if (sp == "pron") "who / which" else "as / like",
                senses =
                    listOf(
                        if (sp == "pron") "relative pronoun ‘who/which/that’"
                        else "preposition ‘as / like’"
                    ),
                cards = cardsForIds(if (sp == "pron") "da:pron:core" else "da:prep:core"),
                subpos = if (sp == "pron") "rel" else "",
                morphemes =
                    listOf(MorphemePiece(raw, if (sp == "pron") "who/which" else "as/like", sp)),
                meta =
                    V2NotesConcepts(
                        extraConcepts =
                            if (sp == "pron") listOf("core:relative_clause") else emptyList()
                    ),
            )
        )
    }

    private fun analyzeAuxOrClosed(
        raw: String,
        low: String,
        nextRaw: String,
        nextLow: String,
    ): UniversalEntry? {
        AUX_FORMS_DA[low]?.let { a ->
            var ap = a.pos
            if (low == "har" || low == "havde") {
                val nxtPtcp =
                    nextLow in HAR_PTCP_HINTS_DA || daInfl(nextLow).any { "V.PTCP" in it.features }
                if (!nxtPtcp) ap = "verb"
            }
            val cid =
                when {
                    a.features["tense"] == "past" -> "da:tense:PST"
                    a.features["form"] == "ptcp" -> "da:form:PTCP"
                    a.features["form"] == "inf" -> "da:form:NFIN"
                    else -> "da:tense:PRS"
                }
            val unote = firstUsageNote(daLex(a.lemma))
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
                                if (a.lemma == "blive") listOf("da:s_passive_bli") else emptyList(),
                        ),
                )
            )
        }
        CLOSED_EXACT_DA[low]?.let { c ->
            var cp = c.pos
            var clem = c.lemma
            if (low in setOf("det", "den", "de")) {
                if (isDaDetContext(nextRaw, nextLow)) {
                    cp = "det"
                    clem = "den"
                } else {
                    cp = "pron"
                    clem = if (low == "de") "de" else if (low == "det") "det" else "den"
                }
            }
            val unote = firstUsageNote(daLex(foldDa(clem)))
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
                                if (low in MODAL_PARTICLES_DA) listOf("da:modal_particles")
                                else emptyList(),
                        ),
                )
            )
        }
        return null
    }

    private fun isDaDetContext(nextRaw: String, nextLow: String): Boolean {
        if (nextRaw.isEmpty() || nextLow in AUX_FORMS_DA) return false
        if (CLOSED_EXACT_DA[nextLow]?.pos in setOf("adj", "num") || nextLow in DET_ADJ_HINTS_DA)
            return true
        if (nextLow in CLOSED_EXACT_DA) return false
        val nxtL = daLex(nextLow)
        if (nxtL.isNotEmpty() && nxtL[0].pos in setOf("adj", "noun", "num")) return true
        val nxtI = daInfl(nextLow)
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
        val afterDet = prevLow in AFTER_DET_DA
        val afterAux = prevLow in AFTER_AUX_DA
        val bestLex = daLex(low).firstOrNull()
        val bestInfl = pickBestDaInfl(low, prevRaw, bestLex, afterAux, afterDet)
        if (bestInfl != null && shouldUseDaInfl(bestLex, bestInfl, afterAux, afterDet)) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (bestLex != null) return buildLexEntry(raw, low, bestLex, bestInfl)
        return null
    }

    private fun pickBestDaInfl(
        low: String,
        prevRaw: String,
        bestLex: GrammarLexRow?,
        afterAux: Boolean,
        afterDet: Boolean,
    ): GrammarInflRow? {
        var inflAll = daInfl(low)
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
                    { if (it.pos == "verb") 0 else 1 },
                )
            )
            .firstOrNull()
    }

    private fun shouldUseDaInfl(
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
        val lemLex = daLex(foldDa(row.lemma))
        val base = lemLex.firstOrNull { it.pos == row.pos } ?: lemLex.firstOrNull()
        val fr = humanDaFeats(row.features, surf = raw)
        val short = base?.shortGloss ?: row.lemma
        val unote = base?.usageNotes.orEmpty()
        val extraC =
            if (fr.features["def"] == "def") listOf("da:suffixed_definite")
            else if (fr.features["voice"] == "pass") listOf("da:s_passive_bli") else emptyList()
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
            if (row.subpos == "en" || row.subpos == "et") mapOf("gen" to row.subpos) else emptyMap()
        var cards = emptyList<UniversalCard>()
        var fLbl = row.subpos
        if (row.pos == "verb" && bestInfl != null) {
            val fr = humanDaFeats(bestInfl.features, surf = raw)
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
                            if (row.pos == "noun") listOf("da:suffixed_definite") else emptyList(),
                    ),
            )
        )
    }

    private fun tryCompound(raw: String, low: String): UniversalEntry? {
        val (pieces, defSuf) = splitCompound(low) ?: return null
        val head = pieces.last().second
        val morphs = pieces.map { (s, r) -> MorphemePiece(s, r.shortGloss, r.pos) }.toMutableList()
        if (defSuf.isNotEmpty()) morphs += MorphemePiece(defSuf, "the (def.)", "suffix")
        val cids = mutableListOf("da:pos:compound")
        if (defSuf.isNotEmpty() && "da:art:def_en" in support.cards) {
            cids +=
                when (defSuf) {
                    "ene",
                    "rne" -> "da:art:def_pl"
                    "et" -> "da:art:def_et"
                    else -> "da:art:def_en"
                }
        }
        val fd = LinkedHashMap<String, String>()
        fd["compound"] = "yes"
        if (defSuf.isNotEmpty()) fd["def"] = "def"
        if (head.subpos == "en" || head.subpos == "et") fd["gen"] = head.subpos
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
                        extraConcepts = listOf("da:compound_nouns"),
                    ),
            )
        )
    }

    companion object {
        private val COMMON_INF_DA =
            setOf(
                "være",
                "have",
                "blive",
                "gøre",
                "gå",
                "komme",
                "se",
                "sige",
                "tage",
                "give",
                "få",
                "bo",
                "læse",
                "lære",
                "arbejde",
                "spise",
                "hjælpe",
                "købe",
                "rejse",
                "skrive",
                "lave",
            )
        private val AT_SUBJ_BLOCK_DA =
            setOf(
                "jeg",
                "du",
                "han",
                "hun",
                "vi",
                "de",
                "det",
                "den",
                "der",
                "man",
                "ikke",
                "alle",
                "flere",
                "mange",
                "ingen",
                "en",
                "et",
            )
        private val DER_VERBS_DA =
            setOf(
                "ikke",
                "findes",
                "står",
                "ligger",
                "kommer",
                "går",
                "bor",
                "arbejder",
                "sker",
                "gives",
            )
        private val HAR_PTCP_HINTS_DA =
            setOf(
                "været",
                "haft",
                "blevet",
                "fået",
                "gået",
                "set",
                "gjort",
                "sagt",
                "lagt",
                "kommet",
                "skrevet",
                "sendt",
                "taget",
                "givet",
                "ikke",
                "ofte",
                "altid",
                "aldrig",
                "allerede",
                "også",
                "lige",
                "jo",
                "vel",
                "nok",
            )
        private val DET_ADJ_HINTS_DA =
            setOf(
                "store",
                "nye",
                "gamle",
                "første",
                "sidste",
                "fleste",
                "bedste",
                "mange",
                "andre",
                "samme",
                "hele",
                "danske",
                "egen",
                "egne",
                "anden",
                "andet",
                "flere",
            )
        private val AFTER_DET_DA =
            setOf(
                "en",
                "et",
                "den",
                "det",
                "de",
                "denne",
                "dette",
                "disse",
                "min",
                "mit",
                "mine",
                "din",
                "dit",
                "dine",
                "sin",
                "sit",
                "sine",
                "hans",
                "hendes",
                "vores",
                "deres",
                "mange",
                "flere",
                "alle",
                "ingen",
                "hver",
                "hvert",
                "i",
                "på",
                "til",
                "fra",
                "med",
                "af",
                "om",
                "for",
            )
        private val AFTER_AUX_DA =
            setOf(
                "har",
                "havde",
                "er",
                "var",
                "bliver",
                "blev",
                "kan",
                "kunne",
                "vil",
                "ville",
                "skal",
                "skulle",
                "må",
                "måtte",
                "at",
            )
    }
}
