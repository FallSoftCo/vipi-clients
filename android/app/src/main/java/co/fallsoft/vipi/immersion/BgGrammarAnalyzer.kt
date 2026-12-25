package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.BgGrammarRules.BG_DEF_SUFFIXES
import co.fallsoft.vipi.immersion.BgGrammarRules.CLOSED_EXACT_BG
import co.fallsoft.vipi.immersion.BgGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.BgGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.BgGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.BgGrammarRules.TOKEN_RE_BG
import co.fallsoft.vipi.immersion.BgGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.BgGrammarRules.foldBg
import co.fallsoft.vipi.immersion.BgGrammarRules.humanBgFeats
import co.fallsoft.vipi.immersion.BgGrammarRules.romanizeBg
import java.io.File
import java.util.Locale

/** Offline Bulgarian (`bg`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class BgGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("bg", dbFile))

    private fun bgLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun bgInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 20)

    private fun bgParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 0)) {
                val ps = feats.split(';').toSet()
                when {
                    "2s_pres" !in out && ps.containsAll(listOf("PRS", "2", "SG")) ->
                        out["2s_pres"] = surf
                    "3s_pres" !in out && ps.containsAll(listOf("PRS", "3", "SG")) ->
                        out["3s_pres"] = surf
                    "1p_pres" !in out && ps.containsAll(listOf("PRS", "1", "PL")) ->
                        out["1p_pres"] = surf
                    "aor_1s" !in out &&
                        ("AOR" in ps || ("PST" in ps && "PFV" in ps)) &&
                        "1" in ps &&
                        "SG" in ps -> out["aor_1s"] = surf
                    "l_ptcp" !in out && "V.PTCP" in ps && "MASC" in ps && "SG" in ps ->
                        out["l_ptcp"] = surf
                }
            }
            out
        }

    private fun buildBgEntry(spec: V2EntrySpec): UniversalEntry =
        buildEntry(
            spec.copy(
                reading = spec.reading.ifEmpty { romanizeBg(spec.surface) },
                meta =
                    spec.meta.copy(
                        conceptPos =
                            spec.meta.conceptPos ?: if (spec.pos == "aux") "verb" else spec.pos
                    ),
            )
        )

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_BG) { v, st, en ->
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
                        buildNumberToken(piece, piece.raw, "bg:pos:noun", includeReading = true)
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevN = if (wo > 0) foldBg(rawPieces[wIdxs[wo - 1]].raw) else ""
                    val nextN =
                        if (wo + 1 < wIdxs.size) foldBg(rawPieces[wIdxs[wo + 1]].raw) else ""
                    tokens += processWordToken(piece, prevN, nextN, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawJoined = foldBg(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldBg(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions =
            detectConstructions(tokens, wordIdxs, support.cards["bg:mood:evidential"])
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun processWordToken(
        piece: V2RawPiece,
        prevN: String,
        nextN: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val rm = support.regMarkers[foldBg(piece.raw)]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(piece.raw, prevN, nextN, depth = 0)
        if (prim == null && rm != null) {
            val varLow = rm.variety.lowercase(Locale.ROOT)
            prim =
                buildBgEntry(
                    V2EntrySpec(
                        surface = piece.raw,
                        lemma = rm.stdEquiv,
                        pos = "intj",
                        shortGloss = rm.stdEquiv.take(18),
                        senses = listOf(rm.note),
                        cards = cardsForIds("bg:pos:adv"),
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

    private fun enrichCardsBg(
        base: List<UniversalCard>,
        norm: String,
        pos: String,
        isDef: Boolean = false,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        if (isDef) {
            if (FULL_DEF_ENDINGS.any { norm.endsWith(it) }) {
                push("bg:def:full_vs_short", front = true)
            }
            push("bg:def:article")
        }
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> if (norm == "на") "bg:prep:na" else "bg:prep:core"
                "conj",
                "conj_sub" -> "bg:conj:core"
                "pron",
                "det" -> "bg:pron:core"
                "adj" -> "bg:pos:adj"
                "adv",
                "part",
                "intj" -> "bg:pos:adv"
                "verb",
                "aux" -> "bg:tense:PRS"
                else -> "bg:pos:noun"
            }
        push(fb)
        return out
    }

    private fun splitDefMorphemes(
        raw: String,
        norm: String,
        short: String,
        pos: String,
    ): List<MorphemePiece>? {
        for (rule in BG_DEF_SUFFIXES) {
            if (norm.endsWith(rule.suffix) && norm.length > rule.suffix.length + 1) {
                return listOf(
                    MorphemePiece(raw.dropLast(rule.suffix.length), short, pos),
                    MorphemePiece(
                        raw.takeLast(rule.suffix.length),
                        "the (${rule.kindLabel})",
                        "det",
                    ),
                )
            }
        }
        return null
    }

    private fun trySplitPostposedArticle(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 4) return null
        for (rule in BG_DEF_SUFFIXES) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length + 1) continue
            val baseS = norm.dropLast(rule.suffix.length)
            for (add in rule.stemAdds) {
                val b =
                    bgLex(baseS + add).firstOrNull { it.pos == "noun" || it.pos == "adj" }
                        ?: continue
                val sufR = raw.takeLast(rule.suffix.length)
                return buildBgEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = "the ${b.shortGloss}".take(18),
                        senses =
                            listOf(
                                "definite form (${rule.kindLabel}) of ${b.lemma} (${b.shortGloss})"
                            ),
                        cards = enrichCardsBg(cardsForIds(rule.cardId), norm, b.pos, isDef = true),
                        subpos = rule.kindLabel,
                        morphemes =
                            listOf(
                                MorphemePiece(
                                    raw.dropLast(rule.suffix.length),
                                    b.shortGloss,
                                    b.pos,
                                ),
                                MorphemePiece(sufR, "the (${rule.kindLabel})", "det"),
                            ),
                        features = mapOf("def" to "def"),
                        meta =
                            V2NotesConcepts(
                                usageNotes = b.usageNotes,
                                extraNote =
                                    "Bulgarian postposed definite article -$sufR (${rule.kindLabel}) attached to ${b.lemma}.",
                                extraConcepts = listOf("bg:postposed_articles", "core:definite"),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun analyzeWord(
        raw: String,
        prevNorm: String,
        nextNorm: String,
        depth: Int,
    ): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT)
        val norm = foldBg(raw)
        analyzeClosedExact(raw, low, norm, prevNorm, nextNorm)?.let {
            return it
        }
        analyzeLexOrInfl(raw, norm, prevNorm)?.let {
            return it
        }
        trySplitPostposedArticle(raw, norm)?.let {
            return it
        }
        tryProductiveFallbackBg(raw, norm, depth)?.let {
            return it
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildBgEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards = cardsForIds("bg:pos:noun"),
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
        if (low == "ѝ") {
            val sp = CLOSED_EXACT_BG["ѝ"] ?: return null
            return buildBgEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = sp.lemma,
                    pos = sp.pos,
                    shortGloss = sp.gloss,
                    senses = listOf("${sp.gloss} (тя)"),
                    cards = cardsForIds(sp.cardIds),
                    subpos = "dat.f",
                    features = sp.features,
                    meta = V2NotesConcepts(extraConcepts = listOf("bg:clitic_doubling")),
                )
            )
        }
        val spec = CLOSED_EXACT_BG[norm] ?: return null
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        when {
            norm == "си" &&
                prevNorm !in SI_AUX_PREVS &&
                !L_PTCP_ENDINGS.any { nextNorm.endsWith(it) } &&
                SI_REFL_PREV_ENDINGS.any { prevNorm.endsWith(it) } -> {
                rp = "pron"
                rlem = "си"
                rgl = "one’s own / refl.dat"
                feats = mapOf("case" to "dat", "refl" to "yes")
                cids = listOf("bg:pron:core")
            }
            norm == "те" && prevNorm in TE_ACC_PREVS -> {
                rlem = "ти"
                rgl = "you (acc. clitic)"
                feats = mapOf("case" to "acc", "per" to "2", "num" to "sg")
                cids = listOf("bg:clitic:doubling", "bg:pron:core")
            }
            norm == "ти" && prevNorm in TI_DAT_PREVS -> {
                rlem = "ти"
                rgl = "to you / your (dat. clitic)"
                feats = mapOf("case" to "dat", "per" to "2", "num" to "sg")
                cids = listOf("bg:clitic:doubling", "bg:pron:core")
            }
        }
        val unote = bgLex(foldBg(rlem)).firstOrNull()?.usageNotes.orEmpty()
        val exC =
            when (norm) {
                "на" -> listOf("bg:analytic_case_na")
                "да",
                "ще" -> listOf("bg:da_subjunctive")
                else -> emptyList()
            }
        return buildBgEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rlem,
                pos = rp,
                shortGloss = rgl,
                senses = listOf("$rgl ($rlem)"),
                cards = enrichCardsBg(cardsForIds(cids), norm, rp),
                subpos = feats["case"] ?: feats["tense"] ?: "",
                features = feats,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote, extraConcepts = exC),
            )
        )
    }

    private fun analyzeLexOrInfl(raw: String, norm: String, prevNorm: String): UniversalEntry? {
        val lex = bgLex(norm)
        val infl = bgInfl(norm)
        val bestLex = lex.firstOrNull()
        val bestInfl =
            infl
                .sortedWith(
                    compareBy(
                        {
                            if (
                                "DEF" in it.features &&
                                    DEF_SORT_ENDINGS.any { e -> norm.endsWith(e) }
                            )
                                0
                            else 1
                        },
                        { if ("VOC" in it.features && prevNorm in VOC_PREVS_BG) 0 else 1 },
                        { if (it.pos == "verb") 0 else 1 },
                        {
                            if (
                                "V.PTCP" in it.features &&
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
        if (
            bestInfl.surf.lowercase(Locale.ROOT) != bestInfl.lemma.lowercase(Locale.ROOT) &&
                bestLex.pos !in CLOSED_POS
        ) {
            return !(bestLex.pos == "noun" &&
                foldBg(bestLex.surf) == norm &&
                bestLex.freqRank < 1000 &&
                "DEF" !in bestInfl.features)
        }
        return false
    }

    private fun buildInflEntry(raw: String, norm: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = bgLex(foldBg(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val asp = base?.let { extractJsonField(it.extraJson, "asp") }.orEmpty()
        val fr = humanBgFeats(row.features, asp)
        val isDef = fr.features["def"] == "def"
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val morphs =
            if (isDef && (row.pos == "noun" || row.pos == "adj")) {
                splitDefMorphemes(raw, norm, short, row.pos)
            } else {
                null
            }
        val exC =
            when {
                isDef -> listOf("bg:postposed_articles")
                fr.features["form"] == "l_ptcp" -> listOf("bg:evidential_renarrated")
                else -> emptyList()
            }
        return buildBgEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = enrichCardsBg(cardsForIds(fr.cardIds), norm, row.pos, isDef = isDef),
                reading = romanizeBg(raw),
                subpos = fr.label,
                morphemes = morphs,
                features = fr.features,
                paradigm = if (row.pos == "verb") bgParadigm(row.lemma) else emptyMap(),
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
            fCards += if (asp == "pfv") "bg:asp:PFV" else "bg:asp:IPFV"
        }
        if (bestInfl != null && bestInfl.pos == row.pos) {
            val fr = humanBgFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            fCards += fr.cardIds
            fLbl = fr.label
        }
        return buildBgEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards =
                    enrichCardsBg(
                        cardsForIds(fCards),
                        norm,
                        row.pos,
                        isDef = fDict["def"] == "def",
                    ),
                reading = row.reading.ifEmpty { romanizeBg(raw) },
                subpos = fLbl,
                features = fDict,
                paradigm = if (row.pos == "verb") bgParadigm(row.lemma) else emptyMap(),
                meta = V2NotesConcepts(usageNotes = row.usageNotes, extraNote = row.preferredNote),
            )
        )
    }

    private fun tryProductiveFallbackBg(raw: String, norm: String, depth: Int): UniversalEntry? {
        if (norm.length >= 4) {
            tryAdjNounAndParticipleFallback(raw, norm)?.let {
                return it
            }
        }
        if (depth < 2 && '-' in raw && (norm.startsWith("по-") || norm.startsWith("най-"))) {
            val idx = raw.indexOf('-')
            val pref = raw.substring(0, idx)
            val stem = raw.substring(idx + 1)
            val subP = analyzeWord(stem, "", "", depth = depth + 1)
            if (subP != null) {
                val deg = if (pref.lowercase(Locale.ROOT) == "по") "comp" else "sup"
                val glP = if (deg == "comp") "more" else "most"
                val degWord = if (deg == "comp") "comparative" else "superlative"
                return buildBgEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = subP.lemma,
                        pos = subP.pos,
                        shortGloss = "$glP ${subP.shortGloss}".take(18),
                        senses = listOf("$degWord of ${subP.lemma}"),
                        cards = subP.cards,
                        subpos = deg,
                        morphemes =
                            listOf(
                                MorphemePiece("$pref-", glP, "part"),
                                MorphemePiece(stem, subP.shortGloss, subP.pos),
                            ),
                        features = subP.features + ("deg" to deg),
                    )
                )
            }
        }
        return null
    }

    private fun tryAdjNounAndParticipleFallback(raw: String, norm: String): UniversalEntry? {
        val lastCh = norm.last()
        if (lastCh in setOf('а', 'о', 'и', 'я')) {
            val st = norm.dropLast(1)
            for (cAdj in listOf(st, "${st}ен", "${st}ък", "${st}ър", "${st}и")) {
                val b = bgLex(cAdj).firstOrNull { it.pos == "adj" } ?: continue
                val fd =
                    when (lastCh) {
                        'и' -> mapOf("num" to "pl")
                        'а',
                        'я' -> mapOf("gen" to "f", "num" to "sg")
                        else -> mapOf("gen" to "n", "num" to "sg")
                    }
                return buildBgEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "adj",
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards = enrichCardsBg(cardsForIds("bg:pos:adj"), norm, "adj"),
                        subpos = fd["gen"] ?: fd["num"] ?: "",
                        features = fd,
                    )
                )
            }
        }
        for (psuf in PLURAL_NOUN_SUFFIXES) {
            if (!norm.endsWith(psuf) || norm.length <= psuf.length + 2) continue
            val st = norm.dropLast(psuf.length)
            for (cn in listOf(st, "${st}а", "${st}о", "${st}е")) {
                val b = bgLex(cn).firstOrNull { it.pos == "noun" } ?: continue
                return buildBgEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "noun",
                        shortGloss = b.shortGloss,
                        senses = listOf(b.senses.substringBefore(" | ")),
                        cards = enrichCardsBg(cardsForIds("bg:pos:noun"), norm, "noun"),
                        subpos = "pl",
                        features = mapOf("num" to "pl"),
                    )
                )
            }
        }
        for ((lsuf, lfd) in L_PTCP_FALLBACKS) {
            if (!norm.endsWith(lsuf) || norm.length <= lsuf.length + 2) continue
            val st = norm.dropLast(lsuf.length)
            for (ve in VERB_STEM_ENDINGS) {
                val b = bgLex(st + ve).firstOrNull { it.pos == "verb" } ?: continue
                return buildBgEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("active -л participle of ${b.lemma} (${b.shortGloss})"),
                        cards = enrichCardsBg(cardsForIds("bg:tense:PERF"), norm, "verb"),
                        subpos = "l-ptcp",
                        features = lfd,
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val FULL_DEF_ENDINGS = listOf("ът", "ят", "ият")
        private val DEF_SORT_ENDINGS = listOf("ът", "ят", "та", "то", "те", "ият", "ия")
        private val L_PTCP_ENDINGS = listOf("л", "ла", "ло", "ли")
        private val SI_AUX_PREVS = setOf("ти", "как", "къде", "кой", "не", "да", "че", "дали")
        private val SI_REFL_PREV_ENDINGS =
            listOf("ът", "ят", "та", "то", "те", "а", "я", "х", "м", "ш", "ме", "те")
        private val TE_ACC_PREVS = setOf("тебе", "теб", "аз", "не", "ще", "да", "кой", "как")
        private val TI_DAT_PREVS =
            setOf(
                "тебе",
                "теб",
                "ще",
                "да",
                "не",
                "аз",
                "той",
                "тя",
                "ние",
                "дадох",
                "казах",
                "пратя",
                "изпратя",
            )
        private val VOC_PREVS_BG = setOf("здрасти", "здравей", "чао", "ей", "скъпи", "мили", ",")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val PLURAL_NOUN_SUFFIXES = listOf("ове", "еве", "ища", "и", "а")
        private val VERB_STEM_ENDINGS = listOf("м", "я", "а", "ва", "вам")
        private val L_PTCP_FALLBACKS =
            listOf(
                "ли" to mapOf("form" to "l_ptcp", "num" to "pl"),
                "ла" to mapOf("form" to "l_ptcp", "gen" to "f", "num" to "sg"),
                "ло" to mapOf("form" to "l_ptcp", "gen" to "n", "num" to "sg"),
                "л" to mapOf("form" to "l_ptcp", "gen" to "m", "num" to "sg"),
            )
    }
}
