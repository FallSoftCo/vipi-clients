import Foundation

public enum InputScript: String, Sendable, Equatable {
    case native
    case romanized
}

public enum RomanizedTier: String, Sendable, Equatable {
    case tier1Indic
    case tier1Slavic
    case tier1Greek
    case vetoOnly
}

public struct RomanizedAssessment: Sendable, Equatable {
    public let language: String
    public let tier: RomanizedTier
    public let rawTag: String
    public let score: Double
    public let fromExplicitTag: Bool

    public init(language: String, tier: RomanizedTier, rawTag: String, score: Double, fromExplicitTag: Bool) {
        self.language = language
        self.tier = tier
        self.rawTag = rawTag
        self.score = score
        self.fromExplicitTag = fromExplicitTag
    }
}

/// Pure offline `-Latn` script shield shared across Vipi, VipiNotificationService, and tests.
///
/// Prevents Romanized text (`hi-Latn`, `ru-Latn`, `ar-Latn`, etc.) from having its `-Latn` subtag
/// silently stripped or being misrouted as Indonesian (`id`) or English (`en`).
public enum RomanizedScriptShield {
    public static let tier1IndicLanguages: Set<String> = ["hi", "ur", "bn", "mr", "gu", "ta", "te", "kn"]
    public static let tier1SlavicLanguages: Set<String> = ["ru", "uk", "bg", "mk"]
    public static let tier1GreekLanguages: Set<String> = ["el"]
    public static let vetoOnlyLanguages: Set<String> = ["ar", "fa", "ja", "zh", "ko", "he", "th"]

    public static func canonicalBase(_ tag: String) -> String {
        let primary =
            tag.trimmingCharacters(in: .whitespacesAndNewlines)
            .split(whereSeparator: { $0 == "-" || $0 == "_" })
            .first
            .map { String($0).lowercased() } ?? tag.lowercased()
        switch primary {
        case "cmn": return "zh"
        case "nb": return "no"
        case "fil": return "tl"
        case "iw": return "he"
        case "in": return "id"
        default: return primary
        }
    }

    public static func tier(for language: String) -> RomanizedTier? {
        let code = canonicalBase(language)
        if tier1IndicLanguages.contains(code) { return .tier1Indic }
        if tier1SlavicLanguages.contains(code) { return .tier1Slavic }
        if tier1GreekLanguages.contains(code) { return .tier1Greek }
        if vetoOnlyLanguages.contains(code) { return .vetoOnly }
        return nil
    }

    /// Returns the base language code if `rawTag` explicitly carries a `-Latn` script subtag
    /// for a non-Latin language (e.g. `hi-Latn` -> `hi`, `ru-Latn` -> `ru`).
    public static func parseExplicitLatnBase(_ rawTag: String) -> String? {
        let parts = rawTag.trimmingCharacters(in: .whitespacesAndNewlines)
            .split(whereSeparator: { $0 == "-" || $0 == "_" })
            .map(String.init)
        guard parts.count >= 2 else { return nil }
        guard parts.dropFirst().contains(where: { $0.caseInsensitiveCompare("latn") == .orderedSame }) else {
            return nil
        }
        let base = canonicalBase(parts[0])
        return tier(for: base) != nil ? base : nil
    }

    /// Returns true when Arabic-script text contains sufficient harakat short-vowel diacritics
    /// to support an honest phonetic reading without consonant soup.
    public static func isArabicVocalized(_ text: String) -> Bool {
        var arabicLetters = 0
        var harakat = 0
        var arabicWords = 0
        var inArabicWord = false
        for scalar in text.unicodeScalars {
            let v = scalar.value
            let isArabicLetter =
                (0x0621...0x064A).contains(v) || (0x0671...0x06D3).contains(v)
                || (0x06FA...0x06FC).contains(v)
            let isHarakat = (0x064B...0x0652).contains(v) || v == 0x0670
            if isArabicLetter {
                arabicLetters += 1
                if !inArabicWord {
                    arabicWords += 1
                    inArabicWord = true
                }
            } else if isHarakat {
                harakat += 1
            } else if !CharacterSet.letters.contains(scalar) && !CharacterSet.nonBaseCharacters.contains(scalar) {
                inArabicWord = false
            }
        }
        if arabicLetters == 0 { return true }
        if harakat == 0 { return false }
        return arabicWords >= 3 ? (harakat * 2 >= arabicWords) : true
    }

    private static func containsNonLatinLetters(_ text: String) -> Bool {
        for scalar in text.unicodeScalars where CharacterSet.letters.contains(scalar) {
            let v = scalar.value
            let isLatin =
                (0x0041...0x024F).contains(v) || (0x1E00...0x1EFF).contains(v)
                || (0x2C60...0x2C7F).contains(v) || (0xA720...0xA7FF).contains(v)
            if !isLatin { return true }
        }
        return false
    }

    private static func containsAnyLetter(_ text: String) -> Bool {
        text.unicodeScalars.contains(where: CharacterSet.letters.contains)
    }

    private static let indonesianAnchors: Set<String> = [
        "saya", "aku", "kamu", "anda", "tidak", "bukan", "yang", "dengan", "untuk", "dari",
        "sudah", "belum", "akan", "bisa", "harus", "mau", "ingin", "terima", "kasih", "selamat",
        "pagi", "siang", "malam", "kabar", "bagaimana", "kenapa", "dimana", "kapan", "siapa",
        "sangat", "sekali", "banyak", "sedikit", "rumah", "makan", "minum", "jalan", "hari",
        "ini", "itu", "mereka", "kami", "kita", "adalah", "juga", "tapi", "tetapi", "karena",
        "kalau", "jika", "atau", "lagi", "nasi", "goreng", "terimakasih"
    ]

    private static let latinLanguageAnchors: Set<String> = [
        "the", "and", "that", "with", "this", "from", "have", "they", "would", "there", "their",
        "what", "about", "which", "when", "could", "should", "please", "because", "tomorrow",
        "yesterday", "morning", "evening", "hola", "gracias", "como", "estas", "estoy", "donde",
        "cuando", "porque", "buenos", "dias", "tardes", "noches", "amigo", "amiga", "quiero",
        "puedo", "tengo", "mañana", "manana", "bonjour", "bonsoir", "merci", "beaucoup", "comment",
        "allez", "vous", "nous", "avec", "pour", "dans", "demain", "aujourdhui", "hallo", "danke",
        "bitte", "guten", "morgen", "abend", "nicht", "aber", "oder", "heute", "habari", "asante",
        "karibu", "asubuhi", "jioni", "usiku", "ndiyo", "hapana", "tafadhali", "nzuri", "sana",
        "kesho", "sasa"
    ]

    private static let strongMarkers: [String: Set<String>] = [
        "hi": [
            "aap", "aapka", "aapki", "aapko", "aana", "jaana", "karna", "karta", "karti", "karo",
            "karke", "kya", "kyun", "kyu", "kyunki", "kyuki", "kaise", "kaisi", "kahan", "kaha",
            "kaun", "kuch", "kal", "aaj", "abhi", "haan", "nahi", "nahin", "bhai", "yaar", "dost",
            "ghar", "bahut", "bohot", "theek", "thik", "accha", "achha", "acha", "hai", "hain",
            "hoon", "hun", "hoga", "hogi", "gaya", "gayi", "gaye", "raha", "rahi", "rahe", "milte",
            "milna", "bharosa", "namaste", "dhanyavaad", "dhanyawad", "tumhe", "tumhara", "mera",
            "meri", "mere", "mujhe", "mujhko", "humara", "woh", "yeh", "mein", "lekin", "phir",
            "bilkul", "zaroor", "shayad", "haal", "chalo", "baat", "samajh", "pata", "suno",
            "dekho", "bolo"
        ],
        "ur": [
            "salam", "salaam", "assalam", "walaikum", "shukriya", "khuda", "hafiz", "inshallah",
            "mashallah", "janab", "meherbani", "zindagi", "mohabbat", "khush", "waqt", "subah",
            "shaam", "aap", "kaise", "hain", "hoon", "nahi", "nahin", "theek", "kya", "kal", "aana"
        ],
        "bn": [
            "namaskar", "nomoshkar", "tumi", "ami", "apni", "kemon", "acho", "achis", "achen",
            "bhalo", "valo", "achi", "dhonnobad", "kothay", "keno", "korcho", "korchi", "khub",
            "shobai", "ashbe", "jabo", "khabo"
        ],
        "mr": [
            "namaskar", "kasa", "kashi", "aahes", "ahes", "aahe", "ahe", "aahet", "tumhi", "bara",
            "bari", "dhanyavad", "kuthay", "karto", "karte", "udya", "khup", "maja"
        ],
        "gu": [
            "namaste", "kem", "cho", "chho", "tame", "chhu", "majama", "aabhar", "saras", "shu",
            "kyare", "aavjo", "aaje", "kaale", "bahu"
        ],
        "ta": [
            "vanakkam", "neenga", "neengal", "naan", "eppadi", "epdi", "irukkinga", "irukireergal",
            "irukken", "nalla", "nandri", "enna", "enga", "eppo", "aama", "illai", "vaanga",
            "ponga", "romba", "machan"
        ],
        "te": [
            "namaskaram", "meeru", "nenu", "ela", "unnaru", "unnanu", "bagunnara", "bagunnanu",
            "dhanyavadalu", "enti", "ekkada", "eppudu", "avunu", "kaadu", "ledu", "randi",
            "vellandi", "chala", "manchi"
        ],
        "kn": [
            "namaskara", "neevu", "naanu", "hegiddira", "hegiddiri", "chennagiddene", "chennagide",
            "dhanyavada", "enu", "elli", "yavaga", "howdu", "banni", "hogi", "tumba"
        ],
        "ru": [
            "privet", "poka", "spasibo", "pozhaluysta", "pozhalusta", "zdravstvuy", "zdravstvuyte",
            "dobroe", "dobry", "dobryy", "utro", "vecher", "kak", "dela", "khorosho", "horosho",
            "plokho", "ploho", "zavtra", "segodnya", "vchera", "pridesh", "pridyosh", "poydem",
            "poydyom", "davay", "davai", "konechno", "ladno", "ponyatno", "izvini", "prostite",
            "mozhno", "nuzhno", "ochen", "bolshoe", "bolshoye", "chto", "gde", "kogda", "pochemu",
            "zachem", "tebya", "menya", "lyublyu", "skoro", "seychas", "seichas", "zhdu", "ty"
        ],
        "uk": [
            "pryvit", "dyakuyu", "diakuiu", "laska", "yak", "spravy", "dobre", "zavtra", "sohodni",
            "vchora", "shcho", "khto", "chomu", "duzhe", "harno", "vybach", "pobachymos"
        ],
        "bg": [
            "zdravei", "zdravey", "zdrasti", "blagodarya", "blagodaria", "molya", "molia", "dobre",
            "utre", "dnes", "vchera", "kakvo", "kade", "koga", "zashto", "mnogo", "hubavo",
            "izvinyavai", "shte", "6te", "4ao"
        ],
        "mk": [
            "zdravo", "fala", "blagodaram", "molam", "kako", "dobro", "utre", "denes", "vcera",
            "shto", "kade", "koga", "zoshto", "mnogu", "ubavo", "izvini"
        ],
        "el": [
            "kalimera", "kalispera", "kalinixta", "kalinychta", "geia", "efxaristo", "efcharisto",
            "euxaristo", "parakalo", "kaneis", "kanis", "kala", "avrio", "simera", "xthes",
            "chthes", "er8eis", "ertheis", "erthis", "8a", "tha", "8elo", "thelo", "nai", "oxi",
            "ochi", "einai", "pou", "pote", "giati", "poly", "orea", "oraia", "filos", "agapi",
            "sagapo", "mporo", "mporeis", "signomi", "sygnomi", "entaxei", "entaxi", "3ero", "3erw"
        ],
        "ar": [
            "mar7aba", "7abibi", "7elw", "3ala", "3andi", "3shan", "2ana", "2olt", "5alas", "9abah",
            "ta3al", "shukran", "shokran", "yalla", "habibi", "habibti", "kifak", "keefak",
            "ezayak", "marhaba", "ahlan", "sabah", "kheir", "khair", "bokra", "bukra", "wallah",
            "mashallah", "hamdullah", "mafi", "mushkila", "tamam", "kwayes", "tayeb"
        ],
        "fa": [
            "chetori", "khobi", "khoobi", "khobam", "mamnoon", "mamnun", "farda", "emrooz",
            "dirooz", "khodahafez", "khodafez", "chikar", "mikoni", "mikonam", "mikham", "bale",
            "kheili", "kheyli", "doostet", "daram", "azizam", "bebakhshid", "lotfan", "kojayi"
        ],
        "ja": [
            "konnichiwa", "konbanwa", "ohayou", "ohayo", "arigatou", "arigato", "sumimasen",
            "gomennasai", "sayonara", "ashita", "kyou", "kinou", "genki", "desu", "desuka", "masu",
            "masen", "shimasu", "onegai", "onegaishimasu", "daijoubu", "daijobu", "wakarimashita",
            "wakarimasen", "watashi", "anata", "kawaii", "oishii", "tanoshii", "yokatta",
            "ikimashou", "tabemashou", "jaane"
        ],
        "zh": [
            "nihao", "xiexie", "duibuqi", "meiguanxi", "zaijian", "mingtian", "jintian", "zuotian",
            "women", "nimen", "tamen", "shenme", "weishenme", "zenme", "nali", "keyi", "bukeyi",
            "xihuan", "zhidao", "buzhidao", "feichang", "meiyou", "youdian", "wo"
        ],
        "ko": [
            "annyeong", "annyeonghaseyo", "gamsahamnida", "kamsahamnida", "gomawo", "mianhae",
            "joesonghamnida", "jinaesseo", "naeil", "oneul", "eoje", "saranghae", "saranghaeyo",
            "gwaenchana", "algesseo", "eodi", "eonje", "aniyo", "jinjja", "daebak", "meogeosseo",
            "mannayo", "sipeo", "hwaiting"
        ],
        "he": [
            "shalom", "toda", "raba", "bevakashah", "bevakasha", "slicha", "boker", "erev", "layla",
            "tov", "mahar", "hayom", "etmol", "sababa", "beseder", "yofi", "nishma", "shlomcha",
            "shlomech", "lehitraot"
        ],
        "th": [
            "sawasdee", "sawadee", "khrap", "krap", "krub", "khob", "khun", "khop", "sabai",
            "sabay", "aroi", "aroy", "phrung", "khao", "thueng"
        ]
    ]

    private static let urExclusive: Set<String> = [
        "salam", "salaam", "assalam", "walaikum", "khuda", "hafiz", "inshallah", "mashallah",
        "meherbani", "waqt"
    ]

    private static let singleTokenUnambiguous: [String: String] = [
        "namaste": "hi", "dhanyavaad": "hi", "dhanyawad": "hi", "namaskar": "mr",
        "nomoshkar": "bn", "dhonnobad": "bn", "vanakkam": "ta", "namaskaram": "te",
        "namaskara": "kn", "privet": "ru", "spasibo": "ru", "pozhaluysta": "ru",
        "zdravstvuyte": "ru", "pryvit": "uk", "dyakuyu": "uk", "zdravei": "bg",
        "blagodarya": "bg", "kalimera": "el", "kalispera": "el", "efxaristo": "el",
        "efcharisto": "el", "mar7aba": "ar", "7abibi": "ar", "shukran": "ar",
        "konnichiwa": "ja", "arigatou": "ja", "sumimasen": "ja", "annyeonghaseyo": "ko",
        "gamsahamnida": "ko", "sawasdee": "th", "shalom": "he"
    ]

    private static let protectedCodeUrlRegex = try! NSRegularExpression(
        pattern: #"(?s)```(?:[^`]|`(?!``))*```|`[^`\r\n]*`|(?i:https?://|www\.)\S+"#
    )
    private static let protectedEmailRegex = try! NSRegularExpression(
        pattern: #"(?<![\p{L}\p{N}_.+%-])[\p{L}\p{N}_.+%-]+@[\p{L}\p{N}_.-]+\.[\p{L}]{2,}"#
    )
    private static let protectedMentionRegex = try! NSRegularExpression(
        pattern: #"[@#][\p{L}\p{N}_]+"#
    )
    private static let wordRegex = try! NSRegularExpression(pattern: #"[A-Za-z0-9']+"#)
    private static let greeklishDigitRegex = try! NSRegularExpression(
        pattern: #"^(?:8a|8elo|er8eis|3er[ow]|4axno|[a-z]+8[a-z]+)$"#)
    private static let arabiziDigitRegex = try! NSRegularExpression(
        pattern: #"^[a-z]*[235789][a-z]+[a-z0-9]*$|^[a-z]+[235789][a-z]*$"#)

    private static func matches(_ regex: NSRegularExpression, _ value: String) -> Bool {
        let range = NSRange(location: 0, length: value.utf16.count)
        return regex.firstMatch(in: value, range: range) != nil
    }

    private static func stripProtectedTokens(from text: String) -> String {
        var stripped = text
        if stripped.contains("`") || stripped.contains("://")
            || stripped.range(of: "www.", options: .caseInsensitive) != nil
        {
            stripped = protectedCodeUrlRegex.stringByReplacingMatches(
                in: stripped, range: NSRange(location: 0, length: (stripped as NSString).length), withTemplate: " ")
        }
        if stripped.contains("@") {
            stripped = protectedEmailRegex.stringByReplacingMatches(
                in: stripped, range: NSRange(location: 0, length: (stripped as NSString).length), withTemplate: " ")
        }
        if stripped.contains("@") || stripped.contains("#") {
            stripped = protectedMentionRegex.stringByReplacingMatches(
                in: stripped, range: NSRange(location: 0, length: (stripped as NSString).length), withTemplate: " ")
        }
        return stripped
    }

    public static func assess(
        _ text: String,
        rawHypotheses: [(String, Double)] = [],
        source: String? = nil,
        target: String? = nil
    ) -> RomanizedAssessment? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !containsNonLatinLetters(trimmed), containsAnyLetter(trimmed) else { return nil }

        let stripped = stripProtectedTokens(from: trimmed)
        let nsStripped = stripped as NSString
        let words: [String] = wordRegex.matches(
            in: stripped, range: NSRange(location: 0, length: nsStripped.length)
        ).compactMap { match in
            let token = nsStripped.substring(with: match.range).lowercased()
            return token.contains(where: { $0 >= "a" && $0 <= "z" }) ? token : nil
        }
        guard !words.isEmpty else { return nil }

        let indonesianHits = words.filter { indonesianAnchors.contains($0) }.count
        let latinAnchorHits = words.filter { latinLanguageAnchors.contains($0) }.count

        let latnHyps: [(String, String, Double)] = rawHypotheses.compactMap { tag, conf in
            guard let base = parseExplicitLatnBase(tag) else { return nil }
            return (base, tag, conf)
        }
        if let bestLatn = latnHyps.max(by: { $0.2 < $1.2 }), bestLatn.2 >= 0.35 {
            var nonLatnTop: Double = 0.0
            for (tag, score) in rawHypotheses where parseExplicitLatnBase(tag) == nil {
                let base = canonicalBase(tag)
                if base != "und" && base != "id" && base != "ms" {
                    nonLatnTop = max(nonLatnTop, score)
                }
            }
            let dominated = (nonLatnTop > bestLatn.2 + 0.20) && (latinAnchorHits >= 2 || indonesianHits >= 2)
            if !dominated {
                let resolved = resolveHiUrTie(bestLatn.0, words: words, source: source, target: target)
                if let tier = tier(for: resolved) {
                    return RomanizedAssessment(
                        language: resolved, tier: tier, rawTag: bestLatn.1, score: bestLatn.2, fromExplicitTag: true)
                }
            }
        }

        if indonesianHits >= 2 && indonesianHits * 2 >= words.count { return nil }
        if latinAnchorHits >= 2 && latinAnchorHits * 2 >= words.count { return nil }

        if words.contains(where: { matches(greeklishDigitRegex, $0) }) {
            return RomanizedAssessment(
                language: "el", tier: .tier1Greek, rawTag: "el-Latn", score: 0.92, fromExplicitTag: false)
        }
        if words.contains(where: { !matches(greeklishDigitRegex, $0) && matches(arabiziDigitRegex, $0) }) {
            return RomanizedAssessment(
                language: "ar", tier: .vetoOnly, rawTag: "ar-Latn", score: 0.92, fromExplicitTag: false)
        }

        if words.count == 1, let only = words.first, let mapped = singleTokenUnambiguous[only] {
            let resolved: String
            if only == "namaskar" && (source == "bn" || target == "bn") {
                resolved = "bn"
            } else if only == "namaste" && (source == "gu" || target == "gu") {
                resolved = "gu"
            } else {
                resolved = mapped
            }
            if let tier = tier(for: resolved) {
                return RomanizedAssessment(
                    language: resolved, tier: tier, rawTag: "\(resolved)-Latn", score: 0.85, fromExplicitTag: false)
            }
            return nil
        }

        var bestLang: String?
        var bestHits = 0
        var bestDistinct = 0
        var bestRatio = 0.0
        let distinctWords = Set(words)

        for (lang, markers) in strongMarkers.sorted(by: { $0.key < $1.key }) {
            let hits = words.filter { markers.contains($0) }.count
            let distinct = distinctWords.filter { markers.contains($0) }.count
            guard hits > 0 else { continue }
            let ratio = Double(hits) / Double(words.count)
            let met =
                (distinct >= 2 && hits >= 2 && ratio >= 0.28)
                || (words.count == 2 && hits == 2)
                || (distinct >= 2 && (lang == source || lang == target) && ratio >= 0.25)
            guard met else { continue }
            if hits > bestHits || (hits == bestHits && distinct > bestDistinct) {
                bestLang = lang
                bestHits = hits
                bestDistinct = distinct
                bestRatio = ratio
            }
        }

        guard let winner = bestLang else { return nil }
        guard latinAnchorHits < bestHits && indonesianHits < bestHits else { return nil }
        let resolved = resolveHiUrTie(winner, words: words, source: source, target: target)
        guard let tier = tier(for: resolved) else { return nil }
        let confidence = min(0.95, 0.55 + 0.40 * bestRatio)
        return RomanizedAssessment(
            language: resolved, tier: tier, rawTag: "\(resolved)-Latn", score: confidence, fromExplicitTag: false)
    }

    private static func resolveHiUrTie(_ candidate: String, words: [String], source: String?, target: String?) -> String
    {
        guard candidate == "hi" || candidate == "ur" else { return candidate }
        if words.contains(where: { urExclusive.contains($0) }) { return "ur" }
        if source == "ur" || target == "ur" { return "ur" }
        if candidate == "ur" && (source == "hi" || target == "hi") { return "hi" }
        return candidate
    }
}
