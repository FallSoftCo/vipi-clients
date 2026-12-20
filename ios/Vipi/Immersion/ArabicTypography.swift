import SwiftUI
import UIKit

/// Shared optical font scaling and vertical diacritic headroom for Arabic-script languages
/// (`ar`, `fa`, `ur`, `ug`). Arabic script renders ~20–25% smaller than Latin at the same nominal
/// point size, so scaling strictly Arabic-script runs preserves crisp standard-sized reading guides
/// while giving harakat (`ً ٌ ٍ َ ُ ِ ّ ْ`), dots, and Urdu Nastaliq descenders breathing room.
enum ArabicTypography: Sendable {
    static let standardScale: CGFloat = 1.0
    static let arabicOpticalScale: CGFloat = 1.25
    static let urduOpticalScale: CGFloat = 1.28

    static let arabicLineSpacingFactor: CGFloat = 1.45
    static let urduLineSpacingFactor: CGFloat = 1.80

    private static let arabicScriptLanguages: Set<String> = ["ar", "fa", "ur", "ug"]
    private static let nonLatinLanguages: Set<String> = [
        "ar", "am", "be", "bg", "bn", "el", "fa", "gu", "he", "hi", "hy", "ja", "ka", "km", "kn", "ko", "lo", "mk",
        "ml", "mr", "my", "pa", "ru", "si", "sr", "ta", "te", "th", "ug", "uk", "ur", "zh"
    ]

    static func isNonLatinLanguage(_ language: String?) -> Bool {
        nonLatinLanguages.contains(primaryLanguage(language))
    }

    static func primaryLanguage(_ code: String?) -> String {
        guard let code else { return "" }
        return
            code
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .split(whereSeparator: { $0 == "-" || $0 == "_" })
            .first
            .map { String($0).lowercased() } ?? ""
    }

    static func isArabicScriptLanguage(_ language: String?) -> Bool {
        arabicScriptLanguages.contains(primaryLanguage(language))
    }

    static func isUrduLanguage(_ language: String?) -> Bool {
        primaryLanguage(language) == "ur"
    }

    static func preferredLanguage(primary: String?, secondary: String?) -> String? {
        if isUrduLanguage(primary) { return primary }
        if isUrduLanguage(secondary) { return secondary }
        if isArabicScriptLanguage(primary) { return primary }
        return secondary
    }

    static func isArabicScriptScalar(_ scalar: Unicode.Scalar) -> Bool {
        let v = scalar.value
        return (0x0600...0x06FF).contains(v)
            || (0x0750...0x077F).contains(v)
            || (0x08A0...0x08FF).contains(v)
            || (0xFB50...0xFDFF).contains(v)
            || (0xFE70...0xFEFF).contains(v)
    }

    static func containsArabicScript(_ text: String?) -> Bool {
        guard let text, !text.isEmpty else { return false }
        for scalar in text.unicodeScalars where isArabicScriptScalar(scalar) {
            return true
        }
        return false
    }

    static func containsArabicScript(in texts: [String?]) -> Bool {
        texts.contains(where: { containsArabicScript($0) })
    }

    /// Optical scale factor for `text`. Always returns `1.0` for Latin/romanized reading guides
    /// and non-Arabic scripts, even when `language` is `"ar"` / `"fa"` / `"ur"` / `"ug"`.
    static func opticalFontScale(for text: String?, language: String? = nil) -> CGFloat {
        guard containsArabicScript(text) else { return standardScale }
        return isUrduLanguage(language) ? urduOpticalScale : arabicOpticalScale
    }

    static func maxOpticalFontScale(for texts: [String?], language: String? = nil) -> CGFloat {
        var maxScale = standardScale
        for value in texts {
            maxScale = max(maxScale, opticalFontScale(for: value, language: language))
        }
        return maxScale
    }

    static func scaledFont(_ base: UIFont, for text: String?, language: String? = nil) -> UIFont {
        let scale = opticalFontScale(for: text, language: language)
        guard scale != standardScale else { return base }
        return UIFont(descriptor: base.fontDescriptor, size: (base.pointSize * scale * 2).rounded() / 2)
    }

    static func scaledFont(_ base: UIFont, scale: CGFloat) -> UIFont {
        guard scale != standardScale else { return base }
        return UIFont(descriptor: base.fontDescriptor, size: (base.pointSize * scale * 2).rounded() / 2)
    }

    static func lineSpacing(base: CGFloat, for text: String?, language: String? = nil) -> CGFloat {
        guard containsArabicScript(text) else { return base }
        let factor = isUrduLanguage(language) ? urduLineSpacingFactor : arabicLineSpacingFactor
        return max(base, (base * factor).rounded())
    }

    static func extraPillVerticalPadding(for texts: [String], language: String? = nil) -> CGFloat {
        guard texts.contains(where: { containsArabicScript($0) }) else { return 0 }
        return isUrduLanguage(language) ? 4 : 2
    }

    /// Dynamic-Type-preserving SwiftUI font for a given text style, scaled strictly when `text`
    /// contains Arabic script so OS Dynamic Type continues to respond smoothly.
    static func dynamicFont(
        textStyle: UIFont.TextStyle,
        weight: UIFont.Weight = .regular,
        italic: Bool = false,
        typeSize: DynamicTypeSize,
        for text: String?,
        language: String? = nil
    ) -> Font {
        let scale = opticalFontScale(for: text, language: language)
        let category = uiContentSizeCategory(for: typeSize)
        var descriptor = UIFontDescriptor.preferredFontDescriptor(
            withTextStyle: textStyle, compatibleWith: UITraitCollection(preferredContentSizeCategory: category))
        if weight != .regular {
            descriptor = descriptor.addingAttributes([.traits: [UIFontDescriptor.TraitKey.weight: weight]])
        }
        if italic, let italicDesc = descriptor.withSymbolicTraits(descriptor.symbolicTraits.union(.traitItalic)) {
            descriptor = italicDesc
        }
        let basePointSize = descriptor.pointSize
        let finalSize = scale == standardScale ? basePointSize : (basePointSize * scale * 2).rounded() / 2
        return Font(UIFont(descriptor: descriptor, size: finalSize))
    }

    static func uiContentSizeCategory(for typeSize: DynamicTypeSize) -> UIContentSizeCategory {
        switch typeSize {
        case .xSmall: return .extraSmall
        case .small: return .small
        case .medium: return .medium
        case .large: return .large
        case .xLarge: return .extraLarge
        case .xxLarge: return .extraExtraLarge
        case .xxxLarge: return .extraExtraExtraLarge
        case .accessibility1: return .accessibilityMedium
        case .accessibility2: return .accessibilityLarge
        case .accessibility3: return .accessibilityExtraLarge
        case .accessibility4: return .accessibilityExtraExtraLarge
        default: return .accessibilityExtraExtraExtraLarge
        }
    }
}
