package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class FiCliticRule(val suffix: String, val gloss: String, val cardId: String)

internal data class FiCaseRule(
    val suffix: String,
    val code: String,
    val gloss: String,
    val cardId: String,
)

internal data class FiNegAuxSpec(
    val gloss: String,
    val features: Map<String, String>,
    val lemma: String,
)

internal data class FiPuhekieliSpec(
    val pos: String,
    val lemma: String,
    val shortGloss: String,
    val subpos: String,
    val cardId: String,
    val features: Map<String, String>,
)

internal data class FiClosedSpec(
    val pos: String,
    val lemma: String,
    val shortGloss: String,
    val cardId: String,
)

internal data class FiVerbSufRule(
    val suffix: String,
    val gloss: String,
    val cardId: String,
    val features: Map<String, String>,
)

internal data class FiFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object FiGrammarRules {
    val TOKEN_RE_FI =
        Regex(
            """[A-Za-zÀ-ÖØ-öø-ÿŠšŽž]++(?:[:'’][A-Za-zÄÖÅäöå]++)?+(?:-[A-Za-zÀ-ÖØ-öø-ÿŠšŽž]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”‘’«»—–…]++$""")

    val FI_VOWELS: Set<Char> = setOf('a', 'e', 'i', 'o', 'u', 'y', 'ä', 'ö')
    val FI_BACK_V: Set<Char> = setOf('a', 'o', 'u')
    val FI_FRONT_V: Set<Char> = setOf('ä', 'ö', 'y')
    private val FI_FRONT_OR_NEUTRAL: Set<Char> = setOf('ä', 'ö', 'y', 'i', 'e')
    private val ZERO_K_PREV: Set<Char> =
        setOf('a', 'e', 'i', 'o', 'u', 'y', 'ä', 'ö', 'l', 'r', 'n', 'h')
    private val KPT_SET: Set<Char> = setOf('k', 'p', 't')

    val FI_ENCLITICS: List<FiCliticRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                kinkaan|even/either|fi:s:poss_clitic
                kinkään|even/either|fi:s:poss_clitic
                kaanko|either + Q?|fi:s:poss_clitic
                käänkö|either + Q?|fi:s:poss_clitic
                ko|Q?|fi:s:poss_clitic
                kö|Q?|fi:s:poss_clitic
                han|indeed / as you know|fi:s:poss_clitic
                hän|indeed / as you know|fi:s:poss_clitic
                kaan|either / even|fi:s:poss_clitic
                kään|either / even|fi:s:poss_clitic
                kin|also / even|fi:s:poss_clitic
                pas|emphatic!|fi:s:poss_clitic
                päs|emphatic!|fi:s:poss_clitic
                pa|emphatic|fi:s:poss_clitic
                pä|emphatic|fi:s:poss_clitic
                """
            )
            .map { FiCliticRule(it[0], it[1], it[2]) }

    val FI_POSS_SUFS: List<FiCliticRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                mme|our (1pl)|fi:s:poss_clitic
                nne|your (2pl)|fi:s:poss_clitic
                nsa|his/her/their|fi:s:poss_clitic
                nsä|his/her/their|fi:s:poss_clitic
                ni|my (1sg)|fi:s:poss_clitic
                si|your (2sg)|fi:s:poss_clitic
                """
            )
            .map { FiCliticRule(it[0], it[1], it[2]) }

    val FI_CASE_SUFS: List<FiCaseRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ssamme|ine|in our|fi:c:ine
                ssämme|ine|in our|fi:c:ine
                iseen|ill|into|fi:c:ill
                isiin|ill|into (pl.)|fi:c:ill
                eseen|ill|into|fi:c:ill
                seen|ill|into|fi:c:ill
                siin|ill|into (pl.)|fi:c:ill
                iden|gen|of (pl.)|fi:c:gen
                itten|gen|of (pl.)|fi:c:gen
                ssa|ine|in / inside|fi:c:ine
                ssä|ine|in / inside|fi:c:ine
                sta|ela|out of / from|fi:c:ela
                stä|ela|out of / from|fi:c:ela
                lla|ade|on / at / by|fi:c:ade
                llä|ade|on / at / by|fi:c:ade
                lta|abl|from (surface/person)|fi:c:abl
                ltä|abl|from (surface/person)|fi:c:abl
                lle|all|to / onto / for|fi:c:all
                tta|abe|without|fi:c:abe_ins_com
                ttä|abe|without|fi:c:abe_ins_com
                ksi|tra|into / becoming / in [lang]|fi:c:tra
                kse|tra|into / becoming|fi:c:tra
                ine|com|together with|fi:c:abe_ins_com
                han|ill|into|fi:c:ill
                hän|ill|into|fi:c:ill
                hon|ill|into|fi:c:ill
                hön|ill|into|fi:c:ill
                hun|ill|into|fi:c:ill
                hyn|ill|into|fi:c:ill
                hin|ill|into (pl.)|fi:c:ill
                hen|ill|into|fi:c:ill
                na|ess|as / on [day]|fi:c:ess
                nä|ess|as / on [day]|fi:c:ess
                ta|par|partitive|fi:c:par
                tä|par|partitive|fi:c:par
                n|gen|of / total obj.|fi:c:gen
                t|nom_pl|plural|fi:c:nom
                a|par|partitive|fi:c:par
                ä|par|partitive|fi:c:par
                """
            )
            .map { FiCaseRule(it[0], it[1], it[2], it[3]) }

    val FI_NEG_AUX: Map<String, FiNegAuxSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                en|not (1sg)|per=1,num=sg,neg=yes|ei
                et|not (2sg)|per=2,num=sg,neg=yes|ei
                ei|not (3sg)|per=3,num=sg,neg=yes|ei
                emme|not (1pl)|per=1,num=pl,neg=yes|ei
                ette|not (2pl)|per=2,num=pl,neg=yes|ei
                eivät|not (3pl)|per=3,num=pl,neg=yes|ei
                enkä|and I not|per=1,num=sg,neg=yes|ei
                etkä|and you not|per=2,num=sg,neg=yes|ei
                eikä|and not (3sg)|per=3,num=sg,neg=yes|ei
                emmekä|and we not|per=1,num=pl,neg=yes|ei
                ettekä|and you-pl not|per=2,num=pl,neg=yes|ei
                eivätkä|and they not|per=3,num=pl,neg=yes|ei
                älä|don’t! (2sg)|per=2,num=sg,mood=imp,neg=yes|ei
                älkää|don’t! (2pl)|per=2,num=pl,mood=imp,neg=yes|ei
                älköön|let not (3sg)|per=3,num=sg,mood=imp,neg=yes|ei
                älkäämme|let’s not|per=1,num=pl,mood=imp,neg=yes|ei
                """
            )
            .associate {
                it[0] to FiNegAuxSpec(it[1], V2GrammarPackEngine.parseFeatMap(it[2]), it[3])
            }

    val PUHEKIELI_EXACT_FI: Map<String, FiPuhekieliSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                mä|pron|minä|I (spoken mä)|1sg puhekieli|fi:pos:pron_puhe|per=1,num=sg,reg=spoken
                mää|pron|minä|I (spoken)|1sg puhekieli|fi:pos:pron_puhe|per=1,num=sg,reg=spoken
                mun|pron|minä|my / mine (spoken)|1sg gen. puhekieli|fi:pos:pron_puhe|per=1,num=sg,case=gen
                mua|pron|minä|me (part., spoken)|1sg par. puhekieli|fi:pos:pron_puhe|per=1,num=sg,case=par
                mulla|pron|minä|on me / I have|1sg ade. puhekieli|fi:c:ade|per=1,num=sg,case=ade
                mulle|pron|minä|to/for me (spoken)|1sg all. puhekieli|fi:c:all|per=1,num=sg,case=all
                multa|pron|minä|from me (spoken)|1sg abl. puhekieli|fi:c:abl|per=1,num=sg,case=abl
                mussa|pron|minä|in me (spoken)|1sg ine. puhekieli|fi:c:ine|per=1,num=sg,case=ine
                musta|pron|minä|from me / IMO|1sg ela. puhekieli|fi:c:ela|per=1,num=sg,case=ela
                sä|pron|sinä|you (spoken sä)|2sg puhekieli|fi:pos:pron_puhe|per=2,num=sg,reg=spoken
                sää|pron|sinä|you (spoken)|2sg puhekieli|fi:pos:pron_puhe|per=2,num=sg,reg=spoken
                sun|pron|sinä|your (spoken)|2sg gen. puhekieli|fi:pos:pron_puhe|per=2,num=sg,case=gen
                sua|pron|sinä|you (part., spoken)|2sg par. puhekieli|fi:pos:pron_puhe|per=2,num=sg,case=par
                sulla|pron|sinä|on you / you have|2sg ade. puhekieli|fi:c:ade|per=2,num=sg,case=ade
                sulle|pron|sinä|to/for you (spoken)|2sg all. puhekieli|fi:c:all|per=2,num=sg,case=all
                sulta|pron|sinä|from you (spoken)|2sg abl. puhekieli|fi:c:abl|per=2,num=sg,case=abl
                oon|aux|olla|am (spoken = olen)|1sg pres. puhekieli|fi:v:pres_past|per=1,num=sg,tense=pres
                oot|aux|olla|are (spoken = olet)|2sg pres. puhekieli|fi:v:pres_past|per=2,num=sg,tense=pres
                ootko|aux|olla|are you? (spoken)|2sg Q puhekieli|fi:s:poss_clitic|per=2,num=sg,q=yes
                ooksä|aux|olla|are you? (= oletko sinä)|2sg Q puhekieli|fi:s:poss_clitic|per=2,num=sg,q=yes
                tuun|verb|tulla|I come (spoken = tulen)|1sg pres. puhekieli|fi:v:pres_past|per=1,num=sg,tense=pres
                tuut|verb|tulla|you come (= tulet)|2sg pres. puhekieli|fi:v:pres_past|per=2,num=sg,tense=pres
                tuutko|verb|tulla|are you coming?|2sg Q puhekieli|fi:s:poss_clitic|per=2,num=sg,q=yes
                meen|verb|mennä|I go (spoken = menen)|1sg pres. puhekieli|fi:v:pres_past|per=1,num=sg,tense=pres
                meet|verb|mennä|you go (= menet)|2sg pres. puhekieli|fi:v:pres_past|per=2,num=sg,tense=pres
                niinku|part|niinku|like / kind of|discourse filler|fi:pos:conj_adv|reg=spoken
                tota|part|tuota|uh / well (spoken)|hesitation filler|fi:pos:conj_adv|reg=spoken
                okei|intj|okei|okay|chat affirmation|fi:pos:conj_adv|reg=casual
                kiitti|intj|kiitos|thanks! (casual)|casual thanks|fi:pos:conj_adv|reg=casual
                moi|intj|moi|hi! / bye!|casual greeting|fi:pos:conj_adv|reg=casual
                moikka|intj|moikka|hi! / bye-bye!|warm greeting|fi:pos:conj_adv|reg=casual
                joo|intj|joo|yeah / yes|spoken affirmation|fi:pos:conj_adv|reg=spoken
                """
            )
            .associate {
                it[0] to
                    FiPuhekieliSpec(
                        it[1],
                        it[2],
                        it[3],
                        it[4],
                        it[5],
                        V2GrammarPackEngine.parseFeatMap(it[6]),
                    )
            }

    val CLOSED_FI: Map<String, FiClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                on|aux|olla|is / has|fi:v:pres_past
                olen|aux|olla|I am / have|fi:v:pres_past
                olet|aux|olla|you are / have|fi:v:pres_past
                olemme|aux|olla|we are / have|fi:v:pres_past
                olette|aux|olla|you (pl.) are|fi:v:pres_past
                ovat|aux|olla|they are|fi:v:pres_past
                oli|aux|olla|was|fi:v:pres_past
                olin|aux|olla|I was|fi:v:pres_past
                olit|aux|olla|you were|fi:v:pres_past
                olivat|aux|olla|they were|fi:v:pres_past
                ole|aux|olla|be (conneg./imp.)|fi:v:neg
                ollut|aux|olla|been (sg.)|fi:v:inf_ptcp
                olleet|aux|olla|been (pl.)|fi:v:inf_ptcp
                olisi|aux|olla|would be|fi:v:cond_pot_imp
                ollaan|aux|olla|one is / we are|fi:v:pass_puhekieli
                olla|aux|olla|to be|fi:v:inf_ptcp
                voi|aux|voida|can / may|fi:v:pres_past
                voin|aux|voida|I can|fi:v:pres_past
                voit|aux|voida|you can|fi:v:pres_past
                voivat|aux|voida|they can|fi:v:pres_past
                voisi|aux|voida|could|fi:v:cond_pot_imp
                voisitko|aux|voida|could you?|fi:v:cond_pot_imp
                täytyy|aux|täytyä|must (+ gen.)|fi:v:pres_past
                ja|conj|ja|and|fi:pos:conj_adv
                mutta|conj|mutta|but|fi:pos:conj_adv
                vaan|conj|vaan|but rather|fi:pos:conj_adv
                tai|conj|tai|or|fi:pos:conj_adv
                vai|conj|vai|or (in Q?)|fi:pos:conj_adv
                sekä|conj|sekä|as well as / and|fi:pos:conj_adv
                eli|conj|eli|i.e. / or|fi:pos:conj_adv
                että|conj_sub|että|that|fi:pos:conj_adv
                koska|conj_sub|koska|because / when|fi:pos:conj_adv
                kun|conj_sub|kun|when / as|fi:pos:conj_adv
                kuin|conj_sub|kuin|than / like|fi:pos:conj_adv
                jos|conj_sub|jos|if|fi:pos:conj_adv
                vaikka|conj_sub|vaikka|although / even if|fi:pos:conj_adv
                jotta|conj_sub|jotta|so that|fi:pos:conj_adv
                kanssa|prep|kanssa|with (+ gen.)|fi:pos:postp
                jälkeen|prep|jälkeen|after (+ gen.)|fi:pos:postp
                ennen|prep|ennen|before (+ par.)|fi:pos:postp
                ilman|prep|ilman|without (+ par.)|fi:pos:postp
                mukaan|prep|mukaan|according to / along|fi:pos:postp
                välillä|prep|välillä|between / sometimes|fi:pos:postp
                vastaan|prep|vastaan|against|fi:pos:postp
                asti|prep|asti|until / up to|fi:pos:postp
                kautta|prep|kautta|via / through|fi:pos:postp
                vuoksi|prep|vuoksi|because of|fi:pos:postp
                takia|prep|takia|because of|fi:pos:postp
                kohti|prep|kohti|toward|fi:pos:postp
                läpi|prep|läpi|through|fi:pos:postp
                yli|prep|yli|over / past|fi:pos:postp
                alle|prep|alle|under / below|fi:pos:postp
                minä|pron|minä|I|fi:pos:pron_puhe
                minun|pron|minä|my|fi:c:gen
                minua|pron|minä|me (part.)|fi:c:par
                minulla|pron|minä|on me / I have|fi:c:ade
                minulle|pron|minä|to/for me|fi:c:all
                sinä|pron|sinä|you (sg.)|fi:pos:pron_puhe
                sinun|pron|sinä|your (sg.)|fi:c:gen
                sinua|pron|sinä|you (part.)|fi:c:par
                sinulla|pron|sinä|on you / you have|fi:c:ade
                sinulle|pron|sinä|to/for you|fi:c:all
                hän|pron|hän|he / she|fi:pos:pron_puhe
                hänen|pron|hän|his / her|fi:c:gen
                häntä|pron|hän|him / her (part.)|fi:c:par
                hänelle|pron|hän|to him/her|fi:c:all
                häneltä|pron|hän|from him/her|fi:c:abl
                me|pron|me|we|fi:pos:pron_puhe
                meidän|pron|me|our|fi:c:gen
                te|pron|sinä|you (pl./polite)|fi:pos:pron_puhe
                teidän|pron|sinä|your (pl./polite)|fi:c:gen
                teitä|pron|sinä|you (pl. part.)|fi:c:par
                he|pron|hän|they (people)|fi:pos:pron_puhe
                heidän|pron|hän|their|fi:c:gen
                se|pron|se|it / that / he-she|fi:pos:pron_puhe
                sen|pron|se|its / that’s|fi:c:gen
                sitä|pron|se|it / that (part.)|fi:c:par
                siinä|pron|se|in it / there|fi:c:ine
                siitä|pron|se|from/about it|fi:c:ela
                siihen|pron|se|into it|fi:c:ill
                sillä|pron|se|on it / for|fi:c:ade
                ne|pron|se|they / those|fi:pos:pron_puhe
                niiden|pron|se|their / of those|fi:c:gen
                niitä|pron|se|them / those (part.)|fi:c:par
                niille|pron|se|to them / those|fi:c:all
                tämä|pron|tämä|this|fi:pos:pron_puhe
                tämän|pron|tämä|of this|fi:c:gen
                tätä|pron|tämä|this (part.)|fi:c:par
                tässä|pron|tämä|in this / right here|fi:c:ine
                tästä|pron|tämä|from/about this|fi:c:ela
                tänä|pron|tämä|on this (essive)|fi:c:ess
                nämä|pron|tämä|these|fi:pos:pron_puhe
                tuo|pron|tuo|that|fi:pos:pron_puhe
                joka|pron|joka|who / which / every|fi:pos:pron_puhe
                jotka|pron|joka|who / which (pl.)|fi:pos:pron_puhe
                jonka|pron|joka|whose / which|fi:c:gen
                jota|pron|joka|whom / which (part.)|fi:c:par
                mikä|pron|mikä|what / which|fi:pos:pron_puhe
                mitä|pron|mikä|what (part.)|fi:c:par
                kuka|pron|kuka|who|fi:pos:pron_puhe
                ketä|pron|kuka|whom (part.)|fi:c:par
                itse|pron|itse|self|fi:pos:pron_puhe
                nyt|adv|nyt|now|fi:pos:conj_adv
                jo|adv|jo|already|fi:pos:conj_adv
                vielä|adv|vielä|still / yet|fi:pos:conj_adv
                myös|adv|myös|also|fi:pos:conj_adv
                vain|adv|vain|only / just|fi:pos:conj_adv
                hyvin|adv|hyvin|very / well|fi:pos:conj_adv
                ihan|adv|ihan|quite / right|fi:pos:conj_adv
                täällä|adv|täällä|here|fi:pos:conj_adv
                siellä|adv|siellä|there|fi:pos:conj_adv
                missä|adv|missä|where|fi:pos:conj_adv
                tänään|adv|tänään|today|fi:pos:conj_adv
                huomenna|adv|huomenna|tomorrow|fi:c:ess
                eilen|adv|eilen|yesterday|fi:pos:conj_adv
                pian|adv|pian|soon|fi:pos:conj_adv
                heti|adv|heti|immediately|fi:pos:conj_adv
                aina|adv|aina|always|fi:pos:conj_adv
                no|intj|no|well…|fi:pos:conj_adv
                kiitos|intj|kiitos|thank you|fi:pos:conj_adv
                hei|intj|hei|hi / bye|fi:pos:conj_adv
                anteeksi|intj|anteeksi|sorry / excuse me|fi:c:tra
                """
            )
            .associate { it[0] to FiClosedSpec(it[1], it[2], it[3], it[4]) }

    val FI_VERB_SUFS: List<FiVerbSufRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                maankaan|ill 3rd inf.|fi:v:inf_ptcp|form=inf3_ill
                massa|doing (3rd inf. ine.)|fi:v:inf_ptcp|form=inf3_ine
                mässä|doing (3rd inf. ine.)|fi:v:inf_ptcp|form=inf3_ine
                maan|to do (3rd inf. ill.)|fi:v:inf_ptcp|form=inf3_ill
                mään|to do (3rd inf. ill.)|fi:v:inf_ptcp|form=inf3_ill
                masta|from doing (3rd inf.)|fi:v:inf_ptcp|form=inf3_ela
                mästä|from doing (3rd inf.)|fi:v:inf_ptcp|form=inf3_ela
                matta|without doing|fi:v:inf_ptcp|form=inf3_abe
                mättä|without doing|fi:v:inf_ptcp|form=inf3_abe
                taisiin|passive cond.|fi:v:pass_puhekieli|voice=pass,mood=cond
                täisiin|passive cond.|fi:v:pass_puhekieli|voice=pass,mood=cond
                taan|passive pres.|fi:v:pass_puhekieli|voice=pass,tense=pres
                tään|passive pres.|fi:v:pass_puhekieli|voice=pass,tense=pres
                daan|passive pres.|fi:v:pass_puhekieli|voice=pass,tense=pres
                dään|passive pres.|fi:v:pass_puhekieli|voice=pass,tense=pres
                tiin|passive past|fi:v:pass_puhekieli|voice=pass,tense=past
                isin|1sg cond. (would)|fi:v:cond_pot_imp|per=1,num=sg,mood=cond
                isit|2sg cond. (would)|fi:v:cond_pot_imp|per=2,num=sg,mood=cond
                isi|3sg cond. (would)|fi:v:cond_pot_imp|per=3,num=sg,mood=cond
                nut|past active ptcp|fi:v:inf_ptcp|tense=past,form=ptcp
                nyt|past active ptcp|fi:v:inf_ptcp|tense=past,form=ptcp
                neet|past active ptcp (pl.)|fi:v:inf_ptcp|tense=past,num=pl,form=ptcp
                vat|3pl pres.|fi:v:pres_past|per=3,num=pl,tense=pres
                vät|3pl pres.|fi:v:pres_past|per=3,num=pl,tense=pres
                mme|1pl pres.|fi:v:pres_past|per=1,num=pl,tense=pres
                tte|2pl pres.|fi:v:pres_past|per=2,num=pl,tense=pres
                n|1sg|fi:v:pres_past|per=1,num=sg
                t|2sg|fi:v:pres_past|per=2,num=sg
                """
            )
            .map { FiVerbSufRule(it[0], it[1], it[2], V2GrammarPackEngine.parseFeatMap(it[3])) }

    private val CASE_TAG_MAP: List<Triple<String, String, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                INE|ine|fi:c:ine
                ELA|ela|fi:c:ela
                ILL|ill|fi:c:ill
                ADE|ade|fi:c:ade
                ABL|abl|fi:c:abl
                ALL|all|fi:c:all
                PRT|par|fi:c:par
                PAR|par|fi:c:par
                GEN|gen|fi:c:gen
                ESS|ess|fi:c:ess
                TRANS|tra|fi:c:tra
                TRA|tra|fi:c:tra
                AT+ABL|abl|fi:c:abl
                IN+ESS|ine|fi:c:ine
                IN+ABL|ela|fi:c:ela
                IN+ALL|ill|fi:c:ill
                AT+ESS|ade|fi:c:ade
                AT+ALL|all|fi:c:all
                PRIV|abe|fi:c:abe_ins_com
                ABE|abe|fi:c:abe_ins_com
                COM|com|fi:c:abe_ins_com
                INS|ins|fi:c:abe_ins_com
                NOM|nom|fi:c:nom
                ACC|acc|fi:c:gen
                """
            )
            .map { Triple(it[0], it[1], it[2]) }

    private val ASSIM_CLUSTERS =
        listOf("ng" to "nk", "nn" to "nt", "ll" to "lt", "rr" to "rt", "mm" to "mp")
    private val REV_GEMINATES = listOf("kk" to "k", "pp" to "p", "tt" to "t")
    private val KO_NOT_Q_WORDS =
        setOf(
            "koko",
            "sisko",
            "melko",
            "ehkä",
            "joko",
            "kirkko",
            "viikko",
            "joukko",
            "verkko",
            "laukku",
            "pankki",
            "sähkö",
        )
    private val ADESSIVE_POSS_PRONS =
        setOf("minulla", "mulla", "sinulla", "sulla", "hänellä", "meillä", "teillä", "heillä")

    fun foldFi(s: String): String = s.lowercase(Locale.ROOT).trim().replace('’', '\'')

    fun harmonyFi(stem: String): String {
        val part = stem.substringAfterLast('-')
        for (i in part.length - 1 downTo 0) {
            val ch = part[i]
            if (ch in FI_BACK_V) return "back"
            if (ch in FI_FRONT_V) return "front"
        }
        return "front"
    }

    fun vowelHarmonyOkFi(stem: String, suf: String): Boolean {
        val hasB = suf.any { it in FI_BACK_V }
        val hasF = suf.any { it in FI_FRONT_V }
        if (!hasB && !hasF) return true
        val h = harmonyFi(stem)
        if (h == "back" && hasF) {
            return stem.length >= 7 && stem.takeLast(4).any { it in FI_FRONT_OR_NEUTRAL }
        }
        if (h == "front" && hasB) {
            return stem.length >= 7 && stem.takeLast(4).any { it in FI_BACK_V }
        }
        return true
    }

    fun restoreGradationFi(stem: String): List<Pair<String, Boolean>> {
        val cands = mutableListOf(stem to false)
        val seen = hashSetOf(stem)
        fun add(s: String, grad: Boolean = true) {
            if (s.length >= 2 && seen.add(s)) cands += s to grad
        }
        val bases = mutableListOf(stem)
        if (stem.length >= 3 && stem.endsWith("i")) {
            val b0 = stem.dropLast(1)
            bases += listOf(b0, b0 + "a", b0 + "ä", b0 + "e")
            if (b0.endsWith("o")) bases += b0.dropLast(1) + "a"
            else if (b0.endsWith("ö")) bases += b0.dropLast(1) + "ä"
        }
        for (b in bases) {
            add(b, b != stem)
            addContractedStems(b, ::add)
            addKptGradation(b, ::add)
        }
        return cands
    }

    private fun addContractedStems(b: String, add: (String, Boolean) -> Unit) {
        if (b.length < 4) return
        val last = b[b.length - 1]
        if (last == b[b.length - 2] && last in FI_VOWELS) {
            add(b.dropLast(1), true)
            add(b.dropLast(1) + "s", true)
        }
        if (b.endsWith("se") || b.endsWith("si")) add(b.dropLast(2) + "nen", true)
        if (b.endsWith("s")) add(b.dropLast(1) + "nen", true)
        if (b.endsWith("de") || b.endsWith("te")) add(b.dropLast(2) + "si", true)
        if (b.endsWith("kse")) add(b.dropLast(3) + "s", true)
    }

    private fun addKptGradation(b: String, add: (String, Boolean) -> Unit) {
        if (b.isEmpty() || b.last() !in FI_VOWELS) return
        val vLen = if (b.length >= 2 && b[b.length - 2] in FI_VOWELS) 2 else 1
        val pre = b.dropLast(vLen)
        val tailV = b.takeLast(vLen)
        if (
            pre.isNotEmpty() &&
                pre.last() in KPT_SET &&
                (pre.length == 1 || pre[pre.length - 2] != pre.last())
        ) {
            add(pre + pre.last() + tailV, true)
        }
        for ((wk, st) in ASSIM_CLUSTERS) {
            if (pre.endsWith(wk)) add(pre.dropLast(2) + st + tailV, true)
        }
        if (pre.endsWith("v")) add(pre.dropLast(1) + "p" + tailV, true)
        if (pre.endsWith("d")) add(pre.dropLast(1) + "t" + tailV, true)
        if (b.endsWith("lje")) add(b.dropLast(3) + "lki", true)
        if (b.endsWith("rje")) add(b.dropLast(3) + "rki", true)
        if (pre.isNotEmpty() && pre.last() in ZERO_K_PREV) add(pre + "k" + tailV, true)
        if (tailV.length == 2 && tailV[0] == tailV[1]) {
            for ((st, wk) in REV_GEMINATES) {
                if (pre.endsWith(st)) {
                    add(pre.dropLast(2) + wk + tailV[0], true)
                    add(pre.dropLast(2) + wk + tailV[0] + "s", true)
                }
            }
        }
    }

    fun humanFiFeats(feats: String): FiFeatResult {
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
        return FiFeatResult(f, cards, lbl)
    }

    private fun applyVerbFeats(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("INTERR" in parts || "Q" in parts) {
            f["q"] = "yes"
            cards += "fi:s:poss_clitic"
        }
        if ("PASS" in parts) {
            f["voice"] = "pass"
            cards += "fi:v:pass_puhekieli"
        }
        when {
            "COND" in parts -> {
                f["mood"] = "cond"
                cards += "fi:v:cond_pot_imp"
            }
            "POT" in parts -> {
                f["mood"] = "pot"
                cards += "fi:v:cond_pot_imp"
            }
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "fi:v:cond_pot_imp"
            }
        }
        when {
            "PST" in parts -> {
                f["tense"] = "past"
                cards += if ("V.PTCP" in parts) "fi:v:inf_ptcp" else "fi:v:pres_past"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "fi:v:pres_past"
            }
            "NFIN" in parts || "V.PTCP" in parts -> cards += "fi:v:inf_ptcp"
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
            val fn = foldFi(t.raw)
            val nextTok = wToks.getOrNull(i + 1)
            val nextPrim = nextTok?.primary
            if (fn in FI_NEG_AUX) {
                val nxt =
                    if (nextTok != null && (nextPrim?.pos == "verb" || nextPrim?.pos == "aux")) {
                        nextTok.raw
                    } else ""
                out +=
                    ClauseBracket(
                        type = "negative_auxiliary",
                        shortLabel = "ei + stem",
                        label = "Conjugated negative verb (en/et/ei + connegative)",
                        surface = "${t.raw} $nxt".trim(),
                        explanation =
                            "Finnish conjugates 'not' as an auxiliary verb while the main verb takes its bare connegative or -nut/-neet stem.",
                    )
            }
            if (
                p.features["q"] == "yes" ||
                    (fn.length >= 5 &&
                        (fn.endsWith("ko") || fn.endsWith("kö")) &&
                        fn !in KO_NOT_Q_WORDS)
            ) {
                out +=
                    ClauseBracket(
                        type = "question_enclitic",
                        shortLabel = "-ko/-kö",
                        label = "Harmonic question enclitic (-ko/-kö)",
                        surface = t.raw,
                        explanation =
                            "Yes/no question enclitic attached to the fronted questioned word.",
                    )
            }
            if (
                fn in ADESSIVE_POSS_PRONS &&
                    nextTok != null &&
                    (nextPrim?.lemma == "olla" || nextPrim?.lemma == "ei")
            ) {
                out +=
                    ClauseBracket(
                        type = "adessive_possession",
                        shortLabel = "-lla + on",
                        label = "Adessive possession (Minulla on… = I have)",
                        surface = "${t.raw} ${nextTok.raw}",
                        explanation =
                            "Finnish has no verb 'to have' — the owner takes adessive -lla/-llä before 3sg on / ei ole.",
                    )
            }
            if (
                fn == "me" &&
                    nextTok != null &&
                    (nextPrim?.features?.get("voice") == "pass" ||
                        foldFi(nextTok.raw).let {
                            it.endsWith("aan") || it.endsWith("ään") || it.endsWith("tiin")
                        })
            ) {
                out +=
                    ClauseBracket(
                        type = "puhekieli_1pl_passive",
                        shortLabel = "me + pass.",
                        label = "Spoken puhekieli 'me + passive' for 'we'",
                        surface = "${t.raw} ${nextTok.raw}",
                        explanation =
                            "Everyday spoken Finnish replaces 1pl -mme with me + impersonal passive (me mennään!).",
                    )
            }
        }
        return out
    }
}
