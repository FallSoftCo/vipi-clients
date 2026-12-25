package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.HeGrammarRules.HUF_PAST_SUFFIXES
import co.fallsoft.vipi.immersion.HeGrammarRules.HUF_PRES_SUFFIXES
import co.fallsoft.vipi.immersion.HeGrammarRules.fixFinalHe
import co.fallsoft.vipi.immersion.HeGrammarRules.foldHe
import java.util.Locale

/**
 * Productive Pu’al / Huf’al / nominal suffix trials and clause construction detector for Hebrew
 * (`he`).
 */
internal object HeGrammarSyntax {
    private val CONSTRUCT_HEADS =
        setOf("בית", "בתי", "תחנת", "מדינת", "עורכי", "חדרי", "כרטיס", "בני", "אנשי", "ראש")

    private data class HeSufTrial(
        val stem: String,
        val suf: String,
        val label: String,
        val feats: Map<String, String>,
        val cardId: String,
    )

    fun lookupProductive(
        host: HeGrammarAnalyzer,
        stemNorm: String,
        rawDisplay: String,
    ): UniversalEntry? {
        tryProductivePual(host, stemNorm, rawDisplay)?.let {
            return it
        }
        tryProductiveHufal(host, stemNorm, rawDisplay)?.let {
            return it
        }
        return tryProductiveNominalSuffix(host, stemNorm, rawDisplay)
    }

    private fun tryProductivePual(
        host: HeGrammarAnalyzer,
        stemNorm: String,
        rawDisplay: String,
    ): UniversalEntry? {
        if (stemNorm.length < 5 || stemNorm[0] != 'מ' || stemNorm[2] != 'ו') return null
        var pSuf = ""
        var pGen = "m"
        var pNum = "sg"
        var corePu = stemNorm
        when {
            stemNorm.endsWith("ים") && stemNorm.length >= 7 -> {
                corePu = fixFinalHe(stemNorm.dropLast(2))
                pSuf = "ים"
                pNum = "pl"
            }
            stemNorm.endsWith("ות") && stemNorm.length >= 7 -> {
                corePu = fixFinalHe(stemNorm.dropLast(2))
                pSuf = "ות"
                pGen = "f"
                pNum = "pl"
            }
            stemNorm.endsWith("ת") && stemNorm.length >= 6 -> {
                corePu = fixFinalHe(stemNorm.dropLast(1))
                pSuf = "ת"
                pGen = "f"
            }
        }
        if (corePu.length != 5) return null
        val c1 = corePu[1]
        val c23 = corePu.substring(3)
        val pielCand = fixFinalHe("${c1}י$c23")
        val pualLem = fixFinalHe("${c1}ו$c23")
        val b =
            host.heLex(pielCand).firstOrNull { it.pos == "verb" }
                ?: host.heLex(fixFinalHe("$c1$c23")).firstOrNull {
                    it.pos == "verb" && "pi" in it.subpos.lowercase(Locale.ROOT)
                }
                ?: return null
        val morphs =
            listOf(MorphemePiece(corePu, "${b.shortGloss} (Pu'al)", "verb")) +
                if (pSuf.isNotEmpty()) listOf(MorphemePiece(pSuf, "$pGen.$pNum", "suffix"))
                else emptyList()
        return host.makeEntry(
            V2EntrySpec(
                rawDisplay,
                pualLem,
                "verb",
                "${b.shortGloss} (pass.)".take(18),
                listOf("Pu’al passive participle of ${b.lemma} (${b.shortGloss})"),
                host.cards("he:binyan:pual", "he:tense:PRS"),
                subpos = "Pu'al $pGen.$pNum pres.",
                morphemes = morphs,
                features =
                    mapOf(
                        "binyan" to "Pu'al",
                        "voice" to "pass",
                        "tense" to "pres",
                        "gen" to pGen,
                        "num" to pNum,
                    ),
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Productive Binyan Pu’al passive participle corresponding to Pi’el ${b.lemma}.",
                        extraConcepts = listOf("he:binyanim", "core:passive"),
                    ),
            )
        )
    }

    private fun tryProductiveHufal(
        host: HeGrammarAnalyzer,
        stemNorm: String,
        rawDisplay: String,
    ): UniversalEntry? {
        if (stemNorm.length < 4 || (!stemNorm.startsWith("הו") && !stemNorm.startsWith("מו"))) {
            return null
        }
        val isPast = stemNorm.startsWith("הו")
        val rules = if (isPast) HUF_PAST_SUFFIXES else HUF_PRES_SUFFIXES
        for (rule in rules) {
            if (rule.suffix.isNotEmpty() && !stemNorm.endsWith(rule.suffix)) continue
            val cBody = stemNorm.substring(2, stemNorm.length - rule.suffix.length)
            for (hc in buildHifilCandidates(cBody, rule.suffix)) {
                val b =
                    host.heLex(hc).firstOrNull {
                        it.pos == "verb" &&
                            ("hif" in it.subpos.lowercase(Locale.ROOT) || it.lemma.startsWith("ה"))
                    } ?: continue
                val hufLem =
                    when {
                        b.lemma.endsWith("ה") && cBody.length == 3 && cBody.endsWith("ת") ->
                            "הו${cBody.dropLast(1)}ה"
                        b.lemma.endsWith("ה") && cBody.length == 2 -> "הו${cBody}ה"
                        else -> fixFinalHe("הו$cBody")
                    }
                val coreF = fixFinalHe(stemNorm.substring(0, 2 + cBody.length))
                val morphs =
                    listOf(MorphemePiece(coreF, "${b.shortGloss} (Huf'al)", "verb")) +
                        if (rule.suffix.isNotEmpty())
                            listOf(MorphemePiece(rule.suffix, rule.label, "suffix"))
                        else emptyList()
                val tCid = if (isPast) "he:tense:PST" else "he:tense:PRS"
                return host.makeEntry(
                    V2EntrySpec(
                        rawDisplay,
                        hufLem,
                        "verb",
                        "${b.shortGloss} (pass.)".take(18),
                        listOf("Huf’al passive of ${b.lemma} (${b.shortGloss})"),
                        host.cards("he:binyan:hufal", tCid),
                        subpos = "Huf'al ${rule.label}",
                        morphemes = morphs,
                        features = mapOf("binyan" to "Huf'al", "voice" to "pass") + rule.features,
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Productive Binyan Huf’al passive corresponding to Hif’il ${b.lemma}.",
                                extraConcepts = listOf("he:binyanim", "core:passive"),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun buildHifilCandidates(cBody: String, suffix: String): List<String> =
        when (cBody.length) {
            3 -> {
                val list =
                    mutableListOf(
                        fixFinalHe("ה${cBody.substring(0, 2)}י${cBody.substring(2)}"),
                        fixFinalHe("ה$cBody"),
                    )
                if (suffix == "ה" && cBody.endsWith("ת")) list += "ה${cBody.dropLast(1)}ה"
                list
            }
            2 ->
                listOf(
                    fixFinalHe("ה${cBody[0]}י${cBody[1]}"),
                    fixFinalHe("הו${cBody[0]}י${cBody[1]}"),
                    "ה${cBody}ה",
                )
            else -> emptyList()
        }

    private fun tryProductiveNominalSuffix(
        host: HeGrammarAnalyzer,
        stemNorm: String,
        rawDisplay: String,
    ): UniversalEntry? {
        if (stemNorm.length < 4) return null
        for (tr in buildNominalTrials(stemNorm)) {
            if (tr.stem.length < 2) continue
            val b =
                host.heLex(tr.stem).firstOrNull { it.pos in setOf("noun", "adj", "verb") }
                    ?: continue
            val cl = host.enrichCardsHe(host.cards(tr.cardId), stemNorm, b.pos)
            val extraC =
                if (tr.feats["state"] == "construct") "he:smikhut_construct" else "core:plural"
            return host.makeEntry(
                V2EntrySpec(
                    rawDisplay,
                    b.lemma,
                    b.pos,
                    b.shortGloss,
                    V2GrammarPackEngine.splitSenses(b.senses, 3),
                    cl,
                    subpos = tr.label,
                    morphemes =
                        listOf(
                            MorphemePiece(tr.stem, b.shortGloss, b.pos),
                            MorphemePiece(tr.suf, tr.label, "suffix"),
                        ),
                    features = tr.feats,
                    meta =
                        V2NotesConcepts(
                            extraNote = "Inflected form (${tr.label}) of ${b.lemma}.",
                            extraConcepts = listOf(extraC),
                        ),
                )
            )
        }
        return null
    }

    private fun buildNominalTrials(stemNorm: String): List<HeSufTrial> {
        val trials = mutableListOf<HeSufTrial>()
        if (stemNorm.endsWith("יים") && stemNorm.length >= 5) {
            trials +=
                HeSufTrial(
                    fixFinalHe(stemNorm.dropLast(3)),
                    "יים",
                    "dual",
                    mapOf("num" to "du"),
                    "he:pos:noun",
                )
            trials +=
                HeSufTrial(
                    stemNorm.dropLast(3) + "ה",
                    "יים",
                    "dual",
                    mapOf("num" to "du"),
                    "he:pos:noun",
                )
        }
        if (stemNorm.endsWith("ים")) {
            val st = fixFinalHe(stemNorm.dropLast(2))
            trials +=
                HeSufTrial(st, "ים", "m.pl", mapOf("num" to "pl", "gen" to "m"), "he:pos:noun")
            if (st.endsWith("י")) {
                trials +=
                    HeSufTrial(
                        fixFinalHe(st.dropLast(1)),
                        "ים",
                        "m.pl",
                        mapOf("num" to "pl"),
                        "he:pos:adj",
                    )
            }
        }
        if (stemNorm.endsWith("ות")) {
            val stRaw = stemNorm.dropLast(2)
            trials +=
                HeSufTrial(
                    stRaw + "ה",
                    "ות",
                    "f.pl",
                    mapOf("num" to "pl", "gen" to "f"),
                    "he:pos:noun",
                )
            trials +=
                HeSufTrial(
                    fixFinalHe(stRaw),
                    "ות",
                    "f.pl",
                    mapOf("num" to "pl", "gen" to "f"),
                    "he:pos:noun",
                )
            trials +=
                HeSufTrial(
                    stRaw + "ת",
                    "ות",
                    "f.pl",
                    mapOf("num" to "pl", "gen" to "f"),
                    "he:pos:noun",
                )
        }
        if (stemNorm.endsWith("י")) {
            trials +=
                HeSufTrial(
                    fixFinalHe(stemNorm.dropLast(1)),
                    "י",
                    "pl construct / 1sg",
                    mapOf("state" to "construct", "num" to "pl"),
                    "he:constr:smikhut",
                )
        }
        if (stemNorm.endsWith("ת")) {
            trials +=
                HeSufTrial(
                    stemNorm.dropLast(1) + "ה",
                    "ת",
                    "f. construct",
                    mapOf("state" to "construct", "gen" to "f"),
                    "he:constr:smikhut",
                )
            trials +=
                HeSufTrial(
                    fixFinalHe(stemNorm.dropLast(1)),
                    "ת",
                    "f.sg",
                    mapOf("gen" to "f"),
                    "he:pos:adj",
                )
        }
        if (stemNorm.endsWith("ה")) {
            trials +=
                HeSufTrial(
                    fixFinalHe(stemNorm.dropLast(1)),
                    "ה",
                    "f.sg / directional",
                    mapOf("gen" to "f"),
                    "he:pos:adj",
                )
        }
        return trials
    }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary
            val w1n = foldHe(tokens[wi].raw)
            val feats1 = p1?.features.orEmpty()
            val prefs = feats1["prefixes"].orEmpty()
            if (prefs.isNotEmpty() && ('+' in prefs || (p1?.morphemes?.size ?: 0) >= 3)) {
                out +=
                    ClauseBracket(
                        "proclitic_chain",
                        "prefixes",
                        "Stacked proclitic prefixes (${tokens[wi].raw})",
                        tokens[wi].raw,
                        p1?.extraNote?.ifEmpty { null }
                            ?: "Multiple מש״ה וכל״ב prefixes attached directly to ${p1?.lemma}.",
                        wi,
                        wi,
                    )
            }
            if (k + 1 < wordIdxs.size) {
                appendPairConstructionHe(tokens, wi, wordIdxs[k + 1], w1n, p1, feats1, out)
            }
        }
        return out
    }

    private fun appendPairConstructionHe(
        tokens: List<UniversalToken>,
        wi: Int,
        wj: Int,
        w1n: String,
        p1: UniversalEntry?,
        feats1: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        val p2 = tokens[wj].primary
        val w2n = foldHe(tokens[wj].raw)
        if (w1n == "את" && feats1["def_obj"] == "yes") {
            out +=
                ClauseBracket(
                    "et_definite_object",
                    "את + def",
                    "Definite direct object (את ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Untranslatable אֶת marks “${tokens[wj].raw}” as a definite direct object.",
                    wi,
                    wj,
                )
        }
        if (w1n == "יש" || w1n == "אין") {
            val isPoss = p2?.lemma == "ל" || w2n.startsWith("ל")
            out +=
                if (isPoss) {
                    ClauseBracket(
                        "yesh_ein_possession",
                        "יש/אין+ל",
                        "Possessive construction (${tokens[wi].raw} ${tokens[wj].raw})",
                        "${tokens[wi].raw} ${tokens[wj].raw}",
                        "Hebrew expresses “have / don’t have” via $w1n + ל־ (“${tokens[wi].raw} ${tokens[wj].raw}”).",
                        wi,
                        wj,
                    )
                } else {
                    ClauseBracket(
                        "yesh_ein_existential",
                        "יש/אין",
                        "Existential predicate (${tokens[wi].raw} ${tokens[wj].raw})",
                        "${tokens[wi].raw} ${tokens[wj].raw}",
                        "“${tokens[wi].raw}” asserts or negates existence (“there is / there is no”).",
                        wi,
                        wj,
                    )
                }
        }
        if (w1n == "אל" && feats1["mood"] == "prohibitive") {
            out +=
                ClauseBracket(
                    "al_prohibitive",
                    "אל+fut",
                    "Negative command (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Hebrew forms negative commands with אַל + 2nd-person future verb (never לֹא + imperative!).",
                    wi,
                    wj,
                )
        }
        val isCons1 =
            feats1["state"] == "construct" ||
                w1n in CONSTRUCT_HEADS ||
                (p1?.pos == "noun" &&
                    !w1n.startsWith("ה") &&
                    w1n.endsWith("ת") &&
                    p1.lemma.endsWith("ה"))
        if (isCons1 && (p2?.pos == "noun" || p2?.pos == "propn") && !w1n.startsWith("ה")) {
            val tail = if (w2n.startsWith("ה")) " (definite via ה־ on the second noun!)." else "."
            out +=
                ClauseBracket(
                    "smikhut_construct",
                    "סמיכות",
                    "Construct chain / smikhut (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Smikhut links construct “${tokens[wi].raw}” directly to “${tokens[wj].raw}”$tail",
                    wi,
                    wj,
                )
        }
    }
}
