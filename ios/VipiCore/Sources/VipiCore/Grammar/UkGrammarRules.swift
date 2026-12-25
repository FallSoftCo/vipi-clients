import Foundation

/// Static Ukrainian (`uk`) linguistic tables, transliteration, synthetic future rules, feature
/// decoders, and clause-level syntax detector.
enum UkGrammarRules {
    struct ClosedUkSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
    }

    struct SynthFutRule: Sendable {
        let suffix: String
        let features: [String: String]
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let rawChunkRegex = try! NSRegularExpression(
        pattern:
            #"[А-ЯІЇЄҐа-яіїєґ\u0301]++(?:['’ʼ‘\-][А-ЯІЇЄҐа-яіїєґ\u0301]++)*+|[0-9]++|[.,!?;:()\[\]"“”«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–…\-]+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[А-ЯІЇЄҐа-яіїєґ]"#)
    static let endPuncts: Set<String> = [".", "!", "?", "«", "\""]

    private static let ukLatBase: [Character: String] = [
        "а": "a", "б": "b", "в": "v", "г": "h", "ґ": "g", "д": "d", "е": "e",
        "ж": "zh", "з": "z", "и": "y", "і": "i", "ї": "yi", "й": "y", "к": "k",
        "л": "l", "м": "m", "н": "n", "о": "o", "п": "p", "р": "r", "с": "s",
        "т": "t", "у": "u", "ф": "f", "х": "kh", "ц": "ts", "ч": "ch", "ш": "sh",
        "щ": "shch", "ь": "'"
    ]

    private static let glidePrev: Set<Character> = Set("аеєиіїоуюя' -")

    static let synthFutEndingsUk: [SynthFutRule] = [
        SynthFutRule(
            suffix: "тимемося", features: ["per": "1", "num": "pl", "tense": "fut", "asp": "impf", "refl": "yes"]),
        SynthFutRule(
            suffix: "тимемось", features: ["per": "1", "num": "pl", "tense": "fut", "asp": "impf", "refl": "yes"]),
        SynthFutRule(
            suffix: "тиметеся", features: ["per": "2", "num": "pl", "tense": "fut", "asp": "impf", "refl": "yes"]),
        SynthFutRule(
            suffix: "тимуться", features: ["per": "3", "num": "pl", "tense": "fut", "asp": "impf", "refl": "yes"]),
        SynthFutRule(
            suffix: "тиметься", features: ["per": "3", "num": "sg", "tense": "fut", "asp": "impf", "refl": "yes"]),
        SynthFutRule(
            suffix: "тимешся", features: ["per": "2", "num": "sg", "tense": "fut", "asp": "impf", "refl": "yes"]),
        SynthFutRule(
            suffix: "тимуся", features: ["per": "1", "num": "sg", "tense": "fut", "asp": "impf", "refl": "yes"]),
        SynthFutRule(
            suffix: "тимусь", features: ["per": "1", "num": "sg", "tense": "fut", "asp": "impf", "refl": "yes"]),
        SynthFutRule(suffix: "тимемо", features: ["per": "1", "num": "pl", "tense": "fut", "asp": "impf"]),
        SynthFutRule(suffix: "тимете", features: ["per": "2", "num": "pl", "tense": "fut", "asp": "impf"]),
        SynthFutRule(suffix: "тимуть", features: ["per": "3", "num": "pl", "tense": "fut", "asp": "impf"]),
        SynthFutRule(suffix: "тимеш", features: ["per": "2", "num": "sg", "tense": "fut", "asp": "impf"]),
        SynthFutRule(suffix: "тиме", features: ["per": "3", "num": "sg", "tense": "fut", "asp": "impf"]),
        SynthFutRule(suffix: "тиму", features: ["per": "1", "num": "sg", "tense": "fut", "asp": "impf"])
    ]

    static let prepCasesUk: [String: String] = [
        "до": "genitive", "від": "genitive", "без": "genitive", "для": "genitive",
        "біля": "genitive", "після": "genitive", "коло": "genitive", "крім": "genitive",
        "завдяки": "dative", "всупереч": "dative",
        "про": "accusative", "через": "accusative", "при": "locative",
        "у": "locative (in) / genitive (by/have) / accusative (into)",
        "в": "locative (in) / genitive (by/have) / accusative (into)",
        "на": "locative (static) / accusative (motion)",
        "з": "instrumental (with) / genitive (from)",
        "із": "instrumental (with) / genitive (from)",
        "зі": "instrumental (with) / genitive (from)",
        "по": "locative (along/by) / accusative",
        "за": "instrumental (behind) / accusative (for)",
        "під": "instrumental / accusative",
        "над": "instrumental", "між": "instrumental", "перед": "instrumental"
    ]

    static let closedExactUk: [String: ClosedUkSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            є|verb|бути|is / are / exists|pres
            був|aux|бути|was (m.)|m past
            була|aux|бути|was (f.)|f past
            було|aux|бути|was (n.)|n past
            були|aux|бути|were (pl.)|pl past
            буду|aux|бути|will be (1sg)|1s fut
            будеш|aux|бути|will be (2sg)|2s fut
            буде|aux|бути|will be (3sg)|3s fut
            будемо|aux|бути|will be (1pl)|1p fut
            будете|aux|бути|will be (2pl)|2p fut
            будуть|aux|бути|will be (3pl)|3p fut
            бути|aux|бути|to be|inf
            немає|adv|немає|there is no (+Gen.)|neg.exist
            нема|adv|немає|there is no (spoken)|neg.exist
            не|part|не|not|neg
            дякую|verb|дякувати|thank (1sg) / thanks|1s pres
            прошу|verb|просити|ask (1sg) / please|1s pres
            ні|part|ні|no / neither|neg
            так|adv|так|yes / so / thus|
            чи|part|чи|whether / Q / or|interrog
            би|aux|би|would (cond.)|cond
            б|aux|б|would (cond.)|cond
            же|part|же|(emphasis)|emph
            ж|part|ж|(emphasis)|emph
            ну|part|ну|well / come on|disc
            ось|part|ось|here is / look|disc
            і|conj|і|and|
            й|conj|й|and (euphonic)|
            та|conj|та|and / but|
            але|conj|але|but|
            а|conj|а|whereas / and|
            або|conj|або|or|
            що|conj_sub|що|that / what|
            щоб|conj_sub|щоб|in order to / that|
            щоби|conj_sub|щоб|in order to|
            бо|conj_sub|бо|because|
            якщо|conj_sub|якщо|if|
            коли|conj_sub|коли|when|
            хоча|conj_sub|хоча|although|
            хоч|conj_sub|хоча|although / even|
            як|conj_sub|як|how / as / when|
            я|pron|я|I|1sg nom
            мене|pron|я|me (gen./acc.)|1sg gen/acc
            мені|pron|я|to me (dat./loc.)|1sg dat/loc
            мною|pron|я|with me (ins.)|1sg ins
            ти|pron|ти|you (informal)|2sg nom
            тебе|pron|ти|you (gen./acc.)|2sg gen/acc
            тобі|pron|ти|to you (dat./loc.)|2sg dat/loc
            тобою|pron|ти|with you (ins.)|2sg ins
            він|pron|він|he|3sg m
            вона|pron|вона|she|3sg f
            воно|pron|воно|it|3sg n
            вони|pron|вони|they|3pl
            його|pron|він|him / his|3sg gen/acc
            нього|pron|він|him (after prep.)|3sg gen/acc
            йому|pron|він|to him|3sg dat
            ньому|pron|він|him (loc.)|3sg loc
            ним|pron|він|with him (ins.)|3sg ins
            її|pron|вона|her / hers|3sg f gen/acc
            неї|pron|вона|her (after prep.)|3sg f gen
            їй|pron|вона|to her|3sg f dat
            нею|pron|вона|with her (ins.)|3sg f ins
            їх|pron|вони|them / their|3pl gen/acc
            них|pron|вони|them (after prep.)|3pl gen/loc
            їм|pron|вони|to them|3pl dat
            ними|pron|вони|with them (ins.)|3pl ins
            ми|pron|ми|we|1pl nom
            нас|pron|ми|us|1pl gen/acc/loc
            нам|pron|ми|to us|1pl dat
            нами|pron|ми|with us|1pl ins
            ви|pron|ви|you (pl./polite)|2pl nom
            вас|pron|ви|you (obj.)|2pl gen/acc/loc
            вам|pron|ви|to you|2pl dat
            вами|pron|ви|with you|2pl ins
            хто|pron|хто|who|nom
            нічого|pron|ніщо|nothing (gen.)|neg
            ніхто|pron|ніхто|nobody|neg
            все|pron|весь|everything / all|n
            це|pron|це|this / it|n
            цей|det|цей|this (m.)|m
            ця|det|цей|this (f.)|f
            ці|det|цей|these|pl
            цього|det|цей|this (gen./acc.)|m/n gen
            цієї|det|цей|this (f. gen.)|f gen
            цій|det|цей|this (f. dat./loc.)|f dat/loc
            цю|det|цей|this (f. acc.)|f acc
            мій|det|мій|my (m.)|m
            моя|det|мій|my (f.)|f
            моє|det|мій|my (n.)|n
            мої|det|мій|my (pl.)|pl
            твій|det|твій|your (m.)|m
            твоя|det|твій|your (f.)|f
            свій|det|свій|one’s own|m
            своя|det|свій|one’s own (f.)|f
            своє|det|свій|one’s own (n.)|n
            свої|det|свій|one’s own (pl.)|pl
            своєму|det|свій|one’s own (dat./loc.)|dat/loc
            свою|det|свій|one’s own (f.acc)|f acc
            наш|det|наш|our (m.)|m
            наша|det|наш|our (f.)|f
            нашій|det|наш|our (f. dat./loc.)|f loc
            їхній|det|їхній|their|m
            який|det|який|which / what (m.)|rel m
            яка|det|який|which / what (f.)|rel f
            яке|det|який|which / what (n.)|rel n
            які|det|який|which / who (pl.)|rel pl
            якого|det|який|which (gen./acc.)|rel gen
            якій|det|який|which (f. dat./loc.)|rel loc
            яких|det|який|which (pl. gen./loc.)|rel pl
            тому|adv|тому|therefore / ago|
            більш|adv|більш|more (comp.)|cmp
            найбільш|adv|найбільш|most (sup.)|sup
            у|prep|у|in / at / by|
            в|prep|в|in / at / into|
            з|prep|з|with / from|
            із|prep|з|with / from|
            зі|prep|з|with / from|
            на|prep|на|on / at / to|
            до|prep|до|to / until|
            від|prep|від|from|
            про|prep|про|about|
            за|prep|за|for / behind|
            по|prep|по|along / by|
            без|prep|без|without|
            для|prep|для|for|
            біля|prep|біля|near / by|
            після|prep|після|after|
            через|prep|через|through / because of / in [time]|
            треба|adv|треба|need to / must|modal
            можна|adv|можна|may / possible|modal
            варто|adv|варто|worth ~ing|modal
            дуже|adv|дуже|very / very much|
            вже|adv|вже|already|
            ще|adv|ще|still / yet / more|
            тут|adv|тут|here|
            там|adv|там|there|
            зараз|adv|зараз|right now|
            сьогодні|adv|сьогодні|today|
            завтра|adv|завтра|tomorrow|
            вчора|adv|вчора|yesterday|
            """
        ).map { ($0[0], ClosedUkSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0.count > 4 ? $0[4] : "")) }
    )

    static let caseSuffixesUk: [(suffix: String, cardId: String, label: String)] = [
        ("ого", "uk:case:GEN", "gen/acc m/n"),
        ("ому", "uk:case:DAT", "dat/loc m/n"),
        ("ими", "uk:case:INS", "ins pl"),
        ("іми", "uk:case:INS", "ins pl"),
        ("ою", "uk:case:INS", "ins f"),
        ("ею", "uk:case:INS", "ins f"),
        ("єю", "uk:case:INS", "ins f"),
        ("ої", "uk:case:GEN", "gen f"),
        ("ій", "uk:case:LOC", "dat/loc f"),
        ("их", "uk:case:GEN", "gen/loc pl"),
        ("іх", "uk:case:GEN", "gen/loc pl"),
        ("им", "uk:case:INS", "ins/dat"),
        ("ові", "uk:case:DAT", "dat m"),
        ("еві", "uk:case:DAT", "dat m")
    ]

    static let verbFallbackUk: [[String]] = V2GrammarPackHelper.parseTableRows(
        """
        ує|увати|uk:tense:PRS|3s pres
        ює|ювати|uk:tense:PRS|3s pres
        ують|увати|uk:tense:PRS|3p pres
        юють|ювати|uk:tense:PRS|3p pres
        ає|ати|uk:tense:PRS|3s pres
        яє|яти|uk:tense:PRS|3s pres
        ають|ати|uk:tense:PRS|3p pres
        яють|яти|uk:tense:PRS|3p pres
        ав|ати|uk:tense:PST|m past
        ала|ати|uk:tense:PST|f past
        али|ати|uk:tense:PST|pl past
        """
    )

    static let nounFallbackUk: [(suffix: String, reps: [String], cardId: String, label: String)] = [
        ("і", ["а", "я", "о", ""], "uk:case:LOC", "loc/nom.pl"),
        ("и", ["а", ""], "uk:case:GEN", "gen.sg/nom.pl"),
        ("у", ["а", ""], "uk:case:ACC", "acc/gen/dat"),
        ("ю", ["я", ""], "uk:case:ACC", "acc/gen/dat")
    ]

    private static let caseTags: [(String, String)] = [
        ("NOM", "NOM"), ("GEN", "GEN"), ("DAT", "DAT"), ("ACC", "ACC"),
        ("INS", "INS"), ("ESS", "LOC"), ("VOC", "VOC")
    ]

    /// Strip combining acute/grave stress marks on Unicode scalars (never `replacingOccurrences`!).
    static func foldUk(_ s: String) -> String {
        var view = String.UnicodeScalarView()
        for sc in s.unicodeScalars {
            if sc.value == 0x0301 || sc.value == 0x0300 { continue }
            if sc.value == 0x2019 || sc.value == 0x02BC || sc.value == 0x2018 || sc.value == 0x0060 {
                view.append("'")
            } else {
                view.append(sc)
            }
        }
        return String(view).lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func translitUk(_ s: String) -> String {
        var view = String.UnicodeScalarView()
        for sc in s.unicodeScalars {
            if sc.value == 0x0301 { continue }
            if sc.value == 0x2019 || sc.value == 0x02BC || sc.value == 0x2018 {
                view.append("'")
            } else {
                view.append(sc)
            }
        }
        let chars = Array(String(view))
        var out = ""
        out.reserveCapacity(chars.count + 8)
        for i in chars.indices {
            let ch = chars[i]
            let lowStr = String(ch).lowercased()
            let low = lowStr.first ?? ch
            let prevLow = i > 0 ? (String(chars[i - 1]).lowercased().first ?? chars[i - 1]) : " "
            let atGlide = i == 0 || glidePrev.contains(prevLow)
            let piece: String
            switch low {
            case "є": piece = atGlide ? "ye" : "ie"
            case "ї": piece = atGlide ? "yi" : "i"
            case "ю": piece = atGlide ? "yu" : "iu"
            case "я": piece = atGlide ? "ya" : "ia"
            case "'": piece = "'"
            default: piece = ukLatBase[low] ?? String(ch)
            }
            if ch.isUppercase && !piece.isEmpty {
                out.append(V2GrammarPackHelper.capitalizeFirst(piece))
            } else {
                out.append(piece)
            }
        }
        return out
    }

    static func humanUkFeats(_ feats: String, aspect: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("IMPERS") {
            cards.append("uk:form:NO_TO")
            f["form"] = "no_to"
            if !aspect.isEmpty { f["asp"] = aspect }
            return FeatsResult(features: f, cardIds: cards, label: "impers. -но/-то")
        }
        if parts.contains("NFIN") {
            cards.append("uk:form:NFIN")
            if aspect == "pfv" { cards.append("uk:asp:PFV") } else if aspect == "impf" { cards.append("uk:asp:IPFV") }
            f["form"] = "inf"
            if !aspect.isEmpty { f["asp"] = aspect }
            return FeatsResult(
                features: f, cardIds: cards, label: "inf. \(aspect)".trimmingCharacters(in: .whitespaces))
        }
        for (tag, cidS) in caseTags where parts.contains(tag) {
            f["case"] = cidS.lowercased()
            cards.append("uk:case:\(cidS)")
            break
        }
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("uk:mood:IMP")
        }
        applyTenseAndAspect(parts: parts, aspect: aspect, f: &f, cards: &cards)
        applyPersonNumberGender(parts: parts, f: &f)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [f["case"] ?? "", f["gen"] ?? "", perNum, f["tense"] ?? "", f["mood"] ?? "", f["asp"] ?? ""]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyTenseAndAspect(
        parts: Set<String>, aspect: String, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("uk:tense:PST")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("uk:tense:FUT")
        } else if parts.contains("PRS") {
            if aspect == "pfv" {
                f["tense"] = "fut"
                cards.append("uk:tense:FUT")
            } else {
                f["tense"] = "pres"
                cards.append("uk:tense:PRS")
            }
        }
        if aspect == "pfv" {
            f["asp"] = "pfv"
            if !cards.contains("uk:asp:PFV") { cards.append("uk:asp:PFV") }
        } else if aspect == "impf" {
            f["asp"] = "impf"
            if !cards.contains("uk:asp:IPFV") { cards.append("uk:asp:IPFV") }
        }
    }

    private static func applyPersonNumberGender(parts: Set<String>, f: inout [String: String]) {
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("MASC") {
            f["gen"] = "m"
        } else if parts.contains("FEM") {
            f["gen"] = "f"
        } else if parts.contains("NEUT") {
            f["gen"] = "n"
        }
    }

    static func detectConstructions(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        if let vocT = wToks.first(where: { $0.primary?.features["case"] == "voc" }) {
            out.append(
                ClauseBracket(
                    type: "vocative_address", shortLabel: "кличний",
                    label: "Ukrainian Vocative (\(vocT.raw))", surface: vocT.raw,
                    explanation:
                        "“\(vocT.raw)” inflects into Ukrainian’s mandatory Vocative case (кличний відмінок) for direct address."
                )
            )
        }
        if let sfT = wToks.first(where: { $0.primary?.features["synthetic_future"] == "yes" }) {
            out.append(
                ClauseBracket(
                    type: "synthetic_future", shortLabel: "-тиму",
                    label: "Synthetic imperfective future (\(sfT.raw))", surface: sfT.raw,
                    explanation:
                        "One-word Ukrainian synthetic imperfective future built directly on the -ти infinitive."
                )
            )
        }
        if let ntT = wToks.first(where: { $0.primary?.features["form"] == "no_to" }) {
            out.append(
                ClauseBracket(
                    type: "impersonal_no_to", shortLabel: "-но/-то",
                    label: "Impersonal passive result (\(ntT.raw))", surface: ntT.raw,
                    explanation:
                        "Invariant -но/-то passive predicate “\(ntT.raw)” reports an accomplished result while governing direct Accusative objects."
                )
            )
        }
        detectExistenceAndPrep(wToks, out: &out)
        return out
    }

    private static func detectExistenceAndPrep(_ wToks: [UniversalToken], out: inout [ClauseBracket]) {
        if let nemIdx = wToks.firstIndex(where: {
            let f = foldUk($0.raw)
            return f == "немає" || f == "нема"
        }) {
            let lo = min(nemIdx + 1, wToks.count)
            let hi = min(nemIdx + 4, wToks.count)
            let genT = wToks[lo..<hi].first { $0.primary?.features["case"] == "gen" }
            let nemRaw = wToks[nemIdx].raw
            out.append(
                ClauseBracket(
                    type: "nemaye_genitive", shortLabel: "немає+Gen",
                    label: "Negated existence (\(nemRaw)\(genT.map { " \($0.raw)" } ?? ""))",
                    surface: genT.map { "\(nemRaw) \($0.raw)" } ?? nemRaw,
                    explanation: "Ukrainian немає / нема always puts the absent item into the Genitive case."
                )
            )
        } else if wToks.contains(where: { foldUk($0.raw) == "є" }) {
            out.append(
                ClauseBracket(
                    type: "existential_ye", shortLabel: "є",
                    label: "Explicit existential / possession є", surface: "є",
                    explanation:
                        "Ukrainian retains explicit present-tense є to assert existence or possession (У мене є…)."
                )
            )
        }
        guard wToks.count >= 2 else { return }
        for i in 0..<(wToks.count - 1) {
            guard let gov = prepCasesUk[foldUk(wToks[i].raw)] else { continue }
            out.append(
                ClauseBracket(
                    type: "prep_case", shortLabel: "+\(String(gov.prefix(4)))",
                    label: "Preposition \(wToks[i].raw) + \(gov)",
                    surface: "\(wToks[i].raw) \(wToks[i + 1].raw)",
                    explanation: "“\(wToks[i].raw)” governs \(gov)."
                )
            )
            break
        }
    }
}
