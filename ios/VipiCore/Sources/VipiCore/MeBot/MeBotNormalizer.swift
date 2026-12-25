import Foundation

public struct NormalizedUtterance: Equatable, Sendable {
    public let rawText: String
    public let foldedText: String
    public let rawTokens: [String]
    public let canonicalTokens: [String]
    public let negatedTokens: Set<String>
    public let correctedTypos: [String: String]
    public let hashtags: [String]
    public let handles: [String]
}

public struct NarrativeCheckResult: Equatable, Sendable {
    public let forceJournalCapture: Bool
    public let reason: String
    public let cueChips: [MeBotCueChip]
}

/// Stage 1 Normalizer, Noisy-Channel Typo Corrector, Dual-Locale Lexicon, and Negation-Scope Binder.
///
/// Mirrors `MeBotNormalizer.kt` scalar-for-scalar with locale-independent Unicode folding and
/// integer QWERTY-weighted Damerau-Levenshtein costs.
public enum MeBotNormalizer: Sendable {
    private static let builtInShorthands: [String: String] = [
        "tmrw": "tomorrow",
        "tmr": "tomorrow",
        "wkdays": "weekdays",
        "wkdys": "weekdays",
        "wknds": "weekends",
        "snd": "sound",
        "chklist": "checklist",
        "chcklist": "checklist",
        "remidner": "reminder",
        "lang": "language",
        "mins": "minutes",
        "hrs": "hours"
    ]

    private static let politeFillers: Set<String> = [
        "hey", "hi", "please", "pls", "plz", "kindly"
    ]

    private static let negationTriggers: Set<String> = [
        "not", "no", "dont", "don't", "never", "stop", "off", "disable", "unmute"
    ]

    private static let canonicalOntologyTerms: [String] = [
        "account", "alias", "around", "backup", "bedtime", "checklist", "chime", "contact",
        "custom", "delete", "downtime", "etiquette", "export", "focus", "forever", "friday",
        "gestures", "grammar", "history", "hours", "invite", "japanese", "journal", "language",
        "lookup", "lunch", "meaning", "message", "morning", "night", "pause", "payment",
        "practice", "previews", "privacy", "profile", "quiet", "record", "remind", "reminder",
        "routine", "sandbox", "saved", "schedule", "shallow", "share", "sharing", "shortcuts",
        "silence", "silent", "sleep", "sound", "spanish", "switch", "taught", "timezone",
        "tomorrow", "tonight", "translate", "venmo", "voice", "weekdays", "weekends"
    ]

    private static let protectedNarrativeWords: Set<String> = [
        "blocked", "checked", "coffee", "couldnt", "deleted", "didnt", "dinner", "dreamed",
        "earlier", "exhausted", "feeling", "flight", "focused", "grateful", "lunchtime",
        "memories", "minutes", "muted", "nothing", "quietly", "quieter", "reminded", "river",
        "sleeping", "sleepy", "slept", "sounded", "sounds", "talking", "thinking", "thought",
        "tired", "walking", "watching", "weather", "wished", "wonder", "yesterday"
    ]

    private static let qwertyNeighbors: [Character: String] = [
        "a": "qwsz", "b": "vghn", "c": "xdfv", "d": "serfcx", "e": "wsdr", "f": "drtgvc",
        "g": "ftyhbv", "h": "gyujnb", "i": "ujko", "j": "huikmn", "k": "jiolm", "l": "kop",
        "m": "njk", "n": "bhjm", "o": "iklp", "p": "ol", "q": "wa", "r": "edft", "s": "awedxz",
        "t": "rfgy", "u": "yhji", "v": "cfgb", "w": "qase", "x": "zsdc", "y": "tghu", "z": "asx"
    ]

    private static let localeConceptLexicon: [String: [String: String]] = [
        "es": [
            "silencio": "quiet", "descanso": "downtime", "dormir": "sleep", "sonido": "sound",
            "tono": "chime", "lista": "checklist", "recordatorio": "reminder", "recordar": "remind",
            "manana": "tomorrow", "perfil": "profile", "idioma": "language",
            "practicar": "practice", "deshacer": "undo"
        ],
        "fr": [
            "silencieux": "quiet", "silence": "quiet", "repos": "downtime", "dormir": "sleep",
            "son": "sound", "liste": "checklist", "rappel": "reminder", "demain": "tomorrow",
            "profil": "profile", "langue": "language", "annuler": "undo"
        ],
        "de": [
            "ruhezeit": "downtime", "stumm": "mute", "schlafen": "sleep", "ton": "sound",
            "klang": "chime", "liste": "checklist", "erinnerung": "reminder", "morgen": "tomorrow",
            "profil": "profile", "sprache": "language", "ruckgangig": "undo"
        ],
        "pt": [
            "silencio": "quiet", "descanso": "downtime", "dormir": "sleep", "som": "sound",
            "lista": "checklist", "lembrete": "reminder", "amanha": "tomorrow", "perfil": "profile",
            "idioma": "language", "desfazer": "undo"
        ],
        "it": [
            "silenzio": "quiet", "pausa": "downtime", "suono": "sound", "elenco": "checklist",
            "promemoria": "reminder", "domani": "tomorrow", "profilo": "profile",
            "lingua": "language", "annulla": "undo"
        ],
        "ja": [
            "おやすみ": "downtime", "サイレント": "quiet", "ミュート": "mute", "マイサウンド": "sound",
            "サウンド": "sound", "チェックリスト": "checklist", "リマインダー": "reminder", "明日": "tomorrow",
            "プロフィール": "profile", "日本語": "japanese", "スペイン語": "spanish", "元に戻す": "undo"
        ],
        "ko": [
            "취침": "downtime", "무음": "quiet", "사운드": "sound", "소리": "sound",
            "체크리스트": "checklist", "알림": "reminder", "내일": "tomorrow", "프로필": "profile",
            "한국어": "korean", "취소": "undo"
        ],
        "zh": [
            "免打扰": "downtime", "静音": "quiet", "声音": "sound", "铃声": "chime",
            "清单": "checklist", "提醒": "reminder", "明天": "tomorrow", "资料": "profile",
            "中文": "chinese", "撤销": "undo"
        ],
        "ar": [
            "هدوء": "downtime", "صامت": "quiet", "كتم": "mute", "صوتي": "sound",
            "صوت": "sound", "قائمة": "checklist", "تذكير": "reminder", "غدا": "tomorrow",
            "ملفي": "profile", "تراجع": "undo"
        ],
        "sw": [
            "kimya": "quiet", "utulivu": "downtime", "sauti": "sound", "orodha": "checklist",
            "nikumbushe": "remind", "kesho": "tomorrow", "wasifu": "profile", "lugha": "language",
            "tendua": "undo"
        ]
    ]

    public static func foldText(_ text: String) -> String {
        guard !text.isEmpty else { return "" }
        var widthScalars = String.UnicodeScalarView()
        for scalar in text.unicodeScalars {
            let v = scalar.value
            if v >= 0xFF01 && v <= 0xFF5E, let half = UnicodeScalar(v - 0xFEE0) {
                widthScalars.append(half)
            } else if v == 0x3000 {
                widthScalars.append(" ")
            } else if v == 0x2018 || v == 0x2019 {
                widthScalars.append("'")
            } else if v == 0x2013 || v == 0x2014 {
                widthScalars.append("-")
            } else {
                widthScalars.append(scalar)
            }
        }
        let nfd = String(widthScalars).decomposedStringWithCanonicalMapping
        var stripped = String.UnicodeScalarView()
        for scalar in nfd.unicodeScalars {
            if isCombiningMarkToStrip(scalar.value) { continue }
            stripped.append(scalar)
        }
        let nfc = String(stripped).precomposedStringWithCanonicalMapping.lowercased()
        return collapseWhitespace(nfc)
    }

    private static func isCombiningMarkToStrip(_ cp: UInt32) -> Bool {
        (cp >= 0x0300 && cp <= 0x036F)
            || (cp >= 0x064B && cp <= 0x065F)
            || cp == 0x0670
            || (cp >= 0x0591 && cp <= 0x05C7)
    }

    private static func collapseWhitespace(_ input: String) -> String {
        let parts = input.split(whereSeparator: { $0.isWhitespace })
        return parts.joined(separator: " ")
    }

    public static func normalize(
        rawText: String,
        knownLanguage: String,
        targetLanguage: String,
        learnedTypos: [String: LearnedTypoEntry],
        contacts: [MeBotContact]
    ) -> NormalizedUtterance {
        let folded = foldText(rawText)
        let knownCanon = MeBotImmersionRenderer.canonicalLang(knownLanguage)
        let targetCanon = MeBotImmersionRenderer.canonicalLang(targetLanguage)
        let activeLocales = knownCanon == targetCanon ? [knownCanon] : [knownCanon, targetCanon]
        let segmented = injectNonSpaceLexiconBoundaries(folded: folded, locales: activeLocales)
        let rawTokens = splitTokens(segmented)

        var contactNames = Set<String>()
        for contact in contacts {
            let full = foldText(contact.displayName)
            let handle = foldText(contact.handle)
            if !full.isEmpty { contactNames.insert(full) }
            if !handle.isEmpty { contactNames.insert(handle) }
            for piece in full.split(separator: " ") where !piece.isEmpty {
                contactNames.insert(String(piece))
            }
        }

        var corrected: [String: String] = [:]
        var canonical: [String] = []
        for tok in rawTokens {
            if politeFillers.contains(tok) && rawTokens.count > 2 { continue }
            let mapped = resolveToken(
                token: tok,
                activeLocales: activeLocales,
                learnedTypos: learnedTypos,
                contactNames: contactNames,
                correctedOut: &corrected
            )
            canonical.append(mapped)
        }

        let negated = computeNegatedTokens(canonical)
        let hashtags = rawTokens.filter { $0.hasPrefix("#") && $0.count > 1 }
        let handles = rawTokens.filter { $0.hasPrefix("@") && $0.count > 1 }
        return NormalizedUtterance(
            rawText: rawText,
            foldedText: folded,
            rawTokens: rawTokens,
            canonicalTokens: canonical,
            negatedTokens: negated,
            correctedTypos: corrected,
            hashtags: hashtags,
            handles: handles
        )
    }

    private static func splitTokens(_ text: String) -> [String] {
        guard let regex = try? NSRegularExpression(pattern: #"[^\p{L}\p{N}_@#:'/-]+"#) else {
            return []
        }
        let nsRange = NSRange(text.startIndex..<text.endIndex, in: text)
        let spaced = regex.stringByReplacingMatches(in: text, range: nsRange, withTemplate: " ")
        let trimSet = CharacterSet(charactersIn: "'-/:")
        return spaced.split(separator: " ")
            .map { String($0).trimmingCharacters(in: trimSet) }
            .filter { !$0.isEmpty }
    }

    private static func computeNegatedTokens(_ canonical: [String]) -> Set<String> {
        let skipWords: Set<String> = ["my", "the", "a", "to", "for"]
        var negated = Set<String>()
        var negWindow = 0
        for tok in canonical {
            if negationTriggers.contains(tok) {
                negWindow = 2
                if tok == "unmute" { negated.insert("mute") }
                continue
            }
            if negWindow > 0 && !skipWords.contains(tok) {
                negated.insert(tok)
                negWindow -= 1
            }
        }
        return negated
    }

    private static func injectNonSpaceLexiconBoundaries(folded: String, locales: [String]) -> String {
        var working = folded
        for lang in locales where lang == "ja" || lang == "zh" || lang == "ko" {
            guard let lex = localeConceptLexicon[lang] else { continue }
            let sortedTerms = lex.keys.sorted { $0.count > $1.count }
            for term in sortedTerms where working.contains(term) {
                working = working.replacingOccurrences(of: term, with: " \(term) ")
            }
        }
        return collapseWhitespace(working)
    }

    private static func resolveToken(
        token: String,
        activeLocales: [String],
        learnedTypos: [String: LearnedTypoEntry],
        contactNames: Set<String>,
        correctedOut: inout [String: String]
    ) -> String {
        for lang in activeLocales {
            if let hit = localeConceptLexicon[lang]?[token] { return hit }
        }
        if let learned = learnedTypos[token], learned.explicit || learned.count >= 2 {
            correctedOut[token] = learned.canonical
            return learned.canonical
        }
        if let shorthand = builtInShorthands[token] {
            correctedOut[token] = shorthand
            return shorthand
        }
        if shouldSkipFuzzyTypo(token: token, contactNames: contactNames) {
            return token
        }
        let maxCost = token.count <= 6 ? 10 : 18
        var bestTerm: String?
        var bestCost = maxCost + 1
        for candidate in canonicalOntologyTerms {
            if abs(candidate.count - token.count) > 2 { continue }
            let cost = weightedDamerauLevenshtein(token, candidate, maxCost: maxCost)
            if cost < bestCost {
                bestCost = cost
                bestTerm = candidate
            }
        }
        if let bestTerm {
            correctedOut[token] = bestTerm
            return bestTerm
        }
        return token
    }

    private static func shouldSkipFuzzyTypo(token: String, contactNames: Set<String>) -> Bool {
        if token.count < 5 || token.hasPrefix("@") || token.hasPrefix("#") { return true }
        if protectedNarrativeWords.contains(token) || contactNames.contains(token) { return true }
        if canonicalOntologyTerms.contains(token) { return true }
        return !token.allSatisfy { $0 >= "a" && $0 <= "z" }
    }

    public static func weightedDamerauLevenshtein(_ a: String, _ b: String, maxCost: Int) -> Int {
        let aChars = Array(a)
        let bChars = Array(b)
        let n = aChars.count
        let m = bChars.count
        let inf = maxCost + 100
        var dp = Array(repeating: Array(repeating: inf, count: m + 1), count: n + 1)
        dp[0][0] = 0
        for i in 1...n { dp[i][0] = i * 10 }
        for j in 1...m { dp[0][j] = j * 10 }
        for i in 1...n {
            var rowMin = inf
            for j in 1...m {
                let subCost: Int
                if aChars[i - 1] == bChars[j - 1] {
                    subCost = 0
                } else if qwertyNeighbors[aChars[i - 1]]?.contains(bChars[j - 1]) == true {
                    subCost = 8
                } else {
                    subCost = 10
                }
                var best = min(
                    dp[i - 1][j] + 10,
                    dp[i][j - 1] + 10,
                    dp[i - 1][j - 1] + subCost
                )
                if i > 1 && j > 1 && aChars[i - 1] == bChars[j - 2] && aChars[i - 2] == bChars[j - 1] {
                    best = min(best, dp[i - 2][j - 2] + 8)
                }
                dp[i][j] = best
                if best < rowMin { rowMin = best }
            }
            if rowMin > maxCost { return inf }
        }
        return dp[n][m]
    }
}
