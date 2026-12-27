import Foundation
import VipiCore

/// Authorizes direct-invitation joins into Groups v2 `CompactGroupControl(ADD)` transitions
/// without weakening fail-closed roster verification against a compromised relay.
///
/// Security invariant: an owner/admin only advances `group-approved` for newly added `.member`
/// users who were explicitly invited by this account (persisted in `group-invited-peers` or
/// observed in the cached snapshot's `invitations` with `invited_by == account`), or when the
/// owner/admin explicitly invokes `resyncMemberV2` for a single target user. Removals, role
/// changes, or uninvited extra users always fail closed and return `nil`.
enum GroupsV2InviteAuth {
    static let invitedPeersKind = "group-invited-peers"

    private static func inviteKey(groupID: UUID, userID: UUID) -> String {
        "\(groupID.uuidString.lowercased())/\(userID.uuidString.lowercased())"
    }

    static func recordAuthorizedInviteInTransaction(
        _ vault: MessageVault,
        groupID: UUID,
        userID: UUID
    ) throws {
        try vault.put(invitedPeersKind, inviteKey(groupID: groupID, userID: userID), Data([1]))
    }

    static func recordAuthorizedInvitesFromSnapshotInTransaction(
        _ vault: MessageVault,
        snapshot: GroupSnapshot,
        account: UUID
    ) throws {
        guard !snapshot.isCompactSummary else { return }
        for invitation in snapshot.invitations where invitation.invited_by == account {
            try recordAuthorizedInviteInTransaction(vault, groupID: snapshot.id, userID: invitation.user_id)
        }
    }

    static func authorizedInvitedPeersInTransaction(
        _ vault: MessageVault,
        groupID: UUID
    ) throws -> Set<UUID> {
        let prefix = groupID.uuidString.lowercased() + "/"
        var result = Set<UUID>()
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(invitedPeersKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for key in page {
                let rawID = String(key.dropFirst(prefix.count))
                if let uid = UUID(uuidString: rawID) {
                    result.insert(uid)
                }
            }
            if page.count < 100 { break }
            before = page.last
        }
        return result
    }

    static func clearAuthorizedInviteInTransaction(
        _ vault: MessageVault,
        groupID: UUID,
        userID: UUID
    ) throws {
        try vault.remove(invitedPeersKind, inviteKey(groupID: groupID, userID: userID))
    }

    /// Reconciles authorized direct-invite joiners into local `group-approved` and returns a
    /// durable `PendingV2ControlOutboxRecord` to broadcast to existing members.
    /// Returns `nil` when already synchronized, not an owner/admin, or any server delta is unauthorized.
    static func reconcileAuthorizedInviteJoinersInTransaction(
        vault: MessageVault,
        membership: GroupsMembership,
        senderKeys: GroupsV2SenderKeys,
        group: GroupSnapshot,
        account: UUID,
        cachedSnapshot: GroupSnapshot? = nil,
        explicitTarget: UUID? = nil,
        nowMs: Int64
    ) throws -> PendingV2ControlOutboxRecord? {
        guard group.isV2, !group.isCompactSummary, !group.members.isEmpty else { return nil }
        guard let approved = try membership.currentInTransaction(group.id) else { return nil }
        guard let selfMember = approved.members.first(where: { $0.user_id == account }),
            selfMember.role == .owner || selfMember.role == .admin
        else { return nil }
        guard !approved.matches(group) else { return nil }

        let approvedRoles = Dictionary(uniqueKeysWithValues: approved.members.map { ($0.user_id, $0.role) })
        let serverRoles = Dictionary(uniqueKeysWithValues: group.members.map { ($0.user_id, $0.role) })
        // Fail closed on any removal or role mutation relative to local approved state.
        for (uid, role) in approvedRoles {
            guard serverRoles[uid] == role else { return nil }
        }
        let addedIDs = Set(serverRoles.keys).subtracting(approvedRoles.keys)
        guard !addedIDs.isEmpty else { return nil }

        var authorized = try authorizedInvitedPeersInTransaction(vault, groupID: group.id)
        if let cachedSnapshot, !cachedSnapshot.isCompactSummary {
            for inv in cachedSnapshot.invitations where inv.invited_by == account {
                authorized.insert(inv.user_id)
            }
        }
        if let explicitTarget {
            authorized.insert(explicitTarget)
        }
        for uid in addedIDs {
            guard serverRoles[uid] == .member, authorized.contains(uid) else {
                return nil
            }
        }

        let gid = group.id.uuidString.lowercased()
        let addedMembers = addedIDs.sorted { $0.uuidString < $1.uuidString }.map {
            GroupsV2Member(userID: $0.uuidString.lowercased(), role: .member)
        }
        let prevV2 = approved.toV2Roster(
            epoch: approved.epoch ?? group.epoch, maxMembers: group.effectiveMaxMembers)
        let nextMembers = (prevV2.members + addedMembers).sorted {
            $0.canonicalUserID < $1.canonicalUserID
        }
        let nextRev = approved.revision + 1
        let titleKeyB64 = try GroupTitleCrypto.loadRecordInTransaction(for: group.id, in: vault)?
            .key.base64EncodedString()
        let control = CompactGroupControl(
            groupID: gid,
            action: .add,
            epoch: group.epoch,
            fromRevision: approved.revision,
            toRevision: nextRev,
            prevRosterHash: GroupsV2RosterHash.compute(
                groupID: prevV2.canonicalGroupID, revision: prevV2.revision, members: prevV2.members),
            nextRosterHash: GroupsV2RosterHash.compute(
                groupID: gid, revision: nextRev, members: nextMembers),
            delta: CompactGroupControlDelta(added: addedMembers),
            actorID: account.uuidString.lowercased(),
            titleKeyB64: titleKeyB64,
            rotateSenderKey: false)

        _ = try membership.applyCompactControlInTransaction(
            control,
            currentEpoch: group.epoch,
            maxMembers: group.effectiveMaxMembers,
            authenticatedSender: account)
        try senderKeys.markBootstrapNeededPeersInTransaction(groupID: group.id, peerIDs: addedIDs)
        for uid in addedIDs {
            try clearAuthorizedInviteInTransaction(vault, groupID: group.id, userID: uid)
        }
        let record = PendingV2ControlOutboxRecord(
            id: UUID(),
            groupID: group.id,
            control: control,
            newJoinerIDs: Array(addedIDs),
            createdAtMs: nowMs)
        let outboxKey = GroupsV2CryptoWorker.controlOutboxKey(
            groupID: record.groupID, toRevision: record.control.toRevision, recordID: record.id)
        try vault.put(GroupsV2CryptoWorker.controlOutboxKind, outboxKey, JSONEncoder().encode(record))
        return record
    }
}
