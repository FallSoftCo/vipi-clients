import Foundation

/// Static Irish (`ga`) Celtic initial mutations (séimhiú lenition & urú eclipsis), broad/slender harmony,
/// prepositional pronouns, and `is` vs. `tá` rules.
enum GaGrammarRules {
    struct PrepPronSpec: Sendable {
        let basePrep: String
        let gloss: String
        let features: [String: String]
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct MutationCand: Sendable {
        let radicalLow: String
        let mutType: String
        let rule: String
    }

    struct VerbSuffixRule: Sendable {
        let suffix: String
        let features: [String: String]
        let cardId: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexGa = try! NSRegularExpression(
        pattern:
            #"(?:[dmbDMB]['’][A-Za-zÁÉÍÓÚáéíóú]++)|[A-Za-zÁÉÍÓÚáéíóú]++(?:-[A-Za-zÁÉÍÓÚáéíóú]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»'’—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»'’—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÁÉÍÓÚáéíóú]"#)

    static let lenRev: [(String, String)] = [
        ("bh", "b"), ("ch", "c"), ("dh", "d"), ("fh", "f"), ("gh", "g"),
        ("mh", "m"), ("ph", "p"), ("sh", "s"), ("th", "t")
    ]
    static let eclRev: [(String, String)] = [
        ("bhf", "f"), ("mb", "b"), ("gc", "c"), ("nd", "d"),
        ("ng", "g"), ("bp", "p"), ("dt", "t"), ("n-", "")
    ]

    static let eclTriggers: Set<String> = [
        "i", "ár", "bhur", "lenár", "go", "nach", "cá", "dá", "mura", "seacht", "ocht", "naoi", "deich",
        "in", "ón", "den", "don", "san", "an"
    ]
    static let lenTriggers: Set<String> = [
        "mo", "do", "a", "an", "sa", "den", "don", "ó", "de", "faoi", "trí", "mar", "gan",
        "ní", "níor", "ar", "ba", "má", "dhá", "ceithre", "cúig", "sé",
        "bean", "maidin", "oíche", "cathair", "tír", "máthair", "deirfiúr", "cailín", "mhaidin", "sláinte"
    ]

    static let prepProns: [String: PrepPronSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            agam|ag|at me (I have)|per=1,num=sg
            agat|ag|at you (you have)|per=2,num=sg
            aige|ag|at him (he has)|per=3,num=sg,gen=m
            aici|ag|at her (she has)|per=3,num=sg,gen=f
            againn|ag|at us (we have)|per=1,num=pl
            agaibh|ag|at you pl.|per=2,num=pl
            acu|ag|at them (they have)|per=3,num=pl
            liom|le|with me|per=1,num=sg
            leat|le|with you|per=2,num=sg
            leis|le|with him / with the|per=3,num=sg,gen=m
            léi|le|with her|per=3,num=sg,gen=f
            linn|le|with us|per=1,num=pl
            libh|le|with you pl.|per=2,num=pl
            leo|le|with them|per=3,num=pl
            dom|do|to/for me|per=1,num=sg
            domh|do|to/for me (Ulster)|per=1,num=sg
            duit|do|to/for you|per=2,num=sg
            dó|do|to/for him|per=3,num=sg,gen=m
            di|do|to/for her|per=3,num=sg,gen=f
            dúinn|do|to/for us|per=1,num=pl
            daoibh|do|to/for you pl.|per=2,num=pl
            dóibh|do|to/for them|per=3,num=pl
            orm|ar|on me|per=1,num=sg
            ort|ar|on you|per=2,num=sg
            air|ar|on him/it|per=3,num=sg,gen=m
            uirthi|ar|on her|per=3,num=sg,gen=f
            orainn|ar|on us|per=1,num=pl
            oraibh|ar|on you pl.|per=2,num=pl
            orthu|ar|on them|per=3,num=pl
            ionam|i|in me|per=1,num=sg
            ionat|i|in you|per=2,num=sg
            ann|i|in it / there|per=3,num=sg
            inti|i|in her|per=3,num=sg,gen=f
            iontu|i|in them|per=3,num=pl
            uaim|ó|from me|per=1,num=sg
            uait|ó|from you|per=2,num=sg
            uaidh|ó|from him|per=3,num=sg,gen=m
            uaithi|ó|from her|per=3,num=sg,gen=f
            uainn|ó|from us|per=1,num=pl
            uathu|ó|from them|per=3,num=pl
            chugam|chuig|to/toward me|per=1,num=sg
            chugat|chuig|to/toward you|per=2,num=sg
            chuige|chuig|to/toward him|per=3,num=sg,gen=m
            chuici|chuig|to/toward her|per=3,num=sg,gen=f
            romham|roimh|before me|per=1,num=sg
            romhat|roimh|before you|per=2,num=sg
            roimhe|roimh|before him|per=3,num=sg,gen=m
            fúm|faoi|under/about me|per=1,num=sg
            fút|faoi|under/about you|per=2,num=sg
            asat|as|out of you|per=2,num=sg
            asam|as|out of me|per=1,num=sg
            díom|de|off/of me|per=1,num=sg
            díot|de|off/of you|per=2,num=sg
            """
        ).map {
            ($0[0], PrepPronSpec(basePrep: $0[1], gloss: $0[2], features: V2GrammarPackHelper.parseFeatMap($0[3])))
        }
    )

    static let closedExactGa: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            is|aux|is|is / are (copula)|copula=yes|ga:verb:copula_is
            ba|aux|is|was / would be (copula)|copula=yes,mood=cond|ga:verb:copula_is,ga:mood:COND
            ní|part|ní|not (+ séimhiú lenition!)|polarity=neg|ga:part:q_neg,ga:mut:lenition
            níor|part|níor|did not (past + len.)|polarity=neg,tense=past|ga:part:q_neg,ga:mut:lenition
            nach|part|nach|that not / isn’t (+ urú)|polarity=neg|ga:part:q_neg,ga:mut:eclipsis
            ná|part|ná|don’t! (neg. imp.)|polarity=neg,mood=imp|ga:mood:IMP,ga:part:q_neg
            tá|verb|bí|is / are (substantive)|tense=pres|ga:verb:ta,ga:syntax:vso
            atá|verb|bí|that is / who is (rel.)|tense=pres,rel=yes|ga:verb:ta
            níl|verb|bí|is not / are not|tense=pres,polarity=neg|ga:verb:ta,ga:part:q_neg
            bhfuil|verb|bí|is/are (dep. urú!)|tense=pres,mutation=eclipsis,mut_rule=f → bhf|ga:mut:eclipsis,ga:verb:ta
            bhí|verb|bí|was / were|tense=past,mutation=lenition|ga:verb:ta,ga:tense:PST
            raibh|verb|bí|was / may be (dep./subj.)|mood=subj|ga:mood:SUBJ,ga:verb:ta
            beidh|verb|bí|will be|tense=fut|ga:tense:FUT,ga:verb:ta
            bheadh|verb|bí|would be|mood=cond,mutation=lenition|ga:mood:COND,ga:verb:ta
            bí|verb|bí|be! (imp. / lemma)|mood=imp|ga:mood:IMP,ga:verb:ta
            chonaic|verb|feic|saw (past)|tense=past|ga:tense:PST,ga:syntax:vso
            chuaigh|verb|téigh|went (past)|tense=past|ga:tense:PST
            tháinig|verb|tar|came (past)|tense=past|ga:tense:PST
            rinne|verb|déan|did / made (past)|tense=past|ga:tense:PST
            fuair|verb|faigh|got / found (past)|tense=past|ga:tense:PST
            dúirt|verb|abair|said (past)|tense=past|ga:tense:PST
            deir|verb|abair|says (pres.)|tense=pres|ga:tense:PRS
            tugann|verb|tabhair|gives (pres.)|tense=pres|ga:tense:PRS
            thug|verb|tabhair|gave (past)|tense=past|ga:tense:PST
            rachaidh|verb|téigh|will go (fut.)|tense=fut|ga:tense:FUT
            tiocfaidh|verb|tar|will come (fut.)|tense=fut|ga:tense:FUT
            an|det|an|the (sg.) / Q (+urú)|def=def|ga:det:article,ga:part:q_neg
            na|det|an|the (pl. / f.gen)|def=def,num=pl|ga:det:article
            sa|prep|i|in the (i+an, +len.)|def=def|ga:prep:core
            san|prep|i|in the (before vowel)|def=def|ga:prep:core
            den|prep|de|of/from the (de+an)|def=def|ga:prep:core
            don|prep|do|to/for the (do+an)|def=def|ga:prep:core
            ón|prep|ó|from the (ó+an)|def=def|ga:prep:core
            lenár|prep|le|with our (+urú)|per=1,num=pl|ga:prep:core,ga:mut:eclipsis
            seo|det|seo|this / here||ga:pron:core
            sin|det|sin|that / there||ga:pron:core
            siúd|det|siúd|yonder / that||ga:pron:core
            mé|pron|mé|I / me|per=1,num=sg|ga:pron:core
            mise|pron|mé|I / me (emphatic)|per=1,num=sg|ga:pron:core
            tú|pron|tú|you (sg. subj.)|per=2,num=sg|ga:pron:core
            thú|pron|tú|you (sg. obj.)|per=2,num=sg,mutation=lenition|ga:pron:core
            sé|pron|sé|he / it (subj.)|per=3,num=sg,gen=m|ga:pron:core
            é|pron|é|him / it (obj./cop.)|per=3,num=sg,gen=m|ga:pron:core
            sí|pron|sí|she / it (subj.)|per=3,num=sg,gen=f|ga:pron:core
            í|pron|í|her / it (obj./cop.)|per=3,num=sg,gen=f|ga:pron:core
            muid|pron|muid|we / us|per=1,num=pl|ga:pron:core
            sinn|pron|sinn|we / us|per=1,num=pl|ga:pron:core
            sibh|pron|sibh|you (pl.)|per=2,num=pl|ga:pron:core
            siad|pron|siad|they (subj.)|per=3,num=pl|ga:pron:core
            iad|pron|iad|them (obj./cop.)|per=3,num=pl|ga:pron:core
            mo|det|mo|my (+ séimhiú!)|per=1,num=sg|ga:mut:lenition,ga:pron:core
            do|det|do|your (+len.) / to|per=2,num=sg|ga:mut:lenition,ga:prep:core
            ár|det|ár|our (+ urú!)|per=1,num=pl|ga:mut:eclipsis,ga:pron:core
            bhur|det|bhur|your pl. (+ urú!)|per=2,num=pl|ga:mut:eclipsis,ga:pron:core
            cad|pron|cad|what||ga:pron:core
            cé|pron|cé|who||ga:pron:core
            i|prep|i|in (+ urú eclipsis!)||ga:mut:eclipsis,ga:prep:core
            ag|prep|ag|at / -ing (prog.)||ga:asp:prog,ga:prep:core
            ar|prep|ar|on / past-Q (+len.)||ga:prep:core
            le|prep|le|with / for||ga:prep:core
            ó|prep|ó|from / since (+len.)||ga:prep:core
            de|prep|de|of / off (+len.)||ga:prep:core
            faoi|prep|faoi|under / about (+len.)||ga:prep:core
            trí|prep|trí|through (+len.) / three||ga:prep:core
            gan|prep|gan|without (+len.)||ga:prep:core
            go|part|go|adv. / that (+urú) / may||ga:mood:SUBJ,ga:pos:adv
            a|part|a|voc. / rel. / his·her·their||ga:case:VOC,ga:mut:lenition
            agus|conj|agus|and||ga:conj:core
            ach|conj|ach|but||ga:conj:core
            nó|conj|nó|or||ga:conj:core
            mar|conj_sub|mar|because / as / like||ga:conj:core
            má|conj_sub|má|if (real + len.)||ga:conj:core
            dá|conj_sub|dá|if (unreal + urú)||ga:conj:core,ga:mut:eclipsis
            nuair|conj_sub|nuair|when||ga:conj:core
            conas|adv|conas|how||ga:pos:adv
            cá|adv|cá|where (+urú)||ga:pos:adv,ga:mut:eclipsis
            anois|adv|anois|now||ga:pos:adv
            inniu|adv|inniu|today||ga:pos:adv
            amárach|adv|amárach|tomorrow||ga:pos:adv
            inné|adv|inné|yesterday||ga:pos:adv
            anseo|adv|anseo|here||ga:pos:adv
            ansin|adv|ansin|there / then||ga:pos:adv
            leor|adv|leor|enough (go leor)||ga:pos:adv
            maith|adj|maith|good / well||ga:pos:adj
            ceart|adj|ceart|right / correct / okay||ga:pos:adj
            slán|intj|slán|goodbye / safe / healthy||ga:pos:adv
            craic|noun|craic|fun / banter / news|gen=f|ga:pos:noun
            grma|intj|go raibh maith agat|thanks! (chat abbrev.)||ga:pos:adv
            haigh|intj|haigh|hi / hey!||ga:pos:adv
            bhuel|intj|bhuel|well… (chat)||ga:pos:adv
            sláinte|noun|sláinte|health / cheers!|gen=f|ga:pos:noun
            ais|noun|ais|back (ar ais)||ga:pos:adv
            bith|noun|bith|any at all (ar bith)||ga:pos:adv
            dia|noun|Dia|God (Dia duit!)|gen=m|ga:pos:noun
            baile|noun|baile|town / home|gen=m|ga:pos:noun
            átha|noun|áth|of ford (gen., Átha Cliath)|case=gen,gen=m|ga:case:GEN
            cliath|noun|cliath|of hurdles (Átha Cliath)|case=gen,gen=f|ga:case:GEN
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

    static let verbSuffixRules: [VerbSuffixRule] = [
        VerbSuffixRule(suffix: "faidh", features: ["tense": "fut"], cardId: "ga:tense:FUT"),
        VerbSuffixRule(suffix: "fidh", features: ["tense": "fut"], cardId: "ga:tense:FUT"),
        VerbSuffixRule(suffix: "oidh", features: ["tense": "fut"], cardId: "ga:tense:FUT"),
        VerbSuffixRule(suffix: "eoidh", features: ["tense": "fut"], cardId: "ga:tense:FUT"),
        VerbSuffixRule(suffix: "eann", features: ["tense": "pres"], cardId: "ga:tense:PRS"),
        VerbSuffixRule(suffix: "ann", features: ["tense": "pres"], cardId: "ga:tense:PRS"),
        VerbSuffixRule(suffix: "imid", features: ["tense": "pres", "per": "1", "num": "pl"], cardId: "ga:tense:PRS"),
        VerbSuffixRule(suffix: "aim", features: ["tense": "pres", "per": "1", "num": "sg"], cardId: "ga:tense:PRS"),
        VerbSuffixRule(suffix: "im", features: ["tense": "pres", "per": "1", "num": "sg"], cardId: "ga:tense:PRS")
    ]

    private static let gaVowels = "aeiouáéíóú"
    private static let elisionPrefs: Set<String> = ["d'", "m'", "b'"]
    private static let optativeNexts: Set<String> = ["raibh", "n-éirí", "dtuga"]

    static func foldGa(_ s: String) -> String {
        let t =
            s.replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "‘", with: "'")
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return V2GrammarPackHelper.stripNonSpacingMarks(t)
    }

    static func isMixedCaseEclipsis(_ raw: String) -> Bool {
        var it = raw.makeIterator()
        guard let c0 = it.next(), let c1 = it.next(), it.next() != nil else { return false }
        return c0.isLowercase && c1.isUppercase
    }

    static func unmutateCandidatesGa(_ raw: String, prevLow: String = "") -> [MutationCand] {
        let low = raw.replacingOccurrences(of: "’", with: "'").lowercased()
        var out: [MutationCand] = []
        var seen = Set<String>()

        func add(_ cand: String, _ mtype: String, _ rule: String) {
            if cand.count >= 2 && seen.insert("\(cand)|\(mtype)").inserted {
                out.append(MutationCand(radicalLow: cand, mutType: mtype, rule: rule))
            }
        }

        if low.count >= 4 {
            let pref2 = String(low.prefix(2))
            if elisionPrefs.contains(pref2) {
                let rest = String(low.dropFirst(2))
                if rest.hasPrefix("fh") && rest.count >= 3 {
                    add("f" + String(rest.dropFirst(2)), "lenition", "f → \(pref2)fh")
                } else {
                    add(rest, "lenition", "elision \(pref2)")
                }
            }
        }

        func emitEcl() {
            for (pref, rad) in eclRev where low.hasPrefix(pref) && low.count > pref.count {
                let radLbl = rad.isEmpty ? "V" : rad
                add(rad + String(low.dropFirst(pref.count)), "eclipsis", "\(radLbl) → \(pref)")
            }
        }

        func emitLen() {
            for (pref, rad) in lenRev where low.hasPrefix(pref) && low.count > pref.count {
                if pref == "bh" && low.hasPrefix("bhf") { continue }
                add(rad + String(low.dropFirst(pref.count)), "lenition", "\(rad) → \(pref)")
            }
        }

        func emitProth() {
            if low.hasPrefix("t-") && low.count > 2 {
                add(String(low.dropFirst(2)), "prothesis", "V → t-V")
            } else if low.hasPrefix("ts") && low.count > 2 {
                add(String(low.dropFirst(1)), "prothesis", "s → ts")
            } else if low.hasPrefix("h") && low.count > 2 {
                let rest = low.dropFirst(1)
                if let ch = rest.first, gaVowels.contains(ch) {
                    add(String(rest), "prothesis", "V → hV")
                }
            }
        }

        if isMixedCaseEclipsis(raw) || eclTriggers.contains(prevLow) {
            emitEcl()
            emitLen()
            emitProth()
        } else {
            emitLen()
            emitEcl()
            emitProth()
        }
        return out
    }

    static func humanGaFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        applyMutCase(parts: parts, f: &f, cards: &cards)
        applyMoodTenseAgr(parts: parts, f: &f, cards: &cards)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [
            f["mutation"] ?? "", f["case"] ?? "", f["gen"] ?? "", perNum, f["tense"] ?? f["mood"] ?? ""
        ].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyMutCase(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("MUT_LEN") || parts.contains("LEN") {
            f["mutation"] = "lenition"
            cards.append("ga:mut:lenition")
        } else if parts.contains("MUT_ECL") || parts.contains("ECL") {
            f["mutation"] = "eclipsis"
            cards.append("ga:mut:eclipsis")
        }
        if parts.contains("GEN") {
            f["case"] = "gen"
            cards.append("ga:case:GEN")
        } else if parts.contains("VOC") {
            f["case"] = "voc"
            cards.append("ga:case:VOC")
        } else if parts.contains("DAT") {
            f["case"] = "dat"
        } else if parts.contains("NOM") {
            f["case"] = "nom"
        }
    }

    private static func applyMoodTenseAgr(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("ga:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("ga:mood:COND")
        } else if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("ga:mood:SUBJ")
        }
        if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("ga:tense:PST")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("ga:tense:FUT")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("ga:tense:PRS")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("MASC") { f["gen"] = "m" } else if parts.contains("FEM") { f["gen"] = "f" }
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let low = raw.replacingOccurrences(of: "’", with: "'").lowercased()
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            detectMutAndPrepPron(
                tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, p: p, feats: feats, out: &out
            )
            detectClauseSyntax(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, low: low, out: &out)
        }
        return out
    }

    private static func detectMutAndPrepPron(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, raw: String,
        p: UniversalEntry?, feats: [String: String], out: inout [ClauseBracket]
    ) {
        let lem = p?.lemma ?? ""
        if let mut = feats["mutation"], mut == "lenition" || mut == "eclipsis" {
            let ctype = mut == "lenition" ? "lenition_seimhiu_ga" : "eclipsis_uru_ga"
            let lbl = mut == "lenition" ? "Séimhiú (lenition)" : "Urú (eclipsis)"
            let stI = k > 0 ? wordIdxs[k - 1] : wi
            let surf = stI != wi ? "\(tokens[stI].raw) \(raw)" : raw
            let rule = feats["mut_rule"] ?? mut
            out.append(
                ClauseBracket(
                    type: ctype, shortLabel: lbl, label: "Irish \(lbl) (\(raw) ← \(lem))", surface: surf,
                    explanation: "Initial mutation (\(rule)): radical “\(lem)” → “\(raw)”.",
                    startIdx: stI, endIdx: wi
                )
            )
        }
        if feats["prep_pron"] == "yes" {
            let gl = p?.shortGloss ?? ""
            out.append(
                ClauseBracket(
                    type: "prepositional_pronoun_ga", shortLabel: "prep. pron.",
                    label: "Prepositional pronoun (\(raw) ← \(lem))", surface: raw,
                    explanation: "Irish fuses preposition “\(lem)” + pronoun into one word “\(raw)” (\(gl)).",
                    startIdx: wi, endIdx: wi
                )
            )
        }
    }

    private static func detectClauseSyntax(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, raw: String, low: String,
        out: inout [ClauseBracket]
    ) {
        guard k + 1 < wordIdxs.count else { return }
        let wj = wordIdxs[k + 1]
        let rj = tokens[wj].raw
        if low == "is" || low == "ba" {
            let expl =
                "Copula is/ba links permanent identity, professions, and preferences "
                + "(contrasting with substantive tá)."
            out.append(
                ClauseBracket(
                    type: "copula_is_ga", shortLabel: "copula is", label: "Irish copula (\(raw) \(rj))",
                    surface: "\(raw) \(rj)", explanation: expl, startIdx: wi, endIdx: wj
                )
            )
        }
        if low == "ag" {
            out.append(
                ClauseBracket(
                    type: "progressive_ag_ga", shortLabel: "ag + VN prog.", label: "Progressive aspect (ag \(rj))",
                    surface: "\(raw) \(rj)",
                    explanation: "Substantive tá/bhí + ag + verbal noun expresses ongoing progressive action.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        if low == "go" && optativeNexts.contains(rj.lowercased()) {
            out.append(
                ClauseBracket(
                    type: "optative_subjunctive_ga", shortLabel: "go + subj.",
                    label: "Optative subjunctive (\(raw) \(rj))", surface: "\(raw) \(rj)",
                    explanation: "Live Irish wish/blessing subjunctive with go + eclipsis.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
    }
}
