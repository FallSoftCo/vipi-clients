import Foundation

/// Static Urdu (`ur`, RTL Nastaliq + Roman Urdu) normalization, transliteration, and tables.
enum UrGrammarRules {
    struct UrFusedPronSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let reading: String
        let stemDisp: String
        let postpDisp: String
        let postpGloss: String
        let subpos: String
        let card1: String
        let card2: String
    }

    struct UrIrregVerbSpec: Sendable {
        let lemma: String
        let pos: String
        let gloss: String
        let reading: String
        let subpos: String
        let features: [String: String]
        let cardId: String
    }

    struct UrClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let reading: String
        let subpos: String
        let cardId: String
    }

    struct UrVerbEndingRule: Sendable {
        let suffix: String
        let label: String
        let features: [String: String]
        let cardId: String
    }

    private static let urLetter =
        #"[\u0621-\u065F\u0670-\u06D3\u06D5-\u06EF\u06FA-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF]"#

    static let tokenRegex = try! NSRegularExpression(
        pattern: #"[.,!?;:،؛؟۔٪()\[\]"“”‘’«»—–\-…]++|[0-9۰-۹٠-٩]++(?:[.,٫][0-9۰-۹٠-٩]++)*+|"#
            + urLetter + #"++(?:\u200c"# + urLetter + #"++)*+|[A-Za-z0-9]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:،؛؟۔٪()\[\]"“”‘’«»—–\-…]+$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9۰-۹٠-٩]+(?:[.,٫][0-9۰-۹٠-٩]+)*$"#)
    static let urCharRegex = try! NSRegularExpression(pattern: #"[\u0600-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF]"#)
    private static let harakatUrRegex = try! NSRegularExpression(
        pattern: #"[\u0610-\u061A\u064B-\u064F\u0651-\u0653\u0655-\u065F\u0670\u06D6-\u06ED]"#
    )

    private static let aspiratedUr: [String: String] = [
        "بھ": "bh", "پھ": "ph", "تھ": "th", "ٹھ": "ṭh", "جھ": "jh", "چھ": "ch", "دھ": "dh",
        "ڈھ": "ḍh", "رھ": "rh", "کھ": "kh", "گھ": "gh", "لھ": "lh", "مھ": "mh", "نھ": "nh"
    ]
    private static let charRomUr: [Character: String] = [
        "آ": "ā", "ا": "a", "أ": "a", "إ": "i", "ب": "b", "پ": "p", "ت": "t", "ٹ": "ṭ", "ث": "s",
        "ج": "j", "چ": "c", "ح": "h", "خ": "kh", "د": "d", "ڈ": "ḍ", "ذ": "z", "ر": "r", "ڑ": "ṛ",
        "ز": "z", "ژ": "zh", "س": "s", "ش": "sh", "ص": "s", "ض": "z", "ط": "t", "ظ": "z", "ع": "a",
        "غ": "gh", "ف": "f", "ق": "q", "ک": "k", "گ": "g", "ل": "l", "م": "m", "ن": "n", "ں": "ṉ",
        "و": "o", "ؤ": "o", "ہ": "h", "ۃ": "a", "ة": "a", "ھ": "h", "ء": "", "ی": "ī", "ئ": "i", "ے": "e"
    ]
    private static let izafatExclusions: Set<String> = ["لیے", "لئے", "چائے", "جائے", "آئے", "گئے", "نئے"]

    static func hasIzafatUr(_ raw: String) -> Bool {
        let s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        return !s.isEmpty && !izafatExclusions.contains(s)
            && (V2GrammarPackHelper.scalarHasSuffix(s, "\u{0650}")
                || V2GrammarPackHelper.scalarHasSuffix(s, "ۂ")
                || V2GrammarPackHelper.scalarHasSuffix(s, "ۂ")
                || V2GrammarPackHelper.scalarHasSuffix(s, "ئے"))
    }

    static func normUr(_ text: String) -> String {
        guard !text.isEmpty else { return "" }
        var mapped = ""
        mapped.reserveCapacity(text.count)
        for sc in text.unicodeScalars {
            switch sc {
            case "ي", "ى": mapped.append("ی")
            case "ك": mapped.append("ک")
            case "ه", "ە", "ۂ": mapped.append("ہ")
            case "\u{0640}", "\u{0650}", "ٔ", "\u{200C}": break
            default: mapped.unicodeScalars.append(sc)
            }
        }
        let stripped = V2GrammarPackHelper.replaceAll(mapped, regex: harakatUrRegex, with: "")
        return V2GrammarPackHelper.collapseWhitespace(stripped)
    }

    static func foldUr(_ text: String) -> String {
        let t = normUr(text)
            .replacingOccurrences(of: "ۃ", with: "ہ")
            .replacingOccurrences(of: "ة", with: "ہ")
            .replacingOccurrences(of: "ء", with: "")
            .replacingOccurrences(of: "لئے", with: "لیے")
            .replacingOccurrences(of: "چاہئے", with: "چاہیے")
            .replacingOccurrences(of: "کیجئے", with: "کیجیے")
            .replacingOccurrences(of: "دیجئے", with: "دیجیے")
            .replacingOccurrences(of: "لیجئے", with: "لیجیے")
        return V2GrammarPackHelper.collapseWhitespace(t)
    }

    static func romanizeUr(_ word: String) -> String {
        let chars = Array(normUr(word))
        guard !chars.isEmpty else { return "" }
        var out = ""
        var i = 0
        let n = chars.count
        let vowelPrev: Set<Character> = ["ا", "و", "ی", "ے"]
        while i < n {
            if i + 1 < n {
                let di = String([chars[i], chars[i + 1]])
                if let asp = aspiratedUr[di] {
                    out.append(asp)
                    i += 2
                    continue
                }
            }
            let ch = chars[i]
            if ch == "ا" && i > 0 {
                out.append("ā")
            } else if ch == "ہ" && i == n - 1 && i > 0 && !vowelPrev.contains(chars[i - 1]) {
                out.append("a")
            } else if ch == "ی" && i == 0 {
                out.append("y")
            } else if ch == "و" && i == 0 {
                out.append("v")
            } else if let rom = charRomUr[ch] {
                out.append(rom)
            }
            i += 1
        }
        return out
    }

    static let verbEndingsUr: [UrVerbEndingRule] = {
        let raw = """
            ئیے|hon imp (آپ)|mood=imp,polite=aap|ur:polite:adab
            یے|hon imp (آپ)|mood=imp,polite=aap|ur:polite:adab
            تا|m.sg hab.|gen=m,num=sg,aspect=hab|ur:aspect:hab
            تیں|f.pl hab.|gen=f,num=pl,aspect=hab|ur:aspect:hab
            تی|f. hab.|gen=f,aspect=hab|ur:aspect:hab
            تے|m.pl/hon hab.|gen=m,num=pl,aspect=hab|ur:aspect:hab
            نے|obl. inf.|form=inf,case=obl|ur:form:NFIN_KAR
            نی|f. inf.|form=inf,gen=f|ur:form:NFIN_KAR
            ؤں|1sg subj.|per=1,num=sg,mood=subj|ur:mood:SBJV
            وں|1sg subj.|per=1,num=sg,mood=subj|ur:mood:SBJV
            ئیں|pl/hon subj.|num=pl,mood=subj|ur:mood:SBJV
            یں|pl/hon subj.|num=pl,mood=subj|ur:mood:SBJV
            ؤ|2pl imp (تم)|mood=imp,polite=tum|ur:polite:adab
            یا|m.sg pfv.|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            ئی|f.sg pfv.|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            ئے|m.pl pfv. / 3sg subj.|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            ا|m.sg pfv.|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            ی|f.sg pfv.|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            ے|m.pl pfv. / 3sg subj.|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            """
        return V2GrammarPackHelper.parseTableRows(raw).compactMap { c in
            guard c.count == 4 else { return nil }
            return UrVerbEndingRule(
                suffix: c[0], label: c[1], features: V2GrammarPackHelper.parseFeatMap(c[2]), cardId: c[3])
        }
    }()

    static let fusedPronUr: [String: UrFusedPronSpec] = {
        let raw = """
            مجھے|pron|میں|to me / I (dat.)|mujhe|مجھ|کو|to/DO|1sg dat|ur:postp:ko|ur:case:oblique
            تجھے|pron|تو|to you (tu)|tujhe|تجھ|کو|to/DO|2sg dat|ur:postp:ko|ur:polite:adab
            تمہیں|pron|تم|to you / you|tumheṉ|تم|کو|to/DO|2pl dat|ur:postp:ko|ur:polite:adab
            اسے|pron|وہ|him / her / to him-her|use / ise|اس|کو|to/DO|3sg dat|ur:postp:ko|ur:case:oblique
            ہمیں|pron|ہم|to us / us|hameṉ|ہم|کو|to/DO|1pl dat|ur:postp:ko|ur:case:oblique
            انہیں|pron|وہ|them / to them|unheṉ / inheṉ|ان|کو|to/DO|3pl dat|ur:postp:ko|ur:case:oblique
            کسے|pron|کون|whom / to whom|kise|کس|کو|to/DO|q dat|ur:postp:ko|ur:case:oblique
            جسے|pron|جو|whom (rel.)|jise|جس|کو|to/DO|rel dat|ur:postp:ko|ur:case:oblique
            میرا|pron|میں|my (m.sg)|merā|مجھ|را|poss. m.sg|1sg poss m|ur:postp:ka_ke_ki|ur:pron:core
            میری|pron|میں|my (f.)|merī|مجھ|ری|poss. f.|1sg poss f|ur:postp:ka_ke_ki|ur:pron:core
            میرے|pron|میں|my (m.pl/obl)|mere|مجھ|رے|poss. m.obl|1sg poss obl|ur:postp:ka_ke_ki|ur:case:oblique
            تیرا|pron|تو|your (tu, m.sg)|terā|تجھ|را|poss. m.sg|2sg poss m|ur:postp:ka_ke_ki|ur:polite:adab
            تیری|pron|تو|your (tu, f.)|terī|تجھ|ری|poss. f.|2sg poss f|ur:postp:ka_ke_ki|ur:polite:adab
            تیرے|pron|تو|your (tu, m.obl)|tere|تجھ|رے|poss. m.obl|2sg poss obl|ur:postp:ka_ke_ki|ur:polite:adab
            تمہارا|pron|تم|your (m.sg)|tumhārā|تم|ہارا|poss. m.sg|2pl poss m|ur:postp:ka_ke_ki|ur:polite:adab
            تمہاری|pron|تم|your (f.)|tumhārī|تم|ہاری|poss. f.|2pl poss f|ur:postp:ka_ke_ki|ur:polite:adab
            تمہارے|pron|تم|your (m.pl/obl)|tumhāre|تم|ہارے|poss. m.obl|2pl poss obl|ur:postp:ka_ke_ki|ur:polite:adab
            ہمارا|pron|ہم|our (m.sg)|hamārā|ہم|آرا|poss. m.sg|1pl poss m|ur:postp:ka_ke_ki|ur:pron:core
            ہماری|pron|ہم|our (f.)|hamārī|ہم|آری|poss. f.|1pl poss f|ur:postp:ka_ke_ki|ur:pron:core
            ہمارے|pron|ہم|our (m.pl/obl)|hamāre|ہم|آرے|poss. m.obl|1pl poss obl|ur:postp:ka_ke_ki|ur:case:oblique
            انہوں|pron|وہ|they / he-she (hon. obl.)|unhoṉ|وہ|وں|obl.pl|3pl obl|ur:case:oblique|ur:pron:core
            """
        var out: [String: UrFusedPronSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 11 {
            out[c[0]] = UrFusedPronSpec(
                pos: c[1], lemma: c[2], gloss: c[3], reading: c[4], stemDisp: c[5],
                postpDisp: c[6], postpGloss: c[7], subpos: c[8], card1: c[9], card2: c[10]
            )
        }
        return out
    }()

    static let irregVerbsUr: [String: UrIrregVerbSpec] = {
        let raw = """
            ہوں|ہونا|aux|am|hūṉ|1sg pres|per=1,num=sg,tense=pres|ur:verb:copula
            ہے|ہونا|aux|is|hai|3sg pres|per=3,num=sg,tense=pres|ur:verb:copula
            ہو|ہونا|aux|are (تم) / be|ho|2pl pres / subj|per=2,tense=pres|ur:verb:copula
            ہیں|ہونا|aux|are (pl. / آپ)|haiṉ|pl / hon pres|num=pl,tense=pres|ur:verb:copula
            تھا|ہونا|aux|was (m.sg)|thā|m.sg past|gen=m,num=sg,tense=past|ur:verb:copula
            تھی|ہونا|aux|was (f.sg)|thī|f.sg past|gen=f,num=sg,tense=past|ur:verb:copula
            تھے|ہونا|aux|were (m.pl / آپ)|the|m.pl past|gen=m,num=pl,tense=past|ur:verb:copula
            تھیں|ہونا|aux|were (f.pl)|thīṉ|f.pl past|gen=f,num=pl,tense=past|ur:verb:copula
            ہوا|ہونا|verb|happened / became (m.)|huā|m.sg pfv|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            ہوئی|ہونا|verb|happened / became (f.)|huī|f.sg pfv|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            ہوئے|ہونا|verb|happened / became (m.pl)|hue|m.pl pfv|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            گا|گا|aux|will (m.sg)|gā|m.sg fut|gen=m,num=sg,tense=fut|ur:tense:FUT
            گی|گا|aux|will (f.)|gī|f. fut|gen=f,tense=fut|ur:tense:FUT
            گے|گا|aux|will (m.pl / آپ)|ge|m.pl fut|gen=m,num=pl,tense=fut|ur:tense:FUT
            کیے|کرنا|verb|did / made (m.pl)|kiye|m.pl pfv|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            کیجیے|کرنا|verb|please do (آپ)|kījiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            کرو|کرنا|verb|do! (تم)|karo|2pl imp|mood=imp,polite=tum|ur:polite:adab
            کروں|کرنا|verb|do (1sg subj.)|karūṉ|1sg subj|per=1,num=sg,mood=subj|ur:mood:SBJV
            کریں|کرنا|verb|do (pl/hon subj.)|kareṉ|pl/hon subj|num=pl,mood=subj|ur:mood:SBJV
            گیا|جانا|verb|went / completion (m.sg)|gayā|m.sg pfv|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            گئی|جانا|verb|went / completion (f.sg)|gaī|f.sg pfv|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            گئے|جانا|verb|went / completion (m.pl)|gae|m.pl pfv|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            گئیں|جانا|verb|went (f.pl)|gaīṉ|f.pl pfv|gen=f,num=pl,aspect=pfv|ur:aspect:pfv
            جائیے|جانا|verb|please go (آپ)|jāiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            دیا|دینا|verb|gave (m.sg)|diyā|m.sg pfv|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            دی|دینا|verb|gave (f.sg)|dī|f.sg pfv|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            دیے|دینا|verb|gave (m.pl)|diye|m.pl pfv|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            دے|دینا|verb|give (3sg subj. / stem)|de|3sg subj|mood=subj|ur:mood:SBJV
            دیں|دینا|verb|give (pl/hon subj.)|deṉ|pl subj|num=pl,mood=subj|ur:mood:SBJV
            دیجیے|دینا|verb|please give (آپ)|dījiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            لیا|لینا|verb|took (m.sg)|liyā|m.sg pfv|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            لی|لینا|verb|took (f.sg)|lī|f.sg pfv|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            لے|لینا|verb|take (3sg subj. / stem)|le|3sg subj|mood=subj|ur:mood:SBJV
            لیں|لینا|verb|take (pl/hon subj.)|leṉ|pl subj|num=pl,mood=subj|ur:mood:SBJV
            لیجیے|لینا|verb|please take (آپ)|lījiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            لو|لینا|verb|take! (تم)|lo|2pl imp|mood=imp,polite=tum|ur:verb:vector_modal
            پیا|پینا|verb|drank (m.sg)|piyā|m.sg pfv|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            پی|پینا|verb|drank (f.) / drink|pī|f. pfv|gen=f,aspect=pfv|ur:aspect:pfv
            آئیے|آنا|verb|please come (آپ)|āiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            لائیے|لانا|verb|please bring (آپ)|lāiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            فرمائیے|فرمانا|verb|please say / grace (آپ)|farmāiye|adab hon imp|mood=imp,polite=adab|ur:polite:adab
            بیٹھیے|بیٹھنا|verb|please sit (آپ)|baiṭhiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            رکھیے|رکھنا|verb|please place/keep (آپ)|rakhiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            رہا|رہنا|aux|progressive ~ing (m.sg)|rahā|m.sg prog|gen=m,num=sg,aspect=prog|ur:aspect:prog
            رہی|رہنا|aux|progressive ~ing (f.)|rahī|f. prog|gen=f,aspect=prog|ur:aspect:prog
            رہے|رہنا|aux|progressive ~ing (m.pl/hon)|rahe|m.pl prog|gen=m,num=pl,aspect=prog|ur:aspect:prog
            سکتا|سکنا|aux|can (m.sg)|saktā|m.sg modal|gen=m,num=sg,modal=can|ur:verb:vector_modal
            سکتی|سکنا|aux|can (f.)|saktī|f. modal|gen=f,modal=can|ur:verb:vector_modal
            سکتے|سکنا|aux|can (m.pl/hon)|sakte|m.pl modal|gen=m,num=pl,modal=can|ur:verb:vector_modal
            چکا|چکنا|aux|already finished (m.sg)|cukā|m.sg completive|gen=m,aspect=pfv|ur:verb:vector_modal
            چکی|چکنا|aux|already finished (f.)|cukī|f. completive|gen=f,aspect=pfv|ur:verb:vector_modal
            چکے|چکنا|aux|already finished (m.pl)|cuke|m.pl completive|gen=m,num=pl,aspect=pfv|ur:verb:vector_modal
            پڑتا|پڑنا|aux|have to (m.sg)|paṛtā|compulsion|gen=m|ur:verb:compulsion
            پڑا|پڑنا|aux|had to / fell (m.sg)|paṛā|m.sg pfv|gen=m,aspect=pfv|ur:verb:compulsion
            چاہیے|چاہیے|aux|need / should|cāhiye|modal|modal=should|ur:verb:compulsion
            """
        var out: [String: UrIrregVerbSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 8 {
            out[c[0]] = UrIrregVerbSpec(
                lemma: c[1], pos: c[2], gloss: c[3], reading: c[4], subpos: c[5],
                features: V2GrammarPackHelper.parseFeatMap(c[6]), cardId: c[7]
            )
        }
        return out
    }()

    static let closedUr: [String: UrClosedSpec] = {
        let raw = """
            نے|prep|نے|ergative subj.|ne|erg|ur:postp:ne
            کو|prep|کو|to / DO / dat.|ko|acc/dat|ur:postp:ko
            کا|prep|کا|of / ’s (m.sg)|kā|poss m.sg|ur:postp:ka_ke_ki
            کے|prep|کا|of / ’s (m.pl/obl)|ke|poss m.obl|ur:postp:ka_ke_ki
            کی|prep|کا|of / ’s (f.)|kī|poss f.|ur:postp:ka_ke_ki
            پر|prep|پر|on / at|par|loc|ur:postp:loc_abl
            پہ|prep|پر|on / at (spoken)|pe|loc spoken|ur:postp:loc_abl
            سے|prep|سے|from / with / than|se|abl/ins|ur:postp:loc_abl
            تک|prep|تک|until / up to|tak||ur:postp:loc_abl
            لیے|prep|لیے|for (کے لیے)|liye|postp|ur:postp:compound
            ساتھ|prep|ساتھ|with / together|sāth|postp|ur:postp:compound
            بعد|prep|بعد|after (کے بعد)|ba'd|postp|ur:postp:compound
            پہلے|prep|پہلے|before / first|pahle|postp/adv|ur:postp:compound
            پاس|prep|پاس|near / have (کے پاس)|pās|postp|ur:postp:compound
            بارے|prep|بارے|about (کے بارے میں)|bāre|postp|ur:postp:compound
            بغیر|prep|بغیر|without (کے بغیر)|baghair|postp|ur:postp:compound
            طرف|prep|طرف|toward (کی طرف)|taraf|postp|ur:postp:compound
            وجہ|noun|وجہ|reason (کی وجہ سے)|vajah|f.|ur:postp:compound
            والا|prep|والا|one with / about to (m.)|vālā|m.sg|ur:form:NFIN_KAR
            والے|prep|والا|ones with / about to (m.pl/obl)|vāle|m.pl/obl|ur:form:NFIN_KAR
            والی|prep|والا|one with / about to (f.)|vālī|f.|ur:form:NFIN_KAR
            ہم|pron|ہم|we|ham|1pl|ur:pron:core
            تم|pron|تم|you (familiar)|tum|2pl tum|ur:polite:adab
            آپ|pron|آپ|you (respectful)|āp|hon aap|ur:polite:adab
            یہ|pron|یہ|this / he / she / these|ye|near|ur:pron:core
            وہ|pron|وہ|that / he / she / they|vo|far|ur:pron:core
            اس|det|وہ|this / that / him-her (obl.)|is / us|sg obl|ur:case:oblique
            ان|det|وہ|these / those / them (obl.)|in / un|pl obl|ur:case:oblique
            مجھ|pron|میں|me (obl. stem)|mujh|1sg obl|ur:case:oblique
            کس|det|کون|which / whom (obl.)|kis|q obl|ur:case:oblique
            جس|pron|جو|which / whom (rel. obl.)|jis|rel obl|ur:case:oblique
            اپنا|pron|اپنا|one’s own (m.sg)|apnā|refl m.sg|ur:pron:core
            اپنی|pron|اپنا|one’s own (f.)|apnī|refl f.|ur:pron:core
            اپنے|pron|اپنا|one’s own (m.pl/obl)|apne|refl m.obl|ur:pron:core
            کون|pron|کون|who|kaun|q|ur:pron:core
            جو|pron|جو|who / which (rel.)|jo|rel|ur:pron:core
            کوئی|det|کوئی|someone / any|koī|indef|ur:pron:core
            کسی|pron|کوئی|someone / any (obl.)|kisī|indef obl|ur:case:oblique
            کچھ|det|کچھ|some / something|kuch|indef|ur:pron:core
            سب|pron|سب|all / everyone|sab||ur:pron:core
            نہیں|part|نہیں|not / no|nahīṉ|neg|ur:part:focus_neg
            مت|part|مت|don’t! (imperative)|mat|neg imp|ur:part:focus_neg
            نہ|part|نہ|not / do not (polite)|na|neg|ur:part:focus_neg
            بھی|part|بھی|also / too / even|bhī|focus|ur:part:focus_neg
            ہی|part|ہی|only / right (emphatic)|hī|focus|ur:part:focus_neg
            تو|part|تو|as for (topic) / then (or tu)|to / tū|topic|ur:part:focus_neg
            جی|part|جی|yes (polite) / respect marker|jī|honorific|ur:polite:adab
            اور|conj|اور|and / more|aur||ur:conj:core
            لیکن|conj|لیکن|but|lekin||ur:conj:core
            مگر|conj|مگر|but|magar||ur:conj:core
            یا|conj|یا|or|yā||ur:conj:core
            کہ|conj_sub|کہ|that|ke / kih||ur:conj:core
            کیونکہ|conj_sub|کیونکہ|because|kyoṉke||ur:conj:core
            اگر|conj_sub|اگر|if|agar||ur:conj:core
            تاکہ|conj_sub|تاکہ|so that (+ subj.)|tāke||ur:mood:SBJV
            جب|conj_sub|جب|when|jab||ur:conj:core
            تب|adv|تب|then|tab||ur:pos:adv
            اب|adv|اب|now|ab||ur:pos:adv
            ابھی|adv|ابھی|right now / still|abhī|اب+ہی|ur:part:focus_neg
            یہاں|adv|یہاں|here|yahāṉ||ur:pos:adv
            وہاں|adv|وہاں|there|vahāṉ||ur:pos:adv
            کہاں|adv|کہاں|where?|kahāṉ|q|ur:pos:adv
            کب|adv|کب|when?|kab|q|ur:pos:adv
            کیوں|adv|کیوں|why?|kyoṉ|q|ur:pos:adv
            کیسے|adv|کیسے|how?|kaise|q|ur:pos:adv
            بہت|adv|بہت|very / much|bahut||ur:pos:adv
            تھوڑا|adj|تھوڑا|a little (m.)|thoṛā|m.sg|ur:pos:adj
            تھوڑی|adj|تھوڑا|a little (f.)|thoṛī|f.|ur:pos:adj
            کل|adv|کل|yesterday / tomorrow|kal||ur:pos:adv
            آج|adv|آج|today|āj||ur:pos:adv
            پھر|adv|پھر|again / then|phir||ur:pos:adv
            جلدی|adv|جلدی|quickly / early|jaldī||ur:pos:adv
            ضرور|adv|ضرور|definitely / surely|zarūr||ur:pos:adv
            شاید|adv|شاید|maybe / perhaps|shāyad|(+ subj.)|ur:mood:SBJV
            روز|adv|روز|daily / every day|roz||ur:pos:adv
            براہ|prep|براہ|by way of (براہِ کرم kindly)|barāh-e|izafat|ur:syntax:izafat
            ایک|det|ایک|one / a|ek||ur:pos:propn_num
            دو|num|دو|two (or give!)|do||ur:pos:propn_num
            تین|num|تین|three|tīn||ur:pos:propn_num
            چار|num|چار|four|cār||ur:pos:propn_num
            پانچ|num|پانچ|five|pāṉc||ur:pos:propn_num
            دس|num|دس|ten|das||ur:pos:propn_num
            پورا|adj|پورا|full / complete (m.sg)|pūrā|m.sg|ur:pos:adj
            پوری|adj|پورا|full / complete (f.)|pūrī|f.|ur:pos:adj
            پورے|adj|پورا|full / complete (m.pl/obl)|pūre|m.pl/obl|ur:pos:adj
            السلام|intj|السلام|peace (السلام علیکم)|as-salāmu|greeting|ur:polite:adab
            علیکم|intj|علیکم|upon you (السلام علیکم)|alaikum|greeting|ur:polite:adab
            عائشہ|propn|عائشہ|Aisha|Ā'isha|name|ur:pos:propn_num
            احمد|propn|احمد|Ahmad|Ahmad|name|ur:pos:propn_num
            """
        var out: [String: UrClosedSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 7 {
            out[c[0]] = UrClosedSpec(pos: c[1], lemma: c[2], gloss: c[3], reading: c[4], subpos: c[5], cardId: c[6])
        }
        return out
    }()

    static let sentEndPunctsUr: Set<String> = ["۔", ".", "!", "?", "؟", "\"", "“"]
    static let clauseResetPunctsUr: Set<String> = ["۔", ".", "!", "?", "؟"]
    static let compoundPostpTailsUr: Set<String> = [
        "لیے", "ساتھ", "بعد", "پہلے", "پاس", "بارے", "بغیر", "طرف", "وجہ",
        "خلاف", "علاوہ", "نیچے", "اوپر", "سامنے", "پیچھے", "اندر", "باہر"
    ]
    static let postpositionsUr: Set<String> = ["نے", "کو", "کا", "کے", "کی", "میں", "پر", "پہ", "سے", "تک"]
    static let lightVerbsUr: Set<String> = ["کرنا", "ہونا", "دینا", "فرمانا", "لانا", "رکھنا"]
    static let vectorLemmasUr: Set<String> = ["جانا", "لینا", "دینا", "پڑنا"]
    static let modalLemmasUr: Set<String> = ["سکنا", "پانا", "چکنا"]

    static func humanUrFeats(_ feats: String) -> (features: [String: String], cards: [String], label: String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("OBL") {
            f["case"] = "obl"
            cards.append("ur:case:oblique")
        }
        if parts.contains("NFIN") {
            cards.append("ur:form:NFIN_KAR")
            f["form"] = "inf"
            return (f, cards, "infinitive")
        }
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("ur:polite:adab")
        } else if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("ur:mood:SBJV")
        }
        if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("ur:tense:FUT")
        } else if parts.contains("PROG") {
            f["aspect"] = "prog"
            cards.append("ur:aspect:prog")
        } else if parts.contains("HAB") || parts.contains("IPFV") {
            f["aspect"] = "hab"
            cards.append("ur:aspect:hab")
        } else if parts.contains("PFV") || parts.contains("PST") {
            f["aspect"] = "pfv"
            cards.append("ur:aspect:pfv")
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
