import Foundation

/// Static Slovak (`sk`) phonology (rhythmic shortening law), Wackernagel clitic chains,
/// closed-class lexicon, construction detectors, and UniMorph feature decoders.
enum SkGrammarRules {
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
        let infEnds: [String]
    }

    static let tokenRegexSk = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÁÄČĎÉÍĹĽŇÓÔŔŠŤÚÝŽáäčďéíĺľňóôŕšťúýž]++(?:-[A-Za-zÁÄČĎÉÍĹĽŇÓÔŔŠŤÚÝŽáäčďéíĺľňóôŕšťúýž]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÁÄČĎÉÍĹĽŇÓÔŔŠŤÚÝŽáäčďéíĺľňóôŕšťúýž]"#)

    private static let longVowelRegex = try! NSRegularExpression(
        pattern: #"(?:ia|ie|iu|[áéíóúýŕĺô])"#, options: [.caseInsensitive]
    )
    private static let rhythmicShortRegex = try! NSRegularExpression(
        pattern: #"(?:ia|ie|iu|[áéíóúýŕĺô])[bcčdďfghjklľmnňpqrŕsštťvwxzž]{1,4}(?:y|a|e|u|am|as|ame|ate|em|es|i)$"#,
        options: [.caseInsensitive]
    )
    private static let longEndings = ["ý", "á", "é", "í", "ú"]
    private static let futBudemForms: Set<String> = ["budem", "budeš", "bude", "budeme", "budete", "budú"]
    private static let condTriggers: Set<String> = ["by", "aby", "keby"]
    private static let prepObjPos: Set<String> = ["noun", "pron", "adj", "propn"]
    private static let caseCodes = ["NOM", "GEN", "DAT", "ACC", "LOC", "INS"]

    static let cliticSlotsSk: [String: (slot: Int, desc: String)] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            som|1|aux 1sg
            si|1|aux 2sg / refl.dat
            sme|1|aux 1pl
            ste|1|aux 2pl
            by|1|cond.
            sa|2|refl.acc
            mi|3|dat 1sg
            ti|3|dat 2sg
            mu|3|dat 3m/n
            jej|3|dat 3f
            nám|3|dat 1pl
            vám|3|dat 2pl
            im|3|dat 3pl
            ma|4|acc 1sg
            ťa|4|acc 2sg
            ho|4|acc 3m/n
            ju|4|acc 3f
            nás|4|acc 1pl
            vás|4|acc 2pl
            ich|4|acc 3pl
            """
        ).map { ($0[0], (Int($0[1]) ?? 0, $0[2])) }
    )

    static let prepCasesSk: [String: (gov: String, gloss: String)] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            v|loc (place) / acc (day)|in / on
            vo|loc (place) / acc (day)|in / on
            na|loc (place) / acc (motion)|on / to / at
            z|gen|from / out of
            zo|gen|from / out of
            do|gen|into / to / until
            od|gen|from / since
            bez|gen|without
            u|gen|at (someone’s)
            okolo|gen|around
            počas|gen|during
            blízko|gen|near
            vedľa|gen|next to
            namiesto|gen|instead of
            k|dat|to / toward
            ku|dat|to / toward
            kvôli|dat|because of
            proti|dat|against
            napriek|dat|despite
            pre|acc|for / because of
            cez|acc|through / across
            o|loc (about) / acc (by)|about / at
            pri|loc|near / at
            po|loc (after) / acc (up to)|after / along
            s|ins|with
            so|ins|with
            medzi|ins (loc) / acc (mot)|between
            pod|ins (loc) / acc (mot)|under
            nad|ins (loc) / acc (mot)|above
            pred|ins (loc) / acc (mot)|before / in front of
            za|ins (loc) / acc (for/behind)|behind / for
            """
        ).map { ($0[0], ($0[1], $0[2])) }
    )

    static let closedExactSk: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            som|aux|byť|am / past aux|tense=pres,per=1,num=sg|sk:clitic:wackernagel,sk:tense:PRS
            si|aux|byť|are / refl.dat|tense=pres,per=2,num=sg|sk:clitic:wackernagel,sk:tense:PRS
            je|aux|byť|is|tense=pres,per=3,num=sg|sk:tense:PRS
            sme|aux|byť|are (1pl)|tense=pres,per=1,num=pl|sk:clitic:wackernagel,sk:tense:PRS
            ste|aux|byť|are (2pl/Vy)|tense=pres,per=2,num=pl|sk:clitic:wackernagel,sk:politeness:vykanie
            sú|aux|byť|are (3pl)|tense=pres,per=3,num=pl|sk:tense:PRS
            byť|aux|byť|to be|form=inf|sk:form:NFIN
            bol|aux|byť|was (m.)|tense=past,gen=m,num=sg|sk:tense:PST
            bola|aux|byť|was (f.)|tense=past,gen=f,num=sg|sk:tense:PST
            bolo|aux|byť|was (n.)|tense=past,gen=n,num=sg|sk:tense:PST
            boli|aux|byť|were (pl.)|tense=past,num=pl|sk:tense:PST
            budem|aux|byť|will (1sg)|tense=fut,per=1,num=sg|sk:tense:FUT
            budeš|aux|byť|will (2sg)|tense=fut,per=2,num=sg|sk:tense:FUT
            bude|aux|byť|will (3sg)|tense=fut,per=3,num=sg|sk:tense:FUT
            budeme|aux|byť|will (1pl)|tense=fut,per=1,num=pl|sk:tense:FUT
            budete|aux|byť|will (2pl)|tense=fut,per=2,num=pl|sk:tense:FUT
            budú|aux|byť|will (3pl)|tense=fut,per=3,num=pl|sk:tense:FUT
            by|aux|by|would (cond.)|mood=cond|sk:mood:COND,sk:clitic:wackernagel
            sa|pron|sa|self / each other|case=acc,refl=yes|sk:clitic:wackernagel,sk:pron:core
            ja|pron|ja|I|case=nom,per=1,num=sg|sk:pron:core,sk:case:NOM
            ty|pron|ty|you (sg.)|case=nom,per=2,num=sg|sk:pron:core,sk:case:NOM
            on|pron|on|he|case=nom,per=3,num=sg,gen=m|sk:pron:core,sk:case:NOM
            ona|pron|ona|she|case=nom,per=3,num=sg,gen=f|sk:pron:core,sk:case:NOM
            ono|pron|ono|it|case=nom,per=3,num=sg,gen=n|sk:pron:core,sk:case:NOM
            my|pron|my|we|case=nom,per=1,num=pl|sk:pron:core,sk:case:NOM
            vy|pron|vy|you (pl./formal)|case=nom,per=2,num=pl|sk:politeness:vykanie,sk:pron:core
            oni|pron|oni|they (m.anim.)|case=nom,per=3,num=pl|sk:pron:core,sk:case:NOM
            ony|pron|ony|they (f./n./inan.)|case=nom,per=3,num=pl|sk:pron:core,sk:case:NOM
            ma|pron|ja|me (acc.)|case=acc,per=1,num=sg|sk:clitic:wackernagel,sk:case:ACC
            mňa|pron|ja|me (gen./acc.)|case=gen,per=1,num=sg|sk:pron:core,sk:case:GEN
            mi|pron|ja|to me (dat.)|case=dat,per=1,num=sg|sk:clitic:wackernagel,sk:case:DAT
            mne|pron|ja|to me (dat./loc.)|case=dat,per=1,num=sg|sk:pron:core,sk:case:DAT
            mnou|pron|ja|with me (ins.)|case=ins,per=1,num=sg|sk:pron:core,sk:case:INS
            ťa|pron|ty|you (acc.)|case=acc,per=2,num=sg|sk:clitic:wackernagel,sk:case:ACC
            teba|pron|ty|you (gen./acc.)|case=gen,per=2,num=sg|sk:pron:core,sk:case:GEN
            ti|pron|ty|to you (dat.)|case=dat,per=2,num=sg|sk:clitic:wackernagel,sk:case:DAT
            tebe|pron|ty|to you (dat./loc.)|case=dat,per=2,num=sg|sk:pron:core,sk:case:DAT
            tebou|pron|ty|with you (ins.)|case=ins,per=2,num=sg|sk:pron:core,sk:case:INS
            ho|pron|on|him / it (acc.)|case=acc,per=3,num=sg|sk:clitic:wackernagel,sk:case:ACC
            mu|pron|on|to him / it (dat.)|case=dat,per=3,num=sg|sk:clitic:wackernagel,sk:case:DAT
            jeho|det|jeho|his / its|per=3,num=sg|sk:pron:core
            ju|pron|ona|her (acc.)|case=acc,per=3,num=sg,gen=f|sk:clitic:wackernagel,sk:case:ACC
            jej|pron|ona|her / to her|case=dat,per=3,num=sg,gen=f|sk:pron:core,sk:case:DAT
            ním|pron|on|with him (ins.)|case=ins,per=3,num=sg|sk:pron:core,sk:case:INS
            ňou|pron|ona|with her (ins.)|case=ins,per=3,num=sg|sk:pron:core,sk:case:INS
            nás|pron|my|us (gen./acc.)|case=acc,per=1,num=pl|sk:pron:core,sk:case:ACC
            nám|pron|my|to us (dat.)|case=dat,per=1,num=pl|sk:clitic:wackernagel,sk:case:DAT
            vás|pron|vy|you (pl./Vy acc.)|case=acc,per=2,num=pl|sk:politeness:vykanie,sk:case:ACC
            vám|pron|vy|to you (pl./Vy dat.)|case=dat,per=2,num=pl|sk:politeness:vykanie,sk:case:DAT
            ich|pron|oni|them / their|case=acc,per=3,num=pl|sk:pron:core,sk:case:ACC
            im|pron|oni|to them (dat.)|case=dat,per=3,num=pl|sk:clitic:wackernagel,sk:case:DAT
            to|pron|ten|this / that / it|case=nom,gen=n,num=sg|sk:pron:core
            ten|det|ten|this / that (m.)|case=nom,gen=m,num=sg|sk:pron:core
            tá|det|ten|this / that (f.)|case=nom,gen=f,num=sg|sk:pron:core
            tí|det|ten|those (m.anim.)|case=nom,num=pl|sk:pron:core
            tie|det|ten|those (pl.)|case=nom,num=pl|sk:pron:core
            tento|det|tento|this (m.)|case=nom,gen=m,num=sg|sk:pron:core
            táto|det|tento|this (f.)|case=nom,gen=f,num=sg|sk:pron:core
            toto|det|tento|this (n.)|case=nom,gen=n,num=sg|sk:pron:core
            čo|pron|čo|what / that||sk:pron:core
            kto|pron|kto|who|case=nom|sk:pron:core
            ktorý|det|ktorý|which / who|case=nom,gen=m,num=sg|sk:pron:core
            ktorá|det|ktorý|which / who (f.)|case=nom,gen=f,num=sg|sk:pron:core
            ktoré|det|ktorý|which (n./pl.)|case=nom|sk:pron:core
            svoj|det|svoj|one’s own|case=nom,gen=m|sk:pron:core
            svoju|det|svoj|one’s own (f.acc)|case=acc,gen=f|sk:pron:core,sk:case:ACC
            svoje|det|svoj|one’s own (n./pl.)||sk:pron:core
            môj|det|môj|my|case=nom,gen=m|sk:pron:core
            moja|det|môj|my (f.)|case=nom,gen=f|sk:pron:core
            moje|det|môj|my (n./pl.)||sk:pron:core
            tvoj|det|tvoj|your|case=nom,gen=m|sk:pron:core
            náš|det|náš|our|case=nom,gen=m|sk:pron:core
            váš|det|váš|your (pl./Vy)|case=nom,gen=m|sk:politeness:vykanie,sk:pron:core
            nič|pron|nič|nothing||sk:neg:prefix,sk:pron:core
            nikto|pron|nikto|nobody|case=nom|sk:neg:prefix,sk:pron:core
            nikoho|pron|nikto|nobody (gen/acc)|case=acc|sk:neg:prefix,sk:case:ACC
            všetko|det|všetok|everything|gen=n,num=sg|sk:pron:core
            všetci|det|všetok|everyone (pl.)|num=pl|sk:pron:core
            v|prep|v|in / at|gov_case=loc/acc|sk:prep:core
            vo|prep|v|in / at|gov_case=loc/acc|sk:prep:core
            na|prep|na|on / to / at|gov_case=loc/acc|sk:prep:core
            z|prep|z|from / out of|gov_case=gen|sk:prep:core
            zo|prep|z|from / out of|gov_case=gen|sk:prep:core
            do|prep|do|into / to|gov_case=gen|sk:prep:core
            od|prep|od|from / since|gov_case=gen|sk:prep:core
            bez|prep|bez|without|gov_case=gen|sk:prep:core
            u|prep|u|at / by|gov_case=gen|sk:prep:core
            k|prep|k|to / toward|gov_case=dat|sk:prep:core
            ku|prep|k|to / toward|gov_case=dat|sk:prep:core
            kvôli|prep|kvôli|because of|gov_case=dat|sk:prep:core
            pre|prep|pre|for|gov_case=acc|sk:prep:core
            cez|prep|cez|through / across|gov_case=acc|sk:prep:core
            o|prep|o|about / at|gov_case=loc/acc|sk:prep:core
            pri|prep|pri|near / at|gov_case=loc|sk:prep:core
            po|prep|po|after / along|gov_case=loc/acc|sk:prep:core
            s|prep|s|with|gov_case=ins|sk:prep:core
            so|prep|s|with|gov_case=ins|sk:prep:core
            za|prep|za|behind / for|gov_case=ins/acc|sk:prep:core
            pred|prep|pred|before / in front|gov_case=ins/acc|sk:prep:core
            pod|prep|pod|under|gov_case=ins/acc|sk:prep:core
            nad|prep|nad|above|gov_case=ins/acc|sk:prep:core
            medzi|prep|medzi|between / among|gov_case=ins/acc|sk:prep:core
            proti|prep|proti|against|gov_case=dat|sk:prep:core
            a|conj|a|and||sk:conj:core
            i|conj|i|and / also||sk:conj:core
            ale|conj|ale|but||sk:conj:core
            alebo|conj|alebo|or||sk:conj:core
            ani|part|ani|neither / not even||sk:neg:prefix
            že|conj_sub|že|that||sk:conj:core
            aby|conj_sub|aby|so that / in order to|mood=cond|sk:conj:core,sk:mood:COND
            keď|conj_sub|keď|when / if||sk:conj:core
            ak|conj_sub|ak|if||sk:conj:core
            lebo|conj_sub|lebo|because||sk:conj:core
            pretože|conj_sub|pretože|because||sk:conj:core
            hoci|conj_sub|hoci|although||sk:conj:core
            keby|conj_sub|keby|if (hypothetical)|mood=cond|sk:conj:core,sk:mood:COND
            ako|conj_sub|ako|how / as / like||sk:conj:core
            nie|part|nie|no / not|polarity=neg|sk:neg:prefix
            áno|part|áno|yes||sk:pos:adv
            aj|part|aj|also / too||sk:pos:adv
            už|adv|už|already||sk:pos:adv
            ešte|adv|ešte|still / yet / more||sk:pos:adv
            len|part|len|only / just||sk:pos:adv
            iba|part|iba|only||sk:pos:adv
            veľmi|adv|veľmi|very||sk:pos:adv
            tu|adv|tu|here||sk:pos:adv
            tam|adv|tam|there||sk:pos:adv
            teraz|adv|teraz|now||sk:pos:adv
            dnes|adv|dnes|today||sk:pos:adv
            zajtra|adv|zajtra|tomorrow||sk:pos:adv
            včera|adv|včera|yesterday||sk:pos:adv
            kde|adv|kde|where||sk:pos:adv
            kedy|adv|kedy|when?||sk:pos:adv
            prečo|adv|prečo|why||sk:pos:adv
            tak|adv|tak|so / thus||sk:pos:adv
            dobre|adv|dobre|well / okay||sk:pos:adv
            prosím|verb|prosiť|please / I ask|tense=pres,per=1,num=sg|sk:politeness:vykanie,sk:tense:PRS
            ďakujem|verb|ďakovať|thank you|tense=pres,per=1,num=sg|sk:politeness:vykanie,sk:tense:PRS
            prepáčte|verb|prepáčiť|excuse me (Vy)|mood=imp,per=2,num=pl|sk:politeness:vykanie,sk:mood:IMP
            ahoj|intj|ahoj|hi / bye||sk:pos:adv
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

    static let adjFallbackSk: [FallbackRule] = V2GrammarPackHelper.parseTableRows(
        """
        ého|case=gen,num=sg|gen.sg
        ému|case=dat,num=sg|dat.sg
        ých|case=gen,num=pl|gen/loc.pl
        ými|case=ins,num=pl|ins.pl
        ou|case=ins,gen=f,num=sg|f.ins
        ej|case=gen,gen=f,num=sg|f.gen/dat/loc
        ú|case=acc,gen=f,num=sg|f.acc
        á|case=nom,gen=f,num=sg|f.nom
        é|case=nom,gen=n,num=sg|n.nom
        ím|case=ins,num=sg|ins.sg
        """
    ).map { FallbackRule(suffix: $0[0], features: V2GrammarPackHelper.parseFeatMap($0[1]), label: $0[2], infEnds: []) }

    static let nounFallbackSk: [FallbackRule] = V2GrammarPackHelper.parseTableRows(
        """
        ami|case=ins,num=pl|ins.pl
        och|case=loc,num=pl|loc.pl
        om|case=ins,num=sg|ins/dat
        ovi|case=dat,num=sg,gen=m|m.dat/loc
        ov|case=gen,num=pl|gen.pl
        mi|case=ins,num=pl|ins.pl
        ach|case=loc,num=pl|loc.pl
        ám|case=dat,num=pl|dat.pl
        ou|case=ins,gen=f,num=sg|f.ins
        y|case=gen,num=sg|gen/pl
        u|case=acc,num=sg|acc/dat
        e|case=loc,num=sg|loc/dat
        a|case=gen,num=sg|gen/acc
        i|case=loc,num=sg|loc/nom.pl
        """
    ).map { FallbackRule(suffix: $0[0], features: V2GrammarPackHelper.parseFeatMap($0[1]), label: $0[2], infEnds: []) }

    static let pastFallbackSk: [FallbackRule] = V2GrammarPackHelper.parseTableRows(
        """
        li|tense=past,num=pl|past pl
        la|tense=past,gen=f,num=sg|past f
        lo|tense=past,gen=n,num=sg|past n
        l|tense=past,gen=m,num=sg|past m
        """
    ).map { FallbackRule(suffix: $0[0], features: V2GrammarPackHelper.parseFeatMap($0[1]), label: $0[2], infEnds: []) }

    static let verbFallbackSk: [FallbackRule] = V2GrammarPackHelper.parseTableRows(
        """
        ame|tense=pres,per=1,num=pl|1pl pres|at
        ate|tense=pres,per=2,num=pl|2pl pres|at
        aju|tense=pres,per=3,num=pl|3pl pres|at
        ajte|mood=imp,per=2,num=pl|2pl imp|at
        aj|mood=imp,per=2,num=sg|2sg imp|at
        am|tense=pres,per=1,num=sg|1sg pres|at
        as|tense=pres,per=2,num=sg|2sg pres|at
        ime|tense=pres,per=1,num=pl|1pl pres|it,iet
        ite|tense=pres,per=2,num=pl|2pl pres|it,iet
        im|tense=pres,per=1,num=sg|1sg pres|it,iet
        is|tense=pres,per=2,num=sg|2sg pres|it,iet
        ujeme|tense=pres,per=1,num=pl|1pl pres|ovat
        ujem|tense=pres,per=1,num=sg|1sg pres|ovat
        uju|tense=pres,per=3,num=pl|3pl pres|ovat
        eme|tense=pres,per=1,num=pl|1pl pres|at,et,it
        em|tense=pres,per=1,num=sg|1sg pres|at,et,it
        """
    ).map {
        FallbackRule(
            suffix: $0[0], features: V2GrammarPackHelper.parseFeatMap($0[1]), label: $0[2],
            infEnds: $0[3].split(separator: ",").map(String.init)
        )
    }

    static func foldSk(_ s: String) -> String {
        V2GrammarPackHelper.stripNonSpacingMarks(s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines))
    }

    static func hasRhythmicShorteningSk(_ word: String, pos: String) -> Bool {
        let low = word.lowercased()
        guard low.count >= 4, pos == "adj" || pos == "verb" || pos == "noun" else { return false }
        guard V2GrammarPackHelper.containsMatch(String(low.dropLast()), regex: longVowelRegex) else { return false }
        if longEndings.contains(where: { low.hasSuffix($0) }) { return false }
        return V2GrammarPackHelper.containsMatch(low, regex: rhythmicShortRegex)
    }

    static func humanSkFeats(_ feats: String, aspect: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("NFIN") {
            f["form"] = "inf"
            cards.append("sk:form:NFIN")
        }
        for c in caseCodes where parts.contains(c) {
            f["case"] = c.lowercased()
            cards.append("sk:case:\(c)")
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
            cards.append("sk:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("sk:mood:COND")
        }
        if parts.contains("PST") || parts.contains("V.PTCP") {
            f["tense"] = "past"
            cards.append("sk:tense:PST")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("sk:tense:FUT")
        } else if parts.contains("PRS") {
            if aspect == "pfv" {
                f["tense"] = "fut"
                cards.append("sk:tense:FUT")
            } else {
                f["tense"] = "pres"
                cards.append("sk:tense:PRS")
            }
        }
        if aspect == "pfv" {
            f["asp"] = "pfv"
            cards.append("sk:asp:PFV")
        } else if aspect == "impf" {
            f["asp"] = "impf"
            cards.append("sk:asp:IPFV")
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
        detectCliticChains(tokens: tokens, wordIdxs: wordIdxs, out: &out)
        for (k, wi) in wordIdxs.enumerated() {
            detectTokenConstructions(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
        }
        return out
    }

    private static func detectCliticChains(tokens: [UniversalToken], wordIdxs: [Int], out: inout [ClauseBracket]) {
        var i = 0
        while i < wordIdxs.count {
            if cliticSlotsSk[tokens[wordIdxs[i]].raw.lowercased()] != nil {
                var j = i
                var chain: [Int] = []
                while j < wordIdxs.count && cliticSlotsSk[tokens[wordIdxs[j]].raw.lowercased()] != nil {
                    chain.append(wordIdxs[j])
                    j += 1
                }
                if chain.count >= 2 {
                    let surf = chain.map { tokens[$0].raw }.joined(separator: " ")
                    let slots = chain.map { idx -> String in
                        let r = tokens[idx].raw
                        let desc = cliticSlotsSk[r.lowercased()]?.desc ?? ""
                        return "\(r) (\(desc))"
                    }.joined(separator: " → ")
                    out.append(
                        ClauseBracket(
                            type: "wackernagel_clitic_chain", shortLabel: "clitic chain",
                            label: "Wackernagel 2nd-position clitics (\(surf))", surface: surf,
                            explanation: "Slovak orders slot-2 clitics rigidly: \(slots).",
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
        let p = tok.primary
        let low = tok.raw.lowercased()
        if hasRhythmicShorteningSk(low, pos: p?.pos ?? "") {
            out.append(
                ClauseBracket(
                    type: "rhythmic_shortening", shortLabel: "rytmický zákon",
                    label: "Rhythmic shortening (\(tok.raw))", surface: tok.raw,
                    explanation:
                        "Long stem syllable in “\(tok.raw)” shortens the following inflectional vowel "
                        + "by Slovak’s rhythmic law.",
                    startIdx: wi, endIdx: wi
                )
            )
        }
        if futBudemForms.contains(low) && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            if tokens[wj].primary?.features["form"] == "inf" {
                let pair = "\(tok.raw) \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: "analytic_future_budem", shortLabel: "future",
                        label: "Imperfective future (\(pair))", surface: pair,
                        explanation: "Imperfective verbs form future with budem + infinitive.",
                        startIdx: wi, endIdx: wj
                    )
                )
            }
        }
        if condTriggers.contains(low) {
            detectConditional(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, low: low, out: &out)
        }
        if let prepInfo = prepCasesSk[low], k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            if let pos2 = tokens[wj].primary?.pos, prepObjPos.contains(pos2) {
                let govFirst = V2GrammarPackHelper.beforeFirst(" ", in: prepInfo.gov)
                let pair = "\(tok.raw) \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: "prep_case_gov", shortLabel: "\(low) +\(govFirst)",
                        label: "Preposition \(low) + \(prepInfo.gov) (\(pair))", surface: pair,
                        explanation: "Slovak preposition “\(low)” (\(prepInfo.gloss)) governs \(prepInfo.gov).",
                        startIdx: wi, endIdx: wj
                    )
                )
            }
        }
    }

    private static func detectConditional(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, low: String, out: inout [ClauseBracket]
    ) {
        var hitWj = -1
        if low == "by" && k > 0 && tokens[wordIdxs[k - 1]].primary?.features["tense"] == "past" {
            hitWj = wordIdxs[k - 1]
        } else {
            let maxOff = min(5, wordIdxs.count - k)
            if maxOff > 1 {
                for off in 1..<maxOff {
                    let wj = wordIdxs[k + off]
                    if tokens[wj].primary?.features["tense"] == "past" {
                        hitWj = wj
                        break
                    }
                }
            }
        }
        if hitWj >= 0 {
            let sIdx = min(wi, hitWj)
            let eIdx = max(wi, hitWj)
            let surf =
                hitWj < wi
                ? "\(tokens[hitWj].raw) \(tokens[wi].raw)"
                : "\(tokens[wi].raw) … \(tokens[hitWj].raw)"
            out.append(
                ClauseBracket(
                    type: "conditional_by_clause", shortLabel: "conditional",
                    label: "Conditional / wish (\(surf))", surface: surf,
                    explanation:
                        "“\(tokens[wi].raw)” pairs with the past -l participle (“\(tokens[hitWj].raw)”) "
                        + "for conditional/purpose mood.",
                    startIdx: sIdx, endIdx: eIdx
                )
            )
        }
    }
}
