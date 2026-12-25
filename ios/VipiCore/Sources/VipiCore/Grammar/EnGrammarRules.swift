import Foundation

/// Static English (`en`) linguistic tables, contraction regexes, and UniMorph decoders.
enum EnGrammarRules {
    struct AuxVerbSpec: Sendable {
        let subpos: String
        let features: [String: String]
        let gloss: String
    }

    struct SpokenReductionSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let morphemes: [MorphemePiece]
    }

    struct ClosedEnSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
        let cardId: String
    }

    struct SuffixFallbackRule: Sendable {
        let suffix: String
        let restores: [String]
        let posWant: Set<String>
        let cardId: String
        let label: String
        let features: [String: String]
    }

    static let rawChunkRegex = try! NSRegularExpression(
        pattern: #"['’]?[A-Za-z0-9\p{Mn}]++(?:['’\-][A-Za-z0-9\p{Mn}]++)*+['’]?|[.,!?;:()\[\]"“”«»—–…]+|\s+|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–…]+$"#)
    static let asciiLetterRegex = try! NSRegularExpression(pattern: #"[A-Za-z]"#)
    static let decadeAposRegex = try! NSRegularExpression(pattern: #"^['’]\d{2}s?$"#)
    static let doubleContrRegex = try! NSRegularExpression(
        pattern: #"^([A-Za-z]+)(n['’]t)(['’]ve)$|^([A-Za-z]+)(['’]d|['’]ll)(['’]ve)$"#,
        options: [.caseInsensitive]
    )
    static let negNtRegex = try! NSRegularExpression(
        pattern: #"^([A-Za-z]+)(n['’]t)$"#,
        options: [.caseInsensitive]
    )
    static let encliticEnRegex = try! NSRegularExpression(
        pattern: #"^([A-Za-z0-9]+)(['’](?:m|re|ve|ll|d|s))$"#,
        options: [.caseInsensitive]
    )

    static let sentEndPuncts: Set<String> = [".", "!", "?", "\"", "“", "‘", "'"]

    static let keepWholeApos: Set<String> = [
        "y'all", "ain't", "o'clock", "ma'am", "c'mon", "ne'er",
        "rock'n'roll", "'cause", "'em", "'til", "'bout", "'ya"
    ]

    static let modals: Set<String> = [
        "can", "ca", "could", "will", "wo", "would",
        "shall", "sha", "should", "may", "might", "must"
    ]

    static let modalGloss: [String: (lemma: String, gloss: String)] = [
        "can": ("can", "can / be able"),
        "ca": ("can", "can (in can’t)"),
        "could": ("could", "could (past / polite)"),
        "will": ("will", "will (future)"),
        "wo": ("will", "will (in won’t)"),
        "would": ("would", "would (conditional / habit)"),
        "shall": ("shall", "shall (offer / formal fut.)"),
        "sha": ("shall", "shall (in shan’t)"),
        "should": ("should", "should (advice / expectation)"),
        "may": ("may", "may (possibility / permission)"),
        "might": ("might", "might (possibility)"),
        "must": ("must", "must (necessity / deduction)")
    ]

    static let beForms: [String: AuxVerbSpec] = [
        "be": AuxVerbSpec(subpos: "infinitive", features: ["form": "inf"], gloss: "be"),
        "am": AuxVerbSpec(subpos: "1sg pres", features: ["per": "1", "num": "sg", "tense": "pres"], gloss: "am"),
        "is": AuxVerbSpec(subpos: "3sg pres", features: ["per": "3", "num": "sg", "tense": "pres"], gloss: "is"),
        "are": AuxVerbSpec(subpos: "pres", features: ["tense": "pres"], gloss: "are"),
        "was": AuxVerbSpec(subpos: "1/3sg past", features: ["num": "sg", "tense": "past"], gloss: "was"),
        "were": AuxVerbSpec(subpos: "past / irrealis", features: ["tense": "past"], gloss: "were"),
        "been": AuxVerbSpec(subpos: "past participle", features: ["form": "ptcp"], gloss: "been"),
        "being": AuxVerbSpec(subpos: "pres. participle", features: ["form": "ing"], gloss: "being")
    ]

    static let haveForms: [String: AuxVerbSpec] = [
        "have": AuxVerbSpec(subpos: "pres / inf", features: ["tense": "pres"], gloss: "have"),
        "has": AuxVerbSpec(subpos: "3sg pres", features: ["per": "3", "num": "sg", "tense": "pres"], gloss: "has"),
        "had": AuxVerbSpec(subpos: "past / ptcp", features: ["tense": "past"], gloss: "had"),
        "having": AuxVerbSpec(subpos: "pres. participle", features: ["form": "ing"], gloss: "having")
    ]

    static let doForms: [String: AuxVerbSpec] = [
        "do": AuxVerbSpec(subpos: "pres / inf", features: ["tense": "pres"], gloss: "do"),
        "does": AuxVerbSpec(subpos: "3sg pres", features: ["per": "3", "num": "sg", "tense": "pres"], gloss: "does"),
        "did": AuxVerbSpec(subpos: "past", features: ["tense": "past"], gloss: "did"),
        "done": AuxVerbSpec(subpos: "past participle", features: ["form": "ptcp"], gloss: "done"),
        "doing": AuxVerbSpec(subpos: "pres. participle", features: ["form": "ing"], gloss: "doing")
    ]

    static let spokenReductions: [String: SpokenReductionSpec] = [
        "gonna": SpokenReductionSpec(
            pos: "verb", lemma: "go", gloss: "going to (future plan)",
            morphemes: [
                MorphemePiece(form: "gon", gloss: "going", role: "verb"),
                MorphemePiece(form: "na", gloss: "to", role: "part")
            ]
        ),
        "wanna": SpokenReductionSpec(
            pos: "verb", lemma: "want", gloss: "want to",
            morphemes: [
                MorphemePiece(form: "wan", gloss: "want", role: "verb"),
                MorphemePiece(form: "na", gloss: "to", role: "part")
            ]
        ),
        "gotta": SpokenReductionSpec(
            pos: "verb", lemma: "get", gloss: "(have) got to / must",
            morphemes: [
                MorphemePiece(form: "got", gloss: "got", role: "verb"),
                MorphemePiece(form: "ta", gloss: "to", role: "part")
            ]
        ),
        "kinda": SpokenReductionSpec(
            pos: "adv", lemma: "kind of", gloss: "kind of / somewhat",
            morphemes: [
                MorphemePiece(form: "kind", gloss: "kind", role: "noun"),
                MorphemePiece(form: "a", gloss: "of", role: "prep")
            ]
        ),
        "sorta": SpokenReductionSpec(
            pos: "adv", lemma: "sort of", gloss: "sort of / somewhat",
            morphemes: [
                MorphemePiece(form: "sort", gloss: "sort", role: "noun"),
                MorphemePiece(form: "a", gloss: "of", role: "prep")
            ]
        ),
        "lemme": SpokenReductionSpec(
            pos: "verb", lemma: "let", gloss: "let me",
            morphemes: [
                MorphemePiece(form: "lem", gloss: "let", role: "verb"),
                MorphemePiece(form: "me", gloss: "me", role: "pron")
            ]
        ),
        "gimme": SpokenReductionSpec(
            pos: "verb", lemma: "give", gloss: "give me",
            morphemes: [
                MorphemePiece(form: "gim", gloss: "give", role: "verb"),
                MorphemePiece(form: "me", gloss: "me", role: "pron")
            ]
        ),
        "dunno": SpokenReductionSpec(
            pos: "verb", lemma: "know", gloss: "don’t know",
            morphemes: [
                MorphemePiece(form: "dun", gloss: "do not", role: "aux"),
                MorphemePiece(form: "no", gloss: "know", role: "verb")
            ]
        ),
        "ain't": SpokenReductionSpec(
            pos: "aux", lemma: "be", gloss: "am/is/are/have not",
            morphemes: [
                MorphemePiece(form: "ai", gloss: "be / have", role: "aux"),
                MorphemePiece(form: "n't", gloss: "not", role: "part")
            ]
        ),
        "y'all": SpokenReductionSpec(
            pos: "pron", lemma: "y'all", gloss: "you all (pl.)",
            morphemes: [
                MorphemePiece(form: "y'", gloss: "you", role: "pron"),
                MorphemePiece(form: "all", gloss: "all", role: "det")
            ]
        ),
        "c'mon": SpokenReductionSpec(
            pos: "intj", lemma: "come on", gloss: "come on!",
            morphemes: [
                MorphemePiece(form: "c'm", gloss: "come", role: "verb"),
                MorphemePiece(form: "on", gloss: "on", role: "part")
            ]
        )
    ]

    static let closedExact: [String: ClosedEnSpec] = {
        let raw = """
            the|det|the|the (specific)|def|en:det:a_an_the
            a|det|a|a / one|indef|en:det:a_an_the
            an|det|a|an (+ vowel sound)|indef|en:det:a_an_the
            every|det|every|every|quant|en:det:quant_dem
            each|det|each|each|quant|en:det:quant_dem
            another|det|another|another|quant|en:det:quant_dem
            some|det|some|some|quant|en:det:quant_dem
            any|det|any|any|quant|en:det:quant_dem
            either|det|either|either|quant|en:det:quant_dem
            neither|det|neither|neither|quant|en:det:quant_dem
            both|det|both|both|quant|en:det:quant_dem
            many|adj|many|many (+ plural)|quant|en:det:quant_dem
            few|adj|few|few (+ plural)|quant|en:det:quant_dem
            several|adj|several|several|quant|en:det:quant_dem
            other|adj|other|other||en:pos:adj
            first|adj|first|first (1st)|ordinal|en:pos:adj
            second|adj|second|second (2nd)|ordinal|en:pos:adj
            third|adj|third|third (3rd)|ordinal|en:pos:adj
            able|adj|able|able (be able to)||en:pos:adj
            former|adj|former|former||en:pos:adj
            large|adj|large|large||en:pos:adj
            i|pron|I|I (1sg subj.)|1sg subj|en:pron:core
            me|pron|I|me (1sg obj.)|1sg obj|en:pron:core
            my|det|my|my|1sg poss|en:pron:core
            mine|pron|mine|mine|1sg poss pron|en:pron:core
            myself|pron|myself|myself|1sg refl|en:pron:core
            you|pron|you|you (sg. & pl.)|2nd|en:pron:core
            your|det|your|your|2nd poss|en:pron:core
            yours|pron|yours|yours|2nd poss pron|en:pron:core
            yourself|pron|yourself|yourself|2sg refl|en:pron:core
            yourselves|pron|yourselves|yourselves|2pl refl|en:pron:core
            he|pron|he|he (3sg m. subj.)|3sg m subj|en:pron:core
            him|pron|he|him (3sg m. obj.)|3sg m obj|en:pron:core
            his|det|his|his|3sg m poss|en:pron:core
            himself|pron|himself|himself|3sg m refl|en:pron:core
            she|pron|she|she (3sg f. subj.)|3sg f subj|en:pron:core
            hers|pron|hers|hers|3sg f poss pron|en:pron:core
            herself|pron|herself|herself|3sg f refl|en:pron:core
            it|pron|it|it|3sg n|en:pron:core
            its|det|its|its (no apostrophe!)|3sg n poss|en:pron:core
            itself|pron|itself|itself|3sg n refl|en:pron:core
            we|pron|we|we (1pl subj.)|1pl subj|en:pron:core
            us|pron|we|us (1pl obj.)|1pl obj|en:pron:core
            our|det|our|our|1pl poss|en:pron:core
            ours|pron|ours|ours|1pl poss pron|en:pron:core
            ourselves|pron|ourselves|ourselves|1pl refl|en:pron:core
            they|pron|they|they (3pl / sg. neutral)|3pl subj|en:pron:core
            them|pron|they|them (3pl obj.)|3pl obj|en:pron:core
            their|det|their|their|3pl poss|en:pron:core
            theirs|pron|theirs|theirs|3pl poss pron|en:pron:core
            themselves|pron|themselves|themselves|3pl refl|en:pron:core
            who|pron|who|who|rel/interrog|en:pron:core
            whom|pron|whom|whom (obj.)|rel/interrog|en:pron:core
            whose|pron|whose|whose|poss rel|en:pron:core
            someone|pron|someone|someone|indef|en:pron:core
            somebody|pron|somebody|somebody|indef|en:pron:core
            something|pron|something|something|indef|en:pron:core
            anyone|pron|anyone|anyone|indef|en:pron:core
            anybody|pron|anybody|anybody|indef|en:pron:core
            anything|pron|anything|anything|indef|en:pron:core
            everyone|pron|everyone|everyone|indef|en:pron:core
            everybody|pron|everybody|everybody|indef|en:pron:core
            everything|pron|everything|everything|indef|en:pron:core
            nobody|pron|nobody|nobody|neg indef|en:pron:core
            nothing|pron|nothing|nothing|neg indef|en:pron:core
            not|part|not|not|neg|en:contr:neg_nt
            never|adv|never|never|neg freq|en:pos:adv
            always|adv|always|always|freq|en:pos:adv
            often|adv|often|often|freq|en:pos:adv
            usually|adv|usually|usually|freq|en:pos:adv
            already|adv|already|already|aspect|en:pos:adv
            also|adv|also|also||en:pos:adv
            very|adv|very|very|degree|en:pos:adv
            really|adv|really|really|degree|en:pos:adv
            too|adv|too|too / also|degree|en:pos:adv
            quite|adv|quite|quite|degree|en:pos:adv
            almost|adv|almost|almost|degree|en:pos:adv
            perhaps|adv|perhaps|perhaps||en:pos:adv
            maybe|adv|maybe|maybe||en:pos:adv
            ago|adv|ago|ago (in the past)|time|en:tense:PST
            later|adv|late|later|cmp|en:pos:adv
            here|adv|here|here|place|en:pos:adv
            where|adv|where|where|wh-adv|en:pos:adv
            when|adv|when|when|wh-adv|en:conj:core
            why|adv|why|why|wh-adv|en:pos:adv
            how|adv|how|how|wh-adv|en:pos:adv
            and|conj|and|and|coord|en:conj:core
            but|conj|but|but|coord|en:conj:core
            or|conj|or|or|coord|en:conj:core
            nor|conj|nor|nor|coord|en:conj:core
            yet|adv|yet|yet||en:pos:adv
            because|conj_sub|because|because|sub|en:conj:core
            although|conj_sub|although|although|sub|en:conj:core
            though|conj_sub|though|though|sub|en:conj:core
            if|conj_sub|if|if|cond|en:conj:core
            unless|conj_sub|unless|unless (if not)|cond|en:conj:core
            whether|conj_sub|whether|whether|sub|en:conj:core
            while|conj_sub|while|while|sub|en:conj:core
            whereas|conj_sub|whereas|whereas|sub|en:conj:core
            than|prep|than|than (comparison)||en:pos:adj
            of|prep|of|of||en:prep:in_on_at
            in|prep|in|in (enclosed / month / year)||en:prep:in_on_at
            on|prep|on|on (surface / day / date)||en:prep:in_on_at
            at|prep|at|at (exact point / clock time)||en:prep:in_on_at
            from|prep|from|from||en:prep:in_on_at
            with|prep|with|with||en:prep:in_on_at
            without|prep|without|without||en:prep:in_on_at
            by|prep|by|by (agent / means / deadline)||en:prep:in_on_at
            into|prep|into|into||en:prep:in_on_at
            onto|prep|onto|onto||en:prep:in_on_at
            through|prep|through|through||en:prep:in_on_at
            during|prep|during|during||en:prep:in_on_at
            between|prep|between|between||en:prep:in_on_at
            among|prep|among|among||en:prep:in_on_at
            against|prep|against|against||en:prep:in_on_at
            under|prep|under|under||en:prep:in_on_at
            within|prep|within|within||en:prep:in_on_at
            across|prep|across|across||en:prep:in_on_at
            toward|prep|toward|toward||en:prep:in_on_at
            towards|prep|towards|towards||en:prep:in_on_at
            despite|prep|despite|despite (no 'of'!)||en:prep:in_on_at
            for|prep|for|for (duration / recipient)||en:contrast:since_for
            since|prep|since|since (start time / because)||en:contrast:since_for
            """
        var out: [String: ClosedEnSpec] = [:]
        for cols in V2GrammarPackHelper.parseTableRows(raw) where cols.count == 6 {
            out[cols[0]] = ClosedEnSpec(
                pos: cols[1], lemma: cols[2], gloss: cols[3], subpos: cols[4], cardId: cols[5]
            )
        }
        return out
    }()

    static let detLike: Set<String> = [
        "the", "a", "an", "this", "that", "these", "those",
        "my", "your", "his", "her", "its", "our", "their",
        "some", "any", "no", "every", "each", "another", "all",
        "both", "such", "many", "much", "few", "several", "'s", "’s", "'"
    ]

    static let subjPron: Set<String> = ["i", "you", "he", "she", "it", "we", "they", "who", "y'all"]
    static let subj3SgPron: Set<String> = [
        "he", "she", "it", "who", "someone", "somebody", "everyone",
        "everybody", "nobody", "anyone", "something", "nothing", "everything"
    ]
    static let objPron: Set<String> = [
        "me", "you", "him", "her", "it", "us", "them", "whom",
        "myself", "yourself", "himself", "herself", "itself", "ourselves", "themselves"
    ]
    static let activePerfParticiples: Set<String> = [
        "been", "got", "gotten", "had", "gone", "come", "arrived", "left", "become",
        "happened", "occurred", "started", "begun", "finished", "worked", "lived", "stayed",
        "died", "fallen", "grown", "risen", "appeared", "disappeared", "returned", "changed",
        "won", "lost", "eaten", "drunk", "slept", "spoken", "talked", "walked", "run"
    ]
    static let sconjPrevVerbs: Set<String> = [
        "say", "says", "said", "tell", "tells", "told", "think", "thinks", "thought",
        "know", "knows", "knew", "believe", "believes", "believed", "hope", "hopes", "hoped",
        "see", "saw", "show", "shows", "showed", "shown", "mean", "means", "meant",
        "suggest", "suggests", "suggested", "argue", "argues", "argued", "claim", "claims", "claimed",
        "report", "reports", "reported", "find", "found", "realize", "realized", "ensure",
        "insist", "insisted", "note", "noted", "add", "added", "explain", "explained",
        "announce", "announced", "confirm", "confirmed", "decide", "decided", "agree", "agreed",
        "feel", "felt", "fear", "worry", "doubt", "wish", "imagine", "assume", "prove",
        "state", "stated", "warn", "warned", "reveal", "revealed", "indicate", "indicated",
        "estimate", "estimated", "discover", "discovered", "learn", "learned", "sure", "certain",
        "clear", "obvious", "glad", "happy", "afraid", "aware", "confident", "convinced",
        "true", "likely", "possible", "fact", "idea", "news", "reason", "evidence", "sign", "proof",
        "so", "such", "now", "in"
    ]
    static let cardinalNums: Set<String> = [
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen",
        "eighteen", "nineteen", "twenty", "thirty", "forty", "fifty", "sixty", "seventy",
        "eighty", "ninety", "hundred", "thousand", "million", "billion", "trillion"
    ]
    static let phrasalParticles: Set<String> = [
        "up", "out", "off", "on", "in", "down", "away", "back",
        "over", "through", "along", "around", "into", "after", "forward"
    ]
    static let uncountableTraps: Set<String> = [
        "advice", "information", "furniture", "luggage", "baggage", "equipment", "homework",
        "housework", "research", "traffic", "weather", "news", "knowledge", "progress",
        "feedback", "software", "hardware", "scenery"
    ]
    static let commonBaseVerbs: Set<String> = [
        "be", "have", "do", "go", "get", "make", "take", "see", "come", "say", "tell",
        "know", "think", "find", "give", "work", "use", "try", "leave", "put", "keep", "let"
    ]
    static let neverBaseVerbs: Set<String> = [
        "me", "him", "us", "them", "war", "world", "city", "country", "year", "years",
        "day", "days", "people", "men", "women", "children", "school", "home", "life",
        "death", "sea", "earth", "north", "south", "east", "west"
    ]
    static let irregPastParticiples: Set<String> = [
        "been", "done", "had", "gone", "seen", "made", "taken", "known", "given", "found",
        "told", "said", "written", "built", "sent", "left", "kept", "put", "set", "cut",
        "hit", "brought", "bought", "thought", "caught", "taught"
    ]
    static let nonNominalHeads: Set<String> = [
        "to", "of", "in", "on", "at", "for", "with", "by", "from", "and", "or", "but",
        "that", "which", "who", "is", "are", "was", "were", "has", "have", "had",
        "as", "than", "if", "when", "while", "because"
    ]
    static let pronHostsForS: Set<String> = [
        "it", "he", "she", "that", "there", "here", "what", "who",
        "where", "when", "why", "how", "everything", "nothing", "something"
    ]
    static let homographBaseGuards: Set<String> = [
        "people", "media", "data", "news", "number", "former", "later"
    ]

    static let suffixFallbacks: [SuffixFallbackRule] = [
        SuffixFallbackRule(
            suffix: "ing", restores: ["", "e"], posWant: ["verb"], cardId: "en:form:ING", label: "-ing",
            features: ["form": "ing"]),
        SuffixFallbackRule(
            suffix: "ed", restores: ["", "e", "y"], posWant: ["verb"], cardId: "en:tense:PST", label: "past / ptcp",
            features: ["tense": "past"]),
        SuffixFallbackRule(
            suffix: "ies", restores: ["y"], posWant: ["noun", "verb"], cardId: "en:pos:noun", label: "plural / 3sg",
            features: ["num": "pl"]),
        SuffixFallbackRule(
            suffix: "es", restores: ["", "e"], posWant: ["noun", "verb"], cardId: "en:pos:noun", label: "plural / 3sg",
            features: ["num": "pl"]),
        SuffixFallbackRule(
            suffix: "s", restores: [""], posWant: ["noun", "verb"], cardId: "en:pos:noun", label: "plural / 3sg",
            features: ["num": "pl"])
    ]

    static func foldEn(_ text: String) -> String {
        let low = text.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
        return V2GrammarPackHelper.stripNonSpacingMarks(low)
    }

    static func humanEnFeats(_ feats: String) -> (features: [String: String], cards: [String], label: String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        if parts.contains("N") && parts.contains("PL") {
            return (["num": "pl"], ["en:pos:noun"], "plural")
        }
        if parts.contains("ADJ") {
            if parts.contains("CMPR") { return (["deg": "cmp"], ["en:pos:adj"], "comparative (-er)") }
            if parts.contains("SPRL") { return (["deg": "sup"], ["en:pos:adj"], "superlative (-est)") }
            return ([:], ["en:pos:adj"], "")
        }
        if parts.contains("V.PTCP") && parts.contains("PRS") {
            return (["form": "ing"], ["en:form:ING"], "-ing participle / gerund")
        }
        if parts.contains("V.PTCP") && parts.contains("PST") {
            return (["form": "ptcp"], ["en:form:PTCP"], "past participle")
        }
        if parts.contains("PST") {
            return (["tense": "past"], ["en:tense:PST"], "simple past")
        }
        if parts.contains("PRS") && parts.contains("3") && parts.contains("SG") {
            return (["tense": "pres", "per": "3", "num": "sg"], ["en:tense:PRS"], "3sg present (-s)")
        }
        if parts.contains("NFIN") {
            return (["form": "inf"], ["en:tense:PRS"], "base verb")
        }
        return ([:], [], "")
    }
}
