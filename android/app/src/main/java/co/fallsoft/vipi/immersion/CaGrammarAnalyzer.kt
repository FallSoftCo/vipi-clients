package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.CaGrammarRules.CLITIC_GLOSS_CA
import co.fallsoft.vipi.immersion.CaGrammarRules.CLITIC_SPLIT_RE
import co.fallsoft.vipi.immersion.CaGrammarRules.CLOSED_EXACT_CA
import co.fallsoft.vipi.immersion.CaGrammarRules.CONTR_CA
import co.fallsoft.vipi.immersion.CaGrammarRules.ELISION_PREFIX_CA_RE
import co.fallsoft.vipi.immersion.CaGrammarRules.ENCLITIC_TAIL_CA_RE
import co.fallsoft.vipi.immersion.CaGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.CaGrammarRules.PROCLITIC_PAIR_CA_RE
import co.fallsoft.vipi.immersion.CaGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.CaGrammarRules.RAW_CHUNK_RE_CA
import co.fallsoft.vipi.immersion.CaGrammarRules.SER_ESTAR_HAVER_CA
import co.fallsoft.vipi.immersion.CaGrammarRules.VAIG_AUX_CA
import co.fallsoft.vipi.immersion.CaGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.CaGrammarRules.foldCa
import co.fallsoft.vipi.immersion.CaGrammarRules.humanCaFeats
import java.io.File
import java.util.Locale

/** Offline Catalan (`ca`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class CaGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("ca", dbFile))

    private fun caLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 600, useColloquialOrder = true)

    private fun caInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, RAW_CHUNK_RE_CA) { v, st, en ->
                when {
                    PUNCT_RE.matches(v) -> listOf(V2RawPiece("punct", v, st, en))
                    LETTER_RE.containsMatchIn(v) -> splitCatalanToken(v, st)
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "ca:pos:propn_num")
                else -> {
                    val wi = p2w[pi] ?: 0
                    val prevRaw = if (wi > 0) rawPieces[wordIdxs[wi - 1]].raw else ""
                    val nextRaw =
                        if (wi + 1 < wordIdxs.size) rawPieces[wordIdxs[wi + 1]].raw else ""
                    val rm = support.regMarkers[foldCa(piece.raw)]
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
        val joined = wToks.joinToString(" ") { foldCa(it.raw) }
        val phrases = matchPhrases(joined)
        val constructions = detectConstructions(wToks)
        val hasFormal = wToks.any {
            it.raw.lowercase(Locale.ROOT) in setOf("vostè", "vostès", "vós")
        }
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                hasFormal -> "formal_voste"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun looksLikeVerb(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val wn = foldCa(wordRaw.trimEnd('\'', '’'))
        if (wn in VERB_HINTS_CA) return true
        val lx = caLex(wn)
        if (lx.isNotEmpty() && lx[0].pos in setOf("noun", "adj", "propn") && lx[0].freqRank < 25000)
            return false
        val infl = caInfl(wn)
        return infl.any { it.pos == "verb" && "V.PTCP" !in it.features } &&
            infl.none { it.pos == "noun" || it.pos == "adj" }
    }

    private fun looksLikeInfinitive(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val low =
            wordRaw
                .lowercase(Locale.ROOT)
                .substringBefore('-')
                .substringBefore('\'')
                .substringBefore('’')
        if (listOf("ar", "er", "re", "ir", "ur").none { low.endsWith(it) }) return false
        val wn = foldCa(low)
        return caLex(wn).any { it.pos == "verb" } ||
            caInfl(wn).any { it.pos == "verb" && "NFIN" in it.features }
    }

    /** Iterative (stack-safe) splitter matching `ca_analyzer.py:_split_catalan_token` exactly. */
    private fun splitCatalanToken(chunk: String, startU16: Int): List<V2RawPiece> {
        val out = mutableListOf<V2RawPiece>()
        var cur = chunk
        var curStart = startU16
        while (true) {
            val mEl = ELISION_PREFIX_CA_RE.find(cur) ?: break
            val end = mEl.range.last + 1
            if (cur.length <= end) break
            out += V2RawPiece("word", cur.substring(0, end), curStart, curStart + end)
            curStart += end
            cur = cur.substring(end)
        }
        val mPair = PROCLITIC_PAIR_CA_RE.matchEntire(cur)
        if (mPair != null) {
            val p1 = mPair.groupValues[1]
            val p2 = mPair.groupValues[2]
            out += V2RawPiece("word", p1, curStart, curStart + p1.length)
            out += V2RawPiece("word", p2, curStart + p1.length, curStart + cur.length)
            return out
        }
        out += V2RawPiece("word", cur, curStart, curStart + cur.length)
        return out
    }

    private fun enrichCards(
        base: List<UniversalCard>,
        raw: String,
        lem: String,
        pos: String,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        val low = raw.lowercase(Locale.ROOT)
        if ("l·l" in low || "ŀl" in low) push("ca:ortho:geminated_l", front = true)
        when {
            foldCa(lem) in setOf("ser", "esser", "estar") ->
                push("ca:copula:ser_estar", front = true)
            low == "ho" -> push("ca:clitic:ho", front = true)
            low == "hi" -> push("ca:clitic:hi", front = true)
            low in setOf("no", "pas", "res", "ningú", "mai") -> push("ca:neg:no_pas")
        }
        if (out.isNotEmpty()) return out
        when {
            pos == "pron" ->
                push(
                    if (low in setOf("em", "et", "es", "ens", "us", "li"))
                        "ca:clitic:pronoms_febles"
                    else "ca:pron:core"
                )
            pos == "det" -> push("ca:det:core")
            pos == "prep" -> push("ca:prep:core")
            pos in setOf("conj", "conj_sub") -> push("ca:conj:core")
            pos == "adj" -> push("ca:pos:adj")
            pos in setOf("adv", "part", "intj") -> push("ca:pos:adv")
            pos in setOf("propn", "num") -> push("ca:pos:propn_num")
            pos in setOf("verb", "aux") ->
                push(
                    if (listOf("ar", "er", "re", "ir").any { low.endsWith(it) }) "ca:form:NFIN"
                    else "ca:tense:PRS"
                )
            else -> push("ca:pos:noun")
        }
        return out
    }

    private fun tryEncliticVerb(raw: String): UniversalEntry? {
        if (raw.length > 64) return null
        val m = ENCLITIC_TAIL_CA_RE.matchEntire(raw) ?: return null
        val stem = m.groupValues[1]
        val tail = m.groupValues[2]
        val sn = foldCa(stem)
        val clPieces = CLITIC_SPLIT_RE.split(tail).filter(String::isNotEmpty)
        if (clPieces.isEmpty() || !clPieces.all { it.lowercase(Locale.ROOT) in CLITIC_GLOSS_CA })
            return null
        val vLex = caLex(sn).filter { it.pos == "verb" }
        val vInfl = caInfl(sn).filter { it.pos == "verb" }
        if (vLex.isEmpty() && vInfl.isEmpty()) return null
        val lem: String
        val fDict: LinkedHashMap<String, String>
        val fCards: List<String>
        val fLbl: String
        if (vInfl.isNotEmpty()) {
            lem = vInfl[0].lemma
            val fr = humanCaFeats(vInfl[0].features)
            fDict = LinkedHashMap(fr.features)
            fCards = fr.cardIds
            fLbl = fr.label
        } else {
            lem = vLex[0].lemma
            val isInf = listOf("ar", "er", "re", "ir").any { sn.endsWith(it) }
            fDict = if (isInf) linkedMapOf("form" to "inf") else LinkedHashMap()
            fCards = listOf(if (isInf) "ca:form:NFIN" else "ca:mood:IMP")
            fLbl = if (isInf) "infinitive" else "imperative"
        }
        val lemLex = caLex(foldCa(lem))
        val base = lemLex.firstOrNull { it.pos == "verb" } ?: lemLex.firstOrNull()
        val short = base?.shortGloss ?: lem
        val cids =
            listOf("ca:clitic:enclitic") +
                clPieces.map { CLITIC_GLOSS_CA[it.lowercase(Locale.ROOT)]!!.cardId } +
                fCards
        val morphs =
            listOf(MorphemePiece(stem, short, "verb")) +
                clPieces.map { p ->
                    MorphemePiece(p, CLITIC_GLOSS_CA[p.lowercase(Locale.ROOT)]!!.gloss, "clitic")
                }
        fDict["clitic"] = "enclitic"
        val joinedCl = clPieces.joinToString(" + ")
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = lem,
                pos = "verb",
                shortGloss = short,
                senses = listOf("$lem ($short) + enclitic pronom(s) feble(s): $joinedCl"),
                cards = cardsForIds(cids),
                subpos = "$fLbl + clitic".trim(),
                morphemes = morphs,
                features = fDict,
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Catalan enclitic pronoms febles attached to $lem: $stem + $joinedCl.",
                        extraConcepts = listOf("ca:pronoms_febles", "core:clitic"),
                    ),
            )
        )
    }

    private fun analyzeWord(raw: String, prevRaw: String, nextRaw: String): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT).replace('’', '\'')
        val norm = foldCa(raw)
        val prevN = foldCa(prevRaw)
        val nextN = foldCa(nextRaw)
        val nextIsVerb = looksLikeVerb(nextRaw)

        if (
            ('-' in raw || '\'' in low) &&
                raw.length >= 5 &&
                !low.endsWith("'") &&
                !low.startsWith("'")
        ) {
            tryEncliticVerb(raw)?.let {
                return it
            }
        }
        analyzeElidedOrContrOrVaig(raw, low, nextRaw, nextN, nextIsVerb)?.let {
            return it
        }
        analyzeAmbiguousFunc(raw, low, prevRaw, prevN, nextRaw, nextIsVerb)?.let {
            return it
        }
        analyzeAuxOrClosed(raw, low)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, norm, prevRaw, prevN)?.let {
            return it
        }
        tryMentOrInflFallback(raw, low, norm)?.let {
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
                    cards = cardsForIds("ca:pos:propn_num"),
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw.take(18), "propn")),
                )
            )
        }
        return null
    }

    private fun analyzeElidedOrContrOrVaig(
        raw: String,
        low: String,
        nextRaw: String,
        nextN: String,
        nextIsVerb: Boolean,
    ): UniversalEntry? {
        if (low.endsWith("'") && low.length == 2 && low[0] in "ldmtsn") {
            return buildElidedProclitic(raw, low[0], nextN, nextIsVerb)
        }
        if (low.startsWith("'")) {
            CLITIC_GLOSS_CA[low.substring(1)]?.let { cl ->
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = cl.lemma,
                        pos = "pron",
                        shortGloss = cl.gloss,
                        senses = listOf("reduced pronom feble $raw (${cl.gloss})"),
                        cards = cardsForIds(cl.cardId),
                        subpos = "reduced clitic",
                        morphemes = listOf(MorphemePiece(raw, cl.gloss, "clitic")),
                        features = mapOf("elided" to "yes"),
                        meta =
                            V2NotesConcepts(
                                extraNote = "Reduced Catalan pronom feble $raw.",
                                extraConcepts = listOf("ca:pronoms_febles"),
                            ),
                    )
                )
            }
        }
        if (
            low in CONTR_CA && !(low == "cal" && (looksLikeInfinitive(nextRaw) || nextN == "que"))
        ) {
            val c = CONTR_CA[low]!!
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "${c.p1} + ${c.p2}",
                    pos = "contraction",
                    shortGloss = c.gloss.substringBefore(" ("),
                    senses = listOf("mandatory contraction of ${c.p1} + ${c.p2} (${c.gloss})"),
                    cards = cardsForIds(c.cardId),
                    morphemes =
                        listOf(
                            MorphemePiece(c.p1, c.p1, "prep"),
                            MorphemePiece(c.p2, "the", "det"),
                        ),
                    features = c.features,
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Mandatory Catalan contraction ${c.p1} + ${c.p2} → $low (blocks before vowel-initial nouns: de l’hotel!).",
                            extraConcepts = listOf("ca:contractions_elision"),
                        ),
                )
            )
        }
        VAIG_AUX_CA[low]?.let { v ->
            val isPeriph =
                low in setOf("vam", "vàrem", "vau", "vàreu") || looksLikeInfinitive(nextRaw)
            val vp = if (isPeriph) "aux" else "verb"
            val unote = firstUsageNote(caLex("anar"))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "anar",
                    pos = vp,
                    shortGloss = if (isPeriph) "did (past aux!)" else "go",
                    senses =
                        listOf(
                            if (isPeriph)
                                "periphrastic PAST auxiliary anar + infinitive = completed preterite (NOT future!)"
                            else "anar (‘to go’) — present tense"
                        ),
                    cards = cardsForIds(if (isPeriph) "ca:tense:PERIPH_PST" else "ca:tense:PRS"),
                    subpos = if (isPeriph) v.subpos else "pres",
                    morphemes = listOf(MorphemePiece(raw, if (isPeriph) "past aux" else "go", vp)),
                    features = if (isPeriph) v.features else mapOf("tense" to "pres"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            conceptPos = "verb",
                            extraConcepts = listOf("ca:periphrastic_past"),
                        ),
                )
            )
        }
        return null
    }

    private fun buildElidedProclitic(
        raw: String,
        ch: Char,
        nextN: String,
        nextIsVerb: Boolean,
    ): UniversalEntry {
        if (ch == 'd') {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "de",
                    pos = "prep",
                    shortGloss = "of / from",
                    senses = listOf("elided preposition de before vowel or mute h"),
                    cards = cardsForIds("ca:elision:art_de"),
                    subpos = "elided",
                    morphemes = listOf(MorphemePiece(raw, "of/from", "prep")),
                    features = mapOf("elided" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "de elides to d’ before a vowel or mute h.",
                            extraConcepts = listOf("ca:contractions_elision"),
                        ),
                )
            )
        }
        if (ch == 'l') {
            if (nextIsVerb || nextN in setOf("hi", "ho", "en")) {
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = "ell",
                        pos = "pron",
                        shortGloss = "him / her / it",
                        senses = listOf("elided 3sg pronom feble el/la (or dative li in l’hi!)"),
                        cards = cardsForIds("ca:clitic:pronoms_febles"),
                        subpos = "elided clitic",
                        morphemes = listOf(MorphemePiece(raw, "him/her/it", "clitic")),
                        features = mapOf("per" to "3", "num" to "sg", "elided" to "yes"),
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Elided pronom feble (in l’hi, represents li + el/la/ho!).",
                                extraConcepts = listOf("ca:pronoms_febles"),
                            ),
                    )
                )
            }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "el",
                    pos = "det",
                    shortGloss = "the",
                    senses = listOf("elided definite article el/la before vowel or mute h"),
                    cards = cardsForIds("ca:elision:art_de"),
                    subpos = "elided art.",
                    morphemes = listOf(MorphemePiece(raw, "the", "det")),
                    features = mapOf("num" to "sg", "elided" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "el/la elides to l’ before vowels (except la before unstressed i-/u-!).",
                            extraConcepts = listOf("ca:contractions_elision"),
                        ),
                )
            )
        }
        val cl = CLITIC_GLOSS_CA[ch.toString()]!!
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = cl.lemma,
                pos = "pron",
                shortGloss = cl.gloss,
                senses = listOf("elided pronom feble (${cl.gloss})"),
                cards = cardsForIds(cl.cardId),
                subpos = "elided clitic",
                morphemes = listOf(MorphemePiece(raw, cl.gloss, "clitic")),
                features = mapOf("elided" to "yes"),
                meta =
                    V2NotesConcepts(
                        extraNote = "Elided Catalan pronom feble $raw before vowel or clitic.",
                        extraConcepts = listOf("ca:pronoms_febles"),
                    ),
            )
        )
    }

    private fun analyzeAmbiguousFunc(
        raw: String,
        low: String,
        prevRaw: String,
        prevN: String,
        nextRaw: String,
        nextIsVerb: Boolean,
    ): UniversalEntry? =
        when (low) {
            "el",
            "la",
            "els",
            "les" -> analyzeCaDefArtOrClitic(raw, low, prevN, nextIsVerb)
            "en" -> analyzeCaEn(raw, prevN, nextRaw, nextIsVerb)
            "que" -> analyzeCaQue(raw, prevRaw, prevN)
            else -> null
        }

    private fun analyzeCaDefArtOrClitic(
        raw: String,
        low: String,
        prevN: String,
        nextIsVerb: Boolean,
    ): UniversalEntry {
        val isFem = low == "la" || low == "les"
        val isPl = low.endsWith("s")
        if (nextIsVerb && prevN in CLITIC_PREVS_CA) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "ell",
                    pos = "pron",
                    shortGloss = if (isPl) "them" else if (low == "la") "her/it" else "him/it",
                    senses = listOf("3rd-person direct-object pronom feble before verb"),
                    cards = cardsForIds("ca:clitic:pronoms_febles"),
                    subpos = "obj clitic",
                    morphemes = listOf(MorphemePiece(raw, "it/them", "clitic")),
                    features =
                        mapOf(
                            "per" to "3",
                            "num" to if (isPl) "pl" else "sg",
                            "gen" to if (isFem) "f" else "m",
                        ),
                    meta = V2NotesConcepts(extraConcepts = listOf("ca:pronoms_febles")),
                )
            )
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "el",
                pos = "det",
                shortGloss = "the",
                senses = listOf("definite article agreeing in gender and number"),
                cards = cardsForIds("ca:det:core"),
                subpos = (if (isFem) "f" else "m") + if (isPl) ".pl" else "",
                morphemes = listOf(MorphemePiece(raw, "the", "det")),
                features =
                    mapOf("gen" to if (isFem) "f" else "m", "num" to if (isPl) "pl" else "sg"),
                meta = V2NotesConcepts(extraConcepts = listOf("core:definite")),
            )
        )
    }

    private fun analyzeCaEn(
        raw: String,
        prevN: String,
        nextRaw: String,
        nextIsVerb: Boolean,
    ): UniversalEntry {
        val unote = firstUsageNote(caLex("en"))
        if (nextIsVerb) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "en",
                    pos = "pron",
                    shortGloss = "some / of it",
                    senses = listOf("partitive/ablative pronom feble en"),
                    cards = cardsForIds("ca:clitic:en"),
                    subpos = "clitic",
                    morphemes = listOf(MorphemePiece(raw, "some/of it", "clitic")),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = listOf("ca:pronoms_febles"),
                        ),
                )
            )
        }
        if (
            nextRaw.isNotEmpty() &&
                nextRaw[0].isUpperCase() &&
                prevN !in setOf("", "viure", "viuen", "estar", "treballar", "estudiar")
        ) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "en",
                    pos = "det",
                    shortGloss = "[personal art.]",
                    senses =
                        listOf(
                            "Catalan masculine personal article en before a given name (en Joan, en Marc)"
                        ),
                    cards = cardsForIds("ca:det:core"),
                    subpos = "personal art.",
                    morphemes = listOf(MorphemePiece(raw, "pers.art.", "det")),
                    features = mapOf("gen" to "m"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Catalan places personal article en/na/el/la before people’s first names!"
                        ),
                )
            )
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "en",
                pos = "prep",
                shortGloss = "in / on",
                senses = listOf("preposition ‘in / on’ (before indefinite/demonstrative nouns)"),
                cards = cardsForIds("ca:prep:core"),
                morphemes = listOf(MorphemePiece(raw, "in/on", "prep")),
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun analyzeCaQue(raw: String, prevRaw: String, prevN: String): UniversalEntry {
        val prevLx = if (prevN.isNotEmpty()) caLex(prevN) else emptyList()
        val prevIn = if (prevN.isNotEmpty()) caInfl(prevN) else emptyList()
        val prevIsVerb =
            looksLikeVerb(prevRaw) || prevIn.any { it.pos == "verb" && "V.PTCP" !in it.features }
        val prevIsNom =
            prevN in QUE_NOM_PREVS ||
                (prevN !in QUE_SUB_PREVS &&
                    !prevIsVerb &&
                    ((prevLx.isNotEmpty() &&
                        prevLx[0].pos in setOf("noun", "propn", "adj", "num")) ||
                        (prevIn.isNotEmpty() &&
                            prevIn.any { it.pos == "noun" || it.pos == "adj" } &&
                            prevIn.none { it.pos == "verb" }) ||
                        (prevRaw.isNotEmpty() && prevRaw[0].isUpperCase())))
        val qp = if (prevIsNom) "pron" else "conj_sub"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "que",
                pos = qp,
                shortGloss = if (qp == "pron") "who / which" else "that / than",
                senses =
                    listOf(
                        if (qp == "pron") "relative pronoun ‘who/which/that’"
                        else "subordinating conjunction ‘that’"
                    ),
                cards = cardsForIds("ca:conj:core"),
                morphemes = listOf(MorphemePiece(raw, "that/which", qp)),
                meta =
                    V2NotesConcepts(
                        extraConcepts =
                            if (qp == "pron") listOf("core:relative_clause") else emptyList()
                    ),
            )
        )
    }

    private fun analyzeAuxOrClosed(raw: String, low: String): UniversalEntry? {
        SER_ESTAR_HAVER_CA[low]?.let { s ->
            val cid =
                when {
                    s.features["mood"] == "subj" -> "ca:mood:SBJV"
                    s.features["tense"] == "impf" -> "ca:tense:IPFV"
                    s.features["tense"] == "fut" -> "ca:tense:FUT"
                    s.features["form"] == "ptcp" -> "ca:form:PTCP"
                    else -> "ca:tense:PRS"
                }
            val unote = firstUsageNote(caLex(foldCa(s.lemma)))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = s.lemma,
                    pos = s.pos,
                    shortGloss = s.gloss,
                    senses = listOf("${s.lemma} — ${s.subpos}"),
                    cards = enrichCards(cardsForIds(cid), raw, s.lemma, s.pos),
                    subpos = s.subpos,
                    morphemes = listOf(MorphemePiece(raw, s.gloss, s.pos)),
                    features = s.features,
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            conceptPos = if (s.pos == "aux") "verb" else s.pos,
                            extraConcepts = listOf("ca:ser_estar_haver"),
                        ),
                )
            )
        }
        CLOSED_EXACT_CA[low]?.let { c ->
            val unote = firstUsageNote(caLex(foldCa(c.lemma)))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = c.lemma,
                    pos = c.pos,
                    shortGloss = c.gloss,
                    senses = listOf("${c.gloss} (${c.lemma})"),
                    cards = enrichCards(emptyList(), raw, c.lemma, c.pos),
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
        prevRaw: String,
        prevN: String,
    ): UniversalEntry? {
        val afterDet = prevN in AFTER_DET_CA
        val afterAux = prevN in AFTER_AUX_CA
        val bestLex =
            caLex(norm)
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        { if (afterDet && it.pos == "noun") 0 else 1 },
                        { it.freqRank },
                    )
                )
                .firstOrNull()
        tryCaMidSentencePropn(raw, low, prevRaw, bestLex)?.let {
            return it
        }
        val bestInfl = pickBestCaInfl(low, norm, afterAux, afterDet)
        if (bestInfl != null && shouldUseCaInfl(low, norm, bestLex, bestInfl, afterAux, afterDet)) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (bestLex != null) return buildLexEntry(raw, low, bestLex, bestInfl)
        return null
    }

    private fun tryCaMidSentencePropn(
        raw: String,
        low: String,
        prevRaw: String,
        bestLex: GrammarLexRow?,
    ): UniversalEntry? {
        if (raw.isEmpty() || !raw[0].isUpperCase() || prevRaw.isEmpty() || low in CAP_FUNC_SKIP_CA)
            return null
        if (bestLex != null && bestLex.pos != "propn" && low !in CAP_INSTITUTION_CA) return null
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = if (low == "lluís" || bestLex == null) raw else bestLex.lemma,
                pos = "propn",
                shortGloss = bestLex?.shortGloss ?: raw.take(18),
                senses = listOf("proper name ($raw)"),
                cards = cardsForIds("ca:pos:propn_num"),
                subpos = "name",
                morphemes = listOf(MorphemePiece(raw, raw.take(18), "propn")),
            )
        )
    }

    private fun pickBestCaInfl(
        low: String,
        norm: String,
        afterAux: Boolean,
        afterDet: Boolean,
    ): GrammarInflRow? {
        val inflAll = caInfl(norm)
        var best =
            inflAll
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        {
                            if (afterAux && it.pos == "verb") 0
                            else if (afterDet && (it.pos == "noun" || it.pos == "adj")) 0 else 1
                        },
                        {
                            if ((it.pos == "noun" || it.pos == "adj") && afterDet) 0
                            else if (it.pos == "verb") 0 else 1
                        },
                        {
                            if (
                                "IND" in it.features ||
                                    "NFIN" in it.features ||
                                    "V.PTCP" in it.features
                            )
                                0
                            else 1
                        },
                    )
                )
                .firstOrNull()
        if (afterDet && best != null && best.pos == "verb" && !afterAux) {
            val nomIn = inflAll.firstOrNull { it.pos == "noun" || it.pos == "adj" }
            if (nomIn != null) best = nomIn
            else if (low.endsWith("es") || low.endsWith("os") || low.endsWith("s")) best = null
        }
        return best
    }

    private fun shouldUseCaInfl(
        low: String,
        norm: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
        afterAux: Boolean,
        afterDet: Boolean,
    ): Boolean {
        if (bestInfl.surf.lowercase(Locale.ROOT) != low && norm != low) return false
        if (bestLex == null) return true
        val lexSurfLow = bestLex.surf.lowercase(Locale.ROOT)
        if (afterDet && (bestLex.pos == "noun" || bestLex.pos == "adj") && lexSurfLow == low)
            return false
        if (norm != low && lexSurfLow != low) return true
        if (afterAux && bestInfl.pos == "verb") return true
        return bestLex.pos !in setOf("prep", "conj", "det", "pron", "adv", "intj")
    }

    private fun buildInflEntry(raw: String, low: String, row: GrammarInflRow): UniversalEntry {
        val lemLex = caLex(foldCa(row.lemma))
        val base = lemLex.firstOrNull { it.pos == row.pos } ?: lemLex.firstOrNull()
        val fr = humanCaFeats(row.features)
        val short = base?.shortGloss ?: row.lemma
        val unote = base?.usageNotes.orEmpty()
        val reading =
            if (base != null && row.surf.lowercase(Locale.ROOT) == base.surf.lowercase(Locale.ROOT))
                base.reading
            else ""
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = if (base != null) base.senses.split(" | ").take(3) else listOf(row.lemma),
                cards = enrichCards(cardsForIds(fr.cardIds), raw, row.lemma, row.pos),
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
                        extraConcepts = if ("l·l" in low) listOf("ca:geminated_l") else emptyList(),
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
            if (row.subpos == "m" || row.subpos == "f") mapOf("gen" to row.subpos) else emptyMap()
        var cards = emptyList<UniversalCard>()
        var fLbl = row.subpos
        if (row.pos == "verb" && bestInfl != null && bestInfl.surf.lowercase(Locale.ROOT) == low) {
            val fr = humanCaFeats(bestInfl.features)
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
                cards = enrichCards(cards, raw, row.lemma, row.pos),
                reading = row.reading,
                subpos = fLbl,
                morphemes = listOf(MorphemePiece(raw, row.shortGloss, row.pos)),
                features = fDict,
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                        extraConcepts = if ("l·l" in low) listOf("ca:geminated_l") else emptyList(),
                    ),
            )
        )
    }

    private fun tryMentOrInflFallback(raw: String, low: String, norm: String): UniversalEntry? {
        if (norm.length >= 6 && norm.endsWith("ment")) {
            val stems =
                listOf(norm.dropLast(4), if (norm.endsWith("ament")) norm.dropLast(5) else "")
            for (ac in stems) {
                if (ac.length < 3) continue
                val b = caLex(ac).firstOrNull { it.pos == "adj" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = low,
                        pos = "adv",
                        shortGloss = "${b.shortGloss} (-ly)".take(18),
                        senses = listOf("adverb from ${b.lemma} + -ment"),
                        cards = enrichCards(emptyList(), raw, low, "adv"),
                        subpos = "-ment",
                        morphemes =
                            listOf(
                                MorphemePiece(raw.dropLast(4), b.shortGloss, "adj"),
                                MorphemePiece("ment", "-ly", "suffix"),
                            ),
                    )
                )
            }
        }
        if (norm.length >= 4) {
            val cands = mutableListOf<Triple<String, Map<String, String>, String>>()
            if (norm.endsWith("gues"))
                cands += Triple(norm.dropLast(4) + "ga", mapOf("num" to "pl", "gen" to "f"), "f.pl")
            if (norm.endsWith("ques"))
                cands += Triple(norm.dropLast(4) + "ca", mapOf("num" to "pl", "gen" to "f"), "f.pl")
            if (norm.endsWith("es")) {
                cands += Triple(norm.dropLast(2) + "a", mapOf("num" to "pl", "gen" to "f"), "f.pl")
                cands += Triple(norm.dropLast(2), mapOf("num" to "pl"), "pl")
            }
            if (norm.endsWith("os"))
                cands += Triple(norm.dropLast(2), mapOf("num" to "pl", "gen" to "m"), "m.pl")
            if (norm.endsWith("s")) cands += Triple(norm.dropLast(1), mapOf("num" to "pl"), "pl")
            if (norm.endsWith("a")) cands += Triple(norm.dropLast(1), mapOf("gen" to "f"), "f")
            for ((st, fd, slbl) in cands) {
                if (st.length < 3) continue
                val b = caLex(st).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = splitSenses(b.senses),
                        cards = enrichCards(emptyList(), raw, b.lemma, b.pos),
                        subpos = slbl,
                        morphemes = listOf(MorphemePiece(raw, "${b.shortGloss} ($slbl)", b.pos)),
                        features = fd,
                        meta = V2NotesConcepts(extraNote = "Inflected form ($slbl) of ${b.lemma}."),
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val VERB_HINTS_CA =
            setOf(
                "es",
                "son",
                "soc",
                "ets",
                "som",
                "sou",
                "era",
                "ha",
                "he",
                "has",
                "hem",
                "heu",
                "han",
                "va",
                "vaig",
                "vas",
                "vam",
                "vau",
                "van",
                "estic",
                "esta",
                "pots",
                "pot",
                "vull",
                "vol",
                "cal",
                "fa",
                "diu",
                "se",
                "ho",
                "hi",
                "en",
            )
        private val CLITIC_PREVS_CA =
            setOf(
                "no",
                "ja",
                "que",
                "si",
                "quan",
                "jo",
                "tu",
                "ell",
                "ella",
                "nosaltres",
                "vosaltres",
                "ells",
                "elles",
                "em",
                "et",
                "es",
                "ens",
                "us",
                "li",
                "tambe",
                "ara",
                "avui",
                "ahir",
            )
        private val QUE_SUB_PREVS =
            setOf(
                "fet",
                "manera",
                "cas",
                "forma",
                "mentre",
                "ja",
                "mes",
                "menys",
                "abans",
                "despres",
                "fins",
                "per",
                "encara",
                "tot",
                "sense",
                "pero",
                "com",
                "i",
                "o",
                "tan",
                "tant",
                "aixi",
                "sino",
                "doncs",
                "perque",
            )
        private val QUE_NOM_PREVS =
            setOf(
                "el",
                "la",
                "els",
                "les",
                "allo",
                "aixo",
                "un",
                "una",
                "uns",
                "unes",
                "aquell",
                "aquella",
                "aquells",
                "aquelles",
            )
        private val AFTER_DET_CA =
            setOf(
                "el",
                "la",
                "els",
                "les",
                "l'",
                "un",
                "una",
                "uns",
                "unes",
                "al",
                "als",
                "del",
                "dels",
                "pel",
                "pels",
                "aquest",
                "aquesta",
                "aquests",
                "aquestes",
                "meu",
                "meva",
                "seu",
                "seva",
                "cap",
                "molt",
                "molta",
                "molts",
                "moltes",
                "a",
                "de",
                "en",
                "amb",
                "per",
                "dos",
                "dues",
                "tres",
            )
        private val AFTER_AUX_CA =
            setOf(
                "he",
                "has",
                "ha",
                "hem",
                "heu",
                "han",
                "havia",
                "havien",
                "vaig",
                "vas",
                "va",
                "vam",
                "vau",
                "van",
            )
        private val CAP_FUNC_SKIP_CA =
            setOf(
                "el",
                "la",
                "els",
                "les",
                "un",
                "una",
                "en",
                "de",
                "a",
                "per",
                "amb",
                "i",
                "o",
                "no",
                "si",
                "que",
            )
        private val CAP_INSTITUTION_CA =
            setOf(
                "diputació",
                "departament",
                "banc",
                "generalitat",
                "ajuntament",
                "parlament",
                "govern",
                "universitat",
                "lluís",
            )
    }
}
