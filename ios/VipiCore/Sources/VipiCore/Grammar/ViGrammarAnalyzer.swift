import Foundation

/// Dedicated offline Vietnamese (`vi`) analytic tonal + multi-syllable compound grammar analyzer
/// backed by `vietnamese-grammar-v1.sqlite`.
final class ViGrammarAnalyzer: V2GrammarAnalyzing {
    private static let sentStartPuncts: Set<String> = [".", "!", "?", ":", "\"", "“"]
    private static let politeMarkers: Set<String> = ["ạ", "dạ", "vâng"]
    private static let clCardPrevs: Set<String> = ["những", "mấy", "các", "mỗi"]
    private static let clCtxPrevs: Set<String> = ["những", "mấy", "các", "mỗi", "vài"]
    private static let strongClassifiers: Set<String> = ["cái", "chiếc", "quyển", "cuốn", "bức"]
    private static let alwaysClassifiers: Set<String> = ["quyển", "cuốn", "chiếc", "bức"]
    private static let diVerbPrevs: Set<String> = [
        "sẽ", "đang", "đã", "không", "chưa", "muốn", "cùng", "mình", "tôi", "bạn", "anh", "chị", "em"
    ]
    private static let duocCardPrevs: Set<String> = [
        "tôi", "bạn", "anh", "chị", "em", "mình", "không", "chưa", "đã", "sẽ"
    ]
    private static let duocModalBlockPrevs: Set<String> = [
        "tôi", "bạn", "anh", "chị", "em", "mình", "họ", "nó", "đã", "sẽ", "vẫn", "cũng"
    ]
    private static let choVerbPrevs: Set<String> = [
        "tôi", "bạn", "anh", "chị", "em", "mình", "đã", "sẽ", "hãy", "đừng"
    ]

    let helper: V2GrammarPackHelper
    private let compounds: Set<String>

    init(store: GrammarV2PackStore) {
        let h = V2GrammarPackHelper(store: store, isRtl: false)
        self.helper = h
        var comps = h.loadMultiWordLexiconNorms()
        comps.formUnion(ViGrammarRules.kinshipPronounsVi.keys)
        comps.formUnion(ViGrammarRules.closedVi.keys)
        comps.formUnion(ViGrammarRules.allowedParticleCompoundsVi)
        self.compounds = comps
    }

    private func viLex(_ norm: String) -> [GrammarLexRow] { helper.queryLexSea(norm) }

    private func viLexAscii(_ asciiNorm: String) -> [GrammarLexRow] {
        helper.queryLexByReadingNorm(asciiNorm)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawItems = helper.scanProtectedAndChunks(text) { seg, baseU16 in
            tokenizeSpanCompounds(seg, baseU16: baseU16)
        }

        let wordIndices = rawItems.indices.filter { rawItems[$0].kind == "word" }
        var prevMap: [Int: String] = [:]
        var nextMap: [Int: String] = [:]
        for (posI, wi) in wordIndices.enumerated() {
            prevMap[wi] = posI > 0 ? rawItems[wordIndices[posI - 1]].raw : ""
            nextMap[wi] = posI + 1 < wordIndices.count ? rawItems[wordIndices[posI + 1]].raw : ""
        }

        var tokens: [UniversalToken] = []
        tokens.reserveCapacity(rawItems.count)
        var regFlags: [UniversalRegisterFlag] = []
        for (idx, item) in rawItems.enumerated() {
            if item.kind != "word" {
                tokens.append(
                    UniversalToken(kind: item.kind, raw: item.raw, startUtf16: item.startUtf16, endUtf16: item.endUtf16)
                )
                continue
            }
            let sn = ViGrammarRules.foldVi(item.raw)
            let rm = helper.store.registerMarkers[sn]
            if let rm {
                regFlags.append(
                    UniversalRegisterFlag(
                        surface: item.raw, variety: rm.variety, localForm: rm.localForm,
                        stdEquiv: rm.stdEquiv, note: rm.note
                    )
                )
            }
            let isStart =
                idx == 0
                || (rawItems[idx - 1].kind == "punct" && Self.sentStartPuncts.contains(rawItems[idx - 1].raw))
            var (prim, cnotes) = analyzeToken(
                item.raw, prevRaw: prevMap[idx] ?? "", nextRaw: nextMap[idx] ?? "", isSentStart: isStart
            )
            if let rm, !cnotes.contains(rm.note) { cnotes.append(rm.note) }
            if prim == nil, let rm { prim = buildRegFallbackEntry(item.raw, rm: rm) }
            tokens.append(
                UniversalToken(
                    kind: "word", raw: item.raw, startUtf16: item.startUtf16, endUtf16: item.endUtf16,
                    resolved: prim != nil, chatNotes: cnotes, primary: prim
                )
            )
        }

        let cleaned = V2GrammarPackHelper.collapseWhitespace(
            V2GrammarPackHelper.replaceAll(
                ViGrammarRules.foldVi(text), regex: ViGrammarRules.phrasePunctRegex, with: " "
            )
        )
        let textNorm = " \(cleaned) "
        let textAscii = " \(ViGrammarRules.foldViAscii(textNorm)) "
        let phrases: [UniversalPhrase] = helper.store.phrases.compactMap { p in
            let matched =
                textNorm.contains(" \(p.patternNorm) ")
                || textAscii.contains(" \(ViGrammarRules.foldViAscii(p.patternNorm)) ")
            guard matched else { return nil }
            return UniversalPhrase(
                phraseId: p.phraseId, displayForm: p.displayForm, meaning: p.meaning, explanation: p.explanation
            )
        }

        let wToks = tokens.filter { $0.kind == "word" }
        let norms = wToks.map { ViGrammarRules.foldVi($0.raw) }
        let hasPolite = norms.contains { Self.politeMarkers.contains($0) }
        let hasChatSlang = regFlags.contains { $0.variety == "CHAT" || $0.variety == "SLANG" }
        let regStatus = hasChatSlang ? "chat_slang_detected" : (hasPolite ? "polite" : "standard")
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: ViGrammarRules.detectConstructionsVi(wToks), tokens: tokens
        )
    }

    private func tokenizeSpanCompounds(_ seg: String, baseU16: Int) -> [V2RawPiece] {
        let ns = seg as NSString
        guard ns.length > 0 else { return [] }
        var atoms: [V2RawPiece] = []
        for m in ViGrammarRules.wordAtomRegexVi.matches(in: seg, range: NSRange(location: 0, length: ns.length)) {
            let v = ns.substring(with: m.range)
            let st = baseU16 + m.range.location
            let en = st + m.range.length
            let kind: String
            if GrammarTextHelpers.isBlank(v) {
                kind = "space"
            } else if GrammarTextHelpers.matchesEntire(v, regex: ViGrammarRules.punctRegexVi) {
                kind = "punct"
            } else if v.first.map({ $0.isLetter || $0.isNumber }) == true {
                kind = "word"
            } else {
                kind = "other"
            }
            atoms.append(V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en))
        }

        var out: [V2RawPiece] = []
        var i = 0
        let n = atoms.count
        while i < n {
            let atom = atoms[i]
            if atom.kind == "space" {
                i += 1
                continue
            }
            if atom.kind != "word" {
                out.append(atom)
                i += 1
                continue
            }
            let mergedL = findLongestCompound(atoms, startIdx: i)
            if mergedL > 1 {
                let endIdx = i + 2 * (mergedL - 1)
                var spanRaw = ""
                for j in i...endIdx { spanRaw.append(atoms[j].raw) }
                out.append(
                    V2RawPiece(
                        kind: "word", raw: spanRaw, startUtf16: atom.startUtf16, endUtf16: atoms[endIdx].endUtf16
                    )
                )
                i += 2 * mergedL - 1
            } else {
                out.append(atom)
                i += 1
            }
        }
        return out
    }

    private func findLongestCompound(_ atoms: [V2RawPiece], startIdx: Int) -> Int {
        let n = atoms.count
        for len in [4, 3, 2] {
            let endIdx = startIdx + 2 * (len - 1)
            if endIdx >= n { continue }
            var rawSyls: [String] = [atoms[startIdx].raw]
            var ok = true
            for k in 1..<len {
                let spAtom = atoms[startIdx + 2 * k - 1]
                let wAtom = atoms[startIdx + 2 * k]
                if spAtom.kind != "space" || spAtom.raw.contains("\n") || spAtom.raw.utf16.count > 1
                    || wAtom.kind != "word"
                {
                    ok = false
                    break
                }
                rawSyls.append(wAtom.raw)
            }
            if !ok { continue }
            let sylNorms = rawSyls.map(ViGrammarRules.foldVi)
            let candNorm = sylNorms.joined(separator: " ")
            let isRedup = len == 2 && sylNorms[0] == sylNorms[1] && !viLex(sylNorms[0]).isEmpty
            if canMergeCompound(candNorm, sylNorms: sylNorms, rawSyls: rawSyls) || isRedup {
                return len
            }
        }
        return 1
    }

    private func canMergeCompound(_ candNorm: String, sylNorms: [String], rawSyls: [String]) -> Bool {
        guard compounds.contains(candNorm) else { return false }
        if rawSyls.count == 2 && rawSyls[0].first?.isUppercase == true && rawSyls[1].first?.isLowercase == true {
            if ViGrammarRules.kinshipPronounsVi[sylNorms[0]] == nil
                && ViGrammarRules.closedVi[sylNorms[0]] == nil
                && !ViGrammarRules.allowedParticleCompoundsVi.contains(candNorm)
            {
                let rows = viLex(candNorm)
                if rows.isEmpty || rows[0].pos == "propn" { return false }
            }
        }
        if ViGrammarRules.nonMergeStartersVi.contains(sylNorms[0])
            && !ViGrammarRules.allowedParticleCompoundsVi.contains(candNorm)
        {
            return false
        }
        return true
    }

    private func cardsForVi(
        _ sn: String, pos: String, isCompound: Bool, prevN: String, nextN: String
    ) -> [UniversalCard] {
        var cids: [String] = []
        if let kcid = ViGrammarRules.kinshipPronounsVi[sn]?.cardId { cids.append(kcid) }
        if let cl = ViGrammarRules.classifiersVi[sn],
            ViGrammarRules.numeralsVi.contains(prevN) || Self.clCardPrevs.contains(prevN) || !nextN.isEmpty
        {
            cids.append(cl.cardId)
        }
        if let cid = ViGrammarRules.closedVi[sn]?.cardId { cids.append(cid) }
        if sn == "đi" && !prevN.isEmpty && !Self.diVerbPrevs.contains(prevN) && nextN.isEmpty {
            cids.insert("vi:sfp:polite_mood", at: 0)
        }
        if sn == "được" && !prevN.isEmpty && !Self.duocCardPrevs.contains(prevN),
            !cids.contains("vi:modal:duoc")
        {
            cids.insert("vi:modal:duoc", at: 0)
        }
        if isCompound && !cids.contains("vi:comp:compound") { cids.append("vi:comp:compound") }
        if cids.isEmpty { cids.append(ViGrammarRules.posFallbackCardsVi[pos] ?? "vi:pos:noun") }
        return helper.cardsForIds(cids)
    }

    private func buildRegFallbackEntry(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.stdEquiv, pos: "part", shortGloss: rm.stdEquiv, senses: [rm.note],
                cards: cardsForVi(
                    ViGrammarRules.foldVi(rm.stdEquiv), pos: "part", isCompound: false, prevN: "", nextN: ""
                ),
                reading: ViGrammarRules.detectViTones(rm.stdEquiv), subpos: rm.variety.lowercased(),
                morphemes: [MorphemePiece(form: raw, gloss: rm.stdEquiv, role: "part")],
                features: ["register": rm.variety],
                meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["core:register"])
            )
        )
    }

    private func analyzeToken(
        _ raw: String, prevRaw: String, nextRaw: String, isSentStart: Bool
    ) -> (UniversalEntry?, [String]) {
        let sn = ViGrammarRules.foldVi(raw)
        let prevN = ViGrammarRules.foldVi(prevRaw)
        let nextN = ViGrammarRules.foldVi(nextRaw)
        let isCompound = sn.contains(" ") || sn.contains("-")
        var chatNotes: [String] = []

        if !isSentStart && raw.first?.isUppercase == true && raw.contains(where: \.isLetter)
            && ViGrammarRules.kinshipPronounsVi[sn] == nil
            && ViGrammarRules.closedVi[sn] == nil
            && ViGrammarRules.chatAbbrevVi[sn] == nil
        {
            let tones = ViGrammarRules.detectViTones(raw)
            let entry = helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sn, pos: "propn", shortGloss: raw,
                    senses: ["proper noun / name (\(raw))"],
                    cards: cardsForVi(sn, pos: "propn", isCompound: isCompound, prevN: prevN, nextN: nextN),
                    reading: tones, subpos: "name",
                    morphemes: [MorphemePiece(form: raw, gloss: raw, role: "propn")],
                    features: ["tone": tones],
                    meta: V2NotesConcepts(extraConcepts: ["vi:tone_diacritics"])
                )
            )
            return (entry, chatNotes)
        }

        if let ab = ViGrammarRules.chatAbbrevVi[sn] {
            return (buildChatAbbrevEntry(raw, ab: ab, prevN: prevN, nextN: nextN, chatNotes: &chatNotes), chatNotes)
        }
        if let kin = ViGrammarRules.kinshipPronounsVi[sn] {
            let entry = buildKinshipEntry(raw, sn: sn, kin: kin, isCompound: isCompound, prevN: prevN, nextN: nextN)
            return (entry, chatNotes)
        }
        if let cl = ViGrammarRules.classifiersVi[sn] {
            return (buildClassifierEntry(raw, sn: sn, clGl: cl.gloss, prevN: prevN, nextN: nextN), chatNotes)
        }
        if let cl = ViGrammarRules.closedVi[sn] {
            let entry = buildClosedEntry(raw, sn: sn, cl: cl, isCompound: isCompound, prevN: prevN, nextN: nextN)
            return (entry, chatNotes)
        }

        let entry = analyzeLexAndFallback(
            raw, sn: sn, isCompound: isCompound, prevN: prevN, nextN: nextN, chatNotes: &chatNotes
        )
        return (entry, chatNotes)
    }

    private func buildChatAbbrevEntry(
        _ raw: String, ab: ViGrammarRules.ChatSpec, prevN: String, nextN: String, chatNotes: inout [String]
    ) -> UniversalEntry {
        chatNotes.append(ab.note)
        let cards: [UniversalCard]
        if let c = helper.store.cards[ab.cardId] {
            cards = [c]
        } else {
            cards = cardsForVi(
                ab.canonicalSurface, pos: ab.pos, isCompound: ab.canonicalSurface.contains(" "),
                prevN: prevN, nextN: nextN
            )
        }
        let unote = helper.firstUsageNote(viLex(ab.canonicalSurface))
        let tones = ViGrammarRules.detectViTones(ab.canonicalSurface)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: ab.canonicalSurface, pos: ab.pos, shortGloss: ab.shortGloss,
                senses: [ab.note], cards: cards, reading: tones, subpos: "teencode",
                morphemes: [
                    MorphemePiece(form: raw, gloss: "= \(ab.canonicalSurface) (\(ab.shortGloss))", role: ab.pos)
                ],
                features: ["tone": tones, "register": "chat"],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? ab.note : unote,
                    extraConcepts: ["vi:tone_diacritics", "core:register"]
                )
            )
        )
    }

    private func buildKinshipEntry(
        _ raw: String, sn: String, kin: ViGrammarRules.KinshipSpec, isCompound: Bool, prevN: String, nextN: String
    ) -> UniversalEntry {
        let unote = helper.firstUsageNote(viLex(sn))
        let tones = ViGrammarRules.detectViTones(sn)
        let morphs: [MorphemePiece]
        if isCompound {
            morphs = raw.split(whereSeparator: \.isWhitespace).enumerated().map { idx, part in
                MorphemePiece(form: String(part), gloss: idx == 0 ? kin.shortGloss : "3rd-person pointer", role: "pron")
            }
        } else {
            morphs = [MorphemePiece(form: raw, gloss: kin.shortGloss, role: "pron")]
        }
        var feats = ["tone": tones]
        if sn == "chúng ta" || sn == "chúng mình" {
            feats["clusivity"] = "incl"
        } else if sn == "chúng tôi" {
            feats["clusivity"] = "excl"
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sn, pos: kin.pos, shortGloss: kin.shortGloss, senses: [kin.note],
                cards: cardsForVi(sn, pos: kin.pos, isCompound: isCompound, prevN: prevN, nextN: nextN),
                reading: tones, subpos: "kinship", morphemes: morphs, features: feats,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? kin.note : unote,
                    extraConcepts: ["vi:kinship_pronouns", "vi:tone_diacritics"]
                )
            )
        )
    }

    private func buildClassifierEntry(
        _ raw: String, sn: String, clGl: String, prevN: String, nextN: String
    ) -> UniversalEntry {
        let isClCtx =
            ViGrammarRules.numeralsVi.contains(prevN) || Self.clCtxPrevs.contains(prevN)
            || (!nextN.isEmpty && Self.strongClassifiers.contains(sn))
        let posOut = (isClCtx || Self.alwaysClassifiers.contains(sn)) ? "classifier" : "noun"
        let unote = helper.firstUsageNote(viLex(sn))
        let tones = ViGrammarRules.detectViTones(sn)
        let head = clGl.components(separatedBy: " / ").first ?? clGl
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sn, pos: posOut, shortGloss: String(head.prefix(22)), senses: [clGl],
                cards: cardsForVi(sn, pos: "classifier", isCompound: false, prevN: prevN, nextN: nextN),
                reading: tones, subpos: "loại từ",
                morphemes: [MorphemePiece(form: raw, gloss: String(head.prefix(18)), role: "classifier")],
                features: ["tone": tones],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, conceptPos: "classifier",
                    extraConcepts: ["vi:classifiers_cai_con", "vi:tone_diacritics"]
                )
            )
        )
    }

    private func buildClosedEntry(
        _ raw: String, sn: String, cl: ViGrammarRules.ClosedSpec, isCompound: Bool, prevN: String, nextN: String
    ) -> UniversalEntry {
        var cpos = cl.pos
        var cgl = cl.shortGloss
        if sn == "được" && !prevN.isEmpty && !Self.duocModalBlockPrevs.contains(prevN) {
            cgl = "can / able to"
            cpos = "adv"
        } else if sn == "không" && nextN.isEmpty && !prevN.isEmpty {
            cgl = "yes/no Q? (or not)"
        } else if sn == "cho" && (prevN.isEmpty || Self.choVerbPrevs.contains(prevN)) {
            cpos = "verb"
            cgl = "give / allow"
        }
        let unote = helper.firstUsageNote(viLex(cl.lemma))
        let tones = ViGrammarRules.detectViTones(cl.lemma)
        let morphs = raw.split(whereSeparator: \.isWhitespace).enumerated().map { idx, part in
            MorphemePiece(form: String(part), gloss: idx == 0 ? cgl : "part", role: cpos)
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: cl.lemma, pos: cpos, shortGloss: cgl, senses: [cgl],
                cards: cardsForVi(sn, pos: cpos, isCompound: isCompound, prevN: prevN, nextN: nextN),
                reading: tones, subpos: cl.subpos, morphemes: morphs, features: ["tone": tones],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, extraConcepts: ["vi:tone_diacritics"]
                )
            )
        )
    }

    private func analyzeLexAndFallback(
        _ raw: String, sn: String, isCompound: Bool, prevN: String, nextN: String, chatNotes: inout [String]
    ) -> UniversalEntry? {
        var rows = viLex(sn)
        if rows.isEmpty && raw.first?.isUppercase == true {
            rows = viLex(ViGrammarRules.normVi(raw))
        }
        if rows.isEmpty && sn.unicodeScalars.allSatisfy(\.isASCII) && sn.contains(where: \.isLetter) && sn.count >= 2 {
            let arows = viLexAscii(ViGrammarRules.foldViAscii(sn))
            if !arows.isEmpty {
                rows = arows
                if arows[0].surf.lowercased() != sn {
                    chatNotes.append("Diacritic-free chat spelling matched ‘\(arows[0].surf)’.")
                }
            }
        }
        if let top = rows.first {
            return buildLexRowEntry(raw, top: top, isCompound: isCompound, prevN: prevN, nextN: nextN)
        }
        return buildRedupAndNumericFallback(raw, sn: sn, isCompound: isCompound, prevN: prevN, nextN: nextN)
    }

    private func buildLexRowEntry(
        _ raw: String, top: GrammarLexRow, isCompound: Bool, prevN: String, nextN: String
    ) -> UniversalEntry {
        let tones = top.reading.isEmpty ? ViGrammarRules.detectViTones(top.lemma) : top.reading
        let sylParts = raw.split(whereSeparator: \.isWhitespace).map(String.init)
        let morphs: [MorphemePiece]
        if sylParts.count >= 2 {
            morphs = sylParts.map { sp in
                let spGl = viLex(ViGrammarRules.foldVi(sp)).first?.shortGloss ?? top.shortGloss
                return MorphemePiece(form: sp, gloss: spGl, role: "syllable")
            }
        } else {
            morphs = [MorphemePiece(form: raw, gloss: top.shortGloss, role: top.pos)]
        }
        var feats = ["tone": tones]
        if sylParts.count > 1 { feats["syllables"] = String(sylParts.count) }
        let extraC = isCompound ? ["vi:tone_diacritics", "vi:compound_words"] : ["vi:tone_diacritics"]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: top.pos != "propn" ? ViGrammarRules.foldVi(top.lemma) : top.lemma,
                pos: top.pos, shortGloss: top.shortGloss, senses: V2GrammarPackHelper.splitSenses(top.senses),
                cards: cardsForVi(
                    ViGrammarRules.foldVi(top.lemma), pos: top.pos, isCompound: isCompound,
                    prevN: prevN, nextN: nextN
                ),
                reading: tones, subpos: top.subpos.isEmpty ? (isCompound ? "compound" : "") : top.subpos,
                morphemes: morphs, features: feats,
                meta: V2NotesConcepts(
                    usageNotes: top.usageNotes, extraNote: top.preferredNote, extraConcepts: extraC
                )
            )
        )
    }

    private func buildRedupAndNumericFallback(
        _ raw: String, sn: String, isCompound: Bool, prevN: String, nextN: String
    ) -> UniversalEntry? {
        let parts = sn.components(separatedBy: " ")
        if parts.count == 2 && parts[0] == parts[1], let b = viLex(parts[0]).first {
            let tones = ViGrammarRules.detectViTones(sn)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sn, pos: b.pos,
                    shortGloss: String("kind of \(b.shortGloss)".prefix(22)),
                    senses: ["reduplicated (từ láy) attenuated form of \(b.lemma) (‘somewhat \(b.shortGloss)’)"],
                    cards: cardsForVi(sn, pos: b.pos, isCompound: true, prevN: prevN, nextN: nextN),
                    reading: tones, subpos: "redup",
                    morphemes: [
                        MorphemePiece(form: parts[0], gloss: b.shortGloss, role: b.pos),
                        MorphemePiece(form: parts[1], gloss: "redup (attenuated)", role: "redup")
                    ],
                    features: ["tone": tones, "redup": "full"],
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes,
                        extraNote: "Full syllable reduplication softens or extends ‘\(b.lemma)’.",
                        extraConcepts: ["vi:compound_words", "vi:tone_diacritics"]
                    )
                )
            )
        }
        if V2GrammarPackHelper.isAsciiDigits(raw) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "num", shortGloss: raw, senses: ["numeral \(raw)"],
                    cards: cardsForVi(sn, pos: "num", isCompound: false, prevN: prevN, nextN: nextN),
                    subpos: "digit", morphemes: [MorphemePiece(form: raw, gloss: raw, role: "num")]
                )
            )
        }
        if raw.first?.isUppercase == true && raw.contains(where: \.isLetter) {
            let tones = ViGrammarRules.detectViTones(raw)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: raw, senses: ["proper name \(raw)"],
                    cards: cardsForVi(sn, pos: "propn", isCompound: isCompound, prevN: prevN, nextN: nextN),
                    reading: tones, subpos: "name",
                    morphemes: [MorphemePiece(form: raw, gloss: raw, role: "propn")],
                    features: ["tone": tones],
                    meta: V2NotesConcepts(extraConcepts: ["vi:tone_diacritics"])
                )
            )
        }
        return nil
    }
}
