import Foundation

final class FrGrammarAnalyzer {
    private let store: GrammarV2PackStore
    private let paradigmCache = GrammarLRUCache<String, [String: String]>(capacity: 1024)

    private struct RawPiece {
        let kind: String
        let raw: String
        let startUtf16: Int
        let endUtf16: Int
    }

    private struct ContrSpec: Sendable {
        let p1: String
        let p2: String
        let gloss: String
        let cardId: String
        let features: [String: String]
    }

    private struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
    }

    private struct AuxFormSpec: Sendable {
        let subpos: String
        let features: [String: String]
    }

    private struct ElidedStaticSpec: Sendable {
        let reading: String
        let gloss: String
        let sense: String
        let lemma: String
        let pos: String
        let subpos: String
        let morphGloss: String
        let morphRole: String
        let features: [String: String]
        let note: String
        let cardId: String
        let conceptPos: String
        let extraConcepts: [String]
    }

    private static let rawChunkRegex = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÀ-ÖØ-öø-ÿŒœÆæ0-9][A-Za-zÀ-ÖØ-öø-ÿŒœÆæ0-9\p{Mn}]*+(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿŒœÆæ0-9][A-Za-zÀ-ÖØ-öø-ÿŒœÆæ0-9\p{Mn}]*+)*+['’]?|[.,!?;:()\[\]"“”«»—–…]+|\s+|."#,
        options: [.dotMatchesLineSeparators]
    )
    private static let elisionPrefixRegex = try! NSRegularExpression(
        pattern: #"^(jusqu|lorsqu|puisqu|quoiqu|[ldqjncmst])['’](?=[A-Za-zÀ-ÖØ-öø-ÿŒœÆæ])"#,
        options: [.caseInsensitive]
    )
    private static let invPronSuffixRegex = try! NSRegularExpression(
        pattern:
            #"^([A-Za-zÀ-ÖØ-öø-ÿŒœÆæ][A-Za-zÀ-ÖØ-öø-ÿŒœÆæ\p{Mn}]+)(-t-(?:il|elle|on)|-(?:je|tu|il|ils|elle|elles|on|nous|vous|ce|ci|là|la\p{Mn}*))$"#,
        options: [.caseInsensitive]
    )
    private static let impEncliticRegex = try! NSRegularExpression(
        pattern:
            #"^([A-Za-zÀ-ÖØ-öø-ÿŒœÆæ][A-Za-zÀ-ÖØ-öø-ÿŒœÆæ\p{Mn}]+)(-(?:le|la|les|lui|leur))?(-(?:moi|toi|nous|vous|lui|leur|le|la|les|y|en))$"#,
        options: [.caseInsensitive]
    )
    private static let vowelInitialRegex = try! NSRegularExpression(
        pattern: #"^[aeiouyàâäéèêëîïôöùûüœæh]"#,
        options: [.caseInsensitive]
    )
    private static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–…]+$"#)
    private static let frLetterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÀ-ÖØ-öø-ÿŒœÆæ]"#)

    private static let paradigmTargets: [(String, String)] = [
        ("1s_pres", "V;IND;PRS;1;SG"), ("3s_pres", "V;IND;PRS;3;SG"),
        ("1p_pres", "V;IND;PRS;1;PL"), ("1s_impf", "V;IND;PST;IPFV;1;SG"),
        ("1s_fut", "V;IND;FUT;1;SG"), ("1s_sbjv", "V;SBJV;PRS;1;SG"),
        ("participle", "V.PTCP;PST;MASC;SG")
    ]
    private static let verbLookalikeHints: Set<String> = [
        "est", "sont", "suis", "es", "sommes", "etes", "etait", "etaient", "sera", "soit",
        "a", "ai", "as", "avons", "avez", "ont", "avait", "avaient", "aura", "ait", "va",
        "vais", "vont", "peut", "veut", "doit", "faut", "fait", "dit", "voit", "sait", "y",
        "en", "lui", "leur"
    ]
    private static let keepWholeApos: Set<String> = [
        "aujourd'hui", "quelqu'un", "quelqu'une", "quelques-uns", "quelques-unes",
        "main-d'oeuvre", "chef-d'oeuvre", "chefs-d'oeuvre", "hors-d'oeuvre",
        "presqu'ile", "prud'homme", "prud'hommes", "entr'acte", "trompe-l'oeil",
        "porte-d'or", "didn't", "don't"
    ]
    private static let keepHyphenCompounds: Set<String> = [
        "peut-etre", "rendez-vous", "au-dela", "au-dessus", "au-dessous", "entre-temps",
        "c'est-a-dire", "vis-a-vis", "apres-midi", "week-end", "grand-pere", "grand-mere",
        "grands-parents", "petit-fils", "petite-fille", "beau-pere", "belle-mere",
        "sud-est", "sud-ouest", "nord-est", "nord-ouest", "etats-unis", "royaume-uni",
        "grande-bretagne", "basse-autriche", "basse-californie", "haute-garonne",
        "asie-pacifique", "porte-parole", "savoir-faire", "laissez-passer", "soi-disant"
    ]
    private static let demPronStems: Set<String> = ["celui", "celle", "ceux", "celles"]
    private static let negCardNorms: Set<String> = [
        "ne", "n'", "pas", "jamais", "rien", "personne", "aucun", "aucune", "guere", "ni"
    ]
    private static let meTeSeNorms: Set<String> = ["me", "m'", "te", "t'", "se", "s'"]
    private static let leCliticNorms: Set<String> = ["le", "la", "l'", "les"]
    private static let posDefaultCard: [String: String] = [
        "pron": "fr:pron:subj_tonic", "det": "fr:det:core", "prep": "fr:prep:core",
        "conj": "fr:conj:core", "conj_sub": "fr:conj:core", "adj": "fr:pos:adj",
        "adv": "fr:pos:adv", "part": "fr:pos:adv", "intj": "fr:pos:adv",
        "propn": "fr:pos:propn_num", "num": "fr:pos:propn_num"
    ]
    private static let ptcpEndings = ["ée", "ées", "és", "ie", "ies", "ue", "ues"]
    private static let invGlossMap: [String: String] = [
        "il": "he/it", "elle": "she/it", "ils": "they (m.)", "elles": "they (f.)",
        "on": "one/we", "ce": "it/that", "je": "I", "tu": "you", "nous": "we",
        "vous": "you", "moi": "me", "toi": "you", "lui": "to him/her",
        "leur": "to them", "y": "there", "en": "of it", "ci": "here",
        "là": "there", "la": "there"
    ]
    private static let elidedDNegPrev: Set<String> = ["pas", "plus", "jamais", "rien", "point"]
    private static let elidedDAdjNext: Set<String> = [
        "autres", "bons", "bonnes", "grands", "grandes", "nouveaux", "nouvelles"
    ]
    private static let queConjPrev: Set<String> = [
        "alors", "bien", "parce", "pendant", "tandis", "autant", "plus", "moins", "aussi",
        "sans", "avant", "apres", "depuis", "des", "jusqu'"
    ]
    private static let tuColloqNext: Set<String> = [
        "as", "es", "avais", "etais", "auras", "iras", "inquiete", "inquietes"
    ]
    private static let tuColloqBlockPrev: Set<String> = ["je", "il", "elle", "on", "ne", "qui"]
    private static let elidedSubMap: [String: String] = [
        "jusqu": "until / up to", "lorsqu": "when", "puisqu": "since", "quoiqu": "although"
    ]
    private static let elidedStaticMap: [String: ElidedStaticSpec] = [
        "n": ElidedStaticSpec(
            reading: "/n/", gloss: "not (ne…)", sense: "elided pre-verbal negator ne before vowel/mute h",
            lemma: "ne", pos: "adv", subpos: "neg proclitic", morphGloss: "not", morphRole: "particle",
            features: ["neg": "yes", "elided": "yes"],
            note: "First half of French two-part negation (n’… pas / plus / jamais / rien).",
            cardId: "fr:elision:ne", conceptPos: "part", extraConcepts: ["fr:ne_pas_negation", "fr:elision_liaison"]
        ),
        "c": ElidedStaticSpec(
            reading: "/s/", gloss: "it / that", sense: "elided demonstrative pronoun ce before être (c’est / c’était)",
            lemma: "ce", pos: "pron", subpos: "dem", morphGloss: "it/that", morphRole: "pron",
            features: ["elided": "yes"],
            note: "ce elides to c’ before forms of être starting with e- (c’est, c’était).",
            cardId: "fr:elision:ce", conceptPos: "pron", extraConcepts: ["fr:elision_liaison"]
        ),
        "m": ElidedStaticSpec(
            reading: "/m/", gloss: "me / to me", sense: "elided 1st-person object/reflexive clitic me",
            lemma: "me", pos: "pron", subpos: "1sg clitic", morphGloss: "me", morphRole: "clitic",
            features: ["per": "1", "num": "sg", "elided": "yes"],
            note: "Object/reflexive clitic me elided before a vowel or mute h.",
            cardId: "fr:clitic:me_te_se", conceptPos: "pron", extraConcepts: ["fr:clitic_order", "fr:elision_liaison"]
        )
    ]
    private static let contrFr: [String: ContrSpec] = [
        "au": ContrSpec(
            p1: "à", p2: "le", gloss: "to/at the (m.)", cardId: "fr:contr:au", features: ["gen": "m", "num": "sg"]),
        "aux": ContrSpec(p1: "à", p2: "les", gloss: "to/at the (pl.)", cardId: "fr:contr:au", features: ["num": "pl"]),
        "du": ContrSpec(
            p1: "de", p2: "le", gloss: "of the / some (m.)", cardId: "fr:contr:du", features: ["gen": "m", "num": "sg"]),
        "duquel": ContrSpec(
            p1: "de", p2: "lequel", gloss: "of which (m.sg.)", cardId: "fr:contr:du",
            features: ["gen": "m", "num": "sg"]),
        "desquels": ContrSpec(
            p1: "de", p2: "lesquels", gloss: "of which (m.pl.)", cardId: "fr:contr:du",
            features: ["gen": "m", "num": "pl"]),
        "desquelles": ContrSpec(
            p1: "de", p2: "lesquelles", gloss: "of which (f.pl.)", cardId: "fr:contr:du",
            features: ["gen": "f", "num": "pl"]),
        "auquel": ContrSpec(
            p1: "à", p2: "lequel", gloss: "to which (m.sg.)", cardId: "fr:contr:au", features: ["gen": "m", "num": "sg"]
        ),
        "auxquels": ContrSpec(
            p1: "à", p2: "lesquels", gloss: "to which (m.pl.)", cardId: "fr:contr:au",
            features: ["gen": "m", "num": "pl"]),
        "auxquelles": ContrSpec(
            p1: "à", p2: "lesquelles", gloss: "to which (f.pl.)", cardId: "fr:contr:au",
            features: ["gen": "f", "num": "pl"])
    ]
    private static let lePrepPrev: Set<String> = [
        "dans", "sur", "pour", "avec", "sans", "chez", "par", "vers", "sous", "entre",
        "contre", "de", "à", "a"
    ]
    private static let cePronNext: Set<String> = [
        "est", "sont", "etait", "etaient", "sera", "serait", "soit", "qui", "que", "qu'", "dont"
    ]
    private static let estCompassPrev: Set<String> = ["l'", "au", "du", "nord", "sud"]
    private static let detPrev: Set<String> = [
        "le", "la", "les", "l'", "un", "une", "des", "du", "au", "aux", "mon", "ma", "mes",
        "ton", "ta", "tes", "son", "sa", "ses", "notre", "nos", "votre", "vos", "leur",
        "leurs", "ce", "cet", "cette", "ces", "quelques", "plusieurs"
    ]
    private static let auxPrev: Set<String> = [
        "ai", "as", "a", "avons", "avez", "ont", "avais", "avait", "avaient", "suis", "es",
        "est", "sommes", "etes", "sont", "etais", "etait", "etaient", "ete", "etre",
        "avoir", "pas", "deja", "bien", "jamais", "plus"
    ]
    private static let closedLexPos: Set<String> = ["prep", "conj", "det", "pron", "adv", "intj"]
    private static let preverbClitics: Set<String> = [
        "me", "m'", "te", "t'", "se", "s'", "nous", "vous", "le", "la", "l'", "les", "lui", "leur", "y", "en"
    ]
    private static let negSecond: Set<String> = [
        "pas", "jamais", "plus", "rien", "personne", "aucun", "aucune", "guere", "guère", "point", "ni"
    ]
    private static let pcMidAdverbs: Set<String> = [
        "pas", "jamais", "plus", "deja", "bien", "encore", "toujours", "tout", "rien"
    ]
    private static let cliticPrevSubjects: Set<String> = [
        "je", "tu", "il", "elle", "on", "ils", "elles", "ne", "n'", "qui"
    ]
    private static let singleCliticTriggers: Set<String> = ["y", "en", "lui", "leur"]
    private static let hAspireNorms: Set<String> = [
        "ha", "hache", "haches", "haie", "haies", "haine", "haines", "hair", "hais", "hait",
        "haissent", "haissez", "haissons", "hall", "halls", "halte", "haltes", "hamac", "hamacs",
        "hamburger", "hamburgers", "hamster", "hamsters", "hanche", "hanches", "handball",
        "handicap", "handicape", "handicapes", "handicaps", "hangar", "hangars", "hante", "hanter",
        "harangue", "harcele", "harcelement", "harceler", "hardi", "hardie", "hardware", "hareng",
        "harengs", "harem", "harems", "haricot", "haricots", "harpe", "harpes", "hasard", "hasards",
        "hashtag", "hashtags", "hate", "hater", "hausse", "hausses", "hausser", "haut", "haute",
        "hautement", "hautes", "hauteur", "hauteurs", "hauts", "havre", "he", "hein", "herisse",
        "herisser", "herisson", "hernie", "heron", "herons", "heros", "hetre", "hetres", "heu",
        "heurt", "heurte", "heurter", "heurts", "hibou", "hiboux", "hideuse", "hideux",
        "hierarchie", "hierarchies", "hippie", "hippies", "hisse", "hisser", "hit", "hits", "hmm",
        "ho", "hobbies", "hobby", "hobbys", "hockey", "holding", "hollandais", "hollandaise",
        "hollande", "homard", "homards", "home", "hongrie", "hongrois", "hongroise", "honte",
        "hontes", "honteuse", "honteux", "hop", "hoquet", "horde", "hordes", "hors", "hot",
        "hotdog", "hotte", "hottes", "houblon", "houle", "hourra", "housse", "housses", "hublot",
        "hublots", "huer", "huit", "huitieme", "hurle", "hurlement", "hurler", "husky", "hutte",
        "huttes", "hyene", "hyenes"
    ]
    private static let liaisonTriggers: [String: String] = [
        "les": "[lez‿]", "des": "[dez‿]", "ces": "[sez‿]", "mes": "[mez‿]",
        "tes": "[tez‿]", "ses": "[sez‿]", "aux": "[oz‿]", "nous": "[nuz‿]",
        "vous": "[vuz‿]", "ils": "[ilz‿]", "elles": "[ɛlz‿]", "un": "[œ̃n‿]",
        "on": "[ɔ̃n‿]", "en": "[ɑ̃n‿]", "mon": "[mɔ̃n‿]", "ton": "[tɔ̃n‿]",
        "son": "[sɔ̃n‿]", "est": "[ɛt‿]", "c'est": "[sɛt‿]", "petit": "[pətit‿]",
        "grand": "[ɡʁɑ̃t‿]", "tout": "[tut‿]", "très": "[tʁɛz‿]"
    ]
    private static let etreForms: [String: AuxFormSpec] = [
        "est": AuxFormSpec(subpos: "3s pres", features: ["per": "3", "num": "sg", "tense": "pres"]),
        "sont": AuxFormSpec(subpos: "3p pres", features: ["per": "3", "num": "pl", "tense": "pres"]),
        "suis": AuxFormSpec(subpos: "1s pres", features: ["per": "1", "num": "sg", "tense": "pres"]),
        "es": AuxFormSpec(subpos: "2s pres", features: ["per": "2", "num": "sg", "tense": "pres"]),
        "sommes": AuxFormSpec(subpos: "1p pres", features: ["per": "1", "num": "pl", "tense": "pres"]),
        "êtes": AuxFormSpec(subpos: "2p pres", features: ["per": "2", "num": "pl", "tense": "pres"]),
        "était": AuxFormSpec(subpos: "3s impf", features: ["per": "3", "num": "sg", "tense": "impf"]),
        "étaient": AuxFormSpec(subpos: "3p impf", features: ["per": "3", "num": "pl", "tense": "impf"]),
        "étais": AuxFormSpec(subpos: "1/2s impf", features: ["num": "sg", "tense": "impf"]),
        "étions": AuxFormSpec(subpos: "1p impf", features: ["per": "1", "num": "pl", "tense": "impf"]),
        "sera": AuxFormSpec(subpos: "3s fut", features: ["per": "3", "num": "sg", "tense": "fut"]),
        "seront": AuxFormSpec(subpos: "3p fut", features: ["per": "3", "num": "pl", "tense": "fut"]),
        "serait": AuxFormSpec(subpos: "3s cond", features: ["per": "3", "num": "sg", "mood": "cond"]),
        "soit": AuxFormSpec(subpos: "3s subj", features: ["per": "3", "num": "sg", "mood": "subj"]),
        "soient": AuxFormSpec(subpos: "3p subj", features: ["per": "3", "num": "pl", "mood": "subj"]),
        "été": AuxFormSpec(subpos: "participle", features: ["form": "ptcp"]),
        "fus": AuxFormSpec(subpos: "1/2s past", features: ["tense": "past"]),
        "fut": AuxFormSpec(subpos: "3s past", features: ["per": "3", "num": "sg", "tense": "past"])
    ]
    private static let avoirForms: [String: AuxFormSpec] = [
        "a": AuxFormSpec(subpos: "3s pres", features: ["per": "3", "num": "sg", "tense": "pres"]),
        "ai": AuxFormSpec(subpos: "1s pres", features: ["per": "1", "num": "sg", "tense": "pres"]),
        "as": AuxFormSpec(subpos: "2s pres", features: ["per": "2", "num": "sg", "tense": "pres"]),
        "avons": AuxFormSpec(subpos: "1p pres", features: ["per": "1", "num": "pl", "tense": "pres"]),
        "avez": AuxFormSpec(subpos: "2p pres", features: ["per": "2", "num": "pl", "tense": "pres"]),
        "ont": AuxFormSpec(subpos: "3p pres", features: ["per": "3", "num": "pl", "tense": "pres"]),
        "avait": AuxFormSpec(subpos: "3s impf", features: ["per": "3", "num": "sg", "tense": "impf"]),
        "avaient": AuxFormSpec(subpos: "3p impf", features: ["per": "3", "num": "pl", "tense": "impf"]),
        "avais": AuxFormSpec(subpos: "1/2s impf", features: ["num": "sg", "tense": "impf"]),
        "aura": AuxFormSpec(subpos: "3s fut", features: ["per": "3", "num": "sg", "tense": "fut"]),
        "auront": AuxFormSpec(subpos: "3p fut", features: ["per": "3", "num": "pl", "tense": "fut"]),
        "aurait": AuxFormSpec(subpos: "3s cond", features: ["per": "3", "num": "sg", "mood": "cond"]),
        "ait": AuxFormSpec(subpos: "3s subj", features: ["per": "3", "num": "sg", "mood": "subj"]),
        "aient": AuxFormSpec(subpos: "3p subj", features: ["per": "3", "num": "pl", "mood": "subj"]),
        "eu": AuxFormSpec(subpos: "participle", features: ["form": "ptcp"])
    ]
    private static let closedExact: [String: ClosedSpec] = [
        "à": ClosedSpec(pos: "prep", lemma: "à", gloss: "to / at / in", subpos: ""),
        "de": ClosedSpec(pos: "prep", lemma: "de", gloss: "of / from", subpos: ""),
        "dans": ClosedSpec(pos: "prep", lemma: "dans", gloss: "in / inside", subpos: ""),
        "sur": ClosedSpec(pos: "prep", lemma: "sur", gloss: "on / about", subpos: ""),
        "pour": ClosedSpec(pos: "prep", lemma: "pour", gloss: "for / to", subpos: ""),
        "avec": ClosedSpec(pos: "prep", lemma: "avec", gloss: "with", subpos: ""),
        "sans": ClosedSpec(pos: "prep", lemma: "sans", gloss: "without", subpos: ""),
        "par": ClosedSpec(pos: "prep", lemma: "par", gloss: "by / through", subpos: ""),
        "chez": ClosedSpec(pos: "prep", lemma: "chez", gloss: "at [someone’s] place", subpos: ""),
        "vers": ClosedSpec(pos: "prep", lemma: "vers", gloss: "toward / around", subpos: ""),
        "depuis": ClosedSpec(pos: "prep", lemma: "depuis", gloss: "since / for", subpos: ""),
        "pendant": ClosedSpec(pos: "prep", lemma: "pendant", gloss: "during / for", subpos: ""),
        "contre": ClosedSpec(pos: "prep", lemma: "contre", gloss: "against", subpos: ""),
        "entre": ClosedSpec(pos: "prep", lemma: "entre", gloss: "between / among", subpos: ""),
        "sous": ClosedSpec(pos: "prep", lemma: "sous", gloss: "under", subpos: ""),
        "selon": ClosedSpec(pos: "prep", lemma: "selon", gloss: "according to", subpos: ""),
        "et": ClosedSpec(pos: "conj", lemma: "et", gloss: "and", subpos: ""),
        "mais": ClosedSpec(pos: "conj", lemma: "mais", gloss: "but", subpos: ""),
        "ou": ClosedSpec(pos: "conj", lemma: "ou", gloss: "or", subpos: ""),
        "où": ClosedSpec(pos: "adv", lemma: "où", gloss: "where / when", subpos: ""),
        "là": ClosedSpec(pos: "adv", lemma: "là", gloss: "there / here", subpos: ""),
        "donc": ClosedSpec(pos: "conj", lemma: "donc", gloss: "so / therefore", subpos: ""),
        "car": ClosedSpec(pos: "conj", lemma: "car", gloss: "for / because", subpos: ""),
        "comme": ClosedSpec(pos: "conj_sub", lemma: "comme", gloss: "as / like / since", subpos: ""),
        "quand": ClosedSpec(pos: "conj_sub", lemma: "quand", gloss: "when", subpos: ""),
        "si": ClosedSpec(pos: "conj_sub", lemma: "si", gloss: "if / so / yes!", subpos: ""),
        "un": ClosedSpec(pos: "det", lemma: "un", gloss: "a / one (m.)", subpos: "m"),
        "une": ClosedSpec(pos: "det", lemma: "un", gloss: "a / one (f.)", subpos: "f"),
        "mon": ClosedSpec(pos: "det", lemma: "mon", gloss: "my (m.)", subpos: "m"),
        "ma": ClosedSpec(pos: "det", lemma: "mon", gloss: "my (f.)", subpos: "f"),
        "mes": ClosedSpec(pos: "det", lemma: "mon", gloss: "my (pl.)", subpos: "pl"),
        "ton": ClosedSpec(pos: "det", lemma: "ton", gloss: "your (m.)", subpos: "m"),
        "ta": ClosedSpec(pos: "det", lemma: "ton", gloss: "your (f.)", subpos: "f"),
        "tes": ClosedSpec(pos: "det", lemma: "ton", gloss: "your (pl.)", subpos: "pl"),
        "son": ClosedSpec(pos: "det", lemma: "son", gloss: "his / her / its (m.)", subpos: "m"),
        "sa": ClosedSpec(pos: "det", lemma: "son", gloss: "his / her / its (f.)", subpos: "f"),
        "ses": ClosedSpec(pos: "det", lemma: "son", gloss: "his / her / its (pl.)", subpos: "pl"),
        "notre": ClosedSpec(pos: "det", lemma: "notre", gloss: "our", subpos: "sg"),
        "nos": ClosedSpec(pos: "det", lemma: "notre", gloss: "our (pl.)", subpos: "pl"),
        "votre": ClosedSpec(pos: "det", lemma: "votre", gloss: "your", subpos: "sg"),
        "vos": ClosedSpec(pos: "det", lemma: "votre", gloss: "your (pl.)", subpos: "pl"),
        "leurs": ClosedSpec(pos: "det", lemma: "leur", gloss: "their (pl.)", subpos: "pl"),
        "cet": ClosedSpec(pos: "det", lemma: "ce", gloss: "this (m. + vowel)", subpos: "m"),
        "cette": ClosedSpec(pos: "det", lemma: "ce", gloss: "this (f.)", subpos: "f"),
        "ces": ClosedSpec(pos: "det", lemma: "ce", gloss: "these / those", subpos: "pl"),
        "je": ClosedSpec(pos: "pron", lemma: "je", gloss: "I", subpos: "1sg"),
        "tu": ClosedSpec(pos: "pron", lemma: "tu", gloss: "you (informal)", subpos: "2sg"),
        "il": ClosedSpec(pos: "pron", lemma: "il", gloss: "he / it", subpos: "3sg m"),
        "elle": ClosedSpec(pos: "pron", lemma: "elle", gloss: "she / it", subpos: "3sg f"),
        "on": ClosedSpec(pos: "pron", lemma: "on", gloss: "we / one", subpos: "3sg"),
        "nous": ClosedSpec(pos: "pron", lemma: "nous", gloss: "we / us", subpos: "1pl"),
        "vous": ClosedSpec(pos: "pron", lemma: "vous", gloss: "you (polite/pl.)", subpos: "2pl"),
        "ils": ClosedSpec(pos: "pron", lemma: "il", gloss: "they (m.)", subpos: "3pl m"),
        "elles": ClosedSpec(pos: "pron", lemma: "elle", gloss: "they (f.)", subpos: "3pl f"),
        "moi": ClosedSpec(pos: "pron", lemma: "moi", gloss: "me (tonic)", subpos: "1sg"),
        "toi": ClosedSpec(pos: "pron", lemma: "toi", gloss: "you (tonic)", subpos: "2sg"),
        "lui": ClosedSpec(pos: "pron", lemma: "lui", gloss: "to him/her · him", subpos: "3sg"),
        "eux": ClosedSpec(pos: "pron", lemma: "eux", gloss: "them (m. tonic)", subpos: "3pl"),
        "me": ClosedSpec(pos: "pron", lemma: "me", gloss: "me / to me", subpos: "1sg"),
        "te": ClosedSpec(pos: "pron", lemma: "te", gloss: "you / to you", subpos: "2sg"),
        "se": ClosedSpec(pos: "pron", lemma: "se", gloss: "oneself / each other", subpos: "3"),
        "qui": ClosedSpec(pos: "pron", lemma: "qui", gloss: "who / which (subj.)", subpos: "rel"),
        "dont": ClosedSpec(pos: "pron", lemma: "dont", gloss: "whose / of which", subpos: "rel"),
        "cela": ClosedSpec(pos: "pron", lemma: "cela", gloss: "that", subpos: "dem"),
        "ça": ClosedSpec(pos: "pron", lemma: "ça", gloss: "that / it", subpos: "dem"),
        "ceci": ClosedSpec(pos: "pron", lemma: "ceci", gloss: "this", subpos: "dem"),
        "celui": ClosedSpec(pos: "pron", lemma: "celui", gloss: "the one (m.)", subpos: "m"),
        "celle": ClosedSpec(pos: "pron", lemma: "celui", gloss: "the one (f.)", subpos: "f"),
        "ceux": ClosedSpec(pos: "pron", lemma: "celui", gloss: "those / the ones", subpos: "m.pl"),
        "celles": ClosedSpec(pos: "pron", lemma: "celui", gloss: "those (f.)", subpos: "f.pl"),
        "y": ClosedSpec(pos: "pron", lemma: "y", gloss: "there / to it", subpos: "clitic"),
        "ne": ClosedSpec(pos: "adv", lemma: "ne", gloss: "not (ne…)", subpos: "neg"),
        "pas": ClosedSpec(pos: "adv", lemma: "pas", gloss: "not", subpos: "neg"),
        "plus": ClosedSpec(pos: "adv", lemma: "plus", gloss: "more / no more", subpos: "deg/neg"),
        "jamais": ClosedSpec(pos: "adv", lemma: "jamais", gloss: "never / ever", subpos: "neg"),
        "rien": ClosedSpec(pos: "pron", lemma: "rien", gloss: "nothing", subpos: "neg"),
        "très": ClosedSpec(pos: "adv", lemma: "très", gloss: "very", subpos: ""),
        "bien": ClosedSpec(pos: "adv", lemma: "bien", gloss: "well / very", subpos: ""),
        "aussi": ClosedSpec(pos: "adv", lemma: "aussi", gloss: "also / as", subpos: ""),
        "même": ClosedSpec(pos: "adv", lemma: "même", gloss: "even / same", subpos: ""),
        "encore": ClosedSpec(pos: "adv", lemma: "encore", gloss: "still / again", subpos: ""),
        "déjà": ClosedSpec(pos: "adv", lemma: "déjà", gloss: "already", subpos: ""),
        "toujours": ClosedSpec(pos: "adv", lemma: "toujours", gloss: "always / still", subpos: "")
    ]

    init(store: GrammarV2PackStore) {
        self.store = store
    }

    static func foldFr(_ value: String) -> String {
        let lowered = value.lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "œ", with: "oe")
            .replacingOccurrences(of: "æ", with: "ae")
        var out = ""
        for scalar in lowered.decomposedStringWithCanonicalMapping.unicodeScalars
        where scalar.properties.generalCategory != .nonspacingMark {
            out.unicodeScalars.append(scalar)
        }
        return out
    }

    static func humanFrFeats(_ feats: String) -> ([String: String], [String], String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        if parts.contains("NFIN") { return (["form": "inf"], ["fr:form:NFIN"], "infinitive") }
        if parts.contains("V.CVB") || (parts.contains("V.PTCP") && parts.contains("PRS")) {
            return (["form": "prs.ptcp"], ["fr:form:PRS_PTCP"], "pres. participle")
        }
        if parts.contains("V.PTCP") {
            var f: [String: String] = ["form": "ptcp"]
            if parts.contains("FEM") { f["gen"] = "f" } else if parts.contains("MASC") { f["gen"] = "m" }
            if parts.contains("PL") { f["num"] = "pl" } else if parts.contains("SG") { f["num"] = "sg" }
            return (f, ["fr:form:PTCP"], "past participle")
        }
        var f: [String: String] = [:]
        var cards: [String] = []
        decodeFrMoodAndTense(parts, f: &f, cards: &cards)
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("FEM") { f["gen"] = "f" } else if parts.contains("MASC") { f["gen"] = "m" }
        let perNum = f["per"].map { "\($0)\(f["num"] ?? "")" } ?? (f["num"] ?? "")
        let lbl = [perNum, f["gen"] ?? "", f["tense"] ?? "", f["mood"] ?? ""]
            .filter { !$0.isEmpty }.joined(separator: " ")
        return (f, cards, lbl)
    }

    private static func decodeFrMoodAndTense(
        _ parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("fr:mood:SBJV")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("fr:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("fr:mood:COND")
        } else if parts.contains("IND") {
            f["mood"] = "ind"
        }
        let mood = f["mood"]
        if parts.contains("PST") && parts.contains("IPFV") {
            f["tense"] = "impf"
            cards.append("fr:tense:IPFV")
        } else if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("fr:tense:PST_PFV")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("fr:tense:FUT")
        } else if parts.contains("PRS") && mood != "subj" && mood != "imp" && mood != "cond" {
            f["tense"] = "pres"
            cards.append("fr:tense:PRS")
        }
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = collectRawPieces(text)
        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        let wordPieceIdxs = rawPieces.enumerated().compactMap {
            ($0.element.kind == "word" || $0.element.kind == "num_tok") ? $0.offset : nil
        }
        var pieceToOrd: [Int: Int] = [:]
        for (ord, pi) in wordPieceIdxs.enumerated() { pieceToOrd[pi] = ord }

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
            let wOrd = pieceToOrd[pi] ?? 0
            let prevW = wOrd > 0 ? rawPieces[wordPieceIdxs[wOrd - 1]].raw : ""
            let nextW = (wOrd + 1 < wordPieceIdxs.count) ? rawPieces[wordPieceIdxs[wOrd + 1]].raw : ""
            tokens.append(analyzePieceToken(piece, prevW: prevW, nextW: nextW, regFlags: &regFlags))
        }

        let wordIdxs = tokens.enumerated().compactMap { $0.element.kind == "word" ? $0.offset : nil }
        let tokJoined = wordIdxs.map { Self.foldFr(tokens[$0].raw) }.joined(separator: " ")
        let paddedTok = " \(tokJoined) "
        let compactTok = " \(tokJoined.replacingOccurrences(of: "' ", with: "'")) "
        let phrases = store.phrases
            .filter { paddedTok.contains(" \($0.patternNorm) ") || compactTok.contains(" \($0.patternNorm) ") }
            .map {
                UniversalPhrase(
                    phraseId: $0.phraseId, displayForm: $0.displayForm,
                    meaning: $0.meaning, explanation: $0.explanation
                )
            }
        let (constructions, regStatus) = detectConstructionsAndRegister(
            tokens: tokens, wordIdxs: wordIdxs, paddedTok: paddedTok,
            compactTok: compactTok, regFlags: regFlags
        )
        return UniversalMessage(
            lang: "fr", isRtl: false, input: text, registerStatus: regStatus,
            registerFlags: regFlags, phrases: phrases, constructions: constructions,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens), tokens: tokens
        )
    }

    private func frLex(_ norm: String) -> [GrammarLexRow] {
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
            cacheKey: "fr:\(norm)"
        )
    }

    private func frInfl(_ norm: String) -> [GrammarInflRow] {
        store.queryInfl(norm, byNorm: true, limit: 16)
    }

    private func frParadigm(_ lemma: String) -> [String: String] {
        paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            store.db.forEachRow(
                "SELECT surf, features FROM inflections WHERE lemma = ? AND pos = 'verb'",
                bindings: [lemma]
            ) { stmt in
                let surf = GrammarSQLiteConnection.columnText(stmt, 0)
                let feats = GrammarSQLiteConnection.columnText(stmt, 1)
                for (key, want) in Self.paradigmTargets where out[key] == nil {
                    let isPtcp =
                        key == "participle" && feats.contains("V.PTCP") && feats.contains("PST")
                        && feats.contains("MASC") && feats.contains("SG")
                    if feats == want || isPtcp { out[key] = surf }
                }
            }
            return out
        }
    }

    private func looksLikeVerb(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        let trimmed = String(wordRaw.reversed().drop(while: { $0 == "'" || $0 == "’" }).reversed())
        let wn = Self.foldFr(trimmed)
        if Self.verbLookalikeHints.contains(wn) { return true }
        let infl = frInfl(wn)
        if infl.contains(where: { $0.pos == "verb" && !$0.features.contains("V.PTCP") }) {
            let lex = frLex(wn)
            if lex.isEmpty || lex[0].pos == "verb" { return true }
        }
        return false
    }

    private func usageNoteFor(_ norm: String) -> String {
        frLex(norm).first { !$0.usageNotes.isEmpty }?.usageNotes ?? ""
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
            for (v, relStart) in GrammarTextHelpers.utf16Substrings(seg, regex: Self.rawChunkRegex) {
                if GrammarTextHelpers.isBlank(v) { continue }
                let st = basePos + relStart
                let en = st + (v as NSString).length
                if GrammarTextHelpers.matchesEntire(v, regex: Self.punctRegex) {
                    out.append(RawPiece(kind: "punct", raw: v, startUtf16: st, endUtf16: en))
                } else if Self.containsMatch(v, regex: Self.frLetterRegex) {
                    out.append(contentsOf: splitFrenchToken(v, startUtf16: st))
                } else if Self.isAsciiDigits(v) {
                    out.append(RawPiece(kind: "num_tok", raw: v, startUtf16: st, endUtf16: en))
                } else {
                    out.append(RawPiece(kind: "other", raw: v, startUtf16: st, endUtf16: en))
                }
            }
        }
        return out
    }

    private func splitFrenchToken(_ chunk: String, startUtf16: Int) -> [RawPiece] {
        var out: [RawPiece] = []
        var rem = chunk
        var curStart = startUtf16
        while !rem.isEmpty {
            let normC = Self.foldFr(rem)
            let ns = rem as NSString
            let totalU16 = ns.length
            if Self.keepWholeApos.contains(normC) || Self.keepHyphenCompounds.contains(normC) {
                out.append(RawPiece(kind: "word", raw: rem, startUtf16: curStart, endUtf16: curStart + totalU16))
                return out
            }
            if let mEl = Self.elisionPrefixRegex.firstMatch(in: rem, range: NSRange(location: 0, length: totalU16)),
                mEl.range.location == 0 && NSMaxRange(mEl.range) < totalU16
            {
                let splitEnd = NSMaxRange(mEl.range)
                let pref = ns.substring(with: NSRange(location: 0, length: splitEnd))
                out.append(RawPiece(kind: "word", raw: pref, startUtf16: curStart, endUtf16: curStart + splitEnd))
                curStart += splitEnd
                rem = ns.substring(from: splitEnd)
                continue
            }
            if rem.contains("-"), !Self.startsWithAsciiDigit(rem),
                let pieces = splitHyphenatedVerb(rem, normC: normC, startUtf16: curStart)
            {
                out.append(contentsOf: pieces)
                return out
            }
            out.append(RawPiece(kind: "word", raw: rem, startUtf16: curStart, endUtf16: curStart + totalU16))
            return out
        }
        return out
    }

    private func splitHyphenatedVerb(_ chunk: String, normC: String, startUtf16: Int) -> [RawPiece]? {
        guard !Self.keepHyphenCompounds.contains(normC) else { return nil }
        let ns = chunk as NSString
        let fullRange = NSRange(location: 0, length: ns.length)
        if let mInv = Self.invPronSuffixRegex.firstMatch(in: chunk, range: fullRange) {
            let stem = ns.substring(with: mInv.range(at: 1))
            let suf = ns.substring(with: mInv.range(at: 2))
            let stemN = Self.foldFr(stem)
            let sufLow = Self.foldFr(suf)
            let isDem = Self.demPronStems.contains(stemN) || sufLow == "-ci" || sufLow == "-la"
            if isDem || looksLikeVerb(stem) {
                let sLen = (stem as NSString).length
                return [
                    RawPiece(kind: "word", raw: stem, startUtf16: startUtf16, endUtf16: startUtf16 + sLen),
                    RawPiece(kind: "word", raw: suf, startUtf16: startUtf16 + sLen, endUtf16: startUtf16 + ns.length)
                ]
            }
        }
        if let mImp = Self.impEncliticRegex.firstMatch(in: chunk, range: fullRange) {
            let stem = ns.substring(with: mImp.range(at: 1))
            let midRange = mImp.range(at: 2)
            let midC = midRange.location != NSNotFound ? ns.substring(with: midRange) : ""
            let endC = ns.substring(with: mImp.range(at: 3))
            if looksLikeVerb(stem) {
                var out: [RawPiece] = []
                var cur = startUtf16
                for piece in [stem, midC, endC] where !piece.isEmpty {
                    let pLen = (piece as NSString).length
                    out.append(RawPiece(kind: "word", raw: piece, startUtf16: cur, endUtf16: cur + pLen))
                    cur += pLen
                }
                return out
            }
        }
        return nil
    }

    private func buildNumberToken(_ piece: RawPiece) -> UniversalToken {
        let nc = [store.cards["fr:pos:propn_num"]].compactMap { $0 }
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

    private func analyzePieceToken(
        _ piece: RawPiece, prevW: String, nextW: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = Self.foldFr(piece.raw)
        let rm = store.registerMarkers[norm]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                ))
        }
        var prim = analyzeWord(raw: piece.raw, prevRaw: prevW, nextRaw: nextW)
        if prim == nil, let rm {
            let rc = [store.cards["fr:pos:adv"]].compactMap { $0 }
            let short = String(rm.stdEquiv.prefix(18))
            prim = UniversalEntry(
                surface: piece.raw, reading: "", shortGloss: short, senses: [rm.note],
                lemma: rm.stdEquiv, pos: "intj", subpos: rm.variety.lowercased(),
                morphemes: [MorphemePiece(form: piece.raw, gloss: short, role: "slang")],
                features: ["register": rm.variety.lowercased()], paradigm: [:], chars: [],
                extraNote: rm.note, cards: rc, conceptIds: ["core:register", "core:discourse_marker"]
            )
        }
        var cNotes = rm.map { [$0.note] } ?? []
        let lowV = piece.raw.precomposedStringWithCanonicalMapping.lowercased()
            .replacingOccurrences(of: "’", with: "'")
        if let liaison = Self.liaisonTriggers[lowV], !nextW.isEmpty,
            Self.containsMatch(nextW, regex: Self.vowelInitialRegex), !isHAspire(nextW)
        {
            let lNote = "Liaison: \(piece.raw)‿\(nextW) links across the word boundary as \(liaison)."
            cNotes.append(lNote)
            if let existing = prim {
                let merged =
                    existing.extraNote.isEmpty
                    ? lNote : "\(lNote) \(existing.extraNote)".trimmingCharacters(in: .whitespaces)
                prim = Self.withExtraNote(existing, extraNote: merged)
            }
        }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: cNotes, primary: prim
        )
    }

    private func enrichCardsFr(
        _ initial: [UniversalCard], norm: String, lem: String, pos: String
    ) -> [UniversalCard] {
        var cards = initial
        var seen = Set(cards.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = store.cards[cid], seen.insert(cid).inserted else { return }
            if front { cards.insert(card, at: 0) } else { cards.append(card) }
        }
        let ln = Self.foldFr(lem)
        if (ln == "etre" || ln == "avoir") && (pos == "aux" || pos == "verb") {
            push("fr:aux:avoir_etre", front: true)
        }
        if !cards.isEmpty { return cards }
        push(defaultCardId(norm: norm, pos: pos))
        return cards
    }

    private func defaultCardId(norm: String, pos: String) -> String {
        if Self.negCardNorms.contains(norm) { return "fr:neg:ne_pas" }
        if norm == "y" { return "fr:clitic:y" }
        if norm == "en" && pos == "pron" { return "fr:clitic:en" }
        if (norm == "lui" || norm == "leur") && pos == "pron" { return "fr:clitic:lui_leur" }
        if Self.meTeSeNorms.contains(norm) && pos == "pron" { return "fr:clitic:me_te_se" }
        if Self.leCliticNorms.contains(norm) && pos == "pron" { return "fr:clitic:le" }
        if pos == "verb" || pos == "aux" {
            return (norm.hasSuffix("er") || norm.hasSuffix("ir") || norm.hasSuffix("re"))
                ? "fr:form:NFIN" : "fr:tense:PRS"
        }
        return Self.posDefaultCard[pos] ?? "fr:pos:noun"
    }

    private func tryAgreedParticiple(raw: String, low: String, norm: String, afterAux: Bool) -> GrammarInflRow? {
        guard low.count >= 3 else { return nil }
        let hasPtcpEnding =
            Self.ptcpEndings.contains { low.hasSuffix($0) }
            || (afterAux && (low.hasSuffix("e") || low.hasSuffix("s") || low.hasSuffix("es")))
        guard hasPtcpEnding else { return nil }
        var cands: [(String, String, String)] = []
        if low.hasSuffix("es") && low.count >= 4 {
            cands.append((String(low.dropLast(2)), String(norm.dropLast(2)), "V.PTCP;PST;FEM;PL"))
        }
        if low.hasSuffix("e") && !low.hasSuffix("es") {
            cands.append((String(low.dropLast(1)), String(norm.dropLast(1)), "V.PTCP;PST;FEM;SG"))
        }
        if low.hasSuffix("s") && !low.hasSuffix("es") {
            cands.append((String(low.dropLast(1)), String(norm.dropLast(1)), "V.PTCP;PST;MASC;PL"))
        }
        for (baseLow, baseNorm, synFeats) in cands {
            for r in frInfl(baseNorm)
            where r.pos == "verb" && r.features.contains("V.PTCP") && r.features.contains("PST")
                && r.surf.lowercased() == baseLow
            {
                return GrammarInflRow(surf: raw, lemma: r.lemma, pos: "verb", features: synFeats)
            }
        }
        return nil
    }

    private func isHAspire(_ nextW: String) -> Bool {
        let nextNorm = Self.foldFr(nextW)
        if Self.hAspireNorms.contains(nextNorm) { return true }
        guard let nxtLex = frLex(nextNorm).first else { return false }
        return (GrammarTextHelpers.jsonDict(nxtLex.extraJson)["h_asp"] as? Bool) == true
    }

    private func analyzeWord(raw: String, prevRaw: String, nextRaw: String) -> UniversalEntry? {
        let rawNfc = raw.precomposedStringWithCanonicalMapping
        let low = rawNfc.lowercased().replacingOccurrences(of: "’", with: "'")
        let norm = Self.foldFr(rawNfc)
        let prevN = Self.foldFr(prevRaw)
        let nextN = Self.foldFr(nextRaw)
        let nextIsVerb = looksLikeVerb(nextRaw)

        if low.hasPrefix("-") { return buildInvertedTail(raw: raw, low: low) }
        if low.hasSuffix("'") && low.count >= 2,
            let elided = buildElidedProclitic(
                raw: raw, norm: norm, prevRaw: prevRaw, prevN: prevN,
                nextRaw: nextRaw, nextN: nextN, nextIsVerb: nextIsVerb
            )
        {
            return elided
        }
        if let contr = buildContractionOrDes(raw: raw, low: low, norm: norm) { return contr }
        if let closed = buildClosedOrAux(
            raw: raw, low: low, prevRaw: prevRaw, prevN: prevN, nextN: nextN, nextIsVerb: nextIsVerb
        ) {
            return closed
        }
        return analyzeLexOrInfl(raw: raw, low: low, norm: norm, prevN: prevN)
            ?? analyzeProductiveFallback(raw: raw, rawNfc: rawNfc, low: low, norm: norm)
    }

    private func buildInvertedTail(raw: String, low: String) -> UniversalEntry {
        let cleanP = low.replacingOccurrences(of: "-t-", with: "").trimmingCharacters(
            in: CharacterSet(charactersIn: "-"))
        let hasEuph = low.hasPrefix("-t-")
        let euphNote =
            hasEuph
            ? "Includes euphonic -t- inserted between two vowels in French verb-subject inversion."
            : "Hyphenated post-verbal pronoun / demonstrative clitic."
        let isAdv = cleanP == "ci" || cleanP == "là" || cleanP == "la"
        let pLem = (cleanP == "là" || cleanP == "la") ? "là" : cleanP
        let pPos = isAdv ? "adv" : "pron"
        let cid =
            cleanP == "y"
            ? "fr:clitic:y" : (cleanP == "en" ? "fr:clitic:en" : (isAdv ? "fr:pos:adv" : "fr:pron:subj_tonic"))
        let cl = [store.cards[cid]].compactMap { $0 }
        let gl = Self.invGlossMap[cleanP] ?? cleanP
        let morphs =
            hasEuph
            ? [
                MorphemePiece(form: "t", gloss: "euphonic", role: "linker"),
                MorphemePiece(form: cleanP, gloss: gl, role: pPos)
            ]
            : [MorphemePiece(form: cleanP, gloss: gl, role: pPos)]
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: gl, senses: [euphNote],
            lemma: pLem, pos: pPos, subpos: isAdv ? "dem" : "inversion", morphemes: morphs,
            features: isAdv ? [:] : ["inversion": "yes"], paradigm: [:], chars: [], extraNote: euphNote,
            cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: pPos, cards: cl, concepts: store.concepts, extra: isAdv ? [] : ["core:clitic", "core:question"]
            )
        )
    }

    private func buildElidedProclitic(
        raw: String, norm: String, prevRaw: String, prevN: String,
        nextRaw: String, nextN: String, nextIsVerb: Bool
    ) -> UniversalEntry? {
        let stemE = String(norm.dropLast())
        if Self.elidedSubMap[stemE] != nil { return buildElidedSub(raw: raw, stemE: stemE) }
        if stemE == "l" { return buildElidedL(raw: raw, nextIsVerb: nextIsVerb) }
        if stemE == "d" { return buildElidedD(raw: raw, prevN: prevN, nextN: nextN) }
        if stemE == "qu" { return buildElidedQu(raw: raw, prevRaw: prevRaw, prevN: prevN) }
        if stemE == "j" { return buildElidedJ(raw: raw, nextRaw: nextRaw) }
        if stemE == "s" { return buildElidedS(raw: raw, nextN: nextN) }
        if stemE == "t" { return buildElidedT(raw: raw, prevN: prevN, nextN: nextN) }
        guard let spec = Self.elidedStaticMap[stemE] else { return nil }
        let cl = [store.cards[spec.cardId]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: spec.reading, shortGloss: spec.gloss, senses: [spec.sense],
            lemma: spec.lemma, pos: spec.pos, subpos: spec.subpos,
            morphemes: [MorphemePiece(form: raw, gloss: spec.morphGloss, role: spec.morphRole)],
            features: spec.features, paradigm: [:], chars: [], extraNote: spec.note, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: spec.conceptPos, cards: cl, concepts: store.concepts, extra: spec.extraConcepts
            )
        )
    }

    private func buildElidedL(raw: String, nextIsVerb: Bool) -> UniversalEntry {
        if nextIsVerb {
            let cl = [store.cards["fr:clitic:le"]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: "/l/", shortGloss: "it / him / her",
                senses: ["elided 3rd-person direct-object clitic le/la before vowel-initial verb"],
                lemma: "le", pos: "pron", subpos: "elided clitic",
                morphemes: [MorphemePiece(form: raw, gloss: "it/him/her", role: "clitic")],
                features: ["per": "3", "num": "sg", "elided": "yes"], paradigm: [:], chars: [],
                extraNote: "Elided object clitic le/la before a vowel or mute h.", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "pron", cards: cl, concepts: store.concepts, extra: ["fr:elision_liaison", "fr:clitic_order"]
                )
            )
        }
        let cl = [store.cards["fr:elision:art"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "/l/", shortGloss: "the",
            senses: ["elided definite article le/la before a vowel or mute h"],
            lemma: "le", pos: "det", subpos: "elided art.",
            morphemes: [MorphemePiece(form: raw, gloss: "the", role: "det")],
            features: ["num": "sg", "elided": "yes"], paradigm: [:], chars: [],
            extraNote: "Elided definite article (le or la) before a vowel or mute h.", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "det", cards: cl, concepts: store.concepts, extra: ["fr:elision_liaison", "core:definite"]
            )
        )
    }

    private func buildElidedD(raw: String, prevN: String, nextN: String) -> UniversalEntry {
        let isIndef = Self.elidedDNegPrev.contains(prevN) || Self.elidedDAdjNext.contains(nextN)
        let cl = [store.cards["fr:elision:de"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "/d/", shortGloss: isIndef ? "any / some" : "of / from",
            senses: ["elided de before vowel or mute h (reduced partitive/indefinite or preposition)"],
            lemma: nextN == "autres" ? "un" : "de", pos: isIndef ? "det" : "prep", subpos: "elided",
            morphemes: [MorphemePiece(form: raw, gloss: "of/from", role: "prep")],
            features: ["elided": "yes"], paradigm: [:], chars: [],
            extraNote: "Elided form of de before a vowel or mute h.", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "prep", cards: cl, concepts: store.concepts, extra: ["fr:elision_liaison", "fr:partitive_article"]
            )
        )
    }

    private func buildElidedQu(raw: String, prevRaw: String, prevN: String) -> UniversalEntry {
        let isRel = !prevN.isEmpty && !looksLikeVerb(prevRaw) && !Self.queConjPrev.contains(prevN)
        let cl = [store.cards["fr:elision:que"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "/k/", shortGloss: "that / whom / what",
            senses: ["elided que before vowel-initial word"], lemma: "que",
            pos: isRel ? "pron" : "conj_sub", subpos: "elided",
            morphemes: [MorphemePiece(form: raw, gloss: "that/which", role: "conj")],
            features: ["elided": "yes"], paradigm: [:], chars: [],
            extraNote: "que elides to qu’ before any vowel (whereas subject qui never elides!).", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "conj", cards: cl, concepts: store.concepts, extra: ["fr:elision_liaison"]
            )
        )
    }

    private func buildElidedJ(raw: String, nextRaw: String) -> UniversalEntry {
        let cl = [store.cards["fr:elision:je"]].compactMap { $0 }
        let colloqCons = !nextRaw.isEmpty && !Self.containsMatch(nextRaw, regex: Self.vowelInitialRegex)
        return UniversalEntry(
            surface: raw, reading: "/ʒ/", shortGloss: "I",
            senses: ["elided 1st-person singular subject pronoun je"], lemma: "je", pos: "pron",
            subpos: colloqCons ? "spoken elision" : "1sg subj",
            morphemes: [MorphemePiece(form: raw, gloss: "I", role: "pron")],
            features: ["per": "1", "num": "sg", "elided": "yes"], paradigm: [:], chars: [],
            extraNote: colloqCons
                ? "Spoken French schwa-drop before a consonant (j’suis / j’sais)."
                : "je obligatorily elides to j’ before a vowel or mute h.",
            cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "pron", cards: cl, concepts: store.concepts, extra: ["fr:elision_liaison"]
            )
        )
    }

    private func buildElidedS(raw: String, nextN: String) -> UniversalEntry {
        if nextN == "il" || nextN == "ils" {
            let cl = [store.cards["fr:elision:si"]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: "/s/", shortGloss: "if",
                senses: ["elided conditional si before il / ils"], lemma: "si", pos: "conj_sub",
                subpos: "elided if", morphemes: [MorphemePiece(form: raw, gloss: "if", role: "conj")],
                features: ["elided": "yes"], paradigm: [:], chars: [],
                extraNote: "si (‘if’) elides ONLY before il and ils (never before elle or on!).", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "conj", cards: cl, concepts: store.concepts, extra: ["fr:elision_liaison", "core:conditional"]
                )
            )
        }
        let cl = [store.cards["fr:clitic:me_te_se"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "/s/", shortGloss: "oneself / each other",
            senses: ["elided 3rd-person reflexive clitic se before vowel/mute h"], lemma: "se", pos: "pron",
            subpos: "refl clitic", morphemes: [MorphemePiece(form: raw, gloss: "self", role: "clitic")],
            features: ["per": "3", "refl": "yes", "elided": "yes"], paradigm: [:], chars: [],
            extraNote: "Reflexive clitic se elided before a vowel or mute h.", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "pron", cards: cl, concepts: store.concepts, extra: ["fr:clitic_order", "core:reflexive"]
            )
        )
    }

    private func buildElidedT(raw: String, prevN: String, nextN: String) -> UniversalEntry {
        if Self.tuColloqNext.contains(nextN) && !Self.tuColloqBlockPrev.contains(prevN) {
            let cl = [store.cards["fr:elision:tu_colloq"]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: "/t/", shortGloss: "you (tu)",
                senses: ["colloquial spoken elision of subject pronoun tu before a vowel (t’as / t’es)"],
                lemma: "tu", pos: "pron", subpos: "spoken tu",
                morphemes: [MorphemePiece(form: raw, gloss: "you (tu)", role: "pron")],
                features: ["per": "2", "num": "sg", "register": "colloquial"], paradigm: [:], chars: [],
                extraNote: "Spoken & texted French elides subject tu before vowels (standard writing: tu as / tu es).",
                cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "pron", cards: cl, concepts: store.concepts, extra: ["fr:tu_vs_vous", "fr:elision_liaison"]
                )
            )
        }
        let cl = [store.cards["fr:clitic:me_te_se"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "/t/", shortGloss: "you / to you",
            senses: ["elided 2nd-person singular object/reflexive clitic te"], lemma: "te", pos: "pron",
            subpos: "2sg clitic", morphemes: [MorphemePiece(form: raw, gloss: "you", role: "clitic")],
            features: ["per": "2", "num": "sg", "elided": "yes"], paradigm: [:], chars: [],
            extraNote: "Informal object/reflexive clitic te elided before a vowel or mute h.", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "pron", cards: cl, concepts: store.concepts, extra: ["fr:clitic_order", "fr:tu_vs_vous"]
            )
        )
    }

    private func buildElidedSub(raw: String, stemE: String) -> UniversalEntry {
        let glE = Self.elidedSubMap[stemE] ?? stemE
        let fullLem = stemE == "jusqu" ? "jusqu'" : "\(stemE)e"
        let pOut = stemE == "jusqu" ? "prep" : "conj_sub"
        let cl = [store.cards["fr:elision:sub"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: glE, senses: ["elided form of \(stemE)e before vowel"],
            lemma: fullLem, pos: pOut, subpos: "elided",
            morphemes: [MorphemePiece(form: raw, gloss: glE, role: pOut)],
            features: ["elided": "yes"], paradigm: [:], chars: [],
            extraNote: "\(stemE)e elides its final -e before vowel-initial words.", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: pOut, cards: cl, concepts: store.concepts, extra: ["fr:elision_liaison"]
            )
        )
    }

    private func buildContractionOrDes(raw: String, low: String, norm: String) -> UniversalEntry? {
        if low != "dû", let c = Self.contrFr[norm] {
            let cl = [store.cards[c.cardId]].compactMap { $0 }
            let short = c.gloss.components(separatedBy: " (").first ?? c.gloss
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: short,
                senses: ["mandatory contraction of \(c.p1) + \(c.p2) (\(c.gloss))"],
                lemma: "\(c.p1) + \(c.p2)", pos: "contraction", subpos: "",
                morphemes: [
                    MorphemePiece(form: c.p1, gloss: c.p1 == "à" ? "to/at" : "of/from", role: "prep"),
                    MorphemePiece(form: c.p2, gloss: "the", role: "det")
                ],
                features: c.features, paradigm: [:], chars: [],
                extraNote: "Fused \(c.p1) + \(c.p2) (also partitive ‘some’ for du).", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "prep", cards: cl, concepts: store.concepts,
                    extra: ["core:clitic", c.p1 == "de" ? "fr:partitive_article" : "core:definite"]
                )
            )
        }
        if low == "des" {
            let cl = [store.cards["fr:contr:du"]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: "/de/", shortGloss: "some / of the",
                senses: ["plural indefinite article (‘some’) or contraction of de + les (‘of the’)"],
                lemma: "un", pos: "det", subpos: "pl art. / de+les",
                morphemes: [
                    MorphemePiece(form: "de", gloss: "of/some", role: "prep"),
                    MorphemePiece(form: "les", gloss: "the (pl.)", role: "det")
                ],
                features: ["num": "pl"], paradigm: [:], chars: [],
                extraNote: "Plural of un/une (‘some’), or fused de + les (‘of the’). Drops to de after negation!",
                cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "det", cards: cl, concepts: store.concepts, extra: ["fr:partitive_article", "core:plural"]
                )
            )
        }
        return nil
    }

    private func buildClosedOrAux(
        raw: String, low: String, prevRaw: String, prevN: String, nextN: String, nextIsVerb: Bool
    ) -> UniversalEntry? {
        if low == "le" || low == "la" || low == "les" {
            return buildLeLaLes(raw: raw, low: low, prevN: prevN, nextIsVerb: nextIsVerb)
        }
        if low == "ce" { return buildCeEntry(raw: raw, nextN: nextN) }
        if low == "en" { return buildEnEntry(raw: raw, nextN: nextN, nextIsVerb: nextIsVerb) }
        if low == "leur" { return buildLeurEntry(raw: raw, nextIsVerb: nextIsVerb) }
        if low == "que" { return buildQueEntry(raw: raw, prevRaw: prevRaw, prevN: prevN) }
        if let etre = Self.etreForms[low], !(low == "est" && Self.estCompassPrev.contains(prevN)) {
            return buildAuxEntry(raw: raw, low: low, lemma: "être", spec: etre)
        }
        if let avoir = Self.avoirForms[low] {
            return buildAuxEntry(raw: raw, low: low, lemma: "avoir", spec: avoir)
        }
        guard let spec = Self.closedExact[low] else { return nil }
        let cl = enrichCardsFr([], norm: low, lem: spec.lemma, pos: spec.pos)
        let unote = usageNoteFor(Self.foldFr(spec.lemma))
        let extraC = (low == "tu" || low == "vous" || low == "on") ? ["fr:tu_vs_vous"] : []
        var fd: [String: String] = [:]
        if spec.subpos == "m" || spec.subpos == "f" {
            fd["gen"] = spec.subpos
        } else if spec.subpos == "pl" {
            fd["num"] = "pl"
        }
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: spec.gloss, senses: ["\(spec.gloss) (\(spec.lemma))"],
            lemma: spec.lemma, pos: spec.pos, subpos: spec.subpos,
            morphemes: [MorphemePiece(form: raw, gloss: spec.gloss, role: spec.pos)],
            features: fd, paradigm: [:], chars: [], extraNote: unote, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: spec.pos, cards: cl, concepts: store.concepts, extra: extraC
            ),
            wiktUsageNotes: unote
        )
    }

    private func buildLeLaLes(raw: String, low: String, prevN: String, nextIsVerb: Bool) -> UniversalEntry {
        var fd: [String: String] = ["num": low == "les" ? "pl" : "sg"]
        if low == "la" { fd["gen"] = "f" } else if low == "le" { fd["gen"] = "m" }
        if nextIsVerb && !Self.lePrepPrev.contains(prevN) {
            fd["per"] = "3"
            let cl = [store.cards["fr:clitic:le"]].compactMap { $0 }
            let gloss = low == "les" ? "them" : (low == "la" ? "her / it" : "him / it")
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: gloss,
                senses: ["3rd-person direct-object clitic pronoun before verb"], lemma: "le", pos: "pron",
                subpos: "obj clitic",
                morphemes: [MorphemePiece(form: raw, gloss: low == "les" ? "them" : "it/him/her", role: "clitic")],
                features: fd, paradigm: [:], chars: [],
                extraNote:
                    "Stands before a verb as a direct-object clitic (unlike definite article le/la/les before a noun!).",
                cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "pron", cards: cl, concepts: store.concepts, extra: ["fr:clitic_order"]
                )
            )
        }
        let cl = [store.cards["fr:det:core"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: "the",
            senses: ["definite article agreeing in gender and number with its noun"], lemma: "le", pos: "det",
            subpos: low == "les" ? "pl" : (low == "la" ? "f" : "m"),
            morphemes: [MorphemePiece(form: raw, gloss: "the", role: "det")],
            features: fd, paradigm: [:], chars: [], extraNote: "", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "det", cards: cl, concepts: store.concepts, extra: ["core:definite"]
            )
        )
    }

    private func buildCeEntry(raw: String, nextN: String) -> UniversalEntry {
        let isPron = Self.cePronNext.contains(nextN)
        let cp = isPron ? "pron" : "det"
        let cl = enrichCardsFr([], norm: "ce", lem: "ce", pos: cp)
        return UniversalEntry(
            surface: raw, reading: "/sə/", shortGloss: isPron ? "it / that" : "this / that (m.)",
            senses: [
                isPron
                    ? "demonstrative pronoun (‘it/that’)" : "masculine singular demonstrative determiner (‘this/that’)"
            ],
            lemma: "ce", pos: cp, subpos: "dem", morphemes: [MorphemePiece(form: raw, gloss: "this/that", role: cp)],
            features: isPron ? [:] : ["gen": "m", "num": "sg"], paradigm: [:], chars: [], extraNote: "", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(pos: cp, cards: cl, concepts: store.concepts)
        )
    }

    private func buildEnEntry(raw: String, nextN: String, nextIsVerb: Bool) -> UniversalEntry {
        let isClitic = nextIsVerb && !nextN.hasSuffix("ant")
        let ep = isClitic ? "pron" : "prep"
        let cl = enrichCardsFr([], norm: "en", lem: "en", pos: ep)
        let unote = usageNoteFor("en")
        return UniversalEntry(
            surface: raw, reading: "/ɑ̃/", shortGloss: isClitic ? "some / of it" : "in / by / while",
            senses: [
                isClitic
                    ? "partitive/ablative clitic pronoun replacing de + noun"
                    : "preposition (‘in / to / made of’) or gérondif marker (en + -ant)"
            ],
            lemma: "en", pos: ep, subpos: isClitic ? "clitic" : "",
            morphemes: [MorphemePiece(form: raw, gloss: isClitic ? "some/of it" : "in/by", role: ep)],
            features: [:], paradigm: [:], chars: [], extraNote: unote, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: ep, cards: cl, concepts: store.concepts, extra: isClitic ? ["fr:clitic_order"] : []
            ),
            wiktUsageNotes: unote
        )
    }

    private func buildLeurEntry(raw: String, nextIsVerb: Bool) -> UniversalEntry {
        let lp = nextIsVerb ? "pron" : "det"
        let cl = enrichCardsFr([], norm: "leur", lem: "leur", pos: lp)
        return UniversalEntry(
            surface: raw, reading: "/lœʁ/", shortGloss: lp == "pron" ? "to them" : "their (sg.)",
            senses: [
                lp == "pron"
                    ? "3rd-person plural indirect-object clitic (‘to them’ — never takes -s!)"
                    : "possessive determiner (‘their’ before a singular noun)"
            ],
            lemma: "leur", pos: lp, subpos: lp == "pron" ? "ind. clitic" : "poss.",
            morphemes: [MorphemePiece(form: raw, gloss: lp == "pron" ? "to them" : "their", role: lp)],
            features: ["per": "3", "num": lp == "pron" ? "pl" : "sg"], paradigm: [:], chars: [], extraNote: "",
            cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: lp, cards: cl, concepts: store.concepts, extra: lp == "pron" ? ["fr:clitic_order"] : []
            )
        )
    }

    private func buildQueEntry(raw: String, prevRaw: String, prevN: String) -> UniversalEntry {
        let isRel = !prevN.isEmpty && !looksLikeVerb(prevRaw) && !Self.queConjPrev.contains(prevN) && prevN != "ne"
        let qp = isRel ? "pron" : "conj_sub"
        let cl = [store.cards["fr:conj:core"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "/kə/", shortGloss: isRel ? "whom / which" : "that / than / only",
            senses: [
                isRel
                    ? "relative pronoun (direct object)"
                    : "subordinating conjunction (‘that / than’) or restrictive ne … que (‘only’)"
            ],
            lemma: "que", pos: qp, subpos: "", morphemes: [MorphemePiece(form: raw, gloss: "that/which", role: qp)],
            features: [:], paradigm: [:], chars: [], extraNote: "", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: qp, cards: cl, concepts: store.concepts, extra: isRel ? ["core:relative_clause"] : []
            )
        )
    }

    private func buildAuxEntry(raw: String, low: String, lemma: String, spec: AuxFormSpec) -> UniversalEntry {
        let fd = spec.features
        let secondCid: String
        if fd["mood"] == "subj" {
            secondCid = "fr:mood:SBJV"
        } else if fd["tense"] == "impf" {
            secondCid = "fr:tense:IPFV"
        } else if fd["tense"] == "fut" {
            secondCid = "fr:tense:FUT"
        } else if fd["form"] == "ptcp" && lemma == "être" {
            secondCid = "fr:form:PTCP"
        } else {
            secondCid = "fr:tense:PRS"
        }
        let cl = ["fr:aux:avoir_etre", secondCid].compactMap { store.cards[$0] }
        let unote = usageNoteFor(Self.foldFr(lemma))
        let isEtre = lemma == "être"
        let shortGloss: String
        if isEtre {
            if low == "été" {
                shortGloss = "been"
            } else if spec.subpos.contains("impf") || spec.subpos.contains("past") {
                shortGloss = "was"
            } else if spec.subpos.contains("fut") {
                shortGloss = "will be"
            } else {
                shortGloss = "is / are"
            }
        } else {
            shortGloss = (spec.subpos.contains("impf") || low == "eu") ? "had" : "has / have"
        }
        let engVerb = isEtre ? "be" : "have"
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: shortGloss,
            senses: ["\(lemma) (‘to \(engVerb)’) — \(spec.subpos)"], lemma: lemma, pos: "aux", subpos: spec.subpos,
            morphemes: [MorphemePiece(form: raw, gloss: "\(engVerb) (\(spec.subpos))", role: "aux")],
            features: fd, paradigm: frParadigm(lemma), chars: [], extraNote: unote, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "verb", cards: cl, concepts: store.concepts, extra: ["fr:passe_compose_aux"]
            ),
            wiktUsageNotes: unote
        )
    }

    private func analyzeLexOrInfl(raw: String, low: String, norm: String, prevN: String) -> UniversalEntry? {
        let afterDet = Self.detPrev.contains(prevN)
        let afterAux = Self.auxPrev.contains(prevN)
        let bestLex = frLex(norm).sorted { a, b in
            (a.surf.lowercased() == low ? 0 : 1, a.freqRank) < (b.surf.lowercased() == low ? 0 : 1, b.freqRank)
        }.first
        let bestInfl = pickBestFrInfl(raw: raw, low: low, norm: norm, afterDet: afterDet, afterAux: afterAux)
        if let bestInfl,
            shouldPreferFrInfl(
                raw: raw, low: low, bestLex: bestLex, bestInfl: bestInfl, afterDet: afterDet, afterAux: afterAux
            )
        {
            return buildInflEntry(raw: raw, norm: norm, infl: bestInfl)
        }
        return bestLex.map { buildLexEntry(raw: raw, low: low, norm: norm, lex: $0, bestInfl: bestInfl) }
    }

    private func pickBestFrInfl(
        raw: String, low: String, norm: String, afterDet: Bool, afterAux: Bool
    ) -> GrammarInflRow? {
        let inflAll = frInfl(norm)
        var best = inflAll.sorted { a, b in
            let rA = (
                a.surf.lowercased() == low ? 0 : 1, a.pos == "verb" ? 0 : 1, isPreferredMood(a.features) ? 0 : 1
            )
            let rB = (
                b.surf.lowercased() == low ? 0 : 1, b.pos == "verb" ? 0 : 1, isPreferredMood(b.features) ? 0 : 1
            )
            return rA < rB
        }.first
        if best == nil || (afterAux && !(best?.features.contains("V.PTCP") ?? false)) {
            if let ag = tryAgreedParticiple(raw: raw, low: low, norm: norm, afterAux: afterAux),
                afterAux || !afterDet
            {
                best = ag
            }
        }
        if afterDet && best?.pos == "verb" && !afterAux {
            if let nom = inflAll.first(where: { ($0.pos == "noun" || $0.pos == "adj") && $0.surf.lowercased() == low })
            {
                best = nom
            }
        }
        return best
    }

    private func isPreferredMood(_ feats: String) -> Bool {
        feats.contains("IND") || feats.contains("NFIN") || feats.contains("V.PTCP")
    }

    private func shouldPreferFrInfl(
        raw: String, low: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow,
        afterDet: Bool, afterAux: Bool
    ) -> Bool {
        let preferLexNom =
            afterDet && (bestLex?.pos == "noun" || bestLex?.pos == "adj") && bestLex?.surf.lowercased() == low
        let inflAccOk = bestInfl.surf.lowercased() == low || Self.foldFr(raw) == low
        guard inflAccOk && !preferLexNom else { return false }
        guard let bestLex else { return true }
        let lexAccMiss = Self.foldFr(raw) != low && bestLex.surf.lowercased() != low
        return lexAccMiss || (afterAux && bestInfl.features.contains("V.PTCP"))
            || !Self.closedLexPos.contains(bestLex.pos)
    }

    private func buildInflEntry(raw: String, norm: String, infl: GrammarInflRow) -> UniversalEntry {
        let lemRows = frLex(Self.foldFr(infl.lemma))
        let base = lemRows.first { $0.pos == infl.pos } ?? lemRows.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { Self.nonEmptySenses($0.senses, limit: 3) } ?? [infl.lemma]
        let ipa =
            if let b = base, infl.surf.lowercased() == b.surf.lowercased() {
                b.reading
            } else {
                ""
            }
        let unote = base?.usageNotes ?? ""
        let (fDict, fCards, fLbl) = Self.humanFrFeats(infl.features)
        let cards = enrichCardsFr(fCards.compactMap { store.cards[$0] }, norm: norm, lem: infl.lemma, pos: infl.pos)
        let extraC: [String] =
            fDict["form"] == "ptcp"
            ? ["fr:passe_compose_aux"] : (infl.pos == "verb" ? ["core:verb_conjugation"] : [])
        return UniversalEntry(
            surface: raw, reading: ipa, shortGloss: short, senses: senses,
            lemma: infl.lemma, pos: infl.pos, subpos: fLbl,
            morphemes: [MorphemePiece(form: raw, gloss: fLbl.isEmpty ? short : "\(short) (\(fLbl))", role: infl.pos)],
            features: fDict, paradigm: infl.pos == "verb" ? frParadigm(infl.lemma) : [:], chars: [],
            extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote, cards: cards,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: infl.pos, cards: cards, concepts: store.concepts, extra: extraC
            ),
            wiktUsageNotes: unote, wiktEtymology: base?.etymo ?? ""
        )
    }

    private func buildLexEntry(
        raw: String, low: String, norm: String, lex: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        var fDict: [String: String] = (lex.subpos == "m" || lex.subpos == "f") ? ["gen": lex.subpos] : [:]
        var fLbl = lex.subpos
        var initCards: [UniversalCard] = []
        if lex.pos == "verb", let bestInfl, bestInfl.surf.lowercased() == low {
            let (fd, fCards, lbl) = Self.humanFrFeats(bestInfl.features)
            fDict = fd
            fLbl = lbl
            initCards.append(contentsOf: fCards.compactMap { store.cards[$0] })
        }
        let cards = enrichCardsFr(initCards, norm: norm, lem: lex.lemma, pos: lex.pos)
        return UniversalEntry(
            surface: raw, reading: lex.reading, shortGloss: lex.shortGloss,
            senses: Self.nonEmptySenses(lex.senses, limit: 3),
            lemma: lex.lemma, pos: lex.pos, subpos: fLbl,
            morphemes: [MorphemePiece(form: raw, gloss: lex.shortGloss, role: lex.pos)],
            features: fDict, paradigm: lex.pos == "verb" ? frParadigm(lex.lemma) : [:], chars: [],
            extraNote: lex.preferredNote, cards: cards,
            conceptIds: GrammarTextHelpers.collectConcepts(pos: lex.pos, cards: cards, concepts: store.concepts),
            wiktUsageNotes: lex.usageNotes, wiktExample: lex.example,
            wiktEtymology: lex.etymo, registerTag: lex.register
        )
    }

    private func analyzeProductiveFallback(
        raw: String, rawNfc: String, low: String, norm: String
    ) -> UniversalEntry? {
        if norm.count >= 6 && norm.hasSuffix("ment") && rawNfc.count > 4 {
            let cands = [String(norm.dropLast(4)), norm.hasSuffix("ement") ? String(norm.dropLast(5)) : ""]
            for adjCand in cands where adjCand.count >= 3 {
                guard let b = frLex(adjCand).first(where: { $0.pos == "adj" }) else { continue }
                let ac = enrichCardsFr([], norm: norm, lem: low, pos: "adv")
                return UniversalEntry(
                    surface: raw, reading: "", shortGloss: String("\(b.shortGloss) (-ly)".prefix(18)),
                    senses: ["manner adverb formed from \(b.lemma) (\(b.shortGloss)) + -ment"],
                    lemma: low, pos: "adv", subpos: "-ment",
                    morphemes: [
                        MorphemePiece(form: String(rawNfc.dropLast(4)), gloss: b.shortGloss, role: "adj"),
                        MorphemePiece(form: "ment", gloss: "-ly", role: "suffix")
                    ],
                    features: [:], paradigm: [:], chars: [],
                    extraNote: "French adverb formed from \(b.lemma) + -ment.", cards: ac,
                    conceptIds: GrammarTextHelpers.collectConcepts(pos: "adv", cards: ac, concepts: store.concepts)
                )
            }
        }
        if norm.count >= 4, let pl = tryPluralOrFemFallback(raw: raw, norm: norm) { return pl }
        if let first = rawNfc.first, first.isUppercase {
            let pc = [store.cards["fr:pos:propn_num"]].compactMap { $0 }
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

    private func tryPluralOrFemFallback(raw: String, norm: String) -> UniversalEntry? {
        var cands: [(String, [String: String], String)] = []
        if norm.hasSuffix("aux") {
            cands.append((String(norm.dropLast(3)) + "al", ["num": "pl", "gen": "m"], "pl (-aux→-al)"))
        }
        if norm.hasSuffix("s") || norm.hasSuffix("x") {
            cands.append((String(norm.dropLast(1)), ["num": "pl"], "pl"))
            if norm.hasSuffix("es") {
                cands.append((String(norm.dropLast(2)), ["num": "pl", "gen": "f"], "f.pl"))
            }
        } else if norm.hasSuffix("e") {
            cands.append((String(norm.dropLast(1)), ["gen": "f"], "f"))
        }
        for (st, fd, slbl) in cands where st.count >= 3 {
            guard let b = frLex(st).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else { continue }
            let pc = enrichCardsFr([], norm: norm, lem: b.lemma, pos: b.pos)
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: b.shortGloss,
                senses: Self.nonEmptySenses(b.senses, limit: 3),
                lemma: b.lemma, pos: b.pos, subpos: slbl,
                morphemes: [MorphemePiece(form: raw, gloss: "\(b.shortGloss) (\(slbl))", role: b.pos)],
                features: fd, paradigm: [:], chars: [], extraNote: "Inflected form (\(slbl)) of \(b.lemma).",
                cards: pc,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: b.pos, cards: pc, concepts: store.concepts,
                    extra: fd["num"] != nil ? ["core:plural"] : ["core:gender"]
                )
            )
        }
        return nil
    }

    private func detectConstructionsAndRegister(
        tokens: [UniversalToken], wordIdxs: [Int], paddedTok: String, compactTok: String,
        regFlags: [UniversalRegisterFlag]
    ) -> ([ClauseBracket], String) {
        var constrs: [ClauseBracket] = []
        detectNegationBrackets(tokens: tokens, wordIdxs: wordIdxs, into: &constrs)
        detectCompoundPast(tokens: tokens, wordIdxs: wordIdxs, into: &constrs)
        detectCliticChain(tokens: tokens, wordIdxs: wordIdxs, into: &constrs)
        detectSubjunctiveTrigger(
            tokens: tokens, wordIdxs: wordIdxs, paddedTok: paddedTok, compactTok: compactTok, into: &constrs
        )
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let hasColloqElision = wordIdxs.contains {
            let sub = tokens[$0].primary?.subpos
            return sub == "spoken tu" || sub == "spoken elision"
        }
        let hasNeDrop = constrs.contains { $0.type == "spoken_ne_drop" }
        if lemsSeen.contains("vous") || lemsSeen.contains("votre") {
            constrs.append(
                ClauseBracket(
                    type: "register_vous", shortLabel: "vous",
                    label: "Polite / plural register (vouvoiement)", surface: "vous",
                    explanation: "Uses vous (polite singular respect or plural ‘you all’)."
                ))
        } else if lemsSeen.contains("tu") || lemsSeen.contains("ton") || lemsSeen.contains("te") {
            constrs.append(
                ClauseBracket(
                    type: "register_tu", shortLabel: "tu", label: "Informal register (tutoiement)",
                    surface: "tu", explanation: "Uses informal tu among friends, family, or peers."
                ))
        }
        let regStatus: String
        if !regFlags.isEmpty || hasColloqElision || hasNeDrop {
            regStatus = "chat_slang_detected"
        } else if lemsSeen.contains("vous") {
            regStatus = "formal_vous"
        } else if lemsSeen.contains("tu") {
            regStatus = "informal_tu"
        } else {
            regStatus = "standard"
        }
        return (constrs, regStatus)
    }

    private func detectNegationBrackets(
        tokens: [UniversalToken], wordIdxs: [Int], into out: inout [ClauseBracket]
    ) {
        var usedNegSecond = Set<Int>()
        for (k, wi) in wordIdxs.enumerated() {
            let wn = Self.foldFr(tokens[wi].raw)
            guard wn == "ne" || wn == "n'" else { continue }
            for mOff in (k + 1)..<min(k + 6, wordIdxs.count) {
                let wj = wordIdxs[mOff]
                let w2n = Self.foldFr(tokens[wj].raw)
                if w2n == "que" {
                    usedNegSecond.insert(wj)
                    out.append(
                        ClauseBracket(
                            type: "restrictive_ne_que", shortLabel: "ne…que",
                            label: "Restrictive “only” (ne … que)",
                            surface: "\(tokens[wi].raw) … \(tokens[wj].raw)",
                            explanation:
                                "ne … que means “only” (not negation!) — restricting focus to what follows que.",
                            startIdx: wi, endIdx: wj
                        ))
                    break
                }
                if Self.negSecond.contains(w2n) {
                    usedNegSecond.insert(wj)
                    out.append(
                        ClauseBracket(
                            type: "negation_bracket", shortLabel: "ne…pas",
                            label: "Two-part negation (\(tokens[wi].raw) … \(tokens[wj].raw))",
                            surface: "\(tokens[wi].raw) … \(tokens[wj].raw)",
                            explanation:
                                "French wraps “\(tokens[wi].raw) … \(tokens[wj].raw)” around the conjugated verb (and any pre-verbal clitics).",
                            startIdx: wi, endIdx: wj
                        ))
                    break
                }
            }
        }
        for (k, wi) in wordIdxs.enumerated()
        where !usedNegSecond.contains(wi) && k > 0 && Self.foldFr(tokens[wi].raw) == "pas" {
            let prevWi = wordIdxs[k - 1]
            guard let pPrev = tokens[prevWi].primary else { continue }
            let form = pPrev.features["form"]
            if (pPrev.pos == "verb" || pPrev.pos == "aux") && form != "ptcp" && form != "inf" {
                out.append(
                    ClauseBracket(
                        type: "spoken_ne_drop", shortLabel: "Ø…pas", label: "Spoken French ne-drop",
                        surface: "\(tokens[prevWi].raw) \(tokens[wi].raw)",
                        explanation:
                            "Everyday spoken/chat French drops pre-verbal “ne”, negating “\(tokens[prevWi].raw)” with “pas” alone.",
                        startIdx: prevWi, endIdx: wi
                    ))
                break
            }
        }
    }

    private func detectCompoundPast(
        tokens: [UniversalToken], wordIdxs: [Int], into out: inout [ClauseBracket]
    ) {
        for (k, wi) in wordIdxs.enumerated() {
            guard let p1 = tokens[wi].primary,
                (p1.lemma == "avoir" || p1.lemma == "être") && p1.features["form"] != "ptcp"
            else { continue }
            for mOff in (k + 1)..<min(k + 4, wordIdxs.count) {
                let wj = wordIdxs[mOff]
                if Self.pcMidAdverbs.contains(Self.foldFr(tokens[wj].raw)) { continue }
                if let p2 = tokens[wj].primary, p2.features["form"] == "ptcp" {
                    let isPqp = p1.features["tense"] == "impf"
                    let tName = isPqp ? "Plus-que-parfait" : "Passé composé"
                    let whyEtre =
                        p1.lemma == "être"
                        ? "Uses être because “\(p2.lemma)” is a motion/state-change or reflexive verb (participle agrees with subject!)."
                        : "Uses avoir + past participle (agrees only with a preceding direct object!)."
                    out.append(
                        ClauseBracket(
                            type: isPqp ? "plus_que_parfait" : "passe_compose",
                            shortLabel: isPqp ? "PQP" : "P.Comp",
                            label: "\(tName) (\(p1.lemma) + \(tokens[wj].raw))",
                            surface: mOff > k + 1
                                ? "\(tokens[wi].raw) … \(tokens[wj].raw)" : "\(tokens[wi].raw) \(tokens[wj].raw)",
                            explanation: "\(tName): \(whyEtre)",
                            startIdx: wi, endIdx: wj
                        ))
                }
                break
            }
        }
    }

    private func detectCliticChain(
        tokens: [UniversalToken], wordIdxs: [Int], into out: inout [ClauseBracket]
    ) {
        var k = 0
        while k < wordIdxs.count {
            var chainWis: [Int] = []
            while k < wordIdxs.count {
                let wi = wordIdxs[k]
                let p = tokens[wi].primary
                let wn = Self.foldFr(tokens[wi].raw)
                let isSubjNousVous =
                    (wn == "nous" || wn == "vous")
                    && (k == 0 || !Self.cliticPrevSubjects.contains(Self.foldFr(tokens[wordIdxs[k - 1]].raw)))
                if p?.pos == "pron" && Self.preverbClitics.contains(wn) && !(wn == "t'" && p?.lemma == "tu")
                    && !isSubjNousVous
                {
                    chainWis.append(wi)
                    k += 1
                } else {
                    break
                }
            }
            if !chainWis.isEmpty && k < wordIdxs.count {
                let vWi = wordIdxs[k]
                let pv = tokens[vWi].primary
                let firstNorm = Self.foldFr(tokens[chainWis[0]].raw)
                if (pv?.pos == "verb" || pv?.pos == "aux")
                    && (chainWis.count >= 2 || Self.singleCliticTriggers.contains(firstNorm))
                {
                    let cSurf = chainWis.map { tokens[$0].raw }.joined(separator: " ")
                    out.append(
                        ClauseBracket(
                            type: "clitic_chain", shortLabel: "clitics",
                            label: "Pre-verbal clitic chain (\(cSurf))",
                            surface: "\(cSurf) \(tokens[vWi].raw)",
                            explanation:
                                "Object/adverbial clitic(s) “\(cSurf)” stack in fixed order directly before “\(tokens[vWi].raw)”.",
                            startIdx: chainWis[0], endIdx: vWi
                        ))
                    break
                }
            }
            k += 1
        }
    }

    private func detectSubjunctiveTrigger(
        tokens: [UniversalToken], wordIdxs: [Int], paddedTok: String, compactTok: String,
        into out: inout [ClauseBracket]
    ) {
        for trig in store.subjTriggers
        where paddedTok.contains(" \(trig) ") || compactTok.contains(" \(trig) ") {
            let subjWi = wordIdxs.first { tokens[$0].primary?.features["mood"] == "subj" } ?? -1
            let surf = subjWi >= 0 ? "\(trig) … \(tokens[subjWi].raw)" : trig
            let tail = subjWi >= 0 ? " on “\(tokens[subjWi].raw)”." : "."
            out.append(
                ClauseBracket(
                    type: "subjunctive_trigger", shortLabel: "subj", label: "Subjunctive trigger (\(trig))",
                    surface: surf, explanation: "“\(trig)” triggers the French subjunctive mood\(tail)",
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

    private static func withExtraNote(_ entry: UniversalEntry, extraNote: String) -> UniversalEntry {
        UniversalEntry(
            surface: entry.surface, reading: entry.reading, shortGloss: entry.shortGloss,
            senses: entry.senses, lemma: entry.lemma, pos: entry.pos, subpos: entry.subpos,
            morphemes: entry.morphemes, features: entry.features, paradigm: entry.paradigm,
            chars: entry.chars, extraNote: extraNote, cards: entry.cards, conceptIds: entry.conceptIds,
            root: entry.root, rootSiblings: entry.rootSiblings, altReadings: entry.altReadings,
            sunMoonNote: entry.sunMoonNote, dialectTag: entry.dialectTag, wiktVerbInfo: entry.wiktVerbInfo,
            wiktUsageNotes: entry.wiktUsageNotes, wiktExample: entry.wiktExample,
            wiktEtymology: entry.wiktEtymology, plurals: entry.plurals, registerTag: entry.registerTag
        )
    }
}
