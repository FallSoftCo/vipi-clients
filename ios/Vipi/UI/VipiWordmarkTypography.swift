import Foundation
import SwiftUI
import UIKit

/// Hand-brushed calligraphic wordmark typography (`Kaushan Script`, SIL OFL 1.1) paired with
/// Vipi's plum / guava-rose / warm-cream brand artwork (`VipiWordmark`).
enum VipiWordmarkTypography {
    static let fontName = "KaushanScript-Regular"

    // Exact colors matching Android `VipiWordmarkColors` and `VipiWordmark` vector artwork.
    static let dayInk = Color(red: 0x45 / 255.0, green: 0x23 / 255.0, blue: 0x3F / 255.0)
    static let dayAccent = Color(red: 0xAB / 255.0, green: 0x50 / 255.0, blue: 0x57 / 255.0)
    static let dayDot = Color(red: 0x98 / 255.0, green: 0x63 / 255.0, blue: 0x11 / 255.0)

    static let nightInk = Color(red: 0xFF / 255.0, green: 0xF3 / 255.0, blue: 0xDE / 255.0)
    static let nightAccent = Color(red: 0xF1 / 255.0, green: 0xA9 / 255.0, blue: 0x98 / 255.0)
    static let nightDot = Color(red: 0xFF / 255.0, green: 0xC9 / 255.0, blue: 0x58 / 255.0)

    /// Matches standalone whole-word `"Vipi"` / `"vipi"` brand mentions while ignoring slugs,
    /// domains, handles, identifiers, and compound tokens (e.g. `vipi-us-ash`, `mambovipi.app`,
    /// `@vipi`, `VipiTown`, `vipi_wordmark`, `vipi.app`). Allows punctuation and possessives.
    private static let brandRegex: NSRegularExpression? = try? NSRegularExpression(
        pattern: #"(?<![A-Za-z0-9_@./-])([Vv]ipi)(?![A-Za-z0-9_-]|/|\.[A-Za-z0-9])"#,
        options: []
    )

    static func inkColor(dark: Bool) -> Color {
        dark ? nightInk : dayInk
    }

    static func accentColor(dark: Bool) -> Color {
        dark ? nightAccent : dayAccent
    }

    static func dotColor(dark: Bool) -> Color {
        dark ? nightDot : dayDot
    }

    static func isFontRegistered() -> Bool {
        UIFont(name: fontName, size: 16) != nil
    }

    static func wordmarkFont(size: CGFloat) -> Font {
        Font.custom(fontName, size: size)
    }

    static func findRanges(in text: String) -> [Range<String.Index>] {
        guard text.count >= 4, let regex = brandRegex else { return [] }
        let fullRange = NSRange(text.startIndex..<text.endIndex, in: text)
        return regex.matches(in: text, options: [], range: fullRange).compactMap { match in
            Range(match.range(at: 1), in: text)
        }
    }

    static func formatWithVipiWordmark(
        _ text: String,
        baseFontSize: CGFloat = 17,
        brandColor: Color? = nil,
        scaleFactor: CGFloat = 1.08
    ) -> AttributedString {
        var result = AttributedString(text)
        let ranges = findRanges(in: text)
        guard !ranges.isEmpty else { return result }
        let scaledSize = max(10, baseFontSize * scaleFactor)
        for range in ranges {
            guard let lower = AttributedString.Index(range.lowerBound, within: result),
                let upper = AttributedString.Index(range.upperBound, within: result)
            else { continue }
            result[lower..<upper].font = wordmarkFont(size: scaledSize)
            if let brandColor {
                result[lower..<upper].foregroundColor = brandColor
            }
        }
        return result
    }
}

/// Display greeting for Onboarding Page 1 (`"Mambo Vipi"`) rendered in signature brushed
/// wordmark typography with a guava-rose flourish stroke and amber accent dot.
struct VipiWordmarkGreeting: View {
    let text: String
    var fontSize: CGFloat = 42
    var showFlourish: Bool = true

    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let dark = colorScheme == .dark
        let ink = VipiWordmarkTypography.inkColor(dark: dark)
        let accent = VipiWordmarkTypography.accentColor(dark: dark)
        let dot = VipiWordmarkTypography.dotColor(dark: dark)

        VStack(spacing: 4) {
            Text(verbatim: text)
                .font(VipiWordmarkTypography.wordmarkFont(size: fontSize))
                .foregroundStyle(ink)
                .multilineTextAlignment(.center)
                .lineLimit(2)
                .minimumScaleFactor(0.72)

            if showFlourish {
                Canvas { context, size in
                    var flourish = Path()
                    flourish.move(to: CGPoint(x: size.width * 0.08, y: size.height * 0.35))
                    flourish.addQuadCurve(
                        to: CGPoint(x: size.width * 0.80, y: size.height * 0.25),
                        control: CGPoint(x: size.width * 0.46, y: size.height * 0.95)
                    )
                    context.stroke(
                        flourish,
                        with: .color(accent.opacity(0.85)),
                        style: StrokeStyle(lineWidth: 2.6, lineCap: .round)
                    )
                    let dotRadius: CGFloat = 2.8
                    let dotRect = CGRect(
                        x: size.width * 0.90 - dotRadius,
                        y: size.height * 0.30 - dotRadius,
                        width: dotRadius * 2,
                        height: dotRadius * 2
                    )
                    context.fill(Path(ellipseIn: dotRect), with: .color(dot))
                }
                .frame(width: 124, height: 12)
                .accessibilityHidden(true)
            }
        }
    }
}

/// Drop-in `Text` styling every standalone whole-word `"Vipi"` / `"vipi"` brand mention in
/// `KaushanScript-Regular`. Set `useBrandTint` to `false` inside filled buttons, destructive rows,
/// or colored error containers so contrast always follows the container foreground.
struct VipiBrandText: View {
    private let resolvedText: String
    var font: Font? = nil
    var baseFontSize: CGFloat = 16
    var foregroundColor: Color? = nil
    var useBrandTint: Bool = true
    var lineSpacing: CGFloat = 0
    var alignment: TextAlignment = .leading

    @Environment(\.colorScheme) private var colorScheme

    init(
        _ key: LocalizedStringKey,
        font: Font? = nil,
        baseFontSize: CGFloat = 16,
        foregroundColor: Color? = nil,
        useBrandTint: Bool = true,
        lineSpacing: CGFloat = 0,
        alignment: TextAlignment = .leading
    ) {
        self.resolvedText = Self.resolve(key)
        self.font = font
        self.baseFontSize = baseFontSize
        self.foregroundColor = foregroundColor
        self.useBrandTint = useBrandTint
        self.lineSpacing = lineSpacing
        self.alignment = alignment
    }

    init(
        verbatim text: String,
        font: Font? = nil,
        baseFontSize: CGFloat = 16,
        foregroundColor: Color? = nil,
        useBrandTint: Bool = true,
        lineSpacing: CGFloat = 0,
        alignment: TextAlignment = .leading
    ) {
        self.resolvedText = text
        self.font = font
        self.baseFontSize = baseFontSize
        self.foregroundColor = foregroundColor
        self.useBrandTint = useBrandTint
        self.lineSpacing = lineSpacing
        self.alignment = alignment
    }

    private static func resolve(_ key: LocalizedStringKey) -> String {
        let mirror = Mirror(reflecting: key)
        if let stringKey = mirror.descendant("key") as? String {
            return String(localized: String.LocalizationValue(stringKey))
        }
        return String(describing: key)
    }

    var body: some View {
        let tint: Color? =
            useBrandTint
            ? VipiWordmarkTypography.inkColor(dark: colorScheme == .dark)
            : foregroundColor
        let styled = VipiWordmarkTypography.formatWithVipiWordmark(
            resolvedText,
            baseFontSize: baseFontSize,
            brandColor: tint
        )
        let base = Text(styled)
            .lineSpacing(lineSpacing)
            .multilineTextAlignment(alignment)
        if let font, let foregroundColor {
            base.font(font).foregroundStyle(foregroundColor)
        } else if let font {
            base.font(font)
        } else if let foregroundColor {
            base.foregroundStyle(foregroundColor)
        } else {
            base
        }
    }
}
