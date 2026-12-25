import Foundation

/// Productive verb/nominal suffix peelers and clause construction detector for Persian (`fa`).
struct FaGrammarSyntax {
    private struct FaPrefMode {
        let rem: String
        let mode: String
        let isNeg: Bool
        let pDisp: String
    }

    let host: FaGrammarAnalyzer

    func peelPersianVerb(raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 2 else { return nil }
        var objTrials: [(core: String, objCl: FaGrammarRules.FaEncliticPron?)] = [(norm, nil)]
        for ep in FaGrammarRules.encliticPron {
            if (ep.suffix.count == 1 || ep.suffix.count == 3) && norm.hasSuffix(ep.suffix)
                && norm.count - ep.suffix.count >= 3
            {
                objTrials.append((String(norm.dropLast(ep.suffix.count)), ep))
            }
        }
        for (core, objCl) in objTrials {
            if let e = tryPeelPerfVerb(raw: raw, norm: norm, core: core, objCl: objCl) { return e }
            if let e = tryPeelPrefixedVerb(raw: raw, norm: norm, core: core, objCl: objCl) { return e }
        }
        return nil
    }

    private func tryPeelPerfVerb(
        raw: String, norm: String, core: String, objCl: FaGrammarRules.FaEncliticPron?
    ) -> UniversalEntry? {
        for (copS, cp, cn, clbl) in FaGrammarRules.perfCopulas {
            guard core.hasSuffix("ه\(copS)") && core.count > copS.count + 2 else { continue }
            var body = String(core.dropLast(copS.count + 1))
            var neg = false
            if body.hasPrefix("ن") && host.pastStems[FaGrammarRules.foldFa(body)] == nil
                && host.pastStems[String(body.dropFirst())] != nil
            {
                neg = true
                body = String(body.dropFirst())
            }
            guard let (inf, _) = host.pastStems[body] else { continue }
            let vg = host.verbGlossAndNote(inf)
            let cids =
                (neg ? ["fa:verb:na_neg"] : []) + ["fa:tense:PRF", "fa:verb:endings"]
                + (objCl != nil ? ["fa:clitic:pron"] : [])
            let cards = host.enrichCardsFa(host.helper.cardsForIds(cids), norm: norm, lem: inf, pos: "verb")
            let morphs =
                (neg ? [MorphemePiece(form: "ن", gloss: "not", role: "prefix")] : [])
                + [
                    MorphemePiece(form: "\(body)ه", gloss: "\(vg.short) (ptcp.)", role: "verb_stem"),
                    MorphemePiece(form: copS, gloss: clbl, role: "ending")
                ]
                + (objCl.map { [MorphemePiece(form: $0.suffix, gloss: $0.gloss, role: "clitic")] } ?? [])
            var feats: [String: String] = ["per": cp, "num": cn, "aspect": "perf"]
            if neg { feats["neg"] = "yes" }
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: inf, pos: "verb", shortGloss: vg.short, senses: vg.senses,
                    cards: cards, subpos: (neg ? "neg " : "") + clbl, morphemes: morphs,
                    features: feats, paradigm: host.faParadigm(inf),
                    meta: V2NotesConcepts(
                        usageNotes: vg.unote, extraNote: vg.unote,
                        extraConcepts: ["fa:mi_be_verb_prefixes"]
                    )
                )
            )
        }
        return nil
    }

    private func tryPeelPrefixedVerb(
        raw: String, norm: String, core: String, objCl: FaGrammarRules.FaEncliticPron?
    ) -> UniversalEntry? {
        for pm in buildPrefModes(core: core, hasObjClitic: objCl != nil) {
            if Set(["mi", "be", "neg_only"]).contains(pm.mode),
                let e = tryMatchPresStem(raw: raw, norm: norm, pm: pm, objCl: objCl)
            {
                return e
            }
            if Set(["mi", "neg_only", "bare"]).contains(pm.mode),
                let e = tryMatchPastStem(raw: raw, norm: norm, pm: pm, objCl: objCl)
            {
                return e
            }
        }
        return nil
    }

    private func buildPrefModes(core: String, hasObjClitic: Bool) -> [FaPrefMode] {
        var out: [FaPrefMode] = []
        if core.hasPrefix("نمی") && core.count >= 5 {
            out.append(FaPrefMode(rem: String(core.dropFirst(3)), mode: "mi", isNeg: true, pDisp: "نمی‌"))
        }
        if core.hasPrefix("می") && core.count >= 4 {
            out.append(FaPrefMode(rem: String(core.dropFirst(2)), mode: "mi", isNeg: false, pDisp: "می‌"))
        }
        if core.hasPrefix("بی") && core.count >= 3 {
            out.append(FaPrefMode(rem: String(core.dropFirst()), mode: "be", isNeg: false, pDisp: "ب"))
            out.append(FaPrefMode(rem: "آ\(core.dropFirst(2))", mode: "be", isNeg: false, pDisp: "بی"))
        } else if core.hasPrefix("ب") && core.count >= 2 {
            out.append(FaPrefMode(rem: String(core.dropFirst()), mode: "be", isNeg: false, pDisp: "ب"))
        }
        if core.hasPrefix("نی") && core.count >= 3 && !core.hasPrefix("نیست") {
            out.append(FaPrefMode(rem: "آ\(core.dropFirst(2))", mode: "neg_only", isNeg: true, pDisp: "نی"))
            out.append(FaPrefMode(rem: String(core.dropFirst()), mode: "neg_only", isNeg: true, pDisp: "ن"))
        } else if core.hasPrefix("ن") && core.count >= 3 && !core.hasPrefix("نمی") {
            out.append(FaPrefMode(rem: String(core.dropFirst()), mode: "neg_only", isNeg: true, pDisp: "ن"))
        }
        if !hasObjClitic || core.count >= 3 {
            out.append(FaPrefMode(rem: core, mode: "bare", isNeg: false, pDisp: ""))
        }
        return out
    }

    private func tryMatchPresStem(
        raw: String, norm: String, pm: FaPrefMode, objCl: FaGrammarRules.FaEncliticPron?
    ) -> UniversalEntry? {
        if (pm.mode == "be" || pm.mode == "neg_only") && objCl == nil,
            let e = tryBareImperativeFa(raw: raw, norm: norm, pm: pm)
        {
            return e
        }
        for end in FaGrammarRules.presEndings {
            guard pm.rem.hasSuffix(end.ending) && pm.rem.count > end.ending.count else { continue }
            let stCand = String(pm.rem.dropLast(end.ending.count))
            let cands =
                (stCand.hasSuffix("ی") && stCand.count >= 2)
                ? [stCand, String(stCand.dropLast())] : [stCand]
            for sc in cands {
                guard let (inf, stCol) = host.presStems[sc] else { continue }
                return buildPresVerbEntryFa(
                    raw: raw, norm: norm, pm: pm, sc: sc, inf: inf,
                    isCol: stCol || end.isColloq, end: end, objCl: objCl
                )
            }
        }
        return nil
    }

    private func tryBareImperativeFa(raw: String, norm: String, pm: FaPrefMode) -> UniversalEntry? {
        guard let (inf, isC) = host.presStems[pm.rem] else { return nil }
        let vg = host.verbGlossAndNote(inf)
        let cids = [pm.isNeg ? "fa:verb:na_neg" : "fa:verb:be_prefix"] + (isC ? ["fa:reg:tehrani"] : [])
        let cards = host.enrichCardsFa(host.helper.cardsForIds(cids), norm: norm, lem: inf, pos: "verb")
        var feats: [String: String] = ["per": "2", "num": "sg", "mood": "imp"]
        if pm.isNeg { feats["neg"] = "yes" }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: inf, pos: "verb", shortGloss: vg.short, senses: vg.senses,
                cards: cards, subpos: pm.isNeg ? "2sg neg. imp." : "2sg imp.",
                morphemes: [
                    MorphemePiece(form: pm.pDisp, gloss: pm.isNeg ? "don’t!" : "imp.", role: "prefix"),
                    MorphemePiece(form: pm.rem, gloss: vg.short, role: "verb_stem")
                ],
                features: feats, paradigm: host.faParadigm(inf),
                meta: V2NotesConcepts(
                    usageNotes: vg.unote, extraNote: vg.unote,
                    extraConcepts: ["fa:mi_be_verb_prefixes", "core:imperative"]
                )
            )
        )
    }

    private func buildPresVerbEntryFa(
        raw: String, norm: String, pm: FaPrefMode, sc: String, inf: String,
        isCol: Bool, end: FaGrammarRules.FaVerbEnding, objCl: FaGrammarRules.FaEncliticPron?
    ) -> UniversalEntry {
        let vg = host.verbGlossAndNote(inf)
        let isSubj = pm.mode == "be" || pm.mode == "neg_only"
        var cids: [String] = []
        if pm.isNeg { cids.append("fa:verb:na_neg") }
        if pm.mode == "mi" {
            cids.append(contentsOf: ["fa:verb:mi_prefix", "fa:tense:PRS"])
        } else {
            cids.append("fa:verb:be_prefix")
        }
        cids.append("fa:verb:endings")
        if isCol { cids.append("fa:reg:tehrani") }
        if objCl != nil { cids.append("fa:clitic:pron") }
        let cards = host.enrichCardsFa(host.helper.cardsForIds(cids), norm: norm, lem: inf, pos: "verb")
        let pGl = pm.mode == "mi" ? (pm.isNeg ? "not+impf." : "impf.") : (pm.isNeg ? "not (subj.)" : "subj.")
        let morphs =
            [
                MorphemePiece(form: pm.pDisp, gloss: pGl, role: "prefix"),
                MorphemePiece(form: sc, gloss: vg.short, role: "pres_stem"),
                MorphemePiece(form: end.ending, gloss: end.label, role: "ending")
            ] + (objCl.map { [MorphemePiece(form: $0.suffix, gloss: $0.gloss, role: "clitic")] } ?? [])
        let zwnjNote =
            (pm.mode == "mi" && !raw.contains(FaGrammarRules.zwnj))
            ? "Written without ZWNJ نیم‌فاصله (canonical: می‌…)." : ""
        var feats: [String: String] = ["per": end.per, "num": end.num]
        if isSubj { feats["mood"] = "subj" } else { feats["tense"] = "pres" }
        if pm.isNeg { feats["neg"] = "yes" }
        if isCol { feats["register"] = "colloquial" }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: inf, pos: "verb", shortGloss: vg.short, senses: vg.senses,
                cards: cards,
                subpos: "\(end.label) \(isSubj ? "subj." : "pres.")\(pm.isNeg ? " neg" : "")",
                morphemes: morphs, features: feats, paradigm: host.faParadigm(inf),
                meta: V2NotesConcepts(
                    usageNotes: vg.unote,
                    extraNote: "\(vg.unote) \(zwnjNote)".trimmingCharacters(in: .whitespaces),
                    extraConcepts: ["fa:mi_be_verb_prefixes"] + (isCol ? ["fa:tehrani_spoken_shifts"] : [])
                )
            )
        )
    }

    private func tryMatchPastStem(
        raw: String, norm: String, pm: FaPrefMode, objCl: FaGrammarRules.FaEncliticPron?
    ) -> UniversalEntry? {
        if (pm.mode == "neg_only" || pm.mode == "bare") && pm.rem.hasSuffix("ه") && pm.rem.count >= 3
            && objCl == nil,
            let e = tryPastParticipleFa(raw: raw, norm: norm, pm: pm)
        {
            return e
        }
        let safeBarePast: Set<String> = [
            "کرد", "شد", "گفت", "رفت", "داشت", "دید", "آمد", "خواست", "داد", "گرفت", "توانست", "دانست"
        ]
        for end in FaGrammarRules.pastEndings {
            if !end.ending.isEmpty && (!pm.rem.hasSuffix(end.ending) || pm.rem.count <= end.ending.count) {
                continue
            }
            if pm.mode == "bare" && end.ending == "ن" && objCl == nil { continue }
            let stCand = !end.ending.isEmpty ? String(pm.rem.dropLast(end.ending.count)) : pm.rem
            guard let (inf, stCol) = host.pastStems[stCand] else { continue }
            if pm.mode == "bare" && end.ending.isEmpty && objCl == nil && !safeBarePast.contains(stCand),
                let lx = host.faLex(stCand).first,
                Set(["noun", "adj", "prep", "adv"]).contains(lx.pos) && lx.freqRank < 1500
            {
                continue
            }
            return buildPastVerbEntryFa(
                raw: raw, norm: norm, pm: pm, stCand: stCand, inf: inf,
                isCol: stCol || end.isColloq, end: end, objCl: objCl
            )
        }
        return nil
    }

    private func tryPastParticipleFa(raw: String, norm: String, pm: FaPrefMode) -> UniversalEntry? {
        let stem = String(pm.rem.dropLast())
        guard let (inf, _) = host.pastStems[stem] else { return nil }
        let vg = host.verbGlossAndNote(inf)
        let cids = (pm.isNeg ? ["fa:verb:na_neg"] : []) + ["fa:tense:PRF"]
        let cards = host.enrichCardsFa(host.helper.cardsForIds(cids), norm: norm, lem: inf, pos: "verb")
        let morphs =
            (pm.isNeg ? [MorphemePiece(form: "ن", gloss: "not", role: "prefix")] : [])
            + [
                MorphemePiece(form: stem, gloss: vg.short, role: "past_stem"),
                MorphemePiece(form: "ه", gloss: "participle", role: "suffix")
            ]
        var feats: [String: String] = ["form": "ptcp", "aspect": "perf"]
        if pm.isNeg { feats["neg"] = "yes" }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: inf, pos: "verb", shortGloss: vg.short, senses: vg.senses,
                cards: cards, subpos: (pm.isNeg ? "neg. " : "") + "past ptcp.",
                morphemes: morphs, features: feats, paradigm: host.faParadigm(inf),
                meta: V2NotesConcepts(
                    usageNotes: vg.unote, extraNote: vg.unote,
                    extraConcepts: ["fa:mi_be_verb_prefixes"]
                )
            )
        )
    }

    private func buildPastVerbEntryFa(
        raw: String, norm: String, pm: FaPrefMode, stCand: String, inf: String,
        isCol: Bool, end: FaGrammarRules.FaVerbEnding, objCl: FaGrammarRules.FaEncliticPron?
    ) -> UniversalEntry {
        let vg = host.verbGlossAndNote(inf)
        let tCid = pm.mode == "mi" ? "fa:tense:PST_IPFV" : "fa:tense:PST"
        var cids: [String] = []
        if pm.isNeg { cids.append("fa:verb:na_neg") }
        if pm.mode == "mi" { cids.append("fa:verb:mi_prefix") }
        cids.append(tCid)
        if !end.ending.isEmpty { cids.append("fa:verb:endings") }
        if isCol { cids.append("fa:reg:tehrani") }
        if objCl != nil { cids.append("fa:clitic:pron") }
        let cards = host.enrichCardsFa(host.helper.cardsForIds(cids), norm: norm, lem: inf, pos: "verb")
        var morphs: [MorphemePiece] = []
        if !pm.pDisp.isEmpty {
            let pGl = (pm.isNeg && pm.mode == "mi") ? "not+impf." : (pm.mode == "mi" ? "impf." : "not")
            morphs.append(MorphemePiece(form: pm.pDisp, gloss: pGl, role: "prefix"))
        }
        morphs.append(MorphemePiece(form: stCand, gloss: vg.short, role: "past_stem"))
        if !end.ending.isEmpty { morphs.append(MorphemePiece(form: end.ending, gloss: end.label, role: "ending")) }
        if let objCl { morphs.append(MorphemePiece(form: objCl.suffix, gloss: objCl.gloss, role: "clitic")) }
        var feats: [String: String] = [
            "per": end.per, "num": end.num, "tense": pm.mode == "mi" ? "past_impf" : "past"
        ]
        if pm.isNeg { feats["neg"] = "yes" }
        if isCol { feats["register"] = "colloquial" }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: inf, pos: "verb", shortGloss: vg.short, senses: vg.senses,
                cards: cards,
                subpos: "\(end.label) \(pm.mode == "mi" ? "past impf." : "past")\(pm.isNeg ? " neg" : "")",
                morphemes: morphs, features: feats, paradigm: host.faParadigm(inf),
                meta: V2NotesConcepts(
                    usageNotes: vg.unote, extraNote: vg.unote,
                    extraConcepts: ["fa:mi_be_verb_prefixes"]
                )
            )
        )
    }

    func peelNominalFa(raw: String, norm: String, ezafe: Bool) -> UniversalEntry? {
        guard norm.count >= 3 else { return nil }
        if let e = tryPeelComparativeFa(raw: raw, norm: norm, ezafe: ezafe) { return e }
        if let e = tryPeelEncliticPronFa(raw: raw, norm: norm, ezafe: ezafe) { return e }
        if let e = tryPeelPluralFa(raw: raw, norm: norm, ezafe: ezafe) { return e }
        return tryPeelIndefOrTehraniFa(raw: raw, norm: norm, ezafe: ezafe)
    }

    private func tryPeelComparativeFa(raw: String, norm: String, ezafe: Bool) -> UniversalEntry? {
        for (suf, slbl, roleGl) in [("ترین", "superlative", "most (-est)"), ("تر", "comparative", "more (-er)")] {
            guard norm.hasSuffix(suf) && norm.count - suf.count >= 2 else { continue }
            let st = String(norm.dropLast(suf.count))
            guard let b = host.faLex(st).first(where: { $0.pos == "adj" || $0.pos == "adv" }) else { continue }
            let cl = host.enrichCardsFa(
                host.helper.cards("fa:pos:adj"), norm: norm, lem: b.lemma, pos: "adj", ezafe: ezafe)
            let rom = !b.reading.isEmpty ? b.reading + (suf == "ترین" ? "-tarin" : "-tar") : ""
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "adj", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                    reading: rom, subpos: slbl,
                    morphemes: [
                        MorphemePiece(form: st, gloss: b.shortGloss, role: "adj"),
                        MorphemePiece(form: suf, gloss: roleGl, role: "suffix")
                    ],
                    features: ["degree": suf == "ترین" ? "sup" : "cmp"],
                    meta: V2NotesConcepts(extraNote: "\(slbl.capitalized) of \(b.lemma).")
                )
            )
        }
        return nil
    }

    private func tryPeelEncliticPronFa(raw: String, norm: String, ezafe: Bool) -> UniversalEntry? {
        for ep in FaGrammarRules.encliticPron {
            guard norm.hasSuffix(ep.suffix) && norm.count - ep.suffix.count >= 2 else { continue }
            let (rem, hasPlHa) = stripPluralOrEpentheticBeforeEnclitic(String(norm.dropLast(ep.suffix.count)))
            let candRems = FaGrammarRules.tehraniLexMap[rem].map { [$0.stdLemma, rem] } ?? [rem]
            for cr in candRems {
                guard let b = host.faLex(cr).first(where: { Set(["noun", "adj", "prep", "pron"]).contains($0.pos) })
                else {
                    continue
                }
                let cids =
                    (hasPlHa ? ["fa:noun:plural"] : []) + ["fa:clitic:pron"]
                    + ((ep.isColloq || FaGrammarRules.tehraniLexMap[rem] != nil) ? ["fa:reg:tehrani"] : [])
                let cl = host.enrichCardsFa(
                    host.helper.cardsForIds(cids), norm: norm, lem: b.lemma, pos: b.pos, ezafe: ezafe)
                let morphs =
                    [MorphemePiece(form: rem, gloss: b.shortGloss, role: b.pos)]
                    + (hasPlHa ? [MorphemePiece(form: "ها", gloss: "plural", role: "suffix")] : [])
                    + [MorphemePiece(form: ep.suffix, gloss: ep.gloss, role: "clitic")]
                let rom =
                    !b.reading.isEmpty
                    ? (hasPlHa ? "\(b.reading)-hâ-\(ep.rom)" : "\(b.reading)-\(ep.rom)") : ""
                var feats: [String: String] = ["poss_per": ep.per, "poss_num": ep.num]
                if hasPlHa { feats["num"] = "pl" }
                return host.helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                        reading: rom, subpos: (hasPlHa ? "pl + " : "") + "+\(ep.suffix)",
                        morphemes: morphs, features: feats,
                        meta: V2NotesConcepts(
                            usageNotes: b.usageNotes,
                            extraNote: b.usageNotes.isEmpty
                                ? "\(b.lemma) + enclitic -\(ep.suffix) (\(ep.gloss))." : b.usageNotes,
                            extraConcepts: ["fa:enclitic_pronouns", "core:clitic"]
                        )
                    )
                )
            }
        }
        return nil
    }

    private func stripPluralOrEpentheticBeforeEnclitic(_ baseRem: String) -> (String, Bool) {
        if baseRem.hasSuffix("های") && baseRem.count >= 5 { return (String(baseRem.dropLast(3)), true) }
        if baseRem.hasSuffix("ها") && baseRem.count >= 4 { return (String(baseRem.dropLast(2)), true) }
        if baseRem.hasSuffix("ی") && baseRem.count >= 3 {
            let trimmed = String(baseRem.dropLast())
            let needsDrop = trimmed.hasSuffix("ا") || trimmed.hasSuffix("و") || host.faLex(baseRem).isEmpty
            if needsDrop && !host.faLex(trimmed).isEmpty { return (trimmed, false) }
        }
        return (baseRem, false)
    }

    private func tryPeelPluralFa(raw: String, norm: String, ezafe: Bool) -> UniversalEntry? {
        for (st, psuf, ezFlag) in buildPluralTrialsFa(norm: norm, ezafe: ezafe) {
            let realSt = FaGrammarRules.tehraniLexMap[st]?.stdLemma ?? st
            guard let b = host.faLex(realSt).first(where: { Set(["noun", "adj", "pron"]).contains($0.pos) }) else {
                continue
            }
            let cl = host.enrichCardsFa(
                host.helper.cards("fa:noun:plural"), norm: norm, lem: b.lemma, pos: b.pos, ezafe: ezFlag
            )
            let rom =
                !b.reading.isEmpty
                ? b.reading + (psuf == "های" ? "-hâ-ye" : (psuf.contains("ها") ? "-hâ" : "-ân")) : ""
            let morphs =
                [
                    MorphemePiece(form: st, gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: psuf.contains("ها") ? "ها" : psuf, gloss: "plural", role: "suffix")
                ] + (psuf == "های" ? [MorphemePiece(form: "ی", gloss: "ezafe (-ye)", role: "linker")] : [])
            var feats: [String: String] = ["num": "pl"]
            if ezFlag { feats["ezafe"] = "yes" }
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                    reading: rom, subpos: "pl (-\(psuf))", morphemes: morphs, features: feats,
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes,
                        extraNote: b.usageNotes.isEmpty ? "Plural of \(b.lemma)." : b.usageNotes,
                        extraConcepts: ["core:plural"] + (ezFlag ? ["fa:ezafe_linker"] : [])
                    )
                )
            )
        }
        return nil
    }

    private func buildPluralTrialsFa(norm: String, ezafe: Bool) -> [(String, String, Bool)] {
        var out: [(String, String, Bool)] = []
        if norm.hasSuffix("هایی") && norm.count >= 6 { out.append((String(norm.dropLast(4)), "هایی", false)) }
        if norm.hasSuffix("های") && norm.count >= 5 { out.append((String(norm.dropLast(3)), "های", true)) }
        if norm.hasSuffix("ها") && norm.count >= 4 { out.append((String(norm.dropLast(2)), "ها", ezafe)) }
        if norm.hasSuffix("گانی") && norm.count >= 6 { out.append((String(norm.dropLast(4)) + "ه", "گانی", false)) }
        if norm.hasSuffix("گان") && norm.count >= 5 { out.append((String(norm.dropLast(3)) + "ه", "گان", ezafe)) }
        if norm.hasSuffix("یانی") && norm.count >= 6 { out.append((String(norm.dropLast(4)), "یانی", false)) }
        if norm.hasSuffix("یان") && norm.count >= 5 { out.append((String(norm.dropLast(3)), "یان", ezafe)) }
        if norm.hasSuffix("انی") && norm.count >= 5 { out.append((String(norm.dropLast(3)), "انی", false)) }
        if norm.hasSuffix("ان") && norm.count >= 4 { out.append((String(norm.dropLast(2)), "ان", ezafe)) }
        if norm.hasSuffix("کننده") && norm.count >= 7 { out.append((String(norm.dropLast(5)), "کننده", ezafe)) }
        return out
    }

    private func tryPeelIndefOrTehraniFa(raw: String, norm: String, ezafe: Bool) -> UniversalEntry? {
        if !norm.hasSuffix("های") && norm.count >= 4 {
            let indefPair: (String, String)? =
                norm.hasSuffix("ای")
                ? (String(norm.dropLast(2)), "ای")
                : (norm.hasSuffix("ی") ? (String(norm.dropLast()), "ی") : nil)
            if let (st, ysuf) = indefPair,
                let b = host.faLex(st).first(where: { $0.pos == "noun" || $0.pos == "adj" })
            {
                let isEzY = (st.hasSuffix("ا") || st.hasSuffix("و")) && ysuf == "ی"
                let cid = isEzY ? "fa:syntax:ezafe" : "fa:noun:ye_indef"
                let cl = host.enrichCardsFa(
                    host.helper.cards(cid), norm: norm, lem: b.lemma, pos: b.pos, ezafe: ezafe || isEzY
                )
                let rom = !b.reading.isEmpty ? b.reading + (isEzY ? "-ye" : "-i") : ""
                return host.helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                        reading: rom, subpos: isEzY ? "ezafe -ye" : "indef./rel. -i",
                        morphemes: [
                            MorphemePiece(form: st, gloss: b.shortGloss, role: b.pos),
                            MorphemePiece(
                                form: ysuf, gloss: isEzY ? "ezafe (-ye)" : "a / the…that (-i)", role: "suffix")
                        ],
                        features: isEzY ? ["ezafe": "yes"] : ["indef": "yes"],
                        meta: V2NotesConcepts(
                            extraNote: "\(b.lemma) + \(isEzY ? "ezafe -ye" : "indefinite/relative -i").",
                            extraConcepts: [isEzY ? "fa:ezafe_linker" : "core:indefinite"]
                        )
                    )
                )
            }
        }
        return tryPeelTehraniCopulaOrRa(raw: raw, norm: norm)
    }

    private func tryPeelTehraniCopulaOrRa(raw: String, norm: String) -> UniversalEntry? {
        if norm.hasSuffix("ه") && norm.count >= 4 {
            let st = String(norm.dropLast())
            if let b = host.faLex(st).first(where: { Set(["adj", "adv", "noun"]).contains($0.pos) }) {
                return host.helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: "\(b.shortGloss) is",
                        senses: ["spoken Tehrani \(b.lemma) + است (‘is \(b.shortGloss)’)"],
                        cards: host.helper.cards("fa:clitic:copula", "fa:reg:tehrani"),
                        reading: !b.reading.isEmpty ? "\(b.reading)-e" : "",
                        subpos: "+spoken copula -e",
                        morphemes: [
                            MorphemePiece(form: st, gloss: b.shortGloss, role: b.pos),
                            MorphemePiece(form: "ه", gloss: "is (است)", role: "copula")
                        ],
                        features: ["copula": "3sg_spoken", "register": "colloquial"],
                        meta: V2NotesConcepts(
                            extraNote: "Spoken Tehrani fuses است (‘is’) onto \(b.lemma) as unstressed -ه (-e).",
                            extraConcepts: ["fa:tehrani_spoken_shifts", "core:clitic"]
                        )
                    )
                )
            }
        }
        if norm.hasSuffix("و") && norm.count >= 4 {
            let st = String(norm.dropLast())
            if let b = host.faLex(st).first(where: { $0.pos == "noun" || $0.pos == "pron" }) {
                return host.helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: "\(b.shortGloss) (DO)",
                        senses: ["spoken Tehrani \(b.lemma) + را (specific direct object)"],
                        cards: host.helper.cards("fa:postp:ra", "fa:reg:tehrani"),
                        reading: !b.reading.isEmpty ? "\(b.reading)-o" : "",
                        subpos: "+spoken را (-o)",
                        morphemes: [
                            MorphemePiece(form: st, gloss: b.shortGloss, role: b.pos),
                            MorphemePiece(form: "و", gloss: "DO (را)", role: "postp")
                        ],
                        features: ["obj_ra": "spoken", "register": "colloquial"],
                        meta: V2NotesConcepts(
                            extraNote: "Spoken Tehrani fuses direct-object marker را onto \(b.lemma) as -و (-o).",
                            extraConcepts: ["fa:ra_object_marker", "fa:tehrani_spoken_shifts"]
                        )
                    )
                )
            }
        }
        return nil
    }

    func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let p1 = tokens[wi].primary
            let w1n = FaGrammarRules.foldFa(tokens[wi].raw)
            let f1 = p1?.features ?? [:]
            if (w1n == "را" || f1["obj_ra"]?.isEmpty == false)
                && k >= ((w1n == "را" || w1n == "رو") ? 1 : 0)
            {
                let stWi = ((w1n == "را" || w1n == "رو") && k > 0) ? wordIdxs[k - 1] : wi
                let surfRa = stWi != wi ? "\(tokens[stWi].raw) \(tokens[wi].raw)" : tokens[wi].raw
                out.append(
                    ClauseBracket(
                        type: "ra_specific_object", shortLabel: "را (DO)",
                        label: "Specific direct object (\(surfRa))", surface: surfRa,
                        explanation:
                            "Persian marks specific/definite direct objects with را (spoken رو / -و) right at the end of the object phrase.",
                        startIdx: stWi, endIdx: wi
                    )
                )
            }
            if k + 1 < wordIdxs.count {
                appendPairConstructionsFa(
                    tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, w1n: w1n, p1: p1, f1: f1, out: &out
                )
            }
        }
        return out
    }

    private func appendPairConstructionsFa(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int,
        w1n: String, p1: UniversalEntry?, f1: [String: String], out: inout [ClauseBracket]
    ) {
        let wj = wordIdxs[k + 1]
        let p2 = tokens[wj].primary
        let w2n = FaGrammarRules.foldFa(tokens[wj].raw)
        if (w1n == "می" || w1n == "نمی") && p1?.pos == "part" && p2?.pos == "verb" {
            out.append(
                ClauseBracket(
                    type: "spaced_mi_verb", shortLabel: "می‌+verb",
                    label: "Spaced imperfective prefix (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Standard Persian joins “\(tokens[wi].raw)” and “\(tokens[wj].raw)” with ZWNJ (نیم‌فاصله: \(tokens[wi].raw)‌\(tokens[wj].raw)).",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        if p1?.lemma == "داشتن" && f1["neg"] != "yes" && w1n.hasPrefix("دار") {
            appendDashtanProgressiveFa(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
        }
        if p1?.lemma == "خواستن" && !w1n.hasPrefix("می") && !w1n.hasPrefix("نمی")
            && host.pastStems[w2n] != nil
        {
            out.append(
                ClauseBracket(
                    type: "future_khastan", shortLabel: "خواهد+past",
                    label: "Formal future (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Conjugated خواستن (“\(tokens[wi].raw)”) + bare past stem (“\(tokens[wj].raw)”) forms the formal Persian future tense.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        appendPassiveLightOrEzafeFa(
            tokens: tokens, wi: wi, wj: wj, w1n: w1n, w2n: w2n, p1: p1, p2: p2, f1: f1, out: &out
        )
    }

    private func appendPassiveLightOrEzafeFa(
        tokens: [UniversalToken], wi: Int, wj: Int, w1n: String, w2n: String,
        p1: UniversalEntry?, p2: UniversalEntry?, f1: [String: String], out: inout [ClauseBracket]
    ) {
        let nonPreverbs: Set<String> = [
            "من", "تو", "او", "ما", "شما", "این", "آن", "اون",
            "امروز", "دیروز", "فردا", "الان", "خیلی", "همیشه", "هنوز"
        ]
        let dashtanPreverbs: Set<String> = [
            "دوست", "نیاز", "احتیاج", "انتظار", "امید", "قصد", "خبر", "وجود", "حوصله", "علاقه"
        ]
        let isPastPtcp =
            f1["form"] == "ptcp"
            || (w1n.hasSuffix("ه") && w1n.count >= 3 && host.pastStems[String(w1n.dropLast())] != nil)
        if isPastPtcp && p2?.lemma == "شدن" {
            out.append(
                ClauseBracket(
                    type: "passive_shodan", shortLabel: "passive",
                    label: "Passive construction (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Past participle “\(tokens[wi].raw)” + شدن (“\(tokens[wj].raw)”) forms the Persian passive voice.",
                    startIdx: wi, endIdx: wj
                )
            )
        } else if Set(["noun", "adj", "adv"]).contains(p1?.pos ?? "")
            && !nonPreverbs.contains(w1n) && f1["ezafe"] == nil
            && p2?.pos == "verb", let lem2 = p2?.lemma,
            FaGrammarRules.lightVerbsFa[lem2] != nil,
            !(lem2 == "داشتن" && !dashtanPreverbs.contains(w1n))
        {
            out.append(
                ClauseBracket(
                    type: "compound_light_verb", shortLabel: "فعل مرکب",
                    label: "Compound light verb (\(tokens[wi].raw) + \(lem2))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Preverb “\(tokens[wi].raw)” pairs with light verb “\(lem2)” (“\(tokens[wj].raw)”) to form one compound predicate.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        let ezPron: Set<String> = ["من", "تو", "او", "ما", "شما", "آنها", "اونها", "خود"]
        let ezTrigger =
            f1["ezafe"]?.isEmpty == false
            || (p1?.pos == "noun" && !w1n.hasSuffix("ی") && (p2?.pos == "adj" || ezPron.contains(w2n)))
        if ezTrigger && !Set(["را", "رو", "و", "که", "است", "بود", "هم"]).contains(w2n)
            && !Set(["verb", "aux", "conj", "conj_sub", "part"]).contains(p2?.pos ?? "")
        {
            out.append(
                ClauseBracket(
                    type: "ezafe_chain", shortLabel: "اضافه (-e)",
                    label: "Ezafe modifier link (\(tokens[wi].raw) + \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Spoken ezafe vowel -e / -ye links head “\(tokens[wi].raw)” to modifier/possessor “\(tokens[wj].raw)”.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
    }

    private func appendDashtanProgressiveFa(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, out: inout [ClauseBracket]
    ) {
        let stopPuncts: Set<String> = [".", "!", "?", "؟", "،", "؛"]
        for mOff in (k + 1)..<min(k + 6, wordIdxs.count) {
            let wm = wordIdxs[mOff]
            if tokens[(wi + 1)..<wm].contains(where: { $0.kind == "punct" && stopPuncts.contains($0.raw) }) { break }
            let pm = tokens[wm].primary
            let wmN = FaGrammarRules.foldFa(tokens[wm].raw)
            if pm?.pos == "verb"
                && (wmN.hasPrefix("می") || Set(["pres", "past_impf"]).contains(pm?.features["tense"] ?? ""))
            {
                let surfD =
                    mOff > k + 1 ? "\(tokens[wi].raw) … \(tokens[wm].raw)" : "\(tokens[wi].raw) \(tokens[wm].raw)"
                out.append(
                    ClauseBracket(
                        type: "progressive_dashtan", shortLabel: "داشتن+می‌",
                        label: "Live progressive (\(surfD))", surface: surfD,
                        explanation: "Conjugated داشتن + می‌- verb expresses an action underway right this moment.",
                        startIdx: wi, endIdx: wm
                    )
                )
                break
            }
        }
    }
}
