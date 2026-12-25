package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.KaGrammarRules.CLOSED_EXACT_KA
import co.fallsoft.vipi.immersion.KaGrammarRules.KA_ATTRIBUTION
import co.fallsoft.vipi.immersion.KaGrammarRules.KA_CASE_SUFFIXES
import co.fallsoft.vipi.immersion.KaGrammarRules.KA_CHAR_RE
import co.fallsoft.vipi.immersion.KaGrammarRules.KA_POSTPOSITIONS
import co.fallsoft.vipi.immersion.KaGrammarRules.KA_PREVERBS
import co.fallsoft.vipi.immersion.KaGrammarRules.KA_VOWELS
import co.fallsoft.vipi.immersion.KaGrammarRules.KA_WORD_RE
import co.fallsoft.vipi.immersion.KaGrammarRules.NUM_RE_KA
import co.fallsoft.vipi.immersion.KaGrammarRules.PUNCT_RE_KA
import co.fallsoft.vipi.immersion.KaGrammarRules.TOKEN_RE_KA
import co.fallsoft.vipi.immersion.KaGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.KaGrammarRules.foldKa
import co.fallsoft.vipi.immersion.KaGrammarRules.romanizeKa
import java.io.File
import java.util.Locale

private data class KaPronBase(val lemma: String, val pos: String, val shortGloss: String)

/**
 * Offline Georgian (`ka`) Mkhedruli + romanization, 7-case, split-ergative & polypersonal analyzer
 * backed by `vipi-grammar-db-2`.
 */
internal class KaGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = KA_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("ka", dbFile))

    private fun kaLex(norm: String): List<GrammarLexRow> = queryLexWave6(norm, closedFreqCap = 0)

    private fun kaInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces = tokenizeGeorgian(text)
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for (piece in rawPieces) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildKaNumberToken(piece)
                else -> tokens += resolveKaWordToken(piece, regFlags)
            }
        }
        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldKa(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined = tokJoined)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun tokenizeGeorgian(text: String): List<V2RawPiece> =
        scanStandardChunks(text, TOKEN_RE_KA) { v, st, en ->
            val kind =
                when {
                    PUNCT_RE_KA.matches(v) -> "punct"
                    NUM_RE_KA.matches(v) -> "num_tok"
                    KA_CHAR_RE.containsMatchIn(v) -> "word"
                    else -> "other"
                }
            listOf(V2RawPiece(kind, v, st, en))
        }

    private fun buildKaNumberToken(piece: V2RawPiece): UniversalToken {
        val entry =
            buildKaEntry(
                surface = piece.raw,
                lemma = piece.raw,
                pos = "num",
                shortGloss = piece.raw,
                senses = listOf("number ${piece.raw}"),
                cards = cardsForIds("ka:num:plural_eb"),
                reading = piece.raw,
                subpos = "digits",
            )
        return UniversalToken(
            kind = "word",
            raw = piece.raw,
            startUtf16 = piece.startUtf16,
            endUtf16 = piece.endUtf16,
            resolved = true,
            primary = entry,
        )
    }

    private fun resolveKaWordToken(
        piece: V2RawPiece,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldKa(piece.raw)
        val rm = support.regMarkers[norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val prim = analyzeWord(piece.raw) ?: rm?.let { buildRegFallback(piece.raw, it) }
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

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        return buildKaEntry(
            surface = raw,
            lemma = rm.stdEquiv.substringBefore(" / "),
            pos = "intj",
            shortGloss = rm.stdEquiv.take(18),
            senses = listOf(rm.note),
            cards = cardsForIds("ka:script:mkhedruli"),
            reading = romanizeKa(raw),
            subpos = vLow,
            features = mapOf("register" to vLow),
            meta = V2NotesConcepts(extraNote = rm.note),
        )
    }

    private fun buildKaEntry(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cards: List<UniversalCard>,
        reading: String = "",
        subpos: String = "",
        morphemes: List<MorphemePiece>? = null,
        features: Map<String, String> = emptyMap(),
        meta: V2NotesConcepts = V2NotesConcepts(),
    ): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = senses,
                cards = cards,
                reading = reading.ifEmpty { romanizeKa(surface) },
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                meta =
                    meta.copy(
                        conceptPos = meta.conceptPos ?: if (pos == "aux") "verb" else pos,
                        extraConcepts = meta.extraConcepts + "ka:mkhedruli_script",
                    ),
            )
        )

    private fun enrichCardsKa(initial: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (initial.isNotEmpty()) return initial
        return cardsForIds(FALLBACK_CARDS[pos] ?: "ka:pos:noun")
    }

    private fun restoreKaStem(st: String): List<String> {
        val cands = mutableListOf("${st}ი", st, "${st}ა", "${st}ე")
        if (st.length >= 3 && st.last() in SYNC_CONSONANTS && st[st.length - 2] !in KA_VOWELS) {
            val stemPre = st.dropLast(1)
            val lastCh = st.last()
            for (v in SYNC_VOWELS) {
                cands += "$stemPre$v${lastCh}ი"
                cands += "$stemPre$v${lastCh}ა"
            }
        }
        return cands
    }

    private fun lookupKaNominal(st: String): GrammarLexRow? {
        for (cand in restoreKaStem(st)) {
            val hit = kaLex(cand).firstOrNull { it.pos in NOMINAL_POS }
            if (hit != null) return hit
        }
        return null
    }

    private fun analyzeWord(raw: String): UniversalEntry? {
        val norm = foldKa(raw)
        CLOSED_EXACT_KA[norm]?.let {
            return buildClosedEntry(raw, it)
        }
        val lex = kaLex(norm)
        val hasClearPostp = CLEAR_POSTPS.any { ps ->
            norm.endsWith(ps) &&
                norm.length > ps.length + 2 &&
                lookupKaNominal(norm.dropLast(ps.length)) != null
        }
        if (lex.isNotEmpty() && lex[0].lemma == norm && !hasClearPostp) {
            val b = lex[0]
            return buildKaEntry(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses, 3),
                cards = enrichCardsKa(emptyList(), b.pos),
                reading = romanizeKa(raw),
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        analyzeEncliticCopulaKa(raw, norm)?.let {
            return it
        }
        analyzePostpositionKa(raw, norm)?.let {
            return it
        }
        analyzeInflectionKa(raw, norm)?.let {
            return it
        }
        return analyzeCaseVerbOrFallbackKa(raw, norm, lex)
    }

    private fun buildClosedEntry(raw: String, spec: KaClosedSpec): UniversalEntry {
        val cards = enrichCardsKa(cardsForIds(spec.cardIds), spec.pos)
        val unote = kaLex(spec.lemma).firstOrNull()?.usageNotes.orEmpty()
        val isErg =
            spec.features["case"] == "erg" ||
                spec.features["series"] == "II" ||
                spec.features["series"] == "III"
        return buildKaEntry(
            surface = raw,
            lemma = spec.lemma,
            pos = spec.pos,
            shortGloss = spec.gloss,
            senses = listOf(spec.gloss),
            cards = cards,
            reading = romanizeKa(raw),
            subpos = spec.features["case"] ?: spec.features["tense"].orEmpty(),
            features = spec.features,
            meta =
                V2NotesConcepts(
                    usageNotes = unote,
                    extraNote = unote,
                    extraConcepts =
                        if (isErg) listOf("ka:split_ergativity_screeves") else emptyList(),
                ),
        )
    }

    private fun analyzeEncliticCopulaKa(raw: String, norm: String): UniversalEntry? {
        if (!norm.endsWith("ა") || norm.length < 4) return null
        val stemA = if (norm.endsWith("აა")) norm.dropLast(2) else norm.dropLast(1)
        val canSub =
            stemA in CLOSED_EXACT_KA ||
                kaLex(stemA).isNotEmpty() ||
                (stemA.endsWith("ად") && lookupKaNominal(stemA.dropLast(2)) != null)
        if (!canSub) return null
        val subHit = analyzeWord(stemA) ?: return null
        if (subHit.pos !in COPULA_SUB_POS) return null
        val cards = cardsForIds("ka:cop:aris_a").toMutableList()
        subHit.cards.firstOrNull()?.let { c ->
            if (cards.none { it.cardId == c.cardId }) cards += c
        }
        val mergedFeats = LinkedHashMap(subHit.features)
        mergedFeats["copula"] = "enclitic_a"
        return buildKaEntry(
            surface = raw,
            lemma = subHit.lemma,
            pos = subHit.pos,
            shortGloss = "is ${subHit.shortGloss}".take(18),
            senses = listOf("${subHit.shortGloss} + enclitic 3sg copula -ა (= არის ‘is’)"),
            cards = cards,
            reading = romanizeKa(raw),
            subpos = "pred. + -ა (is)",
            morphemes =
                listOf(
                    MorphemePiece(stemA, subHit.shortGloss, subHit.pos),
                    MorphemePiece("-ა", "is (არის)", "copula"),
                ),
            features = mergedFeats,
            meta =
                V2NotesConcepts(
                    extraNote =
                        "Georgian contracts 3sg copula არის (‘is’) onto “$stemA” as enclitic -ა.",
                    extraConcepts = listOf("ka:tbilisi_politeness_chat"),
                ),
        )
    }

    private fun analyzePostpositionKa(raw: String, norm: String): UniversalEntry? {
        for (pr in KA_POSTPOSITIONS) {
            if (!norm.endsWith(pr.suffix) || norm.length <= pr.suffix.length + 1) continue
            val st = norm.dropLast(pr.suffix.length)
            PRON_BASES[st]?.let { pb ->
                val shortP = "${pr.gloss.substringBefore(' ')} ${pb.shortGloss}".take(18)
                return buildKaEntry(
                    surface = raw,
                    lemma = pb.lemma,
                    pos = pb.pos,
                    shortGloss = shortP,
                    senses = listOf("${pb.lemma} + postposition -${pr.suffix} (${pr.gloss})"),
                    cards = cardsForIds(pr.cardId, "ka:pron:core"),
                    reading = romanizeKa(raw),
                    subpos = "+ -${pr.basePostp}",
                    morphemes =
                        listOf(
                            MorphemePiece(st, pb.shortGloss, "pron"),
                            MorphemePiece("-${pr.suffix}", pr.gloss, "postp"),
                        ),
                    features = mapOf("postp" to pr.basePostp, "case" to pr.govCase),
                    meta = V2NotesConcepts(extraConcepts = listOf("ka:seven_cases_postpositions")),
                )
            }
            val (stClean, isPl) = stripKaPluralPostpStem(st)
            val b = lookupKaNominal(stClean) ?: continue
            val cids = if (isPl) listOf(pr.cardId, "ka:num:plural_eb") else listOf(pr.cardId)
            val morphs = mutableListOf(MorphemePiece(stClean, b.shortGloss, b.pos))
            if (isPl) morphs += MorphemePiece("-ებ-", "plural", "suffix")
            morphs += MorphemePiece("-${pr.suffix}", pr.gloss, "postp")
            val feats = LinkedHashMap<String, String>()
            feats["postp"] = pr.basePostp
            feats["case"] = pr.govCase
            if (isPl) feats["num"] = "pl"
            return buildKaEntry(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = "${pr.gloss.substringBefore(' ')} ${b.shortGloss}".take(18),
                senses =
                    listOf(
                        "${b.lemma} (${b.shortGloss}) + fused postposition -${pr.suffix} (${pr.gloss})"
                    ),
                cards = cardsForIds(cids),
                reading = romanizeKa(raw),
                subpos = "${if (isPl) "pl. " else ""}-${pr.basePostp}",
                morphemes = morphs,
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraConcepts = listOf("ka:seven_cases_postpositions"),
                    ),
            )
        }
        return null
    }

    private fun stripKaPluralPostpStem(st: String): Pair<String, Boolean> =
        when {
            st.endsWith("ების") -> st.dropLast(4) to true
            st.endsWith("ებს") -> st.dropLast(3) to true
            st.endsWith("ებ") -> st.dropLast(2) to true
            else -> st to false
        }

    private fun analyzeInflectionKa(raw: String, norm: String): UniversalEntry? {
        val infl = kaInfl(norm)
        if (infl.isEmpty()) return null
        val best =
            infl
                .sortedWith(
                    compareBy<GrammarInflRow> { if ("ERG" in it.features) 0 else 1 }
                        .thenBy { if (it.pos == "verb") 0 else 1 }
                )
                .first()
        val lemRows = kaLex(best.lemma)
        val b = lemRows.firstOrNull { it.pos == best.pos } ?: lemRows.firstOrNull()
        val ps = best.features.split(';').toSet()
        val fdict = LinkedHashMap<String, String>()
        val cids = mutableListOf<String>()
        extractInflFeaturesKa(norm, best.lemma, best.pos, ps, fdict, cids)
        val cards = enrichCardsKa(cardsForIds(cids), best.pos)
        val short = b?.shortGloss ?: romanizeKa(best.lemma)
        val senses = b?.let { splitSenses(it.senses, 3) } ?: listOf(best.lemma)
        val unote = b?.usageNotes.orEmpty()
        val isErg = fdict["case"] == "erg" || fdict["series"] == "II" || fdict["series"] == "III"
        return buildKaEntry(
            surface = raw,
            lemma = best.lemma,
            pos = best.pos,
            shortGloss = short,
            senses = senses,
            cards = cards,
            reading = romanizeKa(raw),
            subpos = fdict.values.joinToString(" "),
            features = fdict,
            meta =
                V2NotesConcepts(
                    usageNotes = unote,
                    extraNote = unote,
                    extraConcepts =
                        if (isErg) listOf("ka:split_ergativity_screeves") else emptyList(),
                ),
        )
    }

    private fun extractInflFeaturesKa(
        norm: String,
        lemma: String,
        pos: String,
        ps: Set<String>,
        fdict: MutableMap<String, String>,
        cids: MutableList<String>,
    ) {
        for ((ctag, ccode, cid) in INFL_CASES) {
            if (ctag in ps) {
                fdict["case"] = ccode
                cids += cid
                break
            }
        }
        if ("PL" in ps && (pos == "noun" || pos == "adj" || pos == "propn")) {
            fdict["num"] = "pl"
            cids += "ka:num:plural_eb"
        }
        if (pos == "verb" || pos == "aux") {
            val isSeries2 =
                "AOR" in ps || "OPT" in ps || ("PST" in ps && "IPFV" !in ps && "PRF" !in ps)
            when {
                isSeries2 -> {
                    fdict["series"] = "II"
                    cids += "ka:verb:series2_aor"
                }
                "PRF" in ps || "EVID" in ps -> {
                    fdict["series"] = "III"
                    cids += "ka:verb:series3_evid"
                }
                else -> {
                    fdict["series"] = "I"
                    cids += "ka:verb:series1"
                }
            }
            for (pv in KA_PREVERBS) {
                if (norm.startsWith(pv) && norm.length >= pv.length + 3 && !lemma.startsWith(pv)) {
                    fdict["preverb"] = pv
                    cids.add(0, "ka:verb:preverb")
                    break
                }
            }
        }
    }

    private fun analyzeCaseVerbOrFallbackKa(
        raw: String,
        norm: String,
        lex: List<GrammarLexRow>,
    ): UniversalEntry? {
        peelCaseSuffixKa(raw, norm)?.let {
            return it
        }
        val bAdj = kaLex("${norm}ი").firstOrNull { it.pos == "adj" || it.pos == "num" }
        if (bAdj != null) {
            return buildKaEntry(
                surface = raw,
                lemma = bAdj.lemma,
                pos = bAdj.pos,
                shortGloss = bAdj.shortGloss,
                senses = listOf("attributive oblique form of ${bAdj.lemma} (${bAdj.shortGloss})"),
                cards = cardsForIds("ka:pos:adj"),
                reading = romanizeKa(raw),
                subpos = "obl. attr.",
            )
        }
        peelFirstPersonVerbKa(raw, norm)?.let {
            return it
        }
        lex.firstOrNull()?.let { b ->
            return buildKaEntry(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses, 3),
                cards = enrichCardsKa(emptyList(), b.pos),
                reading = romanizeKa(raw),
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes),
            )
        }
        return buildFallbackMkhedruliKa(raw, norm)
    }

    private fun peelCaseSuffixKa(raw: String, norm: String): UniversalEntry? {
        for (cr in KA_CASE_SUFFIXES) {
            if (!norm.endsWith(cr.suffix) || norm.length <= cr.suffix.length + 1) continue
            val st = norm.dropLast(cr.suffix.length)
            val b = lookupKaNominal(st) ?: continue
            val outPos = if (cr.caseCode == "adv" && b.pos == "adj") "adv" else b.pos
            val cids =
                if (cr.isPlural && cr.cardId != "ka:num:plural_eb") {
                    listOf(cr.cardId, "ka:num:plural_eb")
                } else {
                    listOf(cr.cardId)
                }
            val morphs = mutableListOf(MorphemePiece(st, b.shortGloss, b.pos))
            if (cr.isPlural) {
                morphs += MorphemePiece("-ებ-", "plural", "suffix")
                val remS = cr.suffix.drop(2)
                if (remS.isNotEmpty()) morphs += MorphemePiece("-$remS", cr.gloss, "case")
            } else {
                morphs += MorphemePiece("-${cr.suffix}", cr.gloss, "case")
            }
            val feats = LinkedHashMap<String, String>()
            feats["case"] = cr.caseCode
            if (cr.isPlural) feats["num"] = "pl"
            val exc =
                if (cr.caseCode == "erg") {
                    listOf("ka:seven_cases_postpositions", "ka:split_ergativity_screeves")
                } else {
                    listOf("ka:seven_cases_postpositions")
                }
            return buildKaEntry(
                surface = raw,
                lemma = b.lemma,
                pos = outPos,
                shortGloss = b.shortGloss,
                senses = listOf("${cr.gloss} of ${b.lemma} (${b.shortGloss})"),
                cards = cardsForIds(cids),
                reading = romanizeKa(raw),
                subpos = cr.gloss,
                morphemes = morphs,
                features = feats,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraConcepts = exc),
            )
        }
        return null
    }

    private fun peelFirstPersonVerbKa(raw: String, norm: String): UniversalEntry? {
        val prefixes = listOf("") + KA_PREVERBS
        for (pv in prefixes) {
            val pref = "${pv}ვ"
            if (!norm.startsWith(pref) || norm.length < pv.length + 3) continue
            val vroot = norm.drop(pv.length + 1)
            for (vend in VERB_ENDS_1SG) {
                val b =
                    kaLex("$pv$vroot$vend").firstOrNull { it.pos == "verb" }
                        ?: kaLex("$vroot$vend").firstOrNull { it.pos == "verb" }
                        ?: continue
                val cids =
                    if (pv.isNotEmpty()) listOf("ka:verb:preverb", "ka:verb:series1")
                    else listOf("ka:verb:series1")
                val morphs = mutableListOf<MorphemePiece>()
                if (pv.isNotEmpty()) morphs += MorphemePiece("$pv-", "preverb", "prefix")
                morphs += MorphemePiece("ვ-", "1sg subj.", "prefix")
                morphs += MorphemePiece(vroot, b.shortGloss, "verb")
                val feats = LinkedHashMap<String, String>()
                feats["per"] = "1"
                if (pv.isNotEmpty()) feats["preverb"] = pv
                return buildKaEntry(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = listOf("1sg of ${b.lemma} (${b.shortGloss})"),
                    cards = cardsForIds(cids),
                    reading = romanizeKa(raw),
                    subpos = "1sg",
                    morphemes = morphs,
                    features = feats,
                    meta =
                        V2NotesConcepts(extraConcepts = listOf("ka:polypersonal_preverbs_version")),
                )
            }
        }
        return null
    }

    private fun buildFallbackMkhedruliKa(raw: String, norm: String): UniversalEntry? {
        if (!KA_WORD_RE.matches(norm) || norm.length < 2) return null
        if (norm.endsWith("მა")) {
            val base = norm.dropLast(2)
            return buildKaEntry(
                surface = raw,
                lemma = "${base}ი",
                pos = "noun",
                shortGloss = romanizeKa(base).take(18),
                senses = listOf("ergative (-მა) of ${base}ი"),
                cards = cardsForIds("ka:case:ERG"),
                reading = romanizeKa(raw),
                subpos = "erg.",
                features = mapOf("case" to "erg"),
                meta = V2NotesConcepts(extraConcepts = listOf("ka:split_ergativity_screeves")),
            )
        }
        val rom = romanizeKa(norm)
        return buildKaEntry(
            surface = raw,
            lemma = norm,
            pos = "noun",
            shortGloss = rom.take(18),
            senses = listOf("Georgian term ($rom)"),
            cards = cardsForIds("ka:pos:noun"),
            reading = romanizeKa(raw),
        )
    }

    companion object {
        private val FALLBACK_CARDS =
            mapOf(
                "noun" to "ka:pos:noun",
                "propn" to "ka:pos:noun",
                "adj" to "ka:pos:adj",
                "adv" to "ka:case:ADV",
                "verb" to "ka:verb:series1",
                "aux" to "ka:cop:aris_a",
                "pron" to "ka:pron:core",
                "det" to "ka:pron:core",
                "conj" to "ka:conj:core",
                "conj_sub" to "ka:conj:core",
                "part" to "ka:part:clitics",
                "prep" to "ka:postp:fused",
                "num" to "ka:num:plural_eb",
                "intj" to "ka:script:mkhedruli",
            )
        private val SYNC_CONSONANTS = setOf('რ', 'ლ', 'მ', 'ნ')
        private val SYNC_VOWELS = listOf("ა", "ე", "ო")
        private val NOMINAL_POS = setOf("noun", "adj", "propn", "pron", "num")
        private val COPULA_SUB_POS = setOf("adj", "noun", "adv", "pron", "propn")
        private val CLEAR_POSTPS = listOf("ში", "ზე", "თან", "იდან", "დან", "ისთვის", "თვის")
        private val PRON_BASES =
            mapOf(
                "ჩემ" to KaPronBase("მე", "pron", "me"),
                "შენ" to KaPronBase("შენ", "pron", "you"),
                "თქვენ" to KaPronBase("თქვენ", "pron", "you (pl./pol.)"),
                "ჩვენ" to KaPronBase("ჩვენ", "pron", "us"),
                "მის" to KaPronBase("ის", "pron", "him/her/it"),
            )
        private val INFL_CASES =
            listOf(
                Triple("ERG", "erg", "ka:case:ERG"),
                Triple("DAT", "dat", "ka:case:DAT"),
                Triple("GEN", "gen", "ka:case:GEN"),
                Triple("INS", "ins", "ka:case:INS"),
                Triple("ADV", "adv", "ka:case:ADV"),
                Triple("VOC", "voc", "ka:case:VOC"),
                Triple("NOM", "nom", "ka:case:NOM"),
            )
        private val VERB_ENDS_1SG = listOf("ს", "ავს", "ებს", "ობს")
    }
}
