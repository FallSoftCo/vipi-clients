import Foundation

public struct HangulCompositionState: Sendable, Equatable {
    public let choseongIndex: Int?
    public let jungseongIndex: Int?
    public let jongseongIndex: Int

    public init(choseongIndex: Int? = nil, jungseongIndex: Int? = nil, jongseongIndex: Int = 0) {
        self.choseongIndex = choseongIndex
        self.jungseongIndex = jungseongIndex
        self.jongseongIndex = jongseongIndex
    }

    public var isComposing: Bool {
        choseongIndex != nil || jungseongIndex != nil
    }
}

/// Pure 2-Bulsik Korean Hangul jamo composition automaton matching Kotlin `:core` scalar-for-scalar.
public enum HangulJamoAutomaton: Sendable {
    private static let choseongTable: [UnicodeScalar] = [
        "ㄱ", "ㄲ", "ㄴ", "ㄷ", "ㄸ", "ㄹ", "ㅁ", "ㅂ", "ㅃ",
        "ㅅ", "ㅆ", "ㅇ", "ㅈ", "ㅉ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"
    ]

    private static let jungseongTable: [UnicodeScalar] = [
        "ㅏ", "ㅐ", "ㅑ", "ㅒ", "ㅓ", "ㅔ", "ㅕ", "ㅖ", "ㅗ", "ㅘ", "ㅙ",
        "ㅚ", "ㅛ", "ㅜ", "ㅝ", "ㅞ", "ㅟ", "ㅠ", "ㅡ", "ㅢ", "ㅣ"
    ]

    private static let jongseongTable: [UnicodeScalar] = [
        "\0", "ㄱ", "ㄲ", "ㄳ", "ㄴ", "ㄵ", "ㄶ", "ㄷ", "ㄹ", "ㄺ", "ㄻ",
        "ㄼ", "ㄽ", "ㄾ", "ㄿ", "ㅀ", "ㅁ", "ㅂ", "ㅄ", "ㅅ", "ㅆ", "ㅇ",
        "ㅈ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"
    ]

    private static let compoundVowels: [Int: Int] = [
        8 * 32 + 0: 9,
        8 * 32 + 1: 10,
        8 * 32 + 20: 11,
        13 * 32 + 4: 14,
        13 * 32 + 5: 15,
        13 * 32 + 20: 16,
        18 * 32 + 20: 19
    ]

    private static let compoundJongseong: [String: Int] = [
        "1:ㅅ": 3,
        "4:ㅈ": 5,
        "4:ㅎ": 6,
        "8:ㄱ": 9,
        "8:ㅁ": 10,
        "8:ㅂ": 11,
        "8:ㅅ": 12,
        "8:ㅌ": 13,
        "8:ㅍ": 14,
        "8:ㅎ": 15,
        "17:ㅅ": 18
    ]

    private static let jongseongSplitForVowel: [Int: (Int, UnicodeScalar)] = [
        1: (0, "ㄱ"), 2: (0, "ㄲ"), 3: (1, "ㅅ"), 4: (0, "ㄴ"), 5: (4, "ㅈ"),
        6: (4, "ㅎ"), 7: (0, "ㄷ"), 8: (0, "ㄹ"), 9: (8, "ㄱ"), 10: (8, "ㅁ"),
        11: (8, "ㅂ"), 12: (8, "ㅅ"), 13: (8, "ㅌ"), 14: (8, "ㅍ"), 15: (8, "ㅎ"),
        16: (0, "ㅁ"), 17: (0, "ㅂ"), 18: (17, "ㅅ"), 19: (0, "ㅅ"), 20: (0, "ㅆ"),
        21: (0, "ㅇ"), 22: (0, "ㅈ"), 23: (0, "ㅊ"), 24: (0, "ㅋ"), 25: (0, "ㅌ"),
        26: (0, "ㅍ"), 27: (0, "ㅎ")
    ]

    public static func isHangulJamo(_ token: String) -> Bool {
        let scalars = Array(token.unicodeScalars)
        guard scalars.count == 1, let first = scalars.first else { return false }
        return choseongIndex(of: first) != nil || jungseongIndex(of: first) != nil
    }

    public static func inputJamo(
        buffer: String,
        state: HangulCompositionState,
        jamo: UnicodeScalar
    ) -> (text: String, state: HangulCompositionState) {
        let choIdx = choseongIndex(of: jamo)
        let jungIdx = jungseongIndex(of: jamo)
        guard choIdx != nil || jungIdx != nil else {
            return (buffer + String(jamo), HangulCompositionState())
        }
        if !state.isComposing || buffer.isEmpty {
            let next =
                choIdx != nil
                ? HangulCompositionState(choseongIndex: choIdx)
                : HangulCompositionState(jungseongIndex: jungIdx)
            return (buffer + String(jamo), next)
        }
        if let cho = choIdx {
            return applyConsonant(buffer: buffer, state: state, jamo: jamo, choIdx: cho)
        }
        return applyVowel(buffer: buffer, state: state, jamo: jamo, jungIdx: jungIdx!)
    }

    private static func applyConsonant(
        buffer: String,
        state: HangulCompositionState,
        jamo: UnicodeScalar,
        choIdx: Int
    ) -> (String, HangulCompositionState) {
        let prefix = dropLastScalar(buffer)
        if let activeCho = state.choseongIndex, let activeJung = state.jungseongIndex {
            if state.jongseongIndex == 0, let jongIdx = jongseongIndex(of: jamo) {
                let composed = composeSyllable(cho: activeCho, jung: activeJung, jong: jongIdx)
                return (
                    prefix + composed,
                    HangulCompositionState(
                        choseongIndex: activeCho,
                        jungseongIndex: activeJung,
                        jongseongIndex: jongIdx
                    )
                )
            }
            if state.jongseongIndex > 0,
                let merged = compoundJongseong["\(state.jongseongIndex):\(String(jamo))"]
            {
                let composed = composeSyllable(cho: activeCho, jung: activeJung, jong: merged)
                return (
                    prefix + composed,
                    HangulCompositionState(
                        choseongIndex: activeCho,
                        jungseongIndex: activeJung,
                        jongseongIndex: merged
                    )
                )
            }
        }
        return (buffer + String(jamo), HangulCompositionState(choseongIndex: choIdx))
    }

    private static func applyVowel(
        buffer: String,
        state: HangulCompositionState,
        jamo: UnicodeScalar,
        jungIdx: Int
    ) -> (String, HangulCompositionState) {
        let prefix = dropLastScalar(buffer)
        if let activeCho = state.choseongIndex, state.jungseongIndex == nil {
            let composed = composeSyllable(cho: activeCho, jung: jungIdx, jong: 0)
            return (
                prefix + composed,
                HangulCompositionState(choseongIndex: activeCho, jungseongIndex: jungIdx)
            )
        }
        if state.choseongIndex == nil, let activeJung = state.jungseongIndex {
            if let merged = compoundVowels[activeJung * 32 + jungIdx] {
                return (
                    prefix + String(jungseongTable[merged]),
                    HangulCompositionState(jungseongIndex: merged)
                )
            }
            return (buffer + String(jamo), HangulCompositionState(jungseongIndex: jungIdx))
        }
        if let activeCho = state.choseongIndex, let activeJung = state.jungseongIndex {
            if state.jongseongIndex == 0 {
                if let merged = compoundVowels[activeJung * 32 + jungIdx] {
                    let composed = composeSyllable(cho: activeCho, jung: merged, jong: 0)
                    return (
                        prefix + composed,
                        HangulCompositionState(choseongIndex: activeCho, jungseongIndex: merged)
                    )
                }
                return (buffer + String(jamo), HangulCompositionState(jungseongIndex: jungIdx))
            }
            if let (remainJong, carryScalar) = jongseongSplitForVowel[state.jongseongIndex],
                let nextCho = choseongIndex(of: carryScalar)
            {
                let first = composeSyllable(cho: activeCho, jung: activeJung, jong: remainJong)
                let second = composeSyllable(cho: nextCho, jung: jungIdx, jong: 0)
                return (
                    prefix + first + second,
                    HangulCompositionState(choseongIndex: nextCho, jungseongIndex: jungIdx)
                )
            }
        }
        return (buffer + String(jamo), HangulCompositionState(jungseongIndex: jungIdx))
    }

    public static func backspace(
        buffer: String,
        state: HangulCompositionState
    ) -> (text: String, state: HangulCompositionState) {
        let nextText = KeyboardBackspacePolicy.deleteBackward(
            buffer,
            isComposingHangulJamo: state.isComposing
        )
        guard state.isComposing, let tail = nextText.unicodeScalars.last else {
            return (nextText, HangulCompositionState())
        }
        return (nextText, deriveActiveState(from: tail))
    }

    private static func deriveActiveState(from scalar: UnicodeScalar) -> HangulCompositionState {
        let v = Int(scalar.value)
        if (0xAC00...0xD7A3).contains(v) {
            let offset = v - 0xAC00
            let cho = offset / 588
            let jung = (offset % 588) / 28
            let jong = offset % 28
            return HangulCompositionState(
                choseongIndex: cho,
                jungseongIndex: jung,
                jongseongIndex: jong
            )
        }
        if let cho = choseongIndex(of: scalar) {
            return HangulCompositionState(choseongIndex: cho)
        }
        if let jung = jungseongIndex(of: scalar) {
            return HangulCompositionState(jungseongIndex: jung)
        }
        return HangulCompositionState()
    }

    private static func composeSyllable(cho: Int, jung: Int, jong: Int) -> String {
        let code = 0xAC00 + (cho * 21 + jung) * 28 + jong
        guard let scalar = UnicodeScalar(code) else { return "" }
        return String(scalar)
    }

    private static func dropLastScalar(_ text: String) -> String {
        var scalars = Array(text.unicodeScalars)
        guard !scalars.isEmpty else { return "" }
        scalars.removeLast()
        var out = String.UnicodeScalarView()
        out.append(contentsOf: scalars)
        return String(out)
    }

    private static func choseongIndex(of scalar: UnicodeScalar) -> Int? {
        choseongTable.firstIndex(of: scalar)
    }

    private static func jungseongIndex(of scalar: UnicodeScalar) -> Int? {
        jungseongTable.firstIndex(of: scalar)
    }

    private static func jongseongIndex(of scalar: UnicodeScalar) -> Int? {
        for idx in 1..<jongseongTable.count where jongseongTable[idx] == scalar {
            return idx
        }
        return nil
    }
}

public enum UnifiedStripMode: String, Sendable, Equatable {
    case hiddenByOsFallback
    case candidates
    case liveLensPreview
}

public struct UnifiedStripPreviewPayload: Sendable, Equatable {
    public let sourceText: String
    public let displayText: String
    public let spokenLanguage: String

    public init(sourceText: String, displayText: String, spokenLanguage: String) {
        self.sourceText = sourceText
        self.displayText = displayText
        self.spokenLanguage = spokenLanguage
    }
}

/// Single unified `LiveComposerLens` top strip snapshot enforcing `stripCount <= 1` (`0` on OS bypass).
public struct UnifiedComposerStripState: Sendable, Equatable {
    public let stripCount: Int
    public let mode: UnifiedStripMode
    public let activeLanguageCode: String
    public let languagePillLabel: String
    public let isRtl: Bool
    public let isPracticeActive: Bool
    public let showPhoneticHintToggle: Bool
    public let phoneticHintsEnabled: Bool
    public let candidates: [String]
    public let lensPreview: UnifiedStripPreviewPayload?
}

public struct Wave1KeyHitRect: Sendable, Equatable {
    public let key: Wave1KeySpec
    public let left: Double
    public let top: Double
    public let right: Double
    public let bottom: Double

    public init(key: Wave1KeySpec, left: Double, top: Double, right: Double, bottom: Double) {
        self.key = key
        self.left = left
        self.top = top
        self.right = right
        self.bottom = bottom
    }

    public var width: Double { right - left }
    public var height: Double { bottom - top }
    public var centerX: Double { (left + right) * 0.5 }
    public var centerY: Double { (top + bottom) * 0.5 }

    public func contains(x: Double, y: Double, horizontalBiasPx: Double = 0) -> Bool {
        x >= (left - horizontalBiasPx) && x <= (right + horizontalBiasPx)
            && y >= top && y <= bottom
    }
}

public enum Wave1KeyboardEngine: Sendable {
    public static let doubleTapCapsWindowMs: Int64 = 380
    public static let longPressDiacriticMs: Int64 = 260
    public static let holdBackspaceInitialMs: Int64 = 400
    public static let holdBackspaceRepeatMs: Int64 = 65
    public static let holdBackspaceWordAccelMs: Int64 = 1500
    public static let doubleSpacePeriodWindowMs: Int64 = 320

    public static func resolveActiveLanguage(
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode
    ) -> String {
        let knownRaw = KeyboardTextNormalizer.canonicalLanguage(knownLanguage)
        let known = knownRaw.isEmpty ? "en" : knownRaw
        let targetRaw = KeyboardTextNormalizer.canonicalLanguage(targetLanguage)
        let target = targetRaw.isEmpty ? known : targetRaw
        switch keyboardMode {
        case .known:
            return known
        case .practiceNative:
            return target
        case .practiceRomanized:
            return Wave1KeyboardLayouts.isWave1Supported(known) ? known : "en"
        }
    }

    public static func defaultOpeningMode(
        knownLanguage: String,
        targetLanguage: String
    ) -> KeyboardMode {
        let known = KeyboardTextNormalizer.canonicalLanguage(knownLanguage)
        let target = KeyboardTextNormalizer.canonicalLanguage(targetLanguage)
        if !target.isEmpty && target != known && Wave1KeyboardLayouts.isWave1Supported(target) {
            return .practiceNative
        }
        return .known
    }

    public static func toggleShift(
        current: Wave1ShiftState,
        nowMs: Int64,
        lastShiftTapMs: Int64
    ) -> (state: Wave1ShiftState, nextTapTimestampMs: Int64) {
        switch current {
        case .lower:
            return (.shiftedOnce, nowMs)
        case .shiftedOnce:
            if lastShiftTapMs > 0 && (nowMs - lastShiftTapMs) <= doubleTapCapsWindowMs {
                return (.capsLock, 0)
            }
            return (.lower, 0)
        case .capsLock:
            return (.lower, 0)
        }
    }

    public static func buildUnifiedStripState(
        fallbackDecision: KeyboardFallbackDecision,
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode,
        activeSpec: Wave1LayoutSpec,
        userPhoneticHintsOverride: Bool?,
        session: MultilingualAutocorrectSession,
        activeLensPreview: UnifiedStripPreviewPayload? = nil,
        lexicon: MultilingualLexicon = .defaultSeed
    ) -> UnifiedComposerStripState {
        if fallbackDecision.route == .osSystemKeyboard {
            return UnifiedComposerStripState(
                stripCount: 0,
                mode: .hiddenByOsFallback,
                activeLanguageCode: activeSpec.languageCode,
                languagePillLabel: "",
                isRtl: activeSpec.isRtl,
                isPracticeActive: false,
                showPhoneticHintToggle: false,
                phoneticHintsEnabled: false,
                candidates: [],
                lensPreview: nil
            )
        }

        let knownSpec = Wave1KeyboardLayouts.spec(for: knownLanguage)
        let targetSpec = Wave1KeyboardLayouts.spec(for: targetLanguage)
        let isPractice = keyboardMode != .known
        let pillLabel: String
        if targetSpec.languageCode == knownSpec.languageCode {
            pillLabel = activeSpec.nativeDisplayName
        } else if isPractice {
            pillLabel = "\(targetSpec.nativeDisplayName) · \(knownSpec.shortPillCode)"
        } else {
            pillLabel = "\(activeSpec.nativeDisplayName) · \(targetSpec.shortPillCode)"
        }

        let hintsOn = Wave1KeyboardLayouts.effectivePhoneticHintsEnabled(
            spec: activeSpec,
            userOverride: userPhoneticHintsOverride
        )

        if let preview = activeLensPreview,
            preview.sourceText == session.buffer,
            LiveComposerLensPolicy.shouldDisplayPreview(
                originalText: session.buffer,
                translatedText: preview.displayText
            )
        {
            return UnifiedComposerStripState(
                stripCount: 1,
                mode: .liveLensPreview,
                activeLanguageCode: activeSpec.languageCode,
                languagePillLabel: pillLabel,
                isRtl: activeSpec.isRtl,
                isPracticeActive: isPractice,
                showPhoneticHintToggle: activeSpec.isNonLatinScript,
                phoneticHintsEnabled: hintsOn,
                candidates: [],
                lensPreview: preview
            )
        }

        let candidates = computeInlineCandidates(
            buffer: session.buffer,
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            keyboardMode: keyboardMode,
            activeSpec: activeSpec,
            targetSpec: targetSpec,
            session: session,
            lexicon: lexicon
        )
        return UnifiedComposerStripState(
            stripCount: 1,
            mode: .candidates,
            activeLanguageCode: activeSpec.languageCode,
            languagePillLabel: pillLabel,
            isRtl: activeSpec.isRtl,
            isPracticeActive: isPractice,
            showPhoneticHintToggle: activeSpec.isNonLatinScript,
            phoneticHintsEnabled: hintsOn,
            candidates: candidates,
            lensPreview: nil
        )
    }

    public static func computeInlineCandidates(
        buffer: String,
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode,
        activeSpec: Wave1LayoutSpec,
        targetSpec: Wave1LayoutSpec,
        session: MultilingualAutocorrectSession,
        lexicon: MultilingualLexicon = .defaultSeed
    ) -> [String] {
        let trailing = extractTrailingToken(buffer)
        if trailing.isEmpty {
            return Array(activeSpec.prefixSuggestions.prefix(3))
        }
        var out: [String] = []
        func addUnique(_ item: String) {
            let trimmed = item.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && !out.contains(item) && out.count < 3 {
                out.append(item)
            }
        }

        let lower = KeyboardTextNormalizer.asciiLowercase(trailing)
        for (roman, targets) in targetSpec.transliterationSuggestions.sorted(by: { $0.key < $1.key })
        where roman.hasPrefix(lower) {
            targets.forEach(addUnique)
        }
        for (roman, targets) in activeSpec.transliterationSuggestions.sorted(by: { $0.key < $1.key })
        where roman.hasPrefix(lower) {
            targets.forEach(addUnique)
        }

        let decision = MultilingualAutocorrectEngine.evaluate(
            rawToken: trailing,
            context: AutocorrectContext(
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage,
                keyboardMode: keyboardMode,
                layout: activeSpec.layoutId,
                suppressedWords: session.suppressedWords,
                personalLexicon: session.personalLexicon
            ),
            lexicon: lexicon
        )
        if decision.committedToken != trailing {
            addUnique(decision.committedToken)
        }
        decision.suggestions.forEach(addUnique)
        addUnique(trailing)
        for word in activeSpec.prefixSuggestions where word.lowercased().hasPrefix(lower) {
            addUnique(word)
        }
        activeSpec.prefixSuggestions.forEach(addUnique)
        return Array(out.prefix(3))
    }

    public static func layoutDeckRects(
        rows: [[Wave1KeySpec]],
        deckWidthPx: Double,
        deckTopPx: Double,
        rowHeightPx: Double,
        rowGapPx: Double,
        horizontalPadPx: Double,
        keyGapPx: Double
    ) -> [Wave1KeyHitRect] {
        var rects: [Wave1KeyHitRect] = []
        let innerWidth = max(1.0, deckWidthPx - horizontalPadPx * 2.0)
        for (rowIdx, row) in rows.enumerated() where !row.isEmpty {
            let totalWeight = Double(max(1, row.reduce(0) { $0 + $1.widthTenths }))
            let totalGaps = keyGapPx * Double(row.count - 1)
            let usableWidth = max(1.0, innerWidth - totalGaps)
            let top = deckTopPx + Double(rowIdx) * (rowHeightPx + rowGapPx)
            let bottom = top + rowHeightPx
            var cursorX = horizontalPadPx
            for key in row {
                let w = usableWidth * (Double(key.widthTenths) / totalWeight)
                rects.append(
                    Wave1KeyHitRect(
                        key: key,
                        left: cursorX,
                        top: top,
                        right: cursorX + w,
                        bottom: bottom
                    )
                )
                cursorX += w + keyGapPx
            }
        }
        return rects
    }

    public static func resolveHitKey(
        touchX: Double,
        touchY: Double,
        rects: [Wave1KeyHitRect],
        shiftState: Wave1ShiftState,
        predictedNextLetters: Set<String> = [],
        bigramExpandPx: Double = 2.5
    ) -> Wave1KeyHitRect? {
        guard !rects.isEmpty else { return nil }
        if !predictedNextLetters.isEmpty {
            let biased = rects.filter { rect in
                rect.key.role == .char
                    && predictedNextLetters.contains(
                        rect.key.activeLabel(shiftState: shiftState).lowercased()
                    )
                    && rect.contains(x: touchX, y: touchY, horizontalBiasPx: bigramExpandPx)
            }
            if biased.count == 1 { return biased[0] }
        }
        if let exact = rects.first(where: { $0.contains(x: touchX, y: touchY) }) {
            return exact
        }
        return rects.min { lhs, rhs in
            let ldx = touchX - lhs.centerX
            let ldy = touchY - lhs.centerY
            let rdx = touchX - rhs.centerX
            let rdy = touchY - rhs.centerY
            return (ldx * ldx + ldy * ldy) < (rdx * rdx + rdy * rdy)
        }
    }

    public static func resolveLongPressVariantIndex(
        anchorCenterX: Double,
        anchorCenterY: Double,
        touchX: Double,
        touchY: Double,
        variantCount: Int,
        cellWidthPx: Double,
        maxVerticalDriftPx: Double
    ) -> Int? {
        guard variantCount > 0, cellWidthPx > 0 else { return nil }
        if abs(touchY - anchorCenterY) > maxVerticalDriftPx { return nil }
        let stripWidth = Double(variantCount) * cellWidthPx
        let stripLeft = anchorCenterX - stripWidth * 0.5
        let raw = Int(floor((touchX - stripLeft) / cellWidthPx))
        return min(max(0, raw), variantCount - 1)
    }

    public static func resolveSpacebarScrubDeltaChars(
        dragDeltaXPx: Double,
        stepPx: Double = 14.0,
        isRtl: Bool = false
    ) -> Int {
        guard stepPx > 0 else { return 0 }
        let rawSteps = Int(dragDeltaXPx / stepPx)
        return isRtl ? -rawSteps : rawSteps
    }

    public static func evaluateSecurityGuard(
        _ fieldContext: KeyboardFieldContext
    ) -> KeyboardFallbackDecision {
        KeyboardFallbackPolicy.evaluate(fieldContext)
    }

    private static func extractTrailingToken(_ buffer: String) -> String {
        guard let last = buffer.last, !last.isWhitespace else { return "" }
        let parts = buffer.split(whereSeparator: { $0.isWhitespace })
        return parts.last.map(String.init) ?? ""
    }
}
