import Foundation

/// Static Norwegian Bokmål (`nb` / `no`) linguistic tables, double-definiteness / V2 /
/// subordinate-`ikke` syntax detector, and UniMorph feature decoders.
enum NbGrammarRules {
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

    static let tokenRegexNb = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÆØÅæøåÉé0-9]++(?:[-'’][A-Za-zÆØÅæøåÉé0-9]++)*+|[.,!?;:()\[\]"“”„‚«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„‚«»—–…]+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÆØÅæøåÉé]"#)

    static let modalParticlesNb: Set<String> = ["jo", "vel", "nok", "bare", "liksom", "altså"]
    private static let subjPronsNb: Set<String> = ["jeg", "du", "han", "hun", "vi", "dere", "de", "det", "man"]

    static let auxFormsNb: [String: AuxSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            er|aux|være|am / is / are|tense=pres|pres
            var|aux|være|was / were|tense=past|past
            vært|aux|være|been|form=ptcp|past participle
            være|aux|være|to be|form=inf|infinitive
            har|aux|ha|have / has|tense=pres|pres
            hadde|aux|ha|had|tense=past|past
            hatt|aux|ha|had (ptcp.)|form=ptcp|past participle
            ha|aux|ha|to have|form=inf|infinitive
            blir|aux|bli|becomes / is (pass.)|tense=pres|pres
            ble|aux|bli|became / was (pass.)|tense=past|past
            blei|aux|bli|became (spoken)|tense=past|past
            blitt|aux|bli|become / been (pass.)|form=ptcp|past participle
            bli|aux|bli|to become / be (pass.)|form=inf|infinitive
            kan|aux|kunne|can / know|tense=pres|modal pres
            kunne|aux|kunne|could / to be able|tense=past|modal past/inf
            vil|aux|ville|want to / will|tense=pres|modal pres
            ville|aux|ville|wanted / would|tense=past|modal past/inf
            skal|aux|skulle|shall / must / going to|tense=pres|modal pres
            skulle|aux|skulle|should / had to|tense=past|modal past/inf
            må|aux|måtte|must / have to|tense=pres|modal pres
            måtte|aux|måtte|had to|tense=past|modal past/inf
            bør|aux|burde|ought to / should|tense=pres|modal pres
            burde|aux|burde|ought to / should|tense=past|modal past/inf
            får|verb|få|gets / receives|tense=pres|pres
            fikk|verb|få|got / received|tense=past|past
            fått|verb|få|gotten|form=ptcp|past participle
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

    static let closedExactNb: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            i|prep|i|in / into|
            på|prep|på|on / at|
            til|prep|til|to / for / until|
            fra|prep|fra|from|
            med|prep|med|with|
            av|prep|av|of / by / off|
            for|prep|for|for / too / before|
            om|prep|om|about / in [time] / if|
            over|prep|over|over / above / across|
            under|prep|under|under / during|
            etter|prep|etter|after|
            før|prep|før|before|
            ved|prep|ved|by / at|
            mot|prep|mot|toward / against|
            mellom|prep|mellom|between|
            uten|prep|uten|without|
            gjennom|prep|gjennom|through|
            hos|prep|hos|at [someone’s] place|
            blant|prep|blant|among|
            nær|prep|nær|near / close to|
            ifra|prep|ifra|from / out|
            kontra|prep|kontra|versus / against|
            og|conj|og|and|
            men|conj|men|but|
            eller|conj|eller|or|
            samt|conj|samt|as well as|
            at|conj_sub|at|that|
            som|conj_sub|som|who / which / as|
            fordi|conj_sub|fordi|because|
            hvis|conj_sub|hvis|if|
            når|conj_sub|når|when / whenever|
            da|conj_sub|da|when (past) / then|
            selv|adv|selv|self / even|
            mens|conj_sub|mens|while|
            innen|prep|innen|within / before|
            siden|conj_sub|siden|since|
            enn|conj_sub|enn|than|
            å|part|å|to (infinitive)|inf
            ikke|part|ikke|not|neg
            en|det|en|a / one (m.)|en
            ei|det|en|a / one (f.)|ei
            et|det|en|a / one (n.)|et
            den|det|den|the / that / it (m/f)|en
            det|pron|den|it / that / the (n.)|et
            de|det|den|the / they / those|pl
            denne|det|denne|this (m/f)|en
            dette|det|denne|this (n.)|et
            disse|det|denne|these|pl
            min|det|min|my (m.)|en
            mi|det|min|my (f.)|ei
            mitt|det|min|my (n.)|et
            mine|det|min|my (pl.)|pl
            din|det|din|your (m.)|en
            di|det|din|your (f.)|ei
            ditt|det|din|your (n.)|et
            dine|det|din|your (pl.)|pl
            sin|det|sin|one’s own (m.)|refl
            si|det|sin|one’s own (f.)|refl
            sitt|det|sin|one’s own (n.)|refl
            sine|det|sin|one’s own (pl.)|refl
            hans|det|hans|his|poss
            hennes|det|hennes|her|poss
            vår|det|vår|our (m/f)|poss
            vårt|det|vår|our (n.)|poss
            våre|det|vår|our (pl.)|poss
            deres|det|deres|their / your (pl.)|poss
            alle|det|all|all / everyone|pl
            alt|pron|alt|everything / all|et
            mange|adj|mange|many|pl
            flere|adj|mange|more / several|comp
            noen|det|noen|some / anyone|
            noe|pron|noe|something / anything|et
            ingen|det|ingen|no / nobody|neg
            ingenting|pron|ingenting|nothing|neg
            hver|det|hver|each / every|
            annen|det|annen|other / second|en
            annet|det|annen|other (n.)|et
            andre|det|annen|others / other (pl.)|pl
            samme|det|samme|same|
            egen|det|egen|own|
            jeg|pron|jeg|I|1sg
            meg|pron|jeg|me|1sg obj
            du|pron|du|you|2sg
            deg|pron|du|you (obj.)|2sg obj
            han|pron|han|he|3sg m
            ham|pron|han|him|3sg obj
            hun|pron|hun|she|3sg f
            henne|pron|hun|her|3sg obj
            vi|pron|vi|we|1pl
            oss|pron|vi|us|1pl obj
            dere|pron|dere|you all (2pl)|2pl
            dem|pron|de|them|3pl obj
            seg|pron|seg|oneself (refl.)|refl
            man|pron|man|one / people|indef
            hva|pron|hva|what|wh
            hvem|pron|hvem|who|wh
            hvilken|det|hvilken|which|wh
            hvor|adv|hvor|where / how|wh
            hvordan|adv|hvordan|how|wh
            hvorfor|adv|hvorfor|why|wh
            også|adv|også|also / too|
            så|adv|så|so / then / saw|
            nå|adv|nå|now|
            her|adv|her|here|
            der|adv|der|there|
            veldig|adv|veldig|very|
            mye|adj|mye|much / a lot|
            mer|adj|mye|more|comp
            mest|adj|mye|most|sprl
            litt|adj|litt|a little|
            bra|adj|bra|good / well|
            godt|adj|god|well / good (n.)|
            helt|adj|hel|completely / quite|
            bare|adv|bare|just / only|modal
            gjerne|adv|gjerne|gladly / would like|
            likevel|adv|likevel|anyway / still|
            allerede|adv|allerede|already|
            fortsatt|adv|fortsatt|still|
            ofte|adj|ofte|often|
            alltid|adv|alltid|always|
            aldri|adv|aldri|never|neg
            hjem|adv|hjem|home (direction)|
            hjemme|adv|hjemme|at home (static)|
            ut|adv|ut|out (direction)|
            ute|adv|ute|outside (static)|
            inn|adv|inn|in (direction)|
            inne|adv|inne|inside (static)|
            opp|adv|opp|up (direction)|
            oppe|adv|oppe|up (static)|
            ned|adv|ned|down (direction)|
            nede|adv|nede|down (static)|
            lenger|adj|lenge|longer / further|comp
            svært|adj|svær|very / greatly|
            bedre|adj|god|better|comp
            best|adj|god|best|sprl
            sikkert|adj|sikker|surely / probably|
            jo|adv|jo|as you know / yes!|modal
            vel|adv|vel|probably / right?|modal
            nok|adv|nok|probably / enough|modal
            altså|adv|altså|really / I mean|modal
            liksom|adv|liksom|like / sort of|modal
            skikkelig|adj|skikkelig|really / properly|coll
            greit|adj|grei|okay / fine / fair|coll
            kult|adj|kul|cool! / awesome!|coll
            koselig|adj|koselig|cozy / lovely|coll
            joda|intj|joda|yeah sure!|coll
            neida|intj|neida|no worries / nah|coll
            hei|intj|hei|hi!|coll
            ja|intj|ja|yes|
            nei|intj|nei|no|
            takk|noun|takk|thanks|
            mvh|intj|med vennlig hilsen|kind regards (chat)|chat
            to|num|to|two|
            tre|num|tre|three|
            fire|num|fire|four|
            fem|num|fem|five|
            seks|num|seks|six|
            syv|num|syv|seven|
            sju|num|sju|seven|
            åtte|num|åtte|eight|
            ni|num|ni|nine|
            ti|num|ti|ten|
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0.count > 4 ? $0[4] : "")) }
    )

    static let morphRulesNb: [MorphRule] = [
        MorphRule(
            suffix: "ene", reps: ["", "e"], wantPos: ["noun"], subpos: "def pl", cardId: "nb:art:def_pl",
            features: ["def": "def", "num": "pl"]),
        MorphRule(
            suffix: "en", reps: ["", "e"], wantPos: ["noun"], subpos: "def m", cardId: "nb:art:def_en",
            features: ["def": "def", "gen": "en", "num": "sg"]),
        MorphRule(
            suffix: "et", reps: ["", "e"], wantPos: ["noun", "verb"], subpos: "def n / past", cardId: "nb:art:def_et",
            features: ["def": "def", "gen": "et", "num": "sg"]),
        MorphRule(
            suffix: "a", reps: ["", "e"], wantPos: ["noun"], subpos: "def f (-a)", cardId: "nb:art:def_a",
            features: ["def": "def", "gen": "ei", "num": "sg"]),
        MorphRule(
            suffix: "te", reps: ["e", ""], wantPos: ["verb"], subpos: "past", cardId: "nb:tense:PST",
            features: ["tense": "past"]),
        MorphRule(
            suffix: "de", reps: ["e", ""], wantPos: ["verb"], subpos: "past", cardId: "nb:tense:PST",
            features: ["tense": "past"]),
        MorphRule(
            suffix: "r", reps: [""], wantPos: ["verb"], subpos: "pres", cardId: "nb:tense:PRS",
            features: ["tense": "pres"]),
        MorphRule(
            suffix: "er", reps: ["", "e"], wantPos: ["noun", "verb"], subpos: "pl / pres", cardId: "nb:pos:noun",
            features: ["num": "pl"]),
        MorphRule(
            suffix: "e", reps: [""], wantPos: ["adj", "noun"], subpos: "pl / def adj", cardId: "nb:pos:adj",
            features: ["num": "pl"]),
        MorphRule(
            suffix: "t", reps: [""], wantPos: ["adj"], subpos: "neuter adj", cardId: "nb:pos:adj",
            features: ["gen": "et"])
    ]

    static func foldNb(_ s: String) -> String {
        s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "’", with: "'")
    }

    static func foldNbPhrase(_ s: String) -> String {
        foldNb(s).replacingOccurrences(of: "æ", with: "ae")
            .replacingOccurrences(of: "ø", with: "o")
            .replacingOccurrences(of: "å", with: "a")
    }

    static func humanNbFeats(_ feats: String, surf: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("PASS") {
            f["voice"] = "pass"
            cards.append("nb:voice:s_pass")
        }
        if parts.contains("NFIN") {
            cards.append("nb:form:NFIN")
            f["form"] = "inf"
            return FeatsResult(features: f, cardIds: cards, label: "infinitive")
        }
        if parts.contains("V.PTCP") {
            cards.append("nb:form:PTCP")
            f["form"] = "ptcp"
            return FeatsResult(features: f, cardIds: cards, label: "participle")
        }
        applyNbDefTenseAgr(parts: parts, surf: surf, f: &f, cards: &cards)
        let lbl = [
            f["def"] ?? "", f["case"] ?? "", f["gen"] ?? "", f["num"] ?? "",
            f["tense"] ?? "", f["voice"] ?? "", f["mood"] ?? ""
        ].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyNbDefTenseAgr(
        parts: Set<String>, surf: String, f: inout [String: String], cards: inout [String]
    ) {
        let surfLow = surf.lowercased()
        if parts.contains("DEF") {
            f["def"] = "def"
            if parts.contains("PL") {
                cards.append("nb:art:def_pl")
            } else if surfLow.hasSuffix("a") && parts.contains("FEM") {
                cards.append("nb:art:def_a")
            } else if parts.contains("NEUT") || surfLow.hasSuffix("et") || surfLow.hasSuffix("t") {
                cards.append("nb:art:def_et")
            } else {
                cards.append("nb:art:def_en")
            }
        }
        if parts.contains("GEN") {
            f["case"] = "gen"
            cards.append("nb:case:GEN_S")
        }
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("nb:mood:IMP")
        } else if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("nb:tense:PST")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("nb:tense:PRS")
        }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("NEUT") {
            f["gen"] = "et"
        } else if parts.contains("FEM") {
            f["gen"] = "ei"
        } else if parts.contains("MASC") {
            f["gen"] = "en"
        }
    }

    static func detectConstructions(tokens: [UniversalToken], wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        var seen = Set<String>()
        func addCon(_ ctype: String, _ slbl: String, _ lbl: String, _ surf: String, _ expl: String) {
            if seen.insert(ctype).inserted {
                out.append(ClauseBracket(type: ctype, shortLabel: slbl, label: lbl, surface: surf, explanation: expl))
            }
        }
        if wToks.count >= 3 {
            let frontArts: Set<String> = ["den", "det", "de"]
            for idx in 0..<(wToks.count - 2) {
                let w0 = foldNb(wToks[idx].raw)
                let p1 = wToks[idx + 1].primary
                let p2 = wToks[idx + 2].primary
                if frontArts.contains(w0) && p1?.pos == "adj" && p2?.pos == "noun" && p2?.features["def"] == "def" {
                    addCon(
                        "double_definiteness", "double def.", "Norwegian double definiteness (det + adj + noun-et)",
                        "\(wToks[idx].raw) \(wToks[idx + 1].raw) \(wToks[idx + 2].raw)",
                        "Unlike Danish (*det store hus*), Norwegian marks definiteness TWICE: front determiner + suffixed definite noun!"
                    )
                }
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
            let low = foldNb(t.raw)
            if modalParticlesNb.contains(low) {
                addCon(
                    "modal_particle", "part. \(low)", "Modal particle (\(low))", t.raw,
                    "Unstressed Norwegian modal particles add warmth, collaboration, and spoken nuance."
                )
            }
            if p?.features["voice"] == "pass" {
                addCon(
                    "s_passive", "-s passiv", "Synthetic -s passive", t.raw,
                    "Norwegian -s passive marks general rules, present states, and passives after modals."
                )
            }
            if p?.features["compound"] == "yes" {
                addCon(
                    "compound_noun", "compound", "Norwegian compound noun", t.raw,
                    "Final element of a Norwegian compound sets the gender and inflection."
                )
            }
        }
        return out
    }

    private static func detectClauseV2AndNeg(
        _ cl: [UniversalToken],
        addCon: (String, String, String, String, String) -> Void
    ) {
        if cl[0].primary?.pos != "pron" && !subjPronsNb.contains(cl[0].raw.lowercased()) {
            let hi = min(cl.count - 1, 4)
            if hi > 1 {
                for k in 1..<hi {
                    let pk = cl[k].primary
                    if (pk?.pos == "verb" || pk?.pos == "aux") && pk?.features["form"] != "ptcp"
                        && subjPronsNb.contains(cl[k + 1].raw.lowercased())
                    {
                        addCon(
                            "v2_inversion", "V2 order", "V2 main-clause verb-second inversion",
                            "\(cl[0].raw) … \(cl[k].raw) \(cl[k + 1].raw)",
                            "Fronting a time/place/topic phrase keeps the finite verb in slot 2 and inverts the subject behind it."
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
                    "Inside Norwegian subordinate clauses (at, fordi, hvis, som), ikke sits IN FRONT of the finite verb."
                )
            }
        }
    }
}
