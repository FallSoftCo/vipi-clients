package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.PtGrammarRules.ACCENT_STRICT_REGISTERS
import co.fallsoft.vipi.immersion.PtGrammarRules.AUX_LEMMAS
import co.fallsoft.vipi.immersion.PtGrammarRules.A_PREP_NEXT
import co.fallsoft.vipi.immersion.PtGrammarRules.A_PREP_PREV
import co.fallsoft.vipi.immersion.PtGrammarRules.BR_PROCLISIS_CLITICS
import co.fallsoft.vipi.immersion.PtGrammarRules.BR_PROCLISIS_PREV
import co.fallsoft.vipi.immersion.PtGrammarRules.CLAUSE_BREAK_CHARS
import co.fallsoft.vipi.immersion.PtGrammarRules.CLITIC_GLOSS
import co.fallsoft.vipi.immersion.PtGrammarRules.CLOSED_LEX_POS
import co.fallsoft.vipi.immersion.PtGrammarRules.CLOSED_STATIC
import co.fallsoft.vipi.immersion.PtGrammarRules.CLOSED_TENSE_CARD_TAGS
import co.fallsoft.vipi.immersion.PtGrammarRules.COLLOQ_PT
import co.fallsoft.vipi.immersion.PtGrammarRules.COMO_PREP_PREV
import co.fallsoft.vipi.immersion.PtGrammarRules.CONTR_PT
import co.fallsoft.vipi.immersion.PtGrammarRules.ClosedSpec
import co.fallsoft.vipi.immersion.PtGrammarRules.DET_PREV
import co.fallsoft.vipi.immersion.PtGrammarRules.DIM_BASE_POS
import co.fallsoft.vipi.immersion.PtGrammarRules.DIM_SUFFIXES
import co.fallsoft.vipi.immersion.PtGrammarRules.IRREG_FUT_SUBJ_LEMMAS
import co.fallsoft.vipi.immersion.PtGrammarRules.LO_LA_CLITICS
import co.fallsoft.vipi.immersion.PtGrammarRules.MESO_ENDINGS
import co.fallsoft.vipi.immersion.PtGrammarRules.MESO_IRREG_STEMS
import co.fallsoft.vipi.immersion.PtGrammarRules.NASAL_CLITICS
import co.fallsoft.vipi.immersion.PtGrammarRules.NEG_CARD_WORDS
import co.fallsoft.vipi.immersion.PtGrammarRules.NOM_LEX_POS
import co.fallsoft.vipi.immersion.PtGrammarRules.NOS_CLITIC_PREV
import co.fallsoft.vipi.immersion.PtGrammarRules.OBJ_PRON_PREV
import co.fallsoft.vipi.immersion.PtGrammarRules.PAR_1P_PERS_INF
import co.fallsoft.vipi.immersion.PtGrammarRules.PAR_1S_PRES
import co.fallsoft.vipi.immersion.PtGrammarRules.PAR_1S_PRET
import co.fallsoft.vipi.immersion.PtGrammarRules.PAR_3S_FUT_SBJV
import co.fallsoft.vipi.immersion.PtGrammarRules.PAR_3S_PRES
import co.fallsoft.vipi.immersion.PtGrammarRules.PAR_PTCP
import co.fallsoft.vipi.immersion.PtGrammarRules.PERS_INF_CONSTR_TRIGGERS
import co.fallsoft.vipi.immersion.PtGrammarRules.PERS_INF_TRIGGERS
import co.fallsoft.vipi.immersion.PtGrammarRules.PL_IS_ENDINGS
import co.fallsoft.vipi.immersion.PtGrammarRules.POS_DEFAULT_CARD
import co.fallsoft.vipi.immersion.PtGrammarRules.PREP_NON_INF_PREV
import co.fallsoft.vipi.immersion.PtGrammarRules.PROCLITIC_PRONS
import co.fallsoft.vipi.immersion.PtGrammarRules.PT_LETTER_RE
import co.fallsoft.vipi.immersion.PtGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.PtGrammarRules.QUAL_PL_PREV
import co.fallsoft.vipi.immersion.PtGrammarRules.QUAL_SG_PREV
import co.fallsoft.vipi.immersion.PtGrammarRules.QUE_REL_PREV_POS
import co.fallsoft.vipi.immersion.PtGrammarRules.QUE_REL_PREV_WORDS
import co.fallsoft.vipi.immersion.PtGrammarRules.REL_PRON_NEXT
import co.fallsoft.vipi.immersion.PtGrammarRules.SENT_START_PUNCT
import co.fallsoft.vipi.immersion.PtGrammarRules.SER_ESTAR_FICAR
import co.fallsoft.vipi.immersion.PtGrammarRules.TER_PRES_NORMS
import co.fallsoft.vipi.immersion.PtGrammarRules.TOKEN_RE
import co.fallsoft.vipi.immersion.PtGrammarRules.VERB_LOOKALIKE_HINTS
import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Offline Portuguese (BR + PT, `pt`) grammar analyzer backed by `vipi-grammar-db-2`. */
internal class PtGrammarAnalyzer internal constructor(private val support: GrammarDbSupport) :
    GrammarPackEngine {
    constructor(dbFile: File) : this(GrammarDbSupport("pt", dbFile))

    override val lang = "pt"
    override val isRtl = false
    override val attribution =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT)"

    override val concepts: Map<String, ConceptNode>
        get() = support.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = support.crossLang

    private val paradigmCache =
        GrammarBoundedCache<String, Map<String, String>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)

    override fun close() {
        try {
            paradigmCache.clear()
        } finally {
            support.close()
        }
    }

    private fun ptLex(norm: String): List<GrammarLexRow> =
        support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 CASE WHEN short_gloss LIKE 'The name of%' OR short_gloss LIKE 'letter %' THEN 2 ELSE 0 END,
                 CASE WHEN pos IN ('prep','det','pron','conj','part') AND freq_rank <= 600 THEN 0 ELSE 1 END,
                 is_colloquial ASC,
                 freq_rank ASC
               LIMIT 10""",
            arrayOf(norm),
            "pt:$norm",
        )

    private fun ptInfl(norm: String): List<GrammarInflRow> = support.getInflByNorm(norm, limit = 18)

    private fun ptParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            support.backend
                .rawQuery(
                    "SELECT surf, features FROM inflections WHERE lemma = ? AND pos = 'verb'",
                    arrayOf(lemma),
                )
                .use { c ->
                    while (c.moveToNext()) {
                        val surf = c.getString(0)
                        val ps = c.getString(1).split(';').toSet()
                        recordParadigmRow(surf, ps, out)
                    }
                }
            out
        }

    private fun recordParadigmRow(
        surf: String,
        ps: Set<String>,
        out: MutableMap<String, String>,
    ) {
        when {
            "1s_pres" !in out && PAR_1S_PRES.all { it in ps } -> out["1s_pres"] = surf
            "3s_pres" !in out && PAR_3S_PRES.all { it in ps } -> out["3s_pres"] = surf
            "1s_pret" !in out && PAR_1S_PRET.all { it in ps } -> out["1s_pret"] = surf
            "1p_pers_inf" !in out && PAR_1P_PERS_INF.all { it in ps } -> out["1p_pers_inf"] = surf
            "3s_fut_sbjv" !in out && PAR_3S_FUT_SBJV.all { it in ps } -> out["3s_fut_sbjv"] = surf
            "gerund" !in out && "V.CVB" in ps -> out["gerund"] = surf
            "participle" !in out && PAR_PTCP.all { it in ps } -> out["participle"] = surf
        }
    }

    private fun looksLikeVerb(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val wn = foldPt(wordRaw)
        if (wn in VERB_LOOKALIKE_HINTS) return wordRaw.lowercase(Locale.ROOT) != "e"
        val infl = ptInfl(wn)
        if (infl.any { it.pos == "verb" && "V.PTCP" !in it.features }) {
            val lex = ptLex(wn)
            if (lex.isEmpty() || lex[0].pos == "verb") return true
        }
        return false
    }

    private fun usageNoteFor(norm: String): String =
        ptLex(norm).firstOrNull { it.usageNotes.isNotEmpty() }?.usageNotes.orEmpty()

    private fun enrichCardsPt(
        initialCards: List<UniversalCard>,
        low: String,
        lem: String,
        pos: String,
    ): List<UniversalCard> {
        val cards = initialCards.toMutableList()
        val seen = cards.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (seen.add(cid)) {
                if (front) cards.add(0, card) else cards.add(card)
            }
        }
        when (foldPt(lem)) {
            "ser" -> push("pt:ser", front = true)
            "estar" -> push("pt:estar", front = true)
            "ficar" -> push("pt:ficar", front = true)
            "ter",
            "haver" -> push("pt:ter_haver", front = true)
        }
        if (cards.isNotEmpty()) return cards
        push(defaultCardId(low, pos))
        return cards
    }

    private fun defaultCardId(low: String, pos: String): String {
        if (low in NEG_CARD_WORDS) return "pt:neg:nao"
        if (low in PROCLITIC_PRONS && pos == "pron") return "pt:clitic:proclisis"
        if (pos == "verb" || pos == "aux") {
            return if (
                low.endsWith("ar") || low.endsWith("er") || low.endsWith("ir") || low.endsWith("or")
            ) {
                "pt:form:NFIN"
            } else "pt:tense:PRS"
        }
        return POS_DEFAULT_CARD[pos] ?: "pt:pos:noun"
    }

    private fun trySplitEnclisisMesoclisis(raw: String, rawNfc: String): UniversalEntry? {
        if ('-' !in rawNfc) return null
        val parts = rawNfc.lowercase(Locale.ROOT).split('-')
        if (parts[0].isEmpty() || parts[0][0] in '0'..'9') return null
        if (parts.size == 3 && parts[1] in CLITIC_GLOSS && parts[2] in MESO_ENDINGS) {
            tryMesoclisis(raw, parts)?.let {
                return it
            }
        }
        if (parts.size in 2..3 && parts.drop(1).all { it in CLITIC_GLOSS }) {
            return tryEnclisis(raw, parts)
        }
        return null
    }

    private fun tryMesoclisis(raw: String, parts: List<String>): UniversalEntry? {
        val vStem = parts[0]
        val cl = parts[1]
        val ending = parts[2]
        val (endLbl, tCode) = MESO_ENDINGS.getValue(ending)
        var lem = MESO_IRREG_STEMS[foldPt(vStem)].orEmpty()
        if (lem.isEmpty()) {
            var vClean = foldPt(vStem)
            if (cl.startsWith("l") && !vClean.endsWith("r")) vClean += "r"
            lem = ptLex(vClean).firstOrNull { it.pos == "verb" }?.lemma.orEmpty()
        }
        if (lem.isEmpty()) return null
        val lRows = ptLex(foldPt(lem))
        val base = lRows.firstOrNull { it.pos == "verb" } ?: lRows.firstOrNull()
        val short = base?.shortGloss ?: lem
        val cids =
            listOf("pt:clitic:enclisis", if (tCode == "FUT") "pt:tense:FUT" else "pt:mood:COND")
        val cards = cids.mapNotNull { support.cards[it] }
        val featKey = if (tCode == "FUT") "tense" else "mood"
        val featVal = if (tCode == "FUT") "fut" else "cond"
        return UniversalEntry(
            raw,
            "",
            short,
            base?.senses?.split(" | ")?.filter(String::isNotEmpty)?.take(2) ?: listOf(lem),
            lem,
            "verb",
            "mesoclisis ($endLbl)",
            listOf(
                MorphemePiece(vStem, short, "verb_stem"),
                MorphemePiece(cl, CLITIC_GLOSS.getValue(cl), "clitic"),
                MorphemePiece(ending, endLbl, "ending"),
            ),
            mapOf("clitic" to "mesoclisis", featKey to featVal),
            ptParadigm(lem),
            emptyList(),
            "Formal Portuguese mesoclisis: $lem ($endLbl) split around clitic -$cl-.",
            cards,
            support.collectConcepts("verb", cards, listOf("pt:clitic_placement", "core:clitic")),
        )
    }

    private fun tryEnclisis(raw: String, parts: List<String>): UniversalEntry? {
        val vPart = parts[0]
        val clitics = parts.drop(1)
        val vn = foldPt(vPart)
        val candStems = mutableListOf(vPart to vn)
        if (clitics[0] in LO_LA_CLITICS) {
            if (vPart == "pô") candStems.add(0, "pôr" to "por")
            candStems.add(0, "${vn}r" to "${vn}r")
            candStems.add("${vn}z" to "${vn}z")
            candStems.add("${vn}s" to "${vn}s")
        }
        val vHit = resolveEnclisisVerb(candStems) ?: return null
        val lem = vHit.lemma
        val lRows = ptLex(foldPt(lem))
        val base = lRows.firstOrNull { it.pos == "verb" } ?: lRows.firstOrNull()
        val short = base?.shortGloss ?: lem
        val (rawFd, fCards, fLbl) = humanPtFeats(vHit.features)
        val fDict = LinkedHashMap(rawFd).apply { put("clitic", "enclisis") }
        val cards = buildList {
            support.cards["pt:clitic:enclisis"]?.let(::add)
            fCards.forEach { cid ->
                if (cid != "pt:clitic:enclisis") support.cards[cid]?.let(::add)
            }
        }
        val firstCl = clitics[0]
        val noteAllo =
            when {
                firstCl.startsWith("l") && firstCl != "lhe" && firstCl != "lhes" ->
                    "Enclisis with -r/-s/-z deletion before -$firstCl ($lem + ${clitics.joinToString(" + ")})."
                firstCl in NASAL_CLITICS &&
                    (vPart.endsWith("m") || vPart.endsWith("ão") || vPart.endsWith("õe")) ->
                    "Enclisis with nasal assimilation -$firstCl after nasal verb ending."
                else -> "Enclisis: $lem + -${clitics.joinToString("-")}."
            }
        val morphs =
            listOf(MorphemePiece(vPart, short, "verb")) +
                clitics.map { MorphemePiece(it, CLITIC_GLOSS.getValue(it), "clitic") }
        return UniversalEntry(
            raw,
            "",
            short,
            base?.senses?.split(" | ")?.filter(String::isNotEmpty)?.take(2) ?: listOf(lem),
            lem,
            "verb",
            "$fLbl + enclitic".trim(),
            morphs,
            fDict,
            ptParadigm(lem),
            emptyList(),
            noteAllo,
            cards,
            support.collectConcepts("verb", cards, listOf("pt:clitic_placement", "core:clitic")),
        )
    }

    private fun resolveEnclisisVerb(candStems: List<Pair<String, String>>): GrammarInflRow? {
        for ((exactS, normS) in candStems) {
            if (exactS == "pôr") return GrammarInflRow("pôr", "pôr", "verb", "V;NFIN")
            ptInfl(normS)
                .firstOrNull { it.pos == "verb" }
                ?.let {
                    return it
                }
            ptLex(normS)
                .firstOrNull { it.pos == "verb" }
                ?.let {
                    return GrammarInflRow(it.surf, it.lemma, "verb", "V;NFIN")
                }
        }
        return null
    }

    private fun analyzeWord(ctx: WordContext): UniversalEntry? {
        val raw = ctx.raw
        val rawNfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val low = rawNfc.lowercase(Locale.ROOT).replace('’', '\'')
        val norm = foldPt(rawNfc)
        val prevN = foldPt(ctx.prevRaw)
        val nextN = foldPt(ctx.nextRaw)
        val nextIsVerb = looksLikeVerb(ctx.nextRaw)

        if ('-' in rawNfc) {
            trySplitEnclisisMesoclisis(raw, rawNfc)?.let {
                return it
            }
        }
        analyzeNosContrOrColloq(raw, low, prevN, nextIsVerb)?.let {
            return it
        }
        analyzeFutSubjArticleOrClosed(raw, low, ctx, prevN, nextN, nextIsVerb)?.let {
            return it
        }
        if (
            !ctx.isSentStart &&
                rawNfc.length >= 2 &&
                rawNfc[0].isUpperCase() &&
                rawNfc != rawNfc.uppercase(Locale.ROOT)
        ) {
            return buildMidSentencePropn(raw, rawNfc, norm)
        }
        return analyzeLexOrInfl(raw, low, norm, prevN, ctx)
            ?: analyzeProductiveFallback(raw, rawNfc, low, norm)
    }

    private fun analyzeNosContrOrColloq(
        raw: String,
        low: String,
        prevN: String,
        nextIsVerb: Boolean,
    ): UniversalEntry? {
        if (low == "nos") return buildNosEntry(raw, prevN, nextIsVerb)
        CONTR_PT[low]?.let { c ->
            val cl = listOfNotNull(support.cards[c.cardId])
            val isCrase = c.features["crase"] != null
            return UniversalEntry(
                raw,
                "",
                c.gloss.substringBefore(" ("),
                listOf("mandatory contraction of ${c.p1} + ${c.p2} (${c.gloss})"),
                "${c.p1} + ${c.p2}",
                "contraction",
                if (isCrase) "crase" else "",
                listOf(MorphemePiece(c.p1, c.p1, "prep"), MorphemePiece(c.p2, c.p2, "det")),
                c.features,
                emptyMap(),
                emptyList(),
                if (isCrase)
                    "Crase (a + a → à) fuses preposition a with feminine article/demonstrative a."
                else "Mandatory Portuguese contraction: ${c.p1} + ${c.p2}.",
                cl,
                support.collectConcepts("prep", cl, listOf("pt:contractions_crase", "core:clitic")),
            )
        }
        COLLOQ_PT[low]?.let { c ->
            val cl = listOfNotNull(support.cards[c.cardId])
            val unote = usageNoteFor(foldPt(c.lemma))
            val conceptPos = if (c.pos == "aux") "verb" else c.pos
            val extraC =
                if (c.lemma == "estar") listOf("pt:ser_estar_ficar") else listOf("core:register")
            return UniversalEntry(
                raw,
                "",
                c.gloss,
                listOf("${c.gloss} — ${c.subpos}"),
                c.lemma,
                c.pos,
                c.subpos,
                listOf(MorphemePiece(raw, c.gloss, c.pos)),
                c.features,
                if (c.lemma == "estar") ptParadigm(c.lemma) else emptyMap(),
                emptyList(),
                unote,
                cl,
                support.collectConcepts(conceptPos, cl, extraC),
                wiktUsageNotes = unote,
            )
        }
        return null
    }

    private fun buildNosEntry(raw: String, prevN: String, nextIsVerb: Boolean): UniversalEntry {
        if (nextIsVerb || prevN in NOS_CLITIC_PREV) {
            val cl = listOfNotNull(support.cards["pt:clitic:proclisis"])
            return UniversalEntry(
                raw,
                "",
                "us / to us",
                listOf("1st-person plural object/reflexive clitic pronoun"),
                "nós",
                "pron",
                "1pl clitic",
                listOf(MorphemePiece(raw, "us / to us", "clitic")),
                mapOf("per" to "1", "num" to "pl"),
                emptyMap(),
                emptyList(),
                "Before a verb, nos is the 1pl object clitic (‘us’); before a noun, nos is em + os (‘in the’)!",
                cl,
                support.collectConcepts("pron", cl, listOf("pt:clitic_placement")),
            )
        }
        val cl = listOfNotNull(support.cards["pt:contr:em"])
        return UniversalEntry(
            raw,
            "",
            "in/on the",
            listOf("mandatory contraction of em + os (masculine plural ‘in/on the’)"),
            "em + os",
            "contraction",
            "",
            listOf(MorphemePiece("em", "in/on", "prep"), MorphemePiece("os", "the (m.pl.)", "det")),
            mapOf("gen" to "m", "num" to "pl"),
            emptyMap(),
            emptyList(),
            "Fused em + os (‘in/on the’).",
            cl,
            support.collectConcepts("prep", cl, listOf("pt:contractions_crase", "core:clitic")),
        )
    }

    private fun analyzeFutSubjArticleOrClosed(
        raw: String,
        low: String,
        ctx: WordContext,
        prevN: String,
        nextN: String,
        nextIsVerb: Boolean,
    ): UniversalEntry? {
        val irregLem = IRREG_FUT_SUBJ_LEMMAS[low]
        if (irregLem != null && (ctx.inFutSubjCtx || low != "for")) {
            val base = ptLex(foldPt(irregLem)).firstOrNull()
            val short = base?.shortGloss ?: irregLem
            val unote = base?.usageNotes.orEmpty()
            val cl =
                enrichCardsPt(
                    listOfNotNull(support.cards["pt:mood:SBJV_FUT"]),
                    low,
                    irregLem,
                    "verb",
                )
            val posOut = if (irregLem in AUX_LEMMAS) "aux" else "verb"
            return UniversalEntry(
                raw,
                "",
                short,
                listOf("future subjunctive of $irregLem ($short)"),
                irregLem,
                posOut,
                "fut. subj.",
                listOf(MorphemePiece(raw, "$short (fut.subj.)", "verb")),
                mapOf("mood" to "fut_subj", "tense" to "fut"),
                ptParadigm(irregLem),
                emptyList(),
                unote,
                cl,
                support.collectConcepts("verb", cl, listOf("pt:future_subjunctive")),
                wiktUsageNotes = unote,
            )
        }
        if (low == "o" || low == "a" || low == "os" || low == "as") {
            return buildArticleOrPron(raw, low, prevN, ctx.nextRaw, nextN, nextIsVerb)
        }
        val dyn = resolveClosedSpec(low, ctx.prevPos, prevN, nextIsVerb) ?: return null
        val extraCards =
            CLOSED_TENSE_CARD_TAGS.firstOrNull { it.first in dyn.subpos }
                ?.let { listOfNotNull(support.cards[it.second]) }
                .orEmpty()
        val cl = enrichCardsPt(extraCards, low, dyn.lemma, dyn.pos)
        val unote = usageNoteFor(foldPt(dyn.lemma))
        val fd =
            when {
                "subj" in dyn.subpos -> mapOf("mood" to "subj")
                dyn.subpos.isNotEmpty() -> mapOf("role" to dyn.subpos)
                else -> emptyMap()
            }
        val isVerbOrAux = dyn.pos == "verb" || dyn.pos == "aux"
        return UniversalEntry(
            raw,
            "",
            dyn.gloss,
            listOf("${dyn.gloss} (${dyn.lemma})"),
            dyn.lemma,
            dyn.pos,
            dyn.subpos,
            listOf(MorphemePiece(raw, dyn.gloss, dyn.pos)),
            fd,
            if (isVerbOrAux) ptParadigm(dyn.lemma) else emptyMap(),
            emptyList(),
            unote,
            cl,
            support.collectConcepts(if (dyn.pos == "aux") "verb" else dyn.pos, cl),
            wiktUsageNotes = unote,
        )
    }

    private fun buildArticleOrPron(
        raw: String,
        low: String,
        prevN: String,
        nextRaw: String,
        nextN: String,
        nextIsVerb: Boolean,
    ): UniversalEntry {
        val nextIsInf =
            nextRaw.isNotEmpty() &&
                (nextN.endsWith("ar") ||
                    nextN.endsWith("er") ||
                    nextN.endsWith("ir") ||
                    nextN.endsWith("or")) &&
                nextIsVerb
        if (
            low == "a" &&
                (prevN in A_PREP_PREV ||
                    nextN in A_PREP_NEXT ||
                    (nextRaw.isNotEmpty() && nextRaw.all { it in '0'..'9' }) ||
                    nextIsInf)
        ) {
            val cl = listOfNotNull(support.cards["pt:prep:core"])
            return UniversalEntry(
                raw,
                "",
                "to / at",
                listOf("preposition ‘to / at’ (or PT progressive estar a + infinitive)"),
                "a",
                "prep",
                "",
                listOf(MorphemePiece(raw, "to/at", "prep")),
                emptyMap(),
                emptyMap(),
                emptyList(),
                "",
                cl,
                support.collectConcepts("prep", cl),
            )
        }
        val gen = if ('a' in low) "f" else "m"
        val num = if (low.endsWith("s")) "pl" else "sg"
        if (nextN in REL_PRON_NEXT || (nextIsVerb && prevN in OBJ_PRON_PREV)) {
            val cl = listOfNotNull(support.cards["pt:clitic:proclisis"])
            return UniversalEntry(
                raw,
                "",
                "that / it / him / her",
                listOf(
                    "demonstrative/object pronoun (‘the one that’ before que, or 3rd-person direct-object clitic)"
                ),
                "o",
                "pron",
                "pron",
                listOf(MorphemePiece(raw, "that/it", "pron")),
                mapOf("per" to "3", "gen" to gen, "num" to num),
                emptyMap(),
                emptyList(),
                "",
                cl,
                support.collectConcepts("pron", cl, listOf("pt:clitic_placement")),
            )
        }
        val cl = listOfNotNull(support.cards["pt:det:core"])
        return UniversalEntry(
            raw,
            "",
            "the",
            listOf("definite article agreeing in gender and number"),
            "o",
            "det",
            gen + if (low.endsWith("s")) ".pl" else "",
            listOf(MorphemePiece(raw, "the", "det")),
            mapOf("gen" to gen, "num" to num),
            emptyMap(),
            emptyList(),
            "",
            cl,
            support.collectConcepts("det", cl, listOf("core:definite")),
        )
    }

    private fun resolveClosedSpec(
        low: String,
        prevPos: String,
        prevN: String,
        nextIsVerb: Boolean,
    ): ClosedSpec? {
        CLOSED_STATIC[low]?.let {
            return it
        }
        return when (low) {
            "como" ->
                ClosedSpec(
                    if (nextIsVerb && prevN !in COMO_PREP_PREV) "conj_sub" else "prep",
                    "como",
                    "as / like / how",
                    "",
                )
            "que" -> {
                val isRel = prevPos in QUE_REL_PREV_POS || prevN in QUE_REL_PREV_WORDS
                ClosedSpec(
                    if (isRel) "pron_rel" else "conj_sub",
                    "que",
                    if (isRel) "who / which / that" else "that / who / which",
                    "",
                )
            }
            "se" -> {
                val isP = nextIsVerb && prevN.isNotEmpty() && prevN != "e" && prevN != "mas"
                ClosedSpec(
                    if (isP) "pron" else "conj_sub",
                    "se",
                    if (isP) "self / one" else "if / self",
                    "",
                )
            }
            "qual",
            "quais" -> {
                val relP = if (low == "qual") QUAL_SG_PREV else QUAL_PL_PREV
                ClosedSpec(
                    if (prevN in relP) "pron_rel" else "det",
                    "qual",
                    "which",
                    if (low == "quais") "pl" else "",
                )
            }
            else -> null
        }
    }

    private fun buildMidSentencePropn(raw: String, rawNfc: String, norm: String): UniversalEntry {
        val b =
            ptLex(norm).firstOrNull {
                it.pos == "propn" || (it.surf.isNotEmpty() && it.surf[0].isUpperCase())
            }
        val pc = listOfNotNull(support.cards["pt:pos:num_propn"])
        val short = (b?.shortGloss ?: rawNfc).take(18)
        return UniversalEntry(
            raw,
            "",
            short,
            b?.senses?.split(" | ")?.filter(String::isNotEmpty)?.take(2)
                ?: listOf("proper name ($raw)"),
            b?.lemma ?: raw,
            "propn",
            "name",
            listOf(MorphemePiece(raw, short, "propn")),
            emptyMap(),
            emptyMap(),
            emptyList(),
            "",
            pc,
            support.collectConcepts("propn", pc),
        )
    }

    private fun analyzeLexOrInfl(
        raw: String,
        low: String,
        norm: String,
        prevN: String,
        ctx: WordContext,
    ): UniversalEntry? {
        val bestLex =
            ptLex(norm)
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        { it.freqRank },
                    )
                )
                .firstOrNull()
        val inflAll = ptInfl(norm)
        val bestInfl =
            inflAll
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        { if (it.pos == "verb") 0 else 1 },
                        { inflMoodPriority(it.features, ctx.inFutSubjCtx, ctx.inPersInfCtx) },
                    )
                )
                .firstOrNull()
        val afterDet = prevN in DET_PREV
        val afterPrepNonInf =
            prevN in PREP_NON_INF_PREV && !(bestInfl != null && "NFIN" in bestInfl.features)
        val preferLexNom =
            bestLex != null &&
                bestLex.pos in NOM_LEX_POS &&
                bestLex.surf.lowercase(Locale.ROOT) == low &&
                (afterDet ||
                    afterPrepNonInf ||
                    (bestInfl != null &&
                        ("SBJV;PRS" in bestInfl.features || ";2;PL" in bestInfl.features) &&
                        bestLex.freqRank < 8_000))
        val inflAccOk =
            bestInfl != null && (bestInfl.surf.lowercase(Locale.ROOT) == low || foldPt(raw) == low)
        val lexAccMiss =
            bestLex != null && foldPt(raw) != low && bestLex.surf.lowercase(Locale.ROOT) != low
        if (
            bestInfl != null &&
                inflAccOk &&
                !preferLexNom &&
                (bestLex == null || lexAccMiss || bestLex.pos !in CLOSED_LEX_POS)
        ) {
            return buildInflEntry(raw, low, bestInfl, inflAll, ctx)
        }
        return bestLex?.let { buildLexEntry(raw, low, it, bestInfl, ctx) }
    }

    private fun inflMoodPriority(
        feats: String,
        inFutSubjCtx: Boolean,
        inPersInfCtx: Boolean,
    ): Int {
        if (inFutSubjCtx && "SBJV;FUT" in feats) return 0
        if (
            inPersInfCtx &&
                "NFIN" in feats &&
                ("1;PL" in feats || "2;SG" in feats || "3;PL" in feats)
        ) {
            return 0
        }
        val isPlainInf = feats == "V;NFIN" || ("NFIN" in feats && "1;SG" in feats && !inFutSubjCtx)
        return if ("IND" in feats || isPlainInf || "V.CVB" in feats) 1 else 2
    }

    private fun buildInflEntry(
        raw: String,
        low: String,
        infl: GrammarInflRow,
        inflAll: List<GrammarInflRow>,
        ctx: WordContext,
    ): UniversalEntry {
        val lemRows = ptLex(foldPt(infl.lemma))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses =
            base?.senses?.split(" | ")?.filter(String::isNotEmpty)?.take(3) ?: listOf(infl.lemma)
        val unote = base?.usageNotes.orEmpty()
        var (fDict, fCards, fLbl) = humanPtFeats(infl.features, ctx.inFutSubjCtx, ctx.inPersInfCtx)
        if (
            ctx.inFutSubjCtx &&
                infl.pos == "verb" &&
                inflAll.any { it.lemma == infl.lemma && "SBJV;FUT" in it.features }
        ) {
            fDict = mapOf("mood" to "fut_subj", "tense" to "fut")
            fCards = listOf("pt:mood:SBJV_FUT")
            fLbl = "fut. subj."
        }
        val cards =
            enrichCardsPt(fCards.mapNotNull { support.cards[it] }, low, infl.lemma, infl.pos)
        val outPos =
            if (infl.pos == "verb" && (infl.lemma == "ser" || infl.lemma == "estar")) "aux"
            else infl.pos
        val extraC =
            when {
                fDict["mood"] == "fut_subj" -> listOf("pt:future_subjunctive")
                fDict["form"] == "pers_inf" -> listOf("pt:personal_infinitive")
                infl.lemma in SER_ESTAR_FICAR -> listOf("pt:ser_estar_ficar")
                else -> emptyList()
            }
        return UniversalEntry(
            raw,
            "",
            short,
            senses,
            infl.lemma,
            outPos,
            fLbl,
            listOf(
                MorphemePiece(raw, if (fLbl.isNotEmpty()) "$short ($fLbl)" else short, infl.pos)
            ),
            fDict,
            if (infl.pos == "verb") ptParadigm(infl.lemma) else emptyMap(),
            emptyList(),
            unote.ifEmpty { base?.etymo.orEmpty() },
            cards,
            support.collectConcepts(infl.pos, cards, extraC),
            wiktUsageNotes = unote,
            wiktEtymology = base?.etymo.orEmpty(),
        )
    }

    private fun buildLexEntry(
        raw: String,
        low: String,
        lex: GrammarLexRow,
        bestInfl: GrammarInflRow?,
        ctx: WordContext,
    ): UniversalEntry {
        var fDict: Map<String, String> =
            if (lex.subpos == "m" || lex.subpos == "f") mapOf("gen" to lex.subpos) else emptyMap()
        var fLbl = lex.subpos
        val initCards = mutableListOf<UniversalCard>()
        if (lex.pos == "verb" && bestInfl != null && bestInfl.surf.lowercase(Locale.ROOT) == low) {
            val (fd, fCards, lbl) =
                humanPtFeats(bestInfl.features, ctx.inFutSubjCtx, ctx.inPersInfCtx)
            fDict = fd
            fLbl = lbl
            fCards.mapNotNullTo(initCards) { support.cards[it] }
        }
        val cards = enrichCardsPt(initCards, low, lex.lemma, lex.pos)
        val outPos =
            if (lex.pos == "verb" && (lex.lemma == "ser" || lex.lemma == "estar")) "aux"
            else lex.pos
        return UniversalEntry(
            raw,
            "",
            lex.shortGloss,
            lex.senses.split(" | ").filter(String::isNotEmpty).take(3),
            lex.lemma,
            outPos,
            fLbl,
            listOf(MorphemePiece(raw, lex.shortGloss, lex.pos)),
            fDict,
            if (lex.pos == "verb") ptParadigm(lex.lemma) else emptyMap(),
            emptyList(),
            lex.preferredNote,
            cards,
            support.collectConcepts(lex.pos, cards),
            wiktUsageNotes = lex.usageNotes,
            wiktExample = lex.example,
            wiktEtymology = lex.etymo,
            registerTag = lex.register,
        )
    }

    private fun analyzeProductiveFallback(
        raw: String,
        rawNfc: String,
        low: String,
        norm: String,
    ): UniversalEntry? {
        tryMenteOrDimFallback(raw, rawNfc, low, norm)?.let {
            return it
        }
        if (norm.length >= 4 && norm.endsWith("s")) {
            tryPluralFallback(raw, low, norm)?.let {
                return it
            }
        }
        if (rawNfc.isNotEmpty() && rawNfc[0].isUpperCase()) {
            val pc = listOfNotNull(support.cards["pt:pos:num_propn"])
            val short = rawNfc.take(18)
            return UniversalEntry(
                raw,
                "",
                short,
                listOf("proper name ($raw)"),
                raw,
                "propn",
                "name",
                listOf(MorphemePiece(raw, short, "propn")),
                emptyMap(),
                emptyMap(),
                emptyList(),
                "",
                pc,
                support.collectConcepts("propn", pc),
            )
        }
        return null
    }

    private fun tryMenteOrDimFallback(
        raw: String,
        rawNfc: String,
        low: String,
        norm: String,
    ): UniversalEntry? {
        if (norm.length >= 6 && norm.endsWith("mente") && rawNfc.length > 5) {
            val st = norm.dropLast(5)
            val cands = listOfNotNull(st, if (st.endsWith("a")) st.dropLast(1) + "o" else null)
            for (cand in cands) {
                if (cand.length < 3) continue
                val b = ptLex(cand).firstOrNull { it.pos == "adj" } ?: continue
                val ac = enrichCardsPt(emptyList(), low, low, "adv")
                return UniversalEntry(
                    raw,
                    "",
                    "${b.shortGloss} (-ly)".take(18),
                    listOf("adverb formed from ${b.lemma} (${b.shortGloss}) + -mente"),
                    low,
                    "adv",
                    "-mente",
                    listOf(
                        MorphemePiece(rawNfc.dropLast(5), b.shortGloss, "adj"),
                        MorphemePiece("mente", "-ly", "suffix"),
                    ),
                    emptyMap(),
                    emptyMap(),
                    emptyList(),
                    "Portuguese adverb from ${b.lemma} + -mente.",
                    ac,
                    support.collectConcepts("adv", ac),
                )
            }
        }
        val dimSuf = DIM_SUFFIXES.firstOrNull { norm.length >= 6 && norm.endsWith(it) }
        if (dimSuf != null) {
            val stemD = norm.dropLast(dimSuf.length)
            for (addV in listOf("o", "a", "e", "")) {
                val b = ptLex(stemD + addV).firstOrNull { it.pos in DIM_BASE_POS } ?: continue
                val dc = enrichCardsPt(emptyList(), low, b.lemma, b.pos)
                return UniversalEntry(
                    raw,
                    "",
                    "${b.shortGloss} (dim.)".take(18),
                    listOf("affective diminutive of ${b.lemma} (${b.shortGloss})"),
                    b.lemma,
                    b.pos,
                    "-$dimSuf",
                    listOf(
                        MorphemePiece(stemD, b.shortGloss, b.pos),
                        MorphemePiece(dimSuf, "little/dear", "suffix"),
                    ),
                    mapOf("diminutive" to "yes"),
                    emptyMap(),
                    emptyList(),
                    "Expressive Portuguese diminutive of ${b.lemma}.",
                    dc,
                    support.collectConcepts(b.pos, dc),
                )
            }
        }
        return null
    }

    private fun tryPluralFallback(raw: String, low: String, norm: String): UniversalEntry? {
        val plCands = mutableListOf<Pair<String, String>>()
        if (norm.endsWith("oes") || norm.endsWith("aes")) {
            plCands += (norm.dropLast(3) + "ao") to "-ão pl"
        }
        if (norm.endsWith("ns")) plCands += (norm.dropLast(2) + "m") to "-ns→-m pl"
        if (PL_IS_ENDINGS.any { norm.endsWith(it) }) {
            plCands += (norm.dropLast(2) + "l") to "-is→-l pl"
        }
        if (norm.endsWith("es")) plCands += norm.dropLast(2) to "pl"
        plCands += norm.dropLast(1) to "pl"
        for ((st, slbl) in plCands) {
            if (st.length < 3) continue
            val b = ptLex(st).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
            val pc = enrichCardsPt(emptyList(), low, b.lemma, b.pos)
            return UniversalEntry(
                raw,
                "",
                b.shortGloss,
                b.senses.split(" | ").filter(String::isNotEmpty).take(3),
                b.lemma,
                b.pos,
                slbl,
                listOf(MorphemePiece(raw, "${b.shortGloss} (pl.)", b.pos)),
                mapOf("num" to "pl"),
                emptyMap(),
                emptyList(),
                "Plural ($slbl) of ${b.lemma}.",
                pc,
                support.collectConcepts(b.pos, pc, listOf("core:plural")),
            )
        }
        return null
    }

    override fun explain(text: String): UniversalMessage {
        val rawPieces = collectRawPieces(text)
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        val wPieceIdxs = rawPieces.mapIndexedNotNull { i, p ->
            if (p.kind == "word" || p.kind == "num_tok") i else null
        }
        val pieceToOrd = wPieceIdxs.withIndex().associate { it.value to it.index }
        val wNorms = wPieceIdxs.map { foldPt(rawPieces[it].raw) }

        for ((pi, piece) in rawPieces.withIndex()) {
            if (piece.kind == "protected" || piece.kind == "punct" || piece.kind == "other") {
                tokens += UniversalToken(piece.kind, piece.raw, piece.startU16, piece.endU16)
                continue
            }
            if (piece.kind == "num_tok") {
                tokens += buildNumberToken(piece)
                continue
            }
            val wOrd = pieceToOrd.getValue(pi)
            val prevW = if (wOrd > 0) rawPieces[wPieceIdxs[wOrd - 1]].raw else ""
            val nextW = if (wOrd + 1 < wPieceIdxs.size) rawPieces[wPieceIdxs[wOrd + 1]].raw else ""
            val clauseBack = clauseBackNorms(rawPieces, wPieceIdxs, wNorms, wOrd, maxWords = 4)
            val shortBack = clauseBack.takeLast(3)
            val inFutSubj =
                shortBack.any { it in support.futSubjTriggers } ||
                    (0 until clauseBack.size - 1).any {
                        "${clauseBack[it]} ${clauseBack[it + 1]}" in support.futSubjTriggers
                    }
            val inPersInf = shortBack.any { it in PERS_INF_TRIGGERS }
            val norm = foldPt(piece.raw)
            val lowV = Normalizer.normalize(piece.raw, Normalizer.Form.NFC).lowercase(Locale.ROOT)
            val rm = filterPtRegisterMarker(norm, lowV)
            if (rm != null) regFlags += rm.copy(surface = piece.raw)
            val prevNonOther = tokens.lastOrNull { it.kind != "other" }
            val sentStart =
                prevNonOther == null ||
                    (prevNonOther.kind == "punct" && prevNonOther.raw in SENT_START_PUNCT)
            val prevPos = tokens.lastOrNull { it.kind == "word" }?.primary?.pos.orEmpty()
            var prim =
                analyzeWord(
                    WordContext(piece.raw, prevW, nextW, prevPos, sentStart, inFutSubj, inPersInf)
                )
            if (prim == null && rm != null) {
                prim = buildRegisterFallback(piece.raw, rm)
            }
            tokens +=
                UniversalToken(
                    "word",
                    piece.raw,
                    piece.startU16,
                    piece.endU16,
                    resolved = prim != null,
                    chatNotes = rm?.let { listOf(it.note) }.orEmpty(),
                    primary = prim,
                )
        }

        val wordIdxs = tokens.mapIndexedNotNull { i, t -> if (t.kind == "word") i else null }
        val joined = wordIdxs.joinToString(" ") { foldPt(tokens[it].raw) }
        val padded = " $joined "
        val phrases =
            support.phrases
                .filter { p ->
                    " ${p.pattern} " in padded ||
                        (p.id == "pt:phr:obrigado" &&
                            (" obrigado " in padded || " obrigada " in padded))
                }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val constrs = detectConstructions(tokens, wordIdxs, padded)
        return UniversalMessage(
            lang = "pt",
            isRtl = false,
            input = text,
            registerStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard",
            registerFlags = regFlags,
            phrases = phrases,
            constructions = constrs,
            conceptOccurrences = GrammarDbSupport.buildOcc(tokens),
            tokens = tokens,
        )
    }

    private fun collectRawPieces(text: String): List<RawPiece> {
        val rawPieces = mutableListOf<RawPiece>()
        for ((isProt, seg, basePos) in GrammarDbSupport.splitProtected(text)) {
            if (isProt) {
                rawPieces += RawPiece("protected", seg, basePos, basePos + seg.length)
                continue
            }
            for (m in TOKEN_RE.findAll(seg)) {
                val v = m.value
                if (v.isBlank()) continue
                val st = basePos + m.range.first
                val en = st + v.length
                when {
                    PUNCT_RE.matches(v) -> rawPieces += RawPiece("punct", v, st, en)
                    v.all { it in '0'..'9' } -> rawPieces += RawPiece("num_tok", v, st, en)
                    PT_LETTER_RE.containsMatchIn(v) -> rawPieces += RawPiece("word", v, st, en)
                    else -> rawPieces += RawPiece("other", v, st, en)
                }
            }
        }
        return rawPieces
    }

    private fun buildNumberToken(piece: RawPiece): UniversalToken {
        val nc = listOfNotNull(support.cards["pt:pos:num_propn"])
        return UniversalToken(
            "word",
            piece.raw,
            piece.startU16,
            piece.endU16,
            resolved = true,
            primary =
                UniversalEntry(
                    piece.raw,
                    "",
                    piece.raw,
                    listOf("number ${piece.raw}"),
                    piece.raw,
                    "num",
                    "digits",
                    listOf(MorphemePiece(piece.raw, piece.raw, "num")),
                    emptyMap(),
                    emptyMap(),
                    emptyList(),
                    "",
                    nc,
                    support.collectConcepts("num", nc),
                ),
        )
    }

    private fun filterPtRegisterMarker(norm: String, lowV: String): UniversalRegisterFlag? {
        val rm = support.regMarkers[norm] ?: return null
        val requiredAccent = ACCENT_STRICT_REGISTERS[norm]
        return if (requiredAccent != null && lowV != requiredAccent) null else rm
    }

    private fun buildRegisterFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val rc = listOfNotNull(support.cards["pt:pos:adv"])
        return UniversalEntry(
            raw,
            "",
            rm.stdEquiv.take(18),
            listOf(rm.note),
            rm.stdEquiv,
            "intj",
            rm.variety.lowercase(Locale.ROOT),
            listOf(MorphemePiece(raw, rm.stdEquiv.take(18), "slang")),
            mapOf("register" to rm.variety.lowercase(Locale.ROOT)),
            emptyMap(),
            emptyList(),
            rm.note,
            rc,
            listOf("core:register", "core:discourse_marker"),
        )
    }

    private fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        paddedJoined: String,
    ): List<ClauseBracket> {
        val constrs = mutableListOf<ClauseBracket>()
        detectCliticConstructions(tokens, wordIdxs, constrs)
        detectPersInfAndFutSubj(tokens, wordIdxs, constrs)
        detectPeriphrasticAndSubj(tokens, wordIdxs, paddedJoined, constrs)
        return constrs
    }

    private fun detectCliticConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        for ((k, wi) in wordIdxs.withIndex()) {
            val p = tokens[wi].primary ?: continue
            val clType = p.features["clitic"]
            if (clType == "mesoclisis") {
                out +=
                    ClauseBracket(
                        "mesoclisis",
                        "mesoclisis",
                        "Mesoclisis (${tokens[wi].raw})",
                        tokens[wi].raw,
                        p.extraNote.ifEmpty {
                            "Formal Portuguese inserts the clitic inside future/conditional verb endings."
                        },
                        wi,
                        wi,
                    )
            } else if (clType == "enclisis") {
                out +=
                    ClauseBracket(
                        "enclisis",
                        "enclisis",
                        "Hyphenated enclisis (${tokens[wi].raw})",
                        tokens[wi].raw,
                        p.extraNote.ifEmpty {
                            "Post-verbal hyphenated clitic pronoun (standard in European & formal written Portuguese)."
                        },
                        wi,
                        wi,
                    )
            } else if (
                foldPt(tokens[wi].raw) in BR_PROCLISIS_CLITICS &&
                    p.pos == "pron" &&
                    k + 1 < wordIdxs.size
            ) {
                val nxtWi = wordIdxs[k + 1]
                val pNxt = tokens[nxtWi].primary
                val brTrigger =
                    k == 0 ||
                        tokens[wi - 1].kind == "punct" ||
                        foldPt(tokens[wordIdxs[k - 1]].raw) in BR_PROCLISIS_PREV
                if ((pNxt?.pos == "verb" || pNxt?.pos == "aux") && brTrigger) {
                    out +=
                        ClauseBracket(
                            "proclisis_br",
                            "BR clitic",
                            "Brazilian proclisis (${tokens[wi].raw} ${tokens[nxtWi].raw})",
                            "${tokens[wi].raw} ${tokens[nxtWi].raw}",
                            "Brazilian Portuguese naturally places “${tokens[wi].raw}” before “${tokens[nxtWi].raw}” (Portugal favors enclisis).",
                            wi,
                            nxtWi,
                        )
                }
            }
        }
    }

    private fun detectPersInfAndFutSubj(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        for ((k, wi) in wordIdxs.withIndex()) {
            val p = tokens[wi].primary ?: continue
            if (p.features["form"] == "pers_inf") {
                val trigWi =
                    (maxOf(0, k - 3) until k)
                        .map { wordIdxs[it] }
                        .firstOrNull { foldPt(tokens[it].raw) in PERS_INF_CONSTR_TRIGGERS } ?: wi
                out +=
                    ClauseBracket(
                        "personal_infinitive",
                        "pers. inf.",
                        "Personal infinitive (${tokens[wi].raw})",
                        if (trigWi != wi) "${tokens[trigWi].raw} … ${tokens[wi].raw}"
                        else tokens[wi].raw,
                        "“${tokens[wi].raw}” conjugates the infinitive “${p.lemma}” for person/number — unique to Portuguese!",
                        trigWi,
                        wi,
                    )
            } else if (p.features["mood"] == "fut_subj") {
                val trigWi = findFutSubjTriggerIndex(tokens, wordIdxs, k)
                out +=
                    ClauseBracket(
                        "future_subjunctive",
                        "fut. subj.",
                        "Future subjunctive (${tokens[wi].raw})",
                        if (trigWi != wi) "${tokens[trigWi].raw} … ${tokens[wi].raw}"
                        else tokens[wi].raw,
                        "Portuguese uses the future subjunctive “${tokens[wi].raw}” (${p.lemma}) for open future conditions/time clauses.",
                        trigWi,
                        wi,
                    )
            }
        }
    }

    private fun clauseBackNorms(
        rawPieces: List<RawPiece>,
        wPieceIdxs: List<Int>,
        wNorms: List<String>,
        wOrd: Int,
        maxWords: Int,
    ): List<String> {
        var startOrd = wOrd
        val minOrd = maxOf(0, wOrd - maxWords)
        for (j in (wOrd - 1) downTo minOrd) {
            val hasClauseBreak =
                ((wPieceIdxs[j] + 1) until wPieceIdxs[j + 1]).any { pi ->
                    rawPieces[pi].kind == "punct" &&
                        rawPieces[pi].raw.any { it in CLAUSE_BREAK_CHARS }
                }
            if (hasClauseBreak) break
            startOrd = j
        }
        return wNorms.subList(startOrd, wOrd)
    }

    private fun findFutSubjTriggerIndex(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
    ): Int {
        val wi = wordIdxs[k]
        var clauseStart = k
        val minK = maxOf(0, k - 4)
        for (j in (k - 1) downTo minK) {
            val hasBreak =
                ((wordIdxs[j] + 1) until wordIdxs[j + 1]).any { ti ->
                    tokens[ti].kind == "punct" && tokens[ti].raw.any { it in CLAUSE_BREAK_CHARS }
                }
            if (hasBreak) break
            clauseStart = j
        }
        for (j in clauseStart until (k - 1)) {
            val bigram = "${foldPt(tokens[wordIdxs[j]].raw)} ${foldPt(tokens[wordIdxs[j + 1]].raw)}"
            if (bigram in support.futSubjTriggers) return wordIdxs[j]
        }
        for (j in maxOf(clauseStart, k - 3) until k) {
            if (foldPt(tokens[wordIdxs[j]].raw) in support.futSubjTriggers) return wordIdxs[j]
        }
        return wi
    }

    private fun detectPeriphrasticAndSubj(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        paddedJoined: String,
        out: MutableList<ClauseBracket>,
    ) {
        for (k in 0 until wordIdxs.size - 1) {
            val wi1 = wordIdxs[k]
            val wi2 = wordIdxs[k + 1]
            val p1 = tokens[wi1].primary ?: continue
            val p2 = tokens[wi2].primary ?: continue
            if (p1.lemma == "estar" && p2.features["form"] == "gerund") {
                out +=
                    ClauseBracket(
                        "progressive_br",
                        "BR prog",
                        "Ongoing action (BR estar + gerúndio)",
                        "${tokens[wi1].raw} ${tokens[wi2].raw}",
                        "Brazilian Portuguese forms ongoing actions with estar + -ndo (Portugal uses estar a + infinitive).",
                        wi1,
                        wi2,
                    )
            } else if (
                p1.lemma == "estar" &&
                    tokens[wi2].raw.lowercase(Locale.ROOT) == "a" &&
                    k + 2 < wordIdxs.size
            ) {
                val wi3 = wordIdxs[k + 2]
                if (tokens[wi3].primary?.features?.get("form") == "inf") {
                    out +=
                        ClauseBracket(
                            "progressive_pt",
                            "PT prog",
                            "Ongoing action (PT estar a + infinitivo)",
                            "${tokens[wi1].raw} a ${tokens[wi3].raw}",
                            "European Portuguese forms ongoing actions with estar a + infinitive (Brazil uses estar + -ndo).",
                            wi1,
                            wi3,
                        )
                }
            } else if (
                p1.lemma == "ter" &&
                    foldPt(tokens[wi1].raw) in TER_PRES_NORMS &&
                    p2.features["form"] == "ptcp"
            ) {
                out +=
                    ClauseBracket(
                        "ter_ongoing_perfect",
                        "ter+ptcp",
                        "Iterative ongoing perfect (ter + particípio)",
                        "${tokens[wi1].raw} ${tokens[wi2].raw}",
                        "“${tokens[wi1].raw} ${tokens[wi2].raw}” means “have been doing repeatedly lately” — NOT a single finished event!",
                        wi1,
                        wi2,
                    )
            }
        }
        for (trig in support.subjTriggers) {
            if (" $trig " !in paddedJoined) continue
            val subjWi =
                wordIdxs.firstOrNull { tokens[it].primary?.features?.get("mood") == "subj" } ?: -1
            val surf = if (subjWi >= 0) "$trig … ${tokens[subjWi].raw}" else trig
            val tail = if (subjWi >= 0) " on “${tokens[subjWi].raw}”." else "."
            out +=
                ClauseBracket(
                    "subjunctive_trigger",
                    "subj",
                    "Subjunctive trigger ($trig)",
                    surf,
                    "“$trig” triggers the Portuguese subjunctive mood$tail",
                    wordIdxs.firstOrNull() ?: -1,
                    subjWi,
                )
            break
        }
    }

    private data class RawPiece(
        val kind: String,
        val raw: String,
        val startU16: Int,
        val endU16: Int,
    )

    private data class WordContext(
        val raw: String,
        val prevRaw: String,
        val nextRaw: String,
        val prevPos: String,
        val isSentStart: Boolean,
        val inFutSubjCtx: Boolean,
        val inPersInfCtx: Boolean,
    )

    companion object {
        internal fun foldPt(s: String): String {
            val t = s.lowercase(Locale.ROOT).trim().replace('’', '\'')
            val dec = Normalizer.normalize(t, Normalizer.Form.NFD)
            return buildString(dec.length) {
                for (c in dec) {
                    if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) append(c)
                }
            }
        }

        internal fun humanPtFeats(
            feats: String,
            preferFutSubj: Boolean = false,
            preferPersInf: Boolean = false,
        ): Triple<Map<String, String>, List<String>, String> {
            val parts = feats.split(';').toSet()
            val f = LinkedHashMap<String, String>()
            val cards = mutableListOf<String>()
            for (p in listOf("1", "2", "3")) if (p in parts) f["per"] = p
            if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
            if ("FEM" in parts) f["gen"] = "f" else if ("MASC" in parts) f["gen"] = "m"
            if ("SBJV" in parts && "FUT" in parts && !preferPersInf) {
                f["mood"] = "fut_subj"
                f["tense"] = "fut"
                cards += "pt:mood:SBJV_FUT"
                return Triple(
                    f,
                    cards,
                    "${f["per"].orEmpty()}${f["num"].orEmpty()} fut. subj.".trim(),
                )
            }
            if ("NFIN" in parts) return decodePtInfinitive(parts, f, preferFutSubj, preferPersInf)
            if ("V.CVB" in parts || ("V.PTCP" in parts && "PRS" in parts)) {
                return Triple(mapOf("form" to "gerund"), listOf("pt:form:CVB"), "gerund")
            }
            if ("V.PTCP" in parts) {
                f["form"] = "ptcp"
                return Triple(f, listOf("pt:form:PTCP"), "participle")
            }
            decodePtMoodAndTense(parts, f, cards)
            val perNum = f["per"]?.let { "$it${f["num"].orEmpty()}" } ?: f["num"].orEmpty()
            val lbl =
                listOf(perNum, f["gen"].orEmpty(), f["tense"].orEmpty(), f["mood"].orEmpty())
                    .filter(String::isNotEmpty)
                    .joinToString(" ")
            return Triple(f, cards, lbl)
        }

        private fun decodePtInfinitive(
            parts: Set<String>,
            f: MutableMap<String, String>,
            preferFutSubj: Boolean,
            preferPersInf: Boolean,
        ): Triple<Map<String, String>, List<String>, String> {
            val hasPer = "1" in parts || "2" in parts || "3" in parts || "PERS" in parts
            if (
                hasPer && !preferFutSubj && (f["num"] == "pl" || f["per"] == "2" || preferPersInf)
            ) {
                f["form"] = "pers_inf"
                return Triple(
                    f,
                    listOf("pt:form:PERS_INF"),
                    "${f["per"].orEmpty()}${f["num"].orEmpty()} pers. inf.".trim(),
                )
            }
            return Triple(mapOf("form" to "inf"), listOf("pt:form:NFIN"), "infinitive")
        }

        private fun decodePtMoodAndTense(
            parts: Set<String>,
            f: MutableMap<String, String>,
            cards: MutableList<String>,
        ) {
            when {
                "SBJV" in parts -> {
                    f["mood"] = "subj"
                    cards += "pt:mood:SBJV"
                }
                "IMP" in parts -> {
                    f["mood"] = "imp"
                    cards += "pt:mood:IMP"
                }
                "COND" in parts -> {
                    f["mood"] = "cond"
                    cards += "pt:mood:COND"
                }
                "IND" in parts -> {
                    f["mood"] = "ind"
                    cards += "pt:mood:IND"
                }
            }
            when {
                "PST" in parts && "PFV" in parts -> {
                    f["tense"] = "pret"
                    cards += "pt:tense:PST_PFV"
                }
                "PST" in parts && "IPFV" in parts -> {
                    f["tense"] = "impf"
                    cards += "pt:tense:PST_IPFV"
                }
                "PST" in parts && "PRF" in parts -> {
                    f["tense"] = "plup"
                    cards += "pt:tense:PST_PFV"
                }
                "FUT" in parts -> {
                    f["tense"] = "fut"
                    cards += "pt:tense:FUT"
                }
                "PRS" in parts -> {
                    f["tense"] = "pres"
                    cards += "pt:tense:PRS"
                }
            }
        }
    }
}
