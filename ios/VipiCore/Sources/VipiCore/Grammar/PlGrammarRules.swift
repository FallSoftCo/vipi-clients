import Foundation

/// Static Polish (`pl`) linguistic tables, 7-case & mobile-clitic rules, feature decoders, and
/// clause-level syntax detector.
enum PlGrammarRules {
    struct MobileHostSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let cliticSuffix: String
        let features: [String: String]
    }

    struct VerbMobileEnding: Sendable {
        let suffix: String
        let features: [String: String]
        let morphemes: [MorphemePiece]
    }

    struct PanPaniSpec: Sendable {
        let lemma: String
        let gloss: String
        let caseTag: String
    }

    struct BycFormSpec: Sendable {
        let subpos: String
        let features: [String: String]
    }

    struct ClosedPlSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let rawChunkRegex = try! NSRegularExpression(
        pattern:
            #"[A-Za-zĄĆĘŁŃÓŚŹŻąćęłńóśźż0-9]++(?:-[A-Za-zĄĆĘŁŃÓŚŹŻąćęłńóśźż0-9]++)*+|[.,!?;:()\[\]"“”„«»—–…]+|\s+|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–…\-]+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zĄĆĘŁŃÓŚŹŻąćęłńóśźż]"#)
    static let endPuncts: Set<String> = [".", "!", "?", "„", "\""]

    static let mobileHostCliticsPl: [String: MobileHostSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            gdybym|conj_sub|gdyby|if I (would)|bym|per=1,num=sg,mood=cond
            gdybyś|conj_sub|gdyby|if you (would)|byś|per=2,num=sg,mood=cond
            gdybyśmy|conj_sub|gdyby|if we (would)|byśmy|per=1,num=pl,mood=cond
            gdybyście|conj_sub|gdyby|if you all (would)|byście|per=2,num=pl,mood=cond
            żebym|conj_sub|żeby|so that I|m|per=1,num=sg,mood=cond
            żebyś|conj_sub|żeby|so that you|ś|per=2,num=sg,mood=cond
            żebyśmy|conj_sub|żeby|so that we|śmy|per=1,num=pl,mood=cond
            żebyście|conj_sub|żeby|so that you all|ście|per=2,num=pl,mood=cond
            abym|conj_sub|aby|so that I|m|per=1,num=sg,mood=cond
            abyś|conj_sub|aby|so that you|ś|per=2,num=sg,mood=cond
            abyśmy|conj_sub|aby|so that we|śmy|per=1,num=pl,mood=cond
            jakbym|conj_sub|jakby|as if I|m|per=1,num=sg,mood=cond
            jakbyś|conj_sub|jakby|as if you|ś|per=2,num=sg,mood=cond
            cośmy|pron|co|what we (did)|śmy|per=1,num=pl,tense=past
            coście|pron|co|what you all (did)|ście|per=2,num=pl,tense=past
            żeśmy|part|że|(emph. past) we|śmy|per=1,num=pl,tense=past
            żeście|part|że|(emph. past) you|ście|per=2,num=pl,tense=past
            """
        ).map {
            (
                $0[0],
                MobileHostSpec(
                    pos: $0[1], lemma: $0[2], gloss: $0[3], cliticSuffix: $0[4],
                    features: V2GrammarPackHelper.parseFeatMap($0[5])
                )
            )
        }
    )

    static let verbMobileEndingsPl: [VerbMobileEnding] = [
        VerbMobileEnding(
            suffix: "byśmy", features: ["per": "1", "num": "pl", "mood": "cond"],
            morphemes: [
                MorphemePiece(form: "by", gloss: "would", role: "clitic"),
                MorphemePiece(form: "śmy", gloss: "1pl", role: "clitic")
            ]
        ),
        VerbMobileEnding(
            suffix: "byście", features: ["per": "2", "num": "pl", "mood": "cond"],
            morphemes: [
                MorphemePiece(form: "by", gloss: "would", role: "clitic"),
                MorphemePiece(form: "ście", gloss: "2pl", role: "clitic")
            ]
        ),
        VerbMobileEnding(
            suffix: "bym", features: ["per": "1", "num": "sg", "mood": "cond"],
            morphemes: [
                MorphemePiece(form: "by", gloss: "would", role: "clitic"),
                MorphemePiece(form: "m", gloss: "1sg", role: "clitic")
            ]
        ),
        VerbMobileEnding(
            suffix: "byś", features: ["per": "2", "num": "sg", "mood": "cond"],
            morphemes: [
                MorphemePiece(form: "by", gloss: "would", role: "clitic"),
                MorphemePiece(form: "ś", gloss: "2sg", role: "clitic")
            ]
        ),
        VerbMobileEnding(
            suffix: "by", features: ["per": "3", "mood": "cond"],
            morphemes: [MorphemePiece(form: "by", gloss: "would", role: "clitic")]
        ),
        VerbMobileEnding(
            suffix: "śmy", features: ["per": "1", "num": "pl", "tense": "past"],
            morphemes: [MorphemePiece(form: "śmy", gloss: "1pl", role: "clitic")]
        ),
        VerbMobileEnding(
            suffix: "ście", features: ["per": "2", "num": "pl", "tense": "past"],
            morphemes: [MorphemePiece(form: "ście", gloss: "2pl", role: "clitic")]
        ),
        VerbMobileEnding(
            suffix: "em", features: ["per": "1", "num": "sg", "gen": "m", "tense": "past"],
            morphemes: [MorphemePiece(form: "em", gloss: "1sg.m", role: "clitic")]
        ),
        VerbMobileEnding(
            suffix: "eś", features: ["per": "2", "num": "sg", "gen": "m", "tense": "past"],
            morphemes: [MorphemePiece(form: "eś", gloss: "2sg.m", role: "clitic")]
        ),
        VerbMobileEnding(
            suffix: "m", features: ["per": "1", "num": "sg", "gen": "f", "tense": "past"],
            morphemes: [MorphemePiece(form: "m", gloss: "1sg.f", role: "clitic")]
        ),
        VerbMobileEnding(
            suffix: "ś", features: ["per": "2", "num": "sg", "gen": "f", "tense": "past"],
            morphemes: [MorphemePiece(form: "ś", gloss: "2sg.f", role: "clitic")]
        )
    ]

    static let panPaniForms: [String: PanPaniSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            pan|Pan|you (sir, nom.)|nom
            pana|Pan|you (sir, acc./gen.)|acc/gen
            panu|Pan|to you (sir, dat.)|dat
            panem|Pan|with you (sir, ins.)|ins
            panie|Pan|sir! (voc./loc.)|voc/loc
            pani|Pani|you (ma’am, nom./gen./dat./loc.)|nom/obl
            panią|Pani|you (ma’am, acc./ins.)|acc/ins
            państwo|Państwo|you all (polite, nom.)|nom
            państwa|Państwo|you all (polite, acc./gen.)|acc/gen
            państwu|Państwo|to you all (polite, dat.)|dat
            """
        ).map { ($0[0], PanPaniSpec(lemma: $0[1], gloss: $0[2], caseTag: $0[3])) }
    )

    static let bycFormsPl: [String: BycFormSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            jestem|1s pres|per=1,num=sg,tense=pres
            jesteś|2s pres|per=2,num=sg,tense=pres
            jest|3s pres|per=3,num=sg,tense=pres
            jesteśmy|1p pres|per=1,num=pl,tense=pres
            jesteście|2p pres|per=2,num=pl,tense=pres
            są|3p pres|per=3,num=pl,tense=pres
            byłem|1s.m past|per=1,num=sg,gen=m,tense=past
            byłam|1s.f past|per=1,num=sg,gen=f,tense=past
            byłeś|2s.m past|per=2,num=sg,gen=m,tense=past
            byłaś|2s.f past|per=2,num=sg,gen=f,tense=past
            był|3s.m past|per=3,num=sg,gen=m,tense=past
            była|3s.f past|per=3,num=sg,gen=f,tense=past
            było|3s.n past|per=3,num=sg,gen=n,tense=past
            byli|3p.vir past|per=3,num=pl,gen=m.pers,tense=past
            były|3p.nvir past|per=3,num=pl,tense=past
            byliśmy|1p.vir past|per=1,num=pl,gen=m.pers,tense=past
            byłyśmy|1p.nvir past|per=1,num=pl,tense=past
            będę|1s fut|per=1,num=sg,tense=fut
            będziesz|2s fut|per=2,num=sg,tense=fut
            będzie|3s fut|per=3,num=sg,tense=fut
            będziemy|1p fut|per=1,num=pl,tense=fut
            będziecie|2p fut|per=2,num=pl,tense=fut
            będą|3p fut|per=3,num=pl,tense=fut
            bądź|2s imp|per=2,num=sg,mood=imp
            """
        ).map { ($0[0], BycFormSpec(subpos: $0[1], features: V2GrammarPackHelper.parseFeatMap($0[2]))) }
    )

    static let prepCasesPl: [String: String] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            do|genitive
            od|genitive
            bez|genitive
            dla|genitive
            u|genitive
            koło|genitive
            obok|genitive
            podczas|genitive
            dzięki|dative
            przeciw|dative
            ku|dative
            przez|accusative
            przy|locative
            w|locative (static) / accusative (motion)
            we|locative (static) / accusative (motion)
            na|locative (static) / accusative (motion)
            o|locative (about) / accusative (for)
            po|locative (after/along) / accusative (for)
            z|instrumental (with) / genitive (from)
            ze|instrumental (with) / genitive (from)
            przed|instrumental (static) / accusative (motion)
            za|instrumental (behind) / accusative (for/in)
            nad|instrumental / accusative
            pod|instrumental / accusative
            między|instrumental / accusative
            """
        ).map { ($0[0], $0[1]) }
    )

    static let closedExactPl: [String: ClosedPlSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            się|pron|się|oneself / each other|refl
            nie|part|nie|not / no|neg
            czy|part|czy|whether / Q|interrog
            no|part|no|yeah / well!|disc
            by|aux|by|would (cond.)|cond
            niech|part|niech|let / may|imp
            i|conj|i|and|
            oraz|conj|oraz|and / as well as|
            a|conj|a|and / whereas|
            ale|conj|ale|but|
            lub|conj|lub|or|
            albo|conj|albo|or / either|
            że|conj_sub|że|that|
            żeby|conj_sub|żeby|in order to / that|
            aby|conj_sub|aby|in order to|
            bo|conj_sub|bo|because|
            ponieważ|conj_sub|ponieważ|because / since|
            jeśli|conj_sub|jeśli|if|
            jeżeli|conj_sub|jeżeli|if|
            gdy|conj_sub|gdy|when|
            gdyby|conj_sub|gdyby|if (would)|
            kiedy|adv|kiedy|when|
            choć|conj_sub|choć|although|
            chociaż|conj_sub|chociaż|although|
            jako|conj_sub|jako|as / in the role of|
            jak|conj_sub|jak|as / how / when|
            który|det|który|which / who (m.)|rel m
            która|det|który|which / who (f.)|rel f
            które|det|który|which (n./pl.)|rel n/pl
            którego|det|który|which (gen./acc.)|rel gen
            której|det|który|which (f. obl.)|rel f.obl
            którzy|det|który|who (vir.pl.)|rel vir
            których|det|który|whose / which (pl.)|rel gen/loc
            wiele|det|wiele|many / much|quant
            wielu|det|wiele|many (gen./vir.)|quant
            więcej|det|więcej|more|cmp
            r|noun|rok|year (abbr. r.)|abbr.
            ja|pron|ja|I|1sg nom
            mnie|pron|ja|me (stressed)|1sg gen/dat/acc/loc
            mi|pron|ja|to me (clitic)|1sg dat
            mną|pron|ja|with me (ins.)|1sg ins
            ty|pron|ty|you (informal)|2sg nom
            ciebie|pron|ty|you (stressed)|2sg gen/acc
            cię|pron|ty|you (clitic)|2sg acc/gen
            tobie|pron|ty|to you (stressed)|2sg dat/loc
            ci|pron|ty|to you (clitic) / these (vir.)|2sg dat
            tobą|pron|ty|with you (ins.)|2sg ins
            on|pron|on|he|3sg m
            ona|pron|ona|she|3sg f
            ono|pron|ono|it|3sg n
            oni|pron|oni|they (men/mixed)|3pl vir
            one|pron|one|they (non-male)|3pl nvir
            go|pron|on|him / it (clitic)|3sg gen/acc
            mu|pron|on|to him (clitic)|3sg dat
            jego|pron|on|his / him|3sg gen
            niego|pron|on|him (after prep.)|3sg gen/acc
            jemu|pron|on|to him|3sg dat
            niemu|pron|on|to him (after prep.)|3sg dat
            nim|pron|on|him (ins./loc.)|3sg ins/loc
            jej|pron|ona|her / to her|3sg f gen/dat
            nią|pron|ona|her (ins./acc.)|3sg f ins/acc
            niej|pron|ona|her (after prep.)|3sg f gen/dat/loc
            ich|pron|oni|their / them|3pl gen/acc
            nich|pron|oni|them (after prep.)|3pl gen/loc
            im|pron|oni|to them|3pl dat
            nimi|pron|oni|with them (ins.)|3pl ins
            my|pron|my|we|1pl nom
            nas|pron|my|us|1pl gen/acc/loc
            nam|pron|my|to us|1pl dat
            nami|pron|my|with us|1pl ins
            wy|pron|wy|you all|2pl nom
            was|pron|wy|you all (obj.)|2pl gen/acc/loc
            wam|pron|wy|to you all|2pl dat
            wami|pron|wy|with you all|2pl ins
            kto|pron|kto|who|nom
            co|pron|co|what|nom/acc
            nic|pron|nic|nothing|neg
            nikt|pron|nikt|nobody|neg
            wszystko|pron|wszystko|everything|n
            wszyscy|pron|wszyscy|everyone (vir.)|pl vir
            ten|det|ten|this (m.)|m nom
            ta|det|ten|this (f.)|f nom
            te|det|ten|these (non-vir.)|pl nvir
            tego|det|ten|this (gen./acc.)|m/n gen
            tej|det|ten|this (f. obl.)|f gen/dat/loc
            tę|det|ten|this (f. acc.)|f acc
            tym|det|ten|this (ins./loc.)|m/n ins/loc
            tych|det|ten|these (gen./loc.)|pl gen/loc
            to|pron|to|this / it / is|dem/cop
            mój|det|mój|my (m.)|m
            moja|det|mój|my (f.)|f
            moje|det|mój|my (n./pl.)|n/pl
            moi|det|mój|my (vir.pl.)|pl vir
            twój|det|twój|your (m.)|m
            twoja|det|twój|your (f.)|f
            twoje|det|twój|your (n./pl.)|n/pl
            swój|det|swój|one’s own (m.)|m
            swoja|det|swój|one’s own (f.)|f
            swoje|det|swój|one’s own (n./pl.)|n/pl
            swoją|det|swój|one’s own (f.acc/ins)|f acc/ins
            swoim|det|swój|one’s own (ins./loc.)|ins/loc
            nasz|det|nasz|our (m.)|m
            nasza|det|nasz|our (f.)|f
            nasze|det|nasz|our (n./pl.)|n/pl
            w|prep|w|in / into|
            we|prep|w|in / into|
            z|prep|z|with / from|
            ze|prep|z|with / from|
            na|prep|na|on / at / to|
            do|prep|do|to / into / until|
            od|prep|od|from / since|
            u|prep|u|at [someone’s]|
            o|prep|o|about / at [hour]|
            po|prep|po|after / along / in [lang]|
            przez|prep|przez|through / by|
            dla|prep|dla|for|
            bez|prep|bez|without|
            przy|prep|przy|by / near / while|
            przed|prep|przed|before / in front of|
            za|prep|za|behind / for / in [time]|
            nad|prep|nad|above / by [water]|
            pod|prep|pod|under / near|
            między|prep|między|between / among|
            już|part|już|already / now|
            jeszcze|part|jeszcze|still / yet / more|
            tylko|part|tylko|only|
            też|part|też|also / too|
            teraz|adv|teraz|now / right now|
            dzisiaj|adv|dzisiaj|today|
            dziś|adv|dziś|today|
            jutro|adv|jutro|tomorrow|
            wczoraj|adv|wczoraj|yesterday|
            rano|adv|rano|in the morning|
            bardzo|adv|bardzo|very / very much|
            bardziej|adv|bardzo|more (comp.)|cmp
            najbardziej|adv|bardzo|most (sup.)|sup
            dobrze|adv|dobrze|well / okay|
            lepiej|adv|dobrze|better (comp.)|cmp
            najlepiej|adv|dobrze|best (sup.)|sup
            gorzej|adv|źle|worse (comp.)|cmp
            mniej|adv|mało|less (comp.)|cmp
            dłużej|adv|długo|longer (comp.)|cmp
            wcześniej|adv|wcześnie|earlier (comp.)|cmp
            później|adv|późno|later (comp.)|cmp
            szybciej|adv|szybko|faster (comp.)|cmp
            częściej|adv|często|more often (comp.)|cmp
            łatwiej|adv|łatwo|more easily (comp.)|cmp
            trudniej|adv|trudno|harder (comp.)|cmp
            bliżej|adv|blisko|closer (comp.)|cmp
            dalej|adv|daleko|further / keep going|cmp
            wyżej|adv|wysoko|higher (comp.)|cmp
            niżej|adv|nisko|lower (comp.)|cmp
            trzeba|adv|trzeba|one must / need to|modal
            można|adv|można|one may / possible|modal
            warto|adv|warto|it’s worth|modal
            proszę|part|proszę|please / here you go|polite
            """
        ).map { ($0[0], ClosedPlSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0.count > 4 ? $0[4] : "")) }
    )

    static let caseSuffixesPl: [(suffix: String, cardId: String, label: String)] = [
        ("ego", "pl:case:GEN", "gen/acc m/n"),
        ("emu", "pl:case:DAT", "dat m/n"),
        ("ymi", "pl:case:INS", "ins pl"),
        ("imi", "pl:case:INS", "ins pl"),
        ("ych", "pl:case:GEN", "gen/loc pl"),
        ("ich", "pl:case:GEN", "gen/loc pl"),
        ("owi", "pl:case:DAT", "dat m"),
        ("ach", "pl:case:LOC", "loc pl"),
        ("ami", "pl:case:INS", "ins pl"),
        ("ow", "pl:case:GEN", "gen pl"),
        ("om", "pl:case:DAT", "dat pl"),
        ("em", "pl:case:INS", "ins sg"),
        ("ie", "pl:case:LOC", "loc/voc sg"),
        ("ą", "pl:case:INS", "acc/ins f"),
        ("ę", "pl:case:ACC", "acc f"),
        ("a", "pl:case:GEN", "gen sg"),
        ("u", "pl:case:GEN", "gen/loc sg")
    ]

    static func foldPl(_ s: String) -> String {
        let t = s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "ł", with: "l")
            .replacingOccurrences(of: "’", with: "'")
        return V2GrammarPackHelper.stripNonSpacingMarks(t)
    }

    static func humanPlFeats(_ feats: String, aspect: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("NFIN") {
            cards.append("pl:form:NFIN")
            if aspect == "pfv" { cards.append("pl:asp:PFV") } else if aspect == "impf" { cards.append("pl:asp:IPFV") }
            f["form"] = "inf"
            if !aspect.isEmpty { f["asp"] = aspect }
            return FeatsResult(
                features: f, cardIds: cards, label: "inf. \(aspect)".trimmingCharacters(in: .whitespaces))
        }
        if parts.contains("V.PTCP") || parts.contains("V.CVB") || parts.contains("IMPERS") {
            cards.append("pl:form:PTCP")
            f["form"] = parts.contains("IMPERS") ? "impers" : "ptcp"
        }
        applyPlCaseAndTense(parts: parts, aspect: aspect, f: &f, cards: &cards)
        applyPlPersonNumberGender(parts: parts, f: &f)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [f["case"], f["gen"], perNum, f["tense"], f["mood"], f["asp"]]
            .compactMap { $0 }
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyPlCaseAndTense(
        parts: Set<String>, aspect: String, f: inout [String: String], cards: inout [String]
    ) {
        let caseMap = [
            ("NOM", "NOM"), ("GEN", "GEN"), ("DAT", "DAT"), ("ACC", "ACC"), ("INS", "INS"), ("ESS", "LOC"),
            ("VOC", "VOC")
        ]
        for (c, cidS) in caseMap where parts.contains(c) {
            f["case"] = cidS.lowercased()
            cards.append("pl:case:\(cidS)")
            break
        }
        if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("pl:mood:COND")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("pl:mood:IMP")
        }
        if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("pl:tense:PST")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("pl:tense:FUT")
        } else if parts.contains("PRS") {
            if aspect == "pfv" {
                f["tense"] = "fut"
                cards.append("pl:tense:FUT")
            } else {
                f["tense"] = "pres"
                cards.append("pl:tense:PRS")
            }
        }
        if aspect == "pfv" {
            f["asp"] = "pfv"
            if !cards.contains("pl:asp:PFV") { cards.append("pl:asp:PFV") }
        } else if aspect == "impf" {
            f["asp"] = "impf"
            if !cards.contains("pl:asp:IPFV") { cards.append("pl:asp:IPFV") }
        }
    }

    private static func applyPlPersonNumberGender(parts: Set<String>, f: inout [String: String]) {
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("MASC") && parts.contains("HUM") {
            f["gen"] = "m.pers"
        } else if parts.contains("MASC") {
            f["gen"] = "m"
        } else if parts.contains("FEM") {
            f["gen"] = "f"
        } else if parts.contains("NEUT") {
            f["gen"] = "n"
        }
    }

    static func detectConstructions(_ wToks: [UniversalToken]) -> (constructions: [ClauseBracket], hasPanPani: Bool) {
        var out: [ClauseBracket] = []
        if let b = detectMobileClitic(wToks) { out.append(b) }
        if let b = detectNegationGenitive(wToks) { out.append(b) }
        if let b = detectReflexiveSie(wToks) { out.append(b) }
        if let b = detectPrepCase(wToks) { out.append(b) }
        let hasPanPani = wToks.contains { $0.primary?.features["politeness"] == "pan_pani" }
        if hasPanPani {
            out.append(
                ClauseBracket(
                    type: "register_pan_pani",
                    shortLabel: "Pan/Pani",
                    label: "Polite 3rd-person address (Pan / Pani)",
                    surface: "Pan / Pani",
                    explanation: "Polish formal respect uses 3rd-person titles Pan / Pani / Państwo + 3rd-person verb."
                )
            )
        }
        return (out, hasPanPani)
    }

    private static func detectMobileClitic(_ wToks: [UniversalToken]) -> ClauseBracket? {
        for i in wToks.indices {
            let t = wToks[i]
            if t.primary?.features["mobile_clitic"] == "yes" {
                let lo = min(i + 1, wToks.count)
                let hi = min(i + 5, wToks.count)
                let vTok = wToks[lo..<hi].first { $0.primary?.pos == "verb" }
                return ClauseBracket(
                    type: "mobile_clitic",
                    shortLabel: "clitic hop",
                    label: "Mobile clitic (\(t.raw)\(vTok.map { " … \($0.raw)" } ?? ""))",
                    surface: vTok.map { "\(t.raw) … \($0.raw)" } ?? t.raw,
                    explanation: "Person/conditional clitic attached directly to “\(t.raw)” instead of the verb."
                )
            }
        }
        return nil
    }

    private static func detectNegationGenitive(_ wToks: [UniversalToken]) -> ClauseBracket? {
        guard wToks.count >= 3 else { return nil }
        for i in 0..<(wToks.count - 2) {
            let pos1 = wToks[i + 1].primary?.pos ?? ""
            if wToks[i].raw.lowercased() == "nie" && (pos1 == "verb" || pos1 == "aux") {
                let hi = min(i + 5, wToks.count)
                if let genT = wToks[(i + 2)..<hi].first(where: { $0.primary?.features["case"] == "gen" }) {
                    return ClauseBracket(
                        type: "negation_genitive",
                        shortLabel: "nie+Gen",
                        label: "Negation → Genitive (\(wToks[i].raw) \(wToks[i + 1].raw) … \(genT.raw))",
                        surface: "nie \(wToks[i + 1].raw) … \(genT.raw)",
                        explanation:
                            "Negating “\(wToks[i + 1].raw)” shifts direct object “\(genT.raw)” from Biernik (Acc.) into Dopełniacz (Gen.)."
                    )
                }
            }
        }
        return nil
    }

    private static func detectReflexiveSie(_ wToks: [UniversalToken]) -> ClauseBracket? {
        for i in wToks.indices where wToks[i].raw.lowercased() == "się" {
            let before = wToks[max(0, i - 2)..<i]
            let after = wToks[min(i + 1, wToks.count)..<min(i + 3, wToks.count)]
            if let nearV = (Array(before) + Array(after)).first(where: { $0.primary?.pos == "verb" }) {
                return ClauseBracket(
                    type: "reflexive_sie",
                    shortLabel: "się",
                    label: "Reflexive / reciprocal verb (\(nearV.raw) … się)",
                    surface: "\(nearV.raw) się",
                    explanation: "Movable reflexive particle “się” pairs with “\(nearV.raw)”."
                )
            }
        }
        return nil
    }

    private static func detectPrepCase(_ wToks: [UniversalToken]) -> ClauseBracket? {
        guard wToks.count >= 2 else { return nil }
        for i in 0..<(wToks.count - 1) {
            guard let gov = prepCasesPl[wToks[i].raw.lowercased()] else { continue }
            return ClauseBracket(
                type: "prep_case",
                shortLabel: "+\(String(gov.prefix(4)))",
                label: "Preposition \(wToks[i].raw) + \(gov)",
                surface: "\(wToks[i].raw) \(wToks[i + 1].raw)",
                explanation: "“\(wToks[i].raw)” governs \(gov)."
            )
        }
        return nil
    }
}
