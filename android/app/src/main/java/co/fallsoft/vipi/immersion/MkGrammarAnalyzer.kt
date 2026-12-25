package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.MkGrammarRules.CLOSED_EXACT_MK
import co.fallsoft.vipi.immersion.MkGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.MkGrammarRules.MK_DEF_SUFFIXES
import co.fallsoft.vipi.immersion.MkGrammarRules.MK_IMA_FORMS
import co.fallsoft.vipi.immersion.MkGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.MkGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.MkGrammarRules.TOKEN_RE_MK
import co.fallsoft.vipi.immersion.MkGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.MkGrammarRules.detectMkDeixisSuffix
import co.fallsoft.vipi.immersion.MkGrammarRules.foldMk
import co.fallsoft.vipi.immersion.MkGrammarRules.humanMkFeats
import co.fallsoft.vipi.immersion.MkGrammarRules.romanizeMk
import java.io.File
import java.util.Locale

/** Offline Macedonian (`mk`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class MkGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("mk", dbFile))

    private fun mkLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun mkInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 25)

    private fun mkParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 45)) {
                val ps = feats.split(';').toSet()
                when {
                    "1s_pres" !in out && ps.containsAll(listOf("PRS", "1", "SG")) ->
                        out["1s_pres"] = surf
                    "2s_pres" !in out && ps.containsAll(listOf("PRS", "2", "SG")) ->
                        out["2s_pres"] = surf
                    "1p_pres" !in out && ps.containsAll(listOf("PRS", "1", "PL")) ->
                        out["1p_pres"] = surf
                    "aor_1s" !in out && ("AOR" in ps || "PST" in ps) && "1" in ps && "SG" in ps ->
                        out["aor_1s"] = surf
                    "l_ptcp" !in out &&
                        ("L_PTCP" in ps || "V.PTCP" in ps) &&
                        "MASC" in ps &&
                        "SG" in ps -> out["l_ptcp"] = surf
                }
            }
            out
        }

    private fun buildMkEntry(spec: V2EntrySpec): UniversalEntry =
        buildEntry(
            spec.copy(
                reading = spec.reading.ifEmpty { romanizeMk(spec.surface) },
                meta =
                    spec.meta.copy(
                        conceptPos =
                            spec.meta.conceptPos ?: if (spec.pos == "aux") "verb" else spec.pos
                    ),
            )
        )

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_MK) { v, st, en ->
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
                        buildNumberToken(piece, piece.raw, "mk:pos:noun", includeReading = true)
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevN = if (wo > 0) foldMk(rawPieces[wIdxs[wo - 1]].raw) else ""
                    val nextN =
                        if (wo + 1 < wIdxs.size) foldMk(rawPieces[wIdxs[wo + 1]].raw) else ""
                    tokens += processWordToken(piece, prevN, nextN, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawJoined = foldMk(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldMk(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions =
            detectConstructions(tokens, wordIdxs, support.cards["mk:mood:evidential"])
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun processWordToken(
        piece: V2RawPiece,
        prevN: String,
        nextN: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val rm = support.regMarkers[foldMk(piece.raw)]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(piece.raw, prevN, nextN)
        if (prim == null && rm != null) {
            val varLow = rm.variety.lowercase(Locale.ROOT)
            prim =
                buildMkEntry(
                    V2EntrySpec(
                        surface = piece.raw,
                        lemma = rm.stdEquiv,
                        pos = "intj",
                        shortGloss = rm.stdEquiv.take(18),
                        senses = listOf(rm.note),
                        cards = cardsForIds("mk:pos:adv"),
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

    private fun enrichCardsMk(
        base: List<UniversalCard>,
        norm: String,
        pos: String,
        defKind: String = "",
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        when (defKind) {
            "def_proximal" -> push("mk:def:proximal", front = true)
            "def_distal" -> push("mk:def:distal", front = true)
            "def_neutral" -> push("mk:def:neutral", front = true)
        }
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> if (norm == "на") "mk:prep:na" else "mk:prep:core"
                "conj",
                "conj_sub" -> "mk:conj:core"
                "pron",
                "det" -> "mk:pron:core"
                "adj" -> "mk:pos:adj"
                "adv",
                "part",
                "intj" -> "mk:pos:adv"
                "verb",
                "aux" -> "mk:tense:PRS"
                else -> "mk:pos:noun"
            }
        push(fb)
        return out
    }

    private fun splitDefMorphemes(
        raw: String,
        norm: String,
        short: String,
        pos: String,
        defKind: String,
    ): List<MorphemePiece>? {
        val wantDeix = defKind.removePrefix("def_")
        for (rule in MK_DEF_SUFFIXES) {
            if (
                rule.deixis == wantDeix &&
                    norm.endsWith(rule.suffix) &&
                    norm.length > rule.suffix.length + 1
            ) {
                return listOf(
                    MorphemePiece(raw.dropLast(rule.suffix.length), short, pos),
                    MorphemePiece(raw.takeLast(rule.suffix.length), rule.kindLabel, "det"),
                )
            }
        }
        return null
    }

    private fun trySplit3WayArticle(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 4) return null
        for (rule in MK_DEF_SUFFIXES) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length + 1) continue
            val baseS = norm.dropLast(rule.suffix.length)
            val cands = buildList {
                for (a in rule.stemAdds) add(baseS + a)
                if (baseS.endsWith("и") && baseS.length >= 4) {
                    val s1 = baseS.dropLast(1)
                    add(s1)
                    add("${s1}а")
                    add("${s1}о")
                }
                if (baseS.endsWith("ови") && baseS.length >= 5) add(baseS.dropLast(3))
            }
            for (cand in cands) {
                val b = mkLex(cand).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
                val defKind = "def_${rule.deixis}"
                val sufR = raw.takeLast(rule.suffix.length)
                val deixEn = DEIX_EN[rule.deixis].orEmpty()
                return buildMkEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = "$deixEn ${b.shortGloss}".take(20),
                        senses =
                            listOf(
                                "${rule.deixis} definite (${rule.kindLabel}) of ${b.lemma} (${b.shortGloss})"
                            ),
                        cards = enrichCardsMk(cardsForIds(rule.cardId), norm, b.pos, defKind),
                        subpos = rule.kindLabel,
                        morphemes =
                            listOf(
                                MorphemePiece(
                                    raw.dropLast(rule.suffix.length),
                                    b.shortGloss,
                                    b.pos,
                                ),
                                MorphemePiece(sufR, rule.kindLabel, "det"),
                            ),
                        features = mapOf("def" to defKind),
                        meta =
                            V2NotesConcepts(
                                usageNotes = b.usageNotes,
                                extraNote =
                                    "Macedonian 3-way deictic article -$sufR (${rule.kindLabel}) on ${b.lemma}.",
                                extraConcepts = listOf("mk:three_way_articles", "core:definite"),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun analyzeWord(raw: String, prevNorm: String, nextNorm: String): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT)
        val norm = foldMk(raw)
        analyzeClosedExact(raw, low, norm, prevNorm, nextNorm)?.let {
            return it
        }
        analyzeLexOrInfl(raw, norm, prevNorm)?.let {
            return it
        }
        trySplit3WayArticle(raw, norm)?.let {
            return it
        }
        tryProductiveFallbackMk(raw, norm, prevNorm)?.let {
            return it
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildMkEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards = cardsForIds("mk:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun analyzeClosedExact(
        raw: String,
        low: String,
        norm: String,
        prevNorm: String,
        nextNorm: String,
    ): UniversalEntry? {
        val normG = low.replace('è', 'ѐ')
        if (normG in GRAVE_CLITICS) {
            val sp = CLOSED_EXACT_MK[normG] ?: return null
            val exC = if (normG != "сѐ") listOf("mk:clitic_doubling") else emptyList()
            return buildMkEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} (${sp.lemma})"),
                    cards = cardsForIds(sp.cardIds),
                    subpos = "accented",
                    features = sp.features,
                    meta = V2NotesConcepts(extraConcepts = exC),
                )
            )
        }
        val spec = CLOSED_EXACT_MK[norm] ?: return null
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        when {
            norm == "се" && (prevNorm in SE_REFL_PREVS || nextNorm in SE_REFL_NEXTS) -> {
                rp = "pron"
                rlem = "се"
                rgl = "self / each other (refl.)"
                feats = mapOf("case" to "acc", "refl" to "yes")
                cids = listOf("mk:pron:core")
            }
            norm == "ти" && prevNorm in TI_DAT_PREVS -> {
                rlem = "ти"
                rgl = "to you (dat. clitic)"
                feats = mapOf("case" to "dat", "per" to "2", "num" to "sg")
                cids = listOf("mk:clitic:doubling", "mk:pron:core")
            }
            norm == "си" &&
                prevNorm.isNotEmpty() &&
                prevNorm !in SI_AUX_PREVS &&
                SI_REFL_PREV_ENDINGS.any { prevNorm.endsWith(it) } -> {
                rp = "pron"
                rlem = "си"
                rgl = "refl. dative clitic"
                feats = mapOf("case" to "dat", "refl" to "yes")
                cids = listOf("mk:pron:core")
            }
        }
        val unote = mkLex(foldMk(rlem)).firstOrNull()?.usageNotes.orEmpty()
        val exC =
            when (norm) {
                "на",
                "во",
                "со" -> listOf("mk:analytic_cases_chat")
                "да",
                "ќе" -> listOf("mk:da_ke_clauses")
                else -> emptyList()
            }
        return buildMkEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rlem,
                pos = rp,
                shortGloss = rgl,
                senses = listOf("$rgl ($rlem)"),
                cards = enrichCardsMk(cardsForIds(cids), norm, rp),
                subpos = feats["case"] ?: feats["tense"] ?: "",
                features = feats,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote, extraConcepts = exC),
            )
        )
    }

    private fun analyzeLexOrInfl(raw: String, norm: String, prevNorm: String): UniversalEntry? {
        val lex = mkLex(norm)
        val infl = mkInfl(norm)
        val bestLex = lex.firstOrNull()
        val hasDeixSuf = detectMkDeixisSuffix(norm) != null
        val bestInfl =
            infl
                .sortedWith(
                    compareBy(
                        { if (hasDeixSuf && DEF_FEAT_TAGS.any { t -> t in it.features }) 0 else 1 },
                        { if ("VOC" in it.features && prevNorm in VOC_PREVS_MK) 0 else 1 },
                        { if ("PASS" in it.features && prevNorm in MK_IMA_FORMS) 0 else 1 },
                        { if (it.pos == "verb") 0 else 1 },
                        {
                            if (
                                ("L_PTCP" in it.features || "V.PTCP" in it.features) &&
                                    L_PTCP_ENDINGS.any { e -> norm.endsWith(e) }
                            )
                                0
                            else 1
                        },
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
        if (foldMk(bestInfl.surf) != foldMk(bestInfl.lemma) && bestLex.pos !in CLOSED_POS) {
            return !(bestLex.pos == "noun" &&
                foldMk(bestLex.surf) == norm &&
                bestLex.freqRank < 1000 &&
                DEF_FEAT_TAGS.none { it in bestInfl.features })
        }
        return false
    }

    private fun buildInflEntry(raw: String, norm: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = mkLex(foldMk(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val asp = base?.let { extractJsonField(it.extraJson, "asp") }.orEmpty()
        val fr = humanMkFeats(row.features, asp)
        val fDict = LinkedHashMap(fr.features)
        var fCards = fr.cardIds
        if (fDict["def"].orEmpty().startsWith("def")) {
            val ds = detectMkDeixisSuffix(norm)
            if (ds != null) {
                fDict["def"] = "def_${ds.deixis}"
                fCards = listOf(ds.cardId) + fCards.filterNot { it.startsWith("mk:def:") }
            }
        }
        val defKind = fDict["def"].orEmpty()
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val morphs =
            if (defKind.startsWith("def_") && (row.pos == "noun" || row.pos == "adj")) {
                splitDefMorphemes(raw, norm, short, row.pos, defKind)
            } else {
                null
            }
        val exC =
            when {
                defKind.startsWith("def_") -> listOf("mk:three_way_articles")
                fDict["form"] == "l_ptcp" -> listOf("mk:evidential_l_mood")
                else -> emptyList()
            }
        return buildMkEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = enrichCardsMk(cardsForIds(fCards), norm, row.pos, defKind),
                reading = romanizeMk(raw),
                subpos = fr.label,
                morphemes = morphs,
                features = fDict,
                paradigm = if (row.pos == "verb") mkParadigm(row.lemma) else emptyMap(),
                meta =
                    V2NotesConcepts(
                        usageNotes = base?.usageNotes.orEmpty(),
                        extraNote = base?.preferredNote.orEmpty(),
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
            fCards += if (asp == "pfv") "mk:asp:PFV" else "mk:asp:IPFV"
        }
        if (bestInfl != null && bestInfl.pos == row.pos) {
            val fr = humanMkFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            fCards += fr.cardIds
            fLbl = fr.label
        }
        return buildMkEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = enrichCardsMk(cardsForIds(fCards), norm, row.pos, fDict["def"].orEmpty()),
                reading = row.reading.ifEmpty { romanizeMk(raw) },
                subpos = fLbl,
                features = fDict,
                paradigm = if (row.pos == "verb") mkParadigm(row.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = row.usageNotes, extraNote = row.preferredNote),
            )
        )
    }

    private fun tryProductiveFallbackMk(
        raw: String,
        norm: String,
        prevNorm: String,
    ): UniversalEntry? {
        if (norm.length < 4) return null
        if (norm.length >= 5 && (norm.endsWith("е") || norm.endsWith("у"))) {
            val b = mkLex(norm.dropLast(1)).firstOrNull { it.pos == "noun" }
            if (b != null) {
                return buildMkEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "noun",
                        shortGloss = b.shortGloss,
                        senses = listOf("vocative direct address of ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds("mk:case:VOC", "mk:pos:noun"),
                        subpos = "voc",
                        features = mapOf("case" to "voc", "num" to "sg"),
                    )
                )
            }
        }
        if ((norm.endsWith("но") || norm.endsWith("то")) && prevNorm in MK_IMA_FORMS) {
            val st = norm.dropLast(2)
            for (add in N_PTCP_STEM_ENDS) {
                val b = mkLex(st + add).firstOrNull { it.pos == "verb" } ?: continue
                return buildMkEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("neuter participle (${b.lemma}) for има-perfect"),
                        cards = cardsForIds("mk:tense:IMA_PERF"),
                        subpos = "n-ptcp",
                        features = mapOf("form" to "n_ptcp"),
                    )
                )
            }
        }
        return tryParticipleAndPluralFallback(raw, norm)
    }

    private fun tryParticipleAndPluralFallback(raw: String, norm: String): UniversalEntry? {
        for ((lsuf, lfd) in L_PTCP_FALLBACKS) {
            if (!norm.endsWith(lsuf) || norm.length <= lsuf.length + 2) continue
            val st = norm.dropLast(lsuf.length)
            for (ve in L_PTCP_STEM_ENDS) {
                val b = mkLex(st + ve).firstOrNull { it.pos == "verb" } ?: continue
                return buildMkEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("active -л participle of ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds("mk:mood:evidential"),
                        subpos = "l-ptcp",
                        features = lfd,
                    )
                )
            }
        }
        for (psuf in PLURAL_SUFFIXES) {
            if (!norm.endsWith(psuf) || norm.length <= psuf.length + 2) continue
            val st = norm.dropLast(psuf.length)
            for (cn in listOf(st, "${st}а", "${st}о", "${st}е")) {
                val b = mkLex(cn).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
                return buildMkEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards = enrichCardsMk(emptyList(), norm, b.pos),
                        subpos = "pl",
                        features = mapOf("num" to "pl"),
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val GRAVE_CLITICS = setOf("ѝ", "нѐ", "сѐ")
        private val DEIX_EN = mapOf("neutral" to "the", "proximal" to "this", "distal" to "that")
        private val SE_REFL_PREVS =
            setOf("ќе", "да", "не", "си", "ми", "ти", "му", "јави", "гледаме")
        private val SE_REFL_NEXTS =
            setOf("гледаме", "зборува", "наоѓа", "случува", "видиме", "враќам")
        private val TI_DAT_PREVS =
            setOf(
                "ќе",
                "да",
                "не",
                "јас",
                "тој",
                "таа",
                "ние",
                "дадов",
                "кажав",
                "пратам",
                "помогнам",
            )
        private val SI_AUX_PREVS = setOf("ти", "како", "каде", "кој", "не", "да", "дека", "дали")
        private val SI_REFL_PREV_ENDINGS =
            listOf("от", "ов", "он", "та", "ва", "на", "то", "во", "но", "в", "м", "ш")
        private val VOC_PREVS_MK = setOf("здраво", "еј", "чао", "драги", "мили", ",")
        private val DEF_FEAT_TAGS = listOf("PROX", "DIST", "REMT", "DEF")
        private val L_PTCP_ENDINGS = listOf("л", "ла", "ло", "ле")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val N_PTCP_STEM_ENDS = listOf("а", "и", "е", "ува", "ва")
        private val L_PTCP_STEM_ENDS = listOf("а", "и", "е", "ува")
        private val PLURAL_SUFFIXES = listOf("ови", "еви", "иња", "и", "а")
        private val L_PTCP_FALLBACKS =
            listOf(
                "ле" to mapOf("form" to "l_ptcp", "num" to "pl"),
                "ла" to mapOf("form" to "l_ptcp", "gen" to "f", "num" to "sg"),
                "ло" to mapOf("form" to "l_ptcp", "gen" to "n", "num" to "sg"),
                "л" to mapOf("form" to "l_ptcp", "gen" to "m", "num" to "sg"),
            )
    }
}
