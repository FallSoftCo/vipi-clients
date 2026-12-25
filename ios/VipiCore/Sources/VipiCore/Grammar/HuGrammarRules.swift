import Foundation

/// Static Hungarian (`hu`) 3-way vowel harmony, 18 cases (incl. `-val/-vel` assimilation),
/// coverbs, definite/indefinite conjugation, UniMorph feature decoders, and construction detectors.
enum HuGrammarRules {
    struct CaseRule: Sendable {
        let suffix: String
        let code: String
        let gloss: String
        let cardId: String
    }

    struct PossRule: Sendable {
        let suffix: String
        let gloss: String
        let cardId: String
    }

    struct VerbEndingRule: Sendable {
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

    struct AssimHit: Sendable {
        let stem: String
        let surfSuf: String
        let gloss: String
        let cardId: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexHu = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÁÉÍÓÖŐÚÜŰáéíóöőúüű]++(?:-[A-Za-zÁÉÍÓÖŐÚÜŰáéíóöőúüű]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”‘’«»—–…]++$"#)

    static let huBackV: Set<Character> = Set("aáoóuú")
    static let huFrontUnroundV: Set<Character> = Set("eéií")
    static let huFrontRoundV: Set<Character> = Set("öőüű")
    static let huVowels: Set<Character> = huBackV.union(huFrontUnroundV).union(huFrontRoundV)
    private static let huShortenEnd: [Character: Character] = ["á": "a", "é": "e"]
    private static let huLengthenV: [Character: Character] = ["a": "á", "e": "é", "i": "í", "u": "ú", "o": "ó"]
    private static let huBackIMonosyllables: Set<String> = [
        "híd", "víz", "cél", "nyíl", "íj", "sí", "zsír", "kín", "díj", "férfi", "fiú"
    ]
    private static let harmonyInvariantSufs: Set<String> = ["ig", "kor", "ként", "ért"]

    static let huCoverbs: [String] = [
        "vissza", "össze", "hozzá", "körül", "külön", "tovább", "szét",
        "meg", "fel", "föl", "oda", "ide", "bele", "neki", "hátra", "előre", "újra",
        "el", "ki", "be", "le", "át", "rá"
    ]
    static let huCoverbSet: Set<String> = Set(huCoverbs)

    private static let huDigraphAssim: [(String, String)] = [
        ("ssz", "sz"), ("ggy", "gy"), ("nny", "ny"), ("tty", "ty"),
        ("ccs", "cs"), ("zzs", "zs"), ("ddz", "dz")
    ]
    private static let assimEnds: [(String, String, String)] = [
        ("al", "val", "with / by"), ("el", "vel", "with / by"),
        ("á", "vá", "turning into"), ("é", "vé", "turning into")
    ]
    private static let datPossProns: Set<String> = ["nekem", "neked", "neki"]
    private static let vanForms: Set<String> = ["van", "vannak", "nincs", "nincsenek"]

    static let huCaseSufs: [CaseRule] = V2GrammarPackHelper.parseTableRows(
        """
        ban|ine|in / inside|hu:c:ine_ill_ela
        ben|ine|in / inside|hu:c:ine_ill_ela
        ból|ela|out of / from|hu:c:ine_ill_ela
        ből|ela|out of / from|hu:c:ine_ill_ela
        ba|ill|into|hu:c:ine_ill_ela
        be|ill|into|hu:c:ine_ill_ela
        ról|del|off / about|hu:c:sup_sub_del
        ről|del|off / about|hu:c:sup_sub_del
        ra|sub|onto / for|hu:c:sup_sub_del
        re|sub|onto / for|hu:c:sup_sub_del
        on|sup|on / in (HU)|hu:c:sup_sub_del
        en|sup|on / in (HU)|hu:c:sup_sub_del
        ön|sup|on / in (HU)|hu:c:sup_sub_del
        nál|ade|at / by / than|hu:c:ade_all_abl
        nél|ade|at / by / than|hu:c:ade_all_abl
        hoz|all|to (proximity)|hu:c:ade_all_abl
        hez|all|to (proximity)|hu:c:ade_all_abl
        höz|all|to (proximity)|hu:c:ade_all_abl
        tól|abl|from|hu:c:ade_all_abl
        től|abl|from|hu:c:ade_all_abl
        nak|dat|to / for / ’s|hu:c:dat_gen
        nek|dat|to / for / ’s|hu:c:dat_gen
        val|ins|with / by|hu:c:ins_tra
        vel|ins|with / by|hu:c:ins_tra
        vá|tra|turning into|hu:c:ins_tra
        vé|tra|turning into|hu:c:ins_tra
        ként|for|as / in role of|hu:c:ter_cau_ess_for
        ért|cau|for (cause/goal)|hu:c:ter_cau_ess_for
        kor|tem|at [time]|hu:c:ter_cau_ess_for
        ig|ter|until / up to|hu:c:ter_cau_ess_for
        ul|ess|in [language] / as|hu:c:ter_cau_ess_for
        ül|ess|in [language] / as|hu:c:ter_cau_ess_for
        ot|acc|direct obj.|hu:c:nom_acc
        et|acc|direct obj.|hu:c:nom_acc
        öt|acc|direct obj.|hu:c:nom_acc
        at|acc|direct obj.|hu:c:nom_acc
        t|acc|direct obj.|hu:c:nom_acc
        n|sup|on|hu:c:sup_sub_del
        """
    ).map { CaseRule(suffix: $0[0], code: $0[1], gloss: $0[2], cardId: $0[3]) }

    static let huPossPlSufs: [PossRule] = V2GrammarPackHelper.parseTableRows(
        """
        jaink|our ~s|hu:s:poss_pl
        jeink|our ~s|hu:s:poss_pl
        jaitok|your (pl.) ~s|hu:s:poss_pl
        jeitek|your (pl.) ~s|hu:s:poss_pl
        aink|our ~s|hu:s:poss_pl
        eink|our ~s|hu:s:poss_pl
        aitok|your (pl.) ~s|hu:s:poss_pl
        eitek|your (pl.) ~s|hu:s:poss_pl
        jaim|my ~s|hu:s:poss_pl
        jeim|my ~s|hu:s:poss_pl
        jaid|your ~s|hu:s:poss_pl
        jeid|your ~s|hu:s:poss_pl
        jaik|their ~s|hu:s:poss_pl
        jeik|their ~s|hu:s:poss_pl
        aim|my ~s|hu:s:poss_pl
        eim|my ~s|hu:s:poss_pl
        aid|your ~s|hu:s:poss_pl
        eid|your ~s|hu:s:poss_pl
        aik|their ~s|hu:s:poss_pl
        eik|their ~s|hu:s:poss_pl
        jai|his/her ~s|hu:s:poss_pl
        jei|his/her ~s|hu:s:poss_pl
        ai|his/her ~s|hu:s:poss_pl
        ei|his/her ~s|hu:s:poss_pl
        otok|your (pl.)|hu:s:poss_pl
        etek|your (pl.)|hu:s:poss_pl
        ötök|your (pl.)|hu:s:poss_pl
        atok|your (pl.)|hu:s:poss_pl
        tok|your (pl.)|hu:s:poss_pl
        tek|your (pl.)|hu:s:poss_pl
        tök|your (pl.)|hu:s:poss_pl
        unk|our|hu:s:poss_pl
        ünk|our|hu:s:poss_pl
        nk|our|hu:s:poss_pl
        juk|their|hu:s:poss_pl
        jük|their|hu:s:poss_pl
        uk|their|hu:s:poss_pl
        ük|their|hu:s:poss_pl
        om|my|hu:s:poss_pl
        em|my|hu:s:poss_pl
        öm|my|hu:s:poss_pl
        am|my|hu:s:poss_pl
        m|my|hu:s:poss_pl
        od|your|hu:s:poss_pl
        ed|your|hu:s:poss_pl
        öd|your|hu:s:poss_pl
        ad|your|hu:s:poss_pl
        d|your|hu:s:poss_pl
        ja|his/her/its|hu:s:poss_pl
        je|his/her/its|hu:s:poss_pl
        ok|plural|hu:s:poss_pl
        ek|plural|hu:s:poss_pl
        ök|plural|hu:s:poss_pl
        ak|plural|hu:s:poss_pl
        k|plural|hu:s:poss_pl
        a|his/her/its|hu:s:poss_pl
        e|his/her/its|hu:s:poss_pl
        """
    ).map { PossRule(suffix: $0[0], gloss: $0[1], cardId: $0[2]) }

    static let huVerbEndings: [VerbEndingRule] = V2GrammarPackHelper.parseTableRows(
        """
        lak|1sg→2 (I…you)|hu:v:indef_vs_def|per=1,num=sg,conj=2obj,tense=pres
        lek|1sg→2 (I…you)|hu:v:indef_vs_def|per=1,num=sg,conj=2obj,tense=pres
        nék|1sg cond. (would)|hu:v:cond_imp_pot|per=1,num=sg,mood=cond
        hatok|can (1sg)|hu:v:cond_imp_pot|per=1,num=sg,mood=pot
        hetek|can (1sg)|hu:v:cond_imp_pot|per=1,num=sg,mood=pot
        hat|can / may (3sg)|hu:v:cond_imp_pot|per=3,num=sg,mood=pot
        het|can / may (3sg)|hu:v:cond_imp_pot|per=3,num=sg,mood=pot
        tam|1sg past|hu:v:past_fut|per=1,num=sg,tense=past
        tem|1sg past|hu:v:past_fut|per=1,num=sg,tense=past
        tad|2sg def. past|hu:v:past_fut|per=2,num=sg,tense=past,conj=def
        ted|2sg def. past|hu:v:past_fut|per=2,num=sg,tense=past,conj=def
        tál|2sg indef. past|hu:v:past_fut|per=2,num=sg,tense=past,conj=indef
        tél|2sg indef. past|hu:v:past_fut|per=2,num=sg,tense=past,conj=indef
        tunk|1pl indef. past|hu:v:past_fut|per=1,num=pl,tense=past,conj=indef
        tünk|1pl indef. past|hu:v:past_fut|per=1,num=pl,tense=past,conj=indef
        tuk|1pl def. past|hu:v:past_fut|per=1,num=pl,tense=past,conj=def
        tük|1pl def. past|hu:v:past_fut|per=1,num=pl,tense=past,conj=def
        tak|3pl indef. past|hu:v:past_fut|per=3,num=pl,tense=past,conj=indef
        tek|3pl indef. past|hu:v:past_fut|per=3,num=pl,tense=past,conj=indef
        ták|3pl def. past|hu:v:past_fut|per=3,num=pl,tense=past,conj=def
        ték|3pl def. past|hu:v:past_fut|per=3,num=pl,tense=past,conj=def
        ott|3sg past|hu:v:past_fut|per=3,num=sg,tense=past
        ett|3sg past|hu:v:past_fut|per=3,num=sg,tense=past
        ött|3sg past|hu:v:past_fut|per=3,num=sg,tense=past
        om|1sg def. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=def
        em|1sg def. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=def
        öm|1sg def. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=def
        ok|1sg indef. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=indef
        ek|1sg indef. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=indef
        ök|1sg indef. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=indef
        od|2sg def. pres.|hu:v:indef_vs_def|per=2,num=sg,tense=pres,conj=def
        ed|2sg def. pres.|hu:v:indef_vs_def|per=2,num=sg,tense=pres,conj=def
        öd|2sg def. pres.|hu:v:indef_vs_def|per=2,num=sg,tense=pres,conj=def
        ja|3sg def. pres.|hu:v:indef_vs_def|per=3,num=sg,tense=pres,conj=def
        i|3sg def. pres.|hu:v:indef_vs_def|per=3,num=sg,tense=pres,conj=def
        unk|1pl indef. pres.|hu:v:indef_vs_def|per=1,num=pl,tense=pres,conj=indef
        ünk|1pl indef. pres.|hu:v:indef_vs_def|per=1,num=pl,tense=pres,conj=indef
        juk|1pl def. pres.|hu:v:indef_vs_def|per=1,num=pl,tense=pres,conj=def
        jük|1pl def. pres.|hu:v:indef_vs_def|per=1,num=pl,tense=pres,conj=def
        nak|3pl indef. pres.|hu:v:indef_vs_def|per=3,num=pl,tense=pres,conj=indef
        nek|3pl indef. pres.|hu:v:indef_vs_def|per=3,num=pl,tense=pres,conj=indef
        ni|infinitive|hu:v:inf_van|form=inf
        """
    ).map {
        VerbEndingRule(
            suffix: $0[0], gloss: $0[1], cardId: $0[2], features: V2GrammarPackHelper.parseFeatMap($0[3])
        )
    }

    static let closedHu: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            a|det|a|the|hu:pos:det_pron
            az|det|az|the / that|hu:pos:det_pron
            egy|det|egy|a / one|hu:pos:det_pron
            ez|pron|ez|this|hu:pos:det_pron
            ezt|pron|ez|this (acc.)|hu:c:nom_acc
            azt|pron|az|that (acc.)|hu:c:nom_acc
            ebben|pron|ez|in this|hu:pos:det_pron
            abban|pron|az|in that|hu:pos:det_pron
            ezzel|pron|ez|with this|hu:c:ins_tra
            azzal|pron|az|with that|hu:c:ins_tra
            van|verb|van|is / exists / has|hu:v:inf_van
            vagyok|verb|van|I am|hu:v:inf_van
            vagy|verb|van|you are / or|hu:v:inf_van
            vagyunk|verb|van|we are|hu:v:inf_van
            vagytok|verb|van|you (pl.) are|hu:v:inf_van
            vannak|verb|van|they are / exist|hu:v:inf_van
            volt|verb|van|was|hu:v:past_fut
            voltam|verb|van|I was|hu:v:past_fut
            lesz|verb|lesz|will be|hu:v:past_fut
            nincs|verb|nincs|is not / has no|hu:v:inf_van
            nincsenek|verb|nincs|are not / have no|hu:v:inf_van
            kell|verb|kell|must / is needed|hu:v:inf_van
            fog|aux|fog|will (fut. aux)|hu:v:past_fut
            fogok|aux|fog|I will|hu:v:past_fut
            nem|part|nem|not / no|hu:v:coverb
            ne|part|ne|don’t! (prohibitive)|hu:v:cond_imp_pot
            sem|part|sem|neither / not even|hu:pos:conj_adv
            se|part|se|neither / nor|hu:pos:conj_adv
            is|part|is|also / too / even|hu:pos:conj_adv
            és|conj|és|and|hu:pos:conj_adv
            de|conj|de|but / how…!|hu:pos:conj_adv
            hanem|conj|hanem|but rather|hu:pos:conj_adv
            mert|conj_sub|mert|because|hu:pos:conj_adv
            hogy|conj_sub|hogy|that / how|hu:pos:conj_adv
            ha|conj_sub|ha|if|hu:pos:conj_adv
            amikor|conj_sub|amikor|when|hu:pos:conj_adv
            mint|conj_sub|mint|than / like / as|hu:pos:conj_adv
            után|prep|után|after (postp.)|hu:pos:postp
            előtt|prep|előtt|in front of / before|hu:pos:postp
            mellett|prep|mellett|next to|hu:pos:postp
            mögött|prep|mögött|behind|hu:pos:postp
            alatt|prep|alatt|under / during|hu:pos:postp
            fölött|prep|fölött|above|hu:pos:postp
            között|prep|között|between / among|hu:pos:postp
            nélkül|prep|nélkül|without|hu:pos:postp
            szerint|prep|szerint|according to|hu:pos:postp
            miatt|prep|miatt|because of|hu:pos:postp
            helyett|prep|helyett|instead of|hu:pos:postp
            felé|prep|felé|toward|hu:pos:postp
            én|pron|én|I|hu:pos:det_pron
            engem|pron|én|me (acc.)|hu:c:nom_acc
            nekem|pron|én|to me / I (have)|hu:c:dat_gen
            velem|pron|én|with me|hu:c:ins_tra
            rám|pron|én|onto/for me|hu:c:sup_sub_del
            te|pron|te|you (sg.)|hu:pos:det_pron
            téged|pron|te|you (acc.)|hu:c:nom_acc
            neked|pron|te|to you / you (have)|hu:c:dat_gen
            veled|pron|te|with you|hu:c:ins_tra
            ő|pron|ő|he / she|hu:pos:det_pron
            őt|pron|ő|him / her (acc.)|hu:c:nom_acc
            neki|pron|ő|to him/her|hu:c:dat_gen
            mi|pron|mi|we / what|hu:pos:det_pron
            ti|pron|ti|you (pl.)|hu:pos:det_pron
            ők|pron|ő|they|hu:pos:det_pron
            ön|pron|ön|you (formal 3sg)|hu:pos:det_pron
            aki|pron|aki|who (rel.)|hu:pos:det_pron
            ami|pron|ami|which / that (rel.)|hu:pos:det_pron
            majd|adv|majd|soon / will (fut.)|hu:v:past_fut
            most|adv|most|now|hu:pos:conj_adv
            már|adv|már|already|hu:pos:conj_adv
            még|adv|még|still / yet|hu:pos:conj_adv
            nagyon|adv|nagyon|very / very much|hu:pos:conj_adv
            itt|adv|itt|here|hu:pos:conj_adv
            ott|adv|ott|there|hu:pos:conj_adv
            holnap|adv|holnap|tomorrow|hu:pos:conj_adv
            tegnap|adv|tegnap|yesterday|hu:pos:conj_adv
            ma|adv|ma|today|hu:pos:conj_adv
            mindig|adv|mindig|always|hu:pos:conj_adv
            aztán|adv|aztán|then / afterwards|hu:pos:conj_adv
            szia|intj|szia|hi! / bye! (1p)|hu:pos:conj_adv
            sziasztok|intj|sziasztok|hi! / bye! (group)|hu:pos:conj_adv
            köszi|intj|köszi|thanks! (casual)|hu:pos:conj_adv
            oké|intj|oké|okay!|hu:pos:conj_adv
            persze|adv|persze|of course!|hu:pos:conj_adv
            amúgy|adv|amúgy|by the way / anyway|hu:pos:conj_adv
            hát|intj|hát|well… / why!|hu:pos:conj_adv
            na|intj|na|well then! / hey!|hu:pos:conj_adv
            tök|adv|tök|totally / super (slang)|hu:pos:adj_num
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], shortGloss: $0[3], cardId: $0[4])) }
    )

    private static let caseTagMap: [(String, String, String)] = V2GrammarPackHelper.parseTableRows(
        """
        IN+ESS|ine|hu:c:ine_ill_ela
        INE|ine|hu:c:ine_ill_ela
        IN+ALL|ill|hu:c:ine_ill_ela
        ILL|ill|hu:c:ine_ill_ela
        IN+ABL|ela|hu:c:ine_ill_ela
        ELA|ela|hu:c:ine_ill_ela
        ON+ESS|sup|hu:c:sup_sub_del
        SUP|sup|hu:c:sup_sub_del
        ON+ALL|sub|hu:c:sup_sub_del
        SUB|sub|hu:c:sup_sub_del
        ON+ABL|del|hu:c:sup_sub_del
        DEL|del|hu:c:sup_sub_del
        AT+ESS|ade|hu:c:ade_all_abl
        ADE|ade|hu:c:ade_all_abl
        AT+ALL|all|hu:c:ade_all_abl
        ALL|all|hu:c:ade_all_abl
        AT+ABL|abl|hu:c:ade_all_abl
        ABL|abl|hu:c:ade_all_abl
        DAT|dat|hu:c:dat_gen
        INS|ins|hu:c:ins_tra
        INST|ins|hu:c:ins_tra
        TRANS|tra|hu:c:ins_tra
        TRA|tra|hu:c:ins_tra
        TERM|ter|hu:c:ter_cau_ess_for
        TER|ter|hu:c:ter_cau_ess_for
        PRP|cau|hu:c:ter_cau_ess_for
        CAU|cau|hu:c:ter_cau_ess_for
        FRML|for|hu:c:ter_cau_ess_for
        ESS|ess|hu:c:ter_cau_ess_for
        ACC|acc|hu:c:nom_acc
        NOM|nom|hu:c:nom_acc
        """
    ).map { ($0[0], $0[1], $0[2]) }

    static func foldHu(_ s: String) -> String {
        s.precomposedStringWithCanonicalMapping
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
    }

    static func harmonyHu(_ stem: String) -> String {
        let part = V2GrammarPackHelper.afterLast("-", in: stem)
        if huBackIMonosyllables.contains(part) { return "back" }
        let vs = part.filter { huVowels.contains($0) }
        guard let lastV = vs.last else { return "front_unround" }
        if vs.contains(where: { huBackV.contains($0) }) {
            return huFrontRoundV.contains(lastV) ? "front_round" : "back"
        }
        for c in vs.reversed() {
            if huFrontRoundV.contains(c) { return "front_round" }
            if huFrontUnroundV.contains(c) { return "front_unround" }
        }
        return "front_unround"
    }

    static func vowelHarmonyOkHu(_ stem: String, suf: String) -> Bool {
        if harmonyInvariantSufs.contains(suf) { return true }
        let hasB = suf.contains { huBackV.contains($0) }
        let hasFr = suf.contains { huFrontRoundV.contains($0) }
        let hasFu = suf.contains { huFrontUnroundV.contains($0) }
        if !(hasB || hasFr || hasFu) { return true }
        switch harmonyHu(stem) {
        case "back": return hasB || (!hasB && !hasFr && stem.count >= 6)
        case "front_round": return !hasB
        default: return !hasB && !hasFr
        }
    }

    static func stemVariantsHu(_ stem: String) -> [String] {
        var cands = [stem]
        var seen: Set<String> = [stem]
        func push(_ s: String) {
            if seen.insert(s).inserted { cands.append(s) }
        }
        if let last = stem.last, let shortCh = huShortenEnd[last] {
            push(String(stem.dropLast()) + String(shortCh))
        }
        let chars = Array(stem)
        if chars.count >= 3 {
            for idx in stride(from: chars.count - 1, through: 0, by: -1) {
                if let lv = huLengthenV[chars[idx]] {
                    var copy = chars
                    copy[idx] = lv
                    push(String(copy))
                    break
                }
            }
        }
        return cands
    }

    static func peelAssimilatedValVaHu(_ norm: String) -> AssimHit? {
        for (endV, baseSuf, gloss) in assimEnds {
            guard norm.hasSuffix(endV), norm.count >= endV.count + 3 else { continue }
            let body = String(norm.dropLast(endV.count))
            for (dbl, sgl) in huDigraphAssim {
                if body.hasSuffix(dbl) && body.count > dbl.count + 1 {
                    let st = String(body.dropLast(dbl.count)) + sgl
                    if vowelHarmonyOkHu(st, suf: baseSuf) {
                        return AssimHit(
                            stem: st, surfSuf: String(body.suffix(sgl.count)) + endV,
                            gloss: gloss, cardId: "hu:c:ins_tra"
                        )
                    }
                }
            }
            let bChars = Array(body)
            if bChars.count >= 3 && bChars[bChars.count - 1] == bChars[bChars.count - 2]
                && !huVowels.contains(bChars[bChars.count - 1])
            {
                let st = String(bChars.dropLast())
                if vowelHarmonyOkHu(st, suf: baseSuf) {
                    return AssimHit(
                        stem: st, surfSuf: String(bChars[bChars.count - 1]) + endV,
                        gloss: gloss, cardId: "hu:c:ins_tra"
                    )
                }
            }
        }
        return nil
    }

    static func humanHuFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        for (tag, code, cid) in caseTagMap where parts.contains(tag) {
            f["case"] = code
            cards.append(cid)
            break
        }
        applyVerbAndPossFeats(parts: parts, f: &f, cards: &cards)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [f["case"] ?? "", f["conj"] ?? "", f["mood"] ?? "", f["tense"] ?? "", perNum]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyVerbAndPossFeats(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains(where: { $0.hasPrefix("PSS") }) {
            f["poss"] = "yes"
            cards.append("hu:s:poss_pl")
        }
        if parts.contains("DEF") {
            f["conj"] = "def"
            cards.append("hu:v:indef_vs_def")
        } else if parts.contains("INDF") {
            f["conj"] = "indef"
            cards.append("hu:v:indef_vs_def")
        }
        if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("hu:v:cond_imp_pot")
        } else if parts.contains("IMP") || parts.contains("SBJV") {
            f["mood"] = "imp/subj"
            cards.append("hu:v:cond_imp_pot")
        } else if parts.contains("POT") {
            f["mood"] = "pot"
            cards.append("hu:v:cond_imp_pot")
        }
        if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("hu:v:past_fut")
        } else if parts.contains("PRS") && parts.contains("V") {
            f["tense"] = "pres"
            if !cards.contains("hu:v:indef_vs_def") { cards.append("hu:v:indef_vs_def") }
        } else if parts.contains("NFIN") {
            f["form"] = "inf"
            cards.append("hu:v:inf_van")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") {
            f["num"] = "sg"
        } else if parts.contains("PL") {
            f["num"] = "pl"
            if parts.contains("N") && !cards.contains("hu:s:poss_pl") { cards.append("hu:s:poss_pl") }
        }
    }

    static func detectConstructions(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (i, t) in wToks.enumerated() {
            guard let p = t.primary else { continue }
            let fn = foldHu(t.raw)
            if p.pos == "verb" && i + 1 < wToks.count && huCoverbSet.contains(foldHu(wToks[i + 1].raw)) {
                let cvRaw = wToks[i + 1].raw
                out.append(
                    ClauseBracket(
                        type: "separable_coverb",
                        shortLabel: "… + \(foldHu(cvRaw))",
                        label: "Inverted separable coverb (igekötő after focused/negated verb)",
                        surface: "\(t.raw) \(cvRaw)",
                        explanation:
                            "Focus or negation ahead of \(t.raw) kicks coverb \(cvRaw)- behind the finite verb."
                    )
                )
            }
            if p.features["conj"] == "2obj" || (p.pos == "verb" && (fn.hasSuffix("lak") || fn.hasSuffix("lek"))) {
                out.append(
                    ClauseBracket(
                        type: "second_person_object_lak",
                        shortLabel: "-lak/-lek",
                        label: "1sg → 2nd-person object conjugation (-lak/-lek)",
                        surface: t.raw,
                        explanation:
                            "Dedicated Hungarian verb ending encoding both 'I' (subject) and 'you' (direct object)"
                            + " in one suffix."
                    )
                )
            } else if p.features["conj"] == "def" {
                out.append(
                    ClauseBracket(
                        type: "definite_conjugation",
                        shortLabel: "tárgyas",
                        label: "Definite object conjugation (határozott ragozás)",
                        surface: t.raw,
                        explanation:
                            "Triggered by a specific direct object (a/az, proper name, 3rd-person pronoun,"
                            + " or hogy-clause)."
                    )
                )
            }
            let lo = max(0, i - 1)
            let hi = min(wToks.count, i + 3)
            if (p.features["case"] == "dat" || datPossProns.contains(fn))
                && wToks[lo..<hi].contains(where: { vanForms.contains(foldHu($0.raw)) })
            {
                out.append(
                    ClauseBracket(
                        type: "dative_possession",
                        shortLabel: "-nak + van",
                        label: "Hungarian possession (dative + van/nincs + possessed noun)",
                        surface: t.raw,
                        explanation:
                            "Hungarian expresses 'to have' with a dative possessor + van/nincs + possessive suffix"
                            + " on the item."
                    )
                )
            }
        }
        return out
    }
}
