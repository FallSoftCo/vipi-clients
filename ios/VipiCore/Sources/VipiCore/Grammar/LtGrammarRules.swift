import Foundation

/// Declarative Lithuanian (`lt`) 7-case declensions, pitch-accent stripper, mobile reflexive `-s(i)-`,
/// `ne-/nebe-` negation, participles, and UniMorph feature decoders.
enum LtGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let cardId: String
    }

    struct NounEndingRule: Sendable {
        let suffix: String
        let restores: [String]
        let caseCode: String
        let gloss: String
        let cardId: String
    }

    struct VerbEndingRule: Sendable {
        let suffix: String
        let restores: [String]
        let gloss: String
        let cardId: String
        let features: [String: String]
    }

    struct ReflTailRule: Sendable {
        let suffix: String
        let restoreV: String
        let directEnds: [String]
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    private static let wordCharsLt = "A-Za-zĄČĘĖĮŠŲŪŽąčęėįšųūž"
    static let tokenRegexLt = try! NSRegularExpression(
        pattern:
            "[\(wordCharsLt)]++(?:-[\(wordCharsLt)]++)*+"
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”‘’«»—–…]+$"#)
    static let sentEndPuncts: Set<String> = [".", "!", "?"]

    static let verbalPrefixes: [String] = [
        "nebe", "tebe", "ap", "api", "at", "ati", "į", "iš",
        "nu", "pa", "par", "per", "pra", "pri", "su", "už"
    ]

    static let aspectPrefixes: [String] = [
        "ap", "at", "į", "iš", "nu", "pa", "par", "per", "pra", "pri", "su", "už"
    ]

    static let infixPrefixes: [String] = ["ne", "nebe"] + verbalPrefixes
    static let negClosed: Set<String> = ["ne", "nėra", "nebėra", "nebuvo", "nebus"]

    static let reflTailRules: [ReflTailRule] = [
        ReflTailRule(suffix: "iuosi", restoreV: "iu", directEnds: ["tis", "ėtis", "ytis"]),
        ReflTailRule(suffix: "uosi", restoreV: "u", directEnds: ["tis", "otis", "autis"]),
        ReflTailRule(suffix: "iesi", restoreV: "i", directEnds: ["tis", "ėtis", "ytis"]),
        ReflTailRule(suffix: "asi", restoreV: "a", directEnds: ["tis", "ytis", "otis"]),
        ReflTailRule(suffix: "isi", restoreV: "i", directEnds: ["ėtis", "ytis", "tis"]),
        ReflTailRule(suffix: "osi", restoreV: "o", directEnds: ["ytis", "otis", "tis"]),
        ReflTailRule(suffix: "amės", restoreV: "ame", directEnds: ["tis", "ėtis"]),
        ReflTailRule(suffix: "atės", restoreV: "ate", directEnds: ["tis", "ėtis"]),
        ReflTailRule(suffix: "tis", restoreV: "ti", directEnds: ["tis"])
    ]

    static let diminutives: [(suffix: String, baseEnds: [String])] = [
        ("ėlė", ["ė", "a"]), ("ėlę", ["ė", "a"]), ("elis", ["as", "is"]),
        ("elį", ["as", "is"]), ("ukas", ["as", "is"]), ("ytė", ["a", "ė"])
    ]

    static let nounEndings: [NounEndingRule] = V2GrammarPackHelper.parseTableRows(
        """
        iuose|ias,ys,is|loc_pl|in (loc. pl.)|lt:c:ins_loc
        uose|as,us|loc_pl|in (loc. pl.)|lt:c:ins_loc
        ose|a|loc_pl|in (loc. pl.)|lt:c:ins_loc
        ėse|ė|loc_pl|in (loc. pl.)|lt:c:ins_loc
        iais|ias,ys,is|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
        omis|a|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
        ėmis|ė|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
        imis|is|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
        umis|us|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
        ais|as|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
        iams|ias,ys,is|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
        ams|as|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
        oms|a|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
        ėms|ė|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
        ims|is|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
        ums|us|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
        yje|is,ys|loc|in / at (loc.)|lt:c:ins_loc
        uje|us,ius|loc|in / at (loc.)|lt:c:ins_loc
        oje|a|loc|in / at (loc.)|lt:c:ins_loc
        ėje|ė|loc|in / at (loc.)|lt:c:ins_loc
        iui|ias,ys,is,ius|dat|to/for (dat.)|lt:c:dat_acc
        ui|as,us|dat|to/for (dat.)|lt:c:dat_acc
        ai|a,as|dat_voc|to (dat.) / nom.pl. / voc.!|lt:c:dat_acc
        ei|ė,is|dat|to/for (dat.)|lt:c:dat_acc
        aus|us|gen|of (gen.)|lt:c:gen
        io|ias,ys,is|gen|of (gen.)|lt:c:gen
        os|a|gen|of (gen.) / nom.pl.|lt:c:gen
        ės|ė|gen|of (gen.) / nom.pl.|lt:c:gen
        iu|ias,ys,is,ius|ins|by/with (ins.)|lt:c:ins_loc
        us|as,us|acc_pl|acc. pl.|lt:c:dat_acc
        as|a,as|acc_pl|acc. pl. / nom.|lt:c:nom_voc
        es|ė,is|acc_pl|acc. pl.|lt:c:dat_acc
        ią|ia|acc|direct obj. (acc.)|lt:c:dat_acc
        ą|as,a|acc|direct obj. (acc.)|lt:c:dat_acc
        ę|ė|acc|direct obj. (acc.)|lt:c:dat_acc
        į|is,ys|acc|direct obj. (acc.)|lt:c:dat_acc
        ų|as,a,ė,is,ys,us|gen_pl|of (gen. pl.) / acc.|lt:c:gen
        o|as|gen|of (gen.)|lt:c:gen
        u|as|ins|by/with (ins.)|lt:c:ins_loc
        e|as,ė|loc_voc|in (loc.) / voc.!|lt:c:nom_voc
        i|is|voc|vocative!|lt:c:nom_voc
        """
    ).map {
        NounEndingRule(
            suffix: $0[0], restores: $0[1].components(separatedBy: ","),
            caseCode: $0[2], gloss: $0[3], cardId: $0[4]
        )
    }

    static let verbEndings: [VerbEndingRule] = V2GrammarPackHelper.parseTableRows(
        """
        davome|ti,ėti,yti,oti|1pl freq. past (used to)|lt:v:pres_past|per=1,num=pl,tense=past_hab
        davote|ti,ėti,yti,oti|2pl freq. past (used to)|lt:v:pres_past|per=2,num=pl,tense=past_hab
        davau|ti,ėti,yti,oti|1sg freq. past (used to)|lt:v:pres_past|per=1,num=sg,tense=past_hab
        davai|ti,ėti,yti,oti|2sg freq. past (used to)|lt:v:pres_past|per=2,num=sg,tense=past_hab
        davo|ti,ėti,yti,oti|3rd freq. past (used to)|lt:v:pres_past|per=3,tense=past_hab
        tumėte|ti,ėti,yti,oti|2pl cond. (would)|lt:v:fut_cond_imp|per=2,num=pl,mood=cond
        tume|ti,ėti,yti,oti|1pl cond. (would)|lt:v:fut_cond_imp|per=1,num=pl,mood=cond
        čiau|ti,ėti,yti,oti|1sg cond. (would)|lt:v:fut_cond_imp|per=1,num=sg,mood=cond
        tum|ti,ėti,yti,oti|2sg cond. (would)|lt:v:fut_cond_imp|per=2,num=sg,mood=cond
        tų|ti,ėti,yti,oti|3rd cond. (would)|lt:v:fut_cond_imp|per=3,mood=cond
        sime|ti,ėti,yti,oti|1pl future|lt:v:fut_cond_imp|per=1,num=pl,tense=fut
        site|ti,ėti,yti,oti|2pl future|lt:v:fut_cond_imp|per=2,num=pl,tense=fut
        siu|ti,ėti,yti,oti|1sg future|lt:v:fut_cond_imp|per=1,num=sg,tense=fut
        damas|ti,ėti,yti,oti|while ~ing (m.sg. half-ptcp)|lt:v:ptcp_pass_evid|form=half_ptcp,gen=m
        dama|ti,ėti,yti,oti|while ~ing (f.sg. half-ptcp)|lt:v:ptcp_pass_evid|form=half_ptcp,gen=f
        dami|ti,ėti,yti,oti|while ~ing (m.pl. half-ptcp)|lt:v:ptcp_pass_evid|form=half_ptcp,num=pl
        antis|ti,ėti,auti|pres. active ptcp|lt:v:ptcp_pass_evid|form=ptcp_act,tense=pres
        anti|ti,ėti,auti|pres. active ptcp (f.)|lt:v:ptcp_pass_evid|form=ptcp_act,tense=pres
        omas|yti,ti|pres. passive ptcp|lt:v:ptcp_pass_evid|voice=pass,tense=pres
        oma|yti,ti|pres. passive ptcp (f./n.)|lt:v:ptcp_pass_evid|voice=pass,tense=pres
        amas|ti,ėti|pres. passive ptcp|lt:v:ptcp_pass_evid|voice=pass,tense=pres
        ama|ti,ėti|pres. passive ptcp (f./n.)|lt:v:ptcp_pass_evid|voice=pass,tense=pres
        tas|ti|past passive ptcp (m.)|lt:v:ptcp_pass_evid|voice=pass,tense=past
        ta|ti|past passive ptcp (f./n.)|lt:v:ptcp_pass_evid|voice=pass,tense=past
        kite|ti,ėti,yti,oti|2pl/polite imperative|lt:v:fut_cond_imp|per=2,num=pl,mood=imp
        kime|ti,ėti,yti,oti|1pl imperative (let’s!)|lt:v:fut_cond_imp|per=1,num=pl,mood=imp
        ame|ti,ėti|1pl pres.|lt:v:pres_past|per=1,num=pl,tense=pres
        ate|ti,ėti|2pl pres.|lt:v:pres_past|per=2,num=pl,tense=pres
        ome|yti,oti,ti|1pl pres./past|lt:v:pres_past|per=1,num=pl
        ote|yti,oti,ti|2pl pres./past|lt:v:pres_past|per=2,num=pl
        ėme|ti,ėti,yti|1pl past|lt:v:pres_past|per=1,num=pl,tense=past
        ėte|ti,ėti,yti|2pl past|lt:v:pres_past|per=2,num=pl,tense=past
        ęs|ti,ėti|past active ptcp (m.sg.)|lt:v:ptcp_pass_evid|form=ptcp_act,tense=past
        usi|ti,ėti|past active ptcp (f.sg.)|lt:v:ptcp_pass_evid|form=ptcp_act,tense=past
        iau|yti,oti,ėti,ti|1sg past|lt:v:pres_past|per=1,num=sg,tense=past
        iu|ėti,yti,ti|1sg pres.|lt:v:pres_past|per=1,num=sg,tense=pres
        au|yti,oti,ti,ėti|1sg pres./past|lt:v:pres_past|per=1,num=sg
        k|ti,ėti,yti,oti|2sg imperative!|lt:v:fut_cond_imp|per=2,num=sg,mood=imp
        """
    ).map {
        VerbEndingRule(
            suffix: $0[0], restores: $0[1].components(separatedBy: ","), gloss: $0[2],
            cardId: $0[3], features: V2GrammarPackHelper.parseFeatMap($0[4])
        )
    }

    static let closedLt: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            esu|aux|būti|I am|lt:v:pres_past
            esi|aux|būti|you are|lt:v:pres_past
            yra|aux|būti|is / are / exists|lt:v:pres_past
            esame|aux|būti|we are|lt:v:pres_past
            esate|aux|būti|you (pl./polite) are|lt:v:pres_past
            buvo|aux|būti|was / were|lt:v:pres_past
            buvau|aux|būti|I was|lt:v:pres_past
            bus|aux|būti|will be|lt:v:fut_cond_imp
            būsiu|aux|būti|I will be|lt:v:fut_cond_imp
            būtų|aux|būti|would be|lt:v:fut_cond_imp
            būti|aux|būti|to be|lt:v:pres_past
            nėra|aux|būti|is not / there isn’t (+ gen.)|lt:v:neg_ne
            nebėra|aux|būti|there is no longer (+ gen.)|lt:v:neg_ne
            nebuvo|aux|būti|was not|lt:v:neg_ne
            nebus|aux|būti|will not be|lt:v:neg_ne
            ar|part|ar|Q? / whether / or|lt:pos:conj_q
            ne|part|ne|no / not|lt:v:neg_ne
            taip|adv|taip|yes / so / thus|lt:pos:conj_q
            tarsi|part|tarsi|as if / seemingly|lt:pos:conj_q
            nors|conj_sub|nors|although / even|lt:pos:conj_q
            vėliau|adv|vėliau|later|lt:pos:adj_adv_num
            namuose|noun|namai|at home (loc. pl.)|lt:c:ins_loc
            galima|adj|galimas|possible / one may (n.)|lt:pos:adj_adv_num
            to|det|tas|of that (gen.)|lt:c:gen
            tą|det|tas|that (acc.)|lt:c:dat_acc
            toks|det|toks|such (m.)|lt:pos:pron_det
            juos|pron|jis|them (m. acc.)|lt:c:dat_acc
            tik|part|tik|only / just|lt:pos:conj_q
            net|part|net|even|lt:pos:conj_q
            dar|part|dar|still / yet / more|lt:pos:conj_q
            jau|part|jau|already|lt:pos:conj_q
            gal|part|gal|maybe / perhaps|lt:pos:conj_q
            ir|conj|ir|and / also|lt:pos:conj_q
            o|conj|o|whereas / and|lt:pos:conj_q
            bet|conj|bet|but / however|lt:pos:conj_q
            arba|conj|arba|or|lt:pos:conj_q
            kad|conj_sub|kad|that / so that|lt:pos:conj_q
            jog|conj_sub|jog|that|lt:pos:conj_q
            nes|conj_sub|nes|because|lt:pos:conj_q
            kai|conj_sub|kai|when|lt:pos:conj_q
            jei|conj_sub|jei|if|lt:pos:conj_q
            jeigu|conj_sub|jeigu|if|lt:pos:conj_q
            kaip|conj_sub|kaip|how / like / as|lt:pos:conj_q
            nei|conj_sub|nei|than / nor|lt:pos:conj_q
            į|prep|į|into / to (+ acc.)|lt:pos:prep
            iš|prep|iš|out of / from (+ gen.)|lt:pos:prep
            su|prep|su|with (+ ins.)|lt:pos:prep
            apie|prep|apie|about (+ acc.)|lt:pos:prep
            nuo|prep|nuo|from / since (+ gen.)|lt:pos:prep
            iki|prep|iki|until / see ya (+ gen.)|lt:pos:prep
            be|prep|be|without (+ gen.)|lt:pos:prep
            prie|prep|prie|at / near (+ gen.)|lt:pos:prep
            per|prep|per|through / during (+ acc.)|lt:pos:prep
            už|prep|už|behind / for|lt:pos:prep
            dėl|prep|dėl|because of / for (+ gen.)|lt:pos:prep
            pas|prep|pas|at/to someone’s (+ acc.)|lt:pos:prep
            ant|prep|ant|on top of (+ gen.)|lt:pos:prep
            po|prep|po|after / under / each|lt:pos:prep
            aš|pron|aš|I|lt:pos:pron_det
            mano|pron|aš|my|lt:c:gen
            man|pron|aš|to me (dat.)|lt:c:dat_acc
            mane|pron|aš|me (acc.)|lt:c:dat_acc
            manimi|pron|aš|with me (ins.)|lt:c:ins_loc
            tu|pron|tu|you (2sg)|lt:pos:pron_det
            tavo|pron|tu|your (2sg)|lt:c:gen
            tau|pron|tu|to you (dat.)|lt:c:dat_acc
            tave|pron|tu|you (acc.)|lt:c:dat_acc
            tavimi|pron|tu|with you (ins.)|lt:c:ins_loc
            jis|pron|jis|he / it (m.)|lt:pos:pron_det
            ji|pron|jis|she / it (f.)|lt:pos:pron_det
            jo|pron|jis|his / its|lt:c:gen
            jos|pron|jis|her / their (f.)|lt:c:gen
            jam|pron|jis|to him|lt:c:dat_acc
            jai|pron|jis|to her|lt:c:dat_acc
            jie|pron|jis|they (m.)|lt:pos:pron_det
            jų|pron|jis|their|lt:c:gen
            jiems|pron|jis|to them|lt:c:dat_acc
            mes|pron|mes|we|lt:pos:pron_det
            mūsų|pron|mes|our|lt:c:gen
            mums|pron|mes|to us|lt:c:dat_acc
            jūs|pron|jūs|you (2pl / polite)|lt:pos:pron_det
            jūsų|pron|jūs|your (2pl / polite)|lt:c:gen
            jums|pron|jūs|to you (2pl / polite)|lt:c:dat_acc
            savo|pron|savęs|one’s own (refl. poss.)|lt:pos:pron_det
            tai|pron|tas|that / it|lt:pos:pron_det
            šis|det|šis|this (m.)|lt:pos:pron_det
            ši|det|šis|this (f.)|lt:pos:pron_det
            šių|det|šis|of these|lt:c:gen
            tas|det|tas|that (m.)|lt:pos:pron_det
            kuris|det|kuris|which / who|lt:pos:pron_det
            kas|pron|kas|who / what|lt:pos:pron_det
            ką|pron|kas|what / whom (acc.)|lt:c:dat_acc
            nieko|pron|niekas|nothing (gen.)|lt:c:gen
            viskas|pron|viskas|everything|lt:pos:pron_det
            labai|adv|labai|very / very much|lt:pos:adj_adv_num
            gerai|adv|gerai|well / okay!|lt:pos:adj_adv_num
            tikrai|adv|tikrai|really / truly|lt:pos:adj_adv_num
            šiaip|adv|šiaip|by the way / otherwise|lt:pos:adj_adv_num
            aišku|adj|aiškus|clear / got it! (neuter)|lt:pos:adj_adv_num
            čia|adv|čia|here|lt:pos:adj_adv_num
            ten|adv|ten|there|lt:pos:adj_adv_num
            dabar|adv|dabar|now|lt:pos:adj_adv_num
            šiandien|adv|šiandien|today|lt:pos:adj_adv_num
            rytoj|adv|rytoj|tomorrow|lt:pos:adj_adv_num
            vakar|adv|vakar|yesterday|lt:pos:adj_adv_num
            kur|adv|kur|where|lt:pos:conj_q
            kada|adv|kada|when|lt:pos:conj_q
            labas|intj|labas|hi! / good|lt:c:nom_voc
            ačiū|intj|ačiū|thank you!|lt:pos:conj_q
            prašom|intj|prašom|please / you’re welcome|lt:pos:conj_q
            nu|intj|nu|well… (colloquial)|lt:pos:conj_q
            super|intj|super|super! / awesome!|lt:pos:adj_adv_num
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], cardId: $0[4])) }
    )

    private static let caseMap: [(String, String, String)] = [
        ("VOC", "voc", "lt:c:nom_voc"), ("LOC", "loc", "lt:c:ins_loc"), ("IN+ESS", "loc", "lt:c:ins_loc"),
        ("INS", "ins", "lt:c:ins_loc"), ("INST", "ins", "lt:c:ins_loc"), ("GEN", "gen", "lt:c:gen"),
        ("DAT", "dat", "lt:c:dat_acc"), ("ACC", "acc", "lt:c:dat_acc"), ("NOM", "nom", "lt:c:nom_voc")
    ]

    static func stripLtPitch(_ s: String) -> String {
        guard !s.isEmpty else { return "" }
        let nfd = s.decomposedStringWithCanonicalMapping
        var scalars = String.UnicodeScalarView()
        for sc in nfd.unicodeScalars {
            let v = sc.value
            if v != 0x0300 && v != 0x0301 && v != 0x0303 {
                scalars.append(sc)
            }
        }
        return String(scalars).precomposedStringWithCanonicalMapping
    }

    static func foldLt(_ s: String) -> String {
        stripLtPitch(s)
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
    }

    static func humanLtFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        for (tag, code, cid) in caseMap where parts.contains(tag) {
            f["case"] = code
            cards.append(cid)
            break
        }
        applyVerbFeats(parts: parts, f: &f, cards: &cards)
        applyAgrFeats(parts: parts, f: &f)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [f["case"] ?? "", f["voice"] ?? "", f["mood"] ?? "", f["tense"] ?? "", f["gen"] ?? "", perNum]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyVerbFeats(parts: Set<String>, f: inout [String: String], cards: inout [String]) {
        if parts.contains("REFL") {
            f["refl"] = "yes"
            cards.append("lt:v:refl_si")
        }
        if parts.contains("PASS") {
            f["voice"] = "pass"
            cards.append("lt:v:ptcp_pass_evid")
        } else if parts.contains("V.PTCP") || parts.contains("V.CVB") {
            cards.append("lt:v:ptcp_pass_evid")
        }
        if parts.contains("COND") || parts.contains("SBJV") {
            f["mood"] = "cond"
            cards.append("lt:v:fut_cond_imp")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("lt:v:fut_cond_imp")
        }
        if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("lt:v:fut_cond_imp")
        } else if parts.contains("PST") {
            f["tense"] = parts.contains("HAB") ? "past_hab" : "past"
            cards.append("lt:v:pres_past")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("lt:v:pres_past")
        }
    }

    private static func applyAgrFeats(parts: Set<String>, f: inout [String: String]) {
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("MASC") {
            f["gen"] = "m"
        } else if parts.contains("FEM") {
            f["gen"] = "f"
        }
        if parts.contains("SG") {
            f["num"] = "sg"
        } else if parts.contains("PL") {
            f["num"] = "pl"
        } else if parts.contains("DU") {
            f["num"] = "du"
        }
    }

    static func detectConstructions(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for t in wToks {
            guard let p = t.primary else { continue }
            let fn = foldLt(t.raw)
            if p.features["neg"] == "yes" && (p.pos == "verb" || p.pos == "aux") && fn != "ne" {
                out.append(
                    ClauseBracket(
                        type: "prefix_negation_genitive",
                        shortLabel: "ne- (+ gen.)",
                        label: "Fused ne-/nebe- verb negation (+ genitive of negation)",
                        surface: t.raw,
                        explanation:
                            "Lithuanian glues ne-/nebe- onto the verb and shifts any direct object"
                            + " from accusative to genitive."
                    )
                )
            }
            if p.features["refl"] == "yes" {
                let isInfix = infixPrefixes.contains { fn.hasPrefix("\($0)si") }
                out.append(
                    ClauseBracket(
                        type: "mobile_reflexive_si",
                        shortLabel: isInfix ? "-si- infix" : "-s(i) tail",
                        label: "Mobile reflexive -s(i)- (\(isInfix ? "shifted after prefix" : "word-final"))",
                        surface: t.raw,
                        explanation:
                            "Reflexive -s(i)- sits at the end of unprefixed verbs (keltis)"
                            + " and jumps right after any prefix (atsikelti, nesijaudink)."
                    )
                )
            }
            if p.features["tense"] == "past_hab" {
                out.append(
                    ClauseBracket(
                        type: "frequentative_past",
                        shortLabel: "-davo",
                        label: "Frequentative past (-davo 'used to')",
                        surface: t.raw,
                        explanation: "Dedicated Lithuanian tense marking repeated past habits."
                    )
                )
            }
        }
        return out
    }
}
