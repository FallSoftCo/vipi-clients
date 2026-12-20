import SwiftUI
import VipiCore

/// Centered, target-language or OS-localized day-separator pill rendered when the calendar day changes.
struct TimelineDayDivider: View {
    let date: Date
    var targetLanguage: String? = nil
    var showingMeaning: Bool = false

    @Environment(\.locale) private var locale
    @Environment(\.calendar) private var calendar

    @MainActor static let maxCachedFormatters = 16
    @MainActor
    private static var formatterCache: [String: DateFormatter] = [:]
    @MainActor
    private static var formatterOrder: [String] = []

    @MainActor static var cachedFormatterCount: Int { formatterCache.count }

    @MainActor static func handleMemoryWarning() {
        formatterCache.removeAll()
        formatterOrder.removeAll()
    }

    private var label: String {
        Self.formattedDay(
            date: date,
            targetLanguage: targetLanguage,
            showingMeaning: showingMeaning,
            fallbackLocale: locale,
            calendar: calendar
        )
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
                .contentTransition(.opacity)
                .padding(.horizontal, 12)
                .padding(.vertical, 5)
                .background(VipiDesign.subdued, in: Capsule())
                .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                .vipiAnimation(VipiMotion.inkCrossfade, reduced: VipiMotion.reducedFade, value: label)
            Spacer(minLength: 0)
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
        .accessibilityIdentifier("timeline-day-divider-" + dayKey)
    }

    @MainActor
    static func formattedDay(
        date: Date,
        targetLanguage: String? = nil,
        showingMeaning: Bool = false,
        fallbackLocale: Locale,
        calendar: Calendar
    ) -> String {
        let activeLocale = TimelineDayGrouping.effectiveLocale(
            targetLanguage: targetLanguage,
            showingMeaning: showingMeaning,
            fallback: fallbackLocale
        )
        return formattedDay(date: date, locale: activeLocale, calendar: calendar)
    }

    @MainActor
    private static func formattedDay(date: Date, locale: Locale, calendar: Calendar) -> String {
        let key = "\(locale.identifier)|\(calendar.identifier)|\(calendar.timeZone.identifier)"
        let formatter: DateFormatter
        if let cached = formatterCache[key] {
            formatterOrder.removeAll { $0 == key }
            formatterOrder.append(key)
            formatter = cached
        } else {
            let created = TimelineDayGrouping.makeDayFormatter(
                locale: locale,
                calendar: calendar,
                timeZone: calendar.timeZone
            )
            if formatterCache.count >= maxCachedFormatters, let oldest = formatterOrder.first {
                formatterOrder.removeFirst()
                formatterCache.removeValue(forKey: oldest)
            }
            formatterCache[key] = created
            formatterOrder.append(key)
            formatter = created
        }
        return formatter.string(from: date)
    }
}
