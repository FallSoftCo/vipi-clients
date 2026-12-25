import Foundation

/// Declarative Latvian (`lv`) 7-case declensions, macron/palatalization helpers, `jā-` debitive
/// mood, `-ties` reflexives, `ne-/nav` negation, and UniMorph feature decoders.
enum LvGrammarRules {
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

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    private static let wordCharsLv = "A-Za-zĀČĒĢĪĶĻŅŠŪŽāčēģīķļņšūž"
    static let tokenRegexLv = try! NSRegularExpression(
        pattern:
            "[\(wordCharsLv)]++(?:-[\(wordCharsLv)]++)*+"
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”‘’«»—–…]+$"#)

    static let unpalatalize: [(pal: String, baseC: String)] = [
        ("dz", "g"), ("š", "t"), ("š", "s"), ("ž", "d"), ("ž", "z"),
        ("č", "c"), ("ņ", "n"), ("ļ", "l"), ("ķ", "k"), ("ģ", "g"),
        ("pj", "p"), ("bj", "b"), ("mj", "m"), ("vj", "v")
    ]

    static let verbalPrefixes: [String] = [
        "aiz", "pār", "pie", "ap", "at", "ie", "iz", "no", "pa", "sa", "uz"
    ]

    static let negClosed: Set<String> = ["nav", "nebija", "nebūs", "ne", "nē"]
    static let quotClosed: Set<String> = ["esot", "būšot"]

    static let nounEndings: [NounEndingRule] = V2GrammarPackHelper.parseTableRows(
        """
        ajam|s,š|dat_def|definite dat. m.sg.|lv:pos:adj_def
        ajai|a|dat_def|definite dat. f.sg.|lv:pos:adj_def
        ajā|s,š,a|loc_def|definite loc. sg.|lv:pos:adj_def
        ajos|s,š|loc_def_pl|definite loc. m.pl.|lv:pos:adj_def
        ajās|a|loc_def_pl|definite loc. f.pl.|lv:pos:adj_def
        ajiem|s,š|dat_def_pl|definite dat. m.pl.|lv:pos:adj_def
        ajām|a|dat_def_pl|definite dat. f.pl.|lv:pos:adj_def
        ais|s,š|nom_def|definite nom. m.sg.|lv:pos:adj_def
        iem|s,š,is|dat_pl|to/for/with (dat. m.pl.)|lv:c:dat
        ām|a|dat_pl|to/for/with (dat. f.pl.)|lv:c:dat
        ēm|e|dat_pl|to/for/with (dat. f.pl.)|lv:c:dat
        īm|s|dat_pl|to/for/with (dat. f.pl.)|lv:c:dat
        os|s,š,is|loc_pl|in / at (loc. m.pl.)|lv:c:loc
        ās|a|loc_pl|in / at (loc. f.pl.)|lv:c:loc
        ēs|e|loc_pl|in / at (loc. f.pl.)|lv:c:loc
        am|s,š|dat|to/for (dat. m.sg.)|lv:c:dat
        im|is,s|dat|to/for (dat. sg.)|lv:c:dat
        ai|a|dat|to/for (dat. f.sg.)|lv:c:dat
        ei|e|dat|to/for (dat. f.sg.)|lv:c:dat
        us|s,š,is,us|acc_pl|acc. m.pl.|lv:c:acc_ins
        as|a|gen_acc_pl|of (gen. sg.) / nom-acc f.pl.|lv:c:gen
        es|e|gen_acc_pl|of (gen. sg.) / nom-acc f.pl.|lv:c:gen
        ā|a,s,š|loc|in / at (loc. sg.)|lv:c:loc
        ē|e|loc|in / at (loc. sg.)|lv:c:loc
        ī|is,s|loc|in / at (loc. sg.)|lv:c:loc
        ū|us|loc|in / at (loc. sg.)|lv:c:loc
        u|s,š,a,e,is|acc_gen|acc. sg. / gen. pl.|lv:c:acc_ins
        i|is,e,s|acc_nom_pl|acc. sg. / nom. m.pl. / voc.|lv:c:nom_voc
        a|s,š,is|gen|of (gen. m.sg.)|lv:c:gen
        """
    ).map {
        NounEndingRule(
            suffix: $0[0], restores: $0[1].components(separatedBy: ","),
            caseCode: $0[2], gloss: $0[3], cardId: $0[4]
        )
    }

    static let verbEndings: [VerbEndingRule] = V2GrammarPackHelper.parseTableRows(
        """
        amies|ties,āties,ēties,īties|1pl refl. pres.|lv:v:refl_neg|per=1,num=pl,tense=pres,refl=yes
        aties|ties,āties,ēties,īties|2pl refl. pres.|lv:v:refl_neg|per=2,num=pl,tense=pres,refl=yes
        simies|ties|1pl refl. fut.|lv:v:refl_neg|per=1,num=pl,tense=fut,refl=yes
        šos|ties|1sg refl. fut.|lv:v:refl_neg|per=1,num=sg,tense=fut,refl=yes
        sies|ties|2sg/3rd refl. fut.|lv:v:refl_neg|tense=fut,refl=yes
        oties|ties,āties,ēties,īties|quotative / while ~ing (refl.)|lv:v:cond_rel_imp|mood=quot,refl=yes
        tos|ties|conditional refl. (would)|lv:v:cond_rel_imp|mood=cond,refl=yes
        ies|ties,āties,ēties,īties|2sg refl. pres./imp.|lv:v:refl_neg|per=2,num=sg,refl=yes
        ās|āties,ēties,īties,ties|3rd refl. pres./past|lv:v:refl_neg|per=3,refl=yes
        as|ties,īties,ēties|3rd refl. pres.|lv:v:refl_neg|per=3,tense=pres,refl=yes
        os|ties,āties,ēties,īties|1sg refl. pres.|lv:v:refl_neg|per=1,num=sg,tense=pres,refl=yes
        šot|t|future quotative (reportedly will)|lv:v:cond_rel_imp|mood=quot,tense=fut
        ot|t,āt,ēt,īt,ot|quotative (-ot) / while ~ing|lv:v:cond_rel_imp|mood=quot
        tu|t|conditional (would — all persons)|lv:v:cond_rel_imp|mood=cond
        sim|t|1pl future|lv:v:pres_past_fut|per=1,num=pl,tense=fut
        siet|t|2pl future|lv:v:pres_past_fut|per=2,num=pl,tense=fut
        šu|t|1sg future|lv:v:pres_past_fut|per=1,num=sg,tense=fut
        si|t|2sg future|lv:v:pres_past_fut|per=2,num=sg,tense=fut
        iet|t,āt,ēt,īt|2pl/polite imperative|lv:v:cond_rel_imp|per=2,num=pl,mood=imp
        ām|āt,ēt,īt,t|1pl pres./past|lv:v:pres_past_fut|per=1,num=pl
        āt|āt,ēt,īt,t|2pl pres./past|lv:v:pres_past_fut|per=2,num=pl
        am|t,īt,ēt|1pl pres.|lv:v:pres_past_fut|per=1,num=pl,tense=pres
        at|t,īt,ēt|2pl pres.|lv:v:pres_past_fut|per=2,num=pl,tense=pres
        ts|t|past passive ptcp (m.sg.)|lv:v:pass_ptcp|voice=pass,tense=past,gen=m
        ta|t|past passive ptcp (f.sg.)|lv:v:pass_ptcp|voice=pass,tense=past,gen=f
        ti|t|past passive ptcp (m.pl.)|lv:v:pass_ptcp|voice=pass,tense=past,num=pl
        tas|t|past passive ptcp (f.pl.)|lv:v:pass_ptcp|voice=pass,tense=past,num=pl
        is|t|past active ptcp (m.sg.)|lv:v:pass_ptcp|form=ptcp_act,tense=past,gen=m
        usi|t|past active ptcp (f.sg.)|lv:v:pass_ptcp|form=ptcp_act,tense=past,gen=f
        """
    ).map {
        VerbEndingRule(
            suffix: $0[0], restores: $0[1].components(separatedBy: ","), gloss: $0[2],
            cardId: $0[3], features: V2GrammarPackHelper.parseFeatMap($0[4])
        )
    }

    static let closedLv: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            esmu|aux|būt|I am|lv:v:pres_past_fut
            esi|aux|būt|you are|lv:v:pres_past_fut
            ir|aux|būt|is / are / has|lv:v:pres_past_fut
            esam|aux|būt|we are|lv:v:pres_past_fut
            esat|aux|būt|you (pl./polite) are|lv:v:pres_past_fut
            bija|aux|būt|was / were / had|lv:v:pres_past_fut
            biju|aux|būt|I was|lv:v:pres_past_fut
            būs|aux|būt|will be|lv:v:pres_past_fut
            būšu|aux|būt|I will be|lv:v:pres_past_fut
            būtu|aux|būt|would be|lv:v:cond_rel_imp
            esot|aux|būt|reportedly is|lv:v:cond_rel_imp
            būšot|aux|būt|reportedly will be|lv:v:cond_rel_imp
            jābūt|aux|būt|must be (debitive!)|lv:v:debitive
            būt|aux|būt|to be|lv:v:pres_past_fut
            nav|aux|būt|is not / doesn’t have (+ gen.)|lv:v:refl_neg
            nebija|aux|būt|was not|lv:v:refl_neg
            nebūs|aux|būt|will not be|lv:v:refl_neg
            tiek|aux|tikt|gets / is being (pass.)|lv:v:pass_ptcp
            tika|aux|tikt|got / was (pass.)|lv:v:pass_ptcp
            tiks|aux|tikt|will get / be (pass.)|lv:v:pass_ptcp
            vai|conj_sub|vai|Q? / whether / or|lv:pos:conj_q_adv
            un|conj|un|and|lv:pos:conj_q_adv
            bet|conj|bet|but / however|lv:pos:conj_q_adv
            nevis|conj|nevis|rather than / not|lv:pos:conj_q_adv
            ka|conj_sub|ka|that (clause)|lv:pos:conj_q_adv
            jo|conj_sub|jo|because|lv:pos:conj_q_adv
            ja|conj_sub|ja|if|lv:pos:conj_q_adv
            kad|adv|kad|when|lv:pos:conj_q_adv
            lai|part|lai|so that / may|lv:pos:conj_q_adv
            kā|adv|kā|how / like / as|lv:pos:conj_q_adv
            nekā|conj_sub|nekā|than|lv:pos:conj_q_adv
            kamēr|conj_sub|kamēr|while / until|lv:pos:conj_q_adv
            ne|part|ne|not / nor|lv:v:refl_neg
            nē|intj|nē|no|lv:v:refl_neg
            jā|intj|jā|yes|lv:pos:conj_q_adv
            arī|part|arī|also / too|lv:pos:conj_q_adv
            tikai|part|tikai|only / just|lv:pos:conj_q_adv
            pat|part|pat|even|lv:pos:conj_q_adv
            jau|adv|jau|already|lv:pos:conj_q_adv
            vēl|adv|vēl|still / yet / more|lv:pos:conj_q_adv
            gan|part|gan|indeed / both|lv:pos:conj_q_adv
            kaut|part|kaut|even / though|lv:pos:conj_q_adv
            ar|prep|ar|with / by (+ acc. sg. / dat. pl.)|lv:pos:prep
            uz|prep|uz|to / onto (+ acc. sg. / dat. pl.)|lv:pos:prep
            no|prep|no|from (+ gen. sg. / dat. pl.)|lv:pos:prep
            par|prep|par|about / for (+ acc. sg. / dat. pl.)|lv:pos:prep
            pie|prep|pie|at / by (+ gen. sg. / dat. pl.)|lv:pos:prep
            pēc|prep|pēc|after / for (+ gen. sg. / dat. pl.)|lv:pos:prep
            pirms|prep|pirms|before (+ gen. sg. / dat. pl.)|lv:pos:prep
            bez|prep|bez|without (+ gen. sg. / dat. pl.)|lv:pos:prep
            līdz|prep|līdz|until / up to (+ dat.)|lv:pos:prep
            pa|prep|pa|along / through (+ acc./dat.)|lv:pos:prep
            es|pron|es|I|lv:pos:pron_det
            man|pron|es|to me / I (have/must)|lv:c:dat
            mani|pron|es|me (acc.)|lv:c:acc_ins
            mans|det|mans|my (m.)|lv:pos:pron_det
            mana|det|mans|my (f.)|lv:pos:pron_det
            tu|pron|tu|you (2sg)|lv:pos:pron_det
            tev|pron|tu|to you / you (have/must)|lv:c:dat
            tevi|pron|tu|you (acc.)|lv:c:acc_ins
            viņš|pron|viņš|he|lv:pos:pron_det
            viņa|pron|viņa|she / his|lv:pos:pron_det
            viņam|pron|viņš|to him|lv:c:dat
            viņai|pron|viņa|to her|lv:c:dat
            viņi|pron|viņš|they (m./mixed)|lv:pos:pron_det
            viņas|pron|viņa|they (f.) / her|lv:pos:pron_det
            mēs|pron|mēs|we|lv:pos:pron_det
            mums|pron|mēs|to us / we (have/must)|lv:c:dat
            jūs|pron|jūs|you (2pl / polite)|lv:pos:pron_det
            jums|pron|jūs|to you (2pl / polite)|lv:c:dat
            savs|det|savs|one’s own (m.)|lv:pos:pron_det
            sava|det|sava|one’s own (f.)|lv:pos:pron_det
            savu|det|savs|one’s own (acc.)|lv:pos:pron_det
            savā|det|sava|in one’s own|lv:c:loc
            kas|pron|kas|who / what / which|lv:pos:pron_det
            ko|pron|kas|what / whom (acc.)|lv:c:acc_ins
            kam|pron|kas|to whom / to what|lv:c:dat
            tas|det|tas|that / it (m.)|lv:pos:pron_det
            tā|det|tā|that (f.) / so|lv:pos:pron_det
            to|det|tas|that / it (acc.)|lv:c:acc_ins
            tās|det|tas|of that / those (f.)|lv:pos:pron_det
            tai|det|tas|to that (dat.)|lv:c:dat
            tos|det|tas|those (m. acc.)|lv:c:acc_ins
            tāda|det|tāds|such (f.)|lv:pos:pron_det
            tevis|pron|tu|of you (gen.)|lv:c:gen
            tajā|det|tas|in that|lv:c:loc
            šis|det|šis|this (m.)|lv:pos:pron_det
            šī|det|šī|this (f.)|lv:pos:pron_det
            viss|det|viss|all / everything|lv:pos:pron_det
            nekas|pron|nekas|nothing|lv:pos:pron_det
            ļoti|adv|ļoti|very|lv:pos:conj_q_adv
            labi|adv|labi|well / okay!|lv:pos:conj_q_adv
            tiešām|adv|tiešām|really / truly|lv:pos:conj_q_adv
            forši|adv|forši|cool! / nicely (colloq.)|lv:pos:conj_q_adv
            protams|adv|protams|of course!|lv:pos:conj_q_adv
            skaidrs|adj|skaidrs|clear / got it!|lv:pos:adj_def
            šodien|adv|šodien|today|lv:pos:conj_q_adv
            rīt|adv|rīt|tomorrow|lv:pos:conj_q_adv
            vakar|adv|vakar|yesterday|lv:pos:conj_q_adv
            tagad|adv|tagad|now|lv:pos:conj_q_adv
            drīz|adv|drīz|soon|lv:pos:conj_q_adv
            šeit|adv|šeit|here|lv:pos:conj_q_adv
            tur|adv|tur|there|lv:pos:conj_q_adv
            čau|intj|čau|hi! / bye! (casual)|lv:pos:conj_q_adv
            paldies|intj|paldies|thank you!|lv:pos:conj_q_adv
            lūdzu|intj|lūgt|please / you’re welcome|lv:v:pres_past_fut
            nu|part|nu|well… / come on|lv:pos:conj_q_adv
            sveiki|intj|sveiks|hello! (pl./casual)|lv:c:nom_voc
            sveiks|intj|sveiks|hi! (to m.)|lv:c:nom_voc
            atā|intj|atā|bye-bye!|lv:pos:conj_q_adv
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], cardId: $0[4])) }
    )

    private static let caseMap: [(String, String, String)] = [
        ("VOC", "voc", "lv:c:nom_voc"), ("LOC", "loc", "lv:c:loc"), ("ESS", "loc", "lv:c:loc"),
        ("DAT", "dat", "lv:c:dat"), ("GEN", "gen", "lv:c:gen"), ("ACC", "acc", "lv:c:acc_ins"),
        ("INS", "ins", "lv:c:acc_ins"), ("INST", "ins", "lv:c:acc_ins"), ("NOM", "nom", "lv:c:nom_voc")
    ]
    private static let pluralDatEndings: [String] = ["iem", "ām", "ēm"]

    static func stripLvTone(_ s: String) -> String {
        guard !s.isEmpty else { return "" }
        let nfd = s.decomposedStringWithCanonicalMapping
        var scalars = String.UnicodeScalarView()
        for sc in nfd.unicodeScalars {
            let v = sc.value
            if v != 0x0300 && v != 0x0301 && v != 0x0302 && v != 0x0303 {
                scalars.append(sc)
            }
        }
        return String(scalars).precomposedStringWithCanonicalMapping
    }

    static func foldLv(_ s: String) -> String {
        stripLvTone(s)
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
    }

    static func humanLvFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        for (tag, code, cid) in caseMap where parts.contains(tag) {
            f["case"] = code
            cards.append(cid)
            break
        }
        applyMoodTenseFeats(parts: parts, f: &f, cards: &cards)
        applyAgrFeats(parts: parts, f: &f)
        let defLbl = !(f["def"] ?? "").isEmpty ? "def" : ""
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [f["case"] ?? "", defLbl, f["mood"] ?? "", f["tense"] ?? "", f["gen"] ?? "", perNum]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyMoodTenseFeats(parts: Set<String>, f: inout [String: String], cards: inout [String]) {
        if parts.contains("DEF") {
            f["def"] = "yes"
            cards.append("lv:pos:adj_def")
        }
        if parts.contains("DEB") {
            f["mood"] = "deb"
            cards.append("lv:v:debitive")
        } else if parts.contains("QUOT") || parts.contains("RPRT") {
            f["mood"] = "quot"
            cards.append("lv:v:cond_rel_imp")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("lv:v:cond_rel_imp")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("lv:v:cond_rel_imp")
        }
        if parts.contains("REFL") {
            f["refl"] = "yes"
            cards.append("lv:v:refl_neg")
        }
        if parts.contains("PASS") || parts.contains("V.PTCP") {
            cards.append("lv:v:pass_ptcp")
        }
        if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("lv:v:pres_past_fut")
        } else if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("lv:v:pres_past_fut")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("lv:v:pres_past_fut")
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
        }
    }

    static func detectConstructions(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (i, t) in wToks.enumerated() {
            guard let p = t.primary else { continue }
            let fn = foldLv(t.raw)
            if p.features["mood"] == "deb" || (fn.hasPrefix("jā") && fn.count >= 5 && fn != "jā") {
                out.append(
                    ClauseBracket(
                        type: "debitive_mood",
                        shortLabel: "jā- ('must')",
                        label: "Debitive mood (jā- prefix + dative experiencer)",
                        surface: t.raw,
                        explanation:
                            "Unique Latvian mood expressing obligation ('must'): person in dative,"
                            + " verb prefixed with jā-, 3rd-person object in nominative."
                    )
                )
            }
            if p.features["mood"] == "quot" {
                out.append(
                    ClauseBracket(
                        type: "quotative_mood",
                        shortLabel: "-ot",
                        label: "Evidential relative mood (-ot / esot)",
                        surface: t.raw,
                        explanation: "Person-invariant mood reporting hearsay, news, or secondhand information."
                    )
                )
            }
            if p.pos == "prep" && i + 1 < wToks.count {
                let nextFold = foldLv(wToks[i + 1].raw)
                if pluralDatEndings.contains(where: { nextFold.hasSuffix($0) }) {
                    out.append(
                        ClauseBracket(
                            type: "plural_prep_dative",
                            shortLabel: "prep + pl. DAT",
                            label: "Plural-dative preposition rule",
                            surface: "\(t.raw) \(wToks[i + 1].raw)",
                            explanation:
                                "In Latvian, EVERY preposition governs the dative case in the plural,"
                                + " regardless of its singular case."
                        )
                    )
                }
            }
        }
        return out
    }
}
