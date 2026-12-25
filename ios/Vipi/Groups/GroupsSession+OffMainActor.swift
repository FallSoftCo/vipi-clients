import Foundation
import VipiCore

struct GroupsRefreshOffMainOutcome: Sendable {
    let groups: [GroupSnapshot]
    let departedGroups: [GroupSnapshot]
    let invitations: [GroupInvitation]
    let newlyDeparted: Set<UUID>
    let unbootstrappedByID: [UUID: Bool]
    let preferencesByID: [UUID: GroupLocalPreferences]
}

struct GroupHistoryPageResult: Sendable {
    let messages: [GroupMessage]
    let nextCursor: String?
    let hasMore: Bool
}

extension GroupsSession {
    nonisolated static func computeUnbootstrappedMap(
        groups: [GroupSnapshot],
        membership: GroupsMembership,
        vault: MessageVault
    ) -> [UUID: Bool] {
        (try? vault.readTransaction {
            var map: [UUID: Bool] = [:]
            for group in groups {
                map[group.id] = (try? membership.currentInTransaction(group.id)) == nil
            }
            return map
        }) ?? [:]
    }

    nonisolated static func computePreferencesMap(
        groups: [GroupSnapshot],
        vault: MessageVault
    ) -> [UUID: GroupLocalPreferences] {
        let decoder = JSONDecoder()
        return
            (try? vault.readTransaction {
                var map: [UUID: GroupLocalPreferences] = [:]
                for group in groups {
                    let key = group.id.uuidString.lowercased()
                    let prefs =
                        try vault.get("group-preferences", key).map {
                            try decoder.decode(GroupLocalPreferences.self, from: $0)
                        } ?? GroupLocalPreferences()
                    map[group.id] = prefs
                }
                return map
            }) ?? [:]
    }

    func setUnbootstrapped(_ id: UUID, _ value: Bool) {
        unbootstrappedCache[id] = value
    }

    func reloadSavedGroupsAsync(shouldAbort: (@Sendable () -> Bool)? = nil) async {
        guard !closed, shouldAbort?() != true else { return }
        let store = self.store
        let membership = self.membership
        let latch = closedState
        let runner = vaultWork
        let generation = runner.currentGeneration
        let expectedPrefVersions = preferencesVersion
        let loaded:
            (
                groups: [GroupSnapshot], departed: [GroupSnapshot], unbootstrapped: [UUID: Bool],
                preferences: [UUID: GroupLocalPreferences]
            )? =
                try? await runner.run(expectedGeneration: generation) {
                    guard !latch.withLock({ $0 }), shouldAbort?() != true else { throw CancellationError() }
                    let cached = try store.snapshots()
                    guard !latch.withLock({ $0 }), shouldAbort?() != true else { throw CancellationError() }
                    let active = try store.activeIDs()
                    let activeGroups = cached.filter { active?.contains($0.id) ?? true }
                    let departed = cached.filter { active?.contains($0.id) == false }
                    guard !latch.withLock({ $0 }), shouldAbort?() != true else { throw CancellationError() }
                    let unboot = Self.computeUnbootstrappedMap(
                        groups: activeGroups, membership: membership, vault: store.vault)
                    guard !latch.withLock({ $0 }), shouldAbort?() != true else { throw CancellationError() }
                    let prefs = Self.computePreferencesMap(
                        groups: activeGroups + departed, vault: store.vault)
                    return (activeGroups, departed, unboot, prefs)
                }
        guard !closed, shouldAbort?() != true, let loaded else { return }
        applyReloadedGroups(
            groups: loaded.groups, departed: loaded.departed, unbootstrapped: loaded.unbootstrapped,
            preferences: loaded.preferences, expectedPrefVersions: expectedPrefVersions)
    }

    func saveDraftOffMainActor(
        _ id: UUID, _ value: String, isCurrent: @escaping @Sendable () -> Bool = { true }
    ) async throws {
        guard !closed else { return }
        let store = self.store
        let runner = vaultWork
        let latch = closedState
        let generation = runner.currentGeneration
        let expectedPrefVersion = preferencesVersion[id, default: 0]
        let updated = try await runner.run(expectedGeneration: generation) {
            try store.updatePreferences(
                id,
                isCurrent: {
                    !runner.isClosed && runner.currentGeneration == generation && !latch.withLock { $0 } && isCurrent()
                }
            ) { $0.draft = value }
        }
        guard !closed, runner.currentGeneration == generation else { return }
        applyPreferencesIfUnchanged(id, value: updated, expectedVersion: expectedPrefVersion)
    }

    func clearDraftOffMainActor(
        _ id: UUID, matching: String? = nil, isCurrent: @escaping @Sendable () -> Bool = { true }
    ) async throws {
        guard !closed else { return }
        let store = self.store
        let runner = vaultWork
        let latch = closedState
        let generation = runner.currentGeneration
        let expectedPrefVersion = preferencesVersion[id, default: 0]
        let updated = try await runner.run(expectedGeneration: generation) {
            try store.updatePreferences(
                id,
                isCurrent: {
                    !runner.isClosed && runner.currentGeneration == generation && !latch.withLock { $0 } && isCurrent()
                }
            ) { prefs in
                if matching == nil || prefs.draft == matching {
                    prefs.draft = ""
                }
            }
        }
        guard !closed, runner.currentGeneration == generation else { return }
        applyPreferencesIfUnchanged(id, value: updated, expectedVersion: expectedPrefVersion)
    }

    func historyPageAsync(
        _ id: UUID, before: String? = nil, limit: Int = 50
    ) async -> GroupHistoryPageResult {
        guard !closed else { return GroupHistoryPageResult(messages: [], nextCursor: nil, hasMore: false) }
        let store = self.store
        let latch = closedState
        let generation = vaultWork.currentGeneration
        let loaded = try? await vaultWork.run(expectedGeneration: generation) {
            guard !latch.withLock({ $0 }) else { throw CancellationError() }
            var backfillDone =
                (try? store.vault.readTransaction {
                    try GroupsStore.isHistoryBackfillDoneInTransaction(store.vault, group: id)
                }) == true
            if !backfillDone {
                var chunks = 0
                while !backfillDone && chunks < 50 && !latch.withLock({ $0 }) {
                    chunks += 1
                    do {
                        backfillDone = try GroupsStore.backfillHistoryChunk(store.vault, group: id, chunkSize: 100)
                    } catch {
                        backfillDone = false
                        break
                    }
                }
            }
            if backfillDone, let page = try? store.historyPageWithCursor(group: id, before: before, limit: limit) {
                return GroupHistoryPageResult(
                    messages: page.messages, nextCursor: page.nextCursor, hasMore: page.hasMore)
            }
            let all =
                ((try? store.messages(id)) ?? []).filter {
                    !$0.isNonTimelineEvent
                }
            return GroupHistoryPageResult(
                messages: Array(all.suffix(limit).reversed()), nextCursor: nil,
                hasMore: !backfillDone || all.count > limit)
        }
        return loaded ?? GroupHistoryPageResult(messages: [], nextCursor: nil, hasMore: false)
    }

    func receivedControlAsync(_ item: GroupIncoming) async throws {
        guard !closed else { throw CancellationError() }
        let controlsBox = VaultWorkBox(controls)
        let cryptoBox = VaultWorkBox(crypto)
        let membership = self.membership
        let latch = closedState
        let runner = vaultWork
        let nowMs = ServerClock.shared.effectiveServerNowMs()
        let generation = runner.currentGeneration
        let result = try await runner.run(expectedGeneration: generation) {
            guard !runner.isClosed, runner.currentGeneration == generation, !latch.withLock({ $0 }) else {
                throw CancellationError()
            }
            try controlsBox.value.receive(item, now: nowMs)
            let released = try cryptoBox.value.releaseAuthorized(item.group_id)
            let isBootstrapped = (try? membership.current(item.group_id)) != nil
            return (released: released, isBootstrapped: isBootstrapped)
        }
        guard !closed else { throw CancellationError() }
        unbootstrappedCache[item.group_id] = !result.isBootstrapped
        for message in result.released where !message.isNonTimelineEvent {
            committed(message)
        }
        revision += 1
    }

    func receivedAsync(_ item: GroupIncoming) async throws -> GroupMessage? {
        guard !closed else { throw CancellationError() }
        let store = self.store
        let cryptoBox = VaultWorkBox(crypto)
        let latch = closedState
        let runner = vaultWork
        let nowMs = ServerClock.shared.effectiveServerNowMs()
        let generation = runner.currentGeneration
        let expectedPrefVersion = preferencesVersion[item.group_id, default: 0]
        let result = try await runner.run(expectedGeneration: generation) {
            guard !runner.isClosed, runner.currentGeneration == generation, !latch.withLock({ $0 }) else {
                throw CancellationError()
            }
            let duplicate = try store.message(item.group_id, id: item.group_message_id) != nil
            let value = try cryptoBox.value.receive(item, now: nowMs)
            let updatedPrefs = try? store.preferences(item.group_id)
            return (duplicate: duplicate, value: value, updatedPrefs: updatedPrefs)
        }
        guard !closed else { throw CancellationError() }
        if let updatedPrefs = result.updatedPrefs {
            applyPreferencesIfUnchanged(
                item.group_id, value: updatedPrefs, expectedVersion: expectedPrefVersion)
        } else {
            invalidatePreferencesIfUnchanged(item.group_id, expectedVersion: expectedPrefVersion)
        }
        revision += 1
        if let value = result.value, !result.duplicate, !value.isNonTimelineEvent, value.delivery == .received {
            committed(value)
            for callback in Array(arrivals.values) { callback(value) }
        } else if result.value == nil {
            notice = "A group message is held securely. Review the sender’s encryption identity before opening it."
        }
        return result.value
    }

    nonisolated private static func resolveInvitationOffMain(
        _ raw: GroupInvitation, core: MessagingCore, vault: MessageVault, nowMs: Int64, certNowMs: Int64
    ) -> GroupInvitation {
        var inv = raw
        if let enc = inv.encrypted_title {
            do {
                let clear = try core.decryptOpaqueSealed(
                    enc, expectedSender: inv.invited_by,
                    cacheKey: inv.id.uuidString.lowercased(), now: nowMs,
                    stampedAtMs: inv.created_at_ms, maxAgeMs: MessagingCore.groupInviteCertMaxAgeMs,
                    certNow: certNowMs)
                let pkg = try JSONDecoder().decode(GroupInviteTitlePackage.self, from: clear)
                if pkg.group_id == inv.group_id {
                    try GroupTitleCrypto.saveKey(
                        pkg.title_key, epoch: max(pkg.epoch, inv.epoch), for: inv.group_id, in: vault)
                    if let groupEnc = inv.group_encrypted_title,
                        let latestTitle = GroupTitleCrypto.decrypt(groupEnc, keyData: pkg.title_key)
                    {
                        inv.title = latestTitle
                    } else {
                        inv.title = pkg.title
                    }
                }
            } catch {
                if inv.title.isEmpty { inv.title = String(localized: "Group invitation") }
            }
        } else if inv.title.isEmpty {
            inv.title = String(localized: "Group invitation")
        }
        return inv
    }

    func reconcileRefreshOffMainActor(
        rawGroups: [GroupSnapshot],
        rawInvitations: [GroupInvitation],
        previousActiveIDs: Set<UUID>,
        previousDepartedIDs: Set<UUID>,
        cachedByID: [UUID: GroupSnapshot],
        nowMs: Int64,
        certNowMs: Int64
    ) async throws -> GroupsRefreshOffMainOutcome {
        let store = self.store
        let membership = self.membership
        let coreBox = VaultWorkBox(crypto.messagingCore)
        let senderKeys = v2.senderKeys
        let latch = closedState
        let runner = vaultWork
        let generation = runner.currentGeneration
        return try await runner.run(expectedGeneration: generation) {
            let isCurrent: @Sendable () -> Bool = {
                !runner.isClosed && runner.currentGeneration == generation && !latch.withLock { $0 }
            }
            guard isCurrent() else { throw CancellationError() }
            let resolvedGroups = try rawGroups.map { raw -> GroupSnapshot in
                guard isCurrent() else { throw CancellationError() }
                var group = raw
                if previousDepartedIDs.contains(group.id) {
                    try? store.vault.transaction {
                        guard isCurrent() else { throw CancellationError() }
                        try GroupsMembership.resetAuthorizationForRejoinInTransaction(
                            vault: store.vault, core: coreBox.value, groupID: group.id)
                    }
                }
                if group.isCompactSummary {
                    if let cached = cachedByID[group.id], !cached.isCompactSummary, cached.epoch == group.epoch {
                        group.members = cached.members
                        group.invitations = cached.invitations
                        group.join_requests = cached.join_requests
                    }
                } else if let cached = cachedByID[group.id], !cached.members.isEmpty {
                    let departed = Set(cached.members.map(\.user_id)).subtracting(Set(group.members.map(\.user_id)))
                    for uid in departed {
                        try? senderKeys.markRotationNeeded(groupID: group.id, removedUserID: uid)
                    }
                } else if group.isV2, let approved = try? membership.current(group.id) {
                    let departed = Set(approved.members.map(\.user_id)).subtracting(Set(group.members.map(\.user_id)))
                    for uid in departed {
                        try? senderKeys.markRotationNeeded(groupID: group.id, removedUserID: uid)
                    }
                }
                GroupTitleCrypto.resolve(&group, in: store.vault)
                if group.title.isEmpty, let cached = cachedByID[group.id]?.title, !cached.isEmpty {
                    group.title = cached
                } else if group.title.isEmpty {
                    group.title = String(localized: "Encrypted group")
                }
                return try store.save(group)
            }
            let resolvedInvitations = rawInvitations.map {
                Self.resolveInvitationOffMain(
                    $0, core: coreBox.value, vault: store.vault, nowMs: nowMs, certNowMs: certNowMs)
            }
            let activeIDs = Set(resolvedGroups.map(\.id))
            let newlyDeparted = previousActiveIDs.subtracting(activeIDs)
            if !newlyDeparted.isEmpty {
                try? store.vault.transaction {
                    guard isCurrent() else { throw CancellationError() }
                    for departedID in newlyDeparted {
                        try GroupsMembership.resetAuthorizationForRejoinInTransaction(
                            vault: store.vault, core: coreBox.value, groupID: departedID)
                    }
                }
            }
            guard isCurrent() else { throw CancellationError() }
            try store.saveActiveIDs(activeIDs)
            let departedGroups = try store.snapshots().filter { !activeIDs.contains($0.id) }
            let unboot = Self.computeUnbootstrappedMap(
                groups: resolvedGroups, membership: membership, vault: store.vault)
            let prefs = Self.computePreferencesMap(
                groups: resolvedGroups + departedGroups, vault: store.vault)
            return GroupsRefreshOffMainOutcome(
                groups: resolvedGroups, departedGroups: departedGroups, invitations: resolvedInvitations,
                newlyDeparted: newlyDeparted, unbootstrappedByID: unboot, preferencesByID: prefs)
        }
    }

    func enqueueGroupMessageOffMainActor(
        resolvedGroup: GroupSnapshot,
        messageID: UUID,
        text: String,
        features: ChatFeatures?,
        validCollab: VipiCollabPayload?,
        effectiveSilent: Bool,
        etiquette: EtiquettePayload? = nil,
        attachments: [AttachmentManifest]?,
        createdAt: Int64
    ) async throws -> GroupMessage? {
        let store = self.store
        let membership = self.membership
        let cryptoBox = VaultWorkBox(crypto)
        let account = self.account
        let latch = closedState
        let runner = vaultWork
        let generation = runner.currentGeneration
        let expectedPrefVersion = preferencesVersion[resolvedGroup.id, default: 0]
        let outcome: (message: GroupMessage, updatedPrefs: GroupLocalPreferences?)? =
            try await runner.run(expectedGeneration: generation) {
                let isCurrent: @Sendable () -> Bool = {
                    !runner.isClosed && runner.currentGeneration == generation && !latch.withLock { $0 }
                }
                guard isCurrent() else { throw CancellationError() }
                guard let approved = try? membership.current(resolvedGroup.id), approved.matches(resolvedGroup) else {
                    return nil
                }
                var value = GroupMessage(
                    id: messageID, groupID: resolvedGroup.id, epoch: resolvedGroup.epoch,
                    membershipRevision: approved.revision, sender: account, text: text,
                    createdAt: createdAt, delivery: .queued, features: features,
                    collabObj: validCollab, silent: effectiveSilent ? true : nil, etiquette: etiquette,
                    attachments: attachments)
                value.features = try cryptoBox.value.featuresToSend(value)
                try store.enqueueMessage(value, isCurrent: isCurrent)
                let refreshedPrefs = try? store.preferences(resolvedGroup.id)
                return (value, refreshedPrefs)
            }
        guard let outcome else { return nil }
        if !closed, runner.currentGeneration == generation {
            if let prefs = outcome.updatedPrefs {
                applyPreferencesIfUnchanged(
                    resolvedGroup.id, value: prefs, expectedVersion: expectedPrefVersion)
            } else {
                invalidatePreferencesIfUnchanged(resolvedGroup.id, expectedVersion: expectedPrefVersion)
            }
        }
        return outcome.message
    }

    func prepareV1FanoutOffMainActor(
        _ value: GroupMessage, roster: GroupSnapshot, now: Int64
    ) async throws -> GroupFanout {
        let cryptoBox = VaultWorkBox(crypto)
        let latch = closedState
        let runner = vaultWork
        let generation = runner.currentGeneration
        let fanoutBox: VaultWorkBox<GroupFanout> = try await runner.run(expectedGeneration: generation) {
            guard !runner.isClosed, runner.currentGeneration == generation, !latch.withLock({ $0 }) else {
                throw CancellationError()
            }
            return VaultWorkBox(try cryptoBox.value.prepare(value, roster: roster, now: now))
        }
        return fanoutBox.value
    }

    func pendingV1FanoutOffMainActor(_ groupID: UUID, _ messageID: UUID) async throws -> GroupFanout? {
        let cryptoBox = VaultWorkBox(crypto)
        let latch = closedState
        let runner = vaultWork
        let generation = runner.currentGeneration
        let box: VaultWorkBox<GroupFanout?> = try await runner.run(expectedGeneration: generation) {
            guard !runner.isClosed, runner.currentGeneration == generation, !latch.withLock({ $0 }) else {
                throw CancellationError()
            }
            return VaultWorkBox(try cryptoBox.value.pending(groupID, messageID))
        }
        return box.value
    }

    func acceptV1FanoutOffMainActor(_ response: GroupFanout.Acceptance, fanout: GroupFanout) async throws {
        let cryptoBox = VaultWorkBox(crypto)
        let responseBox = VaultWorkBox(response)
        let fanoutBox = VaultWorkBox(fanout)
        let latch = closedState
        let runner = vaultWork
        let generation = runner.currentGeneration
        try await runner.run(expectedGeneration: generation) {
            guard !runner.isClosed, runner.currentGeneration == generation, !latch.withLock({ $0 }) else {
                throw CancellationError()
            }
            try cryptoBox.value.accepted(responseBox.value, fanout: fanoutBox.value)
        }
    }

    func messageOffMainActor(_ groupID: UUID, _ id: UUID) async throws -> GroupMessage? {
        let store = self.store
        let latch = closedState
        let runner = vaultWork
        let generation = runner.currentGeneration
        return try await runner.run(expectedGeneration: generation) {
            let isCurrent: @Sendable () -> Bool = {
                !runner.isClosed && runner.currentGeneration == generation && !latch.withLock { $0 }
            }
            guard isCurrent() else { throw CancellationError() }
            return try store.vault.readTransaction(shouldAbort: { !isCurrent() }) {
                guard isCurrent() else { throw CancellationError() }
                return try store.messageInTransaction(groupID, id: id)
            }
        }
    }

    func applyV2SendFailureOffMainActor(
        _ failure: ServiceFailure, fallback: GroupMessage
    ) async throws -> (didUpdate: Bool, alreadyAccepted: Bool) {
        let store = self.store
        let latch = closedState
        let runner = vaultWork
        let generation = runner.currentGeneration
        return try await runner.run(expectedGeneration: generation) {
            let isCurrent: @Sendable () -> Bool = {
                !runner.isClosed && runner.currentGeneration == generation && !latch.withLock { $0 }
            }
            guard isCurrent() else { throw CancellationError() }
            return try store.vault.transaction(shouldAbort: { !isCurrent() }) {
                guard isCurrent() else { throw CancellationError() }
                let persisted = try store.messageInTransaction(fallback.groupID, id: fallback.id)
                let base = persisted ?? fallback
                if base.delivery == .accepted || base.delivery == .received {
                    let isConflict = failure.status == 409 && failure.code == "group_request_conflict"
                    return (didUpdate: false, alreadyAccepted: isConflict)
                }
                var terminal = base
                if failure.code == "chat_features_unavailable"
                    || (failure.status == 409 && failure.code == "group_request_conflict")
                {
                    terminal.delivery = .failed
                } else if [
                    "group_epoch_changed", "stale_group_epoch", "group_recipients_changed", "group_unavailable",
                    "group_member_unavailable"
                ].contains(failure.code) {
                    terminal.delivery = .membershipChanged
                } else if ["recipient_identity_changed", "peer_identity_review_required"].contains(failure.code) {
                    terminal.delivery = .identityChanged
                }
                guard terminal.delivery != base.delivery else {
                    return (didUpdate: false, alreadyAccepted: false)
                }
                try store.saveMessageInTransaction(terminal)
                return (didUpdate: true, alreadyAccepted: false)
            }
        }
    }

    func saveMessageOffMainActor(_ message: GroupMessage) async throws {
        let store = self.store
        let latch = closedState
        let runner = vaultWork
        let generation = runner.currentGeneration
        try await runner.run(expectedGeneration: generation) {
            try store.saveMessage(
                message,
                isCurrent: {
                    !runner.isClosed && runner.currentGeneration == generation && !latch.withLock { $0 }
                })
        }
    }

    func queuedMessagesOffMainActor(for activeIDs: Set<UUID>, account: UUID, limit: Int = 50) async -> [GroupMessage] {
        let store = self.store
        let latch = closedState
        let runner = vaultWork
        let generation = runner.currentGeneration
        let loaded = try? await runner.run(expectedGeneration: generation) {
            guard !runner.isClosed, runner.currentGeneration == generation, !latch.withLock({ $0 }) else {
                throw CancellationError()
            }
            return (try? store.queuedMessages(for: activeIDs, account: account, limit: limit)) ?? []
        }
        return loaded ?? []
    }
}
