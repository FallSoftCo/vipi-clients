package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class EtCaseRule(
    val suffix: String,
    val code: String,
    val gloss: String,
    val cardId: String,
)

internal data class EtVerbSufRule(
    val suffix: String,
    val gloss: String,
    val cardId: String,
    val features: Map<String, String>,
)

internal data class EtClosedSpec(
    val pos: String,
    val lemma: String,
    val shortGloss: String,
    val cardId: String,
)

internal data class EtFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object EtGrammarRules {
    val TOKEN_RE_ET =
        Regex(
            """[A-Za-zÀ-ÖØ-öø-ÿŠšŽžÕõÄäÖöÜü]++(?:-[A-Za-zÀ-ÖØ-öø-ÿŠšŽžÕõÄäÖöÜü]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”‘’«»—–…]++$""")

    val ET_VOWELS: Set<Char> = setOf('a', 'e', 'i', 'o', 'u', 'õ', 'ä', 'ö', 'ü')
    val ET_VOICELESS_FOR_KI: Set<Char> =
        setOf('k', 'p', 't', 'g', 'b', 'd', 's', 'h', 'f', 'š', 'z', 'ž', 'c')
    private val GEN_THEME_VOWELS: Set<Char> = setOf('i', 'u', 'a', 'e')
    private val GEMINATE_CONS: Set<Char> = setOf('k', 'p', 't', 'l', 's', 'n', 'm', 'r')
    private val SYNCOPE_SONORANTS: Set<Char> = setOf('r', 'l', 'm', 'n')
    private val QUAL_GRAD_MAP: Map<String, String> =
        mapOf(
            "toa" to "tuba",
            "poe" to "pood",
            "jala" to "jalg",
            "mäe" to "mägi",
            "jõe" to "jõgi",
            "linna" to "linn",
            "koju" to "kodu",
        )
    private val VOWEL_GRAD_CONS: List<String> = listOf("g", "d", "b", "k", "t")
    private val NEG_CONSTR_WORDS: Set<String> = setOf("ei", "pole", "polnud", "ära", "ärge")
    private val NEG_FOLLOW_WORDS: Set<String> = setOf("ei", "ära", "ärge")
    private val ADESSIVE_PRONS_ET: Set<String> = setOf("mul", "sul", "tal", "meil", "teil", "neil")
    private val ADESSIVE_VERBS_ET: Set<String> = setOf("on", "oli", "pole", "ei")

    val ET_CASE_SUFS: List<EtCaseRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                tesse|ill_pl|into (pl.)|et:c:ill_ine_ela
                desse|ill_pl|into (pl.)|et:c:ill_ine_ela
                teni|ter_pl|until (pl.)|et:c:tra_ter_ess
                deni|ter_pl|until (pl.)|et:c:tra_ter_ess
                tega|com_pl|with (pl.)|et:c:abe_com
                dega|com_pl|with (pl.)|et:c:abe_com
                teta|abe_pl|without (pl.)|et:c:abe_com
                deta|abe_pl|without (pl.)|et:c:abe_com
                tele|all_pl|onto / to (pl.)|et:c:all_ade_abl
                dele|all_pl|onto / to (pl.)|et:c:all_ade_abl
                telt|abl_pl|from (pl.)|et:c:all_ade_abl
                delt|abl_pl|from (pl.)|et:c:all_ade_abl
                test|ela_pl|out of (pl.)|et:c:ill_ine_ela
                dest|ela_pl|out of (pl.)|et:c:ill_ine_ela
                teks|tra_pl|becoming (pl.)|et:c:tra_ter_ess
                deks|tra_pl|becoming (pl.)|et:c:tra_ter_ess
                tena|ess_pl|as (pl.)|et:c:tra_ter_ess
                dena|ess_pl|as (pl.)|et:c:tra_ter_ess
                tes|ine_pl|in (pl.)|et:c:ill_ine_ela
                des|ine_pl|in (pl.)|et:c:ill_ine_ela
                tel|ade_pl|on / at (pl.)|et:c:all_ade_abl
                del|ade_pl|on / at (pl.)|et:c:all_ade_abl
                sid|par_pl|partitive (pl.)|et:c:par
                sse|ill|into|et:c:ill_ine_ela
                st|ela|out of / from / about|et:c:ill_ine_ela
                le|all|to / onto / for|et:c:all_ade_abl
                lt|abl|from (surface/person)|et:c:all_ade_abl
                ks|tra|into / becoming / by|et:c:tra_ter_ess
                ni|ter|until / as far as|et:c:tra_ter_ess
                na|ess|as / in role of|et:c:tra_ter_ess
                ta|abe|without|et:c:abe_com
                ga|com|with / by|et:c:abe_com
                s|ine|in / inside|et:c:ill_ine_ela
                l|ade|on / at / have|et:c:all_ade_abl
                d|nom_pl|plural|et:c:nom_gen
                t|par|partitive|et:c:par
                """
            )
            .map { EtCaseRule(it[0], it[1], it[2], it[3]) }

    val ET_VERB_SUFS: List<EtVerbSufRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                takse|impersonal pres.|et:v:impers_perf|voice=impers,tense=pres
                dakse|impersonal pres.|et:v:impers_perf|voice=impers,tense=pres
                ksin|1sg cond. (would)|et:v:cond_quot_imp|per=1,num=sg,mood=cond
                ksid|2sg/3pl cond.|et:v:cond_quot_imp|mood=cond
                ksime|1pl cond.|et:v:cond_quot_imp|per=1,num=pl,mood=cond
                ksite|2pl cond.|et:v:cond_quot_imp|per=2,num=pl,mood=cond
                sime|1pl past|et:v:pres_past|per=1,num=pl,tense=past
                site|2pl past|et:v:pres_past|per=2,num=pl,tense=past
                mata|without doing (-ma abe.)|et:v:ma_da_inf|form=ma_abe
                mast|from doing (-ma ela.)|et:v:ma_da_inf|form=ma_ela
                mas|currently doing (-ma ine.)|et:v:ma_da_inf|form=ma_ine
                vat|quotative (reportedly)|et:v:cond_quot_imp|mood=quot
                nud|past active ptcp / conneg.|et:v:impers_perf|tense=past,form=ptcp
                tud|past passive ptcp|et:v:impers_perf|voice=pass,form=ptcp
                dud|past passive ptcp|et:v:impers_perf|voice=pass,form=ptcp
                sin|1sg past|et:v:pres_past|per=1,num=sg,tense=past
                sid|2sg/3pl past|et:v:pres_past|tense=past
                vad|3pl pres.|et:v:pres_past|per=3,num=pl,tense=pres
                ks|cond. (would)|et:v:cond_quot_imp|mood=cond
                me|1pl pres.|et:v:pres_past|per=1,num=pl,tense=pres
                te|2pl pres.|et:v:pres_past|per=2,num=pl,tense=pres
                ge|2pl/polite imp.|et:v:cond_quot_imp|per=2,num=pl,mood=imp
                ke|2pl/polite imp.|et:v:cond_quot_imp|per=2,num=pl,mood=imp
                da|-da infinitive|et:v:ma_da_inf|form=da_inf
                ta|-da infinitive|et:v:ma_da_inf|form=da_inf
                ma|-ma infinitive|et:v:ma_da_inf|form=ma_inf
                ti|impersonal past|et:v:impers_perf|voice=impers,tense=past
                di|impersonal past|et:v:impers_perf|voice=impers,tense=past
                b|3sg pres.|et:v:pres_past|per=3,num=sg,tense=pres
                n|1sg pres.|et:v:pres_past|per=1,num=sg,tense=pres
                d|2sg pres.|et:v:pres_past|per=2,num=sg,tense=pres
                s|3sg past|et:v:pres_past|per=3,num=sg,tense=past
                """
            )
            .map { EtVerbSufRule(it[0], it[1], it[2], V2GrammarPackEngine.parseFeatMap(it[3])) }

    val CLOSED_ET: Map<String, EtClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                on|aux|olema|is / are / has|et:v:pres_past
                olen|aux|olema|I am / have|et:v:pres_past
                oled|aux|olema|you are / have|et:v:pres_past
                oleme|aux|olema|we are / have|et:v:pres_past
                olete|aux|olema|you (pl.) are|et:v:pres_past
                oli|aux|olema|was / were|et:v:pres_past
                olin|aux|olema|I was|et:v:pres_past
                olid|aux|olema|you/they were|et:v:pres_past
                ole|aux|olema|be (conneg./imp.)|et:v:neg_pole
                olnud|aux|olema|been|et:v:impers_perf
                oleks|aux|olema|would be|et:v:cond_quot_imp
                olevat|aux|olema|reportedly is|et:v:cond_quot_imp
                olla|aux|olema|to be (-da inf.)|et:v:ma_da_inf
                olema|aux|olema|to be (-ma inf.)|et:v:ma_da_inf
                pole|aux|olema|is not / aren’t (= ei ole)|et:v:neg_pole
                polnud|aux|olema|was not (= ei olnud)|et:v:neg_pole
                poleks|aux|olema|would not be|et:v:neg_pole
                ei|aux|ei|not (invariable)|et:v:neg_pole
                ära|aux|ära|don’t! (2sg) / away|et:v:neg_pole
                ärge|aux|ära|don’t! (2pl/polite)|et:v:neg_pole
                võib|aux|võima|may / can|et:v:pres_past
                võiks|aux|võima|could / might|et:v:cond_quot_imp
                peab|aux|pidama|must (3sg)|et:v:ma_da_inf
                pean|aux|pidama|I must|et:v:ma_da_inf
                peaks|aux|pidama|should / ought to|et:v:cond_quot_imp
                lähen|verb|minema|I go|et:v:pres_past
                läheb|verb|minema|goes|et:v:pres_past
                lähme|verb|minema|let’s go! / we go|et:v:pres_past
                läheme|verb|minema|we go|et:v:pres_past
                läks|verb|minema|went|et:v:pres_past
                läksin|verb|minema|I went|et:v:pres_past
                minna|verb|minema|to go (-da inf.)|et:v:ma_da_inf
                teen|verb|tegema|I do / make|et:v:pres_past
                teed|verb|tegema|you do / make|et:v:pres_past
                teeb|verb|tegema|does / makes|et:v:pres_past
                tegin|verb|tegema|I did / made|et:v:pres_past
                tegi|verb|tegema|did / made|et:v:pres_past
                teha|verb|tegema|to do (-da inf.)|et:v:ma_da_inf
                tea|verb|teadma|know (conneg.)|et:v:neg_pole
                tean|verb|teadma|I know|et:v:pres_past
                tead|verb|teadma|you know|et:v:pres_past
                teab|verb|teadma|knows|et:v:pres_past
                teadnud|verb|teadma|knew (ptcp/conneg.)|et:v:neg_pole
                palun|intj|paluma|please / you’re welcome|et:v:pres_past
                kas|adv|kas|Q? / whether|et:pos:conj_q
                ja|conj|ja|and|et:pos:conj_q
                ning|conj|ning|and / furthermore|et:pos:conj_q
                aga|conj|aga|but / whereas|et:pos:conj_q
                ehk|conj|ehk|or / i.e. / perhaps|et:pos:conj_q
                vaid|conj|vaid|but rather / only|et:pos:conj_q
                kokku|adv|kokku|together / in total|et:pos:postp_part
                rohkem|adv|rohkem|more|et:pos:adj_adv_num
                ise|adv|ise|oneself / even|et:pos:pron
                ennast|pron|ise|oneself (part.)|et:c:par
                või|conj|või|or|et:pos:conj_q
                et|conj_sub|et|that / so that|et:pos:conj_q
                sest|conj_sub|sest|because|et:pos:conj_q
                kuna|conj_sub|kuna|since / because|et:pos:conj_q
                kui|conj_sub|kui|when / if / than|et:pos:conj_q
                nagu|conj_sub|nagu|like / as|et:pos:conj_q
                kuigi|conj_sub|kuigi|although|et:pos:conj_q
                jaoks|prep|jaoks|for (+ gen.)|et:pos:postp_part
                juures|prep|juures|at / near (+ gen.)|et:pos:postp_part
                peal|prep|peal|on top of (+ gen.)|et:pos:postp_part
                peale|prep|peale|onto / after|et:pos:postp_part
                all|prep|all|under (+ gen.)|et:pos:postp_part
                pärast|prep|pärast|after / because of|et:pos:postp_part
                eest|prep|eest|for / ago (+ gen.)|et:pos:postp_part
                puhul|prep|puhul|on occasion of|et:pos:postp_part
                kohta|prep|kohta|about / per|et:pos:postp_part
                poolt|prep|poolt|by / from side of|et:pos:postp_part
                vastu|prep|vastu|against / toward|et:pos:postp_part
                üle|prep|üle|over / across|et:pos:postp_part
                ilma|prep|ilma|without (+ -ta)|et:pos:postp_part
                enne|prep|enne|before (+ part.)|et:pos:postp_part
                koos|prep|koos|together with (+ -ga)|et:pos:postp_part
                ma|pron|mina|I (short)|et:pos:pron
                mina|pron|mina|I (emphatic)|et:pos:pron
                minu|pron|mina|my|et:c:nom_gen
                mind|pron|mina|me (part.)|et:c:par
                mul|pron|mina|on me / I have|et:c:all_ade_abl
                mulle|pron|mina|to/for me|et:c:all_ade_abl
                sa|pron|sina|you (short 2sg)|et:pos:pron
                sina|pron|sina|you (emphatic 2sg)|et:pos:pron
                sinu|pron|sina|your|et:c:nom_gen
                sind|pron|sina|you (part.)|et:c:par
                sul|pron|sina|on you / you have|et:c:all_ade_abl
                sulle|pron|sina|to/for you|et:c:all_ade_abl
                ta|pron|tema|he / she (short)|et:pos:pron
                tema|pron|tema|he / she (emphatic)|et:pos:pron
                tal|pron|tema|on him/her (has)|et:c:all_ade_abl
                talle|pron|tema|to him/her|et:c:all_ade_abl
                teda|pron|tema|him / her (part.)|et:c:par
                me|pron|meie|we (short)|et:pos:pron
                meie|pron|meie|we / our|et:pos:pron
                te|pron|teie|you (2pl / polite)|et:pos:pron
                teie|pron|teie|you / your (2pl/polite)|et:pos:pron
                nad|pron|nemad|they (short)|et:pos:pron
                nemad|pron|nemad|they (emphatic)|et:pos:pron
                nende|pron|nemad|their|et:c:nom_gen
                neid|pron|nemad|them (part.)|et:c:par
                see|pron|see|this / it|et:pos:pron
                selle|pron|see|of this / it|et:c:nom_gen
                seda|pron|see|this / it (part.)|et:c:par
                selles|det|see|in this|et:c:ill_ine_ela
                sel|det|see|on this|et:c:all_ade_abl
                need|pron|see|these / those|et:pos:pron
                oma|pron|oma|one’s own|et:pos:pron
                kes|pron|kes|who|et:pos:pron
                mis|pron|mis|what / which|et:pos:pron
                mida|pron|mis|what (part.)|et:c:par
                väga|adv|väga|very|et:pos:adj_adv_num
                ka|adv|ka|also / too|et:pos:adj_adv_num
                juba|adv|juba|already|et:pos:adj_adv_num
                veel|adv|veel|still / yet / more|et:pos:adj_adv_num
                täna|adv|täna|today|et:pos:adj_adv_num
                homme|adv|homme|tomorrow|et:pos:adj_adv_num
                eile|adv|eile|yesterday|et:pos:adj_adv_num
                siin|adv|siin|here|et:pos:adj_adv_num
                seal|adv|seal|there|et:pos:adj_adv_num
                kuidas|adv|kuidas|how|et:pos:conj_q
                kus|adv|kus|where|et:pos:conj_q
                hästi|adv|hästi|well|et:pos:adj_adv_num
                varsti|adv|varsti|soon|et:pos:adj_adv_num
                päris|adv|päris|quite / pretty|et:pos:adj_adv_num
                muidu|adv|muidu|by the way / otherwise|et:pos:adj_adv_num
                tere|intj|tere|hello / hi|et:pos:conj_q
                aitäh|intj|aitäh|thank you!|et:pos:conj_q
                noh|intj|noh|well… / alright|et:pos:conj_q
                okei|intj|okei|okay|et:pos:conj_q
                tsau|intj|tsau|hi! / bye!|et:pos:conj_q
                kuule|intj|kuulma|hey / listen!|et:v:cond_quot_imp
                lahe|adj|lahe|cool / awesome|et:pos:adj_adv_num
                """
            )
            .associate { it[0] to EtClosedSpec(it[1], it[2], it[3], it[4]) }

    private val CASE_TAG_MAP: List<Triple<String, String, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                IN+ESS|ine|et:c:ill_ine_ela
                INE|ine|et:c:ill_ine_ela
                IN+ABL|ela|et:c:ill_ine_ela
                ELA|ela|et:c:ill_ine_ela
                IN+ALL|ill|et:c:ill_ine_ela
                ILL|ill|et:c:ill_ine_ela
                AT+ESS|ade|et:c:all_ade_abl
                ADE|ade|et:c:all_ade_abl
                AT+ABL|abl|et:c:all_ade_abl
                ABL|abl|et:c:all_ade_abl
                AT+ALL|all|et:c:all_ade_abl
                ALL|all|et:c:all_ade_abl
                PRT|par|et:c:par
                PAR|par|et:c:par
                GEN|gen|et:c:nom_gen
                NOM|nom|et:c:nom_gen
                TRANS|tra|et:c:tra_ter_ess
                TRA|tra|et:c:tra_ter_ess
                TERM|ter|et:c:tra_ter_ess
                TER|ter|et:c:tra_ter_ess
                FRML|ess|et:c:tra_ter_ess
                ESS|ess|et:c:tra_ter_ess
                PRIV|abe|et:c:abe_com
                ABE|abe|et:c:abe_com
                COM|com|et:c:abe_com
                """
            )
            .map { Triple(it[0], it[1], it[2]) }

    fun foldEt(s: String): String = s.lowercase(Locale.ROOT).trim().replace('’', '\'')

    fun restoreGenStemEt(stem: String): List<Pair<String, Boolean>> {
        val cands = mutableListOf(stem to false)
        val seen = hashSetOf(stem)
        fun add(s: String, grad: Boolean = true) {
            if (s.length >= 2 && seen.add(s)) cands += s to grad
        }
        if (stem.length >= 4 && stem.last() in GEN_THEME_VOWELS) {
            val b = stem.dropLast(1)
            add(b, false)
            if (b.last() in GEMINATE_CONS && (b.length == 1 || b[b.length - 2] != b.last())) {
                add(b + b.last(), true)
            }
            if (b.length >= 3 && (b.endsWith("nn") || b.endsWith("rr") || b.endsWith("ll"))) {
                add(b.dropLast(1) + "d", true)
            }
            if (b.length >= 3 && b.last() in SYNCOPE_SONORANTS && b[b.length - 2] !in ET_VOWELS) {
                add(b.dropLast(1) + "e" + b.last(), true)
            }
        }
        if (stem.endsWith("se") && stem.length >= 4) {
            add(stem.dropLast(2) + "ne", true)
            add(stem.dropLast(1), true)
        }
        QUAL_GRAD_MAP[stem]?.let { add(it, true) }
        if (
            stem.length >= 3 &&
                stem.last() in GEN_THEME_VOWELS &&
                stem[stem.length - 2] in ET_VOWELS
        ) {
            for (cIns in VOWEL_GRAD_CONS) {
                add(stem.dropLast(1) + cIns, true)
                add(stem.dropLast(1) + cIns + stem.last(), true)
            }
        }
        return cands
    }

    fun humanEtFeats(feats: String): EtFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        for ((tag, code, cid) in CASE_TAG_MAP) {
            if (tag in parts) {
                f["case"] = code
                cards += cid
                break
            }
        }
        applyVerbFeats(parts, f, cards)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(
                    f["case"].orEmpty(),
                    f["voice"].orEmpty(),
                    f["mood"].orEmpty(),
                    f["tense"].orEmpty(),
                    perNum,
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return EtFeatResult(f, cards, lbl)
    }

    private fun applyVerbFeats(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("PASS" in parts || "IMPERS" in parts) {
            f["voice"] = "impers"
            cards += "et:v:impers_perf"
        }
        when {
            "QUOT" in parts -> {
                f["mood"] = "quot"
                cards += "et:v:cond_quot_imp"
            }
            "COND" in parts -> {
                f["mood"] = "cond"
                cards += "et:v:cond_quot_imp"
            }
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "et:v:cond_quot_imp"
            }
        }
        if ("NEG" in parts) {
            f["neg"] = "yes"
            cards += "et:v:neg_pole"
        }
        when {
            "PST" in parts -> {
                f["tense"] = "past"
                cards += if ("V.PTCP" in parts) "et:v:impers_perf" else "et:v:pres_past"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "et:v:pres_past"
            }
            "NFIN" in parts -> cards += "et:v:ma_da_inf"
        }
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
    }

    fun detectConstructions(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((i, t) in wToks.withIndex()) {
            val p = t.primary ?: continue
            val fn = foldEt(t.raw)
            val nextTok = wToks.getOrNull(i + 1)
            if (fn in NEG_CONSTR_WORDS) {
                val nxt = if (fn in NEG_FOLLOW_WORDS && nextTok != null) nextTok.raw else ""
                out +=
                    ClauseBracket(
                        type = "negation_ei",
                        shortLabel = if (fn == "ei") "ei + stem" else fn,
                        label = "Invariable Estonian negation (ei + connegative / pole)",
                        surface = "${t.raw} $nxt".trim(),
                        explanation =
                            "Estonian ei never conjugates across persons; ei ole contracts cleanly to pole.",
                    )
            }
            if (p.features["mood"] == "quot") {
                out +=
                    ClauseBracket(
                        type = "quotative_mood",
                        shortLabel = "-vat",
                        label = "Quotative / reported mood (-vat)",
                        surface = t.raw,
                        explanation =
                            "Marks secondhand/reported claims ('reportedly / they say') without vouching for them.",
                    )
            }
            if (
                fn in ADESSIVE_PRONS_ET &&
                    nextTok != null &&
                    foldEt(nextTok.raw) in ADESSIVE_VERBS_ET
            ) {
                out +=
                    ClauseBracket(
                        type = "adessive_possession",
                        shortLabel = "-l + on",
                        label = "Adessive possession (Mul on… = I have)",
                        surface = "${t.raw} ${nextTok.raw}",
                        explanation =
                            "Estonian expresses 'have' with adessive -l on the owner + 3rd-person on / pole.",
                    )
            }
        }
        return out
    }
}
