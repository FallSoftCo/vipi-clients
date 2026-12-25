import Foundation

/// Productive Pu’al / Huf’al / nominal suffix trials and clause construction detector for Hebrew (`he`).
enum HeGrammarSyntax {
    private static let constructHeads: Set<String> = [
        "בית", "בתי", "תחנת", "מדינת", "עורכי", "חדרי", "כרטיס", "בני", "אנשי", "ראש"
    ]

    private struct HeSufTrial {
        let stem: String
        let suf: String
        let label: String
        let feats: [String: String]
        let cardId: String
    }

    static func lookupProductive(
        host: HeGrammarAnalyzer,
        stemNorm: String,
        rawDisplay: String
    ) -> UniversalEntry? {
        if let e = tryProductivePual(host: host, stemNorm: stemNorm, rawDisplay: rawDisplay) { return e }
        if let e = tryProductiveHufal(host: host, stemNorm: stemNorm, rawDisplay: rawDisplay) { return e }
        return tryProductiveNominalSuffix(host: host, stemNorm: stemNorm, rawDisplay: rawDisplay)
    }

    private static func tryProductivePual(
        host: HeGrammarAnalyzer,
        stemNorm: String,
        rawDisplay: String
    ) -> UniversalEntry? {
        let chars = Array(stemNorm)
        guard chars.count >= 5 && chars[0] == "מ" && chars[2] == "ו" else { return nil }
        var pSuf = ""
        var pGen = "m"
        var pNum = "sg"
        var corePu = stemNorm
        if stemNorm.hasSuffix("ים") && chars.count >= 7 {
            corePu = HeGrammarRules.fixFinalHe(String(stemNorm.dropLast(2)))
            pSuf = "ים"
            pNum = "pl"
        } else if stemNorm.hasSuffix("ות") && chars.count >= 7 {
            corePu = HeGrammarRules.fixFinalHe(String(stemNorm.dropLast(2)))
            pSuf = "ות"
            pGen = "f"
            pNum = "pl"
        } else if stemNorm.hasSuffix("ת") && chars.count >= 6 {
            corePu = HeGrammarRules.fixFinalHe(String(stemNorm.dropLast()))
            pSuf = "ת"
            pGen = "f"
        }
        let coreChars = Array(corePu)
        guard coreChars.count == 5 else { return nil }
        let c1 = coreChars[1]
        let c23 = String(coreChars[3...])
        let pielCand = HeGrammarRules.fixFinalHe("\(c1)י\(c23)")
        let pualLem = HeGrammarRules.fixFinalHe("\(c1)ו\(c23)")
        guard
            let b = host.heLex(pielCand).first(where: { $0.pos == "verb" })
                ?? host.heLex(HeGrammarRules.fixFinalHe("\(c1)\(c23)")).first(where: {
                    $0.pos == "verb" && $0.subpos.lowercased().contains("pi")
                })
        else { return nil }
        let morphs =
            [MorphemePiece(form: corePu, gloss: "\(b.shortGloss) (Pu'al)", role: "verb")]
            + (!pSuf.isEmpty ? [MorphemePiece(form: pSuf, gloss: "\(pGen).\(pNum)", role: "suffix")] : [])
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: rawDisplay, lemma: pualLem, pos: "verb",
                shortGloss: String("\(b.shortGloss) (pass.)".prefix(18)),
                senses: ["Pu’al passive participle of \(b.lemma) (\(b.shortGloss))"],
                cards: host.helper.cards("he:binyan:pual", "he:tense:PRS"),
                subpos: "Pu'al \(pGen).\(pNum) pres.", morphemes: morphs,
                features: ["binyan": "Pu'al", "voice": "pass", "tense": "pres", "gen": pGen, "num": pNum],
                meta: V2NotesConcepts(
                    extraNote: "Productive Binyan Pu’al passive participle corresponding to Pi’el \(b.lemma).",
                    extraConcepts: ["he:binyanim", "core:passive"]
                )
            )
        )
    }

    private static func tryProductiveHufal(
        host: HeGrammarAnalyzer,
        stemNorm: String,
        rawDisplay: String
    ) -> UniversalEntry? {
        guard stemNorm.count >= 4 && (stemNorm.hasPrefix("הו") || stemNorm.hasPrefix("מו")) else { return nil }
        let isPast = stemNorm.hasPrefix("הו")
        let rules = isPast ? HeGrammarRules.hufPastSuffixes : HeGrammarRules.hufPresSuffixes
        for rule in rules {
            if !rule.suffix.isEmpty && !stemNorm.hasSuffix(rule.suffix) { continue }
            let bodyChars = Array(stemNorm).dropFirst(2).dropLast(rule.suffix.count)
            let cBody = String(bodyChars)
            for hc in buildHifilCandidates(cBody: cBody, suffix: rule.suffix) {
                guard
                    let b = host.heLex(hc).first(where: {
                        $0.pos == "verb" && ($0.subpos.lowercased().contains("hif") || $0.lemma.hasPrefix("ה"))
                    })
                else { continue }
                let hufLem: String
                if b.lemma.hasSuffix("ה") && cBody.count == 3 && cBody.hasSuffix("ת") {
                    hufLem = "הו\(cBody.dropLast())ה"
                } else if b.lemma.hasSuffix("ה") && cBody.count == 2 {
                    hufLem = "הו\(cBody)ה"
                } else {
                    hufLem = HeGrammarRules.fixFinalHe("הו\(cBody)")
                }
                let coreF = HeGrammarRules.fixFinalHe(String(Array(stemNorm).prefix(2 + cBody.count)))
                let morphs =
                    [MorphemePiece(form: coreF, gloss: "\(b.shortGloss) (Huf'al)", role: "verb")]
                    + (!rule.suffix.isEmpty
                        ? [MorphemePiece(form: rule.suffix, gloss: rule.label, role: "suffix")] : [])
                var feats = rule.features
                feats["binyan"] = "Huf'al"
                feats["voice"] = "pass"
                return host.helper.buildEntry(
                    V2EntrySpec(
                        surface: rawDisplay, lemma: hufLem, pos: "verb",
                        shortGloss: String("\(b.shortGloss) (pass.)".prefix(18)),
                        senses: ["Huf’al passive of \(b.lemma) (\(b.shortGloss))"],
                        cards: host.helper.cards("he:binyan:hufal", isPast ? "he:tense:PST" : "he:tense:PRS"),
                        subpos: "Huf'al \(rule.label)", morphemes: morphs, features: feats,
                        meta: V2NotesConcepts(
                            extraNote: "Productive Binyan Huf’al passive corresponding to Hif’il \(b.lemma).",
                            extraConcepts: ["he:binyanim", "core:passive"]
                        )
                    )
                )
            }
        }
        return nil
    }

    private static func buildHifilCandidates(cBody: String, suffix: String) -> [String] {
        let cs = Array(cBody)
        if cs.count == 3 {
            var list = [
                HeGrammarRules.fixFinalHe("ה\(cs[0])\(cs[1])י\(cs[2])"),
                HeGrammarRules.fixFinalHe("ה\(cBody)")
            ]
            if suffix == "ה" && cBody.hasSuffix("ת") {
                list.append("ה\(cBody.dropLast())ה")
            }
            return list
        }
        if cs.count == 2 {
            return [
                HeGrammarRules.fixFinalHe("ה\(cs[0])י\(cs[1])"),
                HeGrammarRules.fixFinalHe("הו\(cs[0])י\(cs[1])"),
                "ה\(cBody)ה"
            ]
        }
        return []
    }

    private static func tryProductiveNominalSuffix(
        host: HeGrammarAnalyzer,
        stemNorm: String,
        rawDisplay: String
    ) -> UniversalEntry? {
        guard stemNorm.count >= 4 else { return nil }
        for tr in buildNominalTrials(stemNorm) where tr.stem.count >= 2 {
            guard let b = host.heLex(tr.stem).first(where: { Set(["noun", "adj", "verb"]).contains($0.pos) }) else {
                continue
            }
            let cl = host.enrichCardsHe(host.helper.cards(tr.cardId), norm: stemNorm, pos: b.pos)
            let extraC = tr.feats["state"] == "construct" ? "he:smikhut_construct" : "core:plural"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: rawDisplay, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                    subpos: tr.label,
                    morphemes: [
                        MorphemePiece(form: tr.stem, gloss: b.shortGloss, role: b.pos),
                        MorphemePiece(form: tr.suf, gloss: tr.label, role: "suffix")
                    ],
                    features: tr.feats,
                    meta: V2NotesConcepts(
                        extraNote: "Inflected form (\(tr.label)) of \(b.lemma).",
                        extraConcepts: [extraC]
                    )
                )
            )
        }
        return nil
    }

    private static func buildNominalTrials(_ stemNorm: String) -> [HeSufTrial] {
        var trials: [HeSufTrial] = []
        if stemNorm.hasSuffix("יים") && stemNorm.count >= 5 {
            let base = String(stemNorm.dropLast(3))
            trials.append(
                HeSufTrial(
                    stem: HeGrammarRules.fixFinalHe(base), suf: "יים", label: "dual", feats: ["num": "du"],
                    cardId: "he:pos:noun"))
            trials.append(
                HeSufTrial(stem: base + "ה", suf: "יים", label: "dual", feats: ["num": "du"], cardId: "he:pos:noun"))
        }
        if stemNorm.hasSuffix("ים") {
            let st = HeGrammarRules.fixFinalHe(String(stemNorm.dropLast(2)))
            trials.append(
                HeSufTrial(stem: st, suf: "ים", label: "m.pl", feats: ["num": "pl", "gen": "m"], cardId: "he:pos:noun"))
            if st.hasSuffix("י") {
                trials.append(
                    HeSufTrial(
                        stem: HeGrammarRules.fixFinalHe(String(st.dropLast())), suf: "ים",
                        label: "m.pl", feats: ["num": "pl"], cardId: "he:pos:adj"
                    )
                )
            }
        }
        if stemNorm.hasSuffix("ות") {
            let stRaw = String(stemNorm.dropLast(2))
            trials.append(
                HeSufTrial(
                    stem: stRaw + "ה", suf: "ות", label: "f.pl", feats: ["num": "pl", "gen": "f"], cardId: "he:pos:noun"
                ))
            trials.append(
                HeSufTrial(
                    stem: HeGrammarRules.fixFinalHe(stRaw), suf: "ות", label: "f.pl", feats: ["num": "pl", "gen": "f"],
                    cardId: "he:pos:noun"))
            trials.append(
                HeSufTrial(
                    stem: stRaw + "ת", suf: "ות", label: "f.pl", feats: ["num": "pl", "gen": "f"], cardId: "he:pos:noun"
                ))
        }
        if stemNorm.hasSuffix("י") {
            trials.append(
                HeSufTrial(
                    stem: HeGrammarRules.fixFinalHe(String(stemNorm.dropLast())), suf: "י",
                    label: "pl construct / 1sg", feats: ["state": "construct", "num": "pl"], cardId: "he:constr:smikhut"
                )
            )
        }
        if stemNorm.hasSuffix("ת") {
            let base = String(stemNorm.dropLast())
            trials.append(
                HeSufTrial(
                    stem: base + "ה", suf: "ת", label: "f. construct", feats: ["state": "construct", "gen": "f"],
                    cardId: "he:constr:smikhut"))
            trials.append(
                HeSufTrial(
                    stem: HeGrammarRules.fixFinalHe(base), suf: "ת", label: "f.sg", feats: ["gen": "f"],
                    cardId: "he:pos:adj"))
        }
        if stemNorm.hasSuffix("ה") {
            trials.append(
                HeSufTrial(
                    stem: HeGrammarRules.fixFinalHe(String(stemNorm.dropLast())), suf: "ה",
                    label: "f.sg / directional", feats: ["gen": "f"], cardId: "he:pos:adj"
                )
            )
        }
        return trials
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let p1 = tokens[wi].primary
            let w1n = HeGrammarRules.foldHe(tokens[wi].raw)
            let feats1 = p1?.features ?? [:]
            let prefs = feats1["prefixes"] ?? ""
            if !prefs.isEmpty && (prefs.contains("+") || (p1?.morphemes.count ?? 0) >= 3) {
                let expl =
                    (p1?.extraNote.isEmpty == false)
                    ? (p1?.extraNote ?? "")
                    : "Multiple מש״ה וכל״ב prefixes attached directly to \(p1?.lemma ?? "")."
                out.append(
                    ClauseBracket(
                        type: "proclitic_chain", shortLabel: "prefixes",
                        label: "Stacked proclitic prefixes (\(tokens[wi].raw))",
                        surface: tokens[wi].raw, explanation: expl, startIdx: wi, endIdx: wi
                    )
                )
            }
            if k + 1 < wordIdxs.count {
                appendPairConstructionHe(
                    tokens: tokens, wi: wi, wj: wordIdxs[k + 1], w1n: w1n, p1: p1, feats1: feats1, out: &out
                )
            }
        }
        return out
    }

    private static func appendPairConstructionHe(
        tokens: [UniversalToken], wi: Int, wj: Int, w1n: String,
        p1: UniversalEntry?, feats1: [String: String], out: inout [ClauseBracket]
    ) {
        let p2 = tokens[wj].primary
        let w2n = HeGrammarRules.foldHe(tokens[wj].raw)
        if w1n == "את" && feats1["def_obj"] == "yes" {
            out.append(
                ClauseBracket(
                    type: "et_definite_object", shortLabel: "את + def",
                    label: "Definite direct object (את \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation: "Untranslatable אֶת marks “\(tokens[wj].raw)” as a definite direct object.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        if w1n == "יש" || w1n == "אין" {
            let isPoss = p2?.lemma == "ל" || w2n.hasPrefix("ל")
            if isPoss {
                out.append(
                    ClauseBracket(
                        type: "yesh_ein_possession", shortLabel: "יש/אין+ל",
                        label: "Possessive construction (\(tokens[wi].raw) \(tokens[wj].raw))",
                        surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                        explanation:
                            "Hebrew expresses “have / don’t have” via \(w1n) + ל־ (“\(tokens[wi].raw) \(tokens[wj].raw)”).",
                        startIdx: wi, endIdx: wj
                    )
                )
            } else {
                out.append(
                    ClauseBracket(
                        type: "yesh_ein_existential", shortLabel: "יש/אין",
                        label: "Existential predicate (\(tokens[wi].raw) \(tokens[wj].raw))",
                        surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                        explanation: "“\(tokens[wi].raw)” asserts or negates existence (“there is / there is no”).",
                        startIdx: wi, endIdx: wj
                    )
                )
            }
        }
        if w1n == "אל" && feats1["mood"] == "prohibitive" {
            out.append(
                ClauseBracket(
                    type: "al_prohibitive", shortLabel: "אל+fut",
                    label: "Negative command (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Hebrew forms negative commands with אַל + 2nd-person future verb (never לֹא + imperative!).",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        let isCons1 =
            feats1["state"] == "construct"
            || constructHeads.contains(w1n)
            || (p1?.pos == "noun" && !w1n.hasPrefix("ה") && w1n.hasSuffix("ת") && (p1?.lemma.hasSuffix("ה") ?? false))
        if isCons1 && (p2?.pos == "noun" || p2?.pos == "propn") && !w1n.hasPrefix("ה") {
            let tail = w2n.hasPrefix("ה") ? " (definite via ה־ on the second noun!)." : "."
            out.append(
                ClauseBracket(
                    type: "smikhut_construct", shortLabel: "סמיכות",
                    label: "Construct chain / smikhut (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation: "Smikhut links construct “\(tokens[wi].raw)” directly to “\(tokens[wj].raw)”\(tail)",
                    startIdx: wi, endIdx: wj
                )
            )
        }
    }
}
