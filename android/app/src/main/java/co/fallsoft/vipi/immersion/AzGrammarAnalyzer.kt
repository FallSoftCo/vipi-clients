package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_ATTRIBUTION
import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_BACK_V
import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_SLOT_CASE
import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_SLOT_COP
import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_SLOT_PL
import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_SLOT_POSS
import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_SLOT_Q
import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_SOFT_REV
import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_VERB_ENDINGS
import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_VOWELS
import co.fallsoft.vipi.immersion.AzGrammarRules.AZ_WORD_RE
import co.fallsoft.vipi.immersion.AzGrammarRules.CLOSED_EXACT_AZ
import co.fallsoft.vipi.immersion.AzGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.AzGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.AzGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.AzGrammarRules.TOKEN_RE_AZ
import co.fallsoft.vipi.immersion.AzGrammarRules.asciiFoldAz
import co.fallsoft.vipi.immersion.AzGrammarRules.azVowelOk
import co.fallsoft.vipi.immersion.AzGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.AzGrammarRules.foldAz
import co.fallsoft.vipi.immersion.AzGrammarRules.harmonyTagAz
import co.fallsoft.vipi.immersion.AzGrammarRules.humanAzFeats
import java.io.File
import java.util.Locale

private data class AzPeeledSlot(
    val suf: String,
    val gloss: String,
    val code: String,
    val cardId: String,
)

private data class AzBestNominal(
    val score: Int,
    val row: GrammarLexRow,
    val isSoft: Boolean,
    val peeledRev: List<AzPeeledSlot>,
)

/** Offline Azerbaijani (`az`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class AzGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = AZ_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("az", dbFile))

    private fun azLex(norm: String): List<GrammarLexRow> = queryLexWave6(norm, closedFreqCap = 900)

    private fun azInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_AZ) { v, st, en ->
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "az:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val nextNorm =
                        if (wo + 1 < wIdxs.size) foldAz(rawPieces[wIdxs[wo + 1]].raw) else ""
                    val norm = foldAz(piece.raw)
                    val asc = asciiFoldAz(piece.raw)
                    var rm = support.regMarkers[norm] ?: support.regMarkers[asc]
                    if (rm != null && rm.variety == "CHAT" && norm != asc) rm = null
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim =
                        analyzeWord(piece.raw, nextNorm)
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
        val ascJoined = wordIdxs.joinToString(" ") { asciiFoldAz(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined = ascJoined)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCardsAz(
        base: List<UniversalCard>,
        norm: String,
        pos: String,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String) {
            val card = support.cards[cid] ?: return
            if (seen.add(cid)) out += card
        }
        if ('ə' in norm && out.isEmpty()) push("az:phon:schwa_harmony")
        if (out.isNotEmpty()) return out
        push(FALLBACK_CARDS[pos] ?: "az:pos:noun")
        return out
    }

    private fun buildAzEntry(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cards: List<UniversalCard>,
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
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                paradigm = if (pos == "verb") mapOf("dict" to lemma) else emptyMap(),
                meta = meta.copy(conceptPos = meta.conceptPos ?: if (pos == "aux") "verb" else pos),
            )
        )

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        return buildAzEntry(
            surface = raw,
            lemma = rm.stdEquiv.substringBefore(" / "),
            pos = "intj",
            shortGloss = rm.stdEquiv.take(18),
            senses = listOf(rm.note),
            cards = cardsForIds("az:pos:adv"),
            subpos = vLow,
            features = mapOf("register" to vLow),
            meta = V2NotesConcepts(extraNote = rm.note),
        )
    }

    private fun stemCandidates(
        stem: String,
        forVerb: Boolean = false,
    ): List<Pair<String, Boolean>> {
        val out = mutableListOf(stem to false)
        if (stem.isNotEmpty()) {
            val rev = AZ_SOFT_REV[stem.last()]
            if (rev != null && (stem.last() != 'd' || forVerb)) {
                out += (stem.dropLast(1) + rev) to true
            }
        }
        if (
            stem.length >= 3 &&
                stem[stem.length - 1] !in AZ_VOWELS &&
                stem[stem.length - 2] !in AZ_VOWELS
        ) {
            val pv = stem.dropLast(2).lastOrNull { it in AZ_VOWELS }
            val ins =
                when (pv) {
                    'ə' -> "ə"
                    'a',
                    'ı' -> "ı"
                    'o',
                    'u' -> "u"
                    'ö',
                    'ü' -> "ü"
                    else -> "i"
                }
            out += (stem.dropLast(1) + ins + stem.last()) to false
        }
        if (forVerb && stem.isNotEmpty()) {
            val lv = stem.lastOrNull { it in AZ_VOWELS }
            out += (stem + if (lv != null && lv in AZ_BACK_V) "a" else "ə") to false
            if (stem == "ox") out += "oxu" to false
            for (csuf in CAUSATIVE_SUFS) {
                if (stem.endsWith(csuf) && stem.length - csuf.length >= 2) {
                    out += stem.dropLast(csuf.length) to false
                }
            }
        }
        return out
    }

    private fun peelVerbAz(raw: String, norm: String): UniversalEntry? {
        var qSuf = ""
        var work = norm
        for (qr in AZ_SLOT_Q) {
            if (work.endsWith(qr.suffix) && work.length >= qr.suffix.length + 4) {
                qSuf = qr.suffix
                work = work.dropLast(qr.suffix.length)
                break
            }
        }
        for (rule in AZ_VERB_ENDINGS) {
            if (!work.endsWith(rule.suffix) || work.length <= rule.suffix.length + 1) continue
            val stem = work.dropLast(rule.suffix.length)
            matchVerbStemAz(raw, norm, stem, rule, qSuf)?.let {
                return it
            }
        }
        return null
    }

    private fun matchVerbStemAz(
        raw: String,
        norm: String,
        stem: String,
        rule: AzVerbEndingRule,
        qSuf: String,
    ): UniversalEntry? {
        for ((sCand, isSoft) in stemCandidates(stem, forVerb = true)) {
            if (sCand.length < 2) continue
            for (infSuf in INF_SUFS) {
                if (!azVowelOk(sCand, infSuf)) continue
                val b = azLex(sCand + infSuf).firstOrNull { it.pos == "verb" } ?: continue
                val allCids = rule.cardIds.toMutableList()
                if (qSuf.isNotEmpty()) allCids += "az:part:q_mi"
                if (isSoft) allCids += "az:phon:softening"
                val cards = enrichCardsAz(cardsForIds(allCids), norm, "verb")
                val feats = LinkedHashMap(rule.features)
                feats["harmony"] = harmonyTagAz(sCand)
                if (qSuf.isNotEmpty()) feats["q"] = "yes"
                val stemRaw = raw.take(minOf(stem.length, raw.length))
                val morphs =
                    mutableListOf(
                        MorphemePiece(stemRaw, b.shortGloss, "verb"),
                        MorphemePiece(rule.suffix, rule.gloss, "suffix"),
                    )
                if (qSuf.isNotEmpty()) morphs += MorphemePiece(qSuf, "Q?", "particle")
                val exc = mutableListOf("az:vowel_harmony_2_4", "core:agglutination")
                if (rule.features["tense"] == "evid") exc += "az:evidential_mis_vs_di"
                if (rule.features["tense"] == "prog" || qSuf.isNotEmpty()) {
                    exc += "az:prog_ir_q_mi"
                }
                val qNote = if (qSuf.isNotEmpty()) " + -$qSuf" else ""
                val softNote = if (isSoft) " (softened)" else ""
                return buildAzEntry(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses),
                    cards = cards,
                    subpos = rule.gloss + if (qSuf.isNotEmpty()) " + Q" else "",
                    morphemes = morphs,
                    features = feats,
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote = "${b.lemma} + -${rule.suffix}$qNote$softNote",
                            extraConcepts = exc,
                        ),
                )
            }
        }
        return null
    }

    private fun lookupNominalStem(st: String): Pair<GrammarLexRow, Boolean>? {
        for ((sc, isSoft) in stemCandidates(st, forVerb = false)) {
            if (sc.length < 2) continue
            val hit = azLex(sc).firstOrNull { it.pos in NOMINAL_POS }
            if (hit != null) return hit to isSoft
        }
        return null
    }

    private fun peelNominalAz(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 3) return null
        val bestRef = arrayOfNulls<AzBestNominal>(1)
        val rawUpper = raw.isNotEmpty() && raw[0].isUpperCase()
        dfsNominal(norm, 0, emptyList(), rawUpper, bestRef)
        val best = bestRef[0] ?: return null
        val b = best.row
        val peeled = best.peeledRev.reversed()
        val sufLen = peeled.sumOf { it.suf.length }
        val stemRaw = raw.take(maxOf(1, raw.length - sufLen))
        val morphs =
            listOf(MorphemePiece(stemRaw, b.shortGloss, b.pos)) +
                peeled.map { MorphemePiece(it.suf, it.gloss, "suffix") }
        val cids = peeled.map { it.cardId }.toMutableList()
        if (best.isSoft) cids += "az:phon:softening"
        val cards = enrichCardsAz(cardsForIds(cids), norm, b.pos)
        val feats = LinkedHashMap<String, String>()
        val harm = harmonyTagAz(b.lemma)
        feats["harmony"] = harm
        for (slot in peeled) {
            when {
                slot.code in CASE_CODES -> feats["case"] = slot.code
                slot.code == "pl" -> feats["num"] = "pl"
                slot.code == "q" -> feats["q"] = "yes"
                slot.code == "poss" -> feats["poss"] = "yes"
            }
        }
        val exc = mutableListOf("az:vowel_harmony_2_4", "az:six_cases_poss", "core:agglutination")
        if ('ə' in norm) exc += "az:schwa_orthography"
        val chain = peeled.joinToString(" + ") { "-${it.suf}" }
        val softNote = if (best.isSoft) " · softened" else ""
        return buildAzEntry(
            surface = raw,
            lemma = b.lemma,
            pos = b.pos,
            shortGloss = b.shortGloss,
            senses = splitSenses(b.senses),
            cards = cards,
            subpos = "-" + peeled.joinToString("-") { it.suf },
            morphemes = morphs,
            features = feats,
            meta =
                V2NotesConcepts(
                    usageNotes = b.usageNotes,
                    extraNote = "${b.lemma} + $chain ($harm)$softNote",
                    extraConcepts = exc,
                ),
        )
    }

    private fun dfsNominal(
        rem: String,
        slotMin: Int,
        peeled: List<AzPeeledSlot>,
        rawUpper: Boolean,
        bestRef: Array<AzBestNominal?>,
    ) {
        if (peeled.isNotEmpty()) {
            val hit = lookupNominalStem(rem)
            if (hit != null) {
                val (row, isSoft) = hit
                val pen = if (row.pos == "propn" && !rawUpper) 18 else 0
                val sc = row.lemma.length * 10 - peeled.size - (if (isSoft) 2 else 0) - pen
                val prev = bestRef[0]
                if (prev == null || sc > prev.score) {
                    bestRef[0] = AzBestNominal(sc, row, isSoft, peeled)
                }
            }
        }
        if (peeled.size >= 5 || rem.length < 2) return
        if (slotMin <= 0) {
            dfsSimpleSlot(rem, AZ_SLOT_Q, "q", 1, peeled, rawUpper, bestRef)
        }
        if (slotMin <= 1) {
            dfsSimpleSlot(rem, AZ_SLOT_COP, "cop", 2, peeled, rawUpper, bestRef)
        }
        if (slotMin <= 2) {
            for (kr in AZ_SLOT_CASE) {
                if (rem.endsWith(kr.suffix) && rem.length - kr.suffix.length >= 2) {
                    val pre = rem.dropLast(kr.suffix.length)
                    if (azVowelOk(pre, kr.suffix)) {
                        val next = peeled + AzPeeledSlot(kr.suffix, kr.gloss, kr.code, kr.cardId)
                        dfsNominal(pre, 3, next, rawUpper, bestRef)
                    }
                }
            }
        }
        if (slotMin <= 3) {
            dfsSimpleSlot(rem, AZ_SLOT_POSS, "poss", 4, peeled, rawUpper, bestRef)
        }
        if (slotMin <= 4) {
            dfsSimpleSlot(rem, AZ_SLOT_PL, "pl", 5, peeled, rawUpper, bestRef)
        }
    }

    private fun dfsSimpleSlot(
        rem: String,
        rules: List<AzSlotRule>,
        code: String,
        nextSlot: Int,
        peeled: List<AzPeeledSlot>,
        rawUpper: Boolean,
        bestRef: Array<AzBestNominal?>,
    ) {
        for (r in rules) {
            if (rem.endsWith(r.suffix) && rem.length - r.suffix.length >= 2) {
                val pre = rem.dropLast(r.suffix.length)
                if (azVowelOk(pre, r.suffix)) {
                    val next = peeled + AzPeeledSlot(r.suffix, r.gloss, code, r.cardId)
                    dfsNominal(pre, nextSlot, next, rawUpper, bestRef)
                }
            }
        }
    }

    private fun analyzeWord(raw: String, nextNorm: String): UniversalEntry? {
        val norm = foldAz(raw)
        CLOSED_EXACT_AZ[norm]?.let {
            return buildClosedEntry(raw, norm, nextNorm, it)
        }
        val infl = azInfl(norm)
        val lex = azLex(norm)
        if (lex.isNotEmpty() && lex[0].pos in FUNC_LEX_POS && lex[0].freqRank <= 2000) {
            return buildDirectLexEntry(raw, norm, lex[0], emptyList())
        }
        if (lex.isNotEmpty() && foldAz(lex[0].lemma) == norm && norm !in SKIP_BASE_LEX) {
            val exc = if ('ə' in norm) listOf("az:schwa_orthography") else emptyList()
            return buildDirectLexEntry(raw, norm, lex[0], exc)
        }
        peelVerbAz(raw, norm)?.let {
            return it
        }
        if (infl.isNotEmpty()) return buildInflEntry(raw, norm, infl[0])
        peelNominalAz(raw, norm)?.let {
            return it
        }
        if (lex.isNotEmpty()) return buildDirectLexEntry(raw, norm, lex[0], emptyList())
        return analyzeFallbackAz(raw, norm, nextNorm)
    }

    private fun buildClosedEntry(
        raw: String,
        norm: String,
        nextNorm: String,
        spec: AzClosedSpec,
    ): UniversalEntry {
        var pos = spec.pos
        var gl = spec.gloss
        if (norm == "o" && nextNorm.isNotEmpty() && nextNorm !in O_NOT_DET_NEXT) {
            val lxN = azLex(nextNorm)
            if (lxN.isNotEmpty() && (lxN[0].pos == "noun" || lxN[0].pos == "adj")) {
                pos = "det"
                gl = "that"
            }
        }
        val cards = enrichCardsAz(cardsForIds(spec.cardIds), norm, pos)
        val unote = azLex(foldAz(spec.lemma)).firstOrNull()?.usageNotes.orEmpty()
        return buildAzEntry(
            surface = raw,
            lemma = spec.lemma,
            pos = pos,
            shortGloss = gl,
            senses = listOf(gl),
            cards = cards,
            subpos = spec.features["case"].orEmpty(),
            features = spec.features,
            meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
        )
    }

    private fun buildDirectLexEntry(
        raw: String,
        norm: String,
        b: GrammarLexRow,
        extraConcepts: List<String>,
    ): UniversalEntry =
        buildAzEntry(
            surface = raw,
            lemma = b.lemma,
            pos = b.pos,
            shortGloss = b.shortGloss,
            senses = splitSenses(b.senses),
            cards = enrichCardsAz(emptyList(), norm, b.pos),
            subpos = b.subpos,
            meta =
                V2NotesConcepts(
                    usageNotes = b.usageNotes,
                    extraNote = b.preferredNote,
                    extraConcepts = extraConcepts,
                ),
        )

    private fun buildInflEntry(raw: String, norm: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = azLex(foldAz(row.lemma))
        val b = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val fr = humanAzFeats(row.features)
        val cards = enrichCardsAz(cardsForIds(fr.cardIds), norm, row.pos)
        val short = b?.shortGloss ?: row.lemma
        val unote = b?.usageNotes.orEmpty()
        return buildAzEntry(
            surface = raw,
            lemma = row.lemma,
            pos = row.pos,
            shortGloss = short,
            senses = b?.let { splitSenses(it.senses) } ?: listOf(row.lemma),
            cards = cards,
            subpos = fr.label,
            features = fr.features,
            meta =
                V2NotesConcepts(
                    usageNotes = unote,
                    extraNote = unote,
                    extraConcepts = listOf("az:vowel_harmony_2_4"),
                ),
        )
    }

    private fun analyzeFallbackAz(raw: String, norm: String, nextNorm: String): UniversalEntry? {
        DIAL_MAP[norm]?.let {
            return analyzeWord(it, nextNorm)
        }
        val dNorm = normalizeDialectAz(norm)
        if (dNorm != norm) {
            (peelVerbAz(raw, dNorm) ?: peelNominalAz(raw, dNorm))?.let {
                return it
            }
        }
        ASC_MAP[norm]?.let {
            return analyzeWord(it, nextNorm)
        }
        if (raw.isNotEmpty() && (raw[0].isUpperCase() || raw[0] == 'İ')) {
            return buildPropnFallback(raw, norm)
        }
        if (AZ_WORD_RE.matches(norm) && norm.length >= 3) {
            return buildAzEntry(
                surface = raw,
                lemma = norm,
                pos = "noun",
                shortGloss = norm.take(18),
                senses = listOf("Azerbaijani term ($norm)"),
                cards = enrichCardsAz(emptyList(), norm, "noun"),
            )
        }
        return null
    }

    private fun normalizeDialectAz(norm: String): String {
        val hasDial =
            'x' in norm ||
                norm.startsWith("çek") ||
                norm.endsWith("ıran") ||
                norm.endsWith("irən") ||
                norm.endsWith("iriz") ||
                norm.endsWith("mürü")
        if (!hasDial) return norm
        var d = norm.replace("xlarını", "qlarını").replace("xlərini", "klərini")
        if (d.endsWith("acax")) d = d.dropLast(1) + "q"
        if (d.startsWith("çek")) d = "çək" + d.drop(3)
        when {
            d.endsWith("ıran") -> d = d.dropLast(2) + "am"
            d.endsWith("iriz") -> d = d.dropLast(2) + "ik"
            d.endsWith("mürü") -> d = d.dropLast(1)
        }
        return d
    }

    private fun buildPropnFallback(raw: String, norm: String): UniversalEntry {
        val baseP = raw.substringBefore('\'').substringBefore('’')
        for (kr in AZ_SLOT_CASE) {
            if (
                norm.length >= kr.suffix.length + 3 &&
                    norm.endsWith(kr.suffix) &&
                    kr.suffix in PROPN_CASE_SUFS &&
                    baseP.length > kr.suffix.length
            ) {
                val pStem = baseP.dropLast(kr.suffix.length)
                if (azVowelOk(foldAz(pStem), kr.suffix)) {
                    return buildAzEntry(
                        surface = raw,
                        lemma = pStem,
                        pos = "propn",
                        shortGloss = pStem.take(18),
                        senses = listOf("${kr.gloss} of $pStem"),
                        cards = cardsForIds(kr.cardId),
                        subpos = kr.code,
                        morphemes =
                            listOf(
                                MorphemePiece(pStem, pStem, "propn"),
                                MorphemePiece("-${kr.suffix}", kr.gloss, "case"),
                            ),
                        features = mapOf("case" to kr.code),
                    )
                }
            }
        }
        return buildAzEntry(
            surface = raw,
            lemma = baseP,
            pos = "propn",
            shortGloss = baseP.take(18),
            senses = listOf("proper noun ($baseP)"),
            cards = enrichCardsAz(emptyList(), norm, "propn"),
            subpos = "name",
        )
    }

    companion object {
        private val FALLBACK_CARDS =
            mapOf(
                "prep" to "az:postp:core",
                "conj" to "az:conj:core",
                "conj_sub" to "az:conj:core",
                "pron" to "az:pron:core",
                "det" to "az:pron:core",
                "adj" to "az:pos:adj",
                "adv" to "az:pos:adv",
                "part" to "az:pos:adv",
                "intj" to "az:pos:adv",
                "verb" to "az:tense:PROG",
                "aux" to "az:cop:pred",
                "noun" to "az:pos:noun",
                "propn" to "az:pos:noun",
                "num" to "az:pos:noun",
            )
        private val CAUSATIVE_SUFS =
            listOf("durt", "dürt", "dırt", "dirt", "dır", "dir", "dur", "dür", "t")
        private val INF_SUFS = listOf("mək", "maq")
        private val NOMINAL_POS = setOf("noun", "adj", "pron", "num", "adv", "propn")
        private val CASE_CODES = setOf("loc", "abl", "dat", "acc", "gen", "ins")
        private val FUNC_LEX_POS =
            setOf("prep", "conj", "conj_sub", "pron", "det", "part", "adv", "intj")
        private val SKIP_BASE_LEX = setOf("verdi", "yatmış")
        private val O_NOT_DET_NEXT = setOf("da", "də", "ki", "isə")
        private val DIAL_MAP =
            mapOf(
                "yaxçı" to "yaxşı",
                "əlkol" to "alkol",
                "düktür" to "doktor",
                "siqar" to "siqaret",
                "abisi" to "qardaşı",
            )
        private val ASC_MAP =
            mapOf(
                "necesen" to "necəsən",
                "necesiniz" to "necəsiniz",
                "yaxsi" to "yaxşı",
                "cox" to "çox",
                "sag" to "sağ",
            )
        private val PROPN_CASE_SUFS =
            setOf(
                "nın",
                "nin",
                "nun",
                "nün",
                "ın",
                "in",
                "un",
                "ün",
                "dan",
                "dən",
                "da",
                "də",
                "ya",
                "yə",
                "a",
                "ə",
                "nı",
                "ni",
                "nu",
                "nü",
            )
    }
}
