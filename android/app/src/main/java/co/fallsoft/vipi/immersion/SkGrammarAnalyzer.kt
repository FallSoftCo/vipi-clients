package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.SkGrammarRules.ADJ_FALLBACK_SK
import co.fallsoft.vipi.immersion.SkGrammarRules.CLOSED_EXACT_SK
import co.fallsoft.vipi.immersion.SkGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.SkGrammarRules.NOUN_FALLBACK_SK
import co.fallsoft.vipi.immersion.SkGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.SkGrammarRules.PAST_FALLBACK_SK
import co.fallsoft.vipi.immersion.SkGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.SkGrammarRules.SK_CLITIC_SLOTS
import co.fallsoft.vipi.immersion.SkGrammarRules.SK_PREP_CASES
import co.fallsoft.vipi.immersion.SkGrammarRules.TOKEN_RE_SK
import co.fallsoft.vipi.immersion.SkGrammarRules.VERB_FALLBACK_SK
import co.fallsoft.vipi.immersion.SkGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.SkGrammarRules.foldSk
import co.fallsoft.vipi.immersion.SkGrammarRules.hasRhythmicShorteningSk
import co.fallsoft.vipi.immersion.SkGrammarRules.humanSkFeats
import java.io.File
import java.util.Locale

/** Offline Slovak (`sk`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class SkGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(
        support,
        isRtl = false,
        attribution =
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UD_Slovak-SNK (CC BY-SA 4.0) · FrequencyWords (MIT)",
    ) {
    constructor(dbFile: File) : this(GrammarDbSupport("sk", dbFile))

    private fun skLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun skInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 20)

    private fun skParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 40)) {
                val ps = feats.split(';').toSet()
                when {
                    "1s_pres" !in out && ps.containsAll(listOf("PRS", "1", "SG")) ->
                        out["1s_pres"] = surf
                    "3s_pres" !in out && ps.containsAll(listOf("PRS", "3", "SG")) ->
                        out["3s_pres"] = surf
                    "1p_pres" !in out && ps.containsAll(listOf("PRS", "1", "PL")) ->
                        out["1p_pres"] = surf
                    "past_m" !in out &&
                        ("PST" in ps || "V.PTCP" in ps) &&
                        "MASC" in ps &&
                        "SG" in ps -> out["past_m"] = surf
                }
            }
            out
        }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_SK) { v, st, en ->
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "sk:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevLow =
                        if (wo > 0) rawPieces[wIdxs[wo - 1]].raw.lowercase(Locale.ROOT) else ""
                    val nextLow =
                        if (wo + 1 < wIdxs.size) rawPieces[wIdxs[wo + 1]].raw.lowercase(Locale.ROOT)
                        else ""
                    tokens += processWordToken(piece, prevLow, nextLow, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawJoined = foldSk(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldSk(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions = detectConstructions(tokens, wordIdxs)
        val hasVy = wordIdxs.any { wi ->
            val r = tokens[wi].raw
            r in VY_CAPS || r.lowercase(Locale.ROOT) in VY_LOWER
        }
        if (hasVy) {
            constructions +=
                ClauseBracket(
                    type = "vykanie_politeness",
                    shortLabel = "vykanie",
                    label = "Formal polite address (vykanie — Vy + 2pl)",
                    surface = "Vy",
                    explanation = "Uses 2nd-person plural Vy verbs for respectful polite address.",
                )
        }
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                hasVy -> "formal_vykanie"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun processWordToken(
        piece: V2RawPiece,
        prevLow: String,
        nextLow: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val rm = support.regMarkers[foldSk(piece.raw)]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(piece.raw, prevLow, nextLow, depth = 0)
        if (prim == null && rm != null) {
            val varLow = rm.variety.lowercase(Locale.ROOT)
            prim =
                buildEntry(
                    V2EntrySpec(
                        surface = piece.raw,
                        lemma = rm.stdEquiv,
                        pos = "intj",
                        shortGloss = rm.stdEquiv.take(18),
                        senses = listOf(rm.note),
                        cards = cardsForIds("sk:pos:adv"),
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

    private fun enrichCardsSk(
        base: List<UniversalCard>,
        low: String,
        pos: String,
        isNegV: Boolean = false,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        if (isNegV) push("sk:neg:prefix", front = true)
        if (hasRhythmicShorteningSk(low, pos)) push("sk:rhythmic:law")
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> "sk:prep:core"
                "conj",
                "conj_sub" -> "sk:conj:core"
                "pron",
                "det" -> "sk:pron:core"
                "adj" -> "sk:pos:adj"
                "adv",
                "part",
                "intj" -> "sk:pos:adv"
                "verb" -> if (low.endsWith("ť")) "sk:form:NFIN" else "sk:tense:PRS"
                "aux" -> "sk:tense:PRS"
                else -> "sk:pos:noun"
            }
        push(fb)
        return out
    }

    private fun analyzeWord(
        raw: String,
        prevLow: String,
        nextLow: String,
        depth: Int,
    ): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT)
        val norm = foldSk(raw)
        analyzeClosedExact(raw, low, prevLow, nextLow)?.let {
            return it
        }
        tryNeNegation(raw, low)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, norm, prevLow)?.let {
            return it
        }
        productiveFallbackSk(raw, low, norm, depth)?.let {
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
                    cards = cardsForIds("sk:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun analyzeClosedExact(
        raw: String,
        low: String,
        prevLow: String,
        nextLow: String,
    ): UniversalEntry? {
        val spec = CLOSED_EXACT_SK[low] ?: return null
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if (
            low == "si" && (SI_NEXT_ENDINGS.any { nextLow.endsWith(it) } || prevLow in SI_PREV_REFL)
        ) {
            rp = "pron"
            rlem = "si"
            rgl = "for oneself (refl.dat)"
            feats = mapOf("case" to "dat", "refl" to "yes")
            cids = listOf("sk:clitic:wackernagel", "sk:case:DAT")
        }
        val cards = enrichCardsSk(cardsForIds(cids), low, rp)
        val unote = skLex(foldSk(rlem)).firstOrNull()?.usageNotes.orEmpty()
        val exC =
            when {
                low in SK_CLITIC_SLOTS -> listOf("sk:clitic_wackernagel")
                low in VY_CONCEPT_WORDS -> listOf("sk:vykanie_politeness")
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
                subpos = feats["case"] ?: feats["tense"] ?: "",
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = if (rp == "aux") "verb" else rp,
                        extraConcepts = exC,
                    ),
            )
        )
    }

    private fun tryNeNegation(raw: String, low: String): UniversalEntry? {
        if (!low.startsWith("ne") || low.length < 5 || low in NE_EXCEPTIONS_SK) return null
        val stemRaw = raw.substring(2)
        val stemLow = low.substring(2)
        val stemNorm = foldSk(stemRaw)
        val vInfl =
            skInfl(stemNorm).filter {
                it.pos == "verb" &&
                    (it.surf.lowercase(Locale.ROOT) == stemLow || foldSk(it.surf) == stemNorm)
            }
        if (vInfl.isNotEmpty()) {
            val best =
                vInfl
                    .sortedWith(
                        compareBy(
                            { if (it.surf.lowercase(Locale.ROOT) == stemLow) 0 else 1 },
                            { if ("PRS" in it.features || "PST" in it.features) 0 else 1 },
                        )
                    )[0]
            val base = skLex(foldSk(best.lemma)).firstOrNull { it.pos == "verb" }
            val asp = base?.let { extractJsonField(it.extraJson, "asp") }.orEmpty()
            val fr = humanSkFeats(best.features, asp)
            val fDict = LinkedHashMap(fr.features)
            fDict["polarity"] = "neg"
            val baseGloss = base?.shortGloss ?: best.lemma
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = best.lemma,
                    pos = "verb",
                    shortGloss = "not $baseGloss".take(18),
                    senses = listOf("negated form of ${best.lemma} ($baseGloss)"),
                    cards = enrichCardsSk(cardsForIds(fr.cardIds), low, "verb", isNegV = true),
                    subpos = "neg ${fr.label}".trim(),
                    morphemes =
                        listOf(
                            MorphemePiece(raw.take(2), "not", "part"),
                            MorphemePiece(stemRaw, baseGloss, "verb"),
                        ),
                    features = fDict,
                    paradigm = skParadigm(best.lemma),
                    meta =
                        V2NotesConcepts(
                            usageNotes = base?.usageNotes.orEmpty(),
                            extraNote =
                                "Slovak glues verbal negation ne- directly onto ${best.lemma}.",
                            extraConcepts = listOf("core:negation", "sk:aspect_pairs"),
                        ),
                )
            )
        }
        val b =
            skLex(stemNorm).firstOrNull {
                it.pos == "verb" && it.surf.lowercase(Locale.ROOT) == stemLow
            } ?: return null
        val baseCards = if (low.endsWith("ť")) cardsForIds("sk:form:NFIN") else emptyList()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = b.lemma,
                pos = "verb",
                shortGloss = "not ${b.shortGloss}".take(18),
                senses = listOf("negated infinitive of ${b.lemma}"),
                cards = enrichCardsSk(baseCards, low, "verb", isNegV = true),
                subpos = "neg inf",
                morphemes =
                    listOf(
                        MorphemePiece(raw.take(2), "not", "part"),
                        MorphemePiece(stemRaw, b.shortGloss, "verb"),
                    ),
                features = mapOf("polarity" to "neg", "form" to "inf"),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraConcepts = listOf("core:negation"),
                    ),
            )
        )
    }

    private fun analyzeLexOrInfl(
        raw: String,
        low: String,
        norm: String,
        prevLow: String,
    ): UniversalEntry? {
        val lex = skLex(norm)
        val infl = skInfl(norm)
        val exactLex = lex.filter { it.surf.lowercase(Locale.ROOT) == low }
        val exactInfl = infl.filter { it.surf.lowercase(Locale.ROOT) == low }
        val bestLex = exactLex.firstOrNull() ?: lex.firstOrNull()
        val inflPool = exactInfl.ifEmpty { infl }
        val bestInfl =
            inflPool
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        {
                            if (prevLow in SK_PREP_CASES && it.pos in PREP_TARGET_POS) 0
                            else if (it.pos == "verb") 0 else 1
                        },
                        {
                            if (
                                "NOM" in it.features ||
                                    "ACC" in it.features ||
                                    "PRS" in it.features ||
                                    "PST" in it.features
                            )
                                0
                            else 1
                        },
                    )
                )
                .firstOrNull()
        if (bestInfl != null && shouldUseInfl(low, bestLex, bestInfl)) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (bestLex != null) {
            return buildLexEntry(raw, low, bestLex, bestInfl)
        }
        return null
    }

    private fun shouldUseInfl(
        low: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
    ): Boolean {
        if (bestLex == null) return true
        val inflLow = bestInfl.surf.lowercase(Locale.ROOT)
        val lexLow = bestLex.surf.lowercase(Locale.ROOT)
        if (inflLow == low && lexLow != low) return true
        if (inflLow != bestInfl.lemma.lowercase(Locale.ROOT) && bestLex.pos !in CLOSED_POS) {
            return !(bestLex.pos in CORE_OPEN_POS && lexLow == low && bestLex.freqRank < 8000)
        }
        return false
    }

    private fun buildInflEntry(raw: String, low: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = skLex(foldSk(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val asp = base?.let { extractJsonField(it.extraJson, "asp") }.orEmpty()
        val fr = humanSkFeats(row.features, asp)
        val cards = enrichCardsSk(cardsForIds(fr.cardIds), low, row.pos)
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val exC = buildList {
            if (fr.features["case"] != null) add("sk:six_cases")
            if (hasRhythmicShorteningSk(low, row.pos)) add("sk:rhythmic_law")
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
                morphemes =
                    listOf(
                        MorphemePiece(
                            raw,
                            if (fr.label.isNotEmpty()) "$short (${fr.label})" else short,
                            row.pos,
                        )
                    ),
                features = fr.features,
                paradigm = if (row.pos == "verb") skParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = base?.usageNotes.orEmpty(),
                        extraNote = base?.preferredNote.orEmpty(),
                        conceptPos = if (row.pos == "aux") "verb" else row.pos,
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
        val asp = extractJsonField(row.extraJson, "asp")
        var fDict = LinkedHashMap<String, String>()
        val fCards = mutableListOf<String>()
        var fLbl = row.subpos
        if (gen.isNotEmpty()) fDict["gen"] = gen
        if (asp.isNotEmpty()) {
            fDict["asp"] = asp
            fCards += if (asp == "pfv") "sk:asp:PFV" else "sk:asp:IPFV"
        }
        if (
            bestInfl != null &&
                bestInfl.surf.lowercase(Locale.ROOT) == low &&
                bestInfl.pos == row.pos
        ) {
            val fr = humanSkFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            fCards += fr.cardIds
            fLbl = fr.label
        }
        val cards = enrichCardsSk(cardsForIds(fCards), low, row.pos)
        val exC =
            if (hasRhythmicShorteningSk(low, row.pos)) listOf("sk:rhythmic_law") else emptyList()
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
                paradigm = if (row.pos == "verb") skParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                        conceptPos = if (row.pos == "aux") "verb" else row.pos,
                        extraConcepts = exC,
                    ),
            )
        )
    }

    private fun productiveFallbackSk(
        raw: String,
        low: String,
        norm: String,
        depth: Int,
    ): UniversalEntry? {
        if (low.length < 4) return null
        tryAdjNounFallback(raw, low)?.let {
            return it
        }
        tryVerbFallback(raw, low, norm)?.let {
            return it
        }
        return tryMiscFallback(raw, low, norm, depth)
    }

    private fun tryAdjNounFallback(raw: String, low: String): UniversalEntry? {
        for (rule in ADJ_FALLBACK_SK) {
            if (!low.endsWith(rule.suffix) || low.length <= rule.suffix.length + 2) continue
            val st = foldSk(low.dropLast(rule.suffix.length))
            for (end in listOf("y", "i")) {
                val b = skLex(st + end).firstOrNull { it.pos == "adj" } ?: continue
                val caseId = rule.features["case"]?.uppercase(Locale.ROOT)?.let { "sk:case:$it" }
                val cids = if (caseId != null) listOf(caseId) else emptyList()
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "adj",
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards = enrichCardsSk(cardsForIds(cids), low, "adj"),
                        subpos = rule.label,
                        features = rule.features,
                        meta = V2NotesConcepts(extraConcepts = listOf("sk:six_cases")),
                    )
                )
            }
        }
        for (rule in NOUN_FALLBACK_SK) {
            if (!low.endsWith(rule.suffix) || low.length <= rule.suffix.length + 2) continue
            val st = foldSk(low.dropLast(rule.suffix.length))
            for (cand in listOf(st, "${st}a", "${st}o", "${st}e")) {
                val b =
                    skLex(cand).firstOrNull { it.pos == "noun" || it.pos == "propn" } ?: continue
                val caseId = rule.features["case"]?.uppercase(Locale.ROOT)?.let { "sk:case:$it" }
                val cids = if (caseId != null) listOf(caseId) else emptyList()
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards = enrichCardsSk(cardsForIds(cids), low, b.pos),
                        subpos = rule.label,
                        features = rule.features,
                        meta = V2NotesConcepts(extraConcepts = listOf("sk:six_cases")),
                    )
                )
            }
        }
        return null
    }

    private fun tryVerbFallback(raw: String, low: String, norm: String): UniversalEntry? {
        for (rule in PAST_FALLBACK_SK) {
            if (!low.endsWith(rule.suffix) || low.length <= rule.suffix.length + 2) continue
            val st = foldSk(low.dropLast(rule.suffix.length))
            val b = skLex("${st}t").firstOrNull { it.pos == "verb" } ?: continue
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = listOf(b.senses.substringBefore(" | ")),
                    cards = enrichCardsSk(cardsForIds("sk:tense:PST"), low, "verb"),
                    subpos = rule.label,
                    features = rule.features,
                )
            )
        }
        for (rule in VERB_FALLBACK_SK) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length + 2) continue
            val st = norm.dropLast(rule.suffix.length)
            for (ie in rule.infEnds) {
                val b = skLex(st + ie).firstOrNull { it.pos == "verb" } ?: continue
                val cidV = if (rule.features["mood"] == "imp") "sk:mood:IMP" else "sk:tense:PRS"
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards = enrichCardsSk(cardsForIds(cidV), low, "verb"),
                        subpos = rule.label,
                        features = rule.features,
                    )
                )
            }
        }
        for (pref in ASPECT_PREFIXES) {
            if (!norm.startsWith(pref) || norm.length < pref.length + 4) continue
            val subRaw = raw.substring(pref.length)
            val subInfl = skInfl(norm.substring(pref.length)).firstOrNull { it.pos == "verb" }
            if (subInfl != null) {
                val fr = humanSkFeats(subInfl.features, "pfv")
                val prefLem = pref + subInfl.lemma
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = prefLem,
                        pos = "verb",
                        shortGloss = prefLem.take(18),
                        senses = listOf("prefixed perfective verb ($pref- + ${subInfl.lemma})"),
                        cards = enrichCardsSk(cardsForIds(fr.cardIds), low, "verb"),
                        subpos = fr.label,
                        morphemes =
                            listOf(
                                MorphemePiece(raw.take(pref.length), "pfv. prefix", "prefix"),
                                MorphemePiece(subRaw, subInfl.lemma, "verb"),
                            ),
                        features = fr.features,
                        meta = V2NotesConcepts(extraConcepts = listOf("sk:aspect_pairs")),
                    )
                )
            }
        }
        return null
    }

    private fun tryMiscFallback(
        raw: String,
        low: String,
        norm: String,
        depth: Int,
    ): UniversalEntry? {
        if (norm.length >= 5 && ADV_ENDINGS.any { norm.endsWith(it) }) {
            val b = skLex(norm.dropLast(1) + "y").firstOrNull { it.pos == "adj" }
            if (b != null) {
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = low,
                        pos = "adv",
                        shortGloss = "${b.shortGloss} (-ly)".take(18),
                        senses = listOf("adverb from ${b.lemma} (${b.shortGloss})"),
                        cards = enrichCardsSk(cardsForIds("sk:pos:adv"), low, "adv"),
                        subpos = "adv",
                    )
                )
            }
        }
        if (norm.length >= 6 && VN_ENDINGS.any { norm.endsWith(it) }) {
            val st = VN_STRIP_RE.replace(norm, "")
            val b = skLex("${st}t").firstOrNull { it.pos == "verb" }
            if (b != null) {
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = "${st}nie",
                        pos = "noun",
                        shortGloss = "${b.shortGloss} (noun)".take(18),
                        senses = listOf("verbal noun from ${b.lemma} (${b.shortGloss})"),
                        cards = enrichCardsSk(cardsForIds("sk:pos:noun"), low, "noun"),
                        subpos = "verbal noun",
                        features = mapOf("gen" to "n"),
                    )
                )
            }
        }
        if (depth < 1 && '-' in raw && !raw.startsWith("-")) {
            val parts = raw.split('-').filter(String::isNotEmpty)
            if (parts.size >= 2) {
                val hp = analyzeWord(parts.last(), "", "", depth = depth + 1)
                if (hp != null) {
                    return buildEntry(
                        V2EntrySpec(
                            surface = raw,
                            lemma = if (raw[0].isUpperCase()) raw else low,
                            pos = hp.pos,
                            shortGloss = hp.shortGloss,
                            senses = listOf("compound (${parts.joinToString(" + ")})"),
                            cards = hp.cards,
                            subpos = "compound",
                        )
                    )
                }
            }
        }
        return null
    }

    companion object {
        private val SI_NEXT_ENDINGS = listOf("ť", "m", "š", "me", "te", "ú", "ia")
        private val SI_PREV_REFL =
            setOf(
                "chcem",
                "chcel",
                "chcela",
                "sadni",
                "kúpim",
                "kúpil",
                "pamätám",
                "myslím",
                "som",
                "by",
            )
        private val VY_CONCEPT_WORDS = setOf("vy", "ste", "vám", "vás", "váš")
        private val VY_CAPS = setOf("Vy", "Vám", "Vás", "Váš")
        private val VY_LOWER = setOf("ste", "máte", "môžete", "prepáčte", "počkajte")
        private val NE_EXCEPTIONS_SK =
            setOf(
                "nebo",
                "nedeľa",
                "nemocnica",
                "neskoro",
                "neskôr",
                "než",
                "nejaký",
                "nejaká",
                "nejaké",
                "nech",
                "nerv",
                "nebezpečný",
                "nešťastie",
            )
        private val PREP_TARGET_POS = setOf("noun", "adj", "pron")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val CORE_OPEN_POS = setOf("noun", "adj", "verb")
        private val ASPECT_PREFIXES =
            listOf("roz", "pre", "pri", "vy", "za", "na", "po", "do", "od", "ob")
        private val ADV_ENDINGS = listOf("sky", "cky", "ne", "no", "lo", "ko", "vo")
        private val VN_ENDINGS =
            listOf("nie", "nia", "niu", "nim", "ni", "tie", "tia", "tiu", "tim")
        private val VN_STRIP_RE = Regex("""(?:nie|nia|niu|nim|ni|tie|tia|tiu|tim)$""")
    }
}
