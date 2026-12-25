import Foundation

/// Static Romanian (`ro`) linguistic tables, cedilla-to-comma normalizer, suffixed-definite
/// rules, UniMorph decoders, and clause-level syntax detector (`pe` DOM, `o să`, `cratimă`).
enum RoGrammarRules {
    struct CliticSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
    }

    struct AuxSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let subpos: String
    }

    struct SuffixedDefRule: Sendable {
        let suffix: String
        let reps: [String]
        let subpos: String
        let cardId: String
        let morphGloss: String
        let features: [String: String]
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let rawChunkRegexRo = try! NSRegularExpression(
        pattern:
            #"[A-Za-zĂÂÎȘȚăâîșțŞŢşţ0-9]++(?:[-'’][A-Za-zĂÂÎȘȚăâîșțŞŢşţ0-9]++)*+|[.,!?;:()\[\]"“”„‚«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„‚«»—–…]+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zĂÂÎȘȚăâîșțŞŢşţ]"#)

    static let procliticHyphRo: [String: CliticSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            s-|pron|sine|self (refl. clitic)|refl clitic
            m-|pron|eu|me (acc. clitic)|1sg acc
            te-|pron|tu|you (acc. clitic)|2sg acc
            l-|pron|el|him / it (m. clitic)|3sg m.acc
            ne-|pron|eu|us / to us|1pl clitic
            v-|pron|tu|you (pl. clitic)|2pl clitic
            le-|pron|el|them / to them|3pl clitic
            mi-|pron|eu|to me (dat. clitic)|1sg dat
            ți-|pron|tu|to you (dat. clitic)|2sg dat
            i-|pron|el|to him/her · them|3 dat/acc
            și-|pron|sine|for oneself (dat.)|refl dat
            ni-|pron|eu|to us (before clitic)|1pl dat
            vi-|pron|tu|to you (before clitic)|2pl dat
            li-|pron|el|to them (before clitic)|3pl dat
            n-|part|nu|not (elided nu)|neg
            într-|prep|întru|in / into (before un/o)|prep
            dintr-|prep|dintru|from / out of (before un/o)|prep
            printr-|prep|printru|through (before un/o)|prep
            de-|prep|de|of / from|prep
            pe-|prep|pe|on / through|prep
            c-|conj_sub|că|that (elided că)|conj
            ce-|pron|ce|what|interrog
            """
        ).map { ($0[0], CliticSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0[4])) }
    )

    static let wholeBeforeEncliticRo: Set<String> = [
        "să", "nu", "ce", "de", "pe", "că", "ne", "le", "îi", "mă", "te"
    ]

    static let encliticHyphRo: [String: CliticSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            -o|pron|el|her / it (f. enclitic)|3sg f.acc
            -l|pron|el|him / it (m. enclitic)|3sg m.acc
            -i|pron|el|to him/her · is (-i)|clitic
            -mi|pron|eu|to me (dat. enclitic)|1sg dat
            -ți|pron|tu|to you (dat. enclitic)|2sg dat
            -mă|pron|eu|me (acc. enclitic)|1sg acc
            -te|pron|tu|you (acc. enclitic)|2sg acc
            -se|pron|sine|self (refl. enclitic)|refl
            -și|pron|sine|for oneself (dat.)|refl dat
            -ne|pron|eu|us / to us|1pl
            -vă|pron|tu|you (pl.)|2pl
            -le|pron|el|them / to them|3pl
            """
        ).map { ($0[0], CliticSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0[4])) }
    )

    static let auxFormsRo: [String: AuxSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            sunt|aux|fi|am / are|tense=pres|1sg/3pl pres
            ești|aux|fi|are (2sg)|per=2,num=sg,tense=pres|2sg pres
            este|aux|fi|is|per=3,num=sg,tense=pres|3sg pres
            e|aux|fi|is (short)|per=3,num=sg,tense=pres|3sg pres
            suntem|aux|fi|are (1pl)|per=1,num=pl,tense=pres|1pl pres
            sunteți|aux|fi|are (2pl)|per=2,num=pl,tense=pres|2pl pres
            eram|aux|fi|was / were (impf.)|tense=impf|1sg/1pl impf
            erai|aux|fi|were (2sg impf.)|per=2,num=sg,tense=impf|2sg impf
            era|aux|fi|was (3sg impf.)|per=3,num=sg,tense=impf|3sg impf
            erau|aux|fi|were (3pl impf.)|per=3,num=pl,tense=impf|3pl impf
            fost|aux|fi|been|form=ptcp|past participle
            fie|aux|fi|be (3 subj.)|per=3,mood=subj|3 subj
            fiu|aux|fi|be (1sg subj.)|per=1,num=sg,mood=subj|1sg subj
            fii|aux|fi|be (2sg subj/imp)|per=2,num=sg,mood=subj|2sg subj
            fi|aux|fi|to be|form=inf|infinitive
            aș|aux|avea|would (1sg cond.)|per=1,num=sg,mood=cond|1sg cond
            ar|aux|avea|would (3rd cond.)|per=3,mood=cond|3 cond
            voi|aux|vrea|will (1sg fut.)|per=1,num=sg,tense=fut|1sg fut
            vei|aux|vrea|will (2sg fut.)|per=2,num=sg,tense=fut|2sg fut
            va|aux|vrea|will (3sg fut.)|per=3,num=sg,tense=fut|3sg fut
            vom|aux|vrea|will (1pl fut.)|per=1,num=pl,tense=fut|1pl fut
            veți|aux|vrea|will (2pl fut.)|per=2,num=pl,tense=fut|2pl fut
            vor|aux|vrea|will (3pl fut.)|per=3,num=pl,tense=fut|3pl fut
            are|verb|avea|has|per=3,num=sg,tense=pres|3sg pres
            avem|verb|avea|we have|per=1,num=pl,tense=pres|1pl pres
            aveți|verb|avea|you have (pl)|per=2,num=pl,tense=pres|2pl pres
            avea|verb|avea|to have / had|tense=impf|inf/impf
            avut|verb|avea|had (ptcp.)|form=ptcp|past participle
            pot|verb|putea|can (1sg/3pl)|tense=pres|1sg/3pl pres
            poți|verb|putea|can (2sg)|per=2,num=sg,tense=pres|2sg pres
            poate|verb|putea|can / maybe|per=3,num=sg,tense=pres|3sg pres
            putem|verb|putea|we can|per=1,num=pl,tense=pres|1pl pres
            puteți|verb|putea|you can (pl)|per=2,num=pl,tense=pres|2pl pres
            putut|verb|putea|been able|form=ptcp|past participle
            """
        ).map {
            (
                $0[0],
                AuxSpec(
                    pos: $0[1], lemma: $0[2], gloss: $0[3], features: V2GrammarPackHelper.parseFeatMap($0[4]),
                    subpos: $0[5])
            )
        }
    )

    static let closedExactRo: [String: CliticSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            de|prep|de|of / from / since|
            în|prep|în|in / into|
            la|prep|la|at / to / in|
            cu|prep|cu|with / by|
            din|prep|din|from / out of|
            pentru|prep|pentru|for|
            prin|prep|prin|through / by|
            spre|prep|spre|toward|
            fără|prep|fără|without|
            după|prep|după|after / behind|
            până|prep|până|until / up to|
            sub|prep|sub|under|
            lângă|prep|lângă|next to / near|
            între|prep|între|between / among|
            despre|prep|despre|about|
            asupra|prep|asupra|over / upon (+gen)|+gen
            împotriva|prep|împotriva|against (+gen)|+gen
            și|conj|și|and / also|
            dar|conj|dar|but|
            însă|conj|însă|however / but|
            sau|conj|sau|or|
            ori|conj|ori|or|
            iar|adv|iar|and / whereas / again|
            decât|adv|decât|than / only|
            cât|adv|cât|how much / as|
            urmă|noun|urmă|trace / end (în urmă)|f
            nici|conj|nici|neither / nor|
            că|conj_sub|că|that|
            dacă|conj_sub|dacă|if / whether|
            când|adv|când|when|
            ca|prep|ca|as / like / than|
            unde|adv|unde|where|
            cum|adv|cum|how / as|
            deși|conj_sub|deși|although|
            încât|conj_sub|încât|so that|
            să|part|să|[subjunctive]|sbjv
            nu|part|nu|not / no|neg
            un|det|un|a / one (m./n.)|m/n
            unui|det|un|of/to a (m./n.)|m/n gen-dat
            unei|det|un|of/to a (f.)|f gen-dat
            unor|det|un|of/to some (pl.)|pl gen-dat
            niște|det|niște|some (pl./mass)|indef
            al|det|al|of (m./n. poss. art.)|m/n
            ale|det|al|of (f./n.pl poss. art.)|f/n.pl
            cel|det|cel|the (m./n. adj. art.)|m/n
            cea|det|cel|the (f. adj. art.)|f
            cei|det|cel|the (m.pl adj. art.)|m.pl
            cele|det|cel|the (f./n.pl adj. art.)|f/n.pl
            celui|det|cel|of/to the (m./n.)|gen-dat
            celei|det|cel|of/to the (f.)|gen-dat
            celor|det|cel|of/to the (pl.)|gen-dat
            acest|det|acest|this (m./n.)|m/n
            această|det|acest|this (f.)|f
            acești|det|acest|these (m.)|m.pl
            aceste|det|acest|these (f./n.)|f/n.pl
            acestui|det|acest|of/to this (m./n.)|gen-dat
            acestei|det|acest|of/to this (f.)|gen-dat
            acestor|det|acest|of/to these|gen-dat pl
            multă|det|mult|much (f.)|f
            mulți|det|mult|many (m.pl)|m.pl
            multe|det|mult|many (f./n.pl)|f/n.pl
            sale|det|său|his / her (f./n.pl)|f/n.pl
            săi|det|său|his / her (m.pl)|m.pl
            atât|adv|atât|so much / as much|
            asemenea|adj|asemenea|such / similar|
            acesta|pron|acesta|this one (m./n.)|dem
            aceasta|pron|acesta|this one (f.)|dem
            asta|pron|ăsta|this / that (spoken)|coll
            ăsta|pron|ăsta|this (m. spoken)|coll
            acel|det|acela|that (m./n.)|m/n
            acea|det|acela|that (f.)|f
            toți|det|tot|all / everyone (m.)|m.pl
            toate|det|tot|all / everything (f./n.)|f/n.pl
            toată|det|tot|all / whole (f.)|f
            tot|adv|tot|all / still / everything|
            fiecare|det|fiecare|each / every|
            meu|det|meu|my (m./n.)|m/n
            mea|det|meu|my (f.)|f
            mei|det|meu|my (m.pl)|m.pl
            mele|det|meu|my (f.pl)|f.pl
            tău|det|tău|your (m./n.)|m/n
            ta|det|tău|your (f.)|f
            său|det|său|his / her (m./n.)|m/n
            sa|det|său|his / her (f.)|f
            nostru|det|nostru|our (m./n.)|m/n
            noastră|det|nostru|our (f.)|f
            vostru|det|vostru|your (pl.)|m/n
            eu|pron|eu|I|1sg
            tu|pron|tu|you (informal)|2sg
            el|pron|el|he / it|3sg m
            ea|pron|el|she / it|3sg f
            noi|pron|eu|we / us|1pl
            voi|pron|tu|you all|2pl
            ei|pron|el|they (m.) · her|3pl
            ele|pron|el|they (f./n.)|3pl f
            dumneavoastră|pron|dumneavoastră|you (formal)|formal
            dvs|pron|dumneavoastră|you (formal abbr.)|formal
            mine|pron|eu|me (tonic)|1sg
            tine|pron|tu|you (tonic)|2sg
            lui|det|lui|his / of (m. gen-dat)|3sg m
            lor|det|lor|their / to them|3pl
            mă|pron|eu|me (acc. clitic)|1sg acc
            te|pron|tu|you (acc. clitic)|2sg acc
            îl|pron|el|him / it (m. clitic)|3sg m.acc
            se|pron|sine|oneself (refl. clitic)|refl
            îmi|pron|eu|to me (dat. clitic)|1sg dat
            îți|pron|tu|to you (dat. clitic)|2sg dat
            îi|pron|el|to him/her · them (m.)|3 clitic
            ne|pron|eu|us / to us|1pl clitic
            vă|pron|tu|you / to you (pl)|2pl clitic
            le|pron|el|them (f.) / to them|3pl clitic
            își|pron|sine|for oneself (dat.)|refl dat
            care|pron|care|which / who / that|rel
            ce|pron|ce|what / which|interrog
            cine|pron|cine|who|interrog
            nimic|pron|nimic|nothing|neg
            nimeni|pron|nimeni|nobody|neg
            ceva|pron|ceva|something|indef
            cineva|pron|cineva|someone|indef
            mai|adv|mai|more / still / anymore|
            foarte|adv|foarte|very|
            chiar|adv|chiar|really / even|
            deja|adv|deja|already|
            acum|adv|acum|now|
            azi|adv|azi|today|
            ieri|adv|ieri|yesterday|
            mâine|adv|mâine|tomorrow|
            mereu|adv|mereu|always|
            aici|adv|aici|here|
            acolo|adv|acolo|there|
            acasă|adv|acasă|at home / home|
            bine|adv|bine|well / okay|
            mult|adv|mult|much / a lot|
            puțin|adv|puțin|a little|
            deci|adv|deci|so / therefore|coll
            da|adv|da|yes|
            hai|intj|hai|come on! / let’s go!|coll
            păi|intj|păi|well… / so…|coll
            măi|intj|măi|hey! (vocative)|coll
            na|intj|na|here / well then|coll
            gata|adv|gata|done! / ready!|coll
            super|adv|super|super! / awesome|coll
            mișto|adj|mișto|cool / awesome (slang)|slang
            nasol|adj|nasol|lame / rough (slang)|slang
            ms|intj|mulțumesc|thanks! (chat)|chat
            cf|intj|ce faci|how are you? (chat)|chat
            doi|num|doi|two (m.)|m
            două|num|doi|two (f./n.)|f/n
            trei|num|trei|three|
            patru|num|patru|four|
            cinci|num|cinci|five|
            zece|num|zece|ten|
            douăzeci|num|douăzeci|twenty|
            """
        ).map { ($0[0], CliticSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0.count > 4 ? $0[4] : "")) }
    )

    static let suffixedDefRulesRo: [SuffixedDefRule] = [
        SuffixedDefRule(
            suffix: "ului", reps: ["", "u", "e"], subpos: "def gen/dat m/n.sg", cardId: "ro:case:GEN_DAT",
            morphGloss: "of/to the (m./n.)", features: ["def": "def", "case": "gen/dat", "num": "sg"]),
        SuffixedDefRule(
            suffix: "ilor", reps: ["", "ă", "e", "a"], subpos: "def gen/dat pl", cardId: "ro:case:GEN_DAT",
            morphGloss: "of/to the (pl.)", features: ["def": "def", "case": "gen/dat", "num": "pl"]),
        SuffixedDefRule(
            suffix: "elor", reps: ["ă", "e", ""], subpos: "def gen/dat f.pl", cardId: "ro:case:GEN_DAT",
            morphGloss: "of/to the (f.pl.)", features: ["def": "def", "case": "gen/dat", "num": "pl"]),
        SuffixedDefRule(
            suffix: "ule", reps: [""], subpos: "voc m.sg", cardId: "ro:case:VOC", morphGloss: "vocative",
            features: ["case": "voc", "num": "sg"]),
        SuffixedDefRule(
            suffix: "ul", reps: ["", "u"], subpos: "def m/n.sg", cardId: "ro:art:def_m", morphGloss: "the (m./n.)",
            features: ["def": "def", "num": "sg"]),
        SuffixedDefRule(
            suffix: "le", reps: ["", "e"], subpos: "def m.sg / pl", cardId: "ro:art:def_pl", morphGloss: "the (-le)",
            features: ["def": "def"]),
        SuffixedDefRule(
            suffix: "ii", reps: ["", "e", "iu", "ie"], subpos: "def m.pl / f.gen-dat", cardId: "ro:art:def_pl",
            morphGloss: "the (-ii)", features: ["def": "def"]),
        SuffixedDefRule(
            suffix: "ua", reps: [""], subpos: "def f.sg", cardId: "ro:art:def_f", morphGloss: "the (f.)",
            features: ["def": "def", "gen": "f", "num": "sg"]),
        SuffixedDefRule(
            suffix: "ea", reps: ["e"], subpos: "def f.sg", cardId: "ro:art:def_f", morphGloss: "the (f.)",
            features: ["def": "def", "gen": "f", "num": "sg"]),
        SuffixedDefRule(
            suffix: "ei", reps: ["ă", "e", "a"], subpos: "def gen/dat f.sg", cardId: "ro:case:GEN_DAT",
            morphGloss: "of/to the (f.)", features: ["def": "def", "case": "gen/dat", "gen": "f", "num": "sg"]),
        SuffixedDefRule(
            suffix: "a", reps: ["ă", ""], subpos: "def f.sg", cardId: "ro:art:def_f", morphGloss: "the (f. -ă→-a)",
            features: ["def": "def", "gen": "f", "num": "sg"])
    ]

    static func normRoCedilla(_ s: String) -> String {
        s.replacingOccurrences(of: "ş", with: "ș")
            .replacingOccurrences(of: "Ş", with: "Ș")
            .replacingOccurrences(of: "ţ", with: "ț")
            .replacingOccurrences(of: "Ţ", with: "Ț")
    }

    static func foldRo(_ s: String) -> String {
        V2GrammarPackHelper.stripNonSpacingMarks(
            normRoCedilla(s).lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
                .replacingOccurrences(of: "’", with: "'")
        )
    }

    static func humanRoFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("NFIN") {
            return FeatsResult(features: ["form": "inf"], cardIds: ["ro:form:NFIN"], label: "infinitive")
        }
        if parts.contains("V.CVB") {
            return FeatsResult(features: ["form": "gerund"], cardIds: ["ro:form:GER"], label: "gerund")
        }
        if parts.contains("V.PTCP") {
            return FeatsResult(features: ["form": "ptcp"], cardIds: ["ro:form:PTCP"], label: "past participle")
        }
        applyRoDefCaseVerb(parts: parts, f: &f, cards: &cards)
        applyRoPersonNumGen(parts: parts, f: &f)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [f["def"] ?? "", f["case"] ?? "", f["gen"] ?? "", perNum, f["tense"] ?? "", f["mood"] ?? ""]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyRoDefCaseVerb(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("DEF") {
            f["def"] = "def"
            cards.append(
                parts.contains("PL") ? "ro:art:def_pl" : (parts.contains("FEM") ? "ro:art:def_f" : "ro:art:def_m"))
        }
        if parts.contains("GEN/DAT") || parts.contains("GEN") || parts.contains("DAT") || parts.contains("DAT/GEN") {
            f["case"] = "gen/dat"
            cards.append("ro:case:GEN_DAT")
        } else if parts.contains("VOC") {
            f["case"] = "voc"
            cards.append("ro:case:VOC")
        } else if parts.contains("NOM/ACC") || parts.contains("NOM") {
            f["case"] = "nom/acc"
        }
        if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("ro:mood:SBJV")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("ro:mood:IMP")
        }
        if parts.contains("PST") && parts.contains("IPFV") {
            f["tense"] = "impf"
            cards.append("ro:tense:IPFV")
        } else if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("ro:tense:PC")
        } else if parts.contains("PRS") && parts.contains("V") {
            f["tense"] = "pres"
            cards.append("ro:tense:PRS")
        }
    }

    private static func applyRoPersonNumGen(parts: Set<String>, f: inout [String: String]) {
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

    static func detectConstructions(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        var seen = Set<String>()
        func addCon(_ ctype: String, _ slbl: String, _ lbl: String, _ surf: String, _ expl: String) {
            if seen.insert(ctype).inserted {
                out.append(ClauseBracket(type: ctype, shortLabel: slbl, label: lbl, surface: surf, explanation: expl))
            }
        }
        for (idx, t) in wToks.enumerated() {
            let p = t.primary
            let low = normRoCedilla(t.raw).lowercased()
            if p?.features["dom"] == "yes" && idx + 1 < wToks.count {
                addCon(
                    "pe_animate_dom", "pe DOM", "Animate direct-object marker (pe)",
                    "\(t.raw) \(wToks[idx + 1].raw)",
                    "Romanian marks specific animate/person direct objects with pe (not meaning ‘on’), usually doubled by a clitic."
                )
            }
            if (low == "să" || low == "să-") && idx + 1 < wToks.count {
                if idx > 0 && wToks[idx - 1].raw.lowercased() == "o" {
                    addCon(
                        "future_o_sa", "o să + V", "Spoken future (o să + subjunctive)",
                        "o \(t.raw) \(wToks[idx + 1].raw)",
                        "Everyday spoken Romanian builds future tense with invariable o să + subjunctive verb."
                    )
                } else {
                    addCon(
                        "sa_subjunctive", "să + V", "Subjunctive clause (să + verb)",
                        "\(t.raw) \(wToks[idx + 1].raw)",
                        "Romanian uses să + conjugated verb where other Romance languages use an infinitive."
                    )
                }
            }
            if low.hasSuffix("-") && idx + 1 < wToks.count {
                addCon(
                    "clitic_hyphen", "clitic-", "Hyphenated clitic cluster (cratimă)",
                    "\(t.raw)\(wToks[idx + 1].raw)",
                    "Romanian joins unstressed clitics or negator nu onto the following verb/auxiliary with a hyphen."
                )
            }
            if low == "-o" && idx > 0 {
                addCon(
                    "enclitic_o", "ptcp-o", "Post-participial feminine clitic (-o)",
                    "\(wToks[idx - 1].raw)\(t.raw)",
                    "Feminine object clitic -o jumps AFTER the past participle in compound past (am văzut-o!)."
                )
            }
            if p?.pos == "aux" && p?.lemma == "avea" && p?.features["tense"] == "past" && idx + 1 < wToks.count {
                addCon(
                    "perfect_compus", "perf. comp.", "Perfect compus (am/ai/a + participle)",
                    "\(t.raw) \(wToks[idx + 1].raw)",
                    "Everyday completed past tense: a avea auxiliary + invariable past participle."
                )
            }
            if p?.features["def"] == "def" && p?.pos == "noun" {
                addCon(
                    "suffixed_definite", "-ul/-a/-le", "Suffixed definite article", t.raw,
                    "Romanian attaches its definite article directly onto the end of the noun."
                )
            }
        }
        return out
    }
}
