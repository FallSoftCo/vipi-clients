package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class MkClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class MkDefSuffixRule(
    val suffix: String,
    val deixis: String,
    val kindLabel: String,
    val cardId: String,
    val stemAdds: List<String>,
)

internal data class MkDeixisMatch(val deixis: String, val label: String, val cardId: String)

internal data class MkFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

/**
 * Static Macedonian (`mk`) 3-way deictic postposed definite articles (`-от/-ов/-он`), clitic
 * doubling, evidential `-л`, `има`-perfect, `да`/`ќе`, romanizer, and UniMorph feature decoders.
 */
internal object MkGrammarRules {
    val TOKEN_RE_MK =
        Regex(
            """[А-Яа-яЃѓЅѕЈјЉљЊњЌќЏџЍѝЀѐèÈ\u0301\u0300]++(?:-[А-Яа-яЃѓЅѕЈјЉљЊњЌќЏџЍѝЀѐèÈ\u0301\u0300]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[А-Яа-яЃѓЅѕЈјЉљЊњЌќЏџЍѝЀѐ]""")

    private val MK_LAT: Map<String, String> =
        mapOf(
            "а" to "a",
            "б" to "b",
            "в" to "v",
            "г" to "g",
            "д" to "d",
            "ѓ" to "gj",
            "е" to "e",
            "ѐ" to "e",
            "ж" to "zh",
            "з" to "z",
            "ѕ" to "dz",
            "и" to "i",
            "ѝ" to "i",
            "ј" to "j",
            "к" to "k",
            "л" to "l",
            "љ" to "lj",
            "м" to "m",
            "н" to "n",
            "њ" to "nj",
            "о" to "o",
            "п" to "p",
            "р" to "r",
            "с" to "s",
            "т" to "t",
            "ќ" to "kj",
            "у" to "u",
            "ф" to "f",
            "х" to "h",
            "ц" to "c",
            "ч" to "ch",
            "џ" to "dzh",
            "ш" to "sh",
        )

    val MK_SHORT_ACC_CLITICS: Set<String> = setOf("ме", "те", "го", "ја", "не", "нè", "ве", "ги")
    val MK_SHORT_DAT_CLITICS: Set<String> = setOf("ми", "ти", "му", "ѝ", "ни", "ви", "им")
    val MK_ALL_OBJ_CLITICS: Set<String> = MK_SHORT_ACC_CLITICS + MK_SHORT_DAT_CLITICS
    val MK_AUX_PRESENT_12: Set<String> = setOf("сум", "си", "сме", "сте")
    val MK_IMA_FORMS: Set<String> =
        setOf(
            "имам",
            "имаш",
            "има",
            "имаме",
            "имате",
            "имаат",
            "немам",
            "немаш",
            "нема",
            "имав",
            "имаше",
        )
    val MK_DA_TRIGGERS: Set<String> =
        setOf(
            "сакам",
            "сакаш",
            "сака",
            "сакаме",
            "сакате",
            "сакаат",
            "можам",
            "можеш",
            "може",
            "можеме",
            "можете",
            "можат",
            "мора",
            "треба",
            "почнувам",
            "одам",
            "нема",
            "ќе",
            "можеле",
            "сакал",
        )

    private val CLITIC_NORM_SET = setOf("го", "ја", "ги", "му", "им", "ми", "ти", "ни", "ви")
    private val L_PTCP_FEATS = listOf("ACT", "AOR", "IPFV", "PST")
    private val DEIX_LABELS =
        mapOf(
            "neutral" to "Neutral article (-от/-та/-то/-те)",
            "proximal" to "Proximal article (-ов/-ва/-во/-ве ‘this’!)",
            "distal" to "Distal article (-он/-на/-но/-не ‘that’!)",
        )

    val MK_DEF_SUFFIXES: List<MkDefSuffixRule> =
        listOf(
            MkDefSuffixRule(
                "иот",
                "neutral",
                "m.sg neutral ‘the’ (adj.)",
                "mk:def:neutral",
                listOf("", "и"),
            ),
            MkDefSuffixRule(
                "иов",
                "proximal",
                "m.sg proximal ‘this’ (adj.)",
                "mk:def:proximal",
                listOf("", "и"),
            ),
            MkDefSuffixRule(
                "ион",
                "distal",
                "m.sg distal ‘that’ (adj.)",
                "mk:def:distal",
                listOf("", "и"),
            ),
            MkDefSuffixRule(
                "ов",
                "proximal",
                "m.sg proximal ‘this’",
                "mk:def:proximal",
                listOf(""),
            ),
            MkDefSuffixRule(
                "ва",
                "proximal",
                "f.sg / pl proximal ‘this’",
                "mk:def:proximal",
                listOf(""),
            ),
            MkDefSuffixRule(
                "во",
                "proximal",
                "n.sg proximal ‘this’",
                "mk:def:proximal",
                listOf(""),
            ),
            MkDefSuffixRule("ве", "proximal", "pl proximal ‘these’", "mk:def:proximal", listOf("")),
            MkDefSuffixRule("он", "distal", "m.sg distal ‘that’", "mk:def:distal", listOf("")),
            MkDefSuffixRule("на", "distal", "f.sg / pl distal ‘that’", "mk:def:distal", listOf("")),
            MkDefSuffixRule("но", "distal", "n.sg distal ‘that’", "mk:def:distal", listOf("")),
            MkDefSuffixRule("не", "distal", "pl distal ‘those’", "mk:def:distal", listOf("")),
            MkDefSuffixRule("от", "neutral", "m.sg neutral ‘the’", "mk:def:neutral", listOf("")),
            MkDefSuffixRule(
                "та",
                "neutral",
                "f.sg / pl neutral ‘the’",
                "mk:def:neutral",
                listOf(""),
            ),
            MkDefSuffixRule("то", "neutral", "n.sg neutral ‘the’", "mk:def:neutral", listOf("")),
            MkDefSuffixRule("те", "neutral", "pl neutral ‘the’", "mk:def:neutral", listOf("")),
        )

    val CLOSED_EXACT_MK: Map<String, MkClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                сум|aux|сум|am / perf. aux (1sg)|tense=pres,per=1,num=sg|mk:tense:PRS
                си|aux|сум|are (2sg) / refl.dat|tense=pres,per=2,num=sg|mk:tense:PRS,mk:pron:core
                е|aux|сум|is (3sg)|tense=pres,per=3,num=sg|mk:tense:PRS
                сме|aux|сум|are (1pl)|tense=pres,per=1,num=pl|mk:tense:PRS
                сте|aux|сум|are (2pl/Вие)|tense=pres,per=2,num=pl|mk:tense:PRS
                се|aux|сум|are (3pl) / refl. clitic|tense=pres,per=3,num=pl|mk:tense:PRS,mk:pron:core
                бев|aux|сум|was (1sg)|tense=impf,per=1,num=sg|mk:tense:IMPF
                беше|aux|сум|was (2/3sg)|tense=impf,per=3,num=sg|mk:tense:IMPF
                бевме|aux|сум|were (1pl)|tense=impf,per=1,num=pl|mk:tense:IMPF
                беа|aux|сум|were (3pl)|tense=impf,per=3,num=pl|mk:tense:IMPF
                бил|aux|сум|been / evidential (m.)|form=l_ptcp,gen=m,num=sg|mk:mood:evidential
                била|aux|сум|been / evidential (f.)|form=l_ptcp,gen=f,num=sg|mk:mood:evidential
                било|aux|сум|been / evidential (n.)|form=l_ptcp,gen=n,num=sg|mk:mood:evidential
                биле|aux|сум|been / evidential (pl.)|form=l_ptcp,num=pl|mk:mood:evidential
                биде|aux|биде|be (3sg da/ќе)|tense=pres,per=3,num=sg|mk:syntax:da
                ќе|aux|ќе|will (invariant future!)|tense=fut|mk:tense:FUT
                би|aux|би|would (invariant cond.!)|mood=cond|mk:mood:COND
                да|aux|да|to (subjunctive) / yes|mood=subj|mk:syntax:da
                дали|part|дали|question particle (Q)|mood=int|mk:part:q
                ли|part|ли|question enclitic|mood=int|mk:part:q
                не|part|не|not / no|polarity=neg|mk:neg:core
                нема|verb|нема|there isn’t / won’t|tense=pres,per=3,num=sg,polarity=neg|mk:neg:core,mk:tense:FUT
                немам|verb|нема|I don’t have|tense=pres,per=1,num=sg,polarity=neg|mk:neg:core
                има|verb|има|has / there is|tense=pres,per=3,num=sg|mk:tense:PRS,mk:tense:IMA_PERF
                имам|verb|има|I have (also има-perf.)|tense=pres,per=1,num=sg|mk:tense:IMA_PERF,mk:tense:PRS
                имаш|verb|има|you have|tense=pres,per=2,num=sg|mk:tense:PRS
                имале|verb|има|had (l-ptcp pl.)|form=l_ptcp,num=pl|mk:mood:evidential
                мора|verb|мора|must / have to|tense=pres,per=3,num=sg|mk:syntax:da
                треба|verb|треба|need to / should|tense=pres,per=3,num=sg|mk:syntax:da
                јас|pron|јас|I|case=nom,per=1,num=sg|mk:pron:core
                ти|pron|ти|you (sg.) / to you|per=2,num=sg|mk:pron:core
                тој|pron|тој|he|case=nom,per=3,num=sg,gen=m|mk:pron:core
                таа|pron|таа|she / that (f.)|case=nom,per=3,num=sg,gen=f|mk:pron:core
                тоа|pron|тоа|it / that (n.)|case=nom,per=3,num=sg,gen=n|mk:pron:core
                ние|pron|ние|we|case=nom,per=1,num=pl|mk:pron:core
                вие|pron|вие|you (pl./polite Вие)|case=nom,per=2,num=pl|mk:pron:core
                тие|pron|тие|they|case=nom,per=3,num=pl|mk:pron:core
                мене|pron|јас|me (full obj.)|case=acc,per=1,num=sg|mk:pron:core,mk:clitic:doubling
                ме|pron|јас|me (acc. clitic)|case=acc,per=1,num=sg|mk:clitic:doubling,mk:pron:core
                ми|pron|јас|to me (dat. clitic)|case=dat,per=1,num=sg|mk:clitic:doubling,mk:pron:core
                тебе|pron|ти|you (full obj.)|case=acc,per=2,num=sg|mk:pron:core,mk:clitic:doubling
                те|pron|ти|you (acc. clitic)|case=acc,per=2,num=sg|mk:clitic:doubling,mk:pron:core
                него|pron|тој|him (full obj.)|case=acc,per=3,num=sg,gen=m|mk:pron:core,mk:clitic:doubling
                го|pron|тој|him / it (acc. clitic!)|case=acc,per=3,num=sg|mk:clitic:doubling,mk:pron:core
                му|pron|тој|to him (dat. clitic!)|case=dat,per=3,num=sg|mk:clitic:doubling,mk:pron:core
                неа|pron|таа|her (full obj.)|case=acc,per=3,num=sg,gen=f|mk:pron:core,mk:clitic:doubling
                ја|pron|таа|her / it (f. acc. clitic!)|case=acc,per=3,num=sg,gen=f|mk:clitic:doubling,mk:pron:core
                ѝ|pron|таа|to her (dat. clitic!)|case=dat,per=3,num=sg,gen=f|mk:clitic:doubling,mk:pron:core
                нас|pron|ние|us (full obj.)|case=acc,per=1,num=pl|mk:pron:core
                нѐ|pron|ние|us (acc. clitic!)|case=acc,per=1,num=pl|mk:clitic:doubling,mk:pron:core
                ни|pron|ние|to us (dat. clitic)|case=dat,per=1,num=pl|mk:clitic:doubling,mk:pron:core
                вас|pron|вие|you pl. (full obj.)|case=acc,per=2,num=pl|mk:pron:core
                ве|pron|вие|you pl./pol. (acc. clitic)|case=acc,per=2,num=pl|mk:clitic:doubling,mk:pron:core
                ви|pron|вие|to you pl./pol. (dat. clitic)|case=dat,per=2,num=pl|mk:clitic:doubling,mk:pron:core
                нив|pron|тие|them (full obj.)|case=acc,per=3,num=pl|mk:pron:core,mk:clitic:doubling
                ги|pron|тие|them (acc. clitic!)|case=acc,per=3,num=pl|mk:clitic:doubling,mk:pron:core
                им|pron|тие|to them (dat. clitic!)|case=dat,per=3,num=pl|mk:clitic:doubling,mk:pron:core
                сѐ|pron|сѐ|everything / all||mk:pron:core
                што|pron|што|what / that / which||mk:pron:core
                кој|pron|кој|who / which||mk:pron:core
                која|pron|кој|which / who (f.)|gen=f|mk:pron:core
                кое|pron|кој|which (n.)|gen=n|mk:pron:core
                кои|pron|кој|which / who (pl.)|num=pl|mk:pron:core
                никој|pron|никој|nobody|polarity=neg|mk:neg:core
                никого|pron|никој|nobody (acc.)|case=acc,polarity=neg|mk:neg:core
                ништо|pron|ништо|nothing|polarity=neg|mk:neg:core
                никакво|det|никаков|no / none at all (n.)|gen=n,polarity=neg|mk:neg:core
                едно|num|еден|one / a (n.)|gen=n|mk:pos:noun
                два|num|два|two (m.)|gen=m|mk:pos:noun
                две|num|два|two (f./n.)||mk:pos:noun
                на|prep|на|of / to / on / at|role=poss/dat/loc|mk:prep:na
                во|prep|во|in / into (Macedonian!)||mk:prep:core
                со|prep|со|with (Macedonian!)||mk:prep:core
                од|prep|од|from / of / than||mk:prep:core
                до|prep|до|to / until / next to||mk:prep:core
                за|prep|за|for / about||mk:prep:core
                без|prep|без|without||mk:prep:core
                кај|prep|кај|at (someone’s) / near||mk:prep:core
                по|prep|по|along / by / after||mk:prep:core
                под|prep|под|under||mk:prep:core
                над|prep|над|above||mk:prep:core
                пред|prep|пред|before / in front of||mk:prep:core
                зад|prep|зад|behind||mk:prep:core
                меѓу|prep|меѓу|between / among||mk:prep:core
                низ|prep|низ|through||mk:prep:core
                кон|prep|кон|toward||mk:prep:core
                околу|prep|околу|around / about||mk:prep:core
                и|conj|и|and||mk:conj:core
                но|conj|но|but||mk:conj:core
                а|conj|а|and / whereas||mk:conj:core
                ама|conj|ама|but (colloq.)||mk:conj:core
                или|conj|или|or||mk:conj:core
                дека|conj_sub|дека|that (factual, MK!)||mk:conj:core
                затоа|adv|затоа|therefore (затоа што)||mk:conj:core
                кога|conj_sub|кога|when||mk:conj:core
                ако|conj_sub|ако|if||mk:conj:core
                додека|conj_sub|додека|while / until||mk:conj:core
                како|adv|како|how / as||mk:pos:adv
                каде|adv|каде|where||mk:pos:adv
                зошто|adv|зошто|why||mk:pos:adv
                тука|adv|тука|here||mk:pos:adv
                таму|adv|таму|there||mk:pos:adv
                дома|adv|дома|at home||mk:pos:adv
                сега|adv|сега|now||mk:pos:adv
                денес|adv|денес|today||mk:pos:adv
                утре|adv|утре|tomorrow||mk:pos:adv
                вчера|adv|вчера|yesterday||mk:pos:adv
                веќе|adv|веќе|already||mk:pos:adv
                уште|adv|уште|still / more||mk:pos:adv
                само|adv|само|only / just||mk:pos:adv
                многу|adv|многу|very / much / many||mk:pos:adv
                малку|adv|малку|a little||mk:pos:adv
                добро|adv|добро|well / okay / good||mk:pos:adv
                брзо|adv|брзо|quickly||mk:pos:adv
                навреме|adv|навреме|on time||mk:pos:adv
                надвор|adv|надвор|outside||mk:pos:adv
                здраво|intj|здраво|hi / hello!||mk:pos:adv
                фала|intj|фала|thanks! (colloq.)||mk:pos:adv
                супер|adv|супер|super / awesome!||mk:pos:adv
                ајде|intj|ајде|come on! / let’s go!||mk:pos:adv
                чао|intj|чао|bye!||mk:pos:adv
                баш|adv|баш|really / totally!||mk:pos:adv
                важи|intj|важи|deal! / okay!||mk:pos:adv
                молам|verb|моли|please / I ask (1sg)|tense=pres,per=1,num=sg|mk:tense:PRS
                благодарам|verb|благодари|thank you (1sg)|tense=pres,per=1,num=sg|mk:tense:PRS
                задоцнам|verb|задоцни|be late (1sg pfv.)|tense=pres,per=1,num=sg,asp=pfv|mk:asp:PFV,mk:tense:PRS
                """
            )
            .associate { p ->
                p[0] to
                    MkClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = if (p[5].isEmpty()) emptyList() else p[5].split(','),
                    )
            }

    fun foldMk(s: String): String =
        buildString(s.length) {
                for (c in s) {
                    if (c == '\u0301' || c == '\u0300') continue
                    append(
                        when (c) {
                            'Ѝ',
                            'ѝ' -> 'и'
                            'Ѐ',
                            'ѐ',
                            'È',
                            'è' -> 'е'
                            else -> c
                        }
                    )
                }
            }
            .lowercase(Locale.ROOT)
            .trim()

    fun romanizeMk(s: String): String =
        buildString(s.length + 4) {
            for (c in s) {
                if (c == '\u0301' || c == '\u0300') continue
                val normC =
                    when (c) {
                        'è' -> 'ѐ'
                        'È' -> 'Ѐ'
                        else -> c
                    }
                val mapped = MK_LAT[normC.lowercase(Locale.ROOT)]
                if (mapped != null) append(mapped) else append(normC)
            }
        }

    fun detectMkDeixisSuffix(norm: String): MkDeixisMatch? {
        for (rule in MK_DEF_SUFFIXES) {
            if (norm.endsWith(rule.suffix) && norm.length > rule.suffix.length + 1) {
                return MkDeixisMatch(rule.deixis, rule.kindLabel, rule.cardId)
            }
        }
        return null
    }

    fun humanMkFeats(feats: String, aspect: String = ""): MkFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        when {
            "PROX" in parts -> {
                f["def"] = "def_proximal"
                cards += "mk:def:proximal"
            }
            "DIST" in parts || "REMT" in parts -> {
                f["def"] = "def_distal"
                cards += "mk:def:distal"
            }
            "DEF" in parts -> {
                f["def"] = "def_neutral"
                cards += "mk:def:neutral"
            }
            "INDF" in parts -> f["def"] = "indef"
        }
        if ("VOC" in parts) {
            f["case"] = "voc"
            cards += "mk:case:VOC"
        }
        applyVerbFeats(parts, aspect, f, cards)
        applyAgrFeats(parts, f)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val verbTag =
            f["tense"].orEmpty().ifEmpty { f["mood"].orEmpty().ifEmpty { f["form"].orEmpty() } }
        val lbl =
            listOf(
                    f["def"].orEmpty().removePrefix("def_"),
                    f["case"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                    verbTag,
                    f["asp"].orEmpty(),
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return MkFeatResult(f, cards, lbl)
    }

    private fun applyVerbFeats(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "mk:mood:IMP"
        }
        applyTenseOrParticiple(parts, f, cards)
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            cards += "mk:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            cards += "mk:asp:IPFV"
        }
    }

    private fun applyTenseOrParticiple(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        val isPtcp = "V.PTCP" in parts
        when {
            isPtcp &&
                ("PASS" in parts || "NEUT" in parts) &&
                "ACT" !in parts &&
                "L_PTCP" !in parts -> {
                f["form"] = "n_ptcp"
                cards += "mk:tense:IMA_PERF"
            }
            "L_PTCP" in parts || (isPtcp && L_PTCP_FEATS.any { it in parts }) -> {
                f["form"] = "l_ptcp"
                cards += "mk:mood:evidential"
            }
            "AOR" in parts || ("PFV" in parts && "PST" in parts) -> {
                f["tense"] = "aor"
                cards += "mk:tense:AOR"
            }
            "IPFV" in parts && "PST" in parts -> {
                f["tense"] = "impf"
                cards += "mk:tense:IMPF"
            }
            "PST" in parts -> {
                f["tense"] = "aor"
                cards += "mk:tense:AOR"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "mk:tense:PRS"
            }
        }
    }

    private fun applyAgrFeats(parts: Set<String>, f: MutableMap<String, String>) {
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        when {
            "MASC" in parts -> f["gen"] = "m"
            "FEM" in parts -> f["gen"] = "f"
            "NEUT" in parts -> f["gen"] = "n"
        }
    }

    fun detectConstructions(
        tokens: MutableList<UniversalToken>,
        wordIdxs: List<Int>,
        evidentialCard: UniversalCard?,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((k, wi) in wordIdxs.withIndex()) {
            detectArticleAndClitic(tokens, wordIdxs, k, wi, out)
            detectEvidentialAndIma(tokens, wordIdxs, k, wi, evidentialCard, out)
            detectFutureAndDa(tokens, wordIdxs, k, wi, out)
        }
        return out
    }

    private fun detectArticleAndClitic(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val tok = tokens[wi]
        val low = tok.raw.lowercase(Locale.ROOT)
        val norm = foldMk(tok.raw)
        val p = tok.primary ?: return
        val dk = p.features["def"].orEmpty()
        if (dk == "def_neutral" || dk == "def_proximal" || dk == "def_distal") {
            val deix = dk.removePrefix("def_")
            out +=
                ClauseBracket(
                    type = "postposed_article_${deix}_mk",
                    shortLabel = "$deix def.",
                    label = "${DEIX_LABELS[deix].orEmpty()}: ${tok.raw}",
                    surface = tok.raw,
                    explanation =
                        "Macedonian 3-way deictic postposed definite article ($deix) attached onto “${p.lemma}”!",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if ((low in MK_ALL_OBJ_CLITICS || norm in CLITIC_NORM_SET) && p.pos == "pron") {
            detectCliticDoubling(tokens, wordIdxs, k, wi, low, out)
        }
    }

    private fun detectCliticDoubling(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        low: String,
        out: MutableList<ClauseBracket>,
    ) {
        if (k + 1 >= wordIdxs.size) return
        val tok = tokens[wi]
        val wj = wordIdxs[k + 1]
        val lj = tokens[wj].raw.lowercase(Locale.ROOT)
        if (low in MK_SHORT_DAT_CLITICS && lj in MK_SHORT_ACC_CLITICS) {
            val endI = if (k + 2 < wordIdxs.size) wordIdxs[k + 2] else wj
            val surf = "${tok.raw} ${tokens[wj].raw} ${tokens[endI].raw}"
            out +=
                ClauseBracket(
                    type = "clitic_doubling_mk",
                    shortLabel = "clitic doubling",
                    label = "Macedonian clitic doubling ($surf)",
                    surface = surf,
                    explanation =
                        "Standard Macedonian obligatorily doubles definite direct & indirect objects with pre-verbal dat + acc clitics!",
                    startIdx = wi,
                    endIdx = endI,
                )
        } else if (tokens[wj].primary?.pos == "verb") {
            val hi = minOf(wordIdxs.size, k + 6)
            for (m in (k + 2) until hi) {
                val wm = wordIdxs[m]
                val pm = tokens[wm].primary
                val isDefObj = pm?.features?.get("def").orEmpty().startsWith("def_")
                if (isDefObj || foldMk(tokens[wm].raw) == "на") {
                    val surf = "${tok.raw} ${tokens[wj].raw} … ${tokens[wm].raw}"
                    out +=
                        ClauseBracket(
                            type = "clitic_doubling_mk",
                            shortLabel = "clitic doubling",
                            label = "Macedonian clitic doubling ($surf)",
                            surface = surf,
                            explanation =
                                "Short clitic “${tok.raw}” obligatorily doubles the definite/indirect object in Macedonian!",
                            startIdx = wi,
                            endIdx = wm,
                        )
                    break
                }
            }
        }
    }

    private fun detectEvidentialAndIma(
        tokens: MutableList<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        evidentialCard: UniversalCard?,
        out: MutableList<ClauseBracket>,
    ) {
        val tok = tokens[wi]
        val norm = foldMk(tok.raw)
        val p = tok.primary
        if (p != null && p.features["form"] == "l_ptcp") {
            val winNorms = HashSet<String>()
            val lo = maxOf(0, k - 3)
            val hi = minOf(wordIdxs.size, k + 3)
            for (m in lo until hi) {
                if (m != k) winNorms += foldMk(tokens[wordIdxs[m]].raw)
            }
            if ("би" !in winNorms && winNorms.none { it in MK_AUX_PRESENT_12 }) {
                val newCards =
                    if (
                        evidentialCard != null && p.cards.none { it.cardId == "mk:mood:evidential" }
                    ) {
                        listOf(evidentialCard) + p.cards
                    } else {
                        p.cards
                    }
                val newFeats = LinkedHashMap(p.features)
                newFeats["mood"] = "evidential"
                tokens[wi] = tok.copy(primary = p.copy(cards = newCards, features = newFeats))
                out +=
                    ClauseBracket(
                        type = "renarrated_evidential_mk",
                        shortLabel = "evidential",
                        label = "Renarrated / evidential mood (${tok.raw})",
                        surface = tok.raw,
                        explanation =
                            "Active -л participle “${tok.raw}” drops 3rd-person е/се to mark unwitnessed / renarrated past (“apparently / they say…”)!",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
        }
        if (norm in MK_IMA_FORMS && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val p2 = tokens[wj].primary
            val nxtNorm = foldMk(tokens[wj].raw)
            if (
                p2?.features?.get("form") == "n_ptcp" ||
                    nxtNorm.endsWith("но") ||
                    nxtNorm.endsWith("то")
            ) {
                val pair = "${tok.raw} ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "ima_perfect_mk",
                        shortLabel = "има-perfect",
                        label = "Macedonian има-perfect ($pair)",
                        surface = pair,
                        explanation =
                            "Macedonian experiential perfect: има + invariant neuter -но/-то participle!",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
    }

    private fun detectFutureAndDa(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val tok = tokens[wi]
        val norm = foldMk(tok.raw)
        if (
            norm == "нема" && k + 1 < wordIdxs.size && foldMk(tokens[wordIdxs[k + 1]].raw) == "да"
        ) {
            val endI = if (k + 2 < wordIdxs.size) wordIdxs[k + 2] else wordIdxs[k + 1]
            val endRaw = tokens[endI].raw
            out +=
                ClauseBracket(
                    type = "neg_future_nema_da_mk",
                    shortLabel = "нема да",
                    label = "Negated future (нема да $endRaw)",
                    surface = "${tok.raw} да $endRaw",
                    explanation =
                        "Macedonian negates future ќе with invariant нема да + present verb.",
                    startIdx = wi,
                    endIdx = endI,
                )
        } else if (norm == "ќе" && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val pair = "${tok.raw} ${tokens[wj].raw}"
            out +=
                ClauseBracket(
                    type = "future_ke_mk",
                    shortLabel = "ќе future",
                    label = "Macedonian future (ќе ${tokens[wj].raw})",
                    surface = pair,
                    explanation = "Invariant future particle ќе + present verb.",
                    startIdx = wi,
                    endIdx = wj,
                )
        } else if (
            norm in MK_DA_TRIGGERS &&
                norm != "нема" &&
                norm != "ќе" &&
                k + 2 < wordIdxs.size &&
                foldMk(tokens[wordIdxs[k + 1]].raw) == "да"
        ) {
            val wk = wordIdxs[k + 2]
            val span = "${tok.raw} да ${tokens[wk].raw}"
            out +=
                ClauseBracket(
                    type = "da_subjunctive_mk",
                    shortLabel = "да-clause",
                    label = "Macedonian да-subjunctive ($span)",
                    surface = span,
                    explanation =
                        "Macedonian replaces the lost Slavic infinitive with да + conjugated finite verb.",
                    startIdx = wi,
                    endIdx = wk,
                )
        }
    }
}
