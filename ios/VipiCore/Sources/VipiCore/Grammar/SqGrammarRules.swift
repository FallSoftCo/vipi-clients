import Foundation

/// Static Albanian (`sq`) postposed definite articles, preposed linking articles (`i/e/të/së`), admirative
/// (`habitore`), `të`-subjunctive, and Tosk/Gheg rules.
enum SqGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct FusedCliticSpec: Sendable {
        let lemma: String
        let gloss: String
        let sublabel: String
        let pairs: [(form: String, gloss: String)]
    }

    struct AdmirSpec: Sendable {
        let lemma: String
        let pos: String
        let gloss: String
        let perNum: String
    }

    struct DefSuffixRule: Sendable {
        let suffix: String
        let label: String
        let features: [String: String]
        let adds: [String]
    }

    struct VerbFallbackRule: Sendable {
        let suffix: String
        let features: [String: String]
        let label: String
        let vends: [String]
    }

    struct DerivFallbackRule: Sendable {
        let suffix: String
        let pos: String
        let dropChars: Int
        let addStr: String
        let features: [String: String]
        let label: String
        let cardId: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexSq = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÇËçë]++(?:['’][A-Za-zÇËçë]++)*+(?:-[A-Za-zÇËçë]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÇËçë]"#)

    static let fusedClitics: [String: FusedCliticSpec] = [
        "ma": FusedCliticSpec(
            lemma: "më", gloss: "it to me (më+e)", sublabel: "1sg.dat + 3sg.acc",
            pairs: [("më", "to me"), ("e", "it/him/her")]
        ),
        "ta": FusedCliticSpec(
            lemma: "të", gloss: "it to you (të+e)", sublabel: "2sg.dat + 3sg.acc",
            pairs: [("të", "to you"), ("e", "it/him/her")]
        ),
        "ia": FusedCliticSpec(
            lemma: "i", gloss: "it to him/her (i+e)", sublabel: "3sg.dat + 3sg.acc",
            pairs: [("i", "to him/her"), ("e", "it/him/her")]
        ),
        "ua": FusedCliticSpec(
            lemma: "u", gloss: "it to them (u+e)", sublabel: "3pl.dat + 3sg.acc",
            pairs: [("u", "to them"), ("e", "it/him/her")]
        ),
        "jua": FusedCliticSpec(
            lemma: "ju", gloss: "it to you all (ju+e)", sublabel: "2pl.dat + 3sg.acc",
            pairs: [("ju", "to you pl."), ("e", "it/him/her")]
        ),
        "m'i": FusedCliticSpec(
            lemma: "më", gloss: "them to me (më+i)", sublabel: "1sg.dat + 3pl.acc",
            pairs: [("më", "to me"), ("i", "them")]
        ),
        "t'i": FusedCliticSpec(
            lemma: "të", gloss: "them to you (të+i)", sublabel: "2sg.dat + 3pl.acc",
            pairs: [("të", "to you"), ("i", "them")]
        )
    ]

    static let admirativeForms: [String: AdmirSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            paskam|kam|verb|1sg admirative (oh, I have!)|1sg
            paske|kam|verb|2sg admirative (oh, you have!)|2sg
            paska|kam|verb|3sg admirative (turns out to have!)|3sg
            paskemi|kam|verb|1pl admirative (oh, we have!)|1pl
            paskeni|kam|verb|2pl admirative (oh, you all have!)|2pl
            paskan|kam|verb|3pl admirative (turns out they have!)|3pl
            qenkam|jam|aux|1sg admirative (wow, I really am!)|1sg
            qenke|jam|aux|2sg admirative (oh, you really are!)|2sg
            qenka|jam|aux|3sg admirative (wow, it turns out to be!)|3sg
            qenkemi|jam|aux|1pl admirative (wow, we really are!)|1pl
            qenkeni|jam|aux|2pl admirative (oh, you all are!)|2pl
            qenkan|jam|aux|3pl admirative (turns out they are!)|3pl
            ditkam|di|verb|1sg admirative (oh, I know!)|1sg
            ditke|di|verb|2sg admirative (oh, you know!)|2sg
            ditka|di|verb|3sg admirative (turns out he/she knows!)|3sg
            ardhka|vij|verb|3sg admirative (oh, actually came!)|3sg
            ardhkan|vij|verb|3pl admirative (oh, they came!)|3pl
            bëka|bëj|verb|3sg admirative (oh, actually makes/does!)|3sg
            bëke|bëj|verb|2sg admirative (oh, you do!)|2sg
            shkuaka|shkoj|verb|3sg admirative (oh, actually goes!)|3sg
            dashka|dua|verb|3sg admirative (oh, actually wants!)|3sg
            folka|flas|verb|3sg admirative (oh, actually speaks!)|3sg
            pasur|kam|verb|past participle of kam|ptcp
            """
        ).map { ($0[0], AdmirSpec(lemma: $0[1], pos: $0[2], gloss: $0[3], perNum: $0[4])) }
    )

    static let admirEndings = ["kam", "ke", "ka", "kemi", "keni", "kan"]

    static let defSuffixes: [DefSuffixRule] = [
        DefSuffixRule(
            suffix: "ave", label: "pl gen/dat/abl def.",
            features: ["num": "pl", "case": "dat", "def": "def"], adds: ["a", "ë", ""]
        ),
        DefSuffixRule(
            suffix: "eve", label: "pl gen/dat/abl def.",
            features: ["num": "pl", "case": "dat", "def": "def"], adds: ["e", "ë", ""]
        ),
        DefSuffixRule(
            suffix: "ve", label: "pl gen/dat/abl def.",
            features: ["num": "pl", "case": "dat", "def": "def"], adds: ["", "ë"]
        ),
        DefSuffixRule(
            suffix: "ën", label: "f.acc.sg def.",
            features: ["num": "sg", "gen": "f", "case": "acc", "def": "def"], adds: ["ë", ""]
        ),
        DefSuffixRule(
            suffix: "in", label: "m.acc.sg def.",
            features: ["num": "sg", "gen": "m", "case": "acc", "def": "def"], adds: ["", "ër", "ël", "ë"]
        ),
        DefSuffixRule(
            suffix: "un", label: "m.acc.sg def.",
            features: ["num": "sg", "gen": "m", "case": "acc", "def": "def"], adds: [""]
        ),
        DefSuffixRule(
            suffix: "në", label: "f.acc.sg def.",
            features: ["num": "sg", "gen": "f", "case": "acc", "def": "def"], adds: [""]
        ),
        DefSuffixRule(
            suffix: "it", label: "m.gen/dat/abl.sg def.",
            features: ["num": "sg", "gen": "m", "case": "gen", "def": "def"], adds: ["", "ër", "ël"]
        ),
        DefSuffixRule(
            suffix: "ut", label: "m.gen/dat/abl.sg def.",
            features: ["num": "sg", "gen": "m", "case": "gen", "def": "def"], adds: [""]
        ),
        DefSuffixRule(
            suffix: "ës", label: "f.gen/dat/abl.sg def.",
            features: ["num": "sg", "gen": "f", "case": "gen", "def": "def"], adds: ["ë", ""]
        ),
        DefSuffixRule(
            suffix: "së", label: "f.gen/dat/abl.sg def.",
            features: ["num": "sg", "gen": "f", "case": "gen", "def": "def"], adds: [""]
        ),
        DefSuffixRule(
            suffix: "ja", label: "f.nom.sg def.",
            features: ["num": "sg", "gen": "f", "case": "nom", "def": "def"], adds: ["", "e"]
        ),
        DefSuffixRule(
            suffix: "të", label: "pl def.",
            features: ["num": "pl", "case": "nom", "def": "def"], adds: [""]
        ),
        DefSuffixRule(
            suffix: "i", label: "m.nom.sg def.",
            features: ["num": "sg", "gen": "m", "case": "nom", "def": "def"], adds: ["", "ër", "ël", "ë"]
        ),
        DefSuffixRule(
            suffix: "u", label: "m.nom.sg def.",
            features: ["num": "sg", "gen": "m", "case": "nom", "def": "def"], adds: [""]
        ),
        DefSuffixRule(
            suffix: "a", label: "f.nom.sg def.",
            features: ["num": "sg", "gen": "f", "case": "nom", "def": "def"], adds: ["ë", ""]
        ),
        DefSuffixRule(
            suffix: "t", label: "pl def.",
            features: ["num": "pl", "case": "nom", "def": "def"], adds: [""]
        )
    ]

    static let articulatedAdjs: Set<String> = [
        "mirë", "mira", "madh", "madhe", "mëdha", "mëdhenj", "vogël", "vogla", "vegjël",
        "ri", "re", "rinj", "reja", "vjetër", "bukur", "bukura", "bukurë", "gjatë", "shkurtër",
        "lartë", "larta", "gjerë", "gjera", "vështirë", "lehtë", "fortë", "butë", "nxehtë",
        "ftohtë", "ngrohtë", "pastër", "bardhë", "zi", "zezë", "kuq", "kuqe", "kaltër",
        "gjelbër", "rëndësishëm", "rëndësishme", "dukshëm", "dukshme", "nevojshëm",
        "nevojshme", "mundshëm", "mundshme", "saktë", "drejtë", "vërtetë", "plotë", "parë",
        "dytë", "tretë", "fundit", "vetëm", "lumtur", "gëzuar", "lodhur", "hapur", "mbyllur",
        "shkruar", "përgatitur"
    ]

    static let prepCases: Set<String> = [
        "në", "me", "për", "pa", "mbi", "nën", "nëpër", "deri", "nga", "te", "tek", "prej",
        "afër", "larg", "para", "pas", "gjatë", "rreth", "kundër", "sipas"
    ]

    static let ghegParticiples: Set<String> = [
        "ba", "shku", "pa", "than", "ardh", "fol", "punu", "lexu", "hangër", "pi", "marr",
        "dhan", "gjet", "kthy"
    ]

    static let ghegMap: [String: (lemma: String, gloss: String)] = [
        "ba": ("bëj", "do / make"), "shku": ("shkoj", "go"), "pa": ("shoh", "see"),
        "than": ("them", "say"), "ardh": ("vij", "come"), "fol": ("flas", "speak"),
        "punu": ("punoj", "work"), "lexu": ("lexoj", "read")
    ]

    static let closedExactSq: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            jam|aux|jam|am|tense=pres,per=1,num=sg|sq:tense:PRS
            je|aux|jam|are (2sg)|tense=pres,per=2,num=sg|sq:tense:PRS
            është|aux|jam|is|tense=pres,per=3,num=sg|sq:tense:PRS
            jemi|aux|jam|are (1pl)|tense=pres,per=1,num=pl|sq:tense:PRS
            jeni|aux|jam|are (2pl/Ju)|tense=pres,per=2,num=pl|sq:tense:PRS
            janë|aux|jam|are (3pl)|tense=pres,per=3,num=pl|sq:tense:PRS
            isha|aux|jam|was (1sg impf.)|tense=impf,per=1,num=sg|sq:tense:IMPF
            ishe|aux|jam|were (2sg impf.)|tense=impf,per=2,num=sg|sq:tense:IMPF
            ishte|aux|jam|was (3sg impf.)|tense=impf,per=3,num=sg|sq:tense:IMPF
            ishim|aux|jam|were (1pl impf.)|tense=impf,per=1,num=pl|sq:tense:IMPF
            ishin|aux|jam|were (3pl impf.)|tense=impf,per=3,num=pl|sq:tense:IMPF
            jetë|aux|jam|be (3sg subj.)|mood=subj,per=3,num=sg|sq:mood:subj
            jenë|aux|jam|be (3pl subj.)|mood=subj,per=3,num=pl|sq:mood:subj
            kam|aux|kam|have (1sg)|tense=pres,per=1,num=sg|sq:tense:PRS,sq:tense:PERF
            ke|aux|kam|have (2sg)|tense=pres,per=2,num=sg|sq:tense:PRS,sq:tense:PERF
            ka|aux|kam|has / there is|tense=pres,per=3,num=sg|sq:tense:PRS,sq:tense:PERF
            kemi|aux|kam|have (1pl)|tense=pres,per=1,num=pl|sq:tense:PRS,sq:tense:PERF
            keni|aux|kam|have (2pl/Ju)|tense=pres,per=2,num=pl|sq:tense:PRS,sq:tense:PERF
            kanë|aux|kam|have (3pl)|tense=pres,per=3,num=pl|sq:tense:PRS,sq:tense:PERF
            kisha|aux|kam|had (1sg impf.)|tense=impf,per=1,num=sg|sq:tense:IMPF
            kishte|aux|kam|had (3sg impf.)|tense=impf,per=3,num=sg|sq:tense:IMPF
            ketë|aux|kam|have (3sg subj.)|mood=subj,per=3,num=sg|sq:mood:subj
            së|det|i|linking art. (f.gen/dat def.)|gen=f,case=gen,def=def|sq:art:linker
            një|det|një|a / an / one|def=indef|sq:pos:noun
            më|pron|unë|me / to me / more|per=1,num=sg|sq:clitic:obj
            na|pron|ne|us / to us (clitic)|per=1,num=pl|sq:clitic:obj
            u|part|u|medio-passive past clitic|voice=mpass|sq:voice:mid,sq:clitic:obj
            do|part|do|will (future particle)|tense=fut|sq:tense:FUT,sq:mood:subj
            po|part|po|yes / progressive marker||sq:tense:PRS,sq:pos:adv
            nuk|part|nuk|not (factual)|polarity=neg|sq:neg:nuk_mos
            s'|part|nuk|not (clitic)|polarity=neg|sq:neg:nuk_mos
            mos|part|mos|don’t / not (subj./imp.)|polarity=neg|sq:neg:nuk_mos,sq:mood:IMP
            jo|part|jo|no|polarity=neg|sq:neg:nuk_mos
            a|part|a|question particle / or|mood=int|sq:pos:adv
            unë|pron|unë|I|case=nom,per=1,num=sg|sq:pron:core,sq:case:NOM
            ti|pron|ti|you (sg.)|case=nom,per=2,num=sg|sq:pron:core,sq:case:NOM
            ty|pron|ti|you (obj.)|case=acc,per=2,num=sg|sq:pron:core,sq:case:ACC
            mua|pron|unë|me (tonic obj.)|case=acc,per=1,num=sg|sq:pron:core,sq:case:ACC
            ai|pron|ai|he / that (m.)|case=nom,per=3,num=sg,gen=m|sq:pron:core
            ajo|pron|ajo|she / that (f.)|case=nom,per=3,num=sg,gen=f|sq:pron:core
            ne|pron|ne|we|case=nom,per=1,num=pl|sq:pron:core
            ju|pron|ju|you (pl./polite Ju)|per=2,num=pl|sq:pron:core
            ata|pron|ata|they (m./mixed)|per=3,num=pl,gen=m|sq:pron:core
            ato|pron|ato|they (f.)|per=3,num=pl,gen=f|sq:pron:core
            ky|det|ky|this (m.)|gen=m,num=sg|sq:pron:core
            kjo|det|kjo|this (f.)|gen=f,num=sg|sq:pron:core
            këtë|det|ky|this (acc.)|case=acc,num=sg|sq:pron:core,sq:case:ACC
            im|det|im|my (m.)|gen=m,num=sg|sq:pron:core
            ime|det|im|my (f.)|gen=f,num=sg|sq:pron:core
            tim|det|im|my (m.obl.)|gen=m,case=acc|sq:pron:core
            tij|pron|ai|his (gen.)|case=gen,gen=m|sq:pron:core,sq:case:GEN_DAT
            saj|pron|ajo|her / hers (gen.)|case=gen,gen=f|sq:pron:core,sq:case:GEN_DAT
            çfarë|pron|çfarë|what||sq:pron:core
            kush|pron|kush|who|case=nom|sq:pron:core
            cili|pron|cili|which / who (m.)||sq:pron:core
            gjë|noun|gjë|thing / anything|gen=f,num=sg|sq:pos:noun
            në|prep|në|in / at / to|gov_case=acc|sq:prep:core
            me|prep|me|with|gov_case=acc|sq:prep:core
            për|prep|për|for / about|gov_case=acc|sq:prep:core
            nga|prep|nga|from / toward (+Nom!)|gov_case=nom|sq:prep:core,sq:case:NOM
            te|prep|te|at (someone’s, +Nom!)|gov_case=nom|sq:prep:core,sq:case:NOM
            tek|prep|te|at (someone’s, +Nom!)|gov_case=nom|sq:prep:core,sq:case:NOM
            prej|prep|prej|from / of (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
            pa|prep|pa|without|gov_case=acc|sq:prep:core
            mbi|prep|mbi|on / over|gov_case=acc|sq:prep:core
            nën|prep|nën|under|gov_case=acc|sq:prep:core
            afër|prep|afër|near (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
            para|prep|para|before / in front (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
            pas|prep|pas|after / behind (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
            gjatë|prep|gjatë|during (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
            rreth|prep|rreth|around / about (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
            deri|prep|deri|until / up to|gov_case=acc|sq:prep:core
            dhe|conj|dhe|and||sq:conj:core
            edhe|conj|edhe|and / also||sq:conj:core
            por|conj|por|but||sq:conj:core
            ose|conj|ose|or||sq:conj:core
            që|conj_sub|që|that / who / which||sq:conj:core
            se|conj_sub|se|that / because / than||sq:conj:core
            sepse|conj_sub|sepse|because||sq:conj:core
            kur|conj_sub|kur|when||sq:conj:core
            nëse|conj_sub|nëse|if||sq:conj:core
            ndërsa|conj_sub|ndërsa|while / whereas||sq:conj:core
            si|adv|si|how / like / as||sq:pos:adv
            ku|adv|ku|where||sq:pos:adv
            sa|adv|sa|how much / how!||sq:pos:adv
            pse|adv|pse|why||sq:pos:adv
            këtu|adv|këtu|here||sq:pos:adv
            atje|adv|atje|there||sq:pos:adv
            tani|adv|tani|now||sq:pos:adv
            sot|adv|sot|today||sq:pos:adv
            nesër|adv|nesër|tomorrow||sq:pos:adv
            dje|adv|dje|yesterday||sq:pos:adv
            shumë|adv|shumë|very / much||sq:pos:adv
            mirë|adv|mirë|well / good||sq:pos:adv
            bukur|adv|bukur|nicely / beautifully||sq:pos:adv
            herët|adv|herët|early||sq:pos:adv
            shpejt|adv|shpejt|quickly||sq:pos:adv
            çdo|det|çdo|every / each||sq:pron:core
            o|intj|o|oh! (vocative marker)||sq:register:gheg
            faleminderit|intj|faleminderit|thank you!||sq:pos:adv
            çkemi|intj|çkemi|hey, what’s up?!||sq:register:gheg
            tung|intj|tung|hi / bye (Gheg)||sq:register:gheg
            mirëmëngjes|intj|mirëmëngjes|good morning||sq:pos:adv
            mirëdita|intj|mirëdita|good afternoon||sq:pos:adv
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

    static let verbFallbacks: [VerbFallbackRule] = [
        VerbFallbackRule(
            suffix: "oni", features: ["per": "2", "num": "pl", "tense": "pres"], label: "2pl/imp", vends: ["oj"]
        ),
        VerbFallbackRule(
            suffix: "eni", features: ["per": "2", "num": "pl", "tense": "pres"], label: "2pl/imp",
            vends: ["ej", "j", ""]
        ),
        VerbFallbackRule(
            suffix: "ni", features: ["per": "2", "num": "pl", "mood": "imp"], label: "2pl/imp", vends: ["", "j"]
        ),
        VerbFallbackRule(
            suffix: "ojnë", features: ["per": "3", "num": "pl", "tense": "pres"], label: "3pl pres", vends: ["oj"]
        ),
        VerbFallbackRule(
            suffix: "ejnë", features: ["per": "3", "num": "pl", "tense": "pres"], label: "3pl pres", vends: ["ej"]
        ),
        VerbFallbackRule(
            suffix: "jmë", features: ["per": "1", "num": "pl", "tense": "pres"], label: "1pl pres", vends: ["j"]
        ),
        VerbFallbackRule(
            suffix: "ova", features: ["per": "1", "num": "sg", "tense": "aor"], label: "1sg aor", vends: ["oj"]
        ),
        VerbFallbackRule(
            suffix: "ove", features: ["per": "2", "num": "sg", "tense": "aor"], label: "2sg aor", vends: ["oj"]
        ),
        VerbFallbackRule(
            suffix: "oi", features: ["per": "3", "num": "sg", "tense": "aor"], label: "3sg aor", vends: ["oj"]
        ),
        VerbFallbackRule(
            suffix: "uam", features: ["per": "1", "num": "pl", "tense": "aor"], label: "1pl aor", vends: ["oj"]
        ),
        VerbFallbackRule(
            suffix: "uan", features: ["per": "3", "num": "pl", "tense": "aor"], label: "3pl aor", vends: ["oj"]
        ),
        VerbFallbackRule(suffix: "uar", features: ["form": "ptcp"], label: "participle", vends: ["oj"]),
        VerbFallbackRule(
            suffix: "hem", features: ["per": "1", "num": "sg", "voice": "mpass"], label: "1sg mpass",
            vends: ["j", "oj", ""]
        ),
        VerbFallbackRule(
            suffix: "het", features: ["per": "3", "num": "sg", "voice": "mpass"], label: "3sg mpass",
            vends: ["j", "oj", ""]
        ),
        VerbFallbackRule(
            suffix: "hen", features: ["per": "3", "num": "pl", "voice": "mpass"], label: "3pl mpass",
            vends: ["j", "oj", ""]
        )
    ]

    static let derivFallbacks: [DerivFallbackRule] = V2GrammarPackHelper.parseTableRows(
        """
        imeve|noun|3||num=pl,case=dat,def=def|pl.obl def.|sq:def:article
        imet|noun|2||num=pl,def=def|pl def.|sq:def:article
        imin|noun|2||num=sg,case=acc,def=def|acc.sg def.|sq:def:article
        imit|noun|2||num=sg,case=gen,def=def|gen/dat.sg def.|sq:def:article
        imi|noun|1||num=sg,case=nom,def=def|nom.sg def.|sq:def:article
        ime|noun|1||num=pl,def=indef|pl indef.|sq:pos:noun
        im|noun|0||num=sg,def=indef|verbal noun|sq:pos:noun
        izmi|noun|1|ëm|num=sg,def=def|m.sg def.|sq:def:article
        izmin|noun|2|ëm|num=sg,case=acc,def=def|m.acc def.|sq:def:article
        izmit|noun|2|ëm|num=sg,case=gen,def=def|m.gen def.|sq:def:article
        izëm|noun|0||num=sg,def=indef|abstract noun|sq:pos:noun
        sinë|noun|2||num=sg,gen=f,case=acc,def=def|f.acc def.|sq:def:article
        sisë|noun|2||num=sg,gen=f,case=gen,def=def|f.gen def.|sq:def:article
        sia|noun|1||num=sg,gen=f,case=nom,def=def|f.nom def.|sq:def:article
        ike|adj|1||gen=f|f./pl adj|sq:pos:adj
        ikë|adj|1||gen=f|f./pl adj|sq:pos:adj
        ik|adj|0|||adj (-ik)|sq:pos:adj
        ore|adj|1||gen=f|f./pl adj|sq:pos:adj
        ale|adj|1||gen=f|f./pl adj|sq:pos:adj
        ive|adj|1||gen=f|f./pl adj|sq:pos:adj
        shme|adj|4|shëm|gen=f|f./pl adj|sq:pos:adj
        shëm|adj|0|||adj (-shëm)|sq:pos:adj
        isht|adv|0|||adv (-isht)|sq:pos:adv
        """
    ).map { p in
        DerivFallbackRule(
            suffix: p[0], pos: p[1], dropChars: Int(p[2]) ?? 0, addStr: p[3],
            features: V2GrammarPackHelper.parseFeatMap(p[4]), label: p[5], cardId: p[6]
        )
    }

    private static let caseMap: [(String, String)] = [
        ("NOM", "sq:case:NOM"), ("ACC", "sq:case:ACC"), ("GEN", "sq:case:GEN_DAT"),
        ("DAT", "sq:case:GEN_DAT"), ("ABL", "sq:case:ABL")
    ]
    private static let cliticDoublingProns: Set<String> = ["më", "të", "i", "e", "na", "ju"]
    private static let nomPreps: Set<String> = ["nga", "te", "tek"]
    private static let nounPronPropn: Set<String> = ["noun", "pron", "propn"]

    static func foldSq(_ s: String) -> String {
        V2GrammarPackHelper.stripNonSpacingMarks(
            s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "’", with: "'")
        )
    }

    static func foldSqPhrase(_ s: String) -> String {
        foldSq(s).replacingOccurrences(of: "'", with: "")
    }

    static func humanSqFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("ADM") || parts.contains("ADMIR") {
            f["mood"] = "adm"
            cards.append("sq:mood:admirative")
        } else if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("sq:mood:subj")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("sq:mood:IMP")
        }
        if parts.contains("DEF") {
            f["def"] = "def"
            cards.append("sq:def:article")
        } else if parts.contains("NDEF") || parts.contains("INDF") {
            f["def"] = "indef"
        }
        if parts.contains("MPASS") || parts.contains("PASS") {
            f["voice"] = "mpass"
            cards.append("sq:voice:mid")
        }
        for (c, cid) in caseMap where parts.contains(c) {
            f["case"] = c.lowercased()
            cards.append(cid)
            break
        }
        applyTenseAndAgr(parts: parts, f: &f, cards: &cards)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let moodNonAdm = f["mood"] == "adm" ? "" : (f["mood"] ?? "")
        let lbl = [
            f["mood"] == "adm" ? "ADMIR" : "", f["case"] ?? "", f["def"] ?? "", f["gen"] ?? "",
            perNum, f["tense"] ?? moodNonAdm, f["voice"] == "mpass" ? "mpass" : ""
        ].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyTenseAndAgr(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("AOR") || (parts.contains("PST") && !parts.contains("IPFV")) {
            f["tense"] = "aor"
            cards.append("sq:tense:AOR")
        } else if parts.contains("IPFV") {
            f["tense"] = "impf"
            cards.append("sq:tense:IMPF")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("sq:tense:FUT")
        } else if parts.contains("PRS") && f["mood"] != "adm" && f["mood"] != "imp" {
            f["tense"] = "pres"
            cards.append("sq:tense:PRS")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("MASC") { f["gen"] = "m" } else if parts.contains("FEM") { f["gen"] = "f" }
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let low = raw.lowercased().replacingOccurrences(of: "’", with: "'")
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            detectAdmirDefAndLinker(
                tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, low: low, p: p, feats: feats, out: &out
            )
            detectClauseAndClitics(
                tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, low: low, p: p, feats: feats, out: &out
            )
        }
        return out
    }

    private static func detectAdmirDefAndLinker(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, raw: String, low: String,
        p: UniversalEntry?, feats: [String: String], out: inout [ClauseBracket]
    ) {
        let lem = p?.lemma ?? ""
        if feats["mood"] == "adm" {
            out.append(
                ClauseBracket(
                    type: "admirative_mood_sq", shortLabel: "admirative",
                    label: "Admirative mood / habitore (\(raw))", surface: raw,
                    explanation:
                        "Albanian admirative “\(raw)” (\(lem)) expresses surprise, wonder, or sudden realization!",
                    startIdx: wi, endIdx: wi
                )
            )
        }
        if feats["def"] == "def" && p?.pos == "noun" {
            out.append(
                ClauseBracket(
                    type: "postposed_definite_sq", shortLabel: "def. noun",
                    label: "Postposed definite article (\(raw))", surface: raw,
                    explanation: "Albanian glues the definite article onto the end of “\(lem)” → “\(raw)”.",
                    startIdx: wi, endIdx: wi
                )
            )
        }
        if (feats["role"] == "linking_article" || low == "së") && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let rj = tokens[wj].raw
            let p2 = tokens[wj].primary
            let kindLbl = p2.map { nounPronPropn.contains($0.pos) } == true ? "genitive" : "adjective"
            let expl =
                "Albanian linking article “\(raw)” agrees with the head noun to link \(kindLbl) “\(rj)”!"
            out.append(
                ClauseBracket(
                    type: "linking_article_sq", shortLabel: "linker \(raw)",
                    label: "Preposed linking article (\(raw) \(rj) — \(kindLbl))",
                    surface: "\(raw) \(rj)", explanation: expl, startIdx: wi, endIdx: wj
                )
            )
        }
    }

    private static func detectClauseAndClitics(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, raw: String, low: String,
        p: UniversalEntry?, feats: [String: String], out: inout [ClauseBracket]
    ) {
        if low == "do" && k + 2 < wordIdxs.count && tokens[wordIdxs[k + 1]].raw.lowercased() == "të" {
            let rj = tokens[wordIdxs[k + 1]].raw
            let wk = wordIdxs[k + 2]
            let rk = tokens[wk].raw
            out.append(
                ClauseBracket(
                    type: "future_do_te_sq", shortLabel: "do të (fut)",
                    label: "Albanian future (do të \(rk))", surface: "\(raw) \(rj) \(rk)",
                    explanation: "Invariant future particle do + subjunctive të + finite verb.",
                    startIdx: wi, endIdx: wk
                )
            )
        } else if p?.pos == "part" && low == "të" && k + 1 < wordIdxs.count
            && !(k > 0 && tokens[wordIdxs[k - 1]].raw.lowercased() == "do")
        {
            let wj = wordIdxs[k + 1]
            let rj = tokens[wj].raw
            let expl =
                "Standard Tosk Albanian replaces infinitives with subjunctive particle të + conjugated verb."
            out.append(
                ClauseBracket(
                    type: "subjunctive_te_sq", shortLabel: "të-subj.",
                    label: "Albanian subjunctive (të \(rj))", surface: "\(raw) \(rj)",
                    explanation: expl, startIdx: wi, endIdx: wj
                )
            )
        }
        detectCliticsAndPrep(
            tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, low: low, p: p, feats: feats, out: &out
        )
    }

    private static func detectCliticsAndPrep(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, raw: String, low: String,
        p: UniversalEntry?, feats: [String: String], out: inout [ClauseBracket]
    ) {
        if feats["clitic"] == "fused_pair" {
            let note = p?.extraNote ?? ""
            out.append(
                ClauseBracket(
                    type: "fused_clitic_sq", shortLabel: "fused clitic",
                    label: "Fused clitic pair (\(raw))", surface: raw,
                    explanation: note.isEmpty ? "Indirect + direct object clitics fused into one word." : note,
                    startIdx: wi, endIdx: wi
                )
            )
        } else if cliticDoublingProns.contains(low) && p?.pos == "pron" && k + 2 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let wk = wordIdxs[k + 2]
            if tokens[wj].primary?.pos == "verb" && tokens[wk].primary?.features["def"] == "def" {
                let rj = tokens[wj].raw
                let rk = tokens[wk].raw
                out.append(
                    ClauseBracket(
                        type: "clitic_doubling_sq", shortLabel: "clitic doubling",
                        label: "Clitic doubling (\(raw) \(rj) \(rk))", surface: "\(raw) \(rj) \(rk)",
                        explanation: "Pre-verbal clitic “\(raw)” doubles definite object “\(rk)”!",
                        startIdx: wi, endIdx: wk
                    )
                )
            }
        }
        if low == "me" && k + 1 < wordIdxs.count
            && tokens[wordIdxs[k + 1]].primary?.features["register"] == "gheg"
        {
            let wj = wordIdxs[k + 1]
            let rj = tokens[wj].raw
            let expl =
                "Northern Albania & Kosovo Gheg uses me + short participle where standard Tosk uses "
                + "të + subjunctive."
            out.append(
                ClauseBracket(
                    type: "gheg_me_infinitive", shortLabel: "Gheg me+inf",
                    label: "Gheg infinitive (me \(rj))", surface: "\(raw) \(rj)",
                    explanation: expl, startIdx: wi, endIdx: wj
                )
            )
        }
        if low == "po" && feats["aspect"] == "prog" && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let rj = tokens[wj].raw
            out.append(
                ClauseBracket(
                    type: "progressive_po_sq", shortLabel: "po (prog.)",
                    label: "Live progressive (po \(rj))", surface: "\(raw) \(rj)",
                    explanation: "Pre-verbal particle po marks an action underway at this exact moment.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        if nomPreps.contains(low) && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            if let p2 = tokens[wj].primary, nounPronPropn.contains(p2.pos) {
                let rj = tokens[wj].raw
                out.append(
                    ClauseBracket(
                        type: "prep_nominative_sq", shortLabel: "\(low) +Nom!",
                        label: "Nominative-governing preposition (\(raw) \(rj))", surface: "\(raw) \(rj)",
                        explanation: "Uniquely in the Balkans, Albanian “\(low)” governs the Nominative case!",
                        startIdx: wi, endIdx: wj
                    )
                )
            }
        }
    }
}
