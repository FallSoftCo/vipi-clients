package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.FaGrammarRules.FA_ENCLITIC_PRON
import co.fallsoft.vipi.immersion.FaGrammarRules.FA_PAST_ENDINGS
import co.fallsoft.vipi.immersion.FaGrammarRules.FA_PERF_COPULAS
import co.fallsoft.vipi.immersion.FaGrammarRules.FA_PRES_ENDINGS
import co.fallsoft.vipi.immersion.FaGrammarRules.FaEncliticPron
import co.fallsoft.vipi.immersion.FaGrammarRules.LIGHT_VERBS_FA
import co.fallsoft.vipi.immersion.FaGrammarRules.TEHRANI_LEX_MAP
import co.fallsoft.vipi.immersion.FaGrammarRules.ZWNJ
import co.fallsoft.vipi.immersion.FaGrammarRules.foldFa
import java.util.Locale

/** Productive verb/nominal suffix peelers and clause construction detector for Persian (`fa`). */
internal class FaGrammarSyntax(private val host: FaGrammarAnalyzer) {
    private data class FaPrefMode(
        val rem: String,
        val mode: String,
        val isNeg: Boolean,
        val pDisp: String,
    )

    fun peelPersianVerb(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 2) return null
        val objTrials = mutableListOf<Pair<String, FaEncliticPron?>>(norm to null)
        for (ep in FA_ENCLITIC_PRON) {
            if (
                (ep.suffix.length == 1 || ep.suffix.length == 3) &&
                    norm.endsWith(ep.suffix) &&
                    norm.length - ep.suffix.length >= 3
            ) {
                objTrials += norm.dropLast(ep.suffix.length) to ep
            }
        }
        for ((core, objCl) in objTrials) {
            tryPeelPerfVerb(raw, norm, core, objCl)?.let {
                return it
            }
            tryPeelPrefixedVerb(raw, norm, core, objCl)?.let {
                return it
            }
        }
        return null
    }

    private fun tryPeelPerfVerb(
        raw: String,
        norm: String,
        core: String,
        objCl: FaEncliticPron?,
    ): UniversalEntry? {
        for ((copS, triple) in FA_PERF_COPULAS) {
            if (!core.endsWith("ه$copS") || core.length <= copS.length + 2) continue
            var body = core.dropLast(copS.length + 1)
            var neg = false
            if (
                body.startsWith("ن") &&
                    foldFa(body) !in host.pastStems &&
                    body.substring(1) in host.pastStems
            ) {
                neg = true
                body = body.substring(1)
            }
            val (inf, _) = host.pastStems[body] ?: continue
            val (cp, cn, clbl) = triple
            val vg = host.verbGlossAndNote(inf)
            val cids =
                (if (neg) listOf("fa:verb:na_neg") else emptyList()) +
                    listOf("fa:tense:PRF", "fa:verb:endings") +
                    if (objCl != null) listOf("fa:clitic:pron") else emptyList()
            val cards = host.enrichCardsFa(host.cards(cids), norm, inf, "verb")
            val morphs =
                (if (neg) listOf(MorphemePiece("ن", "not", "prefix")) else emptyList()) +
                    listOf(
                        MorphemePiece("${body}ه", "${vg.short} (ptcp.)", "verb_stem"),
                        MorphemePiece(copS, clbl, "ending"),
                    ) +
                    if (objCl != null) listOf(MorphemePiece(objCl.suffix, objCl.gloss, "clitic"))
                    else emptyList()
            val feats =
                mapOf("per" to cp, "num" to cn, "aspect" to "perf") +
                    if (neg) mapOf("neg" to "yes") else emptyMap()
            return host.makeEntry(
                V2EntrySpec(
                    raw,
                    inf,
                    "verb",
                    vg.short,
                    vg.senses,
                    cards,
                    subpos = (if (neg) "neg " else "") + clbl,
                    morphemes = morphs,
                    features = feats,
                    paradigm = host.faParadigm(inf),
                    meta =
                        V2NotesConcepts(
                            usageNotes = vg.unote,
                            extraNote = vg.unote,
                            extraConcepts = listOf("fa:mi_be_verb_prefixes"),
                        ),
                )
            )
        }
        return null
    }

    private fun tryPeelPrefixedVerb(
        raw: String,
        norm: String,
        core: String,
        objCl: FaEncliticPron?,
    ): UniversalEntry? {
        for (pm in buildPrefModes(core, objCl != null)) {
            if (pm.mode in setOf("mi", "be", "neg_only")) {
                tryMatchPresStem(raw, norm, pm, objCl)?.let {
                    return it
                }
            }
            if (pm.mode in setOf("mi", "neg_only", "bare")) {
                tryMatchPastStem(raw, norm, pm, objCl)?.let {
                    return it
                }
            }
        }
        return null
    }

    private fun buildPrefModes(core: String, hasObjClitic: Boolean): List<FaPrefMode> {
        val out = mutableListOf<FaPrefMode>()
        if (core.startsWith("نمی") && core.length >= 5)
            out += FaPrefMode(core.substring(3), "mi", true, "نمی‌")
        if (core.startsWith("می") && core.length >= 4)
            out += FaPrefMode(core.substring(2), "mi", false, "می‌")
        if (core.startsWith("بی") && core.length >= 3) {
            out += FaPrefMode(core.substring(1), "be", false, "ب")
            out += FaPrefMode("آ${core.substring(2)}", "be", false, "بی")
        } else if (core.startsWith("ب") && core.length >= 2) {
            out += FaPrefMode(core.substring(1), "be", false, "ب")
        }
        if (core.startsWith("نی") && core.length >= 3 && !core.startsWith("نیست")) {
            out += FaPrefMode("آ${core.substring(2)}", "neg_only", true, "نی")
            out += FaPrefMode(core.substring(1), "neg_only", true, "ن")
        } else if (core.startsWith("ن") && core.length >= 3 && !core.startsWith("نمی")) {
            out += FaPrefMode(core.substring(1), "neg_only", true, "ن")
        }
        if (!hasObjClitic || core.length >= 3) out += FaPrefMode(core, "bare", false, "")
        return out
    }

    private fun tryMatchPresStem(
        raw: String,
        norm: String,
        pm: FaPrefMode,
        objCl: FaEncliticPron?,
    ): UniversalEntry? {
        if ((pm.mode == "be" || pm.mode == "neg_only") && objCl == null) {
            tryBareImperativeFa(raw, norm, pm)?.let {
                return it
            }
        }
        for (end in FA_PRES_ENDINGS) {
            if (!pm.rem.endsWith(end.ending) || pm.rem.length <= end.ending.length) continue
            val stCand = pm.rem.dropLast(end.ending.length)
            val cands =
                if (stCand.endsWith("ی") && stCand.length >= 2) listOf(stCand, stCand.dropLast(1))
                else listOf(stCand)
            for (sc in cands) {
                val (inf, stCol) = host.presStems[sc] ?: continue
                return buildPresVerbEntryFa(
                    raw,
                    norm,
                    pm,
                    sc,
                    inf,
                    stCol || end.isColloq,
                    end,
                    objCl,
                )
            }
        }
        return null
    }

    private fun tryBareImperativeFa(raw: String, norm: String, pm: FaPrefMode): UniversalEntry? {
        val (inf, isC) = host.presStems[pm.rem] ?: return null
        val vg = host.verbGlossAndNote(inf)
        val cids =
            listOf(if (pm.isNeg) "fa:verb:na_neg" else "fa:verb:be_prefix") +
                if (isC) listOf("fa:reg:tehrani") else emptyList()
        val cards = host.enrichCardsFa(host.cards(cids), norm, inf, "verb")
        val feats =
            mapOf("per" to "2", "num" to "sg", "mood" to "imp") +
                if (pm.isNeg) mapOf("neg" to "yes") else emptyMap()
        return host.makeEntry(
            V2EntrySpec(
                raw,
                inf,
                "verb",
                vg.short,
                vg.senses,
                cards,
                subpos = if (pm.isNeg) "2sg neg. imp." else "2sg imp.",
                morphemes =
                    listOf(
                        MorphemePiece(pm.pDisp, if (pm.isNeg) "don’t!" else "imp.", "prefix"),
                        MorphemePiece(pm.rem, vg.short, "verb_stem"),
                    ),
                features = feats,
                paradigm = host.faParadigm(inf),
                meta =
                    V2NotesConcepts(
                        usageNotes = vg.unote,
                        extraNote = vg.unote,
                        extraConcepts = listOf("fa:mi_be_verb_prefixes", "core:imperative"),
                    ),
            )
        )
    }

    private fun buildPresVerbEntryFa(
        raw: String,
        norm: String,
        pm: FaPrefMode,
        sc: String,
        inf: String,
        isCol: Boolean,
        end: FaGrammarRules.FaVerbEnding,
        objCl: FaEncliticPron?,
    ): UniversalEntry {
        val vg = host.verbGlossAndNote(inf)
        val isSubj = pm.mode == "be" || pm.mode == "neg_only"
        val cids = mutableListOf<String>()
        if (pm.isNeg) cids += "fa:verb:na_neg"
        if (pm.mode == "mi") cids += listOf("fa:verb:mi_prefix", "fa:tense:PRS")
        else cids += "fa:verb:be_prefix"
        cids += "fa:verb:endings"
        if (isCol) cids += "fa:reg:tehrani"
        if (objCl != null) cids += "fa:clitic:pron"
        val cards = host.enrichCardsFa(host.cards(cids), norm, inf, "verb")
        val pGl =
            if (pm.mode == "mi") (if (pm.isNeg) "not+impf." else "impf.")
            else if (pm.isNeg) "not (subj.)" else "subj."
        val morphs =
            listOf(
                MorphemePiece(pm.pDisp, pGl, "prefix"),
                MorphemePiece(sc, vg.short, "pres_stem"),
                MorphemePiece(end.ending, end.label, "ending"),
            ) +
                if (objCl != null) listOf(MorphemePiece(objCl.suffix, objCl.gloss, "clitic"))
                else emptyList()
        val zwnjNote =
            if (pm.mode == "mi" && ZWNJ !in raw) "Written without ZWNJ نیم‌فاصله (canonical: می‌…)."
            else ""
        val feats = LinkedHashMap<String, String>()
        feats["per"] = end.per
        feats["num"] = end.num
        if (isSubj) feats["mood"] = "subj" else feats["tense"] = "pres"
        if (pm.isNeg) feats["neg"] = "yes"
        if (isCol) feats["register"] = "colloquial"
        return host.makeEntry(
            V2EntrySpec(
                raw,
                inf,
                "verb",
                vg.short,
                vg.senses,
                cards,
                subpos =
                    "${end.label} ${if (isSubj) "subj." else "pres."}${if (pm.isNeg) " neg" else ""}",
                morphemes = morphs,
                features = feats,
                paradigm = host.faParadigm(inf),
                meta =
                    V2NotesConcepts(
                        usageNotes = vg.unote,
                        extraNote = "${vg.unote} $zwnjNote".trim(),
                        extraConcepts =
                            listOf("fa:mi_be_verb_prefixes") +
                                if (isCol) listOf("fa:tehrani_spoken_shifts") else emptyList(),
                    ),
            )
        )
    }

    private fun tryMatchPastStem(
        raw: String,
        norm: String,
        pm: FaPrefMode,
        objCl: FaEncliticPron?,
    ): UniversalEntry? {
        if (
            (pm.mode == "neg_only" || pm.mode == "bare") &&
                pm.rem.endsWith("ه") &&
                pm.rem.length >= 3 &&
                objCl == null
        ) {
            tryPastParticipleFa(raw, norm, pm)?.let {
                return it
            }
        }
        val safeBarePast =
            setOf(
                "کرد",
                "شد",
                "گفت",
                "رفت",
                "داشت",
                "دید",
                "آمد",
                "خواست",
                "داد",
                "گرفت",
                "توانست",
                "دانست",
            )
        for (end in FA_PAST_ENDINGS) {
            if (
                end.ending.isNotEmpty() &&
                    (!pm.rem.endsWith(end.ending) || pm.rem.length <= end.ending.length)
            ) {
                continue
            }
            if (pm.mode == "bare" && end.ending == "ن" && objCl == null) continue
            val stCand = if (end.ending.isNotEmpty()) pm.rem.dropLast(end.ending.length) else pm.rem
            val (inf, stCol) = host.pastStems[stCand] ?: continue
            if (
                pm.mode == "bare" &&
                    end.ending.isEmpty() &&
                    objCl == null &&
                    stCand !in safeBarePast
            ) {
                val lx = host.faLex(stCand).firstOrNull()
                if (
                    lx != null &&
                        lx.pos in setOf("noun", "adj", "prep", "adv") &&
                        lx.freqRank < 1500
                )
                    continue
            }
            return buildPastVerbEntryFa(
                raw,
                norm,
                pm,
                stCand,
                inf,
                stCol || end.isColloq,
                end,
                objCl,
            )
        }
        return null
    }

    private fun tryPastParticipleFa(raw: String, norm: String, pm: FaPrefMode): UniversalEntry? {
        val (inf, _) = host.pastStems[pm.rem.dropLast(1)] ?: return null
        val vg = host.verbGlossAndNote(inf)
        val cids = (if (pm.isNeg) listOf("fa:verb:na_neg") else emptyList()) + "fa:tense:PRF"
        val cards = host.enrichCardsFa(host.cards(cids), norm, inf, "verb")
        val morphs =
            (if (pm.isNeg) listOf(MorphemePiece("ن", "not", "prefix")) else emptyList()) +
                listOf(
                    MorphemePiece(pm.rem.dropLast(1), vg.short, "past_stem"),
                    MorphemePiece("ه", "participle", "suffix"),
                )
        val feats =
            mapOf("form" to "ptcp", "aspect" to "perf") +
                if (pm.isNeg) mapOf("neg" to "yes") else emptyMap()
        return host.makeEntry(
            V2EntrySpec(
                raw,
                inf,
                "verb",
                vg.short,
                vg.senses,
                cards,
                subpos = (if (pm.isNeg) "neg. " else "") + "past ptcp.",
                morphemes = morphs,
                features = feats,
                paradigm = host.faParadigm(inf),
                meta =
                    V2NotesConcepts(
                        usageNotes = vg.unote,
                        extraNote = vg.unote,
                        extraConcepts = listOf("fa:mi_be_verb_prefixes"),
                    ),
            )
        )
    }

    private fun buildPastVerbEntryFa(
        raw: String,
        norm: String,
        pm: FaPrefMode,
        stCand: String,
        inf: String,
        isCol: Boolean,
        end: FaGrammarRules.FaVerbEnding,
        objCl: FaEncliticPron?,
    ): UniversalEntry {
        val vg = host.verbGlossAndNote(inf)
        val tCid = if (pm.mode == "mi") "fa:tense:PST_IPFV" else "fa:tense:PST"
        val cids = mutableListOf<String>()
        if (pm.isNeg) cids += "fa:verb:na_neg"
        if (pm.mode == "mi") cids += "fa:verb:mi_prefix"
        cids += tCid
        if (end.ending.isNotEmpty()) cids += "fa:verb:endings"
        if (isCol) cids += "fa:reg:tehrani"
        if (objCl != null) cids += "fa:clitic:pron"
        val cards = host.enrichCardsFa(host.cards(cids), norm, inf, "verb")
        val morphs = mutableListOf<MorphemePiece>()
        if (pm.pDisp.isNotEmpty()) {
            val pGl =
                if (pm.isNeg && pm.mode == "mi") "not+impf."
                else if (pm.mode == "mi") "impf." else "not"
            morphs += MorphemePiece(pm.pDisp, pGl, "prefix")
        }
        morphs += MorphemePiece(stCand, vg.short, "past_stem")
        if (end.ending.isNotEmpty()) morphs += MorphemePiece(end.ending, end.label, "ending")
        if (objCl != null) morphs += MorphemePiece(objCl.suffix, objCl.gloss, "clitic")
        val feats = LinkedHashMap<String, String>()
        feats["per"] = end.per
        feats["num"] = end.num
        feats["tense"] = if (pm.mode == "mi") "past_impf" else "past"
        if (pm.isNeg) feats["neg"] = "yes"
        if (isCol) feats["register"] = "colloquial"
        return host.makeEntry(
            V2EntrySpec(
                raw,
                inf,
                "verb",
                vg.short,
                vg.senses,
                cards,
                subpos =
                    "${end.label} ${if (pm.mode == "mi") "past impf." else "past"}${if (pm.isNeg) " neg" else ""}",
                morphemes = morphs,
                features = feats,
                paradigm = host.faParadigm(inf),
                meta =
                    V2NotesConcepts(
                        usageNotes = vg.unote,
                        extraNote = vg.unote,
                        extraConcepts = listOf("fa:mi_be_verb_prefixes"),
                    ),
            )
        )
    }

    fun peelNominalFa(raw: String, norm: String, ezafe: Boolean): UniversalEntry? {
        if (norm.length < 3) return null
        tryPeelComparativeFa(raw, norm, ezafe)?.let {
            return it
        }
        tryPeelEncliticPronFa(raw, norm, ezafe)?.let {
            return it
        }
        tryPeelPluralFa(raw, norm, ezafe)?.let {
            return it
        }
        return tryPeelIndefOrTehraniFa(raw, norm, ezafe)
    }

    private fun tryPeelComparativeFa(raw: String, norm: String, ezafe: Boolean): UniversalEntry? {
        for ((suf, slbl, roleGl) in
            listOf(
                Triple("ترین", "superlative", "most (-est)"),
                Triple("تر", "comparative", "more (-er)"),
            )) {
            if (!norm.endsWith(suf) || norm.length - suf.length < 2) continue
            val st = norm.dropLast(suf.length)
            val b = host.faLex(st).firstOrNull { it.pos == "adj" || it.pos == "adv" } ?: continue
            val cl = host.enrichCardsFa(host.cards("fa:pos:adj"), norm, b.lemma, "adj", ezafe)
            val rom =
                if (b.reading.isNotEmpty()) b.reading + (if (suf == "ترین") "-tarin" else "-tar")
                else ""
            return host.makeEntry(
                V2EntrySpec(
                    raw,
                    b.lemma,
                    "adj",
                    b.shortGloss,
                    V2GrammarPackEngine.splitSenses(b.senses, 3),
                    cl,
                    reading = rom,
                    subpos = slbl,
                    morphemes =
                        listOf(
                            MorphemePiece(st, b.shortGloss, "adj"),
                            MorphemePiece(suf, roleGl, "suffix"),
                        ),
                    features = mapOf("degree" to if (suf == "ترین") "sup" else "cmp"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "${slbl.replaceFirstChar { it.titlecase(Locale.ROOT) }} of ${b.lemma}."
                        ),
                )
            )
        }
        return null
    }

    private fun tryPeelEncliticPronFa(raw: String, norm: String, ezafe: Boolean): UniversalEntry? {
        for (ep in FA_ENCLITIC_PRON) {
            if (!norm.endsWith(ep.suffix) || norm.length - ep.suffix.length < 2) continue
            val (rem, hasPlHa) =
                stripPluralOrEpentheticBeforeEnclitic(norm.dropLast(ep.suffix.length))
            val candRems = TEHRANI_LEX_MAP[rem]?.let { listOf(it.first, rem) } ?: listOf(rem)
            for (cr in candRems) {
                val b =
                    host.faLex(cr).firstOrNull { it.pos in setOf("noun", "adj", "prep", "pron") }
                        ?: continue
                val cids =
                    (if (hasPlHa) listOf("fa:noun:plural") else emptyList()) +
                        "fa:clitic:pron" +
                        if (ep.isColloq || rem in TEHRANI_LEX_MAP) listOf("fa:reg:tehrani")
                        else emptyList()
                val cl = host.enrichCardsFa(host.cards(cids), norm, b.lemma, b.pos, ezafe)
                val morphs =
                    listOf(MorphemePiece(rem, b.shortGloss, b.pos)) +
                        (if (hasPlHa) listOf(MorphemePiece("ها", "plural", "suffix"))
                        else emptyList()) +
                        MorphemePiece(ep.suffix, ep.gloss, "clitic")
                val rom =
                    if (b.reading.isNotEmpty())
                        (if (hasPlHa) "${b.reading}-hâ-${ep.rom}" else "${b.reading}-${ep.rom}")
                    else ""
                val feats =
                    mapOf("poss_per" to ep.per, "poss_num" to ep.num) +
                        if (hasPlHa) mapOf("num" to "pl") else emptyMap()
                return host.makeEntry(
                    V2EntrySpec(
                        raw,
                        b.lemma,
                        b.pos,
                        b.shortGloss,
                        V2GrammarPackEngine.splitSenses(b.senses, 3),
                        cl,
                        reading = rom,
                        subpos = (if (hasPlHa) "pl + " else "") + "+${ep.suffix}",
                        morphemes = morphs,
                        features = feats,
                        meta =
                            V2NotesConcepts(
                                usageNotes = b.usageNotes,
                                extraNote =
                                    b.usageNotes.ifEmpty {
                                        "${b.lemma} + enclitic -${ep.suffix} (${ep.gloss})."
                                    },
                                extraConcepts = listOf("fa:enclitic_pronouns", "core:clitic"),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun stripPluralOrEpentheticBeforeEnclitic(baseRem: String): Pair<String, Boolean> {
        if (baseRem.endsWith("های") && baseRem.length >= 5) return baseRem.dropLast(3) to true
        if (baseRem.endsWith("ها") && baseRem.length >= 4) return baseRem.dropLast(2) to true
        if (baseRem.endsWith("ی") && baseRem.length >= 3) {
            val trimmed = baseRem.dropLast(1)
            val needsDrop =
                trimmed.endsWith("ا") || trimmed.endsWith("و") || host.faLex(baseRem).isEmpty()
            if (needsDrop && host.faLex(trimmed).isNotEmpty()) return trimmed to false
        }
        return baseRem to false
    }

    private fun tryPeelPluralFa(raw: String, norm: String, ezafe: Boolean): UniversalEntry? {
        for ((st, psuf, ezFlag) in buildPluralTrialsFa(norm, ezafe)) {
            val realSt = TEHRANI_LEX_MAP[st]?.first ?: st
            val b =
                host.faLex(realSt).firstOrNull { it.pos in setOf("noun", "adj", "pron") }
                    ?: continue
            val cl = host.enrichCardsFa(host.cards("fa:noun:plural"), norm, b.lemma, b.pos, ezFlag)
            val rom =
                if (b.reading.isNotEmpty())
                    b.reading +
                        (if (psuf == "های") "-hâ-ye" else if ("ها" in psuf) "-hâ" else "-ân")
                else ""
            val morphs =
                listOf(
                    MorphemePiece(st, b.shortGloss, b.pos),
                    MorphemePiece(if ("ها" in psuf) "ها" else psuf, "plural", "suffix"),
                ) +
                    if (psuf == "های") listOf(MorphemePiece("ی", "ezafe (-ye)", "linker"))
                    else emptyList()
            return host.makeEntry(
                V2EntrySpec(
                    raw,
                    b.lemma,
                    b.pos,
                    b.shortGloss,
                    V2GrammarPackEngine.splitSenses(b.senses, 3),
                    cl,
                    reading = rom,
                    subpos = "pl (-$psuf)",
                    morphemes = morphs,
                    features =
                        mapOf("num" to "pl") + if (ezFlag) mapOf("ezafe" to "yes") else emptyMap(),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote = b.usageNotes.ifEmpty { "Plural of ${b.lemma}." },
                            extraConcepts =
                                listOf("core:plural") +
                                    if (ezFlag) listOf("fa:ezafe_linker") else emptyList(),
                        ),
                )
            )
        }
        return null
    }

    private fun buildPluralTrialsFa(
        norm: String,
        ezafe: Boolean,
    ): List<Triple<String, String, Boolean>> {
        val out = mutableListOf<Triple<String, String, Boolean>>()
        if (norm.endsWith("هایی") && norm.length >= 6)
            out += Triple(norm.dropLast(4), "هایی", false)
        if (norm.endsWith("های") && norm.length >= 5) out += Triple(norm.dropLast(3), "های", true)
        if (norm.endsWith("ها") && norm.length >= 4) out += Triple(norm.dropLast(2), "ها", ezafe)
        if (norm.endsWith("گانی") && norm.length >= 6)
            out += Triple(norm.dropLast(4) + "ه", "گانی", false)
        if (norm.endsWith("گان") && norm.length >= 5)
            out += Triple(norm.dropLast(3) + "ه", "گان", ezafe)
        if (norm.endsWith("یانی") && norm.length >= 6)
            out += Triple(norm.dropLast(4), "یانی", false)
        if (norm.endsWith("یان") && norm.length >= 5) out += Triple(norm.dropLast(3), "یان", ezafe)
        if (norm.endsWith("انی") && norm.length >= 5) out += Triple(norm.dropLast(3), "انی", false)
        if (norm.endsWith("ان") && norm.length >= 4) out += Triple(norm.dropLast(2), "ان", ezafe)
        if (norm.endsWith("کننده") && norm.length >= 7)
            out += Triple(norm.dropLast(5), "کننده", ezafe)
        return out
    }

    private fun tryPeelIndefOrTehraniFa(
        raw: String,
        norm: String,
        ezafe: Boolean,
    ): UniversalEntry? {
        if (!norm.endsWith("های") && norm.length >= 4) {
            val indefPair =
                if (norm.endsWith("ای")) norm.dropLast(2) to "ای"
                else if (norm.endsWith("ی")) norm.dropLast(1) to "ی" else null
            if (indefPair != null) {
                val (st, ysuf) = indefPair
                val b = host.faLex(st).firstOrNull { it.pos == "noun" || it.pos == "adj" }
                if (b != null) {
                    val isEzY = (st.endsWith("ا") || st.endsWith("و")) && ysuf == "ی"
                    val cid = if (isEzY) "fa:syntax:ezafe" else "fa:noun:ye_indef"
                    val cl =
                        host.enrichCardsFa(host.cards(cid), norm, b.lemma, b.pos, ezafe || isEzY)
                    val rom =
                        if (b.reading.isNotEmpty()) b.reading + (if (isEzY) "-ye" else "-i") else ""
                    return host.makeEntry(
                        V2EntrySpec(
                            raw,
                            b.lemma,
                            b.pos,
                            b.shortGloss,
                            V2GrammarPackEngine.splitSenses(b.senses, 3),
                            cl,
                            reading = rom,
                            subpos = if (isEzY) "ezafe -ye" else "indef./rel. -i",
                            morphemes =
                                listOf(
                                    MorphemePiece(st, b.shortGloss, b.pos),
                                    MorphemePiece(
                                        ysuf,
                                        if (isEzY) "ezafe (-ye)" else "a / the…that (-i)",
                                        "suffix",
                                    ),
                                ),
                            features =
                                if (isEzY) mapOf("ezafe" to "yes") else mapOf("indef" to "yes"),
                            meta =
                                V2NotesConcepts(
                                    extraNote =
                                        "${b.lemma} + ${if (isEzY) "ezafe -ye" else "indefinite/relative -i"}.",
                                    extraConcepts =
                                        listOf(if (isEzY) "fa:ezafe_linker" else "core:indefinite"),
                                ),
                        )
                    )
                }
            }
        }
        return tryPeelTehraniCopulaOrRa(raw, norm)
    }

    private fun tryPeelTehraniCopulaOrRa(raw: String, norm: String): UniversalEntry? {
        if (norm.endsWith("ه") && norm.length >= 4) {
            val st = norm.dropLast(1)
            val b = host.faLex(st).firstOrNull { it.pos in setOf("adj", "adv", "noun") }
            if (b != null) {
                return host.makeEntry(
                    V2EntrySpec(
                        raw,
                        b.lemma,
                        b.pos,
                        "${b.shortGloss} is",
                        listOf("spoken Tehrani ${b.lemma} + است (‘is ${b.shortGloss}’)"),
                        host.cards("fa:clitic:copula", "fa:reg:tehrani"),
                        reading = if (b.reading.isNotEmpty()) "${b.reading}-e" else "",
                        subpos = "+spoken copula -e",
                        morphemes =
                            listOf(
                                MorphemePiece(st, b.shortGloss, b.pos),
                                MorphemePiece("ه", "is (است)", "copula"),
                            ),
                        features = mapOf("copula" to "3sg_spoken", "register" to "colloquial"),
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Spoken Tehrani fuses است (‘is’) onto ${b.lemma} as unstressed -ه (-e).",
                                extraConcepts = listOf("fa:tehrani_spoken_shifts", "core:clitic"),
                            ),
                    )
                )
            }
        }
        if (norm.endsWith("و") && norm.length >= 4) {
            val st = norm.dropLast(1)
            val b = host.faLex(st).firstOrNull { it.pos == "noun" || it.pos == "pron" }
            if (b != null) {
                return host.makeEntry(
                    V2EntrySpec(
                        raw,
                        b.lemma,
                        b.pos,
                        "${b.shortGloss} (DO)",
                        listOf("spoken Tehrani ${b.lemma} + را (specific direct object)"),
                        host.cards("fa:postp:ra", "fa:reg:tehrani"),
                        reading = if (b.reading.isNotEmpty()) "${b.reading}-o" else "",
                        subpos = "+spoken را (-o)",
                        morphemes =
                            listOf(
                                MorphemePiece(st, b.shortGloss, b.pos),
                                MorphemePiece("و", "DO (را)", "postp"),
                            ),
                        features = mapOf("obj_ra" to "spoken", "register" to "colloquial"),
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Spoken Tehrani fuses direct-object marker را onto ${b.lemma} as -و (-o).",
                                extraConcepts =
                                    listOf("fa:ra_object_marker", "fa:tehrani_spoken_shifts"),
                            ),
                    )
                )
            }
        }
        return null
    }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary
            val w1n = foldFa(tokens[wi].raw)
            val f1 = p1?.features.orEmpty()
            if (
                (w1n == "را" || !f1["obj_ra"].isNullOrEmpty()) &&
                    k >= if (w1n == "را" || w1n == "رو") 1 else 0
            ) {
                val stWi = if ((w1n == "را" || w1n == "رو") && k > 0) wordIdxs[k - 1] else wi
                val surfRa =
                    if (stWi != wi) "${tokens[stWi].raw} ${tokens[wi].raw}" else tokens[wi].raw
                out +=
                    ClauseBracket(
                        "ra_specific_object",
                        "را (DO)",
                        "Specific direct object ($surfRa)",
                        surfRa,
                        "Persian marks specific/definite direct objects with را (spoken رو / -و) right at the end of the object phrase.",
                        stWi,
                        wi,
                    )
            }
            if (k + 1 < wordIdxs.size) {
                appendPairConstructionsFa(tokens, wordIdxs, k, wi, w1n, p1, f1, out)
            }
        }
        return out
    }

    private fun appendPairConstructionsFa(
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
        val w2n = foldFa(tokens[wj].raw)
        if ((w1n == "می" || w1n == "نمی") && p1?.pos == "part" && p2?.pos == "verb") {
            out +=
                ClauseBracket(
                    "spaced_mi_verb",
                    "می‌+verb",
                    "Spaced imperfective prefix (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Standard Persian joins “${tokens[wi].raw}” and “${tokens[wj].raw}” with ZWNJ (نیم‌فاصله: ${tokens[wi].raw}‌${tokens[wj].raw}).",
                    wi,
                    wj,
                )
        }
        if (p1?.lemma == "داشتن" && f1["neg"] != "yes" && w1n.startsWith("دار")) {
            appendDashtanProgressiveFa(tokens, wordIdxs, k, wi, out)
        }
        if (
            p1?.lemma == "خواستن" &&
                !w1n.startsWith("می") &&
                !w1n.startsWith("نمی") &&
                w2n in host.pastStems
        ) {
            out +=
                ClauseBracket(
                    "future_khastan",
                    "خواهد+past",
                    "Formal future (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Conjugated خواستن (“${tokens[wi].raw}”) + bare past stem (“${tokens[wj].raw}”) forms the formal Persian future tense.",
                    wi,
                    wj,
                )
        }
        appendPassiveLightOrEzafeFa(tokens, wi, wj, w1n, w2n, p1, p2, f1, out)
    }

    private fun appendPassiveLightOrEzafeFa(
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
        val nonPreverbs =
            setOf(
                "من",
                "تو",
                "او",
                "ما",
                "شما",
                "این",
                "آن",
                "اون",
                "امروز",
                "دیروز",
                "فردا",
                "الان",
                "خیلی",
                "همیشه",
                "هنوز",
            )
        val dashtanPreverbs =
            setOf(
                "دوست",
                "نیاز",
                "احتیاج",
                "انتظار",
                "امید",
                "قصد",
                "خبر",
                "وجود",
                "حوصله",
                "علاقه",
            )
        val isPastPtcp =
            f1["form"] == "ptcp" ||
                (w1n.endsWith("ه") && w1n.length >= 3 && w1n.dropLast(1) in host.pastStems)
        if (isPastPtcp && p2?.lemma == "شدن") {
            out +=
                ClauseBracket(
                    "passive_shodan",
                    "passive",
                    "Passive construction (${tokens[wi].raw} ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Past participle “${tokens[wi].raw}” + شدن (“${tokens[wj].raw}”) forms the Persian passive voice.",
                    wi,
                    wj,
                )
        } else if (
            p1?.pos in setOf("noun", "adj", "adv") &&
                w1n !in nonPreverbs &&
                f1["ezafe"] == null &&
                p2?.pos == "verb" &&
                p2.lemma in LIGHT_VERBS_FA &&
                !(p2.lemma == "داشتن" && w1n !in dashtanPreverbs)
        ) {
            out +=
                ClauseBracket(
                    "compound_light_verb",
                    "فعل مرکب",
                    "Compound light verb (${tokens[wi].raw} + ${p2.lemma})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Preverb “${tokens[wi].raw}” pairs with light verb “${p2.lemma}” (“${tokens[wj].raw}”) to form one compound predicate.",
                    wi,
                    wj,
                )
        }
        val ezPron = setOf("من", "تو", "او", "ما", "شما", "آنها", "اونها", "خود")
        val ezTrigger =
            !f1["ezafe"].isNullOrEmpty() ||
                (p1?.pos == "noun" && !w1n.endsWith("ی") && (p2?.pos == "adj" || w2n in ezPron))
        if (
            ezTrigger &&
                w2n !in setOf("را", "رو", "و", "که", "است", "بود", "هم") &&
                p2?.pos !in setOf("verb", "aux", "conj", "conj_sub", "part")
        ) {
            out +=
                ClauseBracket(
                    "ezafe_chain",
                    "اضافه (-e)",
                    "Ezafe modifier link (${tokens[wi].raw} + ${tokens[wj].raw})",
                    "${tokens[wi].raw} ${tokens[wj].raw}",
                    "Spoken ezafe vowel -e / -ye links head “${tokens[wi].raw}” to modifier/possessor “${tokens[wj].raw}”.",
                    wi,
                    wj,
                )
        }
    }

    private fun appendDashtanProgressiveFa(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val stopPuncts = setOf(".", "!", "?", "؟", "،", "؛")
        for (mOff in (k + 1) until minOf(k + 6, wordIdxs.size)) {
            val wm = wordIdxs[mOff]
            if (tokens.subList(wi + 1, wm).any { it.kind == "punct" && it.raw in stopPuncts }) break
            val pm = tokens[wm].primary
            val wmN = foldFa(tokens[wm].raw)
            if (
                pm?.pos == "verb" &&
                    (wmN.startsWith("می") || pm.features["tense"] in setOf("pres", "past_impf"))
            ) {
                val surfD =
                    if (mOff > k + 1) "${tokens[wi].raw} … ${tokens[wm].raw}"
                    else "${tokens[wi].raw} ${tokens[wm].raw}"
                out +=
                    ClauseBracket(
                        "progressive_dashtan",
                        "داشتن+می‌",
                        "Live progressive ($surfD)",
                        surfD,
                        "Conjugated داشتن + می‌- verb expresses an action underway right this moment.",
                        wi,
                        wm,
                    )
                break
            }
        }
    }
}
