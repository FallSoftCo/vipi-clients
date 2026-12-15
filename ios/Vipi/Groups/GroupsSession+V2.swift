import Foundation
import VipiCore

extension GroupsSession {
    var supportsV2: Bool { negotiatedProtocolVersion >= GroupProtocolNegotiation.protocolV2 }
    var defaultMaxMembers: Int {
        supportsV2 ? GroupsV2Policy.maxGroupMembersDefault : GroupsUpgrade.maximumPeople
    }

    func receivedSKDM(_ item: GroupIncoming) throws {
        guard !closed else { throw CancellationError() }
        let recovered = try v2.receiveIncomingSKDM(item, group: snapshot(item.group_id))
        revision += 1
        for msg in recovered where msg.features?.reaction == nil && msg.delivery == .received {
            for callback in Array(arrivals.values) { callback(msg) }
        }
    }

    @discardableResult
    func setPushLevel(_ groupID: UUID, level: GroupPushLevel) async -> Bool {
        await perform {
            let reply = try await api.setPushLevel(groupID: groupID, level: level)
            let resolved = GroupPushLevel(rawValue: reply.push_level) ?? level
            try store.updatePreferences(groupID) { $0.muted = (resolved == .muted) }
            if var current = snapshot(groupID) {
                current.push_level = resolved.rawValue
                try put(current)
            } else {
                revision += 1
            }
            return true
        } ?? false
    }

    @discardableResult
    func approvePendingJoinRequests(_ group: GroupSnapshot, requestIDs: [UUID]) async -> Bool {
        guard !requestIDs.isEmpty else { return false }
        return await perform {
            let unique = Array(Set(requestIDs)).sorted { $0.uuidString < $1.uuidString }
            var current = group
            var allApprovedUserIDs = Set<UUID>()
            for start in stride(from: 0, to: unique.count, by: GroupsAPI.maxJoinRequestApproveBatch) {
                let end = min(start + GroupsAPI.maxJoinRequestApproveBatch, unique.count)
                let batch = Array(unique[start..<end])
                let priorMemberIDs = Set(current.members.map(\.user_id))
                let updated = try await api.approveJoinRequests(
                    groupID: current.id, requestID: UUID(), expectedEpoch: current.epoch, joinRequestIDs: batch)
                let added = Set(updated.members.map(\.user_id)).subtracting(priorMemberIDs)
                allApprovedUserIDs.formUnion(added)
                try put(updated)
                current = snapshot(current.id) ?? updated
            }
            if current.isV2, !allApprovedUserIDs.isEmpty, let previous = try membership.current(current.id) {
                let addedMembers: [GroupsV2Member] = allApprovedUserIDs.sorted { $0.uuidString < $1.uuidString }.map {
                    GroupsV2Member(userID: $0.uuidString.lowercased(), role: .member)
                }
                let prevV2 = previous.toV2Roster(
                    epoch: previous.epoch ?? group.epoch, maxMembers: current.effectiveMaxMembers)
                let nextMembers = (prevV2.members + addedMembers).sorted { $0.canonicalUserID < $1.canonicalUserID }
                let prevHash = GroupsV2RosterHash.compute(
                    groupID: prevV2.canonicalGroupID,
                    revision: prevV2.revision,
                    members: prevV2.members)
                let nextHash = GroupsV2RosterHash.compute(
                    groupID: current.id.uuidString.lowercased(),
                    revision: previous.revision + 1,
                    members: nextMembers)
                let titleKeyB64 = try GroupTitleCrypto.loadRecord(for: current.id, in: store.vault)?
                    .key.base64EncodedString()
                let control = CompactGroupControl(
                    groupID: current.id.uuidString.lowercased(),
                    action: .add,
                    epoch: current.epoch,
                    fromRevision: previous.revision,
                    toRevision: previous.revision + 1,
                    prevRosterHash: prevHash,
                    nextRosterHash: nextHash,
                    delta: CompactGroupControlDelta(added: addedMembers),
                    actorID: account.uuidString.lowercased(),
                    titleKeyB64: titleKeyB64,
                    rotateSenderKey: false)
                _ = try? await v2.broadcastCompactControl(control, roster: current, newJoiners: allApprovedUserIDs)
            }
            revision += 1
            return true
        } ?? false
    }

    @discardableResult
    func declinePendingJoinRequest(_ group: GroupSnapshot, requestID: UUID) async -> Bool {
        await perform {
            _ = try await api.declineJoinRequest(
                groupID: group.id, joinRequestID: requestID, requestID: UUID(), expectedEpoch: group.epoch)
            let fresh = try await api.detail(group.id)
            try put(fresh)
            return true
        } ?? false
    }

    @discardableResult
    func upgradeGroupToV2(_ groupID: UUID) async -> Bool {
        await perform {
            let upgraded = try await api.upgradeToV2(groupID: groupID)
            try put(upgraded)
            return true
        } ?? false
    }

    func syncGroupDelta(_ groupID: UUID) async {
        guard !closed, let cached = snapshot(groupID), isActive(groupID) else { return }
        do {
            let synced = try await v2.syncRosterDelta(cached: cached)
            guard !closed else { return }
            try put(synced)
            if synced.isV2 {
                let result = try await v2.syncBroadcasts(for: synced)
                if !result.receivedMessages.isEmpty || result.appliedControls > 0 {
                    revision += 1
                    for msg in result.receivedMessages where msg.features?.reaction == nil && msg.delivery == .received
                    {
                        for callback in Array(arrivals.values) { callback(msg) }
                    }
                }
            }
        } catch is CancellationError {} catch {}
    }

    func handleGroupChangedEvent(groupID: UUID, seq: Int, epoch: Int) async {
        guard !closed else { return }
        if let cached = snapshot(groupID), isActive(groupID) {
            if epoch > cached.epoch || cached.isCompactSummary {
                await syncGroupDelta(groupID)
            } else if cached.isV2, seq > ((try? v2.cursor(for: groupID).last_seq) ?? 0) {
                do {
                    let result = try await v2.syncBroadcasts(for: cached)
                    if !result.receivedMessages.isEmpty || result.appliedControls > 0 {
                        revision += 1
                        for msg in result.receivedMessages
                        where msg.features?.reaction == nil && msg.delivery == .received {
                            for callback in Array(arrivals.values) { callback(msg) }
                        }
                    }
                } catch {}
            }
        } else {
            await refresh()
        }
    }

    func handleSKDMRequestedEvent(groupID: UUID, requesterID: UUID, requesterDeviceID: UUID) async {
        guard !closed, requesterID != account else { return }
        var group = snapshot(groupID)
        if group == nil || group?.isCompactSummary == true {
            group = try? await api.detail(groupID)
            if let fetched = group { try? put(fetched) }
        }
        guard let active = group, active.isV2 else { return }
        try? await v2.respondToSKDMRequest(
            group: active, requesterID: requesterID, requesterDeviceID: requesterDeviceID)
    }

    /// Performs a v2 group mutation (rename, role, transfer, remove) using compact Sender Key control
    /// broadcasts (`~260 B`) and mandatory Sender Key rotation on member removal.
    func changeV2(
        _ group: GroupSnapshot,
        method: String,
        suffix: String,
        fields: [String: String],
        titleKey: Data?
    ) async -> Bool {
        await perform {
            let previous = try membership.current(group.id)
            let result = try await api.change(
                group, method: method, suffix: suffix, request: UUID(), fields: fields, control: nil)
            if let titleKey {
                try GroupTitleCrypto.saveKey(titleKey, epoch: result.snapshot.epoch, for: group.id, in: store.vault)
            }
            try put(result.snapshot)
            let refreshed = snapshot(group.id) ?? result.snapshot
            if let previous,
                let control = Self.buildCompactControl(
                    group: refreshed,
                    previous: previous,
                    previousEpoch: group.epoch,
                    actor: account,
                    method: method,
                    suffix: suffix,
                    fields: fields,
                    titleKey: titleKey)
            {
                _ = try? await v2.broadcastCompactControl(control, roster: refreshed)
            }
            revision += 1
            return true
        } ?? false
    }

    static func buildCompactControl(
        group: GroupSnapshot,
        previous: GroupApprovedRoster,
        previousEpoch: Int,
        actor: UUID,
        method: String,
        suffix: String,
        fields: [String: String],
        titleKey: Data?
    ) -> CompactGroupControl? {
        let gid = group.id.uuidString.lowercased()
        let actorID = actor.uuidString.lowercased()
        let prevV2 = previous.toV2Roster(
            epoch: previous.epoch ?? previousEpoch, maxMembers: group.effectiveMaxMembers)
        let prevHash = GroupsV2RosterHash.compute(
            groupID: prevV2.canonicalGroupID, revision: prevV2.revision, members: prevV2.members)
        let toRevision = previous.revision + 1

        if method == "PATCH", suffix.isEmpty, let titleKey {
            let nextHash = GroupsV2RosterHash.compute(
                groupID: gid, revision: toRevision, members: prevV2.members)
            return CompactGroupControl(
                groupID: gid, action: .titleRotated, epoch: group.epoch,
                fromRevision: previous.revision, toRevision: toRevision,
                prevRosterHash: prevHash, nextRosterHash: nextHash,
                delta: CompactGroupControlDelta(titleRotated: true),
                actorID: actorID, titleKeyB64: titleKey.base64EncodedString(), rotateSenderKey: false)
        }
        guard suffix.hasPrefix("/members/"),
            let target = UUID(uuidString: String(suffix.dropFirst("/members/".count)))
        else { return nil }
        let targetID = target.uuidString.lowercased()
        if method == "DELETE" {
            let nextMembers = prevV2.members.filter { $0.canonicalUserID != targetID }
            let nextHash = GroupsV2RosterHash.compute(
                groupID: gid, revision: toRevision, members: nextMembers)
            return CompactGroupControl(
                groupID: gid, action: .remove, epoch: group.epoch,
                fromRevision: previous.revision, toRevision: toRevision,
                prevRosterHash: prevHash, nextRosterHash: nextHash,
                delta: CompactGroupControlDelta(removed: [targetID]),
                actorID: actorID, rotateSenderKey: true)
        }
        if method == "PATCH", let rawRole = fields["role"], let newRole = GroupsV2Role.fromWire(rawRole) {
            var roleChanges: [GroupsV2RoleChange] = [GroupsV2RoleChange(userID: targetID, newRole: newRole)]
            if newRole == .owner {
                roleChanges.append(GroupsV2RoleChange(userID: actorID, newRole: .admin))
            }
            let nextMembers = prevV2.members.map { member -> GroupsV2Member in
                if member.canonicalUserID == targetID {
                    return GroupsV2Member(userID: member.canonicalUserID, role: newRole)
                }
                if newRole == .owner && member.canonicalUserID == actorID {
                    return GroupsV2Member(userID: member.canonicalUserID, role: .admin)
                }
                return member
            }
            let nextHash = GroupsV2RosterHash.compute(
                groupID: gid, revision: toRevision, members: nextMembers)
            return CompactGroupControl(
                groupID: gid, action: .roleChanged, epoch: group.epoch,
                fromRevision: previous.revision, toRevision: toRevision,
                prevRosterHash: prevHash, nextRosterHash: nextHash,
                delta: CompactGroupControlDelta(roleChanges: roleChanges),
                actorID: actorID, rotateSenderKey: false)
        }
        return nil
    }

    func leaveV2(_ group: GroupSnapshot) async -> Bool {
        await perform {
            if let previous = try membership.current(group.id) {
                guard
                    previous.members.first(where: { $0.user_id == account })?.role != .owner
                        || previous.members.count == 1
                else { throw GroupsFailure.noPermission }
                if previous.members.count > 1 {
                    let prevV2 = previous.toV2Roster(
                        epoch: previous.epoch ?? group.epoch, maxMembers: group.effectiveMaxMembers)
                    let selfID = account.uuidString.lowercased()
                    let nextMembers = prevV2.members.filter { $0.canonicalUserID != selfID }
                    let control = CompactGroupControl(
                        groupID: group.id.uuidString.lowercased(), action: .remove, epoch: group.epoch + 1,
                        fromRevision: previous.revision, toRevision: previous.revision + 1,
                        prevRosterHash: GroupsV2RosterHash.compute(
                            groupID: prevV2.canonicalGroupID, revision: prevV2.revision, members: prevV2.members),
                        nextRosterHash: GroupsV2RosterHash.compute(
                            groupID: group.id.uuidString.lowercased(),
                            revision: previous.revision + 1, members: nextMembers),
                        delta: CompactGroupControlDelta(removed: [selfID]),
                        actorID: selfID, rotateSenderKey: true)
                    _ = try? await v2.broadcastCompactControl(control, roster: group)
                }
            }
            let scope = "leave-v2/" + group.id.uuidString.lowercased()
            let requestID = try operation(scope, body: ["epoch": String(group.epoch)])
            try await api.leaveV2(group, request: requestID)
            try? v2.senderKeys.clearSenderKey(from: account, groupID: group.id)
            var active = Set(groups.map(\.id))
            active.remove(group.id)
            let cancelledReminders = try store.vault.transaction {
                try store.saveActiveIDsInTransaction(active)
                try store.vault.remove("group-operation", scope)
                return try GroupsStore.purgeDerivedIndexesInTransaction(store.vault, group: group.id)
            }
            if !cancelledReminders.isEmpty {
                MessageReminderScheduler.cancel(identifiers: cancelledReminders)
            }
            try reloadSavedGroups()
            return true
        } ?? false
    }

    func approveJoinV2(_ group: GroupSnapshot, person: UUID) async {
        _ = await perform {
            guard let previous = try membership.current(group.id), !previous.contains(person),
                group.members.first(where: { $0.id == person })?.role == .member
            else { throw GroupsFailure.unapprovedMembership }
            let addedMember = GroupsV2Member(userID: person.uuidString.lowercased(), role: .member)
            let prevV2 = previous.toV2Roster(
                epoch: previous.epoch ?? group.epoch, maxMembers: group.effectiveMaxMembers)
            let nextMembers = (prevV2.members + [addedMember]).sorted { $0.canonicalUserID < $1.canonicalUserID }
            let titleKeyB64 = try GroupTitleCrypto.loadRecord(for: group.id, in: store.vault)?
                .key.base64EncodedString()
            let control = CompactGroupControl(
                groupID: group.id.uuidString.lowercased(), action: .add, epoch: group.epoch,
                fromRevision: previous.revision, toRevision: previous.revision + 1,
                prevRosterHash: GroupsV2RosterHash.compute(
                    groupID: prevV2.canonicalGroupID, revision: prevV2.revision, members: prevV2.members),
                nextRosterHash: GroupsV2RosterHash.compute(
                    groupID: group.id.uuidString.lowercased(),
                    revision: previous.revision + 1, members: nextMembers),
                delta: CompactGroupControlDelta(added: [addedMember]),
                actorID: account.uuidString.lowercased(), titleKeyB64: titleKeyB64, rotateSenderKey: false)
            _ = try await v2.broadcastCompactControl(control, roster: group, newJoiners: [person])
            revision += 1
            return true
        }
    }

    func resyncMemberV2(group groupID: UUID, target: UUID) async -> Bool {
        await perform {
            guard target != account else { throw GroupsFailure.noPermission }
            let roster = try await api.detail(groupID)
            try put(roster)
            guard let targetMember = roster.members.first(where: { $0.id == target }),
                let deviceID = targetMember.device_id
            else { throw GroupsFailure.identityChanged }
            try await v2.respondToSKDMRequest(group: roster, requesterID: target, requesterDeviceID: deviceID)
            revision += 1
            return true
        } ?? false
    }
}
