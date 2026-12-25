package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class IsClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class IsUmlautSpec(
    val lemma: String,
    val pos: String,
    val label: String,
)

internal data class IsFusedThuSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val brk: String,
    val features: Map<String, String>,
)

internal data class IsDefSuffixRule(
    val suffix: String,
    val label: String,
    val features: Map<String, String>,
)

internal data class IsPrepSpec(
    val gov: String,
    val gloss: String,
)

internal data class IsFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object IsGrammarRules {
    const val IS_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Icelandic-Modern (CC BY-SA 4.0) · FrequencyWords (MIT)"

    val TOKEN_RE_IS =
        Regex(
            """[A-Za-zÁÐÉÍÓÚÝÞÆÖáðéíóúýþæö]++(?:-[A-Za-zÁÐÉÍÓÚÝÞÆÖáðéíóúýþæö]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zÁÐÉÍÓÚÝÞÆÖáðéíóúýþæö]""")

    val IS_DAT_SUBJ_PRONS: Set<String> =
        setOf("mér", "þér", "honum", "henni", "því", "okkur", "ykkur", "þeim")

    val IS_ACC_SUBJ_PRONS: Set<String> =
        setOf("mig", "þig", "hann", "hana", "það", "okkur", "ykkur", "þá", "þær", "þau")

    val IS_DAT_QUIRKY_VERBS: Set<String> =
        setOf(
            "finnst",
            "fannst",
            "finnist",
            "þykir",
            "þótti",
            "líkar",
            "líkaði",
            "leiðist",
            "leiddist",
            "líður",
            "leið",
            "dettur",
            "datt",
            "tekst",
            "tókst",
            "bregður",
            "sýnist",
            "virðist",
        )

    val IS_ACC_QUIRKY_VERBS: Set<String> =
        setOf(
            "langar",
            "langaði",
            "vantar",
            "vantaði",
            "dreymir",
            "dreymdi",
            "syfjar",
            "svimar",
            "kitlar",
            "verkjar",
        )

    val IS_U_UMLAUT_MAP: Map<String, IsUmlautSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                börn|barn|noun|nom/acc.pl (u-umlaut a→ö)
                börnin|barn|noun|nom/acc.pl def. (u-umlaut a→ö)
                börnum|barn|noun|dat.pl (u-umlaut a→ö)
                börnunum|barn|noun|dat.pl def. (u-umlaut a→ö)
                lönd|land|noun|nom/acc.pl (u-umlaut a→ö)
                löndin|land|noun|nom/acc.pl def. (u-umlaut a→ö)
                löndum|land|noun|dat.pl (u-umlaut a→ö)
                löndunum|land|noun|dat.pl def. (u-umlaut a→ö)
                dögum|dagur|noun|dat.pl (u-umlaut a→ö)
                dögunum|dagur|noun|dat.pl def. (u-umlaut a→ö)
                mönnum|maður|noun|dat.pl (u-umlaut a→ö)
                mönnunum|maður|noun|dat.pl def. (u-umlaut a→ö)
                sögu|saga|noun|acc/dat/gen.sg (u-umlaut a→ö)
                söguna|saga|noun|acc.sg def. (u-umlaut a→ö)
                sögunni|saga|noun|dat.sg def. (u-umlaut a→ö)
                götu|gata|noun|acc/dat/gen.sg (u-umlaut a→ö)
                götunni|gata|noun|dat.sg def. (u-umlaut a→ö)
                tölum|tala|verb|1pl pres (u-umlaut a→ö)
                köllum|kalla|verb|1pl pres (u-umlaut a→ö)
                förum|fara|verb|1pl pres (u-umlaut a→ö)
                höfum|hafa|verb|1pl pres (u-umlaut a→ö)
                tökum|taka|verb|1pl pres (u-umlaut a→ö)
                öllum|allur|det|dat.pl (u-umlaut a→ö)
                öll|allur|det|n.pl / f.sg (u-umlaut a→ö)
                öðrum|annar|det|dat.pl (u-umlaut a→ö)
                """
            )
            .associate { p -> p[0] to IsUmlautSpec(p[1], p[2], p[3]) }

    val IS_I_UMLAUT_MAP: Map<String, IsUmlautSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                fer|fara|verb|1/3sg pres (i-umlaut a→e)
                ferð|fara|verb|2sg pres (i-umlaut a→e)
                tek|taka|verb|1sg pres (i-umlaut a→e)
                tekur|taka|verb|2/3sg pres (i-umlaut a→e)
                kem|koma|verb|1sg pres (i-umlaut o→e)
                kemur|koma|verb|2/3sg pres (i-umlaut o→e)
                færi|fara|verb|past sbjv (i-umlaut ó→æ)
                væri|vera|aux|past sbjv (i-umlaut á→æ)
                gæti|geta|verb|past sbjv (i-umlaut á→æ)
                bækur|bók|noun|nom/acc.pl (i-umlaut ó→æ)
                bækurnar|bók|noun|nom/acc.pl def. (i-umlaut ó→æ)
                fætur|fótur|noun|nom/acc.pl (i-umlaut ó→æ)
                menn|maður|noun|nom/acc.pl (i-umlaut a→e)
                mennirnir|maður|noun|nom.pl def. (i-umlaut a→e)
                stærri|stór|adj|comp. (i-umlaut ó→æ)
                stærstur|stór|adj|sup. (i-umlaut ó→æ)
                lengri|langur|adj|comp. (i-umlaut a→e)
                yngri|ungur|adj|comp. (i-umlaut u→y)
                """
            )
            .associate { p -> p[0] to IsUmlautSpec(p[1], p[2], p[3]) }

    val IS_FUSED_THU: Map<String, IsFusedThuSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ertu|aux|vera|are you?|er + þú|tense=pres,per=2,num=sg,clitic=thu
                segirðu|verb|segja|do you say?|segir + þú|tense=pres,per=2,num=sg,clitic=thu
                kemurðu|verb|koma|are you coming?|kemur + þú|tense=pres,per=2,num=sg,clitic=thu
                ferðu|verb|fara|are you going?|fer + þú|tense=pres,per=2,num=sg,clitic=thu
                veistu|verb|vita|do you know?|veist + þú|tense=pres,per=2,num=sg,clitic=thu
                geturðu|verb|geta|can you?|getur + þú|tense=pres,per=2,num=sg,clitic=thu
                gætirðu|verb|geta|could you?|gætir + þú|mood=subj,per=2,num=sg,clitic=thu
                hefurðu|aux|hafa|have you?|hefur + þú|tense=pres,per=2,num=sg,clitic=thu
                viltu|verb|vilja|do you want?|vilt + þú|tense=pres,per=2,num=sg,clitic=thu
                skilurðu|verb|skilja|do you get it?|skilur + þú|tense=pres,per=2,num=sg,clitic=thu
                komdu|verb|koma|come! (imp.)|kom + þú|mood=imp,per=2,num=sg,clitic=thu
                farðu|verb|fara|go! (imp.)|far + þú|mood=imp,per=2,num=sg,clitic=thu
                segðu|verb|segja|tell! (imp.)|seg + þú|mood=imp,per=2,num=sg,clitic=thu
                bíddu|verb|bíða|wait! (imp.)|bíð + þú|mood=imp,per=2,num=sg,clitic=thu
                hringdu|verb|hringja|call! (imp.)|hring + þú|mood=imp,per=2,num=sg,clitic=thu
                """
            )
            .associate { p ->
                p[0] to
                    IsFusedThuSpec(p[1], p[2], p[3], p[4], V2GrammarPackEngine.parseFeatMap(p[5]))
            }

    val IS_DEF_SUFFIXES: List<IsDefSuffixRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                unum|dat.pl def.|case=dat,num=pl,def=def
                anna|gen.pl def.|case=gen,num=pl,def=def
                inna|gen.pl def.|case=gen,num=pl,def=def
                irnir|m.nom.pl def.|case=nom,num=pl,gen=m,def=def
                arnir|m.nom.pl def.|case=nom,num=pl,gen=m,def=def
                arnar|f.nom/acc.pl def.|case=nom,num=pl,gen=f,def=def
                irnar|f.nom/acc.pl def.|case=nom,num=pl,gen=f,def=def
                urnar|f.nom/acc.pl def.|case=nom,num=pl,gen=f,def=def
                innar|f.gen.sg def.|case=gen,num=sg,gen=f,def=def
                inni|f.dat.sg def.|case=dat,num=sg,gen=f,def=def
                inum|m.dat.sg def.|case=dat,num=sg,gen=m,def=def
                inu|n.dat.sg def.|case=dat,num=sg,gen=n,def=def
                ins|m/n.gen.sg def.|case=gen,num=sg,def=def
                inn|m.nom/acc.sg def.|case=nom,num=sg,gen=m,def=def
                ina|f.acc.sg def.|case=acc,num=sg,gen=f,def=def
                ið|n.nom/acc.sg def.|case=nom,num=sg,gen=n,def=def
                in|f.sg / n.pl def.|case=nom,def=def
                num|dat.sg/pl def.|case=dat,def=def
                nna|gen.pl def.|case=gen,num=pl,def=def
                nir|m.nom.pl def.|case=nom,num=pl,gen=m,def=def
                nar|f.nom/acc.pl def.|case=nom,num=pl,gen=f,def=def
                nn|m.sg def.|num=sg,gen=m,def=def
                nu|n.dat.sg def.|case=dat,num=sg,gen=n,def=def
                ns|gen.sg def.|case=gen,num=sg,def=def
                ð|n.sg def.|num=sg,gen=n,def=def
                """
            )
            .map { p -> IsDefSuffixRule(p[0], p[1], V2GrammarPackEngine.parseFeatMap(p[2])) }

    val IS_PREP_CASES: Map<String, IsPrepSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                í|dat (loc) / acc (motion)|in / into
                á|dat (loc) / acc (motion)|on / onto / at
                til|gen|to / toward
                án|gen|without
                vegna|gen|because of
                milli|gen|between
                frá|dat|from
                með|dat (with) / acc (carrying)|with
                hjá|dat|at (someone’s) / with
                af|dat|off / of
                úr|dat|out of / from
                að|dat|toward / at
                um|acc|about / around / during
                við|acc (by/to) / dat (against)|by / with / at
                fyrir|acc (for/ago) / dat (in front)|for / before
                undir|dat (loc) / acc (mot)|under
                yfir|dat (loc) / acc (mot)|over / across
                gegnum|acc|through
                kringum|acc|around
                """
            )
            .associate { p -> p[0] to IsPrepSpec(p[1], p[2]) }

    val CLOSED_EXACT_IS: Map<String, IsClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                er|aux|vera|am / is|tense=pres,per=3,num=sg|is:tense:PRS
                ert|aux|vera|are (2sg)|tense=pres,per=2,num=sg|is:tense:PRS
                erum|aux|vera|are (1pl)|tense=pres,per=1,num=pl|is:tense:PRS
                eruð|aux|vera|are (2pl)|tense=pres,per=2,num=pl|is:tense:PRS
                eru|aux|vera|are (3pl)|tense=pres,per=3,num=pl|is:tense:PRS
                var|aux|vera|was (1/3sg)|tense=past,per=3,num=sg|is:tense:PST
                varst|aux|vera|were (2sg)|tense=past,per=2,num=sg|is:tense:PST
                vorum|aux|vera|were (1pl)|tense=past,per=1,num=pl|is:tense:PST
                voruð|aux|vera|were (2pl)|tense=past,per=2,num=pl|is:tense:PST
                voru|aux|vera|were (3pl)|tense=past,per=3,num=pl|is:tense:PST
                sé|aux|vera|be (pres. sbjv)|mood=subj,tense=pres|is:mood:SBJV
                sért|aux|vera|be (2sg sbjv)|mood=subj,per=2,num=sg|is:mood:SBJV
                séu|aux|vera|be (3pl sbjv)|mood=subj,per=3,num=pl|is:mood:SBJV
                væri|aux|vera|were / would be (sbjv)|mood=subj,tense=past|is:mood:SBJV,is:phon:i_umlaut
                væru|aux|vera|were (3pl sbjv)|mood=subj,tense=past,num=pl|is:mood:SBJV
                vera|aux|vera|to be|form=inf|is:form:NFIN
                verið|aux|vera|been (supine)|form=supine|is:form:SUP
                hef|aux|hafa|have (1sg)|tense=pres,per=1,num=sg|is:tense:PRS,is:form:SUP
                hefur|aux|hafa|have / has (2/3sg)|tense=pres,per=3,num=sg|is:tense:PRS,is:form:SUP
                höfum|aux|hafa|have (1pl u-umlaut)|tense=pres,per=1,num=pl|is:phon:u_umlaut,is:tense:PRS
                hafa|aux|hafa|have / to have|form=inf|is:form:NFIN
                hafði|aux|hafa|had (1/3sg)|tense=past,per=3,num=sg|is:tense:PST
                höfðu|aux|hafa|had (3pl u-umlaut)|tense=past,per=3,num=pl|is:phon:u_umlaut,is:tense:PST
                mun|aux|munu|will (1/3sg)|tense=pres|is:tense:PRS
                munt|aux|munu|will (2sg)|tense=pres,per=2,num=sg|is:tense:PRS
                munu|aux|munu|will (3pl)|tense=pres,per=3,num=pl|is:tense:PRS
                myndi|aux|munu|would (1/3sg)|mood=subj,tense=past|is:mood:SBJV
                ég|pron|ég|I (nom.)|case=nom,per=1,num=sg|is:pron:core,is:case:NOM
                mig|pron|ég|me (acc.)|case=acc,per=1,num=sg|is:pron:core,is:case:ACC
                mér|pron|ég|to me (dat.)|case=dat,per=1,num=sg|is:pron:core,is:case:DAT
                mín|pron|ég|of me (gen.)|case=gen,per=1,num=sg|is:pron:core,is:case:GEN
                þú|pron|þú|you (nom. sg.)|case=nom,per=2,num=sg|is:pron:core,is:case:NOM
                þig|pron|þú|you (acc. sg.)|case=acc,per=2,num=sg|is:pron:core,is:case:ACC
                þér|pron|þú|to you (dat. sg.)|case=dat,per=2,num=sg|is:pron:core,is:case:DAT
                þín|pron|þú|of you (gen. sg.)|case=gen,per=2,num=sg|is:pron:core,is:case:GEN
                hann|pron|hann|he / him (nom/acc)|case=nom,per=3,num=sg,gen=m|is:pron:core,is:case:NOM
                honum|pron|hann|to him (dat.)|case=dat,per=3,num=sg,gen=m|is:pron:core,is:case:DAT
                hans|pron|hann|his (gen.)|case=gen,per=3,num=sg,gen=m|is:pron:core,is:case:GEN
                hún|pron|hún|she (nom.)|case=nom,per=3,num=sg,gen=f|is:pron:core,is:case:NOM
                hana|pron|hún|her (acc.)|case=acc,per=3,num=sg,gen=f|is:pron:core,is:case:ACC
                henni|pron|hún|to her (dat.)|case=dat,per=3,num=sg,gen=f|is:pron:core,is:case:DAT
                hennar|pron|hún|her / hers (gen.)|case=gen,per=3,num=sg,gen=f|is:pron:core,is:case:GEN
                það|pron|það|it / that (nom/acc)|case=nom,per=3,num=sg,gen=n|is:pron:core,is:case:NOM
                því|pron|það|to it / therefore (dat.)|case=dat,per=3,num=sg,gen=n|is:pron:core,is:case:DAT
                þess|pron|það|of it (gen.)|case=gen,per=3,num=sg,gen=n|is:pron:core,is:case:GEN
                við|pron|ég|we / by (prep.)|per=1,num=pl|is:pron:core
                okkur|pron|ég|us / to us (acc/dat)|case=dat,per=1,num=pl|is:pron:core,is:case:DAT
                okkar|pron|ég|our (gen.)|case=gen,per=1,num=pl|is:pron:core,is:case:GEN
                þið|pron|þú|you all (nom. pl.)|case=nom,per=2,num=pl|is:pron:core,is:case:NOM
                ykkur|pron|þú|you all (acc/dat pl.)|case=dat,per=2,num=pl|is:pron:core,is:case:DAT
                þeir|pron|hann|they (m. nom. pl.)|case=nom,per=3,num=pl,gen=m|is:pron:core
                þær|pron|hún|they (f. nom. pl.)|case=nom,per=3,num=pl,gen=f|is:pron:core
                þau|pron|það|they (n./mixed pl.)|case=nom,per=3,num=pl,gen=n|is:pron:core
                þeim|pron|hann|to them (dat. pl.)|case=dat,per=3,num=pl|is:pron:core,is:case:DAT
                þeirra|pron|hann|their (gen. pl.)|case=gen,per=3,num=pl|is:pron:core,is:case:GEN
                sig|pron|sig|self (acc. refl.)|case=acc,refl=yes|is:pron:core,is:case:ACC
                sér|pron|sig|to self (dat. refl.)|case=dat,refl=yes|is:pron:core,is:case:DAT
                þetta|det|þessi|this (n.)|gen=n,num=sg|is:pron:core
                þessi|det|þessi|this (m./f.)||is:pron:core
                þessu|det|þessi|this (dat.)|case=dat,num=sg|is:pron:core,is:case:DAT
                þessa|det|þessi|this / these (acc/gen)|case=acc|is:pron:core,is:case:ACC
                þessar|det|þessi|these (f.pl.)|num=pl,gen=f|is:pron:core
                þessir|det|þessi|these (m.pl.)|num=pl,gen=m|is:pron:core
                þessum|det|þessi|this / these (dat.)|case=dat|is:pron:core,is:case:DAT
                þessara|det|þessi|of these (gen.pl.)|case=gen,num=pl|is:pron:core,is:case:GEN
                þessari|det|þessi|this (f.dat.)|case=dat,gen=f|is:pron:core,is:case:DAT
                þessarar|det|þessi|of this (f.gen.)|case=gen,gen=f|is:pron:core,is:case:GEN
                sá|det|sá|that / the one (m.)|case=nom,gen=m,num=sg|is:pron:core
                sú|det|sá|that / the one (f.)|case=nom,gen=f,num=sg|is:pron:core
                þann|det|sá|that (m.acc.)|case=acc,gen=m,num=sg|is:pron:core,is:case:ACC
                þeirri|det|sá|that (f.dat.)|case=dat,gen=f,num=sg|is:pron:core,is:case:DAT
                þeirrar|det|sá|of that (f.gen.)|case=gen,gen=f,num=sg|is:pron:core,is:case:GEN
                hvað|pron|hver|what||is:pron:core
                hver|pron|hver|who / which / each||is:pron:core
                hverju|pron|hver|which / what (dat.)|case=dat|is:pron:core,is:case:DAT
                hvern|pron|hver|whom / each (m.acc)|case=acc,gen=m|is:pron:core,is:case:ACC
                hverja|pron|hver|which / each (f.acc)|case=acc,gen=f|is:pron:core,is:case:ACC
                hverjir|pron|hver|who / which (pl.)|num=pl|is:pron:core
                eitthvað|pron|einhver|something|gen=n,num=sg|is:pron:core
                eitthvert|det|einhver|some (n.)|gen=n,num=sg|is:pron:core
                einhver|det|einhver|someone / some||is:pron:core
                einhvern|det|einhver|someone / some (m.acc)|case=acc,gen=m|is:pron:core,is:case:ACC
                einhverju|det|einhver|some (dat.)|case=dat|is:pron:core,is:case:DAT
                einhverja|det|einhver|some (acc.)|case=acc|is:pron:core,is:case:ACC
                þá|adv|þá|then / at that time||is:pos:adv
                svo|adv|svo|so / then||is:pos:adv
                eins|adv|eins|as / equally||is:pos:adv
                hvort|conj_sub|hvort|whether||is:conj:core
                allt|det|allur|everything / all (n.)|gen=n,num=sg|is:pron:core
                ekkert|pron|enginn|nothing / no (n.)|gen=n,num=sg,polarity=neg|is:neg:ekki
                enginn|pron|enginn|nobody / no (m.)|gen=m,num=sg,polarity=neg|is:neg:ekki
                í|prep|í|in / into|gov_case=dat/acc|is:prep:core
                á|prep|á|on / onto / at|gov_case=dat/acc|is:prep:core
                til|prep|til|to / toward (+Gen)|gov_case=gen|is:prep:core,is:case:GEN
                frá|prep|frá|from (+Dat)|gov_case=dat|is:prep:core,is:case:DAT
                með|prep|með|with (+Dat/Acc)|gov_case=dat/acc|is:prep:core
                hjá|prep|hjá|at / with (+Dat)|gov_case=dat|is:prep:core,is:case:DAT
                af|prep|af|of / off (+Dat)|gov_case=dat|is:prep:core,is:case:DAT
                úr|prep|úr|out of (+Dat)|gov_case=dat|is:prep:core,is:case:DAT
                um|prep|um|about / around (+Acc)|gov_case=acc|is:prep:core,is:case:ACC
                fyrir|prep|fyrir|for / before|gov_case=acc/dat|is:prep:core
                án|prep|án|without (+Gen)|gov_case=gen|is:prep:core,is:case:GEN
                vegna|prep|vegna|because of (+Gen)|gov_case=gen|is:prep:core,is:case:GEN
                milli|prep|milli|between (+Gen)|gov_case=gen|is:prep:core,is:case:GEN
                undir|prep|undir|under|gov_case=dat/acc|is:prep:core
                yfir|prep|yfir|over / across|gov_case=dat/acc|is:prep:core
                og|conj|og|and||is:conj:core
                en|conj|en|but / than||is:conj:core
                eða|conj|eða|or||is:conj:core
                að|part|að|to (inf.) / that||is:conj:core,is:form:NFIN
                sem|conj_sub|sem|who / which / as||is:conj:core
                ef|conj_sub|ef|if||is:conj:core
                þegar|conj_sub|þegar|when / already||is:conj:core
                þó|conj_sub|þó|though||is:conj:core
                ekki|adv|ekki|not|polarity=neg|is:neg:ekki
                já|intj|já|yes||is:pos:adv
                nei|intj|nei|no|polarity=neg|is:neg:ekki
                hæ|intj|hæ|hi!||is:pos:adv
                bæ|intj|bæ|bye!||is:pos:adv
                takk|intj|takk|thanks!||is:pos:adv
                jæja|intj|jæja|well then / alright!||is:pos:adv
                bless|intj|bless|bye!||is:pos:adv
                hér|adv|hér|here||is:pos:adv
                þar|adv|þar|there||is:pos:adv
                hvar|adv|hvar|where||is:pos:adv
                núna|adv|núna|now||is:pos:adv
                nú|adv|nú|now||is:pos:adv
                mjög|adv|mjög|very||is:pos:adv
                vel|adv|vel|well||is:pos:adv
                saman|adv|saman|together||is:pos:adv
                heim|adv|heim|home (motion)||is:pos:adv
                heima|adv|heima|at home (static)||is:pos:adv
                út|adv|út|out (motion)||is:pos:adv
                inn|adv|inn|in (motion)||is:pos:adv
                bara|adv|bara|just / only||is:pos:adv
                flott|adj|flottur|great / cool!|gen=n,num=sg|is:pos:adj
                fínt|adj|fínn|fine / great!|gen=n,num=sg|is:pos:adj
                """
            )
            .associate { p ->
                p[0] to
                    IsClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = p[5].split(',').filter(String::isNotEmpty),
                    )
            }

    private val CASE_CODES = listOf("NOM", "ACC", "DAT", "GEN")
    private val QUIRKY_ER_PREDS = setOf("kalt", "heitt", "illt", "sama", "óglatt")
    private val V2_SUBJ_PRONS =
        setOf("ég", "þú", "hann", "hún", "það", "við", "þið", "þeir", "þær", "þau")
    private val V2_FRONTED_PREVS =
        setOf(
            "morgun",
            "dag",
            "gær",
            "kvöld",
            "núna",
            "oft",
            "hér",
            "þar",
            "stundum",
            "alltaf",
            "síðan",
            "loksins",
        )

    fun foldIs(s: String): String {
        val trimmed = s.lowercase(Locale.ROOT).trim()
        return buildString(trimmed.length) {
            for (ch in trimmed) {
                if (ch == 'þ' || ch == 'ð' || ch == 'æ' || ch == 'ö') {
                    append(ch)
                } else {
                    append(V2GrammarPackEngine.stripNonSpacingMarks(ch.toString()))
                }
            }
        }
    }

    fun foldIsPhrase(s: String): String =
        foldIs(s).replace("ð", "d").replace("þ", "th").replace("æ", "ae").replace("ö", "o")

    fun humanIsFeats(feats: String): IsFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        when {
            "DEF" in parts -> {
                f["def"] = "def"
                cards += "is:def:suffix"
            }
            "INDF" in parts -> f["def"] = "indef"
        }
        if ("MID" in parts) {
            f["voice"] = "mid"
            cards += "is:voice:middle"
        }
        when {
            "NFIN" in parts -> {
                f["form"] = "inf"
                cards += "is:form:NFIN"
            }
            "V.PTCP" in parts || "SUP" in parts -> {
                f["form"] = "supine"
                cards += "is:form:SUP"
            }
        }
        for (c in CASE_CODES) {
            if (c in parts) {
                f["case"] = c.lowercase(Locale.ROOT)
                cards += "is:case:$c"
                break
            }
        }
        applyMoodTenseAgr(parts, f, cards)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val tmf =
            f["tense"].orEmpty().ifEmpty { f["mood"].orEmpty() }.ifEmpty { f["form"].orEmpty() }
        val lbl =
            listOf(
                    f["case"].orEmpty(),
                    f["def"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                    tmf,
                    if (f["voice"] == "mid") "mid(-st)" else "",
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return IsFeatResult(f, cards, lbl)
    }

    private fun applyMoodTenseAgr(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        when {
            "SBJV" in parts -> {
                f["mood"] = "subj"
                cards += "is:mood:SBJV"
            }
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "is:mood:IMP"
            }
        }
        when {
            "PST" in parts && f["form"] != "supine" -> {
                f["tense"] = "past"
                cards += "is:tense:PST"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "is:tense:PRS"
            }
        }
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        when {
            "SG" in parts -> f["num"] = "sg"
            "PL" in parts -> f["num"] = "pl"
        }
        when {
            "MASC" in parts -> f["gen"] = "m"
            "FEM" in parts -> f["gen"] = "f"
            "NEUT" in parts -> f["gen"] = "n"
        }
    }

    fun detectConstructions(
        tokens: MutableList<UniversalToken>,
        wordIdxs: List<Int>,
        cardsMap: Map<String, UniversalCard>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val raw = tokens[wi].raw
            val low = raw.lowercase(Locale.ROOT)
            val p = tokens[wi].primary
            val feats = p?.features.orEmpty()
            val cids = p?.cards?.mapTo(HashSet()) { it.cardId }.orEmpty()
            detectQuirkySubject(tokens, wordIdxs, k, wi, low, p, cids, cardsMap, out)
            detectMorphBrackets(raw, wi, p, feats, cids, out)
            detectClauseOrderBrackets(tokens, wordIdxs, k, wi, raw, p, out)
        }
        return out
    }

    private fun detectQuirkySubject(
        tokens: MutableList<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        low: String,
        p: UniversalEntry?,
        cids: Set<String>,
        cardsMap: Map<String, UniversalCard>,
        out: MutableList<ClauseBracket>,
    ) {
        if (k + 1 >= wordIdxs.size) return
        val raw = tokens[wi].raw
        val wj = wordIdxs[k + 1]
        val rj = tokens[wj].raw
        val nxt = rj.lowercase(Locale.ROOT)
        if (low in IS_DAT_SUBJ_PRONS) {
            val erPred =
                nxt == "er" &&
                    k + 2 < wordIdxs.size &&
                    tokens[wordIdxs[k + 2]].raw.lowercase(Locale.ROOT) in QUIRKY_ER_PREDS
            if (nxt in IS_DAT_QUIRKY_VERBS || erPred) {
                prependQuirkyCard(tokens, wi, p, cids, cardsMap)
                out +=
                    ClauseBracket(
                        type = "quirky_dative_subject",
                        shortLabel = "quirky dat. subj.",
                        label = "Quirky dative subject ($raw $rj)",
                        surface = "$raw $rj",
                        explanation =
                            "Icelandic verb “$rj” takes a Dative subject (“$raw”) while keeping the verb 3rd-person singular!",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        } else if (low in IS_ACC_SUBJ_PRONS && nxt in IS_ACC_QUIRKY_VERBS) {
            prependQuirkyCard(tokens, wi, p, cids, cardsMap)
            out +=
                ClauseBracket(
                    type = "quirky_accusative_subject",
                    shortLabel = "quirky acc. subj.",
                    label = "Quirky accusative subject ($raw $rj)",
                    surface = "$raw $rj",
                    explanation =
                        "Icelandic verb “$rj” requires an Accusative subject (“$raw”) with an invariant 3sg verb!",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
    }

    private fun prependQuirkyCard(
        tokens: MutableList<UniversalToken>,
        wi: Int,
        p: UniversalEntry?,
        cids: Set<String>,
        cardsMap: Map<String, UniversalCard>,
    ) {
        val qCard = cardsMap["is:syntax:quirky"] ?: return
        if (p == null || "is:syntax:quirky" in cids) return
        tokens[wi] = tokens[wi].copy(primary = p.copy(cards = listOf(qCard) + p.cards))
    }

    private fun detectMorphBrackets(
        raw: String,
        wi: Int,
        p: UniversalEntry?,
        feats: Map<String, String>,
        cids: Set<String>,
        out: MutableList<ClauseBracket>,
    ) {
        val lem = p?.lemma.orEmpty()
        if (feats["voice"] == "mid") {
            out +=
                ClauseBracket(
                    type = "middle_voice_st",
                    shortLabel = "-st middle",
                    label = "Middle voice -st ($raw)",
                    surface = raw,
                    explanation =
                        "Icelandic middle voice (miðmynd) on “$raw” ($lem) marks reciprocal, reflexive, or passive-like meaning.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if ("is:phon:u_umlaut" in cids) {
            out +=
                ClauseBracket(
                    type = "u_umlaut_is",
                    shortLabel = "u-umlaut (a→ö)",
                    label = "Icelandic u-umlaut ($lem → $raw)",
                    surface = raw,
                    explanation = "u-umlaut shifts stem ‘a’ in “$lem” to ‘ö’ in “$raw”!",
                    startIdx = wi,
                    endIdx = wi,
                )
        } else if ("is:phon:i_umlaut" in cids) {
            out +=
                ClauseBracket(
                    type = "i_umlaut_is",
                    shortLabel = "i-umlaut",
                    label = "Icelandic i-umlaut ($lem → $raw)",
                    surface = raw,
                    explanation = "i-umlaut fronts the stem vowel from “$lem” to “$raw”!",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (feats["def"] == "def" && p?.pos == "noun") {
            out +=
                ClauseBracket(
                    type = "suffixed_definite_is",
                    shortLabel = "def. suffix",
                    label = "Suffixed definite article ($raw)",
                    surface = raw,
                    explanation =
                        "Icelandic attaches and declines the definite article directly on the end of “$lem” → “$raw”.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
    }

    private fun detectClauseOrderBrackets(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        p: UniversalEntry?,
        out: MutableList<ClauseBracket>,
    ) {
        if (p?.lemma == "vera") {
            for (off in 1..2) {
                if (
                    k + off + 1 < wordIdxs.size &&
                        tokens[wordIdxs[k + off]].raw.lowercase(Locale.ROOT) == "að"
                ) {
                    val wk = wordIdxs[k + off + 1]
                    val pk = tokens[wk].primary
                    if (pk?.features?.get("form") == "inf" || pk?.pos == "verb") {
                        val surfP = (k..k + off + 1).joinToString(" ") { tokens[wordIdxs[it]].raw }
                        out +=
                            ClauseBracket(
                                type = "vera_ad_progressive",
                                shortLabel = "vera að + inf",
                                label = "Live progressive ($surfP)",
                                surface = surfP,
                                explanation =
                                    "Icelandic expresses ongoing right-now action with vera + að + infinitive.",
                                startIdx = wi,
                                endIdx = wk,
                            )
                        break
                    }
                }
            }
        }
        if (
            k >= 1 &&
                k + 1 < wordIdxs.size &&
                (p?.pos == "verb" || p?.pos == "aux") &&
                tokens[wordIdxs[k + 1]].raw.lowercase(Locale.ROOT) in V2_SUBJ_PRONS
        ) {
            val prevTok = tokens[wordIdxs[k - 1]].raw.lowercase(Locale.ROOT)
            if (prevTok in V2_FRONTED_PREVS) {
                val rNext = tokens[wordIdxs[k + 1]].raw
                out +=
                    ClauseBracket(
                        type = "v2_inversion_is",
                        shortLabel = "V2 order",
                        label = "V2 verb-second inversion ($raw $rNext)",
                        surface = "$raw $rNext",
                        explanation =
                            "Fronting a time/place phrase keeps the finite verb in slot 2 and places the subject right after it!",
                        startIdx = wi,
                        endIdx = wordIdxs[k + 1],
                    )
            }
        }
    }
}
