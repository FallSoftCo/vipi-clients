package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.HiGrammarRules.COMPOUND_POSTP_TAILS_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.MODAL_LEMMAS_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.POSTPOSITIONS_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.VECTOR_LEMMAS_HI
import co.fallsoft.vipi.immersion.HiGrammarRules.foldHi

/** Clause-level construction & register bracket detector for Hindi (`hi`). */
internal object HiGrammarSyntax {
    private val CP_LEADS = setOf("के", "की", "मेरे", "तुम्हारे", "आपके", "उसके", "हमारे")

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): MutableList<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        var neWi = -1
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary
            val w1n = foldHi(tokens[wi].raw)
            val f1 = p1?.features.orEmpty()
            if (w1n == "ने" || f1["case"] == "erg") {
                neWi = if (w1n == "ने" && k > 0) wordIdxs[k - 1] else wi
            }
            if (f1["aspect"] == "pfv" && p1?.pos == "verb" && neWi in 0 until wi) {
                out +=
                    ClauseBracket(
                        "ergative_ne_agreement",
                        "ने + obj-verb",
                        "Ergative ने past agreement (${tokens[neWi].raw} … ${tokens[wi].raw})",
                        "${tokens[neWi].raw} … ${tokens[wi].raw}",
                        "Ergative ने blocks agreement with the subject, so perfective “${tokens[wi].raw}” (${p1.lemma}) agrees with the unmarked direct object (or defaults to m.sg).",
                        neWi,
                        wi,
                    )
                neWi = -1
            }
            if (k + 1 < wordIdxs.size) {
                appendPairConstructions(tokens, wordIdxs, k, wi, w1n, p1, f1, out)
            }
        }
        return out
    }

    private fun appendPairConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        w1n: String,
        p1: UniversalEntry?,
        f1: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        val wj = wordIdxs[k + 1]
        val p2 = tokens[wj].primary
        val w2n = foldHi(tokens[wj].raw)

        if (w1n in CP_LEADS && w2n in COMPOUND_POSTP_TAILS_HI) {
            val endWi =
                if (
                    w2n in setOf("बारे", "संबंध", "वजह") &&
                        k + 2 < wordIdxs.size &&
                        foldHi(tokens[wordIdxs[k + 2]].raw) in setOf("में", "से")
                )
                    wordIdxs[k + 2]
                else wj
            val surfCp =
                tokens
                    .subList(wi, endWi + 1)
                    .filter { it.kind == "word" }
                    .joinToString(" ") { it.raw }
            out +=
                ClauseBracket(
                    "compound_postposition",
                    "के + postp",
                    "Compound postposition ($surfCp)",
                    surfCp,
                    "Multi-word Hindi postposition “$surfCp” putting the preceding noun phrase in the oblique case.",
                    wi,
                    endWi,
                )
        }
        if (
            f1["case"] == "obl" && p1?.pos in setOf("noun", "adj", "det") && w2n in POSTPOSITIONS_HI
        ) {
            out +=
                ClauseBracket(
                    "oblique_postposition",
                    "obl + postp",
                    "Oblique stem before postposition (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Postposition “${tokens[wj].raw}” triggers the oblique form “${tokens[wi].raw}” (from ${p1?.lemma}).",
                    wi,
                    wj,
                )
        }
        appendVerbPairConstructions(tokens, wordIdxs, k, wi, wj, w1n, w2n, p1, p2, f1, out)
    }

    private fun appendVerbPairConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        wj: Int,
        w1n: String,
        w2n: String,
        p1: UniversalEntry?,
        p2: UniversalEntry?,
        f1: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        if (p1?.pos != "verb") return
        if (w2n in setOf("रहा", "रही", "रहे")) {
            val endWi =
                if (k + 2 < wordIdxs.size && tokens[wordIdxs[k + 2]].primary?.lemma == "होना")
                    wordIdxs[k + 2]
                else wj
            val surfPr =
                tokens
                    .subList(wi, endWi + 1)
                    .filter { it.kind == "word" }
                    .joinToString(" ") { it.raw }
            out +=
                ClauseBracket(
                    "progressive_raha",
                    "रहा prog.",
                    "Progressive aspect ($surfPr)",
                    surfPr,
                    "Bare verb stem “${tokens[wi].raw}” + agreeing “${tokens[wj].raw}” marks an action happening right now.",
                    wi,
                    endWi,
                )
        }
        when {
            f1["form"] == "stem" && p2?.lemma in MODAL_LEMMAS_HI ->
                out +=
                    ClauseBracket(
                        "modal_sakna_chukna",
                        "stem+modal",
                        "Modal construction (${tokens[wi].raw} ${tokens[wj].raw})",
                        "${tokens[wi].raw} ${tokens[wj].raw}",
                        "Bare stem “${tokens[wi].raw}” + modal “${p2?.lemma}” (“${tokens[wj].raw}”).",
                        wi,
                        wj,
                    )
            f1["aspect"] == "pfv" && p2?.lemma == "जाना" ->
                out +=
                    ClauseBracket(
                        "passive_jana",
                        "passive",
                        "Passive voice (${tokens[wi].raw} ${tokens[wj].raw})",
                        "${tokens[wi].raw} ${tokens[wj].raw}",
                        "Perfective participle “${tokens[wi].raw}” + जाना (“${tokens[wj].raw}”) forms the Hindi passive.",
                        wi,
                        wj,
                    )
            (f1["form"] == "stem" || foldHi(p1.lemma) == "${w1n}ना") &&
                p2?.lemma in VECTOR_LEMMAS_HI ->
                out +=
                    ClauseBracket(
                        "vector_compound_verb",
                        "vector verb",
                        "Vector compound verb (${tokens[wi].raw} ${tokens[wj].raw})",
                        "${tokens[wi].raw} ${tokens[wj].raw}",
                        "Bare stem “${tokens[wi].raw}” + vector verb “${p2?.lemma}” (“${tokens[wj].raw}”) shades completion/direction.",
                        wi,
                        wj,
                    )
        }
        if (
            w1n.endsWith("ना") &&
                (p2?.lemma in setOf("चाहिए", "पड़ना") || w2n in setOf("है", "था", "होगा"))
        ) {
            out +=
                ClauseBracket(
                    "dative_compulsion",
                    "को + -ना",
                    "Obligation / advice (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Dative को experiencer + infinitive “${tokens[wi].raw}” + “${tokens[wj].raw}” expresses ‘should / have to’.",
                    wi,
                    wj,
                )
        }
    }
}
