import Foundation

/// Pure state & eligibility policy for the single-surface live composer translation lens.
public enum LiveComposerLensPolicy: Sendable {
    public static let idleDelayMilliseconds = 600
    public static let minNonWhitespaceChars = 2

    public enum Phase: String, Sendable, Equatable {
        case editing
        case debouncing
        case translating
        case immersed
    }

    public enum LensDirection: String, Codable, Equatable, Sendable {
        case forwardToTarget = "forward_to_target"
        case backTranslationMirror = "back_translation_mirror"
        case disabled
    }

    /// Resolves whether `LiveComposerLens` runs forward (`known -> target`) or flips to a
    /// back-translation sanity mirror (`target -> known`) when the user writes/dictates directly
    /// in their target language.
    public static func resolveLensDirection(
        draftLanguage: String?,
        knownLanguage: String,
        targetLanguage: String
    ) -> LensDirection {
        let known = AmbientChromeLocale.canonicalCode(knownLanguage)
        let target = AmbientChromeLocale.canonicalCode(targetLanguage)
        guard !known.isEmpty, !target.isEmpty, known != target else {
            return .disabled
        }
        if let draft = draftLanguage.map(AmbientChromeLocale.canonicalCode), draft == target {
            return .backTranslationMirror
        }
        return .forwardToTarget
    }

    /// True when holding Mic/Walkie should pin the live target line above the waveform as a
    /// zero-quota speaking teleprompter.
    public static func shouldPinVoiceTeleprompter(
        lensVisible: Bool,
        holdingVoiceCapture: Bool,
        direction: LensDirection
    ) -> Bool {
        lensVisible && holdingVoiceCapture && direction != .disabled
    }

    /// True only when the local translation pair is ready, the trimmed draft meets
    /// the minimum length, the selection is collapsed at the end of the draft (and
    /// not mid-IME-composition), and the user has not tapped to reveal this exact text.
    public static func canEnterLens(
        text: String,
        selectionCollapsed: Bool,
        cursorAtEnd: Bool,
        revealedDraftText: String?,
        pairReady: Bool,
        hasMarkedText: Bool = false
    ) -> Bool {
        guard pairReady,
            selectionCollapsed,
            cursorAtEnd,
            !hasMarkedText,
            revealedDraftText != text
        else { return false }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.count >= minNonWhitespaceChars else { return false }
        guard text.utf8.count <= FullMessageBudget.sourceBytes else { return false }
        return true
    }

    /// True only when the trimmed translation preview is non-empty and differs
    /// case-insensitively from the trimmed original draft.
    public static func shouldDisplayPreview(originalText: String, translatedText: String) -> Bool {
        let original =
            originalText
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .precomposedStringWithCanonicalMapping
        let translated =
            translatedText
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .precomposedStringWithCanonicalMapping
        guard !original.isEmpty, !translated.isEmpty else { return false }
        return original.caseInsensitiveCompare(translated) != .orderedSame
    }

    /// Evaluates whether a UTF-16 `NSRange` represents a collapsed caret at the end of `text`.
    public static func selectionState(rangeLocation: Int, rangeLength: Int, in text: String) -> (
        collapsed: Bool, atEnd: Bool
    ) {
        let utf16Length = (text as NSString).length
        let collapsed = rangeLength == 0
        let atEnd = collapsed && rangeLocation == utf16Length
        return (collapsed, atEnd)
    }
}
