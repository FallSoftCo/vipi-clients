import Foundation

/// Static Galician (`gl`) contractions, hyphen-free enclitics, personal infinitive, solidarity dative (`che`/`vos`),
/// and synthetic pluperfect rules.
enum GlGrammarRules {
    struct ContrSpec: Sendable {
        let basePrep: String
        let gloss: String
        let exp: String
        let morphemes: [MorphemePiece]
    }

    struct EncliticSpec: Sendable {
        let lemma: String
        let gloss: String
        let label: String
        let morphemes: [MorphemePiece]
        let features: [String: String]
        let cardIds: [String]
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct PersInfRule: Sendable {
        let suffix: String
        let features: [String: String]
        let label: String
    }

    struct VerbSuffixRule: Sendable {
        let suffix: String
        let add: String
        let features: [String: String]
        let cardId: String
        let label: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexGl = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÁÉÍÓÚáéíóúÑñÜü]++(?:-[A-Za-zÁÉÍÓÚáéíóúÑñÜü]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÁÉÍÓÚáéíóúÑñÜü]"#)

    private static func parseMorphemes(_ raw: String) -> [MorphemePiece] {
        raw.split(separator: "~").map { seg in
            let p = seg.split(separator: ";", omittingEmptySubsequences: false).map(String.init)
            return MorphemePiece(form: p[0], gloss: p[1], role: p[2])
        }
    }

    static let contractions: [String: ContrSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            do|de|of/from the (m.sg)|de + o|d;of/from (de);prep~o;the (m.sg);det
            da|de|of/from the (f.sg)|de + a|d;of/from (de);prep~a;the (f.sg);det
            dos|de|of/from the (m.pl)|de + os|d;of/from (de);prep~os;the (m.pl);det
            das|de|of/from the (f.pl)|de + as|d;of/from (de);prep~as;the (f.pl);det
            no|en|in/on the (m.sg)|en + o|n;in/on (en);prep~o;the (m.sg);det
            na|en|in/on the (f.sg)|en + a|n;in/on (en);prep~a;the (f.sg);det
            nos|en|in/on the (m.pl)|en + os|n;in/on (en);prep~os;the (m.pl);det
            nas|en|in/on the (f.pl)|en + as|n;in/on (en);prep~as;the (f.pl);det
            ao|a|to the (m.sg)|a + o|a;to;prep~o;the (m.sg);det
            ó|a|to the (m.sg)|a + o|ó;to + the (a + o);prep
            á|a|to the (f.sg)|a + a|á;to + the (a + a);prep
            aos|a|to the (m.pl)|a + os|a;to;prep~os;the (m.pl);det
            ós|a|to the (m.pl)|a + os|ós;to + the (a + os);prep
            ás|a|to the (f.pl)|a + as|ás;to + the (a + as);prep
            polo|por|by/through the (m.sg)|por + o|po;by/through (por);prep~lo;the (m.sg);det
            pola|por|by/through the (f.sg)|por + a|po;by/through (por);prep~la;the (f.sg);det
            polos|por|by/through the (m.pl)|por + os|po;by/through (por);prep~los;the (m.pl);det
            polas|por|by/through the (f.pl)|por + as|po;by/through (por);prep~las;the (f.pl);det
            pelo|por|by/through the (alt. m.sg)|por + o|pe;by/through (por);prep~lo;the (m.sg);det
            pela|por|by/through the (alt. f.sg)|por + a|pe;by/through (por);prep~la;the (f.sg);det
            cun|con|with a (m.sg)|con + un|c;with (con);prep~un;a (m.sg);det
            cunha|con|with a (f.sg)|con + unha|c;with (con);prep~unha;a (f.sg);det
            cuns|con|with some (m.pl)|con + uns|c;with (con);prep~uns;some (m.pl);det
            cunhas|con|with some (f.pl)|con + unhas|c;with (con);prep~unhas;some (f.pl);det
            dun|de|of a (m.sg)|de + un|d;of (de);prep~un;a (m.sg);det
            dunha|de|of a (f.sg)|de + unha|d;of (de);prep~unha;a (f.sg);det
            nun|en|in a (m.sg)|en + un|n;in (en);prep~un;a (m.sg);det
            nunha|en|in a (f.sg)|en + unha|n;in (en);prep~unha;a (f.sg);det
            deste|de|of this (m.)|de + este|d;of (de);prep~este;this;det
            desta|de|of this (f.)|de + esta|d;of (de);prep~esta;this;det
            dese|de|of that (m.)|de + ese|d;of (de);prep~ese;that;det
            desa|de|of that (f.)|de + esa|d;of (de);prep~esa;that;det
            neste|en|in this (m.)|en + este|n;in (en);prep~este;this;det
            nesta|en|in this (f.)|en + esta|n;in (en);prep~esta;this;det
            nese|en|in that (m.)|en + ese|n;in (en);prep~ese;that;det
            nesa|en|in that (f.)|en + esa|n;in (en);prep~esa;that;det
            diso|de|of that|de + iso|d;of (de);prep~iso;that;pron
            niso|en|in that|en + iso|n;in (en);prep~iso;that;pron
            tódolos|todo|all the (m.pl)|todos + os|tódo;all;det~los;the (2nd art.);det
            tódalas|todo|all the (f.pl)|todas + as|tóda;all;det~las;the (2nd art.);det
            """
        ).map { ($0[0], ContrSpec(basePrep: $0[1], gloss: $0[2], exp: $0[3], morphemes: parseMorphemes($0[4]))) }
    )

    static let encliticExact: [String: EncliticSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            díxome|dicir|told me|pret 3sg + me|díxo;told (dicir);verb~me;to me;pron|\
            tense=past,per=3,num=sg,enclitic=me|gl:clitic:enclitic,gl:tense:PRET
            díxolle|dicir|told him/her|pret 3sg + lle|díxo;told (dicir);verb~lle;to him/her;pron|\
            tense=past,per=3,num=sg,enclitic=lle|gl:clitic:enclitic,gl:tense:PRET
            dime|dicir|tell me!|imp 2sg + me|di;tell! (dicir);verb~me;to me;pron|\
            mood=imp,per=2,num=sg,enclitic=me|gl:clitic:enclitic,gl:mood:IMP
            dille|dicir|tell him/her!|imp 2sg + lle|di;tell! (dicir);verb~lle;to him/her;pron|\
            mood=imp,per=2,num=sg,enclitic=lle|gl:clitic:enclitic,gl:mood:IMP
            faino|facer|does it / do it!|pres/imp + o (-no!)|fai;do(es) (facer);verb~no;it (o after diphthong);pron|\
            tense=pres,enclitic=o|gl:clitic:enclitic,gl:mood:IMP
            faina|facer|does/do it (f.)|pres/imp + a (-na!)|fai;do(es) (facer);verb~na;it/her (a);pron|\
            tense=pres,enclitic=a|gl:clitic:enclitic
            darlle|dar|to give him/her|inf + lle|dar;give;verb~lle;to him/her;pron|\
            form=inf,enclitic=lle|gl:clitic:enclitic
            dálle|dar|give him/her / go for it!|imp/pres + lle|dá;give (dar);verb~lle;to him/her;pron|\
            mood=imp,enclitic=lle|gl:clitic:enclitic,gl:mood:IMP
            deiche|dar|I gave to you|pret 1sg + che|dei;I gave (dar);verb~che;to you (CI);pron|\
            tense=past,per=1,num=sg,enclitic=che|gl:clitic:enclitic,gl:pron:che_te,gl:tense:PRET
            deillo|dar|I gave it to him/her|pret 1sg + lle+o|dei;I gave (dar);verb~llo;it to him/her;pron|\
            tense=past,per=1,num=sg,enclitic=llo|gl:clitic:enclitic,gl:tense:PRET
            vinte|ver|I saw you|pret 1sg + te (CD)|vin;I saw (ver);verb~te;you (CD);pron|\
            tense=past,per=1,num=sg,enclitic=te|gl:clitic:enclitic,gl:pron:che_te,gl:tense:PRET
            lino|ler|I read it|pret 1sg + o (-no!)|lin;I read (ler);verb~o;it (o);pron|\
            tense=past,per=1,num=sg,enclitic=o|gl:clitic:enclitic,gl:tense:PRET
            gustaríame|gustar|I would like|cond + me|gustaría;would please;verb~me;to me;pron|\
            mood=cond,per=3,num=sg,enclitic=me|gl:clitic:enclitic,gl:mood:COND
            axudarte|axudar|to help you|inf + te|axudar;help;verb~te;you;pron|form=inf,enclitic=te|gl:clitic:enclitic
            avísame|avisar|let me know!|imp + me|avísa;notify!;verb~me;me;pron|\
            mood=imp,enclitic=me|gl:clitic:enclitic,gl:mood:IMP
            fálase|falar|is spoken|pres 3sg + se|fála;speaks;verb~se;passive/refl.;pron|\
            tense=pres,enclitic=se|gl:clitic:enclitic
            chámase|chamar|is called|pres 3sg + se|cháma;calls;verb~se;refl.;pron|\
            tense=pres,enclitic=se|gl:clitic:enclitic
            comelo|comer|to eat it|inf + o (-lo!)|come;eat (comer);verb~lo;it (-r + o → -lo);pron|\
            form=inf,enclitic=o|gl:clitic:enclitic
            """
        ).map { p in
            (
                p[0],
                EncliticSpec(
                    lemma: p[1], gloss: p[2], label: p[3], morphemes: parseMorphemes(p[4]),
                    features: V2GrammarPackHelper.parseFeatMap(p[5]),
                    cardIds: p[6].split(separator: ",").map(String.init)
                )
            )
        }
    )

    static let encliticSuffixes: [(String, String)] = [
        ("lles", "to them"), ("lle", "to him/her"), ("che", "to you / sol."), ("nos", "us"),
        ("vos", "you pl."), ("llo", "it to him/her"), ("lla", "it(f.) to him/her"), ("cho", "it to you"),
        ("cha", "it(f.) to you"), ("me", "me / to me"), ("te", "you (CD)"), ("se", "refl. / passive"),
        ("lo", "it/him (-r/-s + o)"), ("la", "it/her (-r/-s + a)"), ("no", "it/him (diphth. + o)"),
        ("na", "it/her (diphth. + a)")
    ]

    static let persInfRules: [PersInfRule] = [
        PersInfRule(suffix: "rmos", features: ["form": "pers_inf", "per": "1", "num": "pl"], label: "pers. inf. 1pl"),
        PersInfRule(suffix: "rdes", features: ["form": "pers_inf", "per": "2", "num": "pl"], label: "pers. inf. 2pl"),
        PersInfRule(suffix: "ren", features: ["form": "pers_inf", "per": "3", "num": "pl"], label: "pers. inf. 3pl"),
        PersInfRule(suffix: "res", features: ["form": "pers_inf", "per": "2", "num": "sg"], label: "pers. inf. 2sg")
    ]

    static let verbSuffixRules: [VerbSuffixRule] = V2GrammarPackHelper.parseTableRows(
        """
        ara|ar|tense=pqp|gl:tense:PQP|pluperf. (-ra)
        era|er|tense=pqp|gl:tense:PQP|pluperf. (-ra)
        ira|ir|tense=pqp|gl:tense:PQP|pluperf. (-ra)
        aran|ar|tense=pqp,per=3,num=pl|gl:tense:PQP|pluperf. 3pl
        eran|er|tense=pqp,per=3,num=pl|gl:tense:PQP|pluperf. 3pl
        ase|ar|mood=subj|gl:mood:SUBJ|impf. subj.
        ese|er|mood=subj|gl:mood:SUBJ|impf. subj.
        ise|ir|mood=subj|gl:mood:SUBJ|impf. subj.
        ando|ar|form=ger|gl:prog:estar_a|gerund
        endo|er|form=ger|gl:prog:estar_a|gerund
        indo|ir|form=ger|gl:prog:estar_a|gerund
        ados|ar|form=ptcp,num=pl|gl:tense:PRET|ptcp. pl
        adas|ar|form=ptcp,gen=f,num=pl|gl:tense:PRET|ptcp. f.pl
        idos|ir|form=ptcp,num=pl|gl:tense:PRET|ptcp. pl
        idas|ir|form=ptcp,gen=f,num=pl|gl:tense:PRET|ptcp. f.pl
        ado|ar|form=ptcp|gl:tense:PRET|ptcp.
        ada|ar|form=ptcp,gen=f|gl:tense:PRET|ptcp. f.
        ido|er|form=ptcp|gl:tense:PRET|ptcp.
        ida|er|form=ptcp,gen=f|gl:tense:PRET|ptcp. f.
        ido|ir|form=ptcp|gl:tense:PRET|ptcp.
        ida|ir|form=ptcp,gen=f|gl:tense:PRET|ptcp. f.
        aba|ar|tense=impf|gl:tense:IMPF|impf.
        aban|ar|tense=impf,per=3,num=pl|gl:tense:IMPF|impf. 3pl
        ían|er|tense=impf,per=3,num=pl|gl:tense:IMPF|impf. 3pl
        ía|er|tense=impf|gl:tense:IMPF|impf.
        ou|ar|tense=past,per=3,num=sg|gl:tense:PRET|pret. 3sg
        aron|ar|tense=past,per=3,num=pl|gl:tense:PRET|pret. 3pl
        eron|er|tense=past,per=3,num=pl|gl:tense:PRET|pret. 3pl
        iron|ir|tense=past,per=3,num=pl|gl:tense:PRET|pret. 3pl
        ei|ar|tense=past,per=1,num=sg|gl:tense:PRET|pret. 1sg
        amos|ar|tense=pres,per=1,num=pl|gl:tense:PRS|pres. 1pl
        emos|er|tense=pres,per=1,num=pl|gl:tense:PRS|pres. 1pl
        imos|ir|tense=pres,per=1,num=pl|gl:tense:PRS|pres. 1pl
        """
    ).map {
        VerbSuffixRule(
            suffix: $0[0], add: $0[1], features: V2GrammarPackHelper.parseFeatMap($0[2]), cardId: $0[3], label: $0[4]
        )
    }

    static let closedExactGl: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            o|det|o|the (m.sg) / him·it|def=def,gen=m,num=sg|gl:det:article
            a|det|o|the (f.sg) / to (prep.)|def=def,gen=f,num=sg|gl:det:article,gl:prep:core
            os|det|o|the (m.pl) / them|def=def,gen=m,num=pl|gl:det:article
            as|det|o|the (f.pl) / them|def=def,gen=f,num=pl|gl:det:article
            un|det|un|a / one (m.)|def=indef,gen=m,num=sg|gl:det:article
            unha|det|un|a / one (f.)|def=indef,gen=f,num=sg|gl:det:article
            uns|det|un|some (m.pl)|def=indef,gen=m,num=pl|gl:det:article
            unhas|det|un|some (f.pl)|def=indef,gen=f,num=pl|gl:det:article
            meu|det|meu|my (m.)|gen=m|gl:pron:che_te
            miña|det|meu|my (f.)|gen=f|gl:pron:che_te
            teu|det|teu|your (m.)|gen=m|gl:pron:che_te
            túa|det|teu|your (f.)|gen=f|gl:pron:che_te
            seu|det|seu|his/her/their (m.)|gen=m|gl:pron:che_te
            súa|det|seu|his/her/their (f.)|gen=f|gl:pron:che_te
            este|det|este|this (m.)|gen=m|gl:det:article
            esta|det|este|this (f.)|gen=f|gl:det:article
            ese|det|ese|that (m.)|gen=m|gl:det:article
            esa|det|ese|that (f.)|gen=f|gl:det:article
            iso|pron|iso|that (neut.)||gl:pron:che_te
            todo|det|todo|all / everything||gl:det:article
            toda|det|todo|all / whole (f.)|gen=f|gl:det:article
            todos|det|todo|all (m.pl)|num=pl|gl:det:article
            todas|det|todo|all (f.pl)|gen=f,num=pl|gl:det:article
            ningún|det|ningún|no / none at all|polarity=neg|gl:neg:non
            eu|pron|eu|I|per=1,num=sg|gl:pron:che_te
            ti|pron|ti|you (sg.)|per=2,num=sg|gl:pron:che_te
            el|pron|el|he|per=3,num=sg,gen=m|gl:pron:che_te
            ela|pron|ela|she|per=3,num=sg,gen=f|gl:pron:che_te
            nós|pron|nós|we / us|per=1,num=pl|gl:pron:che_te
            vós|pron|vós|you all|per=2,num=pl|gl:pron:che_te
            eles|pron|el|they (m.)|per=3,num=pl|gl:pron:che_te
            elas|pron|ela|they (f.)|per=3,num=pl,gen=f|gl:pron:che_te
            vostede|pron|vostede|you (formal sg.)|per=3,num=sg|gl:pron:che_te
            me|pron|eu|me / to me|per=1,num=sg|gl:clitic:enclitic
            te|pron|ti|you (direct obj. / refl.)|case=acc,per=2,num=sg|gl:pron:che_te
            che|pron|ti|to you (CI / solidarity!)|case=dat,per=2,num=sg|gl:clitic:solidarity,gl:pron:che_te
            vos|pron|vós|you pl. / solidarity|case=dat,per=2,num=pl|gl:clitic:solidarity,gl:pron:che_te
            lle|pron|el|to him/her (CI)|case=dat,per=3,num=sg|gl:clitic:enclitic
            lles|pron|el|to them (CI)|case=dat,per=3,num=pl|gl:clitic:enclitic
            mo|pron|eu|it to me (me + o)|per=1,num=sg|gl:clitic:enclitic
            cho|pron|ti|it to you (che + o)|per=2,num=sg|gl:clitic:enclitic,gl:pron:che_te
            se|conj_sub|se|if / refl. clitic||gl:conj:core,gl:clitic:enclitic
            que|conj_sub|que|that / which / what||gl:conj:core
            qué|pron|que|what?||gl:pron:che_te
            nada|pron|nada|nothing|polarity=neg|gl:neg:non
            ninguén|pron|ninguén|nobody|polarity=neg|gl:neg:non
            son|aux|ser|am / are (1sg/3pl)|tense=pres|gl:verb:ser_estar
            es|aux|ser|are (2sg)|tense=pres,per=2,num=sg|gl:verb:ser_estar
            é|aux|ser|is (3sg)|tense=pres,per=3,num=sg|gl:verb:ser_estar
            somos|aux|ser|are (1pl)|tense=pres,per=1,num=pl|gl:verb:ser_estar
            sodes|aux|ser|are (2pl)|tense=pres,per=2,num=pl|gl:verb:ser_estar
            era|aux|ser|was (impf.)|tense=impf|gl:tense:IMPF,gl:verb:ser_estar
            foi|aux|ser|was / went (3sg pret.)|tense=past,per=3,num=sg|gl:tense:PRET,gl:verb:ser_estar
            fun|verb|ir|went / was (1sg pret.)|tense=past,per=1,num=sg|gl:tense:PRET
            estou|aux|estar|am (state/loc 1sg)|tense=pres,per=1,num=sg|gl:verb:ser_estar
            estás|aux|estar|are (state/loc 2sg)|tense=pres,per=2,num=sg|gl:verb:ser_estar
            está|aux|estar|is (state/loc 3sg)|tense=pres,per=3,num=sg|gl:verb:ser_estar
            estamos|aux|estar|are (state/loc 1pl)|tense=pres,per=1,num=pl|gl:verb:ser_estar
            están|aux|estar|are (state/loc 3pl)|tense=pres,per=3,num=pl|gl:verb:ser_estar
            estaremos|aux|estar|will be (1pl fut.)|tense=fut,per=1,num=pl|gl:tense:FUT
            vou|verb|ir|go / am going to (1sg)|tense=pres,per=1,num=sg|gl:tense:FUT,gl:tense:PRS
            vas|verb|ir|go (2sg)|tense=pres,per=2,num=sg|gl:tense:PRS
            vai|verb|ir|goes (3sg)|tense=pres,per=3,num=sg|gl:tense:PRS
            imos|verb|ir|go / let’s go (1pl)|tense=pres,per=1,num=pl|gl:tense:PRS
            van|verb|ir|go (3pl)|tense=pres,per=3,num=pl|gl:tense:PRS
            irei|verb|ir|will go (1sg fut.)|tense=fut,per=1,num=sg|gl:tense:FUT
            teño|verb|ter|have (1sg)|tense=pres,per=1,num=sg|gl:tense:PRS
            tes|verb|ter|have (2sg)|tense=pres,per=2,num=sg|gl:tense:PRS
            ten|verb|ter|has (3sg)|tense=pres,per=3,num=sg|gl:tense:PRS
            temos|verb|ter|have (1pl)|tense=pres,per=1,num=pl|gl:tense:PRS
            sei|verb|saber|I know (1sg)|tense=pres,per=1,num=sg|gl:tense:PRS
            fai|verb|facer|does / makes (3sg)|tense=pres,per=3,num=sg|gl:tense:PRS
            fixen|verb|facer|did / made (1sg pret.)|tense=past,per=1,num=sg|gl:tense:PRET
            fixera|verb|facer|had done (pluperf.!)|tense=pqp|gl:tense:PQP
            dixo|verb|dicir|said (3sg pret.)|tense=past,per=3,num=sg|gl:tense:PRET
            dixera|verb|dicir|had said (pluperf.!)|tense=pqp|gl:tense:PQP
            vés|verb|vir|you come (2sg)|tense=pres,per=2,num=sg|gl:tense:PRS
            veñas|verb|vir|you come (2sg subj.)|mood=subj,per=2,num=sg|gl:mood:SUBJ
            puidese|verb|poder|could (impf. subj.)|mood=subj|gl:mood:SUBJ
            podería|verb|poder|could / would be able|mood=cond|gl:mood:COND
            podes|verb|poder|can (2sg)|tense=pres,per=2,num=sg|gl:tense:PRS
            le|verb|ler|reads (3sg)|tense=pres,per=3,num=sg|gl:tense:PRS
            hai|verb|haber|there is / are|tense=pres|gl:tense:PRS
            de|prep|de|of / from||gl:prep:core
            en|prep|en|in / on / at||gl:prep:core
            por|prep|por|for / by / through||gl:prep:core
            para|prep|para|for / in order to||gl:prep:core
            con|prep|con|with||gl:prep:core
            sen|prep|sen|without||gl:prep:core
            ata|prep|ata|until / up to||gl:prep:core
            deica|prep|deica|until (Galician!)||gl:prep:core
            dende|prep|dende|from / since||gl:prep:core
            desde|prep|desde|from / since||gl:prep:core
            sobre|prep|sobre|on / over / about||gl:prep:core
            entre|prep|entre|between / among||gl:prep:core
            antes|adv|antes|before||gl:pos:adv
            e|conj|e|and||gl:conj:core
            ou|conj|ou|or||gl:conj:core
            pero|conj|pero|but||gl:conj:core
            mais|conj|mais|but||gl:conj:core
            cando|conj_sub|cando|when||gl:conj:core
            porque|conj_sub|porque|because||gl:conj:core
            non|adv|non|not / no (+ proclisis!)|polarity=neg|gl:neg:non
            ben|adv|ben|well / fine / okay||gl:pos:adv
            moi|adv|moi|very||gl:pos:adv
            moito|adv|moito|much / a lot||gl:pos:adv
            máis|adv|máis|more / most||gl:pos:adv
            mellor|adj|mellor|better / best||gl:pos:adj
            xa|adv|xa|already / now||gl:pos:adv
            aínda|adv|aínda|still / yet||gl:pos:adv
            sempre|adv|sempre|always||gl:pos:adv
            tamén|adv|tamén|also / too||gl:pos:adv
            hoxe|adv|hoxe|today||gl:pos:adv
            mañá|adv|mañá|tomorrow / morning||gl:pos:adv
            onte|adv|onte|yesterday||gl:pos:adv
            agora|adv|agora|now||gl:pos:adv
            aquí|adv|aquí|here||gl:pos:adv
            logo|adv|logo|soon / then / later||gl:pos:adv
            tal|pron|tal|such (Que tal?)||gl:pos:adv
            ola|intj|ola|hi / hello!||gl:pos:adv
            boas|intj|bo|hey there! / good (f.pl)|gen=f,num=pl|gl:pos:adj
            bos|adj|bo|good (m.pl)|gen=m,num=pl|gl:pos:adj
            bo|adj|bo|good (m.sg)|gen=m,num=sg|gl:pos:adj
            boa|adj|bo|good (f.sg)|gen=f,num=sg|gl:pos:adj
            grazas|intj|grazas|thanks / thank you!||gl:pos:adv
            morriña|noun|morriña|Galician longing / homesickness|gen=f,num=sg|gl:pos:noun
            riquiño|adj|riquiño|sweet / lovely (Galician!)|gen=m|gl:pos:adj
            riquiña|adj|riquiño|sweet / lovely (f.)|gen=f|gl:pos:adj
            mecachis|intj|mecachis|darn! / goodness!||gl:pos:adv
            carallo|intj|carallo|wow / goodness (colloq.)||gl:pos:adv
            vale|intj|vale|okay! / sounds good!||gl:pos:adv
            xenial|adj|xenial|awesome! / brilliant!||gl:pos:adj
            oh|intj|oh|hey / man (Galician!)||gl:pos:adv
            chachi|adj|chachi|cool! / neat!||gl:pos:adj
            listo|adj|listo|ready / clever (m.sg)|gen=m,num=sg|gl:pos:adj
            lista|adj|listo|ready / clever (f.sg)|gen=f,num=sg|gl:pos:adj
            listos|adj|listo|ready / clever (m.pl)|gen=m,num=pl|gl:pos:adj
            listas|adj|listo|ready / clever (f.pl)|gen=f,num=pl|gl:pos:adj
            preocupar|verb|preocupar|to worry|form=inf|gl:tense:PRS
            preocupes|verb|preocupar|worry (2sg subj.)|mood=subj,per=2,num=sg|gl:mood:SUBJ,gl:mood:IMP
            preocupa|verb|preocupar|worries (3sg pres.)|tense=pres,per=3,num=sg|gl:tense:PRS
            """
        ).map { p in
            (
                p[0],
                ClosedSpec(
                    pos: p[1], lemma: p[2], gloss: p[3],
                    features: V2GrammarPackHelper.parseFeatMap(p[4]),
                    cardIds: p[5].split(separator: ",").map(String.init)
                )
            )
        }
    )

    private static let estarAVerbs: Set<String> = ["estou", "estás", "está", "estamos", "están", "estaba"]

    static func foldGl(_ s: String) -> String {
        let trimmed = s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        var out = ""
        for ch in trimmed {
            if ch.isASCII || ch == "ñ" {
                out.append(ch)
            } else {
                out.append(V2GrammarPackHelper.stripNonSpacingMarks(String(ch)))
            }
        }
        return out
    }

    static func humanGlFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        applyFormTenseMood(parts: parts, f: &f, cards: &cards)
        applyAgr(parts: parts, f: &f)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let tmf = f["tense"] ?? f["mood"] ?? f["form"] ?? ""
        let lbl = [f["gen"] ?? "", perNum, tmf].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyFormTenseMood(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("PERS_INF") {
            f["form"] = "pers_inf"
            cards.append("gl:verb:pers_inf")
        } else if parts.contains("NFIN") {
            f["form"] = "inf"
        }
        if parts.contains("PQP") {
            f["tense"] = "pqp"
            cards.append("gl:tense:PQP")
        } else if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("gl:mood:SUBJ")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("gl:mood:COND")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("gl:mood:IMP")
        } else if parts.contains("IPFV") {
            f["tense"] = "impf"
            cards.append("gl:tense:IMPF")
        } else if parts.contains("PRET") || parts.contains("PST") {
            f["tense"] = "past"
            cards.append("gl:tense:PRET")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("gl:tense:FUT")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("gl:tense:PRS")
        }
        if parts.contains("V.PTCP") {
            f["form"] = "ptcp"
        } else if parts.contains("GER") {
            f["form"] = "ger"
            cards.append("gl:prog:estar_a")
        }
    }

    private static func applyAgr(parts: Set<String>, f: inout [String: String]) {
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("MASC") { f["gen"] = "m" } else if parts.contains("FEM") { f["gen"] = "f" }
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let low = raw.lowercased()
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            let lem = p?.lemma ?? ""
            detectTokenBrackets(raw: raw, wi: wi, lem: lem, feats: feats, out: &out)
            detectSpanBrackets(
                tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, low: low, feats: feats, out: &out
            )
        }
        return out
    }

    private static func detectTokenBrackets(
        raw: String, wi: Int, lem: String, feats: [String: String], out: inout [ClauseBracket]
    ) {
        if feats["form"] == "pers_inf" {
            out.append(
                ClauseBracket(
                    type: "personal_infinitive_gl", shortLabel: "personal inf.",
                    label: "Personal infinitive (\(raw) ← \(lem))", surface: raw,
                    explanation:
                        "Galician conjugates the infinitive itself for person & number (absent from Spanish!).",
                    startIdx: wi, endIdx: wi
                )
            )
        }
        if let encl = feats["enclitic"], !encl.isEmpty {
            let expl =
                "Galician attaches object clitic “\(encl)” directly onto the end of “\(lem)” with no hyphen!"
            out.append(
                ClauseBracket(
                    type: "enclitic_verb_gl", shortLabel: "enclitic",
                    label: "Hyphen-free enclitic (\(raw))", surface: raw,
                    explanation: expl, startIdx: wi, endIdx: wi
                )
            )
        }
        if let contr = feats["contr"], !contr.isEmpty {
            out.append(
                ClauseBracket(
                    type: "contraction_gl", shortLabel: contr,
                    label: "Galician contraction (\(raw) = \(contr))", surface: raw,
                    explanation: "Obligatory Galician contraction: \(contr) → \(raw).",
                    startIdx: wi, endIdx: wi
                )
            )
        }
        if feats["tense"] == "pqp" {
            let expl =
                "Galician uses synthetic -ra directly as indicative pluperfect ('had done') with zero "
                + "compound haber past!"
            out.append(
                ClauseBracket(
                    type: "synthetic_pluperfect_gl", shortLabel: "pluperfect -ra",
                    label: "Synthetic pluperfect (\(raw) ← \(lem))", surface: raw,
                    explanation: expl, startIdx: wi, endIdx: wi
                )
            )
        }
    }

    private static func detectSpanBrackets(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, raw: String, low: String,
        feats: [String: String], out: inout [ClauseBracket]
    ) {
        if feats["solidarity"] == "yes" {
            let stI = k > 0 ? wordIdxs[k - 1] : wi
            let enI = k + 1 < wordIdxs.count ? wordIdxs[k + 1] : wi
            let surf = "\(tokens[stI].raw) \(raw) \(tokens[enI].raw)"
            out.append(
                ClauseBracket(
                    type: "solidarity_dative_gl", shortLabel: "solidarity che",
                    label: "Solidarity dative (\(surf))", surface: surf,
                    explanation: "Galician solidarity dative che/vos warmly pulls the listener into the sentence!",
                    startIdx: stI, endIdx: enI
                )
            )
        }
        if estarAVerbs.contains(low) && k + 2 < wordIdxs.count
            && tokens[wordIdxs[k + 1]].raw.lowercased() == "a"
        {
            let wk = wordIdxs[k + 2]
            let rk = tokens[wk].raw
            out.append(
                ClauseBracket(
                    type: "estar_a_prog_gl", shortLabel: "estar a + inf.",
                    label: "Galician progressive (\(raw) a \(rk))", surface: "\(raw) a \(rk)",
                    explanation: "Atlantic progressive construction estar a + infinitive.",
                    startIdx: wi, endIdx: wk
                )
            )
        }
    }
}
