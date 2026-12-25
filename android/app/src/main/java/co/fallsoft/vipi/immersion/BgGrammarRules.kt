package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class BgClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class BgDefSuffixRule(
    val suffix: String,
    val kindLabel: String,
    val cardId: String,
    val stemAdds: List<String>,
)

internal data class BgFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

/**
 * Static Bulgarian (`bg`) postposed definite article rules, romanizer, evidential/renarrated mood,
 * `да`-clauses, clitic doubling, construction detectors, and UniMorph feature decoders.
 */
internal object BgGrammarRules {
    val TOKEN_RE_BG =
        Regex(
            """[А-Яа-яЍѝ\u0301\u0300]++(?:-[А-Яа-яЍѝ\u0301\u0300]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[А-Яа-яЍѝ]""")

    private val BG_LAT: Map<String, String> =
        mapOf(
            "а" to "a",
            "б" to "b",
            "в" to "v",
            "г" to "g",
            "д" to "d",
            "е" to "e",
            "ж" to "zh",
            "з" to "z",
            "и" to "i",
            "ѝ" to "i",
            "й" to "y",
            "к" to "k",
            "л" to "l",
            "м" to "m",
            "н" to "n",
            "о" to "o",
            "п" to "p",
            "р" to "r",
            "с" to "s",
            "т" to "t",
            "у" to "u",
            "ф" to "f",
            "х" to "h",
            "ц" to "ts",
            "ч" to "ch",
            "ш" to "sh",
            "щ" to "sht",
            "ъ" to "a",
            "ь" to "y",
            "ю" to "yu",
            "я" to "ya",
        )

    val BG_FULL_OBJ_PRONS: Set<String> =
        setOf("мене", "мен", "тебе", "теб", "него", "нея", "нас", "вас", "тях")
    val BG_SHORT_ACC_CLITICS: Set<String> = setOf("ме", "те", "го", "я", "ни", "ви", "ги")
    val BG_SHORT_DAT_CLITICS: Set<String> = setOf("ми", "ти", "му", "ѝ", "и", "ни", "ви", "им")
    val BG_ALL_OBJ_CLITICS: Set<String> = BG_SHORT_ACC_CLITICS + BG_SHORT_DAT_CLITICS
    val BG_AUX_PRESENT_ALL: Set<String> = setOf("съм", "си", "е", "сме", "сте", "са")
    val BG_DUBITATIVE_BIL: Set<String> = setOf("бил", "била", "било", "били")
    val BG_COND_AUX: Set<String> = setOf("бих", "би", "бихме", "бихте", "биха")
    val BG_DA_TRIGGERS: Set<String> =
        setOf(
            "искам",
            "искаш",
            "иска",
            "искаме",
            "искате",
            "искат",
            "мога",
            "можеш",
            "може",
            "можем",
            "можете",
            "могат",
            "трябва",
            "обичам",
            "обичаш",
            "обича",
            "желая",
            "започвам",
            "отивам",
            "няма",
            "исках",
            "можех",
            "трябваше",
            "ще",
        )

    private val FULL_DEF_ENDINGS = listOf("ът", "ят", "ият")
    private val NA_OBJ_POS = setOf("noun", "pron", "propn", "adj")

    val BG_DEF_SUFFIXES: List<BgDefSuffixRule> =
        listOf(
            BgDefSuffixRule(
                "ият",
                "m.sg def. full (subj.)",
                "bg:def:full_vs_short",
                listOf("", "и", "ий"),
            ),
            BgDefSuffixRule(
                "ия",
                "m.sg def. short (obj.)",
                "bg:def:full_vs_short",
                listOf("", "и", "ий"),
            ),
            BgDefSuffixRule("ът", "m.sg def. full (subj.)", "bg:def:full_vs_short", listOf("")),
            BgDefSuffixRule(
                "ят",
                "m.sg def. full (subj.)",
                "bg:def:full_vs_short",
                listOf("", "й", "тел"),
            ),
            BgDefSuffixRule("та", "f.sg / pl def.", "bg:def:article", listOf("")),
            BgDefSuffixRule("то", "n.sg def.", "bg:def:article", listOf("")),
            BgDefSuffixRule("те", "pl def.", "bg:def:article", listOf("")),
            BgDefSuffixRule("а", "m.sg def. short (obj.)", "bg:def:full_vs_short", listOf("")),
            BgDefSuffixRule("я", "m.sg def. short (obj.)", "bg:def:full_vs_short", listOf("", "й")),
        )

    val CLOSED_EXACT_BG: Map<String, BgClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                съм|aux|съм|am / perf. aux|tense=pres,per=1,num=sg|bg:tense:PRS,bg:tense:PERF
                си|aux|съм|are / refl.dat|tense=pres,per=2,num=sg|bg:tense:PRS,bg:pron:core
                е|aux|съм|is / aux 3sg|tense=pres,per=3,num=sg|bg:tense:PRS
                сме|aux|съм|are (1pl)|tense=pres,per=1,num=pl|bg:tense:PRS
                сте|aux|съм|are (2pl/Вие)|tense=pres,per=2,num=pl|bg:tense:PRS
                са|aux|съм|are (3pl)|tense=pres,per=3,num=pl|bg:tense:PRS
                бях|aux|съм|was (1sg)|tense=past,per=1,num=sg|bg:tense:AOR
                беше|aux|съм|was (2/3sg)|tense=past,per=3,num=sg|bg:tense:IMPF
                бяхме|aux|съм|were (1pl)|tense=past,per=1,num=pl|bg:tense:AOR
                бяхте|aux|съм|were (2pl)|tense=past,per=2,num=pl|bg:tense:AOR
                бяха|aux|съм|were (3pl)|tense=past,per=3,num=pl|bg:tense:AOR
                бил|aux|съм|been / evidential (m.)|form=l_ptcp,gen=m,num=sg|bg:mood:evidential,bg:tense:PERF
                била|aux|съм|been / evidential (f.)|form=l_ptcp,gen=f,num=sg|bg:mood:evidential,bg:tense:PERF
                било|aux|съм|been / evidential (n.)|form=l_ptcp,gen=n,num=sg|bg:mood:evidential,bg:tense:PERF
                били|aux|съм|been / evidential (pl.)|form=l_ptcp,num=pl|bg:mood:evidential,bg:tense:PERF
                бъда|aux|съм|be (da-clause 1sg)|tense=pres,per=1,num=sg|bg:syntax:da
                бъде|aux|съм|be (3sg fut/da)|tense=pres,per=3,num=sg|bg:syntax:da
                бъдат|aux|съм|be (3pl fut/da)|tense=pres,per=3,num=pl|bg:syntax:da
                бих|aux|бих|would (1sg)|mood=cond,per=1,num=sg|bg:mood:COND
                би|aux|бих|would (2/3sg)|mood=cond|bg:mood:COND
                бихме|aux|бих|would (1pl)|mood=cond,per=1,num=pl|bg:mood:COND
                бихте|aux|бих|would (2pl/Вие)|mood=cond,per=2,num=pl|bg:mood:COND
                биха|aux|бих|would (3pl)|mood=cond,per=3,num=pl|bg:mood:COND
                ще|aux|ще|will (future)|tense=fut|bg:tense:FUT
                да|aux|да|to (subjunctive) / yes|mood=subj|bg:syntax:da
                ли|part|ли|question particle|mood=int|bg:part:li
                не|part|не|not / no|polarity=neg|bg:neg:core
                няма|verb|нямам|there isn’t / won’t|tense=pres,per=3,num=sg,polarity=neg|bg:neg:core,bg:tense:FUT
                нямам|verb|нямам|I don’t have|tense=pres,per=1,num=sg,polarity=neg|bg:neg:core
                има|verb|имам|has / there is|tense=pres,per=3,num=sg|bg:tense:PRS
                имам|verb|имам|I have|tense=pres,per=1,num=sg|bg:tense:PRS
                трябва|verb|трябва|must / need to|tense=pres,per=3,num=sg|bg:syntax:da
                се|pron|се|self / each other|case=acc,refl=yes|bg:pron:core
                аз|pron|аз|I|case=nom,per=1,num=sg|bg:pron:core
                ти|pron|ти|you (sg.) / to you|per=2,num=sg|bg:pron:core
                той|pron|той|he|case=nom,per=3,num=sg,gen=m|bg:pron:core
                тя|pron|тя|she|case=nom,per=3,num=sg,gen=f|bg:pron:core
                то|pron|то|it|case=nom,per=3,num=sg,gen=n|bg:pron:core
                ние|pron|ние|we|case=nom,per=1,num=pl|bg:pron:core
                вие|pron|вие|you (pl./polite Вие)|case=nom,per=2,num=pl|bg:pron:core
                те|pron|те|they / you (acc.)|per=3,num=pl|bg:pron:core
                мене|pron|аз|me (full obj.)|case=acc,per=1,num=sg|bg:pron:core,bg:clitic:doubling
                мен|pron|аз|me (full obj.)|case=acc,per=1,num=sg|bg:pron:core,bg:clitic:doubling
                ме|pron|аз|me (acc. clitic)|case=acc,per=1,num=sg|bg:clitic:doubling,bg:pron:core
                ми|pron|аз|to me / my (dat. clitic)|case=dat,per=1,num=sg|bg:clitic:doubling,bg:pron:core
                тебе|pron|ти|you (full obj.)|case=acc,per=2,num=sg|bg:pron:core,bg:clitic:doubling
                теб|pron|ти|you (full obj.)|case=acc,per=2,num=sg|bg:pron:core,bg:clitic:doubling
                него|pron|той|him (full obj.)|case=acc,per=3,num=sg,gen=m|bg:pron:core,bg:clitic:doubling
                го|pron|той|him / it (acc. clitic)|case=acc,per=3,num=sg|bg:clitic:doubling,bg:pron:core
                му|pron|той|to him / his (dat. clitic)|case=dat,per=3,num=sg|bg:clitic:doubling,bg:pron:core
                нея|pron|тя|her (full obj.)|case=acc,per=3,num=sg,gen=f|bg:pron:core,bg:clitic:doubling
                я|pron|тя|her (acc. clitic)|case=acc,per=3,num=sg,gen=f|bg:clitic:doubling,bg:pron:core
                ѝ|pron|тя|to her / her (dat. clitic)|case=dat,per=3,num=sg,gen=f|bg:clitic:doubling,bg:pron:core
                нас|pron|ние|us (full obj.)|case=acc,per=1,num=pl|bg:pron:core
                ни|pron|ние|us / to us / our (clitic)|per=1,num=pl|bg:clitic:doubling,bg:pron:core
                вас|pron|вие|you (pl. full obj.)|case=acc,per=2,num=pl|bg:pron:core
                ви|pron|вие|you / your (pl. clitic)|per=2,num=pl|bg:clitic:doubling,bg:pron:core
                тях|pron|те|them (full obj.)|case=acc,per=3,num=pl|bg:pron:core,bg:clitic:doubling
                ги|pron|те|them (acc. clitic)|case=acc,per=3,num=pl|bg:clitic:doubling,bg:pron:core
                им|pron|те|to them / their (dat. clitic)|case=dat,per=3,num=pl|bg:clitic:doubling,bg:pron:core
                това|pron|този|this / that (n.)|gen=n,num=sg|bg:pron:core
                този|det|този|this (m.)|gen=m,num=sg|bg:pron:core
                тази|det|този|this (f.)|gen=f,num=sg|bg:pron:core
                тези|det|този|these (pl.)|num=pl|bg:pron:core
                какво|pron|какво|what||bg:pron:core
                кой|pron|кой|who / which||bg:pron:core
                който|pron|който|who / which (rel.)||bg:pron:core
                която|pron|който|which / who (f.)|gen=f|bg:pron:core
                което|pron|който|which (n.)|gen=n|bg:pron:core
                които|pron|който|which / who (pl.)|num=pl|bg:pron:core
                всичко|pron|всичко|everything||bg:pron:core
                всички|det|всички|everyone / all|num=pl|bg:pron:core
                никой|pron|никой|nobody|polarity=neg|bg:neg:core
                никого|pron|никой|nobody (acc.)|case=acc,polarity=neg|bg:neg:core
                нищо|pron|нищо|nothing|polarity=neg|bg:neg:core
                на|prep|на|of / to / on / at|role=poss/dat/loc|bg:prep:na
                в|prep|в|in / into||bg:prep:core
                във|prep|в|in / into||bg:prep:core
                с|prep|с|with||bg:prep:core
                със|prep|с|with||bg:prep:core
                от|prep|от|from / than||bg:prep:core
                до|prep|до|to / until / next to||bg:prep:core
                за|prep|за|for / about||bg:prep:core
                без|prep|без|without||bg:prep:core
                при|prep|при|at / near / with||bg:prep:core
                по|prep|по|along / by / on||bg:prep:core
                под|prep|под|under||bg:prep:core
                над|prep|над|above||bg:prep:core
                пред|prep|пред|in front of / before||bg:prep:core
                зад|prep|зад|behind||bg:prep:core
                между|prep|между|between||bg:prep:core
                след|prep|след|after||bg:prep:core
                преди|prep|преди|before / ago||bg:prep:core
                през|prep|през|through / during||bg:prep:core
                към|prep|към|toward||bg:prep:core
                около|prep|около|around / about||bg:prep:core
                о|prep|о|against / upon||bg:prep:core
                и|conj|и|and||bg:conj:core
                но|conj|но|but||bg:conj:core
                а|conj|а|and / whereas||bg:conj:core
                ама|conj|ама|but (colloq.)||bg:conj:core
                или|conj|или|or||bg:conj:core
                че|conj_sub|че|that (factual)||bg:conj:core
                защото|conj_sub|защото|because||bg:conj:core
                когато|conj_sub|когато|when||bg:conj:core
                ако|conj_sub|ако|if||bg:conj:core
                докато|conj_sub|докато|while / until||bg:conj:core
                макар|conj_sub|макар|although||bg:conj:core
                как|adv|как|how||bg:pos:adv
                къде|adv|къде|where||bg:pos:adv
                кога|adv|кога|when?||bg:pos:adv
                защо|adv|защо|why||bg:pos:adv
                тук|adv|тук|here||bg:pos:adv
                там|adv|там|there||bg:pos:adv
                сега|adv|сега|now||bg:pos:adv
                днес|adv|днес|today||bg:pos:adv
                утре|adv|утре|tomorrow||bg:pos:adv
                вчера|adv|вчера|yesterday||bg:pos:adv
                вече|adv|вече|already||bg:pos:adv
                още|adv|още|still / more||bg:pos:adv
                само|adv|само|only / just||bg:pos:adv
                много|adv|много|very / much||bg:pos:adv
                добре|adv|добре|well / okay||bg:pos:adv
                бързо|adv|бързо|quickly||bg:pos:adv
                наред|adv|наред|in order / fine||bg:pos:adv
                навреме|adv|навреме|on time||bg:pos:adv
                никакъв|det|никакъв|no / none at all (m.)|polarity=neg|bg:neg:core
                никаква|det|никакъв|no / none at all (f.)|gen=f,polarity=neg|bg:neg:core
                никакво|det|никакъв|no / none at all (n.)|gen=n,polarity=neg|bg:neg:core
                никакви|det|никакъв|no / none at all (pl.)|num=pl,polarity=neg|bg:neg:core
                моля|verb|моля|please / you’re welcome|tense=pres,per=1,num=sg|bg:tense:PRS
                благодаря|verb|благодаря|thank you|tense=pres,per=1,num=sg|bg:tense:PRS
                закъснея|verb|закъснея|be late (pfv. 1sg)|tense=pres,per=1,num=sg,asp=pfv|bg:asp:PFV,bg:tense:PRS
                закъснееш|verb|закъснея|be late (pfv. 2sg)|tense=pres,per=2,num=sg,asp=pfv|bg:asp:PFV,bg:tense:PRS
                закъснее|verb|закъснея|be late (pfv. 3sg)|tense=pres,per=3,num=sg,asp=pfv|bg:asp:PFV,bg:tense:PRS
                закъснявам|verb|закъснявам|be late (impf. 1sg)|tense=pres,per=1,num=sg,asp=impf|bg:asp:IPFV,bg:tense:PRS
                здрасти|intj|здрасти|hi / hey!||bg:pos:adv
                мерси|intj|мерси|thanks!||bg:pos:adv
                """
            )
            .associate { p ->
                p[0] to
                    BgClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = if (p[5].isEmpty()) emptyList() else p[5].split(','),
                    )
            }

    fun foldBg(s: String): String =
        buildString(s.length) {
                for (c in s) {
                    if (c == '\u0301' || c == '\u0300') continue
                    append(if (c == 'Ѝ' || c == 'ѝ') 'и' else c)
                }
            }
            .lowercase(Locale.ROOT)
            .trim()

    fun romanizeBg(s: String): String =
        buildString(s.length + 4) {
            for (c in s) {
                if (c == '\u0301' || c == '\u0300') continue
                val mapped = BG_LAT[c.lowercase(Locale.ROOT)]
                if (mapped != null) append(mapped) else append(c)
            }
        }

    fun humanBgFeats(feats: String, aspect: String = ""): BgFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("DEF" in parts) {
            f["def"] = "def"
            if ("NOM" in parts || "SUBJ" in parts || "OBJ" in parts) {
                cards += "bg:def:full_vs_short"
            }
            cards += "bg:def:article"
        } else if ("INDF" in parts) {
            f["def"] = "indef"
        }
        if ("VOC" in parts) {
            f["case"] = "voc"
            cards += "bg:case:VOC"
        }
        if ("COUNT" in parts) {
            f["num"] = "count"
            cards += "bg:count:form"
        }
        applyVerbFeats(parts, aspect, f, cards)
        applyAgrFeats(parts, f)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val verbTag =
            f["tense"].orEmpty().ifEmpty { f["mood"].orEmpty().ifEmpty { f["form"].orEmpty() } }
        val lbl =
            listOf(
                    f["def"].orEmpty(),
                    f["case"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                    verbTag,
                    f["asp"].orEmpty(),
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return BgFeatResult(f, cards, lbl)
    }

    private fun applyVerbFeats(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "bg:mood:IMP"
        }
        when {
            "V.PTCP" in parts &&
                ("PST" in parts || "AOR" in parts || "IPFV" in parts || "ACT" in parts) -> {
                f["form"] = "l_ptcp"
                cards += "bg:tense:PERF"
            }
            "PFV" in parts && "PST" in parts -> {
                f["tense"] = "aor"
                cards += "bg:tense:AOR"
            }
            "IPFV" in parts && "PST" in parts -> {
                f["tense"] = "impf"
                cards += "bg:tense:IMPF"
            }
            "PST" in parts -> {
                f["tense"] = "aor"
                cards += "bg:tense:AOR"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "bg:tense:PRS"
            }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            cards += "bg:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            cards += "bg:asp:IPFV"
        }
    }

    private fun applyAgrFeats(parts: Set<String>, f: MutableMap<String, String>) {
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts && "num" !in f) f["num"] = "sg"
        else if ("PL" in parts && "num" !in f) f["num"] = "pl"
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
            detectDefAndEvidential(tokens, wordIdxs, k, wi, evidentialCard, out)
            detectNaCliticAndClause(tokens, wordIdxs, k, wi, out)
        }
        return out
    }

    private fun detectDefAndEvidential(
        tokens: MutableList<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        evidentialCard: UniversalCard?,
        out: MutableList<ClauseBracket>,
    ) {
        val tok = tokens[wi]
        val norm = foldBg(tok.raw)
        val p = tok.primary ?: return
        val feats = p.features
        if (feats["def"] == "def") {
            val isFull = FULL_DEF_ENDINGS.any { norm.endsWith(it) }
            val lbl =
                if (isFull) "Full definite article (${tok.raw})"
                else "Postposed definite article (${tok.raw})"
            val extra = if (isFull) " Full -ът/-ят marks grammatical subject." else ""
            out +=
                ClauseBracket(
                    type = "postposed_definite_bg",
                    shortLabel = "def. article",
                    label = lbl,
                    surface = tok.raw,
                    explanation =
                        "Bulgarian glues the definite article onto the end of the first word of a noun phrase.$extra",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (feats["form"] == "l_ptcp" && norm !in BG_DUBITATIVE_BIL) {
            val winNorms = HashSet<String>()
            val lo = maxOf(0, k - 3)
            val hi = minOf(wordIdxs.size, k + 3)
            for (m in lo until hi) {
                if (m != k) winNorms += foldBg(tokens[wordIdxs[m]].raw)
            }
            val hasCond = winNorms.any { it in BG_COND_AUX }
            val hasPresAux = winNorms.any { it in BG_AUX_PRESENT_ALL }
            val hasDub = winNorms.any { it in BG_DUBITATIVE_BIL }
            if ((!hasPresAux && !hasCond) || hasDub) {
                val newCards =
                    if (
                        evidentialCard != null && p.cards.none { it.cardId == "bg:mood:evidential" }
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
                        type = "renarrated_evidential_bg",
                        shortLabel = "evidential",
                        label = "Renarrated / evidential mood (${tok.raw})",
                        surface = tok.raw,
                        explanation =
                            "Active -л participle “${tok.raw}” drops 3rd-person auxiliary е/са to signal second-hand / unwitnessed information (“apparently / they say…”)!",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
        }
    }

    private fun detectNaCliticAndClause(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val tok = tokens[wi]
        val norm = foldBg(tok.raw)
        val p = tok.primary
        val feats = p?.features.orEmpty()
        if (norm == "на" && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            if (tokens[wj].primary?.pos in NA_OBJ_POS) {
                val pair = "${tok.raw} ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "analytic_na_bg",
                        shortLabel = "на (of/to/on)",
                        label = "Analytic preposition на ($pair)",
                        surface = pair,
                        explanation =
                            "Bulgarian replaced nominal genitive/dative cases with analytic preposition на (“of / to / on”).",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
        if (norm in BG_FULL_OBJ_PRONS && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val nxtRaw = tokens[wj].raw
            if (foldBg(nxtRaw) in BG_ALL_OBJ_CLITICS || nxtRaw.lowercase(Locale.ROOT) == "ѝ") {
                val pair = "${tok.raw} $nxtRaw"
                out +=
                    ClauseBracket(
                        type = "clitic_doubling_bg",
                        shortLabel = "clitic doubling",
                        label = "Clitic doubling ($pair)",
                        surface = pair,
                        explanation =
                            "Bulgarian doubles full object pronoun “${tok.raw}” with matching short clitic “$nxtRaw” before the verb!",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        } else if (feats["def"] == "def" && p?.pos == "noun" && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            if (foldBg(tokens[wj].raw) in BG_SHORT_ACC_CLITICS) {
                val pair = "${tok.raw} ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "clitic_doubling_bg",
                        shortLabel = "clitic doubling",
                        label = "Topic clitic doubling ($pair)",
                        surface = pair,
                        explanation =
                            "Fronted definite topic “${tok.raw}” is resumed by short object clitic “${tokens[wj].raw}”!",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
        detectFutureAndDa(tokens, wordIdxs, k, wi, norm, out)
    }

    private fun detectFutureAndDa(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        norm: String,
        out: MutableList<ClauseBracket>,
    ) {
        val tok = tokens[wi]
        if (
            norm == "няма" && k + 1 < wordIdxs.size && foldBg(tokens[wordIdxs[k + 1]].raw) == "да"
        ) {
            val endI = if (k + 2 < wordIdxs.size) wordIdxs[k + 2] else wordIdxs[k + 1]
            val endRaw = tokens[endI].raw
            out +=
                ClauseBracket(
                    type = "neg_future_nyama_da",
                    shortLabel = "няма да (won’t)",
                    label = "Negated future (няма да $endRaw)",
                    surface = "${tok.raw} да $endRaw",
                    explanation =
                        "Bulgarian negates future ще using invariant няма да + present verb.",
                    startIdx = wi,
                    endIdx = endI,
                )
        } else if (norm == "ще" && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val pair = "${tok.raw} ${tokens[wj].raw}"
            out +=
                ClauseBracket(
                    type = "future_shte_bg",
                    shortLabel = "ще (future)",
                    label = "Bulgarian future (ще ${tokens[wj].raw})",
                    surface = pair,
                    explanation = "Invariant future particle ще + conjugated present verb.",
                    startIdx = wi,
                    endIdx = wj,
                )
        } else if (
            norm in BG_DA_TRIGGERS &&
                norm != "няма" &&
                norm != "ще" &&
                k + 2 < wordIdxs.size &&
                foldBg(tokens[wordIdxs[k + 1]].raw) == "да"
        ) {
            val wk = wordIdxs[k + 2]
            val span = "${tok.raw} да ${tokens[wk].raw}"
            out +=
                ClauseBracket(
                    type = "da_construction_bg",
                    shortLabel = "да-clause",
                    label = "Bulgarian да-construction ($span)",
                    surface = span,
                    explanation =
                        "Bulgarian has no infinitive — modal verbs pair with да + conjugated finite verb.",
                    startIdx = wi,
                    endIdx = wk,
                )
        }
    }
}
