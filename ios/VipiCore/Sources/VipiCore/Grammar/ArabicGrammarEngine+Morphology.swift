import Foundation

/// ALMOR prefix/stem/suffix compatibility matrix analysis, candidate scoring,
/// orthographic/diacritic penalty calculation, and contextual governor reranking.
extension ArabicGrammarEngine {
    func analyzeWord(_ tok: ArabicTokenSpan, nextStartsWithAl: Bool, maxCandidates: Int) -> [MorphCandidate] {
        let chars = Array(tok.norm)
        let n = chars.count
        guard n > 0 else { return [] }

        var prefMap: [(Int, [PrefRow])] = []
        for plen in 0...min(5, n - 1) {
            let rows = getPrefs(plen == 0 ? "" : String(chars[0..<plen]))
            if !rows.isEmpty { prefMap.append((plen, rows)) }
        }
        var suffMap: [(Int, [SuffRow])] = []
        for slen in 0...min(7, n - 1) {
            let rows = getSuffs(slen == 0 ? "" : String(chars[(n - slen)..<n]))
            if !rows.isEmpty { suffMap.append((slen, rows)) }
        }

        var candidates: [MorphCandidate] = []
        var seenKeys = Set<String>()
        for (plen, pRows) in prefMap {
            for (slen, xRows) in suffMap where plen + slen < n {
                let stemSurf = String(chars[plen..<(n - slen)])
                let sRows = getStems(stemSurf)
                guard !sRows.isEmpty else { continue }
                let prefSurf = plen == 0 ? "" : String(chars[0..<plen])
                let suffSurf = slen == 0 ? "" : String(chars[(n - slen)..<n])
                appendCompatible(
                    prefSurf: prefSurf, stemSurf: stemSurf, suffSurf: suffSurf,
                    pRows: pRows, sRows: sRows, xRows: xRows,
                    tok: tok, nextStartsWithAl: nextStartsWithAl,
                    seenKeys: &seenKeys, into: &candidates
                )
            }
        }

        if candidates.isEmpty {
            return wiktionaryFallback(tok)
        }
        candidates.sort {
            if $0.score != $1.score { return $0.score > $1.score }
            if $0.pos != $1.pos { return $0.pos < $1.pos }
            return $0.lemmaNorm < $1.lemmaNorm
        }
        return collapseDuplicates(candidates, limit: maxCandidates)
    }

    private func appendCompatible(
        prefSurf: String, stemSurf: String, suffSurf: String,
        pRows: [PrefRow], sRows: [StemRow], xRows: [SuffRow],
        tok: ArabicTokenSpan, nextStartsWithAl: Bool,
        seenKeys: inout Set<String>, into candidates: inout [MorphCandidate]
    ) {
        for p in pRows {
            for s in sRows where compatAb.contains(catKey(p.cat, s.cat)) {
                for x in xRows where compatBc.contains(catKey(s.cat, x.cat)) && compatAc.contains(catKey(p.cat, x.cat))
                {
                    let cand = buildCandidate(
                        prefSurf: prefSurf, stemSurf: stemSurf, suffSurf: suffSurf,
                        p: p, s: s, x: x, tok: tok, nextStartsWithAl: nextStartsWithAl,
                        seenKeys: &seenKeys
                    )
                    if let cand { candidates.append(cand) }
                }
            }
        }
    }

    private func nonEmptyFeature(_ primary: String, fallback: String, skipUnknown: Bool) -> String {
        if primary == "na" || primary.isEmpty || (skipUnknown && primary == "u") {
            return fallback
        }
        return primary
    }

    private func buildCandidate(
        prefSurf: String, stemSurf: String, suffSurf: String,
        p: PrefRow, s: StemRow, x: SuffRow,
        tok: ArabicTokenSpan, nextStartsWithAl: Bool,
        seenKeys: inout Set<String>
    ) -> MorphCandidate? {
        let cas = nonEmptyFeature(x.cas, fallback: s.cas, skipUnknown: true)
        let sttRaw = nonEmptyFeature(x.stt, fallback: s.stt, skipUnknown: true)
        let stt =
            (p.prc0 == "Al_det" && (sttRaw == "i" || sttRaw == "na" || sttRaw == "u" || sttRaw.isEmpty)) ? "d" : sttRaw
        let mod = (s.pos == "verb" && s.asp == "i") ? nonEmptyFeature(x.mod, fallback: s.mod, skipUnknown: true) : "na"
        let genRaw = nonEmptyFeature(x.gen, fallback: s.gen, skipUnknown: false)
        let numRaw = nonEmptyFeature(x.num, fallback: s.num, skipUnknown: false)
        let (per, gen, num) = resolveVerbPgn(
            pos: s.pos, asp: s.asp, pGloss: p.gloss, bw: x.bw, sPer: s.per, gen: genRaw, num: numRaw)
        let wordDiacRaw = stripHashAndTatweel(p.diac + s.diac + x.diac)
        let isMaPrep =
            s.lexNorm == "مع" && s.pos == "noun" && (wordDiacRaw == "مَعٌ" || (wordDiacRaw == "مَع" && cas == "u"))
        let wordDiac = isMaPrep ? "مَعَ" : wordDiacRaw
        let casEff = isMaPrep ? "a" : cas
        let dk =
            "\(wordDiac)|\(s.lexNorm)|\(s.pos)|\(p.prc3)|\(p.prc2)|\(p.prc1)|\(p.prc0)"
            + "|\(x.enc0)|\(s.asp)|\(s.vox)|\(mod)|\(casEff)"
        guard seenKeys.insert(dk).inserted else { return nil }

        let lSkel = ArabicGrammarNormalizer.skelAr(s.lex)
        let wikt = lookupWiktionary(pos: s.pos, lemmaNorm: s.lexNorm, lemmaSkel: lSkel)
        let root = s.root.isEmpty ? (wikt?.root.replacingOccurrences(of: "-", with: ".") ?? "") : s.root
        let wf = wikt?.verbForm ?? ""
        let vf = (s.pos == "verb" && !wf.isEmpty) ? wf : inferVerbForm(patAbs: s.patAbs, lemmaSkel: lSkel, pos: s.pos)
        let (oPen, oNotes) = orthoPenalty(userUnfolded: tok.cleanUnfolded, candDiac: wordDiac)
        let dPen = diacMismatchPenalty(
            userVoc: tok.userDiacSkeleton, candDiac: wordDiac, nextStartsWithAl: nextStartsWithAl)
        let score = scoreCandidate(
            lp: s.lp, oPen: oPen, dPen: dPen, tok: tok, wordDiac: wordDiac,
            pos: s.pos, vox: s.vox, lemmaNorm: s.lexNorm, cas: casEff, stt: stt,
            p: p, enc0: x.enc0, bw: x.bw, wikt: wikt
        )
        return MorphCandidate(
            source: "camel_morph", prefixSurf: prefSurf, stemSurf: stemSurf, suffixSurf: suffSurf,
            prefixDiac: p.diac.replacingOccurrences(of: "#", with: ""),
            stemDiac: s.diac.replacingOccurrences(of: "#", with: ""),
            suffixDiac: x.diac.replacingOccurrences(of: "#", with: ""),
            wordDiac: wordDiac, lemmaDiac: s.lex, lemmaNorm: s.lexNorm, lemmaSkel: lSkel,
            pos: s.pos, udPos: s.ud, gloss: s.gloss, prefixGloss: p.gloss, suffixGloss: x.gloss,
            root: root, pattern: s.pattern, patternAbstract: s.patAbs, verbForm: vf,
            prc3: p.prc3, prc2: p.prc2, prc1: p.prc1, prc0: p.prc0, enc0: x.enc0,
            asp: s.asp, vox: s.vox, mod: mod, per: per, gen: gen, num: num,
            stt: stt, cas: casEff, rat: s.rat, bw: x.bw,
            posLexLogprob: s.lp, score: score, governedMod: "", wikt: wikt, orthoNotes: oNotes
        )
    }

    private func stripHashAndTatweel(_ value: String) -> String {
        value.replacingOccurrences(of: "#", with: "").replacingOccurrences(of: "\u{0640}", with: "")
    }

    private func wiktionaryFallback(_ tok: ArabicTokenSpan) -> [MorphCandidate] {
        getWikt(bySkel: false, key: tok.norm).prefix(4).map { w in
            MorphCandidate(
                source: "wiktionary_fallback", prefixSurf: "", stemSurf: tok.norm, suffixSurf: "",
                prefixDiac: "", stemDiac: tok.cleanUnfolded, suffixDiac: "", wordDiac: tok.cleanUnfolded,
                lemmaDiac: tok.cleanUnfolded, lemmaNorm: tok.norm,
                lemmaSkel: ArabicGrammarNormalizer.skelAr(tok.cleanUnfolded),
                pos: w.pos, udPos: "", gloss: w.glosses, prefixGloss: "", suffixGloss: "",
                root: w.root.replacingOccurrences(of: "-", with: "."), pattern: "", patternAbstract: "",
                verbForm: w.pos == "verb" ? w.verbForm : "",
                prc3: "0", prc2: "0", prc1: "0", prc0: "0", enc0: "0",
                asp: "na", vox: "na", mod: "na", per: "na", gen: "na", num: "na",
                stt: "na", cas: "na", rat: "na", bw: "",
                posLexLogprob: -10.0, score: w.isColloquial ? -3.0 : -2.0,
                governedMod: "", wikt: w, orthoNotes: []
            )
        }
    }

    private func collapseDuplicates(_ candidates: [MorphCandidate], limit: Int) -> [MorphCandidate] {
        var out: [MorphCandidate] = []
        var seen = Set<String>()
        for c in candidates {
            let prc2Grp = c.prc2.hasPrefix("fa_") ? "fa" : (c.prc2.hasPrefix("wa_") ? "wa" : c.prc2)
            let pgn = c.pos == "verb" ? "\(c.per):\(c.gen):\(c.num)" : ""
            let k =
                "\(c.lemmaSkel)|\(c.pos)|\(c.prc3)|\(prc2Grp)|\(c.prc1)|\(c.prc0)"
                + "|\(c.enc0)|\(c.asp)|\(c.vox)|\(c.verbForm)|\(pgn)"
            guard seen.insert(k).inserted else { continue }
            out.append(c)
            if out.count >= limit { break }
        }
        return out
    }

    private func lookupWiktionary(pos: String, lemmaNorm: String, lemmaSkel: String) -> WiktRow? {
        var desired = Self.posWiktMap[pos] ?? [pos]
        if lemmaNorm == "مع" { desired.insert("prep") }
        var rows = getWikt(bySkel: true, key: lemmaSkel).filter { desired.contains($0.pos) }
        if rows.isEmpty {
            let normRows = getWikt(bySkel: false, key: lemmaNorm).filter { desired.contains($0.pos) }
            rows = (pos == "verb" && lemmaSkel.unicodeScalars.contains(ArabicGrammarNormalizer.shadda)) ? [] : normRows
        }
        return rows.min { a, b in
            wiktRank(a, pos: pos) < wiktRank(b, pos: pos)
        }
    }

    private func wiktRank(_ r: WiktRow, pos: String) -> Int {
        (r.isColloquial ? 100 : 0)
            + (r.usageNotes.isEmpty ? 20 : 0)
            + (pos == "verb" && !r.verbForm.isEmpty ? 0 : 5)
            + (r.derivType.isEmpty ? 2 : 0)
    }

    // MARK: - Scoring & Reranking

    private func scoreCandidate(
        lp: Double, oPen: Double, dPen: Double, tok: ArabicTokenSpan, wordDiac: String,
        pos: String, vox: String, lemmaNorm: String, cas: String, stt: String,
        p: PrefRow, enc0: String, bw: String, wikt: WiktRow?
    ) -> Double {
        var base = max(lp, -22.0) * 0.55 - oPen * 1.4 - dPen * 1.5
        if lp <= -90.0 { base -= 3.5 }
        if let firstTan = tok.trailingTanween.unicodeScalars.first {
            let wantCas =
                firstTan == ArabicGrammarNormalizer.fathatan
                ? "a"
                : (firstTan == ArabicGrammarNormalizer.dammatan ? "n" : "g")
            if pos == "verb" { base -= 10.0 } else if cas == wantCas { base += 2.2 }
            if stt == "i" { base += 0.6 }
        }
        let clitics = [p.prc3, p.prc2, p.prc1, p.prc0, enc0].filter { $0 != "0" }.count
        base -= Double(clitics) * 0.35
        base += cliticPenalty(p: p, pos: pos, vox: vox, bw: bw, hasVoc: !tok.userDiacSkeleton.isEmpty)
        let diacScalars = Array(wordDiac.unicodeScalars)
        let endsWithFathatan =
            diacScalars.last == "\u{064B}"
            || (diacScalars.count >= 2
                && diacScalars[diacScalars.count - 2] == "\u{064B}"
                && diacScalars.last == "\u{0627}")
        if tok.cleanUnfolded.hasSuffix("ا") && ["noun", "adj", "adv"].contains(pos) && cas == "a" && stt == "i"
            && endsWithFathatan
        {
            base += 1.4
        }
        let freq = getFreq(lemmaNorm)
        if freq > 0 { base += min(log10(Double(freq) + 1.0) * 0.35, 2.2) }
        if let wikt, !wikt.glosses.isEmpty, !wikt.isColloquial { base += 0.9 }
        base += casualBoost(userUnfolded: tok.cleanUnfolded, wordDiac: wordDiac, pos: pos, lemmaNorm: lemmaNorm)
        return base
    }

    private func cliticPenalty(p: PrefRow, pos: String, vox: String, bw: String, hasVoc: Bool) -> Double {
        var delta = 0.0
        if p.prc3 != "0" {
            delta -= 3.0
            if p.prc2 != "0" || p.prc1 != "0" { delta -= 1.8 }
        }
        if p.prc1 == "la_rc" || p.prc1 == "ta_prep" {
            delta -= 3.2
        } else if p.prc1 == "la_emph" {
            delta -= 2.2
        } else if p.prc1 == "bi_part" {
            delta -= 2.5
        }
        if Self.rarePrc2.contains(p.prc2) { delta -= 0.15 }
        if pos == "abbrev" { delta -= 1.5 }
        if pos == "noun_prop" { delta -= 0.8 }
        if bw.contains("IVSUFF_SUBJ:FP") || bw.contains("IVSUFF_SUBJ:3FP") { delta -= 2.5 }
        if !hasVoc && (bw.contains("NSUFF_MASC_DU_ACC_POSS") || bw.contains("NSUFF_MASC_DU_GEN_POSS")) {
            delta -= 0.65
        }
        if pos == "verb" && vox == "p" && !hasVoc { delta -= 1.6 }
        return delta
    }

    private func casualBoost(userUnfolded: String, wordDiac: String, pos: String, lemmaNorm: String) -> Double {
        guard let rules = Self.casualBoosts[ArabicGrammarNormalizer.normAr(userUnfolded)] else { return 0 }
        let firstScalar = wordDiac.unicodeScalars.first
        for (wantLem, wantPos, bonus) in rules {
            guard pos == wantPos, lemmaNorm == ArabicGrammarNormalizer.normAr(wantLem) else { continue }
            if userUnfolded.hasPrefix("إ"), let firstScalar, firstScalar != "إ", firstScalar != "ٱ" { continue }
            if userUnfolded.hasPrefix("أ"), let firstScalar, firstScalar != "أ", firstScalar != "ٱ" { continue }
            if wantLem.unicodeScalars.contains("\u{0670}") && !wordDiac.contains("لَٰكِ") { continue }
            return bonus
        }
        return 0
    }

    private func orthoPenalty(userUnfolded: String, candDiac: String) -> (Double, [String]) {
        let uChars = Array(userUnfolded)
        let cChars = Array(ArabicGrammarNormalizer.stripAll(candDiac))
        guard uChars.count == cChars.count else { return (3.0, []) }
        var pen = 0.0
        var notes: [String] = []
        var seen = Set<String>()
        func addNote(_ s: String) {
            if seen.insert(s).inserted { notes.append(s) }
        }
        let hamzaAlif: Set<Character> = ["أ", "إ", "آ"]
        for i in uChars.indices where uChars[i] != cChars[i] {
            let u = uChars[i]
            let c = cChars[i]
            if u == "ا" && hamzaAlif.contains(c) {
                pen += 0.35
                addNote("Hamza omitted (“\(u)” for “\(c)”).")
            } else if hamzaAlif.contains(u) && hamzaAlif.contains(c) {
                pen += 4.5
            } else if hamzaAlif.contains(u) && c == "ا" {
                pen += 3.0
            } else if u == "ي" && c == "ى" && i == uChars.count - 1 {
                pen += 0.45
                addNote("ي written for final ى.")
            } else if u == "ى" && c == "ي" && i == uChars.count - 1 {
                pen += 1.2
            } else if u == "ه" && c == "ة" && i == uChars.count - 1 {
                pen += 0.4
                addNote("ه written for final ة.")
            } else if u == "ة" && c == "ه" && i == uChars.count - 1 {
                pen += 2.5
            } else {
                pen += 1.5
            }
        }
        return (pen, notes)
    }

    private func diacMismatchPenalty(userVoc: String, candDiac: String, nextStartsWithAl: Bool) -> Double {
        guard !userVoc.isEmpty else { return 0 }
        let up = extractMarks(userVoc)
        let cp = extractMarks(candDiac)
        guard up.count == cp.count else { return 0 }
        let vowels: Set<Unicode.Scalar> = [
            ArabicGrammarNormalizer.fatha, ArabicGrammarNormalizer.damma, ArabicGrammarNormalizer.kasra
        ]
        var pen = 0.0
        for i in up.indices {
            let (ub, um) = up[i]
            let cm = cp[i].marks
            guard !um.isEmpty else { continue }
            if i == up.count - 1 && nextStartsWithAl && ub == "ت"
                && um.contains(ArabicGrammarNormalizer.kasra)
                && cm.contains(ArabicGrammarNormalizer.sukun)
            {
                continue
            }
            let uv = um.intersection(vowels)
            let cv = cm.intersection(vowels)
            if !uv.isEmpty && !cv.isEmpty && uv != cv { pen += 5.0 }
            if !uv.isEmpty && cm.contains(ArabicGrammarNormalizer.sukun) { pen += 4.5 }
            if um.contains(ArabicGrammarNormalizer.shadda) && !cm.contains(ArabicGrammarNormalizer.shadda) {
                pen += 3.5
            }
            if um.contains(ArabicGrammarNormalizer.sukun) && !cv.isEmpty { pen += 2.5 }
        }
        return pen
    }

    private func extractMarks(_ s: String) -> [(base: Unicode.Scalar, marks: Set<Unicode.Scalar>)] {
        var out: [(Unicode.Scalar, Set<Unicode.Scalar>)] = []
        for scalar in s.unicodeScalars where scalar != "\u{0640}" && scalar != "#" {
            if ArabicGrammarNormalizer.isHarakat(scalar) {
                if !out.isEmpty { out[out.count - 1].1.insert(scalar) }
            } else {
                out.append((scalar == "\u{0671}" ? "\u{0627}" : scalar, []))
            }
        }
        return out
    }

    func rerankWithContext(_ allCands: [[MorphCandidate]], arTokens: [ArabicTokenSpan]) -> [[MorphCandidate]] {
        var out: [[MorphCandidate]] = []
        for i in allCands.indices {
            let cands = allCands[i]
            guard !cands.isEmpty else {
                out.append([])
                continue
            }
            let prev = i > 0 ? out[i - 1].first : nil
            let prevNorm = i > 0 ? arTokens[i - 1].norm : ""
            let prevUnf = i > 0 ? arTokens[i - 1].cleanUnfolded : ""
            let eff = effectiveGovernor(prev: prev, prevNorm: prevNorm)
            let nextNorm = i + 1 < allCands.count ? arTokens[i + 1].norm : ""
            let nextFirst = i + 1 < allCands.count ? allCands[i + 1].first : nil

            let ranked = cands.sorted { a, b in
                let sa = contextScore(
                    a, tok: arTokens[i], prev: prev, eff: eff, nextNorm: nextNorm, nextFirst: nextFirst)
                let sb = contextScore(
                    b, tok: arTokens[i], prev: prev, eff: eff, nextNorm: nextNorm, nextFirst: nextFirst)
                return sa > sb
            }
            var top = ranked[0]
            if top.pos == "verb" && top.asp == "i" {
                if eff == "jussive_next" {
                    top.governedMod = "j"
                } else if eff == "subjunctive_next"
                    || (prevNorm == "ان" && prevUnf != "إن" && prev?.lemmaDiac != "أَنَّ")
                {
                    top.governedMod = "s"
                }
            }
            out.append([top] + Array(ranked.dropFirst()))
        }
        return out
    }

    private func effectiveGovernor(prev: MorphCandidate?, prevNorm: String) -> String {
        var eff = prevNorm.isEmpty ? "" : (governorEffects[prevNorm] ?? "")
        if prevNorm == "ان", let prev {
            if prev.lemmaDiac == "أَنْ" {
                eff = "subjunctive_next"
            } else if prev.lemmaDiac == "أَنَّ" || prev.lemmaDiac == "إِنَّ"
                || prev.lemmaDiac == "أَنّ" || prev.lemmaDiac == "إِنّ"
            {
                eff = "acc_subject"
            }
        }
        return eff
    }

    private func contextScore(
        _ c: MorphCandidate, tok: ArabicTokenSpan, prev: MorphCandidate?,
        eff: String, nextNorm: String, nextFirst: MorphCandidate?
    ) -> Double {
        var b = c.score + prevRelationBonus(c, prev: prev, eff: eff)
        if tok.norm == "علي" && !nextNorm.isEmpty && nextNorm != "ان" && c.pos == "prep" && c.enc0 == "0" {
            b += 1.0
        }
        if isAnSubjunctiveBoost(c, tok: tok, nextFirst: nextFirst) { b += 1.4 }
        b += adjAgreementBonus(c, prev: prev)
        return b
    }

    private func prevRelationBonus(_ c: MorphCandidate, prev: MorphCandidate?, eff: String) -> Double {
        let afterPrep = (prev?.enc0 == "0" && prev?.pos == "prep") || eff == "genitive_next"
        guard afterPrep else { return governorBonus(c, eff: eff) }
        guard prev == nil || prev?.enc0 == "0" else { return 0 }
        var delta = (Self.nominalPos.contains(c.pos) || c.prc0 == "Al_det") ? 1.6 : 0.0
        if c.cas == "g" { delta += 0.9 }
        if c.pos == "verb" { delta -= 1.8 }
        return delta
    }

    private func isAnSubjunctiveBoost(_ c: MorphCandidate, tok: ArabicTokenSpan, nextFirst: MorphCandidate?) -> Bool {
        guard tok.norm == "ان", tok.cleanUnfolded != "إن", c.lemmaDiac == "أَنْ" else { return false }
        let noShadda = !tok.userDiacSkeleton.unicodeScalars.contains(ArabicGrammarNormalizer.shadda)
        return noShadda && nextFirst?.pos == "verb" && nextFirst?.asp == "i"
    }

    private func adjAgreementBonus(_ c: MorphCandidate, prev: MorphCandidate?) -> Double {
        guard let prev, Self.nounLikePos.contains(prev.pos), c.pos == "adj" else { return 0 }
        var delta = (prev.stt == c.stt && (c.stt == "d" || c.stt == "i")) ? 0.6 : 0.0
        if prev.gen == c.gen && (c.gen == "m" || c.gen == "f") { delta += 0.4 }
        return delta
    }

    private func governorBonus(_ c: MorphCandidate, eff: String) -> Double {
        switch eff {
        case "jussive_next":
            return (c.pos == "verb" && c.asp == "i" ? 2.4 : 0) + (c.mod == "j" ? 1.1 : 0)
        case "subjunctive_next":
            return (c.pos == "verb" && c.asp == "i" ? 2.4 : 0) + (c.mod == "s" ? 1.1 : 0)
        case "fut_ind":
            return (c.pos == "verb" && c.asp == "i" ? 2.4 : 0) + (c.mod == "i" ? 0.8 : 0)
        case "verb_marker":
            return c.pos == "verb" ? 1.8 : 0
        case "sub_or_acc":
            if c.pos == "verb" && c.asp == "i" { return 1.2 + (c.mod == "s" ? 0.9 : 0) }
            if Self.nominalPos.contains(c.pos) || c.prc0 == "Al_det" { return 0.6 }
            return 0
        case "acc_subject":
            return (Self.nominalPos.contains(c.pos) || c.cas == "a") ? 0.8 : 0
        default:
            return 0
        }
    }
}
