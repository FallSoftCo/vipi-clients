import Foundation

/// Static Haitian Creole (`ht`) preverbal TMA markers, postposed determiner allomorphs
/// (`la/a/an/lan/nan` + `yo`), clitics, contractions, and construction detectors.
enum HtGrammarRules {
    struct TmaSpec: Sendable {
        let lemma: String
        let label: String
        let features: [String: String]
        let cardId: String
    }

    struct FusedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let morphemes: [MorphemePiece]
        let features: [String: String]
        let cardIds: [String]
    }

    struct PronSpec: Sendable {
        let lemma: String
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

    static let tokenRegexHt = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÀÈÉÒÙàèéòù]++(?:['’-][A-Za-zÀÈÉÒÙàèéòù]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÀÈÉÒÙàèéòù]"#)

    static let htTmaMarkers: [String: TmaSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            ap|ap|PROG / FUT|tma=ap,aspect=prog|ht:tma:ap
            te|te|PAST / ANT|tma=te,tense=past|ht:tma:te
            t|te|PAST / ANT (t)|tma=te,tense=past|ht:tma:te
            pral|pral|NEAR FUT (going to)|tma=pral,tense=fut|ht:tma:pral
            ta|ta|COND (would)|tma=ta,mood=cond|ht:tma:ta
            fèk|fèk|RECENT (just did)|tma=fek,aspect=rec|ht:tma:fek_fin
            fek|fèk|RECENT (just did)|tma=fek,aspect=rec|ht:tma:fek_fin
            fin|fin|COMPL (finished)|tma=fin,aspect=pfv|ht:tma:fek_fin
            konn|konn|HAB (usually / know)|tma=konn,aspect=hab|ht:tma:fek_fin
            va|va|FUT (will)|tma=va,tense=fut|ht:tma:ap
            """
        ).map {
            (
                $0[0],
                TmaSpec(
                    lemma: $0[1],
                    label: $0[2],
                    features: V2GrammarPackHelper.parseFeatMap($0[3]),
                    cardId: $0[4]
                )
            )
        }
    )

    static let htFusedChat: [String: FusedSpec] = [
        "map": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "I am / will (m ap)",
            morphemes: [
                MorphemePiece(form: "m", gloss: "I (mwen)", role: "pron"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "per": "1", "num": "sg"], cardIds: ["ht:tma:ap", "ht:pron:five"]
        ),
        "m'ap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "I am / will (m ap)",
            morphemes: [
                MorphemePiece(form: "m'", gloss: "I (mwen)", role: "pron"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "per": "1", "num": "sg"], cardIds: ["ht:tma:ap", "ht:pron:five"]
        ),
        "wap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "you are / will (w ap)",
            morphemes: [
                MorphemePiece(form: "w", gloss: "you (ou)", role: "pron"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "per": "2", "num": "sg"], cardIds: ["ht:tma:ap", "ht:pron:five"]
        ),
        "w'ap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "you are / will (w ap)",
            morphemes: [
                MorphemePiece(form: "w'", gloss: "you (ou)", role: "pron"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "per": "2", "num": "sg"], cardIds: ["ht:tma:ap", "ht:pron:five"]
        ),
        "lap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "s/he is / will (l ap)",
            morphemes: [
                MorphemePiece(form: "l", gloss: "s/he/it (li)", role: "pron"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "per": "3", "num": "sg"], cardIds: ["ht:tma:ap", "ht:pron:five"]
        ),
        "l'ap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "s/he is / will (l ap)",
            morphemes: [
                MorphemePiece(form: "l'", gloss: "s/he/it (li)", role: "pron"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "per": "3", "num": "sg"], cardIds: ["ht:tma:ap", "ht:pron:five"]
        ),
        "nap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "we/you are (n ap)",
            morphemes: [
                MorphemePiece(form: "n", gloss: "we/you (nou)", role: "pron"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "num": "pl"], cardIds: ["ht:tma:ap", "ht:pron:five"]
        ),
        "n'ap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "we/you are (n ap)",
            morphemes: [
                MorphemePiece(form: "n'", gloss: "we/you (nou)", role: "pron"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "num": "pl"], cardIds: ["ht:tma:ap", "ht:pron:five"]
        ),
        "yap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "they are / will (y ap)",
            morphemes: [
                MorphemePiece(form: "y", gloss: "they (yo)", role: "pron"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "per": "3", "num": "pl"], cardIds: ["ht:tma:ap", "ht:pron:five"]
        ),
        "pat": FusedSpec(
            pos: "aux", lemma: "te", gloss: "didn’t / wasn’t (pa t)",
            morphemes: [
                MorphemePiece(form: "pa", gloss: "not", role: "neg"),
                MorphemePiece(form: "t", gloss: "PAST (te)", role: "tma")
            ],
            features: ["tma": "te", "tense": "past", "polarity": "neg"], cardIds: ["ht:neg:pa", "ht:tma:te"]
        ),
        "pap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "isn’t / won’t (p ap)",
            morphemes: [
                MorphemePiece(form: "p", gloss: "not (pa)", role: "neg"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "polarity": "neg"], cardIds: ["ht:neg:pa", "ht:tma:ap"]
        ),
        "p'ap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "isn’t / won’t (p ap)",
            morphemes: [
                MorphemePiece(form: "p'", gloss: "not (pa)", role: "neg"),
                MorphemePiece(form: "ap", gloss: "PROG/FUT", role: "tma")
            ],
            features: ["tma": "ap", "polarity": "neg"], cardIds: ["ht:neg:pa", "ht:tma:ap"]
        ),
        "tap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "was ~ing (t ap)",
            morphemes: [
                MorphemePiece(form: "t", gloss: "PAST (te)", role: "tma"),
                MorphemePiece(form: "ap", gloss: "PROG", role: "tma")
            ],
            features: ["tma": "t_ap", "tense": "past", "aspect": "prog"], cardIds: ["ht:tma:t_ap"]
        ),
        "t'ap": FusedSpec(
            pos: "aux", lemma: "ap", gloss: "was ~ing (t ap)",
            morphemes: [
                MorphemePiece(form: "t'", gloss: "PAST (te)", role: "tma"),
                MorphemePiece(form: "ap", gloss: "PROG", role: "tma")
            ],
            features: ["tma": "t_ap", "tense": "past", "aspect": "prog"], cardIds: ["ht:tma:t_ap"]
        ),
        "sak": FusedSpec(
            pos: "pron", lemma: "sa", gloss: "what / that which (sa k)",
            morphemes: [
                MorphemePiece(form: "sa", gloss: "that/what", role: "pron"),
                MorphemePiece(form: "k", gloss: "which (ki)", role: "pron")
            ],
            features: ["q": "wh"], cardIds: ["ht:q:wh_eske"]
        )
    ]

    static let htPronouns: [String: PronSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            mwen|mwen|I / me / my|per=1,num=sg
            m|mwen|I / me / my (clitic)|per=1,num=sg,clitic=yes
            ou|ou|you / your (sg.)|per=2,num=sg
            w|ou|you / your (clitic)|per=2,num=sg,clitic=yes
            li|li|he / she / it / his / her|per=3,num=sg
            l|li|him / her / it / his (clitic)|per=3,num=sg,clitic=yes
            nou|nou|we / us / our · you all (2pl)|num=pl
            n|nou|we / you all (clitic)|num=pl,clitic=yes
            y|yo|they / them (clitic)|per=3,num=pl,clitic=yes
            """
        ).map { ($0[0], PronSpec(lemma: $0[1], gloss: $0[2], features: V2GrammarPackHelper.parseFeatMap($0[3]))) }
    )

    static let closedExactHt: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            pa|part_neg|pa|not / don’t|polarity=neg|ht:neg:pa
            p|part_neg|pa|not (before ap!)|polarity=neg,clitic=yes|ht:neg:pa
            poko|adv|poko|not yet|polarity=neg|ht:neg:pa
            anyen|pron|anyen|nothing / anything|polarity=neg|ht:neg:pa
            pèsonn|pron|pèsonn|nobody / anybody|polarity=neg|ht:neg:pa
            okenn|det|okenn|no / not any|polarity=neg|ht:neg:pa
            jamè|adv|jamè|never|polarity=neg|ht:neg:pa
            se|aux|se|is / it is (copula & cleft)|copula=se|ht:cop:se_ye
            ye|aux|ye|is / are (clause-final copula!)|copula=ye|ht:cop:se_ye
            gen|verb|gen|have · there is/are||ht:verb:gen_fok
            genyen|verb|genyen|have · there is/are||ht:verb:gen_fok
            fòk|aux|fòk|must / have to|mood=nec|ht:verb:gen_fok
            dwe|aux|dwe|must / owe|mood=nec|ht:verb:gen_fok
            kapab|aux|kapab|can / able to|mood=pot|ht:verb:bare_serial
            ka|aux|kapab|can / may|mood=pot|ht:verb:bare_serial
            yon|det|yon|a / an (preposed indef.)|def=indef,num=sg|ht:det:yon_dem
            sa|det|sa|this / that|dem=yes|ht:det:yon_dem
            tout|det|tout|all / every / whole||ht:det:yon_dem
            chak|det|chak|each / every||ht:det:yon_dem
            lòt|adj|lòt|other / another||ht:pos:adj
            ak|prep|ak|with · and (nouns)||ht:prep:core
            avèk|prep|avèk|with||ht:prep:core
            avè|prep|avèk|with (before pron.)||ht:prep:core
            pou|prep|pou|for / in order to||ht:prep:core
            sou|prep|sou|on / about||ht:prep:core
            anba|prep|anba|under / below||ht:prep:core
            devan|prep|devan|in front of||ht:prep:core
            dèyè|prep|dèyè|behind / after||ht:prep:core
            ant|prep|ant|between||ht:prep:core
            san|prep|san|without||ht:prep:core
            apre|prep|apre|after||ht:prep:core
            anvan|prep|anvan|before||ht:prep:core
            depi|adv|depi|since / from||ht:prep:core
            kòm|prep|kòm|as / like||ht:prep:core
            epi|conj|epi|and / then (clauses)||ht:conj:core
            e|conj|e|and||ht:conj:core
            men|conj|men|but||ht:conj:core
            oswa|conj|oswa|or||ht:conj:core
            oubyen|conj|oubyen|or||ht:conj:core
            paske|conj_sub|paske|because||ht:conj:core
            lè|conj_sub|lè|when||ht:conj:core
            si|conj_sub|si|if||ht:conj:core
            ke|conj_sub|ke|that||ht:conj:core
            ki|pron|ki|who / which (rel./Q)|rel=yes|ht:conj:core
            pase|prep|pase|than (comparison)||ht:comp:pli_pase
            èske|part|èske|yes/no Q?|q=yes|ht:q:wh_eske
            kisa|pron|kisa|what?|q=wh|ht:q:wh_eske
            kimoun|pron|kimoun|who?|q=wh|ht:q:wh_eske
            kote|adv|kote|where?|q=wh|ht:q:wh_eske
            kilè|adv|kilè|when?|q=wh|ht:q:wh_eske
            kouman|adv|kouman|how?|q=wh|ht:q:wh_eske
            kijan|adv|kijan|how?|q=wh|ht:q:wh_eske
            poukisa|adv|poukisa|why?|q=wh|ht:q:wh_eske
            konbyen|adv|konbyen|how much/many?|q=wh|ht:q:wh_eske
            pi|adv|pi|more / most (-er/-est)|deg=comp|ht:comp:pli_pase
            pli|adv|pli|more (-er)|deg=comp|ht:comp:pli_pase
            byen|adv|byen|well / good / fine||ht:pos:adv
            anpil|adv|anpil|very / a lot / many||ht:pos:adv
            trè|adv|trè|very||ht:pos:adv
            kounye|adv|kounye|now (kounye a)||ht:pos:adv
            jodi|adv|jodi|today (jodi a)||ht:pos:adv
            demen|adv|demen|tomorrow||ht:pos:adv
            yè|adv|yè|yesterday||ht:pos:adv
            pita|adv|pita|later||ht:pos:adv
            isit|adv|isit|here (isit la)||ht:pos:adv
            ansanm|adv|ansanm|together||ht:pos:adv
            tou|adv|tou|also / too||ht:pos:adv
            deja|adv|deja|already||ht:pos:adv
            vrèman|adv|vrèman|really / truly||ht:pos:adv
            bon|adj|bon|good||ht:pos:adj
            bèl|adj|bèl|beautiful / nice||ht:pos:adj
            gwo|adj|gwo|big / large||ht:pos:adj
            ti|adj|ti|little / small||ht:pos:adj
            piti|adj|piti|small / young||ht:pos:adj
            nouvo|adj|nouvo|new||ht:pos:adj
            kontan|adj|kontan|happy / glad||ht:pos:adj
            pare|adj|pare|ready||ht:pos:adj
            reta|noun|reta|late / delay||ht:pos:noun
            wi|intj|wi|yes||ht:pos:adv
            non|intj|non|no|polarity=neg|ht:neg:pa
            mèsi|intj|mèsi|thank you!||ht:pos:adv
            bonjou|intj|bonjou|good morning / hello!||ht:pos:adv
            bonswa|intj|bonswa|good afternoon / evening!||ht:pos:adv
            orevwa|intj|orevwa|goodbye!||ht:pos:adv
            babay|intj|babay|bye-bye!||ht:pos:adv
            tanpri|intj|tanpri|please||ht:pos:adv
            souple|intj|souple|please||ht:pos:adv
            ann|aux|annou|let’s!|mood=hort|ht:tma:ap
            annou|aux|annou|let’s!|mood=hort|ht:tma:ap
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

    static func foldHt(_ s: String) -> String {
        s.lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
    }

    static func asciiFoldHt(_ s: String) -> String {
        V2GrammarPackHelper.stripNonSpacingMarks(foldHt(s))
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        var usedTma = Set<Int>()
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let norm = foldHt(raw)
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            detectTmaChain(
                tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, p: p, feats: feats,
                usedTma: &usedTma, out: &out
            )
            if feats["def"] == "def" && k > 0 {
                let wp = wordIdxs[k - 1]
                let prevRaw = tokens[wp].raw
                let allo = feats["allomorph"] ?? "yo"
                let extra = p?.extraNote ?? ""
                let expl = extra.isEmpty ? "Postposed definite determiner “\(raw)” follows “\(prevRaw)”." : extra
                out.append(
                    ClauseBracket(
                        type: "postposed_determiner_ht",
                        shortLabel: "postposed \(allo)",
                        label: "Postposed definite determiner (\(prevRaw) \(raw))",
                        surface: "\(prevRaw) \(raw)",
                        explanation: expl,
                        startIdx: wp,
                        endIdx: wi
                    )
                )
            }
            detectPredicateCleft(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, norm: norm, out: &out)
            if norm == "ye" && feats["copula"] == "ye" {
                out.append(
                    ClauseBracket(
                        type: "clause_final_ye_ht",
                        shortLabel: "final copula ye",
                        label: "Stranded clause-final copula (\(raw))",
                        surface: raw,
                        explanation:
                            "Copula “ye” surfaces at the end of the clause when a wh-word or focused predicate is fronted!",
                        startIdx: wi,
                        endIdx: wi
                    )
                )
            }
        }
        return out
    }

    private static func detectTmaChain(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        k: Int,
        wi: Int,
        p: UniversalEntry?,
        feats: [String: String],
        usedTma: inout Set<Int>,
        out: inout [ClauseBracket]
    ) {
        guard !usedTma.contains(k) else { return }
        let hasTma = !(feats["tma"] ?? "").isEmpty
        guard hasTma || p?.pos == "part_neg" else { return }
        var endK = k
        while endK + 1 < wordIdxs.count {
            let nextTma = tokens[wordIdxs[endK + 1]].primary?.features["tma"] ?? ""
            if !nextTma.isEmpty { endK += 1 } else { break }
        }
        guard hasTma || endK > k else { return }
        for kk in k...endK { usedTma.insert(kk) }
        let wj = wordIdxs[endK]
        let surf = (k...endK).map { tokens[wordIdxs[$0]].raw }.joined(separator: " ")
        out.append(
            ClauseBracket(
                type: "tma_chain_ht",
                shortLabel: "TMA: \(surf)",
                label: "Haitian Creole preverbal TMA chain (\(surf))",
                surface: surf,
                explanation:
                    "Preverbal Tense-Mood-Aspect marker chain “\(surf)” modifies the invariant verb without inflection.",
                startIdx: wi,
                endIdx: wj
            )
        )
    }

    private static func detectPredicateCleft(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        k: Int,
        wi: Int,
        norm: String,
        out: inout [ClauseBracket]
    ) {
        guard norm == "se", k + 2 < wordIdxs.count else { return }
        let v1Idx = wordIdxs[k + 1]
        let v1Raw = tokens[v1Idx].raw
        let v1Norm = foldHt(v1Raw)
        let limit = min(k + 7, wordIdxs.count)
        for m in (k + 2)..<limit {
            let vmIdx = wordIdxs[m]
            let vmRaw = tokens[vmIdx].raw
            if foldHt(vmRaw) == v1Norm {
                let surf = (k...m).map { tokens[wordIdxs[$0]].raw }.joined(separator: " ")
                out.append(
                    ClauseBracket(
                        type: "predicate_cleft_ht",
                        shortLabel: "predicate cleft",
                        label: "Creole predicate clefting (\(surf))",
                        surface: surf,
                        explanation:
                            "Haitian Creole fronts “Se \(v1Raw)” while doubling “\(vmRaw)” in situ for strong verbal focus!",
                        startIdx: wi,
                        endIdx: vmIdx
                    )
                )
                break
            }
        }
    }
}
