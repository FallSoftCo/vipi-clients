import Foundation

/// Pure calendar-day separator grouping and OS-localized relative date formatting for chat timelines.
public enum TimelineDayGrouping: Sendable {
    public static func shouldShowDivider(
        for date: Date,
        previous: Date?,
        calendar: Calendar = .current
    ) -> Bool {
        guard let previous else { return true }
        return !calendar.isDate(date, inSameDayAs: previous)
    }

    public static func dividerIDs<Item, ID: Hashable>(
        for items: [Item],
        id: (Item) -> ID,
        date: (Item) -> Date,
        calendar: Calendar = .current
    ) -> Set<ID> {
        var result: Set<ID> = []
        var previousDate: Date?
        for item in items {
            let currentDate = date(item)
            if shouldShowDivider(for: currentDate, previous: previousDate, calendar: calendar) {
                result.insert(id(item))
            }
            previousDate = currentDate
        }
        return result
    }

    public static func makeDayFormatter(
        locale: Locale = .current,
        calendar: Calendar = .current,
        timeZone: TimeZone? = nil
    ) -> DateFormatter {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.calendar = calendar
        if let timeZone {
            formatter.timeZone = timeZone
        }
        formatter.dateStyle = .medium
        formatter.timeStyle = .none
        formatter.doesRelativeDateFormatting = true
        return formatter
    }

    public static func effectiveLocale(
        targetLanguage: String?,
        showingMeaning: Bool,
        fallback: Locale = .current
    ) -> Locale {
        guard !showingMeaning else { return fallback }
        return AmbientChromeLocale.locale(for: targetLanguage, fallback: fallback)
    }

    public static func dayLabel(
        for date: Date,
        locale: Locale = .current,
        calendar: Calendar = .current,
        timeZone: TimeZone? = nil
    ) -> String {
        makeDayFormatter(locale: locale, calendar: calendar, timeZone: timeZone).string(from: date)
    }

    public static func dayLabel(
        for date: Date,
        targetLanguage: String?,
        showingMeaning: Bool,
        fallbackLocale: Locale = .current,
        calendar: Calendar = .current,
        timeZone: TimeZone? = nil
    ) -> String {
        let activeLocale = effectiveLocale(
            targetLanguage: targetLanguage,
            showingMeaning: showingMeaning,
            fallback: fallbackLocale
        )
        return dayLabel(for: date, locale: activeLocale, calendar: calendar, timeZone: timeZone)
    }
}
