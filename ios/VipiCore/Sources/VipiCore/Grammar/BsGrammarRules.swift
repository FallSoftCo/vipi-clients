import Foundation

/// Static Bosnian (`bs`) 7-case rules, 6-slot enclitic chain, ijekavian + preserved 'h' +
/// Orientalisms, Future I truncation, construction detectors, and UniMorph feature decoders.
enum BsGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    struct FallbackRule: Sendable {
        let suffix: String
        let features: [String: String]
        let label: String
    }

    static let tokenRegexBs = try! NSRegularExpression(
        pattern:
            #"[A-Za-zČĆĐŠŽčćđšž]++(?:-[A-Za-zČĆĐŠŽčćđšž]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zČĆĐŠŽčćđšž]"#)

    static let futCliticsBs: Set<String> = ["ću", "ćeš", "će", "ćemo", "ćete"]

    static let modalsBs: Set<String> = [
        "htjeti", "moći", "morati", "trebati", "željeti", "voljeti", "smjeti", "početi", "prestati",
        "hoću", "hoćeš", "hoće", "hoćemo", "hoćete", "neću", "nećeš", "neće",
        "mogu", "možeš", "može", "možemo", "možete", "moram", "moraš", "mora", "moramo", "morate", "moraju",
        "želim", "želiš", "želi", "želimo", "želite", "žele", "trebam", "trebaš", "treba"
    ]

    static let distinctWordsBs: Set<String> = [
        "kahva", "kahvu", "kahve", "kahvom", "kahvi", "lahko", "lahak", "lahka", "mehko",
        "mahala", "mahali", "mahalu", "mahale", "merhaba", "ćejf", "ćejfu", "ćejfa",
        "komšija", "komšije", "komšiju", "komšiji", "baš", "jaran", "jarane", "jarana",
        "hajde", "ba", "bolan", "bona", "čaršija", "čaršiji", "čaršiju", "sahat",
        "sedmica", "sedmice", "sedmicu", "hiljada", "tačno", "općina", "voz", "vozom",
        "vozdra", "sevdah", "rahatlokum", "burek", "ćevapi", "avlija", "pendžer", "šta"
    ]

    static let ijeWordsBs: Set<String> = [
        "mlijeko", "mlijeka", "vrijeme", "vremena", "vremenu", "dijete", "djeteta", "djeca",
        "lijep", "lijepa", "lijepo", "lijepi", "lijepu", "lijepog", "lijepoj",
        "uvijek", "bijel", "bijela", "bijelo", "rijeka", "rijeci", "svijet", "svijeta",
        "riječ", "riječi", "gdje", "čovjek", "čovjeka", "pjesma", "mjesto", "mjestu",
        "htjeti", "vidjeti", "željeti", "voljeti", "razumjeti", "živjeti", "vjerovati",
        "djevojka", "dječak", "nedjelja", "ponedjeljak", "srijeda", "ljeto", "vjetar",
        "ovdje", "negdje", "nigdje", "poslije", "prije", "vijest", "vijesti"
    ]

    private static let prepObjPos: Set<String> = ["noun", "pron", "adj", "propn"]
    private static let caseCodes = ["NOM", "GEN", "DAT", "ACC", "VOC", "LOC", "ESS", "INS"]

    static let cliticSlotsBs: [String: (slot: Int, desc: String)] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            li|1|Q particle
            sam|2|aux 1sg
            si|2|aux 2sg
            smo|2|aux 1pl
            ste|2|aux 2pl
            su|2|aux 3pl
            ću|2|fut 1sg
            ćeš|2|fut 2sg
            će|2|fut 3sg/pl
            ćemo|2|fut 1pl
            ćete|2|fut 2pl
            bih|2|cond 1sg
            bi|2|cond 2/3
            bismo|2|cond 1pl
            biste|2|cond 2pl
            mi|3|dat 1sg
            ti|3|dat 2sg
            mu|3|dat 3m/n
            joj|3|dat 3f
            nam|3|dat 1pl
            vam|3|dat 2pl
            im|3|dat 3pl
            me|4|acc 1sg
            te|4|acc 2sg
            ga|4|acc 3m/n
            ju|4|acc 3f
            nas|4|acc 1pl
            vas|4|acc 2pl
            ih|4|acc 3pl
            se|5|refl
            je|6|aux 3sg / acc 3f
            """
        ).map { ($0[0], (Int($0[1]) ?? 0, $0[2])) }
    )

    static let prepCasesBs: [String: (gov: String, gloss: String)] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            u|loc (place) / acc (motion)|in / into
            na|loc (place) / acc (motion)|on / to / at
            iz|gen|from / out of
            od|gen|from / since / than
            do|gen|to / until
            bez|gen|without
            kod|gen|at (someone’s)
            zbog|gen|because of
            između|gen|between
            poslije|gen|after
            prije|gen|before
            oko|gen|around
            blizu|gen|near
            k|dat|toward
            ka|dat|toward
            prema|dat|toward
            za|acc (for) / ins (behind)|for / behind
            kroz|acc|through
            o|loc|about
            po|loc / acc|along / by
            pri|loc|at / near
            s|ins (with) / gen (off)|with
            sa|ins (with) / gen (off)|with
            pod|ins / acc|under
            nad|ins / acc|above
            pred|ins / acc|before
            """
        ).map { ($0[0], ($0[1], $0[2])) }
    )

    static let closedExactBs: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            sam|aux|biti|am / past aux|tense=pres,per=1,num=sg|bs:clitic:cluster,bs:tense:PRS
            si|aux|biti|are (2sg)|tense=pres,per=2,num=sg|bs:clitic:cluster,bs:tense:PRS
            je|aux|biti|is / aux 3sg|tense=pres,per=3,num=sg|bs:clitic:cluster,bs:tense:PRS
            smo|aux|biti|are (1pl)|tense=pres,per=1,num=pl|bs:clitic:cluster,bs:tense:PRS
            ste|aux|biti|are (2pl/Vi)|tense=pres,per=2,num=pl|bs:clitic:cluster,bs:tense:PRS
            su|aux|biti|are (3pl)|tense=pres,per=3,num=pl|bs:clitic:cluster,bs:tense:PRS
            jesam|aux|biti|am (stressed)|tense=pres,per=1,num=sg|bs:tense:PRS
            jesi|aux|biti|are (stressed 2sg)|tense=pres,per=2,num=sg|bs:tense:PRS
            jest|aux|biti|is (stressed)|tense=pres,per=3,num=sg|bs:tense:PRS
            jeste|aux|biti|are (stressed 2pl)|tense=pres,per=2,num=pl|bs:tense:PRS
            nisam|aux|biti|am not|tense=pres,per=1,num=sg,polarity=neg|bs:neg:core
            nisi|aux|biti|are not (2sg)|tense=pres,per=2,num=sg,polarity=neg|bs:neg:core
            nije|aux|biti|is not|tense=pres,per=3,num=sg,polarity=neg|bs:neg:core
            nismo|aux|biti|are not (1pl)|tense=pres,per=1,num=pl,polarity=neg|bs:neg:core
            niste|aux|biti|are not (2pl)|tense=pres,per=2,num=pl,polarity=neg|bs:neg:core
            nisu|aux|biti|are not (3pl)|tense=pres,per=3,num=pl,polarity=neg|bs:neg:core
            biti|aux|biti|to be|form=inf|bs:form:NFIN
            bio|aux|biti|was (m.)|tense=past,gen=m,num=sg|bs:tense:PST
            bila|aux|biti|was (f.)|tense=past,gen=f,num=sg|bs:tense:PST
            bilo|aux|biti|was (n.)|tense=past,gen=n,num=sg|bs:tense:PST
            bili|aux|biti|were (m.pl.)|tense=past,num=pl|bs:tense:PST
            budeš|aux|biti|be (2sg fut II)|tense=pres,per=2,num=sg|bs:tense:FUT
            bude|aux|biti|be (3sg fut II)|tense=pres,per=3,num=sg|bs:tense:FUT
            bih|aux|biti|would (1sg)|mood=cond,per=1,num=sg|bs:mood:COND,bs:clitic:cluster
            bi|aux|biti|would (2/3)|mood=cond|bs:mood:COND,bs:clitic:cluster
            bismo|aux|biti|would (1pl)|mood=cond,per=1,num=pl|bs:mood:COND,bs:clitic:cluster
            biste|aux|biti|would (2pl/Vi)|mood=cond,per=2,num=pl|bs:mood:COND,bs:clitic:cluster
            ću|aux|htjeti|will (1sg)|tense=fut,per=1,num=sg|bs:tense:FUT,bs:clitic:cluster
            ćeš|aux|htjeti|will (2sg)|tense=fut,per=2,num=sg|bs:tense:FUT,bs:clitic:cluster
            će|aux|htjeti|will (3sg/pl)|tense=fut,per=3|bs:tense:FUT,bs:clitic:cluster
            ćemo|aux|htjeti|will (1pl)|tense=fut,per=1,num=pl|bs:tense:FUT,bs:clitic:cluster
            ćete|aux|htjeti|will (2pl)|tense=fut,per=2,num=pl|bs:tense:FUT,bs:clitic:cluster
            neću|aux|htjeti|won’t / don’t want|tense=fut,per=1,num=sg,polarity=neg|bs:neg:core,bs:tense:FUT
            neće|aux|htjeti|won’t (3)|tense=fut,per=3,polarity=neg|bs:neg:core,bs:tense:FUT
            hoću|aux|htjeti|want / will (1sg)|tense=pres,per=1,num=sg|bs:tense:PRS
            hoćeš|aux|htjeti|want (2sg)|tense=pres,per=2,num=sg|bs:tense:PRS
            hoće|aux|htjeti|want (3sg)|tense=pres,per=3,num=sg|bs:tense:PRS
            se|pron|sebe|self / each other|case=acc,refl=yes|bs:clitic:cluster,bs:pron:core
            ja|pron|ja|I|case=nom,per=1,num=sg|bs:pron:core,bs:case:NOM
            ti|pron|ti|you (sg.) / to you|per=2,num=sg|bs:pron:core
            on|pron|on|he|case=nom,per=3,num=sg,gen=m|bs:pron:core,bs:case:NOM
            ona|pron|on|she|case=nom,per=3,num=sg,gen=f|bs:pron:core,bs:case:NOM
            ono|pron|on|it|case=nom,per=3,num=sg,gen=n|bs:pron:core,bs:case:NOM
            mi|pron|mi|we / to me|per=1|bs:clitic:cluster,bs:pron:core
            vi|pron|vi|you (pl./polite Vi)|case=nom,per=2,num=pl|bs:pron:core,bs:case:NOM
            oni|pron|on|they (m.)|case=nom,per=3,num=pl|bs:pron:core,bs:case:NOM
            me|pron|ja|me (acc.)|case=acc,per=1,num=sg|bs:clitic:cluster,bs:case:ACC
            mene|pron|ja|me (gen./acc.)|case=gen,per=1,num=sg|bs:pron:core,bs:case:GEN
            meni|pron|ja|to me (dat.)|case=dat,per=1,num=sg|bs:pron:core,bs:case:DAT
            te|pron|ti|you (acc.)|case=acc,per=2,num=sg|bs:clitic:cluster,bs:case:ACC
            tebe|pron|ti|you (gen./acc.)|case=gen,per=2,num=sg|bs:pron:core,bs:case:GEN
            tebi|pron|ti|to you (dat.)|case=dat,per=2,num=sg|bs:pron:core,bs:case:DAT
            ga|pron|on|him / it (acc.)|case=acc,per=3,num=sg|bs:clitic:cluster,bs:case:ACC
            mu|pron|on|to him / it (dat.)|case=dat,per=3,num=sg|bs:clitic:cluster,bs:case:DAT
            ju|pron|on|her (acc. before je)|case=acc,per=3,num=sg,gen=f|bs:clitic:cluster,bs:case:ACC
            joj|pron|on|to her (dat.)|case=dat,per=3,num=sg,gen=f|bs:clitic:cluster,bs:case:DAT
            nas|pron|mi|us (acc.)|case=acc,per=1,num=pl|bs:clitic:cluster,bs:case:ACC
            nam|pron|mi|to us (dat.)|case=dat,per=1,num=pl|bs:clitic:cluster,bs:case:DAT
            vas|pron|vi|you (pl./Vi acc.)|case=acc,per=2,num=pl|bs:clitic:cluster,bs:case:ACC
            vam|pron|vi|to you (pl./Vi dat.)|case=dat,per=2,num=pl|bs:clitic:cluster,bs:case:DAT
            ih|pron|on|them (acc.)|case=acc,per=3,num=pl|bs:clitic:cluster,bs:case:ACC
            im|pron|on|to them (dat.)|case=dat,per=3,num=pl|bs:clitic:cluster,bs:case:DAT
            šta|pron|šta|what (Bosnian!)||bs:pron:core,bs:lex:bosnian_h
            što|pron|što|what / that||bs:pron:core
            ko|pron|ko|who (Bosnian!)|case=nom|bs:pron:core
            čemu|pron|šta|what (loc./dat.)|case=loc|bs:case:LOC,bs:pron:core
            to|det|taj|this / that / it||bs:pron:core
            taj|det|taj|that (m.)|gen=m|bs:pron:core
            ta|det|taj|that (f.)|gen=f|bs:pron:core
            ovaj|det|ovaj|this (m.)|gen=m|bs:pron:core
            ova|det|ovaj|this (f.)|gen=f|bs:pron:core
            ovu|det|ovaj|this (f.acc)|case=acc,gen=f|bs:pron:core,bs:case:ACC
            ovo|det|ovaj|this (n.)|gen=n|bs:pron:core
            moj|det|moj|my|gen=m|bs:pron:core
            moja|det|moj|my (f.)|gen=f|bs:pron:core
            svaka|det|svaki|every (f.)|gen=f|bs:pron:core
            svaki|det|svaki|every (m.)|gen=m|bs:pron:core
            sve|pron|sav|all / everything||bs:pron:core
            svi|pron|sav|everyone / all|num=pl|bs:pron:core
            jednu|num|jedan|one (f.acc)|case=acc,gen=f|bs:case:ACC
            u|prep|u|in / into|gov_case=loc/acc|bs:prep:core
            na|prep|na|on / to / at|gov_case=loc/acc|bs:prep:core
            iz|prep|iz|from / out of|gov_case=gen|bs:prep:core
            od|prep|od|from / than|gov_case=gen|bs:prep:core
            do|prep|do|to / until|gov_case=gen|bs:prep:core
            bez|prep|bez|without|gov_case=gen|bs:prep:core
            kod|prep|kod|at (someone’s)|gov_case=gen|bs:prep:core
            zbog|prep|zbog|because of|gov_case=gen|bs:prep:core
            za|prep|za|for / behind|gov_case=acc/ins|bs:prep:core
            s|prep|s|with|gov_case=ins|bs:prep:core
            sa|prep|s|with|gov_case=ins|bs:prep:core
            o|prep|o|about|gov_case=loc|bs:prep:core
            po|prep|po|along / by|gov_case=loc/acc|bs:prep:core
            pri|prep|pri|at / near|gov_case=loc|bs:prep:core
            prije|prep|prije|before / ago|gov_case=gen|bs:prep:core
            poslije|prep|poslije|after|gov_case=gen|bs:prep:core
            i|conj|i|and||bs:conj:core
            a|conj|a|and / whereas||bs:conj:core
            ali|conj|ali|but||bs:conj:core
            ili|conj|ili|or||bs:conj:core
            da|conj_sub|da|that / to / yes||bs:conj:core,bs:syntax:da_inf
            jer|conj_sub|jer|because||bs:conj:core
            kad|conj_sub|kad|when||bs:conj:core
            kada|conj_sub|kada|when||bs:conj:core
            ako|conj_sub|ako|if||bs:conj:core
            dok|conj_sub|dok|while / until||bs:conj:core
            li|part|li|question particle|mood=int|bs:clitic:cluster
            ne|part|ne|not / no|polarity=neg|bs:neg:core
            nema|verb|nemati|there isn’t / lacks|tense=pres,per=3,num=sg,polarity=neg|bs:neg:core
            nemam|verb|nemati|I don’t have|tense=pres,per=1,num=sg,polarity=neg|bs:neg:core
            ima|verb|imati|has / there is|tense=pres,per=3,num=sg|bs:tense:PRS
            imam|verb|imati|I have|tense=pres,per=1,num=sg|bs:tense:PRS
            imaš|verb|imati|you have|tense=pres,per=2,num=sg|bs:tense:PRS
            kako|adv|kako|how / as||bs:pos:adv
            gdje|adv|gdje|where||bs:pos:adv
            ovdje|adv|ovdje|here||bs:pos:adv
            uvijek|adv|uvijek|always||bs:pos:adv
            danas|adv|danas|today||bs:pos:adv
            sutra|adv|sutra|tomorrow||bs:pos:adv
            jučer|adv|jučer|yesterday||bs:pos:adv
            sada|adv|sada|now||bs:pos:adv
            ujutro|adv|ujutro|in the morning||bs:pos:adv
            puno|adv|puno|a lot / much||bs:pos:adv
            dobro|adv|dobro|well / okay||bs:pos:adv
            lahko|adv|lahko|easily (Bosnian h!)||bs:lex:bosnian_h,bs:pos:adv
            tačno|adv|tačno|exactly||bs:pos:adv
            baš|adv|baš|really / totally!||bs:lex:bosnian_h,bs:pos:adv
            ba|part|ba|man / hey (Bosnian!)||bs:lex:bosnian_h,bs:pos:adv
            bolan|part|bolan|buddy / man (Bosnian!)||bs:lex:bosnian_h,bs:pos:adv
            bona|part|bona|girl / dear (Bosnian!)||bs:lex:bosnian_h,bs:pos:adv
            hajde|intj|hajde|come on! / let’s go!||bs:lex:bosnian_h,bs:pos:adv
            merhaba|intj|merhaba|hello! (Bosnian!)||bs:lex:bosnian_h,bs:pos:adv
            vozdra|intj|vozdra|hi / bye (Sarajevo!)||bs:lex:bosnian_h,bs:pos:adv
            hvala|intj|hvala|thank you||bs:pos:adv
            molim|verb|moliti|please / you’re welcome|tense=pres,per=1,num=sg|bs:tense:PRS
            super|adv|super|super / awesome!||bs:pos:adv
            kahva|noun|kahva|Bosnian coffee|case=nom,gen=f,num=sg|bs:lex:bosnian_h,bs:pos:noun
            kahvu|noun|kahva|Bosnian coffee (acc.)|case=acc,gen=f,num=sg|bs:lex:bosnian_h,bs:case:ACC
            ćejf|noun|ćejf|pure pleasure / mood|case=nom,gen=m,num=sg|bs:lex:bosnian_h,bs:pos:noun
            mahala|noun|mahala|neighborhood quarter|case=nom,gen=f,num=sg|bs:lex:bosnian_h,bs:pos:noun
            mahali|noun|mahala|neighborhood (loc.)|case=loc,gen=f,num=sg|bs:lex:bosnian_h,bs:case:LOC
            mahalu|noun|mahala|neighborhood (acc.)|case=acc,gen=f,num=sg|bs:lex:bosnian_h,bs:case:ACC
            komšija|noun|komšija|neighbor|case=nom,gen=m,num=sg|bs:lex:bosnian_h,bs:pos:noun
            komšije|noun|komšija|neighbors|num=pl|bs:lex:bosnian_h,bs:pos:noun
            jaran|noun|jaran|buddy / mate|case=nom,gen=m,num=sg|bs:lex:bosnian_h,bs:pos:noun
            čaršija|noun|čaršija|old bazaar / town center|case=nom,gen=f,num=sg|bs:lex:bosnian_h,bs:pos:noun
            """
        ).map { p in
            let cids = p[5].isEmpty ? [] : p[5].split(separator: ",").map(String.init)
            return (
                p[0],
                ClosedSpec(
                    pos: p[1], lemma: p[2], gloss: p[3],
                    features: V2GrammarPackHelper.parseFeatMap(p[4]), cardIds: cids
                )
            )
        }
    )

    static let caseFallbackBs: [FallbackRule] = V2GrammarPackHelper.parseTableRows(
        """
        ima|case=dat,num=pl|dat/loc/ins.pl
        ama|case=dat,num=pl,gen=f|f.dat/loc/ins.pl
        oga|case=gen,num=sg|gen.sg
        og|case=gen,num=sg|gen.sg
        om|case=ins,num=sg|ins/loc.sg
        ih|case=gen,num=pl|gen.pl
        im|case=ins,num=sg|ins/dat
        oj|case=dat,gen=f,num=sg|f.dat/loc
        em|case=ins,num=sg|ins/loc
        u|case=loc,num=sg|loc/dat/acc
        a|case=gen,num=sg|gen/acc
        e|case=gen,num=sg|gen/voc/pl
        i|case=loc,num=sg|loc/nom.pl
        """
    ).map { FallbackRule(suffix: $0[0], features: V2GrammarPackHelper.parseFeatMap($0[1]), label: $0[2]) }

    static func foldBs(_ s: String) -> String {
        V2GrammarPackHelper.stripNonSpacingMarks(
            s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "đ", with: "d")
        )
    }

    static func isBosnianMarker(_ word: String) -> Bool {
        let low = word.lowercased()
        return distinctWordsBs.contains(low) || ijeWordsBs.contains(low) || low.contains("ije")
    }

    static func humanBsFeats(_ feats: String, aspect: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("NFIN") {
            f["form"] = "inf"
            cards.append("bs:form:NFIN")
        }
        for c in caseCodes where parts.contains(c) {
            let cc = c == "ESS" ? "LOC" : c
            f["case"] = cc.lowercased()
            cards.append("bs:case:\(cc)")
            break
        }
        applyVerbAndAgrFeats(parts: parts, aspect: aspect, f: &f, cards: &cards)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let verbTag =
            !(f["tense"] ?? "").isEmpty
            ? (f["tense"] ?? "") : (!(f["mood"] ?? "").isEmpty ? (f["mood"] ?? "") : (f["form"] ?? ""))
        let lbl = [f["case"] ?? "", f["gen"] ?? "", perNum, verbTag, f["asp"] ?? ""]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyVerbAndAgrFeats(
        parts: Set<String>, aspect: String, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("bs:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("bs:mood:COND")
        }
        if parts.contains("PST") || parts.contains("V.PTCP") {
            f["tense"] = "past"
            cards.append("bs:tense:PST")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("bs:tense:FUT")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("bs:tense:PRS")
        }
        if aspect == "pfv" {
            f["asp"] = "pfv"
            cards.append("bs:asp:PFV")
        } else if aspect == "impf" {
            f["asp"] = "impf"
            cards.append("bs:asp:IPFV")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("MASC") {
            f["gen"] = "m"
        } else if parts.contains("FEM") {
            f["gen"] = "f"
        } else if parts.contains("NEUT") {
            f["gen"] = "n"
        }
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        detectEncliticClusters(tokens: tokens, wordIdxs: wordIdxs, out: &out)
        for (k, wi) in wordIdxs.enumerated() {
            detectTokenConstructions(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
        }
        return out
    }

    private static func detectEncliticClusters(
        tokens: [UniversalToken], wordIdxs: [Int], out: inout [ClauseBracket]
    ) {
        var i = 0
        while i < wordIdxs.count {
            if cliticSlotsBs[tokens[wordIdxs[i]].raw.lowercased()] != nil {
                var j = i
                var chain: [Int] = []
                while j < wordIdxs.count && cliticSlotsBs[tokens[wordIdxs[j]].raw.lowercased()] != nil {
                    chain.append(wordIdxs[j])
                    j += 1
                }
                if chain.count >= 2 {
                    let surf = chain.map { tokens[$0].raw }.joined(separator: " ")
                    let slots = chain.map { idx -> String in
                        let r = tokens[idx].raw
                        let desc = cliticSlotsBs[r.lowercased()]?.desc ?? ""
                        return "\(r) (\(desc))"
                    }.joined(separator: " → ")
                    out.append(
                        ClauseBracket(
                            type: "enclitic_cluster_bs", shortLabel: "enclitic chain",
                            label: "Bosnian enclitic cluster (\(surf))", surface: surf,
                            explanation:
                                "Strict slot-2 enclitic order (li → aux → dat → acc → se → je): \(slots).",
                            startIdx: chain[0], endIdx: chain[chain.count - 1]
                        )
                    )
                }
                i = j
            } else {
                i += 1
            }
        }
    }

    private static func detectTokenConstructions(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, out: inout [ClauseBracket]
    ) {
        let tok = tokens[wi]
        let low = tok.raw.lowercased()
        let p = tok.primary
        if p?.features["case"] == "voc" {
            out.append(
                ClauseBracket(
                    type: "vocative_address_bs", shortLabel: "vocative",
                    label: "Vocative direct address (\(tok.raw))", surface: tok.raw,
                    explanation:
                        "Bosnian actively inflects “\(p?.lemma ?? "")” in Vocative (“\(tok.raw)”) "
                        + "for direct address.",
                    startIdx: wi, endIdx: wi
                )
            )
        }
        if futCliticsBs.contains(low) {
            detectFutureI(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
        }
        if modalsBs.contains(low) && k + 1 < wordIdxs.count {
            detectModalClause(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
        }
        if let prepInfo = prepCasesBs[low], k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            if let pos2 = tokens[wj].primary?.pos, prepObjPos.contains(pos2) {
                let govFirst = V2GrammarPackHelper.beforeFirst(" ", in: prepInfo.gov)
                let pair = "\(tok.raw) \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: "prep_case_bs", shortLabel: "\(low) +\(govFirst)",
                        label: "Preposition \(low) + \(prepInfo.gov) (\(pair))", surface: pair,
                        explanation: "Bosnian preposition “\(low)” (\(prepInfo.gloss)) governs \(prepInfo.gov).",
                        startIdx: wi, endIdx: wj
                    )
                )
            }
        }
    }

    private static func detectFutureI(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, out: inout [ClauseBracket]
    ) {
        if k > 0 && tokens[wordIdxs[k - 1]].primary?.features["form"] == "inf" {
            let wp = wordIdxs[k - 1]
            let pair = "\(tokens[wp].raw) \(tokens[wi].raw)"
            out.append(
                ClauseBracket(
                    type: "future_i_bs", shortLabel: "Future I",
                    label: "Bosnian Future I (\(pair))", surface: pair,
                    explanation:
                        "Truncated -ti infinitive + future enclitic written as two words (radit ću).",
                    startIdx: wp, endIdx: wi
                )
            )
            return
        }
        let maxOff = min(4, wordIdxs.count - k)
        if maxOff > 1 {
            for off in 1..<maxOff {
                let wj = wordIdxs[k + off]
                if tokens[wj].primary?.features["form"] == "inf" {
                    out.append(
                        ClauseBracket(
                            type: "future_i_bs", shortLabel: "Future I",
                            label: "Bosnian Future I (\(tokens[wi].raw) … \(tokens[wj].raw))",
                            surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                            explanation: "Slot-2 future enclitic + full -ti/-ći infinitive.",
                            startIdx: wi, endIdx: wj
                        )
                    )
                    break
                }
            }
        }
    }

    private static func detectModalClause(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, out: inout [ClauseBracket]
    ) {
        let wj = wordIdxs[k + 1]
        if tokens[wj].raw.lowercased() == "da" && k + 2 < wordIdxs.count {
            let wk = wordIdxs[k + 2]
            let span = "\(tokens[wi].raw) da \(tokens[wk].raw)"
            out.append(
                ClauseBracket(
                    type: "da_present_bs", shortLabel: "da + pres.",
                    label: "Bosnian da + present (\(span))", surface: span,
                    explanation:
                        "Subordinate da + conjugated present (one of Bosnian’s two standard complement patterns!).",
                    startIdx: wi, endIdx: wk
                )
            )
            return
        }
        let maxOff = min(4, wordIdxs.count - k)
        if maxOff > 1 {
            for off in 1..<maxOff {
                let wk = wordIdxs[k + off]
                if tokens[wk].primary?.features["form"] == "inf" {
                    out.append(
                        ClauseBracket(
                            type: "modal_infinitive_bs", shortLabel: "modal+inf",
                            label: "Bosnian modal + infinitive (\(tokens[wi].raw) … \(tokens[wk].raw))",
                            surface: "\(tokens[wi].raw) \(tokens[wk].raw)",
                            explanation:
                                "Bosnian fluidly supports both modal + infinitive and da + present.",
                            startIdx: wi, endIdx: wk
                        )
                    )
                    break
                }
            }
        }
    }
}
