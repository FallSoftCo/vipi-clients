import Foundation

/// Static Croatian (`hr`) 7-case rules, 6-slot enclitic chain, ijekavian reflex, Future I
/// truncation, construction detectors, and UniMorph feature decoders.
enum HrGrammarRules {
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

    static let tokenRegexHr = try! NSRegularExpression(
        pattern:
            #"[A-Za-zČĆĐŠŽčćđšž]++(?:-[A-Za-zČĆĐŠŽčćđšž]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zČĆĐŠŽčćđšž]"#)

    static let futCliticsHr: Set<String> = ["ću", "ćeš", "će", "ćemo", "ćete"]

    static let modalsHr: Set<String> = [
        "htjeti", "moći", "morati", "trebati", "željeti", "voljeti", "smjeti", "početi", "prestati",
        "hoću", "hoćeš", "hoće", "hoćemo", "hoćete", "neću", "nećeš", "neće",
        "mogu", "možeš", "može", "možemo", "možete", "moram", "moraš", "mora", "moramo", "morate", "moraju",
        "želim", "želiš", "želi", "želimo", "želite", "žele", "trebam", "trebaš", "treba"
    ]

    static let ijeWordsHr: Set<String> = [
        "mlijeko", "mlijeka", "mlijekom", "vrijeme", "vremena", "vremenu", "dijete", "djeteta", "djeca",
        "lijep", "lijepa", "lijepo", "lijepi", "lijepu", "lijepog", "lijepoj", "lijepim",
        "uvijek", "bijel", "bijela", "bijelo", "bijeli", "rijeka", "rijeci", "rijeku", "svijet", "svijeta", "svijetu",
        "riječ", "riječi", "cvijet", "snijeg", "snijega", "brijeg", "tijelo", "smijeh", "cijena", "cijene",
        "gdje", "čovjek", "čovjeka", "čovječe", "pjesma", "pjesmu", "pjesme", "mjesto", "mjestu", "mjesta",
        "htjeti", "vidjeti", "željeti", "voljeti", "razumjeti", "živjeti", "sjediti", "sjesti", "vjerovati",
        "djevojka", "dječak", "tjedan", "tjedna", "nedjelja", "ponedjeljak", "srijeda", "ljeto", "vjetar",
        "ovdje", "negdje", "nigdje", "svugdje", "poslije", "prije", "vijest", "vijesti", "mjera"
    ]

    private static let prepObjPos: Set<String> = ["noun", "pron", "adj", "propn"]
    private static let caseCodes = ["NOM", "GEN", "DAT", "ACC", "VOC", "LOC", "ESS", "INS"]

    static let cliticSlotsHr: [String: (slot: Int, desc: String)] = Dictionary(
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

    static let prepCasesHr: [String: (gov: String, gloss: String)] = Dictionary(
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
            pokraj|gen|next to
            blizu|gen|near
            k|dat|toward
            ka|dat|toward
            prema|dat|toward / according to
            za|acc (for) / ins (behind)|for / behind
            kroz|acc|through
            uz|acc|along / next to
            o|loc|about
            po|loc (around) / acc (for)|along / by
            pri|loc|at / near
            s|ins (with) / gen (off)|with
            sa|ins (with) / gen (off)|with
            pod|ins (loc) / acc (mot)|under
            nad|ins (loc) / acc (mot)|above
            pred|ins (loc) / acc (mot)|before / in front of
            među|ins (loc) / acc (mot)|among
            """
        ).map { ($0[0], ($0[1], $0[2])) }
    )

    static let closedExactHr: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            sam|aux|biti|am / past aux|tense=pres,per=1,num=sg|hr:clitic:cluster,hr:tense:PRS
            si|aux|biti|are (2sg)|tense=pres,per=2,num=sg|hr:clitic:cluster,hr:tense:PRS
            je|aux|biti|is / aux 3sg|tense=pres,per=3,num=sg|hr:clitic:cluster,hr:tense:PRS
            smo|aux|biti|are (1pl)|tense=pres,per=1,num=pl|hr:clitic:cluster,hr:tense:PRS
            ste|aux|biti|are (2pl/Vi)|tense=pres,per=2,num=pl|hr:clitic:cluster,hr:tense:PRS
            su|aux|biti|are (3pl)|tense=pres,per=3,num=pl|hr:clitic:cluster,hr:tense:PRS
            jesam|aux|biti|am (stressed)|tense=pres,per=1,num=sg|hr:tense:PRS
            jesi|aux|biti|are (stressed 2sg)|tense=pres,per=2,num=sg|hr:tense:PRS
            jest|aux|biti|is (stressed)|tense=pres,per=3,num=sg|hr:tense:PRS
            jesmo|aux|biti|are (stressed 1pl)|tense=pres,per=1,num=pl|hr:tense:PRS
            jeste|aux|biti|are (stressed 2pl)|tense=pres,per=2,num=pl|hr:tense:PRS
            jesu|aux|biti|are (stressed 3pl)|tense=pres,per=3,num=pl|hr:tense:PRS
            nisam|aux|biti|am not|tense=pres,per=1,num=sg,polarity=neg|hr:neg:core
            nisi|aux|biti|are not (2sg)|tense=pres,per=2,num=sg,polarity=neg|hr:neg:core
            nije|aux|biti|is not|tense=pres,per=3,num=sg,polarity=neg|hr:neg:core
            nismo|aux|biti|are not (1pl)|tense=pres,per=1,num=pl,polarity=neg|hr:neg:core
            niste|aux|biti|are not (2pl)|tense=pres,per=2,num=pl,polarity=neg|hr:neg:core
            nisu|aux|biti|are not (3pl)|tense=pres,per=3,num=pl,polarity=neg|hr:neg:core
            biti|aux|biti|to be|form=inf|hr:form:NFIN
            bio|aux|biti|was (m.)|tense=past,gen=m,num=sg|hr:tense:PST
            bila|aux|biti|was (f.)|tense=past,gen=f,num=sg|hr:tense:PST
            bilo|aux|biti|was (n.)|tense=past,gen=n,num=sg|hr:tense:PST
            bili|aux|biti|were (m.pl.)|tense=past,num=pl|hr:tense:PST
            bile|aux|biti|were (f.pl.)|tense=past,gen=f,num=pl|hr:tense:PST
            budem|aux|biti|be (fut II 1sg)|tense=pres,per=1,num=sg|hr:tense:FUT
            budeš|aux|biti|be (fut II 2sg)|tense=pres,per=2,num=sg|hr:tense:FUT
            bude|aux|biti|be (fut II 3sg)|tense=pres,per=3,num=sg|hr:tense:FUT
            budemo|aux|biti|be (fut II 1pl)|tense=pres,per=1,num=pl|hr:tense:FUT
            budete|aux|biti|be (fut II 2pl)|tense=pres,per=2,num=pl|hr:tense:FUT
            budu|aux|biti|be (fut II 3pl)|tense=pres,per=3,num=pl|hr:tense:FUT
            bih|aux|biti|would (1sg)|mood=cond,per=1,num=sg|hr:mood:COND,hr:clitic:cluster
            bi|aux|biti|would (2/3)|mood=cond|hr:mood:COND,hr:clitic:cluster
            bismo|aux|biti|would (1pl)|mood=cond,per=1,num=pl|hr:mood:COND,hr:clitic:cluster
            biste|aux|biti|would (2pl/Vi)|mood=cond,per=2,num=pl|hr:mood:COND,hr:clitic:cluster
            ću|aux|htjeti|will (1sg)|tense=fut,per=1,num=sg|hr:tense:FUT,hr:clitic:cluster
            ćeš|aux|htjeti|will (2sg)|tense=fut,per=2,num=sg|hr:tense:FUT,hr:clitic:cluster
            će|aux|htjeti|will (3sg/pl)|tense=fut,per=3|hr:tense:FUT,hr:clitic:cluster
            ćemo|aux|htjeti|will (1pl)|tense=fut,per=1,num=pl|hr:tense:FUT,hr:clitic:cluster
            ćete|aux|htjeti|will (2pl)|tense=fut,per=2,num=pl|hr:tense:FUT,hr:clitic:cluster
            neću|aux|htjeti|won’t / don’t want|tense=fut,per=1,num=sg,polarity=neg|hr:neg:core,hr:tense:FUT
            nećeš|aux|htjeti|won’t (2sg)|tense=fut,per=2,num=sg,polarity=neg|hr:neg:core,hr:tense:FUT
            neće|aux|htjeti|won’t (3sg/pl)|tense=fut,per=3,polarity=neg|hr:neg:core,hr:tense:FUT
            nećemo|aux|htjeti|won’t (1pl)|tense=fut,per=1,num=pl,polarity=neg|hr:neg:core,hr:tense:FUT
            nećete|aux|htjeti|won’t (2pl)|tense=fut,per=2,num=pl,polarity=neg|hr:neg:core,hr:tense:FUT
            hoću|aux|htjeti|want / will (1sg)|tense=pres,per=1,num=sg|hr:tense:PRS
            hoćeš|aux|htjeti|want / will (2sg)|tense=pres,per=2,num=sg|hr:tense:PRS
            hoće|aux|htjeti|want / will (3sg)|tense=pres,per=3,num=sg|hr:tense:PRS
            hoćemo|aux|htjeti|want (1pl)|tense=pres,per=1,num=pl|hr:tense:PRS
            hoćete|aux|htjeti|want (2pl)|tense=pres,per=2,num=pl|hr:tense:PRS
            se|pron|sebe|self / each other|case=acc,refl=yes|hr:clitic:cluster,hr:pron:core
            ja|pron|ja|I|case=nom,per=1,num=sg|hr:pron:core,hr:case:NOM
            ti|pron|ti|you (sg.) / to you|per=2,num=sg|hr:pron:core
            on|pron|on|he|case=nom,per=3,num=sg,gen=m|hr:pron:core,hr:case:NOM
            ona|pron|on|she|case=nom,per=3,num=sg,gen=f|hr:pron:core,hr:case:NOM
            ono|pron|on|it|case=nom,per=3,num=sg,gen=n|hr:pron:core,hr:case:NOM
            mi|pron|mi|we / to me|per=1|hr:clitic:cluster,hr:pron:core
            vi|pron|vi|you (pl./polite Vi)|case=nom,per=2,num=pl|hr:pron:core,hr:case:NOM
            oni|pron|on|they (m.)|case=nom,per=3,num=pl|hr:pron:core,hr:case:NOM
            one|pron|on|they (f.)|case=nom,per=3,num=pl,gen=f|hr:pron:core,hr:case:NOM
            me|pron|ja|me (acc.)|case=acc,per=1,num=sg|hr:clitic:cluster,hr:case:ACC
            mene|pron|ja|me (gen./acc.)|case=gen,per=1,num=sg|hr:pron:core,hr:case:GEN
            meni|pron|ja|to me (dat./loc.)|case=dat,per=1,num=sg|hr:pron:core,hr:case:DAT
            mnom|pron|ja|with me (ins.)|case=ins,per=1,num=sg|hr:pron:core,hr:case:INS
            te|pron|ti|you (acc.)|case=acc,per=2,num=sg|hr:clitic:cluster,hr:case:ACC
            tebe|pron|ti|you (gen./acc.)|case=gen,per=2,num=sg|hr:pron:core,hr:case:GEN
            tebi|pron|ti|to you (dat./loc.)|case=dat,per=2,num=sg|hr:pron:core,hr:case:DAT
            tobom|pron|ti|with you (ins.)|case=ins,per=2,num=sg|hr:pron:core,hr:case:INS
            ga|pron|on|him / it (acc.)|case=acc,per=3,num=sg|hr:clitic:cluster,hr:case:ACC
            mu|pron|on|to him / it (dat.)|case=dat,per=3,num=sg|hr:clitic:cluster,hr:case:DAT
            ju|pron|on|her (acc. before je)|case=acc,per=3,num=sg,gen=f|hr:clitic:cluster,hr:case:ACC
            joj|pron|on|to her (dat.)|case=dat,per=3,num=sg,gen=f|hr:clitic:cluster,hr:case:DAT
            njega|pron|on|him (gen./acc.)|case=gen,per=3,num=sg|hr:pron:core,hr:case:GEN
            njemu|pron|on|to him (dat./loc.)|case=dat,per=3,num=sg|hr:pron:core,hr:case:DAT
            njim|pron|on|with him (ins.)|case=ins,per=3,num=sg|hr:pron:core,hr:case:INS
            njom|pron|on|with her (ins.)|case=ins,per=3,num=sg,gen=f|hr:pron:core,hr:case:INS
            nas|pron|mi|us (gen./acc.)|case=acc,per=1,num=pl|hr:clitic:cluster,hr:case:ACC
            nam|pron|mi|to us (dat.)|case=dat,per=1,num=pl|hr:clitic:cluster,hr:case:DAT
            nama|pron|mi|to/with us|case=dat,per=1,num=pl|hr:pron:core,hr:case:DAT
            vas|pron|vi|you (pl./Vi acc.)|case=acc,per=2,num=pl|hr:clitic:cluster,hr:case:ACC
            vam|pron|vi|to you (pl./Vi dat.)|case=dat,per=2,num=pl|hr:clitic:cluster,hr:case:DAT
            vama|pron|vi|to/with you (pl.)|case=dat,per=2,num=pl|hr:pron:core,hr:case:DAT
            ih|pron|on|them (acc.)|case=acc,per=3,num=pl|hr:clitic:cluster,hr:case:ACC
            im|pron|on|to them (dat.)|case=dat,per=3,num=pl|hr:clitic:cluster,hr:case:DAT
            njima|pron|on|to/with them|case=dat,per=3,num=pl|hr:pron:core,hr:case:DAT
            to|det|taj|this / that / it|case=nom,gen=n,num=sg|hr:pron:core
            taj|det|taj|that (m.)|case=nom,gen=m,num=sg|hr:pron:core
            ta|det|taj|that (f.)|case=nom,gen=f,num=sg|hr:pron:core
            ovaj|det|ovaj|this (m.)|case=nom,gen=m,num=sg|hr:pron:core
            ova|det|ovaj|this (f.)|case=nom,gen=f,num=sg|hr:pron:core
            ovo|det|ovaj|this (n.)|case=nom,gen=n,num=sg|hr:pron:core
            što|pron|što|what / that||hr:pron:core
            tko|pron|tko|who|case=nom|hr:pron:core
            čemu|pron|što|what (dat./loc.)|case=loc|hr:case:LOC,hr:pron:core
            čega|pron|što|what (gen.)|case=gen|hr:case:GEN,hr:pron:core
            koji|det|koji|which / who|case=nom,gen=m|hr:pron:core
            koja|det|koji|which / who (f.)|case=nom,gen=f|hr:pron:core
            koje|det|koji|which (n./pl.)||hr:pron:core
            svoj|det|svoj|one’s own|case=nom,gen=m|hr:pron:core
            svoju|det|svoj|one’s own (f.acc)|case=acc,gen=f|hr:pron:core,hr:case:ACC
            svoje|det|svoj|one’s own (n./pl.)||hr:pron:core
            moj|det|moj|my|case=nom,gen=m|hr:pron:core
            moja|det|moj|my (f.)|case=nom,gen=f|hr:pron:core
            moje|det|moj|my (n./pl.)||hr:pron:core
            sve|det|sav|all / everything||hr:pron:core
            svi|det|sav|everyone / all (m.pl)|num=pl|hr:pron:core
            u|prep|u|in / into|gov_case=loc/acc|hr:prep:core
            na|prep|na|on / to / at|gov_case=loc/acc|hr:prep:core
            iz|prep|iz|from / out of|gov_case=gen|hr:prep:core
            od|prep|od|from / than|gov_case=gen|hr:prep:core
            do|prep|do|to / until|gov_case=gen|hr:prep:core
            bez|prep|bez|without|gov_case=gen|hr:prep:core
            kod|prep|kod|at (someone’s)|gov_case=gen|hr:prep:core
            zbog|prep|zbog|because of|gov_case=gen|hr:prep:core
            za|prep|za|for / behind|gov_case=acc/ins|hr:prep:core
            s|prep|s|with|gov_case=ins|hr:prep:core
            sa|prep|s|with|gov_case=ins|hr:prep:core
            o|prep|o|about|gov_case=loc|hr:prep:core
            po|prep|po|along / by / per|gov_case=loc/acc|hr:prep:core
            pri|prep|pri|at / near|gov_case=loc|hr:prep:core
            k|prep|k|toward|gov_case=dat|hr:prep:core
            ka|prep|k|toward|gov_case=dat|hr:prep:core
            prema|prep|prema|toward / according to|gov_case=dat|hr:prep:core
            kroz|prep|kroz|through|gov_case=acc|hr:prep:core
            uz|prep|uz|along / beside|gov_case=acc|hr:prep:core
            pred|prep|pred|before / in front|gov_case=ins/acc|hr:prep:core
            pod|prep|pod|under|gov_case=ins/acc|hr:prep:core
            nad|prep|nad|above|gov_case=ins/acc|hr:prep:core
            među|prep|među|among|gov_case=ins/acc|hr:prep:core
            između|prep|između|between|gov_case=gen|hr:prep:core
            prije|prep|prije|before / ago|gov_case=gen|hr:prep:core,hr:phon:ije_je
            poslije|prep|poslije|after|gov_case=gen|hr:prep:core,hr:phon:ije_je
            i|conj|i|and||hr:conj:core
            a|conj|a|and / whereas||hr:conj:core
            ali|conj|ali|but||hr:conj:core
            ili|conj|ili|or||hr:conj:core
            ni|conj|ni|neither / nor||hr:neg:core
            da|conj_sub|da|that / to / yes||hr:conj:core
            jer|conj_sub|jer|because||hr:conj:core
            kad|conj_sub|kad|when||hr:conj:core
            kada|conj_sub|kada|when||hr:conj:core
            ako|conj_sub|ako|if||hr:conj:core
            iako|conj_sub|iako|although||hr:conj:core
            dok|conj_sub|dok|while / until||hr:conj:core
            kako|adv|kako|how / as||hr:pos:adv
            li|part|li|question particle|mood=int|hr:clitic:cluster
            ne|part|ne|not / no|polarity=neg|hr:neg:core
            nema|verb|nemati|there isn’t / lacks|tense=pres,per=3,num=sg,polarity=neg|hr:neg:core
            nemam|verb|nemati|I don’t have|tense=pres,per=1,num=sg,polarity=neg|hr:neg:core
            ima|verb|imati|has / there is|tense=pres,per=3,num=sg|hr:tense:PRS
            imam|verb|imati|I have|tense=pres,per=1,num=sg|hr:tense:PRS
            gdje|adv|gdje|where||hr:phon:ije_je,hr:pos:adv
            ovdje|adv|ovdje|here||hr:phon:ije_je,hr:pos:adv
            uvijek|adv|uvijek|always||hr:phon:ije_je,hr:pos:adv
            danas|adv|danas|today||hr:pos:adv
            sutra|adv|sutra|tomorrow||hr:pos:adv
            jučer|adv|jučer|yesterday||hr:pos:adv
            sada|adv|sada|now||hr:pos:adv
            sad|adv|sad|now||hr:pos:adv
            već|adv|već|already||hr:pos:adv
            još|adv|još|still / more||hr:pos:adv
            samo|adv|samo|only / just||hr:pos:adv
            jako|adv|jako|very / strongly||hr:pos:adv
            puno|adv|puno|a lot / much||hr:pos:adv
            dobro|adv|dobro|well / okay||hr:pos:adv
            hvala|intj|hvala|thank you||hr:pos:adv
            molim|verb|moliti|please / you’re welcome|tense=pres,per=1,num=sg|hr:tense:PRS
            bok|intj|bok|hi / bye||hr:pos:adv
            frka|noun|frka|fuss / trouble (colloq.)|case=nom,gen=f,num=sg|hr:pos:noun
            frke|noun|frka|fuss / trouble (gen.)|case=gen,gen=f,num=sg|hr:case:GEN,hr:pos:noun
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

    static let caseFallbackHr: [FallbackRule] = V2GrammarPackHelper.parseTableRows(
        """
        ima|case=dat,num=pl|dat/loc/ins.pl
        ama|case=dat,num=pl,gen=f|f.dat/loc/ins.pl
        oga|case=gen,num=sg|gen.sg
        ome|case=dat,num=sg|dat/loc.sg
        og|case=gen,num=sg|gen.sg
        om|case=ins,num=sg|ins/loc.sg
        ih|case=gen,num=pl|gen.pl
        im|case=ins,num=sg|ins/dat
        oj|case=dat,gen=f,num=sg|f.dat/loc
        em|case=ins,num=sg|ins/loc
        u|case=loc,num=sg|loc/dat/voc
        a|case=gen,num=sg|gen/acc
        e|case=gen,num=sg|gen/voc/pl
        i|case=loc,num=sg|loc/nom.pl
        """
    ).map { FallbackRule(suffix: $0[0], features: V2GrammarPackHelper.parseFeatMap($0[1]), label: $0[2]) }

    static func foldHr(_ s: String) -> String {
        V2GrammarPackHelper.stripNonSpacingMarks(
            s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "đ", with: "d")
        )
    }

    static func isIjekavianHr(_ word: String) -> Bool {
        let low = word.lowercased()
        return ijeWordsHr.contains(low) || low.contains("ije")
    }

    static func humanHrFeats(_ feats: String, aspect: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("NFIN") {
            f["form"] = "inf"
            cards.append("hr:form:NFIN")
        }
        for c in caseCodes where parts.contains(c) {
            let cc = c == "ESS" ? "LOC" : c
            f["case"] = cc.lowercased()
            cards.append("hr:case:\(cc)")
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
            cards.append("hr:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("hr:mood:COND")
        }
        if parts.contains("PST") || parts.contains("V.PTCP") {
            f["tense"] = "past"
            cards.append("hr:tense:PST")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("hr:tense:FUT")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("hr:tense:PRS")
        }
        if aspect == "pfv" {
            f["asp"] = "pfv"
            cards.append("hr:asp:PFV")
        } else if aspect == "impf" {
            f["asp"] = "impf"
            cards.append("hr:asp:IPFV")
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
            if cliticSlotsHr[tokens[wordIdxs[i]].raw.lowercased()] != nil {
                var j = i
                var chain: [Int] = []
                while j < wordIdxs.count && cliticSlotsHr[tokens[wordIdxs[j]].raw.lowercased()] != nil {
                    chain.append(wordIdxs[j])
                    j += 1
                }
                if chain.count >= 2 {
                    let surf = chain.map { tokens[$0].raw }.joined(separator: " ")
                    let slots = chain.map { idx -> String in
                        let r = tokens[idx].raw
                        let desc = cliticSlotsHr[r.lowercased()]?.desc ?? ""
                        return "\(r) (\(desc))"
                    }.joined(separator: " → ")
                    out.append(
                        ClauseBracket(
                            type: "enclitic_cluster", shortLabel: "enclitic chain",
                            label: "Croatian enclitic cluster (\(surf))", surface: surf,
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
                    type: "vocative_address", shortLabel: "vocative",
                    label: "Vocative direct address (\(tok.raw))", surface: tok.raw,
                    explanation:
                        "Croatian actively inflects “\(p?.lemma ?? "")” into Vocative (“\(tok.raw)”) "
                        + "when calling someone directly.",
                    startIdx: wi, endIdx: wi
                )
            )
        }
        if futCliticsHr.contains(low) {
            detectFutureI(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
        }
        if modalsHr.contains(low) && k + 1 < wordIdxs.count {
            detectModalClause(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
        }
        if let prepInfo = prepCasesHr[low], k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            if let pos2 = tokens[wj].primary?.pos, prepObjPos.contains(pos2) {
                let govFirst = V2GrammarPackHelper.beforeFirst(" ", in: prepInfo.gov)
                let pair = "\(tok.raw) \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: "prep_case_gov", shortLabel: "\(low) +\(govFirst)",
                        label: "Preposition \(low) + \(prepInfo.gov) (\(pair))", surface: pair,
                        explanation: "Croatian preposition “\(low)” (\(prepInfo.gloss)) governs \(prepInfo.gov).",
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
                    type: "future_i_hr", shortLabel: "Future I",
                    label: "Croatian Future I (\(pair))", surface: pair,
                    explanation:
                        "Infinitive + future enclitic written as two words (dropping -i from -ti: radit ću).",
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
                            type: "future_i_hr", shortLabel: "Future I",
                            label: "Croatian Future I (\(tokens[wi].raw) … \(tokens[wj].raw))",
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
        if tokens[wj].primary?.features["form"] == "inf" {
            let pair = "\(tokens[wi].raw) \(tokens[wj].raw)"
            out.append(
                ClauseBracket(
                    type: "modal_infinitive_hr", shortLabel: "modal+inf",
                    label: "Croatian modal + infinitive (\(pair))", surface: pair,
                    explanation:
                        "Standard Croatian pairs modals directly with an infinitive "
                        + "(preferring infinitive over Balkan da + present).",
                    startIdx: wi, endIdx: wj
                )
            )
        } else if tokens[wj].raw.lowercased() == "da" && k + 2 < wordIdxs.count {
            let wk = wordIdxs[k + 2]
            let span = "\(tokens[wi].raw) da \(tokens[wk].raw)"
            out.append(
                ClauseBracket(
                    type: "da_present_clause", shortLabel: "da + pres.",
                    label: "da-clause (\(span))", surface: span,
                    explanation:
                        "Subordinate da + finite verb construction (used in Croatian especially when "
                        + "subjects switch or in Balkan-influenced speech).",
                    startIdx: wi, endIdx: wk
                )
            )
        }
    }
}
