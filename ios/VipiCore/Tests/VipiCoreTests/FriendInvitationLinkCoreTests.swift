import Foundation
import VipiCore
import XCTest

final class FriendInvitationLinkCoreTests: XCTestCase {
    func testAcceptsCanonicalUniversalAndCustomSchemeInviteLinks() throws {
        let valid = [
            "https://api.mambovipi.app/invite/alice_123",
            "HTTPS://API.MAMBOVIPI.APP/invite/Alice_123",
            "https://api.mambovipi.app/invite/alice_123/",
            "https://api.mambovipi.app/invite/alice_123?fbclid=IwAR12345&utm_source=ig",
            "https://api.mambovipi.app/invite/alice_123/?igsh=abc123#section",
            "https://mambovipi.app/invite/alice_123",
            "HTTPS://MAMBOVIPI.APP/invite/Alice_123/",
            "co.fallsoft.vipi://invite/alice_123",
            "CO.FALLSOFT.VIPI://INVITE/Alice_123?utm_medium=share",
            "co.fallsoft.vipi://invite/bob"
        ]
        for raw in valid {
            let url = try XCTUnwrap(URL(string: raw))
            XCTAssertNotNil(FriendInvitationLink.username(in: url), raw)
        }
        XCTAssertEqual(
            FriendInvitationLink.username(
                in: try XCTUnwrap(URL(string: "HTTPS://API.MAMBOVIPI.APP/invite/Alice_123/?fbclid=IwAR99#top"))),
            "alice_123")
    }

    func testRejectsReservedMalformedAndOversizedInviteLinks() throws {
        let invalid = [
            "https://api.mambovipi.app/invite/vipi",
            "https://api.mambovipi.app/invite/admin",
            "https://api.mambovipi.app/invite/support",
            "https://api.mambovipi.app/invite/join",
            "https://api.mambovipi.app/invite/group",
            "https://api.mambovipi.app/invite/ab",
            "https://api.mambovipi.app/invite/1alice",
            "https://api.mambovipi.app/invite/alice/extra",
            "https://api.mambovipi.app:443/invite/alice",
            "https://user@api.mambovipi.app/invite/alice",
            "https://evil.example/invite/alice",
            "http://api.mambovipi.app/invite/alice",
            "https://api.mambovipi.app/invite/join/" + String(repeating: "a", count: 43),
            "https://api.mambovipi.app/invite/" + String(repeating: "a", count: 140)
        ]
        for raw in invalid {
            let url = try XCTUnwrap(URL(string: raw))
            XCTAssertNil(FriendInvitationLink.username(in: url), raw)
        }
    }

    func testActiveRitualWindowFollowsMorningAndGoodnightBoundaries() {
        let utc = "UTC"
        let baseDayMs: Int64 = 1_767_225_600_000  // 2026-01-01 00:00:00 UTC
        let minuteMs: Int64 = 60_000

        XCTAssertEqual(
            DailyRitualMomentPolicy.activeRitualWindow(nowMs: baseDayMs + 10 * minuteMs, localZoneId: utc),
            .goodnight
        )
        XCTAssertEqual(
            DailyRitualMomentPolicy.activeRitualWindow(nowMs: baseDayMs + 300 * minuteMs, localZoneId: utc),
            .morning
        )
        XCTAssertEqual(
            DailyRitualMomentPolicy.activeRitualWindow(nowMs: baseDayMs + 780 * minuteMs, localZoneId: utc),
            .dissolved
        )
        XCTAssertEqual(
            DailyRitualMomentPolicy.activeRitualWindow(nowMs: baseDayMs + 1_200 * minuteMs, localZoneId: utc),
            .goodnight
        )
    }
}
