import Foundation

/// Static Kannada (`kn`, ಕನ್ನಡ + ISO-15919) normalization, romanizer, 7 cases, plurals, tense-PNG
/// verb tables, Bengaluru spoken contractions, and construction detector.
enum KnGrammarRules {
    struct FusedPronSpec: Sendable {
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

    struct CaseSuffixRule: Sendable {
        let suffix: String
        let gloss: String
        let tag: String
        let cardId: String
    }

    struct CliticRule: Sendable {
        let matra: String
        let display: String
        let gloss: String
        let role: String
        let cardId: String
    }

    struct CopSuffixRule: Sendable {
        let suffix: String
        let display: String
        let label: String
        let outPos: String
    }

    struct PluralSuffixRule: Sendable {
        let suffix: String
        let display: String
        let gloss: String
    }

    struct VerbEndingRule: Sendable {
        let suffix: String
        let label: String
        let features: [String: String]
        let cardId: String
    }

    static let viramaKn: UnicodeScalar = "\u{0CCD}"

    static let tokenRegexKn = try! NSRegularExpression(
        pattern:
            #"[\u0C80-\u0CFF]++|[0-9೦-೯]++(?:[.,][0-9೦-೯]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegexKn = try! NSRegularExpression(pattern: #"^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++$"#)
    static let numRegexKn = try! NSRegularExpression(pattern: #"^[0-9೦-೯]++(?:[.,][0-9೦-೯]++)*+$"#)
    static let knCharRegex = try! NSRegularExpression(pattern: #"[\u0C80-\u0CFF]"#)

    private static let indepV: [UnicodeScalar: String] = [
        "ಅ": "a", "ಆ": "ā", "ಇ": "i", "ಈ": "ī", "ಉ": "u", "ಊ": "ū",
        "ಋ": "ṛ", "ಎ": "e", "ಏ": "ē", "ಐ": "ai", "ಒ": "o", "ಓ": "ō", "ಔ": "au"
    ]
    private static let matraV: [UnicodeScalar: String] = [
        "ಾ": "ā", "ಿ": "i", "ೀ": "ī", "ು": "u", "ೂ": "ū",
        "ೃ": "ṛ", "ೆ": "e", "ೇ": "ē", "ೈ": "ai", "ೊ": "o", "ೋ": "ō", "ೌ": "au"
    ]
    private static let cons: [UnicodeScalar: String] = [
        "ಕ": "k", "ಖ": "kh", "ಗ": "g", "ಘ": "gh", "ಙ": "ṅ",
        "ಚ": "c", "ಛ": "ch", "ಜ": "j", "ಝ": "jh", "ಞ": "ñ",
        "ಟ": "ṭ", "ಠ": "ṭh", "ಡ": "ḍ", "ಢ": "ḍh", "ಣ": "ṇ",
        "ತ": "t", "ಥ": "th", "ದ": "d", "ಧ": "dh", "ನ": "n",
        "ಪ": "p", "ಫ": "ph", "ಬ": "b", "ಭ": "bh", "ಮ": "m",
        "ಯ": "y", "ರ": "r", "ಱ": "ṟ", "ಲ": "l", "ಳ": "ḷ", "ೞ": "ḻ", "ವ": "v",
        "ಶ": "ś", "ಷ": "ṣ", "ಸ": "s", "ಹ": "h"
    ]

    static func translateKannadaDigits(_ raw: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(raw.unicodeScalars.count)
        for sc in raw.unicodeScalars {
            if sc.value >= 0x0CE6 && sc.value <= 0x0CEF {
                out.append(UnicodeScalar(0x30 + (sc.value - 0x0CE6))!)
            } else {
                out.append(sc)
            }
        }
        return String(out)
    }

    static func normKn(_ text: String) -> String {
        let nfc = text.trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
        var out = String.UnicodeScalarView()
        out.reserveCapacity(nfc.unicodeScalars.count)
        for sc in nfc.unicodeScalars where sc != "\u{200D}" && sc != "\u{200C}" {
            out.append(sc)
        }
        return String(out)
    }

    static func foldKn(_ text: String) -> String {
        V2GrammarPackHelper.collapseWhitespace(normKn(text))
    }

    static func romanizeKn(_ word: String) -> String {
        let s = Array(normKn(word).unicodeScalars)
        guard !s.isEmpty else { return "" }
        var out = ""
        out.reserveCapacity(s.count * 2)
        var i = 0
        let n = s.count
        while i < n {
            let ch = s[i]
            if let cRom = cons[ch] {
                if i + 1 < n && s[i + 1] == viramaKn {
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
                appendNonConsonantKn(ch, into: &out)
                i += 1
            }
        }
        return out
    }

    private static func appendNonConsonantKn(_ ch: UnicodeScalar, into out: inout String) {
        if let iv = indepV[ch] {
            out += iv
        } else if ch == "\u{0C82}" {
            out += "ṁ"
        } else if ch == "\u{0C83}" {
            out += "ḥ"
        } else if ch.value >= 0x0CE6 && ch.value <= 0x0CEF {
            out.unicodeScalars.append(UnicodeScalar(0x30 + (ch.value - 0x0CE6))!)
        } else if ch.value >= 0x30 && ch.value <= 0x39 {
            out.unicodeScalars.append(ch)
        }
    }

    static let fusedPronKn: [String: FusedPronSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            ನನ್ನನ್ನು|pron|ನಾನು|me (acc.)|ನನ್ನ|ಅನ್ನು|acc.|1sg acc|kn:case:acc_annu|kn:pron:core
            ನನಗೆ|pron|ನಾನು|to me / I have-know|ನನ|ಗೆ|dat.|1sg dat|kn:case:dat_ge|kn:pron:core
            ನನ್ನ|pron|ನಾನು|my (gen.)|ನನ್|ಅ|gen.|1sg gen|kn:case:gen_loc|kn:pron:core
            ನನ್ನಿಂದ|pron|ನಾನು|by / from me|ನನ್ನ|ಇಂದ|inst/abl|1sg inst|kn:case:inst_inda|kn:pron:core
            ನಾನೇ|pron|ನಾನು|I myself! (emph.)|ನಾನು|ಏ|emph. only|1sg emph|kn:part:clitics|kn:pron:core
            ನಮ್ಮನ್ನು|pron|ನಾವು|us (acc.)|ನಮ್ಮ|ಅನ್ನು|acc.|1pl acc|kn:case:acc_annu|kn:pron:core
            ನಮಗೆ|pron|ನಾವು|to us / we have|ನಮ|ಗೆ|dat.|1pl dat|kn:case:dat_ge|kn:pron:core
            ನಮ್ಮ|pron|ನಾವು|our (gen.)|ನಮ್|ಅ|gen.|1pl gen|kn:case:gen_loc|kn:pron:core
            ನಿನ್ನನ್ನು|pron|ನೀನು|you (2sg acc.)|ನಿನ್ನ|ಅನ್ನು|acc.|2sg acc|kn:case:acc_annu|kn:polite:nivu_ninu
            ನಿನಗೆ|pron|ನೀನು|to you (2sg)|ನಿನ|ಗೆ|dat.|2sg dat|kn:case:dat_ge|kn:polite:nivu_ninu
            ನಿನ್ನ|pron|ನೀನು|your (2sg)|ನಿನ್|ಅ|gen.|2sg gen|kn:case:gen_loc|kn:polite:nivu_ninu
            ನಿಮ್ಮನ್ನು|pron|ನೀವು|you (polite/pl. acc.)|ನಿಮ್ಮ|ಅನ್ನು|acc.|2pl/hon acc|kn:polite:nivu_ninu|kn:case:acc_annu
            ನಿಮಗೆ|pron|ನೀವು|to you (polite/pl.)|ನಿಮ|ಗೆ|dat.|2pl/hon dat|kn:polite:nivu_ninu|kn:case:dat_ge
            ನಿಮ್ಮ|pron|ನೀವು|your (polite/pl.)|ನಿಮ್|ಅ|gen.|2pl/hon gen|kn:polite:nivu_ninu|kn:case:gen_loc
            ಅವನನ್ನು|pron|ಅವನು|him (acc.)|ಅವನ|ಅನ್ನು|acc.|3sg.m acc|kn:case:acc_annu|kn:pron:core
            ಅವನಿಗೆ|pron|ಅವನು|to him|ಅವನಿ|ಗೆ|dat.|3sg.m dat|kn:case:dat_ge|kn:pron:core
            ಅವನ|pron|ಅವನು|his (gen.)|ಅವನ|ಅ|gen.|3sg.m gen|kn:case:gen_loc|kn:pron:core
            ಅವಳನ್ನು|pron|ಅವಳು|her (acc.)|ಅವಳ|ಅನ್ನು|acc.|3sg.f acc|kn:case:acc_annu|kn:pron:core
            ಅವಳಿಗೆ|pron|ಅವಳು|to her|ಅವಳಿ|ಗೆ|dat.|3sg.f dat|kn:case:dat_ge|kn:pron:core
            ಅವಳ|pron|ಅವಳು|her (gen.)|ಅವಳ|ಅ|gen.|3sg.f gen|kn:case:gen_loc|kn:pron:core
            ಅವರನ್ನು|pron|ಅವರು|them / him-her (hon. acc.)|ಅವರ|ಅನ್ನು|acc.|3pl/hon acc|kn:polite:nivu_ninu|kn:case:acc_annu
            ಅವರಿಗೆ|pron|ಅವರು|to them / hon.|ಅವರಿ|ಗೆ|dat.|3pl/hon dat|kn:polite:nivu_ninu|kn:case:dat_ge
            ಅವರ|pron|ಅವರು|their / hon. (gen.)|ಅವರ|ಅ|gen.|3pl/hon gen|kn:polite:nivu_ninu|kn:case:gen_loc
            ಅದನ್ನು|pron|ಅದು|that / it (acc.)|ಅದ|ಅನ್ನು|acc.|3sg.n acc|kn:case:acc_annu|kn:pron:core
            ಅದಕ್ಕೆ|pron|ಅದು|to/for that|ಅದ|ಕ್ಕೆ|dat.|3sg.n dat|kn:case:dat_ge|kn:pron:core
            ಇದನ್ನು|pron|ಇದು|this (acc.)|ಇದ|ಅನ್ನು|acc.|3sg.n acc|kn:case:acc_annu|kn:pron:core
            ಇದಕ್ಕೆ|pron|ಇದು|to/for this|ಇದ|ಕ್ಕೆ|dat.|3sg.n dat|kn:case:dat_ge|kn:pron:core
            ತನ್ನ|pron|ತಾನು|one’s own (gen.)|ತನ್|ಅ|refl gen|refl gen|kn:case:gen_loc|kn:pron:core
            ತನಗೆ|pron|ತಾನು|to oneself|ತನ|ಗೆ|refl dat|refl dat|kn:case:dat_ge|kn:pron:core
            ಯಾರಿಗೆ|pron|ಯಾರು|to whom?|ಯಾರಿ|ಗೆ|dat.|q dat|kn:case:dat_ge|kn:part:question
            ಯಾರನ್ನು|pron|ಯಾರು|whom?|ಯಾರ|ಅನ್ನು|acc.|q acc|kn:case:acc_annu|kn:part:question
            """
        ).map {
            (
                $0[0],
                FusedPronSpec(
                    pos: $0[1], lemma: $0[2], gloss: $0[3], stemDisp: $0[4],
                    postpDisp: $0[5], postpGloss: $0[6], subpos: $0[7], card1: $0[8], card2: $0[9]
                )
            )
        }
    )

    static let irregVerbsKn: [String: IrregVerbSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            ಇದ್ದೇನೆ|ಇರು|verb|am (1sg)|1sg pres|per=1,num=sg,tense=pres|kn:verb:iru_copula
            ಇದ್ದೀಯ|ಇರು|verb|are (2sg ನೀನು)|2sg pres|per=2,num=sg,tense=pres|kn:verb:iru_copula
            ಇದ್ದೀರಿ|ಇರು|verb|are (2pl/hon ನೀವು)|2pl/hon pres|per=2,polite=nivu,tense=pres|kn:polite:nivu_ninu
            ಇದ್ದಾನೆ|ಇರು|verb|is (3sg.m)|3sg.m pres|per=3,gen=m,tense=pres|kn:verb:iru_copula
            ಇದ್ದಾಳೆ|ಇರು|verb|is (3sg.f)|3sg.f pres|per=3,gen=f,tense=pres|kn:verb:iru_copula
            ಇದ್ದಾರೆ|ಇರು|verb|are / is (3pl/hon)|3pl/hon pres|per=3,num=pl,tense=pres|kn:polite:nivu_ninu
            ಇದೆ|ಇರು|verb|is / there is (3sg.n)|3sg.n pres|per=3,gen=n,tense=pres|kn:verb:iru_copula
            ಇವೆ|ಇರು|verb|are (3pl.n)|3pl.n pres|per=3,gen=n,num=pl,tense=pres|kn:verb:iru_copula
            ಇತ್ತು|ಇರು|verb|was (3sg.n)|3sg.n past|per=3,gen=n,tense=past|kn:verb:iru_copula
            ಚೆನ್ನಾಗಿದ್ದೇನೆ|ಚೆನ್ನಾಗಿರು|verb|I’m doing well!|1sg pres|per=1,num=sg,tense=pres|kn:polite:chat
            ಚೆನ್ನಾಗಿದ್ದೀನಿ|ಚೆನ್ನಾಗಿರು|verb|I’m good! (spoken)|spoken 1sg|per=1,register=spoken|kn:register:spoken
            ಚೆನ್ನಾಗಿದ್ದೀರಾ|ಚೆನ್ನಾಗಿರು|verb|are you well? (+ -ಆ Q)|hon pres + Q|polite=nivu,q=yes|kn:polite:chat
            ಚೆನ್ನಾಗಿದೆ|ಚೆನ್ನಾಗಿರು|verb|it’s very nice / good!|3sg.n pres|per=3,gen=n,tense=pres|kn:polite:chat
            ಹೇಗಿದ್ದೀರಿ|ಹೇಗಿರು|verb|how are you? (polite)|hon pres|polite=nivu,q=yes|kn:polite:chat
            ಹೇಗಿದ್ದೀಯ|ಹೇಗಿರು|verb|how are you? (2sg)|2sg pres|per=2,q=yes|kn:polite:nivu_ninu
            ಮಾಡ್ತೀನಿ|ಮಾಡು|verb|do / will do (spoken 1sg)|spoken = ಮಾಡುತ್ತೇನೆ|per=1,tense=pres,register=spoken|kn:register:spoken
            ಹೋಗ್ತೀನಿ|ಹೋಗು|verb|go / will go (spoken 1sg)|spoken = ಹೋಗುತ್ತೇನೆ|per=1,tense=pres,register=spoken|kn:register:spoken
            ಬರ್ತೀನಿ|ಬರು|verb|come / coming (spoken 1sg)|spoken = ಬರುತ್ತೇನೆ|per=1,tense=pres,register=spoken|kn:register:spoken
            ಹೇಳ್ತೀನಿ|ಹೇಳು|verb|tell / will tell (spoken)|spoken = ಹೇಳುತ್ತೇನೆ|per=1,tense=pres,register=spoken|kn:register:spoken
            ಬಂದೆ|ಬರು|verb|came (1sg)|1sg past|per=1,num=sg,tense=past|kn:tense:past
            ಬಂದೆನು|ಬರು|verb|came (1sg lit.)|1sg past|per=1,num=sg,tense=past|kn:tense:past
            ಬಂದನು|ಬರು|verb|came (3sg.m)|3sg.m past|per=3,gen=m,tense=past|kn:tense:past
            ಬಂದ|ಬರು|verb|came (3m) / who came|past / rel. ptcp.|tense=past|kn:tense:past
            ಬಂದಳು|ಬರು|verb|came (3sg.f)|3sg.f past|per=3,gen=f,tense=past|kn:tense:past
            ಬಂದರು|ಬರು|verb|came (3pl/hon)|3pl/hon past|per=3,num=pl,tense=past|kn:tense:past
            ಬಂತು|ಬರು|verb|came (3sg.n)|3sg.n past|per=3,gen=n,tense=past|kn:tense:past
            ಬನ್ನಿ|ಬರು|verb|welcome! / please come|polite imp (-ಇ)|polite=nivu,mood=imp|kn:polite:nivu_ninu
            ಬಾ|ಬರು|verb|come! (2sg ನೀನು)|2sg imp|per=2,mood=imp|kn:polite:nivu_ninu
            ಬಂದರೆ|ಬರು|verb|if (one) comes|conditional (-ದರೆ)|mood=cond|kn:form:nonfin
            ಬರಲಿಲ್ಲ|ಬರು|verb|did not come|past neg|neg=yes,tense=past|kn:verb:neg
            ಹೋದೆ|ಹೋಗು|verb|went (1sg)|1sg past|per=1,num=sg,tense=past|kn:tense:past
            ಹೋದನು|ಹೋಗು|verb|went (3sg.m)|3sg.m past|per=3,gen=m,tense=past|kn:tense:past
            ಹೋದರು|ಹೋಗು|verb|went (3pl/hon)|3pl/hon past|per=3,num=pl,tense=past|kn:tense:past
            ಹೋಗೋಣ|ಹೋಗು|verb|let’s go!|1pl hortative (-ಓಣ)|per=1,num=pl,mood=hort|kn:form:nonfin
            ಹೋಗಿ|ಹೋಗು|verb|please go / having gone|polite imp / conv|polite=nivu|kn:polite:nivu_ninu
            ಕೊಂಡನು|ಕೊಳ್ಳು|verb|bought / took (3sg.m)|3sg.m past|per=3,gen=m,tense=past|kn:tense:past
            ಕೊಡಿ|ಕೊಡು|verb|please give! (ನೀವು)|polite imp (-ಇ)|polite=nivu,mood=imp|kn:polite:nivu_ninu
            ಹೇಳಿ|ಹೇಳು|verb|please tell! (ನೀವು)|polite imp (-ಇ)|polite=nivu,mood=imp|kn:polite:nivu_ninu
            ಕುಳಿತುಕೊಳ್ಳಿ|ಕುಳಿತುಕೊಳ್ಳು|verb|please sit down!|polite imp (-ಇ)|polite=nivu,mood=imp|kn:polite:nivu_ninu
            ಆಯಿತು|ಆಗು|verb|happened / done / okay!|3sg.n past|gen=n,tense=past|kn:tense:past
            ಆಯ್ತು|ಆಗು|verb|okay / done! (spoken)|spoken 3n past|gen=n,tense=past,register=spoken|kn:register:spoken
            ಆಯ್ತಾ|ಆಗು|verb|happened? / had (meal)?|spoken past + -ಆ Q|q=yes,register=spoken|kn:register:spoken
            ಆಗಿದ್ದ|ಆಗು|verb|had become / was|rel. past|tense=past|kn:tense:past
            ಗೊತ್ತು|ಗೊತ್ತು|verb|know / is known (+ dat)|experiencer|tense=pres|kn:verb:modal
            ಗೊತ್ತಾ|ಗೊತ್ತು|verb|do you know? (+ -ಆ Q)|experiencer + Q|q=yes|kn:part:question
            ಗೊತ್ತಿಲ್ಲ|ಗೊತ್ತು|verb|don’t know (+ dat)|neg experiencer|neg=yes|kn:verb:neg
            ಬೇಕು|ಬೇಕು|aux|want / need / must|modal|modal=need|kn:verb:modal
            ಬೇಡ|ಬೇಡ|aux|don’t want / don’t! (2sg)|neg modal|neg=yes,mood=imp|kn:verb:neg
            ಬೇಡಿ|ಬೇಡ|aux|please don’t! (ನೀವು)|polite prohib (-ಇ)|neg=yes,polite=nivu,mood=imp|kn:verb:neg
            ಸಾಕು|ಸಾಕು|aux|enough!|modal||kn:verb:modal
            ಇಲ್ಲ|ಇಲ್ಲ|part|no / is not / did not|exist/past neg|neg=yes|kn:verb:neg
            ಅಲ್ಲ|ಅಲ್ಲ|part|is NOT (equational neg.)|identity neg|neg=yes|kn:verb:neg
            """
        ).map {
            (
                $0[0],
                IrregVerbSpec(
                    lemma: $0[1], pos: $0[2], gloss: $0[3], subpos: $0[4],
                    features: V2GrammarPackHelper.parseFeatMap($0[5]), cardId: $0[6]
                )
            )
        }
    )

    static let closedKn: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            ನಾನು|pron|ನಾನು|I|1sg|kn:pron:core
            ನಾವು|pron|ನಾವು|we|1pl|kn:pron:core
            ನೀನು|pron|ನೀನು|you (intimate sg.)|2sg|kn:polite:nivu_ninu
            ನೀವು|pron|ನೀವು|you (polite / plural)|2pl/hon|kn:polite:nivu_ninu
            ಅವನು|pron|ಅವನು|he (that man)|3sg m|kn:pron:core
            ಇವನು|pron|ಇವನು|he (this man)|3sg m prox|kn:pron:core
            ಅವಳು|pron|ಅವಳು|she (that woman)|3sg f|kn:pron:core
            ಇವಳು|pron|ಇವಳು|she (this woman)|3sg f prox|kn:pron:core
            ಅವರು|pron|ಅವರು|they / he-she (honorific)|3pl/hon|kn:polite:nivu_ninu
            ಇವರು|pron|ಇವರು|they / he-she (hon. prox)|3pl/hon|kn:polite:nivu_ninu
            ಅದು|pron|ಅದು|that / it (non-human)|3sg n|kn:pron:core
            ಇದು|pron|ಇದು|this / it|3sg n prox|kn:pron:core
            ತಾನು|pron|ತಾನು|oneself|refl|kn:pron:core
            ಎಲ್ಲರು|pron|ಎಲ್ಲರು|everyone|quant hum|kn:plural:galu_aru
            ಎಲ್ಲಾ|det|ಎಲ್ಲಾ|all / every|quant|kn:pos:adj
            ಈ|det|ಈ|this / these|prox det|kn:pron:core
            ಆ|det|ಆ|that / those|dist det|kn:pron:core
            ಯಾವ|det|ಯಾವ|which?|q det|kn:part:question
            ಏನು|pron|ಏನು|what?|q|kn:part:question
            ಯಾರು|pron|ಯಾರು|who?|q|kn:part:question
            ಎಲ್ಲಿ|adv|ಎಲ್ಲಿ|where?|q|kn:part:question
            ಯಾವಾಗ|adv|ಯಾವಾಗ|when?|q|kn:part:question
            ಯಾಕೆ|adv|ಯಾಕೆ|why?|q|kn:part:question
            ಏಕೆ|adv|ಏಕೆ|why? (formal)|q|kn:part:question
            ಹೇಗೆ|adv|ಹೇಗೆ|how?|q|kn:part:question
            ಎಷ್ಟು|det|ಎಷ್ಟು|how much / how many?|q|kn:part:question
            ಹೌದು|intj|ಹೌದು|yes|affirm|kn:polite:chat
            ಸರಿ|intj|ಸರಿ|okay / alright / right|affirm|kn:polite:chat
            ಧನ್ಯವಾದ|noun|ಧನ್ಯವಾದ|thank you|polite|kn:polite:chat
            ಧನ್ಯವಾದಗಳು|noun|ಧನ್ಯವಾದ|thank you very much|pl polite|kn:polite:chat
            ನಮಸ್ಕಾರ|intj|ನಮಸ್ಕಾರ|hello / greetings|polite|kn:polite:chat
            ಪರವಾಗಿಲ್ಲ|intj|ಪರವಾಗಿಲ್ಲ|no problem / it’s fine|reassurance|kn:polite:chat
            ದಯವಿಟ್ಟು|adv|ದಯವಿಟ್ಟು|please / kindly|polite|kn:polite:nivu_ninu
            ತುಂಬಾ|adv|ತುಂಬಾ|very / a lot|degree|kn:pos:adv
            ಸ್ವಲ್ಪ|adv|ಸ್ವಲ್ಪ|a little / please|softener|kn:polite:nivu_ninu
            ಈಗ|adv|ಈಗ|now|temp|kn:pos:adv
            ಇಂದು|adv|ಇಂದು|today|temp|kn:pos:adv
            ಇವತ್ತು|adv|ಇವತ್ತು|today (spoken)|temp|kn:register:spoken
            ನಿನ್ನೆ|adv|ನಿನ್ನೆ|yesterday|temp|kn:pos:adv
            ನಾಳೆ|adv|ನಾಳೆ|tomorrow|temp|kn:pos:adv
            ಇಲ್ಲಿ|adv|ಇಲ್ಲಿ|here|place|kn:pos:adv
            ಅಲ್ಲಿ|adv|ಅಲ್ಲಿ|there|place|kn:pos:adv
            ಹೊರಗೆ|adv|ಹೊರಗೆ|outside|place|kn:pos:adv
            ಒಳಗೆ|adv|ಒಳಗೆ|inside|place|kn:pos:adv
            ಇನ್ನೂ|adv|ಇನ್ನೂ|still / yet / more|temp|kn:pos:adv
            ಇಲ್ಲಿಂದ|adv|ಇಲ್ಲಿ|from here|place+abl|kn:case:inst_inda
            ಆಕೆ|pron|ಆಕೆ|she (polite)|3sg f|kn:pron:core
            ಆಕೆಯ|pron|ಆಕೆ|her (polite gen.)|3sg f gen|kn:case:gen_loc
            ಮೊದಲ|adj|ಮೊದಲು|first|ord|kn:pos:adj
            ಎಂಬುದು|conj_sub|ಎಂಬುದು|that / the fact that|quot nom|kn:conj:core
            ಮತ್ತು|conj|ಮತ್ತು|and|coord|kn:conj:core
            ಆದರೆ|conj|ಆದರೆ|but / however|advers|kn:conj:core
            ಅಥವಾ|conj|ಅಥವಾ|or|coord|kn:conj:core
            ಏಕೆಂದರೆ|conj_sub|ಏಕೆಂದರೆ|because|reason|kn:conj:core
            ಎಂದು|conj_sub|ಎಂದು|that (quotative)|quot|kn:conj:core
            ಅಂತ|conj_sub|ಎಂದು|that (spoken quot.)|spoken quot|kn:register:spoken
            ಮೇಲೆ|prep|ಮೇಲೆ|on / above / after|postp|kn:case:gen_loc
            ಕೆಳಗೆ|prep|ಕೆಳಗೆ|under / below|postp|kn:case:gen_loc
            ಜೊತೆ|prep|ಜೊತೆ|with / together (+ gen)|postp|kn:case:gen_loc
            ಬಗ್ಗೆ|prep|ಬಗ್ಗೆ|about (+ gen)|postp|kn:case:gen_loc
            ನಂತರ|prep|ನಂತರ|after|postp|kn:case:gen_loc
            ಮೊದಲು|prep|ಮೊದಲು|before / first|postp/adv|kn:case:gen_loc
            ಮುಂದೆ|prep|ಮುಂದೆ|in front / ahead|postp|kn:case:gen_loc
            ಹಿಂದೆ|prep|ಹಿಂದೆ|behind / ago|postp|kn:case:gen_loc
            ಹತ್ತಿರ|prep|ಹತ್ತಿರ|near / with (have)|postp|kn:case:gen_loc
            ಒಂದು|num|ಒಂದು|one / a|card|kn:pos:propn_num
            ಎರಡು|num|ಎರಡು|two|card|kn:pos:propn_num
            ಮೂರು|num|ಮೂರು|three|card|kn:pos:propn_num
            ನಾಲ್ಕು|num|ನಾಲ್ಕು|four|card|kn:pos:propn_num
            ಐದು|num|ಐದು|five|card|kn:pos:propn_num
            ಹತ್ತು|num|ಹತ್ತು|ten|card|kn:pos:propn_num
            ಇಬ್ಬರು|num|ಇಬ್ಬರು|two people (human)|hum num|kn:plural:galu_aru
            ಮೂವರು|num|ಮೂವರು|three people (human)|hum num|kn:plural:galu_aru
            ಹೊಸ|adj|ಹೊಸ|new||kn:pos:adj
            ದೊಡ್ಡ|adj|ದೊಡ್ಡ|big / elder||kn:pos:adj
            ಚಿಕ್ಕ|adj|ಚಿಕ್ಕ|small / young||kn:pos:adj
            ಒಳ್ಳೆಯ|adj|ಒಳ್ಳೆಯ|good / fine||kn:pos:adj
            ಹಳೆಯ|adj|ಹಳೆಯ|old||kn:pos:adj
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0[4], cardId: $0[5])) }
    )

    static let caseSuffixesKn: [CaseSuffixRule] = V2GrammarPackHelper.parseTableRows(
        """
        ಯಲ್ಲಿ|locative (-ಅಲ್ಲಿ)|loc|kn:case:gen_loc
        ದಲ್ಲಿ|locative (-ಅಲ್ಲಿ)|loc|kn:case:gen_loc
        ಿನಲ್ಲಿ|locative (-ಅಲ್ಲಿ)|loc|kn:case:gen_loc
        ನಲ್ಲಿ|locative (-ಅಲ್ಲಿ)|loc|kn:case:gen_loc
        ಲ್ಲಿ|locative (-ಅಲ್ಲಿ)|loc|kn:case:gen_loc
        ೇಲಿ|spoken locative (= -ಅಲ್ಲಿ)|loc|kn:register:spoken
        ಯನ್ನು|accusative (-ಅನ್ನು)|acc|kn:case:acc_annu
        ವನ್ನು|accusative (-ಅನ್ನು)|acc|kn:case:acc_annu
        ನನ್ನು|accusative (-ಅನ್ನು)|acc|kn:case:acc_annu
        ನ್ನು|accusative (-ಅನ್ನು)|acc|kn:case:acc_annu
        ಯಿಂದ|inst / abl (-ಇಂದ)|inst|kn:case:inst_inda
        ದಿಂದ|inst / abl (-ಇಂದ)|inst|kn:case:inst_inda
        ಿನಿಂದ|inst / abl (-ಇಂದ)|inst|kn:case:inst_inda
        ನಿಂದ|inst / abl (-ಇಂದ)|inst|kn:case:inst_inda
        ಿಂದ|inst / abl (-ಇಂದ)|inst|kn:case:inst_inda
        ಕ್ಕಾಗಿ|benefactive (‘for’)|ben|kn:case:dat_ge
        ಗಾಗಿ|benefactive (‘for’)|ben|kn:case:dat_ge
        ಕ್ಕೆ|dative (-ಕ್ಕೆ)|dat|kn:case:dat_ge
        ನಿಗೆ|dative (-ಗೆ)|dat|kn:case:dat_ge
        ಿಗೆ|dative (-ಗೆ)|dat|kn:case:dat_ge
        ಗೆ|dative (-ಗೆ)|dat|kn:case:dat_ge
        ಯು|nominative (-ಉ)|nom|kn:pos:noun
        ವು|nominative (-ವು)|nom|kn:pos:noun
        ಿನ|genitive (-ಅ)|gen|kn:case:gen_loc
        ದ|genitive (-ಅ)|gen|kn:case:gen_loc
        ಯ|genitive (-ಅ)|gen|kn:case:gen_loc
        ನ|genitive (-ಅ)|gen|kn:case:gen_loc
        """
    ).map { CaseSuffixRule(suffix: $0[0], gloss: $0[1], tag: $0[2], cardId: $0[3]) }

    static let cliticsKn: [CliticRule] = [
        CliticRule(matra: "ಾ", display: "ಆ", gloss: "yes/no question?", role: "q_clitic", cardId: "kn:part:question"),
        CliticRule(matra: "ೇ", display: "ಏ", gloss: "emphatic ‘only’", role: "focus_clitic", cardId: "kn:part:clitics"),
        CliticRule(matra: "ೂ", display: "ಊ", gloss: "also / and", role: "clitic", cardId: "kn:part:clitics")
    ]

    static let copSuffixesKn: [CopSuffixRule] = V2GrammarPackHelper.parseTableRows(
        """
        ವಾಗಿದೆ|ಆಗಿದೆ|is / has become (-ಆಗಿದೆ)|noun
        ಯಾಗಿದೆ|ಆಗಿದೆ|is / has become (-ಆಗಿದೆ)|noun
        ಾಗಿದೆ|ಆಗಿದೆ|is / has become (-ಆಗಿದೆ)|noun
        ವಾಗಿದ್ದಾರೆ|ಆಗಿದ್ದಾರೆ|are (3pl.hon -ಆಗಿದ್ದಾರೆ)|noun
        ಯಾಗಿದ್ದಾರೆ|ಆಗಿದ್ದಾರೆ|are (3pl.hon -ಆಗಿದ್ದಾರೆ)|noun
        ಾಗಿದ್ದಳು|ಆಗಿದ್ದಳು|was (3sg.f -ಆಗಿದ್ದಳು)|noun
        ಯಾಗಿದ್ದಳು|ಆಗಿದ್ದಳು|was (3sg.f -ಆಗಿದ್ದಳು)|noun
        ಾಗಿದ್ದನು|ಆಗಿದ್ದನು|was (3sg.m -ಆಗಿದ್ದನು)|noun
        ಯಾಗಿದ್ದನು|ಆಗಿದ್ದನು|was (3sg.m -ಆಗಿದ್ದನು)|noun
        ವಾಗಿ|ಆಗಿ|adverbial (-ಆಗಿ)|adv
        ಯಾಗಿ|ಆಗಿ|adverbial (-ಆಗಿ)|adv
        ಾಗಿ|ಆಗಿ|adverbial (-ಆಗಿ)|adv
        ವಲ್ಲ|ಅಲ್ಲ|is NOT (-ಅಲ್ಲ)|noun
        ಯಲ್ಲ|ಅಲ್ಲ|is NOT (-ಅಲ್ಲ)|noun
        ದಲ್ಲ|ಅಲ್ಲ|is NOT (-ಅಲ್ಲ)|adj
        """
    ).map { CopSuffixRule(suffix: $0[0], display: $0[1], label: $0[2], outPos: $0[3]) }

    static let pluralSuffixesKn: [PluralSuffixRule] = [
        PluralSuffixRule(suffix: "ಗಳು", display: "ಗಳು", gloss: "plural (-ಗಳು)"),
        PluralSuffixRule(suffix: "ಗಳ", display: "ಗಳು", gloss: "plural (-ಗಳು)"),
        PluralSuffixRule(suffix: "ಂದಿರು", display: "ಂದಿರು", gloss: "kinship plural"),
        PluralSuffixRule(suffix: "ರು", display: "ಅರು", gloss: "human plural (-ಅರು)"),
        PluralSuffixRule(suffix: "ರ", display: "ಅರು", gloss: "human plural (-ಅರು)")
    ]

    static let verbEndingsKn: [VerbEndingRule] = V2GrammarPackHelper.parseTableRows(
        """
        ುತ್ತಿದ್ದೇನೆ|1sg pres prog|per=1,num=sg,aspect=prog|kn:aspect:prog_perf
        ುತ್ತಿದ್ದೀರಿ|2pl/hon pres prog|per=2,polite=nivu,aspect=prog|kn:aspect:prog_perf
        ುತ್ತಿದ್ದಾರೆ|3pl/hon pres prog|per=3,num=pl,aspect=prog|kn:aspect:prog_perf
        ುತ್ತಿದ್ದಾನೆ|3sg.m pres prog|per=3,gen=m,aspect=prog|kn:aspect:prog_perf
        ುತ್ತಿದ್ದಾಳೆ|3sg.f pres prog|per=3,gen=f,aspect=prog|kn:aspect:prog_perf
        ಿದ್ದೇನೆ|1sg pres perf|per=1,num=sg,aspect=perf|kn:aspect:prog_perf
        ಿದ್ದಾರೆ|3pl/hon pres perf|per=3,num=pl,aspect=perf|kn:aspect:prog_perf
        ಿದೆ|1sg past / 3n pres perf|tense=past|kn:tense:past
        ್ತೀನಿ|1sg non-past (spoken)|per=1,num=sg,tense=pres,register=spoken|kn:register:spoken
        ್ತೀರಾ|2pl/hon non-past Q (spoken)|per=2,polite=nivu,q=yes,register=spoken|kn:register:spoken
        ್ತಾರೆ|3pl/hon non-past (spoken)|per=3,num=pl,tense=pres,register=spoken|kn:register:spoken
        ುತ್ತೇನೆ|1sg non-past (-ಉತ್ತೇನೆ)|per=1,num=sg,tense=pres|kn:tense:nonpast
        ುತ್ತೇವೆ|1pl non-past (-ಉತ್ತೇವೆ)|per=1,num=pl,tense=pres|kn:tense:nonpast
        ುತ್ತೀಯ|2sg non-past (ನೀನು)|per=2,num=sg,tense=pres|kn:tense:nonpast
        ುತ್ತೀರಿ|2pl/hon non-past (ನೀವು)|per=2,polite=nivu,tense=pres|kn:polite:nivu_ninu
        ುತ್ತಾನೆ|3sg.m non-past|per=3,gen=m,tense=pres|kn:tense:nonpast
        ುತ್ತಾಳೆ|3sg.f non-past|per=3,gen=f,tense=pres|kn:tense:nonpast
        ುತ್ತಾರೆ|3pl/hon non-past|per=3,num=pl,tense=pres|kn:tense:nonpast
        ುತ್ತದೆ|3sg.n non-past|per=3,gen=n,tense=pres|kn:tense:nonpast
        ುತ್ತವೆ|3pl.n non-past|per=3,gen=n,num=pl,tense=pres|kn:tense:nonpast
        ಿದೆನು|1sg past (-ಇದೆನು)|per=1,num=sg,tense=past|kn:tense:past
        ಿದೆವು|1pl past (-ಇದೆವು)|per=1,num=pl,tense=past|kn:tense:past
        ಿದನು|3sg.m past (-ಇದನು)|per=3,gen=m,tense=past|kn:tense:past
        ಿದಳು|3sg.f past (-ಇದಳು)|per=3,gen=f,tense=past|kn:tense:past
        ಿದರು|3pl/hon past (-ಇದರು)|per=3,num=pl,tense=past|kn:tense:past
        ಿತು|3sg.n past (-ಇತು)|per=3,gen=n,tense=past|kn:tense:past
        ುವೆನು|1sg lit. future (-ಉವೆನು)|per=1,num=sg,tense=fut|kn:tense:fut_lit
        ುವೆವು|1pl lit. future (-ಉವೆವು)|per=1,num=pl,tense=fut|kn:tense:fut_lit
        ುವೆ|1sg lit. future (-ಉವೆ)|per=1,num=sg,tense=fut|kn:tense:fut_lit
        ುವರು|3pl/hon lit. future|per=3,num=pl,tense=fut|kn:tense:fut_lit
        ುವುದಕ್ಕೆ|gerund + dative (‘in order to’)|form=ger,case=dat|kn:form:nonfin
        ುವುದಿಲ್ಲ|non-past neg (-ಉವುದಿಲ್ಲ)|neg=yes,tense=pres|kn:verb:neg
        ಲಿಲ್ಲ|past neg (-ಲಿಲ್ಲ)|neg=yes,tense=past|kn:verb:neg
        ಬೇಡಿ|polite prohib. (‘please don’t’)|neg=yes,polite=nivu,mood=imp|kn:verb:neg
        ಬಾರದು|prohibitive (‘must not’)|neg=yes|kn:verb:neg
        ಿದರೆ|conditional (‘if’ -ಇದರೆ)|mood=cond|kn:form:nonfin
        ಿದಾಗ|temporal (‘when’ -ಇದಾಗ)|form=part,tense=past|kn:form:nonfin
        ುವಾಗ|temporal (‘while’ -ಉವಾಗ)|form=part,tense=pres|kn:form:nonfin
        ಿಸಿದನು|3sg.m causative past|per=3,gen=m,tense=past|kn:tense:past
        ಿಸಿದರು|3pl/hon causative past|per=3,num=pl,tense=past|kn:tense:past
        ಿಸುತ್ತದೆ|3sg.n causative non-past|per=3,gen=n,tense=pres|kn:tense:nonpast
        ಿದ|past rel. participle (-ಇದ)|form=part,tense=past|kn:form:nonfin
        ುವ|non-past rel. participle (-ಉವ)|form=part,tense=pres|kn:form:nonfin
        ೋಣ|1pl hortative (‘let’s’ -ಓಣ)|per=1,num=pl,mood=hort|kn:form:nonfin
        ಿರಿ|2pl/hon imp/past (-ಇರಿ)|polite=nivu|kn:polite:nivu_ninu
        ಿ|polite imp (-ಇ) / conv|polite=nivu|kn:polite:nivu_ninu
        """
    ).map {
        VerbEndingRule(
            suffix: $0[0], label: $0[1], features: V2GrammarPackHelper.parseFeatMap($0[2]), cardId: $0[3]
        )
    }

    static func detectConstructions(
        tokens: [UniversalToken], wordIdxs: [Int]
    ) -> (constructions: [ClauseBracket], hasSpoken: Bool) {
        var out: [ClauseBracket] = []
        var hasSpoken = false
        for wi in wordIdxs {
            let raw = tokens[wi].raw
            guard let p1 = tokens[wi].primary else { continue }
            let f1 = p1.features
            let m1 = p1.morphemes
            if f1["register"] == "spoken" { hasSpoken = true }
            if p1.pos != "pron" && m1.contains(where: { $0.role == "case" }) {
                out.append(
                    ClauseBracket(
                        type: "vibhakti_case_chain", shortLabel: "ವಿಭಕ್ತಿ case",
                        label: "Kannada vibhakti case chain (\(raw))", surface: raw,
                        explanation: "Agglutinative Kannada case suffix attached to “\(p1.lemma)”.",
                        startIdx: wi, endIdx: wi
                    )
                )
            }
            let hasPng = !(f1["per"] ?? "").isEmpty || m1.contains(where: { $0.role == "ending" })
            if p1.pos == "verb" && hasPng {
                out.append(
                    ClauseBracket(
                        type: "tense_png_verb_chain", shortLabel: "tense + PNG",
                        label: "Kannada tense-PNG verb chain (\(raw))", surface: raw,
                        explanation: "Verb “\(p1.lemma)” inflected for tense/aspect and person-number-gender.",
                        startIdx: wi, endIdx: wi
                    )
                )
            }
        }
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let hasPolite =
            lemsSeen.contains("ನೀವು")
            || wordIdxs.contains(where: { tokens[$0].primary?.features["polite"] == "nivu" })
        if hasPolite {
            out.append(
                ClauseBracket(
                    type: "politeness_nivu", shortLabel: "ನೀವು polite",
                    label: "Respectful ನೀವು / -ಇ register", surface: "ನೀವು",
                    explanation: "Uses polite ನೀವು pronoun tier, respectful ಅವರು, and/or -ಇ/-ಇರಿ polite verb endings."
                )
            )
        }
        return (out, hasSpoken)
    }
}
