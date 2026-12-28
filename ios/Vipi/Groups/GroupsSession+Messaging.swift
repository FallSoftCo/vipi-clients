import Foundation
import VipiCore
import os

extension GroupsSession {
    nonisolated private static let messagingLogger = Logger(subsystem: "co.fallsoft.vipi", category: "groups-msg")
    func send(
        _ group: GroupSnapshot, text: String, features: ChatFeatures? = nil,
        collabObj: VipiCollabPayload? = nil, silent: Bool = false, etiquette: EtiquettePayload? = nil,
        messageID: UUID = UUID(), attachments: [AttachmentManifest]? = nil,
        mentionUserIDs: [UUID] = [], onEnqueued: ((GroupMessage) -> Void)? = nil
    ) async
        -> Bool
    {
        var resolvedGroup = group
        if resolvedGroup.isCompactSummary {
            if let synced = try? await v2.syncRosterDelta(cached: resolvedGroup) {
                try? put(synced)
                resolvedGroup = snapshot(resolvedGroup.id) ?? synced
            }
        }
        guard isActive(resolvedGroup.id) else {
            notice = Self.explanation(GroupsFailure.unapprovedMembership)
            return false
        }
        let validCollab = collabObj.flatMap { $0.validated() }
        guard collabObj == nil || validCollab != nil else {
            notice = Self.explanation(GroupsFailure.invalidMessage)
            return false
        }
        let effectiveSilent = silent || etiquette?.mode == .silent || validCollab?.op == .patch
        let hasAttachments = !(attachments ?? []).isEmpty
        guard features == features?.validated(in: text),
            (!text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || hasAttachments),
            text.utf8.count <= 32768
        else {
            notice = Self.explanation(GroupsFailure.invalidMessage)
            return false
        }
        guard inFlightSendTasks[messageID] == nil else { return true }
        let value: GroupMessage
        do {
            guard
                let enqueued = try await enqueueGroupMessageOffMainActor(
                    resolvedGroup: resolvedGroup,
                    messageID: messageID,
                    text: text,
                    features: features,
                    validCollab: validCollab,
                    effectiveSilent: effectiveSilent,
                    etiquette: etiquette,
                    attachments: attachments,
                    createdAt: ServerClock.shared.effectiveServerNowMs())
            else {
                notice = Self.explanation(GroupsFailure.unapprovedMembership)
                return false
            }
            value = enqueued
        } catch {
            notice = Self.explanation(error)
            return false
        }
        guard !closed else { return false }
        guard inFlightSendTasks[value.id] == nil else { return true }
        onEnqueued?(value)
        if features?.reaction == nil && validCollab?.op != .patch { committed(value) }
        revision += 1
        let priorTask = pendingRetryChain[value.groupID]?.task
        let chainID = UUID()
        let sendTask = Task { @MainActor [weak self] in
            defer {
                if let self {
                    self.inFlightSendTasks.removeValue(forKey: value.id)
                    self.inFlightSendGroups.removeValue(forKey: value.id)
                    if self.pendingRetryChain[value.groupID]?.id == chainID {
                        self.pendingRetryChain.removeValue(forKey: value.groupID)
                    }
                }
            }
            await priorTask?.value
            guard let self, !self.closed, !Task.isCancelled else { return }
            await self.retry(value, mentionUserIDs: mentionUserIDs)
        }
        inFlightSendTasks[value.id] = sendTask
        inFlightSendGroups[value.id] = value.groupID
        pendingRetryChain[value.groupID] = (id: chainID, task: sendTask)
        return true  // Queued durably off @MainActor; delivery proceeds asynchronously in FIFO group order.
    }
    func sendReaction(_ group: GroupSnapshot, target: GroupMessage, emoji: String?) async throws -> UUID {
        guard !closed, isActive(group.id), target.groupID == group.id, target.features?.reaction == nil,
            [.accepted, .received].contains(target.delivery)
        else { throw GroupsFailure.invalidMessage }
        let roster: GroupSnapshot
        if group.isV2 {
            roster = group
        } else {
            let fetched = try await api.detail(group.id)
            try put(fetched)
            guard fetched.epoch == group.epoch,
                fetched.members.filter({ $0.id != account }).allSatisfy({
                    $0.chat_features_version == 1 && $0.device_id != nil
                })
            else { throw GroupsFailure.reactionsUnavailable }
            roster = fetched
        }
        let sequence = try MessageReactions.next(
            store.vault, scope: .group, conversation: group.id, target: target.id, author: target.sender,
            device: crypto.messagingCore.device.id)
        let features = ChatFeatures(
            reaction: .init(message_id: target.id, target_sender_id: target.sender, sequence: sequence, emoji: emoji))
        let id = UUID()
        guard await send(roster, text: "Reaction", features: features, silent: group.isV2, messageID: id) else {
            throw GroupsFailure.invalidMessage
        }
        return id
    }
    @discardableResult
    func handleV2SendFailure(
        _ failure: ServiceFailure, value: GroupMessage, roster: GroupSnapshot
    ) async throws -> Bool {
        let outcome = try await applyV2SendFailureOffMainActor(failure, fallback: value)
        if outcome.didUpdate {
            try? v2.clearPendingBroadcast(groupID: value.groupID, messageID: value.id)
            revision += 1
        } else if outcome.alreadyAccepted {
            revision += 1
        }
        if failure.code == "group_epoch_changed" || failure.code == "stale_group_epoch" {
            if let synced = try? await v2.syncRosterDelta(cached: roster) {
                try? put(synced)
            }
        }
        return outcome.alreadyAccepted
    }

    private func markDepartedQueuedIfNeeded(_ value: GroupMessage) async {
        guard !closed, value.delivery == .queued, snapshot(value.groupID) != nil else { return }
        var departed = value
        departed.delivery = .membershipChanged
        try? await saveMessageOffMainActor(departed)
        try? v2.clearPendingBroadcast(groupID: value.groupID, messageID: value.id)
        revision += 1
    }

    func retry(_ value: GroupMessage, mentionUserIDs: [UUID] = [], suppressTransientNotice: Bool = false) async {
        _ = await perform(suppressTransientNotice: suppressTransientNotice) {
            guard !closed else { throw CancellationError() }
            let persisted = try await messageOffMainActor(value.groupID, value.id)
            if let persisted, persisted.delivery != .queued && persisted.delivery != .failed {
                return true
            }
            let current = persisted ?? value
            guard isActive(current.groupID), var roster = snapshot(current.groupID), roster.role(for: account) != nil
            else {
                await markDepartedQueuedIfNeeded(current)
                throw GroupsFailure.notMember
            }
            let now = ServerClock.shared.effectiveServerNowMs()
            guard now < current.createdAt + MessageJournal.ttl else {
                var expired = current
                expired.delivery = .expired
                try await saveMessageOffMainActor(expired)
                try? v2.clearPendingBroadcast(groupID: current.groupID, messageID: current.id)
                revision += 1
                return false
            }
            if roster.isV2 {
                if roster.isCompactSummary {
                    roster = try await v2.syncRosterDelta(cached: roster)
                    try put(roster)
                }
                do {
                    _ = try await v2.sendBroadcastMessage(current, roster: roster, mentionUserIDs: mentionUserIDs)
                } catch let failure as ServiceFailure {
                    if try await handleV2SendFailure(failure, value: current, roster: roster) {
                        return true
                    }
                    throw failure
                }
                revision += 1
                return true
            }
            let saved = try await pendingV1FanoutOffMainActor(current.groupID, current.id)
            let fanout: GroupFanout
            if let saved {
                fanout = saved
            }  // Exact immutable retry, even after an uncertain acceptance.
            else {
                roster = try await api.detail(current.groupID)
                try put(roster)
                guard roster.epoch == current.epoch else {
                    var changed = current
                    changed.delivery = .membershipChanged
                    try await saveMessageOffMainActor(changed)
                    revision += 1
                    throw GroupsFailure.membershipChanged
                }
                for member in roster.members where member.user_id != account {
                    guard !identityReview(member.user_id) else { throw GroupsFailure.identityChanged }
                    try await preparePeer(member.user_id)
                }
                fanout = try await prepareV1FanoutOffMainActor(current, roster: roster, now: now)
            }
            do {
                let response = try await api.send(fanout)
                try await acceptV1FanoutOffMainActor(response, fanout: fanout)
            } catch let failure as ServiceFailure {
                var terminal = current
                if failure.code == "chat_features_unavailable" {
                    terminal.delivery = .failed
                } else if [
                    "group_epoch_changed", "group_recipients_changed", "group_unavailable", "group_member_unavailable"
                ].contains(failure.code) {
                    terminal.delivery = .membershipChanged
                } else if ["recipient_identity_changed", "peer_identity_review_required"].contains(failure.code) {
                    terminal.delivery = .identityChanged
                }
                if terminal.delivery != current.delivery {
                    try await saveMessageOffMainActor(terminal)
                    revision += 1
                }
                throw failure
            }
            revision += 1
            return true
        }
    }
    func savedSenderName(_ group: UUID, person: UUID) -> String? {
        guard !closed else { return nil }
        return (try? store.cachedMember(group, person: person))?.display_name
    }
    func messageOriginal(_ id: UUID, group: UUID) -> String? {
        guard !closed else { return nil }
        guard let msg = try? store.message(group, id: id), msg.delivery != .withheld,
            !msg.hasMediaOnlyPlaceholder
        else { return nil }
        return msg.text
    }
    func historyForImmersion() -> [GroupMessage] {
        guard !closed else { return [] }
        return (groups + departedGroups).flatMap { recentMessages($0.id, limit: 100) }
            .filter { $0.delivery != .withheld && !$0.hasMediaOnlyPlaceholder }
            .sorted { ($0.createdAt, $0.renderID) < ($1.createdAt, $1.renderID) }
    }
    func pendingReceipts() throws -> [UUID] { try crypto.receipts() }
    func receiptAccepted(_ id: UUID) throws { try crypto.receiptAccepted(id) }
    private func isSyncIntervalElapsed(
        lastUptime: TimeInterval, nowUptime: TimeInterval, force: Bool
    ) -> Bool {
        force || lastUptime <= 0 || nowUptime < lastUptime
            || (nowUptime - lastUptime) >= Self.backgroundSyncMinIntervalSeconds
    }

    private func pollSKDMRequestsIfDue(nowUptime: TimeInterval, force: Bool) async {
        guard isSyncIntervalElapsed(lastUptime: lastSKDMPollUptime, nowUptime: nowUptime, force: force) else {
            return
        }
        let didSucceed = await v2.pollSKDMRequests(groups: groups)
        if didSucceed && !closed && !Task.isCancelled {
            lastSKDMPollUptime = ProcessInfo.processInfo.systemUptime
        }
    }

    private func syncGroupsIfDue(nowUptime: TimeInterval, force: Bool) async {
        for group in groups {
            let lastGroupSync = lastBroadcastSyncUptime[group.id] ?? 0
            guard isSyncIntervalElapsed(lastUptime: lastGroupSync, nowUptime: nowUptime, force: force) else {
                continue
            }
            let didSync = await synchronizeSingleGroup(group)
            if didSync && !closed && !Task.isCancelled {
                lastBroadcastSyncUptime[group.id] = ProcessInfo.processInfo.systemUptime
            }
        }
    }

    private func retryQueuedMessages() async {
        let activeIDs = Set(groups.map(\.id))
        let queued = await queuedMessagesOffMainActor(for: activeIDs, account: account, limit: 50)
        for message in queued {
            guard !closed, !Task.isCancelled else { return }
            if inFlightSendTasks[message.id] != nil { continue }
            await retry(message, suppressTransientNotice: true)
        }
    }

    func synchronize(force: Bool = false) async {
        guard !closed else { return }
        if synchronizingGroups {
            if force { syncGroupsAgain = true }
            return
        }
        synchronizingGroups = true
        defer { synchronizingGroups = false }
        repeat {
            syncGroupsAgain = false
            let nowUptime = ProcessInfo.processInfo.systemUptime
            if force || !loaded
                || isSyncIntervalElapsed(lastUptime: lastRefreshUptime, nowUptime: nowUptime, force: false)
            {
                await refresh()
                guard !closed else { return }
            }
            await pollSKDMRequestsIfDue(nowUptime: nowUptime, force: force)
            await syncGroupsIfDue(nowUptime: nowUptime, force: force)
            await retryQueuedMessages()
        } while syncGroupsAgain && !closed && !Task.isCancelled
    }

    private func handleNonFatalV2SyncError(_ error: Error, logEvent: String) -> Bool {
        if let kind = MessageVault.classify(error), kind == .storageFull || kind == .corrupt {
            notice = Self.explanation(error)
            return false
        }
        let errSummary = MessageVault.nonPIILogDescription(error)
        Self.messagingLogger.warning("\(logEvent, privacy: .public) error=\(errSummary, privacy: .public)")
        return true
    }

    private func syncV2BroadcastsAndNotify(for group: GroupSnapshot) async -> Bool {
        do {
            let result = try await v2.syncBroadcasts(for: group)
            if !result.receivedMessages.isEmpty || result.appliedControls > 0 {
                revision += 1
                for msg in result.receivedMessages where !msg.isNonTimelineEvent && msg.delivery == .received {
                    for callback in Array(arrivals.values) { callback(msg) }
                }
            }
            return true
        } catch is CancellationError {
            return false
        } catch {
            return handleNonFatalV2SyncError(error, logEvent: "groups_v2_broadcast_sync_failed")
        }
    }

    private func synchronizeSingleGroup(_ group: GroupSnapshot) async -> Bool {
        if group.isV2 {
            let unbootstrapped = isUnbootstrapped(group.id)
            if unbootstrapped {
                var detailGroup = group
                if detailGroup.isCompactSummary, let fresh = try? await v2.syncRosterDelta(cached: detailGroup), !closed
                {
                    do {
                        try put(fresh)
                    } catch {
                        if !handleNonFatalV2SyncError(error, logEvent: "groups_v2_roster_cache_put_failed") {
                            return false
                        }
                    }
                    detailGroup = snapshot(group.id) ?? fresh
                }
                let hadPending = v2.isBootstrapPending(groupID: detailGroup.id)
                let sent = await v2.requestBootstrapIfNeeded(for: detailGroup)
                if sent || hadPending != v2.isBootstrapPending(groupID: detailGroup.id) {
                    revision += 1
                }
            } else if v2.isBootstrapPending(groupID: group.id) {
                v2.markBootstrapResolved(groupID: group.id)
                revision += 1
            }
            _ = await perform {
                try await flushPendingV2Controls(for: group)
                return true
            }
            guard await syncV2BroadcastsAndNotify(for: snapshot(group.id) ?? group) else { return false }
            if !unbootstrapped && !isUnbootstrapped(group.id) {
                _ = await v2.reRequestQuarantinedSenders(for: snapshot(group.id) ?? group)
            }
        }
        retryHeld(group.id)
        return !closed && !Task.isCancelled
    }
    func heldMessages(_ group: UUID) -> [GroupIncoming] {
        _ = revision
        return ((try? crypto.heldEnvelopes()) ?? []).filter { $0.group_id == group }
    }
    func retryHeld(_ group: UUID) {
        do {
            for item in try crypto.heldEnvelopes() where item.group_id == group { _ = try received(item) }
            for item in try controls.heldEnvelopes() where item.group_id == group { try receivedControl(item) }
            revision += 1
        } catch { notice = Self.explanation(error) }
    }
    func heldControls(_ group: UUID) -> [GroupIncoming] {
        _ = revision
        return ((try? controls.heldEnvelopes()) ?? []).filter { $0.group_id == group }
    }
    func hasRejectedApproval(_ group: UUID) -> Bool {
        _ = revision
        return
            (try? store.vault.readTransaction {
                try store.vault.get("group-last-rejection", group.uuidString.lowercased()) != nil
            }) == true
    }
    func dismissRejectedApproval(_ group: UUID) {
        do {
            try store.vault.transaction {
                try store.vault.remove("group-last-rejection", group.uuidString.lowercased())
            }
            revision += 1
        } catch { notice = Self.explanation(error) }
    }
    func pendingCreateTitle() -> String? {
        try? store.vault.readTransaction {
            guard let data = try store.vault.get("group-operation", "create") else { return nil }
            return try JSONDecoder().decode([String: String].self, from: data)["title"]
        }
    }
    func pendingDescriptions(_ group: UUID, people: [ChatProfile]) -> [String] {
        Self.loadPendingDescriptionItems(group: group, people: people, store: store).map(\.text)
    }
    func pendingChanges(_ group: UUID) -> Int {
        _ = revision
        return
            (try? store.vault.readTransaction {
                try store.vault.ids("group-mutation").filter { $0.contains(group.uuidString.lowercased()) }.count
                    + store.vault.ids("group-join-plan").filter { $0.hasPrefix(group.uuidString.lowercased() + "/") }
                    .count
            }) ?? 0
    }
    func resumePending(_ group: UUID) async {
        do {
            let mutations: [GroupMutationPlan] = try store.vault.transaction {
                try store.vault.ids("group-mutation").compactMap { key in
                    try store.vault.get("group-mutation", key).map {
                        try JSONDecoder().decode(GroupMutationPlan.self, from: $0)
                    }
                }.filter { $0.group.id == group }
            }
            for plan in mutations {
                if plan.suffix == "/leave" {
                    _ = await leave(plan.group)
                } else {
                    _ = await change(
                        plan.group, method: plan.method, suffix: plan.suffix, fields: plan.fields,
                        titleKey: plan.titleKey)
                }
                if notice != nil { return }
            }
            let joins: [GroupJoinApprovalPlan] = try store.vault.transaction {
                try store.vault.ids("group-join-plan").filter { $0.hasPrefix(group.uuidString.lowercased() + "/") }
                    .compactMap { key in
                        try store.vault.get("group-join-plan", key).map {
                            try JSONDecoder().decode(GroupJoinApprovalPlan.self, from: $0)
                        }
                    }
            }
            for plan in joins {
                await approveJoin(plan.group, person: plan.change.target_id)
                if notice != nil { return }
            }
        } catch { notice = Self.explanation(error) }
    }
    func pendingApprovals(_ group: UUID) -> [GroupPendingControl] {
        _ = revision
        return ((try? controls.pending()) ?? []).filter { $0.group == group }
    }
    func canBootstrap(_ control: GroupPendingControl) -> Bool {
        (try? membership.current(control.group)) == nil
            && (control.transition.action == .add || control.transition.action == .resync)
            && control.transition.target_id == account
            && control.transition.members.contains(where: { $0.user_id == account })
    }
    func confirmBootstrap(_ control: GroupPendingControl) {
        do {
            try controls.confirmBootstrap(control)
            unbootstrappedCache[control.group] = false
            for message in try crypto.releaseAuthorized(control.group) where !message.isNonTimelineEvent {
                committed(message)
            }
            revision += 1
        } catch { notice = Self.explanation(error) }
    }
    func approveJoin(_ group: GroupSnapshot, person: UUID) async {
        if group.isV2 {
            await approveJoinV2(group, person: person)
            return
        }
        _ = await perform {
            let scope = group.id.uuidString.lowercased() + "/" + person.uuidString.lowercased()
            let plan: GroupJoinApprovalPlan = try store.vault.transaction {
                if let data = try store.vault.get("group-join-plan", scope) {
                    return try JSONDecoder().decode(GroupJoinApprovalPlan.self, from: data)
                }
                guard
                    try !store.vault.ids("group-mutation").contains(where: {
                        $0.contains(group.id.uuidString.lowercased())
                    }),
                    try !store.vault.ids("group-join-plan").contains(where: {
                        $0.hasPrefix(group.id.uuidString.lowercased() + "/") && $0 != scope
                    })
                else { throw GroupsFailure.retryRequiresReview }
                guard let previous = try membership.currentInTransaction(group.id), !previous.contains(person),
                    group.members.first(where: { $0.id == person })?.role == .member,
                    Set(previous.members).isSubset(
                        of: Set(group.members.map { GroupApprovedPerson(user_id: $0.id, role: $0.role) }))
                else { throw GroupsFailure.unapprovedMembership }
                let titleKey = try GroupTitleCrypto.loadRecordInTransaction(for: group.id, in: store.vault)?.key
                let change = GroupRosterTransition(
                    actor_id: account, action: .add, target_id: person, from_revision: previous.revision,
                    to_revision: previous.revision + 1, server_epoch: group.epoch, previous_members: previous.members,
                    members: previous.members + [.init(user_id: person, role: .member)], title_key: titleKey)
                _ = try change.validated(group: group.id, previous: previous, authenticatedSender: account)
                let value = GroupJoinApprovalPlan(
                    id: UUID(), group: group, change: change, originalDevice: api.originalDeviceID)
                try store.vault.put("group-join-plan", scope, JSONEncoder().encode(value))
                return value
            }
            try checkOriginalDevice(plan.originalDevice)
            for member in plan.group.members where member.id != account && member.device_id != nil {
                guard !identityReview(member.id) else { throw GroupsFailure.identityChanged }
                try await preparePeer(member.id)
            }
            let fanout = try controls.prepare(
                id: plan.id, roster: plan.group, change: plan.change, now: ServerClock.shared.effectiveServerNowMs())
            if let originalDevice = plan.originalDevice {
                let op = try PreparedGroupOperation.capture(
                    group: plan.group.id, request: plan.id, action: "control", expectedEpoch: plan.group.epoch,
                    originalDevice: originalDevice, originalControl: fanout)
                try recovery.remember(original: op, planKind: "group-join-plan", planID: scope, fanout: fanout)
            }
            let accepted = try await api.sendControl(fanout)
            try completeJoin(plan: plan, scope: scope, fanout: fanout, accepted: accepted)
            return true
        }
    }
    func approved(_ group: UUID, person: UUID) -> Bool {
        _ = revision
        return (try? membership.current(group))?.contains(person) == true
    }
    func approvedMemberIDs(_ group: UUID) -> Set<UUID> {
        _ = revision
        return Set(((try? membership.current(group))?.members ?? []).map(\.user_id))
    }
    func receivedControl(_ item: GroupIncoming) throws {
        guard !closed else { throw CancellationError() }
        try controls.receive(item, now: ServerClock.shared.effectiveServerNowMs())
        for message in try crypto.releaseAuthorized(item.group_id) where !message.isNonTimelineEvent {
            committed(message)
        }
        revision += 1
    }
    func received(_ item: GroupIncoming) throws -> GroupMessage? {
        guard !closed else { throw CancellationError() }
        let duplicate = try store.message(item.group_id, id: item.group_message_id) != nil
        let value = try crypto.receive(item, now: ServerClock.shared.effectiveServerNowMs())
        if let refreshed = try? store.preferences(item.group_id) {
            recordPreferencesWrite(item.group_id, refreshed)
        } else {
            invalidatePreferencesCache(item.group_id)
        }
        revision += 1
        if let value, !duplicate, !value.isNonTimelineEvent, value.delivery == .received {
            committed(value)
            for callback in Array(arrivals.values) { callback(value) }
        } else if value == nil {
            notice = "A group message is held securely. Review the sender’s encryption identity before opening it."
        }
        return value
    }
}
