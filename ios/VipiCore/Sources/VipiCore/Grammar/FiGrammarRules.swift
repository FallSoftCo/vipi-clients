import Foundation

/// Static Finnish (`fi`) phonology (vowel harmony, k-p-t gradation), 15 cases, enclitics,
/// puhekieli tables, UniMorph feature decoders, and construction detectors.
enum FiGrammarRules {
    struct CliticRule: Sendable {
        let suffix: String
        let gloss: String
        let cardId: String
    }

    struct CaseRule: Sendable {
        let suffix: String
        let code: String
        let gloss: String
        let cardId: String
    }

    struct NegAuxSpec: Sendable {
        let gloss: String
        let features: [String: String]
        let lemma: String
    }

    struct PuhekieliSpec: Sendable {
        let pos: String
        let lemma: String
        let shortGloss: String
        let subpos: String
        let cardId: String
        let features: [String: String]
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let shortGloss: String
        let cardId: String
    }

    struct VerbSufRule: Sendable {
        let suffix: String
        let gloss: String
        let cardId: String
        let features: [String: String]
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexFi = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÀ-ÖØ-öø-ÿŠšŽž]++(?:[:'’][A-Za-zÄÖÅäöå]++)?+(?:-[A-Za-zÀ-ÖØ-öø-ÿŠšŽž]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”‘’«»—–…]++$"#)

    static let fiVowels: Set<Character> = Set("aeiouyäö")
    static let fiBackV: Set<Character> = Set("aou")
    static let fiFrontV: Set<Character> = Set("äöy")
    private static let fiFrontOrNeutral: Set<Character> = Set("äöyie")
    private static let zeroKPrev: Set<Character> = Set("aeiouyäölrnh")
    private static let kptSet: Set<Character> = Set("kpt")
    private static let assimClusters: [(String, String)] = [
        ("ng", "nk"), ("nn", "nt"), ("ll", "lt"), ("rr", "rt"), ("mm", "mp")
    ]
    private static let revGeminates: [(String, String)] = [("kk", "k"), ("pp", "p"), ("tt", "t")]
    private static let koNotQWords: Set<String> = [
        "koko", "sisko", "melko", "ehkä", "joko", "kirkko",
        "viikko", "joukko", "verkko", "laukku", "pankki", "sähkö"
    ]
    private static let adessivePossProns: Set<String> = [
        "minulla", "mulla", "sinulla", "sulla", "hänellä", "meillä", "teillä", "heillä"
    ]

    static let fiEnclitics: [CliticRule] = V2GrammarPackHelper.parseTableRows(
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
    ).map { CliticRule(suffix: $0[0], gloss: $0[1], cardId: $0[2]) }

    static let fiPossSufs: [CliticRule] = V2GrammarPackHelper.parseTableRows(
        """
        mme|our (1pl)|fi:s:poss_clitic
        nne|your (2pl)|fi:s:poss_clitic
        nsa|his/her/their|fi:s:poss_clitic
        nsä|his/her/their|fi:s:poss_clitic
        ni|my (1sg)|fi:s:poss_clitic
        si|your (2sg)|fi:s:poss_clitic
        """
    ).map { CliticRule(suffix: $0[0], gloss: $0[1], cardId: $0[2]) }

    static let fiCaseSufs: [CaseRule] = V2GrammarPackHelper.parseTableRows(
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
    ).map { CaseRule(suffix: $0[0], code: $0[1], gloss: $0[2], cardId: $0[3]) }

    static let fiNegAux: [String: NegAuxSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map {
            ($0[0], NegAuxSpec(gloss: $0[1], features: V2GrammarPackHelper.parseFeatMap($0[2]), lemma: $0[3]))
        }
    )

    static let puhekieliExactFi: [String: PuhekieliSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map {
            (
                $0[0],
                PuhekieliSpec(
                    pos: $0[1], lemma: $0[2], shortGloss: $0[3], subpos: $0[4],
                    cardId: $0[5], features: V2GrammarPackHelper.parseFeatMap($0[6])
                )
            )
        }
    )

    static let closedFi: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], shortGloss: $0[3], cardId: $0[4])) }
    )

    static let fiVerbSufs: [VerbSufRule] = V2GrammarPackHelper.parseTableRows(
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
    ).map {
        VerbSufRule(
            suffix: $0[0], gloss: $0[1], cardId: $0[2], features: V2GrammarPackHelper.parseFeatMap($0[3])
        )
    }

    private static let caseTagMap: [(String, String, String)] = V2GrammarPackHelper.parseTableRows(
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
    ).map { ($0[0], $0[1], $0[2]) }

    static func foldFi(_ s: String) -> String {
        s.precomposedStringWithCanonicalMapping
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
    }

    static func harmonyFi(_ stem: String) -> String {
        let part = V2GrammarPackHelper.afterLast("-", in: stem)
        for ch in part.reversed() {
            if fiBackV.contains(ch) { return "back" }
            if fiFrontV.contains(ch) { return "front" }
        }
        return "front"
    }

    static func vowelHarmonyOkFi(_ stem: String, suf: String) -> Bool {
        let hasB = suf.contains { fiBackV.contains($0) }
        let hasF = suf.contains { fiFrontV.contains($0) }
        if !hasB && !hasF { return true }
        let h = harmonyFi(stem)
        if h == "back" && hasF {
            return stem.count >= 7 && stem.suffix(4).contains { fiFrontOrNeutral.contains($0) }
        }
        if h == "front" && hasB {
            return stem.count >= 7 && stem.suffix(4).contains { fiBackV.contains($0) }
        }
        return true
    }

    static func restoreGradationFi(_ stem: String) -> [(stem: String, grad: Bool)] {
        var cands: [(String, Bool)] = [(stem, false)]
        var seen: Set<String> = [stem]
        func add(_ s: String, _ grad: Bool = true) {
            if s.count >= 2 && seen.insert(s).inserted { cands.append((s, grad)) }
        }
        var bases = [stem]
        if stem.count >= 3 && stem.hasSuffix("i") {
            let b0 = String(stem.dropLast())
            bases.append(contentsOf: [b0, b0 + "a", b0 + "ä", b0 + "e"])
            if b0.hasSuffix("o") {
                bases.append(String(b0.dropLast()) + "a")
            } else if b0.hasSuffix("ö") {
                bases.append(String(b0.dropLast()) + "ä")
            }
        }
        for b in bases {
            add(b, b != stem)
            addContractedStems(b, add: add)
            addKptGradation(b, add: add)
        }
        return cands
    }

    private static func addContractedStems(_ b: String, add: (String, Bool) -> Void) {
        let chars = Array(b)
        guard chars.count >= 4 else { return }
        let last = chars[chars.count - 1]
        if last == chars[chars.count - 2] && fiVowels.contains(last) {
            let d1 = String(b.dropLast())
            add(d1, true)
            add(d1 + "s", true)
        }
        if b.hasSuffix("se") || b.hasSuffix("si") { add(String(b.dropLast(2)) + "nen", true) }
        if b.hasSuffix("s") { add(String(b.dropLast()) + "nen", true) }
        if b.hasSuffix("de") || b.hasSuffix("te") { add(String(b.dropLast(2)) + "si", true) }
        if b.hasSuffix("kse") { add(String(b.dropLast(3)) + "s", true) }
    }

    private static func addKptGradation(_ b: String, add: (String, Bool) -> Void) {
        let chars = Array(b)
        guard let lastCh = chars.last, fiVowels.contains(lastCh) else { return }
        let vLen = (chars.count >= 2 && fiVowels.contains(chars[chars.count - 2])) ? 2 : 1
        let pre = String(chars.dropLast(vLen))
        let tailV = String(chars.suffix(vLen))
        let preChars = Array(pre)
        if let pLast = preChars.last, kptSet.contains(pLast),
            preChars.count == 1 || preChars[preChars.count - 2] != pLast
        {
            add(pre + String(pLast) + tailV, true)
        }
        for (wk, st) in assimClusters where pre.hasSuffix(wk) {
            add(String(pre.dropLast(2)) + st + tailV, true)
        }
        if pre.hasSuffix("v") { add(String(pre.dropLast()) + "p" + tailV, true) }
        if pre.hasSuffix("d") { add(String(pre.dropLast()) + "t" + tailV, true) }
        if b.hasSuffix("lje") { add(String(b.dropLast(3)) + "lki", true) }
        if b.hasSuffix("rje") { add(String(b.dropLast(3)) + "rki", true) }
        if let pLast = preChars.last, zeroKPrev.contains(pLast) { add(pre + "k" + tailV, true) }
        let tvChars = Array(tailV)
        if tvChars.count == 2 && tvChars[0] == tvChars[1] {
            let v0 = String(tvChars[0])
            for (st, wk) in revGeminates where pre.hasSuffix(st) {
                add(String(pre.dropLast(2)) + wk + v0, true)
                add(String(pre.dropLast(2)) + wk + v0 + "s", true)
            }
        }
    }

    static func humanFiFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        for (tag, code, cid) in caseTagMap where parts.contains(tag) {
            f["case"] = code
            cards.append(cid)
            break
        }
        applyVerbFeats(parts: parts, f: &f, cards: &cards)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [f["case"] ?? "", f["voice"] ?? "", f["mood"] ?? "", f["tense"] ?? "", perNum]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyVerbFeats(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("INTERR") || parts.contains("Q") {
            f["q"] = "yes"
            cards.append("fi:s:poss_clitic")
        }
        if parts.contains("PASS") {
            f["voice"] = "pass"
            cards.append("fi:v:pass_puhekieli")
        }
        if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("fi:v:cond_pot_imp")
        } else if parts.contains("POT") {
            f["mood"] = "pot"
            cards.append("fi:v:cond_pot_imp")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("fi:v:cond_pot_imp")
        }
        if parts.contains("PST") {
            f["tense"] = "past"
            cards.append(parts.contains("V.PTCP") ? "fi:v:inf_ptcp" : "fi:v:pres_past")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("fi:v:pres_past")
        } else if parts.contains("NFIN") || parts.contains("V.PTCP") {
            cards.append("fi:v:inf_ptcp")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
    }

    static func detectConstructions(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (i, t) in wToks.enumerated() {
            guard let p = t.primary else { continue }
            let fn = foldFi(t.raw)
            let nextTok = i + 1 < wToks.count ? wToks[i + 1] : nil
            let nextPrim = nextTok?.primary
            if fiNegAux[fn] != nil {
                let nxt = (nextTok != nil && (nextPrim?.pos == "verb" || nextPrim?.pos == "aux")) ? nextTok!.raw : ""
                out.append(
                    ClauseBracket(
                        type: "negative_auxiliary",
                        shortLabel: "ei + stem",
                        label: "Conjugated negative verb (en/et/ei + connegative)",
                        surface: "\(t.raw) \(nxt)".trimmingCharacters(in: .whitespaces),
                        explanation:
                            "Finnish conjugates 'not' as an auxiliary verb while the main verb takes its bare"
                            + " connegative or -nut/-neet stem."
                    )
                )
            }
            if p.features["q"] == "yes"
                || (fn.count >= 5 && (fn.hasSuffix("ko") || fn.hasSuffix("kö")) && !koNotQWords.contains(fn))
            {
                out.append(
                    ClauseBracket(
                        type: "question_enclitic",
                        shortLabel: "-ko/-kö",
                        label: "Harmonic question enclitic (-ko/-kö)",
                        surface: t.raw,
                        explanation: "Yes/no question enclitic attached to the fronted questioned word."
                    )
                )
            }
            if adessivePossProns.contains(fn), let nextTok,
                nextPrim?.lemma == "olla" || nextPrim?.lemma == "ei"
            {
                out.append(
                    ClauseBracket(
                        type: "adessive_possession",
                        shortLabel: "-lla + on",
                        label: "Adessive possession (Minulla on… = I have)",
                        surface: "\(t.raw) \(nextTok.raw)",
                        explanation:
                            "Finnish has no verb 'to have' — the owner takes adessive -lla/-llä before 3sg on / ei ole."
                    )
                )
            }
            if fn == "me", let nextTok {
                let nf = foldFi(nextTok.raw)
                if nextPrim?.features["voice"] == "pass"
                    || nf.hasSuffix("aan") || nf.hasSuffix("ään") || nf.hasSuffix("tiin")
                {
                    out.append(
                        ClauseBracket(
                            type: "puhekieli_1pl_passive",
                            shortLabel: "me + pass.",
                            label: "Spoken puhekieli 'me + passive' for 'we'",
                            surface: "\(t.raw) \(nextTok.raw)",
                            explanation:
                                "Everyday spoken Finnish replaces 1pl -mme with me + impersonal passive (me mennään!)."
                        )
                    )
                }
            }
        }
        return out
    }
}
