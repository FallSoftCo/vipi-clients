import Foundation

/// Clause-level construction & register bracket detector for Hindi (`hi`).
enum HiGrammarSyntax {
    private static let cpLeads: Set<String> = ["के", "की", "मेरे", "तुम्हारे", "आपके", "उसके", "हमारे"]

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        var neWi = -1
        for (k, wi) in wordIdxs.enumerated() {
            let p1 = tokens[wi].primary
            let w1n = HiGrammarRules.foldHi(tokens[wi].raw)
            let f1 = p1?.features ?? [:]
            if w1n == "ने" || f1["case"] == "erg" {
                neWi = (w1n == "ने" && k > 0) ? wordIdxs[k - 1] : wi
            }
            if f1["aspect"] == "pfv", let p1, p1.pos == "verb", neWi >= 0 && neWi < wi {
                out.append(
                    ClauseBracket(
                        type: "ergative_ne_agreement", shortLabel: "ने + obj-verb",
                        label: "Ergative ने past agreement (\(tokens[neWi].raw) … \(tokens[wi].raw))",
                        surface: "\(tokens[neWi].raw) … \(tokens[wi].raw)",
                        explanation:
                            "Ergative ने blocks agreement with the subject, so perfective “\(tokens[wi].raw)” (\(p1.lemma)) agrees with the unmarked direct object (or defaults to m.sg).",
                        startIdx: neWi, endIdx: wi
                    )
                )
                neWi = -1
            }
            if k + 1 < wordIdxs.count {
                appendPairConstructions(
                    tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, w1n: w1n, p1: p1, f1: f1, out: &out
                )
            }
        }
        return out
    }

    private static func appendPairConstructions(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int,
        w1n: String, p1: UniversalEntry?, f1: [String: String], out: inout [ClauseBracket]
    ) {
        let wj = wordIdxs[k + 1]
        let p2 = tokens[wj].primary
        let w2n = HiGrammarRules.foldHi(tokens[wj].raw)

        if cpLeads.contains(w1n) && HiGrammarRules.compoundPostpTailsHi.contains(w2n) {
            let endWi =
                (Set(["बारे", "संबंध", "वजह"]).contains(w2n) && k + 2 < wordIdxs.count
                    && Set(["में", "से"]).contains(HiGrammarRules.foldHi(tokens[wordIdxs[k + 2]].raw)))
                ? wordIdxs[k + 2] : wj
            let surfCp = tokens[wi...endWi].filter { $0.kind == "word" }.map(\.raw).joined(separator: " ")
            out.append(
                ClauseBracket(
                    type: "compound_postposition", shortLabel: "के + postp",
                    label: "Compound postposition (\(surfCp))", surface: surfCp,
                    explanation:
                        "Multi-word Hindi postposition “\(surfCp)” putting the preceding noun phrase in the oblique case.",
                    startIdx: wi, endIdx: endWi
                )
            )
        }
        if f1["case"] == "obl" && Set(["noun", "adj", "det"]).contains(p1?.pos ?? "")
            && HiGrammarRules.postpositionsHi.contains(w2n)
        {
            out.append(
                ClauseBracket(
                    type: "oblique_postposition", shortLabel: "obl + postp",
                    label: "Oblique stem before postposition (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Postposition “\(tokens[wj].raw)” triggers the oblique form “\(tokens[wi].raw)” (from \(p1?.lemma ?? "")).",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        appendVerbPairConstructions(
            tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, wj: wj,
            w1n: w1n, w2n: w2n, p1: p1, p2: p2, f1: f1, out: &out
        )
    }

    private static func appendVerbPairConstructions(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, wj: Int,
        w1n: String, w2n: String, p1: UniversalEntry?, p2: UniversalEntry?,
        f1: [String: String], out: inout [ClauseBracket]
    ) {
        guard let p1, p1.pos == "verb" else { return }
        if Set(["रहा", "रही", "रहे"]).contains(w2n) {
            let endWi =
                (k + 2 < wordIdxs.count && tokens[wordIdxs[k + 2]].primary?.lemma == "होना")
                ? wordIdxs[k + 2] : wj
            let surfPr = tokens[wi...endWi].filter { $0.kind == "word" }.map(\.raw).joined(separator: " ")
            out.append(
                ClauseBracket(
                    type: "progressive_raha", shortLabel: "रहा prog.",
                    label: "Progressive aspect (\(surfPr))", surface: surfPr,
                    explanation:
                        "Bare verb stem “\(tokens[wi].raw)” + agreeing “\(tokens[wj].raw)” marks an action happening right now.",
                    startIdx: wi, endIdx: endWi
                )
            )
        }
        if f1["form"] == "stem", let lem2 = p2?.lemma, HiGrammarRules.modalLemmasHi.contains(lem2) {
            out.append(
                ClauseBracket(
                    type: "modal_sakna_chukna", shortLabel: "stem+modal",
                    label: "Modal construction (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation: "Bare stem “\(tokens[wi].raw)” + modal “\(lem2)” (“\(tokens[wj].raw)”).",
                    startIdx: wi, endIdx: wj
                )
            )
        } else if f1["aspect"] == "pfv" && p2?.lemma == "जाना" {
            out.append(
                ClauseBracket(
                    type: "passive_jana", shortLabel: "passive",
                    label: "Passive voice (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Perfective participle “\(tokens[wi].raw)” + जाना (“\(tokens[wj].raw)”) forms the Hindi passive.",
                    startIdx: wi, endIdx: wj
                )
            )
        } else if (f1["form"] == "stem" || HiGrammarRules.foldHi(p1.lemma) == "\(w1n)ना"),
            let lem2 = p2?.lemma, HiGrammarRules.vectorLemmasHi.contains(lem2)
        {
            out.append(
                ClauseBracket(
                    type: "vector_compound_verb", shortLabel: "vector verb",
                    label: "Vector compound verb (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Bare stem “\(tokens[wi].raw)” + vector verb “\(lem2)” (“\(tokens[wj].raw)”) shades completion/direction.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        if w1n.hasSuffix("ना")
            && (Set(["चाहिए", "पड़ना"]).contains(p2?.lemma ?? "") || Set(["है", "था", "होगा"]).contains(w2n))
        {
            out.append(
                ClauseBracket(
                    type: "dative_compulsion", shortLabel: "को + -ना",
                    label: "Obligation / advice (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Dative को experiencer + infinitive “\(tokens[wi].raw)” + “\(tokens[wj].raw)” expresses ‘should / have to’.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
    }
}
