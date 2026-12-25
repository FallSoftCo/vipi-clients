import Foundation

/// Static Tamil (`ta`, தமிழ்) normalization, ISO-15919 romanization, 8 cases, vallinam sandhi
/// doubling, inclusive/exclusive pronouns, and Spoken vs. Literary tables.
enum TaGrammarRules {
    struct FusedPronSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let stemDisp: String
        let caseDisp: String
        let caseGloss: String
        let subpos: String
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

    struct CaseRule: Sendable {
        let mat: String
        let disp: String
        let gloss: String
        let tag: String
        let cardId: String
    }

    struct PngRule: Sendable {
        let suffix: String
        let label: String
        let features: [String: String]
    }

    struct TenseInfixRule: Sendable {
        let infix: String
        let disp: String
        let label: String
        let features: [String: String]
        let cardId: String
    }

    struct NonfinRule: Sendable {
        let suffix: String
        let label: String
        let features: [String: String]
        let cardId: String
    }

    static let pulli: UnicodeScalar = "\u{0BCD}"
    static let vallinamDoubles = ["க்", "ச்", "த்", "ப்"]
    static let vallinamInitials: Set<UnicodeScalar> = ["க", "ச", "த", "ப"]

    static let tokenRegex = try! NSRegularExpression(
        pattern:
            #"[\u0B80-\u0BFF]++|[0-9௦-௯]++(?:[.,][0-9௦-௯]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]+$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9௦-௯]+(?:[.,][0-9௦-௯]+)*$"#)
    static let taCharRegex = try! NSRegularExpression(pattern: #"[\u0B80-\u0BFF]"#)

    private static let indepV: [UnicodeScalar: String] = [
        "அ": "a", "ஆ": "ā", "இ": "i", "ஈ": "ī", "உ": "u", "ஊ": "ū",
        "எ": "e", "ஏ": "ē", "ஐ": "ai", "ஒ": "o", "ஓ": "ō", "ஔ": "au"
    ]
    private static let matraV: [UnicodeScalar: String] = [
        "ா": "ā", "ி": "i", "ீ": "ī", "ு": "u", "ூ": "ū",
        "ெ": "e", "ே": "ē", "ை": "ai", "ொ": "o", "ோ": "ō", "ௌ": "au", "ௗ": "au"
    ]
    private static let cons: [UnicodeScalar: String] = [
        "க": "k", "ங": "ṅ", "ச": "c", "ஞ": "ñ", "ட": "ṭ", "ண": "ṇ",
        "த": "t", "ந": "n", "ப": "p", "ம": "m", "ய": "y", "ர": "r",
        "ல": "l", "வ": "v", "ழ": "ḻ", "ள": "ḷ", "ற": "ṟ", "ன": "ṉ",
        "ஜ": "j", "ஷ": "ṣ", "ஸ": "s", "ஹ": "h", "ஶ": "ś"
    ]

    static func translateTamilDigits(_ raw: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(raw.unicodeScalars.count)
        for sc in raw.unicodeScalars {
            if sc.value >= 0x0BE6 && sc.value <= 0x0BEF {
                out.append(UnicodeScalar(0x30 + (sc.value - 0x0BE6))!)
            } else {
                out.append(sc)
            }
        }
        return String(out)
    }

    static func normTa(_ text: String) -> String {
        let nfc = text.trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
        var out = String.UnicodeScalarView()
        out.reserveCapacity(nfc.unicodeScalars.count)
        for sc in nfc.unicodeScalars where sc != "\u{200D}" && sc != "\u{200C}" {
            out.append(sc)
        }
        return String(out)
    }

    static func foldTa(_ text: String) -> String {
        V2GrammarPackHelper.collapseWhitespace(normTa(text))
    }

    static func romanizeTa(_ word: String) -> String {
        let s = Array(normTa(word).unicodeScalars)
        guard !s.isEmpty else { return "" }
        var out = ""
        out.reserveCapacity(s.count * 2)
        var i = 0
        let n = s.count
        while i < n {
            let ch = s[i]
            if let cRom = cons[ch] {
                if i + 1 < n && s[i + 1] == pulli {
                    out += cRom
                    i += 2
                } else if i + 1 < n, let mv = matraV[s[i + 1]] {
                    out += cRom + mv
                    i += 2
                } else {
                    out += cRom + "a"
                    i += 1
                }
            } else {
                appendNonConsTa(ch, to: &out)
                i += 1
            }
        }
        return out
    }

    private static func appendNonConsTa(_ ch: UnicodeScalar, to out: inout String) {
        if let iv = indepV[ch] {
            out += iv
        } else if ch == "ஃ" {
            out += "ḵ"
        } else if ch == "ஂ" {
            out += "ṁ"
        } else if ch.value >= 0x0BE6 && ch.value <= 0x0BEF {
            out += String(UnicodeScalar(0x30 + (ch.value - 0x0BE6))!)
        } else if ch.value >= 0x30 && ch.value <= 0x39 {
            out += String(ch)
        }
    }

    static let fusedPronTa: [String: FusedPronSpec] = {
        let raw = """
            என்னை|pron|நான்|me (acc.)|என்|ஐ|acc.|1sg acc|ta:case:acc_ai|ta:pron:clusivity
            எனக்கு|pron|நான்|to me / I have-need|என|க்கு|dat.|1sg dat|ta:case:dat_ku|ta:pron:clusivity
            என்|pron|நான்|my|என்|∅|gen. obl.|1sg gen|ta:case:gen_loc|ta:pron:clusivity
            என்னுடைய|pron|நான்|my / mine|என்|உடைய|gen.|1sg gen|ta:case:gen_loc|ta:pron:clusivity
            என்னால்|pron|நான்|by me / I can|என்|ஆல்|inst.|1sg inst|ta:case:inst_soc|ta:pron:clusivity
            என்னிடம்|pron|நான்|with me (have)|என்|இடம்|anim. loc.|1sg loc|ta:case:gen_loc|ta:pron:clusivity
            என்னோடு|pron|நான்|with me|என்|ஓடு|soc.|1sg soc|ta:case:inst_soc|ta:pron:clusivity
            நம்மை|pron|நாம்|us (inclusive acc.)|நம்|ஐ|acc.|1pl.incl acc|ta:pron:clusivity|ta:case:acc_ai
            நமக்கு|pron|நாம்|to us (inclusive!)|நம|க்கு|dat.|1pl.incl dat|ta:pron:clusivity|ta:case:dat_ku
            நம்|pron|நாம்|our (inclusive!)|நம்|∅|gen. obl.|1pl.incl gen|ta:pron:clusivity|ta:case:gen_loc
            நம்முடைய|pron|நாம்|our (inclusive)|நம்|உடைய|gen.|1pl.incl gen|ta:pron:clusivity|ta:case:gen_loc
            நம்ம|pron|நாம்|our (spoken incl.!)|நம்ம|∅|spoken gen.|1pl.incl spoken|ta:pron:clusivity|ta:register:pecchu
            எங்களை|pron|நாங்கள்|us (exclusive acc.)|எங்கள்|ஐ|acc.|1pl.excl acc|ta:pron:clusivity|ta:case:acc_ai
            எங்களுக்கு|pron|நாங்கள்|to us (exclusive!)|எங்கள்|உக்கு|dat.|1pl.excl dat|ta:pron:clusivity|ta:case:dat_ku
            எங்கள்|pron|நாங்கள்|our (exclusive!)|எங்கள்|∅|gen. obl.|1pl.excl gen|ta:pron:clusivity|ta:case:gen_loc
            எங்களுடைய|pron|நாங்கள்|our (exclusive)|எங்கள்|உடைய|gen.|1pl.excl gen|ta:pron:clusivity|ta:case:gen_loc
            எங்க|pron|நாங்கள்|our (spoken excl.)|எங்க|∅|spoken gen.|1pl.excl spoken|ta:pron:clusivity|ta:register:pecchu
            உன்னை|pron|நீ|you (2sg acc.)|உன்|ஐ|acc.|2sg acc|ta:case:acc_ai|ta:polite:ningal
            உனக்கு|pron|நீ|to you (2sg)|உன|க்கு|dat.|2sg dat|ta:case:dat_ku|ta:polite:ningal
            உன்|pron|நீ|your (2sg)|உன்|∅|gen. obl.|2sg gen|ta:case:gen_loc|ta:polite:ningal
            உன்னுடைய|pron|நீ|your (2sg)|உன்|உடைய|gen.|2sg gen|ta:case:gen_loc|ta:polite:ningal
            உங்களை|pron|நீங்கள்|you (polite/pl. acc.)|உங்கள்|ஐ|acc.|2pl/hon acc|ta:polite:ningal|ta:case:acc_ai
            உங்களுக்கு|pron|நீங்கள்|to you (polite/pl.)|உங்கள்|உக்கு|dat.|2pl/hon dat|ta:polite:ningal|ta:case:dat_ku
            உங்கள்|pron|நீங்கள்|your (polite/pl.)|உங்கள்|∅|gen. obl.|2pl/hon gen|ta:polite:ningal|ta:case:gen_loc
            உங்க|pron|நீங்கள்|your (spoken polite)|உங்க|∅|spoken gen.|2pl/hon spoken|ta:polite:ningal|ta:register:pecchu
            அவனை|pron|அவன்|him (acc.)|அவன்|ஐ|acc.|3sg.m acc|ta:case:acc_ai|ta:gender:thinai
            அவனுக்கு|pron|அவன்|to him|அவன்|உக்கு|dat.|3sg.m dat|ta:case:dat_ku|ta:gender:thinai
            அவளை|pron|அவள்|her (acc.)|அவள்|ஐ|acc.|3sg.f acc|ta:case:acc_ai|ta:gender:thinai
            அவளுக்கு|pron|அவள்|to her|அவள்|உக்கு|dat.|3sg.f dat|ta:case:dat_ku|ta:gender:thinai
            அவரை|pron|அவர்|him/her (hon. acc.)|அவர்|ஐ|acc.|3sg.hon acc|ta:polite:ningal|ta:case:acc_ai
            அவருக்கு|pron|அவர்|to him/her (hon.)|அவர்|உக்கு|dat.|3sg.hon dat|ta:polite:ningal|ta:case:dat_ku
            அவர்களை|pron|அவர்கள்|them (acc.)|அவர்கள்|ஐ|acc.|3pl acc|ta:case:acc_ai|ta:gender:thinai
            அவர்களுக்கு|pron|அவர்கள்|to them|அவர்கள்|உக்கு|dat.|3pl dat|ta:case:dat_ku|ta:gender:thinai
            அதை|pron|அது|that / it (acc.)|அத்|ஐ|acc.|3sg.n acc|ta:case:acc_ai|ta:gender:thinai
            அதற்கு|pron|அது|to/for that|அதற்|கு|dat.|3sg.n dat|ta:case:dat_ku|ta:gender:thinai
            இதை|pron|இது|this / it (acc.)|இத்|ஐ|acc.|3sg.n acc|ta:case:acc_ai|ta:gender:thinai
            இதற்கு|pron|இது|to/for this|இதற்|கு|dat.|3sg.n dat|ta:case:dat_ku|ta:gender:thinai
            தன்|pron|தான்|one’s own|தன்|∅|refl gen.|refl gen|ta:case:gen_loc|ta:pron:clusivity
            தன்னை|pron|தான்|oneself (acc.)|தன்|ஐ|refl acc.|refl acc|ta:case:acc_ai|ta:pron:clusivity
            தன்னுடைய|pron|தான்|one’s own|தன்|உடைய|refl gen.|refl gen|ta:case:gen_loc|ta:pron:clusivity
            அவனுடைய|pron|அவன்|his|அவன்|உடைய|gen.|3sg.m gen|ta:case:gen_loc|ta:gender:thinai
            அவனிடம்|pron|அவன்|with / to him|அவன்|இடம்|anim. loc.|3sg.m loc|ta:case:gen_loc|ta:gender:thinai
            அவளுடைய|pron|அவள்|her|அவள்|உடைய|gen.|3sg.f gen|ta:case:gen_loc|ta:gender:thinai
            அவருடைய|pron|அவர்|his / her (hon.)|அவர்|உடைய|gen.|3sg.hon gen|ta:polite:ningal|ta:case:gen_loc
            அவரிடம்|pron|அவர்|with / to him-her (hon.)|அவர்|இடம்|anim. loc.|3sg.hon loc|ta:polite:ningal|ta:case:gen_loc
            தனக்கு|pron|தான்|to oneself|தன|க்கு|refl dat.|refl dat|ta:case:dat_ku|ta:pron:clusivity
            யாருக்கு|pron|யார்|to whom?|யார்|உக்கு|dat.|q dat|ta:case:dat_ku|ta:part:question
            யாரை|pron|யார்|whom?|யார்|ஐ|acc.|q acc|ta:case:acc_ai|ta:part:question
            """
        var out: [String: FusedPronSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 10 {
            out[normTa(c[0])] = FusedPronSpec(
                pos: c[1], lemma: normTa(c[2]), gloss: c[3], stemDisp: c[4],
                caseDisp: c[5], caseGloss: c[6], subpos: c[7], card1: c[8], card2: c[9]
            )
        }
        return out
    }()

    static let irregVerbsTa: [String: IrregVerbSpec] = {
        let raw = """
            பண்றேன்|பண்ணு|verb|am doing (spoken 1sg)|spoken pres 1sg|per=1,num=sg,tense=pres,register=spoken|ta:register:pecchu
            பண்றீங்க|பண்ணு|verb|are doing (spoken hon)|spoken pres hon|per=2,polite=ningal,tense=pres,register=spoken|ta:register:pecchu
            பண்றான்|பண்ணு|verb|is doing (spoken m.)|spoken pres 3m|per=3,gen=m,tense=pres,register=spoken|ta:register:pecchu
            போறேன்|போ|verb|am going (spoken 1sg)|spoken pres 1sg|per=1,num=sg,tense=pres,register=spoken|ta:register:pecchu
            போறீங்க|போ|verb|are going (spoken hon)|spoken pres hon|per=2,polite=ningal,tense=pres,register=spoken|ta:register:pecchu
            போலாம்|போ|verb|let’s go! (spoken)|spoken hort|mood=hort,register=spoken|ta:register:pecchu
            போங்க|போ|verb|please go (spoken hon)|spoken hon imp|polite=ningal,mood=imp,register=spoken|ta:register:pecchu
            வரேன்|வா|verb|am coming / bye! (spoken)|spoken pres 1sg|per=1,num=sg,tense=pres,register=spoken|ta:register:pecchu
            வர்றேன்|வா|verb|am coming (spoken 1sg)|spoken pres 1sg|per=1,num=sg,tense=pres,register=spoken|ta:register:pecchu
            வாங்க|வா|verb|welcome! / please come|spoken hon imp|polite=ningal,mood=imp,register=spoken|ta:register:pecchu
            சொல்றேன்|சொல்|verb|am saying (spoken 1sg)|spoken pres 1sg|per=1,num=sg,tense=pres,register=spoken|ta:register:pecchu
            சொல்லுங்க|சொல்|verb|please tell (spoken hon)|spoken hon imp|polite=ningal,mood=imp,register=spoken|ta:register:pecchu
            இருக்கு|இரு|verb|is / there is (spoken)|spoken 3n pres|per=3,gen=n,tense=pres,register=spoken|ta:register:pecchu
            இருக்கேன்|இரு|verb|am (spoken 1sg)|spoken 1sg pres|per=1,num=sg,tense=pres,register=spoken|ta:register:pecchu
            இருக்கீங்க|இரு|verb|are (spoken hon)|spoken hon pres|per=2,polite=ningal,tense=pres,register=spoken|ta:register:pecchu
            வேணும்|வேண்டு|aux|want / need (spoken)|spoken modal|modal=need,register=spoken|ta:register:pecchu
            வேண்டாம்|வேண்டு|aux|don’t want / don’t!|neg modal|neg=yes,modal=need|ta:verb:neg
            வேணாம்|வேண்டு|aux|don’t want (spoken)|spoken neg modal|neg=yes,register=spoken|ta:register:pecchu
            வந்தேன்|வா|verb|came (1sg)|1sg past|per=1,num=sg,tense=past|ta:tense:past
            வந்தாய்|வா|verb|came (2sg)|2sg past|per=2,num=sg,tense=past|ta:tense:past
            வந்தான்|வா|verb|came (3sg.m)|3sg.m past|per=3,num=sg,gen=m,tense=past|ta:tense:past
            வந்தாள்|வா|verb|came (3sg.f)|3sg.f past|per=3,num=sg,gen=f,tense=past|ta:tense:past
            வந்தார்|வா|verb|came (3sg.hon)|3sg.hon past|per=3,polite=hon,tense=past|ta:tense:past
            வந்தார்கள்|வா|verb|came (3pl)|3pl past|per=3,num=pl,tense=past|ta:tense:past
            வந்தது|வா|verb|came (3sg.n)|3sg.n past|per=3,num=sg,gen=n,tense=past|ta:tense:past
            வந்தன|வா|verb|came (3pl.n)|3pl.n past|per=3,num=pl,gen=n,tense=past|ta:tense:past
            வந்தோம்|வா|verb|came (1pl)|1pl past|per=1,num=pl,tense=past|ta:tense:past
            வருகிறேன்|வா|verb|am coming (1sg)|1sg pres|per=1,num=sg,tense=pres|ta:tense:pres
            வருகிறார்|வா|verb|is coming (hon.)|3sg.hon pres|per=3,polite=hon,tense=pres|ta:tense:pres
            வருகிறது|வா|verb|comes / is coming (3n)|3sg.n pres|per=3,gen=n,tense=pres|ta:tense:pres
            வருவேன்|வா|verb|will come (1sg)|1sg fut|per=1,num=sg,tense=fut|ta:tense:fut
            வரும்|வா|verb|will come (3n)|3n fut|per=3,gen=n,tense=fut|ta:tense:fut
            வர|வா|verb|to come|infinitive|form=inf|ta:form:nonfin
            வந்து|வா|verb|having come|adv. ptcp.|form=conv|ta:form:nonfin
            வரவில்லை|வா|verb|did not come|neg past/pres|neg=yes|ta:verb:neg
            வந்தால்|வா|verb|if (one) comes|conditional (-ஆல்)|mood=cond|ta:form:nonfin
            செய்ய|செய்|verb|to do|infinitive|form=inf|ta:form:nonfin
            செய்து|செய்|verb|having done|adv. ptcp.|form=conv|ta:form:nonfin
            இருக்கும்|இரு|verb|will be (3n)|3sg.n fut|gen=n,tense=fut|ta:tense:fut
            வாருங்கள்|வா|verb|welcome! / please come|hon imp|polite=ningal,mood=imp|ta:polite:ningal
            போனேன்|போ|verb|went (1sg)|1sg past|per=1,num=sg,tense=past|ta:tense:past
            போனான்|போ|verb|went (3sg.m)|3sg.m past|per=3,gen=m,tense=past|ta:tense:past
            போனார்|போ|verb|went (hon.)|3sg.hon past|per=3,polite=hon,tense=past|ta:tense:past
            போனோம்|போ|verb|went (1pl)|1pl past|per=1,num=pl,tense=past|ta:tense:past
            போகிறேன்|போ|verb|am going (1sg)|1sg pres|per=1,num=sg,tense=pres|ta:tense:pres
            போகலாம்|போ|verb|let’s go! / may go|hort/perm|mood=hort|ta:verb:modal
            போக|போ|verb|to go|infinitive|form=inf|ta:form:nonfin
            போய்|போ|verb|having gone|adv. ptcp.|form=conv|ta:form:nonfin
            சொன்னான்|சொல்|verb|said (3sg.m)|3sg.m past|per=3,gen=m,tense=past|ta:tense:past
            சொன்னார்|சொல்|verb|said (hon.)|3sg.hon past|per=3,polite=hon,tense=past|ta:tense:past
            சொன்னேன்|சொல்|verb|said (1sg)|1sg past|per=1,num=sg,tense=past|ta:tense:past
            கேட்டான்|கேள்|verb|asked / heard (3sg.m)|3sg.m past|per=3,gen=m,tense=past|ta:tense:past
            கேட்டார்|கேள்|verb|asked / heard (hon.)|3sg.hon past|per=3,polite=hon,tense=past|ta:tense:past
            ஆனான்|ஆகு|verb|became (3sg.m)|3sg.m past|per=3,gen=m,tense=past|ta:tense:past
            ஆனது|ஆகு|verb|became / happened (3n)|3sg.n past|per=3,gen=n,tense=past|ta:tense:past
            ஆகும்|ஆகு|verb|will be / becomes|3n fut|tense=fut|ta:tense:fut
            வேண்டும்|வேண்டு|aux|must / want / need|modal|modal=must|ta:verb:modal
            முடியும்|முடி|aux|can / possible|modal|modal=can|ta:verb:modal
            முடியாது|முடி|aux|cannot / impossible|neg modal|neg=yes,modal=can|ta:verb:neg
            தெரியும்|தெரி|verb|know / is known (+ dat)|experiencer|tense=fut|ta:verb:modal
            தெரியாது|தெரி|verb|don’t know (+ dat)|neg experiencer|neg=yes|ta:verb:neg
            பிடிக்கும்|பிடி|verb|like (+ dat)|experiencer|tense=fut|ta:verb:modal
            கூடாது|கூடு|aux|must not / shouldn’t|prohib modal|neg=yes|ta:verb:neg
            உள்ளது|உள்|verb|exists / is there|3sg.n exist|gen=n,tense=pres|ta:tense:pres
            இல்லை|இல்|part|no / is not / did not|neg|neg=yes|ta:verb:neg
            இல்ல|இல்|part|no / not (spoken)|spoken neg|neg=yes,register=spoken|ta:register:pecchu
            அல்ல|அல்|part|is NOT (equational neg.)|neg identity|neg=yes|ta:verb:neg
            """
        var out: [String: IrregVerbSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 7 {
            out[normTa(c[0])] = IrregVerbSpec(
                lemma: normTa(c[1]), pos: c[2], gloss: c[3], subpos: c[4],
                features: V2GrammarPackHelper.parseFeatMap(c[5]), cardId: c[6]
            )
        }
        return out
    }()

    static let closedTa: [String: ClosedSpec] = {
        let raw = """
            நான்|pron|நான்|I|1sg|ta:pron:clusivity
            நாம்|pron|நாம்|we (inclusive: you & I!)|1pl.incl|ta:pron:clusivity
            நம்ம|pron|நாம்|we / our (spoken incl.)|1pl.incl spoken|ta:pron:clusivity
            நாங்கள்|pron|நாங்கள்|we (exclusive: not you!)|1pl.excl|ta:pron:clusivity
            நாங்க|pron|நாங்கள்|we (spoken exclusive)|1pl.excl spoken|ta:pron:clusivity
            நீ|pron|நீ|you (intimate sg.)|2sg|ta:polite:ningal
            நீங்கள்|pron|நீங்கள்|you (polite / plural)|2pl/hon|ta:polite:ningal
            நீங்க|pron|நீங்கள்|you (spoken polite)|2pl/hon spoken|ta:polite:ningal
            அவன்|pron|அவன்|he / that man|3sg m|ta:gender:thinai
            இவன்|pron|இவன்|he (this man)|3sg m prox|ta:gender:thinai
            அவள்|pron|அவள்|she / that woman|3sg f|ta:gender:thinai
            இவள்|pron|இவள்|she (this woman)|3sg f prox|ta:gender:thinai
            அவர்|pron|அவர்|he / she (honorific)|3sg hon|ta:polite:ningal
            இவர்|pron|இவர்|he / she (hon. prox)|3sg hon|ta:polite:ningal
            அவர்கள்|pron|அவர்கள்|they (human) / hon.|3pl hum|ta:gender:thinai
            அவங்க|pron|அவர்கள்|they / hon. (spoken)|3pl spoken|ta:register:pecchu
            அது|pron|அது|it / that (non-human)|3sg n|ta:gender:thinai
            இது|pron|இது|this (non-human)|3sg n prox|ta:gender:thinai
            தான்|pron|தான்|oneself / indeed|refl/focus|ta:part:clitics
            இந்த|det|இந்த|this (+ sandhi doubling!)|prox det|ta:sandhi:vallinam
            அந்த|det|அந்த|that (+ sandhi doubling!)|dist det|ta:sandhi:vallinam
            எந்த|det|எந்த|which? (+ sandhi!)|q det|ta:part:question
            என்ன|pron|என்ன|what?|q|ta:part:question
            யார்|pron|யார்|who?|q|ta:part:question
            எங்கே|adv|எங்கே|where?|q|ta:part:question
            எங்க|adv|எங்கே|where? (spoken)|q spoken|ta:register:pecchu
            எப்போது|adv|எப்போது|when?|q|ta:part:question
            எப்போ|adv|எப்போது|when? (spoken)|q spoken|ta:register:pecchu
            ஏன்|adv|ஏன்|why?|q|ta:part:question
            எப்படி|adv|எப்படி|how?|q|ta:part:question
            எவ்வளவு|det|எவ்வளவு|how much?|q|ta:part:question
            இவ்வளவு|det|இவ்வளவு|this much|prox quant|ta:pos:adj
            அவ்வளவு|det|அவ்வளவு|that much|dist quant|ta:pos:adj
            யாராவது|pron|யார்|someone / anyone|indef|ta:part:clitics
            நன்றாக|adv|நன்று|well / nicely|manner|ta:pos:adv
            எத்தனை|det|எத்தனை|how many?|q|ta:part:question
            ஆமாம்|intj|ஆமாம்|yes|affirm|ta:polite:chat
            ஆமா|intj|ஆமாம்|yes / yeah (spoken)|spoken affirm|ta:register:pecchu
            சரி|intj|சரி|okay / alright / fine|affirm|ta:polite:chat
            நன்றி|noun|நன்றி|thank you / gratitude|polite|ta:polite:chat
            வணக்கம்|intj|வணக்கம்|hello / greetings|polite|ta:polite:chat
            பரவாயில்லை|intj|பரவாயில்லை|no problem / it’s okay|reassurance|ta:polite:chat
            பரவாயில்ல|intj|பரவாயில்லை|no worries (spoken)|spoken|ta:register:pecchu
            ரொம்ப|adv|ரொம்ப|very / a lot (spoken)|spoken degree|ta:register:pecchu
            மிகவும்|adv|மிகவும்|very much (literary)|formal degree|ta:pos:adv
            நிறைய|adj|நிறைய|many / a lot of|quant|ta:pos:adj
            கொஞ்சம்|adv|கொஞ்சம்|a little / please|softener|ta:polite:ningal
            தயவுசெய்து|adv|தயவுசெய்து|please / kindly|polite|ta:polite:ningal
            இன்று|adv|இன்று|today|temp|ta:pos:adv
            இன்னைக்கு|adv|இன்று|today (spoken)|spoken temp|ta:register:pecchu
            நேற்று|adv|நேற்று|yesterday|temp|ta:pos:adv
            நாளை|adv|நாளை|tomorrow|temp|ta:pos:adv
            இப்போது|adv|இப்போது|now|temp|ta:pos:adv
            இப்போ|adv|இப்போது|now (spoken)|spoken temp|ta:register:pecchu
            இங்கே|adv|இங்கே|here|place|ta:pos:adv
            அங்கே|adv|அங்கே|there|place|ta:pos:adv
            அங்கு|adv|அங்கு|there|place|ta:pos:adv
            இங்கு|adv|இங்கு|here|place|ta:pos:adv
            மற்றும்|conj|மற்றும்|and|coord|ta:conj:core
            ஆனால்|conj|ஆனால்|but|advers|ta:conj:core
            அல்லது|conj|அல்லது|or|coord|ta:conj:core
            ஏனென்றால்|conj_sub|ஏனென்றால்|because|reason|ta:conj:core
            என்று|conj_sub|என்று|that (quotative)|quot|ta:conj:core
            ன்னு|conj_sub|என்று|that (spoken quot.)|spoken quot|ta:register:pecchu
            மேல்|prep|மேல்|on / above|postp|ta:case:gen_loc
            கீழ்|prep|கீழ்|under / below|postp|ta:case:gen_loc
            பிறகு|prep|பிறகு|after|postp|ta:case:dat_ku
            முன்|prep|முன்|before / in front|postp|ta:case:dat_ku
            உள்ளே|prep|உள்ளே|inside|postp|ta:case:dat_ku
            கூட|prep|கூட|with / even|postp/part|ta:case:inst_soc
            பற்றி|prep|பற்றி|about (+ acc. -ஐ)|postp|ta:case:acc_ai
            ஒரு|num|ஒன்று|one / a|card|ta:pos:propn_num
            ஒன்று|num|ஒன்று|one|card|ta:pos:propn_num
            இரண்டு|num|இரண்டு|two|card|ta:pos:propn_num
            ரெண்டு|num|இரண்டு|two (spoken)|spoken card|ta:register:pecchu
            மூன்று|num|மூன்று|three|card|ta:pos:propn_num
            நான்கு|num|நான்கு|four|card|ta:pos:propn_num
            ஐந்து|num|ஐந்து|five|card|ta:pos:propn_num
            நல்ல|adj|நல்ல|good / nice||ta:pos:adj
            புதிய|adj|புதிய|new||ta:pos:adj
            பெரிய|adj|பெரிய|big / great||ta:pos:adj
            சிறிய|adj|சிறிய|small||ta:pos:adj
            """
        var out: [String: ClosedSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 6 {
            out[normTa(c[0])] = ClosedSpec(pos: c[1], lemma: normTa(c[2]), gloss: c[3], subpos: c[4], cardId: c[5])
        }
        return out
    }()

    static let caseSuffixesTa: [CaseRule] = {
        let raw = """
            ிடமிருந்து|இடமிருந்து|ablative (from anim.)|abl|ta:case:gen_loc
            ிலிருந்து|இலிருந்து|ablative (from)|abl|ta:case:gen_loc
            க்காக|க்காக|benefactive (for)|ben|ta:case:dat_ku
            உக்காக|உக்காக|benefactive (for)|ben|ta:case:dat_ku
            ுடைய|உடைய|genitive (‘of’)|gen|ta:case:gen_loc
            ோடு|ஓடு|sociative (‘with’)|soc|ta:case:inst_soc
            ுடன்|உடன்|sociative (‘with’)|soc|ta:case:inst_soc
            ிடம்|இடம்|locative (anim. ‘with/at’)|loc|ta:case:gen_loc
            ுக்கு|உக்கு|dative (‘to/for’)|dat|ta:case:dat_ku
            க்கு|க்கு|dative (‘to/for’)|dat|ta:case:dat_ku
            ிற்கும்|இற்கும்|dative + -உம்|dat|ta:case:dat_ku
            ிற்கு|இற்கு|dative (‘to/for’)|dat|ta:case:dat_ku
            ால்|ஆல்|instrumental (‘by/with’)|inst|ta:case:inst_soc
            ில்|இல்|locative (‘in/at’)|loc|ta:case:gen_loc
            ின்|இன்|genitive (‘of’)|gen|ta:case:gen_loc
            ை|ஐ|accusative (DO -ஐ)|acc|ta:case:acc_ai
            ல|ல|spoken locative (= -இல்)|loc|ta:register:pecchu
            """
        return V2GrammarPackHelper.parseTableRows(raw).compactMap { c in
            guard c.count == 5 else { return nil }
            return CaseRule(mat: normTa(c[0]), disp: c[1], gloss: c[2], tag: c[3], cardId: c[4])
        }
    }()

    static let pngTableTa: [PngRule] = {
        let raw = """
            ீர்கள்|2pl/hon (-ஈர்கள்)|per=2,num=pl,polite=ningal
            ார்கள்|3pl.hum (-ஆர்கள்)|per=3,num=pl
            ீங்க|2pl/hon spoken (-ஈங்க)|per=2,num=pl,polite=ningal,register=spoken
            ாங்க|3pl spoken (-ஆங்க)|per=3,num=pl,register=spoken
            ேன்|1sg (-ஏன்)|per=1,num=sg
            ாய்|2sg (-ஆய்)|per=2,num=sg
            ான்|3sg.m (-ஆன்)|per=3,num=sg,gen=m
            ாள்|3sg.f (-ஆள்)|per=3,num=sg,gen=f
            ார்|3sg.hon (-ஆர்)|per=3,polite=hon
            ோம்|1pl (-ஓம்)|per=1,num=pl
            து|3sg.n (-அது)|per=3,num=sg,gen=n
            ன|3pl.n (-அன)|per=3,num=pl,gen=n
            """
        return V2GrammarPackHelper.parseTableRows(raw).compactMap { c in
            guard c.count == 3 else { return nil }
            return PngRule(suffix: normTa(c[0]), label: c[1], features: V2GrammarPackHelper.parseFeatMap(c[2]))
        }
    }()

    static let tenseInfixesTa: [TenseInfixRule] = {
        let raw = """
            ப்பட்ட|ப்பட்ட்|passive past (-ப்பட்ட்-)|tense=past,voice=pass|ta:tense:past
            ப்படுகிற|ப்படுகிற்|passive pres (-ப்படுகிற்-)|tense=pres,voice=pass|ta:tense:pres
            த்திருக்கிற|த்திருக்கிற்|pres perf|tense=pres,aspect=perf|ta:tense:past
            ந்திருக்கிற|ந்திருக்கிற்|pres perf|tense=pres,aspect=perf|ta:tense:past
            ியிருக்கிற|இயிருக்கிற்|pres perf|tense=pres,aspect=perf|ta:tense:past
            க்கின்ற|க்கின்ற்|pres (strong)|tense=pres|ta:tense:pres
            கின்ற|கின்ற்|pres|tense=pres|ta:tense:pres
            க்கிற|க்கிற்|pres (strong)|tense=pres|ta:tense:pres
            கிற|கிற்|pres|tense=pres|ta:tense:pres
            ற|ற்|spoken pres (-ற-)|tense=pres,register=spoken|ta:register:pecchu
            த்த|த்த்|past (-த்த்-)|tense=past|ta:tense:past
            ந்த|ந்த்|past (-ந்த்-)|tense=past|ta:tense:past
            ின|இன்|past (-இன்-)|tense=past|ta:tense:past
            ட்ட|ட்ட்|past (-ட்ட்-)|tense=past|ta:tense:past
            ற்ற|ற்ற்|past (-ற்ற்-)|tense=past|ta:tense:past
            ண்ட|ண்ட்|past (-ண்ட்-)|tense=past|ta:tense:past
            ப்ப|ப்ப்|future (strong -ப்ப்-)|tense=fut|ta:tense:fut
            வ|வ்|future (-வ்-)|tense=fut|ta:tense:fut
            ப|ப்|future (-ப்-)|tense=fut|ta:tense:fut
            """
        return V2GrammarPackHelper.parseTableRows(raw).compactMap { c in
            guard c.count == 5 else { return nil }
            return TenseInfixRule(
                infix: normTa(c[0]), disp: c[1], label: c[2],
                features: V2GrammarPackHelper.parseFeatMap(c[3]), cardId: c[4]
            )
        }
    }()

    static let nonfinEndingsTa: [NonfinRule] = {
        let raw = """
            வில்லை|neg past/pres (-வில்லை)|neg=yes|ta:verb:neg
            க்கவில்லை|neg past/pres (strong)|neg=yes|ta:verb:neg
            ாதீர்கள்|polite prohib. (‘please don’t’)|neg=yes,mood=imp,polite=ningal|ta:verb:neg
            ாதே|2sg prohib. (‘don’t!’)|neg=yes,mood=imp|ta:verb:neg
            லாம்|hortative / permissive (‘let’s / may’)|mood=hort|ta:verb:modal
            க்கலாம்|hortative / permissive (strong)|mood=hort|ta:verb:modal
            ுங்கள்|polite imperative (-உங்கள்)|mood=imp,polite=ningal|ta:polite:ningal
            ங்கள்|polite imperative (-ங்கள்)|mood=imp,polite=ningal|ta:polite:ningal
            ால்|conditional (‘if’)|mood=cond|ta:form:nonfin
            த்தால்|conditional (‘if’, strong)|mood=cond|ta:form:nonfin
            ந்தால்|conditional (‘if’)|mood=cond|ta:form:nonfin
            க்கும்|3n future / habitual (strong)|tense=fut,gen=n|ta:tense:fut
            ும்|3n future / habitual (-உம்)|tense=fut,gen=n|ta:tense:fut
            த்து|adv. participle (‘having ~ed’)|form=conv|ta:form:nonfin
            ந்து|adv. participle (‘having ~ed’)|form=conv|ta:form:nonfin
            க்க|infinitive (strong -க்க)|form=inf|ta:form:nonfin
            ி|adv. participle (-இ)|form=conv|ta:form:nonfin
            """
        return V2GrammarPackHelper.parseTableRows(raw).compactMap { c in
            guard c.count == 4 else { return nil }
            return NonfinRule(
                suffix: normTa(c[0]), label: c[1], features: V2GrammarPackHelper.parseFeatMap(c[2]), cardId: c[3]
            )
        }
    }()
}
