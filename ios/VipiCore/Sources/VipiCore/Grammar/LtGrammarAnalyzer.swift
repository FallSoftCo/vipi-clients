import Foundation

/// Offline Lithuanian (`lt`) 7-case, participle, `ne-/nebe-` negation, and mobile reflexive `-s(i)-`
/// grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class LtGrammarAnalyzer: V2GrammarAnalyzing {
    private static let posFallbackCards: [String: String] = [
        "noun": "lt:pos:noun_dim", "propn": "lt:pos:noun_dim", "adj": "lt:pos:adj_adv_num",
        "num": "lt:pos:adj_adv_num", "verb": "lt:v:pres_past", "aux": "lt:v:pres_past",
        "pron": "lt:pos:pron_det", "det": "lt:pos:pron_det", "prep": "lt:pos:prep",
        "conj": "lt:pos:conj_q", "conj_sub": "lt:pos:conj_q", "adv": "lt:pos:adj_adv_num",
        "part": "lt:pos:conj_q", "intj": "lt:pos:conj_q"
    ]
    private static let negReflPrefixes: [String] = ["nebesi", "nesi"]
    private static let negPrefixes: [(String, String)] = [("nebe", "no longer"), ("ne", "not")]
    private static let negablePos: Set<String> = ["verb", "aux", "adj", "adv"]
    private static let palatalVerbSuffixes: Set<String> = ["iau", "iu", "ia", "ė"]
    private static let nominalPos: Set<String> = ["noun", "propn", "adj", "pron", "num"]
    private static let adjBaseEndings: [String] = ["as", "us", "is"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func ltLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave5(norm)
    }

    private func ltInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 14)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: LtGrammarRules.tokenRegexLt) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: LtGrammarRules.punctRegex) {
                kind = "punct"
            } else if v.first?.isNumber == true && !v.contains(where: \.isLetter) {
                kind = "num_tok"
            } else if v.contains(where: \.isLetter) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        for piece in rawPieces {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "lt:pos:adj_adv_num"))
            default:
                let norm = LtGrammarRules.foldLt(piece.raw)
                let rm = helper.store.registerMarkers[norm]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let sentStart = helper.isSentenceStart(tokens, endPuncts: LtGrammarRules.sentEndPuncts)
                let prevWn = tokens.last(where: { $0.kind == "word" }).map { LtGrammarRules.foldLt($0.raw) } ?? ""
                let prim = analyzeWord(piece.raw, prevNorm: prevWn, isSentStart: sentStart)
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let folded = LtGrammarRules.foldLt(text)
        let phrases = helper.store.phrases.compactMap { rule -> UniversalPhrase? in
            guard !rule.patternNorm.isEmpty && folded.contains(rule.patternNorm) else { return nil }
            return UniversalPhrase(
                phraseId: rule.phraseId, displayForm: rule.displayForm,
                meaning: rule.meaning, explanation: rule.explanation
            )
        }
        let wToks = tokens.filter { $0.kind == "word" && $0.primary != nil }
        let constructions = LtGrammarRules.detectConstructions(wToks)
        let regStatus = regFlags.isEmpty ? "standard" : "chat_slang_detected"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCards(_ cards: [UniversalCard], pos: String) -> [UniversalCard] {
        if !cards.isEmpty { return cards }
        let cid = Self.posFallbackCards[pos] ?? "lt:pos:noun_dim"
        if let card = helper.store.cards[cid] { return [card] }
        if let first = helper.store.cards.values.first { return [first] }
        return []
    }

    private func prim(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: [String],
        cardIds: [String],
        reading: String = "",
        subpos: String = "",
        morphemes: [MorphemePiece]? = nil,
        features: [String: String] = [:],
        meta: V2NotesConcepts = V2NotesConcepts()
    ) -> UniversalEntry {
        let filtered = Array(senses.filter { !$0.isEmpty }.prefix(3))
        let cleanSenses = filtered.isEmpty ? [shortGloss] : filtered
        let cards = enrichCards(helper.cardsForIds(cardIds), pos: pos)
        let paradigm = (pos == "verb" || pos == "aux") ? ["dict": lemma] : [:]
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface, lemma: lemma, pos: pos, shortGloss: shortGloss, senses: cleanSenses,
                cards: cards, reading: reading, subpos: subpos, morphemes: morphemes,
                features: features, paradigm: paradigm,
                meta: V2NotesConcepts(
                    usageNotes: meta.usageNotes,
                    extraNote: meta.extraNote.isEmpty ? meta.usageNotes : meta.extraNote,
                    registerTag: meta.registerTag,
                    conceptPos: meta.conceptPos,
                    extraConcepts: meta.extraConcepts
                )
            )
        )
    }

    private func lookupCoreLt(
        _ raw: String, norm: String, prevNorm: String = "", isSentStart: Bool = false
    ) -> UniversalEntry? {
        if norm == "ar" && !isSentStart {
            return prim(
                surface: raw, lemma: "ar", pos: "conj", shortGloss: "or / whether",
                senses: ["choice conjunction 'or / whether'"], cardIds: ["lt:pos:conj_q"],
                meta: V2NotesConcepts(usageNotes: helper.firstUsageNote(ltLex("ar")))
            )
        }
        if let cl = LtGrammarRules.closedLt[norm] {
            let unLemma = helper.firstUsageNote(ltLex(cl.lemma))
            let un = unLemma.isEmpty ? helper.firstUsageNote(ltLex(norm)) : unLemma
            let fd = LtGrammarRules.negClosed.contains(norm) ? ["neg": "yes"] : [:]
            return prim(
                surface: raw, lemma: cl.lemma, pos: cl.pos, shortGloss: cl.gloss,
                senses: [cl.gloss], cardIds: [cl.cardId], features: fd,
                meta: V2NotesConcepts(usageNotes: un)
            )
        }
        let lex = ltLex(norm)
        let infl = ltInfl(norm)
        if let b = lex.first, infl.isEmpty || b.freqRank <= 12_000 {
            let isRefl = b.pos == "verb" && (norm.hasSuffix("tis") || String(norm.prefix(5)).contains("si"))
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cardIds: isRefl ? ["lt:v:refl_si"] : [],
                reading: b.reading, subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.preferredNote)
            )
        }
        if !infl.isEmpty { return buildInflEntry(raw, norm: norm, prevNorm: prevNorm, infl: infl) }
        if let b = lex.first {
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: [],
                reading: b.reading, subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.preferredNote)
            )
        }
        return nil
    }

    private func buildInflEntry(
        _ raw: String, norm: String, prevNorm: String, infl: [GrammarInflRow]
    ) -> UniversalEntry {
        let allFeats = infl.map(\.features).joined(separator: " ")
        let hasVocOrLoc = allFeats.contains("VOC") || allFeats.contains("LOC")
        func rankKey(_ r: GrammarInflRow) -> (Int, Int, Int, Int) {
            let lemRk = ltLex(LtGrammarRules.foldLt(r.lemma)).map(\.freqRank).min() ?? 999_999
            let insPen = prevNorm == "su" ? 0 : ((r.features.contains("INS") && hasVocOrLoc) ? 2 : 0)
            return (insPen, r.pos == "verb" ? 0 : 1, lemRk, r.lemma.count)
        }
        let best = infl.min { rankKey($0) < rankKey($1) } ?? infl[0]
        let lemRows = ltLex(LtGrammarRules.foldLt(best.lemma))
        let base = lemRows.first(where: { $0.pos == best.pos }) ?? lemRows.first
        let fr = LtGrammarRules.humanLtFeats(best.features)
        var fd = fr.features
        var fcids = fr.cardIds
        if best.pos == "verb"
            && (best.lemma.hasSuffix("tis") || String(LtGrammarRules.foldLt(best.lemma).prefix(5)).contains("si"))
        {
            fd["refl"] = "yes"
            fcids.append("lt:v:refl_si")
        }
        let short = base?.shortGloss ?? best.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [best.lemma]
        let reading = (base != nil && LtGrammarRules.foldLt(base!.surf) == norm) ? base!.reading : ""
        let morphGloss = fr.label.isEmpty ? short : "\(short) (\(fr.label))"
        return prim(
            surface: raw, lemma: best.lemma, pos: best.pos, shortGloss: short, senses: senses,
            cardIds: fcids, reading: reading, subpos: fr.label,
            morphemes: [MorphemePiece(form: raw, gloss: morphGloss, role: best.pos)],
            features: fd,
            meta: V2NotesConcepts(
                usageNotes: base?.usageNotes ?? "",
                extraConcepts: fd["case"] != nil ? ["lt:cases_7"] : []
            )
        )
    }

    private func peelMobileReflAndNegLt(_ raw: String, norm: String) -> UniversalEntry? {
        if let hit = peelNegReflLt(raw, norm: norm) { return hit }
        if let hit = peelNegLt(raw, norm: norm) { return hit }
        if let hit = peelPrefixedReflLt(raw, norm: norm) { return hit }
        return peelTailReflLt(raw, norm: norm)
    }

    private func peelNegReflLt(_ raw: String, norm: String) -> UniversalEntry? {
        for negP in Self.negReflPrefixes {
            guard norm.hasPrefix(negP), norm.count > negP.count + 2 else { continue }
            let stemBody = String(norm.dropFirst(negP.count))
            guard
                let bhit = lookupCoreLt(stemBody, norm: stemBody)
                    ?? peelVerbLt(stemBody, norm: stemBody)
                    ?? peelAspectPrefixLt(stemBody, norm: stemBody),
                bhit.pos == "verb" || bhit.pos == "aux"
            else { continue }
            let vlem = bhit.lemma
            let reflLem = (vlem.hasSuffix("ti") && !ltLex(vlem + "s").isEmpty) ? (vlem + "s") : vlem
            let negPart = negP == "nebesi" ? "nebe" : "ne"
            let negGl = negPart == "nebe" ? "no longer" : "not"
            let morphs =
                [
                    MorphemePiece(form: negPart, gloss: negGl, role: "prefix"),
                    MorphemePiece(form: "si", gloss: "oneself (refl.)", role: "refl")
                ] + bhit.morphemes
            let cids = ["lt:v:neg_ne", "lt:v:refl_si"] + bhit.cards.map(\.cardId)
            var feats = bhit.features
            feats["neg"] = "yes"
            feats["refl"] = "yes"
            return prim(
                surface: raw, lemma: reflLem, pos: "verb",
                shortGloss: String("not \(bhit.shortGloss)".prefix(22)),
                senses: bhit.senses, cardIds: cids,
                subpos: "neg refl. \(bhit.subpos)".trimmingCharacters(in: .whitespaces),
                morphemes: morphs, features: feats,
                meta: V2NotesConcepts(
                    extraNote: "\(negPart)- + mobile reflexive -si- + \(reflLem)",
                    extraConcepts: ["lt:prefix_negation_ne", "lt:reflexive_si"]
                )
            )
        }
        return nil
    }

    private func peelNegLt(_ raw: String, norm: String) -> UniversalEntry? {
        for (negP, negGl) in Self.negPrefixes {
            guard norm.hasPrefix(negP), norm.count > negP.count + 2 else { continue }
            let rest = String(norm.dropFirst(negP.count))
            guard
                let bhit = lookupCoreLt(rest, norm: rest)
                    ?? peelVerbLt(rest, norm: rest)
                    ?? peelAspectPrefixLt(rest, norm: rest)
                    ?? peelNominalLt(rest, norm: rest),
                Self.negablePos.contains(bhit.pos)
            else { continue }
            let morphs = [MorphemePiece(form: negP, gloss: negGl, role: "prefix")] + bhit.morphemes
            let cids = ["lt:v:neg_ne"] + bhit.cards.map(\.cardId)
            var feats = bhit.features
            feats["neg"] = "yes"
            return prim(
                surface: raw, lemma: bhit.lemma, pos: bhit.pos,
                shortGloss: String("\(negGl) \(bhit.shortGloss)".prefix(22)),
                senses: bhit.senses, cardIds: cids,
                subpos: "neg \(bhit.subpos)".trimmingCharacters(in: .whitespaces),
                morphemes: morphs, features: feats,
                meta: V2NotesConcepts(
                    extraNote: "Attached \(negP)- negation on \(bhit.lemma) (shifts direct objects to genitive!).",
                    extraConcepts: ["lt:prefix_negation_ne", "core:negation"]
                )
            )
        }
        return nil
    }

    private func peelPrefixedReflLt(_ raw: String, norm: String) -> UniversalEntry? {
        for pfx in LtGrammarRules.verbalPrefixes {
            let tag = pfx + "si"
            guard norm.hasPrefix(tag), norm.count > tag.count + 2 else { continue }
            let tail = String(norm.dropFirst(tag.count))
            let nonReflForm = pfx + tail
            guard
                let bhit = lookupCoreLt(nonReflForm, norm: nonReflForm)
                    ?? peelVerbLt(nonReflForm, norm: nonReflForm)
                    ?? peelAspectPrefixLt(nonReflForm, norm: nonReflForm),
                bhit.pos == "verb", bhit.lemma.hasPrefix(pfx)
            else { continue }
            let reflLem = pfx + "si" + String(bhit.lemma.dropFirst(pfx.count))
            let rlRows = ltLex(LtGrammarRules.foldLt(reflLem))
            let short = rlRows.first?.shortGloss ?? bhit.shortGloss
            let senses = rlRows.first.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? bhit.senses
            let morphs = [
                MorphemePiece(form: pfx, gloss: "prefix", role: "prefix"),
                MorphemePiece(form: "si", gloss: "refl.", role: "refl"),
                MorphemePiece(form: tail, gloss: short, role: "stem")
            ]
            let cids = ["lt:v:refl_si"] + bhit.cards.map(\.cardId)
            var feats = bhit.features
            feats["refl"] = "yes"
            return prim(
                surface: raw, lemma: reflLem, pos: "verb", shortGloss: short, senses: senses,
                cardIds: cids, subpos: "refl. \(bhit.subpos)".trimmingCharacters(in: .whitespaces),
                morphemes: morphs, features: feats,
                meta: V2NotesConcepts(
                    extraNote: "Mobile reflexive -si- slotted between prefix \(pfx)- and root (\(reflLem)).",
                    extraConcepts: ["lt:reflexive_si"]
                )
            )
        }
        return nil
    }

    private func peelTailReflLt(_ raw: String, norm: String) -> UniversalEntry? {
        for rule in LtGrammarRules.reflTailRules {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 2 else { continue }
            let rstem = String(norm.dropLast(rule.suffix.count))
            for dend in rule.directEnds {
                guard let rb = ltLex(rstem + dend).first(where: { $0.pos == "verb" }) else { continue }
                return prim(
                    surface: raw, lemma: rb.lemma, pos: "verb", shortGloss: rb.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(rb.senses),
                    cardIds: ["lt:v:refl_si", "lt:v:pres_past"], subpos: "refl.",
                    morphemes: [
                        MorphemePiece(form: rstem, gloss: rb.shortGloss, role: "stem"),
                        MorphemePiece(form: rule.suffix, gloss: "refl.", role: "refl")
                    ],
                    features: ["refl": "yes"],
                    meta: V2NotesConcepts(
                        usageNotes: rb.usageNotes,
                        extraNote: "Word-final reflexive on unprefixed verb (\(rb.lemma)).",
                        extraConcepts: ["lt:reflexive_si"]
                    )
                )
            }
            let nonRefl = rstem + rule.restoreV
            if let bhit = lookupCoreLt(nonRefl, norm: nonRefl) ?? peelVerbLt(nonRefl, norm: nonRefl),
                bhit.pos == "verb"
            {
                let reflLem = bhit.lemma.hasSuffix("ti") ? (bhit.lemma + "s") : bhit.lemma
                let rlRows = ltLex(LtGrammarRules.foldLt(reflLem))
                let short = rlRows.first?.shortGloss ?? bhit.shortGloss
                let senses = rlRows.first.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? bhit.senses
                let cids = ["lt:v:refl_si"] + bhit.cards.map(\.cardId)
                var feats = bhit.features
                feats["refl"] = "yes"
                return prim(
                    surface: raw, lemma: reflLem, pos: "verb", shortGloss: short, senses: senses,
                    cardIds: cids, subpos: "refl. \(bhit.subpos)".trimmingCharacters(in: .whitespaces),
                    morphemes: [
                        MorphemePiece(form: nonRefl, gloss: short, role: "verb"),
                        MorphemePiece(form: "si", gloss: "refl.", role: "refl")
                    ],
                    features: feats,
                    meta: V2NotesConcepts(
                        extraNote: "Word-final reflexive on unprefixed verb (\(reflLem)).",
                        extraConcepts: ["lt:reflexive_si"]
                    )
                )
            }
        }
        return nil
    }

    private func peelVerbLt(_ raw: String, norm: String) -> UniversalEntry? {
        for rule in LtGrammarRules.verbEndings {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 2 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            let stCands = buildPalatalStemCandidates(st, vsuf: rule.suffix)
            for sc in stCands {
                for rEnd in rule.restores {
                    guard let b = ltLex(sc + rEnd).first(where: { $0.pos == "verb" }) else { continue }
                    return prim(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: [rule.cardId],
                        reading: b.reading, subpos: rule.gloss,
                        morphemes: [
                            MorphemePiece(form: st, gloss: b.shortGloss, role: "stem"),
                            MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "suffix")
                        ],
                        features: rule.features,
                        meta: V2NotesConcepts(
                            usageNotes: b.usageNotes,
                            extraNote: "\(b.lemma) (\(rule.gloss))",
                            extraConcepts: rule.cardId.contains("ptcp") ? ["lt:participles_evidential"] : []
                        )
                    )
                }
            }
        }
        return nil
    }

    private func buildPalatalStemCandidates(_ st: String, vsuf: String) -> [String] {
        var out = [st]
        if Self.palatalVerbSuffixes.contains(vsuf) {
            if st.hasSuffix("č") {
                out.append(String(st.dropLast()) + "t")
            } else if st.hasSuffix("dž") {
                let stem = String(st.dropLast(2))
                out.append(stem + "d")
                out.append(stem + "s")
            }
        }
        return out
    }

    private func peelAspectPrefixLt(_ raw: String, norm: String) -> UniversalEntry? {
        for pfx in LtGrammarRules.aspectPrefixes {
            guard norm.hasPrefix(pfx), norm.count - pfx.count >= 4 else { continue }
            let rest = String(norm.dropFirst(pfx.count))
            guard
                let bhit = lookupCoreLt(rest, norm: rest) ?? peelVerbLt(rest, norm: rest),
                bhit.pos == "verb", !bhit.lemma.hasPrefix(pfx)
            else { continue }
            let fullLem = pfx + bhit.lemma
            let flRows = ltLex(LtGrammarRules.foldLt(fullLem))
            let short = flRows.first?.shortGloss ?? bhit.shortGloss
            let senses = flRows.first.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? bhit.senses
            return prim(
                surface: raw, lemma: fullLem, pos: "verb", shortGloss: short, senses: senses,
                cardIds: bhit.cards.map(\.cardId), subpos: bhit.subpos,
                morphemes: [MorphemePiece(form: pfx, gloss: "pfv. prefix", role: "prefix")] + bhit.morphemes,
                features: bhit.features,
                meta: V2NotesConcepts(extraNote: "Prefixed verb \(pfx)- + \(bhit.lemma) → \(fullLem).")
            )
        }
        return nil
    }

    private func peelNominalLt(_ raw: String, norm: String) -> UniversalEntry? {
        for rule in LtGrammarRules.nounEndings {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 2 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            for rEnd in rule.restores {
                guard let b = ltLex(st + rEnd).first(where: { Self.nominalPos.contains($0.pos) }) else { continue }
                return prim(
                    surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: [rule.cardId],
                    reading: b.reading, subpos: rule.caseCode,
                    morphemes: [
                        MorphemePiece(form: st, gloss: b.shortGloss, role: b.pos),
                        MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "case")
                    ],
                    features: ["case": V2GrammarPackHelper.beforeFirst("_", in: rule.caseCode)],
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes,
                        extraNote: "\(b.lemma) + -\(rule.suffix) (\(rule.gloss))",
                        extraConcepts: ["lt:cases_7"]
                    )
                )
            }
        }
        return peelDiminutiveLt(raw, norm: norm)
    }

    private func peelDiminutiveLt(_ raw: String, norm: String) -> UniversalEntry? {
        for (dim, baseEnds) in LtGrammarRules.diminutives {
            guard norm.hasSuffix(dim), norm.count - dim.count >= 3 else { continue }
            let st = String(norm.dropLast(dim.count))
            for be in baseEnds {
                guard let b = ltLex(st + be).first(where: { $0.pos == "noun" }) else { continue }
                let dimNom: String
                if dim.hasSuffix("ę") {
                    dimNom = String(dim.dropLast()) + "ė"
                } else if dim.hasSuffix("į") {
                    dimNom = String(dim.dropLast()) + "is"
                } else {
                    dimNom = dim
                }
                return prim(
                    surface: raw, lemma: st + dimNom, pos: "noun",
                    shortGloss: String("dear/little \(b.shortGloss)".prefix(22)),
                    senses: ["diminutive of \(b.lemma) (\(b.shortGloss))"],
                    cardIds: ["lt:pos:noun_dim"], subpos: "diminutive",
                    morphemes: [
                        MorphemePiece(form: st, gloss: b.shortGloss, role: "noun"),
                        MorphemePiece(form: dim, gloss: "diminutive", role: "suffix")
                    ]
                )
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String, prevNorm: String = "", isSentStart: Bool = false) -> UniversalEntry? {
        let norm = LtGrammarRules.foldLt(raw)
        if let hit = lookupCoreLt(raw, norm: norm, prevNorm: prevNorm, isSentStart: isSentStart) { return hit }
        if let mhit = peelMobileReflAndNegLt(raw, norm: norm) { return mhit }
        if let nhit = peelNominalLt(raw, norm: norm) { return nhit }
        if let vhit = peelVerbLt(raw, norm: norm) ?? peelAspectPrefixLt(raw, norm: norm) { return vhit }
        if (norm.hasSuffix("iausiai") || norm.hasSuffix("ai") || norm.hasSuffix("iai")) && norm.count >= 5 {
            let st = norm.hasSuffix("ai") ? String(norm.dropLast(2)) : String(norm.dropLast(3))
            for adjEnd in Self.adjBaseEndings {
                guard let b = ltLex(st + adjEnd).first(where: { $0.pos == "adj" }) else { continue }
                return prim(
                    surface: raw, lemma: norm, pos: "adv",
                    shortGloss: String("\(b.shortGloss) (-ly)".prefix(22)),
                    senses: ["adverb from \(b.lemma)"], cardIds: ["lt:pos:adj_adv_num"], subpos: "-ai"
                )
            }
        }
        if raw.contains(where: \.isNumber) {
            return prim(
                surface: raw, lemma: raw, pos: "num", shortGloss: raw,
                senses: ["number \(raw)"], cardIds: ["lt:pos:adj_adv_num"], subpos: "digits"
            )
        }
        if raw.first?.isUppercase == true {
            return prim(
                surface: raw, lemma: raw, pos: "propn", shortGloss: raw,
                senses: ["proper noun (\(raw))"], cardIds: ["lt:pos:noun_dim"], subpos: "name"
            )
        }
        return nil
    }
}
