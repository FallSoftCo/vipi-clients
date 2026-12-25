package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.UrGrammarRules.COMPOUND_POSTP_TAILS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.LIGHT_VERBS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.MODAL_LEMMAS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.POSTPOSITIONS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.VECTOR_LEMMAS_UR
import co.fallsoft.vipi.immersion.UrGrammarRules.foldUr

/** Clause-level construction & آداب register detector for Urdu (`ur`). */
internal object UrGrammarSyntax {
    private val CP_LEADS = setOf("کے", "کی", "میرے", "تمہارے", "ہمارے")
    private val NON_LIGHT_HOSTS = setOf("میں", "تم", "آپ", "یہ", "وہ", "ہم", "آج", "کل")

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): MutableList<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        var neWi = -1
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary
            val w1n = foldUr(tokens[wi].raw)
            val f1 = p1?.features.orEmpty()
            if (w1n == "نے") neWi = if (k > 0) wordIdxs[k - 1] else wi
            if (f1["aspect"] == "pfv" && p1?.pos == "verb" && neWi in 0 until wi) {
                out +=
                    ClauseBracket(
                        "ergative_ne_agreement",
                        "نے + obj-verb",
                        "Ergative نے past agreement (${tokens[neWi].raw} نے … ${tokens[wi].raw})",
                        "${tokens[neWi].raw} نے … ${tokens[wi].raw}",
                        "Ergative نے blocks subject agreement, so perfective “${tokens[wi].raw}” (${p1.lemma}) agrees with the unmarked direct object.",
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
        val w2n = foldUr(tokens[wj].raw)

        if (f1["izafat"] == "yes") {
            out +=
                ClauseBracket(
                    "perso_arabic_izafat",
                    "اضافت (-e)",
                    "Perso-Arabic izafat (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Head-first Perso-Arabic izafat (-e) links “${tokens[wi].raw}” directly to “${tokens[wj].raw}”.",
                    wi,
                    wj,
                )
        }
        if (w1n in CP_LEADS && w2n in COMPOUND_POSTP_TAILS_UR) {
            val endWi =
                if (
                    (w2n == "بارے" || w2n == "وجہ") &&
                        k + 2 < wordIdxs.size &&
                        foldUr(tokens[wordIdxs[k + 2]].raw) in setOf("میں", "سے")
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
                    "کے + postp",
                    "Compound postposition ($surfCp)",
                    surfCp,
                    "Two-part Urdu postposition “$surfCp” governing the oblique case.",
                    wi,
                    endWi,
                )
        }
        if (
            f1["case"] == "obl" && p1?.pos in setOf("noun", "adj", "det") && w2n in POSTPOSITIONS_UR
        ) {
            out +=
                ClauseBracket(
                    "oblique_postposition",
                    "obl + postp",
                    "Oblique stem before postposition (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Postposition “${tokens[wj].raw}” shifts “${tokens[wi].raw}” (${p1?.lemma}) into its oblique form.",
                    wi,
                    wj,
                )
        }
        appendVerbAndLightConstructions(tokens, wordIdxs, k, wi, wj, w1n, w2n, p1, p2, f1, out)
    }

    private fun appendVerbAndLightConstructions(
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
        if (p1?.pos == "verb" && w2n in setOf("گا", "گی", "گے")) {
            out +=
                ClauseBracket(
                    "future_ga",
                    "subj + گا",
                    "Spaced future construction (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Urdu writes agreeing future marker “${tokens[wj].raw}” as a separate word after subjunctive “${tokens[wi].raw}”.",
                    wi,
                    wj,
                )
        }
        if (p1?.pos == "verb" && w2n in setOf("رہا", "رہی", "رہے")) {
            val endWi =
                if (k + 2 < wordIdxs.size && tokens[wordIdxs[k + 2]].primary?.lemma == "ہونا")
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
                    "رہا prog.",
                    "Progressive aspect ($surfPr)",
                    surfPr,
                    "Bare verb stem “${tokens[wi].raw}” + agreeing “${tokens[wj].raw}” marks live ongoing action.",
                    wi,
                    endWi,
                )
        }
        appendModalPassiveOrLight(tokens, wi, wj, w1n, w2n, p1, p2, f1, out)
    }

    private fun appendModalPassiveOrLight(
        tokens: List<UniversalToken>,
        wi: Int,
        wj: Int,
        w1n: String,
        w2n: String,
        p1: UniversalEntry?,
        p2: UniversalEntry?,
        f1: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        when {
            p1?.pos == "verb" && f1["form"] == "stem" && p2?.lemma in MODAL_LEMMAS_UR ->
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
            p1?.pos == "verb" && f1["aspect"] == "pfv" && p2?.lemma == "جانا" ->
                out +=
                    ClauseBracket(
                        "passive_jana",
                        "passive",
                        "Passive voice (${tokens[wi].raw} ${tokens[wj].raw})",
                        "${tokens[wi].raw} ${tokens[wj].raw}",
                        "Perfective participle “${tokens[wi].raw}” + جانا (“${tokens[wj].raw}”) forms the Urdu passive.",
                        wi,
                        wj,
                    )
            p1?.pos == "verb" &&
                (f1["form"] == "stem" || foldUr(p1.lemma) == "${w1n}نا") &&
                p2?.lemma in VECTOR_LEMMAS_UR ->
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
            (p1?.pos == "noun" || p1?.pos == "adj") &&
                w1n !in NON_LIGHT_HOSTS &&
                f1["izafat"] == null &&
                p2?.pos == "verb" &&
                p2.lemma in LIGHT_VERBS_UR ->
                out +=
                    ClauseBracket(
                        "compound_light_verb",
                        "مرکب فعل",
                        "Compound light verb (${tokens[wi].raw} + ${p2.lemma})",
                        "${tokens[wi].raw} ${tokens[wj].raw}",
                        "Noun/adjective “${tokens[wi].raw}” pairs with light verb “${p2.lemma}” (“${tokens[wj].raw}”).",
                        wi,
                        wj,
                    )
        }
        if (
            p1?.pos == "verb" &&
                w1n.endsWith("نا") &&
                (p2?.lemma in setOf("چاہیے", "پڑنا") || w2n in setOf("ہے", "تھا"))
        ) {
            out +=
                ClauseBracket(
                    "dative_compulsion",
                    "کو + -نا",
                    "Obligation / advice (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Dative کو subject + infinitive “${tokens[wi].raw}” + “${tokens[wj].raw}” expresses ‘should / have to’.",
                    wi,
                    wj,
                )
        }
    }
}
