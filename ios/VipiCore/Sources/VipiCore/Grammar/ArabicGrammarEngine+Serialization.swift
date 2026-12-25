import Foundation

/// Clause bracket detection, `UniversalEntry` serialization, Wiktionary sense ranking,
/// wazn pattern cards, sun/moon assimilation notes, and static linguistic tables.
extension ArabicGrammarEngine {
    // MARK: - Construction Brackets

    func detectConstructions(
        _ chosen: [[MorphCandidate]], arTokens: [ArabicTokenSpan], spans: [ArabicTokenSpan]
    ) -> [ClauseBracket] {
        guard chosen.count >= 2 else { return [] }
        let arPositions = spans.filter { $0.kind != "space" }.enumerated().compactMap {
            $0.element.kind == "arabic" ? $0.offset : nil
        }
        var out: [ClauseBracket] = []
        for i in 0..<(chosen.count - 1) {
            guard let a = chosen[i].first, let b = chosen[i + 1].first else { continue }
            let ta = arTokens[i], tb = arTokens[i + 1]
            let pa = arPositions[i], pb = arPositions[i + 1]
            let eff = governorEffects[ta.norm] ?? governorEffects[a.lemmaNorm] ?? ""
            if let note = pairConstruction(a: a, b: b, ta: ta, tb: tb, pa: pa, pb: pb, eff: eff) {
                out.append(note)
            }
        }
        return out
    }

    private func pairConstruction(
        a: MorphCandidate, b: MorphCandidate, ta: ArabicTokenSpan, tb: ArabicTokenSpan,
        pa: Int, pb: Int, eff: String
    ) -> ClauseBracket? {
        let surface = "\(ta.raw) \(tb.raw)"
        let bNominal = Self.nominalPos.contains(b.pos) || b.prc0 == "Al_det"
        if let gov = governorConstruction(
            a: a, b: b, ta: ta, tb: tb, pa: pa, pb: pb, eff: eff, bNominal: bNominal, surface: surface)
        {
            return gov
        }
        return nominalConstruction(a: a, b: b, ta: ta, tb: tb, pa: pa, pb: pb, surface: surface)
    }

    private func governorConstruction(
        a: MorphCandidate, b: MorphCandidate, ta: ArabicTokenSpan, tb: ArabicTokenSpan,
        pa: Int, pb: Int, eff: String, bNominal: Bool, surface: String
    ) -> ClauseBracket? {
        if a.enc0 == "0" && (a.pos == "prep" || eff == "genitive_next") && bNominal {
            return ClauseBracket(
                type: "prepositional_phrase", shortLabel: "prep", label: "Prepositional phrase (جَار وَمَجْرُور)",
                surface: surface, explanation: "“\(ta.raw)” puts “\(tb.raw)” in the genitive case (majrūr).",
                startIdx: pa, endIdx: pb)
        }
        if eff == "jussive_next" && b.pos == "verb" {
            return ClauseBracket(
                type: "lam_jussive", shortLabel: "juss", label: "Past negation (لَمْ + jussive)", surface: surface,
                explanation: "لَمْ negates the past using a present verb in the jussive mood.",
                startIdx: pa, endIdx: pb)
        }
        if eff == "subjunctive_next" && b.pos == "verb" {
            return ClauseBracket(
                type: "lan_subjunctive", shortLabel: "subj", label: "Future negation (لَنْ + subjunctive)",
                surface: surface, explanation: "لَنْ negates the future and triggers subjunctive mood.",
                startIdx: pa, endIdx: pb)
        }
        if ta.norm == "ان" && ta.cleanUnfolded != "إن" && b.pos == "verb" && b.asp == "i" {
            return ClauseBracket(
                type: "an_subjunctive", shortLabel: "subj", label: "Infinitive clause (أَنْ + subjunctive)",
                surface: surface, explanation: "أَنْ + present verb translates like English “to [verb]”.",
                startIdx: pa, endIdx: pb)
        }
        if eff == "acc_subject" && bNominal {
            return ClauseBracket(
                type: "inna_sister", shortLabel: "inna", label: "Sister of إِنَّ + subject", surface: surface,
                explanation: "“\(ta.raw)” puts its following subject in the accusative case.",
                startIdx: pa, endIdx: pb)
        }
        if eff == "kana_pred" && bNominal {
            return ClauseBracket(
                type: "kana_laysa_clause", shortLabel: "cop", label: "Copula clause (كَانَ / لَيْسَ)",
                surface: surface, explanation: "“\(ta.raw)” puts its predicate in the accusative case.",
                startIdx: pa, endIdx: pb)
        }
        return nil
    }

    private func nominalConstruction(
        a: MorphCandidate, b: MorphCandidate, ta: ArabicTokenSpan, tb: ArabicTokenSpan,
        pa: Int, pb: Int, surface: String
    ) -> ClauseBracket? {
        if ta.norm == "يا" && Self.nounLikePos.contains(b.pos) {
            return ClauseBracket(
                type: "vocative", shortLabel: "voc", label: "Vocative address (مُنَادَى)", surface: surface,
                explanation: "Direct address using يَا (“O / hey”).", startIdx: pa, endIdx: pb)
        }
        let isIdafa =
            a.pos == "noun" && a.prc0 == "0" && a.enc0 == "0" && (a.stt == "c" || a.stt == "i")
            && Self.nounLikePos.contains(b.pos) && b.prc1 == "0" && b.prc0 == "Al_det" && ta.trailingTanween.isEmpty
        if isIdafa {
            return ClauseBracket(
                type: "idafa_candidate", shortLabel: "iḍāfa", label: "Construct chain (إِضَافَة)", surface: surface,
                explanation: "“\(ta.raw)” + definite “\(tb.raw)” likely forms “X of Y” (second noun genitive).",
                startIdx: pa, endIdx: pb)
        }
        if a.pos == "noun" && b.pos == "adj" && a.prc0 == b.prc0 && a.gen == b.gen && (a.gen == "m" || a.gen == "f") {
            return ClauseBracket(
                type: "noun_adj_agreement", shortLabel: "adj", label: "Noun + adjective (نَعْت)", surface: surface,
                explanation: "Adjective matches noun in definiteness and gender.", startIdx: pa, endIdx: pb)
        }
        return nil
    }

    // MARK: - Serialization & Helpers

    func convertCandidate(
        raw: String, candidate c: MorphCandidate, tokNorm: String, altReadings: [UniversalEntry]
    ) -> UniversalEntry {
        let effMod = !c.governedMod.isEmpty ? c.governedMod : ((c.pos == "verb" && c.asp == "i") ? c.mod : "")
        var cardList = collectCards(c, tokNorm: tokNorm, effMod: effMod)
        let (shortGloss, senses) = computeGlossAndSenses(c)
        appendWaznCard(c, into: &cardList)
        let cIds = collectConceptIds(c, cards: cardList, sunMoon: detectSunMoon(c))
        let morphs = buildMorphemes(raw: raw, c: c, shortGloss: shortGloss)
        return UniversalEntry(
            surface: raw, reading: c.wordDiac.isEmpty ? raw : c.wordDiac,
            shortGloss: shortGloss, senses: senses, lemma: c.lemmaDiac, pos: c.pos,
            subpos: !c.verbForm.isEmpty ? "Form \(c.verbForm)" : (c.wikt?.derivType ?? ""),
            morphemes: morphs, features: buildFeatures(c, effMod: effMod),
            paradigm: getVerbParadigm(c), chars: [], extraNote: c.orthoNotes.joined(separator: " "),
            cards: cardList, conceptIds: cIds, root: c.root,
            rootSiblings: getRootSiblings(root: c.root, excludeLemmaNorm: c.lemmaNorm),
            altReadings: altReadings, sunMoonNote: detectSunMoon(c),
            wiktVerbInfo: c.wikt?.verbInfo ?? "", wiktUsageNotes: c.wikt?.usageNotes ?? "",
            wiktExample: c.wikt?.exampleText ?? "", wiktEtymology: c.wikt?.etymology ?? "",
            plurals: c.wikt?.plurals ?? "", registerTag: c.wikt?.register ?? ""
        )
    }

    private func candidateCardIds(_ c: MorphCandidate, tokNorm: String, effMod: String) -> [String] {
        var ids: [String] = []
        let clitics = [("prc3", c.prc3), ("prc2", c.prc2), ("prc1", c.prc1), ("prc0", c.prc0), ("enc0", c.enc0)]
        for (prefix, value) in clitics where value != "0" { ids.append("\(prefix):\(value)") }
        ids.append(cards["gov:\(tokNorm)"] != nil ? "gov:\(tokNorm)" : "gov:\(c.lemmaNorm)")
        if c.pos == "verb" && !c.verbForm.isEmpty { ids.append("vform:\(c.verbForm)") }
        if ["p", "i", "c"].contains(c.asp) { ids.append("feat:asp:\(c.asp)") }
        if c.vox == "p" { ids.append("feat:vox:p") }
        if c.pos == "verb" && c.asp == "i" {
            if effMod == "s" || effMod == "j" {
                ids.append("feat:mod:\(effMod)")
            } else if effMod == "i" && c.prc1 == "sa_fut" {
                ids.append("feat:mod:i")
            }
        }
        if ["n", "a", "g"].contains(c.cas) { ids.append("feat:cas:\(c.cas)") }
        if ["d", "i", "c"].contains(c.stt) { ids.append("feat:stt:\(c.stt)") }
        if c.num == "d" || c.num == "p" { ids.append("feat:num:\(c.num)") }
        if !c.udPos.isEmpty { ids.append("ud_pos:\(c.udPos.uppercased())") }
        return ids
    }

    private func collectCards(_ c: MorphCandidate, tokNorm: String, effMod: String) -> [UniversalCard] {
        var list: [UniversalCard] = []
        var seen = Set<String>()
        for id in candidateCardIds(c, tokNorm: tokNorm, effMod: effMod) {
            if seen.insert(id).inserted, let card = cards[id] { list.append(card) }
        }
        list.sort { (Self.cardPriority[$0.category] ?? 5) < (Self.cardPriority[$1.category] ?? 5) }
        return list
    }

    private func computeGlossAndSenses(_ c: MorphCandidate) -> (String, [String]) {
        let cParts = c.gloss.split(separator: ";").map { cleanGloss(String($0)) }.filter { !$0.isEmpty }
        var seenW = Set<String>()
        let wRaw = (c.wikt?.glosses ?? "").split(separator: "|").compactMap { part -> String? in
            let s = part.trimmingCharacters(in: .whitespaces).trimmingCharacters(in: CharacterSet(charactersIn: "."))
            guard !s.isEmpty, seenW.insert(s.lowercased()).inserted else { return nil }
            return s
        }
        let wParts = wRaw.sorted { (isDerivGloss($0) ? 1 : 0) < (isDerivGloss($1) ? 1 : 0) }
        let senses: [String] =
            !wParts.isEmpty
            ? Array(wParts.prefix(3))
            : (!cParts.isEmpty ? [cParts.prefix(3).joined(separator: "; ")] : [])
        let concreteW = wParts.filter { !isDerivGloss($0) }
        let wTerms = concreteW.flatMap { ws -> [String] in
            let noParen = replaceRegex(Self.parenRegex, in: ws.lowercased(), with: "")
            return noParen.components(separatedBy: CharacterSet(charactersIn: ",;/"))
                .map { stripLeadingTo($0.trimmingCharacters(in: .whitespaces)) }
                .filter { !$0.isEmpty }
        }
        let wWords = Set(wTerms.flatMap { $0.split(separator: " ").map(String.init) })
        let shared = cParts.filter { cp in
            let cl = cp.lowercased()
            return cp.count <= 15 && !cp.contains("(") && (wTerms.contains(cl) || wWords.contains(cl))
        }
        let wiktShort = concreteW.first
            .flatMap { $0.components(separatedBy: CharacterSet(charactersIn: ",;")).first }
            .map { stripLeadingTo($0.trimmingCharacters(in: .whitespaces)) }
            .flatMap { (!$0.isEmpty && $0.count <= 15 && !$0.contains("(")) ? $0 : nil }
        let shortRaw =
            shared.min {
                let s0 = $0.filter { $0 == " " }.count, s1 = $1.filter { $0 == " " }.count
                return s0 != s1 ? s0 < s1 : $0.count < $1.count
            } ?? wiktShort ?? String((cParts.first ?? "").prefix(18))
        let shortGloss =
            (c.lemmaNorm == "عن" && c.pos == "prep" && c.gloss.lowercased().contains("about")) ? "about" : shortRaw
        return (shortGloss, senses)
    }

    private func appendWaznCard(_ c: MorphCandidate, into cardList: inout [UniversalCard]) {
        guard !c.patternAbstract.isEmpty, c.pos != "verb", c.root.split(separator: ".").count >= 3 else { return }
        let pk = normPatternKey(c.patternAbstract)
        guard let pat = patterns[pk] else { return }
        let wid = "wazn:\(pk)"
        guard !cardList.contains(where: { $0.cardId == wid }) else { return }
        cardList.append(
            UniversalCard(
                cardId: wid, category: "pattern", code: pat.template, localForm: pat.template,
                title: pat.title, explanation: pat.explanation, example: ""
            ))
    }

    private func collectConceptIds(_ c: MorphCandidate, cards cardList: [UniversalCard], sunMoon: String) -> [String] {
        var ids: [String] = []
        var seen = Set<String>()
        func add(_ cid: String) {
            if concepts[cid] != nil && seen.insert(cid).inserted { ids.append(cid) }
        }
        if let mapped = Self.posToConcept[c.pos] { add(mapped) }
        if !c.root.isEmpty { add("ar:root") }
        if !c.verbForm.isEmpty { add("ar:verb_form") }
        if c.prc3 != "0" || c.prc2 != "0" || c.prc1 != "0" || c.enc0 != "0" { add("core:clitic") }
        for gc in cardList {
            if let mapped = Self.cardToConcept[gc.cardId] { add(mapped) }
            for cid in GrammarTextHelpers.extractConceptLinks(in: gc.explanation) { add(cid) }
        }
        if sunMoon.hasPrefix("Sun letter") { add("ar:sun_letters") }
        return ids
    }

    private func buildMorphemes(raw: String, c: MorphCandidate, shortGloss: String) -> [MorphemePiece] {
        var morphs: [MorphemePiece] = []
        let pg = cleanMorphemeGloss(c.prefixGloss)
        if !c.prefixDiac.isEmpty && !pg.isEmpty {
            morphs.append(MorphemePiece(form: c.prefixDiac, gloss: pg, role: "prefix"))
        }
        morphs.append(MorphemePiece(form: c.stemDiac.isEmpty ? raw : c.stemDiac, gloss: shortGloss, role: "stem"))
        let sg = cleanMorphemeGloss(c.suffixGloss)
        if !c.suffixDiac.isEmpty && !sg.isEmpty {
            morphs.append(MorphemePiece(form: c.suffixDiac, gloss: sg, role: "suffix"))
        }
        return morphs
    }

    private func buildFeatures(_ c: MorphCandidate, effMod: String) -> [String: String] {
        var f: [String: String] = [:]
        func put(_ k: String, _ v: String) { if !v.isEmpty && v != "na" && v != "u" { f[k] = v } }
        put("asp", c.asp)
        put("vox", c.vox)
        put("mod", effMod)
        put("per", c.per)
        put("gen", c.gen)
        put("num", c.num)
        put("stt", c.stt)
        put("cas", c.cas)
        if c.prc3 != "0" { f["prc3"] = c.prc3 }
        if c.prc2 != "0" { f["prc2"] = c.prc2 }
        if c.prc1 != "0" { f["prc1"] = c.prc1 }
        if c.prc0 != "0" { f["prc0"] = c.prc0 }
        if c.enc0 != "0" { f["enc0"] = c.enc0 }
        return f
    }

    private func getVerbParadigm(_ c: MorphCandidate) -> [String: String] {
        guard c.pos == "verb", !c.lemmaNorm.isEmpty else { return [:] }
        var out: [String: String] = ["past": c.lemmaDiac]
        if let vInfo = c.wikt?.verbInfo, !vInfo.isEmpty {
            if let pres = firstGroup(Self.nonPastRegex, in: vInfo) { out["present"] = pres }
            if let masdar = firstGroup(Self.verbalNounRegex, in: vInfo) { out["maṣdar"] = masdar }
        }
        let sql =
            "SELECT asp, vox, diac FROM morph_stems"
            + " WHERE lex_norm = ? AND pos = 'verb' AND per IN ('3','2') AND num = 's' AND pos_lex_logprob > -16"
            + " LIMIT 24"
        db.forEachRow(sql, bindings: [c.lemmaNorm]) { stmt in
            let asp = GrammarSQLiteConnection.columnText(stmt, 0)
            let vox = GrammarSQLiteConnection.columnText(stmt, 1)
            let d = GrammarSQLiteConnection.columnText(stmt, 2)
                .replacingOccurrences(of: "#", with: "")
                .replacingOccurrences(of: "\u{0640}", with: "")
            if asp == "p" && vox == "p" && out["passive"] == nil {
                out["passive"] = d
            } else if asp == "c" && vox == "a" && out["imperative"] == nil {
                out["imperative"] = d
            }
        }
        return out
    }

    private func detectSunMoon(_ c: MorphCandidate) -> String {
        guard c.prc0 == "Al_det" else { return "" }
        let plain = ArabicGrammarNormalizer.stripAll(
            c.stemDiac.replacingOccurrences(of: "#", with: "").replacingOccurrences(of: "\u{0640}", with: "")
        )
        guard let ch = plain.first else { return "" }
        if let rom = Self.sunRom[ch] {
            return "Sun letter \(ch): ال assimilates (pronounced “a\(rom)-\(rom)…”)"
        }
        return "Moon letter \(ch): ال pronounced clearly (“al-…”)"
    }

    func inferVerbForm(patAbs: String, lemmaSkel: String, pos: String) -> String {
        guard pos == "verb" else { return "" }
        let pa = patAbs.replacingOccurrences(of: "ٱ", with: "ا")
            .replacingOccurrences(of: "أ", with: "ا")
            .replacingOccurrences(of: "إ", with: "ا")
        if pa.hasPrefix("است") { return "X" }
        if lemmaSkel.hasPrefix("است") && lemmaSkel.count >= 6 { return "X" }
        if lemmaSkel.unicodeScalars.contains(ArabicGrammarNormalizer.shadda) {
            return lemmaSkel.hasPrefix("ت") ? "V" : "II"
        }
        return ""
    }

    private func normPatternKey(_ patAbs: String) -> String {
        let base = patAbs.replacingOccurrences(of: "ٱ", with: "ا")
            .replacingOccurrences(of: "أ", with: "ا")
            .replacingOccurrences(of: "إ", with: "ا")
            .replacingOccurrences(of: "+", with: "")
            .replacingOccurrences(of: "\u{0640}", with: "")
        return replaceRegex(Self.shaddaOrderRegex, in: base, with: "\u{0651}$1")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    func resolveVerbPgn(
        pos: String, asp: String, pGloss: String, bw: String, sPer: String, gen: String, num: String
    ) -> (String, String, String) {
        guard pos == "verb" else { return (sPer, gen, num) }
        let ns = bw as NSString
        if let m = Self.pgnBwRegex.firstMatch(in: bw, range: NSRange(location: 0, length: ns.length)) {
            let p = ns.substring(with: m.range(at: 1))
            let gRaw = ns.substring(with: m.range(at: 2)).lowercased()
            let gEff = gRaw.isEmpty ? gen : gRaw
            let n = ns.substring(with: m.range(at: 3)).lowercased()
            return (p, (gEff == "m" || gEff == "f") ? gEff : "u", n)
        }
        guard asp == "i" else { return (sPer, gen, num) }
        let pg = pGloss.lowercased()
        for (needle, result) in Self.imperfPgnTable where pg.contains(needle) { return result }
        if pg == "i" { return ("1", "u", "s") }
        if pg == "we" { return ("1", "u", "p") }
        return (sPer, gen, num)
    }

    private func isDerivGloss(_ s: String) -> Bool {
        let lower = s.lowercased()
        return lower.hasPrefix("verbal noun of")
            || lower.hasPrefix("active participle of")
            || lower.hasPrefix("passive participle of")
    }

    private func cleanMorphemeGloss(_ raw: String) -> String {
        let s = raw.replacingOccurrences(of: "+", with: " ").replacingOccurrences(of: "_", with: " ")
        return replaceRegex(Self.spaceCollapseRegex, in: replaceRegex(Self.cleanMRegex, in: s, with: ""), with: " ")
            .trimmingCharacters(in: .whitespaces)
    }

    private func cleanGloss(_ raw: String) -> String {
        stripLeadingTo(cleanMorphemeGloss(raw))
    }

    private func stripLeadingTo(_ s: String) -> String {
        s.hasPrefix("to ") ? String(s.dropFirst(3)).trimmingCharacters(in: .whitespaces) : s
    }

    private func replaceRegex(_ rx: NSRegularExpression, in value: String, with template: String) -> String {
        let len = (value as NSString).length
        guard len > 0 else { return value }
        return rx.stringByReplacingMatches(in: value, range: NSRange(location: 0, length: len), withTemplate: template)
    }

    private func firstGroup(_ rx: NSRegularExpression, in value: String) -> String? {
        let ns = value as NSString
        guard ns.length > 0, let m = rx.firstMatch(in: value, range: NSRange(location: 0, length: ns.length)),
            m.numberOfRanges >= 2
        else { return nil }
        return ns.substring(with: m.range(at: 1))
    }

    func firstQuoted(in value: String) -> String? {
        firstGroup(Self.quotedRegex, in: value)
    }

    // MARK: - Static Tables

    static let nominalPos: Set<String> = [
        "noun", "noun_prop", "noun_num", "adj", "adj_comp", "adj_num", "pron", "pron_dem", "pron_rel"
    ]
    static let nounLikePos: Set<String> = ["noun", "noun_prop", "noun_num"]
    static let rarePrc2: Set<String> = ["fa_conn", "fa_rc", "fa_sub", "wa_part", "wa_sub"]
    static let cardPriority: [String: Int] = [
        "clitic_pre": 0, "clitic_enc": 1, "governor": 2, "verb_form": 3, "morph_feat": 4, "ud_pos": 9
    ]
    static let sunRom: [Character: String] = [
        "ت": "t", "ث": "th", "د": "d", "ذ": "dh", "ر": "r", "ز": "z", "س": "s",
        "ش": "sh", "ص": "ṣ", "ض": "ḍ", "ط": "ṭ", "ظ": "ẓ", "ل": "l", "ن": "n"
    ]
    static let imperfPgnTable: [(String, (String, String, String))] = [
        ("i_[sg.]", ("1", "u", "s")), ("+i_", ("1", "u", "s")),
        ("we_[pl.]", ("1", "u", "p")), ("+we_", ("1", "u", "p")),
        ("you_[fem.sg.]", ("2", "f", "s")), ("you_[masc.sg.]", ("2", "m", "s")),
        ("you_[du.]", ("2", "u", "d")), ("you_[fem.pl.]", ("2", "f", "p")),
        ("you_[masc.pl.]", ("2", "m", "p")), ("you", ("2", "u", "s")),
        ("she", ("3", "f", "s")), ("they_[fem.pl.]", ("3", "f", "p")),
        ("they_[masc.pl.]", ("3", "m", "p")), ("they_[masc.du.]", ("3", "m", "d")),
        ("they_[fem.du.]", ("3", "f", "d")), ("he/it", ("3", "m", "s")), ("he_", ("3", "m", "s"))
    ]
    static let posWiktMap: [String: Set<String>] = [
        "verb": ["verb"], "verb_pseudo": ["particle", "conj", "verb"], "noun": ["noun"],
        "noun_prop": ["name", "noun"], "noun_num": ["num", "noun"], "noun_quant": ["noun", "det", "adj"],
        "adj": ["adj"], "adj_comp": ["adj"], "adj_num": ["num", "adj"], "adv": ["adv"],
        "adv_rel": ["adv", "conj"], "adv_interrog": ["adv", "pron"], "prep": ["prep"], "pron": ["pron"],
        "pron_dem": ["pron", "det"], "pron_rel": ["pron"], "pron_interrog": ["pron", "adv"],
        "conj": ["conj"], "conj_sub": ["conj", "particle"], "part": ["particle"],
        "part_neg": ["particle", "adv", "verb"], "part_interrog": ["particle", "adv"],
        "part_voc": ["particle", "intj"], "part_verb": ["particle"], "interj": ["intj"]
    ]
    static let posToConcept: [String: String] = [
        "noun": "core:noun", "noun_prop": "core:noun", "noun_num": "core:noun", "noun_quant": "core:noun",
        "verb": "core:verb", "adj": "core:adjective", "adj_comp": "core:adjective", "adj_num": "core:adjective",
        "adv": "core:adverb", "pron": "core:pronoun", "pron_dem": "core:pronoun",
        "pron_rel": "core:relative_clause", "pron_interrog": "core:question", "prep": "core:preposition",
        "conj": "core:conjunction", "conj_sub": "core:conjunction", "part_neg": "core:negation",
        "part_interrog": "core:question", "part_voc": "core:vocative", "part_verb": "core:particle",
        "part": "core:particle"
    ]
    static let cardToConcept: [String: String] = [
        "feat:asp:p": "core:perfective", "feat:asp:i": "core:imperfective", "feat:asp:c": "core:imperative",
        "feat:vox:p": "core:passive", "feat:vox:a": "core:active", "feat:mod:i": "core:indicative",
        "feat:mod:s": "core:subjunctive", "feat:mod:j": "core:jussive", "feat:cas:n": "core:nominative",
        "feat:cas:a": "core:accusative", "feat:cas:g": "core:genitive", "feat:stt:d": "core:definite",
        "feat:stt:i": "core:indefinite", "feat:stt:c": "ar:construct_state", "feat:num:d": "ar:dual",
        "feat:num:p": "core:plural", "prc0:Al_det": "core:definite", "prc1:bi_prep": "core:preposition",
        "prc1:li_prep": "core:preposition", "prc1:ka_prep": "core:preposition",
        "prc2:wa_conj": "core:conjunction", "prc2:fa_conj": "core:conjunction"
    ]
    static let casualBoosts: [String: [(String, String, Double)]] = [
        "انا": [("أنا", "pron", 6.0)], "انت": [("أنت", "pron", 6.0)],
        "ان": [("أن", "conj_sub", 4.0), ("إن", "verb_pseudo", 4.0)],
        "الي": [("إلى", "prep", 6.0)], "علي": [("على", "prep", 6.0)],
        "في": [("في", "prep", 5.0)], "فى": [("في", "prep", 6.0)],
        "مرحبا": [("مرحبا", "interj", 5.0)], "اهلا": [("أهلا", "interj", 5.0)],
        "شكرا": [("شكر", "noun", 5.0)], "غدا": [("غد", "noun", 4.0)],
        "ايضا": [("أيضا", "adv", 4.0)], "جدا": [("جد", "noun", 4.5)],
        "ابدا": [("أبد", "noun", 4.5)], "كيف": [("كيف", "pron_interrog", 5.0)],
        "اين": [("أين", "pron_interrog", 5.0)], "هل": [("هل", "part_interrog", 5.0)],
        "لا": [("لا", "part_neg", 5.0)], "نعم": [("نعم", "part_interrog", 5.0)],
        "حسنا": [("حسن", "adj", 3.5)], "طبعا": [("طبعا", "adv", 4.0)],
        "مع": [("مع", "prep", 4.5), ("مع", "noun", 4.0)], "من": [("من", "prep", 5.0)],
        "لكن": [("لٰكن", "verb_pseudo", 5.5), ("لٰكن", "conj", 5.2)],
        "لكنه": [("لٰكن", "verb_pseudo", 5.5)], "لكنها": [("لٰكن", "verb_pseudo", 5.5)],
        "لكنهم": [("لٰكن", "verb_pseudo", 5.5)], "لكني": [("لٰكن", "verb_pseudo", 5.5)],
        "لكنك": [("لٰكن", "verb_pseudo", 5.5)], "لكننا": [("لٰكن", "verb_pseudo", 5.5)],
        "الله": [("الله", "noun_prop", 5.0)], "قبل": [("قبل", "noun", 2.0)], "بعد": [("بعد", "noun", 2.0)]
    ]
}
