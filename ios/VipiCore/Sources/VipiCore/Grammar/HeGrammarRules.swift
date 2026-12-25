import Foundation

/// Static Modern Hebrew (`he`) phonological rules, proclitics, inflected prepositions, and UniMorph decoders.
enum HeGrammarRules {
    struct PrefAtomSpec: Sendable {
        let gloss: String
        let role: String
        let cardId: String
        let rom: String
    }

    struct InflectedPrepHeSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let reading: String
        let prepForm: String
        let prepGloss: String
        let sufGloss: String
        let features: [String: String]
    }

    struct ClosedHeSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let reading: String
        let subpos: String
        let cardId: String
    }

    struct HufSuffixRule: Sendable {
        let suffix: String
        let label: String
        let features: [String: String]
    }

    static let tokenRegex = try! NSRegularExpression(
        pattern:
            #"[\u0590-\u05FF]++(?:["״'׳][\u0590-\u05FF]++)*+['׳]?|[0-9]++(?:[.,][0-9]++)*+|[A-Za-z0-9]++|[.,!?;:()\[\]"“”«»—–\-…־״׳]+|\s+|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–\-…־״׳]+$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]+(?:[.,][0-9]+)*$"#)
    static let heCharRegex = try! NSRegularExpression(pattern: #"[\u0590-\u05FF]"#)
    static let niqqudRegex = try! NSRegularExpression(
        pattern: #"[\u0591-\u05BD\u05BF\u05C1-\u05C2\u05C4-\u05C5\u05C7]"#
    )
    static let defPrepNiqqudRegex = try! NSRegularExpression(
        pattern: #"^(?:ו[\u0591-\u05C7]*)?(?:ש[\u0591-\u05C7]*)?[בכל]\u05BC?[\u05B7\u05B8]"#
    )

    static let toFinal: [Character: Character] = ["כ": "ך", "מ": "ם", "נ": "ן", "פ": "ף", "צ": "ץ"]
    static let fromFinal: [Character: Character] = ["ך": "כ", "ם": "מ", "ן": "נ", "ף": "פ", "ץ": "צ"]

    static let binyanCards: [String: (cardId: String, label: String)] = [
        "pa": ("he:binyan:paal", "Pa'al"), "pa'al": ("he:binyan:paal", "Pa'al"), "qal": ("he:binyan:paal", "Pa'al"),
        "nif": ("he:binyan:nifal", "Nif'al"), "nif'al": ("he:binyan:nifal", "Nif'al"),
        "pi": ("he:binyan:piel", "Pi'el"), "pi'el": ("he:binyan:piel", "Pi'el"),
        "pu": ("he:binyan:pual", "Pu'al"), "pu'al": ("he:binyan:pual", "Pu'al"),
        "hif": ("he:binyan:hifil", "Hif'il"), "hif'il": ("he:binyan:hifil", "Hif'il"),
        "huf": ("he:binyan:hufal", "Huf'al"), "huf'al": ("he:binyan:hufal", "Huf'al"),
        "hit": ("he:binyan:hitpael", "Hitpa'el"), "hitpa'el": ("he:binyan:hitpael", "Hitpa'el"),
        "hitpu'al": ("he:binyan:hitpael", "Hitpa'el"), "nitpa'el": ("he:binyan:hitpael", "Hitpa'el")
    ]

    static let prefAtom: [String: PrefAtomSpec] = [
        "ו": PrefAtomSpec(gloss: "and", role: "conj", cardId: "he:pre:vav", rom: "ve"),
        "ש": PrefAtomSpec(gloss: "that / which", role: "conj_sub", cardId: "he:pre:she", rom: "she"),
        "ה": PrefAtomSpec(gloss: "the", role: "det", cardId: "he:pre:ha", rom: "ha"),
        "ב": PrefAtomSpec(gloss: "in / at", role: "prep", cardId: "he:pre:be", rom: "be"),
        "כ": PrefAtomSpec(gloss: "as / like", role: "prep", cardId: "he:pre:ke", rom: "ke"),
        "ל": PrefAtomSpec(gloss: "to / for", role: "prep", cardId: "he:pre:le", rom: "le"),
        "מ": PrefAtomSpec(gloss: "from / than", role: "prep", cardId: "he:pre:mi", rom: "me")
    ]

    static let prefixChainsHe: [(chain: String, atoms: [String])] = [
        ("וכשה", ["ו", "כ", "ש", "ה"]), ("ומה", ["ו", "מ", "ה"]), ("ושה", ["ו", "ש", "ה"]),
        ("ושב", ["ו", "ש", "ב"]), ("ושכ", ["ו", "ש", "כ"]), ("ושל", ["ו", "ש", "ל"]),
        ("ושמ", ["ו", "ש", "מ"]), ("וכש", ["ו", "כ", "ש"]), ("כשה", ["כ", "ש", "ה"]),
        ("שמה", ["ש", "מ", "ה"]), ("מה", ["מ", "ה"]), ("וה", ["ו", "ה"]),
        ("וב", ["ו", "ב"]), ("וכ", ["ו", "כ"]), ("ול", ["ו", "ל"]),
        ("ומ", ["ו", "מ"]), ("וש", ["ו", "ש"]), ("שה", ["ש", "ה"]),
        ("שב", ["ש", "ב"]), ("שכ", ["ש", "כ"]), ("של", ["ש", "ל"]),
        ("שמ", ["ש", "מ"]), ("כש", ["כ", "ש"]), ("מש", ["מ", "ש"]),
        ("ו", ["ו"]), ("ש", ["ש"]), ("ה", ["ה"]),
        ("ב", ["ב"]), ("כ", ["כ"]), ("ל", ["ל"]), ("מ", ["מ"])
    ]

    static let inflectedPrepsHe: [String: InflectedPrepHeSpec] = {
        let raw = """
            שלי|prep|של|my / mine|sheli|של|of|1sg (my)|per=1,num=sg
            שלך|prep|של|your / yours|shelkha / shelakh|של|of|2sg (your)|per=2,num=sg
            שלו|prep|של|his / its|shelo|של|of|3m.sg (his)|per=3,num=sg,gen=m
            שלה|prep|של|her / hers|shela|של|of|3f.sg (her)|per=3,num=sg,gen=f
            שלנו|prep|של|our / ours|shelanu|של|of|1pl (our)|per=1,num=pl
            שלכם|prep|של|your (pl.)|shelakhem|של|of|2m.pl (your)|per=2,num=pl,gen=m
            שלכן|prep|של|your (f.pl.)|shelakhen|של|of|2f.pl (your)|per=2,num=pl,gen=f
            שלהם|prep|של|their / theirs|shelahem|של|of|3m.pl (their)|per=3,num=pl,gen=m
            שלהן|prep|של|their (f.pl.)|shelahen|של|of|3f.pl (their)|per=3,num=pl,gen=f
            אותי|pron|את|me (obj.)|oti|את|DO|1sg (me)|per=1,num=sg,case=acc
            אותך|pron|את|you (obj.)|otkha / otakh|את|DO|2sg (you)|per=2,num=sg,case=acc
            אותו|pron|את|him / it|oto|את|DO|3m.sg (him)|per=3,num=sg,gen=m,case=acc
            אותה|pron|את|her / it|ota|את|DO|3f.sg (her)|per=3,num=sg,gen=f,case=acc
            אותנו|pron|את|us (obj.)|otanu|את|DO|1pl (us)|per=1,num=pl,case=acc
            אתכם|pron|את|you all (obj.)|etkhem|את|DO|2m.pl|per=2,num=pl,case=acc
            אותכם|pron|את|you all (spoken)|otkhem|את|DO|2m.pl|per=2,num=pl,case=acc
            אתכן|pron|את|you (f.pl. obj.)|etkhen|את|DO|2f.pl|per=2,num=pl,gen=f,case=acc
            אותם|pron|את|them (m.)|otam|את|DO|3m.pl (them)|per=3,num=pl,gen=m,case=acc
            אותן|pron|את|them (f.)|otan|את|DO|3f.pl (them)|per=3,num=pl,gen=f,case=acc
            איתי|prep|עם|with me|iti|עם|with|1sg (me)|per=1,num=sg
            אתי|prep|עם|with me|iti|עם|with|1sg (me)|per=1,num=sg
            איתך|prep|עם|with you|itkha / itakh|עם|with|2sg (you)|per=2,num=sg
            אתך|prep|עם|with you|itkha / itakh|עם|with|2sg (you)|per=2,num=sg
            איתו|prep|עם|with him|ito|עם|with|3m.sg (him)|per=3,num=sg,gen=m
            אתו|prep|עם|with him|ito|עם|with|3m.sg (him)|per=3,num=sg,gen=m
            איתה|prep|עם|with her|ita|עם|with|3f.sg (her)|per=3,num=sg,gen=f
            איתנו|prep|עם|with us|itanu|עם|with|1pl (us)|per=1,num=pl
            אתנו|prep|עם|with us|itanu|עם|with|1pl (us)|per=1,num=pl
            איתכם|prep|עם|with you all|itkhem|עם|with|2pl (you)|per=2,num=pl
            איתם|prep|עם|with them|itam|עם|with|3pl (them)|per=3,num=pl
            עמי|prep|עם|with me (lit.)|imi|עם|with|1sg (me)|per=1,num=sg
            עמו|prep|עם|with him (lit.)|imo|עם|with|3m.sg (him)|per=3,num=sg
            לי|prep|ל|to / for me|li|ל|to/for|1sg (me)|per=1,num=sg
            לך|prep|ל|to / for you|lekha / lakh|ל|to/for|2sg (you)|per=2,num=sg
            לו|prep|ל|to / for him|lo|ל|to/for|3m.sg (him)|per=3,num=sg,gen=m
            לה|prep|ל|to / for her|la|ל|to/for|3f.sg (her)|per=3,num=sg,gen=f
            לנו|prep|ל|to / for us|lanu|ל|to/for|1pl (us)|per=1,num=pl
            לכם|prep|ל|to / for you all|lakhem|ל|to/for|2m.pl|per=2,num=pl
            לכן|prep|ל|to / for you (f.pl)|lakhen|ל|to/for|2f.pl|per=2,num=pl,gen=f
            להם|prep|ל|to / for them|lahem|ל|to/for|3m.pl|per=3,num=pl
            להן|prep|ל|to / for them (f.)|lahen|ל|to/for|3f.pl|per=3,num=pl,gen=f
            בי|prep|ב|in / at me|bi|ב|in/at|1sg (me)|per=1,num=sg
            בך|prep|ב|in / at you|bekha / bakh|ב|in/at|2sg (you)|per=2,num=sg
            בו|prep|ב|in / at him/it|bo|ב|in/at|3m.sg|per=3,num=sg,gen=m
            בה|prep|ב|in / at her/it|ba|ב|in/at|3f.sg|per=3,num=sg,gen=f
            בנו|prep|ב|in / at us|banu|ב|in/at|1pl (us)|per=1,num=pl
            בכם|prep|ב|in / at you all|bakhem|ב|in/at|2pl|per=2,num=pl
            בהם|prep|ב|in / at them|bahem|ב|in/at|3m.pl|per=3,num=pl
            בהן|prep|ב|in / at them (f.)|bahen|ב|in/at|3f.pl|per=3,num=pl,gen=f
            ממני|prep|מן|from / than me|mimeni|מן|from|1sg (me)|per=1,num=sg
            ממך|prep|מן|from / than you|mimkha / mimekh|מן|from|2sg (you)|per=2,num=sg
            ממנו|prep|מן|from him / us|mimenu|מן|from|3m.sg / 1pl|per=3,num=sg
            ממנה|prep|מן|from her / it|mimena|מן|from|3f.sg|per=3,num=sg,gen=f
            מאיתנו|prep|מן|from us|me'itanu|מן|from|1pl (us)|per=1,num=pl
            מכם|prep|מן|from you all|mikhem|מן|from|2pl|per=2,num=pl
            מהם|prep|מן|from them|mehem|מן|from|3m.pl|per=3,num=pl
            מהן|prep|מן|from them (f.)|mehen|מן|from|3f.pl|per=3,num=pl,gen=f
            אליי|prep|אל|to / toward me|elay|אל|to|1sg (me)|per=1,num=sg
            אליך|prep|אל|to / toward you|elekha / elayikh|אל|to|2sg (you)|per=2,num=sg
            אליו|prep|אל|to / toward him|elav|אל|to|3m.sg|per=3,num=sg,gen=m
            אליה|prep|אל|to / toward her|eleha|אל|to|3f.sg|per=3,num=sg,gen=f
            אלינו|prep|אל|to / toward us|elenu|אל|to|1pl|per=1,num=pl
            אליהם|prep|אל|to / toward them|elehem|אל|to|3pl|per=3,num=pl
            עליי|prep|על|on / about me|alay|על|on/about|1sg (me)|per=1,num=sg
            עליך|prep|על|on / about you|alekha / alayikh|על|on/about|2sg (you)|per=2,num=sg
            עליו|prep|על|on / about him|alav|על|on/about|3m.sg|per=3,num=sg,gen=m
            עליה|prep|על|on / about her|aleha|על|on/about|3f.sg|per=3,num=sg,gen=f
            עלינו|prep|על|on / about us|alenu|על|on/about|1pl|per=1,num=pl
            עליהם|prep|על|on / about them|alehem|על|on/about|3pl|per=3,num=pl
            אצלי|prep|אצל|at my place / with me|etsli|אצל|at/with|1sg (me)|per=1,num=sg
            אצלך|prep|אצל|at your place|etslekha / etslekh|אצל|at/with|2sg (you)|per=2,num=sg
            אצלו|prep|אצל|at his place|etslo|אצל|at/with|3m.sg|per=3,num=sg,gen=m
            אצלה|prep|אצל|at her place|etsla|אצל|at/with|3f.sg|per=3,num=sg,gen=f
            אצלנו|prep|אצל|at our place|etslenu|אצל|at/with|1pl|per=1,num=pl
            אצלם|prep|אצל|at their place|etslam|אצל|at/with|3pl|per=3,num=pl
            בשבילי|prep|בשביל|for me|bishvili|בשביל|for|1sg|per=1,num=sg
            בשבילך|prep|בשביל|for you|bishvilkha|בשביל|for|2sg|per=2,num=sg
            בשבילו|prep|בשביל|for him|bishvilo|בשביל|for|3m.sg|per=3,num=sg
            בשבילה|prep|בשביל|for her|bishvila|בשביל|for|3f.sg|per=3,num=sg,gen=f
            בשבילנו|prep|בשביל|for us|bishvilenu|בשביל|for|1pl|per=1,num=pl
            כמוני|prep|כמו|like me|kamoni|כמו|like|1sg|per=1,num=sg
            כמוך|prep|כמו|like you|kamokha|כמו|like|2sg|per=2,num=sg
            אינו|aux|אין|is not (3m.sg)|eino|אין|not|3m.sg|per=3,num=sg,gen=m,neg=yes
            אינה|aux|אין|is not (3f.sg)|eina|אין|not|3f.sg|per=3,num=sg,gen=f,neg=yes
            אינם|aux|אין|are not (3m.pl)|einam|אין|not|3m.pl|per=3,num=pl,neg=yes
            אינני|aux|אין|I am not|eineni|אין|not|1sg|per=1,num=sg,neg=yes
            """
        var out: [String: InflectedPrepHeSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 9 {
            out[c[0]] = InflectedPrepHeSpec(
                pos: c[1], lemma: c[2], gloss: c[3], reading: c[4],
                prepForm: c[5], prepGloss: c[6], sufGloss: c[7],
                features: V2GrammarPackHelper.parseFeatMap(c[8])
            )
        }
        return out
    }()

    static let closedHe: [String: ClosedHeSpec] = {
        let raw = """
            אני|pron|אני|I|ani|1sg|he:pron:core
            אתה|pron|אתה|you (m.sg)|ata|2m.sg|he:pron:core
            הוא|pron|הוא|he / it / is|hu|3m.sg|he:pron:core
            היא|pron|היא|she / it / is|hi|3f.sg|he:pron:core
            אנחנו|pron|אנחנו|we|anakhnu|1pl|he:pron:core
            אנו|pron|אנחנו|we (formal)|anu|1pl|he:pron:core
            אתם|pron|אתם|you all (m./mixed)|atem|2m.pl|he:pron:core
            אתן|pron|אתן|you all (f.)|aten|2f.pl|he:pron:core
            הם|pron|הם|they / are (m.)|hem|3m.pl|he:pron:core
            הן|pron|הן|they / are (f.)|hen|3f.pl|he:pron:core
            זה|pron|זה|this / it (m.)|ze|dem.m|he:pron:core
            זאת|pron|זה|this / it (f.)|zot|dem.f|he:pron:core
            זו|pron|זה|this (f.)|zo|dem.f|he:pron:core
            אלה|pron|אלה|these|ele|dem.pl|he:pron:core
            אלו|pron|אלה|these / those|elu|dem.pl|he:pron:core
            מה|pron|מה|what|ma|q|he:pron:core
            מי|pron|מי|who|mi|q|he:pron:core
            איפה|adv|איפה|where|eifo|q|he:pos:adv
            מתי|adv|מתי|when|matay|q|he:pos:adv
            למה|adv|למה|why|lama|q|he:pos:adv
            איך|adv|איך|how|eikh|q|he:pos:adv
            כמה|adv|כמה|how much / several|kama|q/quant|he:pos:adv
            האם|part|האם|whether / yes-no Q|ha'im|q|he:pos:adv
            של|prep|של|of / ’s|shel||he:prep:core
            על|prep|על|on / about|al||he:prep:core
            עם|prep|עם|with|im||he:prep:core
            אל|prep|אל|to / toward (or don’t!)|el / al||he:prep:core
            מן|prep|מן|from|min||he:prep:core
            אצל|prep|אצל|at [someone’s] place|etsel||he:prep:core
            בשביל|prep|בשביל|for|bishvil||he:prep:core
            עבור|prep|עבור|for / on behalf of|avur||he:prep:core
            לפני|prep|לפני|before / ago|lifnei||he:prep:core
            אחרי|prep|אחרי|after / behind|akharei||he:prep:core
            לאחר|prep|לאחר|after (formal)|le'akhar||he:prep:core
            בין|prep|בין|between / among|bein||he:prep:core
            כמו|prep|כמו|like / as|kmo||he:prep:core
            ליד|prep|ליד|next to / near|leyad||he:prep:core
            בלי|prep|בלי|without|bli||he:prep:core
            ללא|prep|ללא|without (formal)|lelo||he:prep:core
            נגד|prep|נגד|against|neged||he:prep:core
            תחת|prep|תחת|under|takhat||he:prep:core
            בתוך|prep|בתוך|inside|betokh||he:prep:core
            מול|prep|מול|opposite / facing|mul||he:prep:core
            דרך|prep|דרך|through / way|derekh||he:prep:core
            עד|prep|עד|until / up to|ad||he:prep:core
            בעקבות|prep|בעקבות|following / in wake of|be'ikvot||he:prep:core
            באמצעות|prep|באמצעות|by means of / via|be'emtsa'ut||he:prep:core
            בידי|prep|בידי|by (agent) / in hands of|biydei||he:prep:core
            מנת|noun|מנת|for sake of (על מנת)|menat|construct|he:constr:smikhut
            פי|noun|פה|according to (על פי) / mouth of|pi|construct|he:constr:smikhut
            שני|num|שניים|two (m. construct)|shnei|construct|he:pos:propn_num
            שתי|num|שתיים|two (f. construct)|shtei|construct|he:pos:propn_num
            שניים|num|שניים|two (m.)|shnayim|m|he:pos:propn_num
            שתיים|num|שתיים|two (f.)|shtayim|f|he:pos:propn_num
            רבים|adj|רב|many (m.pl)|rabim|m.pl|he:pos:adj
            רבות|adj|רב|many (f.pl)|rabot|f.pl|he:pos:adj
            נוספים|adj|נוסף|additional (m.pl)|nosafim|m.pl|he:pos:adj
            נוספות|adj|נוסף|additional (f.pl)|nosafot|f.pl|he:pos:adj
            יש|verb|יש|there is / have|yesh|existential|he:pred:yesh_ein
            אין|verb|אין|there is no / don’t have|ein|neg existential|he:pred:yesh_ein
            לא|adv|לא|no / not|lo|neg|he:neg:lo_al
            כן|adv|כן|yes / indeed|ken||he:pos:adv
            אבל|conj|אבל|but|aval||he:conj:core
            אך|conj|אך|however / but|akh||he:conj:core
            או|conj|או|or|o||he:conj:core
            אם|conj_sub|אם|if / whether|im||he:conj:core
            כי|conj_sub|כי|because / that|ki||he:conj:core
            אשר|conj_sub|אשר|which / who (formal)|asher|rel|he:conj:core
            כדי|conj_sub|כדי|in order to|kdei||he:conj:core
            בגלל|prep|בגלל|because of|biglal||he:prep:core
            למרות|prep|למרות|despite|lamrot||he:prep:core
            גם|adv|גם|also / too|gam||he:pos:adv
            רק|adv|רק|only / just|rak||he:pos:adv
            כבר|adv|כבר|already|kvar||he:pos:adv
            עוד|adv|עוד|more / still|od||he:pos:adv
            עכשיו|adv|עכשיו|now|akhshav||he:pos:adv
            היום|adv|היום|today|hayom||he:pos:adv
            מחר|adv|מחר|tomorrow|makhar||he:pos:adv
            אתמול|adv|אתמול|yesterday|etmol||he:pos:adv
            תמיד|adv|תמיד|always|tamid||he:pos:adv
            מאוד|adv|מאוד|very / much|me'od||he:pos:adv
            הכי|adv|הכי|the most (superlative)|hakhi|superlative|he:pos:adv
            יותר|adv|יותר|more|yoter|comparative|he:pos:adv
            פחות|adv|פחות|less|pakhot||he:pos:adv
            כאן|adv|כאן|here|kan||he:pos:adv
            פה|adv|פה|here (spoken)|po||he:pos:adv
            שם|adv|שם|there|sham||he:pos:adv
            הנה|adv|הנה|here! / hither|hine / hena||he:pos:adv
            אולי|adv|אולי|maybe / perhaps|ulay||he:pos:adv
            בכלל|adv|בכלל|at all / in general|bikhlal||he:pos:adv
            בבקשה|intj|בבקשה|please / you’re welcome|bevakasha||he:pos:adv
            תודה|intj|תודה|thank you|toda||he:pos:adv
            שלום|intj|שלום|hello / peace|shalom||he:pos:adv
            היי|intj|היי|hi / hey|hay||he:pos:adv
            אפשר|adv|אפשר|possible / may I…?|efshar|modal|he:form:NFIN
            צריך|adj|צריך|need to / must (m.)|tsarikh|modal|he:form:NFIN
            צריכה|adj|צריך|need to / must (f.)|tsrikha|modal f.|he:form:NFIN
            יכול|adj|יכול|can / able (m.)|yakhol|modal|he:form:NFIN
            יכולה|adj|יכול|can / able (f.)|yekhola|modal f.|he:form:NFIN
            כל|det|כל|all / every|kol||he:pos:adj
            הכל|pron|הכל|everything|hakol||he:pron:core
            הרבה|det|הרבה|many / a lot|harbe||he:pos:adv
            קצת|adv|קצת|a little|ktsat||he:pos:adv
            ללכת|verb|הלך|to go / walk|lalekhet|inf (Pa'al)|he:form:NFIN
            לעשות|verb|עשה|to do / make|la'asot|inf (Pa'al)|he:form:NFIN
            להיות|verb|היה|to be|lihyot|inf (Pa'al)|he:form:NFIN
            לראות|verb|ראה|to see|lir'ot|inf (Pa'al)|he:form:NFIN
            לבוא|verb|בא|to come|lavo|inf (Pa'al)|he:form:NFIN
            לתת|verb|נתן|to give|latet|inf (Pa'al)|he:form:NFIN
            לקחת|verb|לקח|to take|lakakhat|inf (Pa'al)|he:form:NFIN
            לדעת|verb|ידע|to know|lada'at|inf (Pa'al)|he:form:NFIN
            לומר|verb|אמר|to say|lomar|inf (Pa'al)|he:form:NFIN
            להגיד|verb|הגיד|to tell / say|lehagid|inf (Hif'il)|he:form:NFIN
            לשבת|verb|ישב|to sit|lashevet|inf (Pa'al)|he:form:NFIN
            לצאת|verb|יצא|to go out / leave|latset|inf (Pa'al)|he:form:NFIN
            לדבר|verb|דיבר|to speak|ledaber|inf (Pi'el)|he:form:NFIN
            לשלם|verb|שילם|to pay|leshalem|inf (Pi'el)|he:form:NFIN
            """
        var out: [String: ClosedHeSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 7 {
            out[c[0]] = ClosedHeSpec(pos: c[1], lemma: c[2], gloss: c[3], reading: c[4], subpos: c[5], cardId: c[6])
        }
        return out
    }()

    static let hufPastSuffixes: [HufSuffixRule] = [
        HufSuffixRule(
            suffix: "", label: "3m.sg past", features: ["tense": "past", "per": "3", "gen": "m", "num": "sg"]),
        HufSuffixRule(suffix: "תי", label: "1sg past", features: ["tense": "past", "per": "1", "num": "sg"]),
        HufSuffixRule(
            suffix: "תם", label: "2m.pl past", features: ["tense": "past", "per": "2", "gen": "m", "num": "pl"]),
        HufSuffixRule(
            suffix: "תן", label: "2f.pl past", features: ["tense": "past", "per": "2", "gen": "f", "num": "pl"]),
        HufSuffixRule(suffix: "נו", label: "1pl past", features: ["tense": "past", "per": "1", "num": "pl"]),
        HufSuffixRule(suffix: "ו", label: "3pl past", features: ["tense": "past", "per": "3", "num": "pl"]),
        HufSuffixRule(
            suffix: "ה", label: "3f.sg past", features: ["tense": "past", "per": "3", "gen": "f", "num": "sg"]),
        HufSuffixRule(suffix: "ת", label: "2sg past", features: ["tense": "past", "per": "2", "num": "sg"])
    ]

    static let hufPresSuffixes: [HufSuffixRule] = [
        HufSuffixRule(suffix: "ים", label: "m.pl pres.", features: ["tense": "pres", "gen": "m", "num": "pl"]),
        HufSuffixRule(suffix: "ות", label: "f.pl pres.", features: ["tense": "pres", "gen": "f", "num": "pl"]),
        HufSuffixRule(suffix: "ת", label: "f.sg pres.", features: ["tense": "pres", "gen": "f", "num": "sg"]),
        HufSuffixRule(suffix: "", label: "m.sg pres.", features: ["tense": "pres", "gen": "m", "num": "sg"])
    ]

    static func stripNiqqud(_ text: String) -> String {
        let cleaned = V2GrammarPackHelper.replaceAll(text, regex: niqqudRegex, with: "")
            .replacingOccurrences(of: "״", with: "\"")
            .replacingOccurrences(of: "׳", with: "'")
        var out = String.UnicodeScalarView()
        out.reserveCapacity(cleaned.unicodeScalars.count)
        for sc in cleaned.unicodeScalars where sc != "\u{200F}" && sc != "\u{200E}" {
            out.append(sc)
        }
        return String(out).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func fixFinalHe(_ text: String) -> String {
        guard !text.isEmpty else { return text }
        var chars = Array(text)
        let lastIdx = chars.count - 1
        let breakSet = Set<Character>(["\"", "'", "-", "־", " "])
        for i in chars.indices {
            let isEnd = (i == lastIdx) || (i == lastIdx - 1 && chars[lastIdx] == "'")
            let ch = chars[i]
            if isEnd, let fin = toFinal[ch], chars[lastIdx] != "'" {
                chars[i] = fin
            } else if !isEnd, let med = fromFinal[ch], !breakSet.contains(chars[i + 1]) {
                chars[i] = med
            }
        }
        return String(chars)
    }

    static func foldHe(_ text: String) -> String {
        let stripped = stripNiqqud(text).replacingOccurrences(of: "\"", with: "")
        guard !stripped.isEmpty else { return "" }
        return stripped.split(whereSeparator: \.isWhitespace)
            .map { fixFinalHe(String($0)) }
            .joined(separator: " ")
    }

    static func humanHeFeats(_ feats: String) -> (features: [String: String], cards: [String], label: String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        if parts.contains("NFIN") || parts.contains("V.MSDR") {
            return (["form": "inf"], ["he:form:NFIN"], "infinitive")
        }
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("he:mood:IMP")
        } else if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("he:tense:PST")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("he:tense:FUT")
        } else if parts.contains("PRS") || parts.contains("V.PTCP") {
            f["tense"] = "pres"
            cards.append("he:tense:PRS")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") {
            f["num"] = "sg"
        } else if parts.contains("PL") {
            f["num"] = "pl"
        } else if parts.contains("DU") {
            f["num"] = "du"
        }
        if parts.contains("FEM") { f["gen"] = "f" } else if parts.contains("MASC") { f["gen"] = "m" }
        if parts.contains("CONSSD") || parts.contains("CONST") {
            f["state"] = "construct"
            cards.append("he:constr:smikhut")
        }
        let perNum = f["per"].map { "\($0)\(f["num"] ?? "")" } ?? (f["num"] ?? "")
        let lbl = [
            perNum, f["gen"] ?? "", f["tense"] ?? (f["mood"] ?? ""), f["state"] == "construct" ? "construct" : ""
        ]
        .filter { !$0.isEmpty }
        .joined(separator: " ")
        return (f, cards, lbl)
    }
}
