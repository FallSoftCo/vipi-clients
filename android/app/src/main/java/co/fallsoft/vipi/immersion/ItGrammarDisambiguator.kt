package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.ItGrammarRules.APOCOPE_ADJ_DET
import co.fallsoft.vipi.immersion.ItGrammarRules.AVERE_FORMS
import co.fallsoft.vipi.immersion.ItGrammarRules.CARDINAL_NUMS
import co.fallsoft.vipi.immersion.ItGrammarRules.CLITIC_FIRST_E_MAP
import co.fallsoft.vipi.immersion.ItGrammarRules.CLITIC_SECOND_IT
import co.fallsoft.vipi.immersion.ItGrammarRules.CLOSED_EXACT
import co.fallsoft.vipi.immersion.ItGrammarRules.COMBINED_GLIE
import co.fallsoft.vipi.immersion.ItGrammarRules.CONTR_IT
import co.fallsoft.vipi.immersion.ItGrammarRules.DECADE_APOS_RE
import co.fallsoft.vipi.immersion.ItGrammarRules.ELIDED_WORDS_IT
import co.fallsoft.vipi.immersion.ItGrammarRules.ESSERE_FORMS
import co.fallsoft.vipi.immersion.ItGrammarRules.MONO_IMP_STEMS
import co.fallsoft.vipi.immersion.ItGrammarRules.foldIt

/**
 * Articulated preposition, elision, apocope, clitic, and auxiliary disambiguator for Italian
 * (`it`).
 */
internal class ItGrammarDisambiguator(private val host: ItGrammarAnalyzer) {
    fun resolveClosedOrClitic(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        analyzeApocopeOrGlie(ctx)?.let {
            return it
        }
        analyzeDaiContrOrElision(ctx)?.let {
            return it
        }
        analyzeCliticClusterOrArticle(ctx)?.let {
            return it
        }
        analyzeComeOrChe(ctx)?.let {
            return it
        }
        analyzeSoloPrimaOrQuale(ctx)?.let {
            return it
        }
        analyzeQuantifiersIt(ctx)?.let {
            return it
        }
        analyzeDemonstrativesIt(ctx)?.let {
            return it
        }
        analyzeNumSiaOrApocAdj(ctx)?.let {
            return it
        }
        return analyzeEssereAvereOrClosed(ctx)
    }

    private fun analyzeApocopeOrGlie(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        if (ctx.low == "po'") {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "poco",
                    "adv",
                    "a bit (poco)",
                    listOf("apocopated poco (‘a little’ — po’ with apostrophe, never *pò!)"),
                    host.cards("it:elision:clitic_sub"),
                    reading = "/ˈpɔ/",
                    subpos = "apocopated",
                    features = mapOf("apocope" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Apocope of poco (spelled po’, never *pò).",
                            extraConcepts = listOf("it:elision_apocope"),
                        ),
                )
            )
        }
        if (ctx.low in setOf("fa'", "da'", "di'", "va'", "sta'")) {
            val (mLem, mGl) = MONO_IMP_STEMS.getValue(ctx.low.dropLast(1))
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    mLem,
                    "verb",
                    "$mGl! (2sg imp.)",
                    listOf("apocopated 2sg imperative of $mLem"),
                    host.cards("it:mood:IMP"),
                    subpos = "2sg imp.",
                    features = mapOf("mood" to "imp", "per" to "2", "num" to "sg"),
                    paradigm = host.itParadigm(mLem),
                    meta = V2NotesConcepts(extraConcepts = listOf("it:elision_apocope")),
                )
            )
        }
        if (DECADE_APOS_RE.matches(ctx.raw)) {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    ctx.raw,
                    "num",
                    "19${ctx.raw.substring(1)}s",
                    listOf("shortened decade ${ctx.raw}"),
                    host.cards("it:pos:propn_num"),
                    subpos = "decade",
                )
            )
        }
        val sp = COMBINED_GLIE[ctx.low] ?: return null
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                if (ctx.low == "gliel'") "glielo" else ctx.low,
                "pron",
                sp.gloss,
                listOf("combined clitic gli/le + ${sp.p2}"),
                host.cards("it:clitic:combined"),
                subpos = "combined clitic",
                morphemes =
                    listOf(
                        MorphemePiece("glie", "to him/her/Lei", "clitic"),
                        MorphemePiece(sp.p2, sp.p2, "clitic"),
                    ),
                features = sp.features,
                meta =
                    V2NotesConcepts(
                        extraNote = "Both gli and le merge into glie- before lo/la/li/le/ne!",
                        extraConcepts = listOf("it:clitic_clusters_ci_ne", "core:clitic"),
                    ),
            )
        )
    }

    private fun analyzeDaiContrOrElision(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        if (
            ctx.low == "dai" &&
                (ctx.isSentStart || ctx.nextRaw in setOf(",", "!", "?", ".") || ctx.nextIsVerb)
        ) {
            val rmNote = host.regMarkerNote("dai") ?: "Colloquial ‘come on! / really?!’."
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "dare",
                    if (ctx.nextRaw in setOf(",", "!", "?")) "intj" else "verb",
                    "come on! / give",
                    listOf(rmNote),
                    host.cards("it:mood:IMP"),
                    reading = "/ˈdai/",
                    subpos = "spoken marker",
                    features = mapOf("register" to "colloquial"),
                    paradigm = host.itParadigm("dare"),
                    meta =
                        V2NotesConcepts(
                            extraNote = rmNote,
                            extraConcepts = listOf("core:discourse_marker", "core:register"),
                        ),
                )
            )
        }
        CONTR_IT[ctx.low]?.let { sp ->
            val short = sp.gloss.substringBefore(" · ").substringBefore(" (")
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "${sp.p1} + il",
                    "contraction",
                    short,
                    listOf("mandatory articulated preposition ${sp.p1} + ${sp.p2} (${sp.gloss})"),
                    host.cards("it:contr:art_prep"),
                    subpos = "preposizione articolata",
                    morphemes =
                        listOf(
                            MorphemePiece(sp.p1, sp.p1, "prep"),
                            MorphemePiece(sp.p2, "the", "det"),
                        ),
                    features = sp.features,
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Fused ${sp.p1} + ${sp.p2} (di + article also means partitive ‘some’!).",
                            conceptPos = "prep",
                            extraConcepts = listOf("it:articulated_preps", "core:clitic"),
                        ),
                )
            )
        }
        return if (ctx.low.endsWith("'") && ctx.low.length >= 2) analyzeElidedIt(ctx) else null
    }

    private fun analyzeElidedIt(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        val stE = ctx.norm.dropLast(1)
        if (stE == "l") return analyzeElidedL(ctx)
        if (stE == "un") {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "uno",
                    "det",
                    "a / an (f.)",
                    listOf("elided feminine indefinite article una before vowel"),
                    host.cards("it:elision:art"),
                    reading = "/un/",
                    subpos = "f. elided",
                    features = mapOf("gen" to "f", "num" to "sg", "elided" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Always feminine (una → un’amica; masculine un takes NO apostrophe!).",
                            extraConcepts = listOf("it:elision_apocope", "core:indefinite"),
                        ),
                )
            )
        }
        return analyzeElidedCliticOrWord(ctx, stE)
    }

    private fun analyzeElidedL(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry {
        val preps = setOf("di", "a", "da", "in", "con", "su", "per", "tra", "fra")
        if (ctx.nextIsVerb && ctx.prevN !in preps) {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "il",
                    "pron",
                    "him / her / it",
                    listOf("elided 3sg direct-object clitic lo/la before vowel-initial verb"),
                    host.cards("it:clitic:direct_indirect"),
                    reading = "/l/",
                    subpos = "elided clitic",
                    features = mapOf("per" to "3", "num" to "sg", "elided" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Elided object clitic lo/la (triggers participle agreement: L’ho vista!).",
                            extraConcepts =
                                listOf("it:clitic_clusters_ci_ne", "it:passato_prossimo_aux"),
                        ),
                )
            )
        }
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                "il",
                "det",
                "the",
                listOf("elided singular definite article lo/la before vowel"),
                host.cards("it:elision:art"),
                reading = "/l/",
                subpos = "elided art.",
                features = mapOf("num" to "sg", "elided" to "yes"),
                meta =
                    V2NotesConcepts(
                        extraNote = "Both lo and la elide to l’ before vowels.",
                        extraConcepts = listOf("it:elision_apocope", "core:definite"),
                    ),
            )
        )
    }

    private fun analyzeElidedCliticOrWord(
        ctx: ItGrammarAnalyzer.ItWordCtx,
        stE: String,
    ): UniversalEntry? {
        if (stE in setOf("c", "n", "d")) {
            val (ep, elem, egl, ecid) =
                when (stE) {
                    "c" -> listOf("pron", "ci", "there / us (ci)", "it:clitic:ci")
                    "n" -> listOf("pron", "ne", "of it / any (ne)", "it:clitic:ne")
                    else -> listOf("prep", "di", "of / from", "it:elision:clitic_sub")
                }
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    elem,
                    ep,
                    egl,
                    listOf("elided $elem before vowel"),
                    host.cards(ecid),
                    subpos = "elided",
                    features = mapOf("elided" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraConcepts =
                                listOf(
                                    if (ep == "pron") "it:clitic_clusters_ci_ne"
                                    else "it:elision_apocope"
                                )
                        ),
                )
            )
        }
        if (stE in setOf("m", "t", "s", "v")) {
            val cLem = "${stE}i"
            val cGl =
                mapOf(
                        "m" to "me / to me",
                        "t" to "you / to you",
                        "s" to "oneself",
                        "v" to "you all",
                    )
                    .getValue(stE)
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    cLem,
                    "pron",
                    cGl,
                    listOf("elided clitic $cLem before vowel"),
                    host.cards("it:clitic:direct_indirect"),
                    subpos = "elided clitic",
                    features = mapOf("elided" to "yes"),
                    meta = V2NotesConcepts(extraConcepts = listOf("it:clitic_clusters_ci_ne")),
                )
            )
        }
        val sp = ELIDED_WORDS_IT[stE] ?: return null
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                sp.lemma,
                sp.pos,
                sp.gloss,
                listOf("elided form of ${sp.lemma} before vowel"),
                host.cards(sp.subpos),
                subpos = "elided",
                features = mapOf("elided" to "yes"),
                meta = V2NotesConcepts(extraConcepts = listOf("it:elision_apocope")),
            )
        )
    }

    private fun analyzeCliticClusterOrArticle(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        if (ctx.low in CLITIC_FIRST_E_MAP && ctx.nextLow in CLITIC_SECOND_IT) {
            val baseCl = CLITIC_FIRST_E_MAP.getValue(ctx.low)
            val gl =
                mapOf(
                        "mi" to "to me / myself",
                        "ti" to "to you / yourself",
                        "si" to "oneself",
                        "ci" to "to us / there",
                        "vi" to "to you all",
                    )
                    .getValue(baseCl)
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    baseCl,
                    "pron",
                    gl,
                    listOf("combined-cluster form of $baseCl before ${ctx.nextRaw}"),
                    host.cards("it:clitic:combined"),
                    subpos = "combined clitic",
                    features = mapOf("clitic" to "combined"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Clitic $baseCl shifts -i → -e before lo/la/li/le/ne!",
                            extraConcepts = listOf("it:clitic_clusters_ci_ne", "core:clitic"),
                        ),
                )
            )
        }
        if (ctx.low !in setOf("lo", "la", "li", "le", "gli")) return null
        val nonCliticPrev =
            setOf(
                "di",
                "a",
                "da",
                "in",
                "con",
                "su",
                "per",
                "tra",
                "fra",
                "tutto",
                "tutta",
                "tutti",
                "tutte",
                "entrambi",
                "entrambe",
            )
        val isClitic =
            ctx.low == "li" ||
                ((ctx.nextIsVerb || ctx.prevLow in CLITIC_FIRST_E_MAP) &&
                    ctx.prevN !in nonCliticPrev)
        if (isClitic) {
            val gl =
                mapOf(
                        "lo" to "him / it (m.)",
                        "la" to "her / it (f.)",
                        "li" to "them (m.)",
                        "le" to "them (f.) / to her",
                        "gli" to "to him (or spoken to them)",
                    )
                    .getValue(ctx.low)
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    ctx.low,
                    "pron",
                    gl,
                    listOf("3rd-person pre-verbal clitic ($gl)"),
                    host.cards("it:clitic:direct_indirect"),
                    subpos = "obj clitic",
                    features =
                        mapOf(
                            "per" to "3",
                            "num" to if (ctx.low == "li" || ctx.low == "le") "pl" else "sg",
                        ),
                    meta = V2NotesConcepts(extraConcepts = listOf("it:clitic_clusters_ci_ne")),
                )
            )
        }
        val genD = if (ctx.low == "la" || ctx.low == "le") "f" else "m"
        val numD = if (ctx.low == "gli" || ctx.low == "le") "pl" else "sg"
        val note =
            if (ctx.low == "lo" || ctx.low == "gli")
                "Used before s+consonant, z, gn, ps, x, y (or vowels for gli)!"
            else ""
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                "il",
                "det",
                "the",
                listOf("definite article ($genD.$numD.)"),
                host.cards("it:det:core"),
                subpos = "$genD.$numD",
                features = mapOf("gen" to genD, "num" to numD),
                meta =
                    V2NotesConcepts(
                        extraNote = note,
                        extraConcepts = listOf("it:elision_apocope", "core:definite"),
                    ),
            )
        )
    }

    private fun analyzeComeOrChe(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        when (ctx.low) {
            "come" -> {
                val cp =
                    if (ctx.nextIsVerb && ctx.prevN !in setOf("cosi", "tanto", "proprio"))
                        "conj_sub"
                    else "prep"
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "come",
                        cp,
                        "as / like / how",
                        listOf("Italian $cp ‘come’"),
                        host.cards(if (cp == "conj_sub") "it:conj:core" else "it:prep:core"),
                    )
                )
            }
            "che" -> {
                val isRel =
                    ctx.prevPos in setOf("noun", "propn", "pron") &&
                        ctx.prevN !in setOf("peccato", "paura", "caso", "modo", "volta")
                val cp = if (isRel) "pron" else "conj_sub"
                val unote = host.usageNoteFor("che")
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "che",
                        cp,
                        if (isRel) "who / which / that" else "that / what",
                        listOf(
                            if (isRel) "relative pronoun" else "subordinating conjunction ‘that’"
                        ),
                        host.cards("it:conj:core"),
                        reading = "/ke/",
                        subpos = if (isRel) "rel" else "sub",
                        meta =
                            V2NotesConcepts(
                                usageNotes = unote,
                                extraNote = unote,
                                extraConcepts =
                                    if (isRel) listOf("core:relative_clause") else emptyList(),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun analyzeSoloPrimaOrQuale(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        when (ctx.low) {
            "solo" -> {
                val dets = setOf("il", "un", "una", "uno", "questo", "questa", "quel", "quella")
                val sp = if (ctx.prevLow in dets || ctx.prevLow in CONTR_IT) "adj" else "adv"
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "solo",
                        sp,
                        if (sp == "adj") "alone / single" else "only / just",
                        listOf("Italian $sp ‘solo’"),
                        host.cards(if (sp == "adj") "it:pos:adj" else "it:pos:adv"),
                    )
                )
            }
            "prima" -> {
                val femPrev =
                    setOf(
                        "la",
                        "una",
                        "questa",
                        "quella",
                        "della",
                        "nella",
                        "alla",
                        "dalla",
                        "sulla",
                    )
                val isOrd = ctx.prevLow in femPrev
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        if (isOrd) "primo" else "prima",
                        if (isOrd) "adj" else "adv",
                        if (isOrd) "first (f.)" else "before / earlier",
                        listOf(
                            if (isOrd) "feminine ordinal ‘first’"
                            else "temporal adverb ‘before / earlier’"
                        ),
                        host.cards(if (isOrd) "it:pos:adj" else "it:pos:adv"),
                    )
                )
            }
            "quale",
            "quali" -> {
                val qp =
                    if (ctx.prevLow in setOf("il", "la", "i", "le") || ctx.prevLow in CONTR_IT)
                        "pron"
                    else "det"
                return host.makeEntry(
                    V2EntrySpec(
                        ctx.raw,
                        "quale",
                        qp,
                        "which / who",
                        listOf(
                            "${if (qp == "pron") "relative pronoun" else "interrogative determiner"} quale"
                        ),
                        host.cards(if (qp == "pron") "it:pron:tu_lei" else "it:det:core"),
                    )
                )
            }
        }
        return null
    }

    private fun analyzeQuantifiersIt(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        val quants =
            setOf(
                "altro",
                "altra",
                "altri",
                "altre",
                "molto",
                "molta",
                "molti",
                "molte",
                "tutto",
                "tutta",
                "tutti",
                "tutte",
                "diverso",
                "diversa",
                "diversi",
                "diverse",
                "vario",
                "varia",
                "vari",
                "varie",
            )
        if (ctx.low !in quants) return null
        val qlem =
            when {
                ctx.low.startsWith("altr") -> "altro"
                ctx.low.startsWith("molt") -> "molto"
                ctx.low.startsWith("tutt") -> "tutto"
                ctx.low.startsWith("divers") -> "diverso"
                else -> "vario"
            }
        val arts = setOf("il", "lo", "la", "i", "gli", "le", "un", "una", "un'")
        val qp =
            when {
                (ctx.low == "molto" || ctx.low == "tutto") &&
                    (ctx.nextIsVerb || ctx.prevPos == "verb") -> "adv"
                ctx.prevLow in arts || ctx.prevLow in CONTR_IT ->
                    if (qlem in setOf("altro", "diverso", "vario")) "adj" else "pron"
                ctx.nextRaw.isNotEmpty() &&
                    !ctx.nextIsVerb &&
                    ctx.nextRaw !in setOf(".", ",", "?", "!", ";", ":") -> "det"
                else -> "pron"
            }
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                qlem,
                qp,
                qlem,
                listOf("Italian quantifier/modifier ($qlem)"),
                host.cards(if (qp == "det" || qp == "pron") "it:det:core" else "it:pos:adj"),
            )
        )
    }

    private fun analyzeDemonstrativesIt(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        val dems =
            setOf("questo", "questa", "questi", "queste", "quello", "quella", "quelli", "quelle")
        if (ctx.low !in dems) return null
        val dlem = if (ctx.low.startsWith("quest")) "questo" else "quello"
        val isPron =
            ctx.nextIsVerb ||
                ctx.nextN in setOf("che", "di", "a", "da", "in", "per", "con", "") ||
                ctx.nextRaw in setOf(".", ",", "?", "!")
        val dp = if (isPron) "pron" else "det"
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                dlem,
                dp,
                if (dlem == "questo") "this / these" else "that / those",
                listOf("demonstrative $dp ($dlem)"),
                host.cards("it:det:core"),
                subpos = "dem",
                features =
                    mapOf(
                        "gen" to if (ctx.low.last() in "ae") "f" else "m",
                        "num" to if (ctx.low.last() in "ie") "pl" else "sg",
                    ),
            )
        )
    }

    private fun analyzeNumSiaOrApocAdj(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        if (ctx.low in CARDINAL_NUMS) {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    ctx.low,
                    "num",
                    ctx.low,
                    listOf("Italian cardinal number (${ctx.low})"),
                    host.cards("it:pos:propn_num"),
                    subpos = "cardinal",
                )
            )
        }
        val seiUnits = setOf("anni", "mesi", "giorni", "ore", "minuti", "volte", "persone")
        val isSix =
            ctx.low == "sei" &&
                ctx.prevN !in setOf("tu", "non", "dove", "chi", "come") &&
                !host.isParticipleSurface(ctx.nextRaw) &&
                ctx.nextRaw.isNotEmpty() &&
                !ctx.nextIsVerb &&
                (ctx.prevPos in setOf("prep", "det", "contraction", "verb") ||
                    ctx.nextN in seiUnits)
        if (isSix) {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "sei",
                    "num",
                    "six (6)",
                    listOf("cardinal number six (homograph of tu sei = you are)"),
                    host.cards("it:pos:propn_num"),
                    subpos = "cardinal",
                )
            )
        }
        if (ctx.low == "sia" && !ctx.inSubjCtx && ctx.prevN !in setOf("che", "non")) {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    "sia",
                    "conj",
                    "both / whether (sia … sia/che)",
                    listOf("correlative conjunction sia … che / sia … sia (‘both … and’)"),
                    host.cards("it:conj:core"),
                )
            )
        }
        val sp = APOCOPE_ADJ_DET[ctx.low] ?: return null
        if (ctx.rawNfc == "Gran" && ctx.nextRaw.isNotEmpty() && ctx.nextRaw[0].isUpperCase()) {
            return host.makeEntry(
                V2EntrySpec(
                    ctx.raw,
                    ctx.raw,
                    "propn",
                    ctx.raw,
                    listOf("proper name component (Gran Bretagna)"),
                    host.cards("it:pos:propn_num"),
                )
            )
        }
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                sp.lemma,
                sp.pos,
                sp.gloss,
                listOf("apocopated pre-noun form of ${sp.lemma}"),
                host.enrichCardsIt(emptyList(), ctx.low, sp.lemma, sp.pos),
                subpos = sp.subpos,
                features = mapOf("apocope" to "yes"),
                meta = V2NotesConcepts(extraConcepts = listOf("it:elision_apocope")),
            )
        )
    }

    private fun analyzeEssereAvereOrClosed(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        ESSERE_FORMS[ctx.low]?.let { sp ->
            tryEssereEntry(ctx, sp)?.let {
                return it
            }
        }
        AVERE_FORMS[ctx.low]?.let { sp ->
            return buildAvereEntry(ctx, sp)
        }
        return analyzeClosedExactIt(ctx)
    }

    private fun tryEssereEntry(
        ctx: ItGrammarAnalyzer.ItWordCtx,
        sp: ItGrammarRules.AuxItSpec,
    ): UniversalEntry? {
        val statoNounPrev =
            setOf(
                "lo",
                "il",
                "gli",
                "uno",
                "questo",
                "ogni",
                "dello",
                "nello",
                "allo",
                "dal",
                "sul",
                "capo",
            )
        val capStato =
            ctx.rawNfc.isNotEmpty() &&
                ctx.rawNfc[0].isUpperCase() &&
                (ctx.low == "stato" || ctx.low == "stati") &&
                !ctx.isSentStart
        if (
            capStato || (ctx.low in setOf("stato", "stati", "state") && ctx.prevN in statoNounPrev)
        ) {
            return null
        }
        val tCid = auxTenseCardIt(sp.features, includePastPtcp = true)
        val unote = host.usageNoteFor("essere")
        val ep = if (ctx.prevLow == "c'" || ctx.prevLow == "ci") "verb" else "aux"
        val gl =
            when {
                "ptcp" in sp.subpos -> "been"
                "impf" in sp.subpos || "p.rem" in sp.subpos -> "was / were"
                "fut" in sp.subpos -> "will be"
                else -> "is / am / are"
            }
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                "essere",
                ep,
                gl,
                listOf("essere (‘to be’) — ${sp.subpos}"),
                host.cards("it:aux:essere_avere", tCid),
                subpos = sp.subpos,
                features = sp.features,
                paradigm = host.itParadigm("essere"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = "verb",
                        extraConcepts = listOf("it:passato_prossimo_aux"),
                    ),
            )
        )
    }

    private fun buildAvereEntry(
        ctx: ItGrammarAnalyzer.ItWordCtx,
        sp: ItGrammarRules.AuxItSpec,
    ): UniversalEntry {
        val isAuxAv =
            host.isParticipleSurface(ctx.nextRaw) || ctx.nextN in setOf("gia", "mai", "appena")
        val tCid = auxTenseCardIt(sp.features, includePastPtcp = false)
        val unote = host.usageNoteFor("avere")
        val gl = if ("impf" in sp.subpos || ctx.low == "avuto") "had" else "has / have"
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                "avere",
                if (isAuxAv) "aux" else "verb",
                gl,
                listOf("avere (‘to have’) — ${sp.subpos}"),
                host.cards("it:aux:essere_avere", tCid),
                subpos = sp.subpos,
                features = sp.features,
                paradigm = host.itParadigm("avere"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = "verb",
                        extraConcepts =
                            if (isAuxAv) listOf("it:passato_prossimo_aux") else emptyList(),
                    ),
            )
        )
    }

    private fun analyzeClosedExactIt(ctx: ItGrammarAnalyzer.ItWordCtx): UniversalEntry? {
        val sp = CLOSED_EXACT[ctx.low] ?: return null
        var cp = sp.pos
        var cgl = sp.gloss
        var csub = sp.subpos
        if (
            ctx.low == "ora" &&
                ctx.prevN in setOf("l'", "un'", "mezz'", "ogni", "che", "questa", "quell'")
        ) {
            cp = "noun"
            cgl = "hour / time"
            csub = "f"
        } else if (
            ctx.low == "uno" &&
                (ctx.prevPos == "prep" ||
                    ctx.nextN in setOf("dei", "degli", "delle") ||
                    ctx.nextRaw in setOf(".", ",", "?", "!"))
        ) {
            cp = "num"
        }
        val unote = host.usageNoteFor(foldIt(sp.lemma))
        val feats = if (csub == "f" || csub == "m") mapOf("gen" to csub) else emptyMap()
        return host.makeEntry(
            V2EntrySpec(
                ctx.raw,
                sp.lemma,
                cp,
                cgl,
                listOf("$cgl (${sp.lemma})"),
                host.enrichCardsIt(emptyList(), ctx.low, sp.lemma, cp),
                subpos = csub,
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            if (ctx.low in setOf("tu", "lei", "voi")) listOf("it:tu_vs_lei")
                            else emptyList(),
                    ),
            )
        )
    }

    private fun auxTenseCardIt(fd: Map<String, String>, includePastPtcp: Boolean): String =
        when {
            fd["mood"] == "subj" -> "it:mood:SBJV"
            fd["mood"] == "cond" -> "it:mood:COND"
            fd["tense"] == "impf" -> "it:tense:IPFV"
            fd["tense"] == "fut" -> "it:tense:FUT"
            includePastPtcp && fd["tense"] == "past" -> "it:tense:PST_PFV"
            includePastPtcp && fd["form"] == "ptcp" -> "it:form:PTCP"
            else -> "it:tense:PRS"
        }
}
