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
}
