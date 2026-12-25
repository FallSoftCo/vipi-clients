package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.SqGrammarRules.CLOSED_EXACT_SQ
import co.fallsoft.vipi.immersion.SqGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.SqGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.SqGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_ADMIRATIVE_FORMS
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_ADMIR_ENDINGS
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_ARTICULATED_ADJS
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_ATTRIBUTION
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_DEF_SUFFIXES
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_DERIV_FALLBACKS
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_FUSED_CLITICS
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_GHEG_MAP
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_GHEG_PARTICIPLES
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_PREP_CASES
import co.fallsoft.vipi.immersion.SqGrammarRules.SQ_VERB_FALLBACKS
import co.fallsoft.vipi.immersion.SqGrammarRules.TOKEN_RE_SQ
import co.fallsoft.vipi.immersion.SqGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.SqGrammarRules.foldSq
import co.fallsoft.vipi.immersion.SqGrammarRules.foldSqPhrase
import co.fallsoft.vipi.immersion.SqGrammarRules.humanSqFeats
import java.io.File
import java.util.Locale

/** Offline Albanian (`sq`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class SqGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = SQ_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("sq", dbFile))

    private fun sqLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun sqInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 25)

    private fun getParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 40)) {
                val ps = feats.split(';').toSet()
                val plainInd = "ADM" !in ps && "SBJV" !in ps
                when {
                    "2s_pres" !in out && plainInd && ps.containsAll(SET_PRS_2SG) ->
                        out["2s_pres"] = surf
                    "3s_pres" !in out && plainInd && ps.containsAll(SET_PRS_3SG) ->
                        out["3s_pres"] = surf
                    "1s_aor" !in out &&
                        ("AOR" in ps || ("PST" in ps && "IPFV" !in ps)) &&
                        ps.containsAll(SET_1SG) -> out["1s_aor"] = surf
                    "3s_admir" !in out && ps.containsAll(SET_ADM_3SG) -> out["3s_admir"] = surf
                }
            }
            out
        }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_SQ) { v, st, en ->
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "sq:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevLow = if (wo > 0) normApos(rawPieces[wIdxs[wo - 1]].raw) else ""
                    val nextLow =
                        if (wo + 1 < wIdxs.size) normApos(rawPieces[wIdxs[wo + 1]].raw) else ""
                    val norm = foldSq(piece.raw)
                    var rm = support.regMarkers[norm]
                    if (
                        rm != null && norm == "mire" && piece.raw.lowercase(Locale.ROOT) == "mirë"
                    ) {
                        rm = null
                    }
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim =
                        analyzeWord(piece.raw, prevLow, nextLow, depth = 0)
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
        val rawJoined = foldSqPhrase(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldSqPhrase(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun normApos(s: String): String = s.lowercase(Locale.ROOT).replace('’', '\'')

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        val cid = if (rm.variety == "GHEG") "sq:register:gheg" else "sq:pos:adv"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rm.stdEquiv,
                pos = "intj",
                shortGloss = rm.stdEquiv.take(18),
                senses = listOf(rm.note),
                cards = cardsForIds(cid),
                subpos = vLow,
                features = mapOf("register" to vLow),
                meta =
                    V2NotesConcepts(
                        extraNote = rm.note,
                        extraConcepts = listOf("sq:tosk_gheg_register"),
                    ),
            )
        )
    }

    private fun looksVerbSq(w: String): Boolean {
        if (w.isEmpty()) return false
        val low = w.lowercase(Locale.ROOT)
        if (low in COMMON_VERBS_SQ) return true
        if (low in SQ_ARTICULATED_ADJS || low in CLOSED_EXACT_SQ) return false
        val folded = foldSq(low)
        if (sqInfl(folded).any { it.pos == "verb" }) {
            val lx = sqLex(folded)
            if (lx.isEmpty() || lx[0].pos == "verb") return true
        }
        return false
    }

    private fun enrichCards(
        base: List<UniversalCard>,
        pos: String,
        isDef: Boolean = false,
        isAdm: Boolean = false,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        if (isAdm) push("sq:mood:admirative", front = true)
        if (isDef) push("sq:def:article", front = true)
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> "sq:prep:core"
                "conj",
                "conj_sub" -> "sq:conj:core"
                "pron" -> "sq:pron:core"
                "det" -> "sq:art:linker"
                "adj" -> "sq:pos:adj"
                "adv",
                "part",
                "intj" -> "sq:pos:adv"
                "verb",
                "aux" -> "sq:tense:PRS"
                else -> "sq:pos:noun"
            }
        push(fb)
        return out
    }

    private fun splitDefMorphemes(raw: String, low: String, short: String): List<MorphemePiece>? {
        for (rule in SQ_DEF_SUFFIXES) {
            if (low.endsWith(rule.suffix) && low.length > rule.suffix.length + 1) {
                return listOf(
                    MorphemePiece(raw.dropLast(rule.suffix.length), short, "noun"),
                    MorphemePiece(raw.takeLast(rule.suffix.length), "the (${rule.label})", "det"),
                )
            }
        }
        return null
    }

    private fun tryPeelDefinite(raw: String, low: String): UniversalEntry? {
        if (low.length < 4) return null
        for (rule in SQ_DEF_SUFFIXES) {
            val suf = rule.suffix
            if (!low.endsWith(suf) || low.length <= suf.length + 1) continue
            val st = low.dropLast(suf.length)
            val cands = rule.adds.mapTo(mutableListOf()) { st + it }
            if (st.length >= 3 && st.last() in "rlmn" && st[st.length - 2] !in "aeiouyë") {
                cands += st.dropLast(1) + "ë" + st.last()
            }
            for (c in cands) {
                val fc = foldSq(c)
                val b =
                    sqLex(fc).firstOrNull {
                        it.pos == "noun" &&
                            (it.surf.lowercase(Locale.ROOT) == c || foldSq(it.surf) == fc)
                    } ?: continue
                val cidCase =
                    when (rule.features["case"]) {
                        "nom" -> "sq:case:NOM"
                        "acc" -> "sq:case:ACC"
                        else -> "sq:case:GEN_DAT"
                    }
                val cards =
                    enrichCards(cardsForIds("sq:def:article", cidCase), pos = "noun", isDef = true)
                val sufRaw = raw.takeLast(suf.length)
                val morphs =
                    listOf(
                        MorphemePiece(raw.dropLast(suf.length), b.shortGloss, "noun"),
                        MorphemePiece(sufRaw, "the (${rule.label})", "det"),
                    )
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "noun",
                        shortGloss = "the ${b.shortGloss}".take(18),
                        senses = listOf("definite ${rule.label} of ${b.lemma} (${b.shortGloss})"),
                        cards = cards,
                        subpos = rule.label,
                        morphemes = morphs,
                        features = rule.features,
                        meta =
                            V2NotesConcepts(
                                usageNotes = b.usageNotes,
                                extraNote =
                                    "Albanian postposed definite article -$sufRaw (${rule.label}) on ${b.lemma}.",
                                extraConcepts = listOf("sq:postposed_articles", "core:definite"),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun analyzeWord(
        raw: String,
        prevLow: String,
        nextLow: String,
        depth: Int,
    ): UniversalEntry? {
        val low = normApos(raw)
        val norm = foldSq(raw)

        analyzeLinkerOrClitic(raw, low, prevLow, nextLow)?.let {
            return it
        }
        if (depth < 3 && (low.startsWith("s'") || low.startsWith("ç'")) && low.length >= 4) {
            analyzeContraction(raw, low, nextLow, depth)?.let {
                return it
            }
        }
        analyzeFusedAdmirGheg(raw, low, prevLow)?.let {
            return it
        }
        analyzeClosed(raw, low, prevLow, nextLow)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, norm, prevLow)?.let {
            return it
        }
        tryProductiveFallbacks(raw, low)?.let {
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
                    cards = cardsForIds("sq:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun linkerEntry(
        raw: String,
        lemma: String,
        pos: String,
        gloss: String,
        sense: String,
        cardId: String,
        subpos: String,
        features: Map<String, String>,
        concept: String,
        unote: String = "",
    ): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = lemma,
                pos = pos,
                shortGloss = gloss,
                senses = listOf(sense),
                cards = cardsForIds(cardId),
                subpos = subpos,
                features = features,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = listOf(concept),
                    ),
            )
        )

    private fun analyzeLinkerOrClitic(
        raw: String,
        low: String,
        prevLow: String,
        nextLow: String,
    ): UniversalEntry? =
        when (low) {
            "të" -> analyzeTe(raw, prevLow, nextLow)
            "i" ->
                if (nextLow in I_CLITIC_NEXTS || looksVerbSq(nextLow)) {
                    linkerEntry(
                        raw,
                        "ai",
                        "pron",
                        "to him/her / them (clitic)",
                        "3sg dat / 3pl acc clitic i",
                        "sq:clitic:obj",
                        "3sg.dat/3pl.acc",
                        mapOf("per" to "3"),
                        "sq:subjunctive_te_clitics",
                    )
                } else {
                    linkerEntry(
                        raw,
                        "i",
                        "det",
                        "linking art. (m.sg)",
                        "preposed linking article i (m. nom. sg. adj/gen)",
                        "sq:art:linker",
                        "linker (m.sg)",
                        mapOf("gen" to "m", "num" to "sg", "role" to "linking_article"),
                        "sq:linking_articles",
                    )
                }
            "e" ->
                if (nextLow in E_CLITIC_NEXTS || looksVerbSq(nextLow)) {
                    linkerEntry(
                        raw,
                        "ai",
                        "pron",
                        "him/her/it (acc clitic)",
                        "3sg direct object clitic e",
                        "sq:clitic:obj",
                        "3sg.acc",
                        mapOf("case" to "acc", "per" to "3", "num" to "sg"),
                        "sq:subjunctive_te_clitics",
                    )
                } else {
                    linkerEntry(
                        raw,
                        "i",
                        "det",
                        "linking art. (f./acc)",
                        "preposed linking article e (f. nom. sg. / def. acc. / gen)",
                        "sq:art:linker",
                        "linker (f/acc)",
                        mapOf("gen" to "f", "role" to "linking_article"),
                        "sq:linking_articles",
                    )
                }
            else -> null
        }

    private fun analyzeTe(raw: String, prevLow: String, nextLow: String): UniversalEntry {
        if (prevLow in TE_SUBJ_PREVS || nextLow in TE_SUBJ_NEXTS) {
            val unote = sqLex("te").firstOrNull()?.usageNotes.orEmpty()
            return linkerEntry(
                raw,
                "të",
                "part",
                "to (subjunctive)",
                "subjunctive particle të",
                "sq:mood:subj",
                "subj. part.",
                mapOf("mood" to "subj"),
                "sq:subjunctive_te_clitics",
                unote,
            )
        }
        if (nextLow in TE_CLITIC_NEXTS) {
            return linkerEntry(
                raw,
                "ti",
                "pron",
                "you / to you (clitic)",
                "2sg object clitic të",
                "sq:clitic:obj",
                "2sg clitic",
                mapOf("per" to "2", "num" to "sg"),
                "sq:subjunctive_te_clitics",
            )
        }
        if (nextLow in SQ_ARTICULATED_ADJS || (prevLow.isNotEmpty() && !looksVerbSq(nextLow))) {
            return linkerEntry(
                raw,
                "i",
                "det",
                "linking art. (pl/obl.)",
                "preposed linking article të (adjectives & genitives)",
                "sq:art:linker",
                "linker (pl/obl)",
                mapOf("role" to "linking_article"),
                "sq:linking_articles",
            )
        }
        return linkerEntry(
            raw,
            "të",
            "part",
            "to (subjunctive)",
            "subjunctive particle të",
            "sq:mood:subj",
            "subj. part.",
            mapOf("mood" to "subj"),
            "sq:subjunctive_te_clitics",
        )
    }

    private fun analyzeContraction(
        raw: String,
        low: String,
        nextLow: String,
        depth: Int,
    ): UniversalEntry? {
        val stemR = raw.substring(2)
        val isS = low.startsWith("s'")
        val subP = analyzeWord(stemR, low.take(2), nextLow, depth = depth + 1) ?: return null
        val headCid = if (isS) "sq:neg:nuk_mos" else "sq:pron:core"
        val cards = enrichCards(cardsForIds(headCid) + subP.cards.take(2), pos = subP.pos)
        val pref = raw.take(2)
        val gl = (if (isS) "not ${subP.shortGloss}" else "what ${subP.shortGloss}").take(18)
        val senseLead =
            if (isS) "negated contraction s’ (= nuk)" else "question clitic ç’ (= çfarë)"
        val feats =
            LinkedHashMap(subP.features).apply {
                if (isS) put("polarity", "neg") else put("mood", "int")
            }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = subP.lemma,
                pos = subP.pos,
                shortGloss = gl,
                senses = listOf("$senseLead + $stemR (${subP.lemma})"),
                cards = cards,
                subpos = "${if (isS) "neg" else "Q"} ${subP.subpos}".trim(),
                morphemes =
                    listOf(
                        MorphemePiece(
                            pref,
                            if (isS) "not (nuk)" else "what (çfarë)",
                            if (isS) "part" else "pron",
                        ),
                        MorphemePiece(stemR, subP.shortGloss, subP.pos),
                    ),
                features = feats,
                meta =
                    V2NotesConcepts(
                        extraNote = "Spoken/texted clitic $pref attached directly to $stemR.",
                        extraConcepts =
                            listOf(
                                if (isS) "core:negation" else "core:question",
                                "sq:tosk_gheg_register",
                            ),
                    ),
            )
        )
    }

    private fun analyzeFusedAdmirGheg(raw: String, low: String, prevLow: String): UniversalEntry? {
        SQ_FUSED_CLITICS[low]?.let { fc ->
            val joined = fc.pairs.joinToString(" + ") { it.first }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = fc.lemma,
                    pos = "pron",
                    shortGloss = fc.gloss.take(18),
                    senses = listOf("fused clitic cluster (${fc.sublabel})"),
                    cards = cardsForIds("sq:clitic:obj"),
                    subpos = fc.sublabel,
                    morphemes = fc.pairs.map { (f, g) -> MorphemePiece(f, g, "clitic") },
                    features = mapOf("clitic" to "fused_pair"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Albanian fuses indirect + direct clitics into one word ($joined → $raw).",
                            extraConcepts = listOf("sq:subjunctive_te_clitics", "core:clitic"),
                        ),
                )
            )
        }
        if (low != "pasur") {
            SQ_ADMIRATIVE_FORMS[low]?.let { adm ->
                val unote = sqLex(foldSq(adm.lemma)).firstOrNull()?.usageNotes.orEmpty()
                val morphs =
                    if (raw.length >= 5) {
                        val stemForm = if (raw.length > 4) raw.dropLast(adm.perNum.length) else raw
                        listOf(
                            MorphemePiece(stemForm, "${adm.lemma} (participle stem)", adm.pos),
                            MorphemePiece(raw.takeLast(2), "admirative (-ka-)", "suffix"),
                        )
                    } else null
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = adm.lemma,
                        pos = adm.pos,
                        shortGloss = adm.gloss.take(18),
                        senses = listOf(adm.gloss, "admirative (habitore) of ${adm.lemma}"),
                        cards = cardsForIds("sq:mood:admirative"),
                        subpos = "ADMIR ${adm.perNum}",
                        morphemes = morphs,
                        features =
                            mapOf(
                                "mood" to "adm",
                                "per" to adm.perNum.take(1),
                                "num" to if ("sg" in adm.perNum) "sg" else "pl",
                            ),
                        paradigm = getParadigm(adm.lemma),
                        meta =
                            V2NotesConcepts(
                                usageNotes = unote,
                                extraNote =
                                    "Albanian admirative mood (mënyra habitore) on ${adm.lemma} expresses surprise, wonder, or sudden realization!",
                                extraConcepts = listOf("sq:admirative_mood"),
                            ),
                    )
                )
            }
        }
        if (prevLow == "me" && low in SQ_GHEG_PARTICIPLES) {
            val (glem, ggl) = SQ_GHEG_MAP[low] ?: (low to low)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = glem,
                    pos = "verb",
                    shortGloss = "to $ggl (Gheg)".take(18),
                    senses = listOf("Gheg short participle of $glem in ‘me $raw’ infinitive"),
                    cards = cardsForIds("sq:register:gheg"),
                    subpos = "Gheg inf.",
                    features = mapOf("register" to "gheg", "form" to "inf"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Northern Albanian / Kosovo Gheg infinitive: me $raw (= Tosk të $glem).",
                            extraConcepts = listOf("sq:tosk_gheg_register"),
                        ),
                )
            )
        }
        return null
    }

    private fun analyzeClosed(
        raw: String,
        low: String,
        prevLow: String,
        nextLow: String,
    ): UniversalEntry? {
        val spec = CLOSED_EXACT_SQ[low] ?: return null
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = LinkedHashMap(spec.features)
        var cids = spec.cardIds
        if (low == "më" && nextLow in ME_COMP_NEXTS) {
            rp = "part"
            rlem = "më"
            rgl = "more (comparative)"
            feats = linkedMapOf("deg" to "comp")
            cids = listOf("sq:pos:adv")
        } else if (low == "po" && looksVerbSq(nextLow)) {
            rp = "part"
            rlem = "po"
            rgl = "progressive (-ing now)"
            feats = linkedMapOf("aspect" to "prog")
            cids = listOf("sq:tense:PRS")
        } else if (low == "do" && nextLow != "të" && prevLow in DO_WANT_PREVS) {
            rp = "verb"
            rlem = "dua"
            rgl = "want(s) (2/3sg)"
            feats = linkedMapOf("tense" to "pres", "num" to "sg")
            cids = listOf("sq:tense:PRS")
        }
        val cards = enrichCards(cardsForIds(cids), pos = rp)
        val unote = sqLex(foldSq(rlem)).firstOrNull()?.usageNotes.orEmpty()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rlem,
                pos = rp,
                shortGloss = rgl,
                senses = listOf("$rgl ($rlem)"),
                cards = cards,
                subpos = feats["case"].orEmpty().ifEmpty { feats["tense"].orEmpty() },
                features = feats,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun analyzeLexOrInfl(
        raw: String,
        low: String,
        norm: String,
        prevLow: String,
    ): UniversalEntry? {
        val lex = sqLex(norm)
        val infl = sqInfl(norm)
        val bestLex = lex.firstOrNull { it.surf.lowercase(Locale.ROOT) == low } ?: lex.firstOrNull()
        val exactInfl = infl.filter { it.surf.lowercase(Locale.ROOT) == low }
        val inflPool = exactInfl.ifEmpty { infl }
        val bestInfl = pickBestInfl(inflPool, low, prevLow)
        if (bestInfl != null && shouldUseInfl(low, bestLex, bestInfl)) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (bestLex != null) return buildLexEntry(raw, low, bestLex, bestInfl)
        return null
    }

    private fun pickBestInfl(
        pool: List<GrammarInflRow>,
        low: String,
        prevLow: String,
    ): GrammarInflRow? {
        if (pool.isEmpty()) return null
        val isLinkerPrev = prevLow in LINKER_WORDS
        val isPrepPrev = prevLow in SQ_PREP_CASES
        return pool
            .sortedWith(
                compareBy(
                    { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                    { if ("ADM" in it.features) 0 else 1 },
                    {
                        when {
                            isLinkerPrev && (it.pos == "adj" || it.pos == "noun") -> 0
                            isPrepPrev && it.pos in NOUN_ADJ_PRON -> 0
                            it.pos == "verb" -> 0
                            else -> 1
                        }
                    },
                    {
                        if (
                            "DEF" in it.features ||
                                "NOM" in it.features ||
                                "ACC" in it.features ||
                                "PRS" in it.features ||
                                "AOR" in it.features
                        )
                            0
                        else 1
                    },
                )
            )
            .firstOrNull()
    }

    private fun shouldUseInfl(
        low: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
    ): Boolean {
        if (bestLex == null) return true
        val infSurfLow = bestInfl.surf.lowercase(Locale.ROOT)
        val lexSurfLow = bestLex.surf.lowercase(Locale.ROOT)
        if (infSurfLow == low && lexSurfLow != low) return true
        if ("ADM" in bestInfl.features) return true
        if (infSurfLow != bestInfl.lemma.lowercase(Locale.ROOT) && bestLex.pos !in CLOSED_POS) {
            val keepCommonNoun =
                bestLex.pos == "noun" &&
                    lexSurfLow == low &&
                    bestLex.freqRank < 1200 &&
                    bestInfl.pos != "noun"
            return !keepCommonNoun
        }
        return false
    }

    private fun buildInflEntry(raw: String, low: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = sqLex(foldSq(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val fr = humanSqFeats(row.features)
        val isDef = fr.features["def"] == "def"
        val isAdm = fr.features["mood"] == "adm"
        val cards =
            enrichCards(cardsForIds(fr.cardIds), pos = row.pos, isDef = isDef, isAdm = isAdm)
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val unote = base?.usageNotes.orEmpty()
        val morphs = if (isDef && row.pos == "noun") splitDefMorphemes(raw, low, short) else null
        val exC = buildList {
            if (isDef) add("sq:postposed_articles")
            if (isAdm) add("sq:admirative_mood")
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                subpos = fr.label,
                morphemes = morphs,
                features = fr.features,
                paradigm = if (row.pos == "verb") getParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { base?.etymo.orEmpty() },
                        extraConcepts = exC,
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
        val gen = extractJsonField(row.extraJson, "gen")
        var fDict = LinkedHashMap<String, String>()
        val fCardIds = mutableListOf<String>()
        var fLbl = row.subpos
        if (gen.isNotEmpty()) fDict["gen"] = gen
        if (
            bestInfl != null &&
                bestInfl.surf.lowercase(Locale.ROOT) == low &&
                bestInfl.pos == row.pos
        ) {
            val fr = humanSqFeats(bestInfl.features)
            fDict = LinkedHashMap(fr.features)
            fCardIds += fr.cardIds
            fLbl = fr.label
        }
        val cards =
            enrichCards(
                cardsForIds(fCardIds),
                pos = row.pos,
                isDef = fDict["def"] == "def",
                isAdm = fDict["mood"] == "adm",
            )
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = cards,
                reading = row.reading,
                subpos = fLbl,
                features = fDict,
                paradigm = if (row.pos == "verb") getParadigm(row.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = row.usageNotes, extraNote = row.preferredNote),
            )
        )
    }

    private fun tryProductiveFallbacks(raw: String, low: String): UniversalEntry? {
        tryPeelDefinite(raw, low)?.let {
            return it
        }
        if (low.length >= 4) {
            tryAdjFallback(raw, low)?.let {
                return it
            }
            tryVerbFallback(raw, low)?.let {
                return it
            }
        }
        tryAdmirFallback(raw, low)?.let {
            return it
        }
        if (low.length >= 5) {
            for (rule in SQ_DERIV_FALLBACKS) {
                if (low.endsWith(rule.suffix) && low.length >= rule.suffix.length + 3) {
                    val dLem =
                        (if (rule.dropChars > 0) low.dropLast(rule.dropChars) else low) +
                            rule.addStr
                    val cards =
                        enrichCards(
                            cardsForIds(rule.cardId),
                            pos = rule.pos,
                            isDef = rule.features["def"] == "def",
                        )
                    return buildEntry(
                        V2EntrySpec(
                            surface = raw,
                            lemma = dLem,
                            pos = rule.pos,
                            shortGloss = dLem.take(18),
                            senses = listOf("Albanian ${rule.pos} (${rule.label})"),
                            cards = cards,
                            subpos = rule.label,
                            features = rule.features,
                        )
                    )
                }
            }
        }
        return null
    }

    private fun tryAdjFallback(raw: String, low: String): UniversalEntry? {
        val cands = mutableListOf<Triple<String, Map<String, String>, String>>()
        if (low.endsWith("shme"))
            cands += Triple(low.dropLast(4) + "shëm", mapOf("gen" to "f"), "f./pl adj")
        if (low.endsWith("ore")) cands += Triple(low.dropLast(1), mapOf("gen" to "f"), "f./pl adj")
        if (low.endsWith("e") || low.endsWith("a") || low.endsWith("ë")) {
            cands +=
                Triple(
                    low.dropLast(1),
                    mapOf("gen" to if (low.endsWith("e")) "f" else "pl"),
                    "f./pl adj",
                )
        }
        if (low.endsWith("ësh"))
            cands += Triple(low.dropLast(3), mapOf("case" to "abl", "num" to "pl"), "abl.pl")
        for ((ac, afd, albl) in cands) {
            val b = sqLex(foldSq(ac)).firstOrNull { it.pos == "adj" } ?: continue
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "adj",
                    shortGloss = b.shortGloss,
                    senses = listOf("agreed adjective ($albl) of ${b.lemma} (${b.shortGloss})"),
                    cards = enrichCards(cardsForIds("sq:pos:adj"), pos = "adj"),
                    subpos = albl,
                    features = afd,
                )
            )
        }
        return null
    }

    private fun tryVerbFallback(raw: String, low: String): UniversalEntry? {
        for (rule in SQ_VERB_FALLBACKS) {
            if (!low.endsWith(rule.suffix) || low.length <= rule.suffix.length + 1) continue
            val st = low.dropLast(rule.suffix.length)
            for (ve in rule.vends) {
                val b = sqLex(foldSq(st + ve)).firstOrNull { it.pos == "verb" } ?: continue
                val cidV =
                    when {
                        rule.features["voice"] == "mpass" -> "sq:voice:mid"
                        rule.features["mood"] == "imp" -> "sq:mood:IMP"
                        rule.features["tense"] == "aor" -> "sq:tense:AOR"
                        else -> "sq:tense:PRS"
                    }
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("${rule.label} of ${b.lemma} (${b.shortGloss})"),
                        cards = enrichCards(cardsForIds(cidV), pos = "verb"),
                        subpos = rule.label,
                        features = rule.features,
                    )
                )
            }
        }
        return null
    }

    private fun tryAdmirFallback(raw: String, low: String): UniversalEntry? {
        for (asuf in SQ_ADMIR_ENDINGS) {
            if (!low.endsWith(asuf) || low.length < asuf.length + 3) continue
            val st = low.dropLast(asuf.length).trimEnd('u')
            for (vEnd in listOf("j", "oj", "ej", "")) {
                val b = sqLex(foldSq(st + vEnd)).firstOrNull { it.pos == "verb" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = "${b.shortGloss} (admir.)".take(18),
                        senses = listOf("admirative (habitore) of ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds("sq:mood:admirative"),
                        subpos = "ADMIR",
                        features = mapOf("mood" to "adm"),
                        meta = V2NotesConcepts(extraConcepts = listOf("sq:admirative_mood")),
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val SET_PRS_2SG = setOf("PRS", "2", "SG")
        private val SET_PRS_3SG = setOf("PRS", "3", "SG")
        private val SET_1SG = setOf("1", "SG")
        private val SET_ADM_3SG = setOf("ADM", "3", "SG")
        private val COMMON_VERBS_SQ =
            setOf(
                "shkoj",
                "shkosh",
                "shkon",
                "vij",
                "vish",
                "vjen",
                "flas",
                "flasësh",
                "punoj",
                "lexoj",
                "bëj",
                "bën",
                "pashë",
                "thashë",
                "dhashë",
                "jap",
                "jep",
                "pëlqen",
                "shihemi",
                "lutem",
                "fal",
                "falni",
                "dua",
                "do",
                "di",
                "harrosh",
                "jetë",
                "ketë",
                "jem",
                "jesh",
                "kem",
                "kesh",
            )
        private val TE_SUBJ_PREVS =
            setOf("do", "dua", "duhet", "mund", "për", "që", "pa", "më", "se", "nuk")
        private val TE_SUBJ_NEXTS =
            setOf(
                "mos",
                "u",
                "më",
                "i",
                "e",
                "na",
                "ju",
                "shihemi",
                "jetë",
                "ketë",
                "shkoj",
                "vij",
                "flas",
                "punoj",
                "bëj",
                "lexoj",
            )
        private val TE_CLITIC_NEXTS =
            setOf("lutem", "dua", "fal", "pashë", "thashë", "dhashë", "pres", "njoh", "shoh")
        private val I_CLITIC_NEXTS =
            setOf(
                "thashë",
                "dhashë",
                "jap",
                "jep",
                "pashë",
                "fola",
                "shkruaj",
                "dërgoj",
                "pëlqen",
                "duhet",
                "kam",
                "ke",
                "ka",
            )
        private val E_CLITIC_NEXTS =
            setOf(
                "di",
                "pashë",
                "lexoj",
                "lexova",
                "njoh",
                "shoh",
                "dua",
                "kam",
                "ke",
                "ka",
                "bëra",
                "mora",
                "gjeta",
                "dëgjova",
            )
        private val ME_COMP_NEXTS =
            setOf("i", "e", "të", "së", "mirë", "shumë", "shpejt", "bukur", "pak", "vonë", "herët")
        private val DO_WANT_PREVS = setOf("ti", "ai", "ajo", "çfarë", "kush", "nuk", "s'")
        private val LINKER_WORDS = setOf("i", "e", "të", "së")
        private val NOUN_ADJ_PRON = setOf("noun", "adj", "pron")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
    }
}
