package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.EnGrammarRules.ACTIVE_PERF_PARTICIPLES
import co.fallsoft.vipi.immersion.EnGrammarRules.BE_FORMS
import co.fallsoft.vipi.immersion.EnGrammarRules.CARDINAL_NUMS
import co.fallsoft.vipi.immersion.EnGrammarRules.CLOSED_EXACT
import co.fallsoft.vipi.immersion.EnGrammarRules.COPULA_OR_MODALS
import co.fallsoft.vipi.immersion.EnGrammarRules.DET_LIKE
import co.fallsoft.vipi.immersion.EnGrammarRules.DO_FORMS
import co.fallsoft.vipi.immersion.EnGrammarRules.DO_NON_VERB_OBJS
import co.fallsoft.vipi.immersion.EnGrammarRules.FINITE_VERBS_AFTER
import co.fallsoft.vipi.immersion.EnGrammarRules.HAVE_FORMS
import co.fallsoft.vipi.immersion.EnGrammarRules.HER_NON_HEADS
import co.fallsoft.vipi.immersion.EnGrammarRules.LIKE_VERB_PREV
import co.fallsoft.vipi.immersion.EnGrammarRules.MODAL_GLOSS
import co.fallsoft.vipi.immersion.EnGrammarRules.PERF_MID_ADVS
import co.fallsoft.vipi.immersion.EnGrammarRules.PRON_HOSTS_FOR_S
import co.fallsoft.vipi.immersion.EnGrammarRules.SCONJ_PREV_VERBS
import co.fallsoft.vipi.immersion.EnGrammarRules.SPOKEN_REDUCTIONS
import co.fallsoft.vipi.immersion.EnGrammarRules.SUBJ_PRON
import co.fallsoft.vipi.immersion.EnGrammarRules.THERE_EXPL_NEXT
import co.fallsoft.vipi.immersion.EnGrammarRules.TO_PREV_PREPS
import co.fallsoft.vipi.immersion.EnGrammarRules.foldEn

/**
 * Context-sensitive clitic, auxiliary, modal, and closed-class disambiguator for English (`en`).
 */
internal class EnGrammarDisambiguator(private val host: EnGrammarAnalyzer) {
    fun resolveClosedOrClitic(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? {
        analyzeCliticContraction(ctx)?.let {
            return it
        }
        analyzeSpokenOrModal(ctx)?.let {
            return it
        }
        analyzePrimaryAux(ctx)?.let {
            return it
        }
        return analyzeMultiRoleClosed(ctx)
    }

    private fun analyzeCliticContraction(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? =
        when (ctx.low) {
            "n't" ->
                host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "not",
                        "part",
                        "not (n’t)",
                        listOf("contracted negative particle not"),
                        host.cards("en:contr:neg_nt"),
                        reading = "/nt/",
                        subpos = "neg enclitic",
                        morphemes = listOf(MorphemePiece(ctx.raw, "not", "neg")),
                        features = mapOf("neg" to "yes", "clitic" to "yes"),
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Contracted not — moves with the auxiliary in questions (Don’t you…?).",
                                extraConcepts =
                                    listOf("en:contractions_possessive", "core:negation"),
                            ),
                    )
                )
            "'m",
            "'re" -> {
                val isM = ctx.low == "'m"
                val gl = if (isM) "am" else "are"
                val feats =
                    if (isM)
                        mapOf("tense" to "pres", "clitic" to "yes", "per" to "1", "num" to "sg")
                    else mapOf("tense" to "pres", "clitic" to "yes")
                host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "be",
                        "aux",
                        gl,
                        listOf("contracted $gl (be)"),
                        host.cards("en:contr:aux_be"),
                        reading = if (isM) "/m/" else "/ɹ/",
                        subpos = "pres clitic",
                        morphemes = listOf(MorphemePiece(ctx.raw, gl, "aux")),
                        features = feats,
                        paradigm = host.enParadigm("be"),
                        meta =
                            V2NotesConcepts(
                                extraNote = "Contraction of am/are.",
                                extraConcepts = listOf("en:contractions_possessive"),
                            ),
                    )
                )
            }
            "'ve" ->
                host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "have",
                        "aux",
                        "have",
                        listOf("contracted perfect auxiliary have"),
                        host.cards("en:contr:aux_have_will_would"),
                        reading = "/v/",
                        subpos = "perf clitic",
                        morphemes = listOf(MorphemePiece(ctx.raw, "have", "aux")),
                        features = mapOf("tense" to "pres", "clitic" to "yes"),
                        paradigm = host.enParadigm("have"),
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Contraction of have (should’ve = should have, NEVER *should of!).",
                                extraConcepts =
                                    listOf(
                                        "en:contractions_possessive",
                                        "en:present_perfect_vs_past",
                                    ),
                            ),
                    )
                )
            "'ll" ->
                host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "will",
                        "aux",
                        "will",
                        listOf("contracted future modal will"),
                        host.cards("en:contr:aux_have_will_would"),
                        reading = "/l/",
                        subpos = "fut modal clitic",
                        morphemes = listOf(MorphemePiece(ctx.raw, "will", "modal")),
                        features = mapOf("tense" to "fut", "clitic" to "yes"),
                        meta =
                            V2NotesConcepts(
                                extraNote = "Contraction of future modal will.",
                                extraConcepts =
                                    listOf("en:contractions_possessive", "en:modals_semi_modals"),
                            ),
                    )
                )
            "'d" -> analyzeCliticD(ctx)
            "'s",
            "'" -> analyzeCliticS(ctx)
            else -> null
        }

    private fun analyzeCliticD(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry {
        val midAdv = ctx.nextN in setOf("already", "never", "just", "ever", "always")
        val isHad =
            ctx.nextN == "better" ||
                ctx.nextN in ACTIVE_PERF_PARTICIPLES ||
                (midAdv && host.isPastParticiple(ctx.next2Raw)) ||
                (host.isPastParticiple(ctx.nextRaw) && !host.canBeBaseVerb(ctx.nextRaw))
        val gl = if (isHad) "had" else "would"
        val note =
            if (isHad) "Disambiguated as ‘had’ (before past participle or ‘had better’)."
            else "Disambiguated as modal ‘would’ (+ bare verb)."
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                if (isHad) "have" else "would",
                "aux",
                gl,
                listOf("contracted $gl"),
                host.cards("en:contr:aux_have_will_would"),
                reading = "/d/",
                subpos = if (isHad) "past perf clitic" else "cond modal clitic",
                morphemes = listOf(MorphemePiece(ctx.raw, gl, "aux")),
                features =
                    if (isHad) mapOf("tense" to "past", "clitic" to "yes")
                    else mapOf("mood" to "cond", "clitic" to "yes"),
                paradigm = if (isHad) host.enParadigm("have") else emptyMap(),
                meta =
                    V2NotesConcepts(
                        extraNote = note,
                        extraConcepts =
                            listOf("en:contractions_possessive", "en:modals_semi_modals"),
                    ),
            )
        )
    }

    private fun analyzeCliticS(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry {
        if (ctx.low == "'") {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "'s",
                    "part",
                    "possessive (s’)",
                    listOf("plural possessive apostrophe on -s plural nouns"),
                    host.cards("en:clitic:poss_s"),
                    subpos = "pl. poss.",
                    morphemes = listOf(MorphemePiece(ctx.raw, "of (possessive)", "clitic")),
                    features = mapOf("case" to "gen", "num" to "pl"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Regular -s plural nouns add only ’ for possession.",
                            extraConcepts = listOf("en:contractions_possessive", "core:genitive"),
                        ),
                )
            )
        }
        if (ctx.prevN == "let") {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "we",
                    "pron",
                    "us (let’s)",
                    listOf("contracted us in inclusive let’s (= let us)"),
                    host.cards("en:pron:core"),
                    reading = "/s/",
                    subpos = "1pl hortative",
                    features = mapOf("per" to "1", "num" to "pl"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "let’s = let us.",
                            extraConcepts = listOf("en:contractions_possessive"),
                        ),
                )
            )
        }
        val midAdv = ctx.nextN in setOf("already", "never", "just", "ever")
        val isHas =
            ctx.nextN in ACTIVE_PERF_PARTICIPLES || (midAdv && host.isPastParticiple(ctx.next2Raw))
        val isNounIs =
            ctx.nextN in setOf("gonna", "gotta", "been") ||
                (ctx.nextN.endsWith("ing") &&
                    ctx.nextN.length > 4 &&
                    !host.looksNominalHead(ctx.nextRaw))
        if (ctx.prevN in PRON_HOSTS_FOR_S || isNounIs) {
            val useHas = isHas || ctx.nextN in setOf("been", "gotta", "got", "gotten")
            val gl = if (useHas) "has" else "is"
            val cid = if (useHas) "en:contr:aux_have_will_would" else "en:contr:aux_be"
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    if (useHas) "have" else "be",
                    "aux",
                    gl,
                    listOf("contracted 3sg $gl"),
                    host.cards(cid),
                    reading = "/z/",
                    subpos = "3sg clitic",
                    morphemes = listOf(MorphemePiece(ctx.raw, gl, "aux")),
                    features =
                        mapOf("per" to "3", "num" to "sg", "tense" to "pres", "clitic" to "yes"),
                    paradigm = host.enParadigm(if (useHas) "have" else "be"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Disambiguated as ‘$gl’ (not possessive ’s!).",
                            extraConcepts = listOf("en:contractions_possessive"),
                        ),
                )
            )
        }
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                "'s",
                "part",
                "possessive (’s)",
                listOf("possessive clitic ’s marking owner, author, or duration"),
                host.cards("en:clitic:poss_s"),
                reading = "/z/",
                subpos = "possessive",
                morphemes = listOf(MorphemePiece(ctx.raw, "’s (of)", "clitic")),
                features = mapOf("case" to "gen"),
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Possessive clitic ’s (disambiguated from verb contraction ’s).",
                        extraConcepts = listOf("en:contractions_possessive", "core:genitive"),
                    ),
            )
        )
    }

    private fun analyzeSpokenOrModal(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? {
        SPOKEN_REDUCTIONS[ctx.low]?.let { sp ->
            val rmNote = host.regMarkerNote(ctx.low) ?: "Informal spoken contraction (${sp.gloss})."
            val par =
                if (sp.lemma in setOf("go", "want", "get", "be")) host.enParadigm(sp.lemma)
                else emptyMap()
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    sp.lemma,
                    sp.pos,
                    sp.gloss.take(20),
                    listOf(rmNote),
                    host.cards("en:contr:spoken"),
                    subpos = "spoken contr.",
                    morphemes = sp.morphemes,
                    features = mapOf("register" to "colloquial"),
                    paradigm = par,
                    meta =
                        V2NotesConcepts(
                            extraNote = rmNote,
                            extraConcepts = listOf("en:contractions_possessive", "core:register"),
                        ),
                )
            )
        }
        if (ctx.low == "cannot") {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "cannot",
                    "aux",
                    "cannot (can + not)",
                    listOf("single-word negative form of modal can"),
                    host.cards("en:modal:core", "en:contr:neg_nt"),
                    reading = "/ˈkæn.ɒt/",
                    subpos = "neg modal",
                    morphemes =
                        listOf(
                            MorphemePiece("can", "be able", "modal"),
                            MorphemePiece("not", "not", "neg"),
                        ),
                    features = mapOf("neg" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Standard written form of can + not.",
                            extraConcepts = listOf("en:modals_semi_modals", "core:negation"),
                        ),
                )
            )
        }
        val (mLem, mGl) = MODAL_GLOSS[ctx.low] ?: return null
        val nounModal =
            ctx.low in setOf("may", "will", "can") &&
                ctx.prevN in setOf("the", "a", "an", "his", "her", "their", "in") &&
                !(ctx.low == "may" && !ctx.rawNfc[0].isUpperCase())
        val monthMay = ctx.low == "may" && ctx.rawNfc[0].isUpperCase() && !ctx.isSentStart
        if (nounModal || monthMay) return null
        val unote = host.usageNoteFor(mLem)
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                mLem,
                "aux",
                mGl,
                listOf("modal auxiliary $mLem ($mGl) + bare infinitive"),
                host.cards("en:modal:core"),
                subpos = "modal",
                morphemes = listOf(MorphemePiece(ctx.raw, mGl, "modal")),
                features = mapOf("modal" to "yes"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = listOf("en:modals_semi_modals"),
                    ),
            )
        )
    }

    private fun analyzePrimaryAux(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? {
        BE_FORMS[ctx.low]?.let {
            return buildBeEntry(ctx, it)
        }
        HAVE_FORMS[ctx.low]?.let {
            return buildHaveEntry(ctx, it)
        }
        DO_FORMS[ctx.low]?.let {
            return buildDoEntry(ctx, it)
        }
        return null
    }

    private fun buildBeEntry(
        ctx: EnGrammarAnalyzer.EnWordCtx,
        spec: EnGrammarRules.AuxVerbSpec,
    ): UniversalEntry {
        val isPass =
            host.isPastParticiple(ctx.nextRaw) && ctx.nextN != "been" && ctx.nextN != "gone"
        val unote = host.usageNoteFor("be")
        val bp =
            if (ctx.prevN == "there" && !isPass && !ctx.nextN.endsWith("ing")) "verb" else "aux"
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                "be",
                bp,
                spec.gloss,
                listOf("be — ${spec.subpos}"),
                host.cards(if (isPass) "en:voice:PASSIVE" else "en:aux:be_prog_pass"),
                subpos = spec.subpos,
                features = spec.features,
                paradigm = host.enParadigm("be"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = listOf(if (isPass) "core:passive" else "core:progressive"),
                    ),
            )
        )
    }

    private fun buildHaveEntry(
        ctx: EnGrammarAnalyzer.EnWordCtx,
        spec: EnGrammarRules.AuxVerbSpec,
    ): UniversalEntry {
        val perfAdv = ctx.nextN in PERF_MID_ADVS
        val isPerf =
            ((ctx.nextN == "n't" || ctx.nextN == "not") &&
                (host.isPastParticiple(ctx.next2Raw) || ctx.next2N == "better")) ||
                host.isPastParticiple(ctx.nextRaw) ||
                (perfAdv && host.isPastParticiple(ctx.next2Raw)) ||
                (ctx.low == "had" && ctx.nextN == "better")
        val cid =
            when {
                ctx.low == "had" && ctx.nextN == "better" -> "en:modal:semi"
                isPerf -> "en:aux:have_perf"
                else -> "en:tense:PRS"
            }
        val unote = host.usageNoteFor("have")
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                "have",
                if (isPerf) "aux" else "verb",
                spec.gloss,
                listOf(
                    "${if (isPerf) "perfect auxiliary" else "possess / have to"} (${spec.subpos})"
                ),
                host.cards(cid),
                subpos = spec.subpos,
                features = spec.features,
                paradigm = host.enParadigm("have"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            if (isPerf) listOf("en:present_perfect_vs_past") else emptyList(),
                    ),
            )
        )
    }

    private fun buildDoEntry(
        ctx: EnGrammarAnalyzer.EnWordCtx,
        spec: EnGrammarRules.AuxVerbSpec,
    ): UniversalEntry {
        val isAux =
            ctx.low in setOf("do", "does", "did") &&
                (ctx.nextN == "n't" ||
                    ctx.nextN == "not" ||
                    ctx.nextN in SUBJ_PRON ||
                    (host.canBeBaseVerb(ctx.nextRaw) && ctx.nextN !in DO_NON_VERB_OBJS) ||
                    (ctx.isSentStart && ctx.nextN in DET_LIKE))
        val unote = host.usageNoteFor("do")
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                "do",
                if (isAux) "aux" else "verb",
                spec.gloss,
                listOf(
                    "${if (isAux) "do-support auxiliary" else "perform task/action"} (${spec.subpos})"
                ),
                host.cards(if (isAux) "en:aux:do_support" else "en:contrast:make_do"),
                subpos = spec.subpos,
                features = spec.features,
                paradigm = host.enParadigm("do"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            listOf(if (isAux) "en:aux_do_support" else "en:make_do_say_tell"),
                    ),
            )
        )
    }

    private fun analyzeMultiRoleClosed(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? {
        analyzeToOrHer(ctx)?.let {
            return it
        }
        analyzeDemRelOrThere(ctx)?.let {
            return it
        }
        analyzeDegreeOrSuch(ctx)?.let {
            return it
        }
        analyzeLikeUpOutOrBack(ctx)?.let {
            return it
        }
        analyzeWellAboutNoAllOrTemporal(ctx)?.let {
            return it
        }
        return analyzeCardinalEraOrClosedExact(ctx)
    }

    private fun analyzeToOrHer(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? {
        if (ctx.low == "to") {
            val prevPrep = ctx.prevN in TO_PREV_PREPS
            val splitAdv = ctx.nextN in setOf("not", "never", "always", "quickly", "really", "also")
            val isInf =
                !prevPrep &&
                    (host.canBeBaseVerb(ctx.nextRaw) ||
                        (splitAdv && host.canBeBaseVerb(ctx.next2Raw))) &&
                    !(ctx.nextRaw.isNotEmpty() && ctx.nextRaw[0].isUpperCase())
            val tp = if (isInf) "part" else "prep"
            val unote = host.usageNoteFor("to")
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "to",
                    tp,
                    if (isInf) "to (+ verb)" else "to / toward",
                    listOf(if (isInf) "infinitive marker" else "preposition (+ noun / -ing)"),
                    host.cards(if (isInf) "en:form:TO_INF" else "en:prep:in_on_at"),
                    reading = "/tuː/",
                    subpos = if (isInf) "inf. marker" else "",
                    meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
                )
            )
        }
        if (ctx.low == "her") {
            val isPoss =
                (host.looksNominalHead(ctx.nextRaw) && ctx.nextN !in HER_NON_HEADS) ||
                    ctx.nextN == "own"
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    if (isPoss) "her" else "she",
                    if (isPoss) "det" else "pron",
                    if (isPoss) "her (poss.)" else "her (obj.)",
                    listOf(
                        if (isPoss) "3sg feminine possessive" else "3sg feminine object pronoun"
                    ),
                    host.cards("en:pron:core"),
                    reading = "/hɝ/",
                    subpos = "3sg f",
                    features = mapOf("per" to "3", "num" to "sg", "gen" to "f"),
                )
            )
        }
        return null
    }

    private fun analyzeDemRelOrThere(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? {
        when (ctx.low) {
            "this",
            "these",
            "those" -> {
                val dlem = if (ctx.low == "this" || ctx.low == "these") "this" else "that"
                val isDet = host.looksNominalHead(ctx.nextRaw) && ctx.nextN !in COPULA_OR_MODALS
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        dlem,
                        if (isDet) "det" else "pron",
                        ctx.low,
                        listOf("demonstrative ${if (isDet) "determiner" else "pronoun"}"),
                        host.cards("en:det:quant_dem"),
                        subpos = "dem",
                        features = mapOf("num" to if (ctx.low == "this") "sg" else "pl"),
                    )
                )
            }
            "that" -> return analyzeThat(ctx)
            "which",
            "what" -> {
                val preps = setOf("in", "of", "on", "at", "for", "with", "by", "from", "to")
                val isDet =
                    host.looksNominalHead(ctx.nextRaw) &&
                        ctx.nextN !in SUBJ_PRON &&
                        ctx.prevN !in preps &&
                        (ctx.low == "what" ||
                            ctx.nextN in setOf("case", "point", "way", "time", "part"))
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        ctx.low,
                        if (isDet) "det" else "pron",
                        ctx.low,
                        listOf("relative/interrogative ${ctx.low}"),
                        host.cards("en:pron:core"),
                        subpos = "wh",
                    )
                )
            }
            "there" -> {
                val isExpl =
                    ctx.nextN in THERE_EXPL_NEXT || ctx.prevN in setOf("is", "are", "was", "were")
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "there",
                        if (isExpl) "pron" else "adv",
                        if (isExpl) "there (existential)" else "there",
                        listOf(if (isExpl) "existential there" else "locative adverb there"),
                        host.cards(if (isExpl) "en:pron:core" else "en:pos:adv"),
                        reading = "/ðɛɹ/",
                    )
                )
            }
        }
        return null
    }

    private fun analyzeThat(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry {
        val (tp, cid, gl) =
            if (ctx.prevN in SCONJ_PREV_VERBS || ctx.prevPos == "verb") {
                val isObjDet =
                    ctx.prevPos == "verb" &&
                        ctx.prevN !in SCONJ_PREV_VERBS &&
                        host.looksNominalHead(ctx.nextRaw) &&
                        ctx.nextN !in SUBJ_PRON &&
                        !host.canBeBaseVerb(ctx.next2Raw)
                if (isObjDet) Triple("det", "en:det:quant_dem", "that (dem.)")
                else Triple("conj_sub", "en:conj:core", "that (clause)")
            } else if (!ctx.isSentStart && ctx.prevPos in setOf("noun", "propn", "pron")) {
                Triple("pron", "en:pron:core", "that (who/which)")
            } else if (
                host.looksNominalHead(ctx.nextRaw) &&
                    ctx.nextN !in SUBJ_PRON &&
                    ctx.nextN !in setOf("is", "was", "has", "will", "would", "can", "could")
            ) {
                Triple("det", "en:det:quant_dem", "that (dem.)")
            } else {
                Triple("pron", "en:pron:core", "that")
            }
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                "that",
                tp,
                gl,
                listOf("English $tp ‘that’"),
                host.cards(cid),
                reading = "/ðæt/",
                meta =
                    V2NotesConcepts(
                        extraConcepts =
                            if (tp == "pron") listOf("core:relative_clause") else emptyList()
                    ),
            )
        )
    }

    private fun analyzeDegreeOrSuch(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? {
        when (ctx.low) {
            "more",
            "most",
            "less",
            "least" -> {
                val nxtLex = host.enLex(ctx.nextN)
                val nxtAdjAdv =
                    nxtLex.any { it.pos == "adj" || it.pos == "adv" } &&
                        nxtLex.none {
                            it.pos == "noun" &&
                                V2GrammarPackEngine.extractSenseCount(it.extraJson) > 10
                        }
                val mp =
                    if (nxtAdjAdv || ctx.prevN == "at" || ctx.nextN in setOf("than", "of", ""))
                        "adv"
                    else "adj"
                val degKind =
                    if (ctx.low == "more" || ctx.low == "less") "comparative" else "superlative"
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        ctx.low,
                        mp,
                        ctx.low,
                        listOf("$degKind $mp ‘${ctx.low}’"),
                        host.cards(if (mp == "adv") "en:pos:adv" else "en:pos:adj"),
                    )
                )
            }
            "such" -> {
                val sp = if (ctx.nextN == "a" || ctx.nextN == "an") "det" else "adj"
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "such",
                        sp,
                        "such",
                        listOf("predeterminer/adjective such"),
                        host.cards(if (sp == "det") "en:det:quant_dem" else "en:pos:adj"),
                    )
                )
            }
        }
        return null
    }

    private fun analyzeLikeUpOutOrBack(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? {
        when (ctx.low) {
            "like" -> {
                val isV = ctx.prevN in SUBJ_PRON || ctx.prevN in LIKE_VERB_PREV
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "like",
                        if (isV) "verb" else "prep",
                        if (isV) "like (enjoy)" else "like (similar to)",
                        listOf(if (isV) "enjoy / want" else "preposition ‘similar to / such as’"),
                        host.cards(if (isV) "en:tense:PRS" else "en:prep:in_on_at"),
                    )
                )
            }
            "up",
            "out" -> {
                val upP = if (ctx.nextN == "to" || ctx.nextN == "of") "prep" else "adv"
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        ctx.low,
                        upP,
                        ctx.low,
                        listOf("particle/adverb ‘${ctx.low}’"),
                        host.cards("en:pos:adv"),
                    )
                )
            }
            "back" -> {
                val dets = setOf("the", "a", "my", "his", "her", "your", "our", "their", "its")
                val bp = if (ctx.prevN in dets) "noun" else "adv"
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "back",
                        bp,
                        "back",
                        listOf("English $bp ‘back’"),
                        host.cards(if (bp == "noun") "en:pos:noun" else "en:pos:adv"),
                    )
                )
            }
        }
        return null
    }

    private fun analyzeWellAboutNoAllOrTemporal(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? {
        when (ctx.low) {
            "well" -> {
                val wp =
                    when {
                        ctx.prevN in setOf("the", "a", "deep", "oil", "water") -> "noun"
                        ctx.isSentStart && ctx.nextRaw == "," -> "intj"
                        else -> "adv"
                    }
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "well",
                        wp,
                        "well",
                        listOf(if (wp == "adv") "manner adverb of good (‘well’)" else "well"),
                        host.cards("en:pos:adv"),
                    )
                )
            }
            "about" -> {
                val isNum =
                    (ctx.nextRaw.isNotEmpty() && ctx.nextRaw[0].isDigit()) ||
                        ctx.nextN in CARDINAL_NUMS
                val ap = if (isNum) "adv" else "prep"
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "about",
                        ap,
                        if (ap == "adv") "approximately" else "about",
                        listOf("$ap ‘about’"),
                        host.cards(if (ap == "adv") "en:pos:adv" else "en:prep:in_on_at"),
                    )
                )
            }
            "no" -> {
                val np =
                    if (
                        (ctx.isSentStart && ctx.nextRaw.isEmpty()) ||
                            ctx.nextRaw in setOf(",", ".", "!")
                    )
                        "intj"
                    else "det"
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "no",
                        np,
                        "no",
                        listOf("negative determiner / interjection"),
                        host.cards("en:det:quant_dem"),
                        features = mapOf("neg" to "yes"),
                        meta = V2NotesConcepts(extraConcepts = listOf("core:negation")),
                    )
                )
            }
            "all" -> {
                val ap =
                    if (ctx.nextN in setOf("of", "is", "are", "was", "were", "that", "who", ""))
                        "pron"
                    else "det"
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "all",
                        ap,
                        "all",
                        listOf("universal quantifier ‘all’"),
                        host.cards("en:det:quant_dem"),
                    )
                )
            }
            "as" -> return analyzeAsOrTemporal(ctx, isAs = true)
            "before",
            "after",
            "until" -> return analyzeAsOrTemporal(ctx, isAs = false)
        }
        return null
    }

    private fun analyzeAsOrTemporal(
        ctx: EnGrammarAnalyzer.EnWordCtx,
        isAs: Boolean,
    ): UniversalEntry {
        val fin2 = ctx.next2N in FINITE_VERBS_AFTER
        if (isAs) {
            val (ap, cid) =
                if (
                    ctx.prevN == "as" ||
                        (ctx.nextN !in DET_LIKE && ctx.nextN !in SUBJ_PRON && ctx.next2N == "as")
                ) {
                    "adv" to "en:pos:adv"
                } else if (
                    ctx.nextN in SUBJ_PRON ||
                        ctx.nextN.endsWith("ed") ||
                        ctx.nextN.endsWith("ing") ||
                        (ctx.next2N !in setOf("can", "will", "would") && fin2)
                ) {
                    "conj_sub" to "en:conj:core"
                } else {
                    "prep" to "en:prep:in_on_at"
                }
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "as",
                    ap,
                    "as",
                    listOf("English $ap ‘as’"),
                    host.cards(cid),
                    reading = "/æz/",
                )
            )
        }
        val isSc =
            ctx.nextN in SUBJ_PRON ||
                ctx.nextN.endsWith("ing") ||
                (ctx.nextRaw.isNotEmpty() && ctx.next2N != "does" && fin2)
        val bp = if (isSc) "conj_sub" else "prep"
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                ctx.low,
                bp,
                ctx.low,
                listOf("temporal $bp ‘${ctx.low}’"),
                host.cards(if (isSc) "en:conj:core" else "en:prep:in_on_at"),
            )
        )
    }

    private fun analyzeCardinalEraOrClosedExact(ctx: EnGrammarAnalyzer.EnWordCtx): UniversalEntry? {
        if (ctx.low in CARDINAL_NUMS) {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    ctx.low,
                    "num",
                    ctx.low,
                    listOf("cardinal number ${ctx.low}"),
                    host.cards("en:pos:propn_num"),
                    subpos = "cardinal",
                )
            )
        }
        if (ctx.raw in setOf("BC", "AD", "BCE", "CE")) {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    ctx.raw,
                    "noun",
                    ctx.raw,
                    listOf("calendar era ${ctx.raw}"),
                    host.cards("en:pos:propn_num"),
                    subpos = "era",
                )
            )
        }
        val spec = CLOSED_EXACT[ctx.low] ?: return null
        var cp = spec.pos
        if (
            ctx.low in setOf("since", "for", "than") &&
                (ctx.nextN in SUBJ_PRON || ctx.nextN.endsWith("ing"))
        ) {
            cp = "conj_sub"
        }
        val cl = host.enrichCardsEn(host.cards(spec.cardId), ctx.low, spec.lemma, cp)
        val unote = host.usageNoteFor(foldEn(spec.lemma))
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                spec.lemma,
                cp,
                spec.gloss,
                listOf("${spec.gloss} (${spec.lemma})"),
                cl,
                subpos = spec.subpos,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }
}
