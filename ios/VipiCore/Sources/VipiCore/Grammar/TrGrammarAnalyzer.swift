import Foundation

final class TrGrammarAnalyzer {
    private let store: GrammarV2PackStore

    private static let tokenRegex = try! NSRegularExpression(
        pattern: #"[A-Za-zÇĞİÖŞÜçğıöşü'’]+|[.,!?;:()\[\]"“”‘’—–\-…]+|\s+|."#
    )
    private static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”‘’—–\-…]+$"#)
    private static let wordRegex = try! NSRegularExpression(pattern: #"^[A-Za-zÇĞİÖŞÜçğıöşü'’]+$"#)
    private static let questionRegex = try! NSRegularExpression(
        pattern: #"^(mı|mi|mu|mü)(yım|yim|yum|yüm|sın|sin|sun|sün|yız|yiz|yuz|yüz|sınız|siniz|sunuz|sünüz|lar|ler)?$"#
    )

    private static let allVowels = Set("aeıioöuü")
    private static let backVowels = Set("aıou")
    private static let softRev: [Character: Character] = ["b": "p", "c": "ç", "d": "t", "ğ": "k"]
    private static let glossFix: [String: String] = [
        "ev": "house / home", "iş": "work", "yol": "road", "su": "water", "gün": "day", "yıl": "year", "hak": "right"
    ]
    private static let closedFix: [String: (pos: String, gloss: String, lemma: String)] = [
        "ve": ("conj", "and", "ve"), "veya": ("conj", "or", "veya"), "ya": ("conj", "or", "ya"),
        "ama": ("conj", "but", "ama"), "ancak": ("adv", "however / only", "ancak"), "fakat": ("conj", "but", "fakat"),
        "çünkü": ("conj", "because", "çünkü"), "hem": ("conj", "both", "hem"), "abd": ("propn", "USA", "ABD"),
        "yer": ("noun", "place", "yer"), "sahip": ("adj", "having / owner", "sahip"),
        "arasında": ("noun", "between / among", "ara"),
        "bir": ("det", "a / one", "bir"), "bu": ("det", "this", "bu"), "şu": ("det", "that", "şu"),
        "her": ("det", "every / each", "her"), "diğer": ("det", "other", "diğer"), "tüm": ("det", "all", "tüm"),
        "bütün": ("det", "whole / all", "bütün"), "bazı": ("det", "some", "bazı"), "o": ("pron", "he/she/it/that", "o"),
        "var": ("adj", "there is / exists", "var"), "yok": ("adj", "there is no", "yok"),
        "değil": ("aux", "is not", "değil"),
        "ise": ("aux", "as for / if", "ise"), "olarak": ("aux", "as / being", "olmak"),
        "olan": ("aux", "being / which is", "olmak"),
        "oldu": ("aux", "became / was", "olmak"), "için": ("prep", "for", "için"), "ile": ("prep", "with", "ile"),
        "gibi": ("prep", "like / as", "gibi"), "kadar": ("prep", "until / as much", "kadar"),
        "göre": ("prep", "according to", "göre"),
        "karşı": ("prep", "against", "karşı"), "sonra": ("prep", "after", "sonra"), "önce": ("prep", "before", "önce"),
        "birlikte": ("prep", "together with", "birlikte"), "ardından": ("prep", "after / following", "ardından"),
        "tarafından": ("prep", "by (agent)", "tarafından"), "rağmen": ("prep", "despite", "rağmen"),
        "boyunca": ("prep", "throughout", "boyunca"), "üzere": ("prep", "in order to", "üzere"),
        "de": ("adv", "also / too", "de"), "da": ("adv", "also / too", "de"), "ki": ("prep", "that (rel.)", "ki"),
        "çok": ("adv", "very / much", "çok"), "daha": ("adv", "more", "daha"), "en": ("adv", "most", "en"),
        "sadece": ("adv", "only", "sadece")
    ]
    private static let nounSufs: [(String, String, String)] = [
        ("dekilerden", "from those in", "tr:p:ki"), ("dakilerden", "from those in", "tr:p:ki"),
        ("lerinizde", "in your ~s", "tr:c:loc"), ("larınızda", "in your ~s", "tr:c:loc"),
        ("lerde", "in ~s", "tr:c:loc"), ("larda", "in ~s", "tr:c:loc"),
        ("lerden", "from ~s", "tr:c:abl"), ("lardan", "from ~s", "tr:c:abl"),
        ("ler", "plural", "tr:s:pl"), ("lar", "plural", "tr:s:pl"),
        ("deki", "the one in", "tr:p:ki"), ("daki", "the one in", "tr:p:ki"),
        ("den", "from / than", "tr:c:abl"), ("dan", "from / than", "tr:c:abl"),
        ("ten", "from / than", "tr:c:abl"), ("tan", "from / than", "tr:c:abl"),
        ("de", "in / at / on", "tr:c:loc"), ("da", "in / at / on", "tr:c:loc"),
        ("te", "in / at / on", "tr:c:loc"), ("ta", "in / at / on", "tr:c:loc"),
        ("nin", "of / ’s", "tr:c:gen"), ("nın", "of / ’s", "tr:c:gen"),
        ("ye", "to / for", "tr:c:dat"), ("ya", "to / for", "tr:c:dat"),
        ("e", "to / for", "tr:c:dat"), ("a", "to / for", "tr:c:dat"),
        ("yi", "the (acc.)", "tr:c:acc"), ("yı", "the (acc.)", "tr:c:acc"),
        ("i", "the / its", "tr:c:acc"), ("ı", "the / its", "tr:c:acc"),
        ("u", "the / its", "tr:c:acc"), ("ü", "the / its", "tr:c:acc")
    ]
    private static let verbSufs: [(String, String, [String])] = [
        ("miyorum", "not ~ing (1s)", ["tr:s:neg", "tr:s:prog"]),
        ("mıyorum", "not ~ing (1s)", ["tr:s:neg", "tr:s:prog"]),
        ("iyorum", "~ing (1s)", ["tr:s:prog"]), ("ıyorum", "~ing (1s)", ["tr:s:prog"]),
        ("eceğim", "will (1s)", ["tr:s:fut"]), ("acağım", "will (1s)", ["tr:s:fut"]),
        ("miş", "apparently (evid.)", ["tr:s:evid"]), ("mış", "apparently (evid.)", ["tr:s:evid"]),
        ("muş", "apparently (evid.)", ["tr:s:evid"]), ("müş", "apparently (evid.)", ["tr:s:evid"]),
        ("dik", "past (1p, seen)", ["tr:s:past"]), ("dık", "past (1p, seen)", ["tr:s:past"]),
        ("dim", "past (1s, seen)", ["tr:s:past"]), ("dım", "past (1s, seen)", ["tr:s:past"]),
        ("di", "past (seen)", ["tr:s:past"]), ("dı", "past (seen)", ["tr:s:past"])
    ]
    private static let chainCop: [(String, String)] = [
        ("dır", "is"), ("dir", "is"), ("dur", "is"), ("dür", "is"), ("tır", "is"), ("tir", "is"), ("tur", "is"),
        ("tür", "is"),
        ("ken", "while"), ("sınız", "you (pl.)"), ("siniz", "you (pl.)"), ("sunuz", "you (pl.)"),
        ("sünüz", "you (pl.)"),
        ("sın", "you"), ("sin", "you"), ("sun", "you"), ("sün", "you"),
        ("yım", "I am"), ("yim", "I am"), ("yum", "I am"), ("yüm", "I am"),
        ("yız", "we are"), ("yiz", "we are"), ("yuz", "we are"), ("yüz", "we are")
    ]
    private static let chainCase: [(String, String, String)] = [
        ("ndan", "from (its)", "tr:c:abl"), ("nden", "from (its)", "tr:c:abl"), ("nda", "in (its)", "tr:c:loc"),
        ("nde", "in (its)", "tr:c:loc"),
        ("dan", "from", "tr:c:abl"), ("den", "from", "tr:c:abl"), ("tan", "from", "tr:c:abl"),
        ("ten", "from", "tr:c:abl"),
        ("da", "in / at", "tr:c:loc"), ("de", "in / at", "tr:c:loc"), ("ta", "in / at", "tr:c:loc"),
        ("te", "in / at", "tr:c:loc"),
        ("nın", "of", "tr:c:gen"), ("nin", "of", "tr:c:gen"), ("nun", "of", "tr:c:gen"), ("nün", "of", "tr:c:gen"),
        ("ın", "of", "tr:c:gen"), ("in", "of", "tr:c:gen"), ("un", "of", "tr:c:gen"), ("ün", "of", "tr:c:gen"),
        ("yla", "with", "tr:c:ins"), ("yle", "with", "tr:c:ins"), ("la", "with", "tr:c:ins"),
        ("le", "with", "tr:c:ins"),
        ("ya", "to", "tr:c:dat"), ("ye", "to", "tr:c:dat"), ("na", "to (its)", "tr:c:dat"),
        ("ne", "to (its)", "tr:c:dat"),
        ("a", "to", "tr:c:dat"), ("e", "to", "tr:c:dat"), ("yı", "acc.", "tr:c:acc"), ("yi", "acc.", "tr:c:acc"),
        ("yu", "acc.", "tr:c:acc"), ("yü", "acc.", "tr:c:acc"), ("nı", "its (acc.)", "tr:c:acc"),
        ("ni", "its (acc.)", "tr:c:acc"),
        ("ı", "the / its", "tr:c:acc"), ("i", "the / its", "tr:c:acc"), ("u", "the / its", "tr:c:acc"),
        ("ü", "the / its", "tr:c:acc")
    ]
    private static let chainPoss: [(String, String, String)] = [
        ("ımız", "our", ""), ("imiz", "our", ""), ("umuz", "our", ""), ("ümüz", "our", ""),
        ("ınız", "your (pl.)", ""), ("iniz", "your (pl.)", ""), ("unuz", "your (pl.)", ""), ("ünüz", "your (pl.)", ""),
        ("sı", "its", "tr:c:gen"), ("si", "its", "tr:c:gen"), ("su", "its", "tr:c:gen"), ("sü", "its", "tr:c:gen"),
        ("mız", "our", ""), ("miz", "our", ""), ("ım", "my", ""), ("im", "my", ""), ("um", "my", ""), ("üm", "my", ""),
        ("ı", "its", "tr:c:gen"), ("i", "its", "tr:c:gen"), ("u", "its", "tr:c:gen"), ("ü", "its", "tr:c:gen")
    ]
    private static let chainDeriv: [(String, String, Bool)] = [
        ("dığ", "that (did)", true), ("diğ", "that (did)", true), ("duğ", "that (did)", true),
        ("düğ", "that (did)", true),
        ("tığ", "that (did)", true), ("tiğ", "that (did)", true), ("acağ", "will", true), ("eceğ", "will", true),
        ("ma", "-ing / noun", true), ("me", "-ing / noun", true),
        ("mış", "evid.", true), ("miş", "evid.", true), ("muş", "evid.", true), ("müş", "evid.", true),
        ("lık", "-ness", false), ("lik", "-ness", false), ("luk", "-ness", false), ("lük", "-ness", false),
        ("sız", "without", false), ("siz", "without", false), ("lı", "with/from", false), ("li", "with/from", false)
    ]

    init(store: GrammarV2PackStore) {
        self.store = store
    }

    func explain(_ text: String) -> UniversalMessage {
        var tokens: [UniversalToken] = []
        var flags: [UniversalRegisterFlag] = []

        for (prot, seg, base) in GrammarTextHelpers.splitProtected(text) {
            if prot {
                tokens.append(
                    UniversalToken(
                        kind: "protected", raw: seg, startUtf16: base, endUtf16: base + (seg as NSString).length))
                continue
            }
            for (v, rel) in GrammarTextHelpers.utf16Substrings(seg, regex: Self.tokenRegex) {
                if GrammarTextHelpers.isBlank(v) { continue }
                let st = base + rel
                let en = st + (v as NSString).length
                if GrammarTextHelpers.matchesEntire(v, regex: Self.punctRegex) {
                    tokens.append(UniversalToken(kind: "punct", raw: v, startUtf16: st, endUtf16: en))
                } else if GrammarTextHelpers.matchesEntire(v, regex: Self.wordRegex) {
                    let norm = Self.foldTr(v)
                    var notes: [String] = []
                    if let rm = store.registerMarkers[norm] {
                        flags.append(
                            UniversalRegisterFlag(
                                surface: v, variety: rm.variety, localForm: rm.localForm, stdEquiv: rm.stdEquiv,
                                note: rm.note))
                        notes.append(rm.note)
                    }
                    let entry = analyzeWord(raw: v, norm: norm)
                    tokens.append(
                        UniversalToken(
                            kind: "word", raw: v, startUtf16: st, endUtf16: en, resolved: entry != nil,
                            chatNotes: notes, primary: entry))
                } else {
                    tokens.append(UniversalToken(kind: "other", raw: v, startUtf16: st, endUtf16: en))
                }
            }
        }

        let folded = Self.foldTr(text)
        let phrases = store.phrases
            .filter { folded.contains($0.patternNorm) }
            .map {
                UniversalPhrase(
                    phraseId: $0.phraseId, displayForm: $0.displayForm, meaning: $0.meaning, explanation: $0.explanation
                )
            }
        var cs: [ClauseBracket] = []
        if let evIdx = tokens.firstIndex(where: {
            $0.primary?.cards.contains(where: { $0.cardId == "tr:s:evid" }) == true
        }) {
            cs.append(
                ClauseBracket(
                    type: "evidential", shortLabel: "-miş", label: "Evidential past (-miş)", surface: tokens[evIdx].raw,
                    explanation: "Reported, inferred, or newly realized event.", startIdx: evIdx, endIdx: evIdx))
        }
        if let qIdx = tokens.firstIndex(where: { $0.primary?.pos == "part" && $0.primary?.lemma == "mi" }) {
            cs.append(
                ClauseBracket(
                    type: "question_clitic", shortLabel: "mı/mi", label: "Vowel-harmonized question clitic",
                    surface: tokens[qIdx].raw,
                    explanation: "Written separately and harmonizes with the word before it.",
                    startIdx: max(0, qIdx - 1), endIdx: qIdx))
        }
        return UniversalMessage(
            lang: "tr", isRtl: false, input: text,
            registerStatus: flags.isEmpty ? "standard" : "chat_slang_detected",
            registerFlags: flags, phrases: phrases, constructions: cs,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens),
            tokens: tokens
        )
    }

    static func foldTr(_ s: String) -> String {
        s.replacingOccurrences(of: "İ", with: "i")
            .replacingOccurrences(of: "I", with: "ı")
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func harmony(_ stem: String) -> String {
        guard let v = stem.last(where: { Self.allVowels.contains($0) }) else { return "" }
        return Self.backVowels.contains(v) ? "back vowels" : "front vowels"
    }

    private func harmonyOk(stem: String, suf: String) -> Bool {
        if suf == "ki" || suf == "ken" { return true }
        guard let sv = stem.last(where: { Self.allVowels.contains($0) }),
            let fv = suf.first(where: { Self.allVowels.contains($0) })
        else { return true }
        return Self.backVowels.contains(sv) == Self.backVowels.contains(fv)
    }

    private func trLex(_ norm: String) -> [GrammarLexRow] {
        store.queryLex(
            "SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes FROM lexicon WHERE surf_norm = ? ORDER BY freq_rank ASC LIMIT 8",
            bindings: [norm],
            cacheKey: "tr:\(norm)"
        )
    }

    private func analyzeWord(raw: String, norm: String) -> UniversalEntry? {
        if GrammarTextHelpers.matchesEntire(norm, regex: Self.questionRegex) {
            let cl = [store.cards["tr:q:mi"]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: "Q?",
                senses: ["4-way vowel-harmonized yes/no question clitic"], lemma: "mi", pos: "part",
                subpos: "question clitic", morphemes: [MorphemePiece(form: raw, gloss: "Q?", role: "particle")],
                features: ["q": "yes"], paradigm: [:], chars: [],
                extraNote: "Harmonizes with the preceding word’s last vowel.", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "part", cards: cl, concepts: store.concepts, extra: ["tr:vowel_harmony", "core:question"])
            )
        }
        if raw.contains("'") || raw.contains("’") {
            if let entry = analyzeApostrophe(raw: raw) { return entry }
        }
        if let cf = Self.closedFix[norm] {
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: cf.gloss, senses: [cf.gloss],
                lemma: cf.lemma, pos: cf.pos, subpos: "",
                morphemes: [MorphemePiece(form: raw, gloss: cf.gloss, role: cf.pos)],
                features: [:], paradigm: [:], chars: [], extraNote: "", cards: [],
                conceptIds: GrammarTextHelpers.collectConcepts(pos: cf.pos, cards: [], concepts: store.concepts)
            )
        }
        if let l = trLex(norm).first, ["part", "prep", "conj", "pron", "det", "adv"].contains(l.pos), l.freqRank <= 1000
        {
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: l.shortGloss, senses: GrammarTextHelpers.splitPipe(l.senses),
                lemma: l.lemma, pos: l.pos, subpos: l.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: l.shortGloss, role: l.pos)],
                features: [:], paradigm: [:], chars: [], extraNote: l.preferredNote, cards: [],
                conceptIds: GrammarTextHelpers.collectConcepts(pos: l.pos, cards: [], concepts: store.concepts),
                wiktUsageNotes: l.usageNotes, wiktEtymology: l.etymo
            )
        }
        if let infEntry = analyzeInflection(raw: raw, norm: norm) { return infEntry }
        if let l = trLex(norm).first {
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: l.shortGloss, senses: GrammarTextHelpers.splitPipe(l.senses),
                lemma: l.lemma, pos: l.pos, subpos: l.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: l.shortGloss, role: l.pos)],
                features: [:], paradigm: [:], chars: [], extraNote: l.preferredNote, cards: [],
                conceptIds: GrammarTextHelpers.collectConcepts(pos: l.pos, cards: [], concepts: store.concepts),
                wiktUsageNotes: l.usageNotes, wiktEtymology: l.etymo
            )
        }
        return analyzeAgglutinated(raw: raw, norm: norm)
    }

    private func analyzeApostrophe(raw: String) -> UniversalEntry? {
        let sep = raw.contains("'") ? Character("'") : Character("’")
        let ps = raw.split(separator: sep, maxSplits: 1, omittingEmptySubsequences: false).map(String.init)
        guard ps.count == 2, !ps[1].isEmpty else { return nil }
        let suf = Self.foldTr(ps[1])
        let ms = Self.nounSufs.first { $0.0 == suf }
        if ps[0].isEmpty {
            let cl = ms.flatMap { store.cards[$0.2] }.map { [$0] } ?? []
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: ms?.1 ?? "-\(suf)", senses: ["attached suffix -\(suf)"],
                lemma: "'\(suf)", pos: "part", subpos: "apostrophe suffix",
                morphemes: [MorphemePiece(form: raw, gloss: ms?.1 ?? suf, role: "suffix")],
                features: [:], paradigm: [:], chars: [], extraNote: "Proper-noun apostrophe suffix (-\(suf)).",
                cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "part", cards: cl, concepts: store.concepts, extra: ["tr:vowel_harmony"])
            )
        }
        var cl: [UniversalCard] = []
        var morphs = [MorphemePiece(form: ps[0], gloss: ps[0], role: "propn")]
        if suf.hasSuffix("ki") && suf.count > 2 {
            let bs = String(suf.dropLast(2))
            let ms2 = Self.nounSufs.first { $0.0 == bs }
            if let cid = ms2?.2, let card = store.cards[cid] { cl.append(card) }
            if let ki = store.cards["tr:p:ki"] { cl.append(ki) }
            morphs.append(MorphemePiece(form: bs, gloss: ms2?.1 ?? bs, role: "suffix"))
            morphs.append(MorphemePiece(form: "ki", gloss: "the one in/at", role: "suffix"))
        } else {
            if let cid = ms?.2, let card = store.cards[cid] { cl.append(card) }
            morphs.append(MorphemePiece(form: suf, gloss: ms?.1 ?? suf, role: "suffix"))
        }
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: ps[0], senses: ["\(ps[0]) + -\(suf) (\(ms?.1 ?? "case"))"],
            lemma: ps[0], pos: "propn", subpos: "-\(suf)", morphemes: morphs,
            features: ["harmony": harmony(Self.foldTr(ps[0]))], paradigm: [:], chars: [],
            extraNote: "Proper noun + apostrophe suffix (-\(suf)).", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "propn", cards: cl, concepts: store.concepts, extra: ["tr:vowel_harmony", "core:agglutination"])
        )
    }

    private func analyzeInflection(raw: String, norm: String) -> UniversalEntry? {
        guard let inf = bestTrInfl(norm) else { return nil }
        let base = trLex(Self.foldTr(inf.lemma)).first { $0.pos == inf.pos } ?? trLex(Self.foldTr(inf.lemma)).first
        let (f, cids) = trInflFeatures(inf.features)
        let lbl = [f["case"], f["tense"], f["neg"] == "yes" ? "neg" : nil].compactMap { $0 }.joined(separator: " ")
        let cl = cids.compactMap { store.cards[$0] }
        let g = base?.shortGloss ?? inf.lemma
        let exc = ["tr:vowel_harmony", "core:agglutination"] + (cids.contains("tr:s:evid") ? ["tr:evidentiality"] : [])
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: g,
            senses: base.map { GrammarTextHelpers.splitPipe($0.senses) } ?? [inf.lemma],
            lemma: inf.lemma, pos: inf.pos, subpos: lbl,
            morphemes: [MorphemePiece(form: raw, gloss: lbl.isEmpty ? g : "\(g) (\(lbl))", role: inf.pos)],
            features: f, paradigm: ["dict": inf.lemma], chars: [], extraNote: base?.preferredNote ?? "", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: inf.pos, cards: cl, concepts: store.concepts, extra: exc),
            wiktUsageNotes: base?.usageNotes ?? "", wiktEtymology: base?.etymo ?? ""
        )
    }

    private func bestTrInfl(_ norm: String) -> GrammarInflRow? {
        store.queryInfl(norm).sorted { a, b in
            let rA = (
                (a.features.contains("PROG") || a.features.contains("RPRT") || a.features.contains("PST")) ? 0 : 1,
                a.pos == "verb" ? 0 : 1
            )
            let rB = (
                (b.features.contains("PROG") || b.features.contains("RPRT") || b.features.contains("PST")) ? 0 : 1,
                b.pos == "verb" ? 0 : 1
            )
            return rA < rB
        }.first
    }

    private func trInflFeatures(_ features: String) -> ([String: String], [String]) {
        let ps = Set(features.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cids: [String] = []
        if ps.contains("NEG") {
            f["neg"] = "yes"
            cids.append("tr:s:neg")
        }
        let tenseRules: [([String], String, String)] = [
            (["FH", "RPRT", "INFR"], "evid. past", "tr:s:evid"), (["PST"], "past", "tr:s:past"),
            (["PROG"], "prog", "tr:s:prog"), (["FUT"], "fut", "tr:s:fut"), (["HAB"], "habitual", "tr:s:aor")
        ]
        if let hit = tenseRules.first(where: { $0.0.contains(where: ps.contains) }) {
            f["tense"] = hit.1
            cids.append(hit.2)
        }
        let caseRules = [
            ("LOC", "tr:c:loc"), ("ABL", "tr:c:abl"), ("DAT", "tr:c:dat"), ("ACC", "tr:c:acc"), ("GEN", "tr:c:gen"),
            ("INS", "tr:c:ins")
        ]
        if let hit = caseRules.first(where: { ps.contains($0.0) }) {
            f["case"] = hit.0.lowercased()
            cids.append(hit.1)
        }
        if ps.contains("PL") && !["1", "2", "3"].contains(where: ps.contains) {
            f["num"] = "pl"
            cids.append("tr:s:pl")
        }
        return (f, cids)
    }

    private func analyzeAgglutinated(raw: String, norm: String) -> UniversalEntry? {
        for (suf, gl, cids) in Self.verbSufs where norm.hasSuffix(suf) && norm.count > suf.count + 1 {
            let stem = String(norm.dropLast(suf.count))
            var cands: [(String, Bool)] = [(stem, false)]
            if let last = stem.last, let rev = Self.softRev[last] {
                cands.append((String(stem.dropLast()) + String(rev), true))
            }
            for (sb, soft) in cands {
                for inf in ["mek", "mak"] {
                    guard let b = trLex(sb + inf).first(where: { $0.pos == "verb" }) else { continue }
                    let cl = cids.compactMap { store.cards[$0] }
                    let exc =
                        ["tr:vowel_harmony", "core:agglutination"]
                        + (soft ? ["tr:consonant_softening"] : [])
                        + (cids.contains("tr:s:evid") ? ["tr:evidentiality"] : [])
                    return UniversalEntry(
                        surface: raw, reading: "", shortGloss: b.shortGloss,
                        senses: GrammarTextHelpers.splitPipe(b.senses),
                        lemma: b.lemma, pos: "verb", subpos: gl,
                        morphemes: [
                            MorphemePiece(form: stem, gloss: b.shortGloss, role: "stem"),
                            MorphemePiece(form: suf, gloss: gl, role: "suffix")
                        ],
                        features: ["harmony": harmony(sb)], paradigm: ["dict": b.lemma], chars: [],
                        extraNote: "\(b.lemma) + -\(suf)" + (soft ? " (softened)" : ""), cards: cl,
                        conceptIds: GrammarTextHelpers.collectConcepts(
                            pos: "verb", cards: cl, concepts: store.concepts, extra: exc)
                    )
                }
            }
        }
        if let chained = peelChain(raw: raw, norm: norm) { return chained }
        for (suf, gl, cid) in Self.nounSufs where norm.hasSuffix(suf) && norm.count > suf.count + 1 {
            let stem = String(norm.dropLast(suf.count))
            var cands: [(String, Bool)] = [(stem, false)]
            if let last = stem.last, let rev = Self.softRev[last] {
                cands.append((String(stem.dropLast()) + String(rev), true))
            }
            for (sb, soft) in cands {
                guard let b = trLex(sb).first(where: { ["noun", "propn", "adj", "pron"].contains($0.pos) }) else {
                    continue
                }
                let cl = [store.cards[cid]].compactMap { $0 }
                let trShort = Self.glossFix[sb] ?? b.shortGloss
                let exc = ["tr:vowel_harmony", "core:agglutination"] + (soft ? ["tr:consonant_softening"] : [])
                return UniversalEntry(
                    surface: raw, reading: "", shortGloss: trShort, senses: GrammarTextHelpers.splitPipe(b.senses),
                    lemma: b.lemma, pos: b.pos, subpos: "-\(suf) (\(gl))",
                    morphemes: [
                        MorphemePiece(form: stem, gloss: trShort, role: b.pos),
                        MorphemePiece(form: suf, gloss: gl, role: "suffix")
                    ],
                    features: ["harmony": harmony(sb)], paradigm: [:], chars: [],
                    extraNote: "\(b.lemma) + -\(suf) (\(harmony(sb)))" + (soft ? " · softened" : ""), cards: cl,
                    conceptIds: GrammarTextHelpers.collectConcepts(
                        pos: b.pos, cards: cl, concepts: store.concepts, extra: exc)
                )
            }
        }
        return nil
    }

    private func stemCandidates(_ stem: String) -> [(String, Bool)] {
        var out: [(String, Bool)] = [(stem, false)]
        let chars = Array(stem)
        if let last = chars.last, let rev = Self.softRev[last] {
            out.append((String(chars.dropLast()) + String(rev), true))
        }
        if chars.count >= 3 && !Self.allVowels.contains(chars[chars.count - 1])
            && !Self.allVowels.contains(chars[chars.count - 2])
        {
            let pv = chars.dropLast(2).last { Self.allVowels.contains($0) }
            let ins: Character =
                (pv == "a" || pv == "ı")
                ? "ı" : ((pv == "o" || pv == "u") ? "u" : ((pv == "ö" || pv == "ü") ? "ü" : "i"))
            out.append((String(chars.dropLast()) + String(ins) + String(chars[chars.count - 1]), false))
        }
        if chars.count >= 3 && chars[chars.count - 1] == chars[chars.count - 2]
            && !Self.allVowels.contains(chars[chars.count - 1])
        {
            out.append((String(chars.dropLast()), false))
        }
        if let lv = chars.last(where: { Self.allVowels.contains($0) }) {
            out.append((stem + (Self.backVowels.contains(lv) ? "a" : "e"), false))
        }
        return out
    }

    private struct ChainStep {
        let suf, gl, cid: String
        let isV: Bool
    }

    private struct ChainResult {
        var score = Int.min
        var row: GrammarLexRow?
        var soft = false
        var steps: [ChainStep] = []
    }

    private static let chainSlots: [(minSlot: Int, nextSlot: Int, entries: [ChainStep])] = [
        (0, 1, chainCop.map { ChainStep(suf: $0.0, gl: $0.1, cid: "", isV: false) }),
        (1, 2, chainCase.map { ChainStep(suf: $0.0, gl: $0.1, cid: $0.2, isV: false) }),
        (2, 3, chainPoss.map { ChainStep(suf: $0.0, gl: $0.1, cid: $0.2, isV: false) }),
        (3, 4, ["lar", "ler"].map { ChainStep(suf: $0, gl: "plural", cid: "tr:s:pl", isV: false) }),
        (
            4, 5,
            chainDeriv.map {
                ChainStep(
                    suf: $0.0, gl: $0.1, cid: ["mış", "miş", "muş", "müş"].contains($0.0) ? "tr:s:evid" : "", isV: $0.2)
            }
        )
    ]

    private func peelChain(raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 4 else { return nil }
        var best = ChainResult()
        searchChain(norm, slotMin: 0, peeled: [], best: &best)
        guard let b = best.row else { return nil }
        return buildChainEntry(raw: raw, norm: norm, row: b, soft: best.soft, steps: best.steps)
    }

    private func searchChain(_ rem: String, slotMin: Int, peeled: [ChainStep], best: inout ChainResult) {
        if !peeled.isEmpty { evaluateChainStem(rem, peeled: peeled, best: &best) }
        guard peeled.count < 6, rem.count >= 3 else { return }
        if rem.hasSuffix("ki") && rem.count >= 4 && peeled.last?.suf != "ki" {
            let step = ChainStep(suf: "ki", gl: "the one in/at", cid: "tr:p:ki", isV: false)
            searchChain(String(rem.dropLast(2)), slotMin: 1, peeled: peeled + [step], best: &best)
        }
        for slot in Self.chainSlots where slotMin <= slot.minSlot {
            expandChainSlot(rem, nextSlot: slot.nextSlot, entries: slot.entries, peeled: peeled, best: &best)
        }
    }

    private func expandChainSlot(
        _ rem: String, nextSlot: Int, entries: [ChainStep], peeled: [ChainStep], best: inout ChainResult
    ) {
        for step in entries where rem.hasSuffix(step.suf) && rem.count - step.suf.count >= 2 {
            let stem = String(rem.dropLast(step.suf.count))
            guard harmonyOk(stem: stem, suf: step.suf) else { continue }
            searchChain(stem, slotMin: nextSlot, peeled: peeled + [step], best: &best)
        }
    }

    private func evaluateChainStem(_ rem: String, peeled: [ChainStep], best: inout ChainResult) {
        guard let last = peeled.last else { return }
        for (sb, soft) in stemCandidates(rem) where sb.count >= 2 {
            guard let (row, lem) = lookupChainLemma(sb: sb, wantsVerb: last.isV) else { continue }
            let sc = lem.count * 10 - peeled.count - (soft ? 2 : 0) - (row.pos == "propn" ? 22 : 0)
            if sc > best.score {
                best = ChainResult(score: sc, row: row, soft: soft, steps: peeled)
            }
            break
        }
    }

    private func lookupChainLemma(sb: String, wantsVerb: Bool) -> (GrammarLexRow, String)? {
        if wantsVerb {
            for inf in ["mek", "mak"] {
                if let row = trLex(sb + inf).first(where: { $0.pos == "verb" }) { return (row, sb + inf) }
            }
            return nil
        }
        let row =
            trLex(sb).first { ["noun", "adj", "pron", "num"].contains($0.pos) } ?? trLex(sb).first { $0.pos == "propn" }
        return row.map { ($0, sb) }
    }

    private func buildChainEntry(
        raw: String, norm: String, row b: GrammarLexRow, soft: Bool, steps: [ChainStep]
    ) -> UniversalEntry {
        let peeled = Array(steps.reversed())
        let stripLen = peeled.reduce(0) { $0 + $1.suf.count }
        let stemSurf = String(norm.dropLast(stripLen))
        let sh = Self.glossFix[b.lemma] ?? b.shortGloss
        let morphs =
            [MorphemePiece(form: stemSurf, gloss: sh, role: b.pos)]
            + peeled.map { MorphemePiece(form: $0.suf, gloss: $0.gl, role: "suffix") }
        var seenCids = Set<String>()
        let cids = peeled.compactMap { $0.cid.isEmpty ? nil : $0.cid }.filter { seenCids.insert($0).inserted }
        let cl = cids.compactMap { store.cards[$0] }
        let exc =
            ["tr:vowel_harmony", "core:agglutination"]
            + (soft ? ["tr:consonant_softening"] : [])
            + (cids.contains("tr:s:evid") ? ["tr:evidentiality"] : [])
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: sh, senses: GrammarTextHelpers.splitPipe(b.senses),
            lemma: b.lemma, pos: b.pos, subpos: "-\(peeled.map(\.suf).joined(separator: "-"))",
            morphemes: morphs, features: ["harmony": harmony(b.lemma), "layers": String(peeled.count)],
            paradigm: b.pos == "verb" ? ["dict": b.lemma] : [:], chars: [],
            extraNote: "\(b.lemma) + \(peeled.map { "-\($0.suf)" }.joined(separator: " + ")) (\(harmony(b.lemma)))"
                + (soft ? " · softened" : ""),
            cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(pos: b.pos, cards: cl, concepts: store.concepts, extra: exc)
        )
    }
}
