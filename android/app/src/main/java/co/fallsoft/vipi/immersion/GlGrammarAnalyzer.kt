package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.GlGrammarRules.CLOSED_EXACT_GL
import co.fallsoft.vipi.immersion.GlGrammarRules.GL_ATTRIBUTION
import co.fallsoft.vipi.immersion.GlGrammarRules.GL_CONTRACTIONS
import co.fallsoft.vipi.immersion.GlGrammarRules.GL_ENCLITIC_EXACT
import co.fallsoft.vipi.immersion.GlGrammarRules.GL_ENCLITIC_SUFFIXES
import co.fallsoft.vipi.immersion.GlGrammarRules.GL_PERS_INF_RULES
import co.fallsoft.vipi.immersion.GlGrammarRules.GL_VERB_SUFFIX_RULES
import co.fallsoft.vipi.immersion.GlGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.GlGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.GlGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.GlGrammarRules.TOKEN_RE_GL
import co.fallsoft.vipi.immersion.GlGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.GlGrammarRules.foldGl
import co.fallsoft.vipi.immersion.GlGrammarRules.humanGlFeats
import java.io.File
import java.util.Locale

/** Offline Galician (`gl`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class GlGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = GL_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("gl", dbFile))

    private fun glLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun glInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 25)

    private fun getParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 50)) {
                val ps = feats.split(';').toSet()
                when {
                    "1s_pres" !in out && "PRS" in ps && "1" in ps && "SG" in ps && "SBJV" !in ps ->
                        out["1s_pres"] = surf
                    "1s_pret" !in out &&
                        ("PRET" in ps || "PST" in ps) &&
                        "1" in ps &&
                        "SG" in ps &&
                        "PQP" !in ps &&
                        "IPFV" !in ps -> out["1s_pret"] = surf
                    "pqp_3s" !in out && "PQP" in ps && "3" in ps && "SG" in ps ->
                        out["pqp_3s"] = surf
                    "pers_inf_1p" !in out && "PERS_INF" in ps && "1" in ps && "PL" in ps ->
                        out["pers_inf_1p"] = surf
                }
            }
            out
        }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_GL) { v, st, en ->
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "gl:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevLow =
                        if (wo > 0) rawPieces[wIdxs[wo - 1]].raw.lowercase(Locale.ROOT) else ""
                    val nextLow =
                        if (wo + 1 < wIdxs.size) rawPieces[wIdxs[wo + 1]].raw.lowercase(Locale.ROOT)
                        else ""
                    val rm = support.regMarkers[foldGl(piece.raw)]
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
        val rawJoined = foldGl(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldGl(tokens[it].raw) }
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
                cards = cardsForIds("gl:pos:adv"),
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

    private fun enrichCards(cards: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (cards.isNotEmpty()) return cards
        val cid =
            when (pos) {
                "prep" -> "gl:prep:core"
                "contraction" -> "gl:prep:contraction"
                "conj",
                "conj_sub" -> "gl:conj:core"
                "pron" -> "gl:pron:che_te"
                "det" -> "gl:det:article"
                "adj" -> "gl:pos:adj"
                "adv",
                "part",
                "intj" -> "gl:pos:adv"
                "verb" -> "gl:tense:PRS"
                "aux" -> "gl:verb:ser_estar"
                else -> "gl:pos:noun"
            }
        return cardsForIds(cid)
    }

    private fun analyzeWord(raw: String, prevLow: String, nextLow: String): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT)
        val norm = foldGl(raw)

        analyzeContraction(raw, low)?.let {
            return it
        }
        if (low in GL_ENCLITIC_EXACT) {
            tryEnclitic(raw, low)?.let {
                return it
            }
        }
        analyzeClosed(raw, low, prevLow, nextLow)?.let {
            return it
        }
        tryPersonalInfinitive(raw, low)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, norm)?.let {
            return it
        }
        tryEnclitic(raw, low)?.let {
            return it
        }
        tryProductiveVerb(raw, low)?.let {
            return it
        }
        tryProductiveNominal(raw, low)?.let {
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
                    cards = cardsForIds("gl:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun analyzeContraction(raw: String, low: String): UniversalEntry? {
        val c = GL_CONTRACTIONS[low] ?: return null
        val lRows = glLex(foldGl(low)).ifEmpty { glLex(c.basePrep) }
        val unote = lRows.firstOrNull()?.usageNotes.orEmpty()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = c.basePrep,
                pos = "contraction",
                shortGloss = c.gloss,
                senses = listOf("Galician contraction ${c.exp} (${c.gloss})"),
                cards = cardsForIds("gl:prep:contraction"),
                subpos = c.exp,
                morphemes = c.morphemes,
                features = mapOf("contr" to c.exp),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote =
                            unote.ifEmpty { "Obligatory Galician contraction: ${c.exp} → $raw." },
                        extraConcepts = listOf("gl:preposition_contractions"),
                    ),
            )
        )
    }

    private fun analyzeClosed(
        raw: String,
        low: String,
        prevLow: String,
        nextLow: String,
    ): UniversalEntry? {
        val spec = CLOSED_EXACT_GL[low] ?: return null
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = LinkedHashMap(spec.features)
        var cids = spec.cardIds
        when {
            low == "a" && prevLow in ESTAR_A_PREVS -> {
                rp = "prep"
                rlem = "a"
                rgl = "to / -ing (estar a)"
                cids = listOf("gl:prog:estar_a", "gl:prep:core")
            }
            low == "a" && nextLow in A_PREP_NEXTS -> {
                rp = "prep"
                rlem = "a"
                rgl = "to / [anim. obj.]"
                cids = listOf("gl:prep:core")
            }
            low == "se" && prevLow in SE_REFL_PREVS -> {
                rp = "pron"
                rlem = "se"
                rgl = "oneself / passive"
                feats = linkedMapOf("refl" to "yes")
                cids = listOf("gl:clitic:enclitic")
            }
            low == "che" && (prevLow in CHE_SOL_PREVS || nextLow in CHE_SOL_NEXTS) -> {
                rgl = "solidarity dative (mate/you know!)"
                feats =
                    linkedMapOf(
                        "case" to "dat",
                        "solidarity" to "yes",
                        "per" to "2",
                        "num" to "sg",
                    )
                cids = listOf("gl:clitic:solidarity", "gl:pron:che_te")
            }
        }
        val cards = enrichCards(cardsForIds(cids), rp)
        val lRows = glLex(foldGl(low)).ifEmpty { glLex(foldGl(rlem)) }
        val unote = lRows.firstOrNull()?.usageNotes.orEmpty()
        val exC =
            when {
                low == "che" -> listOf("gl:solidarity_dative")
                feats["tense"] == "pqp" -> listOf("gl:synthetic_pluperfect")
                else -> emptyList()
            }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rlem,
                pos = rp,
                shortGloss = rgl,
                senses = listOf("$rgl ($rlem)"),
                cards = cards,
                subpos = feats["tense"].orEmpty().ifEmpty { feats["case"].orEmpty() },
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

    private fun tryPersonalInfinitive(raw: String, low: String): UniversalEntry? {
        if (low.length > 64) return null
        for (rule in GL_PERS_INF_RULES) {
            val slen = rule.suffix.length
            if (!low.endsWith(rule.suffix) || low.length < slen + 2) continue
            val candInf = low.dropLast(slen - 1)
            val candNorm = foldGl(candInf)
            val b =
                glLex(candNorm).firstOrNull { it.pos == "verb" && foldGl(it.surf) == candNorm }
                    ?: continue
            val endPart = raw.takeLast(slen - 1)
            val morphs =
                listOf(
                    MorphemePiece(raw.dropLast(slen - 1), b.shortGloss, "verb"),
                    MorphemePiece(endPart, rule.label, "suffix"),
                )
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses =
                        listOf(
                            "personal infinitive (${rule.label}) of ${b.lemma} (${b.shortGloss})"
                        ),
                    cards = cardsForIds("gl:verb:pers_inf"),
                    subpos = rule.label,
                    morphemes = morphs,
                    features = rule.features,
                    paradigm = getParadigm(b.lemma),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote =
                                "Galician personal infinitive: ${b.lemma} + -$endPart (${rule.label}).",
                            extraConcepts = listOf("gl:personal_infinitive"),
                        ),
                )
            )
        }
        return null
    }

    private fun tryEnclitic(raw: String, low: String): UniversalEntry? {
        GL_ENCLITIC_EXACT[low]?.let { spec ->
            val unote = glLex(foldGl(spec.lemma)).firstOrNull()?.usageNotes.orEmpty()
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = spec.lemma,
                    pos = "verb",
                    shortGloss = spec.gloss,
                    senses = listOf("${spec.gloss} (${spec.lemma} + enclitic)"),
                    cards = cardsForIds(spec.cardIds),
                    subpos = spec.label,
                    morphemes = spec.morphemes,
                    features = spec.features,
                    paradigm = getParadigm(spec.lemma),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = "Galician hyphen-free enclisis on ${spec.lemma}.",
                            extraConcepts = listOf("gl:enclitic_pronouns"),
                        ),
                )
            )
        }
        if (low.length < 5 || low.length > 64) return null
        for ((csuf, cgl) in GL_ENCLITIC_SUFFIXES) {
            if (!low.endsWith(csuf) || low.length <= csuf.length + 2) continue
            val stemRaw = raw.dropLast(csuf.length)
            val stemNorm = foldGl(stemRaw)
            val cands =
                if (csuf == "lo" || csuf == "la") {
                    listOf(stemNorm, stemNorm + "r", stemNorm + "s")
                } else {
                    listOf(stemNorm)
                }
            for (c in cands) {
                matchEncliticCandidate(raw, stemRaw, csuf, cgl, c)?.let {
                    return it
                }
            }
        }
        return null
    }

    private fun matchEncliticCandidate(
        raw: String,
        stemRaw: String,
        csuf: String,
        cgl: String,
        cand: String,
    ): UniversalEntry? {
        val sufRaw = raw.takeLast(csuf.length)
        val b = glLex(cand).firstOrNull { it.pos == "verb" }
        if (b != null) {
            val morphs =
                listOf(
                    MorphemePiece(stemRaw, b.shortGloss, "verb"),
                    MorphemePiece(sufRaw, cgl, "pron"),
                )
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = "${b.shortGloss} $cgl".take(20),
                    senses = listOf("${b.lemma} (${b.shortGloss}) + enclitic $csuf ($cgl)"),
                    cards = cardsForIds("gl:clitic:enclitic"),
                    subpos = "enclitic +$csuf",
                    morphemes = morphs,
                    features = mapOf("enclitic" to csuf),
                    paradigm = getParadigm(b.lemma),
                    meta = V2NotesConcepts(extraConcepts = listOf("gl:enclitic_pronouns")),
                )
            )
        }
        val ir = glInfl(cand).firstOrNull { it.pos == "verb" } ?: return null
        val lemRows = glLex(foldGl(ir.lemma)).filter { it.pos == "verb" }
        val base = lemRows.firstOrNull()
        val fr = humanGlFeats(ir.features)
        val fDict = LinkedHashMap(fr.features)
        fDict["enclitic"] = csuf
        val short = base?.shortGloss ?: ir.lemma
        val cids = listOf("gl:clitic:enclitic") + fr.cardIds.filter { it != "gl:clitic:enclitic" }
        val morphs =
            listOf(MorphemePiece(stemRaw, short, "verb"), MorphemePiece(sufRaw, cgl, "pron"))
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = ir.lemma,
                pos = "verb",
                shortGloss = short,
                senses = listOf("${ir.lemma} ($short) + enclitic $csuf ($cgl)"),
                cards = cardsForIds(cids),
                subpos = "${fr.label} +$csuf",
                morphemes = morphs,
                features = fDict,
                paradigm = getParadigm(ir.lemma),
                meta = V2NotesConcepts(extraConcepts = listOf("gl:enclitic_pronouns")),
            )
        )
    }

    private fun analyzeLexOrInfl(raw: String, low: String, norm: String): UniversalEntry? {
        if (norm.length > 80) return null
        val lex = glLex(norm)
        val infl = glInfl(norm)
        val exactLex = lex.filter { it.surf.lowercase(Locale.ROOT) == low }
        val bestLex = exactLex.firstOrNull() ?: lex.firstOrNull()
        val exactInfl = infl.filter { it.surf.lowercase(Locale.ROOT) == low }
        val inflPool = exactInfl.ifEmpty { infl }
        val isPqpShape = PQP_ENDINGS.any { low.endsWith(it) }
        val isPersInfShape = PERS_INF_ENDINGS.any { low.endsWith(it) }
        val bestInfl =
            inflPool
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        { if ("PQP" in it.features && isPqpShape) 0 else 1 },
                        { if ("PERS_INF" in it.features && isPersInfShape) 0 else 1 },
                        { if (it.pos == "verb") 0 else 1 },
                    )
                )
                .firstOrNull()

        if (bestInfl != null && shouldUseInfl(low, bestLex, bestInfl)) {
            return buildInflEntry(raw, bestInfl)
        }
        if (bestLex != null) return buildLexEntry(raw, low, bestLex, bestInfl)
        return null
    }

    private fun shouldUseInfl(
        low: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
    ): Boolean {
        if (bestLex == null) return true
        val lexLow = bestLex.surf.lowercase(Locale.ROOT)
        val infLow = bestInfl.surf.lowercase(Locale.ROOT)
        if (infLow == low && lexLow != low) return true
        if (infLow != bestInfl.lemma.lowercase(Locale.ROOT) && bestLex.pos !in CLOSED_POS) {
            val keepCommonNom =
                (bestLex.pos == "noun" || bestLex.pos == "adj") &&
                    lexLow == low &&
                    bestLex.freqRank < 1200 &&
                    bestInfl.pos != bestLex.pos
            return !keepCommonNom
        }
        return false
    }

    private fun buildInflEntry(raw: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = glLex(foldGl(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val fr = humanGlFeats(row.features)
        val cards = enrichCards(cardsForIds(fr.cardIds), row.pos)
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val unote = base?.usageNotes.orEmpty()
        val exC =
            when {
                fr.features["tense"] == "pqp" -> listOf("gl:synthetic_pluperfect")
                fr.features["form"] == "pers_inf" -> listOf("gl:personal_infinitive")
                else -> emptyList()
            }
        val mGloss = if (fr.label.isNotEmpty()) "$short (${fr.label})" else short
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                subpos = fr.label,
                morphemes = listOf(MorphemePiece(raw, mGloss, row.pos)),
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
        var fDict: Map<String, String> = emptyMap()
        var fCardIds: List<String> = emptyList()
        var fSubpos = row.subpos
        if (
            bestInfl != null &&
                bestInfl.surf.lowercase(Locale.ROOT) == low &&
                bestInfl.pos == row.pos
        ) {
            val fr = humanGlFeats(bestInfl.features)
            fDict = fr.features
            fCardIds = fr.cardIds
            fSubpos = fr.label
        }
        val cards = enrichCards(cardsForIds(fCardIds), row.pos)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = cards,
                reading = row.reading,
                subpos = fSubpos,
                features = fDict,
                paradigm = if (row.pos == "verb") getParadigm(row.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = row.usageNotes, extraNote = row.preferredNote),
            )
        )
    }

    private fun tryProductiveVerb(raw: String, low: String): UniversalEntry? {
        if (low.length > 64) return null
        for (rule in GL_VERB_SUFFIX_RULES) {
            if (!low.endsWith(rule.suffix) || low.length <= rule.suffix.length + 2) continue
            val cand = foldGl(low.dropLast(rule.suffix.length) + rule.add)
            val b = glLex(cand).firstOrNull { it.pos == "verb" } ?: continue
            val exC =
                if (rule.features["tense"] == "pqp") listOf("gl:synthetic_pluperfect")
                else emptyList()
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = listOf("${rule.label} of ${b.lemma} (${b.shortGloss})"),
                    cards = cardsForIds(rule.cardId),
                    subpos = rule.label,
                    features = rule.features,
                    meta = V2NotesConcepts(extraConcepts = exC),
                )
            )
        }
        return null
    }

    private fun tryProductiveNominal(raw: String, low: String): UniversalEntry? {
        if (low.length > 64) return null
        for (dsuf in DIM_SUFFIXES) {
            if (!low.endsWith(dsuf) || low.length <= dsuf.length + 2) continue
            val st = foldGl(low.dropLast(dsuf.length))
            for (add in DIM_ADDS) {
                val b =
                    glLex(st + add).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = "little ${b.shortGloss}".take(20),
                        senses =
                            listOf(
                                "affectionate Galician diminutive of ${b.lemma} (${b.shortGloss})"
                            ),
                        cards = cardsForIds("gl:pos:noun"),
                        subpos = "dim. (-iño)",
                        features = mapOf("dim" to "yes"),
                    )
                )
            }
        }
        if (low.endsWith("mente") && low.length >= 8) {
            val stM = foldGl(low.dropLast(5))
            val candsM = if (stM.endsWith("a")) listOf(stM, stM.dropLast(1) + "o") else listOf(stM)
            for (cm in candsM) {
                val b = glLex(cm).firstOrNull { it.pos == "adj" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = low,
                        pos = "adv",
                        shortGloss = "${b.shortGloss}ly".take(20),
                        senses = listOf("adverb from ${b.lemma} (${b.shortGloss}) + -mente"),
                        cards = cardsForIds("gl:pos:adv"),
                        subpos = "adv (-mente)",
                        morphemes =
                            listOf(
                                MorphemePiece(raw.dropLast(5), b.shortGloss, "adj"),
                                MorphemePiece("mente", "-ly", "suffix"),
                            ),
                    )
                )
            }
        }
        return tryProductivePluralOrGender(raw, low)
    }

    private fun tryProductivePluralOrGender(raw: String, low: String): UniversalEntry? {
        for ((sufG, fg) in GENDER_PL_SUFFIXES) {
            if (!low.endsWith(sufG) || low.length <= sufG.length + 2) continue
            val stG = foldGl(low.dropLast(sufG.length))
            val b = glLex(stG + "o").firstOrNull { it.pos == "adj" || it.pos == "noun" } ?: continue
            val cid = if (b.pos == "adj") "gl:pos:adj" else "gl:pos:noun"
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = b.pos,
                    shortGloss = b.shortGloss,
                    senses = listOf("inflected form of ${b.lemma} (${b.shortGloss})"),
                    cards = cardsForIds(cid),
                    subpos = "${fg["gen"].orEmpty()} ${fg["num"].orEmpty()}",
                    features = fg,
                )
            )
        }
        if (low.endsWith("is") && low.length >= 4) {
            val b =
                glLex(foldGl(low.dropLast(2) + "l")).firstOrNull {
                    it.pos == "noun" || it.pos == "adj"
                }
            if (b != null) {
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = listOf("plural of ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds("gl:pos:noun"),
                        subpos = "pl (-l→-is)",
                        features = mapOf("num" to "pl"),
                    )
                )
            }
        }
        if ((low.endsWith("s") || low.endsWith("es")) && low.length >= 4) {
            for (trim in listOf(1, 2)) {
                if (trim == 2 && !low.endsWith("es")) continue
                val b =
                    glLex(foldGl(low.dropLast(trim))).firstOrNull {
                        it.pos == "noun" || it.pos == "adj"
                    } ?: continue
                val cid = if (b.pos == "noun") "gl:pos:noun" else "gl:pos:adj"
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = listOf("plural of ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds(cid),
                        subpos = "pl",
                        features = mapOf("num" to "pl"),
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val ESTAR_A_PREVS =
            setOf(
                "estou",
                "estás",
                "está",
                "estamos",
                "están",
                "estaba",
                "comezar",
                "empezar",
                "vou",
                "fun",
                "ir",
                "chegar",
                "axudar",
            )
        private val A_PREP_NEXTS =
            setOf(
                "santiago",
                "vigo",
                "coruña",
                "galicia",
                "ninguén",
                "todos",
                "traballar",
                "falar",
                "comer",
                "ver",
                "facer",
                "dicir",
                "chegar",
            )
        private val SE_REFL_PREVS =
            setOf("non", "que", "xa", "tamén", "sempre", "nunca", "como", "onde", "aquí")
        private val CHE_SOL_PREVS = setOf("non", "que", "chove", "vai", "hai", "é", "iso")
        private val CHE_SOL_NEXTS = setOf("sei", "vou", "é", "hai", "moito")
        private val PQP_ENDINGS = listOf("ra", "ras", "ramos", "rades", "ran")
        private val PERS_INF_ENDINGS = listOf("rmos", "rdes", "ren")
        private val DIM_SUFFIXES =
            listOf("ciño", "ciña", "quiño", "quiña", "guiño", "guiña", "iño", "iña")
        private val DIM_ADDS = listOf("", "o", "a", "e", "go", "co", "ca")
        private val GENDER_PL_SUFFIXES =
            listOf(
                "as" to mapOf("gen" to "f", "num" to "pl"),
                "os" to mapOf("gen" to "m", "num" to "pl"),
                "a" to mapOf("gen" to "f", "num" to "sg"),
            )
    }
}
