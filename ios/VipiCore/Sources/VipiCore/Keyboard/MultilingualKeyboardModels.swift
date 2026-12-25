import Foundation

public enum KeyboardMode: String, Sendable, Equatable, CaseIterable {
    case known = "known"
    case practiceNative = "practice_native"
    case practiceRomanized = "practice_romanized"

    public static func fromWire(_ raw: String) -> KeyboardMode? {
        let normalized = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return allCases.first { $0.rawValue == normalized }
    }
}

public enum KeyboardLayoutId: String, Sendable, Equatable, CaseIterable {
    case qwerty = "qwerty"
    case azerty = "azerty"
    case qwertz = "qwertz"

    public static func fromWire(_ raw: String) -> KeyboardLayoutId? {
        let normalized = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return allCases.first { $0.rawValue == normalized }
    }
}

public enum AutocorrectAction: String, Sendable, Equatable {
    case noChange = "NO_CHANGE"
    case autocorrect = "AUTOCORRECT"
    case diacriticRestoration = "DIACRITIC_RESTORATION"
}

public enum AutocorrectReason: String, Sendable, Equatable {
    case literalProtected = "LITERAL_PROTECTED"
    case userOverrideSuppressed = "USER_OVERRIDE_SUPPRESSED"
    case personalLexiconMatch = "PERSONAL_LEXICON_MATCH"
    case exactPrimaryWord = "EXACT_PRIMARY_WORD"
    case diacriticRestored = "DIACRITIC_RESTORED"
    case ambiguousDiacriticMinimalPair = "AMBIGUOUS_DIACRITIC_MINIMAL_PAIR"
    case foreignLexiconProtected = "FOREIGN_LEXICON_PROTECTED"
    case romanizedTargetProtected = "ROMANIZED_TARGET_PROTECTED"
    case slangProtected = "SLANG_PROTECTED"
    case spatialTypoCorrected = "SPATIAL_TYPO_CORRECTED"
    case ambiguousCrossLanguageTie = "AMBIGUOUS_CROSS_LANGUAGE_TIE"
    case noConfidentCandidate = "NO_CONFIDENT_CANDIDATE"
}

public struct AutocorrectContext: Sendable, Equatable {
    public let knownLanguage: String
    public let targetLanguage: String
    public let keyboardMode: KeyboardMode
    public let layout: KeyboardLayoutId
    public let precedingTokens: [String]
    public let suppressedWords: Set<String>
    public let personalLexicon: [String: Int]

    public init(
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode = .practiceNative,
        layout: KeyboardLayoutId = .qwerty,
        precedingTokens: [String] = [],
        suppressedWords: Set<String> = [],
        personalLexicon: [String: Int] = [:]
    ) {
        self.knownLanguage = knownLanguage
        self.targetLanguage = targetLanguage
        self.keyboardMode = keyboardMode
        self.layout = layout
        self.precedingTokens = precedingTokens
        self.suppressedWords = suppressedWords
        self.personalLexicon = personalLexicon
    }
}

public struct AutocorrectDecision: Sendable, Equatable {
    public let originalToken: String
    public let committedToken: String
    public let action: AutocorrectAction
    public let reason: AutocorrectReason
    public let effectiveLanguage: String
    public let suggestions: [String]
    public let winningScoreMp: Int?

    public init(
        originalToken: String,
        committedToken: String,
        action: AutocorrectAction,
        reason: AutocorrectReason,
        effectiveLanguage: String,
        suggestions: [String] = [],
        winningScoreMp: Int? = nil
    ) {
        self.originalToken = originalToken
        self.committedToken = committedToken
        self.action = action
        self.reason = reason
        self.effectiveLanguage = effectiveLanguage
        self.suggestions = suggestions
        self.winningScoreMp = winningScoreMp
    }
}

public enum KeyboardFieldSemanticType: String, Sendable, Equatable, CaseIterable {
    case chatComposer = "chat_composer"
    case meComposer = "me_composer"
    case searchOmnibar = "search_omnibar"
    case password = "password"
    case newPassword = "new_password"
    case oneTimeCode = "one_time_code"
    case emailAddress = "email_address"
    case url = "url"
    case username = "username"
    case authentication = "authentication"
    case creditCard = "credit_card"
    case phoneNumber = "phone_number"

    public static func fromWire(_ raw: String) -> KeyboardFieldSemanticType? {
        let normalized = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return allCases.first { $0.rawValue == normalized }
    }
}

public enum KeyboardRoute: String, Sendable, Equatable {
    case vipiBuiltinKeyboard = "VIPI_BUILTIN_KEYBOARD"
    case osSystemKeyboard = "OS_SYSTEM_KEYBOARD"
    case hardwarePassthrough = "HARDWARE_PASSTHROUGH"
}

public enum KeyboardFallbackReason: String, Sendable, Equatable {
    case none = "NONE"
    case secureEntry = "SECURE_ENTRY"
    case passwordField = "PASSWORD_FIELD"
    case otpAutofill = "OTP_AUTOFILL"
    case authAutofill = "AUTH_AUTOFILL"
    case emailField = "EMAIL_FIELD"
    case urlField = "URL_FIELD"
    case usernameField = "USERNAME_FIELD"
    case unsupportedScript = "UNSUPPORTED_SCRIPT"
    case hardwareKeyboard = "HARDWARE_KEYBOARD"
}

public struct KeyboardFieldContext: Sendable, Equatable {
    public let semanticType: KeyboardFieldSemanticType
    public let isSecureTextEntry: Bool
    public let hasSystemAutofillCredentialHint: Bool
    public let hasHardwareKeyboardAttached: Bool
    public let activeLanguage: String
    public let draftTextBeforeCursor: String

    public init(
        semanticType: KeyboardFieldSemanticType = .chatComposer,
        isSecureTextEntry: Bool = false,
        hasSystemAutofillCredentialHint: Bool = false,
        hasHardwareKeyboardAttached: Bool = false,
        activeLanguage: String = "en",
        draftTextBeforeCursor: String = ""
    ) {
        self.semanticType = semanticType
        self.isSecureTextEntry = isSecureTextEntry
        self.hasSystemAutofillCredentialHint = hasSystemAutofillCredentialHint
        self.hasHardwareKeyboardAttached = hasHardwareKeyboardAttached
        self.activeLanguage = activeLanguage
        self.draftTextBeforeCursor = draftTextBeforeCursor
    }
}

public struct KeyboardFallbackDecision: Sendable, Equatable {
    public let route: KeyboardRoute
    public let reason: KeyboardFallbackReason
    public let suppressAutocorrectForActiveToken: Bool

    public init(
        route: KeyboardRoute,
        reason: KeyboardFallbackReason,
        suppressAutocorrectForActiveToken: Bool
    ) {
        self.route = route
        self.reason = reason
        self.suppressAutocorrectForActiveToken = suppressAutocorrectForActiveToken
    }
}

/// Deterministic 2D key-center coordinates in integer quarter-key units (`1.0 key = 4 units`).
public enum KeyboardLayoutGeometry: Sendable {
    public struct KeyPoint: Sendable, Equatable {
        public let xQuarter: Int
        public let yQuarter: Int

        public init(xQuarter: Int, yQuarter: Int) {
            self.xQuarter = xQuarter
            self.yQuarter = yQuarter
        }
    }

    private static let qwertyCoords: [UInt32: KeyPoint] = buildCoords(
        row0: "qwertyuiop",
        row1: "asdfghjklñ",
        row2: "zxcvbnm"
    )

    private static let azertyCoords: [UInt32: KeyPoint] = buildCoords(
        row0: "azertyuiop",
        row1: "qsdfghjklm",
        row2: "wxcvbn"
    )

    private static let qwertzCoords: [UInt32: KeyPoint] = buildCoords(
        row0: "qwertzuiopü",
        row1: "asdfghjklöä",
        row2: "yxcvbnm"
    )

    private static func buildCoords(row0: String, row1: String, row2: String) -> [UInt32: KeyPoint] {
        var out: [UInt32: KeyPoint] = [:]
        for (idx, scalar) in row0.unicodeScalars.enumerated() {
            out[scalar.value] = KeyPoint(xQuarter: idx * 4, yQuarter: 0)
        }
        for (idx, scalar) in row1.unicodeScalars.enumerated() {
            out[scalar.value] = KeyPoint(xQuarter: idx * 4 + 1, yQuarter: 4)
        }
        for (idx, scalar) in row2.unicodeScalars.enumerated() {
            out[scalar.value] = KeyPoint(xQuarter: idx * 4 + 3, yQuarter: 8)
        }
        return out
    }

    public static func coordinates(for layout: KeyboardLayoutId) -> [UInt32: KeyPoint] {
        switch layout {
        case .qwerty: return qwertyCoords
        case .azerty: return azertyCoords
        case .qwertz: return qwertzCoords
        }
    }

    public static func squaredDistanceQuarterKeys(
        _ a: UnicodeScalar,
        _ b: UnicodeScalar,
        layout: KeyboardLayoutId
    ) -> Int? {
        let table = coordinates(for: layout)
        let foldedA = KeyboardTextNormalizer.foldAsciiBase(a)
        let foldedB = KeyboardTextNormalizer.foldAsciiBase(b)
        guard let pa = table[a.value] ?? table[foldedA.value],
            let pb = table[b.value] ?? table[foldedB.value]
        else {
            return nil
        }
        let dx = pa.xQuarter - pb.xQuarter
        let dy = pa.yQuarter - pb.yQuarter
        return dx * dx + dy * dy
    }

    public static func isDirectNeighbor(
        _ a: UnicodeScalar,
        _ b: UnicodeScalar,
        layout: KeyboardLayoutId
    ) -> Bool {
        guard let dSq = squaredDistanceQuarterKeys(a, b, layout: layout) else { return false }
        return dSq >= 1 && dSq <= 25
    }
}

/// Locale-invariant ASCII and Latin diacritic folding utilities shared across keyboard gates.
public enum KeyboardTextNormalizer: Sendable {
    private static let accentToBase: [UInt32: UnicodeScalar] = buildAccentMap()

    private static func buildAccentMap() -> [UInt32: UnicodeScalar] {
        let groups: [(UnicodeScalar, String)] = [
            ("a", "áàâäãåāăą"),
            ("e", "éèêëēĕėęě"),
            ("i", "íìîïīĭįı"),
            ("o", "óòôöõøōŏő"),
            ("u", "úùûüũūŭůűų"),
            ("y", "ýÿ"),
            ("n", "ñńņň"),
            ("c", "çćĉċč"),
            ("s", "śŝşš"),
            ("z", "źżž"),
            ("l", "ľļł")
        ]
        var map: [UInt32: UnicodeScalar] = [:]
        for (base, chars) in groups {
            for scalar in chars.unicodeScalars {
                map[scalar.value] = base
                for upper in String(scalar).uppercased().unicodeScalars {
                    map[upper.value] = base
                }
            }
        }
        return map
    }

    public static func canonicalLanguage(_ rawTag: String) -> String {
        let trimmed = rawTag.trimmingCharacters(in: .whitespacesAndNewlines)
        let primary =
            trimmed
            .split(whereSeparator: { $0 == "-" || $0 == "_" })
            .first
            .map { asciiLowercase(String($0)) } ?? asciiLowercase(trimmed)
        switch primary {
        case "cmn": return "zh"
        case "iw": return "he"
        case "in": return "id"
        case "nb": return "no"
        case "fil": return "tl"
        default: return primary
        }
    }

    public static func asciiLowercaseScalar(_ scalar: UnicodeScalar) -> UnicodeScalar {
        if scalar.value >= 0x41 && scalar.value <= 0x5A {
            return UnicodeScalar(scalar.value + 32) ?? scalar
        }
        let lowerStr = String(scalar).lowercased()
        if lowerStr.unicodeScalars.count == 1, let first = lowerStr.unicodeScalars.first {
            return first
        }
        return scalar
    }

    public static func asciiLowercase(_ text: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(text.unicodeScalars.count)
        for scalar in text.unicodeScalars {
            out.append(asciiLowercaseScalar(scalar))
        }
        return String(out)
    }

    public static func foldAsciiBase(_ scalar: UnicodeScalar) -> UnicodeScalar {
        let lower = asciiLowercaseScalar(scalar)
        return accentToBase[lower.value] ?? lower
    }

    public static func foldAsciiSkeleton(_ text: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(text.unicodeScalars.count)
        for scalar in text.unicodeScalars {
            out.append(foldAsciiBase(scalar))
        }
        return String(out)
    }

    public static func transferCasing(from sourceToken: String, to targetWord: String) -> String {
        let srcScalars = Array(sourceToken.unicodeScalars)
        let dstScalars = Array(targetWord.unicodeScalars)
        guard let firstSrc = srcScalars.first, let firstDst = dstScalars.first else {
            return targetWord
        }
        let firstIsUpper = CharacterSet.uppercaseLetters.contains(firstSrc)
        let restHasUpper = srcScalars.dropFirst().contains {
            CharacterSet.uppercaseLetters.contains($0)
        }
        if firstIsUpper && !restHasUpper {
            let upperFirst = String(firstDst).uppercased()
            var remainder = String.UnicodeScalarView()
            for scalar in dstScalars.dropFirst() {
                remainder.append(scalar)
            }
            return upperFirst + String(remainder)
        }
        return targetWord
    }
}

/// Strict context-gated OS keyboard fallback detector matching Android `:core` byte-for-byte.
public enum KeyboardFallbackPolicy: Sendable {
    public static let supportedBuiltinLanguages: Set<String> = [
        "en", "es", "fr", "de", "it", "pt", "sw", "ru", "el",
        "ar", "he", "ko", "zh", "ja", "hi", "th", "fa", "ur"
    ]

    private static let bareDomainTlds: Set<String> = [
        "com", "org", "net", "io", "co", "app", "dev", "edu", "gov", "me", "ai"
    ]

    private static let directSemanticFallbacks: [KeyboardFieldSemanticType: KeyboardFallbackReason] = [
        .password: .passwordField,
        .newPassword: .passwordField,
        .oneTimeCode: .otpAutofill,
        .authentication: .authAutofill,
        .creditCard: .authAutofill,
        .phoneNumber: .authAutofill,
        .emailAddress: .emailField,
        .url: .urlField,
        .username: .usernameField
    ]

    public static func evaluate(_ context: KeyboardFieldContext) -> KeyboardFallbackDecision {
        if context.isSecureTextEntry {
            return osFallback(.secureEntry)
        }
        if let reason = directSemanticFallbacks[context.semanticType] {
            return osFallback(reason)
        }
        if context.hasSystemAutofillCredentialHint {
            return osFallback(.authAutofill)
        }

        let activeToken = trailingNonWhitespaceToken(context.draftTextBeforeCursor)
        if context.semanticType == .searchOmnibar, let reason = omnibarTokenFallback(activeToken) {
            return osFallback(reason)
        }

        let lang = KeyboardTextNormalizer.canonicalLanguage(context.activeLanguage)
        if !supportedBuiltinLanguages.contains(lang) {
            return KeyboardFallbackDecision(
                route: .osSystemKeyboard,
                reason: .unsupportedScript,
                suppressAutocorrectForActiveToken: false
            )
        }

        let inlineProtected = isInlineProtectedLiteralToken(activeToken)
        if context.hasHardwareKeyboardAttached {
            return KeyboardFallbackDecision(
                route: .hardwarePassthrough,
                reason: .hardwareKeyboard,
                suppressAutocorrectForActiveToken: inlineProtected
            )
        }
        return KeyboardFallbackDecision(
            route: .vipiBuiltinKeyboard,
            reason: .none,
            suppressAutocorrectForActiveToken: inlineProtected
        )
    }

    private static func osFallback(_ reason: KeyboardFallbackReason) -> KeyboardFallbackDecision {
        KeyboardFallbackDecision(
            route: .osSystemKeyboard,
            reason: reason,
            suppressAutocorrectForActiveToken: true
        )
    }

    private static func omnibarTokenFallback(_ token: String) -> KeyboardFallbackReason? {
        guard !token.isEmpty else { return nil }
        if token.hasPrefix("@") { return .usernameField }
        if looksLikeUrlToken(token) { return .urlField }
        if looksLikeEmailToken(token) { return .emailField }
        return nil
    }

    public static func isInlineProtectedLiteralToken(_ token: String) -> Bool {
        guard !token.isEmpty else { return false }
        if token.hasPrefix("@") || token.hasPrefix("#") || token.hasPrefix("/") || token.hasPrefix("`") {
            return true
        }
        if looksLikeUrlToken(token) || looksLikeEmailToken(token) { return true }
        let scalars = Array(token.unicodeScalars)
        return scalars.count >= 3 && scalars.allSatisfy { $0.value >= 0x30 && $0.value <= 0x39 }
    }

    public static func looksLikeUrlToken(_ token: String) -> Bool {
        let lower = KeyboardTextNormalizer.asciiLowercase(token)
        if lower.hasPrefix("http://") || lower.hasPrefix("https://") || lower.hasPrefix("www.") {
            return true
        }
        if lower.contains("://") { return true }
        let hostPart =
            lower.split(separator: "/", omittingEmptySubsequences: false).first.map(String.init) ?? lower
        if hostPart.contains("@") { return false }
        guard let dotIdx = hostPart.lastIndex(of: "."),
            dotIdx > hostPart.startIndex
        else {
            return false
        }
        let afterDot = hostPart.index(after: dotIdx)
        guard afterDot < hostPart.endIndex else { return false }
        let tld = String(hostPart[afterDot...])
        return bareDomainTlds.contains(tld)
    }

    public static func looksLikeEmailToken(_ token: String) -> Bool {
        guard let firstAt = token.firstIndex(of: "@"),
            let lastAt = token.lastIndex(of: "@"),
            firstAt == lastAt
        else {
            return false
        }
        return firstAt > token.startIndex
    }

    private static func trailingNonWhitespaceToken(_ text: String) -> String {
        guard let lastChar = text.last, !lastChar.isWhitespace else { return "" }
        let parts = text.split(whereSeparator: { $0.isWhitespace })
        return parts.last.map(String.init) ?? ""
    }
}

/// Deterministic cross-platform Unicode backspace policy matching Android `:core` scalar-for-scalar.
public enum KeyboardBackspacePolicy: Sendable {
    private static let compatChoseong: [UnicodeScalar] = [
        "ㄱ", "ㄲ", "ㄴ", "ㄷ", "ㄸ", "ㄹ", "ㅁ", "ㅂ", "ㅃ",
        "ㅅ", "ㅆ", "ㅇ", "ㅈ", "ㅉ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"
    ]

    private static let compoundJongseongFirstPart: [UInt32: UInt32] = [
        3: 1, 5: 4, 6: 4, 9: 8, 10: 8, 11: 8, 12: 8, 13: 8, 14: 8, 15: 8, 18: 17
    ]

    public static func deleteBackward(_ text: String, isComposingHangulJamo: Bool = false) -> String {
        guard !text.isEmpty else { return "" }
        let scalars = Array(text.unicodeScalars)
        if scalars.count >= 2 && scalars[scalars.count - 2].value == 0x0D
            && scalars[scalars.count - 1].value == 0x0A
        {
            return scalarsToString(scalars, endExclusive: scalars.count - 2)
        }
        let last = scalars[scalars.count - 1]
        if isComposingHangulJamo && (0xAC00...0xD7A3).contains(last.value) {
            return stepBackHangulSyllable(scalars, syllableCp: last.value)
        }
        if isPeelableScriptCombiningMark(last) {
            return scalarsToString(scalars, endExclusive: scalars.count - 1)
        }
        if isRegionalIndicator(last.value) {
            var riCount = 0
            var idx = scalars.count - 1
            while idx >= 0 && isRegionalIndicator(scalars[idx].value) {
                riCount += 1
                idx -= 1
            }
            let drop = (riCount % 2 == 0) ? 2 : 1
            return scalarsToString(scalars, endExclusive: scalars.count - drop)
        }
        let cutIndex = consumeExtendedClusterStart(scalars)
        return scalarsToString(scalars, endExclusive: cutIndex)
    }

    private static func stepBackHangulSyllable(_ scalars: [UnicodeScalar], syllableCp: UInt32) -> String {
        let prefix = scalarsToString(scalars, endExclusive: scalars.count - 1)
        let offset = syllableCp - 0xAC00
        let jong = offset % 28
        if jong > 0 {
            let reducedJong = compoundJongseongFirstPart[jong] ?? 0
            let nextVal = syllableCp - jong + reducedJong
            if let nextScalar = UnicodeScalar(nextVal) {
                return prefix + String(nextScalar)
            }
        }
        let cho = Int(offset / 588)
        return prefix + String(compatChoseong[cho])
    }

    private static func consumeExtendedClusterStart(_ scalars: [UnicodeScalar]) -> Int {
        var idx = scalars.count - 1
        idx = consumeClusterModifiersAndBase(scalars, startIdx: idx)
        while idx > 0 && scalars[idx - 1].value == 0x200D {
            idx -= 2
            if idx < 0 { return 0 }
            idx = consumeClusterModifiersAndBase(scalars, startIdx: idx)
        }
        return idx
    }

    private static func consumeClusterModifiersAndBase(
        _ scalars: [UnicodeScalar],
        startIdx: Int
    ) -> Int {
        var idx = startIdx
        while idx > 0 && isClusterTrailingModifier(scalars[idx].value) {
            idx -= 1
        }
        return idx
    }

    private static func isPeelableScriptCombiningMark(_ scalar: UnicodeScalar) -> Bool {
        let v = scalar.value
        let isArabicOrHebrewOrThai =
            (0x064B...0x065F).contains(v) || v == 0x0670 || (0x06D6...0x06ED).contains(v)
            || (0x0591...0x05BD).contains(v) || v == 0x05BF || (0x05C1...0x05C2).contains(v)
            || (0x05C4...0x05C5).contains(v) || v == 0x05C7
            || v == 0x0E31 || (0x0E34...0x0E3A).contains(v) || (0x0E47...0x0E4E).contains(v)
        if isArabicOrHebrewOrThai { return true }
        guard (0x0900...0x0D7F).contains(v) else { return false }
        let cat = scalar.properties.generalCategory
        return cat == .nonspacingMark || cat == .spacingMark
    }

    private static func isRegionalIndicator(_ v: UInt32) -> Bool {
        (0x1F1E6...0x1F1FF).contains(v)
    }

    private static func isClusterTrailingModifier(_ v: UInt32) -> Bool {
        (0x0300...0x036F).contains(v) || (0x1AB0...0x1AFF).contains(v)
            || (0x1DC0...0x1DFF).contains(v) || (0x20D0...0x20FF).contains(v)
            || (0xFE00...0xFE0F).contains(v) || (0xFE20...0xFE2F).contains(v)
            || (0x1F3FB...0x1F3FF).contains(v) || (0xE0020...0xE007F).contains(v)
            || (0xE0100...0xE01EF).contains(v)
    }

    private static func scalarsToString(_ scalars: [UnicodeScalar], endExclusive: Int) -> String {
        guard endExclusive > 0 else { return "" }
        var out = String.UnicodeScalarView()
        out.reserveCapacity(endExclusive)
        for idx in 0..<endExclusive {
            out.append(scalars[idx])
        }
        return String(out)
    }
}
