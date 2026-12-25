import Foundation

/// Static Hindi (`hi`, Devanagari + IAST) normalization, deterministic IAST romanizer, and tables.
enum HiGrammarRules {
    struct HiFusedPronSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let stemDisp: String
        let postpDisp: String
        let postpGloss: String
        let subpos: String
        let card1: String
        let card2: String
    }

    struct HiIrregVerbSpec: Sendable {
        let lemma: String
        let pos: String
        let gloss: String
        let subpos: String
        let features: [String: String]
        let cardId: String
    }

    struct HiClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
        let cardId: String
    }

    struct HiVerbEndingRule: Sendable {
        let suffix: String
        let label: String
        let features: [String: String]
        let cardId: String
    }

    static let virama: UnicodeScalar = "\u{094D}"
    static let nukta: UnicodeScalar = "\u{093C}"

    static let tokenRegex = try! NSRegularExpression(
        pattern:
            #"[\u0900-\u0963\u0970-\u097F]++|[0-9०-९]++(?:[.,][0-9०-९]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]+$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9०-९]+(?:[.,][0-9०-९]+)*$"#)
    static let hiCharRegex = try! NSRegularExpression(pattern: #"[\u0900-\u097F]"#)
    private static let halfNasalRegex = try! NSRegularExpression(pattern: #"[ङञणनम]्(?=[क-ह])"#)

    private static let indepV: [UnicodeScalar: String] = [
        "अ": "a", "आ": "ā", "इ": "i", "ई": "ī", "उ": "u", "ऊ": "ū",
        "ऋ": "ṛ", "ॠ": "ṝ", "ए": "e", "ऐ": "ai", "ओ": "o", "औ": "au", "ऑ": "ô", "ऍ": "ê"
    ]
    private static let matraV: [UnicodeScalar: String] = [
        "ा": "ā", "ि": "i", "ी": "ī", "ु": "u", "ू": "ū", "ृ": "ṛ",
        "े": "e", "ै": "ai", "ो": "o", "ौ": "au", "ॉ": "ô", "ॅ": "ê"
    ]
    private static let cons: [UnicodeScalar: String] = [
        "क": "k", "ख": "kh", "ग": "g", "घ": "gh", "ङ": "ṅ",
        "च": "c", "छ": "ch", "ज": "j", "झ": "jh", "ञ": "ñ",
        "ट": "ṭ", "ठ": "ṭh", "ड": "ḍ", "ढ": "ḍh", "ण": "ṇ",
        "त": "t", "थ": "th", "द": "d", "ध": "dh", "न": "n",
        "प": "p", "फ": "ph", "ब": "b", "भ": "bh", "म": "m",
        "य": "y", "र": "r", "ल": "l", "व": "v",
        "श": "ś", "ष": "ṣ", "स": "s", "ह": "h", "ळ": "ḷ"
    ]
    private static let nuktaCons: [UnicodeScalar: String] = [
        "क": "q", "ख": "ḳh", "ग": "ġ", "ज": "z", "ड": "ṛ", "ढ": "ṛh", "फ": "f", "य": "ẏ"
    ]

    static func translateDevanagariDigits(_ raw: String) -> String {
        var out = ""
        out.reserveCapacity(raw.count)
        for sc in raw.unicodeScalars {
            if sc.value >= 0x0966 && sc.value <= 0x096F {
                out.unicodeScalars.append(UnicodeScalar(0x30 + (sc.value - 0x0966))!)
            } else {
                out.unicodeScalars.append(sc)
            }
        }
        return out
    }

    static func normHi(_ text: String) -> String {
        let nfc = text.trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
        var out = String.UnicodeScalarView()
        out.reserveCapacity(nfc.unicodeScalars.count)
        for sc in nfc.unicodeScalars where sc != "\u{200D}" && sc != "\u{200C}" {
            out.append(sc)
        }
        return String(out)
    }

    static func foldHi(_ text: String) -> String {
        // Map chandrabindu (U+0901) to anusvara (U+0902) at scalar level because
        // Foundation's replacingOccurrences fails to match combining marks inside grapheme clusters.
        var nasalFolded = String.UnicodeScalarView()
        let normed = normHi(text)
        nasalFolded.reserveCapacity(normed.unicodeScalars.count)
        for sc in normed.unicodeScalars {
            nasalFolded.append(sc == "\u{0901}" ? "\u{0902}" : sc)
        }
        let base = String(nasalFolded).replacingOccurrences(of: "त्त्व", with: "त्व")
        let t = V2GrammarPackHelper.replaceAll(base, regex: halfNasalRegex, with: "ं")
        let scalars = Array(t.unicodeScalars)
        var out = String.UnicodeScalarView()
        for (i, sc) in scalars.enumerated() {
            if sc == nukta && i > 0 && scalars[i - 1] != "ड" && scalars[i - 1] != "ढ" { continue }
            out.append(sc)
        }
        return V2GrammarPackHelper.collapseWhitespace(String(out))
    }

    static func romanizeHi(_ word: String) -> String {
        let s = Array(normHi(word).unicodeScalars)
        guard !s.isEmpty else { return "" }
        var tokens: [(kind: String, val: String)] = []
        var i = 0
        let n = s.count
        while i < n {
            let ch = s[i]
            if let cBase = cons[ch] {
                var cRom = cBase
                if i + 1 < n && s[i + 1] == nukta {
                    cRom = nuktaCons[ch] ?? cRom
                    i += 1
                }
                if i + 1 < n && s[i + 1] == virama {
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
            } else if ch == "ं" {
                tokens.append(("nas", "ṁ"))
                i += 1
            } else if ch == "ँ" {
                tokens.append(("nas", "̃"))
                i += 1
            } else if ch == "ः" {
                tokens.append(("vis", "ḥ"))
                i += 1
            } else if ch.value >= 0x0966 && ch.value <= 0x096F {
                tokens.append(("d", String(UnicodeScalar(0x30 + (ch.value - 0x0966))!)))
                i += 1
            } else if ch.value >= 0x30 && ch.value <= 0x39 {
                tokens.append(("d", String(ch)))
                i += 1
            } else {
                i += 1
            }
        }
        return renderIastSyllables(tokens)
    }

    private static func renderIastSyllables(_ tokens: [(kind: String, val: String)]) -> String {
        var out: [String] = []
        let m = tokens.count
        for (idx, tok) in tokens.enumerated() {
            switch tok.kind {
            case "ca":
                out.append(shouldDeleteSchwaHi(tokens: tokens, idx: idx, total: m) ? tok.val : "\(tok.val)a")
            case "nas":
                out.append(resolveIastNasalHi(tokens: tokens, out: out, idx: idx, total: m, rawNasal: tok.val))
            default:
                out.append(tok.val)
            }
        }
        return out.joined()
    }

    private static func shouldDeleteSchwaHi(tokens: [(kind: String, val: String)], idx: Int, total: Int) -> Bool {
        if idx > 0 && tokens[idx - 1].kind == "c_bare" { return false }
        let isLastSyll = idx == total - 1 || (idx == total - 2 && tokens[idx + 1].kind == "nas" && idx > 0)
        if isLastSyll && idx > 0 { return true }
        return idx >= 1 && idx < total - 1
            && Set(["ca", "cv", "v"]).contains(tokens[idx - 1].kind)
            && tokens[idx + 1].kind == "cv"
    }

    private static func resolveIastNasalHi(
        tokens: [(kind: String, val: String)], out: [String], idx: Int, total: Int, rawNasal: String
    ) -> String {
        if rawNasal == "̃" {
            let prevVow = out.last.map { prev in ["ā", "ī", "ū", "e", "o"].contains(where: prev.hasSuffix) } ?? false
            return (idx == total - 1 && prevVow) ? "n" : "̃"
        }
        let nxtC =
            (idx + 1 < total && Set(["ca", "cv", "c_bare"]).contains(tokens[idx + 1].kind))
            ? tokens[idx + 1].val : ""
        if ["p", "b", "m"].contains(where: nxtC.hasPrefix) { return "m" }
        if ["t", "d", "s", "c", "j", "l", "r"].contains(where: nxtC.hasPrefix) { return "n" }
        if nxtC.hasPrefix("ṭ") || nxtC.hasPrefix("ḍ") { return "ṇ" }
        if nxtC.hasPrefix("k") || nxtC.hasPrefix("g") { return "ṅ" }
        return idx == total - 1 ? "n" : "ṁ"
    }

    static let verbEndingsHi: [HiVerbEndingRule] = {
        let raw = """
            ऊंगा|1sg.m fut|per=1,num=sg,gen=m,tense=fut|hi:tense:FUT
            ऊंगी|1sg.f fut|per=1,num=sg,gen=f,tense=fut|hi:tense:FUT
            ूंगा|1sg.m fut|per=1,num=sg,gen=m,tense=fut|hi:tense:FUT
            ूंगी|1sg.f fut|per=1,num=sg,gen=f,tense=fut|hi:tense:FUT
            एंगे|pl/hon.m fut|num=pl,gen=m,tense=fut|hi:tense:FUT
            एंगी|pl/hon.f fut|num=pl,gen=f,tense=fut|hi:tense:FUT
            ेंगे|pl/hon.m fut|num=pl,gen=m,tense=fut|hi:tense:FUT
            ेंगी|pl/hon.f fut|num=pl,gen=f,tense=fut|hi:tense:FUT
            ोगे|2pl.m fut|per=2,gen=m,tense=fut|hi:tense:FUT
            ोगी|2pl.f fut|per=2,gen=f,tense=fut|hi:tense:FUT
            ओगे|2pl.m fut|per=2,gen=m,tense=fut|hi:tense:FUT
            एगा|3sg.m fut|per=3,num=sg,gen=m,tense=fut|hi:tense:FUT
            एगी|3sg.f fut|per=3,num=sg,gen=f,tense=fut|hi:tense:FUT
            ेगा|3sg.m fut|per=3,num=sg,gen=m,tense=fut|hi:tense:FUT
            ेगी|3sg.f fut|per=3,num=sg,gen=f,tense=fut|hi:tense:FUT
            इए|hon imp (आप)|mood=imp,polite=aap|hi:polite:aap_tum_tu
            िये|hon imp (आप)|mood=imp,polite=aap|hi:polite:aap_tum_tu
            िए|hon imp (आप)|mood=imp,polite=aap|hi:polite:aap_tum_tu
            ता|m.sg hab.|gen=m,num=sg,aspect=hab|hi:aspect:hab
            तीं|f.pl hab.|gen=f,num=pl,aspect=hab|hi:aspect:hab
            ती|f. hab.|gen=f,aspect=hab|hi:aspect:hab
            ते|m.pl/hon hab.|gen=m,num=pl,aspect=hab|hi:aspect:hab
            ने|obl. inf.|form=inf,case=obl|hi:form:NFIN_KAR
            नी|f. inf.|form=inf,gen=f|hi:form:NFIN_KAR
            ऊं|1sg subj.|per=1,num=sg,mood=subj|hi:mood:SBJV
            ूं|1sg subj.|per=1,num=sg,mood=subj|hi:mood:SBJV
            एं|pl/hon subj.|num=pl,mood=subj|hi:mood:SBJV
            ें|pl/hon subj.|num=pl,mood=subj|hi:mood:SBJV
            ओ|2pl imp (तुम)|mood=imp,polite=tum|hi:polite:aap_tum_tu
            ो|2pl imp (तुम)|mood=imp,polite=tum|hi:polite:aap_tum_tu
            या|m.sg pfv.|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            यी|f.sg pfv.|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            ये|m.pl pfv.|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            ा|m.sg pfv.|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            ीं|f.pl pfv.|gen=f,num=pl,aspect=pfv|hi:aspect:pfv
            ी|f.sg pfv.|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            े|m.pl pfv. / 3sg subj.|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            """
        return V2GrammarPackHelper.parseTableRows(raw).compactMap { c in
            guard c.count == 4 else { return nil }
            return HiVerbEndingRule(
                suffix: c[0], label: c[1], features: V2GrammarPackHelper.parseFeatMap(c[2]), cardId: c[3])
        }
    }()

    static let fusedPronHi: [String: HiFusedPronSpec] = {
        let raw = """
            मैंने|pron|मैं|I (erg.)|मैं|ने|erg.|1sg erg|hi:postp:ne|hi:case:oblique
            तुमने|pron|तुम|you (erg.)|तुम|ने|erg.|2pl erg|hi:postp:ne|hi:polite:aap_tum_tu
            आपने|pron|आप|you (hon. erg.)|आप|ने|erg.|hon erg|hi:postp:ne|hi:polite:aap_tum_tu
            उसने|pron|वह|he / she (erg.)|उस|ने|erg.|3sg erg|hi:postp:ne|hi:case:oblique
            इसने|pron|यह|he / she / this (erg.)|इस|ने|erg.|3sg erg|hi:postp:ne|hi:case:oblique
            हमने|pron|हम|we (erg.)|हम|ने|erg.|1pl erg|hi:postp:ne|hi:case:oblique
            उन्होंने|pron|वह|they / he-she (hon. erg.)|उन्हों|ने|erg.|3pl erg|hi:postp:ne|hi:case:oblique
            इन्होंने|pron|यह|they / he-she (hon. erg.)|इन्हों|ने|erg.|3pl erg|hi:postp:ne|hi:case:oblique
            किसने|pron|कौन|who (erg.)|किस|ने|erg.|q erg|hi:postp:ne|hi:case:oblique
            जिसने|pron|जो|who (rel. erg.)|जिस|ने|erg.|rel erg|hi:postp:ne|hi:case:oblique
            मुझे|pron|मैं|to me / I (dat.)|मुझ|को|to/DO|1sg dat|hi:postp:ko|hi:case:oblique
            मुझको|pron|मैं|to me / me|मुझ|को|to/DO|1sg dat|hi:postp:ko|hi:case:oblique
            तुझे|pron|तू|to you (tu)|तुझ|को|to/DO|2sg dat|hi:postp:ko|hi:polite:aap_tum_tu
            तुम्हें|pron|तुम|to you / you|तुम|को|to/DO|2pl dat|hi:postp:ko|hi:polite:aap_tum_tu
            तुमको|pron|तुम|to you / you|तुम|को|to/DO|2pl dat|hi:postp:ko|hi:polite:aap_tum_tu
            आपको|pron|आप|to you (polite)|आप|को|to/DO|hon dat|hi:postp:ko|hi:polite:aap_tum_tu
            उसे|pron|वह|him / her / to him-her|उस|को|to/DO|3sg dat|hi:postp:ko|hi:case:oblique
            उसको|pron|वह|him / her / to him-her|उस|को|to/DO|3sg dat|hi:postp:ko|hi:case:oblique
            इसे|pron|यह|this / him / her (obj.)|इस|को|to/DO|3sg dat|hi:postp:ko|hi:case:oblique
            इसको|pron|यह|this / him / her (obj.)|इस|को|to/DO|3sg dat|hi:postp:ko|hi:case:oblique
            हमें|pron|हम|to us / us|हम|को|to/DO|1pl dat|hi:postp:ko|hi:case:oblique
            हमको|pron|हम|to us / us|हम|को|to/DO|1pl dat|hi:postp:ko|hi:case:oblique
            उन्हें|pron|वह|them / to them|उन|को|to/DO|3pl dat|hi:postp:ko|hi:case:oblique
            उनको|pron|वह|them / to them|उन|को|to/DO|3pl dat|hi:postp:ko|hi:case:oblique
            इन्हें|pron|यह|them / these (obj.)|इन|को|to/DO|3pl dat|hi:postp:ko|hi:case:oblique
            किसे|pron|कौन|whom / to whom|किस|को|to/DO|q dat|hi:postp:ko|hi:case:oblique
            मुझसे|pron|मैं|from / with me|मुझ|से|from/with|1sg abl|hi:postp:loc_abl|hi:case:oblique
            तुमसे|pron|तुम|from / with you|तुम|से|from/with|2pl abl|hi:postp:loc_abl|hi:polite:aap_tum_tu
            आपसे|pron|आप|from / with you (hon.)|आप|से|from/with|hon abl|hi:postp:loc_abl|hi:polite:aap_tum_tu
            उससे|pron|वह|from / with him-her-it|उस|से|from/with|3sg abl|hi:postp:loc_abl|hi:case:oblique
            इससे|pron|यह|from / by this|इस|से|from/with|3sg abl|hi:postp:loc_abl|hi:case:oblique
            हमसे|pron|हम|from / with us|हम|से|from/with|1pl abl|hi:postp:loc_abl|hi:case:oblique
            सबसे|pron|सब|than all (superlative)|सब|से|than|superlative|hi:postp:loc_abl|hi:pos:adj
            उसमें|pron|वह|in it / in that|उस|में|in|3sg loc|hi:postp:loc_abl|hi:case:oblique
            इसमें|pron|यह|in this / in it|इस|में|in|3sg loc|hi:postp:loc_abl|hi:case:oblique
            जिसमें|pron|जो|in which|जिस|में|in|rel loc|hi:postp:loc_abl|hi:case:oblique
            मेरा|pron|मैं|my (m.sg)|मुझ|रा|poss. m.sg|1sg poss m|hi:postp:ka_ke_ki|hi:pron:core
            मेरी|pron|मैं|my (f.)|मुझ|री|poss. f.|1sg poss f|hi:postp:ka_ke_ki|hi:pron:core
            मेरे|pron|मैं|my (m.pl/obl)|मुझ|रे|poss. m.obl|1sg poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            तेरा|pron|तू|your (tu, m.sg)|तुझ|रा|poss. m.sg|2sg poss m|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            तेरी|pron|तू|your (tu, f.)|तुझ|री|poss. f.|2sg poss f|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            तेरे|pron|तू|your (tu, m.obl)|तुझ|रे|poss. m.obl|2sg poss obl|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            तुम्हारा|pron|तुम|your (m.sg)|तुम|हारा|poss. m.sg|2pl poss m|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            तुम्हारी|pron|तुम|your (f.)|तुम|हारी|poss. f.|2pl poss f|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            तुम्हारे|pron|तुम|your (m.pl/obl)|तुम|हारे|poss. m.obl|2pl poss obl|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            आपका|pron|आप|your (polite, m.sg)|आप|का|poss. m.sg|hon poss m|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            आपकी|pron|आप|your (polite, f.)|आप|की|poss. f.|hon poss f|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            आपके|pron|आप|your (polite, m.obl/pl)|आप|के|poss. m.obl|hon poss obl|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            उसका|pron|वह|his / her / its (m.sg)|उस|का|poss. m.sg|3sg poss m|hi:postp:ka_ke_ki|hi:case:oblique
            उसकी|pron|वह|his / her / its (f.)|उस|की|poss. f.|3sg poss f|hi:postp:ka_ke_ki|hi:case:oblique
            उसके|pron|वह|his / her (m.obl/pl)|उस|के|poss. m.obl|3sg poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            इसका|pron|यह|its / his / her (m.sg)|इस|का|poss. m.sg|3sg poss m|hi:postp:ka_ke_ki|hi:case:oblique
            इसकी|pron|यह|its / his / her (f.)|इस|की|poss. f.|3sg poss f|hi:postp:ka_ke_ki|hi:case:oblique
            इसके|pron|यह|its / his / her (m.obl)|इस|के|poss. m.obl|3sg poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            हमारा|pron|हम|our (m.sg)|हम|आरा|poss. m.sg|1pl poss m|hi:postp:ka_ke_ki|hi:pron:core
            हमारी|pron|हम|our (f.)|हम|आरी|poss. f.|1pl poss f|hi:postp:ka_ke_ki|hi:pron:core
            हमारे|pron|हम|our (m.pl/obl)|हम|आरे|poss. m.obl|1pl poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            उनका|pron|वह|their (m.sg)|उन|का|poss. m.sg|3pl poss m|hi:postp:ka_ke_ki|hi:case:oblique
            उनकी|pron|वह|their (f.)|उन|की|poss. f.|3pl poss f|hi:postp:ka_ke_ki|hi:case:oblique
            उनके|pron|वह|their (m.pl/obl)|उन|के|poss. m.obl|3pl poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            उनमें|pron|वह|among / in them|उन|में|in|3pl loc|hi:postp:loc_abl|hi:case:oblique
            इनमें|pron|यह|among / in these|इन|में|in|3pl loc|hi:postp:loc_abl|hi:case:oblique
            जिनमें|pron|जो|in which (pl.)|जिन|में|in|rel.pl loc|hi:postp:loc_abl|hi:case:oblique
            जिन्हें|pron|जो|whom (rel. pl.)|जिन|को|to/DO|rel.pl dat|hi:postp:ko|hi:case:oblique
            जिनको|pron|जो|whom (rel. pl.)|जिन|को|to/DO|rel.pl dat|hi:postp:ko|hi:case:oblique
            जिसका|pron|जो|whose (m.sg)|जिस|का|poss. m.sg|rel poss m|hi:postp:ka_ke_ki|hi:case:oblique
            जिसकी|pron|जो|whose (f.)|जिस|की|poss. f.|rel poss f|hi:postp:ka_ke_ki|hi:case:oblique
            जिसके|pron|जो|whose (m.obl/pl)|जिस|के|poss. m.obl|rel poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            जिनका|pron|जो|whose (pl. m.sg)|जिन|का|poss. m.sg|rel.pl poss|hi:postp:ka_ke_ki|hi:case:oblique
            जिनकी|pron|जो|whose (pl. f.)|जिन|की|poss. f.|rel.pl poss|hi:postp:ka_ke_ki|hi:case:oblique
            जिनके|pron|जो|whose (pl. m.obl)|जिन|के|poss. m.obl|rel.pl poss|hi:postp:ka_ke_ki|hi:case:oblique
            किसका|pron|कौन|whose? (m.sg)|किस|का|poss. m.sg|q poss m|hi:postp:ka_ke_ki|hi:case:oblique
            किसकी|pron|कौन|whose? (f.)|किस|की|poss. f.|q poss f|hi:postp:ka_ke_ki|hi:case:oblique
            किसके|pron|कौन|whose? (m.obl/pl)|किस|के|poss. m.obl|q poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            """
        var out: [String: HiFusedPronSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 10 {
            out[c[0]] = HiFusedPronSpec(
                pos: c[1], lemma: c[2], gloss: c[3], stemDisp: c[4],
                postpDisp: c[5], postpGloss: c[6], subpos: c[7], card1: c[8], card2: c[9]
            )
        }
        return out
    }()

    static let irregVerbsHi: [String: HiIrregVerbSpec] = {
        let raw = """
            हूं|होना|aux|am|1sg pres|per=1,num=sg,tense=pres|hi:verb:copula
            है|होना|aux|is|3sg pres|per=3,num=sg,tense=pres|hi:verb:copula
            हो|होना|aux|are (तुम) / be|2pl pres / subj|per=2,tense=pres|hi:verb:copula
            हैं|होना|aux|are (pl. / आप)|pl / hon pres|num=pl,tense=pres|hi:verb:copula
            था|होना|aux|was (m.sg)|m.sg past|gen=m,num=sg,tense=past|hi:verb:copula
            थी|होना|aux|was (f.sg)|f.sg past|gen=f,num=sg,tense=past|hi:verb:copula
            थे|होना|aux|were (m.pl / आप)|m.pl past|gen=m,num=pl,tense=past|hi:verb:copula
            थीं|होना|aux|were (f.pl)|f.pl past|gen=f,num=pl,tense=past|hi:verb:copula
            होगा|होना|aux|will be (m.sg)|m.sg fut|gen=m,num=sg,tense=fut|hi:tense:FUT
            होगी|होना|aux|will be (f.)|f. fut|gen=f,tense=fut|hi:tense:FUT
            होंगे|होना|aux|will be (m.pl/hon)|m.pl fut|gen=m,num=pl,tense=fut|hi:tense:FUT
            हुआ|होना|verb|happened / became (m.)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            हुई|होना|verb|happened / became (f.)|f.sg pfv|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            हुए|होना|verb|happened / became (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            होता|होना|verb|is / happens (m.sg)|m.sg hab|gen=m,num=sg,aspect=hab|hi:aspect:hab
            होती|होना|verb|is / happens (f.)|f. hab|gen=f,aspect=hab|hi:aspect:hab
            होते|होना|verb|are / happen (m.pl)|m.pl hab|gen=m,num=pl,aspect=hab|hi:aspect:hab
            कहा|कहना|verb|said / told (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            कही|कहना|verb|said / told (f.)|f. pfv|gen=f,aspect=pfv|hi:aspect:pfv
            कर|करना|verb|having ~ed / do|stem / conv|form=stem|hi:form:NFIN_KAR
            दी|देना|verb|gave (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            दीं|देना|verb|gave (f.pl)|f.pl pfv|gen=f,num=pl,aspect=pfv|hi:aspect:pfv
            ली|लेना|verb|took (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            किया|करना|verb|did / made (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            किए|करना|verb|did / made (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            किये|करना|verb|did / made (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            कीजिए|करना|verb|please do (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            कीजिये|करना|verb|please do (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            करो|करना|verb|do! (तुम)|2pl imp|mood=imp,polite=tum|hi:polite:aap_tum_tu
            गया|जाना|verb|went / completion (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            गई|जाना|verb|went / completion (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            गयी|जाना|verb|went / completion (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            गए|जाना|verb|went / completion (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            गये|जाना|verb|went / completion (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            गईं|जाना|verb|went (f.pl)|f.pl pfv|gen=f,num=pl,aspect=pfv|hi:aspect:pfv
            जाइए|जाना|verb|please go (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            दिया|देना|verb|gave (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            दिए|देना|verb|gave (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            दिये|देना|verb|gave (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            दीजिए|देना|verb|please give (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            दो|देना|verb|give! (तुम) / two|2pl imp|mood=imp,polite=tum|hi:verb:vector
            लिया|लेना|verb|took (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            लीजिए|लेना|verb|please take (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            लो|लेना|verb|take! (तुम)|2pl imp|mood=imp,polite=tum|hi:verb:vector
            पिया|पीना|verb|drank (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            पी|पीना|verb|drank (f.) / drink|f. pfv|gen=f,aspect=pfv|hi:aspect:pfv
            आइए|आना|verb|please come (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            रहा|रहना|aux|progressive ~ing (m.sg)|m.sg prog|gen=m,num=sg,aspect=prog|hi:aspect:prog
            रही|रहना|aux|progressive ~ing (f.)|f. prog|gen=f,aspect=prog|hi:aspect:prog
            रहे|रहना|aux|progressive ~ing (m.pl/hon)|m.pl prog|gen=m,num=pl,aspect=prog|hi:aspect:prog
            सकता|सकना|aux|can (m.sg)|m.sg modal|gen=m,num=sg,modal=can|hi:verb:modal
            सकती|सकना|aux|can (f.)|f. modal|gen=f,modal=can|hi:verb:modal
            सकते|सकना|aux|can (m.pl/hon)|m.pl modal|gen=m,num=pl,modal=can|hi:verb:modal
            सकूं|सकना|aux|may be able (1sg)|1sg subj modal|per=1,modal=can|hi:verb:modal
            सके|सकना|aux|may be able (3sg)|3sg subj modal|modal=can|hi:verb:modal
            चुका|चुकना|aux|already finished (m.sg)|m.sg completive|gen=m,aspect=pfv|hi:verb:modal
            चुकी|चुकना|aux|already finished (f.)|f. completive|gen=f,aspect=pfv|hi:verb:modal
            चुके|चुकना|aux|already finished (m.pl)|m.pl completive|gen=m,num=pl,aspect=pfv|hi:verb:modal
            पड़ता|पड़ना|aux|have to (m.sg)|compulsion|gen=m|hi:verb:compulsion
            पड़ा|पड़ना|aux|had to / fell (m.sg)|m.sg pfv|gen=m,aspect=pfv|hi:verb:compulsion
            पड़ेगा|पड़ना|aux|will have to (m.sg)|m.sg fut|tense=fut|hi:verb:compulsion
            चाहिए|चाहिए|aux|need / should|modal|modal=should|hi:verb:compulsion
            """
        var out: [String: HiIrregVerbSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 7 {
            out[c[0]] = HiIrregVerbSpec(
                lemma: c[1], pos: c[2], gloss: c[3], subpos: c[4],
                features: V2GrammarPackHelper.parseFeatMap(c[5]), cardId: c[6]
            )
        }
        return out
    }()

    static let closedHi: [String: HiClosedSpec] = {
        let raw = """
            ने|prep|ने|ergative subj.|erg|hi:postp:ne
            को|prep|को|to / DO / dat.|acc/dat|hi:postp:ko
            का|prep|का|of / ’s (m.sg)|poss m.sg|hi:postp:ka_ke_ki
            के|prep|का|of / ’s (m.pl/obl)|poss m.obl|hi:postp:ka_ke_ki
            की|prep|का|of / ’s (f.)|poss f.|hi:postp:ka_ke_ki
            में|prep|में|in / inside|loc|hi:postp:loc_abl
            पर|prep|पर|on / at (or but)|loc|hi:postp:loc_abl
            पे|prep|पर|on / at (spoken)|loc spoken|hi:postp:loc_abl
            से|prep|से|from / with / than|abl/ins|hi:postp:loc_abl
            तक|prep|तक|until / up to||hi:postp:loc_abl
            लिए|prep|लिए|for (के लिए)|postp|hi:postp:compound
            लिये|prep|लिए|for (के लिए)|postp|hi:postp:compound
            साथ|prep|साथ|with / together|postp|hi:postp:compound
            बाद|prep|बाद|after (के बाद)|postp|hi:postp:compound
            पहले|prep|पहले|before / first|postp/adv|hi:postp:compound
            पास|prep|पास|near / have (के पास)|postp|hi:postp:compound
            बारे|prep|बारे|about (के बारे में)|postp|hi:postp:compound
            बिना|prep|बिना|without|postp|hi:postp:compound
            द्वारा|prep|द्वारा|by / through|postp|hi:postp:compound
            वाला|prep|वाला|one with / about to (m.)|m.sg|hi:form:NFIN_KAR
            वाले|prep|वाला|ones with / about to (m.pl/obl)|m.pl/obl|hi:form:NFIN_KAR
            वाली|prep|वाला|one with / about to (f.)|f.|hi:form:NFIN_KAR
            मैं|pron|मैं|I|1sg|hi:pron:core
            हम|pron|हम|we|1pl|hi:pron:core
            तू|pron|तू|you (intimate)|2sg tu|hi:polite:aap_tum_tu
            तुम|pron|तुम|you (familiar)|2pl tum|hi:polite:aap_tum_tu
            आप|pron|आप|you (respectful)|hon aap|hi:polite:aap_tum_tu
            यह|pron|यह|this / he / she / it|3sg near|hi:pron:core
            वह|pron|वह|that / he / she|3sg far|hi:pron:core
            ये|pron|यह|these / this / they|near|hi:pron:core
            वे|pron|वह|they / those|3pl far|hi:pron:core
            वो|pron|वह|he / she / that / they (spoken)|spoken|hi:pron:core
            इस|det|यह|this / him-her (obl.)|sg obl|hi:case:oblique
            उस|det|वह|that / him-her (obl.)|sg obl|hi:case:oblique
            इन|det|यह|these / them (obl. pl.)|pl obl|hi:case:oblique
            उन|det|वह|those / them (obl. pl.)|pl obl|hi:case:oblique
            किस|det|कौन|which / whom (obl.)|q obl|hi:case:oblique
            जिस|pron|जो|which / whom (rel. obl.)|rel obl|hi:case:oblique
            अपना|pron|अपना|one’s own (m.sg)|refl m.sg|hi:pron:core
            अपनी|pron|अपना|one’s own (f.)|refl f.|hi:pron:core
            अपने|pron|अपना|one’s own (m.pl/obl)|refl m.obl|hi:pron:core
            कौन|pron|कौन|who|q|hi:pron:core
            क्या|part|क्या|yes/no Q? · what?|q|hi:part:focus_neg
            जो|pron|जो|who / which (rel.)|rel|hi:pron:core
            कोई|det|कोई|someone / any|indef|hi:pron:core
            किसी|pron|कोई|someone / any (obl.)|indef obl|hi:case:oblique
            कुछ|det|कुछ|some / something|indef|hi:pron:core
            सब|pron|सब|all / everyone||hi:pron:core
            नहीं|part|नहीं|not / no|neg|hi:part:focus_neg
            मत|part|मत|don’t! (imperative)|neg imp|hi:part:focus_neg
            न|part|न|not / right?|neg|hi:part:focus_neg
            भी|part|भी|also / too / even|focus|hi:part:focus_neg
            ही|part|ही|only / right (emphatic)|focus|hi:part:focus_neg
            तो|part|तो|as for (topic) / then|topic|hi:part:focus_neg
            जी|part|जी|respect marker / yes|honorific|hi:polite:aap_tum_tu
            और|conj|और|and / more||hi:conj:core
            लेकिन|conj|लेकिन|but||hi:conj:core
            मगर|conj|मगर|but||hi:conj:core
            या|conj|या|or||hi:conj:core
            कि|conj_sub|कि|that||hi:conj:core
            क्योंकि|conj_sub|क्योंकि|because||hi:conj:core
            अगर|conj_sub|अगर|if||hi:conj:core
            जब|conj_sub|जब|when||hi:conj:core
            तब|adv|तब|then||hi:pos:adv
            अब|adv|अब|now||hi:pos:adv
            अभी|adv|अभी|right now / still|अब+ही|hi:part:focus_neg
            यहाँ|adv|यहाँ|here||hi:pos:adv
            यहां|adv|यहाँ|here||hi:pos:adv
            वहाँ|adv|वहाँ|there||hi:pos:adv
            वहां|adv|वहाँ|there||hi:pos:adv
            कहाँ|adv|कहाँ|where|q|hi:pos:adv
            कहां|adv|कहाँ|where|q|hi:pos:adv
            कब|adv|कब|when?|q|hi:pos:adv
            क्यों|adv|क्यों|why?|q|hi:pos:adv
            कैसे|adv|कैसे|how?|q|hi:pos:adv
            कैसा|adj|कैसा|how / what kind (m.)|q|hi:pos:adj
            कैसी|adj|कैसा|how / what kind (f.)|q|hi:pos:adj
            बहुत|adv|बहुत|very / many||hi:pos:adv
            थोड़ा|adj|थोड़ा|a little (m.)|m.sg|hi:pos:adj
            थोड़ी|adj|थोड़ा|a little (f.)|f.|hi:pos:adj
            कल|adv|कल|yesterday / tomorrow||hi:pos:adv
            आज|adv|आज|today||hi:pos:adv
            फिर|adv|फिर|again / then||hi:pos:adv
            जल्दी|adv|जल्दी|quickly / early||hi:pos:adv
            जरूर|adv|ज़रूर|definitely / surely||hi:pos:adv
            बिल्कुल|adv|बिल्कुल|absolutely / completely||hi:pos:adv
            शायद|adv|शायद|maybe / perhaps|(+ subj.)|hi:mood:SBJV
            कृपया|adv|कृपया|please / kindly|formal|hi:polite:aap_tum_tu
            एक|det|एक|one / a||hi:pos:propn_num
            तीन|num|तीन|three||hi:pos:propn_num
            चार|num|चार|four||hi:pos:propn_num
            पांच|num|पाँच|five||hi:pos:propn_num
            दस|num|दस|ten||hi:pos:propn_num
            गरम|adj|गरम|hot / warm||hi:pos:adj
            पूरा|adj|पूरा|full / complete (m.sg)|m.sg|hi:pos:adj
            पूरी|adj|पूरा|full / complete (f.)|f.|hi:pos:adj
            पूरे|adj|पूरा|full / complete (m.pl/obl)|m.pl/obl|hi:pos:adj
            जबर्दस्त|adj|ज़बरदस्त|tremendous / awesome||hi:pos:adj
            अधिकतर|det|अधिकतर|most / majority||hi:pos:adj
            कई|det|कई|several / many||hi:pos:adj
            जैसा|adj|जैसा|like / such as (m.)|m.sg|hi:pos:adj
            जैसी|adj|जैसा|like / such as (f.)|f.|hi:pos:adj
            जैसे|prep|जैसा|like / such as||hi:postp:loc_abl
            """
        var out: [String: HiClosedSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 6 {
            out[c[0]] = HiClosedSpec(pos: c[1], lemma: c[2], gloss: c[3], subpos: c[4], cardId: c[5])
        }
        return out
    }()

    static let sentEndPunctsHi: Set<String> = ["।", "॥", ".", "!", "?", "\"", "“"]
    static let clauseResetPunctsHi: Set<String> = ["।", "॥", ".", "!", "?"]
    static let compoundPostpTailsHi: Set<String> = [
        "लिए", "लिये", "साथ", "बाद", "पहले", "पास", "बारे", "बिना", "द्वारा", "संबंध",
        "तरफ", "वजह", "खिलाफ", "अलावा", "नीचे", "ऊपर", "सामने", "पीछे", "अंदर", "बाहर"
    ]
    static let postpositionsHi: Set<String> = ["ने", "को", "का", "के", "की", "में", "पर", "पे", "से", "तक"]
    static let vectorLemmasHi: Set<String> = ["जाना", "लेना", "देना", "पड़ना", "डालना", "बैठना"]
    static let modalLemmasHi: Set<String> = ["सकना", "पाना", "चुकना"]

    static func humanHiFeats(_ feats: String) -> (features: [String: String], cards: [String], label: String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("OBL") {
            f["case"] = "obl"
            cards.append("hi:case:oblique")
        }
        if parts.contains("NFIN") {
            cards.append("hi:form:NFIN_KAR")
            f["form"] = "inf"
            return (f, cards, "infinitive")
        }
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("hi:polite:aap_tum_tu")
        } else if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("hi:mood:SBJV")
        }
        if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("hi:tense:FUT")
        } else if parts.contains("PROG") {
            f["aspect"] = "prog"
            cards.append("hi:aspect:prog")
        } else if parts.contains("HAB") || parts.contains("IPFV") {
            f["aspect"] = "hab"
            cards.append("hi:aspect:hab")
        } else if parts.contains("PFV") || parts.contains("PST") {
            f["aspect"] = "pfv"
            cards.append("hi:aspect:pfv")
        }
        if parts.contains("FEM") { f["gen"] = "f" } else if parts.contains("MASC") { f["gen"] = "m" }
        if parts.contains("PL") { f["num"] = "pl" } else if parts.contains("SG") { f["num"] = "sg" }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        let tam = f["aspect"] ?? f["tense"] ?? f["mood"] ?? ""
        let lbl = [f["gen"] ?? "", f["num"] ?? "", f["case"] ?? "", tam]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return (f, cards, lbl)
    }
}
