package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.ItGrammarRules.CLITIC_FIRST_E_MAP
import co.fallsoft.vipi.immersion.ItGrammarRules.CLITIC_SECOND_IT
import co.fallsoft.vipi.immersion.ItGrammarRules.COMBINED_GLIE
import co.fallsoft.vipi.immersion.ItGrammarRules.ENCLITIC_DOUBLES
import co.fallsoft.vipi.immersion.ItGrammarRules.ENCLITIC_SINGLES
import co.fallsoft.vipi.immersion.ItGrammarRules.MONO_IMP_STEMS
import co.fallsoft.vipi.immersion.ItGrammarRules.foldIt
import co.fallsoft.vipi.immersion.ItGrammarRules.humanItFeats
import java.text.Normalizer
import java.util.Locale

/**
 * Enclitic splitter, raddoppiamento sintattico, clause construction & tu/Lei register detector for
 * Italian (`it`).
 */
internal class ItGrammarSyntax(private val host: ItGrammarAnalyzer) {
    fun trySplitEnclitics(raw: String, norm: String): UniversalEntry? {
        if (norm.length !in 4..64) return null
        if (norm.startsWith("ecco") && norm.substring(4) in ENCLITIC_SINGLES) {
            val clS = norm.substring(4)
            return host.makeEntry(
                V2EntrySpec(
                    raw,
                    "ecco",
                    "adv",
                    "here is ($clS)",
                    listOf("ecco + enclitic -$clS"),
                    host.cards("it:clitic:enclitic"),
                    subpos = "ecco + enclitic",
                    morphemes =
                        listOf(
                            MorphemePiece("ecco", "here is", "adv"),
                            MorphemePiece(clS, ENCLITIC_SINGLES.getValue(clS), "clitic"),
                        ),
                    features = mapOf("clitic" to "enclitic"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Presentative ecco attaches -$clS onto its end.",
                            extraConcepts = listOf("it:clitic_clusters_ci_ne", "core:clitic"),
                        ),
                )
            )
        }
        tryMonoImpEnclitic(raw, norm)?.let {
            return it
        }
        return tryStemEnclitic(raw, norm)
    }

    private fun tryMonoImpEnclitic(raw: String, norm: String): UniversalEntry? {
        for ((mSt, pair) in MONO_IMP_STEMS) {
            if (!norm.startsWith(mSt) || norm.length <= mSt.length + 1) continue
            val (clPairs, doubled) = matchMonoImpTail(norm.substring(mSt.length)) ?: continue
            val (mLem, mGl) = pair
            val cids =
                listOf("it:clitic:enclitic", "it:mood:IMP") +
                    if (clPairs.size == 2) listOf("it:clitic:combined") else emptyList()
            val rNote =
                if (doubled)
                    "Raddoppiamento sintattico doubles the clitic consonant after 1-syllable imperative $mSt’ ($mLem)."
                else "Imperative $mSt’ ($mLem) + combined enclitic."
            val morphs =
                listOf(MorphemePiece("$mSt'", "$mGl (2sg imp.)", "verb")) +
                    clPairs.map { (c, g) -> MorphemePiece(c, g, "clitic") }
            return host.makeEntry(
                V2EntrySpec(
                    raw,
                    mLem,
                    "verb",
                    mGl,
                    listOf("2sg imperative of $mLem + ${clPairs.joinToString(" + ") { it.first }}"),
                    host.cards(cids),
                    subpos = "imp + enclitic",
                    morphemes = morphs,
                    features =
                        mapOf("mood" to "imp", "per" to "2", "num" to "sg", "clitic" to "enclitic"),
                    paradigm = host.itParadigm(mLem),
                    meta =
                        V2NotesConcepts(
                            extraNote = rNote,
                            extraConcepts = listOf("it:clitic_clusters_ci_ne", "core:clitic"),
                        ),
                )
            )
        }
        return null
    }

    private fun matchMonoImpTail(tail: String): Pair<List<Pair<String, String>>, Boolean>? {
        for ((dblSuf, pairs) in ENCLITIC_DOUBLES) {
            if (tail == dblSuf && dblSuf.startsWith("glie")) return pairs to false
            if (tail == "${dblSuf[0]}$dblSuf" && !dblSuf.startsWith("glie")) return pairs to true
        }
        if (tail == "gli") return listOf("gli" to "to him/them") to false
        for ((sCl, sGl) in ENCLITIC_SINGLES) {
            if (sCl != "gli" && tail == "${sCl[0]}$sCl") return listOf(sCl to sGl) to true
        }
        return null
    }

    private fun tryStemEnclitic(raw: String, norm: String): UniversalEntry? {
        val candSplits = mutableListOf<Pair<String, List<Pair<String, String>>>>()
        for ((d, p) in ENCLITIC_DOUBLES) {
            if (norm.endsWith(d) && norm.length - d.length >= 2)
                candSplits += norm.dropLast(d.length) to p
        }
        for ((s, g) in ENCLITIC_SINGLES) {
            if (norm.endsWith(s) && norm.length - s.length >= 2)
                candSplits += norm.dropLast(s.length) to listOf(s to g)
        }
        for ((stem, clPairs) in candSplits) {
            val (vLem, vFeats) = findEncliticVerbHost(norm, stem) ?: continue
            val lRows = host.itLex(foldIt(vLem))
            val base = lRows.firstOrNull { it.pos == "verb" } ?: lRows.firstOrNull()
            val short = base?.shortGloss ?: vLem
            val (fd0, fCards, fLbl) = humanItFeats(vFeats)
            val cids =
                listOf("it:clitic:enclitic") +
                    (if (clPairs.size == 2) listOf("it:clitic:combined") else emptyList()) +
                    fCards
            val clNames = clPairs.joinToString(" + ") { it.first }
            return host.makeEntry(
                V2EntrySpec(
                    raw,
                    vLem,
                    if (vLem == "essere") "aux" else "verb",
                    short,
                    base?.let { V2GrammarPackEngine.splitSenses(it.senses, 2) } ?: listOf(vLem),
                    host.cards(cids),
                    subpos = "$fLbl + enclitic".trim(),
                    morphemes =
                        listOf(MorphemePiece(stem, short, "verb")) +
                            clPairs.map { (c, g) -> MorphemePiece(c, g, "clitic") },
                    features = fd0 + ("clitic" to "enclitic"),
                    paradigm = host.itParadigm(vLem),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Enclitic attachment onto $fLbl of $vLem: $stem + $clNames.",
                            conceptPos = "verb",
                            extraConcepts = listOf("it:clitic_clusters_ci_ne", "core:clitic"),
                        ),
                )
            )
        }
        return null
    }

    private fun findEncliticVerbHost(norm: String, stem: String): Pair<String, String>? {
        val coreInfs =
            setOf("essere", "avere", "fare", "dare", "dire", "stare", "andare", "porre", "trarre")
        if (stem.endsWith("r")) {
            for (infCand in listOf(stem + "e", stem + "re")) {
                if (infCand in coreInfs) return infCand to "V;NFIN"
                host
                    .itLex(infCand)
                    .firstOrNull { it.pos == "verb" }
                    ?.let {
                        return it.lemma to "V;NFIN"
                    }
            }
        } else if (stem.endsWith("ndo") && stem.length >= 5) {
            host
                .getInflIt(stem)
                .firstOrNull { it.pos == "verb" && "V.CVB" in it.features }
                ?.let {
                    return it.lemma to "V.CVB;PRS"
                }
        } else if (host.itLex(norm).isEmpty() && host.getInflIt(norm).isEmpty()) {
            host
                .getInflIt(stem)
                .firstOrNull { it.pos == "verb" && "IMP;2" in it.features }
                ?.let {
                    return it.lemma to it.features
                }
        }
        return null
    }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        rawJoined: String,
        tokJoined: String,
        subjTriggers: List<String>,
    ): MutableList<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        detectCliticClusters(tokens, wordIdxs, out)
        detectCompoundTenseGerundNeg(tokens, wordIdxs, out)
        val paddedTok = " $tokJoined "
        for (trig in subjTriggers) {
            if (trig in rawJoined || " $trig " in paddedTok) {
                val subjWi =
                    wordIdxs.firstOrNull { tokens[it].primary?.features?.get("mood") == "subj" }
                        ?: -1
                val surf = if (subjWi >= 0) "$trig … ${tokens[subjWi].raw}" else trig
                val tail = if (subjWi >= 0) " on “${tokens[subjWi].raw}”." else "."
                out +=
                    ClauseBracket(
                        "subjunctive_trigger",
                        "congiuntivo",
                        "Congiuntivo trigger ($trig)",
                        surf,
                        "“$trig” triggers the Italian congiuntivo$tail",
                        wordIdxs.firstOrNull() ?: -1,
                        subjWi,
                    )
                break
            }
        }
        return out
    }

    private fun detectCliticClusters(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        for ((k, wi) in wordIdxs.withIndex()) {
            val p = tokens[wi].primary
            val lowW =
                Normalizer.normalize(tokens[wi].raw, Normalizer.Form.NFC)
                    .lowercase(Locale.ROOT)
                    .replace('’', '\'')
            if (lowW in COMBINED_GLIE) {
                val endI = if (k + 1 < wordIdxs.size) wordIdxs[k + 1] else wi
                val surf =
                    if (endI != wi) "${tokens[wi].raw} ${tokens[endI].raw}" else tokens[wi].raw
                out +=
                    ClauseBracket(
                        "combined_clitic",
                        "clitic cluster",
                        "Fused clitic cluster (${tokens[wi].raw})",
                        surf,
                        "Italian fuses 3rd-person indirect gli/le + lo/la/li/le/ne into one combined word.",
                        wi,
                        endI,
                    )
            } else if (
                lowW in CLITIC_FIRST_E_MAP &&
                    k + 1 < wordIdxs.size &&
                    Normalizer.normalize(tokens[wordIdxs[k + 1]].raw, Normalizer.Form.NFC)
                        .lowercase(Locale.ROOT)
                        .replace('’', '\'') in CLITIC_SECOND_IT
            ) {
                val wj = wordIdxs[k + 1]
                val endI = if (k + 2 < wordIdxs.size) wordIdxs[k + 2] else wj
                val idxs = if (endI != wj) listOf(wi, wj, endI) else listOf(wi, wj)
                out +=
                    ClauseBracket(
                        "combined_clitic",
                        "clitic cluster",
                        "Combined clitic cluster (${tokens[wi].raw} ${tokens[wj].raw})",
                        idxs.joinToString(" ") { tokens[it].raw },
                        "Clitic “${CLITIC_FIRST_E_MAP.getValue(lowW)}” shifts -i to -e (“${tokens[wi].raw}”) before “${tokens[wj].raw}”.",
                        wi,
                        endI,
                    )
            } else if (p?.features?.get("clitic") == "enclitic") {
                out +=
                    ClauseBracket(
                        "enclitic_cluster",
                        "enclitic",
                        "Attached enclitic (${tokens[wi].raw})",
                        tokens[wi].raw,
                        p.extraNote.ifEmpty { "Object clitic(s) glued onto the end of the verb." },
                        wi,
                        wi,
                    )
            }
        }
    }

    private fun detectCompoundTenseGerundNeg(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        val midAdvs =
            setOf("gia", "mai", "sempre", "ancora", "appena", "mica", "anche", "solo", "piu")
        val negTails = setOf("mica", "mai", "niente", "nulla", "nessuno", "piu")
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary
            val lem1 = p1?.lemma
            val form1 = p1?.features?.get("form")
            if ((lem1 == "essere" || lem1 == "avere") && form1 != "ptcp" && form1 != "inf") {
                appendAuxParticipleBracketIt(tokens, wordIdxs, k, wi, p1, lem1, midAdvs, out)
            } else if (
                lem1 == "stare" &&
                    k + 1 < wordIdxs.size &&
                    tokens[wordIdxs[k + 1]].primary?.features?.get("form") == "gerund"
            ) {
                val wj = wordIdxs[k + 1]
                out +=
                    ClauseBracket(
                        "stare_gerundio",
                        "stare+ger.",
                        "Live progressive (${tokens[wi].raw} ${tokens[wj].raw})",
                        "${tokens[wi].raw} ${tokens[wj].raw}",
                        "Italian ‘stare + gerundio’ marks an action underway at this exact moment.",
                        wi,
                        wj,
                    )
            } else if (foldIt(tokens[wi].raw) == "non") {
                appendNegationBracketIt(tokens, wordIdxs, k, wi, negTails, out)
            }
        }
    }

    private fun appendAuxParticipleBracketIt(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        p1: UniversalEntry,
        lem1: String,
        midAdvs: Set<String>,
        out: MutableList<ClauseBracket>,
    ) {
        for (mOff in (k + 1) until minOf(k + 4, wordIdxs.size)) {
            val wj = wordIdxs[mOff]
            if (foldIt(tokens[wj].raw) in midAdvs) continue
            val p2 = tokens[wj].primary
            if (p2?.features?.get("form") == "ptcp") {
                val isTrap = p1.features["tense"] == "impf"
                val tLbl = if (isTrap) "Trapassato prossimo" else "Passato prossimo"
                val why =
                    if (lem1 == "essere")
                        "Uses essere because “${p2.lemma}” is a motion/state/reflexive verb — participle “${tokens[wj].raw}” agrees with the subject!"
                    else
                        "Uses avere + past participle “${tokens[wj].raw}” (agrees only with preceding lo/la/li/le/ne!)."
                val surf =
                    if (mOff > k + 1) "${tokens[wi].raw} … ${tokens[wj].raw}"
                    else "${tokens[wi].raw} ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        if (isTrap) "trapassato_prossimo" else "passato_prossimo",
                        if (isTrap) "Trapassato" else "P.Prossimo",
                        "$tLbl ($lem1 + ${tokens[wj].raw})",
                        surf,
                        "$tLbl: $why",
                        wi,
                        wj,
                    )
            }
            break
        }
    }

    private fun appendNegationBracketIt(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        negTails: Set<String>,
        out: MutableList<ClauseBracket>,
    ) {
        for (mOff in (k + 1) until minOf(k + 6, wordIdxs.size)) {
            val wj = wordIdxs[mOff]
            val w2n = foldIt(tokens[wj].raw)
            if (w2n !in negTails) continue
            val expl =
                if (w2n == "mica") "Colloquial ‘non … mica’ adds lively ‘not at all!’ pushback."
                else
                    "Italian requires pre-verbal ‘non’ together with post-verbal “${tokens[wj].raw}”!"
            out +=
                ClauseBracket(
                    "negation_bracket",
                    "non…${tokens[wj].raw.lowercase(Locale.ROOT)}",
                    "Emphatic / double negation (non … ${tokens[wj].raw})",
                    "${tokens[wi].raw} … ${tokens[wj].raw}",
                    expl,
                    wi,
                    wj,
                )
            break
        }
    }

    fun appendRegisterIt(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        regFlags: List<UniversalRegisterFlag>,
        constructions: MutableList<ClauseBracket>,
    ): String {
        val hasFormalLei =
            wordIdxs.isNotEmpty() &&
                wordIdxs.any { it != wordIdxs[0] && tokens[it].raw in setOf("Lei", "La", "Le") }
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val hasTu =
            "tu" in lemsSeen ||
                "tuo" in lemsSeen ||
                "ti" in lemsSeen ||
                wordIdxs.any {
                    val f = tokens[it].primary?.features
                    f?.get("per") == "2" && f["num"] == "sg"
                }
        if (hasFormalLei) {
            constructions +=
                ClauseBracket(
                    "register_lei",
                    "Lei",
                    "Polite singular address (dare del Lei)",
                    "Lei",
                    "Uses 3rd-person singular Lei / La / Le (+ 3sg verb) for polite respect.",
                )
        } else if (hasTu) {
            constructions +=
                ClauseBracket(
                    "register_tu",
                    "tu",
                    "Informal singular address (dare del tu)",
                    "tu",
                    "Uses informal 2nd-person singular tu among friends, family, or peers.",
                )
        }
        return when {
            regFlags.isNotEmpty() -> "chat_slang_detected"
            hasFormalLei -> "formal_lei"
            hasTu -> "informal_tu"
            else -> "standard"
        }
    }
}
