import Foundation
import VipiCore
import os

extension GroupsSession {
    nonisolated private static let v2Logger = Logger(subsystem: "co.fallsoft.vipi", category: "groups-v2")
    var supportsV2: Bool { negotiatedProtocolVersion >= GroupProtocolNegotiation.protocolV2 }
    var defaultMaxMembers: Int {
        supportsV2 ? GroupsV2Policy.maxGroupMembersDefault : GroupsUpgrade.maximumPeople
    }

    func receivedSKDM(_ item: GroupIncoming) async throws {
        guard !closed else { throw CancellationError() }
        let recovered = try await v2.receiveIncomingSKDMRefreshing(item, group: snapshot(item.group_id))
        guard !closed else { throw CancellationError() }
        let stillUnbootstrapped =
            (try? store.vault.readTransaction {
                try membership.currentInTransaction(item.group_id) == nil
            }) ?? unbootstrappedCache[item.group_id] ?? false
        unbootstrappedCache[item.group_id] = stillUnbootstrapped
        if !stillUnbootstrapped, v2.isBootstrapPending(groupID: item.group_id) {
            v2.markBootstrapResolved(groupID: item.group_id)
        }
        revision += 1
        for msg in recovered where !msg.isNonTimelineEvent && msg.delivery == .received {
            for callback in Array(arrivals.values) { callback(msg) }
        }
    }

    func requestBootstrapAndQuarantineIfNeeded(_ groupID: UUID, force: Bool = false) async {
        guard !closed, isActive(groupID), var group = snapshot(groupID), group.isV2 else { return }
        if group.isCompactSummary {
            if let fresh = try? await v2.syncRosterDelta(cached: group), !closed {
                try? put(fresh)
                group = snapshot(groupID) ?? fresh
            }
        }
        let hadPending = v2.isBootstrapPending(groupID: groupID)
        let sentBootstrap = await v2.requestBootstrapIfNeeded(for: group, force: force)
        if sentBootstrap || hadPending != v2.isBootstrapPending(groupID: groupID) {
            revision += 1
        }
        guard !isUnbootstrapped(groupID) else { return }
        _ = await v2.reRequestQuarantinedSenders(for: group, force: force)
    }

    @discardableResult
    func setPushLevel(_ groupID: UUID, level: GroupPushLevel) async -> Bool {
        await perform {
            let reply = try await api.setPushLevel(groupID: groupID, level: level)
            let resolved = GroupPushLevel(rawValue: reply.push_level) ?? level
            let updated = try store.updatePreferences(groupID) { $0.muted = (resolved == .muted) }
            recordPreferencesWrite(groupID, updated)
            if var current = snapshot(groupID) {
                current.push_level = resolved.rawValue
                if reply.etiquette_mode != nil || reply.burst_hold_seconds != nil {
                    current.etiquette_mode = reply.etiquette_mode
                    current.burst_hold_seconds = reply.burst_hold_seconds
                }
                try put(current)
            } else {
                revision += 1
            }
            return true
        } ?? false
    }

    @discardableResult
    func setGroupEtiquette(_ groupID: UUID, preference: GroupEtiquettePreference) async -> Bool {
        await perform {
            let normalized = preference.normalized()
            let reply = try await api.setGroupEtiquette(groupID: groupID, etiquette: normalized)
            let resolvedPref =
                (reply.etiquette_mode != nil) ? reply.resolvedEtiquettePreference : normalized
            if var current = snapshot(groupID) {
                current.push_level = reply.push_level
                current.etiquette_mode =
                    resolvedPref.mode == .default ? nil : resolvedPref.mode.rawValue
                current.burst_hold_seconds = resolvedPref.effectiveBurstHoldSeconds
                try put(current)
            } else {
                revision += 1
            }
            if resolvedPref.mode == .silent {
                let convKey = EtiquetteHoldStore.groupConversationKey(groupID)
                try store.vault.transaction {
                    _ = try EtiquetteHoldStore.clearConversationInTransaction(
                        store.vault, conversationKey: convKey)
                }
                DeferredAlertScheduler.cancelForGroup(account: account, groupID: groupID)
            }
            return true
        } ?? false
    }

    /// Atomically persists the mutated server snapshot, optional title key, active group IDs,
    /// and a durable `CompactGroupControl` outbox record in a single SQLCipher transaction (`R4-P0-3`).
    private func persistSnapshotAndControlOutbox(
        _ raw: GroupSnapshot,
        titleKey: Data? = nil,
        outboxRecord: PendingV2ControlOutboxRecord?
    ) throws -> GroupSnapshot {
        var value = raw
        if let titleKey, let enc = value.encrypted_title,
            let plain = GroupTitleCrypto.decrypt(enc, keyData: titleKey)
        {
            value.title = plain
        } else {
            GroupTitleCrypto.resolve(&value, in: store.vault)
        }
        if value.title.isEmpty, let cached = snapshot(value.id)?.title, !cached.isEmpty {
            value.title = cached
        }
        try value.validate()
        var nextActive = Set(groups.map(\.id))
        nextActive.insert(value.id)
        try store.vault.transaction {
            if let titleKey {
                try GroupTitleCrypto.saveKeyInTransaction(titleKey, epoch: value.epoch, for: value.id, in: store.vault)
            }
            try store.saveInTransaction(value)
            try store.saveActiveIDsInTransaction(nextActive)
            if let outboxRecord {
                try v2.enqueueControlOutboxInTransaction(outboxRecord)
                if outboxRecord.control.action == .add && !outboxRecord.newJoinerIDs.isEmpty {
                    try v2.senderKeys.markBootstrapNeededPeersInTransaction(
                        groupID: value.id, peerIDs: Set(outboxRecord.newJoinerIDs))
                }
            }
        }
        try reloadSavedGroups()
        return snapshot(value.id) ?? value
    }

    /// Flushes durable `group-control-outbox` entries in ascending `toRevision` order, re-fetching
    /// the roster delta and re-binding `epoch` on `409 group_epoch_changed` (`R4-P0-3`).
    func flushPendingV2Controls(for group: GroupSnapshot) async throws {
        guard !closed, group.isV2 else { return }
        let pending = try v2.pendingControlOutbox(groupID: group.id)
        guard !pending.isEmpty else { return }
        var activeGroup = group
        for var record in pending {
            guard !closed, !Task.isCancelled else { return }
            if let current = try membership.current(group.id), current.revision >= record.control.toRevision {
                try? v2.removeControlOutbox(record)
                continue
            }
            if activeGroup.isCompactSummary {
                activeGroup = try await v2.syncRosterDelta(cached: activeGroup)
                try put(activeGroup)
            }
            do {
                _ = try await v2.broadcastCompactControl(
                    record.control,
                    roster: activeGroup,
                    newJoiners: Set(record.newJoinerIDs),
                    outboxRecord: record)
                revision += 1
            } catch let failure as ServiceFailure
                where failure.status == 409 && failure.code == "group_request_conflict"
            {
                try? v2.removeControlOutbox(record)
                try? v2.clearPendingBroadcast(groupID: activeGroup.id, messageID: record.id)
                if let fresh = try? await v2.syncRosterDelta(cached: activeGroup) {
                    try? put(fresh)
                    activeGroup = snapshot(fresh.id) ?? fresh
                }
                revision += 1
                continue
            } catch let failure as ServiceFailure
                where failure.status == 409
                && (failure.code == "group_epoch_changed" || failure.code == "stale_group_epoch")
            {
                let fresh = try await v2.syncRosterDelta(cached: activeGroup)
                try put(fresh)
                activeGroup = snapshot(fresh.id) ?? fresh
                guard activeGroup.epoch >= record.control.epoch else { throw failure }
                let reboundControl = CompactGroupControl(
                    version: record.control.version,
                    groupID: record.control.groupID,
                    action: record.control.action,
                    epoch: activeGroup.epoch,
                    fromRevision: record.control.fromRevision,
                    toRevision: record.control.toRevision,
                    prevRosterHash: record.control.prevRosterHash,
                    nextRosterHash: record.control.nextRosterHash,
                    delta: record.control.delta,
                    actorID: record.control.actorID,
                    titleKeyB64: record.control.titleKeyB64,
                    rotateSenderKey: record.control.rotateSenderKey)
                record.control = reboundControl
                try store.vault.transaction {
                    try v2.enqueueControlOutboxInTransaction(record)
                }
                _ = try await v2.broadcastCompactControl(
                    reboundControl,
                    roster: activeGroup,
                    newJoiners: Set(record.newJoinerIDs),
                    outboxRecord: record)
                revision += 1
            }
        }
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
                if updated.isV2, !added.isEmpty, let previous = try membership.current(updated.id) {
                    let addedMembers: [GroupsV2Member] = added.sorted { $0.uuidString < $1.uuidString }.map {
                        GroupsV2Member(userID: $0.uuidString.lowercased(), role: .member)
                    }
                    let prevV2 = previous.toV2Roster(
                        epoch: previous.epoch ?? current.epoch, maxMembers: updated.effectiveMaxMembers)
                    let nextMembers = (prevV2.members + addedMembers).sorted {
                        $0.canonicalUserID < $1.canonicalUserID
                    }
                    let prevHash = GroupsV2RosterHash.compute(
                        groupID: prevV2.canonicalGroupID,
                        revision: prevV2.revision,
                        members: prevV2.members)
                    let nextHash = GroupsV2RosterHash.compute(
                        groupID: updated.id.uuidString.lowercased(),
                        revision: previous.revision + 1,
                        members: nextMembers)
                    let titleKeyB64 = try GroupTitleCrypto.loadRecord(for: updated.id, in: store.vault)?
                        .key.base64EncodedString()
                    let control = CompactGroupControl(
                        groupID: updated.id.uuidString.lowercased(),
                        action: .add,
                        epoch: updated.epoch,
                        fromRevision: previous.revision,
                        toRevision: previous.revision + 1,
                        prevRosterHash: prevHash,
                        nextRosterHash: nextHash,
                        delta: CompactGroupControlDelta(added: addedMembers),
                        actorID: account.uuidString.lowercased(),
                        titleKeyB64: titleKeyB64,
                        rotateSenderKey: false)
                    let record = PendingV2ControlOutboxRecord(
                        id: UUID(),
                        groupID: updated.id,
                        control: control,
                        newJoinerIDs: Array(added),
                        createdAtMs: ServerClock.shared.effectiveServerNowMs())
                    current = try persistSnapshotAndControlOutbox(updated, outboxRecord: record)
                    try await flushPendingV2Controls(for: current)
                } else {
                    try put(updated)
                    current = snapshot(updated.id) ?? updated
                }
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

    /// Fetches full group detail (including pending `join_requests`, which do not bump `epoch`)
    /// so Group Info immediately displays fresh join requests without requiring an unrelated mutation.
    func refreshGroupDetail(_ groupID: UUID) async {
        guard !closed, isActive(groupID) else { return }
        do {
            let fresh = try await api.detail(groupID)
            guard !closed else { return }
            try put(fresh)
            if fresh.isV2 {
                let result = try await v2.syncBroadcasts(for: fresh)
                if !result.receivedMessages.isEmpty || result.appliedControls > 0 {
                    revision += 1
                    for msg in result.receivedMessages where !msg.isNonTimelineEvent && msg.delivery == .received {
                        for callback in Array(arrivals.values) { callback(msg) }
                    }
                }
            }
        } catch is CancellationError {
            return
        } catch {
            // Best-effort detail refresh when opening Group Info; keep cached snapshot on transient failure.
            _ = error
        }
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
                    for msg in result.receivedMessages where !msg.isNonTimelineEvent && msg.delivery == .received {
                        for callback in Array(arrivals.values) { callback(msg) }
                    }
                }
            }
        } catch is CancellationError {
            return
        } catch {
            // Best-effort detail refresh when opening Group Info; keep cached snapshot on transient failure.
            _ = error
        }
    }

    func handleGroupChangedEvent(groupID: UUID, seq: Int, epoch: Int) async {
        guard !closed else { return }
        if let cached = snapshot(groupID), isActive(groupID) {
            let hasQuarantined = (try? v2.senderKeys.hasQuarantinedBroadcasts(groupID: groupID)) == true
            if epoch > cached.epoch || cached.isCompactSummary {
                await syncGroupDelta(groupID)
            } else if cached.isV2, seq > ((try? v2.cursor(for: groupID).last_seq) ?? 0) || hasQuarantined {
                do {
                    let result = try await v2.syncBroadcasts(for: cached)
                    if !result.receivedMessages.isEmpty || result.appliedControls > 0 {
                        revision += 1
                        for msg in result.receivedMessages
                        where !msg.isNonTimelineEvent && msg.delivery == .received {
                            for callback in Array(arrivals.values) { callback(msg) }
                        }
                    }
                } catch is CancellationError {
                    return
                } catch {
                    if let kind = MessageVault.classify(error), kind == .storageFull || kind == .corrupt {
                        notice = Self.explanation(error)
                        return
                    }
                    let errSummary = MessageVault.nonPIILogDescription(error)
                    Self.v2Logger.warning("groups_v2_event_sync_failed error=\(errSummary, privacy: .public)")
                }
            }
        } else {
            await refresh()
        }
    }

    func handleSKDMRequestedEvent(groupID: UUID, requesterID: UUID, requesterDeviceID: UUID) async {
        guard !closed, requesterID != account else { return }
        let cachedBefore = snapshot(groupID)
        var group = cachedBefore
        if group == nil || group?.isCompactSummary == true
            || group?.members.contains(where: { $0.id == requesterID }) == false
        {
            if let fetched = try? await api.detail(groupID) {
                group = fetched
                try? put(fetched)
            }
        }
        guard let active = group, active.isV2 else { return }
        let mintedControl = reconcileAuthorizedInviteJoinersIfPossible(
            group: active, cachedSnapshot: cachedBefore)
        try? await v2.respondToSKDMRequest(
            group: active, requesterID: requesterID, requesterDeviceID: requesterDeviceID)
        if mintedControl != nil {
            try? await flushPendingV2Controls(for: active)
        }
    }

    @discardableResult
    private func reconcileAuthorizedInviteJoinersIfPossible(
        group: GroupSnapshot,
        cachedSnapshot: GroupSnapshot? = nil,
        explicitTarget: UUID? = nil
    ) -> PendingV2ControlOutboxRecord? {
        guard group.isV2, !group.isCompactSummary, group.canManage(account) else { return nil }
        return try? store.vault.transaction {
            try GroupsV2InviteAuth.reconcileAuthorizedInviteJoinersInTransaction(
                vault: store.vault,
                membership: membership,
                senderKeys: v2.senderKeys,
                group: group,
                account: account,
                cachedSnapshot: cachedSnapshot,
                explicitTarget: explicitTarget,
                nowMs: ServerClock.shared.effectiveServerNowMs())
        }
    }

    /// Performs a v2 group mutation (rename, role, transfer, remove) using durable `group-control-outbox`
    /// persistence atomically alongside `result.snapshot`, then broadcasts compact Sender Key controls
    /// (`~260 B`) with mandatory Sender Key rotation on member removal (`R4-P0-3`).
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
            let outboxRecord: PendingV2ControlOutboxRecord?
            if let previous,
                let control = Self.buildCompactControl(
                    group: result.snapshot,
                    previous: previous,
                    previousEpoch: group.epoch,
                    actor: account,
                    method: method,
                    suffix: suffix,
                    fields: fields,
                    titleKey: titleKey)
            {
                outboxRecord = PendingV2ControlOutboxRecord(
                    id: UUID(),
                    groupID: result.snapshot.id,
                    control: control,
                    newJoinerIDs: [],
                    createdAtMs: ServerClock.shared.effectiveServerNowMs())
            } else {
                outboxRecord = nil
            }
            let refreshed = try persistSnapshotAndControlOutbox(
                result.snapshot, titleKey: titleKey, outboxRecord: outboxRecord)
            if outboxRecord != nil {
                try await flushPendingV2Controls(for: refreshed)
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
            var activeGroup = group
            if let previous = try membership.current(group.id), previous.contains(account) {
                guard
                    previous.members.first(where: { $0.user_id == account })?.role != .owner
                        || previous.members.count == 1
                else { throw GroupsFailure.noPermission }
                if previous.members.count > 1 {
                    let prevV2 = previous.toV2Roster(
                        epoch: previous.epoch ?? activeGroup.epoch, maxMembers: activeGroup.effectiveMaxMembers)
                    let selfID = account.uuidString.lowercased()
                    let nextMembers = prevV2.members.filter { $0.canonicalUserID != selfID }
                    let buildLeaveControl: (Int) -> CompactGroupControl = { epoch in
                        CompactGroupControl(
                            groupID: activeGroup.id.uuidString.lowercased(), action: .remove, epoch: epoch,
                            fromRevision: previous.revision, toRevision: previous.revision + 1,
                            prevRosterHash: GroupsV2RosterHash.compute(
                                groupID: prevV2.canonicalGroupID, revision: prevV2.revision, members: prevV2.members),
                            nextRosterHash: GroupsV2RosterHash.compute(
                                groupID: activeGroup.id.uuidString.lowercased(),
                                revision: previous.revision + 1, members: nextMembers),
                            delta: CompactGroupControlDelta(removed: [selfID]),
                            actorID: selfID, rotateSenderKey: true)
                    }
                    do {
                        _ = try await v2.broadcastCompactControl(
                            buildLeaveControl(activeGroup.epoch), roster: activeGroup)
                    } catch let failure as ServiceFailure
                        where failure.status == 409
                        && (failure.code == "group_epoch_changed" || failure.code == "stale_group_epoch")
                    {
                        let fresh = try await v2.syncRosterDelta(cached: activeGroup)
                        try put(fresh)
                        activeGroup = snapshot(fresh.id) ?? fresh
                        if activeGroup.role(for: account) != nil {
                            _ = try await v2.broadcastCompactControl(
                                buildLeaveControl(activeGroup.epoch), roster: activeGroup)
                        }
                    }
                }
            }
            let scope = "leave-v2/" + activeGroup.id.uuidString.lowercased()
            let requestID = try operation(scope, body: ["group_id": activeGroup.id.uuidString.lowercased()])
            var departedOnServer = false
            do {
                try await api.leaveV2(activeGroup, request: requestID)
                departedOnServer = true
            } catch let failure as ServiceFailure
                where failure.status == 409
                && (failure.code == "group_epoch_changed" || failure.code == "stale_group_epoch")
            {
                let fresh = try await v2.syncRosterDelta(cached: activeGroup)
                try put(fresh)
                activeGroup = snapshot(fresh.id) ?? fresh
                if activeGroup.role(for: account) != nil {
                    try await api.leaveV2(activeGroup, request: requestID)
                }
                departedOnServer = true
            } catch let failure as ServiceFailure
                where (failure.status == 403 || failure.status == 404)
                && ["not_a_member", "group_not_found", "group_unavailable"].contains(failure.code)
            {
                // Already removed/left on server; proceed with clean local departure.
                departedOnServer = true
            }
            guard departedOnServer else { return false }
            var active = Set(groups.map(\.id))
            active.remove(activeGroup.id)
            let cancelledReminders = try store.vault.transaction {
                try store.saveActiveIDsInTransaction(active)
                try store.vault.remove("group-operation", scope)
                try GroupsMembership.resetAuthorizationForRejoinInTransaction(
                    vault: store.vault, core: crypto.messagingCore, groupID: activeGroup.id)
                return try GroupsStore.purgeDerivedIndexesInTransaction(store.vault, group: activeGroup.id)
            }
            if !cancelledReminders.isEmpty {
                MessageReminderScheduler.cancel(identifiers: cancelledReminders)
            }
            DeferredAlertScheduler.cancelForGroup(account: account, groupID: activeGroup.id)
            v2.clearBootstrapState(groupID: activeGroup.id)
            cancelPendingSends(for: activeGroup.id)
            invalidatePreferencesCache(activeGroup.id)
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
            let record = PendingV2ControlOutboxRecord(
                id: UUID(),
                groupID: group.id,
                control: control,
                newJoinerIDs: [person],
                createdAtMs: ServerClock.shared.effectiveServerNowMs())
            let persisted = try persistSnapshotAndControlOutbox(group, outboxRecord: record)
            try await flushPendingV2Controls(for: persisted)
            revision += 1
            return true
        }
    }

    func resyncMemberV2(group groupID: UUID, target: UUID) async -> Bool {
        await perform {
            guard target != account else { throw GroupsFailure.noPermission }
            let cachedBefore = snapshot(groupID)
            let roster = try await api.detail(groupID)
            try put(roster)
            guard let targetMember = roster.members.first(where: { $0.id == target }),
                let deviceID = targetMember.device_id
            else { throw GroupsFailure.membershipChanged }
            let mintedControl = reconcileAuthorizedInviteJoinersIfPossible(
                group: roster, cachedSnapshot: cachedBefore, explicitTarget: target)
            try await v2.respondToSKDMRequest(group: roster, requesterID: target, requesterDeviceID: deviceID)
            if mintedControl != nil {
                try? await flushPendingV2Controls(for: roster)
            }
            revision += 1
            return true
        } ?? false
    }

    /// Immediately invalidates cached SKDM delivery state and redistributes our Sender Key
    /// to a reinstalled peer across every shared active Groups v2 room after identity review.
    func redistributeSenderKeysAfterPeerRecovery(_ peer: UUID) async {
        guard !closed, peer != account else { return }
        for group in groups where group.isV2 {
            guard !closed, !Task.isCancelled else { return }
            var activeGroup = group
            if activeGroup.isCompactSummary {
                if let synced = try? await v2.syncRosterDelta(cached: activeGroup) {
                    try? put(synced)
                    activeGroup = snapshot(synced.id) ?? synced
                }
            }
            guard activeGroup.members.contains(where: { $0.user_id == peer }) else { continue }
            try? v2.senderKeys.invalidatePeerDevice(groupID: activeGroup.id, userID: peer)
            _ = try? await v2.ensureSenderKeyDistributed(
                for: activeGroup, targetSubset: [peer], bypassBackoff: true)
        }
    }
}
