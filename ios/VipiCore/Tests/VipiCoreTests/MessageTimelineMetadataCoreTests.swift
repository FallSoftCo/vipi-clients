import Foundation
import VipiCore
import XCTest

final class MessageTimelineMetadataCoreTests: XCTestCase {
    func testGroupsSameDayMessagesWithinFiveMinutesAndShowsBoundaries() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(secondsFromGMT: 0))
        let base = try XCTUnwrap(
            calendar.date(from: DateComponents(year: 2026, month: 6, day: 10, hour: 14, minute: 0)))
        let twoMinutesLater = base.addingTimeInterval(120)
        let fiveMinutesLater = base.addingTimeInterval(300)
        let nextDay = base.addingTimeInterval(86_400)

        XCTAssertNotNil(MessageTimelineMetadata.timeLabel(for: base, previous: nil, now: base, calendar: calendar))
        XCTAssertNil(
            MessageTimelineMetadata.timeLabel(for: twoMinutesLater, previous: base, now: base, calendar: calendar))
        XCTAssertNotNil(
            MessageTimelineMetadata.timeLabel(for: fiveMinutesLater, previous: base, now: base, calendar: calendar))
        XCTAssertNotNil(
            MessageTimelineMetadata.timeLabel(for: nextDay, previous: base, now: base, calendar: calendar))
    }

    func testFriendDeliveryStateVisibilityFollowsChronologyRules() {
        XCTAssertTrue(MessageTimelineMetadata.showsFriendState("imported", outgoing: false, latestOutgoing: false))
        XCTAssertTrue(MessageTimelineMetadata.showsFriendState("imported", outgoing: true, latestOutgoing: false))
        XCTAssertFalse(MessageTimelineMetadata.showsFriendState("delivered", outgoing: false, latestOutgoing: true))
        XCTAssertFalse(MessageTimelineMetadata.showsFriendState("delivered", outgoing: true, latestOutgoing: false))
        XCTAssertFalse(MessageTimelineMetadata.showsFriendState("accepted", outgoing: true, latestOutgoing: false))
        XCTAssertTrue(MessageTimelineMetadata.showsFriendState("delivered", outgoing: true, latestOutgoing: true))
        XCTAssertTrue(MessageTimelineMetadata.showsFriendState("accepted", outgoing: true, latestOutgoing: true))
        for abnormal in ["queued", "failed", "expired", "read"] {
            XCTAssertTrue(MessageTimelineMetadata.showsFriendState(abnormal, outgoing: true, latestOutgoing: false))
        }
    }
}
