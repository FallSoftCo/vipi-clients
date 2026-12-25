package co.fallsoft.vipi.immersion

import java.util.Locale

/**
 * Static Dutch (`nl`) linguistic tables, spoken contractions, pronominal adverbs, DP compound
 * splitter, and feature decoders.
 */
internal object NlGrammarRules {
    data class ContrNlSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val std: String,
    )

    data class AuxClosedNlSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val subpos: String,
    )

    data class FormFeatsSpec(
        val subpos: String,
        val features: Map<String, String>,
    )

    data class PronAdvHit(
        val base: String,
        val rest: String,
        val baseGloss: String,
        val prepGloss: String,
    )

    data class FeatsResult(
        val features: Map<String, String>,
        val cardIds: List<String>,
        val label: String,
    )

    val RAW_CHUNK_RE =
        Regex(
            """(?:['’][A-Za-zÀ-ÖØ-öø-ÿ]++)|[A-Za-zÀ-ÖØ-öø-ÿ0-9]++(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿ0-9]++)*+|[.,!?;:()\[\]"“”«»—–…]+|\s+|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–…\-]+$""")
    val LETTER_RE = Regex("""[A-Za-zÀ-ÖØ-öø-ÿ]""")

    val CONTR_NL: Map<String, ContrNlSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                't|det|het|the (n.) / it|het
                'n|det|een|a / an|een
                z'n|det|zijn|his / its|zijn
                d'r|det|haar|her / there|haar / er
                'm|pron|hem|him / it|hem
                's|det|des|in the (time gen.)|des (archaic gen.)
                zo'n|det|zo'n|such a|zo + een
                'k|pron|ik|I (spoken)|ik
                """
            )
            .associate { r -> r[0] to ContrNlSpec(r[1], r[2], r[3], r[4]) }

    val PRON_ADV_BASES = listOf("er", "daar", "waar", "hier", "ergens", "nergens", "overal")

    private val PRON_ADV_BASE_GLOSS =
        mapOf(
            "er" to "it / there",
            "daar" to "that / there",
            "waar" to "what / where",
            "hier" to "this / here",
            "ergens" to "something",
            "nergens" to "nothing",
            "overal" to "everything",
        )

    val PRON_ADV_PREPS: Map<String, String> =
        V2GrammarPackEngine.parseTableRows(
                """
                mee|met (with)
                toe|tot (to)
                van|van (of/from)
                op|op (on)
                in|in (in)
                uit|uit (out of)
                aan|aan (at/on)
                over|over (about)
                naar|naar (to/at)
                voor|voor (for)
                bij|bij (by/with)
                tegen|tegen (against)
                door|door (through)
                achter|achter (behind)
                onder|onder (under)
                tussen|tussen (between)
                naast|naast (next to)
                om|om (around/for)
                zonder|zonder (without)
                naartoe|naar…toe (toward)
                vandaan|vandaan (from)
                """
            )
            .associate { r -> r[0] to r[1] }

    val MODAL_PARTICLES_NL =
        setOf(
            "even",
            "effe",
            "ff",
            "toch",
            "maar",
            "wel",
            "hoor",
            "gewoon",
            "eens",
            "nou",
            "eigenlijk",
        )

    val ZIJN_FORMS_NL: Map<String, FormFeatsSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ben|1s pres|per=1,num=sg,tense=pres
                bent|2s pres|per=2,num=sg,tense=pres
                is|3s pres|per=3,num=sg,tense=pres
                zijn|inf / pl pres|tense=pres
                was|sg past|num=sg,tense=past
                waren|pl past|num=pl,tense=past
                geweest|participle|form=ptcp
                """
            )
            .associate { r -> r[0] to FormFeatsSpec(r[1], V2GrammarPackEngine.parseFeatMap(r[2])) }

    val HEBBEN_FORMS_NL: Map<String, FormFeatsSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                heb|1s/2s.inv pres|num=sg,tense=pres
                hebt|2s pres|per=2,num=sg,tense=pres
                heeft|3s pres|per=3,num=sg,tense=pres
                hebben|inf / pl pres|tense=pres
                had|sg past|num=sg,tense=past
                hadden|pl past|num=pl,tense=past
                gehad|participle|form=ptcp
                """
            )
            .associate { r -> r[0] to FormFeatsSpec(r[1], V2GrammarPackEngine.parseFeatMap(r[2])) }

    val AUX_MODAL_EXACT_NL: Map<String, AuxClosedNlSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                word|aux|worden|become / am (pass.)|1s pres
                wordt|aux|worden|becomes / is (pass.)|2/3s pres
                worden|aux|worden|become / be (pass.)|inf/pl
                werd|aux|worden|became / was (pass.)|sg past
                werden|aux|worden|became / were (pass.)|pl past
                geworden|aux|worden|become|ptcp
                zal|aux|zullen|will / shall|sg pres
                zult|aux|zullen|will|2s pres
                zullen|aux|zullen|will / shall|inf/pl
                zou|aux|zullen|would / should|sg past
                zouden|aux|zullen|would / should|pl past
                kan|aux|kunnen|can|sg pres
                kunt|aux|kunnen|can|2s pres
                kun|aux|kunnen|can (inv.)|2s inv
                kunnen|aux|kunnen|can / be able|inf/pl
                kon|aux|kunnen|could|sg past
                konden|aux|kunnen|could|pl past
                moet|aux|moeten|must / have to|sg pres
                moeten|aux|moeten|must / have to|inf/pl
                moest|aux|moeten|had to|sg past
                moesten|aux|moeten|had to|pl past
                wil|aux|willen|want(s)|sg pres
                wilt|aux|willen|want|2s pres
                willen|aux|willen|want|inf/pl
                wilde|aux|willen|wanted|sg past
                wilden|aux|willen|wanted|pl past
                wou|aux|willen|wanted (spoken)|sg past
                mag|aux|mogen|may / is allowed|sg pres
                mogen|aux|mogen|may / be allowed|inf/pl
                mocht|aux|mogen|was allowed / might|sg past
                mochten|aux|mogen|were allowed|pl past
                hoef|aux|hoeven|need to|1s pres
                hoeft|aux|hoeven|need(s) to|2/3s pres
                hoeven|aux|hoeven|need to|inf/pl
                hoefde|aux|hoeven|needed to|sg past
                """
            )
            .associate { r -> r[0] to AuxClosedNlSpec(r[1], r[2], r[3], r[4]) }

    val CLOSED_EXACT_NL: Map<String, AuxClosedNlSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                de|det|de|the (c./pl.)|c/pl
                een|det|een|a / an / one|indef
                geen|det|geen|no / not any|neg
                deze|det|deze|this / these (de)|dem c/pl
                dit|det|dit|this (het)|dem n
                mijn|det|mijn|my|poss
                jouw|det|jouw|your (stressed)|poss
                uw|det|uw|your (formal)|poss
                haar|det|haar|her / their|poss/pron
                ons|det|ons|our (het) / us|poss n
                onze|det|ons|our (de/pl.)|poss c/pl
                hun|det|hun|their / to them|poss
                elke|det|elk|every (de)|c/pl
                elk|det|elk|every (het)|n
                iedere|det|ieder|every|c
                alle|det|al|all|pl
                ik|pron|ik|I|1sg
                mij|pron|ik|me (stressed)|1sg obj
                me|pron|me|me / myself|1sg clitic
                jij|pron|jij|you (stressed)|2sg
                jou|pron|jij|you (obj. stressed)|2sg obj
                je|pron|je|you / your|2sg clitic
                u|pron|u|you (formal)|2sg formal
                hij|pron|hij|he|3sg m
                hem|pron|hij|him|3sg m obj
                zij|pron|zij|she / they (stressed)|3
                ze|pron|ze|she / they / them|3 clitic
                wij|pron|wij|we (stressed)|1pl
                we|pron|we|we|1pl clitic
                jullie|pron|jullie|you all / your|2pl
                hen|pron|zij|them (obj.)|3pl obj
                zich|pron|zich|oneself / himself|refl
                wie|pron|wie|who|interrog
                wat|pron|wat|what / some|interrog
                alles|pron|alles|everything|indef
                iets|pron|iets|something|indef
                niets|pron|niets|nothing|neg
                iemand|pron|iemand|someone|indef
                niemand|pron|niemand|no one|neg
                iedereen|pron|iedereen|everyone|indef
                in|prep|in|in / into|
                op|prep|op|on / at|
                aan|prep|aan|at / on / to|
                met|prep|met|met / with|
                voor|prep|voor|for / before / in front|
                naar|prep|naar|to / toward|
                bij|prep|bij|at / near / with|
                van|prep|van|of / from|
                uit|prep|uit|out of / from|
                over|prep|over|about / over|
                tot|prep|tot|until / up to|
                door|prep|door|through / by|
                tegen|prep|tegen|against / to|
                zonder|prep|zonder|without|
                tussen|prep|tussen|between|
                onder|prep|onder|under / among|
                achter|prep|achter|behind|
                naast|prep|naast|next to|
                vlak|adv|vlak|right / just|
                om|prep|om|at [time] / in order (to)|
                te|part|te|to (inf.) / too|inf_marker
                en|conj|en|and|
                maar|conj|maar|but / just|
                want|conj|want|because / for (V2)|
                dus|conj|dus|so / therefore|
                of|conj|of|or / whether|
                omdat|conj_sub|omdat|because (verb-final)|
                als|conj_sub|als|if / when|
                toen|conj_sub|toen|when (past) / then|
                hoewel|conj_sub|hoewel|although|
                zodat|conj_sub|zodat|so that|
                voordat|conj_sub|voordat|before|
                nadat|conj_sub|nadat|after|
                terwijl|conj_sub|terwijl|while|
                niet|adv|niet|not|neg
                nooit|adv|nooit|never|neg
                er|adv|er|there / of it|pron.adv
                hier|adv|hier|here|
                daar|adv|daar|there|
                waar|adv|waar|where / true|
                nu|adv|nu|now|
                dan|adv|dan|then / than|
                ook|adv|ook|also / too|
                nog|adv|nog|still / yet|
                al|adv|al|already|
                heel|adv|heel|very / whole|
                erg|adv|erg|very / badly|
                even|part|even|just / quickly|modal
                toch|part|toch|after all / right?|modal
                wel|part|wel|indeed / fine (opp. niet)|modal
                hoor|part|hoor|(reassuring tag)|modal
                gewoon|part|gewoon|simply / just|modal
                """
            )
            .associate { r -> r[0] to AuxClosedNlSpec(r[1], r[2], r[3], r.getOrElse(4) { "" }) }

    val HET_VERB_ONLY_NEXT =
        setOf(
            "is",
            "was",
            "wordt",
            "werd",
            "heeft",
            "had",
            "kan",
            "zal",
            "zou",
            "moet",
            "gaat",
            "komt",
            "lukt",
        )
    val HET_NON_DET_NEXT =
        setOf(
            "niet",
            "wel",
            "ook",
            "nog",
            "al",
            "er",
            "hier",
            "daar",
            "eens",
            "even",
            "toch",
            "maar",
            "gewoon",
        )
    val DAT_CL_SUBJ_NEXT =
        setOf(
            "ik",
            "je",
            "jij",
            "u",
            "hij",
            "zij",
            "ze",
            "het",
            "'t",
            "we",
            "wij",
            "jullie",
            "er",
            "de",
            "een",
            "dit",
            "deze",
            "die",
            "men",
            "niemand",
            "iedereen",
            "alles",
        )
    val DAT_CONJ_PREV =
        setOf(
            "weet",
            "wist",
            "zeg",
            "zei",
            "zegt",
            "denk",
            "dacht",
            "vind",
            "hoop",
            "zie",
            "zag",
            "gelooft",
            "blij",
            "zeker",
            "om",
            "feit",
            "blijkt",
            "zodat",
            "omdat",
        )
    val AFTER_DET_NL =
        setOf(
            "de",
            "het",
            "'t",
            "een",
            "'n",
            "geen",
            "deze",
            "die",
            "dit",
            "dat",
            "mijn",
            "jouw",
            "je",
            "zijn",
            "z'n",
            "haar",
            "d'r",
            "ons",
            "onze",
            "hun",
            "elke",
            "elk",
            "alle",
            "zo'n",
        )

    fun foldNl(s: String): String {
        val t =
            s.lowercase(Locale.ROOT).trim().replace('’', '\'').replace('ʼ', '\'').replace('‘', '\'')
        return V2GrammarPackEngine.stripNonSpacingMarks(t)
    }

    fun humanNlFeats(feats: String): FeatsResult {
        val parts = feats.split(';').toSet()
        if ("DIM" in parts) {
            val f = mapOf("dim" to "yes", "gen" to "n", "num" to if ("PL" in parts) "pl" else "sg")
            return FeatsResult(f, listOf("nl:dim:je"), "diminutive (het)")
        }
        if ("NFIN" in parts)
            return FeatsResult(mapOf("form" to "inf"), listOf("nl:form:NFIN"), "infinitive")
        if ("V.PTCP" in parts)
            return FeatsResult(mapOf("form" to "ptcp"), listOf("nl:form:PTCP"), "past participle")
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("IMP" in parts) f["mood"] = "imp"
        if ("PST" in parts) {
            f["tense"] = "past"
            cards += "nl:tense:PST"
        } else if ("PRS" in parts) {
            f["tense"] = "pres"
            cards += "nl:tense:PRS"
        }
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        if ("CMPR" in parts) f["deg"] = "cmp" else if ("SPRL" in parts) f["deg"] = "sup"
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(perNum, f["tense"].orEmpty(), f["deg"].orEmpty())
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return FeatsResult(f, cards, lbl)
    }

    fun parsePronominalAdverbNl(norm: String): PronAdvHit? {
        for (base in PRON_ADV_BASES) {
            if (norm.startsWith(base) && norm.length > base.length + 1) {
                val rest = norm.substring(base.length)
                val pGl = PRON_ADV_PREPS[rest] ?: continue
                return PronAdvHit(base, rest, PRON_ADV_BASE_GLOSS[base].orEmpty(), pGl)
            }
        }
        return null
    }

    fun diminutiveCandidatesNl(norm: String): Pair<Boolean, List<Pair<String, String>>> {
        if (norm.length < 5 || (!norm.endsWith("je") && !norm.endsWith("jes")))
            return false to emptyList()
        val isPl = norm.endsWith("jes")
        val core = if (isPl) norm.dropLast(1) else norm
        val cands = mutableListOf<Pair<String, String>>()
        if (core.endsWith("etje") && core.length >= 6) {
            val st = core.dropLast(4)
            cands += st to "etje"
            if (st.length >= 3 && st[st.lastIndex] == st[st.lastIndex - 1])
                cands += st.dropLast(1) to "etje"
        }
        if (core.endsWith("nkje") && core.length >= 6) cands += (core.dropLast(4) + "ng") to "kje"
        for (suf in listOf("pje", "tje", "je")) {
            if (core.endsWith(suf) && core.length - suf.length >= 3) {
                val st = core.dropLast(suf.length)
                cands += st to suf
                if (st.length >= 3 && st.takeLast(2) in setOf("aa", "ee", "oo", "uu")) {
                    cands += st.dropLast(1) to suf
                }
            }
        }
        return isPl to cands
    }

    fun splitCompoundDpNl(
        norm: String,
        getLex: (String) -> List<GrammarLexRow>,
    ): List<Pair<String, GrammarLexRow>>? {
        val n = norm.length
        if (n < 7 || n > 34) return null
        val score = DoubleArray(n + 1) { -1e9 }
        val prev = IntArray(n + 1) { -1 }
        val subs = arrayOfNulls<String>(n + 1)
        val rows = arrayOfNulls<GrammarLexRow>(n + 1)
        score[0] = 0.0
        for (i in 0 until n) {
            if (score[i] <= -1e8) continue
            for (len in minOf(16, n - i) downTo 3) {
                val sub = norm.substring(i, i + len)
                val top = matchCompoundPieceNl(sub, i + len == n, getLex) ?: continue
                val sc = len * len * 1.4 + if (top.pos == "noun") 1.6 else 0.0
                if (score[i] + sc > score[i + len]) {
                    score[i + len] = score[i] + sc
                    prev[i + len] = i
                    subs[i + len] = sub
                    rows[i + len] = top
                }
                for (link in listOf("en", "s", "e")) {
                    val end = i + len + link.length
                    if (end < n - 2 && norm.regionMatches(i + len, link, 0, link.length)) {
                        if (score[i] + sc - 0.5 > score[end]) {
                            score[end] = score[i] + sc - 0.5
                            prev[end] = i
                            subs[end] = sub
                            rows[end] = top
                        }
                    }
                }
            }
        }
        if (score[n] <= -1e8) return null
        val out = mutableListOf<Pair<String, GrammarLexRow>>()
        var cur = n
        while (cur > 0) {
            val p = prev[cur]
            val sub = subs[cur]
            val row = rows[cur]
            if (p < 0 || sub == null || row == null) return null
            out += sub to row
            cur = p
        }
        out.reverse()
        return if (out.size in 2..4) out else null
    }

    private fun matchCompoundPieceNl(
        sub: String,
        atEnd: Boolean,
        getLex: (String) -> List<GrammarLexRow>,
    ): GrammarLexRow? {
        val direct =
            getLex(sub).firstOrNull {
                it.pos in setOf("noun", "adj", "verb") && it.freqRank < 85_000
            }
        if (direct != null) return direct
        if (atEnd && sub.endsWith("en") && sub.length >= 5) {
            for (cand in listOf(sub.dropLast(2), sub.dropLast(1))) {
                val hit = getLex(cand).firstOrNull { it.pos == "noun" && it.freqRank < 85_000 }
                if (hit != null) return hit
            }
        }
        return null
    }

    fun detectConstructionsNl(
        tokens: MutableList<UniversalToken>,
        sepPrefixSet: Set<String>,
        sepCard: UniversalCard?,
        getLex: (String) -> List<GrammarLexRow>,
    ): List<ClauseBracket> {
        val clauses = mutableListOf(mutableListOf<Int>())
        for (idx in tokens.indices) {
            val t = tokens[idx]
            if (t.kind == "punct" && t.raw in END_PUNCTS_NL) {
                if (clauses.last().isNotEmpty()) clauses += mutableListOf<Int>()
            } else if (t.kind == "word") {
                clauses.last() += idx
            }
        }
        val out = mutableListOf<ClauseBracket>()
        for (cl in clauses) {
            if (cl.size < 2) continue
            detectSeparableVerb(tokens, cl, sepPrefixSet, sepCard, getLex)?.let { out += it }
            detectAanHet(tokens, cl)?.let { out += it }
            detectPerfectBracket(tokens, cl)?.let { out += it }
            detectSplitPronAdv(tokens, cl)?.let { out += it }
        }
        return out
    }

    private fun detectSeparableVerb(
        tokens: MutableList<UniversalToken>,
        cl: List<Int>,
        sepPrefixSet: Set<String>,
        sepCard: UniversalCard?,
        getLex: (String) -> List<GrammarLexRow>,
    ): ClauseBracket? {
        for (posP in cl.lastIndex downTo 1) {
            val idxP = cl[posP]
            val candPref = foldNl(tokens[idxP].raw)
            if (candPref !in sepPrefixSet) continue
            if (posP + 1 < cl.size) {
                val nxt = tokens[cl[posP + 1]]
                val nxtPos = nxt.primary?.pos.orEmpty()
                if (
                    nxtPos in setOf("det", "noun", "propn", "pron", "adj") &&
                        foldNl(nxt.raw) != "te"
                )
                    continue
            }
            if (posP + 2 < cl.size && foldNl(tokens[cl[posP + 1]].raw) == "te") {
                val infT = tokens[cl[posP + 2]]
                val comb = candPref + foldNl(infT.primary?.lemma ?: infT.raw)
                if (getLex(comb).isNotEmpty()) {
                    applySepCard(tokens, idxP, sepCard, replaceCards = true, setSubpos = false)
                    return ClauseBracket(
                        type = "separable_verb",
                        shortLabel = "$candPref+te",
                        label = "Separable te-infinitive ($comb)",
                        surface = "${tokens[idxP].raw} te ${infT.raw}",
                        explanation = "Infinitive marker “te” tucks inside separable verb “$comb”.",
                    )
                }
            }
            for (posV in 0 until posP) {
                val idxV = cl[posV]
                val vp = tokens[idxV].primary ?: continue
                if (vp.pos != "verb") continue
                val comb = candPref + foldNl(vp.lemma)
                val combRow = getLex(comb).firstOrNull { it.pos == "verb" } ?: continue
                applySepCard(tokens, idxP, sepCard, replaceCards = true, setSubpos = true)
                applySepCard(tokens, idxV, sepCard, replaceCards = false, setSubpos = false)
                return ClauseBracket(
                    type = "separable_verb",
                    shortLabel = "$candPref…",
                    label = "Separable verb (${combRow.lemma})",
                    surface = "${tokens[idxV].raw} … ${tokens[idxP].raw}",
                    explanation =
                        "Stressed prefix “$candPref” detached from “${combRow.lemma}” (${combRow.shortGloss}) and moved to the end of the clause.",
                )
            }
        }
        return null
    }

    private fun applySepCard(
        tokens: MutableList<UniversalToken>,
        tokIdx: Int,
        sepCard: UniversalCard?,
        replaceCards: Boolean,
        setSubpos: Boolean,
    ) {
        if (sepCard == null) return
        val tok = tokens[tokIdx]
        val prim = tok.primary ?: return
        val newCards =
            if (replaceCards) listOf(sepCard)
            else listOf(sepCard) + prim.cards.filter { it.cardId != "nl:sep_verb" }
        val newPos = if (replaceCards) "part" else prim.pos
        val newSub = if (setSubpos) "sep. prefix" else prim.subpos
        tokens[tokIdx] =
            tok.copy(primary = prim.copy(pos = newPos, subpos = newSub, cards = newCards))
    }

    private fun detectAanHet(tokens: List<UniversalToken>, cl: List<Int>): ClauseBracket? {
        for (i in 0 until cl.size - 2) {
            if (foldNl(tokens[cl[i]].raw) == "aan" && foldNl(tokens[cl[i + 1]].raw) == "het") {
                val vTail = tokens[cl[i + 2]]
                if (foldNl(vTail.raw).endsWith("en")) {
                    return ClauseBracket(
                        type = "aan_het_progressive",
                        shortLabel = "aan het",
                        label = "Dutch progressive (aan het ${vTail.raw})",
                        surface = "aan het ${vTail.raw}",
                        explanation =
                            "“zijn + aan het + ${vTail.raw}” expresses an action actively underway right now.",
                    )
                }
            }
        }
        return null
    }

    private fun detectPerfectBracket(tokens: List<UniversalToken>, cl: List<Int>): ClauseBracket? {
        val auxIdx =
            cl.dropLast(1).firstOrNull { tokens[it].primary?.lemma in setOf("hebben", "zijn") }
                ?: return null
        val ptcpIdx =
            cl.drop(1).lastOrNull { tokens[it].primary?.features?.get("form") == "ptcp" }
                ?: return null
        if (auxIdx == ptcpIdx) return null
        val auxT = tokens[auxIdx]
        val ptcpT = tokens[ptcpIdx]
        return ClauseBracket(
            type = "perfect_bracket",
            shortLabel = "perfectum",
            label = "Perfect bracket (${auxT.raw} … ${ptcpT.raw})",
            surface = "${auxT.raw} … ${ptcpT.raw}",
            explanation =
                "Dutch spoken past pairs ${auxT.primary?.lemma.orEmpty()} in slot 2 with clause-final participle “${ptcpT.raw}”.",
        )
    }

    private fun detectSplitPronAdv(tokens: List<UniversalToken>, cl: List<Int>): ClauseBracket? {
        val erPos = cl.indexOfFirst {
            foldNl(tokens[it].raw) in setOf("er", "waar", "daar", "hier")
        }
        if (erPos < 0) return null
        val erRaw = tokens[cl[erPos]].raw
        val erNorm = foldNl(erRaw)
        for (j in cl.lastIndex downTo erPos + 1) {
            val pRaw = tokens[cl[j]].raw
            val pStr = foldNl(pRaw)
            if (pStr in setOf("mee", "toe") || (pStr in PRON_ADV_PREPS && j == cl.lastIndex)) {
                return ClauseBracket(
                    type = "split_pronominal_adverb",
                    shortLabel = "$erNorm…$pStr",
                    label = "Split pronominal adverb ($erNorm$pStr)",
                    surface = "$erRaw … $pRaw",
                    explanation =
                        "Pronominal adverb “$erNorm$pStr” split across the clause around intervening modifiers.",
                )
            }
        }
        return null
    }

    private val END_PUNCTS_NL = setOf(".", "!", "?", ";")
}
