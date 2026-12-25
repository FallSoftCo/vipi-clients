import Foundation

/// Static Danish (`da`) linguistic tables, V2/subordinate-`ikke`/modal-particle syntax detector,
/// and UniMorph feature decoders.
enum DaGrammarRules {
    struct AuxSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let subpos: String
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
    }

    struct MorphRule: Sendable {
        let suffix: String
        let reps: [String]
        let wantPos: Set<String>
        let subpos: String
        let cardId: String
        let features: [String: String]
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexDa = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÆØÅæøåÉé0-9]++(?:[-'’][A-Za-zÆØÅæøåÉé0-9]++)*+|[.,!?;:()\[\]"“”„‚«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„‚«»—–…]+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÆØÅæøåÉé]"#)

    static let modalParticlesDa: Set<String> = ["jo", "vel", "nok", "lige", "altså"]
    private static let subjPronsDa: Set<String> = ["jeg", "du", "han", "hun", "vi", "de", "det", "man"]

    static let auxFormsDa: [String: AuxSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            er|aux|være|am / is / are|tense=pres|pres
            var|aux|være|was / were|tense=past|past
            været|aux|være|been|form=ptcp|past participle
            være|aux|være|to be|form=inf|infinitive
            har|aux|have|have / has|tense=pres|pres
            havde|aux|have|had|tense=past|past
            haft|aux|have|had (ptcp.)|form=ptcp|past participle
            have|aux|have|to have|form=inf|infinitive
            bliver|aux|blive|becomes / is (pass.)|tense=pres|pres
            blev|aux|blive|became / was (pass.)|tense=past|past
            blevet|aux|blive|become / been (pass.)|form=ptcp|past participle
            blive|aux|blive|to become / be (pass.)|form=inf|infinitive
            kan|aux|kunne|can / know|tense=pres|modal pres
            kunne|aux|kunne|could / to be able|tense=past|modal past/inf
            vil|aux|ville|want to / will|tense=pres|modal pres
            ville|aux|ville|wanted / would|tense=past|modal past/inf
            skal|aux|skulle|shall / must / going to|tense=pres|modal pres
            skulle|aux|skulle|should / had to|tense=past|modal past/inf
            må|aux|måtte|may / must|tense=pres|modal pres
            måtte|aux|måtte|had to / might|tense=past|modal past/inf
            bør|aux|burde|ought to / should|tense=pres|modal pres
            burde|aux|burde|ought to / should|tense=past|modal past/inf
            tør|aux|turde|dare|tense=pres|modal pres
            fået|verb|få|gotten / received|form=ptcp|past participle
            gået|verb|gå|gone / walked|form=ptcp|past participle
            set|verb|se|seen|form=ptcp|past participle
            nævnt|verb|nævne|mentioned|form=ptcp|past participle
            gjort|verb|gøre|done / made|form=ptcp|past participle
            sagt|verb|sige|said|form=ptcp|past participle
            lagt|verb|lægge|laid / put|form=ptcp|past participle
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

    static let closedExactDa: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            i|prep|i|in / into|
            på|prep|på|on / at|
            til|prep|til|to / for / until|
            fra|prep|fra|from|
            med|prep|med|with|
            af|prep|af|of / by / off|
            for|prep|for|for / too / before|
            om|prep|om|about / in [time] / if|
            over|prep|over|over / above / across|
            under|prep|under|under / during|
            efter|prep|efter|after|
            før|prep|før|before|
            ved|prep|ved|by / at / know|
            mod|prep|mod|toward / against|
            mellem|prep|mellem|between|
            uden|prep|uden|without|
            gennem|prep|gennem|through|
            hos|prep|hos|at [someone’s] place|
            blandt|prep|blandt|among|
            foran|prep|foran|in front of|
            og|conj|og|and|
            men|conj|men|but|
            eller|conj|eller|or|
            samt|conj|samt|as well as|
            fordi|conj_sub|fordi|because|
            hvis|conj_sub|hvis|if / whose|
            når|conj_sub|når|when / whenever|
            da|conj_sub|da|when (past) / surely|
            selvom|conj_sub|selvom|although|
            mens|conj_sub|mens|while|
            inden|conj_sub|inden|before|
            siden|conj_sub|siden|since|
            end|conj_sub|end|than|
            som|conj_sub|som|who / which / as|
            en|det|en|a / one (common)|en
            et|det|en|a / one (neuter)|et
            den|det|den|the / that / it (c.)|en
            det|pron|det|it / that / the (n.)|et
            de|det|den|the / they / those|pl
            denne|det|denne|this (c.)|en
            dette|det|denne|this (n.)|et
            disse|det|denne|these|pl
            min|det|min|my (c.)|en
            mit|det|min|my (n.)|et
            mine|det|min|my (pl.)|pl
            din|det|din|your (c.)|en
            dit|det|din|your (n.)|et
            dine|det|din|your (pl.)|pl
            sin|det|sin|one’s own (c.)|refl
            sit|det|sin|one’s own (n.)|refl
            sine|det|sin|one’s own (pl.)|refl
            hans|det|hans|his|poss
            hendes|det|hendes|her|poss
            vores|det|vores|our|poss
            jeres|det|jeres|your (pl.)|poss
            deres|det|deres|their|poss
            alle|det|al|all / everyone|pl
            alt|det|al|everything / all (n.)|et
            mange|adj|mange|many|pl
            flere|adj|mange|more / several|comp
            nogle|det|nogen|some (pl.)|pl
            nogen|pron|nogen|anyone / some|
            noget|pron|nogen|something / anything|et
            ingen|det|ingen|no / nobody|neg
            intet|det|ingen|nothing / no (n.)|neg
            hver|det|hver|each / every|
            hvert|det|hver|each / every (n.)|et
            anden|det|anden|other / second|en
            andet|det|anden|other (n.)|et
            andre|det|anden|others / other (pl.)|pl
            samme|adj|samme|same|
            egen|adj|egen|own|
            jeg|pron|jeg|I|1sg
            mig|pron|jeg|me|1sg obj
            du|pron|du|you|2sg
            dig|pron|du|you (obj.)|2sg obj
            han|pron|han|he|3sg m
            ham|pron|han|him|3sg obj
            hun|pron|hun|she|3sg f
            hende|pron|hun|her|3sg obj
            vi|pron|vi|we|1pl
            os|pron|vi|us|1pl obj
            jer|pron|I|you all (obj.)|2pl obj
            dem|pron|de|them|3pl obj
            sig|pron|sig|oneself (refl.)|refl
            man|pron|man|one / people|indef
            hvad|pron|hvad|what|wh
            hvem|pron|hvem|who|wh
            hvilken|det|hvilken|which|wh
            hvor|adv|hvor|where / how|wh
            hvordan|adv|hvordan|how|wh
            hvorfor|adv|hvorfor|why|wh
            hvornår|adv|hvornår|when|wh
            ikke|adv|ikke|not|neg
            aldrig|adv|aldrig|never|neg
            også|adv|også|also / too|
            så|adv|så|so / then / saw|
            nu|adv|nu|now|
            her|adv|her|here|
            der|adv|der|there / who (subj.)|
            meget|adv|meget|very / much|
            mere|adv|mere|more|comp
            mest|adv|mest|most|sprl
            lidt|adv|lidt|a little|
            godt|adv|god|well / good (n.)|
            helt|adv|helt|completely / quite|
            kun|adv|kun|only|
            bare|adv|bare|just / only|
            gerne|adv|gerne|gladly / would like|
            alligevel|adv|alligevel|anyway / still|
            allerede|adv|allerede|already|
            stadig|adv|stadig|still|
            ofte|adv|ofte|often|
            altid|adv|altid|always|
            hjem|adv|hjem|home (direction)|
            hjemme|adv|hjemme|at home (static)|
            ud|adv|ud|out (direction)|
            ude|adv|ude|outside (static)|
            ind|adv|ind|in (direction)|
            inde|adv|inde|inside (static)|
            op|adv|op|up (direction)|
            oppe|adv|oppe|up (static)|
            jo|adv|jo|as you know / yes!|modal
            vel|adv|vel|probably / right?|modal
            nok|adv|nok|probably / enough|modal
            lige|adv|lige|just / briefly|modal
            altså|adv|altså|really / I mean / so|modal
            sagtens|adv|sagtens|easily / sure thing|coll
            mega|adv|mega|mega / super (chat)|coll
            vildt|adv|vild|wildly / super (chat)|coll
            fedt|adj|fed|awesome! / cool!|coll
            super|adv|super|super / great|coll
            ja|intj|ja|yes|
            nej|intj|nej|no|
            hej|intj|hej|hi! / bye!|coll
            nå|intj|nå|oh! / well then|coll
            ej|intj|ej|no way! / aw!|coll
            tak|noun|tak|thanks|
            undskyld|intj|undskyld|sorry / excuse me|
            kh|intj|kærlig hilsen|warm regards (chat)|chat
            vh|intj|venlig hilsen|kind regards (chat)|chat
            to|num|to|two|
            tre|num|tre|three|
            fire|num|fire|four|
            fem|num|fem|five|
            seks|num|seks|six|
            syv|num|syv|seven|
            otte|num|otte|eight|
            ni|num|ni|nine|
            ti|num|ti|ten|
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0.count > 4 ? $0[4] : "")) }
    )

    static let morphRulesDa: [MorphRule] = [
        MorphRule(
            suffix: "ene", reps: ["", "e"], wantPos: ["noun"], subpos: "def pl", cardId: "da:art:def_pl",
            features: ["def": "def", "num": "pl"]),
        MorphRule(
            suffix: "erne", reps: ["", "e"], wantPos: ["noun"], subpos: "def pl", cardId: "da:art:def_pl",
            features: ["def": "def", "num": "pl"]),
        MorphRule(
            suffix: "ne", reps: ["", "e"], wantPos: ["noun"], subpos: "def pl", cardId: "da:art:def_pl",
            features: ["def": "def", "num": "pl"]),
        MorphRule(
            suffix: "en", reps: ["", "e"], wantPos: ["noun"], subpos: "def common", cardId: "da:art:def_en",
            features: ["def": "def", "gen": "en", "num": "sg"]),
        MorphRule(
            suffix: "et", reps: ["", "e"], wantPos: ["noun"], subpos: "def neuter", cardId: "da:art:def_et",
            features: ["def": "def", "gen": "et", "num": "sg"]),
        MorphRule(
            suffix: "ede", reps: ["e", ""], wantPos: ["verb"], subpos: "past", cardId: "da:tense:PST",
            features: ["tense": "past"]),
        MorphRule(
            suffix: "te", reps: ["e", ""], wantPos: ["verb"], subpos: "past", cardId: "da:tense:PST",
            features: ["tense": "past"]),
        MorphRule(
            suffix: "r", reps: [""], wantPos: ["verb"], subpos: "pres", cardId: "da:tense:PRS",
            features: ["tense": "pres"]),
        MorphRule(
            suffix: "er", reps: ["", "e"], wantPos: ["noun", "verb"], subpos: "pl / pres", cardId: "da:pos:noun",
            features: ["num": "pl"]),
        MorphRule(
            suffix: "e", reps: [""], wantPos: ["adj", "noun"], subpos: "pl / def adj", cardId: "da:pos:adj",
            features: ["num": "pl"]),
        MorphRule(
            suffix: "t", reps: [""], wantPos: ["adj"], subpos: "neuter adj", cardId: "da:pos:adj",
            features: ["gen": "et"])
    ]

    static func foldDa(_ s: String) -> String {
        s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "’", with: "'")
    }

    static func foldDaPhrase(_ s: String) -> String {
        foldDa(s).replacingOccurrences(of: "æ", with: "ae")
            .replacingOccurrences(of: "ø", with: "o")
            .replacingOccurrences(of: "å", with: "a")
    }

    static func humanDaFeats(_ feats: String, surf: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("PASS") {
            f["voice"] = "pass"
            cards.append("da:voice:s_pass")
        }
        if parts.contains("NFIN") {
            cards.append("da:form:NFIN")
            f["form"] = "inf"
            return FeatsResult(features: f, cardIds: cards, label: "infinitive")
        }
        if parts.contains("V.PTCP") {
            cards.append("da:form:PTCP")
            f["form"] = "ptcp"
            return FeatsResult(features: f, cardIds: cards, label: "participle")
        }
        applyDaDefTenseAgr(parts: parts, surf: surf, f: &f, cards: &cards)
        let lbl = [
            f["def"] ?? "", f["case"] ?? "", f["gen"] ?? "", f["num"] ?? "",
            f["tense"] ?? "", f["voice"] ?? "", f["mood"] ?? ""
        ].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyDaDefTenseAgr(
        parts: Set<String>, surf: String, f: inout [String: String], cards: inout [String]
    ) {
        let surfLow = surf.lowercased()
        if parts.contains("DEF") {
            f["def"] = "def"
            if parts.contains("PL") {
                cards.append("da:art:def_pl")
            } else if parts.contains("NEUT") || surfLow.hasSuffix("et") || surfLow.hasSuffix("t") {
                cards.append("da:art:def_et")
            } else {
                cards.append("da:art:def_en")
            }
        }
        if parts.contains("GEN") {
            f["case"] = "gen"
            cards.append("da:case:GEN_S")
        }
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("da:mood:IMP")
        } else if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("da:tense:PST")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("da:tense:PRS")
        }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("NEUT") { f["gen"] = "et" } else if parts.contains("MASC+FEM") { f["gen"] = "en" }
    }

    static func detectConstructions(tokens: [UniversalToken], wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        var seen = Set<String>()
        func addCon(_ ctype: String, _ slbl: String, _ lbl: String, _ surf: String, _ expl: String) {
            if seen.insert(ctype).inserted {
                out.append(ClauseBracket(type: ctype, shortLabel: slbl, label: lbl, surface: surf, explanation: expl))
            }
        }
        let endSet: Set<String> = [".", "!", "?", ";"]
        var clauses: [[UniversalToken]] = [[]]
        for t in tokens {
            if t.kind == "punct" && endSet.contains(t.raw) {
                if !clauses[clauses.count - 1].isEmpty { clauses.append([]) }
            } else if t.kind == "word" {
                clauses[clauses.count - 1].append(t)
            }
        }
        for cl in clauses where cl.count >= 2 {
            detectClauseV2AndNeg(cl, addCon: addCon)
        }
        for t in wToks {
            let p = t.primary
            let low = foldDa(t.raw)
            if modalParticlesDa.contains(low) {
                addCon(
                    "modal_particle", "part. \(low)", "Modal particle (\(low))", t.raw,
                    "Unstressed Danish modal particles soften tone and encode shared knowledge or politeness."
                )
            }
            if p?.features["voice"] == "pass" {
                addCon(
                    "s_passive", "-s passiv", "Synthetic -s passive", t.raw,
                    "Danish -s passive marks general rules, schedules, and passives after modal verbs."
                )
            }
            if p?.features["compound"] == "yes" {
                addCon(
                    "compound_noun", "compound", "Danish compound noun", t.raw,
                    "Final component of a Danish compound sets the core meaning, en/et gender, and plural."
                )
            }
        }
        return out
    }

    private static func detectClauseV2AndNeg(
        _ cl: [UniversalToken],
        addCon: (String, String, String, String, String) -> Void
    ) {
        if cl[0].primary?.pos != "pron" && !subjPronsDa.contains(cl[0].raw.lowercased()) {
            let hi = min(cl.count - 1, 4)
            if hi > 1 {
                for k in 1..<hi {
                    let pk = cl[k].primary
                    let nextTok = cl[k + 1]
                    let isSubj =
                        subjPronsDa.contains(nextTok.raw.lowercased())
                        || (nextTok.raw == "I" && nextTok.primary?.pos == "pron")
                    if (pk?.pos == "verb" || pk?.pos == "aux") && pk?.features["form"] != "ptcp" && isSubj {
                        addCon(
                            "v2_inversion", "V2 order", "V2 main-clause verb-second inversion",
                            "\(cl[0].raw) … \(cl[k].raw) \(nextTok.raw)",
                            "Fronting a time/place/topic phrase keeps the conjugated verb in slot 2 and inverts the subject behind it."
                        )
                        break
                    }
                }
            }
        }
        for k in 0..<(cl.count - 1) {
            let nextPos = cl[k + 1].primary?.pos
            if cl[k].raw.lowercased() == "ikke" && (nextPos == "verb" || nextPos == "aux") {
                addCon(
                    "subordinate_neg_order", "sub ikke+V", "Subordinate clause order (ikke before verb!)",
                    "\(cl[k].raw) \(cl[k + 1].raw)",
                    "Inside Danish subordinate clauses (at, fordi, hvis, som), ikke jumps IN FRONT of the finite verb."
                )
            }
        }
    }
}
