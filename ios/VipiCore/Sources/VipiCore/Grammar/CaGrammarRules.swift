import Foundation

/// Static Catalan (`ca`) linguistic tables, elision/enclitic regexes, UniMorph feature decoders,
/// and clause-level syntax detector (`vaig + inf`, `pronoms febles`, `l·l` geminated L).
enum CaGrammarRules {
    struct ContrSpec: Sendable {
        let p1: String
        let p2: String
        let gloss: String
        let cardId: String
        let features: [String: String]
    }

    struct VaigSpec: Sendable {
        let subpos: String
        let features: [String: String]
    }

    struct AuxSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let subpos: String
    }

    struct CliticSpec: Sendable {
        let lemma: String
        let gloss: String
        let cardId: String
    }

    struct ClosedSpec: Sendable {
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

    static let rawChunkRegexCa = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÀ-ÖØ-öø-ÿ·ŀĿ0-9]++(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿ·ŀĿ0-9]++)*+['’]?|[.,!?;:()\[\]"“”«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–…]+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÀ-ÖØ-öø-ÿ·ŀĿ]"#)
    static let elisionPrefixCaRegex = try! NSRegularExpression(
        pattern: #"^([ldmtsn])['’](?=[A-Za-zÀ-ÖØ-öø-ÿ·ŀĿ])"#, options: [.caseInsensitive]
    )
    static let procliticPairCaRegex = try! NSRegularExpression(
        pattern: #"^(me|te|se|ne)(['’](?:n|l|ls|m|t|s))$"#, options: [.caseInsensitive]
    )
    static let encliticTailCaRegex = try! NSRegularExpression(
        pattern:
            #"^([A-Za-zÀ-ÖØ-öø-ÿ·ŀĿ]{2,})((?:-(?:me|te|se|nos|vos|us|lo|la|los|les|li|ho|ne|hi|m|t|s|l|n|ns)|['’](?:m|t|s|l|n|ls|ns))+(?:['’](?:ho|hi|n|l|ls|m|t|s))?)$"#,
        options: [.caseInsensitive]
    )

    static let contrCa: [String: ContrSpec] = [
        "al": ContrSpec(
            p1: "a", p2: "el", gloss: "to/at the (m.sg.)", cardId: "ca:contr:prep_art",
            features: ["gen": "m", "num": "sg"]),
        "als": ContrSpec(
            p1: "a", p2: "els", gloss: "to/at the (m.pl.)", cardId: "ca:contr:prep_art",
            features: ["gen": "m", "num": "pl"]),
        "del": ContrSpec(
            p1: "de", p2: "el", gloss: "of/from the (m.sg.)", cardId: "ca:contr:prep_art",
            features: ["gen": "m", "num": "sg"]),
        "dels": ContrSpec(
            p1: "de", p2: "els", gloss: "of/from the (m.pl.)", cardId: "ca:contr:prep_art",
            features: ["gen": "m", "num": "pl"]),
        "pel": ContrSpec(
            p1: "per", p2: "el", gloss: "by/through the (m.sg.)", cardId: "ca:contr:prep_art",
            features: ["gen": "m", "num": "sg"]),
        "pels": ContrSpec(
            p1: "per", p2: "els", gloss: "by/through the (m.pl.)", cardId: "ca:contr:prep_art",
            features: ["gen": "m", "num": "pl"]),
        "cal": ContrSpec(
            p1: "ca", p2: "el", gloss: "at [someone’s] place / is needed", cardId: "ca:contr:prep_art",
            features: ["gen": "m", "num": "sg"]),
        "cals": ContrSpec(
            p1: "ca", p2: "els", gloss: "at [their] place", cardId: "ca:contr:prep_art",
            features: ["gen": "m", "num": "pl"])
    ]

    static let vaigAuxCa: [String: VaigSpec] = [
        "vaig": VaigSpec(subpos: "1sg past aux (or go)", features: ["per": "1", "num": "sg", "tense": "past"]),
        "vas": VaigSpec(subpos: "2sg past aux (or go)", features: ["per": "2", "num": "sg", "tense": "past"]),
        "va": VaigSpec(subpos: "3sg past aux (or goes)", features: ["per": "3", "num": "sg", "tense": "past"]),
        "vam": VaigSpec(subpos: "1pl past aux", features: ["per": "1", "num": "pl", "tense": "past"]),
        "vàrem": VaigSpec(subpos: "1pl past aux", features: ["per": "1", "num": "pl", "tense": "past"]),
        "vau": VaigSpec(subpos: "2pl past aux", features: ["per": "2", "num": "pl", "tense": "past"]),
        "vàreu": VaigSpec(subpos: "2pl past aux", features: ["per": "2", "num": "pl", "tense": "past"]),
        "van": VaigSpec(subpos: "3pl past aux (or go)", features: ["per": "3", "num": "pl", "tense": "past"])
    ]

    static let serEstarHaverCa: [String: AuxSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            soc|aux|ser|am|per=1,num=sg,tense=pres|1sg pres
            sóc|aux|ser|am|per=1,num=sg,tense=pres|1sg pres
            ets|aux|ser|are (2sg)|per=2,num=sg,tense=pres|2sg pres
            és|aux|ser|is|per=3,num=sg,tense=pres|3sg pres
            som|aux|ser|are (1pl)|per=1,num=pl,tense=pres|1pl pres
            sou|aux|ser|are (2pl)|per=2,num=pl,tense=pres|2pl pres
            són|aux|ser|are (3pl)|per=3,num=pl,tense=pres|3pl pres
            era|aux|ser|was (impf.)|num=sg,tense=impf|1/3sg impf
            eren|aux|ser|were (impf.)|per=3,num=pl,tense=impf|3pl impf
            serà|aux|ser|will be|per=3,num=sg,tense=fut|3sg fut
            sigui|aux|ser|be (subj.)|num=sg,mood=subj|1/3sg subj
            estat|aux|estar|been|form=ptcp|past participle
            estic|aux|estar|am (state)|per=1,num=sg,tense=pres|1sg pres
            estàs|aux|estar|are (state)|per=2,num=sg,tense=pres|2sg pres
            està|aux|estar|is (state)|per=3,num=sg,tense=pres|3sg pres
            estem|aux|estar|are (1pl state)|per=1,num=pl,tense=pres|1pl pres
            estan|aux|estar|are (3pl state)|per=3,num=pl,tense=pres|3pl pres
            estava|aux|estar|was (state)|num=sg,tense=impf|1/3sg impf
            he|aux|haver|have (1sg aux)|per=1,num=sg,tense=pres|1sg aux
            has|aux|haver|have (2sg aux)|per=2,num=sg,tense=pres|2sg aux
            ha|aux|haver|has / there is|per=3,num=sg,tense=pres|3sg aux
            hem|aux|haver|have (1pl aux)|per=1,num=pl,tense=pres|1pl aux
            heu|aux|haver|have (2pl aux)|per=2,num=pl,tense=pres|2pl aux
            han|aux|haver|have (3pl aux)|per=3,num=pl,tense=pres|3pl aux
            havia|aux|haver|had (impf. aux)|num=sg,tense=impf|1/3sg impf
            havien|aux|haver|had (3pl aux)|per=3,num=pl,tense=impf|3pl impf
            hagi|aux|haver|have (subj.)|num=sg,mood=subj|1/3sg subj
            faig|verb|fer|I do / make|per=1,num=sg,tense=pres|1sg pres
            fas|verb|fer|you do / make|per=2,num=sg,tense=pres|2sg pres
            fa|verb|fer|does / makes / ago|per=3,num=sg,tense=pres|3sg pres
            fem|verb|fer|we do / make|per=1,num=pl,tense=pres|1pl pres
            feu|verb|fer|you do / make (pl)|per=2,num=pl,tense=pres|2pl pres
            fan|verb|fer|they do / make|per=3,num=pl,tense=pres|3pl pres
            fet|verb|fer|done / made|form=ptcp|past participle
            millor|adj|millor|better / best|deg=comp|comp
            pitjor|adj|pitjor|worse / worst|deg=comp|comp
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

    static let cliticGlossCa: [String: CliticSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            em|jo|me / to me|ca:clitic:pronoms_febles
            me|jo|me / to me|ca:clitic:pronoms_febles
            m|jo|me / to me|ca:clitic:pronoms_febles
            et|tu|you / to you|ca:clitic:pronoms_febles
            te|tu|you / to you|ca:clitic:pronoms_febles
            t|tu|you / to you|ca:clitic:pronoms_febles
            es|ell|oneself (refl.)|ca:clitic:pronoms_febles
            se|ell|oneself (refl.)|ca:clitic:pronoms_febles
            s|ell|oneself (refl.)|ca:clitic:pronoms_febles
            ens|jo|us / to us|ca:clitic:pronoms_febles
            nos|jo|us / to us|ca:clitic:pronoms_febles
            ns|jo|us / to us|ca:clitic:pronoms_febles
            us|tu|you (pl.) / to you|ca:clitic:pronoms_febles
            vos|tu|you (pl.)|ca:clitic:pronoms_febles
            li|ell|to him / her|ca:clitic:pronoms_febles
            lo|ell|him / it (m.)|ca:clitic:pronoms_febles
            la|ell|her / it (f.)|ca:clitic:pronoms_febles
            los|ell|them (m.)|ca:clitic:pronoms_febles
            les|ell|them (f.)|ca:clitic:pronoms_febles
            ls|ell|them (m.)|ca:clitic:pronoms_febles
            l|ell|him / her / it|ca:clitic:pronoms_febles
            ho|ho|it (neuter clause)|ca:clitic:ho
            en|en|some / of it / from there|ca:clitic:en
            ne|en|some / of it|ca:clitic:en
            n|en|some / of it|ca:clitic:en
            hi|hi|there / to it|ca:clitic:hi
            """
        ).map { ($0[0], CliticSpec(lemma: $0[1], gloss: $0[2], cardId: $0[3])) }
    )

    static let closedExactCa: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            de|prep|de|of / from|
            a|prep|a|to / at / in|
            amb|prep|amb|with|
            per|prep|per|by / through / for|
            sense|prep|sense|without|
            entre|prep|entre|between / among|
            sobre|prep|sobre|on / about|
            sota|prep|sota|under|
            fins|prep|fins|until / even|
            des|prep|des|since / from|
            cap|det|cap|no / any / towards|
            contra|prep|contra|against|
            segons|prep|segons|according to|
            durant|prep|durant|during|
            mentre|conj_sub|mentre|while|
            quan|conj_sub|quan|when|
            perquè|conj_sub|perquè|because / so that|
            si|conj_sub|si|if|
            encara|adv|encara|still / yet|
            doncs|conj|doncs|so / well then|coll
            i|conj|i|and|
            o|conj|o|or|
            però|conj|però|but|
            ni|conj|ni|neither / nor|
            com|conj_sub|com|how / as / like|
            un|det|un|a / one (m.)|m
            una|det|un|a / one (f.)|f
            uns|det|un|some (m.)|m.pl
            unes|det|un|some (f.)|f.pl
            aquest|det|aquest|this (m.)|m
            aquesta|det|aquest|this (f.)|f
            aquests|det|aquest|these (m.)|m.pl
            aquestes|det|aquest|these (f.)|f.pl
            aquell|det|aquell|that (m.)|m
            aquella|det|aquell|that (f.)|f
            meu|det|meu|my (m.)|m
            meva|det|meu|my (f.)|f
            teu|det|teu|your (m.)|m
            teva|det|teu|your (f.)|f
            seu|det|seu|his/her/their (m.)|m
            seva|det|seu|his/her/their (f.)|f
            seus|det|seu|his/her/their (m.pl)|m.pl
            seves|det|seu|his/her/their (f.pl)|f.pl
            nostre|det|nostre|our|
            nostra|det|nostre|our (f.)|f
            vostre|det|vostre|your (pl)|
            tot|det|tot|all / everything|
            tota|det|tot|all / whole (f.)|f
            tots|det|tot|all (m.pl)|m.pl
            totes|det|tot|all (f.pl)|f.pl
            tothom|pron|tothom|everyone|
            cada|det|cada|each / every|
            altre|det|altre|other (m.)|m
            altra|det|altre|other (f.)|f
            altres|det|altre|other (pl.)|pl
            jo|pron|jo|I|1sg
            tu|pron|tu|you|2sg
            ell|pron|ell|he / it|3sg m
            ella|pron|ell|she / it|3sg f
            ells|pron|ell|they (m.)|3pl m
            elles|pron|ell|they (f.)|3pl f
            nosaltres|pron|jo|we / us|1pl
            vosaltres|pron|tu|you all|2pl
            vostè|pron|vostè|you (formal)|formal
            vós|pron|vós|you (polite)|formal
            em|pron|jo|me / to me|clitic
            et|pron|tu|you / to you|clitic
            es|pron|ell|oneself (refl.)|clitic
            ens|pron|jo|us / to us|clitic
            us|pron|tu|you (pl.) / to you|clitic
            li|pron|ell|to him/her|clitic
            ho|pron|ho|it (neuter)|clitic
            hi|pron|hi|there / to it|clitic
            qui|pron|qui|who|rel/interrog
            què|pron|què|what|interrog
            això|pron|això|this / that|dem
            allò|pron|allò|that (over there)|dem
            res|pron|res|nothing / anything|neg
            ningú|pron|ningú|nobody|neg
            no|adv|no|not / no|neg
            sí|adv|sí|yes|
            ja|adv|ja|already / right now|
            molt|adv|molt|very / much|
            molta|det|molt|much / a lot (f.)|f
            molts|det|molt|many (m.)|m.pl
            moltes|det|molt|many (f.)|f.pl
            més|adv|més|more / most|
            menys|adv|menys|less|
            bé|adv|bé|well / fine|
            també|adv|també|also / too|
            només|adv|només|only|
            sempre|adv|sempre|always|
            mai|adv|mai|never / ever|neg
            avui|adv|avui|today|
            ahir|adv|ahir|yesterday|
            demà|adv|demà|tomorrow|
            ara|adv|ara|now|
            aquí|adv|aquí|here|
            allà|adv|allà|there|
            on|adv|on|where|
            aviat|adv|aviat|soon / early|
            gaire|adv|gaire|much (neg/Q)|
            força|adv|força|quite / plenty|
            massa|adv|massa|too much|
            gens|adv|gens|not at all|
            dos|num|dos|two (m.)|m
            dues|num|dos|two (f.)|f
            tres|num|tres|three|
            quatre|num|quatre|four|
            cinc|num|cinc|five|
            deu|num|deu|ten / must|
            vint-i-cinc|num|vint-i-cinc|twenty-five|
            oi|intj|oi|right? / isn’t it?|coll
            apa|intj|apa|come on! / off we go!|coll
            vale|intj|vale|okay / got it (chat)|coll
            genial|adj|genial|awesome / great|coll
            merci|intj|merci|thanks! (chat)|coll
            vinga|intj|vinga|come on! / let’s go!|coll
            ostres|intj|ostres|whoa! / gosh!|coll
            guai|adj|guai|cool / awesome (slang)|slang
            adéu|intj|adéu|goodbye!|coll
            sisplau|intj|si us plau|please (chat)|chat
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0.count > 4 ? $0[4] : "")) }
    )

    static func foldCa(_ s: String) -> String {
        let t = s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "l·l", with: "ll")
            .replacingOccurrences(of: "ŀl", with: "ll")
            .replacingOccurrences(of: "·", with: "")
        return V2GrammarPackHelper.stripNonSpacingMarks(t)
    }

    static func humanCaFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("NFIN") {
            return FeatsResult(features: ["form": "inf"], cardIds: ["ca:form:NFIN"], label: "infinitive")
        }
        if parts.contains("V.CVB") {
            return FeatsResult(features: ["form": "gerund"], cardIds: ["ca:form:GER"], label: "gerund")
        }
        if parts.contains("V.PTCP") {
            f["form"] = "ptcp"
            if parts.contains("FEM") { f["gen"] = "f" } else if parts.contains("MASC") { f["gen"] = "m" }
            if parts.contains("PL") { f["num"] = "pl" }
            return FeatsResult(features: f, cardIds: ["ca:form:PTCP"], label: "past participle")
        }
        applyCaMoodTenseAgr(parts: parts, f: &f, cards: &cards)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [perNum, f["gen"] ?? "", f["tense"] ?? "", f["mood"] ?? ""]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyCaMoodTenseAgr(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("ca:mood:SBJV")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("ca:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("ca:mood:COND")
        }
        if parts.contains("PST") && parts.contains("IPFV") {
            f["tense"] = "impf"
            cards.append("ca:tense:IPFV")
        } else if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("ca:tense:PERIPH_PST")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("ca:tense:FUT")
        } else if parts.contains("PRS") && !["subj", "imp", "cond"].contains(f["mood"] ?? "") {
            f["tense"] = "pres"
            cards.append("ca:tense:PRS")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("FEM") { f["gen"] = "f" } else if parts.contains("MASC") { f["gen"] = "m" }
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
            let low = t.raw.lowercased().replacingOccurrences(of: "’", with: "'")
            if p?.pos == "aux" && p?.lemma == "anar" && idx + 1 < wToks.count {
                addCon(
                    "periphrastic_past", "vaig + inf", "Periphrastic PAST tense (vaig + infinitive = preterite!)",
                    "\(t.raw) \(wToks[idx + 1].raw)",
                    "In Catalan, vaig/vas/va/vam/vau/van + infinitive is the everyday completed PAST tense — NEVER future!"
                )
            }
            if p?.features["clitic"] == "enclitic" {
                addCon(
                    "enclitic_pronoms_febles", "pron. febles", "Enclitic pronoms febles combo", t.raw,
                    "Catalan attaches weak pronouns after imperatives, infinitives, and gerunds with hyphens or apostrophes."
                )
            }
            if idx + 1 < wToks.count && p?.pos == "pron" && wToks[idx + 1].primary?.pos == "pron" {
                let nextLow = wToks[idx + 1].raw.lowercased().replacingOccurrences(of: "’", with: "'")
                if low.hasSuffix("'") || nextLow.hasPrefix("'") || ["ho", "hi", "en"].contains(nextLow) {
                    addCon(
                        "clitic_combo", "m’ho / l’hi", "Combined pronoms febles cluster",
                        "\(t.raw)\(wToks[idx + 1].raw)",
                        "Two Catalan weak pronouns fused tightly before the verb (e.g. m’ho, l’hi, te’n, n’hi)."
                    )
                }
            }
            if low.contains("l·l") || low.contains("ŀl") {
                addCon(
                    "geminated_l", "l·l", "Geminated L (ela geminada)", t.raw,
                    "The interpunct l·l marks a double [ll] sound, distinct from palatal ll."
                )
            }
        }
        return out
    }
}
