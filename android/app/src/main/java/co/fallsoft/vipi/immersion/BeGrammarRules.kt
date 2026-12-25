package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class BeClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class BeFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal data class BeCaseFallbackRule(
    val suffix: String,
    val features: Map<String, String>,
    val label: String,
)

internal data class BeVerbFallbackRule(val suffix: String, val features: Map<String, String>)

/**
 * Static Belarusian (`be`) short-u (`ў`), akanne/yakanne vowel alternations, 6 cases + vocative,
 * `ці` question particle, romanizer, construction detectors, and UniMorph feature decoders.
 */
internal object BeGrammarRules {
    val TOKEN_RE_BE =
        Regex(
            """[А-Яа-яЁёІіЎў\u0301]++(?:['’ʼ\-][А-Яа-яЁёІіЎў\u0301]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[А-Яа-яЁёІіЎў]""")

    private val BE_LAT: Map<String, String> =
        mapOf(
            "а" to "a",
            "б" to "b",
            "в" to "v",
            "г" to "h",
            "ґ" to "g",
            "д" to "d",
            "е" to "ye",
            "ё" to "yo",
            "ж" to "zh",
            "з" to "z",
            "і" to "i",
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
            "ў" to "w",
            "ф" to "f",
            "х" to "kh",
            "ц" to "ts",
            "ч" to "ch",
            "ш" to "sh",
            "ы" to "y",
            "ь" to "'",
            "э" to "e",
            "ю" to "yu",
            "я" to "ya",
        )

    private val CASE_CODES = listOf("NOM", "GEN", "DAT", "ACC", "VOC", "INS", "ESS", "LOC")
    private val BE_FUT_AUX = setOf("буду", "будзеш", "будзе", "будзем", "будзеце", "будуць")
    private val PREP_OBJ_POS = setOf("noun", "pron", "adj", "propn")

    val BE_PREP_CASES: Map<String, Pair<String, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                у|loc (place) / acc (motion) / gen (by)|in / at / into
                ў|loc (place) / acc (motion) / gen (by)|in / at (after vowel)
                ва|loc / acc|in / into
                на|loc (place) / acc (motion)|on / to / at
                з|ins (with) / gen (from)|with / from
                са|ins (with) / gen (from)|with / from
                да|gen|to / toward / until
                ад|gen|from
                без|gen|without
                для|gen|for
                каля|gen|near / around
                пасля|gen|after
                пра|acc|about
                аб|loc|about
                пры|loc|at / near / during
                па|loc / dat / acc|along / by / on
                за|acc (for) / ins (behind)|for / behind
                пад|ins / acc|under
                над|ins|above
                перад|ins|before / in front of
                між|ins|between
                паміж|ins|between / among
                праз|acc|through / in [time]
                """
            )
            .associate { p -> p[0] to (p[1] to p[2]) }

    val BE_AKANNE_PAIRS: Map<String, Pair<String, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                гарады|горад|akanne: stressed о in горад → unstressed а in гарады
                гарадоў|горад|akanne: горад → гарадоў
                гарадах|горад|akanne: горад → гарадах
                дамы|дом|akanne: stressed о in дом → unstressed а in дамы
                дамоў|дом|akanne: дом → дамоў
                дамах|дом|akanne: дом → дамах
                вада|вада|akanne: unstressed а in вада ↔ stressed о in воды
                ваду|вада|akanne: вада ↔ воды
                вады|вада|akanne: вада ↔ воды
                воды|вада|akanne: stressed о in воды ↔ unstressed а in вада
                лясы|лес|yakanne: stressed е in лес → pre-tonic я in лясы
                лясоў|лес|yakanne: лес → лясоў
                зямля|зямля|yakanne: pre-tonic я in зямля ↔ stressed е in землі
                землі|зямля|yakanne: зямля ↔ землі
                вясна|вясна|yakanne: pre-tonic я in вясна ↔ stressed ё in вёсны
                вёсны|вясна|yakanne: вясна ↔ вёсны
                азёры|возера|akanne: возера → азёры
                рака|рака|yakanne/akanne: рака ↔ рэкі
                рэкі|рака|akanne: рака ↔ рэкі
                сястра|сястра|yakanne: сястра ↔ сёстры
                сёстры|сястра|yakanne: сястра ↔ сёстры
                вялікі|вялікі|yakanne: pre-tonic я (vs. Russian великий)
                вялікая|вялікі|yakanne: pre-tonic я in вялікая
                вялікія|вялікі|yakanne: pre-tonic я in вялікія
                цяперашні|цяперашні|yakanne + tsekanne: цяперашні
                гаварыць|гаварыць|akanne: unstressed о → а in гаварыць
                размаўляць|размаўляць|akanne + short ў in размаўляць
                """
            )
            .associate { p -> p[0] to (p[1] to p[2]) }

    val BE_VOCATIVE_EXACT: Map<String, Pair<String, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                дружа|друг|friend! (voc.)
                браце|брат|brother! (voc.)
                сынку|сын|son! (voc.)
                спадару|спадар|sir! (voc.)
                сябра|сябар|friend (gen./voc.)
                матуля|матуля|mom! (voc.)
                тату|тата|dad! (voc.)
                божа|бог|God! (voc.)
                """
            )
            .associate { p -> p[0] to (p[1] to p[2]) }

    val CLOSED_EXACT_BE: Map<String, BeClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                быць|aux|быць|to be|form=inf|be:form:NFIN
                ёсць|verb|быць|is / there is / exists|tense=pres|be:tense:PRS
                быў|aux|быць|was (m.)|tense=past,gen=m,num=sg|be:tense:PST,be:phon:short_u
                была|aux|быць|was (f.)|tense=past,gen=f,num=sg|be:tense:PST
                было|aux|быць|was (n.)|tense=past,gen=n,num=sg|be:tense:PST
                былі|aux|быць|were (pl.)|tense=past,num=pl|be:tense:PST
                буду|aux|быць|will be (1sg)|tense=fut,per=1,num=sg|be:tense:FUT
                будзеш|aux|быць|will be (2sg)|tense=fut,per=2,num=sg|be:tense:FUT
                будзе|aux|быць|will be (3sg)|tense=fut,per=3,num=sg|be:tense:FUT
                будзем|aux|быць|will be (1pl)|tense=fut,per=1,num=pl|be:tense:FUT
                будзеце|aux|быць|will be (2pl/Вы)|tense=fut,per=2,num=pl|be:tense:FUT
                будуць|aux|быць|will be (3pl)|tense=fut,per=3,num=pl|be:tense:FUT
                ці|part|ці|question particle / or|mood=int|be:part:ci
                не|part|не|not|polarity=neg|be:neg:core
                нельга|adv|нельга|not allowed / impossible|polarity=neg|be:neg:core
                няма|verb|няма|there is no (+Gen.)|tense=pres,polarity=neg|be:neg:core,be:case:GEN
                ні|part|ні|neither / nor|polarity=neg|be:neg:core
                бы|part|бы|would (cond.)|mood=cond|be:mood:COND
                б|part|бы|would (after vowel)|mood=cond|be:mood:COND
                каб|conj_sub|каб|in order to / that|mood=cond|be:mood:COND,be:conj:core
                трэба|adv|трэба|must / necessary||be:pos:adv
                можна|adv|можна|may / possible||be:pos:adv
                я|pron|я|I|case=nom,per=1,num=sg|be:pron:core,be:case:NOM
                мяне|pron|я|me (gen./acc.)|case=gen,per=1,num=sg|be:pron:core,be:case:GEN
                мне|pron|я|to me (dat./loc.)|case=dat,per=1,num=sg|be:pron:core,be:case:DAT
                мной|pron|я|with me (ins.)|case=ins,per=1,num=sg|be:pron:core,be:case:INS
                мною|pron|я|with me (ins.)|case=ins,per=1,num=sg|be:pron:core,be:case:INS
                ты|pron|ты|you (sg.)|case=nom,per=2,num=sg|be:pron:core,be:case:NOM
                цябе|pron|ты|you (gen./acc.)|case=gen,per=2,num=sg|be:pron:core,be:case:GEN
                табе|pron|ты|to you (dat./loc.)|case=dat,per=2,num=sg|be:pron:core,be:case:DAT
                табой|pron|ты|with you (ins.)|case=ins,per=2,num=sg|be:pron:core,be:case:INS
                ён|pron|ён|he|case=nom,per=3,num=sg,gen=m|be:pron:core,be:case:NOM
                яна|pron|яна|she|case=nom,per=3,num=sg,gen=f|be:pron:core,be:case:NOM
                яно|pron|яно|it|case=nom,per=3,num=sg,gen=n|be:pron:core,be:case:NOM
                яго|pron|ён|him / his|case=gen,per=3,num=sg|be:pron:core,be:case:GEN
                яму|pron|ён|to him|case=dat,per=3,num=sg|be:pron:core,be:case:DAT
                ім|pron|ён|with him / to them|case=ins,per=3|be:pron:core,be:case:INS
                яе|pron|яна|her / hers|case=gen,per=3,num=sg,gen=f|be:pron:core,be:case:GEN
                ёй|pron|яна|to/with her|case=dat,per=3,num=sg,gen=f|be:pron:core,be:case:DAT
                мы|pron|мы|we|case=nom,per=1,num=pl|be:pron:core,be:case:NOM
                нас|pron|мы|us|case=gen,per=1,num=pl|be:pron:core,be:case:GEN
                нам|pron|мы|to us|case=dat,per=1,num=pl|be:pron:core,be:case:DAT
                намі|pron|мы|with us|case=ins,per=1,num=pl|be:pron:core,be:case:INS
                вы|pron|вы|you (pl./polite Вы)|case=nom,per=2,num=pl|be:pron:core,be:case:NOM
                вас|pron|вы|you (obj.)|case=gen,per=2,num=pl|be:pron:core,be:case:GEN
                вам|pron|вы|to you (pl./Вы)|case=dat,per=2,num=pl|be:pron:core,be:case:DAT
                вамі|pron|вы|with you (pl./Вы)|case=ins,per=2,num=pl|be:pron:core,be:case:INS
                яны|pron|яны|they|case=nom,per=3,num=pl|be:pron:core,be:case:NOM
                іх|pron|яны|them / their|case=gen,per=3,num=pl|be:pron:core,be:case:GEN
                імі|pron|яны|with them|case=ins,per=3,num=pl|be:pron:core,be:case:INS
                гэта|pron|гэта|this / it||be:pron:core
                гэты|det|гэты|this (m.)|gen=m|be:pron:core
                гэтая|det|гэты|this (f.)|gen=f|be:pron:core
                гэтую|det|гэты|this (f.acc)|case=acc,gen=f|be:pron:core,be:case:ACC
                гэтыя|det|гэты|these|num=pl|be:pron:core
                мой|det|мой|my (m.)|gen=m|be:pron:core
                мая|det|мой|my (f.)|gen=f|be:pron:core
                маё|det|мой|my (n.)|gen=n|be:pron:core
                мае|det|мой|my (pl.)|num=pl|be:pron:core
                твой|det|твой|your (m.)|gen=m|be:pron:core
                наш|det|наш|our (m.)|gen=m|be:pron:core
                ваш|det|ваш|your (pl./Вы)|gen=m|be:pron:core
                хто|pron|хто|who|case=nom|be:pron:core
                што|pron|што|what / that||be:pron:core
                чаго|pron|што|what (gen.)|case=gen|be:case:GEN,be:pron:core
                які|det|які|which / what||be:pron:core
                якая|det|які|which (f.)|gen=f|be:pron:core
                якія|det|які|which (pl.)|num=pl|be:pron:core
                усё|pron|увесь|everything / all||be:pron:core
                ўсё|pron|увесь|everything (after vowel)||be:pron:core,be:phon:short_u
                усе|pron|увесь|everyone / all|num=pl|be:pron:core
                усяго|pron|увесь|of all / only|case=gen|be:case:GEN,be:pron:core
                ніхто|pron|ніхто|nobody|polarity=neg|be:neg:core,be:pron:core
                нікога|pron|ніхто|nobody (gen./acc.)|case=gen,polarity=neg|be:neg:core,be:case:GEN
                нічога|pron|нішто|nothing (gen.)|case=gen,polarity=neg|be:neg:core,be:case:GEN
                сябе|pron|сябе|oneself|refl=yes|be:pron:core
                у|prep|у|in / at / into|gov_case=loc/acc/gen|be:prep:core
                ў|prep|у|in / at (post-vowel ў!)|gov_case=loc/acc/gen|be:phon:short_u,be:prep:core
                ва|prep|у|in / into|gov_case=loc/acc|be:prep:core
                на|prep|на|on / to / at|gov_case=loc/acc|be:prep:core
                з|prep|з|with / from|gov_case=ins/gen|be:prep:core
                са|prep|з|with / from|gov_case=ins/gen|be:prep:core
                да|prep|да|to / until|gov_case=gen|be:prep:core
                ад|prep|ад|from|gov_case=gen|be:prep:core
                без|prep|без|without|gov_case=gen|be:prep:core
                для|prep|для|for|gov_case=gen|be:prep:core
                каля|prep|каля|near / around|gov_case=gen|be:prep:core
                пасля|prep|пасля|after|gov_case=gen|be:prep:core
                пра|prep|пра|about|gov_case=acc|be:prep:core
                аб|prep|аб|about|gov_case=loc|be:prep:core
                пры|prep|пры|at / near|gov_case=loc|be:prep:core
                па|prep|па|along / by / on|gov_case=loc/dat|be:prep:core
                за|prep|за|for / behind|gov_case=acc/ins|be:prep:core
                пад|prep|пад|under|gov_case=ins/acc|be:prep:core
                над|prep|над|above|gov_case=ins|be:prep:core
                перад|prep|перад|before / in front|gov_case=ins|be:prep:core
                між|prep|між|between|gov_case=ins|be:prep:core
                паміж|prep|паміж|between / among|gov_case=ins|be:prep:core
                праз|prep|праз|through / after|gov_case=acc|be:prep:core
                і|conj|і|and||be:conj:core
                ды|conj|ды|and / but||be:conj:core
                але|conj|але|but||be:conj:core
                а|conj|а|and / whereas||be:conj:core
                або|conj|або|or||be:conj:core
                бо|conj_sub|бо|because||be:conj:core
                калі|conj_sub|калі|when / if||be:conj:core
                таму|adv|таму|therefore / ago||be:pos:adv
                як|adv|як|how / as||be:pos:adv
                дзе|adv|дзе|where||be:pos:adv
                чаму|adv|чаму|why||be:pos:adv
                тут|adv|тут|here||be:pos:adv
                там|adv|там|there||be:pos:adv
                дома|adv|дома|at home||be:pos:adv
                зараз|adv|зараз|now / right now||be:pos:adv
                сёння|adv|сёння|today||be:pos:adv
                заўтра|adv|заўтра|tomorrow||be:phon:short_u,be:pos:adv
                учора|adv|учора|yesterday||be:pos:adv
                ўчора|adv|учора|yesterday (after vowel)||be:phon:short_u,be:pos:adv
                ужо|adv|ужо|already||be:pos:adv
                ўжо|adv|ужо|already (after vowel)||be:phon:short_u,be:pos:adv
                яшчэ|adv|яшчэ|still / yet / more||be:pos:adv
                толькі|adv|толькі|only / just||be:pos:adv
                вельмі|adv|вельмі|very / very much||be:pos:adv
                добра|adv|добра|well / okay / good||be:pos:adv
                выдатна|adv|выдатна|great / awesome||be:pos:adv
                хутка|adv|хутка|quickly / soon||be:pos:adv
                даволі|adv|даволі|quite / rather||be:pos:adv
                абавязкова|adv|абавязкова|definitely / surely||be:pos:adv
                так|adv|так|yes / so||be:pos:adv
                прывітанне|intj|прывітанне|hello / hi!||be:pos:adv
                дзякуй|intj|дзякуй|thank you / thanks!||be:pos:adv
                дабранач|intj|дабранач|good night!||be:pos:adv
                пакуль|adv|пакуль|while / bye!||be:pos:adv
                ну|part|ну|well / come on||be:pos:adv
                дык|part|дык|so / well then||be:pos:adv
                ласка|noun|ласка|kindness / grace|case=nom,gen=f,num=sg|be:pos:noun
                па-беларуску|adv|па-беларуску|in Belarusian||be:pos:adv
                """
            )
            .associate { p ->
                p[0] to
                    BeClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = if (p[5].isEmpty()) emptyList() else p[5].split(','),
                    )
            }

    val PAST_FALLBACK_BE: List<BeVerbFallbackRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ў|tense=past,gen=m,num=sg
                ла|tense=past,gen=f,num=sg
                ло|tense=past,gen=n,num=sg
                лі|tense=past,num=pl
                """
            )
            .map { p -> BeVerbFallbackRule(p[0], V2GrammarPackEngine.parseFeatMap(p[1])) }

    val PRES_FALLBACK_BE: List<BeVerbFallbackRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                уць|per=3,num=pl,tense=pres
                юць|per=3,num=pl,tense=pres
                іць|per=3,num=sg,tense=pres
                ыць|per=3,num=sg,tense=pres
                еце|per=2,num=pl,tense=pres
                іце|per=2,num=pl,tense=pres
                еш|per=2,num=sg,tense=pres
                іш|per=2,num=sg,tense=pres
                ем|per=1,num=pl,tense=pres
                ім|per=1,num=pl,tense=pres
                """
            )
            .map { p -> BeVerbFallbackRule(p[0], V2GrammarPackEngine.parseFeatMap(p[1])) }

    val CASE_FALLBACK_BE: List<BeCaseFallbackRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ымі|case=ins,num=pl|ins.pl
                імі|case=ins,num=pl|ins.pl
                амі|case=ins,num=pl|ins.pl
                ямі|case=ins,num=pl|ins.pl
                ах|case=loc,num=pl|loc.pl
                ях|case=loc,num=pl|loc.pl
                ам|case=ins,num=sg|ins/dat
                ям|case=ins,num=sg|ins/dat
                ым|case=ins,num=sg|ins/dat
                ім|case=ins,num=sg|ins/dat
                ых|case=gen,num=pl|gen/loc.pl
                іх|case=gen,num=pl|gen/loc.pl
                аў|case=gen,num=pl|gen.pl
                оў|case=gen,num=pl|gen.pl
                ай|case=ins,gen=f,num=sg|f.ins/gen
                ой|case=ins,gen=f,num=sg|f.ins/gen
                яй|case=ins,gen=f,num=sg|f.ins/gen
                ага|case=gen,num=sg|gen.sg
                ога|case=gen,num=sg|gen.sg
                яга|case=gen,num=sg|gen.sg
                ыя|case=nom,num=pl|pl
                ія|case=nom,num=pl|pl
                ая|case=nom,gen=f,num=sg|f.nom
                ае|case=nom,gen=n,num=sg|n.nom
                ую|case=acc,gen=f,num=sg|f.acc
                юю|case=acc,gen=f,num=sg|f.acc
                у|case=acc,num=sg|acc/gen/loc
                ю|case=acc,num=sg|acc/dat/loc
                е|case=loc,num=sg|loc/dat
                ы|case=gen,num=sg|gen/pl
                і|case=gen,num=sg|gen/pl
                а|case=gen,num=sg|gen.sg
                """
            )
            .map { p -> BeCaseFallbackRule(p[0], V2GrammarPackEngine.parseFeatMap(p[1]), p[2]) }

    fun foldBe(s: String): String =
        buildString(s.length) {
                for (c in s) {
                    if (c == '\u0301') continue
                    append(if (c == '’' || c == 'ʼ') '\'' else c)
                }
            }
            .lowercase(Locale.ROOT)
            .trim()

    fun romanizeBe(s: String): String =
        buildString(s.length + 4) {
            for (c in s) {
                if (c == '\u0301') continue
                val mapped = BE_LAT[c.lowercase(Locale.ROOT)]
                if (mapped != null) append(mapped) else append(c)
            }
        }

    fun humanBeFeats(feats: String, aspect: String = ""): BeFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("NFIN" in parts) {
            f["form"] = "inf"
            cards += "be:form:NFIN"
        }
        for (c in CASE_CODES) {
            if (c in parts) {
                val cc = if (c == "ESS") "LOC" else c
                f["case"] = cc.lowercase(Locale.ROOT)
                cards += "be:case:$cc"
                break
            }
        }
        applyVerbAndAgrFeats(parts, aspect, f, cards)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val verbTag =
            f["tense"].orEmpty().ifEmpty { f["mood"].orEmpty().ifEmpty { f["form"].orEmpty() } }
        val lbl =
            listOf(f["case"].orEmpty(), f["gen"].orEmpty(), perNum, verbTag, f["asp"].orEmpty())
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return BeFeatResult(f, cards, lbl)
    }

    private fun applyVerbAndAgrFeats(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "be:mood:IMP"
        } else if ("COND" in parts) {
            f["mood"] = "cond"
            cards += "be:mood:COND"
        }
        when {
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "be:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "be:tense:FUT"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "be:tense:PRS"
            }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            cards += "be:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            cards += "be:asp:IPFV"
        }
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
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val tok = tokens[wi]
            val norm = foldBe(tok.raw)
            detectPhonAndCase(tok, norm, wi, out)
            detectClauseAndPrep(tokens, wordIdxs, k, wi, norm, out)
        }
        return out
    }

    private fun detectPhonAndCase(
        tok: UniversalToken,
        norm: String,
        wi: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val p = tok.primary
        if ('ў' in norm) {
            out +=
                ClauseBracket(
                    type = "short_u_be",
                    shortLabel = "ў (short u)",
                    label = "Belarusian short-u ў (${tok.raw})",
                    surface = tok.raw,
                    explanation =
                        "Signature Belarusian letter ў (ў нескладовае, pronounced w after vowels)!",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        val ak = BE_AKANNE_PAIRS[norm]
        if (ak != null) {
            out +=
                ClauseBracket(
                    type = "akanne_yakanne_be",
                    shortLabel = "akanne/yakanne",
                    label = "Akanne / Yakanne alternation (${tok.raw})",
                    surface = tok.raw,
                    explanation = ak.second,
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (p?.features?.get("case") == "voc") {
            out +=
                ClauseBracket(
                    type = "vocative_be",
                    shortLabel = "vocative",
                    label = "Colloquial vocative (${tok.raw})",
                    surface = tok.raw,
                    explanation = "Warm Belarusian direct-address vocative of “${p.lemma}”.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (norm == "ці") {
            out +=
                ClauseBracket(
                    type = "ci_question_be",
                    shortLabel = "ці question",
                    label = "Question / choice particle ці",
                    surface = tok.raw,
                    explanation =
                        "Belarusian marks yes/no questions and 'whether / or' clauses with particle ці.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
    }

    private fun detectClauseAndPrep(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        norm: String,
        out: MutableList<ClauseBracket>,
    ) {
        if (k + 1 >= wordIdxs.size) return
        val tok = tokens[wi]
        val wj = wordIdxs[k + 1]
        if (norm == "няма") {
            val pair = "${tok.raw} ${tokens[wj].raw}"
            out +=
                ClauseBracket(
                    type = "nyama_genitive_be",
                    shortLabel = "няма + Gen.",
                    label = "Negated existential няма ($pair)",
                    surface = pair,
                    explanation =
                        "Belarusian няма ('there is no / doesn’t have') governs the Genitive case.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
        if (norm in BE_FUT_AUX && tokens[wj].primary?.features?.get("form") == "inf") {
            val pair = "${tok.raw} ${tokens[wj].raw}"
            out +=
                ClauseBracket(
                    type = "impf_future_be",
                    shortLabel = "буду + inf.",
                    label = "Imperfective future ($pair)",
                    surface = pair,
                    explanation = "Compound imperfective future: буду + imperfective infinitive.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
        if (norm == "каб") {
            val endI = wordIdxs[minOf(wordIdxs.size - 1, k + 2)]
            val endRaw = tokens[endI].raw
            out +=
                ClauseBracket(
                    type = "kab_clause_be",
                    shortLabel = "каб-clause",
                    label = "Purpose/wish clause (каб … $endRaw)",
                    surface = "${tok.raw} … $endRaw",
                    explanation =
                        "Belarusian каб ('in order to / that') takes a past-tense verb form when subjects change.",
                    startIdx = wi,
                    endIdx = endI,
                )
        }
        val prepInfo = BE_PREP_CASES[norm]
        if (prepInfo != null && tokens[wj].primary?.pos in PREP_OBJ_POS) {
            val (gov, gl) = prepInfo
            val pair = "${tok.raw} ${tokens[wj].raw}"
            out +=
                ClauseBracket(
                    type = "prep_case_be",
                    shortLabel = "$norm +${gov.substringBefore(' ')}",
                    label = "Preposition $norm + $gov ($pair)",
                    surface = pair,
                    explanation = "Belarusian preposition “$norm” ($gl) governs $gov.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
    }
}
