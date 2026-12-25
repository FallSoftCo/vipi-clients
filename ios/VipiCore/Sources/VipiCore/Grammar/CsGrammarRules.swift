import Foundation

/// Static Czech (`cs`) linguistic tables, Wackernagel 2P clitic & `ne-` negation syntax detectors,
/// `obecná čeština` mappings, and UniMorph feature decoders.
enum CsGrammarRules {
    struct BytSpec: Sendable {
        let pos: String
        let gloss: String
        let features: [String: String]
        let subpos: String
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
    }

    struct NounCaseRule: Sendable {
        let suffix: String
        let reps: [String]
        let label: String
        let cardId: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexCs = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÁČĎÉĚÍŇÓŘŠŤÚŮÝŽáčďéěíňóřšťúůýž0-9]++(?:-[A-Za-zÁČĎÉĚÍŇÓŘŠŤÚŮÝŽáčďéěíňóřšťúůýž0-9]++)*+|[.,!?;:()\[\]"“”„‚«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„‚«»—–…]+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÁČĎÉĚÍŇÓŘŠŤÚŮÝŽáčďéěíňóřšťúůýž]"#)

    static let wackernagelSlot: Set<String> = [
        "jsem", "jsi", "jsme", "jste", "bych", "bys", "by", "bychom", "byste",
        "se", "si", "mi", "ti", "mu", "nam", "vam", "jim", "me", "te", "ho", "ji", "je", "to"
    ]

    static let prepCasesCs: [String: String] = [
        "bez": "genitive", "do": "genitive", "od": "genitive", "ode": "genitive",
        "z": "genitive", "ze": "genitive", "u": "genitive", "kolem": "genitive",
        "vedle": "genitive", "blízko": "genitive", "během": "genitive", "místo": "genitive",
        "kromě": "genitive", "k": "dative", "ke": "dative", "ku": "dative",
        "proti": "dative", "kvůli": "dative", "díky": "dative", "naproti": "dative",
        "pro": "accusative", "přes": "accusative", "skrz": "accusative",
        "v": "locative (in) / acc (day)", "ve": "locative (in) / acc (day)",
        "na": "locative (on/at) / acc (onto/to)", "o": "locative (about) / acc",
        "po": "locative (after/along)", "při": "locative (during/at)",
        "s": "instrumental (with)", "se": "instrumental (with)",
        "před": "instrumental (in front of)", "za": "instrumental (behind) / acc (for/in)",
        "pod": "instrumental (under)", "nad": "instrumental (above)", "mezi": "instrumental (between)"
    ]

    static let bytFormsCs: [String: BytSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            jsem|aux|am / [1sg past aux]|per=1,num=sg,tense=pres|1sg pres/aux
            jsi|aux|are / [2sg past aux]|per=2,num=sg,tense=pres|2sg pres/aux
            je|aux|is|per=3,num=sg,tense=pres|3sg pres
            jsme|aux|are / [1pl past aux]|per=1,num=pl,tense=pres|1pl pres/aux
            jste|aux|are / [2pl past aux]|per=2,num=pl,tense=pres|2pl pres/aux
            jsou|aux|are|per=3,num=pl,tense=pres|3pl pres
            není|aux|is not|per=3,num=sg,tense=pres,neg=yes|3sg pres neg
            nejsem|aux|am not|per=1,num=sg,tense=pres,neg=yes|1sg pres neg
            nejsi|aux|are not|per=2,num=sg,tense=pres,neg=yes|2sg pres neg
            nejsme|aux|are not (we)|per=1,num=pl,tense=pres,neg=yes|1pl pres neg
            nejste|aux|are not (you)|per=2,num=pl,tense=pres,neg=yes|2pl pres neg
            nejsou|aux|are not (they)|per=3,num=pl,tense=pres,neg=yes|3pl pres neg
            byl|aux|was (m.)|tense=past,gen=m,num=sg|past m.sg
            byla|aux|was (f.)|tense=past,gen=f,num=sg|past f.sg
            bylo|aux|was (n.)|tense=past,gen=n,num=sg|past n.sg
            byli|aux|were (m.anim)|tense=past,num=pl|past m.pl
            byly|aux|were (f./m.inan)|tense=past,num=pl|past pl
            nebyl|aux|was not (m.)|tense=past,gen=m,num=sg,neg=yes|past m.sg neg
            nebyla|aux|was not (f.)|tense=past,gen=f,num=sg,neg=yes|past f.sg neg
            nebylo|aux|was not (n.)|tense=past,gen=n,num=sg,neg=yes|past n.sg neg
            nebyli|aux|were not|tense=past,num=pl,neg=yes|past pl neg
            budu|aux|will be / will|per=1,num=sg,tense=fut|1sg fut
            budeš|aux|will be / will|per=2,num=sg,tense=fut|2sg fut
            bude|aux|will be / will|per=3,num=sg,tense=fut|3sg fut
            budeme|aux|will be / will|per=1,num=pl,tense=fut|1pl fut
            budete|aux|will be / will|per=2,num=pl,tense=fut|2pl fut
            budou|aux|will be / will|per=3,num=pl,tense=fut|3pl fut
            nebudu|aux|won’t be / won’t|per=1,num=sg,tense=fut,neg=yes|1sg fut neg
            nebude|aux|won’t be / won’t|per=3,num=sg,tense=fut,neg=yes|3sg fut neg
            bych|aux|would (1sg)|per=1,num=sg,mood=cond|1sg cond
            bys|aux|would (2sg)|per=2,num=sg,mood=cond|2sg cond
            by|aux|would (3rd)|mood=cond|cond
            bychom|aux|would (1pl)|per=1,num=pl,mood=cond|1pl cond
            byste|aux|would (2pl)|per=2,num=pl,mood=cond|2pl cond
            seš|aux|you are (spoken)|per=2,num=sg,tense=pres,register=colloquial|2sg spoken
            být|aux|to be|form=inf|infinitive
            """
        ).map {
            ($0[0], BytSpec(pos: $0[1], gloss: $0[2], features: V2GrammarPackHelper.parseFeatMap($0[3]), subpos: $0[4]))
        }
    )

    static let closedExactCs: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            v|prep|v|in / on|+loc/acc
            ve|prep|v|in / on|+loc/acc
            na|prep|na|on / at / to|+loc/acc
            do|prep|do|into / to|+gen
            z|prep|z|from / out of|+gen
            ze|prep|z|from / out of|+gen
            s|prep|s|with|+ins
            k|prep|k|toward / to|+dat
            ke|prep|k|toward / to|+dat
            ku|prep|k|toward / to|+dat
            o|prep|o|about / by|+loc/acc
            po|prep|po|after / along|+loc
            pro|prep|pro|for|+acc
            za|prep|za|behind / for / in|+ins/acc
            od|prep|od|from / since|+gen
            ode|prep|od|from / since|+gen
            u|prep|u|at / near / by|+gen
            bez|prep|bez|without|+gen
            před|prep|před|before / in front of|+ins/acc
            pod|prep|pod|under|+ins/acc
            nad|prep|nad|above / over|+ins/acc
            mezi|prep|mezi|between / among|+ins/acc
            přes|prep|přes|across / over / via|+acc
            při|prep|při|during / at|+loc
            proti|prep|proti|against|+dat
            kvůli|prep|kvůli|because of|+dat
            kolem|prep|kolem|around / past|+gen
            vedle|prep|vedle|next to|+gen
            během|prep|během|during|+gen
            podle|prep|podle|according to|+gen
            a|conj|a|and|
            i|conj|i|and also / even|
            ale|conj|ale|but|
            nebo|conj|nebo|or|
            ani|conj|ani|neither / not even|
            však|conj|však|however|
            že|conj_sub|že|that|
            když|conj_sub|když|when / if|
            protože|conj_sub|protože|because|
            pokud|conj_sub|pokud|if / as long as|
            jestli|conj_sub|jestli|if / whether|
            než|conj_sub|než|than / before|
            jako|conj_sub|jako|as / like|
            zatímco|conj_sub|zatímco|while / whereas|
            přestože|conj_sub|přestože|although|
            ačkoli|conj_sub|ačkoli|although|
            aby|conj_sub|aby|so that / in order to|cond
            abych|conj_sub|aby|so that I|1sg
            abys|conj_sub|aby|so that you|2sg
            abychom|conj_sub|aby|so that we|1pl
            abyste|conj_sub|aby|so that you (pl)|2pl
            kdyby|conj_sub|kdyby|if (would)|cond
            kdybych|conj_sub|kdyby|if I would|1sg
            kdybys|conj_sub|kdyby|if you would|2sg
            já|pron|já|I|1sg
            on|pron|on|he|3sg m
            ona|pron|on|she|3sg f
            ono|pron|on|it|3sg n
            my|pron|já|we|1pl
            vy|pron|ty|you (formal/pl.)|2pl
            oni|pron|on|they (m.anim)|3pl
            ony|pron|on|they (f./inan)|3pl
            mi|pron|já|to me (clitic)|1sg dat
            mně|pron|já|to me|1sg dat/loc
            mě|pron|já|me|1sg acc/gen
            mnou|pron|já|with me|1sg ins
            tě|pron|ty|you (clitic)|2sg acc
            tobě|pron|ty|to you|2sg dat/loc
            tebe|pron|ty|you (acc/gen)|2sg
            mu|pron|on|to him/it (clitic)|3sg dat
            ho|pron|on|him/it (clitic)|3sg acc
            jej|pron|on|him/it|3sg acc
            jeho|det|jeho|his / its|poss
            jí|pron|on|to her / her|3sg f
            ji|pron|on|her (acc)|3sg f.acc
            její|det|její|her (poss.)|poss
            jejich|det|jejich|their|poss
            něj|pron|on|him (after prep)|3sg m
            něho|pron|on|him (after prep)|3sg m
            ni|pron|on|her (after prep)|3sg f.acc
            ní|pron|on|her (after prep)|3sg f
            nám|pron|já|to us|1pl dat
            nás|pron|já|us|1pl acc/gen
            vám|pron|ty|to you (pl/pol)|2pl dat
            vás|pron|ty|you (pl/pol)|2pl acc/gen
            jim|pron|on|to them|3pl dat
            jich|pron|on|of them|3pl gen
            si|pron|se|for oneself (dat.)|refl dat
            co|pron|co|what|interrog
            kdo|pron|kdo|who|interrog
            nic|pron|nic|nothing|neg
            nikdo|pron|nikdo|nobody|neg
            něco|pron|něco|something|indef
            někdo|pron|někdo|someone|indef
            všechno|det|všechen|everything / all|n
            všichni|det|všechen|everyone / all|pl
            ten|det|ten|that / this (m.)|m
            ta|det|ten|that / this (f.)|f
            to|det|ten|that / it (n.)|n
            ti|pron|ty|to you / those|dat
            ty|pron|ty|you / those|2sg
            tom|det|ten|that (loc.)|loc
            toho|det|ten|that (gen/acc)|gen
            tomu|det|ten|that (dat.)|dat
            tím|det|ten|with/by that|ins
            té|det|ten|that (f.gen/dat/loc)|f
            tu|adv|tu|here / that (f.acc)|
            tento|det|tento|this (m.)|m
            tato|det|tento|this (f.)|f
            toto|det|tento|this (n.)|n
            tohoto|det|tento|this (gen/acc)|gen
            této|det|tento|this (f.)|f
            těchto|det|tento|these (gen/loc)|pl
            tomuto|det|tento|this (dat.)|dat
            tímto|det|tento|with this (ins.)|ins
            tuto|det|tento|this (f.acc)|f.acc
            těmito|det|tento|with these|ins pl
            každý|det|každý|every / each (m.)|m
            každá|det|každý|every (f.)|f
            každé|det|každý|every (n.)|n
            každého|det|každý|every (gen)|gen
            let|noun|rok|years (gen. pl.)|gen pl
            letech|noun|rok|years (loc. pl.)|loc pl
            letům|noun|rok|years (dat. pl.)|dat pl
            lety|noun|rok|years (ins. pl.)|ins pl
            třeba|adv|třeba|for example / maybe / needed|
            až|part|až|until / even / up to|
            tedy|conj|tedy|so / therefore / that is|
            nejlépe|adv|dobře|best|sprl
            nejvíc|adv|více|most|sprl
            nejvíce|adv|více|most|sprl
            největší|adj|velký|biggest / greatest|sprl
            největším|adj|velký|biggest (dat/ins)|sprl
            nejlepší|adj|dobrý|best|sprl
            nejlepších|adj|dobrý|best (gen/loc pl)|sprl
            mám|verb|mít|I have|1sg pres
            máš|verb|mít|you have|2sg pres
            má|verb|mít|has|3sg pres
            máme|verb|mít|we have|1pl pres
            máte|verb|mít|you have (pl/pol)|2pl pres
            mají|verb|mít|they have|3pl pres
            měl|verb|mít|had (m.)|past m
            měla|verb|mít|had (f.)|past f
            mělo|verb|mít|had (n.)|past n
            měli|verb|mít|had (pl.)|past pl
            který|det|který|which / who (m.)|rel
            která|det|který|which / who (f.)|rel
            které|det|který|which / who|rel
            kteří|det|který|who (m.pl)|rel
            kterých|det|který|which (gen/loc pl)|rel
            kterým|det|který|which (dat/ins)|rel
            můj|det|můj|my (m.)|m
            moje|det|můj|my|f/n/pl
            tvůj|det|tvůj|your (m.)|m
            tvoje|det|tvůj|your|
            náš|det|náš|our (m.)|m
            naše|det|náš|our|
            váš|det|váš|your (pl/pol)|m
            vaše|det|váš|your (pl/pol)|
            svůj|det|svůj|one’s own (m.)|refl
            svou|det|svůj|one’s own (f.acc)|refl
            své|det|svůj|one’s own|refl
            svých|det|svůj|one’s own (pl)|refl
            jeden|num|jeden|one (m.)|m
            jedna|num|jeden|one (f.)|f
            jedno|num|jeden|one (n.)|n
            dva|num|dva|two (m.)|m
            dvě|num|dva|two (f./n.)|f/n
            tři|num|tři|three|
            čtyři|num|čtyři|four|
            pět|num|pět|five|
            ne|part|ne|no / not|neg
            ano|part|ano|yes|
            jo|part|jo|yeah (spoken)|coll
            jen|part|jen|only / just|
            už|adv|už|already / anymore|
            ještě|adv|ještě|still / yet / more|
            také|adv|také|also / too|
            taky|adv|taky|also / too (spoken)|coll
            tak|adv|tak|so / thus|
            tam|adv|tam|there|
            tady|adv|tady|here|
            dnes|adv|dnes|today|
            včera|adv|včera|yesterday|
            zítra|adv|zítra|tomorrow|
            teď|adv|teď|now|
            pak|adv|pak|then / afterwards|
            velmi|adv|velmi|very|
            moc|adv|moc|very / too much|
            víc|adv|více|more|comp
            více|adv|více|more|comp
            proč|adv|proč|why|
            kde|adv|kde|where|
            kam|adv|kam|where to|
            kdy|adv|kdy|when|
            jak|adv|jak|how|
            asi|part|asi|probably / about|
            snad|part|snad|hopefully / maybe|
            prý|part|prý|supposedly|
            prej|part|prý|supposedly (spoken)|coll
            prostě|part|prostě|just / simply|coll
            fakt|part|fakt|really / seriously|coll
            jasně|adv|jasně|sure / clearly|coll
            hele|intj|hele|hey / look (spoken)|coll
            ahoj|intj|ahoj|hi / bye|
            čau|intj|čau|hi / bye (casual)|coll
            díky|intj|díky|thanks!|coll
            prosím|intj|prosit|please / you’re welcome|
            půjde|verb|jít|will go|3sg fut
            půjdu|verb|jít|I will go|1sg fut
            půjdeš|verb|jít|you will go|2sg fut
            půjdeme|verb|jít|we will go|1pl fut
            pojedu|verb|jet|I will go (vehicle)|1sg fut
            pojede|verb|jet|will go (vehicle)|3sg fut
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0.count > 4 ? $0[4] : "")) }
    )

    static let obecnaMapCs: [String: (stdLem: String, note: String)] = [
        "dobrej": ("dobrý", "obecná čeština -ý → -ej"),
        "velkej": ("velký", "obecná čeština -ý → -ej"),
        "malej": ("malý", "obecná čeština -ý → -ej"),
        "novej": ("nový", "obecná čeština -ý → -ej"),
        "hezkej": ("hezký", "obecná čeština -ý → -ej"),
        "starej": ("starý", "obecná čeština -ý → -ej"),
        "vokno": ("okno", "obecná čeština prothetic v- before o-"),
        "von": ("on", "obecná čeština prothetic v- before o-"),
        "vona": ("ona", "obecná čeština prothetic v- before o-")
    ]

    static let vocativeHintsCs: [String: (lemma: String, gloss: String)] = [
        "pane": ("pán", "sir / Mr."), "petře": ("Petr", "Petr"), "honzo": ("Honza", "Honza"),
        "doktore": ("doktor", "doctor"), "příteli": ("přítel", "friend"), "kamaráde": ("kamarád", "friend"),
        "evo": ("Eva", "Eva"), "jano": ("Jana", "Jana"), "maminko": ("maminka", "mom"),
        "tati": ("táta", "dad"), "jane": ("Jan", "Jan"), "martine": ("Martin", "Martin")
    ]

    static let adjSuffixesCs: [(suffix: String, label: String, cardId: String)] = [
        ("ého", "gen/acc m/n", "cs:case:GEN"), ("ému", "dat m/n", "cs:case:DAT"),
        ("ými", "ins pl", "cs:case:INS"), ("ých", "gen/loc pl", "cs:case:GEN"),
        ("ým", "dat/ins", "cs:case:INS"), ("ou", "acc/ins f", "cs:case:ACC"),
        ("ej", "m.sg (obecná)", "cs:reg:obecna"), ("é", "f/n/pl", "cs:pos:adj"),
        ("á", "f.sg", "cs:pos:adj"), ("í", "pl/soft", "cs:pos:adj")
    ]

    static let nounCaseFallbacksCs: [NounCaseRule] = [
        NounCaseRule(suffix: "em", reps: ["", "e", "o"], label: "ins sg", cardId: "cs:case:INS"),
        NounCaseRule(suffix: "ovi", reps: ["", "a"], label: "dat/loc m.anim", cardId: "cs:case:DAT"),
        NounCaseRule(suffix: "ům", reps: ["", "o", "a"], label: "dat pl", cardId: "cs:case:DAT"),
        NounCaseRule(suffix: "ech", reps: ["", "o", "a"], label: "loc pl", cardId: "cs:case:LOC"),
        NounCaseRule(suffix: "ách", reps: ["a", ""], label: "loc pl", cardId: "cs:case:LOC"),
        NounCaseRule(suffix: "ami", reps: ["a", ""], label: "ins pl", cardId: "cs:case:INS"),
        NounCaseRule(suffix: "emi", reps: ["e", ""], label: "ins pl", cardId: "cs:case:INS"),
        NounCaseRule(suffix: "ou", reps: ["a", ""], label: "ins f.sg", cardId: "cs:case:INS"),
        NounCaseRule(suffix: "ze", reps: ["ha"], label: "loc/dat (h→z)", cardId: "cs:case:LOC"),
        NounCaseRule(suffix: "ce", reps: ["ka"], label: "loc/dat (k→c)", cardId: "cs:case:LOC"),
        NounCaseRule(suffix: "ře", reps: ["r", "ra"], label: "loc/voc (r→ř)", cardId: "cs:case:LOC"),
        NounCaseRule(suffix: "u", reps: ["a", "", "o"], label: "acc/gen/dat", cardId: "cs:case:ACC"),
        NounCaseRule(suffix: "y", reps: ["a", "", "o"], label: "gen/pl", cardId: "cs:case:GEN"),
        NounCaseRule(suffix: "a", reps: ["", "o"], label: "gen/acc", cardId: "cs:case:GEN"),
        NounCaseRule(suffix: "e", reps: ["a", "", "o"], label: "loc/voc/pl", cardId: "cs:case:LOC"),
        NounCaseRule(suffix: "ě", reps: ["a", "", "o"], label: "loc/dat", cardId: "cs:case:LOC"),
        NounCaseRule(suffix: "i", reps: ["", "e", "a"], label: "loc/dat/pl", cardId: "cs:case:LOC"),
        NounCaseRule(suffix: "í", reps: ["", "e", "a"], label: "gen/loc/ins", cardId: "cs:case:GEN"),
        NounCaseRule(suffix: "ů", reps: ["", "o"], label: "gen pl", cardId: "cs:case:GEN")
    ]

    private static let caseMap: [(String, String, String)] = [
        ("NOM", "nom", "cs:case:NOM"), ("GEN", "gen", "cs:case:GEN"),
        ("DAT", "dat", "cs:case:DAT"), ("ACC", "acc", "cs:case:ACC"),
        ("VOC", "voc", "cs:case:VOC"), ("ESS", "loc", "cs:case:LOC"),
        ("INS", "ins", "cs:case:INS")
    ]
    private static let negConcordWords: Set<String> = [
        "nikdo", "nic", "nikdy", "nikde", "zadny", "zadna", "zadne"
    ]

    static func foldCs(_ s: String) -> String {
        V2GrammarPackHelper.stripNonSpacingMarks(
            s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "’", with: "'")
        )
    }

    static func humanCsFeats(_ feats: String, aspect: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("NFIN") {
            cards.append("cs:form:NFIN")
            if aspect == "pfv" { cards.append("cs:asp:PFV") } else if aspect == "impf" { cards.append("cs:asp:IPFV") }
            f["form"] = "inf"
            if !aspect.isEmpty { f["asp"] = aspect }
            return FeatsResult(
                features: f, cardIds: cards, label: "inf. \(aspect)".trimmingCharacters(in: .whitespaces))
        }
        for (um, out, cid) in caseMap where parts.contains(um) {
            f["case"] = out
            cards.append(cid)
            break
        }
        applyVerbAndAgrFeats(parts: parts, aspect: aspect, f: &f, cards: &cards)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [f["case"] ?? "", f["gen"] ?? "", perNum, f["tense"] ?? "", f["mood"] ?? "", f["asp"] ?? ""]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyVerbAndAgrFeats(
        parts: Set<String>, aspect: String, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("cs:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("cs:mood:COND")
        }
        if parts.contains("V.PTCP") || parts.contains("PST") {
            if parts.contains("PASS") {
                f["form"] = "pass.ptcp"
                cards.append("cs:form:PTCP")
            } else {
                f["tense"] = "past"
                cards.append("cs:tense:PST")
            }
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("cs:tense:FUT")
        } else if parts.contains("PRS") {
            if aspect == "pfv" {
                f["tense"] = "fut"
                cards.append("cs:tense:FUT")
            } else {
                f["tense"] = "pres"
                cards.append("cs:tense:PRS")
            }
        }
        if aspect == "pfv" {
            f["asp"] = "pfv"
            cards.append("cs:asp:PFV")
        } else if aspect == "impf" {
            f["asp"] = "impf"
            cards.append("cs:asp:IPFV")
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

    static func detectConstructions(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        var seen = Set<String>()
        func addCon(_ ctype: String, _ slbl: String, _ lbl: String, _ surf: String, _ expl: String) {
            if seen.insert(ctype).inserted {
                out.append(ClauseBracket(type: ctype, shortLabel: slbl, label: lbl, surface: surf, explanation: expl))
            }
        }
        var i = 0
        while i < wToks.count {
            if isWackernagel(wToks[i]) {
                var j = i + 1
                while j < wToks.count && isWackernagel(wToks[j]) { j += 1 }
                if j - i >= 2 {
                    let cluster = wToks[i..<j].map(\.raw).joined(separator: " ")
                    addCon(
                        "wackernagel_clitics", "2P clitics", "Wackernagel 2nd-position clitic cluster", cluster,
                        "Czech clitics “\(cluster)” lock into clause slot 2 in strict order: aux/cond → se/si → dative → accusative."
                    )
                }
                i = j
            } else {
                i += 1
            }
        }
        let hasNegWord = wToks.contains { negConcordWords.contains(foldCs($0.raw)) }
        for (idx, t) in wToks.enumerated() {
            guard let p = t.primary else { continue }
            let low = t.raw.lowercased()
            if p.features["neg"] == "yes" {
                addCon(
                    "negation_ne", "ne- neg",
                    "Prefixed verb negation (ne-)\(hasNegWord ? " + negative concord" : "")", t.raw,
                    "Czech prefixes ne- directly onto the verb (není for 3sg být) and requires negative concord."
                )
            }
            if p.lemma == "být" && p.features["tense"] == "fut"
                && idx + 1 < wToks.count && wToks[idx + 1].primary?.pos == "verb"
            {
                addCon(
                    "future_impf", "budu + inf", "Imperfective compound future (budu + inf.)",
                    "\(t.raw) \(wToks[idx + 1].raw)",
                    "Uses budu/budeš/bude + imperfective infinitive (never with perfective verbs!)."
                )
            }
            if p.pos == "prep", let prepGov = prepCasesCs[low], idx + 1 < wToks.count {
                addCon(
                    "prep_case", "+\(String(prepGov.prefix(3)))",
                    "Preposition \(t.raw) + \(prepGov)", "\(t.raw) \(wToks[idx + 1].raw)",
                    "“\(t.raw)” governs the \(prepGov) case."
                )
            }
        }
        return out
    }

    private static func isWackernagel(_ t: UniversalToken) -> Bool {
        let pos = t.primary?.pos
        return wackernagelSlot.contains(foldCs(t.raw)) && (pos == "aux" || pos == "pron")
    }
}
