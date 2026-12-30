import SwiftUI
import VipiCore

enum VipiDesign {
    // In narrow iPad windows the system's window controls share the leading
    // edge of the navigation bar with Back. Keep custom toolbar content trailing.
    @MainActor static func hasNarrowPadToolbar(_ width: CGFloat) -> Bool {
        if #available(iOS 26.0, *) {
            // Five 44pt actions, 16pt of spacing and 136pt of window chrome.
            return UIDevice.current.userInterfaceIdiom == .pad && (372..<600).contains(width)
        }
        return false
    }

    static let conversationWidth: CGFloat = 644
    static var accent: Color { VipiPalette.color(.action) }
    static var ink: Color { VipiPalette.color(.ink) }
    static var secondary: Color { VipiPalette.color(.secondary) }
    static var canvas: Color { VipiPalette.color(.canvas) }
    static var surface: Color { VipiPalette.color(.surface) }
    static var highlight: Color { VipiPalette.color(.action) }
    static var destructive: Color { VipiPalette.color(.failed) }
    /// Saturated crimson fill for call termination controls; guarantees >= 5.0:1 contrast with white ink in Light & Dark Mode.
    static let callEndBackground = Color(red: 0.82, green: 0.18, blue: 0.21)
    /// High-contrast destructive text distinct from soft rose primary accent in Dark Mode (>= 4.7:1 on all dark surfaces).
    static var destructiveText: Color {
        let theme = VipiPalette.activeThemeId
        return Color(
            uiColor: UIColor { traits in
                if traits.userInterfaceStyle == .dark {
                    return UIColor(red: 1.0, green: 0.48, blue: 0.45, alpha: 1)
                }
                return VipiPalette.uiColor(.failed, theme: theme).resolvedColor(with: traits)
            })
    }
    static var onHighlight: Color { VipiPalette.color(.onAction) }
    static var outgoing: Color { VipiPalette.color(.outgoing) }
    static var incomingBubble: Color { VipiPalette.color(.incoming) }
    static var outgoingBubble: Color { VipiPalette.color(.outgoing) }
    static var readIndicator: Color { VipiPalette.color(.outgoingRead) }
    static var outline: Color { VipiPalette.color(.outline) }
    static var focus: Color { VipiPalette.color(.focus) }
    static var subdued: Color { VipiPalette.color(.subdued) }
    static var separator: Color { VipiPalette.color(.separator) }
    static var practiceInk: Color { VipiPalette.color(.practiceInk) }
    static var practiceFill: Color { VipiPalette.color(.practiceFill) }
    static var spokenInk: Color { VipiPalette.color(.spokenInk) }
    static var spokenFill: Color { VipiPalette.color(.spokenFill) }
    static var waveformPlayed: Color { VipiPalette.color(.waveformPlayed) }
    static var waveformUnplayed: Color { VipiPalette.color(.waveformUnplayed) }
    static var outgoingWaveformPlayed: Color { VipiPalette.color(.outgoingWaveformPlayed) }
    static var outgoingWaveformUnplayed: Color { VipiPalette.color(.outgoingWaveformUnplayed) }
    static var bubbleBorder: Color { bubbleBorder(theme: VipiPalette.activeThemeId) }
    static func bubbleBorder(theme: VipiThemeId) -> Color {
        Color(
            uiColor: UIColor { traits in
                VipiPalette.uiColor(traits.accessibilityContrast == .high ? .outline : .separator, theme: theme)
                    .resolvedColor(with: traits)
            })
    }
    static func waveformPlayed(_ outgoing: Bool, theme: VipiThemeId = VipiPalette.activeThemeId) -> Color {
        VipiPalette.color(outgoing ? .outgoingWaveformPlayed : .waveformPlayed, theme: theme)
    }
    static func waveformUnplayed(_ outgoing: Bool, theme: VipiThemeId = VipiPalette.activeThemeId) -> Color {
        VipiPalette.color(outgoing ? .outgoingWaveformUnplayed : .waveformUnplayed, theme: theme)
    }
    static func messageInk(_ outgoing: Bool) -> Color { VipiPalette.color(outgoing ? .outgoingInk : .ink) }
    static func messageSecondary(_ outgoing: Bool) -> Color {
        VipiPalette.color(outgoing ? .outgoingSecondary : .secondary)
    }
    static func messageRead(_ outgoing: Bool) -> Color { VipiPalette.color(outgoing ? .outgoingRead : .read) }
    static func messageFailure(_ outgoing: Bool) -> Color { VipiPalette.color(outgoing ? .outgoingFailed : .failed) }
}

/// Shared approved wordmark artwork, rendered from the bundled original vector.
struct VipiMark: View {
    var size: CGFloat = 42
    var accessibleName: String?
    var body: some View {
        Image("VipiWordmark")
            .resizable().renderingMode(.original).aspectRatio(contentMode: .fit)
            .environment(\.layoutDirection, .leftToRight)
            .frame(width: size, height: size)
            .accessibilityLabel(Text(verbatim: accessibleName ?? ""))
            .accessibilityHidden(accessibleName == nil)
    }
}

struct PrimaryButton: View {
    let title: LocalizedStringKey
    var verbatimTitle: String? = nil
    var busy = false
    let action: () -> Void

    init(title: LocalizedStringKey, busy: Bool = false, action: @escaping () -> Void) {
        self.title = title
        self.verbatimTitle = nil
        self.busy = busy
        self.action = action
    }

    init(verbatimTitle: String, busy: Bool = false, action: @escaping () -> Void) {
        self.title = ""
        self.verbatimTitle = verbatimTitle
        self.busy = busy
        self.action = action
    }

    private var renderedTitle: Text {
        if let verbatimTitle {
            if !VipiWordmarkTypography.findRanges(in: verbatimTitle).isEmpty {
                return Text(
                    VipiWordmarkTypography.formatWithVipiWordmark(
                        verbatimTitle,
                        baseFontSize: 17,
                        brandColor: nil
                    )
                )
            }
            return Text(verbatim: verbatimTitle)
        }
        let mirror = Mirror(reflecting: title)
        if let stringKey = mirror.descendant("key") as? String, !stringKey.contains("%") {
            let localized = String(localized: String.LocalizationValue(stringKey))
            if !VipiWordmarkTypography.findRanges(in: localized).isEmpty {
                return Text(
                    VipiWordmarkTypography.formatWithVipiWordmark(
                        localized,
                        baseFontSize: 17,
                        brandColor: nil
                    )
                )
            }
        }
        return Text(title)
    }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 10) {
                if busy { ProgressView().tint(VipiDesign.onHighlight) }
                renderedTitle
                    .font(.body.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
                if !busy {
                    Image(systemName: "arrow.right").flipsForRightToLeftLayoutDirection(true).font(
                        .body.weight(.medium))
                }
            }.frame(maxWidth: .infinity).padding(.vertical, 17)
                .frame(minHeight: 48).contentShape(Rectangle())
                .foregroundStyle(VipiDesign.onHighlight)
                .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 16))
        }
        .buttonStyle(VipiPressStyle(scale: NavigationMotionMath.primaryPressScale))
        .disabled(busy)
    }
}

struct IntroHeading: View {
    @Environment(\.locale) private var locale
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    let title: LocalizedStringKey
    let detail: LocalizedStringKey
    var showsDetail = true
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(title).font(.largeTitle.weight(.bold)).lineSpacing(1).fixedSize(horizontal: false, vertical: true)
            if showsDetail {
                Text(detail).font(.body).foregroundStyle(VipiDesign.secondary).lineSpacing(4).fixedSize(
                    horizontal: false, vertical: true)
            }
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}
