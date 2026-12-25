import Foundation

/// Tagalog / Filipino (`tl`) Philippine-type voice/focus, root-internal infixes (`-um-`/`-in-`),
/// CV-reduplication, `pang-angkop` linker (`-ng/-g/na`), and Wackernagel enclitic rules.
enum TlGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let shortGloss: String
        let subpos: String
        let cardId: String
    }

    struct ChatSpec: Sendable {
        let stdLemma: String
        let pos: String
        let shortGloss: String
        let cardId: String
        let note: String
    }

    struct SyncopatedSpec: Sendable {
        let root: String
        let affix: String
        let focusTag: String
        let cardId: String
    }

    struct PrefixRule: Sendable {
        let prefix: String
        let pos: String
        let gloss: String
        let aspect: String
        let cardId: String
    }

    struct MorphResult: Sendable {
        let root: String
        let pos: String
        let subpos: String
        let morphemes: [MorphemePiece]
        let cards: [String]
        let features: [String: String]
    }

    static let tokenRegexTl = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÀ-ÿ]++(?:-[A-Za-zÀ-ÿ]++)*+|[0-9]++|[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegexTl = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++$"#)
    static let phrasePunctRegex = try! NSRegularExpression(pattern: #"[.,!?;:()"'“”]++"#)

    private static let vowelsTl: Set<Character> = Set("aeiou")
    private static let niMetathesisChars: Set<Character> = Set("lwyh")
    private static let clustersTl = [
        "tr", "pr", "br", "kr", "gr", "dr", "fr", "pl", "bl", "kl", "gl", "fl", "ts", "sw", "kw"
    ]

    static let closedTl: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            ang|prep|ang|pivot / topic marker (‘the’)|ang_pivot|tl:marker:ang_si
            si|prep|si|personal name pivot marker|ang_person|tl:marker:ang_si
            sina|prep|sina|plural personal pivot (‘X & co.’)|ang_person_pl|tl:marker:ang_si
            ng|prep|ng|genitive / non-pivot doer / indef. obj|ng_gen|tl:marker:ng_ni
            ni|prep|ni|personal genitive / non-pivot doer|ng_person|tl:marker:ng_ni
            nina|prep|nina|plural personal genitive / doer|ng_person_pl|tl:marker:ng_ni
            sa|prep|sa|to / at / in / on / for (oblique)|sa_obl|tl:marker:sa_kay
            kay|prep|kay|to / for / at [person]|sa_person|tl:marker:sa_kay
            kina|prep|kina|to / at [person & family]|sa_person_pl|tl:marker:sa_kay
            nasa|prep|nasa|is located at / in / on|loc_pred|tl:marker:sa_kay
            para|prep|para|for / in order to|ben|tl:marker:sa_kay
            tungkol|prep|tungkol|about / regarding (+ sa)|topic|tl:marker:sa_kay
            hanggang|prep|hanggang|until / up to|term|tl:marker:sa_kay
            mula|prep|mula|from (+ sa)|abl|tl:marker:sa_kay
            kaysa|prep|kaysa|than (comparative)|comp|tl:pos:adj
            ako|pron|ako|I (ANG pivot)|1sg_ang|tl:pron:three_sets
            ko|pron|ako|my / by-me (NG enclitic)|1sg_ng|tl:pron:three_sets
            akin|pron|ako|mine / to-me (SA oblique)|1sg_sa|tl:pron:three_sets
            ikaw|pron|ikaw|you (ANG fronted/standalone)|2sg_ang|tl:pron:three_sets
            ka|pron|ikaw|you (ANG 2nd-pos enclitic)|2sg_ang_clitic|tl:pron:three_sets
            mo|pron|ikaw|your / by-you (NG enclitic)|2sg_ng|tl:pron:three_sets
            iyo|pron|ikaw|yours / to-you (SA oblique)|2sg_sa|tl:pron:three_sets
            siya|pron|siya|he / she (ANG pivot)|3sg_ang|tl:pron:three_sets
            niya|pron|siya|his/her / by-him·her (NG)|3sg_ng|tl:pron:three_sets
            kaniya|pron|siya|his/hers / to-him·her (SA)|3sg_sa|tl:pron:three_sets
            kanya|pron|siya|his/hers / to-him·her (SA)|3sg_sa|tl:pron:three_sets
            kami|pron|kami|we (ANG exclusive!)|1pl_excl_ang|tl:pron:three_sets
            namin|pron|kami|our / by-us (NG exclusive)|1pl_excl_ng|tl:pron:three_sets
            amin|pron|kami|ours / to-us (SA exclusive)|1pl_excl_sa|tl:pron:three_sets
            tayo|pron|tayo|we / let’s (ANG inclusive!)|1pl_incl_ang|tl:pron:three_sets
            natin|pron|tayo|our / by-us (NG inclusive)|1pl_incl_ng|tl:pron:three_sets
            atin|pron|tayo|ours / to-us (SA inclusive)|1pl_incl_sa|tl:pron:three_sets
            kayo|pron|kayo|you pl. / polite sg. (ANG)|2pl_ang|tl:pron:three_sets
            ninyo|pron|kayo|your / by-you pl.·polite (NG)|2pl_ng|tl:pron:three_sets
            nyo|pron|kayo|your / by-you (chat ninyo)|2pl_ng|tl:pron:three_sets
            inyo|pron|kayo|yours / to-you pl.·polite (SA)|2pl_sa|tl:pron:three_sets
            sila|pron|sila|they (ANG pivot)|3pl_ang|tl:pron:three_sets
            nila|pron|sila|their / by-them (NG)|3pl_ng|tl:pron:three_sets
            kanila|pron|sila|theirs / to-them (SA)|3pl_sa|tl:pron:three_sets
            kita|pron|kita|I → you (fused 1sg+2sg!)|1sg_to_2sg|tl:pron:three_sets
            ito|pron|ito|this (near me, ANG)|dem_prox|tl:det:ito_iyan_iyon
            nito|pron|ito|of this / by this (NG)|dem_prox_ng|tl:det:ito_iyan_iyon
            dito|adv|dito|here (near me, SA)|dem_prox_sa|tl:det:ito_iyan_iyon
            rito|adv|dito|here (after vowel)|dem_prox_sa|tl:det:ito_iyan_iyon
            iyan|pron|iyan|that (near you, ANG)|dem_med|tl:det:ito_iyan_iyon
            niyan|pron|iyan|of that (near you, NG)|dem_med_ng|tl:det:ito_iyan_iyon
            diyan|adv|diyan|there (near you, SA)|dem_med_sa|tl:det:ito_iyan_iyon
            iyon|pron|iyon|that over there (ANG)|dem_dist|tl:det:ito_iyan_iyon
            niyon|pron|iyon|of that over there (NG)|dem_dist_ng|tl:det:ito_iyan_iyon
            doon|adv|doon|over there (SA)|dem_dist_sa|tl:det:ito_iyan_iyon
            roon|adv|roon|over there (after vowel)|dem_dist_sa|tl:det:ito_iyan_iyon
            po|part|po|respect/politeness enclitic|polite_clitic|tl:clitic:po_ba
            ho|part|ho|casual-polite respect enclitic|polite_clitic|tl:clitic:po_ba
            opo|part|opo|yes (polite respect)|polite_yes|tl:clitic:po_ba
            ba|part|ba|yes/no question enclitic|q_clitic|tl:clitic:po_ba
            na|adv|na|already / now · linker|enclitic_or_linker|tl:clitic:aspect_attitude
            pa|adv|pa|still / yet / more|enclitic|tl:clitic:aspect_attitude
            lang|adv|lang|just / only (enclitic)|enclitic|tl:clitic:aspect_attitude
            lamang|adv|lamang|only / merely (formal)|enclitic|tl:clitic:aspect_attitude
            naman|part|naman|contrast / gentle turn / please|enclitic|tl:clitic:aspect_attitude
            daw|part|daw|reportedly / they say|evid_clitic|tl:clitic:aspect_attitude
            raw|part|daw|reportedly (after vowel)|evid_clitic|tl:clitic:aspect_attitude
            din|adv|din|also / too|enclitic|tl:clitic:aspect_attitude
            rin|adv|din|also / too (after vowel)|enclitic|tl:clitic:aspect_attitude
            pala|part|pala|oh! / turns out (mirative)|enclitic|tl:clitic:aspect_attitude
            sana|part|sana|hopefully / I wish|opt_clitic|tl:clitic:aspect_attitude
            muna|adv|muna|first / for now|enclitic|tl:clitic:aspect_attitude
            yata|part|yata|maybe / it seems|enclitic|tl:clitic:aspect_attitude
            kaya|part|kaya|perhaps / I wonder / so|enclitic|tl:clitic:aspect_attitude
            man|adv|man|even / too|enclitic|tl:clitic:aspect_attitude
            hindi|part_neg|hindi|not / no|neg|tl:neg:hindi_wala_huwag
            wala|verb|wala|there isn’t / don’t have|neg_exist|tl:neg:hindi_wala_huwag
            huwag|part_neg|huwag|don’t! (prohibitive)|prohib|tl:neg:hindi_wala_huwag
            may|verb|may|there is / have|exist|tl:pred:may_mayroon
            mayroon|verb|mayroon|there is / have (hosts clitics)|exist|tl:pred:may_mayroon
            gusto|aux|gusto|want / like|pseudo_v|tl:modal:pseudo_verbs
            ayaw|aux|ayaw|don’t want / dislike|pseudo_v|tl:modal:pseudo_verbs
            kailangan|aux|kailangan|need / must|pseudo_v|tl:modal:pseudo_verbs
            dapat|aux|dapat|should / ought to|pseudo_v|tl:modal:pseudo_verbs
            puwede|aux|puwede|can / allowed / possible|pseudo_v|tl:modal:pseudo_verbs
            pwede|aux|puwede|can / okay (chat)|pseudo_v|tl:modal:pseudo_verbs
            maaari|aux|maaari|may / can (formal)|pseudo_v|tl:modal:pseudo_verbs
            mga|det|mga|plural noun marker [mangá]|plural|tl:syntax:ay_plural_mga
            lahat|det|lahat|all / everyone|quant|tl:syntax:ay_plural_mga
            ay|part|ay|fronted-topic inversion linker|inversion|tl:syntax:ay_plural_mga
            mas|adv|mas|more / -er (comparative)|comp|tl:pos:adj
            ano|part|ano|what?|interrog|tl:q:interrogatives
            sino|pron|sino|who?|interrog|tl:q:interrogatives
            saan|adv|saan|where? (action/direction)|interrog|tl:q:interrogatives
            nasaan|adv|nasaan|where is [located]?|interrog|tl:q:interrogatives
            kailan|adv|kailan|when?|interrog|tl:q:interrogatives
            bakit|adv|bakit|why?|interrog|tl:q:interrogatives
            paano|adv|paano|how?|interrog|tl:q:interrogatives
            ilan|pron|ilan|how many?|interrog|tl:q:interrogatives
            magkano|adv|magkano|how much (price)?|interrog|tl:q:interrogatives
            at|conj|at|and|coord|tl:conj:nang_kung
            pero|conj|pero|but|coord|tl:conj:nang_kung
            ngunit|conj|ngunit|but / however (formal)|coord|tl:conj:nang_kung
            o|conj|o|or|coord|tl:conj:nang_kung
            dahil|conj_sub|dahil|because|cause|tl:conj:nang_kung
            kasi|conj_sub|kasi|because (conversational)|cause|tl:conj:nang_kung
            kung|conj_sub|kung|if / whether|cond|tl:conj:nang_kung
            kapag|conj_sub|kapag|when / whenever|temp|tl:conj:nang_kung
            nang|conj_sub|nang|when (past) · adverb linker|temp_adv|tl:conj:nang_kung
            noong|conj_sub|nang|when / back in (past)|temp|tl:conj:nang_kung
            pagkatapos|prep|pagkatapos|after (+ ng)|temp|tl:conj:nang_kung
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], shortGloss: $0[3], subpos: $0[4], cardId: $0[5])) }
    )

    static let encliticsSetTl: Set<String> = [
        "po", "ho", "ba", "na", "pa", "lang", "lamang", "naman", "daw", "raw",
        "din", "rin", "pala", "sana", "muna", "yata", "kaya", "man", "kasi",
        "ka", "ko", "mo"
    ]

    static let chatColloqTl: [String: ChatSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            musta|kumusta|intj|how are you? (chat)|tl:q:interrogatives|Clipped chat greeting ‘musta’ = ‘kumusta’.
            kumusta|kumusta|intj|how are you?|tl:q:interrogatives|Warm Filipino greeting (from Spanish ¿cómo está?).
            salamat|salamat|intj|thank you|tl:clitic:po_ba|Everyday Filipino ‘thank you’ (+ po for elders).
            oo|oo|part|yes|tl:clitic:po_ba|Everyday ‘yes’ (polite elder form: ‘opo’).
            grabe|grabe|intj|wow / intense / extreme!|tl:pos:adj|Expressive colloquial intensifier ‘grabe!’.
            charot|charot|intj|just kidding! (slang)|tl:clitic:aspect_attitude|Playful Filipino chat tag ‘charot’ (‘just kidding!’).
            char|charot|intj|jk! (clipped charot)|tl:clitic:aspect_attitude|Clipped ‘charot’ (‘just kidding!’).
            tara|tara|intj|come on, let’s go!|tl:clitic:aspect_attitude|Upbeat Filipino invitation ‘tara!’ (‘let’s go!’).
            sige|sige|intj|okay / go ahead / sure|tl:clitic:aspect_attitude|Everyday green-light ‘sige’ (‘okay / go ahead’).
            meron|mayroon|verb|there is / have (spoken)|tl:pred:may_mayroon|Spoken & chat ‘meron’ = ‘mayroon’.
            di|hindi|part_neg|not / no (clipped hindi)|tl:neg:hindi_wala_huwag|Spoken & chat ‘di’ = ‘hindi’ (‘di ba?’ = right?).
            teka|hintay|intj|wait a sec! (hintay ka)|tl:clitic:aspect_attitude|Fused ‘hintay ka’ (‘wait a moment!’).
            lodi|idolo|noun|idol / legend (binaliktad)|tl:pos:noun|Syllable-reversed slang ‘lodi’ ← ‘idol’.
            petmalu|malupit|adj|awesome / fierce (slang)|tl:pos:adj|Syllable-reversed slang ‘petmalu’ ← ‘malupit’.
            anyare|nangyari|intj|what happened?! (chat)|tl:q:interrogatives|Fused ‘ano ang nangyari?’ (‘what happened?!’).
            chika|chika|noun|chat / gossip / news|tl:pos:noun|Colloquial catch-up talk / news (‘chika’).
            """
        ).map { ($0[0], ChatSpec(stdLemma: $0[1], pos: $0[2], shortGloss: $0[3], cardId: $0[4], note: $0[5])) }
    )

    static let syncopatedTl: [String: SyncopatedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            buksan|bukas|-an|loc|tl:voice:an_lf
            binuksan|bukas|-in-…-an|loc_pfv|tl:voice:an_lf
            binubuksan|bukas|-in-+CV-…-an|loc_ipfv|tl:voice:an_lf
            bubuksan|bukas|CV-…-an|loc_cont|tl:voice:an_lf
            bigyan|bigay|-an|loc|tl:voice:an_lf
            binigyan|bigay|-in-…-an|loc_pfv|tl:voice:an_lf
            binibigyan|bigay|-in-+CV-…-an|loc_ipfv|tl:voice:an_lf
            bibigyan|bigay|CV-…-an|loc_cont|tl:voice:an_lf
            binigay|bigay|-in-|pat_pfv|tl:voice:in_pf
            dalhin|dala|-hin|pat|tl:voice:in_pf
            dinala|dala|-in-|pat_pfv|tl:voice:in_pf
            dinadala|dala|-in-+CV-|pat_ipfv|tl:voice:in_pf
            dadalhin|dala|CV-…-hin|pat_cont|tl:voice:in_pf
            kunin|kuha|-nin|pat|tl:voice:in_pf
            kinuha|kuha|-in-|pat_pfv|tl:voice:in_pf
            kinukuha|kuha|-in-+CV-|pat_ipfv|tl:voice:in_pf
            kukunin|kuha|CV-…-nin|pat_cont|tl:voice:in_pf
            gawin|gawa|-in|pat|tl:voice:in_pf
            ginawa|gawa|-in-|pat_pfv|tl:voice:in_pf
            ginagawa|gawa|-in-+CV-|pat_ipfv|tl:voice:in_pf
            gagawin|gawa|CV-…-in|pat_cont|tl:voice:in_pf
            """
        ).map { ($0[0], SyncopatedSpec(root: $0[1], affix: $0[2], focusTag: $0[3], cardId: $0[4])) }
    )

    static let coreRootsTl: Set<String> = [
        "kain", "inom", "basa", "sulat", "luto", "bili", "bigay", "tulong", "bukas", "punta",
        "dating", "gising", "tulog", "kita", "gawa", "kuha", "dala", "tawag", "usap", "kausap",
        "hintay", "tanong", "sagot", "alis", "ayos", "alala", "ingat", "salita", "aral", "turo",
        "lagay", "tira", "yari", "ganda", "buti", "sarap", "bait", "tamis", "lamig", "init",
        "saya", "bago", "mahal", "mura", "laki", "liit", "bilis", "dali", "hirap"
    ]

    static let posFallbackCardsTl: [String: String] = [
        "prep": "tl:marker:sa_kay", "pron": "tl:pron:three_sets", "part_neg": "tl:neg:hindi_wala_huwag",
        "part": "tl:clitic:aspect_attitude", "aux": "tl:modal:pseudo_verbs", "det": "tl:syntax:ay_plural_mga",
        "conj": "tl:conj:nang_kung", "conj_sub": "tl:conj:nang_kung", "adj": "tl:pos:adj",
        "adv": "tl:pos:adv_num", "num": "tl:pos:adv_num", "intj": "tl:clitic:po_ba",
        "verb": "tl:voice:um", "propn": "tl:pos:noun", "noun": "tl:pos:noun"
    ]

    private static let trueNgRootsTl: Set<String> = [
        "tulong", "dating", "gising", "tanong", "saging", "bilang", "gulang", "tapang",
        "kinang", "kulang", "utang", "parang", "lamang", "lang", "hanggang", "tungkol",
        "mangingisda", "pulong", "payong", "salubong", "bulong", "kulong"
    ]
    private static let skipIRoots: Set<String> = ["kaw", "to", "yan", "yon", "ba", "sa", "lan"]
    private static let protectedManaWords: Set<String> = [
        "manila", "maynila", "manok", "mata", "mahal", "mali", "mana", "nanay", "nayon",
        "ngayon", "namin", "natin", "niya", "nila", "nito"
    ]
    private static let maVerbRoots: Set<String> = ["tulog", "kita", "kinig", "ligo", "kuha", "gawa", "tapos"]
    private static let nonCvNounsTl: Set<String> = [
        "babae", "lalaki", "totoo", "bibig", "nanay", "tatay", "mamaya", "lolo", "lola", "tito", "tita"
    ]
    private static let caseMarkersTl: Set<String> = ["ang", "si", "sina", "ng", "ni", "nina", "sa", "kay", "kina"]
    private static let politeMarkersTl: Set<String> = ["po", "ho", "opo"]

    private static let prefixRulesTl: [PrefixRule] = V2GrammarPackHelper.parseTableRows(
        """
        pinakama|adj|superlative (‘most ~’)|super|tl:pos:adj
        pinaka|adj|superlative (‘most ~’)|super|tl:pos:adj
        napaka|adj|intensive (‘so very ~!’)|intens|tl:pos:adj
        nakapag|verb|abilitative AF completed|completed|tl:voice:ma_na
        makapag|verb|abilitative AF inf/will|infinitive|tl:voice:ma_na
        naka|verb|abilitative/stative completed|completed|tl:voice:ma_na
        maka|verb|abilitative AF inf/will|infinitive|tl:voice:ma_na
        nag-|verb|actor focus completed|completed|tl:voice:mag_nag
        mag-|verb|actor focus infinitive|infinitive|tl:voice:mag_nag
        nag|verb|actor focus|completed|tl:voice:mag_nag
        mag|verb|actor focus|infinitive|tl:voice:mag_nag
        pag|noun|verbal noun / gerund|gerund|tl:adj:ma_pag
        na|verb|potentive/stative started|completed|tl:voice:ma_na
        ma||ma- stative adj / verb|infinitive|tl:adj:ma_pag
        """
    ).map { PrefixRule(prefix: $0[0], pos: $0[1], gloss: $0[2], aspect: $0[3], cardId: $0[4]) }

    private static let suffixRulesTl: [(String, String, String)] = [
        ("hin", "patient", "tl:voice:in_pf"),
        ("han", "locative", "tl:voice:an_lf"),
        ("in", "patient", "tl:voice:in_pf"),
        ("an", "locative", "tl:voice:an_lf")
    ]

    static func normTl(_ s: String) -> String {
        s.trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
    }

    static func foldTl(_ s: String) -> String {
        let t = normTl(s).lowercased()
        if t == "ñ" { return "ñ" }
        return V2GrammarPackHelper.collapseWhitespace(V2GrammarPackHelper.stripNonSpacingMarks(t))
    }

    private static func rootVariantsTl(_ cand: String, hasRoot: (String) -> Bool) -> String? {
        guard cand.count >= 3 else { return nil }
        if hasRoot(cand) { return cand }
        if let idxU = cand.lastIndex(of: "u"), idxU > cand.startIndex {
            let vO = String(cand[..<idxU]) + "o" + String(cand[cand.index(after: idxU)...])
            if hasRoot(vO) { return vO }
        }
        if cand.hasPrefix("r") {
            let vD0 = "d" + String(cand.dropFirst())
            if hasRoot(vD0) { return vD0 }
        }
        if cand.hasSuffix("r") {
            let vDe = String(cand.dropLast()) + "d"
            if hasRoot(vDe) { return vDe }
        }
        return nil
    }

    private static func splitOnsetTl(_ s: String) -> (String, String) {
        let chars = Array(s)
        for cl in clustersTl {
            if s.hasPrefix(cl) && chars.count > cl.count && vowelsTl.contains(chars[cl.count]) {
                return (cl, String(chars.dropFirst(cl.count)))
            }
        }
        if chars.count > 1 && !vowelsTl.contains(chars[0]) && vowelsTl.contains(chars[1]) {
            return (String(chars[0]), String(chars.dropFirst()))
        }
        return ("", s)
    }

    private static func stripCvRedupTl(_ s: String, hasRoot: (String) -> Bool) -> (String, String)? {
        let chars = Array(s)
        guard chars.count >= 4 else { return nil }
        if vowelsTl.contains(chars[0]) && chars[0] == chars[1] {
            if let r = rootVariantsTl(String(chars.dropFirst()), hasRoot: hasRoot) {
                return (String(chars[0]), r)
            }
        }
        if chars.count >= 5 && !vowelsTl.contains(chars[0]) && vowelsTl.contains(chars[1]) {
            let cv = String(chars[0..<2])
            let after = String(chars.dropFirst(2))
            let (aOn, aVr) = splitOnsetTl(after)
            if let aOn0 = aOn.first, let aVr0 = aVr.first,
                aOn0 == chars[0] || (chars[0] == "d" && aOn0 == "r"),
                aVr0 == chars[1]
            {
                let probe = (chars[0] == "d" && aOn0 == "r") ? ("d" + String(after.dropFirst())) : after
                if let r = rootVariantsTl(probe, hasRoot: hasRoot) {
                    return (cv, r)
                }
            }
        }
        return nil
    }

    static func analyzeTagalogMorphology(
        _ norm: String,
        hasRoot: (String) -> Bool,
        allowLinker: Bool = true
    ) -> MorphResult? {
        guard norm.count >= 3 && closedTl[norm] == nil else { return nil }
        if allowLinker && norm.hasSuffix("ng") && norm.count >= 5 {
            let d2 = String(norm.dropLast(2))
            let d1 = String(norm.dropLast())
            if closedTl[d2] == nil && !hasRoot(d2) && !hasRoot(d1),
                let direct = analyzeTagalogMorphology(norm, hasRoot: hasRoot, allowLinker: false)
            {
                return direct
            }
        }

        let (w, linkerMorph, linkerCards) = peelLinkerTl(norm, hasRoot: hasRoot, allowLinker: allowLinker)
        if !linkerMorph.isEmpty && (closedTl[w] != nil || hasRoot(w)) {
            return resolveLinkedHostTl(w, hasRoot: hasRoot, linkerMorph: linkerMorph, linkerCards: linkerCards)
        }

        if let s = syncopatedTl[w] {
            return MorphResult(
                root: s.root, pos: "verb", subpos: s.focusTag,
                morphemes: [
                    MorphemePiece(form: s.affix, gloss: s.focusTag, role: "affix"),
                    MorphemePiece(form: s.root, gloss: s.root, role: "root")
                ] + linkerMorph,
                cards: [s.cardId] + linkerCards, features: ["focus_aspect": s.focusTag]
            )
        }

        return peelConveyanceITl(w, hasRoot: hasRoot, linkerMorph: linkerMorph, linkerCards: linkerCards)
            ?? peelInfixesTl(w, hasRoot: hasRoot, linkerMorph: linkerMorph, linkerCards: linkerCards)
            ?? peelPrefixesTl(w, hasRoot: hasRoot, linkerMorph: linkerMorph, linkerCards: linkerCards)
            ?? peelSuffixesAndCvTl(w, hasRoot: hasRoot, linkerMorph: linkerMorph, linkerCards: linkerCards)
    }

    private static func peelLinkerTl(
        _ norm: String, hasRoot: (String) -> Bool, allowLinker: Bool
    ) -> (String, [MorphemePiece], [String]) {
        guard allowLinker && norm.hasSuffix("ng") && norm.count >= 4 && !trueNgRootsTl.contains(norm) else {
            return (norm, [], [])
        }
        let chars = Array(norm)
        if vowelsTl.contains(chars[chars.count - 3]) {
            let candV = String(norm.dropLast(2))
            if closedTl[candV] != nil || hasRoot(candV)
                || analyzeTagalogMorphology(candV, hasRoot: hasRoot, allowLinker: false) != nil
            {
                return (
                    candV,
                    [MorphemePiece(form: "-ng", gloss: "linker (pang-angkop)", role: "clitic")],
                    ["tl:syntax:linker"]
                )
            }
        }
        if !hasRoot(norm) {
            let candN = String(norm.dropLast())
            if closedTl[candN] != nil || hasRoot(candN) {
                return (
                    candN,
                    [MorphemePiece(form: "-g", gloss: "linker after -n", role: "clitic")],
                    ["tl:syntax:linker"]
                )
            }
        }
        return (norm, [], [])
    }

    private static func resolveLinkedHostTl(
        _ w: String, hasRoot: (String) -> Bool, linkerMorph: [MorphemePiece], linkerCards: [String]
    ) -> MorphResult {
        if let cl = closedTl[w] {
            return MorphResult(
                root: cl.lemma, pos: cl.pos, subpos: "\(cl.subpos)+linker",
                morphemes: [MorphemePiece(form: w, gloss: cl.shortGloss, role: cl.pos)] + linkerMorph,
                cards: [cl.cardId] + linkerCards, features: ["linker": "ng"]
            )
        }
        if let inner = analyzeTagalogMorphology(w, hasRoot: hasRoot) {
            let mergedCards = inner.cards + linkerCards.filter { !inner.cards.contains($0) }
            var mergedFeats = inner.features
            mergedFeats["linker"] = "ng"
            return MorphResult(
                root: inner.root, pos: inner.pos, subpos: inner.subpos,
                morphemes: inner.morphemes + linkerMorph, cards: mergedCards, features: mergedFeats
            )
        }
        return MorphResult(
            root: w, pos: "", subpos: "linked",
            morphemes: [MorphemePiece(form: w, gloss: w, role: "root")] + linkerMorph,
            cards: linkerCards, features: ["linker": "ng"]
        )
    }

    private static func peelConveyanceITl(
        _ w: String, hasRoot: (String) -> Bool, linkerMorph: [MorphemePiece], linkerCards: [String]
    ) -> MorphResult? {
        guard w.hasPrefix("i") && w.count >= 5 else { return nil }
        let restI = String(w.dropFirst())
        let (onsetI, vrestI) = splitOnsetTl(restI)
        if !onsetI.isEmpty && vrestI.hasPrefix("in") && vrestI.count >= 4 {
            let afterIn = onsetI + String(vrestI.dropFirst(2))
            if let (cv, rt) = stripCvRedupTl(afterIn, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: "i-", gloss: "conveyance/benefactive focus", role: "prefix"),
                        MorphemePiece(form: "-in-", gloss: "started", role: "infix"),
                        MorphemePiece(form: "\(cv)-", gloss: "CV-redup (ongoing)", role: "redup"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "bf_ongoing", morphemes: m,
                    cards: ["tl:voice:i_bf"] + linkerCards,
                    features: ["focus": "benefactive_theme", "aspect": "ongoing"]
                )
            }
            if let rt = rootVariantsTl(afterIn, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: "i-", gloss: "conveyance/benefactive focus", role: "prefix"),
                        MorphemePiece(form: "-in-", gloss: "completed", role: "infix"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "bf_completed", morphemes: m,
                    cards: ["tl:voice:i_bf"] + linkerCards,
                    features: ["focus": "benefactive_theme", "aspect": "completed"]
                )
            }
        }
        if w.hasPrefix("ini") && w.count >= 6 {
            let afterIni = String(w.dropFirst(3))
            if let (cv, rt) = stripCvRedupTl(afterIni, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: "ini-", gloss: "i- + ni-", role: "prefix"),
                        MorphemePiece(form: "\(cv)-", gloss: "CV-redup", role: "redup"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "bf_ongoing", morphemes: m,
                    cards: ["tl:voice:i_bf"] + linkerCards,
                    features: ["focus": "benefactive_theme", "aspect": "ongoing"]
                )
            }
            if let rt = rootVariantsTl(afterIni, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: "ini-", gloss: "i- + ni- (completed)", role: "prefix"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "bf_completed", morphemes: m,
                    cards: ["tl:voice:i_bf"] + linkerCards,
                    features: ["focus": "benefactive_theme", "aspect": "completed"]
                )
            }
        }
        if let (cv, rt) = stripCvRedupTl(restI, hasRoot: hasRoot) {
            let m =
                [
                    MorphemePiece(form: "i-", gloss: "conveyance/benefactive", role: "prefix"),
                    MorphemePiece(form: "\(cv)-", gloss: "CV-redup (will)", role: "redup"),
                    MorphemePiece(form: rt, gloss: rt, role: "root")
                ] + linkerMorph
            return MorphResult(
                root: rt, pos: "verb", subpos: "bf_contemplated", morphemes: m,
                cards: ["tl:voice:i_bf"] + linkerCards,
                features: ["focus": "benefactive_theme", "aspect": "contemplated"]
            )
        }
        if !restI.isEmpty && !hasRoot(w), let rt = rootVariantsTl(restI, hasRoot: hasRoot), !skipIRoots.contains(rt) {
            let m =
                [
                    MorphemePiece(form: "i-", gloss: "conveyance/benefactive", role: "prefix"),
                    MorphemePiece(form: rt, gloss: rt, role: "root")
                ] + linkerMorph
            return MorphResult(
                root: rt, pos: "verb", subpos: "bf_infinitive", morphemes: m,
                cards: ["tl:voice:i_bf"] + linkerCards,
                features: ["focus": "benefactive_theme", "aspect": "infinitive"]
            )
        }
        return nil
    }

    private static func peelInfixesTl(
        _ w: String, hasRoot: (String) -> Bool, linkerMorph: [MorphemePiece], linkerCards: [String]
    ) -> MorphResult? {
        let (onset, vrest) = splitOnsetTl(w)
        let vChars = Array(vrest)
        if !onset.isEmpty && (vrest.hasPrefix("um") || vrest.hasPrefix("in")) && vChars.count >= 4
            && vowelsTl.contains(vChars[2])
        {
            let inf = String(vChars[0..<2])
            let rejoined = onset + String(vChars.dropFirst(2))
            if let hit = peelConsonantInfixTl(
                onset, inf: inf, rejoined: rejoined, hasRoot: hasRoot,
                linkerMorph: linkerMorph, linkerCards: linkerCards
            ) {
                return hit
            }
        }
        return peelVowelAndNiInfixTl(w, hasRoot: hasRoot, linkerMorph: linkerMorph, linkerCards: linkerCards)
    }

    private static func peelConsonantInfixTl(
        _ onset: String, inf: String, rejoined: String, hasRoot: (String) -> Bool,
        linkerMorph: [MorphemePiece], linkerCards: [String]
    ) -> MorphResult? {
        if inf == "um" {
            if let (cv, rt) = stripCvRedupTl(rejoined, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: onset, gloss: "root onset", role: "onset"),
                        MorphemePiece(form: "-um-", gloss: "actor-focus infix", role: "infix"),
                        MorphemePiece(form: "\(cv)-", gloss: "CV-redup (ongoing)", role: "redup"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "af_ongoing", morphemes: m,
                    cards: ["tl:voice:um"] + linkerCards,
                    features: ["focus": "actor", "aspect": "ongoing", "infix": "-um-", "redup": "CV"]
                )
            }
            if let rt = rootVariantsTl(rejoined, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: onset, gloss: "root onset", role: "onset"),
                        MorphemePiece(form: "-um-", gloss: "actor-focus infix", role: "infix"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "af_completed", morphemes: m,
                    cards: ["tl:voice:um"] + linkerCards,
                    features: ["focus": "actor", "aspect": "completed", "infix": "-um-"]
                )
            }
            return nil
        }

        var anTrials: [(String, String)] = [(rejoined, "")]
        if rejoined.hasSuffix("han") && rejoined.count >= 6 {
            anTrials.insert((String(rejoined.dropLast(3)), "-han"), at: 0)
        }
        if rejoined.hasSuffix("an") && rejoined.count >= 5 {
            anTrials.insert((String(rejoined.dropLast(2)), "-an"), at: 0)
        }
        for (coreS, anSuf) in anTrials where !coreS.isEmpty {
            let vcid = anSuf.isEmpty ? "tl:voice:in_pf" : "tl:voice:an_lf"
            let foc = anSuf.isEmpty ? "patient" : "locative"
            let anM =
                anSuf.isEmpty ? [] : [MorphemePiece(form: anSuf, gloss: "locative/recipient focus", role: "suffix")]
            if let (cv, rt) = stripCvRedupTl(coreS, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: onset, gloss: "root onset", role: "onset"),
                        MorphemePiece(form: "-in-", gloss: "\(foc)-focus infix", role: "infix"),
                        MorphemePiece(form: "\(cv)-", gloss: "CV-redup (ongoing)", role: "redup"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + anM + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "\(String(foc.prefix(3)))_ongoing", morphemes: m,
                    cards: [vcid] + linkerCards,
                    features: ["focus": foc, "aspect": "ongoing", "infix": "-in-", "redup": "CV"]
                )
            }
            if let rt = rootVariantsTl(coreS, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: onset, gloss: "root onset", role: "onset"),
                        MorphemePiece(form: "-in-", gloss: "\(foc)-focus infix", role: "infix"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + anM + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "\(String(foc.prefix(3)))_completed", morphemes: m,
                    cards: [vcid] + linkerCards,
                    features: ["focus": foc, "aspect": "completed", "infix": "-in-"]
                )
            }
        }
        return nil
    }

    private static func peelVowelAndNiInfixTl(
        _ w: String, hasRoot: (String) -> Bool, linkerMorph: [MorphemePiece], linkerCards: [String]
    ) -> MorphResult? {
        let chars = Array(w)
        if w.hasPrefix("um") && chars.count >= 5 && vowelsTl.contains(chars[2]) {
            let restU = String(chars.dropFirst(2))
            if let (cv, rt) = stripCvRedupTl(restU, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: "um-", gloss: "actor focus", role: "prefix"),
                        MorphemePiece(form: "\(cv)-", gloss: "CV-redup", role: "redup"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "af_ongoing", morphemes: m,
                    cards: ["tl:voice:um"] + linkerCards, features: ["focus": "actor", "aspect": "ongoing"]
                )
            }
            if let rt = rootVariantsTl(restU, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: "um-", gloss: "actor focus", role: "prefix"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "af_completed", morphemes: m,
                    cards: ["tl:voice:um"] + linkerCards, features: ["focus": "actor", "aspect": "completed"]
                )
            }
        }
        if let hit = peelNiMetathesisTl(
            w, chars: chars, hasRoot: hasRoot, linkerMorph: linkerMorph, linkerCards: linkerCards
        ) {
            return hit
        }
        if w.hasPrefix("in") && chars.count >= 5 && vowelsTl.contains(chars[2]) && !hasRoot(w) {
            let restIn = String(chars.dropFirst(2))
            if let (cv, rt) = stripCvRedupTl(restIn, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: "in-", gloss: "patient focus", role: "prefix"),
                        MorphemePiece(form: "\(cv)-", gloss: "CV-redup", role: "redup"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "pf_ongoing", morphemes: m,
                    cards: ["tl:voice:in_pf"] + linkerCards, features: ["focus": "patient", "aspect": "ongoing"]
                )
            }
            if let rt = rootVariantsTl(restIn, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: "in-", gloss: "patient focus", role: "prefix"),
                        MorphemePiece(form: rt, gloss: rt, role: "root")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "pf_completed", morphemes: m,
                    cards: ["tl:voice:in_pf"] + linkerCards, features: ["focus": "patient", "aspect": "completed"]
                )
            }
        }
        return nil
    }

    private static func peelNiMetathesisTl(
        _ w: String, chars: [Character], hasRoot: (String) -> Bool,
        linkerMorph: [MorphemePiece], linkerCards: [String]
    ) -> MorphResult? {
        guard w.hasPrefix("ni") && chars.count >= 5 && niMetathesisChars.contains(chars[2]) else { return nil }
        let restNi = String(chars.dropFirst(2))
        let hasAn = restNi.hasSuffix("an") && !hasRoot(restNi)
        let coreNi = hasAn ? String(restNi.dropLast(2)) : restNi
        let vcid = hasAn ? "tl:voice:an_lf" : "tl:voice:in_pf"
        let foc = hasAn ? "locative" : "patient"
        let anM = hasAn ? [MorphemePiece(form: "-an", gloss: "locative focus", role: "suffix")] : []
        if let (cv, rt) = stripCvRedupTl(coreNi, hasRoot: hasRoot) {
            let m =
                [
                    MorphemePiece(form: "ni-", gloss: "-in- metathesis", role: "prefix"),
                    MorphemePiece(form: "\(cv)-", gloss: "CV-redup", role: "redup"),
                    MorphemePiece(form: rt, gloss: rt, role: "root")
                ] + anM + linkerMorph
            return MorphResult(
                root: rt, pos: "verb", subpos: "pf_ongoing", morphemes: m,
                cards: [vcid] + linkerCards, features: ["focus": foc, "aspect": "ongoing"]
            )
        }
        if let rt = rootVariantsTl(coreNi, hasRoot: hasRoot) {
            let m =
                [
                    MorphemePiece(form: "ni-", gloss: "-in- metathesis", role: "prefix"),
                    MorphemePiece(form: rt, gloss: rt, role: "root")
                ] + anM + linkerMorph
            return MorphResult(
                root: rt, pos: "verb", subpos: "pf_completed", morphemes: m,
                cards: [vcid] + linkerCards, features: ["focus": foc, "aspect": "completed"]
            )
        }
        return nil
    }

    private static let prefixAlwaysStripTl: Set<String> = [
        "nag", "mag", "nag-", "mag-", "naka", "maka", "na", "ma", "pinaka", "pinakama", "napaka"
    ]

    private static func peelPrefixesTl(
        _ w: String, hasRoot: (String) -> Bool, linkerMorph: [MorphemePiece], linkerCards: [String]
    ) -> MorphResult? {
        guard w != "pagkain" else { return nil }
        for rule in prefixRulesTl where w.hasPrefix(rule.prefix) && w.count > rule.prefix.count + 2 {
            if let hit = matchPrefixRuleTl(
                w, rule: rule, hasRoot: hasRoot, linkerMorph: linkerMorph, linkerCards: linkerCards
            ) {
                return hit
            }
        }
        return nil
    }

    private static func matchPrefixRuleTl(
        _ w: String, rule: PrefixRule, hasRoot: (String) -> Bool,
        linkerMorph: [MorphemePiece], linkerCards: [String]
    ) -> MorphResult? {
        let pref = rule.prefix
        var body = String(w.dropFirst(pref.count))
        while body.hasPrefix("-") { body.removeFirst() }
        let cleanPref = pref.hasSuffix("-") ? String(pref.dropLast()) : pref
        if let (cv, rt) = stripCvRedupTl(body, hasRoot: hasRoot) {
            return buildPrefixCvResultTl(
                rule: rule, cleanPref: cleanPref, cv: cv, rt: rt,
                linkerMorph: linkerMorph, linkerCards: linkerCards
            )
        }
        guard !hasRoot(w) || prefixAlwaysStripTl.contains(pref) else { return nil }
        if (pref == "ma" || pref == "na") && protectedManaWords.contains(w) { return nil }
        guard let rt = rootVariantsTl(body, hasRoot: hasRoot) else { return nil }
        let posOut = pref == "ma" ? (maVerbRoots.contains(rt) ? "verb" : "adj") : rule.pos
        let cidOut = pref == "ma" ? (posOut == "verb" ? "tl:voice:ma_na" : "tl:adj:ma_pag") : rule.cardId
        let m =
            [
                MorphemePiece(form: "\(cleanPref)-", gloss: rule.gloss, role: "prefix"),
                MorphemePiece(form: rt, gloss: rt, role: "root")
            ] + linkerMorph
        return MorphResult(
            root: rt, pos: posOut, subpos: "\(cleanPref)_\(rule.aspect)", morphemes: m,
            cards: [cidOut] + linkerCards, features: ["prefix": cleanPref, "aspect": rule.aspect]
        )
    }

    private static func buildPrefixCvResultTl(
        rule: PrefixRule, cleanPref: String, cv: String, rt: String,
        linkerMorph: [MorphemePiece], linkerCards: [String]
    ) -> MorphResult {
        let pref = rule.prefix
        let realAsp = pref.hasPrefix("n") ? "ongoing" : (pref.hasPrefix("m") ? "contemplated" : rule.aspect)
        let posOut = rule.pos.isEmpty ? ((pref == "ma" || pref == "na") ? "verb" : "adj") : rule.pos
        let cidOut = (pref == "ma" && posOut == "verb") ? "tl:voice:ma_na" : rule.cardId
        let m =
            [
                MorphemePiece(form: "\(cleanPref)-", gloss: rule.gloss, role: "prefix"),
                MorphemePiece(form: "\(cv)-", gloss: "CV-redup (\(realAsp))", role: "redup"),
                MorphemePiece(form: rt, gloss: rt, role: "root")
            ] + linkerMorph
        return MorphResult(
            root: rt, pos: posOut, subpos: "\(cleanPref)_\(realAsp)", morphemes: m,
            cards: [cidOut] + linkerCards,
            features: ["prefix": cleanPref, "aspect": realAsp, "redup": "CV"]
        )
    }

    private static func peelSuffixesAndCvTl(
        _ w: String, hasRoot: (String) -> Bool, linkerMorph: [MorphemePiece], linkerCards: [String]
    ) -> MorphResult? {
        for (suf, foc, vcid) in suffixRulesTl {
            guard w.hasSuffix(suf) && w.count >= suf.count + 3 else { continue }
            let stem = String(w.dropLast(suf.count))
            if let (cv, rt) = stripCvRedupTl(stem, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: "\(cv)-", gloss: "CV-redup (will)", role: "redup"),
                        MorphemePiece(form: rt, gloss: rt, role: "root"),
                        MorphemePiece(form: "-\(suf)", gloss: "\(foc) focus", role: "suffix")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "\(String(foc.prefix(3)))_contemplated", morphemes: m,
                    cards: [vcid] + linkerCards,
                    features: ["focus": foc, "aspect": "contemplated", "redup": "CV"]
                )
            }
            if !hasRoot(w), let rt = rootVariantsTl(stem, hasRoot: hasRoot) {
                let m =
                    [
                        MorphemePiece(form: rt, gloss: rt, role: "root"),
                        MorphemePiece(form: "-\(suf)", gloss: "\(foc) focus", role: "suffix")
                    ] + linkerMorph
                return MorphResult(
                    root: rt, pos: "verb", subpos: "\(String(foc.prefix(3)))_infinitive", morphemes: m,
                    cards: [vcid] + linkerCards, features: ["focus": foc, "aspect": "infinitive"]
                )
            }
        }
        if !nonCvNounsTl.contains(w), let (cv, rt) = stripCvRedupTl(w, hasRoot: hasRoot) {
            let m =
                [
                    MorphemePiece(form: "\(cv)-", gloss: "CV-redup (contemplated ‘will’)", role: "redup"),
                    MorphemePiece(form: rt, gloss: rt, role: "root")
                ] + linkerMorph
            return MorphResult(
                root: rt, pos: "verb", subpos: "af_contemplated", morphemes: m,
                cards: ["tl:voice:um"] + linkerCards,
                features: ["focus": "actor", "aspect": "contemplated", "redup": "CV"]
            )
        }
        return nil
    }

    static func detectConstructionsTl(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        let norms = wToks.map { foldTl($0.raw) }
        for (i, t) in wToks.enumerated() {
            let p = t.primary
            let feats = p?.features ?? [:]
            let sn = norms[i]
            let lem = p?.lemma ?? ""
            if let inf = feats["infix"], inf == "-um-" || inf == "-in-" {
                let foc = feats["focus"] ?? ""
                let asp = feats["aspect"] ?? ""
                out.append(
                    ClauseBracket(
                        type: "infix_verb", shortLabel: inf,
                        label: "Root-internal infix \(inf) (\(t.raw) ← \(lem))", surface: t.raw,
                        explanation:
                            "Infix \(inf) slots after the opening consonant of root ‘\(lem)’ (\(foc) focus, \(asp))."
                    )
                )
            }
            if feats["redup"] == "CV" {
                let asp = feats["aspect"] ?? "imperfective/contemplated"
                out.append(
                    ClauseBracket(
                        type: "cv_reduplication", shortLabel: "CV-redup",
                        label: "CV-reduplication aspect (\(t.raw) ← \(lem))", surface: t.raw,
                        explanation: "First-syllable CV-reduplication marks \(asp) aspect on ‘\(lem)’."
                    )
                )
            }
            if feats["linker"] != nil && i + 1 < wToks.count {
                let nxtRaw = wToks[i + 1].raw
                out.append(
                    ClauseBracket(
                        type: "linker_phrase", shortLabel: "-ng/na",
                        label: "Pang-angkop linker phrase (\(t.raw) \(nxtRaw))", surface: "\(t.raw) \(nxtRaw)",
                        explanation: "Tagalog links modifiers, numbers, and clauses to nouns via -ng / -g / na."
                    )
                )
            }
            if caseMarkersTl.contains(sn) && i + 1 < wToks.count, let cl = closedTl[sn] {
                let roleKind = V2GrammarPackHelper.beforeFirst("_", in: cl.subpos)
                let nxtRaw = wToks[i + 1].raw
                out.append(
                    ClauseBracket(
                        type: "case_marker_\(roleKind)", shortLabel: sn,
                        label: "Tagalog role marker ‘\(sn)’ (\(t.raw) \(nxtRaw))", surface: "\(t.raw) \(nxtRaw)",
                        explanation: "Marker ‘\(sn)’ introduces ‘\(nxtRaw)’ (\(cl.shortGloss))."
                    )
                )
            }
            if politeMarkersTl.contains(sn) {
                out.append(
                    ClauseBracket(
                        type: "politeness_po", shortLabel: sn,
                        label: "Second-position Filipino respect marker ‘\(sn)’", surface: t.raw,
                        explanation: "Signals courteous respect toward elders, parents, teachers, or strangers."
                    )
                )
            }
        }
        if wToks.count >= 3 {
            var clRun: [String] = []
            var j = 1
            while j < wToks.count && encliticsSetTl.contains(norms[j]) {
                clRun.append(wToks[j].raw)
                j += 1
            }
            if clRun.count >= 2 {
                let joined = clRun.joined(separator: " ")
                out.append(
                    ClauseBracket(
                        type: "second_position_enclitic_cluster", shortLabel: "2nd-pos clitics",
                        label: "Wackernagel second-position enclitic cluster (\(joined))",
                        surface: "\(wToks[0].raw) \(joined)",
                        explanation:
                            "Tagalog stacks monosyllabic pronouns, po, ba, and aspect/attitude particles"
                            + " immediately after the first word."
                    )
                )
            }
        }
        return out
    }
}
