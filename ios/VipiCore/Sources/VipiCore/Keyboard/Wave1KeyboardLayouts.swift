import Foundation

public enum Wave1KeyRole: String, Sendable, Equatable {
    case char
    case shift
    case backspace
    case layerNumbers
    case layerLetters
    case layerSymbols
    case layerEmoji
    case languageToggle
    case space
    case punctuation
    case dictate
    case `return`
}

public enum Wave1KeyboardLayer: String, Sendable, Equatable {
    case letters
    case numbers
    case symbols
    case emoji
}

public enum Wave1ShiftState: String, Sendable, Equatable {
    case lower
    case shiftedOnce
    case capsLock

    public var isUppercaseActive: Bool {
        self != .lower
    }
}

public struct Wave1KeySpec: Sendable, Equatable, Identifiable {
    public let id: String
    public let role: Wave1KeyRole
    public let primary: String
    public let shifted: String
    public let phoneticHint: String?
    public let longPressVariants: [String]
    public let widthTenths: Int

    public init(
        id: String,
        role: Wave1KeyRole,
        primary: String,
        shifted: String? = nil,
        phoneticHint: String? = nil,
        longPressVariants: [String] = [],
        widthTenths: Int = 10
    ) {
        self.id = id
        self.role = role
        self.primary = primary
        self.shifted = shifted ?? primary
        self.phoneticHint = phoneticHint
        self.longPressVariants = longPressVariants
        self.widthTenths = widthTenths
    }

    public func activeLabel(shiftState: Wave1ShiftState) -> String {
        (role == .char && shiftState.isUppercaseActive) ? shifted : primary
    }
}

public struct Wave1LayoutSpec: Sendable, Equatable {
    public let languageCode: String
    public let nativeDisplayName: String
    public let shortPillCode: String
    public let layoutId: KeyboardLayoutId
    public let isRtl: Bool
    public let isNonLatinScript: Bool
    public let phoneticHintsDefaultOn: Bool
    public let usesHangulJamoAutomaton: Bool
    public let spacebarLabel: String
    public let returnLabel: String
    public let primaryPunctuation: String
    public let secondaryPunctuationVariants: [String]
    public let letterRows: [[Wave1KeySpec]]
    public let transliterationSuggestions: [String: [String]]
    public let prefixSuggestions: [String]
}

public enum Wave1KeyboardLayouts: Sendable {
    public static let schemaVersion: Int = 1

    public static let wave1LanguageCodes: [String] = [
        "en", "es", "fr", "de", "it", "pt", "sw", "ru", "el", "ar", "he", "ko"
    ]

    private static let wave1Set: Set<String> = Set(wave1LanguageCodes)

    public static let curatedEmojiRows: [[String]] = [
        ["😊", "😂", "🥰", "🙌", "👍", "🙏", "❤️", "🎉"],
        ["☕", "🍵", "🥐", "🍜", "🌿", "☀️", "🌙", "🎵"],
        ["👋", "🤝", "🫶", "😌", "🤔", "😅", "🥳", "💬"]
    ]

    private static let specsByCode: [String: Wave1LayoutSpec] = {
        let all = [
            buildEnglishSpec(),
            buildSpanishSpec(),
            buildFrenchSpec(),
            buildGermanSpec(),
            buildItalianSpec(),
            buildPortugueseSpec(),
            buildSwahiliSpec(),
            buildRussianSpec(),
            buildGreekSpec(),
            buildArabicSpec(),
            buildHebrewSpec(),
            buildKoreanSpec()
        ]
        var dict: [String: Wave1LayoutSpec] = [:]
        for item in all {
            dict[item.languageCode] = item
        }
        return dict
    }()

    public static func isWave1Supported(_ rawLanguage: String) -> Bool {
        wave1Set.contains(KeyboardTextNormalizer.canonicalLanguage(rawLanguage))
    }

    public static func spec(for rawLanguage: String) -> Wave1LayoutSpec {
        let canonical = KeyboardTextNormalizer.canonicalLanguage(rawLanguage)
        return specsByCode[canonical] ?? specsByCode["en"]!
    }

    public static func allWave1Specs() -> [Wave1LayoutSpec] {
        wave1LanguageCodes.compactMap { specsByCode[$0] }
    }

    public static func effectivePhoneticHintsEnabled(
        spec: Wave1LayoutSpec,
        userOverride: Bool?
    ) -> Bool {
        userOverride ?? spec.phoneticHintsDefaultOn
    }

    public static func rows(
        for spec: Wave1LayoutSpec,
        layer: Wave1KeyboardLayer
    ) -> [[Wave1KeySpec]] {
        switch layer {
        case .letters: return buildFullLetterDeck(spec)
        case .numbers: return buildNumbersDeck(spec)
        case .symbols: return buildSymbolsDeck(spec)
        case .emoji: return buildEmojiDeck(spec)
        }
    }

    private static func buildFullLetterDeck(_ spec: Wave1LayoutSpec) -> [[Wave1KeySpec]] {
        let r0 = spec.letterRows[0]
        let r1 = spec.letterRows[1]
        let shiftKey = Wave1KeySpec(
            id: "key_shift",
            role: .shift,
            primary: "⇧",
            shifted: "⇧",
            widthTenths: 14
        )
        let bkspKey = Wave1KeySpec(
            id: "key_backspace",
            role: .backspace,
            primary: "⌫",
            shifted: "⌫",
            widthTenths: 14
        )
        var r2: [Wave1KeySpec] = [shiftKey]
        r2.append(contentsOf: spec.letterRows[2])
        r2.append(bkspKey)
        return [r0, r1, r2, buildBottomRow(spec, layer: .letters)]
    }

    private static func buildNumbersDeck(_ spec: Wave1LayoutSpec) -> [[Wave1KeySpec]] {
        let r0 = "1234567890".map { charKey(String($0)) }
        let r1 = ["-", "/", ":", ";", "(", ")", "$", "&", "@", "\""].map { charKey($0) }
        let symToggle = Wave1KeySpec(
            id: "key_symbols",
            role: .layerSymbols,
            primary: "#+=",
            widthTenths: 15
        )
        let bksp = Wave1KeySpec(id: "key_backspace", role: .backspace, primary: "⌫", widthTenths: 15)
        let punc =
            spec.languageCode == "ar"
            ? [".", "،", "؟", "!", "'"]
            : [".", ",", "?", "!", "'"]
        var r2: [Wave1KeySpec] = [symToggle]
        for token in punc {
            r2.append(charKey(token, widthTenths: 14))
        }
        r2.append(bksp)
        return [r0, r1, r2, buildBottomRow(spec, layer: .numbers)]
    }

    private static func buildSymbolsDeck(_ spec: Wave1LayoutSpec) -> [[Wave1KeySpec]] {
        let r0 = ["[", "]", "{", "}", "#", "%", "^", "*", "+", "="].map { charKey($0) }
        let r1 = ["_", "\\", "|", "~", "<", ">", "€", "£", "¥", "•"].map { charKey($0) }
        let numToggle = Wave1KeySpec(
            id: "key_numbers",
            role: .layerNumbers,
            primary: "123",
            widthTenths: 15
        )
        let bksp = Wave1KeySpec(id: "key_backspace", role: .backspace, primary: "⌫", widthTenths: 15)
        var r2: [Wave1KeySpec] = [numToggle]
        for token in [".", ",", "?", "!", "'"] {
            r2.append(charKey(token, widthTenths: 14))
        }
        r2.append(bksp)
        return [r0, r1, r2, buildBottomRow(spec, layer: .symbols)]
    }

    private static func buildEmojiDeck(_ spec: Wave1LayoutSpec) -> [[Wave1KeySpec]] {
        let r0 = curatedEmojiRows[0].map { charKey($0, widthTenths: 12) }
        let r1 = curatedEmojiRows[1].map { charKey($0, widthTenths: 12) }
        var r2 = curatedEmojiRows[2].prefix(7).map { charKey($0, widthTenths: 12) }
        r2.append(Wave1KeySpec(id: "key_backspace", role: .backspace, primary: "⌫", widthTenths: 14))
        return [r0, r1, r2, buildBottomRow(spec, layer: .emoji)]
    }

    private static func buildBottomRow(
        _ spec: Wave1LayoutSpec,
        layer: Wave1KeyboardLayer
    ) -> [Wave1KeySpec] {
        let leading =
            layer == .letters
            ? Wave1KeySpec(id: "key_numbers", role: .layerNumbers, primary: "123", widthTenths: 13)
            : Wave1KeySpec(id: "key_letters", role: .layerLetters, primary: "ABC", widthTenths: 13)
        let emojiOrAbc =
            layer == .emoji
            ? Wave1KeySpec(id: "key_letters_alt", role: .layerLetters, primary: "ABC", widthTenths: 11)
            : Wave1KeySpec(id: "key_emoji", role: .layerEmoji, primary: "☺", widthTenths: 11)
        let langKey = Wave1KeySpec(
            id: "key_lang_toggle",
            role: .languageToggle,
            primary: spec.shortPillCode,
            widthTenths: 12
        )
        let spaceKey = Wave1KeySpec(
            id: "key_space",
            role: .space,
            primary: spec.spacebarLabel,
            widthTenths: 38
        )
        let punctKey = Wave1KeySpec(
            id: "key_punct",
            role: .punctuation,
            primary: spec.primaryPunctuation,
            longPressVariants: spec.secondaryPunctuationVariants,
            widthTenths: 10
        )
        let returnKey = Wave1KeySpec(
            id: "key_return",
            role: .return,
            primary: spec.returnLabel,
            widthTenths: 16
        )
        return [leading, emojiOrAbc, langKey, spaceKey, punctKey, returnKey]
    }

    private static func charKey(
        _ lower: String,
        _ upper: String? = nil,
        _ hint: String? = nil,
        _ variants: [String] = [],
        widthTenths: Int = 10
    ) -> Wave1KeySpec {
        Wave1KeySpec(
            id: "char_\(lower)",
            role: .char,
            primary: lower,
            shifted: upper ?? lower.uppercased(),
            phoneticHint: hint,
            longPressVariants: variants,
            widthTenths: widthTenths
        )
    }

    private static func latinRows(
        row0: String,
        row1: String,
        row2: String,
        accents: [Character: [String]]
    ) -> [[Wave1KeySpec]] {
        [row0, row1, row2].map { row in
            row.map { ch in
                let s = String(ch)
                return charKey(s, s.uppercased(), nil, accents[ch] ?? [])
            }
        }
    }

    private static func buildEnglishSpec() -> Wave1LayoutSpec {
        Wave1LayoutSpec(
            languageCode: "en",
            nativeDisplayName: "English",
            shortPillCode: "EN",
            layoutId: .qwerty,
            isRtl: false,
            isNonLatinScript: false,
            phoneticHintsDefaultOn: false,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "space",
            returnLabel: "return",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", "?", "!", "'", "-"],
            letterRows: latinRows(
                row0: "qwertyuiop",
                row1: "asdfghjkl",
                row2: "zxcvbnm",
                accents: [
                    "e": ["é", "è", "ê", "ë", "ē"],
                    "a": ["á", "à", "â", "ä", "ã", "å"],
                    "i": ["í", "ì", "î", "ï"],
                    "o": ["ó", "ò", "ô", "ö", "õ", "ø"],
                    "u": ["ú", "ù", "û", "ü"],
                    "c": ["ç"],
                    "n": ["ñ"],
                    "s": ["ß", "ś", "š"]
                ]
            ),
            transliterationSuggestions: [:],
            prefixSuggestions: ["hello", "morning", "thanks", "tomorrow", "coffee"]
        )
    }

    private static func buildSpanishSpec() -> Wave1LayoutSpec {
        Wave1LayoutSpec(
            languageCode: "es",
            nativeDisplayName: "Español",
            shortPillCode: "ES",
            layoutId: .qwerty,
            isRtl: false,
            isNonLatinScript: false,
            phoneticHintsDefaultOn: false,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "espacio",
            returnLabel: "intro",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", "¿", "?", "¡", "!"],
            letterRows: latinRows(
                row0: "qwertyuiop",
                row1: "asdfghjklñ",
                row2: "zxcvbnm",
                accents: [
                    "a": ["á", "à", "ä", "â", "ã"],
                    "e": ["é", "è", "ë", "ê"],
                    "i": ["í", "ï", "ì", "î"],
                    "o": ["ó", "ò", "ö", "ô", "õ"],
                    "u": ["ú", "ü", "ù", "û"],
                    "n": ["ñ", "ń"],
                    "c": ["ç"]
                ]
            ),
            transliterationSuggestions: [:],
            prefixSuggestions: ["hola", "mañana", "gracias", "café", "buenos"]
        )
    }

    private static func buildFrenchSpec() -> Wave1LayoutSpec {
        Wave1LayoutSpec(
            languageCode: "fr",
            nativeDisplayName: "Français",
            shortPillCode: "FR",
            layoutId: .azerty,
            isRtl: false,
            isNonLatinScript: false,
            phoneticHintsDefaultOn: false,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "espace",
            returnLabel: "retour",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", "'", "?", "!", "«", "»"],
            letterRows: latinRows(
                row0: "azertyuiop",
                row1: "qsdfghjklm",
                row2: "wxcvbn",
                accents: [
                    "e": ["é", "è", "ê", "ë", "œ"],
                    "a": ["à", "â", "æ", "á", "ä"],
                    "i": ["î", "ï", "í", "ì"],
                    "o": ["ô", "œ", "ó", "ò", "ö"],
                    "u": ["ù", "û", "ü", "ú"],
                    "c": ["ç"],
                    "y": ["ÿ"]
                ]
            ),
            transliterationSuggestions: [:],
            prefixSuggestions: ["bonjour", "merci", "demain", "café", "très"]
        )
    }

    private static func buildGermanSpec() -> Wave1LayoutSpec {
        Wave1LayoutSpec(
            languageCode: "de",
            nativeDisplayName: "Deutsch",
            shortPillCode: "DE",
            layoutId: .qwertz,
            isRtl: false,
            isNonLatinScript: false,
            phoneticHintsDefaultOn: false,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "Leerzeichen",
            returnLabel: "Eingabe",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", "?", "!", "-"],
            letterRows: latinRows(
                row0: "qwertzuiopü",
                row1: "asdfghjklöä",
                row2: "yxcvbnm",
                accents: [
                    "s": ["ß", "ś", "š"],
                    "a": ["ä", "á", "à", "â"],
                    "o": ["ö", "ó", "ò", "ô"],
                    "u": ["ü", "ú", "ù", "û"],
                    "e": ["é", "è", "ê", "ë"]
                ]
            ),
            transliterationSuggestions: [:],
            prefixSuggestions: ["hallo", "danke", "morgen", "schön", "natürlich"]
        )
    }

    private static func buildItalianSpec() -> Wave1LayoutSpec {
        Wave1LayoutSpec(
            languageCode: "it",
            nativeDisplayName: "Italiano",
            shortPillCode: "IT",
            layoutId: .qwerty,
            isRtl: false,
            isNonLatinScript: false,
            phoneticHintsDefaultOn: false,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "spazio",
            returnLabel: "invio",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", "'", "?", "!"],
            letterRows: latinRows(
                row0: "qwertyuiop",
                row1: "asdfghjkl",
                row2: "zxcvbnm",
                accents: [
                    "e": ["è", "é", "ê", "ë"],
                    "a": ["à", "á", "â", "ä"],
                    "i": ["ì", "í", "î", "ï"],
                    "o": ["ò", "ó", "ô", "ö"],
                    "u": ["ù", "ú", "û", "ü"]
                ]
            ),
            transliterationSuggestions: [:],
            prefixSuggestions: ["ciao", "grazie", "domani", "caffè", "buongiorno"]
        )
    }

    private static func buildPortugueseSpec() -> Wave1LayoutSpec {
        Wave1LayoutSpec(
            languageCode: "pt",
            nativeDisplayName: "Português",
            shortPillCode: "PT",
            layoutId: .qwerty,
            isRtl: false,
            isNonLatinScript: false,
            phoneticHintsDefaultOn: false,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "espaço",
            returnLabel: "retorno",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", "?", "!", "-"],
            letterRows: latinRows(
                row0: "qwertyuiop",
                row1: "asdfghjklç",
                row2: "zxcvbnm",
                accents: [
                    "a": ["ã", "á", "à", "â", "ä"],
                    "e": ["é", "ê", "è", "ë"],
                    "i": ["í", "ì", "î", "ï"],
                    "o": ["õ", "ó", "ô", "ò", "ö"],
                    "u": ["ú", "ü", "ù", "û"],
                    "c": ["ç"]
                ]
            ),
            transliterationSuggestions: [:],
            prefixSuggestions: ["olá", "obrigado", "amanhã", "café", "coração"]
        )
    }

    private static func buildSwahiliSpec() -> Wave1LayoutSpec {
        Wave1LayoutSpec(
            languageCode: "sw",
            nativeDisplayName: "Kiswahili",
            shortPillCode: "SW",
            layoutId: .qwerty,
            isRtl: false,
            isNonLatinScript: false,
            phoneticHintsDefaultOn: false,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "nafasi",
            returnLabel: "ingiza",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", "'", "?", "!"],
            letterRows: latinRows(
                row0: "qwertyuiop",
                row1: "asdfghjkl",
                row2: "zxcvbnm",
                accents: [
                    "n": ["ng'", "ñ"],
                    "a": ["á", "à"],
                    "e": ["é", "è"],
                    "i": ["í"],
                    "o": ["ó"],
                    "u": ["ú"]
                ]
            ),
            transliterationSuggestions: [:],
            prefixSuggestions: ["habari", "asante", "karibu", "kesho", "rafiki"]
        )
    }

    private static func buildRussianSpec() -> Wave1LayoutSpec {
        let r0 = [
            charKey("й", "Й", "y"),
            charKey("ц", "Ц", "ts"),
            charKey("у", "У", "u"),
            charKey("к", "К", "k"),
            charKey("е", "Е", "ye", ["ё"]),
            charKey("н", "Н", "n"),
            charKey("г", "Г", "g"),
            charKey("ш", "Ш", "sh"),
            charKey("щ", "Щ", "shch"),
            charKey("з", "З", "z"),
            charKey("х", "Х", "kh", ["ъ"])
        ]
        let r1 = [
            charKey("ф", "Ф", "f"),
            charKey("ы", "Ы", "y"),
            charKey("в", "В", "v"),
            charKey("а", "А", "a"),
            charKey("п", "П", "p"),
            charKey("р", "Р", "r"),
            charKey("о", "О", "o"),
            charKey("л", "Л", "l"),
            charKey("д", "Д", "d"),
            charKey("ж", "Ж", "zh"),
            charKey("э", "Э", "e")
        ]
        let r2 = [
            charKey("я", "Я", "ya"),
            charKey("ч", "Ч", "ch"),
            charKey("с", "С", "s"),
            charKey("м", "М", "m"),
            charKey("и", "И", "i"),
            charKey("т", "Т", "t"),
            charKey("ь", "Ь", "'", ["ъ"]),
            charKey("б", "Б", "b"),
            charKey("ю", "Ю", "yu")
        ]
        return Wave1LayoutSpec(
            languageCode: "ru",
            nativeDisplayName: "Русский",
            shortPillCode: "RU",
            layoutId: .qwerty,
            isRtl: false,
            isNonLatinScript: true,
            phoneticHintsDefaultOn: true,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "пробел",
            returnLabel: "ввод",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", "?", "!", "—"],
            letterRows: [r0, r1, r2],
            transliterationSuggestions: [
                "privet": ["привет", "приветик"],
                "spasibo": ["спасибо", "пожалуйста"],
                "khorosho": ["хорошо"],
                "zavtra": ["завтра"]
            ],
            prefixSuggestions: ["привет", "спасибо", "хорошо", "завтра", "сегодня"]
        )
    }

    private static func buildGreekSpec() -> Wave1LayoutSpec {
        let r0 = [
            charKey("ς", "Σ", "s", [";"]),
            charKey("ε", "Ε", "e", ["έ"]),
            charKey("ρ", "Ρ", "r"),
            charKey("τ", "Τ", "t"),
            charKey("υ", "Υ", "y", ["ύ", "ϋ", "ΰ"]),
            charKey("θ", "Θ", "th"),
            charKey("ι", "Ι", "i", ["ί", "ϊ", "ΐ"]),
            charKey("ο", "Ο", "o", ["ό"]),
            charKey("π", "Π", "p")
        ]
        let r1 = [
            charKey("α", "Α", "a", ["ά"]),
            charKey("σ", "Σ", "s"),
            charKey("δ", "Δ", "d"),
            charKey("φ", "Φ", "f"),
            charKey("γ", "Γ", "g"),
            charKey("η", "Η", "i", ["ή"]),
            charKey("ξ", "Ξ", "ks"),
            charKey("κ", "Κ", "k"),
            charKey("λ", "Λ", "l")
        ]
        let r2 = [
            charKey("ζ", "Ζ", "z"),
            charKey("χ", "Χ", "ch"),
            charKey("ψ", "Ψ", "ps"),
            charKey("ω", "Ω", "o", ["ώ"]),
            charKey("β", "Β", "v"),
            charKey("ν", "Ν", "n"),
            charKey("μ", "Μ", "m")
        ]
        return Wave1LayoutSpec(
            languageCode: "el",
            nativeDisplayName: "Ελληνικά",
            shortPillCode: "EL",
            layoutId: .qwerty,
            isRtl: false,
            isNonLatinScript: true,
            phoneticHintsDefaultOn: true,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "διάστημα",
            returnLabel: "εισαγωγή",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", ";", "!", "·"],
            letterRows: [r0, r1, r2],
            transliterationSuggestions: [
                "kalimera": ["καλημέρα"],
                "efxaristo": ["ευχαριστώ"],
                "parakalo": ["παρακαλώ"]
            ],
            prefixSuggestions: ["καλημέρα", "ευχαριστώ", "παρακαλώ", "αύριο", "ωραία"]
        )
    }

    private static func buildArabicSpec() -> Wave1LayoutSpec {
        let r0 = [
            charKey("ض", "َ", "d", ["َ"]),
            charKey("ص", "ً", "s", ["ً"]),
            charKey("ث", "ُ", "th", ["ُ"]),
            charKey("ق", "ٌ", "q", ["ٌ"]),
            charKey("ف", "ﻹ", "f", ["ڤ"]),
            charKey("غ", "إ", "gh"),
            charKey("ع", "‘", "'a"),
            charKey("ه", "÷", "h", ["ة"]),
            charKey("خ", "×", "kh"),
            charKey("ح", "؛", "h"),
            charKey("ج", "<", "j", ["چ"])
        ]
        let r1 = [
            charKey("ش", "ِ", "sh", ["ِ"]),
            charKey("س", "ٍ", "s", ["ٍ"]),
            charKey("ي", "]", "y", ["ئ", "ى"]),
            charKey("ب", "[", "b", ["پ"]),
            charKey("ل", "ﻷ", "l", ["لا", "لأ", "لإ", "لآ"]),
            charKey("ا", "أ", "a", ["أ", "إ", "آ", "ٱ"]),
            charKey("ت", "ـ", "t", ["ة"]),
            charKey("ن", "،", "n"),
            charKey("م", "/", "m"),
            charKey("ك", ":", "k"),
            charKey("ط", "\"", "t")
        ]
        let r2 = [
            charKey("ذ", "ّ", "dh", ["ّ"]),
            charKey("ء", "ْ", "'", ["ؤ", "ئ", "ْ"]),
            charKey("ر", "{", "r"),
            charKey("ى", "}", "a", ["ئ"]),
            charKey("ة", "’", "h/t"),
            charKey("و", ",", "w", ["ؤ"]),
            charKey("ز", ".", "z"),
            charKey("ظ", "؟", "z"),
            charKey("د", ">", "d")
        ]
        return Wave1LayoutSpec(
            languageCode: "ar",
            nativeDisplayName: "العربية",
            shortPillCode: "AR",
            layoutId: .qwerty,
            isRtl: true,
            isNonLatinScript: true,
            phoneticHintsDefaultOn: true,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "مسافة",
            returnLabel: "إدخال",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: ["،", "؟", "؛", "!"],
            letterRows: [r0, r1, r2],
            transliterationSuggestions: [
                "marhaba": ["مرحباً", "مرحبا"],
                "shukran": ["شكراً", "عفواً"],
                "habibi": ["حبيبي", "أهلاً"],
                "yalla": ["يلا"]
            ],
            prefixSuggestions: ["مرحباً", "شكراً", "أهلاً", "صباح الخير", "إن شاء الله"]
        )
    }

    private static func buildHebrewSpec() -> Wave1LayoutSpec {
        let r0 = [
            charKey("'", "'", "'", ["״", "׳"]),
            charKey("ק", "ק", "k"),
            charKey("ר", "ר", "r"),
            charKey("א", "א", "a/'", ["אַ", "אָ", "אֶ"]),
            charKey("ט", "ט", "t"),
            charKey("ו", "ו", "v/o", ["וּ", "וֹ"]),
            charKey("ן", "ן", "n"),
            charKey("ם", "ם", "m"),
            charKey("פ", "פ", "p/f")
        ]
        let r1 = [
            charKey("ש", "ש", "sh", ["שׁ", "שׂ"]),
            charKey("ד", "ד", "d"),
            charKey("ג", "ג", "g"),
            charKey("כ", "כ", "k/kh"),
            charKey("ע", "ע", "'a"),
            charKey("י", "י", "y/i"),
            charKey("ח", "ח", "ch"),
            charKey("ל", "ל", "l"),
            charKey("ך", "ך", "kh"),
            charKey("ף", "ף", "f")
        ]
        let r2 = [
            charKey("ז", "ז", "z"),
            charKey("ס", "ס", "s"),
            charKey("ב", "ב", "b/v"),
            charKey("ה", "ה", "h"),
            charKey("נ", "נ", "n"),
            charKey("מ", "מ", "m"),
            charKey("צ", "צ", "ts"),
            charKey("ת", "ת", "t"),
            charKey("ץ", "ץ", "ts")
        ]
        return Wave1LayoutSpec(
            languageCode: "he",
            nativeDisplayName: "עברית",
            shortPillCode: "HE",
            layoutId: .qwerty,
            isRtl: true,
            isNonLatinScript: true,
            phoneticHintsDefaultOn: true,
            usesHangulJamoAutomaton: false,
            spacebarLabel: "רווח",
            returnLabel: "אנטר",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", "?", "!", "״", "׳"],
            letterRows: [r0, r1, r2],
            transliterationSuggestions: [
                "shalom": ["שלום"],
                "toda": ["תודה"],
                "bevakasha": ["בבקשה"]
            ],
            prefixSuggestions: ["שלום", "תודה", "בבקשה", "בוקר טוב", "מחר"]
        )
    }

    private static func buildKoreanSpec() -> Wave1LayoutSpec {
        let r0 = [
            charKey("ㅂ", "ㅃ", "b/p", ["ㅃ"]),
            charKey("ㅈ", "ㅉ", "j", ["ㅉ"]),
            charKey("ㄷ", "ㄸ", "d/t", ["ㄸ"]),
            charKey("ㄱ", "ㄲ", "g/k", ["ㄲ"]),
            charKey("ㅅ", "ㅆ", "s", ["ㅆ"]),
            charKey("ㅛ", "ㅛ", "yo"),
            charKey("ㅕ", "ㅕ", "yeo"),
            charKey("ㅑ", "ㅑ", "ya"),
            charKey("ㅐ", "ㅒ", "ae", ["ㅒ"]),
            charKey("ㅔ", "ㅖ", "e", ["ㅖ"])
        ]
        let r1 = [
            charKey("ㅁ", "ㅁ", "m"),
            charKey("ㄴ", "ㄴ", "n"),
            charKey("ㅇ", "ㅇ", "ng/-"),
            charKey("ㄹ", "ㄹ", "r/l"),
            charKey("ㅎ", "ㅎ", "h"),
            charKey("ㅗ", "ㅗ", "o"),
            charKey("ㅓ", "ㅓ", "eo"),
            charKey("ㅏ", "ㅏ", "a"),
            charKey("ㅣ", "ㅣ", "i")
        ]
        let r2 = [
            charKey("ㅋ", "ㅋ", "k"),
            charKey("ㅌ", "ㅌ", "t"),
            charKey("ㅊ", "ㅊ", "ch"),
            charKey("ㅍ", "ㅍ", "p"),
            charKey("ㅠ", "ㅠ", "yu"),
            charKey("ㅜ", "ㅜ", "u"),
            charKey("ㅡ", "ㅡ", "eu")
        ]
        return Wave1LayoutSpec(
            languageCode: "ko",
            nativeDisplayName: "한국어",
            shortPillCode: "KO",
            layoutId: .qwerty,
            isRtl: false,
            isNonLatinScript: true,
            phoneticHintsDefaultOn: true,
            usesHangulJamoAutomaton: true,
            spacebarLabel: "간격",
            returnLabel: "입력",
            primaryPunctuation: ".",
            secondaryPunctuationVariants: [",", "?", "!", "~"],
            letterRows: [r0, r1, r2],
            transliterationSuggestions: [
                "annyeong": ["안녕하세요", "안녕"],
                "gamsahamnida": ["감사합니다", "고마워요"],
                "gwaenchana": ["괜찮아요"]
            ],
            prefixSuggestions: ["안녕하세요", "감사합니다", "좋아요", "내일 봐요", "괜찮아요"]
        )
    }
}
