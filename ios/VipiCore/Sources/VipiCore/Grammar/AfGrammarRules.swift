import Foundation

/// Static Afrikaans (`af`) double negation, `het` + `ge-` past, diminutives, compounds, V2 & South African chat rules.
enum AfGrammarRules {
    struct ContrSpec: Sendable {
        let expansion: String
        let gloss: String
        let lemma: String
        let morphemes: [MorphemePiece]
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexAf = try! NSRegularExpression(
        pattern:
            #"(?:['’]n\b)|[A-Za-zÀ-ÖØ-öø-ÿ]++(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿ]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÀ-ÖØ-öø-ÿ]"#)

    static let afNegOpeners: Set<String> = ["nie", "geen", "nooit", "niks", "niemand", "nêrens", "nerens"]
    static let afModals: Set<String> = ["sal", "sou", "kan", "kon", "wil", "wou", "moet", "moes", "mag"]
    static let afSubordinators: Set<String> = [
        "dat", "omdat", "as", "wanneer", "terwyl", "sodat", "hoewel",
        "voordat", "nadat", "toe", "indien", "tensy", "of"
    ]
    static let afInsepPrefixes: [String] = ["be", "ge", "er", "her", "ont", "ver"]
    static let afSepPrefixes: [String] = [
        "terug", "saam", "voor", "oor", "uit", "aan", "af", "by",
        "in", "na", "om", "op", "reg", "toe", "weg", "deur"
    ]

    static let afIrregPastLemmas: [String: (lemma: String, gloss: String)] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            was|wees|was / were
            gewees|wees|been
            gehad|hê|had (ptcp.)
            geword|word|become (ptcp.)
            kon|kan|could
            wou|wil|wanted
            moes|moet|had to
            sou|sal|would
            gekom|kom|came / come
            gegaan|gaan|went / gone
            gedoen|doen|did / done
            gesien|sien|saw / seen
            gesê|sê|said
            gegee|gee|gave / given
            geweet|weet|knew / known
            geëet|eet|ate / eaten
            gedrink|drink|drank / drunk
            gelees|lees|read (past)
            geskryf|skryf|wrote / written
            gewerk|werk|worked
            gepraat|praat|spoke / spoken
            gestuur|stuur|sent
            gebou|bou|built
            gekoop|koop|bought
            gevind|vind|found
            gemaak|maak|made
            geneem|neem|took / taken
            gebring|bring|brought
            gedink|dink|thought
            gebly|bly|stayed
            gehelp|help|helped
            gebel|bel|called / phoned
            opgebel|opbel|called up
            aangekom|aankom|arrived
            teruggekom|terugkom|came back
            """
        ).map { ($0[0], ($0[1], $0[2])) }
    )

    static let afContrSplit: [String: ContrSpec] = [
        "dis": ContrSpec(
            expansion: "dit is", gloss: "it is / that’s", lemma: "dit",
            morphemes: [
                MorphemePiece(form: "d", gloss: "it (dit)", role: "pron"),
                MorphemePiece(form: "is", gloss: "is", role: "aux")
            ]
        ),
        "ek's": ContrSpec(
            expansion: "ek is", gloss: "I am", lemma: "ek",
            morphemes: [
                MorphemePiece(form: "ek", gloss: "I", role: "pron"),
                MorphemePiece(form: "'s", gloss: "am (is)", role: "aux")
            ]
        ),
        "hy's": ContrSpec(
            expansion: "hy is", gloss: "he is", lemma: "hy",
            morphemes: [
                MorphemePiece(form: "hy", gloss: "he", role: "pron"),
                MorphemePiece(form: "'s", gloss: "is", role: "aux")
            ]
        ),
        "sy's": ContrSpec(
            expansion: "sy is", gloss: "she is", lemma: "sy",
            morphemes: [
                MorphemePiece(form: "sy", gloss: "she", role: "pron"),
                MorphemePiece(form: "'s", gloss: "is", role: "aux")
            ]
        ),
        "daar's": ContrSpec(
            expansion: "daar is", gloss: "there is", lemma: "daar",
            morphemes: [
                MorphemePiece(form: "daar", gloss: "there", role: "adv"),
                MorphemePiece(form: "'s", gloss: "is", role: "aux")
            ]
        ),
        "wat's": ContrSpec(
            expansion: "wat is", gloss: "what is", lemma: "wat",
            morphemes: [
                MorphemePiece(form: "wat", gloss: "what", role: "pron"),
                MorphemePiece(form: "'s", gloss: "is", role: "aux")
            ]
        )
    ]

    static let closedExactAf: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            die|det|die|the|def=def|af:det:articles
            'n|det|'n|a / an|def=indef|af:det:articles
            geen|det|geen|no / not any|polarity=neg|af:neg:double,af:det:articles
            hierdie|det|hierdie|this / these|dem=prox|af:det:articles
            daardie|det|daardie|that / those|dem=dist|af:det:articles
            elke|det|elk|every / each||af:det:articles
            alle|det|al|all|num=pl|af:det:articles
            al|det|al|all / already||af:pos:adv
            baie|det|baie|very / much / many||af:pos:adv
            min|det|min|few / little||af:pos:adv
            ander|adj|ander|other||af:pos:adj
            sommige|det|sommige|some||af:det:articles
            enig|det|enig|any / only||af:det:articles
            enige|det|enige|any||af:det:articles
            nie|part|nie|not (negation brace)|polarity=neg|af:neg:double
            nooit|adv|nooit|never|polarity=neg|af:neg:double,af:pos:adv
            niks|pron|niks|nothing|polarity=neg|af:neg:double,af:pron:core
            niemand|pron|niemand|nobody|polarity=neg|af:neg:double,af:pron:core
            nerens|adv|nêrens|nowhere|polarity=neg|af:neg:double,af:pos:adv
            te|part|te|to (inf.) / too||af:prog:besig
            se|part|se|’s (possessive linker)|poss=yes|af:pron:poss_se
            is|aux|wees|am / is / are|tense=pres|af:tense:PRS,af:voice:PASS
            wees|aux|wees|to be|form=inf|af:tense:PRS
            was|aux|wees|was / were|tense=past|af:tense:PST_IRREG
            gewees|aux|wees|been|tense=past,form=ptcp|af:tense:PST
            het|aux|het|have / has (past aux)|tense=pres|af:tense:PST,af:tense:PRS
            he|verb|hê|to have|form=inf|af:tense:PRS
            gehad|verb|hê|had (ptcp.)|tense=past,form=ptcp|af:tense:PST
            word|aux|word|become / be (pass.)|tense=pres,voice=pass|af:voice:PASS
            geword|aux|word|become (ptcp.)|tense=past,form=ptcp|af:voice:PASS,af:tense:PST
            sal|aux|sal|will / shall|tense=fut|af:tense:FUT,af:modal:core
            sou|aux|sal|would / should|tense=past,mood=cond|af:tense:PST_IRREG,af:modal:core
            kan|aux|kan|can / be able|tense=pres|af:modal:core
            kon|aux|kan|could|tense=past|af:tense:PST_IRREG,af:modal:core
            wil|aux|wil|want(s)|tense=pres|af:modal:core
            wou|aux|wil|wanted|tense=past|af:tense:PST_IRREG,af:modal:core
            moet|aux|moet|must / have to|tense=pres|af:modal:core
            moes|aux|moet|had to|tense=past|af:tense:PST_IRREG,af:modal:core
            mag|aux|mag|may / be allowed|tense=pres|af:modal:core
            ek|pron|ek|I|per=1,num=sg,case=nom|af:pron:core
            my|pron|my|me / my|per=1,num=sg|af:pron:core
            jy|pron|jy|you (sg.)|per=2,num=sg,case=nom|af:pron:core
            jou|pron|jou|you (obj.) / your|per=2,num=sg|af:pron:core
            u|pron|u|you (formal) / your|per=2,pol=formal|af:pron:core
            hy|pron|hy|he|per=3,num=sg,gen=m,case=nom|af:pron:core
            hom|pron|hy|him|per=3,num=sg,gen=m,case=acc|af:pron:core
            sy|pron|sy|she / his|per=3,num=sg|af:pron:core
            haar|pron|haar|her|per=3,num=sg,gen=f|af:pron:core
            dit|pron|dit|it / this / that|per=3,num=sg|af:pron:core
            ons|pron|ons|we / us / our|per=1,num=pl|af:pron:core
            julle|pron|julle|you all / your (pl.)|per=2,num=pl|af:pron:core
            hulle|pron|hulle|they / them / their|per=3,num=pl|af:pron:core
            hul|det|hulle|their (short)|per=3,num=pl|af:pron:core
            wie|pron|wie|who||af:pron:core
            wat|pron|wat|what / that / which||af:pron:core
            alles|pron|alles|everything||af:pron:core
            iets|pron|iets|something||af:pron:core
            iemand|pron|iemand|someone||af:pron:core
            almal|pron|almal|everyone||af:pron:core
            mekaar|pron|mekaar|each other||af:pron:core
            self|pron|self|self / myself||af:pron:core
            vir|prep|vir|for / [anim. obj.]||af:prep:vir
            in|prep|in|in / into||af:prep:core
            op|prep|op|on / at / up||af:prep:core
            by|prep|by|at / near / with||af:prep:core
            met|prep|met|with||af:prep:core
            van|prep|van|of / from||af:prep:core
            na|prep|na|to / toward / after||af:prep:core
            uit|prep|uit|out of / from||af:prep:core
            oor|prep|oor|over / about||af:prep:core
            onder|prep|onder|under / among||af:prep:core
            deur|prep|deur|through / by||af:prep:core
            tot|prep|tot|until / to||af:prep:core
            tussen|prep|tussen|between||af:prep:core
            voor|prep|voor|before / in front of||af:prep:core
            agter|prep|agter|behind||af:prep:core
            langs|prep|langs|next to / along||af:prep:core
            naby|prep|naby|near||af:prep:core
            sonder|prep|sonder|without||af:prep:core
            om|prep|om|around / at / in order||af:prep:core
            teen|prep|teen|against||af:prep:core
            binne|prep|binne|inside / within||af:prep:core
            buite|prep|buite|outside||af:prep:core
            aan|prep|aan|on / at / to||af:prep:core
            af|adv|af|off / down||af:pos:adv
            en|conj|en|and||af:conj:core
            maar|conj|maar|but / just||af:conj:core
            want|conj|want|because / for (V2)||af:conj:core
            of|conj|of|or / whether||af:conj:core
            dat|conj_sub|dat|that (verb-final)||af:conj:core,af:syntax:v2
            omdat|conj_sub|omdat|because (verb-final)||af:conj:core,af:syntax:v2
            as|conj_sub|as|if / when / than||af:conj:core,af:syntax:v2
            wanneer|conj_sub|wanneer|when||af:conj:core,af:syntax:v2
            terwyl|conj_sub|terwyl|while||af:conj:core,af:syntax:v2
            sodat|conj_sub|sodat|so that||af:conj:core,af:syntax:v2
            hoewel|conj_sub|hoewel|although||af:conj:core,af:syntax:v2
            voordat|conj_sub|voordat|before||af:conj:core,af:syntax:v2
            nadat|conj_sub|nadat|after||af:conj:core,af:syntax:v2
            toe|conj_sub|toe|when (past) / then||af:conj:core
            besig|adj|besig|busy / -ing (prog.)||af:prog:besig,af:pos:adj
            hoe|adv|hoe|how||af:pos:adv
            waar|adv|waar|where / true||af:pos:adv
            hoekom|adv|hoekom|why||af:pos:adv
            hier|adv|hier|here||af:pos:adv
            daar|adv|daar|there||af:pos:adv
            nou|adv|nou|now||af:pos:adv
            nou-nou|adv|nou-nou|in a bit / just now||af:pos:adv
            vandag|adv|vandag|today||af:pos:adv
            more|adv|môre|tomorrow / morning||af:pos:adv
            gister|adv|gister|yesterday||af:pos:adv
            later|adv|later|later||af:pos:adv
            vroeg|adv|vroeg|early||af:pos:adv
            gou|adv|gou|soon / quickly||af:pos:adv
            net|adv|net|just / only||af:pos:adv
            ook|adv|ook|also / too||af:pos:adv
            weer|adv|weer|again / weather||af:pos:adv
            altijd|adv|altyd|always||af:pos:adv
            altyd|adv|altyd|always||af:pos:adv
            dikwels|adv|dikwels|often||af:pos:adv
            tuis|adv|tuis|at home||af:pos:adv
            vinnig|adv|vinnig|fast / quickly||af:pos:adv
            klaar|adj|klaar|finished / ready||af:pos:adj
            goed|adj|goed|good / well||af:pos:adj
            goeie|adj|goed|good (attr.)||af:pos:adj
            nuwe|adj|nuut|new (attr.)||af:pos:adj
            lekker|adj|lekker|nice / tasty / great||af:pos:adj
            mos|part|mos|as you know / surely||af:pos:adv
            darem|adv|darem|really / at least||af:pos:adv
            tog|adv|tog|yet / surely / though||af:pos:adv
            ja|intj|ja|yes||af:pos:adv
            nee|intj|nee|no||af:neg:double
            ja-nee|intj|ja-nee|well yes / definitely||af:pos:adv
            ag|intj|ag|oh / aw / come on||af:pos:adv
            howzit|intj|howzit|hey / how’s it going||af:pos:adv
            sharp|intj|sharp|cool / all good / bye||af:pos:adv
            dankie|intj|dankie|thank you / thanks||af:pos:adv
            asseblief|adv|asseblief|please||af:pos:adv
            jammer|adj|jammer|sorry / pity||af:pos:adj
            bietjie|noun|bietjie|a little bit (dim.)|dim=yes|af:morph:dim
            koppie|noun|koppie|cup (dim.) / small hill|dim=yes|af:morph:dim
            bakkie|noun|bakkie|pickup truck / small bowl|dim=yes|af:morph:dim
            braai|verb|braai|barbecue / grill|tense=pres|af:tense:PRS
            koffiewinkel|noun|koffiewinkel|coffee shop|comp=yes|af:morph:compound
            treinstasie|noun|treinstasie|train station|comp=yes|af:morph:compound
            verjaarsdag|noun|verjaarsdag|birthday|comp=yes|af:morph:compound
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

    private static let clauseBreakPuncts: Set<String> = [".", "!", "?", ";", ","]
    private static let sentBreakPuncts: Set<String> = [".", "!", "?", ";"]

    static func foldAf(_ s: String) -> String {
        let t = s.replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "‘", with: "'")
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return V2GrammarPackHelper.stripNonSpacingMarks(t)
    }

    static func humanAfFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("PST") || parts.contains("V.PTCP") {
            f["tense"] = "past"
            if parts.contains("V.PTCP") { f["form"] = "ptcp" }
            cards.append("af:tense:PST")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("af:tense:PRS")
        }
        if parts.contains("PL") {
            f["num"] = "pl"
            cards.append("af:noun:pl")
        } else if parts.contains("SG") {
            f["num"] = "sg"
        }
        if parts.contains("DIM") {
            f["dim"] = "yes"
            cards.append("af:morph:dim")
        }
        if parts.contains("CMPR") { f["deg"] = "comp" } else if parts.contains("SPRL") { f["deg"] = "sup" }
        let lbl = [
            f["num"] ?? "", f["tense"] ?? "", f["form"] ?? "",
            f["dim"] != nil ? "dim." : "", f["deg"] ?? ""
        ].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        detectDoubleNegation(tokens: tokens, wordIdxs: wordIdxs, out: &out)
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let n = foldAf(raw)
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            if feats["dim"] == "yes" {
                out.append(
                    ClauseBracket(
                        type: "diminutive_af",
                        shortLabel: "diminutive",
                        label: "Afrikaans diminutive (\(raw))",
                        surface: raw,
                        explanation: "Productive diminutive suffix on “\(p?.lemma ?? "")”.",
                        startIdx: wi,
                        endIdx: wi
                    )
                )
            }
            if feats["comp"] == "yes" {
                out.append(
                    ClauseBracket(
                        type: "compound_noun_af",
                        shortLabel: "compound",
                        label: "Compound noun (\(raw))",
                        surface: raw,
                        explanation: "Germanic closed compound noun with the head noun on the right.",
                        startIdx: wi,
                        endIdx: wi
                    )
                )
            }
            detectClauseAt(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, n: n, out: &out)
        }
        return out
    }

    private static func detectDoubleNegation(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        out: inout [ClauseBracket]
    ) {
        var usedNeg = Set<Int>()
        for (k, wi) in wordIdxs.enumerated() {
            if usedNeg.contains(wi) || !afNegOpeners.contains(foldAf(tokens[wi].raw)) { continue }
            for m in (k + 1)..<wordIdxs.count {
                let wj = wordIdxs[m]
                if hasBreakPunct(tokens, from: wi + 1, to: wj, breaks: clauseBreakPuncts) { break }
                if foldAf(tokens[wj].raw) == "nie" {
                    usedNeg.insert(wi)
                    usedNeg.insert(wj)
                    let surf = "\(tokens[wi].raw) … \(tokens[wj].raw)"
                    out.append(
                        ClauseBracket(
                            type: "double_negation_af",
                            shortLabel: "nie … nie",
                            label: "Afrikaans double negation (\(surf))",
                            surface: surf,
                            explanation:
                                "Afrikaans wraps negated clauses in a double negation brace:"
                                + " opening nie/geen/nooit/niks plus closing nie at clause end!",
                            startIdx: wi,
                            endIdx: wj
                        )
                    )
                    break
                }
            }
        }
    }

    private static func detectClauseAt(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        k: Int,
        wi: Int,
        raw: String,
        n: String,
        out: inout [ClauseBracket]
    ) {
        if n == "het" {
            detectHetPast(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, out: &out)
        } else if n == "sal" {
            detectSalFuture(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, out: &out)
        } else if n == "word" || n == "is" {
            detectPassive(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, out: &out)
        } else if n == "besig" && k + 2 < wordIdxs.count && foldAf(tokens[wordIdxs[k + 1]].raw) == "om" {
            let endI = k + 3 < wordIdxs.count ? wordIdxs[k + 3] : wordIdxs[k + 2]
            let endRaw = tokens[endI].raw
            out.append(
                ClauseBracket(
                    type: "besig_progressive_af",
                    shortLabel: "besig om te",
                    label: "Progressive aspect (besig om te \(endRaw))",
                    surface: "besig om te \(endRaw)",
                    explanation: "Explicit right-now progressive using besig om te + verb.",
                    startIdx: wi,
                    endIdx: endI
                )
            )
        } else if n == "se" && k > 0 && k + 1 < wordIdxs.count {
            let wp = wordIdxs[k - 1]
            let wn = wordIdxs[k + 1]
            let surf = "\(tokens[wp].raw) se \(tokens[wn].raw)"
            out.append(
                ClauseBracket(
                    type: "possessive_se_af",
                    shortLabel: "possessive se",
                    label: "Possessive linker se (\(surf))",
                    surface: surf,
                    explanation:
                        "Invariant possessive linker se attaches to any possessor noun phrase (like English ’s).",
                    startIdx: wp,
                    endIdx: wn
                )
            )
        } else if afSubordinators.contains(n) && k + 1 < wordIdxs.count {
            out.append(
                ClauseBracket(
                    type: "subordinate_vfinal_af",
                    shortLabel: "verb-final clause",
                    label: "Verb-final subordinate clause (\(raw)…)",
                    surface: raw,
                    explanation: "Subordinating conjunction “\(raw)” sends the finite verb to the end of its clause.",
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
    }

    private static func detectHetPast(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        k: Int,
        wi: Int,
        raw: String,
        out: inout [ClauseBracket]
    ) {
        let hi = min(wordIdxs.count, k + 8)
        for m in (k + 1)..<hi {
            let wj = wordIdxs[m]
            if hasBreakPunct(tokens, from: wi + 1, to: wj, breaks: sentBreakPuncts) { break }
            let p2 = tokens[wj].primary
            let n2 = foldAf(tokens[wj].raw)
            let isPtcp = p2?.features["form"] == "ptcp"
            let isInsep = p2?.pos == "verb" && afInsepPrefixes.contains { n2.hasPrefix($0) }
            if isPtcp || isInsep {
                let surf = "\(raw) … \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: "het_ge_past_af",
                        shortLabel: "het + ge- past",
                        label: "Afrikaans analytic past (\(surf))",
                        surface: surf,
                        explanation:
                            "Afrikaans builds the past tense with invariant het + clause-final ge- participle"
                            + " (dropping ge- on inseparable prefixes).",
                        startIdx: wi,
                        endIdx: wj
                    )
                )
                break
            }
        }
    }

    private static func detectSalFuture(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        k: Int,
        wi: Int,
        raw: String,
        out: inout [ClauseBracket]
    ) {
        let hi = min(wordIdxs.count, k + 7)
        for m in (k + 1)..<hi {
            let wj = wordIdxs[m]
            let pos2 = tokens[wj].primary?.pos
            if pos2 == "verb" || pos2 == "aux" {
                let surf = "\(raw) … \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: "sal_future_af",
                        shortLabel: "sal future",
                        label: "Afrikaans future (\(surf))",
                        surface: surf,
                        explanation: "Invariant future auxiliary sal + clause-final verb.",
                        startIdx: wi,
                        endIdx: wj
                    )
                )
                break
            }
        }
    }

    private static func detectPassive(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        k: Int,
        wi: Int,
        raw: String,
        out: inout [ClauseBracket]
    ) {
        let hi = min(wordIdxs.count, k + 6)
        for m in (k + 1)..<hi {
            let wj = wordIdxs[m]
            let p2 = tokens[wj].primary
            if p2?.features["form"] == "ptcp" && foldAf(tokens[wj].raw) != "gewees" {
                let surf = "\(raw) … \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: "passive_voice_af",
                        shortLabel: "passive",
                        label: "Afrikaans passive (\(surf))",
                        surface: surf,
                        explanation:
                            "Present passive uses word + ge- participle; past passive uses is + ge- participle!",
                        startIdx: wi,
                        endIdx: wj
                    )
                )
                break
            }
        }
    }

    private static func hasBreakPunct(
        _ tokens: [UniversalToken],
        from: Int,
        to: Int,
        breaks: Set<String>
    ) -> Bool {
        guard from < to else { return false }
        for x in from..<to where tokens[x].kind == "punct" && breaks.contains(tokens[x].raw) {
            return true
        }
        return false
    }
}
