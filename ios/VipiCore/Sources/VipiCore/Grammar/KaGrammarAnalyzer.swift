import Foundation

/// Offline Georgian (`ka`) Mkhedruli + romanization, 7-case, split-ergative & polypersonal analyzer
/// backed by `vipi-grammar-db-2`.
final class KaGrammarAnalyzer: V2GrammarAnalyzing {
    private struct PronBase: Sendable {
        let lemma: String
        let pos: String
        let shortGloss: String
    }

    private static let fallbackCards: [String: String] = [
        "noun": "ka:pos:noun", "propn": "ka:pos:noun", "adj": "ka:pos:adj",
        "adv": "ka:case:ADV", "verb": "ka:verb:series1", "aux": "ka:cop:aris_a",
        "pron": "ka:pron:core", "det": "ka:pron:core", "conj": "ka:conj:core",
        "conj_sub": "ka:conj:core", "part": "ka:part:clitics", "prep": "ka:postp:fused",
        "num": "ka:num:plural_eb", "intj": "ka:script:mkhedruli"
    ]
    private static let syncConsonants: Set<UnicodeScalar> = ["რ", "ლ", "მ", "ნ"]
    private static let syncVowels = ["ა", "ე", "ო"]
    private static let nominalPos: Set<String> = ["noun", "adj", "propn", "pron", "num"]
    private static let copulaSubPos: Set<String> = ["adj", "noun", "adv", "pron", "propn"]
    private static let clearPostps = ["ში", "ზე", "თან", "იდან", "დან", "ისთვის", "თვის"]
    private static let pronBases: [String: PronBase] = [
        "ჩემ": PronBase(lemma: "მე", pos: "pron", shortGloss: "me"),
        "შენ": PronBase(lemma: "შენ", pos: "pron", shortGloss: "you"),
        "თქვენ": PronBase(lemma: "თქვენ", pos: "pron", shortGloss: "you (pl./pol.)"),
        "ჩვენ": PronBase(lemma: "ჩვენ", pos: "pron", shortGloss: "us"),
        "მის": PronBase(lemma: "ის", pos: "pron", shortGloss: "him/her/it")
    ]
    private static let inflCases: [(String, String, String)] = [
        ("ERG", "erg", "ka:case:ERG"), ("DAT", "dat", "ka:case:DAT"), ("GEN", "gen", "ka:case:GEN"),
        ("INS", "ins", "ka:case:INS"), ("ADV", "adv", "ka:case:ADV"), ("VOC", "voc", "ka:case:VOC"),
        ("NOM", "nom", "ka:case:NOM")
    ]
    private static let verbEnds1sg = ["ს", "ავს", "ებს", "ობს"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func kaLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave6(norm, closedFreqCap: 0)
    }

    private func kaInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = tokenizeGeorgian(text)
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
                tokens.append(buildKaNumberToken(piece))
            default:
                tokens.append(resolveKaWordToken(piece, regFlags: &regFlags))
            }
        }
        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { KaGrammarRules.foldKa(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined)
        let constructions = KaGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func tokenizeGeorgian(_ text: String) -> [V2RawPiece] {
        helper.scanStandardChunks(text, chunkRegex: KaGrammarRules.tokenRegexKa) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: KaGrammarRules.punctRegexKa) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: KaGrammarRules.numRegexKa) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: KaGrammarRules.kaCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }
    }

    private func buildKaNumberToken(_ piece: V2RawPiece) -> UniversalToken {
        let entry = buildKaEntry(
            surface: piece.raw, lemma: piece.raw, pos: "num", shortGloss: piece.raw,
            senses: ["number \(piece.raw)"], cards: helper.cards("ka:num:plural_eb"),
            reading: piece.raw, subpos: "digits"
        )
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: true, primary: entry
        )
    }

    private func resolveKaWordToken(
        _ piece: V2RawPiece, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = KaGrammarRules.foldKa(piece.raw)
        let rm = helper.store.registerMarkers[norm]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        let prim = analyzeWord(piece.raw) ?? rm.map { buildRegFallback(piece.raw, rm: $0) }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let stdFirst = rm.stdEquiv.components(separatedBy: " / ").first ?? rm.stdEquiv
        return buildKaEntry(
            surface: raw, lemma: stdFirst, pos: "intj",
            shortGloss: V2GrammarPackHelper.scalarPrefix(rm.stdEquiv, 18),
            senses: [rm.note], cards: helper.cards("ka:script:mkhedruli"),
            reading: KaGrammarRules.romanizeKa(raw), subpos: vLow, features: ["register": vLow],
            meta: V2NotesConcepts(extraNote: rm.note)
        )
    }

    private func buildKaEntry(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: [String],
        cards: [UniversalCard],
        reading: String = "",
        subpos: String = "",
        morphemes: [MorphemePiece]? = nil,
        features: [String: String] = [:],
        meta: V2NotesConcepts = V2NotesConcepts()
    ) -> UniversalEntry {
        let effMeta = V2NotesConcepts(
            usageNotes: meta.usageNotes,
            extraNote: meta.extraNote,
            registerTag: meta.registerTag,
            conceptPos: meta.conceptPos ?? (pos == "aux" ? "verb" : pos),
            extraConcepts: meta.extraConcepts + ["ka:mkhedruli_script"]
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface, lemma: lemma, pos: pos, shortGloss: shortGloss, senses: senses,
                cards: cards, reading: reading.isEmpty ? KaGrammarRules.romanizeKa(surface) : reading,
                subpos: subpos, morphemes: morphemes, features: features, meta: effMeta
            )
        )
    }

    private func enrichCardsKa(_ initial: [UniversalCard], pos: String) -> [UniversalCard] {
        if !initial.isEmpty { return initial }
        return helper.cards(Self.fallbackCards[pos] ?? "ka:pos:noun")
    }

    private func restoreKaStem(_ st: String) -> [String] {
        var cands = ["\(st)ი", st, "\(st)ა", "\(st)ე"]
        let sc = Array(st.unicodeScalars)
        if sc.count >= 3 && Self.syncConsonants.contains(sc[sc.count - 1])
            && !KaGrammarRules.kaVowels.contains(sc[sc.count - 2])
        {
            let stemPre = String(String.UnicodeScalarView(sc.dropLast()))
            let lastStr = String(sc[sc.count - 1])
            for v in Self.syncVowels {
                cands.append("\(stemPre)\(v)\(lastStr)ი")
                cands.append("\(stemPre)\(v)\(lastStr)ა")
            }
        }
        return cands
    }

    private func lookupKaNominal(_ st: String) -> GrammarLexRow? {
        for cand in restoreKaStem(st) {
            if let hit = kaLex(cand).first(where: { Self.nominalPos.contains($0.pos) }) {
                return hit
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String) -> UniversalEntry? {
        let norm = KaGrammarRules.foldKa(raw)
        if let spec = KaGrammarRules.closedExactKa[norm] { return buildClosedEntry(raw, spec: spec) }
        let lex = kaLex(norm)
        let hasClearPostp = Self.clearPostps.contains { ps in
            guard let stem = V2GrammarPackHelper.scalarStripSuffix(norm, ps, minStemScalars: 3) else { return false }
            return lookupKaNominal(stem) != nil
        }
        if let b = lex.first, b.lemma == norm, !hasClearPostp {
            return buildKaEntry(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3),
                cards: enrichCardsKa([], pos: b.pos), reading: KaGrammarRules.romanizeKa(raw),
                subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.preferredNote)
            )
        }
        if let e = analyzeEncliticCopulaKa(raw, norm: norm) { return e }
        if let e = analyzePostpositionKa(raw, norm: norm) { return e }
        if let e = analyzeInflectionKa(raw, norm: norm) { return e }
        return analyzeCaseVerbOrFallbackKa(raw, norm: norm, lex: lex)
    }

    private func buildClosedEntry(_ raw: String, spec: KaGrammarRules.ClosedSpec) -> UniversalEntry {
        let cards = enrichCardsKa(helper.cardsForIds(spec.cardIds), pos: spec.pos)
        let unote = kaLex(spec.lemma).first?.usageNotes ?? ""
        let isErg =
            spec.features["case"] == "erg" || spec.features["series"] == "II" || spec.features["series"] == "III"
        return buildKaEntry(
            surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.gloss, senses: [spec.gloss],
            cards: cards, reading: KaGrammarRules.romanizeKa(raw),
            subpos: spec.features["case"] ?? spec.features["tense"] ?? "",
            features: spec.features,
            meta: V2NotesConcepts(
                usageNotes: unote, extraNote: unote,
                extraConcepts: isErg ? ["ka:split_ergativity_screeves"] : []
            )
        )
    }

    private func analyzeEncliticCopulaKa(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.unicodeScalars.count >= 4, V2GrammarPackHelper.scalarHasSuffix(norm, "ა") else { return nil }
        let stemA =
            V2GrammarPackHelper.scalarHasSuffix(norm, "აა")
            ? V2GrammarPackHelper.scalarDropLast(norm, 2)
            : V2GrammarPackHelper.scalarDropLast(norm, 1)
        let adNominal =
            V2GrammarPackHelper.scalarStripSuffix(stemA, "ად", minStemScalars: 1).flatMap(lookupKaNominal) != nil
        let canSub = KaGrammarRules.closedExactKa[stemA] != nil || !kaLex(stemA).isEmpty || adNominal
        guard canSub, let subHit = analyzeWord(stemA), Self.copulaSubPos.contains(subHit.pos) else { return nil }
        var cards = helper.cards("ka:cop:aris_a")
        if let firstSub = subHit.cards.first, !cards.contains(where: { $0.cardId == firstSub.cardId }) {
            cards.append(firstSub)
        }
        var merged = subHit.features
        merged["copula"] = "enclitic_a"
        return buildKaEntry(
            surface: raw, lemma: subHit.lemma, pos: subHit.pos,
            shortGloss: V2GrammarPackHelper.scalarPrefix("is \(subHit.shortGloss)", 18),
            senses: ["\(subHit.shortGloss) + enclitic 3sg copula -ა (= არის ‘is’)"],
            cards: cards, reading: KaGrammarRules.romanizeKa(raw), subpos: "pred. + -ა (is)",
            morphemes: [
                MorphemePiece(form: stemA, gloss: subHit.shortGloss, role: subHit.pos),
                MorphemePiece(form: "-ა", gloss: "is (არის)", role: "copula")
            ],
            features: merged,
            meta: V2NotesConcepts(
                extraNote: "Georgian contracts 3sg copula არის (‘is’) onto “\(stemA)” as enclitic -ა.",
                extraConcepts: ["ka:tbilisi_politeness_chat"]
            )
        )
    }

    private func analyzePostpositionKa(_ raw: String, norm: String) -> UniversalEntry? {
        for pr in KaGrammarRules.kaPostpositions {
            guard let st = V2GrammarPackHelper.scalarStripSuffix(norm, pr.suffix, minStemScalars: 2) else { continue }
            let leadWord = V2GrammarPackHelper.beforeFirst(" ", in: pr.gloss)
            if let pb = Self.pronBases[st] {
                return buildKaEntry(
                    surface: raw, lemma: pb.lemma, pos: pb.pos,
                    shortGloss: V2GrammarPackHelper.scalarPrefix("\(leadWord) \(pb.shortGloss)", 18),
                    senses: ["\(pb.lemma) + postposition -\(pr.suffix) (\(pr.gloss))"],
                    cards: helper.cards(pr.cardId, "ka:pron:core"),
                    reading: KaGrammarRules.romanizeKa(raw), subpos: "+ -\(pr.basePostp)",
                    morphemes: [
                        MorphemePiece(form: st, gloss: pb.shortGloss, role: "pron"),
                        MorphemePiece(form: "-\(pr.suffix)", gloss: pr.gloss, role: "postp")
                    ],
                    features: ["postp": pr.basePostp, "case": pr.govCase],
                    meta: V2NotesConcepts(extraConcepts: ["ka:seven_cases_postpositions"])
                )
            }
            let (stClean, isPl) = stripKaPluralPostpStem(st)
            guard let b = lookupKaNominal(stClean) else { continue }
            let cids = isPl ? [pr.cardId, "ka:num:plural_eb"] : [pr.cardId]
            var morphs = [MorphemePiece(form: stClean, gloss: b.shortGloss, role: b.pos)]
            if isPl { morphs.append(MorphemePiece(form: "-ებ-", gloss: "plural", role: "suffix")) }
            morphs.append(MorphemePiece(form: "-\(pr.suffix)", gloss: pr.gloss, role: "postp"))
            var feats: [String: String] = ["postp": pr.basePostp, "case": pr.govCase]
            if isPl { feats["num"] = "pl" }
            return buildKaEntry(
                surface: raw, lemma: b.lemma, pos: b.pos,
                shortGloss: V2GrammarPackHelper.scalarPrefix("\(leadWord) \(b.shortGloss)", 18),
                senses: ["\(b.lemma) (\(b.shortGloss)) + fused postposition -\(pr.suffix) (\(pr.gloss))"],
                cards: helper.cardsForIds(cids), reading: KaGrammarRules.romanizeKa(raw),
                subpos: "\(isPl ? "pl. " : "")-\(pr.basePostp)", morphemes: morphs, features: feats,
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes, extraConcepts: ["ka:seven_cases_postpositions"]
                )
            )
        }
        return nil
    }

    private func stripKaPluralPostpStem(_ st: String) -> (String, Bool) {
        if let stripped = V2GrammarPackHelper.scalarStripSuffix(st, "ების", minStemScalars: 0) {
            return (stripped, true)
        }
        if let stripped = V2GrammarPackHelper.scalarStripSuffix(st, "ებს", minStemScalars: 0) {
            return (stripped, true)
        }
        if let stripped = V2GrammarPackHelper.scalarStripSuffix(st, "ებ", minStemScalars: 0) {
            return (stripped, true)
        }
        return (st, false)
    }

    private func analyzeInflectionKa(_ raw: String, norm: String) -> UniversalEntry? {
        let infl = kaInfl(norm)
        guard !infl.isEmpty else { return nil }
        let sorted = infl.enumerated().sorted { a, b in
            let ka = (a.element.features.contains("ERG") ? 0 : 1, a.element.pos == "verb" ? 0 : 1, a.offset)
            let kb = (b.element.features.contains("ERG") ? 0 : 1, b.element.pos == "verb" ? 0 : 1, b.offset)
            return ka < kb
        }
        let best = sorted[0].element
        let lemRows = kaLex(best.lemma)
        let b = lemRows.first(where: { $0.pos == best.pos }) ?? lemRows.first
        let ps = Set(best.features.split(separator: ";").map(String.init))
        var fdict: [String: String] = [:]
        var subposParts: [String] = []
        var cids: [String] = []
        extractInflFeaturesKa(
            norm: norm, lemma: best.lemma, pos: best.pos, ps: ps,
            fdict: &fdict, subposParts: &subposParts, cids: &cids
        )
        let cards = enrichCardsKa(helper.cardsForIds(cids), pos: best.pos)
        let short = b?.shortGloss ?? KaGrammarRules.romanizeKa(best.lemma)
        let senses = b.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [best.lemma]
        let unote = b?.usageNotes ?? ""
        let isErg = fdict["case"] == "erg" || fdict["series"] == "II" || fdict["series"] == "III"
        return buildKaEntry(
            surface: raw, lemma: best.lemma, pos: best.pos, shortGloss: short, senses: senses,
            cards: cards, reading: KaGrammarRules.romanizeKa(raw),
            subpos: subposParts.joined(separator: " "), features: fdict,
            meta: V2NotesConcepts(
                usageNotes: unote, extraNote: unote,
                extraConcepts: isErg ? ["ka:split_ergativity_screeves"] : []
            )
        )
    }

    private func extractInflFeaturesKa(
        norm: String,
        lemma: String,
        pos: String,
        ps: Set<String>,
        fdict: inout [String: String],
        subposParts: inout [String],
        cids: inout [String]
    ) {
        for (ctag, ccode, cid) in Self.inflCases where ps.contains(ctag) {
            fdict["case"] = ccode
            subposParts.append(ccode)
            cids.append(cid)
            break
        }
        if ps.contains("PL") && (pos == "noun" || pos == "adj" || pos == "propn") {
            fdict["num"] = "pl"
            subposParts.append("pl")
            cids.append("ka:num:plural_eb")
        }
        guard pos == "verb" || pos == "aux" else { return }
        let isSeries2 =
            ps.contains("AOR") || ps.contains("OPT")
            || (ps.contains("PST") && !ps.contains("IPFV") && !ps.contains("PRF"))
        if isSeries2 {
            fdict["series"] = "II"
            subposParts.append("II")
            cids.append("ka:verb:series2_aor")
        } else if ps.contains("PRF") || ps.contains("EVID") {
            fdict["series"] = "III"
            subposParts.append("III")
            cids.append("ka:verb:series3_evid")
        } else {
            fdict["series"] = "I"
            subposParts.append("I")
            cids.append("ka:verb:series1")
        }
        for pv in KaGrammarRules.kaPreverbs {
            if V2GrammarPackHelper.scalarStripPrefix(norm, pv, minStemScalars: 3) != nil
                && !V2GrammarPackHelper.scalarHasPrefix(lemma, pv)
            {
                fdict["preverb"] = pv
                subposParts.append(pv)
                cids.insert("ka:verb:preverb", at: 0)
                break
            }
        }
    }

    private func analyzeCaseVerbOrFallbackKa(
        _ raw: String, norm: String, lex: [GrammarLexRow]
    ) -> UniversalEntry? {
        if let e = peelCaseSuffixKa(raw, norm: norm) { return e }
        if let bAdj = kaLex("\(norm)ი").first(where: { $0.pos == "adj" || $0.pos == "num" }) {
            return buildKaEntry(
                surface: raw, lemma: bAdj.lemma, pos: bAdj.pos, shortGloss: bAdj.shortGloss,
                senses: ["attributive oblique form of \(bAdj.lemma) (\(bAdj.shortGloss))"],
                cards: helper.cards("ka:pos:adj"), reading: KaGrammarRules.romanizeKa(raw), subpos: "obl. attr."
            )
        }
        if let e = peelFirstPersonVerbKa(raw, norm: norm) { return e }
        if let b = lex.first {
            return buildKaEntry(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3),
                cards: enrichCardsKa([], pos: b.pos), reading: KaGrammarRules.romanizeKa(raw),
                subpos: b.subpos, meta: V2NotesConcepts(usageNotes: b.usageNotes)
            )
        }
        return buildFallbackMkhedruliKa(raw, norm: norm)
    }

    private func peelCaseSuffixKa(_ raw: String, norm: String) -> UniversalEntry? {
        for cr in KaGrammarRules.kaCaseSuffixes {
            guard let st = V2GrammarPackHelper.scalarStripSuffix(norm, cr.suffix, minStemScalars: 2),
                let b = lookupKaNominal(st)
            else { continue }
            let outPos = (cr.caseCode == "adv" && b.pos == "adj") ? "adv" : b.pos
            let cids = (cr.isPlural && cr.cardId != "ka:num:plural_eb") ? [cr.cardId, "ka:num:plural_eb"] : [cr.cardId]
            var morphs = [MorphemePiece(form: st, gloss: b.shortGloss, role: b.pos)]
            if cr.isPlural {
                morphs.append(MorphemePiece(form: "-ებ-", gloss: "plural", role: "suffix"))
                let remS = V2GrammarPackHelper.scalarDropFirst(cr.suffix, 2)
                if !remS.isEmpty { morphs.append(MorphemePiece(form: "-\(remS)", gloss: cr.gloss, role: "case")) }
            } else {
                morphs.append(MorphemePiece(form: "-\(cr.suffix)", gloss: cr.gloss, role: "case"))
            }
            var feats: [String: String] = ["case": cr.caseCode]
            if cr.isPlural { feats["num"] = "pl" }
            let exc =
                cr.caseCode == "erg"
                ? ["ka:seven_cases_postpositions", "ka:split_ergativity_screeves"]
                : ["ka:seven_cases_postpositions"]
            return buildKaEntry(
                surface: raw, lemma: b.lemma, pos: outPos, shortGloss: b.shortGloss,
                senses: ["\(cr.gloss) of \(b.lemma) (\(b.shortGloss))"],
                cards: helper.cardsForIds(cids), reading: KaGrammarRules.romanizeKa(raw),
                subpos: cr.gloss, morphemes: morphs, features: feats,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraConcepts: exc)
            )
        }
        return nil
    }

    private func peelFirstPersonVerbKa(_ raw: String, norm: String) -> UniversalEntry? {
        let prefixes = [""] + KaGrammarRules.kaPreverbs
        for pv in prefixes {
            guard let vroot = V2GrammarPackHelper.scalarStripPrefix(norm, "\(pv)ვ", minStemScalars: 2) else { continue }
            for vend in Self.verbEnds1sg {
                let b =
                    kaLex("\(pv)\(vroot)\(vend)").first(where: { $0.pos == "verb" })
                    ?? kaLex("\(vroot)\(vend)").first(where: { $0.pos == "verb" })
                guard let b else { continue }
                let cids = pv.isEmpty ? ["ka:verb:series1"] : ["ka:verb:preverb", "ka:verb:series1"]
                var morphs: [MorphemePiece] = []
                if !pv.isEmpty { morphs.append(MorphemePiece(form: "\(pv)-", gloss: "preverb", role: "prefix")) }
                morphs.append(MorphemePiece(form: "ვ-", gloss: "1sg subj.", role: "prefix"))
                morphs.append(MorphemePiece(form: vroot, gloss: b.shortGloss, role: "verb"))
                var feats: [String: String] = ["per": "1"]
                if !pv.isEmpty { feats["preverb"] = pv }
                return buildKaEntry(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: ["1sg of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cardsForIds(cids), reading: KaGrammarRules.romanizeKa(raw),
                    subpos: "1sg", morphemes: morphs, features: feats,
                    meta: V2NotesConcepts(extraConcepts: ["ka:polypersonal_preverbs_version"])
                )
            }
        }
        return nil
    }

    private func buildFallbackMkhedruliKa(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.unicodeScalars.count >= 2,
            GrammarTextHelpers.matchesEntire(norm, regex: KaGrammarRules.kaWordRegex)
        else { return nil }
        if V2GrammarPackHelper.scalarHasSuffix(norm, "მა") {
            let base = V2GrammarPackHelper.scalarDropLast(norm, 2)
            return buildKaEntry(
                surface: raw, lemma: "\(base)ი", pos: "noun",
                shortGloss: V2GrammarPackHelper.scalarPrefix(KaGrammarRules.romanizeKa(base), 18),
                senses: ["ergative (-მა) of \(base)ი"], cards: helper.cards("ka:case:ERG"),
                reading: KaGrammarRules.romanizeKa(raw), subpos: "erg.", features: ["case": "erg"],
                meta: V2NotesConcepts(extraConcepts: ["ka:split_ergativity_screeves"])
            )
        }
        let rom = KaGrammarRules.romanizeKa(norm)
        return buildKaEntry(
            surface: raw, lemma: norm, pos: "noun",
            shortGloss: V2GrammarPackHelper.scalarPrefix(rom, 18),
            senses: ["Georgian term (\(rom))"], cards: helper.cards("ka:pos:noun"),
            reading: KaGrammarRules.romanizeKa(raw)
        )
    }
}
