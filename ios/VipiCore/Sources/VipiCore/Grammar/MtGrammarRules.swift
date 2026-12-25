import Foundation

/// Static Maltese (`mt`) sun-letter assimilating definite articles (`il-`/`ix-`/`id-`), `ma … -x`
/// circumfix negation, live Semitic dual `-ejn`, enclitic pronouns, and construction detectors.
enum MtGrammarRules {
    struct FusedPrepBase: Sendable {
        let prefix: String
        let basePrep: String
        let gloss: String
    }

    struct AposProclitic: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardId: String
    }

    struct NegPredicate: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
    }

    struct EncliticPron: Sendable {
        let suffix: String
        let gloss: String
        let tag: String
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    static let tokenRegexMt = try! NSRegularExpression(
        pattern:
            #"(?:(?<![A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż])(?:għall|għal|għa[ċdnrstxżz]|mill|mi[ċdnrstxżz]|bħall|bħa[lċdnrstxżz]|lill|li[lċdnrstxżz]|tal|ta[ċdnrstxżz]|fil|fl|fi[ċdnrstxżz]|bil|bl|bi[ċdnrstxżz]|mal|ma[ċdnrstxżz]|sal|sa[ċdnrstxżz]|tul|dal|da[ċdnrstxżz]|il|i[ċdnrstxżz]|[lċdnrstxżz])-(?=[A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż0-9]))"#
            + #"|(?:(?<![A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż])[bfmstxlġBFMSTXLĠ]['’](?=[A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż]))"#
            + #"|[A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż]++(?:['’][A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż]++)*+['’]?"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”«»—–\-…]++|\s++|."#,
        options: [.caseInsensitive, .dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż]"#)
    static let lowerLetterRegex = try! NSRegularExpression(pattern: #"[a-zċġħżàèéìòù]"#)

    static let mtSunLetters: Set<Unicode.Scalar> = Set("ċdnrstxżz".unicodeScalars)

    static let mtDefArticles: [String: String] = [
        "il-": "moon-letter definite article il-",
        "l-": "elided definite article l- (adjacent to vowel)",
        "iċ-": "sun-letter assimilated article (il- + ċ → iċ-)",
        "ċ-": "sun-letter assimilated article (l- + ċ → ċ-)",
        "id-": "sun-letter assimilated article (il- + d → id-)",
        "d-": "sun-letter assimilated article (l- + d → d-)",
        "in-": "sun-letter assimilated article (il- + n → in-)",
        "n-": "sun-letter assimilated article (l- + n → n-)",
        "ir-": "sun-letter assimilated article (il- + r → ir-)",
        "r-": "sun-letter assimilated article (l- + r → r-)",
        "is-": "sun-letter assimilated article (il- + s → is-)",
        "s-": "sun-letter assimilated article (l- + s → s-)",
        "it-": "sun-letter assimilated article (il- + t → it-)",
        "t-": "sun-letter assimilated article (l- + t → t-)",
        "ix-": "sun-letter assimilated article (il- + x → ix-)",
        "x-": "sun-letter assimilated article (l- + x → x-)",
        "iż-": "sun-letter assimilated article (il- + ż → iż-)",
        "ż-": "sun-letter assimilated article (l- + ż → ż-)",
        "iz-": "sun-letter assimilated article (il- + z → iz-)",
        "z-": "sun-letter assimilated article (l- + z → z-)"
    ]

    static let mtFusedPrepBases: [FusedPrepBase] = [
        FusedPrepBase(prefix: "għa", basePrep: "għal", gloss: "for the"),
        FusedPrepBase(prefix: "bħa", basePrep: "bħal", gloss: "like the"),
        FusedPrepBase(prefix: "mi", basePrep: "minn", gloss: "from the"),
        FusedPrepBase(prefix: "li", basePrep: "lil", gloss: "to the (DOM)"),
        FusedPrepBase(prefix: "ta", basePrep: "ta'", gloss: "of the"),
        FusedPrepBase(prefix: "fi", basePrep: "fi", gloss: "in the"),
        FusedPrepBase(prefix: "fl", basePrep: "fi", gloss: "in the (fl-)"),
        FusedPrepBase(prefix: "bi", basePrep: "bi", gloss: "with/by the"),
        FusedPrepBase(prefix: "bl", basePrep: "bi", gloss: "with/by the (bl-)"),
        FusedPrepBase(prefix: "ma", basePrep: "ma'", gloss: "with the"),
        FusedPrepBase(prefix: "sa", basePrep: "sa", gloss: "until/to the"),
        FusedPrepBase(prefix: "tu", basePrep: "tul", gloss: "along the")
    ]

    static let mtAposProclitics: [String: AposProclitic] = [
        "f'": AposProclitic(pos: "prep", lemma: "fi", gloss: "in (f’)", features: [:], cardId: "mt:prep:proclitic"),
        "b'": AposProclitic(
            pos: "prep", lemma: "bi", gloss: "with / by (b’)", features: [:], cardId: "mt:prep:proclitic"),
        "m'": AposProclitic(
            pos: "part_neg", lemma: "ma", gloss: "not (m’ … -x!)", features: ["polarity": "neg"], cardId: "mt:neg:ma_x"),
        "x'": AposProclitic(pos: "pron", lemma: "xi", gloss: "what? (x’)", features: ["q": "wh"], cardId: "mt:q:wh"),
        "t'": AposProclitic(pos: "prep", lemma: "ta'", gloss: "of (t’)", features: [:], cardId: "mt:prep:lil_ta"),
        "s'": AposProclitic(pos: "prep", lemma: "sa", gloss: "until (s’)", features: [:], cardId: "mt:prep:proclitic"),
        "l'": AposProclitic(pos: "prep", lemma: "lil", gloss: "to (l’)", features: [:], cardId: "mt:prep:lil_ta")
    ]

    static let mtDualNouns: [String: (lemma: String, gloss: String)] = [
        "jumejn": ("jum", "two days (dual)"),
        "sentejn": ("sena", "two years (dual)"),
        "darbtejn": ("darba", "twice / two times (dual)"),
        "ġimgħatejn": ("ġimgħa", "two weeks (dual)"),
        "sagħtejn": ("siegħa", "two hours / 2 o’clock (dual)"),
        "xahrejn": ("xahar", "two months (dual)"),
        "idejn": ("id", "hands (dual)"),
        "għajnejn": ("għajn", "eyes (dual)"),
        "saqajn": ("sieq", "feet / legs (dual)"),
        "widnejn": ("widna", "ears (dual)"),
        "mitejn": ("mija", "two hundred (dual)"),
        "elfejn": ("elf", "two thousand (dual)")
    ]

    static let mtNegPredicates: [String: NegPredicate] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            iniex|aux|jien|am not (-x)|per=1,num=sg,polarity=neg
            intix|aux|int|are not (2sg -x)|per=2,num=sg,polarity=neg
            huwiex|aux|hu|is not (3sg.m -x)|per=3,num=sg,gen=m,polarity=neg
            hijiex|aux|hi|is not (3sg.f -x)|per=3,num=sg,gen=f,polarity=neg
            aħniex|aux|aħna|are not (1pl -x)|per=1,num=pl,polarity=neg
            humiex|aux|huma|are not (3pl -x)|per=3,num=pl,polarity=neg
            mhux|aux|mhux|is not / not (m’huwiex)|polarity=neg
            mhix|aux|mhux|is not (f. m’hijiex)|polarity=neg,gen=f
            mhumiex|aux|mhux|are not (pl.)|polarity=neg,num=pl
            għandix|verb|għandi|don’t have (-x)|per=1,num=sg,polarity=neg
            għandekx|verb|għandi|don’t have (2sg -x)|per=2,num=sg,polarity=neg
            għandux|verb|għandi|doesn’t have (3m -x)|per=3,num=sg,polarity=neg
            kellix|verb|kelli|didn’t have (-x)|tense=past,polarity=neg
            hemmx|adv|hemm|there isn’t (-x)|polarity=neg
            """
        ).map {
            (
                $0[0],
                NegPredicate(pos: $0[1], lemma: $0[2], gloss: $0[3], features: V2GrammarPackHelper.parseFeatMap($0[4]))
            )
        }
    )

    static let mtEncliticPronouns: [EncliticPron] = V2GrammarPackHelper.parseTableRows(
        """
        homlu|them to him|3pl.acc+3m.dat
        hieli|her/it to me|3f.acc+1sg.dat
        hulek|it to you|3m.acc+2sg.dat
        hom|them / their|3pl
        kom|you (pl.) / your|2pl
        lek|to you|2sg.dat
        lha|to her|3f.dat
        lhom|to them|3pl.dat
        lna|to us|1pl.dat
        ni|me|1sg.acc
        li|to me|1sg.dat
        lu|to him|3m.dat
        ha|her / it (f.)|3sg.f
        na|us / our|1pl
        ek|you / your|2sg
        ok|you / your|2sg
        u|him / it (m.)|3sg.m
        """
    ).map { EncliticPron(suffix: $0[0], gloss: $0[1], tag: $0[2]) }

    static let closedExactMt: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            ma|part_neg|ma|not (ma … -x!)|polarity=neg|mt:neg:ma_x
            qed|aux|qed|progressive (right now!)|aspect=prog|mt:asp:qed_se
            qiegħed|aux|qiegħed|progressive (m.sg.)|aspect=prog,gen=m|mt:asp:qed_se
            qiegħda|aux|qiegħed|progressive (f.sg.)|aspect=prog,gen=f|mt:asp:qed_se
            qegħdin|aux|qiegħed|progressive (pl.)|aspect=prog,num=pl|mt:asp:qed_se
            se|aux|se|will (future)|tense=fut|mt:asp:qed_se
            ser|aux|se|will (future)|tense=fut|mt:asp:qed_se
            ħa|aux|ħa|gonna / let’s (fut.)|tense=fut|mt:asp:qed_se
            kont|aux|kien|I/you was/were|tense=past,num=sg|mt:tense:kien_aux
            kien|aux|kien|was (3sg.m)|tense=past,per=3,num=sg,gen=m|mt:tense:kien_aux
            kienet|aux|kien|was (3sg.f)|tense=past,per=3,num=sg,gen=f|mt:tense:kien_aux
            konna|aux|kien|we were|tense=past,per=1,num=pl|mt:tense:kien_aux
            kienu|aux|kien|they were|tense=past,per=3,num=pl|mt:tense:kien_aux
            ikun|aux|kien|will be (3sg.m)|tense=fut,per=3,num=sg|mt:tense:kien_aux
            għandi|verb|għandi|I have|per=1,num=sg|mt:verb:pseudo_ghand
            għandek|verb|għandi|you have|per=2,num=sg|mt:verb:pseudo_ghand
            għandu|verb|għandi|he has|per=3,num=sg,gen=m|mt:verb:pseudo_ghand
            għandha|verb|għandi|she has|per=3,num=sg,gen=f|mt:verb:pseudo_ghand
            għandna|verb|għandi|we have|per=1,num=pl|mt:verb:pseudo_ghand
            għandhom|verb|għandi|they have|per=3,num=pl|mt:verb:pseudo_ghand
            kelli|verb|kelli|I had|per=1,num=sg,tense=past|mt:verb:pseudo_ghand
            kellu|verb|kelli|he had|per=3,num=sg,tense=past|mt:verb:pseudo_ghand
            naf|verb|naf|I know|per=1,num=sg,tense=impf|mt:tense:IMPF
            taf|verb|naf|you/she know(s)|num=sg,tense=impf|mt:tense:IMPF
            jaf|verb|naf|he knows|per=3,num=sg,tense=impf|mt:tense:IMPF
            mort|verb|mar|I/you went (m-r-r)|num=sg,tense=pfv,root=m-r-r|mt:tense:PFV
            mar|verb|mar|he went (m-r-r)|per=3,num=sg,tense=pfv,root=m-r-r|mt:tense:PFV
            immur|verb|mar|I go|per=1,num=sg,tense=impf,root=m-r-r|mt:tense:IMPF
            tmur|verb|mar|you/she go(es)|num=sg,tense=impf,root=m-r-r|mt:tense:IMPF
            niġi|verb|ġie|I come|per=1,num=sg,tense=impf|mt:tense:IMPF
            ġie|verb|ġie|he came / passive aux.|per=3,num=sg,tense=pfv|mt:tense:PFV
            ġej|verb|ġie|coming (act. ptcp.)|form=ptcp|mt:tense:IMPF
            qal|verb|qal|he said|per=3,num=sg,tense=pfv|mt:tense:PFV
            qalli|verb|qal|he told me (qal + -li)|per=3,num=sg,tense=pfv,obj=1sg.dat|mt:tense:PFV,mt:clitic:enclitic_pron
            rajt|verb|ra|I/you saw|num=sg,tense=pfv|mt:tense:PFV
            rajtu|verb|ra|I saw him/it (rajt + -u)|per=1,num=sg,tense=pfv,obj=3sg.m|mt:tense:PFV,mt:clitic:enclitic_pron
            tajt|verb|ta|I/you gave|num=sg,tense=pfv|mt:tense:PFV
            ktibt|verb|kiteb|I/you wrote (k-t-b)|num=sg,tense=pfv,root=k-t-b|mt:tense:PFV,mt:morph:root_pattern
            kiteb|verb|kiteb|he wrote (k-t-b)|per=3,num=sg,tense=pfv,root=k-t-b|mt:tense:PFV,mt:morph:root_pattern
            nikteb|verb|kiteb|I write (k-t-b)|per=1,num=sg,tense=impf,root=k-t-b|mt:tense:IMPF,mt:morph:root_pattern
            naħdem|verb|ħadem|I work (ħ-d-m)|per=1,num=sg,tense=impf,root=ħ-d-m|mt:tense:IMPF,mt:morph:root_pattern
            jaqra|verb|qara|he reads (q-r-j)|per=3,num=sg,tense=impf,root=q-r-j|mt:tense:IMPF,mt:morph:root_pattern
            qrajt|verb|qara|I/you read (q-r-j)|num=sg,tense=pfv,root=q-r-j|mt:tense:PFV,mt:morph:root_pattern
            qraw|verb|qara|they read (q-r-j)|per=3,num=pl,tense=pfv,root=q-r-j|mt:tense:PFV,mt:morph:root_pattern
            tgħallem|verb|tgħallem|learned (Form V għ-l-m)|per=3,num=sg,tense=pfv,root=għ-l-m|mt:morph:root_pattern
            ejja|verb|ġie|come! (2sg imp.)|mood=imp,num=sg|mt:mood:IMP_PROHIB
            jogħġbok|verb|għoġob|it pleases you (-ok)|per=3,num=sg,obj=2sg,root=għ-ġ-b|mt:clitic:enclitic_pron,mt:morph:root_pattern
            tinkwetax|verb|inkwieta|don’t worry! (prohib. -x)|mood=imp,polarity=neg|mt:mood:IMP_PROHIB,mt:neg:ma_x
            jien|pron|jien|I|per=1,num=sg|mt:pron:core
            jiena|pron|jien|I|per=1,num=sg|mt:pron:core
            int|pron|int|you (sg.)|per=2,num=sg|mt:pron:core
            inti|pron|int|you (sg.)|per=2,num=sg|mt:pron:core
            hu|pron|hu|he / it (m.) / is|per=3,num=sg,gen=m|mt:pron:core
            huwa|pron|hu|he / it (m.) / is|per=3,num=sg,gen=m|mt:pron:core
            hi|pron|hi|she / it (f.) / is|per=3,num=sg,gen=f|mt:pron:core
            hija|pron|hi|she / it (f.) / is|per=3,num=sg,gen=f|mt:pron:core
            aħna|pron|aħna|we|per=1,num=pl|mt:pron:core
            intom|pron|intom|you (pl.)|per=2,num=pl|mt:pron:core
            huma|pron|huma|they / are|per=3,num=pl|mt:pron:core
            dan|pron|dan|this (m.)|gen=m,num=sg|mt:pron:core
            din|pron|din|this (f.)|gen=f,num=sg|mt:pron:core
            dawn|pron|dawn|these|num=pl|mt:pron:core
            dak|pron|dak|that (m.)|gen=m,num=sg|mt:pron:core
            dik|pron|dik|that (f.)|gen=f,num=sg|mt:pron:core
            kollox|pron|kollox|everything||mt:pron:core
            xejn|pron|xejn|nothing / anything · welcome!|polarity=neg|mt:neg:ma_x
            tiegħi|pron|tiegħi|my / mine|poss=1sg|mt:prep:lil_ta
            tiegħek|pron|tiegħek|your / yours|poss=2sg|mt:prep:lil_ta
            tiegħu|pron|tiegħu|his / its|poss=3sg.m|mt:prep:lil_ta
            tagħha|pron|tagħha|her / hers|poss=3sg.f|mt:prep:lil_ta
            miegħek|prep|ma'|with you (ma’ + -ek)|obj=2sg|mt:clitic:enclitic_pron
            miegħi|prep|ma'|with me (ma’ + -i)|obj=1sg|mt:clitic:enclitic_pron
            ta'|prep|ta'|of||mt:prep:lil_ta
            ma'|prep|ma'|with||mt:prep:proclitic
            lil|prep|lil|to / [animate object]||mt:prep:lil_ta
            minn|prep|minn|from / than||mt:prep:proclitic
            fuq|prep|fuq|on / above||mt:prep:proclitic
            għal|prep|għal|for / toward||mt:prep:proclitic
            dwar|prep|dwar|about / concerning||mt:prep:proclitic
            wara|prep|wara|after / behind||mt:prep:proclitic
            qabel|prep|qabel|before||mt:prep:proclitic
            bi|prep|bi|with / by||mt:prep:proclitic
            fi|prep|fi|in||mt:prep:proclitic
            u|conj|u|and||mt:conj:core
            imma|conj|imma|but||mt:conj:core
            iżda|conj|iżda|however / but||mt:conj:core
            jew|conj|jew|or||mt:conj:core
            li|conj_sub|li|that / who / which||mt:conj:core
            għax|conj_sub|għax|because||mt:conj:core
            biex|conj_sub|biex|in order to / so that||mt:conj:core
            jekk|conj_sub|jekk|if||mt:conj:core
            kieku|conj_sub|kieku|if (counterfactual)||mt:conj:core
            meta|conj_sub|meta|when||mt:conj:core
            kif|adv|kif|how?|q=wh|mt:q:wh
            fejn|adv|fejn|where?|q=wh|mt:q:wh
            min|pron|min|who?|q=wh|mt:q:wh
            xi|det|xi|what? / some|q=wh|mt:q:wh
            għaliex|adv|għaliex|why?|q=wh|mt:q:wh
            kemm|adv|kemm|how much/many?|q=wh|mt:q:wh
            aħjar|adj|aħjar|better (elative of tajjeb)|deg=comp|mt:comp:aktar_iktar
            ikbar|adj|ikbar|bigger (elative of kbir)|deg=comp|mt:comp:aktar_iktar
            iktar|adv|iktar|more / most|deg=comp|mt:comp:aktar_iktar
            aktar|adv|aktar|more / most|deg=comp|mt:comp:aktar_iktar
            ħafna|adv|ħafna|very / many / a lot||mt:pos:adv
            tajjeb|adj|tajjeb|good / well / fine||mt:pos:adj
            issa|adv|issa|now||mt:pos:adv
            illum|adv|illum|today||mt:pos:adv
            għada|adv|għada|tomorrow||mt:pos:adv
            ilbieraħ|adv|ilbieraħ|yesterday||mt:pos:adv
            kmieni|adv|kmieni|early||mt:pos:adv
            biss|adv|biss|only / just||mt:pos:adv
            ukoll|adv|ukoll|also / too||mt:pos:adv
            hawn|adv|hawn|here||mt:pos:adv
            hemm|verb|hemm|there is / there||mt:pos:adv
            mela|intj|mela|well then / of course!||mt:pos:adv
            bonġu|intj|bonġu|good morning / hello!||mt:pos:adv
            bonswa|intj|bonswa|good evening!||mt:pos:adv
            grazzi|intj|grazzi|thank you!||mt:pos:adv
            iva|intj|iva|yes||mt:pos:adv
            le|intj|le|no|polarity=neg|mt:neg:ma_x
            ċaw|intj|ċaw|bye / hi!||mt:pos:adv
            saħħa|intj|saħħa|bye / health / cheers!||mt:pos:adv
            """
        ).map {
            (
                $0[0],
                ClosedSpec(
                    pos: $0[1],
                    lemma: $0[2],
                    gloss: $0[3],
                    features: V2GrammarPackHelper.parseFeatMap($0[4]),
                    cardIds: $0[5].split(separator: ",").map(String.init)
                )
            )
        }
    )

    private static let progParticles: Set<String> = ["qed", "qiegħed", "qiegħda", "qegħdin"]
    private static let futParticles: Set<String> = ["se", "ser", "ħa"]

    static func foldMt(_ s: String) -> String {
        s.lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
    }

    static func asciiFoldMt(_ s: String) -> String {
        let base = V2GrammarPackHelper.scalarReplace(foldMt(s), of: "ħ", with: "h")
        return V2GrammarPackHelper.stripNonSpacingMarks(base)
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let norm = foldMt(raw)
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            addPairConstructions(
                tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, norm: norm, feats: feats, out: &out
            )
            addUnaryConstructions(wi: wi, raw: raw, p: p, feats: feats, out: &out)
            addAspectConstructions(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, norm: norm, out: &out)
        }
        return out
    }

    private static func addPairConstructions(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        k: Int,
        wi: Int,
        raw: String,
        norm: String,
        feats: [String: String],
        out: inout [ClauseBracket]
    ) {
        if let sun = feats["sun_letter"], !sun.isEmpty, k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let r2 = tokens[wj].raw
            out.append(
                ClauseBracket(
                    type: "sun_letter_assimilation_mt",
                    shortLabel: "sun letter \(raw)",
                    label: "Maltese sun-letter assimilation (\(raw)\(r2))",
                    surface: "\(raw)\(r2)",
                    explanation: "Definite article il- assimilates to coronal sun letter “\(sun)” → “\(raw)\(r2)”.",
                    startIdx: wi,
                    endIdx: wj
                )
            )
        }
        if (norm == "ma" || norm == "m'") && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let r2 = tokens[wj].raw
            let nextNeg =
                tokens[wj].primary?.features["polarity"] == "neg"
                || V2GrammarPackHelper.scalarHasSuffix(r2.lowercased(), "x")
            if nextNeg {
                let sep = norm == "m'" ? "" : " "
                out.append(
                    ClauseBracket(
                        type: "circumfix_negation_ma_x_mt",
                        shortLabel: "ma … -x",
                        label: "Circumfix negation (\(raw)\(sep)\(r2))",
                        surface: "\(raw)\(sep)\(r2)",
                        explanation:
                            "Maltese two-part circumfix negation wraps the predicate in ma/m’ … -x!",
                        startIdx: wi,
                        endIdx: wj
                    )
                )
            }
        }
    }

    private static func addUnaryConstructions(
        wi: Int,
        raw: String,
        p: UniversalEntry?,
        feats: [String: String],
        out: inout [ClauseBracket]
    ) {
        let lem = p?.lemma ?? ""
        if feats["num"] == "du" {
            let extra = p?.extraNote ?? ""
            out.append(
                ClauseBracket(
                    type: "dual_number_mt",
                    shortLabel: "dual -ejn",
                    label: "Live Semitic dual number (\(raw))",
                    surface: raw,
                    explanation: extra.isEmpty ? "Dual number on \(lem)." : extra,
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
        if let obj = feats["obj"], !obj.isEmpty {
            out.append(
                ClauseBracket(
                    type: "enclitic_pronoun_mt",
                    shortLabel: "enclitic pron.",
                    label: "Suffixed pronoun (\(raw))",
                    surface: raw,
                    explanation: "Pronoun suffix (\(obj)) attached directly onto \(lem).",
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
    }

    private static func addAspectConstructions(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        k: Int,
        wi: Int,
        raw: String,
        norm: String,
        out: inout [ClauseBracket]
    ) {
        guard k + 1 < wordIdxs.count else { return }
        let wj = wordIdxs[k + 1]
        let r2 = tokens[wj].raw
        if progParticles.contains(norm) {
            out.append(
                ClauseBracket(
                    type: "progressive_qed_mt",
                    shortLabel: "qed + impf.",
                    label: "Live progressive (\(raw) \(r2))",
                    surface: "\(raw) \(r2)",
                    explanation: "Progressive particle qed + imperfective verb marks an action underway right now.",
                    startIdx: wi,
                    endIdx: wj
                )
            )
        }
        if futParticles.contains(norm) {
            out.append(
                ClauseBracket(
                    type: "future_se_mt",
                    shortLabel: "\(norm) + impf.",
                    label: "Maltese future (\(raw) \(r2))",
                    surface: "\(raw) \(r2)",
                    explanation: "Future particle \(raw) + imperfective verb.",
                    startIdx: wi,
                    endIdx: wj
                )
            )
        }
    }
}
