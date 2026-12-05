import Foundation
import VipiCore
import XCTest

final class FriendInvitationLinkCoreTests: XCTestCase {
    func testAcceptsCanonicalUniversalAndCustomSchemeInviteLinks() throws {
        let valid = [
            "https://api.mambovipi.app/invite/alice_123",
            "HTTPS://API.MAMBOVIPI.APP/invite/Alice_123",
            "co.fallsoft.vipi://invite/alice_123",
            "co.fallsoft.vipi://invite/bob"
        ]
        for raw in valid {
            let url = try XCTUnwrap(URL(string: raw))
            XCTAssertNotNil(FriendInvitationLink.username(in: url), raw)
        }
        XCTAssertEqual(
            FriendInvitationLink.username(in: try XCTUnwrap(URL(string: "HTTPS://API.MAMBOVIPI.APP/invite/Alice_123"))),
            "alice_123")
    }

    func testRejectsReservedMalformedParameterizedAndOversizedInviteLinks() throws {
        let invalid = [
            "https://api.mambovipi.app/invite/vipi",
            "https://api.mambovipi.app/invite/admin",
            "https://api.mambovipi.app/invite/support",
            "https://api.mambovipi.app/invite/ab",
            "https://api.mambovipi.app/invite/1alice",
            "https://api.mambovipi.app/invite/alice?next=1",
            "https://api.mambovipi.app/invite/alice#frag",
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
