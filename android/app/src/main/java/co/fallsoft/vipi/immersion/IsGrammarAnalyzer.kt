package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.IsGrammarRules.CLOSED_EXACT_IS
import co.fallsoft.vipi.immersion.IsGrammarRules.IS_ACC_QUIRKY_VERBS
import co.fallsoft.vipi.immersion.IsGrammarRules.IS_ACC_SUBJ_PRONS
import co.fallsoft.vipi.immersion.IsGrammarRules.IS_ATTRIBUTION
import co.fallsoft.vipi.immersion.IsGrammarRules.IS_DAT_QUIRKY_VERBS
import co.fallsoft.vipi.immersion.IsGrammarRules.IS_DAT_SUBJ_PRONS
import co.fallsoft.vipi.immersion.IsGrammarRules.IS_DEF_SUFFIXES
import co.fallsoft.vipi.immersion.IsGrammarRules.IS_FUSED_THU
import co.fallsoft.vipi.immersion.IsGrammarRules.IS_I_UMLAUT_MAP
import co.fallsoft.vipi.immersion.IsGrammarRules.IS_PREP_CASES
import co.fallsoft.vipi.immersion.IsGrammarRules.IS_U_UMLAUT_MAP
import co.fallsoft.vipi.immersion.IsGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.IsGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.IsGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.IsGrammarRules.TOKEN_RE_IS
import co.fallsoft.vipi.immersion.IsGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.IsGrammarRules.foldIs
import co.fallsoft.vipi.immersion.IsGrammarRules.foldIsPhrase
import co.fallsoft.vipi.immersion.IsGrammarRules.humanIsFeats
import java.io.File
import java.util.Locale

/** Offline Icelandic (`is`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class IsGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = IS_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("is", dbFile))

    private fun iceLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun iceInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 25)

    private fun getParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            for ((surf, feats) in queryVerbInflections(lemma, limit = 40)) {
                val ps = feats.split(';').toSet()
                when {
                    "1s_pres" !in out && "PRS" in ps && "1" in ps && "SG" in ps && "SBJV" !in ps ->
                        out["1s_pres"] = surf
                    "3s_pres" !in out && "PRS" in ps && "3" in ps && "SG" in ps && "SBJV" !in ps ->
                        out["3s_pres"] = surf
                    "1p_pres" !in out && "PRS" in ps && "1" in ps && "PL" in ps && "SBJV" !in ps ->
                        out["1p_pres"] = surf
                    "1s_past" !in out && "PST" in ps && "1" in ps && "SG" in ps && "SBJV" !in ps ->
                        out["1s_past"] = surf
                    "supine" !in out && ("SUP" in ps || "V.PTCP" in ps) -> out["supine"] = surf
                }
            }
            out
        }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_IS) { v, st, en ->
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "is:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevLow =
                        if (wo > 0) rawPieces[wIdxs[wo - 1]].raw.lowercase(Locale.ROOT) else ""
                    val nextLow =
                        if (wo + 1 < wIdxs.size) rawPieces[wIdxs[wo + 1]].raw.lowercase(Locale.ROOT)
                        else ""
                    val rm = support.regMarkers[foldIs(piece.raw)]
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
        val rawJoined = foldIsPhrase(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldIsPhrase(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined, rawJoined, rawSubstringMatch = true)
        val constructions = detectConstructions(tokens, wordIdxs, support.cards)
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
                cards = cardsForIds("is:pos:adv"),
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

    private fun enrichCards(
        base: List<UniversalCard>,
        low: String,
        lem: String,
        pos: String,
        isDef: Boolean = false,
        isMid: Boolean = false,
        isUUml: Boolean = false,
        isIUml: Boolean = false,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        val lemLow = lem.lowercase(Locale.ROOT)
        if (isMid || (pos == "verb" && low.endsWith("st") && lem.endsWith("st"))) {
            push("is:voice:middle", front = true)
        }
        if (isDef) push("is:def:suffix", front = true)
        if (isUUml || low in IS_U_UMLAUT_MAP || ("ö" in low && "a" in lemLow && "ö" !in lemLow)) {
            push("is:phon:u_umlaut")
        }
        if (isIUml || low in IS_I_UMLAUT_MAP) push("is:phon:i_umlaut")
        if (out.isNotEmpty()) return out
        val fb = fallbackCardForPos(pos, low)
        push(fb)
        return out
    }

    private fun fallbackCardForPos(pos: String, low: String): String =
        when (pos) {
            "prep" -> "is:prep:core"
            "conj",
            "conj_sub" -> "is:conj:core"
            "pron",
            "det" -> "is:pron:core"
            "adj" -> "is:pos:adj"
            "adv",
            "part",
            "intj" -> "is:pos:adv"
            "verb" ->
                if (low.endsWith("a") || low.endsWith("ast")) "is:form:NFIN" else "is:tense:PRS"
            "aux" -> "is:tense:PRS"
            else -> "is:pos:noun"
        }

    private fun splitDefMorphemes(raw: String, low: String, short: String): List<MorphemePiece>? {
        for (rule in IS_DEF_SUFFIXES) {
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
        for (rule in IS_DEF_SUFFIXES) {
            val suf = rule.suffix
            if (!low.endsWith(suf) || low.length <= suf.length + 1) continue
            val st = low.dropLast(suf.length)
            val cands = mutableListOf(st, st + "ur", st + "a", st + "i", st + "r")
            if ("ö" in st) {
                val stA = st.replaceFirst("ö", "a")
                cands += listOf(stA, stA + "ur", stA + "a")
            }
            for (c in cands) {
                val b =
                    iceLex(foldIs(c)).firstOrNull {
                        it.pos == "noun" && it.surf.lowercase(Locale.ROOT) == c
                    } ?: continue
                val lemLow = b.lemma.lowercase(Locale.ROOT)
                val isU = "ö" in st && "a" in lemLow && "ö" !in lemLow
                val cids = buildList {
                    add("is:def:suffix")
                    rule.features["case"]?.let { add("is:case:${it.uppercase(Locale.ROOT)}") }
                }
                val cards =
                    enrichCards(cardsForIds(cids), low, b.lemma, "noun", isDef = true, isUUml = isU)
                val morphs =
                    listOf(
                        MorphemePiece(raw.dropLast(suf.length), b.shortGloss, "noun"),
                        MorphemePiece(raw.takeLast(suf.length), "the (${rule.label})", "det"),
                    )
                val sufRaw = raw.takeLast(suf.length)
                val uSuffix = if (isU) " Shows u-umlaut (a→ö)!" else ""
                val exC = buildList {
                    add("is:four_cases_def_suffix")
                    if (isU) add("is:u_and_i_umlaut")
                }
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
                                    "Suffixed Icelandic definite article -$sufRaw (${rule.label}) on ${b.lemma}.$uSuffix",
                                extraConcepts = exC,
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun analyzeWord(raw: String, prevLow: String, nextLow: String): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT)
        val norm = foldIs(raw)

        analyzeFusedThu(raw, low)?.let {
            return it
        }
        analyzeClosed(raw, low, nextLow)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, norm, prevLow)?.let {
            return it
        }
        tryPeelDefinite(raw, low)?.let {
            return it
        }
        tryMiddleOrCompound(raw, low)?.let {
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
                    cards = cardsForIds("is:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun analyzeFusedThu(raw: String, low: String): UniversalEntry? {
        val f = IS_FUSED_THU[low] ?: return null
        val cids =
            listOf(
                "is:clitic:thu",
                if (f.features["mood"] == "imp") "is:mood:IMP" else "is:tense:PRS",
            )
        val cards = enrichCards(cardsForIds(cids), low, f.lemma, f.pos)
        val parts = f.brk.split(" + ")
        val stemP = parts[0]
        val sufP = parts.getOrElse(1) { "þú" }
        val unote = iceLex(foldIs(f.lemma)).firstOrNull()?.usageNotes.orEmpty()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = f.lemma,
                pos = f.pos,
                shortGloss = f.gloss,
                senses = listOf("${f.gloss} (${f.brk})"),
                cards = cards,
                subpos = "fused ${f.brk}",
                morphemes =
                    listOf(
                        MorphemePiece(raw.dropLast(2), "$stemP (${f.lemma})", f.pos),
                        MorphemePiece(raw.takeLast(2), "$sufP (you sg.)", "pron"),
                    ),
                features = f.features,
                paradigm = getParadigm(f.lemma),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote =
                            "Spoken/chat Icelandic fuses pronoun þú onto ${f.lemma} (${f.brk} → $raw).",
                        extraConcepts = listOf("is:v2_word_order", "core:clitic"),
                    ),
            )
        )
    }

    private fun analyzeClosed(raw: String, low: String, nextLow: String): UniversalEntry? {
        val spec = CLOSED_EXACT_IS[low] ?: return null
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = LinkedHashMap(spec.features)
        var cids = spec.cardIds
        if (low == "við") {
            val isFirstPlVerb =
                nextLow.endsWith("um") || nextLow.endsWith("umst") || nextLow in VID_1PL_VERBS
            if (!isFirstPlVerb) {
                rp = "prep"
                rlem = "við"
                rgl = "by / with / at"
                feats = linkedMapOf("gov_case" to "acc/dat")
                cids = listOf("is:prep:core")
            }
        } else if (low == "að") {
            if (nextLow in AD_PREP_NEXTS) {
                rp = "prep"
                rlem = "að"
                rgl = "to / at (+Dat)"
                feats = linkedMapOf("gov_case" to "dat")
                cids = listOf("is:prep:core", "is:case:DAT")
            } else if (
                nextLow in AD_CONJ_NEXTS ||
                    (nextLow.isNotEmpty() &&
                        !AD_INF_SUFFIXES.any { nextLow.endsWith(it) } &&
                        nextLow !in AD_SHORT_INFS)
            ) {
                rp = "conj_sub"
                rlem = "að"
                rgl = "that (conj.)"
                feats = LinkedHashMap()
                cids = listOf("is:conj:core")
            }
        }
        val cards = enrichCards(cardsForIds(cids), low, rlem, rp)
        val unote = iceLex(foldIs(rlem)).firstOrNull()?.usageNotes.orEmpty()
        val isQuirky =
            (low in IS_DAT_SUBJ_PRONS && nextLow in IS_DAT_QUIRKY_VERBS) ||
                (low in IS_ACC_SUBJ_PRONS && nextLow in IS_ACC_QUIRKY_VERBS)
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
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = if (isQuirky) listOf("is:quirky_subjects") else emptyList(),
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
        val lex = iceLex(norm)
        val infl = iceInfl(norm)
        var exactLex = lex.filter { it.surf.lowercase(Locale.ROOT) == low }
        var exactInfl = infl.filter { it.surf.lowercase(Locale.ROOT) == low }
        if (prevLow == "að") {
            val vLexAd = exactLex.filter { it.pos == "verb" || it.pos == "aux" }
            if (vLexAd.isNotEmpty()) exactLex = vLexAd + exactLex.filter { it !in vLexAd }
            val vInflAd = exactInfl.filter { it.pos == "verb" || it.pos == "aux" }
            if (vInflAd.isNotEmpty()) exactInfl = vInflAd + exactInfl.filter { it !in vInflAd }
        }
        val bestLex = exactLex.firstOrNull() ?: lex.firstOrNull()
        val inflPool = exactInfl.ifEmpty { infl }
        val bestInfl = pickBestInfl(inflPool, low, prevLow)

        tryUmlautOverride(raw, low, bestInfl)?.let {
            return it
        }
        if (bestInfl != null && shouldUseInfl(low, prevLow, bestLex, bestInfl)) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (bestLex != null) {
            return buildLexEntry(raw, low, bestLex, bestInfl)
        }
        return null
    }

    private fun pickBestInfl(
        pool: List<GrammarInflRow>,
        low: String,
        prevLow: String,
    ): GrammarInflRow? {
        if (pool.isEmpty()) return null
        val isAd = prevLow == "að"
        val isNonAdPrep = prevLow in IS_PREP_CASES && !isAd
        val endsSt = low.endsWith("st")
        return pool
            .sortedWith(
                compareBy(
                    { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                    { if (isAd && (it.pos == "verb" || it.pos == "aux")) 0 else 1 },
                    { if ("MID" in it.features && endsSt) 0 else 1 },
                    {
                        when {
                            isNonAdPrep && it.pos in NOUN_ADJ_PRON -> 0
                            it.pos == "verb" -> 0
                            else -> 1
                        }
                    },
                    {
                        if (
                            "DEF" in it.features ||
                                "NOM" in it.features ||
                                "ACC" in it.features ||
                                "DAT" in it.features ||
                                "PRS" in it.features ||
                                "PST" in it.features
                        )
                            0
                        else 1
                    },
                )
            )
            .firstOrNull()
    }

    private fun tryUmlautOverride(
        raw: String,
        low: String,
        bestInfl: GrammarInflRow?,
    ): UniversalEntry? {
        val uSpec = IS_U_UMLAUT_MAP[low]
        if (
            uSpec != null &&
                (bestInfl == null || bestInfl.lemma.lowercase(Locale.ROOT) != uSpec.lemma)
        ) {
            val lr = iceLex(foldIs(uSpec.lemma))
            val b = lr.firstOrNull { it.pos == uSpec.pos } ?: lr.firstOrNull()
            val short = b?.shortGloss ?: uSpec.lemma
            val isDef = "def." in uSpec.label
            val fd = LinkedHashMap<String, String>()
            fd["num"] = if ("pl" in uSpec.label) "pl" else "sg"
            if (isDef) fd["def"] = "def"
            if ("dat" in uSpec.label) fd["case"] = "dat"
            else if ("nom" in uSpec.label) fd["case"] = "nom"
            val cards =
                enrichCards(
                    cardsForIds("is:phon:u_umlaut"),
                    low,
                    uSpec.lemma,
                    uSpec.pos,
                    isDef = isDef,
                    isUUml = true,
                )
            val morphs = if (isDef) splitDefMorphemes(raw, low, short) else null
            val exC = buildList {
                add("is:u_and_i_umlaut")
                if (isDef) add("is:four_cases_def_suffix")
            }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = uSpec.lemma,
                    pos = uSpec.pos,
                    shortGloss = short,
                    senses = listOf("${uSpec.label} of ${uSpec.lemma} ($short)"),
                    cards = cards,
                    subpos = uSpec.label,
                    morphemes = morphs,
                    features = fd,
                    meta =
                        V2NotesConcepts(
                            usageNotes = b?.usageNotes.orEmpty(),
                            extraNote =
                                "Icelandic u-umlaut shifts stem ‘a’ in ${uSpec.lemma} → ‘ö’ in $raw!",
                            extraConcepts = exC,
                        ),
                )
            )
        }
        val iSpec = IS_I_UMLAUT_MAP[low]
        if (
            iSpec != null &&
                (bestInfl == null || bestInfl.lemma.lowercase(Locale.ROOT) != iSpec.lemma)
        ) {
            val lr = iceLex(foldIs(iSpec.lemma))
            val b = lr.firstOrNull { it.pos == iSpec.pos } ?: lr.firstOrNull()
            val short = b?.shortGloss ?: iSpec.lemma
            val isDef = "def." in iSpec.label
            val fd =
                when {
                    "pres" in iSpec.label -> mapOf("tense" to "pres")
                    "sbjv" in iSpec.label -> mapOf("mood" to "subj", "tense" to "past")
                    else -> mapOf("num" to "pl")
                }
            val cards =
                enrichCards(
                    cardsForIds("is:phon:i_umlaut"),
                    low,
                    iSpec.lemma,
                    iSpec.pos,
                    isDef = isDef,
                    isIUml = true,
                )
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = iSpec.lemma,
                    pos = iSpec.pos,
                    shortGloss = short,
                    senses = listOf("${iSpec.label} of ${iSpec.lemma} ($short)"),
                    cards = cards,
                    subpos = iSpec.label,
                    features = fd,
                    meta =
                        V2NotesConcepts(
                            usageNotes = b?.usageNotes.orEmpty(),
                            extraNote =
                                "Icelandic i-umlaut fronts the stem vowel of ${iSpec.lemma} → $raw!",
                            extraConcepts = listOf("is:u_and_i_umlaut"),
                        ),
                )
            )
        }
        return null
    }

    private fun shouldUseInfl(
        low: String,
        prevLow: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
    ): Boolean {
        if (bestLex == null) return true
        val lexSurfLow = bestLex.surf.lowercase(Locale.ROOT)
        if (
            prevLow == "að" && (bestLex.pos == "verb" || bestLex.pos == "aux") && lexSurfLow == low
        ) {
            return false
        }
        val infSurfLow = bestInfl.surf.lowercase(Locale.ROOT)
        if (infSurfLow == low && lexSurfLow != low) return true
        if (infSurfLow != bestInfl.lemma.lowercase(Locale.ROOT) && bestLex.pos !in CLOSED_POS) {
            val keepCommonLex =
                bestLex.pos in CORE_OPEN_POS && lexSurfLow == low && bestLex.freqRank < 5000
            return !keepCommonLex
        }
        return false
    }

    private fun buildInflEntry(raw: String, low: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = iceLex(foldIs(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val fr = humanIsFeats(row.features)
        val fDict = LinkedHashMap(fr.features)
        val isDef = fDict["def"] == "def"
        val isMid =
            fDict["voice"] == "mid" ||
                (row.pos == "verb" && low.endsWith("st") && row.lemma.endsWith("st"))
        if (isMid) fDict["voice"] = "mid"
        val lemLow = row.lemma.lowercase(Locale.ROOT)
        val isU = ("ö" in low && "a" in lemLow && "ö" !in lemLow) || low in IS_U_UMLAUT_MAP
        val isI = low in IS_I_UMLAUT_MAP
        val cards =
            enrichCards(
                cardsForIds(fr.cardIds),
                low,
                row.lemma,
                row.pos,
                isDef = isDef,
                isMid = isMid,
                isUUml = isU,
                isIUml = isI,
            )
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val unote = base?.usageNotes.orEmpty()
        val morphs = if (isDef && row.pos == "noun") splitDefMorphemes(raw, low, short) else null
        val exC = buildList {
            if (isDef) add("is:four_cases_def_suffix")
            if (isMid) add("is:middle_voice_st")
            if (isU || isI) add("is:u_and_i_umlaut")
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
                features = fDict,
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
            val fr = humanIsFeats(bestInfl.features)
            fDict = LinkedHashMap(fr.features)
            fCardIds += fr.cardIds
            fLbl = fr.label
        }
        val isMid = row.pos == "verb" && (low.endsWith("st") || row.lemma.endsWith("st"))
        if (isMid) fDict["voice"] = "mid"
        val cards =
            enrichCards(
                cardsForIds(fCardIds),
                low,
                row.lemma,
                row.pos,
                isDef = fDict["def"] == "def",
                isMid = isMid,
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
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                        extraConcepts = if (isMid) listOf("is:middle_voice_st") else emptyList(),
                    ),
            )
        )
    }

    private fun tryMiddleOrCompound(raw: String, low: String): UniversalEntry? {
        if (low.endsWith("st") && low.length >= 5) {
            val st = low.dropLast(2)
            for (add in listOf("a", "ast", "ja")) {
                val b = iceLex(foldIs(st + add)).firstOrNull { it.pos == "verb" } ?: continue
                val cards =
                    enrichCards(cardsForIds("is:voice:middle"), low, b.lemma, "verb", isMid = true)
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("middle voice (-st) of ${b.lemma} (${b.shortGloss})"),
                        cards = cards,
                        subpos = "mid(-st)",
                        morphemes =
                            listOf(
                                MorphemePiece(raw.dropLast(2), b.shortGloss, "verb"),
                                MorphemePiece("st", "middle voice", "suffix"),
                            ),
                        features = mapOf("voice" to "mid"),
                        meta = V2NotesConcepts(extraConcepts = listOf("is:middle_voice_st")),
                    )
                )
            }
        }
        if (low.length in 7..24) {
            val minCut = maxOf(3, low.length - 11)
            for (cut in minCut until low.length - 2) {
                val left = low.substring(0, cut)
                val right = low.substring(cut)
                val rl = iceLex(foldIs(right)).filter { it.pos == "noun" || it.pos == "adj" }
                val ri =
                    if (rl.isEmpty() && right.length >= 4) iceInfl(foldIs(right)) else emptyList()
                if (rl.isEmpty() && ri.isEmpty()) continue
                val lHit =
                    iceLex(foldIs(left.trimEnd('s'))).firstOrNull { it.pos in CORE_OPEN_POS }
                        ?: continue
                val rb = rl.firstOrNull()
                val rPos = rb?.pos ?: ri[0].pos
                val rLem =
                    if (raw.isNotEmpty() && raw[0].isUpperCase()) raw
                    else left + (rb?.lemma ?: ri[0].lemma)
                val rGl = rb?.shortGloss ?: ri[0].lemma
                val isDefC = ri.isNotEmpty() && "DEF" in ri[0].features
                val cards = enrichCards(emptyList(), low, rLem, rPos, isDef = isDefC)
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = rLem,
                        pos = rPos,
                        shortGloss = "${lHit.shortGloss} $rGl".take(18),
                        senses = listOf("compound: $left + $right"),
                        cards = cards,
                        subpos = "compound",
                        morphemes =
                            listOf(
                                MorphemePiece(raw.substring(0, cut), lHit.shortGloss, lHit.pos),
                                MorphemePiece(raw.substring(cut), rGl, rPos),
                            ),
                        features = if (isDefC) mapOf("def" to "def") else emptyMap(),
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val VID_1PL_VERBS =
            setOf(
                "erum",
                "vorum",
                "höfum",
                "förum",
                "komum",
                "getum",
                "viljum",
                "skulum",
                "munum",
                "eigum",
                "þurfum",
            )
        private val AD_PREP_NEXTS =
            setOf(
                "því",
                "mér",
                "þér",
                "honum",
                "henni",
                "góðu",
                "húsinu",
                "borðinu",
                "þessu",
                "öllu",
                "lokum",
                "minnsta",
            )
        private val AD_CONJ_NEXTS =
            setOf(
                "ég",
                "þú",
                "hann",
                "hún",
                "það",
                "við",
                "þið",
                "þeir",
                "þær",
                "þau",
                "þetta",
                "ekki",
                "þar",
                "hér",
                "allir",
                "enginn",
                "maður",
                "fólk",
            )
        private val AD_INF_SUFFIXES = listOf("a", "ast", "á", "ó", "ú")
        private val AD_SHORT_INFS = setOf("fá", "sjá", "ná", "slá", "þvo", "búa", "snúa", "flýja")
        private val NOUN_ADJ_PRON = setOf("noun", "adj", "pron")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val CORE_OPEN_POS = setOf("noun", "verb", "adj")
    }
}
