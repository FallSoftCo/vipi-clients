import Foundation

/// Separable phrasal verb, semi-modal, aspect, passive, and do-support detector for English (`en`).
struct EnGrammarSyntax {
    let host: EnGrammarAnalyzer
    let phrasalMap: [String: [V2PhrasalRule]]

    private let perfMid: Set<String> = ["not", "n't", "already", "never", "ever", "just", "also", "always", "still"]
    private let beMid: Set<String> = ["not", "n't", "already", "still", "just", "currently", "now"]

    func detectConstructions(tokens: inout [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        detectPhrasalVerbs(tokens: &tokens, wordIdxs: wordIdxs, out: &out)
        detectSemiModals(tokens: tokens, wordIdxs: wordIdxs, out: &out)
        detectAspectPassiveAndDo(tokens: tokens, wordIdxs: wordIdxs, out: &out)
        return out
    }

    private func detectPhrasalVerbs(tokens: inout [UniversalToken], wordIdxs: [Int], out: inout [ClauseBracket]) {
        var usedParticles = Set<Int>()
        for (k, wi) in wordIdxs.enumerated() {
            guard let p = tokens[wi].primary else { continue }
            let vLem = p.lemma.lowercased()
            guard p.pos == "verb", let rules = phrasalMap[vLem] else { continue }
            for rule in rules {
                guard
                    let (endWi, wasSplit) = matchPhrasalRule(
                        tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, rule: rule),
                    usedParticles.insert(endWi).inserted
                else { continue }
                applyPhrasalUpgrade(
                    tokens: &tokens, wi: wi, endWi: endWi, vLem: vLem,
                    verbPrimary: p, rule: rule, wasSplit: wasSplit, out: &out
                )
                break
            }
        }
    }

    private func applyPhrasalUpgrade(
        tokens: inout [UniversalToken],
        wi: Int,
        endWi: Int,
        vLem: String,
        verbPrimary: UniversalEntry,
        rule: V2PhrasalRule,
        wasSplit: Bool,
        out: inout [ClauseBracket]
    ) {
        let pvCard = host.helper.store.cards[rule.cardId]
        if let partP = tokens[endWi].primary,
            rule.partWords.count == 1,
            EnGrammarRules.phrasalParticles.contains(rule.partWords[0])
        {
            let updCards =
                (pvCard != nil && !partP.cards.contains(where: { $0.cardId == rule.cardId }))
                ? [pvCard!] + partP.cards : partP.cards
            let upgraded = UniversalEntry(
                surface: partP.surface, reading: partP.reading, shortGloss: partP.shortGloss,
                senses: partP.senses, lemma: partP.lemma, pos: "part", subpos: "phrasal particle",
                morphemes: partP.morphemes, features: partP.features, paradigm: partP.paradigm,
                chars: partP.chars, extraNote: partP.extraNote, cards: updCards,
                conceptIds: partP.conceptIds, wiktUsageNotes: partP.wiktUsageNotes,
                registerTag: partP.registerTag
            )
            let oldTok = tokens[endWi]
            tokens[endWi] = UniversalToken(
                kind: oldTok.kind, raw: oldTok.raw, startUtf16: oldTok.startUtf16,
                endUtf16: oldTok.endUtf16, resolved: oldTok.resolved,
                chatNotes: oldTok.chatNotes, primary: upgraded
            )
        }
        if let pvCard, !verbPrimary.cards.contains(where: { $0.cardId == rule.cardId }) {
            let upgradedV = UniversalEntry(
                surface: verbPrimary.surface, reading: verbPrimary.reading, shortGloss: verbPrimary.shortGloss,
                senses: verbPrimary.senses, lemma: verbPrimary.lemma, pos: verbPrimary.pos,
                subpos: verbPrimary.subpos, morphemes: verbPrimary.morphemes, features: verbPrimary.features,
                paradigm: verbPrimary.paradigm, chars: verbPrimary.chars, extraNote: verbPrimary.extraNote,
                cards: [pvCard] + verbPrimary.cards, conceptIds: verbPrimary.conceptIds,
                wiktUsageNotes: verbPrimary.wiktUsageNotes, registerTag: verbPrimary.registerTag
            )
            let oldV = tokens[wi]
            tokens[wi] = UniversalToken(
                kind: oldV.kind, raw: oldV.raw, startUtf16: oldV.startUtf16,
                endUtf16: oldV.endUtf16, resolved: oldV.resolved,
                chatNotes: oldV.chatNotes, primary: upgradedV
            )
        }
        let joinedPart = rule.partWords.joined(separator: " ")
        let disp = wasSplit ? "\(tokens[wi].raw) … \(joinedPart)" : "\(tokens[wi].raw) \(joinedPart)"
        let expl =
            wasSplit
            ? "Separable phrasal verb “\(vLem) \(joinedPart)” (\(rule.gloss)) split around its object!"
            : "Phrasal verb “\(vLem) \(joinedPart)” meaning “\(rule.gloss)”."
        out.append(
            ClauseBracket(
                type: "phrasal_verb",
                shortLabel: wasSplit ? "phrasal (split)" : "phrasal verb",
                label: "Phrasal verb (\(vLem) \(joinedPart) = \(rule.gloss))",
                surface: disp, explanation: expl, startIdx: wi, endIdx: endWi
            )
        )
    }

    private func matchPhrasalRule(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, rule: V2PhrasalRule
    ) -> (Int, Bool)? {
        let plen = rule.partWords.count
        if k + plen < wordIdxs.count {
            let adj = (0..<plen).map { EnGrammarRules.foldEn(tokens[wordIdxs[k + 1 + $0]].raw) }
            if adj == rule.partWords { return (wordIdxs[k + plen], false) }
        }
        guard rule.isSeparable && plen == 1 else { return nil }
        for gap in 1...4 {
            if k + 1 + gap >= wordIdxs.count { break }
            let candWi = wordIdxs[k + 1 + gap]
            if tokens[(wi + 1)..<candWi].contains(where: { $0.kind == "punct" }) { break }
            if let midPos = tokens[wordIdxs[k + gap]].primary?.pos,
                Set(["verb", "aux", "conj", "conj_sub"]).contains(midPos)
            {
                break
            }
            if EnGrammarRules.foldEn(tokens[candWi].raw) == rule.partWords[0] {
                let nxtAfter =
                    (k + 2 + gap < wordIdxs.count)
                    ? EnGrammarRules.foldEn(tokens[wordIdxs[k + 2 + gap]].raw) : ""
                let firstObjPron =
                    EnGrammarRules.objPron.contains(EnGrammarRules.foldEn(tokens[wordIdxs[k + 1]].raw))
                    && gap == 1
                if firstObjPron || nxtAfter.isEmpty || !EnGrammarRules.detLike.contains(nxtAfter) {
                    return (candWi, true)
                }
            }
        }
        return nil
    }

    private func detectSemiModals(tokens: [UniversalToken], wordIdxs: [Int], out: inout [ClauseBracket]) {
        guard wordIdxs.count >= 3 else { return }
        for k in 0..<(wordIdxs.count - 2) {
            let wi1 = wordIdxs[k]
            let wi2 = wordIdxs[k + 1]
            let wi3 = wordIdxs[k + 2]
            let w1 = EnGrammarRules.foldEn(tokens[wi1].raw)
            let w2 = EnGrammarRules.foldEn(tokens[wi2].raw)
            let prevLem = k > 0 ? (tokens[wordIdxs[k - 1]].primary?.lemma ?? "") : ""
            if w1 == "used" && w2 == "to" {
                if prevLem == "be" || prevLem == "get" || EnGrammarRules.foldEn(tokens[wi3].raw).hasSuffix("ing") {
                    out.append(
                        ClauseBracket(
                            type: "be_used_to", shortLabel: "accustomed",
                            label: "Accustomed to (be/get used to + noun/-ing)",
                            surface: "\(tokens[wi1].raw) to \(tokens[wi3].raw)",
                            explanation: "After be/get, ‘used to’ means ‘accustomed to’ (+ noun or -ing).",
                            startIdx: wi1, endIdx: wi3
                        )
                    )
                } else if host.canBeBaseVerb(tokens[wi3].raw) {
                    out.append(
                        ClauseBracket(
                            type: "semi_modal", shortLabel: "used to",
                            label: "Past habit semi-modal (used to \(tokens[wi3].raw))",
                            surface: "used to \(tokens[wi3].raw)",
                            explanation: "‘used to + bare verb’ marks a past habit or state no longer true now.",
                            startIdx: wi1, endIdx: wi3
                        )
                    )
                }
            } else if (w1 == "had" || w1 == "'d") && w2 == "better" {
                out.append(
                    ClauseBracket(
                        type: "semi_modal", shortLabel: "had better",
                        label: "Strong warning semi-modal (\(tokens[wi1].raw) better)",
                        surface: "\(tokens[wi1].raw) better \(tokens[wi3].raw)",
                        explanation: "‘had better + bare verb’ gives urgent advice warning of bad consequences.",
                        startIdx: wi1, endIdx: wi3
                    )
                )
            } else if (w1 == "would" || w1 == "'d") && w2 == "rather" {
                out.append(
                    ClauseBracket(
                        type: "semi_modal", shortLabel: "would rather",
                        label: "Preference semi-modal (\(tokens[wi1].raw) rather)",
                        surface: "\(tokens[wi1].raw) rather \(tokens[wi3].raw)",
                        explanation: "‘would rather + bare verb’ expresses direct preference.",
                        startIdx: wi1, endIdx: wi3
                    )
                )
            }
        }
    }

    private func detectAspectPassiveAndDo(tokens: [UniversalToken], wordIdxs: [Int], out: inout [ClauseBracket]) {
        var perfProgCovered = Set<Int>()
        for (k, wi) in wordIdxs.enumerated() {
            guard let p1 = tokens[wi].primary else { continue }
            if p1.lemma == "have" && p1.pos == "aux" {
                appendHaveConstruction(
                    tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, covered: &perfProgCovered, out: &out)
            } else if p1.lemma == "be" && !perfProgCovered.contains(wi) && k + 1 < wordIdxs.count {
                var m = k + 1
                while m < min(k + 3, wordIdxs.count) && beMid.contains(EnGrammarRules.foldEn(tokens[wordIdxs[m]].raw)) {
                    m += 1
                }
                if m < wordIdxs.count {
                    appendBeConstruction(tokens: tokens, wordIdxs: wordIdxs, wi: wi, m: m, out: &out)
                }
            } else if p1.lemma == "do" && p1.pos == "aux" {
                appendDoSupportConstruction(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
            }
        }
    }

    private func appendHaveConstruction(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int,
        covered: inout Set<Int>, out: inout [ClauseBracket]
    ) {
        var m = k + 1
        while m < min(k + 4, wordIdxs.count) && perfMid.contains(EnGrammarRules.foldEn(tokens[wordIdxs[m]].raw)) {
            m += 1
        }
        guard m < wordIdxs.count else { return }
        let wj = wordIdxs[m]
        if EnGrammarRules.foldEn(tokens[wj].raw) == "been" && m + 1 < wordIdxs.count
            && EnGrammarRules.foldEn(tokens[wordIdxs[m + 1]].raw).hasSuffix("ing")
        {
            let wk = wordIdxs[m + 1]
            covered.formUnion([wi, wj, wk])
            out.append(
                ClauseBracket(
                    type: "present_perfect_continuous", shortLabel: "have been -ing",
                    label: "Perfect continuous (\(tokens[wi].raw) … been \(tokens[wk].raw))",
                    surface: "\(tokens[wi].raw) been \(tokens[wk].raw)",
                    explanation: "‘have/has been + -ing’ links ongoing duration from the past right up to now!",
                    startIdx: wi, endIdx: wk
                )
            )
        } else if host.isPastParticiple(tokens[wj].raw) {
            let isPp = Set(["had", "'d"]).contains(EnGrammarRules.foldEn(tokens[wi].raw))
            let surf = m > k + 1 ? "\(tokens[wi].raw) … \(tokens[wj].raw)" : "\(tokens[wi].raw) \(tokens[wj].raw)"
            out.append(
                ClauseBracket(
                    type: isPp ? "past_perfect" : "present_perfect",
                    shortLabel: isPp ? "had + V3" : "have + V3",
                    label: "\(isPp ? "Past" : "Present") perfect (\(tokens[wi].raw) + \(tokens[wj].raw))",
                    surface: surf,
                    explanation: isPp
                        ? "Past perfect (‘had + V3’) precedes another past event."
                        : "Present perfect (‘have/has + V3’) links a past event or duration to now.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
    }

    private func appendDoSupportConstruction(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, out: inout [ClauseBracket]
    ) {
        for m in (k + 1)..<min(k + 4, wordIdxs.count) {
            let wj = wordIdxs[m]
            let w2n = EnGrammarRules.foldEn(tokens[wj].raw)
            if w2n == "not" || w2n == "n't" || EnGrammarRules.subjPron.contains(w2n)
                || EnGrammarRules.detLike.contains(w2n)
            {
                continue
            }
            if tokens[wj].primary?.pos == "verb" {
                out.append(
                    ClauseBracket(
                        type: "do_support", shortLabel: "do-support",
                        label: "Do-support bracket (\(tokens[wi].raw) … \(tokens[wj].raw))",
                        surface: "\(tokens[wi].raw) … \(tokens[wj].raw)",
                        explanation:
                            "Helper “\(tokens[wi].raw)” carries tense/negation/question while “\(tokens[wj].raw)” stays in bare base form!",
                        startIdx: wi, endIdx: wj
                    )
                )
            }
            break
        }
    }

    private func appendBeConstruction(
        tokens: [UniversalToken], wordIdxs: [Int], wi: Int, m: Int, out: inout [ClauseBracket]
    ) {
        let wj = wordIdxs[m]
        let p2 = tokens[wj].primary
        let w2n = EnGrammarRules.foldEn(tokens[wj].raw)
        if w2n == "being" && m + 1 < wordIdxs.count && host.isPastParticiple(tokens[wordIdxs[m + 1]].raw) {
            let wk = wordIdxs[m + 1]
            out.append(
                ClauseBracket(
                    type: "passive_voice", shortLabel: "passive prog.",
                    label: "Progressive passive (\(tokens[wi].raw) being \(tokens[wk].raw))",
                    surface: "\(tokens[wi].raw) being \(tokens[wk].raw)",
                    explanation: "Ongoing passive (‘be + being + past participle’).",
                    startIdx: wi, endIdx: wk
                )
            )
        } else if p2?.features["form"] == "ing" && p2?.pos == "verb" {
            out.append(
                ClauseBracket(
                    type: "progressive", shortLabel: "be + -ing",
                    label: "Progressive aspect (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation: "‘be + -ing’ marks an action underway right now.",
                    startIdx: wi, endIdx: wj
                )
            )
        } else if p2?.pos == "verb" && (p2?.features["form"] == "ptcp" || host.isPastParticiple(tokens[wj].raw))
            && w2n != "been" && w2n != "gone"
        {
            out.append(
                ClauseBracket(
                    type: "passive_voice", shortLabel: "passive",
                    label: "Passive voice (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation: "Passive voice (‘be + past participle’) places the receiver in subject slot.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
    }
}
