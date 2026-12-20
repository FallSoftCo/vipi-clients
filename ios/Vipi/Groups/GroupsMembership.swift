import Foundation
import VipiCore

/// Ownership: Locally authenticated group membership chain (`GroupsMembership`)
/// authorizing plaintext fanout and validating every inbound group sender.
/// Threading: All revision reads and chain transitions execute inside `MessageVault`
/// transactions; revisions advance monotonically through verified controls only.
/// Security: Treats server rosters and epochs as untrusted proposals/fences; any
/// relay member or role divergence fails closed (`unapprovedMembership`).
struct GroupApprovedPerson: Codable, Equatable, Hashable, Sendable {
    let user_id: UUID
    let role: GroupRole
    init(user_id: UUID, role: GroupRole) {
        self.user_id = user_id
        self.role = role
    }
    private struct Key: CodingKey {
        let stringValue: String
        var intValue: Int? { nil }
        init(stringValue: String) { self.stringValue = stringValue }
        init?(intValue: Int) { return nil }
    }
    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: Key.self)
        guard Set(values.allKeys.map(\.stringValue)) == ["user_id", "role"] else { throw GroupsFailure.invalidResponse }
        user_id = try values.decode(UUID.self, forKey: Key(stringValue: "user_id"))
        role = try values.decode(GroupRole.self, forKey: Key(stringValue: "role"))
    }
}
struct GroupApprovedRoster: Codable, Equatable, Sendable {
    let group_id: UUID
    let revision: Int
    let members: [GroupApprovedPerson]
    var epoch: Int? = nil

    init(group_id: UUID, revision: Int, members: [GroupApprovedPerson], epoch: Int? = nil) {
        self.group_id = group_id
        self.revision = revision
        self.members = members
        self.epoch = epoch
    }

    var effectiveEpoch: Int { epoch ?? revision }

    func contains(_ user: UUID) -> Bool { members.contains { $0.user_id == user } }
    func matches(_ snapshot: GroupSnapshot) -> Bool {
        !snapshot.isCompactSummary && snapshot.id == group_id
            && members.count == snapshot.members.count
            && Set(members) == Set(snapshot.members.map { GroupApprovedPerson(user_id: $0.id, role: $0.role) })
    }
    func validate(allowEmpty: Bool = false, maxMembers: Int = GroupsV2Policy.maxGroupMembersHardCap) throws {
        guard revision > 0, members.count <= maxMembers, Set(members.map(\.user_id)).count == members.count,
            members.filter({ $0.role == .owner }).count == (allowEmpty && members.isEmpty ? 0 : 1)
        else { throw GroupsFailure.invalidResponse }
    }
    func toV2Roster(epoch overrideEpoch: Int? = nil, maxMembers: Int = GroupsV2Policy.maxGroupMembersDefault)
        -> GroupsV2Roster
    {
        GroupsV2Roster(
            groupID: group_id.uuidString.lowercased(),
            epoch: overrideEpoch ?? effectiveEpoch,
            revision: revision,
            members: members.map {
                GroupsV2Member(
                    userID: $0.user_id.uuidString.lowercased(),
                    role: GroupsV2Role(rawValue: $0.role.rawValue) ?? .member)
            },
            maxMembers: maxMembers)
    }
    static func fromV2Roster(_ roster: GroupsV2Roster) throws -> GroupApprovedRoster {
        guard let groupID = UUID(uuidString: roster.groupID) else { throw GroupsFailure.invalidResponse }
        let people: [GroupApprovedPerson] = try roster.members.map { member in
            guard let uid = UUID(uuidString: member.userID),
                let role = GroupRole(rawValue: member.role.rawValue)
            else { throw GroupsFailure.invalidResponse }
            return GroupApprovedPerson(user_id: uid, role: role)
        }
        let result = GroupApprovedRoster(
            group_id: groupID, revision: roster.revision, members: people, epoch: roster.epoch)
        try result.validate(allowEmpty: true)
        return result
    }
}
enum GroupControlAction: String, Codable, Sendable { case add, remove, role, transfer, leave, rename, resync }
struct GroupRosterTransition: Codable, Equatable, Sendable {
    let actor_id: UUID
    let action: GroupControlAction
    let target_id: UUID
    let from_revision: Int
    let to_revision: Int
    let server_epoch: Int
    let previous_members: [GroupApprovedPerson]
    let members: [GroupApprovedPerson]
    let role: GroupRole?
    var title_key: Data? = nil
    init(
        actor_id: UUID, action: GroupControlAction, target_id: UUID, from_revision: Int, to_revision: Int,
        server_epoch: Int, previous_members: [GroupApprovedPerson], members: [GroupApprovedPerson],
        role: GroupRole? = nil, title_key: Data? = nil
    ) {
        self.actor_id = actor_id
        self.action = action
        self.target_id = target_id
        self.from_revision = from_revision
        self.to_revision = to_revision
        self.server_epoch = server_epoch
        self.previous_members = previous_members
        self.members = members
        self.role = role
        self.title_key = title_key
    }
    private struct Key: CodingKey {
        let stringValue: String
        var intValue: Int? { nil }
        init(stringValue: String) { self.stringValue = stringValue }
        init?(intValue: Int) { return nil }
    }
    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: Key.self)
        let keys = Set(values.allKeys.map(\.stringValue))
        let base: Set<String> = [
            "version", "kind", "id", "sender", "recipient", "sender_device_id", "createdAt", "group_id", "group_epoch",
            "group_message_id"
        ]
        let required: Set<String> = [
            "actor_id", "action", "target_id", "from_revision", "to_revision", "server_epoch", "previous_members",
            "members"
        ]
        let rawAction = try values.decode(String.self, forKey: Key(stringValue: "action"))
        if rawAction == "reapprove" {
            action = .resync
        } else if let parsedAction = GroupControlAction(rawValue: rawAction) {
            action = parsedAction
        } else {
            throw GroupsFailure.invalidResponse
        }
        let expected =
            required
            .union(action == .role ? ["role"] : [])
            .union(keys.contains("title_key") ? ["title_key"] : [])
        guard keys == expected || keys == expected.union(base) else { throw GroupsFailure.invalidResponse }
        actor_id = try values.decode(UUID.self, forKey: Key(stringValue: "actor_id"))
        target_id = try values.decode(UUID.self, forKey: Key(stringValue: "target_id"))
        from_revision = try values.decode(Int.self, forKey: Key(stringValue: "from_revision"))
        to_revision = try values.decode(Int.self, forKey: Key(stringValue: "to_revision"))
        server_epoch = try values.decode(Int.self, forKey: Key(stringValue: "server_epoch"))
        previous_members = try values.decode([GroupApprovedPerson].self, forKey: Key(stringValue: "previous_members"))
        members = try values.decode([GroupApprovedPerson].self, forKey: Key(stringValue: "members"))
        role = action == .role ? try values.decode(GroupRole.self, forKey: Key(stringValue: "role")) : nil
        title_key = try values.decodeIfPresent(Data.self, forKey: Key(stringValue: "title_key"))
    }

    /// Pure policy; authenticatedSender MUST come from a successfully decrypted
    /// Signal control whose identity was pinned before decryption.
    func validated(group: UUID, previous: GroupApprovedRoster, authenticatedSender: UUID) throws -> GroupApprovedRoster
    {
        try previous.validate()
        let expectedToRevision = action == .resync ? from_revision : from_revision + 1
        guard actor_id == authenticatedSender, from_revision == previous.revision, from_revision < Int.max,
            to_revision == expectedToRevision, server_epoch > 0,
            (action == .role || role == nil),
            Set(previous_members) == Set(previous.members), previous_members.count == previous.members.count
        else { throw GroupsFailure.invalidResponse }
        let next = GroupApprovedRoster(group_id: group, revision: to_revision, members: members)
        try next.validate(allowEmpty: action == .leave)
        guard previous.group_id == group, let actor = previous.members.first(where: { $0.user_id == actor_id }) else {
            throw GroupsFailure.noPermission
        }
        let before = Dictionary(uniqueKeysWithValues: previous.members.map { ($0.user_id, $0.role) })
        let after = Dictionary(uniqueKeysWithValues: members.map { ($0.user_id, $0.role) })
        var expected = before
        switch action {
        case .add:
            guard [.owner, .admin].contains(actor.role), before[target_id] == nil, after[target_id] == .member else {
                throw GroupsFailure.noPermission
            }
            expected[target_id] = .member
        case .remove:
            guard target_id != actor_id, let target = before[target_id], target != .owner,
                actor.role == .owner || (actor.role == .admin && target == .member)
            else { throw GroupsFailure.noPermission }
            expected.removeValue(forKey: target_id)
        case .role:
            guard actor.role == .owner, target_id != actor_id, let old = before[target_id], old != .owner,
                let new = after[target_id], new == role, [.member, .admin].contains(new), old != new
            else { throw GroupsFailure.noPermission }
            expected[target_id] = new
        case .transfer:
            guard actor.role == .owner, target_id != actor_id, before[target_id] != nil else {
                throw GroupsFailure.noPermission
            }
            expected[actor_id] = .admin
            expected[target_id] = .owner
        case .leave:
            guard target_id == actor_id, actor.role != .owner || before.count == 1 else {
                throw GroupsFailure.noPermission
            }
            expected.removeValue(forKey: actor_id)
        case .rename:
            guard [.owner, .admin].contains(actor.role), target_id == actor_id else {
                throw GroupsFailure.noPermission
            }
        case .resync:
            guard before[target_id] != nil else {
                throw GroupsFailure.noPermission
            }
        }
        guard expected == after else { throw GroupsFailure.invalidResponse }
        return next
    }
}

final class GroupsMembership: @unchecked Sendable {
    private let vault: MessageVault
    init(vault: MessageVault) { self.vault = vault }
    func current(_ group: UUID) throws -> GroupApprovedRoster? {
        try vault.readTransaction { try currentInTransaction(group) }
    }
    func currentInTransaction(_ group: UUID) throws -> GroupApprovedRoster? {
        try vault.get("group-approved", group.uuidString.lowercased()).map {
            try JSONDecoder().decode(GroupApprovedRoster.self, from: $0)
        }
    }
    func historyInTransaction(_ group: UUID, revision: Int) throws -> GroupApprovedRoster? {
        try vault.get("group-approved-history", group.uuidString.lowercased() + "/" + String(revision)).map {
            try JSONDecoder().decode(GroupApprovedRoster.self, from: $0)
        }
    }
    private func putInTransaction(_ roster: GroupApprovedRoster) throws {
        try roster.validate(allowEmpty: true)
        let data = try JSONEncoder().encode(roster), key = roster.group_id.uuidString.lowercased()
        let historyID = key + "/" + String(roster.revision)
        if let bytes = try vault.get("group-approved-history", historyID) {
            let prior = try JSONDecoder().decode(GroupApprovedRoster.self, from: bytes)
            guard prior.group_id == roster.group_id, prior.revision == roster.revision, prior.members == roster.members
            else {
                throw MessageJournal.Failure.conflict
            }
        }
        try vault.put("group-approved-history", historyID, data)
        try vault.put("group-approved", key, data)
    }
    /// Only the local CREATE intent can seed this; never a GET snapshot.
    func createdLocally(_ snapshot: GroupSnapshot, expectedID: UUID) throws {
        guard snapshot.id == expectedID, snapshot.members.count == 1, snapshot.members[0].id == vault.account,
            snapshot.members[0].role == .owner
        else { throw GroupsFailure.invalidResponse }
        try vault.transaction {
            guard try currentInTransaction(snapshot.id) == nil else { return }
            try putInTransaction(
                .init(
                    group_id: snapshot.id, revision: 1,
                    members: [.init(user_id: vault.account, role: .owner)],
                    epoch: snapshot.epoch))
        }
    }
    func applyInTransaction(_ change: GroupRosterTransition, group: UUID, authenticatedSender: UUID) throws {
        guard let current = try currentInTransaction(group),
            let previous = try historyInTransaction(group, revision: change.from_revision)
        else { throw GroupsFailure.retryRequiresReview }
        let next = try change.validated(group: group, previous: previous, authenticatedSender: authenticatedSender)
        if let existing = try historyInTransaction(group, revision: next.revision) {
            guard Set(existing.members) == Set(next.members) else { throw MessageJournal.Failure.conflict }
            if let titleKey = change.title_key {
                try GroupTitleCrypto.saveKeyInTransaction(
                    titleKey, epoch: max(change.server_epoch, change.to_revision), for: group, in: vault)
            }
            return  // Reissued/equivalent approved transition never rewinds state.
        }
        guard current.revision == change.from_revision else { throw GroupsFailure.retryRequiresReview }
        try putInTransaction(next)
        if let titleKey = change.title_key {
            try GroupTitleCrypto.saveKeyInTransaction(
                titleKey, epoch: max(change.server_epoch, change.to_revision), for: group, in: vault)
        }
    }
    /// Explicit bootstrap is restricted to a pending, authenticated add-self or
    /// resync control from a previously pinned inviter/member. UI must show its full
    /// roster and bind confirmation to that exact control/identity, never GET.
    func bootstrapInTransaction(
        _ change: GroupRosterTransition, group: UUID, authenticatedSender: UUID, confirmedInviter: UUID
    ) throws {
        guard try currentInTransaction(group) == nil, authenticatedSender == confirmedInviter,
            change.target_id == vault.account
        else { throw GroupsFailure.noPermission }
        switch change.action {
        case .add:
            let previous = GroupApprovedRoster(
                group_id: group, revision: change.from_revision, members: change.previous_members)
            let next = try change.validated(group: group, previous: previous, authenticatedSender: authenticatedSender)
            try putInTransaction(previous)  // Explicitly reviewed trust anchor; no network-derived authority.
            try putInTransaction(next)
        case .resync:
            let roster = GroupApprovedRoster(
                group_id: group, revision: change.from_revision, members: change.members)
            try roster.validate(allowEmpty: false)
            guard roster.contains(vault.account), roster.contains(authenticatedSender) else {
                throw GroupsFailure.noPermission
            }
            let validated = try change.validated(
                group: group, previous: roster, authenticatedSender: authenticatedSender)
            try putInTransaction(validated)
        default:
            throw GroupsFailure.noPermission
        }
        if let titleKey = change.title_key {
            try GroupTitleCrypto.saveKeyInTransaction(
                titleKey, epoch: max(change.server_epoch, change.to_revision), for: group, in: vault)
        }
    }

    /// Applies a hash-chained `VipiCore.CompactGroupControl` transition atomically inside a transaction.
    @discardableResult
    func applyCompactControlInTransaction(
        _ control: CompactGroupControl,
        currentEpoch: Int,
        maxMembers: Int = GroupsV2Policy.maxGroupMembersDefault,
        authenticatedSender: UUID,
        envelopeEpoch: Int? = nil
    ) throws -> GroupApprovedRoster {
        guard let groupID = UUID(uuidString: control.groupID) else { throw GroupsFailure.invalidResponse }
        guard let current = try currentInTransaction(groupID) else { throw GroupsFailure.retryRequiresReview }
        if current.revision >= control.toRevision, control.action != .resync {
            if let existing = try historyInTransaction(groupID, revision: control.toRevision) {
                let existingV2 = existing.toV2Roster(maxMembers: maxMembers)
                let existingHash = GroupsV2RosterHash.compute(
                    groupID: existingV2.canonicalGroupID,
                    revision: existing.revision,
                    members: existingV2.members)
                guard existingHash == control.nextRosterHash else { throw MessageJournal.Failure.conflict }
                if let tkB64 = control.titleKeyB64,
                    control.actorID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                        == authenticatedSender.uuidString.lowercased(),
                    control.action == .add || control.action == .titleRotated || control.action == .resync,
                    let senderRole = existing.members.first(where: { $0.user_id == authenticatedSender })?.role,
                    senderRole == .owner || senderRole == .admin,
                    control.epoch <= currentEpoch,
                    let tkData = Data(base64Encoded: tkB64), tkData.count == 32
                {
                    try GroupTitleCrypto.saveKeyInTransaction(
                        tkData, epoch: max(control.epoch, control.toRevision), for: groupID, in: vault)
                }
                return existing
            }
            return current
        }
        guard let previous = try historyInTransaction(groupID, revision: control.fromRevision) else {
            throw GroupsFailure.retryRequiresReview
        }
        let prevEpoch =
            previous.epoch ?? (control.action == .resync ? control.epoch : min(currentEpoch, control.epoch))
        let previousV2 = previous.toV2Roster(epoch: prevEpoch, maxMembers: maxMembers)
        let validatedV2 = try GroupsV2ControlValidator.applyCompactControl(
            currentRoster: previousV2,
            control: control,
            authenticatedSender: authenticatedSender.uuidString.lowercased(),
            envelopeEpoch: envelopeEpoch)
        let next = try GroupApprovedRoster.fromV2Roster(validatedV2)
        if let existing = try historyInTransaction(groupID, revision: next.revision) {
            guard Set(existing.members) == Set(next.members) else { throw MessageJournal.Failure.conflict }
        } else {
            guard current.revision == control.fromRevision else { throw GroupsFailure.retryRequiresReview }
            try putInTransaction(next)
        }
        if let tkB64 = control.titleKeyB64, let tkData = Data(base64Encoded: tkB64), tkData.count == 32 {
            try GroupTitleCrypto.saveKeyInTransaction(
                tkData, epoch: max(control.epoch, control.toRevision), for: groupID, in: vault)
        }
        return next
    }

    /// Returns whether a verified admin-authenticated `BootstrapRosterPacket` may establish or
    /// re-establish approved membership for `groupID`.
    /// Active members whose approved roster already includes `vault.account` at or beyond their
    /// current server `joined_epoch` unconditionally ignore bootstrap packets.
    func canAcceptBootstrapInTransaction(groupID: UUID, serverGroup: GroupSnapshot?) throws -> Bool {
        guard let existing = try currentInTransaction(groupID) else { return true }
        if !existing.contains(vault.account) { return true }
        if let serverGroup, !serverGroup.isCompactSummary,
            let selfMember = serverGroup.members.first(where: { $0.user_id == vault.account }),
            selfMember.joined_epoch > existing.effectiveEpoch
        {
            return true
        }
        return false
    }

    /// Clears active membership authorization, cursor, quarantine, skip, and Sender Key state
    /// for a departed/kicked/re-joining member while strictly preserving local message history,
    /// preferences, and title keys (`R4-P0-5`).
    static func resetAuthorizationForRejoinInTransaction(
        vault: MessageVault, core: MessagingCore, groupID: UUID
    ) throws {
        let groupKey = groupID.uuidString.lowercased()
        let prefix = groupKey + "/"
        try vault.remove("group-approved", groupKey)
        try vault.remove("group-approved-epoch", groupKey)
        try vault.remove("group-membership-conflict", groupKey)
        try vault.remove("group-last-rejection", groupKey)
        try vault.remove("group-broadcast-cursor", groupKey)
        try vault.remove("group-sk-meta", groupKey)
        try vault.remove("group-sk-count", groupKey)
        for kind in [
            "group-approved-history", "group-sk-quarantine", "group-sk-control-quarantine",
            "group-sk-skip", "group-sk-peer-gen", "group-control-outbox", "group-failed-control"
        ] {
            var before: String? = nil
            while true {
                let page = try vault.pageIDs(kind, prefix: prefix, before: before, limit: 100)
                if page.isEmpty { break }
                for key in page { try vault.remove(kind, key) }
                if page.count < 100 { break }
                before = page.last
            }
        }
        let senderKeySuffix = "/" + groupKey
        for key in try vault.ids("sender-key") where key.hasSuffix(senderKeySuffix) {
            try vault.remove("sender-key", key)
        }
        let localAddr = try GroupsV2SenderKeys.senderAddress(for: vault.account)
        try core.store.removeSenderKey(from: localAddr, distributionId: groupID)
    }

    /// Bootstraps initial local approved membership from a hash-verified `BootstrapRosterPacket`
    /// received over an authenticated pairwise Signal session from an owner/admin.
    /// Unconditionally ignores `bootstrap_roster_zlib` whenever local approved membership already
    /// includes this account for the current join epoch (ongoing updates MUST flow exclusively
    /// through authorized `CompactGroupControl` transitions), while allowing verified re-bootstrap
    /// after kick/leave → re-invite (`!existing.contains(account)` or `joined_epoch > existing.epoch`).
    @discardableResult
    func bootstrapFromPacketInTransaction(
        _ packet: BootstrapRosterPacket,
        authenticatedSender: UUID,
        serverGroup: GroupSnapshot?
    ) throws -> GroupApprovedRoster {
        let roster = try GroupApprovedRoster.fromV2Roster(packet.toRoster())
        guard roster.contains(vault.account) else { throw GroupsFailure.noPermission }
        if let existing = try currentInTransaction(roster.group_id) {
            let allowRebootstrap: Bool
            if !existing.contains(vault.account) {
                allowRebootstrap = true
            } else if let serverGroup, !serverGroup.isCompactSummary,
                let selfMember = serverGroup.members.first(where: { $0.user_id == vault.account }),
                selfMember.joined_epoch > existing.effectiveEpoch,
                packet.epoch >= selfMember.joined_epoch
            {
                allowRebootstrap = true
            } else {
                allowRebootstrap = false
            }
            guard allowRebootstrap else { return existing }
        }
        guard let serverGroup,
            !serverGroup.isCompactSummary,
            packet.epoch >= 1,
            packet.epoch == serverGroup.epoch,
            roster.matches(serverGroup),
            let serverSenderRole = serverGroup.role(for: authenticatedSender),
            serverSenderRole == .owner || serverSenderRole == .admin,
            let packetSenderRole = roster.members.first(where: { $0.user_id == authenticatedSender })?.role,
            packetSenderRole == .owner || packetSenderRole == .admin
        else {
            throw GroupsFailure.noPermission
        }
        if try currentInTransaction(roster.group_id) != nil {
            let groupKey = roster.group_id.uuidString.lowercased()
            let prefix = groupKey + "/"
            var before: String? = nil
            while true {
                let page = try vault.pageIDs("group-approved-history", prefix: prefix, before: before, limit: 100)
                if page.isEmpty { break }
                for key in page { try vault.remove("group-approved-history", key) }
                if page.count < 100 { break }
                before = page.last
            }
            try vault.remove("group-membership-conflict", groupKey)
        }
        try putInTransaction(roster)
        if let tkB64 = packet.titleKeyB64, let tkData = Data(base64Encoded: tkB64), tkData.count == 32 {
            let existingTitleRecord = try GroupTitleCrypto.loadRecordInTransaction(for: roster.group_id, in: vault)
            if existingTitleRecord == nil || existingTitleRecord!.epoch < serverGroup.epoch {
                try GroupTitleCrypto.saveKeyInTransaction(
                    tkData, epoch: serverGroup.epoch, for: roster.group_id, in: vault)
            }
        }
        return roster
    }
}
