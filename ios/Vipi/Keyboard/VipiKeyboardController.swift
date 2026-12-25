import Foundation
import Observation
import UIKit
import VipiCore

struct VipiDiacriticPopupState: Sendable, Equatable {
    let anchorKey: Wave1KeySpec
    let anchorRect: Wave1KeyHitRect
    let variants: [String]
    let selectedIndex: Int

    var selectedVariant: String {
        variants[min(max(0, selectedIndex), max(0, variants.count - 1))]
    }
}

private struct ActiveTouchRecord {
    let touchId: Int
    let key: Wave1KeySpec
    let rect: Wave1KeyHitRect
    let downTimeMs: Int64
    var lastScrubX: Double
    var didScrubSpacebar: Bool = false
}

/// Main-actor observable Wave 1 multilingual keyboard controller for iOS (`UIInputView` + SwiftUI).
/// Coordinates all 12 Wave 1 layouts, Hangul 2-Bulsik jamo composition, phonetic Romanized learner
/// hints (ON by default for non-Latin scripts), long-press diacritic selection, 2-finger rollover,
/// spacebar trackpad scrub, single-backspace autocorrect undo, strict OS keyboard security bypass,
/// and the single unified `LiveComposerLens` top strip.
@MainActor
@Observable
final class VipiKeyboardController {
    private(set) var knownLanguage: String
    private(set) var targetLanguage: String
    private(set) var keyboardMode: KeyboardMode
    private(set) var layer: Wave1KeyboardLayer = .letters
    private(set) var shiftState: Wave1ShiftState = .lower
    private(set) var userPhoneticHintsOverride: Bool? = nil
    private(set) var fieldContext: KeyboardFieldContext
    private(set) var text: String = ""
    private(set) var selectedRangeUtf16: NSRange = NSRange(location: 0, length: 0)
    private(set) var composingRangeUtf16: NSRange? = nil
    private(set) var hangulState = HangulCompositionState()
    private(set) var session = MultilingualAutocorrectSession()
    private(set) var activeLensPreview: UnifiedStripPreviewPayload? = nil
    private(set) var revealedDraftText: String? = nil
    private(set) var activePressedKeyId: String? = nil
    private(set) var activeDiacriticPopup: VipiDiacriticPopupState? = nil
    private(set) var dictationRequestedCount: Int = 0

    @ObservationIgnored private let lexicon: MultilingualLexicon
    @ObservationIgnored private var lastShiftTapMs: Int64 = 0
    @ObservationIgnored private var lastSpaceTapMs: Int64 = 0
    @ObservationIgnored private var activeTouches: [Int: ActiveTouchRecord] = [:]
    @ObservationIgnored private var activeTouchOrder: [Int] = []

    init(
        knownLanguage: String = "en",
        targetLanguage: String = "es",
        initialMode: KeyboardMode? = nil,
        lexicon: MultilingualLexicon = .defaultSeed
    ) {
        let normKnown = KeyboardTextNormalizer.canonicalLanguage(knownLanguage)
        let resolvedKnown = normKnown.isEmpty ? "en" : normKnown
        let normTarget = KeyboardTextNormalizer.canonicalLanguage(targetLanguage)
        let resolvedTarget = normTarget.isEmpty ? resolvedKnown : normTarget
        let mode =
            initialMode
            ?? Wave1KeyboardEngine.defaultOpeningMode(
                knownLanguage: resolvedKnown, targetLanguage: resolvedTarget)
        self.knownLanguage = resolvedKnown
        self.targetLanguage = resolvedTarget
        self.keyboardMode = mode
        self.lexicon = lexicon
        let activeLang = Wave1KeyboardEngine.resolveActiveLanguage(
            knownLanguage: resolvedKnown, targetLanguage: resolvedTarget, keyboardMode: mode)
        self.fieldContext = KeyboardFieldContext(
            semanticType: .chatComposer, activeLanguage: activeLang)
    }

    var activeLanguageCode: String {
        Wave1KeyboardEngine.resolveActiveLanguage(
            knownLanguage: knownLanguage, targetLanguage: targetLanguage, keyboardMode: keyboardMode
        )
    }

    var activeLayoutSpec: Wave1LayoutSpec { Wave1KeyboardLayouts.spec(for: activeLanguageCode) }
    var activeRows: [[Wave1KeySpec]] { Wave1KeyboardLayouts.rows(for: activeLayoutSpec, layer: layer) }
    var isRtlLayout: Bool { activeLayoutSpec.isRtl }

    var phoneticHintsEnabled: Bool {
        Wave1KeyboardLayouts.effectivePhoneticHintsEnabled(
            spec: activeLayoutSpec, userOverride: userPhoneticHintsOverride)
    }

    var fallbackDecision: KeyboardFallbackDecision {
        Wave1KeyboardEngine.evaluateSecurityGuard(
            KeyboardFieldContext(
                semanticType: fieldContext.semanticType,
                isSecureTextEntry: fieldContext.isSecureTextEntry,
                hasSystemAutofillCredentialHint: fieldContext.hasSystemAutofillCredentialHint,
                hasHardwareKeyboardAttached: fieldContext.hasHardwareKeyboardAttached,
                activeLanguage: activeLanguageCode,
                draftTextBeforeCursor: textBeforeCursor()
            )
        )
    }

    var shouldYieldToSystemKeyboard: Bool { fallbackDecision.route == .osSystemKeyboard }
    var isBuiltInDeckVisible: Bool { fallbackDecision.route == .vipiBuiltinKeyboard }

    var unifiedStripState: UnifiedComposerStripState {
        let sel = LiveComposerLensPolicy.selectionState(
            rangeLocation: selectedRangeUtf16.location,
            rangeLength: selectedRangeUtf16.length,
            in: text
        )
        let canShowLens = LiveComposerLensPolicy.canEnterLens(
            text: text,
            selectionCollapsed: sel.collapsed,
            cursorAtEnd: sel.atEnd,
            revealedDraftText: revealedDraftText,
            pairReady: activeLensPreview != nil,
            hasMarkedText: composingRangeUtf16 != nil
        )
        return Wave1KeyboardEngine.buildUnifiedStripState(
            fallbackDecision: fallbackDecision,
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            keyboardMode: keyboardMode,
            activeSpec: activeLayoutSpec,
            userPhoneticHintsOverride: userPhoneticHintsOverride,
            session: session,
            activeLensPreview: canShowLens ? activeLensPreview : nil,
            lexicon: lexicon
        )
    }

    func setLanguages(known: String, target: String, resetOpeningMode: Bool = true) {
        let normKnown = KeyboardTextNormalizer.canonicalLanguage(known)
        let nextKnown = normKnown.isEmpty ? "en" : normKnown
        let normTarget = KeyboardTextNormalizer.canonicalLanguage(target)
        let nextTarget = normTarget.isEmpty ? nextKnown : normTarget
        knownLanguage = nextKnown
        targetLanguage = nextTarget
        if resetOpeningMode {
            keyboardMode = Wave1KeyboardEngine.defaultOpeningMode(
                knownLanguage: nextKnown, targetLanguage: nextTarget)
        }
        resetTransientTouchAndComposition()
        refreshFieldContextLanguage()
    }

    func selectDirectLanguage(_ languageCode: String) {
        let canonical = KeyboardTextNormalizer.canonicalLanguage(languageCode)
        if canonical == knownLanguage {
            keyboardMode = .known
        } else {
            targetLanguage = canonical
            keyboardMode = .practiceNative
        }
        layer = .letters
        shiftState = .lower
        resetTransientTouchAndComposition()
        refreshFieldContextLanguage()
    }

    func toggleLanguageMode() {
        guard targetLanguage != knownLanguage else { return }
        keyboardMode = (keyboardMode == .known) ? .practiceNative : .known
        layer = .letters
        shiftState = .lower
        resetTransientTouchAndComposition()
        refreshFieldContextLanguage()
    }

    func togglePhoneticHints() { userPhoneticHintsOverride = !phoneticHintsEnabled }

    func updateFieldContext(_ context: KeyboardFieldContext) {
        fieldContext = KeyboardFieldContext(
            semanticType: context.semanticType,
            isSecureTextEntry: context.isSecureTextEntry,
            hasSystemAutofillCredentialHint: context.hasSystemAutofillCredentialHint,
            hasHardwareKeyboardAttached: context.hasHardwareKeyboardAttached,
            activeLanguage: activeLanguageCode,
            draftTextBeforeCursor: context.draftTextBeforeCursor
        )
        if shouldYieldToSystemKeyboard { purgeSensitiveStateForOsYield() }
    }

    @discardableResult
    func inspectTextInputTraits(
        isSecureTextEntry: Bool,
        textContentType: UITextContentType?,
        keyboardType: UIKeyboardType,
        semanticOverride: KeyboardFieldSemanticType? = nil,
        hasHardwareKeyboard: Bool = false
    ) -> KeyboardFallbackDecision {
        let classified =
            semanticOverride
            ?? Self.classifyUiKitSemantic(contentType: textContentType, keyboardType: keyboardType)
        updateFieldContext(
            KeyboardFieldContext(
                semanticType: classified,
                isSecureTextEntry: isSecureTextEntry,
                hasSystemAutofillCredentialHint: Self.hasSystemCredentialContentType(textContentType),
                hasHardwareKeyboardAttached: hasHardwareKeyboard,
                activeLanguage: activeLanguageCode,
                draftTextBeforeCursor: textBeforeCursor()
            )
        )
        return fallbackDecision
    }

    private static func classifyUiKitSemantic(
        contentType: UITextContentType?,
        keyboardType: UIKeyboardType
    ) -> KeyboardFieldSemanticType {
        if contentType == .newPassword { return .newPassword }
        if contentType == .password { return .password }
        if contentType == .oneTimeCode { return .oneTimeCode }
        if contentType == .username || keyboardType == .twitter { return .username }
        if contentType == .emailAddress || keyboardType == .emailAddress { return .emailAddress }
        if contentType == .URL || keyboardType == .URL || keyboardType == .webSearch { return .url }
        if contentType == .creditCardNumber { return .creditCard }
        if contentType == .telephoneNumber || keyboardType == .phonePad { return .phoneNumber }
        return .chatComposer
    }

    private static func hasSystemCredentialContentType(_ contentType: UITextContentType?) -> Bool {
        guard let contentType else { return false }
        let credentialTypes: Set<UITextContentType> = [
            .password, .newPassword, .oneTimeCode, .creditCardNumber
        ]
        return credentialTypes.contains(contentType)
    }

    func syncExternalText(_ nextText: String, selectedRange: NSRange? = nil) {
        guard !shouldYieldToSystemKeyboard else { return }
        if nextText != text {
            hangulState = HangulCompositionState()
            composingRangeUtf16 = nil
            session = MultilingualAutocorrectSession(buffer: nextText)
            activeLensPreview = nil
            if revealedDraftText != nextText { revealedDraftText = nil }
        }
        text = nextText
        let utf16Len = (nextText as NSString).length
        if let range = selectedRange {
            let loc = min(max(0, range.location), utf16Len)
            let len = min(max(0, range.length), utf16Len - loc)
            selectedRangeUtf16 = NSRange(location: loc, length: len)
        } else {
            selectedRangeUtf16 = NSRange(location: utf16Len, length: 0)
        }
    }

    func onKeyDown(
        key: Wave1KeySpec,
        rect: Wave1KeyHitRect,
        touchId: Int = 0,
        nowMs: Int64 = 0
    ) {
        guard !shouldYieldToSystemKeyboard else { return }
        let priorIds = activeTouchOrder.filter { $0 != touchId }
        for oldId in priorIds {
            activeTouchOrder.removeAll { $0 == oldId }
            if let prev = activeTouches.removeValue(forKey: oldId), !prev.didScrubSpacebar {
                commitKeySpec(prev.key, nowMs: nowMs)
            }
        }
        activeDiacriticPopup = nil
        activeTouches[touchId] = ActiveTouchRecord(
            touchId: touchId, key: key, rect: rect, downTimeMs: nowMs, lastScrubX: rect.centerX)
        activeTouchOrder.removeAll { $0 == touchId }
        activeTouchOrder.append(touchId)
        activePressedKeyId = key.id
    }

    @discardableResult
    func onLongPressThresholdReached(touchId: Int = 0) -> Bool {
        guard !shouldYieldToSystemKeyboard, let touch = activeTouches[touchId] else { return false }
        let variants = touch.key.longPressVariants
        guard !variants.isEmpty else { return false }
        let cased =
            (shiftState.isUppercaseActive && touch.key.role == .char)
            ? variants.map { $0.uppercased() }
            : variants
        activeDiacriticPopup = VipiDiacriticPopupState(
            anchorKey: touch.key, anchorRect: touch.rect, variants: cased, selectedIndex: 0)
        return true
    }

    func onPointerMove(
        touchId: Int = 0,
        touchX: Double,
        touchY: Double,
        variantCellWidthPt: Double = 42.0,
        maxVerticalDriftPt: Double = 70.0,
        scrubStepPt: Double = 14.0
    ) {
        guard !shouldYieldToSystemKeyboard, var touch = activeTouches[touchId] else { return }
        if let popup = activeDiacriticPopup, popup.anchorKey.id == touch.key.id {
            if let idx = Wave1KeyboardEngine.resolveLongPressVariantIndex(
                anchorCenterX: popup.anchorRect.centerX,
                anchorCenterY: popup.anchorRect.centerY,
                touchX: touchX,
                touchY: touchY,
                variantCount: popup.variants.count,
                cellWidthPx: variantCellWidthPt,
                maxVerticalDriftPx: maxVerticalDriftPt
            ) {
                activeDiacriticPopup = VipiDiacriticPopupState(
                    anchorKey: popup.anchorKey, anchorRect: popup.anchorRect,
                    variants: popup.variants, selectedIndex: idx)
            } else {
                activeDiacriticPopup = nil
            }
            return
        }
        if touch.key.role == .space {
            let steps = Wave1KeyboardEngine.resolveSpacebarScrubDeltaChars(
                dragDeltaXPx: touchX - touch.lastScrubX, stepPx: scrubStepPt, isRtl: isRtlLayout)
            if steps != 0 {
                touch.didScrubSpacebar = true
                touch.lastScrubX += Double(isRtlLayout ? -steps : steps) * scrubStepPt
                activeTouches[touchId] = touch
                moveCursor(byUtf16Delta: steps)
            }
        }
    }

    func onKeyUp(touchId: Int = 0, nowMs: Int64 = 0, onReturnAction: () -> Void = {}) {
        if shouldYieldToSystemKeyboard {
            resetTransientTouchAndComposition()
            return
        }
        activeTouchOrder.removeAll { $0 == touchId }
        let touch = activeTouches.removeValue(forKey: touchId)
        let popup = activeDiacriticPopup
        activeDiacriticPopup = nil
        activePressedKeyId = activeTouchOrder.last.flatMap { activeTouches[$0]?.key.id }

        if let popup, let touch, popup.anchorKey.id == touch.key.id {
            insertCommittedLiteral(popup.selectedVariant)
            autoDropShiftIfNeeded()
            return
        }
        guard let touch, !touch.didScrubSpacebar else { return }
        commitKeySpec(touch.key, nowMs: nowMs, onReturnAction: onReturnAction)
    }

    func tapKey(_ key: Wave1KeySpec, nowMs: Int64 = 0, onReturnAction: () -> Void = {}) {
        guard !shouldYieldToSystemKeyboard else { return }
        commitKeySpec(key, nowMs: nowMs, onReturnAction: onReturnAction)
    }

    func onHoldBackspaceTick(elapsedHoldMs: Int64) {
        guard !shouldYieldToSystemKeyboard else { return }
        if elapsedHoldMs >= Wave1KeyboardEngine.holdBackspaceWordAccelMs {
            deletePreviousWordBeforeCaret()
        } else {
            performBackspace()
        }
    }

    func onCandidateTapped(_ candidate: String) {
        let trimmed = candidate.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !shouldYieldToSystemKeyboard, !trimmed.isEmpty else { return }
        hangulState = HangulCompositionState()
        composingRangeUtf16 = nil
        let nsText = text as NSString
        let caret = min(max(0, selectedRangeUtf16.location), nsText.length)
        let before = nsText.substring(to: caret)
        let after = nsText.substring(from: min(nsText.length, caret + selectedRangeUtf16.length))
        var prefix = before
        if let lastChar = before.last, !lastChar.isWhitespace,
            let trailing = before.split(whereSeparator: { $0.isWhitespace }).last
        {
            prefix = String(before.dropLast(trailing.count))
        }
        let nextBefore = "\(prefix)\(candidate) "
        session = MultilingualAutocorrectSession(
            buffer: nextBefore, suppressedWords: session.suppressedWords,
            personalLexicon: session.personalLexicon)
        applyUpdatedBuffer(nextBefore + after, caretUtf16: (nextBefore as NSString).length, composing: nil)
    }

    func onDraftIdlePreviewResolved(_ preview: UnifiedStripPreviewPayload?) { activeLensPreview = preview }

    func onLensPreviewTapped() {
        revealedDraftText = text
        activeLensPreview = nil
    }

    func applyToTextView(_ textView: UITextView) {
        guard !shouldYieldToSystemKeyboard else { return }
        if textView.text != text { textView.text = text }
        let utf16Len = (textView.text as NSString).length
        let loc = min(max(0, selectedRangeUtf16.location), utf16Len)
        let len = min(max(0, selectedRangeUtf16.length), utf16Len - loc)
        let targetRange = NSRange(location: loc, length: len)
        if textView.selectedRange != targetRange { textView.selectedRange = targetRange }
        textView.makeTextWritingDirectionLeftToRight(nil)
        if isRtlLayout { textView.makeTextWritingDirectionRightToLeft(nil) }
    }

    private func commitKeySpec(_ key: Wave1KeySpec, nowMs: Int64, onReturnAction: () -> Void = {}) {
        switch key.role {
        case .char: handleCharInput(key.activeLabel(shiftState: shiftState))
        case .shift:
            let out = Wave1KeyboardEngine.toggleShift(
                current: shiftState, nowMs: nowMs, lastShiftTapMs: lastShiftTapMs)
            shiftState = out.state
            lastShiftTapMs = out.nextTapTimestampMs
        case .backspace: performBackspace()
        case .space: handleSpaceInput(nowMs: nowMs)
        case .punctuation:
            hangulState = HangulCompositionState()
            lastSpaceTapMs = 0
            commitDelimiter(key.primary)
        case .languageToggle: toggleLanguageMode()
        case .layerNumbers:
            hangulState = HangulCompositionState()
            layer = .numbers
        case .layerSymbols:
            hangulState = HangulCompositionState()
            layer = .symbols
        case .layerLetters: layer = .letters
        case .layerEmoji:
            hangulState = HangulCompositionState()
            layer = .emoji
        case .dictate: dictationRequestedCount += 1
        case .return:
            hangulState = HangulCompositionState()
            composingRangeUtf16 = nil
            onReturnAction()
        }
    }

    private func handleCharInput(_ glyph: String) {
        let utf16Len = (text as NSString).length
        let atEnd = selectedRangeUtf16.length == 0 && selectedRangeUtf16.location == utf16Len
        if activeLayoutSpec.usesHangulJamoAutomaton, atEnd,
            HangulJamoAutomaton.isHangulJamo(glyph), let scalar = glyph.unicodeScalars.first
        {
            let out = HangulJamoAutomaton.inputJamo(buffer: text, state: hangulState, jamo: scalar)
            hangulState = out.state
            session = MultilingualAutocorrectSession(
                buffer: out.text, suppressedWords: session.suppressedWords,
                personalLexicon: session.personalLexicon)
            let nextLen = (out.text as NSString).length
            let comp = (out.state.isComposing && nextLen > 0) ? NSRange(location: nextLen - 1, length: 1) : nil
            applyUpdatedBuffer(out.text, caretUtf16: nextLen, composing: comp)
            autoDropShiftIfNeeded()
            return
        }
        insertCommittedLiteral(glyph)
        autoDropShiftIfNeeded()
    }

    private func insertCommittedLiteral(_ literal: String) {
        hangulState = HangulCompositionState()
        let nsText = text as NSString
        let loc = min(max(0, selectedRangeUtf16.location), nsText.length)
        let end = min(nsText.length, loc + max(0, selectedRangeUtf16.length))
        let nextBefore = nsText.substring(to: loc) + literal
        let nextFull = nextBefore + nsText.substring(from: end)
        session =
            (loc == end && end == nsText.length)
            ? session.appendText(literal)
            : MultilingualAutocorrectSession(
                buffer: nextBefore, suppressedWords: session.suppressedWords,
                personalLexicon: session.personalLexicon)
        applyUpdatedBuffer(nextFull, caretUtf16: (nextBefore as NSString).length, composing: nil)
    }

    private func handleSpaceInput(nowMs: Int64) {
        hangulState = HangulCompositionState()
        let utf16Len = (text as NSString).length
        let atEnd = selectedRangeUtf16.length == 0 && selectedRangeUtf16.location == utf16Len
        if atEnd, lastSpaceTapMs > 0,
            (nowMs - lastSpaceTapMs) <= Wave1KeyboardEngine.doubleSpacePeriodWindowMs,
            text.count >= 2, text.hasSuffix(" "), let penult = text.dropLast().last,
            penult.isLetter || penult.isNumber, session.lastUndoRecord == nil
        {
            lastSpaceTapMs = 0
            let periodText = String(text.dropLast()) + "\(activeLayoutSpec.primaryPunctuation) "
            session = MultilingualAutocorrectSession(
                buffer: periodText, suppressedWords: session.suppressedWords,
                personalLexicon: session.personalLexicon)
            applyUpdatedBuffer(periodText, caretUtf16: (periodText as NSString).length, composing: nil)
            return
        }
        lastSpaceTapMs = nowMs
        commitDelimiter(" ")
    }

    private func commitDelimiter(_ delimiter: String) {
        let utf16Len = (text as NSString).length
        let atEnd = selectedRangeUtf16.length == 0 && selectedRangeUtf16.location == utf16Len
        if !atEnd || fallbackDecision.suppressAutocorrectForActiveToken {
            insertCommittedLiteral(delimiter)
            return
        }
        let outcome = session.commitPendingWord(
            delimiter: delimiter, knownLanguage: knownLanguage, targetLanguage: targetLanguage,
            keyboardMode: keyboardMode, layout: activeLayoutSpec.layoutId, lexicon: lexicon)
        session = outcome.session
        applyUpdatedBuffer(outcome.buffer, caretUtf16: (outcome.buffer as NSString).length, composing: nil)
    }

    private func performBackspace() {
        lastSpaceTapMs = 0
        guard !text.isEmpty else { return }
        let nsText = text as NSString
        let loc = min(max(0, selectedRangeUtf16.location), nsText.length)
        let len = min(max(0, selectedRangeUtf16.length), nsText.length - loc)
        if len > 0 {
            hangulState = HangulCompositionState()
            let next = nsText.replacingCharacters(in: NSRange(location: loc, length: len), with: "")
            session = MultilingualAutocorrectSession(
                buffer: (next as NSString).substring(to: loc),
                suppressedWords: session.suppressedWords, personalLexicon: session.personalLexicon)
            applyUpdatedBuffer(next, caretUtf16: loc, composing: nil)
            return
        }
        if loc == nsText.length && hangulState.isComposing {
            let out = HangulJamoAutomaton.backspace(buffer: text, state: hangulState)
            hangulState = out.state
            session = MultilingualAutocorrectSession(
                buffer: out.text, suppressedWords: session.suppressedWords,
                personalLexicon: session.personalLexicon)
            let nextLen = (out.text as NSString).length
            let comp = (out.state.isComposing && nextLen > 0) ? NSRange(location: nextLen - 1, length: 1) : nil
            applyUpdatedBuffer(out.text, caretUtf16: nextLen, composing: comp)
            return
        }
        if loc == nsText.length {
            let outcome = session.onBackspace(isComposingHangulJamo: false)
            session = outcome.session
            applyUpdatedBuffer(outcome.buffer, caretUtf16: (outcome.buffer as NSString).length, composing: nil)
            return
        }
        let shortened = KeyboardBackspacePolicy.deleteBackward(
            nsText.substring(to: loc), isComposingHangulJamo: false)
        let nextFull = shortened + nsText.substring(from: loc)
        session = MultilingualAutocorrectSession(
            buffer: shortened, suppressedWords: session.suppressedWords,
            personalLexicon: session.personalLexicon)
        applyUpdatedBuffer(nextFull, caretUtf16: (shortened as NSString).length, composing: nil)
    }

    private func deletePreviousWordBeforeCaret() {
        hangulState = HangulCompositionState()
        let nsText = text as NSString
        let loc = min(max(0, selectedRangeUtf16.location), nsText.length)
        guard loc > 0 else { return }
        var before = nsText.substring(to: loc)
        while before.last == " " { before.removeLast() }
        while let last = before.last, !last.isWhitespace { before.removeLast() }
        session = MultilingualAutocorrectSession(
            buffer: before, suppressedWords: session.suppressedWords,
            personalLexicon: session.personalLexicon)
        applyUpdatedBuffer(
            before + nsText.substring(from: loc), caretUtf16: (before as NSString).length, composing: nil)
    }

    private func moveCursor(byUtf16Delta delta: Int) {
        hangulState = HangulCompositionState()
        composingRangeUtf16 = nil
        let utf16Len = (text as NSString).length
        selectedRangeUtf16 = NSRange(location: min(max(0, selectedRangeUtf16.location + delta), utf16Len), length: 0)
    }

    private func applyUpdatedBuffer(_ nextText: String, caretUtf16: Int, composing: NSRange?) {
        if nextText != text {
            activeLensPreview = nil
            revealedDraftText = nil
        }
        text = nextText
        selectedRangeUtf16 = NSRange(
            location: min(max(0, caretUtf16), (nextText as NSString).length), length: 0)
        composingRangeUtf16 = composing
    }

    private func autoDropShiftIfNeeded() {
        if shiftState == .shiftedOnce { shiftState = .lower }
    }

    private func textBeforeCursor() -> String {
        let nsText = text as NSString
        return nsText.substring(to: min(max(0, selectedRangeUtf16.location), nsText.length))
    }

    private func resetTransientTouchAndComposition() {
        hangulState = HangulCompositionState()
        composingRangeUtf16 = nil
        activeDiacriticPopup = nil
        activeTouches.removeAll()
        activeTouchOrder.removeAll()
        activePressedKeyId = nil
    }

    private func refreshFieldContextLanguage() {
        fieldContext = KeyboardFieldContext(
            semanticType: fieldContext.semanticType,
            isSecureTextEntry: fieldContext.isSecureTextEntry,
            hasSystemAutofillCredentialHint: fieldContext.hasSystemAutofillCredentialHint,
            hasHardwareKeyboardAttached: fieldContext.hasHardwareKeyboardAttached,
            activeLanguage: activeLanguageCode,
            draftTextBeforeCursor: textBeforeCursor()
        )
        if shouldYieldToSystemKeyboard && fallbackDecision.reason != .none {
            purgeSensitiveStateForOsYield()
        }
    }

    private func purgeSensitiveStateForOsYield() {
        resetTransientTouchAndComposition()
        session = MultilingualAutocorrectSession()
        activeLensPreview = nil
    }
}
