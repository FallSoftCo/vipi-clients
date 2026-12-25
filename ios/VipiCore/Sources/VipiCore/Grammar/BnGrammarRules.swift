import Foundation

/// Static Bengali / Bangla (`bn`, বাংলা) normalization, deterministic IAST romanization,
/// classifiers, 4-tier politeness pronouns, and verb/case tables.
enum BnGrammarRules {
    struct FusedPronSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let stemDisp: String
        let sufDisp: String
        let sufGloss: String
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

    struct ClassifierRule: Sendable {
        let rawSuf: String
        let normSuf: String
        let gloss: String
        let cardId: String
    }

    struct CaseRule: Sendable {
        let rawSuf: String
        let normSuf: String
        let gloss: String
        let tag: String
        let cardId: String
    }

    struct VerbEndingRule: Sendable {
        let normSuf: String
        let dispSuf: String
        let label: String
        let features: [String: String]
        let cardId: String
    }

    static let hasanta: UnicodeScalar = "\u{09CD}"
    static let nuktaBn: UnicodeScalar = "\u{09BC}"

    static let tokenRegex = try! NSRegularExpression(
        pattern:
            #"[\u0980-\u09FE]++|[0-9০-৯]++(?:[.,][0-9০-৯]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]+$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9০-৯]+(?:[.,][0-9০-৯]+)*$"#)
    static let bnCharRegex = try! NSRegularExpression(pattern: #"[\u0980-\u09FF]"#)

    private static let indepV: [UnicodeScalar: String] = [
        "অ": "a", "আ": "ā", "ই": "i", "ঈ": "ī", "উ": "u", "ঊ": "ū",
        "ঋ": "ṛ", "এ": "e", "ঐ": "ai", "ও": "o", "ঔ": "au"
    ]
    private static let matraV: [UnicodeScalar: String] = [
        "া": "ā", "ি": "i", "ী": "ī", "ু": "u", "ূ": "ū",
        "ৃ": "ṛ", "ে": "e", "ৈ": "ai", "ো": "o", "ৌ": "au"
    ]
    private static let cons: [UnicodeScalar: String] = [
        "ক": "k", "খ": "kh", "গ": "g", "ঘ": "gh", "ঙ": "ṅ",
        "চ": "c", "ছ": "ch", "জ": "j", "ঝ": "jh", "ঞ": "ñ",
        "ট": "ṭ", "ঠ": "ṭh", "ড": "ḍ", "ঢ": "ḍh", "ণ": "ṇ",
        "ত": "t", "থ": "th", "দ": "d", "ধ": "dh", "ন": "n",
        "প": "p", "ফ": "ph", "ব": "b", "ভ": "bh", "ম": "m",
        "য": "y", "র": "r", "ল": "l",
        "শ": "ś", "ষ": "ṣ", "স": "s", "হ": "h",
        "ৰ": "r", "ৱ": "b"
    ]
    private static let nuktaCons: [UnicodeScalar: String] = ["ড": "ṛ", "ঢ": "ṛh", "য": "ẏ"]
    private static let prevVowelKinds: Set<String> = ["ca", "cv", "v"]

    static func translateBengaliDigits(_ raw: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(raw.unicodeScalars.count)
        for sc in raw.unicodeScalars {
            if sc.value >= 0x09E6 && sc.value <= 0x09EF {
                out.append(UnicodeScalar(0x30 + (sc.value - 0x09E6))!)
            } else {
                out.append(sc)
            }
        }
        return String(out)
    }

    static func normBn(_ text: String) -> String {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let khanda = V2GrammarPackHelper.scalarReplace(trimmed, of: "\u{09A4}\u{09CD}\u{200D}", with: "\u{09CE}")
        let nfc = khanda.precomposedStringWithCanonicalMapping
        var out = String.UnicodeScalarView()
        out.reserveCapacity(nfc.unicodeScalars.count)
        for sc in nfc.unicodeScalars {
            if sc == "\u{200D}" || sc == "\u{200C}" { continue }
            if sc == "\u{09F0}" {
                out.append("\u{09B0}")
            } else if sc == "\u{09F1}" {
                out.append("\u{09AC}")
            } else {
                out.append(sc)
            }
        }
        return String(out)
    }

    static func foldBn(_ text: String) -> String {
        V2GrammarPackHelper.collapseWhitespace(normBn(text))
    }

    static func scalarReplaceFirst(_ text: String, _ target: UnicodeScalar, _ replacement: UnicodeScalar) -> String? {
        var scalars = Array(text.unicodeScalars)
        guard let idx = scalars.firstIndex(of: target) else { return nil }
        scalars[idx] = replacement
        return String(String.UnicodeScalarView(scalars))
    }

    static func romanizeBn(_ word: String) -> String {
        let s = Array(normBn(word).unicodeScalars)
        guard !s.isEmpty else { return "" }
        let tokens = tokenizeBnSyllables(s)
        return renderBnSyllables(tokens)
    }

    private static func tokenizeBnSyllables(_ s: [UnicodeScalar]) -> [(kind: String, val: String)] {
        var tokens: [(String, String)] = []
        tokens.reserveCapacity(s.count)
        var i = 0
        let n = s.count
        while i < n {
            let ch = s[i]
            if let cBase = cons[ch] {
                var cRom = cBase
                if i + 1 < n && s[i + 1] == nuktaBn {
                    cRom = nuktaCons[ch] ?? cRom
                    i += 1
                }
                if i + 1 < n && s[i + 1] == hasanta {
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
            } else {
                appendSpecialBnScalar(ch, to: &tokens)
                i += 1
            }
        }
        return tokens
    }

    private static func appendSpecialBnScalar(_ ch: UnicodeScalar, to tokens: inout [(String, String)]) {
        if ch == "ৎ" {
            tokens.append(("c_bare", "t"))
        } else if ch == "ং" {
            tokens.append(("nas", "ṁ"))
        } else if ch == "ঁ" {
            tokens.append(("nas", "̃"))
        } else if ch == "ঃ" {
            tokens.append(("vis", "ḥ"))
        } else if ch.value >= 0x09E6 && ch.value <= 0x09EF {
            tokens.append(("d", String(UnicodeScalar(0x30 + (ch.value - 0x09E6))!)))
        } else if ch.value >= 0x30 && ch.value <= 0x39 {
            tokens.append(("d", String(ch)))
        }
    }

    private static func renderBnSyllables(_ tokens: [(kind: String, val: String)]) -> String {
        var out = ""
        let m = tokens.count
        for (idx, tok) in tokens.enumerated() {
            if tok.kind == "ca" {
                let isLast = idx == m - 1
                let prevBare = idx > 0 && tokens[idx - 1].kind == "c_bare"
                let dropFinal = isLast && idx > 0 && !prevBare && tok.val != "ẏ"
                let dropMedial =
                    idx >= 1 && idx < m - 1
                    && prevVowelKinds.contains(tokens[idx - 1].kind)
                    && tokens[idx + 1].kind == "cv"
                    && !prevBare && tok.val != "ẏ"
                out += (dropFinal || dropMedial) ? tok.val : "\(tok.val)a"
            } else {
                out += tok.val
            }
        }
        return out
    }

    static let fusedPronBn: [String: FusedPronSpec] = {
        let raw = """
            আমাকে|pron|আমি|me / to me|আমা|কে|acc/dat|1sg obj|bn:case:ke|bn:pron:core
            আমার|pron|আমি|my / mine|আমা|র|gen.|1sg gen|bn:case:gen|bn:verb:experiencer
            আমরা|pron|আমি|we|আম|রা|human pl.|1pl nom|bn:pron:core|bn:clf:definite
            আমাদের|pron|আমি|our / us|আমা|দের|pl. gen/obj|1pl obl|bn:case:gen|bn:pron:core
            আমাদেরকে|pron|আমি|us / to us|আমাদের|কে|acc/dat|1pl obj|bn:case:ke|bn:pron:core
            আপনাকে|pron|আপনি|you (hon. obj)|আপনা|কে|acc/dat|2sg.hon obj|bn:polite:pronouns|bn:case:ke
            আপনার|pron|আপনি|your (hon.)|আপনা|র|gen.|2sg.hon gen|bn:polite:pronouns|bn:case:gen
            আপনারা|pron|আপনি|you all (hon.)|আপনা|রা|human pl.|2pl.hon nom|bn:polite:pronouns|bn:clf:definite
            আপনাদের|pron|আপনি|your / you all (hon.)|আপনা|দের|pl. gen/obj|2pl.hon obl|bn:polite:pronouns|bn:case:gen
            তোমাকে|pron|তুমি|you (familiar obj)|তোমা|কে|acc/dat|2sg.fam obj|bn:polite:pronouns|bn:case:ke
            তোমার|pron|তুমি|your (familiar)|তোমা|র|gen.|2sg.fam gen|bn:polite:pronouns|bn:case:gen
            তোমরা|pron|তুমি|you all (familiar)|তোম|রা|human pl.|2pl.fam nom|bn:polite:pronouns|bn:clf:definite
            তোমাদের|pron|তুমি|your / you all (fam.)|তোমা|দের|pl. gen/obj|2pl.fam obl|bn:polite:pronouns|bn:case:gen
            তোকে|pron|তুই|you (intimate obj)|তো|কে|acc/dat|2sg.int obj|bn:polite:pronouns|bn:case:ke
            তোর|pron|তুই|your (intimate)|তো|র|gen.|2sg.int gen|bn:polite:pronouns|bn:case:gen
            তোরা|pron|তুই|you all (intimate)|তো|রা|human pl.|2pl.int nom|bn:polite:pronouns|bn:clf:definite
            তোদের|pron|তুই|your / you all (int.)|তো|দের|pl. gen/obj|2pl.int obl|bn:polite:pronouns|bn:case:gen
            তাকে|pron|সে|him / her|তা|কে|acc/dat|3sg.ord obj|bn:case:ke|bn:pron:core
            তার|pron|সে|his / her|তা|র|gen.|3sg.ord gen|bn:case:gen|bn:pron:core
            তারা|pron|সে|they|তা|রা|human pl.|3pl.ord nom|bn:pron:core|bn:clf:definite
            তাদের|pron|সে|their / them|তা|দের|pl. gen/obj|3pl.ord obl|bn:case:gen|bn:pron:core
            তাঁকে|pron|তিনি|him / her (hon.)|তাঁ|কে|acc/dat|3sg.hon obj|bn:polite:pronouns|bn:case:ke
            তাঁর|pron|তিনি|his / her (hon.)|তাঁ|র|gen.|3sg.hon gen|bn:polite:pronouns|bn:case:gen
            তাঁরা|pron|তিনি|they (hon.)|তাঁ|রা|human pl.|3pl.hon nom|bn:polite:pronouns|bn:clf:definite
            তাঁদের|pron|তিনি|their / them (hon.)|তাঁ|দের|pl. gen/obj|3pl.hon obl|bn:polite:pronouns|bn:case:gen
            ওকে|pron|ও|him / her (over there)|ও|কে|acc/dat|3sg.dist obj|bn:case:ke|bn:pron:core
            ওর|pron|ও|his / her|ও|র|gen.|3sg.dist gen|bn:case:gen|bn:pron:core
            ওরা|pron|ও|they|ও|রা|human pl.|3pl.dist nom|bn:pron:core|bn:clf:definite
            ওদের|pron|ও|their / them|ও|দের|pl. gen/obj|3pl.dist obl|bn:case:gen|bn:pron:core
            ওঁর|pron|উনি|his / her (hon.)|ওঁ|র|gen.|3sg.hon gen|bn:polite:pronouns|bn:case:gen
            ওঁরা|pron|উনি|they (hon.)|ওঁ|রা|human pl.|3pl.hon nom|bn:polite:pronouns|bn:clf:definite
            একে|pron|এ|this person (obj)|এ|কে|acc/dat|3sg.prox obj|bn:case:ke|bn:pron:core
            এর|pron|এ|its / this person’s|এ|র|gen.|3sg.prox gen|bn:case:gen|bn:pron:core
            এরা|pron|এ|these people|এ|রা|human pl.|3pl.prox nom|bn:pron:core|bn:clf:definite
            এদের|pron|এ|their (prox.)|এ|দের|pl. gen/obj|3pl.prox obl|bn:case:gen|bn:pron:core
            কাকে|pron|কে|whom?|কা|কে|acc/dat|q obj|bn:case:ke|bn:part:question
            কার|pron|কে|whose?|কা|র|gen.|q gen|bn:case:gen|bn:part:question
            কারা|pron|কে|who? (pl.)|কা|রা|human pl.|q pl|bn:part:question|bn:clf:definite
            কাদের|pron|কে|whose / whom (pl.)?|কা|দের|pl. gen/obj|q pl obl|bn:case:gen|bn:part:question
            নিজের|pron|নিজে|one’s own|নিজে|র|gen.|refl gen|bn:case:gen|bn:pron:core
            নিজেকে|pron|নিজে|oneself (obj)|নিজে|কে|acc/dat|refl obj|bn:case:ke|bn:pron:core
            সবার|pron|সবাই|everyone’s|সবা|র|gen.|all gen|bn:case:gen|bn:pron:core
            সবাইকে|pron|সবাই|everyone (obj)|সবাই|কে|acc/dat|all obj|bn:case:ke|bn:pron:core
            """
        var out: [String: FusedPronSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 10 {
            out[normBn(c[0])] = FusedPronSpec(
                pos: c[1], lemma: normBn(c[2]), gloss: c[3], stemDisp: c[4],
                sufDisp: c[5], sufGloss: c[6], subpos: c[7], card1: c[8], card2: c[9]
            )
        }
        return out
    }()

    static let irregVerbsBn: [String: IrregVerbSpec] = {
        let raw = """
            আছি|থাকা|verb|am / have (exist.)|1 pres exist|per=1,tense=pres|bn:verb:copula_ach
            আছো|থাকা|verb|are (তুমি)|2.fam pres exist|per=2,polite=tumi,tense=pres|bn:verb:copula_ach
            আছ|থাকা|verb|are (তুমি)|2.fam pres exist|per=2,polite=tumi,tense=pres|bn:verb:copula_ach
            আছিস|থাকা|verb|are (তুই)|2.int pres exist|per=2,polite=tui,tense=pres|bn:verb:copula_ach
            আছে|থাকা|verb|is / there is / has|3 pres exist|per=3,tense=pres|bn:verb:copula_ach
            আছেন|থাকা|verb|are / is (আপনি/তিনি)|hon pres exist|polite=apni,tense=pres|bn:polite:verbs
            ছিলাম|থাকা|verb|was / were (1st)|1 past|per=1,tense=past|bn:verb:copula_ach
            ছিলে|থাকা|verb|were (তুমি)|2.fam past|per=2,polite=tumi,tense=past|bn:verb:copula_ach
            ছিলি|থাকা|verb|were (তুই)|2.int past|per=2,polite=tui,tense=past|bn:verb:copula_ach
            ছিল|থাকা|verb|was / were (3rd)|3 past|per=3,tense=past|bn:verb:copula_ach
            ছিলো|থাকা|verb|was / were (3rd)|3 past|per=3,tense=past|bn:verb:copula_ach
            ছিলেন|থাকা|verb|was / were (hon.)|hon past|polite=apni,tense=past|bn:polite:verbs
            নেই|থাকা|verb|is not / don’t have|neg exist|neg=yes,tense=pres|bn:verb:copula_ach
            নাই|না|part|is not / have not (coll.)|neg|neg=yes|bn:part:neg
            নই|নওয়া|verb|am not|1 pres neg copula|per=1,neg=yes|bn:verb:copula_ach
            নও|নওয়া|verb|are not (তুমি)|2.fam neg copula|per=2,polite=tumi,neg=yes|bn:verb:copula_ach
            নস|নওয়া|verb|are not (তুই)|2.int neg copula|per=2,polite=tui,neg=yes|bn:verb:copula_ach
            নয়|নওয়া|verb|is not|3 pres neg copula|per=3,neg=yes|bn:verb:copula_ach
            নন|নওয়া|verb|is/are not (hon.)|hon neg copula|polite=apni,neg=yes|bn:polite:verbs
            হই|হওয়া|verb|become (1st)|1 pres|per=1,tense=pres|bn:tense:pres
            হও|হওয়া|verb|become (তুমি)|2.fam pres|per=2,polite=tumi,tense=pres|bn:polite:verbs
            হয়|হওয়া|verb|is / happens|3 pres|per=3,tense=pres|bn:tense:pres
            হন|হওয়া|verb|is / becomes (hon.)|hon pres|polite=apni,tense=pres|bn:polite:verbs
            হচ্ছে|হওয়া|verb|is happening|3 pres prog|per=3,aspect=prog|bn:aspect:prog
            হয়েছে|হওয়া|verb|has happened|3 pres perf|per=3,aspect=perf|bn:aspect:perf
            হল|হওয়া|verb|happened / became|3 past|per=3,tense=past|bn:tense:past
            হলো|হওয়া|verb|happened / became|3 past|per=3,tense=past|bn:tense:past
            হবে|হওয়া|verb|will be / happen|3/2 fut|tense=fut|bn:tense:fut
            হবেন|হওয়া|verb|will be (hon.)|hon fut|polite=apni,tense=fut|bn:polite:verbs
            হয়ে|হওয়া|verb|having become|conj. ptcp.|form=conv|bn:form:nonfin
            হলে|হওয়া|verb|if it is / becomes|cond. ptcp.|mood=cond|bn:form:nonfin
            যাই|যাওয়া|verb|go (1st)|1 pres|per=1,tense=pres|bn:tense:pres
            যাও|যাওয়া|verb|go (তুমি)|2.fam pres/imp|per=2,polite=tumi|bn:polite:verbs
            যাস|যাওয়া|verb|go (তুই)|2.int pres/imp|per=2,polite=tui|bn:polite:verbs
            যায়|যাওয়া|verb|goes / can be ~ed|3 pres|per=3,tense=pres|bn:tense:pres
            যান|যাওয়া|verb|go (আপনি/তিনি)|hon pres/imp|polite=apni|bn:polite:verbs
            যাচ্ছি|যাওয়া|verb|am/are going|1 pres prog|per=1,aspect=prog|bn:aspect:prog
            যাচ্ছো|যাওয়া|verb|are going (তুমি)|2.fam pres prog|per=2,polite=tumi,aspect=prog|bn:aspect:prog
            যাচ্ছে|যাওয়া|verb|is going|3 pres prog|per=3,aspect=prog|bn:aspect:prog
            যাচ্ছেন|যাওয়া|verb|are going (hon.)|hon pres prog|polite=apni,aspect=prog|bn:polite:verbs
            গেছি|যাওয়া|verb|have gone (1st)|1 pres perf|per=1,aspect=perf|bn:aspect:perf
            গিয়েছি|যাওয়া|verb|have gone (1st)|1 pres perf|per=1,aspect=perf|bn:aspect:perf
            গেছে|যাওয়া|verb|has gone|3 pres perf|per=3,aspect=perf|bn:aspect:perf
            গিয়েছে|যাওয়া|verb|has gone|3 pres perf|per=3,aspect=perf|bn:aspect:perf
            গেছেন|যাওয়া|verb|have/has gone (hon.)|hon pres perf|polite=apni,aspect=perf|bn:polite:verbs
            গেলাম|যাওয়া|verb|went (1st)|1 past|per=1,tense=past|bn:tense:past
            গেলে|যাওয়া|verb|went (তুমি) / if go|2 past / cond|tense=past|bn:form:nonfin
            গেল|যাওয়া|verb|went (3rd)|3 past|per=3,tense=past|bn:tense:past
            গেলো|যাওয়া|verb|went (3rd)|3 past|per=3,tense=past|bn:tense:past
            গেলেন|যাওয়া|verb|went (hon.)|hon past|polite=apni,tense=past|bn:polite:verbs
            গিয়ে|যাওয়া|verb|having gone|conj. ptcp.|form=conv|bn:form:nonfin
            যেতে|যাওয়া|verb|to go|infinitive|form=inf|bn:form:nonfin
            যাব|যাওয়া|verb|will go (1st)|1 fut|per=1,tense=fut|bn:tense:fut
            যাবো|যাওয়া|verb|will go (1st)|1 fut|per=1,tense=fut|bn:tense:fut
            যাবে|যাওয়া|verb|will go (2/3)|2/3 fut|tense=fut|bn:tense:fut
            যাবেন|যাওয়া|verb|will go (hon.)|hon fut|polite=apni,tense=fut|bn:polite:verbs
            যাইনি|যাওয়া|verb|didn’t go / haven’t gone|1 perf neg|per=1,neg=yes,aspect=perf|bn:part:neg
            খাই|খাওয়া|verb|eat (1st)|1 pres|per=1,tense=pres|bn:tense:pres
            খাও|খাওয়া|verb|eat (তুমি)|2.fam pres/imp|per=2,polite=tumi|bn:polite:verbs
            খান|খাওয়া|verb|eat (আপনি/তিনি)|hon pres/imp|polite=apni|bn:polite:verbs
            খায়|খাওয়া|verb|eats|3 pres|per=3,tense=pres|bn:tense:pres
            খাচ্ছি|খাওয়া|verb|am eating|1 pres prog|per=1,aspect=prog|bn:aspect:prog
            খেয়েছি|খাওয়া|verb|have eaten (1st)|1 pres perf|per=1,aspect=perf|bn:aspect:perf
            খেয়েছ|খাওয়া|verb|have eaten (তুমি)|2.fam pres perf|per=2,polite=tumi,aspect=perf|bn:aspect:perf
            খেয়েছো|খাওয়া|verb|have eaten (তুমি)|2.fam pres perf|per=2,polite=tumi,aspect=perf|bn:aspect:perf
            খেয়েছেন|খাওয়া|verb|have eaten (hon.)|hon pres perf|polite=apni,aspect=perf|bn:polite:verbs
            খেলাম|খাওয়া|verb|ate (1st)|1 past|per=1,tense=past|bn:tense:past
            খেতে|খাওয়া|verb|to eat|infinitive|form=inf|bn:form:nonfin
            খেয়ে|খাওয়া|verb|having eaten|conj. ptcp.|form=conv|bn:form:nonfin
            খাব|খাওয়া|verb|will eat (1st)|1 fut|per=1,tense=fut|bn:tense:fut
            খাবেন|খাওয়া|verb|will eat (hon.)|hon fut|polite=apni,tense=fut|bn:polite:verbs
            দিই|দেওয়া|verb|give (1st)|1 pres|per=1,tense=pres|bn:tense:pres
            দাও|দেওয়া|verb|give (তুমি)|2.fam imp/pres|per=2,polite=tumi|bn:polite:verbs
            দিন|দেওয়া|verb|please give (আপনি)|hon imp|polite=apni,mood=imp|bn:polite:verbs
            দেন|দেওয়া|verb|give (আপনি/তিনি)|hon pres|polite=apni,tense=pres|bn:polite:verbs
            দয়ে|দেওয়া|verb|gives (dialect/typo = দেয়)|3 pres|per=3,tense=pres|bn:tense:pres
            দেয়|দেওয়া|verb|gives|3 pres|per=3,tense=pres|bn:tense:pres
            দিয়েছি|দেওয়া|verb|have given|1 pres perf|per=1,aspect=perf|bn:aspect:perf
            দিয়েছে|দেওয়া|verb|has given|3 pres perf|per=3,aspect=perf|bn:aspect:perf
            দিলাম|দেওয়া|verb|gave (1st)|1 past|per=1,tense=past|bn:tense:past
            দিল|দেওয়া|verb|gave (3rd)|3 past|per=3,tense=past|bn:tense:past
            দেব|দেওয়া|verb|will give (1st)|1 fut|per=1,tense=fut|bn:tense:fut
            দিতে|দেওয়া|verb|to give|infinitive|form=inf|bn:form:nonfin
            দিয়ে|দেওয়া|verb|having given / by|conj. ptcp.|form=conv|bn:form:nonfin
            নিই|নেওয়া|verb|take (1st)|1 pres|per=1,tense=pres|bn:tense:pres
            নাও|নেওয়া|verb|take (তুমি)|2.fam imp/pres|per=2,polite=tumi|bn:polite:verbs
            নিন|নেওয়া|verb|please take (আপনি)|hon imp|polite=apni,mood=imp|bn:polite:verbs
            নিয়েছি|নেওয়া|verb|have taken|1 pres perf|per=1,aspect=perf|bn:aspect:perf
            নিয়ে|নেওয়া|verb|taking / about|conj. ptcp.|form=conv|bn:form:nonfin
            নিতে|নেওয়া|verb|to take|infinitive|form=inf|bn:form:nonfin
            এসো|আসা|verb|come! (তুমি)|2.fam imp|per=2,polite=tumi,mood=imp|bn:polite:verbs
            আসুন|আসা|verb|please come (আপনি)|hon imp|polite=apni,mood=imp|bn:polite:verbs
            এসেছি|আসা|verb|have come (1st)|1 pres perf|per=1,aspect=perf|bn:aspect:perf
            এসেছে|আসা|verb|has come|3 pres perf|per=3,aspect=perf|bn:aspect:perf
            এলাম|আসা|verb|came (1st)|1 past|per=1,tense=past|bn:tense:past
            এল|আসা|verb|came (3rd)|3 past|per=3,tense=past|bn:tense:past
            এলো|আসা|verb|came (3rd)|3 past|per=3,tense=past|bn:tense:past
            এলেন|আসা|verb|came (hon.)|hon past|polite=apni,tense=past|bn:polite:verbs
            এসে|আসা|verb|having come|conj. ptcp.|form=conv|bn:form:nonfin
            এলে|আসা|verb|if come / came (2)|cond / 2 past|mood=cond|bn:form:nonfin
            """
        var out: [String: IrregVerbSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 7 {
            out[normBn(c[0])] = IrregVerbSpec(
                lemma: normBn(c[1]), pos: c[2], gloss: c[3], subpos: c[4],
                features: V2GrammarPackHelper.parseFeatMap(c[5]), cardId: c[6]
            )
        }
        return out
    }()

    static let closedBn: [String: ClosedSpec] = {
        let raw = """
            আমি|pron|আমি|I|1sg|bn:pron:core
            আপনি|pron|আপনি|you (honorific)|2sg hon|bn:polite:pronouns
            তুমি|pron|তুমি|you (familiar)|2sg fam|bn:polite:pronouns
            তুই|pron|তুই|you (intimate)|2sg int|bn:polite:pronouns
            সে|pron|সে|he / she (ordinary)|3sg ord|bn:pron:core
            তিনি|pron|তিনি|he / she (honorific)|3sg hon|bn:polite:pronouns
            ও|pron|ও|he / she / and|3sg dist|bn:pron:core
            উনি|pron|উনি|he / she (hon. dist)|3sg hon|bn:polite:pronouns
            এ|pron|এ|this / he / she|3sg prox|bn:pron:core
            ইনি|pron|ইনি|he / she (hon. prox)|3sg hon|bn:polite:pronouns
            এটা|pron|এটা|this one (এ+টা)|dem+clf|bn:clf:definite
            ওটা|pron|ওটা|that one (ও+টা)|dem+clf|bn:clf:definite
            সেটা|pron|সেটা|that thing (সে+টা)|dem+clf|bn:clf:definite
            এই|det|এই|this / these|prox det|bn:pron:core
            ওই|det|ওই|that / those|dist det|bn:pron:core
            সেই|det|সেই|that very|anaph det|bn:pron:core
            কোনো|det|কোনো|any / some|indef|bn:pron:core
            কোন|det|কোন|which?|q det|bn:part:question
            কিছু|pron|কিছু|something / some|indef|bn:pron:core
            সব|det|সব|all / every|quant|bn:pron:core
            সবাই|pron|সবাই|everyone|quant|bn:pron:core
            কেউ|pron|কেউ|someone / anyone|indef|bn:pron:core
            নিজে|pron|নিজে|oneself|refl|bn:pron:core
            কে|pron|কে|who?|q|bn:part:question
            কী|pron|কী|what?|q what|bn:part:question
            কি|part|কি|yes/no Q? · what|yes/no Q|bn:part:question
            কোথায়|adv|কোথায়|where?|q|bn:part:question
            কখন|adv|কখন|when?|q|bn:part:question
            কেন|adv|কেন|why?|q|bn:part:question
            কেমন|adv|কেমন|how?|q|bn:part:question
            কীভাবে|adv|কীভাবে|how / in what way?|q|bn:part:question
            কত|det|কত|how much / how many?|q|bn:part:question
            যে|conj_sub|যে|that / who (rel.)|rel/comp|bn:conj:core
            যা|pron|যা|what / which (rel.)|rel|bn:pron:core
            না|part|না|not / no|neg|bn:part:neg
            নি|part|নি|haven’t / didn’t|perf neg|bn:part:neg
            তো|part|তো|as for / indeed / right?|topic|bn:part:focus
            যেন|part|যেন|so that / as if|optative|bn:conj:core
            হ্যাঁ|intj|হ্যাঁ|yes|affirm|bn:polite:kinship
            আচ্ছা|intj|আচ্ছা|okay / I see|discourse|bn:polite:kinship
            জন্য|prep|জন্য|for (+ gen. -র)|postp|bn:postp:core
            জন্যে|prep|জন্য|for (+ gen. -র)|postp|bn:postp:core
            সাথে|prep|সাথে|with (+ gen. -র)|postp|bn:postp:core
            সঙ্গে|prep|সঙ্গে|with (+ gen. -র)|postp|bn:postp:core
            থেকে|prep|থেকে|from / than|postp|bn:postp:core
            কাছে|prep|কাছে|near / with (have)|postp|bn:postp:core
            মধ্যে|prep|মধ্যে|inside / among|postp|bn:postp:core
            ওপর|prep|ওপর|on / above|postp|bn:postp:core
            উপরে|prep|উপরে|on / above|postp|bn:postp:core
            নিচে|prep|নিচে|under / below|postp|bn:postp:core
            পরে|prep|পরে|after / later|postp/adv|bn:postp:core
            আগে|prep|আগে|before / earlier|postp/adv|bn:postp:core
            ছাড়া|prep|ছাড়া|without / except|postp|bn:postp:core
            দিকে|prep|দিকে|towards|postp|bn:postp:core
            এবং|conj|এবং|and|coord|bn:conj:core
            আর|conj|আর|and / more|coord|bn:conj:core
            কিন্তু|conj|কিন্তু|but|advers|bn:conj:core
            তবে|conj|তবে|however / then|advers|bn:conj:core
            বা|conj|বা|or|coord|bn:conj:core
            অথবা|conj|অথবা|or|coord|bn:conj:core
            কারণ|conj_sub|কারণ|because|reason|bn:conj:core
            যদি|conj_sub|যদি|if|cond|bn:conj:core
            তাহলে|adv|তাহলে|then / in that case|correl|bn:conj:core
            যখন|conj_sub|যখন|when (rel.)|temp|bn:conj:core
            তখন|adv|তখন|then / at that time|temp|bn:pos:adv
            এখন|adv|এখন|now|temp|bn:pos:adv
            আজ|adv|আজ|today|temp|bn:pos:adv
            কাল|adv|কাল|yesterday / tomorrow|temp|bn:pos:adv
            আগামীকাল|adv|আগামীকাল|tomorrow|temp|bn:pos:adv
            গতকাল|adv|গতকাল|yesterday|temp|bn:pos:adv
            এখানে|adv|এখানে|here|place|bn:pos:adv
            সেখানে|adv|সেখানে|there|place|bn:pos:adv
            ওখানে|adv|ওখানে|over there|place|bn:pos:adv
            খুব|adv|খুব|very / really|degree|bn:pos:adv
            অনেক|det|অনেক|many / a lot|quant|bn:pos:adj
            একটু|adv|একটু|a little / please|softener|bn:polite:kinship
            তাড়াতাড়ি|adv|তাড়াতাড়ি|quickly / soon|manner|bn:pos:adv
            আবার|adv|আবার|again|temp|bn:pos:adv
            দাদা|noun|দাদা|elder brother / bro|kinship hon|bn:polite:kinship
            দিদি|noun|দিদি|elder sister / ma’am|kinship hon|bn:polite:kinship
            ভালো|adj|ভালো|good / well||bn:pos:adj
            খারাপ|adj|খারাপ|bad||bn:pos:adj
            ঠিক|adj|ঠিক|right / fine / exact||bn:pos:adj
            ব্যাপার|noun|ব্যাপার|matter / issue||bn:pos:noun
            দরকার|noun|দরকার|need / necessary|experiencer|bn:verb:experiencer
            একটা|num|এক|one / a (+ -টা)|num+clf|bn:clf:numeral
            একটি|num|এক|one / a (+ -টি)|num+clf|bn:clf:numeral
            দুটো|num|দুই|two (+ -টো)|num+clf|bn:clf:numeral
            দুটি|num|দুই|two (+ -টি)|num+clf|bn:clf:numeral
            তিনটে|num|তিন|three (+ -টে)|num+clf|bn:clf:numeral
            দুজন|num|দুই|two people (+ -জন)|num+human clf|bn:clf:numeral
            একসাথে|adv|একসাথে|together|manner|bn:pos:adv
            সারাদিন|adv|সারাদিন|all day long|temp|bn:pos:adv
            কতজন|det|কত|how many people? (+ -জন)|q+human clf|bn:clf:numeral
            হুম|intj|হুম|hmm / yeah|chat|bn:polite:kinship
            তিনজন|num|তিন|three people (+ -জন)|num+human clf|bn:clf:numeral
            """
        var out: [String: ClosedSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 6 {
            out[normBn(c[0])] = ClosedSpec(pos: c[1], lemma: normBn(c[2]), gloss: c[3], subpos: c[4], cardId: c[5])
        }
        return out
    }()

    static let highToMidStemBn: [String: String] = {
        let raw = """
            শুন|শোনা
            লিখ|লেখা
            বুঝ|বোঝা
            খুল|খোলা
            তুল|তোলা
            খুঁজ|খোঁজা
            উঠ|ওঠা
            কিন|কেনা
            চিন|চেনা
            শিখ|শেখা
            জিত|জেতা
            ফির|ফেরা
            রেখ|রাখা
            দেখ|দেখা
            থাক|থাকা
            জান|জানা
            বল|বলা
            কর|করা
            চল|চলা
            পড়|পড়া
            বস|বসা
            পার|পারা
            লাগ|লাগা
            ভালোবাস|ভালোবাসা
            গাই|গাওয়া
            চাই|চাওয়া
            পাই|পাওয়া
            পেয়|পাওয়া
            চেয়|চাওয়া
            """
        var out: [String: String] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 2 {
            out[normBn(c[0])] = normBn(c[1])
        }
        return out
    }()

    static let classifiersBn: [ClassifierRule] = {
        let raw = """
            গুলো|def. pl. clf|bn:clf:definite
            গুলা|coll. pl. clf|bn:clf:definite
            গুলি|def. pl. clf|bn:clf:definite
            খানা|flat/item clf|bn:clf:numeral
            খানি|item clf|bn:clf:numeral
            টা|def. sg. clf|bn:clf:definite
            টি|polite sg. clf|bn:clf:definite
            জন|human clf|bn:clf:numeral
            """
        return V2GrammarPackHelper.parseTableRows(raw).compactMap { c in
            guard c.count == 3 else { return nil }
            return ClassifierRule(rawSuf: c[0], normSuf: normBn(c[0]), gloss: c[1], cardId: c[2])
        }
    }()

    static let caseSuffixesBn: [CaseRule] = {
        let raw = """
            দেরকে|human pl. acc/dat|acc|bn:case:ke
            দের|human pl. gen/obj|gen|bn:case:gen
            কে|acc / dat|acc|bn:case:ke
            তে|loc / inst|loc|bn:case:loc
            য়ে|loc / inst|loc|bn:case:loc
            য়|loc / inst|loc|bn:case:loc
            এর|genitive|gen|bn:case:gen
            র|genitive|gen|bn:case:gen
            এ|loc / inst|loc|bn:case:loc
            রা|human pl. nom|nom|bn:clf:definite
            """
        return V2GrammarPackHelper.parseTableRows(raw).compactMap { c in
            guard c.count == 4 else { return nil }
            return CaseRule(rawSuf: c[0], normSuf: normBn(c[0]), gloss: c[1], tag: c[2], cardId: c[3])
        }
    }()

    static let clfTailsBn: [String] =
        classifiersBn.map(\.normSuf)
        + classifiersBn.flatMap { cl in
            ["কে", "র", "তে", "য়", "দের"].map { cs in normBn(cl.rawSuf + cs) }
        }

    static let verbEndingsBn: [VerbEndingRule] = {
        let raw = """
            িতেছি|-ইতেছি|1 pres prog (সাধু)|per=1,aspect=prog,register=sadhu|bn:register:cholito_sadhu
            িতেছেন|-ইতেছেন|hon pres prog (সাধু)|polite=apni,aspect=prog,register=sadhu|bn:register:cholito_sadhu
            িয়াছি|-ইয়াছি|1 pres perf (সাধু)|per=1,aspect=perf,register=sadhu|bn:register:cholito_sadhu
            িয়া|-ইয়া|conj. ptcp. (সাধু)|form=conv,register=sadhu|bn:register:cholito_sadhu
            েননি|-এননি|hon perf neg|polite=apni,neg=yes,aspect=perf|bn:part:neg
            িসনি|-ইসনি|2.int perf neg (তুই)|per=2,polite=tui,neg=yes,aspect=perf|bn:part:neg
            োনি|-ওনি|2.fam perf neg (তুমি)|per=2,polite=tumi,neg=yes,aspect=perf|bn:part:neg
            েনি|-এনি|3.ord perf neg|per=3,neg=yes,aspect=perf|bn:part:neg
            িনি|-ইনি|1st perf neg|per=1,neg=yes,aspect=perf|bn:part:neg
            ছিলাম|-ছিলাম|1st past prog|per=1,tense=past,aspect=prog|bn:aspect:prog
            ছিলেন|-ছিলেন|hon past prog|polite=apni,tense=past,aspect=prog|bn:polite:verbs
            ছিলে|-ছিলে|2.fam past prog|per=2,polite=tumi,tense=past,aspect=prog|bn:aspect:prog
            ছিল|-ছিল|3.ord past prog|per=3,tense=past,aspect=prog|bn:aspect:prog
            েছিলাম|-এছিলাম|1st past perf|per=1,tense=past,aspect=perf|bn:aspect:perf
            েছিলেন|-এছিলেন|hon past perf|polite=apni,tense=past,aspect=perf|bn:polite:verbs
            েছেন|-এছেন|hon pres perf (আপনি/তিনি)|polite=apni,aspect=perf|bn:polite:verbs
            েছিস|-এছিস|2.int pres perf (তুই)|per=2,polite=tui,aspect=perf|bn:polite:verbs
            েছো|-এছো|2.fam pres perf (তুমি)|per=2,polite=tumi,aspect=perf|bn:aspect:perf
            েছ|-এছ|2.fam pres perf (তুমি)|per=2,polite=tumi,aspect=perf|bn:aspect:perf
            েছি|-এছি|1st pres perf|per=1,aspect=perf|bn:aspect:perf
            েছে|-এছে|3.ord pres perf|per=3,aspect=perf|bn:aspect:perf
            ছেন|-ছেন|hon pres prog (আপনি/তিনি)|polite=apni,aspect=prog|bn:polite:verbs
            ছিস|-ছিস|2.int pres prog (তুই)|per=2,polite=tui,aspect=prog|bn:polite:verbs
            ছো|-ছো|2.fam pres prog (তুমি)|per=2,polite=tumi,aspect=prog|bn:aspect:prog
            ছি|-ছি|1st pres prog|per=1,aspect=prog|bn:aspect:prog
            ছে|-ছে|3.ord pres prog|per=3,aspect=prog|bn:aspect:prog
            লেন|-লেন|hon past (আপনি/তিনি)|polite=apni,tense=past|bn:polite:verbs
            লাম|-লাম|1st past|per=1,tense=past|bn:tense:past
            লি|-লি|2.int past (তুই)|per=2,polite=tui,tense=past|bn:polite:verbs
            লো|-লো|3.ord past|per=3,tense=past|bn:tense:past
            বেন|-বেন|hon fut (আপনি/তিনি)|polite=apni,tense=fut|bn:polite:verbs
            বো|-বো|1st fut|per=1,tense=fut|bn:tense:fut
            বি|-বি|2.int fut (তুই)|per=2,polite=tui,tense=fut|bn:polite:verbs
            বে|-বে|2.fam / 3.ord fut|tense=fut|bn:tense:fut
            ব|-ব|1st fut|per=1,tense=fut|bn:tense:fut
            তে|-তে|infinitive (-তে)|form=inf|bn:form:nonfin
            লে|-লে|conditional (‘if’) / 2 past|mood=cond|bn:form:nonfin
            ুন|-উন|hon imperative (আপনি)|polite=apni,mood=imp|bn:polite:verbs
            েন|-এন|hon present (আপনি/তিনি)|polite=apni,tense=pres|bn:polite:verbs
            িস|-ইস|2.int present (তুই)|per=2,polite=tui,tense=pres|bn:polite:verbs
            ো|-ও|2.fam pres/imp (তুমি)|per=2,polite=tumi,tense=pres|bn:polite:verbs
            ি|-ই|1st present|per=1,tense=pres|bn:tense:pres
            ে|-এ|3.ord pres / conj. ptcp.|per=3,tense=pres|bn:tense:pres
            ল|-ল|3.ord past|per=3,tense=past|bn:tense:past
            """
        return V2GrammarPackHelper.parseTableRows(raw).compactMap { c in
            guard c.count == 5 else { return nil }
            return VerbEndingRule(
                normSuf: normBn(c[0]), dispSuf: c[1], label: c[2],
                features: V2GrammarPackHelper.parseFeatMap(c[3]), cardId: c[4]
            )
        }
    }()

    static let lightVerbHeadsBn: Set<String> = Set(
        [
            "কথা", "পছন্দ", "সাহায্য", "কাজ", "শুরু", "শেষ", "চেষ্টা",
            "ফোন", "অপেক্ষা", "ভালো", "মনে", "ব্যবহার", "রান্না", "জিজ্ঞেস"
        ].map(normBn)
    )
    static let lightVerbsBn: Set<String> = Set(["করা", "বলা", "লাগা", "হওয়া", "দেওয়া", "নেওয়া"].map(normBn))
    static let postpositionsBn: Set<String> = Set(
        [
            "জন্য", "জন্যে", "সাথে", "সঙ্গে", "থেকে", "কাছে", "মধ্যে",
            "ওপর", "উপরে", "নিচে", "পরে", "আগে", "ছাড়া", "দিকে"
        ].map(normBn)
    )

    static func humanBnFeats(_ feats: String) -> (features: [String: String], cards: [String], label: String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("DEF") {
            f["def"] = "def"
            cards.append("bn:clf:definite")
        }
        extractBnCaseAndNum(parts, f: &f, cards: &cards)
        extractBnPoliteAndTam(parts, f: &f, cards: &cards)
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        let tam = f["aspect"] ?? f["tense"] ?? ""
        let lbl = [f["per"] ?? "", f["polite"] ?? "", f["num"] ?? "", f["case"] ?? "", tam]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return (f, cards, lbl)
    }

    private static func extractBnCaseAndNum(_ parts: Set<String>, f: inout [String: String], cards: inout [String]) {
        if parts.contains("GEN") {
            f["case"] = "gen"
            cards.append("bn:case:gen")
        } else if parts.contains("ACC") || parts.contains("DAT") || parts.contains("OBJ") {
            f["case"] = "acc"
            cards.append("bn:case:ke")
        } else if parts.contains("LOC") {
            f["case"] = "loc"
            cards.append("bn:case:loc")
        }
        if parts.contains("PL") { f["num"] = "pl" } else if parts.contains("SG") { f["num"] = "sg" }
    }

    private static func extractBnPoliteAndTam(_ parts: Set<String>, f: inout [String: String], cards: inout [String]) {
        if parts.contains("POL") || parts.contains("FORM") {
            f["polite"] = "apni"
            cards.append("bn:polite:verbs")
        } else if parts.contains("INFM") {
            f["polite"] = "tui"
            cards.append("bn:polite:verbs")
        }
        if parts.contains("PROG") {
            f["aspect"] = "prog"
            cards.append("bn:aspect:prog")
        } else if parts.contains("PRF") {
            f["aspect"] = "perf"
            cards.append("bn:aspect:perf")
        }
        if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("bn:tense:past")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("bn:tense:fut")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("bn:tense:pres")
        }
    }
}
