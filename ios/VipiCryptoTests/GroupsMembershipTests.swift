import Foundation
import XCTest
@testable import Vipi

final class GroupsMembershipTests: XCTestCase {
    func testSharedAuthenticatedMembershipFixtures() throws {
        let url = try XCTUnwrap(
            Bundle(for: Self.self).url(forResource: "groups-membership-cases", withExtension: "json"))
        let root = try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as! [String: Any]
        let decoder = JSONDecoder()
        for fixture in root["cases"] as! [[String: Any]] {
            let name = fixture["name"] as! String
            do {
                guard fixture["identity_pinned"] as? Bool == true else { throw GroupsFailure.identityChanged }
                let group = UUID(uuidString: fixture["group_id"] as! String)!
                let previous = try decoder.decode(
                    [GroupApprovedPerson].self, from: JSONSerialization.data(withJSONObject: fixture["previous"]!))
                let approved = GroupApprovedRoster(
                    group_id: group, revision: fixture["revision"] as! Int, members: previous)
                let transition = try decoder.decode(
                    GroupRosterTransition.self, from: JSONSerialization.data(withJSONObject: fixture["control"]!))
                let next = try transition.validated(
                    group: group, previous: approved,
                    authenticatedSender: UUID(uuidString: fixture["authenticated_actor"] as! String)!)
                XCTAssertNil(fixture["error"], name)
                XCTAssertEqual(next.revision, approved.revision + 1, name)
                XCTAssertEqual(Set(next.members), Set(transition.members), name)
            } catch { XCTAssertNotNil(fixture["error"], "Unexpected rejection: \(name): \(error)") }
        }
    }
    func testSelectionCountsCreatorAndCannotSelectSelf() throws {
        let account = UUID(), people = (0..<15).map { _ in UUID() }
        var selected = Set<UUID>()
        for person in people { selected = try GroupSelection.toggled(person, in: selected, account: account) }
        XCTAssertEqual(selected.count, 15)
        XCTAssertThrowsError(try GroupSelection.toggled(UUID(), in: selected, account: account))
        XCTAssertThrowsError(try GroupSelection.toggled(account, in: [], account: account))
        XCTAssertEqual(try GroupSelection.toggled(people[0], in: selected, account: account).count, 14)
    }
    func testRelayMemberAndRoleChangesNeverMatchApprovedRoster() {
        let account = UUID(), peer = UUID(), group = UUID()
        let approved = GroupApprovedRoster(
            group_id: group, revision: 1, members: [.init(user_id: account, role: .owner)])
        let snapshot = GroupSnapshot(
            id: group, title: "Friends", epoch: 99, state: "active",
            members: [
                .init(
                    user_id: account, display_name: "A", username: "aaa", role: .owner, joined_epoch: 1,
                    device_id: UUID()),
                .init(
                    user_id: peer, display_name: "B", username: "bbb", role: .member, joined_epoch: 99,
                    device_id: UUID())
            ], invitations: [])
        XCTAssertFalse(approved.matches(snapshot))
        XCTAssertFalse(approved.contains(peer))
    }
}
