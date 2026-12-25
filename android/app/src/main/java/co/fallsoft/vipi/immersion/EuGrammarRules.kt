package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class EuPolypersonalSpec(
    val lemma: String,
    val gloss: String,
    val systemTag: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class EuSynthVerbSpec(
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
)

internal data class EuClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class EuCaseSuffixRule(
    val suffix: String,
    val label: String,
    val features: Map<String, String>,
    val cardId: String,
)

/**
 * Static Basque / Euskara (`eu`) ergative-absolutive case suffixes, postposed `-a/-ak` article,
 * 4-way polypersonal auxiliaries, synthetic verbs, and construction detectors.
 */
internal object EuGrammarRules {
    const val EU_ATTRIBUTION = "Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"

    val TOKEN_RE_EU =
        Regex(
            """[A-Za-zÑñÜü]++(?:-[A-Za-zÑñÜü]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zÑñÜü]""")
    val EU_WORD_RE = Regex("""^[a-zñü]++$""")

    val EU_POLYPERSONAL_AUX: Map<String, EuPolypersonalSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                naiz|izan|I am (Nor: 1sg)|Nor|aux=Nor,nor=1sg,tense=pres|eu:aux:NOR_izan
                haiz|izan|you are (intimate 2sg)|Nor|aux=Nor,nor=2sg.fam,tense=pres|eu:aux:NOR_izan
                da|izan|is (Nor: 3sg)|Nor|aux=Nor,nor=3sg,tense=pres|eu:aux:NOR_izan
                gara|izan|we are (Nor: 1pl)|Nor|aux=Nor,nor=1pl,tense=pres|eu:aux:NOR_izan
                zara|izan|you are (Nor: 2sg)|Nor|aux=Nor,nor=2sg,tense=pres|eu:aux:NOR_izan
                zarete|izan|you all are (Nor: 2pl)|Nor|aux=Nor,nor=2pl,tense=pres|eu:aux:NOR_izan
                dira|izan|they are (Nor: 3pl)|Nor|aux=Nor,nor=3pl,tense=pres|eu:aux:NOR_izan
                nintzen|izan|I was (Nor: 1sg)|Nor|aux=Nor,nor=1sg,tense=past|eu:aux:NOR_izan
                zen|izan|was (Nor: 3sg)|Nor|aux=Nor,nor=3sg,tense=past|eu:aux:NOR_izan
                ginen|izan|we were (Nor: 1pl)|Nor|aux=Nor,nor=1pl,tense=past|eu:aux:NOR_izan
                zinen|izan|you were (Nor: 2sg)|Nor|aux=Nor,nor=2sg,tense=past|eu:aux:NOR_izan
                ziren|izan|they were (Nor: 3pl)|Nor|aux=Nor,nor=3pl,tense=past|eu:aux:NOR_izan
                dela|izan|that is (-ela)|Nor|aux=Nor,nor=3sg,subord=that|eu:conj:subord
                direla|izan|that they are (-ela)|Nor|aux=Nor,nor=3pl,subord=that|eu:conj:subord
                dagoen|egon|where/that is (-en)|Nor|aux=Nor,nor=3sg,subord=rel|eu:conj:subord
                zait|izan|to me (3sg→1sg)|Nor-Nori|aux=Nor-Nori,nor=3sg,nori=1sg|eu:aux:NORI
                zaizu|izan|to you (3sg→2sg)|Nor-Nori|aux=Nor-Nori,nor=3sg,nori=2sg|eu:aux:NORI
                zaio|izan|to him/her (3sg→3sg)|Nor-Nori|aux=Nor-Nori,nor=3sg,nori=3sg|eu:aux:NORI
                zaigu|izan|to us (3sg→1pl)|Nor-Nori|aux=Nor-Nori,nor=3sg,nori=1pl|eu:aux:NORI
                zaie|izan|to them (3sg→3pl)|Nor-Nori|aux=Nor-Nori,nor=3sg,nori=3pl|eu:aux:NORI
                zaizkit|izan|they to me (3pl→1sg)|Nor-Nori|aux=Nor-Nori,nor=3pl,nori=1sg|eu:aux:NORI
                zaizkizu|izan|they to you (3pl→2sg)|Nor-Nori|aux=Nor-Nori,nor=3pl,nori=2sg|eu:aux:NORI
                dut|ukan|I [do] it (Nork=1sg, Nor=3sg)|Nor-Nork|aux=Nor-Nork,nork=1sg,nor=3sg|eu:aux:NOR_NORK
                duzu|ukan|you [do] it (Nork=2sg, Nor=3sg)|Nor-Nork|aux=Nor-Nork,nork=2sg,nor=3sg|eu:aux:NOR_NORK
                du|ukan|s/he [does] it (Nork=3sg, Nor=3sg)|Nor-Nork|aux=Nor-Nork,nork=3sg,nor=3sg|eu:aux:NOR_NORK
                dugu|ukan|we [do] it (Nork=1pl, Nor=3sg)|Nor-Nork|aux=Nor-Nork,nork=1pl,nor=3sg|eu:aux:NOR_NORK
                duzue|ukan|you pl. [do] it (Nork=2pl, Nor=3sg)|Nor-Nork|aux=Nor-Nork,nork=2pl,nor=3sg|eu:aux:NOR_NORK
                dute|ukan|they [do] it (Nork=3pl, Nor=3sg)|Nor-Nork|aux=Nor-Nork,nork=3pl,nor=3sg|eu:aux:NOR_NORK
                ditut|ukan|I [do] them (Nork=1sg, Nor=3pl)|Nor-Nork|aux=Nor-Nork,nork=1sg,nor=3pl|eu:aux:NOR_NORK
                dituzu|ukan|you [do] them (Nork=2sg, Nor=3pl)|Nor-Nork|aux=Nor-Nork,nork=2sg,nor=3pl|eu:aux:NOR_NORK
                ditu|ukan|s/he [does] them (Nork=3sg, Nor=3pl)|Nor-Nork|aux=Nor-Nork,nork=3sg,nor=3pl|eu:aux:NOR_NORK
                ditugu|ukan|we [do] them (Nork=1pl, Nor=3pl)|Nor-Nork|aux=Nor-Nork,nork=1pl,nor=3pl|eu:aux:NOR_NORK
                dituzte|ukan|they [do] them (Nork=3pl, Nor=3pl)|Nor-Nork|aux=Nor-Nork,nork=3pl,nor=3pl|eu:aux:NOR_NORK
                zaitut|ukan|I [verb] you! (Nork=1sg, Nor=2sg)|Nor-Nork|aux=Nor-Nork,nork=1sg,nor=2sg|eu:aux:NOR_NORK
                nauzu|ukan|you [verb] me! (Nork=2sg, Nor=1sg)|Nor-Nork|aux=Nor-Nork,nork=2sg,nor=1sg|eu:aux:NOR_NORK
                nau|ukan|s/he [verbs] me (Nork=3sg, Nor=1sg)|Nor-Nork|aux=Nor-Nork,nork=3sg,nor=1sg|eu:aux:NOR_NORK
                gaitu|ukan|s/he [verbs] us (Nork=3sg, Nor=1pl)|Nor-Nork|aux=Nor-Nork,nork=3sg,nor=1pl|eu:aux:NOR_NORK
                nuen|ukan|I [did] it (past)|Nor-Nork|aux=Nor-Nork,nork=1sg,nor=3sg,tense=past|eu:aux:NOR_NORK
                zenuen|ukan|you [did] it (past)|Nor-Nork|aux=Nor-Nork,nork=2sg,nor=3sg,tense=past|eu:aux:NOR_NORK
                zuen|ukan|s/he [did] it (past)|Nor-Nork|aux=Nor-Nork,nork=3sg,nor=3sg,tense=past|eu:aux:NOR_NORK
                genuen|ukan|we [did] it (past)|Nor-Nork|aux=Nor-Nork,nork=1pl,nor=3sg,tense=past|eu:aux:NOR_NORK
                zuten|ukan|they [did] it (past)|Nor-Nork|aux=Nor-Nork,nork=3pl,nor=3sg,tense=past|eu:aux:NOR_NORK
                nituen|ukan|I [did] them (past)|Nor-Nork|aux=Nor-Nork,nork=1sg,nor=3pl,tense=past|eu:aux:NOR_NORK
                zituen|ukan|s/he [did] them (past)|Nor-Nork|aux=Nor-Nork,nork=3sg,nor=3pl,tense=past|eu:aux:NOR_NORK
                zituzten|ukan|they [did] them (past)|Nor-Nork|aux=Nor-Nork,nork=3pl,nor=3pl,tense=past|eu:aux:NOR_NORK
                duen|ukan|which s/he has (-en)|Nor-Nork|aux=Nor-Nork,nork=3sg,nor=3sg,subord=rel|eu:conj:subord
                dituen|ukan|which s/he has (pl. -en)|Nor-Nork|aux=Nor-Nork,nork=3sg,nor=3pl,subord=rel|eu:conj:subord
                dezake|ukan|s/he can [do] it (pot.)|Nor-Nork|aux=Nor-Nork,nork=3sg,nor=3sg,mood=pot|eu:aux:NOR_NORK
                dezaket|ukan|I can [do] it (pot.)|Nor-Nork|aux=Nor-Nork,nork=1sg,nor=3sg,mood=pot|eu:aux:NOR_NORK
                daiteke|izan|can be (Nor pot.)|Nor|aux=Nor,nor=3sg,mood=pot|eu:aux:NOR_izan
                zaitez|izan|be! (2sg Nor imp.)|Nor|aux=Nor,nor=2sg,mood=imp|eu:aux:NOR_izan
                zizkion|ukan|s/he-them-to_him (past)|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=3sg,nori=3sg,nor=3pl,tense=past|eu:aux:NORI
                diot|ukan|I-it-to_him/her|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=1sg,nori=3sg,nor=3sg|eu:aux:NORI
                diozu|ukan|you-it-to_him/her|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=2sg,nori=3sg,nor=3sg|eu:aux:NORI
                dio|ukan|s/he-it-to_him/her|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=3sg,nori=3sg,nor=3sg|eu:aux:NORI
                diogu|ukan|we-it-to_him/her|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=1pl,nori=3sg,nor=3sg|eu:aux:NORI
                dizut|ukan|I-it-to_you|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=1sg,nori=2sg,nor=3sg|eu:aux:NORI
                dizugu|ukan|we-it-to_you|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=1pl,nori=2sg,nor=3sg|eu:aux:NORI
                didazu|ukan|you-it-to_me|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=2sg,nori=1sg,nor=3sg|eu:aux:NORI
                dit|ukan|s/he-it-to_me|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=3sg,nori=1sg,nor=3sg|eu:aux:NORI
                digu|ukan|s/he-it-to_us|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=3sg,nori=1pl,nor=3sg|eu:aux:NORI
                dizkiot|ukan|I-them-to_him/her|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=1sg,nori=3sg,nor=3pl|eu:aux:NORI
                dizkizut|ukan|I-them-to_you|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=1sg,nori=2sg,nor=3pl|eu:aux:NORI
                nizun|ukan|I-it-to_you (past)|Nor-Nori-Nork|aux=Nor-Nori-Nork,nork=1sg,nori=2sg,nor=3sg,tense=past|eu:aux:NORI
                """
            )
            .associate {
                it[0] to
                    EuPolypersonalSpec(
                        lemma = it[1],
                        gloss = it[2],
                        systemTag = it[3],
                        features = V2GrammarPackEngine.parseFeatMap(it[4]),
                        cardId = it[5],
                    )
            }

    val EU_SYNTHETIC_VERBS: Map<String, EuSynthVerbSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                nago|egon|I am / stay|per=1,num=sg
                zaude|egon|you are / stay|per=2,num=sg
                dago|egon|is / there is|per=3,num=sg
                gaude|egon|we are / stay|per=1,num=pl
                daude|egon|they are / stay|per=3,num=pl
                zegoen|egon|was / stayed|per=3,num=sg,tense=past
                noa|joan|I am going|per=1,num=sg
                zoaz|joan|you are going|per=2,num=sg
                doa|joan|is going|per=3,num=sg
                goaz|joan|we are going|per=1,num=pl
                doaz|joan|they are going|per=3,num=pl
                nator|etorri|I am coming|per=1,num=sg
                zatoz|etorri|you are coming|per=2,num=sg
                dator|etorri|is coming|per=3,num=sg
                gatoz|etorri|we are coming|per=1,num=pl
                datoz|etorri|they are coming|per=3,num=pl
                dakit|jakin|I know|per=1,num=sg,nork=1sg
                dakizu|jakin|you know|per=2,num=sg,nork=2sg
                daki|jakin|s/he knows|per=3,num=sg,nork=3sg
                dakigu|jakin|we know|per=1,num=pl,nork=1sg
                nekien|jakin|I knew (synthetic past)|per=1,num=sg,nork=1sg,tense=past
                zekien|jakin|s/he knew (synthetic past)|per=3,num=sg,nork=3sg,tense=past
                daukat|eduki|I have|per=1,num=sg,nork=1sg
                daukazu|eduki|you have|per=2,num=sg,nork=2sg
                dauka|eduki|s/he has|per=3,num=sg,nork=3sg
                daukagu|eduki|we have|per=1,num=pl,nork=1pl
                dauzkat|eduki|I have them|per=1,num=sg,nork=1sg,nor=3pl
                nabil|ibili|I walk / am busy|per=1,num=sg
                dabil|ibili|walks / goes about|per=3,num=sg
                """
            )
            .associate {
                it[0] to EuSynthVerbSpec(it[1], it[2], V2GrammarPackEngine.parseFeatMap(it[3]))
            }

    val CLOSED_EXACT_EU: Map<String, EuClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ni|pron|ni|I (Abs. Nor)|case=abs,per=1,num=sg|eu:pron:core,eu:case:ABS
                nik|pron|ni|I (Erg. Nork -k!)|case=erg,per=1,num=sg|eu:pron:core,eu:case:ERG
                niri|pron|ni|to me (Dat. Nori)|case=dat,per=1,num=sg|eu:pron:core,eu:case:DAT
                nire|det|ni|my (Gen.)|case=gen,per=1,num=sg|eu:pron:core,eu:case:GEN_POSS
                nirekin|pron|ni|with me|case=com,per=1,num=sg|eu:pron:core,eu:case:COM_INS
                niretzat|pron|ni|for me|case=ben,per=1,num=sg|eu:pron:core,eu:case:COM_INS
                zu|pron|zu|you (sg. Abs. Nor)|case=abs,per=2,num=sg|eu:pron:core,eu:case:ABS
                zuk|pron|zu|you (sg. Erg. Nork -k!)|case=erg,per=2,num=sg|eu:pron:core,eu:case:ERG
                zuri|pron|zu|to you (Dat. Nori)|case=dat,per=2,num=sg|eu:pron:core,eu:case:DAT
                zure|det|zu|your (Gen.)|case=gen,per=2,num=sg|eu:pron:core,eu:case:GEN_POSS
                zurekin|pron|zu|with you|case=com,per=2,num=sg|eu:pron:core,eu:case:COM_INS
                zuretzat|pron|zu|for you|case=ben,per=2,num=sg|eu:pron:core,eu:case:COM_INS
                hi|pron|hi|you (intimate Abs.)|case=abs,per=2,num=sg|eu:pron:core
                hik|pron|hi|you (intimate Erg. -k)|case=erg,per=2,num=sg|eu:pron:core,eu:case:ERG
                bera|pron|bera|he / she (Abs.)|case=abs,per=3,num=sg|eu:pron:core
                berak|pron|bera|he / she (Erg. -k)|case=erg,per=3,num=sg|eu:pron:core,eu:case:ERG
                hura|pron|hura|he / she / it / that|case=abs,per=3,num=sg|eu:pron:core
                hark|pron|hura|s/he / that (Erg. -k!)|case=erg,per=3,num=sg|eu:pron:core,eu:case:ERG
                bere|det|bera|his / her / its own|case=gen,per=3,num=sg|eu:pron:core,eu:case:GEN_POSS
                gu|pron|gu|we (Abs. Nor)|case=abs,per=1,num=pl|eu:pron:core,eu:case:ABS
                guk|pron|gu|we (Erg. Nork -k!)|case=erg,per=1,num=pl|eu:pron:core,eu:case:ERG
                guri|pron|gu|to us (Dat.)|case=dat,per=1,num=pl|eu:pron:core,eu:case:DAT
                gure|det|gu|our (Gen.)|case=gen,per=1,num=pl|eu:pron:core,eu:case:GEN_POSS
                zuek|pron|zuek|you all (pl. Abs./Erg.)|per=2,num=pl|eu:pron:core
                haiek|pron|haiek|they / those|per=3,num=pl|eu:pron:core
                hau|det|hau|this (Abs.)|case=abs,num=sg|eu:det:postposed_a
                hori|det|hori|that (near you)|case=abs,num=sg|eu:det:postposed_a
                horregatik|adv|hori|because of that|case=caus|eu:case:COM_INS
                honen|det|hau|of this|case=gen,num=sg|eu:case:GEN_POSS
                zer|pron|zer|what?|q=wh|eu:pron:core
                nor|pron|nor|who? (Abs.)|q=wh,case=abs|eu:pron:core
                nork|pron|nor|who? (Erg. -k!)|q=wh,case=erg|eu:pron:core,eu:case:ERG
                nori|pron|nor|to whom? (Dat.)|q=wh,case=dat|eu:pron:core,eu:case:DAT
                non|adv|non|where?|q=wh,case=ines|eu:pron:core,eu:case:INES_N
                nora|adv|nora|where to?|q=wh,case=all|eu:pron:core,eu:case:ALL_RA
                noiz|adv|noiz|when?|q=wh|eu:pron:core
                nola|adv|nola|how?|q=wh|eu:pron:core
                zergatik|adv|zergatik|why?|q=wh|eu:pron:core
                zenbat|det|zenbat|how much/many?|q=wh|eu:pron:core
                ez|part|ez|no / not|polarity=neg|eu:neg:ez_ba
                bai|intj|bai|yes||eu:pos:adj_adv
                al|part|al|yes/no Q? (pre-aux)|q=yes|eu:part:modal_q
                omen|part|omen|reportedly (evid.)|evid=hearsay|eu:part:modal_q
                ote|part|ote|I wonder if…|q=wonder|eu:part:modal_q
                ba|part|ba|well / indeed||eu:neg:ez_ba
                bat|det|bat|a / an / one (postposed!)|def=indef|eu:det:postposed_a
                bi|num|bi|two (2)||eu:pos:noun
                hiru|num|hiru|three (3)||eu:pos:noun
                lau|num|lau|four (4)||eu:pos:noun
                bost|num|bost|five (5)||eu:pos:noun
                hamar|num|hamar|ten (10)||eu:pos:noun
                asko|adv|asko|much / many / a lot||eu:pos:adj_adv
                oso|adv|oso|very||eu:pos:adj_adv
                ondo|adv|ondo|well / good||eu:pos:adj_adv
                ongi|adv|ongi|well / good||eu:pos:adj_adv
                gaur|adv|gaur|today||eu:pos:adj_adv
                bihar|adv|bihar|tomorrow||eu:pos:adj_adv
                orain|adv|orain|now||eu:pos:adj_adv
                gero|adv|gero|later / then||eu:pos:adj_adv
                garaiz|adv|garaiz|on time|case=ins|eu:case:COM_INS
                eta|conj|eta|and||eu:conj:subord
                baina|conj|baina|but||eu:conj:subord
                edo|conj|edo|or||eu:conj:subord
                ala|conj|ala|or (in questions)||eu:conj:subord
                arte|prep|arte|until||eu:pos:adj_adv
                nahi|noun|nahi|want / desire|modal=want|eu:asp:periphrastic
                behar|noun|behar|need / must|modal=must|eu:asp:periphrastic
                ari|part|ari|progressive (busy doing)|aspect=prog|eu:asp:periphrastic
                maite|adj|maite|beloved / love||eu:pos:adj_adv
                uste|noun|uste|opinion / think||eu:pos:noun
                hitz|noun|hitz|word (hitz egin = speak)||eu:pos:noun
                kaixo|intj|kaixo|hello! / hi!||eu:pos:adj_adv
                aupa|intj|aupa|hey! / cheers!||eu:pos:adj_adv
                agur|intj|agur|goodbye!||eu:pos:adj_adv
                lasai|adj|lasai|calm / relax / no worries!||eu:pos:adj_adv
                mesedez|intj|mesedez|please|case=ins|eu:case:COM_INS
                gabon|intj|gabon|good evening / good night!||eu:pos:adj_adv
                dena|pron|dena|everything / all|def=def|eu:det:postposed_a
                gehiago|adv|gehiago|more (-ago)|deg=comp|eu:pos:adj_adv
                gehiegi|adv|gehiegi|too much / too many (-egi)|deg=exc|eu:pos:adj_adv
                besterik|pron|beste|anything else (part.)|case=part|eu:case:PART_RIK
                pixka|noun|pixka|a little bit (pixka bat)||eu:pos:noun
                jator|adj|jator|genuinely nice / cool||eu:pos:adj_adv
                jatorra|adj|jator|genuinely nice / cool (def.)|def=def|eu:pos:adj_adv,eu:det:postposed_a
                baino|conj|baino|than · but rather||eu:conj:subord
                """
            )
            .associate {
                it[0] to
                    EuClosedSpec(
                        pos = it[1],
                        lemma = it[2],
                        gloss = it[3],
                        features = V2GrammarPackEngine.parseFeatMap(it[4]),
                        cardIds = it[5].split(',').filter(String::isNotEmpty),
                    )
            }

    val EU_CASE_SUFFIXES: List<EuCaseSuffixRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                arengatik|because of the|case=caus,def=def,num=sg|eu:case:COM_INS
                engatik|because of|case=caus|eu:case:COM_INS
                gatik|because of|case=caus|eu:case:COM_INS
                arentzat|for the (sg.)|case=ben,def=def,num=sg|eu:case:COM_INS
                entzat|for the (pl.)|case=ben,def=def,num=pl|eu:case:COM_INS
                arekin|with the (sg.)|case=com,def=def,num=sg|eu:case:COM_INS
                ekin|with|case=com,def=def|eu:case:COM_INS
                etatik|from the (pl.)|case=abl,def=def,num=pl|eu:case:ABL_TIK
                etara|to the (pl.)|case=all,def=def,num=pl|eu:case:ALL_RA
                etako|of/in the (pl.)|case=loc_gen,def=def,num=pl|eu:case:LOC_GEN_KO
                etan|in the (pl.)|case=ines,def=def,num=pl|eu:case:INES_N
                etik|from (abl.)|case=abl,def=def,num=sg|eu:case:ABL_TIK
                tik|from (abl.)|case=abl|eu:case:ABL_TIK
                aren|of the (gen.sg.)|case=gen,def=def,num=sg|eu:case:GEN_POSS
                ren|of (gen.)|case=gen|eu:case:GEN_POSS
                ari|to the (dat.sg.)|case=dat,def=def,num=sg|eu:case:DAT
                ei|to the (dat.pl.)|case=dat,def=def,num=pl|eu:case:DAT
                ri|to (dat.)|case=dat|eu:case:DAT
                ean|in the (ines.sg.)|case=ines,def=def,num=sg|eu:case:INES_N
                an|in the (ines.sg.)|case=ines,def=def,num=sg|eu:case:INES_N
                era|to the (all.sg.)|case=all,def=def,num=sg|eu:case:ALL_RA
                ra|to (all.)|case=all|eu:case:ALL_RA
                eko|of/from (loc-gen.)|case=loc_gen|eu:case:LOC_GEN_KO
                ko|of/from (loc-gen.)|case=loc_gen|eu:case:LOC_GEN_KO
                rik|any (partitive)|case=part,def=indef|eu:case:PART_RIK
                ik|any (partitive)|case=part,def=indef|eu:case:PART_RIK
                ek|the ~s (erg.pl.!)|case=erg,def=def,num=pl|eu:case:ERG
                ak|the (erg.sg. / abs.pl.)|case=erg_or_pl,def=def|eu:case:ERG
                az|by/about the (ins.)|case=ins,def=def,num=sg|eu:case:COM_INS
                ez|by/in (ins.)|case=ins|eu:case:COM_INS
                z|by/in (ins.)|case=ins|eu:case:COM_INS
                k|ergative (-k!)|case=erg|eu:case:ERG
                n|in (ines.)|case=ines|eu:case:INES_N
                a|the (def.sg.)|case=abs,def=def,num=sg|eu:det:postposed_a
                """
            )
            .map {
                EuCaseSuffixRule(
                    suffix = it[0],
                    label = it[1],
                    features = V2GrammarPackEngine.parseFeatMap(it[2]),
                    cardId = it[3],
                )
            }

    private val AUX_SYS_SET: Set<String> = setOf("Nor", "Nor-Nori", "Nor-Nork", "Nor-Nori-Nork")

    fun foldEu(s: String): String = s.lowercase(Locale.ROOT).trim()

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val raw = tokens[wi].raw
            val norm = foldEu(raw)
            val p = tokens[wi].primary
            val feats = p?.features.orEmpty()
            val lem = p?.lemma.orEmpty()
            if (feats["case"] == "erg") {
                out +=
                    ClauseBracket(
                        type = "ergative_agent_eu",
                        shortLabel = "ergative -k",
                        label = "Basque ergative agent Nork ($raw)",
                        surface = raw,
                        explanation =
                            "Transitive agent “$raw” carries Basque ergative case (-k / -ak / -ek).",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            if (feats["def"] == "def" && (p?.pos == "noun" || p?.pos == "adj")) {
                out +=
                    ClauseBracket(
                        type = "postposed_article_eu",
                        shortLabel = "def. -a/-ak",
                        label = "Postposed definite article ($raw)",
                        surface = raw,
                        explanation =
                            "Phrase-final Basque definite article attached onto “$lem” → “$raw”.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            val sysT = feats["aux"]
            if (sysT != null && sysT in AUX_SYS_SET) {
                out +=
                    ClauseBracket(
                        type = "polypersonal_aux_eu",
                        shortLabel = sysT,
                        label = "Polypersonal $sysT auxiliary ($raw)",
                        surface = raw,
                        explanation = p?.extraNote?.ifEmpty { null } ?: "$sysT auxiliary $raw.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            if (norm == "ez" && k + 1 < wordIdxs.size) {
                val wj = wordIdxs[k + 1]
                val pos2 = tokens[wj].primary?.pos
                if (pos2 == "aux" || pos2 == "verb") {
                    val r2 = tokens[wj].raw
                    out +=
                        ClauseBracket(
                            type = "neg_aux_fronting_eu",
                            shortLabel = "ez + $r2",
                            label = "Negative auxiliary fronting ($raw $r2)",
                            surface = "$raw $r2",
                            explanation =
                                "Basque negator ez pulls the finite auxiliary/synthetic verb forward ahead of the main participle!",
                            startIdx = wi,
                            endIdx = wj,
                        )
                }
            }
            if (feats["case"] == "part") {
                out +=
                    ClauseBracket(
                        type = "partitive_rik_eu",
                        shortLabel = "partitive -(r)ik",
                        label = "Indeterminate partitive -(r)ik ($raw)",
                        surface = raw,
                        explanation =
                            "Partitive -(r)ik on “$lem” marks ‘any / no’ in negatives, questions, and thanks.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
        }
        return out
    }
}
