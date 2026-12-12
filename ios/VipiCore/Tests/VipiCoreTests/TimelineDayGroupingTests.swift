import Foundation
import VipiCore
import XCTest

final class TimelineDayGroupingTests: XCTestCase {
    func testDividerAppearsOnFirstMessageAndCalendarDayChangesOnly() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(secondsFromGMT: 0))

        let dayOneMorning = try XCTUnwrap(
            calendar.date(from: DateComponents(year: 2026, month: 12, day: 10, hour: 9, minute: 0))
        )
        let dayOneNight = try XCTUnwrap(
            calendar.date(from: DateComponents(year: 2026, month: 12, day: 10, hour: 23, minute: 59))
        )
        let dayTwoMidnight = try XCTUnwrap(
            calendar.date(from: DateComponents(year: 2026, month: 12, day: 11, hour: 0, minute: 1))
        )
        let dayTwoAfternoon = try XCTUnwrap(
            calendar.date(from: DateComponents(year: 2026, month: 12, day: 11, hour: 15, minute: 30))
        )
        let dayFour = try XCTUnwrap(
            calendar.date(from: DateComponents(year: 2026, month: 12, day: 13, hour: 10, minute: 0))
        )

        let items: [(id: String, date: Date)] = [
            ("m1", dayOneMorning),
            ("m2", dayOneNight),
            ("m3", dayTwoMidnight),
            ("m4", dayTwoAfternoon),
            ("m5", dayFour)
        ]

        let dividers = TimelineDayGrouping.dividerIDs(
            for: items,
            id: \.id,
            date: \.date,
            calendar: calendar
        )
        XCTAssertEqual(dividers, ["m1", "m3", "m5"])
        XCTAssertTrue(TimelineDayGrouping.dividerIDs(for: [(id: String, date: Date)](), id: \.id, date: \.date).isEmpty)
    }

    func testLocalizedDayLabelSupportsRelativeAndAbsoluteFormatting() {
        let calendar = Calendar(identifier: .gregorian)
        let now = Date()
        let yesterday = calendar.date(byAdding: .day, value: -1, to: now)!
        let tenDaysAgo = calendar.date(byAdding: .day, value: -10, to: now)!

        let enLocale = Locale(identifier: "en_US")
        XCTAssertEqual(TimelineDayGrouping.dayLabel(for: now, locale: enLocale, calendar: calendar), "Today")
        XCTAssertEqual(TimelineDayGrouping.dayLabel(for: yesterday, locale: enLocale, calendar: calendar), "Yesterday")

        let pastLabel = TimelineDayGrouping.dayLabel(for: tenDaysAgo, locale: enLocale, calendar: calendar)
        XCTAssertFalse(pastLabel.isEmpty)
        XCTAssertNotEqual(pastLabel, "Today")
        XCTAssertNotEqual(pastLabel, "Yesterday")

        let esLocale = Locale(identifier: "es_ES")
        let esToday = TimelineDayGrouping.dayLabel(for: now, locale: esLocale, calendar: calendar)
        XCTAssertFalse(esToday.isEmpty)
        XCTAssertNotEqual(esToday, "Today")
    }
}
