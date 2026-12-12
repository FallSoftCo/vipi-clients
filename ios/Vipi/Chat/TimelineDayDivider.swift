import SwiftUI
import VipiCore

/// Centered, OS-localized day-separator pill rendered when the calendar day changes between messages.
struct TimelineDayDivider: View {
    let date: Date

    @Environment(\.locale) private var locale
    @Environment(\.calendar) private var calendar

    @MainActor
    private static var formatterCache: [String: DateFormatter] = [:]

    private var label: String {
        Self.formattedDay(date: date, locale: locale, calendar: calendar)
    }

    private var dayKey: String {
        let components = calendar.dateComponents([.year, .month, .day], from: date)
        let y = components.year ?? 0
        let m = components.month ?? 0
        let d = components.day ?? 0
        return String(format: "%04d-%02d-%02d", y, m, d)
    }

    var body: some View {
        HStack {
            Spacer(minLength: 0)
            Text(label)
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.ink)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 12)
                .padding(.vertical, 5)
                .background(VipiDesign.subdued, in: Capsule())
                .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
            Spacer(minLength: 0)
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
        .accessibilityIdentifier("timeline-day-divider-" + dayKey)
    }

    @MainActor
    private static func formattedDay(date: Date, locale: Locale, calendar: Calendar) -> String {
        let key = "\(locale.identifier)|\(calendar.identifier)|\(calendar.timeZone.identifier)"
        let formatter: DateFormatter
        if let cached = formatterCache[key] {
            formatter = cached
        } else {
            let created = TimelineDayGrouping.makeDayFormatter(
                locale: locale,
                calendar: calendar,
                timeZone: calendar.timeZone
            )
            formatterCache[key] = created
            formatter = created
        }
        return formatter.string(from: date)
    }
}
