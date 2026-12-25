import Foundation

/// Static Icelandic (`is`) 4-case declension, suffixed definite articles, u/i-umlaut, `-st` middle voice, and quirky
/// subject rules.
enum IsGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct UmlautSpec: Sendable {
        let lemma: String
        let pos: String
        let label: String
    }

    struct FusedThuSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let brk: String
        let features: [String: String]
    }

    struct DefSuffixRule: Sendable {
        let suffix: String
        let label: String
        let features: [String: String]
    }

    struct PrepSpec: Sendable {
        let gov: String
        let gloss: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexIs = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÁÐÉÍÓÚÝÞÆÖáðéíóúýþæö]++(?:-[A-Za-zÁÐÉÍÓÚÝÞÆÖáðéíóúýþæö]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÁÐÉÍÓÚÝÞÆÖáðéíóúýþæö]"#)

    static let datSubjProns: Set<String> = ["mér", "þér", "honum", "henni", "því", "okkur", "ykkur", "þeim"]
    static let accSubjProns: Set<String> = ["mig", "þig", "hann", "hana", "það", "okkur", "ykkur", "þá", "þær", "þau"]
    static let datQuirkyVerbs: Set<String> = [
        "finnst", "fannst", "finnist", "þykir", "þótti", "líkar", "líkaði", "leiðist", "leiddist",
        "líður", "leið", "dettur", "datt", "tekst", "tókst", "bregður", "sýnist", "virðist"
    ]
    static let accQuirkyVerbs: Set<String> = [
        "langar", "langaði", "vantar", "vantaði", "dreymir", "dreymdi", "syfjar", "svimar", "kitlar", "verkjar"
    ]

    static let uUmlautMap: [String: UmlautSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map { ($0[0], UmlautSpec(lemma: $0[1], pos: $0[2], label: $0[3])) }
    )

    static let iUmlautMap: [String: UmlautSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map { ($0[0], UmlautSpec(lemma: $0[1], pos: $0[2], label: $0[3])) }
    )

    static let fusedThu: [String: FusedThuSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map {
            (
                $0[0],
                FusedThuSpec(
                    pos: $0[1], lemma: $0[2], gloss: $0[3], brk: $0[4],
                    features: V2GrammarPackHelper.parseFeatMap($0[5])
                )
            )
        }
    )

    static let defSuffixes: [DefSuffixRule] = V2GrammarPackHelper.parseTableRows(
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
    ).map { DefSuffixRule(suffix: $0[0], label: $0[1], features: V2GrammarPackHelper.parseFeatMap($0[2])) }

    static let prepCases: [String: PrepSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map { ($0[0], PrepSpec(gov: $0[1], gloss: $0[2])) }
    )

    static let closedExactIs: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map { p in
            let cids = p[5].split(separator: ",").map(String.init)
            return (
                p[0],
                ClosedSpec(
                    pos: p[1], lemma: p[2], gloss: p[3],
                    features: V2GrammarPackHelper.parseFeatMap(p[4]), cardIds: cids
                )
            )
        }
    )

    private static let caseCodes = ["NOM", "ACC", "DAT", "GEN"]
    private static let quirkyErPreds: Set<String> = ["kalt", "heitt", "illt", "sama", "óglatt"]
    private static let v2SubjProns: Set<String> = [
        "ég", "þú", "hann", "hún", "það", "við", "þið", "þeir", "þær", "þau"
    ]
    private static let v2FrontedPrevs: Set<String> = [
        "morgun", "dag", "gær", "kvöld", "núna", "oft", "hér", "þar", "stundum", "alltaf",
        "síðan", "loksins"
    ]

    static func foldIs(_ s: String) -> String {
        let trimmed = s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        var out = ""
        for ch in trimmed {
            switch ch {
            case "þ": out.append("þ")
            case "ð": out.append("ð")
            case "æ": out.append("æ")
            case "ö": out.append("ö")
            default: out.append(V2GrammarPackHelper.stripNonSpacingMarks(String(ch)))
            }
        }
        return out
    }

    static func foldIsPhrase(_ s: String) -> String {
        foldIs(s)
            .replacingOccurrences(of: "ð", with: "d")
            .replacingOccurrences(of: "þ", with: "th")
            .replacingOccurrences(of: "æ", with: "ae")
            .replacingOccurrences(of: "ö", with: "o")
    }

    static func humanIsFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("DEF") {
            f["def"] = "def"
            cards.append("is:def:suffix")
        } else if parts.contains("INDF") {
            f["def"] = "indef"
        }
        if parts.contains("MID") {
            f["voice"] = "mid"
            cards.append("is:voice:middle")
        }
        if parts.contains("NFIN") {
            f["form"] = "inf"
            cards.append("is:form:NFIN")
        } else if parts.contains("V.PTCP") || parts.contains("SUP") {
            f["form"] = "supine"
            cards.append("is:form:SUP")
        }
        for c in caseCodes where parts.contains(c) {
            f["case"] = c.lowercased()
            cards.append("is:case:\(c)")
            break
        }
        applyMoodTenseAgr(parts: parts, f: &f, cards: &cards)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let tmf = f["tense"] ?? f["mood"] ?? f["form"] ?? ""
        let lbl = [
            f["case"] ?? "", f["def"] ?? "", f["gen"] ?? "", perNum, tmf,
            f["voice"] == "mid" ? "mid(-st)" : ""
        ].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyMoodTenseAgr(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("is:mood:SBJV")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("is:mood:IMP")
        }
        if parts.contains("PST") && f["form"] != "supine" {
            f["tense"] = "past"
            cards.append("is:tense:PST")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("is:tense:PRS")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("MASC") {
            f["gen"] = "m"
        } else if parts.contains("FEM") {
            f["gen"] = "f"
        } else if parts.contains("NEUT") {
            f["gen"] = "n"
        }
    }

    static func detectConstructions(
        tokens: inout [UniversalToken], wordIdxs: [Int], cardsMap: [String: UniversalCard]
    ) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let low = raw.lowercased()
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            let cids = Set(p?.cards.map(\.cardId) ?? [])
            detectQuirkySubject(
                tokens: &tokens, wordIdxs: wordIdxs, k: k, wi: wi, low: low,
                p: p, cids: cids, cardsMap: cardsMap, out: &out
            )
            detectMorphBrackets(raw: raw, wi: wi, p: p, feats: feats, cids: cids, out: &out)
            detectClauseOrderBrackets(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, p: p, out: &out)
        }
        return out
    }

    private static func detectQuirkySubject(
        tokens: inout [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, low: String,
        p: UniversalEntry?, cids: Set<String>, cardsMap: [String: UniversalCard], out: inout [ClauseBracket]
    ) {
        guard k + 1 < wordIdxs.count else { return }
        let raw = tokens[wi].raw
        let wj = wordIdxs[k + 1]
        let rj = tokens[wj].raw
        let nxt = rj.lowercased()
        if datSubjProns.contains(low) {
            let erPred =
                nxt == "er" && k + 2 < wordIdxs.count
                && quirkyErPreds.contains(tokens[wordIdxs[k + 2]].raw.lowercased())
            if datQuirkyVerbs.contains(nxt) || erPred {
                prependQuirkyCard(tokens: &tokens, wi: wi, p: p, cids: cids, cardsMap: cardsMap)
                let expl =
                    "Icelandic verb “\(rj)” takes a Dative subject (“\(raw)”) while keeping the verb "
                    + "3rd-person singular!"
                out.append(
                    ClauseBracket(
                        type: "quirky_dative_subject", shortLabel: "quirky dat. subj.",
                        label: "Quirky dative subject (\(raw) \(rj))", surface: "\(raw) \(rj)",
                        explanation: expl, startIdx: wi, endIdx: wj
                    )
                )
            }
        } else if accSubjProns.contains(low) && accQuirkyVerbs.contains(nxt) {
            prependQuirkyCard(tokens: &tokens, wi: wi, p: p, cids: cids, cardsMap: cardsMap)
            let expl =
                "Icelandic verb “\(rj)” requires an Accusative subject (“\(raw)”) with an invariant 3sg verb!"
            out.append(
                ClauseBracket(
                    type: "quirky_accusative_subject", shortLabel: "quirky acc. subj.",
                    label: "Quirky accusative subject (\(raw) \(rj))", surface: "\(raw) \(rj)",
                    explanation: expl, startIdx: wi, endIdx: wj
                )
            )
        }
    }

    private static func prependQuirkyCard(
        tokens: inout [UniversalToken], wi: Int, p: UniversalEntry?, cids: Set<String>,
        cardsMap: [String: UniversalCard]
    ) {
        guard let qCard = cardsMap["is:syntax:quirky"], let entry = p, !cids.contains("is:syntax:quirky") else {
            return
        }
        tokens[wi] = tokens[wi].replacing(primary: entry.replacing(cards: [qCard] + entry.cards))
    }

    private static func detectMorphBrackets(
        raw: String, wi: Int, p: UniversalEntry?, feats: [String: String],
        cids: Set<String>, out: inout [ClauseBracket]
    ) {
        let lem = p?.lemma ?? ""
        if feats["voice"] == "mid" {
            let expl =
                "Icelandic middle voice (miðmynd) on “\(raw)” (\(lem)) marks reciprocal, reflexive, "
                + "or passive-like meaning."
            out.append(
                ClauseBracket(
                    type: "middle_voice_st", shortLabel: "-st middle",
                    label: "Middle voice -st (\(raw))", surface: raw,
                    explanation: expl, startIdx: wi, endIdx: wi
                )
            )
        }
        if cids.contains("is:phon:u_umlaut") {
            out.append(
                ClauseBracket(
                    type: "u_umlaut_is", shortLabel: "u-umlaut (a→ö)",
                    label: "Icelandic u-umlaut (\(lem) → \(raw))", surface: raw,
                    explanation: "u-umlaut shifts stem ‘a’ in “\(lem)” to ‘ö’ in “\(raw)”!",
                    startIdx: wi, endIdx: wi
                )
            )
        } else if cids.contains("is:phon:i_umlaut") {
            out.append(
                ClauseBracket(
                    type: "i_umlaut_is", shortLabel: "i-umlaut",
                    label: "Icelandic i-umlaut (\(lem) → \(raw))", surface: raw,
                    explanation: "i-umlaut fronts the stem vowel from “\(lem)” to “\(raw)”!",
                    startIdx: wi, endIdx: wi
                )
            )
        }
        if feats["def"] == "def" && p?.pos == "noun" {
            let expl =
                "Icelandic attaches and declines the definite article directly on the end of “\(lem)” → “\(raw)”."
            out.append(
                ClauseBracket(
                    type: "suffixed_definite_is", shortLabel: "def. suffix",
                    label: "Suffixed definite article (\(raw))", surface: raw,
                    explanation: expl, startIdx: wi, endIdx: wi
                )
            )
        }
    }

    private static func detectClauseOrderBrackets(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, raw: String,
        p: UniversalEntry?, out: inout [ClauseBracket]
    ) {
        if p?.lemma == "vera" {
            for off in 1...2 {
                if k + off + 1 < wordIdxs.count && tokens[wordIdxs[k + off]].raw.lowercased() == "að" {
                    let wk = wordIdxs[k + off + 1]
                    let pk = tokens[wk].primary
                    if pk?.features["form"] == "inf" || pk?.pos == "verb" {
                        let surfP = (k...(k + off + 1)).map { tokens[wordIdxs[$0]].raw }.joined(separator: " ")
                        out.append(
                            ClauseBracket(
                                type: "vera_ad_progressive", shortLabel: "vera að + inf",
                                label: "Live progressive (\(surfP))", surface: surfP,
                                explanation:
                                    "Icelandic expresses ongoing right-now action with vera + að + infinitive.",
                                startIdx: wi, endIdx: wk
                            )
                        )
                        break
                    }
                }
            }
        }
        if k >= 1 && k + 1 < wordIdxs.count && (p?.pos == "verb" || p?.pos == "aux")
            && v2SubjProns.contains(tokens[wordIdxs[k + 1]].raw.lowercased())
        {
            let prevTok = tokens[wordIdxs[k - 1]].raw.lowercased()
            if v2FrontedPrevs.contains(prevTok) {
                let rNext = tokens[wordIdxs[k + 1]].raw
                let expl =
                    "Fronting a time/place phrase keeps the finite verb in slot 2 and places the subject "
                    + "right after it!"
                out.append(
                    ClauseBracket(
                        type: "v2_inversion_is", shortLabel: "V2 order",
                        label: "V2 verb-second inversion (\(raw) \(rNext))", surface: "\(raw) \(rNext)",
                        explanation: expl, startIdx: wi, endIdx: wordIdxs[k + 1]
                    )
                )
            }
        }
    }
}
