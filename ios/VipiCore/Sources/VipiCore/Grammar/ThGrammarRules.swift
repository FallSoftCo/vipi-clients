import Foundation

/// Thai Character Cluster (TCC) boundary rules, Royal Institute RTGS romanization, and closed-class
/// tables (`th`).
enum ThGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let rtgs: String
        let gloss: String
        let subpos: String
        let cardId: String
    }

    struct ClassifierSpec: Sendable {
        let rtgs: String
        let desc: String
    }

    static let chunkRegex = try! NSRegularExpression(
        pattern:
            #"ฯลฯ|[\u0E01-\u0E2E\u0E30-\u0E45\u0E47-\u0E4E]++|ๆ|ฯ|[\u0E50-\u0E59]++|[A-Za-z0-9\+]++|[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(
        pattern: #"^[ฯ.,!?;:()\[\]{}"'«»“”‘’—–\-…]+$"#
    )
    private static let silentThanthakhatRegex = try! NSRegularExpression(
        pattern: #"[\u0E01-\u0E2E][\u0E34-\u0E3A]?\u0E4C"#
    )
    private static let toneMarksRegex = try! NSRegularExpression(pattern: #"[\u0E48-\u0E4B\u0E4E]"#)

    private static let leadVowels: Set<UnicodeScalar> = [
        "\u{0E40}", "\u{0E41}", "\u{0E42}", "\u{0E43}", "\u{0E44}"
    ]
    private static let combiningMarks: Set<UnicodeScalar> = [
        "\u{0E31}", "\u{0E34}", "\u{0E35}", "\u{0E36}", "\u{0E37}", "\u{0E38}",
        "\u{0E39}", "\u{0E3A}", "\u{0E47}", "\u{0E48}", "\u{0E49}", "\u{0E4A}",
        "\u{0E4B}", "\u{0E4C}", "\u{0E4D}", "\u{0E4E}"
    ]
    private static let postVowelDep: Set<UnicodeScalar> = ["\u{0E30}", "\u{0E32}", "\u{0E33}", "\u{0E45}"]
    private static let sonorants: Set<UnicodeScalar> = ["ง", "ญ", "น", "ม", "ย", "ร", "ล", "ว"]
    private static let clusterMedials: Set<UnicodeScalar> = ["ร", "ล", "ว"]
    private static let clusterInitials: Set<UnicodeScalar> = ["ก", "ข", "ค", "ต", "ป", "ผ", "พ", "ฟ", "บ"]

    private static let initConsRtgs: [UnicodeScalar: String] = [
        "ก": "k", "ข": "kh", "ฃ": "kh", "ค": "kh", "ฅ": "kh", "ฆ": "kh", "ง": "ng",
        "จ": "ch", "ฉ": "ch", "ช": "ch", "ซ": "s", "ฌ": "ch", "ญ": "y",
        "ฎ": "d", "ฏ": "t", "ฐ": "th", "ฑ": "th", "ฒ": "th", "ณ": "n",
        "ด": "d", "ต": "t", "ถ": "th", "ท": "th", "ธ": "th", "น": "n",
        "บ": "b", "ป": "p", "ผ": "ph", "ฝ": "f", "พ": "ph", "ฟ": "f", "ภ": "ph", "ม": "m",
        "ย": "y", "ร": "r", "ฤ": "rue", "ล": "l", "ฦ": "lue", "ว": "w",
        "ศ": "s", "ษ": "s", "ส": "s", "ห": "h", "ฬ": "l", "อ": "", "ฮ": "h"
    ]

    private static let finalConsRtgs: [UnicodeScalar: String] = [
        "ก": "k", "ข": "k", "ค": "k", "ฆ": "k",
        "ง": "ng",
        "จ": "t", "ช": "t", "ซ": "t", "ฎ": "t", "ฏ": "t", "ฐ": "t", "ฑ": "t", "ฒ": "t",
        "ด": "t", "ต": "t", "ถ": "t", "ท": "t", "ธ": "t", "ศ": "t", "ษ": "t", "ส": "t",
        "ญ": "n", "ณ": "n", "น": "n", "ร": "n", "ล": "n", "ฬ": "n",
        "บ": "p", "ป": "p", "พ": "p", "ฟ": "p", "ภ": "p",
        "ม": "m", "ย": "i", "ว": "o"
    ]

    private static let vowelMarksRtgs: [UnicodeScalar: String] = [
        "ะ": "a", "ั": "a", "า": "a", "ำ": "am", "ิ": "i", "ี": "i",
        "ึ": "ue", "ื": "ue", "ุ": "u", "ู": "u",
        "เ": "e", "แ": "ae", "โ": "o", "ใ": "ai", "ไ": "ai", "็": "o"
    ]

    static func normTh(_ text: String) -> String {
        text.trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
    }

    static func foldTh(_ text: String) -> String {
        let lower = normTh(text).lowercased()
        var out = String.UnicodeScalarView()
        out.reserveCapacity(lower.unicodeScalars.count)
        for sc in lower.unicodeScalars where !sc.properties.isWhitespace {
            out.append(sc)
        }
        return String(out)
    }

    static func translateThaiDigits(_ raw: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(raw.unicodeScalars.count)
        for sc in raw.unicodeScalars {
            if sc.value >= 0x0E50 && sc.value <= 0x0E59 {
                out.append(UnicodeScalar(0x30 + (sc.value - 0x0E50))!)
            } else {
                out.append(sc)
            }
        }
        return String(out)
    }

    static func isThaiOrAsciiDigits(_ raw: String) -> Bool {
        let scalars = raw.unicodeScalars
        guard !scalars.isEmpty else { return false }
        return scalars.allSatisfy {
            ($0.value >= 0x30 && $0.value <= 0x39) || ($0.value >= 0x0E50 && $0.value <= 0x0E59)
        }
    }

    static func scalarContains(_ haystack: [UnicodeScalar], _ needle: [UnicodeScalar]) -> Bool {
        guard !needle.isEmpty, haystack.count >= needle.count else { return false }
        let limit = haystack.count - needle.count
        for i in 0...limit where haystack[i..<(i + needle.count)].elementsEqual(needle) {
            return true
        }
        return false
    }

    static func tccBoundaries(_ scalars: [UnicodeScalar]) -> [Bool] {
        let n = scalars.count
        var valid = [Bool](repeating: true, count: n + 1)
        if n <= 1 { return valid }
        for i in 1..<n {
            let ch = scalars[i]
            let prev = scalars[i - 1]
            if combiningMarks.contains(ch) || postVowelDep.contains(ch) {
                valid[i] = false
            } else if leadVowels.contains(prev) || prev == "\u{0E31}" {
                valid[i] = false
            }
        }
        return valid
    }

    static func romanizeThRtgs(_ word: String) -> String {
        guard !word.isEmpty else { return "" }
        if word == "ๆ" { return "mai yamok" }
        if word == "ฯลฯ" { return "la" }
        let ascNum = translateThaiDigits(word)
        if V2GrammarPackHelper.isAsciiDigits(ascNum) { return ascNum }
        let stripped1 = V2GrammarPackHelper.replaceAll(normTh(word), regex: silentThanthakhatRegex, with: "")
        let stripped2 = V2GrammarPackHelper.replaceAll(stripped1, regex: toneMarksRegex, with: "")
        let s = Array(stripped2.unicodeScalars)
        var out: [String] = []
        var i = 0
        let n = s.count
        while i < n {
            let ch = s[i]
            if leadVowels.contains(ch) && i + 1 < n && initConsRtgs[s[i + 1]] != nil {
                i = consumeLeadVowel(s, start: i, out: &out)
            } else if initConsRtgs[ch] != nil {
                i = consumeInitCons(s, start: i, out: &out)
            } else if let vm = vowelMarksRtgs[ch] {
                out.append(vm)
                i += 1
            } else if ch.value < 128 {
                out.append(String(ch).lowercased())
                i += 1
            } else {
                i += 1
            }
        }
        let res = out.joined()
        return res.isEmpty ? word : res
    }

    private static func consumeLeadVowel(_ s: [UnicodeScalar], start: Int, out: inout [String]) -> Int {
        let n = s.count
        let lv = s[start]
        let c1 = s[start + 1]
        var initStr: String
        var i: Int
        if c1 == "ห" && start + 2 < n && sonorants.contains(s[start + 2]) {
            initStr = initConsRtgs[s[start + 2]] ?? ""
            i = start + 3
        } else {
            initStr = initConsRtgs[c1] ?? ""
            i = start + 2
            if i < n && clusterMedials.contains(s[i]) && clusterInitials.contains(c1) {
                initStr += initConsRtgs[s[i]] ?? ""
                i += 1
            }
        }
        return appendLeadVowelFrame(s, lv: lv, initStr: initStr, start: i, out: &out)
    }

    private static func appendLeadVowelFrame(
        _ s: [UnicodeScalar], lv: UnicodeScalar, initStr: String, start: Int, out: inout [String]
    ) -> Int {
        let n = s.count
        var i = start
        if lv == "เ" && i + 1 < n && s[i] == "ี" && s[i + 1] == "ย" {
            out.append(initStr + "ia")
            i += 2
        } else if lv == "เ" && i + 1 < n && (s[i] == "ื" || s[i] == "ึ") && s[i + 1] == "อ" {
            out.append(initStr + "uea")
            i += 2
        } else if lv == "เ" && i < n && s[i] == "า" {
            out.append(initStr + "ao")
            i += 1
        } else if lv == "เ" && i < n && (s[i] == "ิ" || s[i] == "อ") {
            out.append(initStr + "oe")
            i += 1
        } else {
            out.append(initStr + (vowelMarksRtgs[lv] ?? ""))
            if i < n && s[i] == "ะ" { i += 1 }
        }
        return i
    }

    private static func consumeInitCons(_ s: [UnicodeScalar], start: Int, out: inout [String]) -> Int {
        let n = s.count
        let ch = s[start]
        let initStr: String
        var i: Int
        if ch == "ห" && start + 1 < n && sonorants.contains(s[start + 1]) {
            initStr = initConsRtgs[s[start + 1]] ?? ""
            i = start + 2
        } else {
            initStr = initConsRtgs[ch] ?? ""
            i = start + 1
        }
        if i + 1 < n && s[i] == "ร" && s[i + 1] == "ร" {
            out.append(initStr + "an")
            return i + 2
        }
        let afterNucleus = consumeInitNucleus(s, initStr: initStr, start: i, out: &out)
        if afterNucleus < 0 { return -afterNucleus }
        return consumeOptionalCoda(s, start: afterNucleus, out: &out)
    }

    private static func consumeInitNucleus(
        _ s: [UnicodeScalar], initStr: String, start: Int, out: inout [String]
    ) -> Int {
        let n = s.count
        var i = start
        if i < n, let vStr = vowelMarksRtgs[s[i]] {
            let vm = s[i]
            i += 1
            if vm == "ั" && i < n && s[i] == "ว" {
                out.append(initStr + "ua")
                i += 1
            } else {
                if vm == "ื" && i < n && s[i] == "อ" { i += 1 }
                out.append(initStr + vStr)
            }
        } else if i < n && s[i] == "อ" && (i + 1 == n || finalConsRtgs[s[i + 1]] != nil) {
            out.append(initStr + "o")
            i += 1
        } else if i + 1 < n && s[i] == "ว", let fin = finalConsRtgs[s[i + 1]] {
            out.append(initStr + "ua" + fin)
            return -(i + 2)
        } else {
            if i < n, let fin = finalConsRtgs[s[i]],
                i + 1 == n || (vowelMarksRtgs[s[i + 1]] == nil && !leadVowels.contains(s[i + 1]))
            {
                out.append(initStr + "o" + fin)
                return -(i + 1)
            }
            out.append(initStr.isEmpty ? "o" : "\(initStr)a")
        }
        return i
    }

    private static func consumeOptionalCoda(_ s: [UnicodeScalar], start: Int, out: inout [String]) -> Int {
        let n = s.count
        guard start < n, let coda = finalConsRtgs[s[start]] else { return start }
        let nxtHasV =
            (start + 1 < n) && (vowelMarksRtgs[s[start + 1]] != nil || (s[start + 1] == "อ" && start + 2 < n))
        guard !nxtHasV else { return start }
        if let last = out.last, !(last.hasSuffix("ai") && coda == "i") {
            out[out.count - 1] = last + coda
        }
        return start + 1
    }

    static let closedTh: [String: ClosedSpec] = {
        let raw = """
            ครับ|part|khrap|polite particle (male)|polite_m|th:polite:khrap_kha
            ค่ะ|part|kha|polite particle (fem. statement)|polite_f_decl|th:polite:khrap_kha
            คะ|part|kha|polite particle (fem. Q / นะคะ)|polite_f_q|th:polite:khrap_kha
            นะครับ|part|nakhrap|gentle polite tag (male)|polite_m|th:polite:khrap_kha
            นะคะ|part|nakha|gentle polite tag (female)|polite_f|th:polite:khrap_kha
            นะ|part|na|softener (‘okay? / kindly’)|sfp|th:sfp:na_cha_loei
            จ้า|part|cha|warm cheerful particle|sfp|th:sfp:na_cha_loei
            จ้ะ|part|cha|warm friendly particle|sfp|th:sfp:na_cha_loei
            สิ|part|si|emphatic nudge (‘do / sure!’)|sfp|th:sfp:na_cha_loei
            เถอะ|part|thoe|hortative (‘let’s! / come on’)|sfp|th:sfp:na_cha_loei
            เลย|adv|loei|at all / right away / totally|intens|th:sfp:na_cha_loei
            หรอก|part|rok|reassuring counter-expectation|sfp|th:sfp:na_cha_loei
            ผม|pron|phom|I / me (male polite)|1sg_m|th:pron:register
            ฉัน|pron|chan|I / me (female / general)|1sg_f|th:pron:register
            ดิฉัน|pron|dichan|I / me (female formal)|1sg_f_form|th:pron:register
            คุณ|pron|khun|you (polite) / Mr.·Ms.|2_polite|th:pron:register
            เรา|pron|rao|we / us (or casual I)|1pl|th:pron:register
            เขา|pron|khao|he / she / they|3|th:pron:register
            พวกเขา|pron|phuakkhao|they / them|3pl|th:pron:register
            เค้า|pron|khao|he/she · cute I (spoken)|colloq|th:pron:register
            เธอ|pron|thoe|you (peer) / she|2_3|th:pron:register
            กำลัง|aux|kamlang|currently ~ing|prog|th:aspect:kamlang_yu
            อยู่|verb|yu|is at / ongoing (~ing)|loc_prog|th:aspect:kamlang_yu
            จะ|aux|cha|will / going to|fut_irr|th:aspect:cha
            เคย|aux|khoei|have ever (experiential)|exp|th:aspect:laeo_khoei
            เพิ่ง|aux|phoeng|just moments ago|recent|th:aspect:laeo_khoei
            แล้ว|aux|laeo|already / now / and then|pfv|th:aspect:laeo_khoei
            ยัง|aux|yang|still / yet|aspect|th:aspect:laeo_khoei
            ไม่|part|mai|not / no|neg|th:neg:mai_ya
            ไม่ใช่|aux|maichai|is not (noun negator)|neg_cop|th:neg:mai_ya
            ใช่|aux|chai|yes / right / is|cop_affirm|th:neg:mai_ya
            อย่า|part|ya|don’t! (prohibitive)|prohib|th:neg:mai_ya
            ไหม|part|mai|yes/no question?|q_sfp|th:q:mai_rue_yang
            มั้ย|part|mai|yes/no Q? (spoken ไหม)|q_sfp|th:q:mai_rue_yang
            เหรอ|part|roe|really? / is that so?|q_sfp|th:q:mai_rue_yang
            หรือ|conj|rue|or / yes-no Q?|coord_q|th:q:mai_rue_yang
            หรือยัง|part|rueyang|…or not yet?|q_pfv|th:q:mai_rue_yang
            อะไร|pron|arai|what?|interrog|th:q:mai_rue_yang
            ใคร|pron|khrai|who?|interrog|th:q:mai_rue_yang
            ที่ไหน|pron|thinai|where?|interrog|th:q:mai_rue_yang
            เมื่อไหร่|adv|muearai|when?|interrog|th:q:mai_rue_yang
            ทำไม|adv|thammai|why?|interrog|th:q:mai_rue_yang
            ยังไง|adv|yangngai|how? (spoken)|interrog|th:q:mai_rue_yang
            อย่างไร|adv|yangrai|how? (standard)|interrog|th:q:mai_rue_yang
            เท่าไหร่|pron|thaorai|how much?|interrog|th:q:mai_rue_yang
            เท่าไร|pron|thaorai|how much?|interrog|th:q:mai_rue_yang
            ได้|aux|dai|can / got to / okay|modal|th:modal:dai_tong
            ต้อง|aux|tong|must / have to|modal|th:modal:dai_tong
            ควร|aux|khuan|should / ought to|modal|th:modal:dai_tong
            อยาก|aux|yak|want to|desire|th:modal:dai_tong
            เป็น|aux|pen|be (role) / know how to|copula|th:copula:pen_khue_mi
            คือ|aux|khue|is / namely (definition)|copula|th:copula:pen_khue_mi
            มี|verb|mi|have / there is|exist|th:copula:pen_khue_mi
            ถูก|aux|thuk|passive marker / right / cheap|passive|th:voice:thuk_don
            โดน|aux|don|passive (‘got hit with’)|passive_colloq|th:voice:thuk_don
            ไป|part|pai|go / away (directional)|dir_away|th:serial:pai_ma_hai
            มา|part|ma|come / toward (directional)|dir_here|th:serial:pai_ma_hai
            ให้|verb|hai|give / for / let (causative)|ben_caus|th:serial:pai_ma_hai
            ที่|det|thi|that/who · at · -th|rel_loc|th:syntax:thi_khong
            ของ|prep|khong|of / belonging to|poss|th:syntax:thi_khong
            ใน|prep|nai|in / inside|loc|th:prep:core
            บน|prep|bon|on / above|loc|th:prep:core
            จาก|prep|chak|from|abl|th:prep:core
            กับ|prep|kap|with|com|th:prep:core
            เพื่อ|prep|phuea|for / in order to|purp|th:prep:core
            สำหรับ|prep|samrap|for (recipient)|ben|th:prep:core
            โดย|prep|doi|by (agent / means)|agent|th:prep:core
            ถึง|prep|thueng|to / reach / about|dir|th:prep:core
            ก็|adv|ko|then / also / well|linker|th:conj:ko_lae
            และ|conj|lae|and|coord|th:conj:ko_lae
            แต่|conj|tae|but|coord|th:conj:ko_lae
            เพราะ|conj_sub|phro|because|cause|th:conj:ko_lae
            ถ้า|conj_sub|tha|if|cond|th:conj:ko_lae
            ว่า|prep|wa|that (complementizer) / say|comp|th:conj:ko_lae
            แม้|prep|mae|even though / although|conc|th:conj:ko_lae
            มาก|adv|mak|very / much|deg|th:adv:degree
            จัง|adv|chang|so very ~! (colloquial)|deg|th:adv:degree
            กว่า|adv|kwa|more than / -er|comp|th:adv:degree
            ที่สุด|adv|thisut|most / -est|super|th:adv:degree
            เกินไป|adv|koenpai|too (excessive)|deg|th:adv:degree
            หน่อย|part|noi|a little / please (softener)|req|th:req:chuai_noi
            กรุณา|adv|karuna|please / kindly (formal)|polite|th:req:chuai_noi
            นี้|det|ni|this|dem_prox|th:cl:core
            นั้น|det|nan|that|dem_med|th:cl:core
            โน้น|det|non|that over there|dem_dist|th:cl:core
            ทุก|det|thuk|every / each|quant|th:cl:core
            หลาย|det|lai|many / several|quant|th:cl:core
            บาง|det|bang|some|quant|th:cl:core
            ซึ่ง|det|sueng|which / who (formal rel.)|rel|th:syntax:thi_khong
            เมื่อ|prep|muea|when / at (past time)|temp|th:prep:core
            ด้วย|prep|duai|with / by / also|ins|th:prep:core
            ต่อ|prep|to|toward / per / continue|prep|th:prep:core
            หนึ่ง|num|nueng|one (1)|cardinal|th:pos:adv_num
            สอง|num|song|two (2)|cardinal|th:pos:adv_num
            สาม|num|sam|three (3)|cardinal|th:pos:adv_num
            สี่|num|si|four (4)|cardinal|th:pos:adv_num
            ห้า|num|ha|five (5)|cardinal|th:pos:adv_num
            หก|num|hok|six (6)|cardinal|th:pos:adv_num
            เจ็ด|num|chet|seven (7)|cardinal|th:pos:adv_num
            แปด|num|paet|eight (8)|cardinal|th:pos:adv_num
            เก้า|num|kao|nine (9)|cardinal|th:pos:adv_num
            สิบ|num|sip|ten (10)|cardinal|th:pos:adv_num
            ยี่สิบ|num|yisip|twenty (20)|cardinal|th:pos:adv_num
            ร้อย|num|roi|hundred (100)|cardinal|th:pos:adv_num
            พัน|num|phan|thousand (1,000)|cardinal|th:pos:adv_num
            หมื่น|num|muen|ten thousand (10,000)|cardinal|th:pos:adv_num
            แสน|num|saen|hundred thousand|cardinal|th:pos:adv_num
            ล้าน|num|lan|million|cardinal|th:pos:adv_num
            ๆ|part|mai yamok|repeat previous word (2×)|redup|th:part:yamok
            """
        var out: [String: ClosedSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 6 {
            out[c[0]] = ClosedSpec(pos: c[1], rtgs: c[2], gloss: c[3], subpos: c[4], cardId: c[5])
        }
        return out
    }()

    static let classifiersTh: [String: ClassifierSpec] = {
        let raw = """
            คน|khon|people / human classifier
            ตัว|tua|animals / clothes / furniture / letters classifier
            อัน|an|general small object classifier
            เล่ม|lem|books / notebooks / knives / carts classifier
            ใบ|bai|leaves / cups / tickets / bags / hats classifier
            คัน|khan|vehicles / umbrellas / spoons classifier
            หลัง|lang|houses / buildings / roofs classifier
            เครื่อง|khrueang|machines / electronics / engines classifier
            แก้ว|kaeo|glasses / cups of drink classifier
            จาน|chan|plates / dishes of food classifier
            ขวด|khuat|bottles classifier
            ชิ้น|chin|pieces / slices classifier
            แห่ง|haeng|places / institutions classifier
            ครั้ง|khrang|times / occasions counter
            """
        var out: [String: ClassifierSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 3 {
            out[c[0]] = ClassifierSpec(rtgs: c[1], desc: c[2])
        }
        return out
    }()

    static let numeralsTh: Set<String> = [
        "หนึ่ง", "สอง", "สาม", "สี่", "ห้า", "หก", "เจ็ด", "แปด", "เก้า", "สิบ",
        "เอ็ด", "ยี่สิบ", "ร้อย", "พัน", "หมื่น", "แสน", "ล้าน", "กี่", "หลาย", "บาง"
    ]
}
