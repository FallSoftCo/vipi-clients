package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.EnGrammarRules.DET_LIKE
import co.fallsoft.vipi.immersion.EnGrammarRules.OBJ_PRON
import co.fallsoft.vipi.immersion.EnGrammarRules.PHRASAL_PARTICLES
import co.fallsoft.vipi.immersion.EnGrammarRules.SUBJ_PRON
import co.fallsoft.vipi.immersion.EnGrammarRules.foldEn
import java.util.Locale

/**
 * Separable phrasal verb, semi-modal, aspect, passive, and do-support detector for English (`en`).
 */
internal class EnGrammarSyntax(
    private val host: EnGrammarAnalyzer,
    private val phrasalMap: Map<String, List<V2PhrasalRule>>,
) {
    private val perfMid =
        setOf("not", "n't", "already", "never", "ever", "just", "also", "always", "still")
    private val beMid = setOf("not", "n't", "already", "still", "just", "currently", "now")

    fun detectConstructions(
        tokens: MutableList<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        detectPhrasalVerbs(tokens, wordIdxs, out)
        detectSemiModals(tokens, wordIdxs, out)
        detectAspectPassiveAndDo(tokens, wordIdxs, out)
        return out
    }

    private fun detectPhrasalVerbs(
        tokens: MutableList<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        val usedParticles = HashSet<Int>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val p = tokens[wi].primary ?: continue
            val vLem = p.lemma.lowercase(Locale.ROOT)
            val rules = if (p.pos == "verb") phrasalMap[vLem] else null
            if (rules == null) continue
            for (rule in rules) {
                val matched = matchPhrasalRule(tokens, wordIdxs, k, wi, rule) ?: continue
                val (endWi, wasSplit) = matched
                if (!usedParticles.add(endWi)) continue
                applyPhrasalUpgrade(tokens, wi, endWi, vLem, p, rule, wasSplit, out)
                break
            }
        }
    }

    private fun applyPhrasalUpgrade(
        tokens: MutableList<UniversalToken>,
        wi: Int,
        endWi: Int,
        vLem: String,
        verbPrimary: UniversalEntry,
        rule: V2PhrasalRule,
        wasSplit: Boolean,
        out: MutableList<ClauseBracket>,
    ) {
        val pvCard = host.cardById(rule.cardId)
        val partP = tokens[endWi].primary
        if (partP != null && rule.partWords.size == 1 && rule.partWords[0] in PHRASAL_PARTICLES) {
            val updCards =
                if (pvCard != null && partP.cards.none { it.cardId == rule.cardId })
                    listOf(pvCard) + partP.cards
                else partP.cards
            tokens[endWi] =
                tokens[endWi].copy(
                    primary =
                        partP.copy(pos = "part", subpos = "phrasal particle", cards = updCards)
                )
        }
        if (pvCard != null && verbPrimary.cards.none { it.cardId == rule.cardId }) {
            tokens[wi] =
                tokens[wi].copy(
                    primary = verbPrimary.copy(cards = listOf(pvCard) + verbPrimary.cards)
                )
        }
        val joinedPart = rule.partWords.joinToString(" ")
        val disp =
            if (wasSplit) "${tokens[wi].raw} … $joinedPart" else "${tokens[wi].raw} $joinedPart"
        val expl =
            if (wasSplit)
                "Separable phrasal verb “$vLem $joinedPart” (${rule.gloss}) split around its object!"
            else "Phrasal verb “$vLem $joinedPart” meaning “${rule.gloss}”."
        out +=
            ClauseBracket(
                type = "phrasal_verb",
                shortLabel = if (wasSplit) "phrasal (split)" else "phrasal verb",
                label = "Phrasal verb ($vLem $joinedPart = ${rule.gloss})",
                surface = disp,
                explanation = expl,
                startIdx = wi,
                endIdx = endWi,
            )
    }

    private fun matchPhrasalRule(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        rule: V2PhrasalRule,
    ): Pair<Int, Boolean>? {
        val plen = rule.partWords.size
        if (k + plen < wordIdxs.size) {
            val adj = (0 until plen).map { foldEn(tokens[wordIdxs[k + 1 + it]].raw) }
            if (adj == rule.partWords) return wordIdxs[k + plen] to false
        }
        if (!rule.isSeparable || plen != 1) return null
        for (gap in 1..4) {
            if (k + 1 + gap >= wordIdxs.size) break
            val candWi = wordIdxs[k + 1 + gap]
            if (tokens.subList(wi + 1, candWi).any { it.kind == "punct" }) break
            val midPos = tokens[wordIdxs[k + gap]].primary?.pos
            if (midPos in setOf("verb", "aux", "conj", "conj_sub")) break
            if (foldEn(tokens[candWi].raw) == rule.partWords[0]) {
                val nxtAfter =
                    if (k + 2 + gap < wordIdxs.size) foldEn(tokens[wordIdxs[k + 2 + gap]].raw)
                    else ""
                val firstObjPron = foldEn(tokens[wordIdxs[k + 1]].raw) in OBJ_PRON && gap == 1
                if (firstObjPron || nxtAfter.isEmpty() || nxtAfter !in DET_LIKE)
                    return candWi to true
            }
        }
        return null
    }

    private fun detectSemiModals(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        for (k in 0 until wordIdxs.size - 2) {
            val wi1 = wordIdxs[k]
            val wi2 = wordIdxs[k + 1]
            val wi3 = wordIdxs[k + 2]
            val w1 = foldEn(tokens[wi1].raw)
            val w2 = foldEn(tokens[wi2].raw)
            val prevLem = if (k > 0) tokens[wordIdxs[k - 1]].primary?.lemma.orEmpty() else ""
            if (w1 == "used" && w2 == "to") {
                if (
                    prevLem == "be" || prevLem == "get" || foldEn(tokens[wi3].raw).endsWith("ing")
                ) {
                    out +=
                        ClauseBracket(
                            "be_used_to",
                            "accustomed",
                            "Accustomed to (be/get used to + noun/-ing)",
                            "${tokens[wi1].raw} to ${tokens[wi3].raw}",
                            "After be/get, ‘used to’ means ‘accustomed to’ (+ noun or -ing).",
                            wi1,
                            wi3,
                        )
                } else if (host.canBeBaseVerb(tokens[wi3].raw)) {
                    out +=
                        ClauseBracket(
                            "semi_modal",
                            "used to",
                            "Past habit semi-modal (used to ${tokens[wi3].raw})",
                            "used to ${tokens[wi3].raw}",
                            "‘used to + bare verb’ marks a past habit or state no longer true now.",
                            wi1,
                            wi3,
                        )
                }
            } else if ((w1 == "had" || w1 == "'d") && w2 == "better") {
                out +=
                    ClauseBracket(
                        "semi_modal",
                        "had better",
                        "Strong warning semi-modal (${tokens[wi1].raw} better)",
                        "${tokens[wi1].raw} better ${tokens[wi3].raw}",
                        "‘had better + bare verb’ gives urgent advice warning of bad consequences.",
                        wi1,
                        wi3,
                    )
            } else if ((w1 == "would" || w1 == "'d") && w2 == "rather") {
                out +=
                    ClauseBracket(
                        "semi_modal",
                        "would rather",
                        "Preference semi-modal (${tokens[wi1].raw} rather)",
                        "${tokens[wi1].raw} rather ${tokens[wi3].raw}",
                        "‘would rather + bare verb’ expresses direct preference.",
                        wi1,
                        wi3,
                    )
            }
        }
    }

    private fun detectAspectPassiveAndDo(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        val perfProgCovered = HashSet<Int>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary ?: continue
            when {
                p1.lemma == "have" && p1.pos == "aux" ->
                    appendHaveConstruction(tokens, wordIdxs, k, wi, perfProgCovered, out)
                p1.lemma == "be" && wi !in perfProgCovered && k + 1 < wordIdxs.size -> {
                    var m = k + 1
                    while (
                        m < minOf(k + 3, wordIdxs.size) && foldEn(tokens[wordIdxs[m]].raw) in beMid
                    ) m++
                    if (m < wordIdxs.size) appendBeConstruction(tokens, wordIdxs, wi, m, out)
                }
                p1.lemma == "do" && p1.pos == "aux" ->
                    appendDoSupportConstruction(tokens, wordIdxs, k, wi, out)
            }
        }
    }

    private fun appendHaveConstruction(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        perfProgCovered: MutableSet<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        var m = k + 1
        while (m < minOf(k + 4, wordIdxs.size) && foldEn(tokens[wordIdxs[m]].raw) in perfMid) m++
        if (m >= wordIdxs.size) return
        val wj = wordIdxs[m]
        if (
            foldEn(tokens[wj].raw) == "been" &&
                m + 1 < wordIdxs.size &&
                foldEn(tokens[wordIdxs[m + 1]].raw).endsWith("ing")
        ) {
            val wk = wordIdxs[m + 1]
            perfProgCovered.addAll(listOf(wi, wj, wk))
            out +=
                ClauseBracket(
                    "present_perfect_continuous",
                    "have been -ing",
                    "Perfect continuous (${tokens[wi].raw} … been ${tokens[wk].raw})",
                    "${tokens[wi].raw} been ${tokens[wk].raw}",
                    "‘have/has been + -ing’ links ongoing duration from the past right up to now!",
                    wi,
                    wk,
                )
        } else if (host.isPastParticiple(tokens[wj].raw)) {
            val isPp = foldEn(tokens[wi].raw) in setOf("had", "'d")
            val surf =
                if (m > k + 1) "${tokens[wi].raw} … ${tokens[wj].raw}"
                else "${tokens[wi].raw} ${tokens[wj].raw}"
            out +=
                ClauseBracket(
                    if (isPp) "past_perfect" else "present_perfect",
                    if (isPp) "had + V3" else "have + V3",
                    "${if (isPp) "Past" else "Present"} perfect (${tokens[wi].raw} + ${tokens[wj].raw})",
                    surf,
                    if (isPp) "Past perfect (‘had + V3’) precedes another past event."
                    else "Present perfect (‘have/has + V3’) links a past event or duration to now.",
                    wi,
                    wj,
                )
        }
    }

    private fun appendDoSupportConstruction(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        out: MutableList<ClauseBracket>,
    ) {
        for (m in (k + 1) until minOf(k + 4, wordIdxs.size)) {
            val wj = wordIdxs[m]
            val w2n = foldEn(tokens[wj].raw)
            if (w2n == "not" || w2n == "n't" || w2n in SUBJ_PRON || w2n in DET_LIKE) continue
            if (tokens[wj].primary?.pos == "verb") {
                out +=
                    ClauseBracket(
                        "do_support",
                        "do-support",
                        "Do-support bracket (${tokens[wi].raw} … ${tokens[wj].raw})",
                        "${tokens[wi].raw} … ${tokens[wj].raw}",
                        "Helper “${tokens[wi].raw}” carries tense/negation/question while “${tokens[wj].raw}” stays in bare base form!",
                        wi,
                        wj,
                    )
            }
            break
        }
    }

    private fun appendBeConstruction(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        wi: Int,
        m: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val wj = wordIdxs[m]
        val p2 = tokens[wj].primary
        val w2n = foldEn(tokens[wj].raw)
        if (
            w2n == "being" &&
                m + 1 < wordIdxs.size &&
                host.isPastParticiple(tokens[wordIdxs[m + 1]].raw)
        ) {
            val wk = wordIdxs[m + 1]
            out +=
                ClauseBracket(
                    "passive_voice",
                    "passive prog.",
                    "Progressive passive (${tokens[wi].raw} being ${tokens[wk].raw})",
                    "${tokens[wi].raw} being ${tokens[wk].raw}",
                    "Ongoing passive (‘be + being + past participle’).",
                    wi,
                    wk,
                )
        } else if (p2?.features?.get("form") == "ing" && p2.pos == "verb") {
            out +=
                ClauseBracket(
                    "progressive",
                    "be + -ing",
                    "Progressive aspect (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "‘be + -ing’ marks an action underway right now.",
                    wi,
                    wj,
                )
        } else if (
            p2?.pos == "verb" &&
                (p2.features["form"] == "ptcp" || host.isPastParticiple(tokens[wj].raw)) &&
                w2n != "been" &&
                w2n != "gone"
        ) {
            out +=
                ClauseBracket(
                    "passive_voice",
                    "passive",
                    "Passive voice (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Passive voice (‘be + past participle’) places the receiver in subject slot.",
                    wi,
                    wj,
                )
        }
    }
}
