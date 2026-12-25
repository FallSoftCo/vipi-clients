package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.HuGrammarRules.CLOSED_HU
import co.fallsoft.vipi.immersion.HuGrammarRules.HU_CASE_SUFS
import co.fallsoft.vipi.immersion.HuGrammarRules.HU_COVERBS
import co.fallsoft.vipi.immersion.HuGrammarRules.HU_POSS_PL_SUFS
import co.fallsoft.vipi.immersion.HuGrammarRules.HU_VERB_ENDINGS
import co.fallsoft.vipi.immersion.HuGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.HuGrammarRules.TOKEN_RE_HU
import co.fallsoft.vipi.immersion.HuGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.HuGrammarRules.foldHu
import co.fallsoft.vipi.immersion.HuGrammarRules.harmonyHu
import co.fallsoft.vipi.immersion.HuGrammarRules.humanHuFeats
import co.fallsoft.vipi.immersion.HuGrammarRules.peelAssimilatedValVaHu
import co.fallsoft.vipi.immersion.HuGrammarRules.stemVariantsHu
import co.fallsoft.vipi.immersion.HuGrammarRules.vowelHarmonyOkHu
import java.io.File
import java.util.Locale

private data class HuCaseStep(
    val rem: String,
    val csuf: String,
    val ccode: String,
    val cgl: String,
    val ccid: String,
)

/** Offline Hungarian (`hu`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class HuGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("hu", dbFile))

    private fun huLex(norm: String): List<GrammarLexRow> = queryLexWave5(norm)

    private fun huInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 14)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_HU) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        v.isNotEmpty() && v[0].isDigit() && v.none(Char::isLetter) -> "num_tok"
                        v.any(Char::isLetter) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for (piece in rawPieces) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "hu:pos:adj_num")
                else -> {
                    val norm = foldHu(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim = analyzeWord(piece.raw)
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

        val folded = foldHu(text)
        val phrases = matchPhrases(tokJoined = "", rawJoined = folded, rawSubstringMatch = true)
        val wToks = tokens.filter { it.kind == "word" && it.primary != null }
        val constructions = detectConstructions(wToks)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCards(cards: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (cards.isNotEmpty()) return cards
        val cid = FALLBACK_CARDS[pos] ?: "hu:pos:noun"
        support.cards[cid]?.let {
            return listOf(it)
        }
        return support.cards.values.take(1)
    }

    private fun prim(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cardIds: List<String>,
        reading: String = "",
        subpos: String = "",
        morphemes: List<MorphemePiece>? = null,
        features: Map<String, String> = emptyMap(),
        meta: V2NotesConcepts = V2NotesConcepts(),
    ): UniversalEntry {
        val resolvedCards = enrichCards(cardsForIds(cardIds), pos)
        val effMeta =
            if (meta.extraNote.isEmpty() && meta.usageNotes.isNotEmpty()) {
                meta.copy(extraNote = meta.usageNotes)
            } else {
                meta
            }
        return buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = senses.take(3).ifEmpty { listOf(shortGloss) },
                cards = resolvedCards,
                reading = reading,
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                paradigm =
                    if (pos == "verb" || pos == "aux") mapOf("dict" to lemma) else emptyMap(),
                meta = effMeta,
            )
        )
    }

    private fun lookupCoreHu(raw: String, norm: String): UniversalEntry? {
        CLOSED_HU[norm]?.let { cl ->
            val un = firstUsageNote(huLex(cl.lemma)).ifEmpty { firstUsageNote(huLex(norm)) }
            return prim(
                surface = raw,
                lemma = cl.lemma,
                pos = cl.pos,
                shortGloss = cl.shortGloss,
                senses = listOf(cl.shortGloss),
                cardIds = listOf(cl.cardId),
                meta = V2NotesConcepts(usageNotes = un),
            )
        }
        val lex = huLex(norm)
        val infl = huInfl(norm)
        if (lex.isNotEmpty() && shouldPreferLexHu(norm, lex, infl)) {
            val b = lex[0]
            val cids =
                if (
                    b.pos == "verb" &&
                        HU_COVERBS.any { norm.startsWith(it) && norm.length > it.length + 1 }
                ) {
                    listOf("hu:v:coverb")
                } else emptyList()
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = cids,
                reading = b.reading,
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        if (infl.isNotEmpty()) return buildInflEntryHu(raw, norm, infl)
        if (lex.isNotEmpty()) {
            val b = lex[0]
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = emptyList(),
                reading = b.reading,
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        return null
    }

    private fun shouldPreferLexHu(
        norm: String,
        lex: List<GrammarLexRow>,
        infl: List<GrammarInflRow>,
    ): Boolean {
        if (infl.isEmpty()) return true
        if (lex[0].shortGloss.lowercase(Locale.ROOT).startsWith("synonym of ")) return false
        var minLemRk = 999_999
        for (ir in infl) {
            val rk = huLex(foldHu(ir.lemma)).minOfOrNull { it.freqRank } ?: 999_999
            if (rk < minLemRk) minLemRk = rk
        }
        return lex[0].freqRank <= minLemRk && !norm.endsWith("lak") && !norm.endsWith("lek")
    }

    private fun buildInflEntryHu(
        raw: String,
        norm: String,
        infl: List<GrammarInflRow>,
    ): UniversalEntry {
        val best =
            infl.minWithOrNull(compareBy({ if (it.pos == "verb") 0 else 1 }, { it.lemma.length }))
                ?: infl[0]
        val lemAll = huLex(foldHu(best.lemma))
        val base = lemAll.firstOrNull { it.pos == best.pos } ?: lemAll.firstOrNull()
        val fr = humanHuFeats(best.features)
        val fd = LinkedHashMap(fr.features)
        val fcids = fr.cardIds.toMutableList()
        if (
            best.pos == "verb" &&
                (norm.endsWith("lak") || norm.endsWith("lek")) &&
                "1" in best.features
        ) {
            fd["conj"] = "2obj"
            if ("hu:v:indef_vs_def" !in fcids) fcids += "hu:v:indef_vs_def"
        }
        val foldedLem = foldHu(best.lemma)
        if (
            best.pos == "verb" &&
                HU_COVERBS.any { foldedLem.startsWith(it) && best.lemma.length > it.length + 1 }
        ) {
            fcids += "hu:v:coverb"
        }
        val short = base?.shortGloss ?: best.lemma
        val morphLabel = if (fr.label.isNotEmpty()) "$short (${fr.label})" else short
        val reading = if (base != null && foldHu(base.surf) == norm) base.reading else ""
        return prim(
            surface = raw,
            lemma = best.lemma,
            pos = best.pos,
            shortGloss = short,
            senses = base?.let { splitSenses(it.senses) } ?: listOf(best.lemma),
            cardIds = fcids,
            reading = reading,
            subpos = fr.label,
            morphemes = listOf(MorphemePiece(raw, morphLabel, best.pos)),
            features = fd,
            meta =
                V2NotesConcepts(
                    usageNotes = base?.usageNotes.orEmpty(),
                    extraConcepts = if ("case" in fd) listOf("hu:cases_18") else emptyList(),
                ),
        )
    }

    private fun buildCaseStepsHu(norm: String): List<HuCaseStep> {
        val steps = mutableListOf<HuCaseStep>()
        peelAssimilatedValVaHu(norm)?.let { assim ->
            val code = if (assim.surfSuf.endsWith("l")) "ins" else "tra"
            steps += HuCaseStep(assim.stem, assim.surfSuf, code, assim.gloss, assim.cardId)
        }
        for (rule in HU_CASE_SUFS) {
            if (norm.endsWith(rule.suffix) && norm.length - rule.suffix.length >= 2) {
                val rem = norm.dropLast(rule.suffix.length)
                if (vowelHarmonyOkHu(rem, rule.suffix)) {
                    steps += HuCaseStep(rem, rule.suffix, rule.code, rule.gloss, rule.cardId)
                }
            }
        }
        steps += HuCaseStep(norm, "", "", "", "")
        return steps
    }

    private fun peelNominalHu(raw: String, norm: String): UniversalEntry? {
        for (step in buildCaseStepsHu(norm)) {
            matchPossPlStackHu(raw, step)?.let {
                return it
            }
            if (step.csuf.isNotEmpty()) {
                matchDirectCaseStemHu(raw, step)?.let {
                    return it
                }
            }
        }
        return null
    }

    private fun matchPossPlStackHu(raw: String, step: HuCaseStep): UniversalEntry? {
        for (pr in HU_POSS_PL_SUFS) {
            if (!step.rem.endsWith(pr.suffix) || step.rem.length - pr.suffix.length < 2) continue
            val stRaw = step.rem.dropLast(pr.suffix.length)
            if (!vowelHarmonyOkHu(stRaw, pr.suffix)) continue
            for (stCand in stemVariantsHu(stRaw)) {
                val b = huLex(stCand).firstOrNull { it.pos in POSS_NOMINAL_POS } ?: continue
                val morphs =
                    mutableListOf(
                        MorphemePiece(stRaw, b.shortGloss, b.pos),
                        MorphemePiece(pr.suffix, pr.gloss, "poss/pl"),
                    )
                val cids = mutableListOf(pr.cardId)
                val feats = LinkedHashMap<String, String>()
                feats["harmony"] = harmonyHu(stCand)
                if ("plural" in pr.gloss || "~s" in pr.gloss) feats["num"] = "pl"
                else feats["poss"] = "yes"
                if (step.csuf.isNotEmpty()) {
                    morphs += MorphemePiece(step.csuf, step.cgl, "case")
                    cids += step.ccid
                    feats["case"] = step.ccode
                }
                val exc = mutableListOf("hu:possessive_stack", "hu:vowel_harmony_3way")
                if (step.csuf.isNotEmpty()) exc += "hu:cases_18"
                val caseNote = if (step.csuf.isNotEmpty()) " + -${step.csuf}" else ""
                return prim(
                    surface = raw,
                    lemma = b.lemma,
                    pos = b.pos,
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses),
                    cardIds = cids,
                    reading = b.reading,
                    subpos = "${pr.gloss} ${step.ccode}".trim(),
                    morphemes = morphs,
                    features = feats,
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote = "${b.lemma} + -${pr.suffix}$caseNote",
                            extraConcepts = exc,
                        ),
                )
            }
        }
        return null
    }

    private fun matchDirectCaseStemHu(raw: String, step: HuCaseStep): UniversalEntry? {
        for (stCand in stemVariantsHu(step.rem)) {
            val b = huLex(stCand).firstOrNull { it.pos in DIRECT_NOMINAL_POS } ?: continue
            val harm = harmonyHu(stCand)
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = listOf(step.ccid),
                reading = b.reading,
                subpos = step.ccode,
                morphemes =
                    listOf(
                        MorphemePiece(step.rem, b.shortGloss, b.pos),
                        MorphemePiece(step.csuf, step.cgl, "case"),
                    ),
                features = mapOf("case" to step.ccode, "harmony" to harm),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = "${b.lemma} + -${step.csuf} (${step.cgl}, $harm harmony)",
                        extraConcepts = listOf("hu:cases_18", "hu:vowel_harmony_3way"),
                    ),
            )
        }
        return null
    }

    private fun peelCoverbAndVerbHu(raw: String, norm: String): UniversalEntry? {
        val prefixes = mutableListOf("")
        for (cv in HU_COVERBS) {
            if (norm.startsWith(cv) && norm.length - cv.length >= 3) prefixes.add(0, cv)
        }
        for (cv in prefixes) {
            val body = norm.substring(cv.length)
            if (cv.isNotEmpty()) {
                matchCoverbCoreHu(raw, cv, body)?.let {
                    return it
                }
            }
            matchVerbEndingsHu(raw, cv, body)?.let {
                return it
            }
        }
        return null
    }

    private fun matchCoverbCoreHu(raw: String, cv: String, body: String): UniversalEntry? {
        val bhit = lookupCoreHu(body, body) ?: return null
        if (bhit.pos != "verb" && bhit.pos != "aux") return null
        val fullLem = cv + bhit.lemma
        val fullLex = huLex(foldHu(fullLem)).firstOrNull { it.pos == "verb" }
        val short = fullLex?.shortGloss ?: "$cv-${bhit.shortGloss}".take(22)
        val senses = fullLex?.let { splitSenses(it.senses) } ?: listOf("$cv- (${bhit.shortGloss})")
        val cids = listOf("hu:v:coverb") + bhit.cards.map { it.cardId }
        val morphs = listOf(MorphemePiece(cv, "coverb", "prefix")) + bhit.morphemes
        return prim(
            surface = raw,
            lemma = fullLem,
            pos = "verb",
            shortGloss = short,
            senses = senses,
            cardIds = cids,
            subpos = bhit.subpos,
            morphemes = morphs,
            features = bhit.features,
            meta =
                V2NotesConcepts(
                    extraNote = "Coverb $cv- + ${bhit.lemma}",
                    extraConcepts = listOf("hu:coverbs_igekotok"),
                ),
        )
    }

    private fun matchVerbEndingsHu(raw: String, cv: String, body: String): UniversalEntry? {
        for (rule in HU_VERB_ENDINGS) {
            if (!body.endsWith(rule.suffix) || body.length - rule.suffix.length < 2) continue
            val vstem = body.dropLast(rule.suffix.length)
            if (!vowelHarmonyOkHu(vstem, rule.suffix)) continue
            for (candV in listOf(vstem, vstem + "ik")) {
                val b =
                    huLex(cv + candV).firstOrNull { it.pos == "verb" }
                        ?: (if (cv.isNotEmpty()) huLex(candV).firstOrNull { it.pos == "verb" }
                        else null)
                        ?: continue
                val lemOut =
                    if (cv.isNotEmpty() && !b.lemma.startsWith(cv)) cv + b.lemma else b.lemma
                val morphs = mutableListOf<MorphemePiece>()
                if (cv.isNotEmpty()) morphs += MorphemePiece(cv, "coverb", "prefix")
                morphs += MorphemePiece(vstem, b.shortGloss, "stem")
                morphs += MorphemePiece(rule.suffix, rule.gloss, "suffix")
                val cids =
                    if (cv.isNotEmpty()) listOf("hu:v:coverb", rule.cardId) else listOf(rule.cardId)
                val exc = mutableListOf("hu:def_vs_indef_conj", "hu:vowel_harmony_3way")
                if (cv.isNotEmpty()) exc += "hu:coverbs_igekotok"
                return prim(
                    surface = raw,
                    lemma = lemOut,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses),
                    cardIds = cids,
                    subpos = rule.gloss,
                    morphemes = morphs,
                    features = LinkedHashMap(rule.features),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote = "$lemOut (${rule.gloss})",
                            extraConcepts = exc,
                        ),
                )
            }
        }
        return null
    }

    private fun analyzeWord(raw: String): UniversalEntry? {
        val norm = foldHu(raw)
        if (norm.endsWith("-e") && norm.length >= 4) {
            val baseR = raw.dropLast(2)
            analyzeWord(baseR)?.let { bhit ->
                return bhit.copy(
                    surface = raw,
                    morphemes = bhit.morphemes + MorphemePiece("-e", "whether / Q?", "clitic"),
                    features = bhit.features + ("q" to "yes"),
                )
            }
        }
        lookupCoreHu(raw, norm)?.let {
            return it
        }
        if (norm.startsWith("leg") && norm.length >= 6 && "bb" in norm) {
            val inner = norm.substring(3)
            val ihit = lookupCoreHu(inner, inner)
            if (ihit != null && ihit.pos == "adj") {
                return ihit.copy(
                    surface = raw,
                    subpos = "superlative (leg-…-bb)",
                    morphemes =
                        listOf(
                            MorphemePiece("leg", "most", "prefix"),
                            MorphemePiece(inner, ihit.shortGloss, "adj"),
                        ),
                )
            }
        }
        peelCoverbAndVerbHu(raw, norm)?.let {
            return it
        }
        peelNominalHu(raw, norm)?.let {
            return it
        }
        if (raw.any(Char::isDigit)) {
            return prim(
                raw,
                raw,
                "num",
                raw,
                listOf("number $raw"),
                listOf("hu:pos:adj_num"),
                subpos = "digits",
            )
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return prim(
                raw,
                raw,
                "propn",
                raw,
                listOf("proper noun ($raw)"),
                listOf("hu:pos:noun"),
                subpos = "name",
            )
        }
        return null
    }

    companion object {
        private val FALLBACK_CARDS =
            mapOf(
                "noun" to "hu:pos:noun",
                "propn" to "hu:pos:noun",
                "adj" to "hu:pos:adj_num",
                "num" to "hu:pos:adj_num",
                "verb" to "hu:v:indef_vs_def",
                "aux" to "hu:v:inf_van",
                "pron" to "hu:pos:det_pron",
                "det" to "hu:pos:det_pron",
                "prep" to "hu:pos:postp",
                "conj" to "hu:pos:conj_adv",
                "conj_sub" to "hu:pos:conj_adv",
                "adv" to "hu:pos:conj_adv",
                "part" to "hu:pos:conj_adv",
                "intj" to "hu:pos:conj_adv",
            )
        private val POSS_NOMINAL_POS = setOf("noun", "propn", "adj", "num")
        private val DIRECT_NOMINAL_POS = setOf("noun", "propn", "adj", "pron", "num")
    }
}
