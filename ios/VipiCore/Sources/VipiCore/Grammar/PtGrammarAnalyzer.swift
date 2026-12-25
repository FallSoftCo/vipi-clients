import Foundation

final class PtGrammarAnalyzer {
    private let store: GrammarV2PackStore
    private let paradigmCache = GrammarLRUCache<String, [String: String]>(capacity: 1024)

    private struct RawPiece {
        let kind: String
        let raw: String
        let startUtf16: Int
        let endUtf16: Int
    }

    private struct WordContext {
        let raw: String
        let prevRaw: String
        let nextRaw: String
        let prevPos: String
        let isSentStart: Bool
        let inFutSubjCtx: Bool
        let inPersInfCtx: Bool
    }

    private struct ContrSpec: Sendable {
        let p1: String
        let p2: String
        let gloss: String
        let cardId: String
        let features: [String: String]
    }

    private struct ColloqSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
        let features: [String: String]
        let cardId: String
    }

    private struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
    }

    private static let tokenRegex = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÀ-ÖØ-öø-ÿ0-9][A-Za-zÀ-ÖØ-öø-ÿ0-9\p{Mn}]*+(?:-[A-Za-zÀ-ÖØ-öø-ÿ0-9][A-Za-zÀ-ÖØ-öø-ÿ0-9\p{Mn}]*+)*+|[.,!?;:()\[\]"“”«»—–…]+|\s+|."#,
        options: [.dotMatchesLineSeparators]
    )
    private static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–…]+$"#)
    private static let ptLetterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÀ-ÖØ-öø-ÿ]"#)
    private static let clauseBreakChars: Set<Character> = [",", ";", ".", "!", "?", ":"]

    private static let par1sPres: Set<String> = ["V", "IND", "PRS", "1", "SG"]
    private static let par3sPres: Set<String> = ["V", "IND", "PRS", "3", "SG"]
    private static let par1sPret: Set<String> = ["V", "IND", "PST", "PFV", "1", "SG"]
    private static let par1pPersInf: Set<String> = ["V", "NFIN", "1", "PL"]
    private static let par3sFutSbjv: Set<String> = ["V", "SBJV", "FUT", "3", "SG"]
    private static let parPtcp: Set<String> = ["V.PTCP", "PST", "MASC", "SG"]

    private static let verbLookalikeHints: Set<String> = [
        "e", "foi", "era", "esta", "estou", "ta", "to", "tem", "ha", "vai", "vou", "pode",
        "quer", "disse", "fez", "deu", "liga", "avisa", "ajuda"
    ]
    private static let negCardWords: Set<String> = [
        "não", "nao", "nunca", "jamais", "nada", "ninguém", "ninguem", "nem"
    ]
    private static let procliticProns: Set<String> = ["me", "te", "se", "lhe", "lhes", "nos", "vos"]
    private static let posDefaultCard: [String: String] = [
        "pron": "pt:pron:address", "det": "pt:det:core", "prep": "pt:prep:core",
        "conj": "pt:conj:core", "conj_sub": "pt:conj:core", "adj": "pt:pos:adj",
        "adv": "pt:pos:adv", "part": "pt:pos:adv", "intj": "pt:pos:adv",
        "num": "pt:pos:num_propn", "propn": "pt:pos:num_propn"
    ]
    private static let loLaClitics: Set<String> = ["lo", "la", "los", "las"]
    private static let nasalClitics: Set<String> = ["no", "na", "nos", "nas"]
    private static let nosCliticPrev: Set<String> = ["que", "nao", "ja", "nunca", "para", "sem", "vai", "vou"]
    private static let auxLemmas: Set<String> = ["ser", "estar", "ter", "haver"]
    private static let serEstarFicar: Set<String> = ["ser", "estar", "ficar"]
    private static let relPronNext: Set<String> = ["que", "qual", "quais"]
    private static let objPronPrev: Set<String> = ["nao", "que", "ja", "nunca", "quem", "se", "como", "quando"]
    private static let comoPrepPrev: Set<String> = ["assim", "bem", "tal"]
    private static let queRelPrevPos: Set<String> = ["noun", "propn", "pron"]
    private static let queRelPrevWords: Set<String> = ["o", "a", "os", "as", "aquilo", "algo", "nada", "tudo", "quem"]
    private static let qualSgPrev: Set<String> = ["o", "a", "no", "na", "do", "da", "pelo", "pela", "ao"]
    private static let qualPlPrev: Set<String> = ["os", "as", "nos", "nas", "dos", "das", "pelos", "pelas", "aos"]
    private static let closedTenseCardTags: [(String, String)] = [
        ("subj", "pt:mood:SBJV"), ("pret", "pt:tense:PST_PFV"), ("impf", "pt:tense:PST_IPFV"),
        ("fut", "pt:tense:FUT"), ("pres", "pt:tense:PRS")
    ]
    private static let detPrev: Set<String> = [
        "o", "a", "os", "as", "um", "uma", "uns", "umas", "do", "da", "dos", "das", "no",
        "na", "nos", "nas", "ao", "aos", "pelo", "pela", "meu", "minha", "seu", "sua",
        "nosso", "nossa", "este", "esta", "esse", "essa", "aquele", "aquela", "cada",
        "muito", "muita", "muitos", "muitas", "outro", "outra", "outros", "outras"
    ]
    private static let prepNonInfPrev: Set<String> = [
        "de", "em", "por", "para", "com", "sem", "sobre", "entre", "ate", "desde", "durante", "contra"
    ]
    private static let nomLexPos: Set<String> = ["noun", "adj", "num"]
    private static let closedLexPos: Set<String> = ["prep", "conj", "det", "pron", "adv", "intj", "num"]
    private static let dimSuffixes = ["inhos", "inhas", "inho", "inha"]
    private static let dimBasePos: Set<String> = ["noun", "adj", "adv"]
    private static let plIsEndings = ["ais", "eis", "ois", "uis"]
    private static let persInfTriggers: Set<String> = [
        "para", "pra", "por", "sem", "ate", "ao", "de", "antes", "depois", "apesar",
        "importante", "melhor", "bom", "preciso"
    ]
    private static let persInfConstrTriggers: Set<String> = [
        "para", "pra", "por", "sem", "ao", "antes", "depois", "apesar"
    ]
    private static let accentStrictRegisters: [String: String] = ["pa": "pá", "ne": "né", "ta": "tá", "to": "tô"]
    private static let sentStartPunct: Set<String> = [".", "!", "?", "«", "\"", "“"]
    private static let brProclisisClitics: Set<String> = ["me", "te", "se", "lhe", "lhes", "nos"]
    private static let brProclisisPrev: Set<String> = ["eu", "voce", "ele", "ela", "a gente", "vou", "vai", "vamos"]
    private static let terPresNorms: Set<String> = ["tenho", "tens", "tem", "temos", "têm"]

    private static let cliticGloss: [String: String] = [
        "me": "me / to me", "te": "you / to you", "se": "self / each other",
        "lhe": "to him/her/you", "lhes": "to them/you", "nos": "us / to us",
        "vos": "you all", "o": "him / it", "a": "her / it", "os": "them (m.)",
        "as": "them (f.)", "lo": "him / it", "la": "her / it", "los": "them (m.)",
        "las": "them (f.)", "no": "him / it", "na": "her / it", "nas": "them (f.)"
    ]
    private static let mesoEndings: [String: (label: String, code: String)] = [
        "ei": ("1sg fut", "FUT"), "ás": ("2sg fut", "FUT"), "á": ("3sg fut", "FUT"),
        "emos": ("1pl fut", "FUT"), "eis": ("2pl fut", "FUT"), "ão": ("3pl fut", "FUT"),
        "ia": ("1/3sg cond", "COND"), "ias": ("2sg cond", "COND"),
        "íamos": ("1pl cond", "COND"), "íeis": ("2pl cond", "COND"), "iam": ("3pl cond", "COND")
    ]
    private static let mesoIrregStems: [String: String] = ["dir": "dizer", "far": "fazer", "trar": "trazer"]
    private static let irregFutSubjLemmas: [String: String] = [
        "for": "ser", "fores": "ser", "formos": "ser", "fordes": "ser", "forem": "ser",
        "estiver": "estar", "estiveres": "estar", "estivermos": "estar", "estiverem": "estar",
        "tiver": "ter", "tiveres": "ter", "tivermos": "ter", "tiverem": "ter",
        "houver": "haver", "houverem": "haver",
        "fizer": "fazer", "fizeres": "fazer", "fizermos": "fazer", "fizerem": "fazer",
        "disser": "dizer", "disseres": "dizer", "dissermos": "dizer", "disserem": "dizer",
        "trouxer": "trazer", "trouxermos": "trazer", "trouxerem": "trazer",
        "vier": "vir", "vieres": "vir", "viermos": "vir", "vierem": "vir",
        "puder": "poder", "puderes": "poder", "pudermos": "poder", "puderem": "poder",
        "quiser": "querer", "quiseres": "querer", "quisermos": "querer", "quiserem": "querer",
        "souber": "saber", "souberes": "saber", "soubermos": "saber", "souberem": "saber",
        "couber": "caber", "pusermos": "pôr", "puser": "pôr", "puserem": "pôr"
    ]
    private static let colloqPt: [String: ColloqSpec] = [
        "tô": ColloqSpec(
            pos: "aux", lemma: "estar", gloss: "I’m (estou)", subpos: "1sg pres (spoken)",
            features: ["per": "1", "num": "sg", "tense": "pres", "register": "colloquial"], cardId: "pt:estar"
        ),
        "tá": ColloqSpec(
            pos: "aux", lemma: "estar", gloss: "is / okay (está)", subpos: "3sg pres (spoken)",
            features: ["per": "3", "num": "sg", "tense": "pres", "register": "colloquial"], cardId: "pt:estar"
        ),
        "tava": ColloqSpec(
            pos: "aux", lemma: "estar", gloss: "was (estava)", subpos: "1/3sg impf (spoken)",
            features: ["num": "sg", "tense": "impf", "register": "colloquial"], cardId: "pt:estar"
        ),
        "pra": ColloqSpec(
            pos: "prep", lemma: "para", gloss: "for / to (para)", subpos: "spoken contr.",
            features: ["register": "colloquial"], cardId: "pt:prep:core"
        ),
        "né": ColloqSpec(
            pos: "part", lemma: "não é", gloss: "right? (não é?)", subpos: "tag",
            features: ["register": "colloquial"], cardId: "pt:neg:nao"
        ),
        "cadê": ColloqSpec(
            pos: "adv", lemma: "cadê", gloss: "where is…?", subpos: "BR spoken",
            features: ["register": "BR"], cardId: "pt:pos:adv"
        )
    ]
    private static let aPrepPrev: Set<String> = [
        "ir", "vou", "vai", "vamos", "estou", "esta", "estava", "chegar", "chegou", "voltar", "voltou",
        "obrigado", "obrigada", "comecar", "comecou", "continuar", "passou", "passar", "devido", "gracas",
        "quanto", "ate", "para", "frente", "relacao", "ajudar", "ajudou", "levar", "levou", "obrigar",
        "obrigou", "referente", "acesso", "direito", "apoio"
    ]
    private static let aPrepNext: Set<String> = [
        "partir", "fim", "respeito", "cerca", "longo", "curto", "tempo", "pe", "bordo", "ele", "ela",
        "eles", "elas", "voce", "voces", "mim", "ti", "si", "nos", "quem", "todos", "todas", "tudo",
        "isso", "isto", "aquilo", "cada", "qual", "quais", "seu", "seus", "meu", "meus", "nosso",
        "nossos", "um", "uns", "este", "estes", "esse", "esses", "aquele", "aqueles", "outro", "outros",
        "algum", "alguns", "nenhum"
    ]
    private static let contrPt: [String: ContrSpec] = [
        "do": ContrSpec(
            p1: "de", p2: "o", gloss: "of/from the (m.)", cardId: "pt:contr:de", features: ["gen": "m", "num": "sg"]),
        "da": ContrSpec(
            p1: "de", p2: "a", gloss: "of/from the (f.)", cardId: "pt:contr:de", features: ["gen": "f", "num": "sg"]),
        "dos": ContrSpec(
            p1: "de", p2: "os", gloss: "of/from the (m.pl.)", cardId: "pt:contr:de", features: ["gen": "m", "num": "pl"]
        ),
        "das": ContrSpec(
            p1: "de", p2: "as", gloss: "of/from the (f.pl.)", cardId: "pt:contr:de", features: ["gen": "f", "num": "pl"]
        ),
        "dum": ContrSpec(
            p1: "de", p2: "um", gloss: "of a (m.)", cardId: "pt:contr:de", features: ["gen": "m", "num": "sg"]),
        "duma": ContrSpec(
            p1: "de", p2: "uma", gloss: "of a (f.)", cardId: "pt:contr:de", features: ["gen": "f", "num": "sg"]),
        "duns": ContrSpec(
            p1: "de", p2: "uns", gloss: "of some (m.)", cardId: "pt:contr:de", features: ["gen": "m", "num": "pl"]),
        "dumas": ContrSpec(
            p1: "de", p2: "umas", gloss: "of some (f.)", cardId: "pt:contr:de", features: ["gen": "f", "num": "pl"]),
        "dele": ContrSpec(
            p1: "de", p2: "ele", gloss: "his / of him", cardId: "pt:contr:de",
            features: ["gen": "m", "num": "sg", "per": "3"]),
        "dela": ContrSpec(
            p1: "de", p2: "ela", gloss: "her / of her", cardId: "pt:contr:de",
            features: ["gen": "f", "num": "sg", "per": "3"]),
        "deles": ContrSpec(
            p1: "de", p2: "eles", gloss: "their (m.) / of them", cardId: "pt:contr:de",
            features: ["gen": "m", "num": "pl", "per": "3"]),
        "delas": ContrSpec(
            p1: "de", p2: "elas", gloss: "their (f.) / of them", cardId: "pt:contr:de",
            features: ["gen": "f", "num": "pl", "per": "3"]),
        "deste": ContrSpec(
            p1: "de", p2: "este", gloss: "of this (m.)", cardId: "pt:contr:de", features: ["gen": "m", "num": "sg"]),
        "desta": ContrSpec(
            p1: "de", p2: "esta", gloss: "of this (f.)", cardId: "pt:contr:de", features: ["gen": "f", "num": "sg"]),
        "destes": ContrSpec(
            p1: "de", p2: "estes", gloss: "of these (m.)", cardId: "pt:contr:de", features: ["gen": "m", "num": "pl"]),
        "destas": ContrSpec(
            p1: "de", p2: "estas", gloss: "of these (f.)", cardId: "pt:contr:de", features: ["gen": "f", "num": "pl"]),
        "disto": ContrSpec(p1: "de", p2: "isto", gloss: "of this", cardId: "pt:contr:de", features: ["num": "sg"]),
        "desse": ContrSpec(
            p1: "de", p2: "esse", gloss: "of that (m.)", cardId: "pt:contr:de", features: ["gen": "m", "num": "sg"]),
        "dessa": ContrSpec(
            p1: "de", p2: "essa", gloss: "of that (f.)", cardId: "pt:contr:de", features: ["gen": "f", "num": "sg"]),
        "desses": ContrSpec(
            p1: "de", p2: "esses", gloss: "of those (m.)", cardId: "pt:contr:de", features: ["gen": "m", "num": "pl"]),
        "dessas": ContrSpec(
            p1: "de", p2: "essas", gloss: "of those (f.)", cardId: "pt:contr:de", features: ["gen": "f", "num": "pl"]),
        "disso": ContrSpec(p1: "de", p2: "isso", gloss: "of that", cardId: "pt:contr:de", features: ["num": "sg"]),
        "daquele": ContrSpec(
            p1: "de", p2: "aquele", gloss: "of that (over there, m.)", cardId: "pt:contr:de",
            features: ["gen": "m", "num": "sg"]),
        "daquela": ContrSpec(
            p1: "de", p2: "aquela", gloss: "of that (over there, f.)", cardId: "pt:contr:de",
            features: ["gen": "f", "num": "sg"]),
        "daqueles": ContrSpec(
            p1: "de", p2: "aqueles", gloss: "of those (m.)", cardId: "pt:contr:de", features: ["gen": "m", "num": "pl"]),
        "daquelas": ContrSpec(
            p1: "de", p2: "aquelas", gloss: "of those (f.)", cardId: "pt:contr:de", features: ["gen": "f", "num": "pl"]),
        "daquilo": ContrSpec(p1: "de", p2: "aquilo", gloss: "of that", cardId: "pt:contr:de", features: ["num": "sg"]),
        "daqui": ContrSpec(p1: "de", p2: "aqui", gloss: "from here", cardId: "pt:contr:de", features: [:]),
        "daí": ContrSpec(p1: "de", p2: "aí", gloss: "from there / so then", cardId: "pt:contr:de", features: [:]),
        "dali": ContrSpec(p1: "de", p2: "ali", gloss: "from over there", cardId: "pt:contr:de", features: [:]),
        "no": ContrSpec(
            p1: "em", p2: "o", gloss: "in/on the (m.)", cardId: "pt:contr:em", features: ["gen": "m", "num": "sg"]),
        "na": ContrSpec(
            p1: "em", p2: "a", gloss: "in/on the (f.)", cardId: "pt:contr:em", features: ["gen": "f", "num": "sg"]),
        "nas": ContrSpec(
            p1: "em", p2: "as", gloss: "in/on the (f.pl.)", cardId: "pt:contr:em", features: ["gen": "f", "num": "pl"]),
        "num": ContrSpec(
            p1: "em", p2: "um", gloss: "in a (m.)", cardId: "pt:contr:em", features: ["gen": "m", "num": "sg"]),
        "numa": ContrSpec(
            p1: "em", p2: "uma", gloss: "in a (f.)", cardId: "pt:contr:em", features: ["gen": "f", "num": "sg"]),
        "nuns": ContrSpec(
            p1: "em", p2: "uns", gloss: "in some (m.)", cardId: "pt:contr:em", features: ["gen": "m", "num": "pl"]),
        "numas": ContrSpec(
            p1: "em", p2: "umas", gloss: "in some (f.)", cardId: "pt:contr:em", features: ["gen": "f", "num": "pl"]),
        "nele": ContrSpec(
            p1: "em", p2: "ele", gloss: "in/on him/it", cardId: "pt:contr:em",
            features: ["gen": "m", "num": "sg", "per": "3"]),
        "nela": ContrSpec(
            p1: "em", p2: "ela", gloss: "in/on her/it", cardId: "pt:contr:em",
            features: ["gen": "f", "num": "sg", "per": "3"]),
        "neles": ContrSpec(
            p1: "em", p2: "eles", gloss: "in/on them (m.)", cardId: "pt:contr:em",
            features: ["gen": "m", "num": "pl", "per": "3"]),
        "nelas": ContrSpec(
            p1: "em", p2: "elas", gloss: "in/on them (f.)", cardId: "pt:contr:em",
            features: ["gen": "f", "num": "pl", "per": "3"]),
        "neste": ContrSpec(
            p1: "em", p2: "este", gloss: "in this (m.)", cardId: "pt:contr:em", features: ["gen": "m", "num": "sg"]),
        "nesta": ContrSpec(
            p1: "em", p2: "esta", gloss: "in this (f.)", cardId: "pt:contr:em", features: ["gen": "f", "num": "sg"]),
        "nestes": ContrSpec(
            p1: "em", p2: "estes", gloss: "in these (m.)", cardId: "pt:contr:em", features: ["gen": "m", "num": "pl"]),
        "nestas": ContrSpec(
            p1: "em", p2: "estas", gloss: "in these (f.)", cardId: "pt:contr:em", features: ["gen": "f", "num": "pl"]),
        "nisto": ContrSpec(p1: "em", p2: "isto", gloss: "in this", cardId: "pt:contr:em", features: ["num": "sg"]),
        "nesse": ContrSpec(
            p1: "em", p2: "esse", gloss: "in that (m.)", cardId: "pt:contr:em", features: ["gen": "m", "num": "sg"]),
        "nessa": ContrSpec(
            p1: "em", p2: "essa", gloss: "in that (f.)", cardId: "pt:contr:em", features: ["gen": "f", "num": "sg"]),
        "nesses": ContrSpec(
            p1: "em", p2: "esses", gloss: "in those (m.)", cardId: "pt:contr:em", features: ["gen": "m", "num": "pl"]),
        "nessas": ContrSpec(
            p1: "em", p2: "essas", gloss: "in those (f.)", cardId: "pt:contr:em", features: ["gen": "f", "num": "pl"]),
        "nisso": ContrSpec(p1: "em", p2: "isso", gloss: "in that", cardId: "pt:contr:em", features: ["num": "sg"]),
        "naquele": ContrSpec(
            p1: "em", p2: "aquele", gloss: "in that (over there, m.)", cardId: "pt:contr:em",
            features: ["gen": "m", "num": "sg"]),
        "naquela": ContrSpec(
            p1: "em", p2: "aquela", gloss: "in that (over there, f.)", cardId: "pt:contr:em",
            features: ["gen": "f", "num": "sg"]),
        "naqueles": ContrSpec(
            p1: "em", p2: "aqueles", gloss: "in those (m.)", cardId: "pt:contr:em", features: ["gen": "m", "num": "pl"]),
        "naquelas": ContrSpec(
            p1: "em", p2: "aquelas", gloss: "in those (f.)", cardId: "pt:contr:em", features: ["gen": "f", "num": "pl"]),
        "naquilo": ContrSpec(p1: "em", p2: "aquilo", gloss: "in that", cardId: "pt:contr:em", features: ["num": "sg"]),
        "ao": ContrSpec(
            p1: "a", p2: "o", gloss: "to/at the (m.)", cardId: "pt:contr:a_crase", features: ["gen": "m", "num": "sg"]),
        "aos": ContrSpec(
            p1: "a", p2: "os", gloss: "to/at the (m.pl.)", cardId: "pt:contr:a_crase",
            features: ["gen": "m", "num": "pl"]),
        "à": ContrSpec(
            p1: "a", p2: "a", gloss: "to/at the (f., crase)", cardId: "pt:contr:a_crase",
            features: ["gen": "f", "num": "sg", "crase": "yes"]),
        "às": ContrSpec(
            p1: "a", p2: "as", gloss: "to/at the (f.pl., crase)", cardId: "pt:contr:a_crase",
            features: ["gen": "f", "num": "pl", "crase": "yes"]),
        "àquele": ContrSpec(
            p1: "a", p2: "aquele", gloss: "to that (m., crase)", cardId: "pt:contr:a_crase",
            features: ["gen": "m", "num": "sg", "crase": "yes"]),
        "àquela": ContrSpec(
            p1: "a", p2: "aquela", gloss: "to that (f., crase)", cardId: "pt:contr:a_crase",
            features: ["gen": "f", "num": "sg", "crase": "yes"]),
        "àqueles": ContrSpec(
            p1: "a", p2: "aqueles", gloss: "to those (m., crase)", cardId: "pt:contr:a_crase",
            features: ["gen": "m", "num": "pl", "crase": "yes"]),
        "àquelas": ContrSpec(
            p1: "a", p2: "aquelas", gloss: "to those (f., crase)", cardId: "pt:contr:a_crase",
            features: ["gen": "f", "num": "pl", "crase": "yes"]),
        "àquilo": ContrSpec(
            p1: "a", p2: "aquilo", gloss: "to that (crase)", cardId: "pt:contr:a_crase",
            features: ["num": "sg", "crase": "yes"]),
        "pelo": ContrSpec(
            p1: "por", p2: "o", gloss: "by/through the (m.)", cardId: "pt:contr:por",
            features: ["gen": "m", "num": "sg"]),
        "pela": ContrSpec(
            p1: "por", p2: "a", gloss: "by/through the (f.)", cardId: "pt:contr:por",
            features: ["gen": "f", "num": "sg"]),
        "pelos": ContrSpec(
            p1: "por", p2: "os", gloss: "by/through the (m.pl.)", cardId: "pt:contr:por",
            features: ["gen": "m", "num": "pl"]),
        "pelas": ContrSpec(
            p1: "por", p2: "as", gloss: "by/through the (f.pl.)", cardId: "pt:contr:por",
            features: ["gen": "f", "num": "pl"]),
        "pro": ContrSpec(
            p1: "para", p2: "o", gloss: "to/for the (spoken)", cardId: "pt:prep:core",
            features: ["gen": "m", "num": "sg", "register": "colloquial"]),
        "pros": ContrSpec(
            p1: "para", p2: "os", gloss: "to/for the (spoken)", cardId: "pt:prep:core",
            features: ["gen": "m", "num": "pl", "register": "colloquial"]),
        "pras": ContrSpec(
            p1: "para", p2: "as", gloss: "to/for the (spoken)", cardId: "pt:prep:core",
            features: ["gen": "f", "num": "pl", "register": "colloquial"])
    ]
    private static let closedStatic: [String: ClosedSpec] = [
        "e": ClosedSpec(pos: "conj", lemma: "e", gloss: "and", subpos: ""),
        "é": ClosedSpec(pos: "aux", lemma: "ser", gloss: "is", subpos: "3s pres"),
        "são": ClosedSpec(pos: "aux", lemma: "ser", gloss: "are", subpos: "3p pres"),
        "sou": ClosedSpec(pos: "aux", lemma: "ser", gloss: "am", subpos: "1s pres"),
        "foi": ClosedSpec(pos: "aux", lemma: "ser", gloss: "was / went", subpos: "3s pret"),
        "foram": ClosedSpec(pos: "aux", lemma: "ser", gloss: "were / went", subpos: "3p pret"),
        "era": ClosedSpec(pos: "aux", lemma: "ser", gloss: "was (impf.)", subpos: "1/3s impf"),
        "seja": ClosedSpec(pos: "aux", lemma: "ser", gloss: "be (subj.)", subpos: "1/3s subj"),
        "será": ClosedSpec(pos: "aux", lemma: "ser", gloss: "will be", subpos: "3s fut"),
        "está": ClosedSpec(pos: "aux", lemma: "estar", gloss: "is (state/loc)", subpos: "3s pres"),
        "estou": ClosedSpec(pos: "aux", lemma: "estar", gloss: "am (state/loc)", subpos: "1s pres"),
        "estão": ClosedSpec(pos: "aux", lemma: "estar", gloss: "are (state/loc)", subpos: "3p pres"),
        "estava": ClosedSpec(pos: "aux", lemma: "estar", gloss: "was (state/loc)", subpos: "1/3s impf"),
        "tem": ClosedSpec(pos: "verb", lemma: "ter", gloss: "has / there is", subpos: "3s pres"),
        "têm": ClosedSpec(pos: "verb", lemma: "ter", gloss: "have (pl.)", subpos: "3p pres"),
        "tenho": ClosedSpec(pos: "verb", lemma: "ter", gloss: "I have", subpos: "1s pres"),
        "tinha": ClosedSpec(pos: "verb", lemma: "ter", gloss: "had", subpos: "1/3s impf"),
        "há": ClosedSpec(pos: "verb", lemma: "haver", gloss: "there is / ago", subpos: "3s pres"),
        "de": ClosedSpec(pos: "prep", lemma: "de", gloss: "of / from", subpos: ""),
        "em": ClosedSpec(pos: "prep", lemma: "em", gloss: "in / on / at", subpos: ""),
        "para": ClosedSpec(pos: "prep", lemma: "para", gloss: "for / to", subpos: ""),
        "por": ClosedSpec(pos: "prep", lemma: "por", gloss: "by / through / for", subpos: ""),
        "com": ClosedSpec(pos: "prep", lemma: "com", gloss: "with", subpos: ""),
        "sem": ClosedSpec(pos: "prep", lemma: "sem", gloss: "without", subpos: ""),
        "até": ClosedSpec(pos: "prep", lemma: "até", gloss: "until / even", subpos: ""),
        "entre": ClosedSpec(pos: "prep", lemma: "entre", gloss: "between / among", subpos: ""),
        "sobre": ClosedSpec(pos: "prep", lemma: "sobre", gloss: "about / on", subpos: ""),
        "desde": ClosedSpec(pos: "prep", lemma: "desde", gloss: "since / from", subpos: ""),
        "durante": ClosedSpec(pos: "prep", lemma: "durante", gloss: "during", subpos: ""),
        "contra": ClosedSpec(pos: "prep", lemma: "contra", gloss: "against", subpos: ""),
        "mas": ClosedSpec(pos: "conj", lemma: "mas", gloss: "but", subpos: ""),
        "mais": ClosedSpec(pos: "adv", lemma: "mais", gloss: "more / most", subpos: ""),
        "ou": ClosedSpec(pos: "conj", lemma: "ou", gloss: "or", subpos: ""),
        "não": ClosedSpec(pos: "adv", lemma: "não", gloss: "not / no", subpos: "neg"),
        "já": ClosedSpec(pos: "adv", lemma: "já", gloss: "already / right now", subpos: ""),
        "ainda": ClosedSpec(pos: "adv", lemma: "ainda", gloss: "still / yet", subpos: ""),
        "muito": ClosedSpec(pos: "adv", lemma: "muito", gloss: "very / much", subpos: ""),
        "bem": ClosedSpec(pos: "adv", lemma: "bem", gloss: "well / very", subpos: ""),
        "também": ClosedSpec(pos: "adv", lemma: "também", gloss: "also / too", subpos: ""),
        "então": ClosedSpec(pos: "adv", lemma: "então", gloss: "then / so", subpos: ""),
        "assim": ClosedSpec(pos: "adv", lemma: "assim", gloss: "thus / like this", subpos: ""),
        "agora": ClosedSpec(pos: "adv", lemma: "agora", gloss: "now", subpos: ""),
        "cerca": ClosedSpec(pos: "adv", lemma: "cerca", gloss: "about / roughly (cerca de)", subpos: ""),
        "vezes": ClosedSpec(pos: "noun", lemma: "vez", gloss: "times", subpos: "f.pl"),
        "cada": ClosedSpec(pos: "det", lemma: "cada", gloss: "each / every", subpos: ""),
        "dois": ClosedSpec(pos: "num", lemma: "dois", gloss: "two (m.)", subpos: "m"),
        "duas": ClosedSpec(pos: "num", lemma: "dois", gloss: "two (f.)", subpos: "f"),
        "três": ClosedSpec(pos: "num", lemma: "três", gloss: "three", subpos: ""),
        "quatro": ClosedSpec(pos: "num", lemma: "quatro", gloss: "four", subpos: ""),
        "cinco": ClosedSpec(pos: "num", lemma: "cinco", gloss: "five", subpos: ""),
        "seis": ClosedSpec(pos: "num", lemma: "seis", gloss: "six", subpos: ""),
        "sete": ClosedSpec(pos: "num", lemma: "sete", gloss: "seven", subpos: ""),
        "oito": ClosedSpec(pos: "num", lemma: "oito", gloss: "eight", subpos: ""),
        "nove": ClosedSpec(pos: "num", lemma: "nove", gloss: "nine", subpos: ""),
        "dez": ClosedSpec(pos: "num", lemma: "dez", gloss: "ten", subpos: ""),
        "cem": ClosedSpec(pos: "num", lemma: "cem", gloss: "one hundred", subpos: ""),
        "mil": ClosedSpec(pos: "num", lemma: "mil", gloss: "thousand", subpos: ""),
        "quando": ClosedSpec(pos: "conj_sub", lemma: "quando", gloss: "when", subpos: ""),
        "embora": ClosedSpec(pos: "conj_sub", lemma: "embora", gloss: "although", subpos: ""),
        "porque": ClosedSpec(pos: "conj_sub", lemma: "porque", gloss: "because", subpos: ""),
        "um": ClosedSpec(pos: "det", lemma: "um", gloss: "a / one (m.)", subpos: "m"),
        "uma": ClosedSpec(pos: "det", lemma: "um", gloss: "a / one (f.)", subpos: "f"),
        "uns": ClosedSpec(pos: "det", lemma: "um", gloss: "some (m.)", subpos: "m.pl"),
        "umas": ClosedSpec(pos: "det", lemma: "um", gloss: "some (f.)", subpos: "f.pl"),
        "meu": ClosedSpec(pos: "det", lemma: "meu", gloss: "my (m.)", subpos: "m"),
        "minha": ClosedSpec(pos: "det", lemma: "meu", gloss: "my (f.)", subpos: "f"),
        "meus": ClosedSpec(pos: "det", lemma: "meu", gloss: "my (m.pl.)", subpos: "m.pl"),
        "minhas": ClosedSpec(pos: "det", lemma: "meu", gloss: "my (f.pl.)", subpos: "f.pl"),
        "seu": ClosedSpec(pos: "det", lemma: "seu", gloss: "your / his / her", subpos: "m"),
        "sua": ClosedSpec(pos: "det", lemma: "seu", gloss: "your / his / her (f.)", subpos: "f"),
        "seus": ClosedSpec(pos: "det", lemma: "seu", gloss: "your / his / her (m.pl.)", subpos: "m.pl"),
        "suas": ClosedSpec(pos: "det", lemma: "seu", gloss: "your / his / her (f.pl.)", subpos: "f.pl"),
        "nosso": ClosedSpec(pos: "det", lemma: "nosso", gloss: "our (m.)", subpos: "m"),
        "nossa": ClosedSpec(pos: "det", lemma: "nosso", gloss: "our (f.)", subpos: "f"),
        "nossos": ClosedSpec(pos: "det", lemma: "nosso", gloss: "our (m.pl.)", subpos: "m.pl"),
        "nossas": ClosedSpec(pos: "det", lemma: "nosso", gloss: "our (f.pl.)", subpos: "f.pl"),
        "este": ClosedSpec(pos: "det", lemma: "este", gloss: "this (m.)", subpos: "m"),
        "esta": ClosedSpec(pos: "det", lemma: "este", gloss: "this (f.)", subpos: "f"),
        "estes": ClosedSpec(pos: "det", lemma: "este", gloss: "these (m.)", subpos: "m.pl"),
        "estas": ClosedSpec(pos: "det", lemma: "este", gloss: "these (f.)", subpos: "f.pl"),
        "isto": ClosedSpec(pos: "pron", lemma: "isto", gloss: "this", subpos: ""),
        "esse": ClosedSpec(pos: "det", lemma: "esse", gloss: "that / this (m.)", subpos: "m"),
        "essa": ClosedSpec(pos: "det", lemma: "esse", gloss: "that / this (f.)", subpos: "f"),
        "esses": ClosedSpec(pos: "det", lemma: "esse", gloss: "those (m.)", subpos: "m.pl"),
        "essas": ClosedSpec(pos: "det", lemma: "esse", gloss: "those (f.)", subpos: "f.pl"),
        "isso": ClosedSpec(pos: "pron", lemma: "isso", gloss: "that", subpos: ""),
        "aquele": ClosedSpec(pos: "det", lemma: "aquele", gloss: "that (over there, m.)", subpos: "m"),
        "aquela": ClosedSpec(pos: "det", lemma: "aquele", gloss: "that (over there, f.)", subpos: "f"),
        "aqueles": ClosedSpec(pos: "det", lemma: "aquele", gloss: "those (m.)", subpos: "m.pl"),
        "aquelas": ClosedSpec(pos: "det", lemma: "aquele", gloss: "those (f.)", subpos: "f.pl"),
        "aquilo": ClosedSpec(pos: "pron", lemma: "aquilo", gloss: "that", subpos: ""),
        "eu": ClosedSpec(pos: "pron", lemma: "eu", gloss: "I", subpos: "1sg"),
        "tu": ClosedSpec(pos: "pron", lemma: "tu", gloss: "you (tu)", subpos: "2sg"),
        "você": ClosedSpec(pos: "pron", lemma: "você", gloss: "you", subpos: "3sg"),
        "vocês": ClosedSpec(pos: "pron", lemma: "você", gloss: "you all", subpos: "3pl"),
        "ele": ClosedSpec(pos: "pron", lemma: "ele", gloss: "he / it", subpos: "3sg m"),
        "ela": ClosedSpec(pos: "pron", lemma: "ela", gloss: "she / it", subpos: "3sg f"),
        "eles": ClosedSpec(pos: "pron", lemma: "ele", gloss: "they (m.)", subpos: "3pl m"),
        "elas": ClosedSpec(pos: "pron", lemma: "ela", gloss: "they (f.)", subpos: "3pl f"),
        "nós": ClosedSpec(pos: "pron", lemma: "nós", gloss: "we / us", subpos: "1pl"),
        "me": ClosedSpec(pos: "pron", lemma: "me", gloss: "me / to me", subpos: "1sg clitic"),
        "te": ClosedSpec(pos: "pron", lemma: "te", gloss: "you / to you", subpos: "2sg clitic"),
        "lhe": ClosedSpec(pos: "pron", lemma: "lhe", gloss: "to him / her / you", subpos: "3sg clitic"),
        "lhes": ClosedSpec(pos: "pron", lemma: "lhe", gloss: "to them / you", subpos: "3pl clitic")
    ]

    init(store: GrammarV2PackStore) {
        self.store = store
    }

    static func foldPt(_ value: String) -> String {
        let lowered = value.lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
        var out = ""
        for scalar in lowered.decomposedStringWithCanonicalMapping.unicodeScalars
        where scalar.properties.generalCategory != .nonspacingMark {
            out.unicodeScalars.append(scalar)
        }
        return out
    }

    static func humanPtFeats(
        _ feats: String, preferFutSubj: Bool = false, preferPersInf: Bool = false
    ) -> ([String: String], [String], String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("FEM") { f["gen"] = "f" } else if parts.contains("MASC") { f["gen"] = "m" }
        if parts.contains("SBJV") && parts.contains("FUT") && !preferPersInf {
            f["mood"] = "fut_subj"
            f["tense"] = "fut"
            cards.append("pt:mood:SBJV_FUT")
            let lbl = "\(f["per"] ?? "")\(f["num"] ?? "") fut. subj.".trimmingCharacters(in: .whitespaces)
            return (f, cards, lbl)
        }
        if parts.contains("NFIN") {
            return decodePtInfinitive(parts, f: f, preferFutSubj: preferFutSubj, preferPersInf: preferPersInf)
        }
        if parts.contains("V.CVB") || (parts.contains("V.PTCP") && parts.contains("PRS")) {
            return (["form": "gerund"], ["pt:form:CVB"], "gerund")
        }
        if parts.contains("V.PTCP") {
            f["form"] = "ptcp"
            return (f, ["pt:form:PTCP"], "participle")
        }
        decodePtMoodAndTense(parts, f: &f, cards: &cards)
        let perNum = f["per"].map { "\($0)\(f["num"] ?? "")" } ?? (f["num"] ?? "")
        let lbl = [perNum, f["gen"] ?? "", f["tense"] ?? "", f["mood"] ?? ""]
            .filter { !$0.isEmpty }.joined(separator: " ")
        return (f, cards, lbl)
    }

    private static func decodePtInfinitive(
        _ parts: Set<String>, f: [String: String], preferFutSubj: Bool, preferPersInf: Bool
    ) -> ([String: String], [String], String) {
        let hasPer = parts.contains("1") || parts.contains("2") || parts.contains("3") || parts.contains("PERS")
        if hasPer && !preferFutSubj && (f["num"] == "pl" || f["per"] == "2" || preferPersInf) {
            var out = f
            out["form"] = "pers_inf"
            let lbl = "\(f["per"] ?? "")\(f["num"] ?? "") pers. inf.".trimmingCharacters(in: .whitespaces)
            return (out, ["pt:form:PERS_INF"], lbl)
        }
        return (["form": "inf"], ["pt:form:NFIN"], "infinitive")
    }

    private static func decodePtMoodAndTense(
        _ parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("pt:mood:SBJV")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("pt:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("pt:mood:COND")
        } else if parts.contains("IND") {
            f["mood"] = "ind"
            cards.append("pt:mood:IND")
        }
        if parts.contains("PST") && parts.contains("PFV") {
            f["tense"] = "pret"
            cards.append("pt:tense:PST_PFV")
        } else if parts.contains("PST") && parts.contains("IPFV") {
            f["tense"] = "impf"
            cards.append("pt:tense:PST_IPFV")
        } else if parts.contains("PST") && parts.contains("PRF") {
            f["tense"] = "plup"
            cards.append("pt:tense:PST_PFV")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("pt:tense:FUT")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("pt:tense:PRS")
        }
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = collectRawPieces(text)
        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        let wPieceIdxs = rawPieces.enumerated().compactMap {
            ($0.element.kind == "word" || $0.element.kind == "num_tok") ? $0.offset : nil
        }
        var pieceToOrd: [Int: Int] = [:]
        for (ord, pi) in wPieceIdxs.enumerated() { pieceToOrd[pi] = ord }
        let wNorms = wPieceIdxs.map { Self.foldPt(rawPieces[$0].raw) }

        for (pi, piece) in rawPieces.enumerated() {
            if piece.kind == "protected" || piece.kind == "punct" || piece.kind == "other" {
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    ))
                continue
            }
            if piece.kind == "num_tok" {
                tokens.append(buildNumberToken(piece))
                continue
            }
            let (tok, flag) = buildWordToken(
                piece: piece, wOrd: pieceToOrd[pi] ?? 0,
                rawPieces: rawPieces, wPieceIdxs: wPieceIdxs, wNorms: wNorms, priorTokens: tokens
            )
            if let flag { regFlags.append(flag) }
            tokens.append(tok)
        }

        let wordIdxs = tokens.enumerated().compactMap { $0.element.kind == "word" ? $0.offset : nil }
        let padded = " " + wordIdxs.map { Self.foldPt(tokens[$0].raw) }.joined(separator: " ") + " "
        let phrases = matchPtPhrases(padded: padded)
        let constrs = detectConstructions(tokens: tokens, wordIdxs: wordIdxs, paddedJoined: padded)
        return UniversalMessage(
            lang: "pt", isRtl: false, input: text,
            registerStatus: regFlags.isEmpty ? "standard" : "chat_slang_detected",
            registerFlags: regFlags, phrases: phrases, constructions: constrs,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens), tokens: tokens
        )
    }

    private func buildWordToken(
        piece: RawPiece, wOrd: Int, rawPieces: [RawPiece], wPieceIdxs: [Int],
        wNorms: [String], priorTokens: [UniversalToken]
    ) -> (UniversalToken, UniversalRegisterFlag?) {
        let prevW = wOrd > 0 ? rawPieces[wPieceIdxs[wOrd - 1]].raw : ""
        let nextW = (wOrd + 1 < wPieceIdxs.count) ? rawPieces[wPieceIdxs[wOrd + 1]].raw : ""
        let clauseBack = clauseBackNorms(
            rawPieces: rawPieces, wPieceIdxs: wPieceIdxs, wNorms: wNorms, wOrd: wOrd, maxWords: 4
        )
        let shortBack = Array(clauseBack.suffix(3))
        let hasBigramFutSubj =
            clauseBack.count >= 2
            && (0..<(clauseBack.count - 1)).contains {
                store.futSubjTriggers.contains("\(clauseBack[$0]) \(clauseBack[$0 + 1])")
            }
        let inFutSubj = shortBack.contains { store.futSubjTriggers.contains($0) } || hasBigramFutSubj
        let inPersInf = shortBack.contains { Self.persInfTriggers.contains($0) }
        let norm = Self.foldPt(piece.raw)
        let rm = filterRegisterMarker(
            norm: norm, lowV: piece.raw.precomposedStringWithCanonicalMapping.lowercased()
        )
        let regFlag = rm.map {
            UniversalRegisterFlag(
                surface: piece.raw, variety: $0.variety, localForm: $0.localForm,
                stdEquiv: $0.stdEquiv, note: $0.note
            )
        }
        let prevNonOther = priorTokens.last { $0.kind != "other" }
        let sentStart =
            prevNonOther == nil
            || (prevNonOther?.kind == "punct" && Self.sentStartPunct.contains(prevNonOther?.raw ?? ""))
        let prevPos = priorTokens.last { $0.kind == "word" }?.primary?.pos ?? ""
        let ctx = WordContext(
            raw: piece.raw, prevRaw: prevW, nextRaw: nextW, prevPos: prevPos,
            isSentStart: sentStart, inFutSubjCtx: inFutSubj, inPersInfCtx: inPersInf
        )
        let prim = analyzeWord(ctx) ?? rm.map { buildRegisterFallback(raw: piece.raw, rm: $0) }
        let tok = UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
        return (tok, regFlag)
    }

    private func matchPtPhrases(padded: String) -> [UniversalPhrase] {
        store.phrases
            .filter { p in
                padded.contains(" \(p.patternNorm) ")
                    || (p.phraseId == "pt:phr:obrigado"
                        && (padded.contains(" obrigado ") || padded.contains(" obrigada ")))
            }
            .map {
                UniversalPhrase(
                    phraseId: $0.phraseId, displayForm: $0.displayForm,
                    meaning: $0.meaning, explanation: $0.explanation
                )
            }
    }

    private func ptLex(_ norm: String) -> [GrammarLexRow] {
        store.queryLex(
            """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY
              CASE WHEN short_gloss LIKE 'The name of%' OR short_gloss LIKE 'letter %' THEN 2 ELSE 0 END,
              CASE WHEN pos IN ('prep','det','pron','conj','part') AND freq_rank <= 600 THEN 0 ELSE 1 END,
              is_colloquial ASC,
              freq_rank ASC
            LIMIT 10
            """,
            bindings: [norm],
            cacheKey: "pt:\(norm)"
        )
    }

    private func ptInfl(_ norm: String) -> [GrammarInflRow] {
        store.queryInfl(norm, byNorm: true, limit: 18)
    }

    private func ptParadigm(_ lemma: String) -> [String: String] {
        paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            store.db.forEachRow(
                "SELECT surf, features FROM inflections WHERE lemma = ? AND pos = 'verb'",
                bindings: [lemma]
            ) { stmt in
                let surf = GrammarSQLiteConnection.columnText(stmt, 0)
                let ps = Set(GrammarSQLiteConnection.columnText(stmt, 1).split(separator: ";").map(String.init))
                if out["1s_pres"] == nil && Self.par1sPres.isSubset(of: ps) {
                    out["1s_pres"] = surf
                } else if out["3s_pres"] == nil && Self.par3sPres.isSubset(of: ps) {
                    out["3s_pres"] = surf
                } else if out["1s_pret"] == nil && Self.par1sPret.isSubset(of: ps) {
                    out["1s_pret"] = surf
                } else if out["1p_pers_inf"] == nil && Self.par1pPersInf.isSubset(of: ps) {
                    out["1p_pers_inf"] = surf
                } else if out["3s_fut_sbjv"] == nil && Self.par3sFutSbjv.isSubset(of: ps) {
                    out["3s_fut_sbjv"] = surf
                } else if out["gerund"] == nil && ps.contains("V.CVB") {
                    out["gerund"] = surf
                } else if out["participle"] == nil && Self.parPtcp.isSubset(of: ps) {
                    out["participle"] = surf
                }
            }
            return out
        }
    }

    private func looksLikeVerb(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        let wn = Self.foldPt(wordRaw)
        if Self.verbLookalikeHints.contains(wn) { return wordRaw.lowercased() != "e" }
        let infl = ptInfl(wn)
        if infl.contains(where: { $0.pos == "verb" && !$0.features.contains("V.PTCP") }) {
            let lex = ptLex(wn)
            if lex.isEmpty || lex[0].pos == "verb" { return true }
        }
        return false
    }

    private func usageNoteFor(_ norm: String) -> String {
        ptLex(norm).first { !$0.usageNotes.isEmpty }?.usageNotes ?? ""
    }

    private func collectRawPieces(_ text: String) -> [RawPiece] {
        var out: [RawPiece] = []
        for (isProt, seg, basePos) in GrammarTextHelpers.splitProtected(text) {
            if isProt {
                out.append(
                    RawPiece(
                        kind: "protected", raw: seg, startUtf16: basePos, endUtf16: basePos + (seg as NSString).length)
                )
                continue
            }
            for (v, relStart) in GrammarTextHelpers.utf16Substrings(seg, regex: Self.tokenRegex) {
                if GrammarTextHelpers.isBlank(v) { continue }
                let st = basePos + relStart
                let en = st + (v as NSString).length
                if GrammarTextHelpers.matchesEntire(v, regex: Self.punctRegex) {
                    out.append(RawPiece(kind: "punct", raw: v, startUtf16: st, endUtf16: en))
                } else if Self.isAsciiDigits(v) {
                    out.append(RawPiece(kind: "num_tok", raw: v, startUtf16: st, endUtf16: en))
                } else if Self.containsMatch(v, regex: Self.ptLetterRegex) {
                    out.append(RawPiece(kind: "word", raw: v, startUtf16: st, endUtf16: en))
                } else {
                    out.append(RawPiece(kind: "other", raw: v, startUtf16: st, endUtf16: en))
                }
            }
        }
        return out
    }

    private func buildNumberToken(_ piece: RawPiece) -> UniversalToken {
        let nc = [store.cards["pt:pos:num_propn"]].compactMap { $0 }
        let entry = UniversalEntry(
            surface: piece.raw, reading: "", shortGloss: piece.raw, senses: ["number \(piece.raw)"],
            lemma: piece.raw, pos: "num", subpos: "digits",
            morphemes: [MorphemePiece(form: piece.raw, gloss: piece.raw, role: "num")],
            features: [:], paradigm: [:], chars: [], extraNote: "", cards: nc,
            conceptIds: GrammarTextHelpers.collectConcepts(pos: "num", cards: nc, concepts: store.concepts)
        )
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: true, primary: entry
        )
    }

    private func filterRegisterMarker(norm: String, lowV: String) -> UniversalRegisterFlag? {
        guard let rm = store.registerMarkers[norm] else { return nil }
        if let req = Self.accentStrictRegisters[norm], lowV != req { return nil }
        return rm
    }

    private func buildRegisterFallback(raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let rc = [store.cards["pt:pos:adv"]].compactMap { $0 }
        let short = String(rm.stdEquiv.prefix(18))
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: short, senses: [rm.note], lemma: rm.stdEquiv,
            pos: "intj", subpos: rm.variety.lowercased(),
            morphemes: [MorphemePiece(form: raw, gloss: short, role: "slang")],
            features: ["register": rm.variety.lowercased()], paradigm: [:], chars: [],
            extraNote: rm.note, cards: rc, conceptIds: ["core:register", "core:discourse_marker"]
        )
    }

    private func enrichCardsPt(
        _ initial: [UniversalCard], low: String, lem: String, pos: String
    ) -> [UniversalCard] {
        var cards = initial
        var seen = Set(cards.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = store.cards[cid], seen.insert(cid).inserted else { return }
            if front { cards.insert(card, at: 0) } else { cards.append(card) }
        }
        switch Self.foldPt(lem) {
        case "ser": push("pt:ser", front: true)
        case "estar": push("pt:estar", front: true)
        case "ficar": push("pt:ficar", front: true)
        case "ter", "haver": push("pt:ter_haver", front: true)
        default: break
        }
        if !cards.isEmpty { return cards }
        push(defaultCardId(low: low, pos: pos))
        return cards
    }

    private func defaultCardId(low: String, pos: String) -> String {
        if Self.negCardWords.contains(low) { return "pt:neg:nao" }
        if Self.procliticProns.contains(low) && pos == "pron" { return "pt:clitic:proclisis" }
        if pos == "verb" || pos == "aux" {
            return (low.hasSuffix("ar") || low.hasSuffix("er") || low.hasSuffix("ir") || low.hasSuffix("or"))
                ? "pt:form:NFIN" : "pt:tense:PRS"
        }
        return Self.posDefaultCard[pos] ?? "pt:pos:noun"
    }

    private func trySplitEnclisisMesoclisis(raw: String, rawNfc: String) -> UniversalEntry? {
        guard rawNfc.contains("-") else { return nil }
        let parts = rawNfc.lowercased().split(separator: "-", omittingEmptySubsequences: false).map(String.init)
        guard !parts[0].isEmpty, !Self.startsWithAsciiDigit(parts[0]) else { return nil }
        if parts.count == 3, Self.cliticGloss[parts[1]] != nil, Self.mesoEndings[parts[2]] != nil,
            let meso = tryMesoclisis(raw: raw, parts: parts)
        {
            return meso
        }
        if (parts.count == 2 || parts.count == 3) && parts.dropFirst().allSatisfy({ Self.cliticGloss[$0] != nil }) {
            return tryEnclisis(raw: raw, parts: parts)
        }
        return nil
    }

    private func tryMesoclisis(raw: String, parts: [String]) -> UniversalEntry? {
        let vStem = parts[0], cl = parts[1], ending = parts[2]
        guard let endMeta = Self.mesoEndings[ending], let clGloss = Self.cliticGloss[cl] else { return nil }
        var lem = Self.mesoIrregStems[Self.foldPt(vStem)] ?? ""
        if lem.isEmpty {
            var vClean = Self.foldPt(vStem)
            if cl.hasPrefix("l") && !vClean.hasSuffix("r") { vClean += "r" }
            lem = ptLex(vClean).first { $0.pos == "verb" }?.lemma ?? ""
        }
        guard !lem.isEmpty else { return nil }
        let lRows = ptLex(Self.foldPt(lem))
        let base = lRows.first { $0.pos == "verb" } ?? lRows.first
        let short = base?.shortGloss ?? lem
        let cids = ["pt:clitic:enclisis", endMeta.code == "FUT" ? "pt:tense:FUT" : "pt:mood:COND"]
        let cards = cids.compactMap { store.cards[$0] }
        let featKey = endMeta.code == "FUT" ? "tense" : "mood"
        let featVal = endMeta.code == "FUT" ? "fut" : "cond"
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: short,
            senses: base.map { Self.nonEmptySenses($0.senses, limit: 2) } ?? [lem],
            lemma: lem, pos: "verb", subpos: "mesoclisis (\(endMeta.label))",
            morphemes: [
                MorphemePiece(form: vStem, gloss: short, role: "verb_stem"),
                MorphemePiece(form: cl, gloss: clGloss, role: "clitic"),
                MorphemePiece(form: ending, gloss: endMeta.label, role: "ending")
            ],
            features: ["clitic": "mesoclisis", featKey: featVal], paradigm: ptParadigm(lem), chars: [],
            extraNote: "Formal Portuguese mesoclisis: \(lem) (\(endMeta.label)) split around clitic -\(cl)-.",
            cards: cards,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "verb", cards: cards, concepts: store.concepts, extra: ["pt:clitic_placement", "core:clitic"]
            )
        )
    }

    private func tryEnclisis(raw: String, parts: [String]) -> UniversalEntry? {
        let vPart = parts[0]
        let clitics = Array(parts.dropFirst())
        let vn = Self.foldPt(vPart)
        var candStems: [(String, String)] = [(vPart, vn)]
        if Self.loLaClitics.contains(clitics[0]) {
            if vPart == "pô" { candStems.insert(("pôr", "por"), at: 0) }
            candStems.insert(("\(vn)r", "\(vn)r"), at: 0)
            candStems.append(("\(vn)z", "\(vn)z"))
            candStems.append(("\(vn)s", "\(vn)s"))
        }
        guard let vHit = resolveEnclisisVerb(candStems) else { return nil }
        let lem = vHit.lemma
        let lRows = ptLex(Self.foldPt(lem))
        let base = lRows.first { $0.pos == "verb" } ?? lRows.first
        let short = base?.shortGloss ?? lem
        var (fDict, fCards, fLbl) = Self.humanPtFeats(vHit.features)
        fDict["clitic"] = "enclisis"
        var cards = [store.cards["pt:clitic:enclisis"]].compactMap { $0 }
        cards.append(contentsOf: fCards.filter { $0 != "pt:clitic:enclisis" }.compactMap { store.cards[$0] })
        let firstCl = clitics[0]
        let noteAllo: String
        if firstCl.hasPrefix("l") && firstCl != "lhe" && firstCl != "lhes" {
            noteAllo =
                "Enclisis with -r/-s/-z deletion before -\(firstCl) (\(lem) + \(clitics.joined(separator: " + ")))."
        } else if Self.nasalClitics.contains(firstCl)
            && (vPart.hasSuffix("m") || vPart.hasSuffix("ão") || vPart.hasSuffix("õe"))
        {
            noteAllo = "Enclisis with nasal assimilation -\(firstCl) after nasal verb ending."
        } else {
            noteAllo = "Enclisis: \(lem) + -\(clitics.joined(separator: "-"))."
        }
        let morphs =
            [MorphemePiece(form: vPart, gloss: short, role: "verb")]
            + clitics.map { MorphemePiece(form: $0, gloss: Self.cliticGloss[$0] ?? $0, role: "clitic") }
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: short,
            senses: base.map { Self.nonEmptySenses($0.senses, limit: 2) } ?? [lem],
            lemma: lem, pos: "verb", subpos: "\(fLbl) + enclitic".trimmingCharacters(in: .whitespaces),
            morphemes: morphs, features: fDict, paradigm: ptParadigm(lem), chars: [],
            extraNote: noteAllo, cards: cards,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "verb", cards: cards, concepts: store.concepts, extra: ["pt:clitic_placement", "core:clitic"]
            )
        )
    }

    private func resolveEnclisisVerb(_ candStems: [(String, String)]) -> GrammarInflRow? {
        for (exactS, normS) in candStems {
            if exactS == "pôr" { return GrammarInflRow(surf: "pôr", lemma: "pôr", pos: "verb", features: "V;NFIN") }
            if let hit = ptInfl(normS).first(where: { $0.pos == "verb" }) { return hit }
            if let lx = ptLex(normS).first(where: { $0.pos == "verb" }) {
                return GrammarInflRow(surf: lx.surf, lemma: lx.lemma, pos: "verb", features: "V;NFIN")
            }
        }
        return nil
    }

    private func analyzeWord(_ ctx: WordContext) -> UniversalEntry? {
        let raw = ctx.raw
        let rawNfc = raw.precomposedStringWithCanonicalMapping
        let low = rawNfc.lowercased().replacingOccurrences(of: "’", with: "'")
        let norm = Self.foldPt(rawNfc)
        let prevN = Self.foldPt(ctx.prevRaw)
        let nextN = Self.foldPt(ctx.nextRaw)
        let nextIsVerb = looksLikeVerb(ctx.nextRaw)

        if rawNfc.contains("-"), let enc = trySplitEnclisisMesoclisis(raw: raw, rawNfc: rawNfc) { return enc }
        if let ncc = analyzeNosContrOrColloq(raw: raw, low: low, prevN: prevN, nextIsVerb: nextIsVerb) { return ncc }
        if let fac = analyzeFutSubjArticleOrClosed(
            raw: raw, low: low, ctx: ctx, prevN: prevN, nextN: nextN, nextIsVerb: nextIsVerb
        ) {
            return fac
        }
        if !ctx.isSentStart && rawNfc.count >= 2 && (rawNfc.first?.isUppercase ?? false)
            && rawNfc != rawNfc.uppercased()
        {
            return buildMidSentencePropn(raw: raw, rawNfc: rawNfc, norm: norm)
        }
        return analyzeLexOrInfl(raw: raw, low: low, norm: norm, prevN: prevN, ctx: ctx)
            ?? analyzeProductiveFallback(raw: raw, rawNfc: rawNfc, low: low, norm: norm)
    }

    private func analyzeNosContrOrColloq(
        raw: String, low: String, prevN: String, nextIsVerb: Bool
    ) -> UniversalEntry? {
        if low == "nos" { return buildNosEntry(raw: raw, prevN: prevN, nextIsVerb: nextIsVerb) }
        if let c = Self.contrPt[low] {
            let cl = [store.cards[c.cardId]].compactMap { $0 }
            let isCrase = c.features["crase"] != nil
            let short = c.gloss.components(separatedBy: " (").first ?? c.gloss
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: short,
                senses: ["mandatory contraction of \(c.p1) + \(c.p2) (\(c.gloss))"],
                lemma: "\(c.p1) + \(c.p2)", pos: "contraction", subpos: isCrase ? "crase" : "",
                morphemes: [
                    MorphemePiece(form: c.p1, gloss: c.p1, role: "prep"),
                    MorphemePiece(form: c.p2, gloss: c.p2, role: "det")
                ],
                features: c.features, paradigm: [:], chars: [],
                extraNote: isCrase
                    ? "Crase (a + a → à) fuses preposition a with feminine article/demonstrative a."
                    : "Mandatory Portuguese contraction: \(c.p1) + \(c.p2).",
                cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "prep", cards: cl, concepts: store.concepts, extra: ["pt:contractions_crase", "core:clitic"]
                )
            )
        }
        guard let c = Self.colloqPt[low] else { return nil }
        let cl = [store.cards[c.cardId]].compactMap { $0 }
        let unote = usageNoteFor(Self.foldPt(c.lemma))
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: c.gloss, senses: ["\(c.gloss) — \(c.subpos)"],
            lemma: c.lemma, pos: c.pos, subpos: c.subpos,
            morphemes: [MorphemePiece(form: raw, gloss: c.gloss, role: c.pos)],
            features: c.features, paradigm: c.lemma == "estar" ? ptParadigm(c.lemma) : [:], chars: [],
            extraNote: unote, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: c.pos == "aux" ? "verb" : c.pos, cards: cl, concepts: store.concepts,
                extra: c.lemma == "estar" ? ["pt:ser_estar_ficar"] : ["core:register"]
            ),
            wiktUsageNotes: unote
        )
    }

    private func buildNosEntry(raw: String, prevN: String, nextIsVerb: Bool) -> UniversalEntry {
        if nextIsVerb || Self.nosCliticPrev.contains(prevN) {
            let cl = [store.cards["pt:clitic:proclisis"]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: "us / to us",
                senses: ["1st-person plural object/reflexive clitic pronoun"], lemma: "nós", pos: "pron",
                subpos: "1pl clitic", morphemes: [MorphemePiece(form: raw, gloss: "us / to us", role: "clitic")],
                features: ["per": "1", "num": "pl"], paradigm: [:], chars: [],
                extraNote:
                    "Before a verb, nos is the 1pl object clitic (‘us’); before a noun, nos is em + os (‘in the’)!",
                cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "pron", cards: cl, concepts: store.concepts, extra: ["pt:clitic_placement"]
                )
            )
        }
        let cl = [store.cards["pt:contr:em"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: "in/on the",
            senses: ["mandatory contraction of em + os (masculine plural ‘in/on the’)"], lemma: "em + os",
            pos: "contraction", subpos: "",
            morphemes: [
                MorphemePiece(form: "em", gloss: "in/on", role: "prep"),
                MorphemePiece(form: "os", gloss: "the (m.pl.)", role: "det")
            ],
            features: ["gen": "m", "num": "pl"], paradigm: [:], chars: [],
            extraNote: "Fused em + os (‘in/on the’).", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "prep", cards: cl, concepts: store.concepts, extra: ["pt:contractions_crase", "core:clitic"]
            )
        )
    }

    private func analyzeFutSubjArticleOrClosed(
        raw: String, low: String, ctx: WordContext, prevN: String, nextN: String, nextIsVerb: Bool
    ) -> UniversalEntry? {
        if let flem = Self.irregFutSubjLemmas[low], ctx.inFutSubjCtx || low != "for" {
            let base = ptLex(Self.foldPt(flem)).first
            let short = base?.shortGloss ?? flem
            let unote = base?.usageNotes ?? ""
            let cl = enrichCardsPt(
                [store.cards["pt:mood:SBJV_FUT"]].compactMap { $0 }, low: low, lem: flem, pos: "verb")
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: short, senses: ["future subjunctive of \(flem) (\(short))"],
                lemma: flem, pos: Self.auxLemmas.contains(flem) ? "aux" : "verb", subpos: "fut. subj.",
                morphemes: [MorphemePiece(form: raw, gloss: "\(short) (fut.subj.)", role: "verb")],
                features: ["mood": "fut_subj", "tense": "fut"], paradigm: ptParadigm(flem), chars: [],
                extraNote: unote, cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "verb", cards: cl, concepts: store.concepts, extra: ["pt:future_subjunctive"]
                ),
                wiktUsageNotes: unote
            )
        }
        if low == "o" || low == "a" || low == "os" || low == "as" {
            return buildArticleOrPron(
                raw: raw, low: low, prevN: prevN, nextRaw: ctx.nextRaw, nextN: nextN, nextIsVerb: nextIsVerb
            )
        }
        guard let dyn = resolveClosedSpec(low: low, prevPos: ctx.prevPos, prevN: prevN, nextIsVerb: nextIsVerb)
        else { return nil }
        let extraCards =
            Self.closedTenseCardTags
            .first { dyn.subpos.contains($0.0) }
            .flatMap { store.cards[$0.1] }.map { [$0] } ?? []
        let cl = enrichCardsPt(extraCards, low: low, lem: dyn.lemma, pos: dyn.pos)
        let unote = usageNoteFor(Self.foldPt(dyn.lemma))
        let fd: [String: String] =
            dyn.subpos.contains("subj") ? ["mood": "subj"] : (dyn.subpos.isEmpty ? [:] : ["role": dyn.subpos])
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: dyn.gloss, senses: ["\(dyn.gloss) (\(dyn.lemma))"],
            lemma: dyn.lemma, pos: dyn.pos, subpos: dyn.subpos,
            morphemes: [MorphemePiece(form: raw, gloss: dyn.gloss, role: dyn.pos)],
            features: fd, paradigm: (dyn.pos == "verb" || dyn.pos == "aux") ? ptParadigm(dyn.lemma) : [:],
            chars: [], extraNote: unote, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: dyn.pos == "aux" ? "verb" : dyn.pos, cards: cl, concepts: store.concepts
            ),
            wiktUsageNotes: unote
        )
    }

    private func buildArticleOrPron(
        raw: String, low: String, prevN: String, nextRaw: String, nextN: String, nextIsVerb: Bool
    ) -> UniversalEntry {
        let nextIsInf =
            !nextRaw.isEmpty
            && (nextN.hasSuffix("ar") || nextN.hasSuffix("er") || nextN.hasSuffix("ir") || nextN.hasSuffix("or"))
            && nextIsVerb
        if low == "a"
            && (Self.aPrepPrev.contains(prevN) || Self.aPrepNext.contains(nextN) || Self.isAsciiDigits(nextRaw)
                || nextIsInf)
        {
            let cl = [store.cards["pt:prep:core"]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: "to / at",
                senses: ["preposition ‘to / at’ (or PT progressive estar a + infinitive)"],
                lemma: "a", pos: "prep", subpos: "",
                morphemes: [MorphemePiece(form: raw, gloss: "to/at", role: "prep")],
                features: [:], paradigm: [:], chars: [], extraNote: "", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(pos: "prep", cards: cl, concepts: store.concepts)
            )
        }
        let gen = low.contains("a") ? "f" : "m"
        let num = low.hasSuffix("s") ? "pl" : "sg"
        if Self.relPronNext.contains(nextN) || (nextIsVerb && Self.objPronPrev.contains(prevN)) {
            let cl = [store.cards["pt:clitic:proclisis"]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: "that / it / him / her",
                senses: [
                    "demonstrative/object pronoun (‘the one that’ before que, or 3rd-person direct-object clitic)"
                ],
                lemma: "o", pos: "pron", subpos: "pron",
                morphemes: [MorphemePiece(form: raw, gloss: "that/it", role: "pron")],
                features: ["per": "3", "gen": gen, "num": num], paradigm: [:], chars: [], extraNote: "", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "pron", cards: cl, concepts: store.concepts, extra: ["pt:clitic_placement"]
                )
            )
        }
        let cl = [store.cards["pt:det:core"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: "the",
            senses: ["definite article agreeing in gender and number"], lemma: "o", pos: "det",
            subpos: gen + (low.hasSuffix("s") ? ".pl" : ""),
            morphemes: [MorphemePiece(form: raw, gloss: "the", role: "det")],
            features: ["gen": gen, "num": num], paradigm: [:], chars: [], extraNote: "", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "det", cards: cl, concepts: store.concepts, extra: ["core:definite"]
            )
        )
    }

    private func resolveClosedSpec(low: String, prevPos: String, prevN: String, nextIsVerb: Bool) -> ClosedSpec? {
        if let hit = Self.closedStatic[low] { return hit }
        switch low {
        case "como":
            return ClosedSpec(
                pos: (nextIsVerb && !Self.comoPrepPrev.contains(prevN)) ? "conj_sub" : "prep",
                lemma: "como", gloss: "as / like / how", subpos: ""
            )
        case "que":
            let isRel = Self.queRelPrevPos.contains(prevPos) || Self.queRelPrevWords.contains(prevN)
            return ClosedSpec(
                pos: isRel ? "pron_rel" : "conj_sub", lemma: "que",
                gloss: isRel ? "who / which / that" : "that / who / which", subpos: ""
            )
        case "se":
            let isP = nextIsVerb && !prevN.isEmpty && prevN != "e" && prevN != "mas"
            return ClosedSpec(
                pos: isP ? "pron" : "conj_sub", lemma: "se", gloss: isP ? "self / one" : "if / self", subpos: ""
            )
        case "qual", "quais":
            let relP = low == "qual" ? Self.qualSgPrev : Self.qualPlPrev
            return ClosedSpec(
                pos: relP.contains(prevN) ? "pron_rel" : "det", lemma: "qual",
                gloss: "which", subpos: low == "quais" ? "pl" : ""
            )
        default:
            return nil
        }
    }

    private func buildMidSentencePropn(raw: String, rawNfc: String, norm: String) -> UniversalEntry {
        let b = ptLex(norm).first { $0.pos == "propn" || ($0.surf.first?.isUppercase ?? false) }
        let pc = [store.cards["pt:pos:num_propn"]].compactMap { $0 }
        let short = String((b?.shortGloss ?? rawNfc).prefix(18))
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: short,
            senses: b.map { Self.nonEmptySenses($0.senses, limit: 2) } ?? ["proper name (\(raw))"],
            lemma: b?.lemma ?? raw, pos: "propn", subpos: "name",
            morphemes: [MorphemePiece(form: raw, gloss: short, role: "propn")],
            features: [:], paradigm: [:], chars: [], extraNote: "", cards: pc,
            conceptIds: GrammarTextHelpers.collectConcepts(pos: "propn", cards: pc, concepts: store.concepts)
        )
    }

    private func analyzeLexOrInfl(
        raw: String, low: String, norm: String, prevN: String, ctx: WordContext
    ) -> UniversalEntry? {
        let bestLex = ptLex(norm).sorted { a, b in
            (a.surf.lowercased() == low ? 0 : 1, a.freqRank) < (b.surf.lowercased() == low ? 0 : 1, b.freqRank)
        }.first
        let inflAll = ptInfl(norm)
        let bestInfl = inflAll.sorted { a, b in
            let rA = (
                a.surf.lowercased() == low ? 0 : 1, a.pos == "verb" ? 0 : 1,
                inflMoodPriority(a.features, inFutSubj: ctx.inFutSubjCtx, inPersInf: ctx.inPersInfCtx)
            )
            let rB = (
                b.surf.lowercased() == low ? 0 : 1, b.pos == "verb" ? 0 : 1,
                inflMoodPriority(b.features, inFutSubj: ctx.inFutSubjCtx, inPersInf: ctx.inPersInfCtx)
            )
            return rA < rB
        }.first
        if let bestInfl,
            shouldPreferPtInfl(raw: raw, low: low, prevN: prevN, bestLex: bestLex, bestInfl: bestInfl)
        {
            return buildInflEntry(raw: raw, low: low, infl: bestInfl, inflAll: inflAll, ctx: ctx)
        }
        return bestLex.map { buildLexEntry(raw: raw, low: low, lex: $0, bestInfl: bestInfl, ctx: ctx) }
    }

    private func shouldPreferPtInfl(
        raw: String, low: String, prevN: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow
    ) -> Bool {
        let afterDet = Self.detPrev.contains(prevN)
        let afterPrepNonInf = Self.prepNonInfPrev.contains(prevN) && !bestInfl.features.contains("NFIN")
        let preferLexNom =
            bestLex != nil && Self.nomLexPos.contains(bestLex!.pos) && bestLex!.surf.lowercased() == low
            && (afterDet || afterPrepNonInf
                || ((bestInfl.features.contains("SBJV;PRS") || bestInfl.features.contains(";2;PL"))
                    && bestLex!.freqRank < 8_000))
        let inflAccOk = bestInfl.surf.lowercased() == low || Self.foldPt(raw) == low
        guard inflAccOk && !preferLexNom else { return false }
        guard let bestLex else { return true }
        let lexAccMiss = Self.foldPt(raw) != low && bestLex.surf.lowercased() != low
        return lexAccMiss || !Self.closedLexPos.contains(bestLex.pos)
    }

    private func inflMoodPriority(_ feats: String, inFutSubj: Bool, inPersInf: Bool) -> Int {
        if inFutSubj && feats.contains("SBJV;FUT") { return 0 }
        if inPersInf && feats.contains("NFIN")
            && (feats.contains("1;PL") || feats.contains("2;SG") || feats.contains("3;PL"))
        {
            return 0
        }
        let isPlainInf = feats == "V;NFIN" || (feats.contains("NFIN") && feats.contains("1;SG") && !inFutSubj)
        return (feats.contains("IND") || isPlainInf || feats.contains("V.CVB")) ? 1 : 2
    }

    private func buildInflEntry(
        raw: String, low: String, infl: GrammarInflRow, inflAll: [GrammarInflRow], ctx: WordContext
    ) -> UniversalEntry {
        let lemRows = ptLex(Self.foldPt(infl.lemma))
        let base = lemRows.first { $0.pos == infl.pos } ?? lemRows.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { Self.nonEmptySenses($0.senses, limit: 3) } ?? [infl.lemma]
        let unote = base?.usageNotes ?? ""
        var (fDict, fCards, fLbl) = Self.humanPtFeats(
            infl.features, preferFutSubj: ctx.inFutSubjCtx, preferPersInf: ctx.inPersInfCtx
        )
        if ctx.inFutSubjCtx && infl.pos == "verb"
            && inflAll.contains(where: { $0.lemma == infl.lemma && $0.features.contains("SBJV;FUT") })
        {
            fDict = ["mood": "fut_subj", "tense": "fut"]
            fCards = ["pt:mood:SBJV_FUT"]
            fLbl = "fut. subj."
        }
        let cards = enrichCardsPt(fCards.compactMap { store.cards[$0] }, low: low, lem: infl.lemma, pos: infl.pos)
        let outPos = (infl.pos == "verb" && (infl.lemma == "ser" || infl.lemma == "estar")) ? "aux" : infl.pos
        let extraC: [String]
        if fDict["mood"] == "fut_subj" {
            extraC = ["pt:future_subjunctive"]
        } else if fDict["form"] == "pers_inf" {
            extraC = ["pt:personal_infinitive"]
        } else if Self.serEstarFicar.contains(infl.lemma) {
            extraC = ["pt:ser_estar_ficar"]
        } else {
            extraC = []
        }
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: short, senses: senses,
            lemma: infl.lemma, pos: outPos, subpos: fLbl,
            morphemes: [MorphemePiece(form: raw, gloss: fLbl.isEmpty ? short : "\(short) (\(fLbl))", role: infl.pos)],
            features: fDict, paradigm: infl.pos == "verb" ? ptParadigm(infl.lemma) : [:], chars: [],
            extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote, cards: cards,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: infl.pos, cards: cards, concepts: store.concepts, extra: extraC
            ),
            wiktUsageNotes: unote, wiktEtymology: base?.etymo ?? ""
        )
    }

    private func buildLexEntry(
        raw: String, low: String, lex: GrammarLexRow, bestInfl: GrammarInflRow?, ctx: WordContext
    ) -> UniversalEntry {
        var fDict: [String: String] = (lex.subpos == "m" || lex.subpos == "f") ? ["gen": lex.subpos] : [:]
        var fLbl = lex.subpos
        var initCards: [UniversalCard] = []
        if lex.pos == "verb", let bestInfl, bestInfl.surf.lowercased() == low {
            let (fd, fCards, lbl) = Self.humanPtFeats(
                bestInfl.features, preferFutSubj: ctx.inFutSubjCtx, preferPersInf: ctx.inPersInfCtx
            )
            fDict = fd
            fLbl = lbl
            initCards.append(contentsOf: fCards.compactMap { store.cards[$0] })
        }
        let cards = enrichCardsPt(initCards, low: low, lem: lex.lemma, pos: lex.pos)
        let outPos = (lex.pos == "verb" && (lex.lemma == "ser" || lex.lemma == "estar")) ? "aux" : lex.pos
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: lex.shortGloss,
            senses: Self.nonEmptySenses(lex.senses, limit: 3),
            lemma: lex.lemma, pos: outPos, subpos: fLbl,
            morphemes: [MorphemePiece(form: raw, gloss: lex.shortGloss, role: lex.pos)],
            features: fDict, paradigm: lex.pos == "verb" ? ptParadigm(lex.lemma) : [:], chars: [],
            extraNote: lex.preferredNote, cards: cards,
            conceptIds: GrammarTextHelpers.collectConcepts(pos: lex.pos, cards: cards, concepts: store.concepts),
            wiktUsageNotes: lex.usageNotes, wiktExample: lex.example,
            wiktEtymology: lex.etymo, registerTag: lex.register
        )
    }

    private func analyzeProductiveFallback(
        raw: String, rawNfc: String, low: String, norm: String
    ) -> UniversalEntry? {
        if let md = tryMenteOrDimFallback(raw: raw, rawNfc: rawNfc, low: low, norm: norm) { return md }
        if norm.count >= 4 && norm.hasSuffix("s"), let pl = tryPluralFallback(raw: raw, low: low, norm: norm) {
            return pl
        }
        if let first = rawNfc.first, first.isUppercase {
            let pc = [store.cards["pt:pos:num_propn"]].compactMap { $0 }
            let short = String(rawNfc.prefix(18))
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: short, senses: ["proper name (\(raw))"],
                lemma: raw, pos: "propn", subpos: "name",
                morphemes: [MorphemePiece(form: raw, gloss: short, role: "propn")],
                features: [:], paradigm: [:], chars: [], extraNote: "", cards: pc,
                conceptIds: GrammarTextHelpers.collectConcepts(pos: "propn", cards: pc, concepts: store.concepts)
            )
        }
        return nil
    }

    private func tryMenteOrDimFallback(
        raw: String, rawNfc: String, low: String, norm: String
    ) -> UniversalEntry? {
        if norm.count >= 6 && norm.hasSuffix("mente") && rawNfc.count > 5 {
            let st = String(norm.dropLast(5))
            let cands = [st, st.hasSuffix("a") ? String(st.dropLast(1)) + "o" : ""]
            for cand in cands where cand.count >= 3 {
                guard let b = ptLex(cand).first(where: { $0.pos == "adj" }) else { continue }
                let ac = enrichCardsPt([], low: low, lem: low, pos: "adv")
                return UniversalEntry(
                    surface: raw, reading: "", shortGloss: String("\(b.shortGloss) (-ly)".prefix(18)),
                    senses: ["adverb formed from \(b.lemma) (\(b.shortGloss)) + -mente"],
                    lemma: low, pos: "adv", subpos: "-mente",
                    morphemes: [
                        MorphemePiece(form: String(rawNfc.dropLast(5)), gloss: b.shortGloss, role: "adj"),
                        MorphemePiece(form: "mente", gloss: "-ly", role: "suffix")
                    ],
                    features: [:], paradigm: [:], chars: [],
                    extraNote: "Portuguese adverb from \(b.lemma) + -mente.", cards: ac,
                    conceptIds: GrammarTextHelpers.collectConcepts(pos: "adv", cards: ac, concepts: store.concepts)
                )
            }
        }
        if let sufD = Self.dimSuffixes.first(where: { norm.count >= 6 && norm.hasSuffix($0) }) {
            let stemD = String(norm.dropLast(sufD.count))
            for addV in ["o", "a", "e", ""] {
                guard let b = ptLex(stemD + addV).first(where: { Self.dimBasePos.contains($0.pos) }) else { continue }
                let dc = enrichCardsPt([], low: low, lem: b.lemma, pos: b.pos)
                return UniversalEntry(
                    surface: raw, reading: "", shortGloss: String("\(b.shortGloss) (dim.)".prefix(18)),
                    senses: ["affective diminutive of \(b.lemma) (\(b.shortGloss))"],
                    lemma: b.lemma, pos: b.pos, subpos: "-\(sufD)",
                    morphemes: [
                        MorphemePiece(form: stemD, gloss: b.shortGloss, role: b.pos),
                        MorphemePiece(form: sufD, gloss: "little/dear", role: "suffix")
                    ],
                    features: ["diminutive": "yes"], paradigm: [:], chars: [],
                    extraNote: "Expressive Portuguese diminutive of \(b.lemma).", cards: dc,
                    conceptIds: GrammarTextHelpers.collectConcepts(pos: b.pos, cards: dc, concepts: store.concepts)
                )
            }
        }
        return nil
    }

    private func tryPluralFallback(raw: String, low: String, norm: String) -> UniversalEntry? {
        var plCands: [(String, String)] = []
        if norm.hasSuffix("oes") || norm.hasSuffix("aes") {
            plCands.append((String(norm.dropLast(3)) + "ao", "-ão pl"))
        }
        if norm.hasSuffix("ns") { plCands.append((String(norm.dropLast(2)) + "m", "-ns→-m pl")) }
        if Self.plIsEndings.contains(where: { norm.hasSuffix($0) }) {
            plCands.append((String(norm.dropLast(2)) + "l", "-is→-l pl"))
        }
        if norm.hasSuffix("es") { plCands.append((String(norm.dropLast(2)), "pl")) }
        plCands.append((String(norm.dropLast(1)), "pl"))
        for (st, slbl) in plCands where st.count >= 3 {
            guard let b = ptLex(st).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else { continue }
            let pc = enrichCardsPt([], low: low, lem: b.lemma, pos: b.pos)
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: b.shortGloss,
                senses: Self.nonEmptySenses(b.senses, limit: 3),
                lemma: b.lemma, pos: b.pos, subpos: slbl,
                morphemes: [MorphemePiece(form: raw, gloss: "\(b.shortGloss) (pl.)", role: b.pos)],
                features: ["num": "pl"], paradigm: [:], chars: [], extraNote: "Plural (\(slbl)) of \(b.lemma).",
                cards: pc,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: b.pos, cards: pc, concepts: store.concepts, extra: ["core:plural"]
                )
            )
        }
        return nil
    }

    private func detectConstructions(
        tokens: [UniversalToken], wordIdxs: [Int], paddedJoined: String
    ) -> [ClauseBracket] {
        var constrs: [ClauseBracket] = []
        detectCliticConstructions(tokens: tokens, wordIdxs: wordIdxs, into: &constrs)
        detectPersInfAndFutSubj(tokens: tokens, wordIdxs: wordIdxs, into: &constrs)
        detectPeriphrasticAndSubj(tokens: tokens, wordIdxs: wordIdxs, paddedJoined: paddedJoined, into: &constrs)
        return constrs
    }

    private func detectCliticConstructions(
        tokens: [UniversalToken], wordIdxs: [Int], into out: inout [ClauseBracket]
    ) {
        for (k, wi) in wordIdxs.enumerated() {
            guard let p = tokens[wi].primary else { continue }
            let clType = p.features["clitic"]
            if clType == "mesoclisis" {
                out.append(
                    ClauseBracket(
                        type: "mesoclisis", shortLabel: "mesoclisis", label: "Mesoclisis (\(tokens[wi].raw))",
                        surface: tokens[wi].raw,
                        explanation: p.extraNote.isEmpty
                            ? "Formal Portuguese inserts the clitic inside future/conditional verb endings."
                            : p.extraNote,
                        startIdx: wi, endIdx: wi
                    ))
            } else if clType == "enclisis" {
                out.append(
                    ClauseBracket(
                        type: "enclisis", shortLabel: "enclisis", label: "Hyphenated enclisis (\(tokens[wi].raw))",
                        surface: tokens[wi].raw,
                        explanation: p.extraNote.isEmpty
                            ? "Post-verbal hyphenated clitic pronoun (standard in European & formal written Portuguese)."
                            : p.extraNote,
                        startIdx: wi, endIdx: wi
                    ))
            } else if Self.brProclisisClitics.contains(Self.foldPt(tokens[wi].raw)),
                p.pos == "pron", k + 1 < wordIdxs.count
            {
                let nxtWi = wordIdxs[k + 1]
                let pNxt = tokens[nxtWi].primary
                let brTrigger =
                    k == 0 || tokens[wi - 1].kind == "punct"
                    || Self.brProclisisPrev.contains(Self.foldPt(tokens[wordIdxs[k - 1]].raw))
                if (pNxt?.pos == "verb" || pNxt?.pos == "aux") && brTrigger {
                    out.append(
                        ClauseBracket(
                            type: "proclisis_br", shortLabel: "BR clitic",
                            label: "Brazilian proclisis (\(tokens[wi].raw) \(tokens[nxtWi].raw))",
                            surface: "\(tokens[wi].raw) \(tokens[nxtWi].raw)",
                            explanation:
                                "Brazilian Portuguese naturally places “\(tokens[wi].raw)” before “\(tokens[nxtWi].raw)” (Portugal favors enclisis).",
                            startIdx: wi, endIdx: nxtWi
                        ))
                }
            }
        }
    }

    private func detectPersInfAndFutSubj(
        tokens: [UniversalToken], wordIdxs: [Int], into out: inout [ClauseBracket]
    ) {
        for (k, wi) in wordIdxs.enumerated() {
            guard let p = tokens[wi].primary else { continue }
            if p.features["form"] == "pers_inf" {
                let trigWi =
                    (max(0, k - 3)..<k).map { wordIdxs[$0] }
                    .first { Self.persInfConstrTriggers.contains(Self.foldPt(tokens[$0].raw)) } ?? wi
                out.append(
                    ClauseBracket(
                        type: "personal_infinitive", shortLabel: "pers. inf.",
                        label: "Personal infinitive (\(tokens[wi].raw))",
                        surface: trigWi != wi ? "\(tokens[trigWi].raw) … \(tokens[wi].raw)" : tokens[wi].raw,
                        explanation:
                            "“\(tokens[wi].raw)” conjugates the infinitive “\(p.lemma)” for person/number — unique to Portuguese!",
                        startIdx: trigWi, endIdx: wi
                    ))
            } else if p.features["mood"] == "fut_subj" {
                let trigWi = findFutSubjTriggerIndex(tokens: tokens, wordIdxs: wordIdxs, k: k)
                out.append(
                    ClauseBracket(
                        type: "future_subjunctive", shortLabel: "fut. subj.",
                        label: "Future subjunctive (\(tokens[wi].raw))",
                        surface: trigWi != wi ? "\(tokens[trigWi].raw) … \(tokens[wi].raw)" : tokens[wi].raw,
                        explanation:
                            "Portuguese uses the future subjunctive “\(tokens[wi].raw)” (\(p.lemma)) for open future conditions/time clauses.",
                        startIdx: trigWi, endIdx: wi
                    ))
            }
        }
    }

    private func clauseBackNorms(
        rawPieces: [RawPiece], wPieceIdxs: [Int], wNorms: [String], wOrd: Int, maxWords: Int
    ) -> [String] {
        guard wOrd > 0 else { return [] }
        var startOrd = wOrd
        let minOrd = max(0, wOrd - maxWords)
        for j in stride(from: wOrd - 1, through: minOrd, by: -1) {
            let hasBreak = ((wPieceIdxs[j] + 1)..<wPieceIdxs[j + 1]).contains { pi in
                rawPieces[pi].kind == "punct"
                    && rawPieces[pi].raw.contains { Self.clauseBreakChars.contains($0) }
            }
            if hasBreak { break }
            startOrd = j
        }
        return Array(wNorms[startOrd..<wOrd])
    }

    private func findFutSubjTriggerIndex(tokens: [UniversalToken], wordIdxs: [Int], k: Int) -> Int {
        let wi = wordIdxs[k]
        guard k > 0 else { return wi }
        var clauseStart = k
        let minK = max(0, k - 4)
        for j in stride(from: k - 1, through: minK, by: -1) {
            let hasBreak = ((wordIdxs[j] + 1)..<wordIdxs[j + 1]).contains { ti in
                tokens[ti].kind == "punct"
                    && tokens[ti].raw.contains { Self.clauseBreakChars.contains($0) }
            }
            if hasBreak { break }
            clauseStart = j
        }
        if clauseStart < k - 1 {
            for j in clauseStart..<(k - 1) {
                let bigram = "\(Self.foldPt(tokens[wordIdxs[j]].raw)) \(Self.foldPt(tokens[wordIdxs[j + 1]].raw))"
                if store.futSubjTriggers.contains(bigram) { return wordIdxs[j] }
            }
        }
        for j in max(clauseStart, k - 3)..<k
        where store.futSubjTriggers.contains(Self.foldPt(tokens[wordIdxs[j]].raw)) {
            return wordIdxs[j]
        }
        return wi
    }

    private func detectPeriphrasticAndSubj(
        tokens: [UniversalToken], wordIdxs: [Int], paddedJoined: String, into out: inout [ClauseBracket]
    ) {
        if wordIdxs.count >= 2 {
            for k in 0..<(wordIdxs.count - 1) {
                let wi1 = wordIdxs[k], wi2 = wordIdxs[k + 1]
                guard let p1 = tokens[wi1].primary, let p2 = tokens[wi2].primary else { continue }
                if p1.lemma == "estar" && p2.features["form"] == "gerund" {
                    out.append(
                        ClauseBracket(
                            type: "progressive_br", shortLabel: "BR prog",
                            label: "Ongoing action (BR estar + gerúndio)",
                            surface: "\(tokens[wi1].raw) \(tokens[wi2].raw)",
                            explanation:
                                "Brazilian Portuguese forms ongoing actions with estar + -ndo (Portugal uses estar a + infinitive).",
                            startIdx: wi1, endIdx: wi2
                        ))
                } else if p1.lemma == "estar" && tokens[wi2].raw.lowercased() == "a" && k + 2 < wordIdxs.count {
                    let wi3 = wordIdxs[k + 2]
                    if tokens[wi3].primary?.features["form"] == "inf" {
                        out.append(
                            ClauseBracket(
                                type: "progressive_pt", shortLabel: "PT prog",
                                label: "Ongoing action (PT estar a + infinitivo)",
                                surface: "\(tokens[wi1].raw) a \(tokens[wi3].raw)",
                                explanation:
                                    "European Portuguese forms ongoing actions with estar a + infinitive (Brazil uses estar + -ndo).",
                                startIdx: wi1, endIdx: wi3
                            ))
                    }
                } else if p1.lemma == "ter" && Self.terPresNorms.contains(Self.foldPt(tokens[wi1].raw))
                    && p2.features["form"] == "ptcp"
                {
                    out.append(
                        ClauseBracket(
                            type: "ter_ongoing_perfect", shortLabel: "ter+ptcp",
                            label: "Iterative ongoing perfect (ter + particípio)",
                            surface: "\(tokens[wi1].raw) \(tokens[wi2].raw)",
                            explanation:
                                "“\(tokens[wi1].raw) \(tokens[wi2].raw)” means “have been doing repeatedly lately” — NOT a single finished event!",
                            startIdx: wi1, endIdx: wi2
                        ))
                }
            }
        }
        for trig in store.subjTriggers where paddedJoined.contains(" \(trig) ") {
            let subjWi = wordIdxs.first { tokens[$0].primary?.features["mood"] == "subj" } ?? -1
            let surf = subjWi >= 0 ? "\(trig) … \(tokens[subjWi].raw)" : trig
            let tail = subjWi >= 0 ? " on “\(tokens[subjWi].raw)”." : "."
            out.append(
                ClauseBracket(
                    type: "subjunctive_trigger", shortLabel: "subj", label: "Subjunctive trigger (\(trig))",
                    surface: surf, explanation: "“\(trig)” triggers the Portuguese subjunctive mood\(tail)",
                    startIdx: wordIdxs.first ?? -1, endIdx: subjWi
                ))
            break
        }
    }

    private static func containsMatch(_ text: String, regex: NSRegularExpression) -> Bool {
        let len = (text as NSString).length
        guard len > 0 else { return false }
        return regex.firstMatch(in: text, range: NSRange(location: 0, length: len)) != nil
    }

    private static func isAsciiDigits(_ text: String) -> Bool {
        !text.isEmpty && text.unicodeScalars.allSatisfy { $0.value >= 0x30 && $0.value <= 0x39 }
    }

    private static func startsWithAsciiDigit(_ text: String) -> Bool {
        guard let first = text.unicodeScalars.first else { return false }
        return first.value >= 0x30 && first.value <= 0x39
    }

    private static func nonEmptySenses(_ raw: String, limit: Int) -> [String] {
        Array(raw.components(separatedBy: " | ").filter { !$0.isEmpty }.prefix(limit))
    }
}
