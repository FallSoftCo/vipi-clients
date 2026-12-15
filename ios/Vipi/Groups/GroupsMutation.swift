import Foundation

struct GroupMutationPlan: Codable {
    let group: GroupSnapshot
    let request: UUID
    let control: UUID
    let method: String
    let suffix: String
    let fields: [String: String]
    let previous: GroupApprovedRoster?
    var titleKey: Data? = nil
    var originalDevice: UUID? = nil
    func transition(actor: UUID) throws -> GroupRosterTransition? {
        guard group.epoch < Int.max, previous?.revision != Int.max else { throw GroupsFailure.invalidResponse }
        if suffix == "/leave", let previous {
            return .init(
                actor_id: actor, action: .leave, target_id: actor, from_revision: previous.revision,
                to_revision: previous.revision + 1, server_epoch: group.epoch + 1, previous_members: previous.members,
                members: previous.members.filter { $0.user_id != actor })
        }
        if method == "PATCH", fields["encrypted_title"] != nil, let previous, let titleKey {
            return .init(
                actor_id: actor, action: .rename, target_id: actor, from_revision: previous.revision,
                to_revision: previous.revision + 1, server_epoch: group.epoch + 1, previous_members: previous.members,
                members: previous.members, title_key: titleKey)
        }
        guard suffix.hasPrefix("/members/"), let target = UUID(uuidString: String(suffix.dropFirst("/members/".count))),
            let previous
        else { return nil }
        var people = previous.members
        let action: GroupControlAction
        var role: GroupRole?
        if method == "DELETE" {
            action = .remove
            people.removeAll { $0.user_id == target }
        } else if fields["role"] == "owner" {
            action = .transfer
            people = people.map {
                .init(user_id: $0.user_id, role: $0.user_id == target ? .owner : ($0.role == .owner ? .admin : $0.role))
            }
        } else {
            action = .role
            role = fields["role"].flatMap(GroupRole.init(rawValue:))
            guard let role else { throw GroupsFailure.invalidResponse }
            people = people.map { .init(user_id: $0.user_id, role: $0.user_id == target ? role : $0.role) }
        }
        return GroupRosterTransition(
            actor_id: actor, action: action, target_id: target, from_revision: previous.revision,
            to_revision: previous.revision + 1, server_epoch: group.epoch + 1, previous_members: previous.members,
            members: people, role: role)
    }
}

struct GroupJoinApprovalPlan: Codable {
    let id: UUID
    let group: GroupSnapshot
    let change: GroupRosterTransition
    var originalDevice: UUID? = nil
}
