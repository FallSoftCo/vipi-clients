import Foundation

/// Static Gujarati (`gu`, ગુજરાતી) normalization, deterministic IAST romanization, 3-gender
/// (`-ઓ/-ઈ/-ઉં`), ergative `-એ`, attached postposition tables, UniMorph feature decoder, and
/// construction detectors.
enum GuGrammarRules {
    struct FusedPronSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let stemDisp: String
        let postpDisp: String
        let postpGloss: String
        let subpos: String
        let gen: String
        let card1: String
        let card2: String
    }

    struct IrregVerbSpec: Sendable {
        let lemma: String
        let pos: String
        let gloss: String
        let subpos: String
        let features: [String: String]
        let cardId: String
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
        let cardId: String
    }

    struct AttachedCaseRule: Sendable {
        let suffix: String
        let gloss: String
        let caseTag: String
        let cardId: String
    }

    struct VerbEndingRule: Sendable {
        let suffix: String
        let label: String
        let features: [String: String]
        let cardId: String
    }

    struct AdjEndingRule: Sendable {
        let suffix: String
        let minStemScalars: Int
        let label: String
        let features: [String: String]
    }

    struct FeatResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let viramaGu: UnicodeScalar = "\u{0ACD}"
    static let nuktaGu: UnicodeScalar = "\u{0ABC}"

    static let tokenRegexGu = try! NSRegularExpression(
        pattern:
            #"[\u0A80-\u0AFF]++|[0-9૦-૯]++(?:[.,][0-9૦-૯]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegexGu = try! NSRegularExpression(pattern: #"^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++$"#)
    static let numRegexGu = try! NSRegularExpression(pattern: #"^[0-9૦-૯]++(?:[.,][0-9૦-૯]++)*+$"#)
    static let guCharRegex = try! NSRegularExpression(pattern: #"[\u0A80-\u0AFF]"#)
    private static let homorgNasalRegexGu = try! NSRegularExpression(
        pattern: #"ઙ્(?=[ક-ઘ])|ઞ્(?=[ચ-ઝ])|ણ્(?=[ટ-ઢ])|ન્(?=[ત-ધસ])|મ્(?=[પ-ભ])"#
    )
    private static let finalShortIRegexGu = try! NSRegularExpression(pattern: #"ઇ(?![\p{L}\p{N}_])"#)
    private static let vowelEndedKinds: Set<String> = ["ca", "cv", "v"]
    private static let personTags = ["1", "2", "3"]
    private static let auxChainLemmas: Set<String> = ["છે", "નથી", "હતું"]

    private static let indepV: [UnicodeScalar: String] = [
        "અ": "a", "આ": "ā", "ઇ": "i", "ઈ": "ī", "ઉ": "u", "ઊ": "ū",
        "ઋ": "ṛ", "એ": "e", "ઐ": "ai", "ઓ": "o", "ઔ": "au", "ઍ": "ê", "ઑ": "ô"
    ]
    private static let matraV: [UnicodeScalar: String] = [
        "ા": "ā", "િ": "i", "ી": "ī", "ુ": "u", "ૂ": "ū",
        "ૃ": "ṛ", "ે": "e", "ૈ": "ai", "ો": "o", "ૌ": "au", "ૅ": "ê", "ૉ": "ô"
    ]
    private static let cons: [UnicodeScalar: String] = [
        "ક": "k", "ખ": "kh", "ગ": "g", "ઘ": "gh", "ઙ": "ṅ",
        "ચ": "c", "છ": "ch", "જ": "j", "ઝ": "jh", "ઞ": "ñ",
        "ટ": "ṭ", "ઠ": "ṭh", "ડ": "ḍ", "ઢ": "ḍh", "ણ": "ṇ",
        "ત": "t", "થ": "th", "દ": "d", "ધ": "dh", "ન": "n",
        "પ": "p", "ફ": "ph", "બ": "b", "ભ": "bh", "મ": "m",
        "ય": "y", "ર": "r", "લ": "l", "વ": "v",
        "શ": "ś", "ષ": "ṣ", "સ": "s", "હ": "h", "ળ": "ḷ"
    ]

    static func translateGujaratiDigits(_ raw: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(raw.unicodeScalars.count)
        for sc in raw.unicodeScalars {
            if sc.value >= 0x0AE6 && sc.value <= 0x0AEF {
                out.append(UnicodeScalar(0x30 + (sc.value - 0x0AE6))!)
            } else {
                out.append(sc)
            }
        }
        return String(out)
    }

    static func normGu(_ text: String) -> String {
        let nfc = text.trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
        var out = String.UnicodeScalarView()
        out.reserveCapacity(nfc.unicodeScalars.count)
        for sc in nfc.unicodeScalars where sc != "\u{200D}" && sc != "\u{200C}" {
            out.append(sc)
        }
        return String(out)
    }

    static func foldGu(_ text: String) -> String {
        let normed = normGu(text)
        var nasalFolded = String.UnicodeScalarView()
        nasalFolded.reserveCapacity(normed.unicodeScalars.count)
        for sc in normed.unicodeScalars {
            nasalFolded.append(sc == "\u{0A81}" ? "\u{0A82}" : sc)
        }
        let t1 = V2GrammarPackHelper.replaceAll(String(nasalFolded), regex: homorgNasalRegexGu, with: "ં")
        let t2 = V2GrammarPackHelper.replaceAll(t1, regex: finalShortIRegexGu, with: "ઈ")
        return V2GrammarPackHelper.collapseWhitespace(t2)
    }

    static func romanizeGu(_ word: String) -> String {
        let s = Array(normGu(word).unicodeScalars)
        guard !s.isEmpty else { return "" }
        return renderSchwaDeletedIast(tokenizeGujarati(s))
    }

    private static func tokenizeGujarati(_ s: [Unicode.Scalar]) -> [(kind: String, val: String)] {
        var tokens: [(kind: String, val: String)] = []
        tokens.reserveCapacity(s.count)
        var i = 0
        let n = s.count
        while i < n {
            let ch = s[i]
            if let cRom = cons[ch] {
                if i + 1 < n && s[i + 1] == nuktaGu { i += 1 }
                if i + 1 < n && s[i + 1] == viramaGu {
                    tokens.append(("c_bare", cRom))
                    i += 2
                } else if i + 1 < n, let mv = matraV[s[i + 1]] {
                    tokens.append(("cv", cRom + mv))
                    i += 2
                } else {
                    tokens.append(("ca", cRom))
                    i += 1
                }
            } else if let iv = indepV[ch] {
                tokens.append(("v", iv))
                i += 1
            } else if ch == "\u{0A82}" || ch == "\u{0A81}" {
                tokens.append(("nas", "ṁ"))
                i += 1
            } else if ch == "\u{0A83}" {
                tokens.append(("vis", "ḥ"))
                i += 1
            } else if ch.value >= 0x0AE6 && ch.value <= 0x0AEF {
                tokens.append(("d", String(UnicodeScalar(0x30 + (ch.value - 0x0AE6))!)))
                i += 1
            } else if ch.value >= 0x30 && ch.value <= 0x39 {
                tokens.append(("d", String(ch)))
                i += 1
            } else {
                i += 1
            }
        }
        return tokens
    }

    private static func renderSchwaDeletedIast(_ tokens: [(kind: String, val: String)]) -> String {
        var out = ""
        let m = tokens.count
        for (idx, tok) in tokens.enumerated() {
            if tok.kind != "ca" {
                out.append(tok.val)
                continue
            }
            let isLast = idx == m - 1
            let prevCluster = idx > 0 && tokens[idx - 1].kind == "c_bare"
            let deleteMedial =
                idx >= 1 && idx < m - 1
                && vowelEndedKinds.contains(tokens[idx - 1].kind)
                && tokens[idx + 1].kind == "cv"
                && !prevCluster
            if (isLast && idx > 0 && !prevCluster) || deleteMedial {
                out.append(tok.val)
            } else {
                out.append(tok.val)
                out.append("a")
            }
        }
        return out
    }

    static func humanGuFeats(_ feats: String) -> FeatResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("ERG") || parts.contains("INS") {
            f["case"] = "erg"
            cards.append("gu:case:ergative_e")
        } else if parts.contains("LOC") {
            f["case"] = "loc"
            cards.append("gu:postp:attached")
        } else if parts.contains("DAT") || parts.contains("ACC") {
            f["case"] = "dat"
            cards.append("gu:postp:attached")
        } else if parts.contains("OBL") || parts.contains("OBL+VOC") {
            f["case"] = "obl"
            cards.append("gu:postp:attached")
        }
        if parts.contains("NEUT") {
            f["gen"] = "n"
            cards.append("gu:gender:three")
        } else if parts.contains("FEM") {
            f["gen"] = "f"
            cards.append("gu:gender:three")
        } else if parts.contains("MASC") {
            f["gen"] = "m"
            cards.append("gu:gender:three")
        }
        if parts.contains("PL") { f["num"] = "pl" } else if parts.contains("SG") { f["num"] = "sg" }
        if parts.contains("PST") {
            f["aspect"] = "pfv"
            cards.append("gu:aspect:pfv")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("gu:tense:fut")
        }
        for p in personTags where parts.contains(p) { f["per"] = p }
        let tam = f["aspect"] ?? f["tense"] ?? ""
        let lbl = [f["gen"] ?? "", f["num"] ?? "", f["case"] ?? "", tam]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatResult(features: f, cardIds: cards, label: lbl)
    }

    static let fusedPronGu: [String: FusedPronSpec] = {
        let raw = """
            મેં|pron|હું|I (ergative)|હું|એ|erg.|1sg erg||gu:case:ergative_e|gu:pron:inclusive
            મને|pron|હું|to me / me|મ|ને|dat/acc|1sg dat||gu:postp:attached|gu:pron:inclusive
            મારે|pron|હું|I (have to / need)|માર|એ|obl. dat|1sg compul||gu:verb:modal|gu:case:ergative_e
            મારાથી|pron|હું|by / from me|મારા|થી|abl/inst|1sg abl||gu:postp:attached|gu:voice:passive
            મારો|pron|હું|my (masc. sg.)|માર|નો|poss. m.sg|1sg poss m|m|gu:gender:three|gu:postp:no_ni_nu
            મારી|pron|હું|my (fem.)|માર|ની|poss. f.|1sg poss f|f|gu:gender:three|gu:postp:no_ni_nu
            મારું|pron|હું|my (neut. sg.)|માર|નું|poss. n.sg|1sg poss n|n|gu:gender:three|gu:postp:no_ni_nu
            મારા|pron|હું|my (masc. pl. / obl.)|માર|ના|poss. m.obl|1sg poss obl|m|gu:postp:no_ni_nu|gu:postp:attached
            મારાં|pron|હું|my (neut. pl.)|માર|નાં|poss. n.pl|1sg poss n.pl|n|gu:gender:three|gu:postp:no_ni_nu
            તેં|pron|તું|you (તું, ergative)|તું|એ|erg.|2sg erg||gu:case:ergative_e|gu:polite:tame_tu
            તને|pron|તું|to you (intimate)|ત|ને|dat/acc|2sg dat||gu:postp:attached|gu:polite:tame_tu
            તારો|pron|તું|your (તું, m.sg)|તાર|નો|poss. m.sg|2sg poss m|m|gu:gender:three|gu:postp:no_ni_nu
            તારી|pron|તું|your (તું, f.)|તાર|ની|poss. f.|2sg poss f|f|gu:gender:three|gu:postp:no_ni_nu
            તારું|pron|તું|your (તું, n.sg)|તાર|નું|poss. n.sg|2sg poss n|n|gu:gender:three|gu:postp:no_ni_nu
            તારા|pron|તું|your (તું, obl./m.pl)|તાર|ના|poss. obl|2sg poss obl||gu:postp:no_ni_nu|gu:polite:tame_tu
            તમને|pron|તમે|to you (polite/pl.)|તમ|ને|dat/acc|2pl/hon dat||gu:polite:tame_tu|gu:postp:attached
            તમારે|pron|તમે|you (have to / polite)|તમાર|એ|compul|2pl/hon compul||gu:verb:modal|gu:polite:tame_tu
            તમારાથી|pron|તમે|by / from you (polite)|તમારા|થી|abl/inst|hon abl||gu:postp:attached|gu:polite:tame_tu
            તમારો|pron|તમે|your (polite, m.sg)|તમાર|નો|poss. m.sg|hon poss m|m|gu:polite:tame_tu|gu:postp:no_ni_nu
            તમારી|pron|તમે|your (polite, f.)|તમાર|ની|poss. f.|hon poss f|f|gu:polite:tame_tu|gu:postp:no_ni_nu
            તમારું|pron|તમે|your (polite, n.sg)|તમાર|નું|poss. n.sg|hon poss n|n|gu:polite:tame_tu|gu:postp:no_ni_nu
            તમારા|pron|તમે|your (polite, obl./m.pl)|તમાર|ના|poss. obl|hon poss obl||gu:polite:tame_tu|gu:postp:no_ni_nu
            તમારાં|pron|તમે|your (polite, n.pl)|તમાર|નાં|poss. n.pl|hon poss n.pl|n|gu:gender:three|gu:postp:no_ni_nu
            આપણને|pron|આપણે|to us (inclusive!)|આપણ|ને|dat/acc|1pl.incl dat||gu:pron:inclusive|gu:postp:attached
            આપણો|pron|આપણે|our (inclusive, m.sg)|આપણ|નો|poss. m.sg|1pl.incl m|m|gu:pron:inclusive|gu:gender:three
            આપણી|pron|આપણે|our (inclusive, f.)|આપણ|ની|poss. f.|1pl.incl f|f|gu:pron:inclusive|gu:gender:three
            આપણું|pron|આપણે|our (inclusive, n.sg)|આપણ|નું|poss. n.sg|1pl.incl n|n|gu:pron:inclusive|gu:gender:three
            આપણા|pron|આપણે|our (inclusive, obl./m.pl)|આપણ|ના|poss. obl|1pl.incl obl||gu:pron:inclusive|gu:postp:no_ni_nu
            અમને|pron|અમે|to us (exclusive)|અમ|ને|dat/acc|1pl.excl dat||gu:pron:inclusive|gu:postp:attached
            અમારે|pron|અમે|we (excl. have to)|અમાર|એ|compul|1pl.excl compul||gu:verb:modal|gu:pron:inclusive
            અમારો|pron|અમે|our (exclusive, m.sg)|અમાર|નો|poss. m.sg|1pl.excl m|m|gu:pron:inclusive|gu:gender:three
            અમારી|pron|અમે|our (exclusive, f.)|અમાર|ની|poss. f.|1pl.excl f|f|gu:pron:inclusive|gu:gender:three
            અમારું|pron|અમે|our (exclusive, n.sg)|અમાર|નું|poss. n.sg|1pl.excl n|n|gu:pron:inclusive|gu:gender:three
            અમારા|pron|અમે|our (exclusive, obl.)|અમાર|ના|poss. obl|1pl.excl obl||gu:pron:inclusive|gu:postp:no_ni_nu
            તેણે|pron|તે|he / she (ergative)|તે|ણે|erg.|3sg erg||gu:case:ergative_e|gu:pron:inclusive
            એણે|pron|એ|he / she (ergative)|એ|ણે|erg.|3sg erg||gu:case:ergative_e|gu:pron:inclusive
            તેમણે|pron|તે|they / he-she (hon. erg.)|તેમ|ણે|pl. erg.|3pl/hon erg||gu:case:ergative_e|gu:polite:tame_tu
            એમણે|pron|એ|they / he-she (hon. erg.)|એમ|ણે|pl. erg.|3pl/hon erg||gu:case:ergative_e|gu:polite:tame_tu
            તેને|pron|તે|to him / her / it|તે|ને|dat/acc|3sg dat||gu:postp:attached|gu:pron:inclusive
            એને|pron|એ|to him / her / it|એ|ને|dat/acc|3sg dat||gu:postp:attached|gu:pron:inclusive
            તેમને|pron|તે|to them (or hon.)|તેમ|ને|dat/acc|3pl/hon dat||gu:postp:attached|gu:polite:tame_tu
            એમને|pron|એ|to them (or hon.)|એમ|ને|dat/acc|3pl/hon dat||gu:postp:attached|gu:polite:tame_tu
            તેનો|pron|તે|his / her / its (m.sg)|તે|નો|poss. m.sg|3sg poss m|m|gu:postp:no_ni_nu|gu:gender:three
            તેની|pron|તે|his / her / its (f.)|તે|ની|poss. f.|3sg poss f|f|gu:postp:no_ni_nu|gu:gender:three
            તેનું|pron|તે|his / her / its (n.sg)|તે|નું|poss. n.sg|3sg poss n|n|gu:postp:no_ni_nu|gu:gender:three
            તેના|pron|તે|his / her / its (obl.)|તે|ના|poss. obl|3sg poss obl||gu:postp:no_ni_nu|gu:postp:attached
            તેમનો|pron|તે|their (m.sg)|તેમ|નો|poss. m.sg|3pl poss m|m|gu:postp:no_ni_nu|gu:gender:three
            તેમની|pron|તે|their (f.)|તેમ|ની|poss. f.|3pl poss f|f|gu:postp:no_ni_nu|gu:gender:three
            તેમનું|pron|તે|their (n.sg)|તેમ|નું|poss. n.sg|3pl poss n|n|gu:postp:no_ni_nu|gu:gender:three
            કોણે|pron|કોણ|who? (ergative)|કોણ|એ|erg.|q erg||gu:case:ergative_e|gu:part:question
            કોને|pron|કોણ|whom / to whom?|કો|ને|dat/acc|q dat||gu:postp:attached|gu:part:question
            એની|pron|એ|his / her / its (f.)|એ|ની|poss. f.|3sg poss f|f|gu:postp:no_ni_nu|gu:gender:three
            એનો|pron|એ|his / her / its (m.sg)|એ|નો|poss. m.sg|3sg poss m|m|gu:postp:no_ni_nu|gu:gender:three
            એનું|pron|એ|his / her / its (n.sg)|એ|નું|poss. n.sg|3sg poss n|n|gu:postp:no_ni_nu|gu:gender:three
            એના|pron|એ|his / her / its (obl.)|એ|ના|poss. obl|3sg poss obl||gu:postp:no_ni_nu|gu:postp:attached
            જેમાં|pron|જે|in which (rel. loc.)|જે|માં|in|rel loc||gu:postp:attached|gu:conj:core
            કોનો|pron|કોણ|whose? (m.sg)|કો|નો|poss. m.sg|q poss m|m|gu:postp:no_ni_nu|gu:part:question
            """
        var out: [String: FusedPronSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 11 {
            out[c[0]] = FusedPronSpec(
                pos: c[1], lemma: c[2], gloss: c[3], stemDisp: c[4], postpDisp: c[5],
                postpGloss: c[6], subpos: c[7], gen: c[8], card1: c[9], card2: c[10]
            )
        }
        return out
    }()

    static let irregVerbsGu: [String: IrregVerbSpec] = {
        let raw = """
            છું|છે|aux|am|1sg pres|per=1,num=sg,tense=pres|gu:verb:aux_chu_hatu
            છે|છે|aux|is / are|2sg/3 pres|tense=pres|gu:verb:aux_chu_hatu
            છીએ|છે|aux|are (1pl)|1pl pres|per=1,num=pl,tense=pres|gu:verb:aux_chu_hatu
            છો|છે|aux|are (તમે)|2pl/hon pres|per=2,num=pl,polite=tame,tense=pres|gu:polite:tame_tu
            નથી|નથી|aux|is/am/are not|pres neg|neg=yes,tense=pres|gu:part:neg
            હતો|હતું|aux|was (masc. sg.)|m.sg past|gen=m,num=sg,tense=past|gu:verb:aux_chu_hatu
            હતી|હતું|aux|was (fem.)|f. past|gen=f,tense=past|gu:verb:aux_chu_hatu
            હતું|હતું|aux|was (neut. sg.)|n.sg past|gen=n,num=sg,tense=past|gu:verb:aux_chu_hatu
            હતા|હતું|aux|were (masc. pl. / hon)|m.pl past|gen=m,num=pl,tense=past|gu:verb:aux_chu_hatu
            હતાં|હતું|aux|were (neut. pl.)|n.pl past|gen=n,num=pl,tense=past|gu:verb:aux_chu_hatu
            હશે|હોવું|aux|will be / might be|3 fut|tense=fut|gu:tense:fut
            હોય|હોવું|aux|is (habitual / subj.)|subj/hab|mood=subj|gu:mood:subj
            જોઈએ|જોઈએ|aux|need / should|modal|modal=should|gu:verb:modal
            રહ્યો|રહેવું|aux|progressive ~ing (m.sg)|m.sg prog|gen=m,aspect=prog|gu:aspect:prog_hab
            રહી|રહેવું|aux|progressive ~ing (f.)|f. prog|gen=f,aspect=prog|gu:aspect:prog_hab
            રહ્યું|રહેવું|aux|progressive ~ing (n.sg)|n.sg prog|gen=n,aspect=prog|gu:aspect:prog_hab
            રહ્યા|રહેવું|aux|progressive ~ing (m.pl)|m.pl prog|gen=m,num=pl,aspect=prog|gu:aspect:prog_hab
            શકું|શકવું|aux|can (1sg)|1sg modal|per=1,modal=can|gu:verb:modal
            શકે|શકવું|aux|can (3rd)|3 modal|modal=can|gu:verb:modal
            શકો|શકવું|aux|can (તમે)|2pl modal|per=2,polite=tame,modal=can|gu:verb:modal
            કર્યો|કરવું|verb|did / made (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            કરી|કરવું|verb|did (f.) / having done|f. pfv / conv|gen=f,aspect=pfv|gu:aspect:pfv
            કર્યું|કરવું|verb|did / made (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            કર્યા|કરવું|verb|did (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            કરીશ|કરવું|verb|will do (1sg)|1sg fut|per=1,tense=fut|gu:tense:fut
            કરશે|કરવું|verb|will do (2sg/3)|3 fut|tense=fut|gu:tense:fut
            કરીશું|કરવું|verb|will do (1pl)|1pl fut|per=1,num=pl,tense=fut|gu:tense:fut
            કરો|કરવું|verb|do! (તમે)|2pl pres/imp|per=2,polite=tame|gu:polite:tame_tu
            કરાય|કરવું|verb|is done / can be done|passive/abil|voice=pass|gu:voice:passive
            ગયો|જવું|verb|went (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            ગઈ|જવું|verb|went (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            ગયું|જવું|verb|went (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            ગયા|જવું|verb|went (m.pl/hon)|m.pl pfv|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            જઈએ|જવું|verb|let’s go! / go (1pl)|1pl pres/hort|per=1,num=pl,mood=subj|gu:mood:subj
            જઈશ|જવું|verb|will go (1sg)|1sg fut|per=1,tense=fut|gu:tense:fut
            જશે|જવું|verb|will go (3rd)|3 fut|tense=fut|gu:tense:fut
            જાઓ|જવું|verb|please go (તમે)|2pl imp|polite=tame,mood=imp|gu:polite:tame_tu
            આવ્યો|આવવું|verb|came (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            આવી|આવવું|verb|came (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            આવ્યું|આવવું|verb|came (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            આવ્યા|આવવું|verb|came (m.pl/hon)|m.pl pfv|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            આવો|આવવું|verb|welcome! / please come|2pl imp|polite=tame,mood=imp|gu:polite:tame_tu
            આવજો|આવવું|verb|goodbye! (‘please come again’)|polite fut imp|polite=tame,mood=imp|gu:polite:chat
            આવીશ|આવવું|verb|will come (1sg)|1sg fut|per=1,tense=fut|gu:tense:fut
            આવશે|આવવું|verb|will come (3rd)|3 fut|tense=fut|gu:tense:fut
            લીધો|લેવું|verb|took (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            લીધી|લેવું|verb|took (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            લીધું|લેવું|verb|took (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            દીધું|દેવું|verb|gave (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            પીધી|પીવું|verb|drank (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            જોયો|જોવું|verb|saw (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            જોઈ|જોવું|verb|saw (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            જોયું|જોવું|verb|saw (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            કહ્યું|કહેવું|verb|said / told (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            બોલાય|બોલવું|verb|is spoken / can be spoken|passive/abil|voice=pass|gu:voice:passive
            રહો|રહેવું|verb|live / stay (તમે)|2pl pres/imp|per=2,polite=tame|gu:polite:tame_tu
            રહું|રહેવું|verb|live / stay (1sg)|1sg pres|per=1,num=sg|gu:aspect:prog_hab
            રહે|રહેવું|verb|lives / stays (3rd)|3 pres|per=3|gu:aspect:prog_hab
            થયો|થવું|verb|happened / became (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            થઈ|થવું|verb|happened / became (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            થયું|થવું|verb|happened / became (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            થયા|થવું|verb|happened / became (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            દીધા|દેવું|verb|gave (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            """
        var out: [String: IrregVerbSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 7 {
            out[c[0]] = IrregVerbSpec(
                lemma: c[1], pos: c[2], gloss: c[3], subpos: c[4],
                features: V2GrammarPackHelper.parseFeatMap(c[5]), cardId: c[6]
            )
        }
        return out
    }()

    static let closedGu: [String: ClosedSpec] = {
        let raw = """
            હું|pron|હું|I|1sg|gu:pron:inclusive
            તું|pron|તું|you (intimate)|2sg tu|gu:polite:tame_tu
            તમે|pron|તમે|you (polite / plural)|2pl/hon|gu:polite:tame_tu
            આપ|pron|આપ|you (formal honorific)|formal hon|gu:polite:tame_tu
            આપણે|pron|આપણે|we (inclusive: you & I!)|1pl.incl|gu:pron:inclusive
            અમે|pron|અમે|we (exclusive: not you)|1pl.excl|gu:pron:inclusive
            તે|pron|તે|he / she / it / that|3sg dist|gu:pron:inclusive
            એ|pron|એ|he / she / that|3sg|gu:pron:inclusive
            તેઓ|pron|તે|they|3pl|gu:pron:inclusive
            આ|det|આ|this / these|prox det|gu:pron:inclusive
            પેલું|det|પેલું|that over there (n.sg)|dist n.sg|gu:gender:three
            પોતાનો|pron|પોતાનું|one’s own (m.sg)|refl m|gu:pron:inclusive
            પોતાની|pron|પોતાનું|one’s own (f.)|refl f|gu:pron:inclusive
            પોતાનું|pron|પોતાનું|one’s own (n.sg)|refl n|gu:pron:inclusive
            શું|pron|શું|what? · yes/no Q?|q|gu:part:question
            કોણ|pron|કોણ|who?|q|gu:part:question
            ક્યાં|adv|ક્યાં|where?|q|gu:part:question
            ક્યારે|adv|ક્યારે|when?|q|gu:part:question
            કેમ|adv|કેમ|how? · why?|q|gu:polite:chat
            કેવી|adj|કેવું|how / what kind? (f.)|q f|gu:gender:three
            કેવું|adj|કેવું|how / what kind? (n.sg)|q n|gu:gender:three
            કંઈ|pron|કંઈ|anything / something|indef|gu:part:neg
            કશું|pron|કશું|anything (at all)|indef|gu:part:neg
            બધું|pron|બધું|everything (n.sg)|quant n|gu:gender:three
            બધા|pron|બધું|everyone / all (m.pl)|quant pl|gu:gender:three
            હા|intj|હા|yes|affirm|gu:polite:chat
            નહીં|part|નહીં|not / no|neg|gu:part:neg
            નહિ|part|નહીં|not / no|neg|gu:part:neg
            જ|part|જ|only / right / exact!|emphatic|gu:part:focus
            પણ|part|પણ|also / even (or ‘but’)|focus/conj|gu:part:focus
            તો|part|તો|as for (topic) / then|topic|gu:part:focus
            નો|prep|નો|of / ’s (masc. sg.)|poss m.sg|gu:postp:no_ni_nu
            ની|prep|ની|of / ’s (fem.)|poss f.|gu:postp:no_ni_nu
            નું|prep|નું|of / ’s (neut. sg.)|poss n.sg|gu:postp:no_ni_nu
            ના|prep|ના|of / ’s (masc. pl./obl.)|poss m.obl|gu:postp:no_ni_nu
            નાં|prep|નાં|of / ’s (neut. pl.)|poss n.pl|gu:postp:no_ni_nu
            માં|prep|માં|in / inside|loc|gu:postp:attached
            ને|prep|ને|to / animate DO|dat/acc|gu:postp:attached
            થી|prep|થી|from / by / with|abl/inst|gu:postp:attached
            માટે|prep|માટે|for|postp|gu:postp:relational
            સાથે|prep|સાથે|with / together|postp|gu:postp:relational
            પાસે|prep|પાસે|near / with (have)|postp|gu:postp:relational
            પર|prep|પર|on / at|postp|gu:postp:relational
            ઉપર|prep|ઉપર|on / above|postp|gu:postp:relational
            નીચે|prep|નીચે|under / below|postp|gu:postp:relational
            પછી|prep|પછી|after / later|postp/adv|gu:postp:relational
            પહેલાં|prep|પહેલાં|before / earlier|postp/adv|gu:postp:relational
            વગર|prep|વગર|without|postp|gu:postp:relational
            વિશે|prep|વિશે|about|postp|gu:postp:relational
            અને|conj|અને|and|coord|gu:conj:core
            પરંતુ|conj|પરંતુ|but / however|advers|gu:conj:core
            અથવા|conj|અથવા|or|coord|gu:conj:core
            કે|conj_sub|કે|that / or?|comp|gu:conj:core
            કારણ|conj_sub|કારણ|because / reason|reason|gu:conj:core
            જો|conj_sub|જો|if|cond|gu:conj:core
            જ્યારે|conj_sub|જ્યારે|when (rel.)|temp|gu:conj:core
            ત્યારે|adv|ત્યારે|then|temp|gu:pos:adv
            અત્યારે|adv|અત્યારે|right now|temp|gu:pos:adv
            હવે|adv|હવે|now / from now on|temp|gu:pos:adv
            આજે|adv|આજે|today|temp|gu:pos:adv
            કાલે|adv|કાલે|tomorrow / yesterday|temp|gu:pos:adv
            આવતીકાલે|adv|આવતીકાલે|tomorrow|temp|gu:pos:adv
            ગઈકાલે|adv|ગઈકાલે|yesterday|temp|gu:pos:adv
            અહીં|adv|અહીં|here|place|gu:pos:adv
            ત્યાં|adv|ત્યાં|there|place|gu:pos:adv
            ખૂબ|adv|ખૂબ|very / much|degree|gu:pos:adv
            બહુ|adv|બહુ|very / too much|degree|gu:pos:adv
            થોડું|adj|થોડું|a little (n.sg)|n.sg|gu:gender:three
            જલ્દી|adv|જલ્દી|quickly / soon|manner|gu:pos:adv
            ફરી|adv|ફરી|again|temp|gu:pos:adv
            સારો|adj|સારું|good (masc. sg.)|m.sg|gu:gender:three
            સારી|adj|સારું|good (fem.)|f.|gu:gender:three
            સારું|adj|સારું|good / fine / okay (n.sg)|n.sg|gu:polite:chat
            સારા|adj|સારું|good (masc. pl./obl.)|m.pl|gu:gender:three
            સારાં|adj|સારું|good (neut. pl.)|n.pl|gu:gender:three
            મોટો|adj|મોટું|big / elder (m.sg)|m.sg|gu:gender:three
            મોટી|adj|મોટું|big / elder (f.)|f.|gu:gender:three
            મોટું|adj|મોટું|big (n.sg)|n.sg|gu:gender:three
            નવો|adj|નવું|new (m.sg)|m.sg|gu:gender:three
            નવી|adj|નવું|new (f.)|f.|gu:gender:three
            નવું|adj|નવું|new (n.sg)|n.sg|gu:gender:three
            બરાબર|adj|બરાબર|alright / exact / fine|invar|gu:polite:chat
            આભાર|noun|આભાર|thank you / gratitude|m|gu:polite:chat
            મજામાં|adv|મજા|doing great! (‘in joy’)|મજા+માં|gu:polite:chat
            વાંધો|noun|વાંધો|problem / objection (m.)|m|gu:polite:chat
            ચાલો|intj|ચાલવું|let’s go! / alright!|hort|gu:polite:chat
            એક|num|એક|one / a||gu:pos:propn_num
            બે|num|બે|two||gu:pos:propn_num
            ત્રણ|num|ત્રણ|three||gu:pos:propn_num
            ચાર|num|ચાર|four||gu:pos:propn_num
            પાંચ|num|પાંચ|five||gu:pos:propn_num
            ન|part|ન|not / neither|neg|gu:part:neg
            કોઈ|pron|કોઈ|someone / anyone / any|indef|gu:pron:inclusive
            જે|pron|જે|who / which (rel.)|rel|gu:conj:core
            દ્વારા|prep|દ્વારા|by / through|postp|gu:postp:relational
            હેઠળ|prep|હેઠળ|under|postp|gu:postp:relational
            """
        var out: [String: ClosedSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 6 {
            out[c[0]] = ClosedSpec(pos: c[1], lemma: c[2], gloss: c[3], subpos: c[4], cardId: c[5])
        }
        return out
    }()

    static let attachedCaseGu: [AttachedCaseRule] = V2GrammarPackHelper.parseTableRows(
        """
        માંથી|from inside|abl|gu:postp:attached
        ઓમાં|in (plural)|loc|gu:postp:attached
        ઓને|to / DO (plural)|dat|gu:postp:attached
        ઓથી|from / by (plural)|abl|gu:postp:attached
        ઓએ|ergative (plural)|erg|gu:case:ergative_e
        માં|in / inside|loc|gu:postp:attached
        થી|from / by / with|abl|gu:postp:attached
        ને|to / animate DO|dat|gu:postp:attached
        નો|of / ’s (m.sg)|gen|gu:postp:no_ni_nu
        ની|of / ’s (f.)|gen|gu:postp:no_ni_nu
        નું|of / ’s (n.sg)|gen|gu:postp:no_ni_nu
        નાં|of / ’s (n.pl)|gen|gu:postp:no_ni_nu
        ના|of / ’s (m.pl/obl)|gen|gu:postp:no_ni_nu
        એ|ergative / locative|erg|gu:case:ergative_e
        ઓ|plural|nom|gu:pos:noun
        """
    ).compactMap { c in
        guard c.count == 4 else { return nil }
        return AttachedCaseRule(suffix: c[0], gloss: c[1], caseTag: c[2], cardId: c[3])
    }

    static let attachedCaseNonPlGu: [AttachedCaseRule] = Array(attachedCaseGu.dropLast())

    static let verbEndingsGu: [VerbEndingRule] = V2GrammarPackHelper.parseTableRows(
        """
        વામાં|passive / gerund loc. (-વામાં)|form=ger,case=loc|gu:voice:passive
        વાથી|causal gerund (-વાથી)|form=ger,case=inst|gu:form:nonfin
        વાનું|prospective n.sg (-વાનું)|gen=n,form=ger|gu:form:nonfin
        વાનો|prospective m.sg (-વાનો)|gen=m,form=ger|gu:form:nonfin
        વાની|prospective f. (-વાની)|gen=f,form=ger|gu:form:nonfin
        ેલો|m.sg perf. ptcp. (-એલો)|gen=m,aspect=perf|gu:aspect:pfv
        ેલી|f. perf. ptcp. (-એલી)|gen=f,aspect=perf|gu:aspect:pfv
        ેલું|n.sg perf. ptcp. (-એલું)|gen=n,aspect=perf|gu:aspect:pfv
        ેલા|m.pl perf. ptcp. (-એલા)|gen=m,num=pl,aspect=perf|gu:aspect:pfv
        ીને|conj. ptcp. (‘having ~ed’)|form=conv|gu:form:nonfin
        ીશું|1pl future (-ઈશું)|per=1,num=pl,tense=fut|gu:tense:fut
        ીશ|1sg future (-ઈશ)|per=1,num=sg,tense=fut|gu:tense:fut
        શો|2pl/hon future (-શો)|per=2,polite=tame,tense=fut|gu:tense:fut
        શે|2sg/3rd future (-શે)|tense=fut|gu:tense:fut
        યો|m.sg perfective (-યો)|gen=m,num=sg,aspect=pfv|gu:aspect:pfv
        યું|n.sg perfective (-યું)|gen=n,num=sg,aspect=pfv|gu:aspect:pfv
        યાં|n.pl perfective (-યાં)|gen=n,num=pl,aspect=pfv|gu:aspect:pfv
        યા|m.pl perfective (-યા)|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
        ્યો|m.sg perfective (-યો)|gen=m,num=sg,aspect=pfv|gu:aspect:pfv
        ્યું|n.sg perfective (-યું)|gen=n,num=sg,aspect=pfv|gu:aspect:pfv
        ્યાં|n.pl perfective (-યાં)|gen=n,num=pl,aspect=pfv|gu:aspect:pfv
        ્યા|m.pl perfective (-યા)|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
        તો|m.sg imperfective (-તો)|gen=m,num=sg,aspect=hab|gu:aspect:prog_hab
        તી|f. imperfective (-તી)|gen=f,aspect=hab|gu:aspect:prog_hab
        તું|n.sg imperfective (-તું)|gen=n,num=sg,aspect=hab|gu:aspect:prog_hab
        તા|m.pl imperfective (-તા)|gen=m,num=pl,aspect=hab|gu:aspect:prog_hab
        ાય|passive / capability (-આય)|voice=pass|gu:voice:passive
        ીએ|1pl pres / subjunctive (-ઈએ)|per=1,num=pl,mood=subj|gu:mood:subj
        ું|1sg pres / subjunctive (-ઉં)|per=1,num=sg,tense=pres|gu:aspect:prog_hab
        ો|2pl pres / imp (તમે -ઓ)|per=2,polite=tame|gu:polite:tame_tu
        ે|3rd pres / subjunctive (-એ)|per=3,tense=pres|gu:aspect:prog_hab
        ી|f. perfective / conv (-ઈ)|gen=f,aspect=pfv|gu:aspect:pfv
        વા|obl. infinitive (-વા)|form=inf|gu:form:nonfin
        """
    ).compactMap { c in
        guard c.count == 4 else { return nil }
        return VerbEndingRule(
            suffix: c[0], label: c[1], features: V2GrammarPackHelper.parseFeatMap(c[2]), cardId: c[3]
        )
    }

    static let adjEndingsGu: [AdjEndingRule] = [
        AdjEndingRule(suffix: "ો", minStemScalars: 2, label: "masc. sg. (-ઓ)", features: ["gen": "m", "num": "sg"]),
        AdjEndingRule(suffix: "ી", minStemScalars: 2, label: "fem. (-ઈ)", features: ["gen": "f"]),
        AdjEndingRule(
            suffix: "ા", minStemScalars: 2, label: "masc. pl./obl. (-આ)", features: ["gen": "m", "num": "pl"]
        ),
        AdjEndingRule(suffix: "ાં", minStemScalars: 1, label: "neut. pl. (-આં)", features: ["gen": "n", "num": "pl"])
    ]

    static let honorificSufsGu: [(suffix: String, gloss: String)] = [
        ("ભાઈ", "respectful brother (-ભાઈ)"),
        ("બેન", "respectful sister (-બેન)")
    ]

    static let relationalPostpGu: Set<String> = [
        "માટે", "સાથે", "પાસે", "પર", "ઉપર", "નીચે", "પછી", "પહેલાં", "વગર", "વિશે"
    ]

    static let locNounsGu: Set<String> = [
        "ઘર", "ગામ", "કામ", "સાંજ", "સવાર", "રાત", "દુકાન", "સ્ટેશન"
    ]

    static func detectConstructionsGu(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        var ergWi = -1
        for (k, wi) in wordIdxs.enumerated() {
            guard let p1 = tokens[wi].primary else { continue }
            let f1 = p1.features
            let raw = tokens[wi].raw

            if p1.morphemes.contains(where: { $0.role == "case" }) && p1.pos != "pron" {
                out.append(
                    ClauseBracket(
                        type: "attached_case_postposition",
                        shortLabel: "enclitic case",
                        label: "Attached Gujarati case postposition (\(raw))",
                        surface: raw,
                        explanation: "Case suffix attached directly to “\(p1.lemma)”.",
                        startIdx: wi,
                        endIdx: wi
                    )
                )
            }
            if f1["case"] == "erg" { ergWi = wi }
            ergWi = appendErgAndPairConstructionsGu(
                tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, p1: p1, ergWiIn: ergWi, out: &out
            )
        }
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        if lemsSeen.contains("આપણે") || lemsSeen.contains("અમે") {
            let isIncl = lemsSeen.contains("આપણે")
            let which = isIncl ? "આપણે (inclusive ‘you & I’)" : "અમે (exclusive ‘we, not you’)"
            out.append(
                ClauseBracket(
                    type: "inclusive_exclusive_we",
                    shortLabel: "આપણે vs. અમે",
                    label: "Clusivity distinction: \(which)",
                    surface: isIncl ? "આપણે" : "અમે",
                    explanation: "Gujarati separates inclusive આપણે from exclusive અમે — here using \(which)."
                )
            )
        }
        return out
    }

    private static func appendErgAndPairConstructionsGu(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        k: Int,
        wi: Int,
        p1: UniversalEntry,
        ergWiIn: Int,
        out: inout [ClauseBracket]
    ) -> Int {
        var ergWi = ergWiIn
        let f1 = p1.features
        let raw = tokens[wi].raw
        if f1["aspect"] == "pfv" && p1.pos == "verb" && ergWi >= 0 && ergWi < wi {
            let ergRaw = tokens[ergWi].raw
            out.append(
                ClauseBracket(
                    type: "ergative_e_agreement",
                    shortLabel: "-એ + obj-verb",
                    label: "Ergative -એ past object agreement (\(ergRaw) … \(raw))",
                    surface: "\(ergRaw) … \(raw)",
                    explanation:
                        "Ergative “\(ergRaw)” makes perfective “\(raw)” (\(p1.lemma)) agree in M/F/N gender with the direct object.",
                    startIdx: ergWi,
                    endIdx: wi
                )
            )
            ergWi = -1
        }
        if f1["voice"] == "pass" {
            out.append(
                ClauseBracket(
                    type: "morphological_passive_ay",
                    shortLabel: "-આય passive",
                    label: "Morphological -આય passive/capability (\(raw))",
                    surface: raw,
                    explanation: "Derived -આય stem of “\(p1.lemma)” expresses passive voice or capability.",
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
        if k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let p2 = tokens[wj].primary
            let raw2 = tokens[wj].raw
            let w2n = foldGu(raw2)
            if p1.pos == "verb", let p2Lem = p2?.lemma, auxChainLemmas.contains(p2Lem) {
                out.append(
                    ClauseBracket(
                        type: "verb_auxiliary_chain",
                        shortLabel: "verb + છું/નથી/હતું",
                        label: "Verb + tense/negation auxiliary (\(raw) \(raw2))",
                        surface: "\(raw) \(raw2)",
                        explanation: "Main verb “\(raw)” paired with auxiliary “\(raw2)” (\(p2Lem)).",
                        startIdx: wi,
                        endIdx: wj
                    )
                )
            }
            if (f1["case"] == "gen" || f1["case"] == "obl" || p1.subpos.contains("obl"))
                && relationalPostpGu.contains(w2n)
            {
                out.append(
                    ClauseBracket(
                        type: "relational_postposition",
                        shortLabel: "obl + postp",
                        label: "Relational postposition (\(raw) \(raw2))",
                        surface: "\(raw) \(raw2)",
                        explanation: "Oblique/genitive “\(raw)” governed by relational postposition “\(raw2)”.",
                        startIdx: wi,
                        endIdx: wj
                    )
                )
            }
        }
        return ergWi
    }
}
