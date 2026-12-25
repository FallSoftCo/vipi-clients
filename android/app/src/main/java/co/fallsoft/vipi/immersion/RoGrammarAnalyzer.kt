package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.RoGrammarRules.AUX_FORMS_RO
import co.fallsoft.vipi.immersion.RoGrammarRules.CLOSED_EXACT_RO
import co.fallsoft.vipi.immersion.RoGrammarRules.ENCLITIC_HYPH_RO
import co.fallsoft.vipi.immersion.RoGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.RoGrammarRules.PROCLITIC_HYPH_RO
import co.fallsoft.vipi.immersion.RoGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.RoGrammarRules.RAW_CHUNK_RE_RO
import co.fallsoft.vipi.immersion.RoGrammarRules.SUFFIXED_DEF_RULES_RO
import co.fallsoft.vipi.immersion.RoGrammarRules.WHOLE_BEFORE_ENCLITIC_RO
import co.fallsoft.vipi.immersion.RoGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.RoGrammarRules.foldRo
import co.fallsoft.vipi.immersion.RoGrammarRules.humanRoFeats
import co.fallsoft.vipi.immersion.RoGrammarRules.normRoCedilla
import java.io.File
import java.util.Locale

/** Offline Romanian (`ro`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class RoGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("ro", dbFile))

    private fun roLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 600, useColloquialOrder = true)

    private fun roInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, RAW_CHUNK_RE_RO) { v, st, en ->
                when {
                    PUNCT_RE.matches(v) -> listOf(V2RawPiece("punct", v, st, en))
                    LETTER_RE.containsMatchIn(v) -> splitRomanianToken(v, st)
                    isAsciiDigits(v) -> listOf(V2RawPiece("num_tok", v, st, en))
                    else -> listOf(V2RawPiece("other", v, st, en))
                }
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "ro:pos:propn_num")
                else -> {
                    val wi = p2w[pi] ?: 0
                    val prevRaw = if (wi > 0) rawPieces[wordIdxs[wi - 1]].raw else ""
                    val nextRaw =
                        if (wi + 1 < wordIdxs.size) rawPieces[wordIdxs[wi + 1]].raw else ""
                    val norm = foldRo(piece.raw)
                    var rm = support.regMarkers[norm]
                    if (
                        rm != null &&
                            norm == "mai" &&
                            normRoCedilla(piece.raw).lowercase(Locale.ROOT) == "mai"
                    ) {
                        rm = null
                    }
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
        val joined = wToks.joinToString(" ") { foldRo(it.raw) }
        val phrases = matchPhrases(joined)
        val constructions = detectConstructions(wToks)
        val hasFormal = wToks.any { foldRo(it.raw) in setOf("dumneavoastra", "dvs") }
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                hasFormal -> "formal_dvs"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    /** Iterative (stack-safe) splitter matching `ro_analyzer.py:_split_romanian_token` exactly. */
    private fun splitRomanianToken(chunk: String, startU16: Int): List<V2RawPiece> {
        val left = mutableListOf<V2RawPiece>()
        val right = mutableListOf<V2RawPiece>()
        var cur = chunk
        var curStart = startU16
        while ('-' in cur && cur.isNotEmpty() && !cur[0].isDigit()) {
            val ridx = cur.lastIndexOf('-')
            val rightH = normRoCedilla(cur.substring(ridx)).lowercase(Locale.ROOT)
            val stem = cur.substring(0, ridx)
            if (
                rightH in ENCLITIC_HYPH_RO &&
                    stem.length >= 2 &&
                    (normRoCedilla(stem).lowercase(Locale.ROOT) in WHOLE_BEFORE_ENCLITIC_RO ||
                        stem.length >= 3)
            ) {
                right +=
                    V2RawPiece("word", cur.substring(ridx), curStart + ridx, curStart + cur.length)
                cur = stem
                continue
            }
            val idx = cur.indexOf('-')
            val leftH = normRoCedilla(cur.substring(0, idx + 1)).lowercase(Locale.ROOT)
            val rest = cur.substring(idx + 1)
            if (leftH in PROCLITIC_HYPH_RO && rest.isNotEmpty()) {
                val pLen = idx + 1
                left += V2RawPiece("word", cur.substring(0, pLen), curStart, curStart + pLen)
                curStart += pLen
                cur = rest
                continue
            }
            break
        }
        val out = ArrayList<V2RawPiece>(left.size + 1 + right.size)
        out.addAll(left)
        out += V2RawPiece("word", cur, curStart, curStart + cur.length)
        for (i in right.lastIndex downTo 0) out += right[i]
        return out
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
            low == "să" || low == "să-" -> push("ro:mood:SBJV", front = true)
            low in setOf("nu", "n-", "nu-") -> push("ro:neg:nu", front = true)
            low in setOf("dumneavoastră", "dvs") -> push("ro:reg:tu_dvs", front = true)
            low in setOf("un", "o", "unui", "unei", "unor", "niște") && pos == "det" ->
                push("ro:art:indef")
            low in POSS_ART_WORDS && pos == "det" -> push("ro:art:pos")
        }
        if (out.isNotEmpty()) return out
        when {
            pos == "prep" -> push("ro:prep:core")
            pos in setOf("conj", "conj_sub") -> push("ro:conj:core")
            pos == "pron" -> push("ro:pron:core")
            pos == "det" -> push("ro:det:core")
            pos == "adj" -> push("ro:pos:adj")
            pos in setOf("adv", "part", "intj") -> push("ro:pos:adv")
            pos in setOf("propn", "num") -> push("ro:pos:propn_num")
            pos in setOf("verb", "aux") -> push("ro:tense:PRS")
            else -> {
                push("ro:pos:noun")
                push("ro:case:NOM_ACC")
            }
        }
        return out
    }

    private fun trySuffixedDefinite(raw: String, low: String): UniversalEntry? {
        if (low.length < 4) return null
        for (rule in SUFFIXED_DEF_RULES_RO) {
            if (!low.endsWith(rule.suffix) || low.length - rule.suffix.length < 2) continue
            val st = low.dropLast(rule.suffix.length)
            for (rep in rule.reps) {
                val candSurf = st + rep
                val candNorm = foldRo(candSurf)
                var lr = roLex(candNorm).filter { it.pos == "noun" || it.pos == "adj" }
                if (rule.suffix == "a" && rep == "ă") {
                    lr = lr.filter { normRoCedilla(it.surf).lowercase(Locale.ROOT) == candSurf }
                }
                if (lr.isEmpty() && (rule.suffix == "le" || rule.suffix == "ii")) {
                    val infPl =
                        roInfl(candNorm).firstOrNull { it.pos == "noun" && "PL" in it.features }
                    if (infPl != null) {
                        val b = roLex(foldRo(infPl.lemma)).firstOrNull { it.pos == "noun" }
                        if (b != null) {
                            return buildEntry(
                                V2EntrySpec(
                                    surface = raw,
                                    lemma = b.lemma,
                                    pos = "noun",
                                    shortGloss = "the ${b.shortGloss}".take(18),
                                    senses = splitSenses(b.senses),
                                    cards = cardsForIds("ro:art:def_pl"),
                                    subpos = "def pl",
                                    morphemes =
                                        listOf(
                                            MorphemePiece(
                                                raw.dropLast(rule.suffix.length),
                                                "${b.shortGloss} (pl.)",
                                                "noun",
                                            ),
                                            MorphemePiece(
                                                raw.takeLast(rule.suffix.length),
                                                "the (pl.)",
                                                "suffix",
                                            ),
                                        ),
                                    features = mapOf("def" to "def", "num" to "pl"),
                                    meta =
                                        V2NotesConcepts(
                                            extraNote =
                                                "Plural of ${b.lemma} + suffixed definite article -${rule.suffix}.",
                                            extraConcepts = listOf("ro:suffixed_definite"),
                                        ),
                                )
                            )
                        }
                    }
                }
                val b = lr.firstOrNull() ?: continue
                val useCid =
                    if (
                        rule.suffix == "le" &&
                            b.shortGloss.isNotEmpty() &&
                            normRoCedilla(b.surf).lowercase(Locale.ROOT).endsWith("e") &&
                            b.subpos == "m"
                    ) {
                        "ro:art:def_m"
                    } else {
                        rule.cardId
                    }
                val cids =
                    if (useCid == "ro:case:GEN_DAT") listOf(useCid, "ro:art:def_m")
                    else listOf(useCid)
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss =
                            if (rule.features["def"] != null) "the ${b.shortGloss}".take(18)
                            else b.shortGloss,
                        senses = splitSenses(b.senses),
                        cards = cardsForIds(cids),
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
                                    rule.morphGloss,
                                    "suffix",
                                ),
                            ),
                        features = rule.features,
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "${b.lemma} + suffixed article/case -${rule.suffix} (${rule.subpos}).",
                                extraConcepts = listOf("ro:suffixed_definite"),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun analyzeWord(raw: String, prevRaw: String, nextRaw: String): UniversalEntry? {
        val clean = normRoCedilla(raw)
        val low = clean.lowercase(Locale.ROOT)
        val norm = foldRo(clean)
        val prevLow = normRoCedilla(prevRaw).lowercase(Locale.ROOT)
        val nextLow = normRoCedilla(nextRaw).lowercase(Locale.ROOT)

        analyzeHyphenClitics(raw, low, nextRaw)?.let {
            return it
        }
        analyzeContextFunc(raw, low, prevLow, nextRaw, nextLow)?.let {
            return it
        }
        analyzeAuxOrClosed(raw, low)?.let {
            return it
        }

        if (raw.isNotEmpty() && raw[0].isUpperCase() && prevLow == "pe") {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw.take(18),
                    senses = listOf("proper name ($raw) — animate direct object after pe"),
                    cards = cardsForIds("ro:pos:propn_num"),
                    subpos = "name (DOM)",
                    morphemes = listOf(MorphemePiece(raw, raw.take(18), "propn")),
                    meta = V2NotesConcepts(extraConcepts = listOf("ro:pe_animate_dom")),
                )
            )
        }
        analyzeLexOrInfl(raw, low, norm, prevLow)?.let {
            return it
        }
        trySuffixedDefinite(raw, low)?.let {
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
                    cards = cardsForIds("ro:pos:propn_num"),
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw.take(18), "propn")),
                )
            )
        }
        return null
    }

    private fun analyzeHyphenClitics(raw: String, low: String, nextRaw: String): UniversalEntry? {
        PROCLITIC_HYPH_RO[low]?.let { p ->
            val cid =
                when {
                    low == "n-" || low == "nu-" -> "ro:neg:nu"
                    low == "să-" -> "ro:mood:SBJV"
                    p.pos == "prep" -> "ro:prep:core"
                    else -> "ro:clitic:hyphen"
                }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = p.lemma,
                    pos = p.pos,
                    shortGloss = p.gloss,
                    senses = listOf("hyphenated Romanian proclitic (${p.lemma} — ${p.gloss})"),
                    cards = cardsForIds(cid),
                    subpos = p.subpos,
                    morphemes =
                        listOf(
                            MorphemePiece(raw, p.gloss, if (p.pos == "pron") "clitic" else p.pos)
                        ),
                    features = mapOf("hyphen_clitic" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Fused via cratimă (hyphen) with the following word ($raw$nextRaw).",
                            extraConcepts = listOf("ro:clitic_hyphens"),
                        ),
                )
            )
        }
        ENCLITIC_HYPH_RO[low]?.let { e ->
            val cid = if (low == "-o") "ro:clitic:enclitic_o" else "ro:clitic:hyphen"
            val note =
                if (low == "-o") "Feminine -o jumps AFTER the past participle (am văzut-o)!"
                else "Hyphenated post-verbal enclitic (${e.lemma})."
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = e.lemma,
                    pos = e.pos,
                    shortGloss = e.gloss,
                    senses = listOf("post-verbal hyphenated enclitic (${e.lemma} — ${e.gloss})"),
                    cards = cardsForIds(cid),
                    subpos = e.subpos,
                    morphemes = listOf(MorphemePiece(raw, e.gloss, "clitic")),
                    features = mapOf("enclitic" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote = note,
                            extraConcepts = listOf("ro:clitic_hyphens"),
                        ),
                )
            )
        }
        return null
    }

    private fun analyzeContextFunc(
        raw: String,
        low: String,
        prevLow: String,
        nextRaw: String,
        nextLow: String,
    ): UniversalEntry? {
        if (low == "pe") {
            val isDom =
                nextRaw.isNotEmpty() &&
                    (nextRaw[0].isUpperCase() || nextLow in PE_DOM_NEXTS || prevLow in PE_DOM_PREVS)
            val unote = firstUsageNote(roLex("pe"))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "pe",
                    pos = "prep",
                    shortGloss = if (isDom) "[obj. marker]" else "on / through",
                    senses =
                        listOf(
                            if (isDom)
                                "animate direct-object marker pe (before specific people/pronouns)"
                            else "preposition ‘on / upon / via’ (or animate direct-object marker)"
                        ),
                    cards = cardsForIds("ro:dom:pe"),
                    subpos = if (isDom) "DOM" else "",
                    morphemes = listOf(MorphemePiece(raw, if (isDom) "obj." else "on", "prep")),
                    features = if (isDom) mapOf("dom" to "yes") else emptyMap(),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = listOf("ro:pe_animate_dom"),
                        ),
                )
            )
        }
        if (low in setOf("am", "ai", "a", "ați", "au"))
            return analyzeAveaOrA(raw, low, prevLow, nextRaw, nextLow)
        if (low == "o") return analyzeO(raw, prevLow, nextRaw, nextLow)
        return null
    }

    private fun analyzeAveaOrA(
        raw: String,
        low: String,
        prevLow: String,
        nextRaw: String,
        nextLow: String,
    ): UniversalEntry {
        val nextFold = if (nextRaw.isNotEmpty()) foldRo(nextRaw) else ""
        val nextIsPtcp =
            nextRaw.isNotEmpty() &&
                (nextFold in COMMON_PTCPS ||
                    roInfl(nextFold).any { it.pos == "verb" && "V.PTCP" in it.features })
        val nextIsInf =
            nextRaw.isNotEmpty() &&
                (nextFold in COMMON_INFS ||
                    roLex(nextFold).any {
                        it.pos == "verb" && normRoCedilla(it.surf).lowercase(Locale.ROOT) == nextLow
                    })
        if (low == "a") return analyzeRoA(raw, prevLow, nextRaw, nextLow, nextIsPtcp, nextIsInf)
        val isPcAux = nextIsPtcp || prevLow.endsWith("-")
        val ap = if (isPcAux) "aux" else "verb"
        val subM =
            when (low) {
                "am" -> "1sg/1pl"
                "ai" -> "2sg"
                "ați" -> "2pl"
                else -> "3pl"
            }
        val unote = firstUsageNote(roLex("avea"))
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "avea",
                pos = ap,
                shortGloss = if (isPcAux) "have (past aux)" else "have",
                senses = listOf("avea (‘to have’ / perfect compus auxiliary) — $subM"),
                cards = cardsForIds(if (isPcAux) "ro:tense:PC" else "ro:tense:PRS"),
                subpos = "$subM ${if (isPcAux) "past aux" else "pres"}",
                morphemes = listOf(MorphemePiece(raw, if (isPcAux) "aux" else "have", ap)),
                features = mapOf("tense" to if (isPcAux) "past" else "pres"),
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote, conceptPos = "verb"),
            )
        )
    }

    private fun analyzeRoA(
        raw: String,
        prevLow: String,
        nextRaw: String,
        nextLow: String,
        nextIsPtcp: Boolean,
        nextIsInf: Boolean,
    ): UniversalEntry {
        val nextCap = nextRaw.isNotEmpty() && nextRaw[0].isUpperCase()
        if (prevLow in A_INF_PREVS && !nextCap) return buildRoInfA(raw)
        if (
            nextIsPtcp ||
                prevLow.endsWith("-") ||
                (nextLow in setOf("mai", "tot", "și", "nu") &&
                    prevLow !in setOf("de", "pentru", "fără", "în"))
        ) {
            val unote = firstUsageNote(roLex("avea"))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "avea",
                    pos = "aux",
                    shortGloss = "has (past aux)",
                    senses = listOf("3sg perfect compus auxiliary a (from avea + participle)"),
                    cards = cardsForIds("ro:tense:PC"),
                    subpos = "3sg past aux",
                    morphemes = listOf(MorphemePiece(raw, "past aux", "aux")),
                    features = mapOf("per" to "3", "num" to "sg", "tense" to "past"),
                    meta =
                        V2NotesConcepts(usageNotes = unote, extraNote = unote, conceptPos = "verb"),
                )
            )
        }
        if (nextIsInf && !nextCap) return buildRoInfA(raw)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "al",
                pos = "det",
                shortGloss = "of (poss. art. f.)",
                senses = listOf("feminine singular possessive/genitive article al/a/ai/ale"),
                cards = cardsForIds("ro:art:pos"),
                subpos = "f poss. art.",
                morphemes = listOf(MorphemePiece(raw, "of (f.)", "det")),
                features = mapOf("gen" to "f", "num" to "sg"),
            )
        )
    }

    private fun buildRoInfA(raw: String): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "a",
                pos = "part",
                shortGloss = "to (inf.)",
                senses = listOf("infinitive marker particle a (a fi, a merge, pentru a vorbi)"),
                cards = cardsForIds("ro:form:NFIN"),
                subpos = "inf marker",
                morphemes = listOf(MorphemePiece(raw, "to (inf.)", "part")),
                features = mapOf("form" to "inf"),
            )
        )

    private fun analyzeO(
        raw: String,
        prevLow: String,
        nextRaw: String,
        nextLow: String,
    ): UniversalEntry {
        if (nextLow == "să" || nextLow == "să-") {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "vrea",
                    pos = "aux",
                    shortGloss = "will (o să)",
                    senses = listOf("spoken future auxiliary particle o (in o să + subjunctive)"),
                    cards = cardsForIds("ro:tense:FUT"),
                    subpos = "spoken fut",
                    morphemes = listOf(MorphemePiece(raw, "will", "aux")),
                    features = mapOf("tense" to "fut"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Spoken Romanian future marker o să + subjunctive.",
                            conceptPos = "verb",
                            extraConcepts = listOf("ro:sa_subjunctive"),
                        ),
                )
            )
        }
        val nextFold = if (nextRaw.isNotEmpty()) foldRo(nextRaw) else ""
        val nxtLx = if (nextFold.isNotEmpty()) roLex(nextFold) else emptyList()
        val nxtIsFiniteVerb =
            nextRaw.isNotEmpty() &&
                (nxtLx.isEmpty() || nxtLx[0].pos == "verb") &&
                roInfl(nextFold).any { it.pos == "verb" && "V.PTCP" !in it.features }
        if (nxtIsFiniteVerb && prevLow !in O_PREP_PREVS) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "el",
                    pos = "pron",
                    shortGloss = "her / it (f.)",
                    senses = listOf("feminine 3sg direct-object clitic pronoun o"),
                    cards = cardsForIds("ro:pron:core"),
                    subpos = "3sg f.acc",
                    morphemes = listOf(MorphemePiece(raw, "her/it", "clitic")),
                    features = mapOf("per" to "3", "gen" to "f", "num" to "sg"),
                    meta = V2NotesConcepts(extraConcepts = listOf("ro:clitic_hyphens")),
                )
            )
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "un",
                pos = "det",
                shortGloss = "a / one (f.)",
                senses = listOf("feminine singular indefinite article o"),
                cards = cardsForIds("ro:art:indef"),
                subpos = "f indef",
                morphemes = listOf(MorphemePiece(raw, "a (f.)", "det")),
                features = mapOf("gen" to "f", "num" to "sg"),
                meta = V2NotesConcepts(extraConcepts = listOf("core:indefinite")),
            )
        )
    }

    private fun analyzeAuxOrClosed(raw: String, low: String): UniversalEntry? {
        AUX_FORMS_RO[low]?.let { a ->
            val cid =
                when {
                    a.features["mood"] == "cond" -> "ro:mood:COND"
                    a.features["mood"] == "subj" -> "ro:mood:SBJV"
                    a.features["tense"] == "fut" -> "ro:tense:FUT"
                    a.features["tense"] == "impf" -> "ro:tense:IPFV"
                    a.features["form"] == "ptcp" -> "ro:form:PTCP"
                    a.features["form"] == "inf" -> "ro:form:NFIN"
                    else -> "ro:tense:PRS"
                }
            val unote = firstUsageNote(roLex(foldRo(a.lemma)))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = a.lemma,
                    pos = a.pos,
                    shortGloss = a.gloss,
                    senses = listOf("${a.lemma} — ${a.subpos}"),
                    cards = cardsForIds(cid),
                    subpos = a.subpos,
                    morphemes = listOf(MorphemePiece(raw, a.gloss, a.pos)),
                    features = a.features,
                    meta =
                        V2NotesConcepts(usageNotes = unote, extraNote = unote, conceptPos = "verb"),
                )
            )
        }
        CLOSED_EXACT_RO[low]?.let { c ->
            val unote = firstUsageNote(roLex(foldRo(c.lemma)))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = c.lemma,
                    pos = c.pos,
                    shortGloss = c.gloss,
                    senses = listOf("${c.gloss} (${c.lemma})"),
                    cards = enrichCards(emptyList(), low, c.pos),
                    subpos = c.subpos,
                    morphemes = listOf(MorphemePiece(raw, c.gloss, c.pos)),
                    features = if (c.subpos.isNotEmpty()) mapOf("role" to c.subpos) else emptyMap(),
                    meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
                )
            )
        }
        return null
    }

    private fun analyzeLexOrInfl(
        raw: String,
        low: String,
        norm: String,
        prevLow: String,
    ): UniversalEntry? {
        val afterAux = prevLow in RO_AUX_PREVS
        val bestLex =
            roLex(norm)
                .sortedWith(
                    compareBy(
                        { if (normRoCedilla(it.surf).lowercase(Locale.ROOT) == low) 0 else 1 },
                        { it.freqRank },
                    )
                )
                .firstOrNull()
        val bestInfl = pickBestRoInfl(low, norm, afterAux)
        val lexAccMiss =
            bestLex != null &&
                norm != low &&
                normRoCedilla(bestLex.surf).lowercase(Locale.ROOT) != low
        if (
            bestInfl != null && shouldUseRoInfl(low, norm, bestLex, bestInfl, afterAux, lexAccMiss)
        ) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (bestLex == null || lexAccMiss) {
            trySuffixedDefinite(raw, low)?.let {
                return it
            }
        }
        if (bestLex != null) return buildLexEntry(raw, low, bestLex, bestInfl)
        return null
    }

    private fun pickBestRoInfl(low: String, norm: String, afterAux: Boolean): GrammarInflRow? =
        roInfl(norm)
            .sortedWith(
                compareBy(
                    { if (normRoCedilla(it.surf).lowercase(Locale.ROOT) == low) 0 else 1 },
                    {
                        if (
                            afterAux &&
                                it.pos == "verb" &&
                                ("V.PTCP" in it.features || "NFIN" in it.features)
                        )
                            0
                        else 1
                    },
                    { if ("DEF" in it.features) 0 else 1 },
                    { if (it.pos == "verb") 0 else 1 },
                )
            )
            .firstOrNull()

    private fun shouldUseRoInfl(
        low: String,
        norm: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
        afterAux: Boolean,
        lexAccMiss: Boolean,
    ): Boolean {
        if (normRoCedilla(bestInfl.surf).lowercase(Locale.ROOT) != low && norm != low) return false
        if (bestLex == null || lexAccMiss || (afterAux && bestInfl.pos == "verb")) return true
        val diffLem = bestInfl.surf.lowercase(Locale.ROOT) != bestInfl.lemma.lowercase(Locale.ROOT)
        if ("DEF" in bestInfl.features && diffLem) return true
        return diffLem &&
            bestLex.pos !in setOf("prep", "conj", "det", "pron", "adv", "part", "intj")
    }

    private fun buildInflEntry(raw: String, low: String, row: GrammarInflRow): UniversalEntry {
        val lemLex = roLex(foldRo(row.lemma))
        val base = lemLex.firstOrNull { it.pos == row.pos } ?: lemLex.firstOrNull()
        val fr = humanRoFeats(row.features)
        val short = base?.shortGloss ?: row.lemma
        val unote = base?.usageNotes.orEmpty()
        val extraC =
            if (fr.features["def"] == "def") listOf("ro:suffixed_definite")
            else if (fr.features["mood"] == "subj") listOf("ro:sa_subjunctive") else emptyList()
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
            if (row.subpos in setOf("m", "f", "n")) mapOf("gen" to row.subpos) else emptyMap()
        var cards = emptyList<UniversalCard>()
        var fLbl = row.subpos
        if (
            row.pos == "verb" &&
                bestInfl != null &&
                normRoCedilla(bestInfl.surf).lowercase(Locale.ROOT) == low
        ) {
            val fr = humanRoFeats(bestInfl.features)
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
                            if (row.subpos == "n") listOf("ro:three_genders_diacritics")
                            else emptyList(),
                    ),
            )
        )
    }

    companion object {
        private val POSS_ART_WORDS =
            setOf("al", "a", "ai", "ale", "cel", "cea", "cei", "cele", "celui", "celei", "celor")
        private val PE_DOM_NEXTS =
            setOf(
                "mine",
                "tine",
                "el",
                "ea",
                "noi",
                "voi",
                "ei",
                "ele",
                "cine",
                "cineva",
                "nimeni",
                "care",
                "dumneavoastră",
            )
        private val PE_DOM_PREVS =
            setOf(
                "văd",
                "aștept",
                "caut",
                "cunosc",
                "iubesc",
                "ajut",
                "întreb",
                "sun",
                "chem",
                "îl",
                "o",
                "îi",
                "le",
                "mă",
                "te",
            )
        private val COMMON_PTCPS =
            setOf(
                "fost",
                "avut",
                "facut",
                "mers",
                "venit",
                "spus",
                "zis",
                "dat",
                "luat",
                "vazut",
                "scris",
                "citit",
                "vorbit",
                "putut",
                "vrut",
                "stiut",
                "gasit",
                "uitat",
                "intors",
                "intamplat",
                "cumparat",
                "terminat",
                "inceput",
            )
        private val COMMON_INFS =
            setOf(
                "fi",
                "avea",
                "vrea",
                "putea",
                "face",
                "merge",
                "veni",
                "spune",
                "vorbi",
                "sti",
                "da",
                "lua",
                "vedea",
                "scrie",
                "citi",
            )
        private val A_INF_PREVS =
            setOf("de", "pentru", "fără", "în", "spre", "până", "după", "înainte")
        private val O_PREP_PREVS =
            setOf(
                "în",
                "la",
                "cu",
                "de",
                "din",
                "pe",
                "pentru",
                "prin",
                "spre",
                "fără",
                "după",
                "ca",
            )
        private val RO_AUX_PREVS =
            setOf(
                "am",
                "ai",
                "a",
                "ați",
                "au",
                "fost",
                "aș",
                "ar",
                "voi",
                "vei",
                "va",
                "vom",
                "veți",
                "vor",
            )
    }
}
