import Foundation

/// Declarative Swahili (`sw`) Bantu noun-class (ngeli 1–18) concord tables, agglutinative verb
/// prefix slots, verbal extensions, locative `-ni` & copula rules, and East African chat data.
enum SwGrammarRules {
    struct SubjRule: Sendable {
        let prefix: String
        let gloss: String
        let code: String
    }

    struct TenseRule: Sendable {
        let prefix: String
        let gloss: String
        let code: String
        let cardId: String
    }

    struct AdjPrefixRule: Sendable {
        let prefix: String
        let gloss: String
        let cardId: String
    }

    struct HaveSpec: Sendable {
        let lemma: String
        let gloss: String
        let features: [String: String]
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let cardId: String
    }

    struct ExtRule: Sendable {
        let suffix: String
        let gloss: String
        let restoreA: String
    }

    struct PluralNounRule: Sendable {
        let plPrefix: String
        let sgPrefixes: [String]
        let classLabel: String
        let cardId: String
    }

    struct StaticHit: Sendable {
        let lemma: String
        let pos: String
        let shortGloss: String
        let senses: [String]
        let cardIds: [String]
        let subpos: String
        let morphemes: [MorphemePiece]?
        let features: [String: String]
        let extraConcepts: [String]
        let usageLookupKeys: [String]

        init(
            lemma: String,
            pos: String,
            shortGloss: String,
            senses: [String],
            cardIds: [String],
            subpos: String = "",
            morphemes: [MorphemePiece]? = nil,
            features: [String: String] = [:],
            extraConcepts: [String] = [],
            usageLookupKeys: [String] = []
        ) {
            self.lemma = lemma
            self.pos = pos
            self.shortGloss = shortGloss
            self.senses = senses
            self.cardIds = cardIds
            self.subpos = subpos
            self.morphemes = morphemes
            self.features = features
            self.extraConcepts = extraConcepts
            self.usageLookupKeys = usageLookupKeys
        }
    }

    static let tokenRegexSw = try! NSRegularExpression(
        pattern:
            #"[A-Za-z'’]++(?:-[A-Za-z'’]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”‘’«»—–…]+$"#)

    static let subjAff: [SubjRule] = V2GrammarPackHelper.parseTableRows(
        """
        ni|1sg (I)|1sg
        tu|1pl (we)|1pl
        wa|3pl/cl.2 (they)|3pl/c2
        vi|cl.8 (things pl.)|c8
        ki|cl.7 (thing sg.)|c7
        ch|cl.7 (before V)|c7
        vy|cl.8 (before V)|c8
        li|cl.5 (sg.)|c5
        ya|cl.6 (pl.)|c6
        zi|cl.10 (pl.)|c10
        pa|cl.16 (spot loc.)|c16
        ku|cl.15/17 (inf./loc.)|c17
        kw|cl.15/17 (before V)|c17
        mu|cl.18 (inside loc.)|c18
        u|2sg (you) / cl.3,11|2sg/c3
        a|3sg/cl.1 (he/she)|3sg/c1
        m|2pl (you all)|2pl
        i|cl.4/9|c9/c4
        """
    ).map { SubjRule(prefix: $0[0], gloss: $0[1], code: $0[2]) }

    static let subjNeg: [SubjRule] = V2GrammarPackHelper.parseTableRows(
        """
        hatu|neg 1pl (we not)|1pl
        hawa|neg 3pl/cl.2 (they not)|3pl/c2
        ham|neg 2pl (you-pl not)|2pl
        havi|neg cl.8|c8
        haki|neg cl.7|c7
        hali|neg cl.5|c5
        haya|neg cl.6|c6
        hazi|neg cl.10|c10
        hapa|neg cl.16|c16
        haku|neg cl.17|c17
        hai|neg cl.4/9|c9/c4
        hau|neg cl.3/11|c3
        si|neg 1sg (I not)|1sg
        hu|neg 2sg (you not)|2sg
        ha|neg 3sg/cl.1 (he/she not)|3sg/c1
        """
    ).map { SubjRule(prefix: $0[0], gloss: $0[1], code: $0[2]) }

    static let tenseAff: [TenseRule] = V2GrammarPackHelper.parseTableRows(
        """
        mesha|already (-mesha-)|perf_already|sw:v:tense_aff
        ngali|past cond. (would have)|cond_past|sw:v:ki_ka_cond
        nge|pres. cond. (would)|cond|sw:v:ki_ka_cond
        na|pres./prog. (-na-)|pres|sw:v:tense_aff
        li|past (-li-)|past|sw:v:tense_aff
        ta|future (-ta-)|fut|sw:v:tense_aff
        me|perfect (-me-)|perf|sw:v:tense_aff
        ki|if/while (-ki-)|sit|sw:v:ki_ka_cond
        ka|narrative (-ka-)|narr|sw:v:ki_ka_cond
        """
    ).map { TenseRule(prefix: $0[0], gloss: $0[1], code: $0[2], cardId: $0[3]) }

    static let tenseNeg: [TenseRule] = V2GrammarPackHelper.parseTableRows(
        """
        ngali|would not have|cond_past|sw:v:ki_ka_cond
        nge|would not|cond|sw:v:ki_ka_cond
        ku|past neg (-ku-)|past_neg|sw:v:neg
        ja|not yet (-ja-)|not_yet|sw:v:neg
        ta|future neg (-ta-)|fut_neg|sw:v:neg
        ki|if not (-sipo-/-ki-)|sit_neg|sw:v:ki_ka_cond
        """
    ).map { TenseRule(prefix: $0[0], gloss: $0[1], code: $0[2], cardId: $0[3]) }

    static let relInfix: [(prefix: String, gloss: String)] = [
        ("cho", "rel cl.7 (which)"), ("vyo", "rel cl.8 (which/how)"),
        ("ye", "rel cl.1 (who)"), ("lo", "rel cl.5 (which)"),
        ("yo", "rel cl.4/6/9 (which)"), ("zo", "rel cl.10 (which)"),
        ("po", "rel cl.16 (when/where)"), ("ko", "rel cl.17 (where)"),
        ("mo", "rel cl.18 (wherein)"), ("wo", "rel cl.2/3/11"),
        ("o", "rel cl.2/3/11 (who/which)")
    ]

    static let objPrefix: [(prefix: String, gloss: String)] = [
        ("ji", "oneself (refl.)"), ("ni", "me (1sg obj.)"),
        ("ku", "you (2sg obj.)"), ("tu", "us (1pl obj.)"),
        ("wa", "them (3pl/c2 obj.)"), ("mw", "him/her (before V)"),
        ("vi", "them (cl.8 obj.)"), ("ki", "it (cl.7 obj.)"),
        ("li", "it (cl.5 obj.)"), ("ya", "them (cl.6 obj.)"),
        ("zi", "them (cl.10 obj.)"), ("m", "him/her (cl.1 obj.)"),
        ("u", "it (cl.3/11 obj.)"), ("i", "it/them (cl.4/9 obj.)")
    ]

    static let monosyllabicRoots: [String: String] = [
        "ja": "come", "la": "eat", "nywa": "drink", "fa": "die",
        "wa": "be / become", "pa": "give", "cha": "dawn / fear", "nya": "rain"
    ]

    static let adjPrefixes: [AdjPrefixRule] = V2GrammarPackHelper.parseTableRows(
        """
        mw|cl.1/3 (before V)|sw:nc:1_2
        wa|cl.2 pl.|sw:nc:1_2
        mi|cl.4 pl.|sw:nc:3_4_11
        ma|cl.6 pl.|sw:nc:5_6
        ji|cl.5 sg.|sw:nc:5_6
        ki|cl.7 sg.|sw:nc:7_8
        ch|cl.7 (before V)|sw:nc:7_8
        vi|cl.8 pl.|sw:nc:7_8
        vy|cl.8 (before V)|sw:nc:7_8
        ny|cl.9/10 (before V)|sw:nc:9_10
        pa|cl.16 loc.|sw:nc:15_18_loc
        ku|cl.15/17|sw:nc:15_18_loc
        m|cl.1/3 sg.|sw:nc:1_2
        n|cl.9/10|sw:nc:9_10
        """
    ).map { AdjPrefixRule(prefix: $0[0], gloss: $0[1], cardId: $0[2]) }

    static let possStems: [String: (stem: String, gloss: String)] = [
        "angu": ("-angu", "my"), "ako": ("-ako", "your"), "ake": ("-ake", "his/her/its"),
        "etu": ("-etu", "our"), "enu": ("-enu", "your (pl.)"), "ao": ("-ao", "their")
    ]

    static let possConcords: [(concord: String, desc: String)] = [
        ("vy", "cl.8"), ("ch", "cl.7"), ("kw", "cl.15/17"), ("mw", "cl.18"),
        ("w", "cl.1/2/3/11"), ("y", "cl.4/6/9"), ("l", "cl.5"), ("z", "cl.10"), ("p", "cl.16")
    ]

    static let locCopulaSubj: [String: String] = [
        "ni": "1sg (I am)", "u": "2sg (you are)", "yu": "3sg/cl.1 (he/she is)", "tu": "1pl (we are)",
        "m": "2pl (you all are)", "wa": "3pl/cl.2 (they are)", "i": "cl.4/9 (it is)", "zi": "cl.10 (they are)",
        "ki": "cl.7 (it is)", "vi": "cl.8 (they are)", "li": "cl.5 (it is)", "ya": "cl.6 (they are)",
        "pa": "cl.16 (there is)", "ku": "cl.17 (there is)"
    ]

    static let haveForms: [String: HaveSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            nina|na|I have|per=1,num=sg,tense=pres
            una|na|you have|per=2,num=sg,tense=pres
            ana|na|he/she has|per=3,num=sg,tense=pres
            tuna|na|we have|per=1,num=pl,tense=pres
            mna|na|you (pl.) have|per=2,num=pl,tense=pres
            wana|na|they have|per=3,num=pl,tense=pres
            kuna|kuna|there is / are|cl=17,tense=pres
            pana|pana|there is (right here)|cl=16,tense=pres
            sina|sina|I don’t have|per=1,num=sg,neg=yes
            huna|huna|you don’t have|per=2,num=sg,neg=yes
            hana|hana|he/she doesn’t have|per=3,num=sg,neg=yes
            hatuna|hatuna|we don’t have|per=1,num=pl,neg=yes
            hamna|hamna|you-pl don’t have / there isn’t|neg=yes
            hawana|hawana|they don’t have|per=3,num=pl,neg=yes
            hakuna|hakuna|there is no|cl=17,neg=yes
            hapana|hapana|no / there isn’t here|cl=16,neg=yes
            """
        ).map { ($0[0], HaveSpec(lemma: $0[1], gloss: $0[2], features: V2GrammarPackHelper.parseFeatMap($0[3]))) }
    )

    static let extRules: [ExtRule] = V2GrammarPackHelper.parseTableRows(
        """
        ishwa|caus. + passive|a
        eshwa|caus. + passive|a
        liwa|appl. + passive|a
        lewa|appl. + passive|a
        iwa|passive (-iw-)|a
        ewa|passive (-ew-)|a
        ika|stative (-ik-)|a
        eka|stative (-ek-)|a
        isha|causative (-ish-)|a
        esha|causative (-esh-)|a
        ana|reciprocal (-an-)|a
        lia|applicative (-li-)|a
        lea|applicative (-le-)|a
        wa|passive (-w-)|a
        ia|applicative (-i-)|a
        ea|applicative (-e-)|a
        """
    ).map { ExtRule(suffix: $0[0], gloss: $0[1], restoreA: $0[2]) }

    static let pluralNounRules: [PluralNounRule] = [
        PluralNounRule(plPrefix: "wa", sgPrefixes: ["m", "mw"], classLabel: "cl.2 pl.", cardId: "sw:nc:1_2"),
        PluralNounRule(plPrefix: "vi", sgPrefixes: ["ki", "ch"], classLabel: "cl.8 pl.", cardId: "sw:nc:7_8"),
        PluralNounRule(plPrefix: "vy", sgPrefixes: ["ch", "ki"], classLabel: "cl.8 pl.", cardId: "sw:nc:7_8"),
        PluralNounRule(plPrefix: "mi", sgPrefixes: ["m", "mw"], classLabel: "cl.4 pl.", cardId: "sw:nc:3_4_11"),
        PluralNounRule(plPrefix: "ma", sgPrefixes: ["", "ji", "j"], classLabel: "cl.6 pl.", cardId: "sw:nc:5_6")
    ]

    static let closedSw: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            ni|aux|ni|am / is / are|sw:v:cop_have
            si|aux|si|am/is/are not|sw:v:cop_have
            na|prep|na|and / with / by|sw:pos:assoc_prep_conj
            kwa|prep|kwa|by / for / to / at|sw:pos:assoc_prep_conj
            katika|prep|katika|in / inside / at|sw:pos:assoc_prep_conj
            kwenye|prep|kwenye|in / on / having|sw:pos:assoc_prep_conj
            bila|prep|bila|without|sw:pos:assoc_prep_conj
            mpaka|prep|mpaka|until / up to|sw:pos:assoc_prep_conj
            hadi|prep|hadi|until / up to|sw:pos:assoc_prep_conj
            toka|prep|toka|from / since|sw:pos:assoc_prep_conj
            kutoka|prep|toka|from|sw:pos:assoc_prep_conj
            kuhusu|prep|husu|about / concerning|sw:pos:assoc_prep_conj
            wa|prep|wa|of (cl. 1/2/3/11)|sw:pos:assoc_prep_conj
            ya|prep|ya|of (cl. 4/6/9)|sw:pos:assoc_prep_conj
            cha|prep|cha|of (cl. 7)|sw:pos:assoc_prep_conj
            vya|prep|vya|of (cl. 8)|sw:pos:assoc_prep_conj
            la|prep|la|of (cl. 5)|sw:pos:assoc_prep_conj
            za|prep|za|of (cl. 10)|sw:pos:assoc_prep_conj
            pa|prep|pa|of (cl. 16 spot)|sw:pos:assoc_prep_conj
            mwa|prep|mwa|of (cl. 18 inside)|sw:pos:assoc_prep_conj
            lakini|conj|lakini|but / however|sw:pos:assoc_prep_conj
            bali|conj|bali|rather / on the contrary|sw:pos:assoc_prep_conj
            au|conj|au|or|sw:pos:assoc_prep_conj
            ama|conj|ama|or / either|sw:pos:assoc_prep_conj
            tena|adv|tena|again / furthermore|sw:pos:pron_adv
            kwamba|conj_sub|kwamba|that (clause)|sw:pos:assoc_prep_conj
            ili|conj_sub|ili|in order that (+ -e)|sw:pos:assoc_prep_conj
            kama|conj_sub|kama|if / like / around|sw:pos:assoc_prep_conj
            ingawa|conj_sub|ingawa|although|sw:pos:assoc_prep_conj
            tangu|conj_sub|tangu|since|sw:pos:assoc_prep_conj
            mimi|pron|mimi|I / me|sw:pos:pron_adv
            wewe|pron|wewe|you (sg.)|sw:pos:pron_adv
            yeye|pron|yeye|he / she|sw:pos:pron_adv
            sisi|pron|sisi|we / us|sw:pos:pron_adv
            nyinyi|pron|nyinyi|you (pl.)|sw:pos:pron_adv
            ninyi|pron|ninyi|you (pl.)|sw:pos:pron_adv
            wao|pron|wao|they / them|sw:pos:pron_adv
            hii|det|hii|this (cl. 9) / these (cl. 4)|sw:pos:adj_num_dem
            hiyo|det|hiyo|that (mentioned, cl. 9)|sw:pos:adj_num_dem
            ile|det|ile|that (cl. 9/4)|sw:pos:adj_num_dem
            huu|det|huu|this (cl. 3/11)|sw:pos:adj_num_dem
            huyu|det|huyu|this person (cl. 1)|sw:pos:adj_num_dem
            hawa|det|hawa|these people (cl. 2)|sw:pos:adj_num_dem
            hiki|det|hiki|this (cl. 7)|sw:pos:adj_num_dem
            hivi|det|hivi|these (cl. 8) / like this|sw:pos:adj_num_dem
            kile|det|kile|that (cl. 7)|sw:pos:adj_num_dem
            vile|det|vile|those (cl. 8)|sw:pos:adj_num_dem
            hili|det|hili|this (cl. 5)|sw:pos:adj_num_dem
            hilo|det|hilo|that (mentioned, cl. 5)|sw:pos:adj_num_dem
            haya|det|haya|these (cl. 6) / alright!|sw:pos:adj_num_dem
            hizi|det|hizi|these (cl. 10)|sw:pos:adj_num_dem
            zile|det|zile|those (cl. 10)|sw:pos:adj_num_dem
            kila|det|kila|every / each|sw:pos:adj_num_dem
            je|part|je|Q? / how?|sw:pos:assoc_prep_conj
            sana|adv|sana|very / very much|sw:pos:pron_adv
            sasa|adv|sasa|now|sw:pos:pron_adv
            bado|adv|bado|still / not yet|sw:pos:pron_adv
            tayari|adj|tayari|ready / already|sw:pos:adj_num_dem
            leo|adv|leo|today|sw:pos:pron_adv
            kesho|adv|kesho|tomorrow|sw:pos:pron_adv
            jana|adv|jana|yesterday|sw:pos:pron_adv
            hapa|adv|hapa|right here (cl. 16)|sw:nc:15_18_loc
            pale|adv|pale|over there (cl. 16)|sw:nc:15_18_loc
            huku|adv|huku|around here / while (cl. 17)|sw:nc:15_18_loc
            kule|adv|kule|over there (cl. 17)|sw:nc:15_18_loc
            wapi|adv|wapi|where?|sw:pos:pron_adv
            lini|adv|lini|when?|sw:pos:pron_adv
            nani|pron|nani|who?|sw:pos:pron_adv
            nini|pron|nini|what?|sw:pos:pron_adv
            gani|det|gani|what kind of / which?|sw:pos:adj_num_dem
            vipi|pron|vipi|how? / what’s up?|sw:pos:pron_adv
            mambo|noun|jambo|what’s up! / matters (cl. 6)|sw:nc:5_6
            habari|noun|habari|news / how is…? (cl. 9/10)|sw:nc:9_10
            poa|adj|poa|cool! / great! (chat)|sw:pos:adj_num_dem
            sawa|adj|sawa|okay! / equal|sw:pos:adj_num_dem
            safi|adj|safi|clean / awesome! (invar.)|sw:pos:adj_num_dem
            freshi|adj|freshi|fresh! / great! (slang)|sw:pos:adj_num_dem
            asante|intj|asante|thank you!|sw:pos:pron_adv
            asanteni|intj|asante|thank you all! (2pl)|sw:pos:pron_adv
            karibu|intj|karibu|welcome! / near|sw:pos:pron_adv
            karibuni|intj|karibu|welcome (all)!|sw:pos:pron_adv
            pole|intj|pole|empathy / take heart!|sw:pos:pron_adv
            poleni|intj|pole|empathy to you all!|sw:pos:pron_adv
            samahani|intj|samahani|excuse me / sorry!|sw:pos:pron_adv
            tafadhali|intj|tafadhali|please|sw:pos:pron_adv
            basi|part|basi|well then / enough!|sw:pos:pron_adv
            kweli|adv|kweli|truly / really!|sw:pos:pron_adv
            ndiyo|intj|ndiyo|yes / indeed|sw:pos:pron_adv
            shikamoo|intj|shikamoo|respectful greeting to elder|sw:pos:pron_adv
            marahaba|intj|marahaba|elder’s reply to Shikamoo|sw:pos:pron_adv
            twende|verb|enda|let’s go! (tu+end+e)|sw:v:subj_imp
            njoo|verb|ja|come! (2sg imp.)|sw:v:subj_imp
            njooni|verb|ja|come (all)! (2pl imp.)|sw:v:subj_imp
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], cardId: $0[4])) }
    )

    private static let cl1Nouns: Set<String> = [
        "mtu", "mtoto", "mwalimu", "mwanafunzi", "mgeni", "mzee", "mke",
        "mume", "mungu", "rafiki", "daktari", "baba", "mama", "kaka", "dada"
    ]
    private static let cl2Nouns: Set<String> = [
        "watu", "watoto", "walimu", "wanafunzi", "wageni", "wazee", "wanawake", "wanaume"
    ]
    static let posFallbackCards: [String: String] = [
        "noun": "sw:nc:9_10", "propn": "sw:nc:1_2", "adj": "sw:pos:adj_num_dem",
        "num": "sw:pos:adj_num_dem", "det": "sw:pos:adj_num_dem", "verb": "sw:v:tense_aff",
        "aux": "sw:v:cop_have", "pron": "sw:pos:pron_adv", "adv": "sw:pos:pron_adv",
        "intj": "sw:pos:pron_adv", "prep": "sw:pos:assoc_prep_conj", "conj": "sw:pos:assoc_prep_conj",
        "conj_sub": "sw:pos:assoc_prep_conj", "part": "sw:pos:assoc_prep_conj"
    ]
    static let monoKuTenses: Set<String> = [
        "pres", "past", "fut", "perf", "perf_already", "cond", "cond_past"
    ]
    static let coreSubjPrefixes: Set<String> = ["ni", "u", "a", "tu", "m", "wa"]
    static let lexPreferredPos: Set<String> = [
        "noun", "adj", "adv", "prep", "conj", "pron", "intj", "propn"
    ]
    static let naPrepPrevs: Set<String> = [
        "pamoja", "karibu", "sawa", "tofauti", "mbali", "kulingana", "kutokana", "kuhusiana"
    ]
    static let locCopulaClitics: [(String, String)] = [
        ("po", "specific spot cl.16"), ("ko", "area/location cl.17"), ("mo", "inside cl.18")
    ]
    private static let vowels: Set<Character> = Set("aeiou")

    static func foldSw(_ s: String) -> String {
        s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "’", with: "'")
    }

    static func stripLeadingHyphens(_ s: String) -> String {
        var out = s
        while out.hasPrefix("-") { out.removeFirst() }
        return out
    }

    static func matchStaticWord(
        _ norm: String, prevNorm: String, prevIsPassive: Bool
    ) -> StaticHit? {
        if norm == "na" {
            let isPrep = prevIsPassive || naPrepPrevs.contains(prevNorm)
            return StaticHit(
                lemma: "na", pos: isPrep ? "prep" : "conj",
                shortGloss: isPrep ? "with / by" : "and / with",
                senses: [isPrep ? "preposition 'with / by'" : "conjunction / linker 'and / with'"],
                cardIds: ["sw:pos:assoc_prep_conj"], usageLookupKeys: ["na"]
            )
        }
        if let h = haveForms[norm] {
            return StaticHit(
                lemma: h.lemma, pos: "verb", shortGloss: h.gloss,
                senses: ["Swahili present possession/existence (\(h.gloss))"],
                cardIds: ["sw:v:cop_have"], subpos: "have / exist", features: h.features,
                extraConcepts: h.features["neg"] != nil ? ["sw:negation_tenses"] : [],
                usageLookupKeys: ["na"]
            )
        }
        if let hit = matchLocCopulaRelAndPoss(norm) { return hit }
        if let cl = closedSw[norm] {
            return StaticHit(
                lemma: cl.lemma, pos: cl.pos, shortGloss: cl.gloss, senses: [cl.gloss],
                cardIds: [cl.cardId], usageLookupKeys: [cl.lemma, norm]
            )
        }
        return nil
    }

    private static func matchLocCopulaRelAndPoss(_ norm: String) -> StaticHit? {
        for (lloc, ldesc) in locCopulaClitics {
            if norm.hasSuffix(lloc) && norm.count > 2,
                let sgl = locCopulaSubj[String(norm.dropLast(2))]
            {
                let sp = String(norm.dropLast(2))
                return StaticHit(
                    lemma: "kuwa", pos: "aux", shortGloss: "\(sgl) at/here",
                    senses: ["locative present copula (\(sgl), \(ldesc))"],
                    cardIds: ["sw:v:cop_have", "sw:nc:15_18_loc"], subpos: "loc. copula (-\(lloc))",
                    morphemes: [
                        MorphemePiece(form: sp, gloss: sgl, role: "subj"),
                        MorphemePiece(form: lloc, gloss: ldesc, role: "loc")
                    ],
                    features: ["loc": lloc], extraConcepts: ["sw:locative_ni_associative"]
                )
            }
            if norm.hasPrefix("ha") && norm.hasSuffix(lloc) && norm.count >= 4,
                locCopulaSubj[String(norm.dropFirst(2).dropLast(2))] != nil
            {
                return StaticHit(
                    lemma: "kuwa", pos: "aux", shortGloss: "is not there",
                    senses: ["negative locative copula (\(norm))"],
                    cardIds: ["sw:v:cop_have", "sw:v:neg"], subpos: "neg loc. (-\(lloc))",
                    features: ["loc": lloc, "neg": "yes"]
                )
            }
        }
        if norm.hasPrefix("amba") && norm.count >= 6 {
            let relTail = String(norm.dropFirst(4))
            return StaticHit(
                lemma: "amba", pos: "pron", shortGloss: "who / which / that",
                senses: ["relative pronoun amba- + -\(relTail)"], cardIds: ["sw:v:obj_rel"],
                subpos: "rel -\(relTail)",
                morphemes: [
                    MorphemePiece(form: "amba", gloss: "who/which", role: "rel"),
                    MorphemePiece(form: relTail, gloss: "class concord", role: "concord")
                ],
                extraConcepts: ["sw:noun_classes"]
            )
        }
        for (pc, pcdesc) in possConcords where norm.hasPrefix(pc) {
            let pstemRaw = String(norm.dropFirst(pc.count))
            guard let pstem = possStems[pstemRaw] else { continue }
            return StaticHit(
                lemma: norm, pos: "det", shortGloss: "\(pstem.gloss) (\(pcdesc))",
                senses: ["class-agreeing possessive '\(pstem.gloss)' (\(pcdesc))"],
                cardIds: ["sw:pos:pron_adv"], subpos: "poss (\(pcdesc))",
                morphemes: [
                    MorphemePiece(form: pc, gloss: pcdesc, role: "concord"),
                    MorphemePiece(form: pstemRaw, gloss: pstem.gloss, role: "poss")
                ],
                extraConcepts: ["sw:noun_classes"]
            )
        }
        return nil
    }

    static func inferSwNounClass(_ surfNorm: String) -> (String, String) {
        if cl1Nouns.contains(surfNorm) { return ("1", "sw:nc:1_2") }
        if cl2Nouns.contains(surfNorm) { return ("2", "sw:nc:1_2") }
        if surfNorm.hasPrefix("ki") && surfNorm != "kila" { return ("7", "sw:nc:7_8") }
        if surfNorm.hasPrefix("vi") && surfNorm.count >= 4 { return ("8", "sw:nc:7_8") }
        if surfNorm.hasPrefix("ch") && surfNorm.count >= 4 { return ("7", "sw:nc:7_8") }
        if surfNorm.hasPrefix("vy") && surfNorm.count >= 4 { return ("8", "sw:nc:7_8") }
        if surfNorm.hasPrefix("mi") && surfNorm.count >= 4 { return ("4", "sw:nc:3_4_11") }
        if surfNorm.hasPrefix("ma") && surfNorm.count >= 4 { return ("6", "sw:nc:5_6") }
        if (surfNorm.hasPrefix("m") || surfNorm.hasPrefix("mw")) && surfNorm.count >= 3 {
            let second = surfNorm[surfNorm.index(after: surfNorm.startIndex)]
            if !vowels.contains(second) { return ("3", "sw:nc:3_4_11") }
        }
        if surfNorm.hasPrefix("u") && surfNorm.count >= 4 { return ("11", "sw:nc:3_4_11") }
        if surfNorm.hasPrefix("ku") && surfNorm.count >= 4 { return ("15", "sw:nc:15_18_loc") }
        return ("9/10", "sw:nc:9_10")
    }

    static func detectConstructions(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for t in wToks {
            guard let p = t.primary else { continue }
            let roles = Set(p.morphemes.map(\.role))
            if p.pos == "verb" && p.morphemes.count >= 4
                && (roles.contains("tense") || roles.contains("subj_neg"))
            {
                let chain = p.morphemes.map(\.form).joined(separator: "-")
                out.append(
                    ClauseBracket(
                        type: "bantu_verb_complex",
                        shortLabel: chain,
                        label: "Bantu agglutinative verb complex (\(chain))",
                        surface: t.raw,
                        explanation:
                            "Swahili packs Subject + Tense + (Relative) + (Object) + Root"
                            + " + (Extensions) + Final Vowel into a single word."
                    )
                )
            }
            if roles.contains("ext") {
                out.append(
                    ClauseBracket(
                        type: "verbal_extension",
                        shortLabel: "mnyambuliko",
                        label: "Bantu verbal extension (-w- / -i- / -an- / -ish-)",
                        surface: t.raw,
                        explanation:
                            "Derivational root suffix shifting valency (passive, applicative"
                            + " 'for/to', reciprocal 'each other', or causative)."
                    )
                )
            }
            if p.features["case"] == "loc" {
                out.append(
                    ClauseBracket(
                        type: "locative_ni",
                        shortLabel: "-ni (16–18)",
                        label: "Locative -ni suffix (Classes 16–18)",
                        surface: t.raw,
                        explanation:
                            "Turns a noun into 'in/at/to/from' and shifts agreement"
                            + " to locative Classes 16–18 (pa-/ku-/mu-)."
                    )
                )
            }
        }
        return out
    }
}
