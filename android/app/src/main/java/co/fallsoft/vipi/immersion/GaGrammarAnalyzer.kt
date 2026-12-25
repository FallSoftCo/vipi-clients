package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.GaGrammarRules.CLOSED_EXACT_GA
import co.fallsoft.vipi.immersion.GaGrammarRules.GA_ATTRIBUTION
import co.fallsoft.vipi.immersion.GaGrammarRules.GA_ECL_TRIGGERS
import co.fallsoft.vipi.immersion.GaGrammarRules.GA_LEN_TRIGGERS
import co.fallsoft.vipi.immersion.GaGrammarRules.GA_PREP_PRONS
import co.fallsoft.vipi.immersion.GaGrammarRules.GA_VERB_SUFFIX_RULES
import co.fallsoft.vipi.immersion.GaGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.GaGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.GaGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.GaGrammarRules.TOKEN_RE_GA
import co.fallsoft.vipi.immersion.GaGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.GaGrammarRules.foldGa
import co.fallsoft.vipi.immersion.GaGrammarRules.humanGaFeats
import co.fallsoft.vipi.immersion.GaGrammarRules.isMixedCaseEclipsis
import co.fallsoft.vipi.immersion.GaGrammarRules.unmutateCandidatesGa
import java.io.File
import java.util.Locale

/** Offline Irish (`ga`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class GaGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = GA_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("ga", dbFile))

    private fun gaLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun gaInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 20)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_GA) { v, st, en ->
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "ga:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevLow =
                        if (wo > 0) {
                            rawPieces[wIdxs[wo - 1]].raw.replace('’', '\'').lowercase(Locale.ROOT)
                        } else ""
                    val nextLow =
                        if (wo + 1 < wIdxs.size) {
                            rawPieces[wIdxs[wo + 1]].raw.replace('’', '\'').lowercase(Locale.ROOT)
                        } else ""
                    val rm = support.regMarkers[foldGa(piece.raw)]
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
        val rawJoined = foldGa(collapseWhitespace(text))
        val tokJoined = wordIdxs.joinToString(" ") { foldGa(tokens[it].raw) }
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
                cards = cardsForIds("ga:pos:adv"),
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
        pos: String,
        mut: String = "",
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        when (mut) {
            "lenition" -> push("ga:mut:lenition", front = true)
            "eclipsis" -> push("ga:mut:eclipsis", front = true)
        }
        if (out.isNotEmpty()) return out
        val fb =
            when (pos) {
                "prep" -> "ga:prep:core"
                "conj",
                "conj_sub" -> "ga:conj:core"
                "pron" -> "ga:pron:core"
                "det" -> "ga:det:article"
                "adj" -> "ga:pos:adj"
                "adv",
                "part",
                "intj" -> "ga:pos:adv"
                "verb" -> "ga:tense:PRS"
                "aux" -> "ga:verb:copula_is"
                else -> "ga:pos:noun"
            }
        push(fb)
        return out
    }

    private fun isMutationStubGloss(gloss: String): Boolean {
        val gl = gloss.lowercase(Locale.ROOT)
        return gl.startsWith("lenited ") || gl.startsWith("eclipsed ") || gl.startsWith("mutated ")
    }

    private fun mutationTitle(mtype: String): String =
        when (mtype) {
            "lenition" -> "Lenition (séimhiú)"
            "eclipsis" -> "Eclipsis (urú)"
            else -> "Prothesis"
        }

    private fun mutationConcepts(mtype: String): List<String> =
        when (mtype) {
            "lenition" -> listOf("ga:lenition_seimhiu")
            "eclipsis" -> listOf("ga:eclipsis_uru")
            else -> emptyList()
        }

    private fun tryReverseMutation(raw: String, prevLow: String): UniversalEntry? {
        if (raw.length > 64) return null
        val cands = unmutateCandidatesGa(raw, prevLow)
        val hasMixedEcl = isMixedCaseEclipsis(raw)
        for (c in cands) {
            val radNorm = foldGa(c.radicalLow)
            val lex =
                gaLex(radNorm).filter {
                    it.pos in MUTABLE_POS && !isMutationStubGloss(it.shortGloss)
                }
            if (lex.isEmpty()) {
                tryReverseMutationInflOrPropn(raw, prevLow, hasMixedEcl, radNorm, c)?.let {
                    return it
                }
                continue
            }
            return buildReverseMutationLexEntry(raw, prevLow, hasMixedEcl, lex[0], c)
        }
        return null
    }

    private fun tryReverseMutationInflOrPropn(
        raw: String,
        prevLow: String,
        hasMixedEcl: Boolean,
        radNorm: String,
        cand: GaMutationCand,
    ): UniversalEntry? {
        val infl = gaInfl(radNorm).filter { it.pos in MUTABLE_POS }
        if (infl.isNotEmpty()) {
            val row = infl[0]
            val lemAll = gaLex(foldGa(row.lemma))
            val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
            val fr = humanGaFeats(row.features)
            val fDict = LinkedHashMap(fr.features)
            val fCards = fr.cardIds.toMutableList()
            fDict["mutation"] = cand.mutType
            fDict["mut_rule"] = cand.rule
            if (
                prevLow == "a" &&
                    cand.mutType == "lenition" &&
                    (row.pos == "noun" || row.pos == "propn")
            ) {
                fDict["case"] = "voc"
                fCards += "ga:case:VOC"
            }
            val cards = enrichCards(cardsForIds(fCards), row.pos, mut = cand.mutType)
            val short = base?.shortGloss ?: row.lemma
            val mTitle = mutationTitle(cand.mutType)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = row.lemma,
                    pos = row.pos,
                    shortGloss = short,
                    senses = listOf("$mTitle (${cand.rule}) of ${row.lemma} ($short)"),
                    cards = cards,
                    subpos = "${cand.mutType} (${cand.rule})",
                    morphemes =
                        listOf(MorphemePiece(raw, "$short ← ${row.lemma} (${cand.rule})", row.pos)),
                    features = fDict,
                    meta =
                        V2NotesConcepts(
                            usageNotes = base?.usageNotes.orEmpty(),
                            extraNote =
                                "Irish $mTitle: radical “${row.lemma}” mutates (${cand.rule}) → “$raw”.",
                            extraConcepts = mutationConcepts(cand.mutType),
                        ),
                )
            )
        }
        if (hasMixedEcl && cand.mutType == "eclipsis") {
            val propLem =
                if (!raw.lowercase(Locale.ROOT).startsWith("bhf")) raw.substring(1)
                else "F" + raw.substring(3)
            val prefLen = raw.length - propLem.length
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = propLem,
                    pos = "propn",
                    shortGloss = propLem.take(18),
                    senses = listOf("Eclipsis (urú, ${cand.rule}) of proper name $propLem"),
                    cards = enrichCards(cardsForIds("ga:mut:eclipsis"), "propn", mut = "eclipsis"),
                    subpos = "eclipsis (${cand.rule})",
                    morphemes =
                        listOf(
                            MorphemePiece(raw.substring(0, prefLen), "urú", "prefix"),
                            MorphemePiece(propLem, propLem, "propn"),
                        ),
                    features = mapOf("mutation" to "eclipsis", "mut_rule" to cand.rule),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Irish Eclipsis (urú): “$propLem” takes lowercase prefix (${cand.rule}) → “$raw”.",
                            extraConcepts = listOf("ga:eclipsis_uru"),
                        ),
                )
            )
        }
        return null
    }

    private fun buildReverseMutationLexEntry(
        raw: String,
        prevLow: String,
        hasMixedEcl: Boolean,
        b: GrammarLexRow,
        cand: GaMutationCand,
    ): UniversalEntry {
        val pos = b.pos
        var lem = b.lemma
        if (hasMixedEcl && cand.mutType == "eclipsis" && raw[1].isUpperCase()) {
            lem = if (raw.length > 2) raw.substring(1) else capitalizeFirst(b.lemma)
            if (b.pos == "noun" && raw.substring(1).lowercase(Locale.ROOT) == "baile") {
                lem = "Baile"
            }
        }
        val fDict = linkedMapOf("mutation" to cand.mutType, "mut_rule" to cand.rule)
        val fCards = mutableListOf<String>()
        if (pos == "verb" && cand.mutType == "lenition" && prevLow !in PAST_LEN_SKIP_PREVS) {
            fDict["tense"] = "past"
            fCards += "ga:tense:PST"
        }
        if (prevLow == "a" && cand.mutType == "lenition" && (pos == "noun" || pos == "propn")) {
            fDict["case"] = "voc"
            fCards += "ga:case:VOC"
        }
        val cards = enrichCards(cardsForIds(fCards), pos, mut = cand.mutType)
        val mTitle = mutationTitle(cand.mutType)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = lem,
                pos = pos,
                shortGloss = b.shortGloss,
                senses = listOf("$mTitle (${cand.rule}) of $lem (${b.shortGloss})"),
                cards = cards,
                subpos = "${cand.mutType} (${cand.rule})",
                morphemes =
                    listOf(MorphemePiece(raw, "${b.shortGloss} ← $lem (${cand.rule})", pos)),
                features = fDict,
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote =
                            "Irish $mTitle: radical “$lem” mutates (${cand.rule}) → “$raw”.",
                        extraConcepts = mutationConcepts(cand.mutType),
                    ),
            )
        )
    }

    private fun analyzeWord(raw: String, prevLow: String, nextLow: String): UniversalEntry? {
        val low = raw.replace('’', '\'').lowercase(Locale.ROOT)
        val norm = foldGa(raw)

        analyzePrepPron(raw, low)?.let {
            return it
        }
        analyzeClosed(raw, low, norm, prevLow, nextLow)?.let {
            return it
        }
        val trigMut =
            isMixedCaseEclipsis(raw) ||
                CTX_MUT_PREFS.any { low.startsWith(it) } ||
                (prevLow in GA_LEN_TRIGGERS &&
                    low.length >= 2 &&
                    low.substring(0, 2) in LEN_DIGRAPHS)
        if (trigMut) {
            tryReverseMutation(raw, prevLow)?.let {
                return it
            }
        }
        analyzeLexOrInfl(raw, low, norm, prevLow)?.let {
            return it
        }
        tryReverseMutation(raw, prevLow)?.let {
            return it
        }
        tryProductiveVerb(raw, norm)?.let {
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
                    cards = cardsForIds("ga:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun analyzePrepPron(raw: String, low: String): UniversalEntry? {
        val spec = GA_PREP_PRONS[low] ?: return null
        val cards = enrichCards(cardsForIds("ga:prep:pron"), "prep")
        val lRows = gaLex(foldGa(low)).ifEmpty { gaLex(foldGa(spec.basePrep)) }
        val unote = lRows.firstOrNull()?.usageNotes.orEmpty()
        val feats = LinkedHashMap(spec.features)
        feats["prep_pron"] = "yes"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = spec.basePrep,
                pos = "prep",
                shortGloss = spec.gloss,
                senses = listOf("fused prepositional pronoun ${spec.basePrep} (${spec.gloss})"),
                cards = cards,
                subpos = "prep. pron.",
                morphemes = listOf(MorphemePiece(raw, "${spec.basePrep} + ${spec.gloss}", "prep")),
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote =
                            "Irish fused prepositional pronoun from “${spec.basePrep}” (${spec.gloss}).",
                        extraConcepts = listOf("ga:prepositional_pronouns"),
                    ),
            )
        )
    }

    private fun analyzeClosed(
        raw: String,
        low: String,
        norm: String,
        prevLow: String,
        nextLow: String,
    ): UniversalEntry? {
        val key =
            if (low in CLOSED_EXACT_GA) low else if (norm in CLOSED_EXACT_GA) norm else return null
        val spec = CLOSED_EXACT_GA[key]!!
        var rp = spec.pos
        val rlem = spec.lemma
        var rgl = spec.gloss
        var feats = LinkedHashMap(spec.features)
        var cids = spec.cardIds
        when {
            key == "an" && nextLow in AN_Q_NEXTS -> {
                rp = "part"
                rgl = "question particle (+urú)"
                feats = linkedMapOf("mood" to "int")
                cids = listOf("ga:part:q_neg", "ga:mut:eclipsis")
            }
            key == "do" && prevLow in DO_POSS_PREVS && nextLow.isNotEmpty() -> {
                rp = "det"
                rgl = "your (+ séimhiú)"
                cids = listOf("ga:mut:lenition", "ga:pron:core")
            }
            key == "a" && nextLow.length >= 2 && nextLow.substring(0, 2) in LEN_DIGRAPHS -> {
                rgl = "vocative / possessive (+len.)"
                cids = listOf("ga:case:VOC", "ga:mut:lenition")
            }
        }
        val cards = enrichCards(cardsForIds(cids), rp, mut = feats["mutation"].orEmpty())
        val lRows = gaLex(foldGa(key)).ifEmpty { gaLex(foldGa(rlem)) }
        val unote = lRows.firstOrNull()?.usageNotes.orEmpty()
        val exC =
            when {
                rlem == "is" || rlem == "bí" -> listOf("ga:copula_is_vs_ta")
                key == "bhfuil" -> listOf("ga:eclipsis_uru")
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
                subpos = feats["tense"].orEmpty().ifEmpty { feats["mutation"].orEmpty() },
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

    private fun analyzeLexOrInfl(
        raw: String,
        low: String,
        norm: String,
        prevLow: String,
    ): UniversalEntry? {
        if (norm.length > 80) return null
        val lex = gaLex(norm)
        val infl = gaInfl(norm)
        val cleanLex = lex.filter { !isMutationStubGloss(it.shortGloss) }
        val exactLex = cleanLex.filter { it.surf.lowercase(Locale.ROOT) == low }
        val bestLex = exactLex.firstOrNull() ?: cleanLex.firstOrNull()
        val exactInfl = infl.filter { it.surf.lowercase(Locale.ROOT) == low }
        val inflPool = exactInfl.ifEmpty { infl }
        val bestInfl =
            inflPool
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        {
                            when {
                                "ECL" in it.features && prevLow in GA_ECL_TRIGGERS -> 0
                                "LEN" in it.features && prevLow in GA_LEN_TRIGGERS -> 0
                                else -> 1
                            }
                        },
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
        val infLow = bestInfl.surf.lowercase(Locale.ROOT)
        val lexLow = bestLex.surf.lowercase(Locale.ROOT)
        if (infLow == low && lexLow != low) return true
        if (infLow != bestInfl.lemma.lowercase(Locale.ROOT) && bestLex.pos !in CLOSED_POS) {
            return INFL_MARKERS.any { it in bestInfl.features }
        }
        return false
    }

    private fun buildInflEntry(raw: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = gaLex(foldGa(row.lemma))
        val base = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val fr = humanGaFeats(row.features)
        val mut = fr.features["mutation"].orEmpty()
        val cards = enrichCards(cardsForIds(fr.cardIds), row.pos, mut = mut)
        val short = base?.shortGloss ?: row.lemma
        val senses = if (base != null) splitSenses(base.senses) else listOf(row.lemma)
        val unote = base?.usageNotes.orEmpty()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                subpos = fr.label,
                features = fr.features,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = mutationConcepts(mut),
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
            val fr = humanGaFeats(bestInfl.features)
            fDict = fr.features
            fCardIds = fr.cardIds
            fSubpos = fr.label
        }
        val cards = enrichCards(cardsForIds(fCardIds), row.pos, mut = fDict["mutation"].orEmpty())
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
                meta = V2NotesConcepts(usageNotes = row.usageNotes, extraNote = row.preferredNote),
            )
        )
    }

    private fun tryProductiveVerb(raw: String, norm: String): UniversalEntry? {
        if (norm.length > 64) return null
        for (rule in GA_VERB_SUFFIX_RULES) {
            if (!norm.endsWith(rule.suffix) || norm.length <= rule.suffix.length + 2) continue
            val st = norm.dropLast(rule.suffix.length)
            for (c in listOf(st, st + "igh", st + "aigh")) {
                val b = gaLex(c).firstOrNull { it.pos == "verb" } ?: continue
                val tense = rule.features["tense"].orEmpty()
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = listOf("$tense of ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds(rule.cardId, "ga:phon:broad_slender"),
                        subpos = tense,
                        features = rule.features,
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val MUTABLE_POS = setOf("noun", "adj", "verb", "propn")
        private val CLOSED_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val PAST_LEN_SKIP_PREVS = setOf("ní", "ar", "níor", "má", "ba", "a")
        private val CTX_MUT_PREFS =
            listOf("d'", "m'", "b'", "n-", "t-", "bhf", "mb", "gc", "nd", "bp", "dt")
        private val LEN_DIGRAPHS = setOf("bh", "ch", "dh", "fh", "gh", "mh", "ph", "sh", "th")
        private val AN_Q_NEXTS =
            setOf(
                "bhfuil",
                "raibh",
                "dtuigeann",
                "bhfeiceann",
                "gcloiseann",
                "mbeidh",
                "ndéanann",
                "gcaitheann",
                "bhfaigheann",
            )
        private val DO_POSS_PREVS = setOf("le", "faoi", "ar", "i", "de", "ó")
        private val INFL_MARKERS =
            listOf("LEN", "ECL", "PST", "FUT", "COND", "SBJV", "GEN", "VOC", "PL")
    }
}
