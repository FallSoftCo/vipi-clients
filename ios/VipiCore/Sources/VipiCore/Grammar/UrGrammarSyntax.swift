import Foundation

/// Clause-level construction & آداب register detector for Urdu (`ur`).
enum UrGrammarSyntax {
    private static let cpLeads: Set<String> = ["کے", "کی", "میرے", "تمہارے", "ہمارے"]
    private static let nonLightHosts: Set<String> = ["میں", "تم", "آپ", "یہ", "وہ", "ہم", "آج", "کل"]

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        var neWi = -1
        for (k, wi) in wordIdxs.enumerated() {
            let p1 = tokens[wi].primary
            let w1n = UrGrammarRules.foldUr(tokens[wi].raw)
            let f1 = p1?.features ?? [:]
            if w1n == "نے" { neWi = k > 0 ? wordIdxs[k - 1] : wi }
            if f1["aspect"] == "pfv", let p1, p1.pos == "verb", neWi >= 0 && neWi < wi {
                out.append(
                    ClauseBracket(
                        type: "ergative_ne_agreement", shortLabel: "نے + obj-verb",
                        label: "Ergative نے past agreement (\(tokens[neWi].raw) نے … \(tokens[wi].raw))",
                        surface: "\(tokens[neWi].raw) نے … \(tokens[wi].raw)",
                        explanation:
                            "Ergative نے blocks subject agreement, so perfective “\(tokens[wi].raw)” (\(p1.lemma)) agrees with the unmarked direct object.",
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
        let w2n = UrGrammarRules.foldUr(tokens[wj].raw)

        if f1["izafat"] == "yes" {
            out.append(
                ClauseBracket(
                    type: "perso_arabic_izafat", shortLabel: "اضافت (-e)",
                    label: "Perso-Arabic izafat (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Head-first Perso-Arabic izafat (-e) links “\(tokens[wi].raw)” directly to “\(tokens[wj].raw)”.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        if cpLeads.contains(w1n) && UrGrammarRules.compoundPostpTailsUr.contains(w2n) {
            let endWi =
                ((w2n == "بارے" || w2n == "وجہ") && k + 2 < wordIdxs.count
                    && Set(["میں", "سے"]).contains(UrGrammarRules.foldUr(tokens[wordIdxs[k + 2]].raw)))
                ? wordIdxs[k + 2] : wj
            let surfCp = tokens[wi...endWi].filter { $0.kind == "word" }.map(\.raw).joined(separator: " ")
            out.append(
                ClauseBracket(
                    type: "compound_postposition", shortLabel: "کے + postp",
                    label: "Compound postposition (\(surfCp))", surface: surfCp,
                    explanation: "Two-part Urdu postposition “\(surfCp)” governing the oblique case.",
                    startIdx: wi, endIdx: endWi
                )
            )
        }
        if f1["case"] == "obl" && Set(["noun", "adj", "det"]).contains(p1?.pos ?? "")
            && UrGrammarRules.postpositionsUr.contains(w2n)
        {
            out.append(
                ClauseBracket(
                    type: "oblique_postposition", shortLabel: "obl + postp",
                    label: "Oblique stem before postposition (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Postposition “\(tokens[wj].raw)” shifts “\(tokens[wi].raw)” (\(p1?.lemma ?? "")) into its oblique form.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        appendVerbAndLightConstructions(
            tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, wj: wj,
            w1n: w1n, w2n: w2n, p1: p1, p2: p2, f1: f1, out: &out
        )
    }

    private static func appendVerbAndLightConstructions(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, wj: Int,
        w1n: String, w2n: String, p1: UniversalEntry?, p2: UniversalEntry?,
        f1: [String: String], out: inout [ClauseBracket]
    ) {
        if p1?.pos == "verb" && Set(["گا", "گی", "گے"]).contains(w2n) {
            out.append(
                ClauseBracket(
                    type: "future_ga", shortLabel: "subj + گا",
                    label: "Spaced future construction (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Urdu writes agreeing future marker “\(tokens[wj].raw)” as a separate word after subjunctive “\(tokens[wi].raw)”.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        if p1?.pos == "verb" && Set(["رہا", "رہی", "رہے"]).contains(w2n) {
            let endWi =
                (k + 2 < wordIdxs.count && tokens[wordIdxs[k + 2]].primary?.lemma == "ہونا")
                ? wordIdxs[k + 2] : wj
            let surfPr = tokens[wi...endWi].filter { $0.kind == "word" }.map(\.raw).joined(separator: " ")
            out.append(
                ClauseBracket(
                    type: "progressive_raha", shortLabel: "رہا prog.",
                    label: "Progressive aspect (\(surfPr))", surface: surfPr,
                    explanation:
                        "Bare verb stem “\(tokens[wi].raw)” + agreeing “\(tokens[wj].raw)” marks live ongoing action.",
                    startIdx: wi, endIdx: endWi
                )
            )
        }
        appendModalPassiveOrLight(
            tokens: tokens, wi: wi, wj: wj, w1n: w1n, w2n: w2n, p1: p1, p2: p2, f1: f1, out: &out
        )
    }

    private static func appendModalPassiveOrLight(
        tokens: [UniversalToken], wi: Int, wj: Int, w1n: String, w2n: String,
        p1: UniversalEntry?, p2: UniversalEntry?, f1: [String: String], out: inout [ClauseBracket]
    ) {
        if p1?.pos == "verb" && f1["form"] == "stem", let lem2 = p2?.lemma,
            UrGrammarRules.modalLemmasUr.contains(lem2)
        {
            out.append(
                ClauseBracket(
                    type: "modal_sakna_chukna", shortLabel: "stem+modal",
                    label: "Modal construction (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation: "Bare stem “\(tokens[wi].raw)” + modal “\(lem2)” (“\(tokens[wj].raw)”).",
                    startIdx: wi, endIdx: wj
                )
            )
        } else if p1?.pos == "verb" && f1["aspect"] == "pfv" && p2?.lemma == "جانا" {
            out.append(
                ClauseBracket(
                    type: "passive_jana", shortLabel: "passive",
                    label: "Passive voice (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Perfective participle “\(tokens[wi].raw)” + جانا (“\(tokens[wj].raw)”) forms the Urdu passive.",
                    startIdx: wi, endIdx: wj
                )
            )
        } else if let p1, p1.pos == "verb",
            (f1["form"] == "stem" || UrGrammarRules.foldUr(p1.lemma) == "\(w1n)نا"),
            let lem2 = p2?.lemma, UrGrammarRules.vectorLemmasUr.contains(lem2)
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
        } else if (p1?.pos == "noun" || p1?.pos == "adj") && !nonLightHosts.contains(w1n)
            && f1["izafat"] == nil && p2?.pos == "verb", let lem2 = p2?.lemma,
            UrGrammarRules.lightVerbsUr.contains(lem2)
        {
            out.append(
                ClauseBracket(
                    type: "compound_light_verb", shortLabel: "مرکب فعل",
                    label: "Compound light verb (\(tokens[wi].raw) + \(lem2))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Noun/adjective “\(tokens[wi].raw)” pairs with light verb “\(lem2)” (“\(tokens[wj].raw)”).",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        if p1?.pos == "verb" && w1n.hasSuffix("نا")
            && (Set(["چاہیے", "پڑنا"]).contains(p2?.lemma ?? "") || Set(["ہے", "تھا"]).contains(w2n))
        {
            out.append(
                ClauseBracket(
                    type: "dative_compulsion", shortLabel: "کو + -نا",
                    label: "Obligation / advice (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Dative کو subject + infinitive “\(tokens[wi].raw)” + “\(tokens[wj].raw)” expresses ‘should / have to’.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
    }
}
