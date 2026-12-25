import Foundation

/// Static Estonian (`et`) 14-case system, gradation restorer, `-gi/-ki` clitic, `-ma/-da`
/// infinitives, UniMorph feature decoders, and construction detectors.
enum EtGrammarRules {
    struct CaseRule: Sendable {
        let suffix: String
        let code: String
        let gloss: String
        let cardId: String
    }

    struct VerbSufRule: Sendable {
        let suffix: String
        let gloss: String
        let cardId: String
        let features: [String: String]
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let shortGloss: String
        let cardId: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexEt = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÀ-ÖØ-öø-ÿŠšŽžÕõÄäÖöÜü]++(?:-[A-Za-zÀ-ÖØ-öø-ÿŠšŽžÕõÄäÖöÜü]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”‘’«»—–…]++$"#)

    static let etVowels: Set<Character> = Set("aeiouõäöü")
    static let etVoicelessForKi: Set<Character> = Set("kptgbdshfšzžc")
    private static let genThemeVowels: Set<Character> = Set("iuae")
    private static let geminateCons: Set<Character> = Set("kptlsnmr")
    private static let syncopeSonorants: Set<Character> = Set("rlmn")
    private static let qualGradMap: [String: String] = [
        "toa": "tuba", "poe": "pood", "jala": "jalg", "mäe": "mägi",
        "jõe": "jõgi", "linna": "linn", "koju": "kodu"
    ]
    private static let vowelGradCons = ["g", "d", "b", "k", "t"]
    private static let negConstrWords: Set<String> = ["ei", "pole", "polnud", "ära", "ärge"]
    private static let negFollowWords: Set<String> = ["ei", "ära", "ärge"]
    private static let adessivePronsEt: Set<String> = ["mul", "sul", "tal", "meil", "teil", "neil"]
    private static let adessiveVerbsEt: Set<String> = ["on", "oli", "pole", "ei"]

    static let etCaseSufs: [CaseRule] = V2GrammarPackHelper.parseTableRows(
        """
        tesse|ill_pl|into (pl.)|et:c:ill_ine_ela
        desse|ill_pl|into (pl.)|et:c:ill_ine_ela
        teni|ter_pl|until (pl.)|et:c:tra_ter_ess
        deni|ter_pl|until (pl.)|et:c:tra_ter_ess
        tega|com_pl|with (pl.)|et:c:abe_com
        dega|com_pl|with (pl.)|et:c:abe_com
        teta|abe_pl|without (pl.)|et:c:abe_com
        deta|abe_pl|without (pl.)|et:c:abe_com
        tele|all_pl|onto / to (pl.)|et:c:all_ade_abl
        dele|all_pl|onto / to (pl.)|et:c:all_ade_abl
        telt|abl_pl|from (pl.)|et:c:all_ade_abl
        delt|abl_pl|from (pl.)|et:c:all_ade_abl
        test|ela_pl|out of (pl.)|et:c:ill_ine_ela
        dest|ela_pl|out of (pl.)|et:c:ill_ine_ela
        teks|tra_pl|becoming (pl.)|et:c:tra_ter_ess
        deks|tra_pl|becoming (pl.)|et:c:tra_ter_ess
        tena|ess_pl|as (pl.)|et:c:tra_ter_ess
        dena|ess_pl|as (pl.)|et:c:tra_ter_ess
        tes|ine_pl|in (pl.)|et:c:ill_ine_ela
        des|ine_pl|in (pl.)|et:c:ill_ine_ela
        tel|ade_pl|on / at (pl.)|et:c:all_ade_abl
        del|ade_pl|on / at (pl.)|et:c:all_ade_abl
        sid|par_pl|partitive (pl.)|et:c:par
        sse|ill|into|et:c:ill_ine_ela
        st|ela|out of / from / about|et:c:ill_ine_ela
        le|all|to / onto / for|et:c:all_ade_abl
        lt|abl|from (surface/person)|et:c:all_ade_abl
        ks|tra|into / becoming / by|et:c:tra_ter_ess
        ni|ter|until / as far as|et:c:tra_ter_ess
        na|ess|as / in role of|et:c:tra_ter_ess
        ta|abe|without|et:c:abe_com
        ga|com|with / by|et:c:abe_com
        s|ine|in / inside|et:c:ill_ine_ela
        l|ade|on / at / have|et:c:all_ade_abl
        d|nom_pl|plural|et:c:nom_gen
        t|par|partitive|et:c:par
        """
    ).map { CaseRule(suffix: $0[0], code: $0[1], gloss: $0[2], cardId: $0[3]) }

    static let etVerbSufs: [VerbSufRule] = V2GrammarPackHelper.parseTableRows(
        """
        takse|impersonal pres.|et:v:impers_perf|voice=impers,tense=pres
        dakse|impersonal pres.|et:v:impers_perf|voice=impers,tense=pres
        ksin|1sg cond. (would)|et:v:cond_quot_imp|per=1,num=sg,mood=cond
        ksid|2sg/3pl cond.|et:v:cond_quot_imp|mood=cond
        ksime|1pl cond.|et:v:cond_quot_imp|per=1,num=pl,mood=cond
        ksite|2pl cond.|et:v:cond_quot_imp|per=2,num=pl,mood=cond
        sime|1pl past|et:v:pres_past|per=1,num=pl,tense=past
        site|2pl past|et:v:pres_past|per=2,num=pl,tense=past
        mata|without doing (-ma abe.)|et:v:ma_da_inf|form=ma_abe
        mast|from doing (-ma ela.)|et:v:ma_da_inf|form=ma_ela
        mas|currently doing (-ma ine.)|et:v:ma_da_inf|form=ma_ine
        vat|quotative (reportedly)|et:v:cond_quot_imp|mood=quot
        nud|past active ptcp / conneg.|et:v:impers_perf|tense=past,form=ptcp
        tud|past passive ptcp|et:v:impers_perf|voice=pass,form=ptcp
        dud|past passive ptcp|et:v:impers_perf|voice=pass,form=ptcp
        sin|1sg past|et:v:pres_past|per=1,num=sg,tense=past
        sid|2sg/3pl past|et:v:pres_past|tense=past
        vad|3pl pres.|et:v:pres_past|per=3,num=pl,tense=pres
        ks|cond. (would)|et:v:cond_quot_imp|mood=cond
        me|1pl pres.|et:v:pres_past|per=1,num=pl,tense=pres
        te|2pl pres.|et:v:pres_past|per=2,num=pl,tense=pres
        ge|2pl/polite imp.|et:v:cond_quot_imp|per=2,num=pl,mood=imp
        ke|2pl/polite imp.|et:v:cond_quot_imp|per=2,num=pl,mood=imp
        da|-da infinitive|et:v:ma_da_inf|form=da_inf
        ta|-da infinitive|et:v:ma_da_inf|form=da_inf
        ma|-ma infinitive|et:v:ma_da_inf|form=ma_inf
        ti|impersonal past|et:v:impers_perf|voice=impers,tense=past
        di|impersonal past|et:v:impers_perf|voice=impers,tense=past
        b|3sg pres.|et:v:pres_past|per=3,num=sg,tense=pres
        n|1sg pres.|et:v:pres_past|per=1,num=sg,tense=pres
        d|2sg pres.|et:v:pres_past|per=2,num=sg,tense=pres
        s|3sg past|et:v:pres_past|per=3,num=sg,tense=past
        """
    ).map {
        VerbSufRule(
            suffix: $0[0], gloss: $0[1], cardId: $0[2], features: V2GrammarPackHelper.parseFeatMap($0[3])
        )
    }

    static let closedEt: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            on|aux|olema|is / are / has|et:v:pres_past
            olen|aux|olema|I am / have|et:v:pres_past
            oled|aux|olema|you are / have|et:v:pres_past
            oleme|aux|olema|we are / have|et:v:pres_past
            olete|aux|olema|you (pl.) are|et:v:pres_past
            oli|aux|olema|was / were|et:v:pres_past
            olin|aux|olema|I was|et:v:pres_past
            olid|aux|olema|you/they were|et:v:pres_past
            ole|aux|olema|be (conneg./imp.)|et:v:neg_pole
            olnud|aux|olema|been|et:v:impers_perf
            oleks|aux|olema|would be|et:v:cond_quot_imp
            olevat|aux|olema|reportedly is|et:v:cond_quot_imp
            olla|aux|olema|to be (-da inf.)|et:v:ma_da_inf
            olema|aux|olema|to be (-ma inf.)|et:v:ma_da_inf
            pole|aux|olema|is not / aren’t (= ei ole)|et:v:neg_pole
            polnud|aux|olema|was not (= ei olnud)|et:v:neg_pole
            poleks|aux|olema|would not be|et:v:neg_pole
            ei|aux|ei|not (invariable)|et:v:neg_pole
            ära|aux|ära|don’t! (2sg) / away|et:v:neg_pole
            ärge|aux|ära|don’t! (2pl/polite)|et:v:neg_pole
            võib|aux|võima|may / can|et:v:pres_past
            võiks|aux|võima|could / might|et:v:cond_quot_imp
            peab|aux|pidama|must (3sg)|et:v:ma_da_inf
            pean|aux|pidama|I must|et:v:ma_da_inf
            peaks|aux|pidama|should / ought to|et:v:cond_quot_imp
            lähen|verb|minema|I go|et:v:pres_past
            läheb|verb|minema|goes|et:v:pres_past
            lähme|verb|minema|let’s go! / we go|et:v:pres_past
            läheme|verb|minema|we go|et:v:pres_past
            läks|verb|minema|went|et:v:pres_past
            läksin|verb|minema|I went|et:v:pres_past
            minna|verb|minema|to go (-da inf.)|et:v:ma_da_inf
            teen|verb|tegema|I do / make|et:v:pres_past
            teed|verb|tegema|you do / make|et:v:pres_past
            teeb|verb|tegema|does / makes|et:v:pres_past
            tegin|verb|tegema|I did / made|et:v:pres_past
            tegi|verb|tegema|did / made|et:v:pres_past
            teha|verb|tegema|to do (-da inf.)|et:v:ma_da_inf
            tea|verb|teadma|know (conneg.)|et:v:neg_pole
            tean|verb|teadma|I know|et:v:pres_past
            tead|verb|teadma|you know|et:v:pres_past
            teab|verb|teadma|knows|et:v:pres_past
            teadnud|verb|teadma|knew (ptcp/conneg.)|et:v:neg_pole
            palun|intj|paluma|please / you’re welcome|et:v:pres_past
            kas|adv|kas|Q? / whether|et:pos:conj_q
            ja|conj|ja|and|et:pos:conj_q
            ning|conj|ning|and / furthermore|et:pos:conj_q
            aga|conj|aga|but / whereas|et:pos:conj_q
            ehk|conj|ehk|or / i.e. / perhaps|et:pos:conj_q
            vaid|conj|vaid|but rather / only|et:pos:conj_q
            kokku|adv|kokku|together / in total|et:pos:postp_part
            rohkem|adv|rohkem|more|et:pos:adj_adv_num
            ise|adv|ise|oneself / even|et:pos:pron
            ennast|pron|ise|oneself (part.)|et:c:par
            või|conj|või|or|et:pos:conj_q
            et|conj_sub|et|that / so that|et:pos:conj_q
            sest|conj_sub|sest|because|et:pos:conj_q
            kuna|conj_sub|kuna|since / because|et:pos:conj_q
            kui|conj_sub|kui|when / if / than|et:pos:conj_q
            nagu|conj_sub|nagu|like / as|et:pos:conj_q
            kuigi|conj_sub|kuigi|although|et:pos:conj_q
            jaoks|prep|jaoks|for (+ gen.)|et:pos:postp_part
            juures|prep|juures|at / near (+ gen.)|et:pos:postp_part
            peal|prep|peal|on top of (+ gen.)|et:pos:postp_part
            peale|prep|peale|onto / after|et:pos:postp_part
            all|prep|all|under (+ gen.)|et:pos:postp_part
            pärast|prep|pärast|after / because of|et:pos:postp_part
            eest|prep|eest|for / ago (+ gen.)|et:pos:postp_part
            puhul|prep|puhul|on occasion of|et:pos:postp_part
            kohta|prep|kohta|about / per|et:pos:postp_part
            poolt|prep|poolt|by / from side of|et:pos:postp_part
            vastu|prep|vastu|against / toward|et:pos:postp_part
            üle|prep|üle|over / across|et:pos:postp_part
            ilma|prep|ilma|without (+ -ta)|et:pos:postp_part
            enne|prep|enne|before (+ part.)|et:pos:postp_part
            koos|prep|koos|together with (+ -ga)|et:pos:postp_part
            ma|pron|mina|I (short)|et:pos:pron
            mina|pron|mina|I (emphatic)|et:pos:pron
            minu|pron|mina|my|et:c:nom_gen
            mind|pron|mina|me (part.)|et:c:par
            mul|pron|mina|on me / I have|et:c:all_ade_abl
            mulle|pron|mina|to/for me|et:c:all_ade_abl
            sa|pron|sina|you (short 2sg)|et:pos:pron
            sina|pron|sina|you (emphatic 2sg)|et:pos:pron
            sinu|pron|sina|your|et:c:nom_gen
            sind|pron|sina|you (part.)|et:c:par
            sul|pron|sina|on you / you have|et:c:all_ade_abl
            sulle|pron|sina|to/for you|et:c:all_ade_abl
            ta|pron|tema|he / she (short)|et:pos:pron
            tema|pron|tema|he / she (emphatic)|et:pos:pron
            tal|pron|tema|on him/her (has)|et:c:all_ade_abl
            talle|pron|tema|to him/her|et:c:all_ade_abl
            teda|pron|tema|him / her (part.)|et:c:par
            me|pron|meie|we (short)|et:pos:pron
            meie|pron|meie|we / our|et:pos:pron
            te|pron|teie|you (2pl / polite)|et:pos:pron
            teie|pron|teie|you / your (2pl/polite)|et:pos:pron
            nad|pron|nemad|they (short)|et:pos:pron
            nemad|pron|nemad|they (emphatic)|et:pos:pron
            nende|pron|nemad|their|et:c:nom_gen
            neid|pron|nemad|them (part.)|et:c:par
            see|pron|see|this / it|et:pos:pron
            selle|pron|see|of this / it|et:c:nom_gen
            seda|pron|see|this / it (part.)|et:c:par
            selles|det|see|in this|et:c:ill_ine_ela
            sel|det|see|on this|et:c:all_ade_abl
            need|pron|see|these / those|et:pos:pron
            oma|pron|oma|one’s own|et:pos:pron
            kes|pron|kes|who|et:pos:pron
            mis|pron|mis|what / which|et:pos:pron
            mida|pron|mis|what (part.)|et:c:par
            väga|adv|väga|very|et:pos:adj_adv_num
            ka|adv|ka|also / too|et:pos:adj_adv_num
            juba|adv|juba|already|et:pos:adj_adv_num
            veel|adv|veel|still / yet / more|et:pos:adj_adv_num
            täna|adv|täna|today|et:pos:adj_adv_num
            homme|adv|homme|tomorrow|et:pos:adj_adv_num
            eile|adv|eile|yesterday|et:pos:adj_adv_num
            siin|adv|siin|here|et:pos:adj_adv_num
            seal|adv|seal|there|et:pos:adj_adv_num
            kuidas|adv|kuidas|how|et:pos:conj_q
            kus|adv|kus|where|et:pos:conj_q
            hästi|adv|hästi|well|et:pos:adj_adv_num
            varsti|adv|varsti|soon|et:pos:adj_adv_num
            päris|adv|päris|quite / pretty|et:pos:adj_adv_num
            muidu|adv|muidu|by the way / otherwise|et:pos:adj_adv_num
            tere|intj|tere|hello / hi|et:pos:conj_q
            aitäh|intj|aitäh|thank you!|et:pos:conj_q
            noh|intj|noh|well… / alright|et:pos:conj_q
            okei|intj|okei|okay|et:pos:conj_q
            tsau|intj|tsau|hi! / bye!|et:pos:conj_q
            kuule|intj|kuulma|hey / listen!|et:v:cond_quot_imp
            lahe|adj|lahe|cool / awesome|et:pos:adj_adv_num
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], shortGloss: $0[3], cardId: $0[4])) }
    )

    private static let caseTagMap: [(String, String, String)] = V2GrammarPackHelper.parseTableRows(
        """
        IN+ESS|ine|et:c:ill_ine_ela
        INE|ine|et:c:ill_ine_ela
        IN+ABL|ela|et:c:ill_ine_ela
        ELA|ela|et:c:ill_ine_ela
        IN+ALL|ill|et:c:ill_ine_ela
        ILL|ill|et:c:ill_ine_ela
        AT+ESS|ade|et:c:all_ade_abl
        ADE|ade|et:c:all_ade_abl
        AT+ABL|abl|et:c:all_ade_abl
        ABL|abl|et:c:all_ade_abl
        AT+ALL|all|et:c:all_ade_abl
        ALL|all|et:c:all_ade_abl
        PRT|par|et:c:par
        PAR|par|et:c:par
        GEN|gen|et:c:nom_gen
        NOM|nom|et:c:nom_gen
        TRANS|tra|et:c:tra_ter_ess
        TRA|tra|et:c:tra_ter_ess
        TERM|ter|et:c:tra_ter_ess
        TER|ter|et:c:tra_ter_ess
        FRML|ess|et:c:tra_ter_ess
        ESS|ess|et:c:tra_ter_ess
        PRIV|abe|et:c:abe_com
        ABE|abe|et:c:abe_com
        COM|com|et:c:abe_com
        """
    ).map { ($0[0], $0[1], $0[2]) }

    static func foldEt(_ s: String) -> String {
        s.precomposedStringWithCanonicalMapping
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
    }

    static func restoreGenStemEt(_ stem: String) -> [(stem: String, grad: Bool)] {
        var cands: [(String, Bool)] = [(stem, false)]
        var seen: Set<String> = [stem]
        func add(_ s: String, _ grad: Bool = true) {
            if s.count >= 2 && seen.insert(s).inserted { cands.append((s, grad)) }
        }
        let chars = Array(stem)
        if chars.count >= 4, let last = chars.last, genThemeVowels.contains(last) {
            let bChars = Array(chars.dropLast())
            let b = String(bChars)
            add(b, false)
            if let bLast = bChars.last, geminateCons.contains(bLast),
                bChars.count == 1 || bChars[bChars.count - 2] != bLast
            {
                add(b + String(bLast), true)
            }
            if bChars.count >= 3 && (b.hasSuffix("nn") || b.hasSuffix("rr") || b.hasSuffix("ll")) {
                add(String(bChars.dropLast()) + "d", true)
            }
            if bChars.count >= 3, let bLast = bChars.last, syncopeSonorants.contains(bLast),
                !etVowels.contains(bChars[bChars.count - 2])
            {
                add(String(bChars.dropLast()) + "e" + String(bLast), true)
            }
        }
        if stem.hasSuffix("se") && chars.count >= 4 {
            add(String(chars.dropLast(2)) + "ne", true)
            add(String(chars.dropLast()), true)
        }
        if let mapped = qualGradMap[stem] { add(mapped, true) }
        if chars.count >= 3, let last = chars.last, genThemeVowels.contains(last),
            etVowels.contains(chars[chars.count - 2])
        {
            let head = String(chars.dropLast())
            let tail = String(last)
            for cIns in vowelGradCons {
                add(head + cIns, true)
                add(head + cIns + tail, true)
            }
        }
        return cands
    }

    static func humanEtFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        for (tag, code, cid) in caseTagMap where parts.contains(tag) {
            f["case"] = code
            cards.append(cid)
            break
        }
        applyVerbFeats(parts: parts, f: &f, cards: &cards)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [f["case"] ?? "", f["voice"] ?? "", f["mood"] ?? "", f["tense"] ?? "", perNum]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyVerbFeats(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("PASS") || parts.contains("IMPERS") {
            f["voice"] = "impers"
            cards.append("et:v:impers_perf")
        }
        if parts.contains("QUOT") {
            f["mood"] = "quot"
            cards.append("et:v:cond_quot_imp")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("et:v:cond_quot_imp")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("et:v:cond_quot_imp")
        }
        if parts.contains("NEG") {
            f["neg"] = "yes"
            cards.append("et:v:neg_pole")
        }
        if parts.contains("PST") {
            f["tense"] = "past"
            cards.append(parts.contains("V.PTCP") ? "et:v:impers_perf" : "et:v:pres_past")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("et:v:pres_past")
        } else if parts.contains("NFIN") {
            cards.append("et:v:ma_da_inf")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
    }

    static func detectConstructions(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (i, t) in wToks.enumerated() {
            guard let p = t.primary else { continue }
            let fn = foldEt(t.raw)
            let nextTok = i + 1 < wToks.count ? wToks[i + 1] : nil
            if negConstrWords.contains(fn) {
                let nxt = (negFollowWords.contains(fn) && nextTok != nil) ? nextTok!.raw : ""
                out.append(
                    ClauseBracket(
                        type: "negation_ei",
                        shortLabel: fn == "ei" ? "ei + stem" : fn,
                        label: "Invariable Estonian negation (ei + connegative / pole)",
                        surface: "\(t.raw) \(nxt)".trimmingCharacters(in: .whitespaces),
                        explanation:
                            "Estonian ei never conjugates across persons; ei ole contracts cleanly to pole."
                    )
                )
            }
            if p.features["mood"] == "quot" {
                out.append(
                    ClauseBracket(
                        type: "quotative_mood",
                        shortLabel: "-vat",
                        label: "Quotative / reported mood (-vat)",
                        surface: t.raw,
                        explanation:
                            "Marks secondhand/reported claims ('reportedly / they say') without vouching for them."
                    )
                )
            }
            if adessivePronsEt.contains(fn), let nextTok, adessiveVerbsEt.contains(foldEt(nextTok.raw)) {
                out.append(
                    ClauseBracket(
                        type: "adessive_possession",
                        shortLabel: "-l + on",
                        label: "Adessive possession (Mul on… = I have)",
                        surface: "\(t.raw) \(nextTok.raw)",
                        explanation:
                            "Estonian expresses 'have' with adessive -l on the owner + 3rd-person on / pole."
                    )
                )
            }
        }
        return out
    }
}
