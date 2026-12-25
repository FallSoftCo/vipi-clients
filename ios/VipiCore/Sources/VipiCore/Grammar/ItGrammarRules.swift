import Foundation

/// Static Italian (`it`) articulated prepositions, elisions, clitic clusters, and UniMorph decoders.
enum ItGrammarRules {
    struct ContrItSpec: Sendable {
        let p1: String
        let p2: String
        let gloss: String
        let features: [String: String]
    }

    struct GlieSpec: Sendable {
        let p2: String
        let gloss: String
        let features: [String: String]
    }

    struct AuxItSpec: Sendable {
        let subpos: String
        let features: [String: String]
    }

    struct ClosedItSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
    }

    static let rawChunkRegex = try! NSRegularExpression(
        pattern:
            #"['’]?[A-Za-zÀ-ÖØ-öø-ÿ0-9\p{Mn}]++(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿ0-9\p{Mn}]++)*+['’]?|[.,!?;:()\[\]"“”«»—–…]+|\s+|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–…]+$"#)
    static let itLetterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÀ-ÖØ-öø-ÿ]"#)
    static let decadeAposRegex = try! NSRegularExpression(pattern: #"^['’]\d{2}$"#)
    static let elisionPrefixRegex = try! NSRegularExpression(
        pattern:
            #"^(dell|all|dall|nell|sull|coll|gliel|quest|quell|bell|sant|grand|anch|dov|com|quant|nient|null|tutt|senz|sott|mezz|altr|un|[ldcnmtsv])['’](?=[A-Za-zÀ-ÖØ-öø-ÿ0-9])"#,
        options: [.caseInsensitive]
    )

    static let sentEndPuncts: Set<String> = [".", "!", "?", "«", "\"", "“"]
    static let keepWholeApos: Set<String> = ["po'", "fa'", "da'", "di'", "va'", "sta'", "be'", "mo'", "to'"]
    static let cliticFirstEMap: [String: String] = ["me": "mi", "te": "ti", "se": "si", "ce": "ci", "ve": "vi"]
    static let cliticSecondIt: Set<String> = ["lo", "la", "li", "le", "l'", "ne", "n'"]

    static let contrIt: [String: ContrItSpec] = {
        let raw = """
            del|di|il|of/from the · some (m.sg.)|gen=m,num=sg
            dello|di|lo|of/from the · some (m.sg.)|gen=m,num=sg
            dell'|di|l'|of/from the · some (+ vowel)|num=sg,elided=yes
            della|di|la|of/from the · some (f.sg.)|gen=f,num=sg
            dei|di|i|of/from the · some (m.pl.)|gen=m,num=pl
            degli|di|gli|of/from the · some (m.pl.)|gen=m,num=pl
            delle|di|le|of/from the · some (f.pl.)|gen=f,num=pl
            al|a|il|to/at the (m.sg.)|gen=m,num=sg
            allo|a|lo|to/at the (m.sg.)|gen=m,num=sg
            all'|a|l'|to/at the (+ vowel)|num=sg,elided=yes
            alla|a|la|to/at the (f.sg.)|gen=f,num=sg
            ai|a|i|to/at the (m.pl.)|gen=m,num=pl
            agli|a|gli|to/at the (m.pl.)|gen=m,num=pl
            alle|a|le|to/at the (f.pl.)|gen=f,num=pl
            dal|da|il|from/by/at the (m.sg.)|gen=m,num=sg
            dallo|da|lo|from/by/at the (m.sg.)|gen=m,num=sg
            dall'|da|l'|from/by/at the (+ vowel)|num=sg,elided=yes
            dalla|da|la|from/by/at the (f.sg.)|gen=f,num=sg
            dai|da|i|from/by/at the (m.pl.)|gen=m,num=pl
            dagli|da|gli|from/by/at the (m.pl.)|gen=m,num=pl
            dalle|da|le|from/by/at the (f.pl.)|gen=f,num=pl
            nel|in|il|in/into the (m.sg.)|gen=m,num=sg
            nello|in|lo|in/into the (m.sg.)|gen=m,num=sg
            nell'|in|l'|in/into the (+ vowel)|num=sg,elided=yes
            nella|in|la|in/into the (f.sg.)|gen=f,num=sg
            nei|in|i|in/into the (m.pl.)|gen=m,num=pl
            negli|in|gli|in/into the (m.pl.)|gen=m,num=pl
            nelle|in|le|in/into the (f.pl.)|gen=f,num=pl
            sul|su|il|on/about the (m.sg.)|gen=m,num=sg
            sullo|su|lo|on/about the (m.sg.)|gen=m,num=sg
            sull'|su|l'|on/about the (+ vowel)|num=sg,elided=yes
            sulla|su|la|on/about the (f.sg.)|gen=f,num=sg
            sui|su|i|on/about the (m.pl.)|gen=m,num=pl
            sugli|su|gli|on/about the (m.pl.)|gen=m,num=pl
            sulle|su|le|on/about the (f.pl.)|gen=f,num=pl
            col|con|il|with the (m.sg.)|gen=m,num=sg
            coi|con|i|with the (m.pl.)|gen=m,num=pl
            collo|con|lo|with the (m.sg.)|gen=m,num=sg
            colla|con|la|with the (f.sg.)|gen=f,num=sg
            cogli|con|gli|with the (m.pl.)|gen=m,num=pl
            colle|con|le|with the (f.pl.)|gen=f,num=pl
            """
        var out: [String: ContrItSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 5 {
            out[c[0]] = ContrItSpec(p1: c[1], p2: c[2], gloss: c[3], features: V2GrammarPackHelper.parseFeatMap(c[4]))
        }
        return out
    }()

    static let combinedGlie: [String: GlieSpec] = {
        let raw = """
            glielo|lo|it (m.) to him/her/Lei|per=3,gen=m,num=sg
            gliela|la|it (f.) to him/her/Lei|per=3,gen=f,num=sg
            glieli|li|them (m.) to him/her/Lei|per=3,gen=m,num=pl
            gliele|le|them (f.) to him/her/Lei|per=3,gen=f,num=pl
            gliene|ne|of it/some to him/her/Lei|per=3
            gliel'|l'|it to him/her/Lei (+ vowel)|per=3,elided=yes
            """
        var out: [String: GlieSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 4 {
            out[c[0]] = GlieSpec(p2: c[1], gloss: c[2], features: V2GrammarPackHelper.parseFeatMap(c[3]))
        }
        return out
    }()

    static let encliticDoubles: [(suffix: String, pairs: [(clitic: String, gloss: String)])] = [
        ("glielo", [("gli", "to him/her/Lei"), ("lo", "it (m.)")]),
        ("gliela", [("gli", "to him/her/Lei"), ("la", "it (f.)")]),
        ("glieli", [("gli", "to him/her/Lei"), ("li", "them (m.)")]),
        ("gliele", [("gli", "to him/her/Lei"), ("le", "them (f.)")]),
        ("gliene", [("gli", "to him/her/Lei"), ("ne", "of it/some")]),
        ("melo", [("mi", "to me"), ("lo", "it (m.)")]),
        ("mela", [("mi", "to me"), ("la", "it (f.)")]),
        ("meli", [("mi", "to me"), ("li", "them (m.)")]),
        ("mele", [("mi", "to me"), ("le", "them (f.)")]),
        ("mene", [("mi", "self"), ("ne", "of it/away")]),
        ("telo", [("ti", "to you"), ("lo", "it (m.)")]),
        ("tela", [("ti", "to you"), ("la", "it (f.)")]),
        ("teli", [("ti", "to you"), ("li", "them (m.)")]),
        ("tele", [("ti", "to you"), ("le", "them (f.)")]),
        ("tene", [("ti", "self"), ("ne", "away/of it")]),
        ("selo", [("si", "self"), ("lo", "it (m.)")]),
        ("sela", [("si", "self"), ("la", "it (f.)")]),
        ("sene", [("si", "self"), ("ne", "away/of it")]),
        ("celo", [("ci", "to us"), ("lo", "it (m.)")]),
        ("cela", [("ci", "to us"), ("la", "it (f.)")]),
        ("cene", [("ci", "to us"), ("ne", "of it/away")]),
        ("velo", [("vi", "to you all"), ("lo", "it (m.)")]),
        ("vela", [("vi", "to you all"), ("la", "it (f.)")]),
        ("vene", [("vi", "to you all"), ("ne", "of it/away")])
    ]

    static let encliticSingles: [String: String] = [
        "mi": "me / to me", "ti": "you / to you", "si": "oneself / each other",
        "ci": "us / there / to it", "vi": "you all / there", "gli": "to him / them",
        "lo": "him / it (m.)", "la": "her / it (f.)", "li": "them (m.)",
        "le": "them (f.) / to her", "ne": "of it / some"
    ]

    static let monoImpStems: [String: (lemma: String, gloss: String)] = [
        "da": ("dare", "give"), "di": ("dire", "say / tell"),
        "fa": ("fare", "do / make"), "va": ("andare", "go"), "sta": ("stare", "stay / be")
    ]

    static let essereForms: [String: AuxItSpec] = {
        let raw = """
            è|3sg pres|per=3,num=sg,tense=pres
            sono|1sg / 3pl pres|tense=pres
            sei|2sg pres|per=2,num=sg,tense=pres
            siamo|1pl pres|per=1,num=pl,tense=pres
            siete|2pl pres|per=2,num=pl,tense=pres
            ero|1sg impf|per=1,num=sg,tense=impf
            eri|2sg impf|per=2,num=sg,tense=impf
            era|3sg impf|per=3,num=sg,tense=impf
            eravamo|1pl impf|per=1,num=pl,tense=impf
            erano|3pl impf|per=3,num=pl,tense=impf
            fui|1sg p.rem|per=1,num=sg,tense=past
            fu|3sg p.rem|per=3,num=sg,tense=past
            furono|3pl p.rem|per=3,num=pl,tense=past
            sarò|1sg fut|per=1,num=sg,tense=fut
            sarai|2sg fut|per=2,num=sg,tense=fut
            sarà|3sg fut|per=3,num=sg,tense=fut
            saremo|1pl fut|per=1,num=pl,tense=fut
            saranno|3pl fut|per=3,num=pl,tense=fut
            sarei|1sg cond|per=1,num=sg,mood=cond
            sarebbe|3sg cond|per=3,num=sg,mood=cond
            sarebbero|3pl cond|per=3,num=pl,mood=cond
            sia|1/2/3sg subj|num=sg,mood=subj
            siano|3pl subj|per=3,num=pl,mood=subj
            fossi|1/2sg impf.subj|num=sg,mood=subj,tense=impf
            fosse|3sg impf.subj|per=3,num=sg,mood=subj,tense=impf
            fossero|3pl impf.subj|per=3,num=pl,mood=subj,tense=impf
            stato|ptcp m.sg|form=ptcp,gen=m,num=sg
            stata|ptcp f.sg|form=ptcp,gen=f,num=sg
            stati|ptcp m.pl|form=ptcp,gen=m,num=pl
            state|ptcp f.pl|form=ptcp,gen=f,num=pl
            essere|infinitive|form=inf
            esser|apoc. infinitive|form=inf
            """
        var out: [String: AuxItSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 3 {
            out[c[0]] = AuxItSpec(subpos: c[1], features: V2GrammarPackHelper.parseFeatMap(c[2]))
        }
        return out
    }()

    static let avereForms: [String: AuxItSpec] = {
        let raw = """
            ho|1sg pres|per=1,num=sg,tense=pres
            hai|2sg pres|per=2,num=sg,tense=pres
            ha|3sg pres|per=3,num=sg,tense=pres
            abbiamo|1pl pres|per=1,num=pl,tense=pres
            avete|2pl pres|per=2,num=pl,tense=pres
            hanno|3pl pres|per=3,num=pl,tense=pres
            avevo|1sg impf|per=1,num=sg,tense=impf
            aveva|3sg impf|per=3,num=sg,tense=impf
            avevano|3pl impf|per=3,num=pl,tense=impf
            ebbe|3sg p.rem|per=3,num=sg,tense=past
            ebbero|3pl p.rem|per=3,num=pl,tense=past
            avrò|1sg fut|per=1,num=sg,tense=fut
            avrà|3sg fut|per=3,num=sg,tense=fut
            avranno|3pl fut|per=3,num=pl,tense=fut
            avrei|1sg cond|per=1,num=sg,mood=cond
            avrebbe|3sg cond|per=3,num=sg,mood=cond
            avrebbero|3pl cond|per=3,num=pl,mood=cond
            abbia|1/2/3sg subj|num=sg,mood=subj
            abbiano|3pl subj|per=3,num=pl,mood=subj
            avessi|1/2sg impf.subj|num=sg,mood=subj,tense=impf
            avesse|3sg impf.subj|per=3,num=sg,mood=subj,tense=impf
            avessero|3pl impf.subj|per=3,num=pl,mood=subj,tense=impf
            avuto|ptcp|form=ptcp,gen=m,num=sg
            avere|infinitive|form=inf
            aver|apoc. infinitive|form=inf
            """
        var out: [String: AuxItSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 3 {
            out[c[0]] = AuxItSpec(subpos: c[1], features: V2GrammarPackHelper.parseFeatMap(c[2]))
        }
        return out
    }()

    static let apocopeAdjDet: [String: ClosedItSpec] = {
        let raw = """
            bel|adj|bello|beautiful / nice (m.)|m.sg apoc.
            begli|adj|bello|beautiful / nice (m.pl.)|m.pl
            bei|adj|bello|beautiful / nice (m.pl.)|m.pl
            quel|det|quello|that (m.)|m.sg apoc.
            quegli|det|quello|those (m.pl.)|m.pl
            quei|det|quello|those (m.pl.)|m.pl
            buon|adj|buono|good (m.)|m.sg apoc.
            gran|adj|grande|great / big|apoc.
            san|adj|santo|Saint|m.sg apoc.
            maggior|adj|maggiore|greater / main|apoc.
            minor|adj|minore|lesser / minor|apoc.
            miglior|adj|migliore|better / best|apoc.
            peggior|adj|peggiore|worse / worst|apoc.
            ben|adv|bene|well / quite|apoc.
            nessun|det|nessuno|no / not any (m.)|m.sg apoc.
            alcun|det|alcuno|any (m.)|m.sg apoc.
            ciascun|det|ciascuno|each (m.)|m.sg apoc.
            """
        var out: [String: ClosedItSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 5 {
            out[c[0]] = ClosedItSpec(pos: c[1], lemma: c[2], gloss: c[3], subpos: c[4])
        }
        return out
    }()

    static let elidedWordsIt: [String: ClosedItSpec] = [
        "quest": ClosedItSpec(pos: "det", lemma: "questo", gloss: "this", subpos: "it:elision:clitic_sub"),
        "quell": ClosedItSpec(pos: "det", lemma: "quello", gloss: "that", subpos: "it:elision:clitic_sub"),
        "bell": ClosedItSpec(pos: "adj", lemma: "bello", gloss: "beautiful / nice", subpos: "it:pos:adj"),
        "sant": ClosedItSpec(pos: "adj", lemma: "santo", gloss: "Saint / holy", subpos: "it:pos:adj"),
        "grand": ClosedItSpec(pos: "adj", lemma: "grande", gloss: "great / big", subpos: "it:pos:adj"),
        "anch": ClosedItSpec(pos: "adv", lemma: "anche", gloss: "also / even", subpos: "it:elision:clitic_sub"),
        "dov": ClosedItSpec(pos: "adv", lemma: "dove", gloss: "where", subpos: "it:elision:clitic_sub"),
        "com": ClosedItSpec(pos: "adv", lemma: "come", gloss: "how / like", subpos: "it:elision:clitic_sub"),
        "quant": ClosedItSpec(pos: "adv", lemma: "quanto", gloss: "how much", subpos: "it:elision:clitic_sub"),
        "nient": ClosedItSpec(pos: "pron", lemma: "niente", gloss: "nothing", subpos: "it:elision:clitic_sub"),
        "null": ClosedItSpec(pos: "pron", lemma: "nulla", gloss: "nothing", subpos: "it:elision:clitic_sub"),
        "tutt": ClosedItSpec(pos: "adv", lemma: "tutto", gloss: "all / quite", subpos: "it:elision:clitic_sub"),
        "senz": ClosedItSpec(pos: "prep", lemma: "senza", gloss: "without", subpos: "it:prep:core"),
        "sott": ClosedItSpec(pos: "prep", lemma: "sotto", gloss: "under", subpos: "it:prep:core"),
        "mezz": ClosedItSpec(pos: "adj", lemma: "mezzo", gloss: "half", subpos: "it:pos:adj"),
        "altr": ClosedItSpec(pos: "adj", lemma: "altro", gloss: "other", subpos: "it:pos:adj")
    ]

    static let cardinalNums: Set<String> = [
        "zero", "due", "tre", "quattro", "cinque", "sette", "otto", "nove", "dieci",
        "undici", "dodici", "tredici", "quattordici", "quindici", "sedici", "diciassette",
        "diciotto", "diciannove", "venti", "ventuno", "ventotto", "trenta", "quaranta",
        "cinquanta", "sessanta", "settanta", "ottanta", "novanta", "cento", "mille", "mila"
    ]

    static let closedExact: [String: ClosedItSpec] = {
        let raw = """
            di|prep|di|of / from|
            a|prep|a|to / at / in|
            ad|prep|a|to / at (+ vowel)|
            da|prep|da|from / since / at [place]|
            in|prep|in|in / to|
            con|prep|con|with|
            su|prep|su|on / about|
            per|prep|per|for / through|
            tra|prep|tra|between / in [delay]|
            fra|prep|fra|between / in [delay]|
            senza|prep|senza|without|
            durante|prep|durante|during|
            contro|prep|contro|against|
            verso|prep|verso|toward / around|
            sotto|prep|sotto|under|
            sopra|prep|sopra|above / on|
            dentro|prep|dentro|inside|
            fino|prep|fino|until / up to (+ a)|
            secondo|prep|secondo|according to|
            presso|prep|presso|at / near / with|
            oltre|prep|oltre|beyond / over|
            attraverso|prep|attraverso|through / across|
            lungo|prep|lungo|along|
            tuttavia|adv|tuttavia|however / nevertheless|
            circa|adv|circa|approximately / about|
            intorno|adv|intorno|around|
            spesso|adv|spesso|often|
            inoltre|adv|inoltre|furthermore / besides|
            infatti|adv|infatti|indeed / in fact|
            forse|adv|forse|maybe / perhaps|
            quasi|adv|quasi|almost|
            insieme|adv|insieme|together|
            stesso|adj|stesso|same / -self (m.)|m
            stessa|adj|stesso|same / -self (f.)|f
            stessi|adj|stesso|same / -selves (m.pl.)|m.pl
            stesse|adj|stesso|same / -selves (f.pl.)|f.pl
            alcuni|det|alcuno|some / a few (m.pl.)|m.pl
            alcune|det|alcuno|some / a few (f.pl.)|f.pl
            e|conj|e|and|
            ed|conj|e|and (+ vowel)|
            ma|conj|ma|but|
            o|conj|o|or|
            od|conj|o|or (+ vowel)|
            però|conj|però|however / though|
            quindi|conj|quindi|therefore / so|
            perché|conj_sub|perché|why / because|
            quando|conj_sub|quando|when|
            mentre|conj_sub|mentre|while / whereas|
            se|conj_sub|se|if / whether|
            sebbene|conj_sub|sebbene|although (+ subj.)|
            benché|conj_sub|benché|although (+ subj.)|
            nonostante|conj_sub|nonostante|despite / although|
            finché|conj_sub|finché|until / as long as|
            purché|conj_sub|purché|provided that (+ subj.)|
            il|det|il|the (m.sg.)|m
            i|det|il|the (m.pl.)|m.pl
            un|det|uno|a / one (m. — no apostrophe!)|m
            uno|det|uno|a / one (m. + sC/z)|m
            una|det|uno|a / one (f.)|f
            mio|det|mio|my (m.sg.)|m
            mia|det|mio|my (f.sg.)|f
            miei|det|mio|my (m.pl.)|m.pl
            mie|det|mio|my (f.pl.)|f.pl
            tuo|det|tuo|your (m.sg.)|m
            tua|det|tuo|your (f.sg.)|f
            tuoi|det|tuo|your (m.pl.)|m.pl
            tue|det|tuo|your (f.pl.)|f.pl
            suo|det|suo|his / her / Lei’s (m.)|m
            sua|det|suo|his / her / Lei’s (f.)|f
            suoi|det|suo|his / her (m.pl.)|m.pl
            sue|det|suo|his / her (f.pl.)|f.pl
            nostro|det|nostro|our (m.sg.)|m
            nostra|det|nostro|our (f.sg.)|f
            nostri|det|nostro|our (m.pl.)|m.pl
            nostre|det|nostro|our (f.pl.)|f.pl
            vostro|det|vostro|your pl. (m.)|m
            vostra|det|vostro|your pl. (f.)|f
            vostri|det|vostro|your pl. (m.pl.)|m.pl
            vostre|det|vostro|your pl. (f.pl.)|f.pl
            proprio|det|proprio|one’s own / really|m
            propria|det|proprio|one’s own (f.)|f
            propri|det|proprio|one’s own (m.pl.)|m.pl
            proprie|det|proprio|one’s own (f.pl.)|f.pl
            ogni|det|ogni|each / every (+ sg.!)|sg
            qualche|det|qualche|some / a few (+ sg.!)|sg
            qualsiasi|det|qualsiasi|any|
            io|pron|io|I|1sg
            tu|pron|tu|you (informal)|2sg
            lui|pron|lui|he / him|3sg m
            lei|pron|lei|she / her (Lei = formal you)|3sg f
            noi|pron|noi|we / us|1pl
            voi|pron|voi|you all (2pl)|2pl
            loro|pron|loro|they / them / their|3pl
            sé|pron|sé|oneself (tonic)|refl
            cui|pron|cui|whom / which (after prep.)|rel
            chi|pron|chi|who / whoever|rel/wh
            ciò|pron|ciò|that / what|dem
            qualcosa|pron|qualcosa|something|indef
            qualcuno|pron|qualcuno|someone|indef
            niente|pron|niente|nothing / anything|neg
            nulla|pron|nulla|nothing|neg
            nessuno|pron|nessuno|no one / nobody|neg
            mi|pron|mi|me / to me|1sg clitic
            ti|pron|ti|you / to you|2sg clitic
            si|pron|si|oneself / impersonal one|3 clitic
            sì|adv|sì|yes|
            ci|pron|ci|us / there / about it|clitic
            vi|pron|vi|you all / there|2pl clitic
            ne|pron|ne|of it / some / from there|clitic
            né|conj|né|neither / nor|neg
            non|adv|non|not|neg
            più|adv|più|more / most / anymore|
            già|adv|già|already / right!|
            ancora|adv|ancora|still / yet / again / more|
            sempre|adv|sempre|always|
            mai|adv|mai|never / ever|neg
            anche|adv|anche|also / too / even|
            molto|adv|molto|very / much|
            poco|adv|poco|little / not much|
            bene|adv|bene|well|
            male|adv|male|badly|
            così|adv|così|so / like this|
            qui|adv|qui|here|
            qua|adv|qua|over here|
            lì|adv|lì|there|
            là|adv|là|over there|
            dove|adv|dove|where|
            oggi|adv|oggi|today|
            ieri|adv|ieri|yesterday|
            domani|adv|domani|tomorrow|
            subito|adv|subito|right away|
            adesso|adv|adesso|now|
            ora|adv|ora|now (or noun: hour)|
            ecco|adv|ecco|here is / there you go!|
            """
        var out: [String: ClosedItSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 5 {
            out[c[0]] = ClosedItSpec(pos: c[1], lemma: c[2], gloss: c[3], subpos: c[4])
        }
        return out
    }()

    static let verbLookalikesIt: Set<String> = [
        "va", "vado", "vai", "vanno", "fa", "faccio", "fai", "fanno", "sta", "sto", "stai", "stanno",
        "puo", "posso", "vuole", "voglio", "deve", "devo", "sa", "so", "dice", "dico", "vede", "vedo",
        "viene", "vengo", "do", "piace", "piacciono", "ci", "ne"
    ]
    static let nonVerbLookalikesIt: Set<String> = [
        "da", "e", "la", "le", "lo", "li", "gli", "parte", "lavoro", "volta", "causa", "fine"
    ]
    static let knownParticiplesIt: Set<String> = [
        "stato", "stata", "stati", "state", "avuto", "fatto", "fatta", "fatti", "fatte",
        "detto", "detta", "visto", "vista", "visti", "viste", "scritto", "letto", "preso",
        "messo", "venuto", "venuta", "andato", "andata", "andati", "andate"
    ]
    static let encliticFastTails: [String] = [
        "glielo", "gliela", "glieli", "gliele", "gliene", "melo", "mela", "telo", "tela", "selo", "celo",
        "mmi", "cci", "ttene", "arlo", "erlo", "irlo", "arsi", "ersi", "irsi", "ndosi", "ndogli", "ndolo"
    ]

    static func foldIt(_ text: String) -> String {
        let low = text.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
        return V2GrammarPackHelper.stripNonSpacingMarks(low)
    }

    static func humanItFeats(_ feats: String) -> (features: [String: String], cards: [String], label: String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        if parts.contains("NFIN") { return (["form": "inf"], ["it:form:NFIN"], "infinitive") }
        if parts.contains("V.CVB") { return (["form": "gerund"], ["it:form:CVB"], "gerundio") }
        if parts.contains("V.PTCP") && !parts.contains("PRS") {
            var f: [String: String] = ["form": "ptcp"]
            if parts.contains("FEM") { f["gen"] = "f" } else if parts.contains("MASC") { f["gen"] = "m" }
            if parts.contains("PL") { f["num"] = "pl" } else if parts.contains("SG") { f["num"] = "sg" }
            return (f, ["it:form:PTCP"], "past participle")
        }
        var f: [String: String] = [:]
        var cards: [String] = []
        decodeItMoodAndTense(parts: parts, f: &f, cards: &cards)
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("FEM") { f["gen"] = "f" } else if parts.contains("MASC") { f["gen"] = "m" }
        let perNum = f["per"].map { "\($0)\(f["num"] ?? "")" } ?? (f["num"] ?? "")
        let lbl = [perNum, f["gen"] ?? "", f["tense"] ?? "", f["mood"] ?? ""]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return (f, cards, lbl)
    }

    private static func decodeItMoodAndTense(parts: Set<String>, f: inout [String: String], cards: inout [String]) {
        if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("it:mood:SBJV")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("it:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("it:mood:COND")
        } else if parts.contains("IND") {
            f["mood"] = "ind"
        }
        let mood = f["mood"]
        if parts.contains("PST") && parts.contains("IPFV") {
            f["tense"] = "impf"
            if mood != "subj" { cards.append("it:tense:IPFV") }
        } else if parts.contains("PST") && parts.contains("PFV") {
            f["tense"] = "past"
            cards.append("it:tense:PST_PFV")
        } else if parts.contains("PST") && mood == "subj" {
            f["tense"] = "impf"
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("it:tense:FUT")
        } else if parts.contains("PRS") && !Set(["subj", "imp", "cond"]).contains(mood ?? "") {
            f["tense"] = "pres"
            cards.append("it:tense:PRS")
        }
    }
}
