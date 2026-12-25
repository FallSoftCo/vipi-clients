import Foundation

/// Vietnamese (`vi`) tonal, diacritic-folding, kinship pronoun, classifier, and teencode rules.
enum ViGrammarRules {
    struct ChatSpec: Sendable {
        let canonicalSurface: String
        let pos: String
        let shortGloss: String
        let cardId: String
        let note: String
    }

    struct KinshipSpec: Sendable {
        let pos: String
        let shortGloss: String
        let note: String
        let cardId: String
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let shortGloss: String
        let subpos: String
        let cardId: String
    }

    static let wordAtomRegexVi = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÀ-ỹĐđ]++(?:-[A-Za-zÀ-ỹĐđ]++)*+|[0-9]++|[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegexVi = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++$"#)
    static let phrasePunctRegex = try! NSRegularExpression(pattern: #"[.,!?;:()"'“”]++"#)

    static let toneMarksVi: [UInt32: String] = [
        0x0300: "huyền", 0x0301: "sắc", 0x0309: "hỏi", 0x0303: "ngã", 0x0323: "nặng"
    ]

    private static let oToneShifts: [Character: String] = [
        "à": "òa", "á": "óa", "ả": "ỏa", "ã": "õa", "ạ": "ọa",
        "è": "òe", "é": "óe", "ẻ": "ỏe", "ẽ": "õe", "ẹ": "ọe"
    ]
    private static let uToneShifts: [Character: String] = [
        "ỳ": "ùy", "ý": "úy", "ỷ": "ủy", "ỹ": "ũy", "ỵ": "ụy"
    ]

    static let chatAbbrevVi: [String: ChatSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            ko|không|adv|not / no / Q?|vi:neg:khong_dung|Casual chat shorthand ‘ko’ for ‘không’.
            k|không|adv|not / no / Q?|vi:neg:khong_dung|1-letter texting shorthand ‘k’ for ‘không’.
            kh|không|adv|not / no|vi:neg:khong_dung|Chat abbreviation ‘kh’ for ‘không’.
            hok|không|adv|not / no|vi:neg:khong_dung|Playful spoken/chat ‘hok’ for ‘không’.
            đc|được|aux|can / okay / got to|vi:modal:duoc|Ubiquitous chat shorthand ‘đc’ for ‘được’.
            dc|được|aux|can / okay / got to|vi:modal:duoc|Diacritic-free chat shorthand ‘dc’ for ‘được’.
            j|gì|pron|what?|vi:q:khong_sao|Teencode ‘j’ for ‘gì’ (‘what?’).
            z|vậy|part|so / like that|vi:sfp:polite_mood|Southern-accent teencode ‘z’ for ‘vậy’.
            ntn|như thế nào|adv|how?|vi:q:khong_sao|Initialism ‘ntn’ for ‘như thế nào’ (‘how?’).
            mik|mình|pron|I / we (friendly)|vi:pron:kinship|Friendly teencode ‘mik’ for ‘mình’.
            mk|mình|pron|I / we (friendly)|vi:pron:kinship|Chat shorthand ‘mk’ for ‘mình’.
            vs|với|prep|with|vi:prep:core|Vietnamese chat ‘vs’ = ‘với’ (‘with’, not English versus!).
            cx|cũng|adv|also / too|vi:pos:adv_num|Chat shorthand ‘cx’ for ‘cũng’ (‘also’).
            trc|trước|adv|before / first|vi:pos:adv_num|Chat shorthand ‘trc’ for ‘trước’ (‘before’).
            bt|bình thường|adj|normal / fine|vi:pos:adj|Chat shorthand ‘bt’ for ‘bình thường’ / ‘biết’.
            r|rồi|part|already / done|vi:aspect:roi_chua|1-letter chat shorthand ‘r’ for ‘rồi’ (‘already’).
            lun|luôn|adv|right away / always|vi:pos:adv_num|Playful chat spelling ‘lun’ for ‘luôn’.
            nhìu|nhiều|adj|much / many|vi:pos:adj|Colloquial chat spelling ‘nhìu’ for ‘nhiều’.
            ak|à|part|oh / really? (SFP)|vi:sfp:polite_mood|Teencode spelling ‘ak’ for sentence-final ‘à’.
            okela|được rồi|intj|okay, great!|vi:sfp:polite_mood|Upbeat Vietnamese chat slang ‘okela’ (‘sounds good!’).
            """
        ).map { ($0[0], ChatSpec(canonicalSurface: $0[1], pos: $0[2], shortGloss: $0[3], cardId: $0[4], note: $0[5])) }
    )

    static let kinshipPronounsVi: [String: KinshipSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            tôi|pron|I / me (polite neutral)|Polite, age-neutral ‘I’ for strangers, formal writing, or public speech.|vi:pron:kinship
            bạn|pron|you / friend (peer)|Friendly same-age ‘you’ (paired with ‘mình’ or ‘tôi’); also noun ‘friend’.|vi:pron:kinship
            mình|pron|I / we (warm peer) · self|Warm, close ‘I’ (with ‘bạn’), inclusive ‘we’ (‘let’s!’), or reflexive ‘oneself’.|vi:pron:kinship
            anh|pron|you / I (older brother/male)|Kinship pronoun for a slightly older male (‘you’ to him, or ‘I’ when he speaks to ‘em’!).|vi:pron:kinship
            chị|pron|you / I (older sister/female)|Kinship pronoun for a slightly older female (‘you’ to her, or ‘I’ when she speaks to ‘em’!).|vi:pron:kinship
            em|pron|I / you (younger sibling/peer)|Kinship pronoun for the younger person in a pair (‘I’ to anh/chị/cô, or ‘you’ to someone younger!).|vi:pron:kinship
            ông|pron|grandfather / Mr. / you (elder m.)|Respectful kinship noun & pronoun for an elderly man or grandfather.|vi:pron:kinship
            bà|pron|grandmother / Mrs. / you (elder f.)|Respectful kinship noun & pronoun for an elderly woman or grandmother.|vi:pron:kinship
            cô|pron|aunt / Ms. / female teacher|Respectful address for a female teacher (‘cô giáo’) or woman of parents’/older age.|vi:pron:kinship
            chú|pron|uncle / you (father’s younger bro.)|Warm respectful address for a man slightly younger than one’s father.|vi:pron:kinship
            bác|pron|older aunt/uncle (respectful)|Respectful address for an elder older than one’s parents.|vi:pron:kinship
            tớ|pron|I / me (close Northern peer)|Casual, affectionate ‘I’ among close childhood/school friends (paired with ‘cậu’).|vi:pron:kinship
            cậu|pron|you (close peer) / maternal uncle|Casual peer ‘you’ (paired with ‘tớ’), or maternal uncle.|vi:pron:kinship
            tao|pron|I (blunt/intimate slang)|Very informal/blunt ‘I’ (paired with ‘mày’ — only close buddies, rude otherwise!).|vi:pron:kinship
            mày|pron|you (blunt/intimate slang)|Very informal/blunt ‘you’ (paired with ‘tao’).|vi:pron:kinship
            anh ấy|pron|he / him (that older brother)|3rd-person singular male pronoun (‘anh’ + ‘ấy’).|vi:pron:plural
            chị ấy|pron|she / her (that older sister)|3rd-person singular female pronoun (‘chị’ + ‘ấy’).|vi:pron:plural
            cô ấy|pron|she / her|3rd-person singular female pronoun (‘cô’ + ‘ấy’).|vi:pron:plural
            ông ấy|pron|he / him (respected elder)|3rd-person singular elder male pronoun.|vi:pron:plural
            bà ấy|pron|she / her (respected elder)|3rd-person singular elder female pronoun.|vi:pron:plural
            nó|pron|it / he / she (child/animal)|3rd-person singular for animals, objects, or younger kids.|vi:pron:plural
            họ|pron|they / them|3rd-person plural human pronoun.|vi:pron:plural
            chúng ta|pron|we / us (inclusive!)|Inclusive ‘we’ — ALWAYS includes the listener!|vi:pron:plural
            chúng tôi|pron|we / us (exclusive!)|Polite exclusive ‘we’ — excludes the listener!|vi:pron:plural
            chúng mình|pron|we / us (warm inclusive)|Affectionate inclusive ‘we’ among close friends or couples.|vi:pron:plural
            """
        ).map { ($0[0], KinshipSpec(pos: $0[1], shortGloss: $0[2], note: $0[3], cardId: $0[4])) }
    )

    static let classifiersVi: [String: (gloss: String, cardId: String)] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            cái|general inanimate classifier|vi:cl:cai_con
            con|animal / living / river / road classifier|vi:cl:cai_con
            chiếc|vehicle / neat single-item classifier|vi:cl:cai_con
            người|person / human classifier & noun|vi:cl:quyen_nguoi
            quyển|bound book / volume classifier (North)|vi:cl:quyen_nguoi
            cuốn|book / scroll / volume classifier (South)|vi:cl:quyen_nguoi
            quả|fruit / round object classifier (North)|vi:cl:quyen_nguoi
            trái|fruit / round object classifier (South)|vi:cl:quyen_nguoi
            bức|picture / wall / letter classifier|vi:cl:quyen_nguoi
            tờ|flat sheet / paper / newspaper classifier|vi:cl:quyen_nguoi
            ngôi|house / star / temple classifier|vi:cl:quyen_nguoi
            ly|glass / cup classifier|vi:cl:cai_con
            cốc|mug / glass classifier|vi:cl:cai_con
            bát|bowl classifier|vi:cl:cai_con
            món|dish / course / gift item classifier|vi:cl:cai_con
            """
        ).map { ($0[0], ($0[1], $0[2])) }
    )

    static let closedVi: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            đã|adv|đã|already / past|anterior|vi:aspect:da
            đang|adv|đang|currently ~ing|progressive|vi:aspect:dang
            sẽ|adv|sẽ|will (future)|future|vi:aspect:se
            sắp|adv|sắp|about to|imminent|vi:aspect:se
            vừa|adv|vừa|just moments ago|immediate_past|vi:aspect:vua_moi
            mới|adv|mới|just now / new|recent|vi:aspect:vua_moi
            vừa mới|adv|vừa mới|just moments ago|immediate_past|vi:aspect:vua_moi
            rồi|part|rồi|already / done|completion|vi:aspect:roi_chua
            chưa|adv|chưa|not yet / yet?|neg_perfect|vi:aspect:roi_chua
            không|adv|không|not / no / Q?|neg|vi:neg:khong_dung
            không phải|adv|không phải|is not (noun neg.)|neg_cop|vi:neg:khong_dung
            đừng|adv|đừng|don’t! (prohibitive)|prohib|vi:neg:khong_dung
            chớ|adv|chớ|don’t! (formal)|prohib|vi:neg:khong_dung
            bị|aux|bị|passive (unwanted)|pass_adv|vi:voice:bi_duoc
            được|aux|được|got to / can / okay|pass_ben_can|vi:voice:bi_duoc
            có thể|aux|có thể|can / may|modal|vi:modal:duoc
            phải|aux|phải|must / right|modal|vi:modal:duoc
            nên|aux|nên|should / therefore|modal|vi:modal:duoc
            cần|verb|cần|need|modal|vi:pos:verb
            muốn|verb|muốn|want|modal|vi:pos:verb
            làm|verb|làm|do / make / work as|action|vi:pos:verb
            đi|verb|đi|go / friendly imp. SFP|motion_sfp|vi:pos:verb
            là|aux|là|is / am / are (noun)|copula|vi:copula:la_co
            có|verb|có|have / there is|existential|vi:copula:la_co
            ạ|part|ạ|polite respect SFP|polite_sfp|vi:sfp:polite_mood
            dạ|part|dạ|polite yes / opener|polite|vi:sfp:polite_mood
            vâng|part|vâng|yes (polite North)|polite|vi:sfp:polite_mood
            nhé|part|nhé|okay? / let’s! (warm)|sfp|vi:sfp:polite_mood
            nha|part|nha|okay? (warm South)|sfp|vi:sfp:polite_mood
            nhỉ|part|nhỉ|right? / isn’t it?|sfp|vi:sfp:polite_mood
            chứ|part|chứ|surely / of course!|sfp|vi:sfp:polite_mood
            à|part|à|oh? / really? (SFP)|sfp|vi:sfp:polite_mood
            hả|part|hả|huh? / really?|sfp|vi:sfp:polite_mood
            đấy|part|đấy|there / mind you!|sfp|vi:sfp:polite_mood
            thôi|part|thôi|just / let’s / stop|sfp|vi:sfp:polite_mood
            những|det|những|plural (subset)|plural|vi:det:plural_dem
            các|det|các|plural (all group)|plural|vi:det:plural_dem
            mỗi|det|mỗi|each / every|quant|vi:det:plural_dem
            mọi|det|mọi|all / every|quant|vi:det:plural_dem
            mấy|det|mấy|how many / several|quant|vi:det:plural_dem
            này|pron|này|this|dem_prox|vi:det:plural_dem
            đó|pron|đó|that|dem_med|vi:det:plural_dem
            ấy|pron|ấy|that (mentioned)|dem_med|vi:det:plural_dem
            kia|pron|kia|that over there|dem_dist|vi:det:plural_dem
            ở|prep|ở|at / in / live|loc|vi:prep:core
            tại|prep|tại|at (formal) / due to|loc|vi:prep:core
            trong|prep|trong|inside / during|loc|vi:prep:core
            trên|prep|trên|on / above|loc|vi:prep:core
            dưới|prep|dưới|under / below|loc|vi:prep:core
            của|prep|của|of / belonging to|poss|vi:prep:core
            cho|prep|cho|for / to / give|ben|vi:prep:core
            với|prep|với|with|com|vi:prep:core
            từ|prep|từ|from|abl|vi:prep:core
            đến|prep|đến|to / arrive|dir|vi:prep:core
            về|prep|về|about / back to|dir|vi:prep:core
            thì|conj_sub|thì|then / as for (topic)|topic_pivot|vi:syntax:thi_ma
            mà|conj_sub|mà|that / but / yet|rel_but|vi:syntax:thi_ma
            và|conj|và|and|coord|vi:syntax:thi_ma
            nhưng|conj|nhưng|but|coord|vi:syntax:thi_ma
            hoặc|conj|hoặc|or|coord|vi:syntax:thi_ma
            hay|conj|hay|or (Q) / interesting|coord|vi:syntax:thi_ma
            vì|conj_sub|vì|because|cause|vi:syntax:thi_ma
            nếu|conj_sub|nếu|if|cond|vi:syntax:thi_ma
            khi|conj_sub|khi|when|temp|vi:syntax:thi_ma
            để|conj_sub|để|in order to / put|purpose|vi:syntax:thi_ma
            rất|adv|rất|very (pre-adj)|degree|vi:adv:degree
            lắm|adv|lắm|very / really (post-adj)|degree|vi:adv:degree
            quá|adv|quá|so / too ~! (post-adj)|degree|vi:adv:degree
            hơn|adv|hơn|more / -er|comp|vi:adv:degree
            nhất|adv|nhất|most / -est|super|vi:adv:degree
            cũng|adv|cũng|also / too|scope|vi:pos:adv_num
            vẫn|adv|vẫn|still|scope|vi:pos:adv_num
            đều|adv|đều|all equally|scope|vi:pos:adv_num
            chỉ|adv|chỉ|only|scope|vi:pos:adv_num
            gì|pron|gì|what?|interrog|vi:q:khong_sao
            ai|pron|ai|who?|interrog|vi:q:khong_sao
            đâu|pron|đâu|where? / not at all!|interrog|vi:q:khong_sao
            nào|det|nào|which?|interrog|vi:q:khong_sao
            sao|pron|sao|why / how?|interrog|vi:q:khong_sao
            bao nhiêu|pron|bao nhiêu|how much / how many?|interrog|vi:q:khong_sao
            không thể|aux|không thể|cannot / impossible|neg_modal|vi:modal:duoc
            một|num|một|one (1)|cardinal|vi:pos:adv_num
            hai|num|hai|two (2)|cardinal|vi:pos:adv_num
            ba|num|ba|three (3)|cardinal|vi:pos:adv_num
            bốn|num|bốn|four (4)|cardinal|vi:pos:adv_num
            năm|num|năm|five (5) / year|cardinal|vi:pos:adv_num
            sáu|num|sáu|six (6)|cardinal|vi:pos:adv_num
            bảy|num|bảy|seven (7)|cardinal|vi:pos:adv_num
            tám|num|tám|eight (8)|cardinal|vi:pos:adv_num
            chín|num|chín|nine (9)|cardinal|vi:pos:adv_num
            mười|num|mười|ten (10)|cardinal|vi:pos:adv_num
            trăm|num|trăm|hundred (100)|cardinal|vi:pos:adv_num
            nghìn|num|nghìn|thousand (1,000)|cardinal|vi:pos:adv_num
            triệu|num|triệu|million|cardinal|vi:pos:adv_num
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], shortGloss: $0[3], subpos: $0[4], cardId: $0[5])) }
    )

    static let numeralsVi: Set<String> = [
        "một", "hai", "ba", "bốn", "năm", "lăm", "sáu", "bảy", "tám", "chín", "mười",
        "mươi", "mốt", "trăm", "nghìn", "ngàn", "triệu", "mấy", "vài"
    ]

    static let nonMergeStartersVi: Set<String> = [
        "đã", "đang", "sẽ", "sắp", "không", "chưa", "đừng", "bị", "được", "rất", "cũng",
        "vẫn", "chỉ", "cái", "con", "chiếc", "quyển", "cuốn", "những", "các", "của", "ở",
        "cho", "với", "từ", "là", "và", "nhưng"
    ]

    static let allowedParticleCompoundsVi: Set<String> = [
        "không sao", "không phải", "không có gì", "không những", "không thể", "không gian",
        "không khí", "con người", "con cái", "con đường", "con gái", "con trai", "cái đẹp",
        "cho nên", "từ từ", "từ điển", "vừa mới", "có thể", "có lẽ", "có mặt", "nhưng mà"
    ]

    static let posFallbackCardsVi: [String: String] = [
        "pron": "vi:pron:kinship", "classifier": "vi:cl:cai_con", "det": "vi:det:plural_dem",
        "prep": "vi:prep:core", "conj": "vi:syntax:thi_ma", "conj_sub": "vi:syntax:thi_ma",
        "part": "vi:sfp:polite_mood", "aux": "vi:copula:la_co", "adj": "vi:pos:adj",
        "adv": "vi:pos:adv_num", "num": "vi:pos:adv_num", "intj": "vi:sfp:polite_mood",
        "verb": "vi:pos:verb", "propn": "vi:pos:noun", "noun": "vi:pos:noun"
    ]

    private static let aspectParticles: Set<String> = ["đã", "đang", "sẽ", "vừa", "mới", "vừa mới", "sắp"]
    private static let duocPassivePrevs: Set<String> = [
        "tôi", "bạn", "anh", "chị", "em", "mình", "họ", "đã", "sẽ", "vẫn", "cũng", "hôm nay"
    ]
    private static let nonKinshipProns: Set<String> = ["tôi", "họ", "nó"]

    static func normVi(_ s: String) -> String {
        let t = s.trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
        let chars = Array(t)
        guard chars.count >= 2 else { return t }
        var out = ""
        out.reserveCapacity(t.utf8.count)
        var i = 0
        var changed = false
        while i < chars.count {
            let c = chars[i]
            let cl = String(c).lowercased()
            if i + 1 < chars.count && (cl == "o" || cl == "u") {
                let n1 = Character(String(chars[i + 1]).lowercased())
                if let rep = (cl == "o" ? oToneShifts[n1] : uToneShifts[n1]) {
                    out.append(rep)
                    i += 2
                    changed = true
                    continue
                }
            }
            out.append(c)
            i += 1
        }
        return changed ? out.precomposedStringWithCanonicalMapping : t
    }

    static func foldVi(_ s: String) -> String {
        V2GrammarPackHelper.collapseWhitespace(normVi(s).lowercased())
    }

    static func foldViAscii(_ s: String) -> String {
        let lowered = s.lowercased()
        var mapped = String.UnicodeScalarView()
        for sc in lowered.unicodeScalars {
            if sc.value == 0x0111 {
                mapped.append("d")
            } else {
                mapped.append(sc)
            }
        }
        return V2GrammarPackHelper.collapseWhitespace(V2GrammarPackHelper.stripNonSpacingMarks(String(mapped)))
    }

    static func detectViTones(_ word: String) -> String {
        let normalized = normVi(word)
        let syllables = normalized.split { $0.isWhitespace || $0 == "-" }
        var tones: [String] = []
        for sylSub in syllables {
            let syl = String(sylSub)
            guard syl.contains(where: \.isLetter) else { continue }
            let nfd = syl.decomposedStringWithCanonicalMapping
            var found = "ngang"
            for sc in nfd.unicodeScalars {
                if let tone = toneMarksVi[sc.value] {
                    found = tone
                    break
                }
            }
            tones.append(found)
        }
        return tones.joined(separator: " · ")
    }

    static func detectConstructionsVi(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        let norms = wToks.map { foldVi($0.raw) }
        let lemmas = wToks.map { $0.primary?.lemma ?? "" }
        for (i, n) in norms.enumerated() {
            appendPreverbalConstructionsVi(wToks, norms: norms, lemmas: lemmas, i: i, n: n, out: &out)
            appendNominalConstructionsVi(wToks, norms: norms, i: i, n: n, out: &out)
        }
        if let lastLem = lemmas.last, (lastLem == "không" || lastLem == "chưa"), wToks.count >= 2 {
            let qExpl =
                "Placing ‘\(lastLem)’ at the end of a statement turns it into a direct yes/no question."
            out.append(
                ClauseBracket(
                    type: "clause_final_question", shortLabel: "…\(lastLem)?",
                    label: "Clause-final yes/no question (\(lastLem)?)", surface: wToks[wToks.count - 1].raw,
                    explanation: qExpl
                )
            )
        }
        return out
    }

    private static func appendPreverbalConstructionsVi(
        _ wToks: [UniversalToken], norms: [String], lemmas: [String], i: Int, n: String, out: inout [ClauseBracket]
    ) {
        let tRaw = wToks[i].raw
        if aspectParticles.contains(n) && i + 1 < wToks.count {
            let nxtRaw = wToks[i + 1].raw
            out.append(
                ClauseBracket(
                    type: "aspect_particle", shortLabel: n,
                    label: "Pre-verbal aspect/tense marker ‘\(n)’", surface: "\(tRaw) \(nxtRaw)",
                    explanation: "Invariant verb ‘\(nxtRaw)’ is framed in time by pre-verbal marker ‘\(n)’."
                )
            )
        }
        if n == "bị" && i + 1 < wToks.count {
            out.append(
                ClauseBracket(
                    type: "passive_adversative_bi", shortLabel: "bị pass.",
                    label: "Adversative passive construction (bị)", surface: "\(tRaw) \(wToks[i + 1].raw)",
                    explanation:
                        "‘bị’ marks an unwanted or unlucky passive experience (contrasting with fortunate ‘được’)."
                )
            )
        }
        if lemmas[i] == "được" {
            let nxtPos = (i + 1 < wToks.count) ? (wToks[i + 1].primary?.pos ?? "") : ""
            let prevPos = i > 0 ? (wToks[i - 1].primary?.pos ?? "") : ""
            if i + 1 < wToks.count && (nxtPos == "verb" || nxtPos == "noun" || nxtPos == "pron")
                && (i == 0 || duocPassivePrevs.contains(norms[i - 1]))
            {
                out.append(
                    ClauseBracket(
                        type: "passive_benefactive_duoc", shortLabel: "được pass.",
                        label: "Benefactive passive construction (được)", surface: "\(tRaw) \(wToks[i + 1].raw)",
                        explanation: "Pre-verbal ‘được’ marks a welcome or fortunate passive outcome."
                    )
                )
            } else if i > 0 && (prevPos == "verb" || prevPos == "noun") {
                out.append(
                    ClauseBracket(
                        type: "postverbal_modal_duoc", shortLabel: "V+được",
                        label: "Post-verbal capability ‘được’ (‘can / able to’)",
                        surface: "\(wToks[i - 1].raw) \(tRaw)",
                        explanation:
                            "Placed after the verb phrase, ‘được’ expresses practical ability or permission."
                    )
                )
            }
        }
    }

    private static func appendNominalConstructionsVi(
        _ wToks: [UniversalToken], norms: [String], i: Int, n: String, out: inout [ClauseBracket]
    ) {
        let tRaw = wToks[i].raw
        if i + 2 < wToks.count && numeralsVi.contains(n) && classifiersVi[norms[i + 1]] != nil {
            let clRaw = wToks[i + 1].raw
            let nounRaw = wToks[i + 2].raw
            out.append(
                ClauseBracket(
                    type: "classifier_phrase", shortLabel: "Num+CL+N",
                    label: "Numeral + Classifier + Noun phrase", surface: "\(tRaw) \(clRaw) \(nounRaw)",
                    explanation: "Classifier ‘\(clRaw)’ bridges numeral ‘\(tRaw)’ and head noun ‘\(nounRaw)’."
                )
            )
        }
        if tRaw.contains(" ") && kinshipPronounsVi[n] == nil && closedVi[n] == nil {
            out.append(
                ClauseBracket(
                    type: "compound_word", shortLabel: "từ ghép",
                    label: "Multi-syllable Vietnamese compound word", surface: tRaw,
                    explanation: "Space-separated syllables ‘\(tRaw)’ form one unified lexical word."
                )
            )
        }
        if let kin = kinshipPronounsVi[n], !nonKinshipProns.contains(n) {
            out.append(
                ClauseBracket(
                    type: "kinship_pronoun", shortLabel: "xưng hô",
                    label: "Kinship/relational personal pronoun (\(tRaw))", surface: tRaw,
                    explanation: kin.note
                )
            )
        }
    }
}
