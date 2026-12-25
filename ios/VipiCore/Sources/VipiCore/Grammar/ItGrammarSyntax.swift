import Foundation

/// Enclitic splitter, raddoppiamento sintattico, clause construction & tu/Lei register detector for Italian (`it`).
struct ItGrammarSyntax {
    let host: ItGrammarAnalyzer

    func trySplitEnclitics(raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 4 && norm.count <= 64 else { return nil }
        if norm.hasPrefix("ecco"), let sGl = ItGrammarRules.encliticSingles[String(norm.dropFirst(4))] {
            let clS = String(norm.dropFirst(4))
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "ecco", pos: "adv", shortGloss: "here is (\(clS))",
                    senses: ["ecco + enclitic -\(clS)"], cards: host.helper.cards("it:clitic:enclitic"),
                    subpos: "ecco + enclitic",
                    morphemes: [
                        MorphemePiece(form: "ecco", gloss: "here is", role: "adv"),
                        MorphemePiece(form: clS, gloss: sGl, role: "clitic")
                    ],
                    features: ["clitic": "enclitic"],
                    meta: V2NotesConcepts(
                        extraNote: "Presentative ecco attaches -\(clS) onto its end.",
                        extraConcepts: ["it:clitic_clusters_ci_ne", "core:clitic"]
                    )
                )
            )
        }
        if let e = tryMonoImpEnclitic(raw: raw, norm: norm) { return e }
        return tryStemEnclitic(raw: raw, norm: norm)
    }

    private func tryMonoImpEnclitic(raw: String, norm: String) -> UniversalEntry? {
        for (mSt, pair) in ItGrammarRules.monoImpStems {
            guard norm.hasPrefix(mSt) && norm.count > mSt.count + 1 else { continue }
            let tail = String(norm.dropFirst(mSt.count))
            guard let (clPairs, doubled) = matchMonoImpTail(tail) else { continue }
            let cids = ["it:clitic:enclitic", "it:mood:IMP"] + (clPairs.count == 2 ? ["it:clitic:combined"] : [])
            let rNote =
                doubled
                ? "Raddoppiamento sintattico doubles the clitic consonant after 1-syllable imperative \(mSt)’ (\(pair.lemma))."
                : "Imperative \(mSt)’ (\(pair.lemma)) + combined enclitic."
            let morphs =
                [MorphemePiece(form: "\(mSt)'", gloss: "\(pair.gloss) (2sg imp.)", role: "verb")]
                + clPairs.map { MorphemePiece(form: $0.clitic, gloss: $0.gloss, role: "clitic") }
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: pair.lemma, pos: "verb", shortGloss: pair.gloss,
                    senses: ["2sg imperative of \(pair.lemma) + \(clPairs.map(\.clitic).joined(separator: " + "))"],
                    cards: host.helper.cardsForIds(cids), subpos: "imp + enclitic",
                    morphemes: morphs,
                    features: ["mood": "imp", "per": "2", "num": "sg", "clitic": "enclitic"],
                    paradigm: host.itParadigm(pair.lemma),
                    meta: V2NotesConcepts(
                        extraNote: rNote,
                        extraConcepts: ["it:clitic_clusters_ci_ne", "core:clitic"]
                    )
                )
            )
        }
        return nil
    }

    private func matchMonoImpTail(_ tail: String) -> ([(clitic: String, gloss: String)], Bool)? {
        for (dblSuf, pairs) in ItGrammarRules.encliticDoubles {
            if tail == dblSuf && dblSuf.hasPrefix("glie") { return (pairs, false) }
            if let first = dblSuf.first, tail == "\(first)\(dblSuf)" && !dblSuf.hasPrefix("glie") {
                return (pairs, true)
            }
        }
        if tail == "gli" { return ([("gli", "to him/them")], false) }
        for (sCl, sGl) in ItGrammarRules.encliticSingles where sCl != "gli" {
            if let first = sCl.first, tail == "\(first)\(sCl)" {
                return ([(sCl, sGl)], true)
            }
        }
        return nil
    }

    private func tryStemEnclitic(raw: String, norm: String) -> UniversalEntry? {
        var candSplits: [(stem: String, pairs: [(clitic: String, gloss: String)])] = []
        for (d, p) in ItGrammarRules.encliticDoubles where norm.hasSuffix(d) && norm.count - d.count >= 2 {
            candSplits.append((String(norm.dropLast(d.count)), p))
        }
        for (s, g) in ItGrammarRules.encliticSingles where norm.hasSuffix(s) && norm.count - s.count >= 2 {
            candSplits.append((String(norm.dropLast(s.count)), [(s, g)]))
        }
        for (stem, clPairs) in candSplits {
            guard let (vLem, vFeats) = findEncliticVerbHost(norm: norm, stem: stem) else { continue }
            let lRows = host.helper.queryLexIt(ItGrammarRules.foldIt(vLem))
            let base = lRows.first(where: { $0.pos == "verb" }) ?? lRows.first
            let short = base?.shortGloss ?? vLem
            let (fd0, fCards, fLbl) = ItGrammarRules.humanItFeats(vFeats)
            let cids = ["it:clitic:enclitic"] + (clPairs.count == 2 ? ["it:clitic:combined"] : []) + fCards
            let clNames = clPairs.map(\.clitic).joined(separator: " + ")
            var fOut = fd0
            fOut["clitic"] = "enclitic"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: vLem, pos: vLem == "essere" ? "aux" : "verb",
                    shortGloss: short,
                    senses: base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 2) } ?? [vLem],
                    cards: host.helper.cardsForIds(cids),
                    subpos: "\(fLbl) + enclitic".trimmingCharacters(in: .whitespaces),
                    morphemes: [MorphemePiece(form: stem, gloss: short, role: "verb")]
                        + clPairs.map { MorphemePiece(form: $0.clitic, gloss: $0.gloss, role: "clitic") },
                    features: fOut, paradigm: host.itParadigm(vLem),
                    meta: V2NotesConcepts(
                        extraNote: "Enclitic attachment onto \(fLbl) of \(vLem): \(stem) + \(clNames).",
                        conceptPos: "verb",
                        extraConcepts: ["it:clitic_clusters_ci_ne", "core:clitic"]
                    )
                )
            )
        }
        return nil
    }

    private func findEncliticVerbHost(norm: String, stem: String) -> (String, String)? {
        let coreInfs: Set<String> = [
            "essere", "avere", "fare", "dare", "dire", "stare", "andare", "porre", "trarre"
        ]
        if stem.hasSuffix("r") {
            for infCand in [stem + "e", stem + "re"] {
                if coreInfs.contains(infCand) { return (infCand, "V;NFIN") }
                if let hit = host.helper.queryLexIt(infCand).first(where: { $0.pos == "verb" }) {
                    return (hit.lemma, "V;NFIN")
                }
            }
        } else if stem.hasSuffix("ndo") && stem.count >= 5 {
            if let hit = host.getInflIt(stem).first(where: { $0.pos == "verb" && $0.features.contains("V.CVB") }) {
                return (hit.lemma, "V.CVB;PRS")
            }
        } else if host.helper.queryLexIt(norm).isEmpty && host.getInflIt(norm).isEmpty {
            if let hit = host.getInflIt(stem).first(where: { $0.pos == "verb" && $0.features.contains("IMP;2") }) {
                return (hit.lemma, hit.features)
            }
        }
        return nil
    }

    func detectConstructions(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        rawJoined: String,
        tokJoined: String,
        subjTriggers: [String]
    ) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        detectCliticClusters(tokens: tokens, wordIdxs: wordIdxs, out: &out)
        detectCompoundTenseGerundNeg(tokens: tokens, wordIdxs: wordIdxs, out: &out)
        let paddedTok = " \(tokJoined) "
        for trig in subjTriggers where rawJoined.contains(trig) || paddedTok.contains(" \(trig) ") {
            let subjWi = wordIdxs.first(where: { tokens[$0].primary?.features["mood"] == "subj" }) ?? -1
            let surf = subjWi >= 0 ? "\(trig) … \(tokens[subjWi].raw)" : trig
            let tail = subjWi >= 0 ? " on “\(tokens[subjWi].raw)”." : "."
            out.append(
                ClauseBracket(
                    type: "subjunctive_trigger", shortLabel: "congiuntivo",
                    label: "Congiuntivo trigger (\(trig))", surface: surf,
                    explanation: "“\(trig)” triggers the Italian congiuntivo\(tail)",
                    startIdx: wordIdxs.first ?? -1, endIdx: subjWi
                )
            )
            break
        }
        return out
    }

    private func detectCliticClusters(tokens: [UniversalToken], wordIdxs: [Int], out: inout [ClauseBracket]) {
        for (k, wi) in wordIdxs.enumerated() {
            let p = tokens[wi].primary
            let lowW = tokens[wi].raw.precomposedStringWithCanonicalMapping
                .lowercased().replacingOccurrences(of: "’", with: "'")
            if ItGrammarRules.combinedGlie[lowW] != nil {
                let endI = k + 1 < wordIdxs.count ? wordIdxs[k + 1] : wi
                let surf = endI != wi ? "\(tokens[wi].raw) \(tokens[endI].raw)" : tokens[wi].raw
                out.append(
                    ClauseBracket(
                        type: "combined_clitic", shortLabel: "clitic cluster",
                        label: "Fused clitic cluster (\(tokens[wi].raw))", surface: surf,
                        explanation:
                            "Italian fuses 3rd-person indirect gli/le + lo/la/li/le/ne into one combined word.",
                        startIdx: wi, endIdx: endI
                    )
                )
            } else if let baseCl = ItGrammarRules.cliticFirstEMap[lowW],
                k + 1 < wordIdxs.count,
                ItGrammarRules.cliticSecondIt.contains(
                    tokens[wordIdxs[k + 1]].raw.precomposedStringWithCanonicalMapping
                        .lowercased().replacingOccurrences(of: "’", with: "'")
                )
            {
                let wj = wordIdxs[k + 1]
                let endI = k + 2 < wordIdxs.count ? wordIdxs[k + 2] : wj
                let idxs = endI != wj ? [wi, wj, endI] : [wi, wj]
                out.append(
                    ClauseBracket(
                        type: "combined_clitic", shortLabel: "clitic cluster",
                        label: "Combined clitic cluster (\(tokens[wi].raw) \(tokens[wj].raw))",
                        surface: idxs.map { tokens[$0].raw }.joined(separator: " "),
                        explanation:
                            "Clitic “\(baseCl)” shifts -i to -e (“\(tokens[wi].raw)”) before “\(tokens[wj].raw)”.",
                        startIdx: wi, endIdx: endI
                    )
                )
            } else if p?.features["clitic"] == "enclitic" {
                let expl =
                    (p?.extraNote.isEmpty == false)
                    ? (p?.extraNote ?? "") : "Object clitic(s) glued onto the end of the verb."
                out.append(
                    ClauseBracket(
                        type: "enclitic_cluster", shortLabel: "enclitic",
                        label: "Attached enclitic (\(tokens[wi].raw))", surface: tokens[wi].raw,
                        explanation: expl, startIdx: wi, endIdx: wi
                    )
                )
            }
        }
    }

    private func detectCompoundTenseGerundNeg(tokens: [UniversalToken], wordIdxs: [Int], out: inout [ClauseBracket]) {
        let midAdvs: Set<String> = ["gia", "mai", "sempre", "ancora", "appena", "mica", "anche", "solo", "piu"]
        let negTails: Set<String> = ["mica", "mai", "niente", "nulla", "nessuno", "piu"]
        for (k, wi) in wordIdxs.enumerated() {
            if let p1 = tokens[wi].primary,
                (p1.lemma == "essere" || p1.lemma == "avere"),
                p1.features["form"] != "ptcp" && p1.features["form"] != "inf"
            {
                appendAuxParticipleBracketIt(
                    tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, p1: p1, midAdvs: midAdvs, out: &out
                )
            } else if tokens[wi].primary?.lemma == "stare" && k + 1 < wordIdxs.count
                && tokens[wordIdxs[k + 1]].primary?.features["form"] == "gerund"
            {
                let wj = wordIdxs[k + 1]
                out.append(
                    ClauseBracket(
                        type: "stare_gerundio", shortLabel: "stare+ger.",
                        label: "Live progressive (\(tokens[wi].raw) \(tokens[wj].raw))",
                        surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                        explanation: "Italian ‘stare + gerundio’ marks an action underway at this exact moment.",
                        startIdx: wi, endIdx: wj
                    )
                )
            } else if ItGrammarRules.foldIt(tokens[wi].raw) == "non" {
                appendNegationBracketIt(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, negTails: negTails, out: &out)
            }
        }
    }

    private func appendAuxParticipleBracketIt(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int,
        p1: UniversalEntry, midAdvs: Set<String>, out: inout [ClauseBracket]
    ) {
        for mOff in (k + 1)..<min(k + 4, wordIdxs.count) {
            let wj = wordIdxs[mOff]
            if midAdvs.contains(ItGrammarRules.foldIt(tokens[wj].raw)) { continue }
            if let p2 = tokens[wj].primary, p2.features["form"] == "ptcp" {
                let isTrap = p1.features["tense"] == "impf"
                let tLbl = isTrap ? "Trapassato prossimo" : "Passato prossimo"
                let why =
                    p1.lemma == "essere"
                    ? "Uses essere because “\(p2.lemma)” is a motion/state/reflexive verb — participle “\(tokens[wj].raw)” agrees with the subject!"
                    : "Uses avere + past participle “\(tokens[wj].raw)” (agrees only with preceding lo/la/li/le/ne!)."
                let surf =
                    mOff > k + 1 ? "\(tokens[wi].raw) … \(tokens[wj].raw)" : "\(tokens[wi].raw) \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: isTrap ? "trapassato_prossimo" : "passato_prossimo",
                        shortLabel: isTrap ? "Trapassato" : "P.Prossimo",
                        label: "\(tLbl) (\(p1.lemma) + \(tokens[wj].raw))", surface: surf,
                        explanation: "\(tLbl): \(why)", startIdx: wi, endIdx: wj
                    )
                )
            }
            break
        }
    }

    private func appendNegationBracketIt(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int,
        negTails: Set<String>, out: inout [ClauseBracket]
    ) {
        for mOff in (k + 1)..<min(k + 6, wordIdxs.count) {
            let wj = wordIdxs[mOff]
            let w2n = ItGrammarRules.foldIt(tokens[wj].raw)
            guard negTails.contains(w2n) else { continue }
            let expl =
                w2n == "mica"
                ? "Colloquial ‘non … mica’ adds lively ‘not at all!’ pushback."
                : "Italian requires pre-verbal ‘non’ together with post-verbal “\(tokens[wj].raw)”!"
            out.append(
                ClauseBracket(
                    type: "negation_bracket", shortLabel: "non…\(tokens[wj].raw.lowercased())",
                    label: "Emphatic / double negation (non … \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) … \(tokens[wj].raw)",
                    explanation: expl, startIdx: wi, endIdx: wj
                )
            )
            break
        }
    }

    func appendRegisterIt(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        regFlags: [UniversalRegisterFlag],
        constructions: inout [ClauseBracket]
    ) -> String {
        let hasFormalLei =
            !wordIdxs.isEmpty
            && wordIdxs.contains(where: { $0 != wordIdxs[0] && Set(["Lei", "La", "Le"]).contains(tokens[$0].raw) })
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let hasTu =
            lemsSeen.contains("tu") || lemsSeen.contains("tuo") || lemsSeen.contains("ti")
            || wordIdxs.contains(where: {
                let f = tokens[$0].primary?.features
                return f?["per"] == "2" && f?["num"] == "sg"
            })
        if hasFormalLei {
            constructions.append(
                ClauseBracket(
                    type: "register_lei", shortLabel: "Lei",
                    label: "Polite singular address (dare del Lei)", surface: "Lei",
                    explanation: "Uses 3rd-person singular Lei / La / Le (+ 3sg verb) for polite respect."
                )
            )
        } else if hasTu {
            constructions.append(
                ClauseBracket(
                    type: "register_tu", shortLabel: "tu",
                    label: "Informal singular address (dare del tu)", surface: "tu",
                    explanation: "Uses informal 2nd-person singular tu among friends, family, or peers."
                )
            )
        }
        if !regFlags.isEmpty { return "chat_slang_detected" }
        if hasFormalLei { return "formal_lei" }
        if hasTu { return "informal_tu" }
        return "standard"
    }
}
