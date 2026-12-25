import Foundation

/// Deterministic Esperanto (`eo`) 45-cell correlatives matrix (`tabelvortoj`), POS endings, 6
/// participles, derivational affixes, x-system normalization, and construction detectors.
enum EoGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct CorrSpec: Sendable {
        let pos: String
        let gloss: String
        let prefixPart: String
        let endingPart: String
    }

    struct AffixRule: Sendable {
        let form: String
        let gloss: String
        let cardId: String
    }

    struct ParticipleRule: Sendable {
        let tag: String
        let tense: String
        let voice: String
        let label: String
    }

    static let tokenRegexEo = try! NSRegularExpression(
        pattern:
            #"[A-Za-zĈĜĤĴŜŬĉĝĥĵŝŭ]++(?:-[A-Za-zĈĜĤĴŜŬĉĝĥĵŝŭ]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zĈĜĤĴŜŬĉĝĥĵŝŭ]"#)

    static let eoCorrPrefixes: [String: (role: String, meaning: String)] = [
        "ki": ("interrog./rel.", "what/which"),
        "ti": ("demonstrative", "that"),
        "i": ("indefinite", "some"),
        "ĉi": ("universal", "every/all"),
        "neni": ("negative", "no/none")
    ]

    static let eoCorrEndings: [String: (pos: String, role: String)] = [
        "u": ("det", "person / individual"),
        "o": ("pron", "thing"),
        "a": ("adj", "kind / quality"),
        "e": ("adv", "place"),
        "el": ("adv", "manner / way"),
        "al": ("adv", "reason"),
        "am": ("adv", "time"),
        "om": ("adv", "quantity"),
        "es": ("pron", "possessor")
    ]

    static let eoCorrelatives: [String: CorrSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            kiu|pron|who / which|ki|u
            tiu|det|that (one)|ti|u
            iu|pron|someone / some|i|u
            ĉiu|det|every / everyone|ĉi|u
            neniu|pron|no one / no|neni|u
            kio|pron|what (thing)|ki|o
            tio|pron|that (thing)|ti|o
            io|pron|something|i|o
            ĉio|pron|everything|ĉi|o
            nenio|pron|nothing|neni|o
            kia|adj|what kind of|ki|a
            tia|adj|such / that kind|ti|a
            ia|adj|some kind of|i|a
            ĉia|adj|every kind of|ĉi|a
            nenia|adj|no kind of|neni|a
            kie|adv|where|ki|e
            tie|adv|there|ti|e
            ie|adv|somewhere|i|e
            ĉie|adv|everywhere|ĉi|e
            nenie|adv|nowhere|neni|e
            kiel|adv|how / as / like|ki|el
            tiel|adv|thus / so|ti|el
            iel|adv|somehow|i|el
            ĉiel|adv|in every way|ĉi|el
            neniel|adv|in no way|neni|el
            kial|adv|why|ki|al
            tial|adv|therefore|ti|al
            ial|adv|for some reason|i|al
            ĉial|adv|for every reason|ĉi|al
            nenial|adv|for no reason|neni|al
            kiam|adv|when|ki|am
            tiam|adv|then|ti|am
            iam|adv|sometime / ever|i|am
            ĉiam|adv|always|ĉi|am
            neniam|adv|never|neni|am
            kiom|adv|how much/many|ki|om
            tiom|adv|so much/many|ti|om
            iom|adv|some / a bit|i|om
            ĉiom|adv|all of it|ĉi|om
            neniom|adv|none at all|neni|om
            kies|pron|whose|ki|es
            ties|pron|that one’s|ti|es
            ies|pron|someone’s|i|es
            ĉies|pron|everyone’s|ĉi|es
            nenies|pron|no one’s|neni|es
            """
        ).map { ($0[0], CorrSpec(pos: $0[1], gloss: $0[2], prefixPart: $0[3], endingPart: $0[4])) }
    )

    static let eoPronouns: [String: (gloss: String, tag: String)] = [
        "mi": ("I", "1sg"), "vi": ("you (sg./pl.)", "2"), "li": ("he", "3sg.m"),
        "ŝi": ("she", "3sg.f"), "ĝi": ("it", "3sg.n"), "ni": ("we", "1pl"),
        "ili": ("they", "3pl"), "oni": ("one / people", "indef"), "si": ("oneself (refl.)", "3.refl"),
        "ri": ("they (sg. neutral)", "3sg")
    ]

    static let eoPrefixes: [AffixRule] = V2GrammarPackHelper.parseTableRows(
        """
        mal|opposite|eo:affix:mal_re_ek
        eks|former / ex-|eo:affix:mal_re_ek
        mis|wrongly / mis-|eo:affix:mal_re_ek
        dis|apart / scatter|eo:affix:mal_re_ek
        pra|primordial / great-|eo:affix:mal_re_ek
        kun|together / co-|eo:affix:mal_re_ek
        sen|without / -less|eo:affix:mal_re_ek
        re|again / back|eo:affix:mal_re_ek
        ek|begin / sudden|eo:affix:mal_re_ek
        ge|both sexes|eo:affix:mal_re_ek
        bo|in-law|eo:affix:mal_re_ek
        ne|non- / un-|eo:part:cxu_ne
        en|in / into|eo:prep:core
        el|out of|eo:prep:core
        """
    ).map { AffixRule(form: $0[0], gloss: $0[1], cardId: $0[2]) }

    static let eoSuffixes: [AffixRule] = V2GrammarPackHelper.parseTableRows(
        """
        iĝ|become (intr.)|eo:affix:ig_igx
        ig|make / cause (tr.)|eo:affix:ig_igx
        ist|professional / -ist|eo:affix:deriv
        ebl|-able / possible|eo:affix:deriv
        ind|worthy of|eo:affix:deriv
        aĵ|concrete thing|eo:affix:deriv
        ec|-ness / quality|eo:affix:deriv
        ej|place / venue|eo:affix:deriv
        eg|augmentative (huge)|eo:affix:deriv
        et|diminutive (small)|eo:affix:deriv
        ul|person with trait|eo:affix:deriv
        in|female|eo:affix:deriv
        ar|collection / group|eo:affix:deriv
        an|member / inhabitant|eo:affix:deriv
        il|tool / instrument|eo:affix:deriv
        ad|ongoing action|eo:affix:deriv
        em|inclined to|eo:affix:deriv
        op|at a time / group|eo:affix:deriv
        """
    ).map { AffixRule(form: $0[0], gloss: $0[1], cardId: $0[2]) }

    static let eoParticiples: [ParticipleRule] = [
        ParticipleRule(tag: "ant", tense: "pres", voice: "act", label: "active pres. (-ing)"),
        ParticipleRule(tag: "int", tense: "past", voice: "act", label: "active past (having ~ed)"),
        ParticipleRule(tag: "ont", tense: "fut", voice: "act", label: "active fut. (about to ~)"),
        ParticipleRule(tag: "at", tense: "pres", voice: "pass", label: "passive pres. (being ~ed)"),
        ParticipleRule(tag: "it", tense: "past", voice: "pass", label: "passive past (~ed)"),
        ParticipleRule(tag: "ot", tense: "fut", voice: "pass", label: "passive fut. (to be ~ed)")
    ]

    static let closedExactEo: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            la|det|la|the (invariant)|def=def|eo:det:la
            ĉu|part|ĉu|yes/no Q? · whether|q=yes|eo:part:cxu_ne
            ne|part|ne|no / not|polarity=neg|eo:part:cxu_ne
            jes|intj|jes|yes||eo:part:cxu_ne
            ĉi|part|ĉi|this / here (proximity)|prox=near|eo:part:cxu_ne,eo:corr:tabelvortoj
            en|prep|en|in (+Acc: into)||eo:prep:core
            sur|prep|sur|on (+Acc: onto)||eo:prep:core
            sub|prep|sub|under||eo:prep:core
            al|prep|al|to / toward||eo:prep:core
            de|prep|de|of / from / by||eo:prep:core
            da|prep|da|of (after quantity!)||eo:prep:core
            el|prep|el|out of / from among||eo:prep:core
            kun|prep|kun|with (together)||eo:prep:core
            sen|prep|sen|without||eo:prep:core
            por|prep|por|for / in order to||eo:prep:core
            pro|prep|pro|because of||eo:prep:core
            pri|prep|pri|about / concerning||eo:prep:core
            per|prep|per|by means of / with||eo:prep:core
            post|prep|post|after / behind||eo:prep:core
            antaŭ|prep|antaŭ|before / in front of||eo:prep:core
            apud|prep|apud|next to / beside||eo:prep:core
            ĉe|prep|ĉe|at / at the home of||eo:prep:core
            inter|prep|inter|between / among||eo:prep:core
            kontraŭ|prep|kontraŭ|against / opposite||eo:prep:core
            krom|prep|krom|besides / except||eo:prep:core
            laŭ|prep|laŭ|according to / along||eo:prep:core
            malgraŭ|prep|malgraŭ|despite||eo:prep:core
            super|prep|super|above / over||eo:prep:core
            tra|prep|tra|through||eo:prep:core
            trans|prep|trans|across / beyond||eo:prep:core
            ĝis|prep|ĝis|until / up to / bye!||eo:prep:core
            anstataŭ|prep|anstataŭ|instead of||eo:prep:core
            ekster|prep|ekster|outside||eo:prep:core
            ĉirkaŭ|prep|ĉirkaŭ|around / about||eo:prep:core
            preter|prep|preter|past / beyond||eo:prep:core
            je|prep|je|at / on (wildcard prep.!)||eo:prep:core
            ol|prep|ol|than (comparison)||eo:comp:pli_plej
            kaj|conj|kaj|and||eo:conj:core
            aŭ|conj|aŭ|or||eo:conj:core
            sed|conj|sed|but||eo:conj:core
            nek|conj|nek|neither / nor|polarity=neg|eo:conj:core
            ke|conj_sub|ke|that (subordinator)||eo:conj:core
            ĉar|conj_sub|ĉar|because||eo:conj:core
            se|conj_sub|se|if||eo:conj:core
            kvankam|conj_sub|kvankam|although||eo:conj:core
            dum|conj_sub|dum|while / during||eo:conj:core
            kvazaŭ|conj_sub|kvazaŭ|as if||eo:conj:core
            do|conj|do|so / therefore||eo:conj:core
            nu|intj|nu|well / now then||eo:pos:adv_e
            pli|adv|pli|more (-er)|deg=comp|eo:comp:pli_plej
            plej|adv|plej|most (-est)|deg=sup|eo:comp:pli_plej
            plu|adv|plu|further / still||eo:pos:adv_e
            tre|adv|tre|very||eo:pos:adv_e
            tro|adv|tro|too (much)||eo:pos:adv_e
            nun|adv|nun|now||eo:pos:adv_e
            jam|adv|jam|already||eo:pos:adv_e
            ankoraŭ|adv|ankoraŭ|still / yet||eo:pos:adv_e
            ankaŭ|adv|ankaŭ|also / too||eo:pos:adv_e
            nur|adv|nur|only / just||eo:pos:adv_e
            tuj|adv|tuj|immediately||eo:pos:adv_e
            hodiaŭ|adv|hodiaŭ|today||eo:pos:adv_e
            morgaŭ|adv|morgaŭ|tomorrow||eo:pos:adv_e
            hieraŭ|adv|hieraŭ|yesterday||eo:pos:adv_e
            baldaŭ|adv|baldaŭ|soon||eo:pos:adv_e
            almenaŭ|adv|almenaŭ|at least||eo:pos:adv_e
            preskaŭ|adv|preskaŭ|almost||eo:pos:adv_e
            apenaŭ|adv|apenaŭ|hardly / barely||eo:pos:adv_e
            eĉ|adv|eĉ|even||eo:pos:adv_e
            ja|part|ja|indeed / after all||eo:pos:adv_e
            jen|part|jen|behold / here is||eo:pos:adv_e
            for|adv|for|away||eo:pos:adv_e
            mem|pron|mem|-self (emphatic)||eo:pron:core
            ambaŭ|num|ambaŭ|both||eo:pos:noun_o
            unu|num|unu|one (1)||eo:pos:noun_o
            du|num|du|two (2)||eo:pos:noun_o
            tri|num|tri|three (3)||eo:pos:noun_o
            kvar|num|kvar|four (4)||eo:pos:noun_o
            kvin|num|kvin|five (5)||eo:pos:noun_o
            ses|num|ses|six (6)||eo:pos:noun_o
            sep|num|sep|seven (7)||eo:pos:noun_o
            ok|num|ok|eight (8)||eo:pos:noun_o
            naŭ|num|naŭ|nine (9)||eo:pos:noun_o
            dek|num|dek|ten (10)||eo:pos:noun_o
            cent|num|cent|hundred (100)||eo:pos:noun_o
            mil|num|mil|thousand (1000)||eo:pos:noun_o
            bonvolu|verb|bonvoli|please! (volitive -u)|mood=vol|eo:mood:VOL_U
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

    private static let xPairs: [(String, String)] = [
        ("cx", "ĉ"), ("gx", "ĝ"), ("hx", "ĥ"), ("jx", "ĵ"), ("sx", "ŝ"), ("ux", "ŭ")
    ]
    private static let derivAffixSet: Set<String> = [
        "mal", "re", "ek", "ge", "et", "eg", "ej", "ist", "ul", "ig", "iĝ", "ebl", "ind", "aĵ", "ec"
    ]

    static func xToHatEo(_ s: String) -> String {
        var t = s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        for (x, h) in xPairs where t.contains(x) {
            t = V2GrammarPackHelper.scalarReplace(t, of: x, with: h)
        }
        return t
    }

    static func foldEo(_ s: String) -> String { xToHatEo(s) }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let norm = foldEo(raw)
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            addUnaryConstructions(wi: wi, raw: raw, norm: norm, p: p, feats: feats, out: &out)
            if norm == "ĉi" && k + 1 < wordIdxs.count {
                let wj = wordIdxs[k + 1]
                let nextCorr = tokens[wj].primary?.features["correlative"] ?? ""
                if nextCorr.hasPrefix("ti") {
                    let r2 = tokens[wj].raw
                    out.append(
                        ClauseBracket(
                            type: "proximity_cxi_eo",
                            shortLabel: "ĉi \(r2)",
                            label: "Proximity correlative (\(raw) \(r2))",
                            surface: "\(raw) \(r2)",
                            explanation:
                                "Particle ĉi shifts demonstrative “\(r2)” from distant (‘that/there’) to proximate (‘this/here’).",
                            startIdx: wi,
                            endIdx: wj
                        )
                    )
                }
            }
        }
        return out
    }

    private static func addUnaryConstructions(
        wi: Int,
        raw: String,
        norm: String,
        p: UniversalEntry?,
        feats: [String: String],
        out: inout [ClauseBracket]
    ) {
        if let corr = feats["correlative"], !corr.isEmpty {
            let extra = p?.extraNote ?? ""
            out.append(
                ClauseBracket(
                    type: "correlative_tabelvorto_eo",
                    shortLabel: "tabelvorto",
                    label: "Esperanto correlative (\(raw))",
                    surface: raw,
                    explanation: extra.isEmpty ? "Correlative \(raw)." : extra,
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
        if feats["case"] == "acc" {
            let isMotion = feats["dir"] == "motion"
            let lbl = isMotion ? "Directional accusative -n" : "Accusative -n"
            let desc = isMotion ? "motion toward a destination" : "direct object / agreement"
            out.append(
                ClauseBracket(
                    type: "accusative_n_eo",
                    shortLabel: "-n acc.",
                    label: "\(lbl) (\(raw))",
                    surface: raw,
                    explanation: "Ending -n on “\(raw)” marks \(desc).",
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
        let morphs = p?.morphemes ?? []
        let hasDeriv = morphs.contains { m in
            (m.role == "prefix" || m.role == "suffix")
                && derivAffixSet.contains(m.form.trimmingCharacters(in: CharacterSet(charactersIn: "-")))
        }
        if hasDeriv {
            let expl = morphs.map { "\($0.form) (\($0.gloss))" }.joined(separator: " + ")
            out.append(
                ClauseBracket(
                    type: "derivational_affix_eo",
                    shortLabel: "affix build",
                    label: "Transparent Esperanto derivation (\(raw))",
                    surface: raw,
                    explanation: expl,
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
        if norm == "ĉu" {
            out.append(
                ClauseBracket(
                    type: "cxu_question_eo",
                    shortLabel: "ĉu question",
                    label: "Yes/no question particle (\(raw))",
                    surface: raw,
                    explanation:
                        "Particle ĉu turns a statement into a yes/no question with zero word-order change.",
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
    }
}
