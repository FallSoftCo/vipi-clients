import SwiftUI
import VipiCore

/// Whisper-quiet contextual Daily Ritual strip mounted on **Floor `0` (Chat Floor)** directly
/// below the low sight-line Living Horizon strip and above the list of chats.
public struct Floor0ContextualRitualStripView: View {
    public let moment: DailyRitualContextualMoment
    public let onSendMoment: (DailyRitualContextualMoment) -> Void
    public let onDismissMoment: (String) -> Void
    @Environment(\.colorScheme) private var colorScheme

    public init(
        moment: DailyRitualContextualMoment,
        onSendMoment: @escaping (DailyRitualContextualMoment) -> Void,
        onDismissMoment: @escaping (String) -> Void
    ) {
        self.moment = moment
        self.onSendMoment = onSendMoment
        self.onDismissMoment = onDismissMoment
    }

    public var body: some View {
        let isNight = moment.kind == .goodnightLantern
        let surfaceIsDark = colorScheme == .dark
        let useDarkPalette = surfaceIsDark || isNight
        let bgColors: [Color] = {
            switch moment.kind {
            case .morningSunrise:
                return surfaceIsDark
                    ? [Color(red: 0.204, green: 0.133, blue: 0.141), Color(red: 0.267, green: 0.169, blue: 0.157)]
                    : [Color(red: 0.992, green: 0.949, blue: 0.894), Color(red: 0.976, green: 0.902, blue: 0.831)]
            case .goodnightLantern:
                return [Color(red: 0.141, green: 0.106, blue: 0.173), Color(red: 0.212, green: 0.153, blue: 0.239)]
            case .onMyWay:
                return surfaceIsDark
                    ? [Color(red: 0.118, green: 0.165, blue: 0.137), Color(red: 0.157, green: 0.220, blue: 0.184)]
                    : [Color(red: 0.953, green: 0.961, blue: 0.933), Color(red: 0.918, green: 0.937, blue: 0.890)]
            }
        }()
        let inkColor =
            useDarkPalette
            ? Color(red: 0.992, green: 0.953, blue: 0.902) : Color(red: 0.137, green: 0.090, blue: 0.125)
        let subColor =
            useDarkPalette
            ? Color(red: 0.843, green: 0.769, blue: 0.812) : Color(red: 0.420, green: 0.325, blue: 0.369)
        let pillFill: Color = {
            switch moment.kind {
            case .morningSunrise:
                return surfaceIsDark
                    ? Color(red: 0.890, green: 0.451, blue: 0.322)
                    : Color(red: 0.761, green: 0.302, blue: 0.235)
            case .goodnightLantern: return Color(red: 0.949, green: 0.710, blue: 0.384)
            case .onMyWay:
                return surfaceIsDark
                    ? Color(red: 0.553, green: 0.710, blue: 0.604)
                    : Color(red: 0.278, green: 0.412, blue: 0.325)
            }
        }()
        let pillInk =
            useDarkPalette
            ? Color(red: 0.122, green: 0.086, blue: 0.141) : Color(red: 1.0, green: 0.988, blue: 0.969)
        let borderColor: Color = {
            if isNight {
                return Color(red: 0.949, green: 0.710, blue: 0.384).opacity(0.26)
            } else if surfaceIsDark && moment.kind == .morningSunrise {
                return Color(red: 0.890, green: 0.451, blue: 0.322).opacity(0.30)
            } else if surfaceIsDark {
                return Color(red: 0.553, green: 0.710, blue: 0.604).opacity(0.28)
            } else {
                return Color(red: 0.231, green: 0.141, blue: 0.188).opacity(0.12)
            }
        }()
        let spec = DailyRitualProceduralCatalog.resolve(
            sceneId: moment.sceneId,
            fallbackKind: moment.ritualKind ?? .morning
        )

        let ritualBadge = DailyRitualCanvasView(spec: spec)
            .frame(width: 36, height: 36)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(borderColor, lineWidth: 1)
            )
        let promptBlock = VStack(alignment: .leading, spacing: 2) {
            Text(promptText(isNight: isNight))
                .font(.system(size: 13.5, weight: .medium, design: .serif))
                .foregroundStyle(inkColor)
                .lineLimit(2)
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
            if let abroad = moment.abroadClockLabel, !abroad.isEmpty {
                Text(verbatim: abroad)
                    .font(.system(size: 11))
                    .foregroundStyle(subColor)
                    .lineLimit(1)
            }
        }
        let ctaButton = Button {
            VipiHaptics.selectionChanged()
            onSendMoment(moment)
        } label: {
            Text(ctaText)
                .font(.system(size: 12, weight: .semibold, design: .rounded))
                .foregroundStyle(pillInk)
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)
                .padding(.horizontal, 11)
                .padding(.vertical, 7)
                .background(pillFill, in: Capsule())
                .frame(minWidth: 44, minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
        .layoutPriority(1)
        let dismissButton = Button {
            VipiHaptics.selectionChanged()
            onDismissMoment(moment.momentKey)
        } label: {
            Image(systemName: "xmark")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(subColor)
                .frame(width: 44, height: 44)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(String(localized: "Dismiss daily greeting")))

        ViewThatFits(in: .horizontal) {
            HStack(spacing: 8) {
                ritualBadge
                promptBlock
                Spacer(minLength: 4)
                ctaButton
                dismissButton
            }
            .padding(.leading, 10)
            .padding(.trailing, 4)
            .padding(.vertical, 8)

            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    ritualBadge
                    promptBlock
                        .frame(maxWidth: .infinity, alignment: .leading)
                    dismissButton
                }
                HStack {
                    Spacer(minLength: 44)
                    ctaButton
                }
            }
            .padding(.leading, 10)
            .padding(.trailing, 4)
            .padding(.vertical, 8)
        }
        .background(LinearGradient(colors: bgColors, startPoint: .leading, endPoint: .trailing))
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(borderColor, lineWidth: 1)
        )
        .accessibilityIdentifier("floor0-contextual-ritual-strip")
    }

    private func promptText(isNight: Bool) -> String {
        if !moment.peerSenderNames.isEmpty {
            let joined = moment.peerSenderNames.joined(separator: ", ")
            if isNight {
                return String(format: String(localized: "%1$@ lit a goodnight lantern"), joined)
            }
            return String(format: String(localized: "%1$@ shared morning warmth"), joined)
        }
        switch moment.kind {
        case .morningSunrise:
            return String(localized: "Good morning to your circle")
        case .goodnightLantern:
            return String(localized: "Light a quiet evening lantern")
        case .onMyWay:
            return String(localized: "Heading out across town?")
        }
    }

    private var ctaText: String {
        switch moment.kind {
        case .morningSunrise:
            return String(localized: "Good morning")
        case .goodnightLantern:
            return String(localized: "Goodnight lantern")
        case .onMyWay:
            return String(localized: "On my way")
        }
    }
}
